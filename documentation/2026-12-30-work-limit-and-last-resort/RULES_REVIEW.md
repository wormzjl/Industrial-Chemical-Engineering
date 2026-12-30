# Package D, third part: each remaining answer to a failed pass, tested by removal

2026-12-30, on `9c82a673d` (owner: "Test all 12"). The trials changed nothing under `src/`. The owner then ruled "Remove the four"; what was built is in the last section. A removal was tried to see what breaks; no run here proves a fix.

## Summary

1. **Three of the 12 answers are candidates for removal:** `shutReversed`, `flashes` and `openStarved`. So is `LineCapacity.throttle`, which is not among the 12. Everything we have in which they fire still passes and solves without them.
2. **Together they are 229 lines net of `src/main`**, 166 of them `throttle`. Without all four, the 29 cases end in the same states to the last printed digit at x0.913 of the state calls, the 19 jobs at the same calls, and their 11 lane classes pass (93 tests).
3. **Eight of the 12 are needed**, and so is `refuted`: a plant's test, a replay or a random world breaks without each.
4. **`openPumping` is not a candidate, by one fitting.** All its lane tests pass and the replays are 7 % cheaper without it, but long-hydrogen-outage ends with a fitting 17.8 K off (bound 2 K).
5. **None is without evidence.** The five that never fired on the replays all fire in lane tests.

| Answer | Fires: replays | Lane tests | Random worlds | Without it: replays | Lane tests | Random worlds | Lines net | Verdict |
|---|---|---|---|---|---|---|---|---|
| `foldedIterate` | 29 | 752 | 2,398 | 1 case at the cap | 5 fail | - | 13 | **needed** |
| `openPumping` | 15 | 52 | 0 | solve, x0.93 to 0.97; 1 fitting 17.8 K off | pass | - | 29 | **not a candidate** |
| `shutReversed` | 2 | 10 | 1 | solve, x0.91, same ends | pass | same end | 21 | **candidate** |
| `openForLevel` | 7 | 12 | 0 | solve, x1.056; fittings to 29 K off | 3 fail | - | 24 | **needed** |
| `cavitates` | 7 | 64 | 6 | 1 case and 2 jobs do not solve | 4 fail | - | 36 | **needed** |
| `stalled` | 6 | 424 | 1,073 | 1 case at the cap | 1 fails | - | 45 | **needed** |
| `runsDry` | 1 | 262 | 14 | 1 case at the cap (first part) | not run | - | - | **needed** |
| `startedPumps` | 0 | 70 | 0 | - | 1 fails | - | 41 | **needed**, one step |
| `flashes` | 0 | 4 | 204 | - | pass | clean | 28 | **candidate** |
| `openStarved` | 0 | 5 | 0 | - | pass | - | 14 | **candidate** |
| `drainedSeeds` | 0 | 109 | 140 | - | 1 fails | clean | 43 | **needed**, one step |
| `bubbleFlashes` | 0 | 11 | 0 | - | 3 fail | - | 102 | **needed** |
| `throttle` | 0 | 9 | 0 | - | pass | - | 166 | **candidate** |
| `refuted` | 0 | 46 | 252 | - | pass | **1 seed holds** | 9 | **needed** |

**What to know before ruling:**
- `flashes`: cold seed 48 stays clean, but freezes 117.8 kg of crystals where it froze 108.9. Neither is nearer: the seed's amount does not settle as the steps shrink, and runs from 53 to 118 kg ("Built").
- `throttle`: its own case, a pump's line too high for the flow asked, is still tested (`FlowValveLineTest`) and passes without it. The vacuum feed line it was written for no longer reaches it.
- `openStarved` and `throttle` fire in lane tests alone, 5 and 9 times. The random worlds cannot try them: their valves hold a pressure, not a flow.
- `startedPumps` and `drainedSeeds` each rest on one test that asks the solver for a single step. In the game a shorter step would be tried. Whether the plants would run without them was not tested further.
- The GameTests and the regression class were not run with any answer out.

