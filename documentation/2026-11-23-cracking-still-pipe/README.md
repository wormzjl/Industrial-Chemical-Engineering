# Cracking pass on a still pipe

Purpose: the column test world held on `round deadline` at its start (0.37.0). Find the cause and fix it.

Lane: solver (`science/fluid/network/CrackingCoil`). Class: defect fix.

Status: Merged into `main` as 0.37.1, 2026-11-24 (final lane on `86ce28b2d`). Fix A (no pass on a still pipe) and the plug's exact slopes are built on `claude/codex-merge-optimization-d7ebaf` (the branch of the Overview GUI performance batch, the owner's dev client's worktree). Fix A run headless (below); neither seen in a client.

## Documents

- [EXACT_SLOPES_PLAN.md](EXACT_SLOPES_PLAN.md): the plan for the plug's exact slopes (owner's choice 2026-11-23), with the counts verified in the scratch harness. Built.
- [CRACKING_STALL_REVIEW.md](CRACKING_STALL_REVIEW.md): the expected behaviour, the counts of the stalled pass, fix A and what is left.

## Code areas

- `science/fluid/network/CrackingCoil.java`: `apply` skips a still pipe; `still(committed)`.
- `science/fluid/network/SolidEventIntegrator.java`: `still(flows)` is visible to its package (no change to what it computes).
- Test: `HotCoilTest.aStillCoilGetsNoPass`.
- Exact slopes: `science/math/StiffMarch.java` (`Sloped`, the Newton's two Jacobians), `science/combustion/Mechanism.java` (`slopes`), `science/solute/LightCrackingPlan.java` (the plug's `Rates`), `science/reaction/CrackingPlug.java` (`field`, `Rates.slopes`, `evaluations`), `SolverDiagnostics.crackingPlugEvaluations`. Tests: `CrackingPlugSlopesTest` (5).
- `documentation/reference/code-guide/solutes-reactions.md`: the hot coil's paragraph.

## History

- 2026-11-23: the owner's dev client held island 1397 on `round deadline` at one committed tick; its worker was in `CrackingCoil.pass`. A sub-thread (Opus high) instrumented a headless 0.37.0 run on `claude/offgas-cooler-hold-9aea4e` (scratch commit `71914f16c`) and counted the pass: a flow of 1.9e-19 kg/s, a residence time of 1.6e22 s, 20 000 steps in 8 to 9 s, five identical repeats. The owner chose fix A. Built in the main thread: no pass on a pipe still by the engine's rest rule. `testClasses` passes; `HotCoilTest` (3, one new), `LightCrackingEngineTest` (6) and `DeterministicMathSourceTest` (2) pass; their printed reference lines equal the last lane's. `affected.mjs select` names 337 `test` classes, 5 hold gates and the regression (the solver's classes share JVMs with these two files): the batch's final lane, not run.

- 2026-11-23: headless server runs of the column test world on the fix (`runReviewWorldServer -PreviewBatch=review-column-test-world`, owner's request). As committed (1600 ticks past the start, to online tick 2528): all 7 review tests pass, no `round deadline` line. Once more with the wait at 6000 ticks (to online tick 6928; a scratch edit, restored): the same, the 6000 ticks in 2 s of wall time, so no pass of seconds ran. The unfixed run of the same plant (the sub-thread's instrumented rig) logged 24 `round deadline` lines, at committed ticks 2009 and 4154, with passes of 8 to 9 s. Both fixed runs keep the start's hold on island 1376 at committed tick 401 (a line search stalled at residual 0.0741, three lines), which clears; it is on 0.36.0 and 0.37.0 alike. The two rigs differ after the start (the sub-thread's adds its stages), and the fixed runs carry no pass counter: that the same pipe was skipped is inferred from the missing holds and the wall time.

- 2026-11-23: B diagnosed in the main thread (owner's request), no code change. A scratch copy of the march (`tmp/cracking-still/CrackingMarchTraceTest.java`) reproduces the stalled pass bit for bit: 8357 of 8370 rejections are the Newton not converging on the propane dehydrogenation's entry, because the Jacobian's difference step (4.9e-7) is 10 000 times the hydrogen there. A step of 1e-11 completes the pass in 4255 steps. Real slow streams (500 to 700 K, 1e3 to 1e9 s) complete as the code is, in 548 to 1940 steps. The fired coil's hold costs 2454 steps at its normal flow and 8479 to 18 049 at a hundredth to a thousandth of it (review, sections B and C).

- 2026-11-23: the exact slopes built (owner: "Build exact slopes", "Start it"). Plan and harness check in the main thread; code and tests by an Opus high subagent from the plan (no Gradle); reviewed, compiled and run in the main thread. `testClasses` passes. `CrackingPlugSlopesTest` (5, new), `LightCrackingTest` (8), `CrackingPlugTest` (6), `HotCoilTest` (3), `LightCrackingEngineTest` (6), `StiffMarchTest` (4) and `DeterministicMathSourceTest` (2) pass. The captured pass: 4255 steps and 77 340 field evaluations, complete; the gas alone: 1807 steps (pinned after the first run; the harness gave 1811); a held coil over 1e4 s: 152 664 evaluations in place of about 1.78 M. Nine printed cracking lines moved in their last digits, within the march's 1e-6 (review, the table).

## Open items

- The exact slopes ran headless once (`runReviewWorldServer -PreviewBatch=review-column-test-world`, to online tick 2528: all 7 review tests pass, no `round deadline` line, the start's hold on island 1376 at tick 401 as before). Not seen in a client.
- C: the fired coil's hold still runs a full march a secant round (8479 steps over 1e4 s), now at 18 field evaluations a step in place of 210; the march takes no checkpoint and a retry repeats it. A warm start of the secant, or a step budget for the hold, is the owner's choice.
- The fired coil's branch in the owner's world was not captured; the fix is not seen in a client.
- Why a 458 K exchanger side was switched hot: read on 2026-11-23, the light gas steps have no temperature floor (`Reactions.gasPassage`; `../2026-11-23-drum-island-hold/DRUM_HOLD_REVIEW.md`, "Cracking at 325 K"). The floor is built there (the cracking record's 613 K).
- The final lane: `affected.mjs select` names 599 of 651 `test` classes, 9 hold gates, 1 equipment gate and the regression (`SolverDiagnostics` changed). It records the moved cracking lines (review).
