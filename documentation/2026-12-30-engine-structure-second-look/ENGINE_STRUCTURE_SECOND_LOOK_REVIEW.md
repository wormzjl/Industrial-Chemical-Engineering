# Engine structure, second look: what the solver's work buys, and a smaller core

2026-12-30, on `main` at 0.47.0 (`a22429ba6`). An independent review. The first review of the same day ([ENGINE_STRUCTURE_REVIEW.md](../2026-12-30-engine-structure-review/ENGINE_STRUCTURE_REVIEW.md), branch `claude/gallant-bouman-9fcf9d`) is used as a reference only; section 7 says where the two agree and differ. No file under `src/` changed.

Marks: **[M]** measured here on saved jobs with today's classes, **[R]** read in the code, **[C]** candidate, not tested.

## Summary

**Verdict.** The fixes since 0.45.0 are right in their physics. The method that needed them does not scale, and a structural change is necessary. It is a narrow one: *which way each line flows and which device limits it* is a small pressure and flow problem with one answer. Today the full thermodynamic Newton finds it by trial, one device or phase change per pass. That search should leave the Newton. Thermodynamics, booking, vessels, columns and units stay as they are.

**What was measured** (saved jobs of the joined test world, 12 to 81 nodes; section 2 to 5):

1. **86 % of the work finds the structure, 14 % computes the answer [M].** On 19 saved jobs of 9 islands, all of which solve at 0.47.0: 467 passes for 116 accepted steps, 1,140,702 thermodynamic state calls. The pass that gave each accepted answer used 13.5 % of them.
2. **The cost does not follow the plant, it follows the start [M].** One job took 19, 45, 128 or 148 passes for the same 20 s slice, depending only on the valve labels it started from. Another went from 18 passes to 261 because a shut valve with no flow was labelled "open".
3. **Two unconnected copies of a plant cost more than twice one [M].** Steady plants scale exactly (1.00 per copy at 6 copies). Plants with valves changing cost 1.4 to 3.9 times per copy at 6 copies. One plant cost 6.2 times per copy, with 9 failed passes, as soon as a second identical copy that shares no pipe with it was put in the same network.
4. **The one hard state has an answer [M].** One saved state (island 16985) has no single step of 0.25 s or more and a cheap one at 0.06 s. A second (16905) is in a fast transient: its long steps are solved and then refused by the step control as too large a change.
5. **A pressure and flow model of 304 lines gives the same structure with no search [M].** It has six physical statements and no failure rule. On 116 steps of 15 jobs it closed 113. Against the engine's accepted steps it gave 328 of 329 pressure valve states and 1,493 of 1,509 flow valve states, with flows within 0.1 to 0.3 % at small steps and 2 to 10 % at 4 s steps. On one island in a fast transient its flows are 43 % off. For three steps of one job it used 22 state calls; the engine used 64,875.
6. **Negative result: the model is no use as a hint to today's solver [M].** Its valve states, right in 99 % of cases, were given to the pass loop as the start: 19 jobs went from 1.14 to 1.37 million calls (1.44 with its flows too), single jobs from 10 times cheaper to 4 times dearer. Point 2 again: the pass loop cannot use a good start reliably.
7. **The step of last resort (S2) was built in the probe [M].** The model's flows are booked by the engine's own booking and pass its conservation audit. Where the exact step fails (island 16985) it takes the step: single steps of 4 s, 1 s and 0.25 s exist, the two jobs cost 61 % and 43 % less, and their end flows are the exact run's. Forced onto every fourth step of all 19 jobs, every job runs and the vessels end within 0.7 % of the exact run. **It took more than a call into the booking:** the booking reads three things from the Newton's converged end state, and each had to be solved in the probe instead (section 6, S2).

**Proposals**, in order (section 6):

| | Proposal | Removes | Results move |
|---|---|---|---|
| S1 | A hold is decided by counted work, not by 45 s of wall clock | Holds that depend on the machine | No |
| S2 | The pressure and flow model is the step of last resort: its flows are booked when the exact step fails | Hydraulic holds; the island freeze they cause | Only where a hold was |
| S3 | The model replaces `BalanceStart` and decides the device states at every start | `BalanceStart`'s rounds, the start rules of `solvePasses`, 9 of the 14 failure answers | Yes, bounded |
| S4 | The line's fluid is a stored state, moved by transport | The two-answer lines, the column ends in the pass key | Small |
| S5 | The step is segregated: pressure and flow first, then booking, then one flash per holdup | The pass loop over devices, the device rows of the monolith | Yes, every reference |

