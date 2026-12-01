# Cabin heater: the convection walkway

Branch `claude/cabin-walkway-749a91`, from `569e0c808`. A sub-thread of batch `2026-12-01-equipment-visual-refinements`. The owner wrote "Large furnace top platform is too big to be real" and chose "1 m walkway round box".

## Expected

A real cabin heater has a narrow walkway at the foot of the convection section (read in the code: `Access` follows OSHA 1910.23/.29 and API 560 12.4.1). It serves the section's casing, header boxes and doors. It is about 0.75 to 1.2 m wide (from memory, plant practice), with a 1.07 m handrail, a mid rail and a toe board (`Access.RAIL`, `MID_RAIL`, `TOE`). It is reached by a caged ladder. There is no deck over the radiant roof's slope.

## What the code did

`CabinHeaterDesign.build` drew one deck on each side, from the convection box to the eave wall line (width |wall − edge| + 0.12) over the whole cell length. Each deck had a walk-through ladder from the highest side walkway against the wall.

| Size (w × L, cells) | Deck per side (width × length) | Both decks, m² |
|---|---|---|
| SMALLEST 4 × 6, 1 | 1.32 × 6 | 16 |
| SINGLE 8 × 16, 1 | 2.52 × 16 | 81 |
| CABIN_HEATER 8 × 28, 2 | 6.52 × 14 | 183 |
| LARGEST 12 × 48, 2 | 10.12 × 24 | 486 |

## The change

- Walkway `ROOF_WALK` = 1.0 m wide. That leaves 0.75 m clear between the casing gap and the handrail's 0.2 m collision band, enough for a 0.6 m player on whole-voxel collision. `Access.MIN_DECK` (1.35 m) is used only where a ladder starts, on the landing.
- **The walkway is a U, not a full ring.** It runs along both long sides of the convection section on brackets off its casing, round the back corners (no brackets beyond the casing), and across the back behind the back header box (brackets off it). The front has no crossing because the convection inlet and outlet stand on the front header box at the walkway's height, and their pipes leave straight ahead. The parent was told at once (option A).
- Level: unchanged, `ceil(yr + 0.05)`, the old deck's. The deck top is 0.18 to 1.18 m over the box's foot.
- Ladder: one, caged where the climb passes 2.7 m (`Access.caged`). It goes up the back gable and is walked through onto the back crossing, 0.6 m in from the corner. It stands on the side whose highest side walkway already runs to the back end with a closed end: the left on an odd walkway count, else the right. That walkway now goes on past the back end (open there) to a landing behind the gable: `Access.MIN_DECK` deep, clear of the radiant crossover (z ≥ back + 0.6 + 1.0). The landing runs inward to the ladder. Its inner edge is railed except at the ladder, and so is the walkway's inner edge beyond the wall end. The landing and the walkway's end stand on four 0.2 m posts from grade, with two beams.
- Climbs: SMALLEST from the hearth walkway (3 → 9, 6 m; its walls are under 6 m, so there is no eave walkway), SINGLE and CABIN_HEATER 9 → 14 (5 m), LARGEST 13 → 19 (6 m). All are caged and under `Access.MAX_CLIMB`.
- The side wall loses its convection ladder. Peep doors are now drawn in that bay over the highest walkway too, and the hearth access door no longer avoids it.
- Twins: the convection section is one box over both cells and the aisle, so it gets one walkway. The aisle between the cells is unchanged.
- New area, both sides plus the back (LARGEST): 2 × 1.0 × 25.6 + 5.5 × 1.0 ≈ 57 m², down from 486 m².

## Footprint and layout rows (owner approval needed)

The landing and its posts reach 2.95 m behind the back header box line. The mesh's z extent grows by about 2 m at the back: SMALLEST 8.05 → 10.24, SINGLE 18.08 → 20.11, CABIN_HEATER 17.08 → 19.11, LARGEST 27.11 → 29.24. `EquipmentLayoutGoldenTest` showed the CABIN_HEATER rows move: box z 9 → 11 (4 × 6) and 18 → 20 (8 × 28), shell cells 464 → 531 and 2788 → 2577, and the service case's terminal cell 6,1,6 → 7,1,9 on the 4 × 6. The pipes (ports) are unchanged. The layout revision went 3 → 4 and the table was rewritten. The moved rows are listed under Tests.

Auto-placed parts that moved with the geometry: the service case and its sockets now stand on a landing post (SMALLEST, LARGEST), and one W017 sign moved along the wall (all sizes). On SINGLE that sign is on the gable side.

## Polygons by material (before → after)

