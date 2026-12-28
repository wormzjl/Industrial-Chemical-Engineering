# Limiting how far a hold spreads (plan)

2026-12-29. **Status: section 3 written (code and tests, not compiled, no test run); section 4 a study, its facts in section 6.** Owner, 2026-12-28: "the effect is propagating too far, how can you limit it",
then "Add both": the held-readings rule and the study of a split at one-way devices join the package that starts when the test world passes. The
held readings come first. They are pulled into the test world's package only if the joined world still trips after the valve rule of section 2.

Marks: **[M]** measured in the joined run of 2026-12-28 19:10 (the plant thread's log, read by the main thread); **[R]** read in the code at the
plant branch's 43016e835; **[D]** design direction, not designed; **[C]** candidate, not checked.

## 1. What happened [M]

One network of 136 nodes holds the hydrogen header, the three units' high-pressure loops and, through the let-down valves, their low-pressure
trains: valves and compressors do not split a network (corrected 2026-12-29: of the low-pressure trains only U-500's behind V-502; section 6). At tick 4,200 the feed valve of U-500's column was asked for 30.3 kg/s, more than its line
brought. The solve was cut off at its 45 s limit 19 times in 26 minutes; the first reached 3.0 of 20 s and no step size passed that instant.
From there: the held network's reactors read 0 kg/s of hydrogen; the oil pumps of the units stood; the
reactors booked effluent ahead of the held network (27 `AHEAD` errors); U-400's own network of 48 nodes was then cut off from tick 5,600.

## 2. Three layers

| Layer | Measure | Where |
|---|---|---|
| The solver's rule | A failed pass's last rung opens only a valve that shows it is short (`DeviceModes.openPumping` asked first); `openFailedRegulators`, which opens every regulating flow valve of the network, stays for a pass with no such valve [R] | built in the test world's package |
| The runtime | A held network keeps its last readings | section 3 |
| The network's size | A network ends at a one-way device | section 4, a study first |

Keeping the accepted steps of a cut-off solve would save work and not limit the spread; the shorter retry took its place (section 7).

## 3. Held readings

**The physics, or rather its absence.** A hold is the simulator's, not the plant's: nothing may happen in the plant because of it. Nothing moves
in a held network, so its last committed interval stays true for it until it is solved again. A pause is nothing; a feed that reads zero is something.

**Corrected: the meters of a held network do not read zero.** They keep their last reading [R], and did in the run of section 1 [M]: at tick
4,764, 564 ticks into the hold, K-401 still read 0.1918 m3/s and U-300's make-up 0.0630 kg/s. The zeros came from the units that ran on:
R-301, R-401 and R-501 read 0.000 kg/s of hydrogen beside feeds of 22.7, 33.0 and 26.5 kg/s, and X-801 a feed of 0. P-401 and P-501 still ran at 4,764
and stood at 5,364, after the network had committed again (4,225 to 4,700). [C], not traced: the reactors' hydrogen inlets close by the room in
accounts that hold several cycles' gas, and the meters then read a real loss. Same in U-400's stored run: held at 15,550 to 15,571, R-401 ran on,
its effluent account rose from 190 to 1,132 kg (EFFLUENT FULL), P-401 fell from 0.0368 to 0.0032 m3/s and stood at 16,001 [M].

### What the code does [R] (`runtime/fluid` unless named)

| Question | Answer | Where, at 37fab5adc |
|---|---|---|
| A held network's results | A round sets the graph and the last result only where a slice is accepted; a hold changes the status, the clock's retry and the solver | `IslandCoordinator.closeRound` 1090-1150, `hold` 1169 |
| A pipe's meter, a valve, a mover | The last solved interval; before the first, the sample of the network it was made from; else none | `PhysicalRegistry.pipeReading` 462-481 |
| A sensor | That value at the network's committed tick; UNAVAILABLE where nothing is known; NO_FLOW keeps the last temperature | `instrument/Sensor.read` 148-175 |
| A unit's channels (reactor, boiler, adsorber set) | The last cycle's page, until now at the online tick | `control/BuiltInInputs` 431, 499, 548 |
| Safe on no reading | A bad tag gives NO SIGNAL and the handle's fail action: VALUE, RELEASE or HOLD. A loop answers NO SIGNAL and keeps its last set | `control/ProgramRun` 365-395, 566; `ControlLaw.decide` |
| When a control scans | At its networks' commits, and at every cadence with a timer, a ramp, a totalizer or an equipment channel; the time was the engine's | `control/ControlDue`; `ControlLaw.run` |
| The engine's level law | Keeps its output while the reading's tick stands | `control/HoldLaws` 409 |
| A unit whose network's tick lags | A late network: the cycle waits. A held, parked or suspended one: the cycle ran on, against an account nothing entered | `IslandCoordinator.through` 838, `reached` 853; read by every unit's `portsThrough`, the stills, a heat recovery coil |
| The retry of that network | Plans from its own older start; an account changed past it is logged AHEAD | `ReactorCut.asOf` 180-192; `LoggedUnitCut.planned` 353 |

### The design (ruled 2026-12-29, option B)

1. **A unit waits for a held network that is still retried**, by the way it has for a late job: it is asked again every 100 ticks and at each booking, and runs
   the cycles it missed in order, each at its own tick. It runs on, as before, past a network nothing by itself brings on: suspended, a
   capability limit, parked on a reproduced phase hold, or at the top of the retry ladder (`unsolvable`: six failures of one tick, 3,100 ticks of
   waits at a cadence of 100 [computed]). One predicate says so (`IslandCoordinator.runPast`), read by `through` and `reached`. No new number, no saved field.
2. **A control acts once on a reading.** A program counts time by the oldest tick among its good readings (`ProgramRun.clock`): its timers,
   ramps, totalizers and searches stand while that tick stands. Its plain logic still answers a reading that moves. A tag without a good reading holds no
   clock up; a program that reads nothing counts the engine's time. A unit's channels now carry the tick of the unit's last cycle (`cycleTick`).
3. **What does not wait:** two networks joined by an exchanger alone. The free side goes on on the held side's last stream, and the heat in
   transit counts a stopped side already (`ExchangerCoupling.stoppedSide`).
4. **Display only:** a reading of a held network, or of a unit fed by one, carries `stale` in its row; a console's plant carries `held`
   (`ControlPublication`). No packet's form changes: both are entries of the snapshot's tag. A held reading keeps its value: its quality reads "Held" on the
   Tags table and the picked instrument, its bubble and its place in the values' strip are muted, and the hover says why. The Flowsheet page's status line, and a wall
   with no alarm to say, read "Part of the plant is held: its readings stand." (`ControlFlowsheetPage`, `ControlPanelScreen`, `WallViews`; renders `held`, `held-status`).

**Checked before the code:** the missed cycles take the late job's path; a certified network at a waiting unit's port stays certified, its
replay stops at the pending cycle as for a late job (`UnitCut.replayThrough`); a network not joined to the hold is not asked. By counters, waiting adds no job:
a port's slices end at the cycle ticks already. In the run that passed (`joined-short.txt`) the two lost jobs took 207 and 161 passes, 3.89 and 5.32
million state calls, and waiting changes nothing in them [M].

**Found by the first run** (2026-12-29) [M]: a cooling tower on a held basin sent 2,094 kg of make-up into its account against a bound of 617. It ran its 38 missed
cycles at one tick, and acted on its lines' wakes only after the last, so its resting make-up line replayed on the old plan through all of them. Every other unit acts after each
cycle; the tower does now (`TowerCut.moved`), and the account ends at 493.6 kg as before.

**Tests (they pass):** `HeldReadingsTest`: a held network's meter keeps its reading and its tick, and moves again with the first solve after
the hold; what reads it waits while it is retried and runs on after; a network never solved reads nothing. `ProgramRunTest`: a program's clock;
its timer and permissive stand with the reading and let go without one. `ColumnRunTest`: a column on a held feed books nothing past the feed's cycle, and runs on once no retry
passes. Three tests held the rule before it and were changed: `heldPortsDoNotFreezeTheColumn` (now `theColumnWaitsForAHeldPortAndRunsPastOneNoRetryPasses`),
`aHeldInletIslandStillReadsTheLevelOfItsSliceStart` and `aHorizonPassedBeforeItsDeadlineFiresWithACycleDueBehindIt`, which wait for the
retries to run out first.

**What it costs:** while a hold is retried, every unit at the held network stands with it, and with a unit the other networks at its ports.

## 4. A network that ends at a one-way device: the study [D]

**The physics.** Across a let-down valve with a large pressure drop (a separator at 130 bar into a drum at 8) the downstream side cannot push
back: the flow is set upstream, by the valve and its level control. A piston machine under its limits is the same. Such a device couples two
networks one way, so its flow can be handed over as a unit's effluent is, with no pressure answering back. That is what parts it from the
absorber's buffered boundary, which is two-way and gave this batch its family of faults.

In the run of section 1 the short valve stands in U-500's low-pressure train: split at the let-down valves, the hold stays in that train.

**What the study answers, before any plan:**
1. The criterion, from the device's own law and the fluid, with no new number: when its flow does not answer to its downstream node.
2. The hand-over: upstream solved first in the interval, the flow with its composition and enthalpy booked once by both sides; conservation exact.
3. What happens when the criterion stops holding in a run (the valve goes wide, the pressures come together): the two networks are one again.
4. What the upstream side does while the downstream network is held and cannot take the flow.
5. The other form, inside one solve: the Newton ordered by blocks at one-way devices, no change of the networks; compared on the same cases.
6. Cost by counters on the joined world, before and after; what of the saved state changes (networks are state, not facts).

The study is read-only and ends in options with numbers. Nothing of it is built before the owner has read it.

## 5. Rules that bind it

Works however a player builds: no layout tuned round an engine fault. Conservation of mass, energy and compounds exact. A numerical guard is a
rejected trial step, never a hold. Player inputs and network changes stay queued engine events. One build thread at a time.

## 6. The study's facts

2026-12-29, read at 37fab5adc; nothing run, nothing proposed. The six parts answer section 4's six questions. Paths are under
`src/main/java/com/wormzjl/icheme/`; a class name alone is unique there. **[M]** measured (a stored log of `tmp/hydrogen-unit/runs/`), **[R]** read in the code,
**[C]** here: computed. P1, P2: the pressures of a connection's first (upstream) and second (downstream) node. Read by a subagent; checked again by
the plant thread: the counters of the CUT_OFF lines, the AHEAD counts, the valve sets of the 136 nodes, the device rows and mode tests, what a replacement keeps.
Line numbers of `IslandCoordinator`, `ExchangerCoupling` and `LoggedUnitCut` are those before section 3's change, and so is "through answers true for a held island".

**Against section 1.** The 136-node network does not hold the three units' low-pressure trains. The sets of its CUT_OFF lines [M] name one let-down valve, U-500's V-502. U-400's four let-downs, with D-401 to D-406, are the separate 48-node network. Reactors, absorbers, adsorber sets and columns already divide the networks (question 6).

### 6.1 The criterion from the device's own law

Each connection with a device has two unknowns, its law flow and a head, and two rows [R]: the hydraulic row `(P1end - P2end - column ± head - loss(q))/scale` (StepEquations:1870) and the device's row (StepEquations:1872-1898). P2 always stands in the first. Where the second row fixes the flow or P1 without P2 or the head, the head takes up P2 and the flow does not see it.

| Mode (FlowControl:465) | Device row, StepEquations line | dq/dP2 at a fixed upstream state |
|---|---|---|
| `VALVE_REGULATING`, flow source (MASS_FLOW, VOLUME_FLOW, every planned source, a turbine's governor) | `q = target`, the volume target times the inlet stream's density; 1890-1892 | exactly 0 |
| the same, a fitted bypass's mixing valve | the mix's energy balance; 1891 | not shown 0: reads both legs |
| `VALVE_REGULATING`, PRESSURE source and relief (`PressureValve`) | `P1 = set`; 1890 | 0 in the row: the flow is what arrives upstream |
| `VALVE_OPEN` (NONE, ON_OFF open, FLARE, or a valve short of its set) | `head = 0`; 1893 | not 0: a plain resistance |
| `VALVE_CONFLICT` | orifice at a fixed opening; 1894 | not 0 |
| `CLOSED`, `INLET_WRONG_PHASE` | `q = 0`; 1896 | 0 |
| `PUMP_SUCTION_LIMIT` | `P1end = suction limit(Q)`, or q = 0; 1888 | 0 in the row |
| `MOVER_LAW` | the machine's law of Q, head, P1, inlet density; 1879 | not 0 through the head: small on a piston, large on a curve |
| passive pipe, check valve | no device row; a check valve is only a direction mask (PassiveNetwork:375) | not 0 |

- No valve's row holds its second node [R] (DeviceModes:367 says the same). There is no downstream-pressure regulator.
- **Energy.** A valve adds no work; the receiver gets the donor's enthalpy. A mover's work is `power(q, head, ...)` and goes to the receiver (StepEquations:1533-1541), so a compressor's energy depends on P2 even where its flow does not [R]. A turbine's work reads P2 directly.
- **Choke.** There is no choke law with a critical pressure ratio. The cap is `q = q_law (1+(q_law/q_cap)^8)^(-1/8)` (PassiveStepSolver:1713, 1734), `q_cap` = drawn density × smallest area × velocity limit, all at the end the flow leaves (StepEquations:918). The limit is the smaller of 100 m/s (IChemE:110) and the isothermal sound speed upstream (NetworkStreams:25). It applies to PASSIVE, VALVE_OPEN, VALVE_CONFLICT, MOVER_LAW and PUMP_SUCTION_LIMIT, not to a regulating valve (PassiveStepSolver:2730).
- The cap's effect [C]: d ln q/d ln q_law = 1/(1+r^8), r = q_law/q_cap: 0.996 at r 0.5; 0.5 at 1; 0.0376 at 1.5; 0.0039 at 2; 2.6e-6 at 5. So a wide-open line deep in its cap barely answers to P2, though never by exactly 0. The loss uses the density of the stream drawn upstream, with no expansion along the pipe [R].

d ln q/d ln P2 of a wide-open valve, turbulent, under its cap: -P2/(2(P1-P2)) [C]. Static columns and the line's other losses are left out.

| P1 to P2, bar | value | P1 to P2, bar | value |
|---|---|---|---|
| 138 to 6 | -0.0227 | 142 to 8 (V-502) | -0.0299 |
| 6 to 1.4 | -0.152 | 46.5 to 7 (V-301) | -0.0886 |
| 140.6 to 6 (V-401) | -0.0223 | 131 to 2 (V-501) | -0.0078 |

**Piston compressor.** `Compressor` is a `PositiveDisplacement`: delivered share = the smooth minimum of the slip line `1 - 0.004 v` and the relief line `10(1-v)`, v = rise over relief rise (PositiveDisplacement:32-40, 97). The relief rise is the lesser of `(r_max-1) P1` and the rise at which the motor's stated power is used up (FlowControl:185-196). There is no clearance loss, so no volumetric efficiency that falls with the ratio; only `PlungerPump`, a liquid pump, has one (PlungerPump:39).

| Case [C] | v | share | d ln Q/d ln P2 |
|---|---|---|---|
| 22 to 160 bar, r_max 10 | 0.697 | 0.9972 | -0.0034 |
| 22 to 160 bar, r_max 8 | 0.896 | 0.9942 | -0.50, at the knee |
| 22 to 44 bar, r_max 3 | 0.500 | 0.9980 | -0.0041 |
| 138 to 152 bar, r_max 1.5 | 0.203 | 0.9992 | -0.0089 |

At v = 0.90 the share is 0.988; at 0.95, 0.50; at 0.99, 0.10. Inside its limits a piston is never exactly independent of P2: the slip is there by design, so that the row is never singular (PositiveDisplacement:16-22). No single frame of the plant spans 22 to 160: that is three stages. A frame's default r_max is 3 (PhysicalFluidTopology:73); the r_max of the placed frames was not found in a log.

**What changes the mode.**
- Within a solve, at a converged pass (DeviceModes:87-152): a flow valve goes from regulating to open where its head is under -0.01 Pa (P2 too high) or its target is over the cap (129); from open to regulating where the open line passes more than the target (132, 158); to closed on reverse flow (128). A pressure valve opens or shuts likewise (144-149); a mover closes on reverse flow (111). Two regulators in one line: only the lower flow regulates (42-52); valves in series are ranked by `ControlConstraints.standing` (39).
- At a failed pass: `openForLevel` (242), `openStarved` (218), `shutReversed` (369), `openPumping` (385), `openFailedRegulators` (354), and `LineCapacity.throttle`, which lowers a target.
- Targets move only between slices (controls, port and shaft plans), except a gas blanket's, set each step.
- So a regulating valve stays P2-independent only while `head >= 0`: the test of the mode reads P2 at every converged pass.

### 6.2 The hand-over that exists today

**How it works [R].**
1. A unit's nozzle ends its line at a fixed node: a void (inlet) or a generator (outlet), with an account behind it (UnitCut:22-36). The compiler splits networks at every fixed node (NetworkReduction:61; PhysicalRegistry:414 for cut units).
2. At dispatch the outlet gets a `PortPlan`: mass target, moles, enthalpy, solids, tags, the bound `most` (PortPlan:36). `PassiveStepSolver.ports` (2516) sets the generator to that state and its MASS_FLOW valve to the target.
3. The rate is the last cycle's credit over one cycle while the account holds 1.25 to 2 cycles of it, else what brings it back there (UnitCut:48, 258-264); at most the account less 1e-6 of it (UnitCut:217; PortAccounts:38).
4. At commit `transfers` reads the island's boundary bookings and `settle` puts them on the account (UnitCut:356, 394).

**Booked once by both sides:** moles by component, energy, inert solids, tags. Crystals melt into the account with their energy offset (PortAccounts:203). The island's own booking is what the account is changed by, not the plan.

**How exact.** Account and island close by construction, to rounding. An overdraft is clamped at 0, logged OVERDRAWN and booked as a MINT (UnitCut:417-422; PortAccounts:144); back flow is credited (generator) or minted (void) (UnitCut:401-407, 423). Inside an island the ledger is audited to 1e-8 relative per component and 1e-6 for energy (StepObservations:293-294).

**The delay.** Cycles stand on one grid of 100 ticks (PortAccounts:21, 28), 20 process seconds at the default factor 4 [C]. A line's slice ends at the cycle tick (UnitCut:155), the cycle runs there once every port island is through it, and the outlet gives from that tick on. What arrives in one cycle so starts to leave in the next, behind 1.25 to 2 cycles of stock: 25 to 40 process seconds [C]. A running column's ports read at a fence of 0; a still's at 440 ticks (PortAccounts:32).

**What presupposes a unit with a volume, a cycle and saved facts:**
- the account (`DesalterUnit.Held`), a fact. It absorbs the difference between plan and booking, the valves' deadband, and replays;
- the outlet law, which is written on the account's content and the last credit; `room` (question 4);
- the cycle, its scheduler kind and `cycledThrough`; the dated logs `asOf` and `rate` (LoggedUnitCut:196, 228), saved as the unit's state;
- the port identities, four slots a unit (`UnitPorts`), and the node pressure, a set of the unit or a player.

**What does not:** `PortPlan` and `PassiveStepSolver.ports`, the EXCHANGE boundary booking, the arithmetic of `PortAccounts`, the growth of a compound list (UnitCut:335). `ScheduledTransfer` is a second path: rates of moles, energy and solids into a node, or a withdrawal, inside the balances. Its records carry no tags.

**Order among islands.** There is no declared order and no upstream-first pass [R]. A round admits every ready island and commits together (IslandCoordinator:1006-1057, 1091). What exists are three waits, all on committed ticks:
- `ExchangerCoupling.coupledThrough` (171): each partner has committed through this island's committed tick. Two-way, so partners run side by side and read each other one slice old;
- `Ports.ready` (IslandCoordinator:365; UnitCut:140): the unit's cycle has run through the slice's start, and that cycle waits for its islands (`through`, 839). In effect inlet line, cycle, outlet line, but one cycle apart and not within one interval;
- `Shafts.sourceReady` and the shaft fence (IslandCoordinator:1030, 465).

### 6.3 Merging and splitting while running

- **Path [R].** Every change is a queued event: a fence on the touched islands, alignment at its tick, then `PhysicalRegistry.apply` compiles the touched part and `TopologyChange.topology` (70) replaces the islands with new ids. Joining and splitting are the same operation. Compile and mint run on the server thread.
- **Carried over always:** each vessel's contents to the bit (TopologyChange:103), filter cakes (137-144), other fences, ticks, the largest cadence.
- **Fittings:** one that joins the same runs on the laws last run keeps its content to the bit; any other is filled by a balance and the fill is a MINT record (`LineCarry`:21-28; PhysicalRegistry:785-791).
- **The last interval** (flows, modes, endpoint) goes over only where the new island has the same lines as one original (`sameLines`, TopologyChange:105-118). A merge or a split has other lines, so it starts with none.
- **Lost in every replacement:** the certificate and its streak, the retained solver with its LU storages. The first slice is one tick, doubled per accepted slice back to the cadence (TopologyChange:128).
- **For the solver's state?** One case found: the compound list. A unit's outlet that must give a compound the island lacks queues the device again at its next revision (UnitCut:219, 335; LoggedUnitCut:396); reactions that make one do the same (runtime-engine.md, "Island compound sets"). Integrity's fouling steps also restate a heat side (PhysicalRegistry:746-755). No path was found that recompiles for a valve mode, a pressure or a flow; a hold replaces only the retained solver (IslandCoordinator:1198).
- A list only grows while its island lives; a split island forms its list anew from its contents (PhysicalRegistry:832-866).
- `NetworkReduction.pruneDeadEnds` and `atRest` read structure or states but do not change membership in a run.

### 6.4 When the downstream side cannot take

- **Account room.** `room` = `clamp(2 - m/(r × 2 cycles), 0, 1)`, r the larger of the arrival and gift rates over 400 ticks; 0 where nothing moved in that window (LoggedUnitCut:253-260).
- **Reactor.** The cycle takes only `share = room(EFFLUENT)` of its feed, hydrogen and quench and says EFFLUENT FULL (ReactorOperation:657-661). The inlets' accounts then fill, their own room falls, and the inlet valves' targets fall with it (ReactorCut:314-320). Back-pressure so reaches the upstream line as a lower set flow, over cycles. The purifier and desalter use the same `room` (PurifierCut:208; DesalterCut:162).
- **Held island.** `through` answers true for a held, parked or suspended island (IslandCoordinator:841), so units and lines go on past it. Its outlet account fills by the rule above. Its retry then plans from its own older start: a reactor's composition read there is logged `AHEAD` (ReactorCut:183-191). The log keeps up to 6,000 ticks for it (LoggedUnitCut:33, 494).
- **[M]** `AHEAD` lines: 27 in joined-final.txt, 5 in joined-short.txt, 3 in u400-short.txt.
- **A device without a vessel** has none of these: no stock, no `room`, nothing to hold what the upstream booked while the downstream stands. The nearest existing thing is the upstream vessel (the separator), whose level rises if the valve's flow falls. A junction's buffer (0.05 s × factor at the cap flow, PassiveStepSolver:63) is no inventory. Heat in transit of an exchanger is a booked debt between two islands, energy only (ExchangerCoupling:26).

### 6.5 Ordering inside one solve

- **Factorisation [R].** One sparse matrix for the whole island. `SparseLuSolver`: from 128 unknowns up reverse Cuthill-McKee on the symmetrised pattern, below that the natural order (SparseLuSolver:237-263); then `UpLookingLu` with row pivoting. RCM starts anew on each disconnected part. No block-triangular form, no per-part factorisation, no tearing, no order by pressure level was found in `science/fluid`. The banded solver under `column/v3` is the column's.
- **What is per part already:** only the start. `BalanceStart` solves each coupled set of junctions by itself, ended by vessels, fixed nodes and shut lines (`CoupledSet`). `pockets` and `couples` (PassiveStepSolver:2744) already read a regulating valve as not coupling the pressures of its ends, to find singular pockets and not to order the solve.
- **Convergence is global.** The norm is the largest absolute residual of all rows (SparseNewton:99, 416) against 1e-9 (PassiveStepSolver:73); the step length alpha is one number for all unknowns (SparseNewton, `maximumStep`), as is the backtrack. The equation gate takes the largest residual of the island against 1e-8 (PassiveStepSolver:1163-1179).
- **A mode change acts on the island:** one active-set change per pass, then the whole system is solved again. `openFailedRegulators` opens every regulating flow valve of the network not yet opened in this solve (DeviceModes:354-360); `openPumping`, asked first, opens only those whose inlet stands under their outlet, wherever they are (385-394).
- **A refused step is refused for all.** A failed pass throws for the island (PassiveStepSolver:887); the interval halves the one step size (PassiveIntervalSolver:485-504). The state-change test takes the largest change over all vessels against 5 % (25, 712-722). After 20 refusals in a row the interval fails; past the 45 s job limit the job counts as no result. A hold commits none of the island's accepted steps.

### 6.6 Cost by counters, the cut points, the saved state

**CUT_OFF jobs [M], state calls per pass [C].** The logs give no pass or state counts for accepted jobs, so these are the counters of failing jobs only.

| Log | Island, nodes | Jobs | Passes (failed) | State calls | Per pass (range) |
|---|---|---|---|---|---|
| joined-final | 11471, 136 | 13 | 2,462 (788) | 55,995,525 | 22,744 (18,427 to 32,309) |
| joined-final | 11472, 48 | 6 | 888 (442) | 19,707,466 | 22,193 (20,061 to 28,235) |
| joined-short | 11474, 136 | 1 | 207 (60) | 3,893,058 | 18,807 |
| joined-short | 11484, 136 | 1 | 161 (54) | 5,319,381 | 33,040 |
| u400-short | 1936, 48 | 1 | 138 (63) | 3,653,839 | 26,477 |

A pass at 136 nodes costs as many state calls as one at 48, in failing jobs. Both joined-short holds ended after 100 ticks. The first job of joined-final reached 3.0 of 20 s with 3 steps accepted and 6 refused; that of the 48-node network 6.58 s with 12 and 12.

**Units alone [M]**, summed over the `unit_run` lines; the logs do not say whether successive lines overlap. The joined logs have no such lines: `nodes=` stands there only in the `TRACE hold` lines, so accepted solves of the joined networks are **not found**.

| Log | nodes/pipes | solves | substeps | rejected |
|---|---|---|---|---|
| u300-short | 28/27; 26/26; 10/9 | 312; 335; 328 | 943; 947; 908 | 6; 3; 0 |
| u400-short | 48/50; 29/29; 10/9 | 195; 198; 197 | 695; 549; 545 | 50; 5; 0 |
| u500-short | 74/75; 37/38; 10/9 | 402; 424; 417 | 1,204; 1,235; 1,165 | 37; 11; 0 |
| u800-short | 7/6; 6/5; 2/1 | 22; 34; 41 | 54; 90; 111 | 0; 0; 0 |

**What the two networks hold.** Pipe ids matched to devices by their set values in the CUT_OFF `sets=` lists [M] and the rigs [R]; the match is mine.
- *136 nodes:* U-800's header, raw gas and purges; the three make-up trains (8 frames, spillbacks at 56.7, 159.6 and 159.6 bar); the lines from each absorber through K-301, K-401, K-501, K-502 to the reactors; and all of U-500's cracking side: D-503, V-502, D-504 at 8 bar and the oil line to the column T-501.
- *48 nodes:* U-400 from R-401's effluent: D-401, D-402 (relief at 145 bar), V-401 to V-405, D-403 to D-406.

**Let-down valves** (levels: source VOLUME_FLOW, set by the level controller; design pressures from `HydroUnit`:86-97, `HydroResidueUnit`:78-92, `HydroCrackerUnit`:83-118)

| Valve | From, to (bar) | Source | Network |
|---|---|---|---|
| V-301 | D-301 46.5, D-302 7 | VOLUME_FLOW | U-300's effluent side, not in the 136 |
| V-401, V-402 | D-401 140.6, D-403 6; D-402 138, D-404 6 | VOLUME_FLOW | the 48 |
| V-403, V-405 | D-403, D-404 6, D-405 1.6 | VOLUME_FLOW | the 48 |
| V-404, FLASH GAS, OFF GAS (U-400) | 6 to 1.4 (overhead); 6 and 1.4 to the edge | PRESSURE | the 48 |
| V-501 | D-501 131, D-502 2 | VOLUME_FLOW | U-500's treating effluent, not in the 136 |
| V-502 | D-503 142, D-504 8 | VOLUME_FLOW | the 136 |
| V-503 | D-503 142, K-501's suction 130.4 | PRESSURE | the 136 |
| FLASH GAS (U-500) | D-504 8, the edge 3 | PRESSURE | the 136 |
| MAKE-UP HYDROGEN (three) | trains 56.7 / 159.6 / 159.6, loops 54 / 152 / 152 | MASS_FLOW | the 136 |
| MAKE-UP SPILLBACK (three) | the same, back to the header 21.8 | PRESSURE | the 136 |
| HYDROGEN PURGE (three) | 46.4 / 138 / 130.4, about 23 | MASS_FLOW | the 136 |

**Compressors** (all `Compressor`, MOVER_LAW, set flow by the motor): make-up stages behind the header at 21.8 bar: U-300 34.0, 56.7; U-400 and U-500 40.5, 80.2, 159.6 [C, from MakeupTrain:41-65]. Recycle: K-301 46.4 to 54, K-401 138 to 152, K-501 130.4 to 142, K-502 142 to 152.

**The water lines of N5** (planned, 2026-12-29, not built: `TEST_WORLD_TREATING_PLAN.md`, section 10) add these one-way devices [C]

| Device | From, to (bar) | Source | d ln q/d ln P2 |
|---|---|---|---|
| Sour water level valves of D-301, D-402, D-501, D-503 | 46.5, 138, 131, 142, to 1.8 | VOLUME_FLOW | 0 while regulating; wide open -0.020 at D-301, -0.007 at the others |
| Wash pumps P-302, P-404, P-503, P-504 (plunger, set flow) | 5, to 49, 141, 133, 143.5 | MOVER_LAW | -0.0008 at P-302, -0.0021 to -0.0023 at the others: the slip alone |
| D-702's make-up and excess valves | 4 to 1.2, 1.2 to the edge | VOLUME_FLOW | 0 while regulating |

P-702 and P-403 are centrifugal: no one-way devices by their law.

**Where the 136 would part.** At let-down valves only at V-502 (with D-504's gas and oil lines behind it). Its other parts hang together through the header, the trains and the purges, so parting them needs cuts at compressors, make-up valves, spillbacks and purge valves. A spillback returns gas to the train's own suction, so header and train couple both ways round a frame. The node count on each side of V-502 is **not found**: no log lists nodes.

**Heat crosses the cuts.** D-504's oil goes through the tubes of E-506, whose shell carries the cracked effluent ahead of D-503 (HydroCrackerRig:310, 332). V-501's oil goes through E-505 on the treated effluent (300-301), and D-302's oil through an exchanger on U-300's effluent (HydroDieselRig:197, 214). A cut there leaves a two-way heat coupling between the two networks; `ExchangerCoupling` carries such pairs.

**Saved state.** Networks are state: format 61 (FORMATS.md:12), read only by a build of that format, else rebuilt from the facts.

| Section | Holds |
|---|---|
| Facts of an island unit (FluidFacts:941-955) | dimension, package, compound list; per vessel volume, level height, moles, energy, T, P, phase amounts, solids, tags; filter cakes; a certified island's drift |
| Facts of the topology unit | registrations with controls and set points, ledger totals, every cut unit's accounts, heat in transit |
| State of an island unit (FluidCheckpointCodec:29-49, 751) | node ids, elevations, kinds; pipe ends, sections, controls; junction states; the last interval with its end flows; status, fences; certificate signature and base graph; from format 57 the streak and port reads |
| Core index (748) | island id, revision, generation, clock, cadence, certificate summary, pack reference |

Vessel facts are grouped by island but keyed by vessel id; on a rebuild the islands are compiled again from the registrations (FluidFacts:1133). A junction's content is state. No saved field holds a boundary at a valve, and none holds material in transit between two networks; only heat has one.

## 7. The study's answer: no split is built (main thread, 2026-12-29; open to the owner's veto)

- **Section 6 corrects section 1.** The 136 nodes are held together by the header, the make-up trains with their spillbacks and the purges. A cut at one-way valves parts only V-502.
- **Section 3's rule (N1) changed the question.** A hold now pauses every network joined to it by units, split or not, so a split no longer limits how far a hold reaches.
- **A cheaper retry is not shown.** A failing pass costs 22,700 state calls at 136 nodes and 22,200 at 48. A split would bring three new failure modes: material in transit as a saved fact, an order among networks, and joining
  again when a valve stops regulating.
- **The lever is how often and how long a network holds**: U-400's hold (N3, `NETWORK_FAULTS_REVIEW.md`, section 18). Keeping the accepted steps of a cut-off job is off the list: its retry runs the ticks it had passed (`986553ff0`).
- **Taken up again only** if accepted jobs of the joined network come near the job limit. The joined run with the water lines (N5) prints their counters once: passes, state calls, the share of the 45 s used.

## 8. What the joined network's jobs cost (from the stored logs, 2026-12-29)

*Measured*, the third joined run (`82e5e39ee`, before the cures of sections 22 and 23). Test runs stood beside parts of it, so its seconds are too high by an unknown part; its passes and state calls are not. Each network
between two rebuilds prints its longest accepted job once.

| Ticks | Accepted jobs of the network (232 to 286 nodes) | Longest, s | Share of the 45 s | Passes, failed | State calls | Steps accepted, refused | Slice, s |
|---|---|---|---|---|---|---|---|
| to 700 | 17 | 7.6 | 0.17 | 163, 51 | 2.16 M | 13, 12 | 0.2 |
| 700 to 2,200 | 71 | 9.2 | 0.20 | 105, 24 | 1.53 M | 5, 3 | 12.8 |
| 2,200 to 3,100 | 16 | 24.6 | 0.55 | 37, 14 | 2.46 M | 5, 2 | 20 |
| 3,100 to 5,400 | 46 | 36.2 | 0.80 | 64, 0 | 1.97 M | 14, 1 | 2.8 |

- **Cut off:** 14 jobs of this network in the third run, all from tick 3,300 on, at 2.3 to 4.2 M state calls; 7 in the fourth (`058d1531d`: slices from 3,100, 3,800 and 7,900), at 3.5 to 3.7 M. So the limit lies near 2.3 to 4.2 M calls.
- **After 10,000 there is nothing to read.** The third run's large network books no job after 5,335: the line is printed for a network's life, and it stood cut off. The fourth ended at 8,950 without the line.
- **The 136 nodes before N5 have no such line.** Its logs count the whole world: 1.8 to 3.3 M state calls and 74 to 105 passes per 100 ticks while units come up (`joined-train-2`, `-3`), 0.6 to 1.5 M per **1,000** ticks after 12,000.
  Of single jobs they hold only those cut off: 19 in `joined-final`, 2 in `joined-short`, at 2.8 to 5.6 M.
- **State calls per pass**, over all passes of the cut-off jobs: 22,600 and 25,000 at 136 nodes, 64,200 and 60,300 at 286. Twice the nodes cost 2.6 times as much a pass. The longest accepted jobs at 286 took 17,900: with fewer Newton steps a pass.
- What would show rest: the same line per 1,000 ticks, not per network. One changed line in `ReactionReviewWorld`; not made.

## 9. Facts for a tank as a cut unit (no design, 2026-12-29)

**The pattern: the gas purifier**, the smallest unit on `LoggedUnitCut`. *Read* in the code.

| Part | Purifier | A tank |
|---|---|---|
| Ports, their identities, their fixed nodes | `UnitPorts.Kind` with one enum of nozzles and one function for their pressure (`PurifierCut` 24-95) | the same: inlets as voids at the tank's pressure, outlets as generators |
| Line side: plans, bookings, dated logs, waiting for a held network, replays | `LoggedUnitCut` (523 lines), `UnitCut` (498), `PortAccounts` | **unchanged** |
| What it states itself | `intake`, `entry`, `empty`, `always`, `operation` (abstract in `LoggedUnitCut` 126-146) | the same five; `intake` is the gate of a full tank |
| Facts | `PurifierUnit` (174), `PurifierFacts`, a map in `WorldTopologyLedger`, a section in `FluidFacts`/`FactsSection` | accounts and one holdup; appended to the facts, so a new facts number |
| Cycle | `PurifierOperation` (601), most of it the bed model on a worker | arithmetic on the server thread, as `TowerCut` |
| Block and screen | shape, registration, page column, tile, sounds | `EquipmentShape` has storage tanks and spheres (its `Kind#storage()`), registered as network vessels; the new kind would take their shape or a drum's |

**Files.** The purifier's step 2 changed 37 files of `src/main/java` by 1,180 lines, four of them the unit itself; 41 name it today. A tank needs no table, no job type and no material: some 30 files, 600 to 700 lines *(inferred)*.

**Three facts that bear on the form**
1. **`UnitCut.outflow` is no tank's law.** It gives the last credit over one cycle and keeps 1.25 to 2 cycles in the account: 25 to 40 s of process time. A tank's stock is minutes. Its volume, its level and its full and dry ends are new.
2. **An outlet that gives at the rate of what comes in fits the sour side alone.** There a receiver (D-701) stands behind it. On the wash side the pumps set the flow. `PortPlan` can say "what the line takes, at most what the tank holds over the
   slice" (`massTarget` = `most`); no unit uses it so today.
3. **Sour water is let down from 46 to 142 bar and flashes.** A tank at 1.2 bar gets gas with it. It needs a gas outlet and a pressure of its own, or a small flash drum of the network before it.

**Where they would stand** so that no water line joins two units:

| Form | Sour water | Wash water | Tanks |
|---|---|---|---|
| One a unit | before the header: U-300 0.72 kg/s, U-400 2.83 (D-402, D-406), U-500 2.89 (D-501, D-503) | before the pumps: 0.72, 1.80, 2.88 | 6 |
| One tank with a nozzle a unit | five inlets, in the place of D-701 | four outlets, in the place of D-702 | 2 |

In the second form a line ends at its own nozzle, so the header goes and each unit's line runs to the tank. Both forms leave the hydrogen network as it is (136 nodes).
