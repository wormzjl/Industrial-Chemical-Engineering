# Merge preparation

Batch `2026-12-30-work-limit-and-last-resort`, thread branch `claude/booking-from-start-27ecae`, from the batch tip `69bd3e09f`. Owner, 2026-12-30: "Prepare the merge". The version, the changelog's heading, the merge and the push are not in it.

## Summary

- **Tutorial:** no change.
- **Code guide:** seven chapters and the code map (`209d04798`).
- **Translation commit:** one line in four languages (`5c12b7525`).
- **Tools:** `network-rows-model` removed as single-use (`c9d45844d`). Nothing of the batch is in `src/main` that only tests reach.
- **Saved and wire formats:** none changed.
- **Final lane:** tests and regression green; **one of 212 GameTests failed**, a race in the test between the server's ticks and a worker (section 5). Its one replay alone passes on the values of 0.47.0's lane. The test is not changed; that is open.
- **Not run:** the campaign's 43 watch seeds above 200 (section 5).
- **One number in the changelog's entry is wrong:** "(28 before)" (section 6).

## 1. Tutorial: no change

What a player meets of this batch is one sentence, two config settings and a changed hold report.

- **The sentence** "Some steps were taken on the pressure and flow balance" stands where the notices about the amine's water and the water's chemistry stand, at detailed information only. The help tour of the vessel page already says that the display adds notices there (`tutorial.icheme.tour.fluid_device.vessel.6`). It stays true.
- **No step, screen, key, number or picture of the guide changed.** The guide names no config setting, no hold report and no solver limit.
- **No glossary term.** The sentence uses plain words and names nothing a player sets or builds.

## 2. Code guide: changed

| Chapter | What it now says |
|---|---|
| `fluid-step.md` | The step on the pressure and flow model: rows, rounds, refusals, what it leaves. `PressureFlowModel` in the class table; `solveExact` as the exact solve; line counts |
| `fluid-interval.md` | The booking from the step's start; what the interval does with a failed step; `MODEL_STEP` |
| `runtime-engine.md` | No certificate on a model step; `WORK_LIMIT`. The work limit, the stall guard and their settings were written with package A |
| `fluid-solver.md` | `SolveWork` |
| `fluid-thermo-port.md`, `client-screens.md` | The model step's notice. Both named a constant `SECOND_AMINE` that the code does not have; it is gone from them |
| `process-control.md` | Its snapshot; the removed rule left it in package D |
| `README.md` | The code map's two rows of the fluid solver, 149 lines |

- Each touched chapter's snapshot is `22446a185`, the last commit of the batch that changed production code.
- **`FORMATS.md`: no change.** The model step's key goes into `rejectionReasons`, which the checkpoint writes as a map from any text to a count. No reader, writer, facts field or packet changed.

## 3. Translation commit

- `gui.icheme.fluid.status.model_step` in `zh_cn`, `fr_fr`, `es_es` and `ja_jp`, in `en_us` order.
- `stale-translations.js`: one key missing in each file before, none after. `check.js`: 7,952 keys in each, no problem.
- `width.js`: 384 px in French and 386 in Spanish are the longest, for 292 in English. The status line is a door text that is cut at its width, with the whole line on hover.
- `stale-translations.js` also lists 48, 11, 5 and 22 lines whose English changed after their translation. This batch changed no English line, so they are older; they are left.

## 4. Tooling cleanup

- **`main-reach.pl`:** 6 classes unreachable by name, the same as at the last merges: two Distant Horizons classes, one Iris class and three behind the JEI plugin. None is of this batch.
- **Methods for tests:** `PassiveStepSolver.modelStep` and `solveExact` are called by `solve` in the game. Tests call them directly too.

| Folder | Verdict |
|---|---|
| `tools/engine-probe/` | Kept: in use. `answers.cjs` still applies to the source of today |
| `tools/held-job-cases/` | Kept: writes the cases of `HeldJobCasesTest` |
| `tools/network-rows-model/` | **Removed.** Research of the first review, concluded; nothing live names it and no kept folder reads it. Restore with `git checkout 5c12b7525 -- tools/network-rows-model` |

- Of older folders the batch used the hold-fuzz harnesses and the merge lane. Both are in use.
- `git ls-files -i -c --exclude-standard` is empty.

