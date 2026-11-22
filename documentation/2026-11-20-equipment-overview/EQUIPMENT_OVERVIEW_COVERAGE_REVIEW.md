# Equipment Overview coverage — 2026-11-22

The audit follows the current branch's registered menus and the blocks that open them. An equipment Overview uses the new operating layout. Shared kit changes, such as the rotary selector or phase labels, count as partial coverage.

## Operating screens still on the older layout

| Equipment | Current screen |
| --- | --- |
| Kettle reboiler | The older heat screen selects the tube bundle or shell pool. The dedicated Control tab and older stream table remain. The tube-side switch uses the shared rotary. |
| Batch still | The pot and condenser use the existing still controls and older stream table. Firing and reflux use the shared rotary. |
| Standalone steam ejector | The registered three-port ejector opens the common fluid-device screen without an ejector-specific Overview. The column's integrated ejector has readouts in Basic info. |
| One-block Fluid Reservoir | The generic reservoir has its older inventory and Outlets pages. The drum and storage-vessel layouts require a matching constructed shape. |
| In-line filters and control valves | The common device pages still provide the filter's captured solids and recovery action, and the control valve's opening and sensor settings. |
| Diverter valve, instrumented pipe, pipe-mounted safety valve | The diverter opens its generic page on sneak-use. An instrumented pipe uses the generic readout or Connections page. A pipe safety valve uses its single accessory page. Plain pipes have no normal-use menu. |

Sources: `FluidDeviceScreen.identifyEquipment`, `hasEquipmentOverview`, `renderContents`, `rebuild` and `deviceInput`; `FluidDeviceBlock.useWithoutItem`; `HeatControlColumn`; `StillDoor`; `OperationReadouts`.

## Coverage already in use

- The column uses the reworked Operation page and phase-aware composition cards.
- Drum, floating-roof tank and storage sphere use the vessel layout. Boundary sources and sinks, flare and both chimneys use the boundary layout.
- Air cooler and both cooling towers, both fired heaters, and the shell-and-tube exchanger use their equipment-specific Overviews.
- Liquid and gas converters, pumps and compressors including the inline variants, vacuum pumps, steam turbine, combustion engine and gas turbine use the process equipment Overview. Rotating equipment can only show individual nozzle compositions where the existing publication supplies the samples.
- Motor, generator, gearbox, creative motor and optional Create coupling use the shaft-machine Overview with schematic or nameplate and operating readings.

Sources: `VesselOverview.supports`, `BoundaryOverviewData.kind`, `CoolingOverview.supports`, `ProcessOverviewData.of`, `MachineScreen`, `MachineOverview` and `AssemblyScreen`.

## Other screens

Local controllers, the DCS and alarm beacons picked up shared switches and command handling. These retain their existing control-specific layouts. The constructor, process simulator, gauge and pipe-tool dialogs, standalone datasheet, and Field Guide have their own layouts.

The constructor's WIP reactors, adsorber, cyclone, FCC converter, delayed coker, boilers and gasifiers are buildable models with datasheets. `EquipmentInfo.SHAPE_ONLY` and `EquipmentShape.fluidDevice` exclude them from the operating-screen backlog. The pollution monitor reports in chat and has no screen to port.

This audit compares live code paths and revision history. No GUI code or visual assets were changed.
