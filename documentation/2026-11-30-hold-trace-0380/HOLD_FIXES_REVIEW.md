# Hold fixes on 0.38.0: the pump-request test, cold 6, cold 431, merge preparation, final lane

Plan: [HOLD_FIXES_PLAN.md](HOLD_FIXES_PLAN.md). Trace: [HOLD_TRACE_REVIEW.md](HOLD_TRACE_REVIEW.md). Branch `claude/hold-trace-0380-ed35dd`. Labels: measured (M), read (R), computed (C), candidate.

Status 2026-11-30: steps 1 to 4 are built and committed (step 2 in the parent's option 1). Step 5, the final lane on `0ccf06f06`, stopped the batch: cold 6 still holds, and bundled 241 and coking 678 newly hold outside class F. chain-100 is not re-captured and there is no release commit; steps 5 and 6 wait for the parent's decision.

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
