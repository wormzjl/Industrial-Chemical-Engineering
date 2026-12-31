# The test worlds: two world types that build plants

Up: [code guide](README.md). The control yard's stations and examples: [wired-control-power.md](wired-control-power.md#the-column-test-worlds-control-yard). The reactors: [trickle-bed.md](trickle-bed.md). The adsorber sets: [adsorption.md](adsorption.md). The cut units: [runtime-units.md](runtime-units.md). The Gradle tasks that run the review worlds: [verification.md](verification.md).

## Read this when

- You change what a test world builds, its layout, a unit's set points or its controls.
- A plant's settings do not go in (`reaction_test_world unit=… settings stopped`, `Column test plant: its settings stopped at …`), a plant does not come up, or a station's cable leaves a socket out.
- You add a hydroprocessing unit, a control on one, or a review GameTest for one.
- `HydroDieselUnitTest`, `HydroResidueUnitTest` or `HydroCrackerUnitTest` says that a stored case or a size is stale.

## What it does

The mod ships two world types. A player picks one in Create World, World Type (`runClient` or a released jar; `data/minecraft/tags/worldgen/world_preset/normal.json` lists both). Each is a superflat creative world with a fixed noon, no weather and no mob spawning (`ColumnTestWorld.setUp`). At its first load the server builds plants in it from code with their settings and every control on. The plants come up by themselves: no code gives them an order or waits for the process, and nothing solves on the tick.

| World type | Preset | Entry class | What stands |
|---|---|---|---|
| IChemE column test | `icheme:column_test` | `ColumnTestWorld` | The crude unit with its utilities, the vacuum unit east of it, the control yard north of the spawn |
| IChemE reaction test | `icheme:reaction_test` | `ReactionTestWorld` | Six units on a refinery's plot north of the spawn: U-300 (diesel hydrotreater), U-400 (residue hydrotreater), U-500 (two-stage hydrocracker) west of the main pipe rack; U-600 (amine regeneration), U-700 (sour water stripper), U-800 (hydrogen) east of it |

The two worlds share the plant builder, the column rig, the cable planner and the chunk ledger. Nothing passes between them: the reaction world's feeds are data in `HydroUnitSheets`, taken from the column world's products (its diesel, a third of its residue, its vacuum gas oils).

## Colours

Both worlds use one colour code (`Service`). A line is painted by what it carries, an equipment's body by what it does; flanges are bare and steelwork is #A6ADAE.

| Line | RAL | | Equipment | RAL |
|---|---|---|---|---|
| Crude oil, a unit's feed oil | 3009 oxide red | | Pumps, compressors, ejector, motors | 5015 sky blue |
| Residue, fuel oil | 7016 anthracite grey | | Fired heaters, boilers | 9007 grey aluminium |
| Distilled or treated oil, its vapour, a column's circuits | 1015 light ivory | | Exchangers, air coolers, cooling tower | 6011 reseda green |
| Reactor effluent to its separator | 2004 pure orange | | Reactors, gas purifiers | 2004 pure orange |
| Hydrogen, the gas loop | 3000 flame red | | Columns, drums, desalter | light silver #C9CBCA |
| Fuel gas, gas to the fuel main | 1023 traffic yellow | | Tanks, spheres | 9010 pure white |
| Steam | 9010 pure white | | Generators, turbines, substation | 5010 gentian blue |
| Cooling, boiler feed, makeup, wash water | 6011 reseda green | | | |
| Sour water, brine, blowdown | 6005 moss green | | | |
| Nitrogen (control yard) | 5015 sky blue | | | |

A builder asks the plant's `services` for a line's name; each unit has its own table there, since one name (`charge`, `bottoms`) carries different oils in different units. A name without a service leaves the line plain and logs `no service for the line`: give a new line its service.

## Class map

All in `src/main/java/com/wormzjl/icheme/testworld/`.

