# The pipe rack's steel, drawn as a real rack (plan and record)

Batch 2026-12-25-amine-absorption. Written by the main thread on 2026-12-29; the main thread builds it (the look is its own).

## Why

The owner's words, in order, each on a render:

| On | Words |
|---|---|
| The raised rack (`PIPE_RACK_GRID_RAISED`) | "you may need to optimize the rack's model. This looks so wrong" |
| A girder cut open where a pipe passed through it | "this shall not happen" |
| An X-braced bay between some bents | "YES" |
| The first form | "The model needs to look sturdy like the old one", "I mean the thickness of the beams" |
| Legs drawn stouter than the columns over them | "why different thickness" |
| An X in a rack one block high | "you don't need a x crossing in that case" |
| One column under a turn | "what is this, only one support on the turn?" |
| A column head beside a girder | "you really need to make this kind of corners look better" |
| A branch from above, beams two, one and two bays apart | "why so irregular" |
| The brace's plate under the frame | "why a gap?" |

## What was wrong, against a real rack (read in `RackGeometry.Framing.grid`)

| | The model before | A real rack |
|---|---|---|
| G1 | A leg is a stack of grid bays and each bay drew its whole frame: four posts with a base and a cap plate, a girder round its top and a knee brace at each post, on every level: a scaffold tower | Plain columns from the pedestal to the beam |
| G2 | A tier bay hung its posts under its top girder; between the legs they ended in the air on their plates, with their braces | A clean span between the bents |
| G3 | The girders and bents lay at the bay's top (26.5 to 32 of 32), above the pipes, which stood on a thin rail at the bay's bottom | The beams lie under the pipes |
| G4 | A leg bay had four posts, so a bent of two leg stacks had eight | Two columns a bent |
| G5 | A girder gave way to a line that crossed it: it was cut open round the pipe | No pipe passes through a beam |
| G6 | Cross girders lay at every second bay counted from the rack's origin, and a leg's columns beside them: a branch or an odd length gave panels of two, one and two bays, and legs every three bays stood four and two apart | Beams and columns at a regular pitch |

## The fact the form rests on

Every line of a grid bay lies at the bay's floor: its centre stands its radius and 1/32 m above it (`gridPoint`), whichever way it runs. So steel inside the bay, under 13/32 m and more, is crossed by lines. The only place under the lines is under the floor. Across the bay the lanes take 4 to 28 of 32, so steel within 3.5 of an edge is clear of them.

## The form as built (lanes, positions and line heights do not move)

Heights and widths in 1/32 m of the bay.

1. **The steel stands on the grid's lines.** Every girder and every column is centred on a bay's edge or on the boundary of two bays. On an edge half of it lies beside the bay, up to 3.5 outside its block; on a boundary each bay draws its half.
2. **A girder on every side of every bay.** The frame hangs under the bay's floor, from -10.5 to -2.5: girders 8 deep and 6 wide (a quarter of a metre by 0.19 m). It is drawn in the cell below. No even stations and no alignment figures: a row of bays is a ladder with a rung a metre, wherever the rack begins and however long it is.
   - Where two girders cross, the one along the bay (north to south) runs through and the one across ends on it. Along a straight edge the perimeter girder runs through; at an outside corner the one across runs through and has an end plate where no column stands.
   - Its top lies 2.5 under the floor because a line's flange reaches up to 2 below its line's floor: the lines stand on shoes, one on each girder they cross, and a flange clears the girder.
   - A two-bay wide line keeps its opening: that is a framed opening, not a cut.
3. **On the ground a bay has no frame**: its lines lie on a low rail with their shoes, and a flat concrete sill (0 to 0.5, 3.75 wide) lies on the same lines as a hung frame's girders.
4. **One column section from the ground to the top tier**: a box 7 wide (0.22 m; a post was 3.75). The girders (6 wide) end in its faces. It runs through the frame it carries to that frame's top (29.5), so a column is unbroken. On the ground it stands on a base plate and a pedestal 6 high.
5. **Posts stand in a bay only where a bay joined in plan stands on it**: at its corners, and along its open sides at every second boundary.
6. **A leg** (a bay on it, none beside it, no line in it) is columns alone, placed by the sides of the first bay above it that is joined in plan (or of the bay that tops it):
   - under a straight run, one on each outer side, under the middle of the leg's own block;
   - at a run's end, one at each end corner;
   - under a turn, a branch or a bay that stands alone, a tower: one at each of its four corners;
   - with no outer side (under the inside of a wide rack), one at a corner of the bay.
   A bay under a leg lets the column run through it.
