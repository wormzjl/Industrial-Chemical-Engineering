# Cable routing from a gland (2026-12-07)

**Status:** merged into main as 0.40.4 on 2026-12-07 (owner: "merge it", "0.40.4"); not pushed; not seen in a client.
What merged is the sub-block router of [SUBBLOCK_ROUTER_PLAN.md](SUBBLOCK_ROUTER_PLAN.md): cables with every leg on x, y
or z, and bends that may reach across a block face. The carry rule recorded below was built first on
`claude/elegant-taussig-712c43`, superseded and removed before the merge; the rest of this file is its record.

The owner laid a power cable from an air cooler's FE gland down to a supply block on the ground and wrote: "Cables needs a
better routing algorithm, this looks too weird". The cable left the gland, jogged sideways, dropped in a squeezed bend, and
only then ran to the supply.

## Expected

A conduit leaves a gland straight, turns once with a standard elbow (radius 1.5 diameters, 0.1875 m), and runs on. Where it
must move sideways it takes one offset bend on a straight length.

## What the code did

- A gland's entry point is the gland's own position on the face of the first cable cell, in 1/32 m steps
  (`DataPorts.create`). It is rarely the face centre. The air cooler's is 11 steps (0.34 m) sideways and 10 steps (0.31 m)
  below centre. Of 272 equipment glands (every designed kind, least and largest size, four headings, both media) 156 are 10
  steps off, 8 are 11, 16 are 13 and 92 are at the limit of 14.
- `LineLayout.build` gave every joint between two cable cells the face centre. So the gland's entry cell took both offsets
  and its turn in one block. `LineGeometry.transition` then drew a sideways offset on the 0.5 m leg and a turn on a 0.19 m
  leg.
- The route's cells were the shortest ones. The search (`PipeRoute`) is not the cause and does not change.

## Rule (owner to veto)

For data and power cables, an off-centre end point is carried along the route (`ConduitGeometry.carried`, called from
`LineLayout.build`) where the cell it enters cannot take it well:

0. A turn takes the whole offset itself, as before, where one continuous bend fits its cell (`ConduitBend.fit`). The
   renders decided this: the gland turning up or to its far side, and a cable leaving a rack lane into a turn, draw one
   smooth sweep, and that is better than an elbow followed by an offset bend in a later cell. The steps below apply only
   where that bend does not fit: the gland's cell turning down, or turning toward the side the gland sits near.
1. A turn keeps the offset that lies across its plane. The turn is then flat: one elbow.
2. The offset along the turn's new leg ends at the turn. The new leg starts at the centre along the old leg.
3. The first straight cell takes what is left as one offset bend (`ConduitBend`).
4. Where a later turn, before any straight cell, heads toward the side the carried offset lies on, the offset is limited to
   10 steps on that side. That turn then keeps 6/32 m, 1.5 diameters. The cell that limits it draws a short offset of at
   most 4 steps before its elbow.
5. The rule runs from both ends of a run of plain cable cells. Where both ends are off-centre and only turns lie between
   them, the first end's carry holds and one cell takes a compound shape, as before.

No saved format changes: a cable cell already saves a point per face, cables join where their points coincide
(`CableConnections.meets`), and a hand-placed cable already copies its neighbour's point. Fluid pipes do not change.

## Limits

- A cable laid before this change keeps its saved points. It takes the new shape when it is laid again.
- A turn in the gland's own cell toward the side the gland sits near (less than 6/32 m from that face) stays cramped. At
  11 steps (the cooler) it is a tight elbow. At 14 steps (92 of the 272 glands) there is 2/32 m to that face, and the
  cable swerves away and back before it turns, as before; the height offset now goes to the next cell, so the swerve is
  flat. Rendered both ways: no worse than before, not good. Read from the search's costs, not run: a turn in an end
  cell costs 0.35 more, so the search takes another route of the same length where one exists. A cure would be a place
  for the case that keeps its glands 6/32 m from a cell's edge, which is an equipment layout change (not proposed here).
