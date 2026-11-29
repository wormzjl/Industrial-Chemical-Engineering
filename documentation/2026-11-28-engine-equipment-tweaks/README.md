# Engine and equipment tweaks

Purpose: nine small tweaks and fixes and one design study and fixes the owner listed on 2026-11-28:

- Prime mover efficiency rises with size, from a stated source.
- The creative motor draws its machine's shaft.
- Installing on a vessel needs only a click on it.
- The blanketing valve and the PSV get their own item models.
- A built column's valves and drums have no data socket.
- A flare that burns liquid smokes more, and a thick liquid falls unburnt, by its viscosity (added later the same day).
- Pipes from 0.8 to 0.95 m, their flanges and valves past the block, machine nozzles still at most 0.8 m (added later the same day).
- A simulator feed's Paste takes a composition copied as JSON on the system clipboard (added later the same day).
- A solid lays a bed in a line only where its share times its deposition velocity reaches 1e-4 m/s, so finer and slower-settling solids ride at a higher share (added later the same day).
- Control valve trims worn by cavitation and flashing: a design study, then its package 1 built (added later the same day).
- A fired heater has one wall for corrosion, not one a coil (owner, 2026-11-29).

Lane: equipment and rotating machinery. The batch touches these files:

- `science/machine/PrimeMover`.
- `science/equipment` (`PrimeMoverDesign`, `ProcessUnit`, `EquipmentShape`, `ShapeRasterizer`, the valve geometries).
- `runtime/fluid/ShaftTrains` and `FluidWorldAuthority.ShaftHost`.
- `runtime/instrument`, `runtime/control/ControlHosts` and `runtime/assembly/AssemblyService`.
- The flare: `science/fluid/network/Flare`, `runtime/fluid/Flares`, `Releases` and `EquipmentAlarm`.
- Large pipes: `PipeSizes`, `LineGeometry`, `ValveGeometry`, `OrificeGeometry`, `PhysicalRegistry.resizeLine`, the pipe tools, `FluidDeviceBlockEntity`, `EquipmentShellBlockEntity`, `EquipmentStructure` and the sizer's `Limit`, `LineSizing` and `SheetSizing`.
- The client models.
- Deposition cut: `science/fluid/transport/SlurryTransport` and `SolidMobility`.
- Paste JSON: `client/gui/flowsheet/SheetClipboard` and `StreamDoors`, `FlowsheetFile.crude`, `ProcessSimulatorScreen.init` and `FluidDeviceScreen.copyContents`.
- Furnace wall: `runtime/fluid/Integrity` and `client/gui/common/FurnaceOverview`.
- Valve trim wear: `science/integrity/ErosionLaw`, `science/machine/Wear`, `StepObservations`, `PassiveStepSolver.PipeObservation`, `FlowControl.ControlValve`, `runtime/fluid/MachineHealth`, `FluidView`, `ViewBuilder`, `DeviceMeters`, `DeviceColumn` and `FluidDeviceScreen`.

Class: tweaks and defect fixes.

Hot files: `FluidWorldAuthority`, `EquipmentShape`, `ShapeRasterizer` and `en_us.json` are also changed by the port-lines batch (`claude/port-lines-and-desalter-unit-211126`). The two batches change different hunks: this batch adds a record field, the shaft host's size calls, the flares' constructor argument and one alarm key. The second batch to merge resolves the overlap. `Flares`, `Releases`, `EquipmentAlarm`, `ShaftTrains` and `Flare` are not changed there (checked against that branch on 2026-11-28).

Status: merged into `main` 2026-11-29 as 0.37.3 (built on `claude/engine-equipment-tweaks-1a734d`; final lane green at `d173f1886`). The changed classes' tests and the equipment gates pass; the rest of the selection is left to the final lane. The turbine body is snapped to the block grid (owner's option B). The flare's liquid law is the owner's option B. No merge preparation yet.

## Documents

