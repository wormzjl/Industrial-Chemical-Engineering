# Process simulator: the screen, its pages and doors, the runner and the files

Up: [code guide](README.md) · the sheet and the block: [process-simulator.md](process-simulator.md) · sizing:
[simulator-sizing.md](simulator-sizing.md) · the GUI kit and its rules: [client-kit.md](client-kit.md),
`.claude/skills/gui-creation/SKILL.md`

## Read this when

- The simulator's screen draws, lays out, scrolls or hit-tests wrong; a door's row, a page or a dialog misbehaves.
- An edit, undo, redo, drag or paste goes wrong; a passage end refuses a stream.
- Run, Stop, Solve alone or Size all hangs or runs on the wrong thread; Run stays lit or dark wrongly.
- Open, Save as, Delete, the examples or the autosave misbehave.
- A help tour stop is missing on the simulator.
- The trickle bed's door (the reactor designer) misplaces a row, refuses a setup, picks the wrong catalyst or shows no catalyst life.

## What it does

`ProcessSimulatorScreen` is the one Minecraft class of the screen: it forwards events and draws. Everything it shows is
built Minecraft-free in `client/gui/flowsheet/`, so `tools/heat-gui-renders/SimulatorRender.java` draws the same pages
from shipped code. The frame has five tabs (FLOWSHEET, RESULTS, SIZING, METALLURGY shown as Materials, BASIS); the sheet is drawn on a canvas with pan
and zoom; a click on a unit or a stream opens its door; edits go through one editor with undo and redo. Runs go to
`SimulatorRunner`, one at a time on its own low-priority thread; the screen polls it each tick, uploads finished runs to
the block (`SimulatorBlockHost`) and autosaves through one writer thread.

## Class map

