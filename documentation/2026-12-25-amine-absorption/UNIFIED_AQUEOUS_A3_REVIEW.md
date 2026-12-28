# Stage A3 as built: every column on the one water chemistry

2026-12-27. The design is [UNIFIED_AQUEOUS_A3_DESIGN.md](UNIFIED_AQUEOUS_A3_DESIGN.md). Commits `7390debdd` (step 1), `995ad894a` (2), `888ef058f` (3), `452eed4df` (4), `f69c8fbe3` (clean water), `cc994cdd3` (5) and the
commit of this file (6). **No Gradle run yet**: all results here are direct calls of the test classes outside Gradle, or probes. *Measured*, *read* and *reasoned* are marked.

## What changed
- **One model.** A column whose trays hold water runs on `V3AqueousProperties`, `AqueousLaw` and `WaterTrays`, whatever the water holds: amines, ammonia, acid gases, strong ions, any of them together.
- **No service.** What the trays hold is the heavier liquid of what comes to the column, read by one flash at each request. The liquid in force stays until the other is twice as heavy. The sheet, a design and a running column ask the same question.
- **The condensate is the player's choice**: parted by a reflux ratio (default), or all returned. On water trays a ratio gives a distillate of water.
- **Live steam** strips an amine column too. A salt goes with what does not boil: with the amines where they outweigh the strong anion, else with the water.
- **Clean water** passes to the bottoms until its gas comes (S52).
- **Removed**: `AmineLaw`, `SourWaterLaw`, `BoundGas`, `SolventService`, `SourWaterService`, `ColumnService`, the two kinds of `V3Chemistry`, a parameter of `TopSplit` that was always true.
- **Records instead of code**: the solid ammonium bisulfide (`aqueous/ammonium_bisulfide.json`) and the gas diffusion volumes (`transport/gas_diffusion_volumes.json`: one record for the printed table, not a field in each compound as the design had it, since half of the table is atoms). Neither enters a fluid's identity.
- **Guard**: `LayeringTest.theSolversNameNoGasOfTheWater`. Two files may name one: `Air` (its own composition) and `PurifierUnit` (a bed that takes up hydrogen sulfide).

## What moved
| Result | Old | New | Bound, and why |
|---|---|---|---|
| Oil columns, eight inputs | | the same bits | The old and the new build print the same digests, paths and profiles (*measured* after steps 1, 3, 4 and 6) |
| One amine alone, 108 states | | within 3.7e-14 | `AqueousLawTest` pins the old law's states at 1e-11 |
| The regenerator's bit sum and request digest | -8049952903522831084 | -7990088731013851431 | Rounding; its flood fraction moves by 1.7e-9 |
| Sour water stripper, 3 MW, ammonia in the bottoms, mg/kg | 155.1 | 135.1 | -13 %. Section "The strippers" |
| The same, hydrogen sulfide, mg/kg | 14.7 | 7.90 | The same |
| Live steam, 77 mol/s, ammonia, mg/kg | 97.4 | 84.8 | The same |
| Chloride with caustic, running column, mg/kg | 193.4 | 175.7 | The same |
| U-600 and U-700, stored sheets and sizes | | wait | `TreatingUnitTest` 3 and `SourWaterUnitTest` 4 fail on stored numbers; made again on the sheets as package T leaves them (stage A5) |
| Foaming factor of an amine column (S50) | 0.60 | 0.95 | Its own row in the plan |

## The strippers' 13 %: what the measured points say
The two laws on the measured points of Edwards 1978 (`aqueous-law.mjs check3`, run again for this review). Law over measured:

| °C | mol/kg NH3, acid gas | Ammonia: old, new | Acid gas: old, new |
|---|---|---|---|
| 80 | 5.11, 1.14 H2S | 0.731, 0.731 | 0.934, 0.922 |
| 80 | 5.56, 5.30 H2S | 0.923, 0.895 | 0.548, 0.524 |
| 80 | 9.24, 7.93 H2S | 0.813, 0.800 | 0.587, 0.541 |
| 100 | 2.90, 1.45 CO2 | 1.243, 1.233 | 2.28, 2.06 |
| 100 | 3.71, 1.14 CO2 | 0.891, 0.887 | 2.30, 2.08 |
| 100 | 4.30, 0.91 CO2 | 1.013, 1.010 | 2.05, 1.85 |

- **These points do not decide which stripper is right.** They hold 3 to 9 mol/kg of ammonia; the stripper's water holds 0.3 and less. There the two laws differ mostly by their constants: at 95 to 125 °C and without a strong acid the new one gives 1 to 4 % more ammonia and 5 to 10 % more hydrogen sulfide over the same water.
- On the points, the new law is a little nearer for carbon dioxide and a little farther for hydrogen sulfide (up to 5 points of a hundred) and for ammonia (up to 3).
- **Why the new value stands**: the drum, the line and the tray now read one law, so a stripped water no longer changes when it leaves the column (before, 7 to 13 % between a column's bottoms and the network's split). It is not a better fit to measurements, and this review does not claim it.
- What would decide: a measured first dissociation constant of hydrogen sulfide at 100 °C. Weiland's is 0.73 of Edwards' there. Not looked up.

## Columns that do not solve
- **Pair with real gas** (0.3 mol/s of ammonia, 0.001 of sulfide, 4 of amine in 353 of water, feed on tray 2 of 12, condenser at 40 °C). **The old laws refuse it too**, with the same failure (*measured* on the build before A3), so it is an open item. Trace: the residual falls to 3.8e-3, greatest in the energy balance of tray 2, then the banded matrix meets a pivot of zero. With the feed on tray 5 it solves. On the 20 columns around it the old laws solve 8, the new one 18.
- **The other 34 of the 36 failures in 720** (684 solve, counted again on this build) hold less than 0.1 mol/s of gas in 360 to 430 mol/s of feed: a column with almost nothing to strip, whose top is almost clean water going round. The player reads "solve refused" with the solver's own words, which name no remedy (as every refused first solve does). A column that passes clean water keeps passing it, and asks again when its feed moves.
- Below 1e-6 of the feed's moles the water counts as clean and passes with no refusal.

## For the owner's veto
S50, S51 and S52, in the plan's list with their numbers.

## What waits for Gradle
1. The picks of `affected.mjs select` since A2's base, with the renamed classes; `LanguageFilesTest` and `UnitTextTest` left out.
2. `V3ExactWarmStartSweepTest`; the count of solves `pending` makes a cycle on the reaction world at rest (expected none).
3. `EquipmentLayoutGoldenTest` and the GameTests that build a column (`AssemblyGameTests`).
4. After package T is in the batch branch: the design's annex applied again, U-400 to U-700's stored numbers, the 420 cold starts on U-500's new feed.

Not checked: any client look (the pages were drawn by the software renders only), and translations.
