# Piping Multitool

The former laying item is named Piping Multitool. Hold it and Shift-right-click in the air to open settings. Choose a mode and save. The tool stores its bore and both colors when switching modes.

| Mode | Interaction |
|---|---|
| Pipe, Data cable, Power | Select the two endpoints to lay a line. |
| Pipe Resize | Right-click a pipe to resize that section. Shift-right-click a pipe to resize its run. |
| Paint | Right-click a pipe or rack lane to paint it. Shift-right-click to paint its run. Right-click any shell block to paint the whole assembled machine. |

Primary paint controls the pipe or equipment body. Secondary paint controls flanges or structural steel. Bare steel removes pipe paint and restores the default finish of the corresponding equipment channel.

Run painting uses the resize traversal and its 4,096-pipe limit. Painting a run or machine requires all affected cells to be loaded and editable. Repainting writes the existing paint facts and refreshes the loaded drawing copies. A machine keeps its registered identity, shape, name and attached bypass parts.

The unified item retains the existing `icheme:pipe_laying_tool` registry ID. The standalone sizing item and the old tool mode flags are removed. `icheme:pipe_laying_mode` stores the selection by name and defaults to Pipe when absent. The menu opening data and settings packet carry the mode under `icheme-35`.

## Verification

Compilation and 67 tests across six selected settings, layout, format and codec classes passed. The software previews covered both themes at 320 × 240 and 464 × 254. The full Paint page fits at both sizes.

Five headless GameTests passed. The new fixture used the same item for single-pipe paint, run paint, whole-shell paint, bare and default finishes, and a queued bore change. The existing line-clearance batch checked structural placement for fluid pipe, data cable and power.

## Column pipes, nozzles and connector boxes

Paint mode accepts a physical pipe owned by a running column when its loaded copy and registration agree and the player may edit it. Paint writes the existing line paint fact and preserves the process registration.

Each equipment nozzle derives its finish from the line that actually joins it. The neck follows the primary paint, and the flange follows the secondary paint. Bare or disconnected nozzle flanges use their steel finish. Connector cases, connector doors and instrument junction covers use their dedicated textures without equipment paint.

Three headless GameTests passed. They cover ordinary paint, a pipe owned by a zero-feed column, and the finish published to the client after pipe placement, repainting and removal. Another 115 focused paint, texture, layout, wiring, geometry and reflection checks passed. The offline comparison uses production meshes and game textures for a column, an exchanger and both connector box styles.

## Equipment flange finishes

The shell-and-tube exchanger's end cover keeps the body paint inside the shell diameter, with steel on the outer bolt ring. Its other body rings use steel too, and the nozzle flanges use the same default and connected-pipe paint channels as other equipment nozzles. The desalter heater flange, gearbox and turbine split flanges, and pump flange pairs also use fixed finishes. The pump flange pairs retain their gasket and fastener details.

Thirty-two focused paint, reflection and equipment layout checks passed. The offline exchanger comparison matched all checked surface areas and bounds and showed the bare flange against a steel elbow. An independently painted connection retained its own neck and flange colors. The steel texture's shorter repeat increased the exported exchanger mesh from 2,999 to 3,072 polygons through tiling.

The revised cover matches the original face area and bolt and nozzle geometry. The painted close-up shows the continuous steel outer ring. The equipment layout gate passed, and the four reference models show the revision at small, standard, crossflow and large paired sizes.

## Shared test-world equipment paint

New column test worlds use one scheme for the refinery and the control-yard demonstrations. Equipment bodies use pale silver-gray `#E4E4DA` and the painted structure channel uses neutral gray `#889091`. The existing paint channels distinguish the shell and painted cladding from the supports and skirts. Flanges, fasteners, and other fixed finishes use their own materials. Existing equipment keeps the paint recorded at placement.

The software comparison reads the palette from the compiled generator and draws the current column, fired heater, exchanger and pump meshes with the game's sprites. `ControlExamplesTest` passed all seven checks.

## In-game metal finish comparison

Compared the generated paint, brushed aluminum and satin steel in a fresh IChemE column test world in Minecraft 1.21.1. The native IChemE reflection pass supplied the lighting response. All three finishes used the same equipment, two camera positions and fixed daylight. The preview packs reloaded separately, and both were disabled before saving the test world.

The brushed preview used the existing bare aluminum texture on jacketing and tightened the reflection highlight. It gave the column a clearer silver highlight and a darker flank. Its temporary shader also adjusted bare steel and copper because they share the native highlight parameters for cladding. Satin steel retained the painted texture and gave a broader highlight to painted surfaces and exposed metal. It remained closer to glossy paint. The proposed finish is brushed aluminum on jacketing, alongside the existing light paint on casings.

