# Desktop app HTTP API

Every route is served by `openmltriton/gui.py`'s `api()` function. All responses are JSON unless noted.
Routes that change state (connecting, clearing codes, writing to a loaded ROM, etc.) require `POST`; a
`GET` on one of those is refused with 405. The full list, from the source, is below - if you add a route,
add it here too, and to `CHANGES_STATE` in `gui.py` if it's a `POST`-only one.

## Connection and status
- `GET /api/ports` - list adapters (real serial ports plus the built-in simulators)
- `POST /api/connect` `{port, protocol}` - open a connection
- `POST /api/disconnect`
- `GET /api/status` - connected?, live running?, ROM loaded?, unsaved ROM edits?, adapter protocol/battery
- `GET /api/scan` - VIN, calibration ID, and every PID the ECU reports
- `GET /api/log` - writes and returns a diagnostic log (every adapter exchange)
- `POST /api/quit` - shuts down the whole app

## Standard OBD-II
- `GET /api/dtc` - stored + pending fault codes, each looked up via `dtc.py` (text + source tag)
- `GET /api/dtc/search?q=` - offline fault-code lookup, no car needed
- `POST /api/clear` - clear fault codes
- `POST /api/live/start` `{pids: [int, ...]}` / `POST /api/live/stop` - background live-data polling
- `GET /api/live?since=N` - new rows since index N (polled by the UI)
- `GET /api/live.csv` - the full live-data log for the current session, as a file

## Manufacturer-level diagnostics (read-only; see `uds.py` and `docs/RESEARCH.md`)
- `POST /api/uds/session` - open an extended diagnostic session (0x10 0x03)
- `POST /api/uds/sweep` `{dids: ["F190", ...]}` - read up to 64 identifiers (0x22), paced 50 ms apart
- `GET /api/uds/common` - the built-in list of standard (non-Mitsubishi-specific) identifiers to try

## ROM file tools
- `POST /api/rom/load` (raw bytes body, `X-Filename` header) - load a ROM file into memory
- `GET /api/rom/info` - size, hashes, checksum, how many bytes have been edited
- `GET /api/rom/download` - the (possibly edited) ROM as a file
- `GET /api/rom/axes` - candidate RPM/load axes found in the ROM (see `rom.py:find_axes`)
- `GET /api/rom/diff` - byte ranges that differ from the originally-loaded file
- `GET /api/rom/hex?addr=` - 256 raw bytes at an address
- `GET /api/rom/maps` / `POST /api/rom/maps/save` / `POST /api/rom/maps/delete` - map definitions (persisted
  to `maps.json` in the data directory)
- `POST /api/rom/maps/import` `[{...}, ...]` / `GET /api/rom/maps/export` - a definitions file
- `GET /api/rom/map?name=` - one map's current values plus its axes
- `POST /api/rom/map/write` `{name, table}` - write new values into the in-memory ROM (validated against
  each map's min/max; nothing is saved to disk until `/api/rom/download`)
- `POST /api/rom/fixsum` `{address}` - adjust a 32-bit word so the ROM sums to zero; or
  `{scheme: "mitsubishi_m32r"}` for the research-based Mitsubishi M32R checksum instead (see
  `Rom.fix_m32r_checksum` in `rom.py` and `docs/RESEARCH.md` - unverified on this exact ECU, and refuses
  to run unless the word it would overwrite still looks like unprogrammed flash)
- `POST /api/rom/revert` - discard all edits, back to the loaded file

## ECU read-only boot-mode probes (see `bootmode.py` and `docs/RESEARCH.md` - neither is proven on the real ECU)
- `POST /api/boot/probe` `{port, baud, unlock?}` - the Suzuki/Denso-reference-based probe
- `POST /api/boot/probe_kline` `{port}` - the FastECU/Subaru-reference-based probe, at 4800 baud, fixed
- `POST /api/boot/read_probe` `{port, address?, length?}` - one single unauthenticated memory-read request
  (`klineread.py`), no key, never a write; default `address` is `0x8000`, default `length` 128 bytes
- `POST /api/boot/read` `{port, baud, unlock?, size}` - page-by-page read with per-page checksum verify
- `GET /api/boot/progress` - poll while a read is running
- `POST /api/boot/cancel`

## Manuals
- `GET /api/manual/list` - every PDF found (own copy + the `ML manual pack` folder), with whether it has a
  pre-built search index
- `GET /api/manual/search?q=` - search across all indexed manuals
- `POST /api/manual/add` (raw bytes body, `X-Filename` header) - add a `.pdf` or `.idx.gz` file
- `GET /manual?name=` - serves one PDF's raw bytes (for the browser's built-in PDF viewer)

## Misc
- `POST /api/raw` `{hex}` - send exactly these bytes as a request, no checks (the one place that could make
  the car do something; deliberately manual, never scripted by this app itself)
- `GET /api/flash/status` - why ECU writing is unavailable (always; see `flash.py`)
