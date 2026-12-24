# Shaft trains: drivers, electric stores, machine health, pages and the Create coupling in the world

Up: [code guide](README.md). The laws these run on (curves, NPSH, wear rates, drivers' steps): [rotating-machinery.md](rotating-machinery.md).
The islands, checkpoints and buckets: [runtime-engine.md](runtime-engine.md), [runtime-saves.md](runtime-saves.md),
[runtime-presentation.md](runtime-presentation.md); the movers' rows: [fluid-laws.md](fluid-laws.md); the machine shapes:
[equipment-designs.md](equipment-designs.md), their structures: [equipment-structure.md](equipment-structure.md); the
screens: [client-screens.md](client-screens.md); FE cables and control: [wired-control-power.md](wired-control-power.md).

## Read this when

- A casing stands while its driver runs, a train stands with `NO DRIVER`, `TWO DRIVERS` or `GEAR LOOP`, or a part's page
  reads `LOOSE` or `HELD`.
- A motor, steam turbine, generator, gearbox, creative motor, prime mover or Create coupling does not turn, says
  `TRIPPED: NO POWER`, `NO ROTATION`, `NO FUEL` or another status word at the wrong time.
- A unit's FE port takes or gives the wrong energy, an air cooler or induced tower says `NO POWER` or `UNMETERED`, or a
  config key under `energy`, `create` or `machines.wear` misbehaves.
- A pump, a dry screw, a centrifugal compressor or a steam turbine loses health, fails (`FAILED`), or a repair kit is
  refused.
- A machine's page, a casing's Drive group, a pump's Suction and Health groups or its curve show the wrong numbers.
- A running column's pumps or fans book the wrong power, or Start refuses a column whose machines have no driver.
- You add a driver kind, a shaft part or a Create-facing class.

## What it does

Machines and drivers are joined by **shaft blocks** into **trains** (`ShaftNetwork.compile`): one driver per train,
gearboxes join lines. Parts change by queued events (`ShaftTrains.Event`), applied at the tick drain. At an island's
dispatch the engine sends each driven machine its speed share, a reciprocating frame its displacement, a governor valve
its target, a fan unit its power limit and a failed machine its closure as `ShaftPlan`s. At a commit the trains record
each machine's shaft power; at the coordinator's decision points each train that booked steps its driver once
(`ShaftTrain.step`). Drivers, fans and generators have **electric stores** in joules behind an FE port at their terminal
box (`ElectricStores`, `TerminalEnergy`). Machines with a fault keep a **health** fact that their faults wear down
(`MachineHealth`); a repair kit restores it. With Create installed, a **Create coupling** or a native Create shaft drives
a train at Create's speed up to the stress its network spares (`compat/create`). Nothing here runs on the tick loop.

## Class map

Paths are relative to `src/main/java/com/wormzjl/icheme/`.

| Class | Role | Lines |
|---|---|---|
| [`science/fluid/network/ShaftPlan`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/ShaftPlan.java) | A slice input keyed by device identity: `Kind` SPEED (share of rated), DISPLACEMENT (m³/s, with the shaft power the frame's motor can give, W, in `second`), GOVERNOR, FANS, FAILED (0 closes, 1 reopens), BURNERS, FUEL, FLARE, EXHAUST, TRIM, REACTION; `apply(graph, plans)`, `planned` | 213 |
| [`runtime/fluid/ShaftTrains`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShaftTrains.java) | The world's trains, `IslandCoordinator.Shafts`: `plans` (at dispatch, reads), `booked` (at commit and replay, records), `decide` (one driver step per train per tick for the trains that booked); `Event` Put, Remove, Configure, Reset, Governor, CreateInput, Hold (at most `MAXIMUM_EVENTS`), `apply` at the tick drain; `held` (a column's member, with its reconstructed duty `Duty.columnPump`), `motorPower` and `freed` (what a frame's motor can give it, and whether that frees a stalled one), `failures`, `view`, `unitOf`, `driverOf`, `drawnSize`, `forget`, `time()`; `STEAM_K` | 1788 |
| [`runtime/fluid/ShaftUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShaftUnit.java) | A part as saved: id, kind, position, axis, `End`s, fluid device, rated power, design speed, poles, drive, `Settings(running, mode, setPoint, powerLimit, ratio)`, trip; `State(speed, previousSpeed, previousMeasured)` in the topology state; `held`: engine state, in the topology state's held list, never a fact | 90 |
| [`runtime/fluid/ElectricStores`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ElectricStores.java) | One store per powered unit (motor, generator, air cooler side, induced tower basin): `receive`/`extract` (FE now, nothing wakes), `draw`/`give` (at a train's step), `booked` (fans and in-line movers at commit), `member` (a column's member), the cadence every `CADENCE` ticks (rest booking, restart, facts to the ledger); `fanDraw`, `towerDraw`, `feJoules`; `Settings(joulesPerFE, needPower)` | 756 |
| [`runtime/fluid/MachineHealth`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/MachineHealth.java) | Health per machine device (a fact only below 1): `faults(control)`, `worn`, `pump(registration)`, `booked`, `cadence`, `plans` (FAILED), `queue`/`apply` (a `Repair`); each device's standing fault and its intensity (state); `status` words; `GAS_RATIO` | 663 |
| [`runtime/fluid/PrimeMovers`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/PrimeMovers.java) | Driven by `ShaftTrains`, on the server thread: the heat fired from the fuel void's inflow times its LHV (`Burners.perKilogram`), the governor's fuel target and a gas turbine's coil gas; status words | 353 |
| [`runtime/fluid/ColumnPower`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ColumnPower.java) | A running column's members' power: a casing (`ShaftTrains.unitOf`) to its train, with its suction volume flow, an in-line pump to its own store; a vacuum pump books its largest power, a steam ejector none; `undriven` (reflux, pumparound and product pumps, by name) | 93 |
| [`runtime/fluid/MachineView`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/MachineView.java), [`MachinePresentation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/MachinePresentation.java) | One part's page view (status, speed, shaft power, electric power and FE/t, settings, trip, rating, store share and seconds left, governor valve, gearbox ratio, turbine steam, `Coupling`, `Fuel`); sessions: replay on open, the buckets after, one unanswered edit per session | 156, 97 |
| `world/level/block/ShaftBlock`, `ShaftParts`, `ShaftCommand`, `CreativeMotorBlock` | The `shaft` block (drawn size from the train's torque, `ProcessUnit.shaftPixels`; before its train draws it `ProcessUnit.SHAFT_DEFAULT_SIZE`; no block entity; a creative motor's train draws the torque its machines take at their drawn ends, `ShaftTrains.usersTorque` with `ProcessUnit.drawnTorque`, and its stub the same, `CreativeMotorBlock.SIZE` set by `ShaftHost.resize`); the queued part events; `/icheme shaft` (operators: list, settings, start, stop, reset, ratio); the `creative_motor` block | 81, 166, 101, 88 |
| `world/level/block/entity/TerminalEnergy` | The FE capability on a structure's terminal cell, every face; consumers receive, a generator extracts | 68 |
| `world/item/RepairKitItem` | `repair_kit`: queues `MachineHealth.Repair` on an in-line pump's, compressor's or control valve's pipe block; refused and kept on constructed equipment; consumed only when accepted | 104 |
| [`network/MachineNetwork`](../../../src/main/java/com/wormzjl/icheme/network/MachineNetwork.java), `world/inventory/MachineMenu` | `machine_state`, `machine_edit` (checked at receipt by `checked`, queued as a shaft event; also sent by the device page of a machine that is its own driver, below), `machine_open_driver` (a casing's or turbine's page opens its driver's), `machine_datasheet`; a head-regulation edit on a steam turbine is refused, Duty on all but a prime mover | 486, 137 |
| `client/gui/screens/inventory/MachineScreen`, `client/gui/common/MachineColumn`, `DriverDoor`, `PumpCurve`, `MotorCurve` | The machine page and its door (a steam turbine's and a prime mover's: readings only); an own driver's groups on its device page; the pump's curve (H(Q), NPSH3(Q), 4 × NPSH3 dashed, NPSHA); the motor's curve | 454, 298, 201, 72 |
| `client/DriverSounds`, `client/MoverSounds` | The drivers' and movers' loops on their watches, handed to the one sound budget ([effects.md](effects.md)); the plunger pump has its own loop (`MoverSounds.casingLoop`) | 135, 142 |
| `compat/create/*` (`CreateCompat`, `CreateCouplingBlock`, `CreateCouplingBlockEntity`, `CreateCouplingRenderer`, `CreateCompatClient`, `CreateShaftBlock`, `CreateShaftBlockEntity`, `CreateBridgeBlockEntity`) | The only package that names a Create, Ponder, Flywheel or Catnip type; `IChemE` calls `CreateCompat.register` only when `create` is loaded. The coupling is a stress consumer; `CreateShaftBlock` is the industrial shaft with a native Create endpoint (`CreateBridgeBlockEntity`): kinetic callbacks queue observations, engine decisions publish a finite shaft capacity | 56 to 188 |

## Main flow

1. A placed structure with shaft ends, a shaft block, a creative motor or a Create coupling queues a `Put`
   (`ShaftParts`); a removal a `Remove`. They apply at the tick drain (`ShaftTrains.apply`), and only then do trains
   recompile (`ShaftNetwork.compile`). A train is state; its key is its lowest part identity.
2. At an island's dispatch, `ShaftTrains.plans` gives each driven machine its speed share (from the driver's speed and
   the gear ratios), a frame its displacement and the power its motor can give it (`motorPower`: a variable motor's limit at
   its speed less the train's other loads, an even share at least; 0 with any other driver), a governor valve its mass target, a fan unit its limit and a failed
   machine its closure, in one map per dispatch in a fixed order (fans, burners, prime movers, flares, shares and
   governors, then health). `ShaftPlan.apply` writes them into the graph.
3. The worker solves every mover on its law. At the commit `booked` records each machine's shaft power and a turbine's
   `SHAFT` transfer; fan units and in-line movers book their draw (`ElectricStores.booked`); machines book their wear
   (`MachineHealth.booked`).
4. At the decision points `decide` steps each train that booked: demand is the driven machines' booked shaft power over
   their gears; `ShaftTrain.step` gives the next speed, trip and status. A motor draws from its store
   (`ElectricStores.draw`; an empty store gives `NO_POWER` and steps again stopped), a generator gives into its own
   (`give`, within `SPEED_WINDOW` of its rated speed). A speed past the deadband, a trip, a start or a reset wakes the
   driven islands (`IslandCoordinator.shaftsMoved`), and so does a motor that can give a stalled frame more than it had
   (`freed`). A frame its motor held below its displacement (`Duty.stalled`) makes the status `CURRENT LIMITED`.
5. On the presentation cadence a resting unit books its last power, a stopped unit whose store holds its restart share
   restarts, a machine at 0 health fails, and the stores' and health facts go to the ledger. Pages and the Drive, Power,
   Suction and Health groups read what was decided; no read solves.

**Orders** (batch 2026-12-01-control-system, brief 8). A controller's write on a drive or a generator is an order
(`DriveOrder`: run, a mode and its target), a slice input from `ControlPlans` read through `Host.order` and never saved.
`settings(u)` gives the settings in force, the order over the unit's own (`DriveOrder.over`: a generator's power target
is its power limit, 0 or less stops it). Every reader of a unit's settings at a step or a dispatch goes through it:
`step` (the linked-casing path's mode), `driver(d, powered)`, `generators`, the steam turbine's governor `open` and the prime
mover's fuel `open` at dispatch, and the view's STOPPED word. The Configure edits and the page's settings stay the
player's own. In `step` an order's target replaces the set point (SPEED: rpm, clamped below by the lowest speed and above
by `MAXIMUM_RPM` for a variable motor, the design speed for a turbine or a prime mover, else the set speed); a flow or
pressure order goes through `Duty.flowSpeed` / `pressureSpeed`, the same function as the cached share (a frame's pressure
through the secant, below); an order whose
target is not above 0 asks `Motor.LOWEST_SPEED`, stepped down as the shut valve's trim steps it (the unit's own unset
set flow keeps NO DUTY TARGET). A unit's run in force going from running to stopped, by Configure or by an order
(`ordered`, from `controlInputsChanged`), takes one path (`ran`): a gas turbine cuts its coil's gas off at that tick
(`PrimeMovers.stopRecovery`) and wakes the coil's island. A new or changed
order marks its train fresh (`FluidWorldAuthority.controlInputsChanged` → `fresh`), so at a decision point the
controllers decide first (`decisions.decide`: plans commit, trains marked), then `shafts.decide` steps the fresh trains
and `publish` sets the governor and fuel targets and shares, then `ports.decide`: a reading reaches the speed in the same
decision point. `Machine` and `machine(driver)` give a law the casing a driver regulates (flow, pressure, density, its
word); `sameTrain(unit, device)`. With no order every train steps as before. Tests: `DriveOrderTest`, `DriveLawTest`.

## Contracts

**Plans and booking.**

- A casing's speed is not a fact: `FlowControl.Machine.speed` is the train's slice input; a connection that differs from
  the dispatched one only by its plan is the same control (`ShaftPlan.planned`); a change of speed reaches a certified
  island only through `shaftsMoved`.
- `plans` holds a train's `Run` (power, output and duty as arrays aligned with `train.driven()`); `Duty` solves each
  speed share on the step's first read; `publish` after `decide` or `held` walks only the stepped trains' parts. The units
  are `WorldTopologyLedger.shafts()`, a read-only live view, with a cell index (`shaftAt`).
- What the driver pays is `InlineMovers.shaftPower(mover, massFlow, head, density, pressure, kappa, wetShare)`, the
  solve's own function at the slice's average flow, the booked head and the suction's heat capacity ratio and wet share
  (`PassiveStepSolver.suctionKappa`, `wetShare`): a machine its law's shaft power over the wet share; a set-flow pump its
  ideal work over `InlineMachines.SET_FLOW_PUMP_EFFICIENCY`; any other mover its power. `ShaftTrains.booked` (machines,
  compressors) and `ElectricStores.booked` (in-line movers) charge it. Electricity in = work to the fluid + a pump's
  hydraulic loss + a compressor's recycle work below surge + the motor's and drive's losses (`Motor.electricPower`,
  `InlineMachines.electricPower`).
- A failed machine (health 0) gets a `FAILED 0` plan: a machine at no speed, a set-flow pump switched off, a turbine's
  admission shut, its settings kept. `ShaftTrains.failures` merges the health plans into the trains': a health
  `FAILED 1` (a repaired pump back on) never replaces a `FAILED 0` already planned (an unpowered in-line pump's close), a
  health `FAILED 0` replaces anything. After a repair a turbine's `GOVERNOR` plan opens it again.
- Solids wear liquid movers and liquid ring pumps (`SOLIDS`), and a control valve's trim (`MachineHealth.trim`, its
  record made at its first wear): a failed trim stands open (`ShaftPlan.Kind.TRIM`), a kit works only while no flow
  passes (`NOT_IDLE`), and constructed machines are repaired with the Equipment Constructor ([integrity.md](integrity.md)).

**Electricity.**

- 1 FE carries `energy.joulesPerFE` × the time factor J of process energy (`ElectricStores.feJoules`), so a machine draws
  the same FE per tick at any factor; stores keep joules, so a config change keeps the energy they hold. Draws and
  bookings integrate `ticks × time.tickSeconds()`. `energy.machinesNeedPower` false books nothing and stops nothing.
- Powered units include a motor or generator (shaft unit), an air cooler's process side (its `HeatUnit.fanCount` fans,
  one `FAN_POLES` motor each), an induced-draft tower's basin, a fired heater's combustion-air fans, an electric
  still's pot and an in-line mover. `PowerTerminals` maps `ShapeRasterizer.terminal` or the mover's pipe to that
  unit's store. The equipment transfer path works with the terminal chunks unloaded.
