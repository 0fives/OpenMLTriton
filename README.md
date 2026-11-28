# OpenMLTriton

Offline, read-only-to-the-ECU software for a 2007/8 Mitsubishi ML Triton 2.4 petrol (4G64), ECU 1860A695
(also sold as the Mitsubishi L200 / Fiat Fullback). Two programs:

| | Android app (head unit) | Computer app (Mac / Windows) |
|---|---|---|
| Used by | touch, in the ute | keyboard and mouse, in a web browser |
| Does | live data, automatic trips on a map, fuel, servicing, fault codes, manuals | live data, fault codes, view head-unit backups, manuals, ROM editing, read-only ECU probe |

No internet is needed by either. Neither writes to the ECU, apart from clearing fault codes - see
[`CLAUDE.md`](CLAUDE.md) for the hard rules behind that and why.

**Where this project actually stands, and what's known about unlocking this ECU for real tuning:**
[`docs/PROJECT_STATUS.md`](docs/PROJECT_STATUS.md) and [`docs/RESEARCH.md`](docs/RESEARCH.md). Nothing in
this project has run against a real car yet - everything so far is simulator-tested. If you have one of
these vehicles (or the L200/Fullback equivalent), the single most useful thing you can do is run the app's
read-only ECU probes against it and report what happens - see [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Getting the big/non-code files

The offline map (~1.7 GB) and the workshop-manual PDF pack aren't in this repo - the map is too large for
git, and the manuals are third-party/Mitsubishi copyrighted material this project can't redistribute. If
you own this vehicle (or have your own legally-obtained copies), gather your own:
- **Offline map**: an `.map` file covering your region, from any source of OpenStreetMap-derived Mapsforge
  maps (e.g. [download.mapsforge.org](https://download.mapsforge.org) or similar).
- **Manuals**: your own PDF copies, plus a search index built with `python tools/make_manual_index.py <folder>`
  (needs PyMuPDF).

## Head unit
1. Build `OpenMLTriton.apk` (`android/gradlew :app:assembleRelease`) and copy it to a USB stick, then open
   it on the head unit (allow installing from unknown sources). Android 5 or newer.
2. Allow location. For recording after a restart without opening the app: Settings > Location in the background.
3. Map: copy your `.map` file to a USB stick, then Settings > Offline map > Install from USB.
4. Manuals: copy your manual folder to the stick, then Manual > Add PDF from USB and select the PDFs
   **and** their `.idx.gz` files together.
5. Plug in the USB OBD adapter, ignition on, and allow USB access when asked.
6. Service > Set odometer.

## Computer
- Build it first (see Building below), then: Windows - `dist/OpenMLTriton/OpenMLTriton.exe` (keep
  `_internal` beside it), or `Start OpenMLTriton.bat`. Mac - `Start OpenMLTriton.command` (needs Python 3).
- Keys: 1-7 switch screens, T light/dark, / jumps to the search box.

## Building
- Android: `android/gradlew :app:testDebugUnitTest :app:assembleRelease` (JDK 17+, Android SDK 35).
- Computer tests: `python -m unittest tests.test_all`.
- New manual index: `python tools/make_manual_index.py "ML manual pack"` (needs PyMuPDF).

## What has not been proven
- Nothing has run on a real Triton, a real OBD adapter or a real head unit.
- Fuel figures are estimates until corrected by fill-ups.
- Service intervals and any manuals you add are likely **not** specific to the 2007 ML petrol - check
  what you're using against your own vehicle before trusting a figure from it.
- Android 5-13 are untested (tested on a virtual Android 14 head unit).
- A release APK you build is signed with your own machine's debug key. Updates must be built on the same
  machine, or the app has to be uninstalled first (save a backup).

## Contributing

See [`CONTRIBUTING.md`](CONTRIBUTING.md) - research findings (no coding needed), real-car testing, and
code contributions are all welcome. Licensed under [GPL-3.0](LICENSE).
