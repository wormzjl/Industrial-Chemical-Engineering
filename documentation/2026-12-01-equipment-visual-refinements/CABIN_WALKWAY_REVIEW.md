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

Decks in front of the ports must stand past the front face (z < 0). That is the brief's stop condition, so it went to the parent as a decision with a drawing (`tmp/cabin-walkway/ports-decision.png`): A, a front gallery past the footprint; B, inside the footprint only; C, move the ports. **The owner chose A.**

### The front gallery (second commit)

- `GALLERY` = 1.3 m deep. The hearth, eave and own-level galleries stand from 0.05 m to 1.35 m in front of the most forward port face, on posts.
- Level, per port (fuel from grade): the highest side walkway level (hearth, side walkway) whose deck top lies 0.3 to 1.5 m under the port. Otherwise the port gets a level of its own, 1.375 m under it, on the port's side of its pipe column, reached by a ladder (walked through, caged above 2.7 m) from the walkway under it.
- The convection section's two ports are stacked 2 m apart at one column. They share **one deck** across the front header box, at the convection walkway's level and joined flush to both convection walkways. It stands against the header box on brackets off it, with no posts and no ladders. The outlet is 0.38 m over the deck top. The inlet is 2.38 m over it, reached by jumping (owner: "player can jump"). Owner, in this session: the first render of two decks at different heights on 14 m posts "doesn't look good". The owner chose "One deck, brackets", then "One deck 1 m up" (the step beside the inlet fitted only the large heaters), then "Deck at walkway level".
- Pieces: each gallery leaves out every port column whose block row it fills (its deck's row and its handrail's row). The pieces stop `CLEAR` = 0.06 m short of the column's block faces, because the cells a facet reaches belong to the unit, and the end rails' posts stand half a bar (1/32 m) past the piece. The player's pipe runs straight out between closed piece ends.
- Joins: each side walkway at a gallery's level comes forward to the gallery's back edge with a piece railed on both edges. Its closed front end opens, or, where a side-step ladder stands at the front, the piece starts beside the ladder. The convection walkways come forward to the header box face.
- Rails: front edge and closed ends on every piece. The back edge is railed except where the walkways join or a ladder lands, and except along the header box on the convection deck.
- Supports for the lower galleries: 0.2 m posts from grade at both edges, inside the side walls' lines (the ends over the walkway bands cantilever, clear of the grade climbs at the corners), every 3 m or less, none in a port's column, with a 0.2 m beam under each deck there. Solids and collision come from `platform`, `rails`, `post` and `beam`, as for the back landing.

| Port | SMALLEST 4 × 6 | SINGLE 8 × 16 | twin 8 × 28 | LARGEST 12 × 48 |
|---|---|---|---|---|
| FUEL | grade (1.5) | grade | grade | grade |
| RADIANT_OUTLET | hearth gallery 3 (0.38) | hearth 3 (0.38) | hearth 3, both pieces (0.38) | hearth 3 (0.38) |
| RADIANT_INLET | own level 5 (1.38), caged ladder from the right hearth walkway | eave gallery 9 (1.38) | eave 9, both pieces (1.38) | eave 13 (1.38) |
| CONVECTION_OUTLET | convection deck 9 (0.38) | 14 (0.38) | 14 (0.38) | 19 (0.38) |
| CONVECTION_INLET | convection deck 9 (2.38, jump) | 14 (2.38, jump) | 14 (2.38, jump) | 19 (2.38, jump) |

In brackets: the port's height over the deck top, m. Every port is reached. The convection inlet is above the 0.3 to 1.5 m band; the owner accepts reaching it by jumping.

Drawn extents in the export frame (front port face to the back): all four sizes run from z 0.64, which is 1.36 m in front of the radiant faces at z 2.0. Back ends: SMALLEST 12.24, SINGLE 22.11, CABIN_HEATER 21.11, LARGEST 31.24. The box grows 2 blocks at the front (owner: overhang accepted) and 2 at the back.

Layout rows, revision 4 → 5:

| Row | rev 4 | rev 5 |
|---|---|---|
| 4 × 6 | box 9 20 11, shell 531, pipes z −1, terminal 7,1,9 | box 9 20 13, shell 591, pipes z +1, terminal 7,1,11 |
| 8 × 28 | box 23 26 20, shell 2577, pipes z 0/−1, terminal 20,1,15 | box 23 26 22, shell 2889, pipes z 2/1, terminal 20,1,17 |
| 12 × 48 | box 31 34 30, shell 5527, pipes z 0/−1, terminal 29,1,28 | box 31 34 32, shell 6099, pipes z 2/1, terminal 29,1,30 |

