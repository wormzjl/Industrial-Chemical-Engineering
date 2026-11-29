# One wall per fired heater: review

The owner, 2026-11-29: "Single corrosion entity for furnace", then picked "Engine: one wall record" over a display-only reading.

## Expected behaviour, and the simplification

A real fired heater has two tube banks: the convection coil (flue gas 400 to 800 °C, the process cold) and the radiant coil (firebox flame, the process at its hottest). Each bank thins at its own rate. With one record the heater has one wall: one loss, one life, one failure, one repair. It wears at the faster coil's rate, so the one number never reads better than the worse bank.

In numbers: radiant 1 mm/y, convection 3 mm/y (the convection coil's colder end below its water dew point) and a 3 mm allowance. Before, the convection coil was through in 1 process year and the radiant coil after 3. Now the heater is through in 1 process year, and both coils close then. Where the radiant coil is the faster, nothing changes for the radiant coil, and the convection coil now fails with it.

## What the code did, and does now

Before: `Integrity` kept one record per heat side, so a heater had two walls. Each had its own loss, its own LEAKING and its own repair. The furnace Overview showed two Corrosion readings, Radiant and Convection.

Now (`runtime/fluid/Integrity`):

- The radiant coil's record holds the heater's wall (`holder`, `member`, `coil`: a `FIRED_HEATER` side whose registered partner is the other coil).
- The wall books `wallRate`, the larger of the two coils' rates. Each coil is still evaluated on its own fluid. `wallMechanism` names the faster coil's mechanism.
- The convection coil books no loss and saves a wall loss of 0. Its fouling, salt and coke stay its own, and the Fouling group still shows two coils.
- `wall(id)`, `status(id)` and the weeping read the heater's wall from either coil.
- When the wall is through, both coils close and release their holdup, once.
- A repair that names either coil renews the wall. `set` (the `/icheme integrity` command) puts a loss given to either coil on the wall.
- On load, a world saved with a convection coil's own loss gives the heater's wall the larger of the two losses; the convection coil's loss becomes 0.

The furnace Overview (`client/gui/common/FurnaceOverview`) shows one Corrosion reading, "Corrosion allowance left" (`wall:left`), the same from either coil's menu.

## Saves

No format changes: the integrity facts keep their fields, units and meanings. The convection coil's `wallLoss` is now always 0, since its wall is the heater's, and the radiant coil's is the heater's. The load-time fold above is the only treatment of older worlds. It keeps the worse loss, and the mod is unreleased.

## Checks

- `IntegrityTest.aFiredHeatersTwoCoilsShareOneWall`:
  - the faster coil's rate and mechanism, read from both coils;
  - the ledger holds the loss on the radiant coil only;
  - a loss set on the convection coil is the heater's, and the convection coil keeps its deposit;
  - LEAKING on both coils, both close and release once;
  - a repair naming the convection coil renews the wall;
  - an older save's convection loss loads as the larger loss.
- `FurnaceOverviewTest`: one `wall:left` reading, no per-coil ones.
- Ran and passed: `IntegrityTest`, `FurnaceOverviewTest`, `DeterministicMathSourceTest`, `EquipmentRepairTest`, `HeatSideCokingTest`, `DecokeEngineTest`, `FurnaceOverviewDataTest`. `Integrity` is loaded by most of the suite (the `affected.mjs` selection), so the rest is left to the final lane.

## Not covered

- No in-game check.
- A gas turbine's exhaust coil, a kettle and an exchanger keep one record per side. Only a fired heater's two coils share a wall.
- The port-lines batch changes `Integrity`'s evaluation (the desalter unit's vessel). This change touches booking, the failure loop, repair and the reads, which are other methods; whichever batch merges second resolves any overlap.
