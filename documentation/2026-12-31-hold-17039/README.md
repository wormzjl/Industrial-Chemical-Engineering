# The hold of island 17039 (2026-12-31)

**Status:** Built 2026-12-31 (review, section 9); not merged, no final lane. Branch `claude/laughing-dijkstra-cd556c`.

In the owner's reaction test world the sour water drum's network held at tick 30,400 with "Invalid composition", and the plant fell some 8,500 ticks behind.

## Documents

- [HOLD_17039_REVIEW.md](HOLD_17039_REVIEW.md): the expected behaviour, both causes with their measurements, the proposal and its options, and what was built.
- [WORK_LIMIT_17036_REVIEW.md](WORK_LIMIT_17036_REVIEW.md): why network 17036 spends its whole work limit, where the ice in it comes from, and three proposed fixes. Diagnosis only.

## History

- 2026-12-31: the held job cut from the save and replayed; the refused amount traced to a check valve's stock; the wait of the other networks measured on a reload of the save.
- 2026-12-31: the owner chose "Build both". Built: the ports' floor, the split, the repeated hold, the load sample; and the valves' catch-up, a ring the reload showed after the release.
- 2026-12-31: network 17036 diagnosed: gas lost through the separator's oil valve, a fitting of gas stated as standing liquid, and solids missing from a solver key. Three fixes proposed.

## Code areas

`science/thermo/phase/ThreeSlotFlash`, `TwoPhaseFlash`; `science/fluid/network/PortPlan`; `SolveTally`; `runtime/fluid/IslandCoordinator`, `CheckCut`.

## Open items

- Before a merge: the final lane, with GameTests, regression and campaign due.
- Network 17036 still stops the reloaded plant at tick 37,100. Its three fixes wait for the owner's ruling (WORK_LIMIT_17036_REVIEW.md).
