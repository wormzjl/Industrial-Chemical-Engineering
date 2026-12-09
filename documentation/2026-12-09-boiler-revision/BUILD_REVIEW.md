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

## Package B: feeder, item ports and ash (branch `claude/boiler-b-feeder-ash-e34f0f`)

Plan D7 and section 2.3. The owner: a solid fire gets an item port that supports automation; each solid fuel has its
own ash share; ash leaves at a dedicated port; the same for the solid still.

### What changed

- **Fuel records** (r2): `ash_fraction`, required, 0 to under 1, with its source in `source`. `SolidFuelCatalog.ash`:
  the record's mass × share, else 0.53 g per MJ of the item's heat (`UNKNOWN_ASH_PER_JOULE`). Energies unchanged
  (`BatchStillTest` 23/23).
- **Slots** (`ItemSlots`): three fuel slots, two ash slots, the pit's ash under one item (kg). It replaces the units'
  `fuelStack` component; `fuelStack()` stays the first fuel slot. `StillUnit.slots`, `BoilerUnit.slots`.
- **Take** (`StillFuelInventory.burn`): the first fuel slot that holds fuel. `AshPit.split`: 10 % fly ash, 90 % into the
  remainder, each 80 kg an `icheme:ash` item. A take whose items the ash slots cannot hold is refused before anything
  moves (`blocked`). `Heaters.refill`'s up to 64 items each meet that check.
- **ASH_FULL**: a solid fire out of heat whose next take is refused raises ASH_FULL in place of NO_FUEL: `Stills.heat`
  (a new `BatchStill.Status.ASH_FULL`, last of the alarms, before DISTILLING), `SolidBoilerHeat.lacked`.
  `EquipmentAlarm.ASH_FULL` is in the still's and the boiler's lists; `BuiltInInputs.boilerAlarms` gives it to SOLID
  only. Key `gui.icheme.control.alarm.ash_full`.
- **Fly ash**: `Releases.ash(position, kg)`, PARTICULATE, never throws. It releases at the top of the still's `flue_top`
  mark, else at the first `stack_top*` mark (the boiler's `stack_top_0`, main thread `979348803`). With neither, it
  releases over the structure's box. Where the cell is not loaded, at the registration's cell.
- **Item ports** (`EquipmentShellBlockEntity.items(side)`): on the feeder inlet's cell, its open face only, the fuel
  slots: insert only, fuel items only. On the ash outlet's cell, its open face only, the ash slots: extract only. No
  other cell or face, and no null side. The old every-face slot (`fuel()`) is gone. `invalidateItemPorts` runs on
  `bindIdentity` and after a boiler's or a still's registration.
- **Load and Take out**: `FluidNetwork.stillFuel` takes `world.stillFuel(identity)` and acts on the first fuel slot as
  before. The page shows the first fuel slot that holds an item (`ViewBuilder`).
- **Ash push** (`FluidWorldAuthority.pushAsh`): every 100 ticks, firing or not, the ash items of each loaded solid fire
  move into the item handler in front of its ash outlet, as far as it takes them. A move wakes the unit. It loads no
  chunk.
- **Drop**: a broken unit drops its fuel and ash items; the remainder under one item is lost with it, as the burning
  item's heat is.
- **Item** `icheme:ash` (model, 16 × 16 grey heap texture, creative tab, `item.icheme.ash`,
  `tutorial.icheme.item.ash.serves`). English only: the hints that said "hoppers feed it on any face" now name the
  feeder and the ash outlet.

### Physics in numbers

| Fuel | Item | Ash an item | To the pit | Fly | Items per ash item |
|---|---|---|---|---|---|
| Coal | 92.6 kg, 2.31 GJ | 9.26 kg | 8.33 kg | 0.93 kg | 9.6 |
| Coal block | 833 kg | 83.3 kg | 75.0 kg | 8.3 kg | 1.07 |
| Charcoal | 24.4 kg | 0.73 kg | 0.66 kg | 0.07 kg | 121 |
| Coke | 50 kg | 5.0 kg | 4.5 kg | 0.5 kg | 17.8 |
| Log | 550 kg | 4.4 kg | 3.96 kg | 0.44 kg | 20.2 |

- Largest boiler (13.3 MW) on coal: 2.55 t/h of coal, 255 kg/h of ash, 230 kg/h to the pit (2.9 items an hour),
  26 kg/h up the stack. Two full ash slots (128 items, 10.2 t) last 44 h with no container at the outlet.
- Mass: ash = fly + 80 × items + the remainder's rise, per take (`SolidFireAshTest`: 1000 coal items, 9.26 t, closed
  to 1e-6 kg; 104 items and 10 kg kept).
- Sources checked (plan: "verify the source"). Coke: a reference metallurgical coke 10.4 % ash, a sample 12.2 % dry,
  foundry coke about 8 %: 10 % stands. Logs: firewood with bark 1.0 % (softwood) to 1.2 % (hardwood) of dry matter
  (COFORD), 0.8 to 1.0 % at 20 % moisture; bark-free stem wood 0.4 %: 0.8 % stands. No change to the plan's figures.

### Moved results

- Fuel records `icheme:coal`, `coal_block`, `charcoal`, `coal_coke`, `logs`: revision r1 to r2. No energy moved.
- `BatchStill.Status`: DISTILLING, BOILING, HEATING, IDLE move one ordinal up (5..8 to 6..9). Their bits are never
  alarms. The still's display packet carries the ordinal; no client reads it (display only: no protocol number).
- Every batch still gains the built-in channel `alarm_ash_full`; a solid boiler gains it too.
- Hoppers on any face of a solid still or boiler no longer feed it: only the feeder inlet's face does (the owner's
  request).
- No solver, junction or lane reference moved.

### Formats

- Fluid facts schema 37, appended behind the optional mark (no new number). On the still's record and the boiler
  unit's, after the first fuel stack: the second and third fuel stacks, the two ash stacks and the pit's kg. Written
  only where the engine owns slots, and then always with the first stack, "" when empty. A record that ends after
  the first stack reads the rest empty. `FORMATS.md` row updated. Corpus image `compat/fluid/schema-37-feeder`:
  the still with three fuel stacks, 71 ash items and 37.5 kg; the boiler with an empty first stack, coal in the second,
  two ash items and 12.5 kg. It is in its own last commit.
- Fuel records: `ash_fraction`, revision r2, schema_version 1.

### Tests

`affected.mjs select --since e7b1e2e90`: no FULL line, but 1275 PICK filters (test 798/803, columnGates 84/88,
equipmentGates 28/45, holdGates 12/12, the regression step due). Every class that loads `MaterialCatalog` reads the
changed fuel records. Without the records (`--since 2eb02b432`) it is still 897 (test 613/803, holdGates 8/12,
equipmentGates 39/45): the engine classes are loaded everywhere. The main thread chose B: the whole selection. Before
that decision, the added and edited classes, and the gates these changes could trip, ran first:

| Run | Classes | Result |
|---|---|---|
| 1 (21 filters, left-out methods out) | BuiltInInputsTest 12, BoilerOperationTest 17, FluidFactsCompatTest 33, SolidFireAshTest 6, StillRuntimeTest 5 (1 skipped); equipmentGates BoilerPortPlacesTest 4 | green; a test JVM then died in HotSpot's C2 compiling the unchanged `Stills::arrive` (`ShouldNotReachHere`, `tmp/package-b/hs_err_pid29732.log`), so two classes gave no result |
| 2 | BatchStillTest 23, EquipmentInfoCoverageTest 7, the corpus test by name | green but the corpus test, which wrote `schema-37-feeder` as designed |
| 3 | the corpus test by name, with the image | green on every image |
| 4 | ReleasesTest 30, StillRuntimeTest's left-out `aLiquidStillThatIsLightingShowsNoFuelAlarm` (the alarm line changed), LayeringTest 3, FormatsTableTest 1, ClientBoundaryTest 3 | green |

New tests: `SolidFireAshTest` (records, validation, split, mass balance, refusal, slots facts with the first-stack
pitfall and a damaged remainder), `BoilerOperationTest.aFullAshPitRaisesAshFullNotNoFuel`,
`FluidFactsCompatTest.aBoilersItemSlotsSurviveBothExactAndFactsOnlyLoads`, the boiler's `alarm_ash_full` channel,
`ReleasesTest.flyAshIsParticulateWhereItRisesAndNeverThrows`.

The whole selection (option B), after merging `claude/boiler-revision` at `02f853463`
(`select --since e7b1e2e90` at `b1aeadd44`, 1298 PICK lines, no FULL; `LanguageFilesTest` and `UnitTextTest` failing
until the translation commit):

| Run | test | holdGates | columnGates | equipmentGates |
|---|---|---|---|---|
| 5: the 1298 lines | 4893 tests, 1 skipped; 2 failed: `TutorialTextTest` (the ash line over 14 words; fixed in `677ba7373`) and `LanguageFilesTest` (the translation commit). 19 classes gave no result: their executor died of `OutOfMemoryError` (heap, "failed reallocation of scalar replaced objects") | 103 tests, green | 450 tests, green | 435 tests; 4 failed in package M's design code (layout golden, kettle service, boiler nozzle faces, still parts), fixed on the batch branch at `214be6826` |
| 6: after the line fix, `select --since b1aeadd44` (354 classes that read `en_us.json`) and the 19 | 356 classes, 2158 tests, green | 54 tests, green | not due | the same 4 failed; the rest green |
| 7: after merging `214be6826`, the failed classes | | | | EquipmentLayoutGoldenTest 6, EquipmentShapeCompatTest 31, ProcessUnitTest 30: green |
| Regression (due) | `fluidSolverRegression -PfluidRegressionMode=exact`: chain-100 max deviation 0 in moles, temperature, phase fraction and flow | | | |
`LanguageFilesTest` and `UnitTextTest` not run (translation commit).

GameTests (`runFluidGameTestServer -PfluidGameTestBatches=still-unloaded-fuel,still-feeder,shell-boiler-ports,shell-boiler`):
4 of 4 passed; after the fly ash assertions, `still-feeder` and `shell-boiler-ports` again 2 of 2; on the merged
tree (`b2dbd5e46`) again 4 of 4 (`shell-boiler` 31.9 mol of steam).
- `still-feeder` (new): the ports' faces and slots. A full pit raises ASH_FULL, not NO_FUEL, and keeps its 3 coal and
  75 kg. A chest at the ash outlet takes the 128 items, the fire takes coal again, the alarm clears, and the pit's
  change is 90 % of the taken coal's ash.
- `still-unloaded-fuel`: now through the feeder inlet's face.
- `shell-boiler-ports` (new): the hopper opens up, the spout down; three and two slots; no other face; the page's
  first slot is the inlet's; `fireTop` is the `stack_top_0` mouth, above the drum (`still-feeder`: the `flue_top`).
- `shell-boiler`: unchanged, 34.8 mol of steam booked.

### Follow-ups

