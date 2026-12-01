# Pump shafts on a thin foundation (review)

Batch `2026-12-01-equipment-visual-refinements`, sub-thread "pump shafts". The owner saw every pump on a solid concrete block 0.5 to 1.2 m tall and asked "Some pump concrete support can be removed?"; shown three options, the owner chose "Lower shaft where it fits", then, on the numbers below, "A: only the 50 mm OH2 drops".

## Expected behaviour (physics first)

- A real horizontal process pump stands on a concrete foundation about 0.15 to 0.3 m over grade, a grout line of about 25 to 50 mm, and a fabricated steel baseplate; the pump's casing feet sit on short pedestals on the baseplate (from memory; a web search found no figure for the API 610 baseplate depth: about 150 to 250 mm for a drain-rim plate, about 100 mm for a channel plate under a small pump).
- A small OH2 (about a 200 mm impeller) then has its shaft about 0.6 to 0.8 m over grade. On the block grid a shaft stands on a cell centre: 0.5, 1.5 or 2.5 m. 0.5 m is the nearer, but it fits only where the casing's reach under its shaft and a thin stack fit in 0.5 m.

## What the code did

- Every pump's shaft was on the lowest cell centre whose casing cleared its baseplate on a minimum plinth; the plinth then rose to bring the baseplate up under the casing. The OH2's plate is a deep drain-rim plate, 0.2 + 0.1 di (0.22 to 0.27 m), on a 0.15 m minimum block, so every OH2 had its shaft at 1.5 m and a block 0.6 to 1.0 m tall. BB2, BB5, plunger, liquid ring and dry screw pumps follow the same pattern with their own minimum plinths.
- At a 0.5 m shaft the room under the casing for baseplate, grout and foundation (read from the code): OH2 50 mm at 5 m 0.256 m, 50 mm at 100 m 0.222, 100 mm 0.207, 200 mm 0.110, 300 mm 0.013, 350 to 400 mm and any 4-pole OH2 at 100 m below zero. BB2, BB5, plunger, liquid ring and dry screw: none (their casings alone reach more than 0.5 m under the shaft, or their deck under the shaft is less than 0.3 m). With today's deep plate, no pump fits; with a 0.1 m plate, only the 50 mm OH2 does. The owner chose option A on these numbers.

## The change

`PumpDesign.build` (OH2) and `PumpDesign.lowShaft`:

- Casing reach under the shaft: the scroll's bottom ((0.52 + 0.9)/2 di = 0.71 di) and its clearance to the baseplate's top (0.05 + 0.1 di): reach = 0.81 di + 0.05.
- The thin stack: `THIN_PLATE` 0.1 m (a channel baseplate), `THIN_GROUT` 0.025 m, `LEAST_FOUNDATION` 0.1 m.
- Rule: where 0.5 − reach − 0.1 − 0.025 ≥ 0.1, i.e. reach ≤ 0.275 m, i.e. di ≤ 0.2778 m, the shaft stands at 0.5 m on the thin plate and grout, and the foundation fills the rest (0.100 to 0.131 m). Else the old rule, unchanged in every expression (grout 0.04, deep plate, 0.15 m minimum block).
- di is the larger of 0.18 + 1.2 d and 60/(π n) √(2 g H). Only the 50 mm discharge has a least impeller under 0.2778 m (0.24 m; 100 mm: 0.30 m). Head limit: H ≤ (0.2778 π n / 60)² / 2g = **97.0 m at 2 poles (3000 rpm), 24.3 m at 4 poles (1500 rpm)**. On the constructor's head steps: up to 80 m at 2 poles, up to 20 m at 4. A base speed below the pole speed lowers the limit (larger impeller); no speed exceeds 3000 rpm (`Motor.MAXIMUM_RPM`).
- Note: the owner's words said "at 2 poles"; the same geometric rule also drops the 50 mm OH2 at 4 poles up to 20 m (the same casing, di 0.24 to 0.278 m). Veto it and the rule takes a pole condition.
- Layout revision of `PUMP` 3 → 4 (`rules/saves.md`: a moved cell or nozzle bumps it so placed pumps refresh).
- Javadoc: the class's "the constructor's Up lifts it onto a deck" is true: Up is the constructor's placement offset (±16 blocks) for every kind. A pump has no support (table) size; my earlier note "pumps have no Up" was wrong and is corrected here.

## Rule table

