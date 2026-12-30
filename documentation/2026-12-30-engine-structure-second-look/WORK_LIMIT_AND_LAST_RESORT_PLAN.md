# Build plan: the counted job limit (S1) and the step of last resort (S2)

2026-12-30. Plan only; nothing is built. It follows [ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md](ENGINE_STRUCTURE_SECOND_LOOK_REVIEW.md), section 6. The working prototype of S2 is [tools/engine-probe/](../../tools/engine-probe/README.md): `Surrogate.java` and the three blocks of `patch.cjs`.

Marks: **[M]** measured in the review, **[R]** read in the code at `main` 0.47.0 (`a22429ba6`), **[C]** candidate.

## Summary

Four packages, in this order. Each leaves `main` working.

| | Package | Lane, hot file | Class | Size | Moves results |
|---|---|---|---|---|---|
| A | A job is cut off by counted work; the wall clock stays only as a guard against a stalled worker | runtime: `IslandCoordinator` | DEFECT | about 150 lines | No solver number. Which jobs are cut off changes |
| B | The booking gives the step's end from a guide that is the step's start | fluid laws: `ConservativeTransport` | STRUCTURE | about 250 lines | None: the new path is off until C |
| C | The pressure and flow model, and the step of last resort | fluid step: `PassiveStepSolver`; fluid laws: `PassiveIntervalSolver` | PHYSICS | about 700 lines, 440 of them the model | Only jobs that hold today |
| D | Qualification against exact steps, the campaign, and what the last resort lets go | documents and tools | | | |

**What each cures.** A: the same save holds on one machine and runs on another, and a held job cannot be replayed. B and C: a step whose search fails holds the whole island, though the failure is numerical and not a limit of the model (`rules/physics.md`: a numerical guard is a rejected trial step, never a hold).

**Owner decisions**, each with my recommendation (section 2): the unit and size of the work limit; the stall guard's length; decision D37 amended; where the last resort starts; its first scope; the base branch.

**Not in this plan:** S3 (the model replaces `BalanceStart`), S4 (a line stores its fluid), S5 (the segregated step). C builds what S3 and S5 need; neither is started.

## 1. Base, lanes and threads

- **Base branch.** The replay set (`HeldJobCasesTest`, `tools/held-job-cases/`) is the gate of C and D, and it is on `claude/gallant-bouman-9fcf9d`, not on `main`. That branch also holds the first step of its P5, which writes in the runtime lane (`FluidFacts`, `UnitCut`, `WorldTopologyLedger`). So this batch starts after that branch has merged, or on top of it (decision 6).
- **Lanes** (`COLLABORATION.md`, section 2). A is in the runtime lane and touches its hot file `IslandCoordinator`. B touches the fluid laws lane's hot file `ConservativeTransport`. C touches the fluid step lane's hot file `PassiveStepSolver`. The first review's P1b would write in the fluid step lane too: C and a P1b branch do not run side by side.
- **Batch folder** when the build starts: `documentation/<start date>-work-limit-and-last-resort/`, its README naming lanes and classes. Briefs go to the main checkout, `research/<batch>/BRIEFS.md`.
- **Rules to read first:** `rules/physics.md`, `rules/measurement.md`, `rules/engine-schedule.md` (A changes when a job ends; C changes a status line), `COLLABORATION.md` sections 2 and 7.
- **Threads.** Each package is one sub-thread in its own worktree, since each needs Gradle runs. A: Opus medium (a clear brief, no physics). B and C: Opus high (a solver change in a hot file with an exactness condition). D's lane: Opus medium. The main thread reviews each diff before the next package starts. Reporting cadence as in the owner's instructions.

## 2. Decisions for the owner

1. **The unit of the work limit (A).** State calls alone do not track the time a job takes: at today's 45 s the stored cut-off lines show 224 thousand to 3.8 million state calls and 29 to 565 passes [R: six lines in `run/review-world/logs`, and `TEST_WORLD_HYDROGEN_PLAN.md` line 450]. *Recommended:* step A0 measures which counters predict a job's time, once, and the limit is a fixed weighted sum of them, sized to 45 s on the owner's machine. *Alternative:* two plain limits, 4 million state calls or 600 passes, whichever comes first; simpler, and some island kinds then run three to five times longer than today before they are cut.
2. **The stall guard (A).** The wall deadline stays, to stop a worker that no longer counts. *Recommended:* 300 s by default (config `solver.deadlineMilliseconds`, range raised to 600 s). At 45 s it would still decide on a slow machine.
3. **Decision D37 is amended (C).** D37 (2026-10-17) deleted the approximate fallback because it refused every interval it was tried on. This one was taken on 2 of 2 failed steps and 23 of 23 forced ones, and each passed the booking and the conservation audit [M]. It starts on a failed step, never on a budget.
4. **Where the last resort starts (C).** *Recommended:* only where the step refinement is exhausted, the point that holds today. No job that solves today changes. *Alternative, measured in D:* from the third failed attempt of a step; in the probe, starting at the first failure made island 16985's jobs 61 % and 43 % cheaper, and every step that fails then moves.
5. **First scope (C).** *Recommended:* islands without solids or filters, and steps in which no empty line or dry vessel is first reached. Elsewhere the hold stays as today. The probe did not cover those.
6. **Base branch.** *Recommended:* wait for the first review's branch to merge, then start from `main`.

## 3. Package A: the counted job limit

**Expected.** A job ends when it has done a fixed amount of work. The same save gives the same result, hold or not, on any machine and beside any load.

