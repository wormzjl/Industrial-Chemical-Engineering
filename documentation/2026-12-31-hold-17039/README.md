# The hold of island 17039 (2026-12-31)

**Status:** Built 2026-12-31 (review, section 9); not merged, no final lane. Branch `claude/laughing-dijkstra-cd556c`.

In the owner's reaction test world the sour water drum's network held at tick 30,400 with "Invalid composition", and the plant fell some 8,500 ticks behind.

## Documents

- [HOLD_17039_REVIEW.md](HOLD_17039_REVIEW.md): the expected behaviour, both causes with their measurements, the proposal and its options, and what was built.
- [WORK_LIMIT_17036_REVIEW.md](WORK_LIMIT_17036_REVIEW.md): why network 17036 spends its whole work limit, where the ice in it comes from, the plant's flows against the simulator's design, and the three fixes built.

## History

- 2026-12-31: the held job cut from the save and replayed; the refused amount traced to a check valve's stock; the wait of the other networks measured on a reload of the save.
- 2026-12-31: the owner chose "Build both". Built: the ports' floor, the split, the repeated hold, the load sample; and the valves' catch-up, a ring the reload showed after the release.
- 2026-12-31: network 17036 diagnosed: gas lost through the separator's oil valve, a fitting of gas stated as standing liquid, and solids missing from a solver key. Three fixes proposed.
- 2026-12-31: "Build all three": built. The owner asked for the flows against the design: the hold of 17039 started it, through three shut water drains and a full let-down drum.

## Code areas

`science/thermo/phase/ThreeSlotFlash`, `TwoPhaseFlash`; `science/fluid/network/PortPlan`; `SolveTally`; `runtime/fluid/IslandCoordinator`, `CheckCut`; `science/fluid/network/PhaseActiveSet`, `PassiveStepSolver`; `runtime/fluid/LevelRead`, `runtime/control/HoldLaws`.

## Open items

- Before a merge: the final lane, with GameTests, regression and campaign due.
- A network with a completely full let-down drum still uses up its work limit in the reload: the drum's gas valve and the fitting before it alternate (WORK_LIMIT_17036_REVIEW.md, section 6; case `let-down-drum-full.json`).
- Nothing shuts the let-down valve of D-401 when D-403 is full: the drum for 6 bar took the loop's 130 (WORK_LIMIT_17036_REVIEW.md, section 5).
