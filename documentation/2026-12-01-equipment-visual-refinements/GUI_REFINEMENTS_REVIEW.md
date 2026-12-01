# GUI refinements: review

Owner, 2026-12-01 (pasted list):
1. "add Furnace and heat equipment flowrate beside the temperature"
2. "Remove the desalting section in desalter GUI (user can lookup through the compositions), try to regroup the control
   and readings (they shouldn't be put together). put corrosion section to the bottom (that applies to all GUIs)"
3. "Content tab should name the streams better, like water inlet/outlet or oil inlet/outlet. Try not use the directions
   when possible"
4. "Can't see the stream tags except for reservoir inventory, tags display should be collapsed as default"

Labels: *read* (code), *seen* (software renders, `tools/heat-gui-renders/`), *measured* (test).

## What the screens did (read)

- Heat equipment showed each stream's temperatures and no flow beside them: the furnace's Key data (four
  temperatures), the exchanger's side readings, the air cooler's Key data. A heat side's own page read its flow far
  below its inlet temperature.
- The desalter had no equipment Overview: the old device page, its Controls group holding the four set points and the
  interface it reads, a Desalting group (wash, salt in and out, removed), its composition glass showing the inventory
  alone. Its streams were only on the Connections tab, named by face ("Bottom (south): liquid outlet"). Its set points
  had no Apply: `controlsApply` sent nothing for a reservoir without a blanket or relief valve, and the footer showed Copy
  in Apply's place. Found here; fixed.
- Corrosion stood mid-pane on the device page (after the Phases), the vessel Overview (before the gas–liquid
  separation), the rotating Overview (before Power), the boundary Overview (before its lead rows), the process Overview
  (before the route, sizes and instruments) and the column's Integrity page (before the Reactions).
- Tags: the engine published contents for a vessel's inventory, a junction's stock and a vessel's leaving nozzles. An
  entering stream, a heat port (furnace coils, exchanger sides, kettle and still ports) and a boundary block's streams
  carried none, so their cards showed no Contents. Where shown, the Contents stood open under every card.

## What changed

1. **Flow beside the temperature.** Furnace Key data: Radiant out T, Radiant in T, **Radiant flow**, Conv. in T, Conv.
   out T, **Conv. flow** (one stream passes a coil: the inlet's flow, else the outlet's). Exchanger side readings: Outlet
   T, Inlet T, **Flow rate**, Duty, ΔP. Air cooler Key data: Inlet T, Outlet T, **Flow rate**, Inlet P. A heat side's page
   (kettle tubes, still sides): inlet T, outlet T, through-flow, then its pressures. Mass flow in the player's time unit.
2. **The desalter on the drum's Overview** (`VesselOverview.supports`, `VesselOverview.desalter`): Controls (the four set
   points only), Readings (temperature, top and base pressure, **Interface**), its relief valve, Power, Gas–liquid
   separation, Corrosion. No Desalting group: the salt in and out are on the crude streams' Contents. Its figure draws the
   vessel, its interface and its four connections; its composition glass shows the inventory and the four streams. Apply
   sends its set points (`controlsApply`). Its Connections tab goes, as a drum's did: the stream cards replace it.
3. **Corrosion last** on every pane and page: `DeviceColumn.rows`, `RotatingOverview`, `BoundaryOverview`,
   `VesselOverview`, the process Overview's extras (`DeviceColumn.beforeWall`), the column's Integrity page. The furnace,
   exchanger and cooling Overviews already closed with it.
4. **Stream names.** A nozzle whose role fixes its way reads its name alone: "Feed", "Vapour outlet", and the desalter's
   "Crude in", "Wash water in", "Desalted crude out", "Brine out"; "In ·" or "Out ·" only for a side or bottom nozzle or
   a stream against its role. A one-block reservoir's streams, a boundary block's streams and the Connections page's rows
   are named by what they carry (`StreamNames`): Oil, Water or Gas inlet or outlet (the phase with 90 % of the mass;
   otherwise Inlet or Outlet), the face only where two share a name ("Water outlet (south)"). An idle connection keeps
   its face. The tab's title is Connections.
