# The counted job limit and the step of last resort (2026-12-30)

**Status:** Merged into `main` as 0.47.1 (2026-12-30; owner: "Merge as 0.47.1"). The regression class, the GameTest step and the watch list did not run on the last fix, of cold seed 226 (owner: "Targeted runs only"; [MERGE_PREP_REVIEW.md](MERGE_PREP_REVIEW.md)). Batch branch `claude/unruffled-cartwright-ef11ee`; each package was built on its own thread branch and merged into it.

**Lanes:** runtime (package A, hot file `IslandCoordinator`), fluid laws (package B, hot file `ConservativeTransport`), fluid step (package C, hot file `PassiveStepSolver`), client (package C, one line in its hot file `FluidDeviceScreen`). **Classes:** A DEFECT, B STRUCTURE, C PHYSICS.

A job is cut off by counted work and no longer by the wall clock; and where a step's search fails, the island takes a step on a pressure and flow balance, booked exactly, and no longer holds.

## Documents

- The plan: [WORK_LIMIT_AND_LAST_RESORT_PLAN.md](../2026-12-30-engine-structure-second-look/WORK_LIMIT_AND_LAST_RESORT_PLAN.md), in the review's folder. Its section 2 holds the owner's six decisions; the owner took the recommended form of each on 2026-12-30 ("look ok, start").
- The review it follows: [ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md](../2026-12-30-engine-structure-second-look/ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md).
- Package B: [BOOKING_FROM_START_REVIEW.md](BOOKING_FROM_START_REVIEW.md).
- The trial before package C: [EVERY_STEP_TRIAL_REVIEW.md](EVERY_STEP_TRIAL_REVIEW.md).
- Package C: [MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md).
- Package A: [WORK_LIMIT_REVIEW.md](WORK_LIMIT_REVIEW.md).
- Package D: [REMOVALS_REVIEW.md](REMOVALS_REVIEW.md) (first and second part), [RULES_REVIEW.md](RULES_REVIEW.md) (third part: each remaining answer to a failed pass; fourth part: the four removals).
- The merge preparation: [MERGE_PREP_REVIEW.md](MERGE_PREP_REVIEW.md).

## Packages

| | Package | State |
|---|---|---|
| A | The job limit in counted work | Built, reviewed and merged into the batch branch 2026-12-30 ([WORK_LIMIT_REVIEW.md](WORK_LIMIT_REVIEW.md)): an island job ends after 450 million units of counted work; the wall clock is a stall guard of 300 s in a setting of its own |
| B | The booking from the step's start | Built, reviewed and merged 2026-12-30 ([BOOKING_FROM_START_REVIEW.md](BOOKING_FROM_START_REVIEW.md)) |
| T | Trial: the model on every step, with the vessels' response (probe only; owner, 2026-12-30: "Trial before C") | Done and merged 2026-12-30 ([EVERY_STEP_TRIAL_REVIEW.md](EVERY_STEP_TRIAL_REVIEW.md)) |
| C | The pressure and flow model, and its step where the exact step first fails (owner, 2026-12-30: "First failed step"; plan, section 12) | Built, reviewed and merged into the batch branch 2026-12-30 ([MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md)); gate and picked tests green |
| D | What the model's step lets go, the quick check; then the final lane and the merge preparation | All four parts built, reviewed and merged into the batch branch 2026-12-30 ([REMOVALS_REVIEW.md](REMOVALS_REVIEW.md), [RULES_REVIEW.md](RULES_REVIEW.md)): six rules removed (five of the 14 answers and `LineCapacity`), one crash fixed. The merge is prepared and the final lane has run ([MERGE_PREP_REVIEW.md](MERGE_PREP_REVIEW.md)) |

## History

