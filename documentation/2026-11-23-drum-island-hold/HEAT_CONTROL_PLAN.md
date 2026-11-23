# The other heat controls on P2's form (D9)

Batch 2026-11-23-drum-island-hold. Owner, 2026-11-23: "generalize if revised P2 works"; "It works, go on". Written by the main thread from a reading of `HeatControl`, `AirCooled`, `HeatSide` and `PassiveStepSolver.plan` and `couple`. Nothing here is built or measured; section 4 is the measurement that comes first.

## 1. Summary

- P2 made a fired coil read its set point in the step's own state. On the owner's save the outlet went from off its set point in 57 of 59 flowing slices to 3 of 64 (`DRUM_HOLD_REVIEW.md`, "P2 built and replayed").
- The other heat sides with a set point are an air cooler and an exchanger side on an outlet temperature or a duty. Their controller sets an actuator before the step and holds it through the step (an air cooler) or through the whole slice (an exchanger side). So a flow, an inlet or a pressure that moves inside that span leaves the outlet off its target until the next plan.
- A fired coil's heat is free up to its duty. These sides' heat is bounded on both sides by what the actuator's two ends give. So the form is: the heat the controller wants, read in the step, clamped between the law's heat at the actuator's lowest and highest effort in the same state. The effort is read back after the step.
- How large the miss is today is not measured. Step 0 measures it on rigs and stops the work where it is under 0.05 K.

## 2. Today (read)

| Side | Controller | Planned | From | Held for |
|---|---|---|---|---|
| Fired coil | none: its own law | `FiredCoil.planned` (the firing share), and since P2 the set enthalpy and the fitting's heat in the row | step start | P2: nothing held but the firing share |
| Air cooler, OUTLET_TEMPERATURE or DUTY | `HeatControl.setting` on `AirCooled.planned`: the louvers' and fans' effort | `PassiveStepSolver.plan` | the step's start flow, inlet enthalpy and curve | one step |
| Exchanger side, its own bypass | `HeatControl.setting` in `ExchangerRelay.plan`: the bypass share | `PassiveStepSolver.couple` | the slice's start stream and the partner's read | one slice |
| Exchanger side, a fitted bypass (two real valves) | `ExchangerRelay.passageShare` | `couple` (`pairedPassageShare`): the valves' mass targets | the slice's start | one slice |
| Kettle pool, RATIO, COLUMN, OFF | none | | | |

`HeatControl.setting` is dead-beat on the stream: the effort whose heat is `(h(target) - inlet) * mass` at the planned values, found by a root search on the law's heat as a function of the effort, with the low limit as a second bound. An air cooler's heat at an effort is one march on its curve with the air film of that effort (`curve.withFilms(air.films(a)).march(...)`, no flash). An exchanger side's heat is its march against the slice's wall profile at `(1 - bypass)` of the flow, plus the give-back on all of it (`HeatSide.heat`).

## 3. The form

For a side with a controller on OUTLET_TEMPERATURE or DUTY, in every evaluation of the step:

`heat = clamp(wanted, low, high)`, on the side's own sign,
- `wanted` = for a temperature target: `|q| (h_target(P) - h_in)` plus, into a sized junction, the side's share of the fitting's heat `(|q| / In)(m_J / dt)(h_target(P) - h_J,start)`, bounded as P2's (at most the stream's own change either way); for a duty: the duty;
- `low`, `high` = the law's heat at the actuator's lowest and highest effort, at the same flow and inlet: an air cooler's with the louvers shut and with the fans at their limit; an exchanger side's at its bypass fully open (the give-back alone) and shut;
- the low limit of a cooled side is one more bound on `wanted`, as in `HeatControl.setting`.

After the step the effort is read back from the booked heat by the controller's own root search, once, outside the Newton: for the page, for the fans' power, for the partner's read and as the next plan's start.

