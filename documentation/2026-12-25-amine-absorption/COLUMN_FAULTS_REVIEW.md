# Faults of the columns on the merged engine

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

## 4. T-502: a table of a surge (2026-12-27, U-500 alone)

**Expected.** R-502's first oil sends three times the gas with a quarter of the sulfide for two or three cycles. The absorber slips more in them and is back after them.

**What the code did.** *Read* from the plant thread's traces (`trace500*.txt`); ticks are the log's, a cycle is 100.

- The surge comes at one tick in every run, 4,700 with the settings at 500 and 4,600 with them at 400. T-502's asks come every 600 ticks: 2,200, 2,800, ... 4,600. With the settings at 400 an ask falls on the surge's first cycle.
- The band crossed at once is ENTHALPY: the gas goes from 757 to 677 J/mol against the table asked at 4,000, about 2.5 K for a band of 1 K. The sulfide moves the COMPOSITION by 0.0028 to 0.004, under its 0.005. The load had not stood. The failing run itself was not traced: this is of its
  twin 100 ticks later, on the same table.
- The usual gas after it crosses the same bands at once. It is not asked because a column asks one solve in 600 ticks (`SOLVE_SPACING`): the table of the surge serves 6 cycles and the next solve's 2. At 0.10 % of sulfide its limit takes about 0.17 mol of acid gas per mole of amine; the usual
  gas brings more, and the rest goes by: 217 and 343 ppm in the trace, 300 to 1,900 in the plant.

**The fix** (S47). An absorber asks a solve of a state that has stood: every band but a new component's 6 cycles past it with both streams alike from cycle to cycle, or 12 where they keep moving. The count is of the table in force, begins again with a surge, and is not saved.
An unsettled profile, a moved ion strength and the foam wait in the same way.

- The count begins again with each table. Without that a gas that climbs for long would have used up its 12 cycles before the surge.
- What it does not cover: a surge that brings a compound the table did not hold asks at once, as before.

**Tests.** `ColumnSolveAbsorberTest.aSurgeIsNoStateToSolve`; the swings of `AbsorberRunTest` ask what they asked (0, 0, 8 and 8 solves).

## 5. T-501: a start that does not boil (2026-12-27, U-500 alone)

**Expected.** The fractionator's first oil is 2 % converted: gas oil with 1.5 % of naphtha, 0.5 kg/s of steam under it. What it does depends on its temperature.

| Asked at | Oil in, °C | Vapour of the oil: without steam, over it | What a real column does |
|---|---|---|---|
| 5,100 | 107 | 0.4 %, 0.6 % | The steam condenses on the trays (saturated at 113 °C and 1.6 bar). No column: the oil runs down, only the gas goes up |
| 5,700 | 176 | 1.1 %, 1.9 % | Hydrogen, steam and 0.2 mol/s of oil go over the top; the draw trays hold 0.4 mol/s of liquid, under 1 % of the feed |
| 6,300 | 300 | 1.7 %, 19 % | A column: some 20 mol/s of vapour over the feed tray. The draws are set for 30 mol/s, so they get a part |

**What the code did.** *Measured* on the plant's three states by direct call; each refusal came back word for word. Every solve starts from nothing here, for the feed's compounds are not the seed's. The cold start takes the steam out, gives its heat to the reboiler and solves four trays, then puts the steam in.
Heat is half of what steam does: it also lowers the oil's partial pressure. Without it the feed is liquid, and the four trays have nothing to separate: a tray's vapour is its liquid (5,100 and 5,700, refused by the audit) or the flows sink below their floor (6,300).
The draws were never reached, so the shares of them that a poor oil gets were not tried. Followed down from a feed at 360 °C the same column solves at every step to 220 °C.

**What the family lacks.** T-302's is the same kind: a cold start whose vapour is not the column's. There the seed read a vapour that is not there; here the first column has none.

**The fix.** `V3ContinuationLadder.solveStageContinuation`: where the column without steam does not stand on its first grid of four trays and its feed gives under 4 % of vapour (`dryStartKelvin`), its feed starts at the temperature that gives 45 %, and the steam's ramp takes it back to its own as the steam comes in. A column whose first grid stands is untouched to the bit, whatever its feed.

- The ask at 6,300 solves, its draws at 25 % of their sets: 11 % of the feed leaves above the feed tray. The bottoms are at 285 °C.
- The asks at 5,100 and 5,700 are refused still. The first is no column. The second solves without draws alone (below).
- 420 cold starts (gas oil 2 to 35 % converted, 170 to 340 °C, half to one and a half of the steam, no draws and a quarter): 139 solved before, 232 now, and all of the 139 on the path they had.
  As first built, every feed under 4 % was heated: 227, and two were lost. Both have naphtha enough for a cool top: 35 % of the design's oil at 200 °C with half the steam (3.8 % vapour dry, top tray 81 °C) and 10 % at 230 °C (2.1 %, 116 °C).
  They stood from their own temperature, and from the heated feed, some 200 K hotter at the top, the steam's ramp did not come down to them, in steps of 10 K neither. The first is a column that solves round 200 °C; the second solves at that one point alone, not 1 K beside it nor on its feed rounded to four digits.
