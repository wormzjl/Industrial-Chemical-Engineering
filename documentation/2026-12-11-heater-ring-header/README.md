# 2026-12-11 heater ring header

The owner's report: the burners' fuel ring under a vertical cylindrical heater drew as flat, twisted strips with a thin line
under them. The fix is in the mesh kit's torus, which every drawn bend uses.

Status: merged into main as 0.43.2 on 2026-12-12 with three other batches (final lane passed at `3d3c23022`), branch `claude/heater-ring-header` from `main` at `58c15db6c` (0.43.1), through `claude/four-batch-merge`.

## Expected behaviour and what the code did

- The ring header is a round pipe on a circle of 0.2 diameters (2.4 m on the 12 m heater, 0.5 m on the 2.5 m one), 0.04 +
  0.004 diameters thick (88 mm, 50 mm), with a riser up to each burner (3 to 16).
- `VerticalHeaterDesign` drew it as one `Mesh.torus` segment between burners. A segment's facets run straight between its two
  end sections, a chord, which sags inside the arc by `bend (1 - cos(step/2))`: 117 mm on the 12 m heater with ten burners,
  250 mm on the 2.5 m heater with three. Both exceed the tube's radius (88 mm, 50 mm), so the arc point the torus oriented each
  facet against lay outside the chord's pipe. The outer faces turned inward: the game culled the near side of the ring and
  shaded what was left dark, so from outside the ring read as a flat strip on top with a dark line under it. The far side, seen
  from inside, looked whole. Every heater size was affected; no other bend in the game is coarse enough to sag that far.

## The fix

- `Mesh.torus` splits each asked segment into the fewest equal pieces (at most `MOST_SPLIT` = 16) that sag at most half the
  tube's radius (`Mesh.torusSplit`). The asked segment ends stay vertices, so the ring keeps one section at each burner and the
  risers meet it as before. Each piece's facets face away from the middle of its own chord, which lies inside its pipe.
- The fuel nozzle roots on the ring's drawn centre line (`Mesh.drawnBend`). With an even burner count it stood on the old
  chord's line, 15 cm inside the new ring's on the 12 m heater; the odd and even cases are now one rule.
- Layout revisions: vertical heater 6, motor and generator 6 (their large machines' lifting eyes are coarse tori too). The
  layout table moved only in shell cells (7.5 m heater 1223 to 1226, 20 MW generator 112 to 113); no nozzle pipe block moved.
- Cost: at most about 160 more triangles per heater (ten burners, 12 m: 10 segments became 20).

## Verification

- `ProcessUnitTest.aCoarseTorusFacesAwayFromItsCentreLine`: the largest and least heaters' rings face away from their centre
  lines, shade the same way, split whole, and `drawnBend` lies on the drawn chords.
- Selected tests (`affected.mjs select --since 58c15db6c`, 824 classes): 3969 tests, one failure, the layout table, taken after
  the revision bumps. Then `select --since 136796f4c`: 3757 tests, all passed; `select --since 4ea46a926` for the nozzle: 3969
  tests, all passed.
- Left out of the lane and failing on `main` alike (run by name at `58c15db6c`, the same failures): `ProcessUnitTest.
  everyNozzleNeckAtItsLargestStandsClear` (feedwater necks of the stirred reactor and grate boilers) and
  `aColumnNozzleTakesTheLargestPipeItsPlaceClears` (a 3 m column's reflux); `left-out.txt` still says "no failure in 17 lanes".
- Renders: `tools/equipment-drawings` for `VERTICAL_HEATER` and `GENERATOR_LARGE`, and a close-up of the ring from the exported
  geometry with back faces culled as the game does (`tmp/heater-ring/`, not tracked): the near side of the ring was a strip
  and a line, and is now a round pipe at both sizes.
- Code guide: `equipment-geometry.md` (the `Mesh` row: `torus` split, `MOST_SPLIT`, `torusSplit`, `drawnBend`), `equipment-designs.md` (the vertical heater's fuel root, layout revisions, the torus test).
- Tutorial: no change.

## History

- 2026-12-11: diagnosed from the owner's screenshot and reproduced in a close-up render; torus split and facing (`136796f4c`),
  layout revisions and table (`4ea46a926`), fuel nozzle on the drawn ring (`d4ba23498`); selected tests all passed.
- 2026-12-11: final lane passed at `3d3c23022` in the four-batch merge (tests 2998 passed, GameTests 190 of 190, campaign
  cold 16 of 18, bundled 14 of 14, coking 30 of 36 clean, the same held seeds and counters as the last stored lane).
- 2026-12-12: merged into main as 0.43.2 (owner's choice) with the heater ring header, boiler one pressure, nozzle neck gates and minor tasks batches.

## Open items

- Merge preparation on the owner's word: CHANGELOG, version (a patch), code guide (the mesh kit's torus), tutorial no change,
  no translation (no `en_us.json` change), the final lane with its GameTest step (`select` marks it due for `Mesh.java`).
- Not seen in a client.
