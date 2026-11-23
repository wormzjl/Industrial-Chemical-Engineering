# Furnace outlet plan: P3 and P2

2026-11-23. Subject: the two remaining causes of the fired heater's outlet temperature leaving its set point (`DRUM_HOLD_REVIEW.md`, "The furnace's outlet temperature on startup diagnosed"). P1 is built (`a543aa8ee`). Nothing of P2 or P3 is built. Statements are measured in runs 50 and 51 of the owner's save or read in the code, as marked.

**Correction, 2026-11-23.** Section 3's premise is wrong as written. It says a re-size books nothing and harms nothing (D46). The first build showed that the buffers hold material the project's closures count: `ColumnTagsTest` closes each compound's moles over the world, buffers included, to 1e-12, and a re-size changed a rig's methane from 0.7508 to 0.3845 mol. Section 3 is rewritten on the form the owner chose on 2026-11-23: the buffer follows its density through its own flows. Section 4 (P2) still needs a light buffer first.

## 1. Summary

- Owner's rule: the furnace is an absolute temperature guardian while it has the design duty.
- After P1 (run 51, measured): the coil fires its full share in every slice. The outlet still moves from 637.0 to 640.0 K around its 638.15 K set point: a spike of 1.1 to 2.9 K in the slice after each feed step, when the outlet pressure stands 30 to 83 kPa above the step's start.
- Two causes remain. The coil aims at its outlet's pressure of the step's start (cause 2). The outlet junction's buffer holds 4 890 kg, a 58 s lag (cause 3).
- P3 makes a junction's buffer follow its density: the difference from what its fixed volume holds passes through its own flows, a bounded share of its inflow per step. P2 aims the coil so that its outlet junction ends each step at the set point, at the step's own pressure and flow. P2 needs P3: with a 4 890 kg buffer no firing between 0 and the duty can move the outlet inside one step.
- Order: P3, replay, then P2, replay. Both are solver changes and move references.

## 2. The physics

- Two-phase crude at fixed enthalpy changes temperature with pressure: 0.025 to 0.035 K per kPa here (measured: 251 to 334 kPa gave 636.8 to 639.8 K on the same contents).
- A junction's row is a backward-Euler mixing buffer: `(m_J/dt + sum q) h_J = (m_J/dt) h_old + sum q_e h_e`. With `m_J` = 4 890 kg and 54 kg passing in a step, the stream moves `h_J` by 1 %.
- A furnace cannot cool. Contents hotter than the set point (a pressure rise on a boxed-in heater, an inlet above the set point) stay hotter until they are displaced.

## 3. P3: a junction's buffer follows its density (owner, 2026-11-23: "Follow the density")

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

## 4. P2: the coil aims at its outlet junction's end state

**Today (read).** `FiredCoil.heat` is `firing * |q| * (curve.enthalpyAt(setTemperature) - inlet - reaction)`. The curve is sampled at the outlet's pressure as the step starts (`PassiveStepSolver.curvePressure`), and the firing share is planned on the flow as the step starts (`FiredCoil.planned`, `PassiveStepSolver.plan`). Both stay fixed inside the step's Newton. So a step whose pressure or flow moves delivers the wrong enthalpy, and the P1 thread measured a step that took 3 673 kW from a 3 500 kW coil.

**The rule.** After a step is solved, each firing coil whose outlet junction's end temperature misses the set point by more than a band is aimed again on that solution and the step is solved once more, as a reopened line is (`be-reopen`). The aim is the delivered enthalpy that puts the junction's end state at the set point, at the solved pressure, flow and composition. The duty and the fuel still cap it, and it never goes below no heat.

**Steps.**
1. `FiredCoil`: a seventh component `aim` (J/kg, `NaN` for none) with `withAim`. `heat` and `planned` read `aim` in place of `curve.enthalpyAt(setTemperature)` where it is finite. The six-argument constructor passes `NaN`, so `FluidCheckpointCodec` is unchanged: an aim is a pass value and is never saved.
2. `PassiveStepSolver`: `coilAims(planned, result, dt)` returns, by connection id, the new aim of each `FiredCoil` whose miss is outside `AIM_BAND` (0.05 K):
   - `j` = the receiving end by the solved flow's sign; skip a flow below 1e-6 kg/s and a receiving node that is not a junction.
   - `miss = T_j,end - setTemperature`. Skip where the coil cannot help: too cold with the firing share below 1, or too hot with no heat taken.
   - `h_target` = the specific enthalpy of the junction's end composition at (set temperature, solved pressure): one TP flash.
   - The junction row is linear in the delivered enthalpy with gain `g = dt * q_coil / (m_J + dt * sum of inflows)`. New aim = the enthalpy delivered in this solve (`inlet + heat / |q|`) plus `(h_target - h_j,end) / g`.
