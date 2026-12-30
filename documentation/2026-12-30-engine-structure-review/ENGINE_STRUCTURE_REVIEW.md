# Engine structure review: the fixes since 0.45.0 and what they have in common

Review of `main` at 0.47.0 (`a22429ba6`), 2026-12-30. The review changed no production code; P7 and P5's first step were built after it. P1 was checked on held jobs the same day, with a throwaway solver (section 3). Labels: **[M]** measured, **[R]** read in the code or a record, **[C]** computed, **[?]** candidate, not checked.

## Summary

**The cures are right case by case, and they do not scale as a method.** Of 64 faults cured or traced since 0.45.0, 36 (56 %) come from three gaps in how the network step is stated. Each cure added a rule beside the equations; the gap stayed, and the next plant found the next case.

| Gap | Faults | What it means |
|---|---|---|
| **A. A device's state is chosen outside the equations** | 19 | A valve is "open", "regulating" or "shut" before the solve. With the wrong choice the equations have no answer, so a rule must guess the next choice |
| **B. A fitting has no volume** | 8 | Its mass is fixed and its pressure only follows from the flows. Where every flow is set, nothing decides the pressure |
| **E. An empty line is a placeholder** | 9 | It holds no material, and every law that reads a line must know that |

**The growth [M].** From 0.45.0 to 0.47.0 the pass loop `solvePasses` went from 608 to 718 lines and from 32 to 42 restarts (19 in November 2026). After a failed pass it now tries 17 answers in a fixed order.

**The scaling [M].** A solve changes one device or phase state per pass. The number of devices that change per step grows with the plant, and a pass at 286 nodes costs 2.6 times one at 136. The longest accepted job of the joined world used 36.2 s of the 45 s limit. Some 10 to 17 % more nodes would reach it [C].

**The main proposal (P1) was checked on real held networks and does not stand as first written.** The first form gave each fitting a small real volume and stated each device as one equation.

- It solves the network it was run on, at 35 times today's cost [M]. Its claim of "exactly one answer" is false once a fluid can boil: the pressure of a fitting can fall when more flows in [M].
- **A second form, P1b, does better.** The fitting stays as it is and takes in a little more as its pressure rises, like a stiff spring. Each device is one equation, as before, with none of today's device rules.
- **Why it failed on never-filled lines is found** (section 3). The trial had left out today's balanced start and the filling of an empty line. With both back it solves 27 of the 29 cases of P7, today's solver 28 [M]. The median cost is ×1.05, the sum ×1.39.
- **It is still not ready to build.** Two cases fail, one of them for an unknown cause, and its spring needs a different stiffness in different cases.
- **The second look's route is the more promising one** (end of section 3): the same model, solved outside the thermodynamic step. P1b is not taken further in the step.

**The other proposals**, by value:

| | Proposal | Removes |
|---|---|---|
| P2 | A new line is built holding nitrogen at 1 atm | Refuted as written: section 3 |
| P3 | No law reads a value from the start of the step | Faults like the heat curve and the pump suction |
| P4 | A fitting's phases come from a flash inside its equation | 6 more of the 17 answers |
| P5 | Every unit books its ports with the same code. **First step built 2026-12-30:** every unit owes what a line overdraws | Material minted by an overdraw in the other units (gone); the column's own copy (second step) |
| P6 | Measure cost again after P1b, then decide on more cuts | Three underived numbers in the check-valve cut |
| P7 | Replay the held-job saves as a test set: **built 2026-12-30** | Faults found only by hours of joined runs |

**Order.** P7 and P5's first step are built. P1b needs the two open cases of section 3 solved with one spring before a branch. P2 falls. P3, P4, P6 and P5's second step wait.

**Until P1b is decided:** no new rule in the failure ladder. A new hold becomes a case of P7.

