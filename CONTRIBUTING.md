# Contributing to OpenMLTriton

Thanks for being interested in this. It's a small, owner-built project for one specific vehicle (a
2007/8 Mitsubishi ML Triton 2.4 petrol, ECU `1860A695`), but the ECU family, protocols, and a lot of the
research apply to plenty of other mid-2000s Mitsubishi-badged vehicles too - help from anyone who knows
this chip family, has one of these cars, or just wants to dig through old forums is genuinely useful.

## The fastest ways to help, no coding required

- **You have a 2007-2009 ML/MN Triton, L200, or Fuso/Fiat equivalent**: wiring up an adapter and running
  the app's read-only ECU probes (see `docs/DESKTOP_APP.md`) and reporting what comes back is the single
  most useful thing anyone can do right now - nothing has been tested against a real car yet.
- **You found something while searching**: a forum post, a tool, a part number match, a definition file -
  add it to [`docs/RESEARCH_LOG.md`](docs/RESEARCH_LOG.md) (see "Adding a research finding" below) and open
  a pull request. You don't need to touch any code for this.
- **You speak a language this research hasn't been searched in well**: Thai, Indonesian, Japanese, German,
  Russian and Spanish sources have all turned up real leads so far - more languages, more luck.

## Adding a research finding

1. Add a new `##` section near the **top** of `docs/RESEARCH_LOG.md` (it's reverse-chronological - newest
   first), dated, with a short descriptive heading.
2. Quote your source directly where you can, and link or name it precisely enough that someone else could
   re-find it (a forum thread title + site, a product page, a specific YouTube video).
3. Be honest about what's confirmed vs. what's a vendor's marketing claim vs. what's your own guess - this
   project has been burned by sales copy before (see the log for examples) and tries to flag it explicitly
   every time.
4. If your finding changes the overall picture - a new best option, something ruled out, a part-number
   match - update the short summary at the top of `docs/RESEARCH.md` too. If it doesn't change the overall
   picture, the log entry alone is enough.
5. Open a pull request. No finding is too small or too negative - a confirmed dead end saves the next
   person from repeating a search.

## The project's hard safety rules (please read before touching ECU-facing code)

This project will never automate writing to a real ECU, and will never guess, borrow, or speculatively
send a security/unlock key. These aren't style preferences - a wrong write or a wrong key is how a real
ECU gets bricked, and this project would rather be permanently read-only than risk that. See
[`CLAUDE.md`](CLAUDE.md) for the full rules and the reasoning. Every rule there is enforced two ways: in
the code itself (no write/erase/key-computation services exist in the relevant modules) and in a test that
scans the module's own source for forbidden bytes or patterns so the guarantee can't silently regress. If
you add anything that talks to the ECU, keep that pattern - don't just add a comment saying it's safe.

## Code contributions

- **Desktop app** (`openmltriton/`, Python stdlib only, no `pip install`): `python -m unittest tests.test_all`
  before opening a PR. See `docs/DESKTOP_APP.md` for the module map and `docs/API.md` for every HTTP route.
- **Android app** (`android/`): `./gradlew :app:testDebugUnitTest :app:assembleRelease` (needs JDK 17+,
  Android SDK 35). See `docs/ANDROID_APP.md`.
- Keep the two apps' similar-looking logic (trip tracking, DTC lookup, etc.) separate - they're
  intentionally not shared code; see `CLAUDE.md` for why.
- UI copy, especially in the ECU and Advanced tabs, should explain what a control does in plain language
  before naming the underlying technical setting - this was an explicit design goal, not an accident.
- Fault-code and service-interval entries need a source tag (Mitsubishi manual for a sister engine /
  standard OBD-II / unverified third-party / app suggestion) - see `openmltriton/dtc.py` for the existing
  pattern. No factory manual exists for this exact engine, so this keeps the app honest about where each
  piece of text actually came from.

## Questions / unsure where to start

Open an issue - a question about where this project stands, or what's safe to try, is a completely
reasonable thing to ask before diving in. `docs/RESEARCH.md` and `docs/PROJECT_STATUS.md` are the two
fastest ways to get oriented.
