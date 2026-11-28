# Prime mover efficiency by size

The owner (2026-11-28): "engine/gas turbine efficiency should increase with their size, research and modify them with well specified information source".

## Expected behaviour

A larger engine or gas turbine converts more of its fuel's heat into shaft work. The physics behind this:

- Heat loss and leakage scale with the surface, while the work scales with the volume.
- Tip and seal clearances shrink relative to the blade height.
- A larger frame carries a higher pressure ratio and a hotter firing temperature.
- A large slow engine has more time per stroke, so its combustion is more complete and its heat loss smaller per unit of work.

Published ratings show the effect in both families:

- Gas turbines: about 25 % at 1 MW, about 35 to 40 % at 20 to 60 MW, about 44 % for the largest H-class frames.
- Diesel engines: about 40 % for a 0.4 MW high-speed set, about 49 % for an 18 to 20 MW medium-speed engine.

## What the code did

`PrimeMover.Model` held a fixed efficiency per catalogue line, set by hand in batch 2026-11-10-prime-movers. The values:

- Engines (HS-500 to MS-20000): rose from 41 to 48 %.
- Gas turbines (IND-1 to HD-300): 25, 31, 34, 36, 39, 41, 35 and 39 %. The two heavy-duty frames fell below the aeroderivatives, so efficiency did not rise with size.

## The change

Each family now has one law of its rated gross shaft power P (W):

    η(P) = (A − B · (P / 1 MW)^−n) / 100

| Family | A | B | n | Data points | Range | rms |
|---|---|---|---|---|---|---|
| Gas turbine | 44.5 | 21.5 | 0.34 | 34 | 1.26 to 578 MW shaft | 2.4 points |
| Engine | 55.6 | 12.9 | 0.25 | 9 | 0.38 to 19.2 MW shaft | 0.9 points |

How the law is built and used:

- The form is a saturating power law. It rises with size, flattens toward A, and needs no limit at either end of the catalogue.
- n was found by a grid search; A and B by linear least squares at each n. This search found A 44.459 and B 21.499 for gas turbines, and A 55.566 and B 12.926 for engines. The code uses those constants rounded to three significant figures.
- Every model's efficiency is the law at its rated power (`Family.ratedEfficiency`, `Model.efficiency()`). The `efficiency` component of `Model` is removed, so a model's power and its efficiency cannot disagree.
- The datasheet shows one decimal. Each catalogue step rises by at least 0.3 points.

### Data basis

All ratings are the manufacturers' published ratings for sets in production:

- Gas turbines: ISO simple cycle, LHV, at the generator terminals.
- Diesel engines: at the generator terminals, or at the shaft where the source states it.

Electrical figures were turned into shaft figures with the game's own generator law (`Motor.generatorEfficiency`):

- Base efficiency 0.958 for 2 poles, 0.960 for 4 poles.
- A log ramp from 1 MW up to 0.988 at 300 MW.

This puts the law on the same basis as the game's generator: generator output over fuel heat reproduces the published electrical efficiency.

Gas turbines (electrical rating MWe, electrical efficiency %; heat rate in Btu/kWh where the source gives one):

