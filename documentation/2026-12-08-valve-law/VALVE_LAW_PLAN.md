# A flow valve on one row: proposal (2026-12-08)

**Status:** proposal for the owner. Nothing is built and no test ran. Every claim is marked **read** (from the code, with
its line), **arithmetic**, **toy** (the script of section 4) or **candidate** (not verified).

## Summary

**Decisions asked of the owner** (options in section 9):

1. Whether to take step 0: three diagnostics counters and one 200-seed quick check of three forms.
2. The row: a plain minimum (exact, with a corner) or a smooth one (no corner; flow up to 1 % under the target).
3. A moved result: a throttled line follows the velocity cap's law in every state.
4. A pressure valve and a flow valve in one series: keep "lower target wins", decided at the solve's start.

**What is proposed.** A flow valve that regulates gets one row in place of two modes:
"its drop is 0, or its flow is on the target". The drop stays an unknown, as today. One start rule goes with it: the
valve's start point is on the branch that today's reopening test picks.

**What it is for.** Today a pass converges with the valve open or regulating, the mode changes, and a new pass starts.
Section 5 lists the rules that guard that change; most record a hold or a failed pass. With one row, a pass that states
a target the line cannot reach has a root (the valve open), where today it has none.

**What the toy check shows** (4 unknowns, section 4; it decides no cost):

- A valve set to 60 kg/s behind a set-flow pump that passes 50.9: today's regulating row converges at a discharge of
  -441.6 bar. The one row ends at 50.9 kg/s with the valve open. With a damped Newton its pressures stay above 3.9 bar;
  with full steps one iterate reaches -44 bar. The start rule is therefore part of the proposal.
- A column outlet whose open line passes 147 kg/s, set to 5.46: from the start rule's point the row is solved in 0
  iterations. From a closed start a damped Newton stays under 7.2 kg/s; full steps go far past the open line.
- The target as a cap in the line's law (no row, no drop unknown) was the form I expected to be best. It is not
  proposed: on its plateau the Newton has no slope to leave it (no convergence with full steps, 13 to 30 damped
  iterations near an unreachable target), and it is exact only where it is flat.

**What is not known.**

- What the valve modes cost today. The stored lanes hold one counter, `activeSetPasses`, for every cause. Step 0 counts it.
- Whether the corner of the plain minimum costs Newton iterations in a real island. The 200-seed check decides it.

**Scope.** Flow valves with a mass or volume target. Pressure valves, a fitted bypass's two valves, bare valves, standing
valves and the turbine keep their rows and modes. Mass, energy and component accounting do not change: the row only
selects the flow and the drop, and the booking reads the converged flows as before.

## 1. Expected behaviour

A control valve is a resistance that an actuator moves. It has two limits:

- It cannot add pressure: its drop is 0 or more, in the direction of the flow.
- It cannot pass more than the line passes with the valve fully open.

A flow loop therefore ends in one of two states. The flow is on the target and the valve takes the rest of the drive, or
the valve is fully open and the flow is under the target. In numbers, for a liquid line between two fixed pressures 1.5 bar
apart whose open flow is 147 kg/s: at a target of 5.46 kg/s the line's friction is 0.14 % of the drive and the valve's
drop is 1.498 bar; at a target of 200 kg/s the valve is open and the line carries 147 kg/s.

## 2. What the code does (read)

- Each valve connection has two unknowns, the law's flow and the drop (`StepEquations.edgeRows`, line 1758). The drop
  enters the hydraulic row beside the line's loss (1767 to 1772).