The ports keep their place on the furnace. Their pipe cells and the terminals move +2 in z relative to the box origin only because the box now starts 2 blocks further front. The pipe cells now lie inside the drawn box, in the gallery's gaps, and stay free (`ShapeRasterizerTest.nozzlesEndOnBlockFacesWithRoomForAPipe`).

Gallery polygons (U walkway → gallery):

| Size | Total | GRATING | HANDRAIL | STEELWORK |
|---|---|---|---|---|
| SMALLEST | 3642 → 4346 | 48 → 93 | 1137 → 1685 | 484 → 595 |
| SINGLE | 6838 → 7698 | 58 → 118 | 1965 → 2573 | 1124 → 1316 |
| CABIN_HEATER | 9386 → 10446 | 58 → 118 | 1961 → 2649 | 1198 → 1510 |
| LARGEST | 14937 → 16181 | 68 → 128 | 2769 → 3521 | 2094 → 2526 |

No other material changed. Renders: `tmp/equipment-drawings/cabin-gallery/`, `tmp/cabin-walkway/tex-gallery/`, sheet `tmp/cabin-walkway/before-after-gallery.png` (before | U walkway and gallery).

### The back galleries (third commit)

Owner, after the gallery: "platform should cover the back as well", then the choice "Back gallery, all levels".

- At the hearth's level and at each side walkway's level there is a deck `Access.MIN_DECK` (1.35 m) deep across the whole back. It runs from 1.6 m to 2.95 m behind the radiant back wall: behind the convection walkway's crossing, and clear of the radiant crossover, which ends 1.11 m behind the wall. Each deck is joined to both side walkways by pieces railed on both edges, so every level now runs round the heater. Where a walkway's side-step ladder stands at the back, the piece starts beside the ladder.
- The gable landing is now the top back gallery. The convection walkway's ladder stands on it as before.
- Supports: 0.2 m posts from grade at both edges, inside the side walls' lines, every 3 m or less, with a beam under each deck there. The box keeps its size: the galleries stay inside the old landing's extent (back end z 12.11 / 22.11 / 21.11 / 31.11 in the export frame).

Layout rows, revision 5 → 6 (pipes unchanged):

| Row | rev 5 | rev 6 |
|---|---|---|
| 4 × 6 | shell 591, terminal 7,1,11 | shell 610, terminal 6,1,8 |
| 8 × 28 | shell 2889, terminal 20,1,17 | shell 3145, terminal 20,1,17 |
| 12 × 48 | shell 6099, terminal 29,1,30 | shell 6746, terminal 28,1,27 |

The service case moves with the posts on the 4 × 6 and 12 × 48.

Polygons (front gallery → back galleries):

| Size | Total | GRATING | HANDRAIL | STEELWORK | Others |
|---|---|---|---|---|---|
| SMALLEST | 4346 → 4379 | 93 → 98 | 1685 → 1718 | 595 → 632 | the service case's mount: DATA/FE 8 → 6, FLANGE 209 → 201, OPENING 31 → 23, PIPE 340 → 318 |
| SINGLE | 7698 → 7988 | 118 → 138 | 2573 → 2773 | 1316 → 1386 | |
| CABIN_HEATER | 10446 → 10898 | 118 → 138 | 2649 → 2921 | 1510 → 1670 | |
| LARGEST | 16181 → 17087 | 128 → 163 | 3521 → 4088 | 2526 → 2838 | PIPE 1724 → 1716 |

Renders: `tmp/equipment-drawings/cabin-ring/`, `tmp/cabin-walkway/tex-ring/`, sheet `tmp/cabin-walkway/before-after-ring.png`.

### No middle level (fourth commit)

Owner, pointing at the 12 × 48 heater's middle back deck and then at its side: "remove the middle level for large furnace", "side as well". On the 9 m caged-ladder limit (owner decision C1, `Access.MAX_CLIMB`): "one 10m ladder and remove that rule forbidding long ladders".

