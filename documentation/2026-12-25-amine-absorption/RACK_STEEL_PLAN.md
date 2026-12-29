# The pipe rack's steel, drawn as a real rack (plan and record)

Batch 2026-12-25-amine-absorption. Written by the main thread on 2026-12-29; the main thread builds it (the look is its own).

## Why

The owner, on the raised rack's render (scene `PIPE_RACK_GRID_RAISED`): "you may need to optimize the rack's model. This looks so wrong". On a girder cut open where a pipe passed through it: "this shall not happen". On an X-braced bay between some bents, as real racks have: "YES". On the first form as rendered: "The model needs to look sturdy like the old one", "I mean the thickness of the beams"; and on legs drawn stouter than the columns over them: "why different thickness".

## What was wrong, against a real rack (read in `RackGeometry.Framing.grid`)

| | The model before | A real rack |
|---|---|---|
| G1 | A leg is a stack of grid bays and each bay drew its whole frame: four posts with a base and a cap plate, a girder round its top and a knee brace at each post, on every level: a scaffold tower | One plain column a side, from its pedestal to the beam |
| G2 | A tier bay hung its posts under its top girder; between the legs they ended in the air on their plates, with their braces | A clean span between the bents |
| G3 | The girders and bents lay at the bay's top (26.5 to 32 of 32), above the pipes, which stood on a thin rail at the bay's bottom | The beams lie under the pipes |
| G4 | A leg bay had four posts, so a bent of two leg stacks had eight | Two columns a bent |
| G5 | A girder gave way to a line that crossed it: it was cut open round the pipe | No pipe passes through a beam |

## The fact the form rests on

Every line of a grid bay lies at the bay's floor: its centre stands its radius and 1/32 m above it (`gridPoint`), whichever way it runs. So steel inside the bay, under 13/32 m and more, is crossed by lines. The only place under the lines is under the floor.

## The form as built (lanes, positions and line heights do not move)

Heights in 1/32 m of the bay.

1. **The frame hangs under the bay's floor**, from -10.5 to -2.5 (girders 8 deep and 6 wide, a quarter of a metre by 0.19 m; they were 5.5 by 3.75): the perimeter girders on the open sides and the bents at the even stations, as before in plan. It is drawn in the cell below (`polygons` adds that cell's part). No line of this bay or of a bay under it reaches it, so no girder is cut. Its top lies 2.5 under the floor because a line's flange reaches up to 2 below its line's floor: the lines stand on shoes, as real lines do, and a flange clears the girder. A two-bay wide line keeps its opening: that is a framed opening, not a cut.
2. **On the ground a bay has no frame**: its lines lie on a low rail with their shoes, and a flat concrete sill (0 to 0.5) marks its perimeter and bents.
3. **Posts stand in a bay only where a bay joined in plan stands on it**, from the frame it stands on (or its base plate on a pedestal) to 29.5: through that bay's frame to its top, so a column is unbroken and the girders end on it; at the corners and stations as before.
4. **A leg** (a bay on it, none beside it, no line in it) is one plain column on each outer side, beside the bent, under the cross beam; at the corner where two outer sides meet; where the bents cross with no outer side. It runs to 29.5, through the frame it carries, or on into a leg above. A bay under a leg lets the column run through it.
5. **A raised bay's lines lie on the girders**, each on a shoe 3.5 to 4.5 high; the rail is on the ground only.
6. **No knee braces, no cap plates, no plates between stacked bays.** A perimeter girder's free end at an outside corner has an end plate.
7. **X-braced bays.** The legs of one line of columns that stand from one level to one level form bays. Along a line of three legs or more, one bay in four is braced, from the second on. Two legs alone stay open, so a portal over a way is never barred. The X is two bars back to back in the columns' plane with gussets at the columns and a plate where they cross. It is drawn only: no collision. Limits: a leg up to 8 high, a bay up to 9 wide.

