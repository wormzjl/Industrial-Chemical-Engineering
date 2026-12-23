# Models and textures: review and suggestions

Date: 2026-12-22. Source: `0e44254e8` (0.44.0). The owner: "Review all 3D models & textures, and suggest how could you
add missing features, make them more realistic and interesting". Nothing in the game changed.

## Method

- One export of every drawing scene of `tools/equipment-drawings` (about 260 scenes); 91 drawn with the game's sprites and
  default paint, nine JSON block models, and contact sheets of the 199 base block sprites and 58 item sprites.
- Drawn area by material over the 91 scenes, each scene weighing the same.
- Labels: *seen* (in the renders), *read* (in the code), *measured*, *candidate* (not verified).
- Not covered: world light, reflections, shader packs, moving parts, sounds. No client was started.

## Summary

1. The shapes are mostly good. What is left is finish: one grey for everything, a coarse concrete, no wear.
2. The plant shows little of its own state outside flames and plumes: corrosion, relief flow and the outfall's water
   are computed and not drawn on the equipment.
3. Five faults are small and can go first (F1 to F5).
4. The jacketed lines accepted on 2026-12-10 were never built (S2).

Proposed order: F1 to F5; S1 and P1; S2; W1; then the live effects and the bare models one at a time.

## Faults

| Id | Finding | Basis | Fix |
|---|---|---|---|
| F1 | A tandem steam turbine's crossover pipes are open at both ends: the sky shows through at each corner. `SteamTurbineDesign` draws every leg with `prism`, which has no end faces. | seen, read | Quarter bends or closed ends. No cell moves. |
| F2 | The flange rings where a pump's long nozzle meets its casing are near white. `PUMP_FLANGE_RIM`, `_DISC` and `_COVER` take no paint but draw the neutral sprites made for painting (mean 214 to 223; the steel flange sprite is 136). | seen, measured, read | Own steel-toned sprites. |
| F3 | An induced-draught tower's fan blades and hub use the blue striped `MOTOR` sprite (`ProcessUnit.towerFan`). Large tower fans are often glass-reinforced plastic. | seen, read | A plain grey blade sprite. |
| F4 | The brick chimney has no brick: `ChimneyDesign` draws its shaft in `CONCRETE`. The mod has a brick sprite, on the stills. | seen, read | Brick shaft, or brick and concrete as a choice. |
| F5 | 40 of the 44 equipment item icons date from 2026-11-12. The generator, motor, gas turbine and combustion engine were rebuilt since; the shell boiler's (2026-12-09) and desalter's (2026-11-18) icons lack the burner, stack and transformer. | seen, read | Run `renderTutorialIcons` once. |
| T1 | `tools/equipment-drawings/textured.py` skips a facet whose first three corners are in line, so renders show holes the mesh does not have (heater stack, converter dome, drum saddles). The game's tiling keeps the full area. | measured | Sum the normal over all corners: one line. |

### Built (owner, 2026-12-22: "Fix the five faults")

| Id | What changed | Checked |
|---|---|---|
| F1 | `SteamTurbineDesign.crossover`: each leg turns in bends of radius rc + 0.05 m, the most the exhaust flange under it leaves room for. The collision rods are as before. **One thing the finding above did not foresee:** a bend rounds off the square corner, so some tandem turbines drop one empty shell cell there (165 of 646 duty and heading cases swept above 45 MW; none gains a cell, no port moves). Layout revision 6: placed turbines refresh on load. | 80 MW 4,242 to 4,376 polygons, 300 MW 5,348 to 5,630. `SteamTurbineSectionsTest.theCrossoverIsClosedAtEveryCorner` finds every edge shared by two facets. References moved: `layouts.txt`, 80 MW on MP steam 371 to 370 shell cells and revision 5 to 6 on every steam turbine row; `pipe-reflections.csv`, STEAM_TURBINE pipe polygons 3,471 to 4,141 (the nine recorded turbines together). |
| F2 | `pump_flange_rim`, `_disc`, `_cover`: the painted sprites at the steel flange's mean (135, 136, 136). The rim reflects as steel and has no painted sheen, like the flange beside it. | `ReflectionClassTest.anUnpaintedMaterialDrawsNoSpriteMadeForPainting`. |
| F3 | `TOWER_FAN`: grey plastic blades, a steel hub. The gear drive under the hub keeps the blue `MOTOR` sprite. | Polygons unchanged (3,244). |
| F4 | `CHIMNEY_BRICK`: a brick shaft, the cap still concrete. The still's own brick tiles by the metre and took the 40 m chimney from 4,913 to 7,016 polygons, so the shaft has the same brick over 2 m. | Polygons unchanged (4,913); the service case, its cable and the ports unmoved in the export. |
| F5 | All 44 equipment icons rendered again from today's models. | Old and new side by side. |

