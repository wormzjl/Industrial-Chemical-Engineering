# Furnace outlet plan: P3 and P2

2026-11-23. Subject: the two remaining causes of the fired heater's outlet temperature leaving its set point (`DRUM_HOLD_REVIEW.md`, "The furnace's outlet temperature on startup diagnosed"). P1 is built (`a543aa8ee`). Nothing of P2 or P3 is built. Statements are measured in runs 50 and 51 of the owner's save or read in the code, as marked.

**Correction, 2026-11-23.** Section 3's premise is wrong as written. It says a re-size books nothing and harms nothing (D46). The first build showed that the buffers hold material the project's closures count: `ColumnTagsTest` closes each compound's moles over the world, buffers included, to 1e-12, and a re-size changed a rig's methane from 0.7508 to 0.3845 mol. P3 is on hold; section 3 will be rewritten on the form the owner chooses. Section 4 (P2) still needs a light buffer first.

## 1. Summary

- Owner's rule: the furnace is an absolute temperature guardian while it has the design duty.
- After P1 (run 51, measured): the coil fires its full share in every slice. The outlet still moves from 637.0 to 640.0 K around its 638.15 K set point: a spike of 1.1 to 2.9 K in the slice after each feed step, when the outlet pressure stands 30 to 83 kPa above the step's start.
- Two causes remain. The coil aims at its outlet's pressure of the step's start (cause 2). The outlet junction's buffer holds 4 890 kg, a 58 s lag (cause 3).
- P3 makes a junction's buffer follow what it holds. P2 aims the coil so that its outlet junction ends each step at the set point, at the step's own pressure and flow. P2 needs P3: with a 4 890 kg buffer no firing between 0 and the duty can move the outlet inside one step.
- Order: P3, replay, then P2, replay. Both are solver changes and move references.

## 2. The physics

- Two-phase crude at fixed enthalpy changes temperature with pressure: 0.025 to 0.035 K per kPa here (measured: 251 to 334 kPa gave 636.8 to 639.8 K on the same contents).
- A junction's row is a backward-Euler mixing buffer: `(m_J/dt + sum q) h_J = (m_J/dt) h_old + sum q_e h_e`. With `m_J` = 4 890 kg and 54 kg passing in a step, the stream moves `h_J` by 1 %.
- A furnace cannot cool. Contents hotter than the set point (a pressure rise on a boxed-in heater, an inlet above the set point) stay hotter until they are displaced.

## 3. P3: a junction's buffer follows what it holds

**Today (read).** `PassiveNetwork.sizeJunctionHoldups` sizes a junction once: `m_J = holdupTau * max over its plain connections of rho * minimumArea * velocityLimit`, on the state it has at its mint. `ConservativeTransport.pinnedFlows` then holds that mass. The rule's intent is a lag of 1 % of a slice (`PassiveStepSolver.holdupTau`). A junction minted on liquid and now holding a mixture of 14.9 kg/m3 keeps a liquid's mass: 328 m3 of what it holds.

**The rule.** At the entry of an interval's solve, a sized junction whose buffer mass is outside a band of the mass its present state sizes it to is minted again on its present state at that mass. Nothing is booked (owner decision D46: the buffer is the state of its relaxation row, not inventory).

**Steps.**
1. `PassiveNetwork`: a new `resizeJunctionHoldups(graph, model)`. For each junction that is sized (`!unsized`): `target` by the mint's own formula on `node.state()`; `held` = the buffer's mass (the inverse of `mintedJunction`'s scale). Where `held > RESIZE_BAND * target` or `held < target / RESIZE_BAND`, replace its inventory with `mintedJunction(node.state(), target)` and rescale its tags as `withJunctionStates` does. Factor that tag rescale into one private helper used by both. `RESIZE_BAND` = 2. A graph with nothing to re-size is returned as the same object.
2. `PassiveIntervalSolver.solveKept`: call it right after `sizeJunctionHoldups(initial, model)`. Not in `replayStart`, not at a mint, not in `withJunctionStates`: a certified replay keeps the graph it was certified on.
3. Words: `PassiveNetwork.sizeJunctionHoldups` ("a later density only changes the mixing lag" no longer holds), `PassiveStepSolver.HOLDUP_TAU`, `code-guide/fluid-step.md` or the chapter that states the buffer.

**Read before building (not yet checked).**
- Whether any ledger sums a junction's buffer across slices: tags (`TagTransport`, `TagLedger`), solids, deposits. Read so far: `IslandSets.held` and `PhysicalRegistry.apply` skip junctions; `IslandCertificate` reads a junction's mass only as a scale; the step ledger (`StepObservations.checkConservation`) sees the buffer only inside a step.
- Whether `flowKey`, the carried flows and `RetainedSolver` key on the graph object or on its lines: a re-sized graph must keep the carried endpoint.

**Expected numbers.** The heater's outlet junctions: 4 890 kg to about 84 kg, lag 58 s to 1 s at 85 kg/s. In the replay the outlet then follows the delivered stream inside one slice; the spike after a feed step stays until P2.

**Pitfalls.**
- A light buffer under a dense stream is stiff: a 0.011 kg buffer under 21.5 kg/s of water held an island (the note at `withJunctionStates`). The band re-sizes upward at the next interval's entry; inside one interval a buffer can be up to the liquid-to-vapour density ratio too light. Watch the hold gates.
- Every island whose junctions changed phase since their mint moves: transients only, steady states exact. State each moved reference with its old and new value.
- A junction that swings across the band every slice would be minted every slice: the band of 2 on both sides is the hysteresis. If a test shows flapping, report it; do not widen the band silently.

**Tests.**
- New in `science/fluid/network`: a junction minted on liquid, then fed vapour until its state is vapour; after one more interval its buffer mass is within the band of the vapour's target, its state is unchanged by the re-size (same temperature, pressure and composition), and the step ledger still closes. A junction inside the band keeps its buffer and its graph object.
- Runs: `./gradlew --max-workers=4 testClasses`, then the classes `node tools/merge-lane/affected.mjs select --since HEAD` names for `test`, `holdGates`, `columnGates` and `equipmentGates`, in batches of about 75 literal `--tests` arguments.

**Done.** The rule and its test are in the tree, uncommitted; the selected classes pass; the report lists every moved reference.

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
- D2: P3 is a general rule and moves references in every island whose junctions changed phase. Recommended: build it as a general rule. Alternative: none that keeps the rule general. Taken 2026-11-23: the build of P3 as planned ("reuse that thread").
- D3: the still-tube rule (owner, 2026-11-17) burns the design duty's fuel while nothing flows. P1 made it unnecessary for the set point. Keep or remove.

## 7. Delegation

Each of P3 and P2 is one Opus high sub-thread on this plan, in this checkout, one after the other, each with the owner's approval. The main thread reviews each diff, replays the owner's save with `tmp/drum-hold/probes-furnace.diff`, writes it up and commits.
