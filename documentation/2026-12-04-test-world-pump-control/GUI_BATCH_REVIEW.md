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

## DCS pipeline connections

The captured main-station snapshot contains the desalter tile (`RESERVOIR #24`) with zero streams referencing it. Each of its four nozzle lines has its own compiled boundary node and can lie in a different island. The DCS now reads those islands and maps the boundary nodes to crude, wash water, oil and brine on the same tile.

Retained fittings resolve pipe faces through the registered physical joins, including rack transitions. Standalone drums use the compiled face's phase port. The installed blanketing inlet and pressure-relief outlet have distinct named anchors, separate from the process-vapor nozzle. A diverter's compiled run contributes its inlet and selected outlet to the drawing. At a junction with several inlets and outlets, a connected mixer and splitter preserve the pipe directions and their ports.

The console and linked wall use the named nozzle even when the schematic's usual inlet or outlet direction differs. Their automatic lines look for a route around symbols in the way. This applies to lines between visible nozzles on the DCS.

Eight focused classes passed across the initial run and the recheck, covering 63 tests in total. The new flowsheet fixture was previewed in light and dark at standard and compact sizes. Test and GameTest sources compiled. Solver tests and a live Minecraft session were outside this verification.

## DCS chart scales and pointer values

The vertical scale is labeled with the reading's tag, colour and display unit. The selected reading supplies the scale while the pointer is off the chart. With no selection, the first reading with a signal supplies it. Each reading keeps its own range, so the chart can show quantities in different units. A flat reading has one labeled level, and alarm readings use their state labels.

Hovering over either the Trends chart or the Flowsheet instrument chart shows the nearest trace's sample at the cursor time. The crosshair and the Trends table use the same sample. Gaps remain unavailable. The Flowsheet chart uses shorter time labels so the value and sample time fit in the panel. A linked wall shows the selected scale as part of its mirrored Trends view.

Focused client checks covered the scale and unit conversion, cursor and gaps, compact panels and the smallest linked wall, and the plot's draw budget. The charts were inspected in both themes at 464×254 and 320×240. Live client and solver checks were outside this verification.

## Water cooling tower controls

Target temperature is the induced-draft tower's sole editable process setting, for cooled water leaving the fill. New induced towers begin at the existing default of 25 °C. Applying a target on an older induced tower starts regulation. Loading an existing tower preserves its saved fan setting. Both tower designs continue to show measured cooling duty, and natural draft has no process controls.

At this stage the two water tower designs shared one drawing-only simulator tile. The five focused test classes passed 37 GUI, control and palette checks. Standard and compact software previews were inspected. Live client and solver checks were outside this verification.

## Water cooling towers in the simulator

The Heat palette offers induced-draft and natural-draft tower tiles. The induced unit starts with a 25 °C temperature target and one 10 m cell with 2 m of fill. The natural-draft unit starts at 60 m diameter and runs on passive draft. Both take geometry through their doors. Older generic tower symbols remain drawings.

The simulator reuses the placed tower's spray exchange and target-speed selection. Per-component atmospheric exchange is applied to the cooled stream and carried in the sheet's mass and enthalpy balances. Nitrogen and oxygen are included when the package holds them, even for a water-only feed. The model uses steady throughflow at atmospheric pressure and keeps the placed tower's basin inventory outside the flowsheet.

Compilation and 16 focused palette, layout and compound-basis checks passed. The Heat palette and both tower doors were inspected in light and dark at 790 x 524 and 464 x 254 using illustrative readings. Verification did not run the solver or a live client.

## Simulator furnace connections and duty modes

New furnaces expose two reversible connection pairs on the sheet, one for each coil. Either coil can have its own feed and product. A stream drawn between the coils runs them in series and is routed around the furnace. Both use the existing temperature calculations, individual pressure drops and one shared firing limit. The furnace summary shows the combined duty. The diagram identifies the duty of each coil.

