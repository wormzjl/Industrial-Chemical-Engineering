# Fouling step cold restart (2026-12-01)

Purpose: the owner's column test world (main 0.38.2) starves its column after the start. Find the cause.

Status: **In progress since 2026-12-01.** Diagnosed; no code changed; the proposal waits for the owner.

## Documents

- [FOULING_STEP_COLD_RESTART_REVIEW.md](FOULING_STEP_COLD_RESTART_REVIEW.md): expected, what the code did, what is not
  identified, proposals A and B.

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

- The owner's choice of A or B.
- The first rebuild's trigger at tick 15 637.
- The cold island's first job against the wall budget; the coke jump after a restart; whether dropped junction
  contents are booked; the brine nozzle's `OVERDRAWN` crumbs.
- The run folder's `wallBudgetMilliseconds = 2000` against the default of 3 s.

## History

- 2026-12-01: diagnosis from the live client's log and two saved packs, read without Gradle (a dev client was running);
  branch `claude/test-world-column-startup-53c7e0`. No test run (documents and tools only).
