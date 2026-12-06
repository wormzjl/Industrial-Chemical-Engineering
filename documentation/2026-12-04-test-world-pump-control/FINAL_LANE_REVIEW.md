# Final lane of the batch at `a08e15f05` (2026-12-07)

`bash tools/merge-lane/lane.sh head` once, in the batch worktree, at `a08e15f05` (thread D, on the main thread's request). No other Gradle client and no dev client ran at its start. Output in the worktree's `tmp/merge-lane/head/` and `tmp/merge-lane/lane-head.log` (git-ignored). The lane folder of 0.39.1's follow-up lane was set aside first as `tmp/merge-lane/head-0391-followup/`.

## Summary

| step | due because | result |
|---|---|---|
| test | 662 files changed since main `6bec08cdd` | **pass**: `test` 723 classes, `holdGates` 12, `equipmentGates` 42 (`columnGates` none); 4 961 tests, 0 failures, 0 errors. 777 load sets saved, every one with its methods. |
| regression (chain-100 exact) | `PassiveStepSolver` changed | **fail, known move**: 40 values at round-off, the same values and maxima as FEED_STOP_REVIEW.md section 10.4 (form A, `2b0903dd3`). |
| gametest | `AccessoryInstallGameTests` and more changed since its last run (`00ad33c37`, 2026-12-04) | **fail, new**: 3 of the required tests fail in a fresh world (run id `lane-1207-0137`). |
| campaign | `AlarmSettings` and more changed since its last run (`2b0903dd3`) | **no new hold**: cold 16 of 18, bundled 14 of 14, coking 30 of 36; no budget-class (C, F) hold. |

**Dropped classes.** None: every picked class has its results (778 pick lines for classes; the one without its own file is the `CrudeUnitSampleTest$*` pattern, whose nested suites are there). No crash in the test JVMs.

**chain-100.** Exact mode fails on 40 values. Largest deviations: moles 3.929e-15 relative (node 50, moles[15], 11.303629404655327 to 11.303629404655283); temperature 1.705e-13 K (node 6); phase fraction 3.3e-16 (node 42); flow 4.2e-12 relative (pipe 13, a difference of 6.0e-15 kg/s against the controller allowance of 3.1e-8 kg/s); pressure 1.7e-10 Pa on 150 661 Pa (node 1). These are section 10.4's numbers to the last digit: the converged balance now hands the step its own Newton root as start flows. Bound: `NEWTON_TOLERANCE` 1e-9 relative; the fixture's declared gate (state 1e-6) passes. The reference is not re-captured here (`-Dfluid.regression.capture=true` writes it); that is the main thread's step.

**Junction lines** (`compare.mjs` against `head-0391-followup`): 33 of 33 lines in both, integer counters identical on all 33, `MIXED_GAS_COST` newtonSolves 310 in both. 30 lines differ only in floats at round-off: `junctionShare` up to 1.96e-15, `worstMoles` up to 1.12e-15.

**Printed lines.** 84 of the 206 classes in both lanes print other lines (`tmp/merge-lane/head/printed-diff.txt`); 82 classes print only on head (new or newly selected). Not read line by line: the batch's results that move are in its reviews.

**Campaign** (`compare.mjs` against `head-0391-followup`; coking by hand):

| campaign | clean | holds (class) | against `head-0391-followup` | against FEED_STOP_REVIEW.md section 10 |
|---|---|---|---|---|
| cold | 16 of 18 | 226 (E6), 514 (E8) | 473 (E5) fixed, none new | the same |
| bundled | 14 of 14 | none | 579 (F) fixed | the same |
| coking | 30 of 36 | 6 (E1); 246, 279, 431, 621, 908 (E5) | 118 fixed; 908 new | the same six seeds; 908 at tick 24 979 and 246 at 10 991, as there |

- The campaign baseline `select` named, `control-perf-e9de6c/tmp/merge-lane-1808/head`, no longer exists (its worktree was removed); section 10's record of it stands in.
- Coking 908 (E5, island 39) is the batch's open watch-list hold: now in three campaigns since `d84b81da0`, the same tick as section 10's run. Cold 431 did not hold in this lane.
- No new budget-class hold, so no seed is replayed alone (`rules/measurement.md`).

## The three GameTests

All 159 GameTests passed at the last full run (`head-0391-followup`, 2026-12-04, at `00ad33c37`); 237 commits (without merges) came in since. In time order:

| test (batch) | message | read from the log and the code |
|---|---|---|
| `aPlungerPumpDeliversItsDisplacementOfDenseCarbonDioxideAgainstTwentyMegapascals` (`dense-fluid-plunger`) | "Waiting for the test's devices to leave" | The run itself closed (component closure 0.0, energy 1.97e-16, no hold); the failure is the cleanup wait: `PlantBuilder.removed()` never turned true after `plant.remove()`. |
| `anAirCoolerWithoutPowerHoldsNaturalDraughtUntilItsPortIsFilled` (`electric-cooler`) | "Waiting for the plant and its shaft parts to leave" | The same wait, in `ElectricGameTests.finish` (the plant and its shaft parts). Another cell from the plunger's. |
| `dataLayingBindsItsControllerAndMotor` (`data-direct`) | "No route between sockets" | `LinePlacement.search` between the source's and the motor's socket anchors found no route; the anchors resolved and the socket aim passed before it. |

- Candidates, not verified: the two cleanup waits share `PlantBuilder.removed()` (a device, a structure controller, a registration inside the plant, or an assembly entry still there); the commits since the last pass include pump cleanup and fan collision (`dff17840a`), pipe and conduit routing near connections (`1b39bff98`), rack grids (`3c9b380d1`, `5ddacc8fa`) and retired-kind removal (`3d87c2406`). Which one, if any, is not known.
- Not done: no fix, no rerun (main thread's decision).

## Findings

| id | what | status |
|---|---|---|
| L1 | chain-100 exact moves on 40 values at round-off | known (FEED_STOP_REVIEW.md 10.4); reference re-capture left to the main thread |
| L2 | `dense-fluid-plunger`: the plant does not leave after the test | new, open |
| L3 | `electric-cooler`: the plant or its shaft parts do not leave | new, open |
| L4 | `data-direct`: no route between the source and motor sockets | new, open |
| L5 | coking 908 (E5) holds | known watch-list hold, open |
