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

## Open

- The translation commit: 4 new keys, 7 changed labels, 1 changed tour line, 2 removed keys (`device_group.reactor_zones`
  and its hint), and 3 labels that lost their ": %s" (`wall_mechanism`, `wall_material`, `trim_wear`). `LanguageFilesTest` and `UnitTextTest` wait for it.
- Six or more whole digits (176760 kg/h) are still text, not 7-segment digits: the window holds five. Seven or more are cut
  (6000000 Pa reads "600000"), as before this change.
- Not seen in a client: judged by tests and software renders.

## History

- 2026-12-25: built; renders with `GuiPrototypes -Donly=reactor-overview-built`.
- 2026-12-25: the 355 test classes `select` picked pass (2313 tests; the two that wait for the translations left out).
- 2026-12-25: the wall's and the trim's names in windows; the classes `select` picked pass again.
