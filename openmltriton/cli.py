"""Command line: python -m openmltriton --port COM5 <command>   (use --port sim for the simulator)"""
from __future__ import annotations

import argparse
import sys

from . import dtc, obd
from .rom import Rom, load_defs
from .transport import ELM327, Simulator, TransportError


def connect(port: str, protocol: str):
    t = Simulator() if port == "sim" else ELM327(port, protocol=protocol)
    t.open()
    return t


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="openmltriton")
    ap.add_argument("--port", default="sim", help="COM port of ELM327 adapter, or 'sim'")
    ap.add_argument("--protocol", default="0", help="ELM protocol: 0=auto, 3=ISO9141-2, 5=KWP fast, 6=CAN 11/500")
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("scan", help="identify adapter, protocol, ECU, supported PIDs")
    p = sub.add_parser("dtc", help="read stored (and pending) trouble codes"); p.add_argument("--pending", action="store_true")
    p = sub.add_parser("clear", help="clear codes + reset readiness"); p.add_argument("--yes", action="store_true")
    p = sub.add_parser("live", help="log live data")
    p.add_argument("--pids", default="0C,05,04,0B,11,0E,06,07,14", help="hex PIDs, comma separated")
    p.add_argument("--seconds", type=float, default=10); p.add_argument("--csv")
    p = sub.add_parser("raw", help="send raw hex request (research/sniffing)"); p.add_argument("hex")
    r = sub.add_parser("rom", help="ROM file tools")
    r.add_argument("action", choices=["info", "axes", "diff", "show", "set", "fixsum"])
    r.add_argument("file"); r.add_argument("--other"); r.add_argument("--defs"); r.add_argument("--map")
    r.add_argument("--scale-pct", type=float, help="multiply every cell by (1+pct/100)")
    r.add_argument("--out"); r.add_argument("--adjust-addr", type=lambda x: int(x, 0))
    a = ap.parse_args(argv)

    try:
        if a.cmd == "rom":
            return rom_cmd(a)
        t = connect(a.port, a.protocol)
        if a.cmd == "scan":
            print("transport:", t.describe())
            if hasattr(t, "protocol_name"): print("protocol:", t.protocol_name(), "| battery:", t.battery_voltage(), "V")
            print(obd.vehicle_info(t))
            print("supported PIDs:", " ".join(f"{p:02X}" for p in obd.supported_pids(t)))
        elif a.cmd == "dtc":
            codes = obd.read_dtcs(t, a.pending)
            for c in codes: print(c, dtc.lookup(c)["text"])
            if not codes: print("no codes")
        elif a.cmd == "clear":
            if not a.yes: print("add --yes to confirm (clearing also resets fuel trims/readiness)"); return 1
            obd.clear_dtcs(t); print("cleared")
        elif a.cmd == "live":
            pids = [int(x, 16) for x in a.pids.split(",")]
            print("\t".join(obd.PIDS[p].name for p in pids))
            obd.log_live(t, pids, a.seconds, a.csv, lambda r: print("\t".join(str(v) for v in r.values())))
        elif a.cmd == "raw":
            for resp in t.request(bytes.fromhex(a.hex)): print(resp.hex(" ").upper())
        t.close()
    except (TransportError, ValueError, OSError) as e:
        print("error:", e, file=sys.stderr); return 2
    return 0


def rom_cmd(a) -> int:
    rom = Rom.load(a.file)
    if a.action == "info":
        print(f"{len(rom.data)} bytes  sha256 {rom.sha256()[:16]}  sum32 0x{rom.sum32():08X}  sum16 0x{rom.sum16():04X}")
    elif a.action == "axes":
        for addr, n, vals in rom.find_axes(): print(f"0x{addr:06X} n={n} {vals[:4]}..{vals[-1]}")
    elif a.action == "diff":
        for s, e in rom.diff(Rom.load(a.other)): print(f"0x{s:06X}-0x{e:06X} ({e-s} bytes)")
    else:
        m = next((d for d in load_defs(a.defs) if d.name == a.map), None)
        if not m: print("map not found in defs"); return 1
        if a.action == "show":
            for row in rom.read_map(m): print(" ".join(f"{v:8.2f}" for v in row))
        elif a.action == "set":
            rom.write_map(m, [[v * (1 + a.scale_pct / 100) for v in row] for row in rom.read_map(m)])
            rom.save(a.out); print("saved", a.out)
    if a.action == "fixsum":
        rom.fix_sum32_zero(a.adjust_addr); rom.save(a.out); print("saved", a.out)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
