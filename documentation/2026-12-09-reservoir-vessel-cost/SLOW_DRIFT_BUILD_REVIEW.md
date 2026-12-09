# Slow drift, T1 built: trend certificates (2026-12-09)

T1 of [SLOW_DRIFT_PLAN.md](SLOW_DRIFT_PLAN.md), built on branch `claude/slow-drift-probe-710a95` with the owner's
budgets: B_state = B_flow = 1e-4, B_inv unchanged at 1e-6. Step 0's numbers are in
[SLOW_DRIFT_PROBE_REVIEW.md](SLOW_DRIFT_PROBE_REVIEW.md). Every number below is **measured** by the select-picked runs
at `12392c04b`, unless it says "derived".

## Summary

**Expected behaviour (physics).** A depleting reservoir is a steady trend. Replaying its last interval stays correct
for as long as the stale state, the held flows and the extrapolated inventory stay within their budgets. A renewal
needs one solved interval, which shows the trend still holds.

**What the code did before T1.** Entry refused any steady T, P or flow drift above 1e-7 per interval. The renewal
read the drift of the whole replayed span from the stale base states, so each horizon cost 3 solved intervals. Cases
A and B never certified.

**What T1 changes.** The plan's build steps, as written (section "What T1 changes" below). A steady drift now
shortens the horizon instead of refusing entry, and a renewal reads the interval's own drift.

**Result (measured; live oil at 360 K and 25 MPa, 1.6 kg/s, factor 4, 5 s cadence).**

| Case | Before T1: horizon, solved per horizon | T1: horizon | T1: solved per horizon | Share solved (derived, 1/(k+1)) |
|---|---|---|---|---|
| A 4e5 m³ | never certified | 9 | 1, 1, 1 | 10 % |
| B 2e6 m³ | never certified | 49 | 1, 1, 1 | 2.0 % |
| C 2e7 m³ | 14, then 3 solved | 499 | 1, 1, 1 | 0.2 % |
| D 2e8 m³ | 149, then 3 solved | 4,993 | 1, 1, 1 | 0.02 % |

- B_inv limits every case.
- The fixed line at A has d_flow 1.79e-6, which enters the horizon (B_flow/d_flow = 55). At D its pipe is quiet, so it
  sets no d_flow.
- Each revalidating slice reads one interval's state drift (D: 6.692e-9, against the 1.004e-6 of step 0).
- The replay ledger agrees to 5.5e-4 of the 1e-12 scale.
- The hand-built transient (pressure 5e-4, inventory 1e-9 per interval) is refused with "... exceeds the state budget".
- **Cost:** a solved interval takes 4.2 to 4.4 Newton solves, 5.6 to 6.2 iterations and 11 to 11.8 residual
  evaluations on average. A revalidating slice takes 4, 4 to 5, and 8 to 9.

**Tests.** `testClasses`, then `select --since a7a5b978a` picked 486 `test` classes, 7 `holdGates` and 1
`equipmentGates`, with no FULL line.
- **Run 1** (all picks, 4 workers): 3,100 tests, 6 failed. holdGates passed; equipmentGates was restored from the
  cache.
- **Run 2:** after the fixes below, the 3 failed classes were run again: 28 tests, green.
- **Not run:** the final lane's steps that select marks due (solver regression, GameTests, campaign). Only the final
  lane runs them.

**Moved results.** All of them are T1 working as designed (table below). `RestIslandTest`, `RestGaugeTest`,
`CertifiedReactionsTest` and the checkpoint codec, format and store tests passed unchanged. No result moved without an
explanation, and no assertion was loosened.

**Open.**
- The cost review's worked table and the plan's effect table still show the candidate numbers.
- T1 is not merged: merge prep (CHANGELOG, version, translation, tutorial) comes later.
- The final lane has not run.

## What T1 changes

1. `PassiveIntervalSolver.Result.startStates`: per node T and P after the start refresh, on both integration paths.
   `Summary.stateChange` reads against them.
