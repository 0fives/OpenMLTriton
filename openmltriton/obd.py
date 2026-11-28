"""SAE J1979 / OBD-II services: supported PIDs, live data, DTC read/clear, vehicle info."""
from __future__ import annotations

import csv
import time
from dataclasses import dataclass
from typing import Callable

from .transport import NoData, Transport


@dataclass(frozen=True)
class Pid:
    code: int
    name: str
    unit: str
    decode: Callable[[bytes], float]


def _a(b): return b[0]
def _ab(b): return (b[0] << 8) | b[1]


PIDS: dict[int, Pid] = {p.code: p for p in [
    Pid(0x04, "Engine load", "%", lambda b: _a(b) * 100 / 255),
    Pid(0x05, "Coolant temp", "C", lambda b: _a(b) - 40),
    Pid(0x06, "Short fuel trim B1", "%", lambda b: (_a(b) - 128) * 100 / 128),
    Pid(0x07, "Long fuel trim B1", "%", lambda b: (_a(b) - 128) * 100 / 128),
    Pid(0x0A, "Fuel pressure", "kPa", lambda b: _a(b) * 3),
    Pid(0x0B, "MAP", "kPa", lambda b: _a(b)),
    Pid(0x0C, "RPM", "rpm", lambda b: _ab(b) / 4),
    Pid(0x0D, "Speed", "km/h", lambda b: _a(b)),
    Pid(0x0E, "Timing advance", "deg", lambda b: _a(b) / 2 - 64),
    Pid(0x0F, "Intake air temp", "C", lambda b: _a(b) - 40),
    Pid(0x10, "MAF", "g/s", lambda b: _ab(b) / 100),
    Pid(0x11, "Throttle", "%", lambda b: _a(b) * 100 / 255),
    Pid(0x14, "O2 B1S1 voltage", "V", lambda b: _a(b) * 0.005),
    Pid(0x15, "O2 B1S2 voltage", "V", lambda b: _a(b) * 0.005),
    Pid(0x1F, "Run time", "s", lambda b: _ab(b)),
    Pid(0x21, "Distance with MIL", "km", lambda b: _ab(b)),
    Pid(0x2F, "Fuel level", "%", lambda b: _a(b) * 100 / 255),
    Pid(0x33, "Barometric pressure", "kPa", lambda b: _a(b)),
    Pid(0x42, "Control module voltage", "V", lambda b: _ab(b) / 1000),
    Pid(0x43, "Absolute load", "%", lambda b: _ab(b) * 100 / 255),
    Pid(0x44, "Commanded lambda", "", lambda b: _ab(b) / 32768),
    Pid(0x46, "Ambient temp", "C", lambda b: _a(b) - 40),
    Pid(0x5C, "Oil temp", "C", lambda b: _a(b) - 40),
]}
PID_BYTES = {0x04: 1, 0x05: 1, 0x06: 1, 0x07: 1, 0x0A: 1, 0x0B: 1, 0x0C: 2, 0x0D: 1, 0x0E: 1,
             0x0F: 1, 0x10: 2, 0x11: 1, 0x14: 2, 0x15: 2, 0x1F: 2, 0x21: 2, 0x2F: 1, 0x33: 1,
             0x42: 2, 0x43: 2, 0x44: 2, 0x46: 1, 0x5C: 1}


def _all(resp: list[bytes], expect: int) -> list[bytes]:
    """Every positive response: K-line cars answer in several lines, and several modules may reply."""
    good = [r for r in resp if r and r[0] == expect]
    if not good:
        raise NoData(f"no positive response 0x{expect:02X}")
    return good


def _first(resp: list[bytes], expect: int) -> bytes:
    return _all(resp, expect)[0]


def supported_pids(t: Transport) -> list[int]:
    found, base = set(), 0x00
    while base <= 0xC0:
        mask = 0
        for r in _all(t.request(bytes([0x01, base])), 0x41):
            mask |= int.from_bytes(r[2:6].ljust(4, b"\0"), "big")
        found.update(base + i + 1 for i in range(32) if mask & (1 << (31 - i)))
        if not mask & 1:
            break
        base += 0x20
    return sorted(p for p in found if p % 0x20 != 0)


def read_pid(t: Transport, pid: int) -> float:
    data = _first(t.request(bytes([0x01, pid])), 0x41)[2:]
    if len(data) < PID_BYTES[pid]:
        raise NoData(f"short reply for PID {pid:02X}")
    return PIDS[pid].decode(data)


def decode_dtc(code: int) -> str:
    letter = "PCBU"[(code >> 14) & 3]
    return f"{letter}{(code >> 12) & 3}{(code >> 8) & 0xF:X}{(code >> 4) & 0xF:X}{code & 0xF:X}"


def read_dtcs(t: Transport, pending: bool = False) -> list[str]:
    svc = 0x07 if pending else 0x03
    codes: list[str] = []
    for r in _all(t.request(bytes([svc])), svc + 0x40):
        body = r[1:]
        if len(body) % 2:  # CAN adds a count byte
            body = body[1:]
        for i in range(0, len(body), 2):
            value = int.from_bytes(body[i:i + 2], "big")
            if value and decode_dtc(value) not in codes:
                codes.append(decode_dtc(value))
    return codes


def clear_dtcs(t: Transport) -> None:
    _first(t.request(b"\x04"), 0x44)


def vehicle_info(t: Transport) -> dict[str, str]:
    info = {}
    for key, pid in (("VIN", 0x02), ("CAL_ID", 0x04)):
        try:
            # byte 2 is a message number (K-line) or item count (CAN); the text follows
            parts = sorted(_all(t.request(bytes([0x09, pid])), 0x49), key=lambda r: r[2:3])
            raw = b"".join(r[3:] for r in parts)
            info[key] = raw.replace(b"\0", b"").decode("ascii", "replace").strip() or "(unavailable)"
        except Exception:
            info[key] = "(unavailable)"
    return info


def log_live(t: Transport, pids: list[int], seconds: float, csv_path: str | None = None,
             on_row: Callable[[dict], None] | None = None) -> list[dict]:
    rows, end, w, f = [], time.time() + seconds, None, None
    if csv_path:
        f = open(csv_path, "w", newline="")
        w = csv.writer(f)
        w.writerow(["time_s"] + [PIDS[p].name for p in pids])
    t0 = time.time()
    try:
        while time.time() < end:
            row = {"time_s": round(time.time() - t0, 3)}
            for p in pids:
                try:
                    row[PIDS[p].name] = round(read_pid(t, p), 3)
                except NoData:
                    row[PIDS[p].name] = None
            rows.append(row)
            if w:
                w.writerow(row.values())
            if on_row:
                on_row(row)
    finally:
        if f:
            f.close()
    return rows