- Store windows are counts of cycles (`ElectricStore`), the same play time at any factor; a motor's store keeps its own
  buffer and restart share (`MOTOR_BUFFER_PERIODS`, `MOTOR_RESTART_PERIODS`). A motor also needs a live FE source:
  breaking its cable or losing its source stops it at the next engine decision and preserves its stored joules.
  `PowerNetwork` checks its saved circuit and neighbours without moving FE. Foreign sources require a loaded
  capability. A non-motor unit saved without a store keeps `UNMETERED`.
- An empty store stops a motor (`TRIPPED: NO POWER`, not latched) and holds a fan unit's fans at `fanLimit` 0
  (`AirCooled.withFanLimit`, `CoolingTower.withFanLimit`): the louvers stay open and the air falls to natural draught.
  The fan limit is a dispatch input, never a fact.
- A generator's load is the room its store has left (`generatorLoad`), so a full store sheds load. Charged
  generators supply adjacent terminals and wired circuits at the store's FE output rate.
- A new in-line mover takes a metered, empty store and stands closed with NO POWER until it receives FE.

**Health and repair** (`MachineHealth`).

- `faults(control)`: a centrifugal pump CAVITATION, DRY, LOW_FLOW; another liquid mover CAVITATION, DRY; a dry screw
  LIQUID; a centrifugal compressor (casing or in-line) WET_GAS; a steam turbine WET_EXHAUST. `booked` reads each fault's
  intensity at the committed slice: `PipeObservation.npshRatio`, `dry`, the screw's liquid share, for LOW_FLOW the
  committed flow over the suction's density against the rated flow at the speed share, for WET_GAS
  `PipeObservation.condensedShare`, for WET_EXHAUST the condensed mass share of the turbine's own exhaust (one PH
  equilibrium at the exhaust pressure and the inlet enthalpy less the shaft work, `PassiveStepSolver.exhaustMoisture`, less the
  onset's rise at the row's second-end pressure, `Wear.wetExcess`; no
  read where it does not answer). Booked over the slice's process time (`MachineHealth.book`).
