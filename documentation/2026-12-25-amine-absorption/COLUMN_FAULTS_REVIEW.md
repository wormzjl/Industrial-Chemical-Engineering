# Two faults of the absorbers on the merged engine

2026-12-26. Compiled with javac, tests run without Gradle. *Measured* unless a line says *read*. The plant's facts are the plant thread's (`tmp/merged-engine-faults/README.md` of its worktree).

## 1. T-302: a refused solve, and a notice that stayed

**Expected.** A changed gas is solved again, from the last profile and, where that fails, from nothing. A refusal is of one state: with the gas back, the table serves and the notice goes.

**What the code did.**

- One solve was refused (asked at tick 20,700 on 241 mol/s with 4,550 ppm of hydrogen sulfide), from both of its starts. Not a trace compound: the gas still failed with only hydrogen, hydrogen sulfide, water and the amine in it.
- The cold seed (`V3AbsorberInitializer`, after Kremser) read each K against the vapour the solvent gives by itself. At 47 bar a lean solvent gives none, so that "vapour" was subcooled water, and the K of hydrogen came out at 0.36. The true one is about 2,300.
  The substitution then absorbed a quarter of the hydrogen in its first pass. For 392 mol/s it came back; for 241 mol/s it ended with 230 mol/s of hydrogen in the solvent. The first Newton step from there put trays at -60 °C, and compounds sank below their floor: the message is the consequence.
- Of the plant's 16 gases round the outage, 3 failed from nothing and 3 more needed a fallback.
- The notice was removed only by an accepted solve. The gas was back inside the bands of the table, so none was asked.

**The fix.**

- The seed's K are against the gas that enters. All 16 gases solve at the first start.
- Random cold starts, old seed against new: 300 wide (1.3 to 143 bar, three amines, 6 to 25 trays): 1 failure against 0. 400 with little solvent at 30 to 150 bar: 2 against 0.
- The left-out sweep `V3AbsorberTest.theGamesColdStartSolvesTheSweep`: 1,296 of 1,296, 4 of them from fewer trays, none otherwise.
- `fromAWarmerSolvent` (T1 of `ABSORBER_EQUIPMENT_REVIEW.md`) was a cure of the same fault. No case of the 700 reaches it on the new seed, so it is removed.
- `SOLVE_REFUSED` is said while the table kept does not serve what the column takes (`Run.served`). The refusal is still remembered, so its state is not asked each cycle; a gas that swings out again asks at most twice a swing.

**Tests.** `V3AbsorberTest.theSeedReadsTheGasAboveTheSolvent` (in place of `aColdSolventIsReachedFromAWarmerOne`), `ColumnSolveAbsorberTest.theGasOfAnOutageIsSolvedFromAnyStart`, `AbsorberRunTest.aRefusalLeavesWithItsState`.

## 2. T-401: flooding that was none

**Expected.** The trays flood on the gas that passes them.

**What the code did.** `ColumnCycle.contact` compared the flood with all the gas in the inlet's account. Behind a full outlet the account fills to six cycles of gas, and a column over a sixth of its flood then said FLOODING. No flow was wrong: what it took was cut to the outlet's room all the same.

**The fix.** The flood is said where the trays are what cuts the gas; where the outlet cuts it more, PRODUCT_FULL stands alone. Test: `AbsorberCycleTest.whatWaitsBehindAFullOutletDoesNotFlood`.

## 3. A treated gas whose line takes less than the make (measured before option B, which is built as S45)

The rig of `AbsorberRunTest`, 265 mol/s of gas, a downstream valve at 99 % of the make. Accounts in cycles of the make.

