# Catalyst life: the coke law revised

Owner, 2026-12-25: "Catalyst is deactivating too fast, current fouling & corrosion is calibrated for 500h operation. Adjust catalyst lifetime accordingly based on actual proportions (and
make sure it's configurable)"; "presence of hydrogen should suppress coking, that's the whole point of "hydro"cracking"; "seems we are running into a kinetic model issue, you need to dig
deeper and revise the equations and constants"; "check it with project's literature used when building the system". Lane: catalyst and trickle bed. Class: physics revised; results move (section 6).

## 1. The defect

A real diesel hydrotreater loses about a tenth of its activity in its first two weeks, then 0.5 to 1 °C a month, and runs 2 to 4 years between burns. In the game its catalyst lost 43 % of its
sites in the first 240 h on oil, and then nothing more, ever. The clock was not at fault: one catalyst year is 500 process hours, as for corrosion and fouling. The law was:

- Coke rose to a level, and the cover was counted against the *same oil's* level, so every oil, clean or dirty, ended at 0.6 of the sites.
- Hydrogen entered as its pressure to the power -0.5 on that level, and as nothing in the reference: more hydrogen hardly helped.
- Nothing aged with time but metals. A diesel holds none.

## 2. The law

Hydrogen splits on the sulfide's sites, spills over the surface and keeps the ground round them clear; the coke holds the rest. With `r` the dissolved hydrogen times the sites, against the pair
that clears half:

- **Held coke** = whole layer x (surface / 200 m²/g)^0.5 x precursors / (1 + r²). It comes and goes with the conditions, 60 h, three quarters at once.
- **Hardened share**: d/dt = (1 - hardened) x 7.90e-5 per hour x precursors / (r + 0.06). Only a burn gives these sites back.
- **Precursors** = 0.25 + 0.75 c / (c + 0.002), c = asphaltenes + 0.18 resins (kg/kg), times exp(-17.7 kJ/mol / R (1/T - 1/653.15)).
- **Activity** from coke = (1 - 0.4 min(1.5, held coke / 17.9 g per 100 g on 200 m²/g)) x (1 - hardened): counted against the surface, whatever the oil.

