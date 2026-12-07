# Sub-block line router: plan (2026-12-07)

**Status:** stage 1 (cables) built and tested 2026-12-07 on `claude/elegant-taussig-712c43` (owner: "Build cable stage"),
commits `fbbd9aaed` to `21410c065`. Not merged; no final lane; not seen in a client. Stages 2 and 3 are not built.
The prototype folder `tools/subblock-router/` was removed in `21410c065`; the last commit that holds it is `6861ac98e`.

Owner, 2026-12-07: "You need to design a generally better algorithm to route pipe in sub-block space which do not rely on
pre-determined patterns"; "pipe should be straight whenever possible"; "by straight I mean it should be on the xyz axis".

## Expected (real piping, simplified)

- A line runs along the structure's axes. It changes direction with a 90 degree elbow of one radius (1.5 outside
  diameters, ASME B16.9 long radius).
- A line that starts off the centre of its block stays on its own line. It moves sideways only where it must, with a square
  jog: two elbows and a short leg along an axis.
- A turn moves the line for free along the two axes of its own plane: the elbow simply sits where the two legs meet.

## What the code does today

The shape of a line inside a block comes from separate hand-made rules: `LineGeometry.transition` (the candidates after,
before, middle, direct, with `offset()` and `inside`), `ConduitBend.fit` (one swept bend), `LineLayout.build` (every
cable joint at the face centre) and, on this branch only, the carry rule (`ConduitGeometry.carried`, `KEEP`). Each draws
slanted legs or sweeps, and each has cases it handles badly; the reported cable is one.

## Design

1. **Model.** A centre line is legs along x, y or z and quarter bends. A block's bends share one radius: the standard, or
   what the block's shortest leg leaves. Under 1.05 pipe radii no bend fits; the corner is drawn as today's ball corner.
2. **Fact.** One point per block face the line crosses, in 1/32 m steps, crossed square. Cables save it already
   (`ConduitGeometry.Key.offsets`). A point is fixed (a gland, a rack lane, a cable already placed) or free.
3. **Connector** (one block, two face points): every chain of at most four legs is tried (first leg along the entry, last
   along the exit, neighbours perpendicular, no leg backwards); leg lengths follow from the two points; an axis two legs
   share is split evenly. The cheapest chain wins. No list of shapes.
4. **Search** (one run of blocks between two fixed points): the free face points are chosen by least total cost, exactly,
   by dynamic programming over the lattice points of each face. A point lies between the centre and the run's end points,
   axis by axis: an offset is kept or reduced, never created. So a line whose ends are centred is unchanged.
5. **Cost.** 1 per metre (`PipeRoute.STEP`), 1.5 per bend (`PipeRoute.ELBOW`), 0.5 for a bend at half the standard radius
   (in proportion), 1.5 more for a ball corner, 0.05 per off-centre joint (ties go to the centre).
6. **Ends.** An open end is free. The search then leaves the line on the gland's line.

What follows from it, with no rule written for it (prototype, cable 0.125 m, the cooler's gland 11 steps sideways and
10 below centre):

| Case | Today | Proposed |
|---|---|---|
| Down, then to the supply (reported) | sideways offset, squeezed bend | 2 elbows; the 0.34 m is kept down the drop and taken by the second turn |
| Down two, then sideways | the same in the first block | 2 elbows, offset kept through the straight block |
| Down, then ahead, far end at its centre | slanted leg, tight corner | 3 elbows: ahead, 0.34 m sideways, down, ahead |
| The same, far end free | - | 2 elbows, no sideways move |
| Up / near side / straight ahead, far end free | sweeps | 1 / 1 / 0 elbows |
| The same, far end at its centre | sweeps | one square jog more (2 elbows) |

## Measured (prototype, `tools/subblock-router/Measure.java`)

264 glands (every designed kind, least and largest size, four headings, both media; 80 distinct face and point; 92 of
them 14 steps from the face centre), each with every way out of its cell and every next turn: 6600 runs of three blocks.

