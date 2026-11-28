"""Local web GUI. Run with:  python -m openmltriton.gui   (or double-click the launcher).

A tiny HTTP server on 127.0.0.1 serves the dashboard and a JSON API, then opens your browser.
Stdlib only (pyserial optional, needed for a real adapter). Works the same on macOS and Windows.
"""
from __future__ import annotations

import csv
import io
import json
import os
import shutil
import sys
import threading
import time
import webbrowser
from dataclasses import asdict
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlparse

from . import bootmode, dtc, klineread, manuals, obd, uds
from .rom import DT, Axis, MapDef, Rom
from .transport import ELM327, NoData, Simulator, TransportError


def resource_dir() -> str:
    base = getattr(sys, "_MEIPASS", None)  # set inside the packaged app
    if base:
        return os.path.join(base, "openmltriton", "web")
    return os.path.join(os.path.dirname(__file__), "web")


def data_dir() -> str:
    d = os.path.join(os.path.expanduser("~"), "OpenMLTriton")
    os.makedirs(d, exist_ok=True)
    return d


def manual_folders() -> list[str]:
    here = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    beside = os.path.dirname(os.path.abspath(sys.executable))
    return [os.path.join(data_dir(), "manuals"), os.path.join(here, "ML manual pack"),
            os.path.abspath(os.path.join(beside, "..", "..", "ML manual pack"))]


def list_ports() -> list[dict]:
    ports = [{"id": "sim", "label": "Simulator (no car needed)"},
             {"id": "sim-boot", "label": "Simulated bootloader (demo of ROM read)"},
             {"id": "sim-kline-ecu", "label": "Simulated K-line ECU (demo of the alternate protocol test)"}]
    try:
        from serial.tools import list_ports as lp
        for p in lp.comports():
            ports.append({"id": p.device, "label": f"{p.device} - {p.description}"})
    except ImportError:
        pass
    return ports


class State:
    def __init__(self):
        self.lock = threading.RLock()
        self.t = None
        self.rom: Rom | None = None
        self.defs: list[MapDef] = []
        self.live_thread = None
        self.live_stop = threading.Event()
        self.rows: list[dict] = []
        self.pids: list[int] = []
        self.live_error = ""
        self.dropped = 0
        self.log_path = ""
        self.rom_unsaved = False

    def need_t(self):
        if not self.t:
            raise TransportError("Not connected - choose a port and press Connect")
        return self.t

    def req(self, fn, *a):
        with self.lock:
            return fn(self.need_t(), *a)

    # -- live ---------------------------------------------------------
    def start_live(self, pids):
        self.stop_live()
        if not pids or any(p not in obd.PIDS for p in pids):
            raise ValueError("choose at least one known sensor")
        self.pids, self.rows, self.dropped, self.live_error = pids, [], 0, ""
        folder = os.path.join(data_dir(), "logs")
        os.makedirs(folder, exist_ok=True)
        self.log_path = os.path.join(folder, f"live_{time.strftime('%Y%m%d_%H%M%S')}.csv")
        self.live_stop.clear()
        self.live_thread = threading.Thread(target=self._live, daemon=True)
        self.live_thread.start()

    def stop_live(self):
        self.live_stop.set()
        if self.live_thread:
            self.live_thread.join(timeout=15)
        self.live_thread = None

    def live_running(self) -> bool:
        return bool(self.live_thread and self.live_thread.is_alive())

    def _live(self):
        t0 = time.time()
        try:
            with open(self.log_path, "w", newline="", encoding="utf-8") as fh:
                w = csv.writer(fh)
                w.writerow(["time_s"] + [obd.PIDS[p].name for p in self.pids])
                while not self.live_stop.is_set():
                    row = {"t": round(time.time() - t0, 2)}
                    for p in self.pids:
                        try:
                            with self.lock:
                                row[str(p)] = round(obd.read_pid(self.need_t(), p), 3)
                        except NoData:
                            row[str(p)] = None
                    w.writerow([row["t"]] + [row[str(p)] for p in self.pids])
                    fh.flush()
                    silent = all(row[str(p)] is None for p in self.pids)
                    self.live_error = "No data from the ECU - check the ignition is on" if silent else ""
                    self.rows.append(row)
                    if len(self.rows) > 5000:
                        del self.rows[:1000]
                        self.dropped += 1000
                    self.live_stop.wait(0.1)
        except Exception as e:  # unplugged adapter, full disk etc. must be shown, not lost
            self.live_error = f"Live data stopped: {e}"


