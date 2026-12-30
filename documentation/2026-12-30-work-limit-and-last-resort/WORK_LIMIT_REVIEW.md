# Package A: a job is cut off by counted work

2026-12-30, from `eca849f8a`. Class DEFECT: no solver number moves; only which jobs are cut off changes.

## Summary

1. **An island job now ends after 450 million units of counted work, the same on every run and every computer** (`HELD: work limit`). That is about 45 s on this machine. Before, it ended after 45 s of wall time, so load and the processor decided how far it got.
2. **Work is three counts:** the laws of the pressure and flow model, the compounds of each equation-of-state evaluation, and 40 for each phase a Jacobian takes from a tangent. State calls alone miss a case's time by up to 90 %; this sum misses it by at most 25 % (A0).
3. **The wall clock is a stall guard only**, 300 s, in a setting of its own.
4. **Of the 135 stored cut-offs, at least 49 would have run on** past the point where the clock cut them. On today's solver the 29 cases and the 19 saved jobs all end by themselves, the largest at a third of the limit (A6).
5. **Nothing moved:** the 29 cases take 6,930,123 state calls with and without the counter. All 714 picked classes pass (609 of `test`, 19 of `holdGates` with `HeldJobCasesTest`, 86 of `columnGates`; 4,754 tests).

**Decided by the main thread (19:55):** the guard is `solver.stallMilliseconds`, not a higher `solver.deadlineMilliseconds` as the brief had it. That setting also ends the column, still, desalter, purifier, storage and pollution jobs, and a value already written in a player's config would not take a new default.

**Different from the brief:**
- Two of the three counters are new. None of the existing ones, up to three together, came within 30 %.
- The kernel counts its own compounds (`PengRobinsonKernel.compoundsEvaluated`) and `SolveWork` reads them: `ThermoLayeringTest` forbids `science/thermo` to name the fluid layer. A change in the kernel makes `select` pick 86 classes of `columnGates` as well.

**Open:**
- The column, still, desalter, purifier, storage and pollution jobs are still ended by the wall clock at 45 s, so there the same save can still differ between machines. A counted limit for them is not part of this package.
- Work whose result is kept for later (six places, A0) is not counted. A job that loops there is ended by the guard. A new cache read by the solver needs `SolveWork.hold` around the work it saves, or the count differs between runs again. `SolveWorkOrderTest` finds a missing one where its cases reach it: four held jobs, each solved in one order and again in the other in one process, count the same work. It found two on its first run (A0). A kept result that none of the four reads can still go unseen.
- On a computer more than about six times slower than this one the guard comes before the work limit.
- Five old probe tools read `HELD: wall deadline` as the budget class and do not know `HELD: work limit`: `M5MinimizerTest` in three folders, `HoldMinimizerTest`, `FluidPumpedFillCoordinatedProbeTest`. So do the `fuzzcmp.js` and `compare.js` of `tools/jdk-determinism`. Not changed.

## What was built

| Where | What |
|---|---|
| `SolveWork` (new) | The count per thread, always on; the weights; `DEFAULT_JOB_WORK_LIMIT`; `hold` and `release` around work that is kept |
| `FluidIslandCommand` | `workLimit`; the checkpoint tests the work first, then the clock |
| `IslandCoordinator` | `Settings.jobWorkLimit`; a work-limit hold is a budget hold: the retry runs what the job had passed |
| Config | `solver.workLimit` (45 million to 4.5 billion), `solver.stallMilliseconds` (1,000 to 600,000); `deadlineMilliseconds` keeps its value and range, its comment says plant jobs |
| `SolveTally`, `HoldReportCommand` | `work=` in the cut-off line; both limits in the hold report |
| Tests | The same step, pass and work on two runs with different clocks; 46 s and 299 s do not end a job, 300 s does; a result at 46 s is committed; a work-limit hold is told to the listener and retried on the passed ticks |

A job runs on one worker thread and nothing it counts runs on another: the one parallel stream under `science/` fits the activity pairs when a material package is built. No screen names the wall deadline, so no text changed in `en_us.json`; no saved format changed.

## A0: what a job's work is counted in

The 29 cases of the replay set, each solved alone on an idle machine (AMD Ryzen 7 9700X) after all had run once; three runs, the median taken (`cases.sh time`, `work-fit.mjs`). Largest against least of the three runs: at most 18 %, mostly under 10 %.

**The counters `SolverDiagnostics` had do not do it.** The best sums of them, weights not negative, by their worst case:

| Counters | Best sum | Worst case off by |
|---|---|---|
| 1 | columns factored | 80 % |
| 1 | state calls alone | 90 % |
| 2 | factorizations, declared Jacobian entries | 58 % |
| 3 | flash calls, factor storages, Jacobian non-zeros | 48 % |

