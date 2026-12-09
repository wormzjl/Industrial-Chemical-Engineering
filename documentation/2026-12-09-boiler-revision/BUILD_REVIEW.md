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

Owner's choice (2026-12-09): A. The overview readings pane stays at 152 px, and the 170 px option is dropped. At
464 by 254 the boiler's long labels (Drum pressure set, Dissolved solids target, Drum temperature, High pressure alarm,
Metal temperature, Conductivity, Corrosion allowance left) stand above their boxes. That is what the per-label rule
gives at this pane width.

A label above its box directly under a two-line label beside its box read like a third line of that label (boiler
"Drum pressure set" under "Delivery pressure"; exchanger design "Support" under "Tube length"). Built on the owner's
word: `Column.ABOVE_GAP`, 4 px. A label that stands above its box starts 4 px lower when the row just before it
has its label beside its box. There is no gap over a group's first row, between two labels above, or over a label
beside. The decision rests only on the labels and the width, so no widget moves as values change.
`KitLayoutTest.aLabelStandsBesideItsBoxInTwoLinesElseAboveItAlone` holds the gap and the three cases without it.
Renders: `tmp/gui-two-line-labels/after-gap/` (the boiler page and the firing furnace, 464 by 254 and 304 by 224, both
themes). Tests (`select --since d04f6bf55`, 319 PICK filters, no FULL): test 1366, holdGates 42, equipmentGates 31,
0 failures.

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
- `5f886f56a`, `d04f6bf55` documents: the sweep, the pane width options.
- The gap commit: `Column.ABOVE_GAP`, its gate, this record.

## M verification (branch `claude/boiler-m-verify-4b3709`)

Selection: `select --since f034be1b7` at `b836ee82c`, 789 PICK lines (`LanguageFilesTest`, `UnitTextTest` left out), run once at `e7b1e2e90`.

| Task | Tests | Failed |
|---|---|---|
| test | 3437 | 1 (type b) |
| holdGates | 61 | 0 |
| equipmentGates | 434 | 6 (2 type a, 1 golden table, 3 type b) |

Layout revisions in the new table: SHELL_BOILER 3, KETTLE 3, BATCH_STILL 5. No "layout revision did not rise" failure.

### Moved nozzles

Pipe cells are `x,y,z` in the shape's box (y up, a negative cell outside the box). Shapes whose `pipes` column changed:

| Shape | Pipes old | Pipes new | Box old → new | Shell / interior old → new |
|---|---|---|---|---|
| SHELL_BOILER D1.2 (L3 → L4, the one-dimension length) | `1,3,1` `1,3,3` `1,-1,3` | `1,4,2` `1,4,4` `3,1,5` | 3 7 5 → 3 7 7 | 41 / 0 → 46 / 0 |
| SHELL_BOILER D2.6 L6 | `1,4,1` `1,4,4` `1,-1,6` | `1,5,2` `1,5,5` `4,1,7` | 3 10 9 → 4 10 10 | 105 / 6 → 99 / 6 |
| SHELL_BOILER D3.8 L9 | `2,6,1` `2,6,5` `2,-1,9` | `2,7,2` `2,7,6` `5,1,10` | 5 13 12 → 5 13 13 | 258 / 54 → 237 / 54 |
| KETTLE D1.25 L4 | `1,4,1` `1,1,1` `1,0,3` `1,5,4` `1,2,8` | `1,4,1` `1,0,1` `1,0,3` `1,5,4` `1,2,8` | 3 5 8 → 3 5 8 | 57 / 0 → 58 / 0 |
| KETTLE D2.0 L6 | `2,5,1` `2,1,1` `2,0,4` `2,6,5` `2,2,10` | `2,5,1` `2,0,1` `2,0,4` `2,6,5` `2,2,10` | 5 6 10 → 5 6 10 | 141 / 13 → 142 / 13 (12 before `449211924`) |

The pipe order is the nozzle order (read from the designs): boiler FEEDWATER, VAPOUR_OUTLET, DRAIN; kettle TUBE_INLET, TUBE_OUTLET, FEED, VAPOUR_OUTLET, LIQUID_OUTLET.

- Boiler: feed and steam one block taller (y + 1), as planned. The blowdown left the underside (`y = -1`) for the cell past the +x face at y = 1 (1.5 m), as planned.
- **Outside the list, boiler:** every boiler nozzle also moves z + 1, and the box grows one block in z at the same length (D2.6, D3.8; D1.2 grows two blocks with its length 3 → 4). The shell sits one block further back in the box, so placed boilers keep their pipes only if the frame shift is meant. D2.6 also grows one block in x, where the blowdown valve stands clear of the shell.
- **Not covered:** the fuel line on the burner's -x flank. The table records only the default solid-fired boilers, which have no FUEL nozzle.
- Kettle: the channel's TUBE_OUTLET drops one block with the bundle (y 1 → 0) at D1.25 and D2.0. **The TUBE_INLET stays** (y 4 and y 5), and so do the shell's nozzles. D0.5 keeps every cell, and only its revision rises. The brief expected both tube nozzles to drop. The main thread should confirm that the inlet is meant to stay.
- **Outside the list, still:** no cells were added. All six recorded stills keep their box, cell counts, stamp and pipes, and only the revision rises 4 → 5. The feeder and ash chute are drawn inside the existing cells, and the revision rise refreshes placed stills for no layout change.