**Owner decisions needed later:** P1b changes D46 (a fitting's stock would grow with its pressure). Every network reference moves with P1b.

**The saves** of section 6 are cut into cases. They may go on the owner's word.

## 1. The faults by cause

Sources: `NETWORK_FAULTS_REVIEW.md` (N), `CHECK_VALVE_CUT_PLAN.md` (C), `COLUMN_FAULTS_REVIEW.md` (COL), all in [`2026-12-25-amine-absorption/`](../2026-12-25-amine-absorption/README.md). One cause per fault, the main one; some have two, and the split between A and B is a judgement in N1, N20 and N40. COL2 (a wrong message) and COL6 (a design note) are left out.

| Cause | Count | Faults |
|---|---|---|
| A. Device state chosen outside the equations | 19 | N1, 4, 5, 8, 9 (spillback), 17, 20 (two), 22.1, 22.6, 30/33/35, 34, 39, 40, 41, 44; C18.1-4; COL14, 16 |
| E. Empty line is a placeholder | 9 | N13, 21, 22.3, 23, 27, 28, 37, 45; C19 |
| B. Fitting without volume | 8 | N10, 11, 12, 22.7, 36, 38, 43; C18.5 |
| F. Unit cut: lag, accounts, booking | 6 | COL3, 4, 7, 11, 12, 13 |
| H. Column solver's start and checks | 6 | COL1, 5, 8, 9, 10, 15 |
| C. Phase set chosen outside the Newton | 5 | N2, 9 (oil), 22.4, 22.5, 42 |
| D. Law frozen at the step's start | 1 | N9/14; also a part of N34, 37, 39, 41 and COL16 |
| G. Single causes | 10 | Identity at compile (N6, 7), rest rule (N15), start point (N16, 29), thermodynamic trial (N18, 19), retry size (N20), step control (N22.2), gas that did not rise (N31/32) |

Causes G and H are ordinary defects. Their cures stand and need no structure change.

## 2. What the code does now

**The step [R].** One backward-Euler step is a loop of passes. A pass fixes, for the whole network: each node's phases, each device's state, which one-way ends are shut, which static columns stand and which fittings are full. One Newton solve follows. Then at most one of these changes, and the next pass starts. A pass that fails gives no sound evidence of what to change, so 17 answers are tried in order:

| Group | Answers in `solvePasses` | Goes with |
|---|---|---|
| Devices (8) | `shutReversed`, `openForLevel`, `liftForLevel`, `cavitates`, `openStarved`, `openPumping`, `LineCapacity.throttle`, `openFailedRegulators` | P1b |
| Empty line (1) | `startedPumps` | P2 |
| Phases (6) | struck phase put back, `flashes`, refuted proposal, `foldedIterate`, `bubbleFlashes`, `stalled` | P4 |
| Vessels (2) | `runsDry`, `drainedSeeds` | stays |

**Growth, 0.45.0 to 0.47.0 [M], lines:**

| Class | Before | Now | Class | Before | Now |
|---|---|---|---|---|---|
| `PassiveStepSolver` | 3,232 | 3,502 | `ConservativeTransport` | 942 | 1,053 |
| `StepEquations` | 2,157 | 2,294 | `NetworkReduction` | 420 | 497 |
| `DeviceModes` | 409 | 683 | `StartSeeds` | 759 | 800 |
| `PhaseActiveSet` | 411 | 618 | `OneWayClosures` | 277 | 303 |

**Why it does not scale.**

- *Rules act on each other [R].* N8 is an opened valve that undid a check valve elsewhere. N17 is one short valve that opened all 16. N39, N40 and N44 came after the cures of N17 to N20 in the same code.
- *One change per pass [C].* In the model, the devices that change state between two steps have a median of 3, 6 and 13 at 50, 100 and 200 fittings. Passes needed grow in step.
- *Cost per pass [M].* 22,600 thermodynamic state calls at 136 nodes and 60,300 to 64,200 at 286. In job `j8-4208`, 85 % of all calls were in passes that had no answer to find.
- *A wall-clock limit decides a hold [R].* The same network can hold on a slow machine and run on a fast one.

## 3. P1: a fitting with a pressure of its own, devices as one equation

**Expected physics.** A tee holds some material. If more comes in than leaves, its pressure rises until less comes in or more leaves. A header fed by set flows always has a pressure, and the pressure decides which valve acts.

**What the code does.** The tee's mass is fixed (`HOLDUP_TAU` × time factor × 100 m/s, 20 m of line). Its equation is "flows in = flows out". With three set flows on it that is a statement about numbers, true or false, and its pressure stands in no equation.

**The first form.**

- Fitting: `(V ρ(p, h, z) − m_old) / Δt = Σ in − Σ out`, `V` = 1 m of its line. The vessel's wall row has this form already (`PhaseLayout.wallRow`).
- Check valve: `max(L, −q) = 0`, where `L` is the line's pressure row and `q` the flow.
- Flow valve: `max(min(L, set − q), −q) = 0`. Back-pressure valve: `max(min(L, g (p − set)), −q) = 0`.
- Pump, compressor: `max(min(curve, g (p − p_NPSH)), −q) = 0`. The suction limit has this form already (`PUMP_SUCTION_LIMIT`).

**Why it should have one answer, and where that fails.** Every device passes more when its inlet pressure rises and less when its outlet pressure rises. If a fitting also holds more at more pressure, the network has exactly one answer for each step. This holds for the isothermal model. The check below found two ways the engine breaks it.

**Why both halves are needed.**

| Tried before | Result | Why |
|---|---|---|
| One-equation flow valve alone ([seed 156 review](../2026-12-08-valve-law/SEED156_HOLD_REVIEW.md)) | Singular, not built | The valve's row and the fitting's mass row both read "no flow", so its pressure "stands in no row": the volume is missing |
| Every junction a small rigid vessel ([drum review](../2026-11-23-drum-island-hold/DRUM_HOLD_REVIEW.md)) | 31 of 225 tests failed, 42 holds in the replay, reverted | Device states stayed as they were; the trial also restated stocks unbooked, and its rate solve held every fitting at a fixed pressure. Its author: "Not a clean verdict on a native vessel form" |
| Holdup follows its density ([furnace outlet plan](../2026-11-23-drum-island-hold/FURNACE_OUTLET_PLAN.md), P3) | Shelved, a boiling fitting swung | The volume was applied by an explicit plan per step. In the equation it should not swing [?] |

**The model [M]** ([`tools/network-rows-model/`](../../tools/network-rows-model/README.md)): isothermal gas or liquid, one Newton, no states.

| Case | No volume | 1 m or 20 m of line | Answer |
|---|---|---|---|
| N1, header rising | singular | solved | 160.0 bar, import 0, spillback open |
| N1, header falling | singular | solved | 156.0 bar, import 0.982 kg/s |
| N20, flows that balance exactly | singular | solved | 160.0 bar |
| N4, starved quench | solved | solved | passes the 0.005 kg/s made, borrows nothing |
| N17, one short valve | solved | solved | 30.6 of 1,000; the other keeps its 3.000 |
| N41, water before a set | singular | solved | 2.360 kg/s in and out |
| C18, pump on a reversed check valve | singular | solved | pump at shutoff, no flow |
| Seed 156, sealed pocket (fixed columns) | solved | solved | rest |
| N29, three compressors | singular | solved | 9.00 kg/s |

At most 7 Newton iterations a step in these. On random networks of 3 to 40 fittings with steps of 0.01 to 20 s:

| Fitting volume | Steps solved | Newton iterations, median / 95 % |
|---|---|---|
| none | 133 of 599 (22 %) | |
| 0.05 m of line | 1,528 of 1,530 | 10 / 77 |
| 1 m | 1,530 of 1,530 | 10 / 65 |
| 20 m | 1,530 of 1,530 | 10 / 48 |

A second start from random pressures gave the same answer in all 1,530 comparisons. At 50, 100 and 200 fittings all steps solved (240, 120, 56), with a median of 16, 24 and 49 iterations and a 95 % figure of 100, 171 and 272.

**The limit the model shows.** Newton alone is not enough. These networks start far from rest, and it solved 83 % of the steps at 12 fittings, 57 % at 50, 49 % at 100 and 39 % at 200. The rest needed one general fallback: solve with much extra storage in each fitting, then take it away tenfold at a time. That is one rule for every case, in place of the 8 device answers. Iterations still grow with the plant.

### The check on real held networks (2026-12-30)

A throwaway copy of the solver ran the 29 cases of P7 beside today's solver. Each case is one network and one interval of a saved world: 22 are in the lane, 7 dear ones beside the tool. No tracked solver source changed. The step's own mass and energy check stayed on throughout.

*A correction.* The first pass of this check, committed as `959552dc3`, gave P1b 37 jobs of 37 and today's solver 35. Its reload left out the storage tanks and check valves as units, so some supplies had no plan, and it had none of the cases before 2026-12-29. The numbers below replace it.

**The first form, a real volume of 1 m, on U-500 (island 16864) [M].** Solved, valve and flows within 1 to 2 % of today's. Cost 2.1 million state calls against 60,000. No change of start, scaling, column or Newton guard brought it down.

*Cause [M].* Two dead legs over a drum's oil and water outlets are full of hydrogen. Water that enters one evaporates and cools the gas, so its pressure falls first:

| Water into the leg, kg/s | 0 | 0.00001 | 0.0001 | 0.0003 | 0.001 | 0.003 |
|---|---|---|---|---|---|---|
| Pressure, bar | 130.70 | 130.66 | 130.31 | 129.88 | 129.95 | 130.15 |

The leg needs 130.81 bar, which lies far off with other phases. The isothermal model cannot show this.

**The second form, P1b.** The fitting's mass row becomes `Σ in − Σ out = C (P − P_old) / Δt`, and its stock grows by just that. `C` is a constant: 1 m of the line full of water, per 1,000 bar. More pressure always takes in more, whatever boils. Mixing, phases and the rule for a full fitting stay today's.

| Form, the 22 lane cases | Solved | Fails |
|---|---|---|
| Today | 22 | |
| P1b: spring and one-equation devices | 20 | header-in-balance, wash-header-without-water |
| Spring alone, today's device rules | 19 | header-in-balance, cracker-loop-start, bottoms-pump-starts (each over a cap of 1 million calls) |
| One-equation devices alone | 17 | the two of P1b, bottoms-pump-starts, hydrogen-network-late, wash-water-arrives |

P1b's pass loop has 280 lines against 718. So neither half does it alone, and both together do not do it yet.

**Cost, state calls in thousands, all 29 cases [M]:**

| Case | Today | P1b | |
|---|---|---|---|
| valves-in-turn | **fails** | 119 |  |
| header-spillback-opens | 48 | 2 | cheaper, ×0.05 |
| bottoms-pump-outruns | 57 | 7 | cheaper, ×0.12 |
| starved-quench | 1,544 | 201 | cheaper, ×0.13 |
| gas-valve-opens | 837 | 378 | cheaper, ×0.45 |
| residue-loop-fills | 41 | 20 | cheaper, ×0.50 |
| residue-loop-oil-film | 309 | 197 | cheaper, ×0.64 |
| makeup-ring-old-gas | 32 | 25 | cheaper, ×0.80 |
| exchanger-valve-first-oil | 60 | 51 | cheaper, ×0.86 |
| sour-water-line | 70 | 65 | cheaper, ×0.92 |
| tee-at-a-tank | 0.5 | 0.5 | ×1.0 |
| cracker-loop-start | 65 | 68 | ×1.0 |
| siphon-breaks | 18 | 20 | ×1.1 |
| diesel-loop-stands | 13 | 14 | ×1.1 |
| hydrogen-network-late | 126 | 144 | ×1.1 |
| rich-solvent-drum | 3 | 4 | dearer, ×1.3 |
| residue-loop-gas | 129 | 176 | dearer, ×1.4 |
| residue-loop-oils-come | 15 | 21 | dearer, ×1.4 |
| wash-water-arrives | 124 | 180 | dearer, ×1.5 |
| hydrogen-network-3701 | 1,816 | 2,825 | dearer, ×1.6 |
| header-outlet-asks-less | 2 | 4 | dearer, ×1.7 |
| wash-pump-line-fills | 15 | 28 | dearer, ×1.9 |
| cracker-loop-oils-come | 28 | 77 | dearer, ×2.8 |
| first-oils-spillback | 570 | 2,850 | dearer, ×5.0 |
| first-fill-of-nothing | 9 | 178 | dearer, ×18.9 |
| bottoms-pump-starts | 94 | 1,864 | dearer, ×19.8 |
| header-in-balance | 277 | **fails** |  |
| wash-header-without-water | 69 | **fails** |  |
| long-hydrogen-outage | 997 | **fails** |  |

Over the 25 both solve: 6.0 million calls today, 9.4 million with P1b.

- *Where it fails or is dear [M].* The two lane cases it fails have 119 of 286 and 115 of 238 nodes in lines that never held anything; both stall in the first pass at every step size. bottoms-pump-starts (×20) has 5 of 12 and first-fill-of-nothing (×19) one. Today's solver treats such a line as empty. The trial took it as holding its nitrogen, which is what P2 proposes. The study below found the causes.
- *Where it helps [M].* valves-in-turn, where valves open and regulate in turn, is not solved today within 3 million calls and takes P1b 119,000. starved-quench, a fault of cause A, costs it an 8th of today's. header-spillback-opens ends at another point (below).

**Do the answers agree? [M]** Within 1 % in moved mass on most lines, with five exceptions:

| Where | Today | P1b | Reading |
|---|---|---|---|
| bottoms-pump-starts, spill over 20 s | 0 kg; 27 kg with steps of 1 s | 34 kg at both | Today's answer is a matter of step size |
| cracker-loop-start, one leg | 6.6 kg; 1.9 kg with steps of 1 s | 2.3; 1.8 kg | The same |
| makeup-ring-old-gas and wash-water-arrives, a node between two compressors | 173 to 174 bar; 56 to 67 bar, by step size | 173 to 185; 56 to 75 bar | P1b's moves more with the step |
| exchanger-valve-first-oil, a valve set to 8.8 kg/s | 124, 111, 133 kg at three step sizes | 146, 148, 141 kg | Two valid answers, below |
| residue-loop-gas, a make-up valve | 0.60 kg | 1.46 kg | Not explained; the same at 1 s steps |

*Two valid answers [M, R].* In exchanger-valve-first-oil a line behind a valve can stand full of light hydrogen or of hot oil and gas, eight times as dense. With the gas it does not flow, with the oil it does. `PassiveStepSolver.columnFromFirst` picks by the direction the start had. P1b does not remove this choice, and P3 has to.

**Not covered.** Each job is one interval of 20 s at most: no long run, no saving and loading, no transport of tags (the trial leaves it out), no measured time.

**Verdict of this first check against the stop rule below.** Holds: failed on 3 of 29. Mass and energy: passed on the step's own check. Cost: failed, 11 of 25 rise by more than a quarter.

### Why P1b failed on never-filled lines (2026-12-30)

**The trial started badly; the equations were not at fault.** It had left out three things today's solver does before and between its passes. Each was put back alone and measured on the cases [M]:

| What was missing | What happened | Effect of putting it back |
|---|---|---|
| A never-filled line takes what first reaches it | A pump that starts into it pushed on a line of nitrogen | bottoms-pump-starts from 1,864,000 state calls to 148,000 |
| A balance of the network where a valve or pump opens | The start flows were the last ones, zero. The line behind the valve was laid out as gas, and liquid came | bottoms-pump-starts to 11,000, first-fill-of-nothing from 178,000 to 33,000 |
| A balance of a network that has never run | Two built lines side by side stood at 50 and 145 bar: 1,400 kg/s between them at the start | header-in-balance passes its first step |

Two faults of the trial itself were found on the way. Its last check refused a flow backward through a valve without a controller, which is an open line; wash-header-without-water had been solved all along. And a trial point could draw a sink's fluid backward through a valve; a connection now carries the receiving fitting's own fluid where it refuses a direction.

**How stiff the spring is decides whose answer comes out [M].** The first check's spring (`C` above) stores a real amount in gas service: after 20 s the header of header-spillback-opens stood at 157.7 bar and had not reached its spillback's 160. The low cost listed above for that case was therefore for another event. A spring 100 times stiffer gives today's answer there, 160.0 bar and every flow within 1 %, for 1,800 state calls against 48,000.

| State calls in thousands | Today | P1b, first check | Repaired, soft spring* | Repaired, stiff spring |
|---|---|---|---|---|
| bottoms-pump-starts | 94 | 1,864 | 10 | 10 |
| first-fill-of-nothing | 9.4 | 178 | 33 | 7.0 |
| wash-header-without-water | 69 | **fails** | 38 | 39 |
| header-in-balance | 277 | **fails** | **fails** | 817 |
| header-spillback-opens | 48 | 2.2 | 2.2 | 1.8 |
| valves-in-turn | **fails** | 119 | 176 | 1,123 |
| starved-quench | 1,544 | 201 | 201 | 1,031 |
| bottoms-pump-outruns | 57 | 7.0 | 12 | **fails** |
| long-hydrogen-outage | 997 | **fails** | **fails** | **fails** |
| hydrogen-network-late | 126 | 144 | 144 | 816 |
| wash-pump-line-fills | 15 | 28 | 127 | 93 |
| first-oils-spillback | 570 | 2,850 | 3,170 | 1,860 |
| **Solved, of 29** | **28** | **26** | **27** | **27** |
| Cost where both solve: sum, median | 1 | ×1.56, ×1.13 | ×1.39, ×1.05 | ×1.38, ×1.20 |
| More than a quarter dearer | | 11 of 25 | 9 of 26 | 11 of 26 |

*Stiff on lines that never held anything.

**What is still not solved:**

- *long-hydrogen-outage* fails in every form tried. Two fittings in which the first oil meets hot gas do not converge at any step size (the last form was stopped at 2 million calls). A stiffer spring, or none on those two, does not help [M]; the cause is not known.
- *bottoms-pump-outruns* needs the soft spring, *header-in-balance* the stiff one. With the soft one the latter stalls on two fittings at 44 bar. A constant that has to be chosen per case is a weakness of the form.

**What this means.**

- P1b still needs today's balanced start, the take of a line and a new balance when a device opens. It replaces the choice of device states, not the start. Inside that balance it uses `closeDeadHeads` and `relieveSealedPockets` again, so the list below is shorter by these. Its pass loop has 310 lines.
- P2 as written is refuted: a line that really holds nitrogen made the pump start 12 times dearer.
- Whether the answers stay today's was compared for all 22 lane cases but header-in-balance with the soft spring, and for three cases with the stiff one. Not for the dear cases.
- The stop rule is not met: 2 of 29 fail, and the sum of the cost is up by more than a quarter.

**What P1b removes.** The trial ran without these [M]. In `DeviceModes`: `levelHasNoRoot`, `openForLevel`, `liftForLevel`, `shutReversed`, `openStarved`, `openPumping`, `openFailedRegulators`, `starvedBehind`, `askedBack`, `letsBack`, `overItsSet`, `setsHold`, `cavitates` (215 lines). `OneWayClosures` (303) but for its one method that shuts a line, `LineCapacity` (156), `plainBeside` (14), sealed pockets and `retainedPressure`.

**What must stay.** The full and standing fitting rules of `PhaseActiveSet`. Without them U-500's spillback gave 1 kg where today and P1b with them give 15 kg [M, on the first pass's job]. So P1b does not cure the faults where a fitting swallows a lighter fluid by mass (N36, C18.5).

