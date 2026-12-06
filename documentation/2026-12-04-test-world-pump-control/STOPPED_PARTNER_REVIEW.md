# Island 1808 with its exchanger's partner side not moving

Branch `claude/lucid-haibt-8f7aea` (from `main` 0.39.2 with `claude/feed-stop-holds-361e09` merged in). Status: diagnosed and traced (section 6, owner's F0); G2' built and its evidence complete (section 7), not merged; decision messages sent to the parent thread on 2026-12-06. Labels: measured (a printed line of the replay), read (the code), candidate (not shown).

## Summary

- **Expected.** Island 1808 is the test world's fired heater: crude at 14.2 bar and 395 K through the feed valve (pipe 0, regulating at 63.40 kg/s in this job: the target the balance prescribes, section 6), the coil exchanger's crude side (pipe `…888`, junction 16 to −714, 1 518.75 m², 8 cells), two coil passes to 638 K, and an open valve (pipe 10) from junction 30 into the column's feed, a void at 2.709 bar. The exchanger's other side is island 1796: 4.41 kg/s at 541.3 K and 96.5 kPa. With that side stopped, still or absent, the exchanger moves no heat (a stagnant partner gives at most its small stock, and the wall holds none). The heater must still solve: feed 161 kg/s, coils firing to 638 K or up to their duty, every pressure above the column's 2.71 bar, flow forward. The step-start states as printed (tick 8 200; the junctions' placeholder flags were not printed) hold the crude at 394.8 to 395.2 K past the exchanger. So, with the partner stopped, the expected slice carries that state on, and the crude is not cooler than it was. The state is representable on plain physics: a heater on unheated crude.
- **What the relay gave (measured).** With any partner that does not move, the side is planned inactive: `active=0`, give-back 0, no UA, so its heat is 0. That is the physics above. A still partner (flow 0), a stopped one, an absent one, and an absent one with no transit due all give the same plan. All four hold at exactly 112.38990189234026, the feed-stop thread's figure. The stopped flag, the partner read and the transit due play no part. Only "this side moves no heat" matters.
- **What passes (measured, read).** With the live read, the island commits (2 substeps, 9 s). But the side is planned `active=1` against a flat wall at the partner's inlet temperature, 541.28 K. It is a re-formed island with no carried flows, so `couple` gets no flows: `PassiveIntervalSolver.solve` line 150, `carriedFlows` null. `ExchangerRelay.controlled` then puts the wall at the other side's inlet (lines 518 to 534). For the 9 s slice the crude meets a 541 K wall over 1 518.75 m² while the partner carries 4.41 kg/s. That is the passing case, and it is not the physics (S1 below).
- **Where it fails (measured).** In the case with no heat, every step attempt fails the same way at every size from 4 s down to 7.6e-6 s (20 halvings), then "Substep refinement exhausted" holds the island. Each attempt's last pass (pass 5, 540 unknowns) stalls in its line search with the same iterate:
  - The worst row is junction 30's continuity row (`PhaseLayout.junctionRows`: the mixing rows, then net mass flow in kg/s). It holds 116.8 kg/s at 4 s and 112.39 kg/s at 7.6e-6 s; nothing else is above 8.5.
  - The outlet valve, pipe 10, runs backwards out of the void: its law flow is −3 233 to −3 285 kg/s. By arithmetic on the printed flows, it delivers only about 40.4 kg/s. Junction 1133's row checks the sign convention: 41.74 + 21.71 − 71.99 = −8.54, its printed residual. Junction 30 receives 71.99 from pipe 9, so 112.39 − 71.99 = 40.40 kg/s comes from the void; in case B, 186.47 − 146.12 = 40.35. The transported flow is saturated (law flow about 80 times it; the cap's value was not printed), so the row is flat in that unknown and the Newton cannot pull it back.
  - The feed valve passes its target, 63.40 kg/s. Every junction pressure has fallen to 1.28 to 2.08 bar, under the void's 2.709 bar. At the slice start they were 2.72 bar at junction 30 and up to 14.3 bar at junction 13.
  - The residual does not fall as the step shrinks, so smaller steps cannot help: the pass's layout and start land on a branch with no root. The case cut without island 1796 fails the same way (pass 5, junction 30's continuity row at 186.47, pipe 10 at −1 864 kg/s). Its figure differs because the cut changed the desalter's nozzle logs (section 10.5 of `HOLD_2056_REVIEW.md` gives 186.47 for empty logs).