**Now [R].**
- `ProcessSolveJobs.FluidIslandCommand.solve`: the checkpoint `hard` throws `FluidWallDeadline` once `nanoClock - start >= wallBudgetNanos`; the result is `WALL_DEADLINE` ("HELD: wall deadline"). The field is fed from `IslandCoordinator.Settings.jobLimitNanos` (config `solver.deadlineMilliseconds`, 45 s).
- `IslandCoordinator.completed`: a result that arrives after `jobLimitNanos` is dropped (`lateResult`, "no result within the solve limit"). `closeRound` holds an island whose job is past the limit; `hold` shortens the retry (`passedTicks`, `RetainedSolver.afterCutOff`).
- `SolveTally` already counts the job's passes and state calls on the worker's thread (`FluidThermodynamics.stateCalls()`, always on).
- A counted limit exists elsewhere: `BedSolve.BUDGET`, "counted, the same on every machine (no wall clock)".

**Steps.**

- **A0. Choose the unit (measurement, no production code).** On the 29 replay cases and the 7 dear ones, run alone and timed (the one timed run of this batch): per job the wall time and, from `SolverDiagnostics`, state calls, passes, Newton iterations, residual evaluations, factorizations and factor nonzeros. Fit time as a non-negative weighted sum. Take the fewest counters that predict it within 30 %. *Done:* a table of weights and the spread, in the batch's review; decision 1 confirmed or its alternative taken.
- **A1. The counter.** A per-thread `long` work counter beside `FluidThermodynamics.STATE_CALLS`, incremented where the chosen counters are (each an always-on increment; no clock). New class `science/fluid/diagnostics/SolveWork` with `static long now()` and the weights as named constants with their source.
- **A2. The cut-off.** In `FluidIslandCommand`: a new record component `long workLimit`, the old constructors passing `IslandCoordinator.Settings.DEFAULT_JOB_WORK_LIMIT`. In `solve`: read `SolveWork.now()` at the start; `hard` throws a new `FluidWorkLimit` when the difference reaches `workLimit`; the catch returns `WORK_LIMIT = "HELD: work limit"`. The wall test stays in `hard` as the stall guard.
- **A3. The coordinator.** `Settings` gains `jobWorkLimit`; `pump` passes it into the command where it builds it (line 1057). `budgetHold` is also true for `WORK_LIMIT`, so the cut-off listener, `passedTicks` and `afterCutOff` act as they do today. `completed` and `closeRound` keep `jobLimitNanos` as the stall guard only.
- **A4. Config and text.** `IChemE`: new `solver.workLimit`; the comment and range of `deadlineMilliseconds` per decision 2; `FluidOptions` and `FluidWorldAuthority` (line 184) carry it; `HoldReportCommand` prints it. `SolveTally.line()` gains `work=`. `rules/measurement.md`: the line "Replay a wall-clock budget hold alone before you count it" now names the stall guard.

**Pitfalls.**
- The counter is per thread. A job runs on one worker thread; check that nothing the job counts runs on another.
- The checkpoint is polled per pass, per Newton iteration and in the booking's loops. The overshoot past the limit is one poll's work and is the same on every run.
- A cut-off job's accepted steps (`SolveTally.elapsed`) must come out the same on two runs: that makes `passedTicks` and the retry reproducible.

**Tests.** `FluidIslandCommandTest`: a job with a small work limit returns `WORK_LIMIT`, at the same pass and work count on two runs; a fake clock that jumps past 45 s does not cut a job under its work limit. `IslandCoordinatorTest`: a `WORK_LIMIT` outcome is a budget hold (listener called, retry slice from the tally). `RetainedSolverTest` is unchanged.

**Done.** The picked tests pass; `HeldJobCasesTest` numbers are unchanged; the batch review states which of the stored cut-off jobs are cut under the new limit and at what work.

## 4. Package B: the booking stands by itself

**Expected.** Given the flows of a step and the state it starts from, the booking gives the state it ends in, with every amount booked once at both ends.

**Now [R, M].** `ConservativeTransport.reconstruct` takes a guide state per node, which the Newton gives it as the step's converged end. It reads three things from the guide. With the start state as guide each failed [M, review section 6]:

| What it reads from the guide | Where | With the start as guide |
|---|---|---|
| A drawn stream's fractions | `reconstruct0`, `drawn[edge]` and the block "Nothing is drawn that is not there (B3)" | A light component passing a vessel is overdrawn; the node's fractions sum to 1 − 7e-6 and the check at 1e-8 refuses it, down to steps of 0.06 s |
| A gas-liquid contact's take | the same block, `contacts[n]` | The same |
| A fitting's outgoing enthalpy | the energy loop, `upstream.enthalpy()/upstream.mass()` | A small fitting holds about a kilogram and passes 20 to 200 per step: records end up to 2,500 K from their states |

**Physics.** A phase outlet takes each component in proportion to what its donor holds at the step's end: stream fraction s_c = r_c w_c / Σ r_k w_k, with r_c the guide's stream fraction over its bulk fraction. A fitting's enthalpy at the step's end is h = (m h_old + dt Σ q h_in) / (m + dt q_out), which lies between what it held and what arrives.

**Steps.**

