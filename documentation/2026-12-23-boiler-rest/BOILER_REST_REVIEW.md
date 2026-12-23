# Boiler rest: review

Owner, 2026-12-23: "Do the boiler", on the first item left open by [the tower rest batch](../2026-12-23-tower-rest/TOWER_REST_REVIEW.md).

## Expected, and what happened

A boiler at a constant load raises the same steam every cycle, so its feed, its blowdown and its fuel are constant and their lines have nothing to solve. In the test world both steam boilers' feeds went round by 0.13 % for good (4.079 to 4.085 kg/s and 1.873 to 1.876), and one burner's fuel by 0.12 %.

## Result

The column test world with both columns, `tools/column-soak`, `clock=false`, 20,000 ticks. Share of samples a line stood at rest from 15,000 ticks on:

| Line | 0.44.9 | Here |
|---|---|---|
| Feedwater, first boiler (4.1 kg/s of steam) | 56 % | 94 % |
| Feedwater, second boiler (1.9 kg/s) | 50 % | 100 % |
| Fuel, first boiler | 100 % | 100 % |
| Fuel, second boiler | 76 % | 100 % |
| Blowdown (the drums are far under their salts' target: no flow) | 100 % | 100 % |
| All networks, last quarter | 67 % | 69 % |

Every line's flow over 12,000 to 20,000 ticks is that of 0.44.9 within 0.12 %. Two units' own figures, what they take in less what they give, differ by more: the second boiler's by 1.7 % (its feed now stands 0.0017 kg/s under its steam, inside the band), and the desalter's, about 0.1 of the 160 kg/s it passes, which differs between earlier runs too. No network was held and no account overdrawn.

## What was wrong, and what changed

1. **The feed** took back its whole level error every cycle, while a valve holds its set within a thousandth: the tower's fault. The level law is now `InventoryControl.steady`: within a thousandth of its level (a few millimetres of a 4 m drum) the feed is what leaves the drum, and it stands; past that the old law acts.
2. **The blowdown** follows the same law on the dissolved salts held.
3. **The fuel** answered every gram its account stood off its buffer, one minute of rated firing. It now asks what its firing burns, and the difference only once it passes a hundredth of the buffer, 0.6 s of rated firing (`BoilerLaws.fuel`).

The firing needed no change: it acts on the drum's heat with no valve between.

## Results that moved

No test's reference or bound changed. At a steady load a drum may stand up to a thousandth off its level and its salts, and a burner's account up to a hundredth off its buffer (0.990 in the test), where each came to its set before.

## Checks

- The affected classes since `c35691bf5`: 3,760 results, none failed (`test` 3,351, `holdGates` 83, `equipmentGates` 326).
- New tests: `BoilerOperationTest.aSteadyBoilersLinesRest` (a fuel boiler at 80 % of its capacity: over 200 cycles the feedwater, steam and fuel lines are never awake, the blowdown in 9) and `BoilerLawsTest.aFuelPlanLeavesItsBufferAloneWithinAHundredth`.
- Server tests by name: 30 in 24 batches (the tower batch's list), all passed.
- The final lane, once, on `632c10975`: 725 tests (the classes changed since the lane of 0.44.9) and 199 server tests, none failed; chain-100 not due; the campaign's watch seeds hold where the lane of 0.44.9 held, at the same ticks (cold 16 of 18 clean, bundled 14 of 14, coking 30 of 36).
- Not done: a look in a client. Tutorial: no change. Translations: none. Single-use tools: none added.

## My choices, open to veto

- **The band on the fuel's buffer, a hundredth**: a thousandth would leave a correction smaller than the valve's own thousandth when time runs faster than 12 times.
- **The fuel line is included**, though the task named the water lines: it hunted by the same fault in the same cycle.

## Open

- **The steam header never rests**: the two boilers' cycles and the crude column's fall on different ticks, so its intervals differ in length from one to the next, and a network is certified on equal ones.
- A blowdown whose hardness still drifts wakes its line each time it has moved a thousandth. A drum turns its salts over in some thousands of cycles, so a new boiler on hard water settles late.
- The other items of the desalter review stand: a reactor's effluent, the status text of a woken line.
