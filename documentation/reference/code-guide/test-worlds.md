# The test worlds: two world types that build and start plants

Up: [code guide](README.md). The control yard's stations and examples: [wired-control-power.md](wired-control-power.md#the-column-test-worlds-control-yard). The reactors: [trickle-bed.md](trickle-bed.md). The gas purifier and the cut units: [runtime-units.md](runtime-units.md). The Gradle tasks that run the review worlds: [verification.md](verification.md).

## Read this when

- You change what a test world builds, its layout, a unit's set points or a step of a start.
- A start stops (`hydro_unit_start … not reached`, `reaction_test_world unit=… start stopped`, `Column test plant: its settings stopped at …`), or a station's cable leaves a socket out.
- You add a hydroprocessing unit, a control on one, or a review GameTest for one.
- `HydroDieselUnitTest`, `HydroResidueUnitTest` or `HydroCrackerUnitTest` says that a stored case or a size is stale.

## What it does

The mod ships two world types. A player picks one in Create World, World Type (`runClient` or a released jar; `data/minecraft/tags/worldgen/world_preset/normal.json` lists both). Each is a superflat creative world with a fixed noon, no weather and no mob spawning (`ColumnTestWorld.setUp`). At its first load the server builds plants in it from code. The column world puts every setting in at once and its plants come up by themselves; the reaction world still starts its units as a crew would, step by step. Either way the code queues a player's edits and reads published state, and nothing solves on the tick.

| World type | Preset | Entry class | What stands |
|---|---|---|---|
| IChemE column test | `icheme:column_test` | `ColumnTestWorld` | The crude unit with its utilities, the vacuum unit east of it, the control yard north of the spawn |
| IChemE reaction test | `icheme:reaction_test` | `ReactionTestWorld` | Three hydroprocessing units in a row south of the spawn: U-300 (diesel hydrotreater), U-400 (residue hydrotreater), U-500 (two-stage hydrocracker) |

The two worlds share the plant builder, the column rig, the cable planner and the chunk ledger. Nothing passes between them: the reaction world's feeds are data in `HydroUnitSheets`, taken from the column world's products (its diesel, a third of its residue, its vacuum gas oils).

## Class map

All in `src/main/java/com/wormzjl/icheme/testworld/`.

