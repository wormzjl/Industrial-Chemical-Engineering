# Trace floor

**Status:** Merged into `main` 2026-11-30 as 0.38.2, `ff34cb81a`, not pushed (branch `claude/trace-floor-0382`).

Three gaps between the solver's trace rules, found by the trace of the holds that 0.38.1 leaves
(`../2026-11-30-hold-trace-0380/REMAINING_HOLDS_REVIEW.md`, on branch `claude/hold-trace-0380-ed35dd`):

1. a trace's balance row is scaled by the trace itself in a liquid-full vessel (bundled seed 241);
2. the transport reconstruction refuses a rounding negative of a zero (coking seed 441);
3. the trace flush removes fluid components only, never solids.

## Documents

- [TRACE_FLOOR_REVIEW.md](TRACE_FLOOR_REVIEW.md): the build, the test runs, the final lane and the release.
- [BUNDLED_241_CRAWL_REVIEW.md](BUNDLED_241_CRAWL_REVIEW.md): the trace of bundled 241's wall-deadline hold on 0.38.2, why the
  1e-10 floor is short, a candidate floor run on the seed, and the proposal.
- [TRACE_FLOOR_PLAN.md](TRACE_FLOOR_PLAN.md): the truncation that exists, the three gaps with their numbers, what is
  left out and why, the build by work package, the decisions for the owner.

## Code areas

`science/fluid/solver/PhaseLayout.java` (the balance rows' scale), `science/fluid/network/ConservativeTransport.java`
(the reconstruction's zero), `science/fluid/network/PassiveIntervalSolver.java` (`flushTraces`).

## History

- 2026-11-30: the plan, on branch `claude/desalter-systems-review-e0b4ff`. Owner: "I'm seeing a lot of trace values,
  shouldn't they been dealt with truncation?", then "Plan it". Code read on `main` `014f97ad3` (0.38.1); the rules
  checked on the traced numbers of bundled 241 and coking 441. No test run (documents only).
- 2026-11-30, the build (owner: "Approve and build"; all three rules, gap 2 at 1e-24, version 0.38.2 proposed): WP2 `304e72bdd` (the rounding zero; ReconstructionRoundingZeroTest 4 of 4; selected run 2,625 tests, 0 failed), WP3 `f3efd7031` (the flush covers solids, and a node holding a solid trace is not at rest; TraceFlushSolidsTest 2 of 2; selected run 2,774 tests, the one failure the new test's first form), WP1 `b0541656e` (the balance-row floor; TraceBalanceScaleTest 2 of 2; selected run 2,650 tests, the two failures the new test's first form; one printed line moved at 2.6e-15). Merge preparation: CHANGELOG, code guide `fluid-solver.md` and `fluid-interval.md`; FORMATS, tutorial and translations unchanged.
- 2026-11-30, the final lane on 9876fb827: tests 2,892 of 2,892, chain-100 exact, GameTests 141 of 141, campaign exit 0 and refused 0; cold 13 of 18 clean, bundled 11 of 14, coking 28 of 36; against the third lane of 0.38.1 only the targets moved: bundled 241 past tick 3,224 (wall deadline at 3,424), coking 441 clean to its end. Review: TRACE_FLOOR_REVIEW.md.
- 2026-11-30, release 0.38.2: [Unreleased] under [0.38.2], mod_version 0.38.2 (main still 014f97ad3).
- 2026-11-30, bundled 241 replayed once alone (one thread, head adc8887e6, no probe): it holds on the wall deadline at tick 3,424 on island 26 (committed 3,324), as in the lane. Not a stop; not traced.
- 2026-11-30, bundled 241's hold at 3,424 traced (owner: "dig deeper"; main thread, scratch worktree, the seed alone): the same row, tank n2's trace water, still fails, at 1e-9 to 2e-6 of the floored scale. Rounding-level flow in the dead-end pipe between two liquid-full tanks carries the other tank's water in, and the row cannot be met finer than 2.8e-6 of the node. The plan's check of 1e-10 read the trace's share of the node as its amount in mol (the main thread's error). A floor of 1e-5, run on the seed in the scratch worktree: clean to the end, 1,281 Newton iterations against 16,192. Nothing built. BUNDLED_241_CRAWL_REVIEW.md.
- 2026-11-30, the balance row's floor at 1e-5 of the node (owner: "Approve A, build"; 4b8d543ff, PhaseLayout.BALANCE_RESOLUTION): selected run 2,609 tests, 0 failed; printed lines moved at rounding level in 4 classes (largest 1.4e-11 relative); bundled 241 alone, one thread: holds=0, end 13,397, 471 step attempts (451 accepted), 1,281 Newton iterations; island 26 ends FULL.
- 2026-11-30, merge a485ddcd0 of the main thread's two commits on BUNDLED_241_CRAWL_REVIEW.md (the one-sided flow difference checked on cold 101 and 803).
- 2026-11-30, merged into `main` as 0.38.2 (`ff34cb81a`; owner: "Merge into main"), together with batch 2026-11-30-flow-difference-side. The merged tree is the branch's tree, so no test ran on it. The final lane is the one on `9876fb827`; the 1e-5 floor (`4b8d543ff`) merged on its selected run (2,609 tests) and bundled 241's run alone, without a lane (the owner's decision). Merge preparation: CHANGELOG [0.38.2], mod_version 0.38.2, code guide `fluid-solver.md` and `fluid-interval.md`; translations, tutorial and FORMATS unchanged; nothing of the batch is left in `src/main` for measurement (the probes are `tools/drum-hold-replay/trace/`).

## Open

- Bundled 241: closed by the 1e-5 floor (alone: clean to its end, 13,397). Not seen in a lane.
- Under that floor island 26 steps every interval instead of replaying: a rounding-level flow keeps delivering a trace that the flush removes each interval. The cause, a flow the solver cannot tell from zero, is a package of its own with the pipe law near zero flow.
- NetworkReduction.flushable reads solid traces (built beside the plan): open to the owner's veto.
- The pipe law near zero flow (cold 101, 803): built as its own batch, [../2026-11-30-flow-difference-side/](../2026-11-30-flow-difference-side/README.md) (the flow column differenced on the flow's own side).
- The other holds of REMAINING_HOLDS_REVIEW.md.
- The push of `main`: the owner's.
- No lane has run on the 1e-5 floor: chain-100, the GameTests and the watch seeds other than bundled 241 are not known on it.
