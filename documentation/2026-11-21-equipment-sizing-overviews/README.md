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
- 2026-11-21. Fixed the compressor's first publication (a7a07e246) and the inline movers' first-open layout. Added actual discharge pressure, shaft duty and equipment speed to the rotating Overview (c79be59a8). Compiled production and regression classes and checked all three priority readings in both themes at standard and minimum sizes (30fb6be69). Focused tests are pending while the dev client is open.

- 2026-11-21. Added one-dimension heater sizing (e58ccddc9), corrected unpowered air-cooler animation (6ecad1e2d), and simplified the constructor material labels (8349d00d8). Compiled production and regression classes, checked both themes in the constructor and simulator (13fcbb7d4), and ran Size All for the bundled crude case to steady state. Focused tests remain pending while the dev client is open. The fan animation was not checked in game.

### Rotating equipment follow-up

The reported centrifugal compressor emitted repeated publication failures for one registration. The form put the machine's rated capacity into a command field limited to 10 m³/s. The design catalog reaches 48.82 m³/s. The form now takes the adjustable target from the machine's controls. The reciprocating compressor also keeps a zero target instead of substituting its displacement. Fixed inline models continue to show their capacity and use the fitted block state to identify which Overview to open before the first publication.

The Overview reads discharge pressure from the accepted observation at the near end of the discharge run, projected to the physical nozzle's elevation. It includes accepted static pressure at zero flow. It uses actual machine shaft power and multiplies the accepted speed share by the equipment's design RPM, which accounts for gearing. Shaft data remains visible when no fluid island covers the equipment. The compact view opens on the primary readings. Individual port compositions remain unavailable on rotating equipment with aggregate-only flow publications.

The audit also found that a newly placed motor, generator or gearbox can still open its Datasheet before the queued shaft registration is available. That fallback is independent of the compressor publication failure. An unset pressure target is represented by the spec pressure in the shared form, which can be written by Apply.

The [GUI render guide](../../tools/heat-gui-renders/README.md) gives the render command. Local previews are under `tmp/process-equipment-overview/` and `tmp/rotating-key-readings/` in the worktree.

## Heater sizing and air-cooler fan motion

- New vertical heaters take one diameter from 2.5 to 12 m. The radiant height is twice diameter, capped at 20 m.
- New cabin heaters take one width from 4 to 12 m. Length starts at 6 m, increases by 5.5 m per metre of width before rounding to the nearest metre, and caps at 48 m. Above 24 m the existing twin-cell layout applies.
- The constructor's floor clearance stays under Place. The simulator's Auto and Manual settings share the same dimensions, and the parallel count is independent. Existing shapes and imported or Fixed designs keep their saved dimensions until the size is stepped. The construction summary still lists both dimensions.
- Size All on the bundled crude case selects H-101 at 11 × 45 m and 96.6 MW. The separate 86.2 MW load in the sizing regression moves from 12 × 45 m and 105.37 MW to 12 × 48 m and 112.72 MW, above the 103.44 MW spare-adjusted minimum. The largest single sizes and the coil laws are unchanged.
- Air-cooler fans previously used the default cosmetic motion of a non-mover. They now use the published speed from their heat side or the column that drives them. The model rests while power or a published running state is absent. Natural-draught cooling and the fan sound retain their existing paths.
- Constructor material buttons show material names and their existing service guidance. The simulator's Materials table still reports its cost index.

The [GUI render guide](../../tools/heat-gui-renders/README.md) records the constructor and simulator preview commands. Local copies are under `tmp/heater-single-size/`.