## Generated refinery pipe color

New refinery and control-yard fluid pipes use the same aluminum-gray `#CED1CF` body finish and bare-steel flange finish. The generator records the paint on each pipe after placement binds its registration, then updates the pipe and its connected nozzles through the ordinary paint path. The color uses the existing satin-painted pipe texture.

The single `refinery-pipe-paint` headless fixture covers the saved paint, the pipe's client update and the connected nozzle's published body and flange colors. The software render compares the finishes on the same elbow and flanges using the game's geometry and sprites.

## Native metal reflections

The native pass distinguishes aluminum jacketing from exposed steel, satin paint, copper, painted cast surfaces and galvanized grating. The material controls the width of a neutral sky, horizon and ground reflection plus the width and strength of the celestial highlight. Both contributions use the same bounded blend over the original surface. Skylight, contact shade, weather, distance and fog continue to scale the reflection. The existing indexed region buffer carries blur in its green color byte. The vertex format, draw batches, paint and LabPBR texture assignments stay as before.

Captured three paired views in a freshly generated `IChemE Metal Reflection Check` world at fixed daylight, with the old and updated shaders loaded in the same 1920 × 1080 native client. The update gives the jacket a broader silver band and brings out the shape of the steel hardware, with a subtle difference from across the yard. Scratch captures and the matching camera commands are in `tmp/metal-reflection-live/`. The old-shader pack restores the two changed material tuples to the values in `fc0d956dd`.

The RTX 4070 Ti timing used 5 s warm-up and 12 s sample windows for each shader and camera, with v-sync off. OpenGL timestamps bracketed the render stage containing the reflection draw, including the stage's other handlers.

| Camera | Previous GPU stage p50 / p95 (ms) | Updated GPU stage p50 / p95 (ms) | Previous / updated whole-frame GPU p95 (ms) |
| --- | ---: | ---: | ---: |
| Refinery overview | 0.0983 / 0.1075 | 0.0891 / 0.0983 | 0.88 / 0.89 |
| Column and pipe elbow | 0.0932 / 0.0983 | 0.0881 / 0.0952 | 0.87 / 0.86 |

The in-game shader compiled and the final software render and reflection law tests passed. The texture, vertex packing and pipeline source checks also passed. The wider checks reported an existing `wall_text` registry expectation mismatch and 12 equipment geometry-count mismatches. This task preserves the shader inventory, equipment geometry, and finish classification read by those assertions.

## Cached pipe rack probe trial

A six-block straight pipe rack beside the column carried one laid pale-gray line with bare-steel end flanges. It was built in the `IChemE Metal Reflection Check` scratch save, with rack cells x=15 through 20 at y=−58, z=−4, and reservoirs at x=13 and 23. Six 90° in-game captures from (18.5, −56.18, −3.5) were baked into one 384 × 128 reflection atlas. The native pass samples one of three blurred levels inside a seven-block radius. The experiment held the pipe and flange finishes and used an 85% probe blend at the center.

The exposed flange shifts slightly between lighter and darker facets in the matched close-up. The probe makes little difference to the satin-painted pipe. Across the two rack views, the effect is difficult to distinguish at normal viewing distance. The photos, atlas and detailed timing output are in `tmp/pipe-rack-probe/`. The texture is captured once and stays fixed to that scene and daylight.

The paired check used one native Minecraft 1.21.1 client, 1920 × 1080, RTX 4070 Ti, fixed lighting, V-sync off, and two 12 s windows per camera with 5 s warm-up each. Both settings used the same shader and camera. The measured GPU stage contains the reflection pass and the other handlers at that stage.

| View | Reflection stage GPU median, off → on (ms) | Reflection stage GPU p95, off → on (ms) | Whole-frame GPU p95, off → on (ms) |
| --- | ---: | ---: | ---: |
| West side | 0.0420 → 0.0440 | 0.0829 → 0.0840 | 1.68 → 1.58 |
| East side | 0.0737 → 0.0737 | 0.0870 → 0.0799 | 2.86 → 2.88 |

The baker's orientation, octahedral mapping and constant-radiance self-checks passed. The client compiled and rendered the experimental shader, then saved the rack world. The shader and attachment are retained as a [dev-client tool](../../tools/pipe-rack-reflection-probe/README.md). The comparison measures sampling a baked probe. A runtime capture system would need its own capture-frame measurement.

## Lighter supporting steelwork