S1 is small. S2 is a medium change: the model and the fallback call are small, and the booking must first stand by itself (about 150 lines, section 6). Both are needed whatever is decided later. S5 is the reform. It is the usual structure of dynamic process simulators (section 6). Decide it after S2 and S3 are measured on the replay cases.

**Not tested:** the fallback where an exact step fails on an island with vessels (the one failing island of the set has none), vessels that move within the model's step, islands above 81 nodes, columns and units in the loop, a fitting that boils within a step. Times were not measured; the machine was shared.

## 1. The fixes since 0.45.0

Read: `CHANGELOG.md` 0.45.0 to 0.47.0, `NETWORK_FAULTS_REVIEW.md` sections 22 to 28, the hold containment and check-valve cut plans, and `PassiveStepSolver`, `PassiveIntervalSolver`, `BalanceStart`, `StartSeeds`. I did not classify the 64 faults again; the first review's count stands (19 device state, 8 fitting without volume, 9 placeholder line).

The cures are of three kinds, and only the third is a problem:

| Kind | Examples | Judgement |
|---|---|---|
| **A law that was missing or read the wrong point** | the pump suction read at the trial point, the heat curve, the valve's density, the `MINT` booking of a first fill | Sound. Each is physics, and stays in any structure |
| **Containment** | unit cuts, the check-valve boundary, a held unit that no longer freezes its neighbours, the rest rhythm | Sound, and needed in any structure. The check valve's three figures are not derived |
| **A rule about where the answer probably is** | the 14 answers a failed pass tries in a fixed order, the start-mode rules before the pass loop (a "standing" valve starts open, decision D11's pump bound), `BalanceStart`'s rounds, the cycle keys | Each is right for the plant that produced it. Their number grows with the kinds of plant, and their order matters |

The third kind exists because the solve is a search. `solvePasses` freezes a set of device states and phases, solves all thermodynamic unknowns and all flows in one Newton, changes at most one state, and solves again [R]. When a pass has no answer, nothing in the equations says which state was wrong, so a rule guesses. The 14 answers by what they state [R]:

| Answers | Physical statement | Where it belongs |
|---|---|---|
| `shutReversed`, `openForLevel`, `openStarved`, `openPumping`, `openFailedRegulators` | A valve passes at most its set and nothing backward | A bound on the line's flow |
| `liftForLevel` | A pressure valve opens as its inlet passes its set | A law of the inlet pressure |
| `cavitates` | A pump loses its rise at its suction floor | A law of the suction pressure |
| `startedPumps`, `runsDry` | A supply gives only what it holds | A floor on the fitting's pressure |
| `flashes`, `bubbleFlashes`, `foldedIterate`, `drainedSeeds`, `stalled` | A fitting's phases follow its pressure and heat | The flash of that fitting |

Nine of the fourteen are bounds or laws of a pressure and flow problem. Section 5 tests that reading.

## 2. Where the work goes [M]

The probe ([tools/engine-probe/](../../tools/engine-probe/README.md)) loads a save, takes a job as the engine dispatched it, and samples the solver's counters at each pass. A job is one 20 s slice of one island.

| Share of state calls | 19 jobs | Passes |
|---|---|---|
| Last pass of an accepted step: the answer | 13.5 % | 116 |
| Earlier passes of accepted steps: one state change each | 62.6 % | 253 |
| Failed passes | 10.8 % | 25 |
| Passes restarted for a phase | 7.1 % | 34 |
| Passes of steps then refused | 6.0 % | 39 |
| Total | 1,140,702 calls | 467 |

Per job: island 4514 (79 nodes, 20 valves) takes 12 to 18 passes for 3 steps; island 16898 (81 nodes) 20 to 27 passes for 2 or 3 steps, 2 % of the calls in the answer; island 16985 (12 nodes) 24 to 45 passes, 60 % in failed passes.

**Reading.** A step that only moves a steady plant forward costs one or two passes. A step in which devices change costs a full solve of every unknown of the island per change. The thermodynamics is solved again each time although the change is hydraulic.

## 3. Scaling: copies of one island in one network [M]

`-Dprobe=copies` puts K copies of a job's island into one network. The copies share nothing, so the right cost is K times one copy, and each copy's answer is the single island's (end pressures agree to 4e-6 Pa or better in every run).

| Island (nodes) | State calls per copy against one copy, K = 2, 3, 4, 6 | Passes, K = 1, 2, 3, 4, 6 |
|---|---|---|
| 17012 (steady) | 0.99, 0.99, 0.99, 0.99 | 6, 6, 6, 6, 6 |
| 17024 (steady) | 1.00, 1.00, 1.00, 1.00 | 7, 7, 7, 7, 7 |
| 16968 | 1.09, 1.18, 1.27, 1.44 | 11, 12, 13, 14, 16 |
| 16860 | 1.14, 1.29, 1.44, 1.71 | 19, 21, 23, 25, 29 |
| 16867 | 1.63, 2.23, 2.77, 3.88 | 11, 16, 21, 26, 36 |
| 4514 | 6.21, 6.54, 6.38, 7.44 | 18, 37, 41, 45, 53 |

Island 4514 alone has no failed pass. With one copy beside it, it has 9 failed passes and a refused step, 806,250 calls against 64,875. Island 16867 has one failed pass alone and one more for each copy.

**Reading.** One state changes per pass, and a pass solves the whole island. Changes that happen in the same step in different corners are therefore taken in turn, each at the price of the whole. Worse, the order in which they are taken decides whether a pass fails, so a plant can fail because of a plant it is not connected to. The joined world joins units through headers into few islands; this is the mechanism behind "it ran alone and holds when joined". Unit cuts lower it only where someone marks a cut.

## 4. Step size [M]

`-Dprobe=steps` takes one step of a given size from the saved state.

| Job | 16 s | 4 s | 1 s | 0.25 s | 0.0625 s | 0.001 s |
|---|---|---|---|---|---|---|
| 16905 (20 nodes) | | solved; refused for a 32 % change | solved; refused for a 9.7 % change | 8 passes, 13,126 calls | 6 passes, 4,964 | 4 passes, 4,774 |
| 16985 (12 nodes; held before 0.47.0) | | no answer | no answer | no answer | 12 passes, 20,822 calls | 10 passes |
| 4514 (79 nodes) | 7 passes, 20,727 | 7, 28,157 | 6, 20,374 | 3, 6,821 | 2, 3,537 | 2, 3,344 |

- Island 16985 is not a state without an answer. Its long steps fail in the search ("Newton line search stalled"): a long step must cross several device changes at once, from a start that is far from its end. The step control shortens the step until one passes; 9 passes of its job went into refused steps.
- Island 16905's long steps have an answer. The step control refuses them for the size of the change, and 14 passes of its job went into refused steps.
- Island 16905 is in a fast transient: its flows change by 71 % between a 0.25 s step and a 0.001 s step (pipe 8: 4.28 to 1.02 kg/s). On island 16985 they do not change at all.
- On 4514 the flows at 0.25 s and below agree with each other; pipe 4 carries 28.34 kg/s there and 23.72 kg/s at the end of a 16 s step. The step size moves a flow by 16 %. The Newton's tolerance is 1e-9 and the equation gate 1e-8 [R]: the algebra is held seven orders tighter than the time step it serves.

## 5. The pressure and flow model [M]

`Surrogate.java` (304 lines) is a second statement of the island's hydraulics, with the engine's own line laws (`BalanceStart.BalanceNet`), the start state's properties frozen, and no device mode. Its unknowns are one pressure per fitting and one flow per line. Its statements:

1. A line's row: inlet pressure, minus outlet pressure, minus its column, plus a pump's rise, minus its loss, is zero.
2. A one-way line: flow at least zero. A flow valve: flow at most its set.
3. A pressure valve opens from shut to full over a narrow band above its set.
4. A pump's rise fades as its suction comes down to its floor (the engine's own suction limit).
5. A fitting takes in a little more as its pressure rises (gas: mass over pressure; liquid: mass over 1e9 Pa).
6. A fitting's pressure is at least the floor; on the floor it gives its own content.