- `FluidWorldAuthority.placeStill`'s refresh rebuilds the `StillUnit` with no account tags. It did so before this
  package, which keeps it. A refreshed still's head and vent tags fall to the default profile. To check.
- Package E's feeder screen reads `ItemSlots` through `world.stillFuel` (five slots: fuel 0 to 2, ash 3 and 4).
- A fuel with a crafting remainder (a lava bucket: 20 000 burn ticks) is accepted at the inlet and leaves its empty
  bucket in its fuel slot. Today's keys reach only the first slot, so a bucket in slot 2 or 3 stays there until
  package E's screen. Options: refuse such items at the inlet; send the remainder out at the ash outlet; leave it to E.
- The page shows the first fuel slot that holds an item. Take out acts on the first slot only, and can answer
  "empty" while the page shows fuel from slot 2 or 3. For E's screen to settle.
- The ash slots' 10.2 t and a remainder kept as a fact suit coal. A wood item of ash would be 44 to 72 kg (plan 2.5,
  approved).
## Package A: holdup and sizing (branch `claude/boiler-a-holdup-d2609a`)

Plan sections 2.1, D1 (constructor side), D2 (physics side), D3. Thread on Opus, high.

### Physics in numbers

Expected (plan 2.1): a fire-tube shell boiler holds water at its normal level of 0.45 to 0.55 of the shell's cylinder,
its steam space 11 to 22 % of the flooded volume, the level 0.80 to 0.88 D. The code held 0.78 of the cylinder: a
2:1-headed drum to 0.65 D with nothing inside.

Built:

- `VesselGeometry`: the form `HORIZONTAL_CYLINDER` (flat ends), and internals: a band `internalsLow` to
  `internalsHigh` in which they take `internalsShare` of the form's volume, evenly over the band's section. `capacity` is
  the form's volume less theirs (the constructor's check extends to it); `volumeAt`, `heightAt`, `planArea` (the slope of
  the volume, `(1 - share)` of the section inside the band) and `vapourSection` count only the fluid's room. Share 0 runs
  today's arithmetic bit for bit.
- The shell boiler (`EquipmentShape.shellBoilerDrum`): a flat cylinder, internals 0 to 0.75 D at 0.522 (0.42 of the
  cylinder). The steam kettle (`HeatSides.kettleDrum`): its drum (the 2:1-headed shell over 0.9 L + 0.3 m, as before)
  with the bundle's band 0.05 to 0.675 Ds at 0.324. The share acts on the drum's whole volume in the band, heads included
  (the simplification of 2.5, applied to the drum's form). The reboiler's pool keeps its volume, no internals.
- `BoilerLaws.level(g)` and `lowLow(g)` replace `LEVEL_SHARE` and `LOW_LOW`: 0.08 D and 0.03 D over the internals' top;
  without internals 0.65 H and half its volume, as before (the same expressions). `levelLow(g)`: LEVEL_LOW stands halfway
  between the two volumes (a choice: in volume, not height; on the shell boiler 0.805 D either way to 1 mm).

| Unit | Flooded | Level | Low-low | Water at level | Steam space |
|---|---|---|---|---|---|
| Shell boiler 2.4 by 6 m | 15.75 m³ (was 30.76) | 0.83 D, 12.69 m³ (was 0.65 D, 21.28) | 0.78 D, 11.32 m³ (was 10.64) | 0.467 of the cylinder | 19.4 % of flooded |
| Shell boiler 1.2 by 4 m | 2.62 m³ | 2.11 m³ | 1.89 m³ | 0.467 | 19.4 % |
| Steam kettle, bundle 1 m (shell 1.5 m), tubes 5 m | 7.23 m³ | 0.755 Ds, 5.49 m³ | 0.705 Ds | | |

Normal level to low-low holds 0.042 of the cylinder: 1.37 m³ on the 2.4 by 6 m boiler.

The overfull rule (2.1): a drum a build before saved (water to 0.78 of the cylinder) re-registers onto the new geometry
(`StructureRegistration`: its spec's geometry differs from its shape's), its water kept. `BoilerTable.closure` holds the
water that does not fit as liquid at saturation, its volume over the capacity; the level law reads it over its set and
plans no feed; the steam takes it down. `BoilerOperationTest.anOverfullSavedDrumIsHeldAsLiquidAndItsSteamTakesItDown`:
the 1.2 by 4 m drum with 3.53 m³ of water at 10 bar on a 0.77 kg/s steam take: no feed while it stands 0.05 m³ or more
over its level, the drum down to its level (2.114 m³, within 0.1 %), where the feed then balances the steam; water and
energy close to 6e-15 and 7e-15; no hold, no account overdrawn.

D2: the kettle's pool reads its bundle's bottom at 0.05 Ds (`HeatSides.kettleBundleBottom`, `PhysicalFluidTopology`
~643), as drawn; it was half the difference, 0.1875 Ds. A reboiler kettle's wetted share (the bundle's section under its
level), by level:

| Level | 0.30 Ds | 0.40 | 0.50 | 0.65 | 0.75 | 0.81 |
|---|---|---|---|---|---|---|
| Old (bottom 0.1875 Ds) | 0.122 | 0.300 | 0.500 | 0.793 | 0.948 | 1 |
| New (bottom 0.05 Ds) | 0.374 | 0.576 | 0.771 | 0.987 | 1 | 1 |

The pool's shape holds its bottom, so a saved pool's state is replaced by an idle pool at its first slice (state, rebuilt).

D1: in steam service the kettle's size row is "Shell diameter", 0.75 to 3.25 m (the seven shells `kettleShell` gives);
the stored size stays the bundle; the tubes follow at `ceil(3.1 shells)`: 3, 4, 5, 7, 8, 9, 10 m. `UnitDesign` gains
service-aware `sizeRow`, `sizeText`, `lengthRow`, `fixedProportions` and `defaultLength`; only `KettleDesign` overrides
them. The constructor sets the tubes on a size step, on a switch to steam service and on a new kind (a switch back keeps
them); the support row moves to the Place group, as on every fixed-proportion design. The simulator's Auto for a steam
kettle and for a column's pumparound kettle draws only those sizes (`ExchangerSizing.steamAuto`). A saved steam kettle
with other tubes loads as it is (no catalog-length check). Renders: `tmp/boiler-a/renders/` (both kettle services, the
boiler sheets).

### Moved results

