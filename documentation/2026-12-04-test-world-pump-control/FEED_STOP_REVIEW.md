# Test world feed stop and round-deadline holds: review (2026-12-04)

Labels: **measured** (seen in a log), **read** (from the code), **candidate** (not proven).

Branch `claude/feed-stop-holds-361e09`. Status: the owner chose feed stop A, cycle wait E and budget miss A (2026-12-04); both built (section 6). The owner's island 1801 still holds, now on its solver's own failure (section 8).

## 1. The defects

In the owner's client, at 20 TPS and unpaced:

- the column's feed valve stood shut at 0 kg/s for long stretches (t=5 758 to 7 398) while the plant ran;
- from t=8 800, island 1801 held on "round deadline" for about 12 minutes and never cleared.

Expected: a real plant does not stop taking feed because a model's table is stale or a computation is late. A column on a hotter or colder feed keeps running, with its products shifted. An exchanger network keeps flowing whatever the computer's speed.

## 2. The probe

`review-feed-stop-probe` (`DesalterProbeGameTests.probeTheFeedStopAtAGamesPace`, commit `0aa65bf7b`, leaves `src` before a merge) runs the test world's start as a game does: unpaced, held to 20 ticks a second of wall time, with the control yard. Then it runs 4 000 more ticks.

It logs:

- every 20 ticks: the column's phase, conditions and feed valve, and its cycle and solve state (`ColumnOperation.probe`: next cycle, pending solve and its wall time, wait, last solve, refusal, `readyWaits`, `throughWaits`, the island a cycle waits for);
- every island status change, with its carry flag;
- every held or costly publication, with its slice and its worker's wall and CPU time (a late result now keeps its timings in the island's metrics);
- every topology event and restate.

The wall budget is the review world's config. Runs (logs in the worktree's `tmp/feed-stop/`):

| Run | Budget | After the warm-up | Holds |
|---|---|---|---|
| 1 | 5 s (default) | feed flowed only 5 842-6 782, 7 242-7 262, 7 902-7 982 and 8 142-8 222; 0 from 8 222 to the end (10 300) | island 1808 never cleared |
| 2 | 60 s | feed 164-166 kg/s throughout | none |
| 3 | 5 s | feed throughout | none |
| 4 | 1.5 s | feed throughout | none (costliest accepted solve 1 246 ms) |
| 5 | 200 ms (forced) | the start stopped at FED | heater island 1785 never cleared |

Each run takes its own path, which wall timing sets: the adaptive cadence reads wall time, and the column waits on solves of varying cost. Run 1 left its path when the column's first solve after the warm-up ran to the 45 s deadline (candidate: the trigger).

## 3. Mechanisms

### 3.1 A CLOSURE trip shuts the feed (measured, read)

- Read: `ColumnCycle.step` passes a trip's feed to the bottoms (PASSING) only where the condenser would heat the overhead, or where a refused state stands and the feed lies inside its bands (decision L1 of 2026-11-17, `ColumnCycleTest.aRefusedStatePassesATripThatWouldNotHeatAndAnotherHolds`). Any other trip takes nothing (`idle`). A tripped cycle writes no demand (`ColumnOperation.levels(..., false)`), so `inletTarget` is 0 and the valve shuts.
- Run 1: the COMPOSITION solve asked at t=5 772 ran to the 45 s deadline. That is a transient failure, not a refusal (`refused=-`, `wait_until=6572`). So when the START table's condenser departed more than 50 %, the cycle held. Feed was 0 at 6 782-7 242, 7 262-7 902 and 7 982-8 142.
- Each lift waited for a solve: COMPOSITION asked at 6 572 (4.5 s of wall), ENTHALPY at 7 172 (about 30 s), ENTHALPY at 7 772 (4 s). Solves are at least `SOLVE_SPACING` (600 ticks) apart.
- The batch's yard probe (paced) shows the other holding case: a refusal stood (the warm-up's INFEASIBLE_SPECIFICATION) but the hot feed lay outside its bands. UPSET CLOSURE and feed 0 from t=5 957 to 7 157.
- Runs 2 and 3: the refused state's pass covered the warm-up, and no trip followed.
- 2026-11-18 measured the same stop (`2026-11-17-column-cold-feed/PUMPAROUND_CAP_PLAN.md`, section 1). Package 6 capped the pumparounds but left this hold.

### 3.2 The cycle waits for a slow solve and its port islands stop (measured, read)

- Read: a solve applies at the second cycle after its ask (`APPLY_TICKS`, 200 ticks). A cycle due at or after that tick waits for the outcome (`ColumnOperation.applied`), up to the plant deadline (`solver.deadlineMilliseconds`, 45 s). An island with a port is ready only when the column has cycled past its slice start (`ports.ready`).
- Run 1: no cycle ran from t=5 972 to about 6 770 (40 s of wall). `ready_waits` rose from 429 to 5 155, so every port island stopped advancing. The valve kept its last plan (166 kg/s): a lag, not a 0.
- Paced tests wait for every solve, so they never show it.

