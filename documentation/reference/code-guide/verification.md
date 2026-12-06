# Verification: Gradle tasks, gate groups and the final lane

Up: [code guide](README.md). Which test proves which rule, the GameTests and the compatibility corpus: [verification-tests.md](verification-tests.md). The exact regression, the junction lines, the hold-fuzz campaigns, the classifier and the determinism checks: [verification-campaigns.md](verification-campaigns.md). The rules that govern every run are AGENTS.md, "Gradle, measurement and verification" (lane limits, no repeated tests, the least measurement); the merge checklist is the `merge-prep` skill ([SKILL.md](../../../.claude/skills/merge-prep/SKILL.md)). This guide names no lane result: results are in each batch's reports.

## Read this when

- You are about to change code and need the Gradle task, the `--tests` filter or the gate group that proves the change.
- A report says "final lane", "lane", "gates", "slow gates", "hold gates", "column gates" or "equipment gates" and you need to know what runs.
- A test class is missing from a gate group (`NoClassDefFoundError` or a missing resource), or `test --tests` finds nothing.
- You prepare a merge and must run or read the final lane (`tools/merge-lane/lane.sh`).
- You need a dev run: a client, the MCP client, a GameTest server, the review world, the paced benchmark.

## What it does

The mod builds with ModDevGradle on a Java 21 toolchain, `mod_version` in [gradle.properties](../../../gradle.properties) as its one version number. Four source sets: `main`, `test` (JUnit 5, with the Minecraft class path so codecs and NBT are tested for real), `fluidGameTest` (server GameTests, review worlds and the paced benchmark, loaded only by their own runs) and `mcpCompat` (the dev client's bridge mod). The everyday `test` task leaves out three things, each with a task of its own: the slow gate classes (`holdGates`), the column and equipment tests (`columnGates`, `equipmentGates`, each on a narrowed copy of what it loads), and `fluid/benchmark/**` (`fluidSolverRegression`). `slowGates` runs the three groups side by side, and `check` depends on it. The **final lane** (`tools/merge-lane/lane.sh head`) runs once per batch on final code: only the test classes the batch's changes can reach (by their recorded load sets), chain-100 exact and the fluid GameTests when what they load changed, and the 1000-seed campaign when one of its inputs changed since `main`.

`RouteSearch` searches the test plant’s bounded placement grid. The Create World screen starts `SizingCache` for the column-test preset, and the server uses the sized plant for matching material resources.

## Class map

The lane's tool, [`tools/merge-lane/`](../../../tools/merge-lane/). Lines at the snapshot.

| File | Role | Lines |
|---|---|---|
| `lane.sh` | The lane: `lane.sh <base or head> [--all] [steps]`, steps `test regression gametest campaign`; output in `tmp/merge-lane/<side>/` (or `$LANE_OUT`); `$LANE_RUN` a fresh GameTest run id; `LANE_FORKS`, `LANE_WORKERS`, `LANE_GROUP`, `LANE_SEEDS`, `LANE_SINCE`; `--all` and `base` need `LANE_FULL=owner`; no time printed | 102 |
| `affected.mjs` | `select [--explain <class>] [--since A..B]` prints the selection (`TASK`, `PICK`, `STEP`, `WHY`, `NOTE` lines); `save <load logs> <results>` updates the load map; `stamp <gametest or campaign>` records a step's run | 429 |
| `record.init.gradle` | `--init-script … -PlaneTests=<file> -PlaneRecord=<folder>`: each test task's filters from a file; 8 test classes to a JVM with `-Xlog:class+load,class+init`, so each class's load set is recorded | 35 |
| `campaign-seeds.txt` | The campaign's watch seeds: the 29 seeds that have held at the game's time factor, one line per run (cold random, bundled random, coking random) | 15 |
| `left-out.txt` | The test methods the lane never runs: 1 s or more, never failed in the archived lanes | 373 |
| `printed.mjs` | `node tools/merge-lane/printed.mjs <results> <out>`: the printed lines of every test, the class name in front | 14 |
| `readers.txt` | Readers no string constant shows: a path pattern and the reading source file | 4 |
| `campaign-inputs.txt` | The campaign's inputs as path patterns; a change to one since the campaign's last run runs the campaign | 12 |
| `compare.mjs` | `node tools/merge-lane/compare.mjs <base> <head> [<campaign base>]`: campaign holds by class on the head's seeds, counters, refusals, new budget-class holds, the classes whose printed lines differ, the junction lines' counters and `MIXED_GAS_COST` | 128 |
| `main-reach.pl` | `perl tools/merge-lane/main-reach.pl .`: the classes of `src/main` the game cannot reach from the mod's entry points, keyed by path (a simple name two classes share resolves by the file's imports and package) | 65 |
| `README.md` | How to run, what each step runs, the watch seeds, the tests left out, why the selection is safe | 90 |

