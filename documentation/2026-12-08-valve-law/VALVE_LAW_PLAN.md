# A flow valve on one row: proposal (2026-12-08)

**Status:** proposal for the owner. Nothing is built and no test ran. Every claim is marked **read** (from the code, with
its line), **arithmetic**, **toy** (the script of section 4) or **candidate** (not verified).

## Summary

**Outcome (2026-12-08, section 11): the main thread recommends not building the row.** The count gives it at most
2.75 % of the passes of solves with a flow valve; it does not remove the one hold the count found (seed 156); and the
one-way branch that would cover that hold needs a per-pass closed flag, a mode by another name. The hold does not come
from the open and regulating pair the row replaces: it needs the valve line's flipping column and the open valve's
pin at zero flow together, and three changes outside the row each remove it in a toy. The sections below are the
proposal as written before the counts.

**Decisions asked of the owner** (options in section 9). Only the first is needed now:

1. Step 0: a flow-valve option in the hold-fuzz harness and three counters, then 200 seeds on today's code. No solver change.
2. At the build: the row as a plain minimum (exact, with a corner) or a smooth one (no corner, flow under the target).
3. At the build: a moved result, a throttled line follows the velocity cap's law in every state.
4. At the build: a pressure valve and a flow valve in one series keep today's pair of modes.

**What is proposed.** A flow valve that regulates gets one row in place of two modes:
"its drop is 0, or its flow is on the target". The drop stays an unknown, as today. One start rule goes with it: the
valve's start point is on the branch that today's reopening test picks.

**What it is for.** Today a pass converges with the valve open or regulating, the mode changes, and a new pass starts.
Section 5 lists the rules that guard that change. Their comments name at least ten fixes in eight batches between
2026-11-11 and 2026-12-04, most of them a hold. With one row, a pass that states a target the line cannot reach has a root (the valve open), where today it
has none.

**What the toy check shows** (2 to 4 unknowns, section 4; it decides no cost). It changed the row three times:

- **The drop is scaled by the connection's drive, not by the island's pressure.** With the island's pressure, a valve on
  its drop on a 60 or 300 bar island leaves for the open line on a full Newton step (1843 kg/s for a 5.46 kg/s target).
- **The flow branch is stated on the law's flow, not on the carried flow.** On the carried flow, a start on the cap's
  plateau steps from 5.25 to -75.2 kg/s. The record at `PassiveStepSolver` 823 has 5.25 to -75.9.
- **The start rule is part of the row.** Behind a set-flow pump that passes 50.9 kg/s, a target of 60 ends with the valve
  open at 50.9 kg/s, where today's regulating row ends at -441.6 bar. But one full-step iterate reaches -44 bar; a damped
  Newton stays above 3.9 bar.
- The target as a cap in the line's law (no row, no drop unknown) is not proposed: on its plateau the Newton has no
  slope to leave it.

**What is not known.**

- What the valve modes cost today. The stored lanes hold one counter, `activeSetPasses`, for every cause. And the
  campaign cannot count it: the hold-fuzz worlds hold pressure valves only (**read**: the lane's harnesses,
  `tools/unified-thermo-port-forms/hold-fuzz-bundled/src/HoldFuzzTest.java` 183 and 194, `hold-fuzz-cold` 103 and 114).
  No campaign has ever run a flow valve's modes.
- Whether the corner of the plain minimum costs Newton iterations in a real island.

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
- The mode changes after a converged pass (`DeviceModes.nextMode`, 106 to 129): regulating to open at
  `drop < -0.01 Pa` or a target above the cap; open to regulating at `flow > target`; either to closed on a reverse flow.
- A regulating valve's line is not saturated at the velocity cap; an open one is (`PassiveStepSolver.saturates`, 2329).
- So today's model is already "the valve finds the drop that meets the target". The proposal changes how the limit
  `drop >= 0` is stated: inside the row, in place of a mode.

## 3. The forms

### R, one row with the drop unknown (proposed)

For a flow valve that is not bare, not standing, has no held opening, no bypass row and a target above 0:

`f = min( drop / driveScale , (yT - y) / max(0.001, yT) )`, at a tie the flow branch.

