"""Transports: talk to the car via an ELM327-style adapter, or a built-in simulator.

Every transport exposes:  open(), close(), request(payload: bytes) -> list[bytes]
`payload` is the OBD/KWP service request without headers/checksums (e.g. b"\x01\x0c").
Each returned item is one ECU's response payload (e.g. b"\x41\x0c\x1a\xf8").
"""
from __future__ import annotations

import random
import re
import time


class TransportError(Exception):
    pass


class NoData(TransportError):
    pass


class Transport:
    def open(self): ...
    def close(self): ...
    def request(self, payload: bytes) -> list[bytes]:
        raise NotImplementedError
    def describe(self) -> str:
        return self.__class__.__name__


_HEX = re.compile(r"^[0-9A-Fa-f]+$")


class ELM327(Transport):
    """ELM327 / STN11xx adapter over a serial port (USB, Bluetooth COM port)."""

    def __init__(self, port: str, baud: int | None = None, protocol: str = "0", timeout: float = 10.0):
        self.port, self.baud, self.protocol, self.timeout = port, baud, protocol, timeout
        self.ser = None
        self.version = ""
        self.log: list[str] = []  # every exchange with the adapter, for the diagnostic log

    def open(self):
        try:
            import serial  # pyserial
        except ImportError as e:
            raise TransportError("the serial library is missing - reinstall OpenMLTriton") from e
        # Clones differ: try the common adapter speeds until one answers like an ELM327.
        last = None
        for baud in ([self.baud] if self.baud else [38400, 115200, 9600, 57600]):
            try:
                self.ser = serial.Serial(self.port, baud, timeout=0.2)
                self.version = self._cmd("ATZ", wait=1.5)
                if "ELM" in self.version.upper() or "STN" in self.version.upper() or "OBDLINK" in self.version.upper():
                    self.baud = baud
                    break
                self.ser.close()
                self.ser = None
            except TransportError as e:
                last = e
                if self.ser:
                    self.ser.close()
                    self.ser = None
            except Exception as e:  # port busy / missing
                raise TransportError(f"cannot open {self.port}: {e}") from e
        if not self.ser:
            raise TransportError(f"no ELM327 answered on {self.port} ({last or 'unrecognised reply'}). "
                                 "Check the adapter is plugged in and the ignition is on.")
        try:
            for c in ("ATE0", "ATL0", "ATS0", "ATH0", "ATCAF1", f"ATSP{self.protocol}"):
                self._cmd(c)
        except Exception:
            self.close()
            raise

    def close(self):
        if self.ser:
            self.ser.close()
            self.ser = None

    def _cmd(self, cmd: str, wait: float = 0.0) -> str:
        if not self.ser:
            raise TransportError("not open")
        self.ser.reset_input_buffer()
        self.ser.write((cmd + "\r").encode())
        buf = b""
        end = time.time() + self.timeout + wait
        while time.time() < end:
            chunk = self.ser.read(256)
            if chunk:
                buf += chunk
                if buf.rstrip().endswith(b">"):
                    break
        else:
            raise TransportError(f"timeout waiting for reply to {cmd}")
        out = buf.decode(errors="ignore").replace(">", "").strip()
        self.log.append(f"> {cmd} | < {out!r}")
        del self.log[:-2000]
        return out

    def protocol_name(self) -> str:
        return self._cmd("ATDP")

    def battery_voltage(self) -> float | None:
        m = re.search(r"([\d.]+)V", self._cmd("ATRV"))
        return float(m.group(1)) if m else None

    def request(self, payload: bytes) -> list[bytes]:
        raw = self._cmd(payload.hex().upper())
        try:
            return parse_elm_reply(raw)
        except NoData:
            raise
        except TransportError as e:
            self.log.append(f"! parse error: {e}")
            raise


