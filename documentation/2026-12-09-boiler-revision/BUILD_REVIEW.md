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
equipmentGates 39/45): the engine classes are loaded everywhere. **The full selection did not run**; it went to the
main thread as a decision. What ran is a subset of it: the added and edited classes, and the gates that these
changes could trip:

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
`LanguageFilesTest` and `UnitTextTest` not run (translation commit).

GameTests (`runFluidGameTestServer -PfluidGameTestBatches=still-unloaded-fuel,still-feeder,shell-boiler-ports,shell-boiler`):
4 of 4 passed; after the fly ash assertions, `still-feeder` and `shell-boiler-ports` again 2 of 2.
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
