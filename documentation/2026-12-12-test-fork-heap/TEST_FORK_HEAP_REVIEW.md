# Test fork heap: review

Lane: documents and tools (with `build.gradle`). A side thread of the catalyst batch (`claude/happy-cori-ebbcfb`).

## The defect

In five picked runs on 2026-12-12 (threads P0, P0b, K1 twice, W1) and one on 2026-12-09, one JVM of task `test` ran out of heap and 10 to 15 picked classes never ran. When they were run alone, they passed.

## Expected behaviour

A test JVM keeps what its classes leave by design: static caches at their bounds, test classes' static fixtures (a class is never unloaded), and thread-locals on the one test thread. That floor rises with the classes run and stops at the caches' bounds. On top of it comes the running test's own peak. The heap must hold the floor at its largest plus the largest single peak.

## What happened

- **Measured: one JVM, 512 MiB.** Task `test` set no heap, so it got Gradle's default `-Xmx512m`. This was read from a 2026-12-09 command line and confirmed in run 1 by the listener (`max 512`). W1's note of a "1 GB heap" was wrong.
- **Read: no `forkEvery`.** A thread's picked run passes no `-PlaneRecord`, so `record.init.gradle` sets no `forkEvery`. All about 790 picked classes ran in one JVM. The final lane records, and so runs 8 classes to a JVM; it never met this.
- **Run 1 (measured).** The unchanged tree at `4dd76b11a`, P0b's failed picks (1,007 `test` lines, 790 classes), task `test`, `--max-workers=4`. A JUnit listener (`tmp/test-fork-heap/diag/`) took a full collection every 50 classes and around each tutorial class, and dumped the live heap at classes 100, 300 and 500 and at the OutOfMemoryError. A dominator-tree analyzer (`tmp/test-fork-heap/HprofRetained.java`) then gave retained sizes. It was checked exact on a synthetic heap, and weak and soft referents are not counted.
- **Result:** OutOfMemoryError in `UnitFilmsTest` (`CrudeUnit` film, `Actors.equipment` → `ShapeRasterizer.surface`) at class 780. The same 10 classes as P0b's run 1 were lost.

Live heap after a full collection, every 50 classes (MB): 65, 77, 104, 148, 170, 200, 216, 280, 282, 312, 319, 345, 346, 360, 368, and 422 when `UnitFilmsTest` started.

Retained (MB):

| Point | Live after full GC | Geometry caches (GEOMETRIES / LOW / FINE) | Test classes' statics | Test-thread thread-locals | `ProcessUnit.BUILT` |
|---|---|---|---|---|---|
| class 100 | 77 | 6.8 (3.6 / 0.5 / 2.7) | 6.7 | 4.1 | 10.1 |
| class 300 | 200 | 64.0 (50.8 / 4.9 / 8.3) | 29.7 | 24.5 | 17.1 (two class loaders) |
| class 500 | 312 | 123.0 (109.8 / 4.9 / 8.3) | 59.0 | 39.8 | 13.9 (two class loaders) |
| OOM, class 780 | 422 at the class's start | 177.8 (164.3 / 4.9 / 8.3) | 106.9 | 43.3 | 1.9 |

- **The geometry cache is at its bound.** 302,148 `Mesh$Facet` are reachable at the OOM, against `GEOMETRY_FACETS = 300,000`. That is about 590 B retained per cached facet. The comment at `ShapeRasterizer` line 62 says about 750 B; it was left as it is, since this batch does not touch that file.
- **Test statics** are spread over hundreds of classes. The largest are `SubRecords` 14.1 MB, `G3F11SupercriticalRegionTest` 5.7 MB and `CertifiedReactionsTest` 4.1 MB. No single site holds most of it.
- **The film's own peak** at death: the half-built `Scene` retained 57.0 MB and six `CrudeUnit$Placed` 32.0 MB. That is at least 89 MB over the 422 MB baseline, and the film was still building.
- **A second class loader**, `TutorialNetworkCodecTest$ServerSide` (449 classes), kept its own `ProcessUnit.BUILT` (8.6 MB) at classes 300 and 500. It was gone at the OOM.
- **Shares at death:** model total 502 MB of 512. Geometry 35 %, test statics 21 %, the film 18 %, thread-locals 9 %, the rest (classes, JUnit, jars, catalogs) about 17 %.

## The fix (main thread's decision)

`build.gradle`: `maxHeapSize = '1g'` is set once in `tasks.withType(Test).configureEach`, with the measurement in its comment. The gates' own `maxHeapSize = '1g'` and its 533 MB comment are removed: one rule, in one place. The worst case with all three geometry caches at their bounds is about 3 × 300,000 × 590 B ≈ 530 MB, plus statics 107, thread-locals 43, the film 89 and the rest 85: about 855 MB, under 1 GB.

