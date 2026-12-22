# Machinery and control sprites

Batch: `documentation/2026-11-03-rotating-machinery/` (pump and motor rework, 2026-11-04).

Purpose: bake the sprites that carry the detail of the centrifugal pumps (`ProcessUnit.pump`, `betweenBearingsPump`), the coupling guards and shafts of every machine (`ProcessUnit.coupling`, `guard`, `shaft`) and the TEFC and large motors (`ProcessUnit.motor`, `largeMotor`, `MotorDesign`). This follows the cooling tower's way (`tools/cooling-towers/relief/TowerSprites.java`): the block shader reads no normals, so fins, ribs, seams, nuts, rims, panels and nameplates are painted into greyscale or coloured sprites and shaded with the game's directional formula relative to a flat wall. Painted sprites stay light and neutral (about 0.93), because the paint tint multiplies them. The motor sprites are painted too (Paint.BODY; owner request 2026-11-04). Only the guard (safety yellow) and the shaft (bare steel) keep their own colours.

Every sprite but the casting (tiled by 2 m), the motor's plain and panel sprites and the shaft is stretched once over its part, so the sprite's edges are the part's edges: `Mesh.band` (a frustum's side, round and along), `Mesh.disc` (a flat face, across its diameter), `ProcessUnit.baseplate` (a deck's top and its channel sides) and `ProcessUnit.guard` (one panel to a flank or the round). Tiled sprites tile by the metre, so their tiles meet at block faces and cut no extra polygons.

| Sprite (texture name) | Material | Part |
|---|---|---|
| `pump_casting` | `PUMP_CASTING` | coated cast surface: an even tone, a very soft 2 m variation, tiled |
| `pump_volute` | `PUMP_VOLUTE` | volute crown: fillets and the cast rib |
| `pump_fins` | `PUMP_FINS` | finned bearing housing |
| `pump_joint` | `PUMP_JOINT` | bolted joint's rim: two flanges and the gasket |
| `pump_disc` | `PUMP_DISC` | low-detail cover face: twelve textured nuts, spigot |
| `pump_cover` | `PUMP_COVER` | plain recessed cover under normal raised casing nuts |
| `pump_base`, `pump_channel` | `PUMP_BASE`, `PUMP_CHANNEL` | drain-rim deck, plain inside its rim; channel sides with gussets |
| `coupling_guard` | `COUPLING_GUARD` | framed expanded-metal panel, safety yellow; its plain band makes the end plates |
| `shaft_steel` | `SHAFT` | machined steel of every turning shaft and hub, and of the shaft block models |
| `motor_frame` | `MOTOR_FRAME` | TEFC finned frame: 32 axial fins, end spigots, a lighter nameplate at the frame's angle 0 |
| `motor_shield` | `MOTOR_SHIELD` | end shield: rim, eight bolts, six ribs, closed bearing cap |
| `motor_panel`, `motor_plain` | `MOTOR_PANEL`, `MOTOR_PLAIN` | large motor's bolted panels; plain cast and pressed parts |

## How to run

From the worktree root:

```bash
java -Djava.awt.headless=true tools/pump-sprites/PumpSprites.java src/main/resources/assets/icheme/textures/block
```

It writes sixteen PNGs including the plain cover. The flush hex nut `equipment_bolt_face` moved to `tools/pbr-textures/equipment_textures.py` on 2026-11-15 (batch `2026-11-15-equipment-visual-design`). `probes/PumpRender` takes `-Dpaint=RRGGBB` to render another body paint. The output is the same on every run (no random numbers; the grain is a fixed hash).

`probes/` holds the checks used for the rework. They are in package `com.wormzjl.icheme.science.equipment`: compile them with `javac -proc:none -d <worktree>/tmp/<folder>` against `build/classes/java/main` and the runtime class path, and run them with that folder, the main classes and `build/resources/main` on the class path, from the worktree root.

- `PumpProbe [all]`: each pump size's box, pipe blocks and shaft block at 2 and 4 poles and 5, 100 and 300 m. The `2p 100m` lines (the design point that older saves take) must not change.
- `MotorProbe`: every motor and generator size's box, shaft block and terminal cell, at grade and on a 3 m table.
- `Spools`: each pump size's nozzle runs at the default point, and the run one block inward.
- `UnitCount "KIND size length support"...`: drawn polygons (chunk and moving).
- `PumpRender KIND size length support outPrefix views`: software renders. `-Dground=0 -Dcap=300` for a close view, `-Dfocus=x,y,z,radius` to frame one joint.

## Controller, DCS and sensor finishes

`ControlAssets.java` uses the workstation palette/model writer to generate eleven cabinet/sensor sprites and the controller/DCS block JSONs without changing their envelopes or UVs. It reads `pump_casting.png`. From the worktree root, with an indexed task folder:

```text
javac -encoding UTF-8 -d tmp/<task>/classes tools/pump-sprites/ConstructorAssets.java tools/pump-sprites/SimulatorAssets.java tools/pump-sprites/ControlAssets.java
java -Djava.awt.headless=true -Djava.io.tmpdir=tmp/<task> -cp tmp/<task>/classes ControlAssets src/main/resources/assets/icheme
```

The same command with a second argument `monitor` writes only the fixed pollution monitor's assets (batch 2026-11-15-pollution-system, WP10): `pollution_monitor_front` and the four `pollution_monitor_lamp_<dark|green|amber|red>` sprites, the base model `pollution_monitor` (lamp dark), one child model per lit lamp, the blockstate (facing by lamp) and the item model; `monitorBoxes` is the envelope of `PollutionMonitorBlock`'s collision boxes. Add `src/main/java/com/wormzjl/icheme/science/equipment/DcsGeometry.java` to the `javac` line when no build output is on the class path.

`probes/SensorSheet.java <render-folder> <output.png>` combines the five sensor item renders at enlarged/inventory scales. The exporter/rasterizer recipe is in `tools/simulator-sizing/README.md`. Installed sensor colours are owned by `InstrumentGeometry`/`InstrumentRenderer`, rather than their item textures.

## Entry points

- `PumpSprites.main(folder)`: bakes every sprite.
- `PumpSprites.relief(nx, ny, nz)`: the game's shade of a normal relative to a wall facing +z, as in `TowerSprites`.

## History

- 2026-12-22, batch `2026-12-22-model-texture-review`: `pump_base` without its anchor, drain and grout marks (stretched over
  a deck they became black blocks that read as holes); softer shadows on `pump_channel`; `coupling_guard` and `motor_shield`
  averaged over sixteen points a texel (the mesh read as cloth, the ribs as saws), the shield's bearing cap closed.

- 2026-11-07: `4682156e` adds `ControlAssets` and `SensorSheet`, giving controller/DCS/sensors the constructor/simulator metal, bezel, blue-glass and amber-ID finish. Cabinet geometry/UV and sensor item transforms stay unchanged. Control finish/rework reviews record asset checks and the later filtered checks/package.

- 2026-11-07, batch `2026-11-06-simulator-sizing`: `ConstructorAssets.java` and `SimulatorAssets.java` now author the industrial fabrication bench and operator cabinet as vanilla JSON models, using existing steel, panel, grating and display textures. From the worktree root, run `java tools/pump-sprites/ConstructorAssets.java src/main/resources/assets/icheme` and the corresponding `SimulatorAssets.java` command to regenerate their block/item models and facing variants. Compile both classes with `tools/simulator-sizing/StationRender.java` for software views; `tools/simulator-sizing/check_models.py` checks collision coverage, UVs, resources and facing. The batch's other one-off renderers and texture sources are retained under `tools/simulator-sizing/archive/`.

- 2026-11-04: created for the pump rework (OH2 and BB2 drawn with baked castings, fins, joints and drain-rim baseplate), the coupling guard (API 686 expanded-metal hood with end plates and a shaft opening, its own material so `GUARD`'s plain yellow stays as it is for valve handles, labels and the derrick), steel shafts that match the shaft block, and the motor rework (finned TEFC frame, end shields, large motor's panels).

## Client drawing detail follow-up

- 2026-11-07 (`238c136b`, batch `2026-11-06-simulator-sizing`): normal casing nuts return as geometry within the prior envelope; optional client Low mode uses textured nuts and coarser round primitives. No physics/layout contract changes.
- `probes/PumpRender.java` accepts `-Ddetail=NORMAL|LOW` and also renders COLUMN (length = trays), DRUM, TANK and SPHERE. Other arguments/views remain unchanged.
- `probes/DetailSheet.java <render-folder> <sheet-name> <kind>...` pairs existing `<kind>-normal-iso2.png` and `<kind>-low-iso2.png` images. Run with `-Djava.awt.headless=true`; outputs stay in the supplied indexed worktree `tmp/` folder.
- Final figures/manifest/jar: canonical main `research/2026-11-06-simulator-sizing/evidence/low-poly/`; compressed verification logs at main `tools/simulator-sizing/logs/simulator-sizing-low-poly-logs-2026-11-07.tar.gz`. Originals and prior release evidence remain.

- 2026-11-08: `050cd109` makes local-controller model authoring read `DcsGeometry.localParts`, the same bounds used for physical collision. Existing model coordinates/textures remain unchanged; isolated cabinet-resource and all-heading socket checks qualify the shared table. Compile `DcsGeometry.java` with the authoring sources or include `build/classes/java/main` on javac/java classpaths.
- 2026-11-09, batch `2026-11-09-batch-distiller`: `probes/PumpRender.java` takes `-Dstill=HEATER,CONDENSER,STAGES` for a batch still's options; `tools/still-sprites/render.init.gradle` uses it.
- 2026-11-18, batch `2026-11-16-review-plant-sizing` (owner: "need to improve its model", "C: round, marked"): `CreativeMotorAssets.java` authors the creative motor's block model and its seven `creative_motor_*` sprites: an eight-sided finned frame from four crossed boxes, a ringed fan cowl, feet, the terminal box, the creative plate on the lid and both flanks; 15 boxes, 58 faces (was 4 boxes). Run: `java -Djava.awt.headless=true tools/pump-sprites/CreativeMotorAssets.java src/main/resources/assets/icheme [views folder]`. `CreativeMotorBlock`'s collision boxes repeat its base, frame box, terminal box and shaft by hand.
- 2026-11-22 — `CreativeMotorAssets.java` also writes `creative_motor_body.json` for the placed block. The inventory model includes the static shaft. The placed shaft uses the shared animated steel profile.
- 2026-12-03, batch `2026-12-01-control-system` (the display wall of brief 20): `DisplayPanelAssets.java` authors the display panel, one module of a control-room video wall. It writes the glass, trim and rear service sprites, two flush cube models, the item model and the facing variants. Since 2026-12-05 the wall's lower-left panel, seen from the front, carries the rear service hatch and cable gland. The other panels have plain rear casing. Run from the worktree root: `javac -encoding UTF-8 -d tmp/<task>/classes tools/pump-sprites/ConstructorAssets.java tools/pump-sprites/DisplayPanelAssets.java`, then `java -Djava.awt.headless=true -Djava.io.tmpdir=tmp/<task> -cp tmp/<task>/classes DisplayPanelAssets src/main/resources/assets/icheme`.
  - Cues, from the references: a dark slim frame round the whole wall and none between panels (a trim 0.5 px wide on each edge with no neighbour, 1 px proud of the glass, so it covers the edge of the wall's picture, which is drawn half a pixel in front of the glass); hairline seams from cube to cube on the dark glass; one status lamp at the lower right corner; on the back, slotted rack uprights that run on from panel to panel, a service hatch with latches and a pull, louvres above and below it, corner screws, an ID plate, an earth stud, a fan grille and a cable gland. 21 faces a panel.
  - References (Wikimedia Commons file pages): `MSG-4_completes_LEOP_ESA15536155.jpeg` (a control room's cube wall set in a slim frame), `NASA_Hyperwall_2.jpg` (an LCD array on a rack, its seams), `GSFC_20211105_2022-1529-0_004_(51657442731).jpg` (a free-standing wall in a dark frame), `07.16_總統視察中央氣象署_-_53860316119.jpg` (a wall in a framed recess).
  - `probes/wall_preview.py <assets/icheme> <out folder> <cols> <rows> [<picture.png> [<crop x,y,w,h>]]` (Python with numpy and Pillow): a software preview of a wall from the models and sprites the game reads, placed as the blockstate's rules place them, with an optional picture on its face; front, rear and grazing views. It judges the look, not the game's lighting.
- 2026-12-22, batch `2026-12-11-catalyst-trickle-bed` (the look left open by package C1; the main thread): `CatalystShopAssets.java` authors the catalyst shop block, a bench with a screw extruder and a muffle furnace on the constructor's steel cabinet, and the catalyst item's sprite, a heap of extrudates. It writes nine `catalyst_shop_*` sprites, `models/block/catalyst_shop.json` (35 boxes), `textures/item/catalyst.png` and `models/item/catalyst.json`; its `COLLISION` list is the envelope `CatalystShopBlock.SHAPES` repeats by hand, and `main` fails when a drawn box leaves it. Run from the worktree root: `javac -encoding UTF-8 -proc:none -cp build/classes/java/main -d tmp/<task>/classes tools/pump-sprites/ConstructorAssets.java tools/pump-sprites/SimulatorAssets.java tools/pump-sprites/ControlAssets.java tools/pump-sprites/CatalystShopAssets.java tools/simulator-sizing/StationRender.java`, then `java -Djava.awt.headless=true -Djava.io.tmpdir=tmp/<task> -cp "tmp/<task>/classes;build/classes/java/main" CatalystShopAssets src/main/resources/assets/icheme`; views with `StationRender src/main/resources/assets/icheme tmp/<task>/shop.png catalyst-shop`.
  - Cues, from the references: the furnace's sheet body with a rounded crown, a door plate with a peephole (lit) on a dark mouth ring, a lever with a black ball knob, a dial on the crown, louvres in the flank, a cream extraction hood under a galvanised collar, crucibles and tongs on the bench; the extruder's square stepped hopper (holding the support's white powder), its barrel with a clamp ring, a bolted die plate with its holes, a tray of extrudates under the die, and a control panel with a gauge, two red displays, a yellow isolator and push buttons. The extrudates are the pale green of an oxide nickel-molybdenum catalyst.
  - References (Wikimedia Commons file pages; looked at, not copied): `Muffle_furnace.jpg` (a Heraeus KR 170 laboratory muffle furnace under its extraction hood), `Extruder_spheronizer.jpg` (a laboratory screw extruder with its hopper and control panel).
