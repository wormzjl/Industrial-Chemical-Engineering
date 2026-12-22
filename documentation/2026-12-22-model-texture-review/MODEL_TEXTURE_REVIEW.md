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
