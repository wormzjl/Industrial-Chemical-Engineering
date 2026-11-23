# Furnace outlet plan: P3 and P2

2026-11-23. Subject: the two remaining causes of the fired heater's outlet temperature leaving its set point (`DRUM_HOLD_REVIEW.md`, "The furnace's outlet temperature on startup diagnosed"). P1 is built (`a543aa8ee`). Nothing of P2 or P3 is built. Statements are measured in runs 50 and 51 of the owner's save or read in the code, as marked.

**Correction, 2026-11-23.** Section 3's premise is wrong as written. It says a re-size books nothing and harms nothing (D46). The first build showed that the buffers hold material the project's closures count: `ColumnTagsTest` closes each compound's moles over the world, buffers included, to 1e-12, and a re-size changed a rig's methane from 0.7508 to 0.3845 mol. Section 3 is rewritten on the form the owner chose on 2026-11-23: the buffer follows its density through its own flows. Section 4 (P2) still needs a light buffer first.

## 1. Summary

- Owner's rule: the furnace is an absolute temperature guardian while it has the design duty.
- After P1 (run 51, measured): the coil fires its full share in every slice. The outlet still moves from 637.0 to 640.0 K around its 638.15 K set point: a spike of 1.1 to 2.9 K in the slice after each feed step, when the outlet pressure stands 30 to 83 kPa above the step's start.
- Two causes remain. The coil aims at its outlet's pressure of the step's start (cause 2). The outlet junction's buffer holds 4 890 kg, a 58 s lag (cause 3).
- P3 (a junction's buffer follows its density) is shelved (owner, 2026-11-23, D10): built, measured and not committed. P2 is the heater's local solve (D8): the coil's target enthalpy is read at the pressure its outlet has in the step, and the coil also takes the heat that puts its outlet fitting's contents on the set point, so the outlet's reading is on the set point within the step whatever its buffer holds.
- Order: P2 alone, then the replay. P2 changes the fired coil's law only; buffers keep their fixed mass.

## 2. The physics

- Two-phase crude at fixed enthalpy changes temperature with pressure: 0.025 to 0.035 K per kPa here (measured: 251 to 334 kPa gave 636.8 to 639.8 K on the same contents).
- A junction's row is a backward-Euler mixing buffer: `(m_J/dt + sum q) h_J = (m_J/dt) h_old + sum q_e h_e`. With `m_J` = 4 890 kg and 54 kg passing in a step, the stream moves `h_J` by 1 %.
- A furnace cannot cool. Contents hotter than the set point (a pressure rise on a boxed-in heater, an inlet above the set point) stay hotter until they are displaced.

## 3. P3: a junction's buffer follows its density (owner, 2026-11-23: "Follow the density")

**Shelved, 2026-11-23 (owner: "Shelve P3", D10).** The rule was built and measured by the sub-thread and is kept, with its tests and its final run, in `tmp/drum-hold/p3-shelved/` (git-ignored). What the builds showed, each a correction to this section: a fitting minted on gas fills for minutes and moves a regulated line's other pipes by 11 % (D5); a slow line needs hours at 10 % of its inflow and its island is solved live meanwhile (D6; the horizon failed on the certificate's budget of 1e-6); a boiling fitting's target moves with its own state and a gain of 1 cycles (D7); a gap closed by a share per step makes the plant depend on the step size, and the hold gate's cadence oracle fails by 2.03 % against 2 % (`ExtremeTopologyIslandTest`). A time-based approach was the next form; its time constant must exceed the fitting's residence time times the elasticity of its density to its flow, which has no bound where boiling begins. The text below is the plan as it stood.

**Today (read).** `PassiveNetwork.sizeJunctionHoldups` sizes a junction once: `m_J = holdupTau * max over its plain connections of rho * minimumArea * velocityLimit`, on the state it has at its mint. That is a fitting of fixed volume `V = holdupTau * minimumArea * velocityLimit` filled at the mint's density. `ConservativeTransport.pinnedFlows` then holds that mass for good. A junction minted on liquid and now holding a mixture of 14.9 kg/m3 keeps the liquid's mass: 328 m3 of what it holds.

**The first form, not kept.** Minting the buffer again at a new mass with nothing booked creates and destroys stream material (`DRUM_HOLD_REVIEW.md`, "P3's first form"). It is saved in `tmp/drum-hold/p3-first-form.diff` and is reverted before this build.

