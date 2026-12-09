# Steam generation

Purpose: steam from Minecraft water. The water carries hardness and salts that scale heated walls. A boiler is a unit cut
off the islands, as the desalter is, with a built-in level, blowdown and steam-pressure control. A kettle raises steam on
a hot stream or a column pumparound. A shell boiler is fired by solid fuel, fuel or electricity. Both cooling towers get
a makeup float valve and a blowdown valve. The batch adds a Field Guide chapter.

Status: decided 2026-12-04. The owner took every recommendation of plan section 7 (S1 to S6, T1 A, Q1 to Q6). Refreshed
against main 0.40.4 on 2026-12-08. Built 2026-12-08 to 2026-12-09 on `claude/advisor-fable-e02a62`: WP1 to WP12, the
Fable review's fixes and the merge preparation merged into it, main 0.41.0 merged in; the final lane (2 English lines failed) and a
second lane (1 width failure) run, each failure fixed and its selected tests green (2026-12-09). Merged into main as 0.42.0 on the owner's word, 2026-12-09. Q8 decided: A. Q7 B and the
`hardness_in_water` record taken by the main thread on 2026-12-08 (the owner: "decide by yourself tonight").

## Documents

- [STEAM_GENERATION_REVIEW.md](STEAM_GENERATION_REVIEW.md): the design review of the third revision (findings F1 to F31,
  the premises P1 to P8 read in the code, κ against the carbonate boiling paper).
- [STEAM_GENERATION_PLAN.md](STEAM_GENERATION_PLAN.md): the plan. It covers:
  - the physics of boiler scale, with sources;
  - the reference boiler's steady state in numbers;
  - what the code does today;
  - the design: water tags, scale laws, the boiler core, the kettle in steam and pumparound service, the shell boiler,
    the control system, formats, the simulator and the tutorial;
  - the effects on other water users;
  - the owner decisions, the work packages, what is ruled out, and the papers for the owner to fetch.
- [BUILD_REVIEW.md](BUILD_REVIEW.md): the build, one section per work package (counters, premises read, moved references,
  tests).

## History

- 2026-12-04: plan written.
  - Read the code:
    - the water conversion rule and the intake, both pure H2O;
    - the water tags;
    - the `FoulingLaw` water placeholder;
    - the salt and coke loads;
    - `Pool` and the still's fired pot;
    - the column's pumparound cooler slot and `utilitySides`;
    - the drawing-only grate and fluidised-bed boilers;
    - the control channels and handles;
    - the Field Guide format.
  - Read the open sources: a DESWARE crystallization-fouling chapter, the Berce et al. 2021 review, and the Spirax and
    Engineering ToolBox blowdown pages.
  - The kinetic papers (Hasson 1968, Helalizadeh 2000, Najibi 1997) are paywalled or refused automated fetches. D3's
    constants are candidates anchored on game targets.
  - The steady-state table was computed by a scratch script in `tmp/steam-research/`.
- 2026-12-04: plan revised after review.
  - The sensible wall's scale is bounded by today's Kern–Seaton step (D3); its rows from 40 to 120 °C, bounded and
    unbounded. K_R(353 K) recalibrated to 4.9e-6 m/s.
  - The steam valve per heat source (D5): back-pressure on a kettle; on a fired boiler the firing holds the drum and the
    valve keeps a floor. A delivery (reducing) valve needs a new solver law: the solver only sustains upstream.
  - The built-in valves follow the blanketing and converter valve precedents, not `sink()`.
  - Premises marked: the tower basin's tags (D11), the tag pass with no outlet liquid (D12).
  - Added: the balance equations, the sulfate salt factor and its effect, fuel and power per heater, the certificate
    deadbands, the set-flow pump bound, the old deposits. DOIs resolved on Crossref.
  - Decisions split: five for the owner, ten taken and open to veto.
  - Today's water fouling keys on the stream's temperature, not the wall's; the wall table compares against that.
    `BOILER_STEAM` is the first planned pressure valve.
