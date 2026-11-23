# Equipment Overview GUI performance

Purpose: review the 0.36.0 merge (`d1ac0da6c`) for what can be optimized, the new equipment Overview GUI first, and fix what the review finds there.

Lane: client (`FluidDeviceScreen`, `AssemblyScreen`); documents and the render tool. Class: performance (no change to what a page shows).

Status: In progress since 2026-11-23. Fixes 1 to 3 and 5 are built on the task branch `claude/codex-merge-optimization-d7ebaf`, based on `main` at `d9962368e` (0.37.0). Not merged into main; no merge preparation done.

## Documents

- [OVERVIEW_GUI_PERFORMANCE_REVIEW.md](OVERVIEW_GUI_PERFORMANCE_REVIEW.md): the findings, the draw-call counts before and after, what was verified and what was not.

## Code areas

- `client/gui/screens/inventory/FluidDeviceScreen.java`: `frame` (the Overview's frame batch), `shownDeviceRows` (the door's rows, built on change), `refresh` (the sensors' line per delivery).
- `client/gui/screens/inventory/AssemblyScreen.java`: `operationRows` (the Operation page's settings rows, built on change), `operationStatus`.
- `client/InstrumentRenderer.java`: `metadata` (the instruments' record of a position).
- `tools/heat-gui-renders/GuiPrototypes.java`: `framed` (the built Overview sheets in one batch).
- `documentation/reference/code-guide/client-screens.md`: the device screen's step 4.

## History

- 2026-11-23: review of the 0.36.0 merge's Overview GUI and its server feed; fixes 1 to 3 written by an Opus subagent from a code-level brief, reviewed and completed in the main thread (the instruments' key by the identity of their sensors and ids, the record found once per delivery). `compileJava`, `testClasses` and `compileFluidGameTestJava` pass. `affected.mjs select --since HEAD`: no test class loads a changed class, so no test ran. Render tool: 102 Overview sheets identical before and after; draw calls 130 to 567 a sheet before, 14 to 35 after.
- 2026-11-23: second pass over the merge's renderers, the column screen, the solver's exchanger coupling and the server views (review, findings 5 to 8). Finding 5 fixed in the main thread: `AssemblyScreen.operationRows` builds the Operation page's settings rows on a new delivery, other units, a command queued or answered, or a changed draft or entry unit, and the status words on a new delivery or detail. `testClasses` and `compileFluidGameTestJava` pass; `affected.mjs select --since HEAD` selects no test.

## Open items

- Frame time in a client is not measured, and the Overview has not been seen in a client since the change. An in-game check is the owner's to start.
- Finding 4 of the review (`ControlLaw` level loops build a whole device view) is not sized and not changed.
- The pages with vanilla widgets (Composition, Solids, Connections, Outlets, Datasheet, Accessory, Control) draw unbatched as before.
- Findings 6 to 8 of the review are open: the paired bypass's heat curves (a counter run first; a reused curve moves references, the owner's to approve), the mill finish's list copies at a chunk rebuild, the device screen's vanilla pages.
- Not read: equipment geometry (`PrimeMoverDesign` and the other model builders), textures, the added tests, the network codecs, `ControlPanelScreen`, `EquipmentConstructorScreen`.
- Merge preparation (changelog, version, code guide snapshot) waits for the owner.