**What it costs.**

- *Results move.* Every network reference is recorded again.
- *A fitting's stock changes with its pressure.* It joins the mass balance, and D46 changes. Whether the stock stays sound over hours was not tried.
- *A static column that changes with the flow's direction* needs one rule of its own (above).
- *Phases stay outside* the equations, as today.

**The stop rule for a branch.** Not before one spring solves the two open cases above. Network package only, against the cases of P7:

1. Both halves together. The 8 device answers deleted, not kept behind.
2. Go on if every device-cause replay ends without a hold, mass and energy close exactly, and state calls per accepted slice on the joined-world jobs are no higher than now.
3. Stop and report if a replay needs a device rule back, or if state calls rise by more than a quarter.

### P1b against the second look's model (2026-12-30)

The second look (`documentation/2026-12-30-engine-structure-second-look/`, branch `claude/unruffled-cartwright-ef11ee`) solves the same physics as P1b, a spring at each fitting and devices as bounds, **beside** the thermodynamic step. Its solver was built from its own tool and run on the 29 cases of P7. All numbers [M].

| 29 cases | Solved | State calls against today, where both solve |
|---|---|---|
| Today | 28; 29 with a limit of 4 million calls | 1 |
| P1b, soft spring | 27 | ×1.39 |
| Second look: its model where a step first fails | 29 | ×1.08 |
| The same, from the third failure in a row | 29 | ×1.00 |
| The same, once refinement is exhausted (the form its plan recommends) | as today; it never starts | ×1.00 |
| Its model forced on every 4th step | 27 | ×0.95 |
| Its model on every step | 29 | ×0.44; valves-in-turn 11,000 against 3,218,000 |

