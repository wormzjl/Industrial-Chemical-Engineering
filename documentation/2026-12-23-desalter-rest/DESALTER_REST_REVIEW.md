# Desalter rest: review

Owner, 2026-12-23: "Fix the desalter"; "the desalter should be able to operate with gas, the oil outlet is on the top anyway"; "The desalter outlet is basically controlled by a PCV, there is no reason that it cannot handle gas".

## Expected, and what happened

A steady desalter passes the same crude, wash water, oil and brine every cycle, so its four lines have nothing to solve and should rest. Before this batch all four were solved every cycle, and the desalted-crude line is the largest network of the test world.

## Result

The column test world with both columns, `tools/column-soak`, `clock=false`. Share of samples a line stood at rest (0.44.8 as the last batch's review states it; no samples kept):

| Line | 0.44.8 | Here, 12,000 to 16,000 ticks | Here, 40,000 to 44,000 ticks |
|---|---|---|---|
| Crude to the desalter | woken every cycle | 90 % | 95 % |
| Wash water | woken every cycle | 88 % | 85 % |
| Brine | woken every cycle | 58 % | 92 % |
| Desalted crude, through the preheat train to the column | woken every cycle | 0 % | 58 % |

The outlets rest later than the inlets because the vessel turns over slowly: its start washes out over some hours of process time, and a drift over a thousandth still wakes them. No network was held, no account was overdrawn. At 12,000 ticks 86 of 90 devices give the flow of 0.44.8 within 0.2 %; the others are the control yard's cycling loop (its mean over a full period is the same, 0.514 kg/s) and the vacuum unit's smallest product (1.594 for 1.623 kg/s, still settling in both).

## What was wrong, and what changed

1. **An outlet gave its whole account each cycle.** A credit two millionths smaller was already short of what the resting line takes, so it woke. An outlet now gives what its cycle made while its account holds 1.25 to 2 cycles of it (`LoggedUnitCut.outletRate`).
2. **An outlet's makeup swung for good.** A resting line keeps the makeup it was set to, and the difference from what the unit makes adds up in the account. Set to the account at its wake, the line then gave the same difference the other way, and woke every two to five cycles (measured: the oil's water by 0.15 %; the arithmetic of the rule gives the same). It is now set to what the unit makes while the account is within a thousandth of that (`UnitCut.give`).
3. **The wash water read the crude account at another moment of the cycle.** Both inlets now plan from what the last cycle left. A control loop's new set acts at the next cycle, up to 5 s later, as at boilers and reactors.
4. **A wide-open feed valve woke its line.** The column's feed limit fell slowly from 283 to 242 kg/s over a line that brings 159. An inlet now stands while its valve is wide open, as the solver reports it, and its line brings less than the new limit (corrected the same day, see "Two faults of the first form").
5. **One question for every port.** Desalters, boilers, reactors and columns ask `IslandCoordinator.portPlanned` after each cycle whether a port may stand. The desalter's own waits and comparisons and the boiler's and reactor's own rules are gone.
6. **The accounts' logs were kept back to the last tick a line was planned**, so a resting line's log would have grown to its cap of 4,096 entries. They now go back one rate window before the last cycle, which is all a plan can read. A loaded four-zone reactor keeps 21.5 kB (31.2 kB in 0.44.8).
7. **A loaded unit whose lines were all at rest did not start again** until something woke a line (found by the load test once the lines rested). It starts at the first decision now.

## Two faults of the first form

Found the same day while the cooling tower's lines were built on the same rule ([tower rest](../2026-12-23-tower-rest/TOWER_REST_REVIEW.md)); both are corrected on this branch, in `IslandCoordinator.portPlanned`.

