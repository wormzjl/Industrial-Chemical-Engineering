# Column fence lag

Purpose: shorten the 22 s lag between a running column and the islands at its ports and utility sides, so heat exchanger networks around a column (and a later reactor) respond in seconds.

Lane: engine (`runtime/fluid/ColumnOperation`, `science/plant/port/PortAccounts`). Class: physics timing (dates of reads move; amounts stay exact).

Status: Planned, 2026-11-23. Nothing is built. The owner chose form A (no fence, L = 0) on 2026-11-23; D2 and D3 are open.

## Documents

- [COLUMN_FENCE_PLAN.md](COLUMN_FENCE_PLAN.md): what reads at the fence, why a shorter fence keeps results independent of job timing, the forms (0, one cycle, following the cadence), the work packages and the owner decisions.

## Code areas

- `runtime/fluid/ColumnOperation.java`: `FENCE_TICKS`, `ready`, `portsThrough`, `inletPlan`, `outletPlan`, `heatRead`, `room`, the wakes.
- `science/plant/port/PortAccounts.java`: `FENCE_TICKS`, `CYCLE_TICKS`.
- `runtime/fluid/Stills.java`: the same constant, out of scope.

## History

- 2026-11-23: plan written from a reading of the code at `d9962368e` (0.37.0), after the owner asked for a lag that follows the solver's response. No code, no test run.

## Open items

- D2 (the batch still), D3 (the reactor).
- The baseline (W0) is not measured.