- **Before the step (measured, read).** The cold rate seed (`PassiveIntervalSolver.coldRateSeed`, `PassiveStepSolver.portRate`, a 1 s rate solve) fails in both cases: at pass 1 here, at pass 2 in the passing case. So each step attempt starts from the balance (`BalanceStart`), not from a rate point. Whether that balance converged in the inactive case, and what passes 0 to 4 changed, was not printed (the one replay is spent).
- **Guard or capability limit?** Neither. Each failure is already a rejected trial step (a line-search stall, then a halving); the hold comes from refinement exhaustion. No capability limit is involved: the model represents this state, since the committed start is that state. By AGENTS.md this must not hold. It is a solver defect of the heater island: its last pass's iterate drives the void the forbidden way, and the pass loop has no route out of that (how the passes get there was not printed). It is not a defect of the exchanger relay.
- **The trace (section 6, measured).** In every step attempt the pass loop goes as follows:
  - The open pass converges at 674 kg/s. Pipe 10 transports 674 kg/s on a law flow of 6 686 kg/s, deep on its saturated plateau.
  - The feed valve turns to regulating (63.40 kg/s), and the regulated balance does not converge (residual 26.88).
  - So the regulated pass starts from the open pass's own flows (`PassiveStepSolver.solve` lines 823 to 843): ten times the target, pipe 10 on its plateau. The Newton step to 63 kg/s crosses zero and lands at −3 285 kg/s. The code's own comment there warns of exactly this.
  - The pass fails and its seeds are folded; the next pass fails; the regulator is opened (once per solve); the open pass converges again, and the same regulated start fails twice more. Then the solve throws.
  - The live case takes the same path; its regulated pass converges at the second try, from 567 kg/s. The start there is marginal, not sound.
  - The tie rule did not fire: the unconverged balance read pipe 10 as both columns driving back, and its law flows were not used.
  - The fix the trace points to is option G1 or G2 (section 6.3). F1 and F2 are withdrawn.
- **Fix options before the trace** (section 3, superseded by section 6.3). F0: one traced replay to decide between F1 and F2 (recommended first). F1: the pass loop's failure branch restarts a boundary connection that a failed iterate drives the forbidden way. F2: the start stage, if the balance did not converge. Not proposed: any change to the stopped read in `ExchangerRelay` or `ExchangerCoupling`, whose plan is already physical. S1 (the passing case's 541 K wall) is a separate finding and waits for F1 or F2: making it physical would likely turn the live case into this hold too (candidate).

## 1. The replay (measured)

One run, `tools/load-hold/StoppedPartnerScratchTest.java` with the temporary `tools/load-hold/stall-report.patch` on `PassiveStepSolver` (reverted before the commit). `./gradlew --offline test --tests …StoppedPartnerScratchTest --max-workers=4`, no other Gradle run active. Lines in the worktree's `tmp/stopped-partner/scratch1.txt`.

| Case | Read of the crude side (pipe `…888`) | Plan | Outcome of the retry (slice 8 200 to 8 245, 9 s) |
|---|---|---|---|
| A, the capture as is | partner 541.34 K, 96.52 kPa, 4.413 kg/s, not stopped, due 0 | active 1, flat wall 541.28 K | commits, 2 accepted, 0 rejected |
| B, cut without island 1796 | no partner, stopped | active 0, no heat | HELD, pass 5, residual 186.46623115728556 |
| A, partner still (flow 0) | partner, not stopped, flow 0 | active 0, no heat | HELD, pass 5, 112.38990189234026 |
| A, partner stopped | partner, stopped | active 0, no heat | HELD, pass 5, 112.38990189234026 |
| A, partner absent | none, stopped, due as A | active 0, no heat | HELD, pass 5, 112.38990189234026 |
| A, absent, no due | none, stopped, due 0 | active 0, no heat | HELD, pass 5, 112.38990189234026 |