A state call takes 2.8 µs in one case and 53 µs in another. A profile of five cases names the two costs nothing counted: the laws the pressure and flow model evaluates (two thirds of bottoms-pump-starts) and the equation of state inside flashes (half of diesel-loop-stands).

**With both counted, three counters do it, to 25 %:**

    work = laws of the model + compounds in the equation of state + 40 x tangent phases

- **Laws of the model:** one connection's flow residual at one flow and one pair of pressures (`PressureFlowModel`).
- **Compounds in the equation of state:** for each evaluation of the cubic kernel, the compounds it runs over. Work whose result is kept for later is left out (below).
- **Tangent phases:** the phases of perturbed Jacobian columns taken from a tangent, a measure of the Jacobian and the factorization behind it (`jacobianTangentPhases`).

One unit is 98 ns on this machine, so **45 s is 458 million units; the limit is 450 million**. The free fit gives 99, 98 and 3,900 ns; the round weights cost nothing. Six of the seven hard cases, the long ones, take up to 25 % more time than the sum says, so a large plant's job runs for 45 to 57 s here before it is cut.

**The same on every run.** The kernel's count first differed by up to 5 % between two runs of one case. The cause is results kept from one use to the next: the exponent of a pump's suction is kept in 16 places chosen by the state's address in memory, and a junction's density table, a stream's heat curve and a suction's release pressure are kept for as long as their state lives, across jobs and islands. Whether a job finds them depends on what ran before it. The work inside them is therefore not counted. The three counts are then equal in two runs of all 29 cases, in opposite order and with different heaps, and in a process's first and second solve of each.

**Two more, found afterwards** by `SolveWorkOrderTest`: the model's phase engine and its crystals (`FluidThermodynamics.phaseEngine`, `crystalSolids`) are built on first use and kept on the model. The job that came first paid for them: 418, 494, 62 and 62 units in the four cases, once for each model. The check above did not show it. Both builds are now on hold, so the kept results are six places.

| Case | Time, ms (least to most) | Laws of the model | Compounds in the kernel | Tangent phases | Predicted, ms | Off |
|---|---|---|---|---|---|---|
| bottoms-pump-outruns | 499.8 (499.2 to 509.1) | 3803538 | 537784 | 9777 | 465.1 | -7 % |
| bottoms-pump-starts | 4861.2 (4841.5 to 5076.1) | 45150174 | 6982211 | 71628 | 5405.6 | 11 % |
| cracker-loop-oils-come | 463.1 (448.1 to 512.8) | 0 | 1790750 | 43141 | 345.6 | -25 % |
| cracker-loop-start | 664.1 (650.0 to 756.0) | 0 | 2832816 | 80932 | 596.6 | -10 % |
| diesel-loop-stands | 264.4 (252.2 to 280.2) | 0 | 1764922 | 18320 | 245.5 | -7 % |
| exchanger-valve-first-oil | 576.5 (568.9 to 593.5) | 0 | 2323860 | 74787 | 522.4 | -9 % |
| first-fill-of-nothing | 162.5 (156.7 to 167.7) | 0 | 738712 | 16653 | 138.1 | -15 % |
| header-in-balance | 672.7 (661.4 to 703.4) | 0 | 688013 | 132336 | 587.9 | -13 % |
| header-outlet-asks-less | 21.0 (20.5 to 21.7) | 0 | 102247 | 1666 | 16.6 | -21 % |
| header-spillback-opens | 268.1 (265.4 to 273.9) | 2217825 | 194744 | 5253 | 257.8 | -4 % |
| hydrogen-network-late | 1207.8 (1171.2 to 1244.6) | 0 | 3608290 | 195359 | 1122.7 | -7 % |
| makeup-ring-old-gas | 125.2 (123.5 to 132.7) | 0 | 505278 | 15696 | 111.4 | -11 % |
| residue-loop-fills | 162.7 (162.4 to 176.8) | 0 | 598923 | 25760 | 160.1 | -2 % |
| residue-loop-gas | 1463.0 (1421.3 to 1525.3) | 0 | 7932209 | 150476 | 1371.3 | -6 % |
| residue-loop-oils-come | 319.2 (313.5 to 332.7) | 0 | 2178089 | 23398 | 306.1 | -4 % |
| rich-solvent-drum | 67.0 (66.4 to 71.1) | 0 | 505203 | 2830 | 60.8 | -9 % |
| siphon-breaks | 382.4 (374.3 to 394.4) | 0 | 2153541 | 27523 | 319.9 | -16 % |
| sour-water-line | 451.3 (440.4 to 480.3) | 0 | 1650090 | 94305 | 533.0 | 18 % |
| tee-at-a-tank | 6.8 (6.7 to 7.3) | 0 | 60654 | 640 | 8.5 | 25 % |
| wash-header-without-water | 178.0 (176.5 to 193.3) | 0 | 271926 | 49955 | 223.1 | 25 % |
| wash-pump-line-fills | 77.5 (76.8 to 79.4) | 0 | 259878 | 8412 | 58.6 | -24 % |
| wash-water-arrives | 1132.2 (1082.6 to 1159.2) | 0 | 4423634 | 185230 | 1163.0 | 3 % |
| first-oils-spillback | 5271.5 (5019.4 to 5355.6) | 0 | 12994793 | 860108 | 4658.8 | -12 % |
| gas-valve-opens | 7621.4 (7249.5 to 7795.6) | 0 | 15672296 | 1313786 | 6705.6 | -12 % |
| hydrogen-network-3701 | 16293.3 (15744.1 to 16689.5) | 15915702 | 48538735 | 2042089 | 14363.7 | -12 % |
| long-hydrogen-outage | 8843.0 (8271.6 to 8869.9) | 0 | 12161213 | 1490228 | 7054.2 | -20 % |
| residue-loop-oil-film | 2603.3 (2525.0 to 2613.0) | 0 | 11214031 | 444128 | 2848.3 | 9 % |
| starved-quench | 9919.8 (9604.6 to 9977.7) | 5733372 | 33764774 | 1288000 | 8946.1 | -10 % |
| valves-in-turn | 7207.4 (6994.6 to 8101.4) | 6706509 | 17332133 | 1042986 | 6463.3 | -10 % |