- 2026-12-30: merged into `main` as 0.47.1 on the owner's word ("Merge as 0.47.1"; a patch, as engine work has been since 0.44). Not pushed.
- 2026-12-30, 23:40: the merge preparation reviewed by the main thread and merged into the batch branch (`20d3b03d3`). The fix of the model step's leftover point read; its replay gate repeats from the stored run (29 of 29, 6,325,487 state calls, every end as before). Owner on the lane's solver steps after that fix: "Targeted runs only". The version and the merge to `main` wait for the owner.
- 2026-12-30, night: the merge prepared (owner: "Prepare the merge"; [MERGE_PREP_REVIEW.md](MERGE_PREP_REVIEW.md)): seven chapters of the code guide, one line in four languages, `tools/network-rows-model/` removed, no tutorial change. The lane: tests and regression green, 211 of 212 GameTests; the residue reactor's test read its first table before the second was solved, and passes in its replay. Then its class's waits were paced to the worker (`fb5ccd72b`, 4 of 4 pass), and the campaign's watch list ran: 62 of 66 clean, cold 226 held again. Five replays of it alone: package C brought the hold back, none of the removed rules did. A model step whose size the interval refused left its point as the start of the next try; fixed in `04209dc56`, and the seed runs clean ([MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md)).
- 2026-12-30, 22:35: the four removals reviewed by the main thread and merged into the batch branch. The gate repeats from the stored run: 29 of 29 cases at 6,325,487 state calls with every end as before, ×0.60 of the solver before this batch. Packages A to D are complete; the final lane and the merge preparation wait for the owner's word.
- 2026-12-30, night: package D, fourth part (owner: "Remove the four"): `shutReversed`, `openStarved`, `flashes` and `LineCapacity` removed (`2d56c81db`, `aafbb296c`, `a8077f16b`, `22446a185`), 232 lines net. The 29 cases end where they did at x0.913 of the state calls; the quick check has no new hold, and one seed of 800 ends with another amount of crystals ([RULES_REVIEW.md](RULES_REVIEW.md), "Built").
- 2026-12-30, night: `SolveWorkOrderTest` (`9cb3f5cd3`) solves four held jobs in both orders and found two kept results that the work limit counted; both are on hold now (`dab6e3f86`; 500 picked classes, 3,451 tests, all pass).
- 2026-12-30, 22:10: the rule trials' review and the work count's order test with its two holds merged into the batch branch; their picked classes passed (no failure in the stored results). The owner ruled "Remove the four"; the removal is under way.
- 2026-12-30, night: package D, third part (owner: "Test all 12"): each remaining answer to a failed pass taken out on the replays, on the lane tests and in the random worlds where it fires ([RULES_REVIEW.md](RULES_REVIEW.md)). `shutReversed`, `flashes`, `openStarved` and `LineCapacity.throttle` are candidates, 229 lines; the others are needed, `openPumping` by one fitting. Nothing removed.
- 2026-12-30, night: `SolveWorkOrderTest` (`9cb3f5cd3`) solves four held jobs in both orders and found two kept results that the work limit counted; both are on hold now (`dab6e3f86`).
- 2026-12-30, 21:40: package A reviewed by the main thread and merged into the batch branch (`933a53d00`). The cases end as before with the counter in (29 of 29, 6,927,874 state calls). One test asked in addition: the count of four small cases is the same whatever ran before. The owner asked that each of the 12 remaining failure answers be tested by removal ("Test all 12"); that study is running.
- 2026-12-30, night: package A built (`adaffb6b6`, `61d9e2c92`). A job ends at 450 million units of counted work (laws of the model, compounds of the equation of state, 40 a tangent phase; within 25 % of the time of each of the 29 cases), the same on every run; the clock is a stall guard of 300 s in its own setting ([WORK_LIMIT_REVIEW.md](WORK_LIMIT_REVIEW.md)).
- 2026-12-30, 19:40: the owner chose package A before the merge and said the first review's session is abandoned. Its replay set (`HeldJobCasesTest`, `SolverJobText`, the cases, `tools/held-job-cases/`) and its documents were taken over onto this branch (`1c7529ab7`); its other code (P5) was not. Package A started in the same thread.
- 2026-12-30, 19:30: the seed 47 fix and the two removals reviewed by the main thread and merged into the batch branch (`2041bd248`). The gate repeats from the stored run: 29 of 29 cases at 6,927,874 state calls, ×0.65 of the solver before this batch; the 19 jobs at ×0.96.
- 2026-12-30, night: package D, second part (owner: "Remove both"): `openFailedRegulators` and `liftForLevel` removed (`2afa4e9c0`, `88b98e01a`). The 29 cases end where they did, at x0.84 of the state calls; 368 picked classes pass; the quick check has no new hold.
- 2026-12-30, night: the crash of bundled seed 47 fixed (`3abf8c625`): a vessel's failed closure is read in the layout it was solved in. The line was on `main` since before this batch; package C's narrower catch showed it. The seed runs clean.
- 2026-12-30, night: package D, first part ([REMOVALS_REVIEW.md](REMOVALS_REVIEW.md)): the 14 answers to a failed pass counted and taken out in scratch classes, and the 200-seed quick check. `openFailedRegulators` and `liftForLevel` can go on the replays (x0.86 of the state calls together); each removal is the owner's to rule on. The quick check found one defect: bundled seed 47 ends in an exception, in a line of `InventoryEquilibrium` that is on `main` and that the model's step reaches.
- 2026-12-30, 18:50: package C reviewed by the main thread and merged into the batch branch (`c32e6d9a0`). Its review asked for two changes, both built: a model step labels a pump as the exact step does, and its try catches only the solver's refusals. The gate's totals repeat from the stored run (29 of 29, 8,204,050 state calls, ×0.77). Package D's first part went to the same thread.
- 2026-12-30: package C built (C0 to C7). The step where the exact one first fails is taken on the pressure and flow model: 29 of 29 cases at x0.77 and 19 of 19 jobs at x0.97 of the state calls. All picked tests pass; a booking that does not settle now refuses the step, and pumps and compressors get the exact step's mode ([MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md)).
- 2026-12-30, 17:15: the owner chose package C's form: the model's step where the exact step first fails. Package C started in the trial's thread (plan, section 12).
- 2026-12-30, 17:10: the trial reviewed by the main thread (its totals repeat from the stored runs with `cases-compare.mjs`) and merged into the batch branch. Package C's form is put to the owner (plan, section 11).
- 2026-12-30, evening: trial T, the model on every step, in the probe only ([EVERY_STEP_TRIAL_REVIEW.md](EVERY_STEP_TRIAL_REVIEW.md)). With the vessels' rows and the fluid at the step's end it solves the 29 cases and the 19 saved jobs within the vessel and flow bounds, at x0.51 and x0.90 of today's state calls; a step that does not close goes to the exact solver. Its reading: package C first as the last resort, with that form in it.
- 2026-12-30, 14:06: package B reviewed and merged into the batch branch. The owner chose the trial before package C. The main thread found the cause of the wrong answer on header-spillback-opens (the model's fittings stored gas; the engine's store nothing) and its cure in the probe; with it the model where a step first fails solves 29 of 29 cases at ×0.92 of today's state calls with no vessel or end flow over the bounds (plan, section 10). The trial went to package B's thread.
- 2026-12-30, later: the first review's session ran the prototype on its 29 cases and sent the results (plan, section 9). The last resort at exhaustion never starts on them; from the third failure it solves all 29 with one wrong transient. Asked of the owner: a trial of the model on every step, with the vessels' response, before package C.
- 2026-12-30: the batch opened; package B's thread started from `ed023f7ed`.
- 2026-12-30: package B built from `ecac5661d` (steps B1 to B6). The booking from a step's start is within 0.047 K and 1.04e-5 in amount of the exact booking on 122 exact steps; the fittings still off in forced runs are the model's (its review, B6). Picked tests green: 346 classes of `test`, 11 of `holdGates`, 2,428 tests.

## Open items

- The regression class, the GameTest step and the campaign's watch list have not run on the fix of cold seed 226 (`04209dc56`; [MERGE_PREP_REVIEW.md](MERGE_PREP_REVIEW.md), section 5). Owner, 2026-12-30: "Targeted runs only": the fix merges on its picked classes, the replay gate and the seed's one replay.
- A rigid cold tank whose last gas pocket closes and opens again: the crystals it ends with depend on the step size (cold seed 48, 53 to 118 kg, before the removals too; [RULES_REVIEW.md](RULES_REVIEW.md), "Built").
- Solids are outside the model's step: 722 of its 725 refusals in the cold worlds of the quick check.
- From package C: the open list of [MODEL_STEP_REVIEW.md](MODEL_STEP_REVIEW.md): the notice's prefix, a vessel that gives more than it keeps in a step.
- The first fill of an empty line is left to the exact step (package C's scope).
- Not traced: the 3 K in makeup-ring-old-gas; which step fills two dead-end fittings.
- From package A: the plant jobs (column, still, desalter and others) still end by the wall clock; the rest of its open list is in its review.
