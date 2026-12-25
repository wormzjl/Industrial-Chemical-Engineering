# 2026-12-25 test world colours

The owner: "Equipment & lines in the test world needs to be colored base on their function."

Status: built on `claude/suspicious-shtern-64301f`, after the model fixes. Merged 2026-12-25 (0.44.13).
Final lane: not run (a fix patch whose affected tests all passed). No text, save format or flow changed; tutorial: no change.

Every plant was light silver with light grey lines. Now each line has the colour of what it carries and each equipment the
colour of what it does, in both test worlds and the control yard. The code is in
[test-worlds.md](../reference/code-guide/test-worlds.md#colours).

## Choices open to veto

- Every colour but the vessels' silver is one of the paint page's swatches, so a player can match a line to the plant's.
- Water green, oil brown, gas yellow follow BS 1710 and GB 7231; hydrogen is red as on its cylinders. Steam is white: the
  codes' silver grey reads as bare pipe.
- Columns and drums keep the silver the owner chose on 2026-12-11. Exchangers are green and share it with water.
- Fired heaters and boilers are grey aluminium, the owner's pick of six finishes: the first oxide red "looks a bit off".
- Only a new world is painted: a world already built keeps its paint.

## Code areas

`testworld/Service` (new), `PlantBuilder` (`services`, `paint`, `lay`), `CrudeUnitPlant.Rig` (`laid`, `line`), `HydroUnitRig`,
the three units' rigs, `ControlExamples`.

## History

- 2026-12-25: built. Checked by building both worlds on a headless server and reading back each pipe's paint: all 6,605 pipes
  of the units and the yard carry a service colour and no line name was unknown. Renders of the five units from the same
  dump. `ServiceTest` is new. The 131 affected picks and the GameTest `refinery-pipe-paint` pass. No client check.
- 2026-12-25: fired heaters and boilers from oxide red to grey aluminium (owner). `ServiceTest` passes.
- 2026-12-25: merged as 0.44.13.
