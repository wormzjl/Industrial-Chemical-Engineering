# held-job-cases

Cuts one job of the network solver out of a saved world as a text case, and solves cases with any solver classes. The cases are for `HeldJobCasesTest` (`holdGates`; `src/test/resources/fluid/jobs/`), which solves the jobs that held large plants again. Proposal P7 of [ENGINE_STRUCTURE_REVIEW.md](../../documentation/2026-12-30-engine-structure-review/ENGINE_STRUCTURE_REVIEW.md).

A job is one network over one interval: what the solver gets, without the world around it. For a fault in the reload, the coordinator or a unit, use a capture of `HeldIslandCapturesTest` instead ([load-hold](../load-hold/README.md)).

| File | What it is |
|---|---|
| `build.sh` | Compiles the worktree and the tool into `tmp/held-job-cases/`. Run it first, and again after a change. Java 21, as the tests: `JDK21` names another folder than the default |
| `run.sh cut` | One case from a save (`CutJob.java`) |
| `run.sh solve` | Solves cases and prints steps, passes, Newton iterations and state calls (`SolveCase.java`) |
| `classpath.init.gradle` | Gives `build.sh` the test classpath |
| `hard/` | Seven cases too dear for the lane, 0.2 to over 3 million state calls each |

## A new hold becomes a case

1. Copy the save's `data/` folder; a player's hold report, unzipped, has one. The hold's line names the island.
2. `bash tools/held-job-cases/run.sh cut <data> <island> src/test/resources/fluid/jobs/<name>.json "<what it is>"`
3. Read its lines:
   - `CASE ... SAME`: the text gives the job's flows, end states, steps and Newton iterations to the bit. Any other word: do not use it.
   - `REFUSED: no plan for unit ports`: a cut unit is not wired in `CutJob.take`. Its supply would stand still, and the job would be another one. Wire it.
   - `PLAN port ... 0 -> x`: a unit's logs are not saved, so its plan came back as 0 and takes its valve's last set. `-Dports=<port>=<kg/s>` sets another.
   - `REFUSED: no job of island`: `-Dothers=true` runs the other networks too; `-Dticks=1500` looks further ahead.
4. Look at the end with `run.sh solve -Dshow=true <case>` and compare it with the hold's own record. A job that does not show the fault is no case of it: the drives' speeds and a unit's plan are the reload's.
5. Add a test to `HeldJobCasesTest`: the case's path in full (the lane's selection finds it by that), a bound of half as much again as its state calls, and the outcome the fault got wrong. Over some 300,000 state calls, put it in `hard/`.

## A case after a record changed

A case names every field its records had. When a record gains a field, the reader refuses the case until `SolverJobText.ADDED` gives the field's value of before; when it loses one, `REMOVED` names it. The cases themselves are not touched.

## To judge a change of the solver

`FIRST=<classes folder> bash tools/held-job-cases/run.sh solve src/test/resources/fluid/jobs/*.json tools/held-job-cases/hard/*.json` puts other solver classes ahead of the worktree's. Compare solved, steps and state calls with a run without `FIRST`. `-Dstep=1` shows whether an answer depends on the time step.

State calls of one job differ by up to 0.5 % between two solves: they count what a cache did not hold yet. Newton iterations do not.

`valves-in-turn` is open: today's solver needs 3,218,000 state calls for it, over the tool's cap of 3 million.

## A save of an older state format

It loads as a job only on a build of its day. Make a scratch worktree at a commit that was run then, and copy `CutJob.java` and `SolverJobText.java` into its `tmp/`. There, empty `SolverJobText.ADDED`, take out what the build does not have (`w.storages()`, `PortPlan.asked`), and wire `w.units()` by hand where it is missing. Today's reader then says which fields need a value. Done for state format 61 at `516abcb4d` and `82e5e39ee`.

## History

- 2026-12-30: written; 29 cases cut from the joined and unit runs of 2026-12-27 to 30.
