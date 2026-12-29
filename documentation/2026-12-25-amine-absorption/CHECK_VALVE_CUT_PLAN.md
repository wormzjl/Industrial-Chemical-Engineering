# The check valve as a cut: facts and a proposal

2026-12-29. Sections 1 to 12 are the proposal, from a hand model. Built and run since: the law as it stands, and what the run showed, are in section 17.

**In short**
- A check valve can end one network and start the next with the units' own machinery: a void, a generator, one account. The registry needs one new way to part a pipe.
- **Neither the plain lag nor the secant is enough.** Each hands the flow down and the pressure up. That fails where the *downstream* side holds the flow, and four of the plant's nine check valves stand so: the three make-up valves' and the hydrogen import's.
- **The proposal: the side that holds its flow the harder hands the flow over, the other hands the pressure over.** Each side's stiffness is read from its own last solve, one more solution on factors it already has. In the hand model all eight steady placements give the right flow downstream by the sixth cycle, within 3 %. No generator stands over the pressure the upstream side could reach.
- It costs 1.25 to 2 cycles of flow standing in every check valve, a small change in the solver, and two placements it does badly: small gas volumes that equalise within a cycle, and four pumps side by side that one line throttles to under half their flow.
- For U-700's join alone the plain lag would do: its waters need four more check valves, each behind a regulating level valve.

**Marks.** *Read*: in the code. *Computed*: by hand or by the hand model from stated values. *Inferred*: follows from what was read, not seen to happen.
**Where.** The plant thread's tree at `4756f6aca`; lines marked † in this branch at `f620e411d`. Paths are under `src/main/java/com/wormzjl/icheme/`; a class name alone is unique there. Sections 6.1, 6.2, 6.4 and 6.5 of `HOLD_CONTAINMENT_PLAN.md` and `STORAGE_CUT_PLAN.md` are taken as known.

## 1. Today

**What it is** *(read)*
| | |
|---|---|
| Item, registration | `PIPELINE_CHECK_VALVE` (`ModItems` 113) on a straight pipe. `PhysicalRegistry.installPipeValve` 254 sets `Cutoff.CHECK` and the facing on the pipe's own registration. It is an attribute of the pipe, not a device, and has the pipe's identity. One accessory a pipe |
| Reversed | with empty hands: `togglePipeCutoff` 387 turns the facing |
| In the compile | the pipe keeps its pressure node (`PhysicalFluidTopology` 844), as a pipe under a safety valve does. Each run that meets it gets a direction mask (`checkRestrictions` 1163, `Pipe.forbiddenDirections`, `PassiveNetwork` 387) |
| In the solve | no device row, no loss of its own: a one-way pipe |
| On a screen | the pipe's page: flow, state, routes. Nothing names the check valve |

**Where they stand** *(read)*
| Place | Count | Upstream, downstream of it |
|---|---|---|
| `MAKE-UP CHECK`, `HydroUnitRig` 472, U-300, U-400, U-500 | 3 | the train's discharge with its spillback's tee; then the **make-up flow valve** |
| Wash pumps P-302, P-404, P-503, P-504, `washed` 800 | 4 | a plunger pump; the tee on the effluent |
| P-403, `HydroResidueRig` 271 | 1 | a centrifugal pump on its boot's level; the sour water header |
| Hydrogen import, `HydrogenRig` 82 | 1 | a supply at 21.5 bar; the header into the **trains' suctions** |
| Column test world, control examples, tutorials | 0 | |

**Tests that place one**: `PipelineFittingTest` (five tests), `PipeLineResizeTest`, `AccessoryInstallGameTests`, `RegistryFirstGameTests`. The make-up's cut-off is `UnitRun.Outage.hydrogen` (40): the supply off for 600 ticks, the loop keeps its gas. `HydroReviewWorld`, `HydroResidueReviewWorld` and `HydroCrackerReviewWorld` use it.

The direction mask also serves a failed heat side, a flare's line and a relief outlet. It stays in the solver.

## 2. The cut by existing machinery