Removed selectable fixed-duty modes from the simulator furnace, cooler, exchanger, kettle, drum and storage tank. Exchangers and kettles still accept area, and column duties remain process specifications. Existing series furnaces retain their connections, including those in the bundled sheets. Saved fixed duties remain active and display as read-only until a supported setting is selected.

Compilation and 32 focused editor, port, layout and GUI checks passed. The standard and compact furnace previews use illustrative readings and cover both wiring arrangements. Solver tests and a live client were outside this verification.

## Bundled furnace examples

The Crude unit (CDU) and Small crude unit each use a visible preheat stream from convection outlet to radiant inlet at H-101 and H-102. Each example keeps its existing feed and product stream IDs, final targets, firing limits and specified coil pressure drops.

The CDU's convection targets are 260 °C for the charge furnace and 100 °C for the startup heater. The Small crude unit uses 275 °C for the charge furnace and 140 °C for boiler feedwater preheat. These intermediate settings are design estimates. The old single-passage input sheets remain in test fixtures for the existing numeric regression references. The packaged sheets have fresh loading and port checks. Numerical results for the new wiring still need a solver run.

Eleven focused checks passed for example loading, coil wiring, the tutorial map and the tutorial stream path. The bundled sheet previews were inspected at the standard and compact sizes.

## Test-world display wall lag

The available December 4 integrated-client log records two server overruns around natural-draft tower placement. The construction messages report 22,947 and 41,371 blocks. The saved control data for that session has nine display walls and no source UUID on any of them, including the 7 by 4 CRUDE UNIT wall at (-3, -56, -49). The current branch returns a status view for an unpaired wall and skips its framebuffer. The file and log do not capture a linked-wall frame hitch in the reported session.

For a linked wall, `DisplayWallTextures.frame` refreshes all dirty textures in one render frame before the level draws. A new view or an unacknowledged alarm's one-second blink can invalidate the picture. The Flowsheet repaint decodes the data, lays out and routes the plant again, and draws to a 896 by 512 framebuffer on the main wall. Its `TargetCanvas` lacks batch forwarding, so it discards the batching requested by the painter. The work includes held pictures for nearby walls without a camera-frustum check. Between repaints, `DisplayWallRenderer` presents the cached texture as one quad.

First fix the render path. Forward batches to `GuiCanvas` and flush pending draws before framebuffer scissor changes. Reuse the route layout while the schematic and viewport are stable. Coalesce dirty updates and prioritize the nearest visible wall, with at most one normal repaint per game frame and the last texture displayed while a wall waits. Animate the alarm separately from the static schematic. Measure frame times and repaint counts in the integrated test world, with only the main wall paired, and compare with server tick duration.

A linked wall also asks the server to build a full terminal snapshot each control cadence even when the console is closed. `ControlPublication` cuts this down to the selected tab after building it. If a trace shows a server tick spike in publication, build the active tab directly and reuse the serialized plant diagram until topology or placement changes. Preserve the scheduled process updates and explicit wall pairing. The [earlier control benchmark](../2026-12-01-control-system/PERFORMANCE_REVIEW.md) found redundant snapshot work and left in-game GPU frame times unmeasured. The present diagnosis used source, a saved control file and existing logs. No performance capture or runtime code change was made.

### Draw batching and layout reuse

The target canvas forwards draw batches to the GUI canvas. It emits pending draws under their old scissor before switching clips and clears the offscreen scissor before rebinding the main target. Each target reuses the routed sheet and instrument positions for an equal schematic, including its tile labels. New geometry or font resources rebuild the layout. Readings, picks, framing and hit targets use the current view. An alarm blink reuses the decoded view and the layout.

The two focused classes passed 19 tests. A software replay of the saved yard wall's plant, using the mirrored Flowsheet painter, produced identical pixels and hit lists on fresh and cached paints at both 7 by 4 and 4 by 2 in both themes. At 7 by 4, its submission counter grouped 8,112 fill operations into 298 runs. That counter does not measure live frame times.
