# 2026-11-16 final lane cost

Status: Implemented 2026-11-16 (a documentation-only merge into `main` after 0.34.3; owner: "Yes, merge"). Open items below stay open. Branch `claude/final-lane-testing-optimization-7c599e`, started on `claude/fouling-corrosion-system-ba0275` at `0892cbd6e` (owner: "Base yourself on claude/fouling-corrosion-system-ba0275") and rebased onto `main` 0.34.3 (`228443411`) on 2026-11-16 (owner: "rebase and run on main"). Tools, `AGENTS.md` and documents only: a documentation-only merge.

Purpose: the final lane took about 28 minutes with every step due, several times a day. Owner, 2026-11-16: "Perform an aggressive optimization of this testing procedure. Give harder enforcement of test only relevant part policy"; then, in order: "for the 3x1000 tests remove all which have no tendency to fail at all and keep it below 200"; "your target is a test procedure done under 8 min instead of 28min"; "still too long, remove the least useful tests"; "if it exceeds 8min your job is not done"; "you should be able to tell without running the test again"; "no timing in this final lane, timing belongs to benchmark runs"; "For future: if an added test causes timing to increase above 8min, something less important needs to go" (now a rule of `AGENTS.md` and of `left-out.txt`).

Lane: `tools/merge-lane/`, `tools/agent-guard/`, `AGENTS.md`. No source, no test, no format.

## History

- 2026-11-16: study from the two fouling lanes' results, the load map and the archives of 15 final lanes (23 campaigns of each kind, 19 lanes of JUnit results). Findings and numbers: [`FINAL_LANE_COST_REVIEW.md`](FINAL_LANE_COST_REVIEW.md).
- 2026-11-16: built, by the main thread: the campaign's watch seeds (27); stamps for the GameTests and the campaign; filters in a file; `nativeSmoke` in the lane; constants from the class files; test classes sharing JVMs; `printed.mjs`; `compare.mjs` on the watch seeds and the printed lines; the guard's test rules; `left-out.txt`.
- 2026-11-16: five timed rehearsals of the whole lane on the first fouling lane's selection (`LANE_SINCE`), each alone on the machine: 815 s (12 workers, classes cut by method), 783 s (8 workers), 567 s (10 workers, the list at 10 s), 543 s (8 workers, the list at 10 s). 12 and 10 workers and the cut by method were dropped (review, section 3). Runs outside the lane: one compile and one five-filter smoke run of `record.init.gradle`.
- 2026-11-16: the list lowered to 1 s and every class to shared JVMs, by the model of the review (386 s; 421 s with the slowest campaign and GameTest runs seen), with no further rehearsal on the owner's word. The time-based parts (recorded test times, classes cut by method, tasks of their own for long classes) removed, and with them every time the lane printed.
- 2026-11-16: owner, "Archive the full suite and runs only when asked": the full suite (`lane.sh head --all`, `base`) runs only on the owner's word, with no periodic full lane; the left-out tests stay in the sources (owner's choice of three forms). `AGENTS.md`, the lane README, `left-out.txt` and the review, sections 5.1 and 5.5.
- Failing in the rehearsals for reasons outside this batch: `LanguageFilesTest`, until the fouling batch's translation commit (it passes on `main`).
- 2026-11-16: rebased onto `main` 0.34.3; main's lane fixes of the fouling batch (`7cb297a49`) merged into the rewrite (the cargo check, `nativeTestClasses`, `LANE_SINCE=<commit>`). The first lane on `main`, at `0951c5d2e`, by the main thread: 498 test classes, 2,964 tests, chain-100 exact, the campaign on its watch seeds; the GameTests skipped by the rule. 429 s without the GameTests. Two wall-deadline test failures and one new budget hold (cold 6), each clean in its one replay alone. Fixes from it: the selection's git calls (103 s to 23 s, same selection), the junction test off `left-out.txt` (361 methods), `compare.mjs` pairing junction lines by case. Review, section 6.

- 2026-11-16: merged into `main` on the owner's word, as a documentation-only merge (no version, no CHANGELOG entry). The lane output of the first lane on `main` archived in the main checkout, `tools/merge-lane/logs/final-lane-cost-final-lane-logs-2026-11-16.tar.gz`; the batch's scratch folders deleted.

## Documents

- [`FINAL_LANE_COST_REVIEW.md`](FINAL_LANE_COST_REVIEW.md): where the time went, what changed, what was dropped, what it costs.
- [`tools/merge-lane/README.md`](../../tools/merge-lane/README.md): the lane as it is.

## Code areas

`tools/merge-lane/` (`lane.sh`, `affected.mjs`, `record.init.gradle`, `compare.mjs`, `printed.mjs`, `campaign-seeds.txt`, `left-out.txt`, `campaign-inputs.txt`), `tools/agent-guard/` (`guard.js`, `guard.test.js`), `AGENTS.md`, the code guide's `verification.md` and `verification-campaigns.md`.

## Open items

1. The first lane on `main` took 429 s without the GameTests, about 520 s with them: over 8 minutes with every step due. With the selection fix it is about 345 s, and 430 to 445 s with the GameTests, by the same file times; no lane has run with the fix.
2. The shared load map (`tools/merge-lane/logs/` in the main checkout) holds the first lane's load sets, 8 classes to a JVM, at `0951c5d2e`; the campaign is stamped there. The GameTests have no stamp and have not run on the merged 0.34.3 tree.
3. Wall-deadline holds in tests at 8 workers (`BlanketDrainWorldTest`, `HoldClassWorldsTest`): each needs a replay alone in a lane where it appears. Review, section 6, item 2.
4. Owner decisions in the review, section 5: timing in the campaign's budget class; the 200-seed quick check.

## Second cut, 2026-12-27

The pressure swing batch's final lane took about 28 minutes. The owner set the ceiling to 15 minutes and had the cut tests moved to an optional set. Sizes are from stored results; no lane has run with the cuts.

| Step | That lane | Expected |
|---|---|---|
| Selection | 3.5 min | 1 min (measured) |
| Tests | 10.5 min | about 7.5 min |
| Regression and GameTests | 1.5 min | 1.5 min |
| Cold and bundled campaigns | 2.5 min | 2.5 min |
| Coking campaign | 9.5 min | about 1.5 min |

What changed, and what moved, is in the last history line of [`tools/merge-lane/README.md`](../../tools/merge-lane/README.md). Coking seeds 246 and 431 stopped holding between the lanes of 2026-12-24 and 2026-12-25 and have run to their end since, 554 s and 497 s of solver time each.

The first run of optional tests found two that failed. `V3ExactWarmStartSweepTest`'s accepted case (100 mol/s at 600 K, 0.25 MPa, 500 kW) stopped separating: its reflux of about 90 mol/s at 300 K took more heat than the feed and the reboiler bring, and tray 2 ended as one fluid. The case is now 650 K and 0.12 MPa, solved by the calculator itself instead of the test's own copy of its start-up steps, and the test runs in the lane again (478 optional tests). `LayeringTest`'s package rule is fixed on the amine batch (`3e4abf1d4`) and leaves the list when that batch merges.
