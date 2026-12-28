# The unified water chemistry proved under Gradle, and the stored cases made again

2026-12-28, `claude/amine-column-proof-c4b33c`: the column thread's branch (3bc6606f3) with the batch branch at d5d2a9381 merged (7abba4b42). [M] measured, [R] reasoned.

## In short
- **The unproven work holds.** Of 5,665 tests in 796 classes the first run failed 54. Two were defects of this branch, both on a simulator sheet; none was in a column's or the network's solver.
- **In the game**: the assembly and integrity tests pass, and U-600 and U-700 come up alone on these columns.
- **The two defects**: a water column stated its products' contents where nobody had stated any, so a lean solvent read as softened water; the design feed of an oil column took a trace of bound gas.
- **One older test flaw**, the plant's: `ColumnTagsTest` measured a closure of 1e-22 mol against itself. The lane leaves those tests out, so nobody had seen it.
- **The cases u300 to u800 and the units' numbers are made again.** No built size moves; E-601 stands at the edge of its size and is held.
- **The units' columns are now of stainless steel**, as every other vessel of theirs was.

## The merge
Three texts (README, `PassiveNetwork`, one import list) and three stored cases, which are the plant's with this branch's key change. Nothing beyond text.

## What failed, and why
| Test | Failed | Whose | Cause | Cure |
|---|---|---|---|---|
| `V3AminePropertiesTest`, `V3MethaneColumnTest`, `EquipmentShapeCompatTest` | 3, 1, 13 | This branch | The gate groups' lists in `build.gradle` lacked `Condensate`, `WaterTrays`, `ColumnWater` and two test helpers, and named three classes that are gone | The lists |
| `HeldIslandCapturesTest` | 4 | This branch | The test's catalog from before the amines kept the gases' records, which name the amines' bound compounds | The helper takes that field out; the captures load and commit as before |
| `RefineryImportTest` | 3 | This branch | The same for the gas diffusion volumes | One more record that is later than the import |
| `ColumnTagsTest` | 5 | The plant's (*measured*: the same five fail on d5d2a9381) | A gas that only the vents bring has a net of 1e-23 mol, and the test's scale was that net | The scale counts what crossed at every node |
| `TreatingUnitTest`, sizes | 1 | This branch | **Defect 1**, below | `SheetTags.water` |
| `HydroDieselUnitTest`, `HydroCrackerUnitTest`, sizes | 2 | This branch | **Defect 2**, below | `HydroSizing.column` |
| `PoreLifeRecordingTest` | 1 | This branch | A recording moved by 1.2e-9 at a bound of 1e-9. The only data under it that changed is ammonia's (*read*) | Recorded again with its tool |
| Stored cases and sheet numbers | 20 | This branch | The chemistry moves them | Made again, below |
| `SimulatorColumnsTest` | 1 | | A Chinese line | The translation commit |
| Game test `assembly-amine` | 1 of 16 | This branch | The test, never run since stage A3, asked at the start for trays of water. What the trays hold is read from a solve, and no feed had come | The test |

**Defect 1.** *Expected*: the lean solvent fouls its exchanger and its cooler as the rich solvent does. *What the code did*: a sheet reads a stream that states no contents as water of the intake's hardness (110 mg/kg). Since stage A3 a water column gave each product its contents, all zero where the feed
stated none, so the lean solvent stated a hardness of 0 and its design deposit went from 0.00035 to 0 m²K/W. E-601 lost a quarter of its tubes and A-601 became fifteen small bays. *Cure*: where nothing came stated and no ion is made, nothing is stated, as a drum already does.

**Defect 2.** The oil columns' design feed leaves out the trace of amine that an absorber's gas carries. The trace now also comes bound, at 3e-9 and 1e-12 mol/s, and was not left out.

## What moved
References inside a bound moved with no edit. These were set again:

| Number | Old | New | Why |
|---|---|---|---|
| U-300, U-400, U-500, sour water: ammonia as a molecule, mol/s | 0.00272, 0.371, 0.109 | 0.00173, 0.215, 0.0651 | More of it stands as an ion |
| The same, ammonium bisulfide | 0.0520, 4.290, 1.282 | 0.0531, 4.459, 1.330 | The same |
| U-400, overhead water: ammonia, salt | 0.0785, 0.136 | 0.0580, 0.151 | The same |
| U-400, flash gas, kg/s | 0.04519 | 0.04467 | Less ammonia in the oil |
| U-500, purge: hydrogen, mol/s | 9.721 | 9.431 | The small rest of a make-up of 333; 9.854 on the plant's code |
| U-600, flash gas, kg/s | 0.00274 | 0.00363 | Free hydrogen sulfide over the rich solvent: 22 kPa for 5 |
| U-600, column feed: free hydrogen sulfide, bound, mol/s | 0.170, 25.09 | 0.712, 24.52 | The same |
| U-700, feed: ammonia, hydrogen sulfide, all forms, mol/s | 6.321, 6.056 | 6.334, 6.289 | The units' waters |
| U-700, stripped water: ammonia, mg/kg | 37 | 55 | Trays on the rate law (S54) |
| U-700, drum gas, sour gas, kg/s | 0.00246, 0.4274 | 0.00205, 0.4386 | The feed |
| T-701, reflux pump's head, m | 22.4 | 23.0 | The same |
| U-800, hydrogen to U-500, kg/s | 0.6788 | 0.6783 | U-500's purge |

