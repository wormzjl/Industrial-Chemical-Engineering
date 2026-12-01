# Rotating equipment and textures: R1, R3 and R7 as built

Batch `2026-12-01-equipment-visual-refinements`, sub-thread S2 of the batch's main session, branch
`claude/rotating-textures-0d964c` from ba0cf995e. Owner: "Do all the fixes as well" on `ROTATING_REVIEW.md`; this thread
holds R1 (wallpaper sprites), R3 (the generators' black windows) and R7 (the gearbox reads as a box).

## Summary

- R1: every tiled family sprite now carries only its surface finish. The features that repeated every metre (gearbox
  cover and ribs, crankcase door, flow arrows, cabinet door, conveyor cover and tread, fan door and drain, transformer
  band, guard rim, burner rings, turbine flange and boss) are gone from the tiles. Features the real part has once are
  placed once, each with its own material and sprite stretched over its face: one crankcase door per throw and one
  crosshead door per guide, a cabinet door on each cabinet's front, one flow arrow on the stirred reactor's bottom valve.
- R3: no black windows. The generator frame sprite is a neutral ribbed plate (it was a dark louvre panel with a label).
  The small generator's outer end discs are louvred (the cooling air's ends). The turbo generator is one long ribbed
  cylinder: the middle band is gone, the cooler box has louvred air ends, the HV terminal box underneath is plain.
- R7: the gearbox is a split casing: a finned lower casing, the bolted split flange (joint line and a bolt boss every
  250 mm), the upper cover with chamfers, a bolted inspection cover on top and a breather with its cap. Shafts, guards
  and ports are where they were.
- Geometry: R1 and R7 move no cell, port, nozzle or layout row (`EquipmentLayoutGoldenTest`). The generators' terminal
  boxes on -x (owner, "Move the box") move four large-generator rows' shell and interior counts, no box or port, only
  because the case is still on +x in this branch; GENERATOR's layout revision is 4 (Layout rows). Polygons: the gearbox
  gains 25 drawn polygons, the turbo generator loses 200; the rest are equal or fewer (table below).
- A tool defect found and fixed: the drawing export gave `textured.py` whole facets with one sprite stretched over each,
  not the game's tiling, so the textured views misstated every tiled sprite. The export now also writes the body tiled
  as the game tiles it (`Mesh.tiled`), and `textured.py` draws that. The sheets here use it, before and after.
- Open: the HV sign stays where the sign plan puts it (below, R3); no fan-housing door was placed (R1); not seen in a
  game client.

## R1: finish-only sprites, features placed once

`tools/pbr-textures/family_textures.py` writes them (sheet `sprites-before-after.png`).

| Sprite | Before (repeated every metre) | Now |
|---|---|---|
| `gearbox_casing` | split flange with bolts, tapered ribs, bolted cover | cast grain |
| `compressor_frame` | crankcase door with 12 nuts, parting line, foot rib | cast grain |
| `valve_body` (and `valve_body_bare`) | flow arrow and size boss every 0.5 m, parting line | cast grain |
| `turbine_casting` | heavy split flange with studs, jacking boss | smooth cast grain (the turbines' split flanges are drawn ledges) |
| `cabinet` | door, hinges, handle, louvres, nameplate | sheet grain |
| `conveyor` | 0.5 m plate grid, hinged cover, tread plate | sectional plate, one flange joint a metre |
| `fan_housing` | stiffener grid, inspection door, drain boss | stiffener grid (0.5 m) |
| `fan_guard` | expanded metal, rim band | expanded metal |
| `burner` | louvre band between bolted rings, black slots | register blades all over, gaps in shadow |
| `transformer` | fins, bolted top band | fins |
| `duct`, `intake_screen` | joints and hoops at their real spacing | unchanged (byte-equal) |
| `motor_*`, `pump_*` | checked: frame and fins stretched once, panels a large motor really has | unchanged |

New materials (appended to `Mesh.Material`, body paint; materials are never saved, no format moved), each in both shell
keys (`<name>`, `<name>_flat`), `EquipmentShellModel.SHEEN` and `ReflectionClass`; none comes from a mask-set material,
so no mask set changed:

| Material | Sprite | Finish | Placed |
|---|---|---|---|
| `COMPRESSOR_DOOR` | 64 x 64, once | cast | top face of each throw's crankcase cover and of each crosshead guide's door (`CompressorDesign`) |
| `CABINET_DOOR` | 64 x 64, once | paint | front of the electric still's control box (-x), the converter's cabinet (-z), the fluidized bed boiler's access doors (-x) |
| `VALVE_ARROW` | 128 x 64, once round and along (`Mesh.band`) | cast | the stirred reactor's bottom valve body: arrow down the line, facing -z, clear of the actuator |
| `GEARBOX_FINS`, `GEARBOX_FLANGE`, `GEARBOX_COVER` | see R7 | cast | the gearbox |

Valve arrows: placed only where the design fixes the line's flow direction. `ProcessUnit.valve` serves quench and
riser lines whose direction differs by caller; it and the slide, safety and switching valves keep the finish only
(real slide and safety valves carry no large cast arrow). The line devices' valves were already right: the control
valve's arrow is its own plate, and their bodies are `FLANGE` with a `VALVE_BODY` neck.

Not placed: an inspection door once per fan scroll (`ProcessUnit.scroll` is shared by every fan; its door can come with
a fan review). The soot-blower wall boxes and the desalter's relay box are too small or covered for a door and keep the
finish.

## R3: the generators

- Expected (cue): a generator frame with ribs or fins, louvres only where the cooling air enters or leaves, no black
  windows; the turbo stator one long cylinder with dished end shields, finned coolers on top, the exciter housing at the
  non-drive end, the HV terminal box underneath.
- What it was: the bands on the turbo stator were texture. `GENERATOR_PANEL` was a dark sprite (mean RGB 109, 118, 119)
  with two black louvre panels and a lightning label in every metre, on the stator, the coolers, the exciter and the
  terminal box; one geometric hoop sat in the stator's middle.
- Now: `generator_panel` is neutral (mean 236, so the body paint tints it as the motors), flat-bar ribs 250 mm apart.
  `generator()`: the outer end discs are `MOTOR_LOUVRE`. `turboGenerator()`: the middle hoop is gone (end rings stay at the
  end shields), the cooler box's ends (±z) are `MOTOR_LOUVRE`, its sides keep the panel and fins, the HV box is
  `MOTOR_PLAIN`. `largeGenerator()` keeps the large motor's body with the new panel (its louvres are its cooler's sides).
