# A liquid's arrivals in a port's segment decision: plan (fix 5b)

Batch `2026-11-24-junction-trace-slope`. The owner, 2026-11-24: "Design 5b first". Written by the main thread from the code at `c74064529` (`PhaseDraw`, `StepEquations.decideSegments`) and the numbers thread `hold-trace` measured on fix 5's rig.

**Status: refuted, 2026-11-24. The law below was built by the thread and does not hold; it is not committed to the code. See "Refuted" at the end. The sections between are the plan as written.**

## Expected behaviour

A tank with a bottom liquid port, fed 0.727 kg/s of crude and drained by a line to a void, holds a film of oil under a cushion of air. The oil seals the port. The cushion's pressure settles where the line carries what is fed; the film's size is whatever it was, and it does not depend on the solver's step.

A liquid runs out at a port within a step only when the port asks for more than the vessel held at the step's start plus what arrives of it within the step: `q dt > m_start + m_in dt`. That is the liquid's mass balance over the step, nothing else.

## What the code does (measured by the thread, read by the main thread)

- `PhaseDraw.Segment.decide` pins a phase (draws it at its capacity, on the start state) where the port's flow exceeds `c = m_start / (N dt)`, the start holdup alone. Whatever arrives within the step is not counted.
- A pass-through tank pinned at `c` gives out its whole film each step and keeps the step's arrivals: its steady film is `F dt` (2.838 g at 3.9 ms against flow x step 2.841 g), so `c = F`. The steady state of the rule sits on the rule's own threshold, at every step size. That is why seed 941 cycled, and fix 5's band only spans the cap's part of it.
- At a larger step the film is far too small: at 0.1 s `c = 0.028 kg/s` against 0.727 kg/s. The oil is pinned, the gas is the marginal phase of a bottom port, and the pass has no root that passes the 0.729 kg/s of oil arriving. First steps from the settled state drain 0.365, 0.185, 0.094 and 0.048 kg/s at 7.8, 15.6, 31.3 and 62.5 ms: 2.84 g over the step each time.
- No pass returns the port to "oil marginal" while `q > c`. A 20 s interval reaches 4.62 s in 1,024 attempts.
- The gas already has the matching rule (W3b stage A group 5): a gas the seed holds is pinned only where the liquid entering within the step fills the vapour space (`displaced`), not where the flow exceeds its holdup.

## The law

For the two liquids, at every phase-port end but an OVERFLOW end, the decision compares the flow with the phase's availability

`a = c + m_in / N`, `m_in` = the phase's mass arriving at the vessel per second within the step,

in place of `c`. `m_in` is estimated as `displaced` estimates the liquid volume: for every connection flowing into the vessel, the oil and the water its donor's end sends at the decision's flows (the donor's start state, under the first decision's segment), plus the vessel's scheduled injections flashed at its start temperature and pressure. `N` is the vessel's drawing ends, as in `c`.

What stays as it is:

- A pinned phase is still drawn at `c`, on the start state, and the next phase takes `q - c`. In a step where a liquid does run out, the step's arrivals stay in the vessel for the next step, as today.
- With no arrivals `a = c` to the bit: a tank that only drains decides as before.
- The gas keeps `displaced`. An OVERFLOW end keeps its band above the nozzle: arrivals raise the level through the end state only.
- A phase the start does not hold (`c = 0`) is still skipped.
- Fix 5's band applies about `a`.

Checked on 941's numbers (by hand):

| Step | c | m_in | a | q | Old rule | New rule |
|---|---|---|---|---|---|---|
| 3.9 ms, settled | 0.7273 | 0.729 | 1.456 | 0.7244 to 0.7281 | on the threshold: the cycle | oil marginal |
| 7.8 ms, first | 0.365 | 0.729 | 1.094 | 0.727 | pinned, drains 0.365 | oil marginal; film 2.84 g + (0.729 - 0.727) x 7.8 ms |
| 0.1 s | 0.0284 | 0.729 | 0.757 | 0.727 | pinned, gas marginal, no root | oil marginal |
| 0.1 s, a line asking 0.80 | 0.0284 | 0.729 | 0.757 | 0.80 | pinned | pinned: the oil does run out |

## Why this form

- Forced by the mass balance; no new constant. It mirrors the gas's rule and removes the dependence of a pass-through film on the step.
- Not taken: drawing the arrivals too in a pinned step (`c + m_in`, the exact stream of a liquid that runs out). The pinned stream is drawn at the start state's composition, and a vessel whose film is gone holds no such stream; the arrivals' own stream would be a third kind of draw. A larger change of the segment model, for a step that today behaves the same.
- The estimate decides only. A pass that converges is decided again from its own flows, and a liquid the seed no longer holds is pinned by the existing rule.

## Pitfalls and failure modes