## 5. The final lane

**What had run green before it.** Each selection starts at the commit of the pass before it, so together they cover the batch.

| Pass at | `select --since` | Classes | Tests |
|---|---|---|---|
| Package B | `ecac5661d` | 357 | 2,428 |
| Package C, `89a8c6bd1`, the last of four | `336251561` | 597 | 2,464 |
| Seed 47's fix, `3abf8c625` | `89a8c6bd1` | 18 | 97 |
| Package D, second part, `88b98e01a` | `3abf8c625` | 368 | 2,495 |
| Package A, `61d9e2c92` | `eca849f8a` | 714 | 4,754 |
| Package A, `9c82a673d` | `193c069d1` | 83 | 787 |
| The two holds, `dab6e3f86` | `9c82a673d` | 500 | 3,451 |
| The four removals, `22446a185` | `dab6e3f86` | 558 | 3,828 |

**The command:** `LANE_TIPS=22446a185 LANE_WORKERS=8 bash tools/merge-lane/lane.sh head test regression gametest`, at `c9d45844d`. `LANE_TIPS` keeps only the classes that the commits after my last pass reach too. No picked class was left out by hand.

| Step | Result |
|---|---|
| test | 2 classes picked (`LanguageFilesTest`, `HeatDiagramTest`), 7 tests, all pass |
| regression | chain-100 exact: every deviation 0 |
| gametest | 212 run, 211 pass; `theResidueReactorMakesItsProduct` fails |
| campaign | not run, see below |

### The failed GameTest

`HydroReactorGameTests.theResidueReactorMakesItsProduct`: "The oil leaves with 11671.98 ppm sulfur". The reactor R-401 removed 49.5 % of the sulfur; its sheet says 56.2 %.

- **What should happen.** A reactor runs on a table that a worker solves for the stream it takes. When the stream or the catalyst has moved, it asks for the next table. In this test the first table is made on the first oil, and the second on the full flow. Only the second one gives the sheet's numbers.
- **What happened.** The test waits for 30 cycles in a row within 2 K of the sheet's rises and then judges the sulfur. The first table already lies within 2 K (11.07 K for 12.40 K), so the test counted its cycles. The test server runs 30 cycles in under a second, which is about as long as the worker needs for the next table. The test read the first table.
- **Measured in the replay,** once, alone, in a scratch worktree with a log line at each table:

| Cycle's tick | Event |
|---|---|
| 100 | First table asked |
| 3,700 | First table in force; second asked ("the flow moved to 32.07 kg/s") |
| 6,600 | Second table in force: the 30th of the 30 cycles, the last that could count |

- **The replay passes** with rises 12.394 / 14.953 / 13.520 K and 56.156 % removed. 0.47.0's lane read the same to nine digits. So the reactor's steady state has not moved.
- **Is it this batch's?** The test's wait is as it was, and no reactor code changed. In 0.47.0's lane the first table removed 42.2 %, in this lane 49.5 % and in the replay 50.1 %, so what it is made on differs from run to run. Whether the batch makes a close first table more likely was not measured.
- **A fix for the test, not made:** count a cycle only while no table is on its way, so that the 30 cycles are cycles of a table that stands. The reactor's page data does not say so today; the test would read it from `ReactorOperation`.

- `main` stood at `a22429ba6` before and after.
- **The campaign step did not run.** What it loads has not changed since the quick check on `22446a185`. That check ran seeds 1 to 200 of each distribution; 43 of the 66 watch seeds lie above 200 and have not run on this batch's solver. `bash tools/merge-lane/lane.sh head campaign` runs the watch list.

## 6. For the merge

- **Open: the residue reactor's GameTest** fails when the worker is slower than 30 test cycles. The GameTest step is not stamped as passed, so the next lane runs it again.
- **The changelog's entry says 28 of the 29 jobs solved before.** The stored table has all 29 solved before the batch ([MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md), C0). The 28 there is the count of refused steps ("174/28"). The factor 0.60 and the bounds agree with the reviews.
- Left to the merge commit: the version, the changelog's heading, and the date on which the three batches of 2026-12-30 reached `main` in `documentation/INDEX.md`.