- The terminal box's side (owner, "Move the box", through the batch session; S1 moves each generator's service case to
  the generator's -x side at the shaft end): every generator's terminal box is on its -x side, so the feed from the case
  stays short.
  - Small (`generator()`): from the stator's top to its -x side, 0.1 m deep (inside the baseplate's width), at 0.3 L from
    the drive end as before; `terminalBox` is its outer face's centre.
  - Large (`largeGenerator()` through `largeMotor(..., -1)`): it draws no box; its `terminalBox` and frame point mirror to
    -x. The large motor keeps its box on +x.
  - Turbo (`turboGenerator()`): from under the stator at the exciter end to low on its -x side at the drive end (z from
    s1 - 0.06 L back by max(0.6 m, 0.15 L), y from y - 0.65 r to y - 0.15 r, its back in the stator, clear of the feet).
  - The case code (`MotorDesign`, `EquipmentServices`) is not touched. In this branch the post case still follows
    `terminalBox[2]` (K-A's code), so the turbo's case moves with its box: see Layout rows.
- The HV label: the sprite's repeated labels are gone; the one electricity sign is the sign plan's plate (S-A), on the
  coupling guard as before. A plate on the turbo's HV box was tried: the box sits under the stator, out of the eye's
  sight, so the plan fell back to a plate behind the exciter; that change was reverted. The small generator (250 kW) is
  low voltage and carries no electricity sign; the large one's terminal box is the service case's side (S1's).
- Sheet: `sheet-r3-generators.png` (small, turbo, large).

## R7: the gearbox

- Expected (cue): a split casing with fins and a breather; the shafts may not move (ports).
- Now (`GearboxDesign.build`): the lower casing from the foot to the flange, its long sides `GEARBOX_FINS` (vertical
  fins 125 mm apart), its ends and floor the casting; the split flange box with its edges `GEARBOX_FLANGE` (tiled 1 m
  along, stretched over its depth: joint line, bolt boss every 250 mm) and its rims the casting; the upper cover with
  its chamfers; the inspection cover with `GEARBOX_COVER` on its top face; the breather with a cap 2.2 times its stem.
  The housing's solid and volume boxes are as before.
- Sheet: `sheet-r7-gearbox.png` (front and back).

## Polygons

Polygons by scene, tiled as the game draws them (`Mesh.tiled`; drawing scenes at ba0cf995e and at the change; scenes not
listed are equal, among them both motors, the pump, the steam turbines, desalter, cabin heaters, grate boiler, batch
still):

| Scene | Before | After | Moved |
|---|---|---|---|
| GEARBOX | 320 | 345 | casing 122 to 118, fins 0 to 8, flange 0 to 10, cover 0 to 1, pipe (breather) 10 to 20 |
| GENERATOR_TURBO | 4,551 | 4,351 | motor plain 3,166 to 3,008 (middle hoop; the HV box on the side), panel 952 to 898, louvre 0 to 12 |
| GENERATOR_SMALL | 254 | 248 | panel 14 to 12, louvre 0 to 2, motor plain 80 to 74 (the box on the side) |
| COMPRESSOR | 3,264 | 3,256 | frame 474 to 462, door 0 to 4 |
| FLUIDIZED_BED_BOILER | 33,336 | 33,330 | cabinet 64 to 56, door 0 to 2 |
| BATCH_STILL_ELECTRIC_VAPOUR | 667 | 667 | cabinet 6 to 5, door 0 to 1 |
| STIRRED_REACTOR | 5,016 | 5,016 | valve body 14 to 2, arrow 0 to 12 |

Pinned counts (`pipe-reflections.csv`, body polygons without pipework unless named; bound: no row may grow), all lower:

| Kind | Normal: old, new | Low: old, new | Why |
|---|---|---|---|
| COMPRESSOR | 4,593, 4,567 | 4,253, 4,227 | the doors' faces are stretched, not tiled |
| STIRRED_REACTOR (other pipe polygons) | 43, 42 | 43, 42 | the valve body as one band |
| FLUID_CONVERTER | 21,723, 21,698 | 17,962, 17,937 | the cabinet's door face |
| GAS_CONVERTER | 21,445, 21,420 | 6,102, 6,077 | the cabinet's door face |
| FLUIDIZED_BED_BOILER | 54,020, 54,003 | 52,388, 52,371 | the access doors |

## Layout rows

GENERATOR's layout revision rises from 3 to 4 (`MotorDesign`'s Sizes, generator only; the motor keeps 3). Each of its 5
rows in `layouts.txt` takes revision 4. These 4 rows also move their cells, with the same box and terminal port.
They moved only because the case is still on +x in this branch: the FE feed from the case runs across the machine to
the -x terminal box (read in the code, not traced). The batch keeps one revision 4 with S1's case move and reruns the
table on the merged tree.

| Row (4-pole, `largeGenerator`) | Box | Shell/interior old | Shell/interior new |
|---|---|---|---|
| 10 MW | 5 4 5 | 65 / 3 | 66 / 2 |
| 20 MW | 5 5 6 | 107 / 3 | 108 / 2 |
| 200 MW | 7 8 9 | 297 / 64 | 301 / 61 |
| 400 MW | 8 8 11 | 402 / 104 | 405 / 101 |

The 0.75 kW row (small generator) keeps its cells. The table has no 2-pole turbo row, so the turbo's box and case moving
to the drive end moves no recorded row. In this branch the turbo's post case follows `terminalBox[2]` (K-A's case code,
not touched).