The load map is `tools/merge-lane/logs/load-map.json.gz` in the main checkout (git-ignored, shared by every worktree; `$LANE_MAP` overrides it); it keeps the three newest load sets per test class. The tools the lane calls: the hold-fuzz harnesses in `tools/unified-thermo-port-forms/`, the classifier `tools/phase-ports-probes/hold-fuzz/classify.sh`, the printed-line extractor `tools/floating-roof-tanks/final-lane/printed.sh` ([verification-campaigns.md](verification-campaigns.md)).

## Main flow

`bash tools/merge-lane/lane.sh head`, from the branch's worktree, no dev client running:

1. **test**: compiles (`testClasses compileFluidGameTestJava`), asks `affected.mjs select` which classes can be affected, and runs them (`test`, `holdGates`, `columnGates`, `equipmentGates`) from a filter file (`picks.txt`, `-PlaneTests`) that also leaves out the tests of `left-out.txt` (360 test methods of 1 s or more that never failed in 19 archived lanes), side by side with `-PtestForks` and `--max-workers` (8), recording load sets with 8 test classes to a JVM; copies the JUnit XML to `results/`, sums the counts, writes `printed.txt` and, when the junction tests ran, `junction.txt`; saves the load sets of the classes that passed.
2. **regression**: `fluidSolverRegression -PfluidRegressionMode=exact` when `FluidSolverRegressionTest` is selected.
3. **gametest**: `runFluidGameTestServer` on a fresh run id when a non-client main source, a GameTest source, `data/`, `META-INF/` or the templates changed since the GameTests' last run on the branch's line of commits (`affected.mjs stamp`), or since `main` (by path: the server loads the whole server side).
4. **campaign**: cold random, bundled random, then coking random (the bundled harness hot and coking, `-PholdFuzzHot=true -PholdFuzzCoking=true -PholdFuzzSlices=240`), on the watch seeds of `campaign-seeds.txt` (the seeds that have held at the game's time factor: 14 cold, 13 bundled random, 2 coking random, no bundled defaults) on 8 threads with counters, each classified, when a path of `campaign-inputs.txt` changed since the campaign's last run on the branch's line of commits, or since the merge base. All 3 x 1000 seeds run only on the owner's word (`LANE_FULL=owner`, with `--all` or `LANE_SEEDS=1-1000`).
5. Read it: `selection.txt` says why each class ran; `compare.mjs` against the baseline lane (an archived lane of the same code on `main` serves; `lane.sh base` makes one in a scratch worktree).

`--all` runs every step whole; a step list runs only those steps.

## Contracts

- **Selection** (`affected.mjs`, its README): a test class runs when it has no load set whose commit is an ancestor of HEAD, when its source or a file of its load set changed, when a loaded file uses a compile-time constant whose initializer changed, when a loaded file reads a changed resource (by a string constant, its package, or `readers.txt`), or when a build file other than `build.gradle` and `gradle.properties` changed (`settings.gradle`, `gradle/`, the wrapper, `tools/development.gradle`) or a test resource no class names changed: then every class runs. A failed class saves no load set; uncommitted changes to `src/` or the build files block the save. Changes to `documentation/`, `tools/`, `research/`, root `*.md` and `.claude/` run nothing.
- **Gate groups** (`gateGroup` in `build.gradle`): `columnGates` runs `science.column.v3.*`, `equipmentGates` `science.equipment.*`, each on a copy of only the classes and resources its tests load (`build/gate-inputs/<name>`), so a change anywhere else leaves the task up to date. A class or resource left out of a group's list fails loudly; add it to the list. Both run with a 1 GiB heap.
- **Slow gate classes** (`slowGateClasses` in `build.gradle`): classes of 3 s or more, which `test` excludes and `holdGates` runs; a missing class fails `holdGates`. A class with `@Nested` groups is listed with `$*` too.
- **Scheduler verification**: `test`, `holdGates`, `fluidRuntimeTest` and the fluid GameTest server set `icheme.fluid.scheduler.verify`, which re-derives each island's schedule and fails on drift.
- **The lane rules** (AGENTS.md): at most two Gradle invocations at once, each in its own worktree; a timing run alone; no test suite while a dev client runs; one final lane per batch, on final code; no second final lane; a run on the second lane uses at most 4 workers.
- **Never force a rerun** (`--rerun-tasks`, `--no-build-cache`, `cleanTest`, a deleted `build/`): an up-to-date or restored task counts as run. The one exception is a rule that asks for a replay, with `--rerun` on that filtered task.

## Laws and constants

`gradlew build` and `gradlew assemble` package the mod, including metadata generation and the material index check. The explicit `check` task runs the quick suite and slow gates.

| Task | What it runs | Use |
|---|---|---|
| `test` | `src/test` but `**/fluid/benchmark/**`, `science/column/v3/**`, `science/equipment/**` and the slow gate classes; depends on `compileFluidGameTestJava` and on `jar` (`-Dfluid.modJar`, read by `PackagedSparseLuTest`) | `--tests` for what a change reaches |
| `holdGates` | The slow gate classes | `--tests` on the ones a change reaches |
| `columnGates`, `equipmentGates` | The column and equipment tests on their narrowed inputs | `columnGates --tests …` |
| `slowGates` | `holdGates`, `columnGates`, `equipmentGates` side by side; `check` depends on it | The lane, or `LANE_FULL=owner lane.sh head --all` on the owner's word; `tools/agent-guard` blocks it elsewhere |
| `fluidScienceTest`, `fluidRuntimeTest` | `science.fluid.*`; `runtime.fluid.*` and `runtime.Fluid*Test`; fail when nothing matches | A focused fluid run |
| `fluidSolverRegression` | `FluidSolverRegressionTest` (chain-100), one fork, never up to date; `-PfluidRegressionMode=declared\|relative\|exact`, `-PfluidRegressionCapture`, `-PfluidRegressionReferences`, `-PfluidRegressionTraceCutoff` | Any solver change ([verification-campaigns.md](verification-campaigns.md)) |
| `runFluidGameTestServer` | Namespaces `icheme_fluid_test` and `icheme_dense_test` in `run/fluid-gametest[-<fluidGameTestRunId>]`; `-PfluidGameTestNamespaces=icheme_dense_test` runs one namespace alone (a test belongs to its template's namespace); `-PfluidGameTestBatches=display-wall,console-open` runs those batches alone (`FluidGameTestBatches`; a name that picks no test stops the run); `-PfluidGameTestDeliberateFailure` proves a failure is reported | A runtime, block, equipment-load or GUI-server change; a fresh run id |
| `runColumnGameTestServer` | Namespace `icheme_column_test` (`ProcessSimulatorGameTests`) in `run/column-gametest-<columnGameTestRunId>` | The simulator's block |
| `runReviewWorldServer` | Namespace `icheme_review` in `run/review-world`: review plants left standing; `-PreviewBatch` runs one batch (`ReviewBatch`); `review-column-test-world` (`tools/column-soak/ColumnTestWorldReviewWorld`, copied into `src/fluidGameTest` to run) runs only when named: it builds the column test world's crude unit from empty, steps it through valves, settle, check (the column's multistructure checked complete before anything starts), drive, fuel, fill, warm (passing where the charge line's end, its node's state or else its line gauge, is within 10 K of the feed temperature, or at its 200-tick cap) and fed, then reviews 1,600 ticks and logs `review_operation` lines (the units, the coolers' tube duties, the desalter's salt in and out, removed share and wash, each nozzle's flow, and the burners) | A hand review; not a gate |
| `fluidServerBenchmark` | `prepareFluidBenchmark`, `runFluidBenchmarkServer`: `FluidServerBenchmark` in `run/fluid-benchmark/<fluidBenchmarkRunId>`, refusing an existing world; reports under `build/reports/fluid/M9/<id>/`. `-PfluidBenchmarkProfile` names the fixture (`mixed100`; `mixed400`, four times its ladders, loads the workers fully), `-PfluidBenchmarkWorkers` the worker count (2; 0 is a world's automatic sizing) | Paced cost; runs alone; 60 s warm-up and 60 s measurement |
| `runMcpClient` | The dev client with `mcpCompat` in `run/mcp-client`; `prepareMcpControlMod` copies the bridge jar tracked in `tools/minecraft-mcp-bridge/` (no digest check); the run sets `mcp.background_input`, `mcp.remote_control` and `mcp.screenshot.dir` (`tmp/`); `-PmcpClientWidth`, `-PmcpClientHeight` | A check the owner asks for ([client-kit.md](client-kit.md)) |
| `runClient`, `runServer` | Ordinary dev runs | Manual play |
| World type "IChemE column test" | `testworld/ColumnTestWorld`: in `runClient` (or a released jar) Create World, World Type; a fresh world builds the crude-unit test plant at spawn, places the Process Simulator with its steady-state sizing case beside the spawn path, checks the column's multistructure complete and starts the plant, its pumps on motors fed with FE, each wired to a power source in the drive step ([COLUMN_TEST_WORLD.md](../../2026-11-16-review-plant-sizing/COLUMN_TEST_WORLD.md)); then the control yard north of the spawn (`ControlYard`: the plant's monitoring Control station and its 7 by 4 wall "CRUDE UNIT", eight control examples on pads, each with its own station and 4 by 2 wall; [wired-control-power.md](wired-control-power.md#the-column-test-worlds-control-yard)). A world whose flag says built gets no yard, nor a second plant. Proved headless by `review-column-test-world` (the plant) and `review-control-yard` (`ControlYardGameTests`, the station and the wall on the plant; runs only when named); each example by `ControlExamplesGameTests` (batches `control-example-1` to `-8`, review tests run only when named: `-PreviewBatch=control-example-1,...`) | A hand review in game |
| `verifyMaterialIndex` | `materials-index.json` lists each bundled material file once; `processResources` depends on it | Automatic |
| `generateModMetadata` | Expands `neoforge.mods.toml` from the templates | Automatic |

Other switches: `-PtestForks` (forks per test task), `-PwithoutCreate` (the optional mods out of the dev and test runtimes), `-PwithIris`, `-PwithDh` (optional render mods in the dev runs), `-PkubejsWebServer` (KubeJS's local web server on: every dev run otherwise writes `"enabled": false` into its game directory's `kubejs/config/web_server.json` before the game starts, keeping the file's other keys, so KubeJS opens no port 61423). `tools/development.gradle` holds the offline research tasks (neural data, V3 probes); a fresh clone builds without it.

## Formats

The lane writes `tmp/merge-lane/<side>/`: `selection.txt`, `*.gradle.txt` logs, `results/` (JUnit XML), `printed.txt`, `junction.txt`, `loads-*/`, campaign reports with `.classes.txt`. Logs leave the tree as compressed archives in the main checkout's tool folders (AGENTS.md). Saved and wire formats: [FORMATS.md](../FORMATS.md).

## Tests and gates

Which check decides what, in the least measurement (AGENTS.md):

| Change | Minimum checks |
|---|---|
| Documents, `tools/`, comments | No test run |
| A test removed | `compileTestJava`; the names in the stored results prove the removal |
| A test added or edited | That class, `--tests` |
| Production code | The changed classes' tests and the gates that name the rule, `--tests`, in their task (`test`, a gate group or `holdGates`) |
| Fluid solver forms | The 200-seed quick check per form, at most three forms; one campaign for the chosen one ([verification-campaigns.md](verification-campaigns.md)) |
| A trajectory-identical refactor | chain-100 exact, the junction lines and printed lines unchanged |
| A saved fact, shape field or layout | The compat gates of [verification-tests.md](verification-tests.md) and a corpus image; the fluid GameTests when equipment loading changes |
| GUI | The builders' gates and software renders; a dev-client check only on the owner's request |
| Translations | `LanguageFilesTest` and `UnitTextTest`, after the translation commit |
| A cost claim | A timing run alone |
| A merge | The final lane once, and the `merge-prep` checklist |

## Measurement tools beside the lane

- **Control bench** ([`tools/control-bench/`](../../../tools/control-bench/), its README): the control system's costs.
  Client phases on a counting canvas, source-launched with the render tools compiled into a scratch folder: a frame's draw
  calls, bytes allocated and CPU (`frame:tags`, `frame:trends`, `frame:flowsheet`, `frame:program-<cascade|full>`,
  `frame:control`). Server phases as a review GameTest
  (`ControlServerBench`, batch `review-control-bench`, copied into a scratch worktree, run with `runReviewWorldServer`,
  settings in `run/review-world/control-bench.properties`): plants `yard`, `large` (`free=<n>` free sensors),
  `island10`, `island100`, `walls=<n>`, `running=<page|walls>`; phases `bits` (structural statuses, plans, cells and views
  over 20 cadences, numbers masked; not run-to-run exact on the large plant), `cadence-settled`, `cadence`,
  `watched:<…>` (with the packets sent), `decide`, `edit`, `ram`, `none`. Each timed phase reports wall time, thread CPU
  and bytes allocated a call and records JFR. CPU times count only from a timed run alone.
- **Column soak** ([`tools/column-soak/`](../../../tools/column-soak/), its README): the test world's plant and control yard
  run unpaced after the start, a review GameTest (batch `review-column-soak`). Settings in
  `run/review-world/column-soak.properties`: `ticks` (length, default 24 000), `out` (the hold folder),
  `continueStopped`. Every 100 ticks it writes `soak-islands.csv`, `soak-devices.csv` and `soak-control.csv` (each
  controller's name, status word, sensor tag and reading, availability, level decision and last write; then every
  sensor's reading by tag); the first hold goes to `first-hold.txt` and its report to `soak-hold-<tick>/`.

## Traps

- A green `test` says nothing about chain-100, the column tests or the equipment tests: they are other tasks.
- `test --tests` on a class of a gate group finds nothing, and with a second `--tests` that matches it silently runs less: name the group (`equipmentGates --tests …`).
- `fluidScienceTest` and `fluidRuntimeTest` do not reach `science.thermo.*`, `science.material.*` or `science.column.*`.
- A `build.gradle` change runs no test by itself in the lane (owner rule in the tool's README); a gate list change shows only when its group runs.
- The scripts pass `--no-configuration-cache` for their init scripts; `gradle.properties` turns the configuration cache, build cache and parallel execution on.
- Under memory load the GameTest server can fail to start; rerun on a new run id. GameTest worlds persist between runs of one id: use a fresh id.
- `lane.sh` warns, and does not stop, when other test or client JVMs run.

**Snapshot:** `c2a2c8748`, 2026-12-03.
