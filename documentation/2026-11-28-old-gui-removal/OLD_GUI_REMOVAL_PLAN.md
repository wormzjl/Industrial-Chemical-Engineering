# Old device door removal: plan

The owner, 2026-11-28: "remove the old guis", answered "Everything old": rebuild the side tabs (Control, Outlets, Connections, Composition, Accessory) in the new style and delete the old door completely, as a GUI batch of its own.

## What "the old door" is

`FluidDeviceScreen` draws every page that is not an Overview and not full glass with the old door:

- a `DeviceColumn` from x 10 to `FluidGuiLayout.side`, with a divider, and the page's table on a glass beside it;
- `buildDevice`'s second branch, the `!fullGlass()` block in `renderLabels`, the `side()` arms of `tableX` and `pageWell`;
- the Overview fallback for a device with no Overview family: `buildContents` and `renderContents`.

What stays: `DeviceColumn`, `KitDoor` and `buildDevice`'s first branch. They are the new Overview's left pane.

## Inventory: who reaches an old-door page (read from the code)

| Page | Reached by | Drawn by | Form |
| --- | --- | --- | --- |
| Datasheet | drum, tank, sphere (`vesselOverview`); stacks, intakes, hopper, outfall, generator, void (`boundaryKind`): `fullDatasheet()` leaves them out | `renderDatasheet` beside the door | Port: full glass for every device |
| Outlets | a one-block reservoir (process Overview RESERVOIR) | `renderOutlets` | Port: full glass |
| Connections | a pipe with more than one connection | `renderConnections` | Port: full glass |
| Accessory | a one-block reservoir or a cooling tower's basin with a blanketing or relief valve, when fewer than 4 tabs | `renderAccessory`, `accessoryRows` | Port: into the Overview's left pane under Readings, as `VesselOverview.accessories` does for a drum; the tab goes |
| Recipe, Solids | an editable fluid generator | `buildComposition`, `buildSolids`, `renderComposition` | Owner pick (below) |
| Control | heat sides with a Control tab: exchangers, kettles, stills (not the air cooler or fired heater, whose controls are on their Overview) | `buildControl`, `HeatControlColumn`, `HeatFlowsheet` (glass left, columns right; not the `DeviceColumn` door) | Owner pick (below) |
| Overview fallback | a TURBINE or HEAT_SIDE whose structure is not found (`ProcessOverviewData.of(kind)` returns null); before the first delivery | `buildContents`, `renderContents` | Port: `ProcessOverviewData.of` maps every device kind (a test over `TopologyCompiler.Kind`), so the fallback is deleted |

Not in scope: `VesselScreen`'s datasheet dialog (a dialog with Done and Apply, not the device door).

## Open choices (pick board `tmp/old-gui/pick.html`, sheets by `GuiPrototypes -Donly=door-removal`)

Control:

- A: the controls on the Overview under Readings, no Control tab. A kettle's pane is 503 px in a 127 px view.
- B: a Control tab in the Overview's frame: the control column at the left, the flowsheet glass across the rest.
- C: a Control tab of layout C's two columns across the page, no drawing; one shared bar.

Recipe and Solids:

- A: two full-glass tabs, as a Datasheet.
- B: one Recipe tab: the Load and New keys and the solids' share on the door, both tables on the glass. The Solids tab goes.
- C: a dialog from an Edit key on the Overview's outlet card; the screen is Overview only.

## Picks

The owner, 2026-11-28: "A A": Control A (the controls on the Overview, no Control tab) and Recipe A (two full-glass tabs).

## Build

0. Control A (package 1, built): `HeatControlColumn.overview` places a side's controls under its readings, before its wall group; the screen's kettle, still, prime mover and exchanger panes use it; the Control tab, its tour and its tour texts are gone; Apply on an exchanger's Overview sends its trim and its side's control, each where drafted. The Control page's code is left for the deletion sweep (step 4).

Steps 1, 3 to 7 built 2026-11-28; step 2 not done, step 4 by `ProcessOverviewData.any` ([OLD_GUI_REMOVAL_REVIEW.md](OLD_GUI_REMOVAL_REVIEW.md)).
1. `fullGlass()` holds for every page but the Overview.
2. The full-glass pages' tables in Minecraft-free builders, so the gates and the renders draw what ships: the outlets, the connections and the recipe tables.
3. The Accessory settings in the reservoir's and the cooling tower's Overview rows; `Page.ACCESSORY` deleted with its tab, `accessoryRows` kept only for the safety valve's Overview.
4. `ProcessOverviewData.of(kind)` total over device kinds; `buildContents`, `renderContents` and the old door's branches deleted.
5. The stale prototype pages deleted: `fluid-pump`, `fluid-compressor`, `fluid-generator`, `fluid-tank`, `fluid-pipe`, `fluid-valve*`, `pump-readings-*`, `dense-*`, `integrity-*`, `fluid-drum-accessory*`, `fluid-pipe-psv`; the shipped pages rendered in their place.
6. Texts: keys left without a user removed (searched in `src` and `tools` first), `en_us.json` only.
7. Gates: `DeviceColumnTest`, `FluidGuiConsistencyTest`, `KitLayoutTest`, `HeatControlColumnTest` and the tests `affected.mjs select` names; renders at 464 × 254 and 320 × 240, both themes, scrolled ends.

## Sequencing

`FluidDeviceScreen` is a hot file of the client lane (`COLLABORATION.md`). `claude/port-lines-and-desalter-unit-211126` and this branch also change it. The build branches from this branch's tip, after the port-lines batch's screen changes land or with the owner's word on who holds the file.

## What the checks will not cover

The renders redraw layouts from the builders; they do not run `FluidDeviceScreen`. The tab list, the Apply path, hover and scroll wiring are seen only in game: one in-game check is offered at the end.
