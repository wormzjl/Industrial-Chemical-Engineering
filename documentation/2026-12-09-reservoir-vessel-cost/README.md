# Solver cost of a reservoir-sized vessel (2026-12-09)

**Status:** Concluded 2026-12-09. This is an evaluation from code reading. Nothing was measured and no code changed.
The owner chooses among the options O1 to O3.

The owner asked what it costs the fluid solver to simulate a very large pressure vessel equal to a natural crude
reservoir, drained at a normal well's rate.

## Answer

- A vessel's volume adds nothing to a solve. A reservoir vessel costs one node, the same as a separator drum. A
  crude `GENERATOR` costs none.
- Precision holds up to about 3e10 m³.
- The cost is certification. A vessel's pressure drifts by `(q Δt / M) K/P` per interval. Below about 1.7e7 m³
  liquid-full, or about 1e6 m³ with gas present (1,000 bbl/d, 20 s intervals), a through-flow island that a
  generator would certify must solve every interval.
- The conservation audit's bounds grow with the island's inventory, so a reservoir vessel blinds the audit.
- Recommendation: O1, keep the source a generator. If depletion is wanted, use O3, a generator restated on a slow
  cycle.

## Documents

- [RESERVOIR_VESSEL_COST_REVIEW.md](RESERVOIR_VESSEL_COST_REVIEW.md): the summary, the worked table and the
  findings.

## Code areas read

`science/fluid/solver/PhaseLayout`, `science/fluid/network/{PassiveIntervalSolver, StepEquations,
InventoryEquilibrium, StepObservations}`, `runtime/fluid/{IslandCertificate, IslandClock, FluidDeviceSpec}`,
`IChemE` (fluid config).

## History

- 2026-12-09: evaluation written, on branch `claude/funny-hypatia-51a9b2`.

## Open items

- The owner's choice among O1 to O3.
- K/P of PR78 live crude at reservoir conditions has not been read from the model; it scales V_min.
- A counter probe (generator island against reservoir-vessel island) would make the cost figures measured.