`h_target(P)`: a single-phase outlet's enthalpy at a temperature does not move with pressure to any size that matters; a condensing or boiling outlet's does (the plateau's end). The parabola of P2 is used only where the curve holds a plateau inside the span; elsewhere the curve's own `enthalpyAt` stands.

What does not take the form: a fitted bypass. Its heat is made by a real split through two valves, so the passage's flow is the network's, not the law's. Its controller keeps planning the valves' targets per slice; the fitting's heat can be added to what it wants at plan time and nothing more. RATIO and COLUMN have no controller.

## 4. Step 0: measure the miss first (before any rule)

In a scratch test class, on the heat sides' existing rigs (`HeatControl` tests, the air cooler's and the exchanger's world tests), no production change:

1. An air cooler on an outlet temperature, a steady stream; then the flow raised 20 % and, apart, the inlet 10 K, each inside one interval. Print the outlet junction's temperature at the end of that interval and of the next three, against the target.
2. The same for an exchanger side on its own bypass, both streams steady before the change. Here the plan is per slice: print per step too.
3. The same for a condensing outlet (a target on the plateau's liquid end) with the downstream pressure raised 20 %.
4. Report the miss in K and how many steps or slices it lasts.

Stop and report after step 0. Where a miss is under 0.05 K nothing is built for that side. The numbers decide the scope with the owner.

## 5. Steps, for the sides step 0 leaves in

H1, the air cooler (planned per step today, so the nearest to the fired coil):
1. `AirCooled`: override the nine-argument `HeatLaw.heat` of P2. It needs the two bounds: `low` and `high` as two marches with `air.films(SHUT-or-natural)` and `air.films(most)`; the curve re-filmed, no flash. The row's cost for this side goes from one march to three per evaluation.
2. `PassiveStepSolver.plan`: keeps planning the effort (the page and the fans read it during the step); after the step `AirCooled.planned` on the booked flow and heat gives the effort back (`withDraught`), so the accepted graph carries the effort that made the booked heat.
3. The fans' power reads the effort: check where it is booked (`HeatUnit` / the air cooler's electric draw) and that it reads the accepted graph, not the planned one.

H2, an exchanger side on its own bypass:
4. `HeatSide`: the same override; `low` is `mass * giveBack`, `high` the march at bypass 0. One march per evaluation, as today, since the planned bypass's own march is replaced by the full one.
5. `ExchangerRelay.plan` keeps planning the wall, the give-back and the sit-out per slice. The bypass share becomes a result: read back after each step by `HeatControl.reach` on the booked heat, and written to the side (`withInputs`) so the partner's next read and the page see it.
6. `StepEquations.sideHeat` already passes the receiver's pressure, the fitting and the inflow for a fired coil; widen the test from `FiredCoil` to "a law with a set point" (a method on `HeatLaw`, false by default).

For both:
7. Words: `HeatControl`'s class comment (it says "never inside a Newton"), `code-guide/heat-units.md` (the control modes table), `heat-exchangers.md`, `fluid-step.md`.
8. Tests: step 0's cases as tests, with the outlet within 0.05 K of the target at the end of the interval the change happens in while the bounds allow; at a bound the heat equals the law's at that effort and the read-back effort is 0 or 1 with the matching `Limit`; the booked heat is the row's; a steady case moves by rounding only.

## 6. Pitfalls and what to read before building

- The clamp is a kink where the actuator saturates, and a controlled exchanger often runs with its bypass shut. Read how the wall row's kink is handled (`PhaseLayout.Wall`, decision A423, `SparseNewton.Equations.linearising`) before choosing how the Jacobian treats the clamp's branch; a side at a bound through a whole step is smooth.
- The partner. An exchanger's two sides are solved in their own islands and settle through the heat in transit (`ExchangerRelay`, `WAKE_TRANSIT`). A side whose heat is decided in its own row still books that heat; check that the partner's read takes the booked heat and the read-back bypass, not the planned one.
- Certificates: a steady controlled side must keep its certificate. The read-back effort must come back bit for bit in a steady state, or inside the deadband the plan already uses (`ExchangerRelay.Conductance.DEADBAND`, `VALVE_DEADBAND`).
- The low limit must hold in the step, not only at the plan.
- No saved format changes: the effort is already a field of both laws.
- An air cooler without power (`fanLimit`) and one in manual keep today's behaviour: only OUTLET_TEMPERATURE and DUTY take the form.
- Never run a test with the rule off; print before asserting.

## 7. Owner decisions

- E1: the scope after step 0. Recommended: build H1 and H2 where the measured miss is above 0.05 K; leave the fitted bypass as it is.
- E2: the fitting's heat for these sides, with P2's bound (at most the stream's own change either way). Recommended: the same bound.
- E3: the fitted bypass. Recommended: nothing now; its form is a solve of the split with two saturation modes, which is the form P2 avoided.

## 8. Delegation

Step 0 and, after the owner's scope, the build: one Opus high sub-thread in its own worktree, cut from this branch, on this plan. The main thread reviews its branch and replays where a replay can show it (the owner's save has two fired heaters; whether it has a controlled air cooler or exchanger is not checked).
