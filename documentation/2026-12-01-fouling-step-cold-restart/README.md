# Fouling step cold restart (2026-12-01)

Purpose: the owner's column test world (main 0.38.2) starves its column after the start. Find the cause.

Status: **In progress since 2026-12-01.** Diagnosed; the owner chose proposal A with the missing test (2026-12-01); built and tested
(`c23ede15a`), on the batch branch `claude/test-world-column-startup-53c7e0` since 2026-12-01. Not in main; not seen in the
owner's test world; no final lane.

## Documents

- [FOULING_STEP_COLD_RESTART_REVIEW.md](FOULING_STEP_COLD_RESTART_REVIEW.md): expected, what the code did, what is not
  identified, proposals A and B.
- [MOTOR_FEED_HOLD_REVIEW.md](MOTOR_FEED_HOLD_REVIEW.md): the line behind the desalter holds on motors fed with FE: the
  first opening of the nitrogen line by flashing crude, its cost against the wall budget, proposals E, L and T.
- [FOULING_STEP_CARRY_PLAN.md](FOULING_STEP_CARRY_PLAN.md): proposal A as it is to be built (a restated heat side keeps
  its line), the changes by file, the pitfalls, the four tests and their runs.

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
- Motors on FE in the test world: diagnosed (`MOTOR_FEED_HOLD_REVIEW.md`): the line's first opening by the desalter's
  first crude credit fails in the step solver for most credit sizes, and the motors draw a larger credit than creative
  motors. The flag stays off until proposal E (the step solver on that job) is built; L (the hold ladder) and T wait for
  the owner.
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
- 2026-12-01: the motor hold at a 5 s wall budget (the owner's new default; the parent's question): GameTest run 4, motors,
  `wallBudgetMilliseconds = 5000` in the run folder's config, the probe again. The hold stays: every rung of the ladder stops
  at 5000 ms (first credit 31.9 kg/s, committed 5488), so 5 s neither removes nor hides it; the creative run's 2399 ms
  first job gains margin (2.6 s). Island 1531 held twice beside it (candidate: answered late). Probe, flip and config
  restored; 4 of 4 GameTest runs used.
