# Test world feed stop and round-deadline holds: review (2026-12-04)

Labels: **measured** (seen in a log), **read** (from the code), **candidate** (not proven).

Branch `claude/feed-stop-holds-361e09`. Status: the owner chose feed stop A, cycle wait E and budget miss A (2026-12-04); both built (section 6). The owner's island 1801 held on its solver's own failure (section 8); the owner then asked for that fix, built in section 9. Run 1's island 1808 held on a different defect (section 9.5): its start reversed the heater coils; form A, the owner's choice, is built, not merged, and parked for the owner's review (section 10). A junction's buffer leaves unbooked at a re-formation (section 10.5 b): sent to the owner as a decision.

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
- Run 1's island 1808, replayed later (section 9.5), fails another way. Run 5's heater island was cost only (it committed in 3.4 s once allowed, run 6). The cost per step attempt here is about 1.5 s, against 0.3 s per substep in run 2. Not fixed in this package (owner, 2026-12-04).

Follow-ups for the owner:

- the active-set cycle on island 1801's state (a solver defect; the save copy and the scratch reproduce it in 3 minutes);
- the heater island's cost per substep;
- what re-formed run 1's islands at t=8 200.

## 9. Island 1801's active-set cycle: mechanism and fix (owner: "Yes, fix it", 2026-12-04)