### Failures

| Test | Class | What |
|---|---|---|
| `EquipmentLayoutGoldenTest.everyLayoutIsTheRecordedOne` | table | The new table is copied in. It passes on rerun. |
| `ProcessUnitTest.nozzlesFaceWhereTheirFluidGoes` | a | The SHELL_BOILER DRAIN now faces `0+` (the blowdown on the +x side). |
| `ProcessUnitTest.aStillNamesItsAnimatedParts` | a | The solid still adds the `item_inlet` mark (the feeder's intake mouth). |
| `DeterministicMathSourceTest.fluidSourcesCallNoNonCorrectlyRoundedMathFunction` | b | `Math.sin`/`cos` in `KettleDesign.eccentricCone` (145-146) and in the `ShellBoilerDesign` handwheel (240). |
| `ProcessUnitTest.designsShareOnlyTheKit` | b | `KettleDesign` uses `ShellBoilerDesign` and `DesalterDesign`, and `ShellBoilerDesign` uses `DesalterDesign` (the valve helpers). |
| `EquipmentShapeCompatTest.aKettlesServiceIsSavedByNameAndIsNoPartOfTheLayout` | b → a | The steam kettle's stamp differs from the reboiler's. Read: in steam service the blowdown line runs one block further for its valve, so the service is now part of the layout. The main thread decided that it is, and the test is renamed `…IsPartOfTheLayout`: the stamps differ, and the revision and nozzle roles are equal. |
| `ShapeRasterizerTest.interiorIsSealedByTheShell` | b | KETTLE D2.0 L10 EAST: interior cell 11,3,2 touches the outside. The left-out `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe` shows the same at D2.0 L6 (cell 2,3,2). Candidate: the bundle on the shell's bottom, or the cone's cells. |

The rerun of `ProcessUnitTest` also ran its left-out tests. After the main thread's fixes (`449211924`, merged here), the four that failed were run once on main (`34fe76e29`, scratch worktree, since removed) as a baseline:

| Left-out test | On main | After M and its fixes | Label |
|---|---|---|---|
| `everyNozzleNeckAtItsLargestStandsClear` | fails: GRATE_BOILER 6.5 to 11.5 m FEEDWATER, STIRRED_REACTOR 3.2 m VAPOUR_OUTLET | the same, **plus every SHELL_BOILER size 1.2 to 3.8 m: FEEDWATER and DRAIN, VAPOUR_OUTLET from 1.8 m** | the SHELL_BOILER rows were new with M; **fixed in `02f853463`** (the port valves are their nozzles' own lines), and they pass after the merge. The rest is old |
| `aColumnNozzleTakesTheLargestPipeItsPlaceClears` | fails: the 3.0 m column's REFLUX missing | the same | old |
| `everyNozzleLeavesAFreeBlockForItsPipe` | fails: MOTOR 1400 max axis 0 | the same (the kettle leak is gone after the fix) | old |
| `everyUnitsDecksAreWalkedAndLaddersClimbed` | fails: FLUID_CONVERTER 4.0 m climb from 0.15 | the same | old |

By `rules/measurement.md`, a listed test that fails leaves the list. That is the main thread's call.

**Golden table after the fixes:** the KETTLE rows were restored from `e7b1e2e90`, and the table was regenerated on the merged tree and copied in. KETTLE D2.0 L6 now reads interior 13 again (stamp `a463b82a071e7e07`); no other row changed. `EquipmentLayoutGoldenTest` passes.

### GameTests

`runFluidGameTestServer -PfluidGameTestRunId=boiler-m-verify -PfluidGameTestBatches=shell-boiler,still-unloaded-fuel,kettle-steam` on a fresh world: all 3 required tests passed. The log repeats `fluid_presentation device=32 status=FAILED` (the view could not be presented at its bucket), which this run does not judge as old or new. A second fresh world (`boiler-m-verify-2`) ran `socket-every-equipment` (places every kind, the still and boiler included) and `kettle-steam-later`: 2 of 2 required tests passed. The `icheme_review` worlds that place a kettle are hand-review worlds and were not run.

### After the design fixes

`449211924` merged. Rerun by name: `DeterministicMathSourceTest`, `EquipmentShapeCompatTest`, `ShapeRasterizerTest`, `BoilerPortPlacesTest` and `EquipmentLayoutGoldenTest` pass, as do the selected `ProcessUnitTest` methods (123 tests; the only failures are the four left-out ones above). The design fixes resolve type (b) items 1 to 4. `02f853463` merged next: the same classes rerun, and the SHELL_BOILER neck rows pass. The four left-out failures match the main baseline row for row: on main before the batch (read; candidate `3bb0fd25a`, the handrail collision, not traced). The regenerated golden table equals the committed one, and `EquipmentLayoutGoldenTest` passes. No type (b) item is open.

### Commits

- `010586d6d` the golden layout table; the two type (a) test updates.
- `99e38d31d` this section; a follow-up commit: the left-out table, the golden-table note, the second GameTest run, the boiler-face comment.
- `264eb1b3c` the compat test after the main thread's layout decision; the regenerated golden table.
- `5e5a1a978` the kettle 2.0 counts; the `02f853463` merge; this record.
