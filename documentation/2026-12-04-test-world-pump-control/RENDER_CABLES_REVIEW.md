# Render fix: socket leads and rack cables in the chunk mesh, shape boxes cached (2026-12-07)

Thread D of the batch (BRIEFS.md section D; owner, 2026-12-06: "do the rendering optimization, then merge to main"). It fixes bench findings F2, F3 and F4 of [TEST_CLIENT_PERFORMANCE_REVIEW.md](TEST_CLIENT_PERFORMANCE_REVIEW.md). Branch `claude/test-world-startup-crash-c29f8a`, from `fa90ff940`.

## Summary

**Expected.** Static cable geometry is meshed once, in the chunk section, like the conduit blocks already are. A frame draws only what moves. A shape's box size is worked out once per shape.

**What the bench found** (run 2, measured):
- 97 % of `DataControlRenderer.render`'s samples (1362 of 1408, the Render thread holding about one core) were the leads loop.
  - Every frame, each socket lead's baked quads were pushed through `putBulkData` with light sampled per vertex: up to 8 light reads a vertex through a fresh `Long2IntOpenHashMap`.
  - The `BAKED` lookup hashed the whole polygon list on every call.
- Rack cables went down the same per-frame path. They cost nothing in the test world only because no rack there carries a cable.
- F3: 11.1 M deoptimizations in 4 minutes at `BufferBuilder.addVertex:265` under that `putBulkData`.
- F4: `EquipmentReflectionRenderer.near` called `sizeX/Y/Z` on every structure every frame, and each call built the shape's nozzle list twice.

