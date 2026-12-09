# Slow drift and a reservoir-sized vessel (2026-12-09)

**Status:** Planned (2026-12-09). The cost review is concluded. The slow-drift plan (T1) waits for the owner's
go-ahead on step 0 (a probe) and on its budgets. No code has changed.

The owner asked what it costs the fluid solver to simulate a very large pressure vessel equal to a natural crude
reservoir, drained at a normal well's rate. The owner then named the real problem: a very small rate of change, and
how to carry it cheaply.

## Answer so far

- A vessel's volume adds nothing to a solve: one node, the same as a separator drum. Precision holds to about
  3e10 m³.
- The cost is certification. Entry refuses any constant-rate T or P drift. The horizon is short (budget 1e-6). The
  renewal of a drifting certificate fails, because the replay's stale states read as drift, so each horizon costs 3
  solved intervals. A liquid-full vessel's pressure drifts K/P (about 40) times its inventory.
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

## Code areas

- Read: `science/fluid/solver/PhaseLayout`; `science/fluid/network/` (`PassiveIntervalSolver`, `StepEquations`,
  `InventoryEquilibrium`, `StepObservations`); `runtime/fluid/` (`IslandCertificate`, `Certificates`,
  `CertificatePolicy`, `IslandClock`, `FluidDeviceSpec`); `IChemE`.
- T1 would change: `IslandCertificate`, `Certificates`, `CertificatePolicy`, `IChemE`, `PassiveIntervalSolver.Result`
  and `FluidCheckpointCodec`, with a `FORMATS.md` row.

## History

- 2026-12-09: cost review written (`ab1851eaa`, corrected in `431ce5b49`).
- 2026-12-09: slow-drift plan T1 written. The review was corrected: a drifting certificate's renewal costs 3 solved
  intervals.

## Open items

- The owner's go-ahead for step 0 and for T1. The budgets: B_state and B_flow (1e-4 or 1e-5), and B_inv (1e-6 or
  1e-5).
- K/P of PR78 live crude has not been read. Step 0 measures it.
- T2 (event limits so filling tanks certify) is not planned in detail.
