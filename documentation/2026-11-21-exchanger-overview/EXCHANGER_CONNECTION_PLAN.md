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


## Proposed nozzle root and transmitter seat

The exchanger uses the generic radial nozzle for all four body connections. The lower end of the straight nozzle neck is buried in the curved shell. Its outer flange has a weld-neck hub, but the shell end has no visible transition. The reported connection shows the vertical pipe running directly into the shell, with the elbow and instrument crowded beside the outer flange. A shell-conforming reinforcement collar and a separate nozzle neck make the load-bearing root legible. [Bharat Petroleum shell-and-tube exchanger specification](https://www.bharatpetroleum.in/pdf/s%26t%20exchanger.pdf)

Use these three details in the exchanger model.

- Form a low contoured collar that follows the native shell or channel curvature and blends into the selected nozzle diameter. Give the collar the adjacent shell finish, with a subtle beveled edge. Keep the root footprint clear of the adjacent body flange and saddle, including the small layouts and both vertical nozzle directions.
- Keep the equipment flange and mating pipe flange at their existing connection plane. Where there is room in the existing pipe cell, show a short parallel-sided spool before the bend so the flange and elbow read as separate pieces. Keep the flow arrow on a readable straight surface clear of the sensor take-off, following the existing plant-facing decal rules for bypass stations.
- Seat the temperature transmitter on a short metal hex union or adapter. In the current model the transmitter centre is 0.18 m outward from the nozzle tap. The wider coupling ends at 0.09 m, leaving 0.025 m of exposed narrow stem before the body’s rear face. The stem and the housing are emitted separately and are designed to meet exactly at that face. Derive the new stem and union geometry from a common rear seating plane and bury the last part of the adapter inside the housing by a small amount. Base the tap on the rendered nozzle diameter so the mount seats at both selectable sizes. Keep the wiring and flange studs clear.

Use the existing nozzle centre, face, and adjacent pipe cell as the assembly datums. Review top and bottom nozzles, both exchanger layouts, and the affected standard and bypass connections at Normal and Low detail before implementation is accepted.


### Drawing review

The same-scale comparison uses the 1.5 m × 9 m Standard exchanger's upper tube outlet. Its model and transmitter supply the base geometry. The flange mate and elbow poses are illustrative pipeline geometry that share a flange plane, outlet centreline and endpoint. The proposed collar follows the faceted shell and blends into the nozzle; the short hex union seats into the rear housing. The enlarged close-ups tint those two features for inspection. The section shows each mating interface and the fixed flange plane. Drawings are available in the worktree under [`tmp/exchanger-nozzle-seating/`](../../tmp/exchanger-nozzle-seating/), with no production model edits.


### Photo references after the first sketch

- [Teknoflow exchanger shop photo](https://www.teknoflow.co/wp-content/uploads/2023/03/Heat-Exchanger-Teknoflow-03-rotated.jpeg) shows cylindrical stubs seated close to the curved shell. [Enerquip finished exchanger](https://www.enerquip.com/wp-content/uploads/BEWHeatExchanger-27-copy.jpg) gives the overall scale of a flanged industrial nozzle.
- [Reinforcing pad close-up](https://www.piping-designer.com/images/photos/reinforcing_pad/DSC01541.JPG) shows the plate contour on a curved tank wall and the straight neck above it. It is a reference for the form of a separate pad.
- [Rosemount 3144P with attached thermowell](https://www.slevysurplus.com/surplus-equipment/instrumentation-automation/instrumentation-automation/262897693280-rosemount-3144p-temperature-transmitter-3144pd1a2e5m5xa-w-15-300-thermowell) is a bench photo of a real temperature assembly. The narrow metal connection and hex fitting join the housing to the process fitting.

For the next sketch, use the straight nozzle neck as the main silhouette. Where a pad is shown, draw it as a low plate on the shell with a small transition at the neck. Draw the transmitter with a visibly continuous metal neck and a compact hex fitting. This refines the shape proposed above while keeping the flange plane as the assembly datum.
