# Column run: the running column in the engine (ports, accounts, the fence, utilities, power, saves, the tab)

Up: [code guide](README.md) · the split table, the cycle's arithmetic, conditions and bands:
[column-operation.md](column-operation.md)

## Read this when

- A column's status reads `NOT READY` or `STARTING`, or a device says `COLUMN: part of the column at …, running`.
- Start refuses, or a port stands in the wrong place; Stop or a dismantle leaves something behind.
- A running column's rates or accounts look wrong, or one of its boundary lines holds (the solver side of that:
  [fluid-step.md](fluid-step.md)).
- A running column reads `LIMITED: condenser`, `reboiler` or `power`, `PASSING` or a pumparound cooler short, or its cooling water flow, its
  water's outlet, its air fans or a utility's valve look wrong.
- A solve is late, applied at the wrong tick, or not asked again.
- You change a column unit's facts (`ColumnUnit`), its engine state, the operating point in a saved design
  (`ColumnOperatingPoint`), the Operation tab or the DCS's column page, or rebuild a review plant.

The island scheduler, the coupling and the certificates themselves: [runtime-engine.md](runtime-engine.md). The
exchanger's wall and the heat in transit: [heat-exchangers.md](heat-exchangers.md).

## What it does

While a column runs, the devices inside its boundary valves are **held**: out of the islands, their contents kept. Each
boundary valve's column side becomes a **port**: a VOID at each inlet and a GENERATOR at each outlet, on their own lane.
Each port has an **account** of moles and energy. Inlets book what arrives; every cycle (`CYCLE_TICKS` online ticks)
`ColumnOperation` takes the feed the accounts hold, lets `ColumnCycle.step` split it by the table, and credits the
product accounts. The fluid network never sees the column: it sees a mass target on each boundary valve, planned from
the accounts. Each side reads the other through a **fence** (`ColumnOperation.fence()`, 0 ticks: a read is dated at its
own slice start or cycle tick, and the reader waits until the writer is through it), so a column's products do not
depend on when an island's job completes. A solve's table applies at a fixed tick after it was asked, however long the worker took. The
condenser's cooling water, the reboiler's heating and each pumparound cooler's cooling take their duties through the
exchanger's heat in transit; the column sets a water valve's flow where the water side's flow station is complete; an
air condenser's fans run at the least speed that holds the duty; the members' fans and pumps draw power.

If the asked pumparound duty fails, `ColumnSolve` tries the job's `fallbacks` (the engine's half-way step, the set points' duty, the duty of the table in force; [column-operation.md](column-operation.md)), the set points' duty, then 50%, 65%, 25% and 10% of the set points' duty (`PUMPAROUND_SHARES`; `descend`). None of these rises in pressure; where all fail, one rise runs, at the first duties the column's heat does not bound. The pumparound cooler is limited to 90% of condenser duty.

## Class map

Paths under `src/main/java/com/wormzjl/icheme/`. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`runtime/fluid/ColumnOperation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ColumnOperation.java) | The runs, on the server thread, without Minecraft (`implements IslandCoordinator.Ports`): cycles, solves, plans, booking; one `Debt` per `Utility` (`CONDENSER`, `REBOILER`, `PUMPAROUND` j); `view`, `status`, `conditions`, `drop`, `feedRate`, `instrument`; the interfaces `Solves`, `Power`, `FeedPlans`, `Kettles`; a pumparound kettle's side (`Due`, `owed`, `taken`, `serves`, `cycledThrough`, `kettleTakes`); `compounds(device)`, `grow(submit)`, `move(submit)`; `clamped()` (the moles the accounts' clamps at 0 made: 0 in a sound run, the gates assert it); the trays' and wall's wear (`wear(settings, standards)`, `queueRepair`, `apply`, `hasEvents`: [integrity.md](integrity.md)); the fence `fence()` (0) and the counts of its waits `readyWaits`, `throughWaits` (test-visible, not saved); the constants `CYCLE_TICKS`, `INLET_AIM_CYCLES`, `BUFFER_CYCLES`, `CONDENSER_HOLD_CYCLES`, `SOLVE_SPACING`, `TRANSIENT_WAIT`, `APPLY_TICKS`, `KEEP_TICKS`, `APPROACH_KELVIN`, `TAKE_MARGIN` (`PortAccounts.TAKE_MARGIN`, shared with the desalter unit), `TRACE_KG`, `DIFFERENTIAL`, `MOVE_PASCAL` | 2708 |
| [`runtime/fluid/ColumnUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ColumnUnit.java) | The facts of one column in the topology ledger: `Station`, `Totals`, `condensers`, `airSurface`, `Utilities`, `Members` (`NONE`, `CONDENSER`, `REFLUX_PUMP`, `pumparoundPump(j)`), `Probes`, `State`; the wear facts `trayFouling`, `wallLoss`, `material`; `MAXIMUM_STATIONS`, `MAXIMUM_CONDENSERS`, `lost` | 261 |
| [`runtime/fluid/ColumnFacts`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ColumnFacts.java) | The running columns' facts section (a `FactsSection`): the column units by identity, each unit's wear and each station's tags (`AccountTags`) | 93 |
| [`runtime/fluid/ColumnPower`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ColumnPower.java) | `ColumnOperation.Power` over `ElectricStores` and `ShaftTrains`: fan sides on their store (`ElectricStores.member`), a casing's rated shaft power on the pumped liquid and its suction volume flow on its train (`ShaftTrains.held`), an in-line pump on its own store; `undriven` | 93 |
| [`runtime/assembly/ColumnStarts`](../../../src/main/java/com/wormzjl/icheme/runtime/assembly/ColumnStarts.java) | From a complete assembly report to a start request (`build`, `port`): ports, the condenser's water sides, the air condenser's surface, the reboiler's and pumparound coolers' heat sides, the fan sides and the pumps' movers | 178 |
| `runtime/fluid/FluidWorldAuthority` (`startColumn`, `stopColumn`, `editColumn`, `columnRemoved`, `columnView`, `columnCondenser`, `columnAlarms`, `columnLoop`, `columnInstrument`) | Start and Stop as one queued ledger event each; utility sides (`utilitySides`), held members; [runtime-registry.md](runtime-registry.md) | |
| [`runtime/fluid/SavedEquipment`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/SavedEquipment.java) | Reads the built shape by origin for a solve and for assembly member inputs. Uses the registry's build facts and caches the saved-shell search for older worlds. | 118 |
| [`science/fluid/network/PortPlan`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/PortPlan.java), `PassiveStepSolver.ports` | One slice's mass target on a port's valve; an outlet's generator stated at its product | 70 |
| [`science/equipment/ColumnOperatingPoint`](../../../src/main/java/com/wormzjl/icheme/science/equipment/ColumnOperatingPoint.java) | The design's solved input, a shape field of `ColumnTrays` (`operating`): package, assay, components, feed, pressures, condenser, reflux, reboiler, steam, draws, pumparounds; `of(input)`, `fits`, `input(trays, diameter)` | 168 |
| [`client/gui/common/OperationColumn`](../../../src/main/java/com/wormzjl/icheme/client/gui/common/OperationColumn.java) | The Operation page ([client-equipment-screens.md](client-equipment-screens.md)) | 595 |

## Main flow

