# Equipment: the kinds' designs, columns, storage and machines

Up: [code guide](README.md). Shapes, cells and collision: [equipment-geometry.md](equipment-geometry.md). Placement, saves, refresh and the constructor's server side: [equipment-structure.md](equipment-structure.md). The machines' laws: [rotating-machinery.md](rotating-machinery.md); heat sides: [heat-exchangers.md](heat-exchangers.md); the plant round a column: [machine-assemblies.md](machine-assemblies.md); a new kind joins the process simulator: [process-simulator.md](process-simulator.md) and AGENTS.md "New equipment". Before you build, change or review a model, read the `models-and-sfx` skill ([SKILL.md](../../../.claude/skills/models-and-sfx/SKILL.md)).

## Read this when

- You add a unit kind, change a kind's sizes, rows, datasheet lines, moving parts, drawing or layout revision.
- A pump, compressor, steam turbine, motor, generator or gearbox has the wrong size for its design point (`MachineDuty`), its shaft end does not meet a shaft block, or its terminal cell is misplaced.
- You change a column's trays, component design, member counts, operating point, where a side nozzle stands or which side it faces, its platforms and ladders.
- You change a floating-roof tank's or a sphere's proportions, ports or access, a converter's tanks, a still's options, a flare's tip or a chimney.
- You change a datasheet number or a sizing rating (`UnitRatings`), or what Import lands (`SentDesign`).

## What it does

Every kind but the drum and the column has one design, a `UnitDesign`, found by `UnitDesign.of(kind)`. A design states its constant sizes, constructor rows and moving parts in one `Sizes` record, its declared layout revision with them; it overrides only what it computes, and its `build` draws the unit with the shared kit, `ProcessUnit`. A design uses the kit, never another design's file. Machines carry a design point (`MachineDuty`), a fact of their shape. A column is laid out by its trays (`ColumnTrays`) and dressed by `ColumnStructure` (cladding, platforms, ladders, davit, process nozzles); its component design (`ColumnComponents`) says what its plant needs, and `ColumnDesign` is what a process simulator saves or sends. `UnitRatings` holds the datasheet and sizing ratings the kit, the designs, `HeatSides`, `UnitDesign` and the sizing classes share.

The cabin and vertical heaters use braced supports and an underfloor fuel manifold with joined corners. Its metal pipes and fittings share the native pipeline satin pass.

## Class map