**Ruled (owner, 2026-12-30: "Remove the four") and built:** `shutReversed`, `flashes`, `openStarved` and `LineCapacity` are gone, 232 lines net under `src/main` (section "Built"). The nine other answers and `refuted` stay.

## What each run was

No result of an instrumented or changed build is in this branch's `build/test-results`. The lane trials ran in a scratch worktree, now removed.

| Step | Build | Runs |
|---|---|---|
| R0 | the counting solver over the build's | 378 classes of `test` and `holdGates`, 2,581 tests, all pass |
| R1 | the counting solver | 200 seeds of each of the four distributions |
| R2 | the counting solver with one answer left out | the cases and jobs where it fires |
| R3 | the source with one answer taken out | the lane classes where it fires, from `select`'s picks |
| R4 | the four candidates out | all 29 cases, all 19 jobs, their 11 lane classes |

- **The selection of R0** is `select` on the counting change alone, not `--since f0c3833e2~1` as the brief had it. That range holds package A's kernel change and picks 720 classes. The classes left out do not load the changed solver, so no answer can fire in them. `select` also named one regression class (`fluidSolverRegression`), which was not run.
- **Does an answer change anything when it does not fire?** No: each returns "nothing" and leaves its inputs alone. One has an effect later: where `startedPumps` filled a line, the next shorter try fills it before its first pass. That was counted apart and happened 0 times.
- **In R3 every class of the map was picked by `select`.** `throttle` was run twice: the first trial deleted all of `FlowValveLineTest`, plant tests too. The second keeps them and drops the one test of `LineCapacity.run`.
- **What the tests lost with the code:** one count in `ShortValveTest` (`openPumping`), one count in `UnbalancedValveSetTest` (`shutReversed`), two tests of the method in `FirstOilTest` (`stalled`), one test of `LineCapacity.run` in `FlowValveLineTest` (`throttle`). `flashes` and `openStarved` have no test of their own.

## R0: where each fires in the lane

