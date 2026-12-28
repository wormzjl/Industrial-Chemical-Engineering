# The unified water chemistry proved under Gradle, and the stored cases made again

2026-12-28, `claude/amine-column-proof-c4b33c`: the column thread's branch (3bc6606f3) with the batch branch at d5d2a9381 merged (7abba4b42). [M] measured, [R] reasoned.

## In short
- **The unproven work holds.** Of 5,665 tests in 796 classes the first run failed 54. Two were defects of this branch, both on a simulator sheet; none was in a column's or the network's solver.
- **In the game**: the assembly and integrity tests pass, and U-600 and U-700 come up alone on these columns.
- **The two defects**: a water column stated its products' contents where nobody had stated any, so a lean solvent read as softened water; the design feed of an oil column took a trace of bound gas.
- **One older test flaw**, the plant's: `ColumnTagsTest` measured a closure of 1e-22 mol against itself. The lane leaves those tests out, so nobody had seen it.
- **The cases u300 to u800 and the units' numbers are made again.** No built size moves; E-601 stands at the edge of its size and is held.
- **The units' columns are now of stainless steel**, as every other vessel of theirs was; T-701 and its overhead of the nickel alloy.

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
| T-701 and its overhead | 0.126 | 0.917 | 0.183 | Carbon | Nickel alloy (0.018) |
| T-601 and its rig | 0.040 | 0.179 | 0.005 | Carbon | Stainless |
| T-501 and its rig | 0.454 | 0.453 | 0.005 | Carbon | Stainless |
| T-301 and its rig | 0.070 | 0.070 | 0.002 | Carbon | Stainless |
| D-301 | 0.160 | 0.507 | 0.101 | Stainless | |
| D-701; P-701 and E-701 | 0.069; 0.126 | 0.298; 0.520 | 0.060; 0.104 | Stainless | |

One rule for the plant (`PlantBuilder.material`) takes the place of the one for each vessel, so T-301 and T-501 follow though this change does not touch them.

**T-701, ruled 2026-12-28** (open to the owner's veto): its overhead is of the nickel alloy. Loss of each spot, mm/y [M]:

| Spot of T-701 | Carbon steel | Stainless steel | Nickel alloy |
|---|---|---|---|
| Feed tray | 0.520 | 0.104 | 0.010 |
| Bottom, and the kettle | 0.003 | 0.0005 | 0.0001 |
| Top | 0.718 | 0.144 | 0.014 |
| Condenser, receiver, reflux pump | 0.917 | 0.183 | 0.018 |

The column takes the alloy with them: on stainless steel its own feed tray and top are over the green line (0.1), and the game reads a column as one wall, at its worst spot, its condenser's among them. The kettle is green on stainless steel and stays. The rule is one line of U-700's rig
(`CrudeUnitPlant.Rig.overhead`), which any column may set. The game test now reads the wall: 0.018 mm/y in the world. The case does not move. P-701 and E-701, on stainless steel, stand at 0.104, just over the line; not changed.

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
2. **For the owner**: E-601 held at 19.9 %; T-701's nickel alloy; stainless steel on T-301 and T-501, which do not need it.
3. `TreatingUnit.HYDROGEN_TAKEN` (1.09 mol/s) is more than the three loops' rich solvents hold (0.96). Older than this branch. Not changed.
4. The units and the joined world have run since (below): U-400 has a network hold in its feed outage. Not run: chain-100 and the campaign, which the lane owes; the count of solves `pending` makes at rest; the 420 cold starts on U-500's feed.
5. The guide's chapter and the screens are done (stage A6, below); the code guide, the tutorial's merge items and the translations are merge preparation.
6. The monitoring cables of U-400 and U-500 each leave out one socket, whose cell holds a pipe (a warning in the build review's log). The plant's: earlier logs of the build review show the same two. Not changed.

## The worlds on the combined code
2026-12-28, each once, each in a world of its own, one after another [M]. Last marks in ticks after the settings; the plant's are of its own code (0c18c0827).

| Run | Result | Last mark (the plant's) | Jobs cut off (the plant's) |
|---|---|---|---|
| U-700, its game test, T-701 of nickel alloy | Passed | All reached; wall 0.018 mm/y | 0 |
| U-800, its game test | Passed | All reached | 0 |
| U-300, `review-hydro-diesel` | Passed, every outage | 5,257 (5,257) | 0 |
| U-400, `review-hydro-residue` | Passed, every outage | 5,301, levels (5,201) | **9** (1) |
| U-500, `review-hydro-cracker` | Passed, every outage | 4,213 (4,313) | 0 (0) |
| Joined, `review-reaction-world` | Passed, at tick 17,950 (15,530) | U-300 5,657 (5,557); U-400 6,100 (6,401); U-500 4,757 (5,485); U-600 3,064 (3,276); U-800 2,850 (2,740) | **0** (2) |

**U-400's nine jobs**, a network hold that passed by itself.
- *Expected*: with the feed off for 600 ticks the effluent falls to 4.2 kg/s, the loop stays at 138.2 bar, and the feed comes back.
- *What happened*: the loop's network (48 nodes, 50 pipes) is cut off first in the slice from tick 15,500, in the outage's last 100 ticks, after 14 of its 20 s: 181 passes, 85 of them failed, 4.2 million state calls. It stands held in spells to tick 16,100, over the feed's return, eight jobs more. Seven of them take no step at
  all; each opens all of the flow valves 3 to 8 times, and none is found short. K-401 loses its flow, P-401 stops once and P-402 twice. The last job goes through on the next try. The feed is back after 7,200 ticks (5,400), of 24,000 allowed.
- *Not the chemistry, nor a column* (*measured*): at tick 15,501, as the job is cut off, every reading of the unit is the plant's run's within 1 %. The plant's one cut-off job is in the same outage's return (slice 15,900); before that thread's section 14 it had ten, beginning in the same 100 ticks. Why the solve
  finds no step there is not traced.
- The saves from tick 15,401 on and the log: `tmp/u400-hold/`, 15,501 the one taken before the first job was cut off.

## Stage A6: the guide and the screens
- **The chapter "Gas treating"** names the column's own settings and no service. The absorber's step says on which tab the condenser is set to None; the regenerator's says All returned; the term "sour water" points to the reading Trays hold. The stripper's step already said "the same column".
- **One line was wrong**: the term "amine" said that of two amines only the larger binds. Both do, since stage A2.
- **The screens** are drawn from the shipped code in both themes: a regenerator and the assembly at 464 by 254 and wider, an absorber and a sour water stripper on its reboiler and on live steam (new, `-Donly=stripper`) at 320 by 240 too. No service, imperial unit or product name on any. No screen needed a change.
- **Seen, not changed**, all older than this stage: a running column cuts its key "Pumparound" ("Pumparo") at 464 by 254; at 320 by 240 the Feed page cuts its phase keys and compound names ("Orga", "Hyd"); a running absorber's door is titled "Distillation column", the simulator's "Absorption column"; the Solver page says "Wet trays: none" of trays that hold a solvent.
- Tests: the 8 classes that read the texts, 39 tests, pass; the first run failed one, on my lines' length.
