# A flow valve on one row (2026-12-08)

**Status:** Planned. A proposal waits for the owner's decision on step 0; nothing is built and no test ran.

The owner asked whether a control valve modelled as a pressure drop source makes the fluid solver easier or harder,
then whether the current rule can be improved, then for the one-row law as a proposal with numbers.

## Answer so far

- The solver already finds the drop that meets the valve's target: the drop is an unknown of the valve's connection.
  A set drop would be harder (not passive, ill-conditioned, targets no longer exact).
- The valve's two limits are modes today (open, regulating). The proposal states them in one row,
  "the drop is 0, or the flow is on the target", with one start rule.
- The hold-fuzz worlds hold pressure valves only, so no campaign has run a flow valve's modes and none can count their
  cost. Step 0 adds a flow-valve option to the harness and three counters.

## Documents

- [VALVE_LAW_PLAN.md](VALVE_LAW_PLAN.md): the proposal. Expected behaviour, what the code does, the two forms, the toy
  numbers, the rules one by one, the results that move, the measurement and the owner's options.

## History

- 2026-12-08: code read (`StepEquations.edgeRows`, `DeviceModes`, `ControlConstraints`, `PassiveStepSolver` pass loop,
  `BalanceStart`, `HoldFuzzTest`); toy check `tmp/valve-law/toy.mjs` (scratch, not tracked); proposal written
  (f0793a9fd), then revised after a review. No Gradle run. The toy changed the proposal four times:
  - the target as a cap in the line's law did not converge with full Newton steps, so the row keeps the drop unknown;
  - the drop is scaled by the connection's drive, not by the island's pressure;
  - the flow branch is stated on the law's flow (the carried flow reproduces the record 5.25 to -75.9 kg/s);
  - the reopening test K1 and the start above a mover's bound stay, as the row's start rule.

- 2026-12-08: the owner took step 0 ("Yes, step 0"). One thread (Opus, medium) builds it on its own branch: three
  counters in `SolverDiagnostics`, the option `-PholdFuzzFlowValves=true` in the lane's bundled harness, then 200 seeds on
  today's code. Its brief is the main thread's scratch file `tmp/valve-law/STEP0_BRIEF.md` (not tracked; the worktree guard refuses a
  write to the main checkout's `research/`). Lane: fluid step
  (`PassiveStepSolver`, counters only) and tools; no other unmerged branch touched these files on that day.

## Code areas (if it is built)

`science/fluid/network/`: `FlowControl.Mode`, `StepEquations.edgeRows`, `DeviceModes`, `PassiveStepSolver` (start modes,
pass loop, `saturates`, `couples`), `BalanceStart.BalanceNet`, `StartSeeds`; `science/fluid/diagnostics/SolverDiagnostics`;
`tools/floating-roof-tanks/hold-fuzz-bundled/src/HoldFuzzTest.java` (step 0).

## Open items

- The owner's decision on step 0 (the plan's section 9, item 1); items 2 to 4 at the build.
- What the valve modes cost today is not counted.
- The plan's section 5 is a candidate list until the 200-seed check.
- The drive scale's floor for a line at rest is not chosen.
