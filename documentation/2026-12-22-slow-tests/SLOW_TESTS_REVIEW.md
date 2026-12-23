# Slow tests: review

Code commit `7df9f690b`. Every change keeps the arithmetic and its order, or asks fewer questions of a rule whose answer is already settled; no reference moved.

## Where the time went, and what changed

| Test | Mostly spent in | Change |
|---|---|---|
| Desalter salt entry (3 cases), column acid tags | The pump suction limit: each search of p_v and of the clean zone's edge E took 26 PH equilibria, two per pump and step, though the pump stood far from its limit | `ReleasePressure.Search` closes on the same bisection cell in about 9 trials. `MoverSuction.starved` compares first: one or two trials settle that a pump is clear. p_v and E are searched only when a row or a reading needs the number |
| The same, and every network test | Readings of steps nobody reads: flow meters, valve cavitation and wear, turbine moisture, NPSH ratio | `StepObservations.Readings`: finished when first read, which is the interval's last step |
| Cold crude feed at a share of the pumparounds, half duties | The V3 column's band elimination (half), the finite-difference Jacobian (a third) | A row per array with a column in one slot, so the update runs as vector arithmetic (3.5 times faster); the growth maximum reads a row only where its bound passes; a probe takes the properties, equilibrium terms and energies of the phases it leaves alone from the base point; a step after a refused certificate takes its Jacobian and direct solve (48 of 770 steps); a free unknown is looked for first in the rank check |
| Equipment sweeps (sockets, leads, shaft ends, nozzles, sign plates) | Every face against every face or every box | `BoxIndex`, one index for the case fit, the nearest face, the plates and the joints; a facet inside one cell is not clipped |

A pump clear of its limit relies on one physical fact the bisection already used: a liquid that holds no vapour at one pressure holds none at a higher one, at the same enthalpy.

## Why the results are the same

- `ReleasePressureSearchTest`: the search ends at the bisection's pressure to the bit on made curves and on pumped crudes, at less than half its trials.
- `NearestFaceTest`: the indexed ray finds the point a scan of every face finds, 40,000 rays on five machines. `EquipmentLayoutGoldenTest`: every recorded layout unchanged.
- `V3FiniteDifferenceJacobianTest.aProbeReadsTheSameResidualFromTheBasePointsProperties`: every residual bit equal with and without the base point, dry and steamed. `V3PivotGrowthTest`, `V3BandedPivotedSolverTest`: solution, pivots and growth equal to a full-width reference. The first form of the growth bound started from 0 and lost the entries past the extent; the growth test caught it, and it starts from the scaled band's maximum.
- The cold feed takes the same 770 Newton steps and 236 damped fallbacks as before.

## Times

One case at a time by JUnit's clock, in seconds. "Lane" is the 0.44.1 final lane (8 test JVMs); "now" is this code with 2 to 4 test JVMs, other sessions on the machine too.

| Test case | Lane, 0.44.1 | Now |
|---|---|---|
| Desalter salt at the design point | 164.6 | 8.8 |
| Every machine's first shaft end | 157.5 | 12.8 |
| Cold crude feed at half the pumparounds | 97.9 | 25.5 |
| Hot long sump cokes | 85.1 | 13.1 |
| Twice the ammonia in the sour water | 73.8 | 18.4 |
| Every socket on one standard case | 54.9 | 16.2 |
| Column acid tags | 51.6 | 24.1 (in the lane) |
| Salt: a drum beside the desalter | 47.7 | 3.5 |
| Chloride hydrolysis in the sump | 44.8 | 17.9 (in the lane) |
| Every socket's lead | 43.9 | 22.1 |
| Column table at half the duties | 40.5 | 11.3 |
| Desalter save and reload | 36.8 | 14.5 |
| Salt: a reload in the middle | 35.8 | 1.0 |
| Ammonia at twice per acid | 31.9 | 9.2 (in the lane) |

Every case of the lane that showed more than 30 s in this batch's own lane was run again by name with 2 JVMs: all are under 30 s, the longest 25.5 s. In the lane itself 15 cases read 31 to 95 s: other sessions held the processor at 83 to 100 %, and cases this batch barely touches took up to three times their earlier time.

## Tests the lane leaves out

The 23 methods of `left-out.txt` recorded at 28 s or more, run by name (3 JVMs): 21 passed. Ten that pass still take more than 30 s:

