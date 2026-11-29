# Old device door removal: review

Built 2026-11-28 on `claude/engine-equipment-tweaks-1a734d`, from the owner's picks "A A" ([OLD_GUI_REMOVAL_PLAN.md](OLD_GUI_REMOVAL_PLAN.md)).

## What the player sees now

- Every device page but the Overview is one glass across the screen: Recipe, Solids, Connections, Outlets, Datasheet, Performance. No page draws a `DeviceColumn` beside a glass any more.
- A heat side's controls (side switch, Control, Target, Set point or By hand, low limit, what acts, Check lines) sit on its Overview under Readings, before the Integrity and Trim groups (`HeatControlColumn.overview`, `DeviceColumn.beforeWall`). The Control tab is gone, with its tour and its texts.
- A one-block reservoir's or a cooling tower basin's blanketing and safety valves sit on its Overview the same way (`VesselOverview.accessories`), as a drum's already did. The Accessory tab is gone.
- A device with no Overview family of its own (a turbine or a heat side whose structure is not found) takes the fallback family once data arrives (`ProcessOverviewData.any`), so every device has an Overview; the old contents fallback (`buildContents`, `renderContents`) is deleted.
- Recipe (`DeviceTour.recipe`, shared by the screen, its tour and the render): Load and New mixture at y 80, the search beside them where its hint ("Add component: type to search") fits whole, else on the line under them (at 320 × 240, where one row shows and the rest scroll); a row's amount, share and × key from the right, so the share no longer runs into the × key. Solids: the solid fraction at y 80 to 110, the grades from y 130.

## Code

| Part | Change |
| --- | --- |
| `FluidDeviceScreen` | `Page` without CONTROL and ACCESSORY; `fullGlass()` = every page but the Overview; `overviewAction` routes `trim:` keys, control keys and device keys; `heatControls`, `deviceRows`, `paneRows`; the old door's branches, the Control page, the flowsheet helpers, `renderAccessory`, `buildContents`, `renderContents` and `side()` deleted (2160 lines, was 2410) |
| `HeatControlColumn` | `overview` added; `columns` (layout C) removed, `Columns` private |
| `DeviceColumn` | `beforeWall` added |
| `FluidGuiLayout` | `control`, `ControlSlots`, `SPLIT_MIN` removed |
| `ProcessOverviewData` | `any(kind)`; TURBINE maps to EXPANDER |
| `DeviceTour`, `tours.json` | no control or accessory stops; the frame without the legend; the recipe stops at their new places |
| `en_us.json` | the control and accessory tours removed; heat.6 and still_condenser.4 reworded; 10 keys without a user removed (`fluid.control`, `.control.hint`, `.accessory`, `.accessory.hint`, `.legend.in_place`, `.legend.misplaced`, `.legend.missing`, `.stream.contents`, `.stream.hint`, `.stream.empty`) |
| `tools/heat-gui-renders` | `GuiPrototypes`' old-door device pages deleted (pump, compressor, generator, tank, pipe, valve, valve sensor, pump readings, dense, plunger, separator, separation, converter, integrity, drum accessory, relief valve, the still's and the flare's pages); `DoorRemovalPrototypes` draws the Recipe and Solids pages; `ProcessEquipmentOverviewRender` and `ExchangerOverviewPrototypes` draw the heat controls and the reservoir's valves; `HeatDiagramRender` keeps the drawings only |

## Checks

- Gates, all passed, no failures: `HeatControlColumnTest` 10, `DeviceTourTest` 7, `FluidGuiConsistencyTest` 9, `DeviceColumnTest` 16, `KitLayoutTest` 22, `ProcessOverviewDataTest` 4, `ExchangerOverviewDataTest` 3, `TourLayoutTest` 2, `HelpCoverageTest` 6, `GuideCoverageTest` 12, `PhotoCoverageTest` 1, `TutorialTextTest` 6, `DrawCallTest` 8, `HeatDiagramTest` 5. After the Recipe fix: `DeviceTourTest` 8 (a new sweep of the Recipe places at every width from 300 to 790) and `HelpCoverageTest` 6 pass.
- `HeatControlColumnTest` sweeps the Overview placement at every width from 300 to 790 in steps of 7: texts whole, widgets at least 40 px, plates in one line, boxes in line.
- Renders, both themes, 464 × 254 and 320 × 240: kettle and reservoir Overviews (the kettle also scrolled to its Control group, `-Dfocus=Control`), the built exchanger's Overview, Recipe and Solids (`tmp/old-gui/built/`).
- Not run: `LanguageFilesTest` and `UnitTextTest` (they wait for the translation commit). `affected.mjs select` names 237 classes for this change (the `en_us.json` fan-out); those are the final lane's.

## Departures from the plan

- Step 2 (the full-glass tables in Minecraft-free builders) is not done. The Recipe, Solids, Outlets and Connections tables are still drawn in `FluidDeviceScreen`; `DoorRemovalPrototypes` mirrors their places, it does not run them.
- Step 4: `ProcessOverviewData.of` stays partial (making it total broke the generator and kettle detection, which test it for null). The fallback is `any(kind)`, used only where the screen picks an Overview family.

## Losses and limits

- The Control tab's flowsheet with its per-part line check (the legend's in place, misplaced and missing colours, and its hover) is gone. Check lines and the lines' note stay in the controls.
- A kettle's Overview pane is 503 px tall in a 127 px view at 464 × 254: the controls are reached by scrolling.
- Seen only in renders. The tab list, the Apply path, the hover and the scroll wiring are seen only in game; one in-game check is offered.
- `DesalterPrototypes` and `SimulatorPrototypes` still draw a door beside a glass: those are the desalter's and the simulator's screens, not the device screen.
