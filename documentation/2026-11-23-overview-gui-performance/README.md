# Equipment Overview GUI performance

Purpose: review the 0.36.0 merge (`d1ac0da6c`) for what can be optimized, the new equipment Overview GUI first, and fix what the review finds.

Lane: client (`FluidDeviceScreen`, `AssemblyScreen`, the equipment and pipe models), the control law's level read, the solver's slice plan; documents and the render tool. Class: performance (no change to what a page shows or what the engine computes).

Status: In progress since 2026-11-23. Fixes 1 to 8 are built on the task branch `claude/codex-merge-optimization-d7ebaf`, based on `main` at `d9962368e` (0.37.0); finding 6's paired trim is an open option. The final lane passed on 2026-11-23 at `f9f36a985`. Not merged into main; no merge preparation done.

## Documents

- [OVERVIEW_GUI_PERFORMANCE_REVIEW.md](OVERVIEW_GUI_PERFORMANCE_REVIEW.md): the findings, the draw-call and heat-curve counts before and after, why each fix is exact, what was verified and what was not.

## Code areas

- `client/gui/screens/inventory/FluidDeviceScreen.java`: `frame` (every page's frame batch), `vanilla` (a game widget drawn after the batch sends out), `shownDeviceRows` (the door's rows, built on change), `refresh` (the sensors' line per delivery).
- `client/gui/common/ProcessUi.java`: `tableRow` on the canvas.
- `client/gui/screens/inventory/AssemblyScreen.java`: `operationRows` (the Operation page's settings rows, built on change), `operationStatus`.
- `client/InstrumentRenderer.java`: `metadata` (the instruments' record of a position).
- `client/model/PipeMillFinish.java` (`shadeInto`), `EquipmentShellModel.java` and `FluidDeviceModel.java` (`getQuads`: one list a request).
- `runtime/fluid/LevelRead.java`, `ViewBuilder.levelRead`, `FluidWorldAuthority.levelRead`; `runtime/control/ControlLaw.java` (the two level loops).
- `science/fluid/network/PassiveStepSolver.java`: `coupledCurve`, `CurveRequest`, the counters `coupledCurveCalls` and `coupledCurveSamples`.
- Tests: `ExchangerCouplingTest.aSlicePlanCountsTheHeatCurvesItAsksForAndSamples`, `PipeMillFinishTest.shadeIntoAppendsWhatShadeReturns`, `LevelLoopGameTests.levelReadDiffers`.
- `tools/heat-gui-renders/GuiPrototypes.java`: `framed` (the built Overview sheets and the plain device sheets in one batch).
- `documentation/reference/code-guide/client-screens.md`: the device screen's step 4 and the list of screens that batch their frame.

## History

- 2026-11-23: review of the 0.36.0 merge's Overview GUI and its server feed; fixes 1 to 3 written by an Opus subagent from a code-level brief, reviewed and completed in the main thread (the instruments' key by the identity of their sensors and ids, the record found once per delivery). `compileJava`, `testClasses` and `compileFluidGameTestJava` pass. `affected.mjs select --since HEAD`: no test class loads a changed class, so no test ran. Render tool: 102 Overview sheets identical before and after; draw calls 130 to 567 a sheet before, 14 to 35 after.
- 2026-11-23: second pass over the merge's renderers, the column screen, the solver's exchanger coupling and the server views (review, findings 5 to 8). Finding 5 fixed in the main thread: `AssemblyScreen.operationRows` builds the Operation page's settings rows on a new delivery, other units, a command queued or answered, or a changed draft or entry unit, and the status words on a new delivery or detail. `testClasses` and `compileFluidGameTestJava` pass; `affected.mjs select --since HEAD` selects no test.
- 2026-11-23: third pass, findings 4, 6, 7 and 8, each written by an Opus subagent from a code-level brief on its own files and reviewed in the main thread. Finding 4: the level loops read `levelRead` in place of a device view. Finding 6: counters and a memo of one `couple` call; measured 2/2, 5/5, 4/4 and 4/2 curves asked for and sampled (a plain side, a paired trim to an outlet temperature, to a duty, both sides in one island); the counts are pinned in the test. Finding 7: one quad list a request. Finding 8: every page's frame in one batch; the render tool's 38 plain device sheets count 138 to 284 draw calls before and 18 after, 15 pictures identical. `testClasses` and `compileFluidGameTestJava` pass; the new and edited test classes pass (`ExchangerCouplingTest`'s new test, `PipeMillFinishTest`, `PipeMillChunkModelTest`, `DrumSurfaceLightTest`). `affected.mjs select --since HEAD` selects 452 of 650 `test` classes, 5 hold gates, the regression, the GameTests and the campaign: the final lane's run, not started.

- 2026-11-23: the final lane (`lane.sh head`) at `f9f36a985`, run in the main thread (the app refused to start the approved sub-thread). `test` 513 of 650 classes, `holdGates` 9 of 10, `equipmentGates` 1: 3300 tests, 0 failures. Chain-100 exact (0 deviation). The 33 junction lines and their counters identical; `MIXED_GAS_COST` 313 as before. 142 fluid GameTests pass, with `LevelLoopGameTests`' level-read check. Campaign on the watch seeds, refused 0: cold 9 of 14 clean (E5 on 65, 101, 629, 752, 803 as in the last lane; 6 clean, a wall-deadline hold there), bundled 6 of 13 (wall deadline on 59, 145, 241, 431, 579, 941 as before, and new on 47), coking 1 of 2 (77, E2, as before). Seed 47 replayed once alone: clean, so not counted; it is on the watch list. The comparison is with the last lane on this line of commits (`29fbb8d77`, 2026-11-22, 8 commits before `main`).

## Open items

- Frame time in a client is not measured, and no page has been seen in a client since the changes. An in-game check is the owner's to start; the plain device pages with game widgets (a generator's Composition and Solids pages, a contents page's phase tabs) are the ones a render cannot judge.
- Finding 6, the paired trim: one span for a paired side and its trim would sample the partner's curve once (4 in place of 5, 3 in place of 4) and moves every paired trim's numbers by the curve's interpolation error. The owner's choice; not built.
- The mill finish's tone is still computed at every chunk rebuild; only the list copies are gone.
- Not read: equipment geometry (`PrimeMoverDesign` and the other model builders), textures, the added tests, the network codecs, `ControlPanelScreen`, `EquipmentConstructorScreen`.
- Merge preparation (changelog, version, code guide snapshot) waits for the owner.
