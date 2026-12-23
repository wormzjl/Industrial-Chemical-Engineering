# Engine rest rhythm: review

Owner, 2026-12-23: "Build both": solve light islands every 5 s instead of every 1 s, and let a running column wake only the islands it affects.

## Result

The column test world with both columns (the crude unit and the vacuum unit of 0.44.4), 12,000 ticks after the start, `tools/column-soak` with `clock=false`. Processor samples and allocation; one run each, machine otherwise idle.

| | `main` 0.44.5 | Optimization branch | This batch | Against the branch |
|---|---|---|---|---|
| Flow solves, CPU samples | 12,474 | 4,218 | 1,809 | −57 % |
| Flow solves, allocated | 42.1 GB | 29.5 GB | 9.0 GB | −69 % |
| Server thread, CPU samples | 533 | 370 | 185 | −50 % |
| Server thread, allocated | 32.1 GB | 16.1 GB | 13.3 GB | −17 % |
| Island samples at rest, last 4,000 ticks | | 38 % | 50 % | |

No island was held in any run. Heap after a collection falls from about 960 MB (`main`) to about 465 MB (branch); this batch changes nothing it holds.

**Correction.** Every figure of the codebase optimization review came from a world without the vacuum unit: the soak tool built the crude unit and the control yard only. The table above is the same comparison with it.

## What changed

1. **Rhythm** (`50550e8f5`). The adaptive cadence never falls below `fluid.initialIntervalSeconds` (5 s); a faster one in a save is raised on load. Slow computers still get longer ones.
2. **Column wakes** (`50550e8f5`). A cycle wakes a line only where it moved what the line's last plan read by more than a thousandth, by the comparison the other units use. Before, every cycle woke every line.
3. **An outlet's makeup** (`PassiveStepSolver.stands`). With 1 and 2 alone, product lines never rested: the solver restated an outlet at a change of 1e-12, and steady products still move by 1e-7 a cycle. A column's outlet now stands within a thousandth, or a trace (1e-6 of the moles, 1e-9 of the mass for a tag), while its account holds twice what the slice takes of each part. The solver and the column ask the same rule. The account is debited by what the line books, so mass, energy and tags stay exact. Desalters, boilers, towers, stills and converters keep the exact comparison.
4. **Two gaps found** (`7ce7a810e`). A coupled exchanger side could read a resting partner short of a cycle that had not run, and a dated wake could pass such a cycle. Both wait now.
5. **Start and stop** (`ce98d8bfa`). They weigh a column's resting neighbours again.
6. **A save opened twice.** `FluidCheckpointStore.cleanOrphans` went by the packs of the load even after a save, and deleted live ones. The game opens a save once; only a server test did it twice, and the next save wrote everything afresh. It cleans nothing now once a save was made.

## Results that moved

- Product lines no longer see-saw: up to five slices a cycle swung the crude residue between 91.8 and 98.2 kg/s; one slice gives a steady 94.9. Averaged over ticks 11,000 to 12,000, `main` and this batch agree within 0.2 % on eleven products; the smallest of the vacuum unit's differs by 1.4 % (1.601 and 1.623 kg/s).
- The vacuum unit takes 64.63 kg/s and gives 64.61 (`main`) and 64.62 (this batch).
- `ColumnTagsTest` `T3_HEAT700_PER_KG`: 6.387680300e5 to 6.402096571e5 J/kg (+0.23 %; an unsettled window; bound 1e-6).
- A pumparound cooler limited by its duty now settles on the booked duty itself (−196.27, before −202.27).
- An edit takes effect up to 5 s later than before.

## Still awake in the test world, and why

- **The desalter's crude, wash water and brine lines**, the crude line being the largest island: its outlets plan their whole account, so a drift of 2e-6 a cycle leaves the next account short of the bound and wakes them. The desalter's own rule, older than this batch.
- **The steam line between the boilers and the crude column**: the units' cycles fall on different ticks, so its slices alternate in length and never compare.
- **Outlets for the first 10 to 20 minutes**: what a start leaves in an account washes out at 8 % a cycle.
- Coils that crack or foul, filling vessels, the cooling water basin and the control yard's cycling loops: truly not steady.

The status of a woken island reads "WAITING: an exchanger's other side changed" whatever woke it; not changed here.

## Checks

- The affected classes since `b93cc32ef` (802 picks: `test`, `holdGates`, `equipmentGates`): 3,972 results, none failed.
- New tests: `aWatchedOutletStandsWhileItsAccountStaysNearItsMakeup`, `aSteadyColumnsNeighboursRestOverItsCyclesAndWakeWhereACycleMovesThem`, `aRestingNeighbourStaysAtRestOverALoad`, `aMinimumCadenceRaisesASavedClockAndBoundsTheRecovery`, `aCoupledSideWaitsForTheCycleItsRestingPartnerStandsAt`.
- The save guard's classes (258 picks): 1,151 results, none failed.
- Server tests by name: 23 in 20 batches (column, boilers, tower, converters, reactor, control loops, kettles, saves; the scheduler checked from scratch at every step), all passed; 3 of them again after the save guard.
- The final lane, once, on `cb8ba2abf` (this batch, the optimization batch and `main` 0.44.6): 5,339 tests and 199 server tests, none failed; chain-100 exact; the watch seeds hold where the last stored lane (2026-12-23) held (cold 226 and 514; coking 6, 246, 279, 431, 621 and 908), at the same ticks.
- Tutorial: no change. Translations: none needed. Tools: none retired.
- Not seen: a client.
