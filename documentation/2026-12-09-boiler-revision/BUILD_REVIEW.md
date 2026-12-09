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
| `ShellBoilerGameTests`, the empty drum's low-low and the firing's start | 1.33 m³ on the 1.2 by 3 m drum, "about 18 000 ticks" (the comment's estimate) | 1.89 m³ on the 1.2 by 4 m drum (M's length), the firing at tick 18 290 (liquid 1.90 m³) | the drum fills at its feed bound, 0.49 kg/s on 0.59 MW; passes |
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
- Last: "facts corpus images" (`compat/fluid/schema-37-internals`), to be written again after package B's facts merge.