| Answer | Times | Classes / tests | Where |
|---|---|---|---|
| `foldedIterate` | 752 | 32 / 53 | `LevelLoopBlanketStartTest` 342, `WaterReadingsTest` 198, `BoundGasIslandTest` 34, `FlowValveCapacityTest` 26, `BlanketDrainWorldTest` 21, `BoundPumpTest` 21, `DropLegColdStartTest` 18, `HoldClassWorldsTest` 18, `WaterIntoCryogenicMethaneTest` 13, `ConvertersTest` 6, `PlaceholderTakeClosureTest` 6, `AbsorberRunTest` 5, `McpGameplayRegressionTest` 5, `SaltEntryEngineTest` 5, `StillLineWorldTest` 4, `LiquidFullTankOutletsTest` 3, `WetDryIslandsTest` 3, `HydroLoopWorldTest` 3, `StarvedRegulatingValveTest` 2, `BottomNozzleDrawTest` 2, `FittingVolumeTest` 2, `GasBlanketTest` 2, `MachineMoverTest` 2, `NetworkRegimeTest` 2, `TraceStepFloorTest` 2, `ColumnTurningFeedRunTest` 1, `BackwardEulerStepTest` 1, `InletPhaseTest` 1, `OpenTankTest` 1, `PhasePortPriorityTest` 1, `TagTransportTest` 1, `HeldIslandCapturesTest` 1 |
| `openPumping` | 52 | 15 / 17 | `LevelLoopBlanketStartTest` 12, `FlowValveCapacityTest` 9, `BlanketDrainWorldTest` 7, `DropLegColdStartTest` 6, `HeldJobCasesTest` 5, `FittingVolumeTest` 3, `StarvedRegulatingValveTest` 2, `CheckLoopWorldTest` 1, `CheckCutTest` 1, `CompressorsInSeriesTest` 1, `BoundPumpTest` 1, `PlaceholderJunctionTest` 1, `PlaceholderTakeClosureTest` 1, `ShortValveTest` 1, `HeldIslandCapturesTest` 1 |
| `shutReversed` | 10 | 4 / 4 | `BoundPumpTest` 5, `InlineFilterLineHoldTest` 3, `UnbalancedValveSetTest` 1, `HeldJobCasesTest` 1 |
| `openForLevel` | 12 | 5 / 8 | `FlowValveLineTest` 6, `HeldJobCasesTest` 3, `CheckLoopWorldTest` 1, `SteamTurbineConnectionTest` 1, `UnbalancedValveSetTest` 1 |
| `cavitates` | 64 | 18 / 24 | `StorageCutTest` 14, `FlowValveCapacityTest` 11, `StorageWorldTest` 8, `SlurryTankPumpTest` 5, `BoundPumpTest` 5, `StillLineWorldTest` 3, `StillLinesTest` 3, `HeldJobCasesTest` 3, `RisingGasWorldTest` 2, `ShaftCouplingTest` 2, `PumpAheadOfFlowValveTest` 1, `PumpCavitationTest` 1, `FlowValveLineTest` 1, `ModelStepTest` 1, `PlaceholderTakeClosureTest` 1, `PlungerPumpMoverTest` 1, `PressureFlowModelTest` 1, `StarvedPumpPassTest` 1 |
| `stalled` | 424 | 24 / 36 | `LevelLoopBlanketStartTest` 270, `FlowValveCapacityTest` 55, `WetDryIslandsTest` 19, `WaterReadingsTest` 16, `DropLegColdStartTest` 12, `BlanketDrainWorldTest` 9, `ColumnTagsTest` 7, `ColumnTurningFeedRunTest` 6, `StarvedRegulatingValveTest` 5, `BoundPumpTest` 4, `FittingVolumeTest` 3, `JunctionCrystalSettleTest` 3, `RisingGasWorldTest` 2, `StillLinesTest` 2, `HeldJobCasesTest` 2, `CheckLoopWorldTest` 1, `LiquidCo2LetDownTest` 1, `PumpCavitationTest` 1, `ReliefValveWorldTest` 1, `StorageWorldTest` 1, `WaterAtAGasPumpTest` 1, `PlaceholderTakeClosureTest` 1, `PortRestartTest` 1, `HoldClassWorldsTest` 1 |
| `runsDry` | 262 | 10 / 11 | `HoldClassWorldsTest` 182, `DropLegColdStartTest` 25, `LevelLoopBlanketStartTest` 20, `StarvedRegulatingValveTest` 13, `CondensingSteamTest` 8, `DrainedVesselTest` 8, `FedTankOpenOutletsTest` 2, `SharedSourceDepletionQualificationTest` 2, `CoolingTowerTest` 1, `HeldJobCasesTest` 1 |
| `startedPumps` | 70 | 4 / 12 | `FlowValveCapacityTest` 50, `PlaceholderTakeClosureTest` 10, `LiquidHighPointTest` 9, `JoinedMainTest` 1 |
| `flashes` | 4 | 3 / 3 | `RigidVesselTest` 2, `BlanketDrainWorldTest` 1, `WaterReadingsTest` 1 |
| `openStarved` | 5 | 2 / 2 | `PressureFillLawTest` 4, `ReversedCheckValveTest` 1 |
| `drainedSeeds` | 109 | 5 / 5 | `LevelLoopBlanketStartTest` 100, `BlanketDrainWorldTest` 3, `TagTransportTest` 3, `StillLinesTest` 2, `SlotRatioStepTest` 1 |
| `bubbleFlashes` | 11 | 2 / 3 | `PlaceholderTakeClosureTest` 7, `LiquidHighPointTest` 4 |
| `throttle` | 9 | 2 / 4 | `FlowValveCapacityTest` 8, `FlowValveLineTest` 1 |
| `refuted` | 46 | 10 / 12 | `LevelLoopBlanketStartTest` 26, `BoundPumpTest` 7, `DropLegColdStartTest` 3, `StillLineWorldTest` 3, `RisingGasWorldTest` 2, `BlanketDrainWorldTest` 1, `StarvedRegulatingValveTest` 1, `WetDryIslandsTest` 1, `GasBlanketTest` 1, `InletPhaseTest` 1 |

