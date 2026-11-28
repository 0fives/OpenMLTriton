# Project status

Read this first in any new session. It says plainly what's built, what's tested, and what's still just
research - so no one (human or AI) overstates where this project actually is.

## The one thing to never forget

**Nothing in this project has been run against the real car yet.** Every line of code that talks to an
ECU has only ever talked to a simulator (`transport.py`'s `Simulator`, `simboot.py`'s fake bootloaders, or
Android's `core/Simulator.kt`). Don't tell the user something "works" - say it works against the simulator,
and that the real car is still untested.

## What's built and passing its own tests

- **Desktop app**: full GUI (connect, live data, DTC read/clear, ROM file load/edit/save, offline manual
  search), 35 HTTP API routes (`docs/API.md`), 25 unit tests, all passing, simulator-only. Runs on Windows;
  Mac should work from source (pure stdlib) but hasn't been packaged or tried.
- **Desktop app - read-only UDS "dealer tool" explorer** (`uds.py`): open an extended session, read any
  identifier by hex ID, sweep a list of standard identifiers. Enforced read-only by both code shape and a
  test that scans the module's own source. Simulator-tested only.
- **Desktop app - boot-mode probes** (`bootmode.py`): two independent read-only probes for the ECU's
  boot/flash mode, from two different public reference implementations. Simulator-tested only; the real
  ECU has never answered either one, because it's never been tried.
- **Android app**: Compose UI, GPS trip recording with fuel/service tracking, offline map (Mapsforge), SQLite
  storage, offline manual search, offline fault-code/service-interval lookup. ~13 unit tests on the `core/`
  package; `assembleRelease` confirms the rest compiles. Never installed on the actual head unit or run
  against the real car's OBD port - built and tested on a desktop/emulator only.

## What's explicitly NOT built

- No working ECU write/flash path. `flash.py` is a framework with no working kernel - see its own
  docstring for the honest version of what it does.
- No actuator tests (fan speed, injector cut, etc.) - the UDS explorer is read-only by design; this was a
  deliberate scope decision after researching what a real dealer tool does (see CLAUDE.md).
- No tuning UI beyond raw ROM table editing (`rom.py` + the ROM tab) - there's no guided "tune this map"
  workflow, just read/edit/write individual tables once you know which address holds what.

## Research status (the actual unlock/tuning question)

Short version, full detail in `docs/RESEARCH.md` (current summary) and `docs/RESEARCH_LOG.md` (every
source): the MH83xx/M32R chip family this ECU almost certainly belongs to is read and written routinely on
other Mitsubishi models, and a current commercial tool (**PCMflash Module 24**) explicitly lists this exact
vehicle (L200 2.4L MT, MH8302F) - but **nobody has confirmed a read, write, or usable map definition
against the exact part number `1860A695`** anywhere found, despite an extensive multi-language, multi-forum
search. A free open-source tool (FastECU) has real but hardware-unverified code for this chip family too.
See `docs/RESEARCH.md` for the current best path forward.

## Repository state

A public GitHub repository, licensed GPL-3.0 (see `LICENSE`). See `CONTRIBUTING.md` for how to contribute -
research findings, real-car testing, and code are all welcome.
