# The hold of island 17039 and the standstill behind it

2026-12-31, on `9e7514d95` (0.47.3). Sections 1 to 8 are the diagnosis; section 9 is what was built the same day on the owner's word ("Build both"). World: the owner's reaction test world, save of 10:33:43 (online tick 45,500), its log, and its last save (10:46:16, tick 60,512).

Marks: **[M]** measured (a save, the log, a replay), **[R]** read in the code, **[C]** candidate, not proved.

## Summary

1. **A. The flash divides 0 by 0.** The sour water from one check valve carries 5.3e-317 mol of `crude_pc09`, far less than one molecule. In the phase split its share rounds to 0 in both phases, the split forms 0/0 = NaN, and the next evaluation refuses it as "Invalid composition". With that one number set to 0, the same job solves in 3 steps. [M]
2. **Where the number comes from.** The valve's stock is renewed every cycle, so a trace that no longer comes in falls 14-fold a cycle and never reaches 0. After 142 cycles more it left the range of normal doubles, at the tick of the hold. The network's own trace flush covers its vessels and fittings, not a unit's stock or port. [M, R]
3. **B. The engine did not stop; the plant waited for the held network.** A unit waits for a held network until six one-tick retries have failed. That was planned as 3,100 ticks and took 9,900 (10:21:14 to 10:29:29), because failed jobs lengthened the island's cadence from 100 to 280 ticks. At the save the plant had been released for four minutes and was catching up. [M, R]
4. **A second brake after the release.** With 17039 held, its four check valves shut. A column filled with sour water and stopped taking feed, the drum before it filled with liquid to 130 bar, and that network (17036) became very expensive to solve. Every network joined to it goes at its pace. [M; that the full drum is what makes it expensive: C]
5. **The retries do not starve the workers.** A retry holds one of up to 12 workers for 7 to 12 s, and 14 islands with no tie to the plant stood at the online tick all along. [M]
6. **The queued edit of tick 44,112 is not the player's.** The engine queued it to widen the compound list of a column's bottoms line. It waits because its island stood at 36,900. [M, R]
7. **Proposed:** a port gives no compound below 1e-24 of its stream, and the split gives an unrepresentable share to one phase (A); a hold that repeats itself exactly lets the plant run on at once, and failed jobs do not lengthen the cadence (B). Section 5 has the options.

## 1. What the plant should do

U-700's sour water drum takes the sour waters of the three hydroprocessing units and feeds the stripper.

| Quantity | Value | Mark |
|---|---|---|
| In, four lines | 2.76 + 1.47 + 0.72 + 0.97 = 5.92 kg/s at 318 to 323 K | [M] |
| Out, by the pump to the stripper | 4.46 kg/s | [M] |
| Drum | 2,936 kg in 7.95 m³ at 1.20 bar and 320.5 K, 37 % liquid; 500 s of its inflow | [M] |
| Heater, 320.5 to 372.8 K | 0.98 MW | computed |
| Gas to the pressure valve | about 0.001 kg/s | [M] |

Nothing here is hard: the drum fills slowly and its level control raises the pump. A trace of a residue cut in one of the waters changes nothing. One molecule is 1.7e-24 mol, so 5e-317 mol is nothing at all.

## 2. A: what the code did

The job was cut from the save (`tools/held-job-cases`; `SAME`) and fails as in the log: 20 refusals of the same kind, no step taken, 67,423 state calls [M].