| Method | Record, s | Now, s |
|---|---|---|
| `FlowsheetColumnTest.aFurnaceAtItsLimitClosesColdAsFromAFirstEstimate` | 236 | 116.5 |
| `FlowsheetColumnTest.aPumparoundOnAStreamOfItsOwnTakesItsDutyFromIt` | 156 | 69.5 |
| `V3TrayHydraulicsColumnTest.aSlowControlPublishesTheSameProfileAsAnUnboundedOne` | 72 | 56.9 |
| `FlowsheetColumnTest.aFurnaceAtItsFiringLimitCloses` | 55 | 49.3 |
| `ShapeRasterizerTest.everyStorageSizeIsWalkedAndKeepsItsPipesApart` | 42 | 46.6 |
| `ProcessUnitTest.everyShaftEndMeetsAFreeBlockForItsShaft` | 32 | 41.6 |
| `ProcessUnitTest.movingPartsAreTheStillOnesSetGoing` | 34 | 40.3 |
| `CrudeUnitSampleTest$ColumnSizingSampleTest.aNewDiameterMovesTheProcessOnlyThroughTheColumn` | 41 | 39.0 (10.1 with 2 JVMs) |
| `HelpCoverageTest.everyAnchorOfTheStillsTourStandsOnItsPageAtEveryWidth` | 72 | 35.5 |
| `ProcessUnitTest.aPlayerClimbsEveryLadderAndGetsOffAtItsLanding` | 31 | 31.5 |

`ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed` (now a fluid converter of 4 m) and `everyNozzleLeavesAFreeBlockForItsPipe` (now a 1,400 kW motor) failed. `main` at `39b38b80f` fails both with the same message; they have failed since 2026-11-23 and are their own task (OBSOLETE_COMPAT_REVIEW, K2).

## Not changed

- The cold feed stays the longest case. It is one column solve that fails at the set pumparounds and is solved again at half of them, as the check asks; another feed temperature is no shorter (470, 490, 525 K tried).
- `left-out.txt` is as it was.

## Second part: the ten tests the lane leaves out

Code commit `7adf28732`, on `main` at 0.44.4.

| Test | Mostly spent in | Change |
|---|---|---|
| The three furnace and pumparound sheets | 26 of 31 s in column solves whose free-water search was refused: a parametric solve that does not converge runs its 24 steps, each on a full finite-difference Jacobian (10 ms a step) | The parametric solve takes stage-local block steps, as a continuation rung does (3 ms a step); the finite-difference Jacobian still certifies the last step |
| Slow control on the hydraulic correction | A 1 ms sleep at every poll of the whole solve, 26,195 of them; the correction's 1,676 took about 3.5 s, less than the 10 s of the wall clock the test guards against | One wait of 11 s in the middle of the correction, checked to fall in it: shorter, and it now outlasts the old limit |
| Four equipment sweeps | The outermost face behind a sign plate and its brackets, every face asked | `BoxIndex` bins along two axes; the plates' search and `ServiceSurface.ray` ask it; a face behind the best one found is not tested |
| The still's tour | The English language file parsed again for every label | Read once |
| Size all from a new diameter | The coils' march | None needed: 14 s with few JVMs, 39 s only on a busy machine |

Results:

- Free water: the cold furnace sheet's 291 parametric solves and the pumparound sheet's 289 end the same way as before, with the same steps. 24 columns (the default crude and the five tower templates, as authored, 15 K colder at the condenser, and with twice the steam): the same paths and failures, dry columns equal to the bit, wet ones within 2.6e-12 K and 4e-14 of a flow.
- Equipment: the plates, service cases and drawn bodies of 933 shapes are equal to the bit. `NearestFaceTest.aLineMeetsTheFacesAScanMeets` is new: the ray through the index meets the point a scan of every face meets.
- Tests: the classes `select --since 96706a704` picks passed (8 JVMs, none over 17.5 s), then the ten and the edited classes by name. No final lane, GameTest or campaign run for this part.

Seconds by JUnit's clock, 3 JVMs both times; the machine also ran other sessions the first time:

| Method | Before | Now |
|---|---|---|
| `aFurnaceAtItsLimitClosesColdAsFromAFirstEstimate` | 116.5 | 22.5 |
| `aPumparoundOnAStreamOfItsOwnTakesItsDutyFromIt` | 69.5 | 19.9 |
| `aSlowControlPublishesTheSameProfileAsAnUnboundedOne` | 56.9 | 11.4 |
| `aFurnaceAtItsFiringLimitCloses` | 49.3 | 17.1 |
| `everyStorageSizeIsWalkedAndKeepsItsPipesApart` | 46.6 | 21.5 |
| `everyShaftEndMeetsAFreeBlockForItsShaft` | 41.6 | 10.1 |
| `movingPartsAreTheStillOnesSetGoing` | 40.3 | 18.5 |
| `aNewDiameterMovesTheProcessOnlyThroughTheColumn` | 39.0 | 14.4 |
| `everyAnchorOfTheStillsTourStandsOnItsPageAtEveryWidth` | 35.5 | under 1 |
| `aPlayerClimbsEveryLadderAndGetsOffAtItsLanding` | 31.5 | 18.5 |

Side by side on an idle machine, old code and new: the cold furnace sheet 33.3 and 17.0 s, the pumparound sheet 23.1 and 12.9 s, the shaft ends 22.0 and 11.3 s, the ladders 19.6 and 14.0 s.

Seen, not changed: on the Tia Juana column the free-water search is refused at almost every pass because its solves run out of 24 steps, some within a step or two of converging, so the column publishes dry with its dew-point warning. A longer budget could find a wet tray there; that would change published columns, so it is a matter of its own.