**`client/gui/flowsheet/`** ([source](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/)), Minecraft-free.
Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`SimulatorRunner`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SimulatorRunner.java) | The run half of the host: one daemon thread "IChemE simulator run" at the lowest priority, one job at a time on a private copy of the sheet (Run, Solve alone, Size all, the quiet rate); Stop sets a flag the next checkpoint throws on and drops the columns' warm starts (`FlowsheetRun.cold`); `steady` (the last steady run starts the next Run), `restore` (from a block's stored steady run); each rating also rates the units' materials (`Engine.materials`, `Rated.materials`); after a run and its rating, on the same thread, each trickle bed's catalyst life (`Lives`, `Lives.Units`: a life or the refusal's words by unit, valid for that run only; `lives()`, `working()` while they are in hand); a rating takes the lives' place and they start again after it, and whatever breaks them, an Error too, is each bed's refusal, never the run's | 490 |
| [`SimulatorHost`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SimulatorHost.java) | What the screen asks of the outside: `run`, `rate`, `settle`, storing; the last run's catalyst lives (`lives`); the catalyst designs in the player's hands (`heldCatalysts`, read from the client's own inventory, nothing sent); `NONE` for the render tool and tests | 183 |
| [`SimulatorFrame`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SimulatorFrame.java) | The frame as rectangles: title, tabs (`Tab`), file keys, the status display, the canvas's well, the palette, the footer; `keys`, `keysOnTabRow`, `wideKeys`, `recesses`, `conditionsKey`, `conditionsRecess` | 298 |
| [`SimulatorPage`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SimulatorPage.java) | Which keys stand where on each page and what draws (`back`, `keys`, `runDue`); the palette's tile captions (`Tiles.Tile.caption`: the two tower tiles take a `.short` name); `portHover` through `PortHover.simulator` | 346 |
| [`Door`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/Door.java), [`DoorFrame`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/DoorFrame.java) | A door as a builder says it (texts, rows, entries, glass, footer keys; `View` with a feed's `FeedMixture`, `Glass`; `Slot.picker`, a slot the screen fills with a `ComponentDropdown` of its `choices`); where its parts stand (`tabs`, `title` beside the theme and help keys); `View` also keeps the trickle bed door's selected zone and thermowell, its Profiles curve, its life span and its Catalyst page's refusal | 227, 107 |
| [`SheetContext`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetContext.java), [`SheetUnits`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetUnits.java) | What every door and page reads (the sheet through its editor, the run, the display units, `into`, `outOf`, `streams`, `feedMoles`, `density`, `conditions`); the display keys' units (`Basis`, `flow`, `molesOf`, `reading`, `p`, `drop`, `KMOL_PER_HOUR`, `conditions`) | 189, 154 |
| [`UnitDoors`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/UnitDoors.java), [`UnitGlass`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/UnitGlass.java), [`Reader`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/Reader.java) | Every unit's door as rows (heat units set an outlet temperature, the exchanger also an area; a fired heater set apart has a Radiant and a Convection group, and its set point group the optional Outlet pressure (`pressure`, blank for none) with the Pass valves meter where it is set; a cooling tower its target (induced), geometry and readings, `Quantity.LENGTH` in m, and its Treatment group: the blowdown target, makeup, blowdown and cycles, and its Circulation (`flow`, kg/s, the tower's reference water by default; D7 of batch 2026-12-10-test-world-utilities); the shell boiler its steam set point, its Heater choice (solid, liquid, electric), the drum group and its readings; a kettle its Service choice, and in steam service the drum group (`drum`: the drum pressure, its one pressure, the blowdown target; steam, feedwater, blowdown, the drum water's dissolved solids, the feed's hardness, the scale's growth in kg/h); `Quantity.MASS_FLOW` in kg/s, `CONTENT` stored in kg/kg and shown in mg/kg); its glass (the shipped drawing, the streams, the sketch; a heater set apart draws `HeatDiagram.furnace()` with each coil's own duty); one reading of a unit's results in the display units. | 692, 250, 42 |
| [`AdsorberDoor`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/AdsorberDoor.java) | The adsorber set's rows and keys: the adsorbent (a list over the bundled records), beds, bed diameter (a typed one takes the constructor's nearest size), charge; the pressures; the sequencer (steps ended by time or feed volume, purge ratio, equalizations stepped up to what the beds allow); the run's readings; `panel` for the selection's panel | 108 |
| [`DesalterDoor`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/DesalterDoor.java) | The electric desalter's Design tab: the field's switch, the vessel's two sizes and its pressure, then what the run read (wash water, the water's settling number, the field's power, the temperature) | 57 |
| `TrickleBedDoor` (pp), `ReactorGlass` (pp) | The trickle bed's door, the reactor designer (`UnitDoors` hands it the `trickle_bed` tile): five pages (`Page`: REACTOR, CATALYST, PROFILES, LIFE, EQUIPMENT; tabs Reactor, Catalyst, Profiles, Catalyst life, Equipment). Reactor: the diameter, typed and snapped to a buildable size (`diameter`: within `ReactorDesign.NARROWEST` to `WIDEST`, then `UnitDesign.snap` of `TRICKLE_BED_REACTOR`, so the pilot sizes 0.4, 0.6, 0.8 m and the 0.5 m grid from 1 m), zones added up to `ReactorDesign.MOST_ZONES` with heights in `HEIGHT_STEP` 0.5 m from `SHORTEST_ZONE` to `TALLEST_ZONE`, each distributor's quench (on or off, flow set, the flow it takes on the run shown, and valve capacity: the sets share the whole wired quench in proportion; a new one at the vessel's standard valve, `ReactorDesign.standardValveCapacity`, its set half of it), Remove zone takes the zone selected with its thermowells and a distributor, thermowells up to `MOST_THERMOWELLS` (tags TI-n from the top down, `WellNumbers`, as on the built reactor), and with the diameter the outlet set. Catalyst: each zone picks, from a list of full names, a design of the sheet's library or of the catalog's reference designs (`Offer`, `references`; a reference design the library lacks comes in with the pick, one undo step), Copy from item takes the first held catalyst's design under its name (`Copy`; a different design under a used name is refused on the column's last row); the design's form, size, texture and the catalyst items the zone takes. Profiles: the temperature or pressure curve (`Curve`) beside the strip. Catalyst life: the catalyst's age (`age_hours`) and the run's life against process hours (`SPAN` 8000 h shown at first, `SPAN_STEP` 1000 h, to `BedLife.SPAN_HOURS`). Equipment: the sizing's limits as a table. The glass (`ReactorGlass`) draws the vessel's strip (`ReactorElevation`, shared with the built reactor's Overview, [client-equipment-screens.md](client-equipment-screens.md)) with the setup's callouts over a faint curve, or the chosen curve at full strength, or the life across the whole glass. The door sets no target and sizes nothing; each edit writes the unit's SI keys through the editor, one undo step a key | 829, 446 |
| [`ReactionRows`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/ReactionRows.java) | A reacting unit's Reactions group on its Design tab: the free water's pH, the residence (the sump's; "no size"), each record's conversion by its English line, a record `SheetReactions.heldBack` names "not on a sheet"; an exchanger's per side | 70 |
| [`ColumnDoors`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/ColumnDoors.java), [`ColumnGlass`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/ColumnGlass.java) | The column's door through `CalculatorColumn` (its tabs, Templates, Save design; `duties`); its glass (the drawing, the connections, the Results pages, `streamPairs`, `productHeader`, `nodePairs`, `dropText`) | 524, 345 |
| [`StreamDoors`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/StreamDoors.java), [`StreamProps`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/StreamProps.java) | A stream's door (`isFeed`; a feed's Overview, Composition and Solids tabs: flow, T and P; relative amounts on a mole or mass basis key, kept as a `FeedMixture` draft whose sum leaves the feed's absolute flow as it was (the first entries into an empty feed make kmol/h or kg/h); each particle grade's diameter and mass flow; Copy and Paste; `writeFeed`, `portName`); what a stream's meters read (`Fluids.weight`; `Phases.dense`: one dense fluid's share reads "Dense", its words "dense fluid", no vapour share); a feed's Crude group; the glass (`contents`): the phase keys, the phase's table, then the whole stream's contents under it (`ContentsTable`; its Oil and Free water heading rows in the heading's colour, `Rows.groups`), each component row hovering that carrier's own tags; the table scrolls in the glass's own view | 562, 125 |
| `FeedGlass` (pp), `FeedMixture` (pp) | A feed's Composition or Solids glass: one scrolled table of entries (a component's relative amount and its share, or a grade's diameter and mass flow) with a picker row that adds a component the mixture lacks or a solid material (`solidMaterials`); the relative-amount draft (`RelativeComposition`) beside the sheet's absolute amounts, rebuilt when the feed or the axis changes, written back as mole fractions of the held flow | 139, 61 |
| [`CrudeEntries`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/CrudeEntries.java), [`StreamContents`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/StreamContents.java) | A feed's whole-crude values as an assay states them, read as a vessel reads a stock (`StockContents` on `SheetTags.crude`), a typed value solved back by bisection to the file's factor (a profile tag) or target (a `HOLDUP` tag) on the feed's present cuts, or to one ratio on a tag the crude states per carrier (its split kept, 0 clears it); a stream's `FluidView.Contents` with its carriers' own tags from a solved stream's tags, none for a stream with no tags, shown by `ContentsTable` under the door's composition; the client reads both from the run it holds, nothing on the wire | 127, 68 |
| [`ResultsPage`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/ResultsPage.java), [`NoteText`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/NoteText.java), [`SheetResults`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetResults.java) | The Results tab (streams, units, the log, the balances; the picked streams' Contents in two groups, Oil and Free water, each under its name, `contentsRows`: the water's group with its hardness, dissolved salts, dissolved solids and conductivity rows); a note in the player's units; a run as the screen reads it (`readings`: a unit's and its parts'; a heater's `duty` the sum of its two coils'); the Results balance counts a cooling tower's duty as heat cooled | 534, 120, 111 |
| [`SizingPage`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SizingPage.java), [`SizingGlass`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SizingGlass.java) | The Sizing tab's four views (sizing method apart from equipment type, count and size; `open`, `number`; a model's box reads the model's capacity in its unit, `UnitDesign.sizeText`, while its steppers step the model); its table, picks and scroll (`Table.branch`, `parented`); the limits table's layout (`Limits`) and its per-row hover (`hover`, `advice`: the "Suction density" row's advice); a cooling tower's size read-only under the constructor's tower labels, no Auto or Fixed (as a valve); a pump discharge to the millimetre off the hundredths (`discharge`); the basis group's fourth entry, the sheet's water hardness in mg/kg; a shell boiler's size as its rating in MW; a trickle bed's diameter, zone count and height read-only, no Auto or Fixed (its door sets it up); a steam kettle's shell alone, no tubes entry, stepped on the steam sizes (`steamKettle`, `stepped`); a gas purifier's bed diameter and number of beds | 1101, 547 |
| [`MaterialsPage`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/MaterialsPage.java), [`MaterialsGlass`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/MaterialsGlass.java) | The Materials tab: each unit rated for the four materials of construction (the rating's `SheetMetallurgy.Rows`), Auto or Manual on the door (`press` writes `UnitFacts.material`, one step), `chosen` for Send to block; the unit table, the picked unit's four materials, picks and scroll; the mechanism cell with the pH where the governing stream or a column's worst spot is wet (`attack`) | 182, 191 |
| [`BasisPage`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/BasisPage.java), [`SelectionColumn`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SelectionColumn.java) | The Basis tab (package, design basis, solver settings); the selection's panel (readings, a feed's entries, Auto's sizes; a cooling tower's cooled temperature and duty; an adsorber set's product purity and recovery) | 86, 156 |
| [`FileColumns`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/FileColumns.java), [`FlowsheetExamples`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/FlowsheetExamples.java) | Open and Save as dialogs and file names (`entries`, `opened`, `deletable`, `delete`, `nameAfterDelete`, `changes`); the bundled examples (`assets/icheme/flowsheet_examples/index.json`, read through a resource function) | 381, 81 |
| [`SheetEditor`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetEditor.java), [`SheetGestures`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetGestures.java), [`SheetClipboard`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetClipboard.java) | Every edit with undo and redo, tags and refusals (`takes`, `roles`); the mouse and key state machine (`Mode.PAN`, `drawRings`); the one clipboard (`paste`; a copy with its carriers' tags pastes them as the feed crude's `carriers`, exactly; `pasting` takes the system clipboard's JSON composition first (`read`, `Board`), else the game's last copy; every copy writes its JSON there, `json`); a new tile's defaults (a fired heater set apart, the towers' `CoolingTowerUnit.defaults`; a shell boiler at 5 t/h on the solid heater and a kettle in reboiler service, each with the drum's 10.2 bar set (its steam leaving at 10 bar) and 3000 mg/kg target, `drum`; a trickle bed 1 m across with one 3 m zone of the reference catalyst, which comes into the sheet's library with it (`withReference`), and a 60 bar outlet set; a gas purifier with its product at the feed's pressure less the drop); pill and segment moves through `StreamRoutes`; `SheetGestures.DOUBLE_CLICK_MS`; the catalyst library's edits (`catalysts`: the library alone, or with a unit's settings in one step) | 711, 436, 477 |
| [`StreamRoutes`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/StreamRoutes.java) | A drawn stream's route edits, its ports fixed: `withPills` (a free end's pill as a route point), `movePill`, `moveSegment` (a moved end segment gets a new corner, so the port or pill stays); shared by the simulator and the DCS sheets | 61 |
| [`SheetAutosave`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetAutosave.java) | The autosave's one writer (`CLIENT`), off the render thread; each file's newest sheet wins | 69 |
| [`SheetLayout`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetLayout.java), [`SheetPainter`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetPainter.java), [`SheetView`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetView.java) | Boxes, ports, routes and hit tests (`at`, `grabs`, `REACH`; reads a stream's `route`; a stream between two side ports of one unit loops above or below its box; `of` for the simulator, `forPlant` for a DCS sheet: the built kind's physical ports (`PlantKinds.physicalPorts`, plus the auxiliary ports a stream holds), either direction on a port, a tee of the pipes a dot its lines meet in, `Box.junction`; a valve, a filter or a cooler turned to its line, `turned`; all automatic lines laid together by `DcsPipeRoute`, `route`; the signal lines laid over them, `over`); the shell boiler's ports: feed at the left, steam on top, blowdown underneath; a cooling tower's makeup low on the inlet's side and its blowdown underneath; a trickle bed's feed and hydrogen on top, its quench at the side, its effluent underneath; a gas purifier's feed high on the left, its off gas on top, its product low on the right; drawing (`draw`; the live display's overload: a label scale, only the observed heads, or each head captured for another pass, `HeadCapture`); pan and zoom | 967, 412, 88 |
| `DcsPipeRoute` (pp), [`PortHover`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/PortHover.java) | The automatic lines of a DCS sheet: a plain path that meets nothing stays, any other is the cheapest way over a 7 px grid (its length, bends, crossings, px on or beside another line and on labels), the short lines first, then one more pass for those that still meet something; never through equipment where there is a way round; a port's hover lines (its unit and name, the streams it holds, what is left open; a tower's makeup, which the tower may set, says nothing is left open) for the simulator (`simulator`) and the live plant sheet (`plant`) | 394, 118 |
| [`Symbol`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/Symbol.java), [`Tiles`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/Tiles.java) | The symbol atlas (`textures/gui/flowsheet/symbols.png`; `INDUCED_TOWER` and `COOLING_TOWER` for the two tower tiles); the palette's categories and tiles (the shell boiler on the lying drum's symbol, in the heat category), each type's tag prefix (`prefix`: CT for both towers, B for the shell boiler, R for the trickle bed) | 114, 177 |
| [`ColumnBlock`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/ColumnBlock.java), [`AssemblyBlock`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/AssemblyBlock.java) | A column as the sheet draws it (`of(unit, door, reversed)`); a built column's assembly drawn the same way; one part for each slot of `ColumnBlueprint`, so a vacuum column shows its ejector and motive valve or its vacuum and water pumps, and a pump on each draw and the bottoms | 500, 85 |
| [`SheetState`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SheetState.java) | Each unit's look, the tears, the status, `outOfDate` | 308 |
| [`StillCurve`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/StillCurve.java) | A batch still's curve on its door's Batch tab, from the run's `Report.Series` | 210 |
| [`SimulatorTour`](../../../src/main/java/com/wormzjl/icheme/client/gui/flowsheet/SimulatorTour.java) | Where the simulator's help tours stand: each tab's tour (`simulator.materials` for the Materials tab), and each open door's: `UNIT_PAGE`, `STREAM_PAGE`, a feed's `feedPage(tab)` (overview, composition, solids), the column's `columnPage(tab)` in the calculator's page order, the reactor designer's `reactorPage(tab)` in `TrickleBedDoor.Page`'s order (`unitPage` picks it by the unit's type); the anchors a stop may name, a door's frame anchors (`editorFrame`: title, status, tabs, footer keys, glass) and its help key (`editorHelp`) ([tutorial.md](tutorial.md)) | 129 |

**The game side:** [`client/gui/screens/inventory/ProcessSimulatorScreen`](../../../src/main/java/com/wormzjl/icheme/client/gui/screens/inventory/ProcessSimulatorScreen.java)
(1245 lines; a plain `Screen` on a `ProcessSimulatorMenu`, registered by `IChemEClient.registerScreens` on
`ModMenus.PROCESS_SIMULATOR`; no slots, so a typed E is text; its help tour follows the tab or the open door, and a
`Door.Slot.picker` becomes a `ComponentDropdown`) and
[`SimulatorBlockHost`](../../../src/main/java/com/wormzjl/icheme/client/gui/screens/inventory/SimulatorBlockHost.java)
(168 lines; the game's host: the runner plus the block's store, `ranOut`, `settle`, `heldCatalysts`: the catalyst items in the player's hands).

## Main flow

1. **Open.** The menu arrives with its `Opening` and the replayed body; the screen builds the editor on the sheet, and
   `SimulatorRunner.restore` sets the last steady run from the stored results.
2. **Render.** The screen draws its whole frame, page or door or dialog and the widgets in one `Canvas.batch`: fills go
   out in runs while texts and sprites wait (`HeldDraws`, [client-kit.md](client-kit.md)). `SheetPainter.draw` batches
   the grid, each line, circle and valve, the hatch and the tear; each line ends in one head (`FlowsheetPainter.arrow`,
   `drawHead`).
3. **Input.** `SheetGestures` turns mouse events into edits, `SheetEditor` applies them with undo and redo; a door's
   `tab/` and `phase/` presses go through `Door.View.press`; an entry's edit ends on Enter or a click outside
   (`SkinField.clickOutside`, `EditFocus.ends`), and the screen's commit hook ends the editor's step.
4. **Run.** The Run key calls `SimulatorHost.run`; the runner's thread runs the job; Stop sets its flag.
5. **Tick.** The screen lets the host upload a finished run (`SimulatorBlockHost.ranOut`), autosaves every
   `AUTOSAVE_TICKS` through `SheetAutosave.CLIENT`, clears a spent status line, and re-rates the Sizing tab 10 ticks after
   the last edit (`rateWhenDue`).
6. **Close.** `onClose` lets the host send the sheet once more (`settle`); `removed()` autosaves and closes the host (the
   runner's job stops), except while the help tour hands control to a guide page or film (`TourHost.presenting`).

## Contracts

- **Window.** The screen keeps the player's GUI scale; layout and scrolling use the actual viewport.
- **Five tabs.** Narrow tabs are 54 px and narrow file keys 34 px, so the tab row ends before the file keys at 464 px; there
  the Flowsheet tab reads `tab.flowsheet_short` ("Sheet"), as Save as reads short. The Materials tab opens with the Sizing
  tab (`SizingPage.open`) and re-rates quietly as Sizing does.
- **Frame keys.** `keys(third)` puts Close in the footer and the tab's two keys, then Undo and Redo, in two pairs 12 px
  apart: on the tab row where they fit (`keysOnTabRow`), else on the title row; the tabs and file keys keep their wide
  widths only where the pairs fit between them (`wideKeys`). Each pair, the tabs, the file keys and the theme key stand
  in a recess (`Skin.recess`); the footer keeps Close bare and the display keys' tray; the P, T key stands in its own
  recess and puts each stream's T and P under its name (`SheetContext.conditions`). The Sizing tab opens only once the
  sheet can be sized (`SizingPage.open`); on it, Size all and Send to block stand in Run's and Stop's place.
- **Run lit.** Run is primary and lit amber while the results are out of date (`SimulatorPage.runDue`:
  `SheetState.outOfDate`); its hover then says `hint.run_due`; off while a run is going, Stop on. The screen's signature
  carries `runDue`.
- **Doors.** The screen builds the shown door once a frame and hands it to its signature; the column door parses its
  params once (`ColumnDoor.of`). A stream a unit makes has no tabs: its phase keys pick the glass; it opens on the phase
  that holds the most until a press sets `Door.View.phasePicked`. A stream template pastes with the template's flow;
  parts not on the sheet drop.
- **Units on the doors.** Every flow and pressure entry shows, labels and reads in the display keys' units
  (`SheetUnits.p`, `pressure().si`); a unit's own flow setting stays molar and only its time follows the key
  (`SheetUnits.moles`, `molesUnit`, `molesPerSecond`). A stream's flow follows the basis key (Mole, Mass, Volume at the
  stream's own T and P): `SheetUnits.flow` is the one format, `molesOf` the one way back; Volume leaves an entry blank
  where the density is unknown (`door.volume_unknown`). A reading that spans magnitudes goes through
  `SheetUnits.reading` (three significant figures under 1, E form under 0.01 or from a million).
- **Gestures.** A press where `SheetLayout.at` finds nothing pans; the game sends `mouseMoved` before each
  `mouseDragged`, so a pan steps from where the last drag left it. On a column only what is drawn grabs it
  (`SheetLayout.grabs`): the frame's outline, the tower, the members and the pipes within `REACH`; the empty plate pans.
- **Passage ends.** `SheetEditor.takes` lets a free passage end take a stream's start or its end; once one end holds a
  stream, the other takes only the other role. Two ends of one passage wired the same way give `PASSAGE`; two fixed
  ports of one direction `PORT_SIDE`. Where nothing decides, the stream leaves the end it is drawn out of, so a pill is a
  product. A column side entered by its second end turns its pipes' arrows (`ColumnBlock.of(unit, door, reversed)`).
- A column without a condenser is an absorber: the Equipment page's None (`condenser:none`) drops its draws, pumparounds and steam; a condenser
  chosen again fills the defaults. Its block is the tower with four valves, its trays count from the top one (`ColumnDoor.number`), and
  no template holds it (Save design does).
- **Files.** A sheet is saved as `.minecraft/IChemE/flowsheets/<name>.json`; an autosave writes `<name>.autosave.json`
  beside a named file, or `autosave-<sheet id>.json`; a player cannot use these names; a reader never autosaves. The
  autosave has one writer thread for the client (no daemon, started when there is work); a failed write hands its sheet
  back and the next tick says `store.autosave_failed`. Open lists the bundled examples first (`entries`); an example
  opens unsaved (`FileColumns.opened`) and never changes. `deletable` takes any of the player's own files, never an
  example; `delete` removes only a regular file directly in the folder, never a link, else refuses
  (`file.delete_failed`); `nameAfterDelete` drops the open sheet's name when its own file went.
- **The reactor designer's limits are `ReactorDesign`'s** (`MOST_ZONES`, `MOST_THERMOWELLS`, `SHORTEST_ZONE`, `TALLEST_ZONE`, the diameter's range), so every setup the door makes can be checked, sent and built. A value that does not read shows NaN or blank, never a refusal; the run refuses it. `tidy` drops the rows the door cannot show (a thermowell that does not read or stands in no zone, a distributor past the last zone but one) as the setup is read and before and after each edit, so a row's place on the door is its place in the settings ([simulator-units.md](simulator-units.md)). A catalyst life holds for the run it names only and is shown only while that run is on show and the unit is not greyed; so are the Equipment page's limits. Where there is no life, `lifeLine` gives the door and the glass one line (no run yet, refused, no catalyst, no feed).
- **Threads.** The runner's thread is the only one that solves; the render thread never waits on it. The screen's
  classes under `client/gui/flowsheet/` name no Minecraft type.

## Laws and constants

The screen holds no physics. Its timing constants: `ProcessSimulatorScreen.AUTOSAVE_TICKS`, the quiet re-rate 10 ticks
after the last edit; its draw-call budget is held by `DrawCallTest`.

## Formats

The screen saves the flowsheet file and the autosaves ([process-simulator.md](process-simulator.md)); the stream T and
P key is `ClientConfig.streamConditions`. Numbers: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| Frame, pages, layout | `SimulatorFrame`, `SimulatorPage`, `SheetLayout` | `SimulatorFrameTest`, `SimulatorColumnsTest`, `SheetLayoutTest` |
| Editing and gestures | `SheetEditor`, `SheetGestures` | `SheetEditorTest`, `SheetGesturesTest` (drags as the game sends them), `PassageEndsTest`, `EditFocusTest` |
| Doors and units | `UnitDoors`, `StreamDoors`, `SheetUnits` | `DoorUnitsTest`, `StreamFlowBasisTest`, `RunKeyTest`, `SimulatorColumnsTest` (the shell boiler's, the induced tower's and a steam kettle's doors at every width) |
| A feed's relative amounts | `FeedMixture`, `FeedGlass` | `FeedMixtureTest` |
| A DCS sheet's lines, tees and valves | `DcsPipeRoute`, `SheetLayout.forPlant` | `DcsPipeRouteTest` |
| A crude, its contents, reactions | `CrudeEntries`, `StreamContents`, `ReactionRows`, `MaterialsPage.attack` | `CrudePagesTest` |
| Sizing page | `SizingPage`, `SizingGlass` | `SizingPageTest` |
| Column drawings | `ColumnBlock`, `AssemblyBlock` | `ColumnBlockTest`, `AssemblyBlockTest` |
| Draw calls | `SheetPainter`, the frame batch | `DrawCallTest` |
| Runner and Stop | `SimulatorRunner` | `SimulatorRunnerTest` (`stopLeavesTheNextRunsColumnsToTheLearnedStart`), `CrudeUnitSampleTest.SimulatorRunTest` (`holdGates`: Stop inside a column) |
| Files, examples, Delete, autosave | `FileColumns`, `FlowsheetExamples`, `SheetAutosave` | `OpenDeleteTest`, `FlowsheetExamplesTest`, `SheetAutosaveTest`, `SimulatorBlockTest` |
| Tours | `SimulatorTour` | `SimulatorTourTest` |
| The reactor designer | `TrickleBedDoor`, `ReactorGlass`, `ReactorElevation` | `TrickleBedDoorTest` (every page's English texts and its glass inside itself; an editor steps the setup, a reader sees it in line; the edits write the unit's settings whole; the door's limits are `ReactorDesign`'s; a zone picks a reference design and the library takes it in one step; Copy from item), `ReactorElevationTest`, `SimulatorColumnsTest` |

Renders: `tools/heat-gui-renders/SimulatorRender.java` (with `SimulatorPrototypes`, `SimulatorSizing`); its system
properties pick a sheet, count draw calls per page or set the flow basis; `-Donly=reactor-designer` draws the trickle bed's door. Probes outside the gates:
`tools/process-simulator/`, `tools/device-names/`.

## Traps

- A body still on its way counts as read-only on the screen.
- The Sizing tab's lamps are state: the screen rebuilds them with a quiet rate job.
- `FlowsheetCatalog` and `SizingCoverage` are in `src/test`: a new kind fails `compileTestJava` until mapped.
- Results carry no column warm start: the first Run after opening starts the column from the learned start.
- A stream's T and P under its name read the run's values, or a feed's set values before a run.

**Snapshot:** `42a8b40f0`, 2026-12-31 (batch 2026-12-31-reaction-world-dcs-layout).
