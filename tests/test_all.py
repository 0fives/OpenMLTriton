import json, os, struct, sys, tempfile, time, unittest
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.dirname(os.path.dirname(__file__)))
from openmltriton import gui, obd, uds
from openmltriton.flash import FlashError, FlashKernel, SafeFlasher
from openmltriton.rom import Axis, MapDef, Rom
from openmltriton.transport import NoData, Simulator, parse_elm_reply


class Obd(unittest.TestCase):
    def test_dtc_roundtrip_and_clear(self):
        s = Simulator()
        self.assertEqual(obd.read_dtcs(s), ["P0171", "P0301"])
        obd.clear_dtcs(s)
        self.assertEqual(obd.read_dtcs(s), [])

    def test_supported_and_live(self):
        s = Simulator()
        self.assertIn(0x0C, obd.supported_pids(s))
        self.assertTrue(700 < obd.read_pid(s, 0x0C) < 1000)
        self.assertAlmostEqual(obd.read_pid(s, 0x05), 88, 1)

    def test_decode_dtc(self):
        self.assertEqual(obd.decode_dtc(0x0171), "P0171")
        self.assertEqual(obd.decode_dtc(0xC123), "U0123")

    def test_elm_parse(self):
        self.assertEqual(parse_elm_reply("SEARCHING...\r41 0C 1A F8\r"), [bytes.fromhex("410C1AF8")])
        self.assertEqual(parse_elm_reply("014\r0:49020157\r1:4A4B4C"), [bytes.fromhex("490201574A4B4C")])
        with self.assertRaises(NoData): parse_elm_reply("NO DATA")

    def test_log(self):
        rows = obd.log_live(Simulator(), [0x0C, 0x05], 0.05)
        self.assertTrue(rows and "RPM" in rows[0])


class DtcT(unittest.TestCase):
    def test_offline_lookup(self):
        from openmltriton import dtc
        self.assertEqual(dtc.lookup("p0201")["text"], "No. 1 injector system")
        self.assertIn("Random", dtc.lookup("P0300")["also"])          # Mitsubishi and standard differ
        self.assertEqual(dtc.lookup("P0171")["source"], "Standard OBD-II")
        self.assertEqual(dtc.lookup("P1400")["source"], "Unverified third-party")
        self.assertEqual(dtc.lookup("P1999")["source"], "Not in offline list")
        self.assertTrue(any(r["code"] == "P0201" for r in dtc.search("injector")))
        for code in list(dtc.MITSUBISHI) + list(dtc.STANDARD) + list(dtc.UNVERIFIED):
            self.assertRegex(code, r"^[PCBU][0-3][0-9A-F]{3}$")


