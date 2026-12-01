# Wired controllers, data links and FE power

## Class map

| Owner | Responsibility |
|---|---|
| `runtime/control/ControlFacts` | Saved cables, sockets, creative FE sources, panels/settings, a rack lane's frame and stable sensor IDs (`ControlFacts.FORMAT`, [FORMATS.md](../FORMATS.md#saves)); the cable chunk index (`cablesIn`), held cables and controllers (`hold`, `holdPanel`: engine state, never saved), the standing cables the buses join (`standing`) |
| `DataPort`, `DataPorts`, `SensorId` | Socket identities, eligible host registration/remounting and human sensor labels |
| `DataBus` | Immutable compiled connectivity from face/lane cable facts, filtered by medium; `Cable.frame`, a rack lane's rack cell frame as laid |
| `ControlService`, `ControlSettings`, `ControlInput`, `BuiltInInputs` | Server-owned edits, cadence and access/revision checks; `ControlSettings.onOff`, the on/off rule; `ControlFacts.loopHolds`, whether an enabled loop holds an output; `ControlService` is the facade the world, block entities and menus call |
| `ControlHosts`, `ControlLaw`, `ControlPlans`, `ControlPublication` | Package-private parts of `ControlService`: host bindings, aliases and wiring queries (and the column hosts on a bus); one loop's decision: its checks, then its program compiled and scanned (below, "Programs"); the valve/heat/still plans a slice takes and the column feed plans, from one map of handle writes (`ControlPlans.commit`); watched menus, replay cache and snapshots (and a DCS's column page) |
| `ControlOutput`, `ControlOutputs`, `HandleWrite` | The handle catalog, beside `BuiltInInputs`: a handle (host and kind, its identity derived as an equipment channel's, never saved), what a host offers (`channels`), the handle a loop's settings mean (`resolve`), what a decision writes (a valve law, a value, a diverter outlet, a column feed) |
| `ControlTemplates`, `HoldLaws` | A box's loop as a program: its template by handle kind; the engine's own laws as the hold's regulator (a valve's flow, pressure and level, a heat outlet, a still, a column feed) with the level and still samples `ControlLaw` keeps |
| `science/control/**` | The pure program model (no Minecraft, no runtime: `ControlPurityTest`): `Dimension`, `Signal`, `Block` (29 kinds), `Wire`, `Program` (64 blocks), `ProgramCompiler` (scan order, delayed wires through a memory block, dimension rules, the refusals), `Scan` (one pass, memory, handle writes, alarms, publications), `SearchLaw` (the regulator for a pair without an engine law: secant, bounded step, dead band) |
| `ColumnCommands` | A DCS's Start, Stop and Apply for a column: the checks (DCS, may build, data link) and the column's own actions through a `Door` |
| `ControlAlarms`, `AlarmLaw`, `AlarmSettings`, `ControlFacts.Alarm` (batch 2026-11-15-fluid-interfaces, W9) | The alarm beacon: its facts (format 5, a socket of kind `DataPort.Kind.ALARM`, which no controller lists as an input or an output), its queued edits and acknowledgements, its decision after the loops at each cadence and the block state (`AlarmBeaconBlock.STATE`) set only when what it shows changes; `DataPort.Owner`, a block entity with one socket of its own (controller, console, beacon), read by `ConduitLineBackend`, `PowerPorts` and `DataControlRenderer`; the client's horns are `client/AlarmBeaconSounds` in the `FxSounds` budget (130 dB, 48 blocks) |
| `InventoryControl` | Volume-balance inversion for level control; attainable flow still belongs to hydraulics |
| `runtime/power/PowerNetwork`, `PowerTerminals`, `PowerPorts` | Server-thread-owned topology refresh and legacy source discovery, registry-to-store mapping, physical socket geometry, adjacent transfer and live-source checks |
| `PowerGrid` | Compiled circuits grouped by owner, FE transfer/extraction and read-only source availability |
| `CableMedium`, `ConduitGeometry` | Shared 0.125 m steel housings, blue data/orange power identity, sparse symbols and closed ends |
| `ConduitLineBackend`, `ConduitBlockEntity`, rack lanes | Structural placement adapter, saved joint/socket endpoints and world/model updates |
| `ControlNetwork`, controller/DCS menus/screens | On the mod's protocol `NetworkProtocol.VERSION` ([FORMATS.md](../FORMATS.md)), subscriptions, paged ID choices and acknowledgements, the DCS's column select and commands |

