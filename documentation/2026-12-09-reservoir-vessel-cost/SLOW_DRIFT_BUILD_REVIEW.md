# Slow drift, T1 built: trend certificates (2026-12-09)

T1 of [SLOW_DRIFT_PLAN.md](SLOW_DRIFT_PLAN.md), built on branch `claude/slow-drift-probe-710a95` with the owner's
budgets: B_state = B_flow = 1e-4, B_inv unchanged at 1e-6. Step 0's numbers are in
[SLOW_DRIFT_PROBE_REVIEW.md](SLOW_DRIFT_PROBE_REVIEW.md). Every number below is **measured** by the select-picked runs
at `d1198bef2`, unless it says "derived".

## Summary

**Decision open to veto: no new state format number.** The interval's start states (tag 3) and d_flow (tag 4) are
appended to state format 57, as its streak and port-read records were. A reserved 58 would need a commit on `main`.

**Physics.** A depleting reservoir is a steady trend: replay stays correct while stale state, held flows and
extrapolated inventory stay within their budgets, and one solved interval shows the trend still holds.
**Before T1**, a steady T, P or flow drift was refused and a renewal read the whole span's drift: A and B never
certified, C and D paid 3 solved intervals per horizon. **T1** (section below) bounds the horizon by the drift instead.

**Result (measured; live oil at 360 K and 25 MPa, 1.6 kg/s, factor 4, 5 s cadence).**

| Case | Before T1: horizon, solved per horizon | T1: horizon | T1: solved per horizon | Share solved (derived, 1/(k+1)) |
|---|---|---|---|---|
| A 4e5 m³ | never certified | 9 | 1, 1, 1 | 10 % |
| B 2e6 m³ | never certified | 49 | 1, 1, 1 | 2.0 % |
| C 2e7 m³ | 14, then 3 solved | 499 | 1, 1, 1 | 0.2 % |
| D 2e8 m³ | 149, then 3 solved | 4,993 | 1, 1, 1 | 0.02 % |

- B_inv limits every case. Each horizon equals floor(B_inv / d_inv) from that interval's own d_inv (asserted). D is
  4,993, not the 4,992 the brief and the probe review derived: B_inv / d_inv is 4,993.2 at d_inv 2.00272e-10, and the
  review's 2.003e-10 was rounded.
- The fixed line at A has d_flow 1.79e-6, which enters the horizon (B_flow/d_flow = 55). At D its pipe is quiet, so it
  sets no d_flow.
- Each revalidating slice reads one interval's state drift (D: 6.692e-9, against the 1.004e-6 of step 0).
- The replay ledger agrees to 6.5e-4 of the 1e-12 scale. A renewed certificate with d_flow (fixed line, 4e5 m³) is
  saved, loaded and restored with the same horizon.
- Hand-built intervals: a pressure fall of 5e-4 is refused on the state budget; 2e-6 gets the horizon B_state/d_state;
  d_flow 1e-5 gets B_flow/d_flow = 10; d_flow 2e-4 is refused on the flow budget.
- **Cost** (Newton solves / iterations / residual evaluations): an ordinary interval 3 / 3 / 6 (4 / 3 / 7 at D); a
  revalidating slice 4 / 4 / 8 at A and 4 / 5 / 9 at B to D (step 0: 4 / 4 / 8, cause not determined).

**Tests.** `testClasses`, then `select --since a7a5b978a` picked 486 `test` classes, 7 `holdGates` and 1
`equipmentGates`, with no FULL line.
- **Run 1** (all picks, 4 workers): 3,100 tests, 6 failed. holdGates passed; equipmentGates was restored from the
  cache.