8. **One column section from the ground to the top tier**, 7 wide (0.22 m; a post was 3.75). The lanes leave a post 3.75 at a bay's edge, so a column's inner faces stand where a post's did and the rest of it stands beside the bay, up to 3.25 outside its block; a column on the boundary of two bays stands half in each. Pedestals are 6 high.
9. **The frame keeps clear of the lines of the bay under it.** A bay learns the top of the tallest line of the bay under it and whether one rises through its top (its headroom, bits 8 to 14). Its frame is as deep as that leaves room for, at least 2; over a line of 0.65 m and more in a bay directly under it the girders are flat bars. A perimeter girder beside which a line passes down or up is as narrow as a post (3.25). Neither is cut.
10. The brace's bars are 3 wide on gussets of 8.

## Where a leg's figures come from

`gridSteel` has no free bit, and a leg sees only the bays above and below it. A leg has no bent, no corner joint, no interior post and no need of its upper joins, so these bits are free in a leg:

| Bits | In a bay | In a leg |
|---|---|---|
| 8, 9, 29, 30 | the bents' alignment | its outer sides |
| 16 to 19 | its bents | the station its columns stand at |
| 0 to 7, 24 to 28 | corner joints, interior post, upper joins | its X brace: level, height, braced, direction, span, axis, the other leg's station |

The whole-rack pass (`gridAlignments`, over the connected rack's bays) writes them: the outer sides from the first bay above that is joined in plan, the brace from the lines of legs. No saved fact changes and no packet changes: `steel` is state, worked out again.

## What moved

- Every drawn rack changes its look.
- A bay's headroom (drawn state, the block entity's `Headroom`) carries more bits: the top of the lines under it and a riser. It is worked out again on every redraw; no fact, no packet number.
- Grid steel is drawn in every cell it reaches (`polygons`): the cell below, the cells beside a column, the cells along a brace.
- A rack laid on the ground is now flat: sill, rail and shoes. Steel stands once it is raised or a bay is stacked on it.
- The hung frame is aimed at and stood on at the floor (a flat box in its plan); the cell below has no collision from it.
- A flange may bear on a ground bay's flat sill (`flangeObstacles` leaves the sill out).
- The item shows a bay with its frame and four posts (`itemSteel`).
- A braced bay's bars are drawn up to half a bay beside the leg's own block. Where a chunk section is culled, its part of a bar goes with it.

## Checked

- Scenes `PIPE_RACK_GRID_RAISED`, `PIPE_RACK_GRID_PILED` (new: tiers at 5 and 7, three bays, lines, legs every six), `PIPE_RACK_GRID_STACKED` (new: two tiers one on the other, a 700 mm line in the lower) and the six older rack scenes rendered from the working tree; iso, +X and -Z looked at.
- `faults.py` and `corners.py` on the eight scenes: no corner finding; two shared flange and pipe faces of the wide line in `PIPE_RACK_GRID_OPENING`, not steel.
- Tests (measured, 2026-12-29, picks of `affected.mjs select --since d77e318da`): `equipmentGates` 3 classes, 114 tests, none failed (`PipeRackGeometryTest` 40: 12 grid cases moved to the new steel, 4 new: the sill, the hung frame that no line cuts, the leg's column, the X brace); `test` 24 classes, 172 tests, 1 failed: `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, which waits for the translation commit. Not run: the game tests (the final lane's), a check in the game.

- The sturdy form (2026-12-29, second commit): `PipeRackGeometryTest` 41 tests, none failed (one new: the frame over every line size lies above it); picks of `select --since e0278597c`: `equipmentGates` 2 classes pass, `test` 23 classes, 148 tests, 1 failed (the Chinese text, as above). `faults.py`: 12 shared flange and pipe faces at lines' open ends, none in the steel; `corners.py`: none.

## Open

- Over a 0.65 m line and more in a bay directly under another, that one bay's girders are flat bars while its neighbours' are full: a step in the tier's depth. A whole tier of one depth needs the lines in the rack's pass.
- A column's outer part has no collision (it lies beside its block).

- The code guide's chapter on racks is brought up at merge preparation.
- The plant thread merges the batch branch when this is committed; `testworld/PipeRack` needs no change for the look.
- Which bay is braced is automatic. If the owner wants the builder to choose, that needs a saved mark on a leg.