| Class | Role |
|---|---|
| `ColumnTestWorld`, `CrudeUnitPlant`, `VacuumUnitPlant`, `SizingCache` | The column world's build and start; the crude unit's rig, which every column here is laid on (`CrudeUnitPlant.Rig`, `Options`); the vacuum unit; the sizes computed at Create World |
| `ControlYard`, `YardStation`, `ControlExamples` | The yard. `ControlExamples` also holds the programs the reaction units use: `makeup` (a gas loop's make-up) and `trip` |
| `PlantBuilder`, `RouteSearch`, `ForcedChunks` | Places structures, lays lines as the laying tool does (`lay`: each pipe joined only to its neighbours on the line), keeps service spaces clear (`keep`); the line search; the forced chunks with an owner a claim |
| `YardKit`, `CableTree` | Fits sensors, writes panels, loops and programs, cables sockets; the pure planner of a data cable through a set of sockets |
| `ReactionTestWorld` | The reaction world: `UNITS`, the row's layout, the build, the starts in turn, the messages, the saved flag |
| `UnitPermissives` | The programs of the column world's controller boxes: the circulation pump's basin, a pump without flow, the desalter's temperature |
| `UnitStation` | A unit's Control station north of its box (the reaction units' and the vacuum unit's): cabled to every data socket and sensor pipe of the unit; it only reads |
| `HydroUnit` (U-300), `HydroResidueUnit` (U-400), `HydroCrackerUnit` (U-500) | A unit without a world: tags, stream names, set points, `SIZED` (a `HydroUnit.Sized`), its reactors' designs, its column's rig options (U-400 has no column), `simulatorCase()` |
| `HydroUnitSheets` | The units' flowsheets (`diesel`, `residue`, `cracker`), their feeds, and the sheets of the charge heater's cold start (`dieselCharge` and the like) |
| `HydroCatalysts` | Five catalyst designs in code, no catalog records and not in the Catalyst Shop: `HDM`, `HDM2`, `COMO`, `NIMO`, `NIW_Y`; `LOADED` is fresh presulfided catalyst |
| `HydroUnitRig` | The pieces a unit's plant is built from, by tag; it names no unit |
| `HydroDieselRig`, `HydroResidueRig`, `HydroCrackerRig` | One unit's layout (drawn in the class comment), controls, boundaries, start steps and status line |
| `HydroUnitStart` | Runs a list of `Step`s |

## Main flow

**The column world.** `ColumnTestWorld.started` builds the crude unit at spawn, then the yard, then the vacuum unit.

- *The crude unit*, in the refinery's equipment and pipe finishes (`ColumnTestWorld.refineryBuilder`: bodies light silver #C9CBCA, support steel #A6ADAE, `EQUIPMENT_PAINT`; every plant of both worlds and the yard share them). A Process Simulator beside the spawn path holds the player's crude unit sheet (each heater's coils set apart) with its steady results. The start checks that the column's multistructure is complete ([COLUMN_TEST_WORLD.md](../../2026-11-16-review-plant-sizing/COLUMN_TEST_WORLD.md)).
- *Its utilities.* The plant makes its own utilities (`CrudeUnitPlant.Utilities`, [batch 2026-12-10-test-world-utilities](../../2026-12-10-test-world-utilities/README.md)): fuel-fired shell boilers east of the column, sized on the sizing sheet by Size all from the column's steam (`SteamGeneratorSizing`, the 20 % spare), their drums set to 5.2 bar (`CrudeUnitPlant.BOILER_SET`, the header's 5 bar plus `BoilerLaws.OUTLET_LOSS`; `Rig.drumsSet`), so their saturated steam leaves at 5 bar onto one header into the column's steam line (feedwater and methane from generators, blowdown to a void), and an induced-draft cooling tower west of the receiver, on a 4 m plinth so that its basin outlet is level with the circulation pump's suction (a flooded suction, the pump's eye under the basin's lowest operating water; D15), whose circulation pump (flow-regulated on its own motor) runs the condenser's tubes in a closed loop (makeup from a generator, blowdown to a void); both waters carry the intake water's hardness and dissolved salts. The world column's start table is solved on the delivered steam, not the preset's 533.15 K (D18).
- *It comes up by itself.* `ColumnTestWorld.Start` waits for the engine to bind what was built (valves, joints, the column checked), then puts every setting in at once (`Rig.set`) and is done: the drums' set, each drive's target before it has power, the motors' power, the heaters, the column's Start. Supplies are on from the build. Both units' settings go in side by side. Nothing in the code waits for the process or gives it an order. An order the process needs is a permissive in a controller box (next point). The column takes no feed before it has steam and cooling water. `Rig.up` is for the reviews: it logs the tick each stage is first reached. The column tests' plants (`Options.REVIEW`) keep their steam and water generators. The pumps run on motors fed with FE: the reflux and pumparound motors regulate head, the charge and wash pumps hold their own discharge targets (with no desalter, the charge pump holds its set flow).
- *Its controller boxes* (`Rig.guarded`, programs in `UnitPermissives`; the rules are in [CONTROL_SCHEME.md](../../2026-12-23-test-world-hydroprocessing/CONTROL_SCHEME.md)). One box a drive; each lets go by itself, stands its pump without a reading, and carries an alarm. The circulation pump runs over 60 % of the basin's level and stops under 50 %, where the water stands at its eye. The charge pump, the wash pump and the vacuum unit's charge pump stop after 120 s of process time under a tenth of their design flow, stand 300 s and try again. A fourth box in the crude unit only watches the desalter: cold under 105 °C once it has been over 110 °C. An alarm on a low reading sounds only after the reading has been good. The column's own pumps need no box (the column books their flows), nor do the heaters (their fire follows the coil's flow).
- *The vacuum unit.* East of the crude unit, a vacuum unit (`VacuumUnitPlant`, [batch 2026-12-22-test-world-vacuum-unit](../../2026-12-22-test-world-vacuum-unit/README.md)): two thirds of the crude unit's residue, with its own contents (`CrudeUnitPlant.Residue`), from a generator, through a charge pump holding 4 bar and a vertical heater at 420 °C into a column at 10 kPa on the least skirt, on a steam ejector fed with 10 bar steam from a generator, with a pump on each gas oil and on the residue; the simulator sizes it on its own sheet, held in a second Process Simulator, and it comes up beside the crude unit (`ColumnTestWorld.start`, `buildVacuum`). Its Control station (`VacuumUnitPlant.station`) stands 3 blocks north of its box; its sensors are fitted at the build and it is cabled as the last step of the unit's settings (`Step.STATION`).
- *The control yard* stands north of the spawn (`ControlYard`): the plant's monitoring Control station with its 7 by 4 wall, and eight control examples on pads, each with its own station and 4 by 2 wall ([wired-control-power.md](wired-control-power.md#the-column-test-worlds-control-yard)).

