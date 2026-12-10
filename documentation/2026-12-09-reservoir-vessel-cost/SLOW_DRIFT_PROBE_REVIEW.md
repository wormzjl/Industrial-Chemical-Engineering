# Slow drift, step 0: the probe's numbers (2026-12-09)

Step 0 of [SLOW_DRIFT_PLAN.md](SLOW_DRIFT_PLAN.md). The probe is
`src/test/java/com/wormzjl/icheme/runtime/fluid/SlowDriftProbeTest.java`, now `TrendCertificateTest.java` (commits `f18d8ccfc` and `62a2eebe4`). It drives a real
`IslandCoordinator` on time factor 4, a 5 s cadence (100 ticks, 20 s intervals) and `CertificatePolicy.defaults()`.
No production code changed. Every number below is **measured** by the probe at `62a2eebe4` unless it says "derived"
(arithmetic on measured numbers) or "plan" (the candidate it replaces). The run was green, 3 tests, on the one class
`select --since bfbef171f` picked.

## Summary

**Fluid.** Live oil: methane 0.40 by mole with crude_pc05 and crude_pc11 (3:1 by mass), package `icheme:refinery`.
At 360 K its bubble point is 16.6 MPa, so at 25 MPa the vessel is liquid-full. No interval of any run showed gas.
The density is 799 kg/m³ (plan 750).

**K/P (premise: 40).** Measured 31.1 from `isothermalAcousticBound` (ρc²/P, isothermal) and 33.1 by the finite
difference (1e-6 more moles at the same energy per mole). The solver's own ratio d_state/d_inv is 33.4 in every
interval. **The measured K/P is 17 % below the premise** (40 is 20 % high). With the density, each d_state is
0.78 of the plan's (0.84 × 0.94).

**Drifts per interval.** d_inv: A 1.00e-7, B 2.00e-8, C 2.00e-9, D 2.00e-10. stateChange (pressure): A 3.35e-6,
B 6.69e-7, C 6.69e-8, D 6.69e-9 (plan 4.3e-6, 8.5e-7, 8.5e-8, 8.5e-9). V_min for tol 1e-7 is about 1.3e7 m³
(derived; plan 1.7e7).

**Finding 1 confirmed: entry refuses constant drift.** A and B solved all 300 intervals. Every pair after the first
was refused on "a node's temperature or pressure changed by ...". The component and energy measures stayed at 1e-13
to 1e-16.

**Finding 2 confirmed: the horizon is 1e-6/d.** C certified with 14 intervals (plan 11) and D with 149 (plan 117).

**Finding 3 confirmed: each renewal costs 3 solved intervals.** C and D, with either valve: solved per horizon
[3, 3, 3], 0 renewals in 3 revalidations. The sequence is the same every time:
1. The revalidating slice reads stateChange 1.004e-6 = (k+1)·d from the replay's base state (C: 15 × 6.69e-8; D:
   150 × 6.69e-9). It is refused, "revalidation: a node's temperature or pressure changed by 1.0037e-6".
2. The next slice is refused on the same number, because `stationarity` takes max(a.stateChange, b.stateChange).
3. The third slice certifies.

Since k = floor(1e-6/d), (k+1)·d is about B_inv for every volume, so a drifting certificate never renews.
Share solved per cycle, 3/(k+3) (derived): C 3 of 17 (17.6 %), D 3 of 152 (2.0 %); the plan gave 21 % and 2.5 %.

**Flow.** The regulating valve holds 1.600000 kg/s, and the pair's flow change is exactly 0 at every volume. The
fixed 10 mm line (31.4 m, 1.59993 kg/s) changes its flow by 0.536·dP/P per interval (plan 0.55). At A the fixed line's
flow measure, 1.001e-7 (its moves term), is also above tol, so A has a second refusal behind the state one.

**Generator control (island 3).** It certifies after 2 solved intervals with horizon 17,280 (K_max), as the plan
expects. **Conservation over replay:** the vessel's stock change against the replayed boundary transfers is within
5.5e-4 of the 1e-12 scale (C, D, fixed D); the generator island's crossings sum to 0.

**Solver cost.** Every solved interval takes 3 accepted steps and 0 rejected, at every volume and with either valve.
Newton solves, iterations and residual evaluations per interval: A, B and C 3, 3, 6; D 4, 3, 7 with either valve
(one more Newton solve with no iteration; the cause was not determined); a revalidating slice 4, 4, 8. The first
interval takes 6, 13, 25 on the regulating valve and 4 or 5, 3, 7 or 8 on the fixed line.

