# The liquid converter's process tank as a floating-roof tank: review

Batch `2026-12-01-equipment-visual-refinements`. Owner's words: "The fluid converter should use an actual floating roof tank". Asked about converters under the storage tank's 4 m least, the owner chose "Floating roof from 4 m". "Read" means taken from the code, "measured" from a run, "drawn" from the equipment drawings. Nothing here was seen in a game client.

## Summary

- From 4 m across, a liquid converter's process tank is the storage tank's external floating-roof tank. One builder draws both: `FloatingRoofParts.floatingRoofTank`, a kit file the two kinds share (as `FluidizedBedParts` is shared). No code is copied.
- The converter's tank has the open shell with its top angle, the safety grating over the rim, the gauger's platform with its railing and the straight caged ladder (a 4 m tank: the rim ladder). The client draws the floating deck (pontoon ring, centre deck, rim seal, legs, drain sump).
- The deck rides the process tank's real level. That needs no new packet or saved field: a liquid converter already registers open to the atmosphere, its display glide already reaches the client, and its node cell is already a client tank cell. The converter's node cell now joins the level's roofs (`FloatingRoofs`), so the deck also collides and carries a player, as a storage tank's does.
- Below 4 m, and on every gas converter, the drawing does not change.
- The converter's slab, Forge tank, transfer line, flow meter, cabinet, nozzles, node cell and hidden contacts stay where they are.
- No converter gets a rolling ladder. Converters have fixed proportions (shell = round(1.2 D)), so the shell is always taller than the tank is wide. The shared tank rule then fits the safety grating instead. The owner chose this, "A: grating, as tanks" (2026-12-01). The owner did not veto the missing ring walkway.
- Layout: the liquid converter's layout revision goes from 2 to 3. Three rows of `layouts.txt` move (section 4): the 11 m and 20 m converters' cells, and the 1 m converter's revision alone.
- Tests and renders: sections 5 and 6.

## 1. Expected

An external floating-roof tank is an open cylinder. Its roof is a steel deck on a pontoon ring that floats on the liquid and lands on legs when the tank is nearly empty. A rim seal closes the gap to the shell. Access is a stair or ladder up the shell to a gauger's platform at the rim. A rolling ladder runs down from the platform to the deck on a runway, where it fits. On a converter the roof must follow the process tank's liquid level, which the engine already computes.

## 2. What the code did

`ConverterDesign.vessel` drew a cone-roof shell with a vent at the apex. Its inside was a solid rod: no interior cells, so its inside cells were empty, and nothing in it moved. `TankRenderer` drew only the converter's sight glass, from the tank display it already received. The comment there read "A liquid converter … has no roof".

## 3. The change

### The shared builder (`FloatingRoofParts`)

- The floating-roof tank's plan, constants and parts move from `TankDesign` to `FloatingRoofParts`. `TankDesign` keeps the storage tank's sizes, datasheet, nozzles and gauge drawing, and takes the parts by a static import.
  - The reason: `ProcessUnitTest.designsShareOnlyTheKit` forbids one design from naming another. `FloatingRoofParts` is registered there as shared by `TANK` and `FLUID_CONVERTER`.
  - The users of `TankDesign.Plan`, `FREEBOARD`, `OVERHANG` and `LADDER_OPENING` now name `FloatingRoofParts`: `GaugePlace`, `EquipmentInstruments`, `EquipmentServices`, `EquipmentShape`, the drawing exporter and `ShapeRasterizerTest`.
- `Plan` now carries the tank's axis (`x`, `z`), its `base` (the floor the shell and liquid stand on), the access angle, whether it has a ring walkway, whether it stands on its own ringwall, and the roof's legs. `Plan.of` is the storage tank as before. `Plan.standing` is a tank on another unit's floor.
- `floatingRoofTank(u, plan, bodyRows, glass…)` draws: the shell (with the ringwall only where the plan has one), the safety grating where there is no rolling ladder, the access at the plan's angle (the compact rim ladder, or the platform, the ring walkway where fitted and the straight climb), and the client-drawn roof and rolling ladder. `TankDesign.build` calls it, then adds the storage tank's own nozzles, node and placement frame.
- Every storage-tank value is the same double as before. Heights become `base + …` with `base = 0`. The access angle is `LADDER = π`. The compact climb's `x` keeps the same order of operations. The legs stay exactly 1.8 m on every storage tank (fill ≥ 3 m). They are `0.6 × fill` only under a 3 m fill. A first form, `min(1.8, 0.6 × fill)`, gave 1.7999999999999998 m on the 4 m × 4 m tank (measured in the drawing geometry), so the full legs are taken from a 3 m fill.
- `ProcessUnit.Floating`, `ShapeRasterizer.Floating` and `ShapeRasterizer.Roof` carry the liquid's `floor`. The roof's underside is `max(landed, min(top, floor + level))`. On a storage tank the floor is 0. On a converter it is the slab's top, 0.15 m, since the engine's level is the depth over the process tank's floor.

