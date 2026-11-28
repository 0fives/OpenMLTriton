# Research: can we read/write the 1860A695 ECU?

**Short answer: almost certainly yes, with the right tool, but nobody has confirmed it on this exact part
number yet.** Everything below is the current state of that research - read this first, then
[`docs/RESEARCH_LOG.md`](RESEARCH_LOG.md) for the full evidence trail and every source.

Vehicle: 2007/8 Mitsubishi ML Triton, 2.4L petrol (4G64), ECU part number **1860A695**, believed to use a
Mitsubishi/Renesas **M32R-core chip, most likely MH8302F (512 KB)**. Also sold as the **L200** (Europe/UK/
South America) and badge-engineered as the **Fiat Fullback** - all three names are worth searching under.

## The two-part problem

Getting a real tune onto this ECU is actually two separate problems, and it's worth keeping them apart:

1. **Reading and writing the raw ROM bytes.** Several tools can do this for the MH83xx chip family in
   general. Confirmed for our *exact* part number: not yet. Confirmed for very closely related chips,
   engines and even the same chip on different vehicles: yes, repeatedly.
2. **Turning a raw ROM into an actually tunable file** (labelled tables, not just bytes). This is the
   harder, perennial problem - commercial vendors explicitly don't supply this for Mitsubishi ECUs, and
   every confirmed success found so far involved someone building or sourcing a definition by hand.

## What's confirmed

- **The chip**: MH8302F (or a close sibling in the same MH83xx family) is read and written routinely by
  multiple tools across many other Mitsubishi models of this era (Galant, Outlander, Pajero, Colt,
  Eclipse) - this is a well-trodden, crackable chip family, not an obscure one.
- **A real, current, commercial tool explicitly lists our vehicle**: **PCMflash Module 24** names
  *"Mitsubishi L200: 2008+, 2.4L MT (MH8302F/512KB)"* - read, write, and checksum correction, no caveats -
  confirmed word-for-word across 7+ independent vendor listings. See the log for pricing and sourcing
  (including an Australian vendor).
- **Real, recent, on-the-ground use of that same tool on a 2008 manual Triton** by an Australian technician,
  dated last month - not just a catalogue entry.
- **Real, working map definitions get built and shared** for this engine family by the community (a
  concrete example: a hand-built XML definition for a 4G69 Eclipse, downloaded ~200 times) - proof the
  second half of the problem is solvable, even though commercial vendors won't hand you one.
- **A free, open-source tool (FastECU) has real, tested code for this exact chip family** - unverified on
  real hardware by anyone yet, but costs nothing to try.
- **A real seed-key security algorithm for a *related* chip (a Subaru-commissioned Mitsubishi M32R TCU) is
  fully disclosed in FastECU's source** - a Feistel-style cipher with known lookup tables. This is **not**
  confirmed to be what our engine ECU uses, and this project will not guess or try it against a real ECU -
  see the hard rule in [`CLAUDE.md`](../CLAUDE.md). It's recorded because it shows what a real Mitsubishi
  M32R security handshake looks like, which is useful context either way.
- **A real, currently-operating Australian specialist shop (Racing Performance Works, Perth) has 15+ years
  of history doing exactly this kind of Mitsubishi ECU work**, including a 2010 project specifically aimed
  at Triton/Pajero/Outlander reflashing with EcuFlash/EvoScan/OpenECU, and a current page explicitly
  claiming Triton work "all variations including diesel." They're still trading today and still list
  EcuFlash and "Factory ECU Remapping" among their current services. Their *visible* public work (Facebook,
  package names) skews heavily V6/diesel, not the 4-cylinder petrol specifically - worth being upfront about
  that when contacting them. See the log for contact details - this is a far better next step than more
  forum archaeology.

## What's NOT confirmed

- **Nobody has posted a read, write, or map definition for the exact part number `1860A695`** anywhere
  found - not on MMCFlash's own 10-year community archive, not on OpenECU's 763-topic Mitsubishi forum, not
  anywhere else. The closest confirmed matches are the same chip family on other models/engines, or the
  same model (Triton) with a different engine (diesel, or the V6 petrol).
- **Whether this ECU talks CAN-bus or K-line.** PCMflash's listing is filed under its CAN-bus module, which
  would mean `openmltriton/uds.py` (CAN-friendly) is a better starting point than `bootmode.py`'s K-line
  probes - but this isn't settled either way yet.
- **Whether a free route (FastECU) actually works on a real car.** Its own author calls it
  hardware-unqualified.

## If you're picking this up: what to try, in order

1. **Contact Racing Performance Works (Perth) and just ask.** A real, 15+-year Mitsubishi ECU specialist
   with documented history on exactly this model is a faster, more reliable answer than any more forum
   archaeology. See the log for contact details.
2. **Read this ECU with something, once you have an adapter.** The app's ECU read/write tab has two
   read-only "probe" tools that are safe to run on the real car right now - they won't unlock or change
   anything, but they'll tell us which protocol dialect (if any) this ECU answers to. See
   [`docs/DESKTOP_APP.md`](DESKTOP_APP.md).
3. **If you want to go further yourself**: PCMflash Module 24 (or the cheaper, less-vetted PCMtuner bundle)
   is the best-evidenced DIY commercial option right now. See the log for current pricing and vendors.
4. **If a real stock ROM ever gets read** (by any tool), the next job is finding/building a map definition
   - see the log's "XML map definitions" section for the community and method that's known to work for
   this engine family.
5. **Never** send a computed security key, an unlock frame, or a write command speculatively. If the ECU
   rejects something once, stop - see `CLAUDE.md`'s hard rules, which this research has stayed inside the
   whole time.

## Full evidence trail

Every source, quote, dead end, and date is in [`docs/RESEARCH_LOG.md`](RESEARCH_LOG.md), in the order
things were found. If you find something new, see [`CONTRIBUTING.md`](../CONTRIBUTING.md) for how to add
it.