Every row rises with its own unknown and falls with its neighbours', so there is at most one answer and a sweep over the fittings always goes toward it [C by construction; 113 of 116 closed]. The solver is a projected Newton with those sweeps as its fallback; it has no rule about devices.

It is called before each step and compared with the step the engine accepts:

| | Result |
|---|---|
| Steps predicted, 15 jobs | 116; 113 closed, 3 not (one step each of islands 16860, 16882 and 16883, not traced) |
| Pressure valve states | 328 of 329 |
| Flow valve states | 1,493 of 1,509 (98.9 %); the misses are valves at the margin between regulating and open |
| Flow difference, by step size, island 4514 | 0.14 % at 0.25 s, 0.32 % at 0.0625 s, 1.2 % at 1 s, 9.7 % at 4 s, 10.4 % at 16 s |
| Same, island 16898 | 3.0 to 3.2 % up to 1 s, 6.6 % at 4 s, 16 % at 16 s |
| Same, island 17024 | 8.5 to 9.7 % at every size: three lines of 74 are off by more than 20 %, a model error not traced |
| Island 16905, in its fast transient | 20 of 20 steps closed; 136 of 140 valve states; flows 43 % off |
| Thermodynamic state calls | 22 for three steps of 4514; the engine's three steps used 64,875 |

