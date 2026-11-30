# Hold fixes on 0.38.0: the pump-request test, cold 6, cold 431, merge preparation, final lane

Plan: [HOLD_FIXES_PLAN.md](HOLD_FIXES_PLAN.md). Trace: [HOLD_TRACE_REVIEW.md](HOLD_TRACE_REVIEW.md). Branch `claude/hold-trace-0380-ed35dd`. Labels: measured (M), read (R), computed (C), candidate.

Status 2026-11-30: step 1 is built. Step 2 stopped at 2c: the wrong entries are not of a kind the brief lets me build. Steps 3 to 6 wait for the parent's choice.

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
