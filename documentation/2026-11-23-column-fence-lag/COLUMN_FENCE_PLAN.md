# Column fence lag plan

2026-11-23. Subject: the 22 s outlet fence of a running column (`PortAccounts.FENCE_TICKS` = 440), read on `main` at `d9962368e` (0.37.0). Nothing is built. Every statement below is read in the code or the documents named; nothing is measured.

## 1. Summary

- A running column's ports and utility sides read the column's state as of their slice start less L = 440 ticks (22 s of play). The owner's concern: a delay of that size makes a heat exchanger network around the column oscillate, and a later reactor would inherit it.
- L is not a solver need. It is a margin: the longest island cadence (400 ticks) plus a dispatch latency (40), so that a product island almost never waits for the column (`COLUMN_OPERATION_PLAN.md` section 9).
- The fence is already a wait rule: an island is ready when the column has cycled through `start - L` (`ColumnOperation.ready`), and a cycle runs when its inlet islands are through its tick and its outlet and utility islands through `tick - L` (`portsThrough`). Setting L smaller keeps every result independent of job timing. Only the amount of waiting changes.
- Proposal: L becomes one named quantity of the column's run, and the owner chooses its form (section 5). Recommended: form A, L = 0. The lag is then one cycle (5 s) plus how late the islands really are, so it follows the solver's response with no constant.
- Order: W0 measures the response and the waits at L = 440; W1 makes L one quantity with every reference exact; W2 changes it and states the references that move.

## 2. What reads at the fence today

All in `runtime/fluid/ColumnOperation.java`.

| Read | Method | Dated at |
|---|---|---|
| An inlet valve's rate and account level | `inletPlan` | slice start - L |
| An outlet's moles, energy, tags and solids | `outletPlan` | slice start - L |
| The split table (product temperature, water or air) | `water`, `heatRead` (`tableAt`) | slice start - L |
| A utility side's heat owed, heat rate and draw stream | `heatRead` (`rate`, `drawStream`) | slice start - L |
| A cycle's room in each outlet account | the cycle (`givenSince`) | cycle tick - L |
| A cycle's room in each utility's hold | `room` (`transitAsOf`) | cycle tick - L |
| The wake of a port's or a side's island after a cycle | `levels`, `owe` | cycle tick + L |

- Inlet bookings are not lagged: a cycle at tick T waits for each inlet island through T.
- The logs behind these reads are kept for `L + KEEP_TICKS` (2400) ticks and saved with the unit's state.
- `Stills` uses the same constant for the batch still's pot, water side, burners and outlets, and derives `RESPONSE_TICKS` from it.

## 3. The lag in numbers

- A feed change reaches a product island after one cycle (100 ticks), L (440) and the product island's cadence (20 to 400): 28 s at an idle server, up to 47 s under load.
- A utility side (condenser water, pumparound cooler, reboiler) sees the column's duty 27 s late at best.
- A control loop closed through the column (an exchanger trimming on a pumparound return, a furnace on a stream the column feeds back to) has that as dead time. The fastest stable period is about four dead times: about 110 s today.
- A heat-integration loop without a controller has a gain below 1 (exchanger effectiveness), so it cannot diverge. It rings with a period of the loop's delay.

## 4. Why a shorter L keeps the results exact in time

- Every read is dated by ticks, never by when a job was dispatched. `ready` and `portsThrough` make the reader wait until the writer has passed that date. This holds for any L >= 0.
- No circular wait at L = 0. An outlet island at committed tick s needs `nextCycle > s`. The cycle at T = `nextCycle` needs that island through T. If s < T the island may go; if s >= T the cycle may go. One of the two is always free. The same holds for a utility side.
- A held, parked or suspended island counts as through (`IslandCoordinator.through`), so a held port island does not stop the column.
- Wall time still decides nothing: the waits read committed ticks.
- Corrected in W2 (two writers the waits above do not cover at L = 0):
  - An outlet island's booking difference (`credit` → `owe(…, booked)`) enters the water side's transit when the outlet's job completes, dated at its slice's end. No wait orders the water's slices after the outlet's, so at L = 0 a water slice could read it or not by job timing (at 440 the margin covered it). Taken (main thread, option A): a booked owe and its wake are dated at the first cycle not yet run at or after the slice's end, which the existing waits fence.
  - At L = 0 a cycle's wakes are dated at its own tick, at or before now; a catch-up cycle's `portsThrough` could materialise a certified port island past them on its old plan. The cycle loop now acts on the wakes after each cycle, and `wake` repeats while a pass acts.

Not to be built: reading whatever is committed at dispatch (form B of the 2026-10-28 plan). It has no wait and the shortest lag, but its results depend on job timing; the exchanger study measured a 1.0 K spread.

## 5. Forms of L (owner decision D1)

| Form | L | Lag of a product or utility read | Waits | Cost |
|---|---|---|---|---|
| A | 0 | One cycle + the island's own slice: 6 s idle, 25 s loaded | A cycle waits for every port island through its tick; an island waits for the cycle at its slice start | The slowest port island sets the pace of the column and so of the feed islands |
| A1 | One cycle (100 ticks) | 11 s idle, 30 s loaded | As A, one cycle looser | A constant stays, smaller |
| C | Follows the cadence: at each cycle, L = the longest cadence among the unit's port and side islands + 40, written into the cycle's log; a reader takes the last cycle whose tick + L is at or before its slice start | 8 s idle, 27 s loaded | As seldom as today | L is new saved state; it may fall by at most one cycle per cycle so the dates stay in order; `ready` needs a lower bound on the next cycle's L |
| Keep | 440 | 28 to 47 s | Almost none | None |