Two things had to be added before it closed everywhere, and both are physics the engine holds as failure answers:

- Without statement 4, none of 16 steps of island 16985 closed: its pump asks for more than the flow valve on its suction passes. The engine has `cavitates` for this.
- Without statement 6, 3 steps of the same island did not close: the suction line is pulled below zero absolute pressure, so it cannot stay full. The engine has `runsDry` and `drainedSeeds` for this.

**The gap at long steps is not model error.** At small steps the model and the engine agree to a few parts in a thousand. At 4 s the vessels have moved within the step, and the model holds them still. A vessel's pressure response is one more row of the same kind as statement 5 [C].

**The hint experiment.** With `-Dsur.apply` the model's valve states replace the start states of the pass loop; with `-Dsur.flows` its flows replace the carried flows of the first pass.

| Job | Baseline passes / failed / calls | States | States and flows |
|---|---|---|---|
| 8052 (16985) | 24 / 7 / 56,618 | 6 / 1 / 5,587 | 6 / 1 / 5,970 |
| U-500-2201 (4514) | 18 / 0 / 64,897 | 15 / 0 / 47,242 | 15 / 0 / 48,722 |
| U-500-2752 (4514) | 12 / 0 / 35,925 | 10 / 0 / 24,332 | 10 / 0 / 26,718 |
| 4701 (16968) | 11 / 0 / 10,643 | 20 / 3 / 44,093 | 8 / 0 / 9,351 |
| 3303 (16905) | 74 / 2 / 70,438 | 73 / 2 / 70,546 | 68 / 1 / 51,388 |
| 5801 (16985) | 45 / 11 / 94,033 | 128 / 38 / 357,893 | 148 / 49 / 371,726 |
| 3501-2 (16883) | 56 / 0 / 129,792 | no state differed | 56 / 0 / 171,207 |
| All 19 | 467 / 25 / 1,140,702 | 535 / 49 / 1,367,077 | 541 / 56 / 1,436,570 |

In a first run, with an earlier loader (section 8; these two jobs are the same under both), a shut valve that the model passes nothing through was labelled open: job 5801 then took 19 passes and 34,902 calls, and job U-500-2201 took 261 passes, 99 of them failed, and 4,527,322 calls, although 573 of its 574 applied flow valve states were the ones its steps ended on. The pass loop is also the Newton's path: the sequence of wrong states is how it gets from the old point to the new one. So a predictor in front of today's solver is not a stage worth building. The model has value where its answer is taken as it is.

## 6. Proposals

**S1. Count work, not seconds.** *Expected:* the same save gives the same result on any machine. *Now [R]:* a job holds after 45 s of wall clock (`IslandCoordinator.DEFAULT_JOB_LIMIT_NANOS`), so a hold depends on the machine and on what else runs, and a replay cannot reproduce it. *Proposal:* a limit in state calls, which `SolverDiagnostics` already counts; the probe runs with one. Moves no result.

**S2. A step of last resort.** *Expected:* a plant with an upset keeps running; the upset corner shows its trouble. *Now:* a step with no answer in the search is refused, and a job whose steps run out holds the island.

*Built in the probe [M]* (`-Dsur.fallback`). When the exact step fails, the pass takes the model's law flows and device heads on the step's start states, reads them as it reads a converged point, books them with `ConservativeTransport.reconstruct` and passes the result through `checkConservation`. No equation gate is asked: there is no Newton point.

