# Hold fixes on 0.38.0: the pump-request test, cold 6, cold 431, merge preparation, final lane

Plan: [HOLD_FIXES_PLAN.md](HOLD_FIXES_PLAN.md). Trace: [HOLD_TRACE_REVIEW.md](HOLD_TRACE_REVIEW.md). Branch `claude/hold-trace-0380-ed35dd`. Labels: measured (M), read (R), computed (C), candidate.

Status 2026-11-30: steps 1 to 4 are built and committed (step 2 in the parent's option 1). The final lane on `0ccf06f06` (step 5) stopped the batch. Run B4 (step 6) found a fold of cold 6 junction 1's two-phase equations. The check (step 7) finds that junction's 92 % CO2 liquid past its spinodal, dry ice 36 times supersaturated, and a vessel with the same contents depositing 41 g of dry ice to a stable root. It stops with options for the owner (junction buffers that deposit crystals, proposed). chain-100 is not re-captured; there is no release commit.

## Step 1 (A): expectations, written before the class ran

- **1a.** In `excessivePumpRequest…` the interval completes, as run A1 measured. The source ends `empty()`: inventory 0 mol and no solids; its state is the ambient that `NetworkReduction.ambient(model, inventory.ambient())` builds (`initialNitrogenCharge(1, 298.15, P)`). A1 read P = 101,325 Pa and T = 298.150 K, so the check is to the bit. The receiver holds 0.10307 mol more N2, the source's whole charge, to the ledger's tolerance. Accepted steps: 3. Every other RESERVOIR keeps state = inventory to 1e-8.
- **1b.** The same rig with the source rigid (`Inventory.withRigid(true)`). The compressor raises the suction at most to 3 times itself. Into the receiver at about 101.4 kPa, the source stops at P ≥ P_receiver/3 ≈ 33.8 kPa, after about 2.3 time constants V/Q = 0.1 s, so within the 1 s. What is left (C):
  - isothermal, 33.8/300 = 11.3 %;
  - adiabatic, (33.8/300)^(1/1.4) = 21 %, at 350 (33.8/300)^(0.4/1.4) = 187 K;
  - so between the two, 10-25 %.

  The source is not empty, and the class's audit closes.

### Step 1: result (`c8073187e`, the class alone, M)

- 3 of 3 tests pass. The bounded branch runs, as A1 measured on the same code (the refusal branch prints nothing; the class writes no report).
- 1a: the empty source's state matches `NetworkReduction.ambient(model, inventory.ambient())` to the bit in pressure and temperature. The receiver gains the whole charge.
- 1b: the rigid source ends at 33.9 kPa (expected 33.8), 15.5 % of its charge left (expected 11-21 %), 254.9 K. Discharge over suction is 2.9995, 5 steps were accepted, and the audit closed. It is not emptied.
- The method left `tools/merge-lane/left-out.txt`, with a dated comment line.
- Code guide: no change (a test only).

## Step 2a (B): where 0.37.3 gave tank 4 its 3.484 kg (a read of the stored runs B1 and B2, no run)

From the flow, in the island's first accepted step, on both codes alike:
- Both codes refuse the 0.2 s step and then accept a 0.1 s step with the same state change, 0.0038714513657918 (14 digits; B1 and B2, `ATTEMPTS` attempt 1).
- At the start of attempt 3, after that step, tank 4 holds 3.4843062292126 kg and 193.57545830378 mol on both, the same to 12 digits (B2's first failed solve; B1's second, inside its accepted attempt 3).
- So there is no fill at build. The trace review had compared head's attempt-0 state with 0.37.3's attempt-3 state; it is corrected in place.
- What does differ at the same point: junctions 0 and 1. On 0.37.3 they hold minted LNG gas (1.0 kg each, 164 and 168 K). On head they hold the ambient N2 (1.1454 kg, 298 K), although pipes 2 and 3 carry 2.29 kg/s through junction 1.
- Head's empty tank 4 at 2,021 is the physically right start: it is empty on both codes when the generator is placed.

## Step 2 (B): expectation, written before run B3

At the last failed solve (ordinal 68, dt 2.4e-17 s), the trace's linear test says the true slope of junction 1's `equilibrium#2` along the Newton direction is about −2.3e-10, against +1.0e-9 from the factored Jacobian. So one or more entries of that row differ from the central difference by more than the difference's own error. The table should name which entries, of kinds (i) to (iv).

## Step 2b: result (run B3, cold 6's third and last run, M; probe `04f73c677`)

**The seed held as before:** tick 2,023, residual 1.0000103106699854e-9, 68 failed solves. The table is at failure 68 (dt 2.4e-17 s), for junction 1's four equilibrium rows (`tmp/hold-trace/b-run3-head-trace.txt`).
- **How the entries are built:** the block sweep (`differentiateEntries`), one-sided differences at step 1e-6×scale. No exact entry, no chord: the stall's iterations are fresh. 50 colours.
- **Pattern and colours:** every column whose central difference is not zero is declared for the row, and no other column of its colour touches the row. So it is neither (i) nor (ii).
- **The entries:** every non-zero entry of the four rows differs from the central difference by 1e-7 to 1.2e-5 relative. The central difference's own error, from h and h/2, is 1e-10 to 1e-8 absolute, far smaller.
  - Largest: `equilibrium#2` × `ratio[c2,s0]`: built −0.0912066453, central −0.0912055422 (abs 1.10e-6, err 4.7e-10).
  - Then `ratio[c0]`, `ratio[c1]`, `ratio[c3]`, `n[c3,s1]` and `T` (3e-6 to 5e-7 relative) in all four rows.
- **What the error is:** the central differences at h and h/2 agree, so the row is smooth there. The error is the forward difference's own truncation error, not a kink (iii) and not a tangent (iv).
- **It explains the stall (C):** along the trace's Newton direction, the ratio[c2] and ratio[c1] entries' errors alone contribute +8.8e-10 and +3.0e-10. That is +1.18e-9 of the 1.23e-9 by which the Jacobian's prediction (+1.0e-9) misses the true slope (−2.3e-10). The direction lies along the near-singular pivot (3.6e-8), where a relative error of 1e-5 in an entry is the whole step.

| Row × column (junction 1) | Built (block, one-sided) | Central, h | Central, h/2 | Relative gap |
|---|---|---|---|---|
| `equilibrium#2` × `ratio[c2,s0]` | −9.120664532e-2 | −9.120554216e-2 | −9.120554263e-2 | 1.21e-5 |
| `equilibrium#2` × `ratio[c1,s0]` | 1.593239499e-1 | 1.593245156e-1 | 1.593245155e-1 | 3.55e-6 |
| `equilibrium#2` × `ratio[c0,s0]` | 8.293509485e-3 | 8.293550598e-3 | 8.293550570e-3 | 4.96e-6 |
| `equilibrium#2` × `n[c3,s1]` | 5.713711026 | 5.713692698 | 5.713692715 | 3.21e-6 |
| `equilibrium#2` × `T` | 7.172743004 | 7.172739131 | 7.172739132 | 5.40e-7 |
| `equilibrium#2` × `n[c2,s1]` | −37.98650873 | −37.98650877 | −37.98650881 | 1e-9 |

**A stop (brief, 2c):** none of (i), (ii), (iv); no kink. No fix is built. Options for the parent, with numbers (C, candidates, no run):
1. **Exact tangents of the equilibrium rows** (the `exactEntries` path, from the fugacity model's derivatives in n, ratio, T and lnP), for every node's equilibrium rows. The entries are exact, so the stall's mismatch goes. The largest work. It moves the Newton path of every two-phase node.
2. **A smaller forward step** (`differenceStep` 1e-6 to 1e-7 in `PassiveStepSolver.solvePasses`).
   - Truncation error 10 times smaller: about 1.2e-10 along this direction.
   - Rounding error: the row's one-ulp noise of 2e-15 over a step of 1e-7×10 gives about 2e-12 along it.
   - Under 1e-9 in total. One constant, but every Newton path and reference moves (chain-100 is then not exact).
3. **Central differences** in the block sweep: entries to about 1e-10 here (mismatch about 1e-13 along the direction). Twice the Jacobian's residual evaluations (738 builds in the held interval). Every reference moves.
4. **A stall tolerance** (trace review, B option 2): accept a line-search stall within k×1e-9. With k = 2, cold 6, 101 and 803 pass. No reference moves, but it hides real stalls up to 2e-9.

Cold 101 and 803: whether their stalls lie on the same path (forward-difference entries on a near-singular direction) is a candidate only. No run.

## Step 3 (C): run C2, written before it ran

Cold 431 on `4e03164b4` (the fix of step 2), alone on one thread, the probe on island 42 from tick 9,785. It decides whether the hold at 9,785 (line search stalled at residual 1.72, pass 1, 0 of 23 attempts accepted) remains. If it does, it decides the failed solves' history, the largest row with its node and kind, the direction, the pivots, what the interval holds, and the largest row's Jacobian against central differences. The trajectory before 9,785 follows the fix's Newton paths and the wall-time cadence, so the hold may also move.

### Step 3: result (run C2, M)

- With step 2's fix, cold 431 alone on one thread runs to its end, tick 14,158, with no hold (`tmp/hold-trace/c-run2-head-report.txt`).
- After 9,785, 301 Newton solves failed and their steps recovered.
- Island 42's intervals from 9,785 are light: 18 Newton solves and 3 of 3 attempts accepted each. In run C1 the interval at 9,785 held, 0 of 23 attempts accepted.
- The run's heaviest interval is 2,385–2,485 (262 Newton solves, 84 attempts, 52 accepted), against 629 at 4,985–5,085 in C1.
- The trajectory differs from C1 (the fix's Newton paths and the wall-time cadence), so this is the cleared hold of one run. The final lane is the seed's next run.
- Item stopped as briefed; run 3 was not needed.
- The wall-deadline holds at 2,685 and 4,985 are not traced further: with the slice cadence on wall time they follow the machine's load (`IslandClock.performanceSample`, listed for the owner).

## Step 2c: what was built (`4e03164b4`), the option the parent chose (option 1, the closed form)

**Verification of the law before the build (C, no Gradle):** `tmp/hold-trace/verify-law.mjs`.
- From run B3's central differences of junction 1's four rows, the layout part of the closed form gives, per pair of columns (N_j, ρ_j), two equations in the two thermo sums.
- The sums solved from them satisfy Gibbs–Duhem (Σ_j n_jm ∂ln φ_i/∂n_jm = 0) in both slots of all four rows, to 1e-8 to 2e-5 relative, the precision of the 7-digit print.
- Without the slot-total terms the same check fails at order 1 (the negative control).
- Not computed from the trace: the directional slope along the stall's Newton direction. The trace printed only the direction's ten largest components; the amount columns left out, each under 8.3e-9, can add up to 3e-7. The test measures it on the rebuilt state instead.

**The code:**
- `PhaseLayout.equilibriumEntries`, beside `equilibriumResidual`: the closed form for the node's own columns, with its derivation and the exact and inexact cases in the javadoc.
- `HydrocarbonModel.Tangent.componentCount`.
- `StepEquations.exactEquilibriumEntries`, written in the block sweep (after the junction slopes, from the node's tangents) and in the coloured fallback (`exactEntries`: one residual and the node's tangents).
- Vessels and junctions alike.

**Where the code differs from the parent's sketch:**
- The decode's largest slot takes the remainder (the same split), so the shares are read through `slotShare`.
- A component on one slot has no row, but its amount column moves its slot's total.
- The step's composition shift does not enter a slope taken at the base point.
- Water's share adds to a phase's volume and enthalpy only (`Tangent.at`), so neither of these makes a row inexact.
- Inexact, keeping the sweep's difference: a phase without a tangent, a component past the tangent's list, and solid-moment columns.

**Not removed:** `PhaseLayout.differenceStepScale`'s trace rule. The vessel closure's own Newton systems (`PhaseLayout.java:729` and `778`) still difference the same equilibrium rows, and `VesselCrystals` (line 391) reads a fluid total through a logarithm.

**Test `EquilibriumRowSlopeTest` (4 of 4, M):**
- 146 entries in closed form at cold 6's junction 1 and tank 4 (rebuilt from run B3's unknowns) and at a three-slot water, n-pentane and nitrogen state. The largest gap is 0.20 to 0.25 of its bound (4 times the two-step error, plus the rows' rounding over h, plus 1e-9 relative).
- The oracle's step is cbrt(ε)·max(|x|, 1). At cbrt(ε) of the junction's small ethane amount (1.5e-7), both differences stood 2.2e-8 off the value that steps from 3e-7 to 2.4e-6 agree on, which is also the closed form's. That is a rounding step of the residual, not a slope.
- Junction 1's `equilibrium#2` along the stall's direction: closed form −9.909e-10, central −9.95e-10 and −9.77e-10 (two steps), forward differences −5.04e-11. Forward differences miss by 9.4e-10, the size of the stall.
- The step from the junction (tank 4, junction 1, tank 7) converges in 6 Newton iterations at 1e-14 s (residual 2.4e-11) and at 3.4 ms (7.6e-11).
- None of the 146 entries needed the difference path, so the inexact cases are not exercised by this test.

**Selected classes (once, `affected.mjs select` at `4e03164b4`, 4 workers, recorded; load sets saved):**
- 566 of 678 `test` classes and 11 of 11 hold gates: 581 result files, 3,662 tests, 0 failed. No pinned assertion moved.
- chain-100 was selected and left to the final lane, as briefed.
- The 33 junction lines are identical to this morning's lane, floats included.

**Printed lines that moved** (`tmp/hold-trace/printed-moves.mjs`): this morning's lane against this run, less the 48 classes whose lines already differ between two runs of the same code (the 0.38.0 lane and this morning's lane). 29 classes, 275 line pairs, listed in `tmp/hold-trace/step2-run/printed-moved.txt`.
- All are last-digit moves (1e-16 to 1e-10 relative) of the same roots, except:

  | Test | Line | Old | New |
  |---|---|---|---|
  | `LiquidHighPointTest` | `LIQUID_HIGH_POINT_GAS` | top 7,583.1853 Pa, 18 steps accepted, 13 refused | 7,583.1646 Pa, 19 accepted, 14 refused (2.7e-6 relative) |
  | `PortLineFirstOpeningTest` | first opening | 28 passes, 54 Newton solves, 573 iterations, 1,587 backtracks | 23, 34, 318, 310 |
  | `PortLineFirstOpeningTest` | roles first opening | 120 iterations, 133 backtracks | 88, 156 |
  | `CrystalFlushBudgetTest` | row E intervals 2 and 3 | 28,137 and 58,302 checkpoints | 32,840 and 60,136, same substeps and states |
  | `CrystalFlushBudgetTest` | vessel UV | kernel evaluations 49,363 cold, 8,135 warm | 49,536 cold, 8,035 warm |
  | `BlockJacobianEquivalenceTest` | polar chain | reference spread 6.412e-7 | 3.372e-7 |

- The closed form adds no residual evaluation to a Jacobian. Where the Newton path changed, the iteration counts moved both ways, as listed.

## Step 5: the final lane, once (`LANE_OUT=tmp/final-lane bash tools/merge-lane/lane.sh head` on `0ccf06f06`, M)

**Selection:**
- Test step: no class. The passes of step 2's run, recorded at `4e03164b4`, stand, and nothing a test loads changed after them.
- chain-100: due (`PhaseLayout` changed).
- GameTests and campaign: due (`StepEquations` changed since their stamps at `30494c5ef`).

| Step | Result |
|---|---|
| chain-100 | not exact: state/moles 5.257e-15 relative, temperature 1.705e-13 K, phase fraction 3.331e-16, flow 2.996e-12 relative (the parent's reading; gate 1e-6, 1e-4 K, 1e-6, 1e-3). Not re-captured, because the lane is not green |
| GameTests | 141 of 141 |
| Campaign | 68 watch seeds; harness exit 0 on every line; refused 0; no CLOSURE breach |

| Line | Clean, this morning | Clean, final lane | New holds | Cleared | Class moved |
|---|---|---|---|---|---|
| cold random (18) | 10 | 12 | none | 72 E5, 431 F | 6 E5 to E6, 473 E6 to E5 |
| bundled random (14) | 11 | 11 | **241 E6**, 579 F | 59 F, 431 E6 | none |
| coking random (36) | 27 | 27 | **678 E5**, 118 F, 157 F | 397 E5, 707 E6, 908 F | 6 E1 to F |

Coking was compared by hand from the watch tables (`compare.mjs` prints no coking line).

**The stop (brief, step 5):** cold 6 is still held, and two watch seeds newly hold in a class other than F. Fixed nothing and ran nothing again; the new F holds (bundled 579, coking 118 and 157) are not replayed.
- **Cold 6:** island 39, tick 2,023, committed 2,021 (as before), "Newton iteration limit at residual 1.0012247e-9; active-set pass=0". Reasons: 57 line-search stalls, 11 iteration limits, 1 active-set cycle, 1 state-change refusal.
  - The stall's level is unchanged at about 1.001e-9: the closed form changed how the step fails, not that it fails.
  - The rebuilt junction of `EquilibriumRowSlopeTest` converges and the island does not. What still blocks it is not known, and cold 6 has had its three runs.
- **Bundled 241** (clean this morning): island 26, committed 3,224, "Newton iteration limit at residual 2.2559e-4; active-set pass=0", 20 iteration limits.
- **Coking 678** (clean this morning): island 40, committed 5,282, "Newton line search stalled at residual 1.7018e-9; active-set pass=0". Reasons: 49 stalls, 11 solid transitions inside a step, 1 boundary reopen.

## Step 5b: the oracle extension (`1af8828e6`, M)

`EquilibriumRowSlopeTest` was run alone, twice. The first run's coking case failed in the test's oracle: its central step (6e-6 in X) took a trace amount below zero. After capping that step at a quarter of the unknown, 7 of 7 pass. Every entry the routine declares exact is within its bound, so the test finds no defect in `4e03164b4`.

| State | Closed form | Differenced | Largest gap / bound |
|---|---|---|---|
| cold 6 tank 4 with 2 kg of dry ice (solid moments) | 40 | 12 (solid columns) | 0.242 |
| coking seed 4's stock at 753 K with 1.123 kg of coke | 760 | 57 (solid columns) | 0.493 |
| cold 6 junction 1, vapour tangent left out | 0 | 40 | within the forward difference's 1e-4 |

In all six layouts `balanceRows` and `junctionRows` both end at `conservationRows()`.

## Step 6 (the owner's choice "trace cold 6 first"): run B4, written before it ran

Run B4: cold 6 alone on one thread, head code (the source of `0ccf06f06`), island 39 from 2,021, watched node 1 (junction 1, id 5). The probe is `hold-trace-0380-probe.diff` plus the B4 prints (`trace/hold-trace-0380-b4-probe.diff`). The final lane ended at "Newton iteration limit at residual 1.0012247e-9", so the last failed solve may be an iteration limit, not a stall. At every failed step solve the probe rebuilds a fresh Jacobian at the failed point, with the solver's own `differentiate` and factorization, before it prints.

What each print decides:
1. **Inherited or not.** `CONVERGED` (the last solve of the last accepted attempt: its norm and five largest rows, with junction 1's equilibrium rows) and `B4_START` (the failed solve's iteration 0).
   - If the stuck row stands at about 1e-9 at iteration 0, and between 5e-10 and 1e-9 at the acceptance, the residual is inherited: an accepted step left the row just under the tolerance, and the next step starts from there.
   - If the row starts larger and the solve brings it down to 1e-9, the level is the solve's own.
2. **Per iteration** (`IT` lines): norm before, chord or fresh, `maximumStep` and the unknown that bounds it, each trial's step, projection and norm (with the natural merit when the norm does not fall), the step taken, and the smallest pivot.
   - A bound below 1 on every iteration, set by one unknown, points to (c), the step bound.
   - Steps accepted by the merit test while the norm stays at 1.00e-9 explain an iteration limit: the merit falls and the residual does not.
   - Full steps (a = 1) whose norm does not fall point to the linear model: (a) or (b).
3. **At the stall point, with the fresh Jacobian:**
   - **3a** `B4_LINEAR`: the largest |J d + f|. The LU (`UpLookingLu`: row partial pivoting, no threshold, no pivot floor and no replacement; it refuses only a zero pivot; `SparseLuSolver` refines up to 4 times against a 1e-10 backward error) should give |J d + f| ≤ about 1e-15 relative. If it does not, (c) holds in its pivot form.
   - **3b** `ALONG`: the rows where J d differs from the central difference along d by more than that difference's own error plus 1e-12. Equilibrium rows of junction 1 listed here would mean `4e03164b4` missed them. Other rows listed (vessel or junction balances, the energy, the wall, the pipe laws) are candidate (a), named by node and kind.
   - **3c** `SCAN`: the norm along d from a = 1e-8 to 1. If no a gives a norm under 1e-9, and the stuck row falls while another row rises to about 1e-9, the system has no nearby point under the tolerance along d: (b), when 3b lists no row. If some a gives a norm under 1e-9 that the line search's trials missed, the search's step sequence or its projection (c) is the cause.
   - **3d** `B4_STUCK_ROW`, `B4_D`: the stuck row's five largest entries and d's ten largest components, which show what d moves.
4. `B4_IDENTITY`, `B4_NODE`, `B4_BOUNDS`: the stuck row (node, kind, component, slot), junction 1's T, P, slot amounts and liquid share, and any amount at or within 10 times its clamp floor (projected when at it), a negative solid unknown, or a control value.

These are read at two solves: the first failed solve after the last accepted attempt, and the last failed solve.

## Step 6: result (run B4, M; probe `trace/hold-trace-0380-b4-probe.diff`, output `tmp/hold-trace/b-run4-head-*`)

**The run repeats the lane to the bit:** tick 2,023, "Newton iteration limit at residual 1.0012247142476838e-9; active-set pass=0". 102 attempts, 32 accepted, 71 failed solves. The probe's extra Jacobian at each failed point adds to `jacobianBuilds` and to nothing else.

**Expected:** a residual that an accepted step left just under 1e-9, and that the next solve cannot lower. The question was why it cannot.

**What the run shows, in order:**
1. **Inherited, yes.**
   - Junction 1's `equilibrium#2` was a true root (|row| ≤ 1.5e-14) in every accepted solve through attempt 13 (dt 7.5e-3 s).
   - From attempt 15 on, every accepted solve ends with that row negative and largest: −3.8e-13, −3.6e-12, −1.4e-11, −1.1e-10, …, −9.06e-10 (attempt 51), then −9.9986e-10, −9.9885e-10, −9.9998e-10, −9.9916e-10, −9.9939e-10 and −9.9976e-10 (attempts 80 to 92), after 12 to 21 iterations each.
   - The last accepted attempt is 92 (dt 3.08e-15 s), whose solve ended at a norm of 9.997583e-10. Its five largest rows are all junction 1's: `equilibrium#2` −9.9976e-10, `#1` −6.52e-10, `#0` −5.44e-10, `#3` 8.89e-11, `netFlow` −5.7e-12.
   - All nine later failed solves (attempts 93 to 101) restart from that state. At iteration 0 the norm is 0.881, all of it `pipe0.law` (the step's restarted flow), with junction 1's four rows exactly as accepted (−9.9976e-10 …).
   - Each solve clears the pipe in 17 iterations. The row then settles at −1.0012e-9 to −1.0022e-9 and stays there.
   - In the last run of halvings (attempts 72 to 79), the failed norms fit 1.0e-9 + 168 dt: 2.06e-9 at 6.3e-12 s, then 1.53, 1.26, 1.127, 1.060, 1.026, 1.0095 and 1.0010e-9.
2. **Per iteration** (failed solves 93 and 101, the same):
   - `maximumStep` is 1, with no bounding unknown, on all 30 iterations. No trial is projected.
   - Iterations 0 to 17 take full steps (chord or fresh), down to 1.016e-9.
   - From iteration 18 on (fresh every time), the full Newton step raises the norm to 1.8e-8 at first, and later to 2e-6 or even 1.1e-3.
   - The search halves to a = 3.1e-2, 4.9e-4, 1.2e-4 or less, and is accepted on a norm change of 1e-13 or so. The merit test never accepts; it only rejects.
   - The smallest pivot (complete pivoting, row-equilibrated) falls from 1.2e-7 at iteration 18 to 5e-10 to 3e-9 at iterations 19 to 29.
   - The solve ends on the iteration limit, 30.
3. **At the stall point, fresh Jacobian and its step d:**
   - **3a.** max|J d + f| = 7.9e-19 (solve 93) and 6.8e-19 (solve 101), against |f| = 1.0e-9: the LU's answer is exact. `UpLookingLu` has no pivot threshold, floor or replacement; it refuses only a zero pivot. **(c) is refuted:** no step bound, no projection and no pivot rule acts.
   - **3b.** Along d, J d equals the central difference on every row except 3 (solve 93) or 5 (solve 101): junction 1's `enthalpy` (2.8e-12 against 2.8e-11 to 5.0e-11), its `netFlow` (5.8e-12 against 2.9e-11 to 5.1e-11), `pipe3.law` (−5.5e-13 against −7.4e-12 to −1.4e-11), and at solve 101 its `equilibrium#3` (−8.90e-11 against −8.72e-11) and `#0` (5.445e-10 against 5.461e-10). All are under 5e-11 absolute. On the stuck row, J d = 1.00224e-9 against a central difference of 1.0018e-9 (a = 1e-3). **(a) is refuted:** the linear model is right in every row to better than 5 % of the tolerance.
   - **3c.** The scan along d (solve 93): the norm is 1.002240e-9 ± 1e-14 for a ≤ 1e-5, then 1.0029e-9 (1e-4), 1.074e-9 (1e-3), 8.26e-9 (1e-2), 7.28e-7 (0.1) and 7.27e-5 (1). The stuck row carries the norm at every a, and no other row takes over. Fit: R(a) = −1.0022e-9 + 1.0022e-9·a − 7.27e-5·a². The best reduction along d is (1.0022e-9)²/(4 × 7.27e-5) = 3.5e-15, at a = 6.9e-6. Solve 101 gives the same, with curvature 2.14e-5 and a best reduction of 1.2e-14.
   - **3d.** The stuck row's largest entries are `n[c2,s1]` −37.99, `T` 7.17, `n[c3,s1]` 5.71, `n[c0,s1]` 0.99 and `lnP` −0.91. d is a phase-split move with the amounts unchanged (each |d| < 1e-17): `ratio[c2]` +1.57e-2, `ratio[c1]` +1.03e-2, `ratio[c0]` +8.8e-3, `ratio[c3]` −8.5e-4, `T` −3.9e-5, pipe 3 and 2 flows ±5e-5, `lnP` −1.6e-7. On the stuck row, the ratio terms of order 1e-3 cancel to 1e-9.
4. **Identity and state.**
   - The stuck row is junction 1's (node 1, id 5) `equilibrium#2`: component c2 (ethane), vapour over the reference slot, the liquid.
   - Junction 1: 118.9027 K, 133.078 kPa. Vapour holds N2 19.885, CH4 19.025, C2H6 0.951 and CO2 0.039 mol. Liquid holds N2 0.00096, CH4 0.0154, C2H6 0.0599 and CO2 0.911 mol: a liquid that is 91 % CO2, with 2.41 % of the moles liquid (3.1e-5 m³ in 0.288 m³).
   - No unknown of junction 1 is at a bound. The only amounts at their floor are junction 0's CH4, C2H6 and CO2 (it holds N2 alone; projected, and not in d).

**The mechanism (M, and C where marked):**
- Since attempt 15, junction 1's two-phase equations have had no root near the accepted path.
- Over the other rows' solution set, the least |`equilibrium#2`| crept up from about 0 to 1.0e-9, and every accepted step was accepted at that floor while it was under the tolerance.
- At the stall, the Jacobian is nearly singular (smallest pivot 5e-10 to 1e-8) and exact. Its Newton step d, of 1.6e-2 in the ratios, is the move that would cancel the row's 1e-9 linearly. Along d the row's curvature (7.3e-5 per unit step squared) is 7e4 times its slope, so no step lowers the row by more than 4e-15.
- This is a fold (turning point) of the junction's V–L equations: **candidate (b) holds**, in that form. It is not two rows that conflict: one row's minimum over the others' solutions stands at 1.0e-9.
- Halving dt cannot help. The junction's rows hold no dt, and each restart from the accepted state lands at a floor of 1.0e-9 + 168 dt.
- **Which fold (C, candidate, not measured):**
  - d moves the light components between the phases at fixed totals, T and P, and the liquid holds 1/40 of the moles. So the near-singular block is dominated by the liquid's composition Hessian over its amount.
  - The fold is then the liquid at its stability limit: a CO2-rich liquid 98 K below CO2's triple point, near or past its spinodal in the cubic equation of state.
  - A real mixture there would deposit dry ice, or split into two liquids. The layout has no second hydrocarbon liquid slot.
- The early failed solves (attempts 14 to 24, dt 3.4e-3 to 1.06e-4 s) stall on the same row at 1.2e-2 to 1.8e-2, with the same near-singular structure (3b lists 19 to 27 rows there, all small beside 1e-2). Why their floor is 1e-2 while the half step converges is not read.

**The stop (brief, step 6):** nothing is built. Options for the parent:
1. **A check first (one scratch test, no seed run).** At B4's junction state (T, P and the slot amounts above), compute:
   - the smallest eigenvalue of the liquid's Gibbs Hessian (∂lnφ/∂n + δ/n − 1/N);
   - a tangent-plane stability test of the liquid;
   - CO2-I's saturation against the liquid (the solid's fugacity against the liquid's).

   It decides between "the liquid is unstable" (two liquids) and "dry ice should deposit", and gives the fold in numbers. Proposed first.
2. **The fold as a phase-set event.** A step solve that stalls on an equilibrium row of a two-phase node, with an exact Jacobian whose smallest pivot is under a threshold, hands the node to the phase active set (a stability test, then deposition or a phase change) instead of halving dt to 1e-17. This is structural and covers cold 101 and 803 and coking 678 if they are the same class (not read). Its form depends on option 1.
3. **Accept a stall within k·1e-9** (option 2 of the trace review). It would pass cold 6, but the junction would carry a two-phase state with no root, and the fold would be hidden. Not proposed.

## Step 7 (the parent's option 1, the check): written before it ran

The scratch class is `ScratchColdFoldCheckTest`, kept as `tools/drum-hold-replay/trace/ScratchColdFoldCheckTest.java.txt`. It uses the cold harness's own model (`FluidThermodynamics.forNetwork` on `PilotCryogenicTestCatalog`, CO2-I its crystal) and B4's stall state as literals: junction 1 at 118.902688 K and 133,077.9 Pa, its vapour and liquid slot amounts as `B4_NODE` printed them. Run alone, once.

Attempt 13's accepted state (the last true root) is not in B4's trace: the probe printed rows, not states, for converged solves. As a stand-in for a root, the check reads the engine's own TP flash of the same totals at the same T and P.

Expected (the parent's figures, C):
- CO2's sublimation pressure at 118.9 K is a few Pa, against a CO2 partial pressure near 3 kPa in the junction, so the junction is supersaturated in dry ice by a factor of order 1e3.
- Ethane's partial pressure, 3.2 kPa, is about ten times its vapour pressure, so an ethane-rich second liquid is wanted.
- The 91 % CO2 liquid holds ethane at an activity coefficient near 170, at the edge of a liquid-liquid split.

What each print decides:
1. **The liquid's stability.** A = √(n_i n_j)·∂ln f_i/∂n_j, with the trivial direction √n projected out. λ_min near 0 means the liquid is at its spinodal: the fold is the liquid's stability limit. λ_min of order 1 refutes it, and the fold then lies in the V–L split, read by the second print: λ_min of the TP flash's Hessian, (F_L + F_V) scaled by √(n_L,i n_L,j), near 0.
2. **The tangent-plane test of the liquid.** A negative least tm (Michelsen's modified distance, 1 − ΣW) means the liquid is unstable, and its trial composition names the second phase.
3. **Dry ice.** f_CO2 in the liquid and in the vapour over f of CO2-I (`NetworkCrystals.Crystal.logFugacityCoefficient`). A ratio above 1 is the supersaturation factor.
4. **A vessel with the same contents** (amounts, internal energy, volume 0.2885 m³), closed and refreshed by `InventoryEquilibrium` (`VesselCrystals.settle`): its phases, the kg of dry ice, the liquid left, and its closure's Newton counts. The closure returns only below `CLOSURE` = 1e-11, so it returning is the root. Then item 1's λ_min for the liquid left.

## Step 7: result (`ScratchColdFoldCheckTest`, run alone once, 1 of 1; its oracle needed no correction)

Inputs: B4's printed literals (T and P to 7 significant digits, so the state's equilibrium rows stand at 2.8e-7 instead of 1e-9; the same in every component). Labels: M measured by the class, R read, C computed by hand from M.

| Item | Quantity | Value | Reading |
|---|---|---|---|
| 1 | Liquid's scaled Gibbs Hessian, λ_min (√n projected out; others 0.99, 1.00) | **−0.0782** (M) | the 92 % CO2 liquid is past its spinodal: locally unstable |
| 1 | its direction (dn) | CO2 −1, C2H6 +0.856, CH4 +0.137, N2 +0.007 | CO2 traded for ethane: the liquid wants to split into a CO2 liquid and an ethane liquid |
| 1 | TP split Hessian (F_L + F_V), λ_min | **−0.0180** (M) | the junction's V–L split is a saddle of G, not a minimum; its direction moves ethane from the liquid to the vapour |
| 1 | the engine's TP flash of the same totals at the same T, P | another V–L split: liquid 2.352 mol (C2H6 39.6 %, CO2 36.3 %, CH4 23.1 %), vapour CO2 0.25 %; split Hessian **+0.565**, its liquid alone −0.813 (M) | a second, stable V–L family exists, but its liquid is itself unstable (it wants a third phase) |
| 1 | attempt 13's state (the last true root) | not in B4's trace (R) | — |
| 2 | Tangent-plane test of the B4 liquid, least tm | **−7.98** (M), from 7 of 8 trials (ethane-, methane-, N2-rich, the vapour, mixes, pure ethane) | a second liquid is strongly wanted |
| 2 | its composition | C2H6 96.97 %, CH4 2.77 %, CO2 0.19 %, N2 0.07 % (liquid root) | an ethane liquid |
| 2 | CO2-rich trial | tm −3.1e-5, converged onto the liquid itself (258 iterations) | the local instability of item 1 |
| 2 | ethane: f of pure liquid ethane at T, P / f in the junction / partial pressure | 335 Pa / 2,920 Pa / 3,171 Pa (M); ratio **9.5** (C) | the parent's "ten times over its vapour pressure" confirmed |
| 2 | ethane's activity coefficient in the B4 liquid | **144** (M) | the parent's "near 170" confirmed to 15 % |
| 3 | CO2-I fugacity at 118.903 K, 133 kPa (melting point at P 216.5 K) | 3.39 Pa (M) | the parent's "a few Pa" confirmed |
| 3 | CO2 fugacity in the vapour and in the liquid | 122.6 Pa in both (M) | the phases agree to the row's 1e-9 |
| 3 | supersaturation f_fluid / f_solid | **36.2** (M; `VesselCrystals.drive` 3.589) | the parent's ~1e3 is refuted: CO2's partial pressure in the gas is 130 Pa (C, 0.039 mol in 39.9 mol), not 3 kPa; most of the 0.95 mol is in the liquid |
| 4 | vessel closure, crystals inert (amounts, U −2.9226e5 J, V 0.28850 m³) | 1 Newton solve, 3 iterations, returns (below `CLOSURE` 1e-11) at 118.9028 K, 133.078 kPa: the B4 liquid and vapour, λ_min −0.0784, split Hessian −0.0182 (M) | the B4 point is a root of the vessel's own UV closure: a closure without crystals accepts the saddle too |
| 4 | vessel refresh, crystals allowed (`VesselCrystals.settle`) | 2 solves, 9 iterations; **0.0409 kg of dry ice** (0.929 of 0.950 mol CO2, 97.8 %) at 1.01 mm; 133.97 K (+15.1 K, the latent heat at fixed U), 148.93 kPa (M) | the vessel's answer is a root, and freezes nearly all of the CO2 |
| 4 | the liquid left | 0.548 mol, 2.6e-5 m³: C2H6 86.9 %, CH4 12.2 %, N2 0.58 %, CO2 0.26 %; vapour 39.41 mol (M) | the ethane liquid of item 2 |
| 4 | its stability | liquid λ_min **+0.932**, split Hessian **+0.575**, drive to CO2-I after −6.9e-13 (M) | stable, at the crystal's equilibrium |

**Expected against did:**
- Confirmed: dry ice should be there; ethane stands about ten times over its vapour pressure with an activity coefficient of order 150; the B4 liquid is at the edge of a liquid–liquid split.
- Sharpened: the liquid is past that edge, not at it (λ_min −0.078), and the junction's V–L split is a saddle (−0.018).
- Refuted: the supersaturation is 36, not of order 1e3. The gas holds 130 Pa of CO2.
- With crystals allowed, the vessel's own closure takes the same contents to a stable state (dry ice, an ethane liquid, the gas) in 9 iterations. Without crystals, the same closure accepts the unstable B4 point.

**What it means for the fold (C):**
- The junction's two-phase layout follows a V–L family whose liquid is the CO2 stand-in of `CarriedCrystals` ("below the triple point… the stand-in is held out and the rest split alone", `FluidTpEquilibrium.java:100-108`), with ethane dissolved in it.
- That family is a saddle of G here, and it turns (B4's fold) as the inflow moves the junction.
- The physical state, which the network can carry, is dry ice plus an ethane liquid plus the gas. Without crystals the fluid wants V + L + L (item 2, and the engine's TP flash), and the layout has no second hydrocarbon liquid slot.

## Step 7, item 5: where crystals can form today (R)

- **Only in a vessel, at its refresh.**
  - `InventoryEquilibrium.refresh(node…)` (`InventoryEquilibrium.java:94-124`) calls `VesselCrystals.settle` (`VesselCrystals.java:100-159`, D23: "the one place crystal mass moves"). It runs at each interval and solid-event segment start.
  - A junction takes the branch at `InventoryEquilibrium.java:99-105`: its buffer's solids are rescaled to its state, and nothing settles.
  - `mayConvert` (`InventoryEquilibrium.java:59-63`) excludes a junction holding no solids (`!node.junction()&&VesselCrystals.competes(...)`).
- **In a junction** (`JunctionCrystals.java`, D61): a crystal above its melting point melts on arrival. Below it, a crystal stays an inert population. Nothing freezes.
- **A junction's solid rows** (`PhaseLayout.java:536`, `solidRows` at `:591-597`): three aggregate moment rows that hold moments per kg at the seed's (`solidReference` from `seed.solidMoments()`, `:124`). The junction carries what arrives, at its seed's ratio, with no exchange with its fluid.
- **In a step's fluid** (`FluidTpEquilibrium.java:100-108`, `CarriedCrystals.carriedSplit`, `CarriedCrystals.java:122-140`): under `FLUID_CARRYING_CRYSTALS` no crystal competes. A crystal-rich product is restated as a stand-in liquid of the crystal's species beside the vapour, or the two products as two liquids when both are dense. The step's `PhaseLayout` has three slots (vapour, liquid, aqueous), so its junction carries the stand-in as its one liquid, which then dissolves ethane in the Newton (B4: 6 %).
- **What a junction buffer that deposits needs:**
  - (i) The junction branch of the refresh (`InventoryEquilibrium.java:99`) settles its buffer as `VesselCrystals.settle` does a vessel's: its moles, energy and holdup volume, taut at its pressure. Item 4 is that call, on cold 6's numbers.
  - (ii) The deposited population rides on the buffer's solid rows, already the junction's form.
  - (iii) `mayConvert`'s junction gate.
  - (iv) D23 and D61 amended (owner decisions).
  - (v) A trigger inside an interval. Cold 6's family ended about 0.05 s into the 2,021 interval (attempt 15), so a settle only at interval starts would not reach it: either the drive test at each solid-event segment start, or a stall like B4's (an exact, nearly singular equilibrium block of a supersaturated node) ending the segment at the last accepted step so that the refresh runs there.

## Step 7: bundled 241 and coking 678 at the hold (R, `tmp/final-lane/head/campaign-*-random-report.txt` STATE lines; this morning's lane: both clean, no STATE lines)

The STATE lines print no placeholder flag.

| Seed | Node (id, kind) | T K, P kPa | Phases (m³) | Solids kg | Note |
|---|---|---|---|---|---|
| bundled 241, island 26, residual 2.2559e-4 (20 iteration limits) | 3 JUNCTION | 304.5, 199.7 | liquid 0.00117 | 0 | 1 kg of crude; pipe 2 to the VOID carries 57.96 kg/s |
| | 7 RESERVOIR | 304.5, 294.5 | liquid 1.0000 | 0 | full |
| | 9 RESERVOIR | 304.3, 294.5 | oil 0.9949, free water 0.0051 | 0 | the one two-phase node; pipe 6 to the water generator closed |
| | 11 JUNCTION | 304.5, 294.5 | liquid 0.00117 | 0 | 1 kg |
| coking 678, island 40, residual 1.7018e-9 (49 stalls, 11 solid transitions in a step, 1 reopen) | 3 JUNCTION | 747.2, 331.5 | liquid 6.9e-4, vapour 0.0077 | 0.0224 | |
| | 4 RESERVOIR | 685.9, 343.9 | liquid 0.0117, vapour 0.988 | 1.123 | |
| | 11 JUNCTION | 305.6, 344.0 | **liquid 5.2e-6**, vapour 0.0294 | 0.0050 | nearly vanished liquid (1.8e-4 of its volume), beside the 267.6 K gas generator id 37 |
| | 24 RESERVOIR | 512.8, 331.6 | liquid 0.0012, vapour 0.9988 | 0.0515 | |
| | 29 JUNCTION | 711.3, 324.0 | liquid 2.1e-4, vapour 0.0220 | 2.3e-4 | |
| | 35 RESERVOIR | 684.7, 331.6 | liquid 0.0092, vapour 0.9908 | 0.551 | |
| | 39 JUNCTION | 691.4, 331.6 | liquid 1.2e-4, vapour 0.0172 | 0.147 | |

**The stop (brief, step 7):** nothing is built, and there is no seed run and no lane. Options for the parent and the owner (a physics choice):
1. **Junction buffers deposit crystals as vessels do** (item 5's (i) to (v)), with a trigger inside the interval. On cold 6's numbers (item 4): 41 g of dry ice, +15 K, and an ethane liquid that is stable; the equations have a root (9 iterations). It amends D23 and D61. Proposed.
2. **A second hydrocarbon liquid slot** for V + L + L without crystals. Large, and not the physical answer below CO2's triple point (dry ice is 36 times supersaturated). Not proposed.
3. **Fold detection alone** (B4's option 2), handing the node to the phase active set. It needs option 1's deposition to have somewhere to go, so it is the trigger form of option 1, not a fix by itself.
