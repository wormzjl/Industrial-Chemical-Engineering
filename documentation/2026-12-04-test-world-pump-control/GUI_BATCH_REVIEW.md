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

## Test-world generation audit

The physical plant and its startup still use the generator's own sizing case. The placed heaters already have real convection-to-radiant crossover pipes, and the charge and wash pump motors already receive their control settings in the startup sequence. The cooling tower, accessory, pipe-end, client cache and display rendering changes apply through existing placement or runtime paths. The generator's sensor helper already uses the revised accessory installation. The preset does not place either water cooling tower or a PSV or blanketing-valve demo. No physical plant layout or startup change is required for this batch.

The yard cables its nine displays to the corresponding stations but writes standalone wall layouts, titles and readouts. Current displays start unpaired and prompt for a DCS source. Once paired, each uses the terminal's view and Trends list. Update the yard guidance and its generation checks to exercise explicit pairing from Displays, then retire the unused standalone settings on newly generated walls. The main DCS selects three Trends readings today. Any of the old eight wall readings that should appear in its default Trends view need to be chosen there. The dump helper pairs a terminal explicitly before capture, while the yard test still checks the old wall settings.

The simulator placed at spawn gets the generator's own sized sheet and matching steady results. H-101 and H-102 in that sheet still have one aggregate passage each, even though the separate examples opened from the simulator have two. If the spawned sheet should demonstrate the new connections, produce a separate matching solved case without changing the plant's sizing and startup reference. The CDU sample exporter's write option currently takes the aggregate sheet from the generator, so it would overwrite the bundled example with the old ports. Preserve the split topology on that export path before using it to regenerate the example.

This was a source audit. No world was generated and no solver tests ran.

## Test-world pairing guide and CDU furnace ports

A sign beside the main DCS directs players to open **Displays** at each terminal, select its wall and choose **Use this DCS**. The yard still places the cables ahead of time. Players choose each wall's source, and the demo signs keep their individual instructions. Existing saves retain their generated yard.

The spawn simulator and the CDU exporter expand H-101 and H-102 into separate convection and radiant passages. Each crossover carries convection outlet to radiant inlet. The convection targets match the bundled CDU example at 260 °C and 100 °C. The physical plant still uses the same sizing inputs, outputs and build sequence.

The exporter writes the unsized split sheet. The spawn simulator retains the existing sizing facts and uses the physical sizing result as a warm start for one run of the split sheet. It stores matching steady results when they fit. If the run does not reach steady state, the split sheet remains available to open and run.

Seven focused non-solver checks passed. They cover the yard sign's placement and text fit, the CDU sheet's round trip against the bundled example, and preservation of sizing facts and the original sizing sheet. The exporter and fresh-world review tests compiled. A fresh-world build and steady convergence of the split sheet remain unverified.

## Larger display wall rectangles

Display walls now form from 2–16 columns and 1–10 rows of connected, coplanar panels with the same facing. Extending an existing wall keeps its record and explicitly selected DCS. The guide lists the size range and explains how to connect the wall and pair it from the terminal.

Walls use the existing content layout at 128 logical pixels per panel. Physical framebuffer density falls when needed to stay within the original 655,360-pixel budget. The 16×10 wall uses 1024×640 at 64 physical pixels per panel. The scaled canvas keeps one-pixel pipes and chart strokes visible and applies the same conversion to clips. The hit list stays in logical coordinates. Smaller text has fewer physical pixels at the largest sizes.

Twenty-six focused non-solver checks passed across formation, wall facts and rendering geometry. A software render of the yard's mirrored Flowsheet at 8×5 and 16×10 kept thin pipe runs visible and matched pixels and hit lists on fresh and cached paints in both themes. Live OpenGL rendering and world placement remain unverified.

## DCS pipe routing and external crossovers

The archived yard wall carried a pipe from the residue exchanger's tube outlet, HX-0016, to a junction. Its route passed behind the opaque column frame. Automatic DCS routes now avoid the column frame and apply the same rule to runs that start or end at a boundary. Inset equipment nozzles can keep their straight leads out of the symbol.