- **The refused composition [M].** The refused arrays (the first two printed from each caller) have NaN in one entry, `crude_pc09`, and no negative entry. The amount before the split is 5.3e-317 mol in the check valve's stream and 3.0e-319 mol in the mixtures downstream. Both slots' mole numbers for it are exactly 0.
- **The step that makes it [R, M].** `ThreeSlotFlash.slotOutcome` shares each amount by `s.moles[k][i] / sum`. With all slots at 0 the sum is 0. `Math.min(rest, NaN)` is NaN, and the kernel's `normalizeInto` refuses it. `TwoPhaseFlash` has the same division, `v / (v + l)`, at lines 435 and 438 [R]; no job is known to have reached it with 0.
- **Who calls it [M].** 457 refusals in the job. 20 of them refuse the 20 steps: the phase check after a solved pass (`PhaseActiveSet.phaseCorrection`). 436 are flashes of what arrives at a fitting (`StartSeeds.arrivingPhases`) and one is the port's temperature from its enthalpy; the solver goes on without those. It is no tag pass, mixing row or heat side.
- **The source [M].** Port `-72057594037465470` is the downstream end of the check valve at -20, -59, -169 (unit 14452), a unit boundary on the sour water line from network 17036, one of the three hydroprocessing units.

| Stock of the valve, mol | tick 16,200 | tick 30,400 (the hold) |
|---|---|---|
| all | 1,312 | 6,034 (it went on filling) |
| `crude_pc02` | 3.5e-70 | 4.0e-232 |
| `crude_pc08` | 8.4e-88 | 9.7e-250 |
| `crude_pc09` | 4.6e-155 | 5.3e-317 |

Each falls by 162 decades in 142 cycles, 1.14 a cycle. A trace of 1e-3 mol gets there in about 270 cycles, 27,000 ticks or 23 minutes of play. Seven other cuts and carbon dioxide stood at 1e-232 to 1e-253; most were about 50 cycles behind.

- **Why no rule caught it [R].** `PassiveIntervalSolver.flushTraces` removes a compound under 1e-24 of its node, and skips every fixed node (`node.fixed()`), a port among them. `CheckCut` and `PortPlan` have no floor. 12 of the 29 compounds this port gives are below 1e-24 of its stream [M].
- **The other form of the hold [C].** "Interval substep limit", with 987 tiny steps taken, is the same refusal at the one-tick slice: each larger step is refused. The log gives no other reason; that form was not traced.

**Proof:** the case with that entry at 0 solves in 3 steps, none refused, 4,814 state calls. In at 8.09 kg/s, out at 6.91 kg/s, drum at 1.20 bar [M].

## 3. B: what the code did

Online ticks of the log's times are computed from the save (20 a second; the save's retry tick fixes the offset).

| Time | Online tick | What happened |
|---|---|---|
| 10:21:14 | 30,519 | 17039 holds from 30,400. The plant is 119 ticks behind, which is normal |
| 10:22:24 | 31,925 | First hold at the one-tick slice |
| 10:22:40 to 10:29:29 | 32,242 to 40,419 | Five more, each with the same numbers to the last digit |
| 10:29:29 | 40,419 | Sixth: the top of the ladder, and the chat notice. The units run past from here |
| 10:33:43 | 45,500 | The save: the plant at 36,700 to 37,028 |
| 10:36:21 | 48,661 | 17036 cut off by its work limit, 4.1 million state calls |
| 10:37:25 | 49,936 | 17036 holds at 39,700: "Newton workspace structure changed" |
| 10:46:16 | 60,554 | The game stops: 17036 at 39,733, the plant at 39,800 to 40,327 |

**The first brake: the rule that a unit waits [R].** Ruled 2026-12-29 (`HOLD_CONTAINMENT_PLAN.md`, section 3): a unit waits for a held network that is still retried, and runs past it once `unsolvable` is true, six failures in a row at one tick. Column 16801, the stripper, takes its feed from 17039, so it waited. Its bottoms water goes round to the washes of all three units, so they waited too. Only tanks and check valves run past at once.

