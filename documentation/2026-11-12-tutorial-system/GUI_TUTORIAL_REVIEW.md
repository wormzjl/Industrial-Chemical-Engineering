# Tutorial refresh for the equipment GUIs

The Field Guide now directs players through the controls and screen labels used by the GUI revamp.

| Area | Guide and tour coverage |
| --- | --- |
| Equipment Overview | Readings, interactive schematics, published samples, phase selection, display units and full JSON Copy. Compact tours reveal the Diagram or Readings pane for the highlighted control. |
| Vessels and boundaries | Vessel levels and connections, accessory locations, source settings and accepted line composition. |
| Cooling and heating | Tower basin fill and flows, leaving-water target, air cooler inlet pressure, furnace coil duty and fuel buffer, kettle sides, and the exchanger's constructed bypass and tie-ins. |
| Still and inline equipment | Firing and return controls, still cooling-water connections, ejector sample availability, filter recovery, diverter routing, instrumented pipe and standalone relief. |
| Rotating equipment | Discharge pressure, shaft duty, speed, pump Performance, shaft diagram and nameplate. |
| Column | Inherited equipment specifications in Structure, the queued run selector, Basic info, grouped stream cards, hydraulic comparisons, the Fouling and Corrosion groups, Solver and the molar setpoints. |
| Simulator and constructor | One-dimension sizing, sending and importing saved designs, choosing one exchanger bypass side and choosing the gas turbine exhaust route during construction. |

The guide's Welcome chapter points to the Detailed setting in the client config. The still and start-up chapters use the current Overview and Operation controls at the corresponding advancement steps.

Production compiled and 53 selected tutorial tests passed through the isolated JUnit runner. The coverage render found every device and dialog tour anchor. Column and still previews use the shipped builders at standard and compact widths in both themes. The normal Gradle test compilation was bypassed because the worktree's existing texture-coordinate assertions fail to compile.