- The cabin heater has at most two side levels: the hearth walkway and, on walls 6 m or more, the eave walkway. There is no walkway between them. Before, the largest sizes had one at 8 m.
- One side-step caged ladder now climbs from the hearth walkway to the eave walkway, 10 m on the 12 × 48. The cabin heater no longer refers to `Access.MAX_CLIMB`.
- The back and front galleries follow, at those two levels only. The middle row of peep doors goes with its walkway.
- Only sizes with walls over 11.4 m change; the other three reference sizes are unchanged. The 12 × 48 goes from 17087 to 16093 polygons: GRATING 163 → 138, HANDRAIL 4088 → 3617, MACHINE (doors) 1700 → 1604, STEELWORK 2838 → 2436.
- Layout revision 6 → 7: on the 12 × 48 the shell goes 6746 → 6516. Pipes and terminal are unchanged. The other rows change only their revision number.
- Removing `Access.MAX_CLIMB` itself touches about 12 other equipment kinds (columns, reactors, chimneys, FCC, gasifier, cyclone, adsorber). It is not done here; it is proposed as its own task.

Renders: `tmp/equipment-drawings/cabin-final/`, `tmp/cabin-walkway/tex-final/`, sheet `tmp/cabin-walkway/before-after-final.png`.

### No rest platforms anywhere (fifth commit)

Owner: "remove that rule forbidding long ladders", then "Yes, all kinds". Decision C1 (2026-10-18: a rest platform every 9 m of caged ladder, `Access.MAX_CLIMB`, the old OSHA 1910.27 30 ft rule) is revoked, except on columns (below).