- **Measured on the save, reloaded in the test harness (`EventPathWorld`):** 17039 starts a new ladder at tick 49,379 with its cadence of 280. From 49,501 to 59,739 the other 51 islands of the plant stand still between 36,900 and 37,300, and the 14 free ones stay at the online tick. The sixth one-tick failure comes at 59,739. One tick later the plant moves, and 100 ticks later it stands at up to 37,700. There it waits again, for one network at 37,100 (which one the run did not print) [M].
- **Why 9,900 ticks and not 3,100.** The ladder waits cadence × (1 + 2 + 4 + 8 + 16). `IslandClock.performanceSample` counts a failed job as load, so three slow failures lengthen the cadence by a quarter; it had gone from 100 to 280 [M, R].
- **The retries could not pass.** Six in a row report `advanced=0.0030105590820312094`, 987 taken, 37 refused [M]: the same inputs give the same answer.
- **Not proved from the game itself:** that the plant stood at about 30,500 until 10:29:29. No save lies between. The rule, the reload and the pace afterwards (about 6,300 ticks in the 5,081 of the last four minutes) say so.

**The second brake: 17036 [M].** What the save shows:

1. The four check valves on the sour waters stand shut (`voidFlow` 0): each valve's stock is full, since 17039 takes nothing.
2. Column 16774's sour water has nowhere to go. Its account holds 34,098.66 mol of 34,098.66 (24 cycles). The column takes no feed after tick 32,500.
3. Its feed line leaves network 17036. The low-pressure hot drum at -138, -55, -187 stands at 129.8 bar and full of liquid; at tick 16,100 it stood at 5.9 bar with 84 % vapour. The high-pressure cold drum's water has risen from 0.64 to 2.24 m³.
4. 17036's cadence is 400 ticks, so many of its jobs were slow. Two reasons it is slow were not separated [C]: the full drum, and the closed lines.

A job that is late is not held, so everything joined to it waits. When it does hold, each single tick that passes resets its ladder, so it never reaches the top: at the end of the log it stands at 39,733 and the plant within 600 ticks of it [M, R].

**Not the cause [M].** Workers: up to 12, and islands 16840, 16857 and 16858, not at rest, stand at 45,401 to 45,479. The round: it waits 2 s, then commits what is done. The retries: 7 to 12 s of one worker every 4 to 8 minutes.

**The queued edit [M, R].** Device 16808 is the bottoms port of column 16805. The edit has the same device and the same settings and only the next revision: it is `ColumnOperation.grow`, which recompiles a line for a compound its list lacks. The account holds 1.8e-18 mol of butene-1 and 2.7e-17 mol of isobutene in 180,000 mol. An edit applies when its islands reach its tick; 17026 stood at 36,900. A player's edit would wait in the same way.

## 4. What a restart does

The ladder is not saved. On loading, 17039 starts it again and the plant waits again; the reload above shows it. The world does not heal by itself, because the stock keeps its 5.3e-317 mol while its network is held.

## 5. Proposal

### A. Two changes, one in each stage at fault

**A1. The ports' plans: an outlet gives no compound below 1e-24 of its stream.** The compound stays in the account, so mass stays exact and nothing is booked as lost. The limit is the network's own (`TRACE_FLUSH_FRACTION`, owner 2026-09-27); it is the same rule, extended to where material enters a network. One place: `PortPlan`, which every column, still, cut unit and check valve makes. Its tags on a compound left out go with it.
- *Effect:* a stream changes by under 1e-24 of itself, below the last digit. 12 of 29 compounds leave this port's flashes. A washed-out trace stops falling near 1e-24 of the stock.
- *Removes:* the ever smaller traces in every network behind a port, and the need of the node flush to remove what ports bring.
- *Risk:* solver paths change where a list gets shorter, so results may move within the solver's tolerances.

**A2. The phase split: a compound whose share is 0 in every phase goes whole to one phase.** In `ThreeSlotFlash.slotOutcome` and in `TwoPhaseFlash` (435 to 439). This is a plain defect: the split must answer for every amount it accepts.

| Option | Holds the class of fault? | Cost |
|---|---|---|
| **1. A1 and A2 (recommended)** | Yes: no such trace enters, and the flash stands one that does | Two places |
| 2. A2 alone | This fault, yes. Networks go on carrying amounts down to 1e-323, and other divisions may meet them | Least change |
| 3. The trace leaves the stock and is booked as flushed | Yes | A saved fact is changed, and accounts need a new record |

