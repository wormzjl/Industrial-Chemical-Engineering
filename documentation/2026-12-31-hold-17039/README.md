# The hold of island 17039 (2026-12-31)

**Status:** Merged into local main as 0.47.5, 2026-12-31 (HOLD_17039_REVIEW.md, section 10). Branch `claude/laughing-dijkstra-cd556c`.

In the owner's reaction test world the sour water drum's network held at tick 30,400 with "Invalid composition", and the plant fell some 8,500 ticks behind.

## Documents

- [HOLD_17039_REVIEW.md](HOLD_17039_REVIEW.md): the expected behaviour, both causes with their measurements, the proposal and its options, and what was built.
- [WORK_LIMIT_17036_REVIEW.md](WORK_LIMIT_17036_REVIEW.md): why network 17036 spends its whole work limit, where the ice in it comes from, the plant's flows against the simulator's design, and the three fixes built.

## History

- 2026-12-31: the held job cut from the save and replayed; the refused amount traced to a check valve's stock; the wait of the other networks measured on a reload of the save.
- 2026-12-31: the owner chose "Build both". Built: the ports' floor, the split, the repeated hold, the load sample; and the valves' catch-up, a ring the reload showed after the release.
- 2026-12-31: network 17036 diagnosed: gas lost through the separator's oil valve, a fitting of gas stated as standing liquid, and solids missing from a solver key. Three fixes proposed.
- 2026-12-31: "Build all three": built. The owner asked for the flows against the design: the hold of 17039 started it, through three shut water drains and a full let-down drum.
- 2026-12-31: the hold that is left, a full let-down drum, diagnosed. The owner ruled interlocks and plant changes out of this work.
- 2026-12-31: main 0.47.4 merged in. "Build option A": A and two corrected forms each broke a case that was right; built instead: a valve with no lasting place stands shut for the step.
- 2026-12-31: the owner keeps the valve rule in place of option A.
- 2026-12-31: merge prepared as 0.47.5; chain-100 exact, 212 GameTests passed, no new campaign hold. The owner: "Merge as 0.47.5".

## Code areas

`science/thermo/phase/ThreeSlotFlash`, `TwoPhaseFlash`; `science/fluid/network/PortPlan`; `SolveTally`; `runtime/fluid/IslandCoordinator`, `CheckCut`; `science/fluid/network/PhaseActiveSet`, `PassiveStepSolver`; `runtime/fluid/LevelRead`, `runtime/control/HoldLaws`.

## Open items

- A check in the game.
- What a full vessel's pressure means, its floor's or its top's: its nozzles disagree by its own head, and tests hold both readings (WORK_LIMIT_17036_REVIEW.md, section 7).
- A drum that fills to the brim while a valve blows gas into it can still stall a job (case `let-down-drum-full.json`); not traced.

