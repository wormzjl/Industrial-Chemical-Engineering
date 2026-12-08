# Method-level test selection: recording run and replays

Batch [2026-12-04-method-level-selection](README.md); design in [METHOD_SELECTION_PLAN.md](METHOD_SELECTION_PLAN.md).

## Summary

- `select` now judges a test class by the methods it ran, when it has a version-2 record and a digest table at the record's commit. Otherwise it judges by class files, as before.
- Replays of 8 batch merges, the tutorial `en_us.json` commit and 2 lanes with known failures, on the same records:
  - the default policy (`closure`, the owner's choice of 2026-12-04) picks 22 % to 90 % fewer test classes than the class-file rule; on 6 of the 8 batch merges, 39 % to 62 % fewer;
  - every test class that failed in the replayed lanes is still picked, under every policy.
- Recording costs:
  - test time: about 1.16 times the summed suite time, measured beside two other Gradle runs, so this is rough;
  - the map: 0.43 MB to 1.5 MB gzipped with one version-2 record per class, so up to about 4 MB at 3 records per class;
  - one digest table per recorded commit: about 1.4 MB each;
  - `select` time is unchanged (about 11.5 s on today's map, with or without method records).
- The run found two tests that build their own class loader over the platform loader. The recorder's `Hits` class now sits on the bootstrap class path, so both run, and are recorded, under it.

## The recording run

- One run, on the owner's word ("Allow one run", 2026-12-04).
  - It covered the test step over the 792 test classes that the replays' class-file rule picked: `test`, `holdGates` and `equipmentGates`, with the 301 methods of `left-out.txt` that they hold excluded.
  - It ran at 8 test classes to a JVM, as the lane does, and at 4 workers: the feed-stop thread's review-world server was running. A third Gradle run (worktree `strange-kalam-f2bdb3`) started in the same minute; both had counted one other run.
  - 14 min, 108 JVMs, 5,037 tests, 2 failures.
- Both failures came from the recorder:
  - `TutorialNetworkCodecTest.theTutorialsServerSideLoadsWithNoClientClass` and `PackagedSparseLuTest.solvesUsingOnlyTheBuiltModJar` define classes in their own `URLClassLoader` over the platform loader.
  - Their probed classes could not resolve `lane/Hits`, which was on the class path only.
  - `Hits` is now alone in `lane-method-hits.jar` on `Boot-Class-Path`, and its entry points are public.
  - Checked offline on JDK 21: a fake test with the same loader passes, and its method in that loader is recorded; the 5,978 compiled classes link the same with and without the agent.
  - The two classes saved no record in this run, so they stay judged by class files until a lane records them.
- `save` (into a copy of the shared map; the shared map was not touched) stored 790 records with their methods. Median per record: 642 own methods, 1,235 prior methods, 9 own loaded files, 151 prior loaded files. The version-1 `files` set of the same records has a median of 246 files.
- Overhead: over the 233 test classes that ran the same tests in this run and in the stored lane of `test-world-startup-crash-c29f8a` (8 workers, 2026-12-04):
  - summed suite time 2,163 s against 1,863 s, a ratio of 1.16;
  - median class ratio 0.78 and 90th percentile 1.73: per-class times vary with machine load more than with the probe.
  - No timed run was made (`rules/measurement.md`); the lane test step of about 6 min would take about 1 min more for the same classes, before the smaller selection is counted.

## Replays

Each replay is `select --since <A>..<B> --methods <policy>` on the recorded map copy, with the digest tables of A and B made by compile only in a scratch worktree (`affected.mjs digest`). "old" is the class-file rule (`--methods off`) on the same records. Classes picked, of 904:

| Replay (A..B) | Files | old | own | closure | prior |
|---|---|---|---|---|---|
| 0.39.2 merge `742414649..8efd36f9f` | 51 | 632 | 193 | 271 | 526 |
| 0.39.1 fix `22185035b..742414649` | 4 | 10 | 1 | 1 | 1 |
| 0.39.1 merge `2185fc02b..22185035b` | 39 | 488 | 117 | 183 | 360 |
| 0.39.0 merge `1dfdd5a16..2924945ec` | 511 | 730 | 498 | 571 | 703 |
| 0.38.4 merge `60f104f17..fd9ed2c69` | 346 | 666 | 324 | 393 | 592 |
| 0.38.3 merge `e0f7742ac..0c35441bc` | 52 | 628 | 322 | 383 | 534 |
| 0.38.2 merge `014f97ad3..ff34cb81a` | 27 | 510 | 246 | 274 | 396 |
| 0.38.1 merge `30494c5ef..3c1c22c98` | 38 | 630 | 350 | 381 | 524 |
| tutorial `b7d48aafa..2a9c68043` (`en_us.json`, `guide.json`, advancements) | 7 | 296 | 81 | 88 | 146 |
| lane with a failure `2185fc02b..dd07046c5` | | 488 | 117 | 183 | 360 |
| lane with failures `dd07046c5..00ad33c37` | | 632 | 192 | 271 | 526 |

- The known failures: `CoolingTowerGeometryTest` (the first lane), and `GaugeAccessoriesTest` and `NameplateTest` (the second). Each is picked by the old rule and by `own`, `closure` and `prior`.
- `closure`'s picks by first reason, for the 0.39.2 merge:
  - a method it ran changed: 120;
  - one of its methods reads a changed resource: 50;
  - a class first loaded in its window changed shape: 48;
  - an earlier window's method that it reaches changed: 34;
  - its own source changed: 12;
  - a class it reaches changed shape: 5;
  - judged by class files: 2.
- What `prior` adds over `closure`:
  - In the 0.39.2 merge, `ExchangerDesign.<init>` reached 158 classes through an earlier class in the same JVM.
  - In the same merge, the shape of `EquipmentShape` reached 166 classes through classes loaded earlier in the JVM.
- Two refinements came out of the replays:
  - `pipe-reflections.csv`, a test resource in package `science/equipment`, made every class of that package a reader, which picked 441 classes. Its one reader names it in `@CsvFileSource(resources = "pipe-reflections.csv")`. Annotation strings now count as a method's strings, and the package's classes count only where no method names the file. The 0.38.4 merge's `own` fell from 380 to 324.
  - The resource matcher is cached per file, which brought `select` from 15 s back to 11.5 s.

## Checks on real compiles

- **Normal mode.** On the recorded map copy, three edits were each compiled (compile only), selected and reverted.

  | Edit | Class-file rule | own | closure | Classes judged by their methods |
  |---|---|---|---|---|
  | a comment and a blank line above `EquipmentShape` (every line below moves) | 608 | 3 | 3 | `DeterministicMathSourceTest` only, which scans the source; the other 2 have no record and are judged by class files |
  | `SimulationTime.DEFAULT_FACTOR` 4 to 5, a constant javac copies into its users | 640 | 19 | 38 | the classes that ran `IChemE.<clinit>` and `ControlExamplesTest`, both holding the copied value |
  | the body of `FluidNetwork.pressureRatioAllowed` | 87 | 10 | 10 | exactly the 8 classes whose records hold the method |

- **The known failures** are picked by the method rule itself, not by a fallback:
  - `CoolingTowerGeometryTest` because it ran `DesalterDesign.<init>`, which changed;
  - `GaugeAccessoriesTest` because it ran `ExchangerDesign.<init>`;
  - `NameplateTest` because it ran an `EquipmentShape` constructor.
  - The second lane's `printed-diff.txt` holds only a log-file lock message, so it gives no further evidence.
- **What `closure` drops.** In the 0.39.2 replay, 127 of the 158 classes that `prior` picks through `ExchangerDesign.<init>` are dropped. Three taken at random (`DesalterMixedInletTest`, `VesselFigureTest`, `ControlMenuDeliverTest`) ran no method of `science/equipment` and import nothing from it; `ExchangerDesign` was only in an earlier class's window.
- **The jars as built by Gradle** (`laneMethodAgentJar`):
  - The manifest holds `Premain-Class: lane.Agent` and `Boot-Class-Path: lane-method-hits.jar`; the hits jar holds `lane/Hits.class` alone.
  - Offline on JDK 21 with those jars, the fake suite passes, including a class run in its own loader over the platform loader, and the 5,978 classes link as without the agent.
  - `TutorialNetworkCodecTest` and `PackagedSparseLuTest` have not run under the fixed recorder: that needs a second run, on the owner's word.

## The language file

- After the change, the tutorial commit's `en_us.json` edit picks 75 classes (`closure`) or 94 (`prior`) that ran a method reading the file. Most go through test helpers that load the whole file into a `Map`: `HeatControlColumnTest.english()` (32 classes) and `SheetFixture$Texts` (17).
- Selecting by the language key a test reads would need the recorder to see lookups in `java.util.Map` (a JDK class), or the 40 test classes that read the file to go through one recording helper (a `src/test` change). Estimate for the tutorial commit: 88 classes to about 20. Not built (owner, 2026-12-04: not now); an open item.

## Open items

- Closed 2026-12-06 (owner: "allow the two recorder runs"): `TutorialNetworkCodecTest` 3 of 3 and `PackagedSparseLuTest` 1 of 1 pass under the fixed recorder; their windows hold 2,043 and 62 methods outside the test class, the own-loader `ServerSide` and the jar's `SparseLuSolver` among them.
- Closed 2026-12-06: `AGENTS.md` and `rules/measurement.md` say a pass stands until something the test "ran or loaded" changes, and every thread takes its classes from `select --since` (owner: "any future tests in sub-threads needs to use this procedure").
- chain-100 (`regression`) records without the method recorder (`-PlaneMethods=false`): one class, judged by class files.
- The tests of `left-out.txt` are in no record: a change that reaches only a left-out test's code selects its class for no run.

- Key-level selection for `en_us.json` (owner, 2026-12-04: not now). Estimate: the tutorial commit's 88 classes to about 20. It needs lookups in `java.util.Map` recorded, or the 40 test classes that read the file routed through one recording helper.
- The shared map gains version-2 records only when a lane runs this `record.init.gradle` and `affected.mjs`. Until then every class is judged by class files.
- Digest tables cost about 1.4 MB per recorded commit in the shared `logs/methods/`.
