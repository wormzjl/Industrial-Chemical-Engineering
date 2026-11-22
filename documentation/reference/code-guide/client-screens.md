# Client: device, heat, machine, dialog and controller screens

Up: [code guide](README.md). The kit these screens are built on: [client-kit.md](client-kit.md). The constructor, datasheet, assembly and column-door screens: [client-equipment-screens.md](client-equipment-screens.md). The server side of the fluid menu: [runtime-presentation.md](runtime-presentation.md); the heat control's physics: [heat-exchangers.md](heat-exchangers.md); machines: [shaft-trains.md](shaft-trains.md); controllers and the DCS: [wired-control-power.md](wired-control-power.md). GUI rules: the `gui-creation` skill ([SKILL.md](../../../.claude/skills/gui-creation/SKILL.md)).

## Read this when

- You change what a player sees or types on a fluid device's screen (pump, valve, pipe, tank, generator, filter, void, compressor, a constructed mover, a heat unit's side, a still's pot, a converter, a chimney, a flare, a drum's accessories), a machine's own page, a gauge's or the pipe tools' settings, or a controller's or the DCS's screen.
- You change a heat unit's Control tab (its drawing, switch, targets, set points), the Overview's stream switch or a pipe's line reading.
- A device screen shows a wrong number or status word, loses typed text, or does not refresh after Apply.
- A status line shows "outside data range", "HELD (phases)", `LOW LIMIT` or `DUTY INSUFFICIENT`, or the Solids tab lists a crystal such as "Carbon dioxide (solid)".

## What it does