- 2026-12-04: third revision, on the owner's six questions (duty control, superheat, scale on all equipment, tower
  control, instant deposition, a desalter-style cut).
  - The boiler is a cut unit: ports at fixed boundary nodes with accounts, a cycle every 100 ticks, the steam port by
    enthalpy at the delivery pressure. The on-island drum, its three built-in valves and the scale kinetics are gone.
  - One hardness tag and one dissolved-salts tag; instant precipitation; κ recalibrated to 0.015.
  - Other walls: the existing fouling resistance scaled by the stream's hardness. Towers: makeup and blowdown valves.
  - Read for it: `DesalterCut` (port pressure a fact, outlets by enthalpy, `room`), `TagTransport` (an `ATMOSPHERE`
    loss leaves dissolved tags in the basin), `ExhaustCoil`, `cooling-towers.md`, `rules/equipment.md`.
- 2026-12-04: design review (a Fable subagent, at the owner's request), with the owner's carbonate boiling paper
  (Najibi et al. 1997).
  - Blockers fixed in the plan: the steam release law (a floor at the delivery pressure; it deadlocked at the set), the
    drum's closure (it flashes), the towers' valves (no carrier on an island vessel's nozzle) and the tower's air-break
    rule (flow enters a tower only by its spray inlet).
  - No new valve source (the port valve, as the desalter's), no new heat law (a bath answered by the unit, a premise),
    no facts-schema bump (sections inside schema 37); next numbers: shape fields 20, state 57, `icheme-34`.
  - κ: the paper supports the form (a constant share, supply-limited) and brackets it; no value rests on it.
  - Added: section 8a, implementation detail per work package; new owner questions Q1 to Q6.
  - Checked against the code before committing: the tower air-break rule, `ControlValve.port()`, `Integrity.unitBooked`,
    `Ports.heatRead`, the sealed `HeatLaw`, the dry junction in `TagTransport`, the format numbers, the `salt` basis.
- 2026-12-04: the owner took every recommendation (S1 to S6, T1 A, Q1 to Q6); recorded in plan section 7.
- 2026-12-04: bulk, surface and metal temperatures told apart (owner's question). New S5: the water fouling row picked
  by the side's hottest wall cell (`HeatSide.wallTemperature`), not the stream. New S6: a boiler's overheating judged
  on the mid-wall metal, the steel's own drop included (540 °C at R 0.00143, not 0.0016).
- 2026-12-08: main (0.40.4) merged into the branch (one INDEX row conflicted); the plan refreshed against it, no
  decision changed:
  - protocol `icheme-41` (main holds `icheme-40`); state 57 and shape fields 20 are still free;
  - the desalter's safety-valve rules (0.40.0): a set at or above a fitted valve's set is refused (`storedSet`), and
    the relief is a closed boundary of its own; the boiler takes both;
  - WP3's `UnitPorts` carries the relief range; the moved call sites restated, and the DCS plant sheet's
    (`PlantSources`) added;
  - the blowdown's tag share is `DesalterOperation` step 7's per-draw rule (0.40.2); the readings join the Contents
    table's Free water group;
  - the kettle's shell nozzles mapped (FEED, VAPOUR_OUTLET, LIQUID_OUTLET); new nozzles through `radialNozzle`.
  - Second pass: a player can already fit a safety valve on any closed vessel, a boiler's shell included, and its
    default set (ambient plus 3 bar, or 1.1 times a desalter's control set) would refuse a boiler's sets; WP3 starts
    a boiler's valve at its design pressure. Two more moved lines (`ColumnOperation`, `FluidWorldAuthority`); the
    free water's `TagUnits`. Three new candidates in section 7.3 (the kettle's blowdown nozzle, the pH without the
    two tags, the valve's default).
  - Checked: every class the plan names against main's changes since the plan's base (`742414649`); 22 changed, each
    checked for what the plan cites. The tower air break (`againstTower`) and `heatRead` are unchanged.
- 2026-12-08: the owner's correction: the mod has no design pressure, and the safety valve stays an optional
  accessory.
  - The design pressure leaves the plan (`boilerDesignPressure` removed). `P_high`, 1.1 times the stored drum set
    [cand], takes its roles: the feedwater port, DRUM_PRESSURE_HIGH and Q2's trip (noted beside the owner's Q2).
  - The drum set runs up to `EquipmentShape.MAX_OPERATING_PRESSURE`, and a controller only lowers it. The steam
    table reaches 133 bar. The shell boiler's 6 and 20 bar design pressures are dropped.
  - A fitted valve keeps its existing rules, read through a new `FluidDeviceSpec.pressureSet()` (not
    `controlPressure()`, which also switches on the desalter's controls). Nothing in the boiler's laws reads a valve.
  - A shut header peaks 4 to 6 % above the set at 4.5, 10 and 17 bar, inside `P_high` (`drum_shut.py`).
  - Proposed, not written: hardness in the pH as bicarbonate (section 7.3's pH line stands until the owner decides).
- 2026-12-08: the owner's yes to hardness in the pH, and the owner's question on acid neutralisation as a reaction
  package. New plan section 3.1a:
  - hardness as closed bicarbonate in `Speciation.acidSidePh`, with PHREEQC's analytic K1 and K2 (read from
    `phreeqc.dat`); zero alkalinity keeps today's form, so no reference moves;
  - acid neutralisation as an at-once record, `hardness_in_water`, on `caustic_in_water`'s pattern (data only, no CO2
    made);
  - section 3.1's tags aligned: hardness carries the bicarbonate, dissolved salts are neutral.
  - Found on the way (pre-existing, open as Q7): with the mod's one-slope Kw, neutral water reads under the acid
    chloride onset above 157 °C, so a hot wet stock with no acid corrodes (0.42 mm/y at 180 °C).
  - Then, on a review: section 0's "no reaction record" reconciled; the record marked a proposal; `acid_chloride` its
    first used tag, so islands without acid take no term (`Reactions.applies`); the drum's wall and the desalter's
    wash named; the corrosion test at one temperature.
- 2026-12-08: the owner's request to correlate the pH with the soil's pollution: the water's tags reach the ground,
  the other salts too, and the intake is not affected. New plan section 3.13 and WP12:
  - the spill law's tags join the ground as `tag:<id>` entries with an amount by reference: acid 0.3 at the natural
    column's pH 5.0, caustic 0.3 at pH 9.0, ammonium 0.1 at the EPA 2013 chronic criterion (0.35 mg N/kg at pH 8.3
    and 25 °C, read in the criteria document), the salts 1 at 10 000 mg/kg TDS (USGS classes);
  - the soil's pH, section 3.1a's law over the column's water and the intake's 110 / 110 background, solved with the
    ground snapshot and shown on the meter; no new effect; no schema number;
  - open as Q8: the linear form (A, recommended) or a pH term in the published index (B), with each one's costs;
  - section 3.1's TDS names `hydrolysable_chloride` beside `salt`, as the free water's salt row already counts it.
  - Scripts: `soil.py` (all the numbers), with `ph2.py`'s law.
  - Then, on a review: the intake's line kept as today (`waterShares` skips `tag:` entries); the meter's pH for
    published columns only; the flare's share rule; a blowdown's sludge counted as salinity on the ground; the brine's
    3600 mg/kg marked an assumption.
- 2026-12-08: the owner took Q8 A: the tags' index on the ground is linear in their moles; the pH term (B) joins the
  ruled-out list.
- 2026-12-08: WP1 built on `claude/steam-wp1-a05581` (`a7567d646` to `07dc88ed3`): the water tags `hardness` and
  `dissolved_salts`, `minecraft:water`'s contents on converters and the intake, the free water's hardness, dissolved
  salts, TDS and conductivity readings, the closed bicarbonate pH law; on the owner's word, state format 57 names its
  tags (no reader for 56) and the hold captures were written again. Review in `BUILD_REVIEW.md`, WP1.
- 2026-12-08: WP2 built (fouling by hardness, S3 and S5; branch `claude/funny-stonebraker-57cbaa`, not merged):
  water rows scale by the colder end's hardness, the hottest solved wall picks the row, a side boiling dry ends at the
  cap times its hardness share (flow direction added, open to veto); `BUILD_REVIEW.md` WP2.
- 2026-12-08: WP12 built on `claude/great-lederberg-8356d0` (`8bfcc9cbd` to `30ff40f88`): `SoilWater`, the water's tags
  on the ground as `tag:<id>` entries (spill, outfall, a flare's rain), the soil water pH in the ground snapshot (built
  on the worker) and on the meter, the intake's line unchanged; selected tests and 5 pollution GameTests green. The
  flare's water tags follow its water (decision C: a flare drops practically none; an out flare's free water to the
  foot is left to a later package). Review in `BUILD_REVIEW.md`, WP12.
- 2026-12-08: WP3 built on `claude/goofy-wescoff-65144b` (`a8056c5db` to `83306c713`): the boiler unit, a cut unit
  with four nozzles, its steam table on a worker, the eight-step cycle, its alarms, its wall's M8, its facts and state
  (format 57) and the corpus image `schema-37-boilers`. Plan corrections: `S_cap` and the firing on the network datum,
  the steam port's rate held from its last credit. On the main thread's decision (option B) its outlet islands run
  uncertified, as the desalter's do; a certified steam line held after a valve edit, a follow-up package. Review in
  `BUILD_REVIEW.md`, WP3.
- 2026-12-08: WP3's level law fixed (`7d771f8f9`): it paired the level's change with the last cycle's feed and
  alternated (1.27 and 0.17 kg/s on 0.68); now the feed holds within 0.5 % and the drum its set. The due GameTests
  (12 batches) passed. Review in `BUILD_REVIEW.md`, WP3, (d).
- 2026-12-09: Q7 B and the `hardness_in_water` record (`9527458d5`, `b1aed594b`, `542cbfbea`): the acid chloride
  attack needs strong acid after the caustic and base, so hot neutral water draws none; the record neutralises acid on
  hard water at once, after the caustic. 26 classes (213 tests) and 5 GameTests passed; the rest of select's 1225 lines
  waits for the final lane. No moved reference. Review in `BUILD_REVIEW.md`, Q7.
- 2026-12-09: WP5 built on `claude/elated-maxwell-67d99e` (`8db9ee629` to `d2ff0ef7a`): the kettle in steam service.
  The shape field `Service` (shape fields 20, `shapes-20.snbt`); the shell registers as a boiler unit heated by its
  tubes (`KettleHeat`: a bath at T_sat with the scaled film, the transit taken in step 2). Premise true, no fallback.
  The 17 to 10 bar duty ratio is 0.8118 (the enthalpy share), not the plan's linear 0.80. GameTest `kettle-steam`
  passed at its first reading. Open: the stream's duty has no cap, the release does (options A to C, for the owner).
  Review in `BUILD_REVIEW.md`, WP5.
- 2026-12-09: WP5 follow-up for WP6 (`104674fc6` to `ff942d086`): `BoilerOperation.Heat.through`, the one wait of a cycle
  for its heat source; the kettle's transit survives a load in either id order (gate, no fix needed); a loaded kettle's
  bath is rebuilt from its drum. Review in `BUILD_REVIEW.md`, WP5, follow-up.
- 2026-12-09: WP5's duty cap, choice C (`a3fcea8e7`, `7ce2127c3`): a stream-heated drum's `S_cap` is the duty it took;
  a header that takes less holds the drum at `P_high` with its totals exact. Found: a world's steam line holds on the
  refinery package (no water vapour), open for the main thread. Review in `BUILD_REVIEW.md`, WP5, choice C.
- 2026-12-09: the follow-up "cut-unit outlets certify" (`9f32016b9`, `5e3b44411`): the certified steam line's hold was a
  port-state defect (a steam account on the dew line re-flashed as liquid by T and P; now the PH state); the plan's
  reads and wakes are the island's saved state, an island's own booking no longer wakes it, outlets are checked at each
  cycle and against their take; the certification streak is saved, so the EXACT continuation is bit for bit; gate 7
  certifies. Review in `BUILD_REVIEW.md`, WP3, "Follow-up: cut-unit outlets certify".
- 2026-12-09: the follow-up's review checks: the moved references diffed by script (the column's outlets take the
  PH branch too: `ColumnTagsTest`'s column totals moved), gate 6 records a certified steam island at BOIL_DRY.
- 2026-12-09: the 492 K steam generator traced: WP3's port flash stated it liquid, whose debits at h_f left the latent heat
  in the steam account (12 408 J/mol, up to 873 K); fixed by the follow-up's PH port state, now guarded in gate 6. Gate 6's
  flows after BOIL_DRY are the accounts' stock and the drum's stored heat (blowdown interlock on BOIL_DRY: owner options);
  the desalter's outlets certify once an hour, as at WP3's tip.
- 2026-12-09: decision B built: the boiler's low-low trip closes the blowdown with the firing (gate 6 asserts it).
- 2026-12-09: WP9 built on `claude/steam-wp9-ab9d00`: the sheet's shell boiler and kettle in steam service on the
  boiler's laws at steady state, the drum rows, the towers' makeup, blowdown and cycles, the sheet's water hardness (default
  110 mg/kg). Review in `BUILD_REVIEW.md`, WP9.
- 2026-12-09: WP8 built on `claude/steam-wp8-b09171` (`d082f8361` to `b714e55af`): the handles `BOILER_PRESSURE`,
  `BOILER_TDS`, `BOILER_LIMIT`, `TOWER_TDS` planned into `BoilerCut.Plans`, the channel group `BOILER`, `FluidView.Boiler`
  and one boiler page for every kind (`BoilerColumn`), the edit path `FluidNetwork.BoilerSets`; the tower's wiring waits
  for WP7 (`BUILD_REVIEW.md`, WP8).
- 2026-12-09: WP5's constructor service (`c600d7df8`, `9c88ede04`, `48f7a5977`): the kettle's design gets a Service group
  (Reboiler, Steam generator), saved as built; the payload carries it (`icheme-41`, to be reserved on main); Send to
  block sends a sheet's steam kettle as `STEAM_GENERATOR`. Review in `BUILD_REVIEW.md`, WP5, "the kettle's service".
- 2026-12-09: WP6 built on `claude/steam-wp6-d165e1` (`ec9e8da7c` to `67987184c`): `PA_KETTLE`, `coolerKinds`, the column's
  `owed`, `taken` and kettle gate (one 20 K approach on the draw tray, D2 B), the simulator's pumparound kettle; the unit's
  `COLUMN` source waits for WP5. Review in `BUILD_REVIEW.md`, WP6.
- 2026-12-09: WP6 D2 C and D4 (`2cc39302f`, `5ea1a69f9`): the kettle takes what the pumparound's stream gives down to
  T_sat + 5 K (the sizer keeps 20 K as a design margin); the cooler kinds on the column choices' wire, protocol `icheme-41`.
- 2026-12-09: WP6 step 3 after WP5 (`b39d3051c`, `1eeb0c9e6`): `PumparoundKettleHeat`, the source of a drum heated by `COLUMN` or a
  kettle in steam service whose shell a column holds as a pumparound's side; `through` waits for the column's cycle (D3).
- 2026-12-09: WP4 built on `claude/steam-wp4-3ce294` (`79f0ab0eb` to `f571067bb`): the shell boiler (`SHELL_BOILER`, its
  `BoilerHeater` shape field) with its solid grate (0.75, items from its slot), fuel burner (0.85, the FUEL account burnt
  whole, booked destroyed, its SO2 through `Releases.burnt`) and electric elements (0.99); no solids pair. Review in
  `BUILD_REVIEW.md`, WP4.
- 2026-12-09: the shell boiler's look (main thread, `4670476f2`): skid, front door, burner or stoker, cabinet, manway, smoke box and stack; electric terminal enclosure at the rear; layout revision 2.
- 2026-12-09: WP7 built on `claude/steam-wp7-8ccba3` (`466a62e3d` to `d54a1256d`): the cooling tower's makeup and
  blowdown by M2 (the main thread's choice, M1 and T1 B read false): four hidden ports and a unit cycle, the tower's TDS
  with hardness, 550 mg/kg held at 10 MW (evaporation 3.74, blowdown 2.51, makeup 6.26 kg/s); `IslandCoordinator.ports`
  re-weighs loaded islands; the unit's audit and the pipe join under registration tested. Open: port islands never
  certify. Review: `BUILD_REVIEW.md` WP7.
- 2026-12-09: WP7 follow-up (`9adc352e3` to `551631419`): decision D A as `Ports.replayThrough` (a certified tower port island
  replays to its pending cycle, never past it), the boiler's deadband wake rule for towers (two of three port islands certify
  at 10 MW, audit exact), the natural tower's side roots on its round wall. Review: `BUILD_REVIEW.md` WP7 follow-up.
- 2026-12-09: WP7's share of the batch review (`7445705ed`): F1 fixed (a unit port's compounds from the compile's own
  registrations; water into a dry island grows it; both kettle orders and the shell boiler book steam at the line's end), F2
  (a give account's bound stops its stream), F5 (clamps booked as MINT), F8, F14 (vessel to unit edits refused). Review:
  `BUILD_REVIEW.md` WP7, batch review fixes.
- 2026-12-09: F5's mirror (`a75a745dc`): a generator booking's flow back into its port is credited to its account (moles,
  tags by the tag pass's direction; the energy was already net), counted RETURNED, in the boiler, desalter and tower cuts.
  Review: `BUILD_REVIEW.md` WP7, F5's mirror.
- 2026-12-09: WP7's Fable re-read fixes G1-G3, G6: a net return into the tower's makeup saves signed and decides; a
  generator's solids booked by direction; the cycle's clamps booked as MINT; dead code removed. Review: `BUILD_REVIEW.md` WP7,
  Fable re-read fixes.
- 2026-12-09: WP6 follow-ups (`42e083161` to `6c517e7cd`): a column not cycling holds no drum; a real column raises steam in a
  real kettle (joined test); the export's STEAM_GENERATOR; a reboiler-service kettle reads PUMPAROUND_SHORT; the shapes-20 line.
- 2026-12-09: WP10 built on `claude/steam-wp10-ce9af0`: the Steam chapter (nine steps, the cards water and blowdown,
  eight terms) and the `boiler_state` criterion; its `deliver` hook waits for WP8, its selection run for WP4. Review in
  `BUILD_REVIEW.md`, WP10.
- 2026-12-09: WP10 checked against WP4, WP5's Service row, WP7 and WP8 (hook, page names, the shell boiler's 26 kW/m² on
  the blowdown card, κ kept by the main thread); the selection is green except the translation commit's three Chinese gates.
- 2026-12-09: the Fable review of the whole batch (`STEAM_BATCH_REVIEW.md`): not merge-ready; F1 blocker (a boiler's steam line compiled dry: the port's compounds read by slot through the desalter), F2 to F4 and F12 important; the main thread's decisions: F3 option 1, F13 option 1, F15 kept for a later package, F10 and F16 owner notes.
- 2026-12-09: WP4's review fixes (`66821cc77`): F3 a stream-heated drum's S_cap on h_g − h_f(set) (world and calculator),
  F4 trace compounds pass to the steam, F6 the burner burns what its firing asks, F13 NOT_COMBUSTIBLE for FLAME_OUT.
  Review: `BUILD_REVIEW.md` WP4, "Review fixes".
- 2026-12-09: WP8 review fixes F12 and F9: a kettle's BOILER channels found at its shell through the handles' lookup (`ControlHosts.unitNode`); the safety valve's refusal names the drum set on a boiler. Run 14 green (`BUILD_REVIEW.md`, WP8).
- 2026-12-09: WP11 merge preparation on `claude/steam-wp11-2a812c` (`3aa2f10dc` to the docs commit): the translation commit
  (218 lines in four languages), the CHANGELOG entry, FORMATS.md checked against the constants, the code guide (new
  chapter `steam-generation.md`), tutorial and tooling: no change needed. Review in `BUILD_REVIEW.md`, WP11. The final lane waits
  for the Fable review's fixes.
- 2026-12-09: the final lane at `4c1bd1f22`: 5004 tests, 2 English lines failed (fixed `9dc93d7ff`), chain-100 exact,
  GameTests 187/187, campaign as 0.41.0's. The second lane at `f32ca0a0d` found datasheet lines over 411 px; WP11
  shortened them in every language (`4117a2c0d`, `848cda7df`), and the selected runs passed (1128 and 2792 tests).
  Merged at `07595e1d5`; ready to merge into main as 0.42.0 on the owner's word.
- 2026-12-09: a Fable re-read of the fixes (`STEAM_BATCH_REVIEW.md`, last part): no blocker; G1 (a tower's net makeup
  below 0 threw on save), G2 (a port return's solids), G3, G6 fixed by WP7 (`a50b6382b`, merged `ca758a4c5`), its
  selected tests and the four boiler and tower GameTests green; the rest owner notes. These and the width fixes came after
  the final lane and were verified by selected runs, not a third lane. Code guide at `a50b6382b`.
- 2026-12-09: 0.42.0 (the owner: "Yes, merge 0.42.0"): version, CHANGELOG heading, statuses; merged into main.

## Code areas (planned)

- **Data:** `data/icheme/materials/solutes`, `reactions`, `fluid_conversion/minecraft/water.json`.
- **Laws and runtime:**
  - `science/solute`, `science/integrity/FoulingLaw`;
  - `KettleDesign` and a new `SHELL_BOILER` design;
  - a boiler unit (`BoilerCut`, `BoilerOperation`, on the desalter unit's pattern), and the still's heater pieces moved
    to a shared owner;
  - the kettle tube side's bath law; the cooling towers' planned valves;
  - `ColumnBlueprint`, `ColumnComponents`, the column runtime's pumparound path.
- **Control:** `BuiltInInputs`, `ControlOutput`, `EquipmentAlarm`.
- **Other:** the simulator's units and sizing, and the tutorial's `guide.json`, cards and pages.
- **Pollution (WP12):** a new `science/pollution/SoilWater`, `Releases`, `GroundSnapshot`, `GroundField`, `PollutionEngine`, `PollutionMeters`.

## Open items

- For the owner (`STEAM_BATCH_REVIEW.md`, `BUILD_REVIEW.md`): the drum's water volume on 2:1 heads with no tubes
  counted; the electric shell boiler's power case on its own post; κ slow (F10); the one-slope Kw law under Q7 B's gate
  (F15, a later package); the makeup pump's 4.3 kW not drawn (F16); `ColumnOperation` and the stills drop a generator's
  negative entries; generator solids ignore `solidDirection`; `ColumnRunTest` and `ColumnTagsTest` save the facts
  first.
- The Steam chapter's photo (an owner download) and the shell boiler's item texture (a placeholder). Nothing of the
  batch has been seen in a client.
- The follow-up "cut-unit outlets certify" is built (2026-12-09); what it leaves is in its "Left" list.
- The soil's anchors to read at their sources: the USGS salinity classes and the USDA soil reaction classes (plan
  section 10).
- Two papers (plan section 10) to put κ on data.
- The next package after this batch: water treatment (an ion-exchange softener).