Paths under [`src/main/java/com/wormzjl/icheme/science/equipment/`](../../../src/main/java/com/wormzjl/icheme/science/equipment/). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| **The design framework** | | |
| `UnitDesign` | One kind's sizes, rows, datasheet `Line`s, `moves`, `outlets`, `build`, `held`, `layoutRevision`; the `Kind` to design map (`of`); `soundGain`, `soundPitch`, `driver`; a machine's design point (`hasDuty`, `duty`, `size`, `length`, `step`, `check`) and ratings (`ratedRpm`, `designSpeed`, `ratedPower`, `pumpRating`, `compressorRating`, `vacuumPump`, `primeMoverModel`, `steamCoil`, `coilSurface`, `coilPassage`, `displacement`) | 574 |
| `Sizes` | A design's constant sizes, rows, moving parts and `layoutRevision`; `COMPUTED` where the design overrides | 45 |
| `ProcessUnit` | The shared drawing kit (solids, nozzles, pipes, motors, decks, ladders, stairs, wound stairs, stair towers, tables, the machines' pieces, `shaftEnds`, `terminalBox`, `serviceAnchor`, `feeds`, `loadShaft`, `damper`, `openSkirt`, the heaters' parts, the generators' family (`generator`, `alternator`, `airCooled`, `turboBody`), `hazard` (a part a safety sign names), `round` (a round body's outline through `RoundOutline`)); `minSupport`, `defaultSupport`; `Bank`, `Fans`, `Motion`, `MOTION_PERIOD`, `Floating` (its liquid's depth over `floor`); `of` caches built units | 3571 |
| `UnitRatings` | `design/`: the datasheet and sizing ratings: `tubeSurface`, `kettleShell`, `bundleFace`, `fans`, `fanDiameter`, `coverage`, `pumpFlow`, `pumpPower`, `pumpDischarge`, `stroke`, `compressorSpeed`, `compressorPower`, `displacement`, `heaterDuty` | 152 |
| `MachineDuty` | A rotating machine's design point (flow, head, polytropic head, power, poles, `Drive`, `Steam`, exhaust); `NONE`; `POWERS`, `MOTOR_POWERS`, `EXHAUSTS`; `speed` | 204 |
| `ConstructorDefaults` | Starting sizes for a new constructor choice | 37 |
| `SentDesign` | A unit's design as Send to block stores it: `tag`, `member`, `count`, `shape`, `column`; `MAX`, `MAX_TAG`, `MAX_COUNT` | 38 |
| `ExchangerType` | The exchanger configuration catalog (Standard, Low-dP crossflow) shared by construction, sizing and the heat sides | 71 |
| **Columns** | | |
| `ColumnTrays` | Trays at the solver's spacing, feed, draws, steam, pumparounds; `components`, `turns` (`Turn`, `SIDE_ROLES`, `MAX_TURNS`), `operating`; `bottomSpace`, `tangentLength`, `trayHeight`; `of(V3ColumnInput)`; `encode`/`decode`, `encodeTurns`/`decodeTurns` | 278 |
| `ColumnComponents` | A column's component design: `Condenser` (AIR_COOLER, EXCHANGER, AIR_THEN_WATER), reflux `Pump`, pumparound pumps, `Vacuum`, `ejector`, `kettle`, `Units` (member counts, `MAX_UNITS`), `Choices`, `resolve`, `named` | 290 |
| `ColumnDesign` | A design a simulator's column saved or sent: trays with components, operating point, diameter (`builtDiameter`); `layout`, `of`, `misfit`, `SideNozzle`, `sides` | 138 |
| `ColumnOperatingPoint` | The input a design was solved at, a fact of the shape: `of`, `fits`, `input`; `MAX_ID` | 167 |
| `ColumnStructure` | Cladding, platforms at manways, caged ladders, davit; the process nozzles in their stages' bands on their home sides, turning (`Rows`, `order`), `unplaced`, `sides`, `reboiled`; `plan` (`Rooms`); `davitTop`; `LAYOUTS` | 807 |
| `Access` | Decks, rails, caged ladders (`climbs`, `WALK_THROUGH`), `WoundStair`, player clearances (`PLAYER`, `MIN_DECK`) | 711 |
| `Manway` | A manway's neck, flange, cover and davit | 92 |
| **Storage and converters** | | |
| `TankDesign` | Floating-roof tank on a ringwall (4 to 40 m by 4 to 24 m): its sizes, rows and fixed nozzles; the drawing from `FloatingRoofParts` | 114 |
| `FloatingRoofParts` | The external floating-roof tank's parts, shared by the storage tank and a liquid converter's process tank from 4 m: `Plan` (sizes, `of`, `standing` on a converter's slab, `gaugePlace`, `rollingLadder`), fill height = shell less `FREEBOARD` 1 m, ringwall, top angle, the rim's safety grating, the access (a compact tank's rim ladder below `COMPACT_LIMIT` 6 m, the gauger's platform, the ring walkway from `RING_SIZE` 6 m, the straight climb), the client-drawn roof and rolling ladder (`floatingRoofTank`, `legs`: shorter legs on a shell under 4 m) | 414 |
| `SphereDesign` | Storage sphere on legs: wound stair (`STAIR_SIZE`), fixed VAPOUR and LIQUID ports | 310 |
| `DesalterDesign` | Electric desalter: a lying vessel on 2 m saddles, the service case's row free under it (2 to 5 m by 6 to 32 m), the crude and the wash water each through its own inlet and control valve behind the far head into a tee and a static mixer before the feed neck (drawn only), the oil outlet on a riser over the crown near the front with its pressure control valve on a horizontal run, the brine low on the front head with its interface valve on the neck, one transformer at the middle (two at the quarter points over `SECOND_TRANSFORMER` 20 m), each drawn in proportion to its rating (`transformerScale`, the cube root of its plan area over 56 m²) as a dressed transformer inside the box the plain tank took (`transformer`: bushing housing nozzle on the crown, skid, tank under a cover with lifting lugs, six radiator panels on headers on its east side, a conservator with relay pipe and breather), each transformer's LV terminal box on its west side fed from below by one conduit from the service case on the front saddle, up and round the shell `FEED_OFFSET` off it and along the crown (`feed`, `ProcessUnit.feeds`); its electricity sign on the front saddle under them; `planArea` D L, `probeStations`; its operating pressure, design feed rate and wash ratio are shape fields (`EquipmentShape.withOperatingPressure`, `withOperatingPoint`: not part of the layout) | 444 |
| `SubstationDesign` | Electrical substation, a power buffer (batch 2026-12-01-control-system, `SUBSTATION_LOOK_REVIEW.md`): on a slab at grade a switchgear kiosk with its breaker cubicles (`CUBICLES`), an oil-filled transformer scaled by the fourth root of its rating, and a row of battery cabinets (`MODULES`), one standard service case with its one power socket and its data socket; eight sizes (`POWERS`, 1 to 630 MW, every fourth R10 step) in the diameter field, no shape field of its own. Its buffer is no design figure: the capacity is `ElectricStore.bufferCapacity` (the rated power over 6000 ticks of play), its unit a `BufferUnit` ([wired-control-power.md](wired-control-power.md)); the `held` line shows the rating and the minutes a full buffer carries it | 309 |
| `TankPlacement` | The fixed placement frames of the supported tank grid | 75 |
| `ConverterDesign` | Fluid and gas converters: two tanks, the transfer line and cabinet (`CABINET` with its door); a liquid converter's process tank from `FLOATING_ROOF` 4 m across the floating-roof tank (`floatingRoof`, `tank`: `FloatingRoofParts` on the slab, its access on the outer side, no ring walkway; the catwalk lands on its rim grating, none where its rim is open to the rolling ladder), smaller ones a cone roof; `rated` (`TURNOVER`), `serviceHousing`, `reliefFoot`, `blanketFoot`, `gaugePlace` | 349 |
| `TowerBank`, `CoolingTowerDesign` | A tower's cell bank and both cooling towers ([cooling-towers.md](cooling-towers.md)) | 17, 210 |
| **Heat units** | | |
| `ExchangerDesign`, `KettleDesign`, `AirCoolerDesign` | TEMA AES exchanger, kettle reboiler, air cooler bank of bays (1.5 to 6 m by 2 to 12 m; two bundles above 3 m); an exchanger's and a kettle's body flanges at least `Mesh.boltLand` past the shell | 96, 97, 312 |
| `VerticalHeaterDesign`, `CabinHeaterDesign` | API 560 fired heaters. The cabin heater's hearth walkway, a side walkway under the eaves on walls of 6 m or more (one side-step ladder between, however long), a 1 m convection walkway (`ROOF_WALK`) round three sides of the convection section with its ladder up the back gable from a landing on posts, front galleries to every front port at a walkway's level or a level of their own, the convection ports' deck at the convection walkway's level, back galleries at every walkway level | 216, 502 |
| **Machines** | | |
| `PumpDesign`, `CompressorDesign`, `CentrifugalCompressorDesign` | Casings by design point: an OH2 or BB2 pump of one stage, a BB5 barrel of more (`variant` `.barrel`, `barrelPump`; `HEADS`, the R10 steps to 3,000 m with 300 m kept; the datasheet's stages line), the 50 mm OH2 to 97 m (2 poles) with its shaft at 0.5 m on a thin channel baseplate and foundation (`lowShaft`, `THIN_PLATE`, `THIN_GROUT`, `LEAST_FOUNDATION`); an API 618 frame with a crankcase door on each throw; an API 617 barrel | 561, 302, 228 |
| `SteamTurbineDesign`, `SteamTurbineTrain` | The one steam turbine kind (`front`, `sections`, `drops`, `DEFAULT_STEAM`, `CONDENSING_EXHAUST`, `DRAFT_STEAM`, `DRAFT_EXHAUST`) and its drawing (stepped barrels, `hood`, `pedestal`, the LP casing) | 406, 579 |
| `MotorDesign`, `GearboxDesign` | Motor and generator (the frame holds the service case at the shaft end, `EquipmentServices.atShaftEnd`; `serviceAnchor` is its fallback; the FE fed to the terminal box, a generator's on its -x side); a parallel-shaft gearbox as a split casing: the lower casing finned along both sides (`GEARBOX_FINS`), the bolted split flange on the shafts' line (`splitFlange`, `GEARBOX_FLANGE`), the cover over it with its bolted inspection cover (`GEARBOX_COVER`) and breather | 235, 186 |
| `VacuumPumpDesign`, `EjectorDesign` | Liquid ring and dry screw vacuum pumps (models from `VacuumPump`); a steam ejector | 287, 119 |
| `PlungerPumpDesign` | A triplex plunger pump (models from `PlungerPump`, size the model's number): a monoblock on its base with its power end, cradle, cover, dampener and riser | 224 |
| `PrimeMoverDesign` | V-bank combustion engines with end radiators and guarded animated fans. Exposed gas turbine packages have an integral stack and optional steam heat recovery. Both exhaust layouts use the same stack geometry for a given duty. A gas turbine's body starts `TURBINE_SLEEVE` (1.45 m) behind the exhaust duct's neck, so its nozzles keep their blocks; `TURBINE_LAYOUT_REVISION` 19 (engines 7). | 1891 |
| **Other units** | | |
| `BatchStillDesign`, `BatchStillOptions` | A batch still (`StillPlan`, `FUEL_BORE`) and its options, a fact of its shape | 475, 107 |
| `FlareStackDesign`, `ChimneyDesign` | An elevated flare by its tip; a steel stack or a brick chimney | 81, 159 |
| `CycloneDesign`, `AdsorberDesign`, `StirredReactorDesign` | Cyclones, adsorber beds, a stirred tank reactor | 498, 497, 471 |
| `TrickleBedReactorDesign`, `EbullatedBedReactorDesign`, `HydroprocessingParts` | The hydroprocessing reactors and their shared parts | 300, 457, 195 |
| `FccConverterDesign`, `FccConverterLayout`, `FccConverterBuilder` | The FCC converter: its numbers (`fits`) and its drawing | 74, 273, 622 |
| `DelayedCokerDesign`, `DelayedCokerPlan`, `DelayedCokerDrums`, `DelayedCokerDerrick`, `DelayedCokerStructure` | The delayed coker's sizes and layout, drums, derricks, frame | 60, 181, 298, 194, 111 |
| `GrateBoilerDesign`, `FixedBedGasifierDesign` | A grate boiler; a Lurgi fixed-bed gasifier | 815, 697 |
| `FluidizedBedBoilerDesign`, `FluidizedBedBoilerLayout`, `FluidizedBedGasifierDesign`, `FluidizedBedGasifierLayout`, `FluidizedBedParts` | The fluidized beds and their shared parts | 102, 761, 94, 613, 167 |

## Main flow

1. The constructor's rows come from the design (`UnitDesign` sizes and rows; `ConstructorDefaults` for a new choice).
2. `EquipmentShape` validates the sizes against the design's grid; a machine's sizes follow its design point (`UnitDesign.size`, `length`, `duty`).
3. `ProcessUnit.of(shape)` calls the design's `build` on the kit for the shape facing north and caches it; `ShapeRasterizer` lays it out ([equipment-geometry.md](equipment-geometry.md)).
4. A column: `ColumnTrays` gives its height and tray heights, `ColumnStructure.plan` its nozzles, decks and ladders; a design from the simulator arrives as `ColumnDesign` (checked by `of`, refused at Build by `misfit`).
5. The datasheet reads the design's `datasheet` lines and `UnitRatings`; the engine reads a machine's ratings through `UnitDesign` and `MachineRatings` ([equipment-structure.md](equipment-structure.md)).

## Contracts

- **One design per kind, the kit shared.** A kit piece two designs need goes into `ProcessUnit`, not into another design's file (`ProcessUnitTest.designsShareOnlyTheKit` scans the design files).
- **`Sizes` has no defaults.** Every design states every field; a value that depends on the sizes or on the design's own form stays an override, and its field holds `Sizes.COMPUTED`, `null` or `false`, never read. Its arguments are literals and compile-time constants (and `MachineDuty.MOTOR_POWERS`), since it is built while `UnitDesign`'s registry fills.
- **Layout revision.** `Sizes.layoutRevision` is 1 or more; a change of the design's box, cells or nozzles at any size raises it (a drum's and a column's are `ShapeRasterizer` constants). A placed structure whose cells another revision placed is rebuilt on load ([equipment-structure.md](equipment-structure.md)).
- **The built unit has no heading.** `ProcessUnit.of` builds for `shape.withFront(NORTH)`; no design reads `front`, so the four headings share one entry.
- **Machines.** Shaft ends join shaft blocks; a terminal cell carries the FE port. A pump's and a centrifugal compressor's law come from their design point; a gearbox has two ends.
- **Columns.** Each side nozzle stands in its stage's band (an inlet over its tray, an outlet under it) on its home side (feed and bottoms the front; reflux and pumparounds the right; vapour return, draws and steam the left), then turns to the 90° sides, then the opposite, before it changes row; a turned nozzle tries only its side. A column keeps its pipe blocks a free block apart (`Nozzle.crowds`); other kinds' nozzle pipes may touch. A column with components drops the vapour return unless the design has a kettle (`reboiled`); a column without components is an old column and has no assembly.
- **Component design**: the receiver (a lying drum with a boot), the reflux line and the control valves are always required and carry no field; the ejector is required below ambient top pressure, the kettle with a reboiler duty above 0; member counts run 1 to `ColumnComponents.MAX_UNITS` on each heat-transfer step; the pumps and the receiver take no count.
- **A sent design's count is not built**: the constructor builds one; the player builds `count` in parallel, and the assembly checks that number.
- **Storage**: a tank registers open (vents, overflows at its fill height); a sphere is a closed reservoir with a drum's physics.
- **Desalter on a sheet**: the simulator's `desalter` tile (`DesalterUnit`, `DesalterSizing`) reads the same law: the steady vessel's layers are the oil over a thin water layer (`DesalterField.WATER_LAYER`, 5 % of the volume, as its brine outlet drains the water), on the same `Separation.numbers`.
- **Desalter**: a closed reservoir on the lying drum's fluid geometry without a boot; its oil outlet (`LIQUID_OUTLET`) registers as `BOOT_HC`, its brine outlet (`BOOT_DRAIN`) as `BOOT_WATER`, its feed as `BULK` (`StructureRegistration.ports`). Its standard service case sits on the front saddle's end under the vessel, its lid out sideways, its data and FE glands along the vessel: each lead leaves the saddle's cells for a free cell within the cable's 4 m reach (`EquipmentServices.LEAD_REACH`, checked on the desalter only); the PSV has the front top flange (F2) and there is no blanketing flange. Its registration carries its grid plan area (`EquipmentShape.gridArea`, D L, into `FluidDeviceSpec.gridArea`), which makes it a desalter to the engine: its store is `ElectricStores.Kind.DESALTER`, rated at the field's power at 150 °C (`DesalterField.rated`), and its one FE port is the terminal cell inside that case (`ShapeRasterizer.terminal`); the case feeds its transformers by conduit, drawn only. A terminal point must lie in a cell with a surface: a cell the tank fills whole is no block. Its transformer hums (`Noise.Kind.TRANSFORMER`, the `transformer_hum` loop) at 62 dB at 40 kW of field, 10 log10 of the power, silent with no field.
- **Climbs** have no rest platforms: a caged ladder runs from deck to deck however long (owner 2026-12-01). `Access.climbs` gives only the wanted levels. Columns alone keep a landing at least every `ColumnStructure.MAX_CLIMB` (9 m), where the ladder changes side, so a slim column keeps nozzle rows free.

## Laws and constants

- Column height: top space, the trays at the solver's spacing, and the sump (`ColumnTrays.bottomSpace`: the level stack and the vapour return to the next whole metre, or D/2 where more), in whole metres (`tangentLength`).
- Ratings (`UnitRatings`): tube surface 75 D² L; a pump's flow at 3 m/s in the discharge and its power at `PUMP_HEAD` and `PUMP_EFFICIENCY` or its duty; a centrifugal casing's top rated head `PUMP_MAX_HEAD` (3,000 m), one stage's `PUMP_STAGE_HEAD` (300 m), and its stages `stages(head)` = max(1, ⌈head/300⌉); a pump of more than one stage is a BB5 barrel at every bore, its impeller one stage's, D = 60/(π n) √(2 g H / stages); a frame's speed at `PISTON_SPEED`; a fired heater's duty from `RADIANT_FLUX` and `RADIANT_SHARE`.
- Sound (`UnitDesign.soundGain`): a running loop's gain over the size range times the speed share to `SPEED_EXPONENT`; `soundPitch` from the rpm over the loop's (`PUMP_LOOP_RPM`, `MOTOR_LOOP_RPM`).
- Air cooler bays (`AirCoolerDesign`, `UnitRatings`): face = `finWidth` (bay - 0.22 m, - 0.12 m more with two bundles above `ONE_BUNDLE` 3 m) × (length - 1 - header); 1 to 3 fans (`fans`); a width's lengths run from `minLength` to `maxLength`, every one with fans over `FAN_COVERAGE` (1.5 m to 6 m long, 2 m to 9, 2.5 m to 10, 3 m and wider to `MAX_BAY_LENGTH` 12); least support max(3, ceil(0.6 D + 0.2 + 0.4 D + 0.35 min(D, 0.9))), default max(4, least); a bay longer than `POST_SPAN` 6 m has a post line at its middle; a two-bundle bay's posts and beams are `WIDE_POST` 0.3 m; fans above `SPEED_FAN` 2.35 m turn at its tip speed (`fanSpeed`).
- Motion (`ProcessUnit`): `FAN_SPEED`, `PUMP_SPEED`, `CRANK_SPEED`; `MOTION_PERIOD` holds whole turns of every speed. Kinds whose `moves` is true have parts the client turns ([client-rendering.md](client-rendering.md)).
- The converter's tank width sets shell height to 1.2 times the width, rounded to a whole metre with a 2 m minimum. `ConverterDesign.rated` is one tank's volume in `TURNOVER` seconds. In the constructor, an air cooler's bay width also sets its two-to-one bay length and default fan support. New vertical and cabin heaters also follow one constructor dimension. Their derived radiant heights and lengths are shared with Auto and Manual simulator sizing. Existing shape records keep their explicit dimensions.
- Machine design point lists: `MachineDuty.POWERS`, `MOTOR_POWERS` (IEC), `EXHAUSTS`; `speed` is 50 Hz synchronous.
- Machine size limits (kW in the code): `MachineDuty.MAX_GENERATOR` 400 MW (`GENERATOR_POWERS`); `MachineDuty.MAX_TURBINE` 300 MW (`TURBINE_POWERS`, from 55 kW), one casing to `SteamTurbineDesign.SINGLE_CASING` 45 MW and tandem casings above. A turbine expands straight through its sections (`SteamTurbineDesign.front`, `sections`; batch 2026-11-15-equipment-visual-design): HP or VHP steam through HP, MP and LP, MP through MP and LP, LP (`MachineDuty.Steam.LP`, 4.5 bar) through LP, to an exhaust of `MachineDuty.TURBINE_EXHAUSTS` (10 to 350 kPa, below the LP header); a saved back pressure keeps loading with fewer sections by the same rule. Up to 45 MW the sections are barrels of one casing (`SteamTurbineTrain.barrelStart`, each as long as its share of `drops`); above it, separate casings on one shaft joined by crossover legs. An LP-class turbine above 45 MW has no HP steam chest or trip-and-throttle valve: a single flow is an inlet belt and a casing flaring to 0.6 Dc with the exhaust hood (`SteamTurbineTrain.hood`: a ribbed box under an arched cover) at the rear only, a double flow the hood over its whole length; one inlet riser with a butterfly valve on the shaft line and a short exhaust neck on the hood's top (`SteamTurbineDesign.lpNozzles`). A unit's cells are the cells its facets reach, so a drawing change can move a layout row although no solid changed; every generator is round and its parts grow with its size (owner references, batch 2026-12-01-equipment-visual-refinements): to `ProcessUnit.AIR_COOLED_MAX` 300 MW the four-pole and low-voltage ones are one family (`ProcessUnit.alternator`, its size from 500 kW to 30 MW by the logarithm: the top terminal box grows and from `COOLER_FROM` 5 MW is the air-to-water cooler, the louvred ends become ribbed shields and the exciter housing); a two-pole one above `TURBO_GENERATOR` 20 MW and to 300 MW is a long stator on pedestal bearings with its cooler hood (`airCooled`); above `TOP_COOLER_FOUR_POLE` 80 MW and `TOP_COOLER_TWO_POLE` 200 MW the coolers are in the frame, their water headers on its flank; above 300 MW hydrogen-cooled (`turboBody`: smooth barrel, ribbed end shields, gas panel). Large surfaces use the smooth `SHELL` sprite.

## Formats

The shape fields a design reads (trays, components, turns, operating point, bank, duty, still options, vacuum) are saved facts read through `ShapeRepair` ([equipment-structure.md](equipment-structure.md)); the shape-field revision and its corpus are rows of [FORMATS.md](../FORMATS.md). The layout table `src/test/resources/compat/layouts/layouts.txt` records what reference shapes place.

## Tests and gates

In `equipmentGates` unless noted:

| Test | Proves |
|---|---|
| `ProcessUnitTest` | Every size of every kind on its grid (`everySize`); nozzles face their fluid and each neck clears at its own largest pipe; free pipe blocks; moving parts are the still parts set going; piston rods hide their ends; decks walked and ladders climbed, a player (`PlayerWalk`) gets off at each landing; climbs stop only at the wanted levels, a tall heater climbs to its floor in one; the 50 mm OH2 stands low where its motor meets it; the kit pieces; `designsShareOnlyTheKit` |
| `ColumnStructureTest` | Platforms, fenced decks, alternating ladders, side nozzles in their bands on their home sides or turned, unplaced nozzles listed, decks and davit clear of the nozzles' rooms, the vapour return with a kettle, trays from a calculator |
| `AirCoolerBayTest` | The larger bays rate as AIR_COOLER_BAY_PLAN.md says; every bay to 3 by 6 m keeps its face, support and fan speed; every listed bay builds, its fans in whole turns |
| `ColumnComponentsTest` | What a design requires; member counts in range; the trim count; a design whose nozzle finds no row is not saved |
| `EquipmentLayoutGoldenTest` | Every recorded layout equals `layouts.txt`; a changed layout whose revision did not rise fails first, naming the kind |
| `EquipmentRefreshTest` | Every kind declares one layout revision, 1 or more |
| `UnitTextTest` | Every kind's constructor and datasheet lines fit, in every language |
| `SteamTurbineSectionsTest`, `MachineRpmDesignTest`, `ConstructorDefaultsTest`, `CrossflowEquipmentTest` | Turbine sections; machine speeds; starting sizes; crossflow exchangers and their layouts |
| `CoolingTowerGeometryTest` | The towers ([cooling-towers.md](cooling-towers.md)) |
| `DesalterReservoirTest`, `DesalterDrawTest` (`test`) | A built desalter registers its three ports and a pipe joins it only at each nozzle's face; its outlets draw their own layers, the ledgers of each compound and of energy exact |
| `FlowsheetPaletteCoverageTest` (`test`) | Every kind has a simulator tile, port rule and lang line (AGENTS.md, "New equipment") |

Offline: `tools/new-units/` (sweeps every size through the walk, climb and pipe checks, quad counts), `tools/equipment-drawings/` (`update.ps1 -Check`, then `-Only <kinds>`; AGENTS.md).

## Traps

- A layout change fails `EquipmentLayoutGoldenTest` until its design's layout revision is raised and `layouts.txt` is updated (the test writes the new table under `build/compat/layouts/`); a moved nozzle pipe block needs the owner's approval (AGENTS.md).
- The layout table records three sizes per kind: a layout change confined to sizes between them is not caught.
- The simulator's Save design checks nozzles on the least skirt, the constructor on its own: a design saved fine can be refused at Build.
- A turned nozzle with no free row on its side leaves the column unbuildable until the turn is undone (Save design knows no turns).
- `withTrays` and `withFeed` drop a column's components; `withComponents(null)` drops its operating point.
- New kinds join the simulator (`FlowsheetCatalog`), the reference items and pages (`EquipmentInfoCoverageTest`, `GuideCoverageTest`, [tutorial.md](tutorial.md)); a renamed kind needs a `ShapeRepair` alias and an item alias.

**Snapshot:** `1da737731`, 2026-12-01.