1. **Start.** The Assembly tab queues `AssemblyNetwork.Action.START` through `AssemblyNetwork.operate` (a `ColumnOperatorQueue` run switch). A linked DCS
   queues Start through `ControlService`. Both reach `AssemblyService.start` at the built column's origin.
   `ColumnStarts.build` reads the saved assembly report and operating point. It resolves ports, boundary valves,
   utilities and powered members from the saved shapes and fluid registrations. `FluidWorldAuthority.startColumn`
   builds one queued ledger event, even when the plant's chunks are unloaded.
2. **Hold.** The event walks from the column's nozzles to the boundary valves, marks each device on the way
   `withSuspendedBy(unit)`, adds one port device per station and saves a `ColumnUnit`. Stations keep their accounts
   across a restart; a restart keeps the player's set points if they are `compatible` with the design.
3. **First solve.** `ColumnOperation.refresh` makes a `Run` with status `STARTING`; the first cycle asks a START solve of
   the design (no seed), submitted through `Solves.submit` (`ProcessSolveServices.submitColumnUnit`,
   `ColumnUnitCommand(job, model, liquidSupplyScreenRatio)`). Nothing moves until the table applies.
   The first solve and later solves get the built diameter, trays, operating point and condenser from the saved
   structure, including after a restart with the shell unloaded.
4. **Run.** `due` → `cycle` (→ `ColumnCycle.step`) each cycle; `IslandCoordinator` calls `plans` at an island's
   dispatch (→ `PortPlan` → `PassiveStepSolver.ports`) and `booked` at its commit; `decide` (the `Ports` hook, called
   at each decision point after the shafts) runs `due`.
5. **Stop.** `ColumnOperation.stop` queues one event: the held devices are released and the ports go. The unit keeps
   running until that event commits (`committed`), so what its ports take and give to the last slice is booked. A Start
   still queued goes first; a stop already queued has nothing left to edit. `standing` asks whether a port is in the
   active registry or named by a queued event (`WorldTopologyLedger.queued`). Then the accounts stay on the unit, the
   unit forgets its engine state, and held vessels keep their contents.
6. **Removal.** Dismantling calls `AssemblyService.removed` and `dismantled`; `columnRemoved` marks the unit `leaving`
   and stops it; when the stop commits, the unit goes and the ledger books its accounts and solids as destroyed. A
   layout refresh calls `removed` alone and keeps the unit. Reverting a report stops the column too.

## Contracts

**Water trays** ([column-operation.md](column-operation.md)). `ColumnOperation` puts the refusal's unboiled table in force
while the run has no solved one (`solved`, `unboiled`); the first solved table then moves the ports as a first table does. A
cycle books the bound compounds it took apart and bound again through `WorldTopologyLedger.converted`, at no energy of
their own (`rebound`). Set points are per mole of the network's feed, its gas bound.
- `save` stores the table with its solvent part (state format 59), so a reload runs on it. The feed's lagged numbers are not saved.
- The outlets of a column with a solvent take the last credit's flow while the level stands within the deadband (`credited`), so a
  steady loop's lines rest; a crude column's outlets ask as before.
- **An absorber's gas** is no account of the unit. The column holds one registered closed vessel, its gas space (`ColumnUnit.vessel`, a fact; `ColumnStarts` gives its size, the shell's gas volume): the gas
  nozzle is its bulk end, the treated gas's its vapour end, and the two valves at them are the player's.
  - Each dispatch the unit puts a `GasContact` on that node (`ContactLaw`, from the last cycle's gas and the set solvent): the share of each compound that stays in the gas, what the solvent gives it, the energy of
    a mole taken. `ContactExchange` applies it to the gas that arrives in a step, in the Newton's rows and in the booking alike. What was caught is booked `CONTACT`, the liquid that came or condensed `DRAIN`.
  - `cycle` takes what was caught since the last one and the set solvent to `ColumnCycle.contact`. What the gas is about to strip of the
    liquid (dissolved gas, water) stays behind, in the gas inlet's account (`Step.stays`: `STRIP_CYCLES` 2 cycles of it, at the gas that comes or the design's), and `caught` takes it from there,
    that compound alone; of a gas that comes faster, from the solvent's account. Nothing but the rich solvent's own line takes from the bottoms' account during a slice: its plan counts on all of it.
  - The solve is made at the gas space's pressure. The solvent inlet and the bottoms stand as far off the pressure they were placed at as the gas space off the design's, in steps of 0.2 bar (`follows`, `FOLLOW_PASCAL`).
  - Limits: a gas space that is empty passes its first step's gas untreated; amine vapour stays in the solvent where the gas's island does not carry the compound. An absorber without a gas space (an older save) stands
    until it is stopped and started again.
- The feed's strong ions are read from its account's tags each cycle; the job carries them (`ColumnSolve.Taken`).
- In the split of the tags, every dissolved tag that is no gas's ion goes to the bottoms' water: chloride, caustic, salts. `TopSplit` is an
  oil column's and gets nothing here.
- **Ions.** Before the step, the ions the feed station held by the tick join its available account as their gases, at their
  dissolved enthalpy in the solved feed. After it, those of the share taken move from the station's tags to its moles, and the bottoms give
  back the table's ionised share, at the molecule's dissolved enthalpy in them (`Solvent.leaving`), as tags on their water; both are booked (`converted`). A passing cycle gives back the
  ions it took at the price they came at.
- The bottom's site gets the solvent (`BottomSite.Solvent`) and the reboiler's kettles' hold-up (`kettlePools`: each kettle
  partnered with a side of the reboiler), for the amine's thermal loss ([solutes-reactions.md](solutes-reactions.md)).

**Ports, stations and accounts.**

- `ColumnUnit` has `id`, `master`, `running`, `setpoints`, `stations`, `totals`, `condensers`, `state`, `leaving` and
  `airSurface`. Its id comes from the ledger's identity counter (`WorldTopologyLedger.reserve`), never a device's. A
  unit runs only if its stations have devices. `condensers` are the condenser's water sides, one per shell in
  parallel, at most `MAXIMUM_CONDENSERS`; `airSurface` is the bare tube of the air condenser's banks as Start found
  them (0: none).
- `Station`: `port`, `index`, `device` (0 while stopped, and for a station its design lost), `valve`, `account` (moles
  by component on the world axis, and energy), `solids` (inert solids at that port; crystals melt on arrival) and
  `tags` (`AccountTags`: kg per tag id on the world axis, immutable, null for none stated: the account's default
  profile). An id the catalog lacks is kept and written back; `ColumnOperation` skips it and logs it once.
- A port device is a VOID (inlet) or GENERATOR (outlet) in the cell on the valve's column side, on
  `PhysicalFluidTopology.PORT_LANE` (one past the rack places), facing the valve, with the valve's geometry and one BULK
  port; its spec's composition means nothing (`PortPlan` states an outlet's product each slice). A port stands in for
  the held pipe next to its valve; `across` finds a port at `next.withLane(PORT_LANE)` first.
- A held device joins nothing (`joins` is false if either end is `suspended()`); as built it still joins
  (`mechanicallyJoins`), so Stop needs no rebuild. A held pipe has no island and reads `COLUMN: part of the column at
  x, y, z, running`; a held vessel stands alone in a one-node island and keeps its contents.