- The least dry vapour of a column that solves in the test classes is 5.0 % (T-301).

**The draws end at none.** On the plant's next run T-501 was refused at each of its three asks. *Measured* by direct call on those asks at full precision. The work is counted in the solver's checkpoints.

| Asked at | Oil in | What the draw trays hold without draws | Before | Now |
|---|---|---|---|---|
| 5,000 | 35 mol/s, 106 °C | no column (below) | refused, 5.3 million | refused, 2.9 million |
| 5,600 | 60 mol/s, 227 °C | 1.6 mol/s under draws set for 20 | refused, 14.7 million | no draws, 0.4 million |
| 6,200 | 86 mol/s, 313 °C | 23.8 mol/s under draws set for 29 | out of time in the game; half the draws, 19.7 million | half the draws, 0.9 million |

- A draw gives at most what its tray has. The column without draws solves cheaply, and its trays say which shares can: `ColumnSolve.lowered` solves it as soon as the set draws fail for a dry tray, tries the shares within two thirds of what it holds, and takes it as the answer where none of them solves.
- A running column without pumparounds that solves from nothing takes the column without draws first, and leaves the set draws out where they are over what its trays hold: their failure costs ten to thirty times as much, and it was the time of the third ask. The next solve starts from that answer and begins with the set draws again.
- Two thirds is *measured*: on 100 feeds (first oil to half converted, 230 to 350 °C, half the steam and all of it) the largest share that solved is .63 of the supply.
- Where the column does not solve without draws the least share is solved for the same reading. Where that fails too nothing else is tried: in none of the hundred feeds did a larger share solve then.
- Of the hundred, 92 run and 8 are refused, 5 of them without draws and 2 at a share where the shares alone gave nothing. The work is half of the old ladder's: 243 million for all of them against 489, the dearest 7 against 20.
- A cold start near its limit is a matter of chance, before and now: the first oil at 350 °C over half the steam solves 1e-5 K lower and is refused at 350 °C itself. The next ask has another feed.
- One failure was computed twice. After the hotter start of this section failed on its draws, the calculator began again on the other condenser branch, whose own start failed as the first had; its hotter start came back to the first branch and repeated every step. A hotter start that fails on its side draws is now made once (`CondenserAttempts.allowsHotterStart`). The other branch is still tried at the feed's own temperature, and a column without draws gets its hotter start on both: one in the 420 below stands there alone.

**The ask at 5,000 is no column.** Mixed with its steam the oil comes to 115 °C, the steam's dew point at 1.74 bar, and 2.9 of the 13.6 mol/s of steam condense. That water leaves with the bottoms. The column's model sends all steam over the top: under a feed at 106.6 °C it has no solution, with draws or without (followed down from 107 °C in steps of 0.02 K; the traces of amine in the feed change nothing). It is refused, and the next ask answers.

**Open.** An ask sooner than 600 ticks after a refusal, for the oil warms by 120 K between two asks. Water in the bottoms of a column whose steam condenses: steam that condenses on the feed taken as bottoms, its heat given to the feed.

**Tests.** `ColumnDrawShareTest.theFirstOilStartsAColumnThatBoilsOnlyOverItsSteam`, `aStartThatStandsIsNotHeated` (the first of the two) and `aColumnWhoseDrawTraysAreDryRunsWithoutItsDraws` (the ask at 5,600, with a bound on its checkpoints); `ColumnSolveTest.theDrawLadderEndsAtNoDraws`.

## 6. The layering of the absorber's efficiencies

`V3AbsorberEfficiencies` imported the network's `MixtureViscosity` (since fa24e7f52); the column may read the kernel and the materials, not the network. The dilute vapour's law is now `science/material/DiluteVaporViscosity`, and both read it. No result moves.

## 7. T-502: a full gas outlet that starts again from nothing (2026-12-27, U-500 alone)

**Expected.** The gas side of an absorber is a pipe with a tower's volume. When the line behind asks for gas it gets it at once, as much as it takes at the tower's pressure and no more than the tower holds.

**What the code did.** T-502 stood full and gave K-501 2 to 5 % of what it asked; the flow came back by 1.5 a cycle over 1,300 ticks (*measured* by the plant thread). An outlet's rate is its account over two cycles, but at most twice the column's last make
(*read*: `giveRate`). A full account cuts the make down to what left. So the outlet gives twice the make, and the column makes what the outlet gave: after a moment of almost no flow both start from there.

- Why 1.5 and not 2 (*reasoned*): the line's slices lie across the column's cycles. With a share p of a cycle's gas on the new rate, the growth x solves x² = 2px + 2(1-p): 2 for p = 1, 1.62 for a half, 1.5 for a quarter.
- Why 8 cycles were held and not 4 (*read*, not traced): the buffer is of the larger make, the design's or the last cycle's, and an outlet that still holds more keeps the buffer it had. One cycle at twice the design's gas makes it 8.

**The cure** (`ColumnOperation.giveRate`). An account that holds more than the whole buffer of its last make was filled by a larger make. It gives by the make its buffer is of. One line in the law of every outlet; nothing is saved, no mode, no word.

