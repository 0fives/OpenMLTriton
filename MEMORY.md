# Project memory / history

A plain-language running log of what's happened in this project so far, for the user and for any future
AI session reading the repo directly. This is separate from the AI's own private cross-session memory -
this file lives in the project so anyone (or any tool) opening the repo can see the history. For what's
built vs. tested vs. still research, see `docs/PROJECT_STATUS.md` - this file is about *how we got here
and why*, not current status.

## Why this project exists

Owner-built diagnostic/tuning tooling for one specific vehicle: a 2007/8 Mitsubishi ML Triton, 2.4L
petrol (4G64), ECU part number 1860A695, Australian delivery. Started because the user wanted to read and
write the ECU, clear codes, see live data, and eventually tune the car themselves, without relying on a
dealer or an expensive commercial tool.

## Key decisions and why, in roughly the order they happened

- **Two separate apps, no shared code.** A GUI desktop app (prioritizing Mac, but Windows is what's
  actually built and tested) for ROM/ECU work, and a touch-only Android app for the vehicle's head unit
  (trip logging, fuel, servicing, GPS, offline maps). They intentionally don't share code even where the
  logic is similar (trip tracking, DTC lookup) - built at different times with different constraints, and
  keeping them separate was simpler than forcing a shared library across Python and Kotlin.
- **"OpenMLTriton" naming and Apple-style UI.** Renamed mid-build from a generic working name; user asked
  for an "Apple-esque"/iOS-like look with a light/dark toggle on both apps. On Android this became the
  hand-rolled `ui/Kit.kt` design system rather than Material defaults.
- **No installed dependencies, no internet at runtime (desktop app).** Pure Python stdlib plus a vendored
  copy of pyserial. This was a deliberate commitment, not laziness - the user should be able to run this
  on a bare Windows/Mac machine with no setup. Enforced by a test that scans the web UI for any external
  `http(s)://` reference.
- **ECU safety boundary: read-only, always.** Early in the project it became clear that write/flash
  access to this ECU family is unproven territory (see `docs/RESEARCH.md`). The rule adopted: never
  automate writing to the ECU, and never guess or retry a security/unlock key if it's rejected. This is
  enforced in code (no write/actuator service bytes anywhere in `uds.py`/`flash.py`/`bootmode.py`) and by
  tests that scan those modules' own source for forbidden patterns, not just by comment or convention.
- **"Dealer tool" research led to a read-only UDS explorer, not actuator tests.** The user asked what it
  would take to replicate a dealer tool (Mitsubishi MUT-III), including things like a radiator fan
  actuator test. After research, the decision was to build only a read-only diagnostic-session + identifier
  sweep (`uds.py`), not any actuator/routine control - staying inside the project's safety boundary.
- **Plain-language UI copy.** Partway through, the user pushed back hard on jargon in the ECU read/write
  and Advanced tabs ("a lot of gargoyles"). Those tabs were rewritten so a non-technical reader can
  understand what a control does and why before seeing the technical name for it. Apply this standard to
  any new ECU-facing UI copy.
- **Fault codes and service intervals are source-tagged, not asserted as fact.** No confirmed factory
  manual exists for this exact engine, so every DTC/service-interval entry in both apps carries a tag
  (Mitsubishi manual for a sister engine / standard OBD-II / unverified third-party / app's own
  suggestion). Never add an entry without one.

- **The project went public on GitHub (GPL-3.0) once the single-user phase outgrew itself.** The owner
  created `0fives/OpenMLTriton` and asked for everything to be consolidated there with other contributors
  in mind. Two files were deliberately kept out of git: `ML manual pack/` (real Mitsubishi/third-party
  workshop manuals - copyrighted, can't be redistributed) and `android/maps/` (a 1.7 GB offline map - too
  large for git regardless). Built binaries (`OpenMLTriton.apk`, `dist/`) were also excluded, as
  regenerable build output. `README.md` and `CLAUDE.md` explain this; don't silently re-add any of them.
- **The research log got split in two** for the same reason: `docs/RESEARCH_LOG.md` is the full,
  reverse-chronological, source-by-source trail (previously all of `docs/RESEARCH.md`); `docs/RESEARCH.md`
  is now a short, current-state summary pointing into it. `CONTRIBUTING.md` documents the format so new
  findings land in the right place.

## Research trail (see `docs/RESEARCH.md` for the current summary, `docs/RESEARCH_LOG.md` for every source)

The user repeatedly asked to "keep searching" / "look deeper," including non-English sources (Thai,
Indonesian, Japanese, Russian, Spanish, German), for anyone who has unlocked read/write access to this ECU
family. After an extensive multi-session, multi-forum research effort, the state is: the MH83xx/M32R chip
family is routinely read/written on other Mitsubishi models by several tools, and a current commercial
tool (PCMflash Module 24) explicitly lists this exact vehicle by name (L200 2.4L MT, MH8302F) - but nobody
has confirmed a read, write, or usable map definition against the exact part number `1860A695` anywhere
found. A free open-source tool (FastECU) has real but hardware-unverified code for this chip family too.

## Open/parked items

- No decision yet on which path to actually buy/try first: PCMflash Module 24 (vendor-backed, ~AU$1,200+
  all-in) vs. a cheap self-contained PCMtuner unit (~US$30-200, reliability depends heavily on the seller)
  vs. FastECU (free, but nobody has hardware-verified it). See `docs/RESEARCH.md`'s "what to try next" list.
- Real-car testing hasn't started at all - everything in the app is simulator-only. The single most useful
  next step, once an adapter is in hand, is running the app's existing read-only ECU probes against the
  real car.
- No one has yet found or built a map definition for the exact `1860A695` calibration, even if a raw ROM
  read is eventually obtained - see the "two-part problem" framing in `docs/RESEARCH.md`.
