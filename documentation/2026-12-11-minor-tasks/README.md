# 2026-12-11 minor tasks

The owner's list of seven minor tasks after 0.43.1, sorted and done or answered (owner, 2026-12-11):

1. "Boiler need operating sound"
2. "Port indicator for boiler and water cooler"
3. "Data cable should connect to all equipment in the test world"
4. "Stack fume animation shader for boiler"
5. "Water cooler does not emit clouds in the test world when stable -why?"
6. "Make test world default color a bit more metallic"
7. "building a column without water in its package lead to crash?"

"Water cooler" is the cooling tower. The test world places two fuel-fired shell boilers (`SHELL_BOILER`, heater `FUEL`,
methane) and one induced-draft tower of three 12 m cells; no grate, fluidized-bed or kettle boiler. Items 1, 2 and 4 cover
every shell boiler heater; the other boiler kinds are not touched.

Status: merged into main as 0.43.2 on 2026-12-12 with three other batches (final lane passed at `3d3c23022`), branch `claude/gifted-cerf-ab08bf` from `main` at `58c15db6c` (0.43.1), through `claude/four-batch-merge`. Class: DEFECT and small features; no saved format, schema or layout change; no physics change.

## Answers and changes, by item

### Diagnoses first

**Item 5, the tower's plume (answered; no code change).**

- Physics: a wet tower's white plume is condensed water. It shows where the mixing line between the exhaust and the ambient
  air crosses the saturation curve. A warm, nearly saturated exhaust in warm, half-dry air stays under the curve: no plume.
  Plumes belong to cool or humid weather. The shader batch's plan said the same (`2026-11-10-custom-shader-system`, plan
  section 2: none at 25 °C and 50 %), and the owner chose X2 A on 2026-11-10: the plume follows the mixing line in the
  biome's air.
- The code: `Displays.towerPlume` publishes the fill's exhaust (`TowerTransfer.exhaust`); `FxSources.TowerSource` draws a
  plume only where `PlumeModel.visible` (`FxPlume.visibleEnd`) finds liquid water on the mixing line against
  `FxAmbient.at` (the biome's temperature and downfall, less at night and in rain).
- The test world is a superflat plains world: 25 °C and 54 % by day, 20 °C by night, 22 °C and 91 % in rain.
- Measured (new `FxPlumeTest.theTestWorldTowerShowsNoPlumeInDryPlainsAir`, the tower at its stored loaded steady point:
  822.9 kg/s back at 307.95 K, fans at 0.765 holding 298.15 K): the exhaust leaves at 29.3 °C and 96.8 % of saturation;
  the most liquid water on its mixing line is -0.82 g/kg by day and by night (none), +0.24 g/kg on a rainy night (faint).
- Candidate, not checked in a run: during the start the condenser's first load sends hotter water to the fill before the
  fans catch up, and a hotter exhaust can cross the curve; that would be a plume before the plant settles.
- Options for the owner (none built):
  - A: leave it (the physics, X2 A). The plume shows in rain at night, in cool biomes and in winter-like ambients.
  - B: let the fill's exhaust leave saturated, as plume practice assumes (Merkel's exit air), at the same enthalpy: a
    display-only change of `TowerTransfer.exhaust`. In dry plains air the mixing line then only touches the curve at the
    exit (0.00 g/kg: no plume to speak of); in rain, day or night, a faint to light plume; more in cool biomes.
  - C: the plan's "faint haze over a tower" (section 2), which `TowerSource` lacks: a heat shimmer over the fan stacks, as
    the heater stacks have, whatever the weather.
  - D: a cooler biome for the test world's preset (every effect and the grass colour change with it).
  - Proposal: A with C. Keep the mixing-line plume, which is the physics and X2 A, and add the haze over the fan stacks
    that the decided plan already promised. C's strength is a visual choice the physics does not set (the exhaust is
    only about 4 K over the air), so it waits for the owner's word.

**Item 7, a column without water in its package (answered; no crash found, no code change).**

- None of the shipped material packages names Water (`refinery`, `tjl20`, `tjl20_nitrogen`): every column ever built,
  the test world's included, is on a package without water. Water reaches a column by three routes, each read in the code:
  - the world's axis always ends in Water (`FluidThermodynamics.components`; `WorldTopologyLedger`'s basis check), so every
    `indexOf(Water)` in `ColumnOperation` finds it;
  - the cubic's water comes from the catalog's water view (`MaterialCatalog.withWater`), and `ColumnSolve.run` picks the wet
    or dry list (`ColumnWater.onAxis`);
  - V3's steam and free water use V3's own water properties (`V3WaterProperties`), not a package compound;
    `V3PengRobinsonSession` passes -1 for "no water trial".
- Paths checked (a subagent, Opus high, by reading; I checked its claims on the package files): the sheet's column run,
  Save design, templates and import, the built design's operating point, the start, the worker's solve (a throw there becomes
  a refused solve, never a crash), the server's table reads, the displays. The four it left unread I scanned for Water and
  component-index lookups: `CalculatorColumn` and `OperationColumn` (client, where a throw would crash the game: only
  labels), `AssemblyService.start` and `FluidWorldAuthority.startColumn` (none; both catch an `IllegalArgumentException`).