- A repair kit on any mover casing (`Kind.mover()`), a steam turbine or an in-line device's pipe block queues
  `MachineHealth.Repair`: every device with a health record (`worn`) is repaired, another answers `NOT_A_PUMP`. A failure
  and a repair wake the island. `machines.wear.enabled` false books nothing and closes nothing.
- Status words, in priority on the message display (`FluidWorldAuthority.withHealth`): `FAILED` > `LIQUID` >
  `LOW FLOW` > `CAVITATION` > `GAS` > `WET GAS` > `WET EXHAUST` (raw words, no lang key). On the casing's shaft row
  (`ShaftTrains.view`) `FAILED` replaces every train word; a fault word replaces only the train's own run word.

**Readings and sounds.** `FluidView.Pump` (NPSH available and required, gas share, health, `lifePlaySeconds`, a casing's
`Curve`); the device screen's Suction and Health groups and `PumpCurve`; a compressor's and a turbine's health on their
page, their NPSH rows "—". `MoverState` carries the speed share, a pump's crackle and churn bytes and an in-line pump's
rpm; loops `pump_cavitation`, `pump_gas` over the casing loop; drivers play `motor_running`, `generator_running`,
`turbine_running`, `engine_running`, `engine_running_medium` (`UnitDesign.mediumSpeedEngine`), `gas_turbine_running`
(`DriverSounds`, watched by `driver_watch`/`driver_state`); pitch is rpm over the loop's authored rpm
(`UnitDesign.PUMP_LOOP_RPM`, `MOTOR_LOOP_RPM`).

