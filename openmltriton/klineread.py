"""READ-ONLY single-chunk memory probe for the Mitsubishi M32R K-line family.

Split out of bootmode.py on purpose: it uses FastECU's own unauthenticated read-memory command
(github.com/RcusStackwalker/FastECU, src/backend/flash/ecu/subaru_mitsu_m32r_kline_executor.cpp's
ReadRom), whose bytes happen to collide, as a plain string, with bootmode.py's blunt single-byte
safety guard against an unrelated erase sequence from a different reference. See docs/RESEARCH.md
for the full trail.

Here the safety guard is instead written against the actual semantic markers of writing - the
write-only service IDs and routine names FastECU's own WriteRom uses - rather than a single byte
that also has an innocent meaning elsewhere. That lets this module be exact about what IS and
ISN'T a write, instead of being blunt about it. A test enforces that.

This sends exactly one memory-read request: no key, no erase, no write, ever. On a real, properly
secured ECU this is expected to fail or be ignored - that is normal, not a bug, and is itself
useful information (silence vs. a negative response narrows things down).
"""
from __future__ import annotations

import time

from openmltriton.bootmode import kline_frame

TESTER_ID, TARGET_ID = 0xF0, 0x10
READ_CMD = (0xA0, 0x00, 0x20)  # FastECU's own read-memory service identifier - never its write path


def read_memory_chunk(ser, address: int, length: int = 128, timeout_bytes: int = 160) -> bytes:
    """Build and send one unauthenticated memory-read request for `length` bytes starting at
    `address`. Always this exact command, never anything else. Returns whatever the ECU sends
    back - on a locked/real ECU that is normally nothing, or a negative response, and that is a
    valid result, not a failure of this function."""
    if not 0 <= address <= 0xFFFFFF:
        raise ValueError("address must fit in 24 bits")
    if not 1 <= length <= 256:
        raise ValueError("length must be 1-256 bytes")
    payload = bytes(READ_CMD) + address.to_bytes(3, "big") + bytes([length - 1])
    ser.write(kline_frame(TARGET_ID, TESTER_ID, payload))
    time.sleep(0.05)
    return ser.read(timeout_bytes)
