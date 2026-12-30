# engine-probe

Replays a saved island job through the build's own solver and measures where its work goes. It also carries a small pressure and flow model of the island (`Surrogate.java`) and compares it with each step the solver accepts. Made for [the second look at the engine structure](../../documentation/2026-12-30-engine-structure-second-look/ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md); kept because proposals S2 and S3 of that review are judged with it.

Nothing here is compiled by Gradle, and nothing under `src/` is changed. The two engine files it changes are scratch copies in `tmp/engine-probe/patch/`.

| File | What it is |
|---|---|
| `Probe.java` | Loads a save's `data` folder, takes the first job of one island as the engine dispatches it, runs it with a sampler on `SolverDiagnostics` |
| `Surrogate.java` | The pressure and flow model: one pressure per fitting, one flow per line, devices as bounds; a projected Newton with monotone sweeps |
| `patch.cjs` | Writes copies of `PassiveStepSolver` and `StartSeeds` into `tmp/engine-probe/patch/`: the model's hooks (before a step's passes, at its accepted pass, at the first pass's start point) and the fallback step in the step's entry and in the pass. The fallback step is booked by the engine's own `ConservativeTransport.bookFromStart` |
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
| `-Dsur.exact=true` | Each line row's slope with its two end pressures is taken by difference. Without it the model's Newton stalls on compressors in a row |
| `-Dsur.settle=N` | The model's step is solved again from its own answer, at most N times, until the fittings' pressures stand: the engine's fitting stores nothing, the model's spring is only the way to the answer. `-Dsur.grow` lengthens the pseudo-time each round (default 1) |
| `-Dsur.vessels=true` | A vessel whose pressure answers what enters it has a row: `rho_v (P - P0) / (K dt)` against its connections' volumes, K from its gas and liquid |
| `-Dsur.secant=N` | After a booking, each vessel's K takes the ratio of the booked pressure change to the model's, and the model is solved again, at most N times. `-Dsur.secantRounds=0`: one booking in each round but the last (with `sur.fluid` too) |
| `-Dsur.fluid=N` | After a booking the model is stated on the fluid the step was booked to end with (densities, viscosities, columns, levels, suction limits, what a full fitting gives) and solved again, at most N times, until flows and vessels stand; 8 is the best form of trial T. A flow under the solve's tolerance, or through a valve the model shuts, counts as none. Takes the place of the secant: a vessel's row stands on its booked pressure and K is only the slope |
| `-Dsur.stands=1e-2` | With `sur.fluid`: the share of the largest flow, and of a vessel's pressure, by which a round may still move the answer |
| `-Dsur.mix=5`, `-Dsur.patience=4` | The past rounds Anderson's step mixes (0: none); the rounds after which a step that comes no closer is given up (0: never) |
| `-Dsur.tables=true` | A fitting that holds a liquid, or a liquid with gas, reads its density at the trial pressure from the engine's table (`BalanceStart.Table`): it flashes in the model's solve |
| `-Dsur.strict=true` | A step whose rounds do not stand, or whose fittings have not settled, is refused and the exact step is taken |
| `-Dsur.nofull`, `-Dsur.nowarm` | With `sur.fluid`: without the full fittings; each booking guided by the step's start and not by the booking before |
| `-Dsur.rows=true` | At each accepted exact step: what is left of the model's rows at the exact end, on the fluid the step starts with and on the one it ends with. It names the law that differs |
| `-Dsur.told=true` | Per step, by how much a vessel's mass changed beyond the flows the step reports (over 0.01 kg): the booking and the model must agree on what moved |
| `-Dsur.refuse=true` | The model's step is worked out and then refused, every time. The ends must be today's: a refused try leaves nothing behind |
| `-Dsur.nofill=true` | package C's first scope: a model pass is refused where an empty line is first reached in it or a dry vessel is in it |
| `-Dsur.twice=true` | the rounds stand where two in a row are under the bound |
| `-Dsur.noearly=true` | no answer on the step's start before the pass has closed its connections; the first is the pass's own |
| `-Dsur.report=true` | Prints the model's counters when the JVM ends (for `cases.sh`) |
| `-Dsur.failEvery=N` | With `fail`: every N-th step is treated as failed |
| `-Dsur.rounds=N` | The most bookings after the first (default 12); they end where a booking agrees with its guide |
| `-Dsur.check=true` | Books each accepted exact step again from its start on its own flows (`bookFromStart`) and prints how far the ends stand from the exact booking: the booking's own error, without the model's. `-Dsur.checkKelvin=K` (0.5): a fitting further off is printed with its connections |
| `-Dstate=true` | Prints the end state as `NODE` and `PIPE` lines for `state-diff.mjs`; a `PIPE` line also names its ends, control, heat side and ports |

## Limits

- The fallback step is an experiment. Its booking is within 0.05 K of the exact one on the exact step's flows (`-Dsur.check`); on the model's flows single fittings end 2 to 75 K from the exact run, and a fitting the model puts on the pressure floor is shown at its old pressure.
- Without `-Dsur.vessels` and `-Dsur.fluid` the model holds vessels and all properties at the step's start. Its flows match the solver's to a few parts in a thousand at steps of 0.25 s and differ by 2 to 10 % at 4 s.
- Its matrix is dense and its sweeps are bracketed scalar solves: its time is no measure of what such a model costs.
- Counters are the measure. Times printed by the probe depend on what else the machine runs.
