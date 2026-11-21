# Equipment sizing and Overviews

In progress since 2026-11-21 in the equipment GUI worktree. The sizing change limits the new design choices. The GUI change uses accepted engine readings for each viewed device.

## Design dimensions

- New air-cooler bays use width in 0.5 m steps from 1.5 to 6 m. Length is twice width. The support follows the existing fan clearance and default height calculation. Bank count and the counts across and along a bank still determine its arrangement.
- The liquid and gas converter share the tank-width control. Shell height follows the existing 1.2 times width rule, rounded to whole metres with a 2 m minimum.
- The simulator's Auto catalog and Fixed stepper share the constructor's air-cooler sizes. The simulator has no fluid-converter tile.
- Existing builds, imported designs and fixed sizing records keep explicit dimensions. A change to width on a draft chooses the new proportions. The saved fields, validity of existing geometry and heat-transfer and pressure-drop formulas are retained.

The bundled crude cases were run through the current sizer. Both process runs reached steady state. The ten new bays cover at least 41.37% of their bundle face with the existing fan calculation, above its 40% minimum.

| Example | Previous selection | New selection | New bare area | Required area | Design drop | Rating |
|---|---|---|---:|---:|---:|---|
| E-102 residue cooler | 2 × 9 m, 6 across × 4 in series | 3.5 × 7 m, 5 across × 4 in series | 1706.40 m² | 1313.35 m² | 0.065 bar | Green |
| T-101 overhead condenser | 5.5 × 9 m, 2 across × 4 in series | 3.5 × 7 m, 6 across × 3 in series | 1535.76 m² | 1269.32 m² | 0.106 bar | Green |

## Equipment screens

- Converter Overview has mode and transfer controls, operating readings, alarms and rule information. Its schematic shows the Forge and IChemE tank fills and accepted transfer direction. The process inventory and accepted nozzle samples use the shared phase-aware composition cards. The Forge fluid identifier and recorded amount are on the tank hover.
- Fluid-side rotating equipment has a schematic, operating groups and shared composition cards. Where an accepted interval provides through-flow composition, it is identified as through-flow. A port without a separate published sample has unavailable composition. The driven centrifugal pump's graph is on Performance.
- Shaft-machine Overview shows the machine's schematic and nameplate or motor VFD curve. Shaft speed and power lead the operating readings. Existing command submission continues through the engine queue.
- The equipment GUI opens from local structure before the first publication. Live readings still follow the normal publication schedule.

## History

- 2026-11-21. Implemented single-width sizing (`93a47e2e1`), checked the two recorded simulator cases and compiled the sizing regressions.
- 2026-11-21. Modernized the converter and fluid-side rotating equipment (`6663be4fa`) and the shaft-machine screens (`3579cc36b`). Compiled production and regression classes and checked headless GUI renders in both themes at standard and minimum sizes (`d30c9b2c5`). The focused Gradle test run remains pending while the dev client is open. The owner performs in-game and 3D model checks.

The [GUI render guide](../../tools/heat-gui-renders/README.md) gives the render command. Local previews are under `tmp/process-equipment-overview/` in the worktree.
