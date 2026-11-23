# Equipment Overview GUI performance review

2026-11-23. Subject: the 0.36.0 merge `d1ac0da6c` (325 commits, 690 files), read on `main` at `d9962368e` (0.37.0).

## Summary

- Read: `FluidDeviceScreen`, the six figures, `CompositionCard`, `CompositionTable`, the Overview row builders, `KitDoor`, `GuiCanvas`, `HeldDraws`, and the server's `ViewBuilder` and `TankOutlets` nozzle samples. Second pass: the reflection renderers, the column screen, the solver's exchanger coupling, the server views, the mill finish.
- Largest cost: the device screen drew without a frame batch. Every fill and text outside a figure was its own draw call: 130 to 567 a sheet on an equipment Overview, 138 to 284 on a plain device page.
- Second cost: the door column's rows were built every frame (`renderDevice` called `deviceRows()`), then compared deeply in `KitDoor.placeAll`. The published data changes about every 5 s. The column screen's Operation page did the same.
- Fixes 1 to 5, 7 and 8 are built. An Overview sheet now makes 14 to 35 draw calls and a plain device sheet 18, in the render tool; every rendered sheet is identical before and after.
- Finding 6 is counted and fixed where it is exact: an exchanger with both sides in one island samples 2 heat curves a slice plan in place of 4. A paired trim still samples 5 (outlet temperature) or 4 (duty) against a plain side's 2; reusing those needs one span for the pair, which moves references: the owner's choice, not built.
- Frame time in a client is not measured, and nothing is seen in a client. The final lane passed at `f9f36a985` (below).

## Findings

| # | Finding | Evidence | State |
|---|---|---|---|
| 1 | `FluidDeviceScreen.render` has no frame batch; the five all-kit screens have had one since `71f2d5170` | Measured (counts below) | Fixed: `frame` batches `super.render` (first on the equipment Overview page, then on every page: finding 8) |
| 2 | The door column's rows are built every frame: new `DeviceMeters`, every number formatted, the translation lookups, the instruments' ids sorted, then a deep compare | Read | Fixed: `shownDeviceRows` builds them on a new delivery, another selected sample, other sensors or ids, another block state, or a rebuild |
| 3 | `refresh()` builds a control valve's sensors line every frame | Read | Fixed: once per delivery |
| 4 | `ControlLaw`'s two level loops call `world.view(id)`: a whole device view and a new island index per decision; the merge made a tank's view heavier (nozzle samples copy each port's phase arrays). The call dates from 2026-11-10 | Read: one view build a decision before, none now | Fixed: `FluidWorldAuthority.levelRead` gives the vessel's state and geometry as the view shows them, with no index, status or outlets |
| 5 | The column screen's Operation page builds its settings rows every frame (`renderLabels`: `operationRows`), and its status words | Read | Fixed: built on a new delivery, other units, a command queued or answered, or a changed draft or entry unit |
| 6 | `PassiveStepSolver.couple` and `pairedPassageShare` sample a heat curve for every request (a curve is at least 17 flashes): both sides of one exchanger in one island ask for the same two curves twice; a paired trim asks for the feed's at the splitter, the partner's again over the trim's own span, and one at the mixer's pressure | Measured (counts below) | Fixed where exact: a request with the same inputs as an earlier one of the same `couple` call takes its curve. Open: the paired trim's curves (a shared span moves references) |
| 7 | `EquipmentShellModel.getQuads`, `FluidDeviceModel.getQuads` and `PipeMillFinish.shade` copy the quad lists at every chunk rebuild: up to 6 list builds a request on a shell with a skin and a mill layer, 2 in `shade` | Read | Fixed: one list a request (`PipeMillFinish.shadeInto`); `shade` copies once. The tone is still computed at every request |
| 8 | `FluidDeviceScreen`'s other pages (a plain device's Overview, Composition, Solids, Connections, Outlets, Datasheet, Accessory, Control) draw unbatched | Measured (counts below) | Fixed: every page's frame in one batch; the screen's own texts and lines go through the canvas; a game widget, the table's scroll bar and the accessory notes send out what the batch holds first (`GuiCanvas.drawOut`) |

