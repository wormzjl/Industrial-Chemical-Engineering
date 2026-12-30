# Package D, first part: what the model's step lets go, and the quick check

2026-12-30, on the batch's tip `d48535664`. The measurements changed nothing under `src/`; the fix of point 1 came after them. Every removal below is the owner's to rule on.

## Summary

1. **The quick check found a defect, now fixed.** Bundled seed 47 ended in an `ArrayIndexOutOfBoundsException`; the stored lane on 0.47.0 runs it clean. Alone it did the same. There is no other new hold in 800 worlds, and `refused=0` on every line.
   - **Cause (measured by the test).** `InventoryEquilibrium.close` folds a phase below the vanishing share, then lays the vessel out (`laidOut`). Where its Newton fails, the pass loop decoded the last variables in the layout of the state before that fold (`iterate`, line 147), which has more unknowns.
   - **Whose.** The line is on `main` (the fold dates from `8a145138f`, 2026-11-18). The model's step reaches it, because it books a vessel far from its guide (`closedFromStart`). Until `89a8c6bd1` the exception was swallowed as a refusal.
   - **Fixed** in `3abf8c625`, one line and a test; seed 47 then runs clean (last section).
2. **`openFailedRegulators` is a candidate, and the one that pays.** Without it all 29 cases and 19 jobs solve, with the same steps, nothing new over a bound and 13 % fewer state calls.
3. **`liftForLevel` is a candidate** on one case: header-in-balance solves without it, at x0.87 of its calls.
4. **The second start of `solveExact` is not a candidate.** Everything solves at 1.6 % more calls, but bottoms-pump-starts ends with a fitting 19.8 K off (bound 2 K) at 2.1 times its calls.
5. **`runsDry` is not a candidate.** Without it header-in-balance does not solve: it stops at the cap of 3,000,000 calls after 59 refused model steps.
6. **Five of the 14 answers never fire on the replays**: `startedPumps`, `flashes`, `openStarved`, `drainedSeeds`, `bubbleFlashes`. Taking them out changes no digit, so they meet the rule's letter. That is no evidence that they are not needed: the replay set holds none of their plants.
7. **The candidates together** (2, 3 and 6) solve everything at x0.86 of the calls, with nothing new over a bound.

**Ruled (owner, 2026-12-30: "Remove both") and built:** 2 and 3 are gone, 54 lines net under `src/main` (section "Built"). The five of point 6, the second start and `runsDry` stay.

## The answers, counted

The build's `PassiveStepSolver` with a printed line at each answer (`tools/engine-probe/answers.sh`). Its end states equal the build's to the last digit. One job (joined-3501-3_16882) counts 123,470 or 123,472 state calls from run to run, in the build too.

| Answer | On the 29 cases | In how many | On the 19 jobs | In how many |
|---|---|---|---|---|
| `foldedIterate` | 33 | 5 | 0 | 0 |
| `openPumping` | 10 | 4 | 5 | 1 |
| `openFailedRegulators` | 7 | 5 | 1 | 1 |
| `shutReversed` | 7 | 5 | 0 | 0 |
| `openForLevel` | 4 | 3 | 3 | 3 |
| `cavitates` | 4 | 3 | 5 | 4 |
| `stalled` | 4 | 2 | 2 | 1 |
| `liftForLevel` | 2 | 1 | 0 | 0 |
| `runsDry` | 1 | 1 | 0 | 0 |
| `startedPumps`, `flashes`, `openStarved`, `drainedSeeds`, `bubbleFlashes` | 0 | 0 | 0 | 0 |
| Not among the 14: a strike taken back (`unstruck`) | 24 | 5 | 0 | 0 |
| Not among the 14: a refuted proposal (`refuted`), `LineCapacity.throttle` | 0 | 0 | 0 | 0 |
| Failed passes | 111 | 12 | 22 | 8 |
| Second start: made / solved | 3 / 1 | 2 / 1 | 1 / 1 | 1 / 1 |
| Model step: stood / refused | 3 / 7 | 3 / 3 | 1 / 4 | 1 / 1 |

`startedPumps` is also asked before the first pass, but only after a failed pass has filled a line in an earlier try.

## The forms

Against the build: 29 of 29 and 19 of 19 solved, 9,313,071 state calls. Its one fitting over 2 K (2.59 K, bottoms-pump-outruns) is in every form that takes that case.

