"""READ-ONLY framing for Mitsubishi's MUT/DMA logging protocol (M32R ECUs over K-line).

Reimplemented from the published, tested reference github.com/RcusStackwalker/FastECU
(GPLv3), module `src/algorithms/protocol/mut_dma/`, which documents this as EXPERIMENTAL
and "NOT bench-qualified - do not use on a live vehicle". See docs/RESEARCH.md.

This module only covers the frame format (building a command frame, checksumming it, and
parsing a streamed reply) - the part that is just arithmetic on bytes. It deliberately does
not implement FastECU's `WriteMemory` (command 0x87 sub-command 3) or the bit-packed
free-form channel list used to request a live memory read: both require a real ECU session
to exercise safely, and the write half is exactly the kind of ECU-facing write code this
project's hard rules forbid. A test enforces that no write-shaped bytes appear here.
"""
from __future__ import annotations

from dataclasses import dataclass

FRAME_LEN = 51
TRAILER_STD = 0x0D
TRAILER_FREEFORM = 0x0A
CHECKSUM_OFFSET = 49
TRAILER_OFFSET = 50
MAX_PAYLOAD = CHECKSUM_OFFSET - 1  # 48 bytes available after the command byte


def sum8(data: bytes) -> int:
    """8-bit sum of every byte in `data`."""
    return sum(data) & 0xFF


def build_command_frame(cmd: int, payload: bytes, trailer: int = TRAILER_STD) -> bytes:
    """A 51-byte frame: [cmd][payload, zero-padded to 48 bytes][sum8(0..48)][trailer].
    `payload` longer than 48 bytes is truncated, matching the reference."""
    body = bytearray(CHECKSUM_OFFSET)
    body[0] = cmd & 0xFF
    p = bytes(payload)[:MAX_PAYLOAD]
    body[1:1 + len(p)] = p
    return bytes(body) + bytes([sum8(bytes(body)), trailer & 0xFF])


def verify_frame(frame: bytes) -> bool:
    """True iff `frame` is 51 bytes, its checksum byte matches, and its trailer is 0x0D or 0x0A."""
    return (len(frame) == FRAME_LEN
            and frame[CHECKSUM_OFFSET] == sum8(frame[:CHECKSUM_OFFSET])
            and frame[TRAILER_OFFSET] in (TRAILER_STD, TRAILER_FREEFORM))


@dataclass
class StreamFrame:
    log_id: int
    data: bytes
    ok: bool


def parse_stream_frame(frame: bytes) -> StreamFrame:
    """Variable-length streamed frame: [logId][data...][sum8(all but last 2)][0x0D].
    Never raises; a malformed frame comes back with ok=False."""
    if len(frame) < 3 or frame[-1] != TRAILER_STD:
        return StreamFrame(0, b"", False)
    body, checksum = frame[:-2], frame[-2]
    return StreamFrame(body[0], bytes(body[1:]), sum8(body) == checksum)
