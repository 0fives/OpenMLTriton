"""Simulated M32R bootloader for testing/demo (port name "sim-boot"). Not a real ECU."""
class FakeBootloader:
    """Pretends to be an M32R bootloader. Locked until the right unlock frame arrives."""
    UNLOCK = bytes.fromhex("F5840000" "0C" "53554546494D" "FFFFFFFF" "5630")

    def __init__(self, rom, synced=True):
        self.rom, self.synced, self.unlocked, self.rx, self.tx = rom, synced, False, b"", b""
        self.in_waiting = 0
    def reset_input_buffer(self): self.tx = b""
    def write(self, b):
        for x in b: self._byte(x)
        self.in_waiting = len(self.tx)
    def _byte(self, x):
        self.rx += bytes([x])
        r = self.rx
        if r == b"\x00":
            self.rx = b""
            if self.synced: self.tx += b"\x06"
        elif r[0] == 0xFB: self.tx += b"VER.1.23"; self.rx = b""
        elif r[0] == 0x70: self.tx += bytes([0x0C if self.unlocked else 0, 0]); self.rx = b""
        elif r[0] == 0xF5 and len(r) == 17:
            self.unlocked = r == self.UNLOCK; self.tx += b"\x06" if self.unlocked else b"\x15"; self.rx = b""
        elif r[0] == 0xFF and len(r) == 3:
            if self.unlocked:
                p = int.from_bytes(r[1:], "little"); self.tx += self.rom[p*256:(p+1)*256]
            self.rx = b""
        elif r[0] == 0xE1 and len(r) == 5:
            p = int.from_bytes(r[1:3], "little")
            from openmltriton.bootmode import page_sum
            self.tx += page_sum(self.rom[p*256:(p+1)*256]).to_bytes(2, "little"); self.rx = b""
        elif r[0] not in (0xF5, 0xFF, 0xE1): self.rx = b""
    def read(self, n):
        d, self.tx = self.tx[:n], self.tx[n:]
        self.in_waiting = len(self.tx)
        return d


class FakeKlineEcu:
    """Pretends to answer the ISO14230/FastECU-style framing (port name "sim-kline-ecu"). Not a real ECU.
    Answers ID, start-communication and timing requests, and a seed request with a fixed demo seed - it has
    no key logic, matching the real probe which never computes or sends one."""
    SEED = bytes.fromhex("12345678")

    def __init__(self):
        self.buf = b""
        self.tx = b""
        self.in_waiting = 0

    def reset_input_buffer(self):
        self.tx = b""

    def _checksum_ok(self, frame: bytes) -> bool:
        return len(frame) >= 5 and (sum(frame[:-1]) & 0xFF) == frame[-1]

    def write(self, data: bytes):
        self.buf += data
        # a full frame is header(4) + payload(len byte at [3]) + checksum(1)
        if len(self.buf) < 4:
            return
        total = 4 + self.buf[3] + 1
        if len(self.buf) < total:
            return
        frame, self.buf = self.buf[:total], self.buf[total:]
        if not self._checksum_ok(frame):
            return
        payload = frame[4:4 + frame[3]]
        reply_body = b""
        if payload[:1] == b"\xbf":
            reply_body = bytes([0xFF]) + b"\x00\x00\x00" + b"\x01\x02\x03\x04\x05"  # fake ECU id response
        elif payload[:1] == b"\x81":
            reply_body = bytes([0xC1])
        elif payload[:1] == b"\x83":
            reply_body = bytes([0xC3])
        elif payload[:2] == b"\x27\x01":
            reply_body = bytes([0x67, 0x01]) + self.SEED
        if reply_body:
            out = bytes([0x80, 0xF0, 0x10, len(reply_body)]) + reply_body
            out += bytes([sum(out) & 0xFF])
            self.tx += out
        self.in_waiting = len(self.tx)

    def read(self, n: int) -> bytes:
        d, self.tx = self.tx[:n], self.tx[n:]
        self.in_waiting = len(self.tx)
        return d
