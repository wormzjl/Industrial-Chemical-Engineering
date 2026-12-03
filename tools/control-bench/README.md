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

- `ControlBench.java <phase> <out folder>`: the client phases, source-launched; `-Dwarm`, `-Dmeasure`.
- `bench.ps1`: the client phases' driver.
- `ControlServerBench.java`: the server phases, a review GameTest (`icheme_review`, batch `review-control-bench`). It is never committed under `src`: copy it into `src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/` of a scratch worktree for a run and leave it untracked there.
- `alloc-sites.js <jfr> [rows] [thread regex] [frame prefix]`: a recording's allocation by its first mod frame (`^Server thread$` and `control.` for the server, `^main$` and `client.` for the client). JFR's sample weights have outliers of hundreds of GB a sample: rank by sample counts (`jfr print --events jdk.ObjectAllocationSample`), and take bytes a call from the thread counter only.

## Client phases

- `frame:tags`: a full Tags page (64 rows of 3 pages, readers named) as `ControlPanelScreen.render` draws it: one batch, the page, the title and tabs, the rows built again (the screen builds `rows()` once a frame, in `renderLabels`), the column with its widgets, the table in its gap.
- `frame:trends`: the Trends page with 8 pens of 720 points (2 hours at 10 s); the lines copied from the view each frame, as the screen decodes them each frame; the plot and the table.
- `wall:paint:<a|b|c|small>`: one `WallPainter.paint` as `DisplayWallTextures` draws a picture (dark skin, 128 px a panel): layouts A, B and C on an 8 by 5 wall, `small` layout A on 4 by 2, on sheet 20's crude unit view (`WallSheets.view`, no alarm waiting). Its class path adds `build/classes/java/test` and the render tools compiled into a tmp folder: `javac -d tmp/control-bench/render-classes -cp "<main>;<test>;<resources>;<gson>;<merged jar>" tools/heat-gui-renders/*.java`.
- `frame:flowsheet`: the console's Flowsheet page on sheet 20's crude unit (`FlowsheetPageSheets.crude(false)`): each frame the chrome, the shown map built again, `PlantGlass.draw`, the zoom keys, the find field and the rows column. Size from `-Dwidth`, `-Dheight` (944 by 524 and 464 by 254 were run).
- `frame:program-<cascade|full>`: a box's Program page (`ControlPageSheets.template(CASCADE)` or `full()`): the diagram built once, each frame the frame, the glass (fitted on the first frame only), the palette and the keys.
- `frame:control`: a box's Control page (`ControlPageSheets.simple`) through `GuiPrototypes$Door` on the counting canvas, its columns from `ControlColumns.layout`.
- The client phases from `frame:flowsheet` on run source-launched (`java ... tools/control-bench/ControlBench.java <phase> <out>`, `-Dwarm`, `-Dmeasure`) with the render-classes class path above; they set `HeatDiagramRender.lang` from `en_us.json` first. The Alarms, Equipment and Wall pages have no sheet builder and are not on the canvas.
- `wall:frame` is not written: what a client does a frame for its walls (`DisplayWallTextures.frame`, `DisplayWallRenderer`) needs a `Minecraft` and a GL context. The client run judges it.

## Server phases

A GameTest on a real server (option A of step 0, chosen by the main thread). From a scratch worktree with the bench copied in, write `run/review-world/control-bench.properties`, clear `run/review-world/world`, then:

```powershell
./gradlew runReviewWorldServer -PreviewBatch=review-control-bench --max-workers=4
```

Settings: `plant` (`yard`, `large`, `island10`, `island100`), `warm` and `measure` (seconds, 60 and 60), `settle` (online ticks before the phases, 3000), `out` (an absolute folder), `phases` (comma-separated; default all for a plant, `watched:tags` for an island), `free=<n>` (the large plant with n free sensors instead of 400: the scaling budget), `walls=<n>` with `wallCols` and `wallRows` (n display walls, 4 by 2 by default, wall w on console w's cable), `running=<page|walls>` with `runningTicks` (2000): an operator watches that page, or every wall, over the last ticks of settling with the engine running, and the report counts the views it was sent. `tmp/control-bench/chain2.sh` (scratch) ran the batch's runs: one at a time a chain, a lock so two chains never take the last Gradle slot.

The plants (built in the GameTest's empty template; lines are generator, six pipes, void; a flowmeter and a pressure probe on each, a pressure valve on a loop's or program's line):
- `yard`: 5 simple loops, 4 program boxes on two lines each, 9 consoles, 4 plotted readings, 2 beacons, 30 sensors on no controller (28 lines).
- `large`: 120 loops, 60 program boxes, 4 consoles, 8 plotted readings, 20 beacons, 400 free sensors. Lines go in 40 a step (the topology ledger queues at most 4096 events).
- `island10`, `island100`: one line of N+1 pipes, a pressure probe on N of them, one console on one cable: a watched console reads all N hosts of one island.

Phases: `bits` (20 cadences' statuses, plans, sources, sensors, revisions, cell shapes and view key sets, numbers masked: the engine settles a little differently each run, so the bits are structural), `cadence-settled`, `cadence` (every box due), `watched:<flowsheet|tags|trends|box|walls>` (with the packets a cadence sends and their NBT bytes), `decide` (one island committed, every island, none), `edit` (a settings edit and a program edit through to their answers), `ram` (facts saved and retained, a console's and a wall's cached snapshot, the trend rings, a wall's texture size), `none` (no panel, beacon or watcher). Each timed phase reports wall time a call, thread CPU a call (total over calls: Windows counts thread CPU in 15.6 ms steps), allocated bytes a call (`ThreadMXBean`), and records JFR over its window. In a timed window the engine stands still: a watched page's view does not change, so after perf 8 it is sent once; `running=` gives the rate with the engine running.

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
- 2026-12-03: the server bench as a review GameTest (`ControlServerBench`, copied into a scratch worktree's `src/fluidGameTest`, never committed there): the yard, the island plants and the large plant, structural bits, cadence, watched pages, decisions, edits, ram and none; the chunked large build (the topology ledger queues at most 4096 events).
- 2026-12-03: the display walls (`walls=<n>`, `watched:walls`, the wall's part of `ram`), `running=<page|walls>` and `wall:paint:<a|b|c|small>`; fixes: `none` removes the walls, the fake player answers `hasChannel` (the server's time sync asks it), a cable searches the box of its two ends plus 16 blocks (the large plant's ports lie 157 blocks apart).
- 2026-12-03: `free=<n>` on the large plant (400 against 4000 free sensors) and the client phases `frame:flowsheet`, `frame:program-<cascade|full>` and `frame:control`, source-launched on the counting canvas.