- `y` is the law's flow, the connection's own unknown. The line carries `saturated(y)` in every state.
- `yT = target (1 - (target/cap)^8)^(-1/8)` is the law flow at which the saturated line carries the target, the inverse of
  `PassiveStepSolver.saturated`. At a target at or above the cap it is infinite and the row is `drop = 0`.
- `driveScale` is the connection's drive on the pass's seeds (end pressures and column, no drop), with a floor. It is
  constant through a pass, as `pressureScales` is (`StepEquations` 186), and only selects the branch away from a root.
- At a root one argument is 0 and the other is 0 or more: the valve open with the flow at or under the target, or the
  flow exactly on the target with a drop of 0 or more. No scale stands in a root.
- One mode, `VALVE_LAW`, appended to `FlowControl.Mode`. `CLOSED` stays for a target of 0 and for a reverse flow.
- Precedent in the same switch: the pump's suction limit is `max(-flow, (p - limit)/scale)` (1790).
- Smooth variant: `(a + b - sqrt((a - b)^2 + eps^2)) / 2`, `eps` 0.02 as `PositiveDisplacement.ROUNDING`. Its root is
  `a b = eps^2 / 4`. Section 4.2 gives its offsets.

**The start rule** (start values, no mode). At a solve's start, after a target change and when a closed valve reopens,
the valve starts:

- open (`drop = 0`, its own law flow) where its line, open on the start pressures, passes less than the target (the test
  of `DeviceModes` 126), where the target is above a set-flow mover's bound in its series (`moverBounds`), or where its
  supply is starved (`InletPhase.starved`);
- else on the target (`y = yT`, the drop the drive leaves at that flow).

The balance states the same: a flow valve's line carries the lesser of its law flow and its target
(`BalanceStart` 382 prescribes the target only in `VALVE_REGULATING` today).

### L, the target as a cap in the line's law (not proposed)

The line carries `min(saturated(y), target)`. There is no drop unknown and no actuator row; the drop is what the drive
leaves. It has the same roots as R. Reasons against it:

- **toy:** on the plateau the limiter is a prescribed flow to the linearization, and nothing in the Jacobian leaves it
  (section 4.1: no convergence with full steps, 13 to 30 damped iterations near an unreachable target).
- **arithmetic:** with a slope it is not exact. The cap's own law (exponent 8) carries 6.1 % under the target where the
  valve takes 10 % of the drive (section 4.2).
- **read:** the drop's readers (`PipeObservation.valveDrop`, `FlowControl.opening`, and what reads those) take it from
  the unknown. Each would need a derived value.
- **read:** a fitted bypass's valve states an energy row in place of a target (1793). A cap cannot hold that row.
  **Candidate:** R can take it later.

## 4. Numbers

The script is `tmp/valve-law/toy.mjs` (scratch, not tracked; `node tmp/valve-law/toy.mjs`). It holds no solver code.
Its parts: the pump law of `PositiveDisplacement` (constants copied), line losses `k q |q| + c q` with 1 % of the loss
linear at the open flow, a numeric Jacobian, and either full Newton steps or a halving line search on the residual norm.
The solver's Newton backtracks (`SolverDiagnostics.newtonBacktracks`), so the damped column is the nearer one. The toy
has no property box, no phases and no step limit; its iteration counts are not a cost.

### 4.1 Where the first steps land (toy)

- **K1**, the record of `DeviceModes` 121: 2.5 bar into 1.0 bar, open line 147 kg/s, target 5.46 kg/s.
- **P**, the record of `DeviceModes` 186: a set-flow pump (51 kg/s, relief rise 10 bar, suction 1 bar), 1 bar of friction
  to a junction, the valve's line (2 bar of friction at 51 kg/s) to a 2 bar sink. The line passes 50.9 kg/s. The start is
  the point carried at 40 kg/s.
- **S**: K1's line on islands at 2.5, 60 and 300 bar; the start is the valve on its drop with the flow 5 % short.
- **C**, the record of `PassiveStepSolver` 823: a line capped at 3.65 kg/s whose open law flow is 5.25; the start is the
  open, capped point; the target falls to 0.75 kg/s.

