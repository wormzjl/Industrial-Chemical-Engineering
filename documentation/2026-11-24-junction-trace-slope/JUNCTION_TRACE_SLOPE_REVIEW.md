# Junction trace slope: review

Batch `2026-11-24-junction-trace-slope`. The hold of coking-random seed 15 in the final lane of 0.37.1, its mechanism and the fix. The trace itself is recorded in `documentation/2026-11-23-drum-island-hold/DRUM_HOLD_REVIEW.md`, "The two holds traced".

## Expected behaviour

A tee carries crude at 753 K to a void at 0.58 kg/s and holds 0.0028 kg, so its contents turn over in 5 ms. A tank beside it holds the cracked gases. When the tank's line reverses, the gases arrive at mass shares of 1e-6 to 1e-3, mix into the tee within a millisecond and leave to the void. Nothing here is a limit of the model.

## What the code did (measured, thread `hold-trace`)

- The tee held components 20 to 23 at scaled amounts of 1.7e-22, 1.0e-21, 6.2e-22 and 3.1e-24. Their mixing rows stood at -1.8e-4, -8.3e-4, -7.7e-4 and -1.9e-6, the arriving shares.
- The Jacobian differenced an amount column by 1e-6 of the amount, about 2e-28. No row moved, not at 1e6 times that step. The four columns had no entry: rank 210 of 214.
- The LU rejected the matrix. Every step size from 4 s to 7.6e-6 s started from the same point and failed the same way: 20 refusals, "Substep refinement exhausted: Singular Newton Jacobian", the hold.

## Mechanism (read)

A junction's mixing row is `R_j = weight (n_j M_j / m - w_in,j)` (`PhaseLayout.junctionRows`). With `n_j M_j / m` near 1e-22 beside `w_in,j` near 1e-4, the row rounds at 2.7e-20 and a step of 1e-6 of the trace moves it by 1e-28. The difference is exactly 0. The difference step (`StepEquations.differenceScale`, `PhaseLayout.traceDifferenceScale`) dates from 0.7.0; no commit of 0.37.1 changed it. A moved trajectory met an old defect.

The case needs both: a component washed out of a junction, and a stream that brings it back at a finite share. Where the component is a trace everywhere, the row is small too and the difference resolves.

## The fix (built, commit `7f91ed8f8` on `claude/hold-trace-c236d8`)

The rows are linear and rational in the amounts, so their slope is known. With `X_i = n_i / amountScale` the node's total-amount unknown and `m` the state's mass:

- mixing row j: `dR_j/dX_i = weight amountScale (M_j delta_ij - w_j M_i) / m`, with `w_j = n_j M_j / m`;
- normalization row `sum(n) / amountScale - 1`: slope 1.

`weight` and `w_in` read the start inventory and the streams arriving from the donors, never the junction's own amounts (read: `junctionInflow`, `nodeAccumulate`), so they add no term.

- `PhaseLayout.junctionAmountSlopes` states the slopes beside `junctionRows`.
- `StepEquations.differentiate` (the block sweep) writes them over the differenced entries of a junction's own amount columns.
- The coloured sweep, the fallback with weirs or a trial outside the property domain, gets the same entries through the new `SparseNewton.Equations.exactEntries` after its sweep and before the factorization.
- Residuals, the difference steps and the enthalpy, continuity, solid and equilibrium rows are unchanged. Conservation is untouched.

Expected at the seed's tee: `weight` near 1 + 4 x 0.58 / 0.0028 = 830, so each empty column gets a diagonal of 8 to 80. In the test's case the diagonal is 229.0 where the difference gives 0 on a row at -8.3e-2 (measured).

Options not taken: differencing an empty column again with larger steps (still a difference across twenty decades); seeding a junction at the arriving share (moves every junction's start and leaves the column empty for an iterate that reaches a trace).

## Tests and runs (the thread's; the main thread read the diff and the report)

`JunctionAmountSlopeTest`, 3 tests, pass:

- the slopes against a central difference of the rows where it resolves: 9 entries within 1e-6;
- a trace at 1e-22 with 1e-4 arriving: the diagonal equal to the formula to 1e-12;
- a tee holding n-pentane at 1e-22 with pentane arriving, one 4 s step: converges in 8 iterations at the mixing value 2.475203949448e-02 (bound 1e-9), components and mass closed to 1e-12.

Selected classes (`affected.mjs select`): `test` 427 classes, 2,759 tests, 0 failures; `holdGates` 5 classes, 87 tests, 0 failures; `columnGates` and `equipmentGates` none selected. The regression chain, the GameTests and the campaign are the final lane's. Neither seed was replayed.

## Results that moved (measured against the final lane's printed lines; no assertion fails)

| Where | Old | New | Bound |
|---|---|---|---|
| The 33 junction lines, `MIXED_GAS_COST` | newtonSolves 310 | 310 | counters unchanged; ledgers move by 1e-16 to 7e-16 (1e-12) |
| `TraceStepFloorTest`, case 1 | 4 iterations, residual 4.3e-10 | 5 iterations, 4.9e-12 | tolerance 1e-9 |
| `TraceStepFloorTest`, case 2 | residual 5.6e-12 | 1.5e-10 | tolerance 1e-9; the tank line -0.033585 kg/s unchanged |
| `SetPointPlateauTest`, start-off-flow lines | | moves of 1e-13 to 7e-11 | outlet temperature, vapour and heat unchanged |
| `ColumnTagsTest`, `JunctionWaterTraceTest`, `PhasePortTest`, `VirtualJunctionHoldupTest`, `StagnantJunctionTest`, `PumpBottomPortDrainTest` | | ledgers and shares at 1e-15 to 1e-16 | round-off |
| `BlanketDrainWorldTest`, printed lines from tick 760 | share 4.47e-3, 100,020 Pa, last tank mass 43.89 kg | 3.86e-3, 103,411 Pa, 26.97 kg | none pinned on these lines |

`BlanketDrainWorldTest`: the two runs differ by 4e-16 at tick 340, 2.6e-10 at tick 400, 1.1e-5 at tick 560 and by order 1 from tick 760. Candidate, not checked: the blanket valve's on and off cycling makes the world's later course depend on the last digit of a step. Its assertions pass.

## Left open

- The enthalpy entry of a trace column stays differenced and can be 0. The step of the third test converged with it. Its exact slope needs partial molar enthalpies and is a separate decision.
- `PhaseLayout`'s constructor puts the largest share last in the junction's basis, so the closure row states the bulk and every trace keeps a mixing row. Its comment gives the difference step as the reason. The thread proposed to drop the swap. Not taken: the closure row sums to 1 and rounds at 1e-16, so a trace stated by it alone would be lost in the residual, whatever the Jacobian (derived, not measured). The comment should say so.
- Coking 77 holds in the same class with the same precondition (its tee holds three cracked gases at 1e-23, its tank at 2 to 10 %; read from the lane's report). Whether this fix clears it is the next final lane's to show.
- A step whose pattern lacks a stated row throws `IllegalStateException` (a guard for a defect of the sparsity, which the 2,846 tests did not meet).