- **Its model closes where P1b does not.** It closed every step of long-hydrogen-outage and header-in-balance. Over all cases it closed 183 of 189 steps and named 2,475 of 2,511 flow valve states and 547 of 556 pressure valve states as the step ended.
- **Its steps are not yet right.** With the model on every step, flows end 6 % or more off in 17 of 28 cases, up to 100 %. Where it steps in for header-spillback-opens, the spillback stays shut, the header stays at 156 bar instead of 160, and a supply fills the gap. On valves-in-turn it is right within 1 % of the largest flow.
- **Its error bound does not carry over.** Its review has the vessels within 0.7 % at every 4th step, on 19 jobs. Here two cases fail and five pass 1 % in a vessel's pressure; one of the five, a small vessel, ends at half its pressure.
- **What grows with the plant.** Its finding that an unconnected copy makes a plant dearer is reproduced to the last digit (island 4514: 64,875 calls alone, 806,250 with one copy). P1b cures most of it: 66,041, 146,902 and 355,128 calls for 1, 2 and 4 copies, no failed pass; today's solver takes 1,655,822 for 4. The last resort does not: 806,260 from the third failure, 5,872,304 from the first.

**What follows.** The cure belongs outside the step, as its proposal S5 has it. S1, the booking (its package B) and the model are parts of S5 and are worth building. The last resort is a safety net and removes no rule. Started only at exhaustion it changes none of the 29 cases. Before its package C: a trial of S5 with the vessels' response in the model, on these cases.

