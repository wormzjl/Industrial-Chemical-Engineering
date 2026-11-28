# Engine and equipment tweaks

Purpose: five small tweaks and fixes the owner listed on 2026-11-28:

- Prime mover efficiency rises with size, from a stated source.
- The creative motor draws its machine's shaft.
- Installing on a vessel needs only a click on it.
- The blanketing valve and the PSV get their own item models.
- A built column's valves and drums have no data socket.

Lane: equipment and rotating machinery. The batch touches these files:

- `science/machine/PrimeMover`.
- `science/equipment` (`PrimeMoverDesign`, `ProcessUnit`, `EquipmentShape`, `ShapeRasterizer`, the valve geometries).
- `runtime/fluid/ShaftTrains` and `FluidWorldAuthority.ShaftHost`.
- `runtime/instrument`, `runtime/control/ControlHosts` and `runtime/assembly/AssemblyService`.
- The client models.

Class: tweaks and defect fixes.

Hot files: `FluidWorldAuthority`, `EquipmentShape` and `ShapeRasterizer` are also changed by the port-lines batch (`claude/port-lines-and-desalter-unit-211126`). The two batches change different hunks: this batch adds a record field and the shaft host's size calls. The second batch to merge resolves the overlap.

Status: built 2026-11-28 on `claude/engine-equipment-tweaks-1a734d`, not merged. The changed classes' tests and the equipment gates pass; the rest of the selection is left to the final lane. The turbine body is snapped to the block grid (owner's option B). No merge preparation yet.

## Documents

- [PRIME_MOVER_EFFICIENCY_REVIEW.md](PRIME_MOVER_EFFICIENCY_REVIEW.md): the efficiency law of each family, with its data, sources, fit and scatter, and the results that moved (fuel, exhaust, stacks, nozzles, layouts).
- [EQUIPMENT_TWEAKS_REVIEW.md](EQUIPMENT_TWEAKS_REVIEW.md): the other four fixes, each with the reading taken, what the code did and the change.

## Code areas

- `PrimeMover.Family.ratedEfficiency` and `Model.efficiency()`. The record no longer holds an efficiency. `ofRating` stays an exact match. The datasheet shows the efficiency to one decimal (`PrimeMoverDesign`). `TURBINE_LAYOUT_REVISION` goes from 17 to 18. `buildTurbine` starts the body `TURBINE_SLEEVE` (1.45 m) behind the exhaust duct's neck.
- Creative motor:
  - `ShaftTrains.resize` and `usersTorque`, and `Host.drawnPixels`.
  - `ProcessUnit.drawnTorque`.
  - `EquipmentShape.ShaftEnd.radius` and `ShapeRasterizer.Shaft.pixels`.
  - `CreativeMotorBlock.SIZE`, `CreativeMotorGeometry.shaft(axis, sign, pixels)` and `MachineAnimation`.
- Install by click:
  - `InstrumentHosts.clicked`, `installable`, `clickedMount` and `clickedFitting`.
  - `InstrumentService.request`, `commit` and `requestSensor`.
  - `InstrumentRenderer`.
- Item models:
  - `BlanketValveGeometry.item` and `ReliefValveGeometry.item`.
  - `FluidDeviceModel` bodies `blanket_valve` and `safety_valve`.
  - `models/item/gas_blanketing_valve.json` and `pressure_safety_valve.json`.
- Column sockets:
  - `AssemblyService.columnHolds` and `rebindParts`.
  - `ControlHosts.bind` and `columnPart`.
- Tests:
  - `PrimeMoverTest`: moved pins, and the new test `efficiencyRisesWithSize`.
  - `ShaftCouplingTest.aCreativeMotorDrawsTheShaftOfTheMachineItDrives`.
  - `compat/layouts/layouts.txt`: five gas turbine rows.
  - `pipe-reflections.csv`: the two gas turbine rows.

## Open items