**Prime movers** (`PrimeMovers`). A target past the valve deadband wakes the fuel island. Status words `NO FUEL`,
`WRONG FUEL`, `FUEL NOT COMBUSTIBLE`, `LOW FUEL PRESSURE`, `LOW FUEL`. State only: a load starts every set unfired and it
lights itself. The control valve source `ENGINE`; the heat unit `PRIME_MOVER` with side `EXHAUST`
([heat-exchangers.md](heat-exchangers.md)).

**Duty share** (`ShaftTrains.dutyShare`, a prime mover on `Mode.DUTY`). After `generators` decides each generator's load
from its store's room, `dutyShare(run, driver)` cuts every generator of the train by one share,
`dutyShare(cap, generators, others)` = `(cap − others) / generators` (at most 1, at least 0), where `generators` and
`others` are the members' shaft power (booked power over member efficiency) and `cap` is the smaller of the duty and the
net shaft power the set's last fired fuel gave (`run.available`, set before the cut); a stopped or tripped set's duty is
0. A generator's output and shaft power scale together and never pass what the fuel paid for, so no energy is made; the
other machines are not cut, and a load over the duty slows the train (`ShaftTrain`'s `DUTY LIMITED`,
[rotating-machinery.md](rotating-machinery.md), "Drivers"). A set that capped its own power below its generators' load
would slow off their speed window and hunt: the cap belongs at the load. The call returns the duty's request,
`dutyRequest(duty, generators, others)` = the load before the cut, at most the duty: where it passes the step's governor
power (the fuel still follows a load step or a start), the step's governor asks it, at most the gearboxes' limit, and the
set says `LOW FUEL` until the fuel arrives.

