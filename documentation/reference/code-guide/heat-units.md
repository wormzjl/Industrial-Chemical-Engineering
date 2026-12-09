# Heat units in the world: registration, the coupling across islands, control lines, saves and the screen

Up: [code guide](README.md) · the heat laws, the curve, the relay and the controller:
[heat-exchangers.md](heat-exchangers.md)

## Read this when

- Two coupled islands wake each other, never certify, or one waits for the other (the coupling fence).
- A side's status says `LINES NOT CHECKED`, `LINES NOT COMPLETE` or `LINES COMPLETE`, or a real bypass or feed valve does
  not regulate.
- A heat unit registers, refreshes or removes wrongly, or its heat in transit is lost or doubled across a save.
- An air cooler reads ` / NO POWER` or ` / UNMETERED`, or a control mode is refused.
- A side's controls on its Overview or the stream switch show the wrong actuator, effort, limit, port or line.
- You rebuild the heat review world (`HeatExchangerReviewWorld`).

Islands, certificates, checkpoints and packets in general: [runtime-engine.md](runtime-engine.md), [runtime-saves.md](runtime-saves.md), [runtime-presentation.md](runtime-presentation.md). The walk and the matcher
that check an exchanger's lines: [machine-assemblies.md](machine-assemblies.md). A running column's condenser and
utilities: [column-run.md](column-run.md). The controls' place on the Overview: [client-screens.md](client-screens.md).

## What it does

Each passage of a heat unit is a fluid device of kind `HEAT_SIDE` whose registration carries a `HeatUnit` (its unit and
side, area, partner, control, heat in transit, fan count, exchanger type); a kettle's shell is a closed vessel whose
inventory carries the pool. A side compiles as an inline filter does: its passage is one pipe (`sideIdentity`) between
its inlet node and a junction at its outlet, and that pipe carries its heat law. The two sides of an exchanger may sit in
two islands; they exchange only energy, through the relay: each side plans against its partner's record as of its slice
start (the fence), and what the two sides booked differently waits as the exchanger's heat in transit, a fact on the
pair. `ExchangerCoupling` holds the fence, the reads, the booking, the wakes and the transit. An exchanger whose control
lines are complete works a real control valve; a side a column serves (its condenser's water, its reboiler's and
pumparound coolers' utilities) lets the column set its feed valve's flow, whatever its mode.

The radiant coil targets its outlet temperature at the receiving pressure the step solves, and takes the heat that puts its outlet fitting's contents on the set point within the step, at most its stream's own rise ([fluid-laws.md](fluid-laws.md), heat laws). While its burners deliver the fuel they ask for, its limit is its whole duty and the fuel follows the heat it took ([runtime-units.md](runtime-units.md)). A restarted heater can relight when fuel, process flow and air supply permit it. The furnace display reads each coil’s booked heat over its own committed interval.

## Class map

Paths under `src/main/java/com/wormzjl/icheme/`. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`runtime/fluid/HeatUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/HeatUnit.java) | A side's facts on its registration (`PhysicalFluidTopology.Device.heat`): `unit`, `side`, `area`, `partner`, `Control(mode, target, lowLimit, share)`, `transitJoule`, `fanCount` (at most `MAXIMUM_FANS`), the exchanger type (`withExchangerType`); `Mode` OFF, OUTLET_TEMPERATURE, FIRING, RATIO, COLUMN; `FIRING` (the default firing control); `heatSide()` and `heatSide(fouling)` (the law at a deposit, [integrity.md](integrity.md)), `controller()`, `controllable()`, `lines()`, `pool()`, `fans()`, `burners()`, `kettleTubes` | 168 |
| [`runtime/fluid/ExchangerCoupling`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ExchangerCoupling.java) | The coupling of sides across islands, on the coordinator's thread: `Coupled` (relay state per side, its booked spans, at most 64), `SideKind` EXCHANGER, RADIANT, CONVECTION; `coupledSides`, `partners`, `coupledThrough` (the fence), `reads`, `booked`, `moved`, `flushWakes`, `operations`, `settledTransit`, `owe`, `transitAsOf`; `WAKE_TEMPERATURE`, `WAKE_FLOW`, `WAKE_TRANSIT`, `KEEP_UNREAD_TICKS` | 413 |
| [`runtime/fluid/HeatPresentation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/HeatPresentation.java) | Completes a side's `FluidView.Heat` where its view is built: the actuator (`FluidView.Heat.ACTUATORS`) and its effort, the controller's limit, every port of the unit with its stream, an exchanger's lines part by part | 323 |
| `runtime/fluid/FluidWorldAuthority` (heat parts) | `placeUnit(sides, vessel)` and `removeUnit(ids)` (one ledger event each, the pair whole; `UnitSide`, `UnitVessel`); a fired heater's coil edit moves its partner in the same event; `Lines` (`Status` NOT_VALIDATED, CHECKED, UNMETERED, COMPLETE), `lines`, `operate`, `holdValves`; `controlStatus`, `linesStatus`; the transit loaded from and written to the facts ([runtime-saves.md](runtime-saves.md)) | |
| `runtime/fluid/IslandCoordinator` | Holds the relay states and the side index; calls `ExchangerCoupling` from its steps (`sameControl` accepts a planned valve target) ([runtime-engine.md](runtime-engine.md)) | |
| [`science/assembly/ExchangerBlueprint`](../../../src/main/java/com/wormzjl/icheme/science/assembly/ExchangerBlueprint.java) | `Lines` NONE, BYPASS, RATIO, FEED; `Design(tube, shell)`; slots `<side>_inlet_tee`, `_bypass_valve`, `_outlet_tee`, `_feed_valve`, `_meter`, `_feed_meter`; `operated(side, lines)`; `of(design)` | 148 |
| [`runtime/assembly/ExchangerLines`](../../../src/main/java/com/wormzjl/icheme/runtime/assembly/ExchangerLines.java) | Resolves the sides from the saved shape and registry. Derives each side's lines and valve from the validation report and the valve's selected signal. | 99 |
| [`client/gui/common/HeatControlColumn`](../../../src/main/java/com/wormzjl/icheme/client/gui/common/HeatControlColumn.java), [`HeatDiagram`](../../../src/main/java/com/wormzjl/icheme/client/gui/common/HeatDiagram.java), [`HeatFlowsheet`](../../../src/main/java/com/wormzjl/icheme/client/gui/common/HeatFlowsheet.java) | A side's controls on its Overview (`targets`, `columnTexts`, `deposit`: the Deposit group with its fouling, UA left and Clean), the unit's flowsheet on a design grid with its lines' slots, the stream switch ([client-screens.md](client-screens.md)) | 277, 380, 358 |

