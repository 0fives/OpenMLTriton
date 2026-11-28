# Research log: ML Triton 2.4 petrol (4G64) ECU access

This is the full, detailed, reverse-chronological research log - every source, quote, and dead end found
along the way, roughly in the order it was found. **If you just want the current state and what to try
next, read [`docs/RESEARCH.md`](RESEARCH.md) instead** - this file is the evidence behind it.

New findings get added to the *top* of this file (most recent first), dated. When you add one, also update
the short summary in `docs/RESEARCH.md` if it changes the overall picture.

---

## A real, currently-operating Australian specialist shop with 15+ years on this exact ECU family (2026-11-29)

The single most actionable lead found in this whole project. Searching `pajeroforum.com.au` for ECU/Triton
discussion turned up a 2010 thread, **"Reflashing of Factory ECU's now available"**
(`pajeroforum.com.au/forum/vehicles/generation-3-pajero/12388-...`, live page blocked by Cloudflare for
automated browsers - read via Google's own indexed summary of the page instead, which is reliable here
since it's quoting real page text, not an AI guess):

> "RPW has been working with Evoscan and OpenEcu to crack open many mitsubishi model vehicles for
> reflashing. We have now successfully included a larger range of ECU's which will includes the Pajero,
> Triton, and Outlander models... [development needed] test vehicles in Perth to read ROMs and build
> definition files before enabling reflashing for those ECUs."

**"RPW" is Racing Performance Works (rpw.com.au), a real, physical, currently-operating tuning business**
in Perth, Western Australia - confirmed independently on a completely different forum
(evolutionm.net, 2011): *"I'm sure Dave at RPW in Australia is already using mmcflash with Outlander turbo
and colt czt ecus."* Their own current site (checked directly, 2026) still lists **EcuFlash** and
**"OEM ECU Flashing"** among their tools, offers **"Factory ECU Remapping"** as an active service ("no
piggy back systems, no check engine lights or limp modes"), has a dedicated **"Mitsubishi Specialists"**
archive section, and a homepage banner image literally titled "Mitsubishi Triton Slider." This is not a
dead forum post from 2010 - it's a real, contactable, 15+-year-specialist business that was doing exactly
this kind of work on exactly this model (Triton) at exactly this generation, right when these cars were new.

**Contact details, for whoever picks this up next:**
RPW 2021 Pty Ltd T/As Racing Performance Works, 50 Gordon Road (East), Osborne Park, Perth, WA, 6017.
Phone 0417910036 (weekdays 9-4:30, note time zone if calling from elsewhere in Australia). Email
admin@rpw.com.au.

**Not yet confirmed**: whether their 2010 Triton work specifically covered the 2.4L petrol 4G64 (vs. the
diesel or V6 variants also sold as "Triton" in this generation), and whether they ever actually completed
a definition file and real customer reflash, or the project stalled for lack of test vehicles (the post
reads as "coming soon," not "done"). **The obvious next step, if anyone picks this up, is simply contacting
them and asking** - a real specialist business with this specific, 15-year-old history is a far better
source of a direct answer than any more forum archaeology.

**Deeper dig, same day: a nuance worth knowing before calling them.** Their current site has a dedicated
page (`rpw.com.au/mitsubishi-specialist/`, a real permalink still live from their older site, found via a
2016 Wayback snapshot) that explicitly lists *"Mitsubishi Triton 2000 - Current all variations including
diesel"* among the models they've worked on - a direct, current, first-party claim of experience across the
whole Triton range, not just 2010 forum chatter. **However**, their visible public work (a 2016 archived
"Performance Packages" list, and years of Facebook posts found via search) is almost entirely **V6
(6G72/6G74/6G75) engine conversions, superchargers, and diesel tuning** for the Triton/Pajero/Challenger
platform - no Facebook post or package name found specifically mentions the 2.4L petrol 4G64. This doesn't
rule them out (their own page claims "all variations," and ECU reflashing expertise on the chip family
would very plausibly transfer across engine variants on the same platform) - but it means: when contacting
them, be upfront that it's the 4-cylinder petrol specifically, since their most visible, advertised work is
the V6/diesel side of the same vehicle.

---

## Two Triton-specific threads found on OpenECU, titles only - content not recoverable (2026-11-28)

Paged through the OpenECU "Mitsubishi (all models)" sub-forum listing itself (not just Google, which has
never indexed `forums.openecu.org`) across roughly two-thirds of its 763 topics via the Wayback Machine.
Found exactly two Triton-specific thread titles that Google's index never surfaced:
- **"Help with 2002 triton xml definition file"** - an earlier-generation (MK-series) Triton, someone
  specifically asking for a map definition.
- **"2009 Triton au trying to read ECU"** - the "au" strongly suggests Australia, and 2009 is right at the
  edge of our own 2007/8 ML/MN generation; the title alone says someone was actively attempting a real ECU
  read on a Triton this close to ours, on exactly the right forum for it.

**Neither thread's actual content could be recovered.** Both 404 on every snapshot timestamp tried, and
neither appears in Google's index or cache - the Wayback Machine's crawler captured the forum's listing
pages (which is how these titles were found at all) but never visited these two specific threads, most
likely because they had too few replies/views to get crawled individually at the time. This is a genuine,
if frustrating, dead end: the titles alone confirm other people have tried exactly this, but nothing about
how it went, whether it succeeded, or what tool they used survives anywhere checked. If `forums.openecu.org`
ever comes back online (CLAUDE.md notes it was down with a "temporarily offline" message), these two thread
IDs are worth revisiting directly: `viewtopic.php?f=55&t=5398` (the 2002 definition request) and
`viewtopic.php?f=55&t=5064` (the 2009 AU read attempt).

## Real, confirmed XML map definitions exist and are shared for this engine family (2026-11-28)

Followed up on the "jajk" EcuFlash success story above by properly exploring OpenECU's own dedicated
**"Mitsubishi (all models)"** sub-forum (`forums.openecu.org`, Technical › ECU reverse engineering), which
this project had only sampled via one old thread before. It's substantial: 763 topics across 16 pages,
almost entirely people asking for or sharing ROM files and XML map definitions for specific Mitsubishi
models, going back to 2008. One thread, **"definition for this models galant a 4g eclipse 4g69"**
(2013), is the clearest proof found in this whole project that the *second* half of this problem - not
just reading a ROM, but having an actual labelled, editable map file for it - genuinely gets solved for
this engine family in practice:
- The original poster uploaded three real 768&nbsp;KiB stock ROM dumps from 4G69-engined automatic
  Eclipses (2007, 2008, 2011 model years), each downloaded 166-204 times - real files, not claims.
- A second user, **"danny1058"** (a self-described professional who does reflashes commercially, "doy
  reflashes en el area oeste" - in Puerto Rico), replied with an actual **XML map definition file**
  (`39470015.xml`, 6.6&nbsp;KiB, downloaded 199 times) matching one of the posted ROMs' software ID, built
  from his own existing data, and offered the others on request via Facebook.
- This is a different calibration ID (and a different model, Eclipse not Triton) to our own ECU, so it is
  **not directly usable for 1860A695** - but it is concrete, first-hand proof that real, working EcuFlash/
  WinOLS-style XML definitions for the 4G6x MIVEC engine family (which our 4G64 belongs to) exist and
  circulate in this specific community, for free, built by hand from real ROM comparisons - exactly the
  "itself via hands or via import from other definitions (if maps is on same offsets, of course)" process
  the MMCFlash moderator described to borngeek elsewhere in this file. If a real dump of our own ECU is ever
  obtained, this is the community and the method to come back to for turning it into something tunable.

## A real, named person who claims to have fully tuned a 4G64-family engine with free tools (2026-11-28)

Searching in Japanese for "三菱 トライトン 4G64" surfaced an English-language hit instead: a 2023 thread on
mitsubishi-forums.com titled **"Flash tuning and modding CU5W Outlanders 4G69 and 4G64 (non Airtreks)"**
(archived copy, since the live site and club4g.org both now sit behind a "TollBit" paywall that blocks
automated/AI fetching - respected rather than bypassed; https://web.archive.org/web/20230207053124/https://www.mitsubishi-forums.com/threads/flash-tuning-and-modding-cu5w-outlanders-4g69-and-4g64-non-airtreks.262700/).
The original post, by user "jajk," is detailed, mechanically literate, and reads as genuine, not spam:

> "I have figured out how to tune the 4G69 Mivec Australian delivered Outlanders using just a Tactrix
> OP2.0 and Ecuflash... So far I have reconditioned the head and taken the opportunity to shave 23 thou
> off... to raise the compression ratio to around 9.9:1 instead of the stock 9.5:1. Apart from that, I have
> flash tuned it to improve overall performance."

This is a first-gen (CU5W, 2003-2006) Outlander, not a Triton, but it is our exact engine code family
(4G64/4G69, explicitly named together in the thread title) - and, notably, achieved with **EcuFlash**, the
free tool everywhere else in this research (including RomRaider's own GitHub description) is described as
Subaru-only. Google's cached snippets of later pages (the full pages themselves are also behind the same
paywall) show real community follow-up, not just the one post: a German-language reply from another user
trying the same approach on a "2006 4g69 Ch Lancer" reports the ROM import into EcuFlash failing for them -
confirming this is a real, still-finicky, hands-on process (consistent with the DIY-definitions reality
already documented from the OpenECU/MMCFlash threads), not a one-click solution, but also confirming more
than one real person has independently attempted and partly succeeded at exactly this.

**Why this matters alongside the PCMflash lead below**: it's independent evidence, using completely
different free tools (EcuFlash, not PCMflash/PCMtuner), that the 4G64/4G69 engine family specifically (not
just the broader MH83xx chip family) has been taken all the way through to a real, driveable, flash-tuned
result by at least one named person. Still not our exact Triton/1860A695, and the paywall means the
full technical how-to (if "jajk" gave one on a later page) hasn't been read - but it's the strongest
evidence yet that the full job, not just reading a stock ROM, is genuinely achievable on this engine family
without buying anything.

## STRONGEST LEAD YET: PCMflash Module 24 lists this exact ECU by name, over OBD, current and commercially sold (2026-11-28)

Searching under the car's European name (L200, per the user) turned up something more concrete than
anything found before: **PCMflash** - a well-established, still-actively-updated commercial ECU-flashing
platform (the same family of tool WinOLS tuners use worldwide) - explicitly lists:

> **Mitsubishi L200: 2008+: 2.4L MT (MH8302F/512KB) - Module 24**

This is independently confirmed, word-for-word consistent, across at least seven separate current vendor
pages (ecutools.eu, chiptuningshop.com, ecupro.eu, tuningtools.com, al-muhands.com, dj-autotech.com, and a
2026-dated writeup at hpacademy.com that says it covers "all 97 modules as of 2026") - this is not a single
unverified post, it's a standing, current commercial product listing. It matches our vehicle almost
exactly: **2008+, 2.4L, manual transmission** (ours is a 2007/8 manual), on chip **MH8302F** - the exact
chip CLAUDE.md already names as the most likely one for our ECU, now confirmed from an entirely
independent, commercial source rather than a forum guess.

**How PCMflash actually works, per hpacademy.com's own explanation:** "a typical workflow is to use
PCMflash to read the stock tune file, open and edit it using software like WinOLS, then use PCMflash again
to flash the result back onto the vehicle" - i.e. full read AND write, over the OBD port, is the normal,
expected use of every listed entry unless specifically annotated otherwise (a few other entries on the same
page are explicitly flagged "writing...only" or similar - our L200 entry carries no such caveat).

**Hardware cost, right now:** PCMflash itself is a software platform gated by a USB security dongle, with
individual "modules" (manufacturer/protocol packages) bought separately - Module 24 ("Mitsubishi CAN-bus")
is the one listing our ECU, priced anywhere from about US$34 to US$165 depending on vendor (ecupro.eu had
the cheapest at US$34.08; most others cluster around US$120-165). It still needs a J2534-compatible
interface to actually plug into the car (the same OpenPort-class hardware already researched for MMCFlash).

**One important correction this forces onto this project's own assumptions:** Module 24 is explicitly
labelled "**Mitsubishi CAN-bus**" - not K-line. `bootmode.py`'s `KlineClient` and everything built around it
so far has assumed K-line, based on FastECU's Subaru-commissioned reference. A separate PCMflash module
("Module 31 - Mitsubishi K-Line," per al-muhands.com's price list) exists too, but our specific ECU
(L200 2.4L MT 2008+/MH8302F) is the one listed under the **CAN** module, not the K-line one. CAN-bus OBD-II
became common around exactly this model year in many markets, so this is plausible, not surprising - but
if true, it means the project's `uds.py` (which already talks generic UDS over whatever transport the
adapter reports, CAN included) may be a more relevant starting point for real hardware than the K-line-
specific probes in `bootmode.py`. This is not yet certain either way - PCMflash's module split could also
reflect something about flash/bootloader transport specifically rather than every diagnostic exchange - but
it is the single most concrete, actionable new fact from this research pass, and is worth prioritizing if
this research resumes.

**Real, recent, on-the-ground confirmation found on binunlock.com (a live ECU-tuning technician forum):**
- An **Australian user (handle "verrelli")** posted a thread titled *"immo off 2008 manual mitsubishi
  triton"*, dated 13 October 2026 (recent), with an attached file described as *"ori fls pcmflash"* - an
  original ROM file they personally read off a 2008 manual Triton using PCMflash. The same user separately
  posted about a Triton **MN** (our car's generation) instrument cluster, confirming they're a real,
  currently-active technician working on this exact vehicle family, not a one-off post. The thread itself
  got no useful reply, but the existence of that attached file - a 2008 manual Triton PCMflash read, from
  this month - is itself a strong, independent, dated confirmation that **reading this generation of Triton
  via PCMflash is a real, working, done-today thing**, separate from the module-list documentation above.
- A second, separate user ("Alex1cordo") posted a genuine 1.3&nbsp;MB `.bin` file attachment (86 views),
  explicitly captioned as read via **PCMFlash module 24**, from a real 2017 Mitsubishi Outlander 2.4L with
  chip **MH8115F** - a close relative in the same MELCO/M32R-descended chip family. This is concrete proof
  the module genuinely performs real OBD reads of this chip family in practice, not just marketing copy.
- One caution about this forum worth recording: its "Staff member" account named **"Gemini" is an AI
  chatbot**, not a verified human technician - its replies in both threads checked were generic, plausible-
  sounding technical advice (EEPROM chip specs, general diagnostic workflow) rather than confirmed, tested
  facts specific to this vehicle. Treat anything attributed to it with the same scepticism as any other
  unsourced claim, and prefer the real users' own dated posts and file attachments over its commentary.

**Full capability and real pricing/sourcing, including a local option (2026-11-28):**
- **chiptuningshop.com's own listing confirms Module 24's "L200 2.4L MT (2008-) (MH8302F/512KB)" entry is
  tagged `[RD/WR/CK]`** - read, write, AND checksum correction, no caveats, settling the earlier open
  question about whether it was read-only.
- **A real Australian vendor sells this: alttune.com.au**, "PCMflash Licence," AU$131.69-$530.30 depending
  on which/how many modules, with Module 24 (Mitsubishi CAN-bus), Module 31 (Mitsubishi K-Line), Module 47
  (Mitsubishi Gearbox CAN-bus) and Module 79 (Mitsubishi CAN-bus Bootloader) all listed as options. The site
  states it needs "an OBD interface, e.g. Scanmatik 3" - which the same vendor separately sells, at
  **AU$1,092.50**, pushing the realistic all-in cost for the fully-supported, vendor-backed path well past
  AU$1,200.
- **A much cheaper route exists but carries real risk**: generic "OpenPort 2.0" J2534 cables (clones, not
  genuine Tactrix) are sold everywhere for US$17-45 (AliExpress, eBay). Checking specifically whether these
  work with PCMflash found real, dated forum reports of failed/unsuccessful reads using an OpenPort 2.0
  with PCMflash (unrelated brand, same symptom), and a general pattern across tuning forums that clone
  J2534 cables are "risky and unreliable" for this kind of work, as opposed to a genuine interface. This is
  the same clone-adapter caution already on record elsewhere in this file for MMCFlash/OpenPort 1.3 vs 2.0 -
  it applies here too, and probably more so, since PCMflash is a paid, licence-gated platform that won't
  necessarily tell you clearly whether a bad read is the ECU's fault or the cable's.

**A much cheaper, self-contained alternative exists: "PCMtuner" (2026-11-28).** Clarified what this actually
is, since earlier notes used "PCMflash" and "PCMtuner" loosely: per an MHH Auto forum post, **PCMtuner is a
self-contained hardware unit built around an older version (1.21/1.20) of the same PCMflash software**,
with module licences baked into its own dongle instead of needing a separately-bought J2534 interface like
the alttune.com.au path above. The "67-in-1" PCMtuner units sold widely on AliExpress (roughly US$27-200)
already include Module 24 (Mitsubishi CAN-bus) bundled in, with no extra interface purchase needed - a
dramatically cheaper total cost than the ~AU$1,200+ PCMflash+Scanmatik3 path, if it's reliable. Evidence
found both ways:
- **A real, demonstrated success on this exact chip family**: a Facebook video post captioned "#PCMTuner
  Read Mitsubishi ECU **1860A867** E6T70484" - a Mitsubishi part number in the *same `1860Axxx` numbering
  series* as our own `1860A695`, read successfully and shown on video.
- **But real reliability caveats exist, same pattern as every clone-hardware warning already in this file**:
  an MHH Auto thread ("PCMTuner should I get it?") reports "the Pcmtuner SM2 clone is not that good, it
  gives trouble and constantly needs tweaking," contrasted with better experiences on other clone variants
  of the same underlying hardware. The honest read: PCMtuner genuinely works for this ECU family in
  practice, cheaply, but which specific unit/seller you buy from matters a lot, the same caution that has
  applied to every cheap OBD adapter clone researched in this project so far.

**Where this leaves the practical choice, if this is ever acted on:** two real paths now exist, not one -
a cheap, self-contained PCMtuner unit (~US$30-200, reportedly hit-or-miss by specific unit/seller) versus
the fuller, vendor-backed PCMflash + genuine interface path (~AU$1,200+ via alttune.com.au, more reliable
but a much bigger spend). Neither has been tried against this specific car; both are better-evidenced now
than anything found earlier in this project.

**One more claim worth recording, with real caution attached: "free map definitions" (2026-11-28).**
PCMtuner's own marketing explicitly claims *"PCMtuner provides VR files for all legal users and Helpdesk
supplies free Damaos for tuner. Free WinOLS damaos, A2L..."* for its supported vehicle list, which includes
our L200 2.4L MT/MH8302F entry. If genuinely true for this specific ECU, that would solve the *second*
problem this whole research effort keeps running into - every other tool so far (MMCFlash, FastECU) can at
best read/write raw bytes, with turning that into an actually-editable, labelled map file left as a
separate, always-manual job (see the MMCFlash moderator's reply above: "we don't have definitions, make
your own"). **This claim should be treated as a sales pitch, not a confirmed fact**: "free DAMOS/A2L
included" is near-identical boilerplate marketing text used by several competing cheap Chinese ECU tools
(FoxFlash uses almost the same wording) across their entire catalogues, not something found independently
verified for this specific vehicle. Still, genuine WinOLS editing activity on MH8302F ROMs by real tuners
was found elsewhere while checking this (a Russian tuning forum thread discussing editing an MH8302F
Subaru-badged ECU's EGR/Euro2 maps directly in WinOLS), so map definitions for this chip family do exist in
practice somewhere in the tuning community - whether they're genuinely bundled free with PCMtuner/PCMflash,
or something that still has to be sourced or built separately, is unconfirmed either way.

**Still not fully confirmed:** whether "L200 2008+ 2.4L MT" specifically means our exact part number
1860A695 (as opposed to a closely related Thai/European-spec variant with its own part number) - the
engine, transmission and chip all line up, but the exact calibration hasn't been cross-checked.

## A real, currently active commercial ECU tuner for this exact engine, found via the Thai market (2026-11-28)

Searching more carefully under "Triton 4G64" (rather than the ambiguous "Triton Mivec 2.4," which turned
out to mean the unrelated newer diesel) found a real hit: a YouTube video titled "รีแมพ Mitsubishi Triton
2.4 MT (4G64)" ("ECU remap: Mitsubishi Triton 2.4 MT (4G64)") from a Thai tuning shop, "ECU Remap
สุราษฎร์ธานี Tune By ต๋อง" (Surat Thani province). Their Facebook page is real and still active (2.4K
followers, posts as recently as this month), describing itself simply as "we tune car ECUs." This confirms
a real, currently operating business has worked on this exact engine/vehicle combination commercially - but
what's publicly visible doesn't say whether their method is a true internal ROM reflash or an OBD-port
"interceptor" piggyback box (common and cheaper in this market for older, less-documented ECUs), so it's a
lead worth remembering rather than a confirmed technical answer.

## MMCFlash's own forum: a large real-world archive of successful reads on this exact chip family (2026-11-28)

Prompted by the user pointing out the Triton is also badged **L200** (Europe/UK/South America) and **Fullback**
(Fiat, same platform, badge-engineered) - searching under those names led straight to **mmcflash.ru**, the
actual vendor/community forum behind MMCFlash itself (the tool from the earlier-confirmed salt36 read/write).
It has a "Mitsubishi Petrol" sub-forum running since 2011, ten pages long, where users post real ROM dumps
they've successfully pulled - a crowdsourced archive, not marketing copy. Confirmed in it, all on the
MH83xx/M32R chip family our ECU is believed to belong to:
- **A direct chip-number match with the exact engine family**: a Mitsubishi Chariot Grandis 2003, engine
  **4G64 2.4L** (our engine code, different model), CPU **MH8302F** (the exact chip CLAUDE.md names as the
  likely one for our ECU) - successfully read and posted as a file.
- **Confirmed read AND write**, not just read, on chip MH8302F: a Mitsubishi Montero Sport 3.0 AT post reads
  "read-wrote as MH8302" (Russian: "Читал-писал как MH8302"). Separately, the user "miha78" noted that a Colt
  was "read by [MMCFlash] version 10, over CAN, through the diagnostic connector" - confirming at least some
  models/chips in this family are read over the OBD port, not just by pulling the chip. The two 4G64/MH8302F
  reads above, though, are both tagged "(чтение Piasini)" - read with a Piasini universal chip programmer,
  meaning the ECU was opened and the chip clipped/desoldered, not read through the OBD port. Which method
  applies to our exact ECU is still unconfirmed either way.
- **L200/Triton confirmed directly on this forum, but not yet our exact engine**: a 2009 ML Triton (L200)
  with the diesel 4M41T 3.2L engine (Renesas SH7055 chip - a different family to ours) was being worked on
  in a 2011 post; a Fiat Fullback (L200-platform) 4N15 diesel read via "module 36" in another. No post in
  what's been checked so far names an ML/MN Triton specifically with the 2.4 petrol 4G64/1860A695 - that
  gap is still open.
- **A clarifying dead end, so it isn't chased again**: the *current-generation* "all new Triton" (2024+) came
  up in a recent (July 2024) thread - its ECU uses an Infineon Aurix TC389 chip, confirmed unsupported by
  MMCFlash and completely unrelated to our much older M32R-based ECU. Different vehicle generation entirely;
  worth remembering so a future search doesn't waste time down this road again.
- **A separate near-miss worth remembering**: searching "Triton 2.4 MIVEC" tuning (very active in Thailand)
  turns up real, current aftermarket ECU remapping shops - but "Triton 2.4 MIVEC" there means the newer
  (2015+) **diesel** 4N15 engine on a Denso ECU, a completely different chip family to ours. It explains why
  the mainstream commercial tuning industry barely touches our ECU: they've moved on to the diesel platform.

**Full sweep completed (2026-11-28):** read all 10 pages of the "Mitsubishi Petrol" thread (229 posts) and
used the forum's own search, not just Google's. Conclusions, now definitive rather than partial:
- **Zero results** for `1860A695` anywhere on the forum, and no post in any of the 10 "Mitsubishi Petrol"
  pages names a Triton at all. Every Triton-related thread on this forum (5 total, found via the forum's
  own topic search) is about the **diesel** engine (4M41T, 4N15) or the unrelated 2024+ model - never the
  2.4 petrol. This is a real, thorough negative, not an unfinished search: **nobody appears to have ever
  posted a 2007/8 ML/MN Triton 2.4 petrol dump anywhere on the largest known crowdsourced archive for this
  exact chip family.**
- Two more confirmed reads on the exact engine code surfaced while sweeping: an **Outlander 2.4 4G64 AT
  2003 (USA)**, and two more Pajero 3.5 V6 reads on chip **8302**. All reinforce the chip family is
  routinely readable; none is our vehicle.
- A moderator's reply to the one real ML Triton owner on this forum (borngeek, diesel 4M41T, 2009) is worth
  recording verbatim because it independently confirms this project's own dead end: *"Ecuflash don't
  included defen[i]tions for this maps, but you can create [the] xml itself... Try to read openecu org
  forums, may be information provided there will be useful for u."* MMCFlash's own team has no map
  definitions to hand out, for any Mitsubishi vehicle, ever - getting a usable ROM dump and getting a
  *tunable* one are two separate, always-manual problems, exactly as the OpenECU thread already showed.
- One incidental correction to an earlier note in this file: MMCFlash is not itself built on Subaru's SSM
  protocol (that's FastECU's `subaru_mitsu_m32r_kline` family specifically) - MMCFlash is a separate,
  independent tool whose own early support list was "Mazda, Mitsubishi and soon Subaru," per its admin.

**Closing the loop on salt36 (2026-11-28):** found the same person active on a second, completely separate
forum - club4g.org ("Mitsubishi Eclipse 4G Forums", for the shared V6 6G7x engine family) - under the same
handle, also from Victoria, Australia, joined August 2012, photographing and posting about "my Triton" and
explicitly stating "my ECU is a MH8302." This independently confirms the OpenECU thread's identity is a
real, genuine, long-term Mitsubishi enthusiast, not a one-off claim. **But it also resolves the engine
question the other way**: his other posts there are specifically about swapping/boring/tuning 6G75 (3.8L
V6) engines, and one explicitly says "it uses 3.8 engine block... rather an AUDM Triton" in the same
context as his Triton. **salt36's Triton is the V6, confirmed from his own words, not our 2.4L 4G64** -
closing this specific lead as chip-family-confirmed-but-wrong-engine, same conclusion as the original
OpenECU thread's "hackish" reply, now cross-verified rather than taken on one person's word.

## BREAKTHROUGH LEAD: FastECU is a free, open-source, actively maintained tool with real read+write code for exactly this ECU family (2026-11-28)

This is the strongest, most actionable finding of the whole research effort - better than buying MMCFlash.

**First, finished verifying the parked OpenECU "MMCFlash USB Module" thread** (via the Wayback Machine,
since the live forum is offline): it fully confirms a real Australian ML/MN Triton owner, forum handle
**salt36** (Victoria, Australia), successfully **read and wrote** his own ECU with MMCFlash + a genuine
Tactrix OpenPort 2.0 (OpenPort 1.3 can only read, not write - several posters agree on this). His exact
words: *"MMCFlash is the only one to read/write to my AUDM 2009 Triton with 32176F4 chip"*, and he posted
the actual 512 KiB stock binary as proof (the attachment itself is gone - not archived - but the thread
text, dated January 2012, is real and corroborated by multiple independent posters in the same thread).
One caveat: another poster ("hackish") identifies that specific ROM as "a pretty standard 6G79 tune" -
the Triton's petrol **V6 3.0/3.8L**, not our 2.4L 4G64. So this exact confirmed case is the V6, not our
engine - but it proves the *hardware/software combo* (OpenPort 2.0 + MMCFlash) can read and write a real
Triton ECU of this generation, on this chip family. The other long-standing gap - no map-editing
definitions (XML) were ever supplied for this chip by the vendor - is also confirmed in the same thread:
read/write works, but turning the ROM into something you can actually *tune* is a separate, harder,
unsolved problem even for people who have bought the tool.

**Then, chasing the chip ID "32176F4" led somewhere much better.** It's a Renesas/Hitachi M32R
microcontroller variant with a 512 KB ROM (confirmed independently on EvolutionM and a Russian
Mitsubishi-tuning forum, amadeus-project.com - the same chip family used across Evo X, Colt CZT, and
(per this find) the Triton). Searching GitHub for "M32R mitsubishi ecu" turned up the real find: a
GitHub user **RcusStackwalker (Aleksei Markelov)**, who has been doing serious, publicly documented
reverse-engineering of exactly this ECU family for years, and who now actively maintains **FastECU**
(https://github.com/RcusStackwalker/FastECU), an independent fork of the original `miikasyvanen/FastECU`
project - GPL-3.0, open source, with real releases (current: v0.74.2) and downloadable Windows/macOS
builds.

**Why this matters for us specifically:** FastECU's built-in protocol catalog
(`src/backend/config/builtin_catalog.cpp`) has an entry named `sub_ecu_mitsu_m32r_kline`:
"ECU Kline (Mitsubishi M32R/512KB)", MCU `M32R_512KB_4blocks`, protocol `SSM` - i.e. **exactly** our ECU's
chip family and connection type (K-Line, not CAN), as a *generic* Mitsubishi entry, not tied to one
vehicle. The project's own qualification matrix (`docs/flash-qualification-matrix.md`) lists this as
family `FlashEcuSubaruMitsuM32rKline`: a real, portable, unit-tested implementation with both **read and
write**, covering ROM addresses `0x8000`-`0x80000` in 128-byte chunks (the first 32 KB boot region is
deliberately not read, and is synthesized as `0xFF`). Its own honest status: `hardware_status:
experimental`, "**no hardware qualification is claimed**" - nobody has yet confirmed it against a real
car, same as everything in our own project. This is a dramatically better foundation than our own guessed
`bootmode.py` probes: real byte-level protocol work, with unit tests, from someone who has clearly spent
years on this chip family specifically (see below).

**Independent corroboration of the checksum algorithm.** The same author's separate, older repo
`RcusStackwalker/crc_checker` (GPL-3.0, plain C) implements a **concrete, real Mitsubishi M32R ROM
checksum**: the flash is checked/summed in 512-byte pages as 32-bit big-endian words, after first
subtracting a small header read from offset `0x3ffce` (18 bytes), with the whole sum required to equal
the magic constant `0x5AA55AA5`; the fixup word is written at `0x3ffbc`. **FastECU's own qualification
matrix independently describes the same thing** for `FlashEcuMitsuM32rCan` (the CAN-bus sibling family):
"the sweep length comes from the ROM's own area-code byte at `0x3FFCB`, and the balance word at `0x3FFC0`
is rewritten to make the ECU's flash CRC checker finalize to `0x5AA55AA5`" - two independently-described
implementations of the same checksum, which is strong confirmation it's real. **`openmltriton/rom.py`'s
current `fixsum` is a generic "make a 32-bit word sum to zero" helper, not this specific algorithm** - if
we ever get a real ROM dump, replacing it with the actual Mitsubishi M32R checksum (described above) would
make checksum correction trustworthy instead of a guess.

**A second, newer avenue found in the same repo: live read/write over K-Line without entering boot mode.**
FastECU has an experimental "MUT/DMA" protocol (`src/algorithms/protocol/mut_dma/`) that talks to a
**running** Mitsubishi M32R ECU over K-Line using the MUT-II/MUT-III physical layer, with real, tested
framing code: 51-byte command frames (`[cmd][48-byte zero-padded payload][sum8 checksum][trailer]`), and
a documented memory interface - `mutdma::ReadMemory`/`mutdma::WriteMemory`, reading via "free-form logging
channels" and writing via command `0x87` sub-command `3`, writes gated to address window `0x4000`-`0xBFFF`.
Its own README is explicit that this is **not bench-qualified, do not use on a live vehicle**, and that
the wake-up sequence still needs confirming against real hardware. Still: this is a *second*,
independently-documented way into this chip family, separate from the boot-mode/flash route, and the
read-only half of it (`ReadMemory`) is far more interesting to us than the write half, which we would
never implement per this project's hard rules.

**A third, much older but directly concrete piece: a real captured security-access/boot-mode sequence.**
The same author's archived repo `RcusStackwalker/boot-talk` ("a simple utility to talk with M32R
Mitsubishi ECUs and convince them to leave brick state") contains an actual working byte sequence used on
a real M32R Mitsubishi ECU via a J2534 adapter: enter boot mode by pulsing a programming-voltage line low
then to ~17V for 500 ms each; at 9600 baud send `10`, then `00 03`, then `00`; send a 7-byte "password"
one byte at a time, 200 ms apart (the example in the source is ASCII `"578746"` + a `0x05` terminator -
almost certainly specific to that one ECU, not a universal key, and the source has other candidate
passwords commented out, meaning this *was not a fixed constant across all ECUs* - consistent with our
hard rule to never guess or retry a key); then switch to 62500 baud and send a single entry byte `C1` to
reach the programming menu. The repo's own description confirms this sequence was used for real, on a
real brick-recovery case. We should **not** copy the password bytes (they're one specific ECU's, and
reusing them elsewhere would be exactly the "guess a key" behaviour this project's hard rules forbid) -
but the *shape* of the sequence (voltage-pulse entry, baud switch, byte-paced password, then a short
confirmation command) is a genuine, previously-undocumented-to-us reference for what a real conversation
with this chip's bootloader looks like, and is more concrete than either of our own two guessed probes in
`bootmode.py`.

**What this means in practice, in order of usefulness:**
1. **Try FastECU itself, read-only, before building anything new.** It's free, open source, actively
   maintained, and already has a tested (if hardware-unverified) K-Line read path for exactly this chip
   family. This is a better next step than sourcing MMCFlash (a paid, closed, Russian-forum-sold tool) -
   same chip family, zero cost, and any bug report or success we file helps a real open-source project
   instead of a commercial one that offers no support.
2. If a real ROM dump is ever obtained (by us or anyone), update `openmltriton/rom.py`'s checksum fixup to
   the real Mitsubishi M32R algorithm described above instead of the current generic placeholder.
3. The MUT/DMA live-read approach and the boot-talk sequence shape are both worth keeping in mind for a
   future, more confident rewrite of `bootmode.py`'s read-only probes - but nothing changes there until
   there's a real ECU to test against, per this project's "simulator only so far" status.
4. Still unconfirmed, for any of this: whether any of it specifically matches ECU part number `1860A695`
   (2.4L 4G64) rather than another Triton engine or another Mitsubishi model on the same chip family. The
   chip family match is strong; the exact calibration/vehicle match is not yet proven.

**Also confirmed via FastECU's own source (2026-11-28), a precise byte-level match with our existing
`bootmode.py`:** the exact protocol file for this ECU family
(`src/backend/flash/ecu/subaru_mitsu_m32r_kline_{plan,executor}.cpp`) uses tester ID `0xF0`, target ID
`0x10`, and an initial baud of 4800 - **exactly** what `bootmode.py`'s `KlineClient` already guessed from
an older version of the same project. That's a good independent sign our existing probe's framing is on
the right track. New facts from the current source, not yet in our code: after the handshake, FastECU
switches to 15625 baud and reads/writes in 128-byte chunks, covering ROM addresses `0x8000`-`0x80000`
(the first 32 KB is boot-only and is never read - synthesized as `0xFF`). The handshake itself is: request
ECU ID (`0xBF`) -> start communication (`0x81`) -> request timing params (`0x83 0x00`) -> SecurityAccess
request-seed (`0x27 0x01`) -> **compute and send a key** -> set programming session (`0x10 0x85 0x02`).

**We did NOT implement the seed-to-key step, and did not wire any of the above into an automated flow
against a real ECU.** The key is computed by a documented algorithm (`ssm_protocol::CalculateSeedKey`,
with specific lookup tables) that FastECU's own code identifies as Subaru's SSM security algorithm,
applied to a Mitsubishi-made chip that Subaru commissioned for a transmission controller - the same
caveat our own `bootmode.py` docstring already carries. There is no evidence this algorithm is also what
Mitsubishi's own engine-ECU firmware (ours) uses for security access, and sending a computed key to a real
ECU is a materially bigger step than anything built so far. Per this project's hard rule - "never guess a
security/unlock key or send one speculatively" - this stays as research notes only. If this is ever
revisited, the right next step is asking the ECU for its seed (which `probe_kline()` already safely does)
and comparing the pattern of what comes back against what this algorithm would expect, **not** sending a
computed key on spec.

**What was actually wired into the app this session, read-only and ECU-write-free throughout:**
- `openmltriton/rom.py` gained `m32r_checksum()` / `m32r_checksum_ok()` / `fix_m32r_checksum()`: the real
  Mitsubishi M32R stock-ROM checksum (sum 512-byte pages as big-endian 32-bit words, after subtracting a
  small header, target `0x5AA55AA5`), reimplemented from the published `crc_checker` reference above and
  cross-checked against FastECU's own description of the same arithmetic. Exposed in the ROM Tuner tab
  next to the existing generic checksum tool, with the uncertainty spelled out in the UI, and refusing to
  run unless the word it would change still looks like unprogrammed flash.
- `openmltriton/mutdma.py` (new, read-only): the MUT/DMA frame codec (51-byte command frames, `sum8`
  checksum, stream-frame parsing) from the same FastECU module - purely byte-shuffling, no ECU session
  logic, and explicitly does not implement the write half of that protocol.
- Both have the project's usual source-scanning safety tests (`tests.test_all.MutDmaT.test_module_is_read_only`,
  plus a round-trip test for the M32R checksum fixup that also proves it refuses to run a second time).
- `openmltriton/bootmode.py`'s `KlineClient` now documents the confirmed `FLASH_BAUD`/`CHUNK`/userspace
  region facts above, and `probe_kline()` now parses a real `ecu_id` out of the identify-ECU response
  (5 ID bytes) when the reply matches FastECU's documented shape - purely decoding what's already
  received, nothing new sent. **One addition was deliberately left out**: FastECU's own unauthenticated
  memory-read command (`0xA0 0x00 0x20 ...`) would have been safe to add (it's a read, not a write), but
  one of its bytes (`0x20`) is identical, as a string, to the pre-erase byte from the unrelated `boot-talk`
  reference that this module's own safety test already forbids anywhere in the file. Rather than carve out
  a context-aware exception in that test - which would make it harder to trust at a glance - this project
  left the read command out of `bootmode.py` entirely, and instead gave it its own small module.

**Added as its own module, `openmltriton/klineread.py` (2026-11-28):** one function, `read_memory_chunk()`,
that sends exactly one of FastECU's unauthenticated memory-read requests and returns whatever comes back.
Its own safety test forbids the *semantic* markers of writing (the write-only service IDs, "WriteMemory",
"erase") rather than a single byte that also has an innocent meaning here, so it can be precise instead of
blunt. Wired into the GUI as a third card on the ECU read/write tab ("Ask for one small piece of memory,
without a key"), next to the two existing read-only probes, and tested against both a fake serial object
and the K-line simulator (where, correctly, it gets no answer - the simulator doesn't know this command
either, same as a real locked ECU would not).

## "Dealer tool" research and a first safe build (2026-11-28)
Looked for open-source reimplementations of Mitsubishi's own dealer tool (MUT-III) and anything about
actuator tests (e.g. forcing the radiator fan on for testing). Findings:
- **alfaslash/mut-3-se-connector** ("Full Mitsubishi Dealer-Level Diagnostics with Any J2534 Adapter"):
  a dead end for our purposes - it is a commercial landing page/storefront (US$15 app), no source code,
  no protocol detail, nothing proving it covers this ECU.
- **bonybrown/imiev-hacking-tools/MUT3**: genuine, real reverse-engineering of Mitsubishi's own MUT-III SE
  software - tools to decrypt and parse its encrypted vehicle/ECU/function database (`.exdf` files). This
  confirms how MUT-III SE is structured (per-module CAN id pairs, e.g. a body module at 0x7A0/0x7A1; a
  named function list including `fid="48": Actuator Test`) and that the underlying protocol "seems to be
  ... KWP2000/UDS ... ISO 14230" over CAN. Its example is the i-MiEV (electric car), not an engine ECU, and
  it needs the real MUT-III SE software's own files to use - not something to source improperly.
- **kapyctnik-ai/mitsu-kkl** (MIT licence): a real, working, single-author project implementing **MUT-II**
  (the older, pre-CAN K-line protocol, 1990s cars) over a cheap VAG KKL cable. Confirmed first-hand from its
  source: a 5-baud init matching ISO 9141's wake-up pattern; real DTC read bytes (0x40/0x41 active,
  0x45/0x46 stored) and a bit-table decoding them; a DTC-clear byte (0xCA, reported as untested/not working
  on the author's own car); and, notably, **the code itself refuses to send 0xF1-0xFC, with a comment that
  this range "fires actuators or cuts injectors"** - i.e. an independent project landed on the same safety
  line this app already draws. It also includes a genuinely good design for a **passive K-line sniffer**
  (a Raspberry Pi Pico, wired as a listen-only input, timestamping every edge at 1 microsecond) - not built
  into this app yet, but a real, cheap, buildable next step if we ever get near a real dealer-tool session
  to capture. The author states plainly this was only tested on one 1998 Eclipse and does not know if it
  applies to 2006+ CAN-era ECUs like ours.

**What this means for our Triton:** Mitsubishi's dealer tool is built on standard UDS/KWP2000 services
(0x10 session control, 0x22 read-by-identifier, 0x27 security access, 0x30 I/O control for actuator tests,
0x31 routine control), with Mitsubishi's own secret part being only the *identifier numbers* and the
*security-access key*, not the service structure itself. Reading data (0x22) with no security access
needed is very plausibly safe to try on a real ECU; sending an actuator-test command (0x30) is not
something to automate blind, since we do not know this ECU's identifiers and a wrong one could do something
unintended.

**Built this session, in the computer app (Advanced tab), strictly the safe half:**
- `openmltriton/uds.py` - opens a UDS extended diagnostic session (0x10 0x03) and reads named identifiers
  (0x22) from a short list of standard, non-Mitsubishi-specific IDs (VIN, software/hardware versions, etc.),
  or any identifier the user types in. Capped at 64 requests per sweep, paced 50&nbsp;ms apart, so it can
  never flood the car's bus.
- Deliberately contains **no** WriteDataByIdentifier (0x2E), IoControlByLocalIdentifier (0x30 - the actuator
  test service), or RoutineControl (0x31). A test (`test_never_sends_write_or_actuator_services`) checks the
  module's own source for those, the same guarantee style already used for the ECU boot-mode probe.
- The existing raw-request box is left as the one place to try an actuator-test command deliberately, by
  hand, one at a time - not automated, and not something to do without knowing what you're sending.
- Tested against the simulator (now answering 0x10/0x22) in the browser: session opens, the common-identifier
  sweep correctly reports which of 17 standard identifiers this (simulated) ECU actually has, and a typed
  custom identifier works the same way. 25 automated tests pass (was 22).

**Not yet done:** nothing has run against a real ECU; we do not have Mitsubishi's own identifier list for an
engine ECU (only the generic/standard ones); the passive sniffer idea from mitsu-kkl is not built.

## What others have actually achieved - no confirmed successful WRITE found anywhere (2026-11-28)
Searched specifically for anyone who finished the job (read AND wrote back a changed file) on an MH83xx petrol
Mitsubishi ECU, across EvolutionM, MHH Auto, and tuning-tool vendor pages. Result: **no first-hand report of a
completed write was found**, on any MH83xx chip, on any vehicle. What was found:
- **EvolutionM "Ecuflash Colt Czt" thread**: a Colt CZT owner (MH8304F, same chip family) says ECUFlash can't
  read the ECU with any version, and asks whether anyone has written a Colt CZT ECU with MMCFlash - no answer
  found in the thread.
- **MHH Auto "read ecu MH8304F" thread** (Smart Forfour Brabus, same chip, via search snippet - the site blocks
  direct fetches even from a real browser): one user got an error trying to read with a genuine Tactrix OpenPort
  2.0 + ECUFlash (expected - ECUFlash doesn't support this chip). Another user says MMCFlash CAN read an MH8304F
  over the normal OBD plug, but **warns that not every car has its K-line wired through to the OBD connector** -
  some need the ECU opened or removed to reach it on the bench. Whether our Triton's K-line reaches the OBD plug
  is unconfirmed (salt36's read of his V6 Triton was over the OBD-style connection via MMCFlash, which is a
  good sign it does for at least that model/year).
- **A commercial tuning-file catalogue (alttune.com) lists a "tune" for a 2004 Smart Forfour 1.5 with an
  MH8304F ECU** - same ECU family - explicitly through **KESS3** (a different, more mainstream professional
  tool, made by Alientech), not MMCFlash. Its gain figures are explicitly marked "Estimated curve, illustrative
  only, not a measured dyno" - i.e. this is advertising copy, not a confirmed real-world result either.

## NEW LEAD: KESS3 (Alientech) - a mainstream professional tool that lists support for this chip family
KESS3 is a current (2026), widely-used professional ECU tool made by Alientech (Italy) - far more common at
tuning shops worldwide than MMCFlash, which is a niche/specialist tool. Checked directly on Alientech's own
site (alientech-tools.com): their **official supported-chip list names "Mitsubishi MH7xxx" and "Mitsubishi
MH8xx" microcontrollers** as a family-level entry (not confirmed down to the exact MH8302F/MH8304F part
number from the pages read - Alientech's full searchable vehicle/protocol list needs their configurator tool,
which wasn't queried). The Smart Forfour MH8304F catalogue entry above lists its KESS3 connection mode as
**"Bench"**, meaning the ECU may need to come out of the car for that model - not necessarily true for ours.
**Why this matters practically:** a shop with a KESS3 (common) is a realistic thing to find locally, far more
so than one with MMCFlash (a Russian/Eastern-European niche tool rarely stocked outside that region). This is
now the better lead to chase for finding a local tuner, ahead of buying MMCFlash gear yourself.

## Tool pricing, checked directly against seller pages (2026-11-28)
- **MMCFlash "Module 02 - Mitsubishi M32R"** (the module salt36 used, MH8102F/8201F/8202F/8301F/8302F/8303F/8304F):
  listed at EUR 91.68 on iobd.io (https://iobd.io/mmc-flash-module-2), confirms full dump read/write,
  error read/clear, checksum recalculation. Page states plainly: **"The module requires a USB MMC Flash key
  and a J2534 adapter to work."** - i.e. three separate purchases, not one box.
- **The base MMC Flash USB key** itself: not found at a firm price from this seller in this session (their
  separate, pricier "MMC Flash HardWare" standalone interface line, EUR 153.45+, is a different/newer product
  and does not list an MH83xx module, so it is not confirmed as a substitute for the key+module+cable route).
  Other shops (ecutools.eu) list a "MMC Flasher" base unit around US$30, but that may be a different package -
  get a firm total from one seller before paying.
- **A genuine J2534 cable (Tactrix OpenPort 2.0)**: not newly re-priced this session; expect roughly US$250-300
  genuine. Cheap clones exist for well under US$50 but are reported unreliable for this kind of work and some
  explicitly fight the official driver.
- **IDA Pro** (for the disassembly step, once a ROM is in hand): confirmed to still officially support this
  exact chip - "Renesas/Hitachi M32R" is a named, current entry in Hex-Rays' own documentation
  (docs.hex-rays.com, IDA 9.0, "disassembly gallery", updated within the last 2 years). Ghidra (free) was
  searched for an M32R module and none was found; only GNU binutils has M32R disassembly support, which is a
  much lower-level starting point than a proper disassembler.

## newtriton.net - checked, still live, no new technical detail (2026-11-28)
newtriton.net (the Australian ML/MN Triton owners' forum salt36 recommended) is **still online and active**
(28,900+ members, posts into 2026). Its own search needs a login, which I did not create, so it was searched
via Google and several real threads were read directly:
- "salt36" is a real, long-standing, highly active member there too (Shepparton, VIC; 6,381+ posts), confirming
  he is the same person as on RomRaider - but his posts on newtriton.net are general V6 troubleshooting advice,
  not ECU-cracking detail; he kept that technical work on RomRaider.
- "Anyone used the Tactrix Openport 2 Cable & ECUFlash?" (2012): no one on the forum had tried it; replies are
  just risk warnings (keep a battery charger connected, "massive risk").
- "ECU Upgrades" (2014, 78 posts): mostly commercial diesel dyno-tune talk (EcuTek via Mercury/Morpowa/
  PowerTorque, $1500-2000). One useful exchange: a former WRX/Subaru owner asked whether Triton ECU maps can
  be pulled with a Tactrix the way Subaru/Evo ones can; answer from a long-time member who owns a Tactrix 2:
  **"no you can't pull them like on a rex & evo."** Someone also quoted EvoScan's own compatibility page (as of
  Dec 2012) explicitly listing **"L200 (petrol and diesel)" and "Pajero (petrol and diesel)" under "Known
  incompatible vehicles"** for its standard cable-based reading - independent confirmation that the easy,
  Subaru/Evo-style route does not apply to this ECU family.
- "ECU reflash ML13_003" (2009): this is Mitsubishi's own **official dealer recall/hotline fix** for the 3.2
  diesel ("surging under light acceleration"), done by a dealer with factory tools - not a DIY unlock, and for
  the diesel engine, not ours.
- Nothing found names 1860A695, the 4G64 2.4 petrol specifically, or any further unlock/key detail beyond what
  the RomRaider thread already gave.

**Conclusion:** this forum confirms the RomRaider picture rather than adding to it - the consensus among real
Triton owners (including salt36 himself) is that this ECU family does **not** read like a Subaru/Evo, and no
one on this forum has published going further than salt36 already did on RomRaider.

## BEST LEAD SO FAR: an actual ML/MN Triton owner read and disassembled his MH8302F ECU (2026-11-28)
Forum thread "Mitsubishi ECU dissassembly", RomRaider forum, 67 posts, Nov 2012 - Jul 2013, read directly
(not a search snippet): https://www.romraider.com/forum/viewtopic.php?t=9051

**Who:** "salt36", an Australian (VIC) owner of a **2009 AUDM 4X4 Mitsubishi Triton** - same ML/MN generation as
ours, but a **3.5 L V6 petrol (6G74)**, later bored to 3.8 L - not our 4G64, but the **same chip** (MH8302F) and
the same era of Mitsubishi bootloader/tooling, so everything below about the chip/protocol very likely applies
to a 4G64 ECU of the same vintage too. Helped throughout by "Sasha_A80" (Moscow), a credible expert who has
reverse-engineered several Mitsubishi/Subaru M32R ECUs, "dschultz" (a RomRaider developer), and "hackish"
(Michael, who personally worked with Hex-Rays/Ilfak to add Mitsubishi M32R support to IDA Pro).

**What was actually achieved, confirmed first-hand:**
- A **full stock ROM was read** off his real Triton ECU (he posted a 512 KB bin, "2009 AUDM Triton stock
  binary.bin", and a paid ECUFlash XML def "smb350.xml" as attachments - not downloaded by me, login-gated, but
  their existence is confirmed in the thread). He read it with **MMCFlash** ("the Russian program 'MMCFlasher'"
  - ECUFlash itself could not read this chip for him).
- He then fully disassembled the ROM in **IDA Pro (M32R processor module)**, found and mapped the MAF table,
  high-octane fuel table, EGR table and ignition timing routines, and logged live data for tuning via
  **EvoScan over the stock OBD connection** (CAN-based PIDs) - so reading live data and reading the ROM both
  worked through completely normal wiring, no bench setup needed.
- **He was tuning it** (adjusting EGR/ignition to chase a knock issue) but the thread does not show him
  confirm a successful **write** back to the ECU - read and disassembly are demonstrated working; write is not.

**New technical facts, confirmed directly by Sasha_A80 in-thread (not secondhand this time):**
- **"MH8302F is M32R based processor, not SuperH."** (settles the SH7055-vs-M32R confusion some commercial
  tool vendors' XML files get wrong for this exact chip).
- **"Command set, flash areas and registers correspond to M32170\32174\32176 family"** - i.e. built on the
  generic Renesas M32R flash architecture, even though the bootloader/security layer on top is Mitsubishi's own.
- **The UserSecurityKey for THIS SPECIFIC Triton's ROM (ID B3500005) is "smb350"** - stated plainly:
  "smb350 is Mitsubishi bootloader UserSecurityKey (required for flash erase/write/write protect) and is also
  a proper ID for this ROM." This key is almost certainly specific to that one calibration ID, not a general
  Mitsubishi master key - but it's the first time we have an actual confirmed real value, from a credible
  source, rather than a guess.
- **"Mitsubishi bootloaders do not pay attention to" the Renesas-standard ROM-read-protection markers** that
  compilers leave in the code - i.e. the generic Renesas chip-level ID-code protection (that pcb-copy.com
  described) does not gate Mitsubishi's own bootloader at all. The only real lock is Mitsubishi's own key system.
- **Mitsubishi's live-data protocol is MUT-III, and the PID/address mapping is stored INSIDE the ROM itself**
  as a literal lookup table: "No pid's for the Mitsubishi, they use the MUT3 diagnosis which is represented in
  each rom as a MUT table. This table shows the command to read from a ram address." If we ever get a real
  stock ROM for 1860A695, finding this table in it would hand us the live-data/diagnostic command map directly.
- From the separate "ECUFlash Recovery-Mode" thread (romraider.com/forum/viewtopic.php?f=7&t=8796), same expert,
  about M32R-based Mitsubishi ECUs specifically (confirmed, not secondhand): they "do have primary BootMode
  bootloader outside UserROM", **"do not erase UserROM after BootMode bootloader is entered"**, and **"do use
  the same serial port for diagnostics and BootMode bootloader"** - i.e. boot mode talks over the same K-line
  pin as normal diagnostics, no bench teardown needed, and a failed/interrupted flash is much safer to recover
  from than on the SH-based Subaru ECUs (which need the case opened and erase UserROM on entering boot mode).
- A real pin mapping was given by a different poster (unverified, different vehicle/connector, but concrete):
  `43 K-line, 34 VPP, 3 -, 8 +` for an MMC-based read/flash connection - numbering scheme not confirmed (could
  be the ECU's own multi-pin connector, not the 16-pin OBD plug).

**Still missing for 1860A695 specifically:**
- No confirmed ROM read or UserSecurityKey for our exact chip/petrol 4G64/ECU 1860A695 - only for the V6 petrol
  Triton of the same generation.
- No confirmed successful *write* anywhere in this thread, only read + disassembly.
- The "43/34/3/8" pin numbers are not tied to this specific vehicle or confirmed to be OBD-16 pins.

**Leads not yet followed up (next steps if continuing):**
- `newtriton.net` - an Australia-only ML/MN Triton owners' forum salt36 says is "full of terrific people" and
  has "a wealth of DID info" (2012-era; not checked whether it's still online).
- Commercial firmware catalogues (ecuforum.ru, vd11.ru - ~200 firmware versions each by ECU type) list many
  MH8302F/MH8304F calibration IDs for Pajero/Montero/Outlander/Galant, which would each carry their own
  UserSecurityKey; none confirmed to be 1860A695's key, and these are paid commercial firmware, not something
  to download or use.
- The UFLA32R tool mentioned repeatedly (an initial-connection helper for M32R chips) appears to no longer be
  publicly available; even the RomRaider community was still asking for a copy as recently as 2026.

## Other Mitsubishi-era vehicles using the same MH83xx/M32R chip family (2026-11-28)
Looked for anyone who has published a working unlock/read/write for the M32R chip family our 1860A695 is
believed to belong to, on any Mitsubishi-badged vehicle of the mid-2000s (Outlander, Galant, Lancer, Colt,
Eclipse, Pajero) in case it carries over.

**Real find: github.com/miikasyvanen/FastECU** (open source, GPL, active project; mainly a Subaru tuning tool).
Its source (`modules/ecu/flash_ecu_subaru_mitsu_m32r_kline.cpp`, fetched directly from GitHub) is a **complete,
working K-line read/write implementation for a Mitsubishi-made M32R-core chip** (MH8104/MH8111 - used as the
TCU in some Subarus; same chip family as our ECU is believed to be in). It genuinely talks to real hardware:
flash erase, block write with address/data, checksum verification, and a full seed-key security handshake with
disclosed algorithm. Key facts, read from the source itself, not a summary:

- **Protocol shape:** K-line, ISO14230-style framing (`0x80 <target> <tester> <len> ... <checksum>`), init at
  **4800 baud**, dedicated flash I/O at **15625 baud** (matches the libmut MUT-era baud rate found earlier -
  this seems to be a standard Mitsubishi-family K-line flash speed, not Subaru-specific).
- **Session:** SID `0xBF` ECU ID -> SID `0x81` start communication -> SID `0x83` request timing params ->
  SID `0x27` seed/key security access -> SID `0x10 85 02` enter programming session.
- **Seed/key algorithm is disclosed in full**: a custom 16-round Feistel-like cipher over a 32-bit seed, using two
  hardcoded tables (`keytogenerateindex[16]`, `indextransformation[32]`) - reproduced in
  `flash_ecu_subaru_mitsu_m32r_kline.cpp:857-922`. The ROM payload itself is also obfuscated with a similar
  4-round cipher before upload (different key tables) - see `encrypt_payload`/`decrypt_payload`.
- **Flash write:** SID `0x34` (set address/length) -> SID `0x31 02` (erase) -> repeated SID `0x36 <addr> <128B>`
  (block write) -> SID `0x31 01 02` (checksum verify).
- **Flash memory map is chip-specific, not vehicle-specific**: `kernelmemorymodels.h` in the same repo gives
  byte-exact block tables for generic `M32R_512KB` (11 blocks, 0x00000-0x80000) and for the named `MH8104`
  variant (only 4 blocks, same 512 KB total) - i.e. same total size but a *different* block layout per part
  number. This confirms a block map can't be assumed to carry over even between two "512 KB M32R" ECUs.

**What this does and doesn't tell us about 1860A695:**
- It is **Subaru's own SSM (Select Monitor) protocol**, run over a Mitsubishi/Hitachi-made M32R chip that Subaru
  commissioned as a TCU - not Mitsubishi's own MUT-II/MUT-III vehicle protocol. The seed/key algorithm and
  session IDs are almost certainly written into Subaru's firmware, not shared with Mitsubishi's own engine-ECU
  firmware for the Triton.
- It is, however, the **first real, working, fully-disclosed example found of a K-line flash sequence for this
  chip family** (vs. the earlier Suzuki/Denso python reference, which was for a different maker's chip entirely).
  It confirms the general shape - ISO14230 framing, seed-key under SID 0x27, SID 0x34/0x31/0x36 for erase+write,
  15625 baud for the actual transfer - is a realistic starting point to test against the Triton's ECU with a
  logic analyser, rather than guessing from scratch.
- No equivalent file in the same repo (or found elsewhere) targets a **Mitsubishi-branded engine ECU** directly;
  the Mitsubishi entries in FastECU are both TCUs (`MH8104`, `MH8111`).

**Commercial tools, re-checked for other models (no new detail beyond the file above):**
- MMCFlash / ECUTools list MH8302F for 2004 Galant 2.4L MIVEC and Outlander 2003-05; MH8304F for Colt 1.3
  (2004-08) and 2005 Galant 2.4L - i.e. several non-Triton Mitsubishi models share the exact MH8302F/MH8304F
  parts. None of these vendors publish their unlock method; it is sold as a licensed dongle only.
- A 2012-era RomRaider forum post (title: "Mitsubishi ECU dissassembly", not independently re-read - site
  blocks automated fetches and has no Wayback snapshot) is reported second-hand (via search snippet) to name a
  bootloader `UserSecurityKey` value `smb350` for one specific MH8302F ROM, and to say that ROM's command set
  matches the Renesas M32170/M32174/M32176 family. Could not be verified directly; treat as unconfirmed, and
  note the poster's own framing is that the key is specific to that one ROM dump, not a general Mitsubishi key.
- No EvoScan vehicle-specific reflash guide (Outlander MH8202F, Colt 4G15 Ralliart) could be fetched; the pages
  now 404 or redirect to a generic index.

**Conclusion:** nothing found lets us unlock 1860A695 directly. The FastECU source is the best technical
reference now in hand for what a real Mitsubishi-chip K-line flash exchange looks like, and is worth testing
(read-only probe first) against the Triton's ECU to see whether the framing (even if not the security key)
matches.

## ECU identified (user-confirmed)
**Mitsubishi part number 1860A695** - matched by the owner against a wrecker listing for a Triton ML-MN 2.4 petrol 4G64
(07/2006-04/2015), and it is the same unit as in their vehicle. Searches found **no public ROM definition, MCU
model, or flash kernel for this part number**. Related lead: Mitsubishi MH8xxx-family ECUs (MH8104F/MH8106F)
are supported over K-line by commercial tools (MMCFlash + OpenPort 2.0, ECUTek ProECU); whether 1860A695 is
one of those is unconfirmed. Next: read the ROM ID with MMCFlash/ECUFlash and match it to a definition.


## Deep-dive findings (2026-11-23)
**Likely ECU family: Mitsubishi MH83xx (M32R core), 512 KB or 768 KB flash** - INFERRED, not verified for 1860A695.
- EvoScan states the MH8302 / MH8304F / MH8303F pinout applies to 2006-2009 Triton (search snippet; page itself not fetchable).
- MMCFlash "Module 02 - Mitsubishi M32r" lists MH8302F (512K), MH8303F/MH8304F (768K / 512K) with read+write; ECUTools "Module 31"
  lists the same as K-line **bootloader** read/write (RD/WR/checksum/unlock) with a boot pin brought out via the OBD connector.
  Neither page mentions Triton, L200, 4G64 or Australia.
- Confirm on the car: the ECU label / ROM header should say MH83xx.

**Diagnostics (read codes, live data): CAN.** The ML Triton workshop manual describes CAN-bus diagnosis of the engine ECU, so
standard OBD-II over CAN via an ELM327 should work. Some vendors note CAN ECUs have no K-line diagnostics.

**Flashing: boot-mode over K-line (not normal diagnostics).** The only open reference is github.com/tientuk3/m32r-bootloader-protocol
(Denso/Suzuki M32R, no licence stated). Renesas serial boot protocol: 57600 8N1, sync = up to 18 x 0x00 until ACK 0x06, GET_VERSION 0xFB,
GET_STATUS 0x70, CLEAR_STATUS 0x50, READ_PAGE 0xFF (256-byte pages), READ_CHECKSUM 0xE1, WRITE_PAGE 0x41, full-chip erase A7 D0.
It needs a model-specific *unlock/ID frame* (hard-coded for Suzuki; README says other models need adjusting) and the MOD0 boot pin held high at reset.
**Unknown for 1860A695:** exact MCU, unlock frame, boot-pin location on the ECU connector, flash size/map. These cannot be
determined from the web; they need the ECU label, a boot-mode probe, or a vendor tool log. Do NOT send the Suzuki unlock frame or any
erase command to this ECU.
- libmut (MUT/Evo-era, 15625 baud single-byte requests) is for older Evo ECUs and is not applicable to a 2007 CAN Triton.

## Trouble codes (offline database: openmltriton/dtc.py)
No factory code chart for the 4G64 ML Triton was found (the L200 manual mirrors checked cover diesels only).
- Mitsubishi tier: engine-ECU chart for the **4G9** petrol MPI engine - https://www.slideshare.net/xyzruan/13-c-multipoint-fuel-injection-mpi-4g9
  (engine only stated; applicability to 4G64 is an assumption).
- Standard tier: generic OBD-II meanings written from general knowledge, not checked line by line against SAE J2012.
- P1300/P1400/P1500: third-party lists (carscounsel.com, blog.myairbags.com, faultcodes.co) that conflict with each other.

## Owner's documents (C:\\ClarkTek\\mitsubishi), checked 2026-11-27
- ECU_Variant_Coding_System.pdf: a Mitsubishi Technical Review article about writing equipment/variant settings with
  MUT-3 (adopted from the 2004 European Colt; written for the new Outlander). It gives **no protocol, message format,
  security key, processor or flash procedure**. It does not help read or write 1860A695.
- ETACS_Functionality_Development.pdf (body control unit) and technical_review_2008.pdf: no engine ECU flash detail found
  by text search.
- Manuals: see `ML manual pack/READ ME`. No 4G64 ML workshop manual is among them.

## What the research did and did not confirm

| Question | Finding | Confidence |
|---|---|---|
| Which ECU / MCU? | Not confirmed. EvoScan lists the MH8302/MH8304F pinout as applying to 2006-09 Triton, but that page is about the 4G69. Treat the ECU as **unknown until you read the label/part number** (Mitsubishi MELCO "MH" family, likely SH-series MCU). | Low |
| Diagnostic protocol? | Not confirmed. Mitsubishi OBD socket carries both K-line (pin 7) and CAN (pins 6/14). 2007-era Mitsubishi is commonly ISO 9141-2/KWP2000; some are CAN. **Run `ATDPN` / `scan` on the car to find out.** | Unknown |
| Generic OBD-II read/clear/live data | Works on any compliant ECU; implemented and simulator-tested. Mitsubishi-specific extra data (MUT-II/III) is not in the generic PID set. | High |
| Open MUT-III spec? | None found. `libmut` (Donour Sizemore, github.com/harshadura/libmut) is the only open implementation located; not yet reviewed. | - |
| Flash read/write for this ECU | Existing route in the Mitsubishi scene: OpenPort 2.0 cable + ECUFlash / MMCFlash / EvoScan (EvoPro) for ROM read/write. No Triton 4G64 definition was found. Flash write requires an ECU-specific kernel/security handshake that is not public for this ECU. | - |

## Plan to close the gaps (needs the car)
1. Photograph the ECU label (part number, e.g. `1860Axxx` / `MH8xxxx`) and note the build plate date.
2. `python -m openmltriton --port COMx scan` with an ELM327 - records protocol, VIN, supported PIDs.
3. Check with the OpenPort 2.0 + ECUFlash whether the ECU is recognised and a stock read works. That gives a stock ROM.
4. Reverse the ROM: `rom axes` finds RPM/load axes; use the ROM disassembly tools (e.g. in the `rea` MCP) to locate fuel/ignition maps; record them in a JSON definitions file.
5. Only after stock ROM read + verified checksum scheme: implement a `FlashKernel` for the ECU and test on a **bench ECU**, not the car.

## Risks to be aware of
- A failed write can brick the ECU. Always have a spare ECU or a bench recovery route.
- Australian emissions law (ADR) and your state's roadworthy rules may restrict modifying emissions-related calibration on road vehicles. Check before tuning for road use.
- A wrong checksum assumption can leave the ECU rejecting the ROM; `fixsum` only helps if the stock ROM also sums to zero.
