# Architecture overview

OpenMLTriton is two separate programs for one vehicle (2007/8 Mitsubishi ML Triton 2.4 petrol, 4G64, ECU
1860A695). They don't share code, but they share the same ideas and, where possible, the same wording.

```
                         USB OBD adapter (ELM327-style) or simulator
                                        |
                  +---------------------+---------------------+
                  |                                           |
         Android app (head unit)                  Desktop app (Windows/Mac)
         Kotlin + Jetpack Compose                  Python stdlib + a browser UI
         touch-only, GPS, offline map              keyboard/mouse, no GPS/map
                  |                                           |
         SQLite database (trips,                   In-memory state + files on
         fuel, servicing, manuals)                 disk (ROM, backups, manuals)
```

## Desktop app (`openmltriton/`)

A single Python process runs `http.server`-based HTTP server (`gui.py`) serving a static page
(`web/index.html`, one file, vanilla JS, no build step) and a JSON API under `/api/*`. State lives in
module-level globals (`S = State()`, `BOOT = {...}`) - this is a single-user, single-car, local-only tool,
not a multi-tenant service, so that's a deliberate simplification, not an oversight.

| Module | Responsibility |
|---|---|
| `transport.py` | Talks to an ELM327-style adapter over serial, or the `Simulator` fake car |
| `obd.py` | Standard OBD-II: supported PIDs, live data, DTC read/clear, VIN/cal-ID |
| `dtc.py` | Offline fault-code-to-text lookup, each entry tagged with its source |
| `uds.py` | Read-only "dealer tool" style extended session + ReadDataByIdentifier sweep |
| `mutdma.py` | Read-only frame codec for Mitsubishi's MUT/DMA K-line logging protocol (see `docs/RESEARCH.md`) |
| `klineread.py` | Read-only single-chunk memory probe, no security key, split out of `bootmode.py` (see `docs/RESEARCH.md`) |
| `rom.py` | ROM file editing: map definitions, read/write a table, checksums, diffing |
| `flash.py` | A *framework* for ECU read/write with no actual working kernel - see its docstring |
| `bootmode.py` | Two read-only boot-mode "knock and see" probes for the real ECU (see `docs/RESEARCH.md`) |
| `simboot.py` | Fake bootloaders so `bootmode.py` can be exercised with no hardware |
| `manuals.py` | Search across the user's own PDF manuals via pre-built `.idx.gz` indexes |
| `gui.py` | The HTTP server, all `/api/*` routes, and background threads (live polling, ECU reads) |
| `cli.py` | A thin command-line entry point over the same `transport`/`obd`/`rom` modules |

See `docs/DESKTOP_APP.md` for the module reference and `docs/API.md` for every HTTP endpoint.

## Android app (`android/app/src/main/java/au/openmltriton/`)

A single-activity Jetpack Compose app. `DriveEngine` owns one background thread that talks to the adapter
and GPS and exposes a `StateFlow<DriveState>`; everything else is Compose UI observing that state plus a
SQLite-backed `Store` for anything that needs to persist (trips, fuel, servicing) and a separate `Manuals`
database for the PDF search index.

| Package | Responsibility |
|---|---|
| `core/` | Pure logic, no Android framework dependencies: OBD decoding (`Obd.kt`), trip detection and fuel estimation (`Trip.kt`), offline fault-code and service-interval data (`Dtc.kt`, `DefaultService.kt`, `Guide.kt`), the demo car (`Simulator.kt`) |
| `data/` | `Store.kt` (SQLite: trips, points, fills, service items/log, settings), `Manuals.kt` (a second SQLite DB + FTS4 for manual search), `Backup.kt` (JSON export/import, streamed) |
| `drive/` | `DriveEngine.kt` (the one background loop), `UsbSerial.kt` (USB-serial device handling), `TrackingService.kt` (the foreground service that keeps `DriveEngine` alive) |
| `ui/` | Compose screens, one file per feature area, plus `Kit.kt` (a small hand-rolled design system for the Apple-style look) and `MapPanel.kt` (the Mapsforge-based offline map) |

See `docs/ANDROID_APP.md` for the module reference.

## Where the two apps deliberately differ

- The Android app drives the car (GPS trips, fuel, servicing); the desktop app is for ROM work and deeper
  ECU research, plus viewing a trip backup exported from the head unit. Neither duplicates the other's job.
- The desktop app's "ECU read/write" and "Advanced" tabs exist only there - nobody should be doing boot-mode
  probing from the driver's seat.
- Both read offline fault codes and offline service defaults from their own copy of the same source data
  (`openmltriton/dtc.py` was the original; `android/.../core/Dtc.kt` was generated from it - see
  `tools/` for how, if that script still exists, otherwise treat them as two copies to keep in sync by hand).
