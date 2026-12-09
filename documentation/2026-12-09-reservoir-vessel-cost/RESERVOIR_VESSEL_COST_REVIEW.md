# Solver cost of a reservoir-sized pressure vessel (2026-12-09)

The owner asked what it costs the fluid solver to simulate a very large pressure vessel that stands for a natural
crude reservoir, drained at the rate of a normal well. Nothing here is measured. "Read" = read in the code at
`34fe76e29`; "candidate" = an assumed input, with its range.

## Summary

**Expected behaviour (physics).** One well at 1,000 bbl/d (1.84e-3 m³/s of stock-tank oil, about 1.6 kg/s with
its gas; a normal range is 100 to 10,000 bbl/d) drains a liquid-full reservoir. Its pressure falls at
`dP/dt = q_v K / V` (K the oil's bulk modulus; candidate K = 1 GPa, K/P = 40 at 250 bar, range 14 to 56). For a
single well's drainage volume (4e5 m³) that is 4.6 bar per process day; for a 2e6 m³ field 0.9 bar/day; for a
2e8 m³ giant field 0.01 bar/day. At time factor 4, the 2e6 m³ field takes 13.6 days of online play to fall 50 bar.
Over a play session the three larger cases are a constant-pressure source.

**What the code does (read).**

1. **Size costs nothing in a solve.** A vessel is one lumped node: C + 2 unknowns liquid-full (one per component
   and phase slot, plus T and P; `PhaseLayout`), up to 2C + 2 with a gas. Its rows are relative: the wall row is
   `(V - V_max)/V_max`, balances are over the node's amount, energy is over `max(|U|, N R T)`, and a taut vessel's
   weight `rho c^2 / max(1e5, P)` is intensive. A reservoir vessel costs exactly what a separator drum costs: one
   node block in the Newton and LU, one closure Newton per step, one refresh per interval. A crude `GENERATOR`
   source costs none of these.
2. **It never sets the step.** `STATE_CAP` (5 % of a vessel's P or mass per step) sees 1e-7 to 1e-11 per step
   here. The island's other nodes set the step. At factor 4 and a 5 s cadence, an interval is 20 s, solved in
   3 steps (4 s, 8 s, 8 s). That is the same with or without the reservoir.
3. **Precision holds well past real fields.** A liquid-full node leaves up to 2.8e-15 of its amount unresolved per
   Newton iteration. Against a 4 s step's draw (6.4 kg), that is 1 % only at M ≈ 2e13 kg (3e10 m³). The closure's
   pressure resolution (`CLOSURE` 1e-11 × K ≈ 0.01 Pa) does not accumulate.
4. **The real cost is certification.** A certified island replays its last interval and does not solve. To
   certify, no finite node's T or P may move by more than `certificateStationaryTolerance` (1e-7) per interval
   (`IslandCertificate.Summary`, "a node drifting at a constant rate is not stationary"). A liquid-full vessel
   multiplies its mass drift by K/P: `dP/P = (q Δt / M) K/P`. It certifies only above
   **`M_min = q Δt (K/P) / tol`**: 1.28e10 kg, or **V_min ≈ 1.7e7 m³** at 1.6 kg/s, 20 s and K/P = 40. Below
   that, an island that a fixed crude source would certify solves every interval for good: 3 steps per 5 s of
   play, where it would otherwise solve once per horizon (up to 17,280 intervals). Above V_min the horizon is
   `1e-6 / (dP/P)` intervals: 11 at 2e7 m³ and 117 at 2e8 m³.
5. **The conservation audit goes blind.** `StepObservations.checkConservation` allows per component
   `1e-10 + 1e-8 × max(turnover, island inventory)`, and per energy `1e-6 × Σ|U|`. The reservoir's inventory
   enters every bound. At 1.5e9 kg the bound is 15 kg per step, against a 6.4 kg step. At 1.5e11 kg it is
   1,500 kg. The booking stays exact by construction, but the audit can no longer see an error in the island's
   own transport.
6. **No block can be one today.** A placed vessel starts empty (D54). `reservoirVolumeCubicMetres` stops at
   1,000 m³. Filling 2e6 m³ through one DN300 line at the 100 m/s cap takes 3.3 process days.

Where the island also fills a tank, it certifies with neither source. The vessel then adds its one node (about
1/n more work for n vessel nodes). Certification is lost only on a through-flow island: one whose outlets go to a
void, a pipeline, or a level-held separator, with the well on a regulating flow valve. A fixed-opening choke's
flow drifts at about 0.55 dP/P per interval, which is the same order and does not move V_min much.

**Proposal (owner options).**

- **O1, recommended now:** the crude source stays a `GENERATOR` with stated contents at reservoir P and T. This
  exists already. It adds no node, it certifies, and it has no depletion. Depletion is under 1 bar per session for
  any field over about 2e6 m³.
- **O2:** a finite vessel charged at placement. Depletion is real. It costs one node, it does not certify below
  V_min, and it needs a placement-charge fact (`rules/saves.md`) and an audit scaled on turnover, not inventory.
- **O3, if depletion is wanted for gameplay:** a generator whose fixed state is restated from cumulative
  production on a slow cycle, as the boiler and desalter units restate their ports. The island certifies between
  restatements; each restatement costs one solved interval. This needs a design.
- A real well's rate comes from its inflow law, `q = J (P_r - P_wf)`, not from a surface choke. That is a
  separate law question and is not costed here.

## Worked table

Inputs (candidate): q = 1.6 kg/s, live-oil density 750 kg/m³ (q_v = 2.13e-3 m³/s), P = 25 MPa, K/P = 40,
Δt = 5 s cadence × factor 4 = 20 s (32 kg per interval), budget `certificateInventoryBudget` = 1e-6.

| Case | V, m³ | M, kg | Δm/M per interval | dP/P per interval | Certifies (tol 1e-7) | Horizon, intervals | dP/dt, bar per process day | 50 bar fall, online days |
|---|---|---|---|---|---|---|---|---|
| A one well's drainage (40 acres, 15 m, φ 0.2, S_o 0.8) | 4e5 | 3.0e8 | 1.1e-7 | 4.3e-6 | no | – | 4.6 | 2.7 |
| B small field | 2e6 | 1.5e9 | 2.1e-8 | 8.5e-7 | no | – | 0.92 | 13.6 |
| C | 2e7 | 1.5e10 | 2.1e-9 | 8.5e-8 | yes, barely | 11 (55 s of play) | 0.092 | 136 |
| D giant field (≈1.3 Bbbl) | 2e8 | 1.5e11 | 2.1e-10 | 8.5e-9 | yes | 117 (9.8 min) | 0.0092 | 3.7 years |

V_min scales with each input: × q (100 to 10,000 bbl/d: 0.1× to 10×); × the cadence (the adaptive 1 to 20 s
gives 3.4e6 to 6.8e7 m³); × the time factor (72 gives 3.1e8 m³); × K/P (14 to 56: 0.35× to 1.4×); ÷ the
tolerance (its config ceiling 1e-6 gives 1.7e6 m³).

## Findings

| # | Kind | Where | Finding |
|---|---|---|---|
| 1 | read | `PhaseLayout` constructor | Unknowns per vessel: one per component per phase slot, plus T, P (+3 solids). Volume is not a term. |
| 2 | read | `PhaseLayout.wallRow`, `amountScale`, `energyScale`; `StepEquations.rowWeights` | Every row a vessel states is relative or intensive; conditioning does not depend on V. |
| 3 | read | `PassiveIntervalSolver.STATE_CAP`, `Settings.defaults(time)`, `solve` javadoc | Each interval starts at min(factor s, interval), growth ≤ 2× per step; the reservoir never binds the cap. |
| 4 | read | `IslandCertificate.Summary` (state drift, `drift()`), `unbounded` | T/P drift per interval above tol refuses stationarity; horizon = min(17,280, budget/d, zero limit). |
| 5 | read | `IChemE` config | tol 1e-7 (max 1e-6), budget 1e-6, 17,280 intervals, cadence 5 s (adaptive 1 to 20 s), factor 4 (1 to 72). |
| 6 | read | `StepObservations.checkConservation` | Audit bounds scale with the island's inventory; a reservoir vessel loosens them for the whole island. |
| 7 | read | code guide `fluid-solver.md` (`BALANCE_RESOLUTION`) | A liquid-full node's unresolved motion is ≤ 2.8e-15 of the node per iteration. |
| 8 | read | `FluidDeviceSpec.initialize` | A placed `RESERVOIR` starts empty (D54); a `GENERATOR` with stated contents exists. |
| 9 | candidate | – | K/P of PR78 live crude at 250 bar is not read; 40 assumed (real c_o 0.7e-9 to 3e-9 Pa⁻¹ gives 14 to 56). |
| 10 | read | step-cost plan (2026-11-15) | A vessel closure is a dense Newton of about 43 unknowns at the measured bench's compounds. |

Not measured: Newton iterations, decodes and certification of a generator island against a reservoir-vessel
island. A probe test that counts both (the `SolverDiagnostics` counters, one island each) would make sections 1
and 4 measured.
