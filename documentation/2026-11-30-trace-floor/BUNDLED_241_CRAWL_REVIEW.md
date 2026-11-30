# Bundled 241: the wall-deadline hold at tick 3,424 on 0.38.2

2026-11-30, main thread, on `6e3acff2c` (0.38.2, branch `claude/trace-floor-0382`). Owner: "dig deeper". One traced run
of the seed and three runs of a candidate, all of bundled seed 241 alone on one thread, in a scratch worktree. Nothing is
built. Figures are labelled measured (a run's output), read (the code) or computed (from those).

## Summary

**Expected.** Island 26 after tick 3,224: a crude generator feeds 57.96 kg/s through a junction to a void. Two
liquid-full tanks (n2: oil; n3: oil over 291 mol of free water) hang on a side junction, joined by a 20 mm pipe (p4).
Both tanks are at the same pressure and height, so p4 carries nothing, the water stays in n3, and the island repeats
one state. The solver takes three 8 s steps per interval and then replays the interval.

**What the code did.**

1. A liquid-full tank's mass is pinned by its volume. What the solver leaves undetermined in it (rounding, and the
   Newton tolerance on its pressure) appears as a flow in p4: 2.4e-13 kg/s per Newton iteration at an 8 s step (measured;
   1.9e-12 kg, 17 units in the last place of the tank's 858 kg).
2. The transport takes a pipe's contents from its upstream end. Whenever that flow points from n3 to n2 it carries n3's
   bulk water, 0.34 mol/kg (computed from the state), into a tank that holds none: 2.7e-11 mol after the first step
   past tick 3,224 (measured).
3. Tank n2's water row must then be met to 1e-9 of its scale. One iteration's move of the flow shifts the row by 1.63e-6
   of the 0.38.2 scale (measured: the central difference along the Newton step is 2.55e-6 where the Jacobian says 9.26e-7).
   The Jacobian cannot couple the two: a flow column is a forward difference of 1e-6 kg/s (read), which crosses zero
   flow here, and gives 3.03 where the slope on the flow's own side is 6.8e6 (measured, computed).
4. So the row is met only by chance: when the start point already passes (no iteration, no noise), or when the flow
   happens to point from n2 to n3. In interval 3,324 to 3,424 the solver made 861 step attempts (581 accepted, 280
   refused), 14,750 Newton iterations and 22,163 backtracks, most steps at 1.5e-5 to 1.2e-4 s; 542 of the 581 accepted
   steps had the flow pointing into n2. All 20 dumped failures name the same row, `node2.balance[c20]`, at residuals
   1.1e-9 to 1.9e-6 (288 refused solves, median 2.7e-8).
5. The interval does end: with the wall budget lifted to 60 s the seed runs clean to its end (13,397) and the island
   certifies steady from tick 3,824. The hold at 3,424 is this crawl meeting the 3 s budget.

**The plan's error (mine).** The plan checked the 1e-10 floor on the traced numbers with the trace's amount read as
6.6e-15 mol. That figure is the amount over the node's total; the amount is 2.7e-11 mol. The floored row at the first
attempt is 1.4e-2 x 2.7e-11 / 4.0e-7 = 9.3e-7 (measured: 9.26e-7), 900 times the tolerance, not 2.3e-10. The floor
moved the row from 1e-2 to 1e-6 and turned an equation hold into a slow interval.

**What the floor must be.** The residuals do not depend on the step size over 4.5 decades (8 s to 2.4e-4 s, measured):
the noise is in the amount moved, not in the flow. Its worst measured size is 25 units in the last place of the tank's
total per unit of the donor's fraction, 2.8e-15 of the node. A row passes 1e-9 only if its scale is at least 2.8e-6 of
the node. Rounded up: 1e-5.

**Candidate, run in the scratch worktree (one constant, 1e-10 to 1e-5).** The seed runs clean to its end with the plain
3 s budget: 471 step attempts and 1,281 Newton iterations for the whole seed, against 1,060 and 16,192 on 0.38.2 with
the budget lifted. Island 26 then takes 3 steps with no Newton iteration per interval.

**What the candidate leaves.** Island 26 does not certify steady under it. The frozen flows of the last iterated solve
(p4 at -2.9e-13 kg/s) add 1.9e-12 mol of water to n2 per 8 s step, and pass 1e-22 mol on to the junctions; the 1e-24
flush removes that every interval, and an interval that flushed is not certified (measured: the refusal "the interval
flushed a trace component", 100 times). On 0.38.2 the island certified because its frozen flow happened to point the
other way. A floor in the certificate's own tests (tried) changes nothing: they are not what refuses.

**Proposal, for the owner.**

- A (recommended): the balance row's floor at 1e-5 of the node, with the derivation above in the code; the test's
  numbers follow. It clears this hold. The island steps three solves per interval instead of replaying.
- B: A, and the cause removed in a package of its own: a flow the solver cannot tell from zero carries nothing. It is
  the same subject as the pipe law near zero flow (cold 101, 803), whose Jacobian has the same forward difference
  across zero. It needs a design and the traced runs of those two seeds first.
- Not proposed: a larger flush fraction (the trace keeps arriving, so it would flush at every step); a floor in the
  certificate (does not certify the island).

## Findings

| # | Finding | Kind | Value |
|---|---|---|---|
| 1 | Failing row, every dumped failure (20 of 20) | measured | `node2(RESERVOIR).balance[c20]` |
| 2 | Row scale on 0.38.2 | measured | entry 1.0e10 per unit of n/N: 1e-10 of the node, 4.0e-7 mol |
| 3 | Water in n2 after the first step past 3,224 | measured | 6.8e-15 of the node, 2.7e-11 mol |
| 4 | Water in n2 before, through the fill (interval 3,124 to 3,224) | measured | 0 in all 39 accepted steps; p4 flows from n2 to n3, 2.85 kg/s falling to 6.6e-11 |
| 5 | Newton correction of p4's flow, first failed solve (8 s) | measured | 2.39e-13 kg/s at a flow of -4.45e-13 |
| 6 | Row's change along that step | measured | Jacobian 9.26e-7, central difference 2.55e-6, the same at 1e-2 to 1e-4 of the step |
| 7 | Jacobian entry of the row in p4's flow | measured | 3.03 |
| 8 | Slope on the flow's own side: 8 s x 0.34 mol/kg / 4.0e-7 mol | computed | 6.8e6; times 2.39e-13 gives 1.63e-6, the gap of row 6 |
| 9 | Flow column's difference | read | forward, 1e-6 x max(floor, flow) (`StepEquations.differentiate`, `differenceScale`) |
| 10 | Refused solves in the two intervals from 3,224 | measured | 288; residual 1.1e-9 to 1.9e-6, median 2.7e-8; tolerance 1e-9 |
| 11 | Residual against step size | measured | 9.3e-7 at 8 s, 1.6e-6 at 0.25 s, 1.3e-6 at 0.016 s, 4.5e-7 at 0.002 s: no trend |
| 12 | Interval 3,224 to 3,324 | measured | 19 attempts, 11 accepted, 254 iterations |
| 13 | Interval 3,324 to 3,424 | measured | 861 attempts, 581 accepted, 14,750 iterations, 22,163 backtracks, 4,546 Jacobians |
| 14 | Accepted steps of that interval with p4 pointing into n2 | measured | 542 of 581; the last 7 (0.25 s to 8 s) with it pointing out |
| 15 | Water in n2 over that interval | measured | 3.3e-11 to 4.0e-10 mol |
| 16 | Intervals after it | measured | 3 solves, 0 iterations each; steady certificate at tick 3,824 |
| 17 | Candidate floor 1e-5, whole seed, plain budget | measured | clean to 13,397; 471 attempts, 451 accepted, 1,281 iterations |
| 18 | Candidate: island 26's certificate | measured | refused 100 times, "the interval flushed a trace component" |
| 19 | Candidate: frozen p4 flow and n2's water per 8 s step | measured | -2.88e-13 kg/s; +1.95e-12 mol |
| 20 | Certificate tests that measure a component against its own inventory | read | `IslandCertificate.stationarity`, `drift`; a floor in both did not certify the island (measured) |

## Cold 101 and 803: the same difference across zero flow

Owner: "101/803?". Read from the stored traces of the 0.38.1 probe (`tmp/holds-locate/cold-101-trace.txt`,
`cold-803-trace.txt` in the thread's worktree); no run. Both seeds still hold on 0.38.2 and were not run on the 1e-5
floor; their failing rows are pipe laws, which the floor does not scale.

A flow column is a forward difference of 1e-6 kg/s (finding 9). In both seeds the failing pipe's flow is negative and
smaller than that, so the difference crosses zero flow, where the law has a kink:

| Seed | Pipe, flow at the failure | Measured | Computed |
|---|---|---|---|
| cold 101 | pipe0, -5.8190e-7 kg/s (the last three dumps) | Jacobian along the step -3.0567e-8, central difference -5.2529e-8: ratio 0.5819 | flow / step = 5.8190e-7 / 1e-6 = 0.5819: the entry is the near side's slope times the part of the step on that side; the far side adds nothing |
| cold 803 | pipe1, -4.1e-8 to -8.4e-7 kg/s (five dumps) | flow entries -6.87e7, -5.35e7, -3.20e7, -3.82e7, -1.12e7; the row is flat along the step (central 1.4e-11 to 3.4e-11 for steps of 1.8e-10 to 4.0e-10) | entry x 1e-6 / (flow + 1e-6) = 7.17e7, 6.91e7, 7.12e7, 7.22e7, 7.17e7: one far-side slope, 7.1e7, seen through a step that starts on the flat side |

So the Newton of cold 101 has 0.58 of the slope it needs (linear convergence, the iteration limit at every step size),
and the Newton of cold 803 has a slope of 7e7 where the row does not move with its flow (the line search stalls).
Bundled 241's water row (findings 7 and 8) is the same defect in a balance row.

Candidate rule: a flow column is differenced on the flow's own side, never across zero. It changes only a column
whose flow lies between -1e-6 kg/s and 0.

**The check (owner: "Run the check").** Scratch worktree `.claude/worktrees/zero-flow-scratch` on `e4db2774d` (0.38.2
with the 1e-5 floor), the cold harness, seeds 101 and 803 in one invocation on one thread, plain budget; outputs in the
main thread's `tmp/zero-flow-check/` (not tracked). Not built; the scratch worktree is removed.

| Run | Cold 101 | Cold 803 |
|---|---|---|
| As built (`e4db2774d`) | holds at tick 1,294, island 28, iteration limit at 3.0567e-8 | holds at tick 2,448, island 40, line search stalled at 0.1829 |
| With the rule | clean to its end, 13,292; both islands steady | clean to its end, 14,441; island 40 steady, replaying 8.417 kg/s |

The baseline is the 0.38.1 trace's hold to the last digit, so the 1e-5 floor does not move these seeds. With the rule the
two seeds together took 804 step attempts (424 accepted) and 12,946 Newton iterations to their ends.

The rule as run, four lines:

- `SparseNewton.Equations`: `default double differenceSide(int column,double value,double step){return step;}`, and the
  coloured sweep's `steps[column]` goes through it.
- `StepEquations`: the override returns `-step` for a flow column (`edgeOffset <= column < edgeOffset + pipes`) with
  `value < 0 && value + step > 0`, and the block sweep's edge loop takes its step through it. Both sweeps already divide
  by the signed step.

Not run: any other seed, any test class, a lane. Not looked at: a chord Jacobian kept across a flow's change of sign
(`linearisationHolds`).

## Runs

All in the scratch worktree `.claude/worktrees/crawl-241-scratch` on `6e3acff2c`, seed 241 alone, one thread, the bundled
harness; outputs in the main thread's `tmp/crawl-241/` (not tracked). The scratch worktree is removed.

1. The trace: `tools/drum-hold-replay/trace/hold-trace-0381-probe.diff` applied, extended by
   `tools/drum-hold-replay/trace/crawl-241-extend-probe.mjs` (a line per step attempt, the iteration lines of slow converged
   solves, the harness's wall budget from Gradle properties), armed on island 26 from tick 3,224, wall budget 60 s.
2. The candidate: `PhaseLayout.TRACE_RESOLUTION` at 1e-5, no trace, plain budget.
3. The candidate, traced from tick 3,124.
4. The candidate with a floor in the certificate's stationarity ratio, then also in its drift, then with the refusal
   printed: three runs, the same result each time.

No lane and no other seed was run. Time is not reported.
