# Backward-compatibility audit

Reviewed the 0.36.0 work branch at `d73a44e2a` against `main` at `ec5e8cbb1` before the removal. The audit covered the branch diff and followed saved facts, constructor drafts, runtime consumers and render metadata to their callers.

| Area | What the branch did |
| --- | --- |
| Air cooler duty mode | The Overview continues showing and operating a saved `DUTY` setting. It displays a status note until the player chooses fan speed or an outlet temperature. The duty law itself predates the branch. [CoolingOverview](../../src/main/java/com/wormzjl/icheme/client/gui/common/CoolingOverview.java) |
| Air cooler and heater dimensions | New sizes derive length from width or diameter. Fixed and imported sizes can retain their original explicit length until the player changes the design dimension. Air-cooler sizing tests cover this case. [AirCoolerSizing](../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/AirCoolerSizing.java) · [HeaterSizing](../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/HeaterSizing.java) |
| Oversized elbows | The renderer narrows the middle of a wide bend and keeps the original end rims. This changes geometry only. [LineGeometry](../../src/main/java/com/wormzjl/icheme/science/equipment/LineGeometry.java) |
| Exchanger support posts | Chunk load converted registered iron-bar posts to the newer support block, including on paired stations. This path was removed along with the single-valve station. [EquipmentBypass](../../src/main/java/com/wormzjl/icheme/world/level/block/EquipmentBypass.java) |
| Gas turbine catalogue | The generic shape repair could clamp an old exhaust selection into the current catalogue. Mechanical law lookup uses saved duty while the shape uses an index, so the deleted 45 MW entry made that conversion ambiguous. Current placed shapes now require a current exhaust selection. [EquipmentShellBlockEntity](../../src/main/java/com/wormzjl/icheme/world/level/block/entity/EquipmentShellBlockEntity.java) · [ShaftTrains](../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShaftTrains.java) |

The audit also found preexisting primitives for an unpaired hydraulic bypass, burner-to-void graphs and the non-directional exhaust coil. The current simulator still uses the non-directional coil. The runtime burner save reader refuses an old firebox without a receiver. The exchanger’s construction and screen paths require the selected current configuration.

## Compatibility already on main

- A missing pipe-joint field reads as all six faces. A missing vessel blanketing field reads as no blanket valve. [Fluid facts](../../src/main/java/com/wormzjl/icheme/runtime/fluid/FluidFacts.java)
- The old condensing steam turbine kind maps to the steam turbine with its condensing exhaust. Old layout stamps can trigger a rebuild of placed equipment. [Shape repair](../../src/main/java/com/wormzjl/icheme/science/equipment/ShapeRepair.java) · [Equipment refresh](../../src/main/java/com/wormzjl/icheme/science/equipment/EquipmentRefresh.java)
- A batch still can recover fuel stored in an older shell tag, including from an unloaded chunk. [Still fuel inventory](../../src/main/java/com/wormzjl/icheme/runtime/fluid/StillFuelInventory.java)
- An old pressure-valve controller can be converted to a sensor-backed valve during instrument reconciliation. [Instrument service](../../src/main/java/com/wormzjl/icheme/runtime/instrument/InstrumentService.java)