The table compares **where the joints are put**, not today's drawing: every row is drawn by the new axis-only connector.

| Face points from | Mean bend, degrees | Blocks under the standard radius | Ball corners | Mean cost |
|---|---|---|---|---|
| Main (every joint at the centre) | 265 | 5280 | 1060 | 8.11 |
| The carry rule of this branch | 264 | 5728 | 1176 | 8.12 |
| The search, far end fixed at its centre | 212 | 3896 | 912 | 7.06 |
| The search, far end free | 147 | 928 | 552 | - |

- **Against today's drawing.** Today's slanted shapes have no ball corner in this set (the first prototype, which allowed
  any angle, scored main's points at 0). The axis rule adds them: 912 with the far end fixed, 552 with it free. That is
  the price of every leg on an axis, and D2 and D3 are about it.
- **Where the 552 are.** 460 in the gland's own block (a turn toward a face the gland is 2/32 m from, or a short jog
  there), 92 in a later block.
- **Total.** Of 707 281 point pairs on opposite faces and 707 281 on a turn, at 0.125, 0.25, 0.375 and 0.5 m, none is
  without a chain.
- **Size.** Ball corners among all pairs on opposite faces: 311 640 at 0.125 m, 505 680 at 0.25 m, 616 680 at 0.375 m,
  673 056 at 0.5 m. A jog needs a leg of two least radii, and a large pipe has no such room in one block (D1).
- **The range rule (design 4) is a rule, not the cheapest answer.** With every lattice point allowed, 1136 of the 6600
  runs are cheaper, by up to 0.99: the line then leaves the range to cut a corner. The search is exact inside the rule.
- **Laid from the other end**: the same cost and the same points in all 6600 runs.
- **Search cost.** At most 27 555 table lookups for a three-block run; the bound is 50 625 per block (an end 14 steps off
  on both axes). Connector solutions depend only on relative position, so they are kept (1720 for this set).
- **Route choice.** Of 1584 pairs of routes with the same block cost (down first or sideways first), 1196 differ in
  solved cost, by 0.11 on average and 0.42 at most. `PipeRoute` does not see this today (stage 3).
- Not measured: fluid pipes against today's `transition`; `PipeRoute` itself.

Renders (not tracked): `tmp/cable-routing/plan/sheet.png` (today, far end fixed, far end free; six cases) and
`corners.png` (the two ball-corner cases: a gland 14 steps off turning to its near side; a 3-step jog).

## What it removes

- Never merged, to be removed in stage 1 (still on this branch, and `Measure` calls it): `ConduitGeometry.carried`,
  `walk`, `KEEP`; `LineLayout.carry`; `YardKit.carry`; their tests.
- Stage 1: `ConduitBend`, and the shape choice in `LineGeometry.conduit(joints, offsets, outside, bend)`.
- Stage 2: the candidates of `LineGeometry.transition` for a block with two arms, `offset()`, `inside`.
- Kept: `elbow` and `run` for centred blocks (their meshes do not move), junctions of three and more arms, rack lanes,
  the gland lead, `PipeRoute`.

## Stages

**Stage 1, cables (no saved format, no packet change).**

1. `science/equipment/SubBlockRoute` (new, Minecraft-free): `connect`, `cost` (kept per relative position and size),
   `solve(in, out, first, last)` with the meaning of `ConduitGeometry.carried`. Port of `tools/subblock-router/
   SubBlockRouter.java`. Costs are whole numbers of 1e-6; ties go to the lower lattice index, centre first. The only
   constant with a fraction is pi in a bend's length; no trigonometry runs, so client and server agree bit for bit.
2. `LineLayout.build`: `carry` becomes a call of `solve` for each run of plain cable blocks. Client ghost and server lay
   both come through `build`, as today; the command still carries blocks only.
3. `ConduitGeometry.polygons`: a block with two joints and a point off centre takes its corner points from `connect` and
   is drawn by `LineGeometry.conduit(points, outside)`. A centred block is untouched.