- [PRIME_MOVER_EFFICIENCY_REVIEW.md](PRIME_MOVER_EFFICIENCY_REVIEW.md): the efficiency law of each family, with its data, sources, fit and scatter, and the results that moved (fuel, exhaust, stacks, nozzles, layouts).
- [EQUIPMENT_TWEAKS_REVIEW.md](EQUIPMENT_TWEAKS_REVIEW.md): the other four fixes, each with the reading taken, what the code did and the change.
- [LARGE_PIPES_REVIEW.md](LARGE_PIPES_REVIEW.md): pipes from 0.8 to 0.95 m, the owner's four choices (flange A, 0.95 m, step down C, sizer F), what moved and what did not.
- [DEPOSITION_CUT_REVIEW.md](DEPOSITION_CUT_REVIEW.md): the literature and the fill-time bound behind a share, rising as a solid settles slower, below which it lays no bed; the owner's choices (first 40 µm and 1e-4, then the flux form, share × V_D ≥ 1e-4 m/s, with no size cut and no floor), the change and what moved.
- [CONTROL_VALVE_DAMAGE_PLAN.md](CONTROL_VALVE_DAMAGE_PLAN.md): the damage mechanisms with a verdict each, what the game has (a regime read for sound, a trim worn by particles), candidate laws for cavitation and flashing run on the game's services, two packages and the owner's questions.
- [CONTROL_VALVE_DAMAGE_REVIEW.md](CONTROL_VALVE_DAMAGE_REVIEW.md): package 1 as built: the two laws in `ErosionLaw`, σ and the outlet flash read on the solver's rows, the trim booking the three terms, the fault on the valve page, the tests and what is not covered.
- [PASTE_JSON_REVIEW.md](PASTE_JSON_REVIEW.md): a feed's Paste reads the system clipboard's JSON first (owner's option A), the JSON it reads and refuses, and every copy writing JSON.
- [FURNACE_WALL_REVIEW.md](FURNACE_WALL_REVIEW.md): one wall per fired heater: the faster coil's rate, one failure and repair, the convection coil's own deposit, the load-time fold, the one Overview reading.
- [FLARE_LIQUID_REVIEW.md](FLARE_LIQUID_REVIEW.md): the flare's liquid law, its sources and anchors, the split of its releases, the new alarm, and a defect found on the way (the flare read an island's amounts against the world's list).

## Code areas

- `PrimeMover.Family.ratedEfficiency` and `Model.efficiency()`. The record no longer holds an efficiency. `ofRating` stays an exact match. The datasheet shows the efficiency to one decimal (`PrimeMoverDesign`). `TURBINE_LAYOUT_REVISION` goes from 17 to 18. `buildTurbine` starts the body `TURBINE_SLEEVE` (1.45 m) behind the exhaust duct's neck.
- Creative motor:
  - `ShaftTrains.resize` and `usersTorque`, and `Host.drawnPixels`.
  - `ProcessUnit.drawnTorque`.
  - `EquipmentShape.ShaftEnd.radius` and `ShapeRasterizer.Shaft.pixels`.
  - `CreativeMotorBlock.SIZE`, `CreativeMotorGeometry.shaft(axis, sign, pixels)` and `MachineAnimation`.
- Install by click:
  - `InstrumentHosts.clicked`, `installable`, `clickedMount` and `clickedFitting`.
  - `InstrumentService.request`, `commit` and `requestSensor`.
  - `InstrumentRenderer`.
- Item models:
  - `BlanketValveGeometry.item` and `ReliefValveGeometry.item`.
  - `FluidDeviceModel` bodies `blanket_valve` and `safety_valve`.
  - `models/item/gas_blanketing_valve.json` and `pressure_safety_valve.json`.
- Column sockets:
  - `AssemblyService.columnHolds` and `rebindParts`.
  - `ControlHosts.bind` and `columnPart`.
- Flare liquid:
  - `Flare.liquidSoot` and `unburnt`.
  - `Flares.booked` and `plans` (now with the island and its model), `Flares.Liquid`, `View.liquidFlow`.
  - `Releases.Flame` and the flare case of `book`, `formulaMass`.
  - `EquipmentAlarm.LIQUID_CARRYOVER` and its `en_us.json` key.
- Large pipes:
  - `PipeSizes.MAX_LINE_BORE`, `MAX_LINE_OUTSIDE`, `outside` and `lineFlange`.
  - `LineGeometry.beyond` and `kept`, `ValveGeometry.casting`.
  - `PhysicalRegistry.Resized`; `NOZZLE_TOO_SMALL` removed.
  - `en_us.json`: `line_resized_stepped`, and the bore hint and invalid-entry text.
- Deposition cut:
  - `SlurryTransport.BED_FLUX`, `deposits` and `depositionVelocityLimit`.
  - `SolidMobility.donor` and `check`: a suspension velocity only from a solid that can lay a bed; DEPOSITION only above 0.
- Paste JSON:
  - `SheetClipboard.Board`, `board`, `copy(held, json)`, `Taken`, `pasting`, `read` and `json`.
  - `FlowsheetFile.crude(Crude)` and `crude(JsonObject)`, public, moved out of the feed writer unchanged.
  - `StreamDoors.paste`, `copy` and `order`; Paste and Paste with T and P always active.
  - `en_us.json`: `door.hint_paste`, `hint_paste_state`, `clipboard_text`, `paste_refused` and `paste_none`.
- Tests:
  - `PrimeMoverTest`: moved pins, and the new test `efficiencyRisesWithSize`.
  - `ShaftCouplingTest.aCreativeMotorDrawsTheShaftOfTheMachineItDrives`.
  - `compat/layouts/layouts.txt`: five gas turbine rows.
  - `pipe-reflections.csv`: the two gas turbine rows.
  - `FlareTest`, `ReleasesTest` and `FlareRuntimeTest`: the flare's liquid.
  - `LineGeometryTest`, `PipeLineResizeTest` and `LimitTest`: the large pipes.
  - `SimulatorBlockTest`: three new tests for the paste of JSON.
  - `SlurryTransportTest` (the law and the velocity's limit); `SolidChainTransportTest` (one closure, not two) and `SolidTransportAcceptanceTest` (grades from 41 µm, a still-line test of the law): the deposition cut.

## Open items

- Control valve trims: no built island's valves were read, so the lives on a real plant are not verified. Most likely to surprise: a liquid line sized near 2 m/s that flashes, about 25 to 170 process hours. The simulator's Materials tab still rates a trim on particles only (`SheetMetallurgy`). Two choices for the owner are in [CONTROL_VALVE_DAMAGE_REVIEW.md](CONTROL_VALVE_DAMAGE_REVIEW.md), "Not covered": Pv without gases above their critical temperature, and no σ where a liquid has no bubble pressure in range.
- Against 0.37.2, 3 of the 16 gas turbine packages change a nozzle-to-shaft gap by one block: both IND-5 packages and IND-15's heat-recovery package. A placed unit of these refreshes with one connection off by a block, which only affects test worlds. The efficiency review, "The turbine body on the block grid".
- Owner's review of the flare's build choices: the liquid falls while the flame is out; all-unburnt reads FLAME OUT; the alarm from 1e-6 kg/s; the tags' SO2 scaled by the burnt share. The flare liquid review, "Choices made in the build" and "Simplifications".
- `Chimneys` takes the world's molar masses the way `Flares` did before its fix: a candidate defect, not checked.
- Test coverage: `affected.mjs select` picked 509 `test` classes, 6 `holdGates` and 35 `equipmentGates`. 32 `test` classes (the changed classes' tests and their direct users) and all 35 `equipmentGates` classes ran. The rest, the hold gates and the GameTests are left to the final lane.
- Merge preparation, when the owner asks for it:
  - `CHANGELOG.md`.
  - The `mod_version` proposal.
  - The code guide: `rotating-machinery.md` for the prime mover law and the creative motor's shaft size; the instruments and control chapters for the click install and the column parts' sockets; `fluid-laws.md`, `runtime-units.md` and `pollution.md` for the flare's liquid; `equipment-geometry.md`, `instrument-accessories.md` and `runtime-registry.md` for the large pipes (they name `MAX_BORE` 0.8 m as every pipe's limit and `nozzle_too_small` for a line).
  - The tutorial.
  - The final lane.
  - The translation commit: `en_us.json` gains the alarm text `gui.icheme.control.alarm.liquid_carryover`, the large pipes' `line_resized_stepped` with the new bore hint and invalid-entry text, the five paste keys, and the trim's `gui.icheme.fluid.trim_wear` with its hint and three names, and the Trim group's changed hint. Until then `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese` fails on the two Paste hovers.
  - The code guide's `process-simulator.md` for the clipboard: Paste reads the system clipboard's JSON, and every copy writes it; `fluid-laws.md` and `fluid-interval.md` for the deposition cut.
- To be seen in game by the owner, at most one check:
  - First: a built plant's letdown and flashing valves, their Trim group and life.
  - The two item icons.
  - The install by click on a large vessel.
  - A column's drums and valves losing their sockets on completion and getting them back on removal.
  - The creative motor's stub size.
  - A flare's LIQUID CARRYOVER alarm and the rain at its foot.
  - A 0.95 m line: its flanges and valves past the block, and its reducer at a nozzle.
  - A tank's copied JSON pasted into a feed, and a feed's Copy pasted into a text editor.
  - A letdown valve's Trim group naming Cavitation or Flashing, and its life.

## History

- 2026-11-28: the owner's five items. All of the work ran on the main thread: research, the law's fit, the five changes and the tests. From the `affected.mjs select` selection, 32 `test` classes and all 35 `equipmentGates` classes ran, with the left-out methods excluded.
  - `test`: 422 tests pass.
  - `equipmentGates`: 3 failures, the moved turbine layouts and the turbine reflection counts.
  - The layout revision was raised, the new table recorded and the counts updated. The golden test and the reflection test then pass.
  - Committed as `953aa2d99`. Its message says the nozzle pipe blocks did not move, but the golden rows cover only models 1, 5 and 8.
- 2026-11-28: review pass.
  - A scratch probe compared every prime mover model, heading and package at `95484a59b` and at the batch. Engines do not move. IND-5's nozzles move one block toward its shaft end, which goes to the owner. IND-15, AE-50 and HD-130 change length at the stack end only.
  - The column-part branch of `ControlHosts.bind` drops only the port, not the binding that the column's member inputs read.
  - The 32 `test` classes rerun and pass (422 tests), as do `EquipmentRefreshTest` and `EquipmentShapeCompatTest` (35 tests), which read the layout revision.
- 2026-11-28: the owner asked to see the IND-5 change first. A before-and-after drawing was built from the real layout cells (scratch, not tracked) and shown. The cause was read in `buildTurbine`: the body's start drifted with the stack size, while the fuel nozzle and the coupling face snap to blocks in opposite directions.
- 2026-11-28: the owner chose option B, snap to the grid. The body now starts a fixed sleeve behind the exhaust neck.
  - Every sleeve from 0.75 to 1.75 m was scored by a hand port of the formulas, which matches the probe. The fewest packages any sleeve changes is 3, for sleeves from 1.35 to 1.59 m; 1.45 m was taken.
  - Probe at 1.45 m: both IND-5 packages and IND-15's heat-recovery package change; the other 13 keep every gap; engines do not move.
  - The layout table and the reflection counts were recorded again against 0.37.2, at revision 18.
  - The 32 `test` classes (422 tests) and the 35 `equipmentGates` classes (339 tests) pass.
  - Of the left-out methods: every shaft end meets a free block. The nozzle check fails on the engine MS-5000, a known failure on `main`, and passes for every gas turbine when run on those alone.
  - A result page was shown to the owner.
- 2026-11-28: the owner: no old-save matching. `PrimeMover.ofRating` is the exact match of 0.37.2 again, and `anEarlierRatingStillNamesItsModel` is removed. A shaft unit placed before this batch carries an engine rating that no longer matches; it is a test world. The 32 `test` classes (421 tests) and the 35 `equipmentGates` classes (339 tests) pass.
- 2026-11-28: the owner: "Add some debuff for flare burning liquid (pollution for incomplete combustion) and maybe scale it with viscosity". Three laws were drawn on an option board (scratch); the owner chose B, soot and rain.
  - `Flare.liquidSoot` and `unburnt` by the oil viscosity at the vessel the run leaves. `Flares` reads the run's liquid and books no heat for its unburnt share. `Releases` books the burnt liquid's soot at the tip and the unburnt liquid at the foot by the spill law. The new alarm LIQUID CARRYOVER, with its `en_us.json` text.
  - Found on the way: `Flares` read an island's amounts against the world's list. It now maps them first. Nothing moves on an island with the world's list.
  - 18 test classes (251 tests) pass: the tests of `Flare`, `Flares`, `Releases` and `EquipmentAlarm` and their direct users in the selection. The 5 other selected classes that build `ShaftTrains` (65 tests) pass; no unit test wires a flare into it, so that path runs only in the final lane's GameTests.
  - A run of 309 kg/s of liquid toluene into a 0.3 m tip reads FLAME OUT: the tip's exit velocity counts the liquid as its vapour, and lifts the flame above 32 kg/s. This goes to the owner.
- 2026-11-28: the owner kept the flare's exit velocity as it is (option a): a liquid counts as its own vapour at the tip. Documents only.
- 2026-11-28: the owner kept one efficiency law per gas turbine family (the fleet fit, as built), not two laws for aeroderivative and frame. Documents only.
- 2026-11-28: the owner: "Add support for pipe 1m>D>0.8m. The flange & accessory can exceed 1 block size. Regular machine nozzle support max 0.8m unchanged." Four questions were drawn on an option board (scratch); the owner chose flange A (table size, uncut), 0.95 m, step down C at nozzles and sizer F. See [LARGE_PIPES_REVIEW.md](LARGE_PIPES_REVIEW.md).
  - `equipmentGates` after the size and drawing change, no reference edited: 35 classes, 348 tests; one failure, the blind flange test, which now checks `lineFlange`.
  - `test` (43 classes, 562 tests), `LineGeometryTest` with its two left-out methods and `CrudeUnitSampleTest$SizeAllSampleTest` (6 tests): 5 failures. The 0.95 m elbow turned through itself (now the ball corner); the pressure valve's actuator stood 0.07 m past the envelope on its larger casting; the mover test, the tool's limit test and a sizer test expected 0.8 m.
  - Those four classes run again and pass (63 tests).
  - Committed as `bd17761b4`. A review pass then found that an elbow from 0.81 to 0.94 m kept its torus and squeezed its reducer to a few millimetres. Every elbow above 0.8 m now turns in the ball with its fittings at full length; `aLargeElbowKeepsItsReducersWholeLength` checks every size.
  - `affected.mjs select --since bd17761b4`: 162 `test` classes (1045 tests), 34 `equipmentGates` classes (342 tests) and 9 `holdGates` result classes (57 tests) pass, except the new test, whose start point was wrong for a flanged arm. Corrected, `LineGeometryTest` with its left-out methods passes (21 tests).
- 2026-11-28: the owner: "Allow pasting copied json to simulator input stream". Two forms were asked; the owner chose A: a feed's Paste reads the system clipboard's JSON first, else the game's last copy, and every copy writes its JSON there. See [PASTE_JSON_REVIEW.md](PASTE_JSON_REVIEW.md).
  - `affected.mjs select --since ff37f440a`, less `LanguageFilesTest` and `UnitTextTest`: 280 result classes (1801 tests) run; one fails, `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, for the two new hovers' missing `zh_cn` lines, which the translation commit adds.
  - Committed as `4726ae537`. A review pass added `ContentsTableTest.aCardsJsonReadsBackAsTheCardsCopy` (a tank card's JSON read back) and the five keys to the said-keys list; `ContentsTableTest` (7 tests) and `SimulatorBlockTest` (28 tests) pass.
- 2026-11-28: the owner: "Remove particles below a reasonable size & fraction from pipe deposition calculations, research first". Literature searched, from abstracts and secondary sources (Sellgren and Wilson 2007, Oroskar and Turian 1980, Rice et al. 2015, PNNL-17639) and the game's law run on its own solids; two cuts asked, the owner chose 40 µm and 1e-4. See [DEPOSITION_CUT_REVIEW.md](DEPOSITION_CUT_REVIEW.md).
  - Of `affected.mjs select --since ee6ff8261` (603 `test` classes, 9 `holdGates`, the solver regression), the changed classes' tests and their direct users ran: 25 `test` classes and two hold gates, 395 tests. Four failed on solids now fines or dilute; updated, `SolidTransportAcceptanceTest` (10) and `SolidChainTransportTest` (1) pass. The rest is left to the final lane.
  - Committed as `d0e1913aa`. A review pass ran the crystal and closure classes the code guide names (six classes, 21 tests), `SolidTransportAcceptanceTest` with a new check-level test (11) and `HoldClassWorldsTest`'s five left-out deposition methods: all pass. `chain-100.json` holds no solids, so `fluidSolverRegression` cannot move.
- 2026-11-28: the owner asked how the two cuts interact (both must hold, each solid on its own share), then: "a lower particle size can have higher loading". A fill-time bound at the deposition velocity gives a flux form, share × V_D ≥ 1e-4 m/s, the 17 h of the first choice; run on the tests' loadings first. The owner chose the flux form, no 40 µm cut, no 1e-4 floor. Built: `BED_FLUX`, `deposits` on the velocity, `depositionVelocityLimit` as a viscosity-free pre-screen; tests updated. The same classes, each whole with the methods the lane leaves out: 27 `test` classes and two hold gates, 447 tests, all pass.
- 2026-11-28: the owner: "Investigate control valve damaging mechanism, and think about how to implement it ingame". Code read (`StepObservations.cavitation`, `MachineHealth`, `ErosionLaw.trim`, `Wear`); literature from search snippets (ISA-RP75.23, Thiruvengadam 1970, Emerson, Masoneilan; Tullis NUREG/CR-6031 not read). Two candidate laws, cavitation by collapse pressure and cavity extent, flashing by vapour share and mixture speed, run on the game's services (`tmp/valve-damage/`); a first flashing form on API RP 14E dropped, it wore ordinary drum level valves. Plan written, put to the owner; nothing built.
  - The owner approved the download of Tullis NUREG/CR-6031 (OSTI, 8.0 MB, scanned). Read its damage law, globe valve limits, pressure scale effect and material data; law A re-anchored on them (n 5 in 4 to 8, σ_id 1.8 at 6 bar with X 0.11, σ_ch 1.3, hardened trim ×0.25); lives within a factor of about 2 of the first candidates except boiler feedwater (23 h to 5 h) and 150 → 50 bar water (0.5 h to 4.3 h). Flashing stays unsourced.
- 2026-11-28: the owner: "Build it", package 1 on the plan's defaults (cavitation and flashing, the corrosion year, trim kinds later, a failed trim stays open). Built on the main thread: the two laws in `ErosionLaw`, `StepObservations.valveWear` on a new trailing `PipeObservation.ValveWear`, the trim rule moved to `ControlValve.trimWears`, `MachineHealth` summing the three terms with the largest as the fault (new `Wear.Fault.FLASHING`), the fault on the valve page. See [CONTROL_VALVE_DAMAGE_REVIEW.md](CONTROL_VALVE_DAMAGE_REVIEW.md).
  - Of `affected.mjs select --since a9ddb18d3` (544 `test` classes, 9 `holdGates`, 10 `equipmentGates`, the solver regression), the changed classes' tests and their direct users ran: 34 `test` classes and the hold gates `HoldClassWorldsTest` and `CrudeUnitSampleTest` whole, 367 tests, all pass. `LanguageFilesTest` and `UnitTextTest` wait for the translation commit. The rest is left to the final lane.
  - The valve page rendered (`GuiPrototypes -Donly=integrity`, both themes, `tmp/gui-prototypes/`): the Trim group's new line stands under its meters.
- 2026-11-28: the owner: "valve should use the new gui" (the render shown was the old door's prototype page). A control valve already opens on the process-equipment Overview; its Trim group now closes that pane after Readings and the instruments, as a vessel's Corrosion (`DeviceColumn.closing`), and the old page is gone. Rendered at both sizes and themes (`process-equipment-overview-remaining-valve`). `DeviceColumnTest`, `DeviceMetersTest`, `HelpCoverageTest`, `DeviceTourTest`, `StillDoorTest`, `FluidGuiConsistencyTest` and `KitLayoutTest`, 79 tests, pass.
- 2026-11-29: the owner: "Single corrosion entity for furnace", then "Engine: one wall record". The radiant coil's record holds the heater's wall at the faster coil's rate; both coils fail and are repaired together; the convection coil keeps its deposit; a saved convection loss folds into the wall on load; the furnace Overview shows one Corrosion reading. `IntegrityTest` (a new case), `FurnaceOverviewTest`, `DeterministicMathSourceTest`, `EquipmentRepairTest`, `HeatSideCokingTest`, `DecokeEngineTest` and `FurnaceOverviewDataTest` pass; the rest of `Integrity`'s fan-out is the final lane's ([FURNACE_WALL_REVIEW.md](FURNACE_WALL_REVIEW.md)).
- 2026-11-29: merge preparation (the owner: "prepare for merge", the cleaning procedures held): `CHANGELOG.md` under [Unreleased]; the code guide (rotating-machinery, shaft-trains, equipment-designs, equipment-geometry, fluid-laws, runtime-units, pollution, instrument-accessories, runtime-registry, simulator-screen, simulator-sizing, wired-control-power, and the chapters the old door, the furnace wall and the Clean removal touched, at `12fcece02`); the tutorial: the flare card's needs line names the knock-out drum, nothing else a player meets changed in the guide (`GuideFileTest` 11, `GuideCoverageTest` 12, `TutorialTextTest` 6 pass); tooling: nothing in `src/main` for measurement only (`main-reach.pl`: the six unreached classes are the optional compat entry points, as on `main`), the renders in `tools/heat-gui-renders/`, scratch only in `tmp/`.
- 2026-11-29: translation commit `d173f1886` (12 keys added, 7 rewritten, 36 removed in each of zh_cn, fr_fr, es_es, ja_jp); `LanguageFilesTest`, `UnitTextTest` and `SimulatorColumnsTest` pass. Final lane (`lane.sh head`, sub-thread, at `d173f1886`): 4472 tests, 0 failures (`test` 662 classes, `holdGates` 9, `equipmentGates` 36); chain-100 exact; GameTests 141/141; the 33 junction lines identical; campaign against its last reports: cold clean 10 → 11 of 14, bundled random 10 → 12 of 14, coking 24 → 25 of 34, no seed newly held (279 holds as E5, was F). Printed lines moved only where this branch meant: the sizer's line bore limit 0.95 m and `ColumnRunTest`'s CLEANED line gone. Merge-ready; the version, the merge and the push are the owner's.