- `ColumnStarts.port` maps the blueprint's `*_valve` slots to ports; a slot's index counts from 1 where a part repeats.
- Plans and bookings map the accounts (world list) to each island's own list by id (`PortAccounts.onIsland`,
  `onWorld`); `compounds(device)` is what a port names for its island's list: an outlet what its account holds (and
  Water), the feed inlet the compounds of its design's feed as the last start read them (`Run.designCompounds`, memory
  only). `grow(submit)` queues one registration edit per port whose island lacks one of them (an outlet's account, or a
  start's feed island that does not carry the design's feed), so the island recompiles with it on the engine's schedule.
  Until then an outlet gives what the list carries of its account, at that share of its rate; the rest waits in the account at
  its own enthalpy (`waiting`: the table's price), and a booking debits only the part the list carries.
- Ports at their stage pressure: a run's first table (`firstTable`) gives each port its stage pressure on the table's
  drop shared over the trays, interval = `flood.drop(1)` / (stages − 1) (`PortConditions.pressure`); a port more than
  `MOVE_PASCAL` (1 Pa) off its registered pressure waits in `Run.moves` (memory only: a run restored with its table
  moves nothing; no move without hydraulics, a design or two trays). `move(submit)`, called by `FluidWorldAuthority`
  after the cycles in the tick the table is installed, queues each one's registration at its next revision with that
  pressure, which initialises its boundary again and recompiles its island on the engine's schedule; a port with an
  event already queued waits for a later call, and a port also waiting to grow gets one edit. Until then a port stands
  at `PortConditions.estimate`.
- A solve's pressures: a start (no state) solves the design's feed and steams at the design's stage pressures, a
  taken state at its ports' registered pressures (`registered`). A start's state holds only the compounds the feed
  island carries (`feedIsland`, `on`); short of them the feed port grows and the start is refused until it carries them
  ([column-operation.md](column-operation.md)).
  Tags map the same way (`PortAccounts.tagsOnIsland`, `tagsOnWorld`); a station's record and the catalog's tag axis
  meet in one pair, `AccountTags.onAxis` and `AccountTags.of`.
- A null station becomes explicit (its moles' defaults, `ColumnOperation.explicit`) at the unit's first cycle and
  before it is removed; `WorldTopologyLedger.removeColumn` refuses a null station that holds moles and books the
  stations' tags by id as destroyed. `accountTags` is the live total, the defaults of null stations included.

**The fence.** A column and its islands advance on the online clock but not together. The fence L is `fence()`, 0 ticks
(owner decision D1 of batch `2026-11-23-column-fence-lag`, form A): every read below is dated at the reader's own slice
start or cycle tick, and the waits keep the writer ahead of it. No circular wait: an island at slice start s needs the
next cycle after s, the cycle at t needs its islands through t, and one of the two is always free. A feed change reaches
a product or a utility side after one cycle plus how late its island is. The batch still keeps 440 ticks
(`Stills.FENCE_TICKS`).

- A cycle at tick t waits until each inlet's island is through t, and each outlet's and the water side's through
  t − fence, that is t (`portsThrough`; `IslandCoordinator.through` is true for a committed, parked or suspended island, for one whose hold no retry passes, and
  with no island; a held island that is still retried is late, and the cycle waits; a certified island is materialised to the tick asked, not to the moment the cycle looks, so its replay
  is dated by the cycle's tick however late the other ports' jobs complete). It sees an arrival only up to t: `available` is the account less later arrivals, and a
  span across t is shared by time.
- A slice starting at s reads a port's level as of s − fence (`Level` logs) and waits (`ready`) until the run has
  cycled past s − fence. An outlet's temperature is the table in force at the fence (`Run.tableAt`).
- A cycle already due runs from a booking; `schedule` also looks a cycle later, because an island that holds books
  nothing. A cycle's first tick is the next multiple of `CYCLE_TICKS`, the same for every unit (`PortAccounts.cycleAfter`); it is scheduled on
  `IslandScheduler.Kind.COLUMN_CYCLE`. `booked` only records that a port's island booked while a cycle was due; a cycle
  never runs inside an island's materialisation.
- A cycle wakes a neighbour only where it moved what the neighbour's last plan read (at the end of each cycle, `levels`:
  `IslandCoordinator.portPlanned` for a port, as the cut units' ports, `woken` for a utility side): by more than `UnitCut.DEADBAND`, the thousandth the cut units use
  (`UnitCut.moved`). A plan's read is state of its island (`IslandCoordinator.portRead`, saved with it), so a rest
  outlives a load and slow drift adds up against the plan the island rests on. What is compared:
  - an inlet: its mass target (`inletTarget`), unless its line brings less than both: the valve is wide open under either;
  - an outlet: its rate, whether its account covers another cycle, and whether the generator its island holds may stand for
    the plan of the coming cycle (the solver's own `PassiveStepSolver.stands`, below; any solid counts as moved);
  - a utility side: the heat the cycle hands it (`handed`, the arithmetic of `heatRead` and `owed` as of the cycle).
  A new table, an island that read nothing yet and a side whose unit stopped (`refresh`) wake without a comparison.
- A resting line's flow is frozen within a thousandth of the column's, so an account drifts slowly and wakes its island
  every 20 to 100 cycles; it settles and rests again. What a start leaves in an outlet's account washes out at 8 % of
  itself a cycle (the account holds twelve cycles of its give), so a product's line rests first after about a hundred
  cycles (8 minutes), and a column fed by another later still.
- Each wake is dated at its cycle's tick (`portWake`, `flushPortWakes`, `IslandCoordinator.movedAt`): a certified island is
  materialised to that tick and its certificate ended there; an awake one behind it keeps the wake until it gets there.
  `due` acts on the wakes first and again after each cycle, and so does every `decide`. A certified neighbour replays to the
  column's next cycle and not past one that has not run (`replayThrough`), and is weighed again after it (`reweigh`).
- A solve the service refuses (its queue full) is held (`Run.heldJob`, the unit in `refusedSolves`) and asked again at
  every decision point (`resend`) until it is taken; the cycle at its apply tick waits in `applied`, as it waits for a
  slow solve.

**A cycle** (`cycle`): the set points in force are the accepted ones (`running`: the table's reference set points at the
unit's feed rate, or a control loop's plan below it, `feedRate`; the requested ones before any table). Room in each
product is the design feed rate × `bufferSeconds(unit, port)` × its share per feed, less its account and what the outlet gave
after the fence (`Gift`, `givenSince`): the account as of the cycle's tick, since an outlet slice that crossed the tick
has booked past it. An outlet that holds more than a new table's buffer keeps the buffer it had (`capacity`,
`Run.capacities`, memory only) until it has given the rest: a receiver does not shrink when the column makes less of its
product, so no table change alone raises `PRODUCT_FULL`. Each utility's room, the air's most feed and the members' power (`powered`) go
into `ColumnCycle.Rooms`. After the step: accounts move, every inert solid that arrived by the tick moves to the
bottoms, a `Credit` is logged, totals grow, each utility is owed its duty (`owed`), new levels are logged, `publish` sets
conditions, status and phase, and `save` writes the state. Every CLOSURE trip passes the feed to the bottoms
(`ColumnCycle.step`), and a passing cycle asks its solve of the state it was given (feed and steam at its ratio), the
closure's where no band was left; the air fans stand while it passes. A trip that takes nothing (a table without a
bottoms) closes the inlets and asks a solve on the attempted take: STEAM_RATIO where rule B's steam is short, else the
first band the state left, else CLOSURE. A solve whose product holds a crystal, or whose coldest tray does where it is colder than every product (`ColumnSolve.coldestTray`, one
equilibrium at most; CO2 is a column component like any other)
(`ColumnSolve.Frozen`: the compound, the node, its temperature and the crystal) installs no table and raises `FROZEN` (`Run.frozen`, memory
only): the cycle takes nothing and asks a solve of the attempted take, none inside the frozen state's bands, until a solve
finds no crystal; a set-point solve that finds one is refused as `SETPOINT_REFUSED`. An arriving crystal never trips.

**Plans** (`plans`, at an island's dispatch):

- Inlet (`inletPlan`): rate from the level as of the fence, aiming to keep `inletAimSeconds(unit, port)` of the set rate, 6 cycles (`INLET_AIM_CYCLES`):
  gain = clamp(1 + (aim − held)/aim, 0, 2), target = rate × gain × molar mass (`inletTarget`); a target under
  `LEAST_CYCLES` (a thousandth) of the design feed at that molar mass is no stream and plans 0, so a full account's valve
  closes instead of regulating a vanishing target (at a fence of 0 the gain only approaches 0). A level loop on the feed
  plans through the inverse (`feedPlan`, on `inletPlan(asked, held, aimSeconds)`; never over the set rate), so the valve passes the flow the loop asks
  ([process-control.md](process-control.md)). An empty account meters at
  the design feed's molar mass (water for steam); with none the rate is 0 and the status says so.
- Outlet (`outletPlan`): `available` less credits after the fence; rate = produced × clamp(mass/aim, 0, 2) with the mass
  the last cycle left (`giveRate`, logged as the outlet's `Level`, so every slice of a cycle plans one rate), capped by
  mass/seconds × `TAKE_MARGIN` (`PortAccounts.outletRate`; the plan carries that bound as `PortPlan.most`, and a standing
  valve target within the deadband stands only where it is not above it). An account holding `TRACE_KG` or less plans 0, and so does one under
  `LEAST_CYCLES` (a thousandth) of one cycle's design production, which is what the margin leaves of a take. Composition is the account's, and so is
  the enthalpy per mole: its energy less the credits after the fence (`PortPlan.enthalpy`), the table's temperature a
  fallback, so a product leaves at its account's energy and the condenser's totals carry no difference.
- `PortPlan(node, valve, massTarget, temperature, moles, solids, enthalpy)` (enthalpy J/mol, NaN: by temperature). `pressure`
  (`at`): the pressure the port's node moves to, Pa; NaN, its own, for every port but a reactor's inlets.
  Every plan leaves out a compound below `TRACE_FLUSH_FRACTION` (1e-24) of its moles, with its tags: the port gives none and its
  account keeps it (`PortPlanTest`).
  `PassiveStepSolver.ports` runs after `sizeJunctionHoldups` and before `couple`: it restates an outlet's generator
  unless it `stands`: no solids, and its shares, tags and enthalpy the plan's. For a plan that takes its whole account that
  is to 1e-12 and `ENTHALPY_DEADBAND`. A column's and every cut unit's say what share they take
  (`PortPlan.taken`; asked again after every cycle), so they stand within
  `VALVE_DEADBAND`: a component within a thousandth of itself or one part in a million of the moles (`TRACE_SHARE`), a tag
  on a carrier within a thousandth or 1e-9 of the mass (`StockContents.TRACE`), the enthalpy within a thousandth of R T,
  while the account covers what the slice takes of each part. The account is debited by what the island books, so
  the difference stays in the account. By enthalpy it flashes at the PH equilibrium's temperature (the planned one where that does not converge), and sets the valve to `ControlValve(MASS_FLOW, …, COLUMN_SENSOR, …)`. A target within
  `VALVE_DEADBAND` of the standing one stays; a target of 0 always applies. A valve that bounds two columns takes the
  lower plan. `IslandCoordinator.sameControl` counts a planned regulator and the valve's own `FlowControl.Valve` of the
  same target pressure as one control.

**Booking** (`booked`, at island commit): an inlet's arrivals go into its account at once, logged as a `Span`; a crystal
melts there (`melted`) with its stored energy made true by its offset; an inert solid goes to the station's `solids`.
An outlet's account is debited exactly what the step gave (`PortAccounts.debit`); the difference between given and
debited energy goes to the condenser's total, owed to the cooling water if the port offered its product below the
table's `waterBelow` as of the fence, else to the air, in the totals alone. The water's share is in its transit at once,
dated at the first cycle not yet run at or after the slice's end (`owe`, booked): that cycle waits for
every outlet through its tick and a water slice at or after it waits for the cycle, so no read of it follows when the
outlet's job completed. An overdraw logs `column status=OVERDRAWN`. What a line
took beyond the account, moles, energy and tags, is a fact of the station (`ColumnUnit.Owed`), and the next cycle's make pays
it before it joins the account (`repay`); the gas space's is the gas inlet's, paid by what the gas brings. So what the column
holds less what it owes, and what its lines gave and took, always close. A column dismantled books what it held less what it owed.
Tags book with the moles: an inlet's account takes the tag pass's bookings at its port node, an outlet's is debited
what its plan carried (`PortPlan.tags`, the account's tags per mole). An island whose pass did not run (no node held
tags) books its moles' default tags. The cycle splits the feed's tags with `TagSplit`: a bound or acid-gas tag and
every account follow their carrier's split (rule A, closed to the bit); a dissolved tag goes to the bottoms, on its cut
where the bottoms hold it, else on the bottoms' heaviest cut that carries it (`TagModel.heaviestCut`). A dissolved tag
spread `holdup` (salt, hydrolysable chloride) is pooled whole and placed on the bottoms' cuts that carry it by their mass
times their holdup weight (`TagModel.cutWeights`, `TagModel.spread`), so each cut's kg per kg stands in the ratio of the
weights. A credit carries
the tags and solids it gave.

Before `TagSplit`, on a world model with a water chemistry (`TagModel.aqueous`), the acid and base gases
take the top (`TopSplit`): inside the column there is no free water, so each compound's total `N` (the compound the
cycle took plus its ion tag's kg over its molar mass, signed) leaves at the top, and in the receiver the water chemistry
(`AqueousLaw.solve`, no caustic) splits it on the cycle's `SOUR_WATER` water at that product's temperature: the ions on
the sour water's water carrier, the molecular part whole to `OFF_GAS`, else `DISTILLATE`, else the compound's own row.
`F` is `SoluteExchange.fugacityPerMole` over the cycle's off gas (as a vapour), distillate and sour water (as liquids).
A weak acid (hydrogen sulfide, carbon dioxide) that the products hold keeps the column's own split instead: its molecule dissolves in the
distillate and the draws as well as in the water, so only what the receiver's water takes can ionise. The ions come from
the overhead products' part, and what stays molecular keeps the shares the column gave it.
An amine in the sour water binds its part of them there; in an amine column the strong acid is the solvent's salt and takes no part.
`N ≤ 0` (a debt) leaves the compound at 0 and the debt at the feed. The ion tags' rows never reach `TagSplit`. The
products are the step's with the compounds moved, priced at each product's own row of `r.enthalpy` (its enthalpy per mass
times the molar mass); `step` is not run again (the move is parts per billion of a product in `ColumnTagsTest`). The
conversion is booked in the ledger (`WorldTopologyLedger.converted`): the compound made on the constructed side
(negative moles on the destroyed side), its energy signed on the constructed side, the tag consumed signed on the
destroyed side; so the totals' `taken` and `produced` differ by it. `Run.sourPh` keeps the last cycle's pH (NaN where
none was solved), memory only, for the Operation table.

Before `TopSplit`, the column's bottom is a reaction site (`BottomSite`): what the cycle sends
to the bottoms (the whole row of a dissolved tag that is no account, else each carrier's bottoms share of its pooled tag)
stands in the sump for `τ = Sump.volume / (bottoms moles × Sump.molarVolume / cycle seconds)` at the bottoms product's
temperature. `SplitTable.Sump` is built by the solve: the normal level (`ColumnTrays.sumpVolume`: the low level plus half
the span, over the solve's cross-section) and the bottoms' liquid volume per mole from the solve's own flash of that
product; `Sump.NONE` at a prescribed drop or a hand table (no site). The catalog's `column_bottom` records act in their
order: the at-once ones on the starting amounts first (caustic takes its chloride before any of it hydrolyses), the
first-order ones by the passage form on what is left, then the at-once ones again (the cores made coke); a record acting
in both passes sums its `converted` and `share`; there is no free water in the sump. Of a made tag that becomes a solid (the coke) 60 %
stays in the oil and 40 % is the tray deposit (`BottomSite.DEPOSIT_SHARE`), which joins the trays' solid share
(`ColumnWear.share`). After those records the thermal cracking record acts where the sump lies in its window (613 K, oil;
`SiteReaction.crack`): `X_c = 1 - exp(-k_c(T) τ)` of each cut's bottoms-bound reacting mass (its bottoms moles'
mass less the sump's spent tags and its `cracked`; the `cracked` the asphaltenes' and resins' records leave stays for a
vessel downstream), a cut whose products the list holds turning at once into them by `CrackingPlan.apply`, any other
keeping it as `cracked`; `BottomSite.Result.moles` is the bottoms' change of moles. The result is applied in one place:
the cracking's moles move as `TopSplit`'s do, the law's gases and hydrogen sulfide to `OFF_GAS` where the table has one
(else, like the liquids, to the bottoms), each at its product's price (`ColumnOperation.crackingGases`); the tags' net
consumption, the moles made and their energy less the heat through `WorldTopologyLedger.converted`; the heat off the
bottoms product's energy before it is credited. The hydrolysis's acid then leaves at the top in the same cycle.
`Run.residence` and `Run.conversions` keep the last cycle's, memory only.

The column is one wall, read at its spots from the cycle's own feed, products and tags after the top's split
(`ColumnParts`: the feed as it entered, a sour water's ions as ions, the bottom, each side draw, the top at the probes' readings, the condenser at the
sour water's): the largest spot's rate is `Run.wallRate`, lost on `wallLoss`; the trip and notices name no spot:
[integrity.md](integrity.md#columns).

**Solves** (`request`, `applied`, `done`):

- One solve pends at a time. SETPOINT and START are urgent; others wait `SOLVE_SPACING` from the last. None is asked
  before `waitUntil` (an unfinished solve's wait), and none of a state inside the bands of a refused one at the same
  set points (`inside`), except SETPOINT.
- A solve's table applies at its trigger tick + `APPLY_TICKS`, however long the job took; the cycle at that tick waits
  for the outcome (`applied`). This is why results do not depend on the worker.
- A failed solve keeps the old table with the text `the <trigger> solve failed (<reason>), the table of N s ago kept`
  (before any table: `Refusal.FIRST_SOLVE`, NOT READY). A refused SETPOINT solve gives SETPOINT_REFUSED and keeps the
  accepted set points until Apply (`edited`) or a move away; on water trays, one that puts an unboiled table in force stands as a
  refused state. Any other refused solve stores the state it was asked of (`Asked`: the reference, the compounds held, and beside them the strong ions and the foam's
  factor) as `Refused`, which ends as the state taken is no longer `same` or, where the reboiler
  did not boil the solvent (`Refused.unboiled`), as the feed boils; a
  refused STEAM_RATIO solve sets rule A. A transient failure (`Failed.transientFailure`: deadline, worker failure,
  shutdown) is asked once more after `TRANSIENT_WAIT`. A solve that gives a product the column has no nozzle for is
  refused (`missingStation`, `Refusal.NO_NOZZLE`).
- SETPOINT and START solve the requested set points; every other the accepted ones at the unit's feed rate. The feed
  taken is the last cycle's rates (`taken`); with no cycle, `designTaken` scales the design's feed. The model is the
  feed island's, taken on the engine thread at submission (a feed port in no island submits nothing; the next cycle
  tries again), so V3's basis is that island's compounds. A warm seed on another basis is dropped; the seed is not
  saved.

**The condenser.**

- Water sides: `ColumnBlueprint.waterCooled(condenser)` names the water-cooled slot (`CONDENSER` for an exchanger,
  `TRIM_CONDENSER` for air then water, none for an air cooler); `ColumnStarts` takes every unit of it and their sides;
  `startColumn` keeps each side outside the column whose partner is held inside, at most `MAXIMUM_CONDENSERS` (else
  Start is refused).
- The debt: each cycle the water's share of the duty is owed (`owe`) in equal shares to each water side with a partner:
  `coordinator.owe(side, partner, share)` adds to that pair's heat in transit; the next cycle's comparison wakes the side where that moved its heat.
- The read (`heatRead`, at dispatch): `Read.column(due, seconds, ceiling, heatRate)`, `due` the transit less what was
  owed after start − fence, `ceiling` the accepted condenser temperature less `APPROACH_KELVIN` (at least 1 K),
  `heatRate` the shell's share of the last cycle's water duty at or before start − fence (`waterRate`) plus
  excess/`condenserHoldSeconds()`. `ExchangerRelay.plan` gives the transit back over the slice, no more than keeps the
  outlet at the ceiling; the rest stays owed. Every utility side (the condenser's water, the reboiler's heating, a
  pumparound's cooler) reads at most its duty's rate over the slice, on the heat's magnitude:
  due = sign × `owedOverSlice(sign × due, asked, seconds)`, `owedOverSlice` = min(due, asked × seconds),
  asked = heatRate + excess/`condenserHoldSeconds()`, sign = `Utility.sign()` (−1 for the reboiler, which gives). So a
  side moves its duty evenly over the cycle, a lump owed over many cycles is handed out at the rate, and a due of the
  other sign (more taken or given than owed) passes whole; the rest stays owed.
- The water valve: on a water side the column serves (`FluidWorldAuthority.columnServed`, whatever its mode) whose flow station is complete, the
  coordinator adds `Operation.column(valve, WATER_RANGE)` to the read, and `PassiveStepSolver.couple` sets the feed
  valve's mass flow to heatRate/(h(T_out) − h(T_in)), T_out = min(T_in + 10 K, ceiling). Without a complete station
  the water flows as its line lets it.
- Room: `condenserHoldSeconds()` × |water duty per feed| × design feed rate, less the shells times the fullest shell's
  transit as of the fence, with what outlets booked after the fence left out (`Owed.booked`). A water side that does
  not take the heat fills the room and the step cuts the feed: `LIMITED: condenser`.
- Status: a cycle's status adds `; air fans N %, P kW` where it knows the fans, and `; cooling water F kg/s, out at
  T °C` where the column sets a valve (`water`, a presentation read). A held side with no column read reads
  `ExchangerRelay.Read.NONE` and moves no heat.

**The reboiler's and pumparound coolers' utilities.** `ColumnStarts` takes the heat sides of every unit in `REBOILER`
and each `pumparoundCooler(i)`; `startColumn` keeps them by the condenser's rule (`utilitySides`), at most 6 a duty
(`Refusal.TOO_MANY_UTILITY_UNITS`). Each cycle owes −reboiler and −pumparound j, shared equally by their sides; `room`
is the condenser's rule, signed (`Utility.sign`; a pumparound's hold is of its set-point duty); a duty with no side has
no bound. A short reboiler gives HEATING_SHORT, a feed cut, no solve; a short pumparound cooler books what it takes
(PUMPAROUND_SHORT, a notice) and its band asks a relaxed solve ([column-operation.md](column-operation.md)). A pumparound
cooler's side reads `Read.column` with its ceiling at the draw tray's temperature less the approach and the
pumparound's own stream (`ExchangerRelay.ColumnStream`, `drawStream`): the draw liquid on the curve its table's solve
sampled, entering at the draw tray's temperature, at the design circulation (the set duty at the design feed over
`DesignBasis.paFall`). `ExchangerRelay.column` gives back no more than the wall moves from that stream through the
side's own cells and surface (`wallHeat`, read on the stream whose temperature changes the more); without a curve the
ceiling alone bounds it; the reboiler's side reads `ExchangerRelay.Read.heating` with its floor at the
bottoms' temperature plus the approach. A kettle's tube side the column serves takes its feed station, and the column sets its feed
valve to heatRate/(h(inlet) − h(floor)).

**A pumparound's kettle in steam service.** Where the design names a kettle for a pumparound
(`ColumnComponents.CoolerKind.KETTLE`, [machine-assemblies.md](machine-assemblies.md)), the pumparound passes its tubes,
which the column holds, and its shell is a boiler unit ([steam-generation.md](steam-generation.md)): no node of any
island, kept in the pumparound's utility sides as a cooler's water side is. `owe`, `room` and `rate` are the cooler's:
each cycle owes the duty into the pair's heat in transit (a saved fact). The unit takes it at its own cycle through
`PumparoundKettleHeat`:
- `owed(boiler, tick)` gives `Due(owed, most, draw, stream, seconds)`: the transit as of the tick less every owe and take
  dated after it; `most` = `owedOverSlice(owed, asked, seconds)` with `asked` = rate + max(0, owed − 2 cycles at the
  rate)/`condenserHoldSeconds()`; the draw tray's temperature in the table in force; the pumparound's stream
  (`drawStream`, null without a curve); one cycle's process seconds. Null where no running column with a table owes it.
- `kettleTakes(due, T_sat)` = min(`most`, circulation × (h(draw) − h(T_sat + `APPROACH_KELVIN`)) × seconds), the stream
  cooled on its curve down to T_sat + 5 K (`HeatSides.WATER_APPROACH`); 0 while T_sat + 5 K reaches the draw tray; `most`
  without a curve. `PumparoundKettleHeat.give` takes min(wanted, that), nothing where the drum has no reading yet or its
  last cycle raised BOIL_DRY or DRUM_PRESSURE_HIGH.
- `taken(boiler, tick, J)`: `coordinator.owe(shell, tubes, −J)` and one booked `Owed(tick, −J)`, so a read as of an earlier
  tick (`room`) gives it back. What the kettle leaves stays owed: the room fills and the cycle books what it takes
  (PUMPAROUND_SHORT, a notice), with no hold.
- The waits: a column cycle at t waits (`throughWaits`) while a kettle side's unit has a cycle before t not yet run
  (`Kettles.nextCycle`, wired in `FluidWorldAuthority` to `BoilerOperation.nextCycle`); the unit's cycle at τ waits for
  `cycledThrough(boiler, τ)`: no run, a run whose next cycle is after τ, or one with no table and no solve due by τ, owes
  nothing and does not hold it. So a take depends on ticks only.
- A kettle's shell on a pumparound that is no boiler unit (a kettle built for reboiler service) has room 0
  (`reboilerKettle`); `kettleService` rewrites its PUMPAROUND_SHORT text to name the service ("pumparound N's kettle is in
  reboiler service, not steam service: …").

**PA composition readouts.** The draw card uses the accepted solved tray's organic liquid. For an attached single cooler,
`ExchangerCoupling.booked` can retain a modeled process outlet temperature from the same dispatched curve, circulation and
accepted utility heat. `ColumnOperation` publishes it only with the matching draw curve and bulk composition. The PA return
card labels this reference and leaves pressure and phases unavailable. Zero accepted heat leaves the modeled temperature
at the inlet value. Replay can retain the last matched reference for the same draw curve. Phase selection and Copy use
the scheduled snapshot, with no process command.

**A column under vacuum.** Each side draw and the bottoms stand behind a pump of their own
([machine-assemblies.md](machine-assemblies.md); `ColumnUnit.ProductPump`, the facts' appended list). The column holds the
pumps, so the fluid network never sees the vacuum on a liquid product: its port starts at the pump's delivery, the stage's
pressure plus the liquid's density times the pump's rated head (`ProductDelivery.pressure`; an in-line pump its
`riseLimit`). A product pump without power stops the feed. The column's own top pressure is its design's: neither vacuum
device's curve moves it. What stands in the overhead sets the receiver:

- A vacuum pump on the receiver leaves it at the top's pressure: the sour water has a pump too, and the off gas leaves at
  `VacuumPump.MAXIMUM_DISCHARGE`.
- A steam ejector stands before the condenser, so the receiver stands at its discharge, `SteamEjector.RATED_DISCHARGE`
  (120 kPa): the off gas and the sour water leave through their valves alone, the distillate at the reflux pump's delivery
  from there.

**An ejector's motive steam** (`Port.MOTIVE`, an inlet station; `ColumnCycle.Motive`). A set in service draws the steam of
its whole curve at the design's top pressure whatever the column feeds (`SteamEjector.ratedSteam`), so the station buffers
and asks that rate. The cycle takes it first; it meets no tray, joins the overhead and leaves by the table's own rows for
its compounds (water with the sour water, air at the top), and its heat stands in the closed and the solved condenser duty
alike. The feed takes the share the set has of its steam: short steam reads `MOTIVE_SHORT` with the flow and the pressure
the set needs, none stops the feed. Steam under `SteamEjector.LEAST_MOTIVE` (844 kPa) cannot reach the atmosphere against
the rated discharge, so none enters: that is the port's pressure. A full product and a condenser at its limit cut the steam
as they cut the feed.

**The members' power.** `ColumnStarts` collects the air condenser's fan sides and the movers of `REFLUX_PUMP`, each
`pumparoundPump(i)` and, under vacuum, each product pump (a vacuum pump books its `maximumShaftPower`); `startColumn` keeps those it holds (`ColumnUnit.Members`). While `energy.machinesNeedPower` is on,
a member pump whose casing's train has no driver refuses Start (`ColumnPower.undriven`, `Refusal.NO_DRIVER`). Each
cycle (`powered`) each fan side books its fans over the span that ran at the last speed and says whether it has power
(banks without power hold natural draught: `airFeed(powered, natural)`, NO_POWER of member 0); each pump books its own
rated shaft power on the liquid it pumps (`InlineMovers.ratedShaftPower(mover, density)`) times the last cycle's share.
The density is the loop's organic liquid at its accepted node (`Run.pumpDensities`: the condenser, then each pumparound's
draw tray; free water left out, `organicLiquid`); with none yet, the 1000 kg/m³ design liquid. A casing on a shaft train
also hands its train a suction volume flow (`ColumnPower.pump`, `ShaftTrains.held`): the loop's modelled circulation
over its n parallel casings (`ColumnOperation.pumps`). The reflux loop's is the condensate returned plus the distillate
drawn (`refluxVolumeFlow`); a pumparound's is its draw stream over its density. With no estimate, the casing's rated
flow times the share. A pump without power gives NO_POWER with share 0. With the setting off, or `Members.NONE`,
nothing books.

**Time factor.** A cycle is `CYCLE_TICKS` online ticks and advances `cycleSeconds()` of process time; every per-cycle
rate divides by it. The windows are counts of cycles, so they answer in the same play time at any factor
(`inletAimSeconds(unit, port)`, `bufferSeconds(unit, port)`, `condenserHoldSeconds()`). A product's buffer is its receiver's level, 24 cycles
(`BUFFER_CYCLES`), and its outlet aims at half of it. An absorber's gas has neither: it goes by in the network. A make under
`LEAST_CYCLES` of the design's counts as none, and its outlet gives what the account holds over a cycle (`giveRate`).

**Instruments.** `ColumnSolve.Solved` carries the accepted `V3ColumnInspection` to the apply tick; `ColumnOperation`
reduces it to `ColumnUnit.Probes` (top, bottom and reflux pressure and temperature, internal mass-per-feed
coefficients; the denominator the reference's `alpha` × design feed rate, feed water included). On a trip flows read 0
and pressures and temperatures stay the table's; `DIFFERENTIAL` (`COLUMN:differential`, channel
`differential_pressure`) reads the live drop. `FluidWorldAuthority.columnInstrument` is read-only.

**The tab.** `AssemblyNetwork.Host.view` reads `AssemblyService.operation`, which projects the last cached cycle
and the saved design. The snapshot includes actual port rates and buffer fill, requested inlet and draw rates,
and expected product rates at the set feed from the last accepted split. Both flow bases use component amounts.
Hydraulics compares the final cycle's drop and fouling-adjusted flooding to the optional clean reference at the built
diameter. The solve metadata records its trigger, route and age since acceptance. Checkpoint replays without an original
route report Restored. Start, Stop and Apply are sequenced `OperationPayload` commands on the presentation
bucket; `AssemblyService.setpoints` clamps the feed to the design rate and refuses a wrong count;
`FluidWorldAuthority.editColumn` queues a set point and calls `ColumnOperation.edited`. A column that never ran gets a
stopped unit with no stations when its set points are applied. A linked DCS addresses the same operations by saved host
and master position. The console can acknowledge Stop while the port-removal event is queued. It publishes the stopped
view after the event commits. [Wired control and FE power](wired-control-power.md#a-column-on-the-dcs).

## Laws and constants

- Water valve: T_out = min(T_in + 10 K, ceiling); flow = heatRate/(h(T_out) − h(T_in)).
- Inlet gain clamp(1 + (aim − held)/aim, 0, 2); outlet rate produced × clamp(mass/aim, 0, 2).
- The constants are `ColumnOperation`'s (class map); `CYCLE_TICKS` is `PortAccounts`', shared with the stills. The
  column's fence is `fence()`, 0; `PortAccounts.FENCE_TICKS` (440) is the still's alone.

## Formats

- **Facts** (`ColumnFacts`, `FluidFacts`): a registration's `suspendedBy`, and the column units by identity (id, master,
  running, set points, stations, totals, condenser water sides, leaving, `airSurface`, utilities, members). Append-only;
  a field's default is the behaviour before it (no utilities: the duties stay free until the next Start; no members:
  nothing draws). Corpora: `src/test/resources/compat/fluid/schema-6/`, `schema-8/`, `schema-9/`, `schema-21/`.
  Facts schema 37: each station's tags after its solids, absent = null (`schema-37/`).
- Each port's levels and credits are kept back to its island's committed tick less the fence (`readFrom`), not only to
  the cycle's: a held island's late job reads its port's log as a prompt one would have.
- **State** (`FluidFacts.topologyState`, `columnState`, on the world list): each running unit's `ColumnUnit.State` after
  the queued events (table, enthalpies, `tableTick`, `applied`, `solvedCondenser`, levels and credits, the water and air
  fields, the probes, the `Flood` record, `pumparoundDraw`, the reference's pumparound duties; from format 54 each
  credit's solids and tags after its product, and the table's sump after its pumparounds' draw temperatures). A state that does not validate is dropped and that unit
  solves again. On a rebuild, accounts, their tags (`FluidFacts.Axis.tagsById`) and totals map onto the current axis, a removed component or solid is booked
  (`Restated`), `FluidFacts.settled` settles each unit on what stands, and `refresh` restores a run if the state's axis
  equals the current one and every product has a station. A restored run's next cycle is the one after its last logged
  level, on the grid.
- Not saved: arrival spans, the utilities' debts, the fans, the conditions, the refused set points and state, the
  advisories, the seed, the pending solve and the draw curves. After a load each utility's heat rate starts
  from the table, and a unit whose pumparounds have cooler sides asks one Start solve to sample its draw curves.
- **Shape**: `ColumnTrays.operating` (`ColumnDesignTags.writeOperating`, `ShapeRepair.SavedOperating.resolve`; an
  unreadable one repairs to none). `BuildFacts` already stores the complete shape by origin. When a legacy save
  lacks the build record, `SavedEquipment` reads existing shell tags through region storage without loading chunks.
  The lookup caches a found shape or a miss until the registry changes that origin or a searched chunk loads.
  Corpus `src/test/resources/compat/equipment/shapes-4.snbt`. The design's `CoolerKinds` (shape fields 20): one
  `ColumnComponents.CoolerKind` per pumparound by name, written only where a pumparound has a kettle; absent, every
  pumparound an exchanger; an unknown name reads an exchanger with a repair line (`ShapeRepair`). A column's component
  choices carry them on the wire, a count then each by its enum, last (`ColumnWire.writeChoices`, `readChoices`, read by
  `ProcessSimulatorNetwork`; protocol `icheme-41`).
- **Protocol**: the assembly protocol's operation view (`AssemblyView.operation`, `OperationPayload`,
  `AssemblyNetwork.encodeOperation`, `decodeOperation`; the DCS page reads the same bytes). Every number:
  [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| Conservation, the fence, plans, booking, solves' timing, rules A and B in the world, Stop and dismantle, utilities, power, reloads | `ColumnOperation` | `ColumnRunTest` (with `aColumnsProductsDoNotDependOnWhenItsIslandsJobsComplete`, `aHorizonPassedBeforeItsDeadlineFiresWithACycleDueBehindIt`, `aStoppedUnitWithNoStationsSurvivesTheFacts`, `aHeldPumpBooksItsRatedShaftPowerOnTheLiquidItPumps`, `parallelPumpsOnALoopEachTakeAnEqualShareOfItsFlow`) |
| A pumparound's kettle in steam service: the due, the take, the waits, reboiler service | `ColumnOperation` (`owed`, `taken`, `kettleTakes`, `cycledThrough`, `Kettles`), `PumparoundKettleHeat` | `ColumnRunTest` (`aPumparoundOwedToABoilerUnitIsTakenInFullAt10Bar`, `aBoilerUnitAt17BarOnA220DegreePumparoundTakesWhatItsStreamGivesAndTheColumnReadsPumparoundShort`, `aBoilerUnitWhoseSaturationAndApproachReachTheDrawTakesNothing`, `aColumnsPumparoundRaisesSteamInARealKettle`, `aKettleOnAColumnThatNeverStartsCyclesOnWithNoHeat`, `aPumparoundOnAReboilerServiceKettleReadsPumparoundShortNamingTheService`), `KettleSteamTest.aKettleAColumnsPumparoundServesTakesItsHeatFromTheColumnsSource`; the cooler kinds on the wire `ColumnWireTest.aPumparoundsKettleCoolerCrossesWithTheChoices`, in the shape `EquipmentShapeCompatTest.aPumparoundsCoolerKindReadsByNameAndAnUnknownOneIsAnExchanger` |
| Held devices, ports | `startColumn`, `PhysicalFluidTopology` | `ColumnSuspensionTest` |
| Tags in the accounts: closure, products, defaults, reloads, removal | `ColumnOperation`, `TagSplit`, `PortAccounts` | `ColumnTagsTest`, `TagSplitTest` |
| The column's bottom as a reaction site: hydrolysis, cores, coke and its deposit, the cracking, the sump's residence | `BottomSite`, `SiteReaction.crack`, `SplitTable.Sump`, `ColumnOperation` | `BottomSiteTest`, `ColumnTagsTest` (`theBottomHydrolysesTheChlorideAndMakesCoresInTheSump`, `aHotLongSumpCokesAndItsDepositFoulsTheTrays`, `withoutAnOffGasTheCrackedGasStaysInTheBottoms`) |
| The acid and base gases at the top: the sour water's ions and pH, the off gas, a total condenser, the ledger's conversion | `ColumnOperation`, `TopSplit`, `WorldTopologyLedger.converted` | `TopSplitTest`, `ColumnTagsTest` (`aColumnGivesItsAcidToTheTopAndTheSourWaterHoldsItAsIons`, `withTwiceTheAmmoniaTheSourWaterIsBasicAndHalfTheAmmoniaLeavesAsGas`, `withoutASourWaterAllTheAcidIsItsGasInTheDistillate`) |
| An amine in the plant: a cold loop, the boiling limit, refusals, reloads, the three amines, salts, ammonia, the hot hold-up's loss | `ColumnOperation`, `WaterTrays` | `AmineColumnRunTest` |
| Fresh solves with unloaded equipment | `SavedEquipment`, `ColumnOperation` | `ColumnRunTest` (`aColdReloadAsksForAFreshSolveFromTheRegistryOrAnOlderSavedShell`, `aLegacyShapeMissIsReadAgainWhenItsChunkLoads`) |
| A boundary line's regulation | `PortPlan`, `PassiveStepSolver.ports` | `RegulatingValveHoldTest` ([fluid-step.md](fluid-step.md)) |
| Probes, the live drop | `ColumnUnit.Probes`, `drop` | `ColumnProbeTest` (`theLiveDropIsTheSolvedOneAtTheTablesFeedAndItsDryPartGoesWithTheSquare`) |
| Facts, shapes, the wire, the page | `ColumnFacts`, `ColumnUnit`, `OperationView`, `OperationColumn` | `FluidFactsCompatTest`, `EquipmentShapeCompatTest` (`equipmentGates`), `AssemblyNetworkCodecTest`, `AssemblyPresentationTest`, `OperationColumnTest` |
| DCS and loops | `ColumnCommands`, `HoldLaws.column`, `ControlPlans.columnFeed`, `feedRate` | `ControlSystemTest`, `BuiltInInputsTest` |
| DCS Operation and commands with unloaded equipment | `ControlHosts`, `ControlService`, `ColumnStarts` | GameTest `ColumnOperationGameTests.aRestoredDcsRunsAnUnloadedColumnAndItsMembers` |
| In the game | the whole run | GameTests `ColumnOperationGameTests` (`aColumnRunsInItsPlantStopsAndLeaves`, `aDcsListsStartsAppliesStopsAndSeesABlockedProduct`, `aMenuReadAdvancesNoIsland`) |

Hand reviews, not gates: `ColumnOperationReviewWorld.aCrudeColumnRuns` and
`ColumnFailureModesReviewWorld.theFailureModesPlantRunsItsCases` (`runReviewWorldServer`, namespace `icheme_review`).
The crude review plant takes its sizes from the process simulator: `ColumnOperationReviewWorld.sized` runs Size all on a
one-column sheet of the same column (tower water on the free cooler ports) and `review` builds its diameter, units and
boundary bores, placed by their extents; it logs `review_operation sizing` lines. The column tests, the tutorial unit and
the failure-modes plants keep the fixed units of `Options.REVIEW` or their own.
Off-line tools: `tools/column-operation/`, `tools/valve-hold-probes/`, `tools/column-failure-modes/`.

## Traps

- A column's cycle never runs on a packet or a menu: `ColumnOperation` is driven by the scheduler's due deadline and by
  island commits; `due` guards re-entry with `cycling`.
- The first cycle after a load can wait: a cycle needs its inlets through its tick.
- A save written while the fence was 440 ticks loads unchanged (its logs reach further back than the reads now need):
  its first slices read the cycles the old fence still hid, so each outlet's plan and each utility's read jumps once, by
  at most 4.4 cycles of production or duty; an outlet never offers more than its account holds.
- At a fence of 0 a slow port island sets the column's pace: each cycle waits for it, and the other ports wait for the
  cycle (`readyWaits`, `throughWaits` count it).
- Never set a port's target from anything but `plans`: the fence is the only thing that keeps a run independent of job
  timing.
- A boundary valve's target changes each slice: identity comparisons that decide "same line" ignore a flow valve's
  target (`PassiveNetwork.Pipe.Identity.line`).
- `ScheduledTransfer` is not a port, and nothing in the runtime makes one ([fluid-interval.md](fluid-interval.md)).
- An ejector's steam is no stripping steam: it is in no steam row, no table solve and no steam ratio. Its station is
  skipped where the inlets are read as rows (`BuiltInInputs`, the view's streams).
- A running column is mechanically still joined: read `suspendedBy` first when you walk the registry.
- A refusal that never ends (a stopped service, or the world's lambda refusing because the feed port is in no island)
  holds the cycle at the solve's apply tick until the port's island forms or the unit stops.
- The column's wakes are dated; `Converters`' port wakes (`portsMoved`) and the controls', shafts' and valves' wakes
  are not, and still materialise to the moment they are acted on.
- `Refusal.NO_DRIVER` is an assumption the owner may veto (batch `2026-11-10-column-failure-modes`).
- Member designs carry the Standard and Low-dP crossflow choices through sizing, sent designs, Import and assembly
  matching; the running column's solve and duty contract do not depend on them, and a layout or type mismatch is an
  assembly issue.

**Snapshot:** `d6e5eb530`, 2026-12-25 (batch 2026-12-25-amine-absorption). Batch 2026-12-31-hold-17039: `a3d206a7b`, 2026-12-31.
