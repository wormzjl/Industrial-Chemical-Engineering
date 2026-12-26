# Verification: the test map, the GameTests and the compatibility corpus

Up: [code guide](README.md). The tasks and the final lane: [verification.md](verification.md). The regression, junction lines, campaigns and determinism: [verification-campaigns.md](verification-campaigns.md). Each subsystem's chapter names its own gates in its "Tests and gates" section; this chapter is the map across them.

## Read this when

- You need the test class that pins a rule, or the `--tests` filter and task that reach it.
- You change a facts schema, a shape field, a saved NBT tag, an enum constant or a layout, and must add a corpus image or update the layout table (AGENTS.md, "Saves and data formats").
- A GameTest fails, finds a leftover from another test, or a GameTest world must be fresh.
- A structural gate fails: `LayeringTest`, `ClientBoundaryTest`, `FormatsTableTest`, `EngineDigestTest`, `DeterministicMathSourceTest`, `LanguageFilesTest`.

## What it does

The tests live under [`src/test/java/com/wormzjl/icheme/`](../../../src/test/java/com/wormzjl/icheme/), one package per production package they pin, and the GameTests under [`src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/`](../../../src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/). Unit tests run without a Minecraft server but with its classes on the class path, so codecs and NBT round-trip for real. Save compatibility is held by gates that read checked-in old saves under `src/test/resources/compat/` (never player worlds). Structural gates read the sources as text: the layer imports, the client boundary, the formats table, the math facade.

## Class map

The test packages and which task runs them. Paths under `src/test/java/com/wormzjl/icheme/`.

| Package | Pins | Task |
|---|---|---|
| root | `LayeringTest` (the import rules between the top-level layers, read from the sources), `ClientBoundaryTest` (no common class names a client class), `FormatsTableTest` (every constant `FORMATS.md` names has the value it states) | `test` |
| `science/column/v3/**` | The V3 column: residuals and Jacobian, initializers and neural seeds, side draws, pumparounds, steam, hydraulics, water ([column-v3.md](column-v3.md)) | `columnGates` |
| `science/equipment` | Geometry, layouts, designs, saved shapes; the cable router (`SubBlockRouteTest`: the brief's gland runs' points and radii, chains on axes for every pair of face points, reversal, edge points never failing, the lookup bound, a chain independent of end-leg limits and of its start face, closed seams) and its drawn bends (`CableBendMeshTest`: runs meet ring to ring at every seam, no tube past its seam, each bend's tangent rings at the rule's radius, no collar on a crossed face, the marker band on the tube, every cell drawn alone) ([equipment-geometry.md](equipment-geometry.md), [equipment-designs.md](equipment-designs.md), [equipment-structure.md](equipment-structure.md)) | `equipmentGates` |
| `science/fluid/**` | The network step, laws, solver, thermo port, topology, transport, conversion, `DeterministicMath` ([fluid-step.md](fluid-step.md), [fluid-laws.md](fluid-laws.md)) | `test`, `fluidScienceTest` |
| `science/thermo/**` | The kernel, the equilibrium engine (`phase/`, `EngineDigestTest`), water, the qualification families `G3F*`, `G4F*`, `G5F*` (`qualification/`), the Helmholtz oracle (`reference/`) ([equilibrium-engine.md](equilibrium-engine.md), [thermo-kernel.md](thermo-kernel.md), [materials.md](materials.md)) | `test` |
| `science/material`, `science/math` | The catalog, packages, revisions, assays; the math helpers | `test` |
| `science/solute`, `science/reaction`, `science/combustion`, `science/integrity`, `science/pollution`, `science/control`, `science/purifier`, `science/adsorption` | Solutes and salts, reactions, burners and combustion mechanisms, wall fouling, corrosion and erosion, the pollution field, control programs and laws, the placeholder purifier's split, the swing bed and its cycle | `test` |
| `science/machine`, `science/plant/**`, `science/assembly`, `science/flowsheet/**`, `science/tutorial/**` | Machine laws; the running column and the port arithmetic; assemblies; the process simulator and its sizing; the tutorial | `test` (the slow flowsheet classes in `holdGates`) |
| `runtime/**` | The engine, islands, scheduler, certificates, checkpoints, facts, presentation, heat coupling, columns and stills in the world, instruments, control, power, pollution; held islands from players' captures (`HeldIslandCapturesTest`); the hydroprocessing units' reactors, gas purifier and gas loop at full rate on their stored sheets (`HydroReactorWorldTest`, `PurifierWorldTest`, `HydroLoopWorldTest`, all in `holdGates`) ([runtime-engine.md](runtime-engine.md), [runtime-saves.md](runtime-saves.md)) | `test`, `fluidRuntimeTest`; slow classes in `holdGates` |
| `testworld` | The column test world: the crude unit's sheets (`CrudeUnitSimulatorSheetTest`), the builder's cable routes, the control yard, its examples and cable tree, the forced chunks, the desalter's inlet. The reaction test world: its presets, row and flag (`ReactionTestWorldTest`); each unit's sheet, sizes and stored case (`HydroDieselUnitTest`, `HydroResidueUnitTest`, `HydroCrackerUnitTest`, on `HydroSizing` and `HydroChecks`) ([test-worlds.md](test-worlds.md), [wired-control-power.md](wired-control-power.md)) | `test`; the three unit classes in `holdGates` |
| `network` | The wire codecs (column, inspection, equipment, assembly, tutorial) | `test` |
| `world/**` | Sent designs, names, pipe and rack NBT, floating roofs; items and menus | `test` |
| `client/**` | The GUI kit and builders, the simulator's screen, the tutorial's screens, effects, LOD ([client-kit.md](client-kit.md)) | `test`; slow flowsheet classes in `holdGates` |
| `fluid/benchmark`, `fluid/support` | `FluidSolverRegressionTest` and its harness; shared test helpers | `fluidSolverRegression`; helpers |