| Result | Old | New | Bound |
|---|---|---|---|
| Gate 6 (`eachUnpipedNozzleRaisesItsAlarm`, prism 1 m³), LEVEL_LOW tick | 1737 | 3837 | LEVEL_LOW before BOIL_DRY: holds. The alarm stands at 0.75 of the level's volume, was 0.9 |
| Gate 6, BOIL_DRY tick; the trip's water left and steam | 7137; 290.405 kg, 0.593 kg | the same, bit for bit | no internals: the same expressions |
| `BoilerViewTest`, the 2.4 by 6 m drum's level set | 1.56 m (0.65 D) | 1.992 m (0.83 D) | the drum's internals |
| Reboiler kettle wetted share | table above | | the drawn bundle |
| Render tool's boiler sheets (`VesselOverviewRender.drawBoiler`) | a 2:1 drum, fill level 1.56 m | a flat cylinder, fill level 1.99 m | the drum's geometry; package D replaces these sheets |
| `ShellBoilerGameTests`, the empty drum's low-low and the firing's start | 1.33 m³ on the 1.2 by 3 m drum, "about 18 000 ticks" (the comment's estimate) | 1.89 m³ on the 1.2 by 4 m drum (M's length), the firing once the drum holds 1.90 m³ (the world's game time is no measure: tick 18 290 alone, 23 132 after the kettle batches) | the drum fills at its feed bound, 0.49 kg/s on 0.59 MW; passes |
| `KettleSteamGameTests` (the kettle's drum with its bundle) | level 0.718 m³; BOIL_DRY at cycle 2 of 30 | level 0.608 m³; BOIL_DRY at cycles 2 and 30 | the rig's steam swings 0 to 4.8 kg/s; the low-low now stands 0.05 Ds under the level (5 cm on its shell), half its volume before. Passes |

`ProcessOverviewData.inventoryTank` holds no level constant: its pool fill reads the geometry (`heightAt`), so it
honours the internals as it is; a share over 1 (an overfull drum) shows over 100 %.

### Formats

- Fluid facts schema 37, appended behind the vessel geometry record's optional mark: `internalsLow`, `internalsHigh`,
  `internalsShare`, written only where a vessel has internals (absent: none); the form's constant `HORIZONTAL_CYLINDER`
  by name. `FORMATS.md` row in the same commit. Corpus image `compat/fluid/schema-37-internals` (the corpus world's boiler
  on a 1.2 by 4 m shell boiler's drum), in its own last commit; `FluidFactsCompatTest` reads an `internals` property
  (earlier images: none). Thread B also appends to the facts: the images are to be written again after both merge.
- The checkpoint state (57) is unchanged: a vessel with internals is a cut boiler unit, never an island node.
- No layout, wire or protocol change.

### Tests

- `affected.mjs select --since e7b1e2e90` (1120 PICK lines, no FULL; `LanguageFilesTest` and `UnitTextTest` left out),
  run 1: 5209 tests. Mine failed twice (the overfull test's bound too tight, a size text); one test JVM ran out of heap
  and 19 classes did not run.
- After the fixes and the merge of `claude/boiler-revision` (449211924, 02f853463, 979348803): `select --since 9f97d9164`
  (924 lines, no FULL) plus the 19 classes, run 2: 4475 tests, 4 failures, all in M's area and the same as the verify
  thread's on the batch branch: `EquipmentLayoutGoldenTest` (my `build/compat/layouts/layouts.txt` equals its
  `layouts-new3.txt` byte for byte), `EquipmentShapeCompatTest.aKettlesServiceIsSavedByNameAndIsNoPartOfTheLayout`,
  `ProcessUnitTest.nozzlesFaceWhereTheirFluidGoes` and `aStillNamesItsAnimatedParts`. Package A changes no layout.
- `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals` (left out of the lane) by name: green
  with `schema-37-internals`.
- GameTests `-PfluidGameTestBatches=shell-boiler,kettle-steam` on a fresh world: 2 of 2 passed. The log repeats
  `fluid_presentation ... status=FAILED` at `ViewBuilder.boilerView` (80 lines), as the verify thread's run did before
  this package.

### Commits

- `7441fb1d1` vessel internals and the flat cylinder, the facts fields, the FORMATS row.
- `da67b8be1` the drums' holdup, the level rules and their readers, the bundle's bottom, the overfull test.
- `9f97d9164` the steam kettle's one dimension (constructor and sizing).
- `dcfedeb70` test fixes; `5c42fed5c` merge of `claude/boiler-revision`.
- The documents commit (this section, the GameTest's comment).
- `12cf051a8` "facts corpus images", the first `schema-37-internals` (without package B's slots).

### After the merge of A and B (`e05c6a2f2`)

- `claude/boiler-revision` merged in at `e05c6a2f2` (fast-forward). The corpus image `schema-37-internals` written again
  from the merged facts: it holds B's item slots (the boiler's fuel slots, its ash and 12.5 kg in its pit) and the drum's
  internals. `schema-37-feeder` is left as it was. `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals`
  passes on it.
- `select --since 5c42fed5c`: no FULL line; 1292 PICK lines (1294 less `LanguageFilesTest` and `UnitTextTest`). Run:
  holdGates 103 tests, columnGates 450, equipmentGates 392, all green (M's four failures cleared by the merge); test 4894
  tests green, but one test JVM stopped ("Could not complete execution for Gradle Test Executor 22") and the last 19 classes
  (`science.tutorial.cards` to `world.level.block.entity`) did not run. They ran alone after it: green.
- GameTests `shell-boiler`, `shell-boiler-ports`, `kettle-steam`, `kettle-steam-later`: all 4 pass. The shell boiler fires
  with 1.90 m³ in its drum; its comment's tick (18 290) was the world's game time, and is removed.

### Follow-up: the kettle's BOIL_DRY at cycle 30 (diagnosis)

**Expected.** At a steady load the level law holds the drum at its level and the low-low is never reached. A level
controller survives a load step if the band from the level to the low-low holds the step times the feed's response time.

**The test's kettle.** The GameTest builds the smallest kettle: a 0.5 m bundle in a 0.75 m shell. It uses the plain default
length of 2 m (`defaultLength(size)`), not the steam service's 3 m. Read with the classes:

| Tubes | Level | Low-low (0.03 D over the bundle) | Band | Low-low at the bundle's top | Band |
|---|---|---|---|---|---|
| 2 m (the test) | 0.6084 m³ (0.566 m) | 0.5494 m³ (0.529 m) | 0.0589 m³, 37.5 mm, 52 kg | 0.5124 m³ | 0.0960 m³ |
| 3 m (steam default) | 0.8403 m³ | 0.7589 m³ | 0.0814 m³ | 0.7079 m³ | 0.1325 m³ |

The duty is 6.6 MW. It raises 3.3 kg/s of steam (latent heat 2015 kJ/kg at 10.2 bar), so the test's band holds 16 s of
steaming. A cycle is 20 s (100 ticks).

**What the code does (measured: the GameTest logs of this package before the merge of e05c6a2f2, run 1, and after it, run 2).**

1. The steam line passes 2.2 to 3.0 kg/s at 10 to 13 bar. That is less than the duty raises. The steam account backs up and
   the release is capped (`BoilerLaws.release`, room = 2 C S_cap less the account). The pressure passes P_high (11.2 bar) and
   the stream's heat is withdrawn: the duty is 0 for 5 to 6 cycles, up to 23.6 bar. Then the heat returns at full duty.
   The result is a step from 0 to 3.3 kg/s every about 10 cycles (run 1: cycles 8, 18 and 29; run 2: cycles 8, 15 and 27).
   The tubes have no control of their own.
2. Each step meets a feed plan made on the cycle without load, 0.4 to 0.6 kg/s. The first cycle's level falls 0.044 to
   0.063 m³.
3. The next plan is right. It is 3.7 to 4.1 kg/s, the measured outflow plus the correction over 2 C. But the feed line
   delivers 29 to 57 % of it in its first cycle (0.8 to 2.1 kg/s; LEVEL_LOW fires on that shortfall), once 94 % (run 2,
   cycle 28: 3.73 of 3.97 kg/s). It delivers the whole plan in the cycle after (run 1, cycle 20: 3.74 of 3.77 kg/s). The cause of the first cycle's shortfall is not traced. A
   candidate: the feed island's slices booked before the new plan reached it.
4. In total the level falls 0.028 to 0.064 m³ below the level per step. Run 1: at cycle 9 it reached 0.5521 m³, 3 L over
   the low-low; at cycle 30 0.5440 m³, 5 L under it: BOIL_DRY. Run 2: at cycle 9 0.5465 m³, 3 L under it: BOIL_DRY. Both
   runs pass; the test asserts the steam booked, not the alarms.

These are ruled out:

- The level law's overshoot: the decision is dead-beat and equals the outflow.
- Swell and shrink: there is no such model, and the level is the closure's liquid.
- The feed line's capacity: it delivers 3.74 kg/s.

Cycle 2's trip (and run 2's cycle 3) is the start-up. It happens with the old rules and with the new ones. With the old rules the band was 0.359 m³
(half of the 0.718 m³ level), so a step never reached it.

**Proposals.**

- **A, the test only (no rule change).** Size the GameTest's steam line for its duty: `MAX_BORE`, as
  `HeatExchangerReviewWorld` does for its kettle. Build the kettle at its steam default, 3 m. Expected effect: no P_high
  on/off and so no load steps; the level holds at its set after the start-up; band 0.0814 m³. To be checked by the GameTest
  batch.
- **B, a rule option, for the owner.** The low-low at the top of the bundle, as LLWL protects the tubes in a real kettle,
  instead of 0.03 D over it. Band: 0.0960 m³ on the test's kettle. That is 0.032 m³ of margin over the largest fall measured.
  The shell boiler's low-low would move the same way (to the top of its fire tubes, 0.75 D).
- **C, a rule option, for the owner.** The level at 0.12 D over the bundle, and the low-low at 0.03 D. Band 0.1030 m³.
  The drum holds more water at its level (0.6524 m³ against 0.6084 m³).
- **D.** Keep the rules. A real drum without three-element control also trips on a step from no load to full load.

### Follow-up: the feed's first cycle after a step (trace)

**Expected.** The level law's plan, made at cycle tick T, holds for the whole cycle from T to T + C. The feed booked at
T + C is the new plan times C.

**What the code does (read, then measured).**

- The boiler's cycle at T runs only once every port island has committed through T (`BoilerOperation.portsThrough`).
- `BoilerCut.inputThrough` ends the slices of the outlet port islands (steam, blowdown: `p.generator()`) at the unit's
  cycle ticks. It puts no bound on the inlet islands (feed, fuel). The feed island's slice that starts before T can run
  past it.
- `movedAt` then keeps what is committed. An awake island committed past T keeps its slices. A certified island's
  certificate ends where it stands. Its replay is not bounded either: `replayThrough` is the default for a boiler.
- So the part of the cycle from T to the feed island's committed tick runs at the old plan. The delivered feed is
  `old * a + new * (1 - a)`, with `a` = (committed - T) / C.

The trace was measured with a temporary log line in `BoilerOperation.cycle` (since removed) and the kettle-steam batch.
The feed island stood 0 to 80 ticks past T at each cycle. The formula matches the booked feed to four digits:

| Cycle | Ahead at the previous cycle | Old plan | New plan | Predicted | Booked |
|---|---|---|---|---|---|
| 9 | 80 ticks | 0.572 kg/s | 2.745 kg/s | 1.0066 | 1.0066 |
| 19 | 43 ticks | 0 | 3.643 kg/s | 2.0764 | 2.0764 |
| 30 | 60 ticks | 0.394 kg/s | 4.094 kg/s | 1.8742 | 1.8742 |

The new plan acts up to 16 s late in a 20 s cycle. Not a stroke limit, the line's fill or a flow difference: the feed line
delivers 4.29 kg/s when its slice starts at the cycle.

**A defect.** The timing comes from the engine's schedule, not from the physics. It also makes the result depend on how far
an island ran ahead. Mass and energy stay exact: what is booked is what flowed.

**Proposal (stage: the boiler's ports, `BoilerCut`; not built).** Take the cooling tower's form (`TowerCut`):

- `inputThrough` bounds every boiler port island at the unit's next cycle tick, not only the outlets.
- `replayThrough` stops a certified port island's replay at the next cycle that has not run.

`ready` already holds the next slice until the cycle has run. Effect: each plan holds from its own cycle tick.

- At run 2's cycle 9 the feed would be 2.79 kg/s, not 0.81 kg/s: +40 kg, +0.045 m³. The level would stand near 0.59 m³,
  over the low-low (0.5494 m³), with no trip.
- At cycle 30 above: +44 kg, +0.05 m³.

The cost: the feed and fuel islands' slices stop at each cycle tick (at most 100 ticks long) and wait for the cycle, as the
outlets' already do. `DesalterCut.inputThrough` has the same outlet-only bound; its inlets are not traced here.

### Rule D: the real minimum margins, and steam service from the 1.25 m shell

**Decisions.**
- The owner chose D, the real minimum margins (2026-12-09). The low-low stands `max(0.03 D, 50 mm)` over the internals'
  top, and the level stands `max(0.05 D, 100 mm)` over the low-low. Both are clamped to the height.
- The main thread chose option 2 under D, open to the owner's veto. Steam service starts at the 1.25 m shell, and the
  0.75 m kettle is a reboiler only. Under D a 0.75 m shell leaves only 94 mm (0.125 Ds) of steam space over its level,
  under the floor of 150 mm and 0.12 D. Option 1, a ceiling in `kettleShell`, was rejected: it would move the 1.0 m and
  1.75 m bundles' shells and the reboilers' layouts.

**What changed.**
- `BoilerLaws`:
  - Constants: `LOW_LOW_OVER` 0.03 kept; added `LOW_LOW_MIN` 0.05 m, `BAND` 0.05 and `BAND_MIN` 0.10 m; `LEVEL_OVER`
    removed (nothing else read it).
  - New `lowLowHeight` and `levelHeight`.
  - A drum without internals keeps 0.65 H and half that volume, bit for bit. `levelLow` stays the midpoint.
- `UnitDesign`:
  - Gains `minSize(Service)`, `snap(size, Service)` and `step(size, steps, Service)`.
  - `KettleDesign.minSize(STEAM_GENERATOR)` is the least bundle whose shell is `STEAM_LEAST_SHELL` (1.25 m) or more: the 0.75 m bundle.
- The constructor steps and snaps on the service's sizes. Switching a 0.5 m kettle to steam moves it to the 0.75 m bundle
  (1.25 m shell, 4 m tubes). Steam sizing (`ExchangerSizing.STEAM_KETTLES`) starts there. Reboiler service keeps every size.
- A saved 0.75 m steam kettle still loads and runs, with its 94 mm of steam space. Nothing refuses it, and the mod is
  unreleased, so no migration is needed.
- The kettle GameTest builds the 1.25 m shell at its 4 m steam default, with a steam line at `MAX_BORE`.
  - The main thread's brief said 3 m. The steam default of the 1.25 m shell is 4 m (`ceil(3.1 × 1.25)`), and the
    constructor builds 4 m.

**Steam space and moved results, by size.**
- Old is the 0.08 D and 0.03 D rule; new is D.
- Heights are m over the shell's floor.
- The band is level to low-low, in m³ and in seconds of rated steam. The shell boiler's rating is `ShellBoilerDesign.rating`
  over 2338 kJ/kg. The kettle's is its tube surface at `KETTLE_FLUX` (40 kW/m²) over 2015 kJ/kg.
- The space above the level is `D − level`. The floor is 150 mm and 0.12 D.

| Unit | D, m | Tubes, m | Top | Low-low old → new | Level old → new | Holdup at the level, m³ | Band, m³ | Band, s | Space above the level |
|---|---|---|---|---|---|---|---|---|---|
| Shell boiler | 1.2 | 4 | 0.900 | 0.936 → 0.950 | 0.996 → 1.050 | 2.114 → 2.298 | 0.228 → 0.356 | 816 → 1275 | 0.150 (0.125 D) |
| Shell boiler | 1.4 | 4 | 1.050 | 1.092 → 1.100 | 1.162 → 1.200 | 2.878 → 3.032 | 0.310 → 0.428 | 816 → 1125 | 0.200 (0.143 D) |
| Shell boiler | 1.6 | 4 | 1.200 | 1.248 → 1.250 | 1.328 → 1.350 | 3.758 → 3.862 | 0.405 → 0.499 | 816 → 1004 | 0.250 (0.156 D) |
| Shell boiler | 1.8 | 5 | 1.350 | 1.404 → 1.404 | 1.494 → 1.504 | 5.946 → 6.013 | 0.641 → 0.708 | 816 → 901 | 0.296 (0.164 D) |
| Shell boiler | 2.0 to 3.8 | 5 to 9 | 0.75 D | 0.78 D | 0.83 D | unchanged (2.4 m: 12.685) | unchanged | 816 | 0.170 D |
| Steam kettle | 0.75 | 3 | 0.506 | 0.529 → 0.556 | 0.566 → 0.656 | 0.840 → 1.008 | 0.081 → 0.189 | 66 → 153 | 0.094 (0.125 D): not offered in steam service |
| Steam kettle | 1.25 | 4 | 0.844 | 0.881 → 0.894 | 0.944 → 0.994 | 3.103 → 3.328 | 0.301 → 0.464 | 81 → 125 | 0.256 (0.205 D) |
| Steam kettle | 1.5 | 5 | 1.013 | 1.057 → 1.063 | 1.132 → 1.163 | 5.486 → 5.688 | 0.531 → 0.697 | 64 → 84 | 0.337 (0.225 D) |
| Steam kettle | 2.0 to 3.25 | 7 to 10 | 0.675 Ds | 0.705 Ds | 0.755 Ds | unchanged | unchanged | 69 to 78 | 0.245 Ds |

Every size offered in steam service clears the floor. The 1.2 m shell boiler stands exactly on it (150 mm, 0.125 D).

**Other moved results.**
- `BoilerLawsTest`: the 1.5 m kettle (bundle 1 m, 5 m tubes) is now on the minimums. Its level goes from 0.755 Ds to
  0.675 Ds + 150 mm, and its water at the level from 5.4855 to 5.6877 m³. The 2.4 m shell boiler is unchanged (12.685 m³,
  0.83 D). A new check covers the 1.2 m shell boiler on the minimums.
- Gate 6 (`eachUnpipedNozzleRaisesItsAlarm`, a 1 m³ prism without internals): LEVEL_LOW at 3837, BOIL_DRY at 7137, the
  same.
- `HeatSidesTest`: steam service from the 0.75 m bundle (1.25 m shell). Reboiler service keeps the 0.5 m bundle.
- `ShellBoilerGameTests` (1.2 by 4 m drum): the low-low goes from 1.89 to 1.94 m³ and the level from 2.11 to 2.30 m³. The
  firing starts with 1.96 m³ in the drum (was 1.90 m³). Passes.
- `KettleSteamGameTests` (now the 1.25 m shell, 4 m tubes, steam line at `MAX_BORE`):
  - The level is 3.3278 m³. The drum holds its set, 10.2 bar, through all 30 cycles in both orders, and the level stays
    within 0.2 L of its set from cycle 9 on.
  - Steam 4.09 kg/s on a 9.6 MW duty, feed 4.09 kg/s. No alarm in any cycle, start-up included.
  - Before this change: level 0.608 m³, BOIL_DRY at cycles 2 and 9 or 30, and the heat stepping on and off at P_high.
  - Passes.

**Runs.**
- `select --since f7943c6dc`: no FULL line, 945 PICK lines (`LanguageFilesTest` and `UnitTextTest` left out).
  - test: 645 classes, 4091 tests.
  - holdGates: 12 classes, 68 tests.
  - equipmentGates: 43 classes, 435 tests.
  - All green, and every class ran.
- GameTests `shell-boiler`, `shell-boiler-ports`, `kettle-steam` and `kettle-steam-later`: all 4 pass.
- The feed-timing defect traced above (inlet port islands run past the cycle tick) is not fixed. It waits for the main
  thread's answer. With the test's steady load it no longer shows.

### The feed's first cycle: fixed (the main thread's decision, 2026-12-10)

- **Fix.** `BoilerCut.inputThrough` now ends every boiler port island's slices at the unit's cycle ticks, inlets (feed,
  fuel) as well as outlets, as `TowerCut` does. A plan then acts from its own cycle tick. Conservation is unchanged: the
  bookings are what flowed, and the old plan's mass stops at the tick.
- **The replay bound is left out.** I built a bound on the certified replay (`replayThrough`, `TowerCut`'s form, with a
  helper shared with `TowerCut`), then took it out.
  - It broke `KettleSteamTest.theTransitAndTheBathSurviveALoadWhicheverSideHasTheLowerId`: the duty differed by 1.2e-3
    between the world that saved and the world that loaded, where the bound is 1e-5.
  - The cause: `IslandCoordinator`'s certificate horizon (`target`, about line 668) and its `through` (about line 788)
    read `coupling.replayThrough` but not `ports.replayThrough`. So the two worlds certified the feed island differently.
  - Isolated: with the slice bound alone the test passes, and is closer than before (water 1.15e-9, duty 2.1e-6).
- **What the left-out bound leaves open.** A certified feed island that something carries past the cycle tick (a save or
  a view, mid-cycle) still books the old plan from the tick up to where it stands, if the next plan wakes it. A follow-up
  could make the coordinator's horizon and `through` read `Ports.replayThrough`; `TowerCut` relies on the same bound.
- **Proof.** New test `BoilerOperationTest.aFeedPlanStepComesWholeInItsFirstCycle`:
  - The large drum stands with its steam valve shut (feed plan 0), then the valve steps to the design take, 0.710 kg/s.
  - The plan at the step, 0.135 kg/s, is booked whole. So is the first full plan after it, 1.2648 kg/s (cycle 2:
    1.26480 of 1.26480), and every plan after that.
  - From cycle 16 the feed island certifies and replays 0.73792 while the plans move within the port deadband
    (0.73829 to 0.73868 kg/s, up to 0.10 %). That is by design (`BoilerCut.woken`); the test allows two deadbands.
- **Moved results.**
  - Kettle GameTest, the start-up's level trace (m³, level 3.3278):
    - Before: 3.3718, 3.2607, 3.2207, 3.2853, 3.3213; settled from cycle 12. Cycle 3's feed was 2.56 kg/s.
    - After: 3.3654, 3.2570, 3.3195, 3.3143, 3.3229; settled from cycle 11. Cycle 3's feed is 6.48 kg/s, the whole plan.
    - The lowest point rises from 0.107 to 0.071 m³ under the level. No alarm in any cycle, before or after.
  - Gate 6: LEVEL_LOW at 3837 and BOIL_DRY at 7137, the same.
  - `KettleSteamTest`'s load continuity: water 1.15e-9 and duty 2.1e-6 with the tubes' id lower (the test's comment
    measured 5.4e-8 and 2e-6).
- **Runs.**
  - `select --since aad350d81`: no FULL line. 345 PICK lines on the final code (364 on the first form).
    - test: 214 classes, 1488 tests. holdGates: 43 tests. equipmentGates: 35 tests. All green.
  - The first form, with the replay bound, failed the load test above, and the step test on the deadband (fixed in the
    test).
  - GameTests `shell-boiler`, `shell-boiler-ports`, `kettle-steam` and `kettle-steam-later`: all 4 pass.
- Last: "facts corpus images" (`compat/fluid/schema-37-internals`), to be written again after package B's facts merge.

## Package E: feeder screen (branch `claude/boiler-e-feeder-screen`)

Plan D8. The owner: "The feeder needs a standalone GUI"; an item screen with the player's inventory. Option sheet of three
slot wells (A a socket sunk into the door, B a cell of the HMI glass, C a tray of flat cells); the owner picked A ("A: sunk
socket"). The main thread decided the open points (2026-12-09): firing is the burning heat as a share of the rating; the
pit's fill is (ash items × 80 kg + remainder) over 128 × 80 kg; ash slots: the player takes out only, nobody puts in;
fuel left in h with one decimal, on the feeder and on both device pages; the door's latch left off the feeder.

### What changed

- **Screen** (`FeederScreen`, `FeederMenu`, `icheme:feeder`): the mod's first menu with item slots. A fixed 290 by 232
  door (a slot's place is fixed when the menu is built, on the server too; it fits the 320 by 240 window less 8 px):
  the Fuel group's three slots and the Ash group's two, a green lamp under the fuel slot that burns next, Burns next
  with the item's name, the Fire group's readings and the player's inventory. Slot places in common code
  (`FeederGeometry`, read by the menu on both sides); the wells, groups and rows in `FeederLayout` (no Minecraft class,
  shared by the screen, the gates and the render tool). The game draws the items.
- **Kit**: `Skin.slot` (the sunk socket, `PanelSkin`'s; a field's box in `Skin.PLAIN`) and `Skin.plainPage` (a door
  with no latch; `page` draws the latch over it). The bar the main thread saw at the right of the Fire group on the
  option sheets was `PanelSkin.page`'s quarter-turn latch, drawn on every door; the feeder's door has none.
- **Slot rules** (`FeederRules`, Minecraft-free): fuel items into the fuel slots, for the player and the inlet; the
  player takes fuel back; ash out at the outlet or by hand; nothing into an ash slot. `StillFuelInventory`'s ports
  take a `Who` in place of two flags; the player's handler (`PlayerPort`) is modifiable, as a menu slot writes a stack
  back whole.
- **Slot moves act at once** through the unit's slots, as a hopper's do, and wake the unit (`stillFuelChanged`); the
  game's container sync shows the client the items. `FeederMenu.UnitSlot` keeps the stack it handed out until the
  unit's own changes and writes it back on `setChanged` (the unit's handler hands out decoded copies, and the game's
  clicks grow the stack `getItem` returned). The client's slot checks fuel by burn time; the server's by the fuel's
  heat (record, else burn time).
- **Readings** (`FeederView`, display data; `FluidWorldAuthority.feederView`): the still's last view or the boiler's
  last cycle and its slots, cached data only. A session of the machine pages' presentation (`FeederNetwork`,
  `MachinePresentation`): opening replays the unit's last published view, the 100-tick cadence publishes the next. No
  packet handler or menu open forces a process update.
- **Opening**: using the feeder's cell (the item inlet's, `ShapeRasterizer.itemInlet`) opens it, before the device page;
  the Fuel group's Open feeder key (an editor's) replaces Load and Take out on the still's and the boiler's pages
  (`feeder_open`). Only a player who may build there, standing at the equipment (the device page's near reach); else
  a line "Stand at the equipment to use its feeder." The `still_fuel` payload, its handler and keys are gone.
- **Fuel left** on the device pages in h (`BoilerColumn`, `StillDoor`); the boiler test's coal at 2.31 GJ an item.
- **Items and Fuel left count the three fuel slots**: the still's view and the boiler's supply published the first
  slot only, so Items showed its count and Fuel left its heat. They now carry the items in all three slots and their
  heat (`fuelStock`, J, in place of one item's `fuelEnergy`); the id stays the item that burns next. Display data under
  `icheme-42`.
- **Texts**: `en_us.json` only (the feeder's keys, Open feeder, the tour's still stop; Load, Take out and the two fuel
  messages removed). The still's tour anchor is `still_fuel:feeder`.
- **Label pitch** (`Column.BESIDE_PITCH`, its own commit, the main thread's ruling): a label beside its box in two
  lines is drawn 9 px a line (vanilla chat's spacing), centred on the box: a 17 px block in a 20 px compact row, so a
  label's own lines stand 1 px apart and two such labels in neighbouring rows 3 px apart. No row changes height and no
  widget moves. It replaces a first try, a 3 px gap under such rows (`Column.WRAP_GAP`, 2f6b86070, reverted in
  f9f174a8a): that grew the valve page to 342 px in a 338 px design view, the prime mover's speed page to 351 px, and
  moved the constructor's keys when an offset's label changed its line count. The feeder keeps its own 3 px gap rows
  (the main thread: its readings crowd without them, and the door has the room).
- **Help tour** (`feeder.slots`, the main thread's request, in place of the exemption): the ? key left of the theme
  key; four stops: the fuel slots and the lamp of the slot that burns next, the ash slots (take out only), the Fire
  readings, the inventory. The slot groups and the inventory are frame places (`FeederLayout.tourFrame`), the readings
  the door's group anchor. The tour sends nothing and takes the pointer while open, as on the other pages.

### Physics in numbers

| Reading | Example (largest boiler on coal) |
|---|---|
| Firing | 8.25 MW into the water of 13.3 MW: 62 % |
| Fuel left | 105 coal items × 2.31 GJ = 242.6 GJ over 8.25 MW / 0.75 = 11.0 MW: 6.1 h |
| Ash in the fuel | coal's record: 10.0 % |
| Ash pit filled | (9 × 80 + 37.5) kg over 128 × 80 kg: 7.4 % |

### Moved results

- `BoilerColumnTest`: Fuel left in h over the three slots (64 + 64 + 8 coal items at 2.31 GJ and 12 MJ burning,
  314.2 GJ over 3.26 MW / 0.75: 20.1 h; Items 136; was 2.3 min for one slot at 24 MJ an item); the Fuel group's key is
  Open feeder.
- The label pitch: a two-line label beside its box moves its second line up 1 px and the block down 1 px; no row,
  widget or page height moves. `KitLayoutTest` checks the pitch, the centring and the 3 px between neighbours.
- No solver, junction, facts or lane reference moved.

### Formats

- Protocol `icheme-42` (`NetworkProtocol.VERSION`, own commit `e1316b2be`): the batch's wire changes under one number
  (E's feeder menu and payloads; any boiler view change of packages C and D). Not reserved on main, by the owner's
  choice (2026-12-09: "No, branch only"); taken at the batch's merge. `FORMATS.md` paragraph and the machine pages'
  row.
- No saved format changes (the slots are package B's facts).

### Tests

- New: `FeederLayoutTest` (the door fits the smallest window, slots apart and in their groups, the readings inside
  their column above the inventory with boxes in line and labels beside, the kit gap, the English lines, the readings'
  units), `FeederRulesTest`, GameTest `still-feeder-menu` (coal placed and merged in a fuel slot at once, stone and an
  ash slot refused, ash taken out, shift-clicks both ways, the readings).
- `affected.mjs select --since e05c6a2f2`: no FULL; 729 PICK lines less `LanguageFilesTest` and `UnitTextTest`
  (test 512, holdGates 7, equipmentGates 16): 3246 tests, 2 failed and fixed (`ClientBoundaryTest`: the menu named the
  client's `FeederLayout`, now `FeederGeometry`; `HelpCoverageTest`: the feeder exempt from a tour, open to veto).
  `select --since a3f4272e1`: 234 lines (test 182, holdGates 1, equipmentGates 2), green.
- The help tour: `ScreenToursTest.theFeedersTourStands` (every stop inside the door, before and with a view; the slot
  groups and the inventory apart); `HelpCoverageTest` lists the feeder as toured.
- Final runs, `select --since e1316b2be` (the kit gap, the tour, the documents): 489 PICK lines less the two language
  tests, 2354 tests, 4 failed: the tour's texts over one sentence (fixed, e4c7ef1bd) and three gates the kit gap broke
  (`DeviceColumnTest`, `MachineColumnTest`, `ConstructorColumnTest`; the gap reverted, the label pitch in its place).
  `select --since baa388332` (the revert, the pitch, the feeder's rows): the same 489 lines, 2354 tests, green.
  `select --since 6e1fa7a62` (the feeder's gap rows back, the three slots' items and heat): 718 PICK lines less the two
  language tests (test 505, holdGates 8, equipmentGates 24), no FULL; 3446 tests, green.
- GameTests by name: still-feeder-menu, still-feeder, still-unloaded-fuel, shell-boiler-ports: 4/4 green (the first
  run crashed: a mock player's login sync; the test now uses a fake player).
- Renders by eye: `tools/heat-gui-renders` `-Donly=feeder` (464 by 254, 320 by 240, before the first view), light and
  dark; the label pitch before and after on the fired boiler and desalter pages, the feeder with and without its gap rows.

### Follow-ups

- No dev-client check (none was started).

### Commits

- `a3f4272e1` the feeder screen; `a76ccd189` `FeederGeometry` and the tour exemption; `e1316b2be` protocol
  `icheme-42`; the GameTest's fake player; `2f6b86070` the kit gap; the documents commit.


## Package C: the safety valve's lift and probes, the fuel buffer, the on/off switch (branch `claude/boiler-c-relief-buffer`)

Plan D4 (the probes, the host, the lift; the valve's place was built by M) and D9 (the liquid fuel buffer). Owner
decisions: a boiler's or steam kettle's PSV lifts above its set and vents steam to its outlet pipe, or to the air; the
buffer holds one minute of rated firing, as the furnace's. Added during the package (owner, 2026-12-09): "remove that
limit %", "add a on/off switch".

### What changed

- **Lift** (`BoilerLaws.relief`, `BoilerOperation` step 4b): after the steam release, a drum still over its valve's set
  sends steam at `h_g(T_sat(set))` to the unit's fifth account, RELIEF: what takes it down to the set
  (`BoilerTable.releaseTo`), at most `RELIEF_CAPACITY` (1.1) × `S_cap` × C per cycle, the account never over
  2 C × 1.1 `S_cap` (my bound, as STEAM's 2 C `S_cap`; open to veto). `BoilerCut.Nozzle.RELIEF` (undeclared, index -1)
  is a generator at the valve's set on the relief node (`UnitPorts.reliefPort`; the account's key `reliefNear`); the cut
  connection gives it `ControlValve.port()`. An outlet no island holds vents to the air: the steam, and anything left on
  the account, is booked destroyed. Reading `relief` (kg/s), the page's "Safety valve flow".
- **Host**: a steam kettle's valve is its shell's, the pool's record (`Placement.reliefHost`); the kettle's restate keeps
  its fitted valve (before, it dropped it).
- **Probes** (`EquipmentInstruments.boilerProbes`): SHELL_BOILER is automatic; a shell boiler and a steam kettle get
  `pressure_top` (on the top, 0.40 m to the +x side of the axis, on the manway row; a kettle's first row beside its steam
  outlet clear of the valve's foot) and `level_body` (the -x side at `BoilerLaws.level`). Taps on shell, head or cladding.
  `InstrumentWiring`: CLADDING in SKIN and PROCESS (no other kind with probes draws cladding); a boiler's baseline joins on
  its drum body by a ray along x (`nearest` landed on the manway or a riser at another height).
- **Buffer**: the FUEL account holds 60 s × `drawn(rating)` / heating value (`Heat.buffer`, `FuelBoilerHeat`). The fuel
  plan: the firing's fuel + (buffer − account) / 60 s, never below 0; 0 at a trip (BOIL_DRY, DRUM_PRESSURE_HIGH). LOW_FUEL
  (last of `EquipmentAlarm.BOILER`, a FUEL heater's channel `alarm_low_fuel`): a burn above a trace, the account before it
  under the buffer, the cycle's inflow under `Burners.SHORT` (0.98) of the burn. Page: "Fuel buffer", %.
- **Switch**: `FluidDeviceSpec.Boiler.on` replaces `limit`. The firing's cap is the rating while on, 0 while off.
  `BoilerLaws.capacity` drops the limit: `S_cap` = rating / Δh on or off. The brief asked `S_cap` 0 when off; that would
  zero the release cap and stop the steam at once, against the asked "the steam stops once the drum falls to the delivery
  pressure", so only the firing's cap moves. `BOILER_LIMIT` (output, plan, law, hold, `BoilerCut.limitSet`) is gone; the
  "firing" reading input stays. `BoilerColumn` Controls: an On/Off selector (Burners, Damper, Heater) where the limit stood;
  each key sends the accepted form with only the switch changed, a queued edit shown pending (`boiler_switch.*`).
- **Test world**: `EventPathWorld.portCompounds` gated on the slot and named nothing for a relief outlet, so its island
  regrew every cycle and the valve never gave; it now gates on `UnitPorts.owner`, as `FluidWorldAuthority` does.
- **Equipment gate**: its class list gains `BoilerLaws`, `BoilerTable` (`build.gradle`).

### Physics in numbers

| Item | Expected | Measured |
|---|---|---|
| Lift, shut-in 4 m³ drum, 1 MW, valve 10.8 bar | 1 MW / (h_g(10.8 bar) − h_f(105 °C)) = 0.4254 kg/s | 0.4232 kg/s, drum 10.80 bar (1 079 995 to 1 079 998 Pa) |
| Lift law, 12 bar drum to 10.8 bar | 24.1 kg needed; 11.0 kg per cycle at 0.5 kg/s rated, C 20 s | capped at 11.0 kg; 0 with the account full |
| Piped: 50 cycles | water and energy close | 105.8 kg into the pipe; water 2.8e-15, energy 2.2e-15 |
| Open: 50 cycles | vented = lifted | 105.8 kg booked destroyed; water 1.6e-15, energy 2.1e-15 |
| Kettle's valve on its shell, 10.8 bar | lifts | 0.472 kg/s at 10.80 bar |
| Buffer, 2 MW methane | 60 × 2 MW / 0.85 / 50 MJ/kg = 2.82 kg | buffer 2.8235 kg, account 2.8226 kg, page 100.03 % |
| Buffer, largest boiler 13.3 MW | 18.8 kg methane | |
| Line cut at 80 % firing | LOW_FUEL at once, NO_FUEL 60 / 0.8 = 75 s later | 6.95 s after the cut, then 74.95 s (81.9 s after the cut) |
| Off at 0.5 S_cap | firing 0; stored heat steams down to 10 bar | 0 from the switch's cycle; 0.69 kg in 5 cycles; 9.986 bar, steam 0 |
| On against 1.2 S_cap | up to the rating | 2.000 MW, never above |

### Moved results

- `BuiltInInputsTest`: a FUEL boiler's channels 15 → 16 (`alarm_low_fuel`).
- `BoilerOperationTest.theBurnerBurnsOnlyWhatItsFiringAsks`: the plan law assertion now asks the account back at its
  buffer: 2.843 kg against 2.822 kg (bound 5 %). Its "fuel stays on the account" and the methane closure stand. After
  A's fix (port islands end at the cycle ticks) the line brings the plan exactly: the account never stands over its
  buffer after the step (3.041 kg before the first burn, 2.806 kg after, buffer 2.822 kg; last 2.8207 kg), so no plan
  falls below the firing's fuel. Its check "the plan asks less than the firing's fuel" (the overrun's) is now "the plan
  asks at least the firing's fuel while the account stands under its buffer".
- `BoilerOperationTest.aLoadRebuildsTheLastFuelsHeatFromItsAccount`: the next fuel plan was 0 in both worlds (the old law,
  the firing's fuel less the account over one cycle, clamped); now 0.04110531 kg/s in both, to the last digit, after A's
  cycle-tick fix (before it, 0.0410712 against 0.0410731: the loaded island's first slice ran past the tick); bound 1e-9 kept.
- Numbers in this section were read after the merges of A's fix (ab80f81c3) and E (bfc8a40e1); the relief rows did not move.
- Corpus images `schema-37-boilers`, `-boiler-slot`, `-feeder`, `-internals`, `-towers`: the boiler reads `on=true` where it
  read `limit=0.9` (saved 0.9, now on). The images' bytes are unchanged; only the expected reading of the boiler's spec
  moved, in the field's place (`schema-37-towers` came from main: its boiler 152, a FUEL drum, `limit\=0.9]` →
  `on\=true]`, nothing else). It is the read-back of a fact under the owner's switch rule (a saved share above 0 reads
  on), not recomputed state.
- `ControlOutputsTest`, `ControlPlansTest`, `ControlSystemTest`: no BOILER_LIMIT. `BoilerColumnTest`: the switch where the
  limit stood. `BoilerSetsTest`: the switch. Protocol `icheme-41` → `icheme-42` (`EquipmentNetworkCodecTest`,
  `FluidPacketCodecTest`).
- `EquipmentLayoutGoldenTest` green with the probes: no layout row moved.
- `S_cap` of a boiler saved under a limit below 1 rises to the rating's; the feed and blowdown bounds with it.
- No solver, junction or lane reference moved.

### Formats

- Fluid facts schema 37, appended: the boiler unit's fifth account, RELIEF, last in its counted list. The writer writes
  all five (not behind an optional mark: the slots after it are written conditionally, D7's pitfall); a list of four reads
  an empty RELIEF. The boiler facts' limit field holds the switch: written 1 or 0; a share above 0 reads on; outside 0 to 1
  is damaged. Corpus image `compat/fluid/schema-37-relief` (the corpus boiler with its valve at its fitted set and
  12.5 mol of water, 3.0 MJ, on RELIEF), written again after the merge of `claude/boiler-revision`, its own last commit.
- Protocol `icheme-42` (on the batch branch): `BoilerSets` carries `on`, not the limit.
- `FORMATS.md` rows updated in the same commits.

### Open items

1. **`ShapeRasterizer`**: line ~1091 built an instrument plan only for drum, tank, sphere, desalter and exchanger; it
   gains `SHELL_BOILER` and a steam `KETTLE` (the main thread's word: its own commit, `62eab2b1e`).
2. **A shell boiler's last cable leg** to its case on the saddle: 60 of 108 shell boiler shapes (all 36 electric, 12 solid,
   12 fuel) find no joined surface from the drum to the case (gaps 0.04 to 1.1 m). The probes, their leads and the
   baseline resolve; every steam kettle resolves whole. The case's place is the look's: for the main thread.
3. **A saved control link to BOILER_LIMIT**: a program handle or a hand value names its kind by name and is refused as
   damaged control facts, which refuses the world; the control system has no notice for an output that no longer exists.
   Options: (a) accept it before release; (b) drop such a handle with a notice in `ProgramFacts` and `ControlSettings.Hand`.
4. **The saves rule**: "a field never changes meaning": the limit field now means on/off; a saved share between 0 and 1 is
   read as on, at full rating. Taken on the owner's removal of the limit; for the main thread to confirm.
5. My choices, open to veto: the RELIEF account bound (2 C × 1.1 `S_cap`); a fuel boiler switched off still fills its
   buffer; LOW_FUEL needs a burn above a trace (a switched-off burner never raises it).
6. GUI: not rendered and not seen in game.

## Package D: the boiler figure and the heater names (branch `claude/boiler-d-figure`)

### What changed

- **D6, names** (English only): the heaters read "Solid fuel fired", "Liquid fuel fired" and "Electric" in the
  constructor, the datasheet (`vessel.shell_boiler.heater.*`), the variants (`vessel.kind.shell_boiler.*`), the shell
  boiler's hint, the simulator door's options, the still's heater and both groups' hints, and the ash item's line. The
  enum constants stay.
- **`BoilerElevation`** (`science/equipment`, no Minecraft code): the side elevation the figure draws, built by
  `ShellBoilerDesign.elevation` and `KettleDesign.elevation` from the same numbers as their `build()`: shell, furnace,
  tube passes and reversal chamber or element rods, doors, screw, hopper, ash spout, burner, smoke box, stack, saddles;
  a kettle's channel, cone, shell with its dished head, bundle on the shell's bottom and the weir. It also gives the
  relief row and the probes' station (a shell boiler's manway row; a kettle's first crown row beside the steam outlet,
  clear of the valve: the same rule as C's `EquipmentInstruments.boilerProbes`). `KettleDesign.reliefRow` is shared with
  `reliefFoot`.
- **`BoilerFigure`** (draw and hit tests, no Minecraft code, on `FurnaceFigure`'s pattern) and **`BoilerOverviewData`**
  (from the shape, the view's `Boiler` and its supply). `FluidDeviceScreen` picks them for a shell boiler and for a steam
  kettle, ahead of the process overview.
  - The shell cut away: water to its level, the level set's dotted gold mark with its pointer, steam above. The furnace
    glows while switched on and firing. Solid: the hopper's fill (the three fuel slots over 192 items, E's `fuelCount`),
    the pit's fill. Liquid: the burner and its buffer gauge. Electric: the elements box and rods. Fired: smoke box and
    stack (cut with a break line). Saddles; no skid. Kettle: channel, bundle, level, weir to the tubes' top with its
    crest carried to the level set.
  - PT-1 (top, at the station), LT-1 (at the level set, same station); the PSV on its row, red while it relieves, its set
    and flow in its hover. No TT-1: no probe exists, the drum is at saturation, and the composition pane gives it.
  - Valves on their lines: control valves on feed water and blowdown, the stop valve on steam, the fuel train on fuel.
    Under a 48 px shell (`DETAIL_SHELL`, every size at 464 × 254) each is a bow tie alone and the train one valve.
  - Captions Feed water, Steam, Blowdown, Fuel and Ash at their nozzles: over the tip, beside the line, at either end of
    the lane, else shifted with a dotted leader; a 5 px gap between texts. A second caption row only where the drawing
    keeps 80 % of its scale. The words Steam and Water inside the shell on a plate where whole.
  - Readouts under the drawing: "PT-1 p" and "LT-1 l, set s", joined on one line where they fit; they give way to the
    drawing where the glass is short. "Waiting for the first cycle" before one.
  - Hovers: each nozzle (flow, temperature, pressure), each instrument (tag first), the PSV, the hopper (damper on/off,
    items, fuel left), the ash pit (fill), the burner (on/off, buffer, fuel flow), the elements (on/off, stored energy),
    the weir and channel, the water and the steam.
- **Pane**: `VesselOverview.boiler`, a 132 px figure (the owner's B through the main thread); the composition takes its
  compact form at 154 px. The wide layout's threshold follows the pane's width.
- **The ash pit fill**: `FluidView.BoilerSupply.ash`, 0 to 1, display data, last (icheme-42, `FORMATS.md`). The engine's
  `StillFuelInventory.pitFill` (E's feeder calculation, now one method for both) through
  `FluidWorldAuthority.stillAshFill`; `ViewBuilder.supply` sets it for a solid heater.
- **C's readings**: `Boiler.relieving` (the PSV's colour and hover), `BoilerSupply.buffer` (the burner's gauge and
  hover), `Boiler.on` (the furnace's glow and the heaters' hovers, "Damper/Burners/Heater: On/Off").
- **Renders**: `tools/heat-gui-renders/BoilerOverviewRender` (`-Donly=boiler-overview-built`): solid, fuel, electric,
  kettle, held, reader, scale, waiting, the smallest and largest of each, relieving and off, at 464 × 254 and 304 × 224,
  three tall; light and dark. `VesselOverviewRender.drawBoiler` and its kettle and composition helpers are removed.

### Data left out

- Valve openings: the view publishes none (the main thread's word: not invented).
- A temperature probe: none in the model or the instruments.

### Tests

- `BoilerElevationTest` (equipmentGates): the stack against the `stack_top_0` mark, the hopper against the item inlet,
  the spout against the ash outlet, the relief row against `reliefFoot`, the station between feed and steam, the
  kettle's bundle clearance and weir, a reboiler refused.
- `BoilerFigureTest`: gates over widths 304 to 790 and heights 224 to 524 (every fill inside the glass, every text known
  and whole, no overlaps, readouts in order, two at most, no TT); every caption on the page's glass at 464 × 254; hit
  and hover of every port, instrument, the PSV, every piece's hover and the water at 464 × 254 and 720 × 900; the
  detail threshold; the names, fittings, flows and samples; C's readings, the ash pit and hopper fills.
- Final runs: see "Runs" below.

### Runs

- `node tools/merge-lane/affected.mjs select --since cfd438559` (the start commit; after the merges of A, E and C):
  `test` 704/807, `holdGates` 9/12, `equipmentGates` 46/47 (the two language tests one each), `columnGates` none, `fluidSolverRegression` none; no FULL
  line. Its picks less `LanguageFilesTest` and `UnitTextTest` (1033 lines), run once with
  `--init-script tools/merge-lane/record.init.gradle -PlaneTests=<picks> --max-workers 4`, no other Gradle JVM.
  The selection is wide because the package's own 18 files include `FluidView`, `ViewBuilder`, `FluidWorldAuthority` and
  `en_us.json`, which almost every test loads (627 `test` classes from those alone).
- `test`: 685 classes, 4303 tests, 1 skipped, no failure; then Gradle Test Executor 28 stopped on
  `OutOfMemoryError: Java heap space` after 644 s (its own result record, no test), and the 18 classes still queued did
  not run. They were run once, alone, with the same flags: 70 tests, no failure. 703 picked classes, each with a result.
- `equipmentGates`: 45 classes, 439 tests, no failure. `holdGates`: 10 picks (13 result files: one pick is the nested
  classes of `CrudeUnitSampleTest`), 94 tests, no failure.
- The results: `tmp/boiler-d-figure/final-results-test/` and `final-results-rest/` in the package's worktree (the second
  run cleared `build/test-results/test`); `build/test-results/equipmentGates` and `holdGates`.
- GameTests and the campaign are due by the select (`KettleSteamGameTests` and `BuiltInInputs` changed since main):
  both come from packages A and C, not D's files; for the batch's final lane.

### Commits

- `900662753` D6 names; `0e4b4a505` the figure (prototype); `d34b6cc5f` D6 hints and the ash item; `37bd4f28c` the gates
  and hit tests; `625e17a5a` the weir and the readouts' order; `3ca294c38` the main thread's decisions (pane B,
  declutter, no TT-1, readouts, captions); `249c9de11` the kettle's Feed water; `f09abba0b` merge of E (the hopper over
  three slots); `69078baca` merge of C; `f07696156` C's readings and the ash pit fill.

### Open items

1. The compact sheets are at 304 × 224, the window's least size, not the brief's 320 × 240.
2. The engine's side of `BoilerSupply.ash` (`ViewBuilder` through `stillAshFill`) is compiled and runs in every view
   test, but no test asserts its value; `BoilerFigureTest` feeds a built supply.
3. The renders show no on/off selector (Damper, Burners, Heater) in the Controls group of any fired boiler, though
   `BoilerColumn.controls` adds one: not traced (package C's group).
4. The 304 × 224 window's figure tab leaves the kettle's Feed water to its hover (the gate covers the 464 × 254 page).
5. The PSV's tag gives way to its hover at page scale on the shell boilers; its red colour carries the lift.
6. Not seen in game.
7. The `test` executor's heap ran out once in a 700-class run (`OutOfMemoryError`, no test failed): for the final lane's
   worker heap, if it repeats there.
### Package C follow-up: the main thread's decisions of 2026-12-10

- **Saved links to BOILER_LIMIT** (decision 3, option b): `ControlOutput.RETIRED`. A program's handle to it is dropped on load
  with its wires, the rest of the program kept; a controller's hand value of it is dropped; each logged
  `control_facts status=DROPPED` with its equipment. Before, the store, and so the world, was refused whole.
  `ProgramFactsTest.aSavedLinkToTheRemovedBoilerLimitIsDroppedNotRefused` loads a saved program and a saved hand value.
- **The shell boiler's cable leg** (decision 5). Cause: the case stood at its standard height, centre 1.2 m, and a shell
  boiler's saddles end 0.24 m up the drum (1.24 m on a 1.2 m drum), under the cladding, so `ServiceSurface.supports`
  found no saddle and the case went onto its own post, 5 cm off the curved cladding. No surface joined drum and post
  (the case and its post formed their own island). Not the cladding: the walk already carried CLADDING.
  - `EquipmentServices.place`: a shell boiler's saddles are sought at the saddle's height. 36 more shapes now hang the
    case on a saddle; the post cell goes (the recorded 1.2 m NORTH row: shell cells 46 → 45, its stamp; revision kept
    at 3).
  - For the electric drums of 2.2 to 2.6 m and 3.4 to 3.8 m, the drain nozzle's reserved neck (its largest flange, from
    1.09 m up) takes the rear saddle's place, so the case keeps its post. `SurfaceJoints` now joins two parts that meet
    only through the ground with a trench at grade between their nearest feet, at most `GRADE_REACH` 2.5 m. It is a
    concealed run, used only where no route on the structure exists, so no other kind's route moves. The trenches run
    0.16 to 1.96 m.
  - `BoilerInstrumentsTest`: the filter removed; all 108 shell boiler and every steam kettle shape resolve whole.
- **The plan's lower branch**: `BoilerOperationTest.anAccountOverItsBufferIsDrawnDownByAPlanUnderTheFiringsFuel`.
  The rating is halved on a running fuel drum, so the buffer goes 2.822 → 1.411 kg. The plan stays under the
  firing's fuel in 55 of 57 cycles, and the account falls from 2.804 to 1.424 kg.
- **The towers image** (decision 1): stated in `FORMATS.md`'s facts row.
- Runs: `select --since 3c0f6565f` (test 500, holdGates 21, equipmentGates 79 lines, no FULL): test 2485 and
  holdGates 57 green; equipmentGates 437 with the layout row the one failure, green after the row was written. The
  three GameTests pass. Their logs keep the two older errors (pool heat side, tank geometry).

### Package C follow-up: the off boiler's render (after D, 8a424d0fb)

- The fixture drew no switch: `VesselOverviewRender.drawColumn` drew fields and push buttons only, and a Selector's keys are
  game widgets. It now draws the rotary switch. In the column the switch also stood 3 px under the visible area at the
  page's standard size (rows to y 206, area to 203), so the game hid it too until a scroll: the switch now leads the
  Controls group, as a furnace's burners and a cooler's fans do (`BoilerColumn.controls`).
- The status line read "Running" off or on: the game shows the engine's words for a boiler, and the still has no status
  words of its own (only the furnace has, "Burners out"). `BoilerColumn.status`: a fired or electric drum switched off reads
  "Off: the damper is shut", "Off: the burners are out" or "Off: the heater is off"; a hold, an error or the first cycle
  keeps the engine's words. `FluidDeviceScreen` and the fixture both use it. Tests: `BoilerColumnTest` (the switch first,
  the status words).
- Renders: `tmp/boiler-c/renders/boiler-overview-built-off.png` (solid, off), `-off-electric.png`, `-reader.png` (electric,
  on, read only), `-held.png` (fuel, on).

### Package C follow-up: the main thread's review fixes (after D, 4305a3f73)

| Item | Defect | Fix | Test |
|---|---|---|---|
| 1 | A boiler's page never published: its `Tank` held the page's pressure with no state, which `FluidNetwork.MenuData` refuses ("Tank geometry differs from its state"). | `ViewBuilder.boilerView` publishes the tank's pressures as null. The boiler overview reads `FluidView.Boiler.pressure`, not `tank.topPressure`. | GameTest logs |
| 2 | A steam kettle's page never published: its pool heat stated outlet temperature 0, which `FluidView.Heat` refuses ("Invalid heat side presentation"). | `poolHeat` states the drum's temperature: the reading's, else the saturation at the drum set (`BoilerTable`), else 373.15 K. The check is not widened. | GameTest logs |
| 3 | The fuel buffer refill had a loop gain of C/60 (6 at factor 72), and the plan swung to 0. | The difference is paid over max(60 s, C). | `BoilerOperationTest.atTimeFactorSeventyTwo...`: account after each burn 2.8218 kg against a buffer of 2.8235, 0 zero plans of 20 |
| 4 | LOW_FUEL compared the account before the burn, which at factor 72 holds the cycle's whole inflow. | It compares the account after the burn with the buffer. | `...aLineCappedUnderTheBurn...`: valve cut to 0.9 x 0.0170 kg/s, LOW_FUEL 144 s after the cut (C 360 s) |
| 5 | A RELIEF account was vented only while a valve was fitted and the drum held water, so the account was stranded when the valve was removed. | Every cycle, an outlet that no island holds vents its account to the air, outside the valve gate. | `BoilerReliefTest.aValveRemovedAfterALift...`: 0.7764 kg held, 0.7764 kg destroyed, 0 left |
| 6 | `FluidView.Still` refused fuel counts over 192, but the slots hold up to 297. | The bound is `ItemSlots.FUEL x Item.ABSOLUTE_MAX_STACK_SIZE`; the overview hopper fill stays clamped to 1. | `StillViewTest` |
| 7 | A still refresh dropped its head and vent tags. | `StillUnit.moved` keeps every fact; `placeStill` uses it. | `StillRuntimeTest.aRefreshedStillKeepsItsAccountsTags` |

- Fired lift (`BoilerReliefTest.aFiredDrumOverItsValvesSetIsHeldAtTheLiftPressure`): a solid drum at 11 bar under a shut header, valve at 10.4 bar.
  - The valve lifts for 3 cycles (9.146 kg, all booked as destroyed).
  - The drum holds at 10.400 bar while the valve lifts, then settles at 10.363 bar. It never goes above the valve or below its 10.2 bar set, and nothing trips. Water and energy close to 2e-16.
  - Because the firing law counts the relieved steam as outflow, the burners fire into the lift: 2 MW in cycle 2 and 1.04 MW mean over the 3 lifting cycles. The set term ends the lift in cycle 3.
  - A valve at 10.8 bar never lifts on a fired drum: the law holds the drum at its set, and the drum peaks at 10.75 bar.
- FORMATS: the record does end `buffer, ash`, so "ash last" was right. The paragraph now names `buffer` and the 297 bound, in place of E's "up to 192".
- Runs:
  - `select --since 68a7dc6fb`: 584 picks; test 2,585, holdGates 56, equipmentGates 168. The only failure was the fired-lift test's first form (valve at 10.8 bar). BoilerReliefTest was rerun after the change: 6 of 6 pass.
  - GameTests (shell-boiler, shell-boiler-ports, kettle-steam, still-feeder): all 4 pass. Presentation failures: 112 before (33 heat side, 79 tank geometry), 0 after.

## Final review (2026-12-10, two reviewers on Opus xhigh, `34fe76e29..23b4ba0e3`, review only)

The main thread checked findings R1, R2 and E1 in the code. Every finding below went to a thread for a fix before the merge, unless marked otherwise. All fixes are merged: R1 to R8 and the FORMATS line by package C (`e4edb59c2`, `0a4fbc81d`, merge `77f47c1b7`), E1 to E11 by package D (`7527e235b`, merge `9a9fd2ca2`).

| # | Where | Finding | Origin | Disposition |
|---|---|---|---|---|
| R1 | `ViewBuilder.boilerView` | The tank publishes a top pressure without an island state, so `MenuData` refuses every boiler presentation ("Tank geometry differs from its state"); the GameTest logs' `fluid_presentation status=FAILED` | 0.42.0 | C: publish the tank's pressures as null; fixed in `e4edb59c2`, `0a4fbc81d` |
| R2 | `ViewBuilder.poolHeat` | A steam kettle's heat side has outlet temperature 0, which `FluidView.Heat` refuses; the page never publishes | 0.42.0 | C: the drum's saturation temperature; fixed in `e4edb59c2`, `0a4fbc81d` |
| R3 | `BoilerOperation` fuel plan | Refill over a fixed 60 s against a cycle of 5 s × the time factor: loop gain C/60, which diverges from factor 24 | batch | C: refill over max(60 s, C); fixed in `e4edb59c2`, `0a4fbc81d` |
| R4 | `BoilerOperation` LOW_FUEL | Tested on the account before the burn; it never shows from about factor 14 at full firing | batch | C: the account after the burn; fixed in `e4edb59c2`, `0a4fbc81d` |
| R5 | `BoilerOperation` relief step | A RELIEF account is stranded when the valve is removed after a lift, or the drum is empty | batch | C: vent to the air whenever no island holds the outlet; fixed in `e4edb59c2`, `0a4fbc81d` |
| R6 | `FluidView.Still` | The fuel count bound of 192 is below three slots of a 99-stack item | batch | C: bound by FUEL × the absolute stack maximum; fixed in `e4edb59c2`, `0a4fbc81d` |
| R7 | `FluidWorldAuthority.placeStill` | A refresh drops the still's head and venting tags, a fact | before the batch | C: keep them; fixed in `e4edb59c2`, `0a4fbc81d` |
| R8 | `BoilerReliefTest` | No fired boiler's lift is tested | batch | C: add it; fixed in `e4edb59c2`, `0a4fbc81d` |
| E1 | `UnitDesign.step(size, steps, service)` | Skips the kinds' own step lists: the still's and substation's size keys are stuck | batch | D: fall back to the two-argument step, then the service minimum; sweep test; fixed in `7527e235b` |
| E2 | `BoilerColumn` | The safety valve flow row appears at the first publication and moves the rows under it | batch | D: shown whenever a valve is fitted; fixed in `7527e235b` |
| E3 | `en_us.json` | The boiler hint places the blowdown under the rear | batch | D; fixed in `7527e235b` |
| E4 | `EquipmentShellBlockEntity.items` | Geometry built before the solid fire check on every capability query | batch | D; fixed in `7527e235b` |
| E5 | `SizingPage.stepped` | The simulator's fixed steppers reach a 0.75 m steam kettle | batch | D; fixed in `7527e235b` |
| E6 | constructor drafts, server build | A saved or imported draft is not brought to its service's sizes; the server does not check them | batch | D; fixed in `7527e235b` |
| E7 | `EquipmentConstructorScreen` | The service switch does not refresh the layout | batch | D; fixed in `7527e235b` |
| E8 | `ProcessUnit.stopValve` | The handwheel's collision box is short of the wheel | batch | D; fixed in `7527e235b` |
| E9 | `FeederScreen` | A long item name is cut at two lines | batch | D; fixed in `7527e235b` |
| E10 | `en_us.json` | Two shell boiler length keys are unused | batch | D: removed; fixed in `7527e235b` |
| E11 | golden layouts | The steam kettle and the fuel and electric boilers are not recorded | batch | D: rows added; fixed in `7527e235b` |
| — | `FORMATS.md` | The `icheme-42` paragraph names `BoilerSupply.ash` as last; the record ends with `buffer` | batch | C; fixed in `e4edb59c2`, `0a4fbc81d` |
| — | `ProcessUnitTest` neck rule | Exempts the parts the design records in `lineParts`, with no independent rebuild | batch | Recorded; the owner may want an independent check |

Open after the batch, for the owner: the replay bound in `IslandCoordinator` (package A's trace; it also covers `TowerCut`).

### Package C follow-up: the final lane's socket failure (after 9a9fd2ca2)

- Failure: `socket-every-equipment` refused every cable to the data socket of a 1.2 m SHELL_BOILER, at every heading, with "occupied" at the cell north of the case. The cause came from d060a8574; D's stop valve box (7527e235b) is not involved.
  - The case sits on its saddle. Its data gland (x 0.685, y 1.2) faces north, and its lead runs past the control cabinet (`ShellBoilerDesign.cabinet`, x 0.806–1.0, y 1.0–1.28, z 1.50–1.80).
  - The lead tube (radius 3/32, reaching x 0.779) clears the cabinet's faces by 2.7 cm. The collision the laying check reads is the solid sampled at 1/8 m, and there the cabinet fills the voxel from x 0.75.
  - `Fit.ok` tested the lead against the polygons with a 0.12 m band (to x 0.805), so it missed the collision by 1 mm.
- Fix, in the placement stage: `EquipmentServices.collisionBand` widens each lead box to every voxel centre the lead's tube reaches. The check only gets stricter. The case moves 3 cm west (socket x 0.655); no golden row changed.
- Test: `EquipmentServicesTest.everySocketsLeadClearsTheStructuresCollision` checks every gated shape and every constructor size: the lead from its seat 8 cm out to the first cell with no collision meets no collision box.
- Runs:
  - `select --since 0a4fbc81d`: 876 picks; test 3,753, holdGates 70, equipmentGates 442, 0 failed.
  - GameTests: socket-every-equipment and shell-boiler pass.

## Merge preparation (2026-12-10, branch `claude/boiler-merge-prep-b4b03b`, from `9a9fd2ca2`)

### Items

- CHANGELOG `[0.42.1] - 2026-12-10` and `mod_version` 0.42.1, the owner's choice (`57c8f1ea6`). The open items for the owner are listed in the entry.
- Tutorial (`4cba81ab9`): the still's fire step and the steam chapter's boiler, steam and kettle steps say what is now true (Open feeder, the diameter, the safety valve, steam service from the 1.25 m shell). Two terms join the glossary, `feeder` (still/fire) and `safety_valve` (steam/steam), for 49 terms. No new step: a feeder step would need its own advancement and a change to the steam chapter's pinned step list.
- Translation commit (`afed21c72`): zh_cn 157, fr_fr 120, es_es 116 and ja_jp 131 lines added or rewritten, and 12 keys removed from each. `check.js` gives OK 6679 keys for each file. `status-words.js` reports nothing new; the 9 ja_jp lines it lists are old.
- Code guide (`5fbcf92c4`): 23 chapters set to `9a9fd2ca2`. Eight of them (materials, batch-still, fluid-laws, client-kit, runtime-registry, runtime-presentation, instrument-accessories, verification-tests) had a snapshot older than `34fe76e29`. They were checked against this batch's diff only.
- Tooling cleanup: the batch touched only `tools/equipment-drawings` and `tools/heat-gui-renders`, which run again and stay. `main-reach.pl` lists 6 unreachable classes, all compat code from before the batch, and no probe or rig of the batch. No folder was removed.
- `git ls-files -i -c --exclude-standard` is empty.

### The final lane (`bash tools/merge-lane/lane.sh head` at `afed21c72`, once)

Main was at `34fe76e29`, unmoved.

| Step | Selected | Result |
|---|---|---|
| test | 617 of 808 classes | 4865 tests across the four tasks, 2 failures (below) |
| holdGates | 11 of 12 | green |
| columnGates | 74 of 88 | green |
| equipmentGates | 40 of 48 | `UnitTextTest` failed (below) |
| fluidSolverRegression | 1 | chain-100 exact (deviation 0) |
| GameTests (due: `KettleSteamGameTests` changed) | all batches | 1 required test failed: `socket-every-equipment` (below); no `fluid_presentation status=FAILED` |
| campaign (due: `BuiltInInputs` changed), watch seeds | cold 18, bundled 14, coking 36 | cold 16 clean, bundled 14, coking 30; holds identical to the stored lanes |

References: the 33 junction lines and `MIXED_GAS_COST` (newtonSolves 310) are identical to the last lane (`valve-law-final-lane`). The campaign's counters equal the `steam-wp11` lane's: cold newtonSolves 68854, bundled 13507.

Campaign holds, none new: cold 226 and 514, also held in the `steam-wp11` and `valve-law` lanes; coking 6, 246, 279, 431, 621 and 908, held in both. Cold 6 and 431, the known flip seeds, ran clean.

Printed lines: one result moved. `CrudePagesTest` WP8E_REACTIONS H-101 chloride hydrolysis went from 100.0 % (lanes of 2026-12-03 to 2026-12-09) to 92.2 %. No test asserts it. It is on main before the batch: `CrudePagesTest` run once on main `34fe76e29` (scratch worktree, since removed) prints 92.2 % (residence 335 s). The last stored lane at 100.0 % is the `steam-wp11` lane (2026-12-09); main changed code after it (`a50b6382b` and others), and no stored lane between them ran the class. The other printed differences are log-file locks and a packed size, 24531 → 24529 bytes.

Failures:

| Test | Cause | Fix |
|---|---|---|
| `UnitTextTest.everyUnitsWordsFitTheirScreens` | Batch (D6): the shell boiler's datasheet heater lines were 474 px (en), 663 px (es) and 687 px (fr), over the 411 px limit | The stack clause dropped in all five languages: en 322 and 353 px (`c434a1f06`) |
| `GuidePageTest.theMediaKeysAndTheTermStandWhereTheStepsAsk` | Merge preparation: the still chapter's pinned term list lacked the new `feeder` term | Term list updated (`c434a1f06`) |
| GameTest `cablesReachTheGlandsOfEveryEquipment` | Batch (C's `d060a8574`, the case on the saddle, probably): the shell boiler's DATA cable preview is refused as "occupied" at every heading. It passed at M verification. | Package C's thread (main thread's decision): `e2b71540a`, `EquipmentServices.collisionBand` |

### After C's socket fix (`e2b71540a`, merged at `67679dd61`)

`select --since afed21c72` picked test 175 classes, holdGates 4, equipmentGates 35, columnGates none. Regression and campaign were skipped (nothing they load changed). The GameTest step was due (`EquipmentServices`).

- Picks: test 1293 tests, holdGates 45 and equipmentGates 332, 0 failures. `UnitTextTest` and `GuidePageTest` are green on `c434a1f06`'s fixes.
- GameTests, one fresh world (190 tests): `socket-every-equipment` and every boiler batch pass. One required test failed: `sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain` ("Terminal ownership leaked"). It is a known intermittent failure (the hold-trace batch's first lane, 2026-11-30, recorded as a candidate timing race in the test's own check). The batch changes nothing it runs. Its one replay alone (`fluid-completion-budget`) passes. No `fluid_presentation status=FAILED`.
- Two stale comments fixed after the rerun, comments only, so no run: `StillFuelInventory` (the feeder screen, not Load and Take out) and `KettleDesign` (steam service is part of the layout).
- Verdict: green. The batch is ready to merge as 0.42.1.