class RomT(unittest.TestCase):
    def make(self):
        d = bytearray(4096)
        struct.pack_into(">8H", d, 0x100, 800, 1200, 1600, 2000, 2800, 3600, 4800, 6000)
        for i in range(16): d[0x200 + i] = 10 + i
        return Rom(bytes(d))

    def test_axes_found(self):
        self.assertTrue(any(a == 0x100 for a, _, _ in self.make().find_axes()))

    def test_map_edit_and_limits(self):
        r = self.make()
        m = MapDef("ign", 0x200, 4, 4, "u8", 0.5, -10, "deg", min=-10, max=30)
        before = r.read_map(m)
        r.write_map(m, [[v + 1 for v in row] for row in before])
        self.assertAlmostEqual(r.read_map(m)[0][0], before[0][0] + 1)
        with self.assertRaises(ValueError): r.write_map(m, [[99] * 4] * 4)
        self.assertEqual(r.modified_spans(), [(0x200, 0x210)])

    def test_checksum_fix(self):
        r = self.make(); r.fix_sum32_zero(0xFFC); self.assertEqual(r.sum32(), 0)

    def test_m32r_checksum_fix_and_refuses_to_overwrite(self):
        size = ((Rom.M32R_HEADER_OFFSET + 22) // Rom.M32R_PAGE + 1) * Rom.M32R_PAGE
        r = Rom(bytes((i * 11) & 0xFF for i in range(size)))
        r.data[Rom.M32R_FIX_OFFSET:Rom.M32R_FIX_OFFSET + 4] = b"\xFF\xFF\xFF\xFF"
        self.assertFalse(r.m32r_checksum_ok())
        r.fix_m32r_checksum()
        self.assertTrue(r.m32r_checksum_ok())
        with self.assertRaises(ValueError):
            r.fix_m32r_checksum()  # the word is no longer 0xFFFFFFFF - must refuse, not guess again


class Dummy(FlashKernel):
    rom_size = 16
    def __init__(self): self.mem = bytes(16)
    def identify(self): return "SIM"
    def read_rom(self, p): return self.mem
    def write_rom(self, d, p): self.mem = d


class FlashT(unittest.TestCase):
    def test_flow(self):
        k = Dummy(); f = SafeFlasher(k, tempfile.mkdtemp(), battery_v=lambda: 13.5)
        rom = Rom(b"\x01" * 16)
        with self.assertRaises(FlashError): f.write(rom, "nope")
        f.write(rom, "I-HAVE-A-VERIFIED-STOCK-BACKUP"); self.assertEqual(k.mem, b"\x01" * 16)
        f2 = SafeFlasher(Dummy(), tempfile.mkdtemp(), battery_v=lambda: 11.0)
        with self.assertRaises(FlashError): f2.write(rom, "I-HAVE-A-VERIFIED-STOCK-BACKUP")


class ReviewT(unittest.TestCase):
    """Regressions found while reviewing the program for use on a real car."""

    class Fixed:
        def __init__(self, text): self.text = text
        def request(self, payload): return parse_elm_reply(self.text)

    def test_clear_reply_is_not_mistaken_for_length_line(self):
        self.assertEqual(parse_elm_reply("44"), [b"\x44"])
        obd.clear_dtcs(self.Fixed("44"))

    def test_kline_multi_line_codes(self):
        t = self.Fixed("43 01 71 03 01 01 15\r43 04 20 00 00 00 00")
        self.assertEqual(obd.read_dtcs(t), ["P0171", "P0301", "P0115", "P0420"])

    def test_can_padding_and_kline_vin(self):
        self.assertEqual(parse_elm_reply("008\r0:430301710301\r1:04200000000000"),
                         [bytes.fromhex("4303017103010420")])
        t = self.Fixed("49 02 02 42 43 44 45\r49 02 01 00 00 00 41\r49 02 03 46 47 48 49")
        self.assertEqual(obd.vehicle_info(t)["VIN"], "ABCDEFGHI")

    def test_bad_input_is_refused(self):
        r = Rom(bytes(64))
        with self.assertRaises(ValueError): r.write_map(MapDef("m", 63, 2, 2), [[1, 1], [1, 1]])
        with self.assertRaises(ValueError): r.write_map(MapDef("m", 0), [[float("nan")]])
        with self.assertRaises(ValueError): r.fix_sum32_zero(-4)
        for bad in ({"name": "x", "address": None}, {"name": "x", "address": 0, "scale": 0},
                    {"name": "", "address": 0}, {"name": "x", "address": 0, "rows": 0}):
            with self.assertRaises(ValueError): gui.mapdef_from_json(bad)


class ApiT(unittest.TestCase):
    """Drive the whole API the way the dashboard does, with files in a temporary home folder."""

    def setUp(self):
        self.home = tempfile.mkdtemp()
        self.old = gui.data_dir
        gui.data_dir = lambda: self.home
        gui.S.__init__()

    def tearDown(self):
        gui.S.stop_live()
        gui.data_dir = self.old

    def call(self, path, body=None, method="POST", q=None, raw=None):
        data = raw if raw is not None else json.dumps(body or {}).encode()
        code, _, out = gui.api(method, path, q or {}, data, {})
        return code, out

    def test_full_flow(self):
        self.assertEqual(self.call("/api/quit", method="GET")[0], 405)
        self.call("/api/connect", {"port": "sim"})
        self.assertIn(b"P0171", self.call("/api/dtc")[1])
        self.call("/api/live/start", {"pids": [12, 5]})
        time.sleep(0.5)
        live = json.loads(self.call("/api/live")[1])
        self.assertTrue(live["running"] and live["rows"])
        self.call("/api/live/stop")
        self.assertIn(b"RPM", self.call("/api/live.csv")[1])
        self.call("/api/rom/load", raw=bytes(256))
        self.call("/api/rom/maps/save", {"name": "m", "address": 0, "rows": 2, "cols": 2})
        self.call("/api/rom/map/write", {"name": "m", "table": [[1, 2], [3, 4]]})
        self.assertTrue(gui.S.rom_unsaved)
        self.assertEqual(self.call("/api/rom/download")[1][:4], b"\x01\x02\x03\x04")
        self.assertFalse(gui.S.rom_unsaved)
        gui.S.defs = []
        gui.load_maps()
        self.assertEqual([m.name for m in gui.S.defs], ["m"])  # definitions survive a restart


class ManualT(unittest.TestCase):
    def test_search_uses_the_index(self):
        import gzip
        from openmltriton import manuals
        folder = tempfile.mkdtemp()
        pdf = os.path.join(folder, "Book.pdf")
        with open(pdf, "wb") as fh:
            fh.write(b"%PDF-1.4 test")
        with gzip.open(pdf[:-4] + ".idx.gz", "wt", encoding="utf-8") as fh:
            fh.write(f"OMLIDX1\t3\t{os.path.getsize(pdf)}\n0\tNothing here\n2\tCheck the Brake Pad wear. brake pad limit\n")
        hits = manuals.search([folder], "brake pad")
        self.assertEqual([(h["name"], h["page"], h["count"]) for h in hits], [("Book.pdf", 3, 2)])
        self.assertEqual(manuals.search([folder], "br"), [])
        with open(pdf, "ab") as fh:
            fh.write(b"changed")
        self.assertEqual(manuals.search([folder], "brake pad"), [])  # stale index ignored


class OfflineT(unittest.TestCase):
    def test_nothing_is_loaded_from_the_internet(self):
        import re
        with open(os.path.join(ROOT, "openmltriton", "web", "index.html"), encoding="utf-8") as fh:
            page = fh.read()
        self.assertIsNone(re.search(r"""(src|href)=["']https?:|url\(\s*["']?https?:|@import|fetch\(["']https?:""", page))
        self.assertTrue(os.path.isfile(os.path.join(ROOT, "vendor", "serial", "__init__.py")))


if __name__ == "__main__":
    unittest.main()


class FakeElm:
    """Mimics an ELM327 on a serial port, including slow K-line init text and CAN multi-frame."""
    REPLIES = {"ATZ": "\r\rELM327 v1.5\r\r>", "ATI": "ELM327 v1.5\r\r>",
               "0100": "SEARCHING...\rBUS INIT: OK\r41 00 BE 3E B8 11\r\r>", "0120": "41 20 80 00 00 01\r\r>",
               "0140": "41 40 00 00 00 00\r\r>", "010C": "41 0C 1A F8\r\r>", "03": "43 01 71 03 01\r\r>",
               "0902": "014\r0: 49 02 01 4D 4D 43\r1: 4A 4E 4B 42 34 30 58\r\r>", "04": "44\r\r>", "ATDP": "ISO 9141-2\r\r>"}

    def __init__(self, port, baud, timeout=0):
        self.baud, self.buf, self.out = baud, b"", b""
    def reset_input_buffer(self): self.out = b""
    def write(self, b):
        c = b.decode().strip()
        self.out = (self.REPLIES.get(c, "OK\r\r>") if self.baud == 115200 else "\x00\xff garbage").encode()
    def read(self, n):
        d, self.out = self.out[:n], self.out[n:]
        return d
    def close(self): pass


class ElmT(unittest.TestCase):
    def test_real_adapter_path(self):
        import types
        from openmltriton.transport import ELM327
        sys.modules["serial"] = types.SimpleNamespace(Serial=FakeElm)
        try:
            t = ELM327("FAKE", timeout=0.3)
            t.open()
            self.assertEqual(t.baud, 115200)  # autodetected past 38400 garbage
            self.assertIn(0x0C, obd.supported_pids(t))
            self.assertAlmostEqual(obd.read_pid(t, 0x0C), 1726.0)
            self.assertEqual(obd.read_dtcs(t), ["P0171", "P0301"])
            self.assertEqual(obd.vehicle_info(t)["VIN"], "MMCJNKB40X")
            self.assertTrue(t.log)
        finally:
            del sys.modules["serial"]


from openmltriton.simboot import FakeBootloader


class UdsT(unittest.TestCase):
    def test_session_and_sweep(self):
        s = Simulator()
        self.assertIn("session open", uds.open_session(s))
        rows = {r["did"]: r for r in uds.sweep(s, [0xF190, 0xF18C, 0x1234])}
        self.assertTrue(rows[0xF190]["ok"])
        self.assertEqual(rows[0xF190]["label"], "VIN")
        self.assertIn("MMCJNKB40X", rows[0xF190]["text"])
        self.assertFalse(rows[0x1234]["ok"])  # not every identifier exists on every ECU
        self.assertTrue(rows[0x1234]["detail"])

    def test_never_sends_write_or_actuator_services(self):
        with open(os.path.join(ROOT, "openmltriton", "uds.py"), encoding="utf-8") as fh:
            src = fh.read()
        code = src.split('"""', 2)[2]
        for forbidden in ("0x2E", "0x30,", "bytes([0x31", "0x34", "0x36", "0x37", "WriteData", "IoControl", "RoutineControl"):
            self.assertNotIn(forbidden, code)

    def test_api_requires_a_short_list(self):
        self.home = tempfile.mkdtemp()
        old = gui.data_dir
        gui.data_dir = lambda: self.home
        gui.S.__init__()
        try:
            gui.S.t = Simulator()
            with self.assertRaises(ValueError):
                gui.api("POST", "/api/uds/sweep", {}, json.dumps({"dids": []}).encode(), {})
            with self.assertRaises(ValueError):
                gui.api("POST", "/api/uds/sweep", {}, json.dumps({"dids": [f"{i:04X}" for i in range(65)]}).encode(), {})
            code, _, out = gui.api("POST", "/api/uds/sweep", {}, json.dumps({"dids": ["F190"]}).encode(), {})
            self.assertEqual(code, 200)
            self.assertIn(b"VIN", out)
        finally:
            gui.S.t = None
            gui.data_dir = old


class BootT(unittest.TestCase):
    def test_probe_and_read(self):
        from openmltriton import bootmode as bm
        rom = bytes((i * 7) & 0xFF for i in range(256 * 8))
        r = bm.probe(FakeBootloader(rom))
        self.assertTrue(r["synced"]); self.assertEqual(r["version"], "VER.1.23"); self.assertFalse(r["unlocked"])
        self.assertTrue(bm.probe(FakeBootloader(rom), FakeBootloader.UNLOCK)["unlocked"])
        with self.assertRaises(bm.BootError): bm.read_rom(FakeBootloader(rom), len(rom))            # locked, no frame
        with self.assertRaises(bm.BootError): bm.read_rom(FakeBootloader(rom), len(rom), b"\xF5" + bytes(16))  # wrong frame
        self.assertEqual(bm.read_rom(FakeBootloader(rom), len(rom), FakeBootloader.UNLOCK), rom)
        self.assertFalse(bm.probe(FakeBootloader(rom, synced=False))["synced"])

    def test_module_is_read_only(self):
        with open(os.path.join(os.path.dirname(os.path.dirname(__file__)), "openmltriton", "bootmode.py")) as fh:
            src = fh.read()
        code = src.split('"""', 2)[2]  # ignore the docstring
        for forbidden in ("0x41", "0xA7", "0x20", "ERASE", "WRITE_PAGE", "0x34", "0x36", "0x31"):
            self.assertNotIn(forbidden, code)

    def test_kline_probe_identifies_without_sending_a_key(self):
        from openmltriton import bootmode as bm
        from openmltriton.simboot import FakeKlineEcu
        r = bm.probe_kline(FakeKlineEcu())
        self.assertTrue(r["answered"])
        self.assertEqual(r["ecu_id"], "01 02 03 04 05")
        self.assertEqual(r["seed"], "12 34 56 78")
        self.assertIn("not be guessed", r["note"])
        # it never gets a locked/unlocked verdict, because it never sends a key
        self.assertNotIn("unlocked", r)

    def test_kline_probe_handles_silence(self):
        from openmltriton import bootmode as bm

        class Deaf:
            def write(self, data): pass
            def read(self, n): return b""

        r = bm.probe_kline(Deaf())
        self.assertFalse(r["answered"])
        self.assertIn("hint", r)


class FakeSerial:
    def __init__(self, reply: bytes = b""):
        self.written = b""
        self.reply = reply

    def write(self, data: bytes):
        self.written += data

    def read(self, n: int) -> bytes:
        d, self.reply = self.reply[:n], self.reply[n:]
        return d


class ReadProbeT(unittest.TestCase):
    def test_builds_the_expected_frame(self):
        from openmltriton import klineread
        ser = FakeSerial()
        klineread.read_memory_chunk(ser, 0x8000, 64)
        self.assertEqual(ser.written, bytes.fromhex("80 10 F0 07 A0 00 20 00 80 00 3F 06".replace(" ", "")))

    def test_returns_whatever_arrives_including_silence(self):
        from openmltriton import klineread
        self.assertEqual(klineread.read_memory_chunk(FakeSerial(), 0), b"")
        self.assertEqual(klineread.read_memory_chunk(FakeSerial(b"\x7F\xA0\x11"), 0), b"\x7F\xA0\x11")

    def test_validates_bounds(self):
        from openmltriton import klineread
        with self.assertRaises(ValueError):
            klineread.read_memory_chunk(FakeSerial(), -1)
        with self.assertRaises(ValueError):
            klineread.read_memory_chunk(FakeSerial(), 0x1000000)
        with self.assertRaises(ValueError):
            klineread.read_memory_chunk(FakeSerial(), 0, length=0)
        with self.assertRaises(ValueError):
            klineread.read_memory_chunk(FakeSerial(), 0, length=257)

    def test_module_never_writes_or_erases(self):
        with open(os.path.join(ROOT, "openmltriton", "klineread.py"), encoding="utf-8") as fh:
            src = fh.read()
        code = src.split('"""', 2)[2]
        for forbidden in ("0x2E", "0x34", "0x36", "WriteMemory", "0x87", "Write(", "erase", "Erase"):
            self.assertNotIn(forbidden, code)


class MutDmaT(unittest.TestCase):
    def test_build_verify_roundtrip(self):
        from openmltriton import mutdma
        frame = mutdma.build_command_frame(0xBF, b"\x01\x02\x03")
        self.assertEqual(len(frame), mutdma.FRAME_LEN)
        self.assertTrue(mutdma.verify_frame(frame))
        self.assertEqual(frame[0], 0xBF)
        self.assertEqual(frame[1:4], b"\x01\x02\x03")
        self.assertEqual(frame[-1], mutdma.TRAILER_STD)

    def test_payload_longer_than_48_bytes_is_truncated(self):
        from openmltriton import mutdma
        frame = mutdma.build_command_frame(0x01, bytes(range(60)))
        self.assertEqual(len(frame), mutdma.FRAME_LEN)
        self.assertTrue(mutdma.verify_frame(frame))

    def test_verify_rejects_bad_checksum_or_length(self):
        from openmltriton import mutdma
        frame = bytearray(mutdma.build_command_frame(0x01, b"\x00"))
        frame[mutdma.CHECKSUM_OFFSET] ^= 0xFF
        self.assertFalse(mutdma.verify_frame(bytes(frame)))
        self.assertFalse(mutdma.verify_frame(bytes(10)))

    def test_parse_stream_frame(self):
        from openmltriton import mutdma
        body = bytes([0x07]) + b"\x11\x22\x33"
        frame = body + bytes([mutdma.sum8(body)]) + bytes([mutdma.TRAILER_STD])
        sf = mutdma.parse_stream_frame(frame)
        self.assertTrue(sf.ok)
        self.assertEqual(sf.log_id, 0x07)
        self.assertEqual(sf.data, b"\x11\x22\x33")

    def test_parse_stream_frame_malformed_never_raises(self):
        from openmltriton import mutdma
        self.assertFalse(mutdma.parse_stream_frame(b"\x01").ok)
        self.assertFalse(mutdma.parse_stream_frame(b"\x01\x02\x03").ok)

    def test_module_is_read_only(self):
        with open(os.path.join(ROOT, "openmltriton", "mutdma.py"), encoding="utf-8") as fh:
            src = fh.read()
        code = src.split('"""', 2)[2]
        for forbidden in ("WriteMemory", "0x87", "write_memory"):
            self.assertNotIn(forbidden, code)
