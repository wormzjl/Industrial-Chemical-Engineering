# Solver cost of a reservoir-sized pressure vessel (2026-12-09)

The owner asked what it costs the fluid solver to simulate a very large pressure vessel that stands for a natural
crude reservoir, drained at the rate of a normal well. Nothing here is measured. "Read" = read in the code at
`34fe76e29`; "candidate" = an assumed input, with its range.

## Summary

**Expected behaviour (physics).** One well at 1,000 bbl/d (1.84e-3 m³/s of stock-tank oil, about 1.6 kg/s with
its gas; normal range 100 to 10,000 bbl/d) drains the reservoir. Above the bubble point it is liquid-full, and its
pressure falls at `dP/dt = q_v K / V`. K/P = 33 at 250 bar and 360 K, measured (step 0) (40 assumed before; range 14 to 56). Below the
bubble point, gas expansion and gas leaving solution make the effective K/P about 1 to 3 (candidate). Liquid-full,
the fall is 3.6 bar per process day for a single well's drainage volume (4e5 m³), 0.72 for a 2e6 m³ field, and
0.0072 for a 2e8 m³ giant (measured (step 0)). At time factor 4, the 2e6 m³ field takes 17 days of online play to fall 50 bar. Over a play
session, fields of 2e6 m³ and more act as constant-pressure sources.

**What the code does (read).**

1. **Size costs nothing in a solve.** A vessel is one lumped node, with one unknown per component and phase slot
   plus T and P (`PhaseLayout`): C + 2 liquid-full, up to 2C + 2 with a gas. Every row it states is relative or
   intensive: wall `(V - V_max)/V_max`, balances over the node's amount, energy over `max(|U|, N R T)`, taut weight
   `rho c^2 / max(1e5, P)`. It costs what a separator drum costs: one node block in the Newton and LU, one
   closure Newton per step, one refresh per interval. A crude `GENERATOR` node costs none of these.
2. **It never sets the step.** `STATE_CAP` (5 % of a vessel's P or mass per step) sees 1e-7 to 1e-11 per step
   here. At factor 4 and a 5 s cadence, an interval is 20 s and takes at least 3 steps (4, 8, 8 s; growth is at
   most 2× per step), with or without the reservoir.
3. **Precision holds well past real fields.** A liquid-full node leaves up to 2.8e-15 of its amount unresolved per
   iteration; that is 1 % of a 4 s step's draw only at about 3e10 m³. The closure's pressure resolution
   (`CLOSURE` 1e-11 × K ≈ 0.01 Pa) does not accumulate. Every relative tolerance (the Newton's, the 1e-8 gate,
   the audit) loosens as the inventory grows, so size causes no hold.
4. **The real cost is certification.** A certified island replays its last interval and does not solve. No finite
   node's T or P may move more than `certificateStationaryTolerance` (1e-7) per interval (`IslandCertificate`:
   "a node drifting at a constant rate is not stationary"). The pressure drift is `(q Δt / M) K/P`, so an island
   certifies only above **`M_min = q Δt (K/P) / tol`**. At 1.6 kg/s and 20 s that is **V_min ≈ 1.3e7 m³
   liquid-full** (measured (step 0): the drift at 2e7 m³ is 6.69e-8) and **about 4e5 to 1.3e6 m³ with gas present**. Below V_min, an island that a fixed crude source
   would certify solves every interval, at least 3 steps per 5 s of play. Above it, the horizon is `1e-6 / (dP/P)`
   intervals (14 at 2e7 m³, 149 at 2e8 m³, liquid-full, measured (step 0)), and each renewal costs 3 solved intervals: the replay's
   stale states read as drift (corrected in [SLOW_DRIFT_PLAN.md](SLOW_DRIFT_PLAN.md)). The interval in which gas first appears is refused once (a phase change).
5. **The conservation audit goes blind.** `StepObservations.checkConservation` sums every non-fixed vessel's moles
   and `|U|`. It allows per component `1e-10 + 1e-8 × max(turnover, island moles)` mol, and for energy
   `1e-6 × Σ|U|`. At 1.5e9 kg of crude (about 7.5e9 mol at 0.2 kg/mol) the bounds add up to about 75 mol over
   the components, more than a whole 4 s step's draw (32 mol). The booking stays exact by construction, but the audit can no
   longer see an error in the island's own transport.

**Proposal (owner options).**

- **O1, recommended now:** the source stays a `GENERATOR` with stated contents at reservoir P and T. The node kind
  and device spec exist; I did not check which placeable block offers one. It adds no node, it certifies, and it
  does not deplete.
- **O2:** a finite vessel charged at placement. It depletes, costs one node, and does not certify below V_min. It
  needs a placement-charge fact (`rules/saves.md`) and an audit scaled on turnover rather than inventory.