The CDU preheat pipe between the first two pumparound coolers joined two physical nozzles on the same column tile. The sheet builder had classified every same-tile run as internal and discarded the pipe. It now retains external runs between distinct exposed ports on a column or fired heater. Both furnace designs show all four coil ports and keep the physical convection-to-radiant crossover. The automatic route and presentation changes apply to the console and its linked wall.

Thirty-three focused non-solver tests passed. In the archived yard replay, the line from HX-0016's tube outlet retained both endpoints and detoured around the column. None of the archived runs crossed an unrelated equipment rectangle after the change. The archive predates the first endpoint fix. A separate fixture verified the restored pumparound crossover and the four furnace anchors. The game-test sources compiled, and current live publication remains unverified.

## Display wall text clarity

The largest wall still draws into a 1024×640 framebuffer. When the canvas reduces geometry to fit that target, glyphs draw at their native pixel sizes and start on whole framebuffer pixels. The layout uses matching font measurements for tag columns, trend axes and legends, and instrument label spacing. The wall texture uses nearest magnification for sharper strokes close up and linear minification at a distance.

Twenty-eight focused non-solver checks passed. Same-resolution software renders in both themes used the archived Flowsheet and illustrative Tags and Trends data. The renders show clearer alarms, instrument labels, tag rows and trend legends. Live OpenGL rendering remains unverified.

The desalter crop reported during this check shows open-end boxes on the heater and wash-pump discharge. The archived preview used the earlier capture with those destinations absent. A separate illustrative render with the current expected endpoints connects both desalter inlets, its oil outlet to the third pumparound cooler, and its brine outlet to the rundown. It verifies the drawing of those endpoints. Live endpoint publication remains unverified.

## Anti-aliased wall font and locales

The Tags crop showed the blocky glyph edges of Minecraft's bitmap font even at native pixel size. The in-world wall now draws an 11 px Lato Semibold TrueType face with a 12 px line height. Drawing, truncation and layout use that font's metrics. Tags fits its columns to the visible names and values when there is room. One-panel-high walls keep seven short rows. The 16×10 wall still uses a 1024×640 framebuffer.

Lato 2.015 Semibold is bundled unmodified under the SIL Open Font License. Minecraft's default font is the fallback for glyphs missing from Lato, including Chinese and Japanese characters. Twenty-five focused checks passed. The same-resolution Tags previews used the packaged font, shipped messages, representative names and engineering values for English, French, Spanish, Simplified Chinese, and Japanese. All 40 names and 40 values with units fit without overlaps or missing glyphs. The CJK preview used the actual Minecraft Unicode glyphs with software interpolation. Live OpenGL rendering remains unverified.

## Display wall foreground layers

On the linked wall, Tags and Trends capture text and sample positions during the normal repaint. The wall renderer draws those details directly at the game's render resolution. Trend traces are continuous between finite adjacent samples, with gaps at missing readings. A chart's grid and background and the Flowsheet still use the wall's cached texture. Text that intersects a clip edge uses the same framebuffer scissor as before. The 16×10 wall keeps its 1024×640 framebuffer.

The wall's 11 px TrueType face now samples its glyph atlas at twice that density. Minecraft's glyph fallback still supplies Chinese and Japanese characters. Layout and visual text order are cached at repaint. The foreground draws through the game's shared buffers and depth testing.

Twenty-four focused checks passed across the framebuffer, wall painter and trends. At a simulated 2× projection, software previews kept eight complete tag values and all 18 label placements in each of the five bundled languages. The Trends preview drew two runs with a gap at the missing sample. Live sharpness, occlusion and rendering cost remain unverified.

## Minecraft default font on the display wall

The framebuffer and foreground text now use Minecraft's default font. The wall rebuilds its cached picture and layout when the language, Force Unicode Font or Japanese Glyph Variants changes. Tags and Trends still draw their foreground text directly in the world, and trend traces still draw over the cached chart grid.

Four focused checks passed, and the rebuilt mod jar contains no custom wall font. The software previews used Minecraft's default and Unicode glyphs for all five bundled languages. Both font modes showed all eight sample values with their units at 16×10 and 2×1. All sample names fit at 16×10. The 2×1 wall shortened one French name and two Spanish names with Force Unicode Font off. Compact Trends kept the legend, axis unit and gap at missing samples under both settings. Live option switching and GPU rendering remain unverified.