- `Access.MAX_CLIMB` is gone. `Access.climbs` returns only the wanted levels and the top. `ProcessUnit.climb` is one walk-through ladder (`climb(run, base, top, at)`); its rest deck, posts and beams went.
- Callers simplified: adsorber, cabin heater, cooling tower, cyclone, gasifier feed floor, sphere and stirred reactor each lose their rest-platform supports. Also changed: the ebullated bed's bay level (always a metre over the bottom tangent), `HydroprocessingParts.offTangent` (no climb-length condition), and the gasifier's `rests()`, which was removed. Javadoc in the chimney, FCC, trickle bed and vertical heater was updated, and the code guide's `equipment-designs.md` and `cooling-towers.md`.
- **Columns keep their landings** (owner's choice "Columns keep landings"). Without them, a 0.5 m × 22 m column's single ladder took one back diagonal over its whole height. The nozzle placer then lost every row on that side, and the reflux nozzle ended up against the vessel and past the box (`ShapeRasterizerTest` `nozzlesEndOnBlockFacesWithRoomForAPipe`, `vesselStandsOnTheGroundAndFillsItsBox`). `ColumnStructure.MAX_CLIMB` = 9 is now the column's own constant; the column layouts are as before.
- Kept: service levels that serve something (column manways, the vertical heater's peep-door rows, the gasifier's decks every 8 m, the FCC's wanted rings). They are not rest platforms. Removing them, as on the cabin heater, would be the owner's call per kind.
- Layout rows that moved (revisions bumped: adsorber 1 → 2, cyclone 1 → 2, ebullated bed 1 → 2, FCC 1 → 2, trickle bed 1 → 2, gasifier 1 → 2, cooling tower 3 → 4, chimney 2 → 3):

| Kind | Rows moved | Box smaller | Pipe cells changed |
|---|---|---|---|
| ADSORBER | 1 | 1 (4.6 × 2: z 17 → 16) | 0 |
| CYCLONE | 1 | 1 (2.0: x 7 → 5) | 1 (x −2, the box origin only) |
| EBULLATED_BED_REACTOR | 2 | 0 | 0 |
| FCC_CONVERTER | 3 | 0 | 0 |
| FLUIDIZED_BED_GASIFIER | 3 | 0 | 0 |
| INDUCED_DRAFT_COOLING_TOWER | 3 | 3 (x −2) | 0 |
| STEEL_STACK | 3 | 0 | 0 |
| TRICKLE_BED_REACTOR | 1 | 0 | 0 |

The natural draft cooling tower, brick chimney and flare stack rows change only their revision number (same design as a moved kind).
- Tests changed: `ProcessUnitTest.climbsRestAtMostNineMetresApart` became `climbsStopOnlyAtTheWantedLevels`, `aTallHeaterRestsItsClimbs` became `aTallHeaterClimbsToItsFloorInOne` (no deck under the floor), the per-ladder 9 m assertions were removed from `ProcessUnitTest` and `ShapeRasterizerTest`, and `ColumnStructureTest` reads `ColumnStructure.MAX_CLIMB`. Moved results in `pipe-reflections.csv` (body polygons without pipework, NORMAL / LOW; pipework counts unchanged): cyclone 8854 → 8554 / 8390 → 8090, adsorber 15204 → 14940 / 11532 → 11268, trickle bed 9842 → 9371 / 8077 → 7606, ebullated bed 39281 → 35508 / 30243 → 26334, FCC 62889 → 62208 / 62311 → 61630, gasifier 50956 → 48403 / 41194 → 38641.
- Renders of the default sizes: `tmp/cabin-walkway/no-rests.png` (adsorber, cyclone, gasifier, induced draft tower, the 38 m steel stack on one ladder).

Vertical heater (read from `VerticalHeaterDesign`, not rendered): RADIANT_OUTLET at floor + 0.5 is reached from the hearth ring, which stops 0.6 m either side of the front. CONVECTION_OUTLET, 0.5–1.5 m over the roof, is reached from the roof deck, whose rail is open at the front. RADIANT_INLET is about 1 m under the roof's edge: only from above. CONVECTION_INLET is 2 m or more over the roof: none. FUEL is from grade.

## Tests

U walkway run (code at revision 3): `test` 2373/2373 pass, `holdGates` 57/57 pass, `equipmentGates` 363/364. The one failure was `EquipmentLayoutGoldenTest.everyLayoutIsTheRecordedOne`, as expected. After the revision went 3 → 4 and the table was rewritten, that test passed alone. Moved rows (owner approval):

| Row | Before (rev 3) | After (rev 4) |
|---|---|---|
| 4 × 6 | box 9 20 9, shell 464, terminal 6,1,6 | box 9 20 11, shell 531, terminal 7,1,9 |
| 8 × 28 | box 23 26 18, shell 2788, terminal 20,1,15 | box 23 26 20, shell 2577, terminal 20,1,15 |
| 12 × 48 | box 31 34 28, shell 6182, terminal 28,1,25 | box 31 34 30, shell 5527, terminal 29,1,28 |

The pipes are unchanged in all three rows, and interior is unchanged.

Gallery run (layout revision 5, the table rewritten): `test` 2373/2373, `holdGates` 57/57, `equipmentGates` 364/364, all pass. Two gates failed on the first gallery draft and were fixed before this run:
- `ShapeRasterizerTest.nozzlesEndOnBlockFacesWithRoomForAPipe`: the end rails reached 1/32 m into the pipe cells, so `CLEAR` was added.
- `EquipmentServicesTest`: the service case moved onto the outermost gallery post, and its cable lead hit the hearth grade ladder. Posts now stay inside the wall lines.

Back-gallery run (layout revision 6, the table rewritten): `test` 2373/2373, `holdGates` 57/57, `equipmentGates` 364/364, all pass.

No-middle-level run (layout revision 7): `test` 2373/2373 and `holdGates` 57/57 pass. `equipmentGates` was 363/364: `ProcessUnitTest.heatersCarryWalkableDecksAndClimbableLadders` asserted the 9 m limit (C1) on the 12 × 40 heater's 10 m climb. The test now exempts the cabin heater as it does the tank, and the class then passes its selected methods. Running the class whole also ran three methods that `left-out.txt` keeps out of the selection. They failed on a gas turbine, a centrifugal compressor and a combustion engine, none of them a cabin heater. Not investigated.

No-rest-platforms run (24 files changed since 569e0c808; selection test 395 classes): `test` 3177/3177, `holdGates` 61/61, `equipmentGates` 364/364, all pass. The first run failed in `ColumnStructureTest`, `ShapeRasterizerTest` (the slim column) and `EquipmentPipeReflectionTest` (the moved body counts). Columns then kept their landings and the counts were updated.

Selection: `node tools/merge-lane/affected.mjs select --since 569e0c808` → test 374/684, holdGates 5/11, equipmentGates 39/39 (598 filter lines), less `LanguageFilesTest` and `UnitTextTest`. Run with `--max-workers=4 -PlaneTests=tmp/cabin-walkway/picks.txt --init-script tools/merge-lane/record.init.gradle`.

## Renders (worktree `tmp/`, not tracked)

- Drawings: `tmp/equipment-drawings/cabin-before/`, `tmp/equipment-drawings/cabin-after/` (sheets and geometry).
- Textured: `tmp/cabin-walkway/tex-before/`, `tmp/cabin-walkway/tex-after/`.
- Before/after sheet: `tmp/cabin-walkway/before-after.png`.
- Port decision drawing: `tmp/cabin-walkway/ports-decision.png`.
- Polygon counts: `tmp/cabin-walkway/count-before.txt`, `count-after.txt`.
