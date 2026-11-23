# Exact slopes for the cracking plug: plan

2026-11-23. Owner's choice: build the exact slopes (review, sections B and C). Written for the thread that builds it; it needs no further design.

## 1. What changes, in one paragraph

The cracking plug's implicit steps get their Jacobian from closed-form slopes in place of forward differences: by the cuts' shares and the gas steps' extents exactly, by the temperature still by one difference. `StiffMarch` learns to take a field that gives its slopes; a field without them (combustion's `Plug`) marches as today, bit for bit.

## 2. Physics and the numbers to expect

- State of a pass: `z = (X_1..X_n, G_1..G_g, θ)`, `θ = T / T_in`, `G_j = (ξ_j + room_j) / s`. Field (`CrackingPlug.run`, lines 179 to 199): `f_i = τ k_i(T)(1 − X_i)`, `f_{n+j} = τ r_j / s`, `f_last = τ (power − Σ w_i heat_i k_i (1 − X_i) − Σ r_j H_j) / (cp T_in)`, with the gas amounts `a_k = a0_k + Σ_i w_i min(1, X_i) made_ik + Σ_j ν_jk (G_j s − room_j)`.
- Defect (measured): the difference step of a gas entry is 4.9e-7 while hydrogen is 1e-11 of the gas; the slope of propane = propylene + hydrogen comes out 2.6 % wrong and the Newton misses 1e-12 in 12 rounds. With a nearly used-up reactant the step crosses the clamp at 0 and the slope reads -1.3 in place of -3312.
- Verified on the real inputs before this plan (scratch harness `tmp/cracking-still/CrackingMarchTraceTest.java`, `EXACT = true`; it holds the formulas below, written against the public API):

| Case | As the code is | Exact slopes |
|---|---|---|
| Captured pass (1.6e22 s, 12 cuts, 9 gas steps) | 20 000 steps, 8370 rejected, incomplete, 10 612 315 evaluations | 4255 steps, 21 rejected, complete, 116 010 evaluations, `θ_out` 0.659569 |
| The captured gas alone (no cuts) | incomplete at every difference step | 1811 steps, 24 rejected, complete, 50 277 evaluations, `θ_out` 0.948271 |
| Adiabatic 700 K, 1e5 s | 1940 steps, 6 rejected, 402 247 evaluations, `θ_out` 0.900105 | 1940 steps, 6 rejected, 52 467 evaluations, `θ_out` 0.900105 |
| Adiabatic 500 K, 1e9 s | 548 steps, 3 rejected, 113 551 evaluations | 548 steps, 3 rejected, 14 808 evaluations |

A step costs about 27 field evaluations in place of 207. The harness counts 2 evaluations per slopes call; the production count may differ by that convention.

## 3. Steps

### 3.1 `science/math/StiffMarch.java`

- Add `public interface Sloped extends Field { void slopes(double[] y, double[] f, double[] jacobian); }`: `f` is the field at `y` (already evaluated), `jacobian[i * m + k] = d f_i / d y_k`.
- `newton` gets a second form that takes a Jacobian source `(z, gz, jacobian)`; the present `newton(Field, double[], double, int, double)` keeps its signature and its arithmetic exactly (the difference loop, in the same order). Everything after the Jacobian (the pivoted solve, the hold at 0, the tolerance) is shared.
- `euler`: for a `Sloped` field the Jacobian of `g(z) = z − y − h f(z)` is `I − h J_f(z)`, `J_f` from `slopes(z, fz, …)` with the `fz` the round just evaluated. For any other field: as today.
- `march` is unchanged.

### 3.2 `science/combustion/Mechanism.java`

- Add `public void slopes(double[] amounts, double inertMoles, double kelvin, double pascal, double volume, double[] rates, double[][] slopes)`: the gas steps' rates (as `rates` gives them) and `slopes[j][i] = d r_j / d n_i` at fixed `volume`. A surface step throws `IllegalStateException` (the plug has none; combustion does not call this).
- With `h_s = max(0, n_s)`, `N = inert + Σ n`, `pm = P / (R T N)`, `c_s = h_s pm`: `r_j = k_j (F_j − B_j) V`, `F_j = Π_o order(c_o, a_o, floor_o)`, `B_j = Π_p c_p^{ν_p} / K_c` for a reversible step (0 else), all as in `rates`.
- `d c_s / d n_i = pm (δ_si − h_s / N)`. The slope of `max(0, n)` is taken as 1 at and below 0 (the right-hand slope: a trial state rounds an amount just below 0, and no solution has one below 0).
- `d order(c) / d c`: `floor` below `ORDER_FLOOR` (also at 0), else `a c^(a − 1)` (1 for `a = 1`).
- `d F_j / d n_i = Σ_o order'(c_o) Π_{o' ≠ o} order(c_o') d c_o / d n_i`; `d B_j / d n_i = Σ_p ν_p c_p^{ν_p − 1} Π_{p' ≠ p} c_p'^{ν_p'} d c_p / d n_i / K_c`; `slopes[j][i] = k_j V (d F_j − d B_j)`.
- Use `power`, `order` and `DeterministicMath` as `rates` does, never `Math.pow` or `Math.exp` (`DeterministicMathSourceTest`). `rates` itself is not touched.

### 3.3 `science/solute/LightCrackingPlan.java`