### The converter (`ConverterDesign`)

- `FLOATING_ROOF = 4` m. `floatingRoof(d, gas)` is true for a liquid converter from 4 m.
- `tank(d, h)` is `Plan.standing` at the process tank's axis on the slab (`SLAB` = 0.15 m), with the access at angle 0, the tank's outer side (+x).
- The access does not use the storage tank's side (π). That side faces the bay, where the transfer line enters the shell 0.5 to 0.8 m over the slab and the catwalk lands. The ladder's foot would stand in the line.
- No ring walkway. The storage tank's ring from 6 m reaches 1.3 m past the shell (`WALKWAY`). The converter's slab margin in front is 0.5 to 1 m, so the ring would grow the box at its front (−z) and shift every cell and nozzle pipe block of a placed converter. The platform and its ladder on +x grow the box only on +x (its far side from the origin), so nothing that exists moves.
- The level gauge keeps the converter's place (front, 0.7 r right of the middle; chamber from 0.3 m over the slab to 0.2 m under the rim). The roof's sight glass is that place (`Floating.glass`), and the glass's floor is the slab's top.
- The catwalk from the Forge tank's roof stays wherever the rim carries the safety grating (every converter, see below). It now ends at the top angle's outer face and the player steps onto the grating, 0.125 m up. Over an open rim (a rolling ladder) it is left out.
- The layout revision of the liquid converter is 3. The gas converter keeps 2.

### The world and the client

- `EquipmentShape.floatingRoof()`: a storage tank, or a liquid converter from 4 m. It replaces the `kind == TANK` tests for open interior cells (`EquipmentStructure.interior`), the roof's collision in shell cells (`EquipmentShellBlock.getCollisionShape`) and the roof index (`EquipmentShellBlockEntity.trackRoof`).
- `TankRenderer` takes the glass's floor from `Floating.floor`.
- The engine schedule is unchanged. The server's `publishTank` already glides a liquid converter's display on its own buckets. It now glides from where the converter's roof stands (`FloatingRoofs.standing`) instead of from the display alone. The cell's saved `RoofLevel` (state) is already written for converter node cells by `acceptFluidView`.

### Sizes against the storage tank's rules

| Converter (D × shell, m) | Rule the shared builder applies | What is drawn |
|---|---|---|
| 1 to 3 | not a floating roof | cone roof, unchanged |
| 4 × 5 | compact (D and shell under 6) | rim ladder, safety grating |
| 5 × 6 to 20 × 24 | shell > D: no rolling ladder | gauger's platform, caged ladder, safety grating |
| any D ≥ 6 with shell ≤ D (not built by the constructor) | rolling ladder | platform, rolling ladder, open rim, no catwalk |

- The converter's sizes break two of the storage tank's leasts: shell 4 m and legs 1.8 m. A converter from 4 m across can hold a 2 or 3 m shell (the range is 2 to 24 m), though the constructor's fixed proportions never make one.
  - With 1.8 m legs on a 2 m shell, the landed roof's pontoon top would stand 0.4 m over the rim.
  - Rule: legs = 0.6 × fill under a 3 m fill, 1.8 m from it. A 3 m shell gets 1.2 m legs, and the roof floats from 1.2 to 2.0 m (seal top 2.75 m, under the 3 m rim). A 2 m shell gets 0.6 m legs, floating from 0.6 to 1.0 m (seal top 1.75 m).
- The rolling ladder's length is the fill height, or the drop to the landed deck where that is longer. That is 1.4 m on a 2 m shell, where the 1 m fill would leave the foot hanging. Every storage tank keeps the fill height.
- Rolling ladder: the converter's shells are round(1.2 D), always over D from 3 m, so the tank rule ("fits across the roof at its highest") never fits one. The owner chose option A, "A: grating, as tanks". Option B, a converter-only short ladder (possible up to 7 m), was not taken.
- The converter holds liquid up to its full shell (its volume is π D²/4 · shell, unchanged). The roof stops at the storage tank's fill height, shell − 1 m. A level above that shows on the gauge only.
- Wind girder: the storage tank draws no girder apart from its top angle (its ring walkway is the girder on real tanks from 6 m). The converter's tank has neither ring walkway nor girder.

## 4. Layout rows that move (`layouts.txt`, `EquipmentLayoutGoldenTest`)

The liquid converter's layout revision rises from 2 to 3. Only the three liquid-converter rows change. The nozzle pipe blocks do not move.

| Converter | Box (x y z) | Shell cells | Interior cells | Pipe blocks | Revision |
|---|---|---|---|---|---|
| 1 m × 2 m | 6 3 3 (same) | 45 (same) | 0 | 4,0,3 4,1,3 (same) | 2 → 3 |
| 11 m × 13 m | 29 15 13 → 30 15 13 | 2230 → 2262 | 0 → 828 | 22,0,13 22,12,13 (same) | 2 → 3 |
| 20 m × 24 m | 47 27 22 → 48 26 22 | 5544 → 5549 | 0 → 6371 | 36,0,22 36,23,22 (same) | 2 → 3 |