| Class | Role |
|---|---|
| `ColumnTestWorld`, `CrudeUnitPlant`, `VacuumUnitPlant`, `SizingCache` | The column world's build and start; the crude unit's rig, which every column here is laid on (`CrudeUnitPlant.Rig`, `Options`); the vacuum unit; the sizes computed at Create World |
| `ControlYard`, `YardStation`, `ControlExamples` | The yard. `ControlExamples` also holds a program the reaction units use, `trip` |
| `PlantBuilder`, `RouteSearch`, `ForcedChunks` | Places structures, lays lines as the laying tool does (`lay`: each pipe joined only to its neighbours on the line), keeps service spaces clear (`keep`); the line search; the forced chunks with an owner a claim |
| `Service` | The colour code: each service's line paint, `equipment(kind)`, and each unit's lines by name (`crude`, `vacuum`, `diesel`, `residue`, `cracker`) |
| `YardKit`, `CableTree` | Fits sensors, writes panels, loops and programs, cables sockets; the pure planner of a data cable through a set of sockets |
| `ReactionTestWorld` | The reaction world: `UNITS`, its making (`begin`), each unit's settings, the messages, the saved flag |
| `RefineryPlot`, `UnitPlan`, `UnitPlans` | The plot without a world: the units' lots, the roads, the main rack, the control room; each unit's pieces beside its own rack, in the order their lines ask |
| `RefineryWorld` | The plot built: the roads, the units, the lines between them, the control room with its big screens, stations and simulators |
| `PipeRack`, `RackTiers` | A rack's tiers, legs and lanes; the tier and the lane each planned line gets, a fifth of each tier left free |
| `RackLines` | The lines between the units along the racks, each with its meter and its check valve at the unit's battery limit, the valve marked a unit boundary |
| `UnitPermissives` | The programs of the column world's controller boxes: the circulation pump's basin, a pump that turns without flow, the desalter's temperature |
| `UnitStation` | A unit's Control station: a reaction unit's in the control room, its signals on a cable along the racks; the vacuum unit's north of its box: cabled to every data socket and sensor pipe of the unit; it only reads. Beside a reaction unit's a controller box holds the unit's alarm board (`HydroControls.board`) |
| `HydroUnit` (U-300), `HydroResidueUnit` (U-400), `HydroCrackerUnit` (U-500) | A unit without a world: tags, stream names, set points, `SIZED` (a `HydroUnit.Sized`), its reactors' designs, its column's rig options (U-400 has no column), `simulatorCase()` |
| `UnitPage`, `UnitPages` | Where each unit's pieces stand on its station's Flowsheet page, by name; `HydroUnitRig.pageKeys` gives the key each name's place is saved under |
| `HydroUnitSheets` | The units' flowsheets (`diesel`, `residue`, `cracker`), their feeds, and the sheets of the charge heater's cold start (`dieselCharge` and the like) |
| `HydrogenUnit` (U-800), `HydrogenRig` | The shared hydrogen unit; its flowsheet, `HydrogenUnitSheets`, is among the tests |
| `SourWaterUnit` (U-700), `SourWaterUnitSheets`, `SourWaterRig` | The sour water stripper with the wash water's drum and pump |
| `MakeupTrain` | A unit's make-up compression: its stages from the two pressures, its lines' names, each frame's drive |
| `HydroCatalysts` | Five catalyst designs in code, no catalog records and not in the Catalyst Shop: `HDM`, `HDM2`, `COMO`, `NIMO`, `NIW_Y`; `LOADED` is fresh presulfided catalyst |
| `HydroUnitRig` | The pieces a unit's plant is built from, by tag, its controls, and `set()`, which puts every setting in at once; it names no unit |
| `HydroControls` | The programs of the units' controller boxes: `permissive`, `lowLevel`, `lowSuction` (a wash pump's), `fuel`, `ratio`, `cascade`, `quench`, `fill` (a loop's make-up), `board` |
| `HydroDieselRig`, `HydroResidueRig`, `HydroCrackerRig` | One unit's layout (drawn in the class comment), controls, settings and status line |

## Main flow

**The column world.** `ColumnTestWorld.started` builds the crude unit at spawn, then the yard, then the vacuum unit.

- *The crude unit*, in the worlds' colour code ([Colours](#colours); `ColumnTestWorld.refineryBuilder`). A Process Simulator beside the spawn path holds the player's crude unit sheet (each heater's coils set apart) with its steady results. The start checks that the column's multistructure is complete ([COLUMN_TEST_WORLD.md](../../2026-11-16-review-plant-sizing/COLUMN_TEST_WORLD.md)).
- *Its utilities.* The plant makes its own utilities (`CrudeUnitPlant.Utilities`, [batch 2026-12-10-test-world-utilities](../../2026-12-10-test-world-utilities/README.md)): fuel-fired shell boilers east of the column, sized on the sizing sheet by Size all from the column's steam (`SteamGeneratorSizing`, the 20 % spare), their drums set to 5.2 bar (`CrudeUnitPlant.BOILER_SET`, the header's 5 bar plus `BoilerLaws.OUTLET_LOSS`; `Rig.drumsSet`), so their saturated steam leaves at 5 bar onto one header into the column's steam line (feedwater and methane from generators, blowdown to a void), and an induced-draft cooling tower west of the receiver, on a 4 m plinth so that its basin outlet is level with the circulation pump's suction (a flooded suction, the pump's eye under the basin's lowest operating water; D15), whose circulation pump (flow-regulated on its own motor) runs the condenser's tubes in a closed loop (makeup from a generator, blowdown to a void); both waters carry the intake water's hardness and dissolved salts. The world column's start table is solved on the delivered steam, not the preset's 533.15 K (D18).
- *It comes up by itself.* `ColumnTestWorld.Start` waits for the engine to bind what was built (valves, joints, the column checked), then puts every setting in at once (`Rig.set`) and is done: the drums' set, each drive's target before it has power, the motors' power, the heaters, the column's Start. Supplies are on from the build. Both units' settings go in side by side. Nothing in the code waits for the process or gives it an order. An order the process needs is a permissive in a controller box (next point). The column takes no feed before it has steam and cooling water. `Rig.up` is for the reviews: it logs the tick each stage is first reached. The column tests' plants (`Options.REVIEW`) keep their steam and water generators. The pumps run on motors fed with FE: the reflux and pumparound motors regulate head, the charge and wash pumps hold their own discharge targets (with no desalter, the charge pump holds its set flow).
- *Its controller boxes* (`Rig.guarded`, programs in `UnitPermissives`; the rules are in [CONTROL_SCHEME.md](../../2026-12-23-test-world-hydroprocessing/CONTROL_SCHEME.md)). The circulation pump's works its drive, lets go by itself and stands the pump without a reading: it runs over 60 % of the basin's level and stops under 50 %, where the water stands at its eye. The others only sound: NO FLOW at the charge pump, the wash pump and the vacuum unit's charge pump, after 120 s of process time turning under a tenth of their design flow; DESALTER COLD under 105 °C once it has been over 110 °C. An alarm on a low reading sounds only after the reading has been good. The column's own pumps need no box (the column books their flows), nor do the heaters (their fire follows the coil's flow).
- *The vacuum unit.* East of the crude unit, a vacuum unit (`VacuumUnitPlant`, [batch 2026-12-22-test-world-vacuum-unit](../../2026-12-22-test-world-vacuum-unit/README.md)): two thirds of the crude unit's residue, with its own contents (`CrudeUnitPlant.Residue`), from a generator, through a charge pump holding 4 bar and a vertical heater at 420 °C into a column at 10 kPa on the least skirt, on a steam ejector fed with 10 bar steam from a generator, with a pump on each gas oil and on the residue; the simulator sizes it on its own sheet, held in a second Process Simulator, and it comes up beside the crude unit (`ColumnTestWorld.start`, `buildVacuum`). Its Control station (`VacuumUnitPlant.station`) stands 3 blocks north of its box; its sensors are fitted at the build and it is cabled as the last step of the unit's settings (`Step.STATION`).
- *The control yard* stands north of the spawn (`ControlYard`): the plant's monitoring Control station with its 7 by 4 wall, and eight control examples on pads, each with its own station and 4 by 2 wall ([wired-control-power.md](wired-control-power.md#the-column-test-worlds-control-yard)).

**The reaction world.** `ReactionTestWorld.started` acts on a world whose generator is the preset's and whose game time is 0. It sets the world up, saves the flag as built, then calls `begin`: the spawn at the plot's south edge, looking north over the control room, and `RefineryWorld.build`. A fault in one unit is logged and leaves the others; lines between the units that find no way leave the units standing without them. `set` then asks each unit every tick for its settings (`HydroUnitRig.set`) until they are in, all side by side. A unit's station is then cabled, its chunks are freed and the players are told.

**From sheet to plant.**

1. *Sheet.* `HydroUnitSheets` draws the flowsheet from the unit's set points. The game never runs it. Its blocks stand on the cells of `UnitSheet`; a moved cell needs the stored case made again. The unit's Control station has a wider page of its own, with the valves, the tees and the lines' open ends (`UnitPages`).
2. *Sizes.* `HydroSizing` (a test class) runs the sheet and Size all on fresh and on aged catalyst (each unit's `COKED_HOURS`: U-300 a year, U-400 500 h, U-500 7,000 h). The larger size of each item is a constant in the unit's class (`SIZED`): equipment, pumps, line bores, heater duties, the column. `SIZED` also holds the product streams of both cases.
3. *Case.* `data/icheme/test_world/u300.case`, `u400.case` and `u500.case` hold the settled sheet with its results, as a simulator block stores it. The spawn's simulators load it, and a rig's `settings()` takes its supplies' streams from it.
4. *Blocks.* A rig's `build()` lays its column first where it has one (`CrudeUnitPlant.Rig.layout`), then the units (`exchanger`, `drum`, `pump`, `compressor`, `heater`, `cooler`, `purifier`, `reactor`), all of stainless steel, each at its size and with its box kept clear.
5. *Pipes.* Every nozzle's straight run and every edge's (`lead`, `edge`), then the lines between them (`line`, `tee`, `link`) at the sized bores. All leads come first, so that no line takes another's way.
6. *Controls.* Valves by `Duty` (`FLOW`, `PRESSURE`, `LEVEL`, `SHUTOFF`), each with its own set, and the declared loops: `level`, `boot`, `feedLevel` (a column's feed on a drum's level), `cascade` (a temperature by an exchanger's bypass or its own leg), `refill` (a valve that lets gas into a loop, on a drum's pressure), `ratio` (the stripping steam to the oils, read at valves or at pumps), `permissive`, `lowLevel` and `lowBoot`, `lowSuction` (a wash pump, its flow in ratio to an oil where one is named), `fuel`. `holds` gives a pump's or a compressor's drive its flow. `fitted()` adds meters, probes, controller boxes and data cables once the valves stand and the sockets bind.

**It comes up by itself** (`HydroUnitRig.set`; owner, 2026-12-24: no scripted start). Once the engine has bound what was built (`ready()`; the column checked), everything goes in at one tick: the unit's own settings (`settings()`: catalyst, open supplies, coolers, purifiers, heaters), the level loops, every box's program, the compressors, the column's Start. What must wait for something waits by a control of the plant ([CONTROL_SCHEME.md](../../2026-12-23-test-world-hydroprocessing/CONTROL_SCHEME.md)):

- *An oil pump* runs while the hydrogen to its reactor stands (on 60 s over 0.9 of the sheet's, off 60 s under 0.75 or 20 s under 0.5; 0.6, 0.5 and 0.4 for R-501), the drum behind it has room (off over 85 %, on under 65 %) and the reactor is not hot (off while any thermowell is over 490 °C, on 120 s after). P-502's flow also holds the level of D-502.
- *P-402* runs while D-406 holds liquid, its flow holding that level.
- *H-502's fuel* is open while the clean oil flows (on over 13.05 kg/s, off under 10.45): with no oil R-502 would take its gas's heat.
- *The stripping steam to D-405* is in ratio to the oils let down to it.
- *U-500's wash waters* are in ratio to the oils of P-501 and P-502, and their valves stand shut until the boxes write.
- *E-503's loop* (U-500) gives at least 8 kg/s: R-502 heats its own oil there, and the loop starts while only gas passes.

The drums stand in series, and each fills to its set before the next gets any, so their sets are low: 2.5 to 25 % of the height.

## Contracts

- **The permissives** are saved programs in controller boxes (`HydroControls`), one box a device: they work after a reload as before it. Each lets go and comes back by itself; with no reading a pump stands and a fuel valve shuts. A flow is compared by its size, so the way a meter's pipe was laid does not matter. Each carries its alarm (`OIL OFF: NO HYDROGEN (P-301)`), which waits until the unit has run once: a start is no alarm.
- **A reactor is read by all its thermowells**, over its data socket: a hot zone ahead of a quench is seen, which the outlet would hide. The wells read nothing while nothing flows; the program counts the bed cool until the hydrogen stands. A bed that waits for its first table reads what passes.
- **Each quench valve holds the top of the bed under it** (`HydroControls.quench`). What it has to pass is the heat the bed above comes out with, so it follows that bed's last thermowell by itself (`Ahead`: its set at the
  bed's usual temperature, and for each K over it what the reactor's oil and gas ask of the cold gas), and its loop on the bed under it only trims that by half its set. A loop alone comes too late: a bed heats by 30 to 50 K in 100 ticks.
  At most twice its set; on aged catalyst the temperatures stand as much higher as the reactor's inlet.
- **U-400's feed heats its own reactor's feed**: E-401's bypass follows the effluent's temperature (`HydroControls.Ahead`), and the loop on the feed's temperature only trims it. The loop alone waits for the answer to each move and falls behind.
- **The hydrogen header stands at the adsorbers' 22 bar** (owner, 2026-12-28). U-800 compresses nothing; each unit lifts its own make-up (`MakeupTrain`, `HydroUnitRig.train`): two or three frames with a cooler behind each, as few as keep every one under 135 °C, a spillback on their discharge, a check valve, then the make-up valve. A frame's drive holds the sheet's make-up plus 20 % at its suction, so a unit cannot draw more from the header than that. An import just under the header carries it until the adsorbers give.
- **The wash water goes round** (N5): U-700 strips the units' sour water, cools it and sends it back at 5 bar; each unit's own plunger pump lifts it to its effluent, its speed the flow. A drum that runs empty stops P-702 by its level, the header falls, and each wash pump stops by the pressure on its own suction line (`HydroControls.lowSuction`): no cable runs from unit to unit. Soft water makes up what the stripper lacks, and what is left over leaves by a second level valve on the same drum. A boot's water may be held by its pump's drive (`HydroUnitRig.lowBoot`, D-406).
- **The make-up** holds the cold separator's pressure (`HydroControls.fill`), by the engine's own law for a valve that feeds a gas space. U-500's holds D-503, and V-503 lets on to the treating loop what holds D-501.
- **The settings are in memory only until they are in**, some seconds of play. A world closed before that does not resume them: its forced chunks are freed at the next load, and each login says so (`message.icheme.reaction_test.closed`). A world whose flag says built is never built in again.
- **A world is recognised by its flat settings** (`ColumnTestWorld.isPreset`), so the two presets differ in one layer of dirt. Two presets with the same ground would both build (`ReactionTestWorldTest`).
- **A cable cell takes at most four joints** (`CableTree.JOINTS`), its sockets' among them. A cable that lies already counts as one piece with every socket on it, so a station joins the unit's own cables instead of replacing them.
- **To add a unit**: its class, its sheet, its case, its rig, one entry in `ReactionTestWorld.UNITS` (its rig, build, status line and the readings its station plots), its plan and its lot in `UnitPlans`, its page in `UnitPages`, and its title in `en_us.json`.

- **A loop's pressure** is bounded by the safety valve on its separator (`HydroUnitRig.relief`: 1 + (working - 1)/0.90 bar), which stays shut. A bed over its limit raises the alarm and then stops the oil (`HydroControls.Limits`).
- **A loop is built under pressure** (`HydroUnitRig.charged`, a `StartingCharge`): each gas space at rest holds cold hydrogen at `COMMISSIONED` (97 %) of the pressure at which it first gives gas. A valve gets its meter and its set in the tick that lays it (`fit`), or it would stand open and the drum blow through it. The reactors are filled as the units stand (`filled`): one that runs takes no catalyst.
- **Lines between units** (`RackLines`): the solvent of the absorbers (`LoopAbsorber`, one in each hydroprocessing unit's gas loop) comes from U-600 and goes back to it; the hydrogen of the three units comes from U-800's header, and their purges go back to its feed; the wash water comes from U-700's header and the five sour waters go back to its drum. A rig told `joined` leaves those ends open (`HydroUnitRig.openEdge`, `joins`); alone it has a supply and a void there. Each line's way is searched before any is laid; those that find none go first in the next turn, twelve turns at most.

## Formats

Two saved flags on the overworld, `icheme_column_test_world` and `icheme_reaction_test_world`: whether the world is built and the chunks still held ([FORMATS.md](../FORMATS.md)). A newer reaction world flag reads as built and nothing else. The programs, loops and sensors are ordinary control and instrument facts.

## Tests and gates

Offline, task `test`: `ServiceTest` (the colour code), `ReactionTestWorldTest` (the presets, the units, the texts, the flag), `ReactionLayoutTest`, `PipeRackTest` and `RackLinesTest` (the plot, the racks and the lines between the units), `HydroControlsTest` (the units' programs on tables of readings), `ControlExamplesTest`, `CableTreeTest`, `UnitPermissivesTest` (the column world's programs through the refusal at Apply, and what they write). The unit classes are slow gates (`holdGates`): `HydroDieselUnitTest`, `HydroResidueUnitTest` and `HydroCrackerUnitTest` run each sheet, close its balances, and compare the products and the stored case with what the simulator gives. A stale case is written to `build/hydro-cases/`, to copy over the resource once its change is understood. Their tests that size the unit again and hold old catalyst are in `left-out.txt`: run them by name when the unit changes. `HydroReactorWorldTest`, `PurifierWorldTest` and `HydroLoopWorldTest` run the reactors, the purifier and U-300's gas loop in the fluid engine without a level ([verification-tests.md](verification-tests.md)).

GameTests of `icheme_fluid_test`, each piece alone on its sheet's streams: batches `hydro-reactor` (R-301), `hydro-reactor-residue` (R-401), `hydro-reactor-treater` (R-501), `hydro-reactor-cracker` (R-502).

Review GameTests of `icheme_review`, not gates: `runReviewWorldServer -PreviewBatch=<batch>` leaves the world in `run/review-world/world`.

| Batch | Proves |
|---|---|
| `review-hydro-rig` | U-300 with its stripper, and its high-pressure loop alone, stand joined and cabled; nothing is set |
| `review-hydro-loop` | U-300's loop and reactor come up, hold their sets for three reports, and come back from an outage of the hydrogen supply, of the feed and of the wash water |
| `review-hydro-diesel` | The whole unit with the stripper's products; outages of the hydrogen supply, of the feed and of the wash water's header, which must stop P-302 |
| `review-hydro-residue-rig` | U-400 stands joined and cabled |
| `review-hydro-residue` | The whole U-400; outages of the hydrogen supply and of the feed |
| `review-hydro-residue-aged` | The whole U-400 on 500 h old catalyst |
| `review-hydro-cracker-rig` | U-500 stands joined and cabled |
| `review-hydro-cracker-loops` | Both reactors of U-500, no column |
| `review-hydro-cracker` | The whole U-500; outages of P-502 (H-502 must go out by itself) and of the hydrogen supply |
| `review-hydro-cracker-aged` | The whole U-500 on 7,000 h old catalyst |
| `review-refinery` | The plot built: every unit joined and by its rack, the 19 lines between them, the 20 check valves marked unit boundaries, every station cabled; nothing set |
| `review-reaction-start` | The world as its first load makes it, until every unit's settings are in and no chunk is held for it; every piece of a station's page has a place. It writes each station's page to `run/review-world/station-sheets`, for `TestWorldSheets -Dpages` |
| `review-reaction-build` | The world's own build: all units and the lines between them fitted and their stations cabled at once, nothing set; in the last 1,200 of 2,400 ticks no network solves, and all are at rest |
| `review-reaction-world` | The world's units set as the world sets them, side by side, until each has reached all its marks; then the solvent goes round until each absorber treats its gas, the waters go round and U-600 and U-700 stand at their sets on three reports in a row, no island held; P-302 stopped at its box for a report, and the same again. It logs the longest accepted job of each network by its counters |

The unit runs only watch (`UnitRun`; an outage is the one thing they do to the plant). They log the tick at which each mark of the unit is first reached (`HydroUnitRig.marks`: hydrogen at each reactor, each reactor's oil, the column on its table: a flow that is set at 95 % of its set, one the plant makes at three quarters of its sheet's figure, each product, the levels), the hottest bed, the oil pumps' stops, the compressors' least suction pressure and most power, each controller box's status where it changes, and every solve over 5 s with its steps taken and refused. They save the world every 100 ticks in the first 500 of an outage and the first 1,000 after the supply returns (`run/review-world/holds/<unit>-<tick>/data`). They fail on a bed over 500 °C, a low-pressure drum over its limit, a network held for 600 ticks, and reports that stay off the unit's sets. `AgedCatalyst` ages the catalyst on the stored sheet's streams.

The column world's batches: `review-operation` (the crude unit), `review-vacuum` (the vacuum unit alone), `review-vacuum-use` (stopped, cut back and short of fuel, feed or motive steam in turn), `review-vacuum-ring` and `review-vacuum-screw` (on a vacuum pump) and `review-test-world` (both units as the world builds and starts them; it fails where a controller box's alarm sounds on the way or any alarm stands at the end), all in `ColumnOperationReviewWorld`; `review-column-test-world` (the plant, from `tools/column-soak/`); `review-control-yard` (`ControlYardGameTests`, the station and the wall on the plant) and `control-example-1` to `-8` (`ControlExamplesGameTests`), which run only when named. The soaks of both worlds: [verification.md](verification.md#measurement-tools-beside-the-lane).

## Traps

- A loop's gas is no longer pure hydrogen: what the reactors make of methane and carbon monoxide leaves by the 1 % purge alone, so U-400's treated gas settles at 80 % hydrogen over many rounds. The sheets start their recycles near that answer (`LOOP_GAS`); from pure hydrogen the solver took the slow climb for a trace that never settles.
- A set point changed in a unit's class makes its sheet, its sizes and its case stale together. Correct them from the unit's test, not by hand.
- Only the review runs call `HydroUnitRig.book()`. In the world itself `crossing` reads the published flow and `sulfur` the unit's port instead.
- A flowmeter counts along its pipe as the pipe was laid, so it may read a stream below zero: every program compares a flow's size.
- A program takes its fail action on a scan without a reading. A rebuilt network's pipes hold their last reading until it has solved, so they give none only where nothing was read before.
- The review runs are `paced`: each tick waits for the solves. The world itself is not.

**Snapshot:** `e88b2d8d1`, 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption).