S = State()
BOOT = {"running": False, "done": 0, "total": 0, "error": "", "file": "", "cancel": threading.Event()}


def open_boot_port(port: str, baud: int):
    if port == "sim-boot":
        from .simboot import FakeBootloader
        rom = bytes((i * 7 + 3) & 0xFF for i in range(0x80000))
        return FakeBootloader(rom)
    if port == "sim-kline-ecu":
        from .simboot import FakeKlineEcu
        return FakeKlineEcu()
    import serial
    return serial.Serial(port, baud, timeout=1)


def _boot_read(port, baud, unlock, size):
    BOOT.update(running=True, done=0, total=size // 256, error="", file="")
    BOOT["cancel"].clear()
    ser = None
    try:
        ser = open_boot_port(port, baud)
        def prog(a, b): BOOT.update(done=a, total=b)
        data = bootmode.read_rom(ser, size, unlock, prog, BOOT["cancel"])
        d = os.path.join(data_dir(), "backups")
        os.makedirs(d, exist_ok=True)
        fn = os.path.join(d, f"ecu_{time.strftime('%Y%m%d_%H%M%S')}.bin")
        with open(fn, "wb") as f:
            f.write(data)
        BOOT["file"] = fn
        if not S.rom_unsaved:  # never throw away unsaved edits
            S.rom = Rom(data, os.path.basename(fn))
    except Exception as e:
        BOOT["error"] = str(e) or e.__class__.__name__
    finally:
        if ser and hasattr(ser, "close"):
            ser.close()
        BOOT["running"] = False
LAST_SEEN = [0.0]
IDLE_EXIT_S = 180  # quit if the browser tab has been gone this long (background tabs are throttled)


def mapdef_from_json(d: dict) -> MapDef:
    if not isinstance(d, dict) or not str(d.get("name") or "").strip():
        raise ValueError("every map needs a name")
    d = {k: v for k, v in d.items() if k in MapDef.__dataclass_fields__}
    for k in ("x_axis", "y_axis"):
        if d.get(k):
            d[k] = Axis(**d[k])
    m = MapDef(**d)

    def whole(v, low):
        return isinstance(v, int) and not isinstance(v, bool) and v >= low

    if not (whole(m.address, 0) and whole(m.rows, 1) and whole(m.cols, 1) and m.rows * m.cols <= 10000):
        raise ValueError(f"{m.name}: address, rows and cols must be whole numbers (rows/cols at least 1)")
    if m.dtype not in DT or m.endian not in ("<", ">"):
        raise ValueError(f"{m.name}: unknown data type")
    if not isinstance(m.scale, (int, float)) or m.scale == 0 or not isinstance(m.offset, (int, float)):
        raise ValueError(f"{m.name}: scale must be a non-zero number and offset a number")
    for ax in (m.x_axis, m.y_axis):
        if ax and (ax.dtype not in DT or not whole(ax.address, 0) or not whole(ax.count, 1)):
            raise ValueError(f"{m.name}: bad axis definition")
    return m


def maps_path() -> str:
    return os.path.join(data_dir(), "maps.json")


def save_maps():
    tmp = maps_path() + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump([asdict(m) for m in S.defs], fh, indent=1)
    os.replace(tmp, maps_path())


def load_maps():
    try:
        with open(maps_path(), encoding="utf-8") as fh:
            S.defs = [mapdef_from_json(d) for d in json.load(fh)]
    except FileNotFoundError:
        pass
    except Exception as e:  # keep the bad file for the user and start with an empty list
        os.replace(maps_path(), maps_path() + ".broken")
        if sys.stderr:
            print("could not load maps:", e, file=sys.stderr)


def find_def(name: str) -> MapDef:
    for m in S.defs:
        if m.name == name:
            return m
    raise ValueError(f"unknown map {name}")


FLASH_REASON = ("Changing the ECU is turned off on purpose - nothing below this message can erase or write to it. "
                "They need the ECU specially wired up and switched into a mode made for copying its memory, "
                "which is different from how it's normally plugged in. Try this on a spare ECU first if you can.")


CHANGES_STATE = {"/api/quit", "/api/connect", "/api/disconnect", "/api/clear", "/api/raw",
                 "/api/uds/session", "/api/uds/sweep", "/api/live/start",
                 "/api/live/stop", "/api/boot/probe", "/api/boot/probe_kline", "/api/boot/read_probe",
                 "/api/boot/read", "/api/boot/cancel", "/api/rom/load",
                 "/api/rom/maps/save", "/api/rom/maps/delete", "/api/rom/maps/import", "/api/rom/map/write",
                 "/api/rom/fixsum", "/api/rom/revert"}


# ------------------------------------------------------------------ API
def api(method: str, path: str, q: dict, body: bytes, headers) -> tuple[int, str, bytes]:
    def J(obj, code=200): return code, "application/json", json.dumps(obj).encode()
    js = lambda: json.loads(body or b"{}")

    if path in CHANGES_STATE and method != "POST":
        return J({"error": "use POST"}, 405)
    if path == "/api/log":
        lines = [f"OpenMLTriton diagnostic log {time.strftime('%Y-%m-%d %H:%M:%S')}", f"python {sys.version.split()[0]} {sys.platform}"]
        if S.t:
            lines.append(f"transport: {S.t.describe()} {getattr(S.t, 'version', '')} baud={getattr(S.t, 'baud', '')}")
            lines += getattr(S.t, "log", [])[-400:]
        else:
            lines.append("not connected")
        text = "\n".join(lines)
        with open(os.path.join(data_dir(), "diagnostic-log.txt"), "w", encoding="utf-8") as f:
            f.write(text)
        return 200, "text/plain", text.encode()
    if path == "/api/boot/probe":
        a = js()
        ser = open_boot_port(a["port"], int(a.get("baud", 57600)))
        try:
            frame = bytes.fromhex(a["unlock"]) if a.get("unlock") else None
            return J(bootmode.probe(ser, frame))
        finally:
            if hasattr(ser, "close"):
                ser.close()
    if path == "/api/boot/probe_kline":
        a = js()
        ser = open_boot_port(a["port"], bootmode.KlineClient.BAUD)
        try:
            return J(bootmode.probe_kline(ser))
        finally:
            if hasattr(ser, "close"):
                ser.close()
    if path == "/api/boot/read_probe":
        a = js()
        ser = open_boot_port(a["port"], bootmode.KlineClient.BAUD)
        try:
            reply = klineread.read_memory_chunk(ser, int(a.get("address", "0x8000"), 0),
                                                int(a.get("length", 128)))
            return J({"sent": "one unauthenticated memory-read request, no key", "reply": reply.hex(" ").upper(),
                     "answered": bool(reply)})
        finally:
            if hasattr(ser, "close"):
                ser.close()
    if path == "/api/boot/read":
        a = js()
        if BOOT["running"]:
            raise ValueError("a read is already running")
        if int(a["size"]) not in (0x80000, 0xC0000, 0x100000):
            raise ValueError("unsupported ROM size")
        frame = bytes.fromhex(a["unlock"]) if a.get("unlock") else None
        BOOT.update(running=True, done=0, error="", file="")
        threading.Thread(target=_boot_read, args=(a["port"], int(a.get("baud", 57600)), frame, int(a["size"])), daemon=True).start()
        return J({"ok": True})
    if path == "/api/boot/progress":
        return J({k: v for k, v in BOOT.items() if k != "cancel"})
    if path == "/api/boot/cancel":
        BOOT["cancel"].set()
        return J({"ok": True})
    if path == "/api/quit":
        threading.Timer(0.3, lambda: os._exit(0)).start()
        return J({"ok": True})
    if path == "/api/ports":
        return J(list_ports())
    if path == "/api/connect":
        a = js()
        S.stop_live()
        with S.lock:
            if S.t:
                S.t.close()
            S.t = None
        if a["port"] == "sim-boot":
            raise ValueError("The simulated bootloader is only for the ECU read / write tab")
        t = Simulator() if a["port"] == "sim" else ELM327(a["port"], protocol=a.get("protocol", "0"))
        t.open()
        S.t = t
        return J({"ok": True})
    if path == "/api/disconnect":
        S.stop_live()
        if S.t:
            S.t.close()
        S.t = None
        return J({"ok": True})
    if path == "/api/status":
        d = {"connected": bool(S.t), "transport": S.t.describe() if S.t else None,
             "live": S.live_running(), "rom": bool(S.rom), "unsaved": S.rom_unsaved}
        if isinstance(S.t, ELM327) and not S.live_running():
            try:
                with S.lock:
                    d["protocol"], d["battery"] = S.t.protocol_name(), S.t.battery_voltage()
            except (TransportError, OSError, AttributeError):
                d["protocol"] = "adapter not responding - disconnect and reconnect"
        return J(d)
    if path == "/api/scan":
        with S.lock:
            t = S.need_t()
            info = obd.vehicle_info(t)
            pids = obd.supported_pids(t)
        return J({"info": info, "pids": [{"id": p, "name": obd.PIDS[p].name if p in obd.PIDS else f"PID {p:02X}",
                                          "unit": obd.PIDS[p].unit if p in obd.PIDS else "",
                                          "known": p in obd.PIDS} for p in pids]})
    if path == "/api/dtc":
        try:
            stored = S.req(obd.read_dtcs, False)
        except NoData:  # silence is NOT the same as "no faults"
            raise TransportError("The ECU did not answer the code request - check the ignition is on") from None
        try:
            pending = S.req(obd.read_dtcs, True)
        except TransportError:
            pending = []
        return J([dict(dtc.lookup(c), pending=False) for c in stored] +
                 [dict(dtc.lookup(c), pending=True) for c in pending])
    if path == "/api/dtc/search":
        return J(dtc.search(q.get("q", [""])[0]))
    if path == "/api/clear":
        S.req(obd.clear_dtcs)
        return J({"ok": True})
    if path == "/api/raw":
        resp = S.req(lambda t, h: t.request(bytes.fromhex(h)), js()["hex"])
        return J([r.hex(" ").upper() for r in resp])
    if path == "/api/uds/session":
        return J({"status": S.req(uds.open_session)})
    if path == "/api/uds/sweep":
        a = js()
        dids = [int(x, 16) for x in a.get("dids", [])]
        if not 0 < len(dids) <= 64:
            raise ValueError("choose between 1 and 64 identifiers at a time, so the car's bus is never flooded")
        with S.lock:
            t = S.need_t()
            results = uds.sweep(t, dids, delay_each=lambda: time.sleep(0.05))
        return J(results)
    if path == "/api/uds/common":
        return J([{"did": f"{k:04X}", "label": v} for k, v in uds.COMMON_DIDS.items()])
    if path == "/api/live/start":
        S.need_t()
        S.start_live([int(p) for p in js()["pids"]])
        return J({"ok": True})
    if path == "/api/live/stop":
        S.stop_live()
        return J({"ok": True})
    if path == "/api/live":
        since = int(q.get("since", ["0"])[0])
        rows = S.rows[max(since - S.dropped, 0):]
        return J({"rows": rows, "next": S.dropped + len(S.rows), "running": S.live_running(),
                  "error": S.live_error, "file": S.log_path,
                  "meta": {str(p): {"name": obd.PIDS[p].name, "unit": obd.PIDS[p].unit}
                           for p in S.pids if p in obd.PIDS}})
    if path == "/api/live.csv":
        if S.log_path and os.path.isfile(S.log_path):
            with open(S.log_path, "rb") as fh:  # the complete log, not only what is in memory
                return 200, "text/csv", fh.read()
        return 200, "text/csv", b"time_s\n"

    # ---- ROM
    if path == "/api/rom/load":
        if not 0 < len(body) <= 8 * 1024 * 1024:
            raise ValueError("choose a ROM file between 1 byte and 8 MB")
        S.rom = Rom(body, unquote(headers.get("X-Filename", "rom.bin")))
        S.rom_unsaved = False
        return J(rom_info())
    if path == "/api/rom/info":
        return J(rom_info())
    if path == "/api/rom/download":
        need_rom()
        S.rom_unsaved = False
        return 200, "application/octet-stream", bytes(S.rom.data)
    if path == "/api/rom/axes":
        need_rom()
        return J([{"address": a, "count": n, "values": v} for a, n, v in S.rom.find_axes()][:200])
    if path == "/api/rom/diff":
        need_rom()
        return J([{"start": s, "end": e} for s, e in S.rom.modified_spans()][:500])
    if path == "/api/rom/hex":
        need_rom()
        a, n = int(q["addr"][0], 0), 256
        return J({"addr": a, "bytes": S.rom.data[a:a + n].hex()})
    if path == "/api/rom/maps":
        return J([asdict(m) for m in S.defs])
    if path == "/api/rom/maps/save":
        m = mapdef_from_json(js())
        S.defs = [d for d in S.defs if d.name != m.name] + [m]
        save_maps()
        return J({"ok": True})
    if path == "/api/rom/maps/delete":
        S.defs = [d for d in S.defs if d.name != js()["name"]]
        save_maps()
        return J({"ok": True})
    if path == "/api/rom/maps/import":
        items = js()
        if not isinstance(items, list):
            raise ValueError("a definitions file must contain a list of maps")
        new = {m.name: m for m in map(mapdef_from_json, items)}
        S.defs = [d for d in S.defs if d.name not in new] + list(new.values())
        save_maps()
        return J({"ok": True, "count": len(new)})
    if path == "/api/rom/maps/export":
        return 200, "application/json", json.dumps([asdict(m) for m in S.defs], indent=1).encode()
    if path == "/api/rom/map":
        need_rom()
        m = find_def(q["name"][0])
        x = S.rom.axis_values(m.x_axis) if m.x_axis else None
        y = S.rom.axis_values(m.y_axis) if m.y_axis else None
        orig = Rom(S.rom.original)
        return J({"def": asdict(m), "table": S.rom.read_map(m), "original": orig.read_map(m), "x": x, "y": y})
    if path == "/api/rom/map/write":
        need_rom()
        a = js()
        S.rom.write_map(find_def(a["name"]), a["table"])
        S.rom_unsaved = bool(S.rom.modified_spans())
        return J(rom_info())
    if path == "/api/rom/fixsum":
        need_rom()
        a = js()
        if a.get("scheme") == "mitsubishi_m32r":
            S.rom.fix_m32r_checksum()
        else:
            S.rom.fix_sum32_zero(int(a["address"], 0))
        S.rom_unsaved = True
        return J(rom_info())
    if path == "/api/rom/revert":
        need_rom()
        S.rom.data = bytearray(S.rom.original)
        S.rom_unsaved = False
        return J(rom_info())

    # ---- manuals
    if path == "/api/manual/list":
        return J([{k: d[k] for k in ("name", "size", "searchable")} for d in manuals.pdfs(manual_folders())])
    if path == "/api/manual/search":
        return J(manuals.search(manual_folders(), q.get("q", [""])[0]))

    # ---- flash
    if path == "/api/flash/status":
        return J({"available": False, "reason": FLASH_REASON})
    return J({"error": "not found"}, 404)


def need_rom():
    if not S.rom:
        raise ValueError("No ROM loaded - open one in the ROM Tuner tab")


def rom_info():
    r = S.rom
    if not r:
        return {"loaded": False}
    out = {"loaded": True, "name": r.name, "size": len(r.data), "sha256": r.sha256()[:16],
           "sum32": f"0x{r.sum32():08X}", "sum16": f"0x{r.sum16():04X}",
           "changed_bytes": sum(e - s for s, e in r.modified_spans())}
    try:
        out["m32r_checksum_ok"] = r.m32r_checksum_ok()
    except ValueError:
        out["m32r_checksum_ok"] = None  # ROM too small for this scheme to even apply
    return out


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def _serve(self, method):
        u = urlparse(self.path)
        LAST_SEEN[0] = time.time()
        # Block other websites / DNS-rebinding from driving the local API.
        host = (self.headers.get("Host") or "").split(":")[0]
        origin = self.headers.get("Origin")
        if host not in ("127.0.0.1", "localhost") or (origin and urlparse(origin).hostname not in ("127.0.0.1", "localhost")):
            self.send_response(403); self.end_headers(); return
        n = int(self.headers.get("Content-Length") or 0)
        if method == "GET" and u.path == "/manual":
            return self._send_manual(parse_qs(u.query).get("name", [""])[0])
        if method == "POST" and u.path == "/api/manual/add":
            return self._add_manual(unquote(self.headers.get("X-Filename", "")), n)
        body = self.rfile.read(n) if n else b""
        try:
            if u.path.startswith("/api/"):
                code, ctype, out = api(method, u.path, parse_qs(u.query), body, self.headers)
            else:
                name = "index.html" if u.path in ("/", "") else u.path.lstrip("/")
                fp = os.path.normpath(os.path.join(resource_dir(), name))
                if not fp.startswith(os.path.normpath(resource_dir())) or not os.path.isfile(fp):
                    code, ctype, out = 404, "text/plain", b"not found"
                else:
                    with open(fp, "rb") as f:
                        code, out = 200, f.read()
                    ctype = "text/html; charset=utf-8" if fp.endswith(".html") else "application/octet-stream"
        except Exception as e:  # always answer, so the dashboard can show what went wrong
            code, ctype, out = 400, "application/json", json.dumps({"error": str(e) or e.__class__.__name__}).encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(out)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(out)

    def _reply(self, code, obj):
        out = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)

    def _send_manual(self, name):
        doc = next((d for d in manuals.pdfs(manual_folders()) if d["name"] == name), None)  # only listed files
        if not doc:
            return self._reply(404, {"error": "manual not found"})
        self.send_response(200)
        self.send_header("Content-Type", "application/pdf")
        self.send_header("Content-Length", str(doc["size"]))
        self.end_headers()
        with open(doc["path"], "rb") as fh:
            try:
                shutil.copyfileobj(fh, self.wfile, 1 << 20)
            except (BrokenPipeError, ConnectionError):
                pass  # the browser tab was closed

    def _add_manual(self, name, length):
        name = os.path.basename(name.replace("\\", "/"))
        if not name.lower().endswith((".pdf", ".idx.gz")) or not 0 < length <= 1 << 30:
            self.close_connection = True
            return self._reply(400, {"error": "choose .pdf or .idx.gz files"})
        folder = manual_folders()[0]
        os.makedirs(folder, exist_ok=True)
        part = os.path.join(folder, name + ".part")
        left = length
        with open(part, "wb") as fh:
            while left:
                chunk = self.rfile.read(min(left, 1 << 20))
                if not chunk:
                    break
                fh.write(chunk)
                left -= len(chunk)
                LAST_SEEN[0] = time.time()
        if left:
            os.remove(part)
            return self._reply(400, {"error": "upload was interrupted"})
        os.replace(part, os.path.join(folder, name))
        return self._reply(200, {"ok": True})

    def do_GET(self): self._serve("GET")
    def do_POST(self): self._serve("POST")


def main(open_browser: bool = True, port: int = 0):
    srv = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    url = f"http://127.0.0.1:{srv.server_address[1]}/"
    if sys.stdout:
        print("OpenMLTriton running at", url)
    load_maps()
    LAST_SEEN[0] = time.time()

    def watchdog():
        last = time.time()
        while True:
            time.sleep(10)
            now = time.time()
            if now - last > 30:  # computer was asleep: give the browser time to check in again
                LAST_SEEN[0] = now
            last = now
            busy = S.rom_unsaved or BOOT["running"] or S.live_running()
            if not busy and now - LAST_SEEN[0] > IDLE_EXIT_S:
                os._exit(0)
    threading.Thread(target=watchdog, daemon=True).start()
    if open_browser:
        threading.Timer(0.5, lambda: webbrowser.open(url)).start()
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        S.stop_live()


if __name__ == "__main__":
    main()
