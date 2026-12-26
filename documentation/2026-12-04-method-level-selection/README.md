# Method-level test selection

Purpose: the merge lane's test selection (`tools/merge-lane/affected.mjs select`) picks a test class by the methods it ran and that changed, not by the class files it loaded (owner, 2026-12-04: "make tests triggered on changed methods, not class files").

Lane: `tools/merge-lane/` only (a documentation and tools change; no `src/`).

Status: built on `claude/elated-bouman-5c2b0a` 2026-12-04; merged into the batch branch of `2026-12-04-test-world-pump-control` 2026-12-06 (owner: "yes"; not on main, not pushed); `closure` the default on the owner's word.

## Documents

- [METHOD_SELECTION_PLAN.md](METHOD_SELECTION_PLAN.md): today's selection measured by cause, and the design (recorder, digests, map version 2, policies).
- [METHOD_SELECTION_REVIEW.md](METHOD_SELECTION_REVIEW.md): the recording run, the replays old against new, the costs, the language file.

## Code areas

- `tools/merge-lane/method-agent/`: the method recorder, a Java agent with a JUnit listener.
- `tools/merge-lane/methods.mjs`: per-method bytecode digests, class shapes, strings and references.
- `tools/merge-lane/affected.mjs`:
  - `save` stores each class's methods and loads per window (map version 2) and the digest table of HEAD;
  - `select --methods closure|prior|own|off` (`LANE_METHODS` in `lane.sh`);
  - `digest` writes the table used by replays.
- `tools/merge-lane/record.init.gradle`: builds the agent jar and adds `-javaagent` to recorded test tasks.

## Owner decisions

- 2026-12-26: key-level selection for the language files, and every picked test makes sense for the modified function ("changing localization trigger so much test cannot be tolerated"). It replaces the 2026-12-04 decision to leave the language file whole.
- 2026-12-04: `closure` is the default policy; `own` and `prior` stay as options ("build it the way you proposed", relayed by the session that started this one).
- 2026-12-04: no key-level selection for `en_us.json` for now; it stays an open item with its estimate (tutorial commit: 88 classes to about 20).
- 2026-12-04: the third Gradle run during the recording (worktree `strange-kalam-f2bdb3`, the plant-monitor thread) was a race in the same minute; no action. Later runs count the Gradle runs on the whole machine just before each start.
- 2026-12-06: the by-name run of `TutorialNetworkCodecTest` and `PackagedSparseLuTest` under the fixed recorder allowed ("allow the two recorder runs"), and every thread's tests go through `select` ("any future tests in sub-threads needs to use this procedure to prevent any unnecessary tests"). `AGENTS.md` and `rules/measurement.md` now say a pass stands until something the test "ran or loaded" changes.
- 2026-12-04: one recording run allowed ("Allow one run", relayed by the session that started this one). It covers the test step over the 792 classes the replays picked, with the left-out tests excluded. It runs at 8 workers only with no other Gradle invocation on the machine, else 4, and records into this worktree's `tmp/` with the shared load map untouched. A second run needs the owner's word again.

## History

- 2026-12-04: today's selection replayed on 8 batch merges and the tutorial commit and split by cause (plan, first section). The recorder, digests and selection were built and checked offline on JDK 21: every class links the same with and without the agent, and a fabricated record selects as designed. Digest tables were made for the 16 replay commits by compile only.
- 2026-12-04: the one recording run: 792 classes, 5,037 tests, 2 failures caused by the recorder (tests with their own class loader). `Hits` moved to the bootstrap class path. Replays of 11 ranges old against new: `closure` picks 22 % to 90 % fewer classes, and every class that failed in the two replayed lanes is still picked. The resource rule now reads annotation strings and uses the package fallback only for unnamed files. The id lists are packed, which takes the map copy from 4.5 MB to 1.5 MB.
- 2026-12-04 (`6ba6384ab`): checks on real compiles. A comment, an inlined constant and one method body each select as designed. The known failures are picked by the method rule, and three classes that `closure` drops ran no equipment code. The Gradle-built jars were checked offline. chain-100 records without the recorder. The scratch worktree is removed.
- 2026-12-06: merged into the batch branch of `2026-12-04-test-world-pump-control` (`14a170e47`). The by-name run of the two own-loader classes under the fixed recorder (worktree `test-world-startup-crash-c29f8a`, `tmp/recorder-check/`): `TutorialNetworkCodecTest` 3 of 3 and `PackagedSparseLuTest` 1 of 1 pass; their windows hold 2,043 and 62 methods outside the test class, `TutorialNetworkCodecTest$ServerSide` and the jar's `SparseLuSolver` among them. The thread procedure (`select --since`, `PICK` lines only, `FULL` reported) went into `AGENTS.md`, `rules/measurement.md` and `COLLABORATION.md`.
- 2026-12-26 (branch `claude/psa-look`): thread runs judged by methods, language files by key, files by who reads them, forms by who ran them (`tools/merge-lane/README.md`, "Method-level selection" and the two sections after it). One new sound: 605 classes before, 22 after. Checks: 256 altered lines of `en_us.json` in six samples, 105 failing classes, all picked (the first form of the rule missed two, each repaired by a general rule); nine batch ranges replayed old against new, 2 to 8 source-scanning classes per range that the old rule missed; the changed-lines fallback against the exact tables on two ranges, short only of 3 and 4 classes that the old table format picks for a new static field. Not checked: the failures stored by earlier lanes. Limit: a change to code that every world test runs, such as `MaterialCatalog.parse`, still picks some hundreds of classes.