| Set | MWe | % | Source |
|---|---|---|---|
| Solar Saturn 20 | 1.21 | 24.3 (14,025) | Solar Turbines, power generation packages, `solarturbines.com/en_US/products/power-generation-packages/saturn-20.html`; rating table `solarturbines.com/en_US/products/turbine-ratings.html` |
| Solar Centaur 40 | 3.515 | 27.9 (12,240) | as above, `centaur-40.html` |
| Solar Centaur 50 | 4.6 | 29.3 (11,630) | as above, `centaur-50.html` |
| Solar Taurus 60 | 5.67 | 31.5 (10,830) | as above, `taurus-60.html` |
| Solar Taurus 70 | 8.18 | 34.3 (9,955) | as above, `taurus-70.html` |
| Solar Mars 100 | 11.35 | 32.9 (10,365) | as above, `mars-100.html` |
| Solar Titan 130 | 16.53 | 35.4 (9,630) | as above, `titan-130.html` |
| Solar Titan 250 | 23.1 | 38.9 (8,775) | as above, `titan-250.html` |
| Omterra OGT-400 (15 MW) | 14.3 | 35.6 | Omterra gas turbines, `omterra.com/global/en/home/products/gas-turbines/ogt-400.html` |
| Omterra OGT-600 | 24.5 | 33.6 | as above, `ogt-600.html` |
| Omterra OGT-700 (33 / 35 MW) | 32.6 / 35.2 | 36.8 / 38.0 | as above, `ogt-700.html` |
| Omterra OGT-750 (41 / 42 MW) | 38.9 / 41.0 | 40.2 / 40.5 | as above, `ogt-750.html` |
| Omterra OGT-800 (45 / 62 MW) | 45.3 / 62.5 | 38.4 / 41.1 | as above, `ogt-800.html` |
| Omterra OGT5-4000F (329 / 385 MW) | 329 / 385 | 41.0 / 41.5 | as above, `ogt5-4000f.html` |
| GE LM2500XPRESS+ G4 | 34.5 | 39.4 | GE Vernova gas turbines, `gevernova.com/gas-power/products/gas-turbines/lm2500` |
| GE LM6000 PC / PF+ Sprint | 51.1 / 56.9 | 39.7 / 41.0 | as above, `/lm6000` |
| GE LMS100 PA+ | 112.9 | 43.0 | as above, `/lms100` |
| GE 6B.03 | 45 | 33.4 | as above, `/6b` |
| GE 6F.03 | 88 | 36.8 | as above, `/6f` |
| GE 7E.03 | 90 | 33.8 | as above, `/7e` |
| GE 9E.03 / 9E.04 | 132 / 147 | 34.3 / 37.0 | as above, `/9e` |
| GE 7F.04 / 7F.05 | 201 / 239 | 38.5 / 38.5 | as above, `/7f` |
| GE 9F.04 | 294 | 38.7 | as above, `/9f` |
| GE 7HA.02 / 7HA.03 | 384 / 430 | 42.6 / 43.3 | as above, `/7ha` |
| GE 9HA.01 / 9HA.02 | 448 / 571 | 42.9 / 44.0 | as above, `/9ha` |

Engines (electrical rating, electrical efficiency; Cummins figures from the full-load fuel consumption at 0.85 kg/L and 42.8 MJ/kg):

| Set | Rating | % | Source |
|---|---|---|---|
| Cummins C500 D5 | 364 kWe, 94.3 L/h | 38.2 | Cummins generator set data sheet EMERD-5935-EN |
| Cummins C1000 D5 | 751 kWe, 184 L/h | 40.4 | Cummins generator set data sheet, C1000 D5 |
| Cummins C1100 D5 (QST30) | 800 kWe, 202 L/h | 39.2 | Cummins generator set data sheet, C1100 D5 |
| Cummins C2000 D5 (QSK60) | 1600 kWe, 380 L/h | 41.7 | `cummins.com/sites/default/files/india/gen-set-specs/QSK60-2000_2250kVA.pdf` |
| Wärtsilä 12V / 16V / 20V32 | 5.84 / 7.82 / 9.80 MWe | 47.1 / 47.3 / 47.4 | `wartsila.com/energy/solutions/engine-power-plants/wartsila-32-diesel-engine` |
| Wärtsilä 46F | 19.2 MW shaft, SFOC 175 g/kWh at 42.7 MJ/kg | 48.2 (shaft) | Wärtsilä 46F product guide, `wartsila.com/docs/default-source/product-files/engines/ms-engine/wartsila-o-e-w-46f.pdf` |
| Everllence (MAN) 51/60 | 18 MW shaft | 49.0 (shaft; the source: "over 49 %") | `everllence.com/energy/products/liquid-fuel-engines` |

The fit script and its output are in the main thread's scratch folder (`tmp/prime-mover-efficiency/fit.py`). They are not tracked.

### The scatter the law smooths (for the owner)

Gas turbine efficiency is not a function of size alone:

- At one size, an aeroderivative beats an industrial frame by 3 to 7 points. Examples: the LM6000 at 52 MW gives 41.9 % at the shaft, the 6B at 46 MW gives 34.2 %. The LMS100 at 115 MW gives 43.8 %, the 9E.03 at 134 MW gives 34.9 %.
- The fleet fit lies between the two classes: its rms is 2.4 points, and single sets lie up to 6 points off it.