## Control path

1. Immediate accessory installation registers the host/sensor. `ControlFacts` assigns a stable human ID backed by the sensor UUID. A fitting install does not force a process step.
2. Shared laying creates cable joint/face/lane facts and explicit endpoint bindings. Topology revision rebuilds the data bus; it is not searched afresh for every reading.
3. At each 100-online-tick cadence, `ControlService` validates controller settings and data reachability, reads accepted observations and creates immutable valve/heat plans (`ControlLaw` decides each loop by its program, `ControlPlans` keeps the plans). The saved equipment settings remain underneath them.
4. Flow control scales the native flow target; pressure control compensates the measured intervening drop for the native upstream pressure valve and requires outlet action; level derives the balancing flow from volume change and requests correction over one 5 s cadence; temperature uses the same heat device's native outlet control.
5. Missing links/signals and conflicting outputs report explicit status. A controller cannot reserve an output already owned by another loop or a column. Limits and conservation remain enforced by native process laws.
6. DCS/controller screens replay cached requested state and subscribe to scheduled publication. Closing ends the subscription. Sensor selection is ID-based, with paged choices; location is explanatory only.

Saved data sockets and built shapes let `ControlHosts` restore the column's member inputs and motor telemetry before the first decision. A drum or valve that a complete column holds (`AssemblyService.columnHolds`) has no data port: `ControlHosts.bind` drops the port of such a part without a sensor or a wired port and keeps its binding, which the member inputs read; `AssemblyService.rebindParts` binds the parts again when the column completes, is removed or reverts. A saved beacon evaluates its signal at the cadence while unloaded and displays that result when its block loads.

This is ideal game-level regulation with feed-forward, not a tuned PID or a promise to remove hydraulic/thermal response time. Sensor applicability is listed in [instrument-accessories.md](instrument-accessories.md).

