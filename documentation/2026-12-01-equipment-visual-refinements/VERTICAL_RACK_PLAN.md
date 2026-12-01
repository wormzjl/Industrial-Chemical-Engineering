# Vertical pipe rack: plan

Batch `2026-12-01-equipment-visual-refinements`, branch `claude/vertical-rack-8b76d5` (a sub-thread of the batch). Owner request 2026-12-01: "Vertical pipeline rack support". Shown three readings, the owner chose "A vertical rack": a rack block standing on end, a steel tower with guides, up which the pipe laying tool routes lines.

Status: the owner answered D1 to D5 on 2026-12-01 (section 7): L1, S2, every third block, the same item with a placement preview (changed from the plan's separate item), J-a; the choices taken in the plan were all accepted. Build in progress on this branch.

Drawings (scratch, `tmp/vertical-rack/` of this worktree; the generator is `draw.py`, PNGs beside each SVG):

- `d1-section.svg`: where the lines stand in a tower cell, three layouts (D1).
- `d2-structure.svg`: the tower's steel, two forms, plan, front and side views (D2, D3).
- `d4-placement.svg`: how a tower takes its facing, and how a lane leaves a tower cell (D4, section 3.4).
- `d5-joining.svg`: how lines pass between a horizontal rack and a tower, two forms (D5).
- `route.svg`: a laying tool route up a tower, with the search's costs (section 4).

## 1. Expected behaviour: real vertical pipe supports

Labels: **read** (a source read for this plan), **memory** (known, not re-read), **candidate** (a reasonable value, not checked).

- A vertical line needs two kinds of support. Its **weight** is carried at one point: a riser clamp with shear lugs resting on a beam, or a base support under an elbow at the bottom; a hot riser is often hung from the top instead, so that it grows down in tension (read: [epcland, vertical pipe support](https://epcland.com/vertical-pipe-support/); [Industrial Monitor Direct, riser support](https://industrialmonitordirect.com/blogs/knowledgebase/vertical-pipe-riser-support-design-with-expansion-accommodation)). **Guides** above it hold it straight against sway and buckling and let it move along its axis. A U-bolt guides; it is not used to carry vertical load (read, same sources).
- Guide spacing on vertical carbon steel lines: about 3.0 to 4.0 m for 2" and 5.0 to 6.0 m for 6" (read: a secondary table, [projectmaterials](https://blog.projectmaterials.com/quick-answers/epc/pipe-support-span-chart/), via a search summary). For comparison, horizontal spans for water service (ASME B31.1 Table 121.5): 2" 3.0 m, 6" 5.2 m, 12" 7.0 m, 24" 9.8 m (memory). The governing code leaves the final value to the stress analysis (read).
- Loads, for scale: a water-filled 6" Sch 40 line weighs about 47 kg/m (28 kg pipe, 19 kg water), so a 10 m riser puts about 0.47 t on its clamp; a 24" standard-wall line about 415 kg/m, 4.2 t over 10 m (memory, computed). A 10 m carbon steel riser 200 K above ambient grows about 24 mm (alpha 12e-6 /K; memory, computed): the guides must let it slide.
- A riser tower (pipe tower) standing alone is a four-legged braced steel frame with a strut level every few metres; each strut level carries the guides of the lines inside it (memory). Risers can also run against an existing structure or a column shell, guided off it (memory).
- Lines leave a horizontal rack by changing elevation: they turn up or down out of the tier, then go on (RACK_LAYERS_PLAN section 1, from the same rule; memory). A row of lines that turns up together does so side by side: the bends lie in parallel planes and do not nest (geometry).
- Line stops (axial restraints) sit where the stress analysis needs one; the base clamp also stops the line at the bottom (memory). They are not drawn separately here (candidate).

## 2. What the code does now

- `RackGeometry` (batch `2026-10-26-pipe-laying-system`) is horizontal only. A cell faces one of four horizontal directions and has one tier of four positions across its run (u = 7, 13, 19, 25 /32 m, pitch 3/16 m), lanes 1 to 4 positions wide (OD up to 0.172, 0.359, 0.547, 0.734 m). A line rests on the beam (top 13/32 m), its centre at 13/32 + radius rounded up (`height`: 2" 14/32, 6" 16/32, 14" 19/32).
- A tier lane in a straight cell can already turn **up out of the top face or down out of the bottom face at mid-block** (`canonicalPoint`: point (u, 1, 1/2)), any width. But `levels()` gives a riser the whole level above the tier and a drop the whole level below, so `fits` takes **one riser and one drop per cell**.
- Shapes: straight, four corners and a tee (`Rack.corner` 0 to 5), decided once at placement (`placed`). The steel bits (`steel`, 9 bits, drawn state) come from loaded neighbours. A rack above makes the cell `STACKED` (its columns run on up); none below makes it `GROUNDED`.
- The registry keeps each lane's frame (`WorldTopologyLedger.RackFrame`: a horizontal facing and a `RackShape` by name; fluid facts schema 37). The block entity keeps a copy of its lanes (`rack-3`).
- The laying tool searches on the client (`PipeRoute.search`, A* with rack options as bits) and the server checks the given path (`PipeRoute.check`, `blocked`); it never searches. A rack cell is cheap only along its run (`RackGeometry.along`), and the estimate knows rack runs as boxes along each facing's (horizontal) axis.

## 3. Proposal

### 3.1 The cell: one row of four positions in the middle plane (D1, `d1-section.svg`)

A tower cell holds the horizontal tier turned on end, with one difference: every line's centre stands **16/32 m from both faces**, whatever its size (L1). The positions, pitch, widths and largest sizes are the tier's. So the point where a tower lane meets its bottom or top face is (u, 16/32), which is exactly where a horizontal rack's mid-block riser leaves its top face and a drop enters its bottom face. A row of risers from a horizontal rack meets a tower row straight, at every position and width, without a jog and without changing a saved riser point.

The rejected layouts: a 2 x 2 grid (L2) meets no riser and takes nothing over 16"; the tier turned on end with each line resting on back steel (L3) meets a riser only for 5" and 6" lines.

### 3.2 The geometry: the vertical form in `RackGeometry`

- A new shape `VERTICAL` (corner value 6, appended). Its facing stays horizontal: the row lies across the facing, positions counted from the left as seen along it, as on the tier.
- The canonical frame is mapped so that the run (canonical w) is world up and the tier's normal (canonical y) is the facing: `Rack.world(u, y, w)` puts w on world y and y along the facing; `canonical(face)` maps up and down to the run's front and back, the facing and its opposite to the tier's top and bottom, and the sides as now. Everything written canonically (lanes, points, paths, boxes, pick, fits, the drawn lanes and their flanges) then works for both forms.
- Tier height: 16/32 in a tower, `height(od)` on a horizontal rack. There is no beam in a tower: no lowered beam, and the flat side exit does not need to rest on one.
- A tower takes tier lanes at the tier level only (options 0 to 3), any width, as a corner does. A lane runs from its bottom or top face:
  - straight on to the other (the main case);
  - out through the facing or its opposite at mid-height (the tier's turn up or down, turned on end);
  - flat out of a side at mid-height, where no lane lies between it and that side in the cell (the tier's shadow rule).
- No crossing lanes and no lanes passing in front of or behind the row in a tower (options 4 to 13 are refused): nothing needs them to rise, and leaving them out keeps the tower's room simple (`d4-placement.svg`, panel e).
- `levels` (both forms): a lane that turns up or down out of the tier (out of the tier's normal faces) shares that level with other such lanes, never with a crossing or a side arm over or under the tier. Positions are already exclusive, so up to four lines turn up out of one horizontal cell, and up to four turn out of a tower's front at different heights through their own cells (D5). Every lane valid today stays valid; the rule only admits more.
- `runs` / `along`: a tower's run faces are up and down; only those steps cost `RACK_STEP`. `junction()` stays true only for corners and tees.
- `aim` works in canonical coordinates: the run face nearest the click in the run plane, then the free lane whose centre line passes nearest the click in that plane. On a horizontal rack the run plane is the plan, so every horizontal result stays the same; on a tower, a click in the lower half of the cell starts the line out of its bottom face, at the nearest free position.

### 3.3 The steel (D2, D3, `d2-structure.svg`)

Recommended form, S2, a pipe tower: in 1/32 m, block-local, the row in the middle.

- Four H legs 3.75 x 3.75 at the cell's four corners, every block (the tower's stringers). Standing on the ground (`GROUNDED`), each stands on a base plate on a concrete pedestal, as the horizontal rack's columns do (pedestal 5.5 wide, 4 high; plate 0.6).
- A guide frame at every third block face counted in world height (`floorMod(y, 3)`), half in each cell's face plane (2 deep), and a whole frame (4 deep) at each end of the tower: four beams round the cell between the legs. At each frame, two stops reach in to each line that crosses that face, from the front and back beams to 1/64 m off the pipe (drawn only).
- At the tower's bottom end the frame is heavy and every line wears a riser clamp resting on it (two bars either side of the pipe across the front and back beams): the lines' weight is taken at the base, the guides above let them grow.
- Braces: one diagonal in each side plane per block, its direction alternating by block (`RISING`), left out where a lane leaves through that side. The front and back planes are not braced, so lines leave there freely.
- Towers side by side along their row join as horizontal racks do (`LEFT_JOINED`, `RIGHT_JOINED`): no legs between them, beams through, eight positions across two blocks.
- A horizontal straight cell under a tower draws posts at all four corners up to its top (new drawn bit `TOWER`, 512), so the tower's legs land on steel. A horizontal cell on a tower stands on the tower's top frame (it is not grounded).
- Collision and picking: the legs, the frames' beams and the pedestals are solid; stops, clamps and braces are drawn only; each lane adds its leg boxes, as now. All of it is drawn state from the loaded neighbours, sent in the update tag, never saved.
- Clearances, checked again in the build by the render tool's clash check: the largest four-position line (OD 0.734 m) at 16/32 spans 4.3/32 to 27.7/32 across and in depth, clear of the legs (3.75/32) and the frame beams (2.75/32) by more than the 1/64 m clearance; bends out of the front or a side start above a 2/32 face-plane frame (bend radius at most 14/32, as on the tier).

The other form, S1, a frame at the back: two legs at the back corners, a back beam with a bracket and strap out to each line at each guide level, the back plane braced. It reads as risers against a wall and has no stiffness out of its plane on its own.

Guide spacing (D3): every third block, 3 m, inside the read range for 2" lines and closer than needed for larger ones; it matches the horizontal rack's bents (every third block face). The alternatives: every block, or every second.

### 3.4 Placing a tower and its facing (D4, owner: "Same item and add placement preview")

There is no separate item. The pipe rack item places a tower when the player looks steeply up or down, and a placement preview shows the rack it would place before the click.

The form, decided once at placement:

1. The look is steep (more than 60 degrees above or below the horizon): a tower.
2. Not sneaking, and a tower stands directly below or above the cell: a tower (the tower continues; standing beside a short tower the player looks only about 30 degrees down at its top).
3. Otherwise a horizontal rack, shaped as now (`placed`). Sneaking on or under a tower is how a horizontal rack is put there.

The threshold: placing a rack on the ground two blocks ahead looks about 39 degrees down (eye 1.62 m over the ground, 2 m away), one block ahead about 58 degrees at the face's centre; a tower's first block is placed with a deliberate look down at the feet or straight up, and later blocks continue by rule 2. Vanilla's 45 degrees (pistons, observers) would turn the common placement one block ahead into a tower. Near the threshold the preview decides for the player.

A tower's facing:

1. Sneaking: the look.
2. A tower directly below (or else above): its facing, so the tower continues.
3. A straight horizontal rack directly below (or else above): its facing, or the opposite where the look is the opposite, so that its positions meet the row.
4. Otherwise the look.

A horizontal rack with no feeds placed on or under a tower turns its run onto the tower's facing axis (the look where it lies on that axis, else the tower's facing), so that its risers meet the row; a sneaking placement there keeps this alignment and stays straight. Horizontal racks never take a tower as a feed: a tower has no run through a side face.

**The placement preview** (client only, computes no process state; `rules/engine-schedule.md`): while the player holds the pipe rack item and aims at a cell a rack could be placed in, the client draws a translucent ghost of the rack that click would place: its frame with the steel its neighbours give it, the four positions of its row as thin bars, position 0 marked, and an arrow along its facing. A cell the rack cannot take is drawn red. The client computes the shape with the same function the server places with (`PipeRackBlock.placed`), from the blocks it has loaded; the server decides again at the click. The ghost's polygons come from a Minecraft-free method (`RackGeometry.preview`), so the render tool draws the same ghost offline.

### 3.5 Joining horizontal racks, the ground and nozzles (D5, `d5-joining.svg`)

- **Recommended, J-a.** The corner between a horizontal rack and a tower is the horizontal rack's existing mid-block turn: no new cell or shape. A tower stands on a horizontal straight cell (its lines turn up out of the tier into the tower), under one (they drop out of the tower into the tier), or both. Up to four lines turn in one cell (`levels`, section 3.2).
- **The other form, J-b**: a new elbow cell whose lanes bend about its edge from the run's end face to its top face. Each line then rises at its own depth (its tier height sets the bend: 2" 18/32 in, 6" 16/32, 14" 13/32), so a tower could not take them on one row; it is also a new shape with its own steel, aim and tests.
- The ground and nozzles: a line from a nozzle or plain pipe enters a tower at mid-height through any of its four side faces, by a lane that turns up (or down), and leaves the same way. The pipe beside it meets the lane's point with the transition pipe's usual offsets (sideways 3/32 or 9/32; none in height). A line can run up from a plain pipe below a tower's bottom cell, or on above its top cell, at the lane's point (u, 16/32).
- A face towards a plain cell still carries one lane (plan 5.2): several lines leave a tower at different heights, or into a horizontal rack.

## 4. The laying tool

- **Route search** (`PipeRoute`, client): a tower is a rack room like any other; its options as bits, `entering`, `leaving`, `points` and `choose` are generic and need no change. Two changes: `along` gives a tower's up and down faces (section 3.2), and `Estimate` builds rack runs along each rack's run axis (y for a tower) instead of its facing's axis. The estimate stays admissible: a block up a tower costs at least 0.4 + 0.3, and the estimate charges at most 0.4 per block plus 0.3 per block of height.
- **Costs** are unchanged: step 1, rack step 0.4, vertical 0.3, elbow 1.5, transition 0.5. A block up a tower costs 0.7 against 1.3 in plain pipe, so the search takes a tower in reach (`route.svg`: 10.1 through the tower against 12.5 beside it).
- **The session and preview** (`LineToolSession`, `PipeLayingClient`): unchanged. The ghost is the layout's own lanes at their face points; aiming a tower uses `aim` (section 3.2); open lane ends are marked as on any rack.
- **The server** checks the given path with `check` and `blocked` as now (generic over rack rooms); it never searches. Engine schedule unchanged: the lay is one queued ledger event, nothing solves on placement.
- **Manual placement**: a pipe block placed by hand beside a tower lane's open end meets it as it meets a horizontal lane (`computeFaces`: the lane's point gives the pipe's offsets; `LineLayout` merges the host joint). Dismantling a lane with the tool works as on any rack.
- **Data and power lines** take a tower's lanes as they take a rack's (one slot model for all media); `ConduitGeometry` is checked in the build for horizontal-only assumptions.

## 5. The saved shape

| What | Kind | Change |
|---|---|---|
| Block state `pipe_rack` `shape` | fact (Minecraft's palette, by name) | `PipeRackBlock.Shape.VERTICAL`, appended; `facing` unchanged |
| A lane's rack frame in the registry, `RackFrame(facing, shape)` | fact, fluid facts schema 37 | `WorldTopologyLedger.RackShape.VERTICAL`, appended, read by name; the facing stays horizontal |
| Rack lane copy `rack-3` | fact copy | unchanged: a tower's copy has the same fields (option, width, arms, joints, bore, paints) |
| Lane registrations (`slots`, `points`, joints, facing) | fact | unchanged encoding; a tower lane's facing may be up or down, as a pipe's may |
| Drawn steel bits and joins | state (update tag only) | tower meanings of the existing bits, and the horizontal bit `TOWER` (512); `STEEL` mask 1023 |
| Wire protocols | wire | none: path options stay 0 to 13; no payload changes |

- No new facts schema number: the same as the values appended to schema 37 by batches `2026-11-24-test-world-desalter` and `2026-11-26-desalter-unit` before release. A world with a tower is read by this build and refused by an older one (an unknown shape name reads as damaged facts).
- Corpus image: `compat/fluid/schema-37/` is written again with a tower lane and its `VERTICAL` frame (as the desalter batch did), and its `expected.properties` gains the frame.
- `FORMATS.md`: the fluid facts schema 37 row records the appended `VERTICAL`; the rack lane copy row says a tower uses the same copy; in the same commit as the code.
- Old worlds: every horizontal rack and lane reads and draws as before.
- `RegistryRealignment` places a lost tower cell from its frame (the vertical shape), and `PipeRackBlockEntity.frames` (lanes saved before frames) also tries the vertical frames.

## 6. Cost

| Area | Files | Lines (estimate) |
|---|---|---|
| Geometry | `RackGeometry`: the vertical mapping, tier height, `takes`, `levels`, `runs`, canonical `aim`, the tower's steel bits, `Framing.tower`, the stops and clamps, the placing rules | 300 |
| Route | `PipeRoute`: run axis in `Estimate` | 15 |
| Block | `PipeRackBlock` (shape, placing by the look's pitch, `stateFor`), `PipeRackBlockEntity` (along y, frames, bare steel) | 80 |
| Preview | new client `RackPlacementPreview` (tick: the cell and the state; render: the ghost), `RackGeometry.preview` | 150 |
| Registry and anchors | `WorldTopologyLedger.RackShape`, `RegistryRealignment`, `PipeAnchor`/`LineAnchors` (checked) | 15 |
| Client | `PipeRackModel` (the item's bare tower), `ConduitGeometry` (checked) | 20 |
| Assets | blockstate variants `shape=vertical` | data |
| Tests | `PipeRackGeometryTest` (points meet risers and drops, options, `levels`, steel bits, clearances, aim, placing), `PipeRouteTest` (a route up a tower, the estimate's admissibility, search cost per block, the server's check), `FluidFactsCompatTest` (the image and the frame round-trip), `FormatsTableTest` | 300 |
| Tools | `tools/pipe-laying-renders`: a `tower` scene with the clash check | 80 |
| Documents | code guide `pipe-laying.md`, `FORMATS.md`, `VERTICAL_RACK_REVIEW.md` | |

Production code about 580 lines, in the equipment and client lanes; no lane hot file (`ProcessUnit`, `EquipmentShape`, `ShapeRasterizer`, `EquipmentStructure`, `FluidDeviceScreen`) is touched. No new item and no new text.

Risks:

- The canonical refactor touches every horizontal rack: every horizontal result must stay exact. `PipeRackGeometryTest`, `PipeRouteTest` and `LineGeometryTest` pin them; the renders' clash rig re-checks the steel.
- `levels` admits more on horizontal racks (several risers per cell): checked by tests and the clash check, since a riser beside a crossing or an over-the-tier arm stays refused.
- The estimate's admissibility with vertical runs: pinned by a test comparing against an exhaustive search on small grids.
- An older build refuses a world that holds a tower (section 5).
- Other sub-threads of this batch work on equipment designs and `ProcessUnit`; this work does not touch those files.
- Not proven in this task: the live chunk model and collision in a client (no in-game check unless the owner asks), the fluid GameTests (final lane).

## 7. Decisions for the owner

| # | Decision | Options (recommended first) | Drawing | Owner, 2026-12-01 |
|---|---|---|---|---|
| D1 | Where the lines stand in a tower cell | **L1** one row of four, every line centred in the block (meets the horizontal risers straight); L2 a 2 x 2 grid; L3 the tier on end, lines resting on back steel | `d1-section.svg` | "L1 row of four" |
| D2 | The tower's steel | **S2** four legs round the row, guide frames, side bracing, weight on base clamps; S1 a frame at the back with brackets | `d2-structure.svg` | "S2 four-leg tower" |
| D3 | Guide spacing | **every third block** (3 m, as the horizontal bents) and both ends; every block; every second block | `d2-structure.svg` | every third block, plus both ends |
| D4 | How a player places a tower | a separate item, Vertical pipe rack (same block); the same rack item, vertical when looking up or down steeper than 60 degrees | `d4-placement.svg` | "Same item and add placement preview" (section 3.4) |
| D5 | Where lines pass between a horizontal rack and a tower | **J-a** the horizontal rack's own mid-block turn, up to four lines per cell; J-b a new elbow cell | `d5-joining.svg` | "J-a mid-block turn" |

Taken in this plan and accepted by the owner: the weight at the base (not hung from the top); no crossing lanes in a tower; a horizontal rack placed on a tower lines up with it; `RackShape.VERTICAL` appended by name in schema 37, no new facts schema number.

## 8. Build steps (after the choices)

1. `RackGeometry`: the vertical form, `levels`, `aim`, the steel; tests in `PipeRackGeometryTest` first for the horizontal results that must not move.
2. `PipeRoute.Estimate`, tests in `PipeRouteTest`.
3. Block (placing by pitch), block entity, registry, model and blockstate.
3a. The placement preview (`RackGeometry.preview`, client `RackPlacementPreview`).
4. The corpus image and `FORMATS.md`.
5. The `tower` and `preview` render scenes with the clash check; iso renders to the owner.
6. Tests: `./gradlew testClasses compileFluidGameTestJava --max-workers=4`, then `node tools/merge-lane/affected.mjs select --since 569e0c808`, then the selected classes with `-PlaneTests=<file> --init-script tools/merge-lane/record.init.gradle --max-workers=4`, at most two Gradle runs on the machine; not `LanguageFilesTest` or `UnitTextTest`.
7. `VERTICAL_RACK_REVIEW.md` and the code guide; commits on this branch.