| Run of the 19 jobs | Solved | Fallback steps taken, refused | State calls (exact: 1,138,795) | End of the slice against the exact run |
|---|---|---|---|---|
| Fallback where the exact step fails | 19 | 2, 0 | 1,059,065 | Island 16985 only: flows equal; one fitting 12 K and 24 % in pressure off |
| Every 4th step forced onto it | 19 | 23, 0 | 1,041,604 | Vessels within 0.68 % in pressure, 0.43 % in amount, 0.3 K; flows within 5.3 %; fittings within 13 K, one at 85 K |
| Every 2nd step forced onto it | 19 | 69, 9 | 4,008,278 | Vessels: median 0.04 %, worst 13.9 % in pressure (island 16905) and 1.4 % in amount; flows: median 1.5 %, worst 42 %; fittings up to 98 K |
| Every step, exact where refused | 19 | 535, 19 | 1,568,663 | Vessels: median 0.23 %, worst 17 % in pressure, 9.7 % in amount, 27 K; flows: median 7 %, worst 100 % |

- *Island 16985, single steps:* 4 s, 1 s and 0.25 s are all taken; the exact solver has none above 0.0625 s. Its two jobs go from 93,981 to 36,717 and from 56,622 to 32,297 state calls. Refused steps of all jobs: 11 to 6.
- *A dear case:* after forced fallback steps the exact solver's next steps on island 4514 cost 1.36 and 1.78 million calls, with 27 and 34 failed passes, against 44 and 65 thousand. Summary point 2 again. It did not occur where the fallback ran only on failure.
- *Every step on the model is not a stepper as built.* Steady islands take 62 to 192 steps where the exact solver takes 3, because the step control refuses for the size of the change, and four islands end 82 to 100 % off in flows. A fallback step costs about 1,350 state calls on an 81-node island, as much as an exact answer pass.

*What it took.* The booking is not "flows in, state out". It reads the following from its guide state, which the Newton gives it as the step's end [R]. With the start state as guide, each failed in turn [M]:

1. **Balance at fittings.** The booking allows a fitting 1e-8 of imbalance; the model's fittings take a little in as their pressure rises. A least-change projection of the flows makes every fitting pass exactly what it receives.
2. **What a phase outlet draws.** A drawn stream's fractions are frozen from the guide. On the start state a light component that passes through a vessel is overdrawn, and the booking refuses the node ("Junction mass continuity does not close", at 7e-6 against 1e-8). Shorter steps did not help down to 0.06 s. Cure, in a scratch copy of the booking: its own rule for a component that came out negative (the stream takes the guide's partition times the donor's end fraction), used for every component, with the stream's fractions scaled to sum to what it drew. It closes to 1e-15 in 7 to 31 sweeps. A gas-liquid contact's take needed the same.
3. **A fitting's outgoing heat.** It is read at the guide's temperature. A fitting holds a few kilograms and passes tens per step, so on the start state this is an explicit step far outside its stable range: fitting records ended up to 2,500 K from their states. Cure: between two bookings, one linear solve for the enthalpy shift of all fittings that makes each record agree with its state; heat sides are left out, since a cooler set to a temperature gives the same whatever arrives. What is left: single fittings 6 to 98 K off.
4. **The fittings' states.** Shown at the model's pressures and their booked enthalpy (a PH flash each).
5. **A fitting on the pressure floor.** The engine cannot hold a fitting that gives its content; it is shown at its old pressure.

*Proposal:* S2 in two parts. (a) The booking stands by itself: items 2 and 3 inside `ConservativeTransport`, used when its guide is not a converged point; about 150 lines. Conservation is unchanged, because every amount is still booked once at both ends. (b) The model, the projection and the fallback call in `PassiveStepSolver.solve`. *Open:* the fitting temperatures that are left; a failing island with vessels; whether the exact solver takes over cheaply after a fallback step (the dear case); the status line.

**S3. The model at every start.** `BalanceStart` already solves a pressure balance with frozen vessels for cold starts [R], with rounds (`heldToTheirSets`, mint rounds, `relieveSealedPockets`) because it has no bounds. The model is that balance with bounds, so it replaces it and its rounds, and gives the device states of every step's start. Then nine of the fourteen failure answers have nothing left to answer (section 1), and the start-mode rules before the pass loop go. *Risk:* the hint experiment. S3 only pays if the Newton is also started from the model's point, pressures included, as a balance start is today; flows alone were not enough on job 5801. Measure on the replay cases before deciding S5.