| Case, start | Form | Full steps | Damped |
|---|---|---|---|
| K1, closed, drop over 2.5 bar | R | 4 it, flow far past 147 kg/s | 3 it, largest flow 7.2 kg/s |
| K1, closed, drop over the drive | R | 2 it, never above 5.46 | 2 it |
| K1, start rule | R | 0 it | 0 it |
| K1, balance | L | 0 it, never above 5.46 | 0 it |
| S, drop over the island's 60 or 300 bar | R | 4 it, largest flow 1843 kg/s | 3 it, 5.47 kg/s |
| S, drop over the drive, any island | R | 2 it, never above 5.46 | 2 it |
| C, flow branch on the carried flow | R | diverges; first step to -75.2 kg/s | 3 it |
| C, flow branch on the law flow | R | 2 it, never above 5.25 | 2 it |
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
- In C the carried flow's slope in the law flow is 0.036 at 5.25 kg/s, so the step to the target is 28 times too long.
  The same slope is 0.53 at a target of 0.9 of the cap and 0.056 at 0.99 of it. Stated on the law flow, the branch is
  linear.
- The P rows used the drop over a 10 bar scale and the flow branch on the flow; no cap acts in P.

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

R's smooth variant runs under the target by `eps^2 / (4 a)` of it, `a` the valve's share of the drive: 0.02 % at a share
of 50 %, 0.1 % at 10 %, 1 % at 1 %. An open valve keeps a drop of `eps^2 / (4 b)` of the drive, `b` the share the flow is
under the target: 0.1 % of the drive for a flow 10 % under. The plain minimum has neither offset.

### 4.3 A target near the velocity cap (arithmetic, a moved result)

Today a regulating line is not saturated and an open one is. For a target of 0.99 of the cap on a line whose open law
flow is 1.05 targets, two points are consistent today:

- open: the line carries 0.943 of the target, under it, so it stays open;
- regulating: the line carries the target with a drop of 9.3 % of the drive, above 0, so it stays regulating.

Which one a solve reaches depends on its start. The window is every target between `saturated(y)` and `min(y, cap)`;
it is 8.3 % of the cap wide at `y = cap`, 0.05 % at `y = 2 cap` and 0.02 % at `y = cap / 2`. With one saturated mode there
is one point: the open one in this window. A regulated flow outside the window does not move. Its drop reading moves by
the difference of the line's loss at `yT` and at the target: none at a tenth of the cap, 0.1 % of the line's friction at
half the cap, 15 % at 0.9 of the cap.

## 5. The rules, one by one

Each rule is classed by the cause its comment records (`rules/physics.md`: a measured reason blocks a removal unless the
cause goes). The first two columns are **read**; the last is a **candidate** until the 200-seed check.

| Rule | Recorded cause | With the row |
|---|---|---|
| Open to regulating and back, `nextMode` 114 to 119 | the pair itself | removed |
| Target above the cap opens, 116 | a regulating line is not saturated | removed: `yT` is infinite there |
| Reopening test K1, 120 to 127 | open first, 147 kg/s before 5.46 failed at every step size | becomes the start rule |
| Start open above a mover's bound, `PassiveStepSolver` 517 to 526 | 50 kg/s of a 10 kg/s pump, a thousand relief rises down | becomes the start rule |
| Start open when starved, 526, and `openStarved` | a drained drum has nothing to regulate | start rule; the re-solve is removed (the open branch is a root) |
| `openFailedRegulators` | 60 kg/s on a line that passes 51: no root | removed for these valves: the pass has a root |
| Regulated-balance restart and `offPlateau`, 823 to 849 | a law flow on the cap's plateau: 5.25, -75.9, 48 | stays as a start value, keyed to a target that fell; toy C says the valve's own row no longer needs it |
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

- **The corner.** A plain minimum has no derivative at `drop = 0, y = yT`. The Jacobian is differenced per block,
  and the counters `newtonIterationsStale` and `newtonRefreshesStalled` show it is reused across iterations. A branch
  change inside a pass can therefore stall once.
