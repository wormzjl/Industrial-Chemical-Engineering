# Fouling step cold restart (2026-12-01)

Purpose: the owner's column test world (main 0.38.2) starves its column after the start. Find the cause.

Status: **In progress since 2026-12-01.** Diagnosed; the owner chose proposal A with the missing test (2026-12-01); planned,
not built.

## Documents

- [FOULING_STEP_COLD_RESTART_REVIEW.md](FOULING_STEP_COLD_RESTART_REVIEW.md): expected, what the code did, what is not
  identified, proposals A and B.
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

- The build of the plan.
- Whether a heat side's new control and a re-bored pipe keep their line too (plan section 8): an owner decision.
- The first rebuild's trigger at tick 15 637.
- The cold island's first job against the wall budget; the coke jump after a restart; whether dropped junction
  contents are booked; the brine nozzle's `OVERDRAWN` crumbs.
- The run folder's `wallBudgetMilliseconds = 2000` against the default of 3 s.

## History

- 2026-12-01: diagnosis from the live client's log and two saved packs, read without Gradle (a dev client was running);
  branch `claude/test-world-column-startup-53c7e0`. No test run (documents and tools only).
- 2026-12-01: the owner chose A and the missing test. Plan written from the code: a deposit step also narrows the bore and
  a fired coil holds no deposit in its law, so the rule is on the restated side, not in `Identity.line()`. No test run.