**A machine that is its own driver: its device page.** A steam turbine, a gas turbine and a combustion engine open their
device page on a right-click. Its Overview leads with the driver's own groups (`DriverDoor`): Control (a turbine's Trip and
Run, a prime mover's Off and On), Regulate (a turbine's Speed, Flow or Pressure; a prime mover's Speed or Duty; the set
speed in rpm, or the duty in % of the rated net shaft power) and a prime mover's Supply (the fuel's pressure at its inlet,
the supply full fuel needs). `ViewBuilder.drive` carries the unit's own settings as `FluidView.Drive.control`
(`DriverControl`: run, mode by name, speed share, duty W, rated speed, and for a fuelled set its supply and required supply;
null for any other device). Apply on that Overview sends `MachineNetwork.edit` with the menu's command as the sequence;
`MachineNetwork.receive` hands it to `FluidNetwork.shaftEdit`, which checks the fluid menu (`allowed`), takes the unit of
the menu's device (a steam turbine or a prime mover, else "this device sets no shaft"), checks the edit with
`MachineNetwork.checked` against the unit's projected settings and queues a `ShaftTrains.Configure`; its outcome is the
menu's reply. `checked` is the one edit check of both pages: a motor's and a turbine's speed between `Motor.LOWEST_SPEED`
and the motor's `MAXIMUM_RPM` or the turbine's `MAXIMUM_SHARE` of its rated speed, refused in rpm; a prime mover's speed
share between `PrimeMover.LOWEST_SPEED` and 1, its duty above 0 and at most its rated net power, each keeping the other's
value. The machine page of these three reads only (`MachineColumn.Kind.ownDriver`): nameplate, shaft, steam or fuel, and the
turbine's Governor line. A steam turbine on Flow or Pressure regulates as a motor does, over its data cable (below).

