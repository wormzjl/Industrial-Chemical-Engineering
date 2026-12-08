# Condenser rate (O1): build review

Batch 2026-12-08-flow-valve-pocket-hold. Plan `CONDENSER_RATE_PLAN.md`; diagnosis `GAMETEST_WARM_REVIEW.md`. Branch
`claude/valve-law-seed156-5d1cc1`, merged up to `a0a2fe7af` (a fast-forward). Labels: **measured**, **read**, **candidate**.

## The change (`d1248e74f`)

- `ColumnOperation.heatRead`, one statement, as plan section 3:
  - before: `if(utility.kind()==Utility.Kind.PUMPAROUND)due=owedOverSlice(due,asked,seconds);`
  - after: `due=utility.sign()*owedOverSlice(utility.sign()*due,asked,seconds);`
- One rule in the comment above it and in the Javadoc of `Utility`, `heatRead` and `owedOverSlice`. Nothing else in
  `src/main`: not the relay, `asked`, `excess`, `rate`, `room`, the bound, the hold or the wakes.
- `src/main` 1 file, +14 −10 lines (code: one statement; the rest comments and Javadoc). `src/test` 1 file, +13 −5.
- No saved format changes: the transit is saved as before.

## Tests

- `ColumnRunTest.aPumparoundCoolerIsOwedItsHeatAtTheDutysRate`: the last block is restated (one assertion), and so is its
  Javadoc. Before: `assertEquals(0, apart, 1e-9, "the condenser's water is handed all its transit")`. After: every water
  read is handed at most the rate asked over its slice, `due <= asked × seconds × (1 + 1e-9)`, the cooler's assertion.
  It was pinned by F2 of batch 2026-11-27-port-lines-and-desalter-unit (the condenser kept the lump rule). The old form
  fails under O1: `apart` moved from 1.21e-15 to 1.50e-9 against its 1e-9 bound (the cut binds by rounding on this rig,
  where a slice is one cycle). **measured**
- `ColumnRunTest.aPumparoundCoolersCutHandsALumpOutAtTheRate`: the giving side is added on the signed call. A lump of
  −5 × asked × seconds comes out in five parts of −asked × seconds, and a giving side's positive due (150 J) passes
  whole. New assertions; none restated.
- Restated assertions in all: **1**. No tolerance changed.

### The picked tests (`affected.mjs select --since acd8b2cbf`; 4 of 784 classes, no `FULL` line)

