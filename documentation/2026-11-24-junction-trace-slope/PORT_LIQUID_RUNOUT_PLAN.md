# A liquid that runs out at a port within a step: plan

Batch `2026-11-24-junction-trace-slope`. The owner, 2026-11-24: "Design the package first". It follows the refuted fix 5b (`SEGMENT_ARRIVALS_PLAN.md`, "Refuted"). Written by the main thread from the code at `c74064529` (`PhaseDraw`, `StepEquations.decideSegments`, `drawn`, `capLimit`, `buildSparsity`) and the thread's measurements on fix 5's rig. Nothing is built. Labels: measured (the thread's runs), read, derived (not run).

**Status: form H refuted on its build, 2026-11-24, by the measurements this plan required. Nothing of it is in the code. See "Refuted" at the end; the sections between are the plan as written.**

## Expected behaviour

A vessel's bottom port, over one step, is in one of two states:

- sealed: the vessel ends the step holding the liquid, and the port carries liquid only. That needs `q <= a`, with `a = c + m_in / N` the liquid's holdup and arrivals over the step;
- run out: the port asks for more than `a`. All the liquid there and arriving leaves, and gas follows for the rest (blow-by). The cushion loses gas, its pressure falls, and the port returns to sealed.

Bundled 941's tank is sealed: its line carries what is fed, 0.727 kg/s, at every step size.

## What the code does

- Read: a pinned liquid is drawn at `c = m_start / (N dt)` on the start state, and what arrives stays for the next step. Run out is thereby stated one step late, with a film of `F dt`. That is a consistent first-order scheme.
- Read and measured: the choice between the two states is made on `c`. A sealed film smaller than `q dt` is called run out. At 941 (0.1 s: `c` 0.028 against 0.727 kg/s) the oil is pinned and the port is asked for gas; no pass returns to sealed while `q > c`.
- Measured, fix 5b: choosing on `a` alone is wrong the other way. On the rig's step 12 (`c` 0.303, `a` 1.030) the sealed pass asks 1.600 (over `a`: run out) and the pinned passes give 0.519, 0.315, 0.316, 0.215 and 0.315 (under `a`: sealed). They cycle.

## The two answers always exist (derived)

Let `q_m` be the line's flow with the liquid alone and `q_p` its flow as a pinned mixture, `c` of liquid and gas for the rest.

- Sealed is consistent exactly where `q_m <= a`.
- Where `q_m > a >= c`, the pinned mixture has a root above `c`: at `q = c` the stream is all liquid and the line carries `q_m > c`; as gas is added the mixture's density and the line's mass flow fall without a jump, and a gas alone carries less than `q`. On step 12 the measured pinned root is 0.519 and 0.315 against `c` 0.303 (the pass at 0.215 came after a seed change of the cycle).
- So with the two tests kept apart, sealed while `q <= a` and run out while `q > c`, every case has a consistent segment. Between `c` and `a` both are consistent; the standing one stays.

## Forms

| Form | What it is | Exactness | What it adds | Risk |
|---|---|---|---|---|
| H, recommended | Sealed while `q <= a`, pinned as today while `q > c`, the standing segment kept between; a failed sealed pass whose liquid stood between `c` and `a` is solved once more pinned | Sealed: exact, the film free of the step. Run out: as today, one step late | Arrivals in the decision (the code of the refuted build); a second threshold in `PhaseDraw.Segment.beyond`; one retry rule beside `drainedSeeds` | A failed pass at every step of a lasting blow-by unless the standing segment is carried from step to step |
| X, exact | A pinned liquid draws `a`: its holdup and the arriving streams' liquid, read from the pass's inflows; one threshold; continuous at `q = a` | Exact in both states | A third kind of draw stream (an arrival passed through) in `drawn`, `capLimit`, the viscosity, the filter cap, `draws` and the reconstruction's booking; new sparsity: a port's stream then depends on the vessel's other connections and their donors, so the node downstream of the port reads its neighbour's neighbours (`buildSparsity` states one connection's two ends today) | Large; touches the ledger's booking and the block sweep |
| C, rejected | The liquid's flow capped at `a`, no gas while any liquid arrives | Wrong for a vessel blowing down with a trickle arriving: the gas is held back whatever the pressure | A cap | A physics simplification that is not small |

Recommendation: H. It corrects the choice, which is 941's defect, and leaves the run-out stream as it is. X only if a blow-by film that follows the step is found to matter.

## H, the build (code level)

1. `StepEquations.decideSegments`: the arrivals as in the refuted build (kept as `tools/drum-hold-replay/trace/segment-arrivals-refuted.diff` on `claude/hold-trace-c236d8`): `liquidMassFlows`, `arriving[node][phase]`, `available = capacity + arriving / ends` for the two liquids at every end but an OVERFLOW end.
2. `PhaseDraw.Segment.beyond(flow, capacity, available, band, standing, phase)`: above `available (1 + band)` pinned; under `capacity (1 - band)` not; between, the standing segment's answer, and not pinned where none stands. With no arrivals this is fix 5's rule to the bit. `decide` and `mixed` pass both numbers; `remaining -= capacity`, the stored capacity and the pinned draw are unchanged.
3. `PassiveStepSolver.solvePasses`, where a failed pass asks `drainedSeeds`: a liquid that the failed pass left sealed with its decision's flow between `c` and `a` is pinned for one more pass (a segment override the next `StepEquations` takes, part of the pass key). Fix 4's `PassRecord` bounds it.
4. Only if the measurement of stage 1 shows it: the accepted step's segments stand at the next step's first decision, within one interval solve. State of the solve, never saved.

## Verified before the build is kept (stage 1, on the rig, measured)

H rests on two claims that were derived, not run: the pinned root lies above `c` wherever the sealed pass has none, and the retry finds it. The thread measures them first, on the built H, before anything is committed:

- the rig's grid of the refuted build (films 2.84 g, 10 g, 72.7 g, 200 g; three feeds; steps 3.9 ms, 0.05 s, 0.1 s): every cell converges; per cell `c`, `a`, the sealed flow or its failure, the pinned flow, the passes and failed passes;
- `SegmentBandTest` passes unchanged (its settle's step 12 ends pinned at 0.519);
- 941's case: one 0.1 s step from the settled film ends sealed; a 20 s interval completes; the film at 20 s from two largest steps side by side;
- the ledger exact to 1e-12 in every run;
- failed passes per accepted step: none while sealed, one at a change of state. One at every step of a blow-by means step 4 of the build.

If a cell has no consistent segment, H is refuted as 5b was: the build is dropped and the finding comes back.

## Not in this package

The exact stream X; the gas's own rule (`displaced`); OVERFLOW ends; a vessel's design pressure.

## Refuted (2026-11-24, measured by thread `hold-trace`; its report `.claude/worktrees/solute-t2-ab78eb/tmp/hold-fixes-h/REPORT.md`)

H was built as written (the arrivals, the two thresholds, the retry after `drainedSeeds`; step 4 not built) and measured before any commit. The build is kept as `tools/drum-hold-replay/trace/port-runout-h-refuted.diff` with its finding (`46f128362`, tools only); the code stands at `c74064529`.

- M1, the grid: 35 of 36 cells converge. The cell that does not (feed 1.3325 MPa, film 2.84 g, 0.1 s: c 0.023, a 0.640): the sealed pass at 0.378 kg/s fails, its failure changes the seeds, the next pass decides sealed from a flow under c, so the retry is never reached, and it fails again.
- M2: `SegmentBandTest`'s settle, which passes at `c74064529`, holds at step 84 of 256 (steps 0 to 83 run sealed with no failed pass). There c 0.720, a 1.447 and the decision flow is 1.442, just under a. The sealed pass ends on the iteration limit (residual 0.166); the pinned retry, decided at 0.948, stalls in the line search (0.051).
- M3 and M5 were not reached. M4: the ledger exact to 1e-15 relative in every converged cell.

What the grid shows beyond the two refuting points (measured; read by the main thread from the table):

- The sealed pass fails in 13 of the 36 cells, and in every one of them the flow over the step exceeds the film (films of 2.84 g and 10 g at 0.05 and 0.1 s, one of 72.7 g at 0.1 s) although the arrivals cover it by far (0.62 to 0.88 kg/s arriving against a flow of 0.38 to 1.45). It converges in every cell where the film alone covers the step's flow, and in the three cells of 72.7 g at 0.05 s, where the flow over the step (76 to 96 g) is a little over the film. So the derived claim "sealed is consistent exactly where q_m <= a" does not describe what the Newton finds: a liquid drawn at the end state from a film much smaller than the step's throughput does not converge here. Why is not known; it was not traced.
- In those cells the pinned pass converges, as it does today, with a small mixed flow (0.07 to 0.19 kg/s, mostly gas) while 0.6 to 0.9 kg/s arrives: gas blown through a port whose vessel is filling. That is the present code's answer too.
- The derived claim "a pinned root above c wherever the sealed pass has none" failed once, at step 84, where the sealed answer sits on its edge (q near a).

Decision of the main thread: no third form from the desk. Two forms were derived and both failed on runs. The next step for this defect is a trace, not a law: why the sealed pass does not converge when the film is smaller than the step's flow (one cell of the grid, the Newton's iterates and the rows that stall). Its own package, after this batch.
## The sealed pass traced (2026-11-24, measured by thread `hold-trace`; the owner: "Trace the sealed pass first")

Four runs with a probe that forces the tank port's first pass to "oil marginal, nothing pinned" and traces each Newton iteration. The probes are `tools/drum-hold-replay/trace/sealed-trace-probe.diff` (`e992c6a46`); the report is `.claude/worktrees/solute-t2-ab78eb/tmp/sealed-trace/REPORT.md`. The code stands at `c74064529`.

What it corrects in this plan:

- "Bundled 941's tank is sealed" is wrong. On the rig the line is driven by about 100 Pa (a cushion term of -104 to +98 Pa, a head of 21 to 121 Pa, a loss of 22 to 125 Pa), and one step's arrivals move the cushion by as much. At a vanishing film the line asks for the whole availability: 0.7555 kg/s against 0.7558 in 941's own state at 0.1 s. The state sits on the edge between sealed and run out.
- The balance `film + (m_in - q) dt` misses a term: the cushion takes light oil within the step. In the failing cell (film 2.30 g, 0.05 s) the gas gains 2.1 g of the film and the tank cools from 335.7 K to between 328 and 332 K. With it the line's flow at a vanishing film, 0.745 kg/s, is over the 0.731 that leaves any oil: the sealed segment has no root there. The converging cell (film 69.7 g) ends at 20.83 g, 0.58 g under the balance, the gas's gain.

What the sealed pass does (measured): where the film stays well inside, 8 full Newton steps. In the failing cells the iterates walk to the oil's vanishing point (a film of 1e-5 down to 1e-307 kg, the port still drawing oil), every trial across it is refused ("A phase vanished inside a fixed-regime Newton trial", up to 22 backtracks), and the pass ends in a stall with its residual in the tank's equilibrium and energy rows. The step bound on a nonnegative amount shortens the steps on the way and is not what ends the pass. The port's stream does not flip to gas; the tank's layout carries its oil slot.

So these cells are run-out cells and the pinned segment is the right one for them. Both forms of this plan rested on the opposite.

Found on the way, not yet traced (the follow-up run of the same diagnosis): on the unchanged code the failing cell holds although its pinned passes converge when they are reached. Its first pass, pinned, ends after one iteration by an exit the probes did not cover; the next pass starts from a tank seed without gas (60.6 g of liquid at 268.5 K and 80.6 kPa, the nitrogen cushion among it), decides sealed and runs out of iterations. With the first pass forced sealed, the later pinned passes converge: the port passes the whole film (2.302 g) and 1.337 g of gas, and the tank's oil goes from 2.30 to 34.8 g.

## The pinned pass's exit and the gasless seed (2026-11-24, measured by the thread, one run; probes `fb01b2ef8`)

On the unchanged code (`c74064529`), the failing cell (film 2.30 g, 0.05 s):

1. The first pass is pinned (oil at its holdup, gas for the rest). It starts from the law flow the liquid line carried, 0.3775 kg/s, on a stream that is now gas (1.27 kg/m3, cap 0.249 kg/s): the line's row reads a loss of 11,604 Pa against 33 Pa of driving pressure. The start norm is 3.64.
2. The first Newton step is taken whole and accepted although the norm rises to 8.35. It moves the cushion into the tank's liquid slot: gas 24.31 g to 1.15 g, oil 52.3 g, 286.4 K, 68.3 kPa, the port reversed at -0.225 kg/s. Two refused iterations later the pass ends on "Singular Newton Jacobian", at oil 60.61 g, gas 1.9e-309 kg, 268.52 K and 80.59 kPa.
3. No recovery gives anything, and `PhaseActiveSet.foldedIterate` folds that iterate: a rigid vessel's gas is judged by volume, 1.9e-309 kg is under the vanishing share, the gas goes. The seed is liquid only, 60.61 g at 268.52 K and 80.6 kPa: 1.38e-4 m3 in a 0.0235 m3 tank, the cushion's nitrogen in the liquid, its mass off the ledger. Nothing checks that the iterate is a state the tank can hold.
4. The second pass is sealed by construction (a seed without gas has no phase to take the rest) and ends on the iteration limit. The step holds.

941's own state at 0.1 s takes the same exit and the same gasless seed (90.4 g, 319 K, 61 kPa); its second pass stalls; then the rigid-vessel flash recovery restores the tank and a third, pinned pass converges (q 0.031 kg/s, oil 2.84 to 72.7 g, 101,424 to 100,918 Pa). Its 20 s interval completes on `c74064529`: 10 steps accepted, 5 rejected.

What that changes:

- Bundled 941's hold is not reproduced on the rig at `c74064529`. The "4.62 s of 20 s" of fix 5's report was measured at `268cfe45b`, before fix 4. Candidate, not run: fix 4's rule lets the third, pinned pass be solved from a new start where its key had been a cycle. Whether seed 941 is clean is the final lane's to show.
- The defect left is the one of the failing cell: a pass whose stream changed kind starts from the old stream's law flow, its first step empties a rigid tank's cushion, and the fold of that failed iterate makes a seed the tank cannot hold. Open: whether the start alone sends the pass away (the split run), which rule accepted the step, and why the flash recovery does not fire there.

## The split run and the three reads (2026-11-24, thread `hold-trace`; probes `e39526d25`)

Measured, one run, on the unchanged code (`c74064529`), the failing cell (film 2.30 g, 0.05 s). The first pass's port flow was started at the root of its own hydraulic row under the decided segment (oil pinned, gas for the rest), the other unknowns at the start states; nothing else changed.

| | Unchanged start | Start at the row's root |
|---|---|---|
| Start flow | 0.377502 kg/s (the liquid's) | 0.050742 kg/s (drive 32.73 Pa = loss 32.73 Pa, stream 11.0 kg/m3) |
| First iteration | full step accepted, the cushion moved into the liquid slot | full step meets "Liquid root absent", taken at half |
| First pass | "Singular Newton Jacobian" after 3 iterations | converges in 15 iterations, end norm 7.5e-12 |
| Step | holds after the second pass | accepted on the first pass, no recovery |

The answer: the port carries 0.072764 kg/s (cap 0.261): the whole film, 2.3016 g of oil, and 1.3366 g of gas in 0.05 s. The tank goes from 2.30 g to 34.83 g of oil, 24.31 g to 24.51 g of gas, 335.75 K to 330.91 K; the ledger closes at 59.339 g. The cushion's lowest point within the pass is 14.4 g. So the first pass's failure comes from its start flow alone.

Not read: the end state's fluid volume is 0.022434 m3 in the 0.0235 m3 tank at exactly 101,325 Pa.

Read from the code:

- The step that was accepted with the norm rising from 3.64 to 8.35: `SparseNewton.solve` (lines 284 to 312) tests norm descent first, then the natural merit: the correction the candidate would need, under the Jacobian the step was solved with, smaller than the step taken. That test accepted it. It runs at every iteration and backtrack, and it exists so that an almost exact hydraulic row does not force tiny steps. Across a change of phase regime the old Jacobian reads the new residual as small.
- The flash recovery (`PhaseActiveSet.flashes`) fires only for a rigid vessel whose seed holds no gas and whose iterate fell below the seed's pressure. The first pass's seed holds the cushion; the second pass's seed is the folded iterate at 80.6 kPa and its iterate ends at the void's 101.3 kPa, not below. 941's own state ends its second pass at 2.2 Pa, so it fires there.
- The fold (`PhaseActiveSet.foldedIterate`, one caller, the failed-pass branch of `solvePasses`) returns the failed iterate's states at every node with the first changed node folded. `folded` judges a rigid vessel's gas by its volume share (under 1e-9: a trace). It does not check the folded state's volume against the vessel's, the iterate's residual, its distance from the seed, or whether the folded phase is content the vessel held at the step's input. The refutation record (D39 B) acts on proposed phases only and does not touch this path.

## The form proposed: a pass starts each flow in the stream its segment draws

Expected: a start value is a guess, and it does not change the answer. It should be a flow the connection could carry in the stream the pass has decided for it.

What the code does (read, `StepEquations` constructor, `StartSeeds.startPoint`): the start flows are the carried point's law flows, or each connection's law on its ends' plain port streams. The segments are decided from those flows afterwards (`startSegments`), and the flows are kept. Where the decision changes a port's stream (here from oil to oil at its holdup plus gas), the flow stays the old stream's: 7.4 times the new stream's law flow in the failing cell.

Form A (proposed): in `startSegments`' rounds, a connection whose leaving end's decided segment pins other phases than the stream its start flow was solved in takes the root of its own hydraulic row under the decided segment, on the start states, as its start flow; the segments are then decided again from the restated flows until they stand (the existing three rounds). The carried point records each end's pinned phases, so a line that stays in its segment keeps its carried flow to the bit. A mover's flow and a closed connection's are not restated.

- Why it stands: under a pinned segment the stream at the holdup `c` is the liquid alone, so where the liquid's law flow is above `c` the pinned row's root is above `c` too, and the decision made on the restated flow is the same. Where it is below `c`, the restated flow says so and the next round decides the plain stream.
- Measured on the failing cell by the split run (the table above). Not measured: 941's own state at 0.1 s, the other cells of the grid, `SegmentBandTest`'s settle; they are the build's first measurements.
- Results: a pass whose start decision changes a segment starts elsewhere; its root is the same within the tolerance, its iteration and pass counts move. Passes that keep their segments are untouched.

Not proposed:

- A change of the line search's natural merit. It is a general rule of every solve; the regime jump it accepted came from the start.
- A check in the fold (volume against the vessel, or no fold of content the vessel held at the input). After form A the measured cell does not reach the fold. If a cell of the build's measurements still does, it comes back with its numbers.

## Form A measured: parked (2026-11-24, thread `hold-trace`, working tree only)

The owner approved the build. Measured before any commit, one run of the scratch class and one traced run:

| Measurement | Result |
|---|---|
| M1, the failing cell (2.30 g, 0.05 s) | as predicted: start 0.377502 to 0.050742 kg/s, first pass converges in 15 iterations, q 0.072764, oil 34.826 g, gas 24.514 g, no recovery |
| M2, 941's state (0.1 s, then 20 s) | the first pass, from a restated 0.0546, ends on the iteration limit; the fold removes the 2.84 g film, not the cushion; a later pinned pass converges at q 0.03095 (the answer of `c74064529`); the interval completes, 10 accepted and 5 rejected, as before |
| M3, the 36-cell grid | 32 accepted, 4 hold |
| M4, `SegmentBandTest` | 3 of 3 |
| M5, the ledger | within 5e-15 relative in every converged cell |

No pass used a second round, no exclusion was met, no decision cycled.

The 4 cells that hold:

- Films of 2.84 g at 0.1 s, all three feeds. The pinned first pass starts at the restated 0.03096 kg/s (above c = 0.023). Traced on the 1.7917 MPa cell: iteration 0's full step is accepted by plain norm descent (7.20 to 6.37) and takes the cushion from 24.31 g to 1.1e-9 kg of gas, with 100.3 g in the liquid slot at 266.1 K and the port reversed. The next trials are refused ("A phase vanished inside a fixed-regime Newton trial"), the line search stalls, the fold removes the cushion and the sealed pass ends on its iteration limit. At 0.05 s the same full step meets "Liquid root absent" and is halved, which keeps the Newton on the gas side.
- 1.3325 MPa, 72.7 g, 0.05 s: "Phase/device active-set cycle": a pinned pass and a sealed pass both converge and decide each other.

The same 4 cells on `c74064529` (measured afterwards, one run of the 4 cells; the plan had named form H's table as the stored baseline, which was measured with H built: the main thread's error): all 4 hold there too, the same way. The three 0.1 s cells stall in the pinned first pass from 0.3775 kg/s with the cushion in the liquid slot (gas 1e-12 to 4e-266 kg), the fold removes the cushion, the sealed pass stalls, and the flash recovery does not run; the fourth cycles between a pinned pass converged at 1.3609 kg/s and a sealed one at 1.5278. So M3 holds by the rule as written: form A turns no accepted cell into a hold.

More of the traced step (measured): the start norm is the tank's energy row (7.20; the mass row 0.159, the hydraulic rows at round-off). No amount variable falls in the step, so the `.99` rule of `maximumStep` sets no bound. The gas leaves through the vapour slot's log-ratio variables (two go from about -0.8 and 1.1 to about -31), which that rule does not bound; the liquid slot's amounts grow about 25 times.

Read: the rig's tank is a closed bag, not rigid. A tank becomes rigid once its wall has been taut (`ConservativeTransport`, line 710); slack, it stands at the ambient 101,325 Pa with its contents' own volume, which is why the failing cell's end state has 0.022434 m3 at exactly that pressure. In 941's 20 s interval the first 1 s substep also folds the cushion away (28.99 g at the input) and the flash recovery restores a gas, on `c74064529` and with form A alike.

Decision of the main thread: form A is not committed. It removes one of two causes (a liquid's flow started on a gas stream) on one synthetic cell; the other (a first Newton step that empties a cushion when a step's arrivals are many times the film) is untouched by it, and no campaign seed is tied to either. The build is kept as `tools/drum-hold-replay/trace/pass-start-stream.diff` with its finding on `claude/hold-trace-c236d8`, to be taken up if a held seed traces to that start. The code stays at `c74064529`.

Candidate, not designed: the step bound extended to the slot amounts the ratio variables carry (a held phase amount loses at most the share an amount variable may lose in one step). It may cover the failing cell as well, which is why form A waits although its five measurements hold. It changes every node's Newton path, so it is designed against the seeds the final lane leaves held, not against the rig alone.

What the rig has shown in all: bundled 941's hold is not reproduced at `c74064529`; three forms designed on the rig's cells (5b, H, A) were refuted or parked; the cells that still hold are synthetic. The next evidence is the final lane's list of seeds that still hold.
