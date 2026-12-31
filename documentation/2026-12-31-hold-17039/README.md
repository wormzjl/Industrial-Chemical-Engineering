# The hold of island 17039 (2026-12-31)

**Status:** Diagnosed 2026-12-31; nothing built. The fix waits for the owner's ruling (review, section 5). Branch `claude/laughing-dijkstra-cd556c`.

In the owner's reaction test world the sour water drum's network held at tick 30,400 with "Invalid composition", and the plant fell some 8,500 ticks behind.

## Documents

- [HOLD_17039_REVIEW.md](HOLD_17039_REVIEW.md): the expected behaviour, both causes with their measurements, the proposal and its options.

## History

- 2026-12-31: the held job cut from the save and replayed; the refused amount traced to a check valve's stock; the wait of the other networks measured on a reload of the save.

## Code areas

`science/thermo/phase/ThreeSlotFlash`, `TwoPhaseFlash`; `science/fluid/network/PortPlan`; `runtime/fluid/IslandCoordinator`, `IslandClock`. Read only.

## Open items

- The owner's ruling on A (the ports' floor and the split) and B (how long a plant waits for a held network).
- Two faults of network 17036, seen after the hold: "Newton workspace structure changed", and a slice that spends its whole work limit without a step (review, section 6).