**The reaction world.** `ReactionTestWorld.started` acts on a world whose generator is the preset's and whose game time is 0. It sets the world up, saves the flag as built, then calls `build`: each unit's box in a row, 8 blocks apart and centred on the spawn's x, north edges in line 8 south of the spawn; a Control station 3 north of each box; and for each unit a Process Simulator beside the spawn with the unit's settled sheet. A fault in one unit is logged and leaves the others. `start` then runs all starts on the server tick: every unit is fitted at once (the first two steps, `FITTING`), its station is cabled once its own cables lie, and the process steps run one unit after the other. A start that ends either way frees the unit's chunks, tells the players and gives the next unit its turn.

**From sheet to plant.**

1. *Sheet.* `HydroUnitSheets` draws the flowsheet from the unit's set points. The game never runs it.
2. *Sizes.* `HydroSizing` (a test class) runs the sheet and Size all on fresh and on 1,000 h old catalyst. The larger size of each item is a constant in the unit's class (`SIZED`): equipment, pumps, line bores, heater duties, the column. `SIZED` also holds the product streams of both cases.
3. *Case.* `data/icheme/test_world/u300.case`, `u400.case` and `u500.case` hold the settled sheet with its results, as a simulator block stores it. The spawn's simulators load it, and a rig's `boundaries()` takes its supplies' streams from it.
4. *Blocks.* A rig's `build()` lays its column first where it has one (`CrudeUnitPlant.Rig.layout`), then the units (`exchanger`, `drum`, `pump`, `compressor`, `heater`, `cooler`, `purifier`, `reactor`), all of stainless steel, each at its size and with its box kept clear.
5. *Pipes.* Every nozzle's straight run and every edge's (`lead`, `edge`), then the lines between them (`line`, `tee`, `link`) at the sized bores. All leads come first, so that no line takes another's way.
6. *Controls.* Valves by `Duty` (`FLOW`, `PRESSURE`, `LEVEL`, `SHUTOFF`) and the declared loops: `level`, `boot`, `feedLevel` (a column's feed on a drum's level), `driveLevel` (a pump's drive on one), `cascade` (a temperature by an exchanger's bypass or its own leg), `refill` (the make-up), `trip`, `interlock`. `holds` gives a pump's or a compressor's drive its flow, and `CrudeUnitPlant.Rig.regulate` links the drive to it, stopped. `fitted()` adds meters, probes, controller boxes and data cables once the valves stand and the sockets bind; `ready()` also waits for the drives and their power.

**A start** (`HydroUnitStart`). A step acts once and then waits until `reached`. Its patience counts from the last rise of its `progress` reading. A step that stands longer logs its name and what is missing, one that throws logs the fault, and both end the start. The order is common to the units:

