# Merge preparation

Batch `2026-12-30-work-limit-and-last-resort`, thread branch `claude/booking-from-start-27ecae`, from the batch tip `69bd3e09f`. Owner, 2026-12-30: "Prepare the merge". The version, the changelog's heading, the merge and the push are not in it.

## Summary

- **Tutorial:** no change.
- **Code guide:** seven chapters and the code map (`209d04798`).
- **Translation commit:** one line in four languages (`5c12b7525`).
- **Tools:** `network-rows-model` removed as single-use (`c9d45844d`). Nothing of the batch is in `src/main` that only tests reach.
- **Saved and wire formats:** none changed.
- **Final lane:** tests and regression green; **one of 212 GameTests failed**, a race in the test between the server's ticks and a worker (section 5). The test's waits are now paced to the worker, and the four tests of its class pass (`fb5ccd72b`).
- **Campaign, on `75166ac1f`:** `refused=0` in all 66 watch seeds, 62 clean. **Cold 226 holds, which ran clean in 0.47.0's lane;** five replays put it on package C, and a fix there (`04209dc56`) cures it; coking 279 no longer holds.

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
| campaign | run after it, on `75166ac1f`: 62 of 66 clean, one hold more and one fewer than in 0.47.0's lane, see below |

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
- **First form of a fix, `75166ac1f`, taken out again.** A cycle counted only while no table was on its way. R-401 then ran into the wait's limit with 0 cycles seen. Its catalyst ages, and it asks for a table again at each 2 % of a zone's activity. While the test server ticks flat out, that is about as often as the worker delivers one, so a table is always on its way.
- **The fix, `fb5ccd72b` (ruled by the main thread): the waits are paced.** Every wait of the four benches first calls `CrudeUnitPlant.Rig.paced()`, which holds the tick until no solve runs on a worker. The column tests do the same. A table is then in force when the game would have it. The count, its 2 K and the sulfur's bound are those of 0.47.0. Nothing changed in `src/main`.
- **The four batches of the class ran once on `fb5ccd72b`, by name: 4 of 4 pass.** What each reactor was judged on:

| Reactor | Rises, sheet, K | Rises, 0.47.0's lane, K | Rises now, K | Sulfur removed: sheet / 0.47.0 / now, % |
|---|---|---|---|---|
| R-301 | 10.61 / 6.24 | 10.60 / 6.22 | 10.60 / 6.21 | 99.99927 / 99.99925 / 99.99925 |
| R-401 | 12.40 / 14.95 / 13.54 | 12.39 / 14.95 / 13.52 | 12.14 / 14.68 / 13.34 | 56.18 / 56.16 / **55.31** |
| R-501 | 26.14 / 8.56 / 13.99 / 9.26 | 26.07 / 8.55 / 14.02 / 9.29 | 26.06 / 8.55 / 14.03 / 9.29 | 99.869 / 99.867 / 99.866 |
| R-502 | 5.80 / 6.87 / 8.17 / 9.79 | 5.80 / 6.85 / 8.15 / 9.77 | 5.79 / 6.84 / 8.13 / 9.74 | 96.91 / 96.89 / 96.86 |

- **R-401 ends 0.9 points under its sheet**, for the 1 point expected and the 2 points allowed. Paced, it is judged on a later table than in 0.47.0's lane, one asked after the catalyst had aged. The zones' activities at the end were not logged. Over its counted cycles its first zone read 11.71 to 12.34 K, and R-301's 10.60 to 11.33 K, all within the 2 K.
- **Other GameTests that wait on a unit whose table a worker solves:** none has this defect, none was changed.
  - `UnitRun` (hydrogen, sour water and treating units, and the hydroprocessing review worlds): three reports in a row, 600 ticks apart. It has the same form, but each report is judged by the same bounds as the result, so no late table can fail it.
  - `ColumnOperationReviewWorld`: reports in a row on a solved table; a column off its table does not count, and it holds the tick while a solve runs.
  - `ColumnOperationGameTests`, `TutorialUnitGameTests`: one reading, with the tick held while a solve runs.
  - `ReactorGameTests`, `ReactorCatalystGameTests`: they wait for a flow or for wear and judge no value of a table.

`main` stood at `a22429ba6` before and after.

### The campaign

