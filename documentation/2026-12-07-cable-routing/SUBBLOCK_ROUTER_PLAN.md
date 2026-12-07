# Sub-block line router: plan (2026-12-07)

**Status:** plan and prototype. Nothing is built in `src/main`. The owner sees this before any build.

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

264 glands (every designed kind, least and largest size, four headings, both media; 80 distinct face and point), each
with every way out of its cell and every next turn: 6600 runs of three blocks. All forms are scored by the same connector.

| Form | Mean bend, degrees | Blocks under the standard radius | Ball corners | Mean cost |
|---|---|---|---|---|
| Joints at the centre (main) | 265 | 5280 | 1060 | 8.11 |
| Carry rule (this branch) | 264 | 5728 | 1176 | 8.12 |
| Solved, far end at its centre | 212 | 3896 | 912 | 7.06 |
| Solved, far end free | 147 | 928 | 552 | - |

- **Total.** Of 707 281 point pairs on opposite faces and 707 281 on a turn, at 0.125, 0.25, 0.375 and 0.5 m, none is
  without a chain.
- **Ball corners that remain.** A jog shorter than two least radii (0.13 m for a cable), and a turn toward a face the
  gland is 2/32 m from (92 glands sit there): the 552 with the far end free are all of the second kind. This is the
  gland's place on its case, not the router (see D3).
- **Search cost.** At most 27 555 table lookups for a three-block run; the bound is 50 625 per block (an end 14 steps off
  on both axes). 1720 connector solutions cover the whole set; they depend only on relative position, so they are kept.
- **Route choice.** Of 1584 pairs of routes with the same block cost (down first or sideways first), 1196 differ in
  solved cost, by 0.11 on average and 0.42 at most. `PipeRoute` does not see this today (stage 3).
- Not measured: fluid pipes against today's `transition` (stage 2 gate), `PipeRoute` itself.

Renders: `tmp/cable-routing/plan/sheet.png` (today, far end at its centre, far end free; six cases; not tracked).

## What it removes

- Never merged, removed from this branch: `ConduitGeometry.carried`, `walk`, `KEEP`; `LineLayout.carry`;
  `YardKit.carry`; their tests.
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

**Stage 2, fluid pipes (gate: owner sees renders first).** The connector replaces `transition` for a pipe block with two
arms and a point off centre (a rack lane's exit, an offset nozzle). Joints between pipes stay at the centre, so nothing is
saved and fittings, gauges and branches keep their rules. Before the build: old against new over every rack exit and
offset nozzle at every pipe size, rendered. At 0.5 m most jogs are ball corners (673 056 of 707 281 pairs), so this
stage may end as "keep today's shape for large pipes".

**Stage 3, optional.** `PipeRoute` breaks ties between routes of equal block cost by solved cost.

## Owner decisions

- **D1. A far end that is a device terminal.** A: fixed at its saved point, a square jog where no turn takes the offset
  (plan as written). B: a terminal on a plain block face takes the cable where it arrives. I recommend A now; B is a
  change to how sockets bind and is its own package.
- **D2. A jog too short for two bends** (under 0.13 m for a cable). A: square jog with ball corners. B: keep the offset
  to the next turn even where that is far. The plan does B wherever a turn exists (it is cheaper) and A only where
  none does.
- **D3. Glands 2/32 m from a block face** (92 of 264). The cure is a place for the case that keeps 6/32 m; an equipment
  layout change, not proposed here.
- **D4. Stage 2 for pipes**: after stage 1 and its renders, or not at all.

## History

- 2026-12-07: first prototype with slanted legs and any bend angle; the owner ruled every leg onto an axis. Prototype
  rebuilt, measured, rendered. The carry rule of this batch is superseded and is not merged.