- Against 0.37.2, 3 of the 16 gas turbine packages change a nozzle-to-shaft gap by one block: both IND-5 packages and IND-15's heat-recovery package. A placed unit of these refreshes with one connection off by a block, which only affects test worlds. The efficiency review, "The turbine body on the block grid".
- Owner's choice: one law per gas turbine family (the fleet fit), or two laws for aeroderivative and frame (keeps the classes, loses a monotone catalogue). The fleet fit is built. AE-50 goes from 41 to 38.8 %, HD-130 from 35 to 40.4 %. The efficiency review, "The scatter the law smooths".
- Test coverage: `affected.mjs select` picked 509 `test` classes, 6 `holdGates` and 35 `equipmentGates`. 32 `test` classes (the changed classes' tests and their direct users) and all 35 `equipmentGates` classes ran. The rest, the hold gates and the GameTests are left to the final lane.
- Merge preparation, when the owner asks for it:
  - `CHANGELOG.md`.
  - The `mod_version` proposal.
  - The code guide: `rotating-machinery.md` for the prime mover law and the creative motor's shaft size; the instruments and control chapters for the click install and the column parts' sockets.
  - The tutorial.
  - The final lane.
  - No translation commit: `en_us.json` is unchanged.
- To be seen in game by the owner, at most one check:
  - The two item icons.
  - The install by click on a large vessel.
  - A column's drums and valves losing their sockets on completion and getting them back on removal.
  - The creative motor's stub size.

## History

- 2026-11-28: the owner's five items. All of the work ran on the main thread: research, the law's fit, the five changes and the tests. From the `affected.mjs select` selection, 32 `test` classes and all 35 `equipmentGates` classes ran, with the left-out methods excluded.
  - `test`: 422 tests pass.
  - `equipmentGates`: 3 failures, the moved turbine layouts and the turbine reflection counts.
  - The layout revision was raised, the new table recorded and the counts updated. The golden test and the reflection test then pass.
  - Committed as `953aa2d99`. Its message says the nozzle pipe blocks did not move, but the golden rows cover only models 1, 5 and 8.
- 2026-11-28: review pass.
  - A scratch probe compared every prime mover model, heading and package at `95484a59b` and at the batch. Engines do not move. IND-5's nozzles move one block toward its shaft end, which goes to the owner. IND-15, AE-50 and HD-130 change length at the stack end only.
  - The column-part branch of `ControlHosts.bind` drops only the port, not the binding that the column's member inputs read.
  - The 32 `test` classes rerun and pass (422 tests), as do `EquipmentRefreshTest` and `EquipmentShapeCompatTest` (35 tests), which read the layout revision.
- 2026-11-28: the owner asked to see the IND-5 change first. A before-and-after drawing was built from the real layout cells (scratch, not tracked) and shown. The cause was read in `buildTurbine`: the body's start drifted with the stack size, while the fuel nozzle and the coupling face snap to blocks in opposite directions.
- 2026-11-28: the owner chose option B, snap to the grid. The body now starts a fixed sleeve behind the exhaust neck.
  - Every sleeve from 0.75 to 1.75 m was scored by a hand port of the formulas, which matches the probe. The fewest packages any sleeve changes is 3, for sleeves from 1.35 to 1.59 m; 1.45 m was taken.
  - Probe at 1.45 m: both IND-5 packages and IND-15's heat-recovery package change; the other 13 keep every gap; engines do not move.
  - The layout table and the reflection counts were recorded again against 0.37.2, at revision 18.
  - The 32 `test` classes (422 tests) and the 35 `equipmentGates` classes (339 tests) pass.
  - Of the left-out methods: every shaft end meets a free block. The nozzle check fails on the engine MS-5000, a known failure on `main`, and passes for every gas turbine when run on those alone.
  - A result page was shown to the owner.
- 2026-11-28: the owner: no old-save matching. `PrimeMover.ofRating` is the exact match of 0.37.2 again, and `anEarlierRatingStillNamesItsModel` is removed. A shaft unit placed before this batch carries an engine rating that no longer matches; it is a test world. The 32 `test` classes (421 tests) and the 35 `equipmentGates` classes (339 tests) pass.
