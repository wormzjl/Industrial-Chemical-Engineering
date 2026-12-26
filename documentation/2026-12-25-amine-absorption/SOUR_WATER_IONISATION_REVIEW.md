# Hydrogen sulfide ionises in free water (W1, plan D8)

2026-12-25, branch `claude/amine-kernel-probe-5b4aa4`; merged into `claude/amine-column-plant` on 2026-12-26 (`b537c8baa`) with the hydroprocessing units retuned (last section).

## Summary

- **Expected.** Hydrogen sulfide alone hardly ionises (pKa 7). With ammonia both neutralise: at 1 mol/kg each and 40 °C nearly all is ammonium and bisulfide.
- **Built.** The record `hydrogen_sulfide_ionisation` and the tag `bisulfide` (kg of sulfur on the water). No second ion, no carbonate.
- **Against `SourWaterLaw`.** With ammonia both fugacities are 1.07 times the law's at 40 °C and 1.12 to 1.13 times at 110 °C; with chloride up to 1.22. The limit was 1.5.
- **One site needed code.** `TopSplit` sent a column's hydrogen sulfide whole to the off gas. A weak acid now keeps the column's own split.
- **Moved.** The hydroprocessing units: the wash water holds the ammonia. U-500 did not settle at its old set points; R-502's hydrogen now comes at 678 K, not 733 (last section).

## The constant

`K = γ² h m / f = 1.019e-8 mol² kg⁻² atm⁻¹` at 298.15 K, slope −55 K, from the dissociation and Henry constants of Edwards, Maurer, Newman and
Prausnitz (1978), Tables 1 and 3. Their quotient falls and then rises with temperature, which one slope cannot follow. The slope of the smallest largest error is taken:

| °C | 25 | 40 | 74 | 110 | 150 |
|---|---|---|---|---|---|
| Record over the full form | 1.00 | 0.89 | 0.81 | 0.90 | 1.23 |

## Against the sour water law, the same Henry constants

| Case | Ions (record / law) | Fugacities, record over law |
|---|---|---|
| Hydrogen sulfide alone | 3e-4 to 6e-3 of it, 0.905 to 1.000 of the law's | 1.00 |
| Pair, 40 °C, 0.05 / 0.3 / 1.0 mol/kg | 0.919 / 0.932 / 0.942 (0.924 / 0.936 / 0.946) | 1.071 to 1.073, both |
| Pair, 110 °C, the same | 0.714 / 0.749 / 0.779 (0.743 / 0.776 / 0.804) | 1.115 to 1.128, both |
| Pair with 0.02 mol/kg of hydrogen chloride | | ammonia up to 1.22, hydrogen sulfide up to 1.12 |

At 40 °C the pair gives pH 7.74 to 7.59, ammonia 13 to 189 Pa and hydrogen sulfide 5.5 to 79 kPa. The causes of the difference are the one slope and ammonia's own record
(Sander's constant, 0.97 of Edwards' at 40 °C and 0.83 at 110 °C). In a vessel the cubic's own solubility adds to it: 93.1 % ions at 40 °C and
1 mol/kg, hydrogen sulfide 1.20 and ammonia 0.94 of the law's.

## The column's top

Inside a column there is no free water. `TopSplit` therefore gives the receiver's water the whole of each ionising gas. That is right for hydrogen chloride and
ammonia at this size. It is wrong for hydrogen sulfide, whose molecule dissolves in the distillate as well as in the water: only what the receiver's water takes can
ionise. So the ions come from the overhead products' part, and what stays molecular keeps the shares the column gave it.

The default crude column with 0.3 mol/s of hydrogen sulfide in its feed, before and after W1 (mol/s; bisulfide on the sour water):

| Feed also holds | Off gas | Distillate | Bisulfide |
|---|---|---|---|
| nothing | 0.2617995 → 0.2617395 | 0.0361679 → 0.0361596 | 0 → 6.83e-5 |
| 0.07 HCl, 0.05 NH3 | 0.2619601 → 0.2619598 | 0.03600758 → 0.03600754 | 0 → 2.90e-7 |
| 0.07 HCl, 0.20 NH3 | 0.2621404 → 0.2121462 | 0.0358275 → 0.0289947 | 0 → 0.0568 |