4. `YardKit.lay`: the same call. Remove the carry rule and `ConduitBend`.
5. Tests: `SubBlockRouteTest` (the table above as pinned points; total over every pair; A to B equals B to A reversed;
   centred ends give centred joints; every leg on an axis), `ConduitGeometryTest` and `LineContractTest` updated;
   GameTest batch `power-socket-carry` renamed and pinned to `solve`. Runs: `affected.mjs select --since <start>`
   picks only; the cable GameTest batches by name (`-PfluidGameTestBatches`).
6. Pitfalls: a saved cable keeps its points and is redrawn by the connector, so a cable laid before the change shows
   square jogs where it had sweeps (a result that moves; no data changes). The search bound is per block: count lookups
   on a 128-block run in a test, no timing. `CableConnections.meets` needs equal points on both sides of a face: set
   both blocks from one solved value.
7. Done: the six cases render as the sheet; selected tests and the cable GameTests pass; no pinned value of a centred
   line moved.

**Stage 2, fluid pipes (waits for D1; as written it is option C).** The connector replaces `transition` for a pipe block with two
arms and a point off centre (a rack lane's exit, an offset nozzle). Joints between pipes stay at the centre, so nothing is
saved and fittings, gauges and branches keep their rules. Before the build: old against new over every rack exit and
offset nozzle at every pipe size, rendered. At 0.5 m most jogs are ball corners (673 056 of 707 281 pairs), so this
stage may end as "keep today's shape for large pipes".

**Stage 3, optional.** `PipeRoute` breaks ties between routes of equal block cost by solved cost.

## Stage 1 as built (2026-12-07)

- `SubBlockRoute` (`fbbd9aaed`): `connect`, `cell`, `solve`. Costs are longs of 1e-6; tables per outside diameter, filled on
  first use, safe for both threads.
- `LineLayout.carry`, `YardKit`, `LineGeometry.conduit` / `route` / `stub`, `ConduitGeometry` (`d8b61a6a7`): a cable block
  with one or two joints and a point off centre is drawn from the router's corner points; a one-joint block runs straight
  on; an open start or end gets the solved point on its far face. Collision and selection boxes follow the same legs.
  The carry rule and `ConduitBend` are gone.
- Tests: `SubBlockRouteTest` pins the ten cases of the plan (all equal to the prototype), totality over every relative
  position (841 + 24 389), reversal, centred ends, legs on axes, and the lookup bound. A mesh test holds that the fitted
  sweep takes the route's radius and draws a ball corner only where the route has none.
- Runs: `select --since 9aba54c40` (475 `test`, 20 `holdGates`, 78 `equipmentGates` picks, no `FULL`): 407 classes, 2856
  tests, pass. GameTest run `cableroute`, 15 batches (`power-socket-route` replaces `power-socket-carry`): 20 of 20.
  Control examples 1 to 8: 7 of 8; example 5 times out on its temperature hold as before, and every yard cable solves to
  the centre, so that run says nothing about off-centre points.
- No pinned value of a centred line moved. A cable laid before the change keeps its saved points and is redrawn on axes.
- Renders of the built mesh: `tmp/cable-routing/built/sheet/built.png` equals the prototype's sheet case by case.
- A face point on a block's edge (step -16) has no axis chain. It no longer throws (`2e5762797`): the search gives that
  block a cost of 100 m and the block keeps the old fitted mesh. Pinned at -16, -15 and 15. Runs: `select --since
  21410c065`, 429 `equipmentGates` tests with one failure in the new test itself, fixed and rerun alone; `test` and
  `holdGates` picks pass. No source produces such a point today (glands are clamped to 14 steps).
- Owed at the merge: code guide `pipe-laying.md` and `verification-tests.md`.

## Bends across a block face (built 2026-12-07)

Owner: "Allow the model to cross block boundary"; "it's collision and data could be a line". Commits `8edfdde82`,
`b1ee142d7`, `0d7b5e0ee`, `7663f6506`. Only the drawn model and the search's cost changed: the saved key, the packets and
the collision and selection boxes (the block's own legs, inside the block) are as in stage 1.

- **Rule** (`SubBlockRoute.bends`, whole numbers of 1/128 m). A cell's chain is that of its own key. Beyond a joined face a
  cable cell of the same medium with one or two joints lends the straight length up to its first bend; a gland, socket,
  rack cell, junction or open face lends nothing. Each bend has its own radius: the standard, or the capacity of the
  legs on its two sides (an inner leg: half; an end leg: own length plus the room lent, halved where the far end is a
  bend). The cell that owns a corner draws the whole bend, overhanging; the next cell starts its tube where the bend
  ends. Neither cell draws a collar on a face a bend crosses.
- **Search.** An end leg limits the radius only in the run's first and last block.
- **Model.** `ConduitModel.getModelData` reads the neighbours' keys from the chunk build's model-data snapshot (two cells
  along each joint) into `BENDS`, part of the mesh cache key. A cable whose key changes, or that is removed, re-meshes
  the cable cells within two cells (`ConduitBlockEntity.remeshAround`). The laying previews and the render scenes take
  neighbours from the planned run.
- **Numbers** (6600 runs, as the scratch prototype): far end free 10 560 bends, 0 ball corners (552 before), 0 under the
  standard radius; far end fixed 15 360 bends, 720 ball corners (1680 before), 6276 under the standard radius. Every bend
  left under the standard radius is a square jog's: crossing a face does not lengthen a jog.
- The chain is drawn in key order (the key has no route direction). Where two jogs of one block cost the same, the
  order can differ from route order; points and costs do not. Chain choice does not depend on the end-leg limits, and
  the chain from either face has the same cost and end legs (25 230 relative positions).
- **Runs.** `select --since 2e5762797`: 2860 tests pass; after the last commit `select --since 0d7b5e0ee`: 194 pass. GameTest
  runs `cablecross`, `cablecross2`, 15 batches: 20 of 20. No pinned point moved.
- **Not verified, needs a client:** the neighbour re-mesh across a section border; lighting and culling of quads that
  overhang into the next block; neighbour reads under a chunk builder other than vanilla's (a cell then keeps the look
  it has alone).
- Renders of the built mesh: `tmp/cable-routing/cross/check/strip.png`.

## Owner decisions

- **D1. Fluid pipes.** With every leg on an axis and pipe joints at the centre (as saved today), a pipe that leaves a rack
  lane or an offset nozzle must take its whole offset in one block, and from 0.25 m up most such jogs are ball corners
  (numbers above). A: pipe joints may sit off centre, so the offset is kept until a turn takes it; this needs a saved
  point per plain-pipe joint (an append-only facts field, `rules/saves.md`) and off-centre straight pipes that accept
  fittings, gauges and branches. B: pipes keep today's slanted shapes; only cables go on axes. C: square jogs with ball
  corners. I recommend A as its own stage after the cables, B until then. Stage 2 above is C and is not proposed.
- **D2. A far end that is a device terminal.** Every port is a physical connector at a fixed point (`DataPorts`: "Existing
  cable face points are built facts"), so it stays fixed. Where no turn of the route lies in the plane of the offset, the
  line takes one square jog. An open end is free.
- **D3. A jog too short for two bends** (under 0.13 m for a cable). The search keeps the offset to a turn that takes it
  wherever one exists; where none does it draws a square jog with ball corners (`corners.png`). The other choice is a
  slanted leg for these only, which the axis rule forbids.
- **D4. Glands 2/32 m from a block face** (92 of 264). A turn toward that face has no room for a bend. The cure is a
  place for the case that keeps 6/32 m: an equipment layout change, not proposed here.

## History

- 2026-12-07: first prototype with slanted legs and any bend angle; the owner ruled every leg onto an axis. Prototype
  rebuilt, measured, rendered. The carry rule of this batch is superseded and is not merged.
- 2026-12-07: stage 1 built by the build thread from the brief; diff, stored results and renders checked.
- 2026-12-07: bends across a block face measured on a scratch copy, built by the build thread; diff, results and renders checked.