Every other product of U-300 to U-500 moves by under 1.5 % in mass and 0.3 K, and is set to its new value. The three make-ups, every pump, fire, line and unit size stand.

- **The flash gas of U-600 is nearer the truth.** Sadegh's measured points (50 % solvent, 49.8 °C, loading 0.44: 52.7 kPa) carried to the sheet's 54 °C, 45 % and 0.30 give about 28 kPa [R].
- **T-701 is no longer under half of its limit** of 100 mg/kg, as `RATED_TRAYS_REVIEW.md` said of 53. The alarm still has 45 mg/kg to go.
- **E-601** needs 0.35 % more duty and holds 19.9 % to spare where Size all asks 20 %, so it would take the next shell (1.0 m by 5 m). It stays 0.75 m by 8 m: the plant is laid and proved on it. The test states it.

## The walls
Loss of the governing spot, mm/y [M]. The world's vessels of these units were of stainless steel but for the columns' own rigs (column, condenser, receiver, reflux pump, kettle), which were of carbon steel.

| Wall | Carbon steel, plant's code | Carbon steel now | Stainless steel now | Built, old | Built, new |
|---|---|---|---|---|---|
| T-701 and its rig | 0.126 | 0.917 | 0.183 | Carbon | Stainless |
| T-601 and its rig | 0.040 | 0.179 | 0.005 | Carbon | Stainless |
| T-501 and its rig | 0.454 | 0.453 | 0.005 | Carbon | Stainless |
| T-301 and its rig | 0.070 | 0.070 | 0.002 | Carbon | Stainless |
| D-301 | 0.160 | 0.507 | 0.101 | Stainless | |
| D-701; P-701 and E-701 | 0.069; 0.126 | 0.298; 0.520 | 0.060; 0.104 | Stainless | |

One rule for the plant (`PlantBuilder.material`) takes the place of the one for each vessel, so T-301 and T-501 follow though this change does not touch them. Stainless steel is what practice gives a stripper's wet overhead. T-701 then loses its 1.5 mm in 8 years; only the nickel alloy is
green there (0.018).

## What ran
| Run | Holds | Result |
|---|---|---|
| `select --since d5d2a9381`, with 279 left-out tests on columns, water, corrosion, compounds and saved formats (no `FULL` line; `LanguageFilesTest` and `UnitTextTest` out) | 796 classes, 5,665 tests | 54 failed, all in the table |
| The corrected classes; the gate classes the lists had failed; the unit sheets | 13 classes | Stale cases only |
| `select --since 7abba4b42` with its left-out tests, on the new cases: every unit's sheet, both reactors' worlds, the loop's | 60 classes | One failed: the Chinese line |
| Game tests `assembly-*` (9), `integrity_*` (5), `sour-water`, `treating` | 16 | Passed |
| `review-reaction-build`: U-300 to U-600 and U-800 built in one world and left with nothing set (U-700 is not in that world; `sour-water` builds it) | 1 | Passed: no socket unbound, no network solve in the last 1,200 ticks |

`V3ExactWarmStartSweepTest`, `EquipmentLayoutGoldenTest`, `WaterReadingsTest` and `FluidCheckpointFormatTest` pass. The three units' aged sizings, the longest left-out tests, pass on the new numbers. Seven tests that failed leave `left-out.txt` by its own rule.

**In the world**, the last report: T-701 leaves 61.5 mg/kg of ammonia and 10.3 of hydrogen sulfide on 6.4 kg/s of sour water; T-601's lean loading is 0.0040. Both have their marks inside the time they are given.

## Open
1. **For the owner**: T-701's margin, 55 mg/kg on the sheet and 61.5 in the world against 100. More reboiler duty would widen it (not calculated); that moves U-700's sheet, valve and case.
2. **For the owner**: E-601 held at 19.9 %; stainless steel on T-301 and T-501, which do not need it.
3. `TreatingUnit.HYDROGEN_TAKEN` (1.09 mol/s) is more than the three loops' rich solvents hold (0.96). Older than this branch. Not changed.
4. Not run: U-300, U-400, U-500 and the joined world started in a game on the merged code; chain-100 and the campaign, which the lane owes; the count of solves `pending` makes at rest; the 420 cold starts on U-500's feed.
5. The texts of the guide and the screens wait for their own word.
6. The monitoring cables of U-400 and U-500 each leave out one socket, whose cell holds a pipe (a warning in the build review's log). The plant's: earlier logs of the build review show the same two. Not changed.
