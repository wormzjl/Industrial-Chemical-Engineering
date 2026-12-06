# Codex GUI, control and runtime work: review and record (2026-12-06)

Scope: the 86 Codex commits of branch `claude/test-world-startup-crash-c29f8a` from `dff17840a` to `1eb0c1335`
(2026-12-05 11:21 to 2026-12-06 17:58), in the GUI, control, fluid runtime, test world, tutorial and governance area:
236 files, +13,407 / −3,105 lines (the equipment, model, rendering and block files are reviewed in their own thread).
No Claude commit in that range touches these files, so the Codex net diff `dff17840a^..1eb0c1335` is the work.
Read the code at the final state; the commit chains (seven display-wall text commits, five DCS connection commits,
three paint commits) located what to consolidate. Labels: **read** (checked in the code), **candidate** (not proven).

## Findings

Severity: defect, physics decision (owner), rule breach, dead code, duplication, history comment, nit. "Done" names the
commit of this review that settles it; "D<n> A" gives the decision taken (numbered as sent, D1 to D14) and how it was carried out.

| file:line | severity | what is wrong | evidence | state |
|---|---|---|---|---|
| `ControlExamplesGameTests#theOverrideGuardHoldsTheTankAtItsLowLevel` (`control-example-6`) | defect (open) | Before the Codex work the example ran and failed its hold (hot 1.2 kg/s against a 0.625 kg/s refill). From `29fbdd532` its rig never gets the example's facts (`Waiting for the example's facts`, box OFF). | measured: by-name runs at `dff17840a^`, `29fbdd532` and this branch | open; commit not bisected |
| `src/test/resources/flowsheet-baselines/*.json`, `SheetFixture.singlePassExample` | defect (coverage) / rule breach (results that move) | `24039c38d` split the furnace coils of both bundled example sheets and moved the five numeric tests (CrudeUnitSample, SmallCrudeUnit, SmallUnitRecording, SampleMaterials, SampleReactions) onto byte copies (modulo CRLF) of the old sheets. No test runs the sheets players open; moved references were not stated. `tools/tutorial-recordings/SmallUnit.java` records from the new sheet, so its own test will fail at the next re-recording. | read: `diff --strip-trailing-cr` of the baselines and `dff17840a^`'s examples is empty | D1 A: one solver run of the bundled sheets, references restated |
| `science/flowsheet/unit/FiredHeaterUnit.java:51-58` | physics decision | Either coil may run alone; convection-only fires against the whole firing limit, a real convection section takes about 30 % (`UnitRatings.RADIANT_SHARE = 0.7`) and no heater runs with dry radiant tubes. | read | D2 A: radiant-only allowed; convection-only refused (`unit.free_inlet` on `radiant_in`) |
| `UnitDoors.java:272-391`, `SheetEditor.java:265-285`, `Tiles.java:20,79` | decision | Fixed-duty modes removed from six simulator units and the furnace's series/apart choice removed with no owner ruling found; saved ones still run through code marked "legacy" (and a hidden legacy tower tile). | read | D3 A: removals accepted; legacy read paths deleted |
| `science/flowsheet/unit/CoolingTowerUnit.java:116,137` | physics decision (small) | Sheet tower: no basin surface exchange (about 2.5 kW for a 10 m cell, 70 kW for the 60 m tower at 5 K), outlet at 1 atm, air 25 °C 50 % RH, N2/O2 added; `cooling_tower.balance` is a hard failure where a numerical guard should reject the trial (candidate). | read | D4: approved; recorded below |
| `runtime/fluid/ShaftTrains.java:195,1252-1255` | physics decision | Head mode always targets the pump's rated head; for a held column casing the "measured" head comes from the same curve, so it equals the target after one step. | read | D5 A: rated-head target accepted; reading labelled reconstructed |
| `runtime/fluid/ColumnPower.java:53-55`, `ColumnOperation.java:1507` | physics decision | With no flow estimate, each of several parallel pumps gets rated flow × share instead of about 1/n of the loop. | read | D6 A: 1/n of the loop |
| `runtime/fluid/DesalterCut.java:105-108`; `Placement.pipeRelief` | physics decision / rule (numerical guard) | Desalter PSV is a closed branch that never lifts; `Math.nextDown(relief)` clamps a set point instead of refusing it. A removed PSV leaves its pipe joint, so the line opens into the old relief pipe. | read | D7 A: PSV branch kept; clamp becomes a queued refusal (pipe joint: equipment thread) |
| `runtime/fluid/PhysicalRegistry.java:203-212,238-243` | rule (old-world compat) | A load-time revision bump for worlds saved before `5d2ee3e3a`; the owner ruled unreleased worlds get no compat (2026-11-24). `DesalterReliefRestoreTest` exists only for it. | read | D8 A: repair and `DesalterReliefRestoreTest` deleted |
| `client/gui/tutorial/GuideScreen.java:138` | behaviour change | A tour's "Show me" no longer completes the guide's opening step (`itemLookup` set in `showing`, `eb229be38`). | read | D9 A: done `828a77a56` (`GuideOpeningTest`) |
| `runtime/control/ControlPublication.java` `displaySettings` | isolated patch | An air cooler not in outlet-temperature mode shows an invented 313.15 K target. | read | D10 A: no target until an input is chosen |
| `runtime/control/PlantStreamDetails.java` | physics decision | Stream mass flow over a reversing interval is gross forward plus reverse transport, above the net flow a meter reads. | read | D11 A: net magnitude |
| `runtime/control/PlantKinds.java` `physicalPorts` | defect (candidate) | Port direction from the id string (`in`, `side/*`, `bottom/1` are IN, the rest OUT): a side nozzle used as an outlet draws as an inlet. | read | D12 A: from the nozzle's role |
| `network/ControlNetwork.java` `WallOpen.key`, `world/inventory/ControlPanelMenu.java:297` | behaviour change / dead wire field | A right-click on a linked wall's instrument or tile no longer picks it; `key` is always empty. Also unread: `wallLinks[].revision`, `pickStream.massFraction`, `pickStream.tick`. | read | D13 A (owner): accepted; `WallOpen.key` dropped with `icheme-39` |
| `runtime/control/ControlService.java` `pairGeneratedScreen`; `ControlFacts.withStreamDefaults` | isolated patch / derived value as fact | Test-world pairing retry in the runtime; a generated default name saved as a fact. | read | D14 A: `YardKit` links directly; `defaultName` recomputed, not saved |
| `FluidFacts.java:334` (rack lanes 16, 17, widths 5-6, `GRID`) | rule breach (saves) | Appended fact values with no corpus image (pipe-rack work, the equipment thread's area). | read | routed to the parent |
| `runtime/control/WallFacts.java` `source` | rule breach (saves) | Appended fact field with no corpus image. | read | done `9cd51d48e` |
| `network/ControlNetwork.WallEdit`, `ControlService.WallSet`/`wallRefusal`, `WallPainter.paint` and its layouts, `WallViews` readouts, `WallSheets`, control-bench `wall:paint` | dead code | Since `6f22ea80d` a wall mirrors its terminal: `control_wall` has no handler or sender and `linkedView` publishes default settings, so the wall's own layouts, callouts and readouts are reached only by tools and tests. | read | done `85ffc7cb4` |
| `en_us.json` | dead keys | 37 `gui.icheme.control.wall.*` keys of the removed Wall page (Codex still reworded them), `control.program.control`, `message.icheme.sensor.blocked`, `flowsheet.door.amount`. | read (grep) | done |
| `testworld/CrudeUnitPlant.java:113` | test-only code in `src/main` | `rig(level, base, options)` lost its shipped caller in `7cc7a7f26`; GameTests built an unpainted plant the world no longer builds. | read | done `5d2fe5901` (one entry again) |
| `SheetPainter.java:61`, `DeviceColumn.java:86`, `GuideItemsPage.java:184`, `ScaledCanvas` constructor, `TrendPlot.Area.of`, `PlantBuilder` import | dead code | No caller. | read | done |
| `GuideItemCatalog`, `IChemEJeiPlugin`, `GuideItemsRender` | duplication | The reference-or-item description choice and the heading map, three copies. | read | done `5d2fe5901` |
| `GuideItemsPage.Viewport` | duplication | Copied `ScrollView`'s thumb law. | read | done `5d2fe5901` |
| `ControlService:904`, `FlowsheetPainter:117`, `FluidNetwork.ValveData`, `DcsView.Tab`, `NetworkProtocol` (no `icheme-34` line), `FORMATS.md` (`control_wall` listed) | stale doc | Orphaned or wrong javadocs and rows. | read | done |
| `DataPorts:165`, `DcsDisplay:17`, `WallFacts:104`, `DeviceTourTest` sample, `RegistryFirstGameTests.placeRackCorner` javadoc | history comment / nit | "existing positions are preserved", "walls created before", a "legacy" sample, a helper under another's javadoc. | read | done |
| `ColumnOperation.pumpDensities` (1481-1494) | defect (candidate, low) | "Organic" suction density does not exclude free water, unlike `pumparoundCompositions`. Fixing it moves the head readings. | read | held for D5 |
| `PlantStreamDetails.sample` | nit | With flow NaN and a pressure reading the sample says AVAILABLE without a mass flow ("—", no status line). | read | open |
| `ControlFlowsheetPage` `answer`/`streamEdits` | defect (candidate) | The optimistic stream edit is dropped at its answer, possibly before the plant carries it: a flicker back. | candidate | open |
| `WallPainter.java:420` | defect (candidate) | The mirror highlights a picked tile but not a picked stream. | candidate | open |
| `ControlFlowsheetPage.drawTrend` | nit (allocation) | Decodes the trend and builds the layout every frame. | read | open |
| `FeedMixture.java:21,37` | defect (candidate) | Amounts read by canonical id only; an alias-keyed amount is hidden and kept beside the canonical one. | candidate | open |
| `ProcessSimulatorScreen.java:323` | defect (candidate) | The host may stay open after the tour hands off to the guide. | candidate | open |
| `ProcessOverviewData.java:82,220,266,272` | isolated patch | Four pump-only cases; line 266 picks suction by list position. | read | open |
| `StreamDoors.java:277`, `fluid.invalid_solid` | defect (text) | Asks for a "relative mass share" where the simulator takes kg/s. Changes player text: for the owner with D3. | read | open |
| `SheetLayout.java` (15 `physicalPorts` branches) | duplication | DCS-only routing, hit testing and colours as flags in the simulator's layout. | read | open (design) |
| `InstrumentHosts` `loaded`/`unloaded` | nit (side safety) | Common code calls the client-only `DataControlRenderer`, guarded by `isClientSide()` only. | read | parent: through the client proxy |
| `HelpTour.java:181-184` | nit | "Show me" does nothing for a tour with a reference page and no current screen. | read | open |
| wire `icheme-35` | nit | `REGULATE_HEAD` (`b3fbdf389`) and the meaning of `control_wall_link`'s UUID (`61d7f50c1`) changed with no bump; covered by later bumps in the same unreleased batch. | read | no action |
| `fluidGameTest/ColumnTestWorldReviewWorld` | review tool in `src` | A review world run only by name. Moved to `tools/column-soak/` with its run command (parent ruling); `verification.md` row updated. | read | done |
| `font/` (Lato) | none | The TTF, its JSON and licence were added and removed the same day (`9853643fe`, `cab44a3b9`); nothing refers to them. | read | no action |

Proposals checked and not taken: merging `YardStation.streamNames` and
`ControlExamples.streamNames` (different inputs, already sharing `YardKit.lineLabel`); `InstrumentService.valvePipe`
into `ValvePort.pipeCell` (three lines, and the pipe-mounted relief uses the valve's own face);
`ScreenTours.machineReference` as the inverse of `ShaftParts.kind` (a block class in the equipment thread's area);
trimming `ScreenToursTest`'s own-reference check, `DeviceColumnTest`'s one-row tower control, `EquipmentInfoCoverageTest`'s
two link checks and `DcsPipeRouteTest`'s "the simulator line crosses" checks (the last is the fixture's precondition:
without it the DCS assertion passes trivially).

## What the work does

This section folds the batch reviews `COLUMN_PUMP_HEAD`, `DISPLAY_WALL_SOURCE`, `FIELD_GUIDE_ITEMS`, `GUI_BATCH`,
`GUI_TUTORIAL_AUDIT` and `JEI_ITEM_HELP`, removed here; `29fbdd532` is the last commit that holds them. It states the
final state and keeps the measured and owner facts; superseded intermediate states are reduced to one line each.

### Display walls (DCS screens)

- **Pairing (owner's choice: explicit pairing at the DCS).** A wall's saved `source` is optional and names one DCS by
  UUID (`WallFacts.source`, appended; absent on older walls, which keep their saved settings). Right-clicking a wall
  without a reachable source opens its source picker; a connected wall opens its DCS on a plain right-click;
  sneak-right-click opens the picker to change or clear the source. The picker lists reachable terminals and can clear
  a source whose cable is disconnected. A different terminal on the same bus never takes over; a cable split keeps the
  player's selection. Protocol `icheme-34` added `control_wall_link` and `control_dcs_viewport`. Temporary viewport
  state belongs to the server session.
- **What a paired wall shows.** It mirrors the linked terminal's current view (Flowsheet, Tags or Trends) with the
  terminal's display units, selection and viewport, fitted to the wall's aspect. The Displays tab and equipment
  editing stay at the terminal. An unpaired wall draws a status notice and skips its framebuffer.
- **Size and blocks.** A wall forms from 2–16 columns by 1–10 rows of connected, coplanar panels with one facing.
  Extending a wall keeps its record and selected DCS. Each panel fills its block; the picture sits one logical pixel
  ahead of the glass. One rear service panel marks the origin block and the data socket (lower right seen from
  behind); the other rear faces use the cabinet finish. Panel facing, wall record and socket positions keep their
  meaning.
- **Framebuffer.** Content is laid out at 128 logical pixels per panel; physical density falls to stay within the
  original 655,360-pixel budget (16×10 uses 1024×640, 64 physical pixels per panel). The scaled canvas keeps one-pixel
  pipes and chart strokes, converts clips the same way and keeps the hit list in logical coordinates. Sprite
  compositing preserves the opacity under each mark, so the wall backing does not show through equipment symbols.
- **Text.** The framebuffer and the foreground use Minecraft's selected font (an 11 px Lato Semibold face was tried
  and removed the same day). Tags, Trends and the mirrored Flowsheet's labels are captured at repaint and drawn on a
  wall-only text pass at game resolution over the cached texture: nearest sampling where an atlas texel covers at
  least one screen pixel, otherwise area-weighted coverage over the projected footprint (at most six font texels per
  axis, clipped to the glyph's atlas bounds). A label that meets an active clip edge draws into the framebuffer so the
  scissor clips it. Minecraft's own text pass remains the path under an Iris shader pack or when the wall shader does
  not load. The wall rebuilds its picture and layout when the language, Force Unicode Font or Japanese Glyph Variants
  changes. Mirrored Flowsheet labels grow by up to 25 % toward the native font size inside their fixed shapes. Trend
  traces are continuous between finite adjacent samples, with gaps at missing readings. The unpaired notice draws its
  backing on the face and its glyphs 0.5 logical pixels in front (the old +0.01 Z backing covered the glyphs).
- **Repaint pacing.** The target canvas forwards draw batches to the GUI canvas and flushes pending draws before a
  scissor change. The routed sheet and instrument positions are reused for an equal schematic. Glyph vertices are
  cached per font atlas and reused each visible frame. At most one wall repaints per frame: the one in the crosshair,
  else the nearest visible one, using the previous frame's visibility; the others show their last texture.
- **Measured (2026-12-05, live client, 7×4 crude-unit wall at (-3, -56, -49) in a copy of the 4 December test world,
  1920×1080, RTX 4070 Ti, VSync off, 15 s windows after 3 s warm-up, only the main wall paired; whole-client frame
  intervals, before the filtered text pass):**

  | View | Force Unicode Font | Median ms | p95 ms | p99 ms | Longest ms |
  | --- | --- | ---: | ---: | ---: | ---: |
  | Unpaired | Off | 1.31 | 1.85 | 2.83 | 12.26 |
  | Tags | Off | 1.52 | 2.23 | 2.95 | 6.07 |
  | Trends | Off | 1.31 | 1.85 | 2.59 | 7.56 |
  | Trends | On | 1.32 | 1.72 | 2.52 | 11.35 |
  | Tags | On | 1.48 | 2.05 | 2.74 | 14.47 |
  | Tags after returning to Off | Off | 1.54 | 2.45 | 3.17 | 6.73 |

  With Force Unicode Font on, Tags lost thin strokes at about 4.5 blocks (one Unifont texel covered about 0.59 screen
  pixels) and became readable at about 2 blocks; the filtered pass answers this. Offline, across nine subpixel offsets,
  the filtered English Unicode Tags fixture cut completely dropped samples (at least 12.5 % reference coverage) from
  16,572 to 5,715; standard bitmap text stayed pixel-identical. Live readability and frame times with the filtered pass
  are unmeasured, as are several walls updating together and a full eight-trace chart. At 7×4 a software replay
  grouped 8,112 fill operations into 298 batched runs.
- **Server side.** A linked wall asks for a full terminal snapshot each control cadence even when the console is
  closed; `ControlPublication` cuts it to the selected tab after building it. If a trace ever shows a tick spike there,
  build the active tab directly and reuse the serialized plant diagram until topology or placement changes.

### DCS flowsheet

- **Connections from the built plant.** Each of a desalter's four nozzle lines has its own compiled boundary node, may
  lie in another island, and maps to crude, wash water, oil and brine on one tile. Retained fittings resolve pipe faces
  through the registered physical joins, rack transitions included; standalone drums use the compiled face's phase
  port. Installed nozzle inventories decide which ports exist: floating-roof tank bottom and overflow anchors, drum
  side nozzles, blanketing inlet and pressure-relief outlet anchors apart from the process-vapour nozzle, both cooling
  towers' hot-water inlet and cold-water outlet, heater fuel, still condenser water and vapour, gas-turbine recovery
  lines, ejector suction, motive and discharge. A burner's virtual sink is hidden. Inline pumps use the pump symbol;
  inline filters and ejectors use their compiled passages' terminals. A diverter contributes its inlet and selected
  outlet. At a junction with several inlets and outlets, the mixer and splitter keep the pipe directions; a run is
  assigned to a splitter's inlet even when all direction hints point away from it (HX-0016's three legs). External
  runs between distinct exposed ports on one column or fired heater are kept (the CDU preheat line between the first
  two pumparound coolers had been dropped as internal). Both furnace designs show all four coil ports and the
  convection-to-radiant crossover.
- **Routes and labels.** Automatic routes avoid the column frame and symbols in the way, also for runs that start or
  end at a boundary; inset nozzles keep straight leads. Automatic junctions follow their neighbours' schematic
  positions (the middle row when arranged); explicit positions stay authoritative. Adjacent boundary labels are spaced
  into rows. Empty and whitespace-only labels and tags draw no background (they had left dark strokes, 18 pixels above
  the splitter in the comparison).
- **Live arrows and flow.** Each external arrow follows the signed flow on the stream's representative pipe over the
  last accepted interval; zero and unavailable flow hide it; the column's internal pipes have none. Signs travel apart
  from the layout so a reversal reuses positions and routes. Standalone pipe flowmeters show the magnitude on Tags,
  Trends, bubbles and walls (FT-0001 read −159.42 kg/s because its sense followed topology endpoint order; it now shows
  159.42 kg/s); valve-integral and equipment-port channels keep their signed display; controllers and alarms get the
  raw reading.
- **Stream editing (protocol `icheme-36`, `icheme-37`).** Open boundary boxes, stream labels and pipe segments are
  picked with the simulator's hit tests. Dragging a boundary box sets its diagram position; dragging a segment makes a
  visual route with the ports held. Double-click opens the inline name field; named streams appear in Find. Name and
  route are independent edits saved per console by the physical stream key (`streamStyles`, at most 512, routes of at
  most 64 points), following reversals; a blank name restores the default. Undo, Redo and Reset route (Ctrl+Z,
  Ctrl+Y) step through the console session's edits; the server compares the stored route before applying a history
  action, and a changed route invalidates that stream's history but keeps its name edit.
- **Port hovers and stream details.** Hovering a port shows its name and connected stream (or Unconnected), through the
  simulator's port hit test and tooltip formatter. A selected stream shows mass and molar flow, temperature, pressure
  and mole composition in the wide console's side panel, or under Details on the compact console; readings describe
  the last accepted interval at the representative pipe; a confirmed zero and an unavailable reading differ; a new
  selection may wait for the next publication.
- **Trend scales.** The vertical scale carries the reading's tag, colour and display unit: the selected reading's, else
  the first with a signal. Each reading keeps its own range; a flat reading has one labelled level; alarm readings use
  their state labels. Hovering either chart shows the nearest trace's sample at the cursor time; the crosshair and the
  Trends table use the same sample; gaps stay unavailable.
- **Generated station layout.** The main station groups the charge pump and preheat above the desalter and wash
  branch, with the bottoms exchanger and the two charge heaters near the column feed; overhead equipment and
  pumparound loops stay inside the column frame. Fresh worlds seed stream names (Crude feed, Naphtha, Kerosene, Diesel,
  Gas oil, Residue, condenser water supply and return), the Residue default also on the standalone valve's visible end.
  The owner confirmed fresh generation is enough.

### Process simulator

- **Feed.** The fluid editor takes relative mole or mass amounts as one mixture and keeps the carrier flow and
  conditions through composition edits. The Solids tab adds, edits and removes particle grades by catalog material,
  diameter (µm) and mass flow (kg/s), units the sheet already saved.
- **Water cooling towers.** The Heat palette offers induced-draft (25 °C target, one 10 m cell, 2 m fill) and
  natural-draft (60 m diameter, passive draft) tiles with geometry on their doors; older generic tower symbols stay
  drawings. The unit reuses the placed tower's spray exchange and target-speed selection; per-component atmospheric
  exchange goes into the cooled stream and the sheet's mass and enthalpy balances, with nitrogen and oxygen when the
  package holds them. Steady throughflow at atmospheric pressure; the placed tower's basin inventory stays outside the
  sheet.
- **Placed towers.** Target temperature (cooled water leaving the fill) is the induced tower's only editable process
  setting; new towers start at 25 °C; applying a target on an older tower starts regulation; loading keeps the saved
  fan setting. Natural draft has no process controls. Both show measured cooling duty.
- **Furnaces.** New furnaces expose two reversible connection pairs, one per coil; a stream between the coils runs them
  in series, routed around the furnace; both use the temperature calculations, their own pressure drops and one shared
  firing limit; the summary shows the combined duty, the diagram each coil's. Selectable fixed-duty modes are gone
  from the furnace, cooler, exchanger, kettle, drum and storage tank; exchangers and kettles keep area; column duties
  stay process specifications; saved fixed duties stay active and read-only until another setting is chosen.
- **Bundled examples.** The CDU and Small crude unit route convection outlet to radiant inlet at H-101 and H-102,
  keeping feed and product IDs, final targets, firing limits and coil pressure drops. Convection targets (design
  estimates): CDU 260 °C (charge) and 100 °C (startup heater); Small crude unit 275 °C (charge) and 140 °C (boiler
  feedwater). The single-passage sheets stay as test baselines for the numeric references. The spawn simulator and the
  CDU exporter use the split sheet; the spawn simulator keeps the sizing facts and warm-starts one run from the
  physical sizing result, storing steady results when they fit. Numeric results of the split wiring and a fresh-world
  build are unverified.

### Equipment screens

- One Control door per equipment; its controller offers a simple loop and a program. An unconfigured air-cooler
  controller uses its outlet temperature in kelvin; a chosen input sets the set point's unit.
- The pump Overview has one composition card for suction and one for discharge, from accepted transport and each
  flange's pressure; awaiting a first sample and a sampled zero flow differ.
- A valve's Overview names the input of its hosted controller (a drum level sensor included); the direct pressure and
  flow choices remain. After a cable change the server skips stale replay for valve menus and the client waits for
  current connection data.
- The owner deferred the Fluid Generator crash investigation (no matching stack trace in the logs).

### Test world

- **Column pump head.** Startup lays a data cable from each reflux and pumparound motor to its own casing, waits for the
  network to pair them, and starts the motors in Head mode at the pump's rated head; charge and wash drives keep
  discharge-pressure control. Head control sets speed from the pump curve at the modelled flow (reflux: the previous
  cycle's return plus product; pumparounds: the circulation estimate shared with the cooler; mass to volume by accepted
  organic liquid density; rated flow scaled by column load when no estimate). At zero flow rated head comes at about
  91 % of rated speed. The column still books the rated shaft load by cycle share; fluid and column solver code is
  unchanged; the model has no independent suction or discharge readings for these internal loops.

  | Pump | Rated head | Rated flow | Rated speed | Startup rpm | Loaded rpm | Shaft load | Flow at last correction | Head before → after |
  | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
  | Reflux | 34.02 m | 339.3 m³/h | 1,500 | 1,364 | 1,479 | 39.4 kW | 306.5 m³/h | 34.248 → 34.023 m |
  | Pumparound 1 | 14.10 m | 763.4 m³/h | 1,000 | 909 | 957 | 34.8 kW | 520.0 m³/h | 12.584 → 14.097 m |
  | Pumparound 2 | 16.22 m | 1,039.1 m³/h | 900 | 818 | 865 | 53.6 kW | 741.8 m³/h | 14.342 → 16.225 m |
  | Pumparound 3 | 13.79 m | 530.1 m³/h | 1,200 | 1,091 | 1,171 | 24.1 kW | 439.7 m³/h | 11.731 → 13.787 m |

  Fresh world on `b3fbdf389` (2026-12-05): startup completed at online tick 5,896; the checkpoint at tick 6,881 had all
  four drives in `REGULATE_HEAD` on their casings' shaft trains and DATA circuits. The after-correction head is
  reconstructed from the saved rpm and the pump curve.
- **Display pairing.** The generator pairs the main wall and the eight example walls with their DCS once the cable is
  reachable, retrying at the control publication cadence while the network settles; a player's choice wins. A sign
  beside the main DCS explains pairing from Displays. A read-only check of the latest save confirmed the cable path of
  all nine. The English texts, guide and sign call the assembly a display screen.
- **Generation audit.** The physical plant and startup still use the generator's own sizing case; heaters already had
  convection-to-radiant crossover pipes. The preset places neither water cooling tower nor a PSV or blanketing demo.
  The 4 December lag report: the log shows two server overruns at natural-draft tower placement (22,947 and 41,371
  blocks built); the save had nine walls and no source on any, so no linked-wall hitch was captured.

### Desalter relief

A fitted and piped desalter PSV compiles as a separate closed relief branch on its nozzle with the valve's pressure
setting; the DCS anchors it at the PSV port. The vessel's prescribed pressure stays below the threshold, so the branch
passes nothing. The four process nozzle identities and the saved accounts are unchanged. The load-time repair for
checkpoints saved before the relief branch (`5d2ee3e3a`) was removed by D8 (unreleased: no old-world compatibility).

### Field Guide, JEI and help tours

- **Items tab (owner's choice: layout B).** A searchable list and the description side by side on wide panels, in
  sequence on compact ones; Back keeps search, category and position. Items come from the item registry with their
  names and icons, grouped by category; descriptions use the same keys as JEI; reference entries are marked; known
  links open an equipment page or a lesson. Opening a description leaves tutorial progress alone.
- **JEI.** The optional plugin registers an Information page for every IChemE item in the registry. The Field Guide key
  (H by default) over an IChemE item in JEI opens its guide page or related steps, else the guide's entry, and returns
  to the invoking screen; it uses the pinned JEI public API (ingredient lists, bookmarks, recipe slots, catalysts). The
  audit counted 43 equipment reference IDs and 54 ordinary IDs.
- **Help tours.** Of 14 screen classes, 13 have a `?` marker and the film player is itself a tutorial; transient
  dialogs belong to their host. The manifest holds 74 tours, 357 stops and 47 authored destinations. The last stop
  offers Show me when the tour has a guide step, equipment reference or film; closing the lesson returns to the
  launching screen (the simulator keeps its run, the constructor its draft). A tour has at most seven stops: the Pipe
  tour's eighth stop crashed the constructor's opening on 6 December and was folded into the colour stop.

### What Codex verified, and what it left unverified

Codex ran focused test classes for each change (no lane) and software renders in both themes at 464×254 and 320×240
(walls at 7×4, 8×5, 16×10 and 2×1; five languages for the wall text). It checked one live client (the 7×4 wall's
fonts and frame times above, the symbol opacity on a copied world) and one fresh test world (the pump heads above).
Left unverified by Codex: steady convergence and numbers of the split furnace sheets; a fresh-world build with the
split spawn sheet and the new DCS defaults; live readability and frame times of the filtered wall text; several walls
updating together; live OpenGL rendering of the larger walls; the Field Guide Items tab, JEI shortcut and tour links in
a client; the Fluid Generator crash (deferred by the owner).

## Decisions carried out

Owner and parent answers of 2026-12-06 (D1 to D14 as sent; W-A to W-F from the display-wall client review). "Moved"
gives each moved reference with its old and new value and bound.

- **D1 A.** The five numeric classes read the bundled split sheets; `flowsheet-baselines/` is deleted. Moved
  references, and the fired-heater fix the capture found (owner choice A), are in "D1: the split sheets in the numeric
  tests" below.
- **D2 A.** A fired heater's radiant coil may run alone; with its coils apart `radiant_in` is a required port again,
  so a convection-only heater is refused with `unit.free_inlet` on `radiant_in` (`FlowsheetUnitsTest`
  `aHeatersRadiantCoilRunsAlone`, `aHeatersConvectionCoilAloneIsRefusedOnItsRadiantInlet`; `PassageEndsTest`
  `theRadiantCoilCanSupplyTheOnlyProcessPassage` replaces the test that allowed either coil).
- **D3 A.** The fixed-duty modes of the cooler, exchanger, kettle, vessel and fired heater are gone, with their door rows
  and the hidden legacy cooling-tower tile. A saved duty mode is a player fact: it is refused with `unit.setting` on its
  key, never mapped (`aSavedDutyModeIsRefusedOnItsSetting`); the saved numbers stay in the file, unread. The heater's
  series form stays as an internal sizing form for the test world's sizing sheet and the fallback sheet; the door
  offers no series-or-apart choice (parent, A). Tests rewritten off the duty modes, each with its assertion kept:
  `FlowsheetColumnTest` (a furnace at its firing limit), `SheetSizingTest` (heater at 800 K under a 3e7 W limit; kettle
  shell outlet 390 K), `FlowsheetUnitsTest` (nitrogen side 118 K; recycle shell outlet 340 K).
- **D4 approved, recorded.** The sheet's cooling tower: (1) no basin surface exchange, about 2.5 kW for a 10 m cell and
  70 kW for the 60 m natural tower at a 5 K basin-to-air difference, against tens of MW of fill duty; (2) the outlet at
  1 atm, where a real basin outlet carries about 10 kPa of water head, taken by the pump downstream; (3) air at 25 °C and
  50 % RH (wet bulb 18.0 °C); a 35 °C, 40 % day (wet bulb 24.6 °C) would raise the approach about 6.6 K, a 10 °C, 70 %
  day lower it about 11 K; (4) air's N2 and O2 dissolve into the retained water, at saturation about 22 mg/kg at 25 °C
  (candidate magnitude), a mass fraction of 2e-5. `cooling_tower.balance` stays a hard failure (a component balance
  that cannot close is not a numerical trial).
- **D5 A.** Head mode keeps the rated-head target; a held casing's head is labelled in code as reconstructed from the
  same curve, not measured; no player view shows it. The test-world reflux pump: rated 34.02 m at 339.3 m³/h, 1,500 rpm,
  η 0.799; reconstructed 34.03 m at 306.5 m³/h and 1,479 rpm; a 10 % flow error moves the reconstruction about 1.1 m
  (3.3 %). `pumpDensities` now leaves free water out of a loop's organic density through the same `organicLiquid` as
  `pumparoundCompositions`: no test number moves; in play a pump with 5 vol% free water reads about 1.5 % more volume
  flow. Shaft power on the pumped liquid (parent): a held casing books its law evaluated on the loop's organic
  liquid (`InlineMovers.ratedShaftPower(mover, density)`; centrifugal and set-flow pumps exactly rated × ρ/1000; no
  density yet: the 1000 kg/m³ design liquid). The reflux pump at share 1: 39.35 kW on water → 27.5 kW at 700 kg/m³,
  29.5 kW at 750 kg/m³ (the code takes the overhead liquid's density at the drum). No existing test value moves (the
  `ColumnRunTest` rigs carry no density); `aHeldPumpBooksItsRatedShaftPowerOnTheLiquidItPumps`: 7.00 → 5.25 kW at
  750 kg/m³.
- **D6 A.** n parallel casings on one loop each take loop/n of its modelled circulation, summing to the loop
  (`ColumnRunTest.parallelPumpsOnALoopEachTakeAnEqualShareOfItsFlow`; it was NaN, so each booked rated flow × share). A
  restored column with no loop estimate yet books rated flow × share on each casing until its first inspection (parent:
  accepted).
- **D7 B (parent).** The closed PSV branch stays. A desalter pressure set at or above the fitted relief is refused, the
  spec's set acting, with the status notice `SET PRESSURE REFUSED`: a controller plan at the cycle's read, a page edit
  at submit and at the queue drain as before, and a stored set (one refusal path, `FluidDeviceSpec.setRefused`). At the
  source, a rebuild (`StructureRegistration.refresh`) never stores a set at or above the relief it keeps: it keeps the
  former operating pressure instead (a valve fitted on the default 1.2 MPa sits at 1.32 MPa, and a design may ask up to
  10.1 MPa). The silent clamp in `DesalterCut.boundaries()` is gone. No mint either way: the relief pipe's flow
  directions are both forbidden (`PhysicalFluidTopology`), so the closed branch passes nothing at any boundary
  pressure. A refused stored set takes nothing (no set acts). Tests: `DesalterControlsTest`
  `aRebuiltDesalterNeverStoresASetAtOrAboveTheSafetyValveItKeeps`, `aStoredSetAtOrAboveTheSafetyValvesSetIsRefusedAndTheOutletPassesNothing`. Moved: `DesalterControlsTest`
  `aControlLoopsPlansMoveTheDesaltersSetsAndItsSpecStays` line 165, `Math.nextDown(1.2e6)` → 1.0e6, exact.
- **D8 A.** The load-time relief repair in `PhysicalRegistry` and `DesalterReliefRestoreTest` are deleted.
- **D9 A.** A tour's "Show me" completes the guide's opening step; an item lookup does not (`GuideOpeningTest`).
- **D10 A.** An air cooler out of outlet-temperature mode no longer shows an invented 313.15 K target: its controller
  shows its own saved settings, as any controller with no input does (`HostedPanelTest`).
- **D11 A.** A stream's mass and molar flow over an interval are the net transport, as a meter reads; a balanced
  reversing interval reads no flow. Moved: `PlantStreamDetailsTest` reversal 0.040 → 0.020 kg/s and 2.5 → 0.5 mol/s,
  exact. Composition still comes from the gross transport. The physical pipe's own page (`PipePresentation`, `DeviceMeters`; one helper, `PipeTransfer.netMassKg`/`netMoles`) and the
  in-line units' Overview stream (`ProcessOverviewData.throughFlow`) show the same net flows (parent), so the pages agree;
  composition stays gross on all. Moved: the Connections table's rate is net; a junction's flow is the sum of its net
  outflows; `ProcessOverviewDataTest` diverting pipe 3 → 1 kg/s and 30 → 10 mol/s, exact. The throughput hint says so.
- **D12 A.** A built vessel's nozzle direction comes from its role (`EquipmentShape.Role.inlet`); a side or bottom
  nozzle takes the direction of the stream drawn on it, then the flow when the sheet was built; an unconnected one
  follows its role's phase rule. Moved directions: an unconnected tank `bottom/1` IN → OUT (as `bottom/2`); gas turbine
  `fuel` OUT → IN, its steam coil OUT. Positions do not move (`PlantKindsTest`, three tests). Accepted by the parent.
- **D13 A (owner).** No picking on a wall. Wire `icheme-39` drops `control_wall_open`'s key, each `wallLinks` row's
  `revision`, a picked stream's `tick` and `massFraction`, and `control_wall_display`'s online tick.
- **D14 A.** `YardKit.pairWall` links each generated wall to its station at build; the runtime's pairing retry
  (`pairGeneratedScreen`, `generatedScreenLinks`) is gone. A yard wall whose bus never connects shows "no link" where it
  showed "not linked". The yard saves its stream names as each stream's player `name` at build, and the saved `defaultName` field (appended in this unreleased batch) is gone; Reset returns to the device label (parent, B). `control-7-streams.snbt` replaced by an image without it.
- **`InstrumentHosts`.** Common code no longer names `DataControlRenderer`: a `socketsChanged` hook, set in
  `IChemEClient`'s client setup. `AlarmBeaconBlockEntity`, `ControlPanelBlockEntity` and
  `DisplayPanelBlock` use the same pattern: one `ClientHooks` holder in common code, `client/ClientHookCalls` installed
  in `IChemEClient`'s client setup, named in `client-rendering.md`. Open, for a follow-up batch (parent): common-code
  classes that still call client classes behind `isClientSide()`: `CreativeMotorBlockEntity` (4 calls),
  `DisplayPanelBlockEntity` (6), `PollutionMonitorBlockEntity` (3), `EquipmentShellBlockEntity` (about 10),
  `FluidDeviceBlockEntity` (about 7), `FluidDeviceBlock` (3), `FieldGuideItem` (1), `EquipmentInfoItem` (1). The
  client-bound packet lambdas in `network/*` are NeoForge's pattern and stay.
- **B5 A.** `CoolingTower.induced` starts in target mode (298.15 K) and the record refuses an induced tower in any other
  mode; the forcings at registration, in the sheet unit and in `FluidNetwork.towerTarget` are gone, with the manual
  fan arms of `TowerExchange`, `TankDisplay` and the Overview. Game paths unchanged: registration already set the
  same target. Tests that used a default `induced()` tower now hold 298.15 K instead of full manual speed; no pinned
  numbers moved. `CoolingTowerRuntimeTest` `aPumpedVolatileHydrocarbon…` accepts any status but `NO_SPRAY`
  (it may report `TARGET_LIMIT`).
- **W-A A.** `wall_text` is an effects shader: `FxShaderProgram.WALL_TEXT` (switch `wall_text_shader`), honouring
  FxMode, with an `FxGuard` breaker; off or broken, the wall's labels use Minecraft's text shader. Fixes
  `FxShaderProgramTest` on HEAD.
- **W-B (owner: keep unless a better way).** `GuiScaleMixin` serves the window's GUI scale on every screen: with Force
  Unicode Font on, vanilla rounds an odd scale up to even (Auto 3 → 4 at 1280 by 720; `5a19bbf3f`). No IChemE-only
  route reaches vanilla screens or Video Settings, so it stays, now `require = 0`. Proposed sentence for gui-creation
  rule 9, after "…fails on a `setGuiScale` call.": "One exception, outside the screens: `mixin/GuiScaleMixin` stops
  Force Unicode Font from rounding an odd GUI scale up to even in `Window.calculateScale` (Auto 4 instead of 3 at 1280
  by 720), so the font choice leaves the player's scale alone on every screen and in Video Settings. It sets no scale
  and is not required (`require = 0`). Add no other GUI-scale mixin or override."
- **W-C A (owner).** `DisplayWallRenderer.DETAIL_REACH` = √(trace offset / `CELL` × near 0.05 × 2^24) = 40.48 blocks:
  beyond it a wall's labels and traces are not drawn (1 to 2 px tall there). Open, by calculation only: the face over
  the glass may z-fight beyond about 81 m and the status words beyond about 57 m, inside the 96 m draw range.
- **W-D.** `DisplayPanelBlock`'s unused `RIGHT`/`UP` properties are gone (a quarter of the block states). A raw
  `setBlock` now places panels through `Block.updateFromNeighbourShapes`, as `/setblock` does (`YardKit`, the
  GameTest helper); player placement is unchanged.
- **Tutorial text (tests failing at the Codex tip).** 50 lines rewritten within `TutorialTextTest`'s limits, key set
  unchanged: 5 guide steps, 41 tour stops (31 by joining two sentences, no fact lost) and 4 item lines. Facts that left
  three guide steps, and where they stay: `guide.building.lines` drops "the Piping Multitool marks pipe connections";
  `guide.control.console` drops naming a port's connection on hover, Details on a compact screen, dragging an end box
  or segment, double-click to rename and the Route group's undo and automatic routing (tile dragging and picking stay in
  the `control.console` tour); `guide.control.wall` drops sneak-right-click to change the source and the button name
  "Use this DCS" (both in tour stops `control.wall.1` and `control.wall.3`).
- **W-E, W-F A.** Kept: the client strips flow directions to keep the picture serial; the kit-wide blend.

## Governance changes (review only, nothing reverted)

Commit `4bc4248d6` ("build: separate packaging from test verification", no owner word recorded in its body):

- `build.gradle`: `build` depends only on `assemble` (`setDependsOn([assemble])`); `check` still depends on `slowGates`.
  The slow-gate comment is reworded to match.
- `AGENTS.md` and `rules/measurement.md`: `build` leaves the list of commands that are the final lane's alone;
  "`build` and `assemble` package the mod independently of tests".
- `tools/agent-guard`: `build` leaves `WHOLE_ONLY`; `guard.test.js` now blocks `build check` and `build test` and allows
  `build --offline` and `build test --tests <class>`; the README gains one line.
- `README.md` (root): `./gradlew build` packages only; humans run `./gradlew test` and `./gradlew check`.
- `code-guide/verification.md`: one sentence on `build` and `assemble`.

Consistency notes:

- G1. The texts agree with each other and with the code: `.github/` has no workflow, `lane.sh` never calls `build`, and
  no project skill says `build` runs tests.
- G2. The root `README.md` tells a human to run `./gradlew check`, which `tools/agent-guard` blocks for agents. That is
  right for a human reader, but nothing in the README says the agents' rule differs.
- G3. The new `verification.md` sentence stands under the heading "Laws and constants", above the task table, where it
  reads as a law; it belongs with the task table's introduction.
- G4. `tools/agent-guard/README.md`: the added line joins the paragraph above it (no blank line), so it renders as one
  paragraph.
- G5. The change removes the last command that ran the whole suite as a side effect. With it, the only whole-suite
  paths are `check` and the final lane, both already the lane's alone: the change makes `build` safe for agents to
  run, which is what the guard now allows.

## Tests pruned, moved and renamed

Removed (each guarded no behaviour, or its behaviour left with an owner decision):

| Test | Commit | Reason |
|---|---|---|
| `HelpCoverageTest#authoredHelpDestinationsResolve` | `e9366d953` | Its loop repeats `GuideCoverageTest#everyFilmAndCardResolves`; its four asserts copy `tours.json`. |
| `ProgramPanelColumnTest`, two label asserts | `e9366d953` | They copy `en_us.json`; the key-order asserts stay. |
| `WallPainterTest`: five methods (`everyItemStaysInsideTheWallAtEachSize`, `theHitListFindsEachTileBubbleAndReadout`, `aCalloutStandsBesideItsBubbleAndNeverCoversAnother`, `aReadoutWithNoSpanDrawsNoBar`, `aFramedPartFromThePlacementShowsInTheSheetsArea`) | `85ffc7cb4` | `WallPainter.paint` and its layouts were dead (a linked wall mirrors its terminal since `6f22ea80d`); removed with the code. |
| `WallViewsTest`: `theReadoutsFollowTheFactsWithTheirBarsAndAlarms`, `theDraftsFactsStandOverTheViews` | `85ffc7cb4` | Their readouts and draft went with the dead chain; the live parts are `theAlarmLineReadsTheAlarmNotAcknowledged` and `theFramedPartComesFromTheViewsFacts`. |
| `WallFactsTest`: `theEditRefusesWhatTheFactsCannotHoldAndAnUnreachedReading`, `theIntentSetsTheWallInOneRevisionAndKeepsItsShape`, `theMessageRoundTripsAndRefusesALongList` | `85ffc7cb4` | `WallEdit`, `WallSet` and the wall intent had no sender; the saved fields stay, read by `aTrendEditOrAMoveKeepsTheWall`. |
| `DisplayWallTexturesTest`: `otherMirroredPagesStillUseTheForeground`, `repaintPrefersTheFocusedWallAndThenTheNearestWall` | `adee526c4` | Each restated the code it called. |
| `DesalterReliefRestoreTest` (class) | `d2f0b216a` | D8: the load-time relief repair it guarded is deleted. |
| `FlowsheetPaletteCoverageTest`: `aLegacyCoolingTowerKeepsItsTypeOutsideThePalette`, `equipmentDoesNotOfferDutyModesButCanLeaveASavedDuty` | `972fdf767` | D3: the hidden tower tile and the fixed-duty modes are gone; a saved duty is refused (`FlowsheetUnitsTest#aSavedDutyModeIsRefusedOnItsSetting`). |

Renamed or restated for a decision (same behaviour or the decided one): `PassageEndsTest` (D2/D3: series heater, radiant coil alone),
`CoolingTowerRuntimeTest` (B5: target mode), `FlowsheetColumnTest` two furnace tests (D3: firing limit for fixed duty),
`FlowsheetUnitsTest#aDrumHeatsToATemperature` (D3), `PlaceFactsTest` (D14), `PlantStreamDetailsTest` and
`ProcessOverviewDataTest` (D11: net flow), `DisplayWallTexturesTest` budget test (W-C), `DataControlRendererTest` to
`CableRenderLightTest` (it tests the cable's light). `ControlYardTest` asserts the sign's line limit (four), not its count.

Moved out of `src`: `ColumnTestWorldReviewWorld` to `tools/column-soak/` (`4b23f9478`), a review world run only by name;
its README holds the run command. `DesalterProbeGameTests` and `YardDumpGameTests` stay (parent ruling).

Added for the decisions: `GuideOpeningTest` (D9), `ColumnRunTest` two (D5, D6), `DesalterControlsTest` three and
`DesalterReliefConnectionTest` one (D7), `FlowsheetUnitsTest` three (D2, D3), `SheetSizingTest#aCoolingTowerIsSizedAtItsTilesGeometry`,
`HostedPanelTest` one (D10), `PlantKindsTest` three (D12), `PlantStreamDetailsTest` one and `PipePresentationTest` one (D11).

## Lane

`SmallUnitRecordingTest.aRerunOfTheSimulatorGivesTheFile`, the entry the parent approved, was already on
`tools/merge-lane/left-out.txt` (22 s, no failure in 11 lanes), so it gains no line. Its by-name run on the final D1 code
passed in 6.4 s (`holdGates --tests`, 2026-12-06). The recording is a tool's output
(`tools/tutorial-recordings/SmallUnit.java`); the test proves the file still matches a rerun.

One `left-out.txt` commit restates three entries under the names that D3 and B5 gave their tests (`972fdf767`). Without this,
the old names left nothing out and the renamed tests ran in the lane:

- `FlowsheetColumnTest.aFurnaceOnADutyClosesColdAsFromAFirstEstimate` becomes `aFurnaceAtItsLimitClosesColdAsFromAFirstEstimate` (236 s);
- `FlowsheetColumnTest.aFurnaceOnAFixedDutyCloses` becomes `aFurnaceAtItsFiringLimitCloses` (55 s);
- `CoolingTowerRuntimeTest.aPumpedLoopKeepsUpWithItsIntervalsInEveryFanMode` becomes `aPumpedLoopKeepsUpWithItsIntervalsAtAColdAndAWarmTarget`.

Ten older entries name methods that no longer exist and were stale before the Codex work started (follow-up):
`ExchangerCouplingTest` three, `ShapeRasterizerTest`, `OperationColumnTest`, `FluidCheckpointFormatTest`,
`CrudeUnitSampleTest$ColumnSizingSampleTest`, `EquipmentServicesTest` two and `AlarmSettingsTest`.

`UnitFilmsTest` stays in the lane (parent ruling). The equipment thread had no candidates. The other Codex-added and
changed tests cost about 25 s in all, none over 4.3 s.

## Tool folders

- `tools/pump-sprites/`: reusable (display panel assets and the wall preview); kept.
- `tools/column-soak/`: gains `ColumnTestWorldReviewWorld` and its run command.
- `tools/heat-gui-renders/`: three sheets follow the merged helpers; the wall layout sheets (`WallSheets`,
  `control-bench wall:paint`) are removed with the dead chain.
- No single-use tool folder of this work remains.

## D1: the split sheets in the numeric tests

The five classes read the bundled sheets again (`SheetFixture.sample()` and `example(stem)`);
`src/test/resources/flowsheet-baselines/` and `SheetFixture.singlePassExample` are deleted. One capture run of the
bundled sheets, run twice, logged every assertion without stopping. The first run covered all five classes: 782,516
assertions held. The second covered `CrudeUnitSampleTest` and `SampleReactionsTest` with the heater reads per coil:
782,647 held to their tolerances (the split coils give the
same heater duty, outlet and column), and these moved:

| Test, reference | Old (coils in series) | New (coils set apart) | Bound | Why |
|---|---|---|---|---|
| `ColumnSizingSampleTest#theMemberLinesTakeTheProbesBores`, sized lines | 31 | 33 | exact | the crossovers `H-101 preheat` and `H-102 preheat` are sheet lines |
| `UnitSizingSampleTest#everyLineStandsSizedInSheetOrder`, sheet lines first | 21 | 23 | exact | the same two lines |
| `LineSizingSampleTest#theSheetsLinesEqualTheProbes`, probe rows | 21 | 23 | exact | `H-102 preheat`: liquid, 0.35 m, liquid speed, green, 0.086 bar/100 m; `H-101 preheat`: two-phase, 0.35 m, two-phase momentum, green, 0.161 bar/100 m |
| `SizeAllSampleTest#p101sPathEndsAtTheDesalter`, P-101's path | H-102 2.40 bar as one step; 3.85 bar lost | H-102 convection 1.34, crossover 0.043, radiant 1.06; 3.89 bar lost | 0.005 bar | the crossover's line drop |
| the same, V-101's path | H-101 0.870 bar as one step; 1.54 bar lost | H-101 convection 0.220, crossover 0.080, radiant 0.832; 1.81 bar lost | 0.005 bar | each coil's law at its own flow and outlet, and the two-phase crossover |
| `SmallCrudeUnitTest#afterSizeAllOnlyTheKnownLampsAreNotGreen`, lines short after Size all | S-6 | S-6, `H-101 preheat` (two-phase under 3 m/s) | exact | the crossover was inside the heater before; no tutorial text names S-6 |

The capture also found a defect in the split heater, fixed under owner choice A (the parent's call, 2026-12-06):

- Expected: an unsized fired heater's coils react in the Auto heater sized on its whole duty. For the sample that is
  75.21 MW, a 12 × 48 m cabin, and 71.5 m³ in each coil.
- What the code did: `FiredHeaterUnit.convection` sized the Auto heater on the convection coil's own heat over a 30 %
  share (`1 − RADIANT_SHARE`). The coil takes 16.8 of 75.2 MW (22 %, with `convection_temperature` at 533 K). The basis
  came out at 56.0 MW, the coil at 47.9 m³ and its residence at 225 s instead of 336 s. Its chloride hydrolysis was 0.819,
  not 0.922, and the heater left 1.9e-6 of the hydrolysable chloride. The series form left under 1e-6; the stored size
  leaves 8.2e-7. The sump finished the rest, and the chlorine closed to 5.5e-11.
- Fix (`556d0915a`, `9bc445e13`): the convection coil's Auto basis is its inlet fired to the radiant set outlet at the
  radiant coil's outlet: this coil's outlet less the unsized radiant coil's typed drop. Through a direct crossover that is
  the heat both coils take. Fired at the convection coil's own outlet, as first ruled, the estimate read 70.84 MW, giving
  61.3 m³ coils. That outlet stands 5.1 bar above the radiant coil's on the sample, and less of the charge flashes there.
  The flash runs only for an unsized heater whose stream carries tags.
  Limit: the estimate is the heater's duty only when the convection coil feeds the radiant coil directly. A convection coil
  on another service gets its own stream fired to the radiant set outlet, and its Auto size is then only an estimate.
  `SampleReactionsTest#anUnsizedConvectionCoilReactsInTheSizedHeatersCoil` holds the run's convection residence to the
  stored size's 71.5 m³ coil. The two assertions that caught the defect stand as written: "stored Auto size = Auto rule"
  and "complete in the heater ≥ 1 − 1e-6".
- Other uses of the 30 % share: none in a run. `UnitRatings` (a heater's rated duty from its tube count) and
  `HeatSides.coilDuty` (each coil's area from the duty) use `RADIANT_SHARE` as the design split of the heater being built.
  That is a design rule for the geometry, not an estimate of a running heater's split. The only other copy is the frozen
  baseline in `tools/mover-equipment-arrows/baseline/ProcessUnit.java`.


Heater readings: with the coils set apart the run reports `H-10x/convection` and `H-10x/radiant`; the tests read the
duty of both (`SheetResults.reading`), the vapour of the radiant coil, the notes of either. `SampleReactionsTest` checks
each coil on its own law, as `FiredHeaterUnit` books it.

`SmallUnitRecordingTest` passes on the bundled sheet unchanged: `tools/tutorial-recordings/SmallUnit.java` needs no
re-recording.

`CrudeUnitSimulatorSheetTest` builds its sizing sheet from `CrudeUnitPlant.sizingSheet(catalog)` (extracted from
`sizing()`, no behaviour change) and stamps the export's basis as `sizing()` does (`RevisionNotice.stamped`).

## Verification record

- Affected run (`affected.mjs select --since 29fbdd532`): 691 classes, 11 hold gates, 41 equipment gates. Hold gates
  pass. Failing, not this work's:
  - the equipment thread's four, failing at the Codex tip and fixed on its branch: `EquipmentPipeReflectionTest`,
    `ReflectionSkySamplesTest`, `EquipmentTexturesTest`, `DeterministicMathSourceTest`;
  - `SimulatorColumnsTest#everyDoorFitsAtEveryWidthInChinese`, waiting for the translation commit (three door keys).
- In the FULL run, test executor 44 stopped with no cause in the log and left 20 classes unrun (run by name since, all
  pass). Earlier, test executor 12 ran out of its 1 GB heap during `UnitFilmsTest`, leaving 15 classes unrun; all 15 passed
  by name afterwards, and `UnitFilmsTest` passed alone (no change since the tip to the film, its sheet, `UnitMap` or the
  test; stored mean 1.0 s, max 4.3 s).
- Failing before this review and fixed here: `LayeringTest` (`ElectricStore` reading `SimulationTime`, from main's
  `82d1fdb3b`; the JEI plugin importing `GuideClient`, from Codex), `FxShaderProgramTest` (W-A), `SizingCoverageTest`
  (cooling-tower sizing).
- Renders: `GuiPrototypes` and `HeatDiagramRender`, 266 sheets byte-identical before and after the no-behaviour commits.
- GameTests by name: `display-wall` 5/5; `review-control-yard` and `review-yard-dump` pass (18 required tests each
  run). `control-example-1` to `-8`: 6 pass, two fail. Both were run by name at the base `29fbdd532` and before the Codex work
  (`dff17840a^`):
  - `control-example-5`, the cascade: it hunts between its limits and times out at mix 325.98 K. Identical at both
    commits, to the last digit, so it is older than the Codex work (follow-up).
  - `control-example-6`, the override guard: at `29fbdd532` and on this branch the rig never gets the example's facts.
    Before the Codex work it got them, ran, and timed out on its hold: level 18.97 %, but the hot flow at 1.2 kg/s and not
    the 0.625 kg/s refill. The failure is older; its mode changed inside the Codex range (open finding, commit not
    bisected).
- The by-name run after D1 was FULL: `affected.mjs select` falls back to every test when a test resource that no class
  names changes, and the two deleted `flowsheet-baselines/*.json` are such resources (test 776/776, hold 11/11, column
  88/88, equipment 41/41). Its failures: the equipment thread's four; `LanguageFilesTest` and `SimulatorColumnsTest`'s
  Chinese widths, waiting for the translation commit; `UnitTextTest`, whose `en_us` generator display lines (182 > 180
  at 100 to 400 MW) fail the same way before the Codex work, so it is old and no translation fixes it; and
  `SampleReactionsTest` lines 124, 177 and 217, new, from the pressure of the first fix, settled by `9bc445e13`. Test
  executor 44 crashed and left 20 classes unrun; they were run by name with the tests that load `FiredHeaterUnit`
  (1508 tests, 2 failures, both expected: `DeterministicMathSourceTest`, which names `EquipmentServices.java` `Math.hypot`, the equipment thread's, and `SimulatorColumnsTest`'s Chinese widths).
- `LanguageFilesTest` and `UnitTextTest` wait for the translation commit.

## Shared lines touched

- `IChemEClient`: `ClientHooks.install` in client setup.
- `ClientConfig`: the `wall_text_shader` field, its define and its switch case.
- `NetworkProtocol.VERSION`: icheme-39 (D13).
- `documentation/reference/FORMATS.md`: every wire row to icheme-39; the control store row names its new corpus image.
- `en_us.json`: keys removed and added (see "Decisions carried out"); `message.icheme.sensor.blocked` kept for the
  equipment thread, `item.icheme.pipeline_tool.configure` removed.
- Code guide: client-kit, client-rendering, client-screens, column-run, cooling-towers, effects, instrument-accessories,
  process-control, runtime-presentation, runtime-registry, shaft-trains, simulator-sizing, simulator-units, tutorial,
  verification and wired-control-power.
