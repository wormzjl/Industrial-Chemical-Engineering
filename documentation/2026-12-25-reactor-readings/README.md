# Reactor readings tidied

Status: In progress since 2026-12-25, branch `claude/eager-matsumoto-a20f60`, not merged.

The owner sent a crop of a trickle-bed reactor's Overview door: "tidy up the GUI". Two faults showed in it.

## What was wrong

- Meters in two typefaces. A pressure in bar has 6 decimals (`PressureUnit.number`, the 0.1 Pa gauge resolution). That is
  more than the 5 digits a meter's window holds, so the skin wrote it as text, and cut it, beside temperatures in 7-segment
  digits. A feed of 176760.0 kg/h was cut to "176760.".
- Labels at two places. "Weighted average bed temperature" and "Allowed pressure drop" need three lines beside their box in
  the design size's door, so they stood above it, between labels that stood beside theirs.

## What changed

- `Format.meter`, used by every `Column.Reading` on every screen: a decimal number too long for the window is rounded to the
  digits it holds (1.58594 to 1.5859). The hover gives the full value, so the 0.1 Pa resolution can still be read. Entries
  (`Column.Field`) are not rounded.
- `ReactorColumn.overview`: the Readings group is now Bed temperature, Pressure drop, Flows and Conversion, and the Zones
  group is one group a zone. The plates carry the words the labels repeated; no word is abbreviated. Quench valves unchanged.
- A wall's damage mechanism and material, and a valve's trim wear, on every equipment (owner 2026-12-25, on the Corrosion
  group: "this part can be made better"): a label with its name lit in a meter's window under it (`Column.Words`,
  `Skin.words`), where a sentence in black stood close under the meters.
- The help tour's fifth stop points at the first zone's group (`group:4`).

## The sweep of the other screens (owner 2026-12-25: "Sweep other GUI and apply fix accordingly")

Every column the render tools draw was placed by a copy of `Column` that logged each label's place, its value and the width
it needs (22,602 rows of the device, machine, constructor, calculator and assembly screens, the shop, the reactor designer,
some simulator doors and the control screens).

- Cause of most labels above their box: at the design size, with its bar shown, the readings pane left a label 55 px, and
  "temperature" takes 62. The pane is 166 px, not 152 (`VesselOverview.READINGS_WIDTH`), on every Overview and on the
  Analyser, the reactor's Controls and its Catalyst page. The simulator's doors and the machine pages take 3 px more
  (`FluidGuiLayout.side`).
- The composition glass gives the 14 px and keeps at least 136 (`COMPOSITION_LEAST`), or its numbers break over two lines.
  `VesselOverviewTest` held it wider than the readings; it now holds that floor. The reactor's schematic is 136 px at the
  design size, not 150, and 150 again from a 490 px window.
- Labels that repeated their plate: the furnace's Key data is a group a coil; the reactor designer's hydrogen pressures are
  a group; "Allowance left" under Corrosion; the furnace's, the exchanger's and the air cooler's sets are "Radiant target",
  "Tube target", "Shell target" and "Outlet target", as the pump's "Discharge target".
- Two more names that stood in a sentence are `Column.Words`: the catalyst shop's Input on its Regenerate page, and the
  assembly screen's Material under Design specs, its corrosion allowance a reading of its own. The assembly screen's
  door column is 152 px at the design size, not 134, or "Diameter" stood above its box; the room comes from
  the margin beside its drawing.
- An entry at rest drops the zeros that end its number where its window is too narrow (10.200000 shows 10.2): nothing is
  rounded (`Format.entry`). A "Controller:" line shows its value to a meter's digits.

Still above their box at the design size, by the kit's rule: "High pressure alarm" (boiler), "Clean conductance remaining"
(a side's deposit), "Dissolved solids target" with its unit (simulator), rows with steppers, the column calculator's narrow
panes. In the small window (320 by 240) one word often does not fit beside its box.

## Nitrogen in the Contents table (owner 2026-12-25: "Add the row")

The tag `nitrogen` had a unit and stood on a cut's hover, but the whole stream's reading never took it. `StockContents.Reading`
and `FluidView.Contents` end with it now (wt% of the oil), and `ContentsTable` shows it under the sulfur, 0.00 too; the
column's streams carry it after the water's readings (`AssemblyNetwork`), and the simulator's stream results list it. Display
only: no saved format and no protocol number moves. A few mg/kg read "<0.01", as sulfur does. The crude's assay sheet
(`CrudeEntries`) has no nitrogen entry.

The H/C ratio (owner 2026-12-25: "Possible to put a H/C ratio?") closes the oil's group: hydrogen atoms per carbon atom from
the components' formulas, plus `hydrogen_taken`, less `hydrogen_given` (`StockContents.hydrogenCarbon`). It counts molecules
of five carbons up, as an analysis of a stabilised liquid does, or the gas over an oil would raise it. Light, medium and heavy crude read 1.84, 1.73 and 1.61. The cuts read 2.16
(lightest) to 1.36 (heaviest); a cut's formula is fixed, so the ratio moves with the mix of cuts and the hydrogen account.

## Open

- The translation commit: `LanguageFilesTest`, `UnitTextTest` and `SimulatorColumnsTest`'s Chinese doors (two new lines) wait for it. `git diff c4ed27224 -- en_us.json` lists the keys.
- Six or more whole digits (176760 kg/h) are still text, not 7-segment digits: the window holds five. Seven or more are cut
  (6000000 Pa reads "600000"), as before this change.
- `SimulatorRender` without `-Donly` stops at its second sheet: it asks for streams the crude unit example no longer has
  (S-5, S-7 to S-9). The unit doors only it draws were checked by their labels' widths, not on a sheet.
- Not seen in a client: judged by tests and software renders.

## History

- 2026-12-25: built; renders with `GuiPrototypes -Donly=reactor-overview-built`.
- 2026-12-25: the 355 test classes `select` picked pass (2313 tests; the two that wait for the translations left out).
- 2026-12-25: the wall's and the trim's names in windows; the classes `select` picked pass again.
- 2026-12-25: the sweep. `select`'s classes: 2044 tests, one failure, the Chinese doors that wait for the translations. The
  assembly screen's widths after it: the 57 classes `select` picked pass.
- 2026-12-25: nitrogen in the Contents table. `select`'s classes: 3444 tests, the same one failure. `select` names the GameTests
  and the campaign as due (`AssemblyNetwork`, `FluidView`): not run.
- 2026-12-25: the H/C ratio. `select`'s classes: 3445 tests, the same one failure; the equipment gates passed on a second run, the
  first stopped when the machine ran out of memory.