1. Fittings, cables and power stand; every nozzle is checked (`unjoined`), the boundaries are set, the catalyst goes in, the level controls go on. A level loop keeps its valve shut on an empty drum.
2. The loop is filled with hydrogen; the purge sweeps out the gas that the filling heated (U-500's treating loop is swept later, by its own compressor's flow).
3. Wash water; the recycle compressor from 1/32 of its flow, twofold a step (`compressorBehindPurifier`; U-400 has its own steps), because the purifier opens its feed at most twofold a cycle.
4. The make-up's program goes on; the reactor's hydrogen port must hold its flow before any oil (`hydrogenBeforeOil`; U-400 checks it in its step on gas).
5. Half the oil, the heater at its set, then the rest of the oil.
6. What follows the high-pressure loop: U-300's column, U-400's steam flash. Then the levels at their sets; U-300 also waits for its oil and its diesel to be in specification.

U-500 brings its cracking loop up first, since the treating loop lives on that loop's surplus gas. It leads its first clean oil off the unit until it holds almost no nitrogen, and starts its column on half the oil.

## Contracts

- **The oil interlock** ("Oil off if the hydrogen is short", U-300 and U-400) is a saved program in a controller box, not code of the start: it goes on working after the start and after a reload. A flowmeter on the reactor's hydrogen line must read at least 0.9 of the sheet's flow. The program (`HydroUnitRig.interlock`) stops the charge pump's drive after 60 s of process time below that (`INTERLOCK_SHORT`), or after 20 s below half of the sheet's flow (`INTERLOCK_GONE`), and runs it once the flow has stood for 120 s (`INTERLOCK_STANDS`), after a stop and at the first oil alike. The flow the pump holds stays its drive's own set. The start switches it on with the first oil (`interlocked`).
- **U-500's oil interlock** is code (`HydroCrackerRig.interlock`): it switches the feed's supply by K-501's flow and R-501's hydrogen, and is called only by the start's steps, from the hydrogen's on, and by the review runs. No box holds it, so it ends with the start. Its trip on H-502's fuel ("Fuel off if the clean oil stops") is a saved program, latched until it is switched off and on (`arm`).
- **The make-up** is a saved program too (`ControlExamples.makeup`): the usual flow, plus what the separator lacks in pressure, plus what the compressor lacks in flow while it runs. `HydroUnitRig.drive` gives it the compressor's new set.
- **A start is in memory only.** A world closed during the starts does not resume them: its forced chunks are freed at the next load, and each login names the units whose start did not end (`message.icheme.reaction_test.unfinished`). A world whose flag says built is never built in again.
- **A world is recognised by its flat settings** (`ColumnTestWorld.isPreset`), so the two presets differ in one layer of dirt. Two presets with the same ground would both build (`ReactionTestWorldTest`).
- **A cable cell takes at most four joints** (`CableTree.JOINTS`), its sockets' among them. A cable that lies already counts as one piece with every socket on it, so a station joins the unit's own cables instead of replacing them.
- **To add a unit**: its class, its sheet, its case, its rig, one entry in `ReactionTestWorld.UNITS` (its box, build, steps, status line and the readings its station plots), and its title in `en_us.json`.

## Formats

Two saved flags on the overworld, `icheme_column_test_world` and `icheme_reaction_test_world`: whether the world is built, what started, and the chunks still held ([FORMATS.md](../FORMATS.md)). A newer reaction world flag reads as built and nothing else. The programs, loops and sensors are ordinary control and instrument facts.

## Tests and gates

