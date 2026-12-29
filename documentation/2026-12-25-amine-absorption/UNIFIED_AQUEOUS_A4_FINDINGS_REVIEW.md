# Stage A4, the cures of A3, S54 and S55 read by a second reader: findings and rulings

2026-12-28. A review by reading of a6388b4af..2f01ad5ba on `claude/determined-bhabha-7db0eb` (fcb481ecc stage A4, 0c70ccb0d the cures of A3,
eaf66ac12 rated trays for any water, 2f01ad5ba the returned condensate on the wall), by a subagent on a frozen checkout. Nothing was run. The
author's accounts are `UNIFIED_AQUEOUS_A4_REVIEW.md`, `UNIFIED_AQUEOUS_A3_CURES_REVIEW.md` and `RATED_TRAYS_REVIEW.md` on that branch. The main
thread read findings 1, 2 and 3 in the code; the rulings are its own. Paths are under `src/main/java/com/wormzjl/icheme/`.

## In short

- 10 findings: 2 of the first weight (a water solved where no solve may run), 2 that a player can reach, 6 minor. No lost matter, no save that breaks.
- 1 and 2 are one fault: stage A4 put the full water chemistry where a closed form stood, so every reader of a pH now solves a water: the client's
  draw each frame, the server thread for each view and each wall, twice a reading, with nothing kept.
- Sound as read: the bound of the rated trays' passes (6) and that no band reads an efficiency; the units of the rate law and ammonia counted once;
  the one floor at 0.1 %; the ejector's steam balance; the corrosion digest's counts; the formats.

## Findings