The island's other coupled side, pipe `…891` (junction 13 to −713, 300 m², partner 14 in no island), reads stopped and is inactive in every case.

### 1.1 The stalled iterate of "partner still" at the smallest step, 7.6e-6 s (measured)

| Item | Slice start | Stalled iterate |
|---|---|---|
| Junction 30's continuity row (node 7) | | 112.39 kg/s |
| Junction 1133's continuity row (node 9) | | 8.54 kg/s |
| Pipe 0, feed valve (generator to junction 13) | regulating at 63.40 kg/s (section 6) | 63.40 kg/s |
| Pipe 10, outlet valve (junction 30 to the void) | forward | law flow −3 284.6 kg/s |
| Pipe 9, junction 30 to 1133 | forward | −72.0 kg/s |
| Junction 13 (feed side) | 14.30 bar, 394.9 K | 1.87 bar |
| Junction 30 (heater outlet) | 2.721 bar, 634.9 K | 1.280 bar, 627.5 K |
| Void 1760 (column feed) | 2.709 bar, 638.15 K | fixed |

The same row is worst at every step size, with pipe 10 between −3 233 and −3 285 kg/s and the feed valve at 63.40 kg/s.

## 2. Where in the code (read)

- `ExchangerCoupling.reads` (lines 192 to 210): a partner island that is held, phase-parked or suspended, or absent, is read `stopped`. A still partner is read with its flow, 0.
- `PassiveStepSolver.couple` (from line 1861) plans each coupled side with `ExchangerRelay.plan` (lines 451 to 465). `moving` is false for a stopped or still partner, so `controlled` sets `active=0` (line 521) and the side moves no heat. The give-back needs a partner read and a transit due; here the due is 0. In the step, `HeatSide.heat` (lines 77 to 88) is then `mass × giveBack = 0`, and `StepEquations.sideHeat` reads that.
- With no carried flows, `couple` plans at flow 0 (`PassiveIntervalSolver` line 150). In a moving case `controlled` then stands the wall at the other side's inlet with `active=1` (line 524): the 541 K wall of case A.
- The pass loop: `PassiveStepSolver.solve`, failure branch lines 666 to 723 (the `catch` at 666, the throw at 722). It tries a pump's cavitation, a rigid vessel's flash, a vessel running dry, a starved regulator, a refuted proposal, folds, drained seeds, bubble flashes and an open failed regulator. None of these addresses a failed iterate that draws from a void. A forbidden direction is handled only at a converged point (lines 802 to 819): `OneWayClosures.allowedRestart` once, then `closeBoundary`. A failed iterate is deliberately not read as evidence for junction donors or phases (the comment from line 688: decisions D28 A' and D39).
- Refinement: `PassiveIntervalSolver.solve` lines 434 to 459. Twenty consecutive rejections exhaust it, with one junction-crystal settle per start time, and the island holds.

## 3. Fix options before the trace (superseded by section 6.3)

| Option | Stage | What | Rests on | Risk |
|---|---|---|---|---|
| F0 (recommended first) | none: measurement | One traced replay of "partner still". Per pass: the start's source (balance converged or not, form A's branch or the unconverged one), the modes, what failed, what the chain changed, and where pipe 10 first runs backwards. About 4 minutes, one Gradle run at 4 workers. The patch above prints only at the final throw; the per-pass lines (start source, balance converged, modes, each pass's change) need prints added to it first. It decides between F1 and F2. | nothing | none |
| F1 | pass loop, `PassiveStepSolver.solve` failure branch (lines 666 to 723) | A failed iterate whose flow at a void or generator end runs the forbidden way gets the restart a converged point gets: the pass is solved again from the same seeds with that connection started at its own law's flow on the step-start states in the allowed direction (`OneWayClosures.allowedRestart`), once per connection per solve. No closure from a failed iterate. | Reads a failed iterate as evidence of a direction, which D28 A' and D39 refuse for junction donors and phases. The physics forces that a void at 2.709 bar is not a source here, but not that the iterate's direction means anything. | Without the close it adds at most one pass per boundary connection per solve. If the restarted pass falls back to the same branch, it still holds. |
| F2 | start, `BalanceStart.balanceStart` and `StartSeeds.startPoint` | If F0 shows the balance did not converge, the start comes from its unconverged branch (each connection's law on the restated ends; form A covers only a converged balance). Then the fix belongs where form A went: a start that states a coherent forward point for an island whose only boundary sinks are voids. | depends on F0 | moves the starts of other islands that take the unconverged branch: a campaign item |

Not proposed: a change to the stopped read (its plan already moves no heat, which is the physics), a hold, or a special case for a heater.

## 4. Findings beside the task

- **S1 (read; heat not printed; candidate effect).** The first slice of a re-formed island plans a coupled side with no carried flows at flow 0. `controlled` then stands the wall at the other side's inlet with `active=1`, a thermostat at 541.28 K over 1 518.75 m² for the whole slice, whatever the partner carries.
  - Estimate, assuming U = 300 W/m²K and crude cp = 2.5 kJ/kgK: UA 456 kW/K, NTU 1.2 at 155 kg/s, so about 39 MW into the crude.
  - What the partner can give: 4.41 kg/s from 541 K to 395 K with a full condensation of 300 kJ/kg is about 3 MW.
  - The transit books the difference against the partner afterwards; energy stays exact, the transient is wrong.
  - The stage is `ExchangerRelay.plan`/`controlled`, or `couple`'s flows: `plan` already takes the rate flows for fired coils (lines 361 to 365), but here that rate solve failed. It waits for F1 or F2, because it is what lets case A pass.
- **S2 (measured).** The cold rate seed's 1 s rate solve fails in both cases (pass 1 here, pass 2 in case A), so the heater's fired coils and the exchanger plan without start flows. Not traced.

- **Contrast (read, not measured).** `HOLD_2056_REVIEW.md` section 10.1 lists owner-1801's partner island 1792 as steady with no flow, and that gate commits. A still partner plans the side inactive, so the same heater design solves with no exchanger heat there. That points at 1808's re-formed start, not at the inactive side itself.

## 5. Tests

None run beyond the replay; no production code changed. The replay is the batch's one diagnostic run of this case (measurement rules: a held case is replayed once).

## 6. The trace (owner: F0, 2026-12-06; measured)

One Gradle run (`--max-workers=4`, beside one other Gradle run, no dev client) of A's job with the partner still (flow 0), traced pass by pass, then A's own read as a contrast in the same run. The patch is `tools/load-hold/stall-report.patch` (prints in `PassiveStepSolver`, `StepEquations`, `StartSeeds` and `BalanceStart`), removed after the run. The still case held again at 112.38990189234026. Lines in the worktree's `tmp/stopped-partner/trace2.txt`.

### 6.1 The pass sequence of each step attempt (still partner; identical in all 20 attempts, 4 s down to 7.6e-6 s)

| Pass | Modes (pipe 0 / pipe 10) | Start | Outcome |
|---|---|---|---|
| balance | open / open | | converged (residual 1.5e-4, 11 iterations). Law flows: pipe 0 702.8 kg/s, pipe 10 758.6 kg/s. Pipe 10's balance columns 29.2/1.43 kg/m³, the restated columns 15.7/15.7 (the void may not donate) |
| 0 | open / open | the balance's law flows | converged: 674.0 kg/s transported; pipe 10's law flow 6 685.7 kg/s. Device change: pipe 0 to regulating |
| regulated balance | regulating / open | | not converged (residual 26.88, 4 iterations, 3 sweeps). Pipe 0 prescribed 63.40 kg/s. Pipe 10 in its last iterate: 2.7026 bar against the void's 2.7093, both columns driving back (not the tie), law −125 kg/s, unused |
| 1 | regulating / open | the open pass's own flows (carried point): pipe 0 674.0, pipe 10 6 685.7 kg/s | line search stalled at 59.81; seeds folded (1 node) |
| 2 | regulating / open | the same carried flows | stalled at 116.78; the failed regulator opened (`openFailedRegulators`, once per solve) |
| 3 | open / open | carried flows | converged as pass 0; device change: pipe 0 to regulating; the regulated balance again not converged |
| 4, 5 | regulating / open | the open pass's own flows (674.6, 6 695.9 kg/s) | stalled at 59.88, seeds folded; stalled at 116.81, no route left: the solve throws |

Before the step, the 1 s rate solve (also from a converged open balance) fails at passes 0 and 1, in every attempt (S2).

### 6.2 The contrast: the live read (541 K wall)

The live case runs the same sequence:
- The open balance converges; pass 0 converges at 566.7 kg/s, with pipe 10's law flow at 4 585.7 kg/s.
- The regulated balance does not converge (residual 34.03; pipe 10 law −1 772 kg/s, unused).
- Pass 1 fails from the carried open flows; seeds folded.
- Pass 2 converges at 63.40 kg/s everywhere in series. Passes 3 to 5 settle phases; the slice commits.

So both cases rest on the same start: the regulated pass starting from the open pass's flows, about 9 to 10 times the target, with the outlet valve's law flow 8 to 10 times its transported flow. The live case got through once from there, and the still case did not in three tries.

### 6.3 What it points to (for the owner)

The defect is at the hand-over from the open pass to regulation: `PassiveStepSolver.solve` lines 823 to 843, and the regulated balance it calls (`BalanceStart.balanceStart`). The code's comment there names this failure: a choked line's law flow on the saturated plateau, where the full Newton step to the target crosses zero and lands further out. The fallback to the open pass's own flows, taken when the regulated balance does not converge (VALVE_HOLD_TRACE.md option C3), is what reaches it here. Physics: with the feed held at 63.40 kg/s, every connection in series carries 63.40 kg/s. The heater line stands just above the column's 2.709 bar, and the outlet valve's drop is about (63.4/758.6)² × 1.2 kPa ≈ 8 Pa. The live case's converged point is that state.

| Option | Stage | What | Rests on | Risk |
|---|---|---|---|---|
| G1 (preferred, needs one more look) | start: `BalanceStart.balanceStart` / `BalanceNet.solve` on the regulated modes | Make the regulated balance converge on this island: it stopped after 4 iterations and 3 sweeps at residual 26.88. Then the regulated pass takes the balance's flows, the path the code means for this change. Why it stops was not printed (`BalanceNet.solve`'s exit: a singular step, the hull clamp, or the damped search); one traced run of the balance alone would say it. | nothing new: the balance's own job | moves the start of every island whose regulated balance now converges: a campaign item |
| G2 | pass loop, the fallback in lines 836 to 843 | When the regulated balance does not converge, start the regulated pass from the open pass's flows with each saturated law flow brought back to the law flow that carries its transported flow (`PassiveStepSolver.unsaturated`, as `StepEquations.buildInitial` already does for a job's carried stand-in). Pipe 10 would start near 674 kg/s on its law, not at 6 686, off the plateau. | the open pass's transported flows as the start, which C3 already takes; only the plateau is removed | the start is still 10 times the target; a still smaller step to it may need G2 with the series flows scaled to the target, an assumption the physics does not force for parallel branches (owner option) |