| Taken out | Solved | Steps/refused, cases | Steps/refused, jobs | State calls, cases | State calls, jobs | Over all | New over a bound | Model stood/refused, cases and jobs |
|---|---|---|---|---|---|---|---|---|
| nothing | 29, 19 | 165/19 | 115/10 | 8,204,050 | 1,109,021 | 1 | - | 4/11 |
| `openFailedRegulators` | 29, 19 | 165/19 | 115/10 | 6,962,958 | 1,096,456 | x0.865 | 0 | 4/11 |
| second start | 29, 19 | 167/21 | 117/12 | 8,248,007 | 1,213,800 | x1.016 | 1 fitting, 19.8 K | 10/15 |
| `liftForLevel` | 29, 19 | 165/19 | 115/10 | 8,168,966 | 1,109,021 | x0.996 | 0 | 4/11 |
| `runsDry` | **28**, 19 | - | 115/10 | over 10,926,633 | 1,109,021 | - | - | 4/70 |
| the five that never fire, `refuted` and `throttle` | 29, 19 | 165/19 | 115/10 | 8,204,050 | 1,109,023 | x1.000 | 0 | 4/11 |
| all of the above | **28**, 19 | - | 117/12 | over 9,818,811 | 1,195,886 | - | 1 fitting, 19.8 K | 10/127 |
| the candidates: `openFailedRegulators`, `liftForLevel`, the never fired | 29, 19 | 165/19 | 115/10 | 6,927,874 | 1,096,456 | x0.862 | 0 | 4/11 |

- The two forms of never fired answers and of all answers ran on every case and job. Each other form ran where its answer fires; elsewhere it is the same code on the same path, and its row carries the build's numbers. None of the never fired answers fired in any form.
- bottoms-pump-starts and the job joined-5801_16985 are one plant at one moment, with equal counts. The second start's cost is one finding, not two.
- Where `openFailedRegulators` goes, starved-quench costs x0.49, bottoms-pump-outruns x0.50, hydrogen-network-3701 x0.79, header-in-balance x0.88 and header-spillback-opens x0.92. A pass that fails there now ends the solve, and the model or a shorter step takes over.

## The candidates in lines of `src/main`

| Candidate | Lines, about | What goes | What holds its plant |
|---|---|---|---|
| `openFailedRegulators` | 32 | The method (22), its call and comment, `SolveTally.openedAll` | `ShortValveTest` reads that count |
| `liftForLevel` | 23 | The method (20), its call, `liftedOnFailure` | `OpeningValveTest` tests the method |
| `openStarved` | 14 | The method (9), its call | `StarvedRegulatingValveTest` |
| `flashes` | 28 | The method (24), its call | not found by name |
| `drainedSeeds` | 43 | The method (40), its call | `TankOutletsTest`, `LiquidFullTankOutletsTest` name its decision |
| `bubbleFlashes` | 100 | The method (39), `bubbleSeed` (41), two helpers, its call | `LiquidHighPointTest` |
| `startedPumps` | 45 | The method (19), its call, the first fill of the next try (`fillsFirst`) | not found by name |

`throttle` (the file `LineCapacity`, 156 lines) and `refuted` (13) are not among the 14 and were taken out only to see that they do not fire. The third column's tests were found by reading, not run. The first removal's `select` run shows which tests need the answer.

## The quick check

Seeds 1 to 200 of each distribution, factor 4, 3 s budget, 4 threads, one Gradle run at a time. The harness is the lane's, in a scratch copy that prints the model step's two counters too. **`refused=0` in all 800 worlds.**

The newest stored lane is 0.47.0's (`48b025df3`, 2026-12-30). It ran the watch seeds, 23 of them within 1 to 200. A seed outside that list held in no full campaign at factor 4 that its replay confirmed, so a hold there would be new.

| Distribution | Clean | Held before (0.47.0, seeds 1 to 200) | Held now | Model steps taken | Refused |
|---|---|---|---|---|---|
| cold random | 200 | none | none | 1 | 725 |
| bundled random | 199 | none | **47** (exception, summary point 1) | 8 | 42 |
| bundled defaults | 200 | not run in the lane | none | 0 | 0 |
| coking random | 199 | 6 | 6 | 183 | 150 |

- **Changed: one seed.** Bundled 47: clean before; now `ArrayIndexOutOfBoundsException: Index 21 out of bounds for length 21` in `PhaseLayout.decode`, from `InventoryEquilibrium.iterate`, tick 1,626. Replayed once, alone: the same, at the same tick, after 7 refused model steps.
- **Unchanged: coking 6**, the same tick (1,702), island and residual: `HELD: Newton iteration limit at residual 0.0016954824357100495`.
- The stored holds coking 279, 621 and 678 lie outside seeds 1 to 200 and were not run.
- In the cold worlds the model's step almost never stands. The step refuses a network with solids at once, and cold worlds hold crystals; that this explains the 725 was not counted.