## Main flow

1. **Build.** A whole exchanger, kettle, air cooler, fired heater or gas turbine registers through
   `EquipmentStructure` ([equipment-structure.md](equipment-structure.md)): one `UnitSide` per `HeatSides.of(shape)` entry at its first
   inlet's cell (`ShapeRasterizer.fluidCells`), its nozzles as `INLET` and `OUTLET` ports, its passage geometry and a new
   `HeatUnit`; a kettle adds its shell as a `UnitVessel`, which in steam service (`EquipmentShape.steamService()`)
   carries boiler facts (`KettleHeat.boiler`: the tubes' surface, heater PROCESS, delivery 10 bar, drum set 0.2 bar above;
   a refresh keeps the held set points, `KettleHeat.boiler(held, area)`). `FluidWorldAuthority.placeUnit` places them in one ledger event
   and names the partners. A refresh moves or restates the sides with their identities, partner, control and transit; a
   removal takes all of them in one event (`removeUnit`).
2. **Compile.** `PhysicalFluidTopology.compile` treats a `HEAT_SIDE` as an inline filter: its inlet runs end at its node,
   its outlet runs leave from a new junction at its first outlet port's height, and one passive pipe with the id
   `sideIdentity(id)` carries its passage (`PipeResistance.Geometry` with its channel count) and
   `withHeat(heat.heatSide())`. The nozzles are 1 m stubs at the line's bore. An exchanger side without a partner has no
   law. A kettle's shell compiles as a reservoir whose `Inventory.pool` is a `Pool` keyed `sideIdentity(shell)`,
   partnered with `sideIdentity(tubes)`. A kettle's shell in steam service is a boiler unit
   ([steam-generation.md](steam-generation.md)): with its boiler valves it compiles no node and no pool
   (`PhysicalFluidTopology.unitVessel`), and keeps its `HeatUnit(KETTLE, SHELL, tubes)` and the pair's transit. Its tube
   side stays on its process island and reads the drum as a bath (`KettleHeat.read`, [heat-exchangers.md](heat-exchangers.md));
   what the tubes book waits in the transit, and the drum's cycle takes it as of its tick and owes it back
   (`KettleHeat.give`). A tube slice from s waits until its drum has cycled through s (`KettleHeat.ready`); a cycle waits
   for the tube island through its tick (`KettleHeat.through`). A bath moved past 0.1 K or 1 % of its film
   (`RESTATE_TEMPERATURE`, `RESTATE_FILM`) is restated, dated at its cycle, and wakes the tube island as of that tick
   (`IslandCoordinator.movedAt`); the baths are state, rebuilt after a load from the drum as it stands.
   `PassiveNetwork.sizeJunctionHoldups` skips a heat side's passage: it holds no
   fluid, so its ends are sized on their lines.
