# Fouling step cold restart (2026-12-01)

Purpose: the owner's column test world (main 0.38.2) starves its column after the start. Find the cause.

Status: **Merged into `main` 2026-12-01 as 0.38.3, `0c35441bc`, not pushed.** Proposal A (`c23ede15a`), the standing valve
start (proposal E, `b21c35337`), the 5 s default wall budget (`7fd8eed1f`), the test world's check step and its motors.
Final lane at `0442a3fff`: 3750 tests, 0 failed, chain-100 exact, 141 GameTests, no new campaign hold. Main had not
moved, so the merged tree is the lane's code with the version line. Not seen in the owner's test world.

## Documents

- [FOULING_STEP_COLD_RESTART_REVIEW.md](FOULING_STEP_COLD_RESTART_REVIEW.md): expected, what the code did, what is not
  identified, proposals A and B.
- [MOTOR_FEED_HOLD_REVIEW.md](MOTOR_FEED_HOLD_REVIEW.md): the line behind the desalter holds on motors fed with FE: the
  first opening of the nitrogen line by flashing crude, its cost against the wall budget, proposals E, L and T.
- [FOULING_STEP_CARRY_PLAN.md](FOULING_STEP_CARRY_PLAN.md): proposal A as it is to be built (a restated heat side keeps
  its line), the changes by file, the pitfalls, the four tests and their runs.
- [STANDING_VALVE_START_PLAN.md](STANDING_VALVE_START_PLAN.md): why the line behind the desalter holds on its first crude
  job (the feed valve starts shut against a column above the empty line), the traced replays, the fix and its build.

## Code areas

- `runtime/fluid/Integrity` (`flushAndRestate`), `FluidWorldAuthority.restate`, `PhysicalRegistry.fouling`.
- `runtime/fluid/TopologyChange.topology` (the warm carry), `science/fluid/network/PassiveNetwork.Pipe.Identity`,
  `HeatSide.shape`.
- `runtime/fluid/IslandCoordinator.hold` (the retry of a held island).

## Tools and scratch

- `tools/load-hold/reader/`: the readers without Gradle.
- `tmp/column-startup-world/` (branch worktree, not tracked): the copied save data, the client log and the readers'
  outputs (`reader/final.txt`, `pack9.txt`, `revs.txt`, `walls.txt`).

## Open items

- The `test` run's printed lines (the junction transient tests' references among them) were not kept: a later filtered run
  overwrote `build/test-results/test`. Their assertions passed; the printed lines are unchecked. Not rerun: with no
  restated heat side the carry takes the code path it had (read), and the final lane compares the printed lines.
- The final lane's steps the selection marks due (GameTest, campaigns: `IslandCoordinator` changed); a run of the
  owner's test world with the fix.
- Whether a heat side's new control and a re-bored pipe keep their line too (plan section 8): an owner decision.
- Motors on FE in the test world: built (the standing valve starts open, the `motors` flag true). Left: the first
  6.4 s slice of the line still passes the run folder's 3 s budget once (one `HELD` line, the halved retry commits; the
  owner's 5 s default not run in a world); the column's feed shut once after the opening (t=5763) and came back at
  286.7 kg/s (t=5903), not traced; the two refused attempts of the first opening (plan, left as they are).
- `SimulationTimeTest.noTickToSecondConversionInTheRuntimeBypassesTheFactor` fails on `HoldReportCommand.java:59` (the
  hold report's wait message divides ticks by 20), from `1767f0297`, not this batch's solver work.
- The first rebuild's trigger at tick 15 637.
- The cold island's first job against the wall budget (likely the same weakness as the motor hold: proposal E); the coke
  jump after a restart; whether dropped junction contents are booked; the brine nozzle's `OVERDRAWN` crumbs.
- The 45 s pause of the creative-motor start at the desalter's cycle tick 5488 (no fluid job then; candidate: a column or
  desalter job at the process solver's 45 s deadline).
- The run folder's `wallBudgetMilliseconds = 2000` against the default of 3 s.

## History

- 2026-12-01: diagnosis from the live client's log and two saved packs, read without Gradle (a dev client was running);
  branch `claude/test-world-column-startup-53c7e0`. No test run (documents and tools only).
- 2026-12-01: the owner chose A and the missing test. Plan written from the code: a deposit step also narrows the bore and
  a fired coil holds no deposit in its law, so the rule is on the restated side, not in `Identity.line()`. No test run.
- 2026-12-01: proposal A built on branch `claude/fouling-step-carry-06a051`: `Pipe.Identity.sameFitting`, `sameLines(a, b, restated)`,
  `onPipes`, `Replacement.restated`, the registry's restated sides, the carry in `TopologyChange`; `FoulingStepCarryTest` (4 tests);
  code guide `integrity.md` and `runtime-registry.md`. Runs (selection of `affected.mjs select`, `-PlaneTests`):
  `test` 455 classes, 2925 tests, 3 failed, all in `FoulingStepCarryTest` (its settle and its record point, not the fix); after
  the test's fix `FoulingStepCarryTest` 4 tests, 0 failed; `holdGates` 8 classes, 95 tests, 0 failed; `equipmentGates` 1 class,
  26 tests, 0 failed; `fluidSolverRegression` exact, chain-100 deviation 0. A deposit step moved the air cooler's flow
  -0.0096 % and the heater's -0.013 %.
- 2026-12-01: `c23ede15a` reviewed (the commit's files, the stored results, the test's bounds) and, on the owner's word,
  fast-forwarded into `claude/test-world-column-startup-53c7e0`. No test run (a branch merge; documents only after it).
- 2026-12-01: the column test world checks its column's multistructure before it starts anything (owner: "check first, then
  auto-start"): a `CHECK` step after `SETTLE` in `ColumnTestWorld.Start` (`Rig.complete`, asked every 20 ticks until
  complete or the step's 6000 ticks), where the check stood inside the drive step (tick 100 in the owner's log). Runs
  (`affected.mjs select --since c23ede15a`): `test` 16 classes, 78 tests, 0 failed; `equipmentGates` 1 class, 26 tests,
  0 failed. Not run: the GameTest `review-column-test-world` (due, the final lane's or the owner's), so the step is not
  seen passing at tick 22 in a world.
