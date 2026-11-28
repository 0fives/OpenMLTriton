"""READ-ONLY boot-mode client for Renesas M32R-based ECUs (e.g. Mitsubishi MH83xx family - UNVERIFIED for 1860A695).

Protocol facts come from the open reference github.com/tientuk3/m32r-bootloader-protocol (Suzuki/Denso ECUs).
They may differ on your ECU, which is exactly what `probe()` is for.

SAFETY: this module deliberately contains NO erase and NO write commands. It can only sync, ask for
version/status, send a user-supplied unlock frame, and read pages/checksums. A test enforces that.
"""
from __future__ import annotations

import threading
import time
from typing import Callable

ACK, NAK = 0x06, 0x15
CMD_VERSION, CMD_STATUS, CMD_CLEAR_STATUS = 0xFB, 0x70, 0x50
CMD_READ_PAGE, CMD_READ_CHECKSUM = 0xFF, 0xE1
PAGE = 0x100


class BootError(Exception):
    pass


def page_sum(data: bytes) -> int:
    return sum(int.from_bytes(data[i:i + 2], "big") for i in range(0, len(data), 2)) & 0xFFFF


class BootClient:
    def __init__(self, ser):
        self.s = ser

    def _read(self, n: int) -> bytes:
        b = self.s.read(n)
        if len(b) != n:
            raise BootError(f"timeout: wanted {n} bytes, got {len(b)} ({b.hex()})")
        return b

    def sync(self, tries: int = 18, gap: float = 0.04) -> bool:
        """Send 0x00 bytes until the bootloader answers ACK (0x06). Returns True if it did."""
        self.s.reset_input_buffer()
        for _ in range(tries):
            self.s.write(b"\x00")
            time.sleep(gap)
            got = self.s.read(self.s.in_waiting if hasattr(self.s, "in_waiting") else 1)
            if got:
                return ACK in got
        return False

    def version(self) -> bytes:
        self.s.write(bytes([CMD_VERSION]))
        out = b""
        for _ in range(16):  # length unknown: read what arrives
            c = self.s.read(1)
            if not c:
                break
            out += c
        return out

    def status(self) -> tuple[int, int]:
        self.s.write(bytes([CMD_STATUS]))
        b = self._read(2)
        return b[0], b[1]

    def unlock(self, frame: bytes) -> bool:
        """Send a user-supplied unlock/ID frame. Unlocked when (SRD1 & 0x0C) == 0x0C."""
        self.s.write(frame)
        time.sleep(0.1)
        self.s.read(1)  # ACK/NAK byte, informational
        return (self.status()[0] & 0x0C) == 0x0C

    def read_checksum(self, page: int) -> int:
        self.s.write(bytes([CMD_READ_CHECKSUM]) + page.to_bytes(2, "little") * 2)
        return int.from_bytes(self._read(2), "little")

    def read_page(self, page: int) -> bytes:
        self.s.write(bytes([CMD_READ_PAGE]) + page.to_bytes(2, "little"))
        return self._read(PAGE)


def probe(ser, unlock_frame: bytes | None = None) -> dict:
    """Safe fact-finding: what does this ECU's bootloader say? Nothing is modified."""
    c = BootClient(ser)
    r: dict = {"synced": c.sync()}
    if not r["synced"]:
        r["hint"] = ("No ACK. Check: ECU powered, boot pin held at the boot level during reset, K-line level "
                     "shifter wired, correct baud. Try another baud (19200/38400/57600/115200).")
        return r
    try:
        r["version"] = c.version().decode("ascii", "replace")
        s1, s2 = c.status()
        r["status"] = f"SRD1=0x{s1:02X} SRD2=0x{s2:02X}"
        r["unlocked"] = (s1 & 0x0C) == 0x0C
        if unlock_frame:
            r["unlocked"] = c.unlock(unlock_frame)
    except BootError as e:
        r["error"] = str(e)
    return r


class IdentifyOnly(Exception):
    """Raised to stop identify_kline() the moment a key WOULD be needed - it never sends one."""


def kline_checksum(msg: bytes) -> int:
    return sum(msg) & 0xFF


def kline_frame(target: int, tester: int, payload: bytes) -> bytes:
    body = bytes([0x80, target & 0xFF, tester & 0xFF, len(payload) & 0xFF]) + payload
    return body + bytes([kline_checksum(body)])


