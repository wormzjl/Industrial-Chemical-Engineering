# Backward-compatibility audit

Reviewed the 0.36.0 work branch at `d73a44e2a` against `main` at `ec5e8cbb1` before the removal. The audit covered the branch diff and followed saved facts, constructor drafts, runtime consumers and render metadata to their callers.

| Area | What the branch did |
| --- | --- |
| Air cooler duty mode | Removed. The air cooler accepts manual fan speed or an outlet-temperature target. Duty remains available on equipment that uses it. [CoolingOverview](../../src/main/java/com/wormzjl/icheme/client/gui/common/CoolingOverview.java) |
| Air cooler and heater dimensions | Removed. Placement, saved equipment, constructor designs and simulator sizes all require the catalog length derived from the main dimension. [AirCoolerSizing](../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/AirCoolerSizing.java) · [HeaterSizing](../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/HeaterSizing.java) |
| Oversized elbows | Removed. The bend uses the supported pipe outside diameter through the elbow. [LineGeometry](../../src/main/java/com/wormzjl/icheme/science/equipment/LineGeometry.java) |
| Exchanger support posts | Chunk load converted registered iron-bar posts to the newer support block, including on paired stations. This path was removed along with the single-valve station. [EquipmentBypass](../../src/main/java/com/wormzjl/icheme/world/level/block/EquipmentBypass.java) |
| Gas turbine catalogue | The generic shape repair could clamp an old exhaust selection into the current catalogue. Mechanical law lookup uses saved duty while the shape uses an index, so the deleted 45 MW entry made that conversion ambiguous. Current placed shapes now require a current exhaust selection. [EquipmentShellBlockEntity](../../src/main/java/com/wormzjl/icheme/world/level/block/entity/EquipmentShellBlockEntity.java) · [ShaftTrains](../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShaftTrains.java) |

The audit also found preexisting primitives for an unpaired hydraulic bypass, burner-to-void graphs and the non-directional exhaust coil. The current simulator still uses the non-directional coil. The runtime burner save reader refuses an old firebox without a receiver. The exchanger’s construction and screen paths require the selected current configuration.

The column failure-modes review world now sizes air cooler bays on the constructor's width grid. The heat-equipment review world includes a plain exchanger and a factory-fitted shell-side bypass with a mixed-outlet target. The standard crude-unit test world already takes its cooler and fired-heater sizes from the simulator. In the fixed-bank sizing test, changing the bay from 2.5 × 6 m to 2.5 × 5 m moved its bare tube area from 752 to 581.4 m² (±0.5 m²) and the pressure-drop reference from 0.060 to 0.050 bar (±0.005 bar). The required surface remains 1313.4 m² (±0.5 m²).

## Compatibility already on main

- A missing pipe-joint field reads as all six faces. A missing vessel blanketing field reads as no blanket valve. [Fluid facts](../../src/main/java/com/wormzjl/icheme/runtime/fluid/FluidFacts.java)
- The old condensing steam turbine kind maps to the steam turbine with its condensing exhaust. Old layout stamps can trigger a rebuild of placed equipment. [Shape repair](../../src/main/java/com/wormzjl/icheme/science/equipment/ShapeRepair.java) · [Equipment refresh](../../src/main/java/com/wormzjl/icheme/science/equipment/EquipmentRefresh.java)
- A batch still can recover fuel stored in an older shell tag, including from an unloaded chunk. [Still fuel inventory](../../src/main/java/com/wormzjl/icheme/runtime/fluid/StillFuelInventory.java)
- An old pressure-valve controller can be converted to a sensor-backed valve during instrument reconciliation. [Instrument service](../../src/main/java/com/wormzjl/icheme/runtime/instrument/InstrumentService.java)