**T1 horizons from the measured d (derived).** With B_inv 1e-6 (the plan's table): A 9, B 49, C 499, D 4,992 (4,993 measured by T1: d_inv 2.00272e-10 unrounded)
(plan 9, 46, 468, 4,688); B_inv still limits every case. With B_inv 1e-5, B_state 1e-4 limits: 29, 149, 1,494,
14,945 (plan 23, 117, 1,171, 11,718). B_flow 1e-4 on the fixed line gives A 55 and D 27,886: it never limits.

**Proposal.** Keep T1 as written and replace the candidate numbers in its effect table (and the cost review's worked
table) with these. No premise of T1 fails; the owner's decisions 2 to 4 are unchanged.

## Island 1: regulating flow valve, 1.6 kg/s

| Case | V, m³ | Mass, kg | d_inv | stateChange | Certifies | Horizon | Solved / replayed | Solved per horizon | Mean solves / iters / residuals |
|---|---|---|---|---|---|---|---|---|---|
| A | 4e5 | 3.20e8 | 1.001e-7 | 3.346e-6 | no (300 refused) | – | 300 / 0 | – | 3.01 / 3.03 / 6.06 |
| B | 2e6 | 1.60e9 | 2.003e-8 | 6.691e-7 | no (300 refused) | – | 300 / 0 | – | 3.01 / 3.03 / 6.06 |
| C | 2e7 | 1.60e10 | 2.003e-9 | 6.691e-8 | yes, at the 2nd interval | 14 | 11 / 42 | 3, 3, 3 | 3.55 / 4.18 / 8.27 |
| D | 2e8 | 1.60e11 | 2.003e-10 | 6.691e-9 | yes, at the 2nd interval | 149 | 11 / 447 | 3, 3, 3 | 4.18 / 4.18 / 8.91 |

K/P (all cases, same state): acoustic 31.12, finite difference 33.09; d_state/d_inv 33.4.

## Island 2: fixed opening (10 mm bore, 31.39 m)

| Case | V, m³ | q, kg/s | flowChange per interval | flowMoves | Certifies | Horizon | Solved / replayed | Solved per horizon | Mean solves / iters / residuals |
|---|---|---|---|---|---|---|---|---|---|
| A | 4e5 | 1.59993 | 1.793e-6 | 1.001e-7 | no (300 refused on state) | – | 300 / 0 | – | 3.00 / 3.00 / 6.00 |
| D | 2e8 | 1.59993 | 3.586e-9 | 2.003e-10 | yes, at the 2nd interval | 149 | 11 / 447 | 3, 3, 3 | 4.09 / 3.27 / 7.36 |

The revalidating slice's flowChange is 5.38e-7, which is (k+1) times larger, for the same stale-start reason.

## Island 3: generator control

| q, kg/s | Certifies | Horizon | Solved / replayed (run cut after the first certificate and a replay) | Solves / iters / residuals |
|---|---|---|---|---|
| 1.600000 | yes, at the 2nd interval, d = 0 | 17,280 (K_max) | 2 / 2 | 6/11/23, then 3/0/3 |

## Revalidation sequence (island 1 D; C and fixed D are the same with their own k)

| Interval (ticks) | Slice | stateChange | Pair's state measure | Outcome |
|---|---|---|---|---|
| 100–200 | streak | 6.691e-9 | 6.691e-9 | certified, horizon 149 |
| 15100–15200 | revalidating | 1.004e-6 | 1.004e-6 | revalidation refused (state) |
| 15200–15300 | streak | 6.691e-9 | 1.004e-6 | refused (state, from the pair's first member) |
| 15300–15400 | streak | 6.691e-9 | 6.691e-9 | certified, horizon 149 |

## Premises of SLOW_DRIFT_PLAN.md

| Premise | Plan | Measured | Verdict |
|---|---|---|---|
| K/P of liquid-full live crude | 40 (candidate) | 31.1 acoustic, 33.1 finite difference, 33.4 in the solver | refuted in size (17 % lower); the form holds |
| Density | 750 kg/m³ | 799 kg/m³ | the inventory drift is 7 % lower |
| Entry refuses constant T/P drift above 1e-7 | read | A and B refused in every interval | confirmed |
| Horizon = 1e-6/d | 11 (C), 117 (D) | 14, 149 | confirmed; numbers moved |
| Renewal: the revalidating stateChange covers k+1 intervals | read | 1.004e-6 = (k+1)·d | confirmed |
| Renewal costs 3 solved intervals | read | [3, 3, 3] in C, D and fixed D | confirmed |
| Fixed choke flow drift | 0.55·dP/P | 0.536·dP/P | confirmed |
| An interval takes at least 3 steps | read | 3 accepted, 0 rejected in every interval | confirmed |
| Generator certifies; replay conserves | read | 2 solved, K_max; ledger exact within 5.5e-4 of 1e-12 | confirmed |
| The vessel stays liquid-full | assumed | no gas in any interval; bubble point 16.6 MPa | confirmed |

## How it ran

`./gradlew testClasses` (and `compileFluidGameTestJava`, which `select` needs), then
`node tools/merge-lane/affected.mjs select --since bfbef171f`. It picked `test SlowDriftProbeTest` only, with no FULL
line. Four runs of the class, with `--max-workers=4` beside another worktree's lane:
1. Failed. The probe read each interval's evidence one interval late, because `qualify` runs in `closeRound` during
   the pump, not in `completed`.
2. Green, with that fixed. This is the run the numbers come from.
3. Green, with the measured assertions added.
4. Green, with the accepted and rejected steps printed and island 3's ledger required to book a crossing
   (416 mol through the boundaries). Its numbers are the same as run 2's.
