# Pressure swing adsorption: the adsorber set as a mechanistic unit

Owner, 2026-12-25 and 2026-12-26: a mechanistic pressure swing adsorption unit for hydrogen purification and simple air separation, shown as continuous equipment with an internal sequencer and the player's parameters; "Different adsorbent for different process, generated in the catalyst shop"; "it needs to be charged with (single) adsorbent before use"; "there should not be product names inside!"; "merge into main first and leave the test world for other work thread"; "Merge anyway". Lanes: runtime, equipment, flowsheet and control, client. Class: physics, a new unit model; results move (section 6). Branch `claude/psa-look`, 142 commits over `main` `7ce8d2974`; code final at `27fa45b91`. The plan is [PRESSURE_SWING_ADSORPTION_PLAN.md](PRESSURE_SWING_ADSORPTION_PLAN.md); the day-by-day record is the batch [README](README.md).

## 1. What the unit does

- Expected, from a real unit: a bed under pressure holds back the gases its adsorbent takes up and lets the least held gas through; let down, it gives them back as tail gas; a little product purges it, and beds share their pressure (equalization) so that less product is lost. Four-bed hydrogen plants in the literature give 99.99 % at 74 to 77 % recovery and 99.999 % at 80 %; plants of ten to twelve beds 85 to 90 % at 99.9 % (plan section 5). An air set gives oxygen on a zeolite, or nitrogen on a carbon molecular sieve, where oxygen enters the pores faster.
- Before: the set took a fixed split (`GasPurifier`: 99 % of the hydrogen and 0.1 % of every other compound left as product, the rest as off gas), with no adsorbent, no cycle and no time.
- Now: one model bed in time (20 cells, a dual-site Langmuir isotherm per gas, a linear driving force uptake per gas, the bed's own heat balance, Ergun's drop), one cycle of it for any bed count with the equalizations that count allows, the cycle repeated to its steady state, and the set at its three ports as a continuous unit. Nothing searches for a purity or a size: the unit runs the settings it is given.

