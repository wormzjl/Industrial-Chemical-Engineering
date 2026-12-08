# Method-level test selection: design

Batch [2026-12-04-method-level-selection](README.md). Owner's request (2026-12-04): "make tests triggered on changed methods, not class files".

## What selects today, measured

`affected.mjs select --since <A>..<B>` replayed on the shared load map of 2026-12-04 (version 1, 923 test classes, 2,760 load sets, median 257 source files per set). There are 904 test classes: `test` 763, `holdGates` 11, `columnGates` 88, `equipmentGates` 41, `fluidSolverRegression` 1.

| Replay | Files changed | Picked | Through a production file | Through a test helper | Through a JVM-mate's source only |
|---|---|---|---|---|---|
| tutorial commit `b7d48aafa..2a9c68043` (`en_us.json`, `guide.json`, advancements) | 7 | 336 | 113 | 55 | 138 |
| `8efd36f9f` (0.39.2) | 51 | 585 | 537 | 0 | 6 |
| `742414649` (0.39.1 fix) | 4 | 7 | 0 | 0 | 6 |
| `22185035b` (0.39.1) | 39 | 529 | 520 | 0 | 0 |
| `2924945ec` (0.39.0) | 511 | 737 | 587 | 0 | 0 |
| `fd9ed2c69` (0.38.4) | 346 | 637 | 546 | 0 | 0 |
| `0c35441bc` (0.38.3) | 52 | 686 | 554 | 52 | 42 |
| `ff34cb81a` (0.38.2) | 27 | 514 | 509 | 0 | 0 |
| `3c1c22c98` (0.38.1) | 38 | 646 | 640 | 0 | 0 |

The other picks of each row come through their own source. A "JVM-mate" is one of the 7 other test classes that shared the JVM (`LANE_GROUP` 8): its source is in every load set of that JVM.

- The batches pick 57 % to 82 % of the classes, almost all through a production file that the JVM loaded and initialized.
  - The fluid solver core (`SparseNewton`, `PhaseLayout`, `NetworkReduction` and others) appears in about 450 load sets.
  - The equipment designs (`CentrifugalCompressorDesign` and its siblings) appear in 415; `EquipmentShape` in 537.
- Recording each test class apart, still by class file, would remove only the JVM-mate column: 138 of the tutorial commit's 336, and 0 to 42 of a batch's picks. The large cut needs to know which methods ran.

## Design

### Recording: a method probe per method entry

- `tools/merge-lane/method-agent/` is a Java agent with no dependency: `Agent`, `Probe`, `Hits` and `Windows`.
  - It inserts 8 bytes at the start of every method of `com/wormzjl/icheme/` (main and test classes): `ldc_w id; invokestatic lane/Hits.hit(I)V; nop; nop`.
  - 8 is a multiple of 4, so tableswitch padding holds and every relative branch offset stays.
  - The absolute offsets move by 8: the exception table, the first StackMapTable delta and every `Uninitialized` entry, and the line and local variable tables. Type annotations on code are dropped.
  - Checked offline on JDK 21: the 5,978 compiled classes link the same with and without the agent (5,176 link; 802 miss a client dependency both ways). 72,928 methods were probed, none left out.
- `Hits.hit` costs one array load and a branch once JIT-inlined. A method's first call in a window takes a lock and appends its id.
- `Windows`, a JUnit `TestExecutionListener` registered through `META-INF/services`, closes a window when a test class finishes. The window's method ids and the mod classes first loaded in it go to `<task>-<pid>-<time>.hits` beside the `-Xlog` load logs.
- `record.init.gradle` builds two jars with the project's toolchain and adds `-javaagent` to every recorded test task; `-PlaneMethods=false` leaves it out.
  - The agent jar holds `Agent`, `Probe` and `Windows`.
  - `lane-method-hits.jar` holds `Hits` alone and goes on the bootstrap class path (`Boot-Class-Path`). A probed class reaches it from any loader, including a test's own loader over the platform loader. The recording run found two such tests ([METHOD_SELECTION_REVIEW.md](METHOD_SELECTION_REVIEW.md)).

### What a test class depends on: its window and the windows before it in its JVM

- The test classes keep sharing JVMs (8 to one).
- A class's static initializer, or a cache filled on first use, runs in the window of whichever class needed it first. A later class in the same JVM uses the result without running that code.
- So `save` stores, per test class:
  - `methods`: its own window;
  - `prior`: the windows of the classes before it in its JVM, less those classes' own test-class methods;
  - `loads` and `priorLoads`: the files of the mod classes first loaded in those windows.
- `select --methods` chooses which of them count:
  - `closure` (the default, owner 2026-12-04): the own window, then each earlier window's method whose class the test reaches, transitively. A class is reached through the test's methods' classes, the classes their code names, and those classes' supertypes. A static initializer or lazy cache that the test reads through a class it names counts.
  - `prior`: every earlier window of the JVM.
  - `own`: the window only. It misses a change in an initializer an earlier class ran, and is for comparison only.
  - `off`: class files, as in version 1.
- What `closure` does not see: state put into a class the test reaches, by code of a class it never reaches (reflection by name, or registration in an order-dependent run).

### What changed: a normalised bytecode digest per method

- `tools/merge-lane/methods.mjs` hashes each method: flags, name, descriptor, annotations, exceptions and code. Every constant-pool operand is resolved to what it names, and the debug tables are left out.
  - A comment, a moved line or an unrelated constant-pool entry moves no digest.
  - A compile-time constant javac copies into a user changes the user's `ldc`, so the user's digest changes. The source-scanning constant rule is not needed for version-2 entries.
  - A lambda body is folded into the methods that create it: they hash its digest, not its numbered `lambda$x$N` name. A recorded lambda is stored as its creator.
- `save` writes the table of every method's digest at HEAD to `methods/<commit>.json.gz` beside the map: about 1.4 MB, keyed by a 10-character hash of the method key. Tables that no record names are deleted.
- `select` compares, for each method a test class ran, the table at the load set's commit with the working tree's classes. For a replay `--since A..B` it compares the tables of A and B, made with `affected.mjs digest` on a compile of each.

### What a method digest does not show

- **Shape.** A class's shape is its flags, supertypes, annotations, record components, fields and its instance methods that are not private.
  - A change there reaches a test through dispatch (an added override) or reflection (Gson, records, `getDeclaredFields`) without changing any method it ran.
  - Such a change picks the test classes that reach the class, or loaded it in their own window (`closure`), or loaded it up to the end of their window (`prior`).
- **Resources.** A changed resource picks the test classes that ran a method holding a string that names the file or its folder. The string can be in code or in an annotation such as `@CsvFileSource(resources = ...)`, and lambdas count with the methods that create them.
  - A method of a `readers.txt` reader counts too.
  - So does a method of a class in the resource's package, but only where no method anywhere names the file.
- **Unchanged rules:**
  - a build-file change or an unnamed test resource runs everything;
  - a test class whose own source changed runs;
  - `DeterministicMathSourceTest` runs for the sources it scans;
  - a class with no record, or a version-1 record, or no table at its commit, is judged by class files as before.

### Map format, version 2

- New fields are additive, so readers of version 1 keep working.
  - `map.methods` is the list of method keys.
  - Each new entry adds `methods`, `prior` (indices into `map.methods`), `loads` and `priorLoads` (indices into `map.files`). Each is a sorted list stored as base-36 differences.
- Every entry keeps `files` and `init`, which a version-1 `select` and `save` read and write back unchanged.
- The map is re-recorded test class by test class as lanes run: a class with only a version-1 record is judged by class files until a lane records it.