**What changed.**
1. **Leads in their host cell's chunk model.**
   - A lead belongs to the cable cell it enters (`LinePieces.Piece`). That cell's block entity, a conduit or a rack, now hands its leads to its model as `ConduitBlockEntity.LEADS`. Each lead carries its look (the way it leaves the socket, its cable point less its port centre, its medium) and its port centre less the cell's lower corner.
   - At chunk build, `CableBake` bakes each look once, position-free, with the medium's `ConduitModel.Finish`. It copies the look into the cell with every vertex lit by `DrumSurfaceLight.sample` at its world position, from `DrumSurfaceLight.cached` round the cell. This is the same sampler at the same world position as the per-frame path, so the light values are the same.
   - `ConduitModel` and `PipeRackModel` append the lit quads (the rack's after its mill tone, not through it).
2. **Rack cables in the rack's chunk model**, the same way: `PipeRackBlockEntity.CABLES` (rack, lane from `cableLane`, joints and medium, marker at the cell), baked with `ConduitGeometry.lane`.
   - `PipeReflectionIndex` reads only `DRAWN` (`PipeRackModel.lineLooks`), so cables stay out of the pipe reflection mesh, as before.
   - The cache key holds the `Finish` by identity: a resource reload makes new finishes and bakes again.
3. **`DataControlRenderer` keeps the glands and the laying tool's lead ghost.** Removed: the lead and rack loops, `drawCable`, `CABLES`, `BAKED`, `RACKS`, `LEADS_SEEN`, `BAKED_CABLE_SHADE`, the per-frame light map, and the `JACKET_LAYER` flush. `CableRenderLight` and its test are deleted: the relight is `CableBake.place`, tested by `CableBakeTest`. `LEADS` stays for the ghost, built by `CableBake.leadPolygons`.
4. **F3**, read: nothing on the per-frame path writes cable quads through `putBulkData` any more. The glands and the ghost draw with `addVertex` on the entity layers, as before.
5. **F4.** `EquipmentShape` keeps each shape's box in a static `BoundedCache` (`BOXES`, 4096 shapes) that `sizeX/Y/Z` and the new `size()` read. A build takes no cache lock (get, then put), so a build that asks another shape's size cannot recurse. `near` takes `size()` once instead of three calls. The values are the same computation; `EquipmentShapeSizeCacheTest` compares them with a fresh build. `TankRenderer`, `EquipmentBodyRenderer`, `InstrumentRenderer`, `CoolingTowerBasinRenderer`, `FarSilhouettes` and `WallWeeps` get the cache through `sizeX/Y/Z` without a change.

**Quads added to the chunk mesh** (measured on the geometry, `tmp/render-fix/QuadCount.java`):

| item | quads |
|---|---|
| straight lead, 0.6 m (data or power) | 8 |
| lead of 1.5 m with a bend | 238 |
| rack cable on a straight lane | 82 (data, marked), 90 (power, marked), 62 unmarked |
| straight conduit block, for comparison | 82 (data), 90 (power) |

The test world's leads (at most 77 sockets) add at most about 18 000 quads, once, to the sections that host them.

**Look changes for the owner** (read, then reasoned; not seen in a client):
- **Level of detail.** The per-frame path dropped a lead or a rack's cables beyond 96 m, or below 1 pixel. Chunk geometry has no such cut, as conduit blocks have none: cables now stay drawn to the render distance.
- **Light.** The baked value is the per-frame value. NeoForge then takes, per channel, the brighter of the baked vertex light and the cell's flat light (the shells work the same way). So a lead vertex in a darker cell than its host is lit at least to the host cell's light. The per-frame path showed the darker value. The difference is visible only where a lead runs from a lit cell into a much darker one within its 0.6 to 3.6 m.
- **Re-mesh on change** (read). A new, moved or removed lead or rack cable changes the host's `linePieces` or cables on the server, which sends a block update; the update tag carries both. The client's `onDataPacket` and `handleUpdateTag` run `refreshModelData`, which asks for new model data and marks the block's section for a rebuild (`sendBlockUpdated` with flags 0). A moved socket changes its piece's port, so it re-meshes even when the host cell's own geometry stays. The rack meshes only in the solid layer, as the conduit does, so each cable is emitted once.
- **Light updates.** The light is now refreshed when the chunk section rebuilds (a light change marks it and its neighbours), not every frame. No look change is expected.
- **Culling.** A lead is meshed with its host cell's section and may reach past it toward its socket (less than 4 m). It is culled with that section, so at a screen edge it can vanish while only its far part would be in view. Conduit blocks never reach past their cell, so this applies to leads only.
- **Shade.** The finish bakes its shade into the vertex colour and asks the block renderer for none (`setShade(false)`), as the per-frame path's brightness of 1 did. No change.

**Tests** (commits `09dc8cc38` code and tests, `fc5677519` the holder fix):
- **Pass 1:** `select --since fa90ff940`, 831 PICK lines (`EquipmentShape` is loaded almost everywhere): `test` 553 classes, `holdGates` 6, `equipmentGates` 42. Results: `test` 3599 tests, 3 failures; `holdGates` passed; `equipmentGates` 421 tests, 1 failure.
  - The 3 `test` failures are all of `CableBakeTest`: loading `ConduitModel` ran `RenderType.solid()`, which needs a render system. Fixed in `fc5677519`: the chunk layer moved into a holder class, and the public `JACKET_LAYER`, whose last user was `drawCable`, went.
  - The `equipmentGates` failure is `UnitTextTest.everyUnitsWordsFitTheirScreens`: generator display lines of 182 > 180 characters at 100 to 400 MW. It is old, as [CODEX_GUI_RUNTIME_REVIEW.md](CODEX_GUI_RUNTIME_REVIEW.md) records, and not touched here.
  - `EquipmentLayoutGoldenTest` (the layout table) and the shape tests passed: no layout moved.
- **Pass 2:** `select --since 09dc8cc38`: `test` 20 classes, `holdGates` 1, `equipmentGates` 1 (`CableBakeTest`, plus the classes with no load set yet). 61 tests, no failure.
- No FULL line. `select` pass 1 reports `gametest` and `campaign` due, because `EquipmentShape` changed: they are the final lane's steps, not run here.

**Not done.** No client check (the owner has not answered; brief step 8). The frame-time effect is therefore not measured. The bench's Render-thread numbers are the before.

## Findings

| id | what | numbers | location | status |
|---|---|---|---|---|
| D1 | Leads drawn every frame | 97 % of the cable renderer's samples, 1.6 GB of sampled allocation in 5 min | `DataControlRenderer.render` leads loop (removed) | fixed: chunk-baked through `ConduitBlockEntity.LEADS` and `CableBake` |
| D2 | Rack cables drawn every frame | 0 in the test world; the same per-frame path on any cabled rack | `DataControlRenderer.render` rack loop (removed) | fixed: chunk-baked through `PipeRackBlockEntity.CABLES` |
| D3 | Deoptimization storm at `addVertex:265` | 11.1 M in 4 min (run 1) | `drawCable` (removed) | fixed by D1 and D2 (read); not re-measured |
| D4 | Box sizes rebuilt every frame | 6 nozzle-list builds per structure per frame | `EquipmentShape.sizeX/Y/Z`, `EquipmentReflectionRenderer.near` | fixed: `BOXES` cache, `size()` |
| D5 | Cable LOD cut gone | cables now drawn to the render distance | chunk mesh | look change, owner may veto |
| D6 | Lead culled with its host section | at screen edges only | chunk mesh | look change, owner may veto |