The physics does not force A1's limit; 1e-24 is the owner's earlier value.

### B. How long a plant waits for a network that cannot be solved

| Option | The wait in this case | Against the ruling of 2026-12-29 |
|---|---|---|
| **1. A one-tick retry that ends exactly as the one before counts as the top of the ladder (recommended, with 2)** | about 1,720 ticks, 86 s | Keeps it: units wait while a retry can pass. Retries go on at the same pace |
| **2. A failed job is no load sample** | about 3,100 ticks and the failed solves' own time, at a cadence of 100, as planned | Keeps it |
| 3. Columns run past a held network at once, as tanks do | 0 | Changes it. A column's accounts cover 24 cycles; a held feed then reads as no feed |

Option 1 belongs in `IslandCoordinator.hold`. It takes the place of the phase hold's own "reproduced" test, which becomes one case of it. "Exactly" means the same accepted and refused steps and the same time reached, from the same committed state.

Neither option changes the second brake. It needs no rule of its own while A is fixed, but the network that suffered it showed two faults (section 6).

### Tests, when it is built

- The cut case (162 kB, `tmp/hold-17039/case/`) goes to `src/test/resources/fluid/jobs/` with a test in `HeldJobCasesTest`: solved, at most 7,300 state calls.
- A flash of water with 1e-317 mol of a residue cut: finite, each compound conserved.
- A check valve's stock washed for 400 cycles: no denormal given, mass exact.
- `IslandCoordinatorTest`: a repeated one-tick hold lets a unit run past at the second; failed jobs leave the cadence.

## 6. Found on the way, not followed

- **"Newton workspace structure changed"** held 17036 three times at tick 39,700. It is the solver's own check of its arrays (`SparseNewton.solve`), so a defect, not a state of the plant. The save before it (39,700) is not kept.
- **17036 at tick 39,712 and 39,733:** 6.4 million state calls and no step taken, at slices from 1.2 to 4.8 s. The last save holds it (`tmp/hold-17039/data-later`).
- **A low-pressure drum filled to 130 bar** when its outlet column stopped. Whether the plant should have a relief valve or an interlock there is a question of the test world's design.

## 7. Not read, not run

- No Gradle test, no game run. The harness reload has no column solver service, no control boxes and no shafts: its order of events is evidence for the waiting rule, not for the plant's numbers.
- 17036's slow job was not reproduced: from the save's tick its next job solves in 3 steps and 171,494 state calls.
- The stills', desalter's and boilers' outlets were not searched for traces, nor the reactors' own flashes.
- Seven cooling and steam lines (16595 to 16604, 16865, 16867) stood with the plant. The reader did not trace what ties them to it; the columns' condensers are the likely tie [C].

## 8. How to repeat it