## 4. The other proposals

**P2. A new line holds nitrogen at 1 atm.** *Expected:* a line just built is full of air or inert gas. *Now:* it is a placeholder with a pressure nobody set, and 20 places in 9 engine classes ask for it [M]. `NETWORK_FAULTS_REVIEW.md` section 24 calls three of its cures "three patches of one gap". *Proposal:* book the nitrogen as a `MINT` when the line is laid, 22 g for 1 m of 150 mm line [C]. The first flow pushes it out as any gas. **Refuted as written:** the check of P1b took new lines this way, and a pump that starts into one cost 12 times more than with the line taking what reaches it (section 3). It would also change the `AGENTS.md` rule (filled when flow first reaches it), and a little nitrogen reaches each unit at its first start.

**P3. Laws read the current trial, not the step's start.** The heat curve (N9/14), the pump suction (N34, 37), the static column (N39), the valve's density (N41) and the gas share (COL16) were each cured by hand. *Proposal:* one rule for the code: a law reads the trial point, and a value from the step's start is named as such, with its reason. The static column is the hard case: a line can have two valid answers (section 3).

**P4. A fitting's phases from a flash inside its equation.** A fitting has no level and no phase ports, so its phases are a result of pressure, heat content and composition. The solver would no longer choose them. It removes six answers and gap C at fittings. With a real volume such a flash makes the fitting's pressure fall as more flows in (section 3); with P1b's spring it should not [?]. The cost is a flash per trial at each two-phase fitting. Vessels keep their phase rows.