Shaft height and concrete top (the block's top, grout excluded) per form, computed from the code's expressions (`tmp/pump-shafts/table.py`). "Reach" is the OH2's casing reach under its shaft.

| Pump | Reach, m | Shaft before, m | Shaft after, m | Concrete top before, m | Concrete top after, m |
|---|---|---|---|---|---|
| OH2 smallest: 50 mm, 5 m, 2 poles | 0.244 | 1.5 | **0.5** | 0.99 | **0.13** |
| OH2 50 mm, 80 m, 2 poles (the last head step that drops) | 0.254 | 1.5 | **0.5** | 0.98 | **0.12** |
| OH2 50 mm, 100 m (the table's row; does not drop) | 0.278 | 1.5 | 1.5 | 0.95 | 0.95 |
| OH2 default drawing: 100 mm, 100 m | 0.293 | 1.5 | 1.5 | 0.94 | 0.94 |
| OH2 largest: 400 mm, 100 m | 0.585 | 1.5 | 1.5 | 0.61 | 0.61 |
| BB2 smallest 450 mm / largest 600 mm, 100 m | - | 1.5 | 1.5 | 0.30 | 0.30 |
| BB5 smallest: 50 mm, 600 m | - | 1.5 | 1.5 | 0.44 | 0.44 |
| BB5 hydrotreater: 250 mm, 2411 m | - | 1.5 | 1.5 | 0.47 | 0.47 |
| BB5 largest: 600 mm, 3000 m | - | 2.5 | 2.5 | 1.20 | 1.20 |
| Plunger PP-3 / PP-10 / PP-30 / PP-100 | - | 1.5 | 1.5 | 1.03 / 0.93 / 0.80 / 0.62 | unchanged |
| Liquid ring 150 / 1500 / 5000 | - | 1.5 | 1.5 | 0.76 / 0.54 / 0.26 | unchanged |
| Dry screw DS-100 / DS-650 / DS-2500 | - | 1.5 | 1.5 | 0.76 / 0.76 / 0.63 | unchanged |

The drawing export's polygon count of the dropped OH2 is the same before and after (1007, textured render).

## Driver

- A TEFC motor at grade (`MotorDesign.build`, support 0) has its shaft at 0.5 m up to 11 kW (r = 0.095 kW^¼ ≤ 0.18 m) and at 1.5 m from 15 kW. A pump that drops draws at most 8.0 kW (21.2 m³/h at 97 m, η 0.7), so its proposed motor (`Motor.ratingFor`, 20 % spare) is 11 kW or less and meets it at grade. `ProcessUnitTest.aSmallOh2StandsLowWhereItsMotorMeetsIt` checks it at every head step, at both pole counts.
- The same motor lifted on its 1 m machine table (support 1) has its shaft at 1.5 m: it no longer meets a pump at 0.5 m (the test checks this too). The player builds it at grade, or lifts the pump with the constructor's Up onto a 1 m deck.
- Gearboxes, steam turbines, engines and gas turbines have their shafts at 1.5 m or higher at grade; a pump at 0.5 m meets them only when lifted with Up. Steam turbines start at 55 kW, far above these pumps.

## Placed pumps after the refresh

A saved 50 mm OH2 at a head that now drops reads as stale (revision 3 ≠ 4) and `EquipmentRefresh` rebuilds it at its origin: the cells above the new top go, and its shaft, suction and discharge cells are one block lower, x and z unchanged. Its laid suction pipe (one block higher) and its discharge pipe (whose first block now has a free cell under it) no longer meet the nozzles, and the shaft block, still at the old height, no longer joins the pump. Its motor (an 11 kW or smaller motor, which had to be lifted on a 1 m table to meet the old 1.5 m shaft, or a 15 kW or larger motor at grade) stays at 1.5 m. The player rebuilds the motor at grade, moves the shaft block down one block and relays the two pipe stubs. The mod is unreleased; no compatibility work is done for it.

## Moved layout rows (for the owner's approval at the merge)

Every moved pump is a 50 mm OH2 at 2 poles to 97 m or 4 poles to 24 m. North-facing cells, from the drawing export's geometry (nozzle and shaft cells inside the box):

| Shape | Shaft cell before → after | Suction cell before → after | Discharge cell before → after |
|---|---|---|---|
| PUMP 0.05 m, 5 m, 2 poles | (0, 1, 1) → (0, 0, 1) | (0, 1, 0) → (0, 0, 0) | (0, 2, 0) → (0, 1, 0) |
| PUMP 0.05 m, 80 m, 2 poles | (0, 1, 1) → (0, 0, 1) | (0, 1, 0) → (0, 0, 0) | (0, 2, 0) → (0, 1, 0) |

Layout table (`src/test/resources/compat/layouts/layouts.txt`): every recorded pump row keeps its box, cells, stamp and pipes and moves from `revision 3` to `revision 4` (six rows). Two rows are new, both 50 mm OH2 at 2 poles: 5 m and 80 m, `box 1 2 2 | shell 4 | stamp 3f84f388481dcbe9 | pipes 0,0,-1 0,2,0`. Before the change these two shapes stood `box 1 3 2` with their pipe blocks at (0, 1, −1) and (0, 3, 0) (the 50 mm pump at 100 m, whose row stands, has the same box and pipes one cell to +x in its wider 3-block box). The box keeps its width and length; only its height drops by one block.

## Safety sign and service case

- The service case of the 50 mm OH2 stands, before and after, on its post on the baseplate, its centre 1.2 m over the baseplate's top (the K-A rule's deck branch): 2.45 m over grade before, 1.45 m after. The K-A gate covers the two new table rows.
- Its W018 sign moves from the coupling guard's side (centre 1.53 m up) to the service case's front (1.65 m up, eye height 1.62 m): the guard now stands 1 m lower. The sign plan (`EquipmentSigns`) is unchanged; its gate passes.

## Tests

Selection: `node tools/merge-lane/affected.mjs select --since 569e0c808` after `testClasses compileFluidGameTestJava`: `test` 374 of 684 classes, `holdGates` 5 of 11, `equipmentGates` 39 of 39, `columnGates` none. `LanguageFilesTest` and `UnitTextTest` left out (translation rule). One run with `-PlaneTests` and `record.init.gradle`, `--max-workers=4`.

- `test`: 373 classes, 2,373 tests, all pass.
- `holdGates`: 9 suites (5 classes with their nested ones), 57 tests, all pass.
- `equipmentGates`: 38 classes, 365 tests; 4 failed, each from the two new table rows: `EquipmentLayoutGoldenTest` (the table: updated), `EquipmentPipeReflectionTest` PUMP NORMAL and LOW (the counts summed over the table's pump rows: NORMAL [1424, 388, 0, 492] body 6391 → [1464, 460, 0, 588] body 7364; LOW [520, 108, 0, 0] body 4118 → [560, 132, 0, 0] body 4947), `NameplateTest` (the two low pumps have no plate: see F3). After the update, the three classes rerun alone: 60 tests, all pass. `ProcessUnitTest` (with the new `aSmallOh2StandsLowWhereItsMotorMeetsIt`), `EquipmentServicesTest`, `EquipmentSignsTest`, `EquipmentRefreshTest`, `EquipmentShapeCompatTest` and `ShapeRasterizerTest` passed in the first run.

## Renders

- Before: `tmp/equipment-drawings/pump-shafts-before/` (PUMP_OH2, PUMP_OH2_SMALLEST, PUMP_OH2_LOW_LIMIT, PUMP_OH2_LARGEST, PUMP_BB2, PUMP_BB5_SMALLEST, PUMP_BB5_HYDROTREATER, PUMP_BB5_LARGEST, PLUNGER_PUMP, PLUNGER_PUMP_LARGEST, LIQUID_RING_PUMP, DRY_SCREW_PUMP).
- After: `tmp/equipment-drawings/pump-shafts-after/` (the OH2 scenes and PUMP_BB2; the other forms are unchanged by construction).
- Textured: `tmp/pump-shafts/textured-before/`, `tmp/pump-shafts/textured-after/` (view .6, .35, −1).
- Before/after sheet: `tmp/pump-shafts/pump-shafts-before-after.png`.

## Findings

| # | Finding | Proposal |
|---|---|---|
| F1 | The drawing scene `PUMP_BB2` draws a 0.4 m discharge, which is an OH2 (`OH2_MAX` 0.4; a BB2 starts above it). The measured "BB2 0.65 m" block was the largest OH2's. | Move the scene to 0.45 m in a later drawings pass. |
| F2 | Real API 610 baseplate depth not verified (no free source found). | Owner may send a vendor GA drawing; the constants are one line each. |
| F3 | The two low pumps lose their nameplate: it stood on the tall block's face, and the low pump has no flat face 0.15 m tall (`Nameplate.SIZES` smallest 0.5 × 0.15 m; the search tries fixed heights). Recorded in `NameplateTest`'s no-plate list, as the smallest motor and flares are. | A Nameplate follow-up (it already has one for the flares): a smaller pump plate, or a plate on the coupling guard or the service case. Owner's choice. |
| F4 | The owner's words were "at 2 poles"; the geometric rule also drops the 50 mm OH2 at 4 poles to 20 m. | Keep (same casing), or add a pole condition. |
