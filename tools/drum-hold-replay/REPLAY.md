# Replaying a saved world headless (batch 2026-11-23-drum-island-hold)

From the worktree root. One Gradle invocation; no dev client running. `N` is the run's number. The saved world and the
run logs are git-ignored scratch: make `tmp/drum-hold/` (a row in `tmp/INDEX.md`) and put the world's copy in
`tmp/drum-hold/save-copy`.

1. Furnace probes on: `git apply tools/drum-hold-replay/replay/probes-furnace-p2tree.diff`, then copy
   `tools/drum-hold-replay/replay/ScratchProbe-1387.java.txt` to
   `src/main/java/com/wormzjl/icheme/science/fluid/diagnostics/ScratchProbe.java`.
2. The scratch test, 100 s: copy `tools/drum-hold-replay/replay/ScratchDrumHoldReplay.java.txt` to
   `src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/ScratchDrumHoldReplay.java` and change
   `"icheme.scratch.seconds", 45` to `"icheme.scratch.seconds", 100` in the copy.
3. The world: `mv run/review-world/world tmp/drum-hold/review-world-aside && cp -r tmp/drum-hold/save-copy run/review-world/world`
4. Run: `./gradlew --max-workers=4 runReviewWorldServer -PreviewBatch=scratch-drum-hold > tmp/drum-hold/run-N.log 2>&1`
   (in the background; it ends by itself).
5. Restore: `rm -rf run/review-world/world && mv tmp/drum-hold/review-world-aside run/review-world/world`; delete the
   scratch test; `git apply -R` the probe diff; delete `ScratchProbe.java`. `git status` then shows neither.
6. Read: `node tools/drum-hold-replay/read/furnace-table.js tmp/drum-hold/run-N.log [fromTick] [toTick]` for the
   furnace's table; `grep -c "HELD\|round deadline\|line search" tmp/drum-hold/run-N.log` for the holds.

A probe diff that no longer applies on a changed tree: `git apply --reject` and report it; do not rewrite the probes.
The diffs were made on the tree of `47720d100`; the heat control build after it changed `PassiveStepSolver` and
`StepEquations`, so expect rejected hunks there.