Option A (bound the caches by the heap) was not taken here. The caches sit at the bounds they were given, and the gates already ran at 1 GB for the same cache. Changing what a client keeps is the owner's call (finding 1).

## Run 2

Measured: `8d9559f71`, the same picks and instruments, task `test`, `--max-workers=4`, one JVM with a 1 GB heap.

- **No class lost.** All 790 picked classes ran (4,950 tests). There was no OutOfMemoryError and no executor failure. The only failure is `LanguageFilesTest` (the batch's translation rule).
- **Live heap after a full collection, every 50 classes (MB):** 64, 77, 105, 152, 174, 209, 239, 289, 289, 331, 345, 353, 356, 365, 373. It was 433 when `UnitFilmsTest` started and 434 at the plan's end, the largest.
- **The live peak.** The largest heap after any collection is 649 MB: the young pause during `UnitFilmsTest`, 934 → 649 MB. That is the upper bound of the live peak: the 433 MB baseline plus the film's at most 216 MB. With run 1's lower bound on the film (89 MB), the live peak lies between 522 and 649 MB.
- **Margin under 1 GB on the live peak:** at least 375 MB, at most 502 MB.
- **Largest heap used:** 1,022 MB of 1,024. G1 fills the heap before it collects, so this is garbage, not a need.
- **Evacuation failures** (young pauses without room to copy survivors): 34, against 162 in run 1.

## Findings for the owner (not built)

1. **Geometry cache bounds against the heap.** `ShapeRasterizer` has three caches (`GEOMETRIES` 64 shapes, `LOW_GEOMETRIES` and `FINE_GEOMETRIES` 16 each), each bounded at 300,000 facets. At the measured 590 B a facet, they can together hold about 530 MB whatever the heap is. Option A: one facet budget shared by the three, scaled to the heap, for example `maxMemory / 8` at 590 B a facet:

   | Heap | Budget | Facets in all | Against today (3 × 300,000) |
   |---|---|---|---|
   | 512 MB (a test JVM) | 64 MB | about 108,000 | smaller |
   | 2 GB (a client) | 256 MB | about 455,000 | smaller: more rebuilds of shapes |
   | 4 GB | 512 MB | about 910,000 | unchanged |
   | 8 GB | 1 GB | about 1,820,000, capped at today's bounds | unchanged |

   It lies in the equipment lane (`ShapeRasterizer` is a hot file). It also corrects the 750 B comment.

2. **`NetworkPhaseEngine`'s per-instance thread-local.** Read: `NetworkPhaseEngine` (`science/fluid/thermo`) keeps a `ThreadLocal<FluidTpEquilibrium.Workspace>` per instance. One engine is built lazily per `FluidThermodynamics` (`phaseEngine()`), and so per model and per view: a view is one per compound list, cached in the whole model for its life.
   - **In a running world (read):**
     - the world model is built once per server start (`FluidWorldAuthority`), and islands use its views;
     - a new model comes from `withTime` (another time factor);
     - the property-reload guard builds a candidate model, which builds no engine unless it is used;
     - the client builds one per simulator screen open (`ProcessSimulatorScreen`).
   - **Threads (read):**
     - the island solves run on `BoundedCpuSolveService`'s worker pool, which is shut down with the server;
     - the client simulator's runs use a daemon thread that ends with the screen.

     So in the game a stale workspace (engine collected, value not yet expunged from the thread's map) outlives its engine only on a thread that outlives a model:
     - a server worker after a model change inside one server's life (candidate: `withTime`);
     - the render thread, if a screen flashes on it (candidate; not traced).

     The test JVM's one test thread is the extreme case.
   - **Size (measured):** at the OOM, 8 stale workspaces retained 6.1 MB (about 0.76 MB each). 90 live ones retained 31.6 MB (0.35 MB on average, up to 1.3 MB). Stale entries leave a `ThreadLocalMap` only when a later `get`/`set` on that thread probes their slot or the table rehashes.
   - **Smallest fix proposed:** keep the workspaces in one static `ThreadLocal<WeakHashMap<NetworkPhaseEngine, Workspace>>`, so a workspace goes with its engine. Lane: fluid laws (`science/fluid/**`). Not needed for the test heap.

## Not proven

- The film's exact live peak: only its bounds (89 to 216 MB) are measured.
- `columnGates`, `equipmentGates` and `holdGates` did not run here. They keep 1 GB, now from the common rule.
- The client-side stale cases (render thread, `withTime`) are candidates read from code, not measured.
- Option A's numbers assume the measured 590 B a facet holds for the shapes a client draws.
