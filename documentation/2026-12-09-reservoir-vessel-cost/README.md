# Slow drift and a reservoir-sized vessel (2026-12-09)

**Status:** Merged into main as 0.42.2 (2026-12-10). The cost review is concluded, step 0 confirmed the plan's
findings, and T1 (trend certificates) is built with the owner's budgets (B_state = B_flow = 1e-4, B_inv 1e-6).

The owner asked what it costs the fluid solver to simulate a very large pressure vessel equal to a natural crude
reservoir, drained at a normal well's rate. The owner then named the real problem: a very small rate of change, and
how to carry it cheaply.

## Answer so far

- A vessel's volume adds nothing to a solve: one node, the same as a separator drum. Precision holds to about
  3e10 m³.
- The cost is certification. Entry refuses any constant-rate T or P drift. The horizon is short (budget 1e-6). The
  renewal of a drifting certificate fails, because the replay's stale states read as drift, so each horizon costs 3
  solved intervals (measured). A liquid-full vessel's pressure drifts K/P times its inventory: 33 measured for live
  oil at 360 K and 25 MPa (40 assumed before the probe).
- T1 puts the drift into the horizon, with separate budgets for state and flow (1e-4 recommended). Renewal then
  reads each interval's own drift. On a liquid-full reservoir at 1,000 bbl/d, the share of intervals solved falls
  from 100 % to 10 % (4e5 m³) and to 2.1 % (2e6 m³).
- Separate from T1: a finite reservoir vessel still needs a placement charge and an audit scaled on turnover. A
  crude `GENERATOR` source avoids both.

## Documents

- [RESERVOIR_VESSEL_COST_REVIEW.md](RESERVOIR_VESSEL_COST_REVIEW.md): what such a vessel costs, its precision, the
  certification threshold V_min, and the audit.
- [SLOW_DRIFT_PLAN.md](SLOW_DRIFT_PLAN.md): T1 (trend certificates), the step 0 probe, the build steps, the tests and
  the pitfalls.
- [SLOW_DRIFT_PROBE_REVIEW.md](SLOW_DRIFT_PROBE_REVIEW.md): step 0's measured K/P, drifts, horizons, renewal cost and
  solver counters (`SlowDriftProbeTest`, now `TrendCertificateTest`).
- [SLOW_DRIFT_BUILD_REVIEW.md](SLOW_DRIFT_BUILD_REVIEW.md): T1 as built, its measured horizons and renewal cost, the
  moved results and the commits.

## Code areas

- Read: `science/fluid/solver/PhaseLayout`; `science/fluid/network/` (`PassiveIntervalSolver`, `StepEquations`,
  `InventoryEquilibrium`, `StepObservations`); `runtime/fluid/` (`IslandCertificate`, `Certificates`,
  `CertificatePolicy`, `IslandClock`, `FluidDeviceSpec`); `IChemE`.
- T1 changed: `IslandCertificate`, `Certificates`, `CertificatePolicy`, `IChemE`, `PassiveIntervalSolver.Result`
  and `FluidCheckpointCodec`, with a `FORMATS.md` row.

## History

- 2026-12-09: cost review written (`ab1851eaa`, corrected in `431ce5b49`).
- 2026-12-09: slow-drift plan T1 written. The review was corrected: a drifting certificate's renewal costs 3 solved
  intervals.
- 2026-12-09: step 0 probe `SlowDriftProbeTest` (`f18d8ccfc`) and its review: K/P 33 (not 40), horizons 14 and 149
  (C, D), every renewal 3 solved intervals, A and B never certify; T1's premises hold.
- 2026-12-09: T1 built (`a82f900d6`, `db7f837af`, `12392c04b`): horizons 9, 49, 499, 4,993 (A to D), each renewal one
  solved interval; replay revision `replay-2`; three `IslandCertificateTest` results moved as designed.
- 2026-12-09: T1 follow-ups: `TrendCertificateTest` (renamed), a refused revalidation through the coordinator
  (`d38073e44`); the plan's and the cost review's tables carry the measured numbers.
- 2026-12-10: the T1 branch `claude/slow-drift-probe-710a95` fast-forwarded into the batch branch at `7dedf28f0`
  after the main thread's review of the production diff.
- 2026-12-10: merge prep: main (0.42.1) merged in at `877553324`; CHANGELOG and code guide (`e53a19066`); version
  0.42.2 (owner); final lane at `e53a19066` green but for one boiler-batch GameTest that passed on its replay
  ([SLOW_DRIFT_BUILD_REVIEW.md](SLOW_DRIFT_BUILD_REVIEW.md), merge preparation); merged into main.
- 2026-12-10: after the merge, the owner's go-ahead: `StillFuelGameTests.aSolidStillsItemPortsFeedFuelAndGiveAsh`
  waits for ASH FULL to clear (the alarm clears at the slice after the take) instead of reading it in the tick of
  the take; its batch `still-feeder` passed alone (1 of 1). Merged into main under 0.42.2, no version bump (owner).

## Open items

- Tags 3 and 4 are appended in state format 57, with no new format number (offered for veto; merged as is).
- T2 (event limits so filling tanks certify) is not planned in detail.
