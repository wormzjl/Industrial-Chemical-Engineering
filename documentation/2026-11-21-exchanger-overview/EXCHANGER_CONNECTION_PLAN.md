# Exchanger bypass control valves and plant connections

Design proposal for review. The render shows the native 1.5 m × 9 m exchanger with 2 m saddles and proposed piping on one selected circuit. The three sheets cover a Standard exchanger with tube bypass, a Standard exchanger with shell bypass, and a Crossflow exchanger with shell bypass.

## Piping and valve station

- Fit a pair of modulating valves to the selected circuit. CV1 sits on the exchanger inlet leg after the split. CV2 sits on the bypass leg. Both have upright actuators on accessible horizontal runs beside the exchanger.
- Put the package inlet and product on dedicated horizontal station flanges at the same elevation. The branch to the original inlet and the return from the original outlet are internal connections. The unfitted circuit connects at its original nozzles.
- Put the station on the tube flank for tube bypass, or the opposite flank for shell bypass. The Crossflow version uses an axial return along the station side because the original shell inlet and outlet share an axial row.
- The control target is downstream mixed outlet temperature. The proposed controller coordinates both valves to adjust the split. The render shows the two modulating valves. Valve sizing, position schedules and any independent manual isolation provisions are outside this drawing.

## Plant connection IDs

| Mark | Stream | Where to attach |
| --- | --- | --- |
| T1 | Tube inlet | Station feed flange with tube bypass. Lower front nozzle with shell bypass. |
| T2 | Tube outlet | Station product flange with tube bypass. Upper front nozzle with shell bypass. |
| S1 | Shell inlet | Station feed flange with shell bypass. Upper shell nozzle with tube bypass. |
| S2 | Shell outlet | Station product flange with shell bypass. Lower shell nozzle with tube bypass. |

The rings identify the exposed block face. The arrows show process flow, pointing into the flange at inlets and away at outlets. Each sheet lists the first player pipe cell relative to the equipment origin for the north-facing example. With tube bypass the fitted feed faces north and product faces south. With shell bypass the fitted feed faces south and product faces north. Horizontal faces rotate with the unit. Vertical faces of the direct nozzles keep their orientation.

The proposed constructor ghost, pipe-laying overlay and Overview use the same role names, IDs, colours and resolved positions. When placing pipe, the marker belongs only to the exterior face of a designated plant connection. The pipe tool would use the same resolved face when snapping to a station terminal. Internal tees and valve flanges are not attachment targets. The same layout must verify that the next cell is reachable and available for a pipe.

## Render and implementation boundaries

The sheets use the current native exchanger and valve meshes and a proposal-only pipe arrangement. The renderer writes under `tmp/exchanger-trim-proposal/`. See [equipment drawings](../../tools/equipment-drawings/README.md) for the command. The layout needs a constructor grid check across headings, exchanger sizes and saddle heights before use. Verify the actual placement cells, distinct external faces, actuator and operator access, and the bundle pull path. Preserve existing installed single-valve bypasses and the original nozzle coordinates when introducing a separate layout.
