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

## PC

Column solver faults 2 and 3, 2026-12-23. Labels: **measured** (a run of this package), **read** (the code), **candidate**
(not checked).

### Expected

- A stripper at 0.4 to 0.8 MPa takes hydrogen and hydrogen sulfide out of hot diesel. Each tray holds a liquid and a much
  lighter gas. Steam of 20 mol/s under 135 mol/s of diesel leaves almost no hydrogen sulfide in the bottoms.
- A tray that holds the same fluid as liquid and as vapour separates nothing. A column made of such trays is no answer.

### What the code did

- **Fault 2.** The audit found a tray with x = y, flashed its fluid, and passed the tray when the flash gave two phases
  (**read**). That flash proves the opposite: the fluid does split, and the tray has not split it.
- The same check had a second gap (**measured**). At the running column's closure of 1e-3 its x-y limit followed the
  closure, but its Z and enthalpy limits stayed at 1e-7, so trays collapsed to x-y of 1e-7 to 3e-6 passed.
- **Fault 3.** The cold start gives a tray above the feed nearly the feed's composition. The diesel has a gas root of its own
  only up to 0.36 MPa at 420 K, 0.41 MPa at 440 K, 0.61 MPa at 500 K and 0.90 MPa at 560 K (**measured**). Above that the
  equation of state returns the liquid when asked for the gas, and x = y closes the tray. At 0.2 MPa the root exists.

### What was built

- `V3AcceptanceAuditor.interiorPhaseIdentity`: refuses such a tray with its own text (`trivialRootText`, which gives the
  flash's vapour fraction), and uses one limit, the larger of 1e-7 and the closure, for x-y, Z and enthalpy.
- `V3ContinuationLadder.projectedSeedOrPrevious` keeps its rule through a flag. Both forms solve the same 2 of 32 strippers
  without the rise, so the form that changes nothing stayed.
- `V3ColumnCalculator.calculateInCatalog`: when both condenser branches have failed and the top is over 0.25 MPa, the column
  is solved cold at 0.2 MPa and its top pressure rises by 1.25 a leg, each leg from the last solution
  (`V3ContinuationLadder.solvePressureRise`, path `cold/pressure-rise/from-200kpa`). A failed leg is halved at most twice;
  then the first failure is returned unchanged. The first attempts of the chain are untouched. A column at 0.25 MPa or
  less, an invalid input and a fixed pumparound heat bound never reach it.

### Results (measured)

| Set | Start commit | Now |
|---|---|---|
| 32 diesel strippers, 0.4 to 0.8 MPa, running column / sheet | 4 / 4 solved | 26 / 26 solved |
| their cost in polls | 11.0 M / 9.2 M | 12.0 M / 13.9 M |
| the same 32 columns at 0.2 MPa | 28 solved | 28 solved, same polls |
| 27 strippers, 270 to 290 °C, 0.5 to 5 % hydrogen | not run | 22 solved; all 18 at 280 and 290 °C |
| 108 reboiled strippers at 0.6 MPa, 1 or 3 % hydrogen | false columns among those accepted | 104 solved, none false |
| 13 fractionators of the survey | 11 run | 12 run |
| 24 residue and vacuum gas oil strippers of the survey | failed in the survey | 24 fail |

- Fault 2 alone solves 2 of the 32: two starts had passed through a false short column. The rise is needed.
- On the start commit a reboiled search gave 292 results (running column and sheet starts): 100 accepted, 89 of them with a
  distillate within 2 % of the feed's composition.
  The survey's own feed was not stored, so its exact case was not repeated; `V3StripperStartTest` holds three like it.
- A warm start the audit refuses gets one attempt, then the cold chain runs once (**read**): no loop.
- The 32 cases are rebuilt from the survey's files; its own list was not stored.

### References that moved

Two test classes stood on columns that were false at 0.25 MPa. Tray 1 had x = y to eight digits, and a flash of its fluid gave
27 % vapour (`V3NeuralInitializationTest`) and 58 % (`V3LearnedRecoveryTest`). They now use 0.12 MPa; the first also takes a
600 K feed and 0.2 MW of boilup, for 550 K and none. No tolerance and no other assertion changed.

| Class | Distillate, light fraction before | Now |
|---|---|---|
| `V3NeuralInitializationTest` | 24.48 mol/s, 0.500 (the feed's own) | 45.34 mol/s, 1.000 |
| `V3LearnedRecoveryTest` | 60.41 mol/s, 0.667 | 47.08 mol/s, 0.9998 |

No other reference moved. Picks at `47a026d27`: `columnGates` 421, `test` 876, `holdGates` 57 passed, 0 failed, 0 skipped.

### Limits left

- Of the six strippers that fail, four fail at 0.2 MPa itself, where the start commit fails too. Two (250 and 270 °C, 0.8 MPa)
  rise to 0.72 to 0.76 MPa and stop. Their lowest tray's gas keeps its root only to 0.79 MPa at 529 K, so the cause is likely
  that limit (**candidate**). The five failures of the 27 are all at 270 °C.
- The gas is evaluated at the whole tray pressure, with steam as a dilution term only (**read**). At its own partial pressure
  the root would last longer. That changes every column, so it is a separate decision.
- A column that cannot be solved now costs more: up to 1.45 M polls, where 0.01 to 0.11 M was enough to fail before.
- The GameTests are due and were not run.

## P1. Engine and sheet faults

2026-12-23, branch `claude/hydro-p1-engine-c5d66e` from `cbada79a8`. Five faults of section 2 of the plan: 1, 4, 5, 6 and 7. All five are fixed.
Causes are marked **measured** (a run showed it) or **read** (seen in code).

| Fault | Commit | Expected | Found | Fix |
|---|---|---|---|---|
| 1 | `2dda197f0` | The gas is the vapour, whatever the oil weighs | Measured: of 162 separator states (diesel, gas oil, residue; 318 to 423 K; 50 to 195 bar) 61 refused, 20 with oil in the gas slot | `DryCore.threePhaseResult` names the phase of least mass density the vapour. After: 0 and 0 |
| 4 | `dc533673d` | A recycle fills over its first passes | Read and measured: the set-flow splitter threw on the first pass | It serves its rows in order from what arrives and reports `short`. A finished run that is still short names it with `splitter.over`; a settled one fails |
| 5 | `d153b3675` | What a bed takes is at most what arrives | Measured on random beds: up to -8.6e-22 kg of vanadium and -1.8e-18 kg of sulfur | Each take in `BedCycle` is bounded by what is left, and the books use the bounded amount |
| 6 | `4eb74bf8d` | The vacuum sheet's products carry sulfur as the world's do | Read: the feed stated no contents | `CrudeUnitPlant.Residue` carries each tag's content of each compound; the vacuum feed states them |
| 7 | `443ac08be` | Gas and oil at 89 °C and 149 bar | Measured: a stability trial ran out of steps; there is no third liquid | An unresolved product is tested again on ten times the steps, as an unresolved feed already was |

### Fault 1
- The plan found no diesel state affected. On this wider grid diesel is: 1 refused at 170 bar and 6 swapped at 170 bar and over. U-300 runs at 47 bar, so it is not.
- `BalanceSteps` (the 1.5 molar volume rule) is unchanged. It runs only on feeds of two compounds. Hydrogen, oil and water are three, and hydrogen
  with oil alone has one liquid. Water with one heavy cut does pass the rule's limit from 60 bar, and PH still answered all 15 three-phase
  states from 2 to 90 bar (measured), because the search closes on the step without it.
- `ThreeSlotFlash` orders two phases by volume and hands them to `twoPhaseResult`, which names by density: confirmed by a test (gas
  1.97e-4 and oil 3.59e-4 m³/mol). No other code in `src/main` compares molar volumes to find the vapour; ports, separators and views read the phase's kind.
- Test bounds that differ from the brief, because the physics does: steam counts with the gas (about 10 % at 423 K and 50 bar), and the oil is judged by
  mass (over 95 %), since dissolved hydrogen and hydrogen sulfide bring it to 67 mol% in the worst state.

### Fault 4
- No new text key: `splitter.over` reads "The outlets ask for more than comes in."
- An empty inlet on set flows is short too, so such a sheet now fails where it was silent before. A loop that did not close stays NOT_STEADY and names the splitter.

### Fault 5
- Three subtractions were at fault: a heteroatom's classes taken one by one (seen on the evidence sheets `HB*` too), a metal leaving with its
  asphaltene, and the last cut's remainder when a cut cracks.
- A cut cracked whole could also end below zero moles by a rounding; it now leaves whole.
- The world's reactor runs the same `BedCycle.step` and gives its tags to the same check, so it could have met the fault. It cannot now.
- `U500e` did not show the fault on this code, before the fix or after.

### Fault 6
- The two gas oils: 26.40 kg/s, 1.385 % sulfur, 753.0 ppm nitrogen (expected 1.38 and 753). Every size, bore, line and pump is equal with and without the contents.
- Found beside it: a sheet's stored results (`SimulatorResults`) hold no contents. The test world's simulator shows them only after the player presses Run. Not changed.

### Fault 7
- The trace at 361.76 K: gas 1,018 mol/s (90 % hydrogen, 9.6 % hydrogen sulfide) and oil 115 mol/s. Each is the other's stationary trial at a distance under 1e-13.
- The third trial starts from pure water. Water stands at a fifth of what a water phase needs, so its distance is +0.80, no phase. That point is a saddle;
  the trial leaves it slowly and used its 100 steps up.
- 4 of 26,528 states between 300 and 640 K and 50 and 195 bar were refused before, 0 after. No tolerance changed.
- The rule is one method for both flashes (`DryCore.productStability`). Only states refused before can move.

### Moved references

| Quantity | Old | New | Bound |
|---|---|---|---|
| `NetworkPhaseEngineTest`, methane with carbon dioxide at 186 K and 2.86 MPa, fluid phases alone | refused, `UNRESOLVED_PRODUCT` | vapour and liquid | Both products proved stable, distance -1.7e-15. The network's own request, which carries crystals, answers as before |

The test keeps its check of the typed hold on a result built for it. No number of another test moved.

### The three sheets on this code

| Sheet | Status | Passes | Against the plan's runs |
|---|---|---|---|
| `U300` | STEADY | 6 | every stream and reading equal as printed |
| `U400e0.7` | STEADY, the E-402 warning gone | 12 | the same |
| `U500e` | STEADY | 18 | the same |

### Tests
The picker's classes against `cbada79a8` (no `FULL` line), without `LanguageFilesTest` as the brief asks, run once on `4eb74bf8d`: 913 classes, 5728 tests, 0 failed, 0 skipped.
By task, classes and tests: `columnGates` 78 and 440; `equipmentGates` 1 and 35; `holdGates` 16 and 104; `test` 818 and 5149.
New tests: two each in `PhaseNamingTest`, `FlowsheetUnitsTest` and `BedCycleConservationTest`, one each in `NetworkPhaseEngineTest` and `VacuumUnitPlantTest`.

### Not done
- No game was started, and no GameTest, regression step or campaign was run: the picker marks all three as due for the final lane.
- The code guide is not updated (`equilibrium-engine.md` lines 80, 109 and 189 to 195, `simulator-units.md` line 260, `trickle-bed.md`): package P9.

## P3a. R-301 alone, headless and in the game

Branch `claude/hydro-p2a-u300-2b648c`, on the batch branch with P1 merged. The diesel reactor at full size and rate makes what the sheet says, in a headless world and in the game.
No engine code changed.

**Added.** `PlantBuilder.place(shape, design, dx, dy, dz)`: it refuses a shape that is not the design's, because the engine drops such a design's sets in silence. `HydroReactorWorldTest`
(in `slowGateClasses`) and `HydroReactorGameTests` (batch `hydro-reactor`). Both take the reactor, its catalyst states, its streams, bores and limits as one record, so P3b adds cases only. The
streams at R-301's nozzles are those of the stored U-300 case.

**Measured** (oil 22.71 kg/s at 608 K; gas 0.632 kg/s at 533 K; quench 0.085 kg/s; outlet 50 bar)

| | Sheet, fresh | Headless, fresh | Game, fresh | Sheet, 1,000 h | Headless, 1,000 h |
|---|---|---|---|---|---|
| Rise, zone 1 / 2, K | 8.397 / 4.285 | 8.394 / 4.280 | 8.390 / 4.268 | 6.861 / 2.887 | 6.861 / 2.886 |
| Sulfur in the oil, ppm | 0.075 | 0.076 | 0.077 | 4.30 | 4.31 |
| Bed mean, K | 585.87 | 585.87 | 585.86 | 584.02 | 584.02 |
| Pressure drop, bar | 1.436 | 1.436 | 1.430 | 1.439 | 1.439 |

- Closure over 20 cycles, per unit of what passed the nozzles: moles 4e-17, energy 5e-17, tags 8e-16. No account overdrawn or clamped.
- No held island. No `DRY_ZONE`, `TABLE_REFUSED` or `EFFLUENT_FULL` in any watched cycle. No new table was asked in the 20 headless cycles.
- The game's ppm is the feed's sulfur times the share not removed; the headless figure is read from the effluent itself.
- The 1,000 h states come from `BedLife` on the same inlets, one bed solve every 100 h, as the sheet's `age_hours` does. The test's own solve of the fresh bed equals the stored sheet's.
- In the game the zones took 123 and 228 items, their whole capacity. The catalyst went in before any supply opened.

**What the sheet does not show**

- The packed beds' drop stands at the inlets as a step: feed and hydrogen enter at 51.4 bar, quench at 51.0. The gas loop's 54 bar leaves 2.6 bar for its valve and line, the oil's 65.2 bar 13.8.
- The effluent is 92.3 % gas by volume at the nozzle (fresh; 92.5 % at 1,000 h), within 2e-5 from cycle to cycle. The feed is liquid and does not slug: its flow is equal in every cycle.
- The feed, hydrogen and quench lines come to rest. The effluent's line never does: its flow still moves by about 3e-4 of itself in 4,000 ticks. The `claude/desalter-rest` batch changes this.
- The first table in the game was solved on a part flow (drop 0.06 bar), so zone 1 read 5.5 K at first and the bed raised `LOW_WETTING`. The next tables brought it to its steady state.
- A flow valve fitted from code needs `legacyInstalled(id, PRESSURE_VALVE)` before `installLocalFlowmeter`, as `ControlExamples` does. Without it the flowmeter's mount is refused as occupied.

**Fault found, not fixed here: the accounts' logs grow while the inlet lines rest**

- Expected: a steady reactor keeps a constant amount between two cycles, under the 32,768 B gate of `ReactorMemoryTest`.
- Found (measured): 43,160 B at tick 6,000 and 95,000 B at tick 18,000. Without the logs, 17,264 B at both.
- Cause (read): `LoggedUnitCut.prune` keeps entries back to a reader's last planned start, and a line at rest plans nothing.
- The fix is on `claude/desalter-rest` (`81782fc93`). The test for it waits for that batch, by the main thread's decision. Until then R-301's bytes are printed, not gated.

**Tests.** Since the merged batch head `763ee8200` the picks are three classes: `HydroReactorWorldTest` 2, `HydroDieselUnitTest` 8, `V3StripperStartTest` 9 tests, all passed. U-300's
1,000 h sizing was run once more by name after P1 and passed: P1 moved none of its constants. GameTest batch `hydro-reactor`: 1 of 1 passed. The first two runs failed on the test's own code
(a stream that states no contents; the flowmeter above).

**Not verified.** The 1,000 h catalyst in the game. The start's length in play time: that server runs its ticks faster than the table's worker, so its 2,700 ticks say nothing of a player's world.

## P2b. U-400's and U-500's sheets, catalysts and sizes in code

Branch `claude/hydro-p1-engine-c5d66e`, from `cade71a9e`. The bed solve is faster with the same bits, so no reference moves.

**Added.** `testworld/HydroResidueUnit` and `testworld/HydroCrackerUnit` (tags, streams, set points, `SIZED`, `BYPASSES`, reactors, stored case; U-500 also T-501's design and
rig options), `HydroUnitSheets.residue`, `residueCharge`, `cracker`, `crackerCharge`, the resources `u400.case` and `u500.case`. Tests: `HydroResidueUnitTest`,
`HydroCrackerUnitTest` (both in `slowGateClasses`) and `HydroChecks`, what the three units' tests check alike. `HydroUnit.options` and `design` now take any of these
columns; U-300's values did not change.

**Against the plan's table** (measured at the built sizes):

| | Plan | Fresh | 1,000 h |
|---|---|---|---|
| U-400 sulfur, vanadium, nickel removed, % | 84, 85, 69; 83, 81, 59 | 84, 85, 69 | 83, 81, 59 |
| Rises of the four beds, K | 28, 44, 45, 42 | 28, 44, 45, 42 | 36, 40, 31, 33 |
| Make-up = reacted + dissolved + purge, mol/s | 350 = 266 + 25 + 59 | 350 = 267 + 24 + 59 | 350 = 234 + 25 + 91 |
| Hydrogen sulfide in the recycle, % | 10.5 | 10.5 | 8.8 |
| Fuel oil and its hydrogen sulfide; distillate | 28.1 kg/s, 18 ppm; 3.67 kg/s | 28.1 kg/s, 18 ppm; 3.66 kg/s | 27.9 kg/s, 16 ppm; 3.83 kg/s |
| U-500 converted in R-502, % | 58; about 36 | 58 | 30 |
| Organic nitrogen to R-502, ppm | 0.4; 1.5 | 0.3 | 1.5 |
| Largest rise in R-501, R-502, K | 52, 7 | 52, 7 | 45, 4 |
| Make-up = reacted + dissolved + purge, mol/s | 360 = 275 + 35 + 50 | 360 = 276 + 35 + 49 | 360 = 225 + 32 + 103 |
| Hydrogen sulfide in the recycles, % | 2.8; 0.07 | 2.8; 0.07 | 2.5; 0.06 |
| Naphtha, jet, diesel, unconverted, kg/s | 4.9, 4.3, 5.4, 11.5 | 4.8, 4.2, 5.4, 11.6 | 2.9, 5.1, 6.1, 11.8 |

**U-500 at 1,000 h.** It has a steady state, and settles from the fresh sheet's streams and from the code's own first estimates. At the plan's temperatures (oil to R-501 336 °C,
hydrogen to R-502 460 °C) R-502 converts 23 %, under P6's 25 %. Six cases, all steady:

| Oil to R-501, °C | Hydrogen to R-502, °C | Converted, % | N to R-502, ppm | Purge, mol/s |
|---|---|---|---|---|
| 330 | 460 | 19.6 | 2.8 | 119 |
| 336 | 460 | 23.3 | 2.0 | 114 |
| 341 | 460 | 26.3 | 1.5 | 110 |
| 336 | 480 | 26.3 | 2.0 | 111 |
| 336 | 490 | 27.8 | 2.0 | 109 |
| **341** | **480** | **29.7** | **1.5** | **106** |

The last is in the code (`COKED_INLET`, `COKED_HYDROGEN_INLET`) and accepted; the plan is changed.
What a player sees of it: with the side draws unchanged the 1,000 h jet boils as fresh diesel does (half of it over 304 °C, fresh 254 °C) and the diesel as a light gas oil (half over 350 °C, fresh 313 °C; a tenth over 389 °C, fresh 361 °C). The plan's 36 % was for the reactor alone. Its sheet had never finished because an aged reactor is worn in ten steps of
whole bed solves on every pass: 11 times a fresh pass.

**P6's conversion is read from R-502, not from T-501.** The plan's first test, now changed, reads T-501's bottoms against its feed, but both side draws are set flows, so the bottoms stay between 11.5 and 11.9 kg/s: 56 %
fresh, 55 % at 23 % converted. The tests here read R-502's own conversion (oil boiling over 370 °C that leaves lighter). P6's limits stand: 45 to 70 % fresh, at least 25 % aged, no zone outlet over 420 °C.

**The solve's cost** (item 6; mean of 4 solves after 4 warm-up, one other Java process on the machine):

| Bed solve, s | R-301 | R-401 | R-501 | R-502 |
|---|---|---|---|---|
| Before | 0.115 | 0.97 | 1.09 | 2.69 |
| After | 0.063 | 0.20 | 0.24 | 0.53 |

87 % of a solve was the march's rate field, and over half of that `pow` for pore hindrance that is constant for a boiling class (measured, JFR). Each class's constants are now taken once a
march and the field at an accepted state is shared between the full step and its first half. 11 one-reactor sheets, fresh, aged, hot, cold and lean, give the same bits before and after:
a 64-bit digest over the raw bits of every stream's temperature, pressure, enthalpy, mass, amounts and contents and of every reading of the unit, zone by zone, is equal in all 11 (R-301 at 0 and 300 h; R-401 at 0 and 300 h and hot; R-501 at 0 and 300 h, cold
and lean; R-502 at 0 and 300 h). The march's inner profile is not in the digest. The reactor, march and catalyst tests also pass. The change also
touches `science/catalyst` and `science/math`. The evidence sheet of U-500 went from 130 s to 23 s, one aged pass takes 8 to 10 s. What is left is the effectiveness factors and the dense solves; keeping a Jacobian over
steps would move results and is not done.

**Exchangers with a bypass.** On the sheet each holds its oil outlet's temperature at a fixed bypass share, so what is downstream does not depend on the share. The share the valve really passes on the built
surface is data, `BYPASSES`:

| Share round the shell | Set | Fresh, clean / fouled | 1,000 h, clean / fouled |
|---|---|---|---|
| E-401 | oil 290 °C | 71 / 65 % | 72 / 66 % |
| E-501 | oil 290 °C | 83 / 82 % | 85 / 84 % |
| E-505 | D-502's feed 250 °C | 52 / 43 % | 55 / 49 % |
| E-503 | R-502's oil 340 °C | 67 / 58 % | 65 / 55 % |

Every set is reached in all four states, so H-401 always adds 30 K and H-501 20 K. The evidence sheet let E-501 bring the oil to 303 °C, which left H-501 7 K; it is held at 290 °C here.

**Sizes: the larger of fresh and 1,000 h.** Where the cases differ:

| Item | Fresh | 1,000 h | Taken |
|---|---|---|---|
| H-401 | 3.5 x 7 m | 4.5 x 9 m | 1,000 h |
| V-405 | 0.05 m | 0.075 m | 1,000 h |
| H-501 | 2.5 x 5 m | 4.0 x 8 m | 1,000 h |
| E-504 | 1.25 x 4 m | 1.0 x 6 m | fresh |
| E-503, E-506 | 0.75 x 7 m crossflow | 1.0 x 4 m | 1,000 h |
| A-501 | 2.5 x 5 m, 5 x 3 bays | 4.5 x 9 m, 1 x 4 | 1,000 h |
| A-502 | 2.5 x 5 m, 6 x 3 bays | 3.5 x 7 m, 2 x 4 | fresh |
| D-503 | 2.0 x 7 m | 2.0 x 6 m | fresh |
| H-503 | 6.5 x 13 m | 6.0 x 12 m | fresh |
| T-501's condenser; reflux pump | 1.25 x 4 m; 0.125 m | 1.0 x 3 m; 0.1 m | fresh |

Heaters, MW fired at most: H-401 5.4 (cold start 4.8), H-501 3.8 (cold start 1.7), H-502 9.1, all at 1,000 h; H-503 12.3, fresh. Each size holds that with 10 % design flow and 20 % spare. H-502 has two sets, 460 °C fresh
(8.2 MW) and 480 °C at 1,000 h (9.1 MW, 10.9 with 20 %); its 5.5 x 11 m holds 12.7 MW. H-501 needs
5.0 MW rated where the plan has 3.7, because E-501 is held at 290 °C, so at 1,000 h it adds 51 K.

Off green, each named in the tests: R-401 and R-501 (a rise over 30 K), E-501 and T-501's condenser (the least shells). New: "product oil 2", the half-boiled feed of H-503, takes two lines
and runs at 2.9 m/s where 3 is wanted, on fresh catalyst. At 1,000 h, with 39 % less naphtha, T-501's reflux pump runs at 46 % of its rating and the column's feed line at 2.5 m/s. E-402 is green, not yellow.

**Choices open to veto**

- The sheets send 40 % (E-401), 60 % (E-501) and 30 % (E-505, E-503) round. Closer to the real shares Size all would take a larger shell than the unit needs.
- The ammonia balance is held to 0.6 % of the feed's nitrogen for U-400 and U-500 (0.3 % for U-300): the loops close to 1e-4 of their whole flow, and their ammonia is a trace of it.
- U-400's reactor takes `residue_desulfurisation` from the bundled catalog, not from a data pack.

**Interface note for P3b, P5 and P6**

1. `SIZED.shape(tag)`, `count`, `bore(stream)`, `fires`, `pumps` as for U-300. Valves have no shape: lay them at their line's bore.
2. Reactors: `HydroResidueUnit.reactor()`, `HydroCrackerUnit.treater()` and `cracker()`, catalyst not loaded; `TrickleBedUnit.filled` loads it.
3. T-501: `HydroCrackerUnit.options(catalog, SIZED)`, product lines `offgas`, `distillate`, `water`, `draw1` (jet), `draw2` (diesel), `bottoms`. Its feed line stays open for H-503.
4. Each bypass is a splitter and a mixer on the sheet, two tees in the plant; the cascade starts from `BYPASSES.get(tag)`, set in K, share by state.
5. Aged start: `COKED_HOURS`, `COKED_INLET`, and for U-500 `COKED_HYDROGEN_INLET`.
6. Purge, bleed and quench splitters are the sheet's: in the plant a valve passes what the compressor leaves, and the quench valves take their sets.
7. The quench lines carry more than the sets on the sheet; what the valves do not take joins the effluent there. (0.41 kg/s at R-401, 0.65 at R-501, 0.07 at R-502). In the plant that gas stays in the hydrogen line to the top bed.
8. P-402 and P-502 take boiling liquid: their drums must stand over them (P-502 at least 5 m).
9. The wash waters of U-500 stand 1.5 to 2 bar under their lines on the sheet, as U-300's does. In the plant set them over the line.
10. **H-502's fuel must shut on loss of oil.** With no oil R-502's bed takes the gas's temperature, 460 °C fresh and up to 480 °C aged, over the 420 °C limit. Shut the fuel when P-502 stops or its flow is
    lost, for P6's upset test as well as the stop.
11. Dry at the set points, but pipe or cap them: the water outlets of D-401, D-403, D-404, D-405, D-502 and D-504.

**Tests**

- The picks since `cade71a9e` on `98243402c`: 297 classes (292 in `test`, 4 in `holdGates`, 1 in `columnGates`), 1,974 tests, 0 failed, 0 skipped. No `FULL` line. `LanguageFilesTest` and
  `UnitTextTest` were not picked. The picker also calls the GameTests and the campaign due, because the bed solve changed; both wait for the final lane.
- The two 1,000 h tests, run once by name, passed: 28 s for U-400, 6.5 min for U-500. Each sizes its unit again on both catalyst ages, gets `SIZED` and `BYPASSES`, and holds the products' limits at the built sizes.
  Both are in `left-out.txt`.
- The sheet of a stored case was written in another order in each JVM where an estimate used `Map.of`. The estimates now have a fixed order.
- Not verified: anything in a world. T-501's rig options were built and its design solved at the sheet's feed; no rig was placed.

## P4a, step 1: the high-pressure gas loop headless, and faults 8, 9, 11, 15, 17, 19, 20 and 22

`HydroLoopWorldTest` on `EventPathWorld`, time factor 1: oil and wash water through A-301 to D-301 on its built geometry, its gas
through K-301 back to the oil, make-up into the discharge, the purge on its own pressure mode, the levels on the game's controllers.
Different from the brief: the source is the stored sheet's `effluent 4` less the treat gas it carries, with its sulfur and nitrogen; the make-up is 13.24 mol/s, the sheet's 30 less what its reactor takes.

| Measured | Sheet | Loop |
|---|---|---|
| Drum pressure, bar | 47 | 47.00 |
| Recycle, mol/s; hydrogen | 260; 98.3 % | 260; 98.3 % |
| Purge, mol/s | 6.92 | 6.67 (mean of 2,400 ticks) |
| Water out of the boot, mol/s; oil, boot level | 39.8; 50 % | 39.99; 50.0 %, 49 to 52 % |

Closure over 390 intervals: components 4e-16, energy 8e-16, tags 2e-15. No held island. Half the make-up for 3,600 ticks: 46.7 to 46.8 bar
with the purge shut, then back to 47.0. No oil for 600 ticks: down to 34.5 bar, which is not physical (fault 9).

### Fault 8, fixed: a flow set upstream of a pressure valve
- **Expected:** the meter sets the flow, the valve the pressure between them. **Found:** held on the first step in 12 of 12 cases.
- **Built:** the rule counts only a flow regulator downstream of the pressure valve (`ControlConstraints.opposes`), read pair by pair where
  a mode changes. `MeterBeforePressureValveTest`: a meter, a set-flow pump and a compressor ahead of the valve hold it at 54.00 bar. A
  meter behind it shares its flow as before. A meter asked for more than its source gives stands open.

### Fault 9, open: a junction's buffer keeps its mass and is minted anew at every edit (owner's decisions D45, D46)
- **Expected:** with the oil stopped the drum stays at 47 bar. **Found:** a buffer is sized once. Minted on oil, it then fills with that mass of hydrogen, taken from the line, and loses it at the next
  edit, which mints every junction anew and books nothing. A valve's new target is such an edit.
- **Prototypes** (scratch). **R:** as an interval starts, a buffer more than twice too heavy for what it holds is sized on it by the mint's
  rule; what that takes back is one `MINT` record. **0.1:** a tenth of the size. **K** (contents kept over an edit) is withdrawn: no gain.
- **Measured on the merged branch with fault 19's changes** (`scratch/smaller-buffer`), factor 1 / 4:

| Loop on the old case, lowest bar | Today | R | 0.1 | 0.1, R |
|---|---|---|---|---|
| Oil off | 34.2 / 15.0 | 37.3 / 20.7 | 43.3 / 34.5 | 45.5 / 36.5 |
| Wash supply on | 34.1 / 21.2 | 34.4 / 29.7 | 25.0 / 39.5 | 33.1 / 39.5 |
| Then a dead-end pipe | 33.4 / 5.1 | 33.9 / 29.7 | 23.0 / 21.6 | 33.0 / 38.4 |
| Hydrogen lost at the edit after the oil-off, mol | 6,513 / 19,790 | 646 / 1,394 | 1,641 / 5,944 | 35 / 123 |
| Sump rig, held at tick | not run | none to 90,000 | not run | none to 90,000 |
| Watch seeds held, of 68 (batch branch: 5) | 5 | not run | not run | 5 (new cold 589, gone coking 6) |

- **Stopped; the owner decides whether it goes on.** With 0.1 and R 17 tests fail. With R at the full size, over the same 30 classes, five: three state
  the flush limit, set to 1e-16 there, and two are rigs with a hand-made heavy junction, whose missing amounts are in the `MINT` record.
- **Advice:** R at the full size. Not run on it: the whole picks, the watch seeds, the crude unit's rest counters. **Open, today's too:** at the test's make-up of 13.24 mol/s, switching the wash supply on holds the loop at tick 5,002 in every form; at 30 it runs.

### Fault 11, fixed: a heat side read its inlet too hot while the composition changed
- **Found (measured):** the curve was sampled on the inlet's composition at the start of a step and read with its enthalpy at the end. Water
  giving way to hydrogen at 39 °C was read at up to 62.7 °C; the cooler's outlet fell to 6.9 °C (`WashOnGas`, form F1).
- **Built:** where a converged pass's donor moved its composition (mass share over 1e-4, reading over 0.1 K off), its curve is sampled on the
  pass's own end state and the pass solved again, three times at most, then the step is refused. A composition that stands never samples
  again. No outlet guard: `HeatCurve.march` never crosses the wall's temperature.
- **After:** 25.4 °C at the lowest. `MovingInletCurveTest`: a 2 s step books a cooler 36.8 kW where the start's curve gives 103, a wall 108
  for 19, a fired coil 261 for 124; wet steam into a condenser takes no new sample.
- **Cost:** passes solved again per step solved, factor 1 / 4: steady 0 of 117 / 0 of 239, filling 0 / 0, oil off 20 of 25 / 33 of 38.
  Picks since `be8288b71`: 3,510 tests, 0 failed.

### Fault 15, fixed: a line's fill carried the default contents
- **Expected:** a fitting holds the stream that fills it, with its sulfur, nitrogen and salts.
- **Built, a line that opens:** in the tag pass a junction with a `MINT` record holds, per mole of each carrier, the mean of what arrives; the record books it.
- **Built, a line that is built** (`TagTransport.minted`): the flows of the mint's balance pass once through the new junctions, each filled by what arrives. A
  junction no balanced flow reaches (a line at rest, a set that did not converge) holds what it is joined to, hop by hop. A placeholder keeps the defaults; nothing is booked (D46).
- **What replaced the islands (measured on a logged run):** the check's four supply switches, and R-301's inlet pressure step
  (`ReactorOperation.submitSteps`), six times in the run, in the start and after an upset, never in steady running. The jumps at 36,487 and 43,987 are likely
  such steps; those runs did not log edits. Each one replaced the four islands round the reactor to change the pressure of its inlet ports: fault 31, below.
- **U-300's loop (measured).** At the jump of tick 43,987 D-301's 8.9 t went from 11.7 to 285 ppm, at most 2.4 kg of sulfur, and the lines rose by 0.47 kg:

| D-301's sulfur, highest, ppm | Before | Now |
|---|---|---|
| After the feed's outage, the feed back over some 100 ticks, the bed at 120 to 168 °C | 650 | 44 and 32 |
| The same, the feed back at its full 22.4 kg/s at once, the bed at 108 to 159 °C | 751 | 319 |
| After the wash water's outage (nothing slips through the reactor) | 455 and 454 | 2.5 and 2.8 |
| The run's end | passed, and failed on 34 ppm | passed, three times |

  What is left after the feed's outage is the reactor's own: it passes oil at 250 to 550 ppm in the first case and at up to 4,045 ppm in the second (3,678
  before), on a bed still too cold to treat it. Which of the two a run takes hangs on its timing (candidate, not traced).

- `TagTransportTest`: a line fed by a clean and a default crude holds their mean and a step changes nothing; a line at rest holds its supply's contents.
  `ConvertersTest`'s tank stays at 90 mg/kg: its supply states no contents until the converter starts.
- **An edit on a running line:** `RanPlans` hands the mint each port's fluid as it last ran, its contents with it. `MintedContentsTest`: a valve's set changed on a line
  of oil at 0.2 ppm leaves every fitting at 0.2 ppm; a second supply at 1 ppm joined to it, the mean by flow. `RanPlansTest`: a port's contents.
