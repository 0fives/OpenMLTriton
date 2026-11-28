# CLAUDE.md

Guidance for Claude Code (or any future AI session) working in this repository.

## What this project is

**OpenMLTriton**: offline diagnostic, trip-logging and tuning-research software for one specific vehicle -
a **2007/8 Mitsubishi ML Triton, 2.4 L petrol (4G64), ECU part number 1860A695**, Australian-delivery. It is
two separate, independently-working programs that share concepts (and some near-identical logic) but no code:

1. **`openmltriton/`** - a Python desktop app (Windows built and tested; Mac not yet packaged). Runs a small
   local HTTP server and opens the dashboard in the user's browser. No installed dependencies beyond the
   standard library; `vendor/serial` ships pyserial so it works with no internet. See `docs/DESKTOP_APP.md`.
2. **`android/`** - a Kotlin/Jetpack Compose Android app for the ute's head unit (touch-only, no keyboard).
   Does trip recording with GPS and a real offline map, fuel, servicing, and the same diagnostics. See
   `docs/ANDROID_APP.md`.

Read `docs/PROJECT_STATUS.md` first in any new session - it says plainly what is built, what is tested, and
what is still just research. **Nothing in this project has been run against the real car yet** - everything
is verified against simulators only. Don't imply otherwise to the user.

This is a public, open-source repository (GPL-3.0, see `LICENSE`) that other contributors may be working
in too - see `CONTRIBUTING.md` for the conventions they're expected to follow, including the research-log
format in `docs/RESEARCH_LOG.md`. Don't assume you're the only one who has touched this codebase.

## Hard rules for this project specifically

- **Never automate writing to the ECU.** `openmltriton/flash.py` and `openmltriton/bootmode.py` are
  deliberately read-only; `openmltriton/uds.py` deliberately contains no write/actuator/routine services
  (0x2E, 0x30, 0x31, 0x34, 0x36, 0x37). Each has a test that checks the module's own source for this
  (`test_module_is_read_only`, `test_never_sends_write_or_actuator_services` in `tests/test_all.py`). If you
  add ECU-facing code, keep this pattern: code-level guarantee + a test that enforces it, not just a comment.
- **Never guess a security/unlock key or send one speculatively.** If a user-supplied unlock frame is
  rejected, that means stop - never try a different value automatically.
- **No internet access from either app at runtime.** `tests/test_all.py::OfflineT` checks the web page for
  any `src=`/`href=` pointing at `http(s)://`. Keep it that way - this is a genuine design commitment the
  user cares about, not incidental.
- **Fault-code and service-interval text must say where it came from.** No factory manual for this exact
  engine was found; `openmltriton/dtc.py` and `android/.../core/DefaultService.kt` tag every entry with a
  source tier (Mitsubishi manual for a sister engine / standard OBD-II / unverified third-party / app
  suggestion). Don't add an entry without a source tag.
- **UI copy should be plain language**, not jargon, especially in the ECU read/write and Advanced tabs -
  this was an explicit user request partway through the project. Explain what a control does and why before
  naming the technical setting.

## Building and testing

```
python -m unittest tests.test_all                               # desktop app, 36 tests
cd android && ./gradlew :app:testDebugUnitTest :app:assembleRelease   # Android, needs JDK 17+/Android SDK 35
python tools/make_manual_index.py <folder of your own PDFs>      # rebuild a manual's search index (needs PyMuPDF)
```

The `ML manual pack/` folder and `android/maps/` (offline map) are gitignored - they're either too large
for git or third-party copyrighted material (see `README.md`). They may or may not exist in any given
checkout; don't assume they're there, and don't add anything to them back into git.

Run the desktop app locally for manual testing:
```
python -c "from openmltriton.gui import main; main(open_browser=False, port=8765)"
```
then open it in the Browser pane tool. Use `port: "sim"` in the UI for the simulator, or `sim-boot` /
`sim-kline-ecu` on the ECU read/write tab for the two boot-mode probes.

For the Android side, there is a saved AVD named `headunit` (1280x720, API 34) set up earlier in this
project's history for emulator testing; the emulator and SDK live under `%LOCALAPPDATA%\Android\Sdk`.

## Where things stand on the actual research question (ECU unlock/tuning)

Short version: the MH83xx/M32R chip family this ECU almost certainly belongs to is read and written
routinely by several tools on other Mitsubishi models; a current commercial tool (PCMflash Module 24)
explicitly lists this exact vehicle (L200 2.4L MT, MH8302F); but **nobody has confirmed a read, write, or
usable map definition against the exact part number `1860A695` anywhere found yet**. Read
`docs/RESEARCH.md` first (a short, current summary with a "what to try next" list), then
`docs/RESEARCH_LOG.md` for the full evidence trail before doing more research in this area, so you don't
repeat searches already done. When you find something new, follow `CONTRIBUTING.md`'s format for adding it
to the log, and update the summary in `docs/RESEARCH.md` if it changes the overall picture.

## Style notes picked up during this project

- Python: compact, comment-light, docstrings carry the "why" and safety reasoning on anything ECU-facing.
- Kotlin/Compose UI: a small hand-rolled design-system file (`ui/Kit.kt`) rather than Material defaults, to
  get an iOS-like look the user asked for, with light/dark support throughout.
- Both apps' version of "trip", "service item", "DTC lookup" etc. are intentionally similar in shape but are
  NOT shared code - if you fix a bug in one (e.g. `TripRecorder` in Kotlin vs the trip logic implied by the
  desktop app's simpler live-only model), check whether the equivalent exists on the other side.