| Cycle | Room 4: off gas account | taken | inlet account | Room 24: off gas account | taken | inlet account |
|---|---|---|---|---|---|---|
| 50 | 1.82 | 1.000 | 1.0 | 11.5 | 1.000 | 1.0 |
| 200 | 3.32 | 1.000 | 1.0 | 13.0 | 1.000 | 1.0 |
| 202 | PRODUCT_FULL | 0.994 | 1.0 | | 1.000 | |
| 500 | 4.0 | 0.990 | 3.1 | 16.0 | 1.000 | 1.0 |
| 900 | 4.0 | 0.990 | 6.0 | 21.0 | 1.000 | 0.0 |
| 1,205 | | | | PRODUCT_FULL | 0.993 | 0.0 |
| 2,000 | | | | 24.0 | 0.990 | 6.0 |

- The outlet settles at its room, the column at what its line takes. That is back pressure, and right. Six times the room hid it for 1,000 cycles more and ended the same.
- Then a second buffer fills: the gas inlet plans what the last cycle took times (2 - account / 6 cycles), so at 1 % less it goes on taking all of the gas until six cycles wait. Only then does the gas line feel the outlet.
- At rest PRODUCT_FULL stands at a share of 1.000: the column takes all that arrives and still says LIMITED, for as long as the line sets the flow.
- When the line opens again, the waiting gas goes through at once: 4.3 times the design's gas in one cycle, 4,150 ppm behind it. That is part of the plant's swings of 64 to 736 mol/s in an outage.

**The same in U-400** (the plant thread's trace, ticks after the settings; mol a cycle). The full outlet is the treated gas's. The recycle compressor behind it draws 18,700 to 19,800 whatever the outlet holds, and the column is offered more.

- Full first at 2,600 and for good from 3,800. What is taken from then on is what the outlet gives, 19,100 to 20,000.
- The gas in the inlet's account grows from 22,000 at 3,800 to 134,000 at 7,400. The last six cycles add 6,300, 5,200, 4,200, 3,400, 2,700 and 2,200: it comes to rest near 140,000 (*extrapolated*), which is six cycles left after each take, as in the rig.
- FLOODING began at 6,800, where 111,700 mol waited. The trays passed 20,000, 18 % of their flood.
- Before the merge the account of the treated gas grew by 2,130 a cycle in 508,000 mol of room, so it would have been full near tick 17,000.
- The surplus is the plant's own: the make-up's program wants the drum at 144.5 bar, and T-401's open inlet holds it at 138.1. The drum can rise only when T-401's inlet closes against its full outlet, which now waits for six cycles of gas.

**A shut outlet stayed shut** (found 2026-12-26 by the comparison of the run tests' printed flows; older than this batch of fixes). A shut outlet's room came down to round-off, the column made just that, 1.8e-12 mol, and
an outlet gives at most twice its last make: once the line was open it gave 1e-15 kg/s with 5,273 mol waiting, for good. The test read the treated gas's quality and not its flow. A make under a
thousandth of the design's (`LEAST_CYCLES`, the measure of a stream elsewhere) now counts as none, so the account leaves over a cycle, for every column's outlet: the gas is back at its flow in the second cycle.

| Option | What it moves |
|---|---|
| A. Words only: a treated gas's outlet is a limit only while it holds back a part of what arrives | T-401 comes to rest without LIMITED once the gas line follows, 600 cycles late. No flow moves |
| B. A, and the gas inlet's aim is one cycle in place of six, since this gas has no receiver on either side | The gas line follows within 100 cycles at 1 % and 3 at 30 %. The account rests at 1.0 cycle, not 6.0. Reopened: 1.6 times the design's gas, 1,360 ppm. Steady flows and tables stand |
| C. The column takes what its outlet gave in the last cycle, corrected to half its room, and the inlet plans the same | The nearest to a pipe: the outlet is never full, no words needed. The run of every absorber moves in transients, and starts need a rule of their own while nothing has left yet |

Ruled 2026-12-26: B, with the smaller aim of 1 and 2 cycles that rests and cuts no swing at five phases of the line. It is 1. Its numbers are in S45 of `AMINE_ABSORPTION_PLAN.md`, section 6; test `AbsorberRunTest.aLineThatTakesLessReachesTheGasLine`.