The feed, the three draws and the bottoms are the same to the bit, as is every other compound and temperature; off gas and distillate each give up the same share, and the
sum of the loss is the bisulfide. In the feeds with ammonia, the ammonia and hydrogen chloride left in the off gas move too, because the water's pH does
(8.33 → 7.83 in the last row).

## Sites that name ammonia or hydrogen chloride, left as they are

- `Speciation.acidSidePh`, the pH of the vessel page, the walls and the column parts, counts the strong acid and the first base. A sour water without strong acid reads 7.0; the law gives 7.6 to 7.8 at 40 °C.
- The corrosion mechanisms `AMMONIUM_BISULFIDE` and `SOUR_WATER` read the two gas pressures. These fall when the gases ionise, so the rate falls although the water holds more of the salt.
- `SoilWater` and `Releases` take `ammonium` from a spill, not `bisulfide`.
- `ContentsTable` has no row for sulfide in free water; the water's hover shows "Bisulfide" in mg/kg.
- `SheetCompounds` adds each ionisation record's gas, so a crude-fed sheet now lists hydrogen sulfide.
- `SoluteExchange.speciate` does not solve a weak acid that is alone (at most 0.6 % of it).

`TagTransport`, `IslandSets`, `Reactions` and `SaltPlan` read the records without names.

## Recorded again

| What | Old → new | Cause |
|---|---|---|
| The crude unit example's data revision | without → with hydrogen sulfide's records | a crude's feed brings the gas of each ionisation record; no result of the sheet's tests moved |
| `VacuumUnitPlantTest`, "no size moves" | reflux pump's head 19.969483407082063 → …162 m | the residue's sheet lists one more compound, at zero. The catalog without the new record moves the same digits (…1963) when 1e-300 mol/s of hydrogen sulfide is fed. Now compared at 12 digits |
| `TagSetTest` | one more account | the ion of an acid is one |

## The hydroprocessing units retuned (2026-12-26)

**Expected.** D-501's water holds the ammonia as ammonium bisulfide, 1.28 mol/s of each. The ammonia in the clean oil to R-502 falls from 0.0055 to
0.0005 mol/s, and nothing slows its catalyst. At one conversion the bed then stands colder. R-502 converts 0.58, as planned, and
takes 97 mol/s of hydrogen. Of the make-up of 340 mol/s, 188 react in R-501, 97 in R-502, 34 dissolve, 10 leave with the purifier's off gas and 11 with the purge.

**What it did** at the old set points. R-502 would convert 0.73, over its limit of 0.70, and take 116 mol/s or more. That is over what the make-up
brings: the purge stood at nothing, the treating loop ran down to 656 of its 1,000 mol/s, and the sheet did not settle.

**The change.** H-502 fires R-502's hydrogen to 678 K (405 °C), on aged catalyst to 703 K (430 °C). The beds stand at 636 to 642 K, 18 to 20 K colder. Make-ups, flows, pressures and controls stay.
The table is run on today's code, make-up 340.1 mol/s fresh and 289.9 at 7,000 h:

| U-500 | H-502's outlet, K | Conversion | R-502's hydrogen | Purge hydrogen | Beds' outlets, K |
|---|---|---|---|---|---|
| Fresh, before W1 | 733 | 0.617 | 96.8 mol/s | 10.1 | 656 to 660 |
| Fresh, after | 733 | 0.728, not steady | 115.8 | 0 | 659 to 666 |
| | 693 | 0.652, not steady | 108.0 | 0 | 643 to 649 |
| | 683 | 0.603 | 100.3 | 6.6 | 638 to 644 |
| | **678** | **0.578** (plan 0.58) | **96.5** | **10.7** (plan 10.5) | 636 to 642 |
| 7,000 h, before W1 | 753 | 0.361 | 57.2 | 8.7 | 656 to 659 |
| 7,000 h, after | 708 | 0.354 | 58.9 | 7.0 | 642 to 644 |
| | **703** | **0.341** | **57.2** | **8.8** | 640 to 642 |
| | 698 | 0.330 | 55.6 | 10.5 | 638 to 640 |