A failed pass: 2,833 times in 80 classes. The model's step stood 63 times and was refused 636 times. The second start was made 46 times and solved 19.

## R1: where each fires in random worlds

`refused=0` in all 800 worlds, the solver's counters equal the stored runs, and the one hold is the stored one (coking 6). Times, with the number of seeds in brackets.

| Answer | Cold random | Bundled random | Bundled defaults | Coking random |
|---|---|---|---|---|
| `foldedIterate` | 1,409 (28) | 519 (11) | 0 | 470 (16) |
| `stalled` | 317 (7) | 342 (5) | 0 | 414 (7) |
| `flashes` | 203 (1) | 1 (1) | 0 | 0 |
| `drainedSeeds` | 12 (1) | 128 (2) | 0 | 0 |
| `runsDry` | 2 (1) | 0 | 12 (3) | 0 |
| `cavitates` | 0 | 3 (1) | 0 | 3 (1) |
| `shutReversed` | 0 | 0 | 0 | 1 (1) |
| `refuted` | 90 (5) | 115 (6) | 0 | 47 (10) |
| Failed passes | 2,926 (31) | 1,897 (14) | 12 (3) | 1,777 (21) |

Never: `openPumping`, `openForLevel`, `startedPumps`, `openStarved`, `bubbleFlashes`, `throttle`.

**Seeds without the answer** (added to the brief: the verdict "everything it fires in still solves" needs them). Only the seeds in which it fires, for the answers whose lane tests had not already decided.

| Taken out | Seeds | Clean | Newton iterations | What differs |
|---|---|---|---|---|
| `shutReversed` | coking 145 | 1 of 1 | 3,165 to 3,117 | nothing |
| `flashes` | cold 48 | 1 of 1 | 54,502 to 48,180 | crystals 108.9 to 117.8 kg |
| `flashes` | bundled 118 | 1 of 1 | 7,608 to 7,518 | nothing |
| `drainedSeeds` | cold 183 | 1 of 1 | 109,456 to 108,388 | crystals 0.0815 to 0.0834 kg |
| `drainedSeeds` | bundled 47, 118 | 2 of 2 | 85,239 to 70,929 | nothing |
| `refuted` | cold 29, 101, 157, 178, 183 | 5 of 5 | 134,196 to 145,813 | crystals, 0.1 to 12 % |
| `refuted` | bundled 47, 108, 145, 156, 164, 188 | **5 of 6** | 100,447 to 169,727 | **188 holds**: "Substep refinement exhausted" at tick 2,209; it ran to 13,782 |
| `refuted` | coking, 10 seeds | 10 of 10 | 319,202 to 322,147 | nothing |

## R2: the six that fire on the replays, each taken out

Where the answer fires, against the build (all 29 cases 6,927,874 state calls, all 19 jobs 1,096,460).

| Taken out | Solved | State calls, all cases / all jobs | New over a bound |
|---|---|---|---|
| `foldedIterate` | **3 of 4 cases** | - | long-hydrogen-outage stops at the cap of 3,000,000 calls |
| `cavitates` | **2 of 3 cases, 2 of 4 jobs** | - | wash-pump-line-fills, joined-1602_16867 and joined-2001_16867: refinement exhausted, 20 model steps refused in each |
| `stalled` | **1 of 2 cases**, 1 of 1 job | - | long-hydrogen-outage at the cap |
| `openForLevel` | 3 of 3, 3 of 3 | x1.004 / x1.379, together x1.056 | fittings 13.8, 20.0 and 29.4 K off |
| `openPumping` | 4 of 4, 1 of 1 | x0.933 / x0.968 | one fitting 17.8 K off, long-hydrogen-outage; its vessels 0.19 %, its end flow 4.1 % |
| `shutReversed` | 2 of 2 | x0.913 / - | none; the end states are equal |

