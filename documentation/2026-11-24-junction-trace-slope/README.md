# Junction trace slope

Purpose: coking-random seed 15 held in the final lane of 0.37.1 on "Singular Newton Jacobian". Find the mechanism and fix it.

Lane: solver (`science/fluid/network/StepEquations`, `science/fluid/solver/PhaseLayout`, `SparseNewton`). Class: defect fix.

Status: In progress since 2026-11-24. The fix is built on `claude/hold-trace-c236d8` (`7f91ed8f8`, comment `a8d8691b7`), not merged. The owner's full lane ran on `a8d8691b7`: only the three known equipment failures of `main`, chain-100 exact, coking 15 and 77 clean. No merge preparation yet. These documents are on `claude/codex-merge-optimization-d7ebaf`.

## Documents

- [JUNCTION_TRACE_SLOPE_REVIEW.md](JUNCTION_TRACE_SLOPE_REVIEW.md): the expected behaviour, what the code did, the mechanism, the fix, its tests, the results that moved and what is left.
- The trace of the hold: `documentation/2026-11-23-drum-island-hold/DRUM_HOLD_REVIEW.md`, "The two holds traced".

## Code areas

- `PhaseLayout.junctionAmountSlopes`: the exact slopes of a junction's mixing and normalization rows in its own total-amount columns.
- `StepEquations.differentiate`, `exactJunctionEntries`, `exactEntries`: the entries written in the block sweep and after the coloured sweep.
- `SparseNewton.Equations.exactEntries`: the hook the coloured sweep calls before the factorization.
- `JunctionAmountSlopeTest`.
- Tools, on the same branch: both hold-fuzz harnesses hold at the game's default budget (`dc93bd973`); the trace probes as a diff in `tools/drum-hold-replay/trace/` (`995ac582e`).

## History

- 2026-11-24: the hold traced by thread `hold-trace` (two runs of the seed alone): four empty Jacobian columns at a tee, trace amounts of 1e-22 differenced by 2e-28 against mixing rows of 1e-4. An old defect (0.7.0) that a moved trajectory met.
- 2026-11-24: the owner approved the exact slopes of the mixing rows. Built by the thread (`7f91ed8f8`): 3 new tests; the selected classes pass (`test` 427 classes and 2,759 tests, `holdGates` 87 tests). No pinned reference fails; the printed lines that moved are in the review. The seed was not replayed.
- 2026-11-24: the owner: "do a full lane first". Run once on `a8d8691b7` by the thread: 5,286 tests with the three known equipment failures of `main`, chain-100 exact, 142 GameTests, the campaign on 3 x 1000 seeds and 1000 coking seeds at the 3 s budget. Coking 15 and 77 clean; cold 995, bundled 995, defaults 1000, coking 968 clean of 1000. The watch list takes the 32 seeds that held and were not on it. Review, "The full lane".

## Open items

- Merge preparation and the merge (the owner's word). The full lane stands as the batch's lane: nothing but documents, the changelog and the version changes after it.
- `BlanketDrainWorldTest`'s printed course moves by order 1 from tick 760 under a change at round-off (candidate: the blanket valve's cycling). Its assertions pass.
- The enthalpy entry of a trace column stays differenced.
- The comment on the basis swap in `PhaseLayout`'s constructor names the difference step as its reason; the residual's rounding is the reason that stays.
- The holds that remain after the full lane, none traced: cold E5 (65, 101, 629, 803, 919); bundled 431, 116, 941, 47, 579; coking E1 (22 seeds, the interval-start rate pass), E5 (118, 621, 824), E9 (274, 441, 908, "Liquid root absent"), F (505, 678, 698). The owner approved tracing one seed per class.
- A sealed vessel has no design pressure or temperature: coking 274's tank reaches 11.6 MPa committed and nothing relieves or ruptures. The owner, 2026-11-24: "design P T will be another work package". Not part of this batch; the fixes here only keep the solver from holding on such a state.
