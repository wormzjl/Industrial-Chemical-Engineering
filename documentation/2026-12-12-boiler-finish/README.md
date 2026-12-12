# 2026-12-12 boiler finish: the shell boiler's burner

The owner's report on the fuel-fired shell boiler's burner (a screenshot of its fan box): "this texture look stupid", then
"what's the job of the motor here", "where's intake" and "see what does it looks like irl and try better". The burner is
redrawn as a real monoblock burner; the owner picked the red enamel colourway ("Burner red") and said "merge when done".

Status: merged into main as 0.43.3 on 2026-12-12 with `2026-12-12-dcs-boiler-lines` (final lane at `373423754`: tests 2305 passed, the campaign's holds as the 0.43.2 lane's, GameTests 191 of 192, the one failure a neighbour's dropped fitting in `RegistryFirstGameTests`' drop check, fixed at `8be822cf0` and its class's 12 GameTests passed), branch `claude/boiler-finish` from `main` at `95de8d5ef` (0.43.2).

## Expected behaviour and what the code did

- A packaged fire-tube boiler burning oil or gas carries a monoblock forced-draught burner on its front door. Its cues
  (photographs of industrial monoblock burners on Wikimedia Commons, maker's manuals of Riello and Weishaupt burners): a cast
  fan housing in the maker's colour (mostly red), its edges rounded; a round air inlet with a guard and an air damper behind
  it; the fan's motor bolted on the housing; the blast tube from the housing into the door, bolted to it by a mounting plate;
  the oil train (pump, solenoid valves, regulator) beside it.
- `ShellBoilerDesign.fuelFront` drew a box in `BURNER`, the striped register sprite made for the round burner registers of the
  vertical heaters (it reads as horizontal bands), with four steelwork bars across its closed front as the "intake". The
  hot-surface sign (W017) stood over those bars on the middle sizes, and on the motor's flank on others.
- The motor drives the combustion-air fan: the boiler's firing needs that air. It draws no power in the game (no power
  socket on a shell boiler); its job is only drawn.

## The change (`fe6987dfd`)

- The housing (`ShellBoilerDesign.housing`): a box whose four edges along x are rounded (radius at most 0.45 of its depth, 0.3
  of its height, and clear of the fuel line's flange), four facets a round, in the new material `BURNER_CASING`: red enamel
  #B8322A, never painted (`tools/pbr-textures/family_textures.py`, `burner_casing`: smooth cast grain only; `ReflectionClass.
  PAINT`, `EquipmentShellModel.SHEEN`). The heaters' `BURNER` sprite is unchanged.
- The air inlet: a ring round a dark mouth behind the expanded-metal guard (`FAN_GUARD`), in the upper half of the face away
  from the boiler. Where the housing is tall enough for both, the inlet leaves a sign plate's room under it.
- The motor stays on the +x flank, its axis across the firing direction. On the photographed burners the motor sits on the
  face away from the boiler; here the door stands only 0.6 to 0.75 m in from the boiler's front cells, so a motor there
  (0.44 m long on the middle size) would leave the boiler's cells.
- The blast tube in `MACHINE` from the housing to the door, ending in its mounting plate (1.7 times the tube's radius).
- Sign plates keep clear of the parts a design names (`ProcessUnit.signClear`, added to `EquipmentSigns.Builder.keepOut`): the
  burner's inlet and its motor. The burner is the hot-surface sign's part (`u.hazard`): the plate stands under the inlet on
  the middle (2.0 m) and largest (3.8 m) boilers; the smallest (1.2 m) housing is too short for both, and its plate goes on
  the door above the burner (the unit's own rule).
- No solid, nozzle or cell moved: the burner's solid box and the fuel train are unchanged.
- Cost: +41 polygons a fuel-fired boiler (2364 to 2405 on the middle size, 2390 to 2431 on the largest): `BURNER_CASING`
  +58, `MACHINE` +25, `FAN_GUARD` and `OPENING` +1 each, `BURNER` -20, `STEELWORK` -24.

## Verification

- Renders: `tools/equipment-drawings` for `SHELL_BOILER_FUEL_VALVES`, `SHELL_BOILER_LARGEST_FUEL` and `SHELL_BOILER_SMALLEST`,
  textured with the game's sprites and the test world's paint (`tmp/boiler-finish/`, not tracked); before and after under
  the same cameras, and a body-paint against red option sheet the owner chose from.
- `family_textures.py` writes the existing sprites byte for byte; the new set is `burner_casing.png`, `_flat`, `_flat_n`,
  `_flat_s`, its mean #B8322A.
- Selected tests (`affected.mjs select --since 95de8d5ef` at `fe6987dfd`, no FULL line): `test` 579 classes, 3712 tests, one
  failure, `DeterministicMathSourceTest` (the housing's rounds used `Math.sin` and `cos`); `holdGates` 50 tests and
  `equipmentGates` 48 classes, 449 tests, all passed (`EquipmentLayoutGoldenTest` and the sign plan unchanged). After the
  fix (`f85d7689f`), `select --since fe6987dfd`: `test` 441 classes, 3037 tests, `holdGates` 50, `equipmentGates` 44
  classes, 434 tests, all passed. The GameTest step (named for `EquipmentSigns` and `ShellBoilerDesign`) is the final
  lane's.
- Code guide: `equipment-designs.md` (the shell boiler's burner), `equipment-geometry.md` (the signs' kept-clear parts, the
  family list), `client-rendering.md` (sheen).
- Tutorial: no change (no step names the burner's look).

## History

- 2026-12-12: real monoblock burners studied; the burner redrawn with its sign rule and the red `BURNER_CASING` material after
  the owner's pick (`fe6987dfd`); selected tests, the housing's rounds through `DeterministicMath` (`f85d7689f`), selected
  tests again, all passed.
- 2026-12-12: merged with `2026-12-12-dcs-boiler-lines` for 0.43.3 (`9aa370f56`, the owner: "merge when done"); final lane at `373423754`: tests 2305 passed, the campaign's holds as the 0.43.2 lane's, GameTests 191 of 192, the one failure a neighbour's dropped fitting in `RegistryFirstGameTests`' drop check, fixed at `8be822cf0` and its class's 12 GameTests passed; merged into main as 0.43.3.
