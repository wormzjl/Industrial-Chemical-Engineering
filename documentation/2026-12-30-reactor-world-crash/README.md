# The refinery test world: crash and stutter (2026-12-30)

**Status:** First part merged as 0.47.2 (2026-12-31). The stutter while moving: built and tested on the branch, not merged. Branch `claude/focused-archimedes-4f64bc`.

The owner reported: "Reactor test world is extremely laggy on client, and crashes after a while".

## Documents

- [REACTOR_WORLD_CRASH_REVIEW.md](REACTOR_WORLD_CRASH_REVIEW.md): both causes, the fixes, the measurements and the tests.

## History

- 2026-12-31 (owner: "Getting a lot of stutter when moving"): the owner's own client recorded for 90 s while in use; reflection squares packed by a worker (`5cc0e71b0`), cable sockets written faster (`706a06db9`).
- 2026-12-31 (owner: "finish the job and try to optimize the FPS, then merge to main as 0.47.2"; client runs allowed): the stutter measured in the dev client, traced to the shapes' cache and fixed (commit `ef446deb5`).
- 2026-12-30 (owner: "Hold that network"): an edit that cannot be rebuilt holds its network only.
- 2026-12-30: the crash traced to the check valve's law on the crashed save, and fixed (commit `e2c90f1c0`).

## Code areas

`science/plant/port/CheckLaw`, `runtime/fluid/FluidFacts`, `PhysicalRegistry`, `IslandCoordinator`; `science/equipment/ShapeRasterizer`, `client/EquipmentReflectionRenderer`, `client/ReflectionMerge`, `client/QuadMesh`.

## Tool

`tools/custom-equipment-rendering-poc/frame-time-probe/`: the probe now counts the frames over 17, 33, 50 and 100 ms, which its mean and percentiles hide.

## Open items

- A world saved before 0.47.2 in which the valve had already gone wrong opens, but U-500's hydrogen network may hold in it. A new test world does not have this.
- The GameTests have not run on this batch.
- Collector pauses: 25 over 16 ms in 90 s of the owner's game (longest 44 ms). The solver makes 71 % of the garbage, about 0.7 GB/s, spread over many places. The collector ZGC in the run configuration would hide them; less garbage in the solver is a task of its own.
- The fix for moving has been measured in a simulated flight, not yet in a client.