## Tests

Classes from `node tools/merge-lane/affected.mjs select` after `testClasses compileFluidGameTestJava`, less
`LanguageFilesTest` and `UnitTextTest`, with `-PlaneTests` and `tools/merge-lane/record.init.gradle`, `--max-workers=4`.
No GameTests, lane or campaign.

| Run | Since | Result |
|---|---|---|
| 1: R1, R7, R3 sprites and generator geometry | ba0cf995e (`test` 415, `holdGates` 5, `equipmentGates` 39 classes) | `test` 2,617 passed; `holdGates` 57 passed; `equipmentGates` 375, 10 failed: the pins above, all lower |
| 2: after the pins and the -x boxes | 607b12377 (`test` 395, `holdGates` 5, `equipmentGates` 39) | `test` 2,510 passed; `holdGates` 57 passed; `equipmentGates` 375, 1 failed: `EquipmentLayoutGoldenTest`, the generator rows above |
| 3: the layout revision and table | 2e75be04a (`test` 374, `holdGates` 5, `equipmentGates` 39) | `test` 2,373 passed; `holdGates` 57 passed; `equipmentGates` 375 passed, 0 failed |

Tests updated: `EquipmentTexturesTest` (the new sprites, two not square; 63 flat keys), `ReflectionClassTest` (finishes;
the relief set), `PaintTest` (body channel for the new materials), `pipe-reflections.csv`, `layouts.txt`.

## Tools

- `tools/pbr-textures/family_textures.py`: the finish-only sprites, the six placed sprites and `generator_panel`; a
  stretched sprite's relief is lit at a typical part's texel size (`SPRITES`' fourth field). Deterministic: a second run
  writes the same bytes.
- `tools/equipment-drawings/EngineeringExport.java`: writes `tiled` and `tiledReplaces` beside `polygons`;
  `textured.py` draws the tiled body. The engineering sheets keep the whole facets.
- READMEs: `tools/pbr-textures/README.md`, `tools/equipment-drawings/README.md`; code guide `equipment-geometry.md`.

## Sheets

In `<worktree>/tmp/rotating-textures/` (git-ignored), `textured.py --paint`, sprites tiled as in the game, before from
a scratch worktree at ba0cf995e with the same exporter:

- `sheet-r1-sprites.png`: compressor, steam turbine pedestal, grate boiler fan and conveyors, fluidized bed boiler
  conveyors, desalter transformer and still;
- `sheet-r3-generators.png`, `sheet-r7-gearbox.png`;
- `sprites-before-after.png`: the tiled sprites before and after, and the six placed sprites.
