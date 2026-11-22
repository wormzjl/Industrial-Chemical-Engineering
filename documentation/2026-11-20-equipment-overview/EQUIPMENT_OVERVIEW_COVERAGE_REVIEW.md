# Equipment Overview coverage — 2026-11-22

The audit follows the current branch's registered menus and the blocks that open them. An equipment Overview uses the shared operating layout with a readings pane, schematic and phase-aware composition cards.

## Operating screens ported after the audit

| Equipment | Overview |
| --- | --- |
| Kettle reboiler | Tubes and shell pool show their accepted streams. The pool adds an inventory card and a level schematic. The side selector and Control tab are retained. |
| Batch still | The pot shows its level, inventory and published nozzle streams. The condenser shows its cooling-water streams. Firing, reflux and the fuel slot keep their existing commands. |
| Standalone steam ejector | The schematic identifies suction, motive steam and discharge. Suction uses accepted transfer through the ejector body. Motive and discharge are unavailable in the current publication. |
| One-block Fluid Reservoir | The schematic shows the liquid level and published face connections. The composition pane shows inventory and accepted face streams. The Outlets tab continues to show outlet diagnostics. |
| Inline filters and control valves | The line stream uses aggregate transport. The filter shows captured solids, mean particle size and recovery. The control valve keeps its opening, linked sensor and setpoint. |
| Diverter valve and instrumented pipe | The diverter shows its connected outlet and line transport. The pipe keeps its instrument readings and Connections diagnostics. Plain pipes still have no normal-use menu. |
| Pipe-mounted pressure safety valve | The standalone Overview keeps the set pressure, protected-line pressure, relief rate and discharge destination. Its composition is labeled as the line stream. |

The screens open from placed equipment metadata and use the cached publication as it arrives. An unsampled port remains unavailable. The revamp uses the existing command and publication routes.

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

Software previews cover 11 equipment configurations at standard and compact sizes in both themes. The check uses the shared GUI components with illustrative readings. Production compiles. The isolated GUI tests bypass a pre-existing compilation error in the texture-coordinate assertions of `ProcessUnitTest`.
