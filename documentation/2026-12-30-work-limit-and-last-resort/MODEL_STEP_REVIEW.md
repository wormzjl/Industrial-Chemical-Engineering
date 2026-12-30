# Package C: the model's step where the exact step first fails

**Branch:** `claude/booking-from-start-27ecae`, from `9c717e511`; last code commit `89a8c6bd1`. **Status:** built, gate and picked tests green. Not merged.

## Summary

Where the exact solve of a time step fails, the step is now tried once on a pressure and flow balance of the island and booked exactly from its start. If that try is refused, everything stands as the failed solve left it and the shorter exact step follows, as before.

- **Cases (29):** all solved, 165 steps taken and 19 refused (before: 174 and 28), 8,204,050 state calls against 10,587,949 (x0.77). With the first scope the model steps in on **3 of the 29 cases**; 26 end as before to the last printed digit.
- **Saved jobs (19):** all solved, 115 and 10 (before: 116 and 11), 1,109,023 calls against 1,138,795 (x0.97). The model steps in on one of them.
- **Tries on the cases:** 10, of which 3 stand. 4 are refused at an empty line, 3 because the rounds do not stand. All ten are failures of the search; no first failure is of another kind.
- **Bounds:** no vessel (1 %) and no flow (6 % of the largest) is over its bound. One fitting is over 2 K (2.59 K), in one case and in the job of the same plant.
- **Lane tests:** all picked classes pass. No numeric reference moved. Two tests of behaviour are restated, and one found a defect of the step, now refused ("Lane tests").
- **A pump's or compressor's mode** in a model step is the exact step's in every situation measured ("The movers' modes").

## What was built

| Commit | Content |
|---|---|
| `598925418` | C0: the scope and the two-round rule, tried in the probe |
| `11cf60c8f` | C1: `PressureFlowModel` |
| `f0c3833e2` | C2, C3: `PassiveStepSolver.modelStep`, the refusals, the counters of `SolverDiagnostics` |
| `9bd94f02e` | C4, C5: the interval counts model steps, does not certify on them and says so |
| `345e46335` | C6: `PressureFlowModelTest`, `ModelStepTest`, one test in `IslandCertificateTest` |
| `0a267138a` | The probe's prototype retired; `598925418` is the last commit that holds it |
| `91825bae7` | C5 as ruled: the constant in `DataRangeNotices`, its key on the screen |
| `f67b13117` | A booking that does not settle refuses the step; two tests restated |
| `4275084e9`, `336251561` | The movers' modes in a model step, asserted against the exact step's |
| `89a8c6bd1` | Only a rejected trial refuses the step; every other exception passes through |

The model step is refused, and the exact search goes on, for: an island with a filter or solids, an empty line first reached, a vessel that is dry or runs dry, a balance without an answer, rounds that do not stand, a booking that does not settle, a booking the conservation audit refuses. Each is counted in `modelStepsRefused`.

A refusal is a `SparseNewton.Nonconvergence` or an `IllegalArgumentException`: what `PassiveIntervalSolver` takes for a rejected trial, the thermodynamics' refusals and phase holds among them. Any other exception (the job's deadline, a cancellation, a defect of the model) restores the state the failed exact solve left and reaches the caller as it is, uncounted. `ModelStepTest` throws one at two places in the try; the exact step after it equals, to the last bit, the one after the same failed exact solve with no try.

## Where it differs from the brief

- **A refused try restores the state the failed exact solve left**, not the state before that solve. The shorter step then starts exactly as it does without the package. Proof (C0, probe): with every try refused, all 29 cases equal the runs before to the last digit.
- **Two model rows were wrong in the trial's prototype too** and are corrected in `PressureFlowModel`: past the 100 m/s cap a line's row vanished, so a 200 m line at rest read its cap (0.67 kg/s) for 0.25; and a line between two standing pressures was not swept when the Newton stalled.

## A model step the interval refuses (added 2026-12-30, 23:25)

**The defect, found by cold fuzz seed 226.** The try's contract is that the shorter step after it is the one it always was. That held where the model's step was refused by the solver. It did not hold where the step was solved and the interval then refused its size.