| Constant | Value | Basis | Mark |
|---|---|---|---|
| Whole layer | 31.7 g per 100 g | eleven levels in five papers, two pressure series | fitted |
| Hydrogen that clears half | 0.965 of that at 380 °C, 12 MPa | the same | fitted |
| Energy | 17.7 kJ/mol | Matsushita 2004b, 360 to 420 °C (Toulhoat's model: 20.9) | fitted |
| Precursors' floor | 0.25 | Jiang 2025, a diesel: 4.6 g of carbon per 100 g after 12 days at 6.4 MPa, 355 °C | read, fitted |
| A resin's weight | 0.18 of an asphaltene | Marafi 2001, a vacuum gas oil with no asphaltenes | read, fitted |
| Hardening | 7.90e-5 an hour | Laveille 2018: gas oil to 10 ppm on a cobalt catalyst at 5.57 MPa of hydrogen, 0.9 °C a month over 53 months | read, fitted |
| Hardening's floor | 0.06 | `r` at 0.69 MPa, under which a hydrotreating catalyst "cokes too rapidly" (US 4,776,945) | read, chosen |
| Hydrogen's power 2 in the level | - | Richardson 1996: the cleared area goes with the pressure squared | read |
| Hydrogen's power -1 in the hardening | - | the life ratio 1.6 from 700 to 1,100 psig | a search result's words |

The fit has one term fewer than before, at the same errors: residue levels a factor 1.15 (1.15), Gualda's nine pressures 1.10 (1.09), Richardson's six 1.07 (1.08).

## 3. Against the project's own literature

Nothing below is fitted. The 35 papers are in `research/2026-12-11-catalyst-trickle-bed/`.

| Source | Measured | Now | Before | |
|---|---|---|---|---|
| Tamm 1981, Fig. 10: first loss at 11.7 / 16.2 MPa of hydrogen, metals in it | 16 / 8 K | 17 / 10 K | 23 / 16 K | met |
| Chen 2022: activity within 100 h at 15 MPa | 0.6 to 0.8 | 0.69 to 0.66 | 0.59 to 0.49 | met |
| Toulhoat 2005, cobalt catalyst, Boscan, 390 °C, 15 MPa | 9.7 g C/100 g | 11.0 | 20 | met |
| Dautzenberg 1978, flat level; conditions not printed | 13 | 15.0 / 12.6 / 9.8 at 10 / 12 / 15 MPa | 18.6 | met |
| Gualda 1996, Table 5: sulfur sites left at 4 to 11.4 wt% of carbon | 0.65 to 0.79 | 0.55 to 0.86, a factor 1.15 | - | met |
| US 6,106,695: carbon on a vacuum gas oil's catalyst | about 10 wt% | 9.1 | 9.8 | met |
| Absi-Halabi 1991: coking constant, aromatics against asphaltenes | 0.21 | 0.25 | 0.65 | met |
| Newson 1975: life with 13 nm pores / 15 % macropores | about 2 / 1.3 | 2.00 / 1.38 | 2.46 / 1.46 | met |
| Tamm 1981: life at half the pellet diameter | 1.7 | 1.63 | 1.85 | met |
| Newson's plant, LHSV 0.5 from 346 °C | 4,500 to 5,000 h | 4,700 h | 4,800 h | met |
| Matsushita 2004a, molybdenum with no promoter | 20 g C/100 g | 25.9 | 22.6 | 1.3 times |
| Gualda 1996: the support alone against its catalyst | 1.8 to 2.5 | 1.66 | 1.41 | near |
| Newson's model: life at 5.5 against 10.3 MPa | 0.57 | 0.36 | - | too steep |
| Richardson 1996: a product with no residue against the bitumen | 0.53 | 0.85 with resins, 0.25 with none | 0.65 | open |
| Toulhoat 2005, metals catalyst, loading not printed | 5.6 g C/100 g | 17.0 | 15 | missed, 3 times |

From search results, the papers not read: hydrocracking 1 to 1.5 °C a month at 14 MPa (1.47 modelled); life 1.6 times longer from 700 to 1,100 psig (1.50); a pilot 42 times slower at 52 than at
32 bar (1.6 modelled: missed).

## 4. In play

One catalyst year is `catalyst.yearProcessHours` in the server's config, 500 process hours by default: 125 h of play at the default time scale. It sets the pace of coke, hardening, metals, sintering,
sulfiding and burns together, each in its real proportion. Working sites, each reactor of the test world at its own conditions (bed solve, first zone / last zone):

| Catalyst hours | Diesel | Gas oil treater | Cracker | Residue |
|---|---|---|---|---|
| 240 (3.4 h of play) | 0.88 | 0.87 / 0.82 | 0.75 / 0.69 | 0.60 / 0.76 |
| 1,000 | 0.85 | 0.85 / 0.79 | 0.72 / 0.66 | 0.54 / 0.72 |
| 4,000 | 0.75 | 0.79 / 0.71 | 0.62 / 0.56 | 0.39 / 0.60 |
| 8,760 (125 h of play) | 0.62 | 0.70 / 0.60 | 0.49 / 0.44 | 0.23 / 0.46 |
| Before, from 240 h on | 0.57 | 0.60 | 0.62 | 0.62 / 0.62 at 8,760 h |

The diesel's sulfur left goes from 9e-6 of its feed new to 2.2e-4 after a year at one temperature, still under 10 ppm in the product; after two years it needs a hotter bed.

## 5. Structure

- `CokeLaw`: the law above. `level` returns the held coke's level and the hardening; `covered`, `harden` are new. The reference level is gone, and with it a term of `Activity.of`.
- `CatalystState.hardened`, an appended fact: absent on an old item or save, read as 0. A burn lowers it with the coke. Merged items mix it by mass.
- The coke's carbon still comes from the oil and goes back to it when hydrogen takes held coke off (`ReactorOperation.coked`); hardening moves no mass.
- No oil, no hardening. The item names its hardened share from 0.5 % up.
- The simulator ages a bed in growing steps (`BedLife.aged`): each half the age it starts at, never under 100 h, so a year takes 12 bed solves, not 40. Against 100 h steps the sites stand
  within 0.01 and the sulfur left within 5 % of itself.
- The test world's aged cases stand where the new law loses what the old one lost at 1,000 h, so that no built size moves: U-300 at 8,760 h, U-500 at 7,000 h, U-400 at 500 h
  (`COKED_HOURS` in each unit's class).
- Network protocol `icheme-50`: the item's stream codec carries one number more.

## 6. Moved references

The rates were fitted with the first coke on the catalyst, so with less of it on they were fitted again (calibration 3, `records.mjs`):

| Record | Before | Now | |
|---|---|---|---|
| `desulfurisation_bound` r3 | 6.590e-8 | 6.928e-8 | +5 % |
| `denitrogenation_bound` r3 | 4.671e-10 | 4.960e-10 | +6 % |
| `deoxygenation` r2 | 2.138e-5 | 2.105e-5 | -2 % |
| `demetallation_vanadium` r3 | 7.562e-5 | 8.424e-5 | +11 % |
| `demetallation_nickel` r3 (0.044 of vanadium's, was 0.034) | 2.548e-6 | 3.684e-6 | +45 % |

The fits' errors stand: the sulfur's twelve points a factor 1.29 (1.29), vanadium's removal 7 points (7), nickel's 10 (9; the limit is 15), the asphaltenes' 7.1 (6.9).

| Test world, on the stored sheets | Before | Now |
|---|---|---|
| U-300, aged: hours, product sulfur, make-up | 1,000 h, 1.44 ppm, 22.785 mol/s | 8,760 h, 0.70 ppm, 23.361 mol/s |
| U-400, fresh: fuel oil and distillate sulfur | 264 and 22.9 ppm | 213 and 18.9 ppm |
| U-400, aged: hours, oil inlet, make-up, the same sulfurs | 1,000 h, 332 °C, 289.55 mol/s, 668 and 58.3 ppm | 500 h, 328 °C, 294.1 mol/s, 595 and 53.4 ppm |
| U-500, fresh: make-up, first cracker bed's rise | 333.61 mol/s, at most 7.7 K | 334.89 mol/s, 7.9 K |
| U-500: H-503's outlet, naphtha fresh, reflux pump | 350 °C, 4.91 kg/s, 105.8 m³/h | 348 °C, 4.91 kg/s, 106.2 m³/h |
| U-500, aged: hours, naphtha, make-up | 1,000 h, 3.26 kg/s, 281.56 mol/s | 7,000 h, 3.24 kg/s, 281.56 mol/s |

Every size and bore of the three units stands, and their bypasses within 0.01. In the world U-400's heater no longer stands 8 K under the
sheet on old catalyst but 4 K, as on fresh. The tutorial's pore recording plugs at 13,000 h (11,000 before).

## 7. Tests

- `tools/catalyst-law/law.mjs`, whole run: every check passes; `records.mjs --check`: every record holds the fixture's numbers.
- The picked classes (`affected.mjs select`): 6,512 tests, all pass but `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, which waits for the translation commit (two keys of an
  earlier batch). `LanguageFilesTest` and `UnitTextTest` were not run: they fail until that commit.
  The last picks, on the final settings: 123 classes, 821 tests, none failed.
- New: `CokeLawTest` (hydrogen clears coke, coke hardens, a burn gives the sites back), the hardened share in `CatalystBookkeepingTest`, `CatalystComponentCodecTest` and the save image
  `schema-37-hardened`.
- GameTests: `hydro-reactor`, `-residue`, `-treater`, `-cracker`, `hydro-purifier`, `reactor`, `catalyst`: 12 of 12.
- Review worlds, each on a new world; every unit comes up by its own controls and holds its marks:

| World | Hottest bed on the way up / after | Result |
|---|---|---|
| U-300, hydrogen and feed outages | 323 / 324 °C | pass |
| U-400 fresh, hydrogen and feed outages | 431 / 418 °C | pass; vanadium removed 75 % and more, 73 to 75 % for some minutes after an outage |
| U-400 at 500 h | 414 °C | pass; vanadium 79.5 %, sulfur 96 % |
| U-500 fresh, three outages | 427 / 467 °C (R-502 without its oil) | pass |
| U-500 at 7,000 h | 441 °C | pass |
| The whole reaction world | - | pass |

  U-400's fresh bed starts hotter than before (405 °C): its first coke now takes less.

## 8. For the owner

- Hydrogen's effect on the ageing is weaker than one pilot shows at low pressure (32 bar), and stronger than Newson's model on a residue at 5.5 MPa.
- A wide-pore, low-metals catalyst carries 3 times the coke Toulhoat measured on one. Its loading is not printed, so the cause stays open.
- The active phase's own growth with time is inside the hardening, not a term of its own: a burn gives back all of it here, 90 % in a plant (Laveille 2018).
- Papers that would settle the hardening's hydrogen power are not open to read; none is needed for the default setting.

Sources read for this batch: [Jiang 2025](https://pmc.ncbi.nlm.nih.gov/articles/PMC12290697/),
[Laveille 2018](https://www.research-collection.ethz.ch/server/api/core/bitstreams/dac1cab0-282e-4c2b-a1b3-240b0896ae4f/content), [US 4,776,945](https://patents.google.com/patent/US4776945),
[US 6,106,695](https://patents.google.com/patent/US6106695).