- Recommended: A. It deletes a constant, uses the rule the exchanger coupling already uses (a reader waits for its partner at its slice start), and its lag follows the solver by itself. Under load the islands of one column move at the pace of the slowest; they already cannot pass online time.
- C is the literal reading of "flexible, based on solver response time". It keeps the product side from waiting, at the price of a saved field, an ordering rule and a second readiness bound. The cadence already follows solver response (`IslandClock.performanceSample`).
- The floor of every form is the 5 s cycle. A shorter cycle is a separate question (more column arithmetic and wakes; the split-table solve is not per cycle).

## 6. Work packages

### W0. Baseline at L = 440 (no production change)

- In `ColumnRunTest`'s rig (the real coordinator and solver), one new test that prints, for a feed-rate step on a running column with a pumparound cooler and a condenser water side:
  - the tick at which the distillate island's flow, the condenser side's heat rate and the pumparound side's heat rate each pass 63 % of their change;
  - the number of times `ready` and `portsThrough` answered false (two counters in `ColumnOperation`, test-visible, not saved).
- One case with a closed loop: the pumparound cooler's cold side preheats the column's feed. Print the feed temperature at every cycle for 120 cycles after the step, and its largest overshoot.
- Done: the numbers are in this folder's README. They are the reference W2 is judged by.

### W1. L as one quantity (code moves only)

- `ColumnOperation`: every `FENCE_TICKS` use (22 places, section 2) reads `fence()`, a method of the operation that returns the constant. `KEEP_TICKS` windows read the same method.
- `Stills` keeps its own constant `Stills.FENCE_TICKS = 440` and `RESPONSE_TICKS`; `PortAccounts.FENCE_TICKS` stays as the still's value. The still is out of scope unless the owner asks (D2).
- Tests: `ColumnRunTest` (2 uses of the constant), `PortAccountsTest`; classes from `affected.mjs select`.
- Done: every reference exact, no printed line moves.

### W2. The chosen form

- Form A or A1: `fence()` returns 0 or `CYCLE_TICKS`. The wake after a cycle (`tick + fence()`) then lands on the cycle's tick; check that a wake at the present tick acts in the same `decide()` pass and not one tick late.
- Form C: a `fence` field on each cycle's log entries, appended to `ColumnUnit.State` (a state section: a mismatch drops the state, `rules/saves.md`); `asOf` reads by `tick + fence`; `ready` uses `nextCycle + max(L_min, L_last - CYCLE_TICKS) > start`.
- A loaded save written at L = 440 holds plans dated to 440 ticks back. Its logs reach further back than the new reads need, so no field changes for forms A and A1. To check in W2: the first slices after a load read cycles that had not taken effect before the save, so each account jumps once by up to 22 s of production. The bound is the outlet's account, which `outletPlan` never overdraws.
- A certified island's replay holds its port plans fixed. Check whether the plan dates enter `IslandCertificate.Signature`; if a replay's fixed inputs change, bump `REPLAY_REVISION`.
- References that move: every running-column test that pins a flow, a duty or an account at a tick. Each is stated with its old and new value. The steady values must be exact (the fence shifts dates, not amounts); the bound for a transient value is the cycle's production.
- Conservation: accounts are debited by what the islands booked, whatever the date of the plan. The gates of `ColumnRunTest` and the column GameTests hold it.
- Done: W0's test reruns once; response ticks and overshoot are compared with the baseline; waits are counted.

### W3. Documents

- `code-guide/column-operation.md`, `column-run.md`, `runtime-engine.md` (the column's readiness), `batch-still.md` (the still keeps 440).
- `FORMATS.md` only for form C.

## 7. Pitfalls

- Under load a product island at a 400-tick cadence holds back each cycle until it commits, so cycles run in bursts of four. The feed islands then wait up to 20 s for their plans. This is the trade the 440 avoided. W0 and W2 count it.
- The 440 look-back also smooths: a plan reads an account that later cycles have not touched. At L = 0 each cycle's step in duty reaches the utility side at once. The outlet account (120 s of design production) still smooths the mass, not the heat rate.
- `givenSince(tick - L)` and `room(tick - L)` at L = 0 read the outlets' bookings through the cycle's own tick: the cycle then waits for those islands, and the "gifts through the fence only" comment in the cycle no longer needs its allowance for late bookings. Remove what L = 0 makes unnecessary.
  - Corrected in W2: the allowance is not dead at L = 0. An outlet slice that started before the cycle's tick may end after it and has booked past it when the cycle runs, so `givenSince` and room's subtraction of booked owes still give the account and the transit as of the tick. Kept; only the comment was rewritten.
- The time factor (`fluid.timeScale`): L is in play ticks, the accounts in cycles. Nothing here changes that.

## 8. Tests and lanes

- W1 and W2: `./gradlew testClasses`, then the classes `node tools/merge-lane/affected.mjs select` names for `test`, `columnGates` and `holdGates`; the fluid GameTests of the column in the final lane.
- The final lane once, when W2 is final.
- No timing is recorded: lag is counted in ticks, waits in counts.

## 9. Owner decisions

- D1: the form of L (A, A1, C or keep). Recommended A. Taken 2026-11-23: A, no fence (L = 0).
- D2: the batch still stays at 440 (recommended: yes for this batch; its `RESPONSE_TICKS` law was approved with that value).
- D3: the later reactor takes the same fence quantity from its first build.

## 10. Not checked

- Whether any plant oscillates today, and at what period.
- How often the fence waits today (W0 counts it).
- Whether a wake keyed at the present tick is acted on in the same pass (W2).
- The certificate's signature and the port plans (W2).
- `Stills` in detail.