The owner's rule ("increase with size") is met by the law. In the game, AE-35 and AE-50 lose their aeroderivative edge, and HD-130 and HD-300 gain over their E- and F-class pasts.

A family split (aeroderivative and frame on two laws) would keep the classes, but the catalogue would then not rise monotonically. Not built.

## Results that moved

Rated efficiency, old to new (%):

| Model | Old | New | Model | Old | New |
|---|---|---|---|---|---|
| HS-500 | 41.0 | 40.26 | IND-1 | 25.0 | 24.29 |
| HS-1000 | 42.0 | 42.70 | IND-5 | 31.0 | 32.60 |
| HS-2000 | 43.5 | 44.75 | IND-15 | 34.0 | 35.94 |
| MS-5000 | 45.5 | 46.97 | IND-30 | 36.0 | 37.74 |
| MS-10000 | 46.5 | 48.35 | AE-35 | 39.0 | 38.08 |
| MS-15000 | 47.5 | 49.05 | AE-50 | 41.0 | 38.81 |
| MS-20000 | 48.0 | 49.50 | HD-130 | 35.0 | 40.39 |
| | | | HD-300 | 39.0 | 41.41 |

What follows from the efficiency (the fuel heat is power / η; the exhaust takes the fuel heat less the work and the 2 % losses):

Gas turbine exhaust flow at rating (kg/s, old to new), and stack diameter (m):

| Model | Flow | Stack |
|---|---|---|
| IND-1 | 6.6 to 6.8 | 0.86 to 0.88 |
| IND-5 | 23.7 to 22.0 | 1.62 to 1.56 |
| IND-15 | 54.2 to 49.7 | 2.45 to 2.35 |
| IND-30 | 97.1 to 90.1 | 3.30 to 3.18 |
| AE-35 | 90.0 to 93.7 | 3.28 to 3.34 |
| AE-50 | 146.0 to 160.2 | 3.91 to 4.10 |
| HD-130 | 405.7 to 321.5 | 6.92 to 6.16 |
| HD-300 | 704.7 to 636.7 | 9.45 to 8.98 |

Engine exhaust flow and stack diameter:

- The flow moves 4 % at most: MS-20000 goes from 33.1 to 32.1 kg/s.
- The stack moves 0.03 m at most.

Nozzle sizes (m) that move:

| Model | Nozzle | Old | New |
|---|---|---|---|
| IND-30 | fuel | 0.10 | 0.05 |
| AE-50 | fuel | 0.05 | 0.10 |
| HD-130 | steam | 0.50 | 0.45 |
| HD-130 | feed | 0.20 | 0.15 |
| HD-300 | steam | 0.70 | 0.65 |
| HD-300 | feed | 0.30 | 0.25 |

A gas turbine's net rating stays its power. An engine's net rating moves by its fans, by 0.1 % at most: HS-500 goes from 0.4938 to 0.4935 MW, MS-20000 from 19.8396 to 19.8551 MW.

Tests:

- `PrimeMoverTest`, IND-30:
  - η from 0.36 to 0.3774.
  - Rated fuel from 83.3 to 79.50 MW.
  - Exhaust from 97.1 to 90.1 kg/s.
- `PrimeMoverTest`, HS-1000:
  - η from 0.42 to 0.427.
  - Radiator from 666.7 to 639.3 kW.
  - Fans from 11.66 to 11.18 kW.
- `PrimeMoverTest`, new test `efficiencyRisesWithSize`:
  - Pins IND-1 0.2429, HD-300 0.4141, HS-500 0.4026 and MS-20000 0.4950.
  - Checks that each step rises by at least 0.3 points.
- `PrimeMoverTest`, new test `anEarlierRatingStillNamesItsModel`:
  - An engine placed under the old catalogue saved its net rating, e.g. 19.8396 MW for MS-20000.
  - `ofRating` now takes the nearest model within 5 %. That covers 0.1 % of drift; the models stand a third apart or more.
- Layouts: see the next section. `TURBINE_LAYOUT_REVISION` goes from 17 to 18, so placed turbines refresh. All five gas turbine rows of `compat/layouts/layouts.txt` take the new revision. In those rows (models 1, 5 and 8) the nozzle pipe blocks do not move, and the shell cell counts change:
  - Model 5 (AE-35), stack package: 564 to 572.
  - Model 8 (HD-300), stack package: 2,185 to 2,208.
  - Model 8 (HD-300), recovery package: 2,802 to 2,805.
  - Model 1 (IND-1): unchanged.
