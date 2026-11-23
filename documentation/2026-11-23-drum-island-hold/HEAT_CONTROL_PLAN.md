# The other heat controls on P2's form (D9)

Batch 2026-11-23-drum-island-hold. Owner, 2026-11-23: "generalize if revised P2 works"; "It works, go on". Written by the main thread from a reading of `HeatControl`, `AirCooled`, `HeatSide` and `PassiveStepSolver.plan` and `couple`. Nothing here is built or measured; section 4 is the measurement that comes first.

**Step 0 measured, 2026-11-23 (the sub-thread's scratch class; report kept in `tmp/drum-hold/heat-control-step0/REPORT.md`, git-ignored). Two premises of this plan failed; read this before the sections below, which stand as first written.**

- **No exchanger side has its own bypass controller (read, `HeatUnit` lines 47 to 49, 129 and 136; confirmed by the main thread).** `physicalBypassOnly()` is true for every exchanger, so `controller()` is null and its side runs at bypass 0. An exchanger's temperature or duty is held only by the fitted bypass with its two valves, which section 3 leaves out. Measured on the water pair: a cold side set to 313.15 K ran at bypass 0 with its outlet at 343.78 K through 600 s. So H2 has no subject, except a kettle's tubes, which were not measured. The main thread wrote section 2 from `HeatControl`, `HeatSide` and the code guide's table and did not read `HeatUnit`.
- **An air cooler takes no duty target (read, `HeatUnit` lines 104 and 105).** Only OUTLET_TEMPERATURE. The code guide's control table (`heat-units.md`) lists DUTY for it and is wrong there.
- **The air cooler's lag is one plan step (measured, water, 61 m², 5 s intervals of three steps).**

| Case | Target | Worst, after the first step | End of the interval of the change | End of the next interval |
|---|---|---|---|---|
| Flow +20 % | 338.15 K | +1.78 K | +0.09 K | +0.002 K |
| Inlet +10 K (off the bound) | 345.15 K | +2.69 K | +1.01 K | +0.056 K |
| Condensing steam, the flow falling 11 % | 392.86 K | -45.9 K for one 1 s step | -0.30 K | +0.0005 K |

  With the inlet +10 K at the first target the fans stand at full speed and the outlet stays 1.31 K high: the actuator's limit, not the lag.
- **A condensing air cooler whose pressure follows its own condensing cycles for good (measured, rig A: a 5 cm inlet stub).** The plan flips every interval between louvers almost shut (two steps) and condensing (one step); the outlet ends every interval at 373 to 378 K against 391.32 K, before and after any change. Candidate: a fixed temperature on a pure fluid's plateau names the liquid end at one pressure and superheated vapour at another, so the target itself jumps by the latent heat; this is the target's definition, not the actuator's lag, and the parabola of section 3 cannot represent it.

What this leaves of the plan: H1 (the air cooler) would remove a miss that lasts one interval; H2 has no subject; the cycle of rig A is a defect of its own, not planned here.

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

## 9. The build: a set point on a plateau solved in the step, for the air cooler and the fired coil (owner, 2026-11-23: "A: solve in the step"; "furnace has evaporation problem this is basically the same")

This section replaces H1 and H2 of section 5 (H2 has no subject, see the top). It is the form of section 3 for an air cooler on OUTLET_TEMPERATURE, plus what a condensing plateau needs. Decision E4 at the end is the owner's.

**The physics.** On a flat plateau a temperature does not name an enthalpy: any condensed part has that temperature, and the temperature follows the pressure. So a temperature target on a plateau is met by the pressure, and the condensed part is whatever balances it. The code turns the target into the plateau's liquid end at the step's start pressure (`HeatCurve.lowestEnthalpyAt`), a jump of the latent heat where saturation meets the target, and the cooler's own condensing moves its pressure across that point (measured: 479 kW, 70 kPa, section "A condensing air cooler's cycle" of `DRUM_HOLD_REVIEW.md`).

**The fired coil has the same jump (owner).** A heated side's target on a plateau names its vapour end (`HeatCurve.enthalpyAt`: "a fired coil set to a pure stream's saturation temperature boils it"). So a coil boiling a pure or narrow-boiling stream asks for the whole latent heat where saturation is at or under its set point and for sensible heat alone where it is above, and its own boiling moves its pressure. P2's parabola of the set enthalpy through three pressures cannot hold a jump either. The enthalpy of a stream at a temperature and a pressure is one function whichever way the heat goes: liquid below saturation, vapour above, and the plateau between. So the target below is the same for both laws; only what the code did at the plateau itself differed (the liquid end for a cooled side, the vapour end for a heated one).

**The rule.** In every evaluation of the step, for an `AirCooled` whose control is on OUTLET_TEMPERATURE:

`cooling = clamp(wanted, 0, most)`, `heat = -cooling`,
- `most` = the law's cooling at the highest air share it may take (`air.draught(fanLimit)`) at the evaluation's flow and inlet: one march on the re-filmed curve, in place of the march at the planned share. With the louvers shut the cooling is 0, so the lower bound costs nothing.
- `wanted` = `|q| (h_in - h_target(P))` plus, into a sized junction, the side's share of the fitting's heat, bounded as P2's.
- `h_target(P)`, P the receiving end's pressure in the evaluation:
  - a curve without a flat plateau in `[T_target - BAND, T_target + BAND]` at any of the three sampled pressures: `curve.lowestEnthalpyAt(T_target)` on P2's parabola in the pressure (`setParabola`'s three samples, with `lowestEnthalpyAt`);
  - a curve with a flat plateau (two knots of one temperature): `s = T_target - T_sat(P)`, `T_sat(P)` a parabola through the plateau's temperature at `P0` and `P0 (1 ± CURVE_SPAN)`; `h_target = h_liquid + (h_vapour - h_liquid) * ramp(s)` with `ramp(s) = clamp((s + BAND) / (2 BAND), 0, 1)`, the two ends at the plateau's knots on the curve at `P0`, less the liquid's sensible heat below `T_sat - BAND` and plus the vapour's above `T_sat + BAND` (the curve's own slopes there).
- `BAND` = 0.25 K (decision E4): inside it the target is a condensed part, not an enthalpy. A side that settles on a plateau ends with its saturation temperature within `BAND` of the target.
- The low limit of `HeatControl` bounds `wanted` as today, read in the same evaluation.

After the step the air share is read back from the booked heat by the controller's own root search on the re-filmed curve at the booked flow and inlet (`HeatControl.reach` through `AirCooled.planned`'s lambda), once, outside the Newton, and written to the accepted graph (`withDraught`) with its `Limit` (`HIGHEST` where the cooling stood at `most`, `LOWEST` at 0). The page, the fans' power and the next plan read that.