3. `PassiveStepSolver.plan`: an overload that takes the aims. A coil with an aim is planned by `planned` on the solved flow with `withAim`; a coil without one is planned as today, with `aim` cleared. The convection coil's flue follows the planned radiant heat, as today.
4. `PassiveIntervalSolver.run`, after the reopen check and before the filter guard: where `coilAims` is not empty and fewer than `MAX_AIM_PASSES` (3) were made on this step, keep the aims and the solved flows for the next plan, count the attempt as `be-aim` with its own rejection reason, and `continue`. Clear the aims and the count where a step is accepted and where the step size or the elapsed time changes, as `reopened` is cleared. A step's first plan always starts with no aim, so a result never depends on a save or on the step before.
5. After acceptance the accepted graph carries no aim (`withAim(NaN)`), so graphs, certificates and saved images compare as before.
6. Words: `FiredCoil`'s class comment, `PassiveStepSolver.plan`, `code-guide/fluid-step.md` and `fluid-laws.md`.

**Not chosen.** Form (a), the coil's heat as an unknown of the Newton with the row "outlet at the set point" and bounds as an active set: the same end state, with a new unknown, a replaced junction row and two saturation modes in the step equations. Form (b) as first proposed, the pressure alone: it leaves the buffer's own flash, up to 1 K for one slice at low flow.

**Expected numbers.** With P3 in place, the outlet junction ends every accepted step within 0.05 K of the set point while 0 <= heat <= the available duty. One or two extra solves in the slices where the pressure or the flow moved; none at a steady state, where the first plan already meets the band.

**Pitfalls.**
- Without P3 the gain is 0.01 and the aim saturates at once: build P3 first.
- An island with no fired coil must do no extra work: test for a `FiredCoil` once per interval.
- A coil whose two ends are junctions and whose flow reverses: the receiving end is taken from the solved flow, and a reverse stream that arrives at the set point gets no heat.
- `be-aim` attempts count as rejected substeps, as `be-reopen` does. Tests that pin a rejection count on a fired island move; state them.
- The fuel coupling reads `coil.firing()` and the booked heat (`FiredHeaters.booked`); neither changes meaning.
- Do not assert a count you have not seen. Never run with the rule off.

**Tests.**
- New in `science/fluid/network`: a wide-boiling mixture through a fired coil into a junction and a valve to a void. (1) The void's pressure is raised 30 % between two intervals: the outlet junction ends the next interval within 0.05 K of the set point, where its temperature before the aim is printed for the record. (2) The flow doubles inside one interval with the duty just above the new demand: the heat taken is at or below the duty. (3) A steady case: no `be-aim` attempt, and the result equals the one-pass result bit for bit.
- Runs: as P3.

**Done.** As P3, plus: `FiredHeaterFuelTest` passes unchanged.

## 5. What stays after P1, P3 and P2

- The outlet leaves the set point when the duty or the fuel is short, and when its contents are hotter than the set point.
- A pump that runs against a closed feed valve boxes the heater in at about 700 kPa (649 K in run 51). That is the plant's: a minimum-flow line, or stopping the pump with the valve.
- After a world load the heater relights over its first slice (run 51: one slice with no firing).
- Junctions downstream of the outlet (the header, the transfer line) still change temperature with their own pressure. That is the fluid's, not the furnace's.

## 6. Owner decisions

- D1: the form of P2. Recommended: the aim at the outlet junction's end state (section 4). Alternative: form (a). Taken 2026-11-23: the aim at the outlet ("Aim at the outlet").
- D2: P3 is a general rule and moves references in every island whose junctions changed phase. Recommended: build it as a general rule. Alternative: none that keeps the rule general. Taken 2026-11-23: the build of P3 ("reuse that thread"); after the first form failed, the form of section 3 ("Follow the density").
- D4: the share of its inflow a junction may release or keep per step (`BUFFER_SHARE`). Proposed 0.1; the physics does not force it. Taken 2026-11-23: 0.1, with the build ("Start it").
- D5: a fitting minted on gas fills when liquid reaches it, so the pipes before it run up to 1/(1 - share) of a regulating valve's target until it is full (`RegulatingValveHoldTest`: 0.25 to 0.2778 kg/s, about 350 s). Taken 2026-11-23 ("Keep the rule (A)"): the rule stays; the test asserts the valve's own flow at its target and the other pipes inside the share bound.
- D6: a slow line needs hours to reach its target at 10 % of its inflow (measured on `ColumnTagsTest`'s rig: 7.9 kg at 1.5e-4 kg/s, 51 000 s), and the first build refused its island a certificate for all of it. Taken 2026-11-23 ("Add the horizon"): while every off-target junction stands at its limit the island is certified, its horizon cut where a buffer would reach its band or leave its limit. A displacement law (volume in equals volume out, minutes instead of hours, outflows of tens of times the inflow) was offered and not taken.
- D3: the still-tube rule (owner, 2026-11-17) burns the design duty's fuel while nothing flows. P1 made it unnecessary for the set point. Keep or remove.

## 7. Delegation

Each of P3 and P2 is one Opus high sub-thread on this plan, in this checkout, one after the other, each with the owner's approval. The main thread reviews each diff, replays the owner's save with `tmp/drum-hold/probes-furnace.diff`, writes it up and commits.