| Class | Tests | Failures | Note |
|---|---|---|---|
| `ColumnRunTest` (7 methods left out by select's `!` lines) | 70 | 0 | F2_RATE moved (below) |
| `DeadEndPruningTest` (1 left out) | 1 | 0 | |
| `DesalterOperationTest` | 11 | 0 | printed lines identical |
| `DeterministicMathSourceTest` | 2 | 0 | |

`holdGates`, `columnGates`, `equipmentGates` and `fluidSolverRegression`: nothing picked. **measured**

### Moved references (printed lines against the first lane's stored results, `valve-law-final-lane-985331`)

| Reference | Old | New | Tolerance | Cause |
|---|---|---|---|---|
| `F2_RATE ... apart` (ColumnRunTest) | 1.21e-15 | 1.50e-9 | was 0 ± 1e-9; restated to `due ≤ asked × seconds` | O1: the water's read is cut to the rate; on this rig the cut binds only by rounding |

All 151 other printed lines of `ColumnRunTest` and the 24 of `DesalterOperationTest` are identical. **measured**

## The GameTest batch (`column-operation` alone, run id `o1-rate`)

`column_gametest condenser_W=-1.93808e+06 condenser_K=332.150 water_kg_s=21.8465 warm_K=21.2605 expected_K=21.2233`,
`taken_mol=2134.13`: the warm is +0.18 % of expected, within the 1 % the plan expected. "All 1 required tests passed".
**measured** (The probed lump-rule run on the same batch read 21.029 against 21.244, −1.0 %.)

## The gate before the lane

The picked tests pass with one lump-rule assertion restated, the GameTest batch passes, no island held and no
conservation check failed in the picked runs: the gate is passed. **measured**

## The lane

`bash tools/merge-lane/lane.sh head` ran once, at `bf2a7763c`, in this worktree; its folder is `tmp/merge-lane/head`
(git-ignored). It is compared with the first lane, `valve-law-final-lane-985331/tmp/merge-lane/head` (`acd8b2cbf`), by
`compare.mjs` and the reports. **measured**

- Steps due: `test` (4 of 784 classes: the four above), `gametest`, `campaign`. Skipped: `regression` (it loads
  nothing that changed); `holdGates`, `columnGates`, `equipmentGates` (nothing picked); chain-100 (not run); junction
  lines (nothing the junction tests load changed; the baseline stands).
- `test`: tests=84, failures 0, errors 0. No `FAILED` line anywhere in the lane.
- GameTests: "All 184 required tests passed". The column's line: `condenser_W=-1.93808e+06 condenser_K=332.150
  water_kg_s=21.8465 warm_K=21.2605 expected_K=21.2233` (+0.18 %), `taken_mol=2472.47`. The first lane read
  22.4535 K against 21.2211 K and failed.
- Campaigns: every held seed is the first lane's, at the same tick, and `refused=0` in every run. Newton solves, Newton
  iterations and implicit solves equal the first lane's to the count: cold 68854 / 482452 / 30881, bundled
  13507 / 107670 / 8273, coking 119048 / 658120 / 57977 (coking summed from its report; `compare.mjs` printed cold and
  bundled).

| Run | Seeds | Clean | Refused | Held (tick), this lane | Held (tick), first lane |
|---|---|---|---|---|---|
| cold random | 18 | 16 | 0 | 226 (2705), 514 (2421) | the same |
| bundled random | 14 | 14 | 0 | none | none |
| bundled defaults | - | - | - | not run (no watch seed) | - |
| coking random | 36 | 30 | 0 | 6 (1702), 246 (10991), 279 (2348), 431 (2110), 621 (2179), 908 (24979) | the same |

- Printed lines that moved: `F2_RATE ... apart` 1.21e-15 to 1.50e-9 (the restated test, above). Two other diff lines
  carry no value: a `double[]` identity hash in ColumnRunTest's "queued port gate" line (`[D@1c5d376c` to
  `[D@1be52113`; the other 1189 characters are equal) and a Log4j console warning in DesalterOperationTest's output.
- After the lane: `git status --short` empty; `git rev-parse main` = `c8db37fe0` (unchanged).

## Not shown

- The 7 `ColumnRunTest` methods and the 1 `DeadEndPruningTest` method that select leaves out (its `!` lines, for cost)
  did not run, here or in the lane. Three of them read a condenser's water:
  `aCondensersWaterValveCarriesItsDutyOverTheWatersRise`, `withoutItsValveACondensersWaterRunsAsBefore` and
  `anAirCondensersFansWithoutPowerHoldWhatNaturalDraughtHoldsAndPowerBackResumes`. Whether they pass under O1 is not
  shown.
- The stopped or cut column's transit (due x dt / 240 s per slice) and a backlog's drain over the hold were not
  exercised by a picked test with a moved value; no destroyed-energy record moved in the picked tests' printed lines.

## The left-out tests

The lane never runs the methods of `left-out.txt`. The 8 that `select --since acd8b2cbf` printed on its `!` lines for
the classes O1 reaches ran by name, once, at `38334813d`: one `test` run with `-PlaneTests` holding one line per method,
the lane's init script and 4 workers. It started after the two other Gradle runs on the machine dropped to one.
**measured**

| Method | Result |
|---|---|
| `ColumnRunTest.aCondensersWaterValveCarriesItsDutyOverTheWatersRise` | pass |
| `ColumnRunTest.withoutItsValveACondensersWaterRunsAsBefore` | pass |
| `ColumnRunTest.anAirCondensersFansWithoutPowerHoldWhatNaturalDraughtHoldsAndPowerBackResumes` | pass |
| `ColumnRunTest.aDismantledColumnLeavesWithItsPorts` | pass |
| `ColumnRunTest.aFullBufferDoesNotDependOnWhenItsIslandsJobsComplete` | pass |
| `ColumnRunTest.aHorizonPassedBeforeItsDeadlineFiresWithACycleDueBehindIt` | pass |
| `ColumnRunTest.solidsInTheFeedLeaveByTheBottoms` | pass |
| `DeadEndPruningTest.aFilterBranchOnATanksJunctionIsPrunedKeepsItsCakeAndRejoinsWithADestination` | pass |

- Nothing was restated and nothing changed.
- The condenser-water methods' printed lines, **measured**:
  - `U2_VALVE` at three set points: target equals expected, 0.011965, 0.017094 and 0.005982 kg/s; outlets 310.00 and
    325.00 K.
  - `W5_FANS_UNPOWERED`: LIMITED, power 80 %, fans 0 %.
  - `W5_FANS_POWERED`: draw 590.5 W, RUNNING, fans 40 %.
- No stored result for these methods exists to compare against. No stored `ColumnRunTest` XML in any worktree's `tmp/`
  holds a test case for them, and no stored file holds a `U2_VALVE` or `W5_FANS` line. **read**
- The XMLs are kept in `tmp/condenser-rate/left-out-results/` (git-ignored).