`tmp/hold-17039/` in this worktree: the saves (`data`, `data-1009`, `data-later`), the logs, the cases, `trace/` (the kernel and the split with a print at the refusal) and `read/` (readers: `Traces` for the valves' stocks, `Vessels`, `Cols`, `Chain` for who is joined to whom, `Ladder` for the reload).

## 9. What was built

| Fix | Where | What it does |
|---|---|---|
| A1 | `PortPlan` | A plan leaves out a compound under 1e-24 of its moles, with its tags; the account keeps it |
| A2 | `ThreeSlotFlash.slotOutcome`, `TwoPhaseFlash` | A share of 0 of nothing is 0, so the compound is whole in one phase; the tie line skips a compound that neither slot holds |
| B1 | `IslandCoordinator.hold`, `Ending`; `SolveTally.ending` | A one-tick retry with the steps and passes of the one before makes the hold unsolvable: units run on, the retries keep their waits. The phase hold's own test is one case of it |
| B2 | `IslandCoordinator.closeRound` | Only an accepted slice is a load sample |
| **B3, not in the proposal** | `CheckCut.through` | Below |

**B3: the plant would have stood still for good after the release [M].** On the reload with A and B, 17039 solves at its first retry and rests at tick 33,800, and then nothing moved for 2,600 ticks:
- Four check valves feed 17039. Their cycles ran past it while it was held, so it catches up a cycle at a time, and no further than each of the four has asked.
- A valve asked its downstream line only once its upstream line had come. The lines before 14197 and 14506 stood at 36,900, a cycle short, so these two never asked.
- Those lines waited for 17036, which waited for valve 14452, which waited for 17039. The ring was closed.

A valve now asks a line that catches up even while its own upstream line is late. The line still goes no further than every valve on it has asked. The rule is general: any line behind two or more marked check valves could close such a ring after a hold.

**Results**

| Check | Before | Now |
|---|---|---|
| The held job | fails after 67,423 state calls | 3 steps, 4,497 state calls |
| The next job of 17036 | 3 steps, 171,494 calls | 3 steps, 171,544 calls |
| The save, reloaded: 17039 | held to 60,512 | solved at its first retry, tick 49,379; caught up with the plant at 49,418 |
| The save, reloaded: the 51 others | stood until 59,739 | go on from 49,418 |

**The reload stops again at 49,425 [M]:** 17036 is held at 37,100 on its work limit. This is the second fault of section 6, not a wait; the other networks wait for its retries. The first reload also ended on one network at 37,100, likely this one [C]. The reload has no control boxes, so it does not show whether the game would stop there too; in the game 17036 came past that tick.

**Tests:** `affected.mjs select --since` picked 485 classes for A, B1 and B2 (3,296 tests), then 98 for B3. No existing test failed and no reference moved. Three of the new tests failed at first by their own mistakes (a tolerance of 0, a minus sign on 0, a rig without pipes between its fittings); corrected, they pass.

New tests: `HeldJobCasesTest.theSourWaterDrumBehindAWashedOutStock` (bound 6,700 calls) and `aFlashKeepsACompoundTooScarceToSplit`, `PortPlanTest`, `IslandCoordinatorTest.aRetryThatEndsAsTheOneBeforeIsWaitedForNoLonger` and `aHeldJobLeavesTheCadence`, `CheckCutTest.aLineBehindTwoValvesCatchesUpThoughOneOfItsSourcesIsLate`.

**What changes for the player:** the chat notice of an unsolvable hold comes at the second equal one-tick failure, minutes sooner.

**Not run:** no game, no GameTest, no regression chain, no campaign; `select` says all three are due in the final lane. `TwoPhaseFlash`'s own division has no test that reaches it with 0.

## 10. Merge preparation (0.47.5 proposed)

The final checks ran on `8e24cbe89`, which holds main 0.47.4 (`c927753fc`). All [M]:

| Check | Result |
|---|---|
| Test classes | The classes the selection picks passed on the final code in the batch's own runs (WORK_LIMIT_17036_REVIEW.md, section 7). Eight classes had last run with option A in the source; they ran again here, none failed |
| chain-100 | Exact, deviation 0 |
| GameTests | 212 of 212 |
| Campaign, cold random | 18 of 18 clean; seed 226, held in the last campaign, is clean |
| Campaign, bundled random | 14 of 14 clean, Newton counters equal |
| Campaign, coking random | 32 of 34 clean. Seeds 6 and 621 hold at the ticks and residuals they held at before (1,702 and 1,554); seed 678, held before, is clean |

The baseline is the campaign of 2026-12-30 (0.47.1's lane). No new hold.

- **Translations:** none, no language file changed. **Tutorial:** no change. **Formats:** no change.
- **Code guide:** column-run, fluid-step, process-control, runtime-engine, runtime-units.
- **Tools:** `tools/held-job-cases/` keeps three more dear cases. No probe is in the sources and no tool folder became single-use.
- **Not run:** the game.
