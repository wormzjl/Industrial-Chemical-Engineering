# Merge preparation: the valve-law branch (2026-12-08)

Branch `claude/nostalgic-ishizaka-66196c`, on `main` `c8db37fe0` (0.40.4). It holds two batches:
[2026-12-08-flow-valve-pocket-hold](README.md) (this folder) and
[2026-12-08-valve-law](../2026-12-08-valve-law/README.md). The owner asked for the preparation ("Yes, prepare the
merge"). The merge to `main`, the version and any push are the owner's.

## What merges

| Part | Files | What it is |
|---|---|---|
| The fix O4 | `PassiveNetwork.mintJunctions`, `PassiveStepSolver.balanceStarts`, a comment in `PhysicalFluidTopology` | Every junction the mint leaves undriven is a placeholder, decided on the ambient |
| Its tests | `FlowValveAboveFillingTankTest` (new), `PlaceholderJunctionTest`, `UndrivenPocketMintTest` (four assertions restated) | The test world of hold-fuzz seed 156; the old rule's assertions with old and new values in `O4_BUILD_REVIEW.md` |
| Counters | `SolverDiagnostics`, counting statements in `PassiveStepSolver` | `valveModeChanges`, `valveFailureOpenings`, `valveBalanceRestarts`, `flowValveSolves`, `flowValvePasses`; off by default |
| Harness option | `tools/unified-thermo-port-forms/hold-fuzz-bundled/` | `-PholdFuzzFlowValves=true`; off by default, the lane does not turn it on |
| Documents | the two batch folders, `documentation/INDEX.md` | |

No saved format, no wire format, no language file, no Gradle file changes. `git diff main` at the lane's commit
`acd8b2cbf`: 19 files, 1662 lines added, 49 removed; the preparation adds documents only.

## The checklist

- **Changelog:** two lines under `[Unreleased]`: the fix under Fixed, the harness option and the counters under
  Changed. The fix line names the reversed rule of `543670aee`.
- **Version (proposal, the owner chooses):** 0.40.5, a patch: one fix and measurement tooling. The other reading is
  0.41.0, since the fix changes a solver rule (the changelog's rule gives a solver change a minor). Earlier solver
  fixes of this size went out as patches (0.38.1, 0.38.2). Not bumped.
- **Translation commit:** none. `en_us.json` did not change (read from the diff).
- **Code guide:** four chapters, snapshot `1f73b7dd7` (the last commit that changes `src/main`), 2026-12-08:
  - `fluid-step.md`: the Placeholders paragraph states the rule for every undriven junction and where it is decided;
    `PassiveStepSolver` 2833 to 2853 lines.
  - `fluid-interval.md`: `PassiveNetwork` 519 to 522 lines; the mint's mark in "Junction buffers are not inventory".
  - `fluid-solver.md`: the five counters named; `SolverDiagnostics` 351 to 362 lines.
  - `runtime-registry.md`: `PhysicalFluidTopology` 1334 to 1335 lines (a comment).
  - Checked: in these four chapters no other table row's line count differs from its file.
- **Tutorial: no change.** Nothing a player meets changed: no block, screen, key, number or picture.
- **`FORMATS.md`:** no change. The placeholder mark is already in the state format (55).
- **Ignored files:** `git ls-files -i -c --exclude-standard` is empty.

## Tooling cleanup

- **Probes, single use, removed.** Each was committed and reverted on its thread's branch; the last commit that holds
  it: `0b9b6fd6b` (the pass probe of seed 156's replay; reverted by `f770f2d92`), `3ee695412` (the reach counts;
  reverted by `d706c994c`), `71c1fd108` (the split of the 265 junctions; reverted by `342def2e4`). `git diff main`
  holds no probe line (read: the four `src/main` files' diffs are the fix, the counters and comments).
- **Kept in `src/main`:** the five counters. They are `SolverDiagnostics` counters like the others, off by default,
  and the harness prints them on its `COUNTERS` line.
- **Kept in `tools/`:** the flow-valve option of `tools/unified-thermo-port-forms/hold-fuzz-bundled/`, a harness a
  Gradle task runs; its README and the row in `tools/INDEX.md` name this batch.
- **`perl tools/merge-lane/main-reach.pl .`:** 6 classes unreachable, none of this branch (`DhBridge`, `DhGroups`,
  `IrisBridge`, `FluidConversionCategory`, `IChemEJeiPlugin`, `ConversionLines`). The branch adds no class to
  `src/main`.
- **Tool folders:** none created, none removed. The branch used `tools/unified-thermo-port-forms` and
  `tools/merge-lane`; both are live.
- **Scratch, never tracked:** the toy and count scripts (`tmp/valve-law/` here, `tmp/seed156/` and
  `tmp/pocket-hold/` in the build thread's worktree). Their results are in the batch documents. They are deleted
  after the merge.
- **Test run for the cleanup:** none. The preparation changed documents only.

## The final lane

One lane, `bash tools/merge-lane/lane.sh head`, on a tip that contains `acd8b2cbf`, in a thread of its own (Opus,
medium; branch `claude/valve-law-final-lane-985331`). Running at the time of this commit; its result follows here.

## Open at the merge

- The owner's ruling on the valve law (the main thread recommends not building the row).
- The items of the two batch READMEs, among them: the rule of `543670aee` is reversed; the refinement `1f73b7dd7`
  is wider than the split measured; O3 and O1 are not built; no campaign turns the flow-valve option on.
- The in-line batch (`2026-12-08-hold-fuzz-in-line`, branch `claude/distracted-khorana-44748d`) is not part of
  this merge.