`shutReversed` costs work where it fires: valves-in-turn takes x0.30 of its calls without it and header-spillback-opens x0.54. The model's step takes both over.

## R3: each taken out on the lane tests in which it fires

| Taken out | Classes / tests run | Tests it fires in | Fail | What breaks |
|---|---|---|---|---|
| `foldedIterate` | 32 / 292 | 53 | 5 | Holds: a cold drop leg, a blanketed drum's level loop. A water line that comes to rest no longer does. Two steps with a trace in a junction |
| `openPumping` | 15 / 116 | 17 | 0 | - |
| `shutReversed` | 4 / 39 | 4 | 0 | - |
| `openForLevel` | 5 / 54 | 8 | 3 | A turbine set to 0.25 kg/s passes 0.50. wash-water-arrives goes over its bound of calls. A count in `UnbalancedValveSetTest` (2 for 1) |
| `cavitates` | 18 / 149 | 24 | 4 | A slurry tank's line holds. A plunger pump on a filling line has no step. wash-pump-line-fills over its bound. A count of passes (6 for 3) |
| `stalled` | 24 / 205 | 36 | 1 | A cold rig that stepped from its own flash runs out of step sizes first |
| `startedPumps` | 4 / 29 | 12 | 1 | `PlaceholderTakeClosureTest`: one step of a pump that starts on an empty line does not converge |
| `flashes` | 3 / 9 | 3 | 0 | - |
| `openStarved` | 2 / 20 | 2 | 0 | - |
| `drainedSeeds` | 5 / 69 | 5 | 1 | `SlotRatioStepTest`: a settled tank's step of 0.1 s does not converge |
| `bubbleFlashes` | 2 / 11 | 3 | 3 | A line whose high point runs part full has no step at any size |
| `throttle` | 2 / 25 | 4 | 0 | - |
| `refuted` | 10 / 32 | 12 | 0 | - |

No failure is a test of the removed method alone; those went with the code. The two counts named above are numbers of passes, not behaviour, and decide nothing.

## R4: the four candidates together

| | Solved | Steps/refused | State calls | Against the build |
|---|---|---|---|---|
| 29 cases | 29 | 165/19 | 6,325,487 | x0.913; every printed end state equal |
| 19 jobs | 19 | 115/10 | 1,096,458 | x1.000 |

Their 11 lane classes, all four out at once: 93 tests, all pass. The quick check was not run with all four out.

## Built

One commit each: `2d56c81db` (`shutReversed`), `aafbb296c` (`openStarved`), `a8077f16b` (`flashes`, which is in `PhaseActiveSet`), `22446a185` (`LineCapacity`, the whole file). A pass that fails where one of them fired now goes on to the next answer, or the model's step or a shorter step takes over.

| File under `src/main` | Added | Removed |
|---|---|---|
| `LineCapacity` | 0 | 156 |
| `PassiveStepSolver` | 5 | 30 |
| `DeviceModes` | 4 | 28 |
| `PhaseActiveSet` | 2 | 27 |
| `SolverDiagnostics` | 2 | 4 |
| `StartSeeds` | 4 | 4 |
| `BalanceStart`, `PressureFlowModel`, `StepEquations`, `FluidThermodynamics` | 1 each | 1 each |
| Together | 21 | 253 |

- **A flow valve now regulates its own set everywhere.** The lower limit a line could give it for one solve is gone, so its row, the balance, the seeds and the mode test read `targetMassFlow` directly.
- **A valve whose supply holds nothing at the step's start still starts open** (`initialModes`). Only the change inside a failed pass is gone.
- **Gone with them:** the counter `reversedValvesShut`, its count in `UnbalancedValveSetTest` with the lines that switched counting on, and the test of `LineCapacity.run` in `FlowValveLineTest`. No plant's test was changed. `bubblePressure`, `flashAt` and `FLASH_STEP` in `StartSeeds` are private again.
- The code guide's pages `fluid-step.md`, `process-control.md` and `fluid-interval.md` no longer name them. `tools/engine-probe/answers.cjs` follows the source; the form that counts all of them is in `6f8fa5176`.