- **A boiler could stay unlit.** Item 4 first judged a valve wide open by the flow alone: the line brought less than both limits. A boiler's fuel limit fell to 3e-17 kg/s with its burner off, the line brought 0.2 % less than that, and the shut valve passed for an open one: it never opened again, and the boiler stood at "NO FUEL". In the test world one of the two steam boilers stayed unlit in two of six runs. The rule now asks the solver whether the valve is wide open. With it the boiler lights.
- **A drained outlet kept a trace.** The allowance for traces let a valve stand at the last trace it gave when its account was empty and its new plan was nothing, so it booked matter the account did not have (24 millionths of a mole over a tower's fill). An outlet planned at nothing now shuts.

## Gas

Gas that comes with the crude, or forms at the held pressure, leaves by the top outlet with the oil, and the field stays on. The rule "gas shorts the grids", its status GASSING and its texts are removed. The first form let the gas out in pulses, from none to twice the mean over eight cycles, because the shares it used were two cycles old; a cycle now keeps each component's gas to liquid ratio and finds the gas for the contents it has (`DesalterTable.split`). Crude with 5 % nitrogen by mole now gives an even 74.29 mol of it a cycle.

## Results that moved

`DesalterOperationTest`, old to new: oil 19.7421 to 19.7393 kg/s, brine 1.25523 to 1.25463 kg/s (the test's vessel is still settling); a step in the crude set reaches the oil after 235 ticks (233); salt removed 0.97797 (0.97799); field with gas in the crude 986 W (0). `HeldIslandCapturesTest`: the two captured islands' feed 128.81 and 77.61 kg/s (161.01 and 155.21), exactly the new law on the accounts they were saved with. No gate's bound was widened.

A desalter in an existing world gives about a fifth less oil for its first cycle or two, until its account holds the quarter cycle it now keeps.

## Checks

- The affected classes since `f0954ba31` (`test`, `holdGates`, `equipmentGates`; without `LanguageFilesTest` and `UnitTextTest`, which wait for the translation commit). First run: 4,842 results in `test` with one failure and 104 in `holdGates` with two: the reactor's memory (item 6) and the two captured islands (moved references). After the fix, every class the four changed files reach: 2,498 results, none failed.
- New tests: `aSteadyDesaltersLinesRest`, `anInletWithItsValveWideOpenRestsThroughAChangeOfItsSet`, `anInletAllButShutOpensAgain`, `aGasOverTheCrudeKeepsItsConcentrationsAndTheFieldHolds`; `aFeedWithGasAtTheSetLeavesWithTheOil` replaces the test that held the field off. A saved and loaded desalter continues bit for bit over 6,000 ticks.
- Server tests by name: 30 in 24 batches (columns, boilers, kettles, towers, reactor, catalyst, control loops, plant sheet, saves, views), all passed.
- The world was measured before item 6. The committed code, run at the game's own pace for 12,000 ticks, gives all 91 flowing devices within 0.09 % of it and the same rest share (53 %).
- The desalter's page drawn from the shipped code (`DesalterPrototypes`): running, no field, no wash water.
- Time is not compared: another program loaded the machine during the runs. The solvers' allocation over the first 12,000 ticks equals 0.44.8's (9.0 GB); the gain comes as the plant settles.
- The final lane, once, on `eded09150` (this batch and the tower rest): 2,803 tests and 199 server tests, none failed; chain-100 exact; the campaign's watch seeds hold where the last stored lane (0.44.8) held, at the same ticks (cold 16 of 18 clean, bundled 14 of 14, coking 30 of 36). Translation commit `72eae4077`.
- Not done: a look in a client.

## Open, for the owner

- **Cooling towers** still give their whole account each cycle, so the makeup and blowdown lines wake every cycle. The same law needs the tower's last credit saved: a format change. Done after this batch: [tower rest](../2026-12-23-tower-rest/TOWER_REST_REVIEW.md).
- **Boiler feedwater, drum and blowdown lines** rest about half the time: the level law answers what the valve's deadband leaves, by 0.13 % every four to five cycles.
- **The steam line to the crude column** never rests: the two units' cycles fall on different ticks.
- **A reactor's effluent** keeps rule 2's old form, since its log holds masses only.
- The status of a woken line reads "WAITING: an exchanger's other side changed" whatever woke it.
