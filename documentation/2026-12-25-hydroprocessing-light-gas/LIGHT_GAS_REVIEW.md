# Hydroprocessing makes no methane, ethane or propane: review and proposal

Status: REVIEW 2026-12-25, for the owner to validate. No code. Class: PHYSICS (every result of the three hydroprocessing units would move). Found while planning the pressure swing adsorption unit (`2026-12-25-pressure-swing-adsorption`); the owner's word on it, 2026-12-25: "That's not good".

Marks: READ (seen in the code or on the page), COMPUTED (arithmetic shown or scripted here), RECALLED (from memory, to be read before a build).

## 1. Expected behaviour

A hydroprocessing reactor at 340 to 420 °C makes light hydrocarbon gas beside hydrogen sulfide and ammonia:

- **Thermal cracking** of the oil, as in any hot vessel: methane, ethane, propane, butanes. Under hydrogen on a sulfided catalyst the olefins a thermal crack makes are saturated at once.
- **Catalytic cracking** on an acid support: mostly propane and isobutane, little methane.
- **Mild cracking on a hydrotreating catalyst** (side chains split off): a few tenths of a percent of the feed.

The gas leaves the loop two ways: dissolved in the oil of the high-pressure separator, and with the purge. It builds up in the recycle gas until the two balance its make. A real loop then stands at 78 to 82 % hydrogen at the separator and 80 to 84 % after the amine wash, with a purge of up to 2 % of the gas (READ by an agent: US 6,740,226). Light gas also takes hydrogen: methane is 25 % hydrogen by mass.

## 2. What the code does

READ in the code and the records at `c4ed27224`:

| Law | What it makes | Where |
|---|---|---|
| `hydrocracking` (Stangeland's kernel) | butanes (booked as n-butane), pentanes (as n-pentane), lighter cuts; nothing lighter than butane | `science/reactor/StangelandKernel.java` (`Row`: butanes, pentanes, cuts, kept), `BedCycle.java` 217 and 705 |
| `desulfurisation_*` | hydrogen sulfide; the hydrocarbon stays the cut's own molecule | records, `makes: HydrogenSulfide` |
| `denitrogenation*` | ammonia | records |
| `saturation` | nothing; it takes hydrogen | record |
| `thermal_cracking` | 7 % of what cracks as gas (methane 30, ethylene 27, propylene 25, n-butane 18 %), the rest lighter liquids | sites `vessel`, `heat_side`, `column_bottom` only. `Reaction.Site.CATALYST_BED`: "only a Catalytic law acts there" |

So oil at 400 °C cracks thermally in a drum, a coil and a column's bottom, and stops cracking when it enters the reactor. On a catalyst with no acid support (the diesel and residue units' alumina) no hydrocarbon gas is made at all. The reaction test world's recycle gas stands at 97.7 to 99.1 % hydrogen once its hydrogen sulfide is out (the batch's own figures).

## 3. What the missing part is worth

COMPUTED from the mod's own thermal cracking record (`thermal_cracking-r1`: `k = 0.503 (n − 1)(1.57e-5 n − 3.9e-5) exp(−25258 (1/T − 1/773.15))` per second, 7 % of the cracked mass as gas), for the oil's 20 minutes in a bed:

| Oil | Temperature | Cracked | Gas, wt % of feed | Methane / ethane / propane / butane |
|---|---|---|---|---|
| Diesel (carbon number 16), U-300 | 360 °C | 0.14 % | 0.010 | 0.003 / 0.003 / 0.002 / 0.002 |
| Diesel | 380 °C | 0.47 % | 0.033 | 0.010 / 0.009 / 0.008 / 0.006 |
| Residue (carbon number 60, half of U-400's feed) | 400 °C | 22 % | 0.78 | 0.23 / 0.21 / 0.19 / 0.14 |
| Residue | 410 °C | 35 % | 1.23 | 0.37 / 0.33 / 0.31 / 0.22 |
| Vacuum gas oil (carbon number 30), U-500 | 390 °C | 3.3 % | 0.23 | 0.07 / 0.06 / 0.06 / 0.04 |
| Vacuum gas oil | 410 °C | 9.7 % | 0.68 | 0.20 / 0.18 / 0.17 / 0.12 |

The 20 minutes are an assumption (a bed's liquid holdup over its oil flow); `BedSolve` has the residence of each bed section and a build would use it.

A loop estimate for U-400 (32 kg/s of residue, 982 mol/s of recycle gas, 2 % purge; solubilities RECALLED, to be replaced by the engine's own flash): 0.78 wt % of gas is 4.7 mol/s of methane, 2.3 of ethane and 1.4 of propane. Methane leaves by the purge (20 mol/s of gas) and in the oil (about half its gas share times 100 mol/s of oil), so it settles near 7 %; with ethane and propane the hydrogen stands at about 88 to 90 %. That is the right order for a residue unit. The diesel unit would stay at 99 %: thermal cracking alone makes a tenth of what a real diesel hydrotreater's gas make is (0.3 to 0.6 wt %, RECALLED).

## 4. Proposal, for the owner to choose

**A. Thermal cracking runs in the catalyst bed, as in every hot place** (recommended, first). The record's sites gain `catalyst_bed`; the bed's cycle runs it on each bed section's oil with that section's residence and temperature. No new constant: the law, its rate and its gas shares are the ones the drums and coils use. It removes the special case of section 2.

- A fix that rests on an assumption, so two forms: **A1** (recommended) in a bed that holds sulfided catalyst the ethylene and propylene are booked as ethane and propane, their hydrogen taken from the gas and the heat by the package's formation enthalpies; **A2** they stay olefins, as in a drum.
- Effect: the table of section 3. Residue unit about 0.8 to 1.2 wt % of gas and a recycle gas near 88 to 90 % hydrogen; hydrocracker 0.2 to 0.7 wt % more gas; diesel unit unchanged within 0.03 wt %. The residue unit's conversion rises by what cracks thermally (22 % of its residue at 400 °C in 20 minutes), which a real residue unit also shows.

**B. Catalytic light gas from read yields** (second, after a literature read that is running): the hydrocracking kernel's light end split over methane, ethane, propane, isobutane and n-butane in place of butanes alone, and a mild cracking term on hydrotreating catalysts so that a diesel unit makes its few tenths of a percent. It needs sources for the split and the rates, a run in `tools/catalyst-law/`, and new record revisions.

**C. Nothing in the laws; state it.** A loop on 99.9 % make-up is cleaner than one on reformer hydrogen in any case. The test world's loops stay near 98 %, and the purges to the hydrogen unit carry almost only hydrogen.

My recommendation: A1 now as its own package in the catalyst lane, B after the read. Both move every stored figure of the three units (hydrogen taken, heat, yields, loop gas); the record revisions and the test world's references move with them, and the amine and the pressure swing batches read the new loop gas.

## 5. Open

- The owner's choice among A1, A2, B and C.
- Real yields by component and by unit (the literature read).
- The bed's oil residence as `BedSolve` has it, in place of the 20 minutes.
- The engine's own solubility of methane, ethane and propane in the separator's oil, in place of the recalled figures.
