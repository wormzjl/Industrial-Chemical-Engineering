# Equipment visual refinements: review

Batch `2026-12-01-equipment-visual-refinements`, branch `claude/equipment-visual-refinements-c123e6`. The owner's list of 2026-12-01, item by item. Each item: what should be seen, what the code did, the change. "Read" means taken from the code, "measured" from a run; nothing here was seen in a game client.

## Summary

| # | Owner's item | State |
|---|---|---|
| 1 | Weird shadow on the desalter where a block stands above it | Built: facets lit from the cells they face (read, unit test) |
| 2 | Turn off the instrument visuals on pipes ("they are everywhere") | Built: a pipe shows a sensor's ghost only on the tap a click would take |
| 3 | The small exchanger's flanges need bolts | Built: body flanges at least as wide as their nuts (exchanger and kettle) |
| 4 | The desalter has no visible power socket | Built: an FE gland on each transformer's LV terminal box, one port each |
| 5 | The desalter's transformer looks too bare | Built: bushing housing, skid, cover and lugs, two radiator banks, conservator, relay pipe, breather |
| 6 | Safety signs where they belong, suggested first with drawings | Options S-A, S-B, S-C redrawn on real placement and reach (owner's note); owner to pick |
| 8 | The desalter's head seam glitches when aimed at | Built: the outline's rims drawn outside the shell (read, test added) |
| 9 | Drums and columns: outline across the head | Built: vessels on the units' outline framework (`RoundOutline`; read, tests added) |
| 10 | The automated shutoff valve needs a better model, real references first | Built: the real package (bracket, rack-and-pinion or scotch yoke, switch box, NAMUR solenoid); rendered at 50, 150 and 450 mm |
| 12 | The in-line filter should look like the owner's photos (Y-strainers, then a basket strainer), may exceed a block | Built: the photographed basket strainer (tall pot, flared nozzles into its head, bolted domed cover), bolted to spools, blue epoxy |
| 11 | The valve's texture "looks too cheap" | Built: 12 own sprites (coat, grooves, nameplates, cast caps, die-cast switch box, position indicator, solenoid); rendered with the game's sprites |
| 7 | Data and FE sockets made the same everywhere, suggested first with drawings | Options K-A, K-B, K-C drawn (K-A recommended: every gland in reach); owner to pick |

Tests: none run yet. The owner's dev client was running the whole session (AGENTS.md: no test suite then). Main and test sources compile (`compileTestJava`). The drawings tool compiled and rendered every changed kind.

## 1. The band under a block (read)

Expected: sky light on a vessel's side comes from the open half-space it faces. A 1 m block on a 3.5 m vessel hides almost none of that sky; the side under it should look like the rest of the side.

What the code did: the desalter's chunk quads are flat-lit per cell, and a cell's light is the game's light value at that cell. Shell cells pass sky light (`EquipmentShellBlock.propagatesSkylightDown`), so the column under an opaque block takes sky light 14 (15 less one, from the sides) all the way down. Every facet in that column, including the shell's side as it curves down through the column, was drawn at 14: in the vanilla lightmap about 18 % darker, a band one block wide. The lying drums' skin had the same rule, softened by its trilinear blend (`DrumSurfaceLight.sample` keeps "the core of a real shadow").

Change (`DrumSurfaceLight.facing`, `EquipmentShellModel.getModelData`, `lightFacing`): a facet takes the light of the face neighbours on its normal's side, each weighted by the normal's component squared, and never less than its cell's own. A side facet in the column faces the open column beside it (15); a facet facing the block keeps 14; an opaque neighbour adds nothing, so a facet facing the ground keeps its cell's light. The renderer merges the baked light with the flat light by the brighter of the two in each channel, so nothing gets darker than before. A cell whose six face neighbours are none brighter than itself keeps the cached quads (exact: then the rule gives the cell's light), so only cells beside a light step copy their quads. A lying drum's skin takes the brighter of its trilinear sample and this rule.

Not covered: the region renderer's bodies (cooling towers, every body at low detail) are lit once per structure and show no band; unchanged.

## 2. Sensor ghosts on pipes

While a sensor item is held, `InstrumentRenderer` drew a ghost transmitter and an outline on every tap of every pipe within 8 m: four a pipe block. The gauge ghosts had already left pipes out. Now a pipe shows the ghost only on the tap a click would install on, on the pipe the player aims at (`InstrumentHosts.pipeSensor`, the choice `InstrumentService.requestSensor` makes: the pipe the pick hits, the tap facing the player). Equipment keeps its ghosts within 8 m. Installed instruments are drawn as before.

## 3. Bolts on the small exchanger's flanges

`Mesh.bolts` draws no nut on a flange whose land is narrower than a nut. The exchanger's body flanges reach 0.1 r past the shell (the floating head's 0.08 r): 25 mm on a 0.5 m shell against a 46 mm nut (1-1/8" studs), 50 mm on a 1 m shell against 61 mm. Shells under about 1.25 m had no bolts on any body flange, under about 1.5 m none on the floating head; the kettle's channel the same.

Change: `Mesh.boltLand(od)`, a nut across its flats and 10 mm either side (66 mm at 0.5 m, 81 mm from 1 m up). Each body flange reaches max(0.1 r, land) past the shell (0.08 r for the floating head; 0.1 r and 0.12 r on the kettle's channel). Shells of 2.25 m and more are unchanged; at 2 m only the floating head grows, by 1 mm. The exchanger's axis cell (`ProcessUnit.centre`) is the same at every size from 0.5 to 2.5 m (checked by hand per 0.25 m step). The kettle's channel solid follows its flange.

Polygons: the 0.5 m exchanger gains 40 flush relief nuts (one face each, `BOLT_FACE`: the drawings show them as plain discs, the game as nuts in the sprite); the 1 m exchanger 60 solid nuts (480 faces), the nut form the 1.5 m shells already had.

## 4. The desalter's FE socket

The desalter had FE terminal cells (`u.terminal`, `moreTerminals`, one a transformer) but its services plan had no FE socket: `SocketGeometry.power` was null, so `PowerPorts.create` made no port and no gland was drawn. FE reached the store only through an FE block placed against a terminal cell.

Change: each transformer's LV terminal box is drawn by the services plan as a service case (`ProcessUnit.terminalBoxes`, `EquipmentServices.build`), with the FE gland on its west face. The plan holds every FE socket (`Plan.powers`); `SocketGeometry.power(shape, cell)` gives a terminal cell the socket of its own box, so a 20+ m desalter has two FE ports, one per transformer, both on the one store. The terminal points did not move, so the terminal cells, and an FE block a player placed against one, are unchanged. `DataControlRenderer` draws any of the plan's FE sockets without a junction box; the drawings tool draws them all.

## 5. The transformer

References (desalter specifications and vendor parts lists): the transformer and its current-limiting reactor share one oil-filled tank ("transactor"), mounted on the vessel over the high-voltage entrance bushing, usually of conservator type, radiator cooled; parts lists name the entrance bushing, the copper cable and the transformer's oil level gauge.

Drawn now (`DesalterDesign.transformer`, at the rating's scale k): the bushing housing as a flanged nozzle on the crown (bolts under its flange); a steel skid; the tank under a cover 30 mm proud along its sides, with four lifting lugs; six radiator panels on the east wall and three behind the terminal box on the west wall, each bank on a top and a bottom header fed by a stub; the conservator on two legs over the east half of the cover, its relay pipe and relay box, and a silica-gel breather (orange) under a pipe from its front cap. The oil gauge was left out (the owner's no-gauge rule on vessels). Every part stays inside the old box (1.5 k high over the bushing housing, 1.4 k along the vessel, 0.2 k west and 0.3 k east of the tank), so the transformer takes no new cell; the layout table has not been run yet (section "Not run").

## 8. The desalter's head seam when aimed at (read)

Owner, 2026-12-01, with a screenshot: "Desalter head connection with the body had some glitch when being pointed at": a broken dark band along the seam between the shell and the head.

Expected: the highlight (the whole structure's outline, `EquipmentClient.highlight`, black lines at 40 %) traces the seam as one clean ring.

What the code did: a unit's round body (`ProcessUnit.round`) outlined each rim as a 24-step circle inscribed in the body's radius. The shell is drawn with `ProcessUnit.sides(d)` facets (48 on the 3.5 m desalter) at another phase, so the ring's chord middles stood about 1 cm under the shell surface (r cos(pi/24) against r cos(pi/48)): hidden between its corners, visible near them, a jagged band. Every unit with a round body shared it (76 calls of `round`).

Change: the rim circumscribes the circle, 48 steps at r / cos(pi/48): every point of it on or outside any drawn polygon of radius r, its corners 0.21 % of r out (3.7 mm on the desalter). Silhouette lines were already on the true circle (on or outside the facets) and are unchanged. Only the highlight lines move; no mesh, cell or layout. Test: `ShapeRasterizerTest.aUnitsRoundRimNeverDipsUnderItsShell` (the old rim fails it); compiled, not run (dev client). Not seen in game.

## 9. Drums' and columns' outlines over their heads (read)

Owner, 2026-12-01, with a screenshot of a drum seen from below: "equipment like drum and column has weird outline like this, try use the same outline framework": a line across the head.

What the code did: a vessel's silhouette (`ShapeRasterizer` `Geometry.silhouette`) drew two meridians at the shell vertices nearest the tangent points, from the vessel's foot over the top head to its apex. Over a head the silhouette is not on that meridian, so seen from below or close the line cut across the dome; from inside the cross-section it drew only the rim nearer the eye, an inscribed n-gon on the surface.

Change: one framework, `RoundOutline`, for the units and the vessels: a round body's rims at its ends as fixed edges, circumscribing the circle (item 8), and its two silhouette lines between them at the exact tangent points; nothing over a head. A vessel registers its shell from tangent line to tangent line (at its outer radius, a column's cladding) and, with a skirt, the skirt from its base plate to the bottom tangent (silhouette only; the base ring stays as it was). `ProcessUnit.round` and `ProcessUnit.silhouette` call the same helper. Only highlight lines move. Tests: `outlineFollowsTheViewer` (now exact angles, lines from tangent to tangent), new `aDrumsOutlineRimsItsTangentLinesAndCrossesNoHead`; compiled, not run (dev client). Not seen in game.

## 10. The automated shutoff valve

Owner, 2026-12-01: "Automated shutoff valve needs a better model, check actual reference first".

The real package (vendor catalogues of automated on/off ball valves; the interface standards ISO 5211, valve top flange to actuator, and VDI/VDE 3845 "NAMUR", actuator to pilot valve and switch box): the ball valve without its lever; an open mounting bracket on the stem, the shaft coupling seen through it; a pneumatic quarter-turn actuator lying along the run, a rack-and-pinion body on small and medium valves (a square aluminium extrusion with chamfered corners and two bolted end caps), a scotch yoke on large shutdown valves (a central yoke housing, a spring cartridge on one side, an air cylinder on tie rods on the other); a limit switch box on the actuator's top shaft with a yellow and red position dome; a solenoid pilot valve flanged straight onto the NAMUR face of the actuator's side, its coil carrying the cable entry. A rack-and-pinion takes its air through the NAMUR face (no tube); a scotch yoke's air cylinder is fed by a tube.

What the code did: a plain octagonal cylinder with round end caps on a short stem block, a dome on top and the gland's box at one end: it read as a generic drum, not an actuator.

Change (`ValveGeometry.actuated`, one `Actuator` record sizes all from the line): bracket of two plates on two legs with the coupling inside; under a 0.3 m line a rack-and-pinion (chamfered square body, square end caps with four bolt heads as relief, `BOLT_FACE`, and the pinion stub on top), from 0.3 m the scotch yoke (housing, spring can 2.0 actuator radii long, air cylinder 1.3 radii on four tie rods, its air tube between cylinder and rods); the switch box with its dome on the top shaft; the solenoid block and coil on the side face, between the end caps on a rack-and-pinion, on the housing on a scotch yoke. The coil is never under 0.1 m square: the data gland (the game's port, 0.09 m across its hexagon) sits on its face (`actuatedSocket`). The compact gland's cable stub behind the gland is cut from 0.22 m to 0.06 m (`SocketGeometry`): on the 50 mm valve the old stub came out through the far side of the actuator; the control valve's positioner and the inline movers use the same compact gland and are unchanged to the eye (the stub was inside their cases). The drawing tool now draws the gland at every valve size (`EngineeringExport.actuatedValve`).

Polygons (the valve with its actuator, without the gland): 50 mm 492 to 551, 150 mm 598 to 647, 450 mm 656 to 795 (the tie rods and the spring can). No cell, layout or port moves: the valve stays one block and its socket point moves with the solenoid. Renders: `tmp/equipment-visuals/asv-before-after.png` (before, after front, after back, per size). Compiled and exported; tests not run (dev client). Not seen in game.

## 11. The automated shutoff valve's texture

Owner, 2026-12-01, on a crop of the item 10 render (the switch box on the actuator): "Improve the texture as well it looks too cheap right now".

What the game drew (read: `fluid_device.json`, `EquipmentShellModel.sprites`): the actuator took `equipment_actuator`, a 16 x 16 red noise tile a metre wide (blocky, no detail); the switch box `equipment_service_case`, a near-white 64 x 64 sprite that no paint tints on a fluid device; the dome `equipment_guard`, yellow with a grid of dark dots (it read as a screw head); the coil and the coupling had no entry in the fluid device model and fell back to the plain pipe sprite. The item 10 renders hid all of this: the drawing tool paints flat engineering colours.

The real package (vendor catalogues): a powder-coated actuator with sensor grooves along its extrusion and a riveted nameplate; die-cast end caps with socket-head screws and a travel-stop screw under a lock nut; a die-cast switch box, its lid inside a seam with captive screws, a nameplate and a blanking plug in a spare cable entry; a beacon indicator under a clear dome, yellow for open and red for closed, a pointer on its crown; an anodised aluminium solenoid block with a black moulded coil.

Change: twelve own sprites from one height field each (`tools/pbr-textures/actuator_textures.py`, standard library, baked relief; their LabPBR sets are written but not installed, a fluid device never takes the flat variant), as twelve new `Mesh.Material` values mapped in `fluid_device.json` (plus `shaft` to `shaft_steel`):

- `actuator_body` stretched once round the rack-and-pinion's eight faces (`Mesh.band`): signal-red coat with its orange peel, a sensor groove on each main face, the nameplate on the side away from the solenoid; `actuator_can` round a scotch yoke's cans with a 0.2 m plate; `actuator_coat` and `actuator_casting` tiled by the metre.
- `actuator_cap` on each cap's outer face (`Mesh.fitted`, new: a rectangle with its sprite stretched once, upright along a given axis, so it turns with the valve): four screws and the travel stop, which replace the four relief nut discs.
- `switch_box_lid`, `switch_box_side`, `switch_box_front` on the switch box's faces, upright along the stem.
- `position_dome` round the beacon and its cone, on a graphite base ring; `position_dome_top` on the crown (`Mesh.disc`), the pointer along the run; the cone's crown widened from 0.14 to 0.2 actuator radii so the pointer reads.
- `solenoid_body` tiled, `solenoid_coil` stretched over the coil's four sides.

Polygons: 50 mm 583 and 150 mm 647, both unchanged; 450 mm 827 to 831. No cell, port or layout moves. A new tool, `tools/equipment-drawings/textured.py`, renders exported geometry with the game's sprites at their own texture coordinates and NeoForge's normal shade, back faces culled; the drawing export now writes each polygon's texture coordinates and normals. Renders: `tmp/equipment-visuals/asv-textures-before-after.png` (before with the game's sprites, after front and back, per size). Compiled and exported; tests not run (another worktree's dev client is open). Not seen in game.

## 12. The in-line filter as a basket strainer

Owner, 2026-12-01, with a photo of four blue ductile-iron Y-strainers: "refine the in-line filter model so it looks more like this, it can exceed 1 block size"; on two Y-strainer renders: "no you are not following the curves", "nope try harder"; then, with a photo of a blue basket strainer on a horizontal line standing on a concrete block: "make it something like this"; then two crops of the photo's nozzles where they meet the pot; then "you have to understand how it flows inside first, then redo the design".

How it flows inside (section drawing `tmp/equipment-visuals/basket-flow-section.svg`): the inlet feeds a chamber at the top of the pot, over the basket; the basket hangs from a seat ring about 0.6 OD under the line's axis, open at its top; the flow drops into it, leaves through its perforated wall (the debris stays inside), runs down the annulus between basket and pot to the outer chamber under the seat, and the outlet takes it from there. So the outside follows: the inlet runs nearly level into the top chamber (the pot's head, a little wider) under a cover wide enough to lift the basket out; the outlet's passage must reach under the seat, so its nozzle dips about 1 OD as it goes in, an S, and its underside bellies low; the basket's length sets the pot's depth; the drain is at the bottom of the outer chamber.

What the code drew first (`LineGeometry.strainer`): a short grey barrel 1.24 OD across on the pipe through the block, a thin leg at 45 degrees with a small cover.

The photographed basket strainer, read off the photo in pipe diameters (OD): flange to flange about 3.1 OD, bolted to the pipes' flanges; a tall pot across the line, about 2.2 OD across, its top about 0.8 OD above the line's axis, its bottom about 4 OD below it, dished to a drain plug; a thick bolted cover on top with a raised middle; the nozzles flare from the flanges into the pot's head, their tops sweeping up to the cover's flange and their bottoms curving down into the pot, which is a little wider round the nozzles than below.

Change (`LineGeometry.strainer`, `castFlange`, `studs`; the Y-strainer's leg removed):

- Flange to flange 3.1 OD + 40 mm, the body's flanges bolted to short spools with slip-on flanges whose pipes run to the block faces' flanges (one hexagonal prism a stud carries both nuts); where the spools have no room (from about 250 mm) the body's flanges are the block-face joints, with their nuts.
- The nozzles (`sweptFlare`: trapezoids between rings, smooth shaded; each carried on inside the wall): the inlet from 1.1 OD at the flange to 1.8 OD into the head, its centre sinking 0.35 of the widening as the square of the way in, so its top runs nearly level and its underside is a fillet; the outlet from 1.1 OD to 1.5 OD into the body under the seat, its centre dipping 1 OD along a smooth step (level at the flange, level into the pot), the S of the passage.
- The pot: its head (the inlet chamber) 1.06 times its body, from the seat 0.6 OD under the axis to 0.95 OD above it; a shoulder down to the body, 2.2 OD across (less where a short body leaves no neck), the basket's chamber, to 3.6 OD below the axis (0.5 m + 2.2 OD at most), its dished bottom and drain plug.
- The cover: the pot's flange, a seam, the plate standing a little in, its domed middle with the vent plug (its sprite), its nuts standing on its face.
- Beside a vertical line the pot stands to the north (the leg's old rule). The pot and its cover may stand past the block; the concrete block of the photo is not drawn (the line's height above the ground is not known to the fitting).
- Three materials and sprites (`tools/pbr-textures/strainer_textures.py`): `strainer_body` blue epoxy tiled, `strainer_pot` round the pot's body with a small white label across the line, `strainer_cover` the vent plug on the dome's crown. `STRAINER_LEG` and its sprite are gone.

Polygons: 150 mm 273 to 1096 (50 and 450 mm in the same proportion): the bolts (the block faces' 128, the spool joints' studs 128, the cover's 96 on 150 mm), the flared nozzles and the pot. No cell, port or layout moves; the pot overhangs the block. Renders: `tmp/equipment-visuals/filter-before-after.png` (before; after front, back and side; 50, 150 and 450 mm) and `tmp/equipment-visuals/filter-photo-view.png` (150 mm from the photo's angle). Compiled and exported; tests not run. Not seen in game.

## 6 and 7. Options for the owner

The sheet: [options/signs-and-sockets.html](options/signs-and-sockets.html) (open it in a browser; no network).

Signs. The owner, on the first sheet: "Safety signs needs to be where the player can reach and interact, see where they are IRL first". Real placement (proportionate search, 2026-12-01): a sign is seen before the hazard is reached (OSHA 29 CFR 1910.145, ANSI Z535); it stands on or next to the hazard source where anyone approaching can read it (ANSI Z535.4); at eye level, wall signs 1.7 to 2.0 m to the base (BS 5499-4, a secondary source); a hazard out of reach is signed where people get to it (a fenced HV area on its gate; transformers and switchgear on their enclosure: an electrical code chapter, copy not verified). Every option now keeps each sign within block reach from the ground or a deck, mostly in the 1.5 to 2.0 m band, and a click on a sign opens a card naming the hazard with the last published value where the game has one (no forced update). S-A (recommended): a plate on the part that carries the hazard when it has a face in reach, else at its approach at grade (the desalter's W012 at its front saddle). S-B: one board over the service case. S-C: a post at the equipment's approach corner. Coverage, all options: W012 electricity, W017 hot surface, W018 automatic start-up, M003 ear protection, W021 and P003 on storage.

Sockets. Today's ten forms are drawn above three standards: K-A (recommended), one standard case (0.40 x 0.40 x 0.25 m, centre 1.2 m) on every kind with data on its left and FE on its right; K-B, an instrument junction box and an FE isolator side by side; K-C, one look and one height for the data case, the FE gland on the machine's own terminal box. K-C was first recommended (it moves no FE terminal) and was dropped on the reach rule: the desalter's FE gland on its transformer is 5.3 m up on the 3.5 m desalter and about 7 m on the 5 m one. So the transformer gland built in item 4 stands until the owner picks; under K-A or K-B it moves to the grade case with a drawn conduit up to the transformers.

### True scale (owner, 2026-12-01: "Are you drawing player at actual scale?", "and how about larger equipment?")

The first sheets drew the player at 1.8 m but 0.28 m wide (a player is 0.6 m), and the equipment was not to scale: the desalter 1.5 m across on 0.8 m saddles instead of 3.5 m on 1 m, so its transformer looked 3.2 m up instead of 4.9 to 6.4 m. The sheet now carries panels rendered from the game's own exported geometry (the batch's scratch script tmp/equipment-visuals/scale.py), with a 0.6 x 1.8 m player, eye 1.62 m and a 4.5 m reach circle. Measured on them:

- Desalter 3.5 m: the transformer's FE gland is 5.3 m up; from a player against the shell it is hidden by the shell (3.9 m away); in sight and reach only 0.3 m further out, 4.0 m away. Its data gland faces east at 1.3 m, the FE gland west: opposite sides.
- Desalter 5 m: the FE gland is 6.9 m up; from no place on the ground west of the shell is it both in sight and within 4.5 m. Under K-C it would be out of reach; this confirms K-A or K-B for the desalter.
- Larger equipment (cabin heater 8 x 16 m with decks at 3, 9 and 14 m; a 24 m floating-roof tank with its stair and 13 m roof platform; an induced-draft cooling tower with its 5.9 m fan deck): under S-A a plate at the foot of each stair or ladder and on each platform where a hazard is reached, 1.5 to 2.0 m above that deck. S-B and S-C sign at grade only.
- The column's ladder foot is on its west side and its data case on its east side: approach and service point on opposite sides (a K-A point to settle).

## Not run

Waiting for the dev client to close, then one run (classes from `node tools/merge-lane/affected.mjs select` after `testClasses`):

- `DrumSurfaceLightTest` (new test `aFacetInAShadedColumnTakesTheLightOfTheCellsItFaces`; the shared-vertex test checks the skin's continuity). K-A's run on this branch's base failed `normalDrumQuadsKeepPaintAndGeometryWithIdenticalLightAtSharedVertices` (sky 208 against 219 at a vertex two cells share): item 1 took the skin's facing boost from the baking cell alone. Fixed: `DrumSurfaceLight.skin` now samples each cell's facing light through the same trilinear blend, so a shared vertex reads the same cells from either side. Not run yet.
- `equipmentGates --tests EquipmentLayoutGoldenTest`: rows of `DESALTER`, `EXCHANGER` and `KETTLE` may move (expected: none for the desalter; the kettle's channel solid and the small exchangers' flanges can add a cell); any moved row is listed here with its old and new value.
- `ShapeRasterizerTest`, `ProcessUnitTest`, `EquipmentShapeCompatTest`, the services, socket and power-port tests the selection names.
- Item 10: the line geometry, valve and socket tests the selection names for `ValveGeometry` and `SocketGeometry`.
- Item 12: the line geometry tests the selection names for `LineGeometry` (the filter key), and `ReflectionClassTest` and `PaintTest` (three more materials).
- Item 11: `ReflectionClassTest` and `PaintTest` (twelve new materials, no finish class and no paint channel), and what the selection names for `Mesh`, `ValveGeometry` and `fluid_device.json`.
