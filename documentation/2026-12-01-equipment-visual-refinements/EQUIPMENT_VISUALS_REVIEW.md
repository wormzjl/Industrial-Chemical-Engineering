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

- `DrumSurfaceLightTest` (new test `aFacetInAShadedColumnTakesTheLightOfTheCellsItFaces`; the shared-vertex test checks the skin's continuity).
- `equipmentGates --tests EquipmentLayoutGoldenTest`: rows of `DESALTER`, `EXCHANGER` and `KETTLE` may move (expected: none for the desalter; the kettle's channel solid and the small exchangers' flanges can add a cell); any moved row is listed here with its old and new value.
- `ShapeRasterizerTest`, `ProcessUnitTest`, `EquipmentShapeCompatTest`, the services, socket and power-port tests the selection names.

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