def parse_elm_reply(raw: str) -> list[bytes]:
    """Turn ELM text (headers off) into response payloads; handles CAN multi-frame."""
    out, multi, length = [], None, None
    for line in raw.replace("\r", "\n").split("\n"):
        line = line.strip().replace(" ", "")
        if not line:
            continue
        up = line.upper()
        if up.startswith(("SEARCHING", "BUSINIT", "STOPPED")):
            continue
        if up in ("NODATA",):
            raise NoData("no data")
        if up in ("?", "CANERROR", "BUSERROR", "UNABLETOCONNECT", "BUSBUSY", "FBERROR", "DATAERROR"):
            raise TransportError(up)
        if re.match(r"^[0-9A-F]:", up):  # multi-frame line "0:4902..."
            multi = (multi or b"") + bytes.fromhex(up[2:])
            continue
        if _HEX.match(up) and len(up) == 3 and multi is None:  # byte-count line before CAN frames
            multi, length = b"", int(up, 16)
            continue
        if _HEX.match(up) and len(up) % 2 == 0:
            out.append(bytes.fromhex(up))
        else:
            raise TransportError(f"unparseable reply: {line!r}")
    if multi:
        out.append(multi[:length])  # drop CAN frame padding
    if not out:
        raise NoData("empty reply")
    return out


class Simulator(Transport):
    """A fake 2.4L petrol ECU so everything can be tested without a car."""

    def __init__(self, seed: int = 1):
        self.rng = random.Random(seed)
        self.dtcs = [0x0171, 0x0301]  # P0171 lean, P0301 misfire cyl 1
        self.t0 = time.time()
        self.supported = [0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F,
                          0x11, 0x14, 0x1F, 0x21, 0x33, 0x42]

    def _bitmap(self, base: int) -> bytes:
        v = 0
        for p in self.supported:
            if base < p <= base + 0x20:
                v |= 1 << (32 - (p - base))
        if any(p > base + 0x20 for p in self.supported):
            v |= 1
        return v.to_bytes(4, "big")

    def request(self, payload: bytes) -> list[bytes]:
        svc = payload[0]
        t = time.time() - self.t0
        if svc == 0x01:
            pid = payload[1]
            if pid % 0x20 == 0:
                return [bytes([0x41, pid]) + self._bitmap(pid)]
            if pid not in self.supported:
                raise NoData("pid unsupported")
            rpm = 850 + 60 * __import__("math").sin(t * 2) + self.rng.uniform(-10, 10)
            d = {
                0x04: bytes([int(30 * 2.55)]),
                0x05: bytes([88 + 40]),
                0x06: bytes([int(128 + 2)]), 0x07: bytes([int(128 + 4)]),
                0x0B: bytes([35]),
                0x0C: int(rpm * 4).to_bytes(2, "big"),
                0x0D: bytes([0]),
                0x0E: bytes([int((12 + 64) * 2)]),
                0x0F: bytes([30 + 40]),
                0x11: bytes([int(14 * 2.55)]),
                0x14: bytes([int(0.45 / 0.005), 128]),
                0x1F: int(t).to_bytes(2, "big"),
                0x21: (0).to_bytes(2, "big"),
                0x33: bytes([101]),
                0x42: int(14.1 * 1000).to_bytes(2, "big"),
            }[pid]
            return [bytes([0x41, pid]) + d]
        if svc in (0x03, 0x07):
            body = b"".join(c.to_bytes(2, "big") for c in self.dtcs) if svc == 0x03 else b""
            return [bytes([svc + 0x40]) + body]
        if svc == 0x04:
            self.dtcs = []
            return [b"\x44"]
        if svc == 0x10:
            if len(payload) > 1 and payload[1] in (0x01, 0x02, 0x03):
                return [bytes([0x50, payload[1]])]
            return [b"\x7f\x10\x12"]  # sub-function not supported
        if svc == 0x22 and len(payload) >= 3:
            did = (payload[1] << 8) | payload[2]
            demo = {0xF190: b"MMCJNKB40XJ000000", 0xF18C: b"SIM-0001",
                    0xF188: b"\x01\x23\x45"}  # a few identifiers, to show a sweep finding something
            if did in demo:
                return [bytes([0x62, payload[1], payload[2]]) + demo[did]]
            return [bytes([0x7F, 0x22, 0x31])]  # request out of range (not supported here)
        if svc == 0x09:
            if payload[1] == 0x02:
                return [b"\x49\x02\x01" + b"MMCJNKB40XJ000000"[:17].ljust(17, b"0")]
            if payload[1] == 0x04:
                return [b"\x49\x04\x01" + b"MH8304F-SIM".ljust(16, b"\0")]
        raise NoData("service unsupported by simulator")

    def describe(self) -> str:
        return "Simulator"
