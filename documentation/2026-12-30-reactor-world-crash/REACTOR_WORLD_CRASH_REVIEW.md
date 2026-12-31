# The refinery test world: crash and stutter

**Summary.** Two faults, both fixed for 0.47.2.

1. **Crash.** A check valve on a unit boundary asked the line before it for 12,000 bar. The next edit on that network rebuilt it with that pressure, the fluid state refused it, and the refusal ended the game on the server thread. The valve's law is now bounded, and an edit that cannot be rebuilt holds its network only.
2. **Stutter.** Once a second the client and the server ask every machine for a few cells. The answers stood in the same cache as the machines' drawn surfaces, which holds 64 shapes; the refinery has 107. Each round dropped and rebuilt them all, on the render thread. The answers now have a cache of their own.

## 1. The crash

**Expected.** A check valve between two networks tells each side a pressure and a flow for the next cycle. Its upstream line held its flow (3.8 kg/s) and the downstream line stood at 12.5 bar. The pressure asked for should be near 12.5 bar.

**What it did.** `CheckLaw` read the downstream line's resistance from a flow of about 1e-6 kg/s and stretched that slope 3.4 million times, to the flow it wanted to pass: 1.2e10 Pa (valve 16055, hydrogen side of U-500). While the network only ran, its solver refused the state and the network was held. When an edit reached that network, `PhysicalRegistry` rebuilt it on the server thread; the boundary's state was formed there, `ThermoRefusal` was thrown, and nothing caught it.

**The fix.**

- `CheckLaw`: an upstream line that holds its flow is asked for at most `GROWTH` (4) times the highest pressure either line has shown. No offer leaves the numerical box. Where the line does pass its flow at that pressure, the next cycle may ask for more.
- `FluidFacts`: a saved offer outside the box is state, so it is dropped on load; the valve's stock is a fact and stays.
- Containment (owner 2026-12-30, "Hold that network"): an edit whose rebuild a fluid state refuses stays queued. A refused batch is tried again one event at a time; the one that fails alone holds the networks it is fenced on, with the reason on their status lines, and is tried again on a hold's ladder, or at once when another edit rebuilds one of them. Nothing is booked. Later edits on those networks wait behind it. A failure after the ledger's commit has begun, and a broken invariant, still stop the game.

**Checked.**

| Check | Result |
|---|---|
| Replay of the crashed save, old code | the crash's path reproduced |
| The same, fixed law, 700 ticks | no crash; U-500's hydrogen network (16909) holds, since the dropped offer came from a save that had already gone wrong |
| The same with the offer the fixed law computes | no hold, no crash |
| `CheckLawTest`, `CheckCutTest` (one new test each) | pass |

The replays ran before the containment was written; the containment is covered by `CheckCutTest.anEditThatCannotBeRebuiltHoldsItsNetworkOnly` only.

## 2. The stutter

**How it was measured.** The dev client on a copy of the crashed world, at the player's saved place and from a second place above the plant, 1920 x 1080, no frame limit, 40 s each after a warm-up, with a flight recording; the owner allowed the runs. Hardware: RTX 4070 Ti, 8 cores. The frame probe is `tools/custom-equipment-rendering-poc/frame-time-probe/`.

**Expected.** The plant's drawing is cheap: a usual frame takes 0.94 ms, 773 frames a second on average.

**What it did.** Every second one or more frames stood still, up to 237 ms. In the recording of the first 80 s the render thread spent 58 % of its samples building equipment shapes, the server thread 52 %. The callers:

| Caller | What it asks | How often |
|---|---|---|
| `MoverSounds.tick` | the node cell of every mover and air cooler | every 20 ticks |
| `InstrumentRenderer.shownHosts` | node cells and instrument places within 120 m | every 5 ticks |
| `RotationAnimation.tick` | shaft ends | every 20 ticks |
| server: `InstrumentHosts`, energy capability, `SavedEquipment`, `ControlHosts` | instrument places, terminals, node cells | every tick or round |

Each answer is a few integers. `ShapeRasterizer` kept it only inside the `Geometry`, with the shape's facets, in a cache of 64 shapes or 300,000 facets. The plant has 107 shapes and 336,727 facets, so a round over all of them missed nearly every time (2 to 50 ms a shape).

**The fix.** `ShapeRasterizer.Facts` holds what is asked on a tick (layout, ports, shafts, node cells, terminal, services, signs, instrument places, roof) for 1,024 shapes, and the parts drawn every frame (`moving`, `floating`) stand in two caches of 256. The facets' cache keeps its bound. No answer changes. The reflection meshes had the same fault (64 shapes) and are now bounded by vertices.

**Offline, on the world's 132 structures:**