- The box grows by one block on +x: the gauger's platform and its ladder on the tank's outer side. The 20 m converter loses a block of height: there is no cone and vent cap now. Its front, back and origin stay, so the slab, the Forge tank and its port, the transfer line, the cabinet and the nozzles keep their cells.
- The process tank's inside becomes open interior cells, as a storage tank's are. They collide up to the floating roof and pass light. Before, those cells were empty: the old tank's inside had no volume.
- A placed liquid converter is rebuilt to the new layout at its next load (`EquipmentRefresh`). Under 4 m it is rebuilt to the same cells, because the revision is the design's for every size. The new cells on +x must be free; if they are taken, the refresh refuses as it does for any layout change. The owner approves the moved rows.
- Pipe reflection counts (`pipe-reflections.csv`, the reviewed table): FLUID_CONVERTER NORMAL goes from 162, 48, 0, 0, 7768 to 136, 14, 0, 0, 21723, and LOW from 162, 48, 0, 0, 5256 to 136, 14, 0, 0, 17962. The cone roof's vent (its pipe and its weather cap) is gone from the 11 m and 20 m converters. The safety grating's bars, the ladders and the platform add body polygons.
- No saved format changes: no shape field, facts field, packet field or format number. `FORMATS.md` has no row to change. The node cell's `RoofLevel` was already written for converter cells.

## 5. Tests (measured)

- Selection: `node tools/merge-lane/affected.mjs select --since 569e0c808` after `testClasses compileFluidGameTestJava`. It picked 480 `test`, 6 `holdGates` and 39 `equipmentGates` classes; `columnGates` and the regression picked nothing.
  - `LanguageFilesTest` and `UnitTextTest` were left out (AGENTS.md, translations).
  - The selection also marks the GameTests and the campaign as due. They were not run (brief): they are the final lane's.
- First run, before the move to `FloatingRoofParts`: 3422 tests, 4 failures, all from this change:
  - `EquipmentLayoutGoldenTest`: the layout table (section 4).
  - `EquipmentPipeReflectionTest` FLUID_CONVERTER NORMAL and LOW: the reviewed counts (section 4).
  - `ProcessUnitTest.designsShareOnlyTheKit`: `ConverterDesign` named `TankDesign`. This led to `FloatingRoofParts`.
- Second run, the same selection, after the move, the table and the counts (production code changed, so the earlier passes did not stand):
  - `test`: 2998 tests in 479 classes, 0 failed.
  - `holdGates`: 60 tests in 10 classes, 0 failed.
  - `equipmentGates`: 364 tests in 38 classes, 0 failed.
  - Gradle: `--max-workers=4`, `-PtestForks=4`, load sets recorded under `tmp/converter-roof/loads-test2` (not saved to the lane's load map).
- The storage tank: its layout rows in the golden table do not move. The drawings' exported geometry of the 20 m × 12 m and 4 m × 4 m storage tanks, and of the 1 m and 3 m converters, is the same as before the change, value for value (measured; the drawings were made before the code moved to `FloatingRoofParts`, a move of code only).

## 6. Renders (drawn)

- Before and after: `tools/equipment-drawings/update.ps1 -Only FLUID_CONVERTER_SMALLEST,FLUID_CONVERTER,FLUID_CONVERTER_LARGEST,FLUID_CONVERTER_3M,FLUID_CONVERTER_4M,FLUID_CONVERTER_5M,FLOATING_ROOF_TANK,TANK_COMPACT`. Output in `tmp/equipment-drawings/converter-roof-before/` and `converter-roof-after/`.
- New scenes in `EngineeringExport.java`: `FLUID_CONVERTER_3M`, `_4M` and `_5M`, each at the constructor's shell (4, 5 and 6 m). They cover the boundary, the compact form and the first gauger's platform.
- The exporter now draws the client-drawn roof (and the rolling ladder where there is one) for every shape that has one, at half its level height, as it did for storage tanks. The converter's deck shows under the grating in the sheets.
- Textured views (`textured.py` with `equipment_shell.json`) are in `tmp/converter-roof/textured-before/` and `textured-after/`. The before/after sheet is `tmp/converter-roof/converter-floating-roof-before-after.png`: 3 m (unchanged), 4 m, 5 m and 11 m.
- Not seen in a game client. The deck's ride on the level, its collision and the glass's bands over the slab are read from the code, not watched. An in-game check is the owner's to start.

## 7. Open to the owner

- The moved layout rows (section 4).
- The legs rule on shells under 4 m (0.6 × fill), which the constructor's proportions never reach.
- A level above the storage tank's fill height (shell − 1 m) shows on the gauge but not on the roof.
