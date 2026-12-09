# Slow drift: certify a steady trend, not only a steady state (2026-12-09)

The owner's problem: an island whose state drifts very slowly, such as a reservoir-sized vessel drained by one well,
must stay cheap to simulate. The cost review is [RESERVOIR_VESSEL_COST_REVIEW.md](RESERVOIR_VESSEL_COST_REVIEW.md).
This plan says how to handle such an island. Nothing is measured; "read" = read at `34fe76e29`.

## Summary

**Expected behaviour (physics).** A depleting reservoir is a steady trend. Its flows and its inventory change repeat
each interval, and its pressure falls at a constant rate on any time scale shorter than its life (years). Replaying
the last interval stays correct while the replay stays close to that trend. The replay holds flows at the last
interval's values and states at their base values, so after k intervals:

the flow error is k·δq (δq the relative flow change per interval), the stale state is k·d_s (d_s the relative T or
P change per interval), and the inventory error is about ½·k²·δq·(qΔt/M), below 1e-10 in every case here.
Conservation stays exact: the replay scales an interval that conserved. For case A (4e5 m³, fixed choke) at k = 23,
the flow error is 6e-5 and the stale pressure is 2.5 kPa of 250 bar.

**What the code does (read).**

1. **Entry refuses any constant-rate drift.** `Stationarity.refusal` refuses when a node's T or P moved more than
   1e-7 in one interval, or a flow changed by more than 1e-7. Both are first differences. The component and energy
   tests are second differences, so they already accept a trend.
2. **The horizon is short.** It is `inventoryBudget / d` (1e-6), with the state drift inside d. A liquid-full
   vessel's pressure moves K/P (about 40) times its inventory.
3. **Renewal fails for every drifting certificate.** During replay the states stay at their base values
   (`IslandCertificate`: "States are the base states"). So the revalidating slice's own `stateChange`, measured
   from that stale start, is the drift of all k+1 intervals. That is about B = 1e-6, above tol. `Certificates.qualify`
   then refuses and starts a fresh streak, and each horizon costs 3 solved intervals.

**Proposal T1, recommended: drift goes into the horizon, and renewal reads the interval's own drift.**

1. `Stationarity.refusal` no longer refuses on state or flow. The discrete, component and energy tests stay.
2. The horizon becomes
   `k = min(K_max, zero limit, B_inv/d_inv, B_state/d_state, B_flow/d_flow)`: d_inv the component and energy
   drift, d_state the T and P drift, d_flow the largest relative flow change over pipes that are not quiet (moving
   more than tol of the inventory they draw on). A fast transient still gets k < 1 and is refused.
3. Renewal: an interval's d_state is read from its own start refresh, not from the replayed graph's stale states,
   and the renewal pair (certified interval, revalidating slice) is divided by its span. A renewal then costs one
   solved interval.
4. Budgets: B_state = B_flow = 1e-4 is recommended, with B_inv unchanged at 1e-6. That means a stale pressure of at
   most 0.01 % (2.5 kPa at 250 bar, 10 Pa at 1 atm), a stale temperature of at most 0.03 K, and flows within 0.01 %
   of the trend.

**Effect (liquid-full, 1,000 bbl/d, 20 s intervals, K/P 40): intervals replayed, then solved, per horizon.**

| Case | Today | Share solved today | T1 | Share solved under T1 |
|---|---|---|---|---|
| A 4e5 m³ | every interval solved | 100 % | 9 replayed, then 1 solved (45 s) | 10 % |
| B 2e6 m³ | every interval solved | 100 % | 46 replayed, then 1 solved (3.8 min) | 2.1 % |
| C 2e7 m³ | 11 replayed, then 3 solved | 21 % | 468 replayed, then 1 solved (39 min) | 0.2 % |
| D 2e8 m³ | 117 replayed, then 3 solved | 2.5 % | 4,688 replayed, then 1 solved (6.5 h) | 0.02 % |

B_inv limits every T1 row. With B_inv at 1e-5, B_state limits instead: 23, 117, 1,171 and 11,718.

## Scope

T1 is not a reservoir block. A finite reservoir vessel still needs the placement-charge fact and an audit scaled on
turnover (O2 of the review). A crude `GENERATOR` source gains nothing from T1, and needs nothing from it.

## Owner decisions

1. Go-ahead for step 0, a probe that measures the drifts and the certify, replay and renew sequence before any
   build.
2. Whether T1 is the form.
3. B_state and B_flow: 1e-4 is recommended. 1e-5 makes B_state limit every case: A 2, B 11, C 117, D 1,171.
4. B_inv: unchanged, or 1e-5.

## Options left out

- **A slow vessel held as a boundary, restated past a pressure deadband.** It gives the same horizon as T1 with
  B_state set to the deadband. It needs a new node role and a vessel ledger booked as a boundary, and each
  restatement costs about 3 solved intervals.