**S4. A line remembers its fluid.** *Expected:* a riser that stood full of oil is full of oil until something pushes the oil out. *Now [R]:* a line stores nothing. Its static column is chosen per pass from the direction of the start flow; `columnFromFirst`'s own text says both fluids are admissible and the start's direction is "the history of which fluid is in the pipe". The model did not close until each line's column was frozen [M]. *Proposal:* one stored density per line (a state: the engine can rebuild it from the donor rule), replaced as the booked flow sweeps the line's volume. It removes the column ends from the pass key and the lines with two valid answers. The first review's P3 ("read the trial point") cannot settle those lines, because the trial point does not hold the history.

**S5. Segregate the step.** Solve the pressure and flow model with the vessels' pressure response; book the flows; flash each holdup by itself; repeat while properties move. This is how the common dynamic simulators are built: the HYSYS dynamics guide describes a pressure-flow solver that solves the volume balances of all holdups together, with energy and composition balances solved per holdup at lower rates (defaults 1, 2 and 10 steps) and an approximate flash in between [guide copies, 2002 onward; defaults may have changed]. What it removes here: the pass loop over devices, the device rows and modes of `StepEquations`, `DeviceModes`, most of `StartSeeds` and `OneWayClosures`. What stays: the line laws, the booking (made to stand by itself, S2), the vessel closing, the phase rules of vessels, every unit. The every-step run of S2 is S5 without the vessels' response in the model and without a property update within the step; its errors are the gap those two must close.

- *Cost:* the answer pass costs 1,330 state calls per step today (13.5 % of the total) and the probe's fallback step about the same [M]. So the floor is about a seventh of today's work and linear in the plant, if the step count stays what it is [C]; in the every-step run it did not.
- *Risks:* every network reference moves, each within the step error of section 4 and 5, and must be stated. A fitting that boils within a step makes the outer repeat oscillate unless it is damped; the first review measured the same effect inside the monolith. Columns and units meet the step at their ports and are not touched, but were not run here.
- *Gate:* build S5 only if, after S2 and S3, the replay cases still show most work in search passes or a cost per copy that grows.

## 7. Against the first review

| | First review | Here |
|---|---|---|
| Diagnosis | Device state outside the equations; fitting without volume; placeholder line | The same three, plus: the search runs inside the thermodynamic Newton (section 2), its cost follows its start (5), it scales by events times island (3), and a line has no memory (S4) |
| Main cure | P1b: a spring at each fitting and one equation per device, inside the monolith. With today's balanced start and line filling kept, it solves 27 of the 29 replay cases, today's solver 28, at a median cost of 1.05 times | The same physics outside the monolith, where it needs no thermodynamic call. Not run on the 29 cases |
| Static column | P3: read the trial point | S4: a stored state |
| Replay set | P7, built | Needed as the gate for S2, S3 and S5; the probe's job list is a second, smaller set |
| P2 (nitrogen in a new line), P4 (flash inside the fitting's row), P5 (one booking for all ports) | Proposed | Not examined. P4 becomes the per-holdup flash under S5; P5 is independent and sound |

## 8. Open items and the saves

- The three steps the model did not close, and the three lines of island 17024 that are 20 % off.
- S2: the open points of section 6. The scratch booking and the fallback live in `tools/engine-probe/patch.cjs`; nothing of them is in `src/`.
- The probe's first loader did not wire boilers, storage tanks and check valves; the first review's early harness had the same gap. With it job 16905 failed, and with the wiring it solves. Every number here is from the corrected probe, except the first hint run named in section 5. The 16 other distinct jobs moved from 1,016,766 to 1,024,783 calls in total.
- The model's 43 % on island 16905 is not traced: a fast transient, or the drives' power, which the first review says a replay lacks.
- The first review's open list (the hydrogen network of run 5, the small pump legs and headers) was not run here; those cases live on its branch.
- The probe reads saves in `run/review-world/`, `tmp/c6a/`, `tmp/u400-held/` of this worktree and `tmp/loop-holds/` of `determined-bhabha-7db0eb`. They are not tracked. Keep them until S2 is decided.
- Section 4 first read island 16905's refused long steps as "no answer"; the fallback run showed they are solved and refused for the size of the change.

Sources for section 6: [HYSYS dynamic modelling guide](https://studylib.net/doc/25587218/hysys-dynamic-modelling-guide), [Dynamic Modeling guide copy](https://www.scribd.com/document/341634462/DynModel-pdf).