Test overlays outside `data/` keep every other test on the game's catalog: `PilotCryogenicTestCatalog` (the cold fuzz's package too), `TiaJuanaTestCatalog` with `TiaJuanaExtension`, `PilotAqueousTestCatalog`.

## Main flow

To prove a change: read `build/test-results/<task>/` first, since a stored pass stands; then run `affected.mjs select --since <last pass>`, which picks the test classes from their recorded methods and load sets, and run its `PICK` lines in the tasks they name ([verification.md](verification.md)). The filter tables below say which classes pin an area; they are no run list.

## Contracts

**Structural gates** (all in `test`):

| Gate | Rule | How to read a failure |
|---|---|---|
| `ClientBoundaryTest` | No common class of `src/main/java` names `net.minecraft.client`, `net.neoforged.neoforge.client` (its model data excepted), a type of the `client` package, a client integration class or a client mixin; a common class reaches the client through `ClientHooks`; the exceptions are named in the test with their reasons. Every `src/main/java` change selects it (`readers.txt`) | Route the call through `ClientHooks` ([client-rendering.md](client-rendering.md)) |
| `LayeringTest` | A layer never imports or names by full name a type of a layer it may not (`science` imports nothing from `runtime`, `world`, `network`, `client`, …); package rules inside layers; a rule never leaves the test | Move the reference to the layer it belongs to; `node tools/code-guide/map.mjs` prints the matrix |
| `FormatsTableTest` | Every constant `documentation/reference/FORMATS.md` names (`Class#FIELD`) has the stated value | Change the code and the row together |
| `EngineDigestTest` (`science/thermo/phase`) | About 430 TP, PH, UV and onset requests on nine engines, one line of raw bits each, equal to `src/test/resources/thermo/engine-digest.txt` | A moved line is a moved result; record only with `ICHEME_ENGINE_DIGEST_RECORD=true` on a reviewed move |
| `DeterministicMathSourceTest` (`science/fluid`) | No non-correctly-rounded `Math`/`StrictMath` call or `Math.random` outside `DeterministicMath` in `science`, `runtime` and `fluid/benchmark` | Route the call through the facade |
| `LanguageFilesTest`, `UnitTextTest` (`equipmentGates`) | Every lang file has en_us's keys, no key twice, the same arguments; every unit text fits its widths in every language | Run only after the translation commit (AGENTS.md, "Translations") |