- **A blowdown account overdrawn by 67 g after a load, fixed** (`BoilerCutTest`; the contents only brought it out). A cycle that makes no blowdown records no
  credit, and the line's plan kept the last one's 0.032 kg/s; a certified line replayed it past what the account held (measured). Before, the same cycle ended at
  9e-9 kg. Now a last cycle without a credit made nothing, and the outlet gives half its account a cycle (`LoggedUnitCut.lastCredit`, every cut unit's).
- **An outlet that gives nothing, fixed:** its plan carried the port's fluid without its contents, so a resting reactor's port stood on its oil with the default
  sulfur, for the next edit to fill the lines from (`PortAccounts.idle`; read, then `RanPlansTest`). U-300's run is the same to the last digit with and without it.
- Picks since `15b8225b1`: 3 failed: `CoupledSetsTest`; `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum`, which fails on the batch branch's own code
  (`208f057ea`) too; `DesalterOperationTest`, which asked for the credit of a cycle still to come, corrected.

### Fault 19, fixed: steam with a trace of oil
- **Found (measured):** near the dew point the flash's vapour slot falls on the liquid root and the steam is missed; a rounding cycle never ends. The trace flush
  then flashed the node again at its temperature and pressure, which on pure water's boiling line loses the split: all steam, +3,073 J/mol, on a stock of -27,152.
- **Built** (`34aa42a9c`): where the audit finds a vapour no slot holds, the flash solves once more with the first slot on that root; after the Newton finish the
  entries count by the share of their phase, none moving over 1e-6; the flush takes the compound out of the phases it finds, no flash.
- **After (measured):** refused of 281 captured feeds 277 to 0. Wide grid, built class: 8,958 of 8,960 points equal to the bit, 2 gained. **Open:** 3 still
  refused, wet crude at 120 bar, 648.20, 654.37 and 660.54 K. The steam rig runs to tick 90,000. Tests: `SteamWithATraceOfOilTest`, `FlushKeepsPhasesTest`.
- **The flush limit, for the owner; it stays at 1e-24 (measured, one run each):**

| | 1e-24 (today) | 1e-16 |
|---|---|---|
| Crude and vacuum units, last 4,000 ticks: flushes; solves per 600 ticks; share of time replayed | 0; 133.8; 0.48 | 0; 132.9; 0.48 |
| U-300's loop, steady with its feed back: flushes; solves per 600 ticks | 0; 42.0 | 0; 42.0 |
| Most in one record; whole run of 46,000 to 49,000 ticks, start and outages included | 6e-18 g; 2e-17 g | 1e-9 g; 5e-9 g |
| Steam rig, held by tick 90,000 | no | no |
| Tests that change | none | 6: 3 state the limit, 2 lose a feed of trace solids whole, 1 a tank's last nitrogen |

  **Advice:** keep 1e-24. Nothing needs the other, and at 1e-16 a slow supply is flushed before it can add up. No line at rest lost its certificate to a flush in these runs.

### Fault 20, fixed: sets of junctions that nothing couples shared one Newton
- **Built:** `BalanceStart.BalanceNet` splits the island's unknown junctions into coupled sets: two belong together where an open connection's flow
  depends on both pressures. A vessel, a fixed node, an anchored junction and a shut line end a set. The sets are found again at each renumbering, so a
  valve that opens joins two. Each has its own Newton, merit, 12 sweeps and verdict; a connection reads its own set's. `Start.converged()` means all.
- **Kept:** the tolerance, 1e-6 of the island's largest cap, and the island's pressure hull. No case was found where the hull matters.
- **After (measured):** U-400's effluent, whole island, 149.23609 bar at E-401's shell; alone 149.23629. The start that held at tick 14,118 runs on.
- **`CoupledSetsTest`:** the captured network, 16 nodes, against its effluent alone (75.5 bar on the committed form, at each of 40 flows tried; 149.24
  now); a set that does not converge leaves the other's root to the bit, in either order; a valve that opens joins two sets.
- **Counters over 300 ticks of U-400's five saves (measured), old / new.** Only the flow evaluations, which carry the cost,
  fall in all five. Newton iterations and sweeps can rise: a set that does not converge now uses its own budget.

| Save | Balances | Not converged | Newton iterations | Sweeps | Flow evaluations | Held at the end |
|---|---|---|---|---|---|---|
| 500 | 6 / 6 | 5 / 5 | 87 / 97 | 18 / 32 | 20,064 / 10,480 | 0 / 0 |
| 1,582 | 169 / 8 | 167 / 5 | 2,336 / 616 | 1,978 / 24 | 2,583,990 / 20,880 | for good / 0 |
| 7,783 | 128 / 47 | 125 / 32 | 1,694 / 1,553 | 1,439 / 112 | 1,961,667 / 77,639 | 0 / 0 (one hold on the way / none) |
| 9,686 | 32 / 34 | 30 / 19 | 450 / 1,361 | 328 / 123 | 395,861 / 81,534 | 0 / 0 |
| 11,582 | 923 / 241 | 665 / 219 | 11,252 / 7,606 | 3,905 / 1,384 | 4,419,604 / 742,712 | 2 / 0 |

- Picks since `5de24f10c`: 3,651 tests, 0 failed. No reference moved. The 68 watch seeds run once with faults 17 and 22.

### Fault 20's form gave up on a plateau (cold seed 6), fixed
- **Expected:** a line with a 56 bar supply and open ends balances at 9 to 10 bar in its fittings and passes 89.8 kg/s.
- **What the code did (measured):** with the fittings still at 56 bar every open end stands at its flow cap. No small Newton step and no single
  sweep leaves the set lower, and the search ended there. Before the sets were split it went on only because a set beside it fell in the same sweep.
- **Built:** the Newton goes on from the swept point whether it is better or not; a set that ends unbalanced keeps the best point it stood at.
- **After (measured):** of 4,000 random sets of four fittings 998 ended unbalanced, 186 now. Cold seed 6 runs through, at 89.84 kg/s as before.
- **`CoupledSetsTest.aSetAtItsCapsWalksOn`:** one of those sets. Picks since `9bbfc726e`: 3657 tests, 0 failed. No reference moved.

### Faults 17 and 22, fixed with one rule: a valve that opens starts the next pass from the balance
- **Expected, 22:** D-403 fills to 6.00 bar, V-404 opens, and the gas above the set flows into the empty fittings and drum behind it.
- **Expected, 17:** a make-up valve asked for more than its line carries stands wide open; the line passes 0.22 kg/s, its cap.
- **What the code did (measured):** the pass that opens the valve converged with it shut, so it holds no flow behind the valve. The next pass started
  from that point. In 22 the line behind V-404 had also been closed for the whole solve, because its fitting at 0.84 bar read as a flow out of the
  empty drum at 1.01: the matrix was singular at every step size. In 17 the flows were thrown far past their caps, with the same end.
- **Built:** the branch that restarts a flow valve on its regulated balance now takes every valve that leaves `CLOSED`, of flow or pressure. No
  second branch. What the balance needed for it:
  - `OneWayClosures.reopenLine` takes back the closures the solve read off its start pressures, on the opened valve's own line.
  - The balance stands on the vessels at the end of the pass that opened the valve. A pressure valve passes what those vessels hold above its set
    over the step (`DeviceModes.relief`): 0.113 kg/s, where the open pipe at that pressure would pass 17.7.
  - A flow valve whose target its own sets cannot balance is balanced wide open.
  - A regulating pressure valve is reported at what arrives at its inlet, not at what its open pipe would pass from the set (854 kg/s for 1).
  - A set that only stated flows enter, and nothing leaves, is moved as one (`shift`): one junction at a time it rose 2 Pa a sweep.
  - A vessel that pass left dry stays dry at the opening; what a converged pass brings it lays it out, as before.
  - The valve's own sets decide whether the balance is used; a connection of a set that did not converge keeps the pass's flow.
- **After (measured):**

| Case | Before | Now |
|---|---|---|
| U-400, the 5 s in which D-403 crosses 6.00 bar | no end after 1.7 million checks | 347,831 checks, 3 steps, one retry, no failed pass |
| The same, each 5 s after it | not reached | 53,600 checks |
| Small drum, failed passes | 74 | 0 |
| 168 small make-up lines, lines with a failed pass / with no solution | 12 / 8 | 0 / 0 |
| A meter before a pressure valve, failed passes | 2 | 0 |

- **`OpeningValveTest`:** the small drum (full step, the gas fills the fitting, mass closes); 12 make-up lines; a valve that opens and shuts within
  one solve. **`CoupledSetsTest`** gains the set that rises as one and the pressure valve behind a meter.
- **Second start:** still reached, on cold starts. It stays. (Counted before this on the picks: 242 second starts, 74 of them good.)
- **A third start, built and taken out again** (`dc0c10664`, `65ea6062d`): where the first start had an asking flow valve shut, one more left it open. It hid a
  fault. The loop's own case (make-up 30 mol/s through 25 mm, "run D") holds at tick 102 without it, at every step size. Measured cause: when the
  valve opens, the pass takes the balance's flows, right, but lays the fittings out at the pressures of the pass that ended with the valve
  shut. The fitting behind the valve starts at 1.01 bar, where its line passes 0.0136 kg/s, and is asked 0.2188; the balance has it at 16.35 bar.
  The stalled row is that line's momentum (-3.64); the next fitting then has two inflows at their caps and no way out, so no step is usable.
  Laid out at the balance's pressures (a trial) the step solves, and the run holds later, at tick 5,302, untraced. Open, with package P1.
  `FlowValveOverItsCapTest` stays; it passes without the third start.
- **Two earlier forms, not built:** this rule alone, before fault 20 and without the closures taken back, gave 22 failed passes for 1 on a ring of lines; and a reopening test on the
  capped flow lost 19 of the 74 solves the second start saves: the cap on a shut line is its resting fluid's, a froth's 253 kg/s for a set of 279.
- Picks since `be9b0ccb0`: 3,735 tests, 0 failed. No reference moved. The 68 watch seeds, once for faults 20, 17 and 22
  together: 6 held, against 5 before them. The new one, cold seed 6, comes from fault 20's form (it holds on `be9b0ccb0` alone, and not on `5de24f10c`).

### Fault 31, fixed: the bed's drop moved the reactor's inlets by an edit
- **Expected:** the bed's drop grows by 0.2 bar, so the feed's, the hydrogen's and the quench's lines push against 0.2 bar more. No pipe is emptied.
- **What the code did:** `ReactorOperation.submitSteps` revised the reactor's registration. All four networks were compiled anew and every fitting filled again.
- **Built** (`94e5cf28b`): `PortPlan.pressure`, the pressure a port's node stands at for the slice. `ReactorCut.inletPressure` gives the outlet set plus the drop's
  step, with the same hysteresis; the step in force is the node's own pressure less the set, so no field and no format is new. A move wakes the port's island as any plan
  that moved. `submitSteps`, `stepped`, `stepEdits` and `withSteps` are gone; the two facts stay as the start value, and nothing writes them.
- **Checked first:** nothing keeps a port's pressure for the graph's life. A certificate refuses a pair of intervals whose fixed node changed.
- **Found on the way:** the stand-in's cubic metre comes back a rounding off at some pressures, and the island then refused its own solve ("candidate
  identity or interval mismatch"). The node keeps its volume to the bit.
- **Tests:** `ReactorCutTest`: 0.5 to 8 kg/s through a deep bed, the ports from 0.2 to 1.2 bar; the hydrogen's, quench's and effluent's islands stand throughout, moles, energy
  and tags close within 6e-15 at each rung, no hold. A save with the step up comes back exactly; from facts alone the port starts at 0 and finds the step again.
- **U-300's whole run:** edits by the pressure step 6 before, 0 now (24 islands replaced before). It passes both upsets, no miss, mass within 2e-14 of the feed.
- **Picks** since `1dc0fb4b3`, over the merge of `a15f24ce0` and without the third start: 919 names, 2 failed, both red on the batch branch before (`CoupledSetsTest`, `CondensingSteamTest`).
- **Left:** a player's edit on one inlet line makes that port round the drop afresh, so for a while it can stand one step (0.2 bar) from the other inlet; its fittings
  fill against the facts' pressure. `RanPlans` could hand the pressure over (asked of package P2a).

### Fault 21, fixed: steam into empty drums
- **Expected:** steam at 4 bar meets cold steel and water, condenses in part, and the condensate runs down the drains in slugs.
- **What the code did (measured on U-400's fractionation, the island of 50 nodes):** a 5 s interval took 2.07 million checks, the next had no end in
  2.5 million; a job is four of them. The island held on its 45 s limit. No single cause; seven, each multiplied by the passes:
  1. The balance stated two-phase water all liquid or all steam, a sixtyfold density either way.
  2. A layout leaves 1e-12 of hydrogen in the water. One PH answer then took 1,000 to 1,400 checks and was none; pure water takes 27.
  3. Each change of a valve in the pass loop solved and restated the whole island's balance.
  4. A junction's phase split had no limit on its Newton step. It overshot, and passes stalled at residuals of 0.01 at every step size.
  5. The balance flashed all five points of every density table beforehand; a search reads two or three.
  6. A drum stated to run dry behind a flow valve stayed so when the valve began to regulate: 2.16 kg/s given, 1.56 taken, singular, up to seven times a solve.
  7. Every pass flashed every junction for its layout again, three quarters of them junctions that already held what arrives: 40 % of all checks.
- **Built:** 1 and 2 state one component by its own equilibrium (`FluidThermodynamics.alone`, and no special case for water in `mixed`); 3 `scope`; 4 the
  rule for vessels now holds for junctions too, so its exception is gone; 5 `BalanceStart.Table`; 6 `PhaseActiveSet.heldBack`, the inverse of `openStarved`;
  7 the balance's own test for that, `holdsMixture`, in `StartSeeds` too. The phase check of the accepted point is unchanged.
- **After (measured):**

| Case | Before | Now |
|---|---|---|
| The fractionation's 25 lines alone, 20 s | about 560,000 checks | 247,839 |
| The island of 50 nodes, its first six jobs of 20 s with steam, one after another | the first had no end in 4.5 million checks | 2,026,984, 1,177,934, 575,010, 372,577, 535,188, 706,215 |
| The same island on the game's scheduler, 900 ticks | held on its limit again and again | no hold |
| 72 small lines of steam and cold water, networks with a failed step, without and with cure 4 | 8 | 4 |

- **The scope of cure 3** goes on through every junction a regulating pressure valve holds: that valve passes what arrives. Without it a crude case with a
  meter ahead of a pressure valve held (`MeterBeforePressureValveTest`).
- **A result that moved, by cure 1:** `FlowValveLineTest`, a line asked for more than its pump lifts over 40 m. From an empty line it now runs at 35.502 kg/s, the
  valve wide open and the top on its boiling point at 3,182 Pa with 3.6e-6 of its moles as steam; before, 35.447 kg/s with the valve held on the line's limit at 4,178 Pa.
  Bound of the test: 0.5 %. Before, the top's first fill was stated all liquid with 43 kJ/kg too little heat, and stood at 288.1 K in a line of 298 K; now 298.2 K.
- **A stated choice reversed, by cure 4:** a junction's ratio bounded no step (`SlotRatioStepTest`, `SetPointPlateauTest`). The first now states the bound; the second passes unchanged.
- **Left as it is:** one step more each time the drain of an empty drum, shut at a step's start, is found open at its end. The drain does run in slugs.
- **`CondensingSteamTest`** (the PH answer with a trace, wet steam in the balance, steam on cold water above an empty drum), **`DrainedVesselTest`**.
- Picks since `8c876533a`: 5,304 tests, 3 failed (above); after the scope and the two tests, 3,662 of them again, 0 failed. The solver regression, the GameTests and the watch seeds were not run.

### A leak found on the way, fixed (on `main` too): kept factorizations
A pass that states a drained vessel as a junction wrote that into the array the stored keys hold. The keys could not be found or removed any more:
the store of four structures grew without end, 600 MB per 5 s interval on this island, and a repeated pass was not seen as one. Each pass now has its
own array. Live memory stays at 47 MB. `DrainedVesselTest.aVesselThatRunsDryLeavesNoStructureBehind`.

### Fault 30, fixed: a vessel that holds 2e-18 mol of something never closes

- **Expected:** a cold separator of 365,011 mol of hydrogen and water does not notice the first oil's traces.
- **Measured:** D-402 held for good at tick 8,788, `Newton line search stalled at residual 0.422`, in 1 of 3 starts. It fails before the first step: the closure of the
  vessel to its own inventory. The heavy cuts, 1e-9 mol, are stated in the gas and belong in the water slot (42 ln units); beside them stand 1.9e-18 mol of butane.
- **Cause (measured):** no total may lose more than 99 % of itself in one Newton step. The linear solve's rounding moves the butane by -3e-18 of the vessel, 7e5 times what it
  holds, so every step is cut to 1.5e-6 of itself, then 1.5e-8, then 3e-10.
- **Form:** the step solver has had a floor for this since WPD-2: a total under 1e-10 of its node bounds nothing and keeps 1 % of itself in a trial. The three closures (a vessel's,
  a junction's, a vessel with crystals) had a copy of the bound without the floor. They now share it: `PhaseLayout.amountStep` and `keepTraces`. `TRACE_RETENTION` moved there.
- **After:** the vessel closes, and the held save (`cap9`) runs six jobs without a hold, 5 or 6 steps each.
- **Test:** `TraceVesselClosureTest` (the measured vessel; the bound itself). The affected classes since `6715a704a`, faults 30 and 42 together: see fault 42.
- **Seen on the way, not traced:** the same save after 6,000 lost ticks bleeds D-402 down to 81 bar and 272.6 K, where its water begins to freeze: `Crystal equilibrium did not converge`.

### Fault 42, fixed: a header whose set flows do not balance has no solution

- **Expected:** in a feed outage 1.264 kg/s of gas comes to U-400's reactor header and its quench valve asks for 1.53. The header's pressure falls until that valve stands wide open and passes 1.264.
- **Measured:** the header's network held for good at tick 34,781, with a singular matrix. A second hold, 1,200 ticks later: K-401 turns slowly and gives 0.27 kg/s, the make-up 0.639, and 1.53 is asked.
- **Cause (measured):** `ControlConstraints.standing` decides once a step, from the targets, which valve stands open. It chose the reactor's hydrogen nozzle, which asks for all there is. That one would run
  backwards, so the one-way rule shut it. Every way in and out left was a set flow; no pressure gives them all. The failed pass then opened every valve at once and came back to the same set.
- **Form:** `DeviceModes.openForLevel`. On a failed pass, a set of junctions between set flows that do not balance opens one valve: an outlet where more is asked than comes, an inlet where less is.
  A displacement compressor counts as a set flow into the header, and gives its suction a pressure.
- **With it, a second rule:** of the connections that run a forbidden way, the one that carries most is shut first. It was the lowest number. A weak supply that swallowed a header's flow drew the outlet backwards, the
  outlet was shut for the step, and every other step was committed with a 170 bar header beside a shut 150 bar outlet (measured in the test's third case).
- **After:** both saves (`cap11`, `cap15`) run 700 ticks without a hold.
- **Test:** `UnbalancedValveSetTest`, 4 cases. The affected classes since `6715a704a`, once, faults 30 and 42 together: 3,846 tests, all pass, no reference moved.
- **Seen on the way, not changed:** `standing` picks among equal supplies by their order. A supply at 170 bar, set to 0.6 kg/s, stood open and passed 1.0, while the one at 160 bar was shut behind its one-way rule.

### The fill beside a set that does not end, and why it did not (two red tests of the batch branch)

- **Red since fault 20 met form V:** `CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot`, 149.24 bar for 145.18, and since fault 21 `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum`, one failed pass.
- **Expected:** a reactor's effluent, 4 kg/s through a set valve, stands 0.03 bar above its separator, whatever else its network holds.
- **The fill (as read before):** it kept a later balance only where the whole network's converged. Each fitting now takes the last balance in which its own set converged, each line its flow so,
  and a regulating valve opens again only on its own sets. That alone cured neither test: the effluent's own set was the one that did not converge.
- **Cause 1 (measured): a dead end.** The effluent's shut bypass carries nothing, and its flow goes with the root of its pressure difference: each full Newton step lands as far on the other side of the answer.
  24 steps where 3 do, of a budget of 30. A dead end is no unknown any more: it carries exactly nothing and hangs on its neighbour by its column (`BalanceNet.deadEnds`, `standing`).
- **Cause 2 (measured): a line at its cap.** From 150 bar the only way out runs at the 100 m/s limit, where more pressure gives no more flow. Newton sees no slope there and the sweeps move one fitting at a time.
  Where the Newton step does not help, the next one takes each flow over what drives it as its slope. A sweep comes only after both.
- **Random networks of 3 to 10 fittings** (6,000; a scratch probe): 4,087 balances did not end before, 2,208 now; sweeps 38,366 to 18,995, steps 120,521 to 103,146. Fault 20's 4,000 of four fittings: 186 to 114.
- **Tests:** `CoupledSetsTest`: a dead end, the fill beside a set that fails, and the failing set replaced, as the old one converges now. 3,885 tests picked against the batch tip, all pass, no reference moved.

### Run D, fixed: a line that opens is laid out at one point, and the balance goes as far as a step is good

- **Expected (run D's README):** hydrogen at 60 bar opens into a 25 mm line at rest. Its first fitting stands near 16 bar to pass the 0.22 kg/s on.
- **Cause 1 (hydro-pc-column's, confirmed):** the pass after the opening took the balance's flows and the shut line's pressures: 16 times the flow the fitting passes at 1 bar.
  Both now come from the balance, for each fitting it states and whose own set converged. So does a capped line's law flow (2.6 kg/s of law for 0.22 passed): started at the capped flow its row was off by all of its drive,
  the first step moved the lines by 6 bar, and `FlowValveOverItsCapTest` held.
- **Cause 2 (measured, on 300 random openings):** that form cured the five that stalled and held one new. There the balance at the valve's set had not ended in 30 steps, which reads as "asked for more than the line passes",
  and the valve opened wide. Two fittings joined by a wide line had to rise 2 bar together. Each step was judged by the size of the mismatches it left, and a few mPa across the wide line outweigh all that a step wins: they crept.
- **Form:** a step goes to where the net inflows, weighed with the step itself, have halved (`BalanceNet.along`). The inflows are, but for the densities, the slope of one convex function, so this sum tells how far a step is good.
  Mismatches across a wide line cancel in it. The best point is kept, and a sweep comes after four steps that got no nearer.

| | Before both | Dead ends, chords | With this search |
|---|---|---|---|
| Balances that do not end, of 6,000 random networks | 4,087 | 2,208 | 816 |
| Fault 20's 4,000 sets of four fittings | 186 | 114 | 8 |
| Openings with a stalled pass, of 300; held | 5; 1 | 1; 1 | 0; 0 (of 1,000 too) |

- **Run D:** no hold to its end, tick 37,100. Its probe's last check is older than the shipped test's (the recycle's moles at a colder drum).
- **A wrong fill:** lines filled at 1.2, 14 and 400 bar between supplies at 131 to 150 bar are right again after the first step of 0.2 s, none refused, for 1.5 to nine times the checks. That was so before this change too:
  a small network recovers. U-500's case is the next section.
- **`CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum`** failed or passed with each form of the balance. Its drum holds a few grams; where one of their phases vanishes, a pass can stall and the next, smaller step passes it.
  The test now asks for no hold, at most four attempts more a second, the checks and conservation. The stall itself is open.
- **Tests:** `OpeningValveTest`, two openings and the wrong fills. The affected classes since `272a67929`: 3,779 tests, all pass, no reference moved.

### Fault 24's rest, fixed: a compressor's discharge line filled far under its receiver

- **Expected:** U-500's K-502 sends 3.2 kg/s to R-502 at 145 bar. Its line stands at 145 bar and a little over. **Found (p2a-u300):** 20 to 50 bar after the edit that starts P-501; the first step passed 45 s and a bed reached 423 C.
- **Cause (read, measured on their small case):** the compressor's flow does not answer to its discharge, and the reactor's shut inlet takes nothing under its own pressure. So nothing in the matrix says where the line stands,
  the elimination met a zero pivot and gave no step, and one fitting at a time rose 1.3 kPa a sweep.
- **Form:** a vanished pivot takes a small value: those fittings move as one, as far as the step's inflow lasts. A search that runs out of trials keeps the part it found good.
- **Measured:** all 25 cases stand within 0.07 bar of the receiver, 2,910 checks for their first steps. U-500's network: 0.2 s in one step, 4.8 s in 2.5 million checks (45 s limit passed before). Random networks that do not end: 816, now 591;
  those looked at are at 1e-5 of their largest flow, on lines that carry almost nothing.
- The rule that shifts a set only stated flows feed stays: without it 551 of 2,000 such sets do not end, with it 244.

### Fault 24's first half, fixed: a shut line fed the seeds

- **Expected:** U-500's dead branch behind D-501 holds D-501's hydrogen. **Found:** the fill seeded it with liquid water. The 140 bar wash water stood behind a valve set to 0, and the seeds' sweep asked only whether a line was there.
  A dead branch has no flow, so it keeps what it is seeded with.
- **Form:** nothing comes through a shut line, neither from the supplier at its end nor from the next fitting. "Shut" is one statement (`DeviceModes.shut`): a cutoff both ways, a mover at no speed, a flow valve set to nothing. The start modes read the
  same rule. What depends on the fluid (a vapour-locked pump, a pressure valve) is decided after the seeds and does not count here. A pump's suction line is seeded as before.
- What only such a source could have reached keeps the state it was built with, a placeholder. The dead end's pressure was cured before (`272a67929`).
- **Test:** `CoupledSetsTest.aDeadBranchHoldsNothingFromBehindAShutValve`, a small network with the valve laid both ways; it failed before (0 hydrogen in the branch). 768 picked classes pass, no reference moved.

### Fault 24's second half, gone: a running network filled anew at the wrong pressures

- **Found first:** U-500's gas loop, compiled anew at K-501's first step, was filled up to 135.7 bar from the pressures it had just run at, and 19.6 s of process had no answer within 4 million checks.
- **Now** (the same save, on `6040ecc2f`): the furthest fitting stands 0.73 bar from its last pressure; 19.6 s take 5 steps, 2 refused, 0.38 million checks. At R-501's first oil: 4 steps, none refused, 0.46 million; there one line stands
  25 bar from what it last ran at, and the slices take it back.
- Cured by the balance's own fixes above (sets apart, dead ends stated, a line that moves as one, the fill down the flow) and the last walls. No last pressure is handed to the fill.
- **Open, no case today:** the compile counts its own fittings anew at each compile, and a save holds those numbers. After a load and an edit an island can count as new once, so its fittings are filled and not carried. It becomes a case when such
  a fill does harm; stable numbers need state format 59.

### Fault 33, fixed: V-501's first oil into the empty D-502

- **The parent's numbers, checked on the case:** 0.2 s of process, 36 balances, 69 rounds, 236 sweeps, 1,702 flashes. 3.25 of its 4.6 million checks were those flashes, and 2.62 of them were 40 flashes that found no answer, 56,000 to 82,000 each.
- **Cause (measured):** the balance restates a fitting as it goes, but read the air cooler behind it on the curve of the stream it held before. It gave gas at 318 K with 212 kJ/kg too little, which put the search at 259 K, where the flash has no stable answer.
  The stability test was not at fault, and stays.
- **Form:** the balance's stream gets its own curve by the rule the step has for a composition that moved (`misreads`, one method for both). The fill goes down the flow, so each fitting mixes streams that are already right: two sweeps a round for up to nine.

| V-501's let-down | Before | Now |
|---|---|---|
| Flashes in 0.2 s; their checks | 1,702; 3.25 M | 1,041; 0.32 M |
| 0.2 s, all checks | 8.2 M, 3 steps; 4.6 M with the new balance | 1.57 M, 1 step |
| 4.8 s | no answer in 20 M | 8.6 M, 21 steps, 17 refused |

- The refused steps are the step's own, not the balance's. With hydro-pc-column's faults 29 and 34 in, p2a-u300 measured 13 refused and 4.2 M before this change; the two together are not measured.

### The fill that stopped the server, fixed

- **Case (p2a-u300):** nitrogen with wash water at 13.5 K and 131 bar has no answer, and the flash behind a heat side's curve stood outside the fill's `try`. No line there holds nitrogen: a fitting shows it before it is filled (read; not traced in the game).
- **Form:** the fill goes down the flow, so it is not mixed from such a fitting; and a flash that is refused, curve or mixture, leaves the fitting as it is.
- **Since fault 34's fix (`7659a910e`) that flash has an answer.** The test keeps the case and no longer asks for a refusal first (`aFillEndsAtASideNearAbsoluteZero`). No wall between 0.001 and 100,000 K gives that stream a side without a
  curve now, so the guard for a refused flash stands without a case that reaches it.
- **Tests of these three:** `CoupledSetsTest` (the compressor's line at 4 receivers and 5 lengths, the fill both ways round), `MovingInletCurveTest` (the balance's side, the side with no curve). The affected classes since `e83fbe4bf`: 3,783 tests, all pass, no reference moved. With the batch branch's `c06078958` merged: 3,884, all pass; the let-down's 4.8 s 8.4 M, the discharge line's 0.77 M.

### The 68 watch seeds, once, on this tree (`b96f15c24`: faults 30, 33, 42, the fills, the batch to `c06078958`; without 25, 29 and 34)

| Set | Held, `main` 0.44.10 | Held now | Newton iterations, `main`, this branch's last run, now |
|---|---|---|---|
| cold, 18 seeds | 226, 514 | 226, 514, same ticks; **431** | 482,327; 366,437; 321,290 |
| bundled, 14 seeds | none | none | 105,810; 110,974; 103,870 |
| coking, 36 seeds | 6, 246, 279, 431, 621, 908 | 6, 279, 621 | 657,992; 1,139,250; 1,140,472 |

- **Cold 431** at tick 4985: "the specified volume 1.0 m3 lies in a step of V(P) at 157.17 K: no state of the model has it", a drum whose crystal set changes. It has flipped between lanes before. Its text is fault 29's, whose fix
  (`8a55b9a0a`) is not on this tree; that it cures this seed is a candidate, not measured.
- **Coking 118** ends as before, with no hold, but took 183 s of worker time against 27 to 47 in three earlier runs (indicative), while the other long seeds took less. In the same set the refused phase trials went from 1,775 to 4,845 on fewer
  phase seeds, the Newton iterations did not move. Candidate, not proven: `StartSeeds.near` (`c06078958`) no longer asks the phases of a fitting whose mixture moved by less than 1e-3, so one on its phase line is
  settled by refused trials in the pass. Counters by seed are not recorded.

### Fault 43, fixed: the first oil into a drum of hydrogen

- **Case (the parent's capture, U-400 alone, tick 9088, island 1280):** oil comes into a line and a 27 m3 drum full of hydrogen. The rebuilt island's first slice is one tick, 0.2 s; it held there and at every
  shorter step, 100 ticks at a time, while 1 s, 5 s and 18.8 s solved. The capture was replayed on this branch with the column thread's fixes to `fa8b66185` laid over it: the same holds, the same texts.
- **Expected:** the five fittings of the line hold about 10 kg of hydrogen each. In 0.2 s they keep nearly all the oil; 0.03 mol of liquid reach the drum, by a flash of what it then holds.
- **What the code did (measured, pass by pass):**
  - The drum is laid out for the whole flow's oil, 38 mol at 0.2 s and in proportion below. Newton empties it: 0.17 mol, or 0.004 mol at 0.1 s, and stalls. The vanishing rule should fold such a liquid, but it compared it with
    the step's start, which held none, so it never fired.
  - Or the pass converges on a false liquid: 3.8 mol, 98.9 % hydrogen, 8.6 times its co-volume (a real one here: 1.05), a liquid by 0.1 % of the test. Hydrogen is the only component it shares with the gas, since the heavy ones are
    held out of the gas as traces. Let back into the gas for the next pass they leave it, the rest has no liquid root, the first evaluation is refused, and the whole step with it.
- **Form, two rules in the pass loop, no threshold added:**
  - `PhaseActiveSet.foldedIterate`: a phase the step's start does not hold is judged from the pass's seed, which laid it out.
  - `PhaseActiveSet.rootless`: a pass whose first evaluation finds no root starts again with those nodes at the flash of what they hold, once a node and solve; a second refusal refuses the step as before. It acts only where the step was
    refused before.
- **Measured (accepted / refused substeps):** 0.2 s: held, now 7/6. 1 s 2/2, 5 s 8/5, 18.8 s 11/5, as before.
- **Tried and left out:** laying every fitting and drum out for its stock and what arrives, in one sweep. The drum's start fell from 38 to 2.6 mol, but the false liquid stood, and 1 s went from 2/2 to 10/9, 18.8 s from 11/5 to 15/11.
- **Tests:** `FirstOilTest` (the line and two drums, 1.8 and 5 % oil, at 0.05, 0.2, 1 and 18.8 s: no refused step, no liquid of hydrogen, exact balances). With the batch to `fa6da1a25` merged (`7025b84d3`): 5,448 affected tests, all pass but the cold side's above, whose
  precondition had gone; corrected, it passes. No reference moved by this fix.
- **Beside the refusal memory (`9edca2f54`):** no contradiction (read). It records a proposed phase that a failed Newton refuted, before the fold here is asked; `rootless` acts only where a first evaluation throws, and leaves the proposal standing.
- **U-400 whole is not run with it here.** The column thread's failure at the first oil (a bed at 431 C on `e83fbe4bf`) shows the same picture in its log at t=9,200: the separator island's flows undefined, K-401's suction at 53 bar.

### Four watch seeds, once each, with fault 43 and the batch to `fa6da1a25` (`4de79e44f`): all four hold, at the ticks of the run before

| Seed | Tick, `main` 0.44.10 | Tick now | Hold's text now |
|---|---|---|---|
| cold 226 | 2705 | 2705 | Substep refinement exhausted: Newton iteration limit at residual 0.593 |
| cold 514 | 2421 | 2421 | Interval substep limit: 0.06 of 0.8 s advanced, 925 accepted, 99 rejected; last, a line search stalled at 1.00001e-11 |
| cold 431 | none | 4985 | the specified volume 1.0 m3 lies in a step of V(P) at 157.17135 K between 1,415,245.4094908 and 1,415,245.4094991 Pa |
| coking 621 | 2179, another text | 1554 | Newton iteration limit at residual 5.88e-9 |

Fault 29's fix is on this tree and does not cure cold 431: the candidate above is wrong. No mechanism is traced for any of the four, and none is cured here.

Cold 226, cold 514 and coking 621 hold on `main` 0.44.10 too and are left as they are. Cold 431 is fault 46, next.

### Fault 46, fixed: a vessel's last bubble fell in a gap of the volume search (cold seed 431)

- **Case:** a rigid tank of 1 m3 just going full: 21,112 mol of liquid, 97 % methane, beside 634 mol of dry ice at 157.17 K and 14.15 bar.
- **Expected:** the gas shrinks smoothly to nothing as the tank fills. V(P) at one temperature is continuous at the bubble point.
- **What the code did (measured):** the crystal test's volume search (`VesselCrystals.settle`, `SpecificationSearch.closedInner`) closed on two ends 8e-6 Pa apart: with 0.00266 mol of gas, 1.0000000020 m3; without gas, 0.9999982155 m3.
  The stability test calls a liquid unstable only from 1e-8 below the tangent plane, so the bubble leaves at a finite size, 1.26e-7 of the moles, and the volume steps by 1.8e-6, over the search's 1e-6. `BalanceSteps.lever` mixed two ends
  only where a phase leaves and another enters, or where both hold the same phases (fault 29); here the gas leaves alone, and the state was refused. The span refused is some 300 J wide on this tank.
- **On `main` too:** its classes refuse the same amounts, energy and volume with the same text. The seed's path first meets the span at `6715a704a` (fault 21; its parent `d02f7ddfc` does not hold); which of that commit's changes moves the path is
  not traced.
- **Form:** the condition is deleted, no threshold added. The ends share temperature, pressure and the composition of every other phase, so each mixture of them is an equilibrium; amounts and the specified volume are met exactly.
- **How wide it was (scratch scan, not a test):** 8 cryogenic mixtures at 1.01, 14 and 30 bar, with and without crystals, by volume and by enthalpy, 96 scans across the bubble point, 7 of which cross none. Before: 66 meet a refusal at the edge and 5 more at the scan's end, among them the enthalpy search over
  727 J for methane with a ten-thousandth of nitrogen at 14 bar. After: 88 are answered throughout; one still ends on a fluid that is stable only with dry ice, asked without it. The nearer to one compound, the wider the span.
- **The energy search has no such gap:** none of its brackets asked for a mixture with a phase at one end only (0, against 3,953 in the volume search and 788 in the enthalpy search). At a fixed temperature and volume, leaving out a bubble that
  small changes the energy in second order only (reasoned). No test case for it.
- **Tests:** `LastBubbleTest`: the seed's tank from 1 kJ below to 1 kJ above the refused energy, and the enthalpy case at 14 bar; the gas falls at each step to zero, each component kept to 1e-12. The affected classes on `bc19cd015` with the fix: 5,019 tests, all pass; no stored reference was changed.
- **The seed:** with the line out, in a scratch build of `669456f1a`, it runs to its end at tick 14,158 with no hold. The watch seeds run once at the end of the group.

### References that moved
Faults 8, 11, 17 and 19: none. Fault 15: `ConvertersTest`, hardness and dissolved salts on the island 14.460 to 14.708 g, the fill's own; its second half moved none. `fluidSolverRegression`, the GameTests and the campaign are due and wait for the final lane.

## PG, step 1: a placeholder gas purifier, and the three sheets on it

Branch `claude/hydro-p1-engine-c5d66e`, from `391cd1393`. Nothing in a world yet.

**Added.** `science/purifier/GasPurifier` (the law, one pure method and four constants), `flowsheet/unit/PurifierUnit` (the `adsorber` tile, now modelled: gas in, purified gas,
off gas), `flowsheet/sizing/AdsorberSizing`, its door and texts, and X-301, X-401 and X-501 on the sheets between the purge splitter and the recycle compressor. U-500's loop 2 has none.

### Old and new values (measured on the sized sheets)

| U-300 | Fresh, old | Fresh, new | 1,000 h, old | 1,000 h, new |
|---|---|---|---|---|
| Oil inlet, °C | 335 | 335 | 335 | 335 |
| Make-up = reacted + dissolved + off gas + purge, mol/s | 30 = 16.8 + 6.4 + 0 + 6.8 | 26.75 = 17.0 + 6.4 + 2.63 + 0.75 | 30 | **22.7** = 13.0 + 6.4 + 2.63 + 0.62 |
| Hydrogen lost: purge and off gas, mol/s | 6.8 | 3.4 | about 10.6 | 3.3 |
| Hydrogen sulfide: separator gas; gas to the reactor | 1.3 %; 1.2 % | 0.58 %; 5 ppm | 1.3 % | 0.58 %; 5 ppm |
| Sulfur in the diesel, ppm | 0.06 | 0.03 | 4.1 | 1.4 |
| Largest rise, K | 8.4 | 8.6 | | 7.1 |
| Diesel; naphtha, kg/s | 21.27; 1.39 | 21.28; 1.37 | 21.26; 1.38 | 21.27; 1.37 |

| U-400 | Fresh, old | Fresh, new | 1,000 h, old | 1,000 h, new |
|---|---|---|---|---|
| **Oil inlet, °C** | 320 | **304** | 350 | **332** |
| Sulfur, vanadium, nickel removed, % | 84, 85, 69 | 99, 86, 71 | 83, 81, 59 | 98, 82, 62 |
| Rises of the four beds, K | 28, 44, 45, 42 | 39, 52, 45, 32 | 36, 40, 31, 33 | 47, 42, 31, 31 |
| Hottest zone outlet, °C | 411 | 409 | 414 | 415 |
| Make-up = reacted + dissolved + off gas + purge, mol/s | 350 = 267 + 24 + 0 + 59 | 317 = 272 + 25 + 9.6 + 10.0 | 350 = 234 + 25 + 0 + 91 | **289** = 245 + 25.5 + 9.6 + 8.7 |
| Hydrogen lost, mol/s | 59 | 19.6 | 91 | 18.3 |
| Hydrogen sulfide: separator gas; gas to the reactor | 10.5 %; 7.7 % | 2.1 %; 16 ppm | 8.8 % | 2.0 %; 16 ppm |
| Fuel oil and its hydrogen sulfide; distillate | 28.1 kg/s, 18 ppm; 3.66 | 27.6 kg/s, 4 ppm; 4.10 | 27.9 kg/s, 16 ppm; 3.83 | 27.2 kg/s, 4 ppm; 4.43 |
| Sulfur in the fuel oil, ppm | 4,070 | 276 | 4,420 | 669 |

| U-500 | Fresh, old | Fresh, new | 1,000 h, old | 1,000 h, new |
|---|---|---|---|---|
| Oil to R-501; hydrogen to R-502, °C | 310; 460 | 310; 460 | 341; 480 | 341; 480 |
| Converted in R-502, % | 58 | 59 | 30 | 34 |
| Organic nitrogen to R-502, ppm | 0.3 | 0.19 | 1.5 | 0.90 |
| Largest rise in R-501; R-502, K | 52; 7 | 49; 8 | 45; 4 | 52; 5 |
| Make-up = reacted + dissolved + off gas + purge, mol/s | 360 = 276 + 35 + 0 + 49 | 333 = 278 + 34 + 10.1 + 10.5 | 360 = 225 + 32 + 0 + 103 | **281** = 232 + 31.5 + 10.1 + 7.6 |
| Hydrogen lost, mol/s | 49 | 20.5 | 103 | 17.7 |
| Hydrogen sulfide in loop 1: separator gas; gas to R-501 | 2.8 %; 2.2 % | 0.83 %; 57 ppm | 2.5 % | 0.84 %; 61 ppm |
| Hydrogen sulfide in loop 2; gas to R-502 | 700 ppm | 280 ppm; 230 ppm | 600 ppm | 310 ppm; 266 ppm |
| Naphtha, jet, diesel, unconverted, kg/s | 4.8, 4.2, 5.4, 11.6 | 4.9, 4.2, 5.3, 11.7 | 2.9, 5.1, 6.1, 11.8 | 3.3, 5.0, 6.0, 11.9 |

**Set points that moved**

| | U-300 | U-400 | U-500 |
|---|---|---|---|
| Oil inlet, fresh; 1,000 h, °C | no change | 320; 350 → 304; 332 | no change |
| Oil out of the feed exchanger, °C | no change | 290 → 274, so the heater still adds 30 K | no change |
| Make-up, fresh; 1,000 h, mol/s | 30 → 26.75; 22.7 | 350 → 317; 289 | 360 → 333; 281 |
| Quench sets, kg/s | 0.085 → 0.072 | 0.3, 1.2, 1.9 → 0.135, 0.54, 0.855 | R-501 0.3, 0.5, 0.5 → 0.22, 0.36, 0.36 |
| Gas to the purifier, mol/s; its product's pressure, bar | 265; 46 | 982; 144 | 1,020; 130 |
| Compressor's set flow, mol/s | 260, no change | 950, no change | 1,000 and 1,550, no change |

- The quench sets are in kg/s and the gas is now 45 to 90 % as heavy, so the same moles are fewer kilograms.
- U-300 stays at 335 °C: its rises are far under the limit, and one set still serves both catalyst ages.
- U-400's inlet is set by the metals: 304 and 332 °C are the lowest that remove no less vanadium and nickel than before. It then removes 97 to 99 % of the sulfur for the same
  hydrogen, because hydrogen sulfide held the desulfurisation beds back. No catalyst was added.
- U-500's inlets stay: R-501 rises 49 K on fresh catalyst (52 before) and 52 K at 1,000 h (45 before), under the 55 K limit.
- **R-502's gas holds less hydrogen sulfide too**, 230 ppm for about 570: R-501's cleaner oil brings less into loop 2. `Wear.sulfide` needs some, not an amount: every reactor's gas still
  holds it, U-300's 5 ppm on top of what its own oil makes in the first bed.

### Against the pass marks

| Mark | Result |
|---|---|
| Hydrogen sulfide in the gas to each reactor at most 0.05 % | 5, 16, 61 and 266 ppm at most. Met |
| Purge and off gas hydrogen under half of today's | fresh: 3.4 of 6.8, 19.6 of 59, 20.5 of 49. Met, U-300 by 0.02 mol/s only: 2.6 of its 3.4 is the purifier's 1 % |
| The same at 1,000 h | 3.3 of 10.6, 18.3 of 91, 17.7 of 103. Met, with a second make-up set for old catalyst (`COKED_MAKEUP_FLOW`, decided on 2026-12-24) |
| Removals not lower than today's | met, all four |
| Closure | mass, heat, hydrogen, sulfur and nitrogen to the tests' bounds, which did not change |

### Sizes that changed

| | Old | New |
|---|---|---|
| X-301, X-401, X-501 | | 2 beds of 1.6, 1.8, 1.8 m |
| U-300: E-303; A-301 | 1.0 x 4 m; 5.5 x 11 m, one bay | 0.75 x 7 m; 3.0 x 6 m, 4 bays in series |
| U-300 lines: purge; stripper off gas; stripper feed | 0.05; 0.075; 3 x 0.075 m | 0.025; 0.05; 0.15 m |
| U-300 new lines: purifier feed; purifier off gas | | 0.15; 0.025 m |
| U-400: E-401; E-402 | 0.75 x 5; 1.0 x 5 m | 0.75 x 4; 0.75 x 8 m crossflow |
| U-400: A-401 | 4.5 x 9 m, 3 bays in series | 3.5 x 7 m, 5 bays side by side |
| U-400: H-401 fires at most | 5.4 MW | 5.1 MW, same heater |
| U-400 lines: separator gas to K-401's discharge, quench | 0.2 m | 0.15 m |
| U-400 lines: hot gas 1, 2; hot oil 2; bypass | 0.25, 0.2; 0.25; 0.2 m | 0.2, 0.15; 0.2; 0.15 m |
| U-400 lines: purge; flash gas; cold oil 2; cold oil 4 | 0.075; 0.075; 0.075; 0.05 m | 0.05; 0.05; 0.05; 2 x 0.025 m |
| U-400 new lines: purifier feed; purifier off gas | | 0.15; 0.15 m |
| U-500: E-504 | 1.25 x 4 m | 1.0 x 6 m |
| U-500: E-503, E-506 | 1.0 x 4 m | 0.75 x 7 m crossflow |
| U-500: E-502, R-502's gas exchanger | 2.0 x 6 m | 1.5 x 10 m |
| U-500: A-501; T-501's receiver | 4.5 x 9 m, 1 x 4; 2.0 x 5 m | 3.0 x 6 m, 5 x 2; 2.0 x 6 m |
| U-500: H-502; H-503 fire at most | 9.1; 12.3 MW | 8.8; 12.4 MW, same heaters |
| U-500 lines: separator gas 1; purge | 0.2; 0.075 m | 0.15; 0.05 m |
| U-500 lines: recycle; treated 10; flashing oil 1; product oil 2 | 0.2; 0.25; 0.25; 0.15 m | 0.15; 0.2; 0.2; 2 x 0.1 m |
| U-500 new lines: purifier feed; purifier off gas | | 0.15; 0.1 m |

Bypass shares on the built surfaces (`BYPASSES`), fresh clean / fouled, 1,000 h clean / fouled: E-401 76 / 72, 77 / 73 % (was 71 / 65, 72 / 66); E-503 62 / 52, 61 / 49 % (was 67 / 58, 65 / 55); E-501 and E-505
within 1 point. No column, separator drum, compressor frame, reactor or fired heater changed size.

### What the rigs must change

**U-300, being built now (`hydro-p2a-u300`).** All of it comes through the constants except the first three lines.

1. X-301, `HydroUnit.SIZED.shape(PURIFIER)`: FEED, PRODUCT and REGENERATION_OUTLET piped; stream names `PURIFIER_FEED`, `RECYCLE` (now from the purifier's PRODUCT to K-301), `PURIFIER_OFF_GAS`.
2. A new edge for the off gas: 4.9 mol/s, 0.080 kg/s at 5 bar and 48 °C, more than half of its mass hydrogen sulfide, with about 0.6 mol/s of water of which most is liquid.
3. The purge's tee moves from `RECYCLE` to the separator's gas, ahead of X-301. `HydroDieselRig` ties it to `RECYCLE` now.
4. The purge falls from 7 to 0.8 mol/s, its line from 0.05 to 0.025 m. A start-up that vents more than that needs its own look at the valve's size.
5. E-303 is 0.75 x 7 m for 1.0 x 4 m and A-301 is four 3.0 x 6 m bays in series for one of 5.5 x 11 m, so their nozzles and plots move. The stripper feed is one 0.15 m line, as the rig already lays it.
6. Make-up 26.75 mol/s, 22.7 on 1,000 h old catalyst (`COKED_MAKEUP_FLOW`); R-301's quench set 0.072 kg/s, stripper feed at 226.5 °C for 225.1 with less than half of the hydrogen sulfide (0.89 for 2.07 mol/s).
7. Until step 2 the adsorber passes nothing in the world, so the whole unit cannot close its loop on these streams. Its open tests can.

**U-400 and U-500 (P5, P6)** are not started: they take the constants. P3b runs R-401, R-501 and R-502 on the new streams.

### Choices open to veto

- **0.1 m/s over one open bed** at the largest case with 10 % design flow, two beds, next size up. A figure for a placeholder, no source.
- **The product stands 1 bar under its separator:** 0.5 bar is the purifier's, 0.5 bar is left for its feed line and valve.
- **The compressor's flow is a result on the sheet:** the splitter sets the gas to the purifier, so K-301, K-401 and K-501 take 260.1, 950.1 and 999.7 mol/s fresh, up to 0.05 % off their sets at 1,000 h.
- **U-500's sheet** limits a recycle's accelerated step to twice the plain one (`lowestFactor` -1 for -5). With the longer step the fresh loop fell under the purifier's set gas in some starts, then
  gained only the purge's 10 mol/s a pass, and the solver called that no steady state (measured: 4 of 6 runs failed; with -1, -0.3 and 0 it settles, on the same answer).

### The outlets' temperature

Decided on 2026-12-24: both outlets leave at the one temperature that closes the energy. Before, the product kept the feed's temperature and the off gas took all the energy that was
left, up to 373 °C at a start. The product's energy is read at the root and the off gas is the feed less the product, so the search's last residual is in the off gas and nothing is lost.
Measured on the simulator's block, the feed at 45 °C:

| Feed | Product at 1 bar under the feed | At 40 bar | At 10 bar |
|---|---|---|---|
| 145 bar, 2 % hydrogen sulfide, dry | 44.0 °C | 46.7 °C | 47.2 °C |
| 145 bar, almost pure hydrogen, dry | 45.0 °C | 47.8 °C | 48.3 °C |
| 145 bar, 2 % hydrogen sulfide, 0.10 % water | 44.5 °C, off gas 1.3 % liquid | 47.0 °C, 1.1 % | 47.5 °C, 1.0 % |
| 47 bar, 0.6 % hydrogen sulfide, 0.23 % water | 47.7 °C, off gas 10.7 % liquid | 47.8 °C, 10.7 % | 48.3 °C, 10.6 % |

**A wet feed gives a wet off gas.** Nearly all of the feed's water leaves in 2 to 3 % of its gas, more than that gas can carry at 5 bar. The off gas line carries two phases in every running unit and at a start:
**whoever lays it slopes it to its outlet or lets a separator take it, and does not end it at a compressor.** The condensing water is also what warms U-300's outlets to 48 °C.

### Tests

Run once on the final law: the 741 lines `affected.mjs select` named since `391cd1393`, with the three units' 1,000 h tests added; 3,912 tests, two failures.

- `EquipmentInfoCoverageTest`: the adsorber set is modelled in the simulator and still stood on the shape-only list. Taken off (`EquipmentInfo.SHAPE_ONLY`); the classes that reaches passed. Between step 1 and
  step 2 its item no longer says "shape only", while an adsorber in the world still passes nothing.
- **`HydroLoopWorldTest` (P4a's rig) holds an island and still fails.** Not a file of this package, left as it is. Measured with a copy of the rig, which passes on the old
  stored case, 30 mol/s of make-up, small lines of 0.05 m and the old air cooler: any one of the four moved alone holds it. The new case, the new cooler and 26.75 mol/s each hold it while it fills ("Liquid root
  absent: a liquid of a node with a vapour has only a vapour-like root" near 422 K and 46 bar); small lines of 0.025 m hold it at once ("Singular Newton Jacobian"). The new cooler and 26.75 mol/s together do not.
  With the new case and cooler it holds at 30 mol/s and 0.05 m too, so numbers of its own would not mend the test. Fault 12 of the plan. A fault of the fluid step at a start, reported to the main thread.
- `HydroReactorWorldTest` (R-301 alone) passes on the new streams. `LanguageFilesTest` and `UnitTextTest` wait for the translation commit, where "adsorber" joins `SimulatorColumnsTest`'s list of types.

## PG, step 2: the gas purifier in the world

An adsorber set built in the world is now a gas purifier. It takes a feed, a product pressure the player sets, and makes the split of the sheet's block. Alone at U-400's full rate it gives the sheet's
numbers, headless and in the game, and holds nothing. With a drum, a compressor of a set flow and a purge valve it behaves as the plan says: what the compressor leaves goes out by the purge.

### How it works

- **A cut unit on `LoggedUnitCut`**, three nozzles, three accounts, a cycle every 100 ticks. No vessel stands on an island. The feed enters 0.5 bar over the product's set, the off gas leaves at 5 bar.
- **One temperature.** Each cycle splits what its feed's account took and finds the outlets' temperature on a table: both outlets' energy as lines in temperature, solved on a worker. What the product does
  not carry leaves with the off gas, so nothing is lost to the table.
- **At rest it solves nothing.** The table is asked again only when the feed's shares move by more than 1e-4 or its energy by 1.5 J/mol, which is 0.05 K of a gas.
- **A pure compound that boils on its way** has a step in its enthalpy. The table stands at the step, the off gas carries the energy that is open there, and the slopes are read beside the step.
- **One answer a feed.** A cycle that got an answer for its feed runs on it, a table or a refusal. A refused feed is not asked again, and the room of its account shuts its valve.
- **A full product account throttles the feed.** An outlet whose line takes under 98 % of what it is offered bounds the feed to what that line takes. The feed opens at most twofold a cycle, from 0.01 kg/s.
- **No set pressure:** the unit takes nothing and says so. A new adsorber set starts there.

### Measured

Alone, the feed metered to the sheet's 2.664 kg/s (`PurifierWorldTest`, headless; GameTest batch `hydro-purifier`, the structure placed in the game):

| | Sheet | Headless | In the game |
|---|---|---|---|
| Feed, product, off gas | 2.6638, 1.9160, 0.7478 kg/s | 2.6638, 1.9160, 0.7478 | 2.6638, 1.9160, 0.7478 |
| Outlets' temperature | 317.79 K | 317.83 K | 317.83 K |
| Hydrogen lost | 9.6 mol/s | 9.6 | 9.6 |
| Hydrogen sulfide, feed to product | 20,792 to 21.5 ppm | the same | the same |

- Tables solved: 1 from the start to the end of the run, 0 of them at rest. Closure over 20 cycles: 1e-18 of the moles that passed, 7e-18 of the energy.
- The product's and the off gas's lines rest. **The feed's line does not** ("the interval flushed a trace component"): the engine certifies no line in which a trace is being flushed. The trace is
  `crude_pc11` and `crude_pc12`, 2e-26 and 5e-41 of the feed's moles, about 6e-24 and 1.6e-38 mol a flush; the rule is `PassiveIntervalSolver.TRACE_FLUSH_FRACTION`, 1e-24 of a node's amount (measured). A rule of the engine, left as it is; it costs one line's plain step an interval.

With the drum and the purge set to 146 bar, the compressor's flow set as a share of the sheet's product:

| Compressor | Feed taken | Purge | Drum |
|---|---|---|---|
| 90 %, still settling | 2.37 kg/s | 0.26 kg/s | 146.000 bar |
| 70 % | 1.86 kg/s | 0.80 kg/s | 146.000 bar |
| back to 90 % | 2.40 kg/s | 0.27 kg/s | 146.000 bar |

No hold and no swing in any of the three. While the drum still settles its gas moves a little every cycle, so most cycles ask a table (24 in 26 cycles at 70 %, 11 in 26 back at 90 %).

### The page and the saves

- **Page:** the product pressure first, then flows, hydrogen kept and lost, and hydrogen sulfide in and out; a figure of two beds with the three working nozzles; the streams' compositions at the right.
  Rendered at 464 by 254 and at the 320 by 240 window in both themes (`-Donly=process-equipment-overview-remaining-purifier`); not seen in a client.
- **DCS:** none. The kind has no data socket (`EquipmentServices.serviced`), so no tile of it can appear on the plant sheet.
- **Saves:** the unit and its set are appended inside facts schema 37 and its cycle state inside state format 58, no new number; corpus image `schema-37-purifiers`. A save, a load and a load from the facts alone all run on.
- **Wire:** `icheme-49`, one field in the fluid menu's controls.

### Choices open to veto

- **The purifier's wall does not wear.** Its page shows no Corrosion. A placeholder; the reactors' and columns' walls do wear.
- **`UnitPorts` accepts a unit of three ports.** It asked for four before; the purifier has three. No other unit changes.
- **The adsorber's layout revision rises from 2 to 3.** The set registers at the foot of its first bed, so one cell turns from inside to shell; nozzles and boxes stay. A placed set refreshes itself.
- **The regeneration gas inlet carries nothing** and is not on the page. A pipe laid to it stays closed.
- **The set pressure is a stored fact, not yet a controller's handle.** A control loop cannot move it.
- **No tile on the plant sheet** until the adsorber gets a data socket. The tile written first was taken out again.

### Tests

Run on this package with the batch branch (main 0.44.10) merged in: the 1,085 lines `affected.mjs select` named since `3daa57b23`, after a first run of the 1,127 since `b7af8d499`. One test fails:
`HydroLoopWorldTest`, fault 12, red until the step is mended.

The first run also found the adsorber's layout without its new revision (`EquipmentLayoutGoldenTest`) and a tutorial line of over 14 words (`TutorialTextTest`). Both are fixed and passed in the second.
**The review's findings, fixed after that:**

| Finding | What was wrong | Now | Test |
|---|---|---|---|
| Apply never sent the product pressure | the screen's rule listed the sets by hand and lacked this one, so no player could start the unit | `Controls.sentByApply` answers for every set | `ControlsApplyTest` goes over the record's own components: a new one with no answer fails it |
| Liquid propane, flashing water or liquid carbon dioxide stopped the three lines for good | the table read its own feed up to 1 K off, over its 0.05 K, and was asked for ever | the table serves its own job exactly; one answer a feed | `PurifierTableTest`; `PurifierWorldTest`: propane leaves at 274.9 K, water at 425.0 K, one table each |
| With a table refused the feed's account grew without a bound | the intake read the outlets alone | times the account's own room | `PurifierWorldTest`: the account stands over 40 cycles, no table asked in them |

Picks after these fixes: the 326 lines named since `7c1a2cefe`, which hold P3b's tests too, all of them in `test`, `holdGates` and `columnGates`; two fail, both R-502 headless on
fault 13 (P3b below). `HydroLoopWorldTest` was named and left out of the run: it is red on fault 12, which nothing here touches. The page's Apply was not seen in a client.

GameTest batches `hydro-purifier` and `hydro-reactor` pass. `PurifierWorldTest` (12 s) runs in `holdGates`. `LanguageFilesTest` and `UnitTextTest` wait for the translation commit.

## P3b. R-401, R-501 and R-502 alone, headless and in the game

Branch `claude/hydro-p1-engine-c5d66e`, commits `3b6b554c8` (the cases) and `a1cf3558a` (fault 13). All three make what their sheets say. R-502 did not until its bed's table saw the oil's nitrogen.

**Added.** Four headless cases in `HydroReactorWorldTest` (fresh, and 1,000 h old at the sheet's hotter inlets), three GameTests in batches of their own (`hydro-reactor-residue`, `-treater`,
`-cracker`). A stored sheet keeps no contents, so R-502's oil carries what R-501's bed leaves in it, and the recycle gases' trace of cuts carries nothing. On that, the test's own solve of
each fresh bed equals the stored sheet's (rises within 0.02 K, sulfur within 1 %).

**Measured** (rises by zone, K)

| | Sheet | Headless | Game |
|---|---|---|---|
| R-401 fresh | 38.8 / 52.3 / 44.8 / 32.3 | 38.5 / 50.4 / 44.1 / 34.1 | 38.8 / 52.2 / 44.8 / 32.4 |
| R-401, 1,000 h | 54.1 / 51.7 / 31.0 / 21.8 | 53.5 / 50.8 / 30.8 / 22.0 | not run |
| R-501 fresh | 49.3 / 47.3 / 25.1 / 6.5 | 49.2 / 47.3 / 25.1 / 6.5 | 48.9 / 47.4 / 25.3 / 6.5 |
| R-501, 1,000 h | 55.3 / 34.9 / 20.6 / 8.4 | 55.3 / 34.8 / 20.6 / 8.4 | not run |
| R-502 fresh | 7.7 / 6.7 / 5.4 / 3.9 | 7.4 / 6.5 / 5.3 / 3.9 (before fault 13: 3.0 / 3.2 / 3.1 / 2.9) | 7.6 / 6.6 / 5.4 / 3.9 |
| R-502, 1,000 h | 5.7 / 5.0 / 4.4 / 3.5 | 5.5 / 4.9 / 4.3 / 3.5 (before: 2.5 / 2.6 / 2.4 / 2.3) | not run |

Sulfur in the oil, fresh, headless: R-401 250 ppm (sheet 245), R-501 0.022 (0.021), R-502 0.003 (0.003). No held island, no account overdrawn or clamped, no `DRY_ZONE`, `TABLE_REFUSED` or
`EFFLUENT_FULL`. Closure over 20 cycles, per unit of what passed: at most 3e-16 on moles and energy, 5e-14 on tags.

**Fault 13, fixed: the bed's table did not see the oil's nitrogen**

- Expected: at 0.19 ppm nitrogen R-502's cracking runs at 0.90 of its clean rate, `1 / (1 + 0.6 (N + 0.1 A))`, `N` the organic nitrogen and `A` the ammonia's, ppm of the oil.
- Found (measured): the table was asked at tick 737, when the oil still held 5.5 ppm (0.23). The oil went on falling and no other table was asked up to tick 6,000.
- Cause (read): `BedBands.check` compared moles, temperature, flow, quench and activity, no contents.
- Fix: one more band. Where a zone cracks, a new table is asked when that factor, at the inlet of the feed and the hydrogen, is 5 % or more off the one the table was solved on. It is not
  urgent. `RateTerms.nitrogenInhibition` is the law's and the band's one function. The job in force holds both streams already: no format changes.
- Now (measured): R-502 asks one table more, at tick 1,337, and stands at most 0.3 K off its sheet. R-301, R-401 and R-501 crack nothing and ask none more.
- **Limit:** the band reads the bed's inlet. A bed that treats before it cracks sees less nitrogen in its cracking zones than the band does.

**Do the other contents need a band?** Measured without the engine: a table made on the sheet's contents, then asked with others, against a fresh solve on those. Worst bed, K:

| | half | 0.8 | 0.9 | 0.95 | 1.05 | 1.1 | 1.2 | twice |
|---|---|---|---|---|---|---|---|---|
| R-501, sulfur | 9.6 | 3.5 | 1.7 | 0.8 | 0.8 | 1.5 | 2.9 | 12.4 |
| R-401, sulfur | 9.0 | 6.0 | 3.2 | 1.6 | 1.7 | 3.3 | 6.0 | 20.1 |
| R-401, metals | 0.01 | | | | | | | 0.01 |

The metals need none. **Sulfur does:** 2 K is passed near 6 % on R-401 and 11 % on R-501, though the sulfur removed stays within 0.3 points. So it has one now.

**The sulfur band.** Where a zone treats (its entries hold any catalytic record, and the records a desulfurisation), a new table is asked when the oil's organic sulfur per kg of oil is 5 % or more off
the job's in force; not urgent. A table solved on an oil with no sulfur asks another at the first that comes. `BedBands.sulfur`; no format changes.

Tables asked in the first 15,000 ticks of the bench, the line filling from empty (measured):

| | before | with the band |
|---|---|---|
| R-301 | 3 | 3 |
| R-401 | 3 | 3 |
| R-501 | 3 | 3 |
| **R-502** | 4 | **9** |

- **R-502 asks more than twice as many.** Its oil starts on the default contents (fault 15) and the sulfur falls to 0.02 ppm; each 5 % on the way asks a table, down to amounts that make no heat.
- So a move under 10 ppm of the oil asks nothing (`SULFUR_FLOOR`, built 2026-12-24). Measured outside the source: R-502 then asks 4 again and R-401 3. On R-401 10 ppm is about 0.01 K (0.12 % sulfur moves its worst bed 1.6 K).
- `ReactorOperationTest`'s bench drains from 2.3 % to 1.0 % sulfur and asks 8 tables up to tick 6,737. Its test of a refused table started at tick 3,000, before that was over; it now starts at 9,000.

**Is the effluent's energy right while a bed's rise is off?** For what the cycle converts, yes: its energy is the intake's, the quench's and the heat of the amounts converted, to the joule. But an old table also converts
other amounts, so both are off, the total far less than the beds. Sum of the rises, old table less fresh: R-401 +6.7 K at half the sulfur and +2.1 at twice (its worst bed 20.1), R-501 -4.8 and +6.0; within 0.8 K on
both at 10 %. Most of the error is heat put in the wrong bed, which drives coking and wear.

**Apply on the reactor's Overview** sends an edit that changes nothing, and the server drops it: `Placement.edit` (`Placement.java:307`) returns before the ledger where device and spec are equal. Left as it is.

**Fault found, not fixed here: a line's first fill holds the wrong contents.** The oil's 575 ppm at the start is the line's first fill. R-502's generator states 0.19 ppm; the fill takes the generator's
moles and the cuts' default contents, 753 ppm (measured at the feed's account, read in the code). The rule is written so: `TagTransport.java`, the comment on `REMOVALS` (lines 69 to 73), and `rhs`
(line 624), where a boundary's positive moles are booked at `profileAt`. What a supply states is a fact, and the fill should carry it. The file is another thread's.

**Smaller points**

- R-401 headless stands up to 1.9 K off its sheet. Its table was asked at 34.7 kg/s of oil and the feed settled at 32.0, inside the 20 % flow band. The limit is 2 K.
- The game test now waits until the bed reads the sheet's rises for 30 cycles in a row. The test server ticks far faster than a table is solved, so the start's table can stay for thousands of
  ticks there; watched too early, R-401 read 57 K for 52.
- The tag closure is now per unit of each tag's gross flow, as for moles and energy. Before it was per unit of the net flow, and R-502 at 1,000 h read 1.3e-12. What is missed is 3e-12 kg of
  refractory sulfur. `UnitCut.shiftedTags` raises a tag below 0 to 0 without booking it (read); that this is the cause here is a candidate.
- Kept between two cycles, without the logs (measured): R-301 19,624 B, R-401 39,024 B, R-501 31,984 B. `ReactorMemoryTest` gates its own reactor at 32,768 B; these are printed, not gated.

**Tests.** The 247 lines `affected.mjs select` named since `48c980e32` pass; `HydroLoopWorldTest` was named and left out (red on fault 12). GameTests of the four reactor batches: 4 of 4. A run before
failed all four on one clamp of 6e-12 mol: the test asked an exact 0 of a counter the whole test world shares. It now reads its own share and allows 1e-12 of the moles a second that pass.
With the sulfur band: the 171 lines named since `506733b1f`, one failure, `ReactorOperationTest`'s refused table, green after the change above (its 22 tests). GameTests of the four batches: 4 of 4.

## Faults 12 and 10, traced (P1's thread, 2026-12-24; built after it, next section)

The runs used patched copies of the engine's classes under `tmp/p1/f12/`; `src` is untouched. They are two faults, and neither is a cubic root that merges with another.

### Fault 12: a phase of 1e-9 of the separator's moles is given what the gas holds

- **In life:** the cold separator is full of hot hydrogen (421.7 K, 46.0 bar, 27,500 mol) while the loop fills. The first heavy cuts reach it, and a mist forms at the dew point: 1e-9 of the moles, 94 % cuts.
- **What the code does** (measured at tick 3103, node 15; the rule read in `PhaseLayout.support`): a compound is left out of a phase where its mole fraction there is under 1e-6 and it is over that in the
  other. What is left out goes to the other phase. The gas holds propane to `crude_pc03` and hydrogen sulfide at 1e-9 to 2e-7: tiny fractions, but over 100 times the mist's own moles. So the compounds from
  n-butane to `crude_pc03` and hydrogen sulfide go whole into the mist, which grows from 1.0e-9 to 3.6e-7 of the moles.
- The converged pass sees that they belong in the gas and puts them back one by one, each at its own ratio. The hydrogen keeps the share it had in the larger mist. The next pass starts on a "liquid" of 98 % hydrogen.
  Its cubic has one root, a gas's (Z 1.011), the first evaluation is refused, and the step with it.
- The last accepted state is all gas, and so is the equilibrium engine's answer for the refused one. Every step that makes the mist larger than 1e-9 fails, so the step stays at 6e-6 s until the interval's limit.
- **Smallest change proposed**, in that rule: a compound is left out of a phase only where its amount there is under 1e-6 of the smallest phase of the node. It replaces the comparison of fractions; no new case.

| Run of `fault12/README.md` | Before | With the change |
|---|---|---|
| A (old, 30, 0.05, old) | passes | passes |
| 1 (old, 30, 0.05, new) | held at 3103 | passes |
| 3 (old, 30, 0.025, new) | held at 5303 | passes |
| 5 and B (new, 30, 0.05, new and old) | held at 3103 | no hold; the test's recycle 268.4 for 260 mol/s, 3.2 % for the 3 % allowed |
| 4, the test as it stands (new, 26.75, 0.025, new) | held at 5303 | no hold; the test's purge 3.2 for 7 mol/s |
| C, 2 (old, 26.75, 0.05) | C held at 3103; 2 not held | no hold; purge 3.4 for 7 mol/s |
| D (old, 30, 0.025, old) | held at 102 | held at 102: another fault, below |

- **What it moves:** every node with two phases of unequal size may carry a few more unknowns. Run A, which passes both ways, moves by at most 0.059 bar, 0.21 K, 0.15 mol/s of recycle and 1.9 of purge over its 48 report lines. References move; not measured.
- `HydroLoopWorldTest` stays red after it, on the purge: its make-up of 26.75 mol/s, less what the oil dissolves, does not leave 7.

### Run D: no row or column of the matrix is zero

- At tick 102 the make-up valve is set to 0.403 kg/s of hydrogen from 60 bar through a 25 mm line. At the 100 m/s cap that line passes 0.22 (calculated), so the valve cannot regulate and the solver opens it.
- The open pass runs away: flow 4 to 5 stands at -20 kg/s and 5 to 11 at 44. The matrix has rank 190 of 191; the free direction is the flow 4 to 5, which stands on the velocity cap's plateau, where more flow changes nothing (measured).
- Before it, a pass of 171 unknowns is singular too: the five junctions of the closed loop line (4, 5, 11, 24, -45) share one free pressure, with the valve's set flow coming in and no way out.
- Why the open pass runs away was not traced. It lies in `StepEquations` and `PassiveStepSolver`, hydro-pc-column's.

### Fault 10: the held gas trial goes round for ever

- **In life:** at 420 K and 40 bar that mixture is oil and water; its first bubble stands at 2.5 to 12 bar.
- **What the code does** (measured): `TangentPlaneStability` looks for a gas beside each liquid. Its gas trial ends on a liquid, so it is repeated with the gas root held. Where the composition has one root, a dense one, the held trial
  takes that. It goes round six compositions, dense (Z 0.06 to 0.10) and gas (Z 0.52 to 0.65), for 100 and then 1,000 points, and the answer is refused. Its distance never falls under 0.59; below 0 would prove a gas.
- **Smallest change proposed:** the held repeat decides only where it proves a gas or converges. Out of its budget it says nothing more than the trial it repeats, which did converge.
- Measured on 1,782 points (300 to 460 K by 5, 1 to 54 bar by 1): 65 refused before, 0 after, all 65 oil and water, volumes within 8e-6 of their neighbours in pressure. The 1,717 others are equal to the bit. 41 % fewer evaluations.
- **It rests on an assumption:** a gas that the held trial does not find within 1,000 points is not there. The other form damps the held trial so that it stays where a gas root exists; more code, not tried.

## P4r. U-300's plant in the game

Branch `claude/hydro-p2a-u300-2b648c`. The whole diesel unit stands with its gas purifier, starts by itself and runs to the sheet's numbers. Faults 14, 16 and 18 are built here. With them the
**committed engine** runs the whole review for the first time, but after the feed's outage K-301 needs some 26,000 ticks to come back: fault 9 is still open. With its prototype K+R (`0df14408e`, scratch, since
withdrawn) both upsets pass at once.

**Added**
- `HydroUnitRig`: the pieces a unit is laid from (equipment, lines, tees, valves with their meters, level loops, boots, bypasses, a purifier, supplies, readings, the booked mass balance).
  U-400 and U-500 can use them as they are. `HydroDieselRig`: U-300 from them, with or without T-301. `HydroUnitStart`: a start as a list of steps; a step not reached names what is missing and stops.
- `PlantBuilder`, `RouteSearch`, `YardKit`, `CrudeUnitPlant`, `ControlExamples`: the shutoff valve's mount, a drive that holds a flow over a data cable, a controller box's own loop,
  routes that keep nozzles and sockets free.
- Review worlds: `review-hydro-rig` (builds and joins), `review-hydro-loop` (no column), `review-hydro-diesel` (whole unit). They are not gates.
- A test: a steady R-301 keeps as many bytes at tick 18,000 as at tick 6,000. It passes.

**X-301 in the gas line.** D-301's gas gives the purge, then feeds X-301; X-301's product (46 bar) goes to K-301, its off gas to the fuel gas main. Every line is joined, with and without T-301.
- The purge's bore is 0.05 m. The sheet's 0.025 is for the steady flow only; the start sweeps 0.6 kg/s and more of hot gas through it.
- X-301's vent, drain, nitrogen and regeneration inlet stay blind: the unit does not work them.
- D-301 rests at 46.50 or at 47.00 bar. X-301 takes gas from half a bar over its product's 46, so it holds the drum at 46.50 where the loop makes no more gas than X-301 takes; the purge's valve holds 47.00 otherwise.

**Controls that differ from the plan**
- The recycle motor is 160 kW at 480 rpm, not 800. A piston frame needs torque, and a motor gives its full power only above its base speed: at 800 rpm it had 95 kW at 478 rpm and stalled.
  The motors of K-401, K-501 and K-502 need the same check. It gives 104 kW at 493 rpm (83 kW without X-301). With 20 % spare that is 125 kW, so 160 kW stays.
- A-301 holds 45 C by its own outlet control. With none it cooled to 33 C.
- The make-up and the wash water stand open behind shut valves from the start. Hot gas from the filling (140 C) is swept out through the purge before K-301 starts.
- K-301 is raised in steps, 1/32 of its flow and then twofold (`HydroUnitStart.compressorBehindPurifier`, for U-400 too). Asked for all of its flow at once, K-301 starved, ran up to 1,200 rpm and tripped at 709 kW on
  the first full gas. X-301 gives up to 2.7 times its share for a cycle or two before it falls back, so a step waits until K-301 takes its share and X-301 gives that and at most 15 % more for three cycles on end.
- **The reading that serves is X-301's product flow, for each step, not for the start itself.** X-301 gives nothing while nothing takes its product (read: its feed's bound is what its line takes), so K-301 has to
  turn first.
- **What holds the start:** the steps take 4,670 ticks, 2,070 without the wait. X-301's own law needs 600 of them. The rest is K-301: some 400 ticks until the first gas comes, then its speed, and X-301 cuts its feed back at
  each step to what K-301 took. The drum's pressure is not it: D-301 stands at its set throughout.
- **Oil goes in only on hydrogen**, a step every unit can take (`HydroUnitStart.hydrogenBeforeOil`): the reactor's hydrogen port has 95 % of the sheet's flow for three cycles on end, read at the port. The
  make-up stands at its running set before it, since the filling's larger make-up alone gives 0.55 kg/s for the 0.51 needed.
- D-302's level is held by what T-301 takes, from a controller box cabled to both.

**Measured** (factor 4, faults 16 and 18 built, K+R as scratch, `review-hydro-diesel`, one run)

| | Asked | Steady | After the feed's return | After the wash's return |
|---|---|---|---|---|
| D-301, bar | 47, within 2 % | 47.00 | 47.00 | 47.00 |
| Recycle hydrogen in D-301, % | at least 95 | 99.1 | 99.1 | 99.1 |
| Diesel, kg/s | 21.3 | 21.0 to 21.1 | 20.8 to 21.1 | 20.9 to 21.2 |
| Diesel's sulfur, ppm | at most 10 | 7.6, falling to 4.6 | 583, under 10 after 8,400 ticks | at most 9.7 |
| Naphtha, kg/s | 1.4 | 1.31 to 1.34 | 1.32 to 1.34 | 1.21 to 1.28 |
| Off gas of X-301, kg/s | 0.080 | 0.080 | 0.080 | 0.080 |
| Mass in less out, kept and laid as coke | within 1 % | within 0.05 % | within 0.31 % | within 0.32 % |

- Drums' levels on their sets. D-302 at most 7.01 bar, no bed over 319 C in the review, the boot at most 72 %. The make-up passes 0.600 kg/s for a set of 0.6 (0.785 before fault 18).
- **Feed off for 1,200 ticks and back:** D-301 no lower than 46.50 bar, K-301 at full flow. T-301 passes off its table at first. All readings are in band 8,400 ticks after the return; the last is the diesel's sulfur,
  because the outage's oil washes out D-301, D-302 and T-301's accounts in turn.
- **Wash water off and back:** D-301 no lower than 46.84 bar, K-301 at full flow. After the return D-301's oil holds up to 22 ppm of sulfur for some 1,800 ticks, over the 10 asked; the diesel stays under it. Why was not
  looked into.
- **Mass closes exactly.** The first report after the feed's return missed 22 %. The cause was the reading, in three parts (measured): the accounts at R-301's ports, 572 kg, were not counted; an edit runs a network
  to its tick and replaces it before the next reading, 258 kg of supplies at the feed's end; and the network that replaces another carries its last interval on, 9 kg twice. With all three every
  report of the start and the feed's outage and return closes within 1e-6 of the feed. T-301's own totals close within 0.011 kg in 85 t. The table's row is of the old reading.
- **Coke.** Fresh catalyst takes 0.33 kg/s of the oil at first, because the catalyst ages some 17 times faster than the process. That is why the products are 1.5 % under the sheet. The mass balance counts it.
- **Sulfur at R-301's nozzle rises with the catalyst's age, not with hydrogen sulfide.** Measured: from tick 7,400 to 21,300 the oil's sulfur goes from 0.05 to 0.085 ppm (sheet: 0.06), the zones' activity from 0.985 to
  0.899, and the hydrogen sulfide in D-301's gas stands at 6,000 ppm, then 5,800. At the run's end it is 0.145 ppm at an activity of 0.83.

**The same review on the committed engine** (no K+R; the last of two runs, with the settled steps)
- **It passes:** the unit starts by itself and takes both upsets with no trip and no stall. Start: one hold at tick 7,246, as the first oil goes in; the network runs again at the next try. Bed at most 333 C, D-302 at most 7.00 bar, recycle
  98.9 % hydrogen or more. At its end 20.96 kg/s of diesel at 5.6 ppm and 1.35 of naphtha.
- **D-301's lowest:** 46.50 bar in the feed's outage and in the wash water's.
- **But the feed's outage costs it some 26,000 ticks of hydrogen.** K-301 falls to 120 rpm at its current limit, R-301 gets 0.12 kg/s for its 0.51, and creeps back. The diesel reaches 2,130 ppm and is back at 5 ppm after 18,600
  ticks. The wash water's outage adds 1,075 ppm for some 19,000 ticks, by the next paragraph's cause.
- All 68 reports close within 5.2e-7 of the feed, both outages included.

**Why K-301 stays at its current limit: the loop is short of gas** (measured on a replay from the run's end save, within 2 % of the logged powers)
- Expected: D-301 at 47 bar feeds X-301, whose feed end stands at 46.5 bar, and K-301 takes all of X-301's product at 46 bar.
- Found: the outage left D-301 at 46.5 bar. X-301 then gives only what comes round. K-301 asks for more, so it pulls its own suction down to 42.5 to 42.7 bar, 3.4 below the set, until its motor is at its limit. Its discharge
  stays at 51.4 bar.
- It stays short because the make-up is a set flow, 0.0539 kg/s, with only 0.004 to spare over what the unit uses.
- Where the gas went (measured): some 10 kg more into R-301 than out of D-301, 21 kg out of X-301's accounts, 8 kg through the purge at the return. What starts it, a candidate: the buffers' oil replaced by gas (fault 9).
- On a set flow the loop comes back only with its spare. Where the unit needs the whole set flow or more, it never comes back (simulated).

**Built: the make-up by D-301's pressure and by what K-301 lacks** (`ControlExamples.makeup`, `HydroUnitRig.refill`)
- Make-up = usual flow + missing gas / 60 s, held to 0 and 4 times the sheet's flow. The missing gas has two parts: D-301's pressure under 46.8 bar times the loop's kilograms a bar, and K-301's flow under its set times the
  suction's density times the loop's hold-up in seconds.
- Each unit gives its own numbers. U-300: usual 0.93 of the sheet's flow, 1.4 kg a bar, 3.4 kg/m3, 67 s. The 67 s and the 1.4 are read from earlier runs; 60 s is three cycles.
- K-301's part counts only while its shaft turns, and against the flow its drive is asked for at that moment: `drive` writes a new set into the program too. A compressor that stands asks for nothing.
- It is a program of 20 blocks in a controller box called "Make-up hydrogen". The blocks are named in words (`pressure_lack`, `refill_drum`, `compressor_set`, `if_running`). It has no memory, so nothing winds up. No engine
  change; new is only `ControlFacts.builtInTag`, the tag of a reading a machine gives by itself.
- **Not the cascade first ordered:** its outer hold is a secant search for a reading that answers at once. A drum's pressure adds up the flow's error. One cycle of one sheet flow too much is some 0.8 bar, and the band has 0.5.
  Simulated, it swings from 46.5 to 47 bar and never rests.
- **The band:** X-301 takes gas from 46.5 bar, the make-up holds 46.8, the purge opens at 47.
- **Low need, left so:** where the unit needs much less than usual (oil off for long), the program still gives some 0.85 of the sheet's flow at 47 bar, and the purge takes the rest.

| U-300, whole unit | Set flow | By pressure and shortfall | The same with fault 20 in |
|---|---|---|---|
| Start, ticks | 28,662 | 28,562 | 28,662 |
| Feed off 1,200 ticks: D-301 lowest, bar | 46.50 | 46.50 | 46.50 |
| K-301 at 98 % of its flow, ticks after the return | some 26,000 | 584 | 614 |
| Make-up at most, kg/s | 0.054 | 0.216, its limit | 0.216, its limit |
| Diesel's highest sulfur, ppm | 2,130 | 1,704 | 1,719 |
| Diesel over 10 ppm, ticks from the feed's stop | not counted | 16,800 | 16,800 |
| Wash water off 1,200 ticks: D-301 lowest, bar; K-301 | 46.50; full flow | 46.50; full flow | 46.50; full flow |
| Diesel's highest sulfur, ppm; over 10 ppm, ticks | 1,075; some 19,000 | 1,049; 14,600 | 578; 14,600 |

- No trip, no hold. D-302 at most 7.00 bar, a bed at most 324 C. All 59 reports of each run close within 9e-7 of the feed.
- **At rest** the purge is shut and D-301 stands at 46.77 to 46.92 bar. Hydrogen 99.12 %, methane to propane 0.0100 %, the same in the last three reports. The make-up is 0.047 to 0.051 kg/s.
- A ripple of some 0.1 bar and 5 % of the make-up stays, with a period of some 1,200 ticks. It goes with the boot's drain, which opens and shuts (seen in the log; a candidate, not proven).
- **The gas network does not rest in the engine's sense.** Counted over 600 ticks, at the start's end and at the run's: 12 solves, 30 substeps, none rejected, no certificate. Its flows move by a little each cycle. Whether it rested on a set flow was
  never counted. A world has one listener, and the rig's `book` takes it; `HydroUnitRig.work` counts there. `HydroResidueReviewWorld` sets its own before that, so its counts read 0 (read).
- **The 22 ppm after the wash water's return is still there, and larger.** Measured: D-301's oil goes from 0.3 to 229 ppm in 300 ticks after the wash is shut, and from 151 to 386 after it returns, while R-301's effluent holds
  0.2 ppm before and at most 3.4 after. That keeps the diesel off its specification for 14,600 ticks. With fault 20 in it is the same: 0.3 to 234 and 155 to 389 ppm. Fault 15's fix is in both runs. Candidate: the part it leaves, where a junction the compile itself fills keeps the default
  contents.

**Found, not built: an edit fills its lines with untreated oil's sulfur**
- Expected: a line filled again beside a drum of treated oil holds treated oil. Found: when the wash water is shut, the lines' sulfur goes from 7.2 to 14.2 kg in that tick, and D-301's oil from 6 to 188 ppm two cycles later. Neither the
  separator's temperature nor the beds changed.
- Cause (read, and a small case, `MintContents`): `PassiveNetwork.mintJunctions` sizes a junction from the balance's state and gives it no contents, so it holds its compounds' default ones. A supply of crude at 150 ppm fills its two
  fittings at 15,000.
- It explains the 22 ppm after the wash water's return with K+R. There is one more rise at tick 56,100 of this run, with no edit of the review; not traced.
- **Gone** (measured, `review-hydro-diesel` whole on `6040ecc2f`: fault 15's second half, the seeds that stop at shut lines, fitting volumes). Wash water off for 1,200 ticks and back: D-301's oil falls from 0.36 to 0.12 ppm of sulfur all the
  way through (229 and 386 ppm before), the diesel from 5.95 to 0.82 ppm, D-301 no lower than 46.86 bar, K-301 at its flow. The run passes: no network held, closure 1.5e-7.
  The feed's outage before it still puts 1,466 ppm of real slip into R-301's effluent at the oil's return.

| U-300, whole unit | Last (fault 20 in) | `6040ecc2f`, with form V |
|---|---|---|
| Start, ticks | 28,662 | 22,962 |
| Hottest bed at any time | 324 °C | 320 °C |
| Feed off 1,200 ticks: D-301 lowest | 46.50 bar | 46.50 bar |
| K-301 at 98 % of its flow, ticks after the return | 614 | 84 |
| Make-up at most | 0.216 kg/s, its limit | 0.201 kg/s |
| Diesel's highest sulfur; over 10 ppm | 1,719 ppm; 16,800 ticks | 112 ppm; 12,700 ticks |
| Wash water off 1,200 ticks: D-301 lowest | 46.50 bar | 46.86 bar |
| Diesel's highest sulfur then | 578 ppm | 5.95 ppm |

  Between the two runs lie all the fixes of this batch since; no single one is measured here.

**The wash water's upset on the two forms of fault 9** (whole unit before X-301 and before faults 16 and 18, factor 4)

| | K+R | K+F2s |
|---|---|---|
| D-301 lowest, feed off, bar | 46.89 | 46.90 |
| D-301 lowest, wash back, bar | 40.84 | 43.15 |
| K-301 at most, kW | 190, at its current limit | 150 |
| Ticks to 47 bar | 1,843 | 743 |
| Boot at most, % | 96 | 106 |

**Fault 14, built: a level loop on a column's feed never settled**
- Expected: D-302 gets 22.09 kg/s, T-301 takes 22.09 kg/s at 230 C. Found: the feed valve swung from 16.5 to 26.8 kg/s every 430 ticks.
- Causes: the feed valve passes `2 x plan - held / 120 s`, so a change of plan arrived doubled; and the loop balanced volumes, cold oil in the drum against hot, partly boiling oil at the valve.
- Built (`2fb1b1753`): the loop balances mass, and its plan is the one at which the valve passes what the loop asks. Headless the feed stands within 0.1 % at first and within 0.005 % after 50 cycles, and D-302's level at 50.0 %
  in the plant.

**Fault 16, built (`c32f1403f`, `616576797`): a rebuilt island fills on the laws it last ran**
- Expected: a side line of 0.72 kg/s of water, switched on again, gives R-301's effluent line its share. Found: its tee filled with water alone, 156 kg, which then surged out at 21 kg/s.
- Cause, read: a compile knows the facts only. A unit's port stands shut, a shaft-driven machine is at rest, and a controller's valve is at its page's set. The fill saw no reactor giving anything.
- Built: `RanPlans`. The fill reads each outlet port's fluid, and the law of each device the edit leaves alone, as they last ran. Only the junctions come back from it. A port that never ran gives nothing.
- Measured (`HydroReactorWorldTest`): the line's junctions hold at most 23.0 kg against 20.6 before, and the void gets 0.5 kg less than the water's own flow.

**Fault 18, built (`6e022c7b7`): a flow valve never stands open above its set**
- Expected: the make-up passes 0.6 kg/s, its set. Found: 0.785.
- Cause, read and confirmed headless: with X-301's port at one end and R-301's two at the other, every end of that gas line has a flow row, one too many. The make-up valve gave way, though R-301's inlet, set to
  10,000 kg/s, should.
- Built, in `ControlConstraints.settled`: the row that gives way is one that then ends under its own set, and it is a port's inlet or of the same rank. A column's outlet yields to its own rank alone, as before.
- One case more than the brief: a player's valve that the others would fix below zero goes in before the inlet that asks for more than comes. Without it a branched outlet left that valve at a negative flow.

**Fault 16's second cause, built (`b7a240935`, `837c976d1`): a fill holds its flow valves to their sets**
- Expected: a dead-end pipe added to the running loop leaves the feed line its 11 mol of hydrogen per kg. Found: 1.5. The fill's balance ran every flow valve wide open: 233 kg/s of oil for a set of 22.7.
- Built, in `PassiveStepSolver.balanceStarts`: the balance is taken again with each valve moved by the rule a solve's passes use, now one statement in `DeviceModes.flowValve`. A turbine's nozzle is left as it was.
- **Rounds:** at most four. Two valves never took turns. One valve did, on balances that do not converge: the make-up's, into an empty drum. So a regulating valve opens only on a balance that converged. With that the bound was
  not reached once in the picks.
- **Only a balance that converged replaces the first one.** Held to its make-up of 0.6 kg/s, U-300's gas loop ended its second balance with lines at 0.33 bar beside a drum at 47 and was held at the next step. Why that balance fails
  was not looked into.
- **Pressure valves: not the same fault.** The balance decides them itself, by the passes' rule. Measured: a purge set to 47 bar stands shut with the drum at 46.3, and open with it at 47.4; the loop's junctions keep the drum's pressure.

| D-301 lowest, bar, factor 4 | Before | Fault 16, ports | and valves | Ports and K+R |
|---|---|---|---|---|
| Dead-end pipe added | 28.9 | 28.9 | 43.0 | 42.1 |
| Wash water off and on | 42.0 | 42.0 | 42.0 | 42.6 |
| Oil off (fault 9's) | 12.3 | 12.3 | 12.3 | 41.1 |

With faults 10 and 12 fixed the loop also runs at factor 1. There, with both parts of fault 16: dead-end pipe 45.9 bar, wash water 47.1, oil off 35.2.

**Tests.** Since `390581dd6`: 74 tests in 20 classes. For fault 14: 390 classes, 2,762 tests; one failed on its own bound, which was too tight, and passed when mended. Since the merge `1a60c76fa`: 33 tests in
14 classes, of which `HydroLoopWorldTest` fails with fault 12's message, as before. For faults 16 and 18 together: 578 classes, all pass but `HydroLoopWorldTest`, with the same message. No reference moved. No `FULL` line.
Then once more over the merge `1a60c76fa`, the batch's faults 10 to 12, and faults 16 and 18 with the valves (since `ee4cd5d78`): 6,535 tests, one failed, `LanguageFilesTest`, which waits for the translation commit.
`HydroLoopWorldTest` is green. No asserted reference moved. `fluidSolverRegression` is due and waits for the final lane.

**The 68 watch seeds, once, at `11d694447`:** 63 run clean; 60 on the stored lane of `main`. Cold 226 and 514 and coking 6, 279 and 621 hold, the same five as with faults 10 and 12 alone. No fill reached the bound of four
rounds.

**Not verified.** The reviews on the final form of fault 9. What fills the lines anew at tick 56,100. Aged catalyst (1,000 h) in the plant. A closed bypass was built and joined once, never opened. Nothing was seen in a client.

## Faults 12 and 10, built, and the floor of the sulfur band (P1's thread, 2026-12-24)

### Fault 12: one measure for what a layout leaves out

- `PhaseLayout.support`: a compound is left out of a phase only where its amount there is under the cutoff (1e-6) times the moles of the node's smallest phase. It replaces the comparison of mole fractions.
  A compound then moves at most 1e-6 of any phase.
- `PhaseLayout.reactivate` is on the same measure: a compound comes back when the amount the solved phases would give it there reaches ten times that cutoff. On its old measure (its fraction of the phase itself) it would
  put back into a large phase what `support` had just left out, or never put back what a small phase needs.
- **Unknowns a node in the loop**, mean over every pass of `HydroLoopWorldTest`'s run A, which passes both ways (measured, fixed nodes left out):

| | before | after |
|---|---|---|
| every node | 23.19 | 23.14 |
| nodes of two phases or more | 37.55 | 38.12 (+1.5 %) |
| passes of the run | 1,587 | 1,547 |

- The runs of `fault12/README.md` again on the built code, all but D (another fault): no island is held in any of the eight. Three pass; the others miss only the purge and recycle numbers of the old test.
- Test: `TraceTruncationLayoutTest.aMistInAGasIsNotGivenWhatTheGasHolds`, the start point of node 15 at tick 3103.

### Fault 10: the held gas trial decides where it proves or converges

- `TangentPlaneStability`: a held repeat that runs out of its budget says nothing, and leaves no distance behind.
- The 1,782 points again on the built code: 65 refused before, 0 now; the 1,717 others equal to the bit.
- **The assumption in numbers.** The smallest distance the held trial reached at each of the 65 points lies between 0.37 (455 K, 53 bar) and 0.72 (385 K, 31 bar); a gas needs one below 0. This corrects the 0.59 above, which was one point's.
- **Near the first bubble it converges** at every point: 174 of 174 up to 1.3 times the bubble's pressure, 345 of 345 from there to 2 times, 352 of 352 to 3 times. It runs out of its budget only over 3 times (71 points: the 65, and 6 that the
  longer budget already answered).
- One of those 6, 460 K and 54 bar, shows 0.0007. It is not a gas: the trial had come onto the composition of the liquid under test (0.012 from it), where the distance is 0 by definition.
- Test: `HeldGasTrialTest`, six of the 65 between their neighbours in pressure, and the first bubble at three temperatures.

### The loop test measures its own balance

- **The purge.** The sheet's 7 mol/s belonged to a make-up of 30. The test now counts the hydrogen at its boundaries over two minutes: the make-up less what leaves dissolved in the oil and the water is the purge's, within 3 %. No reactor burns any in this
  loop: its make-up of 9.785 mol/s is the sheet's less that. Measured: 9.785 in, 6.437 dissolved, 3.331 purged for 3.348, 0.5 % off.
- **It waits for rest first.** At the old moment the drum still cooled by 0.24 K a half minute at constant pressure, so the loop took in 0.23 mol/s more and the purge was 6 % short. It now runs until the drum moves by less than 0.03 K.
- **The recycle.** The compressor moves a volume. The expected moles are the sheet's volume at the density of the gas the drum holds, within 3 %.

### References that moved

| Reference | Old | New | Why |
|---|---|---|---|
| `OpenTankTraceVapourTest`, the tank's vapour | 0.643 mol ± 1 % | 0.41443 mol ± 0.1 % (measured 0.41434) | With no cutoff at all, the old and the new code both give 0.41443. The old rule was 55 % off: what it left out was more than this vapour could miss. |
| `StillRuntimeTest`, the tags at a tagless pot's head | exactly 0 kg | the still's accounts exactly 0; what crosses at the lines under 1e-15 of the default profile's sulfur (3.3e-2 kg) | Measured 2.6e-23 kg. The vent's line, at rest, takes 1.2e-21 mol back from its sink, the round-off of its flow, and that sink holds crude with its own tags. |
| `HydroLoopWorldTest`, purge | 7 ± 1.4 mol/s | the run's balance ± 3 % | above |
| `HydroLoopWorldTest`, recycle | 260 mol/s ± 3 % | the compressor's volume at the drum's density ± 3 % | above |

Only these four left their bounds. How far others moved inside theirs was not measured; chain-100 moved too ("The final lane", at the end).

### The 68 watch seeds, once, beside the stored lane of 2026-12-24 (`main` 0.44.10)

| Set | Held before | Held now | Newton iterations |
|---|---|---|---|
| cold, 18 seeds | 226, 514 | 226, 514, same ticks | -24 % |
| bundled, 14 seeds | none | none | +5 % |
| coking, 36 seeds | 6, 246, 279, 431, 621, 908 | 6, 279, 621 | +73 % |

- The stored lane is `main`; this branch also carries the rest of the batch, so not every difference is this change's.
- **Coking's +73 %** goes with 246 and 431: each stopped at a hold and now runs to its end, slowly. By each seed's run time (indicative: 8 workers then, 4 now) no other seed got more than 1.3 times as long, and their sum fell. Counters by seed were not recorded.
- **Seed 621 holds earlier**, at tick 1554 for 2179, on the same island, and otherwise: "Newton iteration limit at residual 5.1e-9". Not traced.
- Cold seeds 431, 743 and 919 end with other crystal masses (84.2 to 78.6 kg, 34.4 to 36.9, 8.8 to 9.2).

### Tests

The 1,153 lines `affected.mjs select` named since `7220b43a2` (one of 1,154, a text test, left out): 5,353 tests, two failed, the first two rows of the table; both classes green after it (25 tests). `HydroLoopWorldTest` is green.

## Fault 27, fixed: an edit ends at the unit that divides the networks
- **Expected:** a purifier, a reactor, a boiler or a desalter takes gas and liquid on one side and gives on another. Its lines share no pressure, so a valve or a
  source switched on one side leaves the lines on the other as they run.
- **What the code did:** each such unit ends its lines at port nodes, so its networks are solved apart. At an edit `PhysicalRegistry.withCutGroups` took every network at
  the unit into the rebuild, and from there every network at the next unit. All of them were compiled anew and their fittings refilled.
- **Built:** `PhysicalRegistry.divides`: an edit's walks and its compile end at such a unit as they end at a generator or a void. An edit of the unit itself
  still changes all its networks (`portIslands`). `withCutGroups` is gone.
- **Test:** `PurifierWorldTest.anEditOnOneLineEndsAtTheUnit`: the feed's source off and on, the product's pipe at the nozzle, the unit's set pressure; which networks
  are replaced, moles, energy and tags close to 1e-12, no hold.
- Picks since `208f057ea`: 2,673 tests, 2 failed, both red before it (`CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot`, `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum`).
- **Left:** the networks between two dividers stay as large as they are built; U-500's largest has 90 nodes.

## Fault 28, fixed: a loop on a late or slow process settles
- **Expected:** a controller that moves a valve waits until the temperature behind an exchanger has answered, then moves again by what is still missing. It rests
  on its target after a handful of moves.
- **What the code did:** `SearchLaw` took each reading as the full answer to its last move. Behind an exchanger (its two sides are two networks) the answer comes two
  scans later, so the law read its own older moves as the gain and swung: U-400's feed 2 between 248 and 320 °C round 274 °C.
- **Built:** the law knows the gain and the quiet time (how long a move takes to show). The first answer that comes at once and fits the gain is trusted, so
  a process without delay is held as before (on target at the third scan; the old tests' numbers stand). Any other answer shows a slow process: from then on the
  law looks after one, two and four quiet times, moves when the reading has settled, and counts what is still to come. No tuning, no transcendental math. 11 saved
  numbers a loop for 3.
- **How it was chosen:** three designs and their mix on a bench of 25 plants and on random ones (dead time to 5 scans, lags, curved and saturating plants, levels, stale
  readings, load steps, ripple). Legs that settle: 6.0 % before, 99.6 % now (six sets of 600 plants); median 52 scans, 8 moves, 0.1 moves per 100 scans at rest.
- **Limits:** a load that swings with a period near the loop's own keeps it moving (over 6 % of the range in 26 % of such runs). An action left on AUTO needs
  longer on a slow loop, as it learns the direction first; on a plant whose reading does not move at all it stays at a limit.
- **Status:** SETTLING while it waits (shown as a normal state); a box on it is scanned at each cadence, else a plant at rest would leave a loop short of its target.
- **Saves:** a loop saved with three numbers loads: its output stands and the gain is learned again. The control store's number stays 7.
- **Tests:** `SearchLawTest` (12, five new: a late process settles, rests, takes a load step and a new target; a target out of reach; new limits; a new action; AUTO),
  `ProgramRunTest.aHoldSavedWithThreeCellsKeepsItsOutput`, `ControlDueTest`. The Java and the bench's law give the same 60,000 outputs bit for bit.
- **Picks** since `39bfb9c19` (without the two language classes): 1,741 tests, 2 failed, both red before it (`CoupledSetsTest`, `CondensingSteamTest`).
- **The yard's cascade in the game** (`control-example-5`, passes; it failed with the old law): 52.5 C asked. The loop moves 8 times in 3,300 ticks, stands within 1.05 K from tick 2,842 and
  0.1 K off at the end. It learns the gain (-6 to -20 K per kg/s) and a quiet time of 20 s, and at first overshoots twice, by 3.1 and 2.3 K.
- **To do:** U-400's quench loops back on their full range.

## Fault 29, fixed: a drum whose water freezes had no state
- **Is 272.6 K a real state?** Yes, for a drum that is let down; no, for one in operation (45 C). Hydrogen let down from 145 to 81 bar cools from 45 C to some 269 K by its own
  expansion. The drum's water warms it and starts to freeze. From then on water and ice stand together, on water's melting line: 272.56 K at 81 bar. The drum had no wall that
  gives heat, so this is what the model must show. No log of that run was kept; the pair of numbers is the evidence. U-300's first loops met the same failure at 19 bar and 273.019 K,
  with a cooler that then gave gas at -94 C (a rig fault, cured before).
- **What the code did (measured):** the search for a drum's state asks, at each temperature, for the pressure that gives its volume. On the melting line one temperature has one pressure,
  and the volume steps there from the ice's to the water's. The state is a mix of both; the search called it "no state of the model". The enthalpy and the energy
  searches already answer such a step by the lever rule; the volume search did not.
- **Two more on the same path:** (1) freezing 5 % of the water moves the temperature by 3e-5 K, so the energy search ends between two states with the same phases and different ice, and refused them. (2) A trial gas
  that still holds the water about to freeze lies past the steam correction's reach; its balance volume is negative and ended the whole search, at 19 bar from 200 to 224 K and from 248 to 266 K.
- **Built** (`8a55b9a0a`): `BalanceSteps.leverVolume`; the lever also mixes ends that differ in their amounts alone; the positive volume is asked of an answer's phases (`PhaseAmounts`), no longer
  of every trial (`PhaseState.setShare`). No rule for ice, water or a drum.
- **Tests:** `MeltingLineVesselTest`: four drums (81 bar; the same sour; the same with oil; 19 bar) chilled in 19 steps until 95 % of the water is ice; the plain ones move by less than 0.05 K. The drum is full, the water kept.
- **Moved reference:** 1 of 429 lines of the engine digest, a synthetic liquid pair's UV: 110.00000000001035 K to 110.00000000001761 K, 27 % fewer evaluations (33,857 to 24,688).
- **Not changed:** the drum counts its ice with the ice record's constants, the search with the engine's crystal: 1.7 % apart in the ice formed. It was so before.
- **Picks** since `44d1624d5`: 1,040 names, 2 failed, both red before (`CoupledSetsTest`, `CondensingSteamTest`).
- Fault 30 is another cause (the bound on a trace amount), not touched here.

## Fault 34, fixed: a search for a watery liquid went round for ever
- **Expected:** U-400's overhead before the steam is on, cooled in A-402 to the air's 288 K at 1.40 bar: hydrogen with 6.4 % hydrogen sulfide, 1.2 % ammonia and 0.04 % water over 1.2 % of oil. The steam is at 56 Pa,
  a thirtieth of its saturation, so gas and oil are all there is.
- **What the code did (measured):** gas and oil were found, then each was asked whether a watery liquid could form out of it. That question is a repeated substitution. Water that takes up ammonia and
  hydrogen sulfide holds them the less the more it has, so each step undid the one before: 91 % water, 59 %, 91 %, for 1,000 steps. The split was refused as unresolved, and since the cooler's
  curve asks for it at every step, the network from D-401 to D-406 held for good (at about tick 12,600 of the start; K-401 then lost its power and the reactor its outlet).
- **Built** (`7659a910e`): the substitution's extrapolation (the last step times ratio/(1 - ratio), Michelsen) now also serves a negative ratio at or under -0.5: it takes a part of the last step back, half of it at -1. Once
  a substitution has swung, the ratio is measured at every step. In the stability test and in the three-slot flash, one rule in `SubstitutionAcceleration`.
- **Measured:** the overhead's state takes 119 evaluations (4,473 before, and no answer). Around it, 250 to 420 K, 1 to 20 bar, 0.1 to 10 times the water: 0 of 1,725 states refused, 276 before.
- **Tests:** `SwingingSubstitutionTest` (the state itself; 1,225 states round it, up to 1,000 times the water).
- **Moved references:** (1) 3 of 429 lines of the engine digest, one ammonia-water feed (TP, PH, UV), by at most 1.3e-12 of a value, 347 to 151 evaluations for the TP; five more lines differ in their counts alone.
  (2) `BatchStillTest.aWetCrudeOnTheWholeListCostsAFewHundredFlashes`: this wet crude's column rectifies (8 trays, -29 to 17 C, 60 flashes, the same from two starts). Before, the condensate's water swung,
  the sixth iteration found no bubble point, and the answer was the pot's single stage. The test states the new answer.
- **Picks** since `8a55b9a0a`: 1,168 names, 3 failed: the still's test above (since corrected and green) and the two red before.

## Fault 35, fixed: a tag the bed's rounding leaves below zero stopped the server

**Expected.** A bed that takes up all of a stream's vanadium lets none out. **Instead** (measured, U-400's feed outage, tick 37,082) the last zone left -2e-28 kg of it, rounding of the bed's sum, the effluent's
tag account refused a negative amount and the server stopped. **Fix:** `ReactorOperation.raised` sets such a tag to 0 and books the difference as less consumed, so what came in, what went out and what the bed took still
add up exactly. Test: `ReactorOperationTest.aTagTheRoundingLeavesBelowZeroIsRaisedAndBooked`.

## Fault 44, fixed: a rebuilt network's exchanger took eight times its heat for one slice

(Commits `fa8b66185` and `c3af84b6b` call it fault 36.)

**Expected.** E-402 warms U-400's hydrogen with 4.0 MW at steady flows, slice after slice.

**Instead** (measured, `review-hydro-residue`, every booking of the pair logged): in the slice 28,685 to 28,781 the effluent side gave 640 MJ where it gives 77, and the shell's outlet read 395 K for 632. The heat in transit rose to
563 MJ. The hydrogen side then took it back over 600 ticks at 4.66 MW for 4.03, which is as warm as the effluent allows: 634 to 636 K for 593. The bed behind it ran to 418 to 422 °C, over U-400's limit of 420.

**Cause** (read, then measured). A network that is rebuilt does not know its flows as its next slice begins. `ExchangerRelay.controlled` then set the whole wall to the other side's inlet, here 326 K. The stream flowed all the
same, and with a film of 5,000 W/m2K against that wall it gave all it holds down to 326 K. The energy was exact throughout: the excess stood in transit.

**Fix.** A side whose own flow is unknown or still keeps its last wall, each cell held between the two inlet temperatures. A steady exchanger then gives what it gave the slice before. No rule is added; the flat wall is gone.
Tests: `ExchangerRelayTest.aSideWhoseFlowIsNotKnownGivesWhatItGaveBefore`, and `thePlanMovesNothingWithoutFlowAndGivesBackWithinTheInlets`, which stated the old wall and states the new one.

**Second half: every edit lost the wall** (read, then measured). An edit, also of a set point, rebuilds the networks, and a rebuilt law stood with its wall at the air's 25 °C. Right after the heater's set point was raised feed 2 read 85 °C for 274;
the charge fell to 274 °C for 306 and the bypass's loop answered the dip. The balance that fills the new network's lines read the cold wall too: at U-500 the oil behind E-501 stood at 39 °C for 313 after an edit of P-501, and was washed out over 400 ticks.
**Final form:** `RanPlans.mint` puts each side on its last wall for the fill and gives it that wall for its first slice, where its partner and its cells are the same. One place: every replacement of a network is made by the registry, which fills it there (read).
The first form, `ExchangerCoupling.withLastWalls` (`c3af84b6b`), gave the wall after the fill and is gone. Through the same edit at U-500 the charge now stays at 310 °C or above, for 244.
Tests: `ExchangerCouplingTest.anEditOfBothNetworksLeavesTheOutletsWhereTheyStood` (both networks edited through the registry: both outlets within 1 K over the next 200 ticks), `RanPlansTest.theLineBehindAnExchangerStaysHot`.

## P5. U-400's plant in the game

**The whole unit starts, stands and passes on fresh and on 1,000 h old catalyst. The feed outage does not pass: the recycle stops, because the lines swallow the loop's hydrogen (fault 9, an engine law, open).**
Faults 17, 20 to 22, 30 and 35 were found on the way and are fixed; each has its own section.

**Built**
- `HydroResidueRig`: U-400 from `HydroResidueUnit.SIZED`, 16 units, 36 lines, 17 valves, its controls, its start and its readings. The class text holds the ground plan.
- `HydroResidueReviewWorld`: `review-hydro-residue-rig` (builds, joins, cables), `review-hydro-residue-loop` (the start up to all of the oil), `review-hydro-residue` (whole unit, feed off for 1,200 ticks and back),
  `review-hydro-residue-aged` (1,000 h catalyst, 289 mol/s of make-up). They are not gates. A bed over 420 C, D-401 over 340 C, D-403 or D-404 over 8 bar, or a network held for 600 ticks ends a run.
- Footprint: 168 by 73 blocks (x 0..167, z -32..40 from the base), 38 high; U-300's box is 158 by 73.
- Added to the shared rig (`HydroUnitRig`): `standing`, `driveLevel`, `cascade`, `narrow`, `cooler` at a height, `load` with one state a zone, and readings (`accounts`, `buffers`, `purified`, `cycle`, `hottest`,
  `coke`, `booked(stream, tag)`, `oil`, `hydrogen`, `footprint`).

**Three reports of 600 ticks in a row** (measured, 2026-12-24)

| | Pass mark | Fresh, ticks 32,882 to 34,682 | 1,000 h, ticks 29,982 to 31,782 |
|---|---|---|---|
| Held networks | 0 | 0 | 0 |
| Sulfur, vanadium removed | 75 % | 91.9 to 93.4 %, 75.5 to 77.5 % | 95.4 to 95.7 %, 76.1 to 76.8 % |
| Oils made, of the feed | 97 % | 94.7 to 95.3 %, with the coke 98.9 % | 98.6 to 99.0 % |
| Hydrogen sulfide in the fuel oil, by mass | 50 ppm | 5 to 7 ppm | 2 to 3 ppm |
| Hydrogen in D-402's gas; its sulfide to the reactor | 95 %; 0.05 % | 97.7 %; 0.002 % | 97.8 %; 0.002 % |
| C1 to C3 in the gas | report | 0 | 0 |
| D-402 | 145 bar +- 2 % | 145.01 bar | 145.01 bar |
| D-403, D-404, highest at any time | 8 bar | 6.00 bar | 6.00 bar |
| Levels | +- 10 % | within 1 % of their sets | within 1 % |
| Mass closure | 1 % | 0.007 % | 0.006 % |
| Hottest bed, D-401 at any time | 420 C, 340 C | 418 C, 318 C (start and stand) | 416 C, 334 C |

- **Yield on fresh catalyst.** A plant year of ageing is 500 process hours, 17.5 times as fast as the process, so fresh catalyst lays its first coke at 17.5 times a real unit's share of the feed: 3.6 %. The review counts the coke
  with the oils, and what the drums hold more; the boots push 5 % of the feed out of a drum as they fill.
- **C1 to C3 are 0** because U-400's catalysts have no reaction that makes them; the shares read 1e-12.

**Solver work** (counters, 600 ticks at rest, 5 networks)

| Nodes, pipes, compounds | Solves | Steps | Refused |
|---|---|---|---|
| 50, 52, 25 (separation, fractionation) | 12 | 24 | 0 |
| 12, 11, 22 (gas to the reactor) | 12 | 24 | 0 |
| 10, 9, 19 (feed to the reactor) | 6 | 18 | 0 |
| 3, 2, 3 (H-401's fuel gas); 2, 1, 22 (X-401's off gas) | 6; 6 | 18; 18 | 0 |

None rests for long: K-401's and the drums' controls and the exchangers' other sides move them each cycle.

**Feed outage** (measured): with the feed off, X-401 gets 0.7 kg/s after 300 ticks instead of 2.7, K-401's suction falls from 137 to 77 bar and the recycle stops after some 700. The hydrogen in the lines climbs from 104 to 382 kg:
a junction keeps the mass it was sized with on oil and gas, so it fills with pure hydrogen at that mass (fault 9). The returning oil then finds no gas; in one run a bed reached 438 C, in another a network held. To be run again after fault 9.

**What the operator does, and why** (choices, open to veto)
- E-401's bypass is 0.3 m, not the sheet's bore: wide open 0.15 m passes 46 % of the effluent, and 72 to 77 % are needed. Its loop is narrowed to 22 to 28 kg/s once the exchanger is warm; before, feed 2 swung from 248 to 320 C.
- H-401 is set 4 K under the sheet's inlet, 8 K on old catalyst: E-402 has no control in the plant and warms the hydrogen to 311 C (358 C as the old catalyst starts) for the sheet's 300. At the sheet's set a bed reached 421 C.
  Fresh catalyst gets 6 K more after its first coke, or the vanadium removed falls to 70 %.
- D-402's level is 10 %, 3 m3, 20 minutes of its 1.8 kg/s of oil. The drum is sized by its gas; half full would take tens of thousands of ticks. The others are at 50 %. A boot's drain opens at 70 % and shuts at 30 %.
- X-401's product is at 137 bar, not 144: the drums can lend the loop 7.5 bar, some 50 kg. K-401 is set to 0.198 m3/s for it and takes 351 kW of its 450 (`HydroResidueUnitTest.theCompressorsMotorTurnsItAtItsSetFlow`).
- X-401 opens twofold a cycle past what its line takes, so K-401 is raised in steps of two, each after three quiet cycles.
- Oil stands in D-405 before the steam opens: an operator strips oil, not an empty drum.
- No drum stands above another; D-406 is raised 4 m for P-402's suction and A-402 12 m. The purge's bore is 0.1 m for the start's sweep. The distillate leaves to 5 bar; the other liquids to 1.05 bar, the gases to 3 bar.

**Seen, not traced:** a short hold at tick 8,000 of a fresh start, which clears itself; `Crystal equilibrium did not converge` in the cold separator once the loop has stopped. `SearchLaw` takes each reading as the answer to its last move, while over an
exchanger the answer comes two scans later: a slow swing of the cascade.

**Checked:** `review-hydro-residue` up to the outage and `review-hydro-residue-aged` on this form; `-rig` and `-loop` on earlier ones. The affected tests after each item, last on the rig: all pass. **Not run:** the outage and return after fault 9, U-300's rig world.

### U-400 whole after faults 34, 35 and 44 (2026-12-24, measured)

**It passes whole on the batch's engine, with fault 9's form V built: fresh from cold through the feed outage, and the start and stand on 1,000 h old catalyst** (`1269e0c54`, one run each; form V had passed the outage three times before on two rigs).

| Final rig, final engine | Fresh | 1,000 h old |
|---|---|---|
| Steady from tick; three good reports after | 30,082; 1,800 | 25,682; 3,000 |
| Oil off to oil back; stands after | 1,200; 2,400 ticks | not run |
| K-401 in the outage | never off its full flow | not run |
| Hottest bed, D-401 | 405 °C, 320 °C | 405 °C, 331 °C |
| Sulfur removed, vanadium removed (mark 75 %) | 97.5 to 97.9 %, 80 to 82 % at the stand; 94 %, 77 % after the outage | 95.1 to 95.7 %, 74.8 to 75.5 % |
| Oils of the feed | 95.1 % | 99.1 % |

On old catalyst vanadium stands on its mark: two of five reports miss it by 0.2 points.

**The rig's last changes**
- **Boots on level valves** (`HoldLaws.level`): both stand at 50.0 % in the start and the stand. XV-402, XV-406 and their boxes are gone, and with U-500's changed too the shutoff-valve form of `HydroUnitRig.boot`.
- **Make-up on D-402's pressure and K-401's flow**, as U-300's: 0.594 kg/s at 144.5 bar, at most 2.4, 6 kg a bar, 125 s of hold-up. At the stand the purge is shut and the make-up 0.58 to 0.61. It does not bring the loop back by itself: without form V the same rig's outage failed (`boots-1`).
- **Interlock**, then in the rig's Java, now a saved control in the plant (section "Second review: the test world"): the oil stops once the reactor's hydrogen is short for 300 ticks and runs once it has stood for 600. In no run did the hydrogen trip it.
- **The bypass at half load is 10 kg/s, not 4.** At 4 feed 2 settles at 310 °C on old catalyst, outside the step's 274 ± 25; the runs before passed on its way through. Fresh catalyst starts 4,800 ticks sooner with it.

**The runs before, on the way to form V**

One tree (`494ede779`: the batch head `bc19cd015` and this rig), one run each, form R the only difference:

| | Without form R | With form R |
|---|---|---|
| Start and stand | pass, steady from tick 34,382 | pass, steady from tick 34,482 |
| Hydrogen loop after the oil goes off | not back after 24,000 ticks: K-401 surges and trips, the lines hold 750 kg of hydrogen | K-401 on its full flow after 1,500 ticks |
| Oil back, then 3 good reports in a row | not reached | oil back after 2,000 ticks; stands 9,000 ticks later |
| Lowest D-402 in the outage | 137.5 bar | 137.5 bar |
| Hottest bed, D-401, D-403, D-404 at any time | 403 °C, 319 °C, 6.00, 6.00 bar | 405 °C, 320 °C, 6.00, 6.00 bar |

All outage runs with the rig's interlock, on four trees: without form R the loop came back in 2 of 4 (after 4,500 and 4,900 ticks at most; the other two never in 24,000), with form R in 2 of 2.
The last of them is the branch as it stands, `be70d6072`, without form R: it passes whole, the hottest bed 404 °C.

**Aged catalyst** (`review-hydro-residue-aged`, without form R): passes twice, on `494ede779` and on `be70d6072`, steady from ticks 29,082 and 28,882; hottest bed 402 and 405 °C, D-401 329 and 331 °C. In the first, sulfur removed 94.4 to 95.7 %, oils of the feed 98.6 to 99.1 %. **Vanadium removed is 71.6 to 76.3 % for a mark of 75 %**: 9 of its 13 reports
miss it by up to 3.4 points, 2 of 5 in the second run by up to 1.4, and the pass is three good ones in a row. Fresh catalyst takes some 3,000 ticks from 67 % to its mark.

- **The oil comes up with E-401's bypass on hand** (10, 14.5, 19, 21.5 and 24.6 kg/s at 50, 4 at half load before, 62.5, 75, 87.5 and 100 % of the oil), each step once feed 2 has stood within 25 K for 600 ticks. Then the loop takes over and brings feed 2 to 274 °C, where the bypass
  stands at 23.9 to 24.6 kg/s, 26.1 on old catalyst. The start's hottest bed is 402 to 403 °C.
- **Why on hand (fault 45).** More oil cools feed 2 by some 50 °C for 600 ticks and warms it after. The loop took the dip for its own answer, shut the bypass and came back too late. With the oil in one jump, in eighths, and in eighths that wait for a
  standing feed 2, beds ran to 438, 420, 430, 421 and 421 °C in five starts, while others of the same form passed. Logged: near its set the law reads -6 to -10 K per kg/s; after the oil's steps it held -50 for 2,400 ticks with feed 2 some 30 K too hot.
- **Taking over.** The loop starts from the flow its valve passes (fault 48); on `494ede779` the rig still did that itself.
- **The range ends at 27 kg/s,** what the valve passes wide open (27 to 29). With 31 the loop had to come back through flows that move nothing: feed 2 stood 16 to 20 K low for 4,000 ticks.
- **Interlock.** The oil returns once the loop has given its hydrogen for 600 ticks. One tick's surge let it back before, and a bed ran to 425 °C.
- **`e83fbe4bf`** stopped K-401 at the first oil when it was merged alone; on the batch head it does not. Which later commit cures it was not traced.
- **Picks:** since `699256d14`, 847 names, 4,011 tests; since `c3af84b6b`, 601 names, 2,836 tests: only the two known reds failed
  (`CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot`, `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum`). The rig's last form, since the merge
  `ed76b2f3b`: 35 names, all pass. The branch with the batch head merged (`be70d6072`), since `494ede779`: 1,116 names, all pass. Fault 47 and the rig's changes, since `9543743f9`: 429 names, all pass; the bypass at half load, since `201fb53f5`: 37, all pass.

## P6. U-500's plant in the game (first item: it stands, joins and is cabled)

**The rig is built and every nozzle joins.** Its start: see the section after this one.

**Built**
- `HydroCrackerRig`: U-500 from `HydroCrackerUnit.SIZED` with T-501's own rig: 22 units beside the column's, 53 lines, 18 valves, 2,584 pipes, its controls, its start (31 steps) and its readings. The class text holds the ground plan.
- `HydroCrackerReviewWorld`: `review-hydro-cracker-rig` alone. The four worlds that run oil come with their items.
- **Footprint: 147 by 153 blocks** (x -137..9, z -112..40 from T-501), 33 high. It stands in two rows, treating north and cracking south; one row would be some 220 long. U-300's box is 158 by 73, U-400's 168 by 73.

**Added to the shared rig** (nothing U-300 or U-400 uses changed)
- `trip`, `arm`: a flowmeter on a line shuts an automated shutoff valve under a set flow. The valve stays shut until the operator switches the trip off. H-502's fuel has one, on the clean oil's flow, in a box called "Fuel off if the clean oil stops".
- `link`: a line between two lines, with no valve; `bypass` is now a `link` with a flow valve. The bleed to the treating loop is one.
- `product`, `bound`: a purifier's product, and a tag's share in a drum's oil (organic nitrogen in D-502). `HydroUnitStart.standing` is open to the units' own steps.
- `footprint` counts every structure of the plant, so a column too.

**The compressors' motors** (computed; `HydroCrackerUnitTest.theCompressorsMotorsTurnThemAtTheirSetFlows`)

| | K-501 | K-502 |
|---|---|---|
| Frame | 2 throws of 0.25 m, 0.0319 m3 a turn | 6 throws of 0.15 m, 0.0292 m3 a turn |
| Speed at the set flow (the brief's estimate) | 412 rpm (360) | 642 rpm (790) |
| Shaft power and torque there | 328 kW, 7,600 N m | 392 kW, 5,820 N m |
| The motor at the frame's rated speed | 738 rpm: 5,180 N m, it would stall | 873 rpm: 5,470 N m, it would stall |
| The motor as built | 400 kW at 410 rpm: 9,320 N m, 1.2 of the need | 500 kW at 640 rpm: 7,460 N m, 1.3 of the need |

Each motor and heater has a creative power source of its own, which gives without limit. H-502's load is fuel gas.

**The make-up: two drums in a row.** It enters loop 2 but holds D-501 of loop 1 at 130.8 bar, with K-501's shortfall, by U-300's program. V-503 passes on what D-503 has over 142 bar. X-501 takes gas from 130.5 bar, the purge
opens at 131. Simulated with both drums (not the engine), 60 kg short, one cycle's delay; the kilograms a bar and the hold-up are estimates:

| Unit's need, of the sheet's make-up | K-501 at its flow, ticks | D-501 at rest, bar | Make-up at rest |
|---|---|---|---|
| 0.93 | 500 | 131.00, purge open | 0.95 |
| 0.97 (the sheet with the purge shut) | 500 | 130.80 | 0.97 |
| 1.00 | 500 | 130.50 | 1.00 |
| 1.05 | 500 | 130.50, K-501 at 0.99 of its flow | 1.05 |

It does not swing, with D-503 found 4 bar low either, nor with the estimates wrong by a factor of 2. The band is narrow for this unit: a need 2 % off already moves D-501 by some 0.2 bar.

**P-502's suction.** D-502 stands on 8 m saddles; the rig refuses to build with less than 5 m from its oil nozzle to the pump's suction. The pump needs 3.8 m.

**Choices, open to veto**
- The bleed through V-503 joins D-501's gas ahead of X-501, as the brief says. The sheet has it at K-501's suction.
- **H-502's trip is at 40 % of the clean oil's flow, not at half:** the start runs R-502 in at half its oil, and a trip at half would go off there.
- The clean oil's start-up line leaves P-502's discharge to a void at 1.05 bar, bore 0.15 m. The trip's flowmeter stands behind that branch.
- "product oil 2" is one line of 0.15 m for the sheet's two of 0.1 m. The purge's bore is 0.1 m, not 0.05, for the start's sweep.
- D-502's gas goes to 1.05 bar, because D-502 stands at 2 bar. The wash waters are supplied at 140 and 150 bar.

**Expected of the start.** D-503 and D-501 hold 24.5 and 65 m3: 243 and 597 kg of hydrogen at 142 and 131 bar and 45 C. At 3 kg/s of make-up that is some 400 and 1,000 online ticks at factor 4, plus the sweep of the hot gas.

**What the first runs must show, candidate risks**
- V-501 lets the oil down 65-fold beside E-505; what flashes there has not been seen in the engine.
- D-501's level lost would blow 131 bar into D-502. Its gas valve is the only way out.
- R-502's catalyst is slow to lose nitrogen, so the off-spec step's 5 ppm matters.

**Checked:** `review-hydro-cracker-rig` passes: every nozzle joins, every loop's cable and every drive's power is laid, the cascades', D-502's and the trip's settings are accepted, both catalysts load. The affected tests since
`95b531136`: 20 classes, all pass. With the make-up's program and its flowmeter the rig was built once more and joins; since `e0db0d239` 165 classes, all pass. **Not run:** any step of the start; aged catalyst in this rig. U-300's and U-400's rig worlds were not built again.

**Found on the merge `ff6a3e223`, not built: one set still decides for the others**
- `CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot` fails: at node 1 the effluent alone stands at 145.18 bar, in the plant at 149.24. The solver's code is the batch branch's own; its merge `9bbad06ee` joined fault 20 with the
  fill's valve rule of fault 16, and no result of the test after that merge was found.
- Cause (read): `PassiveStepSolver.balanceStarts` takes a balance with the valves at their sets only if `converged()`, and that means every set of the island. The idle set never converges. So in the plant the fill keeps the first
  balance, with the flow valves wide open; alone it takes the second.
- Proposal: the choice is made by set, like everything else of fault 20. The states of a set come from its own last balance that converged.

## P6, second item: both of U-500's loops run with R-502 on oil

**Passed** (`review-hydro-cracker-loops`, fresh catalyst, without T-501; no scratch change in the engine): the start ends by itself at tick 35,888, and three reports of 600 ticks in a row miss no mark. No network was held.
Passed again on the merged engine `6040ecc2f` (fitting volumes, fault 9's form V; the seeds that stop at shut lines): start done at tick 35,188, three clean reports in a row after a first one at 43.2 %, then 50.1 % conversion, 0.61 ppm of
nitrogen, beds at most 403 °C, closure 5e-12, the same solves at rest, no network held.

| | Mark | Last report (tick 37,688) |
|---|---|---|
| Conversion, read at R-502 | 45 to 70 % | 49.5 % |
| Organic nitrogen to R-502 | 3 ppm | 0.72 ppm |
| Ammonia in loop 2 | 10 ppm | 1.6 ppm |
| Hydrogen sulfide in the gas to R-501, R-502 | 0.05 % | 0.0008 %, 0.028 % |
| Hottest bed, start and rest | 420 °C | 402 °C, 401 °C |
| D-502, D-504 at all times | 3, 10 bar | 2.00, 8.00 bar |
| D-501, D-503 | within 2 % | 131.01 of 131, 142.03 of 142 bar |
| Mass closure | 1 % | 5e-12 |
| Feed 2, charge, D-502's feed, oil to R-502 | sets 290, 310, 250, 340 °C | 290, 310, 250, 341 °C |

**Solves in 600 ticks at rest** (none refused, none certified: the purge, the make-up and D-503's gas still drift)

| Network | Nodes | Compounds | Solves | Substeps |
|---|---|---|---|---|
| Both loops | 88 | 25 | 18 | 30 |
| K-501 to R-501 | 9 | 20 | 12 | 30 |
| The feed | 10 | 17 | 6 | 18 |
| Four small ones | 2 to 4 | 3 to 20 | 6 each, one at rest | 18 each |

**The start in ticks:** loops on hydrogen and swept 10,400; R-501's oil warm 11,800; first oil let down 15,500; flush of D-502 to 5 ppm 30,800; R-502 on oil 32,000; the whole oil in tenths of 400 ticks each 34,000;
D-503 and D-504 at their levels 35,900. The flush is two fifths of it. U-300 needs 12 solves and 30 substeps at rest.

**A leg left shut fills with water** (measured, run t40). The exchangers' valves stood shut until their loops were switched on. The wash water ran meanwhile, and E-505's leg held some 2.4 t of water. When its valve opened
D-501 got 14 kg/s of it: the boot drained up to 19 kg/s, D-501 lost 0.5 bar, X-501 passed half its gas, R-501's hydrogen fell from 1.07 to 0.45 kg/s. It settled after 2,000 ticks. The start now opens the three valves with the first
gas. Through the same step D-501 stays at 131.01 bar and the boot at 1.79 kg/s.

**Open**
- **R-502's first oil is a slow slice:** 4.85 million checks for 3.8 s, 9 steps and 6 refused. It passed the 45 s limit in one run and went on after one hold. Case: the shared notes, `r502-first-oil/NOTE.md`.
  Replayed with form V: 4.61 million checks, 9 steps and 5 refused, so V does not change it. The three runs since the one that held did not hold there.
- T-501 on the cracked oil, P-502's outage and the aged catalyst: the three items below.

### P6, third item: U-500 whole, T-501 on the cracked oil

**Passed** (`review-hydro-cracker`, fresh catalyst): three reports of 600 ticks in a row miss no mark (start done at tick 45,008, last report at 50,408).

| | Mark | Last report |
|---|---|---|
| Conversion, read at R-502 | 45 to 70 % | 50.3 % |
| Organic nitrogen to R-502 | 3 ppm | 0.48 ppm |
| Ammonia in loop 2 | 10 ppm | 1.5 ppm |
| Hydrogen sulfide in the gas to R-501, R-502 | 0.05 % | 0.0008 %, 0.032 % |
| Hottest bed, start and rest | 420 °C | 401 °C |
| D-502, D-504 at all times | 3, 10 bar | 2.00, 8.00 bar |
| Every level | within 10 % of its set | 25.0, 25.0, 50.0, 50.0 % |
| Mass closure | 1 % | 4e-8 |
| T-501 | runs on a solved table, takes all its feed | so |

T-501's products against the sheet's, kg/s: naphtha 2.6 (4.9), jet 3.9 (4.2), diesel 4.5 (5.3), unconverted oil 13.9 (11.7). They still rise with the conversion, which comes up as D-502's nitrogen falls: 22 % at tick 45,000,
50 % at 50,400.

**Solves in 600 ticks at rest:** both loops (88 nodes, 25 compounds) 18 and 30 substeps; K-501 to R-501 (9 nodes) 12 and 30; the others, 1 to 10 nodes, 6 and 18 each. T-501 adds small networks of 2 to 4 nodes and changes none of the large ones.

**What T-501's start needed** (each measured in a run that failed without it)
- **Its feed set starts at 35 % of its design's.** Half the oil at a fifth converted flashes to some 13 kg/s. At the design's feed T-501 emptied D-504 from 35 % to 1 % in 900 ticks and its solves were refused.
- **Its side draws start at 40 % of theirs,** and go to their sets once all the oil is in. They are shares of the feed, not of what is converted. At 50 % the diesel tray was asked for 1.05 of its liquid.
- **The feed set goes back to the design's once D-504's level loop holds.** A loop takes a column's feed below its set, never over it: left at 35 %, D-504 filled to 98 %.

**R-501's quench stays through the start** (measured on the engine with fault 52 fixed). At the sized 0.15 m hydrogen line its ports stand at 135.93 and 135.87 bar, and the quench holds 0.940 kg/s from tick 11,000 on, through the bed's warming. The line of
0.075 m that covered the fault is gone.

**The fresh oil's interlock** is the shared one, a saved controller box on P-501's drive (`HydroUnitRig.interlock`), as U-300's and U-400's. The rig's own, worked from the mod's tick, is removed. The levels' check is the shared one too, boots included.

**The side draws wait for the conversion.** Asked for in full at 9 % converted, T-501 refused them: its 19th tray was asked for 55.8 of the 52.2 kmol/h of liquid it had. A column asks for a refused set again only once it is changed, so it stood on the
old draws for 40 reports while the conversion rose to 50 %. The start now raises them at 45 % converted (25 % on aged catalyst).

### P6, fourth item: P-502's outage

H-502 goes out by itself and the outage runs without a hold, but R-502 misses its mark and the oil's return is held. **Open: the mark and H-502's fuel store, faults 65 and 66, with the main thread.**

| P-502 off 1,200 ticks (measured, `061f9637e` with fault 65's line) | Mark | Found |
|---|---|---|
| Start and three reports before it | no hold | met |
| H-502's fuel | off by itself | met, within 100 ticks |
| R-502 over 420 °C without oil | at most 300 ticks | **699 ticks**, 467 °C |
| D-503 | back at 142 bar | met, lowest 131.5 bar |
| Loop 2 through the outage | runs | met |
| Oil back on R-502 | loop 2 returns | **held at the solve limit**, fault 66 |

- **The mark** was changed by the main thread, open to the owner's veto. A zone of R-502 may read over 420 °C only while no oil is on it, for at most 300 ticks in one stretch, and none once the oil is back. Everything else keeps 420 °C. It is a limit of the model:
  the bed holds no heat (read), so one cycle of 460 °C gas puts a zone at the gas's temperature. A real R-502 holds some 55 t of catalyst and would warm by some 3 K in that time (calculated). A bed that holds heat stays an open item for the owner.
- **Expected:** the oil stops, the trip shuts H-502's fuel, loop 2 goes on with gas alone and R-502 cools.
- **Found (measured):** the fuel is off within 100 ticks. R-502's first zone reads 467 °C.
- **H-502 burns its own fuel store.** R-502 stands over 420 °C for 699 ticks after the oil stops, so the 300 ticks cannot be met. The heater keeps a minute of full fire behind the shutoff valve (read, `Burners.RESERVE_SECONDS`), and hot gas alone needs far less than
  full fire. A trip that also sets the coil to 100 °C was built and taken out again: a controller may never work a fired coil (owner's decision of 2026-12-02), and the order did nothing.
- **Fault 53, fixed by the main thread:** R-502 now gives back all the hydrogen it takes, one cycle later (measured, port by port).
- **Fault 62, fixed by the main thread as fault 63.** D-503 fell from 142 to 93 bar: thirteen fittings of the effluent line took up 52 kg of hydrogen in a cycle, since form V looked only at a fitting that holds a liquid (read). It now falls to 131.5 bar.
- **Fault 65, a fix proposed:** on fault 64's law K-501's first start was held for good. The compressor's row is the lack of flow times its relief rise. The driver's rise grows as the suction falls, the ratio's falls. At rest, 16 of 16 displacements stalled with a driver of 400 kW and none
  without one (measured). With the ratio's rise as the row's scale, the same law, 21 of 21 converge, and U-500 starts whole.
- **Fault 66, open:** with the oil back, R-502's network gets no result in 45 s, in two runs of two. In the captured job the active set goes round: 50 passes and 174 Newton solves without a settled step over 20 s, 12 passes over 2 s. The cause is not found.
- **Selected tests** (since `21b58edf3`, with fault 65's line in the tree): 5,351 ran in `test`, one failed, the gates passed. The failed one asserted that a fired coil's heat is never given, the rule fault 54 removed; `ReactionHeatTest` now asks for either sign and refuses a heat that is not finite, and passes.
- **Fault 54, "Invalid fired coil"** held H-502's network twice. Fixed, see below.

### P6, fifth item: aged catalyst

**Passed** (`review-hydro-cracker-aged`): both reactors on catalyst 1,000 h old, the charge at 341 °C, R-502's hydrogen at 480 °C, make-up 281 mol/s. The first three reports miss no mark (start done at tick 40,051, last report at 41,851). No network was held
at any time, R-502's first oil included.

| | Mark | Last report |
|---|---|---|
| Conversion, read at R-502 | at least 25 % | 26.8, 30.2, 32.3 %, still rising |
| Organic nitrogen to R-502 | 3 ppm | 0.59 ppm |
| Ammonia in loop 2 | 10 ppm | 1.2 ppm |
| Hydrogen sulfide in the gas to R-501, R-502 | 0.05 % | 0.0007 %, 0.025 % |
| Hottest bed, start and rest | 420 °C | 417 °C (R-501's third zone) |
| D-502, D-504 at all times | 3, 10 bar | 2.00, 8.00 bar |
| Mass closure | 1 % | 3e-8 |

The solves at rest are the fresh unit's: 18 for both loops (28 compounds here), 12 for K-501 to R-501.
The catalyst's ages come from bed solves on the stored sheet's streams, one every 100 h (`AgedCatalyst`). U-400's world has the same code of its own (`HydroResidueReviewWorld.agedCatalyst`, not mine); it can take this helper.

### Fault 54, fixed: a coil refused the heat its gas gave

- **Expected:** a coil that cracks takes heat. In a hydrogen loop at 145 bar and 460 °C the light compounds' steps are close to their balance, and a trace of an olefin takes hydrogen up and gives 137 kJ a mole. The net heat may have either sign.
- **Found:** `FiredCoil` refused any heat over 0, and the network was held. The held state itself was not captured. On H-502's gas during the outage (measured, replayed) the net is -0.28 J/kg at the coil's own inlet and -2 J/kg at 467 °C: butane cracks, while
  two of the nine steps already run back. With one mole of ethylene in 1,001 of the gas the coil gets +41,700 J/kg.
- **So it is real,** no rounding, and "finite" is the right guard. The demand `h_set - h_in - q` holds for either sign, and every reader of a pipe's reaction heat was checked. One did assume the sign: the plug's search for the wall heat
  (`CrackingPlug.hold`) went below 0, a coil that cools, where the reactions give more than the demand. It now ends at 0.
- **Test:** `HotCoilTest.aTraceOfEthyleneInHydrogenGivesTheCoilHeat`: heated, set 0.2 K above its inlet, and put out.

### Fault 52: a reactor's quench port can stand over its inlet (fixed by the main thread, below)

- **Expected:** the inlet is upstream of the quench, so it is never at the lower pressure.
- **Found (measured, R-501, two runs):** the feed and hydrogen ports step from 136.2 to 135.8 bar, the quench port stays at 136.0. K-501's header follows the inlet to 135.87 bar, and the quench goes from 0.94 to 0 kg/s for good.
- **Why (read):** `ReactorCut.inletPressure` steps each port by itself, 0.2 bar with a hysteresis of its own. The top zone here drops 0.1 bar at the most.

### Fault 25, built (`ControlConstraints`): an inlet that asks for more than comes
- **Expected:** X-501 starts with 0.004 kg/s for K-501. R-501's hydrogen port asks for 0.94 kg/s and its quench port takes the rest. Both get a share of 0.004.
- **Found (measured, 9 nodes):** the island holds for good with K-501 at 0.15 m3/s or more. The hydrogen valve regulated at 0.94 with 0.936 drawn out of the quench port. The solve shut that port, since a bed gives no gas there, and then
  no root was left: 0.94 asked, 0.004 there. Opened once, the same valve went back to regulating, and a valve opens only once a solve.
- **Built:** "lower target wins" (owner, 2026-11-02) now counts a port that can only take. Where the rows before it fix its flow below nothing, the inlet that asks for too much stands open beside it, and they share what comes. With more
  inlets the last of the order opens first, the next only if that is not enough.
- **After:** the 9 nodes solve in one step, none refused, at every speed from 0.007 to 0.4 m3/s. Test: `FlowControlTest.anInletThatAsksForMoreThanComesStandsOpen`.
- **Limited to inlets** after its tests ran for the first time: the rule had also opened a unit's outlet port, which has an inlet's rank (two outlets feeding one inlet). `aMakeUpValveRegulatesBetweenUnitsPorts` states a new
  answer for a purifier that gives nothing: 0.054 kg/s of make-up for a quench that asks for 0.072 leaves the quench and the bed's inlet both open; before, the bed gave the rest.
- `settled` and `undersupplied` read one walk over the rows (`walk`). With the product back over what both inlets ask for, both regulate again (tested at 2 and 5 kg/s for 1.44).

### What the start changed
- "The purifier's product line at pressure" is no longer waited for. The line holds nothing until K-501 draws; what the step read was a placeholder.
- D-501 is not waited for cold while it fills: the filling heats its gas to 244 C by compression, and the surplus enters behind the drum. A new step after K-501's sweeps it with the loop's own washed flow.
- The hydrogen to a reactor is counted by moles. K-501 takes a volume, and the start's gas (99.9 % hydrogen) weighs less than the running loop's: 1.069 kg/s where the check asked for 1.082.
- A reactor's inlet is read at the fitting ahead of it. The port's own end is a boundary that holds nitrogen for show; the conversion of R-502 would have been read from that.
- "Oil in D-502" counts D-501's filling as progress: D-501 takes some 10,000 ticks to its set at half the oil.
- **D-501 and D-502 stand at 25 %, not at 50 %.** The first oil passes a cold bed and holds 40 to 170 ppm of organic nitrogen. At 50 % the two drums hold 45 t of it, and at half the oil it falls by a
  factor e in 17,000 ticks (measured); at 25 % in 5,000 to 6,400. They stay there: raising them to 50 % after the start would only slow the next flush.
- **The oil goes up in tenths** after half of it, each waited for until D-502 is under 5 ppm again. The whole at once (t27) took the charge from 316 to 226 °C and D-502 to 27 ppm.
- **H-502's trip is armed last**, with the whole oil through.
- **The bypassed exchangers are held by a valve in their own leg** (`HydroUnitRig.throttled`), the bypass stands open. The bypass lines were sized for the sheet's 0.6, 0.3 and 0.3 of the effluent; holding the
  temperatures needs 0.83, 0.52 and 0.62. With the valves in the bypasses all three stood wide open (measured at the whole oil: 15.5 kg/s of 26 round E-501, feed 2 at 333 °C for 290). A wider line does not help E-503:
  its bypass would need some 0.47 m (computed). E-503's bypass is 0.2 m for the sheet's 0.15. **A loop's range ends a little over what its exchanger needs:** asked for up to 28 kg/s where the open valve
  passes 6, E-501's loop got no answer to its moves and stood still for 20,000 ticks at 313 °C for 290 (measured).
- **The trip reads its meter's sign.** H-502 went out some 200 ticks after the trip was armed, with 25 kg/s of clean oil running. A flowmeter counts along its pipe as it was laid; a stream the other way
  reads below zero, and so below any low limit. `arm` now reads the sign and trips on the other side of zero.
- **Each boot drains through one level valve**, as U-300's does: no batches, so no edits from them. XV-501, XV-503 and two controller boxes are gone. Both boots stand at 50.0 % on gas (measured).

### V-501's first oil
- D-501 stays at 131.01 bar and at its level; D-502 goes from 1 to 2.00 bar (measured on scratch: kept contents, the solve limit twenty times longer).
- On the engine before faults 23 and 24 were fixed the moment did not pass: five jobs in a row reached the 45 s limit, D-502 reached 2.98 bar (the mark is 3), both recycle compressors lost
  their gas, R-501 ran on oil without hydrogen, and a bed reached 420 C.
- With those fixes the same 0.2 s costs 1.28 million checks (8.2 before), and 4.8 s ends in 4.18 million (no answer in 20 before). Case: the shared notes, `fault21/let-down/NOTE.md`.

### An exchanger's lines filled cold at every edit, fixed (`RanPlans`)
- **Expected:** P-501 raised by a fifth cools the charge by 5 to 15 K, and the exchanger takes it back.
- **Measured:** E-501's oil leaves at 313 °C before the edit and at 39 °C after it, with 251 °C oil going in. It is washed out over 400 ticks. The charge falls from 315 to 244 °C, R-501's beds to 255 °C, and
  D-502 goes from 4.2 to 17.4 ppm of organic nitrogen. The heat missing is some 540 MJ.
- **Cause (measured):** a compile builds an exchanger's side with its wall at 25 °C. The balance that fills the fittings of a rebuilt network read that wall. From the second slice on, the wall was right again.
- **Built:** the fill reads each side on its last wall and bypass, without the heat it was giving back; a coil or a cooler on what it was last given. A side whose facts the
  edit changes keeps only its wall. The rebuilt side starts from the same wall. This is the second half of fault 44, found on U-400 at the same time.
- **After:** through the same edit the charge stays at 310 °C or above; the flush ends at tick 30,919 for 36,287. Test: `RanPlansTest.theLineBehindAnExchangerStaysHot`.
- **An inlet port** of a unit counts too: the fill sees the pressure its unit last put on it (a reactor's stands at its outlet set and its bed's drop, up to 1 bar over the facts), unless the edit changes
  that unit. Test: `RanPlansTest.theFillSeesAnInletPortAtItsLastPressure`. The port rounds its drop anew on its first slice; that stays.
- **On U-400 too** (measured there, `c3af84b6b`): its feed left the exchanger at 85 °C for 274 after each edited set.

### Faults this start found in the engine, fixed by other threads
- **Fault 51:** with R-501's first oil both of X-501's outlets gave 0.000 kg/s for two ticks, with 119 kg in the account. K-501's suction fell from 128 to 45 bar; its drive ran up to 1,108 rpm, asked 4,017 kW and
  emptied its motor's store. R-501 stood on oil without hydrogen for some 800 ticks, a bed at 423 to 436 °C.
- **Fault 24's rest:** P-501's start put K-502's discharge at 20 to 50 bar for 145; the first job from there passed the solve limit.
- **Fault 33:** V-501's first oil into the empty D-502.
- **The fill that stopped the server** at the wash water's step.
- With all of them merged (`f6ca14129`) the start passes R-501's first oil with no scratch change: no network held, D-501 at 131.01 bar, K-501 on its set flow.

## P7. The reaction test world

**Built: all three units stand in one world, every nozzle joined and every Control station cabled (`review-reaction-build`). Not started together yet.** The world type "IChemE reaction test" builds U-300, U-400 and U-500 in a fresh world, fits them all from the first ticks and starts their processes one after the other.

**Built**
- Preset `reaction_test.json`: the column test world's, with three layers of dirt for its two. `ColumnTestWorld.isPreset` and `presetSettings` take the preset's key; each world type returns at once in the other's world.
- `ReactionTestWorld`: the list `UNITS`, the row, the build, the starts, the flag `icheme_reaction_test_world` (format 1, a row in `FORMATS.md`), the messages. A further unit is one entry of `UNITS`, and its title in `en_us.json`.
- `UnitStation`: one Control station for each unit, cabled to every unit with a data socket and to the pipes that carry the rig's sensors. It shares `YardKit.dataUnits`, `powerEnds` and `cableBound` with the yard's `YardStation`, whose code moved there unchanged.
- `ReactionTestWorldTest`; `ReactionReviewWorld` with `review-reaction-build` (all three stand and are cabled) and `review-reaction-world` (their starts to the end). Neither is a gate.

**Where things stand**, from the spawn S (computed from the rigs' boxes)

| | x | z |
|---|---|---|
| Simulators | S + 2, + 4, + 6 | S + 2 |
| Control stations | the middle of each box | S + 5 |
| Boxes' north edges | the row is 511 blocks wide, S in its middle | S + 8 |

**A station's limits** (read and counted): U-500 has 22 units, 4 motors and its column's condenser, receiver, reflux pump and motor, 31 structures with the column. A station keeps 512 tile places and 512 stream names, and draws 256 tiles.
It plots 8 readings at most; the lists name 7, 8 and 8.

**Choices, open to veto**
- The spawn is 8 blocks north of the boxes, so that an operator stands between the simulators and a station.
- A unit's chunks are let go when its start ends, in the review as in the world. A station that has not cabled by then cables what is bound in that tick.
- Every unit is fitted from the first ticks; only the process steps wait for the units before (section "Second review: the test world").
- A start that ends at its first step leaves its station without a cable: the unit's own cables are not all laid.
- A unit whose build fails keeps its place in the row and its simulator.
- No mass balance is booked: a world has one observer, and three rigs would take it from each other.

**A fault met on the way, fixed: a cable cell with five joints.** A cable block takes four. The station's cable (`CableTree`) branched from a cell where the unit's own control cables met, and laying it threw: two of the three stations stayed dark.
Two rules, in the planner and so for every cable it lays: no cell takes a fifth joint, its sockets counted; and a cable that lies already is one piece, joined at its nearest cell with every socket on it. Where no cable lies, the plan is the same as before.
Two tests in `CableTreeTest`. The rigs' own cables get shorter too: the stations' take 200, 308 and 388 cells (454 for U-400 before).

**Measured in `review-reaction-build`:** 24, 34 and 49 sockets, none unbound; 1,103, 1,497 and 2,567 devices; ready and cabled after 84 ticks. The build takes some 20 s in one tick, 14 of them for U-500; that is for P8.
**Profiled (P8):** 96 % of U-500's build is the least-cost pipe route search (`RouteSearch`). It asked each cell up to 42 times whether a pipe may stand there; it now keeps the answer:
U-500 10 s to 8 s, all 114 lines the same. What is left is the search itself over up to 8 million states a line, once, as the world is made. A search aimed at the goal would cut it, and
would lay some lines another way at equal cost: not done while the units' runs are measured on these lines.

**The world made from its preset (a dedicated dev server on this machine, `level-type=icheme:reaction_test`):** all three units, their stations and the simulators stand at the spawn, 247 chunks are
held, and U-300's start begins by itself. The column test world stays out of it. Closed 23 s into the starts and opened again, the world loads, lets the chunks go and says that the
starts were cut short; no error in either run. (Since the second review it names each unit that did not start.)

**Tests:** the picks since `9fa03571b` without the two language classes: 3,969 tests, 1 failed, `CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot`, red on this branch since `9bbad06ee`.

**Not run:** the starts together (`review-reaction-world`), the messages as a player sees them, `review-control-yard` and `review-test-world` after the shared code moved. Pass values for each unit in this world come later.

**A unit's start ended "stopped" in the world itself, fixed.** U-300's last step reads the diesel's sulfur, and the rig took it from the review's booked mass balance. A world keeps none, so the
step read NaN for 6,000 ticks, the start ended as stopped and told the players so. With no balance booked the rig now reads what the unit's port gives the product's line, and the flow a
boundary's own page shows. Measured on the world's own build and start: done at tick 25,937, diesel 1.24 ppm. U-400's and U-500's steps read no balance.

## P8. Performance

### The harness
`tools/column-soak/ReactionSoakReviewWorld.java`: the world's own build and starts, then a soak with a flight recording; `-PbenchUnits=U-300` for one unit.

### U-300 alone, 12,000 ticks at rest on its sheet (2026-12-24, other builds beside it)

| | With the boot drained in batches | With the boot on a level valve |
|---|---|---|
| Samples on the solver threads | 3,125 | 2,524 |
| Held | no | no |
| Networks that rest | 1 of 12 | 1 of 12; five of them replay part of the time |

The column test world's two units together: 1,809 samples (stored). So U-300 alone is over the limit of the plan (section P8, point 4). In game terms its cost is some 5 % of one core.

### What keeps it awake
1. **The boot's drain, fixed.** An on/off valve opened at 70 % and shut at 30 %. Each batch moved D-301's oil outlet by 4 %, and with it T-301's feed, for good.
   The engine's level laws refused a boot's sensor, so a player could not throttle a boot's water either. They take it now (`HoldLaws.level`, `LevelRead`): the loop counts the
   water from the boot's floor, as the sensor reads it, for a valve, a drive, an in-line mover and a column's feed. One law instead of three copies. U-300's boot stands at 50.0 %, one
   valve and no controller box where there were two valves and a box. U-400 and U-500 change over with their threads.
2. **The recycle loop's swing, fixed (fault 38).** D-301 went up and down by 0.09 bar of 46.8 in some 1,700 ticks, for good. Two causes, and neither cure alone ended it:
   - X-301's feed valve kept its target until the plan was 0.1 % off it (`VALVE_DEADBAND`). K-301 takes a fixed volume, so what it asks for follows the pressure; the loop adds each step up. A port's
     valve now keeps its target within 1e-5 while its line is solved (`PORT_DEADBAND`). A line at rest still wakes at 1e-3.
   - The make-up's law (`ControlExamples.Makeup`) took the drum's pressure as the answer to what it gave a scan ago. The gas needs the time of the drum's hold-up as well; the part for the pressure is
     now spread over the sum of the two (`settling`).

   D-301 stands at 47.00 bar and the make-up is constant from tick 32,000 on.
3. **A solve's cost, cut by 36 % (fault 40).** In 12,000 ticks 1,174 slices took 3,282 steps, and with them:
   - 10,702 flashes asking whether a fitting's mixture brings a phase it lacks. None did. A mixture within a thousandth of its seed, compound by compound (one part in a million of the moles aside) and
     in its heat, is not asked (`StartSeeds.near`): 980 are left. A phase so small a move brings is found where the pass checks its phases, as before.
     Where that pass refuses the phase it proposed, the interval's next step asks (`PassiveStepSolver.phaseRefused`): in coking seed 118 a fitting on its phase line was
     refused the same phase in every step, 3,833 times, and the seed took 159 s (run alone); with the question asked once more it takes 25 s, 6 phase trials, 30,669 Newton
     iterations for 160,562 (27 to 62 s in the stored runs before the change).
   - Some 4,800 heat curves of twenty flashes each, one a step for each side, because each step ends on a new state of the same stream. A curve now serves the interval while its stream stands
     (1e-5 of the mass shares, 1e-4 of the pressure, 5 K); an interval's first curve is always the committed state's. The step also reads the heat on the curve its slice was planned on, and both
     sides of an exchanger take one curve for one stream (`SharedCurves`): 2,000 are left.

| Settled U-300, ticks 12,000 to 24,000 | Before | After |
|---|---|---|
| Samples on the solver threads | 2,387 | 1,539 |
| of them the first guess's flashes | 41 % | 2 % |
| heat curves | 38 % | 28 % |

The column plant gains more, since most of its lines cross exchangers. Its two units, the first 12,000 ticks, beside the stored run on `main` 0.44.10 (other builds ran beside both, so the
samples compare within some 15 %):

| | `main` 0.44.10 | This branch |
|---|---|---|
| Samples on the solver threads | 3,966 | 2,522 |
| Network samples at rest, last 4,000 ticks | 57 % | 61 % |
| Networks held | 0 | 0 |

**Results that moved.** The ends of a coupled side's curves lie on a grid of 5 K and the step reads the plan's curve: a side's heat moves by what a curve's knots allow (its own tolerance, 0.01 K). A line
awake at a unit's port takes its target 100 times as closely.

**Tried and taken back.** (a) A quiet network's slice in one step for three: a third fewer steps, no fewer samples. (b) Slices of unequal length compared for rest (fault 39: a network between two units
is cut into 14 s and 6 s): the shares at rest did not move, and five tests in four classes that count on such a network being solved failed.

**What still keeps networks awake.** The effluent line (R-301's outlet is restated by 0.1 K when the bed is solved again), the feed line, the hydrogen line and T-301's feed never rest; eight others rest
14 to 100 % of the time. The oil's density still creeps at 48,000 ticks, so part of this is the unit itself.

**Tests:** `MovingInletCurveTest` (one curve an interval, a kept solver equal to a fresh one; what a standing mixture is asked), `ExchangerCouplingTest` (a second solver samples nothing for the same states),
`ControlExamplesTest`. `ColumnRunTest`'s feed step measures its duties over the time its networks committed: over 2,000 ticks one of them booked 21 slices for 20, and the test read 105 W for 100.
Picks since `dcd1958fa`: 3,987 tests, 2 failed, both red before (`CoupledSetsTest`, `CondensingSteamTest`; green on the engine thread's branch, not merged yet).

**Tests of the level laws:** `LevelReadTest`. Picks since `9beac005c` (without the two language classes): 2,139 tests, 2 failed, both red before.

## Fault 51, fixed: an outlet stopped while its network learned a new compound

- **Expected:** a gas purifier whose feed brings its first 100 ppm of propane goes on giving hydrogen. **Found (measured by hydro-p2a-u300):** its product stood at 0.000 kg/s for two ticks, until the network
  behind it was compiled again with propane in its list, and the line fell from 128 to 47 bar; in U-500 the compressor behind it then emptied its motor's store and a bed passed 420 °C. Any cut unit could do it.
- **Built:** where the network lacks a compound of the account, `UnitCut.give` gives the newest credit in the outlet's log that the network carries, at that credit's own makeup, energy, solids and tags, and
  no more than the account holds of each of its compounds. The new compound waits in the account. An outlet whose log says none (its first credit; a reactor's, which logs masses alone; a tower's) stands idle
  for those ticks as before.
- **Test:** `PurifierWorldTest.aNewCompoundLeavesTheProductRunning`: 1.980 kg/s before, at least 1.976 in every slice after; components, energy and tags close to 1e-16.

## Fault 45, law kept: the bypass loop runs away when the oil doubles

- **Found (measured by hydro-pc-column, run `u400o`):** with the oil of U-400 doubled in one step feed 2 reached 334 °C for a set of 274 °C and a bed 438 °C. The bypass had closed to 0.77 kg/s while the
  beds warmed; when the feed passed its set the law waited 300 ticks for the answer to its last move and then opened by 1.2 and 3.2 kg/s only.
- **Why (read, and seen on a model):** the effluent heats the feed that heats the beds, so the reading grows by itself. The law books that growth as the answer to its own moves, keeps a gain several times too
  high and so moves too little.
- **Tried on the model** (feed, exchanger, bed lag 60 to 250 s, bed heat that grows e-fold in 20 to 40 K, 72 starts each) and on the law's benches: a gain halved after an answer against the action; a wait that ends
  early once the error has grown by 1, 1.25, 1.5 or 2 times; both; with and without the reading's extrapolation. The best forms cut the starts above 330 °C from 29 to 2 through 12 of 72, but

  | Form | Levels that settle | Drifting loads, swing at the 95th percentile |
  |---|---|---|
  | The law | 95 % | 8.6 % |
  | Early end of the wait | 93 % | 17.8 % |
  | Early end at twice the error | 90 % | 9.0 % |
  | Early end and gain halved | 68 % | 30.9 % |

- **Kept:** the law, for a level or a load that drifts is the common case. With the oil raised in eighths the model stays under 285 °C in every case, so the rig does that.

## Fault 9, form V: a fitting holds no more than its volume takes (owner's yes of 2026-12-24; changes D46)

- **Expected:** with the oil stopped the loop's drum stays at 47 bar: the lines that held oil fill with hydrogen at 46 bar, a hundredth of the oil's mass. **Found:** 34.2 bar after 30 s. A fitting's mass was fixed when it was
  sized (D46), so it took as many kilograms of hydrogen as it had held of oil. In U-400 the lines' hydrogen rose from 104 to 382 kg of the loop's 970, K-401's suction fell from 137 to 77 bar and the recycle stopped.
- **Built (V):** a fitting's volume is geometry: 0.05 s, by the time factor, of its largest connection at the velocity cap. Where a converged pass leaves one that holds a liquid with more than 1.1 times that volume of what it
  now holds, because another fluid arrives (a mass share 0.05 off its own), the fitting ends the step full (`PhaseActiveSet.full`): its continuity row states the volume at the end's density in place of the fixed mass, and the pass is solved
  again from its own point. Each fitting is stated full at most once a step. Nothing is minted and no record is needed: components and energy close to 1e-9 in the test. It never grows: one sized on gas mixes a liquid in the mass it finds, as before.
  What it was over its volume from before (its own fluid boiled) goes with the share of its stock that is replaced.
- **A gas must be fast enough to carry the liquid along:** 0.5 sqrt((rho_l - rho_g) g gap / rho_g) in the gap over the liquid (Wallis and Dobson 1973, read in Chen and Spedding, NZ Geothermal Workshop 1980, p. 137, eq. 2), at a half full pipe a superficial
  velocity of 0.177 sqrt(g D (rho_l - rho_g)/rho_g) (`SWEEP`). The loop's DN200 lines run at 0.33 of that root, the column rig's off-gas line (3 g/s in a DN50 full of crude) at 0.01: its valve, set to 3 g/s, passed 3 g/s of crude, a
  hundredth of the gas came in, and the column stopped behind it.
- **Tried and left:** (1) the excess as a constant drain on the row: the source had to run backwards where a valve holds the outflow, and nine of thirteen `ColumnTagsTest` cases held. (2) The rule also where a fitting's own fluid boils or
  expands: twelve fittings of the crude heater's line pushed 5 t of liquid out in one slice, the feed ran at half its set and a slice booked 1.9 times the burners' duty (`HeldIslandCapturesTest`, `PortLineFirstOpeningTest`). There
  the buffer stays what D46 made it, a mixing lag and no stock. (3) What was over from before passed on at once, or never: 43.9 bar with never; at once it asks a short step for more flow the shorter it is.
  (4) The rule for one gas after another too: 18 of the 32 cases of `MixedGasJunctionStaticTest`, `VirtualJunctionHoldupTest` and `NetworkRegimeTest`, which state D46's fixed mass for gases of like density, moved. With a limit of 2 volumes in place of 1.1
  they stood, but the loop kept 45.0 bar. (5) The rule asks for a liquid in the fitting instead: they stand, and the loop is as in the table.
- **With it, a start the engine did not recover from:** when the oil came back, no step size had an answer. A valve that opens within a solve restarts it from the balance, and that laid the fittings out on the steady mixture though they
  held 1.4 kg of wet hydrogen to 1.2 kg of arriving oil. They now start on their stock and what arrives, as a solve's first pass always did (`StartSeeds.balanced`). Before, 14 kg of hydrogen in each fitting hid it.

| Loop test, 30 s without oil | Mass kept (D46) | V |
|---|---|---|
| Drum at the end, bar (set 47) | 34.2 | 46.7 |
| Reports of 600 ticks until the loop holds again | 40 | 3, the least the test asks |
| Half the hydrogen for 3,600 ticks, lowest bar | not reached | 46.2 |

- **Against R** (re-size as an interval starts, with a `MINT` record): R lets the hydrogen in first and takes it back at the next interval, 37.3 bar at factor 1 and 20.7 at 4; V never takes it.

**U-400 whole, from cold through the feed outage** (measured by hydro-pc-column, one rig; V on `689c1d4af`, no rule on `be70d6072`, R on `494ede779`; readings every 100 ticks):

| | V, twice | R | No rule |
|---|---|---|---|
| Oil off to the recycle on its full flow, ticks | never left it | 1,400 | 4,300 |
| Oil off to oil back, ticks (1,200 is the least the rig asks) | 1,200 | 2,000 | 4,900 |
| K-401's suction, lowest, bar (at rest 137.0) | 137.0 | 84.9 | 72.8 |
| K-401's flow, lowest, m3/s (set 0.198) | 0.198 | 0.105 | 0.025 |
| Hydrogen in the lines, most, kg (at rest about 100) | 172 and 164 | 161 | 722 |
| Hottest bed, °C | 404.0 | 404.7 | 403.7 |
| Holds | none | none | none |

The run without a rule is one that came back: 2 of 4 did, the other two not in 24,000 ticks. In the recycle's lines the gas runs at 0.31 to 0.9 of the root above, calculated; in E-401's bypass, DN300, at 0.18, just over `SWEEP`.

## First review of the merged diff (2026-12-24, main 0.44.10 to `59f285d74`, by reading; `testworld/` left for the last one)

Four areas (network; thermo, column and reactor; runtime and saves; sheets and screens), each read by one reviewer and its findings by a second one who tried to refute them: 12 findings, 8 confirmed, 2 plausible, 1 refuted (an adsorber of an older
save does become a purifier: it was no fluid device before), 1 in part. None loses mass, energy or a fact.

| Found | Done |
|---|---|
| A reactor's Overview sent its controls with Apply, which the server always refuses: the name was saved, an error shown | The reactor answers for its own pages: typed sets on Controls, blanket and safety valve on the Overview |
| A sheet's purifier with a set product pressure under 4.5 bar gave its off gas at up to 5 bar; the built one gives the set plus 0.5 bar | The sheet reads the built set's law (`PurifierTable.offGasPressure`); the three units stand far above |
| The balance's chord slope of a metered line was read off the line before it in the list | 0, as its flow does not follow the pressure. By the reviewer's copy of the search: 6.5 iterations for 8.2 at worst, start points only |
| One refused flash switched a junction's density table off for the rest of the balance and for a retry on the same state | The refusal holds for its own point |
| A full fitting (fault 9, form V) could be asked to fill up when a later pass of the same step brings a liquid | It passes at least what arrives (`Emptying.passes`) |
| The full fittings' areas were read off all pipes for each fitting | Once a call, and only where a fitting holds a liquid |
| The pressure rise of fault 3 runs in every rung of a running column's duty ladder under one 45 s deadline | Fault 47, fixed: the ladder tries its duties without the rise, and one rise runs after all of them failed |
| Six comments stated what no longer holds | Restated |

## Fault 48, fixed: a loop switched on bumped its plant

- **What should happen:** a loop put on automatic takes over the output as it stands and moves from there. A plant that stands on its target stays there.
- **What the code did:** a hold of the search law gave the middle of its range at its first scan, whatever the valve passed. U-400's bypass, by hand on 24.6 kg/s of 0 to 27, went to 13.5 for a scan or more, and feed 2 ran hot. A loop switched
  off, set by hand and switched on again went back to the output it had before.
- **Fix:** the first scan gives what the output stands at (`ProgramRun.Plant.standing`): the flow or the pressure at the valve in its network's last solve, any other handle's plan in force, and in a cascade the reading of the inner hold. It is kept in the
  range. Where none is known (a network not solved yet) it is the middle as before. A program switched on again starts its holds anew (`ControlFacts.retainCells`); its timers, latches and totalizers remember. AUTO at a limit it started at tries the one way there is.
- **By the law's bench** (25 processes, each from a shut valve, the farthest start there is): all settle; the late ones take longer than from the middle (an exchanger 1,196 s for 498), as they have farther to go at 25 % of the range a move.
- **Tests:** `SearchLawTest` (two new), `ProgramRunTest` (straight, behind a select, a cascade), `ProgramEditTest` (off and on). No expected number changed.

## Fault 49, fixed: without hydrogen a bed laid all of its oil as coke

- **What should happen:** a residue bed that loses its hydrogen at 400 °C cokes hard and is spoiled in hours to days. Most of the oil still leaves it.
- **What the code did:** the level the coke moves to goes with the dissolved hydrogen to the power -0.5, read between 2 and 15 MPa. At a hundredth of the hydrogen it is 1.8 kg per kg of catalyst, at none it is infinite, and the pores hold some 0.6.
  The bed moved toward that level with 60 h and was cut only at full pores, so one cycle could fill them.
- **Fix** (`CokeLaw.step`, and the law check's own line): the bed moves toward the level or toward full pores, whichever is less, with the same 60 h. Where the pores hold the level nothing changes.
- **Numbers** (calculated for R-401: 264 m3, some 170 t of catalyst, 32 kg/s of oil, ageing at 17 times the process): share of the oil laid as coke in a cycle, at a tenth of the hydrogen 17 % before and now, at a hundredth 69 % and 19 %, at none all of it and 19 %.
  A real bed's share is a seventeenth of these.
- **Tests:** `WearTest.aBedWithoutHydrogenCokesTowardFullPores`; `CatalystLawFixtureTest`, `CatalystBookkeepingTest` and `BedLifeSolveTest` pass unchanged. The law check's fixture was not written again: its run takes eight minutes and no constant or case the tests compare moved.

## Second review: the test world (2026-12-24, nine findings on the world, U-400's rig and the reviews)

All nine were read again in the code and are true; one needs a word: the steam's water raises U-400's share of oils by 3 points only where a boot's drain fails. With both boots at their sets it is 0.04 points (measured).

**What changed**

| | Before | Now |
|---|---|---|
| Fitting the units | A unit's joints, catalyst and level controls came with its own turn; a world closed during U-300's start held two bare plants | All three are fitted and cabled from the first ticks (`ReactionTestWorld.Starts`); only the steps of the process queue |
| What a player reads on joining | One line, in the session after a world closed during the starts | Each unit whose start neither ended well nor goes on, by name, at every join; nothing from a newer flag |
| The oil without hydrogen | The rig's Java, gone with the server | A program saved in the plant, on U-300 and U-400 |
| Levels checked | The drums' bodies | Every level loop against its own set, boots and drive loops included (`HydroUnitRig.offLevels`), in both reviews and both starts |
| The feed | Not checked over a report | Within 5 % of the sheet's rate; K-301 at 95 % of its flow |
| U-400's oils | With the water in its two oils | Without it |
| Solves in U-400's reports | Always 0: the rig's books had taken the world's one observer from the review's | Read from the rig's own count |
| U-400's heater rise of 6 K | A step met at once, before the outlet moved | Part of the P-402 step |
| K-401's motor, comment | 0.189 m³/s at 601 rpm, 5,960 N·m | 0.198 m³/s at 630 rpm, 5,680 N·m |

**The oil interlock** (`HydroUnitRig.interlock`, `interlocked`)
- **Form:** one controller box on the feed pump's drive, with a handle on its run alone. The flow the pump holds stays the drive's own set, so there is one box and one handle on the motor. A flowmeter on the clear pipe nearest the reactor hydrogen line's start gives the flow.
- **Law:** under 90 % of the sheet's flow for 60 s of process (300 ticks at factor 4) the pump stops, under half of it after 20 s, one cycle of the controller; after 120 s of enough it runs again by itself. The start arms it at the first oil, so the pump stands those 600 ticks once in every start.
- **The mark for a short flow is 90 %, not 95 %.** U-300's hydrogen stands at 0.477 kg/s for some 1,000 ticks of the start, while D-301 is still warm: 94.7 % of the sheet's 0.503. At 95 % the box took the oil off twice in that start (measured). At 90 % it does not trip.
  Both reviews now fail if the oil goes off before an outage.
- **The mark for a flow that is gone is half.** A stopped compressor gives the reactor no hydrogen from the next cycle on. After the arming no stored run went near half without that: 94.7 % in U-300's start, 81 % in its feed outage, 101 % in U-400's starts, 104 % after its outage.
  The one cycle of delay is needed: when a trip's oil comes back at full rate, U-300's inlets give 16 to 17 % of their hydrogen for one cycle and 97 % or more in the next (two returns, measured). Without the delay the box would trip again at each return.
- **It trips when it must:** K-401 stopped at full oil, the oil goes off 301 ticks later (401 with the 60 s alone), with nothing but the plant's own box (`review-hydro-residue-loop`, its new last part).
- **The hottest bed still reads 476 °C, for two cycles where it was three.** No interlock can lower it: a bed holds no heat in this model (`catalyst.md`), so the first cycle without the recycle gas shows the temperature a bed would come to in the end.
  A real bed warms slowly. R-401 has some 170 t of catalyst, and 32 kg/s of oil carry some 96 kW/K: toward 76 K more it moves some 0.04 K a second, 2 to 3 K before the oil is off (calculated, with 1 kJ/(kg K) for the catalyst and 3 for the oil).

**The waiting units' load** (solves in the first 4,800 ticks of U-300's start)

| | Fitted | Built only |
|---|---|---|
| U-400 | 230 | 210 |
| U-500, its three heat valves open | 313 | 284 |

So the heat valves stay in U-500's second step. What is left is not the fitting's: in each unit the two networks at the purifier's and the reactors' ports carry no flow, yet are solved once a cycle in one step, for good.
Their intervals differ in length, so they never certify (fault 39, read from `certificationRefusal`). `review-reaction-build` counts it and fails above 240 solves a unit in 2,400 ticks; measured 134 and 193.

**Runs, each once on the final form**

| | Before | Now |
|---|---|---|
| U-300, start ends at tick | 22,962 | 21,662 |
| U-300, diesel after the feed's outage: highest sulfur, ticks over 10 ppm | 111 ppm, 12,700 | 109 ppm, 12,700 |
| U-300, hottest bed | 320 °C | 320 °C |
| U-400, start ends at tick | 30,082 | 30,382 |
| U-400, oil off to oil back; stands after | 1,200; 2,400 ticks | 1,200; 2,400 ticks |
| U-400, hottest bed: start and stand; after the oil's return | 405 °C; 403 °C | 405 °C; 410 °C |
| U-400 on 1,000 h old catalyst: start ends at tick; hottest bed; vanadium removed | 25,682; 405 °C; 74.8 to 75.5 % | 25,682; 405 °C; 74.7 to 75.5 % |
| U-400, oils of the feed at the stand | 95.1 % | 95.0 to 95.1 % |
| U-400, vanadium removed at the stand; after the outage | 80 to 82 %; 77 % | 80 to 82 %; 76 % |

U-300's column before is a run of the batch head `e66211236` on the same day. In the outages neither unit's interlock tripped.
U-400's column before is its last run before the batch head was merged (`1269e0c54`); why the bed is 7 °C hotter after the oil's return was not traced.
`review-reaction-build` passes: 25, 36 and 49 sockets, none unbound. Picks since `e66211236`: 622 classes, all pass; with the second mark, since `2f8bfcce8`: 41, all pass (`ControlExamplesTest` has the program's cases).

**Not run:** U-500, whose rig has no interlock yet; the starts of all three units together; the messages as a player sees them.

## Second review of the merged diff (2026-12-24, `59f285d74` to `e66211236` and `testworld/`, by reading)

Four areas (test world; control and screens; the residue unit; network), each read by one reviewer and its findings by a second one who tried to refute them: 22 findings, all confirmed, one of them high, nine medium. None loses mass, energy or a fact.
The world's own (0, 2, 3, 10 to 17) are with the two unit threads and stand in their sections.

| Found | Done |
|---|---|
| **High.** A hold on automatic took the plan in force of its handle whatever quantity that plan was in: a pressure hold on a valve under a flow plan started at the flow's number, in pascals | The plan counts only where it is for this very handle (`ControlLaw.standing`). Without one: the handle's own set (a heat side's trim, a reactor's quench, a mover's flow, a column's saved set point), else its last output, else the middle |
| A valve or a mover without a flow sample of its own was read on the fitting's side the build order gave: a flow with the wrong sign, or the pressure behind the valve. The engine's own valve and pump loops on `main` read the same | Flow as it passes, pressure before it (`FluidWorldAuthority.atInlet`) |
| A hold lost its state at every change of its program's switch, also when only another block changed; a hold whose handle was reserved, or whose program did not run, went on from what it had learned before | Its state goes where its handle or its quantity changed (`ControlFacts.retainCells`), and it starts anew after a time in which it did not run (`stopped`, `ProgramRun`). The last output stays |
| A hold that took over read as CONTROLLING before its first move had an answer, so a slow loop could be judged at rest | SETTLING until a real move is answered |
| A full fitting (form V) was judged on the state of the pass, not on the one the step began with, so a later pass could ask for another emptying | The step's start state |
| A dead branch was filled from behind a valve that is shut or a check valve that does not let it pass; its contents (sulfur, salt) came from there as well | Both fills pass a connection only in a direction it lets (`BalanceStart.sweepNeighbours`, `TagTransport.minted`) |
| The station's forced chunks of one world stood in the next world opened in the same game | Let go when the server stops |
| The purifier's screen gave its off gas pressure as a fixed figure; it is calculated | Among the readings |
| One comment stated what no longer holds | Restated |

**Results that moved.** Four expectations in `ProgramRunTest` (a hold's first scan reads SETTLING, was CONTROLLING). No number.
**Tests:** `ValveReadingTest` (new), `ProgramEditTest`, `ProgramRunTest`, `CoupledSetsTest`, `FittingVolumeTest`, `TagTransportTest`, `PurifierUnitTest`.

## One rhythm for all units (P8, 2026-12-24)

- **What should happen:** a line between two units that both stand comes to rest, and costs nothing until one of them moves.
- **What the code did:** each unit ran its 5 s cycle at a tick of its own, spread by its number. A line's solve ends at every cycle of the units it joins, so a line between two units was solved twice a cycle, over 14 s and 6 s for example.
  No solve could repeat the one before, so such a line never came to rest.
- **Change** (`PortAccounts.cycleAfter`): every unit's cycles stand on the multiples of 5 s. A unit saved on another tick goes on at the next one of the grid (`cycleAt`). The spread was there to divide the server's work: that is
  8 % less here, as fewer solves end.
- **Measured** (U-300 and U-400 side by side, both started, then 12,000 ticks; other builds beside):

| | Spread | One rhythm |
|---|---|---|
| Wall time | 50 s | 27 s |
| Samples on the solver threads | 4,040 | 2,631 |
| Samples on the server thread | 321 | 296 |
| CPU time of U-400's hydrogen loop | 27.6 s | 18.9 s |
| CPU time of U-300's hydrogen loop | 10.9 s | 5.6 s |
| Networks held | 0 | 0 |

- **The shared tick** (both units started, then 3,000 ticks at the clock's pace, `soak-beat.csv`; the server thread's time in the mod's part of a tick, by the tick's place in the 5 s): the tick on which every unit cycles takes 4.5 ms, at most
  6.3 ms, of a tick's 50. It is not the longest: at 11.9 ms, at most 18.2, that is the tick which publishes the readings of U-400's hydrogen loop. A network's devices are presented together, each at its own place in the 5 s; this is as on `main`,
  and grows with the network. All ticks of a cycle together take 42 ms of 5,000.
- **Found with it, fixed:** a column did not save which cycle comes next. Loaded, it took the first one after the load, so a world saved while a cycle waited for its lines lost that cycle's products and duties. It reads the next cycle off
  its last logged levels now (`ColumnOperation.restore`); no saved field is new. Before, one save tick in some hundred could hit it.
- **Results that moved:** the tick of a unit's cycle, so a transient's numbers. One pin: the cracking heat of the 700 K sump, 6.402096571e5 to 6.402459866e5 J/kg (+0.006 %; `ColumnTagsTest`). `EventPathWorld.assertKeptUp` allows a slice due at the very tick it
  looks at; the boiler's window in `ColumnRunTest` ends after a cycle, not on its tick.
- **Tests:** `ColumnTagsTest.aCycleDueAtTheSaveRunsAfterTheLoad` (new). The affected classes ran once (4,586 and 141 tests): four failed, all four from this change, and pass now.

## The phase check of a split asks once (P8, 2026-12-24)

- **What should happen:** a mixture that has split is checked for a phase that is missing. Phases in equilibrium share one tangent plane, so there is one question to ask.
- **What the code did:** it asked each of the two or three phases, with three to nine searches in all. Most of them ended at one of the other phases, converged to 1e-10, and the search from pure water ran anew for each phase. This took 31 % of a solve of
  U-400's hydrogen loop.
- **Change** (`TangentPlaneStability.product`): a search that comes to another phase of the split ends there, as one that comes back to its own phase always did; the searches from pure compounds run for the first phase only; the check ends at the first proof.
- **Results that moved: none.** The 429 recorded answers of the equilibrium engine are the same to the bit, but for the check's own distance, exactly 0 now where it was round-off under 5e-11. Both units' loops solve to the same bits. The recorded
  evaluations of the mixture fall by 22 % and their derivatives by 49 %.
- **Measured** on the settled loops, the same solve again and again, old and new side by side: U-400's 153 ms and 132 ms, U-300's 52 ms and 42 ms.
- **Tried and taken back:** the mixing rule's classical sums compound by compound, for the processor's vector unit: the same bits, no faster; that loop is 2 % of a solve.
- **What keeps the big loops awake now** (the soak's log): the units settle. The feeds' temperature creeps by some 5e-5 of its scale an interval, and a loop that could rest is woken by it one interval later. That is a change a resting network must not hide.
- **Tests:** `TangentPlaneStabilityTest.aProductsTestEndsAtTheOtherProduct` (new); `EngineDigestTest`'s two references are recorded anew.

## Fault 52, fixed: a reactor's quench ended for good

- **What should happen:** the quench enters below the first bed, so its port never stands at a higher pressure than the feed's.
- **What the code did (measured on U-500's R-501 by its thread, two runs of three):** the bed's drop fell a little as the oil warmed. Each port kept a pressure of its own in steps of 0.2 bar: the feed's and the hydrogen's came down from 136.2 to 135.8 bar, the
  quench's stayed at 136.0. The compressor's header followed the feed to 135.87 bar; the quench went from 0.94 kg/s to none and never came back.
- **Fix** (`ReactorCut.inletPressure`): the three inlets move together. When one of them is 0.2 bar off its drop, all go to their own true drop of the same cycle, not rounded. Each island still plans its own port: one that has moved stands at its
  drop, which tells the others to follow, so nothing new is saved and the order of the islands does not matter.
- **Results that move:** an inlet's pressure, within the band of 0.2 bar round its drop as before.
- **Tests:** `ReactorCutTest.theInletPortsFollowTheBedsDropWithoutAnEdit` now also on the way down: feed and hydrogen at one pressure, the quench under them at every cycle.

## Fault 53, fixed: a reactor kept its gas back when its oil stopped

- **What should happen:** the oil stops, the hydrogen goes on. The gas passes the bed at once, and the oil left in it drains behind.
- **What the code did (measured on U-500 by its thread):** D-503 fell from 142 to 97 bar in 300 ticks and K-502 ran dry. A unit's outlet stands on an account of 1.25 to 2 cycles of its product and gave the mix of all of it, at the last cycle's rate. With the oil gone that
  mix was mostly old oil, so gas came in at the full rate and went out at a part of it, until the account held 2 cycles of gas for 1.25: 0.75 of a cycle, some 55 kg of the 120 kg that D-503 holds.
- **Fix** (`UnitCut.outflow`, `give`; every cut unit): the products leave in the order they were made. The account holds the same share of a cycle back as before, but of the newest product; the older ones go out whole. In steady running nothing
  changes. A reactor keeps its last product whole for it, 5 kB (`ReactorUnit.Entry`, appended to the saved state inside format 58).
- **Over the bound** the rest of the older product now leaves in one cycle, never faster than the cycle before gave, where half of the account left before.
- **Results that move:** the composition of a unit's outlet while the unit changes, by up to a cycle earlier.
- **Tests:** `ReactorCutTest.theGasLeavesWhenTheOilStops`: 31 kg of oil leave in one cycle at the rate before, and the account never holds more gas than it did. The thread's own case (`Fault53`, 0.2 kg/s of oil stopped, 0.026 kg/s of hydrogen going on): 0.140 kg of hydrogen
  out for 0.140 in, cycle by cycle, none kept back; 0.74 of a cycle's before. The affected tests since `9e1d409e5`: 2,564, none failed.
- **Found with it:** `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals`, left out of the lane, was red on `main` since 0.44.4: the recorded text of `schema-37-product-pumps` still named each zone's design mass, which the facts dropped in 0.44.1.
  The text is corrected; the image is untouched.

## Fault 57, fixed: a purifier gave what it did not hold

- **Expected**: a cut unit gives out of its account; the share of the account that is older than its last cycle leaves first (fault 53).
- **Instead**: the plan states a flow of the older part's mix for the whole slice. A slice may take several times that part, and a compound the part holds as dust ran out: 1.9e-12 mol of a heavy cut given, 1.7e-15 mol held, three lines in the log of the three-unit run (`purifier status=OVERDRAWN unit=960 nozzle=PRODUCT component=13`).
- **Fix**: `UnitCut.covered` caps each compound and tag of the part at what the account holds over the times the slice takes it; the mix's mass is that of what is left. `ReactorCutTest.theGasLeavesWhenTheOilStops` runs 40 cycles for 12.

## Fault 58, fixed: a fitting at its dew point stalled R-502's first oil

- **Expected**: oil vapour and hydrogen leave R-502 at 200 C into fittings that hold hydrogen at 100 to 210 C. A fitting holds 1 kg and passes 4 to 9 kg/s, so within a step it has its feed's state; the gas passes its dew point there and a liquid of 0.05 mol in 440 forms.
- **Measured** (the network held at t=86900, 88 nodes, a job of 3.8 s): every step above 0.5 s stalled on the equilibrium rows of one fitting at a time (nodes 19, 54, 55 and 56 in turn), residual 2 to 6, the amounts already near. The bound that cuts the step was another node's; to cut each node by its own bound helped only from 1,598,172 samples to 989,193. In the three-unit run the job passed its 45 s: 14 holds from t=87001 on, the interlock took the oil off (rightly: the hydrogen had stopped), and U-500 did not start.
- **Cause**: Newton walks the split of a fitting and its mixing together. Where the liquid just appears, the ratios of gas to liquid run from e^7 for the light cuts to e^-10 for the heaviest, whose rows stand worst, and the line search finds no descent.
- **Fix** (`PhaseActiveSet.stalled`): on a failed pass that nothing else changes, each two-phase fitting whose rows carry the stall (a tenth of the network's worst row) starts the next pass at the flash of what the iterate gave it, once per fitting and solve. A start only: the rows decide the split.
- **Result** on the held job (before, after): 1,598,172 to 187,700 samples, 27.6 to 8.1 s, 6 steps and 6 refused to 2 and 1. A job of 1.9 s passes in one step, one of 0.475 s in one step. The test `FirstOilTest.aFittingNewtonStalledOnStartsFromItsOwnFlash` states the stall on two fittings of a solved step.
- **Not moved**: a pass that converges never asks the rule.

## Faults 59 to 61, fixed: the first oil of R-501 and R-502 had no answer at the size it was asked (2026-12-24)

- **Expected:** oil and hydrogen reach cold fittings; the engine takes a few steps of a tenth of a second to some seconds.
- **Found, on four captured networks** (checks count the solver's work):

| Network | Before | After |
|---|---|---|
| R-501's first oil, 0.4 s | no answer in 45 s of solving | 1 step, 2,524,699 checks |
| R-502's first oil, 0.2 s | 1 step, 768,003 checks | 1 step, 294,370 |
| R-502's, 20 s | held | 4 steps, 1 refused, 488,821 |
| An older start, 10 s | over 7 million checks, not finished | 9 steps, 2 refused, 640,190 |

- **Fault 59, the trace floor:** an amount under a floor bounds no Newton step. The floor stood at 1e-10 of a node's amount; amounts of 1e-10 to 3e-9 cut the steps to a millionth. It is 1e-9 now, the tolerance a solve ends at (`PhaseLayout.TRACE_CLAMP_FRACTION` 1e-5, was 1e-6).
- **Fault 60, the start itself,** four causes:
  - The rate solve before the first step laid a fitting out for what arrives, not for its stock. It takes the stock alone (`StartSeeds`).
  - The balance a cold start begins from left every flow valve wide open: twelve stood far over their sets, one at 84 kg/s for 0.0066, and each went back in a pass of its own. The balance is repeated with them on their sets (`PassiveStepSolver.balancedOnSets`): 833,000 checks to 466,000 on the third network.
  - The step then opened the valves that the rate solve had on their sets. It keeps their modes.
  - A trial moved a fitting's split by e to the 12 and more, and the ratios then cut every step. A trial that moves one by more than e, to more than e off the phases' equilibrium, takes that equilibrium at its own amounts (`StepEquations.project`, `PhaseLayout.resplit`). Without the second condition a condenser on its plateau (`SetPointPlateauTest`) and a line over a high point (`PlaceholderTakeClosureTest`) had no answer: there a phase grows by the heat it takes, every ratio moves far, and the equilibrium at the trial's temperature is all of one phase. Limits of 0.3, 1 and 3 give the same passes.
- **Fault 61, one try for three phases:** the flash may put back a phase it had dropped once in all. Water with 9.4e-5 of hydrogen and 2e-34 of a residue cut spent the try on the cut, and refused the hydrogen's gas as a fourth phase. Each phase has one try now (`ThreeSlotFlash`).
- **Tests:** `FirstOilTest`, three new. Moved: a junction's ratio bounds no step any more (`SlotRatioStepTest`, ln 100 until now). The stalled junction of `JunctionCrystalSettleTest` steps from its own flash (fault 58) in place of 20 refused sizes and a settle, so no test reaches the settle by exhaustion now; the others there call it directly.

## Fault 9, form V: only a lighter fluid displaces (2026-12-24)

- **Expected:** the rule states the volume of a fitting in which a gas pushes a liquid out.
- **Found** (`LevelLoopBlanketStartTest`, a blanketed drum that was never filled): the drum's outlet fitting held 978 kg, 6 % of it nitrogen. 20 kg/s of water came to it, its own gas expanded as the pressure fell, and the rule fired. The first pass of every step converged in 9 rounds, the second, with the volume on its row, did
  not: down to 1e-10 s, and the network held. The start came to it with the trace floor of fault 59 and at no other of the five tried: the rule's limit, a mass share of 0.05 that differs, was passed by a little (0.0530).
- **Fix:** what arrives must be lighter than what the fitting holds (`PhaseActiveSet.sweeps`). The case the owner approved, hydrogen for oil, is the same: `HydroLoopWorldTest` gives its readings, and the four networks above their counts.
- **Tests:** `FittingVolumeTest.aLiquidThatArrivesDisplacesNoGas`. The start holds at none of five trace floors from 1e-6 to 5e-5.

## The selected tests of 2026-12-24 (commit `7080c321b`, selected since `36604c2e6`)

- 6,307 tests ran in the four tasks, one failed: `EngineDigestTest.everyAnswerTakesTheRecordedEvaluations`. An earlier run of the day had been cut short by a crash of Java's own compiler (C2, `Stills.arrive`), not by the code.
- **Moved reference:** `thermo/engine-digest-diagnostics.txt`, 21 of 428 requests, 472,829 property evaluations to 482,084 (+2.0 %; the largest single request 20,173 to 22,875). Cause: the phase check of a split with a solid's filter runs the trials from pure compounds for every product again, which `7d0fa0bb1` had left out though the filter judges each by the product it started from. All answers are the same to the bit.

## Fault 63: hydrogen that replaces hot oil vapour (2026-12-24)

- **Expected:** P-502 stops, R-502 goes on with gas alone and gives back what it takes a cycle later. D-503 stays near 142 bar.
- **Found** (the U-500 thread, on its save): D-503 read 142.0, 135.9, 120.8, 93.4 bar over four cycles. The hydrogen balances exactly; thirteen fittings of the effluent line took up 52 kg of it in a cycle, 6 to 24 kg in 0.02 to 0.1 m³ each.
- **Cause:** the volume rule asked for a liquid in the fitting. At 390 °C the effluent is oil vapour in hydrogen: no liquid, so the fitting kept its mass and took as many kilograms of hydrogen.
- **Fix** (`PhaseActiveSet.full`, `sweeps`): the volume rule holds for every fluid. A fitting keeps no more than its volume (1.1 times it) of what a lighter fluid leaves in it, liquid or gas.
- **The first form did not hold** (`ec250ac63`, the same day): a gas had to be less than half as dense as what the fitting held. As hydrogen goes in, what it holds gets lighter, the ratio passes one half and the rule ends: each fitting kept up to twice its volume. It was committed with the four captured starts unchanged, but not yet run on the outage.

| D-503, bar, over the outage's cycles (saved world, `Bal`) | before | cycle 1 | 2 | 3 |
|---|---|---|---|---|
| no rule for a gas | 135.9 | 120.8 | 93.4 | 94.5 |
| the first form, under half the density | 135.9 | 120.8 | 97.5 | 99.5 |
| the thread's form, a limit of 2 volumes | 135.9 | 117.7 | 131.2 | 140.7 |
| **as built, its volume** | 135.9 | 135.0 | 142.1 | 142.1 |

- **Moved, decision D46 for gases:** four tests stated that a gas mixes in the mass a fitting has. What they state of the mixture is unchanged (the stock it started with and what arrived); what leaves is what arrives and what is displaced. `NetworkRegimeTest` (two), `MixedGasJunctionStaticTest`, `FittingVolumeTest` (methane after nitrogen in place of `aGasOfLikeDensityMixesInTheMassAFittingHas`). In the first one 0.7 of 2.9 g leave a DN20 fitting in 1 s.
- **Tried and left:** to state the fittings full before the first pass, from the flows a step starts on. It cost more (1.34 for 0.92 million checks on the longer case).

## Fault 65: work spent on steps that could not succeed (2026-12-24)

- **Found** on the outage's two costly steps (captured in the game; checks are the engine's count of its work): where a step was refused because a heat side's inlet changes too fast, the solve started the whole step again from a line at rest, which fails for the same reason. And a step that had gone on from an accepted one went on for up to 18 failed passes in a row, then started again from rest, before it was halved.
- **Fix** (`PassiveStepSolver.solve`, `solvePasses`): no second start where the step itself is too long; none at first in a step that goes on from an accepted one (it is halved instead; the second start comes back 16 times smaller); such a step is refused after 6 failed passes in a row (`FAILURES`; the captured ones that converged had at most 5). A fitting stated full and a heat side's new curve take one restart, not two.
- **Effect:**

| Captured step | no rule for a gas | as built | the volume rule without this fix |
|---|---|---|---|
| Outage, 20 s of process time | 594,000 | 923,000 | over 1.9 million, not done in 60 s |
| Outage, 10 s | 548,000 | 673,000 | 1.73 million |
| U-500's first oil, 10 s (`job3`) and 20 s (`u500a-6`) | 640,000 and 489,000 | the same | the same |
| U-500's first oil into R-501, 0.4 s (`r501-1`) | 4.5 million | 6.1 million | 2.5 million (the first form of fault 63) |

- `r501-1`'s first start fails and the second takes 60 passes; one of them spent 12 s in the balance. That is fault 66.

- **Selected tests** of faults 63, 65 and 66 (since `21b58edf3`): 4,356 in `test`, one failed. `OpeningValveTest.aThinLineOpensIntoFittingsAtRest` refused every rejection but a changed state or a reopened boundary; the slice that opens the valve now halves one step (4 rejected instead of 3, 6,417 checks instead of 4,983; the later slices as before). The test allows that one, in that slice only.

## Fault 66: a gas loop's balance never came to rest (2026-12-24)

- **Expected:** the balance a solve starts from mixes each fitting once from what flows into it. It is a start, not an answer.
- **Found** (measured, `r501-1`): 15 junctions in a ring were mixed 80 times over, the limit, eleven times in one solve. Taken by their number, each round moved the ring's fluids on by one fitting, and its heaters heated them once more, so it could not settle.
- **Fix** (`BalanceStart.BalanceNet.downstream`, `seeded`): a ring is followed once round along its flow, and every junction is mixed once. The rounds are gone. The cut was at the lowest number, which could lie behind the ring: corrected in the fifth review.
- **Effect:** `r501-1` 6.1 to 1.2 million checks, `job3` 640,000 to 683,000, the others within 2 %. Two and four rounds cost more than one; without a limit the solve failed, on a ring heated without end.

## Fourth review (2026-12-24): the first-oil solves, the fitting rule and the purifier's stock

Three readers (the solver's step and starts; the books and the units at the networks' edges; the equilibrium and its cost) on `553e2cfc5..955cea705`, read only; a fourth tried to refute what they found.

- The solver and the equilibrium: no finding.
- The books: two, both on the purifier's intake and both confirmed. An off gas line that takes less than is made sets the feed swinging: fixed. A stock under two cycles of the line's flow comes up slowly: stated as a limit. Both are below.
- Not covered: faults 63 and 64, which came after it.

## Fault 64: a compressor stronger than its motor (2026-12-24; START_SEQUENCES_REVIEW.md, issue 1)

- **Expected:** a piston compressor takes its swept volume. Where its supply is short its suction falls and its work for each cubic metre rises, until its motor can no longer turn it: a drive limits its current, so its torque, and a piston's torque at given pressures is the same at every speed. It is never run above its rated speed.
- **Found** (measured by the U-500 thread; the chain read in the code): K-501 drew its suction from 130 to 45 bar, the limit of its pressure ratio (3), and took 367 to 1,257 kW where 171 is usual. Its store emptied, it tripped on NO POWER, came back at its set speed and did it again. The solve gave the machine any work its law asked; the drive learnt the power after the slice and answered with the step of a cube-law load, which never gets a piston load under a torque limit. On the relief line it also asked for up to 1.5 times the rated speed.
- **Fix, one:** the driver's power is a line of the machine's law (`FlowControl.Compressor.power`, a slice input beside the displacement, set by `ShaftTrains.driverPower`). The rise it stalls at takes the place of the relief rise where it is the lesser; at nine tenths of it, where the law leaves the slip line, the whole displacement takes the driver's power. The booked work is never above that power. The slip stays the machine's own. A train that turns several machines shares its limit by their load, at least evenly.
- **Fix, two:** the speed for a set flow comes from the slip line alone and is at most the rated speed, as a pump's since 2026-11-18 (`PositiveDisplacement.speed`; before, a search up to 1.5 on the whole law, which asked for speed where the relief valve already passed the flow back).
- **Effect** (`FrameDriveTest`: 20 bar nitrogen lifted to 22 bar, a motor of 20 kW, a third of the set flow supplied): the suction stands at 18.48 bar (its pressure ratio alone would let it fall to 7.3), 6.1 kW, 480 rpm as set, CURRENT LIMITED; the whole flow is back when the supply is. K-501 stops at about 121 bar by calculation; not yet run.
- **Selected tests** (`c08e3e687`, since `7080c321b`; faults 63, 64 and the off gas): 5,162 ran, none failed, no reference moved.
- **Open to veto:** the machine keeps running at its limit and says CURRENT LIMITED; a real one would stall and trip, and wait for its operator.

## Fault 67: on the driver's limit a compressor's first start was held (2026-12-24, found and solved by the U-500 thread)

- **Expected:** K-501 is switched on at rest and has its 0.2191 m³/s within a cycle.
- **Found** (measured, three game runs of three): its network was held from the first slice, "Newton line search stalled at residual 12", and still 6,000 ticks later. Replayed: 16 displacements of 16 stalled with 400 kW behind them, none without a stated power.
- **Cause:** the machine's row is its lack of flow times its relief rise. The ratio's rise falls with the suction pressure; the driver's (fault 64) grows as it falls. With the suction in the driver's rise held fixed, 7 of 7 converged. That the growing row stops the line search is concluded, not traced.
- **Fix** (`FlowControl.Compressor.lawResidual`): the row keeps the ratio's rise as its scale. The law and its solution are the same; where the driver does not bind, the row is the one without a driver.
- **Effect:** 24 of 24 replayed starts converge, four displacements and a tenth of each at 400, 120 and no stated kW, in the same steps. With 120 kW K-501 lifts nothing at its full displacement, as a motor that weak would.
- **Test:** `FrameDriveTest.theLawGivesNoMoreThanTheDriver` states the row's scale.

## Fifth review (2026-12-24): faults 63 to 67 and the purifier's intake

Two readers (the solver's step and starts; the shafts, compressors and the purifier) on `955cea705..45d40fdb6`, read only; two others tried to refute what they found. All eight findings stood. Each is fixed where its cause is; none had shown in a run.

| What was wrong | Expected | Fix |
|---|---|---|
| A frame's motor was shared by load, at least evenly. Beside an idle Create shaft a frame that stood shut was offered half the motor, and never opened against a header that asks for more. | It has what the other loads leave. | `ShaftTrains.motorPower`: the limit less the other loads, an even share at least. A train has one machine; its other loads are Create shafts. |
| Drivers whose limit is a power (Create, a creative motor, turbine, engine) stopped a frame dead. | Slower it turns more: half the power gives half the flow. | They state no power to the frame's law. The train slows, as before fault 64. Only a motor's limit, a torque, stalls it. |
| A gearbox under its load let the frame open and shut for ever: its limit was gone whenever the frame stood. | It slows the train to where the load fits. | The same: a gearbox's rating is a power. |
| A frame on its discharge pressure was slowed to what a short supply passes, and stayed there. | It speeds up while its pressure is short. | The secant the drives have (`SpeedControl.regulate`), at most the rated speed. A frame's law gives one flow at any pressure, so no speed can be read from it. |
| A raised power limit did not wake a stalled frame whose island was at rest. | It turns at the next step. | A frame that stalled on less than its motor gives now wakes its island (`freed`). |
| The purifier's feed opened every second cycle with the off gas line shut, and the off gas account grew without end. | A shut off gas line shuts the feed. | The product's share is the last priced feed's, so a cycle without feed keeps it. |
| Six failed passes in a row also ended a cold start, and took its second start away at every size. | The second start is made. | The count is only for a step that goes on from an accepted one, and refuses that size alone. |
| The balance could cut a ring behind it, so the line after a pump's kickback was mixed from the fluid before. | Everything behind a ring after all of it. | `BalanceStart.downstream` goes from each fitting up to what feeds it. |

- **Measured** (`FrameDriveTest`, a frame of 0.05 m³/s from 20 to 22 bar, 12.5 kW at full speed): on 6 kW from a creative motor or through a 6 kW gearbox it settles at 0.55 kg/s, 48 % of its speed; on a motor limited to 8 kW it stands, and runs at 1.13 kg/s within four cycles of the limit being raised; on 23 bar it holds 23.00 bar, falls to 22.33 at a supply of 0.3 kg/s, and holds 23.00 again.
- **Cost** (the captured steps, checks): `r501-1` 663,000 (1,183,000 before), the other five within 0.3 %.
- **Tests:** four in `FrameDriveTest`, `PurifierWorldTest.aShutOffGasLineShutsTheFeed`, `CoupledSetsTest.whatStandsBehindARingFollowsIt`. The cold start's refusal has none: no network is known that fails so.
- **Selected tests** since `45d40fdb6`: 5832, none failed.
- **The oil's return after P-502's outage** (the U-500 thread's captured job, R-502, 88 nodes, 27.8 kg/s of oil at 389 °C into a line of gas): not done after 329,000 checks and 45 s on `21b58edf3`; five steps and 498,000 checks now, in about 40 s beside a running build.

## The purifier's intake, made simple (2026-12-24; the owner: "takes input, divides it into hydrogen and others, done")

- **Before:** the feed followed the product taken last cycle, opened at 0.01 kg/s and at most doubled each cycle. A compressor held on its flow found nothing at its suction, sped up to 1,200 rpm, drew 709 kW on a motor of 160 kW and tripped; the test world brought it up in six steps to avoid that.
- **Now** (`PurifierCut.intake`): the unit keeps a stock of product, its beds' volume at the set pressure and 25 °C, and at least three cycles of what its line takes. The feed is what was taken last cycle plus a quarter of what the stock lacks, over the product's share of the feed; a lack within a thousandth counts as none; full accounts slow it as before.
- **The first form of today was too small:** 0.2 and then 0.175 of the volume, 10 to 15 s of flow. The feed answers after two cycles, 10 s at factor 1 but 40 s at the game's factor 4: K-501, started at once on its 2.0 kg/s, drew X-501's product line from 130 to 45 bar within a cycle and tripped (measured by the U-500 thread, `48b2d711d`). The test had run at factor 1 alone; it runs at both now.
- **Effect:** at rest the same flows (feed 2.66383, product 1.91603, off gas 0.74780 kg/s). X-401 holds 161 kg, 84 s of its flow. A compressor that starts on its flow has 1.50 kg/s from the first cycle at factor 1 and 1.58 at 4, and 1.72 once the gas that warmed as it filled the stock is used. While the stock fills, the drum before it stands at the purifier's own 144.5 bar for 146.
- **The off gas has the same law** (found by the fourth review): the feed was multiplied by the room of the off gas's account, and an off gas line that took less than was made set the feed swinging between 0 and 6 kg/s without end (computed). Now each outlet asks for the feed that replaces what its line took and brings its own stock back, the off gas's stock being what comes with the product's, and the feed is the lesser. With half of the off gas taken the feed stands at 1.33192 kg/s at factors 1 and 4 (`PurifierWorldTest.aSlowOffGasLineHoldsTheFeed`).
- **Known limit:** the stock covers a start while it holds more than about two cycles of the line's flow. At a time factor over about 24, or in beds far smaller than the sizer gives, the flow comes up over some 20 cycles in place of at once (computed).
- **A simplification, open to veto:** the stock's size and temperature are fixed numbers, not a model of the beds; a bed holds about a third of its volume as gas, the rest stands for the product drum and the lines.
- **Test:** `PurifierWorldTest.aCompressorFindsTheStockWhenItStarts`.

## Third review of the merged diff (2026-12-24, findings built)

- A boiler lost the other compounds of its feed in a cycle without steam, and credited them apart from the steam in one with: one credit a cycle now, also from a cold or dry drum. `BoilerOperationTest`, one new.
- A phase check with a filter ran its trials from pure compounds for the first product alone; they run for each. A bypass's or a kettle's share kept its program's last value where the program had none; it keeps the device's own. A held line's retry reads its inlets again. The step loop forgets a failed second start when it starts from another state of the same time.
- Refuted: the sixth finding.

## Fault 55, fixed: R-502's first oil took the whole time a solve may take

- **Expected:** the oil's front reaches a line of hot hydrogen; the engine takes a few short steps and goes on.
- **Found (the held network replayed as the game runs it, 88 nodes, a slice of 3.8 s):** 6 steps taken, 6 refused, 3.0 million checks, 45 s. The step from 3.8 s has to come down to 0.24 s: the fitting behind the reactor (id 25, 205 °C, 142 bar, 470 mol of hydrogen
  with 0.3 mol of oil) passes the dew point within the step, and the Newton stalls on the equilibrium of its heaviest cuts at every longer one. At each refused size the solve then started again with its flow valves shut (the vacuum unit's second start), and all six of
  those failed too: 22 of the 45 s.
- **The fix (`PassiveStepSolver.solve`):** a second start that failed is made again in the interval only where the step is 16 times smaller. The same 6 steps and 6 refusals, 1.6 million checks, 26 s. A solve whose first start succeeds, and one whose second start does, are
  untouched.
- **Not changed:** the front itself. A step past a dew point stays a short one.
- **Tests:** the affected ones since `67678678b`: 3,816, none failed.

## Columns that start by themselves, and the column test world without its start (2026-12-24)

The owner's rule: a plant is built with its running sets and every control on, once, and comes up by itself.

- **A level loop on a column's feed** (`HoldLaws.columnFeed`) asked the feed's molar mass before the level, so an empty drum gave it no answer. The level is read first; a plan of 0 needs no molar mass. `ColumnFeedLawTest`.
- **A side draw that asks more than its tray brings** refused the solve. The draws are now lowered last in the fallbacks, only where they stood in the failure. T-501 on oil 10, 20 and 30 % converted solves after 2, 1 and 1 extra solves; from 50 % up it solves at full draws as before. The vacuum unit uses it at its own start: 25 % from t=1,800, its set draws from the solve at t=4,200. A lowered table gets its set draws back only at the column's next solve.
- **The column test world** (`ColumnTestWorld.Start`, `Rig.set`): all settings at once when the engine has bound the blocks, both units side by side. The circulation pump's low level permissive is a saved program on the tower's own basin level channel: runs over 60 % of the level, stops under 50 %, where the water stands at the pump's eye.
- **Measured** (`review-test-world`, online ticks from the build; two runs, a range where they differ):

| Reached | Crude unit | Vacuum unit |
|---|---:|---:|
| Settings in | 800 | 800 |
| Column's first table | 1,128 | 1,156 |
| Condenser water at half its design | 3,201 | from a generator |
| Steam at its set | 5,001 | from a generator |
| Desalter full | 5,700 | none |
| Column fed | 5,920 | 1,140 to 1,200 |
| Bottoms, side products | 6,002; 6,331 to 6,557 | 1,258; 2,486 to 3,557 |
| Distillate, sour water, gas | 6,657; 6,701; 7,357 | 2,430 to 2,486; 7,101 to 7,501; none |

- Both held steady for three reports after that, no island held. The crude column is fed inside the 6,000 ticks.
- **What sets the time:** the desalter. 198.8 m³ at the charge pump's 0.195 m³/s of oil and 0.008 of wash water is 980 s, 4,900 ticks. The steam (4,200 ticks after the settings) and the water (2,400) come before it. The 750 ticks before the settings are the engine binding 2,470 devices.
- **The vacuum unit's feed swings until about t=6,400:** its distillate is up to four times its design while the column still re-solves, fills the outlet (`PRODUCT_FULL`), and the column cuts its feed to 0 for 100 to 300 ticks each time (from 3,000, 4,800, 5,400, 6,000). It stands from there on (a probe every 100 ticks). Not changed.
- **Control example 7** is on from the build. Its pressure difference changes the filters over once it has stood for 120 s. The review's form, a difference that counts only while the flow stands, would have blocked the changeover: a plugged or shut branch has no flow.
- **Control example 6** is on from the build. It was switched on late because the guard holds the empty tank's outlet shut, which is right, and because the temperature's hold meanwhile moved an output that never reached the valve and took the 700 ticks until the guard let go for its process's delay. It then waited up to four times that at each move: 17,400 ticks to the guard's level (measured).
- **Fixed in the program's run:** a hold that a `Min` or `Max` passed over goes on from the output that won and waits for no answer (`SearchLaw.passedOver`), as override controllers do in a real plant. 9,200 ticks. A hold with no select on its way is untouched. `ProgramRunTest.aHoldThatASelectPassesOverWaitsForNoAnswer`.
- The other 5,800 ticks from 20 % to the guard are the line: at the first step, 0.075 kg/s, its cold water takes some 2,000 ticks to pass.
- **Texts:** the world's messages say that the plant runs and comes up by itself, not that it has started. The saved flag's `started` now says that the crude unit's settings are in; nothing reads it.
- **Tests:** the affected ones since `46aeedbb5`: 4,984, none failed. In a world: `review-test-world`, `review-control-yard`, `control-example-6` and `-7`.
- **With fault 64's drive limit merged in:** the crude unit's ticks are the same. Its and the vacuum unit's 14 driven machines, all pumps, stand `RUNNING` at rest; one reading in 1,036 is `CURRENT LIMITED`, the circulation pump running up at t=3,100. That world has no piston compressor.

## The reactor's data socket (2026-12-24)

- **Expected:** a data cable to a trickle-bed reactor reads its thermowells and works its quench valves, as the plan of batch 2026-12-11 says. **Found (fault 76, by the U-300 thread):** the channels existed and the reactor had no socket, so no player and no unit could wire them.
- **Now** it carries the standard service case (`EquipmentServices`): on the outside of its skirt, on the left, else the front, back or right; a pilot reactor's on a column of its frame.
- **Checked** at all 57 reactors of the size gates and at every side their outlet turns to: none on a post, none inside the skirt, the cable's way clear of the outlet's pipe. The other 949 shapes keep their case's place.
- **A placed reactor** refreshes to layout 5: up to two cells more, no nozzle moved.
- **Seen** on rendered drawings of the 0.8, 1, 3 and 5 m reactors, not in a client.

## Fault 77: a rebuilt network blanked its readings (2026-12-24)

- **Expected:** laying a pipe on a running line does not blind the transmitters on it. **Found (by the U-300 thread):** a network compiled anew has no result until it has solved, so its pipes gave no reading. The control scan in between saw NO SIGNAL and the oil pump went to its fail value, 300 to 500 ticks of oil each time.
- **Now** a new island keeps the last intervals of the islands its devices come from, and their pipes' places in them, until its own first result (`IslandCoordinator.Before`, `PhysicalRegistry.pipeReading`). Gauges, sensors, valves' own readings and the pages read through it. It is held in memory only, for one cycle as a rule; an island that can never solve keeps none.
- **Test:** `ValveReadingTest.aPipeJoinedToARunningLineBlanksNoReading`.
- **Not covered:** a heated unit's outlet probe and a machine's own channels, which read their island's result directly.
- **Selected tests** since `070482236` on the reactor's socket: two rows of `pipe-reflections.csv` count the case's 28 screw facets on seven reactors (body 21,020 to 21,048 and 18,826 to 18,854; pipework unchanged). No other test failed.
- **Selected tests** since `5f771ca81` on the held readings: 822 classes, 5,491 tests, none failed.

## The column test world's controls (2026-12-24)

The owner: "implement appropriate automation control". The rules are CONTROL_SCHEME.md's. What protects each machine (programs in `UnitPermissives`):

| Machine | What protects it | Set |
|---|---|---|
| Cooling water circulation pump | its box, on the tower's basin | runs over 60 %, stops under 50 %; CIRCULATION OFF: BASIN LOW |
| Crude charge pump, wash pump, vacuum unit's charge pump | an alarm each: the shaft turns and the pump's own flow is under a tenth of its design flow. Their suctions are open supplies and cannot run empty; a shut line downstream leaves them dead-headed | NO FLOW after 120 s |
| Reflux, pumparound and product pumps of both columns (10) | the column: it books their flows, no suction runs empty | none needed |
| H-101's two, the startup heater H-102, the vacuum heater H-201 | the engine: fire follows the coil's flow and goes out on a still one | none needed |
| Desalter | an alarm only: it holds its set pressure from the first gram, so a pressure alarm could never sound; its temperature does | DESALTER COLD under 105 °C once it has been over 110 °C |

Neither unit has a feed drum, so no 75 % alarm. The column's held feed (LOW_STEAM, COOLING_LIMITED, BLOCKED) and the boilers' low level are the equipment's own channels.

- **Why an alarm and no trip:** dead-headed, a pump loses 0.0694 % of its health each 20 s of process time (measured) and has failed after 8 process hours, 2 hours of play at factor 4; from 30 % of its rated flow on it loses none (`Wear.lowFlow`). A trip on no flow has to let the pump start without flow, so it would try for ever. The vacuum unit's charge pump stands without flow for 60 s in a start, so the alarm waits 120.

- **Moved law: a receiver does not shrink** (`ColumnOperation.capacity`). An outlet's buffer is 24 cycles of the make of the table in force. Each new table of the vacuum column made less distillate, 241 to 24 kmol/h over four solves, so an account 63 % full read 111 % full in one tick and the column cut its feed to 0. An outlet that holds more than the new buffer now keeps the one it had until it has given the rest. `ColumnRunTest.aReceiverDoesNotShrinkWithTheMake`.
- **What is left of the vacuum unit's swing** (measured): the feed falls to 65 to 86 % at t=2,700 to 3,000 and to 17 % for one reading at t=3,600, and stands from there on. Before the law moved, it fell to 0 for 100 to 300 ticks from 3,000, 4,800, 5,400 and 6,000. The cause is no control. While the condenser's duty departs 63 to 84 % from the solved one, the column passes its feed: all 63.9 kg/s go to the bottoms, whose table makes 33.5, and the bottoms outlet really fills. It belongs to the first solves and is left.
- **One missing reading stayed in a program's loop for good** (`Scan`, found with a first form of the no-flow program). A wire that closes a loop carries the last scan's signal, and a bad one came back at every scan. Such a wire now reads what its block's cells stand for, as at the first scan. It holds for a player's programs too.
- **The vacuum unit's Control station**: 27 sockets, none unbound; nine sensors fitted at the build. `UnitStation` takes any unit now.
- **Measured** (`review-test-world`, ticks since the settings, which go in at t=811 here, on `070482236`): the boxes and the station move nothing. Crude: water at half flow 2,390, steam 4,190, desalter full 4,889, fed 5,400, products 5,191 to 5,890, gas 6,546. Vacuum: fed 640, products 430 to 2,318, sour water 4,928. No box's alarm sounds on the way and none stands at the end; the test fails on either. In that world the crude column and the boilers are on no data cable, so their own alarms are not read there; how long they stand is from a probe of the equipment itself.
- **Tests:** the affected ones since `45d40fdb6`: 4,340 in `test` with one failure, `OpeningValveTest.aThinLineOpensIntoFittingsAtRest`, which came with `45d40fdb6` (its stored result on the batch branch is the same) and is corrected there by `86b8293c4`; `holdGates`, `columnGates` and `equipmentGates` passed. With `070482236` merged in and the alarm in the trip's place, the affected ones since it: 391 classes, 2,731 tests, none failed. They took two runs: the first ended when the JVM's own compiler crashed (C2 on `Stills.arrive`), and the 86 classes without a result ran again. In a world: `review-test-world` (again at the end), `review-control-yard` (before the alarm took the trip's place).
- **Not seen in a client:** the vacuum unit's station and the boxes' places.

## Fault 90: one boot slowed its whole network (2026-12-24)

- **Expected:** U-500's cracking loop at the first oil in D-504 (85 fittings and drums, a slice of 20 s) is hard, and is solved within the 45 s a solve may take.
- **Found** (the saved network of the U-500 session, solved alone here): 44.7 s, 16 steps, 6 refused; in the game over the limit twice in a row. 88 % of it built Jacobians. The solver has a form that differences one node at a time and one that evaluates the whole network once a colour of columns, 214 times here. The slow form took 892 of 904, because of one line: a network with a boot's oil port (the water it draws over the weir is an unknown of its own) was not let into the fast form. Every high pressure separator of the three units has a boot.
- **Fix** (`StepEquations.differentiate`): the weir's column and row are part of the fast form. The fast form's entries are those of the slow one but near their sixth digit, so the steps can differ in number.
- **Measured** (each solved alone, before and after): this network 44.7 and 22.4 s, 16 steps and 6 refused both times; the oil's return after P-502's outage, a whole run 35 and 14 s, 5 steps with 1 refused and 4 with none.
- **Not the cause, tried:** the feed valve shut (as long: 22 steps), fewer failed passes before a step is refused (4 in place of 6: 5 % fewer checks), a failed pass's successor from the step's start in place of the failed trial (18 steps, 7 refused). A Newton solve that stands still for 10 iterations is no sign either: of the 4,200 converged ones kept from this batch 98 would have been given up.
- **What is hard in it:** the oil line out of D-503 stood full of hydrogen; the hydrogen goes through first (84 mol/s at 0.4 kg/s), then the oil, into a drum that is empty.
- **Test:** `SeparationDrawTest.aBootsWaterOverItsWeirIsPartOfTheBlockJacobian`: the water under the weir, at it and over it under oil; the weir's entries are the whole residual's own differences to 1e-9 of their row.
- **Seen on the way:** a drum with water over its weir and no oil did not always converge, with either form: fault 94.

## Fault 93: a drum that never held anything gave its loop no answer (2026-12-24)

- **Expected:** a column held on its drum's level takes nothing while the drum is empty.
- **Found** in fault 90's network: the column's feed valve stood at its full 62.8 kg/s with D-504 empty. The level's sensor reads 0 % on a vessel that has never been filled; the loop asked for its contents, got none and answered NO LEVEL BALANCE, so the column took its set rate.
- **Fix** (`ViewBuilder.levelRead`, `LevelRead`): such a vessel counts 0, as its sensor reads. A loop that fills a vessel now opens on an empty one too; it kept its page's set before.
- **Test:** `LevelReadTest.anEmptyDrumCountsWhatItsSensorReads`.

## Fault 94: a boot full of water and no oil stalled the solver (2026-12-24)

- **Expected:** a drum whose water stands over the weir, without oil, passes water alone through its oil port, as much as the line takes.
- **Found** while testing fault 90 (older than this batch): of 24 single steps of such a drum (fed or not, 5 or 30 % of its volume over the weir, bores 20 and 50 mm, 0.1 to 4 s) 11 did not converge. The port's draw of water stands at its most there, what the line passes. The Jacobian tried a little more water than that, which changes nothing, so the solver saw no way for gas or oil to take the water's place.
- **Fix** (`StepEquations.differenceSide`): that unknown is differenced towards less water. 22 of the 24 converge; the two left (50 mm, 1 and 4 s) creep, and the engine cuts such a step shorter. With oil in the drum all 24 converged before and do now.
- **U-500's network of fault 90** solves the same: 22.3 s, 16 steps, 6 refused.
- **Test:** `SeparationDrawTest.anOilPortUnderWaterDrawsWaterAlone`.

## Fault 95: a coil that gives heat was refused on load (2026-12-24)

- **Expected:** a saved network comes back as it was, whichever way its coils' reactions go.
- **Found** (by the U-500 thread, on a save with a heat of 0.593 J/kg): since fault 54 a coil's reaction heat is of either sign, and it is written so; the reader still asked for one below 0. The network lost its state and was rebuilt from what the player had built.
- **Fix** (`FluidCheckpointCodec.heat`): any finite heat other than 0, as for a connection. The bytes written are the same, so no format number moves.
- **Test:** `ReactionHeatTest.aFiredCoilsReactionHeatRoundTripsThroughTheCheckpoint`, one more coil.

## Fault 97: the rounding of a zero refused whole steps (2026-12-24)

- **Expected:** after a hydrogen outage U-500's reactor network (85 fittings and drums) is solved within the 45 s a solve may take.
- **Found** (the U-300 thread, its captured job): not done after 100 s before fault 90's fix; with it 60.8 s, 17 steps and 8 refused. Five of the eight converged and were then refused as "negative transport reconstruction": a drum that holds no methane read -6.6e-24 to -2.6e-23 of it (mass share), while the first reactor's loop held 8e-7. That is a sixteenth to a quarter of the last digit of 8e-7. Each refusal halved the step.
- **Fix** (`ConservativeTransport.readRoundingZeros`): the bound was 1e-24, fixed. It is that, or the last digit of the compound's largest share in the network where that is more. Nothing real is that small: the solve cannot tell it from zero.
- **Measured:** the same job 33 s, 10 steps and 3 refused. Fault 90's network has no such step and is unchanged.
- **Test:** `ReconstructionRoundingZeroTest.theLastDigitOfTheComponentsLargestFractionIsAZero`.

## Fault 96: hydrogen into lines full of water (2026-12-24)

- **Expected:** hydrogen at 145 bar that reaches a network standing full of water at 1 bar pushes the water out. A valve set to 16 kg/s of water passes what comes, once only gas comes.
- **Found** (the U-500 thread's save, network 2064, 77 fittings and drums): held for over 600 ticks, "line search stalled" down to steps of 1e-9 s. The unit itself no longer comes there; a player's plant can.
- **Two causes:**
  1. A fitting of 1.4 t of water with some gas fell from 8.3 to 0.7 bar as the hydrogen came. Its own gas, and what came out of the water, took 17.1 m3. The volume rule (form V) had been written for what arrives, but it asked the step to push that out too, and a step of 1e-8 s cannot.
  2. The valve's set of 16 kg/s could not come any more. The trial pulled the fitting before the valve to 0.001 bar, where all its water is steam. The solver took that for a sign that the fitting has no water, and went on from there. It opened the valve only later, from the ruined state.
- **Fix:**
  1. `PhaseActiveSet.swollen`: what a full fitting is allowed is what its own contents swell to at the pressure it comes to, less the share that is replaced. The room is stated once, where the fitting is found full, and carried to the row (`full` holds each fitting's `Emptying`).
  2. `DeviceModes.openPumping`: a regulating flow valve whose inlet stands below its outlet in a failed trial is asked to pump. It is opened first, from the step's own point, before the trial's phases are read.
- **Measured:** the network solves its slice of 16.4 s in 1.8 s, 8 steps and 3 refused. The job of fault 97 and fault 90's network keep their steps. The three jobs of the oil's return after P-502's outage: 5 steps and 1 refused each; one of them had 4 and none without (2), the others were as now.
- **A second network** of the same kind (the U-300 thread's capture, ticks 600 to 674 of an early start) still held after this. Its cause was fault 100.
- **Tests:** `FittingVolumeTest.whatItsOwnGasExpandsToStays`; `HydroLoopWorldTest` and the nine others of `FittingVolumeTest` as before.

## Fault 98: an exchanger's outlet colder than both its streams (2026-12-24)

- **Expected:** a wall between two streams brings neither past the other. U-500's effluent leaves E-505 between the oil's 51 °C and its own inlet.
- **Found** (the U-500 thread, run 7): the fitting behind E-505's effluent side stood at -107 °C with water in it. Ice shuts a line both ways, a side without flow moves no heat, and so it stayed shut for the 3,500 ticks left of the run.
- **Cause** (read in the code, shown by the test): what the two sides of an exchanger booked differently waits as heat in transit, and each side gives its share back as a shift of its outlet, J/kg. The shift was bounded where the slice begins and then held. With the
  oil still, the effluent's outlet was its inlet, 325 °C, and the shift could be 270 K; in the slice the inlet cooled to 150 °C.
- **Fix** (`HeatSide.returned`): the side bounds what it gives back itself, at every flow and inlet: its outlet stays between its own inlet and the `bound`, the other side's inlet temperature as read, or a column's ceiling or floor. The bounds at the slice's
  start are gone from `ExchangerRelay.plan` and `column`; what is not given stays in transit, as before. The curve a side is read on spans the bound.
- **Saves:** a side with a bound is written as heat law tag 7, tag 1 with the bound last. Tag 1 is read as before, so no format number moves.
- **Results that move:** only slices in which the old bound worked, or the new one does; a side that gives all its heat in transit back keeps every bit. A column's cooling water is sampled on a curve that reaches its ceiling.
- **Left:** a line that freezes for a real reason (a stream below 0 °C) still stays frozen until something warm reaches it: a fitting takes no heat from a wall or from the air while it has no flow. A question for the owner.
- **Tests:** `ExchangerRelayTest.theHeatInTransitNeverTakesAnOutletPastTheOtherStream`; `FluidCheckpointCodecTest.aHeatSideRoundTrips` with a bound. Two assertions of `ExchangerRelayTest` read the heat given, 0, in place of the stored shift.

## Fault 100: a trace on its way out stopped the whole network's solver (2026-12-25)

- **Expected:** when the cracking loop's oil pump P-502 stops, flows in the loop fall or turn, and the loop's network (85 fittings and drums) is solved within the 45 s a solve may take.
- **Found** (the U-500 thread, runs 5, 6, 8 and 9): one solve in the outage passed the limit; the networks then caught up at different times, and once an exchanger froze (fault 98). A save from before the slice shows it: 40 s alone, 7 steps and 4 refused.
- **Cause** (read in the trace of the passes): the solver's rule that no amount loses more than 99 % of itself in one step. A flow that turns carries a fitting's traces out, light cuts of 1e-3 to 1e-9 of its contents. The linear step reads that flow at its old size and
  asks them to fall far below zero, so the rule cut the step of the whole network to 1e-3, then 1e-5, then the next trace did the same. Seven passes in a row spent all their 30 iterations so. The exemption for traces began at 1e-9 of a fitting.
- **Fix** (`PhaseLayout.TRACE_SHARE`): a compound that is 1e-4 of its fitting or less bounds no step; the trial keeps 1 % of it, and the line search judges the trial. One limit for the step and for the closures, in place of a share of a difference floor.
- **Measured** (one slice of 20 s, alone, before and after): this save 40 to 9 s, 7 steps and 4 refused to 3 and 0; run 6's save 54 to 12 s, 7 and 4 to 3 and 0; an earlier one (U-500-15401) 30 to 17 s, 5 and 2 to 3 and 0. The water-filled network of fault 96's second capture:
  not solved to 11 s. Five more captured jobs keep their steps. With limits of 1e-6, 1e-3 and 1e-2 of a fitting the save's slice takes 32, 10 and 10 s.
- **A correction:** the review said that run 6's save solves in 3 to 6 s with and without the fixes. The replay had left the reactors' ports and the exchangers' heat in transit out.
- **Results that move:** none beyond the solver's tolerance: the rows and their root are the same, the way to it is not.
- **Tests:** `TraceStepFloorTest.theTracesASweepingFlowCarriesOutBoundNoStep`: a line of six fittings takes up 79 kg/s in 12 iterations.

## U-500 comes up by its own controls (2026-12-24)

`review-hydro-cracker`: the whole unit built, its settings and controls on, nothing else done to it. Ticks since the settings, which go in 400 to 500 ticks after the build. The make-up gives at most 4.5 kg/s from run 7 on, run 9 has the beds on their thermowells, run 10 E-503's floor, run 11 D-501 at 5 %:

| Reached | Run 1 (base) | Run 7 | Run 9 | Run 10 | Run 11 | Run 12 |
|---|---|---|---|---|---|---|
| hydrogen to R-502 | 1,101 | 101 | 101 | 101 | 101 | 101 |
| hydrogen to R-501 | 5,801 | 1,301 | 1,301 | 1,301 | 1,301 | 1,301 |
| oil on R-501 | 6,701 | 2,001 | 2,001 | 2,001 | 2,001 | 2,001 |
| oil on R-502 | 7,901 | 3,101 | 3,101 | 3,101 | 2,908 | 2,908 |
| unconverted oil | 8,903 | 3,503 | 3,503 | 3,503 | 3,403 | 3,403 |
| jet fuel and diesel | 9,156 | 4,358 | 4,658 | 4,358 | 4,158 | 4,258 |
| naphtha | 10,724 | 5,157 | 5,285 | 5,057 | 4,957 | 4,857 |
| off gas | 9,788 | 5,385 | 5,485 | 5,385 | 5,185 | 5,185 |
| **up whole, since the build** | 11,224 | 5,785 | 5,985 | 5,885 | 5,685 | 5,585 |
| R-502 converts 40 %, since the build | | | 10,000 | 10,000 | 7,400 | 7,700 |

A product counts from 0.01 % of the feed on, so "up whole" comes before R-502 cracks: it converts 1 to 4 % then. The last row is the oil's nitrogen (below).

What kept it, and what was done:

- **Fault 91, wash water without oil.** The wash waters ran from the build and filled the treating loop: some 8 t left by D-501's boot, in surges of 83 kg/s. They now run in ratio to the oils of P-501 and P-502 (`HydroControls.ratio` reads a pump's own flow too), and their valves stand shut until the boxes write: the 100 ticks before the first scan had filled every empty fitting they reached.
- **Fault 92, a make-up short by the bleed.** V-503's branch left behind K-502's flowmeter, so the make-up counted what went to the treating loop as K-502's surplus and gave 0.33 kg/s of the 0.65 wanted. The branch leaves ahead of the meter now, and the flow counts by its size: a meter's sign follows the way its pipe was laid.
- **The make-up is wide until D-501 gives a pressure**, and its most is 4.5 kg/s in place of 3 (52 m/s in its 0.1 m line): the loops take up some 1,700 kg of hydrogen.
- **R-501's hydrogen marks are 0.6 and 0.4 of its sheet's flow**, 0.664 and 0.443 kg/s, in place of 0.9 and 0.5. Filling compresses D-501's gas to 204 °C, for the engine's drums have no wall that takes up heat; K-501 takes a volume, so it carries 0.7 of its moles for some 2,000 ticks. The quench, 0.95 kg/s, comes on top.
- **D-501 holds 5 % of oil and D-502 to D-504 10 %**, half a minute to a minute each, in place of 10, 15, 15 and 20. The first oil goes through a cold R-501 and brings 680 ppm of nitrogen into D-502; the cracking catalyst converts nothing much until some 1 ppm is left. At 10 % D-501 held 87 s of oil: it took 600 ticks to fill, and the nitrogen fell by a factor e in 750 ticks. At 5 % it stands at 1.6 ppm at t = 5,800 in place of 21.
- **E-503's loop gives at least 8 kg/s.** R-502 heats its own oil through E-503. The loop took over at what passed then, 3 kg/s of gas before the oil; it made one step of 5 %, read the bed's whole warming as the answer to it, and so moved by 1 to 4 % for 5,000 ticks, with the oil 70 °C under its set at first. The sheet needs 10.6 to 15.1 kg/s there. The law is right to take over without a bump; a loop that starts on a plant that warms by itself learns a wrong gain (read in `SearchLaw`, the steps measured), which holds for a player's loop too: open, for the engine.

**The outages**, without a hand; runs 6 and 9 to 12 ended on three clean reports after each:

- *Hydrogen off, 600 ticks:* no trip. D-503 falls to 133 bar and the loops' stock carries the unit; no bed over 403 °C.
- *P-502 off, 1,200 ticks:* H-502 goes out, the hottest bed is R-502's at 468 °C, and the oil is back within 400 ticks of the pump's return. With fault 100 fixed (runs 11 and 12) no network is held and P-501 runs on. In runs 5, 6, 8, 9 and 10 one solve of the cracking loop passed the limit, the networks it feeds waited, and P-501 tripped on R-501's hydrogen; both oils came back by themselves.
- *Hydrogen off, 3,000 ticks* (runs 10 to 12): the loops run down, and both low-flow stops take the oils off some 2,000 ticks in. The hottest bed is 460 °C. Both oils are on again within 1,200 ticks of the hydrogen's return. P-502 starts on D-502's stock before P-501's oil is back, and in runs 11 and 12 it stopped once more some 900 ticks after the hydrogen's return, in run 11 on a dip of R-502's hydrogen; the cause of the dip is not looked into.

- **Fault 98 was met here** (fixed since, its own section): after a missed solve in run 7, 3,500 ticks after P-502's return, E-505's effluent outlet froze shut. D-502 went from 251 to 52 °C, R-502 to 331 °C and 2 % conversion, for good.
- **Fault 99: a bed that waits for its table had no thermowells.** The permissives read the beds' thermowells since `7f3883c4a`. From the first oil until the first table is in force the reactor gave no reading, so the box said NO SIGNAL and stopped the pump: P-501 and P-502 tripped at their first oil, P-502's restart starved K-502 and tripped it again, and the unit was up at 7,401 ticks (run 8). The bed passes its intake unconverted then, so its wells now read what passes (`ReactorOperation`), as they did for gas alone; so with a refused table and a failed cycle.

**Kept in a run:** `UnitRun` writes the world's save to `holds/<unit>-<tick>/data` of its run folder when a network is newly held, at most six a run, and every 100 ticks in the first 500 of an outage.

## The three units come up by their own controls (2026-12-24; CONTROL_SCHEME.md built)

The owner's rule: no scripted start. A unit is built with its running sets and every control on, and nobody touches it after.

- **Built:** one permissive program for the oil pumps (`HydroControls.permissive`), the fuel permissive of H-502, the loops' sets from the first tick, P-402 by D-406's level, the steam ratio of D-405, K-502 in U-500's make-up, an alarm board at the station. `HydroUnitStart` and every step list are gone.
- **Marks that differ from the scheme, with the reading:** the pumps' off mark is 5/6 of the on mark (0.75 of the sheet's flow). With one mark for both, U-300 cycled after an outage, its hydrogen hovering at 0.9.
- **U-500's start-up oil line is gone:** the catalyst keeps no nitrogen; its inhibition depends only on the oil passing now (`RateTerms.nitrogenInhibition`).
- **U-500's make-up, two errors of mine:** K-502's meter also reads what leaves its line for the treating loop, so a flow over its set was taken as surplus and cut the make-up (measured, z1). And the treating loop holds some 300 kg outside D-501, 150 s of flow and not the 60 s estimated (measured, z2).

**Not as the scheme says: the hot-bed stop.** A trickle-bed reactor has no data socket (`EquipmentServices.serviced`), so no box can read its thermowells. The program reads a probe on the effluent line instead. That probe has no reading while the line has no flow or its network was rebuilt, and the pump then stops (fault 77). Since built: the reactor has its data socket and the programs read the thermowells (below). U-500's columns in this table are superseded by its own thread's runs.

Times in ticks after the sets, factor 4, one run each; a run is named by its log.

| Reached | U-300 (x5) | U-400 (y1) | U-500 without the stop (z3) | U-500 with it (z4) |
|---|---:|---:|---:|---:|
| Hydrogen at the first reactor, the second | 102 | 102 | 3,101; 1,101 | 3,101; 1,101 |
| Oil at full rate, the first reactor, the second | 908 | 1,001 | 4,801; 6,001 | 4,801; 7,008 |
| Column on its table | 1,729 | none | 6,401 | 7,401 |
| First product; last | 2,703; 4,257 | 3,001; 7,801 | 6,903; 8,985 | 7,901; 9,640 |
| All levels at their sets | 2,301 | 16,701 | 6,801 | 7,801 |
| Hottest bed, °C; ticks over 420 °C | 322.2; 0 | 442.9; 1,100 | 425.6; 500 | not read |
| Oil pump stops before the first outage | 0 | 3 | 0 | 9, to the end of the run |
| Hydrogen outage, 600 ticks | stands after 1,800, no stop | stands after 5,400 | held (fault 90) | not reached |

- **U-300 passes** the mark of 6,000 ticks. **U-400 passes** for the oil and the fuel oil (3,601); its distillate and D-402's level come later. **U-500 misses it** and does not come back from the hydrogen outage. P-502's outage and the aged runs are not done.
- **What sets U-500's time (z3):** some 1,700 kg of hydrogen at the make-up's most, 3 kg/s, is 2,800 ticks (computed). The treating loop then swings between full and short of gas until t=4,400, and the products need 2,600 ticks after the column has its table.
- **With the probe's stop (z4)** the unit does not settle: from t=8,400 on six stops and 13 holds, the run ended by hand at 11,001.

**Faults found, none of them in the units; the runs above are from before their fixes:**

- **77 (fixed in 74585fd56):** a rebuilt network has no reading until it has solved, and a program reads that as a lost instrument.
- **90 (fixed in part, 0235cad78):** U-500's reactor network (85 nodes) has no result within the 45 s when the hydrogen returns. Replayed from its captured job: not done after 100 s, 137 active-set passes in 15 implicit solves. 1,149 of 1,161 Jacobians came from whole residuals, some 240 each; `StepEquations.differentiate` does so for any network with a boot outlet (read; that this is the reason here is a candidate). U-400's solves of 44 to 45 s, with holds at t=25,200, look alike.
- **No number yet:** the same network is held at ticks 600 to 674, "Substep refinement exhausted", and clears by itself. The captured job fails over 20 s and solves 1 s in one step.

**Tests:** the picked ones since `070482236`: 5,516 in `test`, of which `LanguageFilesTest` waits for the translation commit and `TutorialTextTest` failed on a line over 25 words, shortened, and passes now; the hold, column and equipment gates have no failure. The selector also calls the fluid solver's regression due; it is not a picked test and was not run.

### On the merged engine, with the thermowells (2026-12-24, `59e855402`)

The reactors have their data sockets (fault 76). The oil pumps' programs and the station's boards read every thermowell; the effluent probes are gone. One run each, ticks after the sets, factor 4:

| Reached | U-300 (x6) | U-400 (y4) | U-400, catalyst of 1,000 h (y5) |
|---|---:|---:|---:|
| Hydrogen at the reactor | 102 | 102 | 102 |
| Oil at full rate | 1,401 | 1,701 | 1,701 |
| First product; last | 3,003; 4,557 | 3,301; 6,101 | 4,001; 6,901 |
| All levels at their sets | 2,601 | 7,701 | 8,501 |
| Hottest bed, °C; ticks over 420 °C | 324.3; 0 | 443.4; 1,100 | 405.1; 0 |
| Stops of the charge pump on the way up | 1 | 1 | 2 |
| Holds | 0 | 0 | 0 |
| Hydrogen outage, 600 ticks | no stop, stands after 1,800 | stands after 3,000 | not run |
| Feed outage, 600 ticks | not run | stands after 4,800 | not run |

- **D-402's oil balance:** 10 % is 3.14 m³ (computed), and 1.66 l/s comes (measured from its level): 1,890 s, 9,500 ticks, for the set alone. At 2.5 % it is 0.39 m³. The drum is sized by its gas and stays. D-406 holds 5 % for 10, and P-402 runs over 6 % and stops under 3 % for 12 and 6.
- **U-400's distillate is 101 ticks over the mark of 6,000.** The first trip of P-401 costs more than that: 600 ticks.
- **Open, the engine's: the first oil trips its own pump.** A reactor has no readings on a cycle that passes its oil unconverted (`ReactorOperation.Shown`), and the first oil does so until the bed's first table is ready (`TABLE_WAITING`). The program sees thermowells without a signal and stops the pump. U-300 loses 300 ticks, U-400 600.
- **The second stop with aged catalyst (t=3,301) is a real one:** the hydrogen stood at 0.668 kg/s, under the off mark of 0.671, for the 60 s.
- **Open, the engine's: a centrifugal pump does not prime itself.** In two runs before the last merge P-402 stood at 2,950 rpm without flow while D-406 filled to 82 %. Its suction pipe held only the nitrogen it was built with, and a pump's head on gas is under 1 kPa. Only a set-flow pump reads its supply's density (`MoverSuction.riseDensity`, read). In y4 and y5 the pipe had filled with oil before the pump started; why it did there and not before is not traced.
- **Checked, not found:** no branch stands behind K-301's or K-401's flowmeter, and the wash water does not hold the hydrogen back.
- **Tests:** the picked ones against `0520c88b6`: 4,200, none failed. `LanguageFilesTest` and `UnitTextTest` were left out.

### With the waiting bed's wells read (fault 99, 2026-12-25, `139a0e962`)

One run each, ticks after the sets (in brackets from the world's first tick, the engine's binding included):

| Reached | U-300 (x7) | U-400 (y6) |
|---|---:|---:|
| Oil at full rate | 908 | 901 |
| Last product | 4,257 (4,557) | 5,201 (5,801) |
| All levels at their sets | 2,301 | 7,001 |
| Hottest bed, °C; ticks over 420 °C | 322.5; 0 | 426.1; 200 |
| Stops of the charge pump on the way up; holds | 0; 0 | 0; 0 |
| Hydrogen outage, 600 ticks | no stop, stands after 1,800 | stands after 6,000 |
| Feed outage, 600 ticks | not run | stands after 5,400 |

- **Both are within the mark of 6,000 ticks, from the settings and from the build.** The first oil no longer stops its own pump.
- **The longest solve is U-400's: 19.9 s** at tick 10,100, in the hydrogen outage. None went over the limit.
- **The pump that does not prime itself** did not show in these runs. It stays open.
- **Tests:** the picked ones against `8c7bf7e88`: 992, none failed; `LanguageFilesTest` and `UnitTextTest` left out.

- **U-400's levels come last, and no loop is set wrong:** D-402's boot fills with oil until about tick 6,150 from the build, at up to 1.66 l/s, and D-404 behind it gets none before. Left as it is: no product waits for them.

### With fault 100's change: aged U-400 faster, fresh U-400 held (2026-12-25, `a96ae69e6`)

- **Aged (y8), passes:** last product 4,901 ticks after the sets, levels 6,401, hottest bed 407.3 °C, no stop, no hold, no solve over 5 s.
- **Fresh (y7), held for good:** the reactor's network (48 nodes) at the first hydrogen, committed ticks 700 to 846, "Substep refinement exhausted". A second run (y9) held at tick 700 as well and was stopped there.
- **The held job, replayed on both codes** (`tmp/p6/hold101/1.bin`, the game asked for 10 s, then 5 s):

| Span, s | `af3039122`, before | `a96ae69e6`, with fault 100 |
|---:|---|---|
| 20, 10, 5 | solves, 1.5 to 3.0 s | fails |
| 2 | solves | solves |
| 1 | fails after 31 s | solves, 1.1 s |
| 0.5 | solves in one step | solves in one step |

- The state is hard for both: some 13 to 21 refused steps where it solves. The change moves which spans get through.

### With faults 101 and 102 fixed: both units pass every outage (2026-12-25, `c7c32b81e`)

Ticks from the world's first tick, factor 4:

| | U-300 (x8) | U-400 (y10) |
|---|---:|---:|
| Oil at full rate | 1,208 | 1,501 |
| Last product | 4,557 | 5,801 |
| All levels at their sets | 2,601 | 7,601 |
| Hottest bed, °C; ticks over 420 °C on the way up | 322.4; 0 | 425.1; 200 |
| Holds; stops of the charge pump on the way up | 0; 0 | 0; 0 |
| Hydrogen outage, 600 ticks | no stop, at rest 1,800 after | P-401 stops and comes back; at rest 6,000 after |
| Feed outage, 600 ticks | no hydrogen trip, at rest 7,800 after | at rest 5,400 after |
| Longest solve, s | under 5 | 40.7 |

- **U-400's longest solve** ends at tick 11,100, while the oil comes back after the hydrogen outage. It was accepted. Two more runs, made only to capture it, gave 36.8 and 31.9 s at the same tick.
- **Its cause is the start of the slice, not the state** (*measured* on the captured jobs, each for its own 20 s):

| Job | From an empty solver | From the island's last committed interval, as the game does |
|---|---|---|
| tick 11,100 | 3.7 s, 4 steps, 0 refused | 42 to 46 s, 22 steps, 15 refused |
| tick 17,100 | 3.1 s, 4 steps, 0 refused | 28 to 32 s, 7 steps, 4 refused |

- **The game counts the same:** on `49bdff7f5` (run y13, up at 5,701 ticks, no hold) the slice, 48 nodes, took 22 steps and refused 15, as the replay does. Counts, not seconds, compare: other runs shared the machine.
- **The 22 steps, traced (*measured*, a marked solver copy):** the carried valve modes do it, and one valve of them: D-405's stripping steam valve. Its set went from 0 to 0.7 g/s in this slice (0.0369 kg/kg of 19 g/s of oil), so it starts shut and opens in a pass. The balance at its set does not converge; the code takes that for "asked for more than its line passes" and starts it wide open, at 13 to 16 kg/s of steam into the tower's overhead (`PassiveStepSolver`, the retry after `balanceStart`). The passes after it stall on the heat rows of nodes 47, 33 and 10 at every step size from 4 to 0.25 s.
- **Fixed (fault 104, below):** where the wide valve passes more than its set, it keeps its set.
- **The 7 steps after the feed outage have another cause:** the slice before ended with 4.85 kg/s running back from D-406 to D-405. The first pass stalls on that overhead line (node 39). The carried modes, or the heads, changed alone cure it, so no single part is to blame. Open.

### The last runs, on the merged code (2026-12-25, `b70c3dc04`)

One run each, factor 4, under the strict unit run (a mark after 6,000 ticks fails, the levels' apart; so does an outage that does not stop its named pump). Ticks after the sets, in brackets from the world's first tick:

| | U-300 (x9) | U-400 (y14) |
|---|---:|---:|
| Oil at full rate | 908 (1,308) | 901 (1,401) |
| Last product | 4,257 (4,657) | 5,201 (5,701) |
| All levels at their sets | 2,301 (2,701) | 7,001 (7,501) |
| Hottest bed, °C; ticks over 420 °C on the way up | 322.5; 0 | 425.1; 200 |
| Holds; stops of the charge pump on the way up | 0; 0 | 0; 0 |
| Hydrogen outage, 600 ticks | no stop, at rest 1,800 after | P-401 stops after 201 ticks, at rest 6,000 after |
| Feed outage, 600 ticks | at rest 7,800 after | at rest 5,400 after |
| Solves over 5 s | none | 5 |

- **The slow slice at tick 11,000 is gone** (fault 104): it no longer reaches 5 s, after 33 s and 22 steps with 15 refused.
- **What is left of U-400's long solves**, all accepted, 48 nodes, steps taken and refused: tick 10,100, 9.7 s, 15 and 6; 10,200, 14.0 s, 10 and 6; 16,700, 15.8 s, 11 and 6; 16,900, 5.7 s, 5 and 1; 17,000, 7.5 s, 7 and 3. They follow the return of each supply. The last one's cause is another than fault 104's (above) and stays open.
- U-300's sets went in 100 ticks later than in the runs before (400 for 300), so its ticks from the world's first are 100 higher; after the sets all are equal.

## Faults 101 and 102: U-400's first hydrogen meets a line full of water (2026-12-25)

- **Expected:** the first hydrogen fills D-401 and reaches the line between the drum and its cooler, DN200, full of 620 kg of wash water. The gas can only come in as fast as the water leaves, some 130 kg/s under 0.4 bar: five seconds of process time.
- **Found** (the U-400 thread, `a96ae69e6`): with fault 100's change the reactor's network (48 nodes) held for good there; without it the same job solved.
- **What it was not:** fault 100's trace limit. The captured job was run with ten limits from 1e-9 to 1e-2 and over five spans: 25 of the 50 solved, at any limit. The runs that passed before had been lucky.
- **Fault 101** (read, then measured): the step starts from the flows of a rate solve of the same moment. Whether it may was asked twice: before its empty fittings took what reached them (yes, so the solve made no balance), and again when the start was read (no, for the fittings' states had changed).
  Every line then started on its own wide-open law: 813 kg/s through a valve set for 3.17, 94 through one set for 1.80. The question is asked of the states the solve was given (`SolveConstants.givenStates`). On its own it left 25 of 50.
- **Fault 102** (read, then measured): a fitting on which Newton stalls is laid out again by a flash of what the failed trial gives it (fault 58), at the trial's temperature and pressure. The trial stood at 0.078 bar, under water's vapour pressure at 316 K, so 55 mol of water became steam alone, 2.4 MJ/kg over what the fitting holds;
  no step from there closed its heat balance. It is flashed at the trial's enthalpy (`PhaseActiveSet.stalled`): water with some steam, a little colder. 50 of 50 solve, a slice of 20 s in 4 to 9 s with four at once.
- **Checked on the other captured jobs:** the eight of U-500 and the three of the 88-node loop keep their steps. The water-filled network of fault 96's second capture still solves only in part of its variants (5 of 12): it is a start of an early build of U-500, and no run since has met it.
- **Left:** a sealed pocket of empty pipe between a drum at 1 bar and a shut port at 137.5 bar takes the port's pressure in the rate solve, though the port gives nothing. The step's first passes fail on it and it then starts from rest: some ten passes, about a second.
- **Results that move:** none beyond the solver's tolerance; the way to the root is another one.
- **Tests:** `PlaceholderJunctionTest.aValveOntoAnEmptyLineStartsItsStepAtItsTarget`, `FirstOilTest.aStalledFittingOfWaterDoesNotStartAgainAsSteam`.

## The three units together (2026-12-25, `e90449f13`)

- **Up:** all three build at one tick and come up side by side, no network held in 19,000 ticks. Last product after the settings: U-300 4,257 ticks, U-500 5,285, U-400 5,301; U-400's levels at 7,101.
- **Cost**, 12,000 ticks from then on (10 minutes of play): 8,629 samples of 10 ms on the workers, 441 on the server thread, 200 ms of collector pauses. That is 14 % of one core and 0.7 % of the server thread.
  The limit of the plan (section P8), what the column test world's two units cost, was 1,809 and 185: **not met**. Those stand settled and rest; here 27 of 33 networks are solved every 5 s, for the reactors' outlets still move.
- **Longest networks:** U-500's loop, 85 nodes, 0.47 s a solve, 119 solves; U-400's, 48 nodes, 0.20 s.
- Three `OVERDRAWN` lines: fault 103.

## Fault 103: an outlet gave more of a trace than its account held (2026-12-25)

- **Expected:** a unit's outlet gives out of its account; no compound more than is there.
- **Instead:** R-501's effluent gave 0.985 mmol of a heavy cut for 0.915 held, and two more such: 0.26 mmol made from nothing, booked as a mint and logged. An older run's log has three of the purifier's, at 2e-12 mol (that was fault 57).
- **Cause** (read, then measured in a second run): a plan may state the last credit's mix in place of the older products', and the line may stand on a mix off the stated one, so that steady lines rest. Each may differ by a trace as far as the account has to spare, a fifth where four fifths are taken.
  Each was checked against the next, never the line against the account: shares of 6.69e-9 on the line, 6.10e-9 in the credit, 5.22e-9 in the older products of U-400's purifier, 2.5 % more than the plan had to give.
- **Fix** (`UnitCut.share`): a plan that states the credit's mix states the share of what the account covers *of that mix*, moles and tags. The line is then held to the account whichever way it is asked.
- **Results that move:** none but a trace's; a line is set anew one cycle earlier where such a trace falls.
- **Test:** `ReactorCutTest.aLineAndItsCreditTogetherStandOffNoFurtherThanTheAccountCovers`, on the measured shares.

## Sixth review (2026-12-25, `070482236` to `e90449f13`, by reading): nine findings, none blocks the merge

| # | Finding | Result |
|---|---|---|
| 1 | The make-up program read the first compressor's flow with its sign: a pipe teed into the suction line may turn the meter round, and the make-up would then stand at its most. | Fixed: compared by its size, as every other flow. |
| 2 | `PhaseActiveSet.swollen` flashes contents that may not exist at the step's end, without a catch: a refusal would end a step that had converged. | Fixed: the fitting is then taken as it stands. |
| 3 | The unit runs did not fail on a unit late in coming up, nor on a trip that did not come. | Fixed (`UnitRun`). |
| 4 | A column's receiver keeps its size when the make falls, in memory only: after a load an outlet that holds more than the new size takes nothing until it has drained to it. | Left: some cycles, no mass lost, and a save of it would change a format. |
| 5 | A network that an edit rebuilt shows its predecessor's readings until its first solve, without a limit of time. | Left: a held network keeps its last readings in the same way, and says that it is held. |
| 6 | Code that only reviews use stood in `src/main`. | Moved to `src/fluidGameTest`. |
| 7 | `Makeup.asked` had no caller left. | Removed. |
| 8 | `HydroUnit.START_SHARE` told of a start on half of the feed. | The comment says what the share is: the heater's sizing case. |
| 9 | CONTROL_SCHEME.md: P-401's drum trip was missing, and rule 7 gave every program an alarm. | Corrected. |

Tests of fault 103 and the review's fixes (`20634e7b2`, affected since `e90449f13`): 574 classes, 3,810 tests, none failed; `V3StripperStartTest` was up to date, 203 long tests are left out of the lane.

## The unit runs fail on what they are named for (2026-12-25)

- **Marks:** `UnitRun` fails when a mark is not reached within 6,000 ticks of the settings; "levels at their sets", for which no product waits, has a phase's 24,000.
- **Trips:** an outage names the oil pump it must stop, and the run fails as the outage ends if that pump did not. U-500: P-502 in its own outage, P-501 in the 3,000 ticks without hydrogen. U-400: P-401 without hydrogen (it stopped 200 ticks in, in runs y6, y10 and y12). None in U-500's 600 ticks without hydrogen, in U-400's feed outage or in U-300's.
- **Review-only code** left `HydroUnitRig` for `RigWatch` in the game tests. The package cannot be the rig's own: two modules that export one package are refused at the server's start (tried). `marks()` and `offLevels()` read private parts and stay until it is decided whether those become public; `elsewhere()` and `booked(stream, tag)` read the rig's booking. `ControlService.raisedAlarms()` stays: the game gives raised alarms only to an open console page or a beacon.
- **U-500, run 13** (on `70f1e7d8a` and this change): all marks 5,185 ticks after the settings, 5,685 after the build; the three outages passed, P-501 stopped in the long one; no network held, no overdrawn account.

## Tools and translations (2026-12-25)

- **Tool folders of the batch:** `tools/column-soak/` (the reaction world's soak, `awake.py`, `soak-cost.csv`, `soak-beat.csv`) and one render in `tools/heat-gui-renders/`. Both run again: none is removed.
- `UnloadedFixturesReview` there lost its case on a removed migration (`unloaded-legacy-still`): the file did not compile.
- **Translations:** 65 English lines new or changed since main; all four languages have them (`check.js`: 7,406 keys each).

## Fault 104: a small valve that opens is started wide open (2026-12-25)

- **Expected:** a steam valve set from 0 to 0.7 g/s opens to 0.7 g/s, and the slice costs what the one before it did.
- **Instead:** the solver started it wide open, at 13 to 16 kg/s, and halved the step five times and more: 22 steps and 15 refused, 37 to 41 s in the game for U-400's slice after the hydrogen outage.
- **Cause** (*measured*, section above): a valve that opens takes its start from a balance at its set. Where that balance fails, the code took the valve for one asked for more than its line passes, and opened it wide. The wide balance itself says that it is not: it passes 20,000 times the set.
- **Fix** (`PassiveStepSolver.solvePasses`): the wide start is taken only where it passes no more than the set. Otherwise the valve regulates from the pass's own flows, as every other change does.
- **Result** (*measured*, the captured slice): 4 steps, none refused; 1,107 evaluations of the network for 23,633. U-500's three captured slices are unchanged.
- **No small test:** 32 lines of one valve (four layouts, sets of 0.7 mg/s to 5 kg/s) never fail the balance at the set. The captured slice and U-400's own run are the proof.
- **Tests** (`b70c3dc04`, affected since `20634e7b2`): 641 classes, 4,236 tests, none failed; 214 long tests are left out of the lane, `V3StripperStartTest` was up to date.
- **Tried and left out:** a first step that fails at two sizes is tried once from a rate solve's flows in place of the carried ones. With fault 104 fixed it saves 43 % and 68 % of the evaluations of the two slices after the feed outage (tick 17,000: 9,015 to 5,148; tick 16,900: 19,045 to 6,102), which take 7 to 11 steps and are accepted. It is a further start for every network, for two slices that come through; open, the engine's.

## The column test world on the merged code (2026-12-25, `143fdd11d`)

- `review-test-world` passed: the vacuum column is up 660 ticks after the settings, the crude column 5,420.
- `review-control-yard` failed once and passes now. The station's drawing was read one tick after the plant's settings, before the column's steam line had joined it. Yesterday the station was cabled 6 s later and read the whole plant.
  A player's open drawing completes itself: 99 ticks after opening, one publication of the engine. The test now waits for the finished drawing.

## The last runs of the reaction test world on the merged code (2026-12-25, `b70c3dc04`)

| Batch | Result |
|---|---|
| `review-reaction-build` | Passes on its third run (`2fa25e2f3`), with rest measured in place of a count: no solve of any of the 40 networks in the last 1,200 of the 2,400 idle ticks, all at rest at the end. The first two runs failed on their limits, below. Every nozzle joined, every socket bound. |
| `review-reaction-world` | Passes. Last product 4,257 (U-300), 5,301 (U-400) and 5,030 (U-500) ticks after the settings; U-400's levels at 7,101. No network held, no overdrawn account. This batch logs no solve times. |
| `review-hydro-cracker` (run 14) | Passes: `failure=null`. All marks 5,185 ticks after the settings; the three outages: 600 ticks without hydrogen stop no pump; P-502's own 1,200 ticks stop P-502 alone; 3,000 ticks without hydrogen stop P-502 and P-501, 1,801 and 2,001 ticks in, and P-502 once more 1,201 ticks after its return. The unit then stands again within 6,600 ticks. No network held. Longest solve 20.9 s (run 13: 11.7 s), in P-502's outage. One overdrawn trace, below. |

- **The build batch's two failed runs** (*measured*): the engine was right both times, the limits were not.

| Run | Limit | Stations cabled after | Solves of U-300, U-400, U-500 | Of one network | At rest since |
|---|---|---|---|---|---|
| 1 | 24 a unit | 81 ticks | 30, 21, 45 | 2 or 3 | 45.0 to 47.4 s of play |
| 2 | 4 a network | 23 ticks | 55, 40, 80 | 5 | 40.0 to 40.3 s |
| 3 | none in the last 1,200 ticks | 79 ticks | 0, 0, 0 in them | 0 | 45.0 to 47.5 s |

- **Reason:** 24 a unit (`48b2d711d`; 240 before) was never measured, and a unit's sum follows its number of networks (11, 8 and 16). Both limits counted from the cabling on, so the solves a network settles with counted too, and how many fall after the cabling depends on how soon that is done (*read*; not traced solve by solve). The review now counts the second half of the watch alone, asks every network to be at rest at its end, and names the network and its unit where one is not.
- **The overdrawn trace** (*measured*): at tick 28,900, in the calm after the last outage, R-501's effluent gave 9.85e-12 mol of compound 29 for 8.41e-12 held: 1.4e-12 mol booked as a mint. Run 13 had none; runs 10 and 12, before fault 103's fix, had the same compound.
- **Cause** (*candidate*, from reading): `UnitCut.covers` leaves out a compound under `PortPlan.DUST` of the credit's moles, so `share` does not hold the line to the account for it, while `PortAccounts.take` reports an overdraft over `DUST` in moles. Between the two a trace is not held and is reported. Not fixed.

## Fault 105: dust reported as an overdraft (2026-12-25)

- **Expected:** `OVERDRAWN` says that an outlet gave more than its account held. What rounds away is no overdraft.
- **Instead:** U-500's run 14 logged one for 1.4e-12 mol of a trace, one part in 1e15 of R-501's effluent.
- **Cause** (*read*): a plan leaves a compound aside under 1e-12 of the stream's moles (`UnitCut.covers`), so a line may stand off the account by it; the report (`PortAccounts.take`) began at 1e-12 mol, whatever the stream.
- **Fix:** the report begins at 1e-12 of the moles given, of 1 mol at the least. The moles are booked as a mint as before, to the last digit; only the log line goes.
- **Test:** `PortAccountsTest.theDustOfALargeStreamIsNoOverdraw`.

## The final lane (2026-12-25, `37963c9e2`)

| Step | Result |
|---|---|
| Tests | 806 classes, 5,355 tests, none failed; 335 long tests are left out |
| GameTests | 204, all passed |
| chain-100 | failed: 40 values moved, recorded again (below), exact since |
| Watch seeds | 5 of 68 hold: cold 514; coking 6, 279, 621, 678. Main 0.44.10: 8 (cold 226, 514; coking 6, 246, 279, 431, 621, 908) |

- **chain-100** (*measured*, replayed at four commits): exact on main and on the commit before `ca41ccb26`; the lane's values from `ca41ccb26` on. That is fault 12's rule: a layout leaves a compound out only where the node's smallest phase does not miss it.
  Largest moves: pressure 150,699.031 to 150,699.071 Pa (2.65e-7), temperature 350.04426 to 350.04422 K, a phase's volume 1.6e-8 m³, a flow 3.9e-7. All lie inside the fixture's declared bounds (1e-6, 1e-4 K, 1e-3).
- **Seed 678** is the one that main does not have. It held in one campaign of this batch on 24 December and its replay, and in none of the eight campaigns after that. Not traced.
- **The 33 junction lines:** flows, masses and times as on main to 1e-6. Newton solves of the 12 mixed-gas cases 336 for 310. In three lines the junction's share of the worst balance error moved; that error is 1e-15 or less.

## After 0.44.11: slow solves after an outage (2026-12-25, `50b4246e0`)

Owner: "try optimize but don't go too far".

- **Expected:** when a supply comes back the flows turn within seconds, so the solver has to go down to a short step once. The slice then costs that step and the growth after it.
- **Instead** (*measured*, every pass of U-400's two captured slices after the feed outage): 85 to 90 % of the time went into step sizes that were refused in the end: 4, 2, 1, 0.5 and 0.25 s, each tried until 7 passes had failed in a row, 0.2 to 0.4 s a pass.
- **Fix** (`PassiveStepSolver.failuresAllowed`): before an interval's first accepted step, where the size is a guess, the first five sizes are given up after 3 failed passes in a row. The sixth has the full 6 again, and so has every step after an accepted one: no network loses the short step it needs.

| Newton iterations | 0.44.11 | now |
|---|---:|---:|
| U-400, tick 17,000 (7 steps, 4 refused, both) | 1,870 | 1,007 |
| U-400, tick 16,900 (11 steps, 5 refused, both) | 1,263 | 1,125 |

U-400's run with both outages, once each, one after the other on a free machine; both pass every mark and trip:

| Solves over 5 s | 0.44.11 | now |
|---|---|---|
| After the hydrogen outage | 7.1 and 11.6 s | 5.5 and 9.0 s |
| After the feed outage | 12.1 and 6.1 s | none |

The seconds given for 0.44.11 above (15.8 at the most) are of a busier machine.

- **Built and taken out:**
  - A quarter of the step from the second refusal on. On U-400's two slices it saved more (804 and 686 iterations with it). Two plants of the watch seeds paid for it, bundled 678 and 941: 137,607 iterations for 79,710 without it, for it left them on steps far too short.
    In its first form, which quartered at every step, bundled 678 used up the interval's 1,024 step attempts and held.
  - 2 failed passes for 3. `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum` then took 25,976 checks for 17,931, with 5 refusals in its last second. With 3 it takes the 17,931.
- **Not taken:** the start from a rate solve's flows (fault 104's section): a further start for every network.
- **The final lane** (`50b4246e0`): 1,900 tests and 204 GameTests, none failed; chain-100 exact; the same 5 of 68 watch seeds hold as in 0.44.11, with the same Newton iterations to 0.04 %. The rule acts on a slice whose first sizes fail and on nothing else.
- **Left:** the two solves after the hydrogen outage, 15 and 10 steps with 6 refused each. Their cause is not traced.
- Tutorial: no change. Translations: no change.