**Programs.** A controller's loop is a program of function blocks (`science/control`): tags in, blocks and wires, handles out. A control box's program is built in memory from its saved settings (`ControlTemplates.of`: the reading as tag `pv`, the target as constant `sp`, then a compare for an automated shutoff valve (with the on/off band; a not for action INLET) or a diverter (no band, on at the target), or a hold for every other handle) and nothing of it is saved. `ControlLaw.decide` runs the checks every loop takes, in their order and words, resolves the handle (`ControlOutputs.resolve`), compiles the template once a settings revision and handle kind (`ProgramCompiler.compile`, cached by panel; `forget` drops it with its memory) and scans it once a cadence (`Scan.run`, the cadence's process seconds) with `HoldLaws` as the regulator. A hold's refusal is the loop's status and writes nothing, so the last setpoint holds as before. The program's memory is state: an on/off loop's last switch is its compare's cell, seeded from the valve's own position on a first decision. The compiler refuses a program by naming the block (`ProgramCompiler.Refused`); a wire loop must pass through a memory block, whose output its reader takes from the scan before. Tests: `ProgramCompilerTest`, `ScanTest`, `SearchLawTest`, `ControlPurityTest`, `ControlOutputsTest`, `ControlTemplatesTest`.

## FE path

`PowerNetwork` confines mutable hosts, topology and capabilities to the server thread. `DataBus` compiles standing FE cables and `PowerGrid` groups sockets by equipment owner. `PowerTerminals` maps each equipment terminal to a shaft or process registration using the built layout. `ElectricStores.port` is the FE adapter shared by the grid and the loaded block capability. Creative sources and generators also push to adjacent terminals. A foreign block uses its live, sided capability only while its chunk is loaded. Circuits with no available source skip sink probes. A recursion guard prevents reentrant transfer.

The creative RF source exposes extract-only standard FE on all six faces. Its original saved socket identity survives; additional face identities are deterministic. Motors, generators, inline movers and fan equipment expose their relevant capabilities on physical service mounts. Data and FE ports use separate motor sides and casing/cabinet locations, centred when clearance permits. An off-centre route endpoint is preserved precisely by the common laying path.

Creative source positions are control facts. The block replacement hook removes the source and its sockets. A chunk unload leaves the placement and circuits intact. The one-time upgrade links old sockets by their physical owner and checks saved block-entity tags at legacy output owners, beside known terminals, and beside standing cable blocks connected to a receiver. It confirms the creative block's identity before recording a source, so a legacy generator or a stale output socket cannot supply unlimited FE. Disk lookup reads existing region data without loading a chunk. A never-registered legacy source with no connection to any known terminal or circuit registers when its own chunk first loads.

Metered motors require usable stored energy and a live FE supply. Their buffer is 10 s of rated energy with a 5 s restart threshold; older saved joules survive even above the reduced capacity. Disconnecting their supply stops the drive at the next scheduled decision and preserves its buffered energy. This includes loss of a foreign capability when its chunk unloads. Read-only simulated source probes and a one-tick FE-offer tolerance handle capability ordering. The server tick transfers FE from stores and creative sources. The process engine keeps its own schedule.

## Persistence, checks and change boundaries

`ControlFacts` and the accessory facts have corpus images (`compat/control/control-<n>.snbt`); a cable saved without its medium is a data cable. Sockets/endpoint IDs, settings and cable positions are facts; compiled graphs, loop samples, pending edits and caches rebuild. Damaged facts refuse load. Existing wired endpoints are retained across visual/layout changes rather than silently reattached.

Registry first ([runtime-registry.md](runtime-registry.md)). A rack lane's frame (`DataBus.Cable.frame`, default none): `ConduitLineBackend.register` records it at the lay, a standing rack teaches it to lanes saved without one (`ControlService.loaded(rack)`). The store reads format 6 only, the baseline: a store below it is refused whole ("start a new world"), a newer one as written by a newer build; `powerReady` is a required field, written true, its value ignored. `PowerNetwork.refresh` binds each loaded power port and registers creative sources. A chunk load queues its cables and controllers (`ControlService.loadedChunk`). The re-alignment (`RegistryRealignment.cable`, `panel`) places a lost cable block of the fact's medium, whose copy takes the fact with its endpoints and line pieces at its load; replaces one of the other medium; places a lost rack with the frame its lanes hold, or one derived from them; and places a lost controller or DCS console facing its socket's `face` (the cable's face toward it; the socket leaves the block's back, `DataPorts.panel`), a console with its top where the cell above is free. A cell another block holds holds the part: the data and FE buses join only `ControlFacts.standing()` (`ControlHosts.bus`, `PowerNetwork`), and a held controller neither reads nor acts, its status HELD, so its output resumes the device's own settings. Holds are not saved: a load checks them again when their chunk loads. `ConduitBlock.onRemove` and `ControlPanelBlock.onRemove` remove no fact while `FluidDeviceBlock.quiet()`.

`ControlSystemTest` (the format-6 corpus images; a store below the baseline or of a newer format refused; held cables and controllers never saved), `PowerGridTest`, `ConduitGeometryTest`, layout/compatibility tests and the standard-namespace `ConduitLayingGameTests`/`CreativePowerGameTests` cover the core paths. `RegistryFirstGameTests` l and m set back a lost data cable and a lost controller and console, and hold a blocked one. `ControlLoopGameTests` drives one local flow loop end to end: an edit through the controller's menu, the cadence's decision, the valve plan on the slice (the saved valve law unchanged) and the publication to the open menu. CPU/RAM and draw probes live in `tools/simulator-sizing/`. Change routing in the common line classes, process laws in science, capability transfer in power, and scheduling/ID policy in control. Do not add another parallel placement engine.

## A fluid converter on the DCS

- The converter's DATA socket is on its cabinet, on the side toward the process tank (`ConverterDesign.serviceHousing`, `EquipmentServices`); no layout row moved.
- `ControlNetwork.ConverterCommand` (the control registrar) carries a `ConverterCommands.Command` from the DCS's converter page; `ControlPublication.converters` publishes each converter the console's bus reaches (label `FC-%04d`, settings, pending, status, direction, booked rate, both fills, fluid, rule, alarms). Channels and alarms: [process-control.md](process-control.md).

## A column on the DCS

- **The column page.** `ControlHosts.columns(controller)` lists the column hosts reachable on the saved data bus in host order. `columnMaster(host)` gives the column's built origin and dimension. `ControlPublication.columns` publishes each ID, label `COL-%04d` and position, and encodes the selected column's `AssemblyService.operation` view with the assembly codec. The view reads the last published state or the saved operating point of a column that has never run. Each local controller can also use a linked column host as a feed-rate output. [Process control](process-control.md).
- **Commands.** `ColumnCommands.Command(host, action, values)` carries START, STOP or APPLY, with up to 64 values in `OperationPayload` order. `ControlService.column` checks the menu, permission and data link at receipt, then joins the shared per-column queue. Closing the menu ends publication and the accepted command stays queued. At dispatch it rechecks the installed console and data link. The shared queue uses the latest valid run state and folds independent setpoint changes together at the saved origin. Scheduled replies carry the menu's request sequence and the target host.
- **Packets** (`ControlNetwork`, on `NetworkProtocol.VERSION`): `ColumnSelect(menu, host)` (handled only for a DCS menu) and `ColumnCommand(menu, command)` (the decoder refuses more than 64 values).
- **GUI.** `ControlPanelScreen` adds a DCS's column group (one choice per column) and the column page: its status, then its Operation door as the column's tab defines it ([client-equipment-screens.md](client-equipment-screens.md)).
- Tests: `ControlSystemTest.aDcsColumnCommandReachesTheColumnOnlyOverItsDataLink`, `OperationColumnTest.theDoorFitsTheDcsColumnPage`, GameTest `ColumnOperationGameTests.aDcsListsStartsAppliesStopsAndSeesABlockedProduct`.

## The chimney's data channels

- `BuiltInInputs`: a chimney's `flow_rate` (`CHIMNEY:FLOW`, kg/s), `solids_rate` (`CHIMNEY:SOLIDS`) and `venting` (`CHIMNEY:VENTING`, 1 from `Chimney.NO_FLOW` up), read from `Chimneys.view` at the online tick; its alarms `alarm_over_capacity` and `alarm_no_draft` (`EquipmentAlarm.CHIMNEY`).
- `EquipmentServices`: its junction box set into the foot's side (a steel stack's plinth, a brick chimney's shell), cover flush, gland on the bottom block's centre.

## The creative motor's data socket

- The creative motor is a one-block data host (part C of `PUMP_SPEED_SHUT_VALVE_REVIEW.md`): an actuator socket of its shaft
  unit on its terminal box (`CreativeMotorGeometry.SOCKET`, turned with its facing; `DataPorts.creativeMotor`), a control
  fact kept by `ControlHosts.bindCreativeMotor` at the 100-tick motor bind and removed with the unit (`removeHost`); its
  block entity (`CreativeMotorBlockEntity`, `DataPort.Owner`) holds the copy the laying tool and the client read.

## The pollution monitor's data channels

- `PollutionMonitorBlock` is a one-block data host with a sensor socket on its back. `ControlHosts.bindMonitor` keeps the socket fact its block owns (a monitor placed again where a lost one stood takes it back), else reserves a control identity. Label `AT-nnnn` from the host number, as `COL-` and `EQ-`.
- `BuiltInInputs.monitor(host)`: `toxic`, `combustible`, `corrosive`, `particulate` (`Sensor.Kind.ANALYSER`, `Sensor.Unit.INDEX`) and `alarm_gas` (0 clear, 1 `GAS` at index 0.1, 2 `GAS HIGH` at 1). Read in `ControlHosts.readMonitor` from the installed pollution field; unavailable while pollution is off.
- `ControlLaw.decide` refuses an analyser channel as a loop input (`SELECT A MEASUREMENT`), as an alarm. The monitor is not part of `RegistryRealignment`. No control fact was added. See [pollution.md](pollution.md).

## Fan power, the still's terminal and alarm channels

- A fired heater's terminal cell feeds its burners' electric store (`ElectricStores` kind `BURNERS`, `PowerPorts`, `TerminalEnergy`): without power the burners trip (NO POWER) and light again once the store refills.
- The electric still's terminal box feeds its heater: its FE socket faces the back, its data socket the front (`EquipmentServices`).
- `DataPorts` and `SensorId` carry the alarm channels and the diverter's actuator and data gland.

Local controller boxes own automatic loops. The DCS selects a linked box and edits its settings; it does not run a second controller. Data cable carries connectivity rather than fluid or a packet stream simulation. Power conduit transports ordinary NeoForge FE through capabilities. Both use the pipe laying tool's anchors, routes, validation and rack framework.

Controller, DCS and sealed sensors share neutral metal, dark bezels, blue displays and amber ID trim with the constructor/simulator; `tools/pump-sprites/ControlAssets.java` owns those resources.

Operator choices use `DataBus.hosts` for the selected controller, including when viewed through DCS. A replay cache with an obsolete topology revision is skipped until scheduled publication; enabled edits require both links. Dormant disconnected selections remain facts without displaying an unconnected instrument ID. Local loop outputs are control valves and controllable heat units; mover demand control remains the motor path.

The form calls the direction selector Valve location, shows it only for level/pressure, and explains inlet fill versus outlet drain. New level picks default to HEIGHT_PERCENT; old settings keep their unit/action. To hold 25%, select the linked LT and CV, choose %, enter 25, select the valve’s location, switch On and Apply. Percent refers to height span. Device/machine pages list static sensor IDs and type labels, plus the CV label on a valve page.

## Physical interfaces and accepted channel catalog

`EquipmentServices` owns supported enclosure solids and physical socket datums; `SocketGeometry` (the data and FE socket datums and their one gland mesh), `DataPorts` (`at`, `fittingKey`) and `PowerPorts` adapt that plan. Inline movers and the pneumatic control-valve positioner expose integrated side entries. One physical C1 represents a multi-registration heat unit; secondary fluid registrations alias to its primary host. Columns reserve a control identity in the world's existing namespace and reuse it on reload. Saved wired face points remain facts.

`ControlInput` represents either an installed sensor UUID or a deterministic equipment/channel UUID. `BuiltInInputs.Binding` maps the physical host, shape/origin and fluid registrations. Movers expose inlet/outlet P/T, flow and speed; motors/generators expose speed. Heat units expose accepted process/utility port P/T and exchanger flow channels. Cooling towers expose inlet/outlet P/T and liquid-plus-solid basin level. Columns expose top/bottom P/T, reflux P/T/flow and native/external stream channels; cached assembly members add their accepted port/utility channels through C1. Unsupported air properties and V3's unmodelled circulating pumparound streams remain unavailable.

`ControlService` refreshes the cached assembly-member catalog before validating edits. It reads only accepted `FluidView`/pipe observations and column publications, for requested or enabled-loop hosts, on the 100-tick cadence. The column stores a bounded `ColumnUnit.Probes` state snapshot alongside its table; internal mass flows scale with accepted total feed, including feed water. Reload preserves these readings without a GUI-triggered solve; older rebuildable state gets its normal scheduled refresh.

`DcsGeometry.localParts` supplies the local cabinet model-authoring/collision bounds; its recessed rear entry is not blocked by a full-cube collision. `HorizontalShapes` turns north-facing boxes into the four facings' collision shapes of the local controller, both DCS halves, the simulator console and the constructor bench; `DcsGeometry.turned` is the same quarter turn in closed form. Both cabinets union derived lead geometry into their actual shape. DATA/POWER item IDs register BlockItems and direct placement enters `LineLaying.handPlaced`.

The DCS is a two-block console (`DcsBlock`, `DcsGeometry`), one lower-half panel identity/menu/socket. Placement and removal treat both halves together; a legacy one-block console waits for room without moving saved identity or endpoints. The controller's, the shared line commands' and the tool settings' packets are on `NetworkProtocol.VERSION` ([FORMATS.md](../FORMATS.md#wire-protocols)). Screens preserve the player's GUI scale and scroll/page within their viewport. Hover shows sensor block coordinates and attached EQ identity, with no dimension identifier.

**Snapshot:** `ae027bf87`, 2026-12-01.