- **What should happen:** an empty tank just placed is filled from 26 to 52 bar. A step of 0.2 s changes the tank far too much, so it is refused and shorter steps follow from the same start.
- **What happened:** the 0.2 s step was solved on the model and refused for a state change of 9.4. Its point (flows, heads, modes, structure) stayed as the start of the next try. That point is the end of a full step, and the exact solve found no answer from it at any size: 19 more tries, then a hold at residual 0.264.
- **The fix (`04209dc56`):** `PassiveStepSolver.beforeModel` keeps what the failed exact solve left. The next solve puts it back, a rate solve too. It is let go where the interval accepts the step (`markBackwardEulerAccepted`) and where a job ends or starts (`rest`).
- **Why the hook is the acceptance and not a comparison of the states:** where solids settle after the last refused try, the next start holds other states and is still not the model step's end.
- **`Marks` also holds `acceptedPipes` and `acceptedNodeIds`** now: the closures at a solve's start read them. Nothing else had to be added. `askEmptyLines` writes into the step's own heads, and `lastSolve` is empty after either solve. Runs the interval reopens between two tries stay asked for.
- **Tests:** `ModelStepTest.aModelStepTheIntervalRefusesLeavesNothingBehind` compares the shorter step bit for bit with the one after the failed exact solve alone, at every point where one failure fails the solve. `anAcceptedModelStepHandsItsPointOn` holds the other half.
- **Proof:** the seed alone on the fix, each trial printed. It runs clean to tick 15,063. The 0.2 s trial is solved on the model and refused as before; all 179 tries after it in the seed were solved, all exactly; six of them were refused for their state change.
- **Replay gate against the run before (`r4`):** 29 of 29 cases and 19 of 19 jobs, every end equal to the last printed digit, every case's calls equal. No case refuses a model step's size, so none moves.

## The movers' modes

A model step reports a mover's mode as the exact step does for the same end (ruled 2026-12-30). The exact step's own code cannot be shared: `DeviceModes.nextMode` says only whether a pump leaves the mode its pass was solved in, and a pump bound by gas is shut by `DeviceModes.cavitates`, which reads a failed iterate. So the model reads the mode from the mover's balance at its answer (`PressureFlowModel.movers`):

- **no flow, and its line asks for more than it lifts there:** `CLOSED`. What it lifts is its rise after the suction limit has taken its part, so the pump bound by gas is this case too;
- **no flow, and the line holds its head** (shut beyond the pump): `MOVER_LAW`;
- **flow, its rise cut by the suction limit:** `PUMP_SUCTION_LIMIT`; any other flow: `MOVER_LAW`.

"More than it lifts" means by more than `DeviceModes.shutoffBand`, the band of the exact step's own modes.

| Situation | Exact step | Model step | Model's balance at no flow |
|---|---|---|---|
| Dead-headed against a shut valve, 300 kPa of rise | `MOVER_LAW` | `MOVER_LAW` | under 0.3 Pa |
| Line asks 745 kPa, it lifts 300 | `CLOSED` | `CLOSED` | -445 kPa |
| Runs, held back by its suction | `PUMP_SUCTION_LIMIT` | `PUMP_SUCTION_LIMIT` | - (flow 1.5 % off) |
| Bound by gas (`BoundPumpTest`), nine model steps | `CLOSED` | `CLOSED` | -2.3 to -13.4 MPa |

- `ModelStepTest` solves the exact step on the first three and on a running pump, and asserts that the model step's mode of every mover equals it. The bound pump's exact step fails where the model's is taken; its `CLOSED` there is what the exact steps around it say.
- A pump that is dead-headed with its suction inside the limit's band has no fixture; by its balance it reads `MOVER_LAW`.
- A `CLOSED` mode does not hold a pump off: one the step before had shut runs in the next model step when its line asks for less (1.99 kg/s, as the exact step).
- **Effect:** bottoms-pump-outruns falls from 38,398 to 25,369 calls, because the exact step after the model's starts with the pump on its suction limit. The other cases keep their counts.

## C0: scope and rule, in the probe

| Form | Solved | Taken/refused | Calls | Over a bound: vessel, flow, fitting |
|---|---|---|---|---|
| Before | 29 | 174/28 | 10,587,949 | - |
| Trial's form f | 29 | 162/16 | x0.77 | 0, 1, 2 |
| First scope (empty lines and dry vessels left out) | 29 | 165/19 | 8,222,688 (x0.78) | 0, 0, 1 |
| **With the two-round rule (taken)** | 29 | 165/19 | 8,217,050 (x0.78) | 0, 0, 1 |
| Without the early answer | 29 | 165/19 | 8,222,688 | 0, 0, 1 |

- The two-round rule (the rounds stand when two in a row are under the bound) costs nothing on the cases and 0.8 % on the jobs. It cures the wrong answer on `U-500-2752_4514` with 20 rounds: 6.32 % flow error without it, 0.048 % with it.

## C7: replay gate on the production build

| | Solved | Taken/refused | Calls | Equal to before, last digit |
|---|---|---|---|---|
| Cases | 29 of 29 | 165/19 | 8,204,050 (x0.77) | 26 |
| Jobs | 19 of 19 | 115/10 | 1,109,023 (x0.97) | 18 end states show no difference at the comparison's digits |

