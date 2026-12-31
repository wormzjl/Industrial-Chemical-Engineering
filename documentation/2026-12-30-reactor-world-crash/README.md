# The refinery test world: crash and stutter (2026-12-30)

**Status:** Merged as 0.47.2 (2026-12-31). Branch `claude/focused-archimedes-4f64bc`.

The owner reported: "Reactor test world is extremely laggy on client, and crashes after a while".

## Documents

- [REACTOR_WORLD_CRASH_REVIEW.md](REACTOR_WORLD_CRASH_REVIEW.md): both causes, the fixes, the measurements and the tests.

## History

- 2026-12-31 (owner: "finish the job and try to optimize the FPS, then merge to main as 0.47.2"; client runs allowed): the stutter measured in the dev client, traced to the shapes' cache and fixed (commit `ef446deb5`).
- 2026-12-30 (owner: "Hold that network"): an edit that cannot be rebuilt holds its network only.
- 2026-12-30: the crash traced to the check valve's law on the crashed save, and fixed (commit `e2c90f1c0`).

## Code areas

`science/plant/port/CheckLaw`, `runtime/fluid/FluidFacts`, `PhysicalRegistry`, `IslandCoordinator`; `science/equipment/ShapeRasterizer`, `client/EquipmentReflectionRenderer`.

## Tool

`tools/custom-equipment-rendering-poc/frame-time-probe/`: the probe now counts the frames over 17, 33, 50 and 100 ms, which its mean and percentiles hide.

## Open items

- A world saved before 0.47.2 in which the valve had already gone wrong opens, but U-500's hydrogen network may hold in it. A new test world does not have this.
- The GameTests have not run on this batch.
- While a refinery loads, each new reflection square still costs one frame of up to about 90 ms.