Traced replay of the save copy (a temporary pass trace in `PassiveStepSolver`, removed before the commit; logs in the worktree's `tmp/active-set/`).

### 9.1 What the island is, and what it should do (measured)

- The fired heater's island: the crude source (14.2 bar, 396 K) through the column's feed valve (pipe 0, flow control on the column's sensor, target 161.0 kg/s), then junctions 1, 11, 2 and 12 to a splitter (node 8). Two coil passes (8, 3, 13, 4, 14, 9 and 8, 5, 15, 6, 16, 9) heat the crude to 638 K. An open valve (pipe 10) sends it from node 7 to the column's feed, a void at 2.71 bar.
- The saved state is the open valve's profile: node 1 at 14.3 bar, node 8 at 6.7 bar. Open, the valve passes 677 kg/s, four times its target, so it must regulate.
- The crude flashes below about 6 bar at 396 K: node 3 holds 0.3 % vapour (by moles) at 5.8 bar in the open pass.
- Expected, and the fixed solve's accepted point: the valve throttles to 161 kg/s. The line below it falls to 4.2 bar at node 1 and 3.2 bar at node 8, and the crude flashes there, 1.5 % at node 1 and 2.7 % at node 8. The coil inlets run at 2.6 to 2.7 bar (4 % vapour), and the heater delivers 638 K two-phase crude to the column at 2.71 bar.

### 9.2 What the solver did (measured, read)

- Each step attempt, pass 0 (valve open) converges. Pass 1 (valve regulating) converges with nodes 1, 2, 8, 11 and 12 liquid, at 3.7 to 4.7 bar. The phase check proposes vapour at node 8 (2 %).
- Read: the device change at pass 0 had carried pass 0's point, so the proposal pass started from the open flows (677 kg/s) on states laid out for the regulated 161 kg/s. Its starting residual was 209 on the hot nodes' rows, against 1e-13 for pass 1's own point. The phase-correction branches hand on no point.
- The Newton stalled (residual 171) with the heater outlets pulled to 1.6 bar, under the column's 2.71 bar, and the outlet reversed (-1 563 kg/s). The solve opened the valve (once per solve). The open pass refuted node 8's vapour at 7.3 bar, and that refusal then forbade it at 3.7 bar. The next node proposed vapour, failed the same way, and the solve ended ("active-set pass=6").
- At 0.05 s and below, the regulated pass itself failed from the open flows. The valve was opened onto a key already seen converged, and the solve threw "Phase/device active-set cycle" (18 of the 20 step attempts).

### 9.3 The fix (`PassiveStepSolver.solvePasses`)

- Once a pass of a solve has carried its own point (a mode change, a closure, the segments, what reaches a dry vessel), each later converged pass replaces the carry with its own point: states, transported and law flows, heads, modes. One statement after the converged point's flows are read. A solve that never carries in its passes runs exactly as before (read: the statement compares the carry with the one the passes entered with). A failed solve still restores the carry it entered with.
- No physics assumption: the carry is a Newton start, not a booked amount, so conservation is untouched.
- The broad form, every converged pass hands its point on, also cleared 1801 with the same counters. It failed `SlotRatioStepTest.aSettledTankTakesItsTenthOfASecondWithItsGasAndOil` (measured: iteration limit at pass 2, residual 0.0104). There a phase proposal on the step's own start began from the converged flows instead of its seeds' law flows. Why those start it worse is not diagnosed (candidate). The broad form is the alternative, open to veto.
- `SetPointPlateauTest.aCondenserWhosePressureFollowsItsCondensingSettlesOnTheRamp` also failed on the broad form, but it is no evidence either way. Read: its `firstStart` measures `preparedPass`, the last pass built, as if it were the step's first pass. It passes on the chosen form.
- Replay (measured): island 1801's retry (slice 8 800..8 840) commits in 3.3 s, 2 substeps of 2 accepted. One tick takes 2.9 s with 1 step attempt (before: 29 s, 20 attempts, failed). The passes go 0 open, 1 regulating, then 2 to 6 propose vapour at nodes 8, 12, 2, 11 and 1 in turn, each converging. Counters per one-tick job: 33 Newton solves, 964 backtracks, 6 653 flashes (before: 376, 7 715, 76 475). The heater's cost per substep came from this failure: the 20 refused attempts.
- Pinned since 2026-12-06 by the hold gate `HeldIslandCapturesTest.heaterIslandCommitsItsSlice`, from a capture of the owner's save (HOLD_2056_REVIEW.md section 10).
- Read: `PassOrigin` compares the carry by identity, so in a solve that has carried its own point a failed key now counts as a new start after any converged pass. The pass limit bounds it.
- Commit `d84b81da0`.

### 9.4 Not fixed

- At 0.05 s and below, the regulated pass still starts from the open flows: the regulation's balance start does not converge, and the rate seed fails before every step attempt (residual 267). The replay no longer reaches it, because the 0.2 s step is accepted.
- A refused phase (`foldedPhases`) stays refused across a valve's mode change within the solve: node 8's vapour, refused at 7.3 bar open, was forbidden at 3.7 bar regulated. Monotone by decision D39 B, which keeps the pass sequence finite. No refusal fires in the fixed replay. Candidate follow-up.
- One node takes its vapour per pass (5 passes here).

### 9.5 Run 1's island 1808 (measured; a different defect)

- Replayed from `tmp/feed-stop/world-run1` (saved committed at 8 200, `HELD: round deadline`). Its retry (slice 8 200..8 245) fails in 25 s: "Newton line search stalled at residual 19.4; active-set pass=1", with "Newton iteration limit" and "Liquid root absent". One tick fails the same way. Under budget miss A it holds on that reason.
- Its trace has no converged pass, so the fix cannot act on it (read: it acts only after a converged pass). The trace ran on the broad form, and the result stands for the chosen one. Recipe: `tools/load-hold/README.md`.
- Its first pass starts with the coils' inlet pipes reversed (13 to 4 and 15 to 6 at -424 kg/s, where the island runs +349 kg/s) and a residual of 714. The Newton then drives the coil nodes to 45 to 53 bar. Nodes 4 and 6 hold 72.16 in the trace's amounts, 16 times their neighbours' 4.48. That is the stock every junction shows in a 1 s rate pass (candidate: their stock or their start comes from the wrong basis). Its rate seed fails at residual 703.
- Link to 1801: not established; the mechanism differs.

### 9.6 Tests and the campaign

- Selection (`affected.mjs select --since HEAD` before the commit, `PassiveStepSolver`): `test` 435 classes, 2 774 tests, 0 failed; `holdGates` 89 tests, 0 failed; `fluidSolverRegression`: chain-100 against its reference, deviation 0 in every quantity (no reference moved).
- Review GameTests by name: `review-column-test-world` passes (0 HELD, feed 159.71 kg/s); `review-operation` passes (start done at t=6 013, 0 HELD).
- Probe at the forced 200 ms budget: no hold. Feed 0 only before the start's FED step (t=5 981), then flowing to the end (t=10 261, 159.5 kg/s, RUNNING), never UPSET. The review world's budget is back at 5 s.
- Results that move: none read. chain-100 is exact, and the selection's tests pass unchanged. The fluid GameTests and the printed and junction lines were not run; they are left to the final lane.
- Watch-list campaign (`lane.sh head campaign`, 8 workers, run alone). Its header names `fd080fa2e`, but the working tree held the source of `d84b81da0`, which the stamp names. Compared with the stored base lane by `compare.mjs` for cold and bundled, and by hand for coking (`compare.mjs` printed no coking section):

| Campaign | Clean (base) | Refused | New holds | Fixed holds |
|---|---|---|---|---|
| cold | 14 of 18 (15) | 0 | 431 (E9, at tick 12 985) | none |
| bundled | 14 of 14 (13) | 0 | none | 579 (F) |
| coking | 30 of 36 (30) | 0 | 908 (E5, at tick 15 379); 246 moved: its E5 hold at 10 091 gone, an exception at 10 691 | 118 (F) |

- The five stored lanes on these seeds: 431 ran clean to 14 158, 908 clean to 26 652, and 246 held at 10 091 in every one. 431 does not flip in them.
- 908's held island 39: a sealed hot-liquid pocket at 197 bar beside a coking tank (pipes blocked both ways, generator lines closed, flows 0), stalled at pass 5 (residual 4 296).
- 246's exception: `TagTransport` for carrier 16 (asphaltenes, alone), "Sparse LU rejected a singular matrix". In the game a worker exception holds the island with its failure text. This branch never touched `TagTransport`.
- Counters: cold 61 199 Newton solves (base 66 385). Bundled 12 211 (base 10 609) does not compare, because 579 ran on past its old hold.
- Attribution (read): the fuzz harness drives `IslandCoordinator` (7-argument settings, job limit 45 s), so budget miss A (`60a3b2e8c`) reaches it as well as the carry (`d84b81da0`). Either can move a seed's path. The campaign was due after `60a3b2e8c` and did not run then. The rules forbid replaying or bisecting a held seed. Options sent to the owner: compare the two forms on the 200-seed quick check, keep both as they are, or drop `d84b81da0` until compared. The owner chose the comparison (section 9.7).
- Three Gradle runs were active on the machine during this campaign (the owner's thread noted it), so a load-dependent hold in it is weak evidence.

### 9.7 The two forms on the 200-seed quick check (owner: option A, 2026-12-04)

Form A is `60a3b2e8c` (budget miss A alone, scratch worktree `budget-form-scratch`). Form B adds `d84b81da0`, the carry. Each ran seeds 1 to 200 on the four calls of the lane's campaign, 4 threads, with no other Gradle run active (`tmp/active-set/quick.sh`, reports in `tmp/active-set/quick-a/` and `quick-b/`; measured):

| Distribution | Form A clean | Form B clean | Holds | Newton solves A / B |
|---|---|---|---|---|
| cold random | 200 | 200 | none | 63 999 / 64 331 |
| bundled random | 200 | 200 | none | 27 845 / 27 843 |
| bundled defaults | 200 | 200 | none | 5 031 / 5 031 |
| coking random | 199 | 199 | 6 (E1) in both | 74 166 / 74 146 |

- No hold differs between the forms, and refused is 0 everywhere. Coking 6 held in the stored base lane too. The counters agree to 0.6 %.
- The comparison puts no hold on either commit, so nothing is traced (rules/measurement.md: the two smallest holds put on a commit).
- The watch campaign's new holds lie outside seeds 1 to 200 and stay unattributed. Cold 431 is a known flip seed (it held in 17 of 23 stored lanes from 2026-11-16 to 11-24, at island 42), not traced. Coking 908 (E5) and coking 246 (an exception in `TagTransport`) were seen once, in a campaign under load. Their next run is the next final lane's.

## 10. Island 1808: the start's law flows (owner: "Yes, fix 1808", form A; built 2026-12-06)

Status: built, not merged; parked for the owner's review (2026-12-06). The owner: "note the hold and let it be dealt with in a later session". Form A is commit `2b0903dd3` on this branch; nothing further is run, fixed or traced.

Replays of `tmp/feed-stop/world-run1`, once with temporary prints in `BalanceStart` (removed before the commit; lines in the worktree's `tmp/active-set/print1808-replay.txt`).

### 10.1 Expected (physics)

- Run 1's fired heater island, built like 1801 (section 9.1). Each coil's inlet pipe (13 to 4, 15 to 6) falls 5 m.
- In the save every junction is a nitrogen placeholder (16.1 kg), and no point is carried, so the first solve starts from the balance.
- Expected: crude runs forward through both coils, about 300 kg/s each. Each coil junction downstream takes the crude that reaches it (option z4), about 2 600 mol like node 13 (2 615 mol).

### 10.2 Found (measured, read)

- The balance converges with the coils running forward: +302.7 kg/s on 13 to 4 and +290.2 on 15 to 6, at ends of 5.79 and 5.88 bar (node 4 stands 9.18 kPa above node 13).
- Before the fix the start read each connection's law again on the restated states (`solver.lawFlow`) and got -423.7 and -422.9 kg/s. At those flows nodes 4 and 6 net -695.5 and -683.0 kg/s. Nothing reaches them, so they take nothing and start as 617 mol of nitrogen buffer under crude seeds. The first pass starts at residual 714 and fails (section 9.5).
- Why the sign flips (measured): the two reads see different column densities for the same coil. The balance's tables read the two-phase crude at 196.7 and 201.9 kg/m³ at the two ends; the restated states read 160.9 and 165.5. The 5 m fall lifts the 9.18 kPa rise at 187.2 kg/m³. Above that the drive is forward (the balance: about +465 Pa), below it both columns drive the coil backwards (-1 291 and -1 065 Pa). The column rule's branch is "both columns drive one way", the second end's column. The tie branch (both admissible, decided by the sign of the pressure difference) did not fire.
- So candidate (i) holds: the balance's densities belong to the states the last round started from, and the restatement after it moved them. Candidate (ii), the tie rule, is not what reversed 1808.
- The same pattern at the later converged balances of the replay (2.8 bar): balance +32.3 kg/s, re-read -111.5; columns 40.2 to 40.6 against 31.5 to 31.8.

### 10.3 The change (`BalanceStart.balanceStart`, `BalanceNet.lawFlow`; commit `2b0903dd3`)

- A converged balance hands the pass the flows it balanced. Each open connection starts at the balance's own law flow at the balanced ends, in the densities and columns the balance read, before the cap: `BalanceNet.lawFlow`, which is `flow` returning the inversion's root unsaturated. The search may start from `lastQ`; the value is the root at those ends. It is zero where `flow` is zero: a closed connection, a refused direction, a zero opening, a stopped mover. A prescribed flow is as stated, and a mover on its law gets its own law flow (`curveFlow`'s root). A suction-limited mover keeps its prescribed flow.
- The stated-valve branch is the same rule for a converged balance: the two branches are one.
- An unconverged balance keeps today's start bit for bit: `solver.lawFlow` on the restated ends, and `net.flow` for a valve the balance states. So the `stated` case stays, for the unconverged path only.
- Where it fires (read): every converged balance whose law flows start a pass. That is the solve's entry balance (no carried point), and two restarts inside the pass loop: a flow valve moved into regulation (`solvePasses`, the `regulated` balance) and a placeholder that took what reached it (the `adopted` balance). Both restarts can run in a solve that entered with a carried point; there the solve's own start is still the carried point, unchanged. A balance with no junction unknown (only vessels, as chain-100) is converged by definition, so its start takes `BalanceNet.lawFlow` too. The mint reads no law flows and is unchanged.
- A mover not limited by its suction starts at the balance's root: `curveFlow`'s law flow before the cap, and zero where the balance has it stopped (before: `solver.lawFlow`'s suction target). Open to veto.
- The closure test after the law is unchanged.
- Conservation: a start point only. No amount moves and nothing is booked.

### 10.4 Results

- Selection (`affected.mjs select --since f48fd382e`, `BalanceStart`): `test` 426 classes, 2 728 tests, 0 failed; `holdGates` 89 tests, 0 failed.
- chain-100 moved (exact mode fails on 40 values), at round-off. Largest deviations against the reference: moles 3.9e-15 relative (node 50, moles[15], 11.303629404655327 to 11.303629404655283); temperature 1.7e-13 K (node 6, 350.039508713404 to 350.03950871340385); phase fraction 3.3e-16 (node 42 vapour volume, 0.95768382709011 to 0.9576838270901101); flow 4.2e-12 relative (pipe 13, -0.0014156160261809703 to -0.0014156160261749992 kg/s, 6.0e-15 kg/s against the harness's controller allowance of 3.1e-8 kg/s); pressure 1.7e-10 Pa on 150 661 Pa (node 1). Why it moves (read): chain-100 has no junction, so its balance has no unknown and counts as converged; its start flows are now the balance's Newton root instead of `lawFlow`'s 50-step bisection, and the step's Newton converges from both to the same point. Bound: the step Newton's relative tolerance on its scaled rows, `NEWTON_TOLERANCE` = 1e-9; the fixture's declared gate is looser (state 1e-6 relative, temperature 1e-4 K, phase fraction 1e-6, flow 1e-3 relative). Substep counts are unchanged. The final lane re-records it once.
- Replay of 1808: its retry (slice 8 200 to 8 245) commits, 2 substeps of 2 accepted (status FULL, notice: methane liquid viscosity extrapolated above 600 K at node 30). One 0.2 s tick: 1 step attempt, accepted; 35 Newton solves, 278 backtracks, 6 438 flashes.
- Replay of 1801: its retry (slice 8 800 to 8 840) still commits, 2 of 2. One tick: 1 attempt; 36 Newton solves, 346 backtracks, 6 653 flashes (section 9.3: 33, 964 and 6 653).
- `review-column-test-world`: 19 of 19 pass, 0 HELD, feed 159.71 kg/s; its 256 printed stream lines equal those of section 9.6's run.

**Quick check.** Form A against today's form, seeds 1 to 200, the four calls of the lane's campaign, 4 threads (`tmp/active-set/quick.sh`; form A in `quick-c/`). Today's form is section 9.7's form B, whose source has since changed only in comments (measured):

| Distribution | Today clean | Form A clean | Holds | Newton solves today / A |
|---|---|---|---|---|
| cold random | 200 | 200 | none | 64 331 / 63 611 |
| bundled random | 200 | 200 | none | 27 843 / 27 747 |
| bundled defaults | 200 | 200 | none | 5 031 / 4 976 |
| coking random | 199 | 199 | 6 (E1) in both | 74 146 / 73 929 |

- No hold differs, refused is 0 everywhere, and form A's Newton solves are 0.3 to 1.1 % lower. Form A is the chosen form.

**Watch-list campaign.** `lane.sh head campaign` on `2b0903dd3` (8 workers, no other Gradle run active at its start; reports in the worktree's `tmp/merge-lane-1808/head/`), against section 9.6's campaign of `d84b81da0` (`compare.mjs` for cold and bundled, by hand for coking; measured):

| Campaign | Clean (9.6) | Refused | New holds | Fixed holds |
|---|---|---|---|---|
| cold | 16 of 18 (14) | 0 | none | 431 (E9), 473 (E5) |
| bundled | 14 of 14 (14) | 0 | none | none |
| coking | 30 of 36 (30) | 0 | none | none |

- Coking holds the same six seeds: 6 (E1); 279, 431, 621 and 908 (E5); 246 (E5). 908 holds later, at tick 24 979 (9.6: 15 379, the same island 39). 246 holds on a line-search stall at 10 991 (island 59), where 9.6's run threw in `TagTransport` at 10 691 and the five stored lanes held it at 10 091.
- Against the stored base lane (the parent thread's lane, `compare.mjs` for cold and bundled, by hand for coking): cold 16 clean (15; 473 fixed, no new hold), bundled 14 (13; 579 (F) fixed), coking 30 (30; 118 (F) fixed, 908 (E5) new). No new budget-class (C, F) hold.
- Coking 908 is new against the base lane and has now held in two campaigns, 9.6's (under load, `d84b81da0`) and this one (no other Gradle run at its start), both on island 39. It held before form A, so it is not form A's; section 9.7's "seen once" no longer stands. Open, not traced: a held seed is not replayed alone, and the owner's option A put no hold on either earlier commit.
- 431 and 473 cleared against 9.6's campaign, which ran under load; 431 is a known flip seed. Neither is claimed as form A's fix.
- Counters do not compare: cold's Newton solves rose from 61 199 to 68 715 because 431 and 473 now run to the end.

### 10.5 Questions and a finding

- (a) The tie rule: not confirmed for 1808 (10.2). Read: after the change, `staticDrive`'s tie (the sign of the pressure difference, no history) starts a pass only where no converged balance states the flows: an unconverged balance's start (entry or restart), and `StartSeeds.startPoint`'s fallback to `lawFlows` when no balance ran and no point is carried. Where both columns are admissible, a falling line between a liquid end and a gas end whose pressure difference lies between the two heads, it can still pick the column against the balance's last iterate. That iterate balances nothing, so it is no better history. The pass row (`StepEquations.columnEnds`) takes its history from the start flow's sign, so a converged start now hands the row the balance's direction. In the replay the unconverged balances (1.40 bar, 3 per coil) kept their start (+49.5 and +50.8 kg/s) where their last iterates read -3.1 and +0.05.
- (b) A junction's crude at a re-formation (read): it vanishes, unbooked. `PhysicalRegistry.apply` keeps only non-junction stock; the replaced island's junctions leave with it and the recompile mints nitrogen placeholders (`mintJunctions`), "the ledger books neither" (owner decision D46: a junction's buffer is not inventory). The next take of each placeholder is booked as one `MINT` (owner, 2026-11-29). A buffer holds 0.2 s of its largest line at the velocity cap; node 13 took 2 615 mol, about 580 kg. A save keeps junction inventories (`FluidCheckpointCodec.state` writes every node's amounts, energy and placeholder flag); 1808's were placeholders in the save (carried=false, committed at 8 200); candidate: it held from its first solve after its re-formation, so no take was ever committed. Open owner decision, sent at once; the owner has not chosen. A: keep D46 and write the asymmetry down (documentation only). B: book the removal at the fitting at a topology batch, the mirror of the take's `MINT`. Option K of D45 (keeping a junction's state across an edit) was not re-proposed.
- Finding (read, candidate, not fixed): the closure test after the law still reads the restated states' columns (`PortStreams.columnDensity` on `current`). In 1808's geometry those drive a coil backwards while the balance carries it forward. On a passive line whose reverse way is forbidden, the test would then close a line the balance carries (`reverse < -band && !rev`). The prints stood before this test, so whether it fired in 1808 is not measured; the island commits. A follow-up if the owner wants the closure read off the balance's columns too.
