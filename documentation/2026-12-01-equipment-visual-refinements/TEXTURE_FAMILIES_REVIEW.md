# Texture families review

Batch `2026-12-01-equipment-visual-refinements`, branch `claude/texture-families-782920` (sub-thread of the batch's main
session, from 6eda97943). Owner: "Various components on equipment needs to look at least slightly different from each
other", choice "dedicated textures", seven families picked; "reassign to existing" (concrete plinths, seal pots, stack
shells) not picked and left as it was.

## Summary

- Expected: each of the seven families draws with its own material and a relief sprite that reads as the component,
  painted by the channel its sites took before, so the player's paint still applies.
- Before: 907 call sites drew with six catch-all materials; ducts, conveyors, fans, burners, cabinets, the transformer,
  every gearbox, turbine pedestal, compressor frame and valve body shared `painted_machine` (16 x 16, plain grey) or the
  cladding and steelwork sprites (audit: `autocompact-700k-410f12/tmp/texture-audit/MATERIAL_ROLES.md`).
- Now: 239 call sites in 27 design files on 11 new materials and `TURBINE_CASTING`, each with its own sprite
  (`tools/pbr-textures/family_textures.py`). Geometry unchanged: 115 drawing scenes, 478,310 polygons before and after,
  every vertex equal; only the materials moved.
- No layout row moved (`EquipmentLayoutGoldenTest` passed). One pinned count moved: the reflective body polygons of
  `EquipmentPipeReflectionTest` fall on four kinds (ducts tile by 2 m and split fewer faces; table below). No mesh grew.
- Open: no in-game check (not asked); the conservator and tank cover take the transformer's fins (minor, below).

## The materials and sprites

All 64 x 64 for one metre, tiled (period 1), except `duct`. Painted sprites are neutral greys at mean 236
(`Paint.SPRITE_VALUE`), so `Paint.tint` shows the paint as on the sprites they replace; each comes with `_flat`,
`_flat_n` and `_flat_s` for shader packs (`EquipmentShellModel` swaps them as for the other relief sprites).

| Material | Paint | Sprite | What it shows | Finish |
|---|---|---|---|---|
| `DUCT` | body | `duct` 128 x 128, period 2 | bolted angle-flange joint (bolts 125 mm), folded standing seams 1 m apart, cross-broken panels | paint |
| `CONVEYOR` | body | `conveyor` | 0.5 m plates on external bolted flanges, tread plate, hinged inspection cover with handle | paint |
| `FAN_HOUSING` | body | `fan_housing` | flat-bar stiffeners in a 0.5 m grid, bolted inspection door with wing handle, drain boss | paint |
| `FAN_GUARD` | structure | `fan_guard` (mean 200) | expanded metal with dark holes, rolled rim band | none (as steelwork) |
| `BURNER` | body | `burner` | louvred register band (8 blades) between bolted heat-shield rings | paint |
| `CABINET` | body | `cabinet` | door in its frame gap, two hinges, handle and lock, louvre strip, nameplate | paint |
| `TRANSFORMER` | body | `transformer` | vertical cooling fins 125 mm apart, bolted top band | paint |
| `GEARBOX_CASING` | body | `gearbox_casing` | sand-cast grain, split flange with hex bolts (250 mm), tapered ribs, bolted inspection cover | cast |
| `TURBINE_CASTING` | body | `turbine_casting` (was `pump_casting`) | heavy split flange with close studs and nuts (125 mm), jacking boss | cast |
| `COMPRESSOR_FRAME` | body | `compressor_frame` | cast grain, crankcase door with a ring of 12 nuts, parting line, foot rib | cast |
| `VALVE_BODY` | body | `valve_body` | cast grain, parting line, raised flow arrow and size boss every 0.5 m | cast |
| `INTAKE_SCREEN` | none (line device) | `intake_screen` | stainless wedge-wire bars and slots, two hoop bands | steel |

Line devices are never painted: `fluid_device.json` binds `duct` to `duct_bare` (the hopper, the gas intake),
`valve_body` to `valve_body_bare` (blanketing, relief and pressure-relief valve bodies), each the same shading on
`equipment_machine`'s colour, and `intake_screen` itself. No weld seams in any sprite (`models-and-sfx`): joints are
bolted flanges, folded seams and cast parting lines; the brief's "scroll seam" is the bolted stiffener grid instead.

## Sites per family

