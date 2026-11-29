# MERGE-AND-RELEASE: main 0.37.3 into the batch, the merge preparation, the final lane, the release commit

Owner, 2026-11-30: "Yes, merge main in", then "do merge prep and merge to main when done, no need to ask further".
Same thread (Opus high), same worktree and branch. Four phases in order; the parent makes the merge into `main` itself.
Read first: `.claude/skills/merge-prep/SKILL.md`, `rules/saves.md`, `rules/measurement.md` (the final lane's lines),
`rules/documentation.md` (index conflicts), `documentation/reference/COLLABORATION.md` (numbers), `tools/merge-lane/README.md`.

Rules: one Gradle invocation at a time, `--max-workers 4` outside the lane; classes by name with `--tests`; no
`--rerun-tasks`; never `git stash`, never `git add -f`; no push; no dev client; do not touch the main checkout or any other
worktree. Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Commit this brief as
`MERGE_AND_RELEASE_PLAN.md` in the batch folder before phase 1.

## Phase 1: merge `main` (`abf489f7b`, 0.37.3) into the batch

**Precondition:** on `claude/port-lines-and-desalter-unit-211126` at `967c0ed2e`, clean. Else stop. That commit is the
return point (`git merge --abort` if the merge must be given up; say so, reset nothing).

`git merge --no-ff main`. The parent's preview (`git merge-tree`, R): 47 files changed on both sides, 19 conflict, the
rest auto-merge. Every decision below is settled; only compile fixes should arise.

| File | Resolution |
|---|---|
| `NetworkProtocol.java` | `VERSION = "icheme-30"`. The javadoc keeps both paragraphs (28: this batch's, on its branch only; 29: `main`'s) and adds 30: the two together, this merge. |
| `EquipmentNetworkCodecTest`, `FluidPacketCodecTest` | assert `"icheme-30"`; the comments keep both histories. |
| `FORMATS.md` | the protocol rows say `icheme-30`; the paragraph under them names 28, 29 and 30. State format 56 and shape fields 19 stand (`main` still says 54 and 18; it changed only the protocol rows, R). Record 30 in `COLLABORATION.md` if it lists numbers. |
| `ValveGeometry.java` | keep this batch's `pressureOnPipe`, `pressureOutline`, `pressureBodySize`; take `main`'s `casting(od, ...)` form of `pressureRadius` and of its neighbours. `pressureOutline` repeats the casting's dimensions as literals: compare each with `main`'s body and top after its change. A mismatch is reported, not silently fixed. |
| `layouts.txt` | row by row (R: 157 rows; 5 changed only on `main`, 8 only here, none on both): each side's rows. Then the golden test below decides. |
| `CHANGELOG.md` | `main`'s `## [0.37.3]` as released; this batch's entries stay under `[Unreleased]` above it. |
| `documentation/INDEX.md` | both sides' rows, by the index rule. |
| 11 code guide chapters | both sides' facts; where both rewrote one paragraph, one paragraph that holds both; no history. |

Auto-merged, to check by reading and by the compile:
- `PassiveStepSolver.PipeObservation` gained `ValveWear` on `main` (observational; `withValve(drop, c, wear)`, `ValveWear.NONE`):
  any constructor call of this batch with the old arity. Two trailing components on one record stay in number order, with
  no constructor whose last argument could mean either.
- `main` removed the heat page's Clean payload (`fluid_clean`), the column's `CLEAN` action and the old device door:
  this batch's code in `Integrity`, `ColumnOperation`, `FluidDeviceScreen`, `FluidNetwork`, `DeviceColumn`, `ViewBuilder`,
  `FluidWorldAuthority`, `PhysicalRegistry`, `EquipmentShellBlockEntity` must not bring them back.
- `main` added no reader of boundary kinds (R: its diff has none); `Releases.source` keeps `default -> false`. Confirm on
  the merged file that MINT is still not released.
- The five lang files parse as JSON with no duplicate key.

Then, before the merge commit: no conflict marker (`git grep -n '^<<<<<<<\|^>>>>>>>'`), `git diff --check`, the code guide
`README.md` under 150 lines, `git ls-files -i -c --exclude-standard` empty. One compile of the three source sets
(`testClasses compileFluidGameTestJava`). Compile fixes go inside the merge commit, each named in its message.

After the commit, once, by name: `EquipmentLayoutGoldenTest`, `EquipmentNetworkCodecTest`, `FluidPacketCodecTest` (the
conflict files' tests). If the golden table differs from the merged code's: list every differing row with the side whose
change reaches it (candidate: `main`'s casting on this batch's rows with a valve). Re-record only rows so explained, by
`rules/saves.md`, in a commit of its own. A row that neither side's declared change explains: stop.

**Stop (phase 1):** a resolution that needs a design choice not settled above. Else go on.

## Phase 2: the merge preparation, brought up to date

The batch was prepared before its first lane (`60d5e946a`). Since then: Route D (in and out), TAKE-FILL, the booked take,
MINT, this merge. Bring each item up to what the code now is, by the skill:
- **`CHANGELOG.md`, `[Unreleased]`:** the batch's line says what is now true: a placeholder junction's first fill reads
  its source's start state and is a mint, booked as one MINT record at the fitting (owner's ruling, 2026-11-29); state
  format 56 with MINT; protocol `icheme-30`; shape fields 19; `main` 0.37.3 merged; its commits and folder.
- **Code guide:** the chapters whose code changed since the preparation (`fluid-interval.md`, `fluid-laws.md` and any
  other that describes `StartSeeds`, `PassiveStepSolver`'s take, `PassiveNetwork`'s mint, `TagTransport`,
  `ConservativeTransport`'s kinds) and the chapters merged in phase 1: facts from the merged code; each touched chapter's
  snapshot line.
- **Tutorial:** nothing a player meets changed since the preparation: record "tutorial: no change since the
  preparation". If phase 1 merged guide files from both sides, run `GuideFileTest` and `GuideCoverageTest` once.
- **Translations:** `translation-commit` skill's offline checks on the merged lang files. A translation commit only if
  they show a gap.
- **Tooling cleanup:** `perl tools/merge-lane/main-reach.pl .` on the merged tree; nothing this batch wrote for
  measurement stays in `src/main`. Route D's documents stay in the batch folder as history. No gate or bound changes.
- **`AGENTS.md`, "Physics and defects", after the conservation line** (the owner's ruling; its style: what to do, no
  rationale, dates or quotes): "- A junction built on an empty line is filled when flow first reaches it. That fill is a
  mint: it is booked as one `MINT` boundary record at the fitting, and no source, vessel or port is charged." The same
  rule, with the tag pass's default contents, in `rules/physics.md`.
- **`documentation/INDEX.md` and the batch README:** status and one history line per task.

Tests in phase 2: only what an edited test or a re-recorded file needs, by `affected.mjs`. No other run; the lane follows.

## Phase 3: the final lane, once, on the prepared tree

`bash tools/merge-lane/lane.sh head` in the background, defaults (`LANE_WORKERS` 8). No `--all`, no second lane, no
rerun of a step on your own. The first lane (`60d5e946a`) failed on code that is gone; this is the batch's lane on its
final code. State the selection it makes and why each step is due.

Expected: every task green; the references this batch's README states; the dense GameTests 4 of 4; the campaign with
refused 0 and every closure inside its bound; seed 431 with one hold, island 40 committed 2,010, class e:new, as in
`main`'s last lane (`engine-equipment-tweaks-1a734d/tmp/merge-lane/head/campaign-coking-random-report.txt:191-193`).

Outcomes (as `LANE.md` section 3):
- A reference moved that a README line states with old, new and bound: list it, go on.
- A wall-deadline hold: replayed once, alone, then both readings reported.
- A failed test or GameTest, a refused campaign input, a closure breach, a held seed not held in `main`'s last lane, a
  moved reference no README line predicts: **stop and report at once**; fix nothing, rerun nothing.
- Past 8 minutes with every step due: say so with the test counts per task (no times); go on.

## Phase 4: the release commit (only after a green lane)

`git rev-parse main` is still `abf489f7b`; if not, stop. One commit, the pattern of `main`'s "Release 0.37.3" commit:
`[Unreleased]`'s entries under `## [0.38.0] - 2026-11-30` (`[Unreleased]` stays, empty); `mod_version=0.38.0` (the
parent's choice under the owner's word: a new unit and a solver change; the owner can change it before a push); the
batch's status in `documentation/INDEX.md` and its README: merged as 0.38.0 with the lane's commit and counts. It changes
no code, so no test follows. Do not merge into `main`.

## Report

At the end, at most 40 lines, committed in the batch README and as your final message: the merge commit and each
resolution in a line; the compile fixes; the golden table's verdict; each preparation item; the lane per task (classes,
tests, failed), the references read and moved, the GameTests, the campaign (seeds, refused, holds by class against
`main`'s last lane); the release commit; `git status` clean; `main`'s sha. State that every pass measured on `967c0ed2e`
went stale at the merge and what ran on the merged tree.

Cadence: at most one update every 50 minutes; a stop at once with its options; one final report. No turn-ending progress
notes in between.