The cases whose cost moved; all others are unchanged:

| Case | Taken/refused before | now | Calls before | now | |
|---|---|---|---|---|---|
| bottoms-pump-outruns | 3/1 | 2/0 | 56,622 | 25,369 | x0.45 |
| bottoms-pump-starts | 7/4 | 7/4 | 93,981 | 95,462 | x1.02 |
| header-spillback-opens | 7/4 | 3/0 | 48,071 | 11,789 | x0.25 |
| hydrogen-network-3701 | 11/3 | 11/3 | 1,815,594 | 1,840,325 | x1.01 |
| starved-quench | 4/1 | 4/1 | 1,543,898 | 1,563,733 | x1.01 |
| valves-in-turn | 7/4 | 3/0 | 3,217,873 | 855,462 | x0.27 |

Three cases carry the whole gain: valves-in-turn alone gives 2.36 of the 2.38 million calls saved. The three cases whose tries are refused cost 1 to 2 % more.

## Lane tests

- **First run**, at `345e46335`: `select --since 9c717e511` picked 881 classes, no `FULL` line; run without `LanguageFilesTest`. 3,652 tests, 3 failed, all on behaviour.
- **Second run**, at `4275084e9`: `select --since 345e46335` picked 506 classes. 1,966 tests, all pass, the three among them.
- **Third run**, at `336251561`: `select --since 4275084e9` picked 472 classes. 1,818 tests, all pass.
- **Last run**, at `89a8c6bd1`: `select --since 336251561` picked 597 classes (551 `test`, 46 `holdGates`), no `FULL` line. 2,464 tests, all pass. The other classes' pass stands.
- An exact step fails, and the model step starts, in 34 of the 597 classes; in 15 of them a model step stands.

| Test | What happened | Done |
|---|---|---|
| `DropLegColdStartTest.aLegNothingFlowsThroughStandsOnItsColumn` | **A defect of the step.** Its booking never settled and was accepted all the same. The foot fitting read 2,712, 4,272 and 5,832 K on the next steps, reached the 6,000 K box, and the island held | `ConservativeTransport.FromStart` says whether its last booking agrees with its guide; the step is refused where it does not. The test is unchanged |
| `BoundPumpTest.aPumpOnBoilingWaterStandsBoundAndHoldsNothing` | **Moved behaviour.** It reads the pump's suction tee at slice ends. Before, three of eight 20 s ends held steam (23, 39 and 60 % of the volume); with the model's steps none did, though steam stood there within the slices | The same 160 s in 40 slices of 4 s, same assertions: 15 ends hold steam. With none it still fails |
| `NetworkRegimeTest.aRejectedTrialRestartsFromTheSameConservedStateAtTheSmallerStep` | It forced one failure; the model took that step, so nothing was rejected | A second failure refuses the model's try, so the test also covers that a refused try leaves no trace |

In the bound pump's plant the model's steps pass 48.53 kg/s through the bleed where the exact ones pass 48.95 (0.9 %), and the tee stands within about 2 K of the exact steps'.

**Why the drop leg's booking does not settle (measured).** It is not a fitting nothing flows through. The drum gives 7.41 kg in the step and keeps 4.97. Each booking prices what leaves the drum at the drum's end state of the booking before, so an error comes back times -7.41/4.97 = -1.49; the trace grows by 1.48 to 1.49 a round, and 12 rounds diverge. Any vessel that gives more than it keeps in a step does this.

## Open

- **The notice's prefix.** "outside data range:" does not describe this notice, nor the amine one. A neutral marker is a small GUI change for the owner to rule on; it is not part of this package.
- A pump shut by its suction limit in a model step shows the rise it could still give there; the exact step shows what its line asks.
- **A vessel that gives more than it keeps in a step** has its try refused. Solving the vessels' heat together with the fittings' would probably cure it.
- **Readings that stand still over a model step:**
  - an air cooler's share of air, read by its page (`HeatPresentation`, `ViewBuilder`), its fans' power draw (`ElectricStores`), its limit status and its fan noise (`FluidWorldAuthority`);
  - a fitted bypass valve's mass target and its side's limit, read by the exchanger's page and status (`HeatPresentation`, `FluidWorldAuthority`) and by the next step's start;
  - the asked ports, read by the check units (`CheckCut`) when an interval ends on a model step: they keep what their line last told.
- A flow valve set above a choked line's flow bounds the line 0.15 % under its cap.
- Not in the model's scope: solids, filters, an empty line's first fill, dry vessels.
- The 2.59 K fitting of `joined-8052_16985` (bottoms-pump-outruns) is not traced.