| Family | Material | Sites | Kinds |
|---|---|---|---|
| 1 ducts, hoods, hoppers, chutes | `DUCT` | 57 | grate boiler (12), fluidized bed boiler (23, with its air heater casing), steam turbine train LP exhaust hood (8), hopper (4), gas intake (7), cyclone dust hopper and spout (3) |
| 2 conveyors, feeders, trolleys | `CONVEYOR` | 26 | grate boiler (10), fluidized bed boiler (11), fluidized bed gasifier screw feeders and gate barrels (4), fixed bed gasifier coal lock trolley (1) |
| 3 fan housings | `FAN_HOUSING`, `FAN_GUARD` | 11 + 4 | `ProcessUnit.scroll`'s default (every fan scroll: the boilers' ID and fuel fans), fuel fan bell, silencer and feet, grate boiler ID fan hub, gas turbine intake plenum; the engine radiator fan's shroud and grille |
| 4 burners | `BURNER` | 13 | `ProcessUnit.burners` (every fired heater), flare tip shield and rings, gas turbine combustor cans, FCC burner box, both boilers' start-up burners |
| 5 cabinets, transformer | `CABINET`, `TRANSFORMER` | 6 + 6 | converter cabinet and port box, batch still control box, fluidized bed boiler access door and soot-blower boxes, desalter relay box; desalter tank, cover, conservator, radiators and headers |
| 6 gearbox and bearing housings | `GEARBOX_CASING` | 22 | gearbox, cyclone airlock drive, gasifier ash lock and distributor drives, feeder drive, LP turbine gearbox, grate boiler conveyor bearings and gearboxes, fan bearing pedestals |
| 6 turbine casings and pedestals | `TURBINE_CASTING` | 32 | steam turbine casings' bare course, hoops, bearing barrels, pedestals, governor, steam chest linkage, trip valve spindle; LP nozzles and bearing standard; gas turbine lift eye and vane lever |
| 6 compressor frame | `COMPRESSOR_FRAME` | 18 | reciprocating compressor crankcase, covers, ribs, crosshead guides, cylinders, distance pieces |
| 6 valve bodies | `VALVE_BODY` | 30 | adsorber, coker slide gate and valve boxes, FCC slide valve, gasifier valves, boiler safety valves, control valve on a vertical line, hand valve, stirred reactor bottom valve, trip throttle valve, blanketing, relief and pressure-relief valve bodies |
| 7 intake screens | `INTAKE_SCREEN` | 14 | water intake (bell, cage, bars, tee, rings, basket) |

Where the audit's family counts differ (it counted contiguous runs):

- Structural members inside a family's run stay `STEELWORK`: legs, trestle beams, stiffener posts, the motor stool and
  its legs, ram guides and pedestals, the gas turbine's box supports and oil pack skid, the desalter's skid, lugs and
  conservator legs (18 sites). They are the structure the component stands on; moving them would also have needed
  structure-paint twins of the new materials.
- Bearings and gearboxes in the conveyor and fan runs take `GEARBOX_CASING`, not the conveyor or fan sprite (8 sites).
- The grate boiler's ID fan outlet ducts take `DUCT`; its stack and stack base stay `CLADDING` (stack shells not picked).
- The fluidized bed boiler's rotary valve under the fly-ash hopper and the gasifier valve operators stay `MACHINE`, as the
  cyclone's airlock does. `ProcessUnit.bracket`'s default (`MACHINE`) has no caller and stays.
- `MACHINE` keeps the other cast casings: pump, engine and turbocharger bodies, ejectors, coker spools, nozzle hubs.

## Plumbing

- `Mesh.Material`: the 11 new constants, appended (materials are never saved: no format, `FORMATS.md` unchanged).
  `TURBINE_CASTING`'s javadoc names its new sites.
- `equipment_shell.json`: the 11 keys and their `_flat`; `turbine_casting` and `turbine_casting_flat` bound to the new
  sprite. `fluid_device.json`: `duct`, `valve_body`, `intake_screen`.
- Mask sets: `FAN_GUARD`, split from `STEELWORK`, joins every set `STEELWORK` is in (`EquipmentServices.MOUNT`,
  `InstrumentWiring.SKIN` and its concealed set, `ServiceSurface.support`). The other new materials come from `MACHINE`
  and `CLADDING`, which no mask set holds, so no set changed for them. The air cooler's leg search (`STEELWORK` only)
  does not meet a guard.
- Client: `EquipmentShellModel.SHEEN` takes every material split from `MACHINE` or `CLADDING`; `ReflectionClass` gives
  the painted ones `PAINT`, the castings `CAST`, the screen `STEEL`, the guard none (as steelwork). `PipeSurface` and
  `ExchangerPipeSupportModel` need nothing. `Mesh.add`'s unpainted-steelwork switch: the only drawing that sets it (the gas
  turbine) has no guard, so it maps `STEELWORK` alone, as before.
- `ProcessUnit.scroll`'s default is `FAN_HOUSING` (its callers are the fans; the pumps pass their own castings).
- `tools/equipment-drawings/rendering.py` draws `FAN_GUARD` in the steelwork colour, so the engineering sheets are unchanged.

