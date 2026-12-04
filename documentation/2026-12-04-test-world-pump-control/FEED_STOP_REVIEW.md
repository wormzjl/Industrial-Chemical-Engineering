# Test world feed stop and round-deadline holds: review (2026-12-04)

Labels: **measured** (seen in a log), **read** (from the code), **candidate** (not proven).

Branch `claude/feed-stop-holds-361e09`. Status: mechanisms measured; the fixes wait for the owner's choice (section 5).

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
- Then the fired heater's island re-forms and holds for ever (3.3): from t=8 800, island 1801.

## 5. Options sent to the owner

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