- **Raising `certificateStationaryTolerance`** (config maximum 1e-6). Case A stays refused (4.3e-6), and every
  island's evidence gets looser.
- **Longer intervals for slow islands.** The gain is at most 4× (5 to 20 s), and the cadence is the CPU
  governor's.
- **A quadratic replay.** It overshoots settling islands, and the reservoir's trend is linear over any horizon here.
- **Restating states at materialise.** It needs a model evaluation on the server thread, and replay is arithmetic
  only.
- **T2, later and separate: event limits that would let B_inv rise to about 1e-2.** The limits are a level reaching
  a port or the fill height, a slack wall turning taut, P reaching a bubble or dew point (one saturation call per
  vessel at issue), and the zero limit that exists today. With them, a tank that fills at a constant rate would
  certify. Today it solves every interval with either source.

## Step 0: probe (sub-thread, after the owner's go)

- **What it does.** A test-scope probe builds one island: a rigid liquid-full crude vessel (1e4 to 1e5 m³, so it
  stays small) and a regulating flow valve to a void. A second variant has a fixed-opening line. It runs the
  certificate path (`Certificates.qualify` through `IslandCertificate.issue`, `graphAt`, revalidation) for about 30
  intervals.
- **What it prints.** Per interval: d_inv, d_state, d_flow and K/P read from the model; whether the interval was
  certified; the horizon; the renewal outcome; and the `SolverDiagnostics` counters per solved interval.
- **What it settles.** K/P (now a candidate, 40), the 3-solved renewal cost read in item 3, and the T1 horizons.
- **How it runs.** Run it by name in its own worktree. Its numbers replace the candidate column before the build.

## Build steps (T1)

All files are under `src/main/java/com/wormzjl/icheme/`.

1. **`science/fluid/network/PassiveIntervalSolver.Result`:** add `startStates`, the per-node T and P after the
   interval's start refresh (`InventoryEquilibrium.Refreshed`). Set it in `run` and in the `SolidEventIntegrator`
   path. Add the field to the interval's saved form.
2. **`runtime/fluid/IslandCertificate`:**
   - `Summary.stateChange` is read against `result.startStates`, not `before`.
   - `stationarity(a, b, span)` divides the component, energy and flow differences by `span`.
   - `refusal` drops the state and flow tests.
   - `drift()` is split into d_inv and d_state. d_flow is the largest relative change over pipes that are not
     quiet.
   - `issue` and `unbounded` take d_flow and compute k as in T1, with one refusal text per term.
   - `Saved` gains `flowDrift`, and `restore` passes it.
   - The two budgets join the `Signature` policy string.
   - `REPLAY_REVISION` goes to `replay-2`. A `replay-1` certificate is then discarded on load; it is state, and the
     inventory stays.
3. **`runtime/fluid/Certificates.qualify`:** the streak path calls `stationarity(previous, summary, 1)`. The
   revalidation path calls `stationarity(certified, summary, k + 1)`. Both pass d_flow to `issue`.
4. **`runtime/fluid/CertificatePolicy` and `IChemE`:** add `stateBudget` and `flowBudget` with the config keys
   `certificateStateBudget` and `certificateFlowBudget`, bounded to [1e-12, 1e-3].
5. **`runtime/fluid/FluidCheckpointCodec`:** add `flowDrift` and the interval's `startStates`. Change the
   `FORMATS.md` row in the same commit.
6. **Code guide `runtime-engine.md`:** update "Certificate entry" with the refusal list, the horizon and the renewal.

## Tests

Add to `IslandCertificateTest`:

- (a) A depleting liquid-full vessel on a regulating valve certifies, with the horizon the formula gives from its
  summaries.
- (b) The fixed-opening variant certifies, with d_flow in the horizon.
- (c) A transient with d_state > B_state is refused, with the state-budget text.
- (d) A replay over the horizon conserves exactly.
- (e) The revalidating slice renews in one solved interval.

Moved results are expected in the certificate tests, `RestIslandTest`, the rest gauge tests and any test that counts
solved intervals. Report each with its old and new horizon.

To run: `./gradlew testClasses`, then `node tools/merge-lane/affected.mjs select --since <start commit>`. Strip
`PICK ` from each PICK line and run it with `--init-script tools/merge-lane/record.init.gradle -PlaneTests=<file>`. A
FULL line is reported to the main thread, not run.

## Pitfalls

- **A coupled reader sees base states during replay.** That is stale by at most B_state × T (0.03 K).
- **A quiet pipe's flow error is not bounded by B_flow.** It moves at most tol of its inventory per interval, so its
  effect on inventories stays below tol × k.
- **A settling island certifies earlier.** Its overshoot past equilibrium is bounded by B_inv on inventory and by
  B_state on state.
- **The `restore` horizon check throws on a mismatch.** `flowDrift` and `startStates` must therefore be saved.
