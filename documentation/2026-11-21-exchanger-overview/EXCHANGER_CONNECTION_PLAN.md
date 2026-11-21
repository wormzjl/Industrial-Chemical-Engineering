# Exchanger bypass control valves and plant connections

The approved layout is implemented for new exchanger builds. The reference drawings show a 1.5 m × 9 m exchanger on 2 m saddles. The three labelled sheets cover a Standard exchanger with tube bypass, a Standard exchanger with shell bypass, and a Crossflow exchanger with shell bypass.

## Piping and valve station

- Fit a pair of modulating valves to the selected circuit. CV1 sits on the exchanger inlet leg after the split. CV2 sits on the bypass leg. Both have upright actuators on accessible horizontal runs beside the exchanger.
- Put the package inlet and product on dedicated horizontal station flanges at the same elevation. The branch to the original inlet and the return from the original outlet are internal connections. The unfitted circuit connects at its original nozzles.
- Put the station on the tube flank for tube bypass, or the opposite flank for shell bypass. The Crossflow version uses an axial return along the station side because the original shell inlet and outlet share an axial row.
- The axial run scales in grid steps with exchanger length for tube stations and closely spaced shell nozzles. The split-to-mixer distance rises from two cells at 2 m to seven at 12 m. Standard shell stations follow the original nozzle spacing when it can accommodate the valve. CV2 and the tube return support move with the run. The valves and terminal flanges sit on integral support feet.
- In Auto the target is mixed outlet temperature or duty. In Manual the operator sets bypass share. The controller allocates the flow between separately metered valves. CV1 passes the initial feed and CV2 starts closed.

## Plant connection IDs

| Mark | Stream | Where to attach |
| --- | --- | --- |
| T1 | Tube inlet | Station feed flange with tube bypass. Lower front nozzle with shell bypass. |
| T2 | Tube outlet | Station product flange with tube bypass. Upper front nozzle with shell bypass. |
| S1 | Shell inlet | Station feed flange with shell bypass. Upper shell nozzle with tube bypass. |
| S2 | Shell outlet | Station product flange with shell bypass. Lower shell nozzle with tube bypass. |

The rings identify the exposed block face. The arrows show process flow, pointing into the flange at inlets and away at outlets. Each sheet lists the first player pipe cell relative to the equipment origin for the north-facing example. With tube bypass the fitted feed faces north and product faces south. With shell bypass the fitted feed faces south and product faces north. Horizontal faces rotate with the unit. Vertical faces of the direct nozzles keep their orientation.

The constructor ghost, pipe-laying overlay and Overview use the same role names, IDs and colours. The two world overlays use the actual exterior faces from the resolved layout. The pipe tool snaps to the cell directly across the marked face and excludes internal tee and valve joints. Construction and pipe placement both check whether the adjacent cell is available.

## Drawing and save compatibility

The installed drawings use the production geometry and the same port data as the pipe tool. The labelled renderer writes under `tmp/exchanger-trim-installed/`. See [equipment drawings](../../tools/equipment-drawings/README.md) for the command. The short shell layouts can take a clearance jog around the saddle, and elevated shell returns run outboard before dropping. For the 0.5 m × 2 m example, scaling reduces the tube flange span from 8 m to 5 m and the Crossflow shell flange span from 9 m to 5 m. The original nozzle coordinates and all three 1.5 m × 9 m reference station endpoints are preserved. Existing installed single-valve stations retain their layout, while an older constructor draft resolves to the paired layout for a new build.
