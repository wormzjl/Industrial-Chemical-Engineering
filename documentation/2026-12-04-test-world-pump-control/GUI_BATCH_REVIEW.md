# GUI fixes (2026-12-05)

## Simulator feed

The fluid editor takes relative mole or mass amounts as one mixture. The feed keeps its existing carrier flow and conditions during composition edits. The Solids tab lets the operator add, edit and remove particle grades by catalog material, diameter in micrometres and mass flow in kg/s. The flowsheet already saves grades in these units. Its calculation and saved format retain their existing meanings.

## Equipment screens

Equipment has one Control door. The controller offers a simple loop and a program under that door. An unconfigured air cooler controller uses its outlet temperature and kelvin for the target. After the operator chooses an input, that input determines the setpoint's unit.

The pump Overview has one composition card for suction and one for discharge. The cards use the accepted transport and the pressure at each flange. A flange awaiting its first sample and a sampled flange with zero flow have distinct states.

A valve's Overview reports the input linked to its hosted controller, including a drum level sensor. The direct valve control's pressure and flow choices remain available. Following a cable change the server skips stale replay for valve menus, and the client waits for current connection data before displaying the link status.

The owner deferred the Fluid Generator crash investigation. The available logs did not show a matching stack trace.

## Display walls

The owner chose explicit pairing at the DCS, mirroring the linked terminal's current view, and opening that terminal by right-clicking the wall. A wall's saved source is optional and identifies one DCS by UUID. Older unpaired walls start without a source and keep their saved settings. Temporary viewport state belongs to the server session.

The wall follows Flowsheet, Tags and Trends with the terminal's display units, selection and viewport. It fits the content to the wall's aspect ratio. The Displays tab and equipment editing controls remain at the terminal.

This branch uses protocol `icheme-34` for the new display binding and viewport commands. The control facts baseline remains 7.

## Verification

The nine focused test classes covered 117 GUI, control and packet checks. The two classes with updated label assertions passed on recheck. Five headless display-wall GameTests passed. The pump preview was inspected in both themes at standard and compact sizes. Solver tests and a live development client were outside this run.