**Picked tests:** `select --since dab6e3f86` picked 558 classes (536 of `test`, 19 of `holdGates`, 3 of `columnGates`), no `FULL` line. 3,828 tests, all pass, in one run after the last commit. No numeric reference moved and no assertion was changed.

**Replay gate**, against the stored run `r0` of the build before:

| | Solved | Steps/refused | State calls | Before | Ends |
|---|---|---|---|---|---|
| 29 cases | 29 | 165/19 | 6,325,487 | 6,927,874 (x0.913) | every printed end state equal |
| 19 jobs | 19 | 115/10 | 1,096,456 | 1,096,460 (x1.000) | equal |

The jobs were expected at 1,096,458. joined-3501-2 and joined-3501-3 count 2 calls more or fewer from run to run, in the build before too. The model's step stood and was refused as often as before (3 and 7 on the cases, 1 and 4 on the jobs). Failed passes: 72 for 87 on the cases, 20 for 20 on the jobs.

**Quick check**, seeds 1 to 200 of each distribution. `refused=0` in all 800 worlds.

| Distribution | Clean | Held | Newton iterations, before and now | Failed passes | Model stood / refused, before | Now |
|---|---|---|---|---|---|---|
| cold random | 200 | none | 367,191 / 360,869 | 2,926 / 2,605 | 1 / 725 | 1 / 604 |
| bundled random | 200 | none | 169,853 / 169,763 | 1,897 / 1,894 | 8 / 349 | 8 / 349 |
| bundled defaults | 200 | none | equal | 12 / 12 | 0 / 0 | 0 / 0 |
| coking random | 199 | 6, as stored | 487,149 / 487,101 | 1,777 / 1,776 | 183 / 150 | 183 / 150 |

**Seeds whose end differs: one, cold 48.** It freezes 117.8 kg of crystals where it froze 108.9; its other printed end values are equal. Bundled 118 and coking 145 take slightly different passes to the same end.

### Cold 48: why the two differ, and which is nearer

- **The plant.** Two rigid tanks, one after the other, take LNG at about 150 K and CO2 gas. The CO2 freezes in them. A tank runs full of liquid, its last gas pocket closes, the pressure jumps, and the pocket opens again.
- **Where they part, 2.45 s.** The first tank stands full at 72 bar. `flashes` gave the 0.55 s step an answer, which the step control then refused as too large a change, and a step of 0.27 s was taken. Without it that pass has no answer; the 0.27 s step is refused for its change and one of **0.14 s** is taken. So the new build takes the shorter step here. Both come to the same tank within 0.02 kg.
- **Where it begins to matter, 23.7 s.** The pocket opens again. Here the build before takes the shorter step, 1 s against 2 s, because a failed pass had already cut its step. It leaves 400.8 kg in the tank, the new one 392.1 kg.
- **Then the amounts wander.** At 300 s both hold 91.8 and 91.9 kg of crystals; at the end 108.9 and 117.8.
- **Neither is nearer.** Traced on both builds with every step capped:

| Longest step | Before, kg | Now, kg |
|---|---|---|
| the step control's own | 108.9 | 117.8 |
| 0.5 s | 118.3 | 109.6 |
| 0.1 s | 53.0 | 53.0, every step equal |
| 0.02 s, at 350 s | not run | 104.4 (then the count of steps in an interval ends it) |

  With a cap of 0.5 s the order turns round. At 0.1 s `flashes` changes nothing, and the end is half of the others. The amount does not settle as the steps shrink, so the 8.9 kg lies inside what the step size alone does in this plant. That is a finding about the closing gas pocket, not about `flashes`, and it was there before this batch's removals.

**Not run, for the final lane:** the regression class (`fluidSolverRegression`), which `select` names, and the GameTests.