| Part | Serves as it is | New |
|---|---|---|
| `UnitCut`: schedule, `transfers`, `settle`, `grow`, `makeup` | yes *(read)* | |
| `PortAccounts`: grid of 100 ticks, `give`, `melt`, `idle` | yes | |
| `PortPlan`, `PassiveStepSolver.ports` 2569 | yes: target, `at(pressure)`, enthalpy, tags, solids | |
| `LoggedUnitCut` (dated logs, a controller's plans, `room`) | not needed | the pattern is `TowerCut`: sums on the server thread |
| `UnitPorts` | the identities: slot 0 the void, slot 1 the generator of the pipe's own id, so `portOwner` and `portCompounds` find them | no `Kind`: it reads a vessel's ports |
| Worker job | none | |

**Who states the stream at the downstream pressure** *(read)*: the worker. The plan carries moles, enthalpy, solids and tags. `ports` states the generator at that enthalpy and its own pressure (`enthalpyTemperature`), so what flashes on the way down flashes there. Crystals melt into the account, as in every unit's.

**How the registry parts the pipe**
1. `PhysicalFluidTopology.compile`: a pipe with `CHECK` gets no node. Each of its two contacts ends at its port node, at the pipe's own cell. `cutConnection` 599 answers for it with the port valve's law, as for a unit's nozzle.
2. The link must keep the check pipe's own half length and a middle junction. Today's cut branch (809) makes one link of the *neighbour's* half. Beside a unit's nozzle or a second check valve that is a link between two fixed nodes, which never connects.
3. `PhysicalRegistry.divides` 414 says yes for it: an edit beyond it ends there. Its device then belongs to two networks. `islandsOf` allows that for a boundary today.
4. `splitAtFixedBoundaries` (`NetworkReduction` 61) then parts the networks with no change.
5. Some three nodes more a check valve *(computed: one less, two ports, a middle junction each side)*.

**The account** is a saved fact, one `DesalterUnit.Held` a check valve, written only where it is not empty.

## 3. The pressure

### 3.1 What is known at the cycle *(read)*
- **The pressure at each port with its flow.** `PassiveIntervalSolver.Result.endpointHeads` holds the head of the port's valve. Where it regulates, the line stands at the generator's pressure less that head, or at the void's plus it. Wide open, at the port's.
- **The pressure without flow**: the node at the other end of the port's run, less the run's own column.
- **No static head between the ends.** Both stand in one cell.
- **Not in the result: how a side's flow answers to its pressure.** The step solver has it. One more solution on its last factors, for the port's row, gives it (`SparseLuSolver.Factorization.solve` 220). If a later factorisation has taken the storage (`superseded` 215), one Jacobian more.

### 3.2 Why the brief's rule is not enough
Gain = (downstream pressure's answer to flow) × (upstream flow's answer to pressure). The hand model (`tmp/check-valve/cut.mjs`) runs both sides for a cycle of 20 s, gives only what the account holds, and lets the answer to a pressure shown come back two cycles later. In the brief's model it comes back after one.

| *Computed* | Joined, kg/s | Plain lag | Secant | Proposal: given in cycles 2, 3, 4, 6, 11 |
|---|---|---|---|---|
| Level valve, long line, drum | 1.82 | right | right; blocked line not seen | 1.82, 1.59, 1.65, 1.82, 1.82 |
| Plunger pump, reactor line that swings by tens of bar | 0.72 | right | right | 0.72, 0.63, 0.65, 0.72, 0.72 |
| Pump of 12 bar, long line (the brief's) | 6.67 | swings 0 to 20 | 6.74 after 29 cycles | 5.34, 6.67, 6.67, 6.67, 6.67 |
| The engine's centrifugal pump, long line | 5.12 | swings 0 to 13 | none after 29 | 4.12, 5.10, 5.09, 5.11, 5.12 |
| Centrifugal pump, check valve, **flow valve** | 4.00 | swings 0 to 13 | dies out | 4.00 from the first |
| Make-up train on its spillback, **flow valve** | 0.63 | swings, 0 to 3.2 | dies out | 0.63 from the first |
| Import, header into two **suctions** | 1.40 | swings, 0 to 46 | dies out | 0.77, 1.40, 1.40, 1.40, 1.40 |
| Drum to drum by gravity, 3 kPa | 5.00 | swings 0 to 12 | runs away | 5.48, 5.00, 5.00, 5.00, 5.00 |

- **A flow valve behind the check valve** has no gain a secant can find: the pressure jumps between two values as the flow crosses the valve's set. Pump, check valve, control valve is the usual order in a real plant, and three of ours stand so.
- **A generator that must give a set flow has no pressure of its own.** Unbounded, the brief's rule put 146 bar behind a 12 bar pump, and the generator's own limit behind a 10 bar one.

### 3.3 The proposal
At each cycle, from the two sides' last solves:
1. **Each side's local law**: P = E ∓ r q². r from the slope, E the pressure it would stand at without flow. A side whose r q² is over ten times its pressure holds its flow and has no r. A side that stands still shows E itself, on the r it last had.
2. **Where the two laws meet** is the flow and the pressure of the joined line. For turbulent lines and pump curves that is right in one step.
3. **Who hands what over.** The larger r holds its flow the harder.
   - *Upstream larger*: the void shows the pressure, wide open. The generator gives the flow, at up to a tenth over the shown pressure and never over E upstream.
   - *Downstream larger*: the generator stands at the pressure, wide open, and gives what the line draws, up to 0.998 of the account. The void takes that flow, down to a tenth under the pressure.
   - It changes over at 1.5 times, so it does not flutter. Either way the first error shrinks by the smaller of gain and 1/gain.
4. **Six tenths of the way each cycle**, where both sides flow. Side by side, several valves answer at once and would overshoot.
5. **The flow's correction** brings the account back to 1.5 cycles from outside 1.25 to 2, by at most half of the flow.
6. **Shut by itself** where E upstream is not over E downstream. The void shows E downstream, so the next flow starts when the pressure is there. What the account holds goes out at the pressure it came in at.
7. **Over three cycles in the account, the void shuts**: a blocked line.

State: which way it hands over, the two r, the last pressure and flow, the pressure its stock came in at. The player sets nothing.

**The slope from past cycles instead of the solve** needs no change in the solver. It holds while nothing else moves and fails with 1 % of noise in the upstream flow *(computed)*: 49 % off behind a level valve, 100 % behind a plunger pump, for a move of the flow by itself is read as an answer to the pressure. From the solve the worst is 0.6 %.

### 3.4 After a disturbance *(computed)*
| | True after | Given in cycles 1, 2, 3, 5, 8 after it |
|---|---|---|
| Line resistance doubled | 4.85 | 4.71, 4.80, 4.83, 4.85, 4.85 |
| The flow valve from 4 to 2 kg/s | 2.00 | 2.00 at once. Taken from the pump: 4.0, 1.4, 1.2, 1.0, 1.5, then 2.0 |
| The lower drum rises by 2 of 3 kPa | 2.89 | 2.24, 2.65, 2.79, 2.87, 2.89 |
| The line is shut | 0 | 0. Taken two cycles more: 120 kg in the account, then nothing |
| The pump stops | 0 | 5.1, 5.0, then 0: what stood in the valve goes out |

**The start is rough.** The first flow goes against a line that does not flow yet: 13 and then 9 kg/s for 5.1 over the first two cycles, with 362 kg at most in the account for 203 at rest. That is the pump's run-out, not more.

### 3.5 Where it does badly *(computed)*
- **Two gas volumes that equalise within a cycle.** 1 m³ each, 2 and 1 bar: right is 1.50 bar in both. The first pressure half way between the two gives 1.46 and 1.50. With 10 m³: 1.29 and 1.42, 3.2 kg left in the valve. With 100 m³: 1.48 and 1.48. If the valve stood shut and showed the lower pressure, 1 m³ empties into it and 1.16 kg stay there.
- **Pumps side by side**, each behind its own check valve: two settle on every line tried. Four settle where the line lets each pump its rated 5 kg/s and swing for ever where it throttles them to 2. Smaller steps do not cure it. The cure is the answer of every port to every other, from the same factors: one small solve for all check valves of a network. Proposed only if a plant needs it.

## 4. The gain by placement *(computed)*

| Placement | Gain | What the rule does |
|---|---|---|
| Regulating level or flow valve, any line | 0 | flow down; right at once |
| The same, wide open, 46.5 to 1.85 bar, line of 0.21 bar | 0.005 | the same |
| Plunger pump, 0.72 and 1.08 kg/s to 49 and 143.5 bar | 7e-6 | the same |
| Piston, 0.63 kg/s of hydrogen into a loop of 50 to 300 m³ (assumed) at 152 bar | 9e-5 to 2e-5 | the same. A cycle at the make-up's flow moves the closed loop by 3.4 to 0.6 bar |
| P-403, 14.5 m, line of 0.1 bar | 0.4 | flow down |
| P-702's size, 40 m, line of 0.07 bar | 0.1 | flow down |
| The same, line of 3 bar | 4.3 | flow up, pressure down |
| Gravity, two drums, check valve after a sixth of the way | 5 | flow up, pressure down |
| Gas, two volumes of 1 m³ | 10 | flow up, pressure down; section 3.5 |
| Import before the suctions | 540 | flow up, pressure down |
| Make-up check valve before its flow valve | without bound | flow up, pressure down |

The piston's compressor work reads its outlet pressure, so the shown pressure must be right to a per cent even where the flow does not see it.

## 5. The stock in transit

| Line | kg/s | At rest, 1.25 to 2 cycles, kg | At most, 3 cycles, kg |
|---|---|---|---|
| P-302, D-301 | 0.72 | 18 to 29 | 43 |
| P-404, P-503, D-402, D-501 | 1.80 | 45 to 72 | 108 |
| P-504, D-503 | 1.08 | 27 to 43 | 65 |
| Two of U-500's as one | 2.88 | 72 to 115 | 173 |
| Sour water trunk | 6.43 | 161 to 257 | 386 |
| Make-up U-300 / U-400 / U-500 | 0.052 / 0.63 / 0.67 | 1.3 to 2.1 / 16 to 25 / 17 to 27 | 3 / 38 / 40 |

- **`outflow`'s law** (`UnitCut` 258) is right for handing the flow down: the rate is the last credit while the account holds 1.25 to 2 cycles. Handing the flow up needs its mirror: the void takes what the line drew.
- **It cannot be under one cycle** *(read)*: what arrives is booked as the slice ends, and the generator's slice starts at the same tick. The quarter over it covers the valves' deadband at rest, a thousandth of a cycle's flow each cycle: 750 cycles from 1.25 to 2.
- **A line's start**: the first flow reaches the line one cycle late, 5 s of play. A pump behind a shut check valve starts against the downstream pressure without flow, as a real one.

## 6. Held and slow networks

**Held.** A unit waits for a held network while it is retried (N1, `IslandCoordinator.through` 851†). A check valve that waits hands the hold on, which is what it is meant to stop. So it runs past, as the tank: `held(island) || through(…)` (`StorageCut` 117†).
| | |
|---|---|
| Downstream held | its side keeps its last law. The account fills from 2 to 3 cycles, the void shuts. The upstream side stands as behind a blocked line, after one or two cycles |
| It comes back | its slices start at its own older ticks and take what the account holds. Later ones find little until the upstream side has filled it again |
| Upstream held | the generator gives what is there, one to two cycles, then stands. The line behind it runs dry of new flow until the retry passes |
| Why it is safe | one line takes from the account, so a late booking cannot meet another's |

**Slow.** The cycle needs both sides through its tick, so the two are paced alike, as the networks of a unit are. Letting one run ahead of a job that merely runs long would make results hang on when workers finish; the engine rules that out. It is no worse than today: what is one job now becomes several side by side. In the joined world everything is chained by its units already. What changes is the size of the largest job, not the pace of the chain.

## 7. Rest

| | |
|---|---|
| Void wide open | `portPlanned`'s rule for a wide-open inlet serves *(read)* |
| Generator wide open (flow up) | needs the tank's rule: an outlet stands while its valve is wide open and its line takes less than the new rate (`686b3310c`) |
| Generator or void at a set flow | the units' deadband of a thousandth |
| **The shown pressure** | the tank's step of 200 Pa does not serve. It is 40 % of a line that loses 500 Pa, and nothing at 150 bar. Instead the pressure stands while the move would change the side's flow by less than a thousandth, by its own law, and is under 1 % of the pressure |

A loop whose pressure creeps so wakes its wash line once for each 0.5 to 1.4 bar. Two sides at rest solve nothing; the cycle is sums.

## 8. What moves

**The hydrogen network of 136 nodes** *(inferred from the rigs' lines)* falls into two:
1. the header: the adsorbers' product, the three trains with their spillbacks, the import behind its own check valve;
2. the raw gas with the three purges, and through them the lines of all three loops, with U-500's cracking side.

The purges have no check valve, so the loops stay joined through them. One behind each purge's flow valve would part U-300, U-400 and U-500 from each other: three more, all of gain 0. The four wash lines part from the loops at once. The nodes of each part are not known; no log lists them.

**U-700's join**: the wash side is parted by the four check valves that stand, P-403's too. Missing are four, behind the level valves of D-301, D-402, D-501 and D-503.

| Test | What changes |
|---|---|
| `PipelineFittingTest.allSixDirectionsPassForwardAndBlockReverse…` | one graph with masks becomes two networks: rewritten on the world's cycles |
| `….reopeningSolidClosuresCannotOpenTheCheckValve…`, `….checkNodesRetainPressure…` | read the mask on the graph: premise gone. The solver's half goes to a test of the mask itself |
| `….reversingComposesWithPending…`, `….wrenchRemoval…` | stand, plus the account |
| `PipeLineResizeTest`, `AccessoryInstallGameTests`, `RegistryFirstGameTests` | stand *(inferred)* |
| `FluidFactsCompatTest` | one more image |
| The four unit reviews and `ReactionReviewWorld` | other networks and counters. `Outage.hydrogen` must still pass: the loop keeps its gas and gets one or two cycles more. `HydroUnitRig.accounts` 1869 and its balance must count the check valves' stock |
| `CoupledSetsTest`, `MachineMoverTest`, `TwoPhaseMoverTest`, `FixedBoundarySplitTest`, `LevelGroundTest` | stand: the solver's mask and the item stay |

**What a player sees**: a pump's flow reaches the far side 5 s later. A pump that starts runs out for a cycle. A line stopped behind a check valve goes on for one or two cycles. A check valve holds fluid, so its page must say how much. Edits on one side no longer disturb the other.

## 9. Books

| Move | Line's side | Valve's side |
|---|---|---|
| Upstream line to the valve; the valve to the line | the island's `EXCHANGE` record at the port | `settle` from that record: moles, joules, solids, tags |
| Back flow, overdraft | the same | `settle`: minted, logged; 0 in a sound run |
| First fill of a line behind it | `MINT` at each fitting when flow first reaches it, as behind a unit's outlet | none |
| The check pipe's own junction, gone when it becomes a cut | what `LineCarry` books for a fitting no network has | none |
| Reversed | the lines are compiled again | the account stays and goes on the other way |
| Removed, broken | the same | the stock booked as destroyed, as a removed unit's: 18 to 260 kg |
| A pump's work | against the shown pressure, booked upstream | none. At rest both pressures are one; in a change the difference is some work done at the wrong pressure, never a missing joule |

**Formats**: a section `CheckFacts` appended to `FactsSection.ALL`, schema 37; its cycle's state in the topology state, number 63 after the tank's 62. An older save has no account: its check valves start empty and its networks are compiled anew. No fact is lost.

## 10. On the tank's commits

The owner keeps the tank ("Keep the new tank code", ruling of 10:15): it is proved and merged, beside the check valve. So nothing is picked apart. This is built on the merged tank.

| Commit | For the check valve |
|---|---|
| `686b3310c`, rest rules | **Shared.** `IslandCoordinator.portPlanned` lets an outlet stand while its valve is wide open: every check valve whose downstream side sets the flow rests by it. The tank's proof proves it. Not shared: `HEAD_STEP`; `UnitCut.stepped` gets the check valve's own bound as an argument |
| `132932042`, `StorageCut` | **Two patterns.** `through`: past a held network at once. `OFFERED`: a wide-open generator offers 0.998 of what it may give, or its makeup may not stand from cycle to cycle. Section 3.3 must do the same, so a check valve that hands the flow up offers 0.998 of its account |
| `e5cc99bfd`, 16 slots | **Shared identities.** A check valve uses slots 0 and 1 of its pipe's own id |
| `1c0622300`, wiring | **The same places** in `WorldTopologyLedger`, `FluidFacts`, `PhysicalRegistry`, `FluidWorldAuthority`; one more entry in each. State 63 after its 62; facts schema stays 37 |
| `7777e20f5`, tests | `EventPathWorld` runs a second cut beside the desalters: a check valve's goes in the same way. `StorageRig` is the model for a rig |
| `36b792472`, tables and cycles; `64b2e8c6a`, releases; `440b70d78`, `2f3ea7c99` | Nothing: a check valve has no contents to flash, no air, no level and no nozzles |
| `d80571040`, the absorber's five passes | Nothing: column files only. It merges with the tank |

- **What the tank's proof must show first** for this one's sake: that a line rests at a wide-open outlet, and that a held line comes back past cycles that ran on without it.
- **The two side by side** *(inferred)*: a tank ends its lines' networks by itself. A check valve behind a tank's pump is a second end in the same line, with the pump alone between them. Both keep one grid, so no slice is cut unevenly.

## 11. The build

| Step | Files | What |
|---|---|---|
| 1 | `PassiveStepSolver`, `StepEquations`, `SparseNewton`, `PassiveIntervalSolver` | the answer at each port asked for: head and slope; one solution on the last factors; in the result, not saved |
| 2 | new `science/plant/port/CheckLaw` | section 3.3, pure: two sides' readings and the state in, two plans' numbers and the state out |
| 3 | `UnitPorts`, `PhysicalFluidTopology` | the two nodes; two links with middle junctions |
| 4 | `PhysicalRegistry`, `Placement`, `ViewBuilder` | boundaries, `divides`, owner, the page in two networks |
| 5 | new `CheckCut` on `UnitCut`; `IslandCoordinator` | plans, bookings, cycle, run past a held network, the pressure's rest rule |
| 6 | `WorldTopologyLedger`, new `CheckFacts`, `FluidFacts`, `FluidCheckpointCodec`, `FluidWorldAuthority`, `FORMATS.md` | account, state 63, wiring, retire |
| 7 | the pipe's page, `en_us.json`, `HydroUnitRig.accounts` | the stock shown and counted |
| 8 | the rigs | four check valves on the sour waters; on the purges if ruled |

**Tests**
| Test | Proves |
|---|---|
| `CheckLawTest` | the tables of 3.2 and 3.4 in the law's own numbers: every placement within 3 % by the sixth cycle, no pressure over the upstream's own, a blocked line shut within 3 cycles |
| `PortSlopeTest` | the slope from the factors against two solves with the port's pressure moved, for a pipe, a pump, a regulating valve, a vessel |
| `CheckCutTest`: `theBooksClose` | every mole, joule, solid and tag once, over a start, a stop and a reversal |
| `….nothingComesBack` | the upstream vessel's contents to the bit while the downstream one stands higher |
| `….twoSidesAreTwoNetworks` | also beside a unit's nozzle and beside a second check valve |
| `….aPumpIntoALongLineSettles`, `….aFlowValveBehindItHoldsItsFlow`, `….twoPumpsSideBySideSettle` | the engine does what the hand model says |
| `….aHeldLineStopsWhatFeedsItAndNothingElse` | section 6 |
| `….aSteadyLineRests` | no solve over 50 cycles |
| `….aSaveKeepsItsStock`, a corpus image | facts and state |
| the units' hydrogen outages, by name | the make-up's cut-off as before |

**Only a run proves**: that the last factors still stand when the slope is asked; that a wide-open valve at the edge of its set does not flutter between its two modes; the rest at 150 bar; the large network's counters after the cut.

**Size**: some 900 to 1,100 lines of main code and 500 to 700 of tests *(estimated from the tank's commits)*. Steps 1 and 2 stand alone and can be proved before anything is parted.

## 12. What speaks against it, and which I would take

- **It changes every line with a check valve**, good or not: a cycle of delay, a stock, a start with run-out. The joined solve has none of these and is exact.
- **It is a law of its own**, the first cut whose pressure is not somebody's set. If its slope is wrong, the line swings and no unit's stock hides it.
- **Section 3.5's two placements.** Nothing warns the player.
- **Heat still crosses**: exchangers keep coupling networks both ways, as today.

| Form | Costs | For it |
|---|---|---|
| **A. Every check valve, always, by section 3** | all of the above; the solver's slope | one rule. Works where players put one. The owner's choice as he said it |
| B. Every check valve, plain lag or secant | the three make-ups and the import break | nothing: ruled out |
| C. Only where a flow or level valve or a displacement pump stands in the same run, without a branch between. Else the mask of today | two check valves that look alike act differently. P-403 and the make-ups stay joined | half the size; no solver change; no joining again, since it asks what is built and not what a valve does. A wide-open valve there still has a gain of 0.005. Enough for U-700 |
| **D. Only where its builder marks it a unit boundary**; else the mask of today. **The owner's choice**, 2026-12-29, in place of A (section 16) | the builder has to know that he may mark one; two check valves act differently, and their pages say which is which | the parting stands where two units meet, and inside a unit the exact joined solve stays |

**I would take A**, in this order: steps 1 and 2 with their tests first. If the slope cannot be had cheaply or proves unsteady, C is what is left, on the same steps 3 to 8 with a law of a few lines.

**Open points, with my pick**
1. A or C: **A**.
2. A held network: run past both ways, or wait upstream of it as a unit does: **run past**.
3. Stock of 1.25 to 2 cycles, blocked at 3: **as given**.
4. A removed check valve's stock: destroyed with a line in the ledger, or pressed into the downstream line first: **destroyed**.
5. Four or more pumps side by side on a stiff line: build the joint answer now, or state the limit: **state it**; none of our plants has one.
6. Check valves on the three purges, which part the loops from each other: **yes**, with the four on the sour waters.
7. The valve's page: how much it holds and whether it passes: **both**, two lines.

## 13. Ruled, and stage 1 as built (2026-12-29)

**Ruled**: form A, every check valve. Run past a held network both ways; the stock as given; a removed valve's stock destroyed and booked; four pumps side by side a stated limit that the valve's page names; check valves on the three purges and the four sour waters; two lines on the page. Stage 1 is steps 2 and 1. Stage 2, the parting, waits for its proof.

**Written**: `CheckLaw` with `CheckLawTest` (`3ce6cc543`); `PortAnswer`, asked through `PortPlan.asking()`, with `PortSlopeTest` (`8586f8719`). Built and passed on 2026-12-29. The placements' figures are from the hand model with the law restated line by line (`tmp/check-valve/law.mjs`); `CheckLawTest` holds them in the game's code.

**Where the law differs from 3.3**
| Change | Why *(computed)* |
|---|---|
| A drop r q² under a thousandth of the pressure does not raise a known r | A pump that passes a trickle just under its shutoff pressure shows a slope that says nothing of its flow. Four throttled pumps and the 12 bar pump behind a line blocked and opened again then stood at no flow **for good**. The result is the same for a share of a hundredth or a ten-thousandth in every placement but the four throttled pumps, which swing anyway |
| Of two sides that both hold a flow, the smaller is the line's, and the other side is told it | A level valve of 1.82 kg/s into a flow valve of 1.0 swung between 0 and its set. Now 1.0 from the first cycle, and the pressure rises to the level valve's own source |
| A side the valve itself shut keeps the flow it held | Else a blocked line that opens again is offered nothing |
| An answer is damped only after a cycle in which both sides flowed | Nearer from the start: the 12 bar pump gives 5.34, then 6.67 |

**The two limits, by the law as written**
- Four pumps their line throttles to 2.15 of 5 kg/s each: they swing between 0.8 and 2.7 for ever, 2.0 in the mean. The valve reads "not settled" from cycle 16 on, without a gap: the reading once shown ends only after the flow has stood for 8 cycles (`64e50ead5`). Two settle on every line tried, four on the two wider ones.
- Two gas volumes of 2 and 1 bar, right is 1.50 in both: 0.97 and 1.00 with 1.16 kg left in the valve (1 m³ each); 1.32 and 1.37 with 3.5 kg (10 m³); 1.49 and 1.49 with 1.8 kg after 60 cycles (100 m³).

**How exact the slope must be** *(computed)*: off by up to a half, at random each cycle, every placement still rests at the right flow to 0.02 % from cycle 30; what it costs is some cycles at a start. Off by a tenth it costs nothing. The flow a line rests at does not hang on the slope. This matters because Newton may end on factors whose slopes are up to half off.

**The slope against two solves** (`PortSlopeTest`: the port's pressure moved up and down, the whole step solved again)
| Behind the port | Valve wide open | Valve regulating |
|---|---|---|
| Pipe | 8e-6 | 5e-7 |
| Pump | 6e-7 | 4e-7 |
| Gas line | 0.31 % | 0.0009 % |
| Vessel | 0.010 % | **1.50 %** |
| Flow valve | no slope, the valve holds its flow | 0.013 % |

Those are first steps, on fresh factors. A solver kept over ten steps, with the flow or the pressure moved by a tenth halfway: worst **8.4 %**, behind a pipe, regulating, at the step of the move. In 6 of the 62 answers the last factors no longer stood and one Jacobian more was built. No plant asks for a slope yet, so the count in a running world waits for stage 2.

**What the slope leaves out**: that the gas a port gives thins as its pressure falls. That is a share of the line's loss over its pressure.

**When a Jacobian more is built**: the last factors are gone, were built by another timestep, or no longer describe the line by the chord test. `SolverDiagnostics.portAnswers` and `portAnswerJacobians` count both.

**The two gas volumes: what makes the wrong end, and what cures it** *(computed, `tmp/check-valve/m.mjs`; not built, a decision before stage 2)*

Right is 1.50 bar in both, 0.562 kg passed. Two causes:
1. Before anything flows, the void on the upstream side stands wide open **at the downstream pressure**. In its first cycle the upstream volume of 1 m³ empties right down to it: 1.161 kg.
2. The stock is offered **at the pressure the void showed when it came in**, which is the downstream's own. Nothing drives it out, so it stays for good.

The cure is one for each:
1. Without a flow, the void shows no less than half way between the two sides' still pressures.
2. The stock keeps the pressure its source stood at while it came in (the mean by mass). A valve that is shut gives it at that pressure, never over what the upstream side reached.

| Up / down, bar, and kg left | 1 m³ each | 10 m³ | 100 m³ |
|---|---|---|---|
| As built | 0.97 / 1.00, 1.16 | 1.32 / 1.37, 3.49 | 1.49 / 1.49, 1.81 |
| The first alone | 1.46 / 1.50, 0.04 | 1.42 / 1.43, 1.70 | 1.49 / 1.49, 1.88 |
| The second alone | 0.88 / 2.03, 0.10 | 1.32 / 1.68, 0 | 1.49 / 1.51, 0.09 |
| **Both** | **1.46 / 1.54, 0** | **1.42 / 1.58, 0** | **1.49 / 1.51, 0** |

With both, the last stock leaves and the ends are up to 5 % off 1.50, the downstream over the upstream, as a real valve leaves them after a surge. Every steady placement keeps its flow within 0.02 %, and the stock at a start falls: 3.00 to 2.12 cycles behind the 12 bar pump, 5.03 to 3.56 for a make-up, 8.67 to 6.13 for the import. The first needs the upstream's still pressure when the valve is placed (`CheckLaw.State.start` with both sides).

**For stage 2**: an interval at rest solves no step, so it tells nothing of its ports. The valve then keeps each side's last law, and reads the pressure a standing line shows from its graph. `IslandCertificate` and `IslandSets` build results anew and drop the answers.

## 14. Stage 2 as written (2026-12-29); run, section 17

**Ruled**: the cure of the two gas volumes, both parts. Stage 2 is steps 3 to 7 of section 11; step 8, the rigs, is the plant thread's.

**Written**
| Step | What |
|---|---|
| The cure | `CheckLaw`: a start half way between the two still pressures; the stock keeps the pressure its source stood at (`State.reached`). The hand model gives the last row of section 13's table |
| 3 | `UnitPorts.CHECK_INLET` and `CHECK_OUTLET`; `PhysicalFluidTopology`: the valve's pipe is no node, each side a half link to a port node. The mask for check valves is gone |
| 4 | `PhysicalRegistry`: the pipe is a member of both networks and ends each walk; neither network's compound list is the other's; it reads its upstream line |
| 5 | `CheckCut` on `UnitCut`; `CheckUnit` |
| 6 | the ledger's stock, `CheckFacts` (facts schema 37, appended), state format **63**, the world's wiring |
| 7 | two lines on the pipe's page; `HydroUnitRig.heldMoles` counts the stocks, `checksHeld()` gives them in kg |

**What differs from the plan**
| Change | Why |
|---|---|
| `IslandCertificate` and `IslandSets` carry no answers | A line at rest is asked nothing: the valve keeps what the line last told, and reads its standing pressure off its nodes (`PortAnswer.resting`) |
| What the upstream line reaches comes from its law while it flows | The pressure a flowing line tells is that of the last node before the valve. With it, 1.9 kg stayed behind 100 m³; with the law, none *(computed)* |
| A new valve is shut for the rest of its first cycle | Nothing is known of either side before. The line behind it gets its first flow two cycles after the placing |
| A shown pressure may stand off by what moves the flow 0.1 %, at most 1 %; without a flow 0.01 % | Section 7's bound, stated for a line without a slope too |
| A run with a unit's port at both ends keeps both valves | Two check valves in a row need it. It also gives a line laid straight from a unit's outlet to a unit's inlet the inlet's valve, which it lacked before |

**Loops across a check valve.** A control valve's or a drive's loop works only on a sensor of its own network. A discharge pressure behind a check valve now reads NOT SAME PROCESS. *Read*: no loop of the test world's rigs crosses one: the make-up valves and their drums stand behind the valve, the spillbacks and level loops before it, and the wash pumps follow the oil by a program, which the rule does not bind. Ruled the same day: a loop reaches over (section 15).

**What the run must show**
- `CheckLawTest`, `CheckCutTest`, `PipelineFittingTest`, `PipeLineResizeTest`, `FluidFactsCompatTest` (it writes the image `schema-37-check-valve` and fails once: copy it), `FluidPacketCodecTest`, `DeviceColumnTest`, the language file, and what `select` picks.
- `HeldIslandCapturesTest` is red until `tools/load-hold/HeldFormatScratchTest.java` has stepped the four captures from 62 to 63.
- For the three make-up trains, how far the shown pressure stands from the law's at rest, in per cent (ruled for the review).
- That a wide-open port at the edge of its set does not flutter, and that a steady line rests: `aSteadyLineRests`.

## 15. A control loop across a check valve (2026-12-29); run, section 17

**Ruled** (the owner: "Control across split"): a loop reaches over a check valve, whatever is wired. (When this was written every check valve parted its line; since section 16 only a marked one does, and the rest of this section is about those.) A drum, its pump, the pump's check valve and then the level valve is the commonest layout there is, and a player cannot see that the engine parts the line there.

**The rule**
1. One process is one network, or networks that check valves alone join, any number in a row, all pointing the same way (`PhysicalRegistry.reach`, found once per change of the networks). A unit, an exchanger's other side, and the lines of two pumps beside each other stay NOT SAME PROCESS.
2. Inside one network nothing changes, to the bit.
3. Across, the loop acts at the cadence on the sensor's last reading. An output downstream of the sensor's network is on its outlet side, one upstream on its inlet side.

**Why the laws need more than that** *(computed, hand model `CheckLaw` between two lines, a decision every cycle)*. Each law puts what the sensor reads beside what the output does. Across the valve the two are a cycle or more apart, so the loop answers its own last move again. As they stood, all three swing for good:

| Loop, loads of 3, 4, then 2 kg/s | As it stood | As written |
|---|---|---|
| Level valve behind the pump's check valve: flow asked, swing | 21.8 and 13.9 kg/s | under 0.001 kg/s; drum within 20 kg after 13 and 10 cycles |
| Fill valve before the check valve, drum behind | 14.0 and 8.3 kg/s | under 0.001 kg/s; after 7 |
| Drive on its discharge pressure at 6 bar, onto a flow valve | 11 bar | under 0.0001 bar; within 0.05 bar after 15, 7 and 8 cycles |
| Drive, into an open line | 8 bar | the same; after 8, 5 and 8 |
| Flow valve behind, meter before | 9.3 kg/s | none |
| Back-pressure valve behind | 9 bar | none; within 1 % after 9, 3 and 7 |

**The form** (`CheckPath`, `HoldLaws`)
- *Flow and pressure*: each network's part of the line is read in that network. No gain changes.
  - Pressure: the loss from the output to the sensor is the output's to the check valve plus the check valve's to the sensor. So the step the valve shows between its two ends is taken out.
  - Flow: what the meter reads over what the valve passes on the meter's side is the take of the branches there; what the valve passes on the other side over what the output passes is the take of the branches there. The output is asked for the goal less both. With 1 kg/s of branch on either side or on both, the meter comes to its goal *(computed)*.
- *Level*: the balance is on the vessel and the stock in the valve together. That is exact, but the vessel sums up what comes and goes and the answer is late, so taking back the whole error still swings (9.6 kg/s). The loop takes a quarter across one valve and a twentieth across two or more: `HoldLaws.SHARE` and `ROUND_SHARE`, the numbers the engine has for a late answer (ruled 12:15). The form without a share was tried and does not rest (below).
- *The pressure of a gas space that is filled through a check valve*: the pocket is read in the sensor's network from the valve's port, with the make-up's own gas; the stock counts with it.
- *A column's feed held by a drum's level* takes the level's form too where a check valve stands between.
- At rest every term of it is zero or stands still.

**The level loop without a share, tried and not taken** *(computed, `level3.mjs`)*. The level law acts in the drum's own network on the check valve's port, as if the valve stood there, and takes back all of its error; the real valve passes what the drum's side passed. Loads of 3, 4, then 2 kg/s; each cell is the swing of the flow asked over the last 12 cycles, kg/s, and the farthest the drum gets from its set, kg:

| Check valves, control valve | The valve passes what the drum's side **passed** | The valve passes what the level law **asks** | Taken: the stock counted, 1/4 and 1/20 |
|---|---|---|---|
| 1, behind | latched shut after 10 cycles | 0 / 60, 0.42 / 25, 6.0 / 120 | 0 / 60, 0 / 156, 0 / 80 |
| 1, before | never opens | 0 / 120, 0 / 20, 0 / 109 | 0 / 165, 0 / 45, 0 / 86 |
| 2, behind | latched shut | 9.6 / 240, 0 / 191, 0 / 200 | 0 / 593, 0 / 213, 0 / 120 |
| 2, before | never opens | 0 / 292, 0 / 50, 0 / 619 | 0 / 252, 0 / 80, 0 / 151 |
| 3, behind | latched shut | 0 / 241, 13.4 / 283, 6.0 / 123 | 0.03 / 674, 0 / 507, 0 / 207 |
| 3, before | never opens | 0 / 413, 0 / 91, 0.2 / 1104 | not computed |

- *Passed*: no flow is an answer too. Once neither side passes, neither asks. The stock then stays where it is, at 185 kg.
- *Asked*: it opens, but both sides now hold their flow, and `CheckLaw` has no pressure to choose by: it raises the shown pressure by about 6 % a cycle until the pump can pass nothing against it. The stock runs from 0 to 203 kg across one valve and to 1,166 kg across three.
- This table is from before the cure below. **With the cure the *asked* form rests in all but one load**, cycles until the drum stays within 20 kg:

| Check valves, control valve | *Asked*, with the cure | Taken: 1/4 and 1/20 |
|---|---|---|
| 1, behind | 2, 1, 37 | 13 and 10 |
| 1, before | 4, 2, 1 | 7 |
| 2, behind | 24, 1, 40 | 113, 31, 34 |
| 2, before | 73, 11, 13 | 31 to 113 |
| 3, behind | 2, 1, 42 | 67 to 147 |
| 3, before | 98 (the flow still swings 0.09 kg/s), 59, 71 | not computed |

  The shares were ruled on the ground that it does not rest. That ground is gone; the shares stand until the ruling is looked at again.

**The creep, cured in `CheckLaw`** (ruled 12:36). Where two devices hold the same flow on both sides of a check valve, no pressure follows from the flows. The law raised it, about 6 % a cycle, until the upstream side could pass nothing against it: two flow valves at 2 kg/s went from 3.8 to 10.9 bar, and the line behind fell under 1.9 kg/s in 29 of 180 cycles.
- *Now* the shown pressure stands where it was while both sides hold their flow and both flow (`stands`). The other port stands a thousandth above or below it, so that both stay open.
- *This is not the ruling's own form*, a pressure that follows the stock. That form was tried: with the upstream valve set 5 % over it swung; with weights of 0.3, 1 and 3 on the stock's change the line fell short in 481, 1,197 and 9,605 cycles under a noise of 0.1 to 1 %, against 389 with none. So the weight is none.
- *A real difference of the two flows* needs no raise of the law's own. The stock moves to its limit, the port on the side of the larger flow cuts that side off, and a side that is cut off tells the pressure at which it stands: the line shows that.

| Upstream, downstream set, 5,000 cycles *(computed)* | Flows | Shown pressure |
|---|---|---|
| 2.0, 2.0 kg/s | 2.0000 both, every cycle | 1.700 bar, does not move |
| 2.1, 2.0 (5 % over) | equal, 2.0 | rises to 7.80 bar, the pump side's, and stands |
| 1.9, 2.0 (5 % under) | equal, 1.9 | 1.68 bar, stands |

  Over two and three valves in a row, and 4,700 cycles, equal sets: no cycle short of flow, where 330 to 830 were. With noise 0 to 2 cycles across one valve, 13 to 37 across two and three (92 to 325 before). No case of section 4, nor the drum's level loops as taken, moves by it.

**Two check valves in a row**
- *A fault of stage 2, cured in `CheckLaw`*: two in a row could jam at 0.03 kg/s for good. The first gulp starves the line between them; the second valve took that trickle for a flow its line holds, shut on a stock of a hundred cycles of it, and gave that back at one and a half times the trickle. What is over three cycles now leaves in four. No case with one valve moves in the hand model, nor any with pumps beside each other that settles.
- *Level*: at a twentieth it rests within 20 kg after 31 to 113 cycles; across three after 67 to 147.
- *A drive on its discharge pressure* (ruled 12:36, `HoldLaws.drivePressure`):

| Marked check valves between drive and sensor | What the loop does | Cycles until within 0.05 bar *(computed, 12 loads)* |
|---|---|---|
| 1 | the whole correction | 5 to 15 |
| 2 | half of it in a cadence (`TWO_PART`) | 7 to 59, rests in all |
| 3 or more | refused: TOO MANY UNIT BOUNDARIES | with a half and with a quarter 2 of 12 do not rest |

  With the whole correction two of the 12 loads across two did not rest within 300 cycles. The valves are the cause and not the loop: at a fixed speed a load took up to 77. The refusal's sentence on the loop's page: "The sensor stands more than two unit boundaries from the drive. A drive's pressure loop does not come to rest across more than two. Use a sensor closer to the drive." The level loop across three stays as written.

**The page**: the loop's Status group says "A unit boundary stands between the sensor and the controlled device. This controller acts every 5 seconds on the sensor's last reading." (`gui.icheme.control.across_check_valve`). A program's page does not say it.

**When the valve cannot pass the flow** (its line too narrow, or shut by hand further on): the drum fills or empties by the difference, by the physics, with no guard and no hold. With 1 kg/s passed of 3, a 10 t drum gains 2.5 t in 60 cycles, the valve's stock never passes 339 kg, and the level is back within 20 kg 38 cycles after the line opens *(computed; 43 where nothing passed)*. The page then says "The controlled device passes less flow than this controller asks for, so the level moves away from its set point." (`passes_less`; under 98 % of what the loop asked a cadence before). It says so for every level loop on a valve or a machine, inside one network too; that changes no number there.

**A correction to section 14's first text**: a program with a Hold block was no way round. Its native pair asked for one network as the plain loop did.

**What the run must show**: `CheckLawTest` (its old numbers unchanged, `twoValvesInARowPassTheFlow` and `betweenTwoFlowValvesThePressureStands`), `CheckLoopLawTest` (with `aDriveComesToRestAcrossTwoUnitBoundaries` and `aDriveIsRefusedAcrossMoreThanTwoUnitBoundaries`), `CheckLoopWorldTest`, `PressureFillLawTest`, `CheckCutTest`, `ControlColumnsTest`, `GasPocketTest`, `DriveLawTest`, `HeatMoverLawTest`, and what `select` picks. The drive is tested between stated lines only: no test world of this kind runs a shaft.

## 16. Only a marked unit boundary parts its line (2026-12-29); run, section 17

**Ruled** (the owner): "the objective is you put split on unit boundaries when possible, with internal split where things goes really bad as a backup", and of the ways to tell them apart: "Builder marks it".

**The mark**: `PhysicalFluidTopology.UnitBoundary`, a fact on the pipe's registration, saved by name inside schema 37. `NONE` is the default, for every valve that is fitted. `Device.parts` asks it, and with that the compile, the registry's `divides`, the cut, the loops' reach and the page.

| | Plain | Marked |
|---|---|---|
| Networks | one; the valve closes its runs one way | two |
| Solve | in the step, exact | each side alone, what passes comes a cycle or two later |
| Holds | nothing | 1.25 to 2 cycles of flow |
| Code | the compile's of before stage 2, line for line | sections 13 to 15 |

**Marking a running line**: a queued event. The valve starts as a newly fitted one: shut until both its lines have told, so the line behind stands for two cycles.

**Taking the mark off destroys nothing**, and the cut's own states do it:
1. A queued event sets `JOINING`. The valve still parts. Its void takes nothing more.
2. The law hears of no upstream line. It has that case already: it offers the whole stock at the pressure its source stood at. The generator shows the upstream line's standing pressure where that is higher, for that is what will push once the two are one.
3. Once it holds 1e-6 kg or less, under which no port gives anything, a second event sets `NONE` and the two networks are one.
4. That last trace stays the valve's stock. It is the start of the next stock if the valve is marked again, and is booked as destroyed only if the valve is taken off its pipe.

| The line *(computed, `join.mjs`, 100 cycles at rest, then unmarked)* | Held, kg | Left after 1, 2, 3 cycles, kg | Joined after |
|---|---|---|---|
| open, 8 to 2 bar, 3.9 kg/s | 100 | 22; 0.045; 9e-5 | 4 cycles |
| flow valve of 2 kg/s behind | 51 | 11; 0.022; 4e-5 | 4 |
| flow valve before | 55 | 15; 0.030; 6e-5 | 4 |
| flow valves on both sides | 52 | 12; 0.023; 5e-5 | 4 |
| pump before, flow valve behind | 77 | 37; 0.074; 2e-4 | 4 |
| into a line under vacuum, 1 kg/s | 28 | 8; 0.016; 3e-5 | 4 |

- **The upstream line stands still while it joins**, 4 cycles or 20 s of play. Tried with the law still hearing it: 4 to 7 cycles, since the law then holds the stock back for a flow that does not come.
- **Where the line behind takes nothing** the valve stays `JOINING` with its upstream side shut until it does, and its page says so. No time limit: any would destroy the stock or put it where nothing pushed it.
- Marked again meanwhile, it is a boundary again with the stock it has.

**The page**: "Unit boundary", Off and On, sent at once and shown as pending until the engine answers; under it "When on, the two sides of the valve are calculated separately, and what passes reaches the other side a few seconds later." The two lines on the stock stand on a valve that parts only. While it joins: "Joining: the valve takes nothing more and passes on what it holds. Then its two sides are one line again."

**To the bit**: `PlainCheckValveTest` holds four lines (gas forward, gas held back, a pump through its check valve and a flow valve, a pump against one) against what commit `c14eeb0b6`, the last before the cut, gave after 40 cycles, every vessel's moles and energy as hexadecimal numbers. The stored result is `src/test/resources/check-valve/plain-c14eeb0b6.txt`; the four lines agree with it to the bit. The older tests of the mask in `PipelineFittingTest` stand again as they were; stage 2's versions of them stand beside them on a marked valve.

**What the run must show**, besides the lists of sections 14 and 15: `PlainCheckValveTest`; in `CheckCutTest` `markingAndUnmarkingARunningLineDestroysNothing`, `aJoiningValveKeepsWhatItsLineDoesNotTake` and `aSaveKeepsEachMark`; `DeviceColumnTest`; `FluidFactsCompatTest`, whose new image now holds a marked and a plain valve; and in the game `UnitBoundaryGameTests` (batch `unit-boundary`): two drums, an in-line pump and a check valve, run plain, marked for 15 cycles, unmarked with nothing lost from the drums, marked again and removed.

**The tutorial** (the owner: "put this into tutorial so players are aware about how to split units"): a chapter of its own, "Splitting a plant", after Control and before Hydrotreating, the first chapter that joins a second unit by its lines. A step holds two sentences and 25 words at most, so the seven points are eight steps. The card `boundary` shows two units, one with a fault, and the switch "Unit boundary". The terms "network" and "unit boundary" are new. The check valve's item opens the step `boundary/split`. The guide has no form for a number out of a constant, so the text says 5 seconds and `GuideCoverageTest` holds it to `CheckCut.CYCLE_TICKS`. Tests: `GuideFileTest`, `GuideCoverageTest`, `TutorialTextTest`, `GuidePageTest`, `PhotoCoverageTest`, `ProgressTest`, `EquipmentInfoCoverageTest`, `BoundaryCardTest`; the look by `renderTutorialGuide -PtutorialGuideOnly=boundary`.

**The test world**: `PlantBuilder.installCheck` places plain valves. Which are marked is the plant thread's step.

## 17. As run (2026-12-29)

**Faults the run found, all cured**
| Fault | Cure | Commit |
|---|---|---|
| A desalter claimed the port of every check valve: what passed was also booked as its wash water, minted and destroyed | A port on a pipe is no desalter's (`DesalterCut.holds`) | `f87442191` |
| A dry network behind a valve was given water its model has no place for | The port leaves it out (`UnitCut.listed`) | `960bfbd10` |
| A line that came back from a hold of 30 cycles replayed them all on one plan: 210 kg out of 10 | It asks for a plan at each cycle until it has caught up (`CheckCut.caughtUp`) | `8ad629cd3` |
| A vessel behind a line that holds its flow filled by a tenth of its pressure a cycle, and stood at 185 bar behind a source of 160 | The law remembers how high the held flow was pushed (`State.reached`) | `8ad629cd3` |
| Between two flow valves of one set the flow stood 0.4 % low and the stock ran out | The rule for a starved port binds only where that port regulated | `8ad629cd3` |
| Of the pipes before a marked valve, half read no flow and half a negative one, which a flow loop refuses. The pipes next to a unit's inlet read nothing either, an older fault | Each half of a split run has its own place on its pipe, and a meter reads toward an inlet as positive (`PhysicalFluidTopology.Half`, `towardInlet`) | `89c67aefd` |
| Behind a pump the line was woken at every cycle: 50 solves in 60 cycles at a flow that never moved | It plans on the stock its cycle left, and hands on what came in last where that is within the deadband (`CheckCut.planned`) | `4dd2ea184` |

**The law, where it now differs from sections 3.3 and 13**: the first flow is limited to 0.3 m/s of water in the pipe, and each cycle's to 4 times the last; the damping of 0.6 also holds across a cycle in which one side stood still; the last three rows of the table that touch `CheckLaw`. Its Javadoc is the full statement.

**At rest** (water, bore 0.1 m, source 1.5 bar, void 0.95 bar; the last pipe before the valve and the first behind it; 60 cycles from cycle 79)
| Before, behind | Flow, plain and marked, kg/s | Pressure before, plain and marked, kPa | Behind, kPa | Solves, plain and marked |
|---|---|---|---|---|
| open, flow valve | 2.0000, 2.0000 | 149.98, **134.98** | 149.96, 149.85 | 0, 0 |
| pump, flow valve | 2.0000, 2.0000 | 639.96, **575.96** | 639.94, 639.77 | 7, 12 |
| pump, open | 9.9750, 9.9750 | 95.70, 95.96 | 95.39, 95.39 | 0, 4 |
| flow valve, open | 2.0000, 2.0000 | 95.04, 95.79 | 95.02, 95.02 | 0, 0 |
| open, open | 75.599, 75.526 in | 130.36, 130.39 | 114.64, 114.64 | 0, 3 |

- **The pressure before the valve reads a tenth low where the line behind holds the flow.** It is the void's band (3.3, item 3), which keeps its valve regulating. The flow is exact. A pressure loop that reads there reads that tenth; one behind the valve reads within 0.1 %.
- **Before a shut valve the line reads the other side's pressure**, for the void shows it (3.3, item 6): behind a valve that points back at a 5 bar pump, 650 kPa on a line that is open to 95.
- **Wide open on both sides** the valve gives 0.07 kg/s more than it takes, and once in 65 cycles gives 6.2 % less for one cycle. No flutter.

**A level loop's full correction does not rest.** `CheckLoopRig`, a drum of 5 m³, feeds of 2 and 4 kg/s: with all of its error taken back the valve swings between 0 and 6.4 kg/s, and between 0 and 7.7, for as long as it was watched (160 cycles each); behind two valves to 11.3. With a quarter and a twentieth it stands at 2.000 and 4.000.

**Edits on a running line** (pump, valve, flow valve of 2 kg/s; the flow behind the valve)
| Edit | The line behind | Destroyed |
|---|---|---|
| fitted, plain | goes on | nothing |
| marked | stands for 2 cycles, at 2.00 by the eighth | nothing |
| unmarked | stands for up to 4 cycles while the 14.7 kg go out | nothing |
| removed while marked | goes on | the stock, 14.7 kg, booked |
| turned round while marked | stands; turned back, as marked | nothing |

**What it costs, measured**
- A pressure loop that fills a vessel through a marked valve overshoots where the vessel is small for the valve's stock: 10 m³ of gas from empty to 100 bar went to 120, for 1.5 cycles of that flow are 26 bar there. At the set it holds within 0.02 %.
- Two gas volumes end up to 8 % off their common pressure (5 % in the hand model); 5e-7 kg or less stays in the valve.
- Rows of two or three marked valves: about 1 case in 50 of a hand sweep of 720 each keeps swinging by some hundredths.

**In the game** (`UnitBoundaryGameTests`): two drums, a pump and a marked valve pass 0.4978 kg/s on both sides with 12.85 kg in the valve; joined again, the drums' 4,017.36 kg are what they were.

**Open: a solver fault with a plain check valve, not of the cut.** A pump, a plain check valve that points back at it and a flow valve behind, set to 2 kg/s: the network is held ("Phase/device active-set cycle"), built so or turned while running. It should stand still. Marked, the same line stands still and is not held (built so, or turned while running); without the pump, or without the flow valve, plain ones do too.

## 18. The plain check valve that holds its network: cause and proposal (2026-12-29)

Option A is approved and written; section 18.3 has the runs. The table is the search before it (`d1fbfae77`). The line is section 17's: water at 150 kPa, a pump of 0.01 m³/s and 500 kPa at no flow, the check valve pointing back, a flow valve set to 2 kg/s, an end at 95 kPa.

**At rest, in the plant.** The pump runs at its shutoff head, 650 kPa before the check valve, and moves nothing. The check valve is shut by 555 kPa. The line behind is still, at 95 kPa. The flow valve stands wide open: it gets less than its set.
The solver has a set for this: pump on its law at no flow, check valve shut, flow valve open. Each device's own test accepts it *(read, `DeviceModes.nextMode`)*. So no rule of the plant is missing; **the search does not get there**.

**What the search does** *(read, then confirmed by a trace; pass 3 is undone before it is solved)*

| Pass | Pump | Check valve | Flow valve | What its point says | The change |
|---|---|---|---|---|---|
| start | law → **closed** | not shut | open | its discharge has no way out (`relieveSealedPockets`, decision D58) | |
| 1 | closed | not shut | open | nothing flows; the pump's 500 kPa beats what the line asks | the pump back on its law |
| 2 | law | not shut, 10 kg/s the forbidden way | open | more than its set of 2 | the flow valve regulates, **and D58 closes the pump again** (`PassiveStepSolver`, after a flow valve's change) |
| 3 | closed | not shut | regulates | 2 kg/s out of a line nothing enters: no root (`levelHasNoRoot`) | the flow valve open |
| 4 | closed | not shut | open | pass 1 again, which converged | "Phase/device active-set cycle" |

No step size changes any of it. A pass changes one device, and a one-way end is shut only where no device moves (decision A272), so the check valve's turn never comes.

**The fault: two rules contradict each other on one pump.** D58 closes a pump whose discharge no line may carry on; `nextMode` opens it where its rise beats the line, and does not ask whether the line may carry on. Alone that is harmless: the pump goes back to its law once and pumps its line up to the shutoff head. But D58 is asked again after *every* change of a flow valve, on a closure the valve has nothing to do with.

**It fits what was measured** (section 17's probe): held at every try, of the 20 refusals it counted 15 on the cycle and 5 on a stalled Newton; the same line without the flow valve stands still at 650,011 Pa, and without the pump it stands still too. A flow valve set above the pump's 10 kg/s would never regulate, so that line should not be held *(prediction, not run)*.
It is not the check valve's alone: any one-way end behind a pump and a flow valve, such as a line that ends in a generator, takes the same path *(candidate)*.

**Options**
- **A (recommended): D58 is asked again only where a flow valve closes.** That is what its own comment gives as the reason: "a flow valve that closes can seal a mover's side". One that regulates or opens seals nothing: it passes flow. Pass 3 then has the pump on its law, the valve at 2 kg/s and the check valve crossed the wrong way, which is `starvedBehind`'s case as it stands: it opens the flow valve and shuts the check valve in one change. Pass 4 is the state at rest. It takes a condition from the set of rules and adds none, and holds for flow valves on a tee.
- **B: the one-way end is shut first where the flow valve's flow is all that end's** (`ControlConstraints.inSeries`). One pass shorter. It is an exception to A272 and does not reach a tee.
- **C: a closed pump asks D58 before it opens** (`nextMode`), in place of `forwardForbidden`. The two rules agree, but every pump started against a shut line would then stand *closed* at the pressure its line was built with, and never show its shutoff head. The 650 kPa of today would go. Not recommended.
- **D: another cycle limit, or a start with the check valve shut on a guess.** Not proposed.

**A as written**: one condition at the call after a device's change in `PassiveStepSolver`. What counts as sealed (D58) is untouched.

**What A may move**: only a solve in which a flow valve leaves the open or the shut mode while a pump's or compressor's side is sealed. Elsewhere D58 finds nothing to close there, and the passes are the same to the bit.

**Written, not built**: `ReversedCheckValveTest`: built against the pump at 2 kg/s (held today) and at 12 (the prediction), turned round while running and back (held today), two flow valves on a tee (not known).

**Runs, at a Gradle turn**
1. Before the cure, on the tree at `d1fbfae77`: `ReversedCheckValveTest`, and the 2 kg/s case once with a scratch print of each pass's modes and closures, taken out after it. It confirms or refutes the table.
2. After it: the same class, then what `select` picks. By name in any case, for they are D58's own: `SealedDischargeTest`, `DrySuctionTest`, `PumpAheadOfFlowValveTest`, `RestGaugeTest`, `DeadHeadedLineIslandTest`, `PlainCheckValveTest`.

### 18.1 The reading beside a shut valve

**What it showed** *(measured)*: 491 kPa behind a shut plain check valve on a line open to 95, 111 kPa before one on a line open to 150.
**Why** *(read; the numbers follow from it)*: a check valve keeps a node of its own between the two lines beside it. One of them shuts, and the whole difference stands across it. The gauge takes its value along the line by the loss of each section, and at no flow by length: 1 m of 3.5 behind the valve is 650 - 555/3.5 = 491.

| Shut by | Today *(read)* |
|---|---|
| a plain check valve | false on the side whose line shut; on both where both did |
| a line's end that gives or takes nothing (a void, a generator, an empty vessel, a tower's spray) | the same fault |
| a flow or pressure valve, or a pump, alone | right: its head takes the difference, at the start of its line |
| a block valve | no fault: it parts the network, and a dead end reads nothing |
| a marked check valve | no fault of this kind: two networks |

**Who reads it**: the pressure gauge, and every pressure sensor on a pipe (`Sensor.read`), so **a control loop reads it too**. A flowmeter's sample has the same number.

**The cure**: a row of a shut line says which of its ends is shut (`PassiveStepSolver.shutEnd`), and each place on it reads the other end's side, in that end's own column (`PipeObservation.partedAt`). It covers a solved step and a line at rest. The pressures at the two ends themselves stay, for vessels and stream pages read those. The solver reads none of it.
`ShutValveReadingTest`: a reversed check valve with and without meters (fails before), a shut flow valve and an open check valve (as before).

### 18.2 The pipe between a pump and its check valve

**The fault** *(read)*: a mover that passes nothing has a free head, which takes whatever stands behind its line. Before a shut check valve that is the pressure *behind* the valve: a standby pump shows its header's. Real is the pump's own: its rise at no flow over its suction while it runs, its suction's pressure while it stands.

**Who reads such a pipe in the test worlds** *(read, before the code)*. The crude and vacuum units and the control yard have no check valve. The hydroprocessing world has nine:

| Check valve | Line before it | What a loop, interlock or alarm reads there | Its reading |
|---|---|---|---|
| on the wash pumps P-302, P-404, P-503, P-504 | the plunger pump's discharge | nothing. Each drive holds its flow; its low-suction interlock reads the suction line | unchanged |
| on the residue unit's overhead water pump P-403 | the pump's discharge | nothing. Its flow holds the drum's boot level | unchanged |
| MAKE-UP CHECK, three trains | from the spillback's tee, behind the last cooler: no mover's line | the spillback's own sensor, at its valve's inlet, on the tee's other branch | unchanged |
| on the hydrogen import | from a generator: no mover | nothing | unchanged |

The drives on a discharge pressure are the crude unit's charge pump and wash pump (`CrudeUnitPlant.pumpMode`), on lines with no check valve; every drive of the hydroprocessing world holds a flow. So **no loop or interlock of either world changes its reading**; the pages of the five pumps do. A player's loop does change:

| A player's loop | Before | Now |
|---|---|---|
| a drive on its discharge pressure, sensor between pump and check valve, header higher | reads the header's pressure: at its set while the pump gives less | reads what the pump gives, and speeds it up to the set |
| a permissive "discharge pressure stands", pump at rest | on by the header | off |
| an alarm on a high discharge pressure, pump running against the shut valve | the header's pressure | the pressure at no flow |

**The cure**: a closed mover's row before a plain check valve starts at the mover's own discharge (`PipeObservation.onItsMover`), in a step and at rest, where the valve refuses the difference or the line behind it is shut too (its node then says nothing). The solver reads none of it.
**The drive's own figure moves with it** (`ShaftTrains.Duty.own`): a loop asks for the machine's discharge pressure plus what its sensor lacks of the set. The sensor alone on the pump's side, the machine's still the header's, and the order swings: header + set - own, then own again. Both read one side now. A frame's drive on its own set pressure measures by the same figure. The pump's page shows the rise of its own side.

**Tests**: `ShutValveReadingTest` (a standing and a running pump under a higher header, with a meter) and `DriveOrderTest` (a pressure loop before the shut valve settles).
**Runs, last and alone**: these two classes and the picks of `select --since` the reading's commit. References that move are reported apart.
**Left as it was**: a valve and a check valve on one line (a pipe between two shut valves has no pressure of its own to show), and a pump before a void or a generator.

**`ReversedCheckValveTest` before this cure**: its last assertion, 95 kPa behind the valve, may fail by the reading alone, also at 12 kg/s. What the baseline has to say is whether the network is held.

### 18.3 As run, 2026-12-29: the readings, and a second fault

| Tree | Tests | Failed beside the known Chinese text |
|---|---|---|
| `d1fbfae77`, before | the class alone, traced | held at 2 kg/s, turned round, on the tee; at 12 kg/s only the reading |
| `c60a28d85`, option A | 2,302 | the same three held, for another reason; at 12 kg/s only the reading |
| `330b489b9`, the readings | 2,365 | the three held; 12 kg/s passes |
| `e362c5fd3`, the pump's side | 2,328 | the three held, and `aPressureLoopOnAPumpBeforeItsShutCheckValveSettles` |

No case that passed before fails. No printed figure moved by more than 1e-12 of itself *(compared: 38 classes for A, 200 for the two readings; closures at rounding level apart)*.

**The second fault** *(measured by trace)*. Both lines beside the check valve carry the same forbidden flow, and the solver shuts the one with the larger: rounding decides.
- The pump's own line: shutting it stands the pump closed, as if switched off. The next step finds a closed pump whose head beats the line, opens it, and has to push water into the empty line behind. Newton stalls there but at 0.004 s a step, and the interval ends on its substep limit.
- The plain line behind: the pump stays at its shutoff head, the closure lasts from step to step, the line stands still.

**The rule, before it was written** (18.4): where the forbidden flow crosses a device's own line and a plain line meets it at the same junction with the same forbidden flow, to 1e-6 of it, the plain line is shut. In a scratch copy the passes are the ones predicted above, all four tests pass with the readings, and the class takes 136 solves for 188,817. `SealedDischargeTest`, `DrySuctionTest`, `PumpAheadOfFlowValveTest`, `RestGaugeTest`, `DeadHeadedLineIslandTest` and `PlainCheckValveTest` pass there too and never use the rule.

**The drive test's fault was the reading's own**: for a pump that draws straight from a generator, the generator's end was asked before the check valve's. Cured in the commit after the runs.

### 18.4 The plain line is shut, not the pump's (2026-12-29): the network stands still

**The rule** (`PassiveStepSolver.plainBeside`, main thread's ruling of 16:44): of two lines at one junction that carry the same forbidden flow, to 1e-6 of it, the plain one is shut and the device's own stays open. It names no check valve and no layout.
**Run**: the picks since `e362c5fd3`, 2,866 tests, with the seed's change (`HEAVY_END_COLUMNS_PLAN.md`, section 10). Only the known Chinese text fails. `ReversedCheckValveTest` passes 4 of 4, `DriveOrderTest` 9 of 9, `ShutValveReadingTest` 6 of 6. The four methods of `SealedDischargeTest`, `PumpAheadOfFlowValveTest`, `DrySuctionTest` and `RestGaugeTest` on the left-out list, run by name through Gradle: 4 of 4 pass.
**`PlainLineClosureTest`**: the same network with the two lines in both orders, and the two flows apart by rounding either way. The plain line is shut in each, and the node before the valve stands at 650 kPa over three intervals with no step rejected. A pump at its shutoff head is stored as closed, so the pressure says which line was shut, not the mode.
**Who takes the rule** *(counted in a scratch copy over the 306 picked classes that name a fluid network, left-out methods included, 2,257 tests)*: only `ReversedCheckValveTest` (8 passes) and `PlainLineClosureTest` (1), each time a pump's line. In 6 of the 9 the two flows differed by rounding.
**Counter** *(measured in the scratch copy)*: `ReversedCheckValveTest` takes 136 solves for 188,817.
**Moved**: nothing pinned; no printed figure of the fluid tests by more than 1e-12 of itself but closures at rounding level.
**The test worlds**: whether one of their networks takes the rule is not measured, for no test outside the game runs them. By reading, their check valves all point the way their pumps give. A running pump under a higher header, the closest case among the tests, never takes it *(measured, `ShutValveReadingTest`)*.
**Seen beside it, not caused by it**: `JunctionSeedingGateTest.aBufferMintedOnWaterAndWashedByNitrogenCreatesNoMoreWaterThanItWasMintedWith`, on the left-out list with no failure in 20 lanes, is held (conservative reconstruction fails the equation gate, 3.78). It is held alike on the classes of `b169223c9`, before every valve commit of this section. Section 18.5 has where it began and why.

### 18.5 The washed fitting that was held (2026-12-29): traced and cured

**Where it began** *(measured, each tree's own classes)*: `86ed2d3fc`, "A gas too slow to carry a fitting's liquid along runs over it" (2026-12-28). Main (`15747a55c`) and that commit's parent `6f8275fa2` pass; it is held at tick 2,309 on `86ed2d3fc` and on the tip. The left-out list hid it: that commit's picks leave left-out methods out.

**Physics.** The nitrogen source (332 kPa) has shut the water source (271 kPa) out, and the tank has reached the nitrogen's pressure. What moves is a slow circulation: tank, fitting 4, fitting 9, tank. It is driven by fitting 9's gas being heavier, for its buffer of 7 g still holds 1 g of water in 1.6 L. Once dry gas fills it both sides weigh the same, and the flow is none.

**What the code does** *(measured)*. At 1.25 g/s fitting 9 ends the step over its volume with a gas too slow to sweep it, so it is stated as standing: its state is what passes, not its buffer. Its weight goes, and the flow falls under the 0.145 g/s a gauge resolves.
- There the row fills up with what last passed, and the books take what arrives alone. They must: a blend in the books would create compounds.
- With nitrogen as what passed last, the root is 0.0009 g/s backward, out of the tank, whose mixture is 94 % water: refused, 3.78.
- Stated once more on what arrives (`overtaken`), it is wet and heavy again, and the root is 0.146 g/s forward, dry gas: refused, 0.62.
- In all 384 refused tries the flow has turned its sign between the two, both under a gauge's resolution. No step size changes that, for a standing fitting's rows hold no time.

The gate that refuses is the one of the hydraulic and energy rows. No water is made or lost by it.

**The rule** *(the main thread's ruling, 2026-12-29 17:25; the owner may veto it)*: each statement brings in what contradicts it, so the one flow that agrees with itself is none. A standing fitting that is stated once more (`overtaken`) and refused again, with everything now arriving from the other side, has nothing flowing past it in this step: its plain lines are shut (`PhaseActiveSet.turned`, called at the refused gate). No number is in it. Its stock is not touched, and nothing is booked.

**What the fitting shows.** With nothing arriving it keeps the gas that went over its liquid before the first refusal. The first form left it what the refused pass had booked: the tank's 94 % water at the energy of nearly dry gas. That came out at 407 K, and the held test passed with it.

**Counted** *(measured, the held test, outside Gradle)*: 106 passes for 68 accepted steps, none refused. The rule acts once: that step is accepted on the next pass, and no pass is made after it, for the gas over the liquid then weighs what the other side's does. So nothing is carried from step to step. The test's own figures: 1.651133 kg of water created, 12.970999 kg washed (main: 1.652256 and 12.971014).

**Tests.** `FittingVolumeTest.aRingWhoseWaterStandsComesToRest`: a tank and two fittings, the heavier one on either side; every node stays within 4 K and the ring keeps every mole. On the solver without the rule the ring came through as well, after 16 refused tries, so it proves the state and the balance, not the hold: that is the held test, back in the lane.

**Run**: the picks since `479b22363`, 2,316 tests, the held one among them. Only the known Chinese text fails (`SimulatorColumnsTest`), which waits for the translation commit.

## 19. The valve that raised its header to 50 bar, and the one that stayed shut (2026-12-30)

Both stood in the joined world on the plot (saves `joined-1301`, `joined-3501-2`).

| | Expected | What the law did | Cure |
|---|---|---|---|
| U-800's import, 21.5 bar before its dead-ended header | the header stands at 21.5 bar at most | the import's pipe passed 8.1 kg/s near the greatest speed, which reads as a line that holds its flow. The law asked what pressure would press 8.1 kg/s into the header, found some 50 bar, and gave the stock at that pressure: the header stood at 50.19 bar and the adsorbers' 22 bar product shut against it | nothing is given over the pressure the upstream line has at the valve in that cycle. The pressure a held flow needs is shown to the *void*: the line passes there, and that pressure is given from the next cycle on, or it stands, and what it stands at is all there is |
| U-300's and U-500's make-up valves, 50 bar before and 5 behind | the machine's flow passes | the machine had stood, its line read as one that holds its flow, and the stock ran out. When it drew again it got nothing, for the valve was empty; the law read that as a line that takes nothing and shut the void on it by 0.4 a cycle, down to 1e-7 kg/s | a line without a flow stands by itself only where the pressure shown to it says so. One that stands under the pressure given got no stock, and takes what it took |

- The branch that gave up to a tenth over the shown pressure, and without a bound where the line took less than it was given, is gone. A line that holds its flow is remembered by no highest pressure any more, but for the cycles its void is shut (a shut line shows nothing).
- Where nothing comes in, the stock leaves at the pressure it came in at (6099e9c31), also into a line that stands over the source by then: up to the stock of some cycles, and never at more than its source had.
- Tests: `aSourceBeforeADeadEndedHeaderNeverRaisesItOverItsOwnPressure`, `anEmptyValvePassesAgainWhenItsSourceIsBack` (law alone), `aHeaderNeverStandsOverWhatFeedsIt` (solver). The laws out of the two saves, a cycle on: the import gives at 21.50 bar, the make-up voids open to 0.46 and 0.050 kg/s.

### 19.1 The first cure bounded too low (2026-12-30)

`ca493a466` bounded the pressure given by the void's own, where the line held its flow: 3 of 12 in `CheckLoopLawTest` came to no rest, and the sour water of one unit trickled into U-700 (valve 14171: 1.20 bar given, from a line that could give 7.4 bar, .004 of .6 kg/s given; saves `joined-3006` to `joined-3616`). What the law does now:

- **The bound** is the higher of the void's pressure and that of the line's last node in that cycle, for a held flow; else the line's own law without flow. A law that loses more than the pressure it is read at is no bound: two vessels once had 1.4 bar taken for 9.9.
- **A vessel that fills** is told from a line that loses: slope times flow less twice the line's loss. A surge through a pipe once showed the void 18 bar where 7 were needed, and three valves in a row never settled.
- **The generator** gives the need and two cycles' rise over it, or all there is where the line took less than it was given.
- **Shut** also where the upstream line, without a flow, stands no higher than the downstream one does.

### 19.2 The empty line that read as a low pressure (2026-12-30)

No joined run had ever given an absorber solvent. Behind the valve of LEAN SOLVENT TO U-300 stands an empty pipe, then the flow valve of an absorber at 46.2 bar. The pipe shows the 1.01 bar it was built with until something passes; the law offered half way between that and its source, 29.3 bar, and stayed there.

- A line that never passed anything, and took nothing of what stood ready at a pressure, stands no lower than that. The offer climbs towards the source's pressure, never over it. Tests: `anEmptyLineBeforeAVesselUnderPressureIsNoLowPressure` (57.6 bar to 46.2: at the valve's set within eight cycles), `anEmptyLineBeforeAVesselUnderPressureIsFilledAndPasses` (solver).
- The review's marks had hidden it: a stream counted as made at a ten-thousandth of the unit's feed, which the first filling of the line gave. The solvent to and from each absorber and the rich solvent to U-600 now count at 95 % of their design flow, the acid gas at half of it.