## Live wall font and frame times

The 7×4 crude-unit wall at (-3, -56, -49) was manually paired to its DCS in a copy of the December 4 test world. In English at 1920×1080, facing the wall from about 4.5 blocks, the default font drew readable Tags values and Trends labels. With Force Unicode Font on, parts of letters disappeared on both pages while the trend trace still drew. Tags became readable about 2 blocks from the wall. Switching the option off again restored the original layout and text at the same camera position. The font setting was changed in the Minecraft menu and returned to off before saving the copy.

The affected screen occupied about 1052 pixels across for 896 logical pixels. At that projection, a single Unifont texel covers about 0.59 screen pixels. Minecraft's text intensity layer samples the font atlas with nearest filtering, which explains the broken strokes and their recovery at the closer position. The software preview used a larger projection. A wall-only text pass with filtered glyph sampling is a candidate for improving readability at the tested distance while using Minecraft's font.

### Performance

The frame probe took 15-second windows after 3 seconds of warm-up at the same fixed spectator camera, with VSync disabled on an RTX 4070 Ti. The table shows whole-client frame intervals.

| View | Force Unicode Font | Median ms | p95 ms | p99 ms | Longest ms |
| --- | --- | ---: | ---: | ---: | ---: |
| Unpaired | Off | 1.31 | 1.85 | 2.83 | 12.26 |
| Tags | Off | 1.52 | 2.23 | 2.95 | 6.07 |
| Trends | Off | 1.31 | 1.85 | 2.59 | 7.56 |
| Trends | On | 1.32 | 1.72 | 2.52 | 11.35 |
| Tags | On | 1.48 | 2.05 | 2.74 | 14.47 |
| Tags after returning to Off | Off | 1.54 | 2.45 | 3.17 | 6.73 |

The main wall is the only paired one in this check. Tags was 0.20–0.60 ms above the unpaired p95 across these windows. Trends stayed near the unpaired p95 with one plotted flow trace. Wall-only draw time, the setting-change frame and simultaneous updates to several walls remain unmeasured. The copied plant continued to log an existing held island during the session.

For the measured Tags cost, reuse the emitted geometry for unchanged names and values across frames. The wall caches visual text order and resubmits glyphs every visible frame. For multiple linked walls, defer hidden framebuffer repaints and spread visible rebuilds across frames. Trends draws relative time from the selected span. Omitting the advancing timestamp from the wall-only view would let the current equality check skip unchanged traces. A fully populated eight-trace chart remains unmeasured. The probe was removed after the check.

## Filtered wall glyphs and paced repaints

Tags and Trends now sample the active Minecraft font atlas on a wall-only text pass. The pass keeps nearest sampling when each atlas texel covers at least one screen pixel in both dimensions and uses coverage filtering for smaller projected glyphs. Text and traces still draw directly over the cached wall texture. Minecraft's text pass remains the compatibility path with an Iris shader pack or if the wall shader cannot load.

The wall captures glyph vertices by font atlas during a repaint and reuses them each visible frame. It also retains the geometry on repaints with the same labels and font generation. Resource and font option changes invalidate the cached atlas coordinates. The repaint step uses the previous level frame's visibility and paints at most one wall. It picks the wall in the crosshair first, and otherwise picks the nearest visible wall. Other walls can keep the previous texture while waiting for their update.

Five focused checks passed. The fragment shader compiled and linked with Minecraft's text vertex shader and fog include in an offline OpenGL context. GPU readback verified nearest sampling under magnification and partial edge coverage under minification for both colour and intensity atlases. A software replay at 1.17 screen pixels per logical pixel covered Tags and Trends in all five bundled languages, with Force Unicode Font off and on. Across nine subpixel offsets, the filtered English Unicode Tags fixture reduced the count of completely dropped samples with at least 12.5% reference coverage from 16,572 to 5,715. Standard English, French and Spanish bitmap text stayed pixel-identical with Force Unicode Font off at that projection. Chinese and Japanese fallback text benefited from filtering with either setting. Live readability and frame times for this implementation remain unmeasured.