**Steps.**
1. `HeatLaw`: a method `setPoint()` (false by default; true for `FiredCoil` and for an `AirCooled` with a controller on OUTLET_TEMPERATURE). `StepEquations.held` / `sample` / `sideHeat` test it where they test `FiredCoil` today, so the receiver's pressure, the fitting and the inflow reach the law.
2. `PassiveStepSolver.setParabola`: generalise from `FiredCoil` to a law with a set point: the temperature is the law's target; for a cooled side the enthalpy is `lowestEnthalpyAt`. Where a sample holds a flat plateau inside the band, keep instead the plateau's temperature at the three pressures and its two end enthalpies at `P0` (`SideCurve` gets them as one small record, null for none).
3. `AirCooled`: override the nine-argument `heat` with the rule above. `planned` stays for MANUAL and for the first plan; for OUTLET_TEMPERATURE it is what the read-back calls.
3b. `FiredCoil.setEnthalpy`: where the curve keeps a plateau record, the ramp's `h_target(P)` in place of the parabola; elsewhere P2's parabola, unchanged. A coil set exactly on a pure stream's saturation temperature then boils half of it, and one set `BAND` above boils all of it: say so in `FiredCoil`'s comment and in the heater's hint if it names the saturation temperature.
4. `PassiveIntervalSolver`, where a step is accepted: for each `AirCooled` with a set point, the read-back; the accepted graph carries the air share that made the booked heat. Check what reads the fans' power (the unit's electric draw) and that it reads the accepted graph.
5. Words: `HeatControl`'s class comment ("never inside a Newton" no longer holds for an air cooler's temperature), `AirCooled`, `code-guide/heat-units.md` (the control table: an air cooler takes no DUTY; the set point is solved in the step), `fluid-step.md`.

