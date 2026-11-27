# Port lines and the desalter unit

Purpose: the restart of the desalter work on a new branch from `main` (owner decision O9, 2026-11-27): the defect
fixes that stand alone, the port line's start modes, the burners, then the desalter as a unit and the test world.

Lanes: fluid step, fluid laws, thermo, plant, runtime (WP1); equipment, client and flowsheet join with WP5. Class: DEFECT.

Status: In progress since 2026-11-27 (WP1 built 2026-11-27). Branch `claude/port-lines-and-desalter-unit-211126`, cut from `main`
`95484a59b`; worktree `.claude/worktrees/port-lines-and-desalter-unit-211126`. WP1 approved by the owner on
2026-11-27 ("Approve WP1"); WP2 to WP6 wait for their format numbers on `main` and the owner's approval, package by
package.

## Documents

- [PORT_LINE_AND_DESALTER_PLAN.md](PORT_LINE_AND_DESALTER_PLAN.md): the plan, copied byte for byte from the review
  branch (`4338ad4fe`): what is established, the owner's decisions P1 to P6, step 0's measurements, the branch's
  lanes and numbers, the six work packages, the guard, what is ruled out.
- The review it rests on: `documentation/2026-11-27-desalter-systems-review/DESALTER_SYSTEMS_REVIEW.md` on branch
  `claude/desalter-systems-review-e0b4ff` (`4338ad4fe`), not on this branch.

## Code areas

- WP1: `IslandCertificate`, `BalanceSteps`, `BalanceStart`, `PassiveStepSolver` (the mint of undriven junction
  sets), `PhysicalFluidTopology`, `ColumnOperation`, `ColumnSolve`.

## History

- 2026-11-27: the batch opened (WP1, step 0): this README, the plan copied, the INDEX row (`435374614`).
- 2026-11-27: WP1 built by the sub-thread. The seven picks of `claude/desalter-unit-build-fe47a8` applied in order
  without a conflict (`19a1aff98` F6, `813955557` and `2b9e90162` the undriven junction set's mint, `94a017fa5`
  `ConvertersTest`, `543670aee` the pocket at its rest pressure, `65dc1a601` (e1), `a41968264` (n1)). The (e1) pick's
  test did not compile on `main` (measured): its crude-valve case used the in-island desalter's valve (D7:
  `PhysicalFluidTopology.OutletValve`, `ControlValve.desalterFeed`, `compile(..., valves)`). Its production half
  stands on `main` (read: the burner and blanket branch of the run loop did not book a side's outlet run onto its own
  junction). The parent chose option (a): `6eae402cf` keeps the blanket case alone, its assertions unchanged, so the
  (e1) gate covers the compiled lines and has no flow part. F and (r3) of `9e1b25815` ported by hand (`792755c10`):
  the feed port names the design's feed compounds for its island, a start whose feed island lacks one queues one growth
  and `ColumnSolve` refuses it naming them, and the start's state and `held` are the feed on the island's list.
  (r2) and (r4) are left out. Read: the feed port is a VOID, a fixed device, so `PhysicalRegistry.compounds` takes
  its names through `portCompounds`, with no outlet filter; `grow` skips a port whose edit is pending, and an island
  that carries the feed queues none. All four source sets compile. The selection since `19a1aff98^`
  (`affected.mjs select`): `test` 619 of 668 classes (618 run, `LanguageFilesTest` left for the translation commit),
  `holdGates` 9 of 10, `columnGates` 7 of 88, `equipmentGates` 1 of 36. Each task ran once through the lane's filter
  file (`record.init.gradle -PlaneTests`): `test` 3,793 tests, `holdGates` 96, `columnGates` 24, `equipmentGates`
  25 (from the cache); 0 failures and 0 errors. The named gates passed: `WetSteamPhTest`, `UndrivenPocketMintTest`,
  `HeatSideTopologyTest`, `ConvertersTest`, `DesalterFieldWorldTest`, `ColumnRunTest` (61 tests, among them
  `aHeldInletIslandStillReadsTheLevelOfItsSliceStart` and `aRefusedStartIsAskedAgainOnceItsFeedIslandCarriesTheDesignsFeed`:
  starts at ticks 168 and 1567, the growth at 1500, 19 design compounds). No pinned reference failed; the printed lines
  were not compared (the lane's work). The selection also names `fluidSolverRegression` (chain-100) and the GameTest
  and campaign steps as due: they are the final lane's, not run here.
- 2026-11-27: the filter file kept the lane's `left-out.txt` (262 methods), so 7 `ColumnRunTest` and 2
  `ConvertersTest` methods, the two edited test classes, had not run; one `test` invocation by name ran the 9: 0
  failures. `ConvertersTest`'s edited method (`aSupersededOrLapsedReservationIsReleased`) ran in the selection. The
  other 253 left-out methods did not run. `testClasses` does not compile `fluidGameTest` or `mcpCompat`: one more
  compile invocation did, clean. The commits `65dc1a601` to `792755c10` do not compile the test sources alone
  (`6eae402cf` fixes it). Read: the design's 19 compounds against the island cap of 64 (`IslandSets.MAXIMUM_COMPOUNDS`).
- 2026-11-27: the parent accepted WP1 (the picks equal their sources by patch-id) and asked for a gate of F's refusal,
  which `ColumnRunTest`'s fake solver never reached. `f51b95da5`:
  `ColumnSolveTest.aStartWhoseFeedIslandLacksADesignCompoundIsRefusedNamingIt`, on `tia_juana_nitrogen`. An island
  without four of the feed's compounds is refused with "does not carry 4 ... (Ethane, Propane, Isobutane, ...)"; a
  nitrogen line with "19 ... (Methane, Ethane, Propane, ...)". Each text equals `ColumnSolve.lacking` of the lacking
  compounds in world-list order. The full list's start is
  `aStartSolvesTheDesignAndItsTableClosesACycleOnTheNetworksBasis`. `test --tests ColumnSolveTest`: 16 tests, 0 failures.

## Open items

- The number reservations on `main` before WP2's first code commit (plan, section 4): two state formats (the
  placeholder mark, the unit's cycle state), one protocol number, one shape-field count. Owner step.
- The owner's O7 (the marching solve, review section 6.3): open, decided after step 1's table; the plan rules it out
  for this branch (step 1 measured that the solver does the line).
- An item of its own, not in this batch: a junction's buffer is sized once on its seed's density and velocity
  limit, so its lag at the plant's flow follows the phase its line first saw (580 kg or 4 628 kg on the test
  world's heater lines) and the excess of the bore over the flow (review section 13.1).
- WP2 to WP6: not started.
- WP5: whether the (e1) test's crude-valve case, with its flow part, returns depends on the form the unit has there
  (source `6e95aa8df`); `DesalterFieldWorldTest`'s F6 case retires with the in-island path.
- A start with a table standing (`rebuildProbes`) also takes the new branch: its `held` is what the feed island
  carries, not the table's. Read, not measured.
- The final lane: `fluidSolverRegression`, the fluid GameTests and the campaign are due (`ColumnOperation`,
  `PassiveStepSolver` changed).