- 2026-12-01: the owner asked for motors on FE in the test world (no creative motor). Built in the rig: a motor's terminal
  box stands inside its shell (all six neighbours its own shell), so each motor gets a creative power source 3 or more cells
  away and one power cable to its socket, laid in the drive step (`Rig.motorsWired`); `Rig.power` now names what stands on
  each side when it finds no room. The review GameTest (`review-column-test-world`, 4 runs, the owner's word): with motors
  on FE the plant builds, checks at tick 205 (1 tick after settle), wires 6 motors, starts, fuels and fills (t=5402), then
  island 1597 (the line behind the desalter) holds `round deadline` at committed tick 5388 at every retry (3 s apart) and
  the start stops at `fed`; with creative motors, the same code otherwise, it passes (fill 5497, warm 5697, done 5998, no
  hold). One run each: the hold with motors is measured once and its cause is not identified. So `review(SizedPlant)`
  keeps creative motors (its `motors` flag false) and the wiring waits behind the flag. Unit runs after the last edit:
  `test` 16 classes, 78 tests, 0 failed; `equipmentGates` 26 tests, 0 failed. The check step is seen in a world now.
- 2026-12-01: the motor hold diagnosed (`MOTOR_FEED_HOLD_REVIEW.md`), branch `claude/motor-feed-hold-ce8040`. All runs start
  the line's first crude job at committed 5388; creative motors draw a first credit of 18.97 kg/s and pass in 2399 ms,
  motors 36.2 and 44.8 kg/s and stop at the 3 s wall budget on every rung of the retry ladder. On the held save the job
  fails without a clock too (singular Jacobian), and of five credit rates only 18.97 kg/s converges: the line's first
  opening, not the motors. Runs: two offline replays (`tools/load-hold/MotorHoldScratchTest.java`), three review GameTests
  with a temporary probe (one crashed in the probe, one creative, one with the flag flipped in the worktree); probe and
  flip removed. Nothing under `src/` changed.
- 2026-12-01: the default wall budget of an island job is 5 s (owner: "set the default solver budget to 5s"), from 3 s:
  `IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS`, which `fluid.wallBudgetMilliseconds` and the test rigs read; the soft
  budget follows at 75 % (3.75 s). A config file that exists keeps the value it holds. Runs (`affected.mjs select`, one run):
  `test` 258 classes selected, 257 result files, 1742 tests, 0 failed; `holdGates` 5 classes selected, 85 tests in the 9 stored
  result files, 0 failed; `equipmentGates` 1 class, 26 tests, 0 failed. Due and not run: the GameTest and the campaigns.
- 2026-12-01: the motor hold at a 5 s wall budget (the owner's new default; the parent's question): GameTest run 4, motors,
  `wallBudgetMilliseconds = 5000` in the run folder's config, the probe again. The hold stays: every rung of the ladder stops
  at 5000 ms (first credit 31.9 kg/s, committed 5488), so 5 s neither removes nor hides it; the creative run's 2399 ms
  first job gains margin (2.6 s). Island 1531 held twice beside it (candidate: answered late). Probe, flip and config
  restored; 4 of 4 GameTest runs used.
- 2026-12-01: the motor hold's mechanism (owner: "Go ahead", "yes this need fixing"). A temporary trace of the pass loop on
  the held save, one replay: the feed valve, a standing valve accepted `CLOSED`, is kept shut because `drivenBackward` reads
  the column's void (270.9 kPa) above the line's placeholder (250.0 kPa); the crude valve then regulates 44.76 kg/s into a
  dead end (148 MPa in the iterate, then a singular Jacobian of rank 368 of 369); 20 attempts, none accepted. A one-line
  prototype (the backward test removed), one replay: 5 attempts, 3 accepted, and the five credits of the review all end
  `FULL`. Trace and prototype reverted; nothing under `src/` changed. Plan: `STANDING_VALVE_START_PLAN.md`.
- 2026-12-01: proposal E built (`STANDING_VALVE_START_PLAN.md`; owner: "Start it"), branch `claude/motor-feed-hold-ce8040`:
  `PassiveStepSolver.solvePasses` starts a standing valve accepted `CLOSED` open where its line is not shut, with no start
  pressure read; `DeviceModes.drivenBackward` deleted; code guide `fluid-step.md`; `PortLineFirstOpeningTest` gains the
  world's start (placeholders at their mint's pressures, the void at 270.927 kPa, one 6.4 s slice at 44.76 kg/s: 7 attempts,
  2 refused, bound 14); `CrudeUnitPlant.review(SizedPlant)` runs on motors. Runs (`affected.mjs select --since 6e36003b4`, one
  run): `test` 382 classes, 2455 tests, 1 failed (`SimulationTimeTest`, `HoldReportCommand.java:59`, not this change);
  `holdGates` 6 classes, 89 tests, 0 failed (the three old `PortLineFirstOpeningTest` cases print as before); `equipmentGates`
  26 tests, 0 failed; `fluidSolverRegression` exact, chain-100 deviation 0. Held save (`MotorHoldScratchTest`): the job
  commits (5 attempts, 3 accepted, 17 passes, 1707 residual evaluations); the five credits end `FULL` at 6.4 and 5.6 s.
  Review GameTest on motors: fill 5402, warm 5602, fed 5603, done 6203, 7 required tests passed; one `HELD: round deadline`
  of the line at committed 5388 (the run folder's 3 s budget), its halved retry committed.
- 2026-12-01: `b21c35337` reviewed (its files against the plan, the new gate case's result, the replay's output, the
  GameTest's log) and merged into `claude/test-world-column-startup-53c7e0` on the owner's word (`d5e1f880f`). The failing
  `SimulationTimeTest` is fixed on the batch branch (`9bef3c2e7`: the hold report command's wait is an allowed site). No test
  run for the merge. Not seen: the 5 s default in a world (the review world's config says 3000 ms).
- 2026-12-01: merge preparation (owner: "main merge"), with batch `2026-12-01-hold-report` on the same branch. Translation
  commit `f0368c5b4` (the hold report's seven lines in four languages; `check.js` OK, 5437 keys a file; the lines
  `stale-translations.js` still flags are earlier batches' wording changes, left). Code guide: `runtime-engine.md` (the
  unsolvable hold and its test), `runtime-registry.md` and `integrity.md` (the new tests), `verification.md` (the test
  world's check and its motors), and the snapshot lines of the five chapters the batches touched. Tutorial: no change (no
  step, screen, block or number a player meets changed). Tool folder: `tools/load-hold/` (the readers,
  `MotorHoldScratchTest`). `main-reach.pl`: 6 classes unreachable, none of this batch. `CHANGELOG.md` under
  `[Unreleased]`. No test run (documents and lang files; `LanguageFilesTest` and `UnitTextTest` run in the final lane).
- 2026-12-01: the final lane at `0442a3fff`, one run in a sub-thread (`tmp/merge-lane/head`), read against the stored
  `trace-floor-lane` (stamp `9876fb827`). `test` 576 of 685 classes, `holdGates` 8 of 11, `equipmentGates` 13 of 38, no
  `columnGates` class selected: 3750 tests, 0 failed. Chain-100 exact. 141 GameTests passed. Campaigns, `refused=0` in all
  three: cold 15 of 18 clean (holds 226, 473, 514), bundled 13 of 14 (579, wall deadline), coking 31 of 36 (6, 246, 279,
  431, 621); the baseline had 13, 11 and 28 clean and holds every one of these seeds, so none is new. Coking 6 holds on a
  Newton iteration limit where the baseline held on the wall deadline (the same island 40 and end 1702; both forms are in
  the stored lanes). No replay was run. The 5 s budget is a candidate for the fewer wall-deadline holds (6 to 2), not
  verified. The 33 junction lines: every integer counter equal, `MIXED_GAS_COST` 310 Newton solves on both sides, 10 lines
  differ in residuals of 1e-16 to 3e-15. Printed lines that moved against that baseline, which is older than main's
  `4b8d543ff` and `b1de3cc1c` (merged with no lane): `PortLineFirstOpeningTest` roles 28 to 29 Newton solves and 88 to 135
  iterations; `StagnantJunctionTest` interval 9 from 4 substeps and 5 rejections to 1 and 0; `PhysicalFluidTopologyTest`
  upperP 103442.118 to 103441.814 Pa. Measured for the first and the third: stored results of trees with `b1de3cc1c` and
  without this branch print the new values. A candidate for `StagnantJunctionTest` and `PhasePortPriorityTest`, which have
  no other stored result. No assertion moved.
- 2026-12-01: version 0.38.3 (the owner's choice; 0.39.0 was proposed) and the changelog heading.
- 2026-12-01: merged into `main` as 0.38.3 (`0c35441bc`; owner: "main merge"), with batch `2026-12-01-hold-report`. Not
  pushed. No test on the merged tree (main had not moved since the branch's base).