class KlineClient:
    """READ-ONLY probe using the ISO14230-style framing and session steps confirmed in the actively
    maintained open-source github.com/RcusStackwalker/FastECU project
    (src/backend/flash/ecu/subaru_mitsu_m32r_kline_{plan,executor}.cpp), which talks to a Mitsubishi-made
    M32R-family chip over K-line. That code is Subaru's own diagnostic protocol (SSM), written for a
    Subaru-commissioned transmission controller - UNVERIFIED for any Mitsubishi-badged engine ECU,
    including 1860A695. See docs/RESEARCH.md for the full trail, including what FastECU's own source
    confirms about this family: tester/target IDs and initial baud exactly match what this module already
    used (a good independent sign); past the handshake it switches to 15625 baud and reads/writes
    512 KB ROMs in 128-byte chunks over address range 0x8000-0x80000 (the first 32 KB is boot-only and
    read as 0xFF).

    This probe exists to see whether your ECU answers to the same message shape at all. It asks for an
    ECU ID and a security "seed" and stops there: it has no seed-to-key algorithm for a Mitsubishi engine
    ECU and will never invent, borrow, or guess one, so it cannot unlock, erase or write anything. FastECU's
    own memory-read command was deliberately left out of this client, even unauthenticated: one of its
    bytes is identical to a pre-erase byte from an unrelated reference this module also guards against,
    and this project would rather keep that guard simple and blunt than carve out an exception for it.
    """
    TESTER_ID, TARGET_ID = 0xF0, 0x10
    BAUD = 4800
    FLASH_BAUD = 15625        # FastECU switches to this after the handshake, for the data phase
    CHUNK = 128                # bytes per read/write frame
    USERSPACE_START = 0x8000   # the boot-only region before this is never read; synthesized as 0xFF
    USERSPACE_END = 0x80000

    def __init__(self, ser):
        self.s = ser

    def _exchange(self, payload: bytes, timeout_bytes: int = 64) -> bytes:
        self.s.write(kline_frame(self.TARGET_ID, self.TESTER_ID, payload))
        time.sleep(0.05)
        out = self.s.read(timeout_bytes)
        return out

    def ecu_id(self) -> bytes:
        return self._exchange(bytes([0xBF]))

    def start_communication(self) -> bytes:
        return self._exchange(bytes([0x81]))

    def request_timings(self) -> bytes:
        return self._exchange(bytes([0x83, 0x00]))

    def request_seed(self) -> bytes:
        return self._exchange(bytes([0x27, 0x01]))


def probe_kline(ser) -> dict:
    """Safe fact-finding only: identify the ECU and ask for a security seed, then stop. Sends no key,
    no erase and no write commands - see KlineClient's docstring."""
    c = KlineClient(ser)
    r: dict = {"protocol": "iso14230-kline (confirmed shape per github.com/RcusStackwalker/FastECU for "
                           "this chip family; unverified on Mitsubishi engine ECUs - see docs/RESEARCH.md)"}
    steps = [("ecu_id", c.ecu_id, 0x49 - 0x40), ("start_communication", c.start_communication, 0xC1),
             ("request_timings", c.request_timings, 0xC3)]
    r["exchanges"] = {}
    answered = False
    for name, call, _expect_hint in steps:
        reply = call()
        r["exchanges"][name] = reply.hex(" ").upper() if reply else "(no reply)"
        if reply:
            answered = True
    r["answered"] = answered
    if not answered:
        r["hint"] = ("No reply at 4800 baud with this framing. This tells us your ECU does not speak this "
                     "exact dialect (or isn't wired/powered correctly) - it does not rule out a different "
                     "Mitsubishi-specific protocol.")
        return r
    id_reply = r["exchanges"]["ecu_id"]
    id_bytes = bytes.fromhex(id_reply.replace(" ", "")) if id_reply != "(no reply)" else b""
    if len(id_bytes) >= 14 and id_bytes[4] == 0xFF:
        r["ecu_id"] = id_bytes[8:13].hex(" ").upper()
    seed_reply = c.request_seed()
    r["exchanges"]["request_seed"] = seed_reply.hex(" ").upper() if seed_reply else "(no reply)"
    if seed_reply and len(seed_reply) > 9 and seed_reply[4] == 0x67 and seed_reply[5] == 0x01:
        r["seed"] = seed_reply[6:10].hex(" ").upper()
        r["note"] = ("A seed was returned. Stopping here: answering it needs a seed-to-key algorithm specific "
                     "to this ECU's own firmware, which is not published anywhere and will not be guessed.")
    else:
        r["note"] = "ECU answered earlier steps but not the seed request in the expected shape."
    return r


def read_rom(ser, size: int, unlock_frame: bytes | None = None,
             progress: Callable[[int, int], None] = lambda a, b: None,
             cancel: threading.Event | None = None, retries: int = 10) -> bytes:
    """Read `size` bytes page by page, verifying each page against the ECU's own checksum."""
    if size % PAGE:
        raise BootError("size must be a multiple of 256")
    c = BootClient(ser)
    if not c.sync():
        raise BootError("bootloader did not answer (no ACK)")
    s1, _ = c.status()
    if (s1 & 0x0C) != 0x0C:
        if not unlock_frame:
            raise BootError("ECU is locked and no unlock frame was supplied")
        if not c.unlock(unlock_frame):
            raise BootError("unlock frame rejected - wrong ID for this ECU. Stop here; do not guess.")
    out = bytearray()
    pages = size // PAGE
    for p in range(pages):
        if cancel and cancel.is_set():
            raise BootError("cancelled")
        for attempt in range(retries):
            data = c.read_page(p)
            if page_sum(data) == c.read_checksum(p):
                out += data
                break
        else:
            raise BootError(f"page {p} (0x{p*PAGE:06X}) failed checksum {retries} times")
        progress(p + 1, pages)
    return bytes(out)