Withdrawn by the trace: F1 (the iterate's reversed void flow is the plateau's overshoot, not a direction worth restarting) and F2 as the tie rule (it did not fire, and the unconverged balance's flows were not used). S1 stands, and still waits: the live case passes only marginally.

## 7. G2' built (owner: "G2 now, G1 if needed", 2026-12-06)

Commit `1f14ed818`. G2 as first written (each law flow brought back through `unsaturated`) was not built. At the choked outlet valve, 1 − (q/cap)⁸ = 1.07e-8 is under the inverse's floor, so it gives 3 790 kg/s (5.62 caps). The slope there is 1.8e-7, still on the plateau. On every other connection it returns the law flow the open pass already had. The parent chose G2' instead.

### 7.1 The change

- `PassiveStepSolver.offPlateau(law, transported)`: after a flow valve's change to regulation, each connection whose law flow stands past its cap starts the regulated pass at its transported flow; every other connection keeps its law flow. **A start value only.**
- Under `saturated` (q = q_law (1 + (q_law/cap)⁸)^(−1/8)), a law flow stands past its cap exactly where it exceeds its transported flow 2^(1/8) times (`PAST_CAP`), so the rule needs no cap.
- Where it applies:
  - The regulated balance did not converge (C3): the open pass's own flows, in the carried point and in `changedArrivals`.
  - The regulated balance converged: its law flows. Can those stand on the plateau? Yes (read). `BalanceNet.lawFlow` is the inversion's root before the cap (form A, `2b0903dd3`), so a choked connection's law flow can lie far past its cap. In series with the regulated valve a line carries the target, under its cap; a choked parallel branch or another outlet need not. So the same rule applies there. `BalanceStart.Start` now carries each connection's transported flow (`BalanceNet.flow`), and the law flow itself where the balance did not converge, the connection is suction-limited or the balance closed it.
- No helper is shared with `StepEquations.buildInitial`. That code turns a committed transported flow into the law flow that carries it, the inverse of the saturation. This rule turns a law flow on the plateau into a start under the cap. They are different operations: the inverse at the cap gives 5.62 caps.
- Not changed: the solve's entry balance (form A) and every other device change.

### 7.2 Evidence (measured)

1. **Unit test** `OffPlateauStartTest` (`test`), on 1808's numbers. The choked line (law 6 685.69, cap 674.02, transported 674.02, slope 1.1e-9) starts at 674.02, which carries 618.08 kg/s at a slope of 0.46. A reverse flow past its cap starts at its transported flow. A saturated line under its cap, an unsaturated line and a closed one keep their law flows to the bit. The 2^(1/8) test agrees with the cap at 0.5, 0.99, 1.01, 2 and 10 caps. A flow valve whose regulated balance fails cannot be built in a unit test without the 1808 island, so the island case is a hold gate instead (item 4).
2. **The 1808 replay with the still partner** (one run, temporary prints): the retry commits, 2 substeps accepted and 0 rejected, 9 s (before: HELD, 112.38990189234026). G2' moved one connection, pipe 10: law flow 6 685.69 to 674.02 kg/s, transported start 674 to 618 kg/s. No other connection's start moved. Pass sequence: the open pass converges; the regulated pass fails at 86.60; seeds are folded; the next pass converges.
3. **The live case (541 K wall)** also commits (2/0). Its first regulated pass still fails, at 82.36 (before: 359.91). After the fold, the next pass converges, as before. So G2' does not make the live case converge on the first try. Only pipe 10 moved there too (4 585.70 to 566.69 kg/s).
4. **Hold gate** `HeldIslandCapturesTest.heaterSolvesWithItsExchangerPartnerStopped`. The capture is `fluid/held/run1-1808-stopped` (2 288 + 12 413 bytes), 1808 cut without island 1796, so the partner read is stopped. Before G2' this cut held (section 1: 186.47). Now the retry commits. The crude side moves no heat (0 J). The feed runs at the valve's target in this cut, 155.21 kg/s: the cut desalter's plan read back on its logs as cut (the whole world's: 63.40). Both coils run forward. 4 tests in the class, 0 failed; the new case costs 5.7 s.
5. **Selection** (`affected.mjs select --since 6128045e4..HEAD`, after `testClasses`; `test` 603 picks, `holdGates` 39, `equipmentGates` 2, `fluidSolverRegression`):
   - `test`: 4 900 tests, 2 failed, neither this change's. `LanguageFilesTest` waits for the translation commit (AGENTS.md). `LayeringTest` fails on `science/machine/ElectricStore.java:79`, which reads `science.fluid.SimulationTime`: commit `82d1fdb3b`, on `main`.
   - `holdGates`: 145 tests. The one failure was the new gate's first feed check (63.40 against the cut's 155.21), corrected and run again by name (4 of 4 pass).
   - `equipmentGates`: 419 tests, 3 failed. All are known left-out failures (`left-out.txt`: K1, K2 since 2026-11-23): `CrossflowEquipmentTest.constructorCorpusKeepsBuiltAndDormantConfigurations`, and `ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed` and `everyNozzleLeavesAFreeBlockForItsPipe`.
