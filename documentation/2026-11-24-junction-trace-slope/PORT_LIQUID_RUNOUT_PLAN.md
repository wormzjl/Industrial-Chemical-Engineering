# A liquid that runs out at a port within a step: plan

Batch `2026-11-24-junction-trace-slope`. The owner, 2026-11-24: "Design the package first". It follows the refuted fix 5b (`SEGMENT_ARRIVALS_PLAN.md`, "Refuted"). Written by the main thread from the code at `c74064529` (`PhaseDraw`, `StepEquations.decideSegments`, `drawn`, `capLimit`, `buildSparsity`) and the thread's measurements on fix 5's rig. Nothing is built. Labels: measured (the thread's runs), read, derived (not run).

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