### The fix of seed 47

- **The defect was on `main` before this batch** (since `8a145138f`, 2026-11-18). What showed it is package C's narrower catch (`89a8c6bd1`): the model's step refuses only on a rejected trial, so this exception was no longer swallowed as a refusal.
- **The test came first:** `VanishingPhaseClosureTest.aFailedClosureIsReadInTheLayoutItWasSolvedIn`. An open crude tank holds a bubble of 4.4e-8 of its moles, and 1e9 J is taken from it, so its closure has no answer. Before the fix it threw the seed's own exception: index 21 of length 21, from `iterate`, line 147.
- **The fix** (`3abf8c625`): `iterate` decodes in the layout of `laidOut(start)`, the one `close` solved in. The closure then refuses with `SparseNewton.Nonconvergence` ("Inventory equilibrium phase cycle").
- **Seed 47, once, alone, on the fix: clean.** It runs to the stored lane's last tick (13,499) with the same end status on both islands. At tick 1,626, where it threw, one model step is refused and the exact solver goes on with a shorter step. Over the run 314 model steps are tried and all are refused.
- **Tests:** `select --since 89a8c6bd1` picked 18 classes, no `FULL` line; 97 tests, all pass. The rest of the quick check was not run again on the fix.

## Built

Two commits: `2afa4e9c0` (`openFailedRegulators`) and `88b98e01a` (`liftForLevel`). A pass that fails where one of them fired now ends the solve, and the model's step or a shorter step takes over.

| File under `src/main` | Added | Removed |
|---|---|---|
| `DeviceModes` | 2 | 44 |
| `PassiveStepSolver` | 4 | 13 |
| `SolveTally` | 4 | 7 |
| `SolverDiagnostics` (a comment that named the method) | 1 | 1 |

- **The log line of a job cut off** (`SolveTally.line`) no longer says `opened_all=`. No code, tool or script read the word. One older batch document quotes such lines; it stays as it is.
- **Tests removed with the code:** `OpeningValveTest.aSpillbackOpensWhereTheIterateStandsOverItsSet` (it called `liftForLevel` alone) and one assertion of `ShortValveTest` (on the removed count).
- The code guide's two places in `fluid-step.md` no longer name them. `answers.cjs` follows the source; the form that left the two out is in `bc07b60de`.

**Picked tests:** `select --since 3abf8c625` picked 368 classes (356 `test`, 12 `holdGates`), no `FULL` line. 2,495 tests, all pass, in the first run. No numeric reference moved and no assertion was changed.

**Replay gate** on `88b98e01a`, against the build with package C:

| | Solved | Steps/refused | State calls | Before | New over a bound |
|---|---|---|---|---|---|
| 29 cases | 29 | 165/19 | 6,927,874 | 8,204,050 (x0.84) | 0 |
| 19 jobs | 19 | 115/10 | 1,096,458 | 1,109,023 (x0.99) | 0 |

The end states of all 29 cases equal those before to the last digit. The cases now take x0.65 of the calls of the build before this batch's packages.

**Quick check**, seeds 1 to 200 of each distribution, against the first run. `refused=0` in all 800 worlds.

| Distribution | Clean before | Clean now | Held now | Model steps taken / refused, before | Now |
|---|---|---|---|---|---|
| cold random | 200 | 200 | none | 1 / 725 | 1 / 725 |
| bundled random | 199 | 200 | none | 8 / 42 | 8 / 349 |
| bundled defaults | 200 | 200 | none | 0 / 0 | 0 / 0 |
| coking random | 199 | 199 | 6, as stored | 183 / 150 | 183 / 150 |

- One seed differs: bundled 47, clean after its fix. It ran to tick 1,626 before and runs to its end now, which is where the 307 more refusals come from.
- **What it does not show.** The harness's valves hold a pressure, not a flow, so these worlds do not try `openFailedRegulators`. In three of the four distributions the Newton iterations are the first run's exactly. The evidence for the removals is the replays and the picked tests.

**Why the model's step is refused in the cold worlds**, from the refusals' messages (the same 200 seeds, a scratch copy of the solver that prints them; the counts equal the quick check's):

| Reason | Refusals |
|---|---|
| Solids are in the network | 722 |
| No answer on the fluid the step ends with | 1 |
| An empty line is first reached | 1 |
| A dry vessel is in the network | 1 |

Solids are outside the model's scope, and it refuses them before it computes anything. The exact step had failed on the Newton's iteration limit (350), a stalled line search (328), a negative solid amount (45) or an active-set cycle (2).
