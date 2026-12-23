# Tower rest: review

Owner, 2026-12-23: "Do this task here: Let a steady cooling tower's lines rest".

## Expected, and what happened

A cooling tower at a constant load evaporates the same water every cycle, so its makeup is one constant flow and its lines have nothing to solve. In the test world the makeup went round between 9.415 and 9.456 kg/s for good, and its line and the cooling water loop were solved in most cycles.

## Result

The column test world with both columns, `tools/column-soak`, `clock=false`, 20,000 ticks. Share of samples a network stood at rest over the last quarter:

| Network | Before (0.44.8 with the desalter rest) | Here |
|---|---|---|
| Makeup line | 30 % | 100 % |
| Cooling water loop | 28 % | 100 % |
| Outfall (pure water makeup: no blowdown) | 100 % | 100 % |

Over 12,000 to 20,000 ticks all 91 flowing devices give their flow of before within 0.07 %. No network was held and no account overdrawn.

## What was wrong, and what changed

1. **The level law took its whole error back every cycle.** A valve holds its set within a thousandth, so there was always an error of that order, and each plan overshot the balance by as much as the last fell short. Within a thousandth of the set the rate is now the balance alone, and it stands while a valve could not tell the two apart (`InventoryControl.steady`). Past that the old law acts unchanged. The salts law of the blowdown follows the same rule: with hard water each of the two moved the other.
2. **The level was read from a state that stands still at rest.** A resting network advances its contents but keeps its last solved state, so the level showed no change for some cycles and then dropped by all of it at once. It is now read from the contents (`TowerCut.sample`).
3. **An outlet gave its whole account each cycle.** The two outlets now follow the law of the desalter, the boiler and the reactor, which moved to `UnitCut` for it. The tower saves the last credit to each.
4. **The tower's own comparisons are gone.** It asks `IslandCoordinator.portPlanned` after each cycle, as every other unit does. This found two faults in that rule, corrected on the desalter branch ([DESALTER_REST_REVIEW.md](../2026-12-23-desalter-rest/DESALTER_REST_REVIEW.md), "Two faults of the first form").

Ruled out by measurement: a correction spread over many cycles (2 % of the balance, or a tenth of the error a cycle). The makeup line rested, but the slow refill kept the basin moving, and the cooling water loop never rested.

## Results that moved

- `CoolingTowerRuntimeTest`, a 10 MW tower on hard water, means over 240 cycles from the fill, 0.44.8 to here: evaporation 3.7354 to 3.7359 kg/s, blowdown 2.4901 to 2.5058, makeup 6.2255 to 6.3473 (the settling after the fill falls in the window; it ends at 6.2287, 2.4934 and 3.735). The bounds are unchanged (5 %).
- The makeup stops, and `BLOWDOWN_HELD` shows, once an outlet's account holds three cycles of its flow (two before), since an outlet now keeps up to two. The most the makeup's account held in the test of a stopped basin is 143 kg (160), its bound 190 (172).
- The basin stands 1.25 to 2 cycles of makeup under its level (one before): 0.7 to 1.1 mm in the test world.
- `TowerControlsTest`: the refill after a dry spell ends within 0.1 % of its level (0.04 %). Both rates stand still over 10,000 decisions.

## Checks

- The affected classes since `53d6514e3` (without `LanguageFilesTest` and `UnitTextTest`, which wait for the translation commit): 2,658 results, none failed (`test` 2,568, `holdGates` 90; the one `equipmentGates` class unchanged since its last pass).
- `CoolingTowerRuntimeTest.aTenMegawattTowerHoldsItsLevelAndItsDissolvedSolids` now also counts rest: once the fill has settled, the makeup line is awake in none of 120 cycles and the outfall in 6. It also loads the saved tower and finds the same plan at every port, bit for bit.
- `CoolingTowerRuntimeTest.anEmptyBasinFillsThroughItsMakeupAtItsLinesRate` read the accounts before it brought the resting lines up to date and found 0.36 kg missing; the reading order is corrected, the bound is the same (1e-9 of the flow).
- Server tests by name: 30 in 24 batches (the list of the desalter batch: columns, boilers, kettles, towers, reactor, catalyst, control loops, plant sheet, saves, views), all passed.
- The final lane, once, on `eded09150` (this batch and the desalter rest): 2,803 tests and 199 server tests, none failed; chain-100 exact; the campaign's watch seeds hold where the last stored lane (0.44.8) held, at the same ticks (cold 16 of 18 clean, bundled 14 of 14, coking 30 of 36).
- Not done: a look in a client. Tutorial: no change. Single-use tools: none added.

## My choices, open to veto

- **The band, a thousandth** of the level and of the dissolved solids: about 1 mm of water and 0.5 mg/kg at 550. The first form, a band of 1 % of a cycle's flow (a few millionths of the basin), still hunted with hard water: the makeup moved in 652 of 1,000 decisions.
- **Three cycles** before an outlet's account stops the stream that fills it: one more than an outlet keeps.
- **State format 58 keeps its number.** The two credits are appended; a world saved before reads none, and each outlet then gives half its account over its first cycle.

## Open

- **A boiler's feedwater, drum and blowdown lines** rest about half the time, for the reason of item 1: its level law takes the whole error back each cycle (0.13 % every four to five cycles). `InventoryControl.steady` could serve it. Done after this batch: [boiler rest](../2026-12-23-boiler-rest/BOILER_REST_REVIEW.md).
- The other items of the desalter review stand: the steam line to the crude column, a reactor's effluent, the status text of a woken line.
