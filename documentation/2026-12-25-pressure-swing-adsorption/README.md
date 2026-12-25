# 2026-12-25 pressure swing adsorption

Lanes: runtime, equipment, flowsheet and control, client; one thermo hot file (`MaterialCatalog`). Class: PHYSICS. Branch: `claude/frosty-villani-2d3466` (plan only). Lands after `2026-12-25-amine-absorption`.

## Purpose

The adsorber set (`ADSORBER`) runs a placeholder split today. This batch makes it a mechanistic pressure swing adsorption unit: a bed model on adsorbent records, a cycle for any bed count, a sequencer with the player's parameters, and steady flows at its three ports. First services: hydrogen purification (reformer gas, hydroprocessing purge after the amine absorber) and air separation (oxygen on zeolite, nitrogen on carbon molecular sieve).

## Status

Planned. The plan and the law check are written; no mod code. The owner's decisions of the plan's section 16 are open.

## Documents

- [PRESSURE_SWING_ADSORPTION_PLAN.md](PRESSURE_SWING_ADSORPTION_PLAN.md): the physics, the model, the cycle, the law check's results, the unit as continuous equipment, the sequencer and its parameters, records and loading, applications, the test world options, formats, simplifications, work packages, decisions.

## Tools

- [`tools/psa-law/`](../../tools/psa-law/README.md): the law check (`law.mjs`, `adsorbents.json`).

## Code areas (to be changed by the build)

`science/purifier/` (removed), new `science/adsorption/`, `runtime/fluid/Purifier*`, `science/equipment/AdsorberDesign`, `science/flowsheet/unit/PurifierUnit`, `science/flowsheet/sizing/AdsorberSizing`, `client/gui/common/PurifierColumn`, `runtime/control/` (handles, readings), `data/icheme/materials/adsorbents/` and `adsorption_processes/`, the catalyst shop (`network/CatalystShopNetwork`, `client/gui/common/CatalystShopColumn`, `CatalystShopScreen`), `testworld/`.

## Open items

