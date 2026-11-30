# Trace floor

**Status:** Released 2026-11-30 as 0.38.2 on branch `claude/trace-floor-0382` (commit "Release 0.38.2"); not merged into `main` (`014f97ad3`) and not pushed.

Three gaps between the solver's trace rules, found by the trace of the holds that 0.38.1 leaves
(`../2026-11-30-hold-trace-0380/REMAINING_HOLDS_REVIEW.md`, on branch `claude/hold-trace-0380-ed35dd`):

1. a trace's balance row is scaled by the trace itself in a liquid-full vessel (bundled seed 241);
2. the transport reconstruction refuses a rounding negative of a zero (coking seed 441);
3. the trace flush removes fluid components only, never solids.

## Documents

- [TRACE_FLOOR_REVIEW.md](TRACE_FLOOR_REVIEW.md): the build, the test runs, the final lane and the release.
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

## Open

- Bundled 241 holds later, on the wall deadline at tick 3,424 on island 26, in the lane and alone on one thread: a budget-class hold, not traced.
- NetworkReduction.flushable reads solid traces (built beside the plan): open to the owner's veto.
- The pipe law near zero flow (cold 101, 803): its own package, after one more traced run of each seed.
- The other holds of REMAINING_HOLDS_REVIEW.md.
- The version (0.38.2 proposed), the merge into main and the push: the owner's.