Sound as merged: the six figures draw inside `Canvas.batch` and keep their layout by the input's identity; the Overview models and the cards' layout are kept per published view; the server builds a view only for an open menu or a dirty device. Second pass, also sound: the reflection renderers (indexed vertices, region snapshots by identity, light checks budgeted a tick), the heat-recovery scheduling (it returns early without a recovery coil), the column's operation readouts (once per publication, for an open screen), the exchanger connection markers (only while the pipe tool is held).

## Why fix 2 is exact

Every draft or display change that alters the rows already calls `rebuild()`, because the widgets' slots follow the rows; `rebuild()` drops the kept rows. Between two rebuilds the rows read four outside inputs, each tested by identity or equality:

- the published data: `FluidDeviceMenu` makes a new `MenuData` per delivery;
- `selectedSample`: an exchanger's readings follow the selected side;
- the instruments: `Instrument.Metadata` replaces its `sensors` and `sensorIds` lists, never changes them in place; the record is found again with each delivery;
- the block state at the menu's position (a diverter's outlet): block states are interned.

## Why fixes 4, 6, 7 and 8 are exact

- Fix 4: `ViewBuilder.levelRead` reads the snapshot `view` reads (`authority.presentation(owner)`), the node the view's index keeps (the last of the id's), and gives a value only where the view has both a state and a tank: a registered vessel (`RESERVOIR`, no filter) with an owner island and a node that is not empty. The state is built by the same call (`FluidView.State.from`), the geometry is the same object. `LevelLoopGameTests` compares the two on every tick of its loop, for the drum and for a valve (the null case); it runs in the lane.
- Fix 6: the key holds every input of the sampler: the model and the donor state by identity, the port, the connection volume, the pressure and the span by their bits, the films, the particle vector. A flash's result depends on its inputs alone (read: `HeatCurve.point`, `FluidThermodynamics.equilibriumTP`, `NetworkPhaseEngine.tp` on a workspace that carries nothing between calls; `PreparedRefillTest` holds the refill bit for bit), and a `HeatCurve` is never changed after it is built. On a hit the checkpoint runs fewer times and `SolverDiagnostics.flashCalls` counts fewer flashes: a cost count that reads a coupled loop can only fall.
- Fix 7: the quads and their order are the ones the two `marked` calls and the stream gave: base, skin, mill; solid, glass. The returned lists are unmodifiable, as before.
- Fix 8: inside a batch the canvas keeps the order of its own fills and texts wherever they overlap (`HeldDraws`). A draw that bypasses the canvas is preceded by `GuiCanvas.drawOut`, which sends out what the batch holds and draws the buffer, so it lies over everything before it, as without a batch. What follows a game widget still lands over it: a fill is another render type, so the buffer draws the widget's text first. Neither converted nor preceded: the blur and menu background (first, on an empty buffer) and other mods' screen events, as on the Overview since fix 1.

## Draw calls a sheet (`GuiPrototypes -Dcount=true`; least / median / most)

| Sheets | Before | After |
|---|---|---|
| Vessel Overview | 132 / 299 / 567 | 14 / 25 / 27 |
| Cooling Overview | 189 / 314 / 424 | 23 / 25 / 32 |
| Furnace Overview | 199 / 404 / 549 | 24 / 27 / 35 |
| Boundary Overview | 130 / 168 / 249 | 17 / 23 / 27 |
| Other process equipment Overview | 152 / 190 / 307 | 21 / 24 / 26 |
| Exchanger Overview | 207 / 341 / 450 | 24 / 29 / 33 |
| Plain device pages (pump, compressor, generator, tank, pipe, valve, accessory; 38 sheets) | 138 / 264 / 284 | 18 / 18 / 18 |

- The tool leaves the page's own frame (`skin.page`, 10 fills) outside the batch; the game draws it inside, so the game's counts are about 10 lower. A scratch copy of the tool with the frame inside counted 4 to 25 on the Overview sheets.
- The tool draws stand-ins for the game's own widgets through its canvas. In the game each such widget (a button, an entry) draws alone and ends the run before it, so a page with them makes more draw calls than its sheet: not counted.
- Largest sources on the worst sheet before (a drum with its stream list, 567): button skins 121, composition phase tabs 100, composition table texts 66, the window frame 42, group frames 40.

