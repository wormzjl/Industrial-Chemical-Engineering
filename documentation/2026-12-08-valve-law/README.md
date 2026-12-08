# A flow valve on one row (2026-12-08)

**Status:** Planned. A proposal waits for four owner decisions; nothing is built and no test ran.

The owner asked whether a control valve modelled as a pressure drop source makes the fluid solver easier or harder,
then whether the current rule can be improved, then for the one-row law as a proposal with numbers.

## Answer so far

- The solver already finds the drop that meets the valve's target: the drop is an unknown of the valve's connection.
  A set drop would be harder (not passive, ill-conditioned, targets no longer exact).
- The valve's two limits are modes today (open, regulating). The proposal states them in one row,
  "the drop is 0, or the flow is on the target", with one start rule.

## Documents

- [VALVE_LAW_PLAN.md](VALVE_LAW_PLAN.md): the proposal. Expected behaviour, what the code does, the two forms, the toy
  numbers, the rules one by one, the results that move, the measurement and the owner's options.

## History

- 2026-12-08: code read (`StepEquations.edgeRows`, `DeviceModes`, `ControlConstraints`, `PassiveStepSolver` pass loop,
  `BalanceStart`); toy check `tmp/valve-law/toy.mjs` (scratch, not tracked); proposal written. The toy changed the
  recommendation: the target as a cap in the line's law did not converge with full Newton steps, so the row with the
  drop unknown is the proposed form. No Gradle run.

## Code areas (if it is built)

`science/fluid/network/`: `FlowControl.Mode`, `StepEquations.edgeRows`, `DeviceModes`, `PassiveStepSolver` (start modes,
pass loop, `saturates`, `couples`), `BalanceStart.BalanceNet`, `StartSeeds`; `science/fluid/diagnostics/SolverDiagnostics`.

## Open items

- The four owner decisions of the plan's section 9.
- What the valve modes cost today is not counted: the stored lanes hold only `activeSetPasses`.
- The plan's section 5 is a candidate list until the 200-seed check.