**The linked casing** (`step`, for every kind whose `ShaftNetwork.Kind.regulatesOverDataLink` holds: a motor, a creative
motor, a steam turbine; in any mode but Speed). The driver regulates the one driven casing whose fluid device its data
cables reach (`regulated`, through `host.linked` on its data socket's host: a turbine's fluid device, whose structure carries
the socket, else the unit): none says
`NO DATA LINK`, several `MULTIPLE DUTIES`. It reads that casing's duty sample, booked at the casing's own commit
(`booked`: `Run.duty`), and turns the target (the casing's set flow or set pressure, or a controller's order) into a
speed on the casing's curve (`Duty.flowSpeed`, `pressureSpeed`; Head below), or the shut series valve's trim. A frame gives
one flow at any pressure, so its `pressureSpeed` is NaN and its discharge pressure is held by the secant
(`SpeedControl.regulate`, from `Motor.LOWEST_SPEED` to `REGULATED_TOP`). No target
says `NO DUTY TARGET`. The speed goes in as `requestedRpm` and the driver is stepped at it (`Driver.atSpeed`, Mode
SPEED), clamped between `Motor.LOWEST_SPEED` of its design speed and its top (a motor's `MAXIMUM_RPM`, a turbine's design
speed, a creative motor's set speed), so a turbine's governor asks the steam that speed needs and says `STEAM LIMITED`
when short. A word holds the last speed: the driver is stepped at it and its status reads `<word> / LAST SPEED`; at rest
it stays at rest. Each step measures afresh (`run.measured`, `run.target`, NaN under a word); no casing is read through
the shaft. Where the casing's curve gives no speed (a dry suction, a held column casing under an order) the step keeps the
driver's mode and `ShaftTrain.regulated` runs the secant on the measure. `ShaftUnit.State.previousMeasured` is the last
step's `run.measured`, saved; only that secant reads it. The DCS orders a turbine only by speed (`ControlOutputs.drive`),
and `machine(driver)` (a controller's view of the regulated casing) serves motors and creative motors.

**A running column's members** (only under `energy.machinesNeedPower`). A running column holds its pumps and air-cooler
fan sides, so no island commit books them; the column books them at each cycle ([column-run.md](column-run.md)):
`ShaftTrains.held(device, shaftPower, volumeFlow)` stands for a held casing's island booking and steps its train at once, at most
once a tick (true when the driver turns with no fault and no trip). A centrifugal casing also gets a duty sample
(`Duty.columnPump`): the column's suction volume flow at the casing's speed share, with no density, so its head is read
from its own curve (`Duty.pumpHead`), not measured. `ElectricStores.member(id, power, to)` draws for a
fan side or an in-line pump, then reports `powered`; `InlineMovers.ratedShaftPower(mover, density)` is a held pump's power at its
rated flow, its law evaluated on the pumped liquid (`DESIGN_LIQUID_DENSITY` 1000 kg/m³ where none is known; `ratedDraw`
its electric power), booked times the cycle's share of the set feed. The flows and densities come from the column
([column-run.md](column-run.md), "The members' power").
`ColumnPower.undriven` finds a casing whose train has no driver, which Start refuses.

**Head regulation** (`ShaftTrain.Mode.REGULATE_HEAD`, motors and creative motors only; `MachineNetwork` refuses it on a
steam turbine). The driver regulates the one casing its shaft train drives and its data cable links (`regulated`: else
`NO DATA LINK` or `MULTIPLE DUTIES`). Its target is the casing's rated head (`CentrifugalPump.ratedHead`); a casing with
no centrifugal law gives `NO DUTY TARGET`. Each step asks the speed at which the casing's curve gives that head at the
last duty sample's suction volume flow (`SpeedControl.requiredHeadSpeed`, a bisection between `Motor.LOWEST_SPEED` and
`REGULATED_TOP`), through the member's gear ratio. The head read back (`run.measured`) is a booked slice's rise over its
suction density, or a held casing's head from its curve. Before the first sample the drive asks the speed on the
zero-flow curve. The request is a set speed (`Driver.atSpeed`), so no secant runs on the head; the driver's speed
clamp, its current and power limits, the gearbox limit and the trips still apply.

**Registry first.** A chunk load queues its shaft parts (`WorldTopologyLedger.shaftsIn`). The re-alignment
(`RegistryRealignment`) places a lost shaft block on its unit's axis at its drawn size (`ShaftTrains.drawnSize`), a
creative motor facing its end, a Create coupling with its shaft side at its end (only with Create:
`ShaftParts.couplingState`), and turns one standing another way back. A part whose cell another block holds is held (a
queued `Hold`): it leaves its train, which splits there, its page says HELD, and its identity joins the topology state's
held list; a held structure holds its unit (`StructureRealignment`). A player's placement in the cell rebuilds the part.
`ShaftBlock`, `CreativeMotorBlock` and `CreateCouplingBlock` queue nothing while `FluidDeviceBlock.quiet()`. A world
opened without Create forgets its coupling units (`ShaftTrains.forget`).

## Laws and constants

The laws are in [rotating-machinery.md](rotating-machinery.md). Here: `ShaftTrains.MAXIMUM_EVENTS`, `STEAM_K`;
`ElectricStores.CADENCE`; `MachineHealth.GAS_RATIO`; `ProcessUnit.SHAFT_DEFAULT_SIZE`. Config (`icheme-common.toml`,
read by `IChemE.joulesPerFE`, `machinesNeedPower`, `stressPerFE`, `wearSettings`): `energy.joulesPerFE`,
`energy.machinesNeedPower`, `create.stressPerFE`, `machines.wear.enabled`, `machines.wear.cavitationProcessHours`,
`machines.wear.dryProcessMinutes` (process time).

## Formats

- Facts ([FORMATS.md](../FORMATS.md#saves), `FluidFacts.SCHEMA`; the machine section `MachineFacts`,
  [runtime-saves.md](runtime-saves.md)): the shaft units, the electric stores, an air cooler side's fan count and the
  machines' health below 1; `ShaftTrain.Mode` and `Trip` by name. Corpus images under `src/test/resources/compat/fluid/`.
- State: a driver's `ShaftUnit.State` and the held list in the topology state; trains, plans, standing faults are not
  saved.
- Wire on `NetworkProtocol.VERSION` ([FORMATS.md](../FORMATS.md#wire-protocols)): the machine pages, the mover and
  driver watches, a casing's `FluidView.Drive`, a fan unit's `FluidView.Power`, a pump's `FluidView.Pump`.
- Create is optional (`neoforge.mods.toml` `optional`); Create, Ponder, Flywheel, Registrate and KubeJS are
  `compileOnly` plus `optionalModRuntime`; `-PwithoutCreate` drops them from the dev, test and GameTest runtimes
  ([verification.md](verification.md)).

## Tests and gates

| Rule | Owner | Test |
|---|---|---|
| A driver's speed, trip, status in the world | `ShaftTrains.decide` | `ShaftCouplingTest`, GameTest `ShaftTrainGameTests` |
| A mover's row, cavitation, gas, turbine connection, plans | `FlowControl`, `PassiveStepSolver`, `ShaftPlan` | `MachineMoverTest`, `TwoPhaseMoverTest`, `SteamTurbineConnectionTest`, `ShaftPlanTest`, `PumpCavitationTest` |
| FE stores, NO POWER, generator | `ElectricStores`, `TerminalEnergy` | `HeatUnitPowerTest`, GameTest `ElectricGameTests` |
| The time factor on stores and wear | `ElectricStores`, `MachineHealth` | `TimeFactorElectricTest`, `MachineHealthTest` |
| Health, failure, repair | `MachineHealth`, `RepairKitItem` | `MachineHealthTest`, `MoverHealthStatusTest`, GameTest `PumpHealthGameTests` |
| What a driver pays for its machines | `InlineMovers.shaftPower`, `ShaftTrains.booked`, `ElectricStores.booked` | `ShaftPowerBookingTest` |
| Head regulation on a held column pump | `ShaftTrains.step`, `Duty.columnPump` | `DriveOrderTest.aHeldPumpStartsAndItsMotorHoldsRatedHeadAsFlowChanges` |
| Create coupling | `compat/create/*` | GameTest `CreateCouplingGameTests` (with and without Create) |
| Saved shaft units, stores, health | `FluidFacts`, `WorldTopologyLedger` | `FluidFactsCompatTest`, `FluidCheckpointCodecTest` |
| Page and group data | `MachineView`, `MachinePresentation`, `MachineNetwork`, `MachineColumn`, `DriverDoor`, `PumpCurve` | `MachineColumnTest`, `DriverDoorTest`, `PumpCurveTest`, `DeviceColumnTest`, `FluidPacketCodecTest` |
| The edit check of both pages | `MachineNetwork.checked` | `MachineNetworkCheckedTest` |
| A duty's cut of the generators' load | `ShaftTrains.dutyShare` | `ShaftTrainsDutyShareTest` |

## Traps

- **Nothing outside `compat/create` may name a Create type**: a pack without Create must load (`client/Outlines`
  replaced Catnip's outliner for that reason).
- **A train is state**: its key, its run and its plans are recompiled; only the units are facts.
- **A held casing books through the column**, not its island: reading `ShaftTrains.booked` alone misses a running
  column's pumps.
- A part whose cell another block holds leaves its train and splits it: a train can lose its driver to a held part and
  stand with `NO DRIVER` until the cell is cleared.
- **A shaft unit's position is its structure's origin, the bounding box's corner, and that corner is often empty**: for
  1 549 of 2 420 shapes of the shafted kinds (every size, length end and heading; measured, brief 23) the origin is no shell cell, while the
  first shaft end cell always is (`ProcessUnitTest.everyShaftMachinesFirstShaftEndIsAShellCell`). Read the unit's shell
  block entity with `ShaftParts.shell(level, unit)`: the block entity at `unit.ends().getFirst().cell()`, kept only when
  its chunk is loaded and its structure's origin is the unit's position (null otherwise). Its users: the 100-tick bind of
  a motor, a creative motor and a generator (`FluidWorldAuthority` → `ControlService.bindMotor`, so a unit whose corner is empty still gets its data socket)
  and a unit's machine page (`MachineNetwork.openUnit`). Readers that use the position only as an identity (`unitAt`,
  the console's Open page's lookup `ConsoleOpens.target`, the ShaftTrains index, the driver sounds, `Displays.rotationSpeed`) keep it.

**Snapshot:** `20634e7b2`, 2026-12-25 (batch 2026-12-23-test-world-hydroprocessing).
