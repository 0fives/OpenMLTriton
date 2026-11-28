# Desktop app

Windows is the built-and-tested target; Mac is not yet packaged (it should run from source, since the
whole thing is stdlib Python, but nobody has tried it on a Mac).

## Running it

```
python -c "from openmltriton.gui import main; main(open_browser=False, port=8765)"
```
then open `http://localhost:8765` in a browser. Pass nothing for `open_browser` (defaults to `True`) to
have it open your default browser itself - that's the normal way a user starts it, with no terminal.

## No installed dependencies

Everything imported is either the Python standard library or vendored into `vendor/` (currently just
`vendor/serial`, a copy of pyserial) so the app works with no internet connection and no `pip install`.
If you ever need a new third-party package, vendor it rather than adding it to a requirements file - that's
the whole point of this constraint (see CLAUDE.md's "no internet access at runtime" rule, which this
supports indirectly - the point isn't security, it's that the user shouldn't need internet or dev tools
just to run their own car's diagnostic tool).

## Module reference

- **`transport.py`** - the serial link to a real adapter, or `Simulator`, a fake car that answers both
  classic OBD-II requests and the handful of UDS services `uds.py` uses, with made-up but structurally
  valid data (fake VIN, fake serial number, fake calibration ID).
- **`obd.py`** - decodes standard OBD-II: supported-PID bitmasks, live PID requests/decoding, DTC read
  (mode 03/07) and clear (mode 04), VIN (mode 09 PID 02) and calibration ID (PID 04).
- **`dtc.py`** - offline P-code/U-code text lookup. Every entry carries a source tag (see CLAUDE.md's hard
  rule on this) because there's no confirmed factory manual for this exact ECU.
- **`uds.py`** - read-only "dealer tool" explorer. `open_session()` sends DiagnosticSessionControl (0x10)
  and checks for a positive response (0x50); `read_did()` sends ReadDataByIdentifier (0x22) for one
  identifier and returns a dict with raw bytes plus text if it decodes as one of `COMMON_DIDS`;
  `sweep()` calls `read_did()` across a list, skipping anything that comes back as a negative response
  without raising. This module is intentionally incapable of writing anything to the ECU - see its
  docstring and `tests/test_all.py::UdsT.test_never_sends_write_or_actuator_services`.
- **`rom.py`** - works on a ROM *file*, never the live ECU: loading, candidate RPM/load axis detection
  (`find_axes`), named "map" definitions (address + shape + scale, persisted as JSON), reading/writing a
  map's values with bounds checking, a running diff against the originally loaded bytes, and a checksum
  fixup helper.
- **`flash.py`** - deliberately not a working ECU flasher. Read its module docstring for exactly what it
  does and doesn't do and why (this is one of the two modules the hard-rules test enforces, alongside
  `bootmode.py`).
- **`bootmode.py`** - two independent, read-only "can we even talk to the real ECU's bootloader" probes,
  built from two different public reference implementations (see `docs/RESEARCH.md` for which). Neither
  has been run against the real car. `probe()`/`read_rom()` is the older Suzuki/Denso-reference path;
  `probe_kline()` is the newer FastECU-pattern path at a fixed 4800 baud. Both only ever read.
- **`simboot.py`** - fake bootloaders so `bootmode.py` has something to talk to in tests/dev without
  hardware (`sim-boot` and `sim-kline-ecu` ports in the UI).
- **`manuals.py`** - full-text search over the user's own PDF manuals, using a pre-built gzip'd index
  (`tools/make_manual_index.py` builds the index; this module only searches it).
- **`gui.py`** - the whole HTTP server: routing, the `State` class (current connection, loaded ROM, trip/
  live-data buffers), background threads for live polling and for boot-mode reads so the UI doesn't block.
  See `docs/API.md` for every route.
- **`cli.py`** - a terminal entry point for the same core logic, kept mostly for scripting/debugging; the
  GUI is the supported way to use the app day-to-day.

## Frontend

`web/index.html` is one file: markup, CSS, and vanilla JS, no build step, no framework, no CDN scripts (the
offline test checks for that). It talks to `gui.py` purely over `fetch()` calls to `/api/*`. UI copy in the
ECU read/write and Advanced tabs is deliberately plain-language, not technical jargon - explain what a
control does and why before naming the underlying setting (explicit user requirement).

## Tests

`python -m unittest tests.test_all` - 25 tests, simulator-only, no hardware or internet needed. Includes
the two "hard rule" enforcement tests (read-only ECU code) and the UDS explorer tests.