- Where the gland's cell turns down and straight cells follow, the first of them draws the offset bend below the elbow.
- Rack exits of cables follow the same rule (a rack lane's point is an off-centre end). The two rendered (grid lanes 4
  and 7 out of the bay's side into a turn) fit one bend and keep their shape, pixel for pixel.

## Build

- `ConduitGeometry.carried(in, out, first, last)` (`7f2be3a04`, narrowed to step 0 in `6d214ffed`): the rule,
  Minecraft-free. `KEEP` is 10 steps.
- `LineLayout.build` (`4cedc3f1c`): calls it for each run of plain cells of a cable profile, after the rack points are
  set. The client's ghost and the server's lay both come through `build`.
- `YardKit.lay` (`a16a5cd47`): the test world's generated data cables carry each socket's point along its chain of
  two-joint cells; a chain ends before a junction, a kept cable or a second socket. With step 0, no socket of the eight
  control examples carries: each turn fits one bend or is centred.
- `ControlExamplesGameTests` (`824efa3b3`): after an example's facts are written, every yard cable meets its neighbour
  and binds its socket; a socket whose turn should carry but stays centred is logged (none).
- GameTest batch `power-socket-carry` (`9ead41351`): a supply three cells west of and one below the cooler's FE gland,
  laid from the supply's east port. The route enters the gland's cell from below; every two cables meet, the gland
  binds, and the entry cell's down point equals what `carried` gives.

## Tests

- Selected classes (`affected.mjs select --since 78119c6ed`: 131 `test` and 25 `equipmentGates` picks, no `FULL`): 110
  classes, 945 tests, pass. They hold the five new `ConduitGeometryTest` methods and the new `LineContractTest` method.
- GameTest run `cablecarry`, 15 batches, 20 tests: the 19 existing tests pass. The new test failed once: the source helper
  took the supply's north port and the route entered the gland's cell straight. The test now names the east port; rerun
  `cablecarry2`, 1 of 1 pass.
- After the narrowing (`6d214ffed`): selected classes (`select --since 9ead41351`), 110 classes, 946 tests, pass;
  `power-socket-carry` (run `cablefit`), 1 of 1 pass. The two-ends unit case took new points (first x -11 y -10 on the
  south face, last y 12 z 9 on the east face; the old ones now fit one bend).
- Control examples 1 to 8 (`runReviewWorldServer`, the review server): 7 of 8 pass. Example 5 times out on its
  temperature hold (last value 327.91 K against 325.65 K), with the same numbers under both forms of the rule; under the
  narrowed form none of its cable faces is off-centre, so its cables equal main's. It is the same timeout as the known
  open cascade cycle, with another last value (325.98 K recorded then) (`documentation/2026-12-01-control-system/README.md`, `2026-12-04-test-world-pump-control`
  `CODEX_GUI_RUNTIME_REVIEW.md`), not a cable matter.
- GameTest run `cablefinal` at `6d214ffed`, the same 15 batches: 20 tests, pass.
- No pinned value of an existing test moved.

## Renders

`tools/pipe-laying-renders`, scene `cable-gland` (`-Dcable=current|carried`, `-Du=<steps>` moves the gland sideways in its
cell, `-Dexit=<face>` turns the entry cell another way), and scene `cable-rack-exit` (`92adbc001`). The carried form takes
its points from `ConduitGeometry.carried` (`5ea767605`). Seen from the built rule at `6d214ffed`:

- the gland's cell turning down: the cooler's gland draws two flat elbows; a gland 11 to 14 steps toward the supply draws
  a 1 to 4 step offset inside its first bend (one `ConduitBend` sweep, no ball corner), then a full elbow; a gland 14
  steps away from the supply draws two flat elbows;
- the gland's cell turning up or to its far side, and both rack exits: the same image as before the change;
- the gland's cell turning to its near side: at 11 steps a tight elbow, at 14 steps a flat swerve and turn, each followed
  by the offset bend in the next cell;
- the supply in front of the gland (`-Dfront=true`): a flat elbow down, then one sweep in the cell below that turns and
  takes the sideways offset.

The renders are in `tmp/cable-routing/` (not tracked).

## Owed at the merge

- Code guide: `pipe-laying.md` (the rule, under "Spatial rules" or the route details) and `verification-tests.md` (the
  `power-socket-carry` batch and the control examples' cable check).
- `CHANGELOG.md`, the version, the final lane and a client look are the owner's to call.

## Merge (2026-12-07)

- Main (0.40.3, `04acfbf21`) merged into the branch at `e1ee2e4cc`; one conflict, `documentation/INDEX.md`, both rows kept.
- Tooling cleanup `4abd69d13`: test-only `SubBlockRoute.cost()` and the 7-argument `connect` left `src/main`. Removed
  folder: `tools/subblock-router` (single-use prototype; restore from `6861ac98e`). Kept: `tools/pipe-laying-renders`
  (scenes `cable-route`, `cable-gland`, `cable-rack-exit`).
- Code guide `e1faa2bd0`: `pipe-laying.md`, `verification-tests.md`. `FORMATS.md`: no change.
- Tutorial: no change (no film, card or line shows a cable's shape). Translation: no commit (no English line changed).
- Final lane at `f905ee2a6`, exit 0: 407 tests, 0 failures; 184 fluid GameTests pass; regression and campaign skipped as
  nothing they load changed.
- Version 0.40.4 (owner's choice).
- Open after the merge: a client look at the neighbour re-mesh across a section border and at the lighting of bends that
  overhang into the next block; fluid pipes (decision D1 of the plan).

## History

- 2026-12-07: diagnosis, gland sweep, render scene (`aee96e0a0`), rule decided; build handed to an Opus thread.
- 2026-12-07: the thread's four commits checked (diff read, stored results read, renders from the built rule).
- 2026-12-07: renders of the built rule (turn up, far side, rack exits) narrowed it to the cells where one bend does not
  fit (`6d214ffed`); the yard's cables got a check (`824efa3b3`); the scenes `cable-rack-exit` and `-Dexit` (`92adbc001`).
- 2026-12-07: the owner asked for a general sub-block router, then ruled every leg onto an axis. Prototype
  (`tools/subblock-router`, scene `cable-route`), measurement over 264 glands, plan written. The carry rule is superseded.
- 2026-12-07: stage 1 of the router (cables) built; the carry rule, `ConduitBend` and the prototype folder removed.
- 2026-12-07: a cable bend may reach across a block face into the next cable block (owner); built and tested, not seen in a client.
- 2026-12-07: merge preparation by the build thread, final lane, merged into main as 0.40.4.
