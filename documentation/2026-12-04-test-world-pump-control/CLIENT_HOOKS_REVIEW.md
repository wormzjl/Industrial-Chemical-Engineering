# Client hooks review

Batch 2026-12-04-test-world-pump-control, follow-up to the Codex GUI/runtime review's open item on client calls from
common code. Branch `claude/recursing-taussig-5514f5`, from the batch branch at `53817d828`.

## Expected behaviour

A dedicated server never loads a client class. A common class that must reach the client calls `ClientHooks.client()`
behind its own guard; the hooks do nothing until `IChemEClient.setup` installs `ClientHookCalls`.

## What the code did

The GUI review moved `InstrumentHosts`, `AlarmBeaconBlockEntity`, `ControlPanelBlockEntity` and `DisplayPanelBlock`
onto the hooks. Ten more common classes named client classes directly behind `isClientSide()` (or a path only the
client takes, such as `handleUpdateTag`). This worked only because the JVM resolves a method's references lazily.

## The change

Every remaining call goes through a hook, with each guard left exactly as it was; only the callee changed.

| Common class | Client call before | Hook |
|---|---|---|
| `CreativeMotorBlockEntity` | `DataControlRenderer.loaded/unloaded`, `RotationAnimation.discover` | `socketLoaded`, `socketUnloaded`, `rotationDiscovered` |
| `DisplayPanelBlockEntity` | `DataControlRenderer.loaded/unloaded`, `DisplayWallClient.loaded/unloaded` | `socketLoaded`, `socketUnloaded`, `wallPanelLoaded`, `wallPanelUnloaded` |
| `PollutionMonitorBlockEntity` | `DataControlRenderer.loaded/unloaded` (the monitor overloads) | `monitorLoaded`, `monitorUnloaded` |
| `EquipmentShellBlockEntity` | `MoverSounds`, `DriverSounds` + `ProcessStates`, `InstrumentRenderer.forget`, `WallWeeps` | `moverTracked/Forgotten`, `shellTracked/Forgotten`, `instrumentsForgotten`, `weepsTracked/Forgotten` |
| `FluidDeviceBlockEntity` | `MoverSounds`, `SightGlassRenderer.forget`, `InstrumentRenderer.forget`, `ValveTurns.CLIENT.apart` | `moverTracked/Forgotten`, `sightGlassForgotten`, `instrumentsForgotten`, `valveApart` |
| `FluidDeviceBlock` | `ValveTurnRenderer.clicked/turned` | `valveClicked`, `valveTurned` |
| `ModelledBlockEntity` | `PipeReflectionIndex.update/remove` | `reflectionUpdated`, `reflectionRemoved` |
| `EquipmentConstructorBlock` | `EquipmentClient.openConstructor` | `openConstructor` |
| `FieldGuideItem`, `EquipmentInfoItem` | `GuideClient.open`, `GuideClient.openPage` | `openGuide`, `openGuidePage` |

`DriverSounds` and `ProcessStates` were always called together, so they share one hook (`shellTracked`,
`shellForgotten`), in the same order. The equipment review's code (`32b58cd6d^1..4f989c177`) added no new client call
from common code; the sweep of the merged tree covered it.

## The guard

`ClientBoundaryTest` (beside `LayeringTest`, whose comment and string stripper it reuses) reads `src/main/java` as text.
It fails when a common class names `net.minecraft.client`, `net.neoforged.neoforge.client` (`model.data` excepted:
NeoForge ships it on both sides and common block entities return `ModelData`), a type of the `client` package, or a client
integration class (`CreateCompatClient`, `CreateCouplingRenderer`, `CuriosRespiratorClient`, `IChemEJeiPlugin`). It
matches full names in code, not only imports, because most calls were written as fully qualified names.

Named exceptions, each with its reason in the test:

- the client-bound packet handlers, `network/*Network.java` (NeoForge's lambdas);
- `CreateCompat`, which registers its renderers behind `FMLEnvironment.dist.isClient()` at mod construction, before the
  hooks are installed;
- four plain-data classes of the `client` package that a server loads: `ClientConfig` (its spec is registered on both
  sides), `ProgramDraft` and `ProgramTemplates` (the test world's control programs), `SimulatorHost` (the simulator's
  results record). A second test checks that these, and the client classes they import, name no Minecraft or NeoForge
  client class.

Read with jdeps on the compiled classes (`jdeps -verbose:class`, after `testClasses`): the four neutral classes reach
23, 1, 1 and 1 client-package classes, none of which touches a Minecraft, NeoForge or Blaze3D client type. Outside the
`client` package, only the packet handlers and the four client integration classes reference client types.

## Verification

- `testClasses`, `compileFluidGameTestJava`: pass.
- `node tools/merge-lane/affected.mjs select --since 53817d828`: 207 picks (`test` 166, `holdGates` 13,
  `equipmentGates` 28; `columnGates` and the regression none; no FULL line). Run with `record.init.gradle -PlaneTests`,
  `--max-workers 4`: 1 093 tests in 138 result files, 0 failures. `ClientBoundaryTest` 2 of 2.
- Dedicated server: `runFluidGameTestServer -PfluidGameTestBatches=display-wall,pollution_monitor,integrity_drum,shaft-trains,hosted-valve`
  (a `gameTestServer` run, dist `DEDICATED_SERVER`, placing display panels, a pollution monitor, equipment shells, fluid
  devices and a shaft train): all 9 required tests passed, no class refused for its dist. Game folder `run/fluid-gametest-client-hooks`.

## Open

- The four neutral classes live in `client/` but are common data. Moving them to a common package would remove the test's
  exceptions; a separate change (they are used widely by screens).
- Whether JEI instantiates `IChemEJeiPlugin` on a dedicated server was not checked; it names client types and stays
  listed as a client integration class.
- `CreateCompat:49` keeps its dist-gated reference; a hook cannot serve it because it runs before client setup.