**P5. One booking for all ports.** *Now [R]:* `UnitCut` (545 lines) serves tower and check valve, and through `LoggedUnitCut` (550) boiler, desalter, reactor, purifier and tank. `ColumnOperation` (3,335 lines) has its own plan, outlet law (`giveRate` beside `UnitCut.outflow`) and booking. If a line takes more than an account holds, the column owes it and pays later (COL13); every other unit booked it as minted, so the ledger closed and the world had gained material. *Proposal:* the debt moves into `UnitCut`, then the column's line side moves onto `LoggedUnitCut`.

*First step, built 2026-12-30.*

- **One record, `AccountDebt`** (moles, their energy, tags), replaces `ColumnUnit.Owed` and stands beside every unit's account (`DesalterUnit.Held.owed`). The column's arithmetic moved into it unchanged.
- **One rule:** what a line or a cycle takes beyond an account is owed, at the energy it left with. Whatever comes in next pays it first: a cycle's credit, an inlet's flow, a back flow, or a tower's transfer. `UnitCut.settle` and `shifted` end in the same `paid`.
- **Why not an account below 0:** a tank's contents and a check valve's stock are flashed as real fluid, and `ColumnCycle.Account` refuses it.
- **A unit that is removed** books what it held less what it owed, in one place for all kinds (`WorldTopologyLedger.leave`).
- **Saved** as an appended field, written only where something is owed. An older save reads as owing nothing.
- **An account as of an earlier tick** (`LoggedUnitCut.asOf`) leaves the debt out, so an outlet's law does not count it as stock.
- **It happens in ordinary runs [M].** In `ColumnRunTest` a boiler's blowdown takes 8.2e-5 mol of water more than the account's 1.05e-3 mol; an older run of the same test logs the same. The minted water then hid the next one, 1.9e-5 mol, which is now logged too. Why the line passes more than its plan's account holds is not traced [?].
- *Not covered:* a batch still does not use `UnitCut`. It logs an overdraw and books neither a mint nor a debt [R]. A void's back flow into its island and a reactor's rounding are still minted.

