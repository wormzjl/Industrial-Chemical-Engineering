# Hydroprocessing units in a reaction test world: review

One section a package, in the order they were merged. The plan is [HYDROPROCESSING_PLAN.md](HYDROPROCESSING_PLAN.md).

## P2a. U-300's sheet, catalysts and sizes in code

Branch `claude/hydro-p2a-u300-2b648c`, from `cbada79a8`. No engine, solver or flowsheet code changed, so no reference moves.

**Added.** `testworld/HydroCatalysts` (five designs), `testworld/HydroUnitSheets` (`diesel`, `dieselCharge`), `testworld/HydroUnit` (U-300's tags, streams, set
points, `SIZED`, reactor, stripper, rig options, stored case), the resource `data/icheme/test_world/u300.case` (21 KB: the settled sheet with its results).
Tests: `HydroDieselUnitTest` (in `slowGateClasses`) with its helper `HydroSizing`. The code that runs and sizes the sheet is in the tests, because the game never does.

**Against the plan's table** (measured, on today's code without P1's fixes; all within 10 %):

| | Plan | Sheet |
|---|---|---|
| Solve | steady | steady, 7 passes; 6 at the built sizes |
| Make-up = reacted + dissolved + purge, mol/s | 30 = 17 + 6 + 7 | 30 = 16.8 + 6.4 + 6.8 |
| Sulfur in the diesel, fresh / 1,000 h | 0.1 / 4.1 ppm | 0.06 / 4.1 ppm (0.07 / 4.2 in all the oil that leaves the reactor) |
| Largest rise in a bed | 8 K | 8.4 K |
| Diesel, naphtha | 21.3, 1.4 kg/s | 21.27, 1.39 kg/s |
| Hydrogen sulfide in the recycle | 1.3 % | 1.33 % |
| H-301 | 3.9 MW | 3.18 MW in its hardest case, 3.82 MW with 20 %; the least heater that holds it is 3.5 x 7 m, 4.65 MW |

Balances at the built sizes: mass 2e-6 of what enters, heat 34 W of 9.6 MW, sulfur and hydrogen within 1e-3, nitrogen within 3e-3. Unit by unit
sulfur and nitrogen close exactly. What is left at the edge is the recycle's tear (tolerance 1e-4 of its whole flow), 1.6e-4 mol/s of ammonia.

**The feed** is the column test world's DIESEL as data. Its five contents that are not zero (sulfur, nitrogen, acid, two sulfur classes) equal the cuts' default
contents to all six digits compared, so the sheet states no contents of its own.

**Sizes: the larger of fresh and 1,000 h.** Two items differ between the cases:

| Item | Fresh | 1,000 h | Taken |
|---|---|---|---|
| E-303 | 0.75 x 6 m, 253 m² | 1.0 x 4 m, 300 m² | 1.0 x 4 m: at 1,000 h the first keeps 8 % spare over the design duty, the second 28 % |
| A-301 | 5.5 x 11 m, 243 m² | 2.5 x 5 m, 2 x 3 bays, 233 m² | 5.5 x 11 m |

Off green at these sizes, each named in the test: `T-301/condenser` (the least shell, 283 % spare area, both cases), the stripper's feed line (3 runs of 0.075 m,
laid as one of 0.15 m, both cases) and, at 1,000 h, E-302 (the effluent comes within 7.7 K of the hydrogen's set, 10 K wanted). A larger E-302 does not change its approach;
a hydrogen set 3 K lower would. It is left as the plan has it.

**Where the code differs from the plan or the sheets document**

- The sheets give first estimates on three streams. Which stream the solver tears depends on the order the units are drawn in, and the unit in code tore at one without an
  estimate and failed with `splitter.over` (fault 4). Every stream the loop can be torn at downstream of E-302, and the separator gas, now holds one.
- Streams have readable names, because a player opens this sheet. `HydroUnit` lists them.
- `SIZED` is generic (units, pumps, lines, fires, column), so U-400 and U-500 can use the same record.
- The planned test classes of P3 were not added empty, as the brief asks.

**Choices open to veto**

- The cold start's duty takes Auto's 20 % spare but not the 10 % design flow factor, because the operator sets that flow. With both, 4.20 MW is needed and the same heater holds it.
- T-301 is designed at 1.2 times feed and steam at the diameter sized for 1.1 times. Sizing reads 30 % flood at 1.1 times against a limit of 80 %, so the diameter stands.
- The stored case goes stale when a compound's record or the sheet's format changes. The test then fails, writes the new case to `build/hydro-cases/`, and says so.

**For P4 (what `CrudeUnitPlant.Options` cannot say of T-301)**

- Its reflux pump's motor gets no power source: `Rig.layout` cables motors only for a rig with a preheat or a vacuum section. The plan has this item.
- Its feed comes from E-303. No option is needed: `layout(true)` leaves the line open at `feedLine`.
- Its steam and cooling water come from the rig's own generators, at 5 and 4 bar.

**Tests**

- The picks since `cbada79a8`: 33 classes in `test` (260 tests) and `HydroDieselUnitTest` in `holdGates` (8 tests), all passed, none skipped. No `FULL` line.
  The 33 are picked because they read the resources folder. With the stored case under `assets/` the picker names 80 classes, so it lies under `data/`.
- `theUnitIsSizedAgainAndHoldsCokedCatalyst`, run once by name, passed: Size all on both catalyst ages gives `SIZED` again, and the unit at these sizes
  makes 4.1 ppm diesel on 1,000 h old catalyst. It is in `left-out.txt`.
- Not verified: anything in a world. The rig options were built and T-301's design was solved at the sheet's feed; no rig was placed.