- **B1. Drawn streams and contacts.** A new parameter `boolean fromStart` on `reconstruct` (the existing callers pass false). In the B3 block, with `fromStart`: every component takes the path that today only a component that came out negative takes, inside a sweep over a per-stream divisor until each stream's fractions sum to what it drew (to 1e-14; the probe needed 7 to 31 sweeps; cap 60, then refuse). Keep a copy of the streams' first fractions for the right-hand side. For a contact, keep its first loss for the right-hand side and move the node's end mass and its diagonal by what its take changed. The code is the third block of `tools/engine-probe/patch.cjs`; move it as it stands.
- **B2. The guide at the step's end.** New `static List<State> guideAtEnd(...)` in `ConservativeTransport`, from the probe's `Surrogate.implicitGuide` and `atEnthalpy`: after one booking, one linear solve for the enthalpy shift d of all fittings, (m + out) d_j − Σ moved_ij d_i = record_j − m h_j, heat sides left out of the coupling; then each fitting flashed at its pressure and new enthalpy. Vessels take the booked states. Use `SparseLuSolver`, not the probe's dense solve. Reuse `BalanceStart.mixingBracket` (make it package-private) where the PH flash gives no answer.
- **B3. One entry.** New `static Projection bookFromStart(...)`: booking, `guideAtEnd`, booking, twice (the probe's `-Dsur.rounds=2`), then the fittings shown at their booked enthalpy. C calls only this.
- **B4. The fittings that are left.** At every fourth step forced, single fittings ended 6 to 85 K from the exact run [M]. Find the cause before C, in this order: a fitting with a phase draw out of it (the shift assumes all it gives moves with it); a heat side with a fixed duty (corrected only by the rounds); a fitting whose flash went to halving; a machine's work, which reads its suction. Tool: `state-diff.mjs` and the probe's `-Dsur.debug`. *Bound:* 2 K at every fourth step on the 19 jobs. If the guide cannot reach it, the enthalpy solve moves into the booking's energy loop.

**Pitfalls.**
- With `fromStart` false the arithmetic must not change in order or value. The block's own comment promises it: "every step accepted before is unchanged to the bit". The lane's exact references prove it.
- A component the guide's bulk does not hold has ratio 0 and is not drawn. That is right: it is not there.
- Solid columns, filters and crystal melting are not touched. C keeps the last resort off where they exist (decision 5).

**Tests.** New `StandaloneBookingTest`:
1. A converged step of two vessels with a gas outlet: `bookFromStart` on the start state and the converged flows gives vessel amounts within 1e-6 and fitting temperatures within 0.5 K of the booking on the end state, and passes `checkConservation`.
2. A vessel whose gas outlet draws a light component faster than it arrives: no refusal.
3. The same through a contact vessel.
4. A line of ten fittings with a hot front: every fitting's temperature between its old one and the inlet's.
5. `fromStart` false: the `Projection` of every fixture of `ConservativeTransportTest` equals today's.

**Done.** Those pass; the picked existing tests pass; no production caller passes `fromStart` true.

## 5. Package C: the model and the step of last resort

**Expected.** Where no step can be found by the search, the island still moves: each line carries what its own law gives at the pressures that balance the fittings, each device at its limit or free. The amounts and the heat are booked exactly. The status says that it happened.

**Now [R].** `PassiveIntervalSolver` (line 498 on): a failed step is halved; after 20 failures in a row, or when the step no longer advances time, the fittings settle their crystals once and the loop starts again; a second exhaustion throws "Substep refinement exhausted" and the job holds.

**Steps.**

- **C1. `PressureFlowModel`** (new, `science/fluid/network/`), from `tools/engine-probe/Surrogate.java`: the constructor on `BalanceStart.BalanceNet`, `edge`, `evaluate`, `residual`, `solve`, `flowAt`, `nodeRow`, `sweep`, `balanced`. Its six statements are in the review, section 5. Output: a record of law flows, device heads, fitting pressures, valve states. Drop the probe's static counters; count `lastResortSteps`, `lastResortRefused` and the model's iterations in `SolverDiagnostics`. Replace the dense solve by `SparseLuSolver`. Poll the checkpoint in every loop and count the model's law evaluations into the job's work (A).
- **C2. The last-resort pass** in `PassiveStepSolver.solvePasses`, right after the first pass's `StepEquations` is built, when the field `lastResort` is set. It is the second block of `patch.cjs`: the pass's start point with the model's law flows and heads; `equations.residual` once, so that the readers have their caches; flows and heads read as at a converged point; `PressureFlowModel.balanced`; `ConservativeTransport.bookFromStart`; `takes.merged`; `observations.checkConservation`; the carry, the accepted modes, the end states and the `Result` as the accepted path builds them. No equation gate.
- **C3. When it is refused.** It throws the failure it was called for when: the solve is a rate solve; the graph holds solids or a filter; a dry vessel, a placeholder fitting or an emptying vessel is in the pass; the failure carries a phase hold (`SparseNewton.phaseHold`), which is a limit of the model and stays a hold; the model has no answer; the booking or the audit refuses.
- **C4. The entry** `PassiveStepSolver.solve`: after the exact attempt and its second start have failed, with `lastResort` set, the carry goes back to the entry's and `solvePasses` runs once more in last-resort mode. Any failure there rethrows the first one.
- **C5. The switch** in `PassiveIntervalSolver`, at the exhaustion point, after the crystal settle has had its turn: instead of throwing, set `implicit.lastResort(true)`, go back to the step size the refinement began at, and remember the start time. A second exhaustion at the same start time throws as today. An accepted step clears the switch. The state-change test applies to a last-resort step as to any.
- **C6. What the player sees.** Each last-resort step is counted in `Result.rejectionReasons` under one key. `FluidIslandCommand.solve` says it in the result's detail, so the status line reads it; a new key in `en_us.json`. Check every reader of the detail "FULL" and of `rejectionReasons`: an interval with a last-resort step must not ground a rest or steady-flow certificate.
- **C7. The step after.** On island 4514 the exact steps after forced last-resort steps cost 1.4 and 1.8 million state calls against 44 and 65 thousand [M]. Compare two forms on the cases: the next step starts from the last-resort step's carry, or from no carry (the balanced start). Take the cheaper.

**Pitfalls.**
- A fitting the model puts on the pressure floor cannot be stated by the engine; it keeps its old pressure. Count such steps.
- The model holds vessels and properties at the step's start. Its flows are within 0.1 to 0.3 % of the exact step's at 0.25 s and 2 to 10 % at 4 s [M]. At exhaustion the step is short, which is where it is best.
- Three steps of 116 did not close in the probe (islands 16860, 16882, 16883). Trace them with `-Dsur.trace` and make each a case of `PressureFlowModelTest`.
- Lost updates: `solvePasses` writes fields as it goes (`carry`, `lastSolve`, `acceptedPipes`). The last-resort pass sets each as the accepted path does, and `lastSolve` to null.

**Tests.**
- `PressureFlowModelTest`: a one-way line never flows back; a flow valve never passes more than its set; a pressure valve is shut below its set and open above its band; a pump whose suction is at its floor passes what arrives; two different starts give the same answer to 1e-6.
- `LastResortStepTest`, on text cases cut with the replay set's `CutJob`: island 16985 (from `tmp/c6a/hold8/joined-5801`) solves its interval where a 4 s step has no exact answer, passes the audit, and ends with the exact run's flows to 1e-3; an island with a phase hold still holds; an island with solids fails as today.
- `HeldJobCasesTest`: every case that solves today gives the same numbers.

**Done.** Those pass; the lane's exact references are unchanged (the last resort does not start where no job fails); on the cases today's solver fails, each is solved or fails with today's message.

## 6. Package D: qualification, campaign, removals

- **Against exact steps.** The design of 2026-09-15 asked that a fallback's error be qualified against full solves. A test-only switch forces every N-th step onto the last resort; `tools/engine-probe/state-diff.mjs` compares the ends. *Bounds, from the probe at N = 4 [M]:* vessels within 1 % in pressure and amount, flows within 6 %, fittings within 2 K after B4. On the 29 cases and the probe's 19 jobs.
- **Forms.** At most three on the 200-seed quick check: exhaustion only; from the third failure; and the form of C7. One campaign for the form chosen (`lane.sh head campaign`).
- **The probe.** Its three scratch blocks leave `patch.cjs` once B and C are in; the tool keeps the cost shares, the copies, the step sizes and `state-diff.mjs`.
- **What the last resort may let go**, each judged on the cases and each put to the owner first: `DeviceModes.openFailedRegulators` (the pass loop's own last resort: every regulating flow valve opened at once); the second start of `PassiveStepSolver.solve` (`SHUT_AGAIN`, `shutFailed`). The crystal settle stays: it is an owner rule of 2026-11-30.

## 7. Ruled out

- A predictor in front of the pass loop: measured, it does not pay (review, section 5).
- A looser check in the booking: the continuity check stays at 1e-8. The predictor bookings of the first probe version loosened it and still did not converge.
- Shorter steps as the cure for the booking's refusals: they persisted down to 0.06 s.
- The last resort at the work limit: a job cut off for its work keeps today's retry. It is a later option.
- The last resort on every step: steady islands took 62 to 192 steps for 3, and four islands ended 82 to 100 % off in flows [M]. That is S5's work, with the vessels in the model and properties moved within the step.

## 8. Test runs

Every thread runs only what the selection picks (`AGENTS.md`, "Gradle, measurement and verification"):

1. `testClasses`.
2. `node tools/merge-lane/affected.mjs select --since <the package's start commit, later its last passing commit>`; read its `CAUSE` and `NOTE` lines.
3. Its `PICK` lines, with `PICK ` stripped, into a file under the worktree's `tmp/`.
4. The tasks those lines name, with `--init-script tools/merge-lane/record.init.gradle -PlaneTests=<file>` and at most 4 workers.
5. No `PICK` line: no run. A `FULL` line: no run; report it.

`LanguageFilesTest` and `UnitTextTest` wait for the translation commit. A0's timed run is alone on the machine. The final lane runs once, after D.

## 9. The 29 replay cases (added 2026-12-30, after the build started)

The first review's session ran this plan's prototype (`patch.cjs` and `Surrogate.java` at `ed023f7ed`) on its 29 held-job cases and sent the results. They are its measurements, written in its review (`documentation/2026-12-30-engine-structure-review/ENGINE_STRUCTURE_REVIEW.md`, "P1b against the second look's model", branch `claude/gallant-bouman-9fcf9d`, commit `189c7d56e`). I read that section; I did not run the cases. State calls are against today's solver where both solve.

| On the 29 cases | Solved | State calls |
|---|---|---|
| Today | 28; valves-in-turn needs 3,218,000 calls, over the 3 million cap | 1 |
| The model where a step first fails | 29 | ×1.08 |
| The same, from the third failure in a row | 29 | ×1.00; taken in 3 cases |
| The same, at exhaustion only (decision 4 as taken) | as today: it never starts | ×1.00 |
| The model forced on every 4th step | 27 | ×0.95 |
| The model on every step | 29 | ×0.44; valves-in-turn 11,000 calls |

What it changes in this plan:

1. **Decision 4 gives nothing on these cases.** No case reaches exhaustion: the one case today's solver does not finish is cut off for its work, not for a step without an answer. So package C, as decided, is a safety net for plants not met yet, and its gain cannot be shown on the known cases. Started from the third failure it solves the 29th case and costs nothing over all.
2. **One wrong answer where it steps in.** header-spillback-opens: today the header reaches 160 bar and the spillback passes 0.27 kg/s; with the model the header stays at 156 bar, the spillback stays shut and the supply gives 0.17 kg/s. Candidate cause, not traced: what the model's fittings take in as their pressure rises, which `balanced` then moves onto other lines. Whatever form C takes, this case becomes one of `LastResortStepTest`, with the header's pressure and the spillback's flow as its numbers.
3. **Section 6's bounds do not carry over.** At every 4th step five cases pass 1 % in a vessel's pressure (1.2 to 2.7 %, and 49 % in one vessel of 8 kg), flows pass 6 % in five, starved-quench runs over the cap and hydrogen-network-late fails in the tag transport. The bounds were read on 19 jobs; they must be met on the 29 cases too, or be stated per case.
4. **For C3.** With the model on every step the booking refused twice with "Candidate overdraws a reservoir" (a step too long: refused and halved, as intended) and twice with an `IllegalArgumentException`, "Invalid empty/overflowed inventory" (wash-header-without-water). C treats that exception from the booking as a refusal too.
5. **Scaling is not this plan's cure.** Two copies of island 4514 cost the same with the last resort as without. The first review's P1b, with each device as one equation inside the step, takes 66,041, 146,902 and 355,128 calls for 1, 2 and 4 copies with no failed pass, against 1,655,822 for 4 today. That is evidence for S5, where the model's devices are stated the same way and the search is gone.
6. **A trial before package C** (the other session's suggestion; I agree). After package B, in the probe only: the vessels' pressure response in the model, every step on the model, on the 29 cases and the 19 jobs. It needs B's `bookFromStart` and no change under `src/`. Its numbers decide C's form: a last resort, or the first stage of S5. This reorders the plan and is the owner's call.

## 10. The trial before package C (owner, 2026-12-30: "Trial before C")

Order now: package B (done, merged), the trial, then package C in the form the trial's numbers give. Package A still waits for the base branch. The trial is in the probe only; its brief is "Trial T" in the batch's briefs, and its result will be `EVERY_STEP_TRIAL_REVIEW.md` in the batch folder.

First results, measured by the main thread on the 29 cases before the trial's thread started (`tools/engine-probe/cases.sh`, `cases-compare.mjs`; state calls against today's solver):

- **The wrong answer of header-spillback-opens is the model's own spring** [M]. The engine's fitting stores nothing: it passes exactly what it receives (decision D46), and its pressure is algebraic. The model's fitting took gas in as its pressure rose, so a pressure the engine moves in one step (the suction from 8.2 to 22.0 bar) took the model some 100 s of steps. Without the spring the model's solve does not close (residual 0.05 to 0.17 kg/s at 15 fittings).
- **The cure** (probe, `593dc05b6`): the step is solved again from its own answer until the fittings' pressures stand (`-Dsur.settle`), so the spring is only a pseudo-time on the way; and the Newton takes each row's slope with both end pressures (`-Dsur.exact`), which a compressor's rise needs.
- **The model where a step first fails, with the cure:** 29 of 29 solved, ×0.92, no vessel over 1 %, no end flow over 6 %. header-spillback-opens ends at 160.001 bar and 0.26576 kg/s (today 160.001 and 0.26574) in 11,584 calls for 48,071. It steps in on 5 cases; one is dearer (bottoms-pump-starts, ×2.26, not traced).
- **The model on every step, with the cure and package B's booking:** 29 of 29 solved at ×0.21; header-spillback-opens takes 609 calls and ends right. Over the cases it is not right yet: a vessel over 1 % in 18 cases, an end flow over 6 % in 19, a fitting over 2 K in 25, and six cases take 30 to 150 steps for 3 or 4.
- **Why the many steps** [M, makeup-ring-old-gas: 154 steps, 4 refused for state change]. The model holds each vessel at the pressure the step starts with; the engine's step is implicit. A small vessel on a wide line swings every step, and the step control, which reads the vessels, never lets the step grow. This is what the vessels' response in the model is for.

Section 2's decision 4 (the last resort only at exhaustion) and section 6's bounds are open again until the trial reports.

## 11. The trial's result, and package C's form (2026-12-30)

The trial is in `documentation/2026-12-30-work-limit-and-last-resort/EVERY_STEP_TRIAL_REVIEW.md`. Its totals repeat from its stored runs with `cases-compare.mjs` (checked by the main thread). State calls are against today's solver; the bounds are a vessel's pressure or amount over 1 %, an end flow over 6 % of the case's largest.

| Form | 29 cases | Dearer than today | 19 saved jobs | Dearer | Over the bounds |
|---|---|---|---|---|---|
| The model's step only at exhaustion (decision 4 as taken) | ×1.00, it never starts | 0 | ×1.00 | 0 | none |
| The model's step where the exact step first fails | ×0.75 | 1 (by 6 %) | ×0.92 | 0 | none; a fitting over 2 K in 2 cases and 2 jobs |
| The model on every step, the exact solver where it does not close | ×0.51 | 9 (up to ×3.65) | ×0.90 | 9 | none; a fitting over 2 K in 7 cases and 5 jobs |

What the trial found:

- **The model's laws are the engine's.** Put at the exact step's end and read on the fluid the step ends with, its rows close to about 1e-8 Pa. What was off before was the fluid they were read on: the lines' fluid at the step's end, a fitting that flashes with its pressure, a full fitting that gives its stock, a pump's suction limit with its NPSH.
- **Where every step closes, the cost is ×0.06** (13 of the 29 cases). Where none closes it is ×1.09 (6 cases): the step pays for its rounds and then for the exact step. Of the model's 176 steps on the cases 103 stood.
- **A model step is as exact as its rounds.** They are taken when a round moves the flows by under 1 % of the case's largest. The exact step closes to 1e-8.

Options for package C:

1. **The model's step where the exact step first fails** (recommended). The gain measured is here, nothing known becomes dearer by more than 6 %, and it is the code a later first stage would use. Results move in every job in which a step fails today: such a step is no longer halved and solved exactly, it is taken on the model within the rounds' bound. Lane tests in which a step fails get new references, each stated with its old and new value. Package C first counts them.
2. **Only at exhaustion**, as decided before the trial. Nothing moves and nothing known gains: a safety net for plants not met yet.
3. **Not now.** The booking (package B) and the probe stay; the next work is the model's closure (the six cases where no step stands, the test that the rounds stand), toward the model on every step.

The model on every step is not proposed: half of the saved jobs cost more with it, and the test that its rounds stand took a wrong answer once (flows 6.3 % off, with 20 rounds).

Whatever the form, package C takes over from the trial: the vessels' rows and the lines' fluid at the step's end, at most 8 rounds, a step refused where they do not stand; the test that a full fitting passes on what the flows were solved with; a refused try gives back the step solver's one-shot marks (`keepOpen`, `fillsFirst`); a flow under the solve's tolerance is no flow. Its size grows from about 700 to about 1,200 lines, the model being about 750 of them. Its replay cases run through `tools/engine-probe/cases.sh` until the first review's branch is on `main`; no file of that branch is touched, so package C can start before it.

## 12. Package C as decided (owner, 2026-12-30: "First failed step")

The model's step is taken where a step's exact solve first fails. This replaces decision 4 of section 2 and changes section 5:

- **The entry is `PassiveStepSolver.solve` alone.** Today's body becomes `solveExact`; on a failure that carries no phase hold the model's step is tried; where it does not stand the first failure is thrown and the step is halved as today. Section 5's C5, the switch at exhaustion in `PassiveIntervalSolver`, is not built. The crystal settle at exhaustion stays as it is.
- **The model is the trial's form f:** the rows with their full slopes, the relaxation of the fittings' spring, a row for each vessel that answers, the lines' fluid at the step's end for at most 8 rounds, a step refused where the rounds do not stand.
- **The first scope stands** (decision 5): no model step on an island with solids or a filter, nor on a step in which an empty line or a dry vessel is first reached. The trial's ×0.75 and ×0.92 were measured without that rule; package C's first step measures them with it, in the probe, and those are its expected numbers. The gain on bottoms-pump-starts is given up with it, and so are the four fills that today's solver does not make.
- **The trial's four fixes are part of the law** (section 11).
- **The test that the rounds stand** is tried with two rounds in a row under the bound, and taken if it costs under 5 % in state calls.
- **What moves.** Every lane test in which an exact step fails today may get a new reference. Each is listed with its old and new value and its bound; a move over a bound, a changed behaviour (a hold, a mode, a step count, a certificate) or more than 20 moved references stop the package for a ruling.
- **The replay gate** is the probe's `cases.sh` and `batch.sh` on the production build against the stored runs of today's solver, until the first review's branch is on `main`.
- **Size:** about 1,200 lines. With package B's 250 the batch is near its 1,500 lines; package A (150 lines, another lane) may become a batch of its own.

The brief is "Package C" in the batch's briefs; the review will be `MODEL_STEP_REVIEW.md` in the batch folder.

## 13. Package C built, and what is left (2026-12-30)

Package C is merged into the batch branch (`c32e6d9a0`); its review is `MODEL_STEP_REVIEW.md` in the batch folder. On the production build, against the stored runs of today's solver:

| | Solved | Steps taken / refused (before) | State calls |
|---|---|---|---|
| 29 cases | 29 | 165 / 19 (174 / 28) | ×0.77 |
| 19 saved jobs | 19 | 115 / 10 (116 / 11) | ×0.97 |

- With the first scope the model steps in on 3 of the 29 cases; 26 end as before to the last printed digit. valves-in-turn gives 2.36 of the 2.38 million state calls saved.
- No vessel or flow is over its bound; one fitting is 2.6 K off (bottoms-pump-outruns, not traced).
- All picked lane tests pass; no numeric reference moved. An exact step fails in 31 of 506 picked classes, and a model step stands in 15 of them. Two tests of behaviour are restated (`BoundPumpTest`: 40 slices of 4 s for 8 of 20 s; `NetworkRegimeTest`: a second forced failure), and one found a defect of the step, now refused (a booking that does not settle).
- Under `src/` the batch is 1,402 lines added in 17 files, tests included.

Left in this batch:

1. **Package D, first part** (started): each of the pass loop's answers to a failed pass counted on the cases and jobs, and taken out in scratch classes, to see which the model's step makes unnecessary; the 200-seed quick check of the batch's tip. Every removal is put to the owner first.
2. **The final lane and the merge preparation** (changelog, version, the translation of one new key, the code guide's chapter on the step solver, tooling cleanup), on the owner's word.
3. **Package A** (the counted job limit) still waits for the first review's branch on `main`. It is in another lane and can be a batch of its own.

Open for the owner from package C's review: the notice's prefix "outside data range:"; a vessel that gives more than it keeps in a step has its model step refused (the vessels' heat solved with the fittings' would probably cure it); after a model step an air cooler's share, a bypass valve's target and the asked ports keep their last reading for that step.

## 14. Package D, first part: the removal candidates and the quick check (2026-12-30)

The review is `REMOVALS_REVIEW.md` in the batch folder (merged, `5cd512159`). Measured on the 29 cases and the 19 jobs against the production build with package C in it:

| Answer to a failed pass | Fires on the replays | Taken out | For the owner |
|---|---|---|---|
| `openFailedRegulators` | 8 times in 6 | All solve, nothing new over a bound, state calls ×0.865; about 32 lines | Candidate; recommended |
| `liftForLevel` | 2 times in 1 | Its case solves at ×0.87; about 23 lines | Candidate; recommended, on thin evidence |
| The second start of `solveExact` | 4 made, 2 solved | One fitting 19.8 K off | Stays |
| `runsDry` | once | header-in-balance no longer solves | Stays |
| `startedPumps`, `flashes`, `openStarved`, `drainedSeeds`, `bubbleFlashes` | never | No digit changes; about 230 lines | No evidence either way: the replays hold none of their plants |

- A removal is built only on the owner's ruling. It is then verified by the lane's picked tests and by the 200-seed quick check as one form; a test of behaviour that fails stops it for a ruling.
- **The quick check** of the batch's tip, 200 seeds of each of four distributions, `refused=0` throughout: one new failure, bundled seed 47, a crash in `InventoryEquilibrium` (a failed closure's variables decoded in the wrong layout). The line was on `main` before this batch; the model's booking reaches it, and package C's narrower catch showed it. Its fix, one line with a test, is being built. Coking seed 6 holds as in the stored lane. Nothing else changed.
- In the cold random worlds the model's step is tried 726 times and stands once. The likely reason is the crystals those worlds hold (a network with solids is refused at once); not counted.

**Ruled** (owner, 2026-12-30: "Remove both"): `openFailedRegulators` and `liftForLevel` are removed, in package D's second part, after the fix of seed 47; verified by the picked tests, the replay gate and the quick check on the new tip. The five answers that never fired stay as they are.

## 15. Where the batch stands (2026-12-30, 19:30)

Packages B, C and D are built and merged into the batch branch (`2041bd248`). Against the solver before the batch (0.47.0), on the production build:

| | Solved | State calls |
|---|---|---|
| 29 cases | 29 (28 before, within 3 million calls) | 6,927,874 for 10,587,949 (×0.65) |
| 19 saved jobs | 19 | 1,096,458 for 1,138,795 (×0.96) |

- No vessel or flow over its bound; one fitting 2.6 K off. The last selection picked 368 classes and 2,495 tests, all passing; no numeric reference moved in the whole batch.
- The 200-seed quick check on the final code: 800 worlds, `refused=0`, one hold (coking seed 6, as in the stored lane).
- Under `src/main`: 979 lines added and 114 removed in 14 files; under `src/test`: 449 added and 22 removed.

Left: the final lane and the merge preparation, on the owner's word; package A, which waits for the first review's branch on `main`.

Not in this batch, each for the owner to rule on when wanted: solids in the model's step (722 of its 725 refusals in the cold worlds are networks with solids); the vessels' heat solved with the fittings' (a vessel that gives more than it keeps); the first fill of an empty line on the model; the five answers that never fired on the replays (about 230 lines); the notice's prefix; the model on every step.

## 16. Package A before the merge (owner, 2026-12-30: "Package A first"; "other session is abandoned")

- The first review's branch will not reach `main`. Section 1's base question and decision 6 fall away: package A is built on this batch branch, and the runtime lane is free.
- Its replay set was taken over onto this branch (`1c7529ab7`): `HeldJobCasesTest` in `holdGates`, its reader `SolverJobText`, the 22 lane cases, `tools/held-job-cases/` with the seven dear cases. Its review and its model tool came with it as concluded research. Its other code (P5: every unit owes what a line takes beyond its account) is not taken over.
- Package A follows section 3, with these changes: its measurement (A0) runs on the cases now on this branch; the model's step counts into the work; a result that arrives after 45 s but inside the stall guard is committed; the stored cut-off jobs are listed with what the new limit does to each.
- The merge preparation follows package A.

## 17. Package A built (2026-12-30, 21:40)

Merged into the batch branch (`933a53d00`); its review is `WORK_LIMIT_REVIEW.md` in the batch folder.

- **The unit.** No sum of up to three of the existing counters predicted a case's time within 30 % (state calls alone miss by up to 90 %). With two new counts it is within 25 %: work = the laws the pressure and flow model evaluates + the compounds of each equation-of-state evaluation + 40 for each phase a Jacobian takes from a tangent. One unit is 98 ns on the owner's machine; the limit is 450 million units, about 45 s.
- **The same on every run.** Work whose result is kept for a later use (four places) is not counted, since whether a job finds the result depends on what ran before. With that the three counts are equal in two runs of all 29 cases in opposite order.
- **The stall guard** is a setting of its own, `solver.stallMilliseconds` (300 s, up to 600 s): `solver.deadlineMilliseconds` also ends the shared solve service's plant jobs, and a written config value would not take a new default (ruled by the main thread).
- **Nothing moved:** the 29 cases end as before; 714 picked classes pass, `HeldJobCasesTest` among them on its first run on this branch.
- **The stored cut-offs:** of 135, at least 49 were cut below the new limit and would have run on. On today's solver no replay reaches the limit; the largest does a third of it.

Open from it: the column, still, desalter, purifier, storage and pollution jobs are still ended by the wall clock at 45 s; a computer more than about six times slower reaches the guard before the limit; a new kept result in the solver needs a hold around it (a test for that is asked).

**The 12 remaining failure answers** (owner, 2026-12-30: "Test all 12"): each is being tested by removal, on the replays and on the lane tests in which it fires, in scratch; the verdicts will be `RULES_REVIEW.md` in the batch folder. Nothing is removed without a ruling.

## 18. The 12 remaining answers, tested and ruled on (2026-12-30, 22:00)

The trials are `RULES_REVIEW.md` in the batch folder (on the thread's branch at `6f8fa5176` until package A's last fix has run its tests). Each answer was counted in the lane's tests (one instrumented run), in 800 random worlds and on the replays, then taken out where it fires.

| Verdict | Answers |
|---|---|
| Needed: a case, a plant's test or a random world breaks without it | `foldedIterate`, `stalled`, `cavitates`, `openForLevel`, `runsDry`, `bubbleFlashes`; `startedPumps` and `drainedSeeds` on one single-step test each; `refuted` (not among the 12) |
| Stays: everything passes without it, but one fitting ends 17.8 K off | `openPumping` |
| Removed on the owner's ruling ("Remove the four") | `shutReversed`, `flashes`, `openStarved`, and `LineCapacity.throttle` (not among the 12): 229 lines; the 29 cases end in the same states at ×0.913 of the state calls |

Of the 14 answers the batch began with, nine are then left (five removed: two in the second part, three here). The removal is package D's fourth part: one commit each, the picked tests, the replay gate, the 200-seed quick check. Known to move: one cold random seed freezes 117.8 kg of crystals for 108.9 without `flashes`.

## 19. The batch complete on its branch (2026-12-30, 22:35)

Packages A, B, C and D are built, reviewed and merged into the batch branch (`f7f435e6c`). Against the solver before the batch (0.47.0), on the production build:

| | Solved | State calls |
|---|---|---|
| 29 cases | 29 (28 before, within 3 million calls) | 6,325,487 for 10,587,949 (×0.60) |
| 19 saved jobs | 19 | 1,096,456 for 1,138,795 (×0.96) |

- **What changed in the engine:** a step whose exact solve fails is taken on the pressure and flow model and booked exactly from its start; an island job ends after a fixed amount of counted work; six rules are gone (five of the pass loop's 14 answers to a failed pass, and `LineCapacity`); one crash of a vessel's closure is fixed.
- **Checks on the final code:** the last selection picked 558 classes and 3,828 tests, all passing; no numeric reference moved in the whole batch; the 200-seed quick check has one hold, the stored one (coking 6); every replay case ends as it did before the removals.
- **Under `src/main`:** 1,157 lines added and 411 removed in 27 files.
- **Not run yet, the final lane's:** the regression class (`fluidSolverRegression`) and the GameTests.

Left: the final lane and the merge preparation (changelog, version, the translation of one key, the code guide's remaining pages, tooling cleanup), on the owner's word.

Open, each for the owner when wanted: solids in the model's step; a vessel that gives more than it keeps in a step; the first fill of an empty line on the model; the plant jobs still ended by the wall clock; `startedPumps` and `drainedSeeds`, needed on one single-step test each; a rigid cold tank whose crystals depend on the step size (cold seed 48, before this batch too); the notice's prefix; the model on every step.

## 20. The merge prepared (2026-12-30, 23:40)

Owner: "Prepare the merge". The batch branch (`20d3b03d3`) holds the changelog's entry, the code guide, the translation commit, the tooling cleanup and [MERGE_PREP_REVIEW.md](../2026-12-30-work-limit-and-last-resort/MERGE_PREP_REVIEW.md). The tutorial and the saved formats did not change.

**The final lane** ran on the code before two fixes it led to:

| Step | Result | What followed |
|---|---|---|
| Picked classes | pass | |
| Regression class | exact | |
| GameTests | 211 of 212 | The residue reactor's test judged the reactor on its first table: the test server outran the worker. Every wait of the class is now paced to the worker; its four tests pass |
| Watch list | 62 of 66 clean, no world refused | Cold seed 226 held, new; coking 279 no longer holds |

**Cold seed 226** was traced by five single replays to package C, not to a removed rule (my first candidate, `flashes`, was wrong). A step solved on the model left its point as the solver's start; when the interval refused that step's size, every shorter try started from it and found no answer. Fix (`04209dc56`): the model's point is carried only into the step that goes on from its end. On the fix: the new tests, the picked classes, the replay gate with every end and every case's calls as before, and the seed clean to its end.

**Not run on that fix** (owner: "Targeted runs only"): the regression class, the GameTest step, the watch list.

**In section 15 and 19, "28 before, within 3 million calls"** is the count under the cases' cap: the solver before the batch solves all 29 within 4 million (valves-in-turn takes 3,217,873).