- Gone: the rule for an outlet into which next to nothing was made (section 3), which let the account leave in one cycle. The new line covers a shut outlet. `LEAST_CYCLES` stays as the measure of a stream.
- S45's aim of one cycle at the gas inlet stays: it is what keeps the surge through the trays small.
- The reactor's law (`UnitCut.outflow`) does not fit in its place: it holds 1.25 to 2 cycles and gives the credit flat; a treated gas's account covers the phase of its line with 4 cycles and floats. The two agree where it matters: a full account gives by its stock.
- An outlet with a receiver (a distillate, a sump) has the same law and so had the same circle (*read*): at 2 % it gave 4 %. It now gives at most twice its buffer's make, from a shut line too, where it gave its whole receiver, 24 cycles, in one. No run test of a
  column with a condenser moves: the printed runs of `ColumnRunTest` and `ColumnTagsTest` are the same line by line (*measured*).

**Measured**, rig of `AbsorberRunTest`, 10 cycles full, then all of it asked; flows over the steady one, five phases of the line:

| Behind the outlet | Flow in cycles 1 and 2 | Later least | Most in the line | Most through the trays | Treated gas, ppm of H2S (3.6 at rest) |
|---|---|---|---|---|---|
| Valve, from 2 % | 2.00, 1.75 to 2.00 | 0.92 (cycle 6 or 7) | 2.00 | 1.28 | 3.6 at four phases, 329 at one |
| Valve, from shut | 2.00, 1.80 to 2.00 | 0.91 | 2.00 | 1.40 | 3.6 at four phases, 781 at one |
| Compressor of 1.07 times the volume, from 2 % | 1.07, 1.07 | 1.07 | 1.07 | 1.00 | 3.6 |

Before S45 a reopened line drew 4.3 times the gas through the trays at 4,150 ppm, after it 1.6 times at 1,360. A line 20 % short for a long time, opened again, still draws 1.32 to 1.60 through them. The line itself can now see twice its flow for two cycles where it stands open:
the tower's stock, at the tower's pressure.

**Tests.** `AbsorberRunTest.aFullAccountGivesWhatItsLineAsksAgain` and `aFullAccountGivesWhatItsCompressorAsksAgain` are new; the class's 21 others stand with no stored number moved, `aLineThatTakesLessReachesTheGasLine` and the shut outlet's among them. `ColumnRunTest` and `ColumnTagsTest` 108,
`AmineColumnRunTest`, `SourWaterColumnRunTest`, `ColumnFeedLevelLoopTest`, `ColumnProbeTest`, `SimulationTimeTest` and `VacuumUnitPlantTest` pass. All by direct call. The plant thread's saves were not loaded: they need a server's level. **Waits for Gradle:** U-500 alone, which is the proof.

## 8. A total condenser that the audit refused (2026-12-29, U-400's fractionator)

**Expected.** Naphtha with no light ends, cooled to 45 °C at 1.6 bar, is all liquid. The drum gives no gas: an ordinary total condenser.

**What the code did** (*measured*). The column solved (residual 1e-14) with a liquid-only drum, and the audit refused it: "outlet TP flash requires a vapor phase". So at 35 to 65 °C and at 1.3 to 2.2 bar, with a draw and without. `liquidCondenserPhase` starts the audit's own flash with the
liquid's composition for both phases. This cold naphtha has one root of the equation of state, so both are one fluid and every K is 1/(1 - water share) = 1.0638. All K over 1 read as "all vapour". It is the trap that `b169223c9` cured in the seed.

**The cure** (`V3AcceptanceAuditor.flashAtWaterMoleFraction`). In its first pass, where the two starts are one fluid (`apart`, `oneRoot`, `ONE_FLUID`), the plain flash says at the hydrocarbons' own pressure whether this fluid splits, as the tray check does. No split: that is the phase. A split: its two compositions are the
start. No new number. Starting from Wilson's K alone does not do it: there is no vapour root to land on (*measured*).

- *How the one fluid is named* (*read*, `V3FeedFlash`): Wilson's K puts it outside its two-phase bracket, under the bubble point a liquid and over the dew point a gas, and the stability test confirms that it is one phase. A gas where the drum must give liquid is still refused, with the same message.
- *Calls of the audit's own flash* (*counted*, before and after): medium crude preset 18 audits, 16 fugacities, no plain flash, both; the fractionator of the raw oils 17, 18, none, both; the fractionator of the stripped oil 66 audits and refused, now 10 audits, 20 fugacities, 10 plain flashes and accepted.

**Tests.** `V3HeavyFeedStartTest.aFractionatorOfAStrippedOilGivesNoGas`: six settings, no gas, the oil out as liquid the 29.85 kg/s that came in. The picks (186 classes): no accepted column moves and no reference moves. `V3SteamFeedContractTest`'s stand-in property model had no flash and got one, one phase whatever the composition.

## 9. The drum refuses no column, and a condenser that condenses nothing gives no reflux (2026-12-29)

**Expected.** A condenser set above the dew point of the overhead condenses nothing: no reflux, the overhead leaves as gas, the trays over the feed are dry, and the column still runs. A drum whose liquid would give some gas is a stream the line behind it
flashes, no reason for a column to stand still (the owner: "should not enforce it at all").

