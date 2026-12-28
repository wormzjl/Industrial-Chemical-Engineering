# An absorber's gas side as part of the network (plan)

2026-12-27. **Status: planned, not built.** Owner, 2026-12-27: "After it passes" — this package starts when the test world passes on the make-up
programs, not before. Written by the main thread from a read-only design study (a subagent, at batch tip 483b972f5).
**[R]** read in the code, **[D]** design reasoned and not built, **[C]** candidate, not checked. The main thread checked seven of the [R] facts itself
(the aims, `inletTarget`, `ReactorCut.pressure`, the tower's exchange in the rows, `Overhead.NONE`, `outletRate`, `UnitCut.outflow`); the thread that
builds reads each one again at its step. Paths are under `src/main/java/com/wormzjl/icheme/`.

## 1. The physics

A real recycle loop (compressor, reactor, exchangers, cold separator, amine absorber, compressor suction) is one gas space. Every item is a passive vessel
or pipe and the pressure differences are friction. The absorber holds no pressure of its own: gas enters the bottom and leaves the top a few tenths of
a bar lower, and what flows through is what the compressor circulates. Hydrogen used up lowers the whole loop together; a surplus raises it together. A
pressure controller anywhere in the loop therefore tells both, and lets make-up in.

## 2. What the mod does, and the faults it made

A column's ports are boundaries of the network at a pressure fixed at the start, with accounts between the network and the column's cycle.

| # | Fault | Mechanism |
|---|---|---|
| 1 | A treated gas whose line takes less fills the outlet, then the inlet (S45) | Room = capacity - held (`runtime/fluid/ColumnOperation.java` 1847-1855); a full outlet cuts the gas taken (`science/plant/column/ColumnCycle.java` 565-571); the rest waits in the inlet's account. Two stores in series stand where one pressure should **[R]** |
| 2 | A shut outlet stays shut | The room is round-off, so the make is, so the rate is at most twice that. The `least` branch cures it under 0.1 % of the design only **[R]** |
| 3 | The separator ahead is pinned | The inlet is a void at a fixed pressure behind a wide-open valve (`ColumnOperation.java` 2442-2448, `ReactorCut.MOST_INTAKE`). Measured: T-401 held a drum at 138.1 bar that a program wanted at 144.5 |
| 4 | A full outlet starts again from nothing (T-502, 1,300 ticks) | `giveRate` = last make x clamp(held / aim, 0, 2) (`ColumnOperation.java` 2531-2541, `science/plant/port/PortAccounts.java` 269-273), and a full account makes only what left **[R]**. Why 1.5 a cycle and not 2, and why 8 cycles were held where 4 are coded, is not confirmed: the phase of the line's slices, and `buffers` taking the largest recent rate **[C]** |
| 5 | Make-up on pressure cannot work | A shortage shows only behind the absorber, a surplus only ahead of it. Measured on U-300 with the suction held at 46.4 bar: 0.461 kg/s of make-up against 0.053 used, 0.457 kg/s through the separator's relief. `GasPocket` ends at the port (`science/fluid/network/GasPocket.java` 107) **[R]** |

To check when the package starts: 0.461 kg/s in against 0.053 + 0.457 out does not close. The vent may carry other gas, or the loop was still falling.

## 3. Facts the design rests on

**Column ports.**
- Each inlet is a VOID and each outlet a GENERATOR on the port lane at a registered pressure (`runtime/fluid/FluidWorldAuthority.java` 1894-1907): the design's estimate (`runtime/assembly/ColumnStarts.java` 98-103), moved once by the first table (`ColumnOperation.java` 1126-1169), never again **[R]**.
- Aims: feed 6 cycles, an absorber's gas 1; buffers 24, an absorber's gas 4 (`ColumnOperation.java` 64-75). One cycle is 100 ticks, 20 s of process time **[R]**.
- The port valves carry `COLUMN_SENSOR` and a mass target (`science/fluid/network/PassiveStepSolver.java` 2446-2516); no controller of the player's may take them **[R]**.
- The cycle: `ColumnCycle.contact` (551-598); shares from `SplitTable.meet` (358-376); bottoms = all that came in less the treated gas, exact **[R]**.
- An absorber is a unit with a SOLVENT station (`ColumnOperation.java` 2264), and by its equipment `Overhead.NONE`, "no condenser" **[R]**.

**The reactor is no precedent.** It is a cut too (`runtime/fluid/ReactorCut.java` 12-34): effluent a generator at the outlet set, feed and hydrogen
voids at set + drop (102-110), the inlet following the bed's drop in 0.2 bar steps (280-297). It passes mass with one or two cycles of lag
(`UnitCut.outflow`, 258-264) and pins the pressure at both ends **[R]**. The purifier is a third such cut (`PurifierCut.java` 81-89).
A heat exchanger's side is a pipe with a `HeatLaw` and holds nothing (`science/fluid/network/HeatLaw.java` 3-10): it passes pressure **[R]**.

**Exact books for a change of contents.**
- `SoluteExchange` (17-39, 72-110): once an interval at its start, on a vessel's stock, one `SOLUTE` transfer **[R]**.
- Closest, the cooling tower: an exchange on the stream that ARRIVES at a vessel's spray port, inside the Newton rows (`StepEquations.java` 1455-1468), repeated in the exact reconstruction (`ConservativeTransport.java` 283-286, 360, 427-428), booked as `ATMOSPHERE`; the emptying case at 865-868; component masks in `PassiveStepSolver.java` 1401-1402, 1421-1422 **[R]**.
- A vessel may carry a slice input "set at dispatch and never saved" (`PassiveNetwork.java` 309-317) **[R]**.

**A solve.** `ColumnSolve.Job.absorber` takes a gas and a solvent pressure (142-144); the engine passes the registered ones (`ColumnOperation.java`
2314-2326). `DriftBands` (28-57) has throughput, solvent ratio, loading, composition and enthalpy, and **no pressure band**; the acid gas limit is read
from partial pressure. Solves stand 600 ticks apart (`ColumnOperation.java` 99) **[R]**.

**Rest.** Material booked at a node its island owns ends a certificate, unless its kind is a rate: VENT, SPILL, ATMOSPHERE, SOLUTE
(`runtime/fluid/IslandCertificate.java` 136-140, 167-173). A resting port island wakes when a plan moves by over 1e-3 (`IslandCoordinator.java` 594-629) **[R]**.

**Formats.** State 61 (a mismatch drops the state), facts 37 (append-only), `icheme-53`. A port-lane device must be a void or generator with one port
(`PhysicalFluidTopology.java` 189-192): this is widened **[R]**.

**Sizes** (12 m of tray section assumed) **[D]**: T-302 9 m3 at 46.4 bar, 260 mol/s, about 16,000 mol, 3 cycles. T-401 38 m3 at 138 bar, 955 mol/s,
195,000 mol, 10 cycles. T-502 21 m3 at 130 bar, 1,000 mol/s, 103,000 mol, 5 cycles.

## 4. Options

| | X. The gas space is a vessel of the network | Y. Ports stay, their pressures follow | Z. The gas leaves as a reactor's product does |
|---|---|---|---|
| Rule | One closed vessel replaces the gas inlet's void and the treated gas's generator; the solvent acts on the gas that arrives | Inlet void at the outlet line's pressure + drop; the outlet gives what the last cycle took | Each cycle's credit flat over the next (`UnitCut.outflow`); a full account gives its stock over a cycle |
| Removes | Both gas accounts, `GAS_CYCLES`, `GAS_INLET_CYCLES`, `OPEN`, PRODUCT_FULL and LOW_LINE for a treated gas, the room pass for it | The fixed pin, most of `giveRate` for a gas | `giveRate` for a gas |
| Cures | 1 to 5 | 3 in part | 2 and 4 |
| Weak point | A larger, stiffer island; condensate in the vessel | Two islands coupled with a cycle of lag: loop gain 3.5 to 6 for U-300, it must be under 1; a relaxation tuned to a layout | The separator stays pinned; two gas spaces |

**Chosen: X.** The gas space has a volume and a pressure, and the engine gives it neither today. X deletes special cases; Y adds a tuned one.
**Z is built now**, as the small cure of fault 4 for the test world (the column thread's `GAS-OUTLET` insert), and X's step 4 removes it again.

## 5. Option X

**Which columns [D].** A column with no condenser (`Overhead.NONE`) and a liquid feed on its top tray has one open gas space from its gas nozzle to its
top nozzle. Read from the equipment; no compound, unit or service is named, and a lean-oil absorber is covered. A column with a condenser keeps its
ports: its top vapour is made inside it and leaves a receiver.

**Structure [D].**
- A closed vessel of the shell's gas volume, with the gas nozzle and the top nozzle as its two ports. The trays' drop is the inlet connection's resistance.
- The two gas valves are plain valves, open both ways unless the player sets them. `GasPocket` then walks through with no change.
- Each cycle the unit plans a slice input on the vessel from `SplitTable.meet`: per component the share of the arriving gas that is kept, what the
  solvent gives per mole of gas (water, stripped gas), and the treated gas's energy. Arriving liquid goes to the sump.
- What the solvent takes goes to a station account through a boundary kind of its own, moles and energy exact; the next cycle makes the bottoms from
  that account and the solvent, as `contact` does now.
- **On the arriving gas, not on the vessel's stock:** a step once a cycle would let raw gas mix with treated gas between steps, about half a cycle's
  inflow over the hold-up: 17 % untreated in T-302, 5 % in T-401, where the outlet holds ppm today.

**Pressure [D].** The table is solved at the vessel's pressure. A PRESSURE band joins `DriftBands`: 5 %, standing 6 cycles, against the table's own top
pressure. The solvent inlet and the rich outlet follow the vessel through `PortPlan.pressure` in 0.2 bar steps, the reactor's mechanism. Far from the
table the shares extrapolate with the off-table notice and a solve is asked; never a hold.

**Cases [D].** An empty loop: the vessel fills with the loop, and until the first table every share is 1 (no sequence). A compressor behind: it draws
the vessel's and the separator's gas at once. The gas line shut: the vessel stands, the separator rises to its relief, as in a plant. Backflow passes
with no contact. The rich outlet blocked: the solvent is cut and the gas passes untreated, with today's notice. Low pressure at a start: the rich
solvent cannot leave until the tower stands over its flash drum; the sump fills, then drains. Flooding is a notice and a higher drop, no cut of the gas.
Condensate that forms in the vessel drains to the sump at the interval's start: **the least proven part.**

**Formats [D].** Facts 37 gain a station name and a port class, appended. State is dropped and rebuilt. On Stop the vessel stays as a held island of
one node: its gas is never discarded. The protocol is probably unchanged **[C]**.

**Rest and cost [D].** The new kind joins the certificate's rate kinds; the shares wake an island only when they move by over 1e-3; two drifting
accounts leave. Per absorber: one vessel more, two fixed nodes fewer; two TP flashes fewer per moved outlet plan
(`PassiveStepSolver.java` 2466-2489); one Newton solve on the union of two islands in place of two.

## 6. What it gives the make-up, and what it does not

- The sensor goes on the separator. `HoldLaws.fill` then reads separator, tower and the lines to the suction as one pocket; at U-300's 1.40 kg per bar
  a surplus of 1 bar is used up in 26 s of process time **[D]**. S49's loop of two vessels stood 0.18 % over in 11 decisions; with an absorber in the
  loop it is not proven.
- **The reactor stays a cut.** The loop floats between the reactor's outlet and its inlet and cannot rise over the reactor's outlet set: 50 bar against
  47 in U-300 (`testworld/HydroUnit.java` 78-93). The make-up on a compressor's discharge reaches the separator only through the reactor, one or two
  cycles later. The whole loop is one gas space only when the reactor has the same element: an item of its own, for the owner.
- A purifier in a loop splits it the same way; the rigs have none since package T.
- U-300's purge valve holds the separator at 47 bar (`testworld/HydroDieselRig.java` 222): the make-up's set is under it, and under the relief.

## 7. Rulings on the study's questions (main thread, open to the owner's veto)

| # | Question | Ruling |
|---|---|---|
| 1 | The tower's gas volume | The real shell volume: 3, 10 and 5 cycles of gas in T-302, T-401, T-502 |
| 2 | The pressure band | 5 % |
| 3 | The liquid ports | They follow the tower's pressure, so a lean pump feels the real head |
| 4 | The two gas valves | They become the player's own and can be throttled or shut |
| 5 | A surge inside a cycle | One cycle of too much take is accepted; the books stay exact |
| 6 | The reactor | A cut for now; the same element for it is an item of its own, put to the owner when this package is proved |
| 7 | Running absorbers in older saves | No converter (the mod is not released): the state drops and is rebuilt; the package says what a running absorber of a 0.46 save does at a load, and no gas is lost |
| 8 | Option Z first | Yes, now, as fault 4's cure for the test world; X's step 4 removes it |

## 8. Steps, each a commit that compiles

1. **The contact law**, pure functions from `SplitTable.meet`. Tests: equal to `ColumnCycle.contact` at the planned gas to 1e-12; an untreated table is the identity; liquid goes to the sump.
2. **The network element**: port class, slice input, rows, reconstruction, boundary kind, component masks, the emptying case, tags, the certificate's kind. Tests: books close; the pressure follows both ends; no flow; backflow; a fill from empty; arriving liquid; `GasPocketTest` walks through. Every stored reference stays to the bit, since no graph holds a contact yet.
3. **Topology and facts**: the vessel device, start, stop, the held state. Tests: `ColumnSuspensionTest`, `FluidFactsCompatTest`.
4. **The column on the vessel**, and the special cases removed (section 4's list, and Z). Tests: `AbsorberCycleTest`, `AbsorberRunTest` (three of its tests are written again for the new physics), `ColumnTagsTest`, `IslandCertificateTest`.
5. **Pressure**: the liquid ports follow, the solve at the vessel's pressure, the PRESSURE band. Tests: `ColumnSolveAbsorberTest`, `ColumnCycleTest`.
6. **Views, alarms, instruments, `en_us.json`** (the `gui-creation` skill first).
7. **Rigs and documents**: the sensor on the separator, `PressureFillLawTest` with an absorber in the loop, the three units on the pressure law, `FORMATS.md`, the code guide, the review.

Gates: direct calls first; then `select`'s picks; the column game tests; U-300, U-400 and U-500 alone and joined, with the mark that no relief passes
gas at rest.

**Stop and report when:** a stored reference moves in step 2; moles, energy or tags do not close exactly in the reconstruction; condensate in the
vessel cannot be drained exactly; a steady loop that certified no longer does; Newton iterations of the merged island exceed twice the two islands'
sum; the treated gas at rest differs from the present table by more than its bands.

**Not checked [C]:** where the shell's gas volume is best read from the shape; how a vessel of two ports indexes on the port lane; the ledger's path
for contents on Stop; whether the operation page's packet changes.

## 9. Steps 1 and 2 as written (2026-12-29; not compiled, no test run)

No graph holds a contact, so nothing in the game changes.

- **Step 1**: `GasContact` (shares kept, amounts given per mole of gas, the energy a mole leaves with, the share that met no solvent) and `ContactLaw`
  (those shares from `SplitTable.meet`). `ContactLawTest`.
- **Step 2**: `ContactExchange`, read by the Newton's rows (`StepEquations`) and by the booking (`ConservativeTransport`). The contact is a slice input on
  `PassiveNetwork.Inventory`, never saved, and only for a closed vessel. `ContactExchangeTest`, one test in `GasPocketTest`.

Where step 2 differs from section 8's list, open to veto:

| Section 8 says | Written | Why |
|---|---|---|
| A port class | None: gas that arrives at a `BULK` end meets the solvent; the top nozzle is a `VAPOR` end | A vessel's inlet is a `BULK` end already, a backward flow leaves through it as from any vessel, and no switch over the port classes changes |
| A boundary kind | Two, `CONTACT` (what the solvent took and gave) and `DRAIN` (the liquid that came with the gas) | The unit has two accounts for them, and tags leave with the gas in the one and with the liquid in the other |
| The emptying case | A contact vessel is never read as running dry inside a step | The fitting that would stand for it has no solvent. It holds gas, so only a line that sucks it to nothing reaches the case: the step is then cut, not held |

Limits of step 2, stated: a vessel that holds nothing at a step's start takes that step's gas untreated; arriving solids stay in the vessel; tags leave at the
vessel's mixture, not at the arriving stream's; **condensate that forms inside the vessel is not drained yet** (section 5's least proven part: it belongs to
step 4, with the sump).

A stored reference can move only through the longer list of boundary kinds in the tag pass, where the two new rows are zero **[read, not run]**.

## 10. What changed under the plan, and the rulings on it (2026-12-29, at 37fab5adc)

Read in the code. These replace sections 3, 6 and 8 where they differ.

1. **Section 6, U-300's gas.** No purge valve holds the separator: the purge is a flow valve behind the absorber, and the 47 bar valve on D-301 is the relief alone. T-302 holds D-301 at 46.5 bar today. With X only the relief
   and the make-up on the separator's pressure bound the loop. *Ruled: that is the aim; the relief's set comes from the design basis. Until then it stays at 47 bar, marked.*
2. **Section 6, the make-up.** Its most is what its train gives (0.063, 0.755 and 0.807 kg/s) from a 22 bar header behind a check valve. The 26 s for 1 bar are to be computed again.
3. **The starting charge.** The absorbers' gas spaces take about 30, 360 and 190 kg of hydrogen (9, 38 and 21 m3 at 320 K, 97 % of the set). *Ruled: a gas space of the loop is built cold at 97 % of its set, as
   the drums it joins are, with no player's way to it; step 3 gives a column's vessel the way to take it.*
4. **Section 3, the aims** (4 cycles for the treated gas, 1 for its inlet) stand. Option Z was built in `ColumnOperation.giveRate`, not in `UnitCut.outflow`; step 4 removes that form. *It stays for the bottoms: a rich line shut and opened again stayed shut without it (section 13). It goes when that case has another cure.*
5. **Section 3, `SplitTable.meet`.** The gas an amine takes has a limit by loading, so the law takes the solvent as an input. *Agreed; step 1 does.*
6. **Section 3, `DriftBands`** has still no pressure band; "standing 6 cycles" is now `HEAVIER_STANDING`.
7. **Section 3, boundary kinds.** `AQUEOUS` came behind `MINT`, and the contact's kinds behind that. They cross the island's boundary, so they are rates in the certificate, not conversions.
8. **Section 3, formats.** State 61, facts 37, `icheme-53`. The certificate's replay revision is `replay-3`; it moves when a graph first holds a contact.
9. **Section 8, step 2** has more places to serve: the rest rule, the start curves, the tag pass, the water readings. As written, the rest rule needs nothing: a contact acts on what arrives, and at rest nothing does.
10. The line numbers of section 3 have moved; the tower's exchange that X copies stands.

## 11. The design values for steps 3 to 7, and what they meet today (2026-12-29)

Ruled by the main thread from `HYDROPROCESSING_DESIGN_BASIS.md` (batch branch, `84663bcf1`, not merged here yet). Nothing below is built. **[M]** measured in the stored runs `tmp/hydrogen-unit/runs/`, **[R]** read, **[C]** computed.

| Value | U-300 | U-400 | U-500 |
|---|---|---|---|
| Safety valve on the high-pressure separator, bar | 52.5 | 153.5 | 145.5 on D-501 (131 bar), until the common loop stands |
| The valve it replaces, bar [R] | 47 | 145 | 131 |
| Alarm / oil stopped, C | 416 / 427 | 425 / 440 | 416 / 427 |
| Today [R] | 420 / 490 | 420 / 490 | 420 / 490 |
| Hottest bed on the way up, C [M] | 323 | **448 to 449** | 419 |
| Hottest bed after an outage, C [M] | 324 | **458 to 459** | 422 |

1. **U-400 goes over 440 C today**, on the way up (tick 3,500 to 3,600) and as its feed comes back. With the new limit alone its oil would stop at each start. So the quench on each bed's inlet temperature comes first and the limits
   after it, in one proof. If the new quench does not keep the start under 440 C, that is a finding for the main thread, not a reason to move the limit.
2. **The make-up's pressure part reads the relief's set** (`ControlExamples.Makeup.settling` [R]). With the relief far off, the time is bound by the loop's own delay: 127, 185 and 210 s. The pressure then stands off its set
   by up to 0.24, 0.97 and 2.1 bar where the loop uses 5 % less than its sheet [C]. All stay under the safety valves; whether 2.1 bar in U-500 is wanted is the main thread's.
3. **D-503 has no valve of its own**, today and in this step: V-503 lets its gas to K-501's suction. By the same rule it would be 158 bar (142 bar working).
4. **R-502 on aged catalyst** takes hydrogen at 430 C, over the 427 C limit. With oil its wells read less; before the oil comes the limit may bar the start. To be seen in the aged review.

## 12. Step 3 as built (2026-12-29)

No Start asks for a gas space yet (step 4 does), so nothing in the game changes. Tests run by direct call beside the joined review; the picks follow it.

- **One vessel, two nozzles.** A column's gas space is a registered closed vessel on the port lane: its gas nozzle (a bulk end, where the solvent is) at its node inside the gas valve,
  its top nozzle (a vapour end) inside the treated gas's valve. The index finds it at both cells, as any vessel of several ports, so the two valves meet it as they met the two ports.
- **The unit names it** (`ColumnUnit.vessel`, a fact, appended). The gas inlet's and the treated gas's stations keep their accounts and valves and have no port of their own.
- **Start** places it, or takes a stopped column's again with what it holds, in the size the column has now (`FluidWorldAuthority.gasSpace`, `GasSpace`: the shell's gas volume, the height between the
  nozzles, and what it is built holding, read once).
- **Stop** holds it: it joins nothing, keeps its gas bit for bit, and leaves its two cells to the pipe blocks the column held. Holding is no fact, so a load from the facts
  sets it by the run switch. A dismantled column takes it along, booked as a removed vessel.
- Section 8's two open questions are answered: a vessel of two ports indexes on the port lane by its ports' cells, and the ledger's path for its contents is every vessel's.

Tests: `ColumnSuspensionTest.aColumnsGasSpacePassesTheGasAndKeepsItWhileItIsStopped`, `.aGasSpaceHasItsTwoNozzles`; `FluidFactsCompatTest.aColumnsGasSpaceSurvivesBothLoads` and the corpus image `schema-37-gas-space`.

## 13. Steps 4 to 6 as built (2026-12-29)

**Step 4, the column on the vessel.**
- The gas goes by in the network. Each cycle the unit plans what the solvent does to it (`ContactLaw`, from the last cycle's gas and solvent) as a slice input on the gas space; the cycle (`ColumnCycle.contact`)
  takes what was caught since the last one and the set solvent, and makes the bottoms of both.
- **Books.** What the solvent caught and the liquid that fell join the gas inlet's account. What the gas took out of the solvent (water, mostly) comes out of the liquid that ran down: the bottoms' account, and only
  where that is empty the solvent's. Charged to the waiting solvent, as first written, it moved the solvent's flow by when in a cycle the gas space booked, and the loop rested 11 of 200 cycles; now 191 **[M]**.
- **Gone:** the gas inlet's and the treated gas's buffers and aims, the gas valves' plans, the cut of the gas by a full outlet and by the flood, the notice of a gas line under the column's pressure. The column's two gas valves
  are the player's.
- **Option Z stays**, against section 10.4: it is no rule of the gas. A bottoms line shut and opened again stayed shut without it **[M]**: a full account and a choked column hold each other down at any outlet.
- **Flood** is the notice of a high load ("tray 15 floods, at 160 % of its limit") and the flooding alarm; it cuts nothing.
- **Start.** A player's start builds the gas space empty, and its lines fill it; the test world's rigs give it cold hydrogen at 97 % of its set, as their loops' drums.
- An absorber of an older save has no gas space: it stands and asks to be stopped and started again.
- **Condensate** that forms in the gas space falls to the sump each step, with its energy (`OpenVessel.floor`).
- Limit, stated: amine vapour the solvent would give to a gas whose island does not carry the compound stays in the solvent.

**Step 5, pressure.** The solve is made at the gas space's pressure. A band of 5 % on it asks a new one once it has stood six cycles (`DriftBands.PRESSURE_BAND`). The solvent inlet and the bottoms stand as far off the
pressure they were placed at as the gas space off the design's, in steps of 0.2 bar.

**Step 6, views.** The page, the nozzles' and the column's pressure sensors read the gas space and the ports that follow it.

## 14. Step 7 as built (2026-12-29)

**In the rigs.** The make-up holds the cold separator's pressure by the engine's own law (`HydroControls.fill`, 4 blocks for the program's 22; `MAKEUP_PRESSURE_REVIEW.md` section 7 for what the law lacked); U-500's holds D-503, and V-503 lets
on to the treating loop what holds D-501. Safety valves at 52.5, 153.5 and 145.5 bar in the place of the vents. Bed limits as ruled. Each quench follows the last thermowell of the bed above, and its loop on the bed under it trims that.
A fault of step 4 came to light in the first run: the world sent an absorber's solve to a worker by its gas port, which it has no more, so the solve never ran (cured, `ColumnOperation.feedIsland`).

**Runs, each unit alone [M].**

| | U-300 | U-400 | U-500 |
|---|---|---|---|
| Marks | all, nothing held | not reached | not reached |
| Separator, set / most on the way up | 46.5 / 49.5 | 138 / 149.9 | D-501 130.5 / 134.9, D-503 142 / 145.0 |
| Safety valve | shut throughout | shut | shut |
| Treated gas at rest | 2.2 ppm (2.3 before) | - | - |
| Hottest thermowell | 316 C | 464 and 491 C, limit 440 | over 427 C in R-501 |

- **U-300** comes to rest at 46.5 bar. The slower balance dips it to 44.0 bar as the reaction takes hold and brings it back in some 8,000 ticks.
- **U-400 and R-501 do not start under the ruled limits.** Oil comes to the last bed hardly converted while the beds above are still cool, and that bed then rises 85 K for its 31 K at rest, its inlet near its set. A quench on the inlet
  does not see that. To be cured with the reactors of `HYDROPROCESSING_REALISM_PLAN.md`; the limits stand.
- **The loops go over their sets as they warm up**, with the make-up shut. At 150 bar U-400's solvent cannot enter T-401. Asked of the main thread: the purge opens on the pressure, 2 % over the set.

**Ruled after the runs** (2026-12-29): the bed limits stand and the cure is the realism package's (an override from each bed's own outlet, the quench sized on the start). The purge opens on the pressure too, from 2 % over the set, by the larger of its two outputs.
D-503 gets its own safety valve at 158 bar; the 145.5 is D-501's. **The partial commit of a cut-off job is dropped**: the retry runs the ticks that job had passed, from the smallest step it had accepted (`986553ff0`).

**The lean pumps against the vent's pressure** (read, computed; the pumps are P-602 to P-604; there is no P-601). They are plunger pumps, whose flow does not fall with the pressure.

| Pump, absorber | Built to give, bar | Absorber at rest / at the vent's 2 % over | Left for the line and some 1.2 bar of lift | Speed |
|---|---|---|---|---|
| P-602, T-302 | 52 | 46.5 / 47.4 | 4.6 | 167 of 300 rpm, 9 kW [M] |
| P-603, T-401 | 150 | 138 / 140.8 | 9.2 | 179 of 300 rpm, 281 kW [M] |
| P-604, T-502 | 136 | 130.5 / 133.1 | 2.9 | **280 of 300 rpm**, 120 kW [M] |

All three lift enough. **P-604 has 7 % of flow to spare, not 20**: PP-30 turns at 280 rpm for its 6.64 kg/s. The next size is PP-100, or the solvent's rate comes down when U-500 is sized again. At the 149.9 bar U-400 reached without the vent, P-603 does not: that is the zero solvent of its run. **Which vessel carries which safety valve:** D-301 52.5, D-402 153.5, D-501 145.5. D-503 (142 bar) has none; it gets 158.

**Written unbuilt, 2026-12-29: the split range and D-503's valve.**
- One box a loop (`HydroControls.fill`, 9 blocks for 4): the make-up as before; the purge passes the larger of its purity flow and a flow that rises from 0 at 2 % over the set (47.4, 140.8, 144.8 bar) to the make-up's most at 5 % over (48.8, 144.9, 149.1). It is proportional to the pressure as it
  reads, so it comes at once. The 5 % and the most are my choice; the safety valves stand some 11 % over. With no reading both valves stand as they are.
- U-500's purge leaves the treating loop but goes by D-503's pressure, as ruled: V-503 fills D-501 from D-503 while the purge empties it.
- D-503's own safety valve at 158 bar, on its gas line. In the old layout only; the rebuilt U-500 has one separator and one valve.
- Every review now fails where a safety valve has let out more than 0.1 kg, on the way up or in an outage (`UnitRun`). The band is accepted (ruled 07:54): at 5 % the loop stands at 0.945 of the safety valve's set.