`lane.sh head campaign` on `75166ac1f`, 8 workers, beside no other run. The solver is that of `22446a185`. Compared with 0.47.0's lane (`48b025df3`) by `compare.mjs` and by the reports.

| Line | Clean now | Clean in 0.47.0 | Held now |
|---|---|---|---|
| cold random | 17 of 18 | 18 | **226** |
| bundled random | 14 of 14 | 14 | none |
| coking random | 31 of 34 | 30 | 6, 621, 678 |

- `refused=0` in every seed. No hold is a work-limit or a stall-guard hold.
- **Cold 226, class E5 (the step's line search stalls), tick 2,705, island 41:** "Substep refinement exhausted: Newton line search stalled at residual 0.264; active-set pass=0". It held at the same tick with nearly the same residual (0.264) in every stored lane from 2026-12-10 to 12-24, and ran clean on 2026-12-25 and 2026-12-30. So a cure that came between is lost again in this batch: by package C, see below.
- **What the hold's list of reasons says about the model's step:** it names none, but it counts only the steps on the model that were accepted, and only in the held interval. A step on the model that was solved and then thrown away does not show in it.
- Coking 6 and 621 hold at the ticks they held at before (1,702 and 1,554). Coking 678 holds later, at tick 3,782 for 2,055, on another island. **Coking 279 held in 0.47.0's lane and runs to its end now.**

### Cold seed 226, traced to package C

The seed alone, one replay a commit, five in all, each with the campaign step's harness and options.

| Commit | What it holds | Cold 226 |
|---|---|---|
| `bb0eb3e7e` | package B: the booking from the step's start | **clean**, to tick 15,063 |
| `c32e6d9a0` | package C: the model's step where the exact step fails | **holds** |
| `2041bd248` | package D, first and second part | holds |
| `6f8fa5176` | before the last four removals, with package A | holds |
| `aafbb296c` | `shutReversed` and `openStarved` out, `flashes` still in | holds |

- **Every held replay is the campaign's hold:** tick 2,705, island 41, residual 0.2635969875086625. None of the six removed rules and nothing of package A is the cause. No rule comes back.
- **The network:** a tank just placed, empty, at 1 bar; three carbon dioxide generators of 26 to 52 bar feed it over three fittings, and one generator of liquefied gas directly. **It holds no solids and no filter**, so the model's step is not refused for those.
- **Of 20 trials in the held interval one was solved,** and it was thrown away because the state changed too much in it. The other 19 found no answer, at ever shorter steps.
- **The cause, read and then proved by the fix:** the solved trial was a step on the model, and the shorter exact steps started from its point. `PassiveStepSolver.solve` put the old start back only where the model's step was refused, not where the interval refused its size.
- **Fixed in `04209dc56`** (ruled by the main thread; [MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md), "A model step the interval refuses").
- **Runs on the fix:**

| Run | Outcome |
|---|---|
| The classes picked since `c9d45844d`, tasks `test` and `holdGates` | 2,382 and 113 tests; all pass but one, the new test, which did not state its own premise |
| `ModelStepTest` with that test corrected (`702c6011b`) | 16 of 16 pass |
| Replay gate against `r4` | 29 of 29 cases and 19 of 19 jobs, every end and every case's calls equal; joined-3501-2 and -3 count 2 calls more, as they do from run to run |
| Cold 226, alone, each trial printed | **clean**, to tick 15,063 |

- **Not run on the fix:** the GameTest step, the regression class and the watch list. All three are due again, since the step solver changed. That goes to the owner.

## 6. For the merge

- **The residue reactor's GameTest** is fixed (section 5). In the lane on `c9d45844d` 211 of 212 GameTests passed; the four of this class passed on `fb5ccd72b`. The GameTest step is not stamped as passed, so the next lane runs it again.
- **The changelog's count of the jobs solved before** is corrected on the batch branch (`ae8566048`). Both readings had a basis: the solver before the batch solves 28 of the 29 within the cases' bound of 3 million state calls, and all 29 within 4 million (valves-in-turn takes 3,217,873). The entry now gives the dearest job's cost.
- **Cold seed 226** is cured (section 5). **Open:** the regression class, the GameTest step and the watch list have not run on the fixed step solver.
- Left to the merge commit: the version, the changelog's heading, and the date on which the three batches of 2026-12-30 reached `main` in `documentation/INDEX.md`.