6. **chain-100 exact:** 40 differences at round-off. The largest are moles 3.929e-15 relative (node 50, moles[15], 11.303629404655327 to 11.303629404655283), temperature 1.705e-13 K (node 6) and flow 4.218e-12 relative (pipe 13, 6.0e-15 kg/s against a controller allowance of 3.1e-8). These are the same 40 values and the same maxima `FEED_STOP_REVIEW.md` section 10 records for form A (`2b0903dd3`), whose reference was not captured again. So no reference moved by G2' (bound: identical maxima to all printed digits).
7. **Rule breach (measured):** the by-name rerun of item 5 (11 s, 4 workers) started while two other Gradle runs were active (worktrees `pump-bores-328ba2` and `codex-equip-base-scratch`, each with a fluid GameTest server; no dev client). The count was taken beside the run instead of before it. Three runs overlapped for those 11 s.

8. **200-seed comparison** (`rules/measurement.md` quick check: four campaign calls, seeds 1-200, 4 threads, one after the other; today's form at `6128045e4` in the scratch worktree `g2-base-scratch`, G2' at `320757c6a`):

   | Distribution | Today's form, clean | G2', clean | Counters | Seed lines |
   |---|---|---|---|---|
   | cold random | 200 of 200 | 200 of 200 | identical | identical |
   | bundled random | 200 of 200 | 200 of 200 | identical | identical |
   | bundled defaults | 200 of 200 | 200 of 200 | identical | identical |
   | coking random | 199 of 200 | 199 of 200 | identical | identical |

   The one hold is coking seed 6 in both forms, class E1 (interval-start rate pass does not converge). Seed 6 is on the coking watch list already. The counters (Newton solves and iterations, Jacobian builds, step attempts) agree to the last digit in all four runs, and so does every seed line except its time. So G2' changed no result in these 800 seeds (measured). Candidate, not shown (the campaign prints no balance counters): no regulated pass start in them had a law flow past its cap. No seed refused a step (refused=0 in every report). G2' is the chosen form: it fixes 1808 and changes no result of these 800 seeds.