**Corrected before the build (the sub-thread's reading and numbers, 2026-11-23).** Step 2 as written does not match the code in two places, both the main thread's: (a) `setParabola` samples its side pressures over the target ± 2 K, but a steam's saturation temperature at `P0 (1 ± 0.2)` lies 5 to 6 K from the one at `P0`, so those windows hold no plateau; (b) with the three saturation temperatures about 6 K apart, a plateau inside the target's band at one of the three pressures almost never occurs. So: where the `P0` curve holds a plateau (a two-phase span under `2 BAND`; `HeatCurve.sample` stores a pure stream's as a segment under 1e-3 K wide, not two knots of one temperature), the side curves are sampled over the `P0` curve's own span; and the ramp form holds where all three curves hold a plateau and the target lies in `[T_sat(0.8 P0) - BAND, T_sat(1.2 P0) + BAND]`, P2's parabola elsewhere. A step that starts further from the pressure where saturation meets the target runs on the parabola and moves toward it; the ramp engages once a step starts within 20 % of that pressure.

**The plateau is not linear in pressure (owner, 2026-11-23: "it's not linear so you need to consider that in algorithm design"; the main thread's reading, sent to the build thread).** A saturation temperature and a plateau's two ends are not straight or parabolic in pressure over the range one step can move: rig A goes from 122 to 194 kPa inside an interval. So a parabola in `P` through ± 20 % is the wrong surrogate, and the "within 20 %" trigger above is a symptom of it. This replaces those parts of the rule and of the correction above, for a stream with a plateau only:
1. Coordinates. `1/T_sat` is fitted against `ln P` (Clausius-Clapeyron: nearly straight), a quadratic through three samples, evaluated at the evaluation's pressure; the solver's pressure variable is `ln P` already. The plateau's liquid-end and vapour-end enthalpies are each a quadratic in `ln P` through the same samples, in place of the two ends at `P0`: the latent heat falls with pressure.
2. Span. The three samples stand at `P0 / PLATEAU_SPAN`, `P0` and `P0 * PLATEAU_SPAN`, `PLATEAU_SPAN` = 2, clamped into the numerical box. Where a side sample has no plateau or fails, the fallback of (b) holds. A stream without a plateau keeps P2's parabola and `CURVE_SPAN`.
3. Trigger. The ramp form holds where the three curves hold a plateau and the target lies in `[T_sat(P0 / 2) - BAND, T_sat(2 P0) + BAND]`. Rig A from 122 kPa engages in its first step; the test asserts it.
4. The fit is measured before it is relied on (print first): the test samples the plateau at `P0 / sqrt 2`, `P0 * sqrt 2` and the span's ends and prints the fit's error in `T_sat` and in each end enthalpy. Above `BAND / 5` = 0.05 K anywhere in the span the thread stops and reports; the fix is then more samples, not a wider band.
5. The row stays steep and kinked. If the Newton needs more than its line search to land on the ramp, the thread reports what it does and adds nothing.

Not verified by the main thread: the fit's error over the octave for steam and for a narrow-boiling mixture. The build's printed numbers decide it.

**Read before building (stop and report if one does not hold).**
1. How `HeatCurve` stores a plateau (two knots of one temperature?) and what `lowestEnthalpyAt` and `enthalpyAt` return on it; whether a narrow-boiling mixture gives a near-plateau that needs the same care (if its two-phase span is under `2 BAND`, treat it as a plateau).
2. The clamp's two kinks (`0` and `most`) and the ramp's two: how the solver treats a piecewise row (`PhaseLayout.Wall`, decision A423). A side that stands on one branch through a step is smooth; say what you do at a branch change.
3. The ramp is steep: about `h_fg / (2 BAND) * dT_sat/dP`, some 900 J/kg per Pa for steam near 190 kPa. Check the row's scaling before the first run.
4. Certificates: a steady controlled cooler keeps its certificate; the read-back air share must repeat to the bit or inside the deadband the plan uses.

**Tests (print first).** In the scratch class's rigs, now as a test class beside the air cooler's tests:
- Rig A (the 5 cm stub, steam, the pressure following the condensing): the outlet's saturation temperature ends each interval within `BAND` of the target, a part condensed, no flip between intervals (the air share and the heat repeat to 1 %), before and after the sink's change.
- Rig B (the pressure held): as today within one interval, and no worse than step 0's numbers at the end of the interval of the change.
- Water, flow +20 % and inlet +10 K off the bound: within 0.05 K at the end of the interval of the change (step 0: 0.09 K and 1.01 K).
- A fired coil boiling water whose pressure follows its boiling (the stream on through a restriction, so more vapour raises the pressure): the outlet's saturation temperature ends each interval within `BAND` of the set point, a part boiled, no flip between intervals. Print first what the committed law does on the same rig. `SteamHeaterCoilTest` and `FiredCoilOutletTest` pass unchanged or their moves are reported.
- At full fans: the cooling equals the law's at `most`, the read-back share is `most` with `HIGHEST`.
- The booked heat is the row's; the island's energy closes.
- Existing air cooler tests pass unchanged; any that moves is reported with old and new value.

**Runs.** The new class and the air cooler's existing classes first. Then `node tools/merge-lane/affected.mjs select --since HEAD`, every class once per task, `test` in batches of at most 75; `--max-workers=4`; `--tests` literal and directly after the task name.

**Done.** One commit on the thread's own branch with the code, the tests and the code guide; the selected classes pass or each failure is reported as a moved transient, a moved steady value (old and new) or a defect of the rule. The main thread reviews the branch and asks the owner before merging it.

**Not in this build.** The fitted exchanger bypass (two real valves). A kettle's tubes on their own bypass (not measured). The three `equipmentGates` failures of the branch.

**Owner decision E4.** The band of the ramp, 0.25 K: the physics does not force it. Smaller is closer to the target on a plateau and steeper for the solver; at 0.05 K the ramp is five times steeper. Recommended: 0.25 K, and the build reports what rig A does at it.

## 10. The exchanger's fitted bypass (owner, 2026-11-24: "you still have heat exchanger bypass to deal with")

Section 9 leaves the fitted bypass out. The owner's instruction of 2026-11-24 ("finish the job and get this worktree merged without my intervention") puts it in the batch; decisions here are the main thread's.

**What is there (read, `PassiveStepSolver.couple` lines 1604 to 1731, `ExchangerRelay.passageShare`, `ExchangerTrim`, `heat-units.md`).** A fitted station has two metered control valves, one on the leg through the exchanger (`exchangerValve`) and one on the bypass leg (`valve`), with the feed and product taps outside the split and the mixer. Once per slice, before the solve, `couple` forecasts the share of the feed that must cross the exchanger (`pairedPassageShare`: a fixed point between the wall profile and the controller's root, on the feed at the split as the slice starts, the partner as read, the target converted at the mixer's pressure) and writes two mass flow targets: `passage = share * total` on the exchanger's valve and `total - passage` on the bypass valve, `total` the feed flow as the slice starts. A target within `VALVE_DEADBAND` (0.1 %) of the valve's stands. The side's own wall and heat are planned on the passage flow of the slice's start. The existing test (`ExchangerCouplingTest.pairedValvesSplitRealFlowAndHoldTheMixedOutletOnBothCircuits`) holds the mixer within 0.35 K after 250 ticks.

**Expected.** The mixed product stands at its target while the exchanger has the duty and neither valve is at its stop, through a change of the feed's flow or temperature or of the other side; the station does not set the flow through it.

**Candidates for a miss (read, none measured).**
1. Two absolute flow targets that sum to the feed of the slice's start make the station a flow controller for the slice: a feed that should rise meets two valves regulating to the old total. Whether the feed can rise at all after a trim basis exists is not known.
2. The valves move to the forecast share, but the slice's wall is planned on the old passage flow, so the forecast and the step disagree in the slice of a change.
3. One slice of lag on the side's own inlet, and the other side read as of its last commit.

**Step 0: measure (a scratch class, nothing committed).** On the paired rig of `ExchangerCouplingTest` (`lined(true, OFF, TUBE_PAIRED)`, `pairedTrim`), water on both sides, OUTLET_TEMPERATURE at the mixer 2 K under its manual 0.75 value, settled:
- steady, 24 slices: the mixer's miss, the share, both valves' targets and flows, the limit; is there a cycle;
- the feed's source pressure +20 % and -20 %: does the feed flow follow, in how many slices; the miss per slice;
- the side's own inlet +10 K; the other side's inlet +10 K; the other side's flow -20 %;
- the same first change on a DUTY target;
- a target the exchanger cannot reach: the limit, and whether the valves stand at the stop without a cycle.
Per case: the miss at the end of each slice until it is under 0.05 K, the worst step inside the slice of the change, how long it lasts, whether a valve is at a stop. The form of section 9 (the split solved in the step, the valves holding a share of whatever the feed is) is planned only after these numbers.

**Step 0 measured (2026-11-24, the build thread's scratch class `ScratchBypassStep0Test` on the paired rig, water both sides, 5 s slices; raw output in its worktree's `tmp/exchanger-bypass-step0/`, read by the main thread).**

| Case | Miss at the mixer, worst | Slices over 0.05 K | Feed, before to after | What the valves did |
|---|---|---|---|---|
| Steady, 24 slices | +0.006 K | 0 | 13.670 | no cycle |
| Feed source pressure +20 % | +0.006 K | 0 | 13.670 to 13.670 | nothing: the feed did not rise |
| Feed source pressure -20 % | +1.32 K | 13 | 13.670 to 9.429 | the exchanger's valve fully open, the share fixed from slice 1 |
| Own inlet +10 K | -1.20 K | 18 | 13.670 | the share moved for 3 slices, then stood while the miss decayed |
| Other side's inlet +10 K | +2.66 K | 12 | 13.670 | one move at slice 2, then stood |
| Other side's flow -20 % | -0.47 K | 8 | 13.670 | one move at slice 2, then stood |
| DUTY, feed source +20 % | 0.004 % | 0 | 13.670 to 13.670 | nothing: the feed did not rise |
| Target 10 K out of reach | -9.99 K | all | 13.670 | bypass shut, no cycle; the side's limit reads NONE |

What the numbers say:
1. **The station pins the feed (measured).** With the source 20 % higher the feed stays at 13.66977 kg/s to the last digit: two valves regulating to flows that sum to the old feed leave no path for more. Candidate 1 holds. A real bypass station sets the split, not the flow.
2. **The forecast and the step disagree for 8 to 18 slices (measured), and the valves do not move in that time.** The share stands to five digits while the miss decays from 1 to 2.7 K. So the forecast believes the target is met. In the own-inlet case the exchanger's heat at a fixed passage flow and a fixed outlet falls from 2.40 to 2.02 MW over 18 slices, which is the passage's inlet rising from about 293 to 303 K over that time (the main thread's arithmetic from the printed heat, flow and outlet; candidate: the mixing buffers of the fittings between the split and the body, sized for the velocity limit, not for the flow). The forecast reads the split tee's state and takes the legs as instant.
3. **At a stop the status says nothing (measured):** the limit reads NONE with the bypass shut and the target 10 K away.

**The form (the main thread's decision, 2026-11-24).** The target is a property of the mixed stream at the mixer, and mixing is exact arithmetic on what arrives there. So the split is taken from the two streams as they arrive at the mixer, not from a forecast of the exchanger:

`s = clamp((h_wanted - h_b) / (h_p - h_b), 0, 1)`, the share of the mixer's inflow that comes through the exchanger,
- `h_p`, `h_b`: the specific enthalpies arriving at the mixer from the passage leg and from the bypass leg (the donor end of each leg's last connection);
- `h_wanted = h_target + (m_J / (F dt)) (h_target - h_J)`, bounded between `h_b` and `h_p`: the mixed inflow that brings the mixer's own buffer (`m_J`, at `h_J`) to the target by the end of the slice, P2's second part; `F` the mixer's inflow, `dt` the slice;
- `h_target`: for OUTLET_TEMPERATURE the target's enthalpy on the feed's curve at the mixer's pressure, as `pairedPassageShare` converts it today (section 9's ramp where the curve holds a plateau); for DUTY `h_b + Q / F`;
- `h_p` within 1 J/kg of `h_b` (no heat, no flow, a stopped partner): the share stands.

The valves: one leg regulates to its part of the feed as the slice starts (`s F` or `(1 - s) F`), the other stands fully open, so the feed follows the line's hydraulics. The bypass leg regulates first; a regulating leg that ended a slice saturated (open, under its target) hands the regulation to the other leg. A target of zero shuts its valve exactly, as today.

What this removes: the forecast (`pairedPassageShare`, `ExchangerRelay.passageShare`, their curves and the wall fixed point) and the upstream-station exception (`total = max(feed, target)`, line 1689), which only existed because the pair pinned the feed. The side's limit is set at a stop, so the status line shows it.

Expected after the build (stage 1, planned per slice): the feed follows its source within the slice; the miss at the end of a slice is what the arriving streams moved inside that slice, at most about 0.25 K for the +10 K inlet case (10 K over about 15 slices, weighted by the bypass share 0.37) and falling; no slice with the valves standing still on a miss. Stage 2 (the same expression evaluated inside the step, as section 9 does for the air cooler) is decided from stage 1's numbers: it is built if any case stays over 0.05 K at the end of the slice after the change.

**Verify before building (print first, on the step 0 rig, no production change).** For the own-inlet case and the other side's inlet case, per slice: the temperatures at the split, at the body's inlet, at the body's outlet, of each leg where it meets the mixer, and at the mixer; the buffer mass of every fitting on both legs; and the share the formula above gives on those arriving values, beside the share the valves had. The formula's share, used in place of the planned one, must put the mixed inflow on the wanted enthalpy to rounding (it is arithmetic), and the legs' lag must be where the buffers are. If the arriving streams do not explain the miss, stop and report.

**Steps (stage 1).**
1. `PassiveStepSolver.couple`: for a physical bypass with both taps, the share from the mixer's arriving streams (a small static function beside `ExchangerRelay.plan`, unit-tested on numbers); the regulating leg's target and the open leg; the hand-over rule; the limit. The unpaired fitted bypass (one valve) takes the same share on its one valve. The assembly's older bypass operation (`bypassed`, no physical record) is not touched.
2. Remove the forecast and the upstream exception with their tests' pins; `aSlicePlanCountsTheHeatCurvesItAsksForAndSamples` moves (fewer curves): old and new counts in the report.
3. Tests, beside `ExchangerCouplingTest`: the eight cases above as asserts on the new numbers (the feed follows a +20 % source within 2 slices; no slice over 0.3 K at its end after the first; steady within 0.01 K; the stop reported as a limit; manual shares 1, 0 and 0.75 still hold to 0.01; the ledger closes); the existing paired tests pass or each moved pin is listed.
4. Words: `heat-units.md` ("Exchanger Thermal trim", "Operation"), `heat-exchangers.md`, `fluid-laws.md`.

**Corrected before the build (the build thread's verification, 2026-11-24; `tmp/exchanger-bypass-verify/REPORT.md` in its worktree).** Measured on the rig: every node of the cold island holds 998 kg; the body's inlet reaches the split's new temperature only after about 15 slices (two 1 t nodes of about 100 s each), which is the tail of the own-inlet case, so the fittings-buffer candidate holds; in the other-inlet case the tail is the merge region (residence times of 73 to 127 s). Two things in the form above do not fit:
- The legs meet before the mixer on the rig (a cross connection carries 3.65 of the 9.66 kg/s passage flow into the bypass end), so the share of what arrives at the mixer (0.440) is not the share the valves carry (0.707).
- The buffer term's gain, `m_J / (F dt)`, is 14.6 on a 1 t fitting and drives the share to a stop for several slices.

The form as built (the main thread's decision, the thread's option A): the valves set the two leg flows and the region between them and the product tap adds no heat, so `F h_mix = q_p h_p + q_b h_b` for any layout, with `h_p` the body's outlet and `h_b` the bypass valve's outflow. So `s = clamp((h_target - h_b) / (h_p - h_b), 0, 1)` on those two, and no buffer term: the merge region's inflow stands on the target and the mixer follows with the region's own residence time, which is the fittings' holdup and not the controller's. Expected in stage 1: the legs' mix misses the target by what the two leg streams move inside one slice, about 0.2 K while a 10 K inlet change ramps through the legs, then nothing; the mixer follows that smoothed. Asserts: the legs' mix within 0.3 K and the mixer within 0.5 K at every slice end after a change; no slice with the valves standing on a miss over 0.05 K.

**Stage 1 measured (2026-11-24, built, not committed; `tmp/exchanger-bypass-verify/STAGE1.md` in the thread's worktree).** What holds: the feed follows its source (+25 % in the slice of a +20 % source change, against none before); steady within 0.005 K with a fixed share over 24 slices; out of reach: share 1, the bypass shut, the limit HIGHEST, no cycle; no hand-over, no cycle. What does not: the legs' mix at the end of the slice after a change is 0.2 to 7.2 K off (feed +20 %: 1.78 K; feed -20 %: 1.43 K; own inlet: 0.22 then 1.10 K; other inlet: 7.23 K in the slice the change arrives; other flow: 1.39 K), under 0.05 K only by slice 8 to 10. Cause (measured): the share uses the leg streams of the slice's start, and the body's outlet moves inside the slice with its own flow, while the open leg takes every feed change. Every case is over the 0.05 K criterion, so stage 2 is built. Two reads: a station built in game joins its legs only at the mixer (the rig's cross connection is an artefact of plain pipes joining every adjacent face); the rig's fittings are unsized placeholders of 1 m³, 3 to 11 times what a minted fitting holds in game (about 88 kg per unit of time factor on a 0.15 m line).

**Stage 2: the regulating leg's row is the energy balance of the two legs (the main thread's decision, 2026-11-24).** In the step the regulating valve's row "flow = target" is replaced, for a fitted bypass on a target, by what the target means:
- OUTLET_TEMPERATURE: `q_s (h_s - h_T) + Q_s + q_b (h_b - h_T) = 0`. `q_s` the flow through the exchanger side, `h_s` its donor's specific enthalpy, `Q_s` the side's heat in the evaluation (`StepEquations.sideHeat`, against the slice's planned wall), `q_b` the bypass valve's flow, `h_b` its donor's specific enthalpy, `h_T` the target's enthalpy at the mixer's pressure (section 9's function: the parabola, or the ramp on a plateau, sampled at the plan). It is stage 1's share with every term read in the evaluation: no division, and the body's outlet `h_s + Q_s / q_s` follows its own flow inside the Newton.
- DUTY: `Q_s - Q = 0`. The mix is not a duty's target.
- The row is divided by the legs' enthalpy difference of the slice's start, so it reads in kg/s as the valve's own row does.
- The valve's modes stand: where the row asks for more than the fully open valve passes, the valve is open and the row is not held; where it asks for less than nothing, the valve is shut. For those tests the row's flow for the regulating leg at the pass's point (the row solved for that leg's flow, the other terms as they stand) takes the place of the mass target.
- The plan keeps stage 1 as it is built: which leg regulates and the hand-over, the open leg, the share of the slice's start as the regulating valve's mass target (the Newton's start and the fallback), the limit. The row is formed only where that share lies strictly inside 0 to 1 and the legs differ by at least `MIX_AUTHORITY` = 1 kJ/kg at the slice's start (0.24 K of water: a numerical guard on the row's conditioning, not physics); elsewhere the stage 1 target stands for the slice.
- No saved format changes: the link from the valve to its two legs is a table of the step's plan on the solver (as the fired coils' headroom), refilled by `couple`, not a field of the graph.
- After the step the regulating valve's mass target is read back from the booked flow, within `VALVE_DEADBAND` standing, so a steady plant keeps its graph.

Expected: in every step with the regulating valve inside its range the legs' mix is on the target to the solve's tolerance, through a feed step, an inlet step and the other side's change; the mixer follows with the merge region's residence time and the two legs' different holdups. Asserts: the legs' mix within 0.01 K at every slice end where no valve is at a stop and no hand-over happened in the slice; the DUTY heat within 0.01 % likewise; the mixer within 0.5 K on the rig and printed on a variant whose junctions are minted; steady, the stop, manual shares and the ledger as in stage 1; the curve pins as moved.

**Stage 2 as first built, measured, and moved (2026-11-24; `tmp/exchanger-bypass-verify/STAGE2.md` in the thread's worktree, uncommitted).** The row above holds its own streams to 1e-12 kg/s, its Jacobian agrees with a difference of the residual to 6 digits, steady stands within 0.005 K with no cycle, the duty is held exactly, and the 24 steady slices take 40 Newton iterations against 172 on a mass target. But the product is still off: at the mixer the worst miss is 2.02 K (feed +20 %), 1.26 K (feed -20 %; 1.32 K in step 0), 0.27 K (own inlet), 1.86 K (other inlet) and 0.40 K (other flow), for two slices or more. A correction with it: the rig's fittings are sized (88.2 kg on the wide lines, 9.5 to 9.8 kg on the others and at the mixer); the 998 kg read before was the 1 m³ state, so the gain of 14.6 that argued against reading at the mixer was wrong.

The main thread's decision: the outlet row is on the wrong streams. Between the body's outlet and the mixer stand fittings that hold old fluid when the flows change. The row moves to what arrives at the mixer:

`sum over the connections flowing into the mixer of q_i (h_i - h_T) = 0`,

`q_i` each connection's flow and `h_i` its donor's specific enthalpy in the evaluation. No heat law is in the row. It says the mixer's mixed inflow is on the target in every evaluation, whatever lags upstream, and it needs no share written on the valves, so a layout whose legs meet before the mixer is covered too. No buffer term: a mixer whose inflow never leaves the target does not leave it; after a set point change it follows with its own residence time. The DUTY row (`Q_s - Q = 0`) stays. Asserts: the mixer's arriving mix within 0.01 K and the mixer itself within 0.05 K at the end of every slice after a change, where no valve is at a stop and no hand-over happened; the feed at least 15 % up in the slice of a +20 % source change and settled within 1 % by slice 6.