**The other set points.** The gas ahead of the purifier holds less hydrogen sulfide, so less of it gives the same recycle: `PURIFIER_FLOW` of U-400 990.7 → 985.8 mol/s,
of U-500 1,022.2 → 1,021. U-400's overhead cooler stands at 53 °C, not 52: at 52 the aged case asks A-402 for 0.5 % more surface than it has. The next
size has one path and loses 0.22 bar, over the 0.2 between the flash and the drum. U-300 keeps every set point.

**Sizes** (Size all, the larger of fresh and aged). U-300 keeps all. U-400: the purifier's feed line 0.2 → 0.15 m. U-500: R-502's effluent is colder, so what it
heats needs more surface, and H-502 less fire.

| U-500 | Old | New |
|---|---|---|
| E-503, clean oil | 0.75 by 7 m, crossflow | 1.0 by 6 m |
| E-502, hydrogen | 1.5 by 10 m | 1.75 by 10 m |
| E-506, column feed | 0.75 by 7 m, crossflow | 1.0 by 5 m |
| A-502 | 4.0 by 8 m bays, 2 by 3 | 3.5 by 7 m, 2 by 4 |
| H-502 | 5.5 by 11 m, 8.85 MW, fuel line 0.1 m | 5.0 by 10 m, 6.37 MW, 0.075 m |
| T-501's receiver | 2.0 by 6 m | 2.0 by 5 m |

**Moved references.** Bounds are the tests' own.

| Reference | Old → new | Bound |
|---|---|---|
| `u300.case`, `u400.case`, `u500.case` | made again | each stream's mass 0.2 % |
| U-500 fresh: naphtha, jet, diesel, unconverted oil, kg/s | 4.909, 4.044, 5.226, 11.642 → 4.804, 4.080, 5.275, 11.679 | 1 %; the plan's 10 % |
| U-500 aged, the same | 3.286, 4.803, 5.898, 11.656 → 3.244, 4.824, 5.934, 11.660 | 1 % |
| U-500 purifier off gas, fresh, aged, kg/s | 0.411, 0.437 → 0.373, 0.399 | 1 % |
| U-500 column feed: temperature; ammonia, mol/s | 594.40 → 594.72 K; 0.00055 → 4e-7 | 0.5 K; 1 % and 1e-4 |
| U-500 reflux pump, m³/h | 106.0 → 103.8 | 1 % |
| U-500 bypass of E-503, fresh and aged, clean and fouled | 0.630, 0.534, 0.611, 0.502 → 0.615, 0.538, 0.603, 0.522 | 0.01 |
| R-502's first bed's rise | 8.2 → 7.3 K (plan 7) | 10 % |
| U-500's notices on the sheet | R-502's hydrogen solubility no longer leaves its data's range | exact |
| U-400 purifier off gas, fresh, aged, kg/s | 1.047, 1.042 → 0.892, 0.900 | 1 % |
| U-400 sour water, fresh, kg/s | 1.868 → 1.802 | 1 % |
| U-400 flash gas, fresh, aged, kg/s | 0.0282, 0.0308 → 0.0236, 0.0262 | 1 % |
| U-400 off gas, distillate, fuel oil, fresh, kg/s | 0.2505, 4.872, 26.403 → 0.2459, 4.876, 26.397 | 1 %; the plan's 10 % |
| U-300 purifier off gas, stripper off gas, fresh, kg/s | 0.0800, 0.0324 → 0.0789, 0.0317 | 1 % |
| U-300 stripper feed: hydrogen sulfide, ammonia, mol/s | 0.893, 0.0090 → 0.875, 0.0007 | 1 % and 1e-4 |
| `HydroLoopWorldTest`, wash water out of the boot | out alone, within 10 % of 40 mol/s → out and the drum's rise, 39.8, within 3 % | the drain is open 30 s of every 45: two minutes of it give 37.5 to 45 by where they start |