- **Runs 2 and 3:** the failed classes again after the fixes (28 tests), then the renamed class alone: green.
- **Runs 4 and 5:** `select --since d1198bef2` picked 62 classes, no FULL, most of them GUI tests through a false
  positive (the removed class's constant `T` read as changed); 412 tests, green once the new test's assertion was set.
- **Not run:** the final lane's due steps (solver regression, GameTests, campaign).

**Moved results** are all T1 as designed (table below); `RestIslandTest`, `RestGaugeTest`, `CertifiedReactionsTest`
and the checkpoint tests passed unchanged. No assertion was loosened.

**Open.**
- The cost review's worked table and the plan's effect table still show the candidate numbers.
- T1 is not merged: merge prep (CHANGELOG, version, translation, tutorial) comes later.
- The final lane has not run.
- Coverage restored (`d38073e44`): a vessel 330 Pa above its bubble point certifies liquid-full; its revalidating slice
  holds gas and is refused ("revalidation: a phase appeared or disappeared"), and a fresh streak certifies it again.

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
| `SlowDriftProbeTest`, now `TrendCertificateTest` | step 0: never, never, 14, 149; 3 solved per horizon | 9, 49, 499, 4,993; 1 solved per horizon; tests (a) to (e), save and restore | the class is now T1's tests; D is 4,993, not the brief's 4,992 (rounded d_inv) |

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

Each mean holds one start-up, one ordinary and three revalidating intervals. The means include the start-up interval (6 / 13 / 25 on the regulating valve). Every interval took 3 accepted steps
and 0 rejected.

## Commits

- `a82f900d6`: policy budgets and config keys; `Result.startStates`.
- `db7f837af`: trend certificates (`IslandCertificate`, `Certificates`, `IslandCoordinator`, `FluidCheckpointCodec`),
  the `FORMATS.md` rows and the code guide.
- `d38073e44`: rename to `TrendCertificateTest`; the refused revalidation through the coordinator.
- `12392c04b`: `SlowDriftProbeTest` (now `TrendCertificateTest`) as T1's tests, and the `IslandCertificateTest` moved results.
- `d1198bef2`: the save and restore test, the budget-binding checks and the floor(B_inv / d_inv) assertions.

## Merge preparation (2026-12-10)

- Main (0.42.1, the boiler revision) merged into the batch branch at `877553324`; one conflict, the batch's row in
  `documentation/INDEX.md`. The boiler batch added no state format record, so tags 3 and 4 still follow 1 and 2.
- Version: 0.42.2 (the owner's choice over 0.43.0).
- CHANGELOG: one line under Changed (`e53a19066`).
- Code guide at `877553324`: `runtime-engine.md` (the two config keys), `fluid-interval.md` (`Result.startStates`),
  `steam-generation.md` (format 57's appended records).
- Tutorial: no change. The batch adds two config keys and changes how often islands solve; nothing a player meets.
- Translation: none. `en_us.json` is unchanged and config keys have no language lines.
- Tooling: no tool folder and no `tmp/` folder. The step 0 probe became `TrendCertificateTest`, which the `test` task
  runs; no class was added to `src/main`.
- Final lane at `e53a19066` (`tmp/merge-lane/head/`, git-ignored): test 2,967 tests, 0 failures (test 394,
  holdGates 11, equipmentGates 35 classes); chain-100 exact; campaign the same as the boiler batch's lane (cold holds
  226, 514; coking holds 6, 246, 279, 431, 621, 908; 0 refused). GameTests 189 of 190: the boiler batch's
  `StillFuelGameTests.aSolidStillsItemPortsFeedFuelAndGiveAsh` failed once ("ASH FULL stayed") and passed when the
  GameTest step was replayed once, alone (190 of 190). Read, not run: the fire's coal take is booked at a committed
  span (`Stills.burn`) while ASH_FULL clears at the pot's next answer (`Stills`, `r.alarms`); the test reads the alarm
  in the tick it sees the take, with no wait: ASH_FULL is set at the slice's dispatch (`Stills.heat`) and the take
  lands at its booking, so the alarm stays until the next dispatch. It passed in both of the boiler batch's lanes. T1
  is neutral here (read): the still pot loses no heat to ambient (`BatchStill`), so with the fire out and its feeds
  removed the island does not drift, and its certification is the same as on 0.42.1. Fixed after the merge: the
  test waits for the alarm to clear; `still-feeder` passed alone (`runFluidGameTestServer
  -PfluidGameTestBatches=still-feeder`, 1 of 1).
- Code guide, also at `877553324`: `runtime-saves.md` (the state's four appended records) and `runtime-engine.md`
  (`TrendCertificateTest` in the tests table).
