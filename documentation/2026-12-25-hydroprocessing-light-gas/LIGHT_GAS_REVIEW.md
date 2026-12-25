# Hydroprocessing makes no methane, ethane or propane: review and proposal

Status: BUILT 2026-12-25 in form A1 with B1 (section 6), the owner's choice: "Thermal and acid gas". Class: PHYSICS (every result of the three hydroprocessing units would move). Found while planning the pressure swing adsorption unit (`2026-12-25-pressure-swing-adsorption`); the owner's word on it, 2026-12-25: "That's not good".

Marks: READ (seen in the code or on the page), FETCH (an agent's extraction of a patent's own table, to be checked on the page before a constant is fixed), COMPUTED (arithmetic shown or scripted here), RECALLED (from memory, to be read before a build).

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

A loop estimate for U-400 (32 kg/s of residue, 982 mol/s of recycle gas, 2 % purge; solubilities RECALLED, to be replaced by the engine's own flash): 0.78 wt % of gas is 4.7 mol/s of methane, 2.3 of ethane and 1.4 of propane. Methane leaves by the purge (20 mol/s of gas) and in the oil (about half its gas share times 100 mol/s of oil), so it settles near 7 %; with ethane and propane the hydrogen stands at about 88 to 90 %. That is the right order for a residue unit. The diesel unit would stay at 99 %.

### 3a. Real yields (an agent's literature read, 2026-12-25)

| Service | Conditions | Light gas, wt % of feed | Source |
|---|---|---|---|
| Residue, fixed bed (demetallation and desulfurisation) | 390 to 394 °C, 150 bar | C1 to C4 1.61 to 1.86; hydrogen taken 1.67 to 1.77 | US 10,597,591, Table 4 (FETCH) |
| Residue, ebullated bed, 60 % conversion | 410 °C, 156 bar | split of C1 to C4 by weight: methane 25, ethane 22, propane 29, butanes 25 % | US 7,479,217, Ex. 1 (FETCH; COMPUTED from mol %) |
| Vacuum gas oil desulfurisation | 370 to 430 °C, 40 to 55 bar | C1 to C4 0.04, 0.12, 0.30, 0.35 as the product's sulfur falls from 0.79 to 0.05 % | US 4,006,076, Table I (FETCH) |
| Gas oil hydrotreating | 300 to 380 °C, 80 bar | liquid yield 99 falling to 98 %, of which hydrogen sulfide is 1.1: C1 to C4 about 1 or less | Toth et al. 2010, Fig. 1 (READ by the agent) |
| Hydrocracking, second stage, zeolite | 275 to 342 °C, 88 to 135 bar, 36 to 49 % conversion | methane 0.00 to 0.01, ethane 0.00 to 0.01, propane 0.11 to 0.33, isobutane 0.79 to 1.63, n-butane 0.15 to 0.54 | US 10,183,282, Tables 13 and 14 (FETCH) |

What they say:

- **Methane and ethane are thermal.** Clean acid cracking makes almost none; a hydrocracking model's rule set states that they form only by thermal cracking and that propane and butanes come from the acid path (Ferreira da Silva et al. 2007, READ by the agent). The kernel's lack of methane and ethane is right for the acid path; what it lacks there is propane (10 to 14 % of its C1 to C4) and the isobutane share (isobutane over n-butane 2.7 to 5.4; the mod books all as n-butane).
- **The mod's thermal law is the right order for residue.** 0.8 to 1.2 wt % computed at 400 to 410 °C against 1.6 to 1.9 measured on a fixed bed, with about the measured split (the record: methane 30, C2 27, C3 25, C4 18 %; measured 25, 22, 29, 25 %).
- **A diesel or gas oil hydrotreater makes 0.04 to 0.35 wt %**, rising with severity. Thermal cracking gives 0.01 to 0.03 there, so that unit needs a catalytic term to show its gas.
- **Light gas takes 10 to 14 % of the hydrogen** such a unit consumes (COMPUTED by the agent, one hydrogen a light molecule).
- **The make-up matters as much as the make.** Published loops at 73 to 75 % hydrogen run on make-up of 87.5 % or purge 8 to 10 % of their gas; a unit on high-purity make-up is quoted at 89 % (FETCH: US 6,171,472; PTQ Q4 2023). On 99.9 % make-up from the swing unit a loop is cleaner than these.

### 3b. With the solver's own time and temperatures (2026-12-25, on `claude/acid-removal`)

`BedSolve`'s residence (line 760) is catalyst mass over oil volume flow, not a time. Turned into one: that over the bulk density is the bed's volume over the oil flow, times the share
of the bed that holds oil (the pores, 0.35 to 0.41 of it from each pellet, and 0.15 round the pellets, an assumption). Fresh catalyst, the stored sheets' streams:

| Reactor | Oil in the bed | Temperature, first to last zone | Cracked | Gas, wt % of the feed |
|---|---|---|---|---|
| R-301, diesel | 15 min | 313 °C | 0.00 % | 0.00 |
| R-501, gas oil | 32 min | 332 to 391 °C | 4.2 % | 0.29 |
| R-502, clean gas oil | 33 min | 379 to 383 °C | 3.4 % | 0.24 |
| R-401, residue (the half with carbon number 60) | 58 min | 321 to 394 °C | 22 % of that half | 0.76 |

So A1 shows on the residue and gas oil units and not on the diesel unit, as section 3 said with its 20 minutes.

## 4. Proposal, for the owner to choose

**A. Thermal cracking runs in the catalyst bed, as in every hot place** (recommended, first). The record's sites gain `catalyst_bed`; the bed's cycle runs it on each bed section's oil with that section's residence and temperature. No new constant: the law, its rate and its gas shares are the ones the drums and coils use. It removes the special case of section 2.

- A fix that rests on an assumption, so two forms: **A1** (recommended) in a bed that holds sulfided catalyst the ethylene and propylene are booked as ethane and propane, their hydrogen taken from the gas and the heat by the package's formation enthalpies; **A2** they stay olefins, as in a drum.
- Effect: the table of section 3. Residue unit about 0.8 to 1.2 wt % of gas and a recycle gas near 88 to 90 % hydrogen; hydrocracker 0.2 to 0.7 wt % more gas; diesel unit unchanged within 0.03 wt %. The residue unit's conversion rises by what cracks thermally (22 % of its residue at 400 °C in 20 minutes), which a real residue unit also shows.

**B. The acid path's light end, from the read yields** (second). Two parts, each small:

- **B1**: the kernel's butanes become propane, isobutane and n-butane by a read split (propane 10 to 14 % of the light end; isobutane 2.7 to 5.4 times n-butane, falling with temperature). No methane or ethane there: they are A's.
- **B2**: a mild cracking term on hydrotreating catalysts, so that a diesel or gas oil unit makes its 0.04 to 0.35 wt % as severity rises. No open rate law was found for it; the nearest is a lumped model's gas path (Legorreta-Trejo et al. 2019, READ by the agent: residue to gas 0.0011 per hour at 370 °C and 0.0036 at 400 °C on a cobalt-molybdenum catalyst, two temperatures only). A fit to US 4,006,076's four points is the alternative; either is a stated fit.

Both need the patent tables checked on the page, a run in `tools/catalyst-law/`, and new record revisions.

**C. Nothing in the laws; state it.** A loop on 99.9 % make-up is cleaner than one on reformer hydrogen in any case. The test world's loops stay near 98 %, and the purges to the hydrogen unit carry almost only hydrogen.

My recommendation: A1 and B1 together as one package in the catalyst lane (methane and ethane from the thermal path, propane and isobutane from the acid path: what the sources say each makes); B2 after its tables are read on the page. Both move every stored figure of the three units (hydrogen taken, heat, yields, loop gas); the record revisions and the test world's references move with them, and the amine and the pressure swing batches read the new loop gas.

## 5. Open

- B2, the mild cracking on hydrotreating catalysts: a diesel or gas oil hydrotreater still makes less gas than a real one (0.04 to 0.35 wt %).
- Not reached: Sanchez, Rodriguez and Ancheyta 2005 (Ind. Eng. Chem. Res. 44, 9409: a five-lump model with a gas lump; paywalled, for the owner to fetch if B2 is wanted); Pashikanti 2011 (Virginia Tech dissertation, two commercial hydrocrackers on plant data: open, not opened).
- The engine's own solubility of methane, ethane and propane in the separator's oil, in place of the recalled figures.

## 6. What was built (A1 with B1)

**The patent's page, read before the constant was fixed.** US 10,183,282, Table 14 (second stage, 331 and 342 °C): propane 0.33 and 0.33, isobutane 1.63 and 1.45, n-butane 0.53 and 0.54 wt %: 13.7, 64.0 and
22.3 % of the light end. Table 13 (275 and 282 °C): 0.12 / 0.98 / 0.18 and 0.11 / 0.79 / 0.15. Methane and ethane 0.00 to 0.01 in both.

**The laws.**

- `thermal_cracking` r2 acts at `catalyst_bed` too, with its own rate, gas share and products. The time is the bed's own: the pellets' fresh pores and the void's liquid saturation (Larachi) over the oil's
  volume flow, in place of section 3b's 0.15. New fields: `gas[].saturated` (ethylene's share leaves as ethane, propylene's as propane) and `heat_joule_per_mole_hydrogen`.
- Each molecule made takes one mole of hydrogen from the gas. What the products' formulas hold beyond it is `hydrogen_given`, as a drum books it. The first build took all of the formulas' hydrogen from the gas:
  3.50 wt % against 2.73 without the law, and U-400 ran away on it.
- The heat, 42 kJ per mole of hydrogen: an olefin's hydrogenation, 127 kJ, less the crack's 85. Hydrocracking's read value is the same.
- `hydrocracking` r2: the kernel's butanes split by `kernel.light_end`, at every temperature.

**Simplifications, open to the owner's veto.**

| Simplification | Effect |
|---|---|
| Resins and asphaltenes do not crack by heat in the bed, as in a drum | A residue's gas stands low: 0.7 % on U-400, which averages 370 °C; 1.8 % in the test bed at 390 °C (1.6 to 1.9 measured) |
| None below 613 K, the record's window | A diesel bed below 340 °C makes none; real ones make some 0.04 % |
| The fresh pellet's pores hold the oil at any age | An old catalyst's oil stays some percent shorter |
| The light end's split does not move with temperature | At 280 °C isobutane over n-butane is 5.3, not 2.9 |

**Two faults found on the way, fixed in the same change.**

- A process simulator's sheet carries a short list of compounds, without olefins. The bed's rows then lost ethylene's and propylene's shares and spread them on methane and butane. The rows now read the saturated compounds.
- A bed that ran away until its hydrogen was spent was refused for "free water": near the mixture's critical point the flash files the gas as a second liquid, 0.2 % water. The bed now reads the lighter of two liquids
  as the gas where neither is water (`EngineBedThermo`).

**The test world's units, on the stored sheets.**

| Unit | What | Before | Now |
|---|---|---|---|
| U-300, diesel | everything | | no change |
| U-400, residue, fresh | gas, C1 to C4, share of the feed | none | 0.70 % |
| | make-up hydrogen, mol/s; aged | 317.5; 294.1 | 335.1; 313.8 |
| | fuel oil and distillate, kg/s | 27.55 and 4.10 | 26.41 and 4.87 |
| | hydrogen in the purifier's feed | 98 % | 96.9 % |
| | D-404's feed | 45 °C | 52 °C: at 45 °C, A-402 needs more pressure than the drum leaves it |
| | changed sizes | | E-401 (3 tubes for 4), A-401 (4.5 by 9 m for 3.5 by 7), D-404 (3 m for 2), the cold letdown, five lines |
| U-500, gas oil, fresh | gas, C1 to C4, share of the feed | 1.6 %, all n-butane | 2.1 %: methane 0.06, ethane 0.05, propane 0.31, isobutane 1.22, n-butane 0.46 |
| | make-up hydrogen, mol/s; aged | 334.89; 281.56 | 340.1; 289.9 |
| | T-501's feed | 348 °C | 346 °C: it keeps the column at 3.5 m |
| | changed sizes | | A-502 (4 by 8 m for 2.5 by 5) |
| | after 7,000 h: naphtha, jet, diesel, kg/s | 3.20, 4.94, 5.99 | 3.29, 4.80, 5.90 |

**Memory.** Heat makes nine cuts of a feed that is one cut, so the zones under the first keep entries for all nine. A loaded four-zone reactor keeps 33.1 kB on such a feed
(30.7 kB with no metals); the test's limit goes from 32 to 34 kB.

**A residue bed runs away sooner.** New catalyst at old catalyst's inlet (328 °C) rose 68 K in its first bed before; now it passes 500 °C and takes more hydrogen than the make-up brings. At its own inlet, 304 °C, it is
steady, and 6 K hotter its second bed rises 61 K. In the world U-400's hottest bed touches 466 °C as it starts (431 before) and settles at 411.

**Checks.**

- The law on the reference bed, residue at 390 °C: 1.80 wt % of C1 to C4 (methane 0.54, ethane 0.49, propane 0.45, n-butane 0.32; US 10,597,591 measures 1.61 at 390 and 1.86 at 394 °C); hydrogen taken 2.95 wt %, 2.73
  without the law. New test: `LightGasTest`.
- Adapted: the bed, reaction, record and unit tests; `pore_life.json` recorded again, the same plug hour.
- In the review world, each unit from its build with every control on:

| Unit | Run | Hottest bed | Outcome |
|---|---|---|---|
| U-400 | fresh, hydrogen and feed outages | 466 °C, starting (431 before) | pass; recycle gas 97 % hydrogen, 0.5 to 0.6 % methane to propane; 1.3 % while starting |
| U-400 | 500 h | 422 °C, starting (414 before) | pass; vanadium removed 74 % and rising |
| U-500 | fresh, two make-up outages and one of the oil pump | 471 °C, R-502 with its oil pump off (468 before) | pass |
| U-500 | 7,000 h | 461 °C, R-501 starting (444 before) | pass; conversion 0.35 |

- The final lane, once, at `e31e065bb`: 5,556 tests of 836 classes pass, the translations' among them; the chain-100 regression is exact; the campaign holds the seeds the last stored lane
  holds, by the same classes (6, 279, 514, 621, 678). Two GameTests failed; after the fixes the picks of the change and those GameTest batches ran again:
  - A 0.5 m column's reflux took 0.09 m, not 0.25 m. From main's 0.44.13 (`b425dd3be`): a thin neck's collision radius of 0.088 m also stood in the search for the largest pipe
    (`NozzleBore`), so a 0.1 m neck met itself. The search reads the necks as drawn again (`ShapeRasterizer.drawn`); the collision stays.
  - The empty pilot reactor's test read the world's clamp counter as its own. The benches before it in the world had left 1.4e-12 mol of rounding there; the test now counts what it adds: 0. Both fixes: `2e8b4e4bc`.

**Tools.** None added: the probes stood in `tmp/`. `tools/catalyst-law` and `tools/cracking-law` changed in their texts only. Tutorial: no change (its steps say nothing of the gas a bed makes).