| Size | Total | GRATING | HANDRAIL | STEELWORK | Others that changed |
|---|---|---|---|---|---|
| SMALLEST | 3683 → 3642 | 24 → 48 | 1300 → 1137 | 446 → 484 | MACHINE 112 → 130, PIPE 318 → 340, FLANGE 201 → 209, OPENING 23 → 31, DATA/FE 6 → 8 (service case on the post) |
| SINGLE | 6843 → 6838 | 34 → 58 | 2068 → 1965 | 1062 → 1124 | MACHINE 420 → 432 (doors) |
| CABIN_HEATER | 9359 → 9386 | 34 → 58 | 2044 → 1961 | 1124 → 1198 | MACHINE 720 → 732 |
| LARGEST | 14934 → 14937 | 44 → 68 | 2884 → 2769 | 2020 → 2094 | MACHINE 1688 → 1700, PIPE 1716 → 1724 |

The walkway is shorter but has more pieces, so handrail falls and grating and steelwork (posts, beams, brackets) rise. Totals are within ±1 %.

## Port access (parent's added requirement, open)

All cabin ports are on the front face, normal −z. The radiant header boxes stand 0.6 m proud on the front end wall, near both side walls, from the floor to y1 − 0.4. Inside the footprint only a 0.4 m strip is left in front of them, and the nozzle stubs fill it.

| Port (SINGLE 8 × 16 / twin 8 × 28) | Height | Reached from |
|---|---|---|
| FUEL | 1.5 | grade |
| RADIANT_OUTLET | 3.5 | single: diagonally 1.2–1.5 m from the hearth walkway's front end; twin (aisle middle): **none** |
| RADIANT_INLET | 10.5 | single: diagonally 1.2–1.5 m from the eave walkway's front end (1.4 m over its deck); twin: **none** |
| CONVECTION_OUTLET | 14.5 | 0.4 m over the convection walkway, but 1.6–3.3 m sideways of its front end: **none** in front |
| CONVECTION_INLET | 16.5 | 2.4 m over the convection walkway (2.0 m on the twin): **none** |

Decks in front of the ports must stand past the front face (z < 0). That is the brief's stop condition, so it went to the parent as a decision with a drawing (`tmp/cabin-walkway/ports-decision.png`): A, a front gallery past the footprint, one per port level, stopping 0.45 m beside each pipe column; B, inside the footprint only (convection landings on the twins); C, move the ports (not this thread's call). Nothing is built for it yet.

Vertical heater (read from `VerticalHeaterDesign`, not rendered): RADIANT_OUTLET at floor + 0.5 is reached from the hearth ring, which stops 0.6 m either side of the front. CONVECTION_OUTLET, 0.5–1.5 m over the roof, is reached from the roof deck, whose rail is open at the front. RADIANT_INLET is about 1 m under the roof's edge: only from above. CONVECTION_INLET is 2 m or more over the roof: none. FUEL is from grade.

## Tests

U walkway run (code at revision 3): `test` 2373/2373 pass, `holdGates` 57/57 pass, `equipmentGates` 363/364. The one failure was `EquipmentLayoutGoldenTest.everyLayoutIsTheRecordedOne`, as expected. After the revision went 3 → 4 and the table was rewritten, that test passed alone. Moved rows (owner approval):

| Row | Before (rev 3) | After (rev 4) |
|---|---|---|
| 4 × 6 | box 9 20 9, shell 464, terminal 6,1,6 | box 9 20 11, shell 531, terminal 7,1,9 |
| 8 × 28 | box 23 26 18, shell 2788, terminal 20,1,15 | box 23 26 20, shell 2577, terminal 20,1,15 |
| 12 × 48 | box 31 34 28, shell 6182, terminal 28,1,25 | box 31 34 30, shell 5527, terminal 29,1,28 |

The pipes are unchanged in all three rows, and interior is unchanged.

Selection: `node tools/merge-lane/affected.mjs select --since 569e0c808` → test 374/684, holdGates 5/11, equipmentGates 39/39 (598 filter lines), less `LanguageFilesTest` and `UnitTextTest`. Run with `--max-workers=4 -PlaneTests=tmp/cabin-walkway/picks.txt --init-script tools/merge-lane/record.init.gradle`.

## Renders (worktree `tmp/`, not tracked)

- Drawings: `tmp/equipment-drawings/cabin-before/`, `tmp/equipment-drawings/cabin-after/` (sheets and geometry).
- Textured: `tmp/cabin-walkway/tex-before/`, `tmp/cabin-walkway/tex-after/`.
- Before/after sheet: `tmp/cabin-walkway/before-after.png`.
- Port decision drawing: `tmp/cabin-walkway/ports-decision.png`.
- Polygon counts: `tmp/cabin-walkway/count-before.txt`, `count-after.txt`.