9. **Watch-list campaign for G2'** (`lane.sh head campaign` at `320757c6a`, 8 workers, the only Gradle run on the machine, no dev client): cold random 16 clean of 18 (holds 226, 514), bundled random 14 of 14, bundled defaults not run (no watch seed), coking random 30 of 36 (holds 6, 246, 279, 431, 621, 908). The campaign stored for this line of commits (`control-perf-e9de6c`, `tmp/merge-lane-1808/head`, reports of 17:29 to 17:33; read: that worktree's HEAD now is `f1e411d1b`, and `src/main`, `src/test` and the harness folders do not differ between it and today's form, `6128045e4`) has the same holds, the same seed lines except their times and the same counters to the last digit in all three runs. So G2' moves no watched seed. Every holding seed is on the watch list already; the list does not change. The lane did not stamp the campaign (uncommitted documentation changes in the worktree while it ran), so a later lane on this branch takes it as due. Refusals: 0 in every report.

### 7.3 Result

G2' takes the regulated pass's start off the plateau after an unconverged regulated balance, and after a converged one. 1808 now commits with the partner still, stopped or live, and the new gate holds the stopped case. chain-100, the 800 seeds of the quick check and the watch list are unchanged against today's form. The pre-existing failures named in item 5 are not this change's. Nothing merged or pushed.
