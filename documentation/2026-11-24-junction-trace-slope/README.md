# Junction trace slope

Purpose: coking-random seed 15 held in the final lane of 0.37.1 on "Singular Newton Jacobian". Find the mechanism and fix it.

Lane: solver (`science/fluid/network/StepEquations`, `science/fluid/solver/PhaseLayout`, `SparseNewton`). Class: defect fix.

Status: In progress since 2026-11-24. The fix is built and its selected tests pass on `claude/hold-trace-c236d8` (`7f91ed8f8`), not merged. No merge preparation and no final lane yet. These documents are on `claude/codex-merge-optimization-d7ebaf`.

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

## Open items

- Merge preparation and the final lane (the owner's word). The lane re-measures the 29 watch seeds with the fix and the 3 s budget; the owner approved tracing one seed per hold class that still stands after it.
- `BlanketDrainWorldTest`'s printed course moves by order 1 from tick 760 under a change at round-off (candidate: the blanket valve's cycling). Its assertions pass.
- The enthalpy entry of a trace column stays differenced.
- The comment on the basis swap in `PhaseLayout`'s constructor names the difference step as its reason; the residual's rounding is the reason that stays.
- Coking 77: the same precondition, not measured.