### 3.3 A round-deadline hold whose cost does not fall with its slice never clears (measured, read)

- Run 1: islands 1806 to 1809 (charge 12, wash 4, fired heater 17, and a 2-reservoir island) re-formed at fence 8 200. Island 1808 (GENERATOR 1, HEAT_SIDE 6, JUNCTION 6, PIPE 3, VOID 1) held on its first slice, 8 200..8 201 (1 tick):
  - five attempts each used the worker's whole 5 s, with 4.8 to 5.0 s of CPU (a costly solve, not starvation);
  - the sixth had no result at round close;
  - retries came at cadence 45 × 2^k: 8 356, 8 546, 8 826, 9 286, 10 106, 11 646;
  - the feed account ran dry at 8 700, and the feed stayed 0 to the end.
- Run 5 (forced 200 ms): the fired heater's island 1785 at t=5 488:
  - slices of 32, 16, 8, 4, 2 and 1 ticks, then 1-tick retries, each attempt the whole budget;
  - retries 32 to 2 048 ticks apart: 15 attempts over 8 400 ticks, never cleared.
- Run 2 (60 s budget): the same island's 28-tick slice at 5 488 committed in 2.56 s, with 5 accepted and 4 rejected substeps (about 0.3 s a substep).
- Read: a topology change starts each replacement island at a 1-tick slice (`TopologyChange`). Every hold gives a fresh solver and halves the slice down to 1 tick, then waits cadence × 2^k (`IslandCoordinator.hold`). A slice whose cost does not fall below the budget fails the same way at every retry; the ladder only spaces the failures out.
- `AGENTS.md`: holds are only for capability limits. A wall-clock miss is neither physics nor a capability limit.
- The 2026-12-01 fouling batch left this open ("the cold island's first job against the wall budget").
- Open: what re-formed run 1's islands at t=8 200 (run 1 had no event log; runs 3 and 4 logged only the column's port moves at the start).

## 4. The chain in the client (candidate)

- First, trips on stale tables while the feed warms (3.1), lengthened by slow solves at game pace (3.2): the stop from t=5 758 to 7 398.
- Then the fired heater's island re-forms and holds for ever (3.3): from t=8 800, island 1801. Section 8 finds that its replay fails on the solver's own reason, not only on cost: the hold was more than a budget miss.

## 5. Options sent to the owner (chosen: feed stop A, cycle wait E, budget miss A)

Feed stop (3.1):

- **A (recommended):** every CLOSURE trip on a table with a bottoms passes the feed to the bottoms, as a heating trip does. The feed never stops for the table. During a trip all feed goes to the bottoms, exact in mass and energy, bounded by the bottoms' room (24 cycles of design bottoms, 480 s of process). The trip still asks its solve. This removes the refused/not-refused split in `ColumnCycle.step`.
- **B:** keep the hold, but ask the trip's solve at once (no spacing). The stop shrinks to about 200 ticks plus the solve's wall time.
- **C:** no change.

The cycle's wait (3.2):

- **D:** run on the old table until the outcome is in. Tables would depend on worker timing, against R-ST4.
- **E (recommended for now):** no change.

The hold (3.3):

- **A (recommended):** a budget miss is not a hold.
  - The round stops waiting at the budget, and the other islands commit.
  - The late solve runs on to the plant deadline (45 s) and commits alone, if its island's revision still stands.
  - Only a solve past 45 s, or a real failure, holds on the ladder.
  - Effect: the bed clears at its first attempt. Results depend less on the machine's speed.
- **B:** a 1-tick budget hold keeps its solver and retries every cadence, without doubling. It still never clears where the fixed cost exceeds the budget.
- **C:** a larger default budget: the same cliff, further away.

Follow-up for any option: why one substep of the fired heater's island costs about 0.3 s.

## 6. The change (commit `60a3b2e8c`)

