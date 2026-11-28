# Android app

For the ute's head unit: touch-only (no keyboard assumed), does trip recording with GPS and a real offline
map, fuel tracking, servicing reminders, and the same fault-code/diagnostic ideas as the desktop app - but
built independently, sharing no code with it.

## Building and testing

```
cd android
./gradlew :app:testDebugUnitTest :app:assembleRelease
```
Needs JDK 17+ and Android SDK 35. A saved AVD named `headunit` (1280x720, API 34) exists for emulator
testing; the SDK and emulator live under `%LOCALAPPDATA%\Android\Sdk`.

## Module reference (`app/src/main/java/au/openmltriton/`)

- **`core/`** - pure logic, no Android framework imports, so it's unit-testable without an emulator:
  - `Obd.kt` - OBD-II decoding, mirrors the ideas in the desktop app's `obd.py` but is its own code
  - `Trip.kt` - `TripRecorder`: starts/stops a trip from GPS+speed heuristics, logs points, estimates fuel
    use
  - `Dtc.kt` / `DefaultService.kt` / `Guide.kt` - offline fault-code text and default service intervals,
    each entry source-tagged the same way as the desktop app's `dtc.py` (see CLAUDE.md hard rules)
  - `Simulator.kt` - a fake car for development without hardware
- **`data/`**
  - `Store.kt` - SQLite: trips, trip points, fuel fills, service items and service log, app settings
  - `Manuals.kt` - a second SQLite database with FTS4, for on-device PDF manual search
  - `Backup.kt` - streamed JSON export/import of everything in `Store.kt`, for moving data to/from the
    desktop app or between phones
- **`drive/`**
  - `DriveEngine.kt` - the single background loop: reads the adapter and GPS, updates `TripRecorder`,
    exposes a `StateFlow<DriveState>` that the UI observes
  - `UsbSerial.kt` - USB-serial device handling (via the `usb-serial-for-android` library) for a wired
    OBD adapter; works alongside/instead of a Bluetooth ELM327 depending on what's plugged in
  - `TrackingService.kt` - the foreground service that keeps `DriveEngine` running when the screen is off
    or another app is in front, with a persistent notification (required for background GPS use)
- **`ui/`** - Jetpack Compose, one file per feature area (car/drive/manual/settings screens), plus:
  - `Kit.kt` - a small hand-rolled design-system file instead of Material defaults, built to get an
    iOS-like look (explicit user request), with light/dark support throughout
  - `MapPanel.kt` - the offline map, built on Mapsforge (no live map-tile downloads - keeps with the
    no-internet-at-runtime philosophy, though this is Android-side and not covered by the desktop app's
    offline test)
- **`MainActivity.kt`** - single-activity entry point hosting the Compose navigation.

## Where it deliberately diverges from the desktop app

- It drives the car day-to-day (trips, fuel, servicing); it has no ROM editor and no boot-mode ECU probing
  - those stay on the desktop app, on purpose, since nobody should be doing that kind of work from the
    driver's seat.
- "Trip", "service item", "DTC lookup" etc. exist on both sides in similar shape but are NOT shared code.
  If you fix a bug in one side's version (e.g. `TripRecorder` here vs. the simpler live-only trip handling
  implied by the desktop app's model), check whether the same bug exists on the other side.

## Tests

`CoreTest.kt` (JUnit, ~13 tests) covers the `core/` package only - no Android framework, no emulator
required. The Gradle command above also runs an `assembleRelease` to catch compile-time issues across the
UI/data/drive layers that the unit tests don't reach.