**Compatibility gates** read every image of their corpus; a missing image of the current revision is written under `build/compat/` and fails the test, and only that new image is copied in. An existing image is never re-recorded to make a gate pass (sheet files are the exception: `compat/flowsheet/` gets no compatibility work, so a sheet format change re-records it).

| Corpus under `src/test/resources/compat/` | Reader | Holds |
|---|---|---|
| `fluid/schema-<n>/`, `fluid/schema-<n>-<case>/` | `FluidFactsCompatTest` | The fluid checkpoint of the baseline facts schema (37), and cases of it: `buffers`, `grid` (lines on the grid rack), and the steam units' `boilers`, `boiler-slot`, `towers`, `internals` (a drum's internals), `relief` (the RELIEF account), `feeder` (a solid fire's slots) ([steam-generation.md](steam-generation.md)); `reactors` (a trickle-bed reactor), `reduced` (a zone's catalyst with a reduced share), `hardened` (one with sites under hardened coke), `product-pumps` (a column's pumps on its products), `purifiers` (an adsorber set's product pressure and three accounts), `adsorber` (a set's sequencer settings, charge and holdup) |
| `equipment/shapes-<n>.snbt`, `repairs-exchanger-types.snbt` | `EquipmentShapeCompatTest` (`equipmentGates`) | Saved shell tags per shape-field revision; the exchanger-type repairs |
| `layouts/layouts.txt`, `layouts/crossflow-pipes.txt` | `EquipmentLayoutGoldenTest`, `CrossflowEquipmentTest` (`equipmentGates`) | What reference shapes place; the one file a change rewrites, after review |
| `constructor/designs-<n>.snbt` | `CrossflowEquipmentTest` | Constructor drafts |
| `accessories/schema-<n>.snbt` | `AccessoryStoreCompatTest` | The accessory store per facts schema |
| `pipes/pipe-<n>.snbt`, `racks/rack-<n>[-grid].snbt` | `PipeLineCompatTest` | Pipe joints and paints, rack lane copies, the grid rack |
| `line-pieces/` | `LineContractTest` | Lead copies |
| `control/control-<n>-<case>.snbt` | `ControlSystemTest` and the facts tests of `runtime/control` (`AlarmSoundTest`, `AlarmSettingsTest`, `HandFactsTest`, `ProgramFactsTest`, …) | Control facts per schema: alarms and their sound, hand, hosted controllers, places, power, programs, sensors, set points, streams, trends, walls and their source |
| `control-blocks/` | `DcsConsoleGameTests` | A DCS block's saved tag |
| `pollution/pollution-<n>[-damaged].snbt` | `PollutionStoreCorpusTest` | The pollution store per schema |
| `simulator/designs-<n>.snbt` | `SentDesignTagsTest` | A simulator block's sent designs |
| `names/names-1.snbt` | `DeviceNamesCompatTest` | Device names |
| `presets/` | `V3ClientPresetsTest`, `V3ColumnTemplateTest` | Old template schemas |
| `flowsheet/format-<n>*.json` | `FlowsheetFileTest`, `WiringTest` | Sheet files of the current format |

`.gitattributes` stores `compat/**/*.dat` and `*.bin` as binary and `*.snbt` as `-text`; `src/test/resources/science/thermo/coolprop/**` is `-text` so its README's SHA-256 stay verifiable.

**Held-island captures** (`src/test/resources/fluid/held/<name>/`, its README; loaded on the compound list they were saved on, `FluidTestSupport.beforeTheAmines`): each folder is a held island cut out of a player's or a probe run's save with the save's own codec (the core record and gzipped packs), with the islands that hold its exchangers' partner sides and the cut desalter of a port node among them. `HeldIslandCapturesTest` (a slow gate class: `holdGates --tests '*HeldIslandCapturesTest'`) reloads each as a server starts it (one synchronous worker, factor 4), asserts it loads on the `EXACT` route, runs it to the retry, asserts the island commits its slice with no hold, and checks one physical outcome. `tools/load-hold/HeldCaptureScratchTest.java` writes a capture. A format change that drops the captures' state fails the `EXACT` check: write the capture again from the save copy, or retire the case.

**GameTests** (source set `fluidGameTest`, its own mod `icheme_fluid_test`, `FluidTestMod`; never in the production jar). Namespaces: `icheme_fluid_test` and `icheme_dense_test` (`DenseFluidGameTests`, its own `empty` template; both in `runFluidGameTestServer`, the lane's step), `icheme_column_test` (`ProcessSimulatorGameTests`, `runColumnGameTestServer`), `icheme_review` (review worlds, not gates), `icheme_fluid_benchmark` (`FluidServerBenchmark`). The fluid namespace's classes:

| Class | Holds |
|---|---|
| `FluidHarnessGameTests` | Unloaded-chunk simulation, sparse solver loading, the empty-world check, the deliberate-failure proof |
| `FluidCheckpointGameTests` | A resting tank reloads certified, on the exact route |
| `FluidPresentationGameTests`, `FluidPacketGameTests`, `FluidCompletionBudgetGameTests` | Open replays the snapshot and follows the bucket; handlers refuse invalid, stale, distant, read-only and flooded edits; the routing budget per tick |
| `FluidPhasePortGameTests`, `FluidPumpStartupGameTests`, `SolidPhaseGameTests`, `FluidPropertyReloadGameTests`, `MaterialReloadGameTests` | Phase outlets, a hot pump's start, filter capture and recovery, a property reload, an atomic `/reload` |
| `ChunkLoadGameTests`, `DrawnJointGameTests`, `RegistryFirstGameTests` | Joints drawn from the registry; an in-line machine's joints; the world re-aligned to the registry |
| `EquipmentCompatGameTests`, `EquipmentProtectionGameTests` | A cell's layout revision on load, the skylight restate, a retired kind removed whole, a blocked refresh retried; protected removal and deconstruction |
| `PipeLayingGameTests`, `ConduitLayingGameTests`, `CreativePowerGameTests`, `DcsConsoleGameTests` | Laid lines and racks, a column nozzle's largest pipe; the placement adapter for cables; creative power; the DCS console |
| `PowerSocketLayingGameTests` (`power-socket-laying`, `power-socket-sizes`, `socket-every-equipment`, `power-socket-route`) | A cable from an off-centre gland takes the face points `SubBlockRoute.solve` gives (`power-socket-route`); power and data cables preview and lay to an air cooler's leg-case glands at each heading, bound to the glands; they preview to every bay width and to banks of 3 by 1 and 2 by 2 bays; they preview to every gland of every equipment kind (each designed kind at its least size, an electric still, two drums, a column) at each heading (about 18 s) |
| `AssemblyGameTests`, `ColumnOperationGameTests`, `TutorialUnitGameTests` | Assemblies validated and reverted; a column runs in its plant, a DCS runs it; the guide's small tower at its design feed |
| `ControlLoopGameTests`, `LevelLoopGameTests`, `ReliefFlareGameTests`, `ProcessControlGameTests`, `ConverterGameTests` | A flow loop; level loops on the control cadence; relief to a flare; a valve's fitting across a refresh; converters both ways |
| `ShaftTrainGameTests`, `ElectricGameTests`, `PumpHealthGameTests`, `CreateCouplingGameTests`, `CoolingTowerGameTests` | Shaft trains, FE stores, pump wear and repair, a Create coupling (passes at once without Create), a tower bank |
| `HostedValveGameTests`, `DriveControlGameTests`, `HeatMoverControlGameTests`, `ValveSignalGameTests`, `ControlProgramGameTests`, `ControlHandGameTests` | A valve's, a drive's, a generator's, a heat side's and an in-line pump's own controllers; a valve regulates only on a linked, selected sensor; a box's saved program; Hand and Acknowledge |
| `ConsoleOpenGameTests`, `PlantSheetGameTests`, `DisplayWallGameTests`, `AlarmBeaconGameTests`, `CompositionSensorGameTests` | A console opens a unit's page; the Flowsheet page's plant sheet; the display wall's record; the alarm beacon; the composition sensor |
| `AccessoryInstallGameTests` (batch `accessory-item-install`), `AccessoryPipePortGameTests` (`accessory-pipe-ports`), `SocketLeadCleanupGameTests` (`socket-lead-cleanup`) | Inline fittings, a pipe safety valve and gauges installed beside pipes and solid blocks; relief outlets and blanketing inlets anchor and join laid pipes; removal and dismantling detach leads, loaded lead copies follow their sockets |
| `PipelinePaintGameTests` (`pipeline-paint`, `nozzle-paint`), `RefineryPipePaintGameTests` (`refinery-pipe-paint`) | Paint on selected pipes and a shell, on a pipe a column's flow owns, on each connected nozzle; the generated refinery pipe and its nozzle |
| `ExchangerChunkGameTests`, `SecondaryNodeBindingGameTests`, `StillFuelGameTests`, `UnloadedWaterIntakeGameTests`, `UnloadedPollutionGameTests` | Unloaded chunks: an exchanger's valve released by a remote edit, a shell side bound alone, a still's fuel, an intake's pool, a blast on unloaded equipment; a solid still's item ports and feeder (`StillFuelGameTests` batches `still-feeder`, `still-feeder-menu`) |
| `ShellBoilerGameTests` (`shell-boiler`, `shell-boiler-ports`), `KettleSteamGameTests` (`kettle-steam`) | A shell boiler registers as a boiler unit and fires, a solid one's item ports its only item faces; a kettle in steam service on its least shell (1.25 m, 4 m tubes) raises steam into a full-bore line ([steam-generation.md](steam-generation.md)) |
| `HydroReactorGameTests` (`hydro-reactor`, `hydro-reactor-residue`, `hydro-reactor-treater`, `hydro-reactor-cracker`), `HydroPurifierGameTests` (`hydro-purifier`) | The reaction test world's four reactors and U-400's adsorber set, each alone at full size on its unit's stored sheet: placed as a structure and piped at the unit's bores, it makes what the sheet makes. The set has no adsorbent there, so it stays shut and `hydro-purifier` does not pass ([test-worlds.md](test-worlds.md)) |
| `AdsorberGameTests` (`adsorber`) | An adsorber set charged through its menu; a removed set drops its adsorbent ([adsorption.md](adsorption.md)) |
| `CrudeOilGameTests`, `GasIntakeGameTests`, `LiquidHopperGameTests`, `WaterIntakeOutfallGameTests`, `DefaultNameGameTests`, `IntegrityGameTests` | The crude oil fluid; the gas intake; the liquid hopper; the water intake and outfall; default plant tags; breached walls |
| `GroundPollutionGameTests`, `PollutionBlastGameTests`, `PollutionBreachGameTests`, `PollutionEffectsGameTests`, `PollutionMeterGameTests`, `PollutionMonitorGameTests` | The ground store; ignition and blasts; a blast breaching equipment; the effects pass; the meter; the monitor |

Namespace `icheme_review` (`runReviewWorldServer`; `-PreviewBatch=…` runs only the named batches, and some tests, the control yard's and examples' among them, run only when named): `ColumnReviewWorld`, `ColumnOperationReviewWorld`, `ColumnFailureModesReviewWorld`, `HeatExchangerReviewWorld`, `ExchangerRestartReviewWorld`, `ControlYardGameTests`, `ControlExamplesGameTests` (each example's data cables meet across every joined face and bind their sockets, `cabling`), and the reaction test world's `HydroReviewWorld` (U-300), `HydroResidueReviewWorld` (U-400), `HydroCrackerReviewWorld` (U-500) and `ReactionReviewWorld` (all units by the world's own build and starts); their batches and what each proves: [test-worlds.md](test-worlds.md#tests-and-gates).

Helpers: `AgedCatalyst` (a reactor's catalyst after the unit's `COKED_HOURS` on a stored sheet), `TankCharge`, `FluidContentionProbe`, `EquipmentTestCleanup`, `EquipmentPermissionChecks`, `LayingTestCommands`, `FixtureChunks`, `FluidGameTestBatches`, `ReviewBatch` (the named batches; `HOLD`, `-PreviewHold=<ticks>`, holds `review-operation`'s plant after DONE, [verification.md](verification.md)).

## Laws and constants

- A GameTest structure is one cell; vanilla rings it with barriers, so a rig that needs free cells starts at x and z 2. Areas are not cleared between runs and grid slots keep advancing: a test removes what it registers, or a later one finds it (the empty-world check fails).
- A GameTest server does not pace its ticks: a tick budget is not time for work on another thread; a test that reads light waits for the light engine's queued work.

## Formats

The corpus images are old saves of the formats in [FORMATS.md](../FORMATS.md); a facts-schema or shape-field change adds one (AGENTS.md). State formats get no image: a mismatch drops the state.

## Tests and gates

The classes that pin each area, by task (a run takes only what `select` picks):

| Area | Filter |
|---|---|
| A saved fact, shape field, enum or layout | `equipmentGates --tests '*EquipmentShapeCompatTest' --tests '*EquipmentLayoutGoldenTest' --tests '*EquipmentRefreshTest'`; `test --tests '*FluidFactsCompatTest' --tests '*FluidCheckpoint*Test' --tests '*AccessoryStoreCompatTest' --tests '*PipeLineCompatTest'` |
| A pipe fitting, a mover's ports, a gauge | `test --tests '*PipelineFittingTest' --tests '*PhysicalFluidTopologyTest' --tests '*GaugeAccessoriesTest'` |
| The laying tool, racks, joints | `equipmentGates --tests '*PipeRouteTest' --tests '*PipeRackGeometryTest' --tests '*LineGeometryTest'`; `test --tests '*PipeLineCompatTest'` |
| A running column | `test --tests 'com.wormzjl.icheme.science.plant.column.*' --tests '*ColumnRunTest' --tests '*RegulatingValveHoldTest'` |
| Assemblies | `test --tests 'com.wormzjl.icheme.science.assembly.*' --tests 'com.wormzjl.icheme.runtime.assembly.*' --tests '*AssemblyNetworkCodecTest'` |
| The process simulator | `test --tests 'com.wormzjl.icheme.science.flowsheet.*' --tests 'com.wormzjl.icheme.client.gui.flowsheet.*'`; the slow classes with `holdGates --tests` |
| The swing bed, its cycle and the adsorber set | `test --tests 'com.wormzjl.icheme.science.adsorption.*'`; `holdGates --tests '*PurifierWorldTest'` |
| A hydroprocessing unit of the reaction test world | `holdGates --tests '*HydroDieselUnitTest'` (or `HydroResidueUnitTest`, `HydroCrackerUnitTest`); its reactors and purifier: `holdGates --tests '*HydroReactorWorldTest' --tests '*PurifierWorldTest'` |
| The engine and kernels | `test --tests 'com.wormzjl.icheme.science.thermo.*'` with `EngineDigestTest`; chain-100 exact |

## Traps

- `fluidScienceTest` and `fluidRuntimeTest` miss the engine, the catalog and the column; only `test` and `columnGates` reach them.
- The test classes `G3F1`..`G3F10`, `G4F1`, `G4F2`, `G5F1`..`G5F6` and the "gate G0 to G6" of the thermo qualification are thermo families, not lane steps.
- A test that edits a structure cell goes through `EquipmentPermissionChecks`; plain writes are refused by the protection.
- Benchmark worlds must be fresh: `prepareFluidBenchmark` refuses an existing one.

**Snapshot:** `e88b2d8d1`, 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption).