| Case of the law check (`tools/psa-law`) | Product purity | Recovery |
|---|---|---|
| Hydrogen on activated carbon, four beds, 150 s on feed | 99.999 % | 76.1 % |
| The same at 120 s and at 180 s (the shop's pilot trial) | 99.9999 %, 99.99 % | 69.3 %, 80.6 % |
| Hydrogen, ten beds | 99.93 % | 83.5 % |
| Oxygen from air on zeolite 13X | 93.5 % | 34.7 % |

Against the measured laboratory unit (plan section 5.1) the model is within 4 points of recovery with that unit's short equalizations, and 7 to 12 points high with complete equalization, which is the mod's law (simplification S2). It is a third high in nitrogen product at 1000 ppm oxygen.

## 2. What was built

| Package | What | Where |
|---|---|---|
| A0, A1 | The law check and its fixture; the laws ported to the bit of that fixture | `tools/psa-law`, `science/adsorption` (`SwingBed`, `SwingCycle`, `SwingSteady`, `CycleChart`, `SwingSequencer`, `SwingSolid`) |
| A2 | Three adsorbent records and three process records, two material kinds | `data/icheme/materials/adsorbents`, `adsorption_processes`, `AdsorbentCatalog`, `MaterialCatalog.adsorbents()` |
| S1 | The simulator's tile `swing_adsorber` and its door | `flowsheet/unit/AdsorberUnit`, `AdsorberDoor` |
| W1 | The adsorbent item (100 kg), charging a set, the set's saved settings, charge and holdup | `AdsorbentItem`, `AdsorberCharge`, `PurifierFacts`, `BedSlotsMenu` (shared with the reactor) |
| C | The Catalyst Shop's adsorbent pages: Design, Test (pilot trial), Make | `AdsorbentBed`, `AdsorbentTrial`, `AdsorbentShopColumn`, `IsothermGlass` |
| W2 | The set in the world: bed cycles solved on a worker, booked every engine cycle | `SwingJob`, `PurifierOperation`, `PurifierCut`, `PurifierUnit`; `PurifierTable` removed |
| W3 | Overview and Controls pages, the step chart, four control handles, two readings, eleven alarms | `PurifierColumn`, `AdsorberChart`, `ControlOutput`, `EquipmentAlarm` |
| Look | The set drawn as a pressure swing unit, layout revision 5 | `AdsorberDesign` |
| Sound | One switching sound, built from measured recordings | `Noise.Kind.ADSORBER_SWITCH`, `adsorber_switch.ogg` |
| Merge preparation | Code guide chapter, Field Guide chapter, translations, changelog | section 8 |

## 3. In play

- A player chooses a process in the Catalyst Shop, tests it, makes adsorbent items, builds a set of at least two beds, charges it through its page while no feed flows, sets the product pressure and feeds it. A quarter of a full charge runs it; without a charge it is shut.
- A new set makes no product in its first bed cycle, then fills: at 226 mol/s on four 2.6 m beds, 0, 36, 80, 81, 79 kmol a bed cycle.
- Controls: the two pressures, what ends a step (time or feed volume), adsorption time, feed per step, purge ratio, equalizations, Run and Stop. A changed setting acts from the next bed cycle and is shown as pending.
- A controller can hold the adsorption time, the feed per step, the purge ratio and the sequencer's run. Purity, the hottest bed and eleven alarms are on the data socket.
- Cost: a bed cycle is about 1,000 bed steps on a worker; a set keeps 12.6 kB on twelve compounds, 26 kB on all 62.

## 4. The energy rule (the one hard part)

- Expected: a loading bed gives off its heat of adsorption, the adsorbent warms, and the gas a closed bed holds carries internal energy, lower than its enthalpy by P·V. At a steady state the tail gas carries the feed's energy less the product's.
- As first built, the booking shared the unit's energy between holdup and tail as if all a bed holds were gas. Small beds at the lifting speed then booked tail gas as cold as 36 K over a start.
- Now: the unit's energy fact is the internal energy of all the beds hold. The part that is not gas is kept apart as a reservoir, `S - Q - P V + sum(held cp)(T bed - T tail)` (S the adsorbent's heat, Q the heat of adsorption), which moves with the feed taken; the rest is shared by the mole. No guard on the booked temperature; conservation is exact.
- Booked tail less the model's, mean of a bed cycle, largest over the first eight: 2.6 m beds 22 K before, 6 K now; 1 m beds 242 K before, 21 K now (lowest tail 263 K). A steady 5 to 9 K stays, because the package's real gas cools as it expands and the model's ideal gas does not.
- A refused bed cycle is a frozen bed: nothing more is adsorbed, the reservoir stands, the product leaves at the feed's molar enthalpy. A unit that lost its state, or whose charge changed, ends lower in energy by one bed's store (about 340 MJ on 1 m beds); the ledger closes.
- Feed is booked by the table of the bed cycle it falls in; an engine cycle that spans two is split by its share of each. This removed an uneven tail while the beds fill.

## 5. Formats

| Format | Before | Now | Note |
|---|---|---|---|
| State format | 58 | 60 | A world saved before rebuilds its networks from the saved facts once. 59 is the amine batch's reserved number and is passed over |
| Wire protocol | `icheme-50` | `icheme-52` | The charging menu, the settings, the shop's make payload. `icheme-51` is the amine batch's |
| Facts schema | 37 | 37 | A set's sequencer settings, charge and holdup are appended fields; corpus image `schema-37-adsorber` |
| Item component | | `adsorbent_id` | The adsorbent item's record id |
| `ADSORBER` layout revision | 4 | 5 | A built set refreshes to the new model; its nozzles are in other places, so its lines must be piped again |
| `ControlOutput.Kind`, `EquipmentAlarm`, `Noise.Kind` | | appended | Four handles, eleven alarms, one sound kind |

`FORMATS.md` rows match their constants. The amine batch was told; it renumbers above when it merges `main` (its call).

## 6. Moved references