- `pipe-reflections.csv`, gas turbine NORMAL:
  - Pipe polygons from 1,909 to 1,908.
  - Fittings from 3,569 to 3,273.
  - Other from 9,331 to 9,188.
  - Body from 27,247 to 28,586.
- `pipe-reflections.csv`, gas turbine LOW:
  - Pipe polygons from 1,187 to 1,186.
  - Other from 4,471 to 4,454.
  - Body from 23,551 to 24,732.
- `pipe-reflections.csv`, cause (candidate, not traced): the counts move with the stack diameters and with the body's new place behind the neck.

## The turbine body on the block grid

**What the code did.** `buildTurbine` draws the exhaust and the stack forward from the duct's neck, `ductZ = floor(raw) − 0.75`, where `raw` = the stack centre + the stack's half-width + its clearance. The neck is on the block grid. The body started at `zg0 = raw` itself, so the sleeve between neck and body drifted between 0.75 and 1.75 m with the stack size.

The fuel nozzle snaps down (`floor`) from the body, and the coupling face snaps up (`ceil`). So a stack a few centimetres narrower or wider could carry one of them across a block line and not the other. Example: IND-5's stack narrows from 0.81 to 0.78 m radius under the new law. That slides the body 3 cm toward the stack, and the coupling face falls one block forward while the fuel nozzle stays.

**The change.** The owner chose to snap the body to the grid (2026-11-28, option B). The body now starts `TURBINE_SLEEVE` = 1.45 m behind the neck: `zg0 = ductZ + 1.45`. The body's fuel nozzle and coupling face then stand at fixed blocks from the neck for each model. A later change to a rating moves neither of them, unless the neck itself changes block, and then the whole package moves together.

**Choosing the sleeve.** A hand port of the formulas (a scratch script, not tracked) reproduces the probe's fuel nozzle to shaft gaps for all 8 models, both at 0.37.2 and with the snap. No sleeve keeps all 16 packages as they were in 0.37.2. Every sleeve from 0.75 to 1.75 m was scored, counting both the fuel nozzle to coupling gap and, in the recovery package, the body's place against the exhaust's water nozzles.
- Any sleeve from 1.35 to 1.59 m changes 3 packages, the fewest possible. 1.45 m is the middle of that band.
- 1.25 m changes 6.
- 0.85 to 1.00 m change 7.

**Results against 0.37.2.** A scratch probe compared every model, heading and package at `95484a59b` and at the batch. It printed the box, the cells, the nozzle pipe blocks and the shaft end.
- Engines: no layout moves. The engine revision stays 6.
- IND-5, stack package: the fuel nozzle stands 3 blocks from the shaft block in place of 4. The box goes from 15 to 14.
- IND-5, recovery package: fuel 3 blocks from the shaft block in place of 4; steam 11 in place of 12; feedwater 16 in place of 17. The box goes from 21 to 20.
- IND-15, recovery package: the fuel gap stays 4. The body sits one block further from the exhaust: steam 13 blocks from the shaft block in place of 12, feedwater 19 in place of 18. The box goes from 23 to 24.
- The other 13 packages keep every nozzle-to-shaft gap.
  - AE-50 (recovery) and HD-130 (recovery) change length by one block at the stack end.
  - The rest keep their box. Some change their cell count.
- A placed IND-5, or a placed IND-15 with heat recovery, refreshes on load. Its pipes and its generator joint can no longer all meet: the refresh keeps the most nozzles on a pipe. The mod is not released, so only test worlds are affected.

**Checks.**
- The 32 `test` classes and 35 `equipmentGates` classes pass.
- `ProcessUnitTest.everyShaftEndMeetsAFreeBlockForItsShaft`, a left-out method, passes.
- `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe`, a left-out method, fails on the engine MS-5000.
  - That failure is known on `main` (batch 2026-11-24-junction-trace-slope, final lane), and this batch moves no engine layout.
  - The method stops at its first failure. So it was run once more, limited to the gas turbines by a local edit that was then reverted. Every gas turbine size passes.
