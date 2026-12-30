# engine-probe

Replays a saved island job through the build's own solver and measures where its work goes. It also carries a small pressure and flow model of the island (`Surrogate.java`) and compares it with each step the solver accepts. Made for [the second look at the engine structure](../../documentation/2026-12-30-engine-structure-second-look/ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md); kept because proposals S2 and S3 of that review are judged with it.

Nothing here is compiled by Gradle, and nothing under `src/` is changed. The three engine files it changes are scratch copies in `tmp/engine-probe/patch/`.

| File | What it is |
|---|---|
| `Probe.java` | Loads a save's `data` folder, takes the first job of one island as the engine dispatches it, runs it with a sampler on `SolverDiagnostics` |
| `Surrogate.java` | The pressure and flow model: one pressure per fitting, one flow per line, devices as bounds; a projected Newton with monotone sweeps |
| `patch.cjs` | Writes copies of `PassiveStepSolver`, `StartSeeds` and `ConservativeTransport` into `tmp/engine-probe/patch/`: the model's hooks (before a step's passes, at its accepted pass, at the first pass's start point), the fallback step in the step's entry and in the pass, and in the booking the implicit booking of drawn streams and contact takes (off unless the fallback asks for it) |
| `build.sh` | Compiles the probe alone (`classes/`) and with the model (`classes-sur/`) into `tmp/engine-probe/` |
| `run.sh`, `batch.sh` | One job; every job of a list, in parallel |
| `anatomy.mjs`, `compare.mjs` | Tables of a batch's result lines: cost shares per job; passes and calls of several batches side by side |
| `state-diff.mjs` | The end states of two batches run with `-Dstate=true`, job by job: vessels, fittings, flows |
| `jobs.txt` | The jobs of the review: save folder, island, name. The saves are untracked folders of two worktrees |

## Use

From the repository root, after `testClasses`:

1. Write the test runtime classpath to `tmp/engine-probe/classpath.txt`, one line, `;` between entries.
2. `bash tools/engine-probe/build.sh`
3. `bash tools/engine-probe/run.sh <save folder> <island> <name> -Dprobe=anatomy`
4. `bash tools/engine-probe/batch.sh <label> <parallel> -Dprobe=anatomy`, then `node tools/engine-probe/anatomy.mjs tmp/engine-probe/res/<label>.txt`

`ARGS=java-sur.args` before `run.sh` or `batch.sh` selects the build with the model.

| Option | Effect |
|---|---|
| `-Dprobe=anatomy` | State calls by the fate of the pass they were spent in: failed, restarted for a phase, of a refused step, earlier pass of an accepted step, last pass of an accepted step |
| `-Dprobe=copies -Dcopies=K` | K copies of the island in one network, sharing nothing; prints how far the copies' end pressures differ |
| `-Dprobe=steps -Dsizes=4,1,0.25` | One step of each size from the saved state: whether it exists, its cost, how its flows differ from the first size's |
| `-Dcap=N` | Stops the job after N state calls (default 6,000,000) |
| `-Dsur=true` | Runs the model before each step and compares it with the accepted step (`PROBE SURROGATE` line) |
| `-Dsur.trace=true` | Prints each valve state and each flow that differs |
| `-Dsur.apply=true` | Writes the model's valve states into the pass loop's start; with `-Dsur.flows=true` its flows into the first pass's start point |
| `-Dsur.nosuction=true`, `-Dsur.nofloor=true` | Leaves out the pump's suction floor, the fitting's pressure floor |
| `-Dsur.fallback=fail` | Where the exact step fails, the step is the model's flows, booked by the engine's booking and checked by its conservation audit. `=always`: every step, the exact one where the booking refuses |
| `-Dsur.failEvery=N` | With `fail`: every N-th step is treated as failed |
| `-Dsur.rounds=N` | Bookings before the last, each followed by a new guide for the fittings' enthalpy (default 2) |
| `-Dsur.explicit=true`, `-Dsur.norestate=true` | Leaves the booking's drawn streams as the engine books them; leaves the booked fittings at the guide's temperature and pressure |
| `-Dstate=true` | Prints the end state as `NODE` and `PIPE` lines for `state-diff.mjs` |

## Limits

- The fallback step is an experiment. Single fittings end 6 to 98 K from the exact run, and a fitting the model puts on the pressure floor is shown at its old pressure.
- The model holds vessels and all properties at the step's start. Its flows match the solver's to a few parts in a thousand at steps of 0.25 s and differ by 2 to 10 % at 4 s.
- Its matrix is dense and its sweeps are bracketed scalar solves: its time is no measure of what such a model costs.
- Counters are the measure. Times printed by the probe depend on what else the machine runs.