- **The branch away from a root.** The smaller argument is the active one, so the two scalings decide the path. Toy S
  and toy C each found a scaling that leaves for a far point on a full step. The toy tested four cases; a real island
  can hold a fifth. The drive scale needs a floor for a line at rest, and the floor is not chosen.
- **A junction behind the flow branch.** On the flow branch the valve's end pressure stands only in its hydraulic row.
  A junction with no other open connection is then singular for that iterate. The open branch is the root there; the
  start rule starts it open. The smooth variant never has an empty column.
- **A wrong start.** The start rule reads start pressures. Where it picks the target branch for a target the island
  cannot reach, the Newton must cross the corner under its own damping (toy: 6 to 12 iterations, pressures positive).
  A pass that fails there fails for good: `openFailedRegulators` no longer rescues it.
- **Series with a pressure valve.** With both on a regulating row their junction's pressure is in no row, the Jacobian is
  singular and the pass fails. Today a mode change prevents it; inside one row nothing does. Hence option 4 B.

## 8. Measurement

By `rules/measurement.md`: at most three forms on the 200-seed quick check, counters only, no times, one campaign for
the chosen form, no test with a rule switched off.

- **Step 0a, the harness.** The hold-fuzz worlds draw `PressureValve` only. Add an option (off by default, so the stored
  seeds keep their worlds) that draws part of the valves as flow valves with a mass target, and changes a target between
  slices. Without it every count below reads 0.
- **Step 0b, counters.** Three `SolverDiagnostics` counters, a diagnostics-only commit: passes started by a flow valve's
  change between open and regulating; passes rescued by `openFailedRegulators` or `openStarved`; regulated-balance
  restarts. They are read beside `activeSetPasses`, `newtonIterations` and `stepAttempts`.
- **Step 0c, today's code.** 200 seeds with the option on. Read the counters and the holds by class.
- **Stop rule (my proposal).** If the first counter is under 2 % of `activeSetPasses` and no hold names a valve mode,
  stop: the moved references are not worth it.
- **Step 0 result (2026-12-08, [STEP0_COUNT_REVIEW.md](STEP0_COUNT_REVIEW.md)).** 200 seeds, no hold: 3 mode changes,
  0 rescued passes and 3 balance restarts in 23,388 passes. By the rule as written (0.013 %, no hold) the answer is
  "stop". The run does not carry that answer: 85 of the 103 flow valves stood at a dead end and 4 were in an island at
  the end, so the worlds did not put flow through flow valves.
  - The generator places every device at the far end of its run (`HoldFuzzTest.world`, read; the cold harness has the
    same line, read).
  - Traced from the run's layouts (`tmp/valve-law/trace.mjs`, scratch; its joining rule is an approximation of the
    harness): 18 flow valves have both faces joined, and 4 of them stand between two boundaries (tank, generator,
    void). Those 4 are the 4 in an island (seeds 4, 55, 145, 185). The other 14 have a boundary on one side only.
  - The pressure valves of the same run: 86 drawn, 6 with both faces joined, 2 between two boundaries. So of the 189
    valves of seeds 1 to 200, 6 can carry flow.
  - A second count needs: the flow valve fitted on a straight pipe that stands between two boundaries; a count per
    seed of the flow valves that carried flow, as the run's validity gate; and the stop rule's share taken over the
    passes of solves that hold a flow valve (a fourth counter), not over all passes.
- **Step 0d, the second count (the owner, 2026-12-08: "Yes, second count"). Set before the run:**
  - **The harness.** One flow valve per seed, on the plain pipe with the smallest hash among those with exactly two
    joined neighbours on opposite faces, each face reaching a boundary without passing the pipe. By the stored layouts
    121 of the 200 seeds have such a pipe (351 pipes). Drawn valves stay pressure valves. One valve only: two such
    pipes of one seed mostly stand in series on one run.
  - **Facing.** A flow valve passes flow one way (read: `DeviceModes.nextMode`, reverse flow closes it). It points away
    from the side that alone reaches a generator, else toward the side that alone reaches a void, else by a hash bit.
  - **Counters.** `flowValveSolves` and `flowValvePasses`: the implicit solves whose graph holds a flow valve, and
    their passes. The failure openings and the balance restarts are counted in those solves only.
  - **Validity gate.** Per solved interval the harness reads each flow valve's mode and average flow. The run is
    valid when at least 40 valves carried more than 1e-3 kg/s in some interval, at least 10 of them while regulating
    and at least 10 while open. A run that misses the gate is reported and not repeated.
  - **Stop rule, restated.** Stop when `valveModeChanges` is under 2 % of `flowValvePasses` and no hold names a valve
    mode. The share over `activeSetPasses` and the first run's counters (the same seeds with 4 valves in flow) are
    reported beside it.
