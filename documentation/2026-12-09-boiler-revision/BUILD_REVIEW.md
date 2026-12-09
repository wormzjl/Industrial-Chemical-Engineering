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

At 320 by 240 (the `-minimum`, `-320x240`, `-304x224` sheets), most labels stay above. The compact overview readings
tab is 124 px wide: 116 px inside its group, 39 px of share. The device pages' side column (`FluidGuiLayout.side`)
stands at its 120 px floor: 25 px of share on the substation page. Widening that column would move the shared frame of
every device page, so it was left as it is. Labels above at 320 by 240:

| Screen (sheets) | Labels above at 320 by 240 |
|---|---|
| boundary-overview-built | Exit temperature, Exit velocity, Gas released, Smoke, Solids released |
| cooling-overview-built | Actual fan speed, Basin temperature, Blowdown, Blowdown target, Cooled temperature, Dissolved solids, Evaporation, Fan power, Fouling resistance, Inlet pressure, Inlet temperature, Makeup, Outlet flow, Outlet temperature, Outlet temperature set, Pressure drop, Target temperature |
| desalter-gassing-320x240 | Aqueous phase in oil, Bottom pressure, Corrosion, Corrosion rate, Discharge, Energy, Interface, Interface set, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Temperature, Time to failure, Top pressure |
| desalter-no-field | Aqueous phase in oil, Bottom pressure, Corrosion, Corrosion rate, Discharge, Energy, Interface, Interface set, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Temperature, Time to failure, Top pressure |
| desalter-no-wash | Aqueous phase in oil, Bottom pressure, Corrosion, Corrosion rate, Discharge, Energy, Interface, Interface set, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Temperature, Time to failure, Top pressure |
| desalter-nothing-entered | Aqueous phase in oil, Bottom pressure, Corrosion, Corrosion rate, Discharge, Energy, Interface, Interface set, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Temperature, Time to failure, Top pressure |
| desalter-running-320x240 | Aqueous phase in oil, Bottom pressure, Corrosion, Corrosion rate, Discharge, Energy, Interface, Interface set, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Temperature, Time to failure, Top pressure |
| drum-overview-accessories | Bottom pressure, Discharge, Rate, Relieving, Set pressure, Temperature, Top pressure, Used |
| exchanger-overview-built | Branch flow, Flow share, Inlet temperature, Mixed outlet temperature, Outlet temperature, Pressure drop, Tube temperature set |
| furnace-overview-built | Actual firing, Combustion fan power, Convection absorbed, Convection coil, Convection flow, Convection inlet temperature, Convection outlet temperature, Corrosion allowance left, Firing load, Fuel buffer, Fuel mass flow, Radiant absorbed, Radiant coil, Radiant duty limit, Radiant flow, Radiant inlet temperature, Radiant outlet temperature, Radiant temperature set |
| process-equipment-overview | Available shaft power, Booked, Clean conductance remaining, Delivered shaft power, Discharge, Discharge pressure, Discharge target, Exhaust flow, Exhaust temperature, Forge high, Forge low, Fouling resistance, Fuel flow, Fuel heat, Fuel supply, Health, Hydraulic efficiency, Minimum outlet temperature, Outlet temperature, Power, Pressure, Process high, Process low, Protected pressure, Rated, Rated speed fraction, Reflux ratio, Relieving, Set pressure, Speed, Stack, Steam coil, Temperature, Through-flow rate, Time to trim failure, Top pressure, Valve trim health |
| substation-630-discharging | Charge, Power, Stored energy |
| substation-charging-304x224 | Charge, Power, Stored energy |
| substation-empty-304x224 | Charge, Power, Stored energy |
| substation-waiting-304x224 | Charge, Power, Stored energy |
| vessel-overview-built | Aqueous phase in oil, Blowdown, Bottom pressure, Conductivity, Corrosion, Corrosion allowance left, Corrosion rate, Delivery pressure, Discharge, Dissolved solids, Dissolved solids target, Drum pressure, Drum pressure set, Drum temperature, Energy, Feed water, Firing, Firing limit, Fouling resistance, Hardness, High pressure alarm, Interface, Interface set, Liquid in gas, Metal temperature, Oil in aqueous phase, Pressure set, Relieving, Set pressure, Steam, Stored energy, Temperature, Time to failure, Top pressure |

Not fixed by layout, and why:

- Assembly condenser specs, "Diameter": the specs column is 114 px, so the 42 px word gets a 38 px share. The
  assembly's glass and parts list take the rest of the 464 px door.
- Column calculator and pump duty table: the stepped settings ("Banks", "Shells", "Cooler shells", "Trim shells") and
  "Temperature". The calculator's three fixed columns leave 124 px each, and the steppers take 32 px of the share.
- Overviews at 464 by 254: the readings pane. See the open choice below.

Open to the owner: the overview readings pane width at 464 by 254. Stepped widths, with the boiler labels still above
at each:

| Readings pane | Boiler labels above |
|---|---|
| 152 px (built) | Drum pressure set, Dissolved solids target, Drum temperature, High pressure alarm, Metal temperature, Conductivity, Corrosion allowance left |
| 158 px | 8 labels across the boiler and drum sheets |
| 162 and 164 px | Drum pressure set, High pressure alarm, Corrosion allowance left, Oil in aqueous phase |
| 166 px | High pressure alarm, Corrosion allowance left |
| 168 px | High pressure alarm |
| 170 px | none |

At 170 px, design-size above-labels across every overview family drop from 85 to 12. The composition card narrows
from 172 to 154 px:

- its component table stacks (each name on its own line, the values under it);
- the "Whole stream" and "Vapor" pills stack;
- a long phase pill wraps;
- `VesselOverviewTest.compositionGetsTheLargestPaneAndCompactControlsDoNotCoverIt` fails, because that rule requires
  the composition card to be wider than the readings pane.

Not committed. The change is in `tmp/gui-two-line-labels/option-b-readings-170.patch`; renders are in
`exp-170-all/` and `furnace-compare.png`. Until the owner chooses, the done item "the boiler page's Controls and Drum
labels beside their boxes" is met only for "Delivery pressure" and "Firing limit" at 464 by 254.

Seen on the renders: a label above its box directly under a two-line label beside the box reads like a third line
of that label (boiler "Drum pressure set" under "Delivery pressure"; exchanger design "Support" under "Tube length").
A small lead gap above a label that stands above its box would separate them. This is not built.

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