- `implements CrackingPlug.Rates`: `apply` is today's `rates`; add `slopes(amounts, inert, kelvin, pascal, rates, slopes)`.
- The plan's volume follows the amounts, `V = N R T / P` with `N = inert + Σ max(0, n)`: the total slope is `Mechanism.slopes[j][i] + r_j / N` (the rate is proportional to `V`, and `d V / d n_i = V / N`).

### 3.4 `science/reaction/CrackingPlug.java`

- `Rates` gets the second method `void slopes(double[] amounts, double inert, double kelvin, double pascal, double[] rates, double[][] slopes)`. No default: the plug has one path.
- `run`: the segment's field becomes a `StiffMarch.Sloped`, built by a package-private static factory so a test can read its slopes. Slopes:
  - `J[i][i] = −τ k_i` (0 where `w_i` is 0); `J[last][i] += τ w_i heat_i k_i / (cp T_in)`.
  - `d a_k / d X_i = w_i made_ik` for `X_i < 1` (0 at and above 1; at 0 the right-hand slope); `d a_k / d G_j = ν_jk s`.
  - With `R_jk` the rates' slopes: `J[n+j][c] = τ / s Σ_k R_jk d a_k / d z_c`; `J[last][c] −= τ / (cp T_in) Σ_j H_j Σ_k R_jk d a_k / d z_c`.
  - The `θ` column: one forward difference of the whole field, step `max(1e-11, 1e-6 |θ|)` (the march's own rule). It carries the Arrhenius terms, `K_c(T)` and the gas volume; no trace amount stands in it.
- `Result` and `Held` gain the field evaluations of their marches (`evaluations`); the convenience constructors keep their present parameter lists.

### 3.5 `science/fluid/network/CrackingCoil.java`, `science/fluid/diagnostics/SolverDiagnostics.java`

- `gas(...)` passes the plan itself (`light`) in place of `light::rates`.
- A counter `crackingPlugEvaluations` beside `crackingPlugs` and `crackingPlugSteps` (also in the counters' map), counted where the two are.

### 3.6 Tests

- `LightCrackingTest` line 71: the step-selecting lambda becomes a `Rates` with both methods (the selected rows of the plan's slopes).
- New `science/reaction/CrackingPlugSlopesTest`:
  1. the plan's slopes against central differences of its rates, every amount at least 1e-3 mol/kg, at 458.5, 600 and 900 K: within 1e-6 of the row's largest slope;
  2. the plug's slopes against differences of its field at a state with every amount at least 1e-3 of the scale: within 1e-5 of the row's largest slope;
  3. the captured pass (its numbers inline, from `tmp/cracking-still/capture.txt`: no test resource) completes: steps, `θ_out` 0.659569 within 1e-5, evaluations under 200 000;
  4. the captured gas alone completes: `θ_out` 0.948271 within 1e-5;
  5. `hold` from 673.15 K to 733.15 K over 1e4 s: complete, its rounds and steps printed, evaluations under 400 000 (as the code is: 6 rounds, 8479 steps, about 1.78 M).
  The step counts are pinned after the first run (expected 4255 and 1811).

## 4. Ruled out

- A smaller difference step: cures the captured pass, not the gas alone.
- A central difference: steps hydrogen below 0, into the clamp; worse.
- Removing the clamp at 0: no effect on the captured pass.
- An exact `θ` column: needs `d ln K / d T` of every step; the difference is smooth there.
- Slopes for combustion's surface steps, or moving combustion's `Plug` to slopes: not this batch.

## 5. Pitfalls

- The difference path of `StiffMarch.newton` must stay bit for bit: combustion's references (`StiffMarchTest`, the combustion tests) are exact.
- `CrackingPlug.run` shares its `amounts` and `rates` scratch arrays between field calls: the slopes must not read them after the `θ` difference overwrote them.
- A species that is a product of one step and the reactant of another gets both terms; the total `N` moves with every species, so every column has the `− h_s / N` term.
- Working copies are CRLF: edit with the Edit tool.

## 6. References that move

- Converged steps agree to the Newton's 1e-12; a pass differs by about 1e-12 times its steps. `HotCoilTest`'s and `LightCrackingEngineTest`'s printed lines (`T3_COIL`, `T3_SIDE`, `T4_COIL`) are expected unchanged at their printed digits; any that moves is stated with both values.
- A pass that stalled before (20 000 steps, no result) now gives a result: such a slice was warm and is now hot. No test holds one.
- No saved format, wire format or replay rule changes.

## 7. Test commands (the main thread runs them; the builder runs none)

- `./gradlew testClasses`
- `./gradlew test --tests com.wormzjl.icheme.science.reaction.CrackingPlugSlopesTest --tests com.wormzjl.icheme.science.reaction.LightCrackingTest --tests com.wormzjl.icheme.science.reaction.CrackingPlugTest --tests com.wormzjl.icheme.science.fluid.network.HotCoilTest --tests com.wormzjl.icheme.runtime.fluid.LightCrackingEngineTest --tests com.wormzjl.icheme.science.combustion.StiffMarchTest --tests com.wormzjl.icheme.science.fluid.DeterministicMathSourceTest`
- Then `node tools/merge-lane/affected.mjs select` for what else loads the changed classes; the batch's final lane is the owner's to start.

## 8. Done

- The seven test classes pass; the new counts are pinned; the moved references, if any, are stated.
- The code guide's hot-coil paragraph (`solutes-reactions.md`) and the batch README and review say what was built.
