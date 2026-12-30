# 2026-12-30 engine structure review

Owner, 2026-12-30: "Review previous fixes and remaining issues, identify structural weakness and suggest fixes that simplifies the code."

- **Closed 2026-12-30** (owner: the session is abandoned). The review stands as research. Its replay set (P7: `HeldJobCasesTest`, `SolverJobText`, the cases, `tools/held-job-cases/`) was taken over by the batch [2026-12-30-work-limit-and-last-resort](../2026-12-30-work-limit-and-last-resort/README.md) and is on its branch. Its other code (P5, the debt of every unit; the save image `schema-37-debts`) is not taken over and exists only on the branch `claude/gallant-bouman-9fcf9d`, last commit `189c7d56e`. The status below is the session's last.
- **Status:** P7, the replay set, is built (`HeldJobCasesTest`, `tools/held-job-cases/`). P1 was checked on it and changed (P1b); why P1b failed on never-filled lines is found, and it is still not ready. P2 is refuted as written. P5's first step is built: every unit owes what a line takes beyond its account (`AccountDebt`). The other proposals wait for the owner. Not merged.
- **Review:** [ENGINE_STRUCTURE_REVIEW.md](ENGINE_STRUCTURE_REVIEW.md): the 64 faults since 0.45.0 by cause, the growth of the pass loop, seven proposals and what each removes, the open items, the saves to keep.
- **Tool:** [`tools/network-rows-model/`](../../tools/network-rows-model/README.md), the isothermal model of proposal P1. The throwaway solver of the check is in this worktree's `tmp/p1-check/` (git-ignored).
- **Tests:** `HeldJobCasesTest` (22 cases, `holdGates`), its reader `SolverJobText`, `src/test/resources/fluid/jobs/`. P5: `UnitDebtTest`, one case in `CoolingTowerRuntimeTest`, the save image `schema-37-debts`.
- **Code areas:** `runtime/fluid` (`AccountDebt`, `UnitCut`, `LoggedUnitCut`, `ColumnOperation`, `WorldTopologyLedger`, `FluidFacts`); read only: `science/fluid/network`.

## Open

- P1b, repaired, fails 2 of 29 cases. long-hydrogen-outage has no known cause; bottoms-pump-outruns and header-in-balance need springs of different stiffness. No branch before one form solves them.
- `valves-in-turn`: today's solver needs 3,218,000 state calls for this job of joined run 5, over the 3 million the cases allow.
- P1b is not taken further: the second look's route (branch `claude/unruffled-cartwright-ef11ee`) is the more promising one. Its packages A and C wait for this branch on `main`.
- Owner decisions: P5's second step (the column's line side onto `LoggedUnitCut`), or the second look's S5.
- A batch still's overdraw is logged and booked nowhere; the still does not use `UnitCut`.
- A boiler's blowdown takes a trace more than its account holds in `ColumnRunTest` (8e-5 mol). Owed and paid now; cause not traced.
- Before a merge: the GameTests and the campaign are due (the engine's runtime code changed); neither was run.
- The saves named in the review's section 6 may go on the owner's word: the cases stand by themselves.

## History

- 2026-12-30: review of `main` at 0.47.0 (`a22429ba6`). No production code changed, no test run.
- 2026-12-30: P1 checked on 37 saved jobs of 20 networks, at the owner's word ("validate your proposal first"). A real fitting volume fails on cost and on its claim of one answer; a fitting with a spring (P1b) solves all, and is dear on two. Review corrected, its list of saves too. *Its counts were wrong, see the next line.*
- 2026-12-30: P7 built: 22 cases in the lane (19 s), 7 dear ones beside the tool. Building it showed that the check of P1 had replayed jobs without the storage tanks' and check valves' plans. Repeated on the 29 cases: P1b solves 26, today's solver 28. The campaign's flow valve option is left off: 200 of 200 seeds were clean with it. No production code changed.
- 2026-12-30: P1b studied ("Study P1b"). Its trial had left out the balanced start, the take of an empty line and the new balance when a device opens; with them it solves 27 of 29 cases, median cost ×1.05. The spring's stiffness decides whether the answers stay today's. P2 refuted as written. Only the throwaway solver in `tmp/p1-check/` changed; no test run.
- 2026-12-30: P5, first step, built ("Build P5"). One debt record for the column and every other unit; nothing is minted for an overdraw. Saved as an appended field of facts schema 37, no new number. 164 test classes picked and green (1,225 tests), 87 of them again after the correction of `asOf`; no reference moved.
- 2026-12-30: the second look's solver run on the 29 cases, and P1b on its copies test ("tell me which route is more promising"). Review, end of section 3. Scratch in `tmp/second-look/`; no production code changed, no Gradle run.