### Built (owner, 2026-12-22: "Paint and concrete", then "analyze all the results with critic")

**S1, structure sprites.** Concrete, steelwork, supports, grating and handrails have 64 texels a metre
(`tools/pbr-textures/structure_textures.py`). The concrete keeps its old colour: the owner took the 32 px sprite over a
64 px mock-up on 2026-10-30. No polygon changed.

**P1, default paint.** A new pump, compressor, vacuum pump, motor or gearbox starts in blue, a generator in green, a tank or
sphere in white, everything else in white aluminium (`Paint.construction`). A colour set in the config is every design's; a
colour chosen on the Paint page stays the player's until its Default button. Placed equipment keeps its paint. The test
world, the item icons and the tutorial films keep white aluminium.

**The LP hood** of a tandem steam turbine was redrawn (owner: "doesn't look really good"): round shoulders, ribs, a relief
disc, a neck that rises from the crown.

**Critical pass.** The owner found eight faults on two machines ("these mistakes are so dumb"). Four critics then looked at
every drawing scene close up and listed 166; a new search, `tools/equipment-drawings/faults.py`, looks in 231 scenes for
faces seen from behind, two materials in one plane and parts that touch nothing.

| Search over 231 scenes | Findings |
|---|---|
| Before | 1,933 |
| After | 90: 53 are hairlines at pipe bends and edges, under three pixels wide; 37 are no fault (undersides on the ground, line ends the player's pipe covers, models not in the game) |

What the faults were: posts, beams, brackets and duct ends without an end or an underside; walkway
brackets and struts that stopped short of the wall; feet, pedestals and drains standing on nothing; machine flanges missing
or without bolts; signs over meters and door handles. Imported parts (the
air cooler's fan, ring and motor) carried their texture upside down.

**Cells.** 24 kinds and the column gain or lose shell cells at some size, so their layout revision rises and placed ones
refresh on load. A sweep of 5,716 layouts (every kind; sizes, lengths, supports, turbine duties) against `0e44254e8`: no
nozzle, shaft end, power terminal or box moved. The most cells one layout gains and loses: `STEAM_TURBINE` 23, `CABIN_HEATER` 16,
`FLUIDIZED_BED_BOILER` 15.
The sweep, the gates and the geometry tests the lane leaves out caught the repairs' own faults before they were kept: a
desalter's power terminal one block over; plunger pumps that took a 350 mm pipe at most (800 mm before); signs lost on the
smallest motor and pump, or read from where nobody stands; a generator's conduit across its cable's lead; flow
arrows gone from 14 short necks; necks and stair feet that ran out of their cells and were not drawn.

**Geometry tests the lane leaves out.** 35 methods, never run by a lane; 33 pass here. Three failed on `0e44254e8`:

- `ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed`: a liquid converter's ladder starts on its slab. The test now
  accepts that, and passes.
- `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe`: empty rows in the boxes of motors, generators and engines (below),
  and inside cells open to the outside on converters from 6 m and generators from 50 MW (28 sizes).
- `PortMarkingsTest.everyArrowShowsOnItsNeckAndPointsWithTheStream`: 580 of 594 necks carry a flow arrow; the 14 without are
  on the 0.5 m and 15 m columns, the desalter, the shell boiler and the kettle.

**References moved:** `layouts.txt` (30 shapes' cells, 75 only their revision) and `pipe-reflections.csv` (40 rows; for
example the steam turbine's bare pipe 4,141 to 2,875 polygons because its crossover is jacketed, the pumps' fittings 1,440 to
2,140 because their flanges are bolted pairs).

**Left for the owner**, each adds or removes structure or moves a port (six more were here; they are built, next section):

| Where | What is wrong |
|---|---|
| Outfall headwall and apron, intake bell | Drawn, but not in the game. |
| Motors from 1,400 kW, generators, combustion engines | Their boxes keep empty rows of cells on one side, a 7 MW engine four. `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe`, which the lane leaves out, fails on them on `main` too. Taking the rows away moves ports. |
| Air cooler, 5 m tubes | It carries no safety sign, on `main` neither. |

### Built (owner, 2026-12-23: "All six machines", then "All, turbine A")

Six structural faults, drawn first as before and after sheets the owner picked from. The turbine had two forms: A, the
port one block forward; B, the port kept and an exhaust chest round it.

| Machine | Fault | What changed |
|---|---|---|
| Fluidized-bed gasifier | The feed hoppers' lugs ended in the air 2 m from a beam; the syngas cooler's and the cyclones' beams ended in the air; the ash lock stood on four thin legs. | Each hopper and cyclone stands on four brackets on two beams that frame into girders between the columns (`bracket`, `stackFloor`, `cycloneFloor`); the cooler's beams have girders at both ends; the ash lock has a stand with footings, base plates, a ring beam and crossed rods. Guides hold the stack's vent and nitrogen lines. The dipleg's end lies whole inside the shell (a slit of 286 cm² on the 6 m unit). |
| Fluid and gas converter | The catwalk ended against the bare dome; the tank's roof had no rail or ladder. | From 4 m across (`WALKED_ROOF`, `access`): a caged ladder in the bay and a rail round the Forge tank's roof. A compact floating-roof tank keeps a catwalk to its rim. A gas vessel gets a stair on the roof, a bridge over its head and a railed platform at the safety valve. Under 4 m the catwalk is gone. The roof hatch stands beside the stair. |
| Combustion engine | The fuel line ended on the bare crankcase. | `engineFuel`: an isolating valve on a bolted pad, a duplex filter, a rail along each bank with a branch into every cylinder. |
| Storage sphere | The wound stair had no support between grade and the landing. | `stairSupports`: an arm with a knee brace at each leg it passes, then a crossbeam on two struts to the shell every 3 m. |
| Grate boiler | The flue duct's back wall stood forward of the duct on wide units. | The wall closes the duct at every size; its special case is gone. |
| Tandem condensing steam turbine | The exhaust port stood behind the LP hood's crown. | Form A: the port stands on the last cell centre the crown reaches, one block forward for HP and VHP steam above 45 MW and for MP steam above 100 MW. **A placed one's exhaust pipe parts by one block** (approved with the pick). No other port moves. |

**Cells.** 275 layouts (every size of the seven kinds at their least and greatest length and support; 24 turbine duties)
against `96706a704`. Layout revisions raised on all seven kinds.

| Kind | Shell cells, net | Most added, most dropped | Ports moved |
|---|---|---|---|
| Fluidized-bed gasifier | +3.0 to +15.2 % | 435, 88 | none |
| Gas converter | -1.4 to +12.3 % | 342, 10 | none |
| Fluid converter | -1.9 to +8.4 % | 178, 8 | none |
| Combustion engine | 0 to +1.5 % | 3, 0 | none |
| Grate boiler | 0 to +0.4 % | 12, 0 | none |
| Storage sphere | 0 to +0.2 % | 4, 0 | none |
| Steam turbine | 0 | 0, 0 | the exhaust, 10 of 24 duties, one block |

The fault search over 39 scenes of the seven kinds, their smallest and largest sizes among them, finds two slits of 60 cm² on
the gasifier, both there before.

**Faults of the drafts, found and fixed before they were kept.**

- The ash lock's footings stood in the block of the ash outlet's pipe on units up to 3 m (the layout test); its legs stand
  0.11 m further out.
- A player could walk round a converter's roof outside its rail, 0.1 m in from the edge; and from the half platform of a gas
  vessel under 8 m down over the open side of the dome (a walk of the collision from the ladder's landing, nine sizes). The rail
  stands on the edge and the half platform's inner side is railed. The stair, bridge and platform are walked from end to end
  at every size tried, and the only way down from a gas converter's roof is its ladder.
- A compact floating-roof tank's rim has no rail, as on the storage tank it is drawn from; not changed.

**References moved.** `layouts.txt`: 27 rows, 11 with other cells and 16 with only the revision; of the ports, the exhaust of
the 300 MW HP turbine, z 21 to 20. `pipe-reflections.csv` (polygons at normal detail; the low detail moves alike):

| Kind | Pipe | Fittings | Clad pipe | Body |
|---|---|---|---|---|
| Combustion engine | 3,968 to 4,984 | 216 | 0 | 7,881 to 8,667 |
| Steam turbine | 2,875 to 2,867 | 2,721 | 0 | 15,223 |
| Fluid converter | 136 | 14 | 0 | 22,278 to 28,183 |
| Gas converter | 162 | 302 | 0 | 21,934 to 32,617 |
| Grate boiler | 1,572 | 72 | 84 | 30,562 to 30,548 |
| Fluidized-bed gasifier | 7,730 | 825 to 1,113 | 911 to 937 | 48,782 to 49,837 |

Each row is the sum of the kind's recorded sizes. `ProcessUnitTest.walkedAndClimbed` now also takes a roof one stands on as a
stair's foot (the gas converter's stair starts on the Forge tank).

**References looked at.** Engine: fuel hoses with isolating valves and duplex filters in the makers' manuals (Cummins,
Caterpillar D379 to D399). Sphere: photos of spheres in Pforzheim, Gelsenkirchen and Omera's plant. No photo was found of a sphere's stair
brackets, of a hopper stack on beams or of a hood with its exhaust on top: those three follow ordinary steelwork.

## Finish: sprites and paint, no polygons

| Id | Suggestion | Why | Cost and risk |
|---|---|---|---|
| S1 | Concrete, steelwork, supports, grating and handrails at 64 texels a metre. | They have 16; shells have 32, newer parts 64. Together they are 34 % of the drawn area (concrete 13.2 %, the most visible sprite). | Small. Large gain on concrete, small on steelwork. |
| S2 | Jacketed hot lines: aluminium jacket, straps, shoes. | Accepted by the owner on 2026-12-10, not built. The column jacket pick of the same page is still open. | Medium: a finish field on a laid line, so a saved fact. |
| S3 | The remaining catch-alls (`MACHINE` on the engines and in-line movers, the blue `MOTOR` and red `ACTUATOR`, 16 px each) get features placed once: doors, plates, fins. | A finer grain alone changes almost nothing on the engine (tried). | Medium. |
| P1 | Default paint by family from today's palette: movers blue, generators green, tanks and spheres white, light steel. | One default serves every kind, so a plant is one grey mass. | Small. New designs only; the player's choice and the config win. The owner chose textures over colour to tell *parts* apart on 2026-12-01; this is about telling *machines* apart. |
| P2 | Red and white bands as a paint option on tall stacks; the plant tag in large figures on tanks. | Landmarks seen from far away. | Small to medium. |

## Live state on the equipment

| Id | Suggestion | What exists | Cost and risk |
|---|---|---|---|
| W1 | Rain streaks and dust on outdoor shells; rust that grows with wall loss. | Wall loss is a booked fact (`runtime/fluid/Integrity`). The natural tower already has a stain law (`ShapeRasterizer.towerStain`). | Medium: one small display value a structure on the engine's schedule, a re-mesh when its step changes. |
| W2 | A plume at a lifting safety valve or an open vent. | The vent's noise is published; `FxSources` has no such source. | Medium. |
| W3 | Water falling from a waste outfall. | The outfall's noise follows its flow; no liquid is drawn. | Small to medium. |
| W4 | Frost on lines and vessels below 0 °C. | Nothing. | Medium: a temperature step in the display data. |
| W5 | Night: a platform lamp the player places, red lights on tall stacks. | Only the alarm beacon and the pollution monitor give light. | Small to medium. An item, not structure bolted onto models. |

## Models still bare

Each is built from photo references in the main thread (owner rule).

| Id | Kind | Missing |
|---|---|---|
| M1 | Centrifugal compressor | Stepped barrel, thick end covers, seal housings, oil lines, seal gas panel. Open since 2026-12-01 (R2). |
| M2 | Dry screw vacuum pump | Discharge silencer, cooling jacket lines. Open since 2026-12-01 (R5). |
| M3 | Large fluid and gas converters | The 20 m box is a blank panel grid: ribs, a door, vents, a pipe entry. |
| M4 | Steam ejector | The frame hides the machine: a lighter frame, a visible steam chest and diffuser. Moves cells. |
| M5 | Flare stack | Ladder, platforms, guy wires. Adds cells. |
| M6 | Liquid hopper, outfall headwall | Rim, ribs, grating; formed concrete, a flap valve. |
| M7 | Drums, exchangers, kettle | Ribbed saddles, lifting lugs, vent and drain stubs. They already have manways, bolts and signs. |

## Leave alone

The simulator, constructor, catalyst shop, control station, controller, monitor and beacon blocks; motors and
generators; the substation; the stills; the shutoff valve and strainers; the shell boiler; the gas intake. The gasifiers,
coker, catalytic cracker and large columns wait for the owner's own rework.