**P6. Scaling, after P1b.** Measure passes, state calls and share of the limit on the joined world again. Then decide on more cuts, a limit counted in work and not in seconds, and a step size per part of the network. `CheckLaw`'s three figures (twice the line's loss, two cycles' rise, 0.4 a cycle) are not derived; P1b may make the cut unnecessary at small plants [?].

**P7. A replay set. Built 2026-12-30.** Every fault of section 1 was found in plant runs of hours. Now `HeldJobCasesTest` solves 22 of the jobs that held those plants again in 19 s (one class of `holdGates`), and [`tools/held-job-cases/`](../../tools/held-job-cases/README.md) cuts a case from a save, solves any case with any solver classes and holds 7 dear ones.

- *A case is text* (`SolverJobText`): the solver's own job, compounds and fields by name, numbers to the bit. It does not depend on the save's format. The four captures of `HeldIslandCapturesTest` do, and were stepped four times in December; they stay, for they test the reload and the dispatch too.
- *Each case checks* that the interval is solved, for at most half as much work again as now, that no flow valve passes more than its set or backward, no supply takes and no sink gives, and, where the record has a number, that number. wash-pump-line-fills gives the 0.489 kg/s at 0.69 bar of section 37 of the faults' record.
- *Not built: flow valves in the campaign's watch seeds.* The option was run once, on 2026-12-08: 200 of 200 seeds clean, and 3 valve state changes in 23,388 passes ([STEP0_COUNT_REVIEW.md](../2026-12-08-valve-law/STEP0_COUNT_REVIEW.md)). It does not reach what broke the plants; the cases do.

