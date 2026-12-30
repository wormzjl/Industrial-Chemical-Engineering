# The counted job limit and the step of last resort (2026-12-30)

**Status:** In progress since 2026-12-30. Batch branch `claude/unruffled-cartwright-ef11ee`; each package is built on its own thread branch and merged into it.

**Lanes:** runtime (package A, hot file `IslandCoordinator`), fluid laws (package B, hot file `ConservativeTransport`), fluid step (package C, hot file `PassiveStepSolver`). **Classes:** A DEFECT, B STRUCTURE, C PHYSICS.

A job is cut off by counted work and no longer by the wall clock; and where a step's search fails, the island takes a step on a pressure and flow balance, booked exactly, and no longer holds.

## Documents

- The plan: [WORK_LIMIT_AND_LAST_RESORT_PLAN.md](../2026-12-30-engine-structure-second-look/WORK_LIMIT_AND_LAST_RESORT_PLAN.md), in the review's folder. Its section 2 holds the owner's six decisions; the owner took the recommended form of each on 2026-12-30 ("look ok, start").
- The review it follows: [ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md](../2026-12-30-engine-structure-second-look/ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md).
- Package B: [BOOKING_FROM_START_REVIEW.md](BOOKING_FROM_START_REVIEW.md).

## Packages

| | Package | State |
|---|---|---|
| A | The job limit in counted work | Waits: its lane is held by the first review's branch (`claude/gallant-bouman-9fcf9d`, not merged), and its first step needs that branch's replay cases |
| B | The booking from the step's start | Built, reviewed and merged 2026-12-30 ([BOOKING_FROM_START_REVIEW.md](BOOKING_FROM_START_REVIEW.md)) |
| T | Trial: the model on every step, with the vessels' response (probe only; owner, 2026-12-30: "Trial before C") | Started 2026-12-30 in package B's thread |
| C | The pressure and flow model and the last-resort step | Waits for the trial, which decides its form |
| D | Qualification, campaign, removals | Waits for C |

## History

- 2026-12-30, 14:06: package B reviewed and merged into the batch branch. The owner chose the trial before package C. The main thread found the cause of the wrong answer on header-spillback-opens (the model's fittings stored gas; the engine's store nothing) and its cure in the probe; with it the model where a step first fails solves 29 of 29 cases at ×0.92 of today's state calls with no vessel or end flow over the bounds (plan, section 10). The trial went to package B's thread.
- 2026-12-30, later: the first review's session ran the prototype on its 29 cases and sent the results (plan, section 9). The last resort at exhaustion never starts on them; from the third failure it solves all 29 with one wrong transient. Asked of the owner: a trial of the model on every step, with the vessels' response, before package C.
- 2026-12-30: the batch opened; package B's thread started from `ed023f7ed`.
- 2026-12-30: package B built from `ecac5661d` (steps B1 to B6). The booking from a step's start is within 0.047 K and 1.04e-5 in amount of the exact booking on 122 exact steps; the fittings still off in forced runs are the model's (its review, B6). Picked tests green: 346 classes of `test`, 11 of `holdGates`, 2,428 tests.

## Open items

- The trial's result, and with it package C's form and the plan's decision 4.
- bottoms-pump-starts: the one case the model makes dearer where it steps in (×2.26), with one fitting 74 % off in pressure; not traced (the trial's step T5).
- The model on every step is not right yet: a vessel over 1 % in 18 of 29 cases, an end flow over 6 % in 19.
- The base: packages A and C need the first review's branch on `main`, or this batch on top of it.