A fluid device screen shows what the engine last published for one device: switches, set points and meters on the door column, phases and tables on the glass, and its status said once. It sends inputs as one bounded `FluidNetwork.Controls` record with Apply (or a unit's own payload), and the answer comes back on the engine's schedule, about every 5 s of online time; the screen never computes process state (AGENTS.md, "Engine schedule"). Typed text lives in drafts outside the widgets, which parse to SI and build the exact record Apply sends, so tests pin it without Minecraft. Minecraft-free builders lay out each door: `DeviceColumn` (every page but Control), `HeatControlColumn` (the Control tab), `MachineColumn` (a machine's page), `DialogColumns` (gauge, pipe tools, datasheet), `ConverterDoor` and `StillDoor` (rows a device column leads with), `ControlColumns` (controllers and the DCS). `DeviceMeters` builds the meters' values; `HeatDiagram` and `HeatFlowsheet` draw a heat unit's flowsheet.

The constructor groups equipment into seven categories. Saved designs opens the simulator import list. Each chooser row uses the full equipment name and marks a shape-only kind with `[WIP]`.

The equipment Overview uses a left door for controls and readings, a centered schematic and the shared composition glass. Drums and tanks use `VesselOverviewData` and `VesselFigure`. Fluid generators, voids, intakes, hoppers, outfalls, flares and chimneys use `BoundaryOverviewData` and `BoundaryFigure`. Air coolers and both cooling tower designs use `CoolingOverview`, `CoolingOverviewData` and `CoolingFigure`. The induced tower’s Target temperature mode adjusts the fans for cooled water leaving the fill. The tower Thermal group shows inlet, fill outlet and basin temperatures, and the Basin group shows working fill and measured flows at the spray inlet and liquid outlet. The basin composition heading omits its ambient pressure. The vertical and cabin furnaces use `FurnaceOverview`, `FurnaceOverviewData` and `FurnaceFigure`. The firing load compares published combustion power with the built heater rating. The schematic shows each coil’s absorbed duty and its share of joint absorption when both are known. The nozzle hovers show accepted flow, temperature and pressure. All use the same card selection, phase tabs, scroll and JSON export. On narrow panels the drawing and Readings share a pane. The generator's Recipe tab edits the supply composition. The Overview cards show accepted process-pipe samples.

The fired heater Overview shows the convection and radiant coils together. The shared burner control targets the radiant outlet temperature. The convection coil uses the exhaust heat. Each coil’s duty comes from the heat booked in its own island interval. The Corrosion group reports allowance used, wall loss rate and time to failure.

`ExchangerOverview` and `ExchangerOverviewData` use the constructed bypass side and published samples to show trim controls, through and bypass valve positions, and process tie-ins. `ProcessOverviewData` and `ProcessEquipmentFigure` supply the kettle, still, ejector, converter, pipe, filter, junction, valve, diverter and rotating equipment Overviews where applicable. `RotatingOverview` leads with discharge pressure, shaft duty and rpm for movers. `MachineOverview` lays out the shaft equipment schematic and its published detail. Pumps keep their Performance page.

`CompositionCard` lays out the stream or inventory header, phase buttons and table for both the column and equipment Overviews. `CompositionTable` orders components by catalog boiling point. The Copy action exports the full sample, including available temperature, pressure and molar rate for streams. From an equipment menu backed only by local shape metadata, the page shows its schematic and placeholders until accepted readings arrive. Detailed client mode exposes thermodynamic property advisories. A card of a stock's own material (a vessel's inventory, a line's stream, a generator's feed) has the whole stream's Contents under its rows, and each component row hovers that carrier's own tags (`ContentsTable`, `CompositionCard.Layout.rowHint`); the copy and its JSON carry the tags per carrier (`SheetClipboard.tags`, "tags": tag, compound, kg_per_kg). The engine fills `FluidView.Contents.carriers` for a vessel, a generator and a junction (`ViewBuilder.contentsNode`, `StockContents.carriers`).

## Class map

Paths under [`src/main/java/com/wormzjl/icheme/client/gui/`](../../../src/main/java/com/wormzjl/icheme/client/gui/). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| **Screens (`screens/inventory`)** | | |
| `FluidDeviceScreen` | A fluid device's screen on its menu: pages (`Page`: Overview, Composition, Solids, Connections, Outlets, Datasheet, Control, Accessory), one `KitDoor`, the status words (`statusText`, `clauseText`, `controlStatus`), drafts reloaded on a new input revision, Apply (`deviceInput`, `controlAction`, `heatControl`), the generator's mixtures (`loadMixture`), the Solids rows (`shownSolids`, `solidName`), the heat drawing's values (`heatValue`, `partState`, `streams`), the accessory glass (`renderAccessory`), a converter's (`converter`, `converterInput`, `converterApply`), a control valve's Sensor group (`selectedSensor`, `sensorChoices`, `selectSensor`) | 1328 |
| `ConverterDrafts` | A fluid converter's drafts: the Mode as drafted, rate, deadband, alarm levels, refreshed from the published view | 48 |
| `StillDrafts` | A batch still's drafts: the Firing switch and the Reflux valve, firing and ratio | 39 |
| `MachineScreen` | A machine's own page on `MachineMenu` in the device frame (`FluidGuiLayout`): title strip with its own name entry, one tab, message display, `MachineColumn` door, the glass (with `MotorCurve` for a motor); shows the session's last `MachineView`, Apply and Reset send `MachineNetwork.EditPayload` | 400 |
| `GaugeScreen` | A gauge item's settings (`DialogColumns.gauge`): range endpoints through `NumericDraft`, unit selector (`GaugeSettings.Unit`), a pressure gauge's gauge or absolute reading; Save sends `FluidNetwork.saveGauge` | 225 |
| `PipelineToolScreen` | Both pipe tools' settings on `PipelineToolMenu` (`DialogColumns.pipelineTool`): the bore; for the laying tool the two paints (channel selector, palette of `PaintSwatch`, custom RRGGBB, Bare steel); Save sends `PipelineToolSave`; data from the opening menu only | 256 |
| `ControlPanelScreen` | A local controller's or the DCS's screen: loops, sensors and valves by id, the Converters and Columns groups and a column's page (`columnDrafts`), the Alarms group; drafts survive publications; only Apply (or a mode key) queues a server input (`ControlNetwork`) | 841 |
| **Builders and drawings (`common`, no Minecraft classes)** | | |
| `DeviceColumn` | The door column on every page but Control: first the groups with widgets (side selector, Control, Set point, Limit, a pipe's Size, a filter's Solids, Phases with its basis key), then the groups that follow the plant (a desalter's Desalting, Level, Valve, Readings, Drive, Power, Suction, Health, Integrity, Trim); `sensors` (a control valve's Sensor group), `integrity`, `trim`, `accessories`, `blanketValve`, `reliefValve`; `instrumentIds`; `phaseKey` (phase number or "dense"), `phaseTab` (the longest label that fits) | 480 |
| `DeviceMeters` | What the door column reads, from the view (`Data`), the stream shown, the phase basis (`PhaseRatioBasis`) and the player's units: `meters` (a heat side's UA in kW/K after its duty), `phases`, `level`, `suction`, `drive`, `power`, `wall`, `trim`; `denseRow` and `withDense` (the dense label of the shown contents) | 376 |
| `ContentsTable` | A stream's Contents from `FluidView.Contents`: `rows` (fixed units, the optional rows only above 0), `table` (the Contents table a composition card shows under its rows, `CompositionCard.withContents`), `carrierRows` and `carrierHint` (a component row's hover: that carrier's own tags in their rows' units, from `Contents.carriers`; a cut's salt in mg of sodium chloride per kg of the cut with the hydrolysable chloride beside it, nitrogen in wt%, the water's pH first; every unit `TagUnits`') | 159 |
| `DenseLabel` | One dense fluid above reduced density 0.5 reads "Dense fluid": `dense` and `row` on a model's state; `row` on a view (one cubic root on the client's catalog, today's label where it cannot say); `model`, the client's network model, built once per catalog | 155 |
| `ConverterDoor` | A converter's groups: Mode (Off, Balance, To IChemE, To Forge), Rate, Alarm levels, Tanks, Rule, Converting; also on the DCS's converter page; `plant` alone (Forge tank, rule, booked rate) is a liquid hopper's page | 132 |
| `StillDoor` | A still's groups on its pot's door: Firing, the Reflux valve, Fuel, a controller's hold, the readings | 90 |
| `HeatControlColumn` | The Control tab's column from `FluidView.Heat`, the applied `HeatUnit.Control` and the drafts: side selector, Control, Target (`targets`), Set point or By hand, low limit, the actuator group named by the server, the Deposit group (`deposit`: fouling, UA left of the clean unit's, Clean), Check lines; `columns` (layout C) or `rows`; `columnTexts`; its `Texts` interface | 277 |
| `HeatDiagram` | A heat unit's flowsheet on a `WIDTH` by `HEIGHT` design grid: body glyph, nozzle squares, stream pills, an exchanger's line parts, a column condenser's flow station; each line a `Value` read from the view; `roles`; lang keys under `KEY` | 380 |
| `HeatFlowsheet` | Draws a `HeatDiagram` through `FlowsheetPainter` scaled to its area; `part` and `pill` hit tests | 358 |
| `MachineColumn` | A machine page's door: a motor, a steam turbine's drive, a generator, a gearbox, a creative motor, a prime mover or a Create coupling (read only); widgets first (Off/On, drive, regulation and set point, limit or ratio, Trip reset), then the plant's readings from `MachineView` | 283 |
| `MotorCurve` | The motor's finite VFD envelope on the machine page's glass | 72 |
| `VesselSection` (in `src/test` beside its test until a screen draws it) | A vessel's section on the glass: gas, clear oil, the turbid band (hatched) and clear water by their shares of the height; a standing vessel with its readings beside its layers, a lying drum across the glass with its readings under it; `layout` is pure, `draw` batches its fills. Not on a screen yet | 275 |
| `PumpCurve` | A constructed centrifugal pump's curve on its Overview glass: H(Q) at the present speed, NPSH3(Q), the inception curve (dashed), NPSH available, the operating point; from the casing's `FluidView.Curve` and the view | 201 |
| `DialogColumns` | The small dialogs' doors: `gauge`, `pipelineTool` (with `palette`), `vessel` (the datasheet's Size group and motion switch); `footer`; the datasheet's `Sheet` and its `glass` (warning, notes, the nozzle table, `BAND`); `table` (a three-column table on the glass, wrapped or stacked as the nozzles': a vessel's Contents), `material` (its material line), `TOP` | 301 |
| `ControlColumns` | The controller and DCS operator form, shared with the offline renderer: viewport groups, selection (`choices`), hover texts, `Layout` | 254 |

