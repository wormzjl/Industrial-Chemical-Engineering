# Cable routing from a gland (2026-12-07)

**Status:** built and tested 2026-12-07 on `claude/elegant-taussig-712c43` (from main 0.40.1, `78119c6ed`). Not merged; no
final lane, no client check. Open: the test-world cables (`YardKit.carry`) have no test run yet.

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
`LineLayout.build`):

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
- A turn in the gland's own cell toward the side the gland sits near (less than 6/32 m from that face) stays cramped. The
  search avoids it wherever a route of the same length exists, because a turn in an end cell already costs 0.35 more.
- Rack exits of cables follow the same rule (a rack lane's point is an off-centre end).

## Build

- `ConduitGeometry.carried(in, out, first, last)` (`7f2be3a04`): the rule, Minecraft-free. `KEEP` is 10 steps.
- `LineLayout.build` (`4cedc3f1c`): calls it for each run of plain cells of a cable profile, after the rack points are
  set. The client's ghost and the server's lay both come through `build`.
- `YardKit.lay` (`a16a5cd47`): the test world's generated data cables carry each socket's point along its chain of
  two-joint cells; a chain ends before a junction, a kept cable or a second socket.
- GameTest batch `power-socket-carry` (`9ead41351`): a supply three cells west of and one below the cooler's FE gland,
  laid from the supply's east port. The route enters the gland's cell from below; every two cables meet, the gland
  binds, and the entry cell's down point equals what `carried` gives.

## Tests

- Selected classes (`affected.mjs select --since 78119c6ed`: 131 `test` and 25 `equipmentGates` picks, no `FULL`): 110
  classes, 945 tests, pass. They hold the five new `ConduitGeometryTest` methods and the new `LineContractTest` method.
- GameTest run `cablecarry`, 15 batches, 20 tests: the 19 existing tests pass. The new test failed once: the source helper
  took the supply's north port and the route entered the gland's cell straight. The test now names the east port; rerun
  `cablecarry2`, 1 of 1 pass.
- No pinned value moved.

## Renders

`tools/pipe-laying-renders`, scene `cable-gland` (`-Dcable=current|carried`, `-Du=<steps>` moves the gland sideways in its
cell). The carried form takes its points from `ConduitGeometry.carried` (`5ea767605`). Seen from the built rule: the
cooler's gland draws two flat elbows; a gland 14 steps toward the supply draws a 4-step offset, then two elbows; a gland
14 steps away from the supply draws two flat elbows. The renders are in `tmp/cable-routing/` (not tracked).

## History

- 2026-12-07: diagnosis, gland sweep, render scene (`aee96e0a0`), rule decided; build handed to an Opus thread.
- 2026-12-07: the thread's four commits checked (diff read, stored results read, renders from the built rule).
