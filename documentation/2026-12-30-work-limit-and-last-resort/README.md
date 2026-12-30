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
| B | The booking from the step's start | Built 2026-12-30 on `claude/booking-from-start-27ecae`, to be reviewed and merged |
| C | The pressure and flow model and the last-resort step | Waits for B, and for the replay cases |
| D | Qualification, campaign, removals | Waits for C |

## History

- 2026-12-30: the batch opened; package B's thread started from `ed023f7ed`.
- 2026-12-30: package B built from `ecac5661d` (steps B1 to B6). The booking from a step's start is within 0.047 K and 1.04e-5 in amount of the exact booking on 122 exact steps; the fittings still off in forced runs are the model's (its review, B6). Picked tests green: 346 classes of `test`, 11 of `holdGates`, 2,428 tests.

## Open items

- The base: packages A and C need the first review's branch on `main`, or this batch on top of it.