| | Before | After |
|---|---|---|
| Node cells of every structure, one round | 530 to 840 ms | 0.05 ms |
| Shafts, instruments and moving parts, one round | 560 to 770 ms | 0.1 ms |
| Memory of the answers | none kept | 4.4 MB, and 10.6 MB of moving parts |
| Largest reflection merge after the first | 82 ms | 48 ms (43 MB of meshes) |

**In the client:**

| | Player's place, before | after | Above the plant, before | after |
|---|---|---|---|---|
| Longest frame | 236.7 ms | 27.0 ms | 143.8 ms | 24.7 ms |
| Frames over 33 ms in 40 s | not counted; the recording shows 33 stops of `MoverSounds.tick` alone, median 89 ms | 0 | not counted | 0 |
| Frames over 17 ms in 40 s | not counted | 3 | not counted | 5 |
| 99 % of frames within | 2.91 ms | 2.45 ms | 2.55 ms | 2.32 ms |
| Median frame | 0.94 ms | 0.91 ms | 0.96 ms | 0.96 ms |
| Average | 773 fps | 1,020 fps | 806 fps | 1,006 fps |

One run each, on the same copy of the world. Render-thread samples that build shapes: 58 % before (first 80 s, loading included), none after; server thread 52 % before, 6 % after, all of it loading. The two screenshots show the same picture.

**What is left of a frame.** The largest part of the mod's own share is the writing of cable glands each frame (`DataControlRenderer`, `QuadMesh.write`, about 0.2 ms). The graphics card takes 0.9 ms a frame, so nothing would be gained by moving it.

## 3. Corrections during the work

The offline count first named the 64-shape cache as the cause of the lag, and was then taken back as "about 1 s in total while the world loads". That was wrong: the count had asked for each shape once, as loading does, and not again every second, as the ticks do. The recording of the running client showed it.

## 4. Tests

The classes that `affected.mjs select` picks, tasks `test`, `holdGates` and `equipmentGates`; `columnGates` had none and nothing was marked FULL.

| Since | What | Result |
|---|---|---|
| `770a95d77` | crash fix and containment: 162 classes, 1,226 tests | all pass but the new `CheckCutTest` case, whose expectation was corrected; its class then passed 20 of 20 |
| `e2c90f1c0` | the shapes' caches | 837 tests (432, 69 and 336): all pass but the new `ShapeRasterizerTest` case, whose drum sizes were not allowed; corrected, its class passed 37 of 37 |

Not run: the GameTests (due by `select`), a fuzz campaign and the final lane; the owner's practice for a fix branch with green picks is to merge without the lane.

Tutorial: no change. Translations: no change (`en_us.json` untouched). Tools: the frame probe gained the freeze counts; the single-use probes of this batch stayed in the worktree's `tmp/`.

## 5. The stutter while moving

Section 2 was measured with the camera standing still. The owner then reported "a lot of stutter when moving" on 0.47.2.

**Measured.** A flight recording of the owner's running client, 90 s in use (render distance 22, vsync, 120 fps limit). The machine also ran two Gradle builds and a server of another session, so absolute times are upper values.

| Cause | Share |
|---|---|
| `EquipmentReflectionRenderer` packing squares | 18 % of the render thread's samples, unbroken for up to 133 ms |
| `DataControlRenderer` writing cable sockets | 23 %, spread evenly over the frames: no stop, but less room in each |
| Collector pauses | 40 in 90 s, median 17 ms, 25 over 16 ms, longest 44 ms |

**What it did.** The pass merges the shiny faces of each 32-block square within 144 blocks into one buffer. It took structures in one by one as each came within that distance, and every change packed the whole square again, on the render thread. A square with ten structures was packed ten times as the player came near and ten times on leaving.

**The fix.**

- A worker packs the square (`ReflectionMerge`), as the chunk meshers do; the render thread uploads one a frame. The square draws its last buffer until then.
- A square holds every loaded structure whose origin lies in it, so its content does not depend on where the player stands. It is let go one square farther out than it is taken in.
- `QuadMesh.write` writes a vertex in one call: the same bytes, 0.49 ms for 0.69 ms a frame of 60 sockets.

**A simulated flight** through the owner's world, end to end and back at creative flying speed, 52 s, 127 structures:

| | Before | After |
|---|---|---|
| Squares packed | 345 | 57 |
| Packing on the render thread | 3.9 s; median 8.3 ms, longest 129 ms, 88 over 16 ms | none; uploads of at most 3.6 MB |
| Packing on a worker | none | 0.6 s |

The longest stop agrees with the recording (129 and 133 ms).

**Tests.** `select --since 0e4feadac`: 8 classes of `test`, 55 tests with the three new ones of `ReflectionMergeTest`, and `select --since 5cc0e71b0`: 8 classes, 53 tests; all pass. The other tasks, the regression, the GameTests and the campaign load nothing that changed.

**Not done.** No client run on the fix yet. The collector's pauses stay.
