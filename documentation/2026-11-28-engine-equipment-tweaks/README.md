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

Status: built 2026-11-28 on `claude/engine-equipment-tweaks-1a734d`, not merged. The changed classes' tests and the equipment gates pass. No merge preparation yet.

## Documents

- [PRIME_MOVER_EFFICIENCY_REVIEW.md](PRIME_MOVER_EFFICIENCY_REVIEW.md): the efficiency law of each family, with its data, sources, fit and scatter, and the results that moved (fuel, exhaust, stacks, nozzles, layouts).
- [EQUIPMENT_TWEAKS_REVIEW.md](EQUIPMENT_TWEAKS_REVIEW.md): the other four fixes, each with the reading taken, what the code did and the change.

## Code areas

- `PrimeMover.Family.ratedEfficiency` and `Model.efficiency()`. The record no longer holds an efficiency. `ofRating` matches the nearest model within 5 %. The datasheet shows the efficiency to one decimal (`PrimeMoverDesign`). `TURBINE_LAYOUT_REVISION` goes from 17 to 18.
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
  - `PrimeMoverTest`: moved pins, and the new tests `efficiencyRisesWithSize` and `anEarlierRatingStillNamesItsModel`.
  - `ShaftCouplingTest.aCreativeMotorDrawsTheShaftOfTheMachineItDrives`.
  - `compat/layouts/layouts.txt`: five gas turbine rows.
  - `pipe-reflections.csv`: the two gas turbine rows.

## Open items

- Merge preparation, when the owner asks for it: `CHANGELOG.md`, the `mod_version` proposal, the code guide (`rotating-machinery.md`: the prime mover law and the creative motor's shaft size; `instruments` and control: the click install and the column parts' sockets), the tutorial and the final lane. No translation commit: `en_us.json` is unchanged.
- To be seen in game by the owner, at most one check:
  - The two item icons.
  - The install by click on a large vessel.
  - A column's drums and valves losing their sockets on completion and getting them back on removal.
  - The creative motor's stub size.
- Owner's choice: one law per gas turbine family (the fleet fit), or two laws for aeroderivative and frame (keeps the classes, loses a monotone catalogue). The fleet fit is built. The efficiency review, "The scatter the law smooths".

## History

- 2026-11-28: the owner's five items. All of the work ran on the main thread: research, the law's fit, the five changes and the tests. The batch's test classes were picked from `affected.mjs select` (32 classes of `test`, all 35 of `equipmentGates`), and the left-out methods were excluded.
  - `test`: 422 tests pass.
  - `equipmentGates`: 3 failures, the moved turbine layouts and the turbine reflection counts.
  - The layout revision was raised, the new table recorded, and the counts updated. The golden test and the reflection test then pass.
  - The nozzle pipe blocks are unchanged.