- Crash files searched: the main checkout's `run/` and its subfolders (the MCP client's, the review world's, the GameTest
  worlds'), every worktree's `run*` folders, and `hs_err_pid*` files: none since 2026-12-04.
- Only a datapack whose package names Water could break a world: the saved compound lists refuse it
  (`FluidCheckpointCodec`, about line 220), so the world does not load.
- Needed from the owner to go further: the step (sheet Run, Save design, Send to block, constructor import, Build, Check
  parts, Start, the Operation page), what happened (a crash report, a refused world, or `NOT READY` / `SOLVE_REFUSED`),
  whether a custom datapack was loaded, the feed, and the `latest.log` lines. No crash report exists in the main checkout's
  `run/` (searched 2026-12-11).

### Test world

**Item 3, data cables to every unit (fixed).** The monitoring station cabled a hand list: the column, the heaters, the
exchangers but the coolers, condensers and trims, the desalter, and the charge and wash pumps with their motors. The
boilers, the tower, the circulation pump, the column's pumps and motors, the coolers and the condensers of 0.43.0 and earlier
had no cable to the station.
- `YardStation.units()` now takes the column, then every placed unit whose shape has a data socket
  (`ShapeRasterizer.services(shape).data()`), but a drum the built column holds (it has no socket of its own:
  `ControlHosts.columnPart`; a sensor fitted on it brings its connector, cabled as the sensor's).
- The motors' power-cable ends stay reserved (`startPowerEnds`); the other powered units take their FE from a creative
  source beside their terminal box, off their data lead, so no power cable crosses the new runs.
- `ControlYardGameTests.theStationsReadThePlant` asserts that every unit's bound data socket is on the station's cable and
  that the boilers, the tower and the circulation pump have one.

Items 3 and 6 reach a new test world only: the plant and the yard are built once, in a fresh world of the preset (a world
whose flag says built gets none), and a shell keeps the paint it was built with.

**Item 6, a more metallic default paint (done).** The test world's body paint (`ColumnTestWorld.EQUIPMENT_PAINT`) goes from a
warm pale ivory, #E4E4DA, to a cool light silver, #C9CBCA, between it and RAL 9006 white aluminium (#A1A1A0), the usual
silver of plant vessels. The finish is not a paint's: every paint has the satin class (`ReflectionClass.PAINT`), so the
colour is the lever; a darker, neutral body shows the sheen's highlight more. Structure steel (#A6ADAE) and pipe paint stay.

### Boiler and tower

**Item 4, the boiler's stack fume (fixed).** The shell boiler marks its stack's mouth (`stack_top_0`) and the steam
batch built the stack's read (`BoilerHeaters.flue`), but nothing published it: its build review says "built and tested but not
yet wired to the stack's smoke display".
- `Displays.flued` and `heaterFlue` take a fuel- or grate-fired shell boiler: its last cycle's firing share, its stack at 60 K
  over the drum (`BoilerHeaters.STACK_APPROACH`), its flue gas and water, its fuel's phase. The heater flue's effects follow:
  heat haze while it fires, a white plume by the mixing line, grey smoke for a grate.
- `FluidWorldAuthority` keeps the boilers' heaters (`boilerHeaters`) for this read.
- The client watch (`CellWatch`) now takes a shape predicate, so `ProcessStates` watches a fired shell boiler and never an
  electric one (it has no stack; it would have held a watch slot and been asked for again every second).
- What the test world shows: its boilers burn methane, so the stack shows the heat haze only. A gas stack near 240 °C has
  no white plume in plains air, and gas burns without smoke (`BoilerHeaters.flue` reports a fuel burner's fuel as gas).

**Item 1, the boiler's operating sound (done).** A boiler drum is a cut unit, in no island's members, so the island noise
never reached it. `FluidWorldAuthority.publishNoise` now adds, for each fired shell boiler near a listener, as for a fired
heater: the burner's roar (`burner_roar`) by the heat released, 30 + 10 log10 Q (100 dB at 10 MW), and the forced-draught fan
(`fan_whoosh`) by the firing over the rating. A grate-fired boiler's fire plays the still's firebox loop (`fire_draught`,
new `Noise.Kind.FIRE`, the last ordinal; a display packet, no protocol number). Existing assets only: no new sound, so no
candidate round.

**Item 2, port indicators on the boiler and the tower (done).** The flange ring, arrow and label of the desalter's and the
bypassed exchanger's connections (`ConnectionMarkers`), on the placement ghost and on the line tool:
- shell boiler: Feedwater in, Steam out, Blowdown out, Fuel in (a fuel-fired one);
- cooling tower of either draught: Warm water in, Cold water out, Makeup water in, Blowdown out.
- New `UtilityPlantPorts` (ids, roles, colours: water cyan, steam pale grey, warm water red, fuel the desalter's oil amber,
  blowdown khaki); `ConnectionMarkers.of`, `PipeLayingClient.exchangerNozzle` and `marked`; seven `en_us.json` keys under
  `gui.icheme.fluid.overview.utility.`. No geometry change.

## History

- 2026-12-11: sorted the seven items, diagnosed items 5 and 7 first (item 7 by a subagent, Opus high, reading only); built
  items 1, 2, 3, 4 and 6 (`81b2a7923`); selected tests green and the control-yard GameTests 15 of 15.
- 2026-12-11: final lane passed at `3d3c23022` in the four-batch merge (tests 2998 passed, GameTests 190 of 190, campaign
  cold 16 of 18, bundled 14 of 14, coking 30 of 36 clean, the same held seeds and counters as the last stored lane).
- 2026-12-12: merged into main as 0.43.2 (owner's choice) with the heater ring header, boiler one pressure, nozzle neck gates and minor tasks batches.

## Decisions (mine, open to the owner's veto)

- D1: item 5 is an answer with options A to D; nothing built (the physics, X2 A).
- D2: item 7 is an answer; no guard written without a reproduced crash.
- D3: item 3 cables every unit with a data socket, not a list of kinds, so a unit added later is cabled too.
- D4: item 6 colour #C9CBCA; the finish class untouched (it is every world's).
- D5: item 4 wires the existing flue read; the fuel burner's fuel stays "gas" for the smoke (an oil-fired boiler shows no
  smoke yet: open item).
- D6: item 1 reuses `burner_roar`, `fan_whoosh` and `fire_draught` at the fired heater's laws; the sound sits at the boiler's
  fluid cell.
- D7: item 2 labels in full words; one key for both blowdowns.

## Verification

- Code commit `81b2a7923`. `affected.mjs select --since 58c15db6c`: 774 PICK lines, no FULL. Run all but `LanguageFilesTest`
  and `UnitTextTest` (they wait for the translation commit), at 4 workers: `test` 536 classes, 3352 tests; `holdGates` 56
  tests; `equipmentGates` 23 classes, 207 tests; no failure, no error. Logs in `tmp/minor-tasks/` (not tracked).
- `FxPlumeTest.theTestWorldTowerShowsNoPlumeInDryPlainsAir` (item 5), measured: fill out 298.15 K, dry air 800.4 kg/s,
  exhaust 29.30 °C at 96.8 % of saturation (w 0.02526). The most liquid water on the mixing line: -0.82 g/kg by day and
  by night (the exhaust end governs), +0.24 g/kg on a rainy night (a faint plume); a saturated exhaust by day: 0.00.
- `runReviewWorldServer -PreviewBatch=review-control-yard` (item 3): all 15 required tests passed. The station's cable
  joins 38 sockets over 569 cells (21 sockets over 454 cells on main, the heater-gap verify's run); the motors' 7 power
  cables laid and the plant's start ended done beside it; every unit's socket on the station's cable.
- `UtilityPlantPortsTest` again after adding the test world's three-cell tower bank: 3 of 3.
- Wired, not exercised in a run: the boiler branch of `Displays.heaterFlue` and the boiler loop of `publishNoise` (their
  parts are tested: `BoilerHeaters.flue` in the steam batch, `boilerNoise` and the stack mark here). Not run: the
  shell-boiler and cooling-tower fluid GameTests (they check no display), the final lane (merge preparation is the owner's
  call). Nothing seen in a client.
- No drawings rendered: the port marks, the haze and the sounds are client overlays and effects, which the equipment
  drawings do not draw, and the drawings take no paint (`EngineeringExport` has no paint input). These wait for the in-game
  look.
- Code guide: `effects.md`, `runtime-presentation.md`, `steam-generation.md` (the boiler's sound and stack), `pipe-laying.md`, `client-rendering.md` (`UtilityPlantPorts`), `wired-control-power.md`, `verification.md` (the station's cable, the paint), `README.md` (the package count).
- Tutorial: no change.

## Open items

- An in-game look, offered to the owner (not started): the boiler's haze and sound, the port marks with the line tool and the
  ghost, the paint, the station's cable to every unit.
- Item 5's options A to D, and item 7's steps from the owner.
- An oil-fired boiler's smoke (D5).
- Translations of the seven new keys: the translation commit before a merge.

## Files

- `runtime/fluid/FluidWorldAuthority` (boiler noise, `boilerHeaters`), `Displays` (boiler flue), `Noise` (`FIRE`)
- `client/fx/state/CellWatch`, `ProcessStates`; `client/fx/sound/FxSounds`; `client/ConnectionMarkers`, `PipeLayingClient`
- `science/equipment/UtilityPlantPorts` (new)
- `testworld/YardStation`, `ColumnTestWorld`
- `assets/icheme/lang/en_us.json` (seven keys)
- Tests: `FxPlumeTest`, `NoiseTest`, `FluidPacketCodecTest` (level step 3 dB for the 14 kinds), `EffectMarksTest`,
  `UtilityPlantPortsTest` (new), `ControlYardGameTests`