- **The set's behaviour in the world**: the fixed split is gone. An uncharged set takes no gas, a set needs two beds, and it does not take out hydrogen sulfide.
- **`layouts.txt`, `ADSORBER`** (box x y z, shell cells, interior cells): 1 m, one bed: 5 9 8, 181, 0 to 5 7 8, 153, 0. 2.8 m, two beds: 7 13 12, 468, 27 to 7 11 12, 423, 27. 4.6 m: 9 18 16, 998, 206 to 9 16 16, 970, 178. Nozzle pipe cells, 1 m: seven cells to three (4,0,-1 4,1,-1 0,0,8).
- **`pipe-reflections.csv`, `ADSORBER`** (pipe, fitting, clad pipe, other, body): NORMAL 1975, 9996, 1110, 0, 19432 to 4168, 10726, 0, 0, 13070; LOW 1975, 5284, 1110, 0, 14500 to 4168, 5838, 0, 0, 10841. Polygons of the usual size 13,805 to 13,047, of the largest 37,577 to 30,888.
- **The law check's unit rows** (feed split by bed cycle; its bed cases did not move), mol, old and new: `unit_carbon_time` product 1,319,440 and 1,321,981, tail 1,308,118 and 1,305,524; `unit_carbon_feed` 1,053,867 and 1,055,698, 889,506 and 887,664; `unit_shared_short` 1,447,195 and 1,450,446, 1,287,115 and 1,283,864; `unit_air_feed` product 4 and 3, tail 303 and 303.
- **`HeldIslandCapturesTest`'s captures** were written again at state format 60; no captured state differs.
- **`tools/merge-lane/left-out.txt`**: `FluidFactsCompatTest.aComponentRemovedFromAColumnAccountIsBooked` is back in the lane (it is the only proof that a set's holdup is carried through a removed compound; 1.8 s).
- **Removed**: `science/purifier/PurifierTable` and its tests (`1c8019a7f`); GameTest batch `hydro-purifier` (section 9).

## 7. Tests

Each package ran the classes `affected.mjs select` picked, once, on its final code; no failure stands.

| Package | Classes and tests run | Note |
|---|---|---|
| A2 | 980 classes, 6,217 tests | |
| A1 | 29 classes, 200 tests | 18 steady cases, 3,607 cycles |
| S1 | 672 classes | After the tile's type id was swapped |
| W1 | 248 classes, 1,689 tests | `FluidFactsCompatTest` 40; GameTests `adsorber`, `reactor` |
| C | 395 classes, 2,582 tests | GameTest `catalyst` 4 |
| W2 | 603 classes, 4,074 tests; then 439 and 2,931 | Four first failures: the held captures at format 58 |
| W3 | 727 classes, 4,841 tests; 22 and 162 `holdGates`; 49 and 481 `equipmentGates` | GameTest `adsorber` 1 of 1 |
| Look | 609 classes, 4,225 tests; 14 and 128; 49 and 481 | Three expected failures, then the rows recorded |
| Sound | 571 classes, 3,799 tests; 18 and 128; 18 and 199 | |
| Guide, tutorial, changelog | 59 classes, 382 tests; 5 and 40; 1 and 4 | |

The final lane, the left-out save and compat tests and `main-reach.pl`: section 10.

## 8. Code guide, tutorial, translations

- **Code guide**: new chapter `adsorption.md` with its README row (README at 149 lines); 19 chapters made true, each with its snapshot line (`5ff695ceb`, `fa75b83aa`).
- **Tutorial**: a chapter "Adsorption" of 13 steps after Hydrotreating (two server-checked: the simulator run and the build) and six glossary terms; the set's page, film caption, item icon, constructor hints and datasheet line say what is true; the hydrotreating recycle step no longer names a purifier.
- **Translations**: 336 new, 22 changed and 1 removed key in `zh_cn`, `fr_fr`, `es_es` and `ja_jp` (`d97f9792c`, `27fa45b91`); 7,762 keys in each language; the batch's terms are in `tools/localization/glossary.md`.
- **Changelog**: one entry under `[Unreleased]` (`8d0c0288c`).

## 9. Tools and cleanup

- **Tool folders of the batch, kept**: `tools/psa-law` (the law check; the records' source and the tests' fixture: `AdsorbentCatalogTest` and `SwingLaw` read it), `tools/load-hold` (`HeldFormatScratchTest.java` writes the held captures again at a new state format), `tools/process-sounds` (`adsorber_switch_candidates.py`, `measure_recording.py`), `tools/heat-gui-renders` (the set's, the shop's and the charging sheets), `tools/equipment-drawings` (two scenes), `tools/tutorial-renders`, `tools/localization` (glossary). Each has its row in `tools/INDEX.md` (`78599346d`).
- **Removed tool folders**: none. No folder served only the placeholder law.
- **Single-use code removed**: `HydroPurifierGameTests` (GameTest batch `hydro-purifier`); the last commit that holds it is `fd6d9148b`. It tested the placeholder law in the world.
- **`src/main`**: the four-argument `SwingSteady.solve` moved to the tests' `SwingLaw` (`f40b26323`). Three accessors only tests call stay, as the reactor's pair does: `PurifierOperation.solved()`, `PurifierOperation.kept(unit)`, `PurifierCut.kept(unit)`.
- **Sound**: five recordings from freesound.org, all Creative Commons 0, were measured; none is in the repository. Provenance is in `tools/process-sounds/README.md`.

## 10. The final lane

`bash tools/merge-lane/lane.sh head`, once, on `27fa45b91` (2026-12-26 23:33 to 2026-12-27 00:02), every step with exit 0. Read by the main thread in the lane's own files (`tmp/merge-lane/head`).

| Step | Result |
|---|---|
| `test` | 5,820 tests in 846 result files, no failure, none skipped. Classes picked: `test` 697 of 938, `holdGates` 17 of 18, `columnGates` 88 of 99, `equipmentGates` 40 of 50. `LanguageFilesTest` (2) and `UnitTextTest` (1) are among them and pass, so the translation commit holds |
| `regression` | `fluidSolverRegression` passes (due: `MaterialCatalog` changed) |
| `gametest` | All 205 required tests passed (due: `AdsorberGameTests` changed) |
| `campaign` | Cold 17 of 18 seeds clean, bundled 14 of 14, coking 32 of 36; `refused=0` on every seed |

The campaign's five held seeds are the stored lanes' own: cold 514 (interval attempt limit), coking 6 and 621 (interval-start rate pass), 279 (line search), 678 (Newton iteration limit). The lanes stored on 2026-12-25 and 2026-12-26 on `main`'s line (worktrees `contents-readings-build-248a97`, `amine-law-d11efc`) hold exactly these seeds in these classes. No new hold; none replayed.

Beside the lane, from the merge preparation thread's report (its runs; the main thread ran `main-reach.pl` again and read the changed file list):

- **Before the lane, once**: the classes `select --since 8d0c0288c` picked (`test` 44 classes and 373 tests, `holdGates` 5 and 40, `equipmentGates` 1 and 1), none failed.
- **The left-out save and compat tests, by name, once, all passed**: `FluidFactsCompatTest` (`aColumnsQueuedEventsSettleOnWhatStands`, `theWorldBasisIsCheckedByCompoundIdsNotByPackageId`, `aWorldWithNoIslandsRestatesOntoTheCurrentBasisWhenItsStateFormatChangesToo`), `FluidCheckpointFormatTest.aThousandCertifiedIslandsLoadWithoutASolveBurst`, `FluidCheckpointStoreTest.tenThousandIslandsSaveAndLoadThroughTheIndex`, `EquipmentShapeCompatTest.anySavedValueReadsToAValidShapeOrARetiredKind`, `DerivedPairsTest` (two), `RefineryCarbonDioxideCatalogTest.aViewWithoutCarbonDioxideKeepsItsIdentityAndNumbers`. Two names in `left-out.txt` are stale: a renamed format test, which passed in the lane under its new name, and a removed alarm store test.
- **`main-reach.pl`**: nine classes only tests reach, none of this batch (five optional integrations' bridges, three of the amine batch, `ConversionLines`).
- **Counters**: the junction's 33 lines and the campaigns' Newton counts equal the stored lane's of 2026-12-26; the chain-100 regression is exact.
- **A printed line that moved, not this batch's by the files it changes**: `BedLifeSolveTest` prints sulfur at 100 h as 0.363 where the stored lane of 2026-12-26 printed 0.437; the test passes. This batch changes no file of the catalyst or reaction laws. The cause is not traced; candidate: `main`'s coke law commit `877bf3c4d`, if that stored lane ran before it. 55 test classes print other lines than that lane, some of them log lines only (`tmp/merge-lane/head/printed-diff.txt`).
- **Not run**: a second lane, an in-game check.

## 11. Not verified

- Nothing was seen or heard in a game client: the pages, the shop's pages, the charging screen, the model, the sound and the tutorial chapter were judged in software renders, drawings and measurements only.
- The reaction test world was not run with the new law (section 13).
- Label widths on the set's page, its Controls and the shop's pages were not measured in the four translated languages. Less certain translations: the step labels "Provide purge" and "Final fill" in Chinese and Japanese, "bed lifting" in all four.
- The model has no recording of a plant-size hydrogen or nitrogen set behind its sound; the measured valve is an industrial air dryer's.

## 12. For the owner

Decided by the owner: the feed holds no hydrogen sulfide; an adsorbent per process from the Catalyst Shop; pellet size fixed; a set charged with one adsorbent; one shared hydrogen unit in the test world (package T); simplifications S1 to S9; no product names; sound M1; the merge without T.

The main thread's choices, each open to veto:

- **Simulator**: a set's size is its door's, never sized by the sheet; a reading gives the least diameter at 60 % of the lifting speed. A new bed's first fill is the gas the adsorbent holds least.
- **Charge**: a set runs from a quarter of a full charge. The tail pressure's limit of half the product pressure is the page's and the law's, not the saved record's.
- **Runtime**: the energy rule of section 4; the frozen bed; a set without product asks for the beds' volume as feed; in the feed volume mode the time on feed stays within 10 s to 3600 s; the notices STOPPED, NO BEDS, TAIL PRESSURE, SHORTEST STEP, LONGEST STEP.
- **Page and control**: no handles for the two pressures; no TAIL BLOCKED alarm; NO NET PRODUCT shows in the first bed cycle of every start; a held adsorption time or feed per step acts only in the step mode that reads it.
- **Look**: PRODUCT's nozzle one cell over FEED's; the top lines in front of the vessels; the upper header row at 1.5 m; the manway at the back left; no tail gas drum and no silencer in the set.
- **Sound**: one sound per bed switch, not per valve; its level from the last equalization's end pressure to the tail gas.
- **Tutorial**: a chapter of its own, sharing the `unit` photo, with no card.

Limits of the data, each stated in its record or the plan: zeolite 13X has no named source for its densities, voids, pellet size and heat capacity; the carbon's isotherms were measured at one temperature; argon on the carbon molecular sieve is derived; C2 and heavier hydrocarbons and water have no entry and leave with the tail gas; at most four beds.

## 13. Left for later

- **Package T, the test world (another work thread)**: the reaction test world's sets X-301, X-401 and X-501 stay in the recycle loops, uncharged and shut, so those loops are blocked on `main`. T builds one shared unit on the make-up gas, removes the three sets, the simulator's placeholder tile (`flowsheet/unit/PurifierUnit`, type id `adsorber`, off the palette; the three hydroprocessing sheets still run it) and `science/purifier/GasPurifier`, and writes the shared unit's GameTest. The removal list is in the batch README's open items. It needs the amine batch's absorbers in the loops.
- The adsorbent item uses the catalyst's texture.
- 17 other equipment icons differ when baked again from their current models (found while baking the set's).
- In the smallest window the chapter name "Hydrotreating" loses its last letter once the chapter is ticked.
- The test selection does not pick `LanguageFilesTest` when only a translated language file changes: the test finds those files by listing the folder, so it is not counted as their reader (read in the code by the merge preparation thread).
