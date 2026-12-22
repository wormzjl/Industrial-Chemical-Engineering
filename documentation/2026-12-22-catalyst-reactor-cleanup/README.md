# Review and cleanup of the catalyst and trickle-bed reactor merge

Purpose: the merge `0e44254e8` (0.44.0, designed catalysts and the trickle-bed reactor) reviewed for unreasonable designs and
interactions, its duplicate and unused code removed.

Status: merged into local `main` as 0.44.1 on 2026-12-22, from `claude/funny-kapitsa-11e901`. Not pushed.

Class (`COLLABORATION.md` section 4): PHYSICS. The reactor's cycle and its readings move; no saved format's number
changes.

The owner's words (2026-12-22): "review the recent merge, cleanup and consolidate. Look for unreasonable designs and user
interactions".

## Documents

| Document | Holds |
|---|---|
| [CATALYST_REACTOR_CLEANUP_REVIEW.md](CATALYST_REACTOR_CLEANUP_REVIEW.md) | The result, the owner's answers and what they rest on, the choices open to a veto, the findings |
| [UNIT_CUT_REVIEW.md](UNIT_CUT_REVIEW.md) | One port-account class for the desalter, boiler, reactor and tower: what merged, what differed |

## Code areas

- The shop: `CatalystShopScreen`, `CatalystShopColumn`, `CatalystShopNetwork`.
- The loading menu: `ReactorCatalystMenu`, `ReactorCatalystLayout`, `ReactorCatalystScreen`; `OwnSlotsMenu`, shared with the feeder.
- The reactor's pages: `ReactorColumn`, `FluidDeviceScreen` (page Controls), `FluidNetwork.reactorSets`.
- The designer: `TrickleBedDoor`, `ReactorGlass`, `ReactorElevation`, `ReactorFigure`.
- The engine: `ReactorOperation`, `ReactorCatalyst`, `ViewBuilder.reactorView`, `BedCycle`, `BedBands`, `BedTable`, `ReactorDesign.standardValveCapacity`.
- Oxygen in the intake: `Oxidation`, used by `ReactorOperation` and `TrickleBedUnit`.
- The cut units' line side: `UnitCut`, `LoggedUnitCut`, `UnitPorts`; `DesalterCut`, `BoilerCut`, `ReactorCut`, `TowerCut` on them.
- Pages follow an engine edit: `FluidPresentation.consumers`, `FluidWorldAuthority.engineEdit`.

## Verification

- Selected tests (`affected.mjs select --since 0e44254e8`, no FULL line) on the tree of `be3349959`: `test` 853 classes, 5,317
  tests, one failure (`SimulatorTourTest`: a tour stop could not stand on a choice row, fixed at `923cabb9f`); `holdGates` 104,
  `columnGates` 450 and `equipmentGates` 464 tests passed. After the fix, `select --since be3349959`: 39 classes, all passed,
  with the left-out `LayeringTest` methods. `ReactorMemoryTest`: 31,216 and 32,544 B of 32,768.
- The left-out `DeviceTourTest.everyStopStandsOnItsPageAndTheFirstOnEveryDevice` failed on the natural draft tower's page,
  which this batch does not touch: the test asked the vessel's Overview whether it is compact. It asks the page's own now.
- GameTest batches `catalyst` and `reactor`: 7 of 7, on the final code.
- Renders of the shop, the loading menu, the reactor's pages and the designer (`tools/heat-gui-renders`), light and dark, at
  464 by 254 and in the 320 by 240 window, before and after (`tmp/merge-review/`, not tracked).
- The shared cut-unit class (`select --since 8dc667746`, no FULL line): `test` 363 classes, `holdGates` 5, `equipmentGates` 1, all
  passed on the first run, every reference exact; GameTest batches `reactor`, `catalyst`, `shell-boiler`, `shell-boiler-ports`,
  `kettle-steam`, `kettle-steam-later`, `cooling-tower`, `plant-sheet`, `plant-sheet-boiler`, `plant-sheet-tower`: 15 of 15. No
  batch is named after the desalter; its unit tests cover it.
- The owner's answers (`select --since ef2875ab0`, no FULL line): `test` 709 classes, 4,424 tests, `holdGates` 11 classes,
  `equipmentGates` 18 classes, 200 tests, all passed; GameTest batches `reactor`, `catalyst`, `plant-sheet`: 8 of 8.
  `ReactorMemoryTest`: 31,160 and 32,488 B of 32,768. The language files hold the same 7,344 keys each.
- The final lane (`lane.sh head` at `23a1f16c7`, 4 workers beside another session's run): 770 test classes, all passed; chain-100
  exact (deviation 0); 199 GameTests of 199; the campaign clean but for cold seeds 226 (Newton iteration limit) and 514
  (attempt limit), and coking seeds 6, 246, 279, 431, 621 and 908, held in every stored lane since 2026-12-07. The merge
  was made while the coking seeds still ran; their result came after it.
- Not run: a client check.
- Tools: `heat-gui-renders` kept (its renders follow the pages). No tool folder removed. Tutorial: the hydrotreating steps and
  the reactor's and the shop's tours say what is now true.

## Results that moved

- A reactor's thermowells, zone means and rises away from its table's own flow: the hydrogen's heat capacity counts. With the
  diesel test's hydrogen at 0.8 and 1.2 times the table's, the inlet reads -0.46 and +0.44 K.
- Gas-only cycles: no process hours, no pressure drop, no share removed; each zone at the gas's temperature.
- The bed's reference keeps 4 scalars, not 6.
- Oxygen in the intake: it burned nothing and stopped conversion; it now burns hydrogen, then oil, and heats the bed.
- The effluent's oil is lighter by the coke laid (1.488 kg in the coke test), and laying it takes heat. A burn mints nothing.
- An inlet's mixed temperature is weighted by heat capacity, not by moles.
- A sheet whose quench sets do not add up to the wired quench: each distributor takes its set, and the difference is named.

## Open

- The assumptions behind the owner's answers, open to a veto (the review's table).
- Not seen in a client: judged by tests and software renders.

## History

- 2026-12-22: review and fixes `138d686bb`, translations `49321a04e`, cleanup `be3349959`, the tour stop `923cabb9f`.
- 2026-12-22: one port-account class for the cut units (owner: "Do this task here"); no result moved.
- 2026-12-22: the owner's answers to Q1 to Q7 built: oxygen burns, coke has the oil's mass, no wait for a late table, quench
  sets as flows, `zoneCapacities` removed.
- 2026-12-22: merged into local `main` as 0.44.1 (owner: "Merge as 0.44.1").