- The actuator row depends on the mode (1792 to 1797): `VALVE_REGULATING` states `flow = target` (or
  `P_upstream = target`, or a bypass's mix row); `VALVE_OPEN` states `drop = 0`; `CLOSED` states `flow = 0`.
- The mode changes only after a converged pass (`DeviceModes.nextMode`, 106 to 129): regulating to open at
  `drop < -0.01 Pa` or a target above the cap; open to regulating at `flow > target`; either to closed on a reverse flow.
- A regulating valve's line is not saturated at the velocity cap; an open one is (`PassiveStepSolver.saturates`, 2329).
- So today's model is already "the valve finds the drop that meets the target". The proposal changes how the limit
  `drop >= 0` is stated: inside the row, in place of a mode.

## 3. The forms

### R, one row with the drop unknown (proposed)

For a flow valve that is not bare, not standing, has no held opening, no bypass row and a target above 0:

`f = min( drop / pressureScale , (target - flow) / max(0.001, target) )`, at a tie the flow branch.

- The two arguments are today's two rows with today's scalings (1793, 1794). At a root one is 0 and the other is 0 or
  more: the same points as today's accepted modes, with no scale in them. `pressureScale` is constant through a solve
  (`StepEquations.pressureScales`, 186) and only selects the branch away from the root.
- `flow` is the transported flow. The valve's line is saturated at the velocity cap in every state.
- One mode, `VALVE_LAW`, appended to `FlowControl.Mode`. `CLOSED` stays for a target of 0 and for a reverse flow.
- Precedent in the same switch: the pump's suction limit is `max(-flow, (p - limit)/scale)` (1790).
- Smooth variant: `(a + b - sqrt((a - b)^2 + eps^2)) / 2`, `eps` 0.02 as `PositiveDisplacement.ROUNDING`. Its root is
  `a b = eps^2 / 4`. Section 4.2 gives its offsets.

**The start rule** (start values, no mode). At a solve's start, after a target change and when a closed valve reopens,
the valve starts:

- open (`drop = 0`, its own law flow) where its line, open on the start pressures, passes less than the target (the test
  of `DeviceModes` 126), where the target is above a set-flow mover's bound in its series (`moverBounds`), or where its
  supply is starved (`InletPhase.starved`);
- else on the target (`flow = target`, the drop the drive leaves at that flow).

The balance states the same: a flow valve's line carries the lesser of its law flow and its target
(`BalanceStart` 382 prescribes the target only in `VALVE_REGULATING` today).

### L, the target as a cap in the line's law (not proposed)

The line carries `min(saturated(y), target)`, `y` the open line's law flow. There is no drop unknown and no actuator row;
the drop is what the drive leaves. It has the same roots as R. Reasons against it:

- **toy:** on the plateau the limiter is a prescribed flow to the linearization, and nothing in the Jacobian leaves it
  (section 4.1).
- **arithmetic:** with a slope it is not exact. The cap's own law (exponent 8) carries 6.1 % under the target where the
  valve takes 10 % of the drive (section 4.2).
- **read:** the drop's readers (`PipeObservation.valveDrop`, `FlowControl.opening`, and what reads those) take it from
  the unknown. Each would need a derived value.
- **read:** a fitted bypass's valve states an energy row in place of a target (1793). A cap cannot hold that row.
  **Candidate:** R can take it later.

## 4. Numbers

The script is `tmp/valve-law/toy.mjs` (scratch, not tracked; `node tmp/valve-law/toy.mjs`). It holds no solver code: a
pump on `PositiveDisplacement`'s law (constants copied), quadratic line losses, a numeric Jacobian, full Newton steps or
a halving line search on the residual norm.

### 4.1 Where the first steps land (toy)

Case K1 is the record of `DeviceModes` 121: 2.5 bar into 1.0 bar, open line 147 kg/s, target 5.46 kg/s.
Case P is the record of `DeviceModes` 186: a set-flow pump (51 kg/s, relief rise 10 bar) on a line that passes 50.9 kg/s;
the start is the point carried at 40 kg/s.

| Case, start | Form | Full steps | Damped |
|---|---|---|---|
| K1, closed | R | 4 it, largest flow far past 147 kg/s | 3 it, largest flow 7.2 kg/s |
| K1, start rule | R | 0 it | 0 it |
| K1, balance | L | 0 it, never above 5.46 | 0 it |
| P, target 60 | today's regulating row | ends at -441.6 bar, flow 60 | the same |
| P, target 60 | R | 5 it, lowest discharge -44 bar, ends 50.9 | 6 it, lowest 3.9 bar |
| P, target 60 | L, plain minimum | no convergence, -421 bar | 13 it, lowest 3.9 bar |
| P, target 60 | L, cap's law | no convergence, -441.6 bar | 6 it, lowest 3.8 bar |
| P, target 52 | R | 5 it, lowest -3.6 bar | 12 it, lowest 4.0 bar |
| P, target 52 | L, plain minimum | 6 it, lowest -3.6 bar | 30 it, lowest 4.0 bar |
| P, target 50 or 30 | R | 2 to 4 it, as today's row | the same |
| P, open point to 30 | R / L | 3 it / 12 it | 6 it / 10 it |

- -441.6 bar is 44 relief rises down the pump's slip line: `(60/51 - 1) / 0.004`. The comment at `PassiveStepSolver` 519
  records the same law for 50 kg/s of a 10 kg/s pump: a thousand relief rises.
- The solver's Newton backtracks (`SolverDiagnostics.newtonBacktracks`), so the damped column is the nearer one. The toy
  has no property box, no phases and no step limit; its iteration counts are not a cost.

### 4.2 The corner (arithmetic)

Flow carried over the target, by the share of the drive the valve takes (liquid, friction as the flow squared):

| Valve's share | R or L, plain minimum | L, cap's law (exponent 8) | L, smooth 0.02 |
|---|---|---|---|
| 0 (the corner) | 1 | 0.917 | 0.990 |
| 10 % | 1 | 0.939 | 0.9982 |
| 30 % | 1 | 0.973 | 0.9995 |
| 50 % | 1 | 0.992 | 0.9998 |
| 75 % | 1 | 0.9995 | 0.9999 |
| 90 % | 1 | 0.99999 | 0.99995 |

R's smooth variant runs under the target by `eps^2 / (4 a)` of it, `a` the drop over the pressure scale
(`max(1e5 Pa, the ends' pressures)`). For a drop of 0.5 bar: 0.02 % on an atmospheric island, 1.2 % at 60 bar, 6 % at
300 bar. An open valve keeps a drop of `eps^2 / (4 b)` scales, `b` the share the flow is under the target: 100 Pa at 1 bar
and 6 kPa at 60 bar for a flow 10 % under. A solver scale would enter a regulated flow. This is the reason for the
plain minimum.

### 4.3 A target near the velocity cap (arithmetic, a moved result)

Today a regulating line is not saturated and an open one is. For a target of 0.99 of the cap on a line whose open law
flow is 1.05 targets, two points are consistent today:

- open: the line carries 0.943 of the target, under it, so it stays open;
- regulating: the line carries the target with a drop of 9.3 % of the drive, above 0, so it stays regulating.

Which one a solve reaches depends on its start. The window is every target between `saturated(y)` and `min(y, cap)`;
it is 8.3 % of the cap wide at `y = cap`, 0.05 % at `y = 2 cap` and 0.02 % at `y = cap / 2`. With one saturated mode there is
one point: the open one in this window. A regulated flow outside the window does not move. Its drop reading moves by the
difference of the line's loss at the law flow and at the target: none at a tenth of the cap, 0.1 % of the line's friction
at half the cap, 15 % at 0.9 of the cap.

## 5. The rules, one by one

Each rule is classed by the cause its comment records (`rules/physics.md`: a measured reason blocks a removal unless the
cause goes). All **read**; the last column is a **candidate** until the 200-seed check.

| Rule | Recorded cause | With the row |
|---|---|---|
| Open to regulating and back, `nextMode` 114 to 119 | the pair itself | removed |
| Target above the cap opens, 116 | a regulating line is not saturated | removed: the row reads the saturated flow |
| Reopening test K1, 120 to 127 | open first, 147 kg/s before 5.46 failed at every step size | becomes the start rule |
| Start open above a mover's bound, `PassiveStepSolver` 517 to 526 | 50 kg/s of a 10 kg/s pump, a thousand relief rises down | becomes the start rule |
| Start open when starved, 526, and `openStarved` | a drained drum has nothing to regulate | start rule; the re-solve is removed (the open branch is a root) |
| `openFailedRegulators` | 60 kg/s on a line that passes 51: no root | removed for these valves: the pass has a root |
| Regulated-balance restart and `offPlateau`, 823 to 849 | a law flow on the cap's plateau: 5.25, -75.9, 48 | stays as a start value, keyed to a target that fell |
| `changedArrivals`, `StartSeeds` 185 | a junction laid out for the old flow | stays, keyed to a target change |
| `lawBelowSuctionLimit` | a valve at 167 kg/s behind a pump on its limit at 216: no root | stays; its trigger moves to the solve's start |
| `regulatesInSeries` | a pressure valve and a flow valve both regulating leave their junction in no row | owner option 4 |
| `standing`, `shutLines`, start open on a line not shut | flow valves in series; islands 1587, 1597 | unchanged |
| Target 0 starts closed, `initialModes` | a level valve at 0 drew 790 kg/s from 7.9 L | unchanged |
| Pocket redo when a flow valve closes, 787 | a closed valve seals a mover's side | unchanged; `VALVE_LAW` couples its ends |

Rules that stay for a bypass's valves and for pressure valves keep their code. So this step removes behaviour for the
common valves (ports, planned sources, hand-set flow valves) more than it removes lines. The lines go when a bypass's row
moves to the same form.

## 6. Results that move

- **Converged points.** The same roots as today's accepted modes, reached by another sequence of passes. Exact
  references move within the solver's tolerance (the equation gate, 1e-8). Bound: that tolerance.
- **The window of section 4.3.** A flow in it moves down by at most 8.3 % of the cap, to the open point. Drop readings
  near the cap move as stated there.
- **Checkpoints.** `VALVE_LAW` is a new ordinal at the end of `FlowControl.Mode`; the accepted-mode check
  (`PassiveStepSolver` 500) takes it. A flow valve's carried `VALVE_REGULATING` or `VALVE_OPEN` is read as `VALVE_LAW`.
  Modes are state. Read `rules/saves.md` and the checkpoint row of `FORMATS.md` before the build.
- Nothing else moves: no law, no constant, no booking.

## 7. Risks (candidates)

- **The corner.** A plain minimum has no derivative at `drop = 0, flow = target`. The Jacobian is differenced per block,
  and the counters `newtonIterationsStale` and `newtonRefreshesStalled` show it is reused across iterations. A branch
  change inside a pass can therefore stall once.
- **A junction behind the flow branch.** On the flow branch the valve's end pressure stands only in its hydraulic row.
  A junction with no other open connection is then singular for that iterate. The open branch is the root there; the
  start rule starts it open (the line passes less than the target). The smooth variant never has an empty column.
- **A wrong start.** The start rule reads start pressures. Where it picks the target branch for a target the island
  cannot reach, the Newton must cross the corner under its own damping (toy: 6 to 12 iterations, pressures positive).
  A pass that fails there fails for good: `openFailedRegulators` no longer rescues it.
- **Series with a pressure valve.** Both can bind inside one pass. See option 4.

## 8. Measurement

By `rules/measurement.md`: at most three forms on the 200-seed quick check, counters only, no times, one campaign for
the chosen form, no test with a rule switched off.

- **Step 0, counters.** Three `SolverDiagnostics` counters, a diagnostics-only commit: passes started by a flow valve's
  change between open and regulating; passes rescued by `openFailedRegulators` or `openStarved`; regulated-balance
  restarts. They are read beside `activeSetPasses`, `newtonIterations` and `stepAttempts`.
- **The check.** Three forms on the 200 seeds: today with the counters, R with the plain minimum, R with the smooth
  minimum. Read: holds by class, the counters above, `newtonBacktracks`, `newtonRefreshesStalled`.
- **Stop rule (my proposal).** If the first counter is under 2 % of `activeSetPasses` on today's form and none of the
  check's holds on today's form names a valve mode, stop: the moved references are not worth it.
- **Then** the watch-seed campaign and the final lane, once, for the chosen form.

## 9. Owner decisions

1. **Step 0.** A: take it (recommended; it costs one diagnostics commit and one 200-seed run of three forms).
   B: stop here.
2. **The row.** A: plain minimum (recommended: exact targets, no solver scale in a flow). B: smooth minimum, `eps` 0.02
   (no corner; offsets of section 4.2). The 200-seed check measures both; this decision is which one wins a tie.
3. **The window near the cap.** A: accept the moved result of section 4.3 (recommended: one point in place of two, and
   a throttled line no longer carries more than the same line open). B: keep a regulating line unsaturated; the row then
   needs the cap as a third argument.
4. **A pressure valve and a flow valve in one series.** A: keep "lower target wins" as decided on 2026-11-02; the
   pressure valve stands open where the flow valve's target is under the series' carried flow, decided at the solve's
   start and on each converged point (recommended for this step). B: leave such a series on today's pair until the
   pressure valve has its own row.

## 10. Build outline (after the decisions)

One implementation thread (Opus, high; a solver change with Gradle runs), in its own worktree.

1. `SolverDiagnostics`, `PassiveStepSolver`, `DeviceModes`: the three counters. Run the 200-seed check on this commit.
2. `FlowControl.Mode`: append `VALVE_LAW`. `PassiveStepSolver.saturates`, `couples`, the accepted-mode check.
3. `StepEquations.edgeRows`: the row. `DeviceModes.nextMode` and `initialModes`: a flow valve is `VALVE_LAW` or
   `CLOSED`; the bypass and pressure branches unchanged.
4. The start rule: `PassiveStepSolver.solve` (carried start, target change), `BalanceStart.BalanceNet` (the lesser of the
   law flow and the target), `StartSeeds.changedFlows`.
5. `lawBelowSuctionLimit` and option 4 at the solve's start. Remove what section 5 marks removed, for these valves.
6. Tests that state the pair's behaviour (`RegulatingValveHoldTest`, `PumpAheadOfFlowValveTest`,
   `StarvedRegulatingValveTest`, `FlowValveCapacityTest`, `FlowControlTest`) keep their end states; a test of a mode
   sequence is restated on the end state. Code guide: `fluid-step.md` (device modes), `fluid-laws.md`,
   `process-control.md`.

The brief with exact methods, test commands and done criteria is written when the form is chosen.
