# 2026-12-11 crude heater outlet

The sizing sheet's crude heater H-101 fires its coils with the outlet at the column's flash zone, as the test world's does, so
the sheet and the world agree on the heat into the charge, the condenser, the bottoms and the draws. The follow-up of batch
`2026-12-10-test-world-utilities` (its review, item 4).

Status: merged into main as 0.43.1 on 2026-12-11 (final lane passed at `22c63c261`), branch `claude/crude-heater-gap` from `main`
at `5f66f880e` (0.43.0).

## Documents

- [CRUDE_HEATER_OUTLET_REVIEW.md](CRUDE_HEATER_OUTLET_REVIEW.md): expected behaviour, what the code did, the probe's
  measurement, the fix, decisions D1 to D9, the moved references and the verification.

## Code areas

- `science/flowsheet/unit/FiredHeaterUnit`: the coil outlet pressure (`PRESSURE`) and the pass valves.
- `science/flowsheet/sizing/PathWalk`, `SheetSizing`: paths end at a held heater's set and start at its outlet.
- `client/gui/flowsheet/UnitDoors`, `NoteText`: the heater door's Outlet pressure entry and Pass valves meter; the note.
- `testworld/CrudeUnitPlant`: H-101's set (`HEATER_OUTLET_RISE`), the tower's cells.
- `assets/icheme/flowsheet_examples/crude_unit.json`: rewritten by `tools/crude-unit-sample`.

## History

- 2026-12-11: probe (`tmp/heater-gap/`, not tracked) measured the gap on the plant's sizing sheet: with the coil outlet at
  287.9 kPa the sheet's heat into the charge, condenser, bottoms and draws land within 0.4 MW and 0.7 K of the world's report.
  Built the heater's coil outlet pressure, the paths and the door (D1 to D6); the plant's sheet sets 2.9 bar; the world's sizing
  passes with a column of 8.0 m and a tower of three 12 m cells (D4).
- 2026-12-11: verified in the thread `heater-gap-verify` (merged at `b23c3c4bb`): selected tests green but the three translation
  tests; moved pins updated with their old values (D7, D8); GameTests 5 of 5 and the control yard 15 of 15; the 15-minute hold
  30 of 30 steady, the world's condenser 33.56 MW against the sheet's 33.62 MW.
- 2026-12-11: merge preparation on the owner's word: CHANGELOG, translation commit `7b92a1314`, code guide, tutorial no change
  (D9), tooling cleanup (no tool folder); final lane next.
- 2026-12-11: final lane: tests 1 160 passed; one GameTest's dropped-item check failed in two full runs and passed alone, its
  message now names the item (`22c63c261`), and the GameTest step passed 190 of 190. Lane passed at `22c63c261`.
- 2026-12-11: merged into main as 0.43.1 (owner's choice).

## Open items

- `RegistryFirstGameTests.aBrokenLineIsSetBackFromTheRegistry` saw a dropped item near its line in two full GameTest runs, not
  alone nor in a third full run; its message now names the item.
- `small_crude_unit.json` still lets its charge down after its heater (D5).
- The world's PA 3 cooler and E-101 run after the desalter's valve, near 7 bar; whether they boil there is not checked.
- The world's E-101 cools the residue to 440.7 K, under the sheet's set 473.15 K, so the world's heater fires about 6.7 MW less
  than the sheet's; the charge's heat agrees.
