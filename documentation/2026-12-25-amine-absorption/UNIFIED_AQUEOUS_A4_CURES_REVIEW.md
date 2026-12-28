# The second reading's ten findings on stage A4 cured, and its four doubts answered

2026-12-28, on `claude/determined-bhabha-7db0eb`. The findings and rulings: `UNIFIED_AQUEOUS_A4_FINDINGS_REVIEW.md` (parent's branch, 21271f49d).
Paths are under `src/main/java/com/wormzjl/icheme/`. Direct calls only; Gradle's picks wait.

## Summary
- **1 and 2.** A water is read once, where its state is made, and the reading stays with that state. No draw, view, control read, wall or door solves one.
- **The reading is one number, the pH: 8 bytes a node.** What else a wall asks (strong acid left, solvent) is a sum of amounts and needs no solve.
- **3.** A world column with a pumparound is on the rate law's trays; before, its trays were equilibrium trays and it left a fifth less ammonia than its sheet.
- **4.** The distillate's ions count in the vapour of the top tray.
- **5 to 10** fixed. No format or format number moves. Oil columns keep their bits.

## The reading (1 and 2)
| State | Who reads it, when | Kept in |
|---|---|---|
| A node | The interval's solver, once an interval (`WaterReadings`, `PassiveIntervalSolver`): the network's own closure gives its answer (`AqueousExchange`), any other wet node is read in the same pass | `PassiveNetwork.Reservoir.pH` |
| A desalter's and a reactor's water | The worker, with their tables | `DesalterTable.Table.pH`, `ReactorOperation` |
| A boiler's drum | Its cycle | `BoilerOperation` |
| A column's products, top and condenser | Its cycle, as before | the cycle's readings |
| A sheet's stream | The end of a run; reading stored results | `FlowStream.pH` |

- *Measured* (`WaterReadingsTest`, `SolverDiagnostics.waterReadings`): an interval of supply, tank, tee and two drains solves the closure as before and reads the 2 wet nodes the closure does not know; a view, the walls' cadence, the replay of a certified island and a sheet's draw read 0.
- Not saved: made with the first commit after a load; for an island that comes back certified and may not solve for long, with the restored base. Before that a page shows no pH, and an acid chloride attack, the one law that asks a pH, does not act. A wall's other rates come from amounts and act.
- **An interval behind.** The node's reading is of the water the interval began with, after its exchanges. At a steady state it is the same water.
- **A hard water in a vessel is read a second time.** The closure does not know hardness; its answer would leave the alkalinity out.
- A solve that did not settle gives no reading. A closure that is refused leaves its node to the reader.
- `StockContents.carriers` asks no pH.
- The two comments "nothing solved" and "no flash, no solve" are true again.

## The others
| # | Fix | Test |
|---|---|---|
| 3 | Both solves of the ladder of duties in `ColumnSolve` go by `V3RatedTrays`, which takes a rise in pressure that gives no answer | `ColumnSolveSourWaterTest.aPumparoundsColumnIsOnTheSheetsTrays`: ammonia left 161.55 mg/kg on equilibrium trays (what the world had), 204.09 in the world, 204.09 on the sheet at the same foaming (bound 0.2 %) |
| 4 | `ColumnPartsInput.overhead` counts off gas and distillate with their ions | `ColumnPartsInputTest`: the same top whether the distillate states its gas as molecules or as ions (1e-12) |
| 5 | A carbonic water at a pH under 5.5 without a strong acid draws no acid chloride attack | `CorrosionStandardTest.aCarbonicWaterUnderTheOnsetDrawsNoAcidChlorideAttack` |
| 6 | The new values at the old bounds, below | |
| 7 | The hardness and its master are a record (`materials/aqueous/hardness.json`, type `hardness`). Refused at load: an unknown master, and a list of tags with `hardness` without the record. The guard takes its ids from the records: masters, compounds, bound compounds, ion tags, species | `AqueousPlanTest`, `LayeringTest` |
| 8 | The sheet's heading and the band of the sour gases ask `WaterTrays.holdsAmine` | the columns' classes |
| 9 | An `attack` record whose master no gas has a compound with is refused at load | `AqueousPlanTest` |
| 10 | An oil column with a diameter is one pass, asked as it came, to the bit | `V3RatedTraysTest.whatTheLawDoesNotReadIsOnePass` |

**The bounds of 6**, after every changed assertion of the four commits was read again:
| Test | Now | Bound |
|---|---|---|
| `IntegrityTest`, acid chloride on carbon steel | 3.228458 mm/y, code; beside it the hand value 3.224825 | 1e-6; 2e-3, since the hand value takes the pH without activity |
| the same, nickel alloy | 0.02 of it | 1e-6 |
| `ColumnPartsTest`, condenser | pH 1.0325 | 5e-5 |
| `CorrosionStandardTest`, `StockContentsTest`, neutral water at 25 °C | pH 6.999168 (7 less the ionisation constant's last digits) | 1e-6 |
| `StockContentsTest`, salted rows against each other | the activity's shift 0.0187 stated | 0.001 |

## The four doubts
1. **Can an accepted result lack a seed? No** (*read*). Every result of the calculator is made by `V3ColumnResult.accepted`, which captures its seed, or by `withAudit`, which carries it. The constructor that leaves it null is package-private, and only tests call it.
2. **A saved table whose strong ions are per kilogram of water: nothing drops it, and one reader compares it** (*read*). `V3Chemistry` has no revision, and the flag drops only tables counted per mole of amine. What reads it is the drift band (`ColumnOperation`, trigger COMPOSITION): off its band, the column solves once more; within it, the table stands until its next solve. No balance or price reads it. Such a table exists only in worlds saved by builds of this branch between 888ef058f and 0c70ccb0d, with caustic or chloride and a trace of amine. A table of main names no compounds there and is dropped, as designed. Not changed.
3. **A vacuum column on clean water: the world's ejector draws steam, the sheet's does not** (*read*). The world's draws its rated steam while the column runs, whatever it lifts. The sheet sizes its steam by the vapour it lifts, and a passing of clean water has none. The same difference stands for any vacuum column; the balances of both close. Not changed.
4. **`AqueousLaw` on a total that is not finite** (*read*). Three ways:
   - A reading cannot throw: `WaterReader` takes an amount that is not finite as none, and a pH that is not finite is no reading.
   - In the closure of a vessel that binds gas, `AqueousExchange.vessel` catches the refusal and leaves the vessel as it is.
   - In any other vessel it goes up to `ProcessSolveJobs.FluidIslandCommand.solve`, which holds the island with `HELD: ` and the law's words. In a column, V3 and `ColumnSolve` make it a failed solve.

## What moves in a world
- Water columns with pumparounds: their products, by the rate law (the case above: ammonia left 26 % more).
- The wall at the top of a column that parts a sour condensate: it reads more ammonia and sulfide.
- An acid chloride attack answers a change of the water one interval later.

## Tests by direct call
116 classes: those that read a pH, a digest, a stock's contents, a node's state or a column. What fails is older:
| Class | Fails | Why |
|---|---|---|
| `SourWaterUnitTest`, `TreatingUnitTest` | 4, 3 | Stored numbers and cases, reset after package T |
| `HydroReactorWorldTest` | 8 | The five stored cases of the test world do not read their results: stage A3 changed what a column's input writes, and the result reader drops what it cannot read. The same on the build of stage A4; the class was not in the earlier lists. The cases are made again after package T |
| `SimulatorColumnsTest` | 1 | A Chinese line, until the translation commit |
| `FluidCheckpointFormatTest` | 1 | A flag that Gradle sets |

Until the cases are made again, the diesel, residue and cracker reactors in a world are not covered by this change's direct calls; `ReactorOperationTest` and `ReactorCutTest` pass. Oil columns: the same bits. The render tools compile. No test ran in Gradle and nothing was seen in game.

## What waits for Gradle
The picks of `affected.mjs select` with A2's to S55's, `IntegrityGameTests` and `AssemblyGameTests` among them.