## 5. Still open at 0.47.0, and what would reach it

| Open item | Proposal |
|---|---|
| valves-in-turn: the hydrogen network of joined run 5 is not solved within 3 million state calls (N9); it takes 3,218,000 | New as a finding: dear, not without an answer. P1b and the second look's model solve it |
| 46 of 72 small made-up pump legs hold | P1b [?]; not in the check |
| 12 of 336 small headers refuse steps | P1b [?]; not in the check |
| A valve behind a filling fitting may pass over its set | P1b, P2 [?] |
| A header whose only outlet is a spillback cycles (N9) | P1b [?]; no case |
| `openFailedRegulators` is still reached | P1b deletes it |
| A failed split still accepts a point without its gas (N2) | P4 |
| A drum full of liquid whose gas line takes liquid holds (N23) | Not reached; a vessel rule |
| A batch still's overdraw is made from nothing and booked nowhere [R] | New as a finding. P5's debt, once the still books through it; never seen |
| A boiler's blowdown passes a trace (8e-5 mol) more than its account holds | New, found by P5. Owed and paid now; its cause is not traced |
| `CheckLaw`'s three figures are not derived | P6 |
| T-402 asks a new solve every 600 ticks | Not reached. The column asks on a mean over cycles; its own small task |
| A drive's speed is one interval behind its fluid | Not reached; unit lag |
| A loop through a machine without a cooler heats without end | Not reached: right physics without a trip |
| Bed pressure drop in the step; hotter column start | Approved, not built |
| Two networks' answers depend on the step size: bottoms-pump-starts spills 0 or 27 kg, cracker-loop-start passes 6.6 or 1.9 kg (section 3) | New, found by the check. The step control does not see it |
| exchanger-valve-first-oil has two valid answers, chosen by the start's flow direction (section 3) | New. P3 |

## 6. The saves

All git-ignored, in other worktrees. The cases of P7 are cut from them and do not need them any more. They are of use for more cases: `run/review-world/holds` alone has some 700 saves, of which about 40 were used or tried.

**Load as held or running jobs at 0.47.0 [M]:**

| Folder (under `.claude/worktrees/`) | Size | Saves |
|---|---|---|
| `boiler-merge-prep-b4b03b/run/review-world` with `holds` | 1.4 GB | 38 |
| `determined-bhabha-7db0eb/tmp/loop-holds` | 200 MB | 19 |
| `boiler-merge-prep-b4b03b/tmp/c6a` | hold8: 15 MB | 9 |
| `determined-bhabha-7db0eb/tmp/t402` | 104 MB | 1 |
| `boiler-merge-prep-b4b03b/tmp/u400-held` | 1.4 MB | 1 |

**Older, in state format 61.** They load as jobs on a build of their own day: commit `516abcb4d` for `u800-hold` (53 of 53), `82e5e39ee` for `joined-singular` and the two outages (19 of the 82 saves tried) [M]. The tool's README says how.

| Folder (under `.claude/worktrees/`) | Size |
|---|---|
| `boiler-merge-prep-b4b03b/tmp/u800-hold` | 306 MB |
| `boiler-merge-prep-b4b03b/tmp/joined-singular` | 89 MB |
| `boiler-merge-prep-b4b03b/tmp/h2-low` | 467 MB |
| `boiler-merge-prep-b4b03b/tmp/hydrogen-unit` | 508 MB |
| `boiler-merge-prep-b4b03b/tmp/u400-feed-outage` | 8.8 MB |
| `boiler-merge-prep-b4b03b/tmp/u500-hydrogen-outage` | 5.7 MB |
| `determined-bhabha-7db0eb/tmp/u400-hold` | 9.4 MB |