## Crude-feed flow sign on the DCS

FT-0001 is the crude-feed meter on the charge pump's discharge into the first preheat cooler. The archived DCS read −159.42 kg/s while the pump reported 159.42 kg/s out at 1950 kPa discharge and 149.9 kPa suction. The meter's internal positive sense followed the topology's endpoint order, which put the cooler first. The DCS originally published that raw sign.

An ordinary pipe is bidirectional. Tags, Trends, flowsheet bubbles and linked walls now show the mass or volume flow magnitude for standalone pipe flowmeters. The archived FT-0001 sample displays 159.42 kg/s. Valve-integral and equipment-port channels carry their own directional reference and keep their signed display. Controllers and alarms receive the raw sensor reading. The presentation change applies to existing test-world meters.

All ten checks in the focused DCS presentation class passed. They cover both pipe sample signs, the signed valve and equipment channels, and preservation of the controller input. The corrected reading in a live test world remains unverified.
## DCS stream editing and simulator parity

The DCS Flowsheet now picks open boundary boxes, stream labels and pipe segments through the simulator's hit tests. Dragging a boundary box sets its diagram position and keeps automatic obstacle routing. Dragging a segment makes a visual route with the equipment ports held in place. Double-clicking a stream opens the inline name field. A named stream also appears in Find, and the shared painter draws its selection.

The console saves the name and route as independent edits. They follow the physical stream key across publications, including reversals in the drawn direction. A blank name restores the default. Generated test-world consoles seed feed, product and utility names from the registered endpoints, including Naphtha, Kerosene, Diesel, Gas oil and Residue. A linked display wall uses the same published sheet.

The 130 focused checks covered GUI layout, shared routing, the saved stream fields and wire codecs. Offline renders exercised the moved and renamed outlet at compact and wide console sizes in both themes and in the wall mirror.

| GUI difference identified in the audit | Code to reuse | Follow-up |
|---|---|---|
| Simulator shows specific port names and the attached stream on hover | `SheetLayout.at` and the neutral port label parts of `SimulatorPage` and `StreamDoors` | Add DCS hovers for the physical equipment ports and keep simulator-only wiring actions out of them. |
| Simulator opens a stream detail view with solved composition and conditions | `Column`, display-unit formatting and `ContentsTable` | Bind them to valid cached measurements for that physical pipe. Draw unavailable readings when the station has no sample. |
| Simulator can undo layout edits | `StreamRoutes` plus the existing route selection and painter | Store compact DCS layout revisions and undo only cosmetic edits, with shared-station conflict handling. |
| Simulator creates, deletes and reconnects units and streams and runs design tools | Shared painter and layout, which both already use | DCS derives its connections from the built plant. Keep topology edits and design solves on the simulator or the physical build tools. |

## DCS port hovers, live stream readings and route history

Hovering an equipment port shows its name and connected stream. The DCS uses the simulator's port hit test and tooltip formatter, with connections matched at either physical end of a stream. An open port is labeled Unconnected.

Selecting a stream shows readouts in the wide console's side panel. On the compact console, select the stream and open Details. The panel shows mass flow, molar flow, temperature, pressure and the transported fluid's mole composition when available. It uses the simulator's unit formatting and component table. Readings describe the most recent accepted interval at the drawn stream's representative physical pipe. Confirmed zero flow and unavailable readings have distinct states. A new selection can wait for the next normal publication.

The selected stream's route panel offers Undo, Redo and Reset route. Ctrl+Z and Ctrl+Y step through the console session's route edits. Reset restores automatic diagram routing, including the default position of an open end, and can itself be undone. The server compares the stored route before applying a history action. A changed route invalidates history for that stream and preserves edits to its name.

Compilation passed. The scoped run passed 89 of 90 checks, including every new check. The Chinese simulator door check reported three furnace labels already missing from the branch's Chinese language file. The compact geometry follow-up passed both stream detail checks. The scope covered DCS and GUI behavior and the control protocol, with solver cases excluded.

The software previews exercised stream selection, the compact Details button, readings, composition, route controls and both empty states at 320 × 240, 464 × 254 and 944 × 524 in the light and dark themes. The previews use illustrative values. In-game behavior remains unverified.