- **O3, if depletion is wanted for gameplay:** a generator whose fixed state is restated from cumulative production
  on a slow cycle, as the boiler and desalter units restate their ports. Each restatement is a discrete change ("a
  fixed node changed"), then `restConfirmIntervals` (2) stationary intervals: about 3 solved intervals per
  restatement. The island certifies between restatements. This needs a design.

## Notes outside the summary

- **Islands that cannot certify either way.** An island that also fills a tank certifies with neither source. The
  vessel then adds its one node, about 1/n more work for n vessel nodes. Certification is lost only on a
  through-flow island: outlets to a void, a pipeline or a level-held separator, with the well on a regulating flow
  valve. A fixed-opening choke's flow drifts at about 0.55 dP/P per interval. That is the same order, so V_min
  hardly moves.
- **Building one.** A placed vessel starts empty (D54), and `reservoirVolumeCubicMetres` stops at 1,000 m³. I did
  not check the largest constructed drum, sphere or tank design. Filling 2e6 m³ through one DN300 line at the
  100 m/s cap takes 3.3 process days.
- **Inflow law.** A real well's rate comes from its inflow law, `q = J (P_r - P_wf)`, not from a surface choke.
  That law is a separate question and is not costed here.

## Worked table (liquid-full)

Inputs: q = 1.6 kg/s, P = 25 MPa, Δt = 5 s cadence × factor 4 = 20 s (32 kg per interval), budget
`certificateInventoryBudget` = 1e-6. Measured (step 0): live-oil density 799 kg/m³ (q_v = 2.0e-3 m³/s), K/P = 33, and
every value in the table below the "Case" and "V" columns (the last two columns derived from the measured dP/P).

| Case | V, m³ | M, kg | Δm/M per interval | dP/P per interval | Certifies (tol 1e-7) | Horizon, intervals | dP/dt, bar per process day | 50 bar fall, online days |
|---|---|---|---|---|---|---|---|---|
| A one well's drainage (40 acres, 15 m, φ 0.2, S_o 0.8) | 4e5 | 3.20e8 | 1.00e-7 | 3.35e-6 | no | – | 3.6 | 3.5 |
| B small field | 2e6 | 1.60e9 | 2.00e-8 | 6.69e-7 | no | – | 0.72 | 17 |
| C | 2e7 | 1.60e10 | 2.00e-9 | 6.69e-8 | yes | 14 (70 s of play) | 0.072 | 173 |
| D giant field (≈1.3 Bbbl) | 2e8 | 1.60e11 | 2.00e-10 | 6.69e-9 | yes | 149 (12.4 min) | 0.0072 | 4.7 years |

Under T1 (measured, [SLOW_DRIFT_BUILD_REVIEW.md](SLOW_DRIFT_BUILD_REVIEW.md)) every case certifies: 9, 49, 499 and
4,993 intervals, one solved interval per renewal.

With gas present (K/P about 2), dP/P is 20 times smaller. B then certifies with a horizon of 23 intervals; A
still does not (2.1e-7).

V_min scales with each input:

- × q: 100 to 10,000 bbl/d gives 0.1× to 10×.
- × the cadence: the adaptive 1 to 20 s gives 2.7e6 to 5.4e7 m³ liquid-full (from the measured 1.3e7).
- × the time factor: 72 gives 2.4e8 m³.
- × K/P: 14 to 56 gives 0.35× to 1.4×.
- ÷ the tolerance: its config ceiling 1e-6 gives 1.3e6 m³.

## Findings

| # | Kind | Where | Finding |
|---|---|---|---|
| 1 | read | `PhaseLayout` constructor | Unknowns per vessel: one per component per phase slot, plus T, P (+3 solids). Volume is not a term. |
| 2 | read | `PhaseLayout.wallRow`, `amountScale`, `energyScale`; `StepEquations.rowWeights` | Every row a vessel states is relative or intensive; conditioning does not depend on V. |
| 3 | read | `PassiveIntervalSolver.STATE_CAP`, `Settings.defaults(time)`, `solve` javadoc | Each interval starts at min(factor s, interval), growth ≤ 2× per step; the reservoir never binds the cap. |
| 4 | read | `IslandCertificate.Summary` (state drift, `drift()`), `unbounded` | T/P drift per interval above tol refuses stationarity; a phase change or a changed fixed node is a discrete refusal; horizon = min(17,280, budget/d, zero limit). |
| 5 | read | `IChemE` config, `IslandClock` | tol 1e-7 (max 1e-6), budget 1e-6, 17,280 intervals, restConfirmIntervals 2, cadence 5 s (adaptive 1 to 20 s), factor 4 (1 to 72). |
| 6 | read | `StepObservations.checkConservation` | `before`/`after` and the energy scale sum every non-fixed vessel; a reservoir vessel loosens the bounds for the whole island. |
| 7 | read | code guide `fluid-solver.md` (`BALANCE_RESOLUTION`) | A liquid-full node's unresolved motion is ≤ 2.8e-15 of the node per iteration. |
| 8 | read | `FluidDeviceSpec.initialize` | A placed `RESERVOIR` starts empty (D54); a `GENERATOR` with stated contents is a device kind. |
| 9 | candidate | – | K/P of PR78 live crude at 250 bar is not read: 40 assumed (real c_o 0.7e-9 to 3e-9 Pa⁻¹ gives 14 to 56); about 1 to 3 below the bubble point. |
| 10 | read | step-cost plan (2026-11-15) | A vessel closure is a dense Newton of about 43 unknowns at the measured bench's compounds. |

Not measured: Newton iterations, decodes and certification of a generator island against a reservoir-vessel
island. A probe test that counts both (the `SolverDiagnostics` counters, one island each) would make sections 1
and 4 measured.