- An arrival that is liquid in its donor and flashes in the vessel (hot oil into a vacuum) is counted as liquid: the port is left "oil marginal" where the oil runs out. The pass then ends without oil or fails; the seed rule pins it at the next decision. Watch the campaign for a new class here.
- A decision now reads the other connections' flows, so a change of an inflow can move a segment: pass counts may move.
- Results will move where a vessel both receives and loses a liquid within a step and holds less than `q N dt` of it: pass-through films, small boots, a drum drained faster than its holdup over a long step. Each moved reference is reported with its old and new value; none is refreshed without the main thread.
- Between pinned and marginal the oil drawn jumps by `m_in` at `q = a` (a pinned step keeps its arrivals). Fix 5's band and the pass-key rule bound a cycle there; a hold in that class is reported, not patched.

## The build (code level)

1. `StepEquations`: keep `drawingEnds(graph, null)` as a field beside `capacities`. Split `liquidVolumeFlow` into the oil and water mass flows a donor's end sends (`liquidMassFlows`, kg/s by phase id) and their volume, the volume's arithmetic unchanged to the bit.
2. `decideSegments(flows, bands, standing)`: after the first decision, return it where no segment pins a phase. Else build `arriving[node][phase]` (OIL, AQUEOUS) in the loop that builds `gained`, add the injections' phase masses (`arrived`), build `displaced` only where a segment pins the gas (else null, as today), and decide again.
3. `decideSegments(flows, displaced, bands, standing, arriving)`: per end, `available = capacity`, or for a non-OVERFLOW end with arrivals a copy with `available[phase] = capacity[phase] + arriving[node][phase] / ends[node]` for the two liquids where the capacity is finite and above 0. For BOOT_HC the weir's scaling stays on `capacity`.
4. `PhaseDraw.Segment.decide` and `mixed` take `available` (null: the capacity): `beyond(remaining, available[phase], ...)`; `remaining -= capacity[phase]` and the stored `capacity` unchanged; `mixed` tests and orders the two liquids on `available`.
5. `PhaseDraw`'s class comment, "Capacity and the priority stream", and `capacities`' comment state the rule.

Tests, `SegmentArrivalsTest`:

- the table above on `Segment.decide` (four rows, and the first three with `m_in = 0` giving the old answer);
- fix 5's rig: one 0.1 s step from the settled state converges with the oil marginal; a 20 s interval completes; the ledger exact to 1e-12; the film at 20 s from two runs with different largest steps printed side by side (expected equal within the Newton tolerance of the flows; reported, not tuned);
- a tank fed 0.2 kg/s whose line asks for more: the interval completes, the ledger exact, the steps that pin the oil counted and printed.

One selection run at the end (`node tools/merge-lane/affected.mjs select` after `testClasses`); no seed replay; a pinned reference that fails stops the build and comes back with its numbers.

Done: one commit, the test class, the moved results listed with old and new values, and what was not met.

## Refuted (2026-11-24, measured by thread `hold-trace` on the build of this plan)

The plan changed the threshold and left the pinned draw at `c`. Its hand check covered the decision only, not the flow the pinned segment itself gives. The pinned segment draws `c` of oil and gas for the rest; a gas is light, so the line's mass flow falls to little more than `c`. Where the line asks for more than `a` with the oil marginal, the pinned segment then answers with less than `a`, and neither segment is consistent.

| Case | c | m_in | a | Oil marginal | Oil pinned | Result |
|---|---|---|---|---|---|---|
| Fix 5's rig, 3.9 ms, step 12 | 0.303 | 0.727 | 1.030 | q = 1.600, over a | q = 0.519, 0.315, 0.215, under a | cycles to a line-search stall; the settle that passed at `c74064529` holds |
| Feed at 2.555 MPa, film 0.0727 kg, 0.1 s | 0.697 | 0.882 | 1.579 | start 1.448, the line asks 1.9 | not reached | no root, Newton iteration limit; no recovery, since `drainedSeeds` acts on pinned phases only |

- Physically, in the first case the film and the arrivals (5.7 g) are less than the line asks over the step (6.25 g): the oil runs out late in the step and gas follows.
- The plan's pitfall said fix 5's band and fix 4's rule bound the jump at `q = a`. Wrong: the band is 0.5 %, the jump 1.6 against 0.3 kg/s.
- The old rule (threshold `c`, draw `c`) is consistent in that case (pinned q of 0.3 to 0.5 over `c`), and inconsistent in 941's.

What follows (derived, not built): the two answers are one complementarity. Either the vessel ends the step holding the liquid and the port draws no gas, or it ends without it and the port draws all of it, the holdup and the arrivals, with gas for the rest. A pinned draw of `a = c + m_in / N`, its arriving part read from the pass's own inflows, is continuous with the marginal draw at `q = a`, so one of the two segments always has a root. The option rejected under "Why this form" is the law. It needs the arriving streams as a third kind of draw and new entries in the step's sparsity (a port's stream then depends on the vessel's other connections): a package of its own, to be designed. Not taken: the arriving part frozen at the decision's estimate (no root where the converged inflow is lower), and a band between `c` and `a` with a recovery rule (the film follows the step again).

Decision of the main thread: fix 5b leaves this batch. Fix 5 stands; bundled 941 stays held. The threshold-only build is kept as a diff in `tools/drum-hold-replay/trace/` on `claude/hold-trace-c236d8`.
