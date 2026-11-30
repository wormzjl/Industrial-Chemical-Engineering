# Trace floor

**Status:** Planned, 2026-11-30. Nothing is built. The plan waits for the owner's approval of its three rules.

Three gaps between the solver's trace rules, found by the trace of the holds that 0.38.1 leaves
(`../2026-11-30-hold-trace-0380/REMAINING_HOLDS_REVIEW.md`, on branch `claude/hold-trace-0380-ed35dd`):

1. a trace's balance row is scaled by the trace itself in a liquid-full vessel (bundled seed 241);
2. the transport reconstruction refuses a rounding negative of a zero (coking seed 441);
3. the trace flush removes fluid components only, never solids.

## Documents

- [TRACE_FLOOR_PLAN.md](TRACE_FLOOR_PLAN.md): the truncation that exists, the three gaps with their numbers, what is
  left out and why, the build by work package, the decisions for the owner.

## Code areas (planned)

`science/fluid/solver/PhaseLayout.java` (the balance rows' scale), `science/fluid/network/ConservativeTransport.java`
(the reconstruction's zero), `science/fluid/network/PassiveIntervalSolver.java` (`flushTraces`).

## History

- 2026-11-30: the plan, on branch `claude/desalter-systems-review-e0b4ff`. Owner: "I'm seeing a lot of trace values,
  shouldn't they been dealt with truncation?", then "Plan it". Code read on `main` `014f97ad3` (0.38.1); the rules
  checked on the traced numbers of bundled 241 and coking 441. No test run (documents only).

## Open

- The owner's approval of each rule, of gap 2's bound, and of the build delegation and version (0.38.2 proposed).
- Whether the pipe law near zero flow (cold seeds 101, 803) joins as a package of its own.