Client-side packet entry points live in server-owned classes: `FluidNetwork` (`sendEdit`, `recoverSolids`, `openPartner`, `checkLines`, `remember`, `lastDelivered`, `forgetDelivered`, `saveGauge`, `savePipelineTool`, `requestTanks`, `requestInstruments`, `ConverterEditPayload`, `MenuData`), `FluidDeviceMenu` (`acceptStatic`, `acceptLive`), `MachineNetwork`, `ControlNetwork`.

## Main flow

Open, update, Apply and close of a fluid device screen:

1. Server: the `FluidDeviceMenu` constructor subscribes the menu to its device's presentation bucket; the block entity calls `replayOnOpen`, which replays the cached snapshot. No solver runs.
2. Client: the menu starts from `FluidNetwork.lastDelivered(identity)` (the view this session last received, LRU of 32); with none and no snapshot yet, the screen says it waits for the next simulation update.
3. `acceptStatic` stores the per-revision part (kind, component axis, presets, names, weights); `acceptLive` joins the per-bucket part (view, controls, reply) into a `MenuData` and validates it (`requireCrystalAxis`). A live payload before any static one is ignored.
4. Each frame `refresh` reads the menu's data; drafts reload from the controls only when `view.inputRevision()` changes; a new reply is detected by its message revision. The door is placed again each frame from the view, so meters follow the plant while widgets keep their slots.
5. Apply builds `FluidNetwork.Controls` with the revision and sends it (`sendEdit`); a heat side's Apply carries `heatControl` and shows on Overview for air coolers and on Control for exchanger and kettle sides. Furnace Overview Apply sends the shared burner intent and radiant outlet setpoint; Recover solids sends a recover payload, Check lines a lines payload, the side selector a partner payload (the server opens the other side's menu). The message display shows waiting until the engine's reply ("Queued…", "Applied", "Not applied: …") arrives with a later bucket.
6. Closing calls `removed`, which unsubscribes. Logging out clears the delivered-view cache.