## Period and polygons

The ducts first took period 1. A face's texture tiles are split where they cross a tile edge, and the cladding the large
ducts were drawn with tiles by 2 m: at 1 m the reflective body polygons grew (`EquipmentPipeReflectionTest`'s pins: steam
turbine 12,268 to 12,388 normal and 10,852 to 10,956 low, fluidized bed boiler 57,129 to 60,162 and 55,497 to 58,530, grate
boiler 29,398 to 29,771). `DUCT` now tiles by 2 m (a 128 px sprite, 64 px a metre as the others), whose tile edges are a
subset of both the 1 m and the 2 m edges, so no face splits more than before, and the ducts drawn from `MACHINE` (1 m)
split less. Every other family keeps the period of the material it left (1 m). The pins (`pipe-reflections.csv`, the
body polygons without pipework; pipe, fitting, clad and other pipe polygons unchanged):

| Kind | Normal: old, new | Low: old, new | Bound |
|---|---|---|---|
| STEAM_TURBINE | 12,268, 11,412 | 10,852, 10,110 | no row may grow |
| CYCLONE | 8,554, 8,485 | 8,090, 8,021 | no row may grow |
| FLUIDIZED_BED_BOILER | 57,129, 54,020 | 55,497, 52,388 | no row may grow |
| GRATE_BOILER | 29,398, 28,506 | 29,126, 28,234 | no row may grow |

## Drawings and sheets

- `textured.py --paint` (tracked): tints each painted material's sprite by its channel as the block tint does, channels
  read from `Mesh.Material`, colours from `Paint.DEFAULT` (or given).
- Exports: `tmp/equipment-drawings/tf-before/` and `tf-after/` (32 kinds and devices, 115 scenes); `tf-after-duct/` the
  duct scenes again at period 2.
- Sheets, before | after with the default paint, cropped to a 4 m window on each family:
  `tmp/texture-families/sheet-{ducts,conveyors,fans,burners,cabinets,castings,screens}.png`; sprite tiles
  `tmp/texture-families/sprites-sheet.png`.
- Seen on the sheets: ducts show their flange rows and seams; the conveyor and fan housings their panels, covers and
  doors; burners their louvre bands; cabinets their doors and louvres; the transformer its fins (the cover and conservator
  take them too: a plain-tank sprite would need a twelfth material); gearbox, steam turbine and compressor read as three
  different castings; the screens as wedge wire.

## Tests

Classes from `node tools/merge-lane/affected.mjs select --since 6eda97943` after `testClasses compileFluidGameTestJava`
(641 picks), less `LanguageFilesTest` and `UnitTextTest` (translation commit), with `-PlaneTests` and
`tools/merge-lane/record.init.gradle`, `--max-workers=4`. No GameTests, lane or campaign (the selection called the
GameTests due; not run, as the brief says).

| Run | Result |
|---|---|
| 1: `test`, `holdGates`, `equipmentGates`, all picks | `test` 2,617 passed; `holdGates` 57 passed; `equipmentGates` 375, 6 failed: `EquipmentPipeReflectionTest`'s body counts grew (ducts at period 1) |
| 2: after `DUCT` period 2, the 38 `equipmentGates` classes and `EquipmentTexturesTest`, `ReflectionClassTest` (what the period and the 128 px sprite reach) | texture tests passed; `equipmentGates` 375, 8 failed: the same pins, now lower (table above) |
| 3: `EquipmentPipeReflectionTest` after the pins | 51 passed |

Tests updated: `PaintTest` (the new channels), `ReflectionClassTest` (finishes; the relief set; 25 plain materials, the
turbine casting left the pump sprite), `EquipmentTexturesTest` (the families' maps and neutral greys; 56 flat keys),
`pipe-reflections.csv` (four kinds, lower).

## Findings

| # | Finding | State |
|---|---|---|
| 1 | Ducts at period 1 split the cladding ducts' faces (+3,033 body polygons on the fluidized bed boiler) | fixed: `DUCT` period 2 |
| 2 | The transformer's cover and conservator show the tank's fins | open, minor; a plain tank-top material would fix it |
| 3 | The gas turbine's `TURBINE_CASTING` fittings (oil pack base, bosses) now show the turbine flange sprite instead of the pump casting | intended (turbine castings stop looking like pumps) |
| 4 | Former cladding ducts take the paint finish instead of the cladding finish (shader packs and the satin pass) | intended: they are painted sheet metal |
| 5 | The 1-block hopper and gas intake show part of the 2 m duct panel (flange or seam where it falls), plainer than the old noisy machine tile | open, minor; a 1 m line-device copy would need its own material |