**The rule.** A junction's target mass is what its fixed volume holds at its present density: the mint's formula on its present state. Where the buffer holds more, the junction passes on more than it receives; where it holds less, it keeps part of what it receives. The difference is a share of its inflow, bounded, planned at the step's start and solved in the step's own flows. Nothing is created, destroyed or booked outside the flows.

**The mechanism that exists (read).** An emptying vessel stands as a junction whose continuity row carries its drain: `StepEquations` sets `netMass[node] = net + emptyings[node].drain()`. `ConservativeTransport.pinnedFlows` books that drain onto the node's outflows (`outflow = In' + drain`), and `reconstruct0` forms every node's end mass, components and solids from the booked flows (`endMass[donor] -= dt * rate`, `endMass[receiver] += dt * delivered`). The mixing rows are written on the inflow, `(m_old/dt + In) w = (m_old/dt) w_old + sum q_in w_in`, so they do not change.

**Steps.**
1. Revert the first form: `git apply -R tmp/drum-hold/p3-first-form.diff`, and remove `JunctionBufferResizeTest.java`.
2. `PassiveNetwork`: `bufferTarget(graph, node, model)`, the mint's formula on the node's present state (factor it out of `sizeJunctionHoldups`, which keeps its behaviour), and `bufferMass(node)`, the inverse of `mintedJunction`'s scale.
3. `PassiveStepSolver`: a per-node array `bufferShares` beside `emptyings`, planned once per step from the step's start graph and its start flows (the flows `plan` reads): for a sized junction with inflow `In_start > 0`, `share = clamp((held - target) / (dt * In_start), -BUFFER_SHARE, BUFFER_SHARE)`, and 0 where `|held - target| <= BUFFER_BAND * target`, where the junction has no inflow or no outflow in the start flows, where the start flows are unknown, and for an emptying vessel's node. A positive share is cut so that the planned release, `share * dt * In_start`, is at most half of `held`. `BUFFER_SHARE` = 0.1, `BUFFER_BAND` = 0.01.
4. `StepEquations`, the continuity row: `netMass[node] = net + share * incomingMass` (beside the emptying drain, which stays).
5. `ConservativeTransport.pinnedFlows`: the junction's `outflow` is `(fromJunctions + fromOthers) * (1 + share)` plus the terms it has now. The shares reach it the way `emptying` does.
6. Certificates: an island with a junction whose buffer is outside `BUFFER_BAND` of its target is not certified, so a release is never replayed past its target. Find where a certificate is refused (`IslandCertificate`, `CertificatePolicy`) and add the one condition; `IslandCertificate.Summary` gives a junction's mass no horizon today.
7. Words: `PassiveNetwork.sizeJunctionHoldups`, `PassiveStepSolver.HOLDUP_TAU`, `ConservativeTransport.pinnedFlows`, the code guide chapters that state the buffer and the pin, their line counts.

**Read before building; stop and report if one fails.**
- The Jacobian of the continuity row: the share multiplies the incoming mass flow, which the row already depends on. Check that the row's derivatives are taken from the residual (tangents or coloured differences) and not written by hand for a net flow alone.
- Tags: `TagTransport` must move a junction's tags by the booked flows when its mass changes, as it does for a vessel. `ColumnTagsTest`'s tag and mole closures over the world are the judge; they must pass unchanged.
- Energy: the junction's energy field is in enthalpy form (`m_J h`). Check that the reconstruction's end energy follows the end mass, with the step ledger (`StepObservations.checkConservation`) closing.
- The rest test: a junction off its target with no flow keeps its buffer; nothing to change. Confirm it.

**Numbers.**
- The owner's heater: three outlet junctions hold about 14.4 t over their volume. At a share of 0.1 each passes 10 % more than it receives; the three in a row pass about 33 % more at the port's end. The feed valve holds the column's feed, so the pump delivers about 40 kg/s less at first and the stock is gone in about 4 to 9 minutes of full flow. Computed, not measured.
- The share is not forced by the physics. At 0.5 the stock is gone in about 1 to 2 minutes and the pump delivers up to two thirds less meanwhile.
- The share is planned on the start flow, so a flow that grows inside a step releases more than planned, in the ratio of the flows. The planned release is therefore also bounded by half of `held` (step 3), and the next step corrects what is left.

**Pitfalls.**
- Steady states must not move: at a steady state the buffer is at its target and the share is 0. A steady value that moves is a defect; report it.
- Transients move in every island whose junctions were minted at another density. State each moved reference with old and new value. The two values the first form moved without a traced cause (`T3_HEAT700_PER_KG`, the wall's pH in `ColumnTagsTest`) are to be read again: say for each whether it moves and by how much.
- No band re-mint, no chain: the share is continuous in the mass, and the 1 % band only lets an island settle.
- A junction with inflow and no outflow in the solved flows takes `pinnedFlows`' other branch; leave that branch as it is.
- Do not assert a count or a value you have not seen. Never run with the rule off.

**Tests.**
- New in `science/fluid/network`: (1) a junction minted on liquid and then fed vapour at a steady flow: its mass falls toward the vapour's target by at most the share each step, the step ledger closes in every step, and the moles summed over every node and boundary close to 1e-12 across the whole run; (2) the reverse, a junction minted on gas that liquid reaches: it keeps part of its inflow until it holds the liquid's target, same closures; (3) a steady case: the share is 0 and the result equals the result without the rule, bit for bit.
- Existing: `ColumnTagsTest`, `SteamTurbineConnectionTest` and `RegulatingValveHoldTest` pass with no test edited.
- Runs: `./gradlew --max-workers=4 testClasses`, then the classes `node tools/merge-lane/affected.mjs select --since HEAD` names for `test`, `holdGates`, `columnGates`, `equipmentGates` and `fluidSolverRegression`, in batches of about 75 literal `--tests` arguments, each batch's counts saved before the next.

**Done.** The rule, its tests and the words are in the tree, uncommitted; the selected classes pass, or each failure is reported as a moved transient with old and new value; no steady value moved; no hold gate newly holds.

## 4. P2: the heater's local solve, cached along pressure (owner, 2026-11-23: "yes")

Replaces the aim-and-solve-again form this section held before (two or three solves of the whole island per moved step, an aim carried between passes). The owner's picture: the inlet state, the outlet pressure, the set temperature and a duty cap settle the coil; nothing else is needed in between.

**Today (read).** `StepEquations.sideHeat` gives a coil's heat as `pipe.heat().heat(curve, h_in, flow)`, and `FiredCoil.heat` is `firing * |q| * (curve.enthalpyAt(setTemperature) - h_in - reaction)`. The curve is the donor stream's, sampled before the Newton at the pressure the outlet junction has as the step starts (`PassiveStepSolver.sideCurve`, `curvePressure`). So the stream is delivered at `h_set(P_start)` whatever pressure the step ends at. The residual, the block Jacobian and the booking all read `sideHeat`.

**The physics.** The coil's target is the enthalpy at which the stream stands at the set temperature at the pressure it leaves at. That pressure is an unknown of the step. On flashing crude the outlet temperature moves 0.025 to 0.035 K per kPa at a fixed enthalpy (measured, run 50), and a feed step moves the outlet pressure 30 to 83 kPa within the step: 1.1 to 2.9 K (measured, run 51).

**The rule (P2a).** The coil's target enthalpy is a parabola in the outlet pressure, sampled with the curve at three pressures: `h_set(P) = h0 + b (P - P0) + c (P - P0)^2`, through `P0` (the curve's pressure) and `P0 (1 ± CURVE_SPAN)`, `CURVE_SPAN` = 0.2, at the set temperature and the stream's composition. The row reads it at the receiving node's pressure in the iterate, so the delivered enthalpy is right at the step's end pressure. One solve, no aim, no extra pass. (A straight line was planned first; check 1 below ruled it out.)

**Steps.**
1. `PassiveStepSolver.SideCurve`: two fields `setSlope` and `setCurvature` (J/kg per Pa and per Pa², 0 for every law but a `FiredCoil`). Where `sideCurve` samples a fired coil's curve it takes the set enthalpy again at `P0 (1 - CURVE_SPAN)` and `P0 (1 + CURVE_SPAN)` by a second and third `HeatCurve.sample` over `setTemperature ± 2 K` on the same amounts, films and particles (the probe of run 52 did exactly this), and fits `b = (h+ - h-) / (2 d)`, `c = (h+ - 2 h0 + h-) / (2 d^2)`, `d = CURVE_SPAN P0`. A kept curve keeps both (`keeps` is unchanged). A sample that fails or a pressure outside the numerical box gives 0 and 0 for that curve: the rule before P2.
2. `HeatLaw`: a default method `heat(curve, inlet, massFlow, slope, curvature, pressureMove)` that returns `heat(curve, inlet, massFlow)`. `FiredCoil` overrides it with `h_set = curve.enthalpyAt(setTemperature) + slope * pressureMove + curvature * pressureMove^2` in place of `curve.enthalpyAt(setTemperature)`. The three-argument `heat` stays as it is.
3. `StepEquations.sideHeat(edge, specificEnthalpy, flow)`: for a `FiredCoil` pass `passSlopes[edge][end]`, `passCurvatures[edge][end]` and `P_receiver - P0`, the receiver's pressure read from the iterate the residual is evaluating (the same value `edgeRows` reads for that node). `passSlopes` and `passPressures` are filled where `passCurves` is (`sample`). `bookedHeat` goes through the same function with the solved pressure, so the booking equals the row.
4. The outlet's own reading (`PassiveStepSolver` lines 1420 to 1422, `out = h_in + heat / |flow|`, `curve.temperatureAt(out)`): give it the same slope, curvature and pressure, so a page that reads the coil's outlet does not show the start pressure's temperature.
5. Words: `FiredCoil`'s class comment (h_set is read at the outlet's pressure in the step), `curvePressure`'s comment, `code-guide/fluid-step.md`, `fluid-laws.md`, `heat-units.md`.

**Read before building (stop and report if one does not hold).**
1. Straightness, on the owner's crude: **done, run 52 (main thread, measured).** Five samples of the radiant coils' curves, each with the set enthalpy at `P0`, `1.05 P0`, `P0 ± 50 kPa` and `P0 ± 100 kPa`. At `P0` = 262 kPa (`h0` 637 561 J/kg, 3 404 J/kg per K): the straight line from the 5 % point misses by 0.07 K at +50 kPa, 0.15 K at -50 kPa, 0.32 K at +100 kPa and 0.61 K at -100 kPa, so the line fails the 0.05 K criterion beyond about ± 40 kPa. A parabola through `P0` and `P0 ± 50 kPa` misses by 0.05 K at +100 kPa and 0.08 K at -100 kPa, and by 0.03 to 0.04 K at ± 83 kPa, the largest move measured. The other three samples near 266 kPa agree to the digit; at 683 kPa (the boxed-in heater) the curve is flatter (the line misses by 0.07 K at +100 kPa). So the rule is the parabola.
2. The block Jacobian differentiates the receiver's energy row by the receiver's own pressure already (the junction's state depends on it), so the new term needs no new sparsity entry. If `buildSparsity` has no such entry for a heat side's receiver, add it there and say so.
3. `sideHeat` is called with the iterate in reach: if the residual passes only flows and enthalpies to it, thread the node pressures through `nodeAccumulate`, where `sideHeat` is called for the receiver (line 1331).
4. A rate solve (`rateOnly`) reads the same function; its pressures are the iterate's too.

**Expected numbers.**
- The delivered enthalpy is right at the end pressure to the parabola's error (check 1: 0.05 K over the measured moves).
- The outlet junction ends each step on the set point to the parabola's error while the bound and the duty allow it. After an 83 kPa move on the 4 890 kg buffer the save holds, the fitting needs about 2.5 K of its contents in one 5 s step, about 7 MW for that step (computed, not measured; compare with the coil's heat in run 52).
- A steady state: `h_J,start` equals `h_set(P)` to rounding, so the term is of rounding size and results are as before to rounding, not bit for bit. A test that pins a fired island to the last digit moves in that digit; state it.

**The rule, second part (P2b; owner, 2026-11-23, with "Shelve P3").** The coil also takes the heat that puts its outlet fitting's contents on the set point: `fit = (m_J / dt) (h_set(P) - h_J,start)`, `m_J` and `h_J,start` the receiving junction's buffer mass and specific enthalpy as the step starts. The junction's row is `(m_J/dt + q) h_end = (m_J/dt) h_J,start + q h_delivered`, so with `q h_delivered = q h_set(P) + fit` it ends at `h_set(P)` exactly: one step, no gain to tune, and the row is in the same Newton as the pressure. The heat is `firing * max(0, |q| rise(P) + clamp(fit, -|q| rise(P), |q| rise(P)))`, `rise(P) = h_set(P) - h_in - reaction`.

- The bound `|fit| <= |q| rise` is an assumption the physics does not force (owner to veto): a stream is given at most twice its own rise, and never less than none. Without it a trickle through a cold fitting would be delivered at an enthalpy far beyond any tube. At the measured operating point the need is about a quarter of the bound (see the numbers).
- Several inflows (found by the P2 thread from `StepEquations.junctionInflow`, 2026-11-23; the form above assumed the coil is the fitting's only inflow): the row is `(m_J/dt + In) h_end = ...` with `In` all the incoming mass, so each coil takes its share, `fit_k = (|q_k| / In) (m_J / dt) (h_set,k(P) - h_J,start)`. One inflow gives the form above exactly. Two coils into one fitting, each with the whole `fit`, would flip the miss's sign every step without decay, three or more would grow to the bound; an unheated inflow leaves the fitting between its start and the set point. The bound stays per coil, `|fit_k| <= |q_k| rise_k`.
- Nothing at a still coil, in a rate solve, at a receiver that is not a junction, and at an unsized junction: `fit` is 0 there.
- The duty (found by the P2 thread on its rig, 2026-11-23: the fit's pressure term is read in the step, `d(heat)/dP = (q + m_J/dt) b`, so with the share planned on the sum a moved step took 1.008 to 1.013 of the duty on the rig and could take up to twice the stream's heat past it): the fit is bounded above by the headroom planned at the start, `headroom = max(0, available - |q0| rise0)`, so `fit` lies in `[-|q| rise, min(|q| rise, headroom)]`. `FiredCoil.planned` stays on the stream alone, as before P2. The heat is then at most the duty plus the stream's own change inside the step, as before P2. A duty-limited coil has no headroom: its fit can only take heat away.
- The junction's contents and the stream can differ in composition (a crude switch): `h_set` is the stream's, so the junction then ends near the set point, not on it, for as long as its buffer washes out.

**Steps for the second part.**
6. `PassiveNetwork.bufferMass(node, molecularWeights)`: a junction buffer's mass, kg (its moles' and its solids'). `StepEquations.sample` keeps, per heat end whose law is a `FiredCoil` and whose receiver is a sized junction, `m_J / dt` and `h_J,start = inventory.internalEnergy() / m_J` (a junction's energy field is in enthalpy form, `PassiveNetwork.mintedJunction`); 0 and 0 otherwise and in a rate solve.
7. `HeatLaw.heat` (the default of step 2) takes them as two more arguments; `FiredCoil` states the sum and the clamp above.
8. Where the firing share is planned (`PassiveStepSolver.plan`), the headroom is kept as a pass value beside `m_J / dt` and `h_J,start`; `planned` is unchanged.

**Not in P2.** The duty cap inside a step: the firing share is planned on the start flow, so a flow that grows inside the step takes more than the duty for that step (the P1 thread measured 3 673 kW from a 3 500 kW coil). With enough design duty the cap does not bind; it stays as it is.

**Pitfalls.**
- `P0` is the pressure the curve was sampled at, kept in `SideCurve.pressure`, not the receiver's start pressure of a later pass.
- A coil whose flow reverses: the receiver is the end the flow enters, as `curvePressure` takes it; `passSlopes` is per end.
- The convection coil reads the radiant coil's planned heat; it does not change.
- `FiredHeaters.booked` reads the booked heat for the fuel debt (P1): it now reads the corrected heat, which is what the coil took.
- Do not assert a value you have not seen. Never run with the rule off.

**Tests.**
- New in `science/fluid/network`, beside the fired coil's tests: a wide-boiling mixture through a fired coil into a junction and a valve to a void, the buffer at its target. (1) The void's pressure is raised 30 % between two intervals: the stream is delivered within 0.05 K of the set point at the end pressure (print the temperature the three-argument law would have given, for the record), and the junction's reading is inside the buffer's share stated above. (2) A steady case: bit for bit the result before the rule. (3) The booked heat equals the row's heat to rounding, and the island's energy closes.
- The second part: (4) the junction holds ten times what passes in a step and the void's pressure is raised 30 %: the junction ends the same interval within 0.05 K of the set point. (5) A trickle through a fitting 100 K below the set point: the stream is delivered at no more than twice its rise, and the junction approaches the set point one way over the following intervals. (6) The duty just above the stream's demand: the heat is at or below the duty.
- Existing: `FiredHeaterFuelTest`, `FiredHeaterTest` and the heat-side tests pass unchanged; any that moves is reported with old and new value.
- Runs: the new class; then `node tools/merge-lane/affected.mjs select --since HEAD`, each class once, as P3.

**Done.** The rule, its tests and the words in the tree, uncommitted; the selected classes pass or each failure is reported as a moved transient with its numbers. The main thread replays the owner's save and commits.

## 5. What stays after P1 and P2

- A junction's buffer keeps the mass of its mint (P3 shelved): the furnace outlet's composition lags by 58 s on the save's buffer, and every fitting minted on another phase keeps that lag.
- The outlet leaves the set point when the duty or the fuel is short, and when its contents are hotter than the set point.
- A pump that runs against a closed feed valve boxes the heater in at about 700 kPa (649 K in run 51). That is the plant's: a minimum-flow line, or stopping the pump with the valve.
- After a world load the heater relights over its first slice (run 51: one slice with no firing).
- Junctions downstream of the outlet (the header, the transfer line) still change temperature with their own pressure. That is the fluid's, not the furnace's.

## 6. Owner decisions

- D1: the form of P2. Recommended: the aim at the outlet junction's end state (section 4). Alternative: form (a). Taken 2026-11-23: the aim at the outlet ("Aim at the outlet").
- D2: P3 is a general rule and moves references in every island whose junctions changed phase. Recommended: build it as a general rule. Alternative: none that keeps the rule general. Taken 2026-11-23: the build of P3 ("reuse that thread"); after the first form failed, the form of section 3 ("Follow the density").
- D4: the share of its inflow a junction may release or keep per step (`BUFFER_SHARE`). Proposed 0.1; the physics does not force it. Taken 2026-11-23: 0.1, with the build ("Start it").
- D5: a fitting minted on gas fills when liquid reaches it, so the pipes before it run up to 1/(1 - share) of a regulating valve's target until it is full (`RegulatingValveHoldTest`: 0.25 to 0.2778 kg/s, about 350 s). Taken 2026-11-23 ("Keep the rule (A)"): the rule stays; the test asserts the valve's own flow at its target and the other pipes inside the share bound.
- D6: a slow line needs hours to reach its target at 10 % of its inflow (measured on `ColumnTagsTest`'s rig: 7.9 kg at 1.5e-4 kg/s, 51 000 s), and the first build refused its island a certificate for all of it. Taken 2026-11-23 ("Add the horizon"): while every off-target junction stands at its limit the island is certified, its horizon cut where a buffer would reach its band or leave its limit. A displacement law (volume in equals volume out, minutes instead of hours, outflows of tens of times the inflow) was offered and not taken. Amended 2026-11-23 (owner: "your choice"; the main thread chose): the horizon is dropped and the refusal stays. The plan's premise failed: a certificate allows a relative change of 1e-6 over its whole horizon (`inventoryBudget`, at most 1e-3), `drift()` counts a junction's moles, and a buffer at its limit moves 9.3e-5 of its mass per interval on the measured rig, so the island is refused for drift whatever horizon is added. An island whose inventory changes is solved live everywhere else; an exemption for a buffer's mass was the alternative and was not taken.
- D7: a boiling junction's buffer never settled (`SteamHeaterCoilTest`, one probed run: its target moves about 30 % with its own vapour fraction, the share changed sign in each of the last 50 steps, the coil's flow between 0.90 and 1.10 of its inflow). Taken 2026-11-23 ("Damp it"): a buffer closes a quarter of its gap per step (`BUFFER_APPROACH`); the release cut at half the buffer falls away. Alternatives offered: the trial first; the rule off in two-phase junctions.
- D8: P2's form, again. Taken 2026-11-23 ("yes"): the heater's local solve, cached along pressure (section 4), in place of the aim of D1. The other heat controls (an exchanger's bypass, the air cooler, the steam heater) are planned from the step's start too and are later candidates for the same form; none is planned here.
- D9: the other heat controls. Taken 2026-11-23 ("generalize if revised P2 works"): once P2 is built and the replay shows the outlet on its set point inside the stated bound, the same form (the set point read at the step's own end state, sampled with the curve) is planned for an exchanger's bypass control, the air cooler and the steam heater. Not planned yet: each one's control is read first (`HeatControl`, `ExchangerRelay`, `AirCooled`), and what "works" means is the replay's number, stated in the P2 review.
- D10: P3. Taken 2026-11-23 ("Shelve P3"): not committed, kept in `tmp/drum-hold/p3-shelved/`; the furnace's set point is reached by P2 with its second part. Alternative offered: a time-based approach, with the open risk at boiling onset.
- D3: the still-tube rule (owner, 2026-11-17) burns the design duty's fuel while nothing flows. P1 made it unnecessary for the set point. Keep or remove.

## 7. Delegation

Each of P3 and P2 is one Opus high sub-thread on this plan, in this checkout, one after the other, each with the owner's approval. The main thread reviews each diff, replays the owner's save with `tmp/drum-hold/probes-furnace.diff`, writes it up and commits.

P2 goes to a new thread (owner, 2026-11-23: "use a new thread for this when timing is appropriate"): Opus high, section 4 as its brief, in its own worktree, started once P3 is committed and check 1 of section 4 is in.