**The gases and waters after** (mol/s, fresh):

| Stream | Hydrogen sulfide | Ammonia | Bisulfide, ammonium |
|---|---|---|---|
| U-300 purifier feed; sour water | 1.497; 0.012 | 0.0007; 0.003 | sour water 0.052 each |
| U-400 purifier feed; sour water; overhead water | 15.97; 0.20; 0.005 | 0.065; 0.38; 0.08 | 4.49; 0.154 each |
| U-500 purifier feed; sour water 1 | 7.52; 0.09 | 0.020; 0.11 | 1.28 each |

**In the built world** (review worlds, one run each):

| World | Result |
|---|---|
| U-500 fresh, before W1 (`e520b5652`) | up by itself; all outage phases passed |
| U-500 fresh, W1 with the old set points (`b537c8baa`) | up by itself; all outage phases passed |
| U-500 fresh, W1 with the retune | **fails**: the island of both stages is held from t = 5,000 and does not come back; the oil pumps trip |
| U-500 aged, W1 with the retune | up by itself, every reading in its range from t = 9,100 to the end at 10,300 |
| U-400 fresh, W1 with the retune | up by itself; passed, the pump and make-up outages included |
| U-500 fresh, retune and the draw by layer (`21c4edd86`) | no hold, up by itself; **fails** after the first outage: conversion 0.41, falling to 0.36, for 0.45 at least |
| The same with D-501 at 10 % | up by itself; all outage phases passed, conversion 0.59 to 0.67 at their ends |
| U-500 aged, U-400 fresh, both changes | up by themselves; passed |

**Closed: the hold of the fresh U-500.** D-504 holds 5 kg of free water under 4.6 m3 of oil. Its bottom nozzle drew oil and water in equal
volumes up to the water's stock over the step, so a shorter step drew more water, and in the saved hold the column's feed line stood at
half water by mass. The nozzle now draws by layer (`BOTTOM_NOZZLE_DRAW_PLAN.md`, section 11): the held job solves and the unit does not hold.
That the old draw started the hold is not proved.

**D-501's level, 5 → 10 %.** *Expected*: after an outage R-502 returns to the sheet's conversion, 0.58. *It did* 0.41, then 0.36, with every
temperature at its set.

- Measured in the saved world: 2.8e-4 of the 1.8e-3 m³/s of wash water left D-501 with the oil, its ammonium bisulfide in it. D-502, at 250 °C,
  boiled the ammonia out. The clean oil carried 0.0053 mol/s of ammonia (sheet 0.0005), R-502's recycle gas 5 ppm (sheet 0.001).
- Computed: with that ammonia the cracking rate is about 0.75 of the sheet's. The 678 K rest on the sheet, where the ammonia is gone; the old
  733 K had hidden it.
- Read (`Separation`): a drop settles where its speed times the oil layer's area is over the oil's flow. At 5 % the lying drum's oil is narrow:
  0.84 of the need, from the measured share. At 10 % the area is 1.4 times as large, 1.18 (computed).
- After, measured: D-501's boot gives 1.794 of the 1.802 kg/s of wash water (1.52 at 5 %); the rest is what the oil dissolves. Every product is
  there 5,785 ticks after the settings on fresh catalyst and 5,685 on aged; the limit is 6,000 (5 minutes of play), and at 5 % it was 4,657.
- After: ammonia in the recycle gas 0.0 ppm. The unit takes 1,200 ticks more to its conversion, for D-501 keeps the first oil's nitrogen longer.
- No set point of the sheet and no recorded case moves.

**Open.** Ions that arrive in a vessel without free water are given back to their compounds at the next interval's start (`SoluteExchange`,
read), so a part leaves with the oil as ions: D-502's oil held 2.5 mol of ammonium (measured, at 5 %). Nothing arrives there now; a player's
drum that carries sour water into a hot one shows it.