- **Feed stop A** (`science/plant/column/ColumnCycle.step`): every CLOSURE trip on a table with a bottoms passes the feed to the bottoms (`PASSING`), whether the condenser would heat or depart from its solved duty, with or without a refused state. The `refused` flag of `step` goes, and with it `ColumnOperation.cycle`'s test of the refused state's bands. The trip still asks its solve (the passing branch of `ColumnOperation.cycle`, the closure's trigger where no band was left). A table without a bottoms still holds. Mass and energy stay exact: the pass books the feed's own moles and energy to the bottoms, bounded by the feed held and the bottoms' room (24 cycles of design bottoms, 480 s of process).
  - It supersedes L1's rule of batch 2026-11-17-column-cold-feed (a departing trip passed only on a refused state, `ColumnCycleTest.aRefusedStatePassesATripThatWouldNotHeatAndAnotherHolds`), now `aTripThatWouldNotHeatPassesTheFeedToTheBottoms`.
- **Budget miss A** (`runtime/fluid/IslandCoordinator`):
  - `fluid.wallBudgetMilliseconds` is now how long a round waits: when it ends, `closeRound` commits what is done and carries every job still running (same revision, no suspension, within its limit) into a late round of its own, without cancelling it or holding its island.
  - The job runs on to its limit, `solver.deadlineMilliseconds` (45 s; `Settings.jobLimitNanos`, `DEFAULT_JOB_LIMIT_NANOS`, `IChemE.FluidOptions.jobLimitNanos`), which the worker's command now carries, and commits alone on the same checks.
  - Only a job past its limit, or one that failed, holds, on the ladder as before. Its status reads `HELD: no result within the solve limit`; the "round deadline" hold and the discard of late results are gone. A late result past the limit keeps its worker's timings in the island's metrics.
  - Counter `lateJobs` (jobs carried past their round's budget).
- Code guide: `column-operation.md` (the pass), `runtime-engine.md` (budgets, the late round, the hold text, the new test).

## 7. Tests

- Selection (`affected.mjs select --since 6f55fd984`, this branch's changes; `columnGates` and `equipmentGates` none): `test` 332 classes, 2 121 tests, 0 failed; `holdGates` 5 classes, 85 tests, 0 failed. New or changed: `ColumnCycleTest.aTripThatWouldNotHeatPassesTheFeedToTheBottoms`, `IslandCoordinatorTest.aJobPastTheRoundBudgetRunsOnAndCommitsAloneWithinItsLimit` (the fixture's job limit is its round budget, so its older deadline tests keep testing the limit's closure).
- Probe at the forced 200 ms budget (run 6, fixed code; measured): no hold (before, run 5: 15 attempts over 8 400 ticks, never cleared). The heater island's 32-tick slice at t=5 488 ran 3.4 s, 17 times the budget, and committed late. The start ended at t=5 936 (before: stopped at FED). Feed flowed from t=5 607 to the end; the column read PASSING for 48 samples during the warm-up and never UPSET.
- Review GameTests by name (measured): `review-column-test-world` passes (no HELD, feed 159.7 kg/s, salt 90 % removed); `review-operation` passes (start done at t=6 103, no HELD). The review world's config is back at the 5 s budget.

## 8. The owner's island 1801 (measured, read)

`tools/load-hold/OwnerHoldScratchTest.java` loads a copy of the owner's save (`tmp/feed-stop/owner-save/data`, never the save itself), reloads its world (factor 4, one synchronous worker) and runs it until the held island dispatches, then solves that job again with a 60 s limit.

- The save: island 1801, 17 reservoirs and 17 pipes (the fired heater's island), committed at t=8 800, online tick 38 026, next retry at 40 172 (cadence 40), `HELD: round deadline`, no carried interval.
- Its retry at t=40 172 (slice 8 800..8 840, 8 s of process) ran 31.5 s of wall, 31.1 s of CPU, and failed for a real reason: `Substep refinement exhausted: Phase/device active-set cycle` (Newton line search stalled 7 times, active-set cycle 13 times; 20 step attempts, 7 994 backtracks, 80 230 flashes).
- One tick (0.2 s of process) fails the same way in 29 s: the cost and the failure do not fall with the slice. Each rerun repeats its counters exactly (deterministic).
- So at the client's 5 s budget its failure read as "round deadline". Under budget miss A its job runs to 31 s, within the 45 s limit, and holds with the solver's own reason, on the ladder. **In the replay, the change does not clear island 1801**: the round-deadline text hid a solver failure (an active-set cycle on a stalled Newton search), which a hold retries unchanged unless its inputs change.
- Bounds of that result: the replay runs in the test harness (`EventPathWorld`, the test network model), from the saved state after about 29 000 ticks of hold, with no carried interval. Whether budget miss A would have kept 1801 from holding at its first attempt in the client (t=8 800, before the hold ladder) is open.
- AGENTS.md: a numerical guard is a rejected trial step, never a hold. This failure is a defect of the solve on this island's state, not a capability limit.
- Cost of budget miss A on a failing island: each ladder retry now uses about 31 s of a worker (20 step attempts, 80 230 flashes) instead of 5 s.
- Candidate, not measured: that run 1's island 1808 failed the same way. Run 5's heater island was cost only (it committed in 3.4 s once allowed, run 6); 1808 was never replayed. The cost per step attempt here is about 1.5 s, against 0.3 s per substep in run 2. Not fixed in this package (owner, 2026-12-04).

Follow-ups for the owner:

- the active-set cycle on island 1801's state (a solver defect; the save copy and the scratch reproduce it in 3 minutes);
- the heater island's cost per substep;
- what re-formed run 1's islands at t=8 200.
