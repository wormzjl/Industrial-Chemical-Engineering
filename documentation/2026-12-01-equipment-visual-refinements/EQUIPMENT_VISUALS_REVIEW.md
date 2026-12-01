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
| 12 | The in-line filter should look like the owner's photos (Y-strainers, then a basket strainer), may exceed a block | Built from the flow inside and a Fable review: level necks, inlet fillet, outlet web, tall pot, bolted domed cover, cast arrow; large sizes, single joints and vertical lines open to the owner (F3, F6, F13) |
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

How it flows inside (section drawing `tmp/equipment-visuals/basket-flow-section.svg`; checked by the owner-asked Fable review against the Eaton Model 72 section, read): the inlet feeds a chamber at the top of the pot, over the basket, whose rim sits on a seat about the line's axis; the flow drops into the basket, leaves through its screen (the debris stays inside) into the annulus and the outer chamber round and under it, and rises to the outlet through a pocket of the body under the outlet's neck. So the outside follows: both necks level and coaxial with the line; under the inlet a fillet into the pot; under the outlet the rising passage's web, deep and as narrow as the neck; a tall pot under a cover wide enough to lift the basket out; the drain at the bottom.

What the code drew first (`LineGeometry.strainer`): a short grey barrel 1.24 OD across on the pipe through the block, a thin leg at 45 degrees with a small cover.

