"""ROM image handling: map definitions, table editing, checksums, diffing, axis discovery."""
from __future__ import annotations

import hashlib
import json
import math
import struct
from dataclasses import dataclass

DT = {"u8": ("B", 1), "i8": ("b", 1), "u16": ("H", 2), "i16": ("h", 2), "u32": ("I", 4)}


@dataclass
class Axis:
    address: int
    count: int
    dtype: str = "u16"
    scale: float = 1.0
    offset: float = 0.0


@dataclass
class MapDef:
    name: str
    address: int
    rows: int = 1
    cols: int = 1
    dtype: str = "u8"
    scale: float = 1.0
    offset: float = 0.0
    units: str = ""
    min: float | None = None
    max: float | None = None
    x_axis: Axis | None = None
    y_axis: Axis | None = None
    endian: str = ">"  # Mitsubishi MELCO ECUs (SH/M32R) are big-endian; verify per ROM


def load_defs(path: str) -> list[MapDef]:
    out = []
    with open(path, encoding="utf-8") as fh:
        items = json.load(fh)
    for d in items:
        for k in ("x_axis", "y_axis"):
            if d.get(k):
                d[k] = Axis(**d[k])
        out.append(MapDef(**d))
    return out


class Rom:
    def __init__(self, data: bytes, name: str = ""):
        self.data = bytearray(data)
        self.original = bytes(data)
        self.name = name

    @classmethod
    def load(cls, path: str) -> "Rom":
        with open(path, "rb") as fh:
            return cls(fh.read(), path)

    def save(self, path: str):
        with open(path, "wb") as fh:
            fh.write(self.data)

    def sha256(self) -> str:
        return hashlib.sha256(self.data).hexdigest()

    # -- raw access -------------------------------------------------------
    def _unpack(self, addr, dtype, count, endian):
        f, size = DT[dtype]
        if addr < 0 or addr + size * count > len(self.data):
            raise ValueError(f"0x{addr:X}+{size*count} outside ROM ({len(self.data)} bytes)")
        return list(struct.unpack_from(f"{endian}{count}{f}", self.data, addr))

    def axis_values(self, ax: Axis, endian=">"):
        return [v * ax.scale + ax.offset for v in self._unpack(ax.address, ax.dtype, ax.count, endian)]

    def read_map(self, m: MapDef):
        raw = self._unpack(m.address, m.dtype, m.rows * m.cols, m.endian)
        vals = [v * m.scale + m.offset for v in raw]
        return [vals[r * m.cols:(r + 1) * m.cols] for r in range(m.rows)]

    def write_map(self, m: MapDef, table: list[list[float]]):
        flat = [v for row in table for v in row]
        if len(flat) != m.rows * m.cols:
            raise ValueError("table shape mismatch")
        self._unpack(m.address, m.dtype, len(flat), m.endian)  # refuses addresses outside the ROM
        f, size = DT[m.dtype]
        lo = -(1 << (size * 8 - 1)) if f.islower() else 0
        hi = (1 << (size * 8 - 1)) - 1 if f.islower() else (1 << size * 8) - 1
        raw = []
        for v in flat:
            if not isinstance(v, (int, float)) or not math.isfinite(v):
                raise ValueError(f"{m.name}: every cell needs a number")
            if (m.min is not None and v < m.min) or (m.max is not None and v > m.max):
                raise ValueError(f"{m.name}: value {v} outside safe range [{m.min}, {m.max}]")
            r = round((v - m.offset) / m.scale)
            if not lo <= r <= hi:
                raise ValueError(f"{m.name}: value {v} does not fit {m.dtype}")
            raw.append(r)
        struct.pack_into(f"{m.endian}{len(raw)}{f}", self.data, m.address, *raw)

    # -- checksum ---------------------------------------------------------
    def sum32(self, start=0, end=None) -> int:
        end = len(self.data) if end is None else end
        seg = self.data[start:end]
        seg += b"\0" * (-len(seg) % 4)
        return sum(struct.unpack(f">{len(seg)//4}I", seg)) & 0xFFFFFFFF

    def sum16(self, start=0, end=None) -> int:
        end = len(self.data) if end is None else end
        seg = self.data[start:end]
        seg += b"\0" * (-len(seg) % 2)
        return sum(struct.unpack(f">{len(seg)//2}H", seg)) & 0xFFFF

    def fix_sum32_zero(self, adjust_addr: int, start=0, end=None):
        """Rewrite the 32-bit word at adjust_addr so the region sum32 == 0.
        Only valid if the *stock* ROM for your ECU also sums to zero - check that first."""
        if adjust_addr < 0 or adjust_addr % 4 or adjust_addr + 4 > len(self.data):
            raise ValueError("adjust address must be inside the ROM and a multiple of 4")
        struct.pack_into(">I", self.data, adjust_addr, 0)
        cur = self.sum32(start, end)
        struct.pack_into(">I", self.data, adjust_addr, (-cur) & 0xFFFFFFFF)

    # -- Mitsubishi M32R stock checksum (UNVERIFIED for this exact ECU) ---
    # Reimplemented from the published, runnable reference github.com/RcusStackwalker/crc_checker
    # (GPLv3) and cross-checked against FastECU's own description of the same checksum for a
    # different (CAN-bus) member of the same chip family - see docs/RESEARCH.md. The two sources
    # describe the header's position a few bytes apart from each other, which this project has not
    # been able to resolve without a real ROM dump. Always call m32r_checksum_ok() on a KNOWN-STOCK
    # dump before trusting fix_m32r_checksum()'s output - this is why fix_m32r_checksum() refuses to
    # run unless the byte pattern it expects to overwrite looks like unprogrammed flash (0xFFFFFFFF).
    M32R_CRC_TARGET = 0x5AA55AA5
    M32R_HEADER_OFFSET = 0x3FFCE
    M32R_FIX_OFFSET = 0x3FFBC
    M32R_PAGE = 512

    def _m32r_header_adjust(self) -> int:
        off = self.M32R_HEADER_OFFSET
        if off + 22 > len(self.data):
            raise ValueError(f"ROM is too small to hold the checksum header at 0x{off:X}")
        crc = -struct.unpack_from(">H", self.data, off)[0]
        for extra in (2, 6, 10, 14, 18):
            crc -= struct.unpack_from(">I", self.data, off + extra)[0]
        crc += 0xFFFF
        crc -= 5
        return crc & 0xFFFFFFFF

    def m32r_checksum(self, size: int | None = None) -> int:
        """The Mitsubishi M32R stock checksum over `size` bytes (default: the whole ROM, rounded
        down to a multiple of 512). Compare the result against M32R_CRC_TARGET."""
        size = (len(self.data) // self.M32R_PAGE) * self.M32R_PAGE if size is None else size
        if size % self.M32R_PAGE or size < self.M32R_HEADER_OFFSET + 22:
            raise ValueError(f"size must be a multiple of {self.M32R_PAGE} and cover the checksum header")
        crc = self._m32r_header_adjust()
        for page in range(0, size, self.M32R_PAGE):
            crc = (crc + self.sum32(page, page + self.M32R_PAGE)) & 0xFFFFFFFF
        return crc

    def m32r_checksum_ok(self, size: int | None = None) -> bool:
        return self.m32r_checksum(size) == self.M32R_CRC_TARGET

    def fix_m32r_checksum(self, size: int | None = None):
        """Rewrite the balance word at M32R_FIX_OFFSET so m32r_checksum_ok() becomes true.
        Faithful to the reference tool: refuses unless the existing word there is 0xFFFFFFFF
        (unprogrammed flash) - a different value there means either this ROM was already
        corrected, or this offset is wrong for your ECU, and this project will not guess."""
        existing = struct.unpack_from(">I", self.data, self.M32R_FIX_OFFSET)[0]
        if existing != 0xFFFFFFFF:
            raise ValueError(f"byte at 0x{self.M32R_FIX_OFFSET:X} is already 0x{existing:08X}, not "
                             "0xFFFFFFFF - this ROM may already be corrected, or this offset is wrong "
                             "for your ECU; stopping rather than guessing")
        crc = self.m32r_checksum(size)
        new_word = (self.M32R_CRC_TARGET - crc - 1) & 0xFFFFFFFF
        struct.pack_into(">I", self.data, self.M32R_FIX_OFFSET, new_word)
        if not self.m32r_checksum_ok(size):
            raise ValueError("fixup did not produce a correct checksum - do not trust this ROM")

    # -- analysis ---------------------------------------------------------
    def diff(self, other: "Rom | bytes"):
        b = other.data if isinstance(other, Rom) else other
        n = min(len(self.data), len(b))
        spans, i = [], 0
        while i < n:
            if self.data[i] != b[i]:
                j = i
                while j < n and self.data[j] != b[j]:
                    j += 1
                spans.append((i, j))
                i = j
            else:
                i += 1
        return spans

    def modified_spans(self):
        return self.diff(self.original)

    def find_axes(self, min_len=8, max_len=32, dtype="u16"):
        """Find runs of strictly increasing values - likely RPM/load axes of fuel/ignition maps."""
        f, size = DT[dtype]
        out, i, n = [], 0, len(self.data) - size
        while i < n:
            run, prev = 0, None
            j = i
            while j <= n:
                v = struct.unpack_from(">" + f, self.data, j)[0]
                if prev is not None and v <= prev:
                    break
                prev, run, j = v, run + 1, j + size
            start = i
            if run > 1 and struct.unpack_from(">" + f, self.data, i)[0] == 0:
                start, run = i + size, run - 1  # padding zero before a real axis
            if min_len <= run <= max_len:
                vals = list(struct.unpack_from(f">{run}{f}", self.data, start))
                if vals[-1] > vals[0] * 1.5 and vals[0] < 20000:
                    out.append((start, run, vals))
            i += size * max(run, 1) + (start - i)
        return out
