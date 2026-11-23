# drum-hold-replay

Purpose: the scratch tooling of batch [`2026-11-23-drum-island-hold`](../../documentation/2026-11-23-drum-island-hold/README.md): the headless replay of a saved world with solver probes, the scripts that read its logs, the scratch rigs that measured the heat controls, and two shelved forms. None of it is compiled or run by a Gradle task. Nothing here was ever in a tracked source path; the scratch classes were written into `src/` for a run and removed after it.

## Entry points

| Path | What |
|---|---|
| [REPLAY.md](REPLAY.md) | The recipe: probes on, the scratch GameTest, the world swapped in, `runReviewWorldServer`, everything restored |
| `replay/ScratchDrumHoldReplay.java.txt` | The scratch GameTest that runs a saved world for a number of seconds (`icheme.scratch.seconds`) |
| `replay/ScratchProbe-1387.java.txt` | The probe sink the probe diffs call (`science/fluid/diagnostics/ScratchProbe.java` for the run) |
| `replay/probes-furnace-p2tree.diff` | Furnace probes, made on the tree of `47720d100` (P2 merged) |
| `replay/probes-furnace-p2time.diff` | The same with the timing of the curve samples |
| `read/furnace-table.js` | `node tools/drum-hold-replay/read/furnace-table.js <log> [fromTick] [toTick]`: the furnace's table per slice |
| `read/outlet-range.js`, `offset-count.js`, `slice-cost.js`, `p2time.js` | Outlet range, slices off the set point, attempts and Newton iterations per slice, curve sample times, each over one or more run logs |
| `rigs/ScratchHeatControlMissTest.java.txt` | Step 0 of `HEAT_CONTROL_PLAN.md`: the air cooler bay and the water pair, what a control misses after a change (package `runtime.fluid`) |
| `rigs/ScratchBypassStep0Test.java.txt` | Section 10's step 0: the paired bypass station's eight cases |
| `rigs/ScratchBypassVerifyTest.java.txt`, `rigs/ScratchPeek.java.txt` | Section 10's verification and stage prints: node temperatures, holdups, the row's Jacobian by hand (`ScratchPeek` in `science.fluid.network`) |
| `rigs/ScratchVesselTeesTest.java.txt` | A line's tees as junctions and as placed one-block tanks, six worlds |
| `shelved/p3-density-form.diff`, `shelved/JunctionBufferDensityTest.java.txt`, [shelved/P3_README.md](shelved/P3_README.md) | P3, a junction's buffer following its density: built, measured, shelved by the owner; on top of `1294a11a0` |
| `shelved/junction-vessel-trial.diff` | The trial of every junction solved as a small rigid vessel (not kept) |

## How to run

- The replay: follow [REPLAY.md](REPLAY.md). It needs a saved world; the batch used a copy of the owner's save, kept git-ignored in `tmp/drum-hold/save-copy` of the batch's worktree and not stored here.
- A rig: copy the file into `src/test/java/` under its package without the `.txt`, run it alone (`./gradlew --max-workers=4 test --tests <class>`), and remove it again. The rigs print; they assert little.
- A probe diff that no longer applies on a changed tree: `git apply --reject`, and report it. Do not rewrite the probes.

## History

- 2026-11-23: the replay, the probes and the readers written in the batch's main thread (55 runs); P3 built and shelved; the junction-as-vessel trial and the tees measurement.
- 2026-11-24: the heat control rigs (the build thread); the folder made at the batch's merge preparation.