**What the code did** (*measured*, two ordinary columns). A light one (100 mol/s, 4 bar) ran to 361.5 K and a naphtha column (2.5 bar) to 435.2 K; every setting over that was refused, "NONCONVERGENCE" on the grid of 4 trays, the drum's flash "VAPOR, not two-phase". Their columns without
reflux converge at once, top trays at 361.6 and 436.7 K. Only the condition `chemistry() != null` of `V3IdleCondenser` kept them out: nothing in that route needs chemistry.

**The cure.**
- *The order.* A calculation runs as before. Only where all of it is refused, the plant's ladder of draws, duties and pressure included, does it run a second time (`V3DrumAsSolved`). So no accepted column can move.
- *No reflux.* In the second run each request first asks its column without reflux. It stands where the flash of its overhead at the set temperature is all gas, water beside the oil counted; where a little condenses it is a start for the one with reflux.
- *The drum.* Where a converged pass was refused for `CONDENSER_PHASE` alone and the other branch does not solve, that pass is published, the check a notice that says what the flash found.
- *Of two that stand, the nearer.* At 436 K the naphtha column's only converged pass is a total condenser that calls 60.7 mol/s liquid where the flash says gas. The column without reflux would condense 0.65 % of its overhead: it stands in the other's place, for its drum is the nearer to its flash.
- *Heat.* The table without a distillate takes no condenser duty; what the two property packages differ by goes to the bottoms, as an amine column's does (`SplitTable.idle`).
- *The next solve* starts on the side the last one stood on, and changes sides where the set temperature does.

| Naphtha column, set temperature, K | Before | Now |
|---|---|---|
| 435.2 | 0.159 mol/s of distillate | the same |
| 435.4 to 436.4 | refused | no reflux; 1.4 to 0.14 % of the overhead would condense, as a notice |
| 436.6 and over | refused | no reflux, 88.1 mol/s of gas, 11.9 of bottoms |

A crude column with steam and two side draws over the feed at 620 K: the draws stand on dry trays and give nothing, by the ladder that lowers them; gas at 616 K, bottoms at 549 K. Its cycle keeps every mole and joule.

**Left.**
- A steam stripper between 612 and 616 K, just under its top tray's 616.1 K, is still refused: no pass with reflux converges there, for other reasons than its drum, and its column without reflux would condense a little. As before this change.
- A drum that condenses water and no oil has no form in the solver.

**How often** (*counted* over 130 of the 132 test classes of the picks that solve columns; the sheets of U-400 and U-500 were not counted, and their columns are accepted). The six columns that publish by the rule are those of the new tests. No column of a test world, a preset or a sheet does: none was refused. About twenty requests that other tests expect to be refused run a second time, and all stay refused.

