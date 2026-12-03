# control-bench

Purpose: measure what the control system costs: the server's cadence (CPU, allocation, packets and their bytes), retained heap, and a screen page's and the display wall's draw work as the GPU's proxy. It ranks optimizations; it is not a gate.

Batch: `2026-12-01-control-system` (brief 23; the report will be `PERFORMANCE_REVIEW.md` there). Owner, 2026-12-03: "bench & optimize the CPU/RAM performance of the whole new controlling system as well as the GPU performance of the UI & big screen".

Precedents copied: `tools/simulator-bench/` (one source-launched file, one JVM a phase, counting canvas, JFR over the measured window, the machine check) and `FluidServerBenchmark` (a GameTest-hosted bench on a real server, its own run `fluidBenchmarkServer`).

## How to run (client phases)

From the worktree root, in PowerShell, after `./gradlew compileJava processResources`:

```powershell
powershell -NoProfile -File tools\control-bench\bench.ps1 -Out tmp\control-bench\<name>
```

`-Phases "frame:tags,frame:trends"` picks phases. `-Warm` and `-Measure` set the windows in seconds (default 60 and 60, the owner's rule: one pair per claim). `-NoWait` fails instead of waiting for a busy machine. The driver is the simulator bench's: each phase alone, after a machine check (a Minecraft client, a Gradle build, another bench or GameTest server, any busy JVM, free RAM under 4 GB), logged to `machine.txt`. Output per phase: `<phase>.txt`, `<phase>.log`, `<name>.jfr`, `<name>.views.txt`. `tools/simulator-bench/alloc-sites.js` reads the recordings.

`-Dwidth` and `-Dheight` set the console's size (default 464 by 254, the design size; 944 by 524 the big window).

## Entry points

- `ControlBench.java <phase> <out folder>`: source-launched; `-Dwarm`, `-Dmeasure`.
- `bench.ps1`: the driver.

Phases written:

- `frame:tags`: a full Tags page (64 rows of 3 pages, readers named) as `ControlPanelScreen.render` draws it: one batch, the page, the title and tabs, the rows built again (the screen builds `rows()` every frame), the column with its widgets, the table in its gap.
- `frame:trends`: the Trends page with 8 pens of 720 points (2 hours at 10 s); the lines copied from the view each frame, as the screen decodes them each frame; the plot and the table.

Phases planned, written in step 1 after the batch branch's merge (briefs 19 to 22: Wall page, `WallPainter`, the yard): `frame:loops|alarms|flowsheet|equipment|wall|control|program`, `wall:paint:A|B|C|small`, `wall:frame`, `ram`, and the payload sizes (`nbtBytes`).

## Server phases

The brief's plan was headless: build a `FluidWorldAuthority` and a `ControlService` from the control tests' builders. That does not exist. *Read*: no unit test constructs a `ControlService`; the one construction outside `FluidWorldAuthority.controls()` is `ColumnOperationGameTests` (a GameTest server). `FluidWorldAuthority` has one private constructor that takes a `MinecraftServer`, and every accessor checks `server.isSameThread()`. The control package calls about 50 distinct `world.*` methods (registrations, shafts, views, instruments, columns, converters). Most control classes are package-private.

Options (step 0, for the main thread):

- **A, a GameTest-hosted bench (recommended):** a `@GameTestHolder("icheme_control_benchmark")` class beside `FluidServerBenchmark`, its own `controlBenchmarkServer` run (a namespace no lane runs), building `yard`, `large` and `none` with the control GameTests' helpers (`ControlLoopGameTests.menu`, `ViewCapture` for the bytes sent), then calling `ControlService.tick` and `decide` in the timed loop with per-thread CPU and allocated bytes. It measures the real code. Cost: the GameTest server is the Common rules' "final lane only" item, so it needs the main thread's leave; the server runs the engine beside the bench, so CPU times are "shared" unless the islands are quiet; counters stay exact.
- **B, a world seam:** an interface for the world calls the control package makes. A large production change through `FluidWorldAuthority` (outside this lane). Not proposed.
- **C, headless parts by reflection:** the due rule, `stopped`, `claimCounts`, `yielding`, the program scan on a fake `ProgramRun.Plant`, `TrendStore`, the publication's paging, on synthetic facts. It cannot reach `ControlHosts.inputs()`, `readings` or `ControlPublication.snapshot` (they read the world), which are the first suspects. A supplement to A at most.

## Cost sites (step 0 reading)

All *read* in the code at `61059f323` unless marked. N: control panels; S: installed sensors; I: inputs (S plus every bound equipment's channels); R: fluid registrations; V: boxes a console lists; H: hosts a cadence reads.

| Site | When | Scales with | Note |
|---|---|---|---|
| `ControlService.tick` emptiness test | every 100 online ticks | 1 | `facts.panels()` is `List.copyOf` (empty: no allocation); `none` should pass at 0 bytes, to measure |
| `hosts.refreshColumnMembers()` | each cadence | columns × S, plus an `AssemblyService.entry` and `SavedEquipment.at` a member | not in the brief; a full sensor scan whenever a column is bound |
| `hosts.inputs()` | each cadence | I (all sensors, all bindings, all ports) | new `HashMap` and new `ControlInput`s each cadence; `facts.identify` per sensor. No caller writes to the map (*read*: only `inputs()` puts). The store has per-host revisions and no store-wide one: add one (state) |
| `facts.panels()` | ~10 calls a cadence (tick, `stopped`, `runControllers`, `ControlDue`, `trends.prepare`, `snapshot`) | N | each a `List.copyOf` of all panels; `facts.ports()` is `Map.copyOf` too |
| `stopped()` + held set + panel ids | each cadence, twice: `tick` and again inside `runControllers` (`reserved`, `yielding`, `claimCounts`) | N log N | `yielding` sorts by `UUID.toString()` (a string a comparison); `runControllers` sorts all panels the same way |
| `ControlDue.atCadence` | each cadence | N | sorts by `UUID.toString()` |
| `readings` | each cadence | H × S | `InstrumentService.Store.sensors(host)` streams all S sensors for each host read: H × S, quadratic in a large plant. Not in the brief |
| `ControlLaw.run` → `ProgramRun.run` | a due box | blocks | per scan: maps `closed`, `pairs`, `shut`, an anonymous regulator, `cells` (new map) beside the result; compile once a revision (confirmed) |
| `TrendStore` | each cadence with a plot | plotted readings | rings are `float[]` (confirmed); `histories` copies each ring into a new `float[]` each publication |
| `ControlPublication.publish` | each cadence with a watcher | watched owners × `snapshot` | snapshot rebuilt every cadence, changed or not (confirmed); a console's snapshot is V × (I + R): each listed box filters all inputs and all registrations for its pickers, sorts by label, writes a location a row |
| `pageView` + `menu.publish` | each cadence, each watcher | page | `ControlPanelMenu.send` deep-copies the whole page tag (`tag.copy()`) and sends it whole every cadence; the answers ride on it (`commands.write`) |
| `alarms.run`, `alarms.publish` | each cadence | beacons × hosts | not read in detail yet |
| `decide` | each decision point with a commit | due boxes on the islands | `stopped()` (N log N) and `facts.panels()` copies before the due test; runs `runControllers`, which builds the claim counts over all N again |
| `columnSetpoints` | each column cycle (`columns.setPlans`) | set plans | *read*: `plans.columnPlans` allocates a `HashMap` and a lambda each call and scans every set plan: not 0 bytes (the brief's candidate). `columnHeld` (each column view) also builds a map |
| Console frame | every frame, screen open | page rows | `rows()` built every frame (`door.placeAll(rows(), ...)`); the Trends page decodes its points from the view tag every frame; one batch a frame (confirmed) |
| Wall (brief 20) | not in this branch yet | walls | design read: paint on a new view, units/language change or blink flip; one `TextureTarget` a watched wall; 8 nearest within 48 blocks, kept to 96 |

## History

- 2026-12-03: written in step 0 of brief 23 (reading only, no run): the driver, the harness, `frame:tags` and `frame:trends`; the server phases wait for the main thread's choice between the options above.