- Owner, decided 2026-12-25: a different adsorbent for each process, made in the catalyst shop (plan 8); pellet size fixed at the record's (plan 16.6).
- Owner, decided 2026-12-25: one shared hydrogen unit in the test world (plan 11); a set is charged with one adsorbent before use (plan 8).
- Owner, decided 2026-12-25: simplifications S1 to S9 approved (plan 14); the build may start.
- Format numbers: state format 59 and the next protocol number are not reserved on `main` (owner, 2026-12-25: "Not yet"). Packages W1, W2, C and W3 write no code before they are.
- After A2: the code guide's `materials.md` needs the two record kinds and the new file count (package U). The GameTests, the watch-seed campaign and the chain-100 regression are due for the changed data records and were not run (the final lane's). Zeolite 13X: no source is named for its densities, voids, pellet size and heat capacity; its record says so.
- Package S1's choices, the main thread's, open to the owner's veto: the set's size on a sheet is its door's and the sheet never sizes it (the trickle bed's pattern), with a reading for the least diameter at 60 % of the lifting speed, in place of the plan's Auto sizing; the bed's gas heat capacities are the catalog's ideal-gas values at the feed's temperature; the lifting speed and the bed's drop are read with the feed mixture's viscosity; a sheet set with no adsorbent refuses its unit.
- Owner: my own additions (plan 16.3, among them the uncharged set kept shut), bed counts above four, the four paywalled papers (plan 13).
- Before the build: the temperature constants of the carbon's measured isotherms come from one measured temperature; argon on carbon molecular sieve is derived; no records for C2+ hydrocarbons and water (they leave with the tail until records exist).
- Against the measured laboratory unit the model is within 4 points of recovery with its equalizations 30 % short, and 7 to 12 points high with complete equalization (the unit's law); it is a third high in nitrogen product at 1000 ppm oxygen.
- The mod's hydroprocessing laws make no C1 to C3, so the test world's recycle gas is 98 % hydrogen where a real one is 80 to 84 %. Not this batch's: handed to the "GUI cleanup" thread (plan decision 8). When the loops' gas changes, plan section 11 reads the new purge composition.
- Format numbers (state 59, the next protocol) are not reserved; the amine batch runs beside this one.

## History

- 2026-12-25: design. Code read (placeholder purifier, cut-unit frame, control handles, simulator tile, test world rigs); literature read (Yang et al. 2008 and Ko and Lee 2023 on the page; four more through an agent); the law check written and run on 13 cases and 2 unit scenarios; the plan written. Finding: a unit on the whole recycle gas at loop pressure does not work, so the test world's purifier position is an owner's choice. No Gradle run, no mod code.
- 2026-12-25: owner: a different adsorbent for each process, made in the catalyst shop. Plan section 8 rewritten: process records (hydrogen purification, oxygen from air, nitrogen from air) with their layers and a pilot trial; the shop's Design, Test and Make pages for an adsorbent; new package C. An adsorbent has no free design variable; pellet size is offered as decision 6.
- 2026-12-25: owner: pellet size fixed; the shop offers none (plan 16.6 closed).
- 2026-12-25: owner: one shared hydrogen unit for the three hydroprocessing units. Plan section 11 rewritten with its design; sized on two new law check cases: four beds of 3.4 m give 680 mol/s at 99.7 % with full product 2 minutes of play after the feed (4.6 m beds: 99.94 %, 5 minutes).
- 2026-12-25: owner: the set is charged with a single adsorbent before use. Layers leave the unit; each process has one adsorbent (hydrogen: activated carbon, 99.92 % at 74.4 % against the layered bed's 76.2 %); an uncharged set is shut. The shared unit re-sized on carbon alone: 693 mol/s at 99.6 % from 1240 mol/s, 1190 items.
- 2026-12-25: owner: look at a real plant's recycle gas purity; the recovery is weird; check the raw data, carbons differ. Found: a real recycle gas is 80 to 84 % hydrogen after the amine wash (US 6,740,226), not the 98.5 % the first draft took from the test world; plants recover 85 to 90 % at 99.9 %. The activated carbon constants were a reprinted four-constant Langmuir set that doubles hydrogen's loading against the same grade's measured isotherms; replaced by the measured dual-site fit (Yang et al. 2008, Table 5). Results moved: four beds 99.999 % at 76 % (99.99 % at 81 %), ten beds 99.93 % at 83.5 %, purge of a real gas 99.96 % at 86 %; one adsorbent now costs nothing against layers on reformer gas. Plan sections 2, 5, 11, 13, 13a and 14 corrected; a record is one named grade from one source.
- 2026-12-25: the carbon search returned. The reprinted set is the same group's six-constant set with the exponent dropped; nitrogen on the carbon and the 5A now comes from that table (same grade). Five other carbons compared in plan 13a: hydrogen held differs by a factor 3, nitrogen by 2. Plant figures by bed count added; the model's 76 % (4 beds) and 83.6 % (10 beds) are inside them.
- 2026-12-25: the light-gas gap reviewed here (commits `b4ceea9b0`, `0f2eecddd`), then, on the owner's word ("send it to the "GUI cleanup" thread as it is dealing with the kinetics right now. Keep this thread focused on PSA"), sent to that thread and removed from this branch's tip.
- 2026-12-25: owner: "Approve all" (simplifications S1 to S9). Build released; package A0 (the law check's fixture) first.
- 2026-12-25: main merged in (0.44.13). Package A0 done in the main thread: the law check writes the fixture the Java port is tested on (`node tools/psa-law/law.mjs --fixture`). Other batches hold `MaterialCatalog` (amine), the shop's column and screen (readings, acid removal) and `HydroUnit` (acid removal): A2, C and T are ordered around them.
- 2026-12-25: packages A1 (laws, `claude/psa-a1-laws-4eb468`) and A2 (records, `claude/psa-a2-records-ecbc64`) started as two threads off `9a633eefa`. The law check's steady test was found to stop small beds early (air on 13X reported 91.8 % oxygen, 86.1 % at the true steady state); the solve was revised (`cfa30e07e`), every case run again, the plan's section 5 updated, and the oxygen case moved to 0.22 mol/s (93.5 % at 34.7 %). One time step rule; a two-bed feed volume fix.
- 2026-12-25: package A2 merged (`claude/psa-a2-records-ecbc64`, head `4eaea80f6`): `Adsorbent`, `AdsorptionProcess`, `AdsorbentJson`, `AdsorbentCatalog`, three adsorbent and three process records, `MaterialCatalog.adsorbents()`. The main thread compared the six records with the law check's data value by value (no difference). The thread's selected classes: 980 classes, 6217 tests, no failure. Its departures: the records listed in `materials-index.json` (the build needs it), `science/adsorption/Adsor*` added to the class lists of `columnGates` and `equipmentGates` in `build.gradle`, `RefineryImportTest` leaves the two kinds out of its catalog from before the import, `FORMATS.md` unchanged (it lists no record kinds).
- 2026-12-25: package A1 merged (`claude/psa-a1-laws-4eb468`, head `f7ec0de0d`): `SwingSolid`, `SwingBed`, `CycleChart`, `SwingSettings`, `SwingCycle`, `SwingSteady`, `SwingReadings`, `SwingSequencer`, and `SwingSolid.of(Adsorbent, compounds)` for a bed from a record. The main thread checked: no existing file changed (18 new files); the committed fixture equals the tool's output byte for byte; `SwingSteady` line by line against `steady`; `step` allocates nothing and uses `DeterministicMath` for `exp` and `pow`; the sequencer's booking keeps every mole. The thread's selected classes: 29 classes, 200 tests, no failure; the 18 steady cases take 3,607 cycles (3.83 million bed steps), split over three test classes to stay under the lane's 30 s a class. Its departures: a floor of 1e-14 of the feed on the net product (a first cycle whose beds take all the product back leaves rounding only); the closure reading compared within 1e-9 of the feed; Ergun's drop as height times one gradient; the first fill asked for until `start` is called. The short equalization (`approach`) of the measured-unit comparison is not ported: the mod's equalization is complete (S2). Plan section 4's step table corrected to the script (given equalizations, blowdown and final fill are pressure ramps).
- 2026-12-25: package S1 (the simulator's adsorber tile on the swing laws, and its door) handed to the A1 thread on a new branch `claude/psa-s1-simulator`; brief in the worktree's `tmp/psa-briefs/S1.md`. W1 waits for the format numbers.
