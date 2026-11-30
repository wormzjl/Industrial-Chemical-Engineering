# Flow difference side: review

Brief: the main thread's, owner 2026-11-30 "Approve, build". Numbers: `../2026-11-30-trace-floor/BUNDLED_241_CRAWL_REVIEW.md`, section "Cold 101 and 803". Branch `claude/trace-floor-0382` (merge `a485ddcd0`, code and test `b1de3cc1c`). Labels: measured (M), read (R), computed (C).

## Summary

**Expected.** A pipe's rows have a kink at zero flow: what the pipe carries, and what its law reads, comes from its upstream end. The Newton step moves a small flow far less than the difference step `h` (1e-6 kg/s for a small flow), so the slope it needs is the one on the flow's own side.

**What the code did (R, M).** A flow column was a forward difference of `h`. From a negative flow `F` with `|F| < h`, that difference gives `near slope x |F|/h + far slope x (F+h)/h`, the slope of neither side.
- **Cold 101:** pipe0 at −5.8190e-7 kg/s. The Jacobian along the step was 0.5819 of the central difference, so the Newton converged only linearly and stopped on the iteration limit at 3.0567e-8, at every step size.
- **Cold 803:** pipe1 at −4.1e-8 to −8.4e-7 kg/s. Its flow entries (−1.1e7 to −6.9e7) all reduce to one far-side slope, 7.1e7, while the row is flat in the flow on the near side. The line search stalled at 0.1829.
- **Bundled 241:** the water row's flow entry was 3.03, where the near side's slope is 6.8e6.

**The rule (`b1de3cc1c`).**
- `SparseNewton.Equations.differenceSide(column, value, step)` gives the signed step a column is differenced by; by default it is `step`.
  - The coloured sweep takes its steps from it, and `pattern.derivative` divides by the signed step.
  - The bounded one-sided fallback (sign 1, then −1) is unchanged.
- `StepEquations.differenceSide` returns `−step` for a flow column (`edgeOffset` to `edgeOffset + pipes`) whose value is below zero and whose forward step would cross zero; otherwise `step`.
  - The block sweep's edge loop uses it, and `write` divides by the signed step.
  - Control and filter columns lie after the edge range, so they stay forward (R, `StepEquations.java:322-324`).
- Node columns and every other `Equations` implementation keep the forward difference.
- Unchanged: `differenceScale`, the 1e-6 difference step, flows at or above zero or at or below −h, and `BALANCE_RESOLUTION`.

**Test `FlowDifferenceSideTest` (2 of 2).** The rig: two 1 m³ tanks of nitrogen and methane (90/10 and 10/90), joined by one pipe, after one accepted step.
- **The rule:** −h at −5e-7; +h at −2e-6, 0 and +5e-7; +h for a node column.
- **The entry:** with the flow set to −5e-7 kg/s, the receiving tank's row that moves most with the flow is the balance of the component the tanks differ in. Its entry equals the central difference taken wholly on the negative side (±1e-8 kg/s), within 1e-4 relative.
  - The test reads the existing package accessors (`acceptedEquations`, `acceptedPoint`, `differentiateEntries`); no production accessor was added.
  - Before the rule, the entry was half of each side's slope at this flow. This comes from the formula; the test is not run with the rule removed.

**Selected run** (`affected.mjs select --since e4db2774d`; 406 test classes, 6 hold gates and 1 equipment gate; 4 workers): 2,731 tests, 0 failed. chain-100, the GameTests and the campaign were not run (no lane).

**The three seeds** (alone, one thread, no probe, plain budget, the harnesses as the lane runs them; M):

| Seed | Before (0.38.1 trace / floor) | Now |
|---|---|---|
| cold 101 | held at tick 1,294, island 28 | holds 0, end 13,292 |
| cold 803 | held at tick 2,448, island 40 | holds 0, end 14,441 |
| bundled 241 (floor at 1e-5) | holds 0, end 13,397; 471 attempts, 1,281 Newton iterations, 420 Jacobian builds | holds 0, end 13,397; 471 attempts (451 accepted), 1,189 Newton iterations, 330 Jacobian builds; island 26 ends FULL |

Cold 101 and 803 ran in one invocation (`tmp/flow-side-cold/`). Together they took 804 step attempts (424 accepted) and 12,946 Newton iterations. Those are exactly the sums of the main thread's scratch runs: 608 + 196 attempts and 10,464 + 2,482 iterations.

**Open:**
- Island 26 of bundled 241 steps every interval instead of replaying.
- A chord Jacobian kept across a flow's change of sign was not looked at.
- The trace-floor lane predates both the floor and this rule.

## Printed values that moved (against the 1e-5 floor's selected run; M)

No assertion, gate or pinned reference failed, and none was edited.

**Counts and trajectories:**

| Class | Lines | Largest move | Example (old → new) |
|---|---|---|---|
| `PortLineFirstOpeningTest` | 3 | Newton iterations 88 → 135; backtracks 156 → 339; Newton solves 28 → 29; active-set passes 8 → 9 | flows unchanged (83.5469/83.5469); the same 3 attempts, 2 accepted |
| `StagnantJunctionTest` | 4 | interval 9: substeps 4 → 1, rejected 5 → 0 | flows −5.906e-6 → −5.783e-6 kg/s; pressures within 1.1 Pa of 1.166 MPa |
| `TraceStepFloorTest` | 1 | Newton iterations 5 → 4 | residual 1.424e-10 → 2.867e-10; trace 1.24e-26 → 1.06e-24, against its floor 1e-10 |
| `ExtremeTopologyIslandTest` | 11 | one case's Newton solves 76 → 75 | ledger worsts at 1e-16 to 2e-15 |
| `PhysicalFluidTopologyTest` | 1 | 2.8e-3 relative, on a 1e-5 kg liquid trace | upper liquid 1.01178e-5 → 1.00891e-5 kg; pressures −0.30 Pa of 103.4 kPa |
| `ReliefValveWorldTest` | 1 | 5.8e-5 relative | relief 1.110864 → 1.110928; drum 300,066.66 → 300,054.06 Pa |

**Rounding level:**

| Class | Lines | Largest move | Example (old → new) |
|---|---|---|---|
| `MixedGasJunctionTransientTest` | 10 | 1.7e-14 (junction share) | ledger worsts 7.9e-16 → 4.7e-16 |
| `VirtualJunctionHoldupTest` | 4 | 3.9e-11 (junction energy share) | ledger and mass drift at 1e-16 to 3e-15 |
| `RigidVesselTest` | 1 | 1.2e-14 | level 0.7874764501148895 → …8799 |
| `FluidDataRangeIslandTest` | 1 | 3.4e-15 | 302.38866231879604 → …795 K |
| `CarriedGasTest` | 1 | 2.1e-15 | 103,769.43156274314 → …292 Pa |
| `SealedDischargeTest` | 1 | a subnormal flow | −6.47e-322 → 7.58e-320 kg/s |

The other moved lines are timings, allocations and line order: `CrudeUnitSampleTest`, `BatchStillTest`, `ExchangerRelayTest`, `PassiveStepSolverTest`.