Change (`LineGeometry.strainer`, `webbedNeck`, `castFlange`, `studs`; the Y-strainer's leg and the swept nozzles removed):

- Face to face 2.5 OD + 115 mm (a fit to the Eaton Model 72 table: 268 mm at 2", 499 mm at 6", read). One bolted joint a side (owner, 2026-12-01, on F6: "Yes, one joint"): to 0.25 m (`strainerSpools`) the body's flanges bolt to short spools with slip-on flanges, whose pipes weld to the line at the block faces: the filter is then no boundary fitting (`FluidDeviceBlock.hasBoundaryFitting`, as the small in-line movers), its neighbours draw no flange at the shared face, and `lineNozzles` ends an unflanged connected arm plain. One hexagonal prism a stud carries both nuts, the studs at the flanges' corners so none shows through the rim. From about 0.27 m the body's flanges are the block-face joints, with their nuts. A neighbour of another size keeps the spools, whose arms take its size; there the block faces still flange.
- The necks (`webbedNeck`): 1.1 OD across, level and round above the axis; under it a half ellipse as wide as the neck whose depth grows along a quarter ellipse from the neck's radius at the flange to 1.05 OD under the axis at the pot (inlet: the fillet) or 1.85 OD (outlet: the web), meeting the wall upright and carried on inside it. Upper facets planar quads, lower ones triangles, smooth shaded; each facet's texture coordinates start at its own least values so that no tile edge cuts it (a cut left 40 sliver triangles, which `aViewerOutsideTheBlockSeesOnlyOuterFaces` caught as back faces).
- The pot: its head (the inlet chamber) 1.06 times its body, from 0.6 OD under the axis to 0.95 OD above it (or the flange's rim + 15 mm); a shoulder to the body, 2.2 OD across (less where a short body leaves no room), to 3.6 OD under the axis (0.5 m + 2.2 OD at most), chamfered to a drain plug.
- The cover: the pot's flange with a closed ledge round the plate, a gasket line, the plate, its domed middle with the vent plug (`strainer_cover`), eight nuts on a circle (`Mesh.bolts`).
- Flanges at the line's facet count; necks and pot in multiples of four facets; studs and spool detail left out at LOW detail.
- From about 0.35 m (`teeStrainer`: where the full pot no longer fits between flanges at the block faces) the filter is a fabricated tee strainer (owner, 2026-12-01, on F3: "Tee strainer"; `teeBody`): the run as the line's pipe between the body flanges; an equal branch standing up to its flange 1.2 OD over the axis, under a bolted blind flange (studs, a lifting eye, a vent plug), the cover the basket comes out through; a drain under the run; beside a horizontal line a davit behind the line, its post at the cover's rim on two brackets and its arm bent over the eye (proportions from memory of fabricated tee strainers' drawings: the makers' sheets were not readable). The branch meets the run along the saddle of two equal cylinders (seen from the side, the V of two straight lines), its foot inside the run, whose facets touch the line's circle. Beside a vertical line the branch stands to the north, without a davit. Where spools leave a short body below 0.35 m (a neighbour of another size) the basket's neck narrows with its pot.
- Beside a vertical line the pot stands to the north. The pot and its cover may stand past the block.
- Sprites (`tools/pbr-textures/strainer_textures.py`): sand-cast grain of one and two texels under the blue epoxy on all three; on the pot, a raised cast arrow pointing downstream and a cast size boss on each side across the line (u = 0.25 and 0.75), the coat darker under the shoulder and towards the bottom; the paper label is gone (it scaled with the pot).

Polygons (exported): 50 mm 209 to 573, 150 mm 273 to 659, 300 mm (the largest basket) 693; tee strainers 450 mm 467 to 549, 0.9 m 739. No cell, port or layout moves; the pot overhangs the block. Renders: `tmp/equipment-visuals/filter-v6-sheet.png` (50 mm; 150 mm front, far side and side) , `tmp/equipment-visuals/filter-tee-sheet.png` (300 mm basket; 450 mm tee front, side and back; 0.9 m tee) and `tmp/equipment-visuals/filter-one-joint-sheet.png` (50 and 150 mm welded to the line; 300 mm with its body flanges at the faces). `LineGeometryTest` updated (pot under the axis, outlet web deeper than the inlet's, a 0.5 m filter a tee with its cover over the line, a 150 mm one welded to the line with no flange on the face plane, envelope from both size laws) and run alone: 21 of 21 pass. The neighbours' welded faces (`FluidDeviceBlockEntity.computeFaces`) are not run here: `affected.mjs` reaches 255 test classes and the GameTests with this change, left to the final lane. Not seen in game.

### The Fable review (owner: "use a fable subagent to review your model")

The review read the code and the renders against the Eaton Model 72 section and the owner's photo (the Eaton crops stay in `tmp/equipment-visuals/review-views/`, not copied here). Built from it: level coaxial necks with the inlet fillet and the outlet web (F1, F2), the closed cover ledge (F4), the short-size length law (F5), discs for annuli, one seam per joint, flanges at the line's facets (F8), LOW detail (F9), cover nuts as `Mesh.bolts` (F10), the cast sprites (F11), the bottom called a chamfer (F15), the stale "Y-strainer" texts (F16), the test (F7). Owner's choices (all decided 2026-12-01):

| Item | Finding (read and computed) | Options |
|---|---|---|
| F3 | A basket strainer is about 3 OD face to face, so one block holds it only to about 0.3 m. Above, the pot shrank against the line: pot/OD 2.2 to 0.34 m, 1.39 at 0.5 m, 0.49 at 0.95 m. | Decided (owner, 2026-12-01: "Tee strainer"): a fabricated tee strainer from about 0.35 m, built (above) |
| F6 | Two bolted joints per side (spool joint and block face, 21 cm apart at 150 mm); the photo has one. Spools, their studs and the face flanges are 436 polygons at 150 mm. | Decided (owner, 2026-12-01: "Yes, one joint"): in spool form the filter is no boundary fitting, its arms weld to the line; built (above), 150 mm 853 to 659 polygons |
| F13 | On a vertical line the pot lies horizontal to the north, the cover to the south. Basket strainers go in horizontal lines. | Decided (owner, 2026-12-01: "Keep it"): the pot (or the tee's branch) stands to the north beside a vertical line |
| F14 | The pot reaches 0.17 m into the block below at 150 mm. | Decided (owner, 2026-12-01: "Accept the overhang"): the pot keeps its 3.6 OD depth (0.5 m + 2.2 OD at most) |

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

## K-A as built

Package K of [SIGNS_AND_SOCKETS_PLAN.md](SIGNS_AND_SOCKETS_PLAN.md), branch `claude/ka-socket-case-a67292`. "Measured" means a test run or a probe on compiled classes; "read" means taken from the code. Nothing here was seen in a game client.

### What every case is now (read, renders)

- One standard case on every kind with a socket (`EquipmentServices`): body 0.40 x 0.40 x 0.25 m, centre 1.2 m above the frame's ground, never scaled. The lid stands 12 mm proud, inset 25 mm, with four `BOLT_FACE` screws (flush relief discs) and a tag plate (the converter's plate finish, `GAUGE_SCALE`). A 5 mm rain hood reaches 30 mm past the front and the sides, with a 40 mm front lip. The case hangs on two 41 mm channel brackets with legs to the support, or stands on a 60 mm post with a 0.2 m base plate.
- The data gland is on the case's left side and the FE gland on its right (seen facing the lid), both at mid-height. `Plan.power()` is the one FE socket. `Plan.powers`, `SocketGeometry.powers` and `SocketGeometry.power(shape, cell)` are removed.
- The place search (`EquipmentServices.place`, `Fit`) tries these places in order:
  1. the kind's anchor search at 1.2 m (`support`, `mountingPoint`, `ray`), standing up to 0.3 m off a curved carrier, then slid along it;
  2. on a lying vessel in a narrow frame, a saddle's web, the case facing along the vessel;
  3. its own post, at the nearest free place to a preferred point, inside the frame (10 mm margin).
- Every place keeps clear of the nozzles' necks and the ladders' clearances. Nothing of the equipment cuts into the case, its post or its plate. Nothing lies within 0.3 m in front of either gland. Nothing lies on a gland's cable lead, out through the structure's own cells to its first free cell (the walk `DataPorts.create` makes).
- FE terminal: for every powered kind, the cell inside the case behind its FE gland (`ShapeRasterizer`; the fired heaters' rule, now for every kind).
  - Removed from `ProcessUnit`: `terminal`, `moreTerminals` and `terminalBoxes`. Added: `feeds` (the bottoms of a desalter's LV boxes) and `serviceAnchor` (a place the design names). `terminalBox` stays, for drawing.
  - `PowerPorts.eligible`, `PowerTerminals` and `EquipmentShellBlockEntity` read the one terminal cell.
  - `PowerNetwork` is unchanged. A generator's port stays `POWER_OUTPUT` (`PowerPorts.create`, by kind). A motor's shaft-unit lookup (`PowerTerminals.terminal(ShaftUnit)`) keys on the structure's origin, so only the cell moved.
- Feeds leave the case's back (on the desalter, its top at the back). Each takes the first route behind, under or over the case that stays out of both glands' room.
- The instrument raceway enters the case's back, low on its data side. The plan asked for a top entry; the wiring's no-top-entry rule (`noInstrumentEntryIsOnATopFace`) forbids it.
- `InstrumentWiring` drops to a case that faces along the vessel at the case's back plane, or at the end of the shell where the case stands beyond it.
- Saves: no saved field changed (`FORMATS.md` unchanged). Saved data ports remount (`DataPorts.remount`). The mod is unreleased, so there is no old-world work.

### Per kind (measured on every gated shape and constructor size, 548 shapes; renders in `tmp/equipment-drawings/ka-4/`)

| Kind | Where the case went | What moved |
|---|---|---|
| Desalter | On the front saddle's east end. Where the 3-block frame leaves no room (2.5 and 3 m), on the saddle's web, facing along the vessel | Data and FE glands both on the case at 1.2 m. `DesalterDesign` draws the transformers' LV boxes (no gland). One conduit feeds them: from the case's top, up and round the shell 35 mm off it in the case's section, along the crown on the boxes' line, and up into each box (`DesalterDesign.feed`). The FE terminal moves from the transformer (4.9 to 6.4 m up) to the case's cell |
| Drums, columns, tanks, spheres | The same supports at 1.2 m (skirt, legs, shell). The 0.5 m lying drum: on its saddle's web | The case moves from 1.3 to 1.5 m down to 1.2 m, at standard size, stood off round skirts and shells |
| Exchangers, kettles | The saddle's end at 1.2 m. The 0.5 and 0.75 m sizes: on a saddle's web (the rear saddle with a tube-side bypass, whose risers drop at the channel end) | As for drums |
| Compressor, heaters (vertical, cabin) | The same support at 1.2 m | The FE terminal moves one cell (the cabin heater's z by one) |
| Steel stack, brick chimney, flare | On the foot's side at 1.2 m (before: a flush box at 0.5 m) | The flares of 0.1 to 0.4 m tip: frame 1 to 2 blocks wide; their inlet's pipe block moves at SOUTH and WEST (owner accepted) |
| Cooling towers | Induced draft: on the tower panel, facing -z, at 1.2 m. Natural draft: on the shell at 1.2 m | The induced-draft FE terminal moves from the basin's back corner at grade to the case |
| Pump, centrifugal compressor | On its own post beside the baseplate (data only). Where the baseplate's own deck stands in the case's height band at grade (the BB5 pumps of 0.25 and 0.6 m in the constructor sweep, deck tops 1.22 and 1.50 m), on its post on the deck, centre 1.2 m above the deck: 2.42 and 2.70 m above grade. A player standing on the ground reaches it (eye 1.62 m, block reach 4.5 m) | No pump pipe block moved (probe at every heading); no layout row moved |
| Motor, generator (all sizes) | On its own post on the machine's +x side, at the terminal box (`MotorDesign` names the place and holds it in the frame) | One case for both glands (before: a case on the LV terminal box, or two cases on a large machine). The FE feed runs from the case's back to the terminal box. A generator's LV terminal box is now drawn (before, the case drew it). The 0.75 kW frames grow from 1 x 1 x 2 to 2 x 2 x 2 blocks |
| Air cooler | On the front corner leg's inner face, the lid facing into the bay (before: two boxes at 0.5 m) | The FE terminal moves from the leg's foot to the case |
| Steam turbine, electric still, converters | On its own post beside the governor housing, the terminal box or the cabinet, fed from the case's back | The native housings keep no gland |

### Owner's rulings (2026-12-01, through the parent session)

- Small flares: grow the frame by one block on the case's side, on the condition that no nozzle pipe block moves relative to the placement origin. The inlet's pipe block does move at SOUTH and WEST; the owner accepted the moves ("Accept the moves", 2026-12-01), for the flares and for the motors' and generators' shafts. Built.
- Pumps whose baseplate deck crosses the case at grade: the case on the deck, 1.2 m above it (the deck is the ground the pump stands on). Built.
- The 0.75 kW motor and generator frames grow from 1 x 1 x 2 to 2 x 2 x 2: accepted ("Keep larger frames", 2026-12-01, also for the flares). So are the layout revision bumps.
- The instrument entry on the case's back face: accepted (X10, no top entry, takes priority over the plan).

### Small flares (tip 0.1 to 0.4 m)

`FlareStackDesign` holds the case in the frame on the foot's +x side: the frame grows from 1 to 2 blocks wide, and the case stands on the foot's side at 1.2 m. The gas inlet's pipe block then moves one block relative to the origin at SOUTH and WEST (the heading turn mirrors cells across the box). This broke the ruling's condition, so it went back to the owner, who accepted the moves ("Accept the moves", 2026-12-01). It is built.

A consequence: the two smallest gated flares (0.1 and 0.35 m tip) lose their plant nameplate. `Nameplate.of` centres its search on the box's middle, which the wider frame puts beside the 0.9 m plinth, not on it. `NameplateTest` lists them now. A search centred on the structure's body would bring the plate back; that is a follow-up outside K's files, since it can move other shapes' plates.

### Moved pipe and shaft blocks (owner: "Accept all moves", 2026-12-01)

Measured with a probe (`KaJoints`) at every heading, on every gated shape and constructor size, against the base commit 2a1686c84. Every nozzle's first pipe block and every shaft's free block was compared, relative to the placement origin: 168 moved, all at SOUTH or WEST, each by one block.

- Flare (FLARE_GAS pipe), tip 0.1 to 0.4 m: 14.
- Motor and generator shaft blocks: 154, at 77 sizes. These are the constructor sizes, listed below, whose frame grows on the case's side for the case's post beside the machine; that is most sizes, not only the gated 0.75 kW and 400 kW the earlier report named. The 10 and 20 MW machines' frames did not grow and their shafts did not move. A placed SOUTH- or WEST-facing machine of these sizes refreshes with its shaft one block over; its shaft line or coupling is laid again.
- No other kind moved a pipe or a shaft block.
- Owner's ruling on the full list: all 168 moves accepted ("Accept all moves", 2026-12-01, through the parent session), after the earlier "Accept the moves" that named only the 0.75 kW and 400 kW machines and the flares.

| Kind | Size | Heading | Block | Old cell | New cell |
|---|---|---|---|---|---|
| FLARE_STACK | tip 0.1 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.1 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.15 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.15 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.2 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.2 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.25 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.25 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.3 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.3 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.35 m | SOUTH | pipe FLARE_GAS | 0,1,2 | 1,1,2 |
| FLARE_STACK | tip 0.35 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| FLARE_STACK | tip 0.4 m | SOUTH | pipe FLARE_GAS | 0,1,3 | 1,1,3 |
| FLARE_STACK | tip 0.4 m | WEST | pipe FLARE_GAS | -1,1,0 | -1,1,1 |
| GENERATOR | 0.75 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 0.75 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 1.1 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 1.1 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 1.5 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 1.5 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 11.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 11.0 kW | WEST | shaft DRIVEN_INPUT | 3,0,0 | 3,0,1 |
| GENERATOR | 1400.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 1400.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 15.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 15.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 1600.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 1600.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 18.5 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 18.5 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 1800.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 1800.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 2.2 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 2.2 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 2000.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 2000.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 22.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 22.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 2240.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 2240.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 2500.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 2500.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 250000.0 kW | SOUTH | shaft DRIVEN_INPUT | 3,3,-1 | 4,3,-1 |
| GENERATOR | 250000.0 kW | WEST | shaft DRIVEN_INPUT | 10,3,3 | 10,3,4 |
| GENERATOR | 2800.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 2800.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 280000.0 kW | SOUTH | shaft DRIVEN_INPUT | 3,3,-1 | 4,3,-1 |
| GENERATOR | 280000.0 kW | WEST | shaft DRIVEN_INPUT | 10,3,3 | 10,3,4 |
| GENERATOR | 3.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 3.0 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 30.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 30.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 3150.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 3150.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 315000.0 kW | SOUTH | shaft DRIVEN_INPUT | 3,3,-1 | 4,3,-1 |
| GENERATOR | 315000.0 kW | WEST | shaft DRIVEN_INPUT | 10,3,3 | 10,3,4 |
| GENERATOR | 3550.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 3550.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 355000.0 kW | SOUTH | shaft DRIVEN_INPUT | 3,3,-1 | 4,3,-1 |
| GENERATOR | 355000.0 kW | WEST | shaft DRIVEN_INPUT | 11,3,3 | 11,3,4 |
| GENERATOR | 37.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 37.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 4.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 4.0 kW | WEST | shaft DRIVEN_INPUT | 2,0,0 | 2,0,1 |
| GENERATOR | 4000.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 4000.0 kW | WEST | shaft DRIVEN_INPUT | 4,1,1 | 4,1,2 |
| GENERATOR | 40000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 40000.0 kW | WEST | shaft DRIVEN_INPUT | 7,2,2 | 7,2,3 |
| GENERATOR | 400000.0 kW | SOUTH | shaft DRIVEN_INPUT | 3,3,-1 | 4,3,-1 |
| GENERATOR | 400000.0 kW | WEST | shaft DRIVEN_INPUT | 11,3,3 | 11,3,4 |
| GENERATOR | 45.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 45.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 4500.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 4500.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 45000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 45000.0 kW | WEST | shaft DRIVEN_INPUT | 7,2,2 | 7,2,3 |
| GENERATOR | 5.5 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 5.5 kW | WEST | shaft DRIVEN_INPUT | 3,0,0 | 3,0,1 |
| GENERATOR | 5000.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 5000.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 50000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 50000.0 kW | WEST | shaft DRIVEN_INPUT | 7,2,2 | 7,2,3 |
| GENERATOR | 55.0 kW | SOUTH | shaft DRIVEN_INPUT | 0,1,-1 | 1,1,-1 |
| GENERATOR | 55.0 kW | WEST | shaft DRIVEN_INPUT | 3,1,0 | 3,1,1 |
| GENERATOR | 5600.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 5600.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 56000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 56000.0 kW | WEST | shaft DRIVEN_INPUT | 7,2,2 | 7,2,3 |
| GENERATOR | 6300.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 6300.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 63000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 63000.0 kW | WEST | shaft DRIVEN_INPUT | 7,2,2 | 7,2,3 |
| GENERATOR | 7.5 kW | SOUTH | shaft DRIVEN_INPUT | 0,0,-1 | 1,0,-1 |
| GENERATOR | 7.5 kW | WEST | shaft DRIVEN_INPUT | 3,0,0 | 3,0,1 |
| GENERATOR | 7100.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 7100.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 71000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 71000.0 kW | WEST | shaft DRIVEN_INPUT | 8,2,2 | 8,2,3 |
| GENERATOR | 8000.0 kW | SOUTH | shaft DRIVEN_INPUT | 1,1,-1 | 2,1,-1 |
| GENERATOR | 8000.0 kW | WEST | shaft DRIVEN_INPUT | 5,1,1 | 5,1,2 |
| GENERATOR | 80000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 80000.0 kW | WEST | shaft DRIVEN_INPUT | 8,2,2 | 8,2,3 |
| GENERATOR | 90000.0 kW | SOUTH | shaft DRIVEN_INPUT | 2,2,-1 | 3,2,-1 |
| GENERATOR | 90000.0 kW | WEST | shaft DRIVEN_INPUT | 8,2,2 | 8,2,3 |
| MOTOR | 0.75 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 0.75 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 1.1 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 1.1 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 1.5 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 1.5 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 11.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 11.0 kW | WEST | shaft DRIVER_OUTPUT | 3,0,0 | 3,0,1 |
| MOTOR | 1400.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 1400.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 15.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 15.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 1600.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 1600.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 18.5 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 18.5 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 1800.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 1800.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 2.2 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 2.2 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 2000.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 2000.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 22.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 22.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 2240.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 2240.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 2500.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 2500.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 2800.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 2800.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 3.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 3.0 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 30.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 30.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 3150.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 3150.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 3550.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 3550.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 37.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 37.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 4.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 4.0 kW | WEST | shaft DRIVER_OUTPUT | 2,0,0 | 2,0,1 |
| MOTOR | 4000.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 4000.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 45.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 45.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 4500.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 4500.0 kW | WEST | shaft DRIVER_OUTPUT | 4,1,1 | 4,1,2 |
| MOTOR | 5.5 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 5.5 kW | WEST | shaft DRIVER_OUTPUT | 3,0,0 | 3,0,1 |
| MOTOR | 5000.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 5000.0 kW | WEST | shaft DRIVER_OUTPUT | 5,1,1 | 5,1,2 |
| MOTOR | 55.0 kW | SOUTH | shaft DRIVER_OUTPUT | 0,1,-1 | 1,1,-1 |
| MOTOR | 55.0 kW | WEST | shaft DRIVER_OUTPUT | 3,1,0 | 3,1,1 |
| MOTOR | 5600.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 5600.0 kW | WEST | shaft DRIVER_OUTPUT | 5,1,1 | 5,1,2 |
| MOTOR | 6300.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 6300.0 kW | WEST | shaft DRIVER_OUTPUT | 5,1,1 | 5,1,2 |
| MOTOR | 7.5 kW | SOUTH | shaft DRIVER_OUTPUT | 0,0,-1 | 1,0,-1 |
| MOTOR | 7.5 kW | WEST | shaft DRIVER_OUTPUT | 3,0,0 | 3,0,1 |
| MOTOR | 7100.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 7100.0 kW | WEST | shaft DRIVER_OUTPUT | 5,1,1 | 5,1,2 |
| MOTOR | 8000.0 kW | SOUTH | shaft DRIVER_OUTPUT | 1,1,-1 | 2,1,-1 |
| MOTOR | 8000.0 kW | WEST | shaft DRIVER_OUTPUT | 5,1,1 | 5,1,2 |

### Tests (measured, with no dev client running; classes from `node tools/merge-lane/affected.mjs select --since 2a1686c84`)

- Run with `--max-workers 4`: `equipmentGates` (38 classes, 357 tests), `test` (394 classes, 2509 tests) and `holdGates` (5 classes), without `LanguageFilesTest` and `UnitTextTest` (translation rule). `holdGates` passed.
- New gate, `EquipmentServicesTest.everySocketSitsOnOneStandardCaseClearInFront`. It checks one standard case, centre 1.2 m (± 0.02) over its ground (a pump's deck where it stands on one), data gland left, FE gland right, nothing cutting into the case, and nothing within 0.3 m in front of either gland or on its lead. It passes on all 548 shapes.
- Changed tests:
  - removed: the air cooler's, the flare's and the chimneys' bottom-block socket tests (the gate covers them);
  - the still's test keeps "only the electric still has sockets" and now calls the gate;
  - `aFanUnitsTerminalIsAnOutsideCellAtTheCaseClearOfItsNozzles`: the terminal at the case's height;
  - `largeMotorPortsShareTheStandardCase`;
  - `DesalterFieldWorldTest.theTerminalCellIsAPortOfTheOneStore`: one terminal, the cell behind the FE gland.
- Moved references in `pipe-reflections.csv`, column "reflective body polygons without pipework" (the cases and feeds add them). The pipework columns are unchanged.

  | Kind | Normal | Low |
  |---|---|---|
  | Compressor | 4581 to 4593 | 4241 to 4253 |
  | Pump | 6363 to 6391 | 4090 to 4118 |
  | Steam turbine | 12016 to 12268 | 10600 to 10852 |
  | Fluid converter | 7684 to 7768 | 5172 to 5256 |
  | Gas converter | 21361 to 21445 | 6018 to 6102 |
  | Flare | 716 to 728 | 716 to 728 |
  | Sphere | 36884 to 36896 | 24159 to 24171 |
- One failure is not caused by K: `DrumSurfaceLightTest.normalDrumQuadsKeepPaintAndGeometryWithIdenticalLightAtSharedVertices` (item 1's new test: 208 against 219 at a shared vertex). It fails the same way on the base commit 2a1686c84 (measured in a scratch worktree, since removed).
- Re-run after the last fixes: `EquipmentLayoutGoldenTest`, `EquipmentPipeReflectionTest`, `EquipmentServicesTest`, `InstrumentWiringTest`, `DesalterInstrumentsTest`, `DeterministicMathSourceTest`, `ReflectionMeshTest`, `DesalterFieldWorldTest`. All pass except the gate's open shapes.
- After the pump-deck change (whole classes, left-out tests included): `ShapeRasterizerTest` 39 of 39 pass. `EquipmentServicesTest` 7 of 8 pass (the gate then failed on the 6 smallest flares, since built). `ProcessUnitTest` 29 of 31 pass. Its 2 failures, `everyUnitsDecksAreWalkedAndLaddersClimbed` (gas turbine) and `everyNozzleLeavesAFreeBlockForItsPipe` (combustion engine), are on the lane's left-out list as failing since 2026-11-23, a known task of their own. The change moved no layout row and no reflection count.
- After the flare frame (selector `--since HEAD`, the same three tasks, 38 + 373 + 5 classes): `holdGates` passed. `equipmentGates` had 1 failure, `NameplateTest` (the flares' lost nameplate, above; the test now lists them). `test` had 1 failure, item 1's `DrumSurfaceLightTest` (as before).
- Probes (compiled classes, `tmp/ka-socket-case/probe/`): the instrument wiring resolves on all 100 instrumented shape and detail pairs. On 576 paired-exchanger shapes, no bypass station cell is a cell of the structure.

### Layout table

100 rows moved; none added or removed. The two smallest gated flares (0.1 and 0.35 m tip) moved last: box 1 x 12 x 2 to 2 x 12 x 2 (shell 13 to 14) and 1 x 39 x 2 to 2 x 39 x 2 (shell 40 to 41), stamps 762ed78c203d3fcf to 8ab57a71fb2df90d and 5a575d657071ae0a to f00356d549e1b4e8, revision 2 (the K bump). The tables below list the other 98.

- Every placed structure of a kind with a case refreshes: the layout revision rises on each such kind (in the designs' `Sizes`; `DRUM_LAYOUT_REVISION` 2, `COLUMN_LAYOUT_REVISION` 3).
- The desalter's step from 5 to 6 also covers item 5's transformer, whose 3 rows had already moved before K.
- The 0.75 kW motor and generator grow from 1 x 1 x 2 to 2 x 2 x 2 blocks; the 400 kW generator from 7 x 8 x 11 to 8 x 8 x 11.
- The pipes column (NORTH) is unchanged in every row. At SOUTH and WEST the flares' inlet pipe and the motors' and generators' shafts move (section "Moved pipe and shaft blocks").

Rows whose cells moved (29):

| Shape | Box | Shell, interior | Cell digest | Terminal | Revision |
|---|---|---|---|---|---|
| DRUM 5.0 x 10.0, support 1 | 5 7 14 | 244 interior 95 -> 245 interior 95 | b97c4b1d9c732d87 -> 22ad0725979ad537 | - | 1 -> 2 |
| COLUMN 0.5 x 16.0, support 2 | 5 22 5 | 145 interior 0 -> 146 interior 0 | 5525b93fe1c3dd9e -> 31bacee305429e7e | - | 2 -> 3 |
| AIR_COOLER 1.5 x 3.0, support 4 | 3 5 4 | 35 interior 0 -> 36 interior 0 | ec376c6d877b0ec7 -> 63b7b04902e16be7 | 0,0,0 -> 1,1,0 | 1 -> 2 |
| AIR_COOLER 6.0 x 12.0, support 6 | 7 8 13 | 355 interior 38 -> 356 interior 38 | e0ff6f254024a759 -> 1bcb3fdebe503299 | 0,0,0 -> 0,1,0 | 1 -> 2 |
| AIR_COOLER 6.0 x 6.0, support 5 | 7 7 7 | 157 interior 8 -> 158 interior 8 | 12f9048bfba532db -> 852fcbbf55aea8b | 0,0,0 -> 0,1,0 | 1 -> 2 |
| PUMP 0.05 x 1.0, support 0 | 3 3 2 | 9 interior 0 -> 10 interior 0 | 180eaff0c9680e1b -> ef66371a39cb7049 | - | 1 -> 2 |
| PUMP 0.6 x 1.0, support 0 | 3 3 5 | 32 interior 0 | df9ce1604fc4e22c -> a36b292c52782c3e | - | 1 -> 2 |
| VERTICAL_HEATER 2.5 x 5.0, support 3 | 7 19 7 | 216 interior 6 -> 218 interior 6 | 5fcfb19a5c768c1b -> e9fa1d196ade1c8a | 4,1,4 | 1 -> 2 |
| VERTICAL_HEATER 7.5 x 15.0, support 3 | 11 38 11 | 1223 interior 451 -> 1224 interior 451 | b478f044a05672c5 -> 47c1124b82f62183 | 8,1,7 | 1 -> 2 |
| VERTICAL_HEATER 12.0 x 20.0, support 3 | 17 48 17 | 2513 interior 1826 -> 2514 interior 1826 | 8323691049237084 -> 23ae0dd484b70c5d | 14,1,7 | 1 -> 2 |
| CENTRIFUGAL_COMPRESSOR 0.9 x 2.0, support 0 | 5 4 7 | 59 interior 1 -> 61 interior 1 | c88ca4be93c34bac -> fcfb1ae302f6e40d | - | 1 -> 2 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 45000.0 | 6 7 8 | 181 interior 3 -> 183 interior 3 | c4e895d8e981ff52 -> a2844b7c3acf4423 | - | 2 -> 3 |
| MOTOR 0.75 x 1.0, support 0, P 0.75 | 1 1 2 -> 2 2 2 | 2 interior 0 -> 5 interior 0 | 39df36d92521486e -> 6752b1fbb81b5d6f | 0,0,1 -> 1,1,1 | 1 -> 2 |
| MOTOR 10000.0 x 1.0, support 0, P 10000.0 | 5 4 5 | 64 interior 3 -> 65 interior 3 | 7363995523bfbfea -> 32321e575a15288d | 3,1,2 -> 4,1,2 | 1 -> 2 |
| MOTOR 20000.0 x 1.0, support 0, P 20000.0 | 5 5 6 | 108 interior 3 -> 107 interior 3 | ec0fed01cfbcc66d -> 711e3f4049a2a07d | 3,2,2 -> 4,1,2 | 1 -> 2 |
| GENERATOR 0.75 x 1.0, support 0, P 0.75 | 1 1 2 -> 2 2 2 | 2 interior 0 -> 5 interior 0 | 39df36d92521486e -> 6752b1fbb81b5d6f | 0,0,1 -> 1,1,1 | 1 -> 2 |
| GENERATOR 200000.0 x 1.0, support 0, P 200000.0 | 7 8 9 | 298 interior 64 -> 297 interior 64 | 2e246ea3cf00e12d -> 50dbd992842d059f | 6,3,4 -> 6,1,4 | 1 -> 2 |
| GENERATOR 400000.0 x 1.0, support 0, P 400000.0 | 7 8 11 -> 8 8 11 | 399 interior 104 -> 402 interior 104 | 7d124457e5b2785f -> b6992a19053a523 | 6,2,5 -> 7,1,4 | 1 -> 2 |
| STEEL_STACK 0.4 x 12.0, support 0 | 5 14 5 | 104 interior 0 -> 106 interior 0 | 4756ebb169221e8 -> 926c8359b62324c9 | - | 1 -> 2 |
| BRICK_CHIMNEY 1.0 x 38.0, support 0 | 5 40 5 | 362 interior 0 -> 363 interior 0 | 5e13373393943a7f -> 6a28999bfde500d0 | - | 1 -> 2 |
| DESALTER 2.0 x 6.0, support 0 | 3 6 12 | 71 interior 0 -> 70 interior 0 | 17c8601e8936d59f -> f0a3cc5d22785f3c | 1,3,5 -> 2,1,3 | 5 -> 6 |
| DESALTER 5.0 x 6.0, support 0 | 5 9 13 | 193 interior 56 -> 203 interior 56 | 209adf161d425047 -> fe17375d1b99ef48 | 1,6,5 -> 4,1,3 | 5 -> 6 |
| BATCH_STILL 500.0 x 1.0, support 0, electric | 4 3 3 | 12 interior 0 -> 15 interior 0 | 30d7d095c559a5c5 -> 64436df11c122984 | 0,0,1 -> 0,1,0 | 1 -> 2 |
| DESALTER 3.5 x 24.0, support 0 | 5 7 30 | 423 interior 96 -> 413 interior 96 | cbc033b6cd940eb6 -> 41037a0247a51462 | 1,5,8 -> 4,1,6 | 5 -> 6 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 300000.0 | 7 8 24 | 588 interior 6 -> 592 interior 6 | 34f7f9e07685ebbe -> 47866a03f98ffc6e | - | 2 -> 3 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 150000.0 | 6 8 12 | 262 interior 2 -> 264 interior 2 | 78b90c886d871c30 -> afa725b004d5411 | - | 2 -> 3 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 80000.0 | 5 8 16 | 371 interior 6 -> 373 interior 6 | 4f2a91cbc12d05c0 -> e0dd0f06c699c361 | - | 2 -> 3 |
| GENERATOR 10000.0 x 1.0, support 0, P 10000.0 | 5 4 5 | 64 interior 3 -> 65 interior 3 | 7363995523bfbfea -> 32321e575a15288d | 3,1,2 -> 4,1,2 | 1 -> 2 |
| GENERATOR 20000.0 x 1.0, support 0, P 20000.0 | 5 5 6 | 108 interior 3 -> 107 interior 3 | ec0fed01cfbcc66d -> 711e3f4049a2a07d | 3,2,2 -> 4,1,2 | 1 -> 2 |

Rows whose cells did not move, only the revision or the terminal (69):

| Shape | Box | Shell, interior | Cell digest | Terminal | Revision |
|---|---|---|---|---|---|
| DRUM 0.5 x 1.0, support 2 | 1 4 2 | 6 interior 0 | same | - | 1 -> 2 |
| DRUM 5.0 x 10.0, support 3 | 7 15 7 | 292 interior 92 | same | - | 1 -> 2 |
| DRUM 10.0 x 20.0, support 4 | 11 27 11 | 1287 interior 1372 | same | - | 1 -> 2 |
| DRUM 0.5 x 1.0, support 1 | 1 2 2 | 4 interior 0 | same | - | 1 -> 2 |
| DRUM 10.0 x 20.0, support 1 | 11 12 27 | 1165 interior 1347 | same | - | 1 -> 2 |
| COLUMN 8.0 x 17.0, support 4 | 13 25 13 | 1133 interior 715 | same | - | 2 -> 3 |
| COLUMN 15.0 x 21.0, support 6 | 19 33 19 | 2874 interior 3910 | same | - | 2 -> 3 |
| COLUMN 7.5 x 29.0, support 4 | 11 37 11 | 1480 interior 1134 | same | - | 2 -> 3 |
| TANK 4.0 x 4.0, support 0 | 6 6 6 | 97 interior 20 | same | - | 1 -> 2 |
| TANK 22.0 x 13.0, support 0 | 27 15 26 | 1686 interior 4328 | same | - | 1 -> 2 |
| TANK 40.0 x 24.0, support 0 | 45 26 44 | 4828 interior 28247 | same | - | 1 -> 2 |
| SPHERE 4.0 x 1.0, support 2 | 5 9 7 | 164 interior 10 | same | - | 1 -> 2 |
| SPHERE 14.0 x 1.0, support 2 | 18 19 17 | 1435 interior 1028 | same | - | 1 -> 2 |
| SPHERE 24.0 x 1.0, support 2 | 29 29 29 | 4376 interior 5966 | same | - | 1 -> 2 |
| EXCHANGER 0.5 x 2.0, support 2 | 1 3 3 | 7 interior 0 | same | - | 1 -> 2 |
| EXCHANGER 1.5 x 5.0, support 2 | 3 4 8 | 68 interior 0 | same | - | 1 -> 2 |
| EXCHANGER 2.5 x 8.0, support 2 | 3 5 11 | 112 interior 9 | same | - | 1 -> 2 |
| KETTLE 0.5 x 2.0, support 2 | 1 3 4 | 10 interior 0 | same | - | 1 -> 2 |
| KETTLE 1.25 x 4.0, support 2 | 3 5 8 | 57 interior 0 | same | - | 1 -> 2 |
| KETTLE 2.0 x 6.0, support 2 | 5 6 10 | 141 interior 13 | same | - | 1 -> 2 |
| AIR_COOLER 2.5 x 4.0, support 4 | 3 5 5 | 52 interior 0 | same | 0,0,0 -> 0,1,0 | 1 -> 2 |
| AIR_COOLER 3.0 x 4.0, support 4 | 3 5 5 | 52 interior 0 | same | 0,0,0 -> 0,1,0 | 1 -> 2 |
| AIR_COOLER 3.0 x 12.0, support 4 | 3 5 13 | 140 interior 4 | same | 0,0,0 -> 0,1,0 | 1 -> 2 |
| PUMP 0.35 x 1.0, support 0 | 3 3 4 | 22 interior 0 | same | - | 1 -> 2 |
| COMPRESSOR 0.15 x 2.0, support 1 | 7 4 4 | 51 interior 0 | same | - | 1 -> 2 |
| COMPRESSOR 0.65 x 2.0, support 3 | 9 7 5 | 141 interior 0 | same | - | 1 -> 2 |
| COMPRESSOR 1.2 x 2.0, support 3 | 13 9 7 | 265 interior 1 | same | - | 1 -> 2 |
| CABIN_HEATER 4.0 x 6.0, support 3 | 9 20 9 | 464 interior 72 | same | 6,1,7 -> 6,1,6 | 1 -> 2 |
| CABIN_HEATER 8.0 x 28.0, support 3 | 23 26 18 | 2788 interior 1632 | same | 20,1,16 -> 20,1,15 | 1 -> 2 |
| CABIN_HEATER 12.0 x 48.0, support 3 | 31 34 28 | 6182 interior 7062 | same | 28,1,26 -> 28,1,25 | 1 -> 2 |
| CENTRIFUGAL_COMPRESSOR 0.3 x 2.0, support 0 | 3 2 6 | 21 interior 0 | same | - | 1 -> 2 |
| CENTRIFUGAL_COMPRESSOR 1.5 x 2.0, support 0 | 5 5 8 | 100 interior 3 | same | - | 1 -> 2 |
| STEAM_TURBINE 0.3 x 1.0, support 0, P 449.99999999999994 | 2 3 3 | 9 interior 0 | same | - | 2 -> 3 |
| STEAM_TURBINE 1.6 x 1.0, support 0, P 12800.0 | 4 5 6 | 66 interior 0 | same | - | 2 -> 3 |
| INDUCED_DRAFT_COOLING_TOWER 8.0 x 2.0, support 0 | 12 12 12 | 604 interior 0 | same | 0,0,10 -> 8,1,1 | 1 -> 2 |
| INDUCED_DRAFT_COOLING_TOWER 12.0 x 2.0, support 0 | 16 14 16 | 1032 interior 0 | same | 0,0,14 -> 12,1,1 | 1 -> 2 |
| INDUCED_DRAFT_COOLING_TOWER 14.0 x 2.0, support 0 | 18 17 18 | 1462 interior 0 | same | 0,0,16 -> 14,1,1 | 1 -> 2 |
| NATURAL_DRAFT_COOLING_TOWER 40.0 x 52.0, support 0 | 41 52 45 | 10200 interior 0 | same | - | 1 -> 2 |
| NATURAL_DRAFT_COOLING_TOWER 60.0 x 78.0, support 0 | 61 78 65 | 22947 interior 0 | same | - | 1 -> 2 |
| NATURAL_DRAFT_COOLING_TOWER 80.0 x 104.0, support 0 | 81 104 85 | 41371 interior 0 | same | - | 1 -> 2 |
| FLARE_STACK 0.1 x 1.0, support 0 | 1 12 2 | 13 interior 0 | same | - | 1 -> 2 |
| FLARE_STACK 0.35 x 1.0, support 0 | 1 39 2 | 40 interior 0 | same | - | 1 -> 2 |
| FLARE_STACK 0.6 x 1.0, support 0 | 3 67 3 | 91 interior 0 | same | - | 1 -> 2 |
| BATCH_STILL 100.0 x 1.0, support 0 | 4 4 3 | 29 interior 0 | same | - | 1 -> 2 |
| BATCH_STILL 1000.0 x 1.0, support 0 | 4 4 3 | 35 interior 0 | same | - | 1 -> 2 |
| BATCH_STILL 2000.0 x 1.0, support 0 | 4 6 3 | 43 interior 0 | same | - | 1 -> 2 |
| STEEL_STACK 1.7 x 38.0, support 0 | 5 40 5 | 453 interior 0 | same | - | 1 -> 2 |
| STEEL_STACK 3.0 x 38.0, support 0 | 7 40 7 | 722 interior 0 | same | - | 1 -> 2 |
| BRICK_CHIMNEY 4.5 x 38.0, support 0 | 9 40 9 | 1180 interior 0 | same | - | 1 -> 2 |
| BRICK_CHIMNEY 8.0 x 38.0, support 0 | 15 40 15 | 1998 interior 0 | same | - | 1 -> 2 |
| FLUID_CONVERTER 1.0 x 2.0, support 0 | 6 3 3 | 45 interior 0 | same | - | 1 -> 2 |
| FLUID_CONVERTER 11.0 x 13.0, support 0 | 29 15 13 | 2230 interior 0 | same | - | 1 -> 2 |
| FLUID_CONVERTER 20.0 x 24.0, support 0 | 47 27 22 | 5544 interior 0 | same | - | 1 -> 2 |
| GAS_CONVERTER 1.0 x 2.0, support 0 | 6 4 3 | 44 interior 0 | same | - | 1 -> 2 |
| GAS_CONVERTER 11.0 x 13.0, support 0 | 29 18 13 | 2536 interior 0 | same | - | 1 -> 2 |
| GAS_CONVERTER 20.0 x 24.0, support 0 | 47 32 22 | 5987 interior 0 | same | - | 1 -> 2 |
| DESALTER 3.5 x 6.0, support 0 | 5 7 12 | 142 interior 24 | same | 1,5,5 -> 4,1,3 | 5 -> 6 |
| EXCHANGER 0.5 x 2.0, support 2 | 1 3 3 | 7 interior 0 | same | - | 1 -> 2 |
| EXCHANGER 1.5 x 5.0, support 2 | 3 4 8 | 74 interior 0 | same | - | 1 -> 2 |
| EXCHANGER 2.5 x 8.0, support 2 | 3 5 11 | 115 interior 9 | same | - | 1 -> 2 |
| BATCH_STILL 500.0 x 1.0, support 0 | 4 6 3 | 42 interior 0 | same | - | 1 -> 2 |
| BATCH_STILL 500.0 x 1.0, support 0 | 4 4 3 | 36 interior 0 | same | - | 1 -> 2 |
| PUMP 0.05 x 1.0, support 0 | 3 3 5 | 29 interior 0 | same | - | 1 -> 2 |
| PUMP 0.25 x 1.0, support 0 | 3 3 7 | 44 interior 0 | same | - | 1 -> 2 |
| PUMP 0.6 x 1.0, support 0 | 3 4 9 | 95 interior 0 | same | - | 1 -> 2 |
| DESALTER 3.5 x 16.0, support 0 | 5 7 22 | 294 interior 64 | same | 1,5,10 -> 4,1,5 | 5 -> 6 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 63000.0 | 6 8 14 | 303 interior 3 | same | - | 2 -> 3 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 63000.0 | 5 7 10 | 225 interior 10 | same | - | 2 -> 3 |
| STEAM_TURBINE 3.0 x 1.0, support 0, P 150000.0 | 7 8 10 | 306 interior 38 | same | - | 2 -> 3 |

## S-A as built

Branch `claude/sa-safety-signs-31a6c0`. Plan section "Package S: safety signs (S-A)".

**Where the plates go.** `science/equipment/EquipmentSigns` builds one plan per shape. The mesh, the click card and the gates all read it. It uses the shape's own mesh, which already holds the service cases, so a plate keeps clear of them and is hidden by them. It also uses `ProcessUnit.decks()`, `ladders()`, `stairs()` and `woundStairs()`, and the new `ProcessUnit.hazards` (a box in the frame for each hazard part):

- Rule 1, a hazard part in reach. The plate goes on the part's outermost face at 1.75 m over the ground, else as close to that as the face allows, within 1.0 to 2.0 m. If the face holds nothing in that band, a 50 mm post stands on the surface in front of the part. One place is read from the ground and one from the lowest deck that reaches the part: a heater's casing beside its peep doors, read from its first platform. If the part has no place, the unit around it carries the signs.
- Rule 2, a hazard out of reach (tank and sphere roofs, the induced-draft tower's fan deck). A plate goes on a flat bar off the stile at the foot of each ladder from the ground. Stairs and a sphere's or tank's wound stair get a post beside their foot. A post plate also stands on the deck at the top of the climb, read from that deck, kept under the frame's top.
- Design anchors: the coupling guard (`ProcessUnit` coupling, so pumps, compressors, motors and engines with a guarded coupling carry W018 on it) and the desalter's front saddle, east half, beside the case (W012). The electric still's W012 goes on its terminal box (`serviceHousing`). All other kinds use the whole unit.
- No plate looks along a shaft end, which faces the machine its shaft joins. None stands in a nozzle's neck at the largest pipe or in its pipe block, and none in the 0.3 m in front of a socket's gland. Every plate stays inside the placement frame.
- Two pictograms at one place stand side by side, 0.05 m apart.

**Coverage.** All 426 sizes of the 20 covered kinds carry their pictograms (probe over `UnitDesign.sizes()`; the gate runs the layout table's shapes, north and east). Plates for a size: 1 to 2 on machines, 2 on heaters and boilers (grade and first deck; 13 before the deck rule was limited), 4 on tanks and spheres (stair foot and roof platform), 2 on the induced-draft tower (ladder foot and fan deck).

**Small motors (owner's choice A, 2026-12-01).** Motors up to 11 kW (`EquipmentSigns.SMALL_MOTOR`; their frame was 1 block high) carry the W018 plate on the terminal box, at the box's own height (0.4 m and up), as a low part's own sign. B (no plate) and C (a taller frame) were ruled out. The gate lists these motors by size (`EquipmentSignsTest.SMALL_MOTORS`). On this branch alone the LV service case still covers the terminal box, so the plate finds no face. With K-A merged (its WIP checked in a scratch merge), the case moves to a post, the frames grow to 2 x 2, and every size gets its plate: 0.6 to 0.7 m on the box's west face. All 426 sizes are covered on the merged tree.

**Form.** A plate 0.32 m square and 20 mm thick: 6 quads, its face one `SIGN_*` quad with the whole sprite upright (`Mesh.box` with a cover face, as the service cover), the rest `STEELWORK`. A bracket adds 5 quads, a post 6. Materials `SIGN_W012`, `SIGN_W017`, `SIGN_W018`, `SIGN_M003`, `SIGN_W021`, `SIGN_P003`: period 1, no paint channel, appended to `Mesh.Material`. Sprites are 64 x 64 with `_flat`, `_flat_n` and `_flat_s`, drawn by `tools/safety-signs/sign_sprites.py` from the option sheet's symbols. `equipment_shell.json` maps them, so `EquipmentTexturesTest` now counts 45 flat bindings instead of 39.

**Click card.** `client/SignCard`: a right-click with an empty main hand on a plate (ray against the plan's plate boxes within block reach, nearer than the block the crosshair meets) shows the pictogram, its name and advice for 6 s, at the player's GUI scale. It cancels the click. A live line is shown where `ProcessStates` already holds the unit's last published state: a heater's or prime mover's flue temperature in the client's unit, a flare's flame, a still's fire. Machines' running state and tank contents have no client cache, so they have no live line. The card sends nothing and requests nothing. English lines are in `en_us.json` only (`gui.icheme.sign.*`).

**Drawings.** `tools/equipment-drawings` draws the plates in sign colours and exports `safetySigns`. Isos looked at for: pumps (OH2, BB2, BB5 smallest, plunger smallest and largest), motors small and large, turbo generator, steam turbine, engines smallest and largest, electric and fired stills, air coolers smallest and largest, tanks compact and slender, sphere small, vertical and cabin heaters smallest, 8 x 16 and largest, desalter default and largest, induced-draft tower. Seen: compact tanks' roof-gate post stands on the rim grating; on the turbo generator and the OH2 pump the plate is on a side hidden in the iso.

**Tests.** New: `EquipmentSignsTest` (coverage; reach, band, eye, standing, sight and click hit; socket room, pipe block, frame; plate materials) and `client/SignCardTest` (English lines). Changed: `EquipmentTexturesTest` (45 flat bindings). Runs: see "S-A runs" below.

### S-A runs

- Run 1 (before K-A is merged): `test --tests SignCardTest --tests EquipmentTexturesTest`, `equipmentGates --tests EquipmentSignsTest --tests EquipmentLayoutGoldenTest`, `--max-workers 4`. Passed: `SignCardTest`, `EquipmentTexturesTest`, and the reach, sight, socket and frame gates of `EquipmentSignsTest`. Failed as expected: the 0.75 kW motor's plate, which the current case covers until K-A is merged; and the layout table, whose layout revisions rise after K-A is merged, above K-A's values. Breach to note: before the run I checked for a dev client only by the command-line words `fml.modFolders` and `runclient`. The parent later reported a dev client from another worktree (pid 3896) running around that time, which that check may have missed. Later checks list every java process.
- Merge: K-A at `5dce33ab1`, then its documentation tip `30a6aef2d`. One conflict, this file: both sections kept, K-A first.
- Run 2 (merged tree, after every java process was listed: no dev client, one other Gradle invocation). The picks were `affected.mjs select --since 5dce33ab1`, without `LanguageFilesTest` and `UnitTextTest`: 590 `test`, 73 `equipmentGates` and 27 `holdGates` filters. Ran with `--max-workers 4` through `record.init.gradle -PlaneTests`. Result: 3163 tests, 5 failed:
  - `EquipmentLayoutGoldenTest`: expected, before the table was recorded.
  - `EquipmentSignsTest.theSmallMotorsCarryTheirPlateOnTheTerminalBox`: the test expected one plate on every motor, but a motor above LOW_VOLTAGE carries W012 and W018 (450 kW: 2). Fixed in the test: one plate per pictogram.
  - `EquipmentServicesTest.everySocketSitsOnOneStandardCaseClearInFront`: on the desalter d 3 m, l 32 m, the W012 plate stood in the FE gland's room. K-A's room runs 0.355 m from the socket (the 55 mm gland and 0.3 m), but S-A kept only 0.3 m. Fixed: `EquipmentSigns.SOCKET_ROOM = .055 + .3`, and the sign gate uses the same constant.
  - `DeterministicMathSourceTest`: `Math.hypot` in `EquipmentSigns.horizontal`. Fixed with `Math.sqrt`.
  - `DrumSurfaceLightTest.normalDrumQuadsKeepPaintAndGeometryWithIdenticalLightAtSharedVertices` (expected 208, was 219): the parent's item 1 bug, fixed on `claude/equipment-visual-refinements-c123e6` (1509ec25d). Not S-A's; not fixed here.
- Run 3 (after the fixes): `equipmentGates --tests EquipmentSignsTest --tests EquipmentServicesTest --tests EquipmentLayoutGoldenTest`, `test --tests DeterministicMathSourceTest`. All pass except the layout table, which was then recorded. The sign gates pass on the merged tree, small motors included: coverage, reach, sight, band, socket room, pipe block and frame.

### S-A layout revisions and moved rows

Every signed kind's layout revision is one above K-A's:

- Desalter: 7.
- Motor and generator: 3.
- Batch still, cabin and vertical heaters: 3.
- Grate and fluidized-bed boilers: 2.
- Steam turbine: 4.
- Combustion engine: 7. Gas turbine: 19.
- Pump: 3. Plunger pump: 2.
- Compressor and centrifugal compressor: 3.
- Gearbox: 2.
- Air cooler: 3.
- Cooling towers: 3 (the natural-draft tower shares the design and rises with it).
- Tank and sphere: 3.
- Flare: 3.

The table is recorded in `src/test/resources/compat/layouts/layouts.txt`: 157 rows, 78 changed only in their revision. Ten rows moved, against K-A's table: a plate, its bracket or its post adds 1 to 4 shell cells. No box, interior or pipe block moved.

| Kind | Size | Old | New |
|---|---|---|---|
| TANK | 4 x 4 m | shell 97, stamp 2a399c57cdd9b698 | shell 99, stamp 39079f93c354236b |
| SPHERE | 4 m | shell 164, stamp e9d71dec0e7a8a4b | shell 167, stamp b41faa7891ca3ffb |
| SPHERE | 14 m | shell 1435, stamp 46fb0e42027bcb8a | shell 1438, stamp e8655566f0354777 |
| SPHERE | 24 m | shell 4376, stamp ec4252246f5de992 | shell 4380, stamp 53e6332171726682 |
| CENTRIFUGAL_COMPRESSOR | 0.3 m, 2 | shell 21, stamp f7a11a0f2de54a3d | shell 22, stamp 81de5e25b226c008 |
| CENTRIFUGAL_COMPRESSOR | 0.9 m, 2 | shell 61, stamp fcfb1ae302f6e40d | shell 62, stamp 4760a302a5b45688 |
| CENTRIFUGAL_COMPRESSOR | 1.5 m, 2 | shell 100, stamp f7c4eb5904e2df9a | shell 101, stamp a9620151145ff38e |
| INDUCED_DRAFT_COOLING_TOWER | 8 m | shell 604, stamp b464e3511b86e355 | shell 605, stamp de7618c112c52c65 |
| INDUCED_DRAFT_COOLING_TOWER | 12 m | shell 1032, stamp 821b7b253e957f6e | shell 1033, stamp f76c2c9611152c6d |
| INDUCED_DRAFT_COOLING_TOWER | 14 m | shell 1462, stamp 82f841cbf2ea326 | shell 1463, stamp a45e2c7e24ed2465 |