Offline, task `test`: `ReactionTestWorldTest` (the presets, the row, the texts, the flag), `ControlExamplesTest` (the make-up's and the oil interlock's programs among them), `CableTreeTest`, `UnitPermissivesTest` (the column world's programs through the refusal at Apply, and what they write). The unit classes are slow gates (`holdGates`): `HydroDieselUnitTest`, `HydroResidueUnitTest` and `HydroCrackerUnitTest` run each sheet, close its balances, and compare the products and the stored case with what the simulator gives. A stale case is written to `build/hydro-cases/`, to copy over the resource once its change is understood. Their tests that size the unit again and hold old catalyst are in `left-out.txt`: run them by name when the unit changes. `HydroReactorWorldTest`, `PurifierWorldTest` and `HydroLoopWorldTest` run the reactors, the purifier and U-300's gas loop in the fluid engine without a level ([verification-tests.md](verification-tests.md)).

GameTests of `icheme_fluid_test`, each piece alone on its sheet's streams: batches `hydro-reactor` (R-301), `hydro-reactor-residue` (R-401), `hydro-reactor-treater` (R-501), `hydro-reactor-cracker` (R-502), `hydro-purifier` (X-401).

Review GameTests of `icheme_review`, not gates: `runReviewWorldServer -PreviewBatch=<batch>` leaves the world in `run/review-world/world`.

| Batch | Proves |
|---|---|
| `review-hydro-rig` | U-300 with its stripper, and its high-pressure loop alone, stand joined and cabled; nothing starts |
| `review-hydro-loop` | U-300's loop and reactor start, hold their sets for three reports, and come back from an outage of the feed and one of the wash water |
| `review-hydro-diesel` | The same run on the whole unit, with the stripper's products |
| `review-hydro-residue-rig` | U-400 stands joined and cabled, its reactor loaded with aged catalyst |
| `review-hydro-residue-loop` | U-400's start up to its high-pressure loop on all of the oil; then K-401 stops and the plant's own interlock stops the oil |
| `review-hydro-residue` | The whole U-400 holds its sets, and again after an outage of the feed |
| `review-hydro-residue-aged` | The whole U-400 starts and holds its sets on 1,000 h old catalyst |
| `review-hydro-cracker-rig` | U-500 stands joined and cabled, its controls take their settings, both reactors loaded |
| `review-hydro-cracker-treating` | U-500's start up to the clean oil led off behind D-502, both loops on hydrogen |
| `review-hydro-cracker-loops` | Both reactors on all of their oil, no column |
| `review-hydro-cracker` | The whole U-500; then P-502 off (H-502 must go out by itself) and back |
| `review-hydro-cracker-aged` | The whole U-500 on 1,000 h old catalyst |
| `review-reaction-build` | The world's own build: all units fitted and their stations cabled at once; the waiting units take few solves while the first starts |
| `review-reaction-world` | The world's starts one after the other to their last step, no island held then |

The unit runs fail on a bed over 420 °C (not in `review-hydro-residue-loop` once K-401 stands), a low-pressure drum over its limit, oil that U-300's or U-400's interlock takes off with no outage, and reports that stay off the unit's sets (a held island and a mass balance that does not close among them). `AgedCatalyst` ages the catalyst on the stored sheet's streams.

The column world's batches: `review-operation` (the crude unit), `review-vacuum` (the vacuum unit alone), `review-vacuum-use` (stopped, cut back and short of fuel, feed or motive steam in turn), `review-vacuum-ring` and `review-vacuum-screw` (on a vacuum pump) and `review-test-world` (both units as the world builds and starts them; it fails where a controller box's alarm sounds on the way or any alarm stands at the end), all in `ColumnOperationReviewWorld`; `review-column-test-world` (the plant, from `tools/column-soak/`); `review-control-yard` (`ControlYardGameTests`, the station and the wall on the plant) and `control-example-1` to `-8` (`ControlExamplesGameTests`), which run only when named. The soaks of both worlds: [verification.md](verification.md#measurement-tools-beside-the-lane).

## Traps

- A set point changed in a unit's class makes its sheet, its sizes and its case stale together. Correct them from the unit's test, not by hand.
- Only the review runs call `HydroUnitRig.book()`. In the world's own start `crossing` reads the published flow and `sulfur` the unit's port instead.
- A flowmeter counts along its pipe as the pipe was laid. `arm` and `interlocked` therefore set a limit below zero where the stream reads below zero.
- The review runs are `paced`: each tick waits for the solves. The world's own starts are not.

**Snapshot:** `1460e820a`, 2026-12-24 (batch 2026-12-23-test-world-hydroprocessing).