- **Step 0d result (2026-12-08, [STEP0_COUNT_REVIEW.md](STEP0_COUNT_REVIEW.md), "Second count").** 200 seeds, refused 0.
  - **Gate met:** 121 flow valves, 63 carried flow, 37 while regulating, 53 while open.
  - **The stop rule's answer rests on the denominator.** `valveModeChanges` is 411.
    - Restated rule: 2.57 % of the 15,982 passes of solves that hold a flow valve. Above 2 %: go on.
    - Rule as first written: 1.67 % of all 24,621 passes, and the one hold's status names no valve mode: stop.
    - The margin over 2 % is 0.57 points. How the 411 spread over the seeds is not known (no per-seed counters in
      this run).
    - One seed held, 156, in the island of its flow valve.
  - **What the row removes, at most (section 5):** the 411 passes started by a change between open and regulating and
    the 29 passes solved again after a failure opening: 440 of 15,982 passes (2.75 %; 1.79 % of all passes). The 396
    regulated-balance restarts run inside the changes to regulating, so they are not passes on top of the 411; with
    the row the balance stays as a start value after a target fell (at most the run's 286 target edits).
    A solve with a flow valve takes 1.241 passes, one without 1.071; the mode changes are 411 of the 3,106 passes
    after the first (13 %).
  - **Against the first run** (same seeds, 4 valves in flow): passes 23,388 to 24,621 (+5.3 %), Newton iterations
    97,454 to 107,878 (+10.7 %), backtracks 90,130 to 76,312. These hold every effect of the valves, not the mode
    changes alone.
  - **Seed 156 (read from the two runs' reports, not replayed, not diagnosed).**
    - The world: a generator fills the lower tank through its liquid port. A 0.1 m line joins that tank's vapour port
      to the upper tank.
    - Without the flow valve (first run): that line carried 0.27 kg/s upward, out of the lower tank, and the island
      ended `FULL` at tick 13,161, clean.
    - With the flow valve on that line (2 kg/s, pointing down, faced by the hash, so against that flow): the valve
      showed `VALVE_OPEN` at flow 0 in all 21 solved intervals and never `CLOSED`; the plain pipe above its junction
      showed `CLOSED`; 1.042 bar stood below the valve and 1.026 bar above; the fill ran at 0.52 kg/s. The island held
      at tick 2,861: "Phase/device active-set cycle" 7 times, singular Jacobian 5, line search stalled 7.
    - Not explained: the junction above the valve shows 834.2376756109393 kg, the generator's mass to 12 digits.
    - Which device cycled is not known. Candidate only: the valve between open and closed. The proposed row states
      open and regulating; `CLOSED` against reverse flow stays a mode, so the row as proposed may not remove this hold.
  - **Seed 156, diagnosed (2026-12-08, [SEED156_HOLD_REVIEW.md](SEED156_HOLD_REVIEW.md); one replay with a pass
    probe, the hold repeated line for line).**
    - Expected: the valve passes nothing upward, the lower tank's pressure rises to about 2.3 to 2.4 bar and the fill
      stops; nothing moves above the tank. No hold.
    - The code, three parts (measured and read):
      1. The junction above the valve was sized with 5.85 kg of the generator's crude though no flow ever reached it:
         the island's balance left it undriven, but it was built on a fluid the island holds, so it kept that fluid
         as its guess (`PassiveNetwork.mintJunctions`, decisions D46 and D55). Nothing washes a guess out of a dead
         end. It stands as a 1,637 Pa column of two-phase crude (167 kg/m3) on a vapour line.
      2. A flow valve at zero flow stands `VALVE_OPEN`, and its row (drop 0) passes the tank's pressure up to that
         junction. `DeviceModes` closes a flow valve only on a reverse flow, and the line above is shut at every solve
         start (the upper tank is dry), so the flow is exactly 0 and the valve never closes.
      3. Once the tank passed about 1.03 bar, the interval solver's reopen test saw the junction's pressure above the
         dry upper tank's and reopened that line. With it open, the open valve sent the tank's vapour up at 1.3 to
         1.7 kg/s, closed, then reopened on the crude column's head (+430 Pa, rule K1): a cycle at every step size,
         from 4 s down to 7.6e-6 s. 20 refusals and 20 failed solves, then the hold.
    - My two candidates above are out: the valve never cycled before the line was reopened, and no pass had the
      junction sealed.
    - **The row as proposed does not remove it** (read): at zero flow its flow branch is positive, so the drop is 0,
      the same pin as `VALVE_OPEN`; closing on reverse flow and K1 both stay.
    - So the hold is no reason to build the two-branch row. What remains for it is the count: at most 2.75 % of the
      passes of solves with a flow valve.
    - **Candidates, none shown to remove the hold:** a third branch that states the one-way limit in the row (no flow
      and no pressure passed against the facing), so `CLOSED` for reverse flow and its reopening leave the mode
      rules; and, apart from the valve, an undriven junction as a placeholder whatever it was built on (the review's
      O4, which changes what D46 and D55 state today). The review's O1 to O4 are the owner's options; none is built.
    - A one-way branch needs a plan and a toy on this seed's numbers before any build: the new mode would no longer
      couple its ends in every state (section 5, the pocket redo), and every reader of a flow valve's `CLOSED`
      (`OneWayClosures.reopenable`, `closeIllegalStarts`, the pocket redo, K1) has to be listed.
    - No lane runs seed 156 with the flow-valve option on, so a fix needs its own test world, built from the layout.
  - 58 of the 121 valves never carried flow; 32 of the 34 valves faced by the hash are among them.
- **At the build.** The same 200 seeds on R with the plain minimum and R with the smooth minimum (three forms with
  today's). Read: holds by class, the counters above, `newtonBacktracks`, `newtonRefreshesStalled`. Then the watch-seed
  campaign and the final lane, once, for the chosen form.

## 9. Owner decisions

1. **Step 0.** A: take it (recommended). It costs a harness option, three counters and one 200-seed run; it changes no
   solver behaviour, and the flow-valve worlds are useful to every later valve change. B: stop here.
2. **The row.** A: plain minimum (recommended: exact targets). B: smooth minimum, `eps` 0.02 (no corner; offsets of
   section 4.2). The 200-seed check measures both; this decision is which one wins a tie.
3. **The window near the cap.** A: accept the moved result of section 4.3 (recommended: one point in place of two, and
   a throttled line no longer carries more than the same line open). B: keep a regulating line unsaturated; the row then
   needs the cap as a third argument.
4. **A pressure valve and a flow valve in one series** (`ControlConstraints.series`). A: the flow valve takes the row;
   the pressure valve stands open where the flow valve's target is under the series' carried flow, decided at the solve's
   start. A pass in which both come to regulate fails with nothing to rescue it. B: the valves of such a series keep
   today's pair until the pressure valve has its own row (recommended: the pair's code stays for the bypass anyway, and
   no new failing case appears).

## 10. Build outline (after step 0 and the decisions)

One implementation thread (Opus, high; a solver change with Gradle runs), in its own worktree.

1. `FlowControl.Mode`: append `VALVE_LAW`. `PassiveStepSolver.saturates`, `couples`, the accepted-mode check.
2. `StepEquations.edgeRows`: the row, with `yT` from the pass's `cap` and the drive scale beside `pressureScales`.
   `DeviceModes.nextMode` and `initialModes`: a flow valve is `VALVE_LAW` or `CLOSED`; the bypass, pressure and series
   branches unchanged.
3. The start rule: `PassiveStepSolver.solve` (carried start, target change), `BalanceStart.BalanceNet` (the lesser of the
   law flow and the target), `StartSeeds.changedFlows`.
4. `lawBelowSuctionLimit` at the solve's start. Remove what section 5 marks removed, for these valves.
5. Tests that state the pair's behaviour (`RegulatingValveHoldTest`, `PumpAheadOfFlowValveTest`,
   `StarvedRegulatingValveTest`, `FlowValveCapacityTest`, `FlowControlTest`) keep their end states; a test of a mode
   sequence is restated on the end state. Code guide: `fluid-step.md` (device modes), `fluid-laws.md`,
   `process-control.md`.

The brief with exact methods, test commands and done criteria is written when the form is chosen.

## 11. After the counts and seed 156 (2026-12-08)

**What is measured, read and shown in a toy** (details in section 8, `STEP0_COUNT_REVIEW.md`, `SEED156_HOLD_REVIEW.md`):

| Question | Answer | Label |
|---|---|---|
| What do the open and regulating modes cost today? | 411 mode changes and 29 failure openings in 15,982 passes of solves with a flow valve: 2.75 % | measured, 200 seeds |
| Does the row of section 3 remove seed 156's hold? | No: at zero flow it pins the junction as `VALVE_OPEN` does | read |
| Does a one-way branch in the row remove it? | No: alone it goes singular earlier (the valve row and the junction's mass row both read "no flow", so the junction's pressure stands in no row) | toy |
| What does the one-way branch need? | A per-pass closed flag and a consistent column. About 20 places read a flow valve's `CLOSED` to decide structure (listed in the review) | toy, read |
| What removes the hold? | Any one of: the valve line in its allowed direction's donor column (O3); the undriven junction holding the ambient (O4); the valve starting closed when its upstream side is sealed (O1) | toy |

**Why the hold is not the open and regulating pair.** The cycle needs two things together: the line's column flips between the
tank's vapour (22 Pa) and the junction's crude (1,640 Pa) from pass to pass, and the open valve at zero flow passes
the tank's pressure up. With one consistent column, today's rules solve every step of the toy's fill and end with the
valve closed against 1.35 to 1.39 bar and the upper tank empty, as expected.

**Recommendation.**

1. Do not build the row. Keep the harness option and the five counters: they found a hold on `main`'s solver that
   no stored campaign could reach, and they are the only campaign that runs a flow valve in flow.
2. Fix seed 156's hold as its own package, outside this plan. The three changes, for the owner:
   - **O3, the column.** A one-way device passes nothing against its facing, so its line can only hold what its
     upstream end gave. The column then no longer depends on the sign of a drive that is zero within roundoff. One
     place in the code (`StepEquations` 439), but it changes the column of every one-way line at rest; how many
     references move is not counted. It leaves the junction's crude where it is.
   - **O4, the junction's content.** A junction that no source drives holds the ambient, whatever it was built on.
     It removes 5.85 kg of crude that nothing delivered. It changes what D46 and D55 state today ("one built on a
     fluid the island holds keeps that fluid as its guess"), and how many junctions it touches is not counted.
   - **O1, the start rule.** One more case in the sealed-pocket rule (D58): the valve starts closed when its
     upstream side is sealed. It adds a rule where O3 and O4 remove a cause.
   The toy does not rank them:
   - With O3 on coarse steps and with O4 on both grids, the step still goes through one reopen and a kept-open solve
     (3 passes). With O1 it never does (1 pass). The run's own steps moved the tank by hundreds of Pa, so the coarse
     rows are the ones that apply.
   - In the trace that kept-open solve failed at pass 0 for steps of 0.25 s and more, and 13 of the 20 failures were
     on the laid-out upper tank. The toy models neither.
   So the choice belongs to a fix plan: counts of what O3 and O4 change, and a test world from seed 156's layout.
3. The toy is not the solver: it has no flash, a given tank pressure and one geometry, and it reproduces 7 of the 20
   failed solves (the cycle), not the 13 that failed on the laid-out upper tank. A fix is proven by its own test
   world built from seed 156's layout, because no lane runs that seed with the flow-valve option on.

**Open, not decided here:** whether a campaign of the lane turns the flow-valve option on; the two holds of the
in-line option (seeds 55 and 70, batch `2026-12-08-hold-fuzz-in-line`).