A machine page: the server opens it (`MachineNetwork.hasPage`; a casing's Drive group opens its driver's), replays the last `MachineView`, and answers Apply or Reset on the next bucket. A controller or DCS screen reads the console's publication; a mode key, Start, Stop and Apply queue `ControlNetwork` inputs, answered on its schedule.

## Contracts

- **The door column, in order** (`DeviceColumn`): a heat side's side selector, or a control valve's Sensor group (`DeviceColumn.sensors`: None and the sensors linked to the valve as marks, a draft until Apply; "No sensor linked" where none is; absent for a valve equipment works); Control (Off, On) for a generator or a constructed mover; Set point (a flow valve's target, mass or volume flow, above its entry), Limit, a pipe's Size; a filter's Solids (Recover solids); Phases (a basis key over a split bar of organic, aqueous, vapour and solid shares); a desalter's Desalting (`DeviceMeters.desalting`, `DeviceColumn.desalting`: wash water %, salt in and out in mg of sodium chloride per kg, removed %, each "—" where the view's `FluidView.Desalter` has it null); a tank's Level; a valve's Valve (opening and the controller's words); Readings, one LED meter a value (`DeviceMeters.meters`), a junction's line first, then temperature and pressure (a tank's top and bottom pressure and mass; a mover's suction, a valve's or heat side's inlet), throughput, a pipe's velocity and gradient, a filter's load, the Δp (a compressor with a ratio reads the ratio), a heat side's outlet, duty, bypass, fans, set temperature and available duty, the sensors; a casing's Drive, a fan unit's Power, a pump's Suction and Health.
- **One dense fluid** (`DenseLabel`): the view carries no phase traits (no wire field), so the screen evaluates the shown contents' one root on the client's own catalog once per published view and stream (`FluidDeviceScreen.denseRow`, kept until the next). Above reduced density 0.5 the tab and legend of its row read "Dense" (`DeviceColumn.phaseKey`), a tank's level line "No interface", a pump's gas meter its head share `GasEntrainment.headShare(α, p)` on the server's α and the suction pressure. The same root's reduced density gives the fluid's liquid-like weight (`DenseLabel.read`, `Reading`, `weight(δ)`, the server's `pumpLiquidLikeWeight` law), and the "Dense" share's colour is the vapour's blended to the liquid's by it (`DeviceMeters.denseColour`, `DenseLabel.blend`): one colour on both sides of the slot rule's 1. A compound the client lacks keeps today's words and colours. A dedicated server's datapack override is not on the client: the label follows the client's data.
- **A pump on two phases**: with a centrifugal curve and 0 < α < 1, the Suction group shows "Head share" (`npsh:head`, `GasEntrainment.headShare(α, p)`) beside the gas (`Suction.headShare`).
- **Pages** (`Page`): Overview (all; a heat unit's stream switch first, then the phase keys and the component table in the shown basis and flow time; a pump's curve), Composition and Solids (an editable generator), Connections (a pipe with more than one), Outlets (a tank), Datasheet (a structure with a fluid device: `VesselScreen.sheet`'s glass, [client-equipment-screens.md](client-equipment-screens.md)), Control (a heat side; the page last chosen on a heat unit opens first this session), Accessory (a drum with a blanketing or safety valve; a pipe's safety valve is the pipe's only page). Page numbers never meet a wire, menu or saved value.
- **Footer**: Close, Apply and four display keys (composition basis, temperature, pressure, flow time) on their tray; tanks and filters have no Apply; a probe menu (`menu.debug()`) only reads. The keys save the choice in `ClientConfig` and send nothing.
- **Status words** (`statusText`): a data-range notice is cut from the end (marker `"; outside data range: "`, `DataRangeNotices`), the rest worded clause by clause, the notice appended unchanged. `HELD`, `ERROR`, `WAITING`, `closed` and `UNBOUND` pass through in the warning colour; "HELD (phases): …" passes through as `HELD`; "STEADY: no flow" reads `no_flow`, any other `STEADY:` reads `flowing`, `FULL` or `READY` reads `ready`. A column member's clause `COLUMN: part of the column …` reads `status.column`.
- **Cooling Overview** puts the fan controls first where fitted. Key data shows the accepted inlet and outlet temperatures and the inlet pressure. The air cooler's rotary selector and fan modes sit together on Overview. Choose outlet temperature or fixed fan speed. A saved duty controller continues until the operator selects another mode or switches it off. Actual cooling duty and pressure drop are in Readings, with separate Fans, read-only Fouling and Corrosion groups where applicable. Thermal conductance stays in the engine's model.
- **Furnace Overview** leads with the burner rotary selector and radiant outlet target. Key data starts with the actual radiant outlet temperature from its physical port. Coil absorbed duty, combustion, pressure drop, fouling and corrosion follow. Fuel and power alarms have priority on the status strip. The fuel-buffer gauge uses accepted receiver pressure relative to the design charge and the firebox delivery pressure. The four process cards use their coil's own accepted interval. The Datasheet shows the static design. Electrical displays show actual draw or output in kW and FE/t, with power alarms on the status display.
- **Heat Control tab** holds Off and On, then the target and its setpoint or manual bypass. Outlet temperature and duty are available, along with feed ratio and column control where supported. The low limit, actuator effort, line status and Check lines retain their side-specific behavior.
- **Machine page**: a Create coupling's page only reads. A prime mover has Off/On, a set speed up to its rated speed, and the fuel group from `MachineView.Fuel`.
- **A choice's hover** (`KitDoor.choice`): a choice row's hover stands beside the door column, level with its row, so it covers none of the list; other hovers stand at the pointer.
- **A control valve with no signal** (`FluidNetwork.ValveData.noSignal`): the message display reads NO SIGNAL in place of the engine's words, not again under the opening; the Set point shows for the selected sensor's kind only. The screen rebuilds when the published choices or the selection change.
- **A desalter's status** (`runtime/fluid/DesalterStatus`): one clause in the owner's order NO FIELD (its store unpowered; it replaces the store's NO POWER), GASSING, NO WASH WATER (the wash share known and under 0.5 %), else none; `FluidDeviceScreen.clauseText` says its word in the client's words (`status.no_field`, `status.gassing`, `status.no_wash_water`), the clause's reason and remedy in the status line's hover. The field's draw and store stay in the Power group.
- **Converters and stills** lead the device column with their groups (`DeviceColumn.Input.lead`); a converter's Apply sends `ConverterEditPayload`, admitted as a queued edit.
- **Accessories**: `Controls` carries `blanket` and `relief` (Pa absolute, 0 none); drafts start at the fitted value or `DEFAULT_BLANKET`, `DEFAULT_RELIEF`; the server keeps each in its valve's range.
- **Controllers**: the screen keeps drafts through publications and refuses to apply an enabled loop with a disconnected input or output; sensor hovers show coordinates and the attached id. The DCS column page has no glass.

## Laws and constants

- The client checks only the compressor ratio before sending (`FluidNetwork.pressureRatioAllowed`); every other range is the server's, whose reason arrives as the reply ("Not applied: …").
- The Phases group's bar counts only crystals in its fourth share on a mole basis; a custom solid is reported as excluded. The aqueous phase retains its name across compositions. The Contents tab shortens the name if needed and shows "Aqueous phase" on hover.
- Molecular weights are kg/mol, so mol × weight is kg. A pump's life reads minutes of play at its present wear (`DeviceColumn.Suction`), "—" while it does not wear.

## Formats

The menu, edit and display payloads are on `NetworkProtocol.VERSION`; their rows are in [FORMATS.md](../FORMATS.md) ("Wire protocols"). Nothing here is saved.

## Tests and gates

In `test`, `src/test/java/com/wormzjl/icheme/client/gui/common/` unless noted; each builder's gate runs at every width its screen takes and checks every text's English line, rows that fit, widgets in line, latched positions and widgets that keep their slots:

| Test | Proves |
|---|---|
| `DeviceColumnTest` | The door column's groups for each kind, `assertInLine`, a widget keeps its slot while readings change, the accessory groups |
| `VesselSectionTest` | The vessel section inside its box at every size, standing and lying, each layer empty in turn; readings whole and apart; one batch |
| `DeviceMetersTest` | The meters' values, units and order |
| `HeatControlColumnTest` | Layout C and its split, each side's switch, targets and settings, a ratio's reading, the lines' note, the `column` mode |
| `HeatDiagramTest` | Every unit's and line design's parts inside the grid and apart, a square and a pill per nozzle, readings that name only the unit's parts, no lang key defined twice |
| `DialogColumnsTest` | The gauge, pipe tool and datasheet doors, the palette's gap, the glass and bands, the footer |
| `MachineColumnTest`, `PumpCurveTest` | The machine page's rows (samples in the test class `MachineColumnSamples`); the pump curve |
| `ConverterDoorTest`, `StillDoorTest` | The converter's and the still's groups at every width (the converter's in a DCS column too) |
| `FluidGuiConsistencyTest` | Units, phase bases and the frame ([client-kit.md](client-kit.md)) |
| `runtime/fluid/FluidPacketCodecTest` | The menu payloads, the static and live split, the delivered-view cache, the heat payloads, a pipe's line reading |
| `FluidPresentationGameTests` (GameTest) | Open replays the cached snapshot, then follows the bucket; acknowledgements on the next bucket |

The status words, the overview table, the Solids rows and the Control tab's status words have no test: judge them on a render or in a check the owner asks for. Renders: `tools/heat-gui-renders/` (`GuiPrototypes` for the pages and dialogs, `HeatDiagramRender`).

## Traps

- The screen reloads its drafts when `inputRevision` changes: text the player typed and did not apply is lost when someone else's edit is applied.
- A live payload is ignored until a static payload has arrived for this menu.
- The Control tab re-reads two server clauses by format, `LOW LIMIT: the outlet is held at %.1f K` and `DUTY INSUFFICIENT: outlet %.1f K below the set point` (`FluidDeviceScreen.LOW_LIMIT`, `DUTY_SHORT`), and a status's `since N s`. Changing those server strings needs the patterns changed with them.
- A tank's Accessory tab must not size its scroll bar from pipe information: a tank's view carries none.
- The GUI says "Organic phase" and "Aqueous phase"; code identifiers and stream ids still say free water.
- `MachineScreen` keeps its own name entry (no follow, no Enter), unlike the screens on `NameEntry`.
- `EquipmentConstructorScreen` and `PipelineToolScreen` do not draw their frame in one batch: their `PaintSwatch` widgets fill straight on `GuiGraphics`. `GaugeScreen`, `MachineScreen`, `ControlPanelScreen` (and the assembly and datasheet screens) do.

**Snapshot:** `2ecd25052`, 2026-11-22.
