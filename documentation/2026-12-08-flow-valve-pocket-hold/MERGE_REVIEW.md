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

One lane, `bash tools/merge-lane/lane.sh head`, on `acd8b2cbf`, in a thread of its own (Opus, medium; branch
`claude/valve-law-final-lane-985331`; its folder `tmp/merge-lane/head` with `REPORT.txt` in that worktree). It ran
once to its end. **One GameTest failed, so the batch is not ready to merge.** `main` did not move (`c8db37fe0`); the
lane left no tracked change.

| Step | Result (measured) |
|---|---|
| `test` | 414 classes (403 of `test`, 11 of `holdGates`), 2,739 tests, no failure. `LiquidHighPointTest`, `PlaceholderJunctionTest`, `UndrivenPocketMintTest` and `FlowValveAboveFillingTankTest` ran and passed |
| `regression` | chain-100 exact, not moved |
| `gametest` | 184 run, 183 passed, **1 failed** |
| `campaign` | cold 16 of 18 clean, bundled 14 of 14, coking 30 of 36; `refused=0` in every seed. Every held seed (cold 226, 514; coking 6, 246, 279, 431, 621, 908) held at the same tick in the lane of `1874b340f`: no new hold, none fixed |
| Junction lines, `MIXED_GAS_COST` | 25 lines equal the lane of `1874b340f`; 8 `LIQUID_JUNCTION` lines equal an earlier lane but for round-off in `junctionShare`; `MIXED_GAS_COST` 310, not moved |
| Counters against `1874b340f` (`main`'s changes since are in the difference too) | Newton solves: cold 68,715 to 68,854, bundled 13,209 to 13,507, coking 118,827 to 119,048 |

**The failure.** `aColumnRunsInItsPlantStopsAndLeaves` (batch `column-operation`, `ColumnOperationGameTests.warms`):
the condenser's cooling water warms by 22.45 K where its duty over its flow gives 21.22 K (+5.8 %, limit 5 %).

| Lane | taken_mol | water_kg_s | warm_K | expected_K |
|---|---|---|---|---|
| 2026-12-03, `0493a22a3` | 1301.30 | 21.8488 | 20.6272 | 21.2211 |
| `1874b340f` (0.40.2) | 2004.00 | 21.8257 | 21.0290 | 21.2436 |
| `f905ee2a6` (`main`'s code) | 2134.13 | 21.8257 | 21.0290 | 21.2436 |
| This lane, `acd8b2cbf` | 1301.30 | 21.8488 | 22.4535 | 21.2211 |

- **Expected:** at a steady state the water leaves 21.22 K above its inlet (1.938 MW over 21.85 kg/s).
- **Measured:** the mean over the test's 60 s window is 1.23 K higher: the water carried about 6.75 MJ more than
  the duty's 116.3 MJ in that window.
- **This batch moved it (read):** `git log f905ee2a6..main -- src/main/java src/fluidGameTest` is empty, and the lane
  of `f905ee2a6` passed.
- **Diagnosed** ([GAMETEST_WARM_REVIEW.md](GAMETEST_WARM_REVIEW.md); one probed run of the batch alone, on this
  code; probe `9c7030638`, reverted by `87965fafc`):
  - **No conservation defect in the run alone (measured there, not in the lane's full set).** Over the whole run the
    water carried 9.0768e8 J against 9.0697e8 J booked to
    it (0.08 %, the outlet node's hold-up). The heat in transit stays between 7.7e6 and 1.2e8 J with no trend. The
    water line's two junctions are not placeholders and no `MINT` was booked there.
  - **The cause (measured and read).** `ColumnOperation.heatRead` hands the condenser's water all the heat owed at
    its slice start; the column books each 20 s cycle as one lump. So the water gets one whole cycle's duty
    (3.876e7 J) in one slice and little or nothing in another: the outlet swings between about 298.5 and 327.2 K. A
    pumparound's cooler reads at the column's rate over its slice (`owedOverSlice`); the condenser and the reboiler
    do not.
  - **The test's mean is quantised.** Its window is 243 s, 12.15 cycles: it holds 12 or 13 deliveries. One delivery
    is 1.72 K, 8.1 % of the warm-up, against the 5 % limit. 12 deliveries give 20.6 to 21.0 K (the three earlier
    lanes and the probed run); 13 give 22.45 K (this lane). The count for this lane is arithmetic on its stored
    line, not a probed series: the probed run took 1977.98 mol and passed at 21.029 K.
  - **Not shown:** how this batch changes the outcome in the lane. The plant's take in the full GameTest set went
    from 2134.13 to 1301.30 mol; the run alone took 1977.98 mol; the 2026-12-03 lane had 1301.30 mol and 12
    deliveries. The lump rule itself is `main`'s code: this batch does not touch `ColumnOperation`.
  - The test's later stages (cut, Stop, kept contents, accounts) did not run in the lane; they passed in the run
    alone.
- **Options (none built; the owner's choice).** A fix means the lane's affected steps again, on the owner's word.
  - O1: the condenser's and the reboiler's sides read at the column's rate over their slice, as the cooler does.
    Candidate effect: a steady outlet near 319.4 K, the test passing unchanged at any phase, references moving in
    column and exchanger tests. A condenser delivers continuously. Unread parts: F2 of 2026-11-28 kept the lump for
    the condenser and the reboiler "as before" with no reason recorded; `ColumnRunTest` pins "the condenser's water
    handed all its transit"; the reboiler's due is negative, which `owedOverSlice` passes whole, so it needs a
    signed form. It needs a plan before a build.
  - O2: the test's window on whole column cycles; its error is not shown. O3: the test checks energy, not
    temperature; measured at 0.1 % in the run alone. Both are test only; the outlet's swing of about 28 K stays
    in the game.

**Printed lines that moved against the lane of `1874b340f`** (15 classes differ, most by console noise):

| Test | Old | New | Cause |
|---|---|---|---|
| `InlineFilterLineHoldTest`, junctions 4, 5, 7 | m=997.0549271126287 | m=1.0 | O4 (candidate): junctions built on water are placeholders now |
| `DesalterOperationTest`, `UNIT_STEADY` heat | 987692.439363389 | 987681.8090069899 | `main` (read: `DesalterOperation` changed after `1874b340f`, not in this batch) |
| `DesalterCutTest`, oil after | 19.741096545857268 | 19.741113774300494 | `main` (read), as above |
| `DesalterFieldWorldTest`, power | 226.02941387929832 | 226.54680369586703 | `main` (read), as above |
| `DesalterControlsTest`, water | 0.7499335787834616 | 0.7499335793011257 | `main` (read), as above |
| `CrudeUnitSampleTest$SimulatorRunTest`, packed | 24528 | 24532 | Not attributed |

No test asserts these lines; all of these classes passed.

## Open at the merge

- **The failed GameTest.** The batch does not merge until its cause is known and settled.
- The owner's ruling on the valve law (the main thread recommends not building the row).
- The items of the two batch READMEs, among them: the rule of `543670aee` is reversed; the refinement `1f73b7dd7`
  is wider than the split measured; O3 and O1 are not built; no campaign turns the flow-valve option on.
- The in-line batch (`2026-12-08-hold-fuzz-in-line`, branch `claude/distracted-khorana-44748d`) is not part of
  this merge.