7. **X-braced bays.** The legs of one line of columns that stand from one level to one level form bays. Along a line of three legs or more, one bay in four is braced, from the second on. Two legs alone stay open, so a portal over a way is never barred. An X is drawn only where it stands about half as tall as it is long (four times the leg's height exceeds the distance between the columns in half bays plus two): a rack one block high has none. A tower takes no brace. The X is two bars 3 wide, back to back in the columns' plane, on gussets of 8 at the columns and a plate where they cross; the head's gusset runs half a unit into the girder over it. It is drawn only: no collision. Limits: a leg up to 8 high, columns up to 8.5 m apart.
8. **The frame keeps clear of the lines of the bay under it.** A bay learns the top of the tallest line of the bay under it (its headroom, bits 8 to 13). Its frame is as deep as that leaves room for, at least 2; over a line of 0.65 m and more in a bay directly under it the girders are flat bars. No girder is cut. A perimeter girder never reaches a lane, so a line that turns down beside it needs no rule.
9. **No knee braces, no cap plates, no plates between stacked bays.**

## Where a leg's figures come from

`gridSteel` has no free bit, and a leg sees only the bays above and below it. A leg has no girder alignment, no corner joint, no interior post and no need of its upper joins, so these bits are free in a leg:

| Bits | In a bay | In a leg |
|---|---|---|
| 8, 9, 29, 30 | none | the sides its columns stand on |
| 16 to 19 | the boundaries its posts stand at | the corner of a leg with no outer side |
| 0 to 7, 24 to 28 | corner joints, interior post, upper joins | its X brace: level, height, braced, direction, the distance between the two legs' columns in half bays, axis |

The whole-rack pass (`gridAlignments`, over the connected rack's bays) writes them: the sides from the first bay above that is joined in plan, all four where the outline turns inward there; the brace from the lines of legs. It reads no origin. No saved fact changes and no packet changes: `steel` is state, worked out again.

## What moved

- Every drawn rack changes its look.
- Removed: the bents' even stations for girders, the girder alignment figures (`BENT_ALONG_PERIMETER`, `BENT_IN_NEIGHBOUR`, the alignment loop), the narrowed perimeter girder and the riser bit of the headroom, the H section of a column.
- A bay's headroom (drawn state, the block entity's `Headroom`) carries the top of the lines under it. It is worked out again on every redraw; no fact, no packet number.
- Grid steel is drawn in every cell it reaches (`polygons`): the cell below, the cells beside a column or an edge girder, the cells along a brace.
- A rack laid on the ground is flat: sill, rail and shoes. Steel stands once it is raised or a bay is stacked on it. Its sill lies half beside the bay on an open side.
- The hung frame is aimed at and stood on at the floor (a flat box in its plan); the cell below has no collision from it.
- A flange may bear on a ground bay's flat sill (`flangeObstacles` leaves the sill out).
- The item shows a bay with its frame and four posts (`itemSteel`).
- A braced bay's bars are drawn up to half a bay beside the leg's own block. Where a chunk section is culled, its part of a bar goes with it.
- Under a tier that steps back, the post under its corner is not drawn twice where the bay's own interior post stands there.

## Checked

- Scenes in `tools/equipment-drawings`: the six older rack scenes, `PIPE_RACK_GRID_RAISED`, `PIPE_RACK_GRID_PILED`, `PIPE_RACK_GRID_STACKED`, and ten placements a player may build (`PIPE_RACK_PLACE_GROUND`, `_ONE_LEG`, `_PORTAL`, `_RUN`, `_LOW`, `_TALL`, `_WIDE`, `_INNER_LEGS`, `_CORNER`, `_TEE`). Rendered from the working tree; the iso of each, and +X, -Z or +Y of the run, the corner, the branch, the wide and the piled rack looked at.
- `faults.py` and `corners.py` on the 18 scenes: no corner finding; two shared flange and pipe faces of the wide line in `PIPE_RACK_GRID_OPENING`, not steel.
- Tests (measured, 2026-12-29, on the final form): `PipeRackGeometryTest` 43 tests, none failed (two new: a tower under a turn, a branch and a lone bay; a girder on every side wherever the rack begins). Its two left-out methods by name (`everyLaneStaysInItsBlockAndClearOfTheSteel`, `everyFlangeStandsClearOfTheSteel`): both pass. Picks of `affected.mjs select --since d7256137f`: `equipmentGates` 3 classes pass; `test` 25 classes, 158 tests, 1 failed: `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, which waits for the translation commit. Not run: the game tests (the final lane's), a check in the game.

## Open

- Over a 0.65 m line and more in a bay directly under another, that one bay's girders are flat bars while its neighbours' are full: a step in the tier's depth. A whole tier of one depth needs the lines in the rack's pass.
- The half of an edge column, girder or sill that lies beside its block has no collision.
- Posts of a tier that stands directly on another keep every second boundary from the rack's origin: an odd length leaves one bay between the last two.
- The code guide's chapter on racks is brought up at merge preparation.
- Which bay is braced is automatic. If the owner wants the builder to choose, that needs a saved mark on a leg.
