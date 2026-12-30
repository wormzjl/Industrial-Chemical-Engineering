# Engine structure, second look (2026-12-30)

**Status:** Review concluded 2026-12-30; S1 and S2 built in the batch [2026-12-30-work-limit-and-last-resort](../2026-12-30-work-limit-and-last-resort/README.md). Research only; no file under `src/` changed here. Branch `claude/unruffled-cartwright-ef11ee`.

The owner asked for a review of the engine fixes since 0.45.0 and of the open issues, for structural weaknesses, and for fixes that make the code simpler, each claim checked by experiment. This is the second review of that day. It was made independently; the first ([2026-12-30-engine-structure-review](../2026-12-30-engine-structure-review/README.md), on branch `claude/gallant-bouman-9fcf9d`) served as a reference.

## Documents

- [WORK_LIMIT_AND_LAST_RESORT_PLAN.md](WORK_LIMIT_AND_LAST_RESORT_PLAN.md): the build plan for S1 and S2 in four packages, with six owner decisions. Built in that batch.
- [ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md](ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md): the verdict, the five measurements, the pressure and flow model, proposals S1 to S5, and the comparison with the first review.

## History

- 2026-12-30, later (owner: "Plan S1 and S2"): the build plan. It found that state calls alone do not track a job's time (224 thousand to 3.8 million at the 45 s limit), so its first step measures the unit; and that decision D37 removed an earlier approximate fallback, which the plan asks the owner to amend.
- 2026-12-30, later (owner: "ok" to the S2 experiment): the step of last resort built in the probe. The model's flows are booked by the engine's booking and pass its conservation audit; on failure it takes the steps of island 16985, and forced onto every fourth step all 19 jobs run with vessels within 0.7 % of the exact run. The booking had to be made to stand by itself in a scratch copy (drawn streams, contact takes, fitting enthalpy). Review sections 4, 6 and 8 changed. No Gradle run.
- 2026-12-30: the review. Probe and model built in `tools/engine-probe/`; 19 saved jobs replayed with today's classes for the cost shares, the copies, the step sizes, the model's predictions and the hint experiment. No Gradle run, no test run (documents and a tool only). The probe's loader was corrected during the review (boilers, storage tanks and check valves were not wired); every number is from the corrected probe.

## Tool

- [tools/engine-probe/](../../tools/engine-probe/README.md): the probe and the pressure and flow model. Its outputs of this review are in `tmp/engine-probe/res/` and `tmp/engine-probe/out/` (earlier runs in `tmp/engine-review/`) of the worktree `boiler-merge-prep-b4b03b` (not tracked).

## Code areas read

`science/fluid/network/`: `PassiveStepSolver`, `PassiveIntervalSolver`, `BalanceStart`, `StartSeeds`, `MoverSuction`, `DeviceModes`; `runtime/fluid/IslandCoordinator`, `RetainedSolver`.

## Open items

- Owner: choose among S1 to S5. S1 and S2 are recommended now; S2 is a medium change, since the booking must first stand by itself. S5 is the structural reform and waits for S2 and S3 to be measured.
- S2, open: fitting temperatures 6 to 98 K off at single fittings; no failing island with vessels in the set; the exact solver was dear after forced fallback steps on island 4514.
- The model's vessels do not move within its step; three steps did not close; three lines of island 17024 are 20 % off.
- The saves the probe reads are untracked and live in two worktrees; `tools/engine-probe/jobs.txt` lists them.
