# Equipment Overview GUI performance review

2026-11-23. Subject: the 0.36.0 merge `d1ac0da6c` (325 commits, 690 files), read on `main` at `d9962368e` (0.37.0).

## Summary

- Read: `FluidDeviceScreen`, the six figures, `CompositionCard`, `CompositionTable`, the Overview row builders, `KitDoor`, `GuiCanvas`, `HeldDraws`, and the server's `ViewBuilder` and `TankOutlets` nozzle samples. Not read: equipment models, textures, reflection renderers, saves cleanup.
- Largest cost: the equipment Overview page drew without a frame batch. Every fill and text outside a figure was its own draw call: 130 to 567 a sheet.
- Second cost: the door column's rows were built every frame (`renderDevice` called `deviceRows()`), then compared deeply in `KitDoor.placeAll`. The published data changes about every 5 s.
- Fixes 1 to 3 are built. A sheet now makes 14 to 35 draw calls; the 102 rendered Overview sheets are identical before and after.
- Frame time in a client is not measured. No test class loads a changed class, so no test ran.

## Findings

| # | Finding | Evidence | State |
|---|---|---|---|
| 1 | `FluidDeviceScreen.render` has no frame batch; the five all-kit screens have had one since `71f2d5170` | Measured (counts below) | Fixed: `frame` batches `super.render` on the equipment Overview page only |
| 2 | The door column's rows are built every frame: new `DeviceMeters`, every number formatted, the translation lookups, the instruments' ids sorted, then a deep compare | Read | Fixed: `shownDeviceRows` builds them on a new delivery, another selected sample, other sensors or ids, another block state, or a rebuild |
| 3 | `refresh()` builds a control valve's sensors line every frame | Read | Fixed: once per delivery |
| 4 | `ControlLaw` level loops call `world.view(id)`: a whole device view and a new island index per sensor; the merge made a tank's view heavier (nozzle samples copy each port's phase arrays). The call dates from 2026-11-10 | Read, not sized | Open |

Sound as merged: the six figures draw inside `Canvas.batch` and keep their layout by the input's identity; the Overview models and the cards' layout are kept per published view; the server builds a view only for an open menu or a dirty device.

## Why fix 2 is exact

Every draft or display change that alters the rows already calls `rebuild()`, because the widgets' slots follow the rows; `rebuild()` drops the kept rows. Between two rebuilds the rows read four outside inputs, each tested by identity or equality:

- the published data: `FluidDeviceMenu` makes a new `MenuData` per delivery;
- `selectedSample`: an exchanger's readings follow the selected side;
- the instruments: `Instrument.Metadata` replaces its `sensors` and `sensorIds` lists, never changes them in place; the record is found again with each delivery;
- the block state at the menu's position (a diverter's outlet): block states are interned.

## Draw calls a sheet (`GuiPrototypes -Dcount=true`; least / median / most)

| Overview family | Before | After |
|---|---|---|
| Vessel | 132 / 299 / 567 | 14 / 25 / 27 |
| Cooling | 189 / 314 / 424 | 23 / 25 / 32 |
| Furnace | 199 / 404 / 549 | 24 / 27 / 35 |
| Boundary | 130 / 168 / 249 | 17 / 23 / 27 |
| Other process equipment | 152 / 190 / 307 | 21 / 24 / 26 |
| Exchanger | 207 / 341 / 450 | 24 / 29 / 33 |

- The tool leaves the page's own frame (`skin.page`, 10 fills) outside the batch; the game draws it inside, so the game's counts are about 10 lower. A scratch copy of the tool with the frame inside counted 4 to 25.
- Largest sources on the worst sheet before (a drum with its stream list, 567): button skins 121, composition phase tabs 100, composition table texts 66, the window frame 42, group frames 40.

## Verification

- `./gradlew testClasses compileFluidGameTestJava`: passes.
- `node tools/merge-lane/affected.mjs select --since HEAD`: 0 of 650 test classes, no gate, no game test.
- Images: the six families rendered with the tool at `HEAD` and with the changed tool, 102 sheets, byte for byte the same.
- Not done: a client run. The batch's order of drawing in the game follows `HeldDraws`, as in `MachineScreen`; the tool draws through the same class.

## Ruled out

- A batch on the other pages: they draw vanilla buttons, text fields and direct `GuiGraphics` fills, which a batch's waiting texts do not know of.
- A key by a hash of the rows' content, and any change to `KitDoor`, `Column` or the builders.