## Flowsheet text on the display wall

The owner reported broken glyphs around the column and its instruments on the wall's mirrored Flowsheet, including straight on. The Flowsheet drew small glyphs with nearest sampling into the same texture as its pipes and equipment. Fractional glyph sizes could lose thin strokes during that first rasterization. The 1:1 front-on replay reproduced the damage at the texture's original size.

The mirrored Flowsheet now captures labels for the wall text pass shared with Tags and Trends. The pass uses Minecraft's selected font and cached glyph geometry, with coverage filtering for small text at game frame resolution. A label that meets an active clip edge is drawn into the framebuffer so the scissor clips it. The diagram draws into its cached target on the scheduled repaint.

The first foreground replay recovered strokes but left small Unicode labels dim. The final sampler uses area-weighted coverage across the projected pixel footprint, limited to six font texels per axis and clipped to the glyph's atlas bounds. At two or more texels per pixel, the coverage gets the opacity of two identical passes. Magnified glyphs use the font's nearest sampling.

The mirrored Flowsheet also sizes its labels up by as much as 25% to the native font size. Fixed labels use the space available inside their existing diagram shapes. The instrument layout reserves room for a long reading, then reuses that geometry across publications.

Compilation and 40 focused wall, layout, and drawing checks passed. The offline OpenGL probe verified color and intensity atlases, partial opacity for a one-texel stroke, and isolation from neighboring glyphs. The straight-on software replay used the bundled crude-unit layout and Minecraft font assets in all five bundled languages with Force Unicode Font off and on. It compares the same label geometry at 1:1 and at 75% of the framebuffer size. A dropped pixel has at least 12.5% integrated reference coverage and less than 3.5% coverage in the replay. The live wall render remains unverified.

## Compact column DCS arrangement

The generated station previously placed equipment on the diagram using the world plan. Physical clearances pushed the heaters far apart and put the bottoms exchanger well below the column. Automatic junctions also used physical coordinates when equipment had a saved schematic position.

The main station now groups the charge pump and preheat connection above the desalter and wash branch. The bottoms exchanger and the two parallel charge heaters sit near the column feed. The column's overhead equipment and pumparound loops remain inside its equipment frame. Automatic junctions follow their neighbors' schematic positions and use the middle neighboring row when those positions are arranged. Explicit junction positions stay authoritative.

Fresh test worlds receive this arrangement and the DCS defaults for the feeds, products and utilities. The generated names include Crude feed, Naphtha, Kerosene, Diesel, Gas oil, Residue, and the condenser water supply and return. The latest development save predated the stream defaults and had no stored names. The owner confirmed fresh generation is sufficient.

## Desalter and third pumparound connection

The first spacing preview used stale topology and showed an open end at the third pumparound tube inlet. The latest development save contains the direct compiled pipe from the desalter's oil outlet to that inlet. Its saved column assembly identifies that exchanger as PA3, and the main terminal's data cable reaches the desalter.

The same save contains the other three desalter routes. The startup heater feeds the crude inlet, the wash pump feeds the wash inlet, and the brine outlet runs to a sink.

The current presentation regression compiles the desalter oil nozzle and third pumparound cooler, then checks that the DCS draws exactly one stream between the two named ports. It exercises the topology compiler and the presentation code without advancing the plant.

## HX-0016 connections, live arrows and dark strokes

The saved HX-0016 tube outlet feeds the split to both charge heaters. At the zero-flow checkpoint, the flowsheet assigned all three runs to the splitter's two outlet ports. The third run became an open pill in the shared layout. The sheet now assigns a run to the splitter's inlet even when the available direction hints all point away from it. The two known heater inlets stay on its branches. On the shell side, the saved residue line passes through a standalone valve outside the DCS data bus. New test worlds put the Residue default on that visible end as well as on the final sink.

The console and linked display screen draw each external arrow from the signed flow on the stream's representative pipe over the last accepted interval. Zero and unavailable flow hide the arrow. The column's schematic internal pipes have no live arrows. The publication passes the signs separately from the schematic layout so flow reversals can use the existing positions, routes, and screen background.

