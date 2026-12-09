# Boiler revision: build review

## GUI two-line labels (branch `claude/gui-two-line-labels-09136a`)

Owner, 2026-12-09: "Put text in 2 lines when you can, this applies to all gui" (decision table in `README.md`).

### What changed

- `Column.place` decides beside or above for each `Field`, `Reading` and `Setting`, not once per group. A label stands
  beside its box in at most two lines, words whole, where it fits; otherwise it goes above its box, alone. Boxes keep
  their one x (`boxX`) and units their one place in every row.
- Ratio units break at the slash by default. `STANDARD_UNITS` and `Group`'s four-argument form now wrap. A ratio unit
  wider than its place breaks at its slash beside the box (mg/kg, µS/cm, kg/m², m²K/kW, and kmol/min in the game font).
  A unit that cannot break that way is still the label's last line. `Group(..., wrapUnits=false)` keeps a unit whole.
- Gauges keep their group rule (all beside or all above their bars), so every bar of a group starts at one x.
- `BoilerColumn.aligned` gives the boiler pane the vessel Overviews' one 24 px place (`VesselOverview.alignedUnits`)
  in place of its own 36 px `UNIT_WIDTH`. Each label gains 12 px of share. The boiler pane and the overviews now share
  one rule.
- Wide places kept: `VesselOverview` 24 px (in the tests' 6 px font, kmol and /min need 24), `OperationColumn` 50 px
  (no label above in any operation sheet), `DcsStreamDetails` (a fragment-sized place that already wraps).
- `GuiPrototypes -Dsheets` prints each sheet's name before it renders. The sweep reads that output.

### Sweep

Method: every `GuiPrototypes` sheet (296 sheets, light and dark, opened and scrolled) was rendered with a copy of
`Column` placed first on the class path. That copy prints every label placed above its box (scratch in
`tmp/gui-two-line-labels/`, not committed). Distinct (sheet, label, width) above-labels: 1988 before, 1218 after.
`HeatDiagramRender` places no label above, before or after.

Remaining above-labels at the design size (464 by 254, or the wider sheets). Each holds a word wider than its share, or
needs three lines in it:

| Screen (sheets) | Labels above | Why |
|---|---|---|
| Boiler and vessel Overviews (`vessel-overview-built-*`) | Drum pressure set, Dissolved solids target, Drum temperature, High pressure alarm, Metal temperature, Conductivity, Temperature, Corrosion allowance left, Aqueous phase in oil, Oil in aqueous phase | Readings pane 152 px: 55 px of share with the bar, 67 px without |
| Furnace, cooling, exchanger, boundary, process-equipment Overviews | Long temperature labels ("Convection outlet temperature", "Radiant temperature set", "Outlet temperature set", "Temperature"), "Through-flow rate", "Clean conductance remaining", "Time to trim failure", "Rated speed fraction" | The same 152 px pane |
| Desalter page (`desalter-*-464x254`) | Aqueous phase in oil, Oil in aqueous phase, Temperature | The same pane width |
| Column calculator, pump duty table | Banks, Cooler shells, Shells, Trim shells (stepped settings); Temperature | The steppers take 32 px of the share |
| Assembly condenser specs | Diameter | 42 px word in a 38 px share |
| Drum overview prototypes (`drum-overview-*`, not shipped) | Pressures, Set pressure, Relieving, Discharge | Prototype panes |

At 320 by 240 (the `-minimum`, `-320x240`, `-304x224` sheets), most overview labels stay above. The compact readings
pane is 124 px: 39 px of share at 116 px inside. The per-family counts are in `tmp/gui-two-line-labels/remaining.md`.

Open to the owner: making the overview readings pane 170 px at 464 (composition card 172 to 154 px) puts every
boiler Controls and Drum label beside its box (render `tmp/gui-two-line-labels/exp/vessel-overview-built-boiler-fired.png`).
The cost is that the composition card's phase pills wrap ("Aqueous phase 99.7%" goes onto two lines). Not built;
asked of the main thread.

### Gates

- `DeviceColumnTest.assertInLine` (used by 15 builder gates) checks two things. Each unit line fits its place after the
  box. Each label stands beside its box exactly where it fits there in two lines, words whole, and never in more than
  two lines beside it.
- `KitLayoutTest`: `aGroupsLabelsStandAllBesideTheirBoxesOrAllAbove` became
  `aLabelStandsBesideItsBoxInTwoLinesElseAboveItAlone`. The short neighbour of a label above now stays beside (row
  height 36 to 24, box y 12 to 0). In the stepped-setting case, "Set" beside "Regenerator" stays beside (36 to 24).
  The 50 px case: at 140 px only "Reboiler energy" stands above; "Feed flow" stood above before.
- `BoilerColumnTest`: the 36 px unit check became a check that unit lines fit their place and that no label stands
  beside its box in three lines.
- `SimulatorColumnsTest.assertFits`: unit lines in their place, instead of the whole unit within `Column.UNIT`.

Tests (`affected.mjs select --since a2aca39d3`, no FULL): run 1 was 319 PICK filters (test, holdGates,
equipmentGates; `LanguageFilesTest` and `UnitTextTest` left out). 1366 tests ran and 13 failed, all on the old
whole-unit checks above. After the fixes, run 2 reran the 23 gate classes that use the changed helpers: 226 tests,
0 failures.

### Renders

`tmp/gui-two-line-labels/key/` (before and after, light and dark, opened and scrolled): the boiler page at 464 by 254
and 304 by 224, a drum overview at both sizes, the steam kettle constructor, the vessel datasheet dialog, the assembly
condenser specs, the exchanger and furnace overviews. Full sets: `before/all/`, `after/all/`. No text is cut. Boxes
and units stand in line on every sheet looked at.

### Commits

- `491f4373a` GUI kit: each label beside its box in two lines where it fits, ratio units broken at the slash.
- The documents commit that follows it.
