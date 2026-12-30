# engine-probe

Replays a saved island job through the build's own solver and measures where its work goes. Made for [the second look at the engine structure](../../documentation/2026-12-30-engine-structure-second-look/ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md); kept because proposals S2 and S3 of that review are judged with it.

Nothing here is compiled by Gradle, and nothing under `src/` is changed.

| File | What it is |
|---|---|
| `Probe.java` | Loads a save's `data` folder, takes the first job of one island as the engine dispatches it, runs it with a sampler on `SolverDiagnostics` and prints its work (`SolveWork`) |
| `build.sh` | Compiles the probe into `tmp/engine-probe/classes/` |
| `run.sh`, `batch.sh` | One job; every job of a list, in parallel |
| `anatomy.mjs`, `compare.mjs` | Tables of a batch's result lines: cost shares per job; passes and calls of several batches side by side |
| `state-diff.mjs` | The end states of two batches run with `-Dstate=true`, job by job: vessels, fittings, flows |
| `answers.cjs`, `answers.sh`, `answers.mjs` | The answers to a failed pass: a scratch copy of `PassiveStepSolver` that prints a line at each and leaves out those of `-Dout=a,b`; the run on the cases and the jobs; the tables. `answers.cjs --into <worktree>` writes the copy over the solver of a scratch worktree, to count the answers in its tests. `answers.cjs` stops where the source no longer has the text it replaces |
| `TimedCase.java`, `work-fit.mjs` | The time of each held-job case beside every counter (`cases.sh time <label> <args file>`, alone on the machine); the fewest counters whose weighted sum predicts the times. It chose what a job's work is counted in |
| `jobs.txt` | The jobs of the review: save folder, island, name. The saves are untracked folders of two worktrees |

## Use

From the repository root, after `testClasses`:

1. Write the test runtime classpath to `tmp/engine-probe/classpath.txt`, one line, `;` between entries.
2. `bash tools/engine-probe/build.sh`
3. `bash tools/engine-probe/run.sh <save folder> <island> <name> -Dprobe=anatomy`
4. `bash tools/engine-probe/batch.sh <label> <parallel> -Dprobe=anatomy`, then `node tools/engine-probe/anatomy.mjs tmp/engine-probe/res/<label>.txt`


| Option | Effect |
|---|---|
| `-Dprobe=anatomy` | State calls by the fate of the pass they were spent in: failed, restarted for a phase, of a refused step, earlier pass of an accepted step, last pass of an accepted step |
| `-Dprobe=copies -Dcopies=K` | K copies of the island in one network, sharing nothing; prints how far the copies' end pressures differ |
| `-Dprobe=steps -Dsizes=4,1,0.25` | One step of each size from the saved state: whether it exists, its cost, how its flows differ from the first size's |
| `-Dcap=N` | Stops the job after N state calls (default 6,000,000) |
| `-Dstate=true` | Prints the end state as `NODE` and `PIPE` lines for `state-diff.mjs`; a `PIPE` line also names its ends, control, heat side and ports |

## The model that was here

Up to commit `598925418` this folder also held the prototype of the pressure and flow model (`Surrogate.java`) and the script that hooked it into scratch copies of the solver (`patch.cjs`). Package C moved its form f into the engine (`PressureFlowModel`, `PassiveStepSolver.modelStep`; [MODEL_STEP_REVIEW.md](../../documentation/2026-12-30-work-limit-and-last-resort/MODEL_STEP_REVIEW.md)). What became of its options:

| Option | In the engine |
|---|---|
| `sur.fallback=fail`, `sur.exact`, `sur.vessels`, `sur.tables`, `sur.strict`, `sur.nofill`, `sur.twice`, `sur.noearly` | The law, with no switch |
| `sur.settle=80`, `sur.fluid=8`, `sur.stands=1e-2`, `sur.mix=5`, `sur.patience=4`, `sur.iterations=60`, `sur.band=1e-3`, `sur.rounds=12` | Named constants of `PressureFlowModel` |
| `sur.fallback=always` | Not built (owner, 2026-12-30). `PassiveStepSolver.modelStep` takes one step so in a test |
| `sur.secant`, `sur.apply`, `sur.flows`, `sur.grow`, `sur.nosuction`, `sur.nofloor`, `sur.nofull`, `sur.nowarm`, `sur.failEvery` | Not carried over |
| `sur.trace`, `sur.report` | The counters `modelSteps`, `modelStepsRefused`, `modelRounds`, `modelIterations` of `SolverDiagnostics` |
| `sur.check`, `sur.rows`, `sur.told`, `sur.refuse` | Checks of the trial and of C0; not carried over |

## Limits

- Counters are the measure; `cases.sh time` is the one timing, for a machine that runs nothing else. Times printed by the probe depend on what else the machine runs.