5. **Tags on every stream, folded.** The engine attaches each published stream's contents by its donor rule
   (`TankOutlets.leaving`): a nozzle's leaving stream its node's stock, an entering one its pipe's far end's
   (`TankOutlets.nozzleSample`, used by vessels, desalter ports and boundary blocks), a heat port the node it reads
   (`HeatPresentation.port`, `poolPorts`). Every card's Contents fold under a heading with a mark; pressing the heading
   opens or closes them (`CompositionTable.folding`, `CompositionCard.Action.fold`), on the equipment Overviews and the
   column's Compositions page. No wire field is new: `FluidView.Port.contents` existed.
6. **The exchanger's sections** (owner, on the exchanger's "Flow rate": "what flowrate?", then "Individual tube/shell/bypass
   sections"). The pane showed one side's readings, read at its tees: with a bypass fitted that side's Flow rate was the
   whole stream at T1, the tubes or shell carrying it less the branch, and its hover said "through this pass". Now:
   **Tube** and **Shell**, each read at its own nozzles (inlet T, outlet T, the flow through that side, its duty, ΔP), then
   the fitted side's **Tube bypass** or **Shell bypass** (total flow at the inlet tee, the mixed product's T at the outlet
   tee, which the trim's Outlet T controls, branch flow, share, CV1, CV2), Fouling (both sides), Corrosion (both walls).
   `ExchangerOverview.Input` holds both sides and the whole stream (`ExchangerOverviewData.readings` at the nozzles,
   `stream` at the tees). Render: `exchanger-overview-built-shell-manual-full` (the pane in one view: shell 552 kg/min
   through it of 690 at the tee, 138 in the branch). My earlier word that the sheet's numbers disagreed was wrong: its
   bypass is on the shell (138 of 690 is 20 %).
7. **Owner, 2026-12-01:** "only put equipment relevant info" (the desalter showed Gas–liquid separation): the carry-over
   splits into Oil–water separation (water in oil, oil in water) and Gas–liquid separation (liquid in gas), each only
   where the vessel has its readings (`DeviceColumn.carryOver`); the desalter, liquid-full, publishes no liquid-in-gas and
   shows the first alone. "'target' renamed to control mode": the heat side's plate. "duty should have a sign": every
   duty reading signs the heat into its stream positive and out of it negative (exchanger sides, a heat side's page, the
   air cooler, the cooling tower's water, `tower_cooling_duty` now "Duty"); the duty set points stay sizes (the controller
   holds a size; the side gives the direction).