3. **The fence.** `ExchangerCoupling.coupledThrough` is a readiness condition of the coordinator (in `reconsider`, the
   pump's predicate and `verify`): each of the island's coupled sides' partners has committed through the island's
   committed tick, or is certified and can be materialised there with no dated wake before it (`wokenBefore`), or is
   stopped (held, phase-parked or suspended: never from lag), or has no island, or is in this island. A pure read:
   nothing is materialised in the fence. The side furthest behind can always go, so the fence cannot
   deadlock; a fast side runs up to one partner cadence behind online time.
4. **The reads.** At dispatch `reads(island, slice)` first materialises a certified other side behind the slice start
   to the start (not to the dispatch tick), then gives each coupled side its `ExchangerRelay.Read` (the partner as of
   the slice start: the later of its two records at or before that tick, after a load only the current one), carried by
   `FluidIslandCommand` to the worker. A running column's water and utility sides take the column's read first
   (`Ports.heatRead`), with the side's own operation added (`withOperation`). A relay read is what one side may take
   over its slice: the partner's record, or for a column's side the heat owed it (its pair's transit, `owe`) with the
   ceiling or floor its duty allows. Every utility side (the condenser's water, the reboiler's heating, a pumparound's
   cooler) reads at most its duty's rate over the slice (`ColumnOperation.owedOverSlice`, on the heat's magnitude), the
   rest staying owed ([column-run.md](column-run.md)).
5. **The worker** plans and steps the laws ([heat-exchangers.md](heat-exchangers.md)).
6. **Commit.** At a commit or a certificate replay, `booked` takes each side's heat (its `HEAT` boundaries) out of the
   pair's transit, keeps the span for its partner's as-of reads, records the sit-out, and moves the side's record to the
   span's end with its heat rate. `moved` decides whether a certified partner must solve again; that wake is dated by
   the end of the partner's span that moved (`ExchangerCoupling.dated`, by island, in tick order). `flushWakes` acts on
   each at the engine's decision points, never inside a presentation read (counter `FluidRuntimeDiagnostics.couplingWakes`):
   once every partner of the woken island has booked through the tick (`reached`), `IslandCoordinator.movedAt`
   materialises it to that tick and ends its certificate there; until then the fence holds its partners whose start is
   past the tick. The undated wakes (`toWake`: controls, shafts, ports) still materialise to now.
7. **Presentation.** At the side's bucket the authority builds its view: the status line prefixed with the lines'
   status, the controller's limit and, for a radiant coil short of its set point, `DUTY INSUFFICIENT`;
   `HeatPresentation.complete` adds the actuator, its effort, the ports and the lines. Opening the screen replays the
   cached view.

## Contracts

- **The heat in transit** is one energy per exchanger, positive when owed to the streams, held by pair key
  (`sideIdentity` of the side with the lower registration id). The booked transit is what the coordinator and the facts
  hold; the settled transit (`settledTransit`) adds both sides' heat booked past the side further behind. The energy
  ledger balances on the booked one; the steady state, the wake and "returns to 0" read the settled one. Fired heater
  coils share no transit: their heat comes from fuel; only the convection coil waits at the fence.
- **Wakes** (`moved`): a commit wakes the partner's certificate when its stream's temperature moved more than
  `WAKE_TEMPERATURE`, its flow more than `WAKE_FLOW` relative, or the settled transit grew past `WAKE_TRANSIT` of the
  partner's last slice heat plus 1 J; a partner's bypass that moved more than `WAKE_FLOW`, and a pool whose film moved
  more than that share, count as its record moving. A radiant coil wakes its convection coil when its heat rate moved
  more than `WAKE_FLOW` plus 1 W. After a load a certified partner's first record is adopted as its baseline, so a load
  wakes nothing. A side whose partner has no island prunes its booked spans at end − `KEEP_UNREAD_TICKS`.
- **Determinism.** The fence makes a side's result independent of job times; the command carries numbers only; the
  worker builds both curves.
- **Control modes** (`HeatUnit.Mode`):

  | Mode | Sides | Controller | Actuator (effort 0 → 1) |
  |---|---|---|---|
  | OFF | controllable sides | none (MANUAL with a low limit) | the manual `share` holds |
  | OUTLET_TEMPERATURE | kettle tubes, air cooler; an exchanger side's through its fitted bypass (Thermal trim) | at `target` K | kettle tubes: bypass fully open → shut; air cooler: louvers shut → full fans, the set point solved in the step |
  | FIRING | fired heater coils only (required there) | none: the coil's own law | burners (`share`), set point `target` |
  | RATIO | exchanger sides only | none: the feed valve holds `target` × the other side's flow | the feed valve; holds nothing until the lines are complete |
  | COLUMN | read only: the player no longer sets it; it asks for no lines | — | — |

  **A side a column serves** (`FluidWorldAuthority.columnServed`: every column unit's, running or stopped, not leaving:
  its condenser water sides, its reboiler's and its pumparound coolers' utility sides, the network sides its Start found
  partnered with a member it holds) asks for a feed station whatever its mode, where it can take a column's flow
  (`HeatUnit.takesColumn`: an exchanger's side, a kettle's tubes): `FluidWorldAuthority.asked`, read by `ExchangerLines`,
  `operate`, `linesStatus`, `controlReserved` and `HeatPresentation` (actuator `column_valve`, or `column` while the
  station is not complete). A Start or a dismantle that changes the set (`AssemblyService.served`) drops those
  exchangers' reports and queues their checks. Its screen shows no switch, mode or set point: "Set by the column".

  RATIO keeps the side's bypass at its manual share. `HeatUnit` refuses a fired heater coil without a FIRING
  set point, FIRING outside a fired heater, and RATIO or a stored COLUMN outside an exchanger (or a kettle's tubes for COLUMN).
  No side holds a duty (owner, 2026-12-03: the mode is removed, no alias; a record naming `DUTY` is refused).
  An exchanger side refuses OUTLET_TEMPERATURE on its own (`HeatUnit.physicalBypassOnly`: "Operate the installed
  bypass through Thermal trim."). An air cooler on OUTLET_TEMPERATURE holds its set point
  inside the step: its heat is the cooling the target wants at the step's flow, inlet and outlet pressure, between the
  louvers shut and the most air, and its air share is read back from the booked heat after each step (`AirCooled.readBack`,
  `PassiveStepSolver.readBack`). A share within `VALVE_DEADBAND` of the standing one stands (`AirCooled.readsAs`), and the
  plan leaves a share read back under the same control standing (it seeds the step's start), so a steady cooler keeps
  its graph; it forecasts the share only for the first step under a new control. On a pure stream's plateau the target is a part condensed (`SetPointRamp`, band 0.25 K;
  a fired coil boiling a pure stream takes the same ramp): see [fluid-step.md](fluid-step.md), sides' booked heat.
  Defaults: a new side is OFF; an air cooler's fans run (`share` 1, a fixed speed until the player applies an outlet set
  point: its page shows On and the set point, and offers no fixed speed); a fired heater fires to `HeatUnit.FIRING`'s set
  point with its burners lit. A set point must lie inside the package's temperature envelope
  (`FluidDomain.requireInputTemperature`).
- **Exchanger Thermal trim.** A new exchanger can be built with no bypass, a tube-side bypass or a shell-side bypass. A fitted station uses one metered valve on the exchanger inlet leg and another on the bypass leg. The feed and product flanges sit outside the split and mixer at the same level. The body nozzles retain their locations. `ExchangerPlantPorts` supplies the four role IDs and exposed faces to the constructor and the pipe tool. The loader requires the current direct-flow or two-valve layout. Each slice `couple` takes the share of the feed through the exchanger from the legs' own outflows as the slice starts (`ExchangerRelay.mixing`): s = (h_target − h_b)/(h_p − h_b), h_p the body's outlet, h_b the bypass valve's outflow, h_target the target on the feed's curve at the mixer's pressure, clamped with the side's limit HIGHEST or LOWEST, the low limit holding the mix on a cooled side; the legs within 1 J/kg leave it standing. The region between the valves and the product tap holds no heat, so that mix is the product's at steady state; the mixer follows with the fittings' holdup. The station is a pair: the bypass leg regulates to its part of the slice-start feed and the exchanger leg stands open (a target at its connection's velocity cap), so the feed follows the line; a regulating leg that ended a slice short of its target with a forward flow (open, unable to pass more) hands the regulation over at the next slice, one shut at its lower stop keeps it, and a part of zero shuts its leg exactly (`PassiveStepSolver.paired`). That part is the regulating valve's mass target, the step's start and its fallback. On a target (an outlet temperature, or the low limit holding the mix) the step then holds the target itself: the regulating valve's row holds the streams arriving at the mixer on the target, `sum q_i (h_i − h_T) = 0`, in place of its mass target ([fluid-step.md](fluid-step.md), `PassiveStepSolver.bypassRow`), so the fittings between the legs and the mixer, which hold the old fluid as the flows change, are inside what it holds; its target is read back from the flow it booked, so a steady plant keeps its graph. The row is formed only where the slice's share lies strictly inside 0 to 1 and the enthalpies of the mixer's connections flowing into it or not at all spread `MIX_AUTHORITY` (1 kJ/kg) or more; a target past a leg's reach stands at that valve's stop, and the side's limit reads it (HIGHEST with the bypass shut).
  The saved structure owns the pipe identities. `ExchangerTrim` binds the installed valves from the registry across unloaded chunks. `HeatUnit.trim` retains the Manual / Auto setting independently of the same side's ratio or column feed station. The controller allocates a total flow target to the two valves. The passage's wall and heat transfer use its actual through-flow. Missing or reversed branches leave the actual network in charge. The saved exchanger policy is explicit.
  The Overview gets all four plant tie-in readings from `FluidView.Exchanger` through scheduled publication. On the fitted side, the product card samples the mixed flow leaving the tee and the diagram also shows the body nozzle. The readings include both valve positions.

- **The lines** (`FluidWorldAuthority.asked`, else `HeatUnit.lines`): OUTLET_TEMPERATURE asks for a bypass (inlet
  tee, control valve, outlet tee), RATIO for a feed valve and a flowmeter on the other side's feed, a side a column serves
  (`Lines.FEED`) for a feed valve and a flowmeter beyond it on the same feed (`<side>_feed_meter`). Check lines sends `fluid_check_lines`
  (`FluidNetwork.LinesPayload`); the exchanger is validated at the next server tick (`AssemblyService.validate`);
  `ExchangerLines.publish` hands each side its `FluidWorldAuthority.Lines`. NOT_VALIDATED and CHECKED reflect the
  assembly report. A complete report yields COMPLETE when its valve has a regulating signal and UNMETERED when the
  signal is missing. Startup restores these assignments before the first engine decision using the saved shape and
  report, registration identities, instrument selections and data cables.
- **Operation** (`FluidWorldAuthority.operate` → `ExchangerCoupling.operations`): a complete side's read carries its
  `Operation`. At the slice start `couple` plans the valve's mass flow target: a bypass valve takes the controller's
  bypass share of the side's and the bypass's flows together (the side's own bypass stays shut); a feed valve takes the
  ratio times the other side's flow as read; a served side's feed valve takes the flow the column asks
  (heatRate/(h(T_out) − h(T_in)), [column-run.md](column-run.md)). A target within `VALVE_DEADBAND` of the valve's stands,
  so a steady plant keeps its graph and certifies. A side whose operation changed wakes its island. Not complete: a
  bypass control works the internal bypass; a ratio holds nothing; a served side's water flows as its line lets it. A
  report that reverts leaves its valve at its last planned target (`holdValves`). Piping edits revert dependent
  reports even with both exchanger nodes unloaded. A flowmeter edit reverts a report that read it
  (`AssemblyService.metered`). Changing the type of lines a side needs drops its report (`AssemblyService.redesigned`);
  a served side's mode change does not.
  Data-bus topology changes recheck reports whose valves rely on a remote sensor.
- **A controller's order over the trim** (control system brief 9; owner decision of 2026-12-02). An exchanger side has a
  heat handle only where its bypass is fitted (`HeatUnit.fittedBypass`; `BuiltInHosts.heat`); the partner side and an
  exchanger with no bypass offer none. A loop's order on that side (`HeatOrder`, never saved: target and value) takes the
  trim's place in the operation: `operate` builds the `PhysicalBypass` with `trimControl` = `HeatOrder.trim` (the order's
  target and value with the trim's own low limit and manual share 1 − share) in place of `trimController`, and a changed
  order re-runs `operate` (`controlInputsChanged`), which wakes the island through `ExchangerCoupling.operations`. The
  exchanger's own heat side never takes a controller from a plan (`ControlPlans.heatControl` keeps `controller()`, null);
  a kettle's tubes and an air cooler take the order over their own control (`HeatOrder.over`, an outlet order equal to
  the record the side's own OUTLET_TEMPERATURE gives). HEAT_EFFORT is `HeatControl`'s manual share: on a trim, the share
  through the exchanger. With the order gone the trim's own controller stands again. A side a running column works (its
  air condenser's fan sides, a served side's feed) or a side in RATIO is reserved (`FluidWorldAuthority.controlReserved`).
  The fired heater has no handle: one would need a set point on `HeatUnit.Control` in FIRING read by `FiredHeaters` and
  the burners' plans, and a reserve rule for a column's reboiler furnace.
- **Status lines**, prefixed to the island's status in this order: the lines (`LINES NOT CHECKED: …`,
  `LINES NOT COMPLETE: n parts not in place; …`, `LINES NOT COMPLETE: the bypass (feed) valve needs its flowmeter to
  regulate; …`, `LINES COMPLETE: …`, with the fallback after `;`), then `LIMITED: the bypass is fully open` / `closed`,
  `LIMITED: the louvers are shut` / `the fans run at full speed`, `LOW LIMIT: the outlet is held at %.1f K`, and for a
  radiant coil at its maximum `DUTY INSUFFICIENT: outlet %.1f K below the set point`. The client reads the two numbers by
  these formats. An air cooler's line ends ` / NO POWER` while its store is empty (fans held, natural draught) or
  ` / UNMETERED` until its port first receives FE; its Control page shows the Power group (`FluidView.Power`).
- **Instruments.** Both exchanger types carry four equipment-owned temperature probe roots on the nozzle necks
  (`EquipmentInstruments`, `InstrumentWiring`); each heat side's fluid id aliases to that physical host for a
  controller; manual exchanger sensor placement is disabled.

## Laws and constants

The heat laws and their constants: [heat-exchangers.md](heat-exchangers.md). Here: the wake thresholds and
`KEEP_UNREAD_TICKS` (`ExchangerCoupling`), `HeatUnit.MAXIMUM_FANS`, `VALVE_DEADBAND`.

## Formats

- **Facts** (`FluidFacts`): a geometry record's channel count (default 1); a registration's optional heat unit (unit and
  side by name, area, partner, control: mode by name, target, low limit, share; `transitJoule`; an air cooler side's
  fan count; the exchanger type, missing read as Standard); the world's electric stores. Only the lower-id side of a pair
  holds the transit (`WorldTopologyLedger.Snapshot.withHeatTransits`; read back by `heatTransits` into the coordinator
  when the authority starts). A removed unit books its transit as destroyed energy (`WorldTopologyLedger.removedHeat`).
  Corpora under `src/test/resources/compat/fluid/`.
- **State** (the checkpoint, rebuilt freely): a geometry's channel count, a pipe's heat side and its law tagged (none,
  heat side, fired coil, air cooler, convection coil, exhaust coil), a side's partner, active share, controller and
  limit, an air cooler's draught, a node's pool, the wall cells. The relay's records, booked spans and wake queue are not
  saved: after a load a side's record is rebuilt from its graph and last result, its last span from the interval's
  `HEAT` boundaries.
- **Certificates**: a replay holds each heat law's facts and slice inputs and each pool fixed; a change of them while the
  island runs ends the certificate. A code change to what a replay holds fixed bumps `IslandCertificate.REPLAY_REVISION`.
- **Wire**: `FluidView.Heat` (unit, side, paired, outlet temperature, heat, fans and fan power, bypass, burners, set point
  and most heat; the actuator, effort, limit, ports and lines), `FluidView.PipeInfo.reading`,
  `FluidNetwork.Controls.heat`, `fluid_open_partner` (`PartnerPayload`: the Other side button opens the partner's own
  cell, nothing queued) and `fluid_check_lines` (`LinesPayload`); no compatibility work. Every number:
  [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| The coupling: fence, reads, booking, wake, transit, loads, certify, the kettle, the real valves, coils across islands | `ExchangerCoupling`, `PassiveStepSolver.couple`, `RetainedSolver`, `FluidIslandCommand` | `ExchangerCouplingTest` (a test rig with the real coordinator, solver and codec; the wall's cost is gated here, not in the campaign) |
| A side's registration, compile, outlet junction; the air cooler and the coils in the world | `PhysicalFluidTopology` (`HEAT_SIDE`, `sideIdentity`), `placeUnit`, `removeUnit` | `HeatSideTopologyTest`, `HeatUnitPowerTest`, GameTest `ElectricGameTests.anAirCoolerWithoutPowerHoldsNaturalDraughtUntilItsPortIsFilled` |
| The lines | `ExchangerBlueprint`, `ExchangerLines`, `AssemblyMatcher`, `lines`, `operate` | `ExchangerBlueprintTest`, `ExchangerChunkGameTests`, `ExchangerRestartReviewWorld` |
| A running column's condenser and utilities | `ColumnOperation.heatRead`, `owe`; `ExchangerCoupling.owe` | `ColumnRunTest` ([column-run.md](column-run.md)) |
| A kettle in steam service: the bath, the take, the waits, the transit and the bath over a load | `KettleHeat`, `BoilerCut.heatRead` | `KettleSteamTest` (`aHotStreamRaisesSteamWithItsLevelAndSaltsHeld`, `theDutyAtA17BarSetIsItsShareOfTheDutyAt10Bar`, `theBypassHoldsTheOutlet`, `theTransitAndTheBathSurviveALoadWhicheverSideHasTheLowerId`), GameTest `KettleSteamGameTests` (batch `kettle-steam`) |
| Facts, state | `HeatUnit`, `FluidFacts`, `FluidCheckpointCodec` | `FluidFactsCompatTest`, `FluidCheckpointCodecTest` |
| A controller's order on a heat side (brief 9) | `HeatOrder`, `ControlPlans.heatControl`, `FluidWorldAuthority.trimControl` | `HeatOrderTest`, `HeatMoverLawTest`, `HeatMoverControlGameTests` |
| What the screen receives and shows | `HeatPresentation`, `FluidView.Heat`, `HeatControlColumn`, `HeatDiagram` | `HeatPresentationTest`, `FluidPacketCodecTest`, `HeatControlColumnTest` (`aSideAColumnServesSetsNothingAndShowsTheFlowItsColumnSets`, `aKettlesTubesAColumnServesAreAReboilersUtility`), `HeatDiagramTest` |

Review world (not a gate): `HeatExchangerReviewWorld.theHeatUnitsStandRunning` (namespace `icheme_review`, run by
`runReviewWorldServer`): five units on water lines, their status, outlet and duty logged as `review_heat` lines. Offline
studies: `tools/heat-exchanger-design/`.

## Traps

- **Only the `HeatUnit` control and the transit are facts**; every law input is planned.
- **The booked and the settled transit differ** by the heat the side ahead booked past the other's committed tick: a wake
  that read the booked one ping-ponged; a ledger check that reads the settled one is off by one slice's heat.
- **A heat side's passage sizes no junction**: sizing its ends on every tube at the cap flow held half a bundle at the
  outlet and held the fired heater.
- **A bare control valve stands open**: a complete bypass whose valve has no flowmeter is UNMETERED and does not operate.
- A pipe gauge downstream of a side reads the outlet junction; a gauge on the unit itself reads its inlet node.
- A dated wake waits for the woken island's slowest partner: a partner ahead of the wake's tick waits at the fence in
  wall time, not in ticks.
- The undated wakes (`toWake`) end a certificate where the island stands when they are acted on: from the server tick
  that is deterministic, from a commit's decision point it follows when the job completed.
- The pair's transit is a sum in commit order; commits of two islands in different rounds can land in a
  machine-dependent order, so its last bits can differ.
- Not built: the split-range pass valve, a LIMITED status for a saturated real valve, operating a valve outside the
  side's own island.

**Snapshot:** `2c4b598c6`, 2026-12-09.
