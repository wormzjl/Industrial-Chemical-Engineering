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

## P4a, step 1: the high-pressure gas loop headless, and faults 8, 9, 11, 15 and 17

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
- **Prototypes** (scratch). **K:** junctions keep their contents over an edit. **R** (`2c04d3243`): as an interval starts, a buffer more
  than twice too heavy for what it holds is sized on it by the mint's rule; what that takes back is one `MINT` record.

| Loop on the old case, lowest bar at factor 1 / 4 | Today | R | 0.1 of the size | 0.1, R | 0.05, R |
|---|---|---|---|---|---|
| Oil off (R and 0.1, R: the same from buffers just sized on the oil) | 34.5 / 15.1 | 37.4 / 20.7 | 43.3 / 34.4 | 45.5 / 41.5 | 46.1 / 43.7 |
| Wash supply on | 34.2 / 21.6 | 34.5 / 30.0 | not run | 35.0 / 36.0 | 34.9 / 33.9 |
| Then a dead-end pipe | 33.5 / 5.3 | 34.0 / 21.2 | not run | 34.8 / 36.7 | 34.7 / 36.6 |
| `OilOff`, factor 4: most hydrogen in the junctions, mol | 23,523 | 2,854 | 2,356 | 172 | 89 |
| Hydrogen R deletes over the oil-off, mol, factor 1 / 4 | none | 13,507 at 4 | none | 472 / 1,807 | 233 / 874 |
| Slugs oil/hydrogen, steps taken / rejected, factor 1 | 603 / 0 | not run | 1,048 / 445 | 606 / 3 | 606 / 3 |
| Seed 145's world, least lag, ms; no hold | 207 | not run | not run | 20.7 | 10.4 |
| Sump rig held at tick | none to 90,000 | 19,668 | 97,668 | 2,969 | 2,369 |
| Watch seeds clean, of 68 (0.44.9 lane: 60) | 60 | 61 | not run | not run | not run |

- **A smaller buffer fails on the sump rig (measured), with R soonest.** The off-gas junction washes toward pure steam, and the smaller its buffer the
  sooner: 50,468 at 0.05 of the size, 97,668 at 0.1, so about a million today (extrapolated). At 5e-9 of oil the flash fails there.
- **The flash's fault is today's (measured).** Alone, at 2.5 bar, steam with 1e-5 or less of oil is refused within 0.05 K of its dew
  point. The merged fixes of faults 10 and 12 do not change it, nor does a damped substitution step. Case: `FAULT19.md`, shared notes.
- **A line started on gas keeps its small buffer under oil:** a lag of 1.7 ms at 0.1, 0.8 at 0.05, factor 1; no hold, no rejected step.
  Letting R grow it too costs up to 364 rejected steps in 2,173 on the slugs.
- **K is withdrawn:** its 46.7 / 45.8 came from buffers sized on the starting gas; sized on the oil it falls to 37.4 / 20.7.
- **Seeds against the 0.44.9 lane.** R: new cold 629; gone coking 431, 908. None traced. No picks yet on R or a smaller size.
- **Final lane:** the main checkout's `steps.json`, key `campaign`, holds scratch stamps dated 2026-12-23: `fb7419383`, `0df14408e`, `2c04d3243`.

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

### Fault 15, fixed: a line's first fill carried the default contents
- **Built:** in the tag pass a junction with a `MINT` record holds, per mole of each carrier, the mean of what arrives; the record books it. With
  nothing arriving the defaults stay. An atmosphere keeps them, and so does a scheduled injection (read).
- `TagTransportTest`: a supply with 0.001 of the default nitrogen and twice the sulfur fills two empty fittings with exactly that. Picks since
  `cbdd848e9`: 3,151 tests, 1 failed on the moved reference below, green after its test was restated.
- **Not cured:** a junction the compile itself mints on the supply's fluid keeps the default contents (left so by the brief; nothing booked,
  D46). In `ConvertersTest` 9.8 kg of such water at the fill port keeps the tank at 90 mg/kg for a supply of 110.

### Fault 17, traced, nothing built: a make-up valve that asks for more than its line passes
- **Expected:** the line passes 0.22 kg/s, its cap, and runs.
- **Found (measured):** the valve is opened as it should be, but the pass starts from the shut line: no flow, 1 bar everywhere. The open line needs
  about 16 bar ahead of the loop's 47 mm run. The first Newton steps throw the loop's flows far past their caps, where a flow's row no longer
  depends on it, and the matrix is singular. The second start the step has (valves shut first) ends at the same place.
- **On a small line:** from the shut line's point 1 to 9 passes fail before it runs; from the network's balance none does.
- **Proposed:** where both starts fail, one more from the balance with the valve open. Tried on scratch: used once, and run D's loop test passes.
  It does not help fault 12's hold at tick 3103.

### References that moved
Faults 8 and 11: none. Fault 15: `ConvertersTest`, hardness and dissolved salts on the island 14.460 to 14.708 g, the fill's own. `fluidSolverRegression`, the GameTests and the campaign are due and wait for the final lane.