**Tests.** `V3DrumAsSolvedTest` (6) and `ColumnWithoutRefluxTest` (2) are new. The picks since `9fa78b41e`: `columnGates` 69 classes and 455 tests, `equipmentGates` 1 and 41, `holdGates` 15 and 108,
`test` 122 and 987. No reference moves and no test that expected a refusal changes. Two fail, both known: `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese` (the translation commit) and `HydroResidueUnitTest.theSheetMakesThePlansProducts` (the oil's yield, 96.8 % against 97).
The left-out `HydroDieselUnitTest.theUnitIsSizedAgainAndHoldsCokedCatalyst` fails on a stored size (methane 4.44e-4 against 6.79e-4), the same on the column code before this change.
## 10. A passing column is one stage (2026-12-29, U-500's fractionator)

**Expected.** A column gets oil before its trays work. The feed flashes in the flash zone: hydrogen and steam go over the top, water settles in the boot, the oil runs down. A real start vents the gas and drains the water before the column makes products.

**What the code did.** A cycle whose table does not split the feed sent all of it to the bottoms, gas and water too. T-501's store took up a start's hydrogen and water. At the outlet's pressure that content is part vapour, so P-503 drew a foam until the store had turned over.

**The rule** (`ColumnCycle.pass`, `StageFlash`; ruled 21:54). One stage for every column, with no new mode and no number of its own:
- The feed flashes with its own heat at the top's pressure. The liquid goes down. The vapour is cooled to the condenser's set temperature: gas to the gas outlet, water to the boot, condensed oil to the distillate.
- No condenser: the vapour leaves as it is. No distillate outlet: the condensate goes down, and the bottoms stand at no more than their boiling point.
- The reboiler heats every column's bottoms up to their boiling point. Live steam goes into a sump of water alone.
- The condenser never heats, and its room limits the feed. Side draws and pumparounds give nothing.
- An outlet's buffer, 24 cycles of its make, is of what the pass makes, where that is more than the table's (`ColumnCycle.Pass`). A table that splits nothing gives the gas outlet none, so its room was 0 and the column took no feed (*measured*,
  `SourWaterColumnRunTest`). A table of another feed would have choked a pass as well.
- The boiling point of a water sump is of all it was fed; what left by another outlet takes its own energy out of that limit.
- `SplitTable.unboiled` names the gas outlet. No saved field and no format number moves: products are a list.

| One stage, by feed temperature *(computed)* | 360 C | 260 C | 160 C |
|---|---|---|---|
| T-501's condenser (19.1 MW at rest) | 25.8 MW | 2.6 | 0.2 |
| Distillate, share of the feed's moles | 48 % | 11 % | 1 % |
| Density of the bottoms at the outlet | 699 kg/m3 | 764 | 819 |

**The water columns do not start later** *(computed: the stored feed from 54 and 45 C, a share of the reboiler's duty, the bottoms warming the next cycle's feed through the exchanger)*

| Share of the duty | T-601, all down | T-601, one stage | T-701, all down | T-701, one stage |
|---|---|---|---|---|
| 50 % | boils after 1 cycle, sump 96.6 C | 1, 96.6 C | 1, 90.9 C | 1, 90.9 C |
| 30 % | 4, 120.6 C | 4, 120.9 C | 3, 106.0 C | 3, 106.0 C |
| 20 % | never, 117.5 C | never, 118.1 C | never, 107.4 C | never, 108.0 C |

**Open**
- While a column passes, its distillate is off grade. A real plant sends it to slop; here it goes where the distillate line goes. The side draws give nothing.
- A real cold oil column given stripping steam gets water in its bottom. The model does not take the steam then.
- A table saved without the gas outlet sends its gas down until the next table.
- A column with no gas outlet still sends its gas down while it passes, so the fault stays for such a column.
- A store that took up gas and water in a world saved before this is only diluted.
- For the merge: the tutorial says what a column gives before it runs on its trays.

**Tests.** `StageFlashTest`: a hot feed with water and hydrogen leaves a liquid at the outlet's pressure, its hydrogen in the gas and its water in the boot; a cold dry feed goes down whole; a column without a condenser; ions; the boiling point.
`ColumnCycleTest`: each outlet's stream, no boot, no distillate, the condenser's water and air, a full outlet, the reboiler, each with moles and energy closed.

**Open rows** (2026-12-29, not in the tree).
- U-400's T-402 and T-403 are refused on states of the unit's start (*measured* by direct call on the feed of tick 6,801). A column is first solved without its steam; there 27 % of T-402's feed is vapour, but 24 % is hydrogen and hydrogen sulfide that no condenser condenses, so the start does not stand, and the hotter start of `dryStartKelvin` counts that gas as vapour.
  Approved: count only the vapour a condenser can condense, and try the hotter start wherever the ladder without steam fails. Tried in direct runs: T-402 solves 30 to 170 K of heat colder, T-403 at 80 K colder. With two or three times the gas and a feed under about 515 K the steam's ramp still fails, in patches.
- What a request that stays refused costs with the second run of this section, in ladders and Newton iterations, is not counted.

## 11. A column's store boils what it cannot hold as liquid (2026-12-30, T-501 and P-502)

**Expected.** Water that a cold start leaves in a fractionator's sump boils when hot oil comes, and leaves by the top. The sump holds oil at its boiling point, and the pump under it draws a liquid.

**What the code did.** A cycle's bottoms joined the outlet's account and nothing looked at the sum. At the end of the fifth joined run T-501's store held 26.4 t at 306 C and 1.71 bar with 24.9 kg of water: 0.85 % of its moles were vapour. At the tee over P-502 that is 17 % of the volume, the pump's head falls to 3 % of its own, and it stayed CLOSED for 9,000 ticks.

**The rule** (`ColumnCycle.settle`, `StageFlash.rises`; approved 01:16). Once a cycle's bottoms joined it, the store is what a flash of its contents leaves as liquid, at the bottoms' pressure and with its own heat. One rule for every column, passing or on its table, with no number of its own.
- What boils off goes where a pass's vapour goes: through the condenser to the gas outlet, the boot and the distillate. It passes no tray. What has no outlet stays. A column without a condenser gives it to the gas outlet hot.
- It leaves with the cycle's other products, so an outlet's log still has one entry a cycle. Its tags go by the split's own rule. What the water carries is salt and ions and stays: at first a trace of it left with the steam (4.6e-8 of 29 kg of chloride), and three picked tests said so.
- The condenser is owed the heat. Its room does not hold the vapour back, for the store is not feed. The largest seen is 58 MJ, 3 s of T-501's condenser.
- An absorber is left out: its sump stands under its own gas.

**How much water stays** *(measured)*. The oil dissolves water. T-501's store gives 10.4 of 24.6 kg in the first cycle, and 33 kg of oil with it. 14.2 kg stay dissolved, 0.8 % of the moles, and leave with the bottoms over some 200 cycles. "None" is not what the thermo engine says.

**Which columns it moves** *(measured on the nine columns of that end state)*: T-501 alone. Eight stores hold no vapour, those of the four water columns among them.

**P-502** *(measured, 20 s intervals chained from the saved state, its speed set by hand)*

| | Store as it was | Store settled |
|---|---|---|
| Gas at the tee, by volume | 17 %, falling to 4 % in eleven intervals | 0 from the first |
| P-502 at 79 % speed | CLOSED | turns on its law, 0 kg/s: its head there is less than the line asks |
| At 91 % | not run | 24.0 kg/s |
| At 97 % | not run | 41.1 kg/s (its set is some 40) |
| At 100 % | on its suction limit, 14.7 kg/s | 47.9 kg/s |

So the pump also needs its drive to go over about 88 %; that is the plant's.
One case is held: 100 or 92 % speed in the first interval, with cold water in the leg and an empty line at 135 bar ahead. Ways up from 79 % pass or are held as well: section 14.

**Not removed.** A pass still caps its bottoms at their boiling point: the reboiler needs that number, and a water sump's is its column's own.

**Tests.** `ColumnCycleTest.aStoreGivesWhatBoilsToTheOverhead`, `StageFlashTest.freeWaterBoilsOutOfAHotSump`, `ColumnTagsTest.theWaterOfAColdStartBoilsOutOfTheBottomsStore`: moles, tags and energy over the world.

## 12. A gas that strips a trace took the whole sump (2026-12-30, T-302 and T-502)

**Expected.** Lean solvent carries dissolved nitrogen, 5e-5 of its moles, and a gas without nitrogen strips it. The gas gains 2 mmol/s and the liquid stays. Rich solvent is lean solvent and the gas taken up: 1.35 + 0.05 kg/s.

**What the code did.** `caught` paid for what the gas stripped with a share of the whole sump, large enough to hold that much nitrogen. The sump holds almost none, so the share was all of it. The liquid went to the gas inlet's account, and the next cycle made it bottoms again. Two faults came of it:
- The rich solvent's line had already been planned on that sump. Its booking found nothing, was clamped, and the liquid existed twice: 1,382 OVERDRAWN lines in the fifth joined run, some 700 kg in T-302 and 1,870 kg in T-502 *(measured by the plant thread)*.
- Where the sump held too little, a share of the lean solvent's account went the same way, so the inlet's valve opened over its set: U-500's 8 %.

**The cure: two rulings, one change.**
- *The compound alone.* The gas takes the compound it strips and moves no other. An amine that held it stays, freed.
- *Never from the sump.* A cycle keeps on the trays what the gas will strip until the next one, before the rest goes down (`Step.stays`). It stands in the gas inlet's account: two cycles' worth, at the gas that comes or the design's. The gas takes from there, and only a gas that comes faster takes from the lean solvent's account.
- So nothing but an outlet's own line takes from its account while a slice runs. A cycle runs after its lines have booked, and a slice is planned after its cycle. *(Read: every change of an account in `ColumnOperation`.)* An outlet cannot be asked for more than it holds, and no booking has to be cut back.

This departs from the order ruled (the bottoms first, then the solvent): taking even the one compound from the sump would overdraw the line of it.

**Measured**, U-300's case with 5e-5 of nitrogen in its lean solvent (`AbsorberRunTest.aGasStripsTheNitrogenAndLeavesTheSolvent`)

| | |
|---|---|
| Lean solvent, set 1.3509 kg/s | 1.3508 |
| Rich solvent, expected 1.40 kg/s | 1.399 |
| Its account, aim 40.5 kg | 40.5 to 47.3, a cycle's solvent apart |
| Nitrogen in, and out with the rich solvent | 2.3e-3 and 2e-7 mol/s |
| Treated gas | 8.2 ppm, steady |
| Overdrawn | none; moles and energy close to 1e-14 |

**Why T-302 lost its treating.** Measured in the log: the overdraws come in every second from tick 9,900 on, and the treated gas goes from 2.4 to 182 ppm between 10,269 and 10,869. Read: the sump's liquid that waits at the gas inlet goes down first and fills the sump's room, so the cycle's own solvent is cut (PRODUCT_FULL, the last status line). The saved end state agrees: the sump holds 636.8 kg of its 633.9, and the last cycle took 1.10 kg/s of the 1.32 set. OFF_TABLE says that a solve is pending, no more; none was refused.

**From that end state with the cure** *(measured on the saved tables, gas and accounts, 300 cycles; the lines stand for themselves as the two valves' laws, not as solved networks)*

| | Treated gas, ppm | Lean, set and settled, kg/s | Rich, kg/s | Sump, kg |
|---|---|---|---|---|
| T-302 | 92 in the first cycle, 2.07 from the second on | 1.321, 1.321 | 1.370 | 637 to 329 |
| T-502 | 1.00 | 6.643, 6.643 | 6.945 | 1806 to 1667 |
| T-401 | 0.63 | 14.11, 14.11 | 14.66 | 3518 |

A joined run has to confirm it.

**A result that moved.** `anAbsorberComesUpByItselfAndRests`: the rich line rests later. The start's dissolved hydrogen washes out of the sump and the line over some 290 cycles, no longer stirred by the sump's own liquid. The test waits 400 cycles where it waited 200; the line then rests in 169 of 200 (it was 109; the bound is 100). At the old wait it was 64.

## 13. A line that takes more than its account holds (2026-12-30)

**Expected.** What the column holds, gave and took closes whatever the lines do.

**What the code did.** The booking emptied the account at 0 and the line kept what it took. The excess was made: moles, tags, and no energy for them. Only a counter and the OVERDRAWN line said so. Section 12 rests on a reading that no plan can ask for more; exactness must not.

**The cure.** What the line took beyond the account is owed by its station, with the energy it left at and its tags. The next cycle's make pays it before it joins the account; what is left stays owed. For the gas space the gas inlet's station owes, and what the gas brings pays. The debt is a fact: it is saved, and a dismantled column books what it held less what it owed. The OVERDRAWN line stays. A debit's energy is now the share of the moles that left the account, no longer of the moles asked.

**Tests.** `ColumnTagsTest.aLineThatTookMoreThanTheAccountHeldIsPaidByTheNextMake`: the bottoms' account is emptied ahead of 7 of 20 bookings, 0.74 mol taken beyond it in all; every compound, every tag and the energy close to 1e-9, and nothing is owed at the end. `whatAColumnOwesIsSavedAndLeavesWithIt`; `AbsorberRunTest.whatTheGasTookBeyondEveryLiquidIsOwed`.

**Dust.** The gas space counts what is beyond 1e-12 of its stream as an overdraw, as an outlet's booking does (`PortPlan.DUST`). T-302's two lines at 1e-45 mol log nothing; the amount is owed as any other.

## 14. P-502 started on a leg of water (2026-12-30: cured, option B)

**Expected.** 1.4 kg of water stands in the tee under T-501's outlet. The pump draws it, oil at 580 K follows, and after a second the leg is full of oil: 24 kg/s at 91 % speed, 41 at 97 %.

**What the code does** *(measured, 20 s intervals from the fifth run's end state, store settled)*

| Speed, interval by interval, % | Result |
|---|---|
| 92, or 100, at once | held in the first interval |
| 79, 92 | held in the third, or the second (another make of the column) |
| 79, 97 | held in the third |
| 79, 91 | 0.03, 0.20, then 24.1 kg/s, steady |
| 79, 100 | 0.03, 23.7, then 47.9 kg/s, steady |
| 85, 88, 91, 94, 97, 100 | 0.17, 2.7, 24.1, 33.4, 41.1, 47.9 kg/s |
| 79, 82, 85, 88, 91, 94, 97, 100 | the same, the water gone in the fourth |
| 79, 100, 100, 79, 92, 79, 97 | once the water is gone: 27.5 kg/s at 92 % and 41.2 at 97 %, straight from 79 % |

So the water is the cause, not the speed. Every ramp tried passed. Section 11 said that every way up from 79 % passes; that was wrong.

**Why** *(measured in the solver's trace, but where marked)*. The first oil brings the water to its boiling point, 398 K at 2.35 bar. From there some 4 g of oil make 28 % of gas by volume *(calculated)*, the pump's density falls, and its head no longer reaches the 135 bar ahead. Three states take turns within a step:
- on its law the Newton fails, in 56 of the 78 passes that follow a pass on the suction limit. In most of the others the line runs backwards;
- the failed iterate has the suction under its floor, so the pump goes on its suction limit;
- there its head is short of what the line asks, so it goes back on its law.

T-501's oil stands at its boiling point in the fitting above and flashes with it. Steps are refused down to 1.5e-5 s, and the interval ends on its deadline.

**Why no cure is built.** A start point nearer the root would let the step pass, but the end state is a pump bound by steam: a pump's head halves at 8 % of gas *(read: `GasEntrainment`)*, and steam in a tee has no way out but through the pump. Whether it stays there is physics the network does not state. In a plant it rises back into the column.

| Option | Effect | Assumes |
|---|---|---|
| A. A flooded suction vents itself: gas in a fitting under the vessel that feeds it goes back up while the pump cannot lift it | the water leaves as steam within a minute or so, and the pump lifts at any speed | a rise velocity of bubbles in the leg |
| B. The pump is shut for the step in which neither its law nor its suction limit has a root | no hold; the pump may stand bound, and says so | nothing, but the unit may not come up at that speed |
| C. The plant ramps the pump | every ramp tried passed; other plants stay exposed | nothing |

Recommended: C now, for it is the unit's own flow controller, and A as a piece of its own.

**Taken (main thread, 2026-12-30):** first C, then B in its place, after run 8 of the joined world: the ramp did not carry the pump. With the pump standing the leg is at rest, and gas in a line at rest already rises out (S48), so B with that rule does what A asks.

**Built.** Two rules in the pass loop (`DeviceModes`, `MoverSuction.lock`, `PassiveStepSolver`):
1. *Bound by gas.* A converged pass on the suction limit finds the pump's head short of what the line asks and gives it back to its law. If the next pass fails on that law with the suction under its floor, the pump has neither root: it is shut for the rest of the solve, as one that starts on gas is. A pump whose limit pass stands is not touched. No count and no tuned figure.
2. *The bleed shuts first.* Where a pressure valve under its set lets its drain's gas back in the same pass in which a pump would leave its suction limit, the valve shuts and the pump is judged again. Without this the pump of section 16 was judged on gas from the bleed's drain, and stood shut for good at 450 to 720 passes an interval.

The ruling names a pump that goes to its limit and back "with no converged pass between". That does not occur: a pump leaves its limit only on a converged pass. Rule 1 is the fact that does.

**Proof** *(measured, on the saved jobs, 20 s intervals)*

| Start, % | Before | Now |
|---|---|---|
| 92 at once | held in the first | bound in the first, 10.5 in the second, then 27.3 kg/s |
| 100 at once | held in the first | bound in the first two, then 47.8 kg/s |
| 79, 92 | held in the third or second | bound in the second and third, 21.6, then 27.3 kg/s |
| 79, 97 | held in the third | bound in the second, 16.4, then 41.0 kg/s |

The leg vents by the rule that exists: the tee's gas is gone by the interval in which the pump lifts. `joined-5801` itself solves with and without the cure (44 passes); six intervals on, the old solver is held at its deadline (1,852 passes) and the new one passes (103). Fourteen intervals run on, none held.

**Not cured** *(measured)*. A scan of 72 small legs with three made-up oils, 600 passes allowed an interval: 48 were held before, 46 are now. In the one that was traced the pump stands on its limit with the bottoms valve at its set, and the Newton itself stalls there; no mode takes turns with another. Of the lightest oil 6 of 24 are held, of the two heavier 20 of 24 each. The plant's own jobs do not show it.

## 15. A solve refused for more steam than feed (2026-12-30, T-501)

**Expected.** A column takes more moles of steam than of feed where the plant gives it that: a stripper does. One short of feed runs on its table at the lower feed.

**What the code did.** The solver's input check refused more steam than feed, and the design editor refused to take it. No physics sets that limit; the check came with steam stripping on 2026-09-01. T-501's steam is 0.382 mol per mol of feed and is cut with the feed. But its feed's water enters as steam at the feed tray and is not counted as feed *(read)*, so a feed of more than some 31 % water by moles was refused *(calculated; the refused asks of the joined run are not stored)*.

**The cure.** Both checks are gone. A solve that does not close is refused as any other, in its own words.

**Measured** on the 40-tray literature column: solved, its audit accepted, at 1.04, 1.36 and 1.81 mol of steam per mol of feed. T-501's own ask has not been tried.

**Tests.** `V3StageContinuationTest.aColumnTakesMoreSteamThanFeed` (1.36), `ColumnSolveTest.aFeedWithMoreWaterThanOilSolves` (its water and the sump's steam 1.05 times its oil).

## 16. P-502 outruns its column: held at 94 % speed (2026-12-30: no hold since section 14's cure; the pump goes in turns)

**Expected.** T-501's bottoms valve gives 23.4 kg/s, and P-502 at 94.1 % would take 34. The pump draws its suction down to where the oil boils and passes what comes, 23.4 kg/s, for as long as it runs that fast.

**What the code did** (*measured*: save `joined-7801`, island 16985, one interval solved again). 346 solves and 3,604 passes, about the worker's whole limit of 45 s, so the same job ends just inside it or is held. The pump goes round:
1. it runs, and its suction tee falls from 238 to 53 kPa, with 6 % of gas in it and 48 % in the fitting above;
2. the next step reads that gas at its start and gives the pump no lift at all (0 kPa, where it had 15,700). The line runs back, the pump shuts and the leg fills with oil;
3. the step after finds no gas and the full lift. The pump takes 34 kg/s of the 23.4, and its law and its suction limit take turns while the leg boils down: 884 of the 904 failed passes are on the law with the bottoms valve at its set.

**Not the valve rule of section 44 in the network's review** (*measured*). The solver before `1475c83ad` takes the same steps to the same refusals. `joined-5801` ends in both, with the same 44 passes. The bottoms valve never stands behind another.

**Cause.** The gas that a pump's own pull makes is read as gas that reaches it. At the suction limit that pull is the state itself: the gas there is what holds the flow to what comes, and does not bind the pump. Why the lift is whole in the first step (4 s, 5.8 % of gas) and nil in the second (8 s, 5.6 %) is not traced;
a longer step counts more of the gas that stands above the tee (*candidate*).

| Option | Effect | Assumes |
|---|---|---|
| A. A pump that outruns its supply starts the step on its suction limit; gas its own pull made does not take its lift, gas that arrives does | the state above, in any plant | that the two gases can be told apart: by the flash at the pressure before the pull |
| B. P-502 keeps to the 98 % of T-501's bottoms the unit's own program allows it, or its drive holds a least suction pressure | the pump does not outrun its column, as in a real unit; other plants stay exposed | nothing |

The program that keeps P-502 at 98 % of the bottoms is in the plant (*read*: `HydroCrackerRig.RECYCLE_SHARE`), and in this save it did not: the pump is set to 0.0530 m3/s where the column gives 0.031, and the bleed that should pass the rest is shut. Why is not traced.

Recommended: B now, A with the self-venting suction of section 14, for both are about gas in a pump's leg.

**With the cure of section 14** *(measured)*. The same job takes 34 passes for 3,604, and the fourteen intervals after it 10 to 14 each, none held; before, the second was held. The pump now goes in turns: one interval on its suction limit at 23.4 kg/s, all the column gives, and one that ends with the pump bound, at 14.0 kg/s on average with 2.2 through the bleed. That is 18.7 kg/s over the two. Options A and B above stay open for the rest.