## A6: the stored cut-offs

**The 135 `CUT_OFF` lines** in the two worktrees that hold them (2026-12-28 to 12-30). They hold state calls, not work. The large hydrogen and oil cases take 72 to 120 units a state call, which brackets the work each job had done when the clock ended it.

| Run (log) | Island | Jobs | State calls, million | Work, million | Over the limit | Under it | Either |
|---|---|---|---|---|---|---|---|
| 2026-12-28-4 | 1936 | 10 | 2.4 to 4.2 | 175 to 503 | 0 | 7 | 3 |
| 2026-12-28-6 | 11474, 11484 | 2 | 3.9 to 5.3 | 280 to 638 | 0 | 0 | 2 |
| 2026-12-28-7 | 11471, 11472 | 19 | 2.8 to 5.6 | 202 to 677 | 0 | 9 | 10 |
| 2026-12-28-8 | 2835 | 2 | 4.1 to 4.3 | 295 to 518 | 0 | 0 | 2 |
| 2026-12-28-12 | 2833 | 1 | 4.0 | 290 to 483 | 0 | 0 | 1 |
| 2026-12-28-25 | 1934 | 2 | 4.3 to 4.4 | 312 to 526 | 0 | 0 | 2 |
| 2026-12-28-28 | 1943, 1955 | 10 | 3.2 to 3.8 | 234 to 461 | 0 | 9 | 1 |
| 2026-12-28-32 | 2823 | 5 | 7.3 to 8.2 | 529 to 981 | 5 | 0 | 0 |
| 2026-12-28-45 | 9667, 9670 | 21 | 4.5 to 5.4 | 323 to 653 | 0 | 0 | 21 |
| 2026-12-29-91 | 14850, 14853 | 7 | 3.5 to 3.7 | 255 to 450 | 0 | 7 | 0 |
| 2026-12-29-92 | 14850 | 14 | 2.3 to 4.2 | 165 to 506 | 0 | 10 | 4 |
| 2026-12-29-93 | 14846, 14851 | 15 | 4.0 to 5.2 | 289 to 625 | 0 | 0 | 15 |
| 2026-12-29-94 | 14799, 14832, 14841 | 9 | 3.1 to 4.0 | 223 to 476 | 0 | 7 | 2 |
| 2026-12-29-97 | 2055 | 3 | 4.3 to 4.4 | 307 to 534 | 0 | 0 | 3 |
| 2026-12-29-98 | 2055 | 3 | 4.1 to 4.4 | 294 to 523 | 0 | 0 | 3 |
| 2026-12-30-6 | 16985 | 11 | 3.9 to 6.3 | 278 to 761 | 1 | 0 | 10 |
| 2026-12-30-14 | 16898 | 1 | 4.4 | 319 to 532 | 0 | 0 | 1 |

- **49 jobs were cut below the limit** by any reading: under this change they run on, to their end or to 450 million.
- **6 were past it** and would have been cut sooner. Five of them are a small network's (2823), where a call may cost less than 72 units; then they are "either".
- **80 stand on both sides of it**, as they should: the limit is 45 s of this machine. What changes for them is that the cut no longer depends on what else the machine ran.
- The lines are of solvers older than this batch, so they say where the limit lies, not what happens now.

**What happens now.** On today's solver none of the replays reaches the limit. The 29 cases do at most 146 million (hydrogen-network-3701), then 91, 72, 68 and 66. The 19 saved jobs all solve, the largest at 55 million (joined-5801), all others under 14.
