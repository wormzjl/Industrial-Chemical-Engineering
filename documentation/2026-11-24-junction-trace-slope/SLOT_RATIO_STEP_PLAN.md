# The step bound on a slot ratio: plan

Batch `2026-11-24-junction-trace-slope`. The owner, 2026-11-24: "Design the step bound". Written by the main thread from the code at `c74064529` (`StepEquations.maximumStep` and `project`, `PhaseLayout.decode`, `SparseNewton.solve`, `PassiveStepSolver`'s constants) and the traced step of thread `hold-trace` (`PORT_LIQUID_RUNOUT_PLAN.md`, "Form A measured").

**Status: built on `claude/hold-trace-c236d8` as `8ba641c2c` and `979e92dea` (2026-11-24); its selection run passes; no lane has run on it. See "Built" at the end.**

## Expected behaviour

A closed tank holds 2.30 g of oil under 24.31 g of gas at 335.7 K. In 0.1 s it receives 72.7 g of crude. The liquid grows about 25 times; the gas stays (the arriving liquid is about 0.1 L against 23.5 L). A component that sat 3 to 1 in the vapour (v/l = 3) ends near v/l = 0.12: its vapour amount is about the same and its liquid amount is 25 times larger. In the solver's variable that is a change of the slot ratio of ln(1/25) = -3.2.

## What the code does (measured, one traced run; read)

- A node's unknowns are, per component, its total amount `X = n / amountScale` and, for each further slot, the log ratio `r` of that slot's amount to the reference slot's (`PhaseLayout.decode`: with two slots `v / l = e^r`).
- `StepEquations.maximumStep` bounds a Newton step so that no amount unknown above its floor loses more than 99 % of itself (`.99 * x / -d`). A slot ratio is not bounded.
- The first Newton step of the traced pass asks the liquid totals to grow 25 times, which the amount rows state linearly and exactly, and the ratios of two components to move from -0.78 and 1.09 by -32.07 and -31.40. The equilibrium rows hold logarithms of the amounts; linearized at the seed, a 25-fold growth reads as 24 where ln 25 = 3.2 is true. The step is ten times too long in the ratios.
- Nothing bounds it (`alphaMax 1, set by none`). The full step leaves 1.1e-9 kg of gas, 100.3 g in the liquid slot at 266.1 K and the port reversed, and is accepted because the norm falls from 7.20 to 6.37. From there every trial is refused ("A phase vanished inside a fixed-regime Newton trial"), the pass stalls, the fold removes the cushion and the next pass fails.
- The same step at 0.05 s happens to meet "Liquid root absent" and is halved; that pass converges. So whether the cushion survives depends on a refusal met by chance.

## The law

One rule for the two forms an amount takes in the unknowns: **no held amount loses more than 99 % of itself in one Newton step.**

- Through its total: `alpha <= .99 X / -d`, as today.
- Through its split: for a slot ratio `r` with direction `d`, `alpha <= ln(1 / TRACE_RETENTION) / |d|` = `ln 100 / |d|` = 4.605 / |d|, where the amount the move takes from is held. With the ratio bounded by a factor of 100, a component's amount in the losing slot keeps at least 1 % of its share: `1 / (1 + 100 e^-r) >= (1/100) / (1 + e^-r)`.
- "Held", by the amount rule's own floor: the component's amount in the losing slot, `X` times its share (`PhaseLayout.decode`'s split), is above `clampFloors` of the component's total column. The losing slot is the ratio's own slot for `d < 0`; for `d > 0` it is every other slot of the component (the reference slot, and the third where there is one), held if any is. A trace does not bound the step, as a trace total does not.
- No new constant: `TRACE_RETENTION` (.01) is already "the share the .99 rule would have left".

Checked on the traced step (by hand): the ratio of c10 has `d = -32.072` and its vapour amount is 31 % of a total of 1.89e-3 (held); `alpha = 4.605 / 32.072 = 0.1436`. The step then takes the ratios by -4.6 at most, the liquid totals to 4.4 times their value (true end: 25 times, so the next step asks for 5.7 times and a ratio move near -5, bounded at about 0.9), and the temperature by about -10 K of the -70 K. Every held ratio moves by 4.6 at most, so no component's vapour share falls by more than a factor of 100 in the step and the cushion stays in the vapour. Not read from the trace: the air components' own directions (the trace lists the largest relative moves only); the build's first run prints them.

## Why this form

- It is the existing rule stated for the amount, not for one kind of unknown. A step bound does not change a root; it is a shortened trial step (rules/physics.md: a numerical guard is a rejected trial step, never a hold).
- Not taken: a bound on the growth of an amount. It would attack the same linearization error from the other side, with a factor the code does not have.
- Not taken: the exact form `a(x + alpha d) >= .01 a(x)` solved for alpha per slot amount. It allows a slightly longer step where the total grows, at the cost of a decode per bound; the linear form is sufficient and cheap.
- Not taken: a change of the line search's acceptance, of the fold or of the flash recovery. With the step bounded, the traced pass does not reach them.

## Pitfalls and failure modes

- **A phase that truly vanishes.** Today the Newton reaches a trace in one step, a trial is refused, the pass fails and the fold removes the phase. Bounded, the phase loses at most 99 % per step: about five steps to a share of 1e-9, after which it is a trace and bounds nothing. Expect more iterations on such passes, not another answer. If a pass now stalls with the phase between 1e-3 and 1e-9 of its input share, the fold's rules (`vanishing` 1e-6, `collapsing` 1e-3) may not fire and the pass has no recovery: report each such pass with its numbers. Do not change the fold.
- **Iteration limits.** A solve whose ratios legitimately move by more than 4.6 (a large temperature or pressure change) takes steps under 1 until they do not. Count the iterations where a ratio set the bound, and any pass that newly ends on the iteration limit.
- **Junctions.** The rule applies to every node with a layout, as the amount rule does. A junction where a vapour first appears moves its ratios fast; watch those passes (cold seed 509's class) in the selection run.
- **Results that move.** Roots stay within the tolerance; iteration and pass counts move wherever a ratio step exceeded 4.6 on a held amount. A pinned reference that fails stops the build and comes back with old and new values.
- **The layout's own solves** (`PhaseLayout`'s two `maximumStep` of its closed-vessel equilibria) have the same shape and are not changed here: no measured case. Listed as a candidate.

## The build (code level)

1. `PhaseLayout`: accessors for a local column: whether it is a slot ratio, its component and slot (`slotIndex`), the component's total column (`amountIndex`), and `slotShare(variables, offset, component, slot)`, the share `decode` gives that slot (`1 / sum_j exp(r_j - r_k)`, the reference's ratio 0), in `decode`'s own arithmetic.
2. `StepEquations` constructor, beside `amountVariables`: per column, the ratio's component, slot and total column (-1 for another column).
3. `StepEquations.maximumStep`: after the amount loop, for each ratio column with `d != 0`: the losing slots as above; `held` where `variables[total] * share > clampFloors[total]`; then `alpha = min(alpha, LOG_RETENTION / |d|)` with `LOG_RETENTION = -ln(TRACE_RETENTION)` through `DeterministicMath`. The twin of this loop that names the bounding variable (line 483 at `c74064529`) follows it.
4. `maximumStep`'s comment states the one rule; `PassiveStepSolver.TRACE_RETENTION`'s comment names its second use.
5. `project` is not changed: a ratio has no floor to be held at.

## Measurements first (a scratch class; nothing committed before them)

On `c74064529` plus the bound, form A not applied:

| | Cell | Expected |
|---|---|---|
| N1 | the three 2.84 g, 0.1 s cells | iteration 0 bounded at 0.1436 by `ratio[c10, s0]` (1.7917 MPa cell); the pinned first pass converges with the cushion kept (gas near 24.3 g, oil near 72 g); no fold |
| N2 | cell F (2.30 g, 0.05 s) from its unchanged start, 0.3775 kg/s | reported, not required: if the first pass converges, form A is not needed |
| N3 | 941's state: the 0.1 s step and the 20 s interval | completes; accepted and rejected steps beside 10 and 5; whether the first 1 s substep still folds the cushion |
| N4 | the 36-cell grid | no cell holds but the active-set cycle cell (1.3325 MPa, 72.7 g, 0.05 s), which this does not touch; any other hold is reported with its failure |
| N5 | `SegmentBandTest`; the ledger | 3 of 3; 1e-12 relative in every converged cell |

Counted over the grid: Newton iterations in all, and those where a ratio set the bound, by node kind.

Kept only if N1, N3, N4 and N5 hold. Otherwise nothing goes into `src`; the build is kept as a diff with its finding in `tools/drum-hold-replay/trace/`.

If kept: one commit with `SlotRatioStepTest` (the bound on a constructed direction: a held slot amount with `d = -32` gives `ln 100 / 32`; a trace slot amount gives 1; `d > 0` with the reference slot held gives the same bound; and the 0.1 s cell: the step accepted, the cushion's end mass within 5 % of its start, the ledger exact). Then one selection run (`testClasses`, `node tools/merge-lane/affected.mjs select`, the picks with `--tests` after each task), every moved printed line listed. No seed replay, no campaign; the final lane judges the seeds.

Done: the commit, the test class, N1 to N5 with their numbers, the counts, the moved results, and what was not met.

## Measured (2026-11-24, thread `hold-trace`, working tree on `c74064529`, form A not applied)

| | Result |
|---|---|
| Hand check | the traced cell's first step is bounded at 0.135768 by `ratio[c12, s0]`, not 0.1436 by c10: every held ratio bounds (c7 to c12 ask for -30.3 to -33.9, nitrogen for -27.95), and the plan had taken c10 alone at form A's start. After the step the largest ratio move is 4.605, the temperature 10.7 K lower, oil 2.30 to 11.8 g, gas 24.31 to 22.61 g |
| N1, the three 2.84 g, 0.1 s cells | accepted on the first, pinned pass in 12, 12 and 13 iterations; no fold; end gas 21.47, 21.12 and 21.74 g, end oil 70.4, 85.5 and 59.6 g |
| N2, cell F from its unchanged start | converges on the first pass in 12 iterations at form A's answer (q 0.072764, oil 34.83 g, gas 24.51 g): form A is not needed |
| N3, 941's state | the 0.1 s step completes at the answer of `c74064529` (72.69 g of oil, 100,918.3 Pa) on its third pass; the 20 s interval: 10 accepted and 5 rejected as before, now with no failed pass and no fold |
| N4, the grid | 35 of 36 accepted; the hold is the active-set cycle cell. 364 Newton iterations, 14 bounded by a ratio (c12 twelve times, nitrogen twice), none on the iteration limit |
| N5 | `SegmentBandTest` 3 of 3; every ledger within 5e-15 |

Corrections to the plan: the expected "gas near 24.3 g" was wrong. A pinned port draws gas for the rest (about 5.2 g in the step against 2.4 g evaporated), so the cushion ends near 88 % of its start; the test asserts 80 % and the gas ledger.

Not covered (measured, one run of 941's state alone): on that taut rigid tank the first pass of the 0.1 s step ends on the iteration limit near the answer (residual 0.0228). The fresh Jacobians of iterations 1 and 2 repeat the collapse and three bounded steps take the gas from 29.0 to 22.5, 14.7 and 0.7 g; the natural merit accepts them with the norm rising (5.60, 5.63, 6.89). The direction then turns and the pass creeps back. The bound limits one step's loss, not a pass's. The outcome is not worse than before (there: singular after 3 iterations, the cushion folded, a sealed stall, the flash recovery). The exact form of the bound would allow longer steps and is not built. Open.

## The first selection run and the scope (2026-11-24)

Built as `8ba641c2c` on `claude/hold-trace-c236d8`. Its selection run: 2,657 tests, 1 failure.

- The failure: `SetPointPlateauTest.aCondenserWhosePressureFollowsItsCondensingSettlesOnTheRamp`, case A-high, the first 1 s step: "Newton iteration limit at residual 8.9e-4" where the step converged before (outlet 186.085 kPa, vapour 0.9526).
- Traced (one run): the only setter is the bay's outlet junction, the water's vapour ratio. Its split has to go from 4.7 % vapour to 95.3 % vapour, a ratio move of 6.0, more than ln 100. Three steps are cut from the aqueous side, the linearization then overshoots to 10.95 and reverses (d -323), and the iterate goes back and forth for 18 iterations; the last 8 are full chord steps falling by 0.50 each, and the 30-iteration limit comes first. The losing slot is 3 to 6 decades above its floor throughout, so it is not a trace effect.
- The plan's error: "every node with a layout, as the amount rule". The law is for a held amount, and a junction holds nothing: its amounts are the normalized composition of what passes and its split is that stream's flash, which may turn over in one step. At a junction the amount rule is a positivity bound of the unknown, not a protection of content.
- Decision of the main thread: the ratio bound applies to a node that holds an inventory; a junction's ratio bounds nothing. One more commit and the selection run again.

Printed results that moved beyond round-off in that run (assertions pass; their kind is not yet known, and the second run shows which remain): `LiquidCo2LetDownTest` slice 5 (fluid 1051.96 to 1016.50 kg, vapour 0.0257 to 0.0595 m3, substeps 10 accepted and 3 rejected to 9 and 2); `BlanketDrainWorldTest` from the interval ending at tick 400 (the known sensitive course); `PhasePortPriorityTest` slices 26 to 28 (the breakthrough and dry slices unchanged); `RigidVesselTest`'s bag level (8.4e-8 to 2.3e-7); `TraceStepFloorTest` (residual 4.9e-12 to 1.4e-10). Counters: `LevelHeadTest` Newton iterations 380 to 374, `CrystalFlushBudgetTest` row E checkpoints -8.4 %. If the let-down's slice 5 still ends elsewhere, its steps are traced on both codes.

## Built (2026-11-24, `979e92dea`; the production diff read by the main thread)

- `StepEquations.maximumStep`: the ratio loop after the amount loop, `LOG_RETENTION / |d|` where `losesHeld`; a junction's ratio columns are not marked and bound nothing. `PhaseLayout`: `ratioComponent`, `ratioSlot`, `slotShare`, `hasSlot`, `amountVariable`. `SlotRatioStepTest`, 4 tests.
- The selection run on `979e92dea`: 2,427 tests, 0 failures (`test` 368 classes, `holdGates` 4). `SetPointPlateauTest`'s printed lines equal `c74064529`'s.

Printed results that moved against `c74064529` (no pinned reference fails):

| Test | Old | New | Kind |
|---|---|---|---|
| `LiquidCo2LetDownTest` slice 5 | fluid 1051.96 kg, vapour 0.02568 m3, 10 steps accepted and 3 rejected | 1016.50 kg, 0.05953 m3, 9 and 2 | traced on both codes: attempts 1 to 3 equal to every digit; attempt 4 (0.500066 s) was rejected before (pass 0 "Singular Newton Jacobian", the tank's gas folded away, liquid-only at 0.60 MPa against 1.37 MPa, refused by the step control) and now converges in 20 iterations, 8 bounded by the tank's CO2 ratio, with the gas kept (1036.5 kg and 1.44 kg at 1371.3 kPa). The step sizes differ from there, and the slice ends at another point of a fill-and-vent swing of about 40 kg that both codes show |
| `PhasePortPriorityTest` slices 26 to 28 | slice 26: 4 accepted, 1 rejected ("Phase/device active-set cycle") | 3 accepted, 0 rejected | a step that was rejected and now passes; the breakthrough and dry slices are the same; water at breakthrough 0.48526 to 0.48523 kg |
| `BlanketDrainWorldTest` from tick 400 | share 0.00633 at 103.91 kPa; final 0.00257, reservoir 29.63 kg | 0.02654 at 96.67 kPa; 0.00281, 33.99 kg | the known sensitive course (not traced); ticks 120 to 380 equal to 1e-15; held=clean in both |
| `RigidVesselTest` bag level | 8.43e-8 | 2.29e-7 | at round-off size |
| `TraceStepFloorTest` | residual 4.94e-12, tank line -0.033585 kg/s | 1.42e-10, -0.032795 kg/s | not explained; the assertions pass |
| Counters | `LevelHeadTest` Newton iterations 380, Jacobian builds 70; `CrystalFlushBudgetTest` row E checkpoints 63,628 | 374, 62; 58,302 | fewer |

The let-down is the first case outside the rig of the defect the bound was designed on: a cushion collapsed by one Newton step, then folded away.

Left open: the taut rigid tank whose fresh Jacobians repeat the collapse over several bounded steps (941's state, first pass); the active-set cycle between a pinned and a sealed pass (one grid cell); `TraceStepFloorTest`'s moved residual; `PhaseLayout`'s own two step bounds. Form A stays parked: the failing cell converges without it.

## Bundled 678: the one new hold of the final lane (2026-11-24, traced by thread `hold-trace`, three runs of the seed alone; probes `92faa141a`)

Expected: a crude generator feeds a junction; one line goes to a void, one (0.57 kg/s) into the top of a 1 m3 bag tank, whose bottom drains through 5 cm of line, 3 m down, into a second bag tank. The drain carries far more than arrives, so the first tank runs as a pass-through with a film of about 0.1 kg (residence about 0.2 s), and the second fills at 0.57 kg/s. Steps of seconds should pass.

What the code does (measured):

| | `c74064529` (no bound) | `979e92dea` (the bound, no merge) and the head |
|---|---|---|
| Seed | clean to tick 14,355 | held at tick 1968 (committed 1876), wall deadline; the two give the tank's holdup equal bit for bit, so the merge is ruled out |
| The tank at tick 1876 | 1.145 kg of air in 1 m3, its placement state | 0.1213 kg of crude, no air, 1.97e-4 m3 |
| The tank at tick 1968 | 2.740 kg | 0.1106 kg |
| The 18.2 s interval | 5 attempts: 4 s rejected; 2, 4, 8 and 4.2 s accepted | 492 attempts in the 3 s budget, 10.97 s reached; after 4 s down to 1/16 s are rejected, one 5-attempt cycle 92 times between 1/64 and 1/16 s, the tank running dry and refilling in each |
| Pinned passes (oil at its holdup, gas for the rest) | none converges in 18 intervals (0 of 11): each is rescued by the fold and the run-dry seed, or the step is rejected | some converge (3 of 21 in the interval) |
| Newton | | 993 solves, 208 on the iteration limit, 294 stalled; a ratio sets the bound in 20 % of the iterations, all at this tank's vapour slot (the crude's light ends, about 0.1 g, against 17.8 g passing in a 1/32 s step) |

- Ruled out (measured): the six fixes and the one-valve removal (in both runs), the merge (run on `979e92dea`), a pass loop without end (no pass key repeats; at most 4 passes an attempt).
- The cost is the step size, not the iterations: a cycle advances 0.109 s in about 31 ms, and with the failing pinned solve at 3 iterations instead of 30 the interval would still need about 4 s against 3 s (candidate, from the per-attempt times).
- Reading (candidate): with the bound the tank reaches the pass-through film, the state the port's segment rule cannot step over (the film is what arrives in one step, bundled 941's class; `SEGMENT_ARRIVALS_PLAN.md`, `PORT_LIQUID_RUNOUT_PLAN.md`). Without it the tank never gets there: its pinned passes always fail and it is found at its placement state of air again at ticks 1876, 1974 and 1998, taking crude by the kilogram in 2 to 8 s steps. Not checked: what returns it to that state, and when and how the head's tank lost its air (before the trace's start).
- So the bound did lead to this hold (the thread's correction of the main thread's first reading), by letting the tank reach a state whose known defect is the run-out law, which is not built.