Newly generated refinery and control-yard equipment uses `#A6ADAE` for the structure paint channel, up from `#889091`. The same generated palette supplies the supports and skirts across the plant. Placed equipment keeps its saved paint.

The pipe rack model gives its beams, braces, legs and steel foot plates a dedicated `rack_steelwork` sprite. Rack models in the world and inventory share the override. The same texture generator gives the steel its original grain and raises the unlit frame's mean RGB from 104/110/117 to 145/151/156.

The focused texture and control-yard tests passed. The before-and-after software preview uses freshly exported column, fired heater, and pipe rack meshes with the actual model textures.

The construction default now uses the same `#A6ADAE` for skirts, saddles and steelwork. Fresh constructor drafts and the Paint page's Default button read the common config. Placed equipment and saved drafts use their stored paint, and remembered account palettes still apply. The worktree's local common config was updated from its previous stock color. All 24 selected paint, preference and constructor codec checks passed.

## Body paint on casing flanges

The exchanger's front cover ring and the other two casing rings use the shell's body paint. The same finish applies to the kettle cover and shell joint, desalter bushing flange, cyclone casing joint, still ring, and fixed-bed gasifier casing joint. Casing joints on pumps, compressors, gearboxes, turbines, and other rotating equipment use their adjacent casing materials. The body-flange material keeps the original flange tiling and uses the shell sprites in both rendering paths.

Nozzle flanges and pipe connections retain their independent finishes. Separate bolts and gaskets keep their materials. Existing equipment draws the new casing finish from its saved body paint. The equipment layout gate passed without reference changes.

Fresh software captures compare the generated silver-gray and custom-blue exchanger finishes at normal and low detail. The kettle, desalter, and gearbox were also rendered in custom blue. The focused paint, reflection, pipeline connection, and layout checks passed.

## Connected equipment pipework and heater elbows

An exposed run with one defined source port uses that port's pipe finish. Each twin-cell cabin heater radiant header follows its own connection. The compressor suction and discharge headers, stirred reactor jacket and head branches, batch still condenser water lines, and the adsorber feed header and individual port tails use the same rule. Flanges at actual pipe connections keep the connected line's flange finish. Internal tubing, insulation and fittings shared by multiple ports keep their authored materials.

Cells carrying these runs use the same nozzle finish update and reflection path as the nozzle itself. The pipe surface uses the laid line's satin paint or bare mill steel, including the world-position tone. Repaint and connection changes notify the affected shell cells. Bore codes, port placement, and saved paint records keep their existing meanings.

The two front radiant headers and rear insulated crossover on the twin-cell cabin heater use quarter-circle elbows with matching end rings. The previous overlapping spheres left a jagged visible seam and a bulge at the corner.

The pipeline reflection and mill chunk model tests passed. The new regression verifies independent heater header finishes and no duplicate polygons at all three render detail levels. The equipment layout golden and fine detail gates passed without changes to the reference data. The close-up uses freshly exported heater geometry and the packaged satin sprite. This check was offline.

The heater headers now contribute their straight cylinders and curved elbows to the normal 1/8-block collision and selection shapes. Their shell cells and port positions are preserved. The radiant nozzle starts inside its fixed header and tapers to the connected line's diameter. This closes the exposed triangular opening shown on wide connections. The two heater regressions, eight port marking checks, and six layout golden checks passed. See the [equipment pipe joint review](EQUIPMENT_PIPE_JOINTS_REVIEW.md) for the other equipment.


## Brightness steps on straight pipe runs

The screenshot matches the 0.70 m bore line at x = −8, y = −55 beside the smaller instrument line. The straight pipe uses the generated aluminum-gray finish. The saved cells around it have full skylight, and the adjacent cable is clear of the large pipe. The regular light and dark rectangles follow the half-block mesh boundaries. Both half-pipes used their own outward-facing texture frame, which mirrored the texture and put tile breaks and normal samples in different places along their shared edge.

The straight body now uses a single orientation for the facets and a texture phase anchored to the block. A spool splits the body into two strips that keep that orientation and phase. Reducers, necks, flange plates, gaskets and bolts still use their respective fitting meshes.

Compiled the changed mesh classes and rendered the line, elbow and nearby smaller pipe offline at the reported bore and paint. A mesh check covered 522 combinations of bore, axis and detail. For each combination, the straight and flanged cells agreed on rim positions, normals and wrapping texture coordinates. The spool neck, flange and bolt polygons matched their previous geometry and texture. The live client held the test-world session lock during the check. The offline renders cover the base mesh and packaged texture, with the live reflection pass unverified.