## Heat curves a slice plan (`ExchangerCouplingTest.aSlicePlanCountsTheHeatCurvesItAsksForAndSamples`)

One `couple` call on a fresh solver; requests, and of them the curves sampled. Before the fix every request sampled.

| Case | Requests | Sampled |
|---|---|---|
| A plain coupled side, its partner in another island | 2 | 2 |
| A paired trim to an outlet temperature | 5 | 5 |
| A paired trim to a duty | 4 | 4 |
| Both sides of one exchanger in one island (the feed-effluent loop) | 4 | 2 |

- The paired trim's three extra requests match no earlier one. The partner's curve is asked for over the trim's span, from the splitter's temperature, where `couple` spans from the side's donor's; which input differs in the test was not traced (candidate: the span).
- Option, not built: one span for a paired side and its trim (the union of the two), so the partner's curve is sampled once: 4 in place of 5, 3 in place of 4. A curve's knots follow its span, so every paired trim's numbers move by the curve's interpolation error; the references to state are the paired tests of `ExchangerCouplingTest` and `ExchangerChunkGameTests`.

## Verification

- `./gradlew testClasses compileFluidGameTestJava`: passes.
- Tests run, all passing: `ExchangerCouplingTest.aSlicePlanCountsTheHeatCurvesItAsksForAndSamples` (new), `PipeMillFinishTest` (3, one new), `PipeMillChunkModelTest` (6), `DrumSurfaceLightTest` (2).
- The final lane, `bash tools/merge-lane/lane.sh head` at `f9f36a985`, once: `test` 513 of 650 classes, `holdGates` 9 of 10, `equipmentGates` 1, 3300 tests, 0 failures; chain-100 exact, deviation 0; 142 fluid GameTests pass (`LevelLoopGameTests` with the level-read check).
- References against the last lane on this line of commits (`29fbb8d77`, 8 commits before `main`; `compare.mjs`): the 33 junction lines and their counters identical; `MIXED_GAS_COST` newtonSolves 313 and 313. Printed lines that differ and are not log noise: `ExchangerCouplingTest`'s four new `CURVES` lines; `CrudeUnitSampleTest` `SAMPLE_BODY packed` 23254 to 23256 and `MaterialSoluteTest`'s `WP3B_ASSAY` lines in another order, both in classes selected for files `main` changed after that lane (`WorldTopologyLedger`, `Separation`), not for this batch's; `PassiveStepSolverTest` `S1 counters` bytes a step 149361 to 147457 (two tanks) and 143752 to 144744 (heat side), not attributed (an allocation count; the test holds no bound on it).
- Campaign on the watch seeds, refused 0. Cold 9 of 14 clean (8 before): E5 on 65, 101, 629, 752, 803 as before; seed 6's wall-deadline hold did not recur. Bundled 6 of 13 (7 before): wall deadline on 59, 145, 241, 431, 579, 941 as before and new on 47. Coking 1 of 2: 77, E2, as before. Seed 47 replayed once alone (`LANE_SEEDS=47`): clean in all four runs, so the hold is not counted.
- Images: 102 Overview sheets and 15 plain device sheets rendered before and after, byte for byte the same. The sheets check the tool's batch, which draws through `HeldDraws` as the game does; they do not run the screen's own page code.
- Not done: a client run. The no-view-build test for fix 4 was not written: the GameTest rig builds views for its open panels on the same ticks.
- Finding 5: no test class loads `AssemblyScreen`. Its rows read the view (a new object per delivery), the units, whether a command waits, and the two maps `drafts` and `entryUnits`, whose every change adds one to `settingsRevision`.

## Ruled out

- Kit buttons and entries in place of the game's on the glass: a change of look, the owner's.
- A key by a hash of the rows' content, and any change to `KitDoor`, `Column` or the builders.
- Shaded mill quads kept by position: memory against time, not asked.
- A curve kept across slices, or reused over another span or pressure.