8. The vessel drawing gives a marker crowded at a head (the pane's edge one side, the shell the other) its label over or
   under the shell (`VesselFigure.placeLabel`).
9. **Owner, 2026-12-01:** "shouldn't use simplifications in GUI" (on the vessel Readings' "Temp.", "Top P", "Base P").
   Every abbreviated label is written out, 75 lines of `en_us.json`: the vessel Readings take the meters' own labels
   (Temperature, Top pressure, Bottom pressure; the three `_short` keys go), "T" and "P" become temperature and pressure
   (Inlet temperature, Radiant outlet temperature, Discharge pressure, Supply temperature, the set points' "Outlet
   temperature set"), ΔP and dP "Pressure drop", "Conv." Convection, "PA" Pumparound (the column's composition tab
   "Pumparounds"), "Ref." Reference, "Max" Maximum, "Asphalt.", "Acid no.", "Hydrol. Cl" in full, "T/T" tangent length
   and "D" diameter in the sizing summaries, LP, MP and HP steam in full, the flowsheet's Condenser and Reboiler marks,
   "HC vapor" Hydrocarbon vapour; the column Operation's compact Hydraulics tab keeps its full name. Kept (my call, open to
   veto): units, the tags CV1 and CV2, the column calculator's D1, PA1 and S1 marks on its drawing, and NPSH, FCC and
   CFB, which are the names. A long label wraps beside its box; at the narrowest widths the kit puts a group's labels
   above its boxes (the furnace's Key data). Renders: `tmp/gui-refine/spelled/`. The rule is in the `gui-creation`
   skill's Texts.
10. **Owner, 2026-12-01:** "Column mode should be hidden", then "Automatic for columns". *Physics:* a column's condenser
   water (and its reboiler's and pumparound coolers' utilities) carries the duty the column gives it; the column sets
   that flow through the side's feed station (U2: the water rising 10 K, under the column's ceiling). *What the code did
   (read):* only a side the player had put in the Column mode asked for that station (`HeatUnit.lines`); every other
   column side's water ran as its line let it, and a new player had to know to pick Column. *Now:* the engine derives
   the sides a column serves from its unit's facts (`FluidWorldAuthority.columnServed`: each unit's condenser water,
   reboiler utility and pumparound cooler utilities, the sides its Start found partnered with a member it holds; a
   stopped unit keeps them, a leaving one none). Such a side asks for the feed station whatever its mode
   (`FluidWorldAuthority.asked`, read by `ExchangerLines`, `operate`, `linesStatus`, `controlReserved` and
   `HeatPresentation`); a Start or a dismantle that changes the set drops those exchangers' reports and queues their
   checks (`AssemblyService.served`), so the station is checked without a press. No player fact changes: the side's own
   mode stands and returns when the column goes. Column leaves every list (`HeatControlColumn.targets`); a served side
   shows "Set by the column" under Control and the flow on its Feed valve (actuator `column_valve`), or under Flow
   station while the station is not complete (`column`). A stored COLUMN mode asks for no lines. *Effect (not
   measured):* a column whose condenser water has a complete flow station now has the column set that flow where the
   player had left the side Off. No test world builds a flow station on a column's water side (read: `testworld/`, the
   column GameTests), so at Start their condensers check to CHECKED and their water runs as before; not measured. Render:
   `tmp/gui-refine/auto/exchanger-overview-built-shell-manual-column-served`; the exchanger sheets' side control is now
   the game's (feed only: Feed ratio).

## Renders (seen)

`tmp/gui-refine/after/`: `vessel-overview-built-desalter*` (standard, minimum, Readings tab, the crude streams' Contents
open, tall), `desalter-*` (the five states), `furnace-overview-built-*`, `exchanger-overview-built-*`,
`cooling-overview-built-*`, `vessel-overview-built-drum-*`, `process-equipment-overview-remaining-*`,
`boundary-overview-built-*`. The render tools draw illustrative samples: the reservoir and boundary sheets do not run
`ProcessOverviewData` or `BoundaryOverviewData`, so their stream names are covered by `StreamNamesTest`, not a render.

## Texts

New: `overview.furnace.radiant_flow`, `overview.furnace.convection_flow`, `overview.flow_rate(.hint)`,
`overview.desalter.*.short`, `stream.*`, `contents.fold.hint`. Removed: `device_group.desalting`, `desalting.hint`,
`desalt_wash(.hint)`, `outlet.top`, `outlet.side`, `outlet.bottom`, `outlet.bottom_head`, `outlet.overflow`. Changed:
`outlets` "Connections". The other languages wait for the translation commit.

## Tests

- Compiled: main, tests, fluid GameTests.
- Updated or added: `DeviceColumnTest` (the wall closes every column), `OperationColumnTest` (Corrosion closes the
  Integrity page; the Contents fold and open), `ContentsTableTest` (folded heading, its action), `FurnaceOverviewTest`,
  `ExchangerOverviewTest`, `CoolingOverviewTest` (the flow rows), `VesselOverviewTest` (the desalter's pane),
  `DeviceMetersTest` (the Desalting meters gone), `StreamNamesTest` (new).
- Not run yet. `affected.mjs select --since HEAD`: 420 of 685 classes (the engine's stream contents reach every world
  test); since main, with the generators: 638 of 685.

## Open

- The selected tests (a sub-thread, for the owner's approval).
- In a game client: nothing seen.
