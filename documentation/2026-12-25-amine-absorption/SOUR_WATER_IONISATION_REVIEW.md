# Hydrogen sulfide ionises in free water (W1, plan D8)

2026-12-25, branch `claude/amine-kernel-probe-5b4aa4`, not merged: the three hydroprocessing units wait for package T1 (last section).

## Summary

- **Expected.** Hydrogen sulfide alone hardly ionises (pKa 7). With ammonia both neutralise: at 1 mol/kg each and 40 °C nearly all is ammonium and bisulfide.
- **Built.** The record `hydrogen_sulfide_ionisation` and the tag `bisulfide` (kg of sulfur on the water). No second ion, no carbonate.
- **Against `SourWaterLaw`.** With ammonia both fugacities are 1.07 times the law's at 40 °C and 1.12 to 1.13 times at 110 °C; with chloride up to 1.22. The limit was 1.5.
- **One site needed code.** `TopSplit` sent a column's hydrogen sulfide whole to the off gas. A weak acid now keeps the column's own split.
- **Moved.** The hydroprocessing units: the wash water holds the ammonia. U-500 does not settle at its set points; it is retuned in T1.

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

Red until T1, with the cause of the next section: `HydroCrackerUnitTest` (the whole class: its sheet does not settle), `HydroDieselUnitTest` and `HydroResidueUnitTest`
(`theSheetMakesThePlansProducts`, `theStoredCaseIsTheSettledSheet`, and the sized-again method that is left out of the lane).
The world tests of the three units pass.

## For T1: the hydroprocessing units

**Cause.** D-501's water now holds 1.28 mol/s each of ammonium and bisulfide, so the ammonia in the clean oil to R-502 falls from 0.0060 to 0.0005 mol/s. R-502 is no
longer slowed. At today's make-up (333 mol/s) the treating loop runs empty: not steady after 90 passes.

| U-500, fresh catalyst | Hydrogen inlet | Make-up | Conversion | R-502's hydrogen | Purge hydrogen |
|---|---|---|---|---|---|
| Before W1 | 733 K | 333 mol/s | 0.589 | 188 g/s | 10.4 mol/s |
| After, make-up raised | 733 K | 360 | 0.715, over the limit of 0.70 | 231 | 14.8 |
| After | 693 K | 333 | 0.612 | 206 | 1.5 |
| **After, recipe** | **683 K** | **333** | **0.567** (plan 0.58) | **191** | **9.0** (plan 10.5) |
| After | 673 K | 333 | 0.519 | 176 | 17.0 |

**Recipe.**

1. `CRACKER_HYDROGEN_INLET` 733 → about 685 K; `COKED_HYDROGEN_INLET` (753 K) found the same way, not run.
2. U-400: `PURIFIER_FLOW` set again, its compressor reads 954.9 mol/s against 950.
3. Made again: the sizes, products, column feeds and bypasses of `HydroUnit`, `HydroResidueUnit` and `HydroCrackerUnit`, then `u300.case`, `u400.case` and `u500.case`.

**A make-up on pressure control** (read in `HydroCrackerRig.makeup`, not run): the built unit has one. It holds D-501 at 130.8 bar with up to 4.5 kg/s, seven times
the sheet's flow, so the loop would have stayed full at about 345 mol/s without a retune, but with the conversion over 0.70. Only the sheet, whose make-up is a fixed feed, runs empty.

**The gases before and after**, U-300 and U-400 at their present set points (mol/s):

| Stream | Hydrogen sulfide | Ammonia |
|---|---|---|
| U-300 recycle gas | 0.00153 → 0.00150 | 0.00001 → 0 |
| U-300 purifier off gas | 1.526 → 1.496 | 0.0097 → 0.0007 |
| U-300 stripper off gas | 0.627 → 0.612 | 0.0088 → 0 |
| U-400 recycle gas | 0.0204 → 0.0163 | 0.0008 → 0.0001 |
| U-400 purifier off gas | 20.40 → 16.25 | 0.795 → 0.060 |
| U-400 sour water, molecular | 0.271 → 0.206 | 3.971 → 0.357 |