2. `Stationarity` divides its component, energy and flow differences by the span: 1 on the streak, and the intervals
   from the certified interval's start to the slice's start on a revalidation. `refusal` keeps only the discrete,
   component and energy tests.
3. The horizon is `k = min(K_max, zero limit, B_inv/d_inv, B_state/d_state, B_flow/d_flow)`. d_flow is the largest
   relative flow change per interval over pipes that are not quiet. Each term has its own refusal text, and
   `IslandCertificate.drift()` is the largest of the three.
4. Saved data and signature:
   - `Saved.flowDrift` is added, and the signature's policy string carries both budgets.
   - `REPLAY_REVISION` is `replay-2`, so a `replay-1` certificate is discarded on load and its inventory kept.
   - The checkpoint appends tag 3 (the interval's start states) and tag 4 (d_flow) in state format 57, as the format's
     earlier appended records do. No new format number.
5. `CertificatePolicy.stateBudget` and `flowBudget` are added, with the config keys `certificateStateBudget` and
   `certificateFlowBudget`.

## Moved results

| Test | Old | New | Reason |
|---|---|---|---|
| `IslandCertificateTest.aHorizonRevalidationThatNoLongerRepeatsDropsTheCertificate`, now `aHorizonRevalidationIsJudgedPerIntervalOfItsSpan` | the flush's revalidation is refused and the certificate dropped | it renews: drift 9.1e-6 then 4.1e-6 over span 6. The pair is refused at span 1 and passes per interval of the span (both asserted) | T1 step 3: renewal is judged per interval of the span it closes |
| `IslandCertificateTest.slowMonotonicEvolutionFailsStationarity` | a 1e-8 flow change refused, "pipe flow" | no refusal; d_flow 1e-8 (asserted). The component trend is still refused | T1: flow drift bounds the horizon |
| `IslandCertificateTest.aQuietPipeIsExemptFromTheRelativeFlowTestAndALoudOneIsNot` | the loud pipe, the 1.1e-9 edge, eps 0 noise and the generator-void line refused | no refusal; d_flow 2/3 for each; a quiet pipe d_flow 0. `measure()` is now max(component, energy), so its `nextDown` check was dropped | T1: the quiet-pipe rule now decides which pipes set d_flow |
| `FormatsTableTest.everyRowStatesTheValueItsCodeDeclares` | failed: the table said `replay-1` | passes after the row was updated | REPLAY_REVISION is `replay-2` |
| `SlowDriftProbeTest` | step 0: never, never, 14, 149; 3 solved per horizon | 9, 49, 499, 4,993; 1 solved per horizon; tests (a) to (e) | the class is now T1's tests |

## Counters (mean per solved interval: Newton solves / iterations / residual evaluations)

| Island | Solved / replayed | Mean | Revalidating slice |
|---|---|---|---|
| 1 A | 5 / 27 | 4.20 / 5.60 / 11.00 | 4 / 4 / 8 |
| 1 B | 5 / 147 | 4.20 / 6.20 / 11.60 | 4 / 5 / 9 |
| 1 C | 5 / 1,497 | 4.20 / 6.20 / 11.60 | 4 / 5 / 9 |
| 1 D | 5 / 14,979 | 4.40 / 6.20 / 11.80 | 4 / 5 / 9 |
| 2 A (fixed) | 5 / 27 | 3.80 / 3.60 / 7.40 | 4 / 4 / 8 |
| 2 D (fixed) | 5 / 14,979 | 4.20 / 4.20 / 8.40 | 4 / 5 / 9 |
| 3 generator | 2 / 2 (run cut) | 4.50 / 5.50 / 13.00 | – |

The means include the start-up interval (6 / 13 / 25 on the regulating valve). Every interval took 3 accepted steps
and 0 rejected.

## Commits

- `a82f900d6`: policy budgets and config keys; `Result.startStates`.
- `db7f837af`: trend certificates (`IslandCertificate`, `Certificates`, `IslandCoordinator`, `FluidCheckpointCodec`),
  the `FORMATS.md` rows and the code guide.
- `12392c04b`: `SlowDriftProbeTest` as T1's tests, and the `IslandCertificateTest` moved results.