The short gaps and stray dark strokes in the two screenshots match the opaque backgrounds of empty stream labels. The shared renderer now skips those backgrounds. Named labels and equipment outlines still draw through the same layers.

The new test-world save showed an idle split and later reported 166.23 kg/s from HX-0016, with 84.35 kg/s and 81.88 kg/s flowing to the heaters. Compilation and 59 focused non-solver checks passed across the sheet builder, stream readings, shared drawing code, and display screen cache. Live rendering on the rebuilt client has yet to be checked.

## Unnamed junction labels

The next screenshot shows a narrow dark mark directly above the splitter. Its color matches the label background. Automatic junctions have an empty equipment tag, which previously reached the same background painter through the equipment path. The shared label placement code now skips empty and whitespace-only text.

The software comparison used the same HX-0016 circuit from the latest saved topology in both runs. In each theme, exactly 18 pixels changed, all in the two-pixel-wide background above the splitter. The focused drawing fixture includes an unnamed junction, unnamed streams, and named equipment.

## Connection rules for built equipment

The DCS now uses the installed nozzle inventory where vessel and equipment options change which ports exist. Floating-roof tank bottom connections and overflow have separate anchors. Drum side nozzles keep their individual positions, and connected blanketing and relief lines have their own anchors. Both cooling towers reuse their existing symbols with the actual hot-water inlet and cold-water outlet.

Heater fuel, still condenser water and vapour, and gas turbine recovery lines use their physical nozzle contacts. The DCS hides a burner's virtual sink because it is internal to the unit. Inline pump tiles use the pump symbol, and inline filters and ejectors use the terminals of their compiled passages. For an ejector the suction, motive and discharge remain distinct.

The latest generated plant served as one physical cross-check. Recompiling its saved geometry recovered all 113 pipe IDs and all 21 assembly slots were OK. The fuel feeds to all three installed heaters existed in the save. The shared fixtures cover built equipment options beyond that save and check the DCS anchors separately.

The equipment renders also exposed overlapping automatic boundary labels above and below adjacent nozzles. The DCS spaces these labels into separate rows. Explicit stream positions still apply.

The audit found a separate physical-topology issue. A desalter could accept a relief fitting, but the cut desalter only compiled its four process nozzles.

Compilation and 54 focused non-solver checks passed. Software renders verified the tank, both towers, the cabin heater, and both still condenser options in both themes. The in-game display screen has yet to be checked with this build.

## Desalter relief connection

A fitted and piped desalter PSV now compiles as a separate closed relief branch using its existing nozzle and pressure-valve setting. The DCS and its linked display anchor that branch at the desalter's PSV port. The prescribed vessel pressure stays below the threshold and the relief branch gives no fluid. The four process nozzle identities and saved material accounts are unchanged. A saved checkpoint with an already piped PSV queues a rebuild only for the affected desalter.

Focused fixtures check the physical pipe and receiver, valve setting, oil circuit independence, removal, checkpoint rebuild, and the DCS path to a flare. Compilation and 38 focused checks passed. The PSV connection was verified with the topology and DCS fixtures.

## Opacity of equipment symbols on the display screen

The later exchanger, column and heater screenshots show panel backing through partially covered sprite pixels. GUI sprite blending wrote fragment opacity over the framebuffer opacity. The screen then sampled that target as a translucent texture, so the backing showed through. Sprite compositing now preserves the opacity under each mark. This addresses the strokes inside the equipment symbols in addition to the previous blank-label fixes.

The rebuilt Minecraft client displayed the linked screen in a disposable copy of the latest test world. A close straight-on capture showed the HX-0016 baffles, column trays, and both heater symbols. The sampled symbol interiors contained none of the wall backing's RGB value. The copied world was saved and the verification client closed.

## DCS pipe drag indicator

The drag indicator passed flowsheet coordinates to a drawing method that takes canvas pixels. It now uses the same drawing method as the pipe route, so both receive the current pan and zoom. The focused drawing test checks both segment orientations with nonzero pan and fractional zoom above and below 1. All 13 tests in `DrawCallTest` passed. The software render shows a vertical and horizontal drag in the light and dark themes.