| # | Sev. | Where | What is wrong | Ruling |
|---|---|---|---|---|
| 1 | A | `client/gui/flowsheet/ResultsPage.java` 274, 301-316; `StreamDoors.java` 110; `DesalterDoor.java` 41; `science/solute/StockContents.java` 164, 257-258 | The client's draw solves waters each frame: `StockContents.of` calls the reader (164), `carriers` calls `of` again (258), and the page asks both for the oil's keys and the water's: 4 solves a wet picked stream a frame | The one rule below |
| 2 | A | `runtime/fluid/ViewBuilder.java` (eight places) by `TankOutlets.java` 165, 249; `runtime/fluid/Integrity.java` 934, 936, 1009-1019 | The server thread solves waters for views (each dirty device each 100 ticks, each node and nozzle stream, twice), for the control service at each cadence whether a pH is asked or not, and for walls (up to 256 an evaluation, twice for a heat side), with nothing kept between walls on one node or for an unchanged state. Two comments ("nothing solved", "no flash, no solve") are now false | The one rule below |
| 3 | B | `science/plant/column/ColumnSolve.java` 898-899, 922-925 against 521 | A world column with a pumparound solves by `calculateWithoutPressureRise` and `calculatePressureRise` and never reaches `V3RatedTrays`; its sheet does. On water trays world and sheet then differ by the whole of S54 | Fix: every solve of the ladder goes by the rated trays. Test: a water column with a pumparound, world against sheet |
| 4 | B | `science/plant/column/ColumnPartsInput.java` 108-114; `runtime/fluid/ColumnOperation.java` 2023, 2114; `SheetMetallurgy.java` 292 | S55's top is built from the products' moles, which the ions have left for the tags; the top's vapour and water miss (1 + reflux ratio) times the distillate's ionised gases, so the top reads low | Fix: the distillate's ions go back to its moles before the reading |
| 5 | C | test `science/integrity/CorrosionStandardTest.java` 219 | The check of the strong-acid gate cannot fail any more: neutral water now reads over the 5.5 onset with or without the gate | Fix: a case under 5.5 without a strong acid |
| 6 | C | tests `runtime/fluid/IntegrityTest.java` 1089, 1095; `ColumnPartsTest` | Bounds loosened with no reason given (1e-6 to 2e-3; a hand value replaced by the code's own rate; a pH from 5e-5 to 0.01) | Fix: the new values at the old bounds, or the reason in the review |
| 7 | C | test `LayeringTest.java` 254, 272; `science/aqueous/WaterReader.java` 29, 231 | The guards can be passed: the pattern misses the ids as records write them, and `WaterReader` itself names the hardness' master, so a pack that renames it loses the alkalinity with no word | Fix: the hardness' master by a record, refused at load where missing; the guard matches ids |
| 8 | C | `client/gui/flowsheet/ColumnGlass.java` 214; `runtime/fluid/ColumnOperation.java` 2390 | A second measure of an amine solvent is left (any amine): a view's heading and a band | Fix: both ask the one function |
| 9 | C | `science/aqueous/AqueousRecords.java` 236; `WaterReader.java` 61, 165 | An `attack` record is taken for any master, and the reader treats each master that has one as an amine | Fix: refused at load on a master that is no amine by its record |
| 10 | C | test `science/column/v3/V3RatedTraysTest.java` 72 | No case holds an oil column to one pass and the same bits | Fix: add it |

**The one rule (1 and 2).** A water is read where its state is made, once, and the reading is kept with that state as a few numbers; everything after
reads the numbers. No draw, view, control read, wall or door solves a water.
- A node of the network: by the engine, with the commit. Where the network's own closure solved that water (stage A2), its answer is the reading and
  nothing is solved a second time; a wet node the closure did not solve is read in the same pass.
- A column's products, top and condenser: by the column's cycle (S55 reads what the column saves already).
- A sheet's stream: by the simulator's run, kept per stream and run as its properties are.
- The reading is state: not saved, made again with the first commit after a load; until then a page shows none and a wall is not attacked.
- A reading whose solve did not settle is no reading (the reviewer's first doubt): a wall's saved loss is a fact and takes no unsettled number.
- `carriers` asks no pH. A test holds it: the views of an unchanged world, built twice, solve nothing; a draw solves nothing.
- The author says what the reading holds (the smallest set that serves the views and the walls) and what it costs a node in memory.

## Doubts the reader could not confirm, asked of the author

- `V3RatedTrays` takes `warmSeed().orElseThrow()` where `ColumnBlockSolve` takes `.orElse(warm)`: can an accepted result lack a seed?
- A saved table with strong ions and the per-amine flag false: its `strong` was per kilogram of water and is read by the new measure (up to 1.9 times)
  until the next solve. Is the table dropped by `V3Chemistry`'s revision, and if not, what reads it?
- A vacuum column on clean water: the sheet's passing draws no motive steam; does the world's?
- `AqueousLaw` throws on a non-finite total: with the one rule, where is that caught on the engine's side?

## Every call of the reader, as read

| Site | Thread and moment |
|---|---|
| `StockContents.of` by `TankOutlets.contents` / `nozzleSample` by `ViewBuilder`, and by `FluidWorldAuthority` (heat presentation) | Server thread: the presentation's bucket (100 ticks), the control cadence, a still-firing event. Not on a screen's open |
| `StockContents.of` by `StreamContents` by `ResultsPage`, `StreamDoors` 110 | Client's draw, each frame |
| the same by `StreamDoors` 495, `DesalterDoor` 41 | Client, each build of a door |
| `CorrosionStandard.digest` by `StockDigest.of` by `Integrity.digest` | Server thread, the walls' cadence |
| the same and `WaterReader.under` by `ColumnParts.read`, `ColumnPartsInput.overhead` by `ColumnOperation.spots` | Once a column cycle that took feed |
| the same by `SheetMetallurgy` and the exchangers' design fouling | The simulator's run |

## Not read by the reviewer

Most of the tests of 0c70ccb0d beyond their changed assertions (so finding 6 may be incomplete); the plan and the A3 documents in full; the bodies of
the heat and machine presentations and of `V3TrayHydraulics`; the constants of the records and of the rate law against their papers.
