# Amine loss and corrosion: sources and game-depth laws

Read 2026-12-25. Conventions:

- **[R]** read in the source at the URL given. **[C]** computed here from [R] numbers. **[J]** judgement of this note, not sourced.
- "pdf p." is the page of the PDF file; "p." is the printed or slide page.
- 1 mpy = 0.0254 mm/y. 1 lb/MMscf = 16.0 kg per million Sm³ (15 °C, 1 atm) [C].
- "Loading" is mol acid gas per mol amine.

## Source list

| Key | Source | URL read |
|---|---|---|
| S1 | J. D. Davis, *Thermal Degradation of Aqueous Amines Used for CO2 Capture*, PhD, UT Austin, 2009 | https://sites.utexas.edu/rochelle/files/2015/02/Davis-2009-Thermal-Degradation-of-Aqueous-Amines-Used-for-Carbon-Dioxide-Capture.pdf |
| S2 | F. Closmann, *Oxidation and Thermal Degradation of MDEA/Piperazine in CO2 Capture*, PhD, UT Austin, 2011 | https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/02/closmann_dissertation_20119.pdf |
| S3 | A. Sexton, *Amine Oxidation in CO2 Capture Processes*, PhD, UT Austin | https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/02/Andrew_Sexton_Dissertation.pdf |
| S4 | N. Hatcher, M. Miglani, A. Govindarajan, *Design Guidelines for Heat Stable Salts Levels in Amine Systems*, SulGas 2020 (Optimized Gas Treating) | https://cdn.csdurant.com/media/ogtrt.com/publications/317/SulGas_2020_Heat_Stable_Salts_Guidelines.pdf |
| S5 | N. Hatcher et al., *Predicting corrosion rates in amine and sour water systems*, PTQ Gas 2014 | https://cdn.csdurant.com/media/ogtrt.com/publications/74/gas_14_ogrt.pdf |
| S6 | J. Cantrell (BR&E), C. Jones (INEOS), *Neutralization of Heat Stable Salts Revisited*, Brimstone 2025 | https://www.bre.com/PDF/Neutralization-of-HSAS-Revisited.pdf |
| S7 | E. Baumeister, R. Souza (Dow), *Amine degradation and associated problems in the gas treating unit*, Rio Oil & Gas 2008, IBP2323_08 | https://www.osti.gov/etdeweb/servlets/purl/21177888 |
| S8 | E. Teletzke, B. Madhyani (INEOS), *Minimise amine losses in gas and liquid treating*, PTQ 2018 (web text; figures not shown) | https://www.digitalrefining.com/article/1001504/minimise-amine-losses-in-gas-and-liquid-treating |
| S9 | BR&E blog, *Amine Thermal Degradation*, 2008, quoting Meisen & Kennard 1982 and Stewart & Lanning 1994 | https://bre.com/Blog/Amine-Thermal-Degradation.aspx |
| S10 | J. Polasek, J. Bullin (BR&E), *Selecting Amines for Sweetening Units* | https://bre.com/PDF/Selecting-Amines-for-Sweetening-Units.pdf |
| S11 | J. Jechura, Colorado School of Mines CBEN408 slides, quoting GPSA 14th ed. Fig. 21-4 and a Dow table (2009) | https://people.mines.edu/jjechura/wp-content/uploads/sites/120/2019/02/CBEN408_07_GasTreating.pdf |
| S12 | S. Hjelmaas et al., Technology Centre Mongstad, Energy Procedia 114 (2017) 1166-1178; also reviews Kittel 2009 and Cousins 2013 | https://gassnova.no/app/uploads/sites/5/2022/04/09-Corrosion-Materials.pdf |
| S13 | *Corrosion of Carbon Steel in MDEA-Based CO2 Capture Plant under Regenerator Condition: Effects of O2 and Heat-Stable Salts*, CORROSION 71(1) (Ohio University) | https://www.icmt.ohio.edu/documents/Journals2014/Corrosion%20of%20Carbon%20Steel%20in%20MDEA-Based%20CO2%20Capture%20Plant%20under%20Regenerator%20Condition%20Effect%20of%20O2%20and%20HSS.pdf |
| S14 | Patent USH2287H1, carbon steel in 50 % MDEA at 50 °C | https://patents.google.com/patent/USH2287H1/en |
| S15 | Dow patent US 4,431,563 (1984), plant and laboratory corrosion rates in MEA | https://patents.google.com/patent/US4431563A/en |
| S16 | Carbon steel in MEA and DETA solutions, PMC10955713 (open access) | https://pmc.ncbi.nlm.nih.gov/articles/PMC10955713 |
| S17 | C.-T. Liu, PhD, UT Austin, 2022 (piperazine; used only for the velocity effect) | https://sites.utexas.edu/rochelle/files/2022/10/Ching-Ting-Liu_Dissertaion_Full.pdf |
| S18 | Pall Corporation, *Amine Systems: Corrosion Overview*, LRGCC 2018 slides | https://author-pall-prod.pall.com/content/dam/pall/oil-gas/literature-library/non-gated/pdf/refinery-amine-system.pdf |
| S19 | Nexo Solutions (D. Engel), *Corrosion mitigation of amine units using MEA*, PTQ 2025, parts 1 and 2 | https://digitalrefining.com/article/1003215/corrosion-mitigation-of-amine-units-using-mea-for-deep-co2-removal-part-1 and https://digitalrefining.com/article/1003253/corrosion-mitigation-of-amine-units-using-mea-for-deep-co2-removal-part-2 |
| S20 | *Trends in Tragedy: an in-depth study of amine system failures* | https://ammoniaknowhow.com/trends-in-tragedy-an-in-depth-study-of-amine-system-failures-2/ |
| S21 | Stainless Steel World Americas, *Amine corrosion: the role of stainless steel in mitigation* | https://ssw-americas.com/featured-story-amine-corrosion-the-role-of-stainless-steel-in-mitigation/ |
| S22 | Honeywell slides 2019, sour water joint industry programme; slide 16 is NACE 06576 = API RP 932-B Fig. 7; slide 17 is NACE 10349 | https://cdn.digitalrefining.com/data/literature/file/803352793.pdf |
| S23 | Trimeric, *Specifying internals in sour water strippers, part 2* (Hydrocarbon Processing, pre-publication) | https://www.trimeric.com/assets/hydrocarbon-processing---specifying-internals-in-sour-water-strippers-part-2-(29dec2020)_3-jan-2022-(1).pdf |
| S24 | hghouston.com, *Ammonium Bisulfide Corrosion in Hydrotreating Units* | https://hghouston.com/archive/special-corrosion-topics/ammonium-bisulfide |
| S25 | PTQ Q2 2024 p. 97 (diesel hydrotreater corrosion study) | https://ptqmagazines.digitalrefining.com/view/747650962/97/ |
| S26 | Digital Refining Q&A 27, amine unit corrosion | https://www.digitalrefining.com/qanda/27 |
| S27 | Berry, White, Boyd (Battelle/API) 1976, sour water strippers, abstracts only | https://www.osti.gov/biblio/7318438 and https://www.osti.gov/biblio/5032782 |

---

# A. Amine loss

## 1. Thermal degradation

Common facts [R]: it needs CO2 (S9 quoting Meisen & Kennard: DEA degradation "requires the presence of carbon dioxide"). MEA and DEA go through the carbamate and an oxazolidone; MDEA forms no carbamate and is much slower (S1 pdf p. 62, 68). H2S-only service therefore gives almost no degradation by this route [J, follows from the mechanism].

### MEA (S1)

- First order in CO2, slightly more than first order in MEA; about 33 kcal/mol (abstract, pdf p. 9). Range 15-40 wt%, loading 0.2-0.5, 100-150 °C.
- Table 4.5, pdf p. 131, k = A exp(-Ea/RT):

| Constant | A | Ea, kcal/mol | Step |
|---|---|---|---|
| k1 | 1.05E16 L/(day mol) | 34.4 | MEA + oxazolidone to HEEDA (rate-limiting entry) |
| k2 | 2.15E16 L/(day mol) | 33.3 | HEEDA to trimer |
| k3 | 3.28E15 L/(day mol) | 31.5 | trimer to polymer |
| k4 | 3.58E16 L/(day mol) | 33.0 | HEEDA to HEIA |
| k-4 | 4.47E15 1/day | 32.6 | reverse |
| k5 | 3.65E15 L/(day mol) | 31.3 | trimer to its imidazolidone |

  [CO2] in mol/L stands in for the oxazolidone (pdf p. 126). Step k1 uses two MEA (one as oxazolidone).
- Reduced form [C]: **d[MEA]/dt = -2 k1 [MEA][CO2]**. It reproduces the full model of Table 4.6 (pdf p. 134) within about 4 %: 0.2 / 120 °C / 107 d gives 4.15 M (model 4.12, measured 3.95); 0.5 / 135 °C / 14.2 d gives 3.72 (3.64, 3.34); 0.5 / 150 °C / 4 d gives 3.45 (3.33, 3.15).
- Independent check: S2 pdf p. 39 quotes Davis as 0.021 per week at 120 °C; the reduced form gives 2.16 %/week at 30 wt% and loading 0.4 [C].
- S1 is inconsistent on the temperature effect: "double every 16.7 °C" (pdf p. 131), "quadrupling every 16.7 °C" (pdf p. 165). The constants give a factor of about 5 to 6. Use the constants.
- Loss per tonne CO2, 7 m MEA, lean 0.2, rich 0.52 (Table 4.13, pdf p. 150): 106.8 °C 8.0 g; 118.7 °C 19 g; 131.7 °C 52 g; 145.1 °C 156 g; 158.4 °C 455 g MEA/t CO2. Three quarters of it happens in the reboiler (pdf p. 9).

### DEA

- Products HEOD (reversible), THEED, BHEP. Kennard & Meisen 1985 as reviewed in S1 (pdf p. 54-56): 90-250 °C, 1-100 wt%; first-order constant flat at 0-10 wt%, rises quickly 10-30 wt%, then flat; about 23 kcal/mol at low temperature; rises with CO2 up to loading 0.5, then no further.
- Kim & Sartori at 120 °C (S1 Table 2.2, pdf p. 62): DEA + CO2 to HEOD k1 = 5.3E-7 L/(mol s), reverse 21.2E-7 1/s, K = 0.25 L/mol.
- Table 2.3, pdf p. 68 (blends of 3.4 M MDEA with 0.8 M MEA or DEA, 2.58 MPa CO2), first-order constants in 1/h:

| Amine | 100 °C | 120 °C | 135 °C | Ea, kcal/mol |
|---|---|---|---|---|
| MEA | 2.8E-4 | 1.1E-3 | 2.9E-3 | 20.4 |
| DEA | 2.1E-3 | 5.5E-3 | 1.1E-2 | 13.9 |
| MDEA | 2.2E-5 | 1.1E-4 | 3.1E-4 | 23.0 |

  This is a high CO2 pressure (rich end), so it is an upper bound for a reboiler.
- The Kennard thesis (UBC 1983, hdl 2429/24309) holds the full constants. The UBC site asks for a browser verification, so it was not read.

### MDEA (S2)

- 7 m (about 45 wt%) MDEA alone, loading 0.2, 150 °C: k1 = 8.06E-7 1/s (pdf p. 163), consistent with Chakma & Meisen 1997 (pdf p. 165). Ea about 60 kJ/mol (Chakma & Meisen 57.4). Loss rates at loading 0.2: 1.6, 2.2, 3.0 mmol/(L h) at 120, 135, 150 °C (Table 4.5, scatter ±0.7 or more).
- Universal model for 7 m MDEA / 2 m piperazine (Fig. 7.11, pdf p. 248; Eq. 7.12-7.13): first order in protonated amine, **k = 4E10 exp(-12555/T) × loading, 1/h**, Ea 104 kJ/mol, 120-150 °C, R² 0.85.
- Cross-check [C]: at 120 °C and loading 0.2 this gives 1.1E-4 1/h, equal to the MDEA entry of Table 2.3 above.

### Worked numbers, percent of the HOT amine lost per week [C]

Lean loading decides, because most of the hot hold-up is the reboiler and the bottom of the stripper. The plant loss is this number times the fraction of the inventory that is hot.

| Case | 110 °C | 120 °C | 127 °C | 135 °C |
|---|---|---|---|---|
| MEA 20 wt%, loading 0.12 | 0.14 | 0.43 | 0.93 | 2.2 |
| MEA 20 wt%, loading 0.35 | 0.40 | 1.3 | 2.7 | 6.2 |
| MEA 30 wt%, loading 0.4 | 0.69 | 2.2 | 4.6 | 10.3 |
| DEA 30 wt%, loading 0.01 (law 1) | 1.2 | 1.8 | 2.5 | 3.5 |
| DEA 30 wt%, loading 0.05 (law 1) | 5.6 | 8.8 | 12 | 16 |
| MDEA 45 wt%, loading 0.01 | 0.04 | 0.09 | 0.16 | 0.29 |
| MDEA 45 wt%, loading 0.05 | 0.20 | 0.45 | 0.79 | 1.5 |

DEA is thin: Kim & Sartori's forward step gives about 4.6 %/week at loading 0.05 and 120 °C, half of law 1, and part of it is reversible.

## 2. Reboiler temperature limits [R]

| Amine | Statement | Source |
|---|---|---|
| all | bulk below 260 °F (127 °C); tube skin 300-325 °F (149-163 °C), never above 350 °F (177 °C); fired heat flux below 8,000 Btu/(h ft²) | S9 quoting Stewart & Lanning 1994 |
| all | tube temperature below 165 °C (330 °F) "will largely eliminate thermal degradation" | S20 |
| MEA | reboiler 225-260 °F (107-127 °C) | S11 p. 23 (GPSA) |
| DEA | 230-260 °F (110-127 °C) | S11 p. 23 |
| DGA | 250-270 °F (121-132 °C) | S11 p. 23 |
| MDEA | 230-270 °F (110-132 °C) | S11 p. 23 |
| MEA/DGA; DEA/MDEA | steam reboiler average flux 9,000-10,000; 6,300-7,400 Btu/(h ft²) | S11 p. 23 |

Steam pressure: no named primary source read. A web article (industrialmonitordirect.com, search summary only) gives 50 psig saturated steam, 297 °F (147 °C). 147 °C sits just under the skin-temperature range above.

## 3. Oxidation [R]

- Products: formate, acetate, glycolate, oxalate, bicine, ammonia, DEA from MDEA (S2 pdf p. 185; S7 p. 5).
- MEA: about 1.5 mol MEA lost per mol O2 absorbed when O2 mass transfer controls; O2 uptake, not kinetics, sets the rate (S3 pdf p. 199-200). Flue gas estimate 0.92 kg MEA/t CO2; Goff 0.29-0.73; ABB plant 0.45; 3.6 with all losses, 20 wt% MEA (same pages).
- MDEA: per mol O2, 0.09 formate, 0.14 total formate, 0.35 bicine (S2 Table 5.2, pdf p. 195). Laboratory loss 0.12 mmol/(L h), against 6.9-11.7 for MEA (pdf p. 185).
- With H2S present O2 goes to thiosulfate first: 2 H2S + 2 O2 + 2 Am = 2 AmH+ + S2O3= + H2O, **1 mol amine bound per mol O2** (S4 Table 5, p. 8).

## 4. Heat stable salts [R]

Sources and stoichiometry (S4 Table 5, p. 8, and reaction 11, p. 4): HnX + n Am = n AmH+ + X(n-).

| Contaminant | Reaction | mol amine bound per mol |
|---|---|---|
| HCl | HCl + Am | 1 |
| O2 with H2S | 2 H2S + 2 O2 + 2 Am = 2 AmH+ + S2O3= + H2O | 1 |
| SO2 with H2S | 2 H2S + 4 SO2 + 6 Am + H2O = 6 AmH+ + 3 S2O3= | 1.5 |
| HCN with O2 and H2S | 2 HCN + O2 + H2S + 2 Am = 2 AmH+ + 2 SCN- + 2 H2O | 1 |
| HCN alone | hydrolysis to formate + NH3 | 1 |

Mass balance (S4 Eq. 12): accumulation = (incursion - removal) / inventory. Amine losses remove salts, so stopping a leak raises the salts.

Limits, ppmw in solution (S4 Table 1, p. 2):

| | Industry reference (from Dow 1990s work) | Reclaimer vendor 1 | Vendor 2 |
|---|---|---|---|
| Formate | 1,000 | 7,000 | |
| Acetate | 1,000 | 1,000 | |
| Chloride | 1,000 | 500 | |
| Oxalate | 500 | 1,000 | |
| Sulfate | 500 | | |
| Thiosulfate | 10,000 | 10,000 | |
| Thiocyanate | 10,000 | 10,000 | |
| Total anions | 1-2 wt% target, 3 wt% max; 5-10 % of alkalinity | < 1.2 wt% or < 8 % of capacity | < 0.8-1.0 wt% |

- S4 Table 8 design limit: total anions < 1 wt% or < 10 % of alkalinity. The industry reference was measured without H2S, so it is conservative where a sulfide film holds (S4 p. 11).
- S7 p. 5 (Dow): not more than 2 wt% as amine. S20: above 3 wt% the corrosivity "rapidly increases".
- S20: do not reclaim below 0.5 wt%; the last salts help the stripping.
- Effect on lean loading: the extra protonated amine drives acid gas out in the stripper, so lean loading falls; the capacity at the rich end falls too (S4 p. 4, 8-9; S6 p. 12). Caustic frees the amine but keeps the anions and raises the lean loading (S6 p. 3, 15).
- 1,000 ppmw chloride binds 0.17 wt% MEA, 0.30 wt% DEA or 0.34 wt% MDEA [C].

## 5. Vapour and mechanical losses

- Survey average 3 lb/MMscf for MEA, DEA and MDEA gas plants; below 1 lb/MMscf is reachable; entrainment 0.5 lb/MMscf from a properly designed absorber below 80 % of flood [R, S8]. That is 48, 16 and 8 kg per million Sm³ [C].
- **The metric values printed in S8 (2E-4, 7E-5, 4E-5 kg/Nm³) do not match its own lb/MMscf values**; they are about 4 times too high. 3 lb/MMscf is 5.1E-5 kg/Nm³ [C]. Use the lb/MMscf numbers. A hollow-fibre patent (US 12370492) repeats the wrong metric values.
- Vaporisation rises at low pressure and high overhead temperature; the answers are a treated-gas cooler and a water wash [R, S8]. Do not run liquid treaters above 40 wt% MDEA [R, S8].
- Search summaries only, pages not opened: MEA loses the most and DEA the least, MDEA between; DEA vapour pressure about 1/30 of MEA; MEA 1-3 lb/MMscf typical; water wash is 2-5 trays at the top of the absorber (ScienceDirect topic pages "Amine Volatility" and "Chemical Solvent Process").
- No per-amine table of vapour loss was found in a readable source.

## 6. Reclaiming and bleed [R]

- **MEA**: a side-stream thermal reclaimer at stripper pressure recovers most of the deactivated amine (S10 p. 3; S20). The best reclaimer feed is only about 1E-5 of the circulation when thermal degradation is the only impurity (S1 Table 4.18, pdf p. 163).
- **DEA**: cannot be reclaimed at atmospheric pressure, because it decomposes below its boiling point (S10 p. 3). Vacuum distillation, ion exchange, electrodialysis, or bleed and feed.
- **MDEA**: as DEA; very resistant to degradation, so salts and secondary amines, not polymers, force the clean-up (S20; S7 p. 5). Caustic neutralisation only buys time.

---

# B. Corrosion

## 7. Carbon steel rates in amine service [R]

Acceptable: below 5 mpy (0.13 mm/y) (S19); test criterion 0.1 mm/y (S12 p. 16).

**CO2 service, MEA**

| Condition | Rate | Source |
|---|---|---|
| 30 / 40 / 50 wt% MEA, 60 °C, loading 0.4 | 0.225 / 0.448 / 0.740 mm/y | S16 table (electrochemical) |
| same, loading 0 | about 0.001 mm/y | S16 |
| 30 wt% MEA, hot lean 120 °C and hot rich 110 °C, rich 0.48-0.50, 0.45-1.6 m/s | > 1.4 mm/y, coupon gone | S12 Tables 3 and 7 |
| 30 wt% MEA, stripper outlet (CASTOR pilot) | 4.5-8.5 mm/y | S12 p. 9, citing Kittel 2009 |
| 30 wt% MEA, stripper inlet / overhead / bottom (Regina pilot) | 0.53-1.08 / 0.54 / 0.03-0.05 mm/y | S12 p. 9, citing Kittel 2009 |
| 30 wt% MEA, stripper sump (Tarong pilot) | 0.8-1.6 mm/y | S12 p. 9, citing Cousins 2013 |
| 18-25 % MEA, hot rich, plants without inhibitor | 740, 350, 140, 100 mpy | S15 examples 1-5 |
| 30 % MEA, hot lean | 60 mpy | S15 example 6 |
| 16 % MEA, stripper | 12 mpy | S15 example 7 |
| MEA laboratory, 121 °C, 24 h | 36-48 mpy | S15 Tables IX, X |

**CO2 service, 50 % MDEA**

| Condition | Rate, mm/y | Source |
|---|---|---|
| 120 °C, loading 0.3: clean / with 1.58 % HSS / HSS + O2 | 0.13 / 0.32 / 0.75 | S13 Table 2 |
| 120 °C, loading 0.05: clean / with O2 / O2 + HSS | 0.14 / 0.14 / 1.84 | S13 Table 3 |
| 50 °C, 12 % CO2: clean / HSS / O2 / O2 + HSS | 0.18 / 0.38 / 0.21 / 0.37-0.44 | S14 Table 1 |

The worst case is the hot LEAN side with oxygen and salts: little CO2 is left to rebuild the carbonate film.

**H2S service**

| Condition | Rate | Source |
|---|---|---|
| 45 % MDEA + H2S (lean 0.01), 121 °C, HSS 0 / 0.14 / 1.4 / 5.0 wt%, liquid | 1.7 / 1.4 / 1.0 / 9.0 mpy | S4 Table 6 (University of Nevada) |
| same, vapour space | 10 / 37 / 9 / 44 mpy | S4 Table 6 |
| fresh steel before the sulfide film forms | > 600 mpy for hours | S5 p. 26, citing Cummings |

Refinery DEA plant, 20-25 wt% (S4 Table 7), mpy:

| HSS, ppmw | Na+, ppmw | Reboiler outlet | Hot lean | Lean out of exchanger | Hot rich |
|---|---|---|---|---|---|
| 22,000 | 3,500 | 70-100 | 70 | 35 | 5-8 |
| 7,500 | 1,000 | 14-20 | 22 | 8 | 2-3 |
| 15,000 | 800 | 30-35 | 57 | n/a | 11 |
| 8,500 | < 100 | < 10 | < 1 | < 1 | 7 |
| 18,500 | < 100 | 8-14 | 50 | 1.1 | 3-4 |
| 20,000 | 7,000 | 115-130 | 27 | 5 | 4-5 |

Case (S4 p. 13): an MEA unit with 2 wt% HSS for 6 years lost a large part of its carbon steel regenerator; 1.5 months down.

**Trends**
- Amine order MEA > DEA > MDEA; without acid gas none corrodes (S7 p. 4). S5 p. 25 attributes the order to the activity of the dissolved acid gas, not to the amine itself.
- Strength: exponent 2.3 from the S16 MEA rows [C].
- Temperature: 26.5 kJ/mol from S16 DETA at 40 and 80 °C (0.825 and 2.615 mm/y) [C]. This is another amine.
- Velocity: flat to 1.6 m/s, then 62 to 216 µm/y at 3.0 m/s (dilute) and 38 to 108 µm/y (5 m) at 40 °C (S17 pdf p. 100): exponent 1.7-2.0 [C]. This is piperazine.
- Oxalate and bicine are clearly worse than the other anions (S6 p. 9); neutralising MDEA raised 20-30 mpy to 40-50 mpy in one laboratory study (S6 p. 15).

## 8. Operating limits [R]

| | MEA | DEA | MDEA | Source |
|---|---|---|---|---|
| Strength, wt% | 15-20 | 25-35 | 20-50 | S10 Table 1 |
| Strength, normal | 15-20 | 25-30 | 40-50 | S4 p. 12 |
| Strength, max | 20 | | 50-55 | S19 |
| Strength, max (GPSA) | 25 | 40 | 65 | S11 p. 23 |
| Rich loading, carbon steel | 0.30-0.35 | 0.30-0.35 | 0.7-0.8 practical | S10 p. 3-4 |
| Rich loading, CO2 only | 0.35 (0.40 with a sulfide film) | | | S19 |
| Rich loading, Dow design | 0.35 | 0.48 | 0.49 | S11 p. 17 |
| Rich loading with stainless | 0.7-0.9 | to equilibrium, about 1 | | S10 p. 3 |
| Lean loading | 0.15 max; typical 0.12 | typical 0.01 | typical 0.005-0.01 | S19; S11 p. 23 |

- General rich limit 0.4-0.5 (S5 p. 26); 0.45 (S26).
- Regenerator overhead for MEA 225-235 °F (107-113 °C); rich feed at least 195 °F (91 °C); 95 % of the stripping done above the reboiler (S19).

| Velocity in carbon steel | Lean | Rich | Source |
|---|---|---|---|
| Common practice | 7-10 ft/s (2.1-3.0 m/s) | 3-5 ft/s (0.9-1.5 m/s) | S5 p. 26; S18 p. 6 |
| API RP 945, 3rd ed., as quoted | 6 ft/s (1.8 m/s) | 6 ft/s (1.8 m/s) | S18 p. 6 |
| Campbell, as quoted | 3 ft/s (0.9 m/s) | 3 ft/s | S18 p. 6 |
| Other | 6 m/s | 1.8 m/s | S21 |

Exchanger tube velocity: no separate value found.

## 9. Where stainless steel goes [R]

- Hot rich line and rich side of the lean/rich exchanger (304L or 316L), reboiler tubes (316L), regenerator internals (410 or 316L), clad regenerator shell, overhead condenser tubes and reflux piping (S21).
- Reason in numbers: 304L and 316L far below 0.1 mm/y where carbon steel lost more than 1.4 mm/y (S12 Table 7); stainless below 0.003-0.005 mm/y in the pilots (S12 p. 9). Uninhibited plants with 18-25 % MEA: 304 at 10-50 mpy against 140-740 for carbon steel (S15), so stainless is not immune in very hot, strong MEA.
- Acid gas flashes and corrodes locally above about 104 °C (220 °F) in rich service (S21).

## 10. Ammonium bisulfide [R]

Carbon steel, 55 °C, H2S partial pressure 340 kPa (S22 slide 16 = NACE 06576, API RP 932-B Fig. 7), read from the plotted symbols, mpy:

| NH4HS wt% | 0 m/s | 3.0 m/s | 6.1 m/s | 15 m/s | 24 m/s |
|---|---|---|---|---|---|
| 1 | < 5 | < 5 | 5-20 | 5-20 | 20-50 |
| 2 | < 5 | 5-20 | 5-20 | 20-50 | 20-50 |
| 5 | < 5 | 5-20 | 20-50 | 20-50 | 50-100 |
| 8 | 5-20 | 20-50 | 50-100 | 100-200 | 100-200 |
| 10 | 5-20 | 20-50 | 100-200 | 200-300 | 200-300 |
| 15 | 20-50 | 200-300 | 200-300 | > 300 | > 300 |

- NH3-dominated water (NH3 620 kPa, 55 °C, slide 17; stated to cover sour water strippers, slide 14): above 2 wt% the rate hardly depends on NH4HS; the 5, 10, 15 and 20 mpy lines lie at about 2.3, 7.5, 12 and 16 ft/s.
- 1 wt% at low H2S pressure (slide 18): about 3.8, 12, 21, 26 mpy at 0, 3.0, 6.1, 24 m/s. At 102 °C about 1.4 times as much where there is flow (slide 19).
- Guidelines: carbon steel acceptable below 2 wt%, marginal 2-8, unacceptable above 8 (S23 p. 13); 2 wt% and 6 m/s as the safe limits, acceptable rate 0.125 mm/y (S25; the 2 wt% / 6 m/s sentence was seen in a search summary of the same page). No NH4HS deposit above about 88 °C (190 °F) (S24); keep the line above roughly 180 °F (82 °C) (S23 p. 13).
- Cyanide destroys the sulfide film; 1-4 % NH3 with cyanide is already corrosive; a little oxygen lowers the attack; 304 did not corrode (S27).
- S24 prints "120 fps" for carbon steel below 250 °F. It is clearly a misprint; do not use it.
- Piehl's Kp limits were not found in a readable source. An OSHA bulletin (8 wt% maximum, 10-20 ft/s) appeared in search summaries; the page refused access.

## 11. Foaming [R]

- Causes: suspended solids (iron sulfide), condensed hydrocarbons and compressor oil, surface-active agents such as inhibitors, and salts or degradation products that stabilise it (S11 p. 25; S7 p. 2-4; S4 p. 8).
- Usual prevention: lean amine about 5 °C (10 °F) warmer than the feed gas, so no hydrocarbon condenses (BR&E rules-of-thumb paper, https://www.bre.com/PDF/An-Evaluation-of-General-Rules-of-Thumb-in-Amine-Sweetening-Unit-Design-and-Operation.pdf, p. 2).
- Indicator: a rising or erratic column differential pressure, then carry-over. This line is recalled, not read.

---

# To fetch

DOIs marked "seen" appeared in a Crossref search result.

1. Rooney, DuPart, Bacon, *Effect of heat stable salts on MDEA solution corrosivity*, Hydrocarbon Processing 75(3) 1996 (part 1, issue recalled) and 76(4) 1997 (part 2, seen as OSTI 465141). No DOI found. Adds mpy per anion at 82 and 121 °C.
2. DuPart, Bacon, Edwards, *Understanding corrosion in alkanolamine gas treating plants*, parts 1 and 2, Hydrocarbon Processing, April and May 1993 (OSTI 6824217, 6295319). No DOI found. Adds rate against strength for MEA, DEA, MDEA in one test.
3. Veawab, Tontiwachwuthikul, Chakma, Ind. Eng. Chem. Res. 38 (1999) 3917-3924, 10.1021/ie9901630 (seen). Adds rate against loading, temperature, strength and O2 for MEA, DEA, MDEA, AMP. **The best single purchase for law 4.**
4. Kennard, Meisen, *Mechanisms and kinetics of diethanolamine degradation*, Ind. Eng. Chem. Fundam. 24 (1985) 129-140, 10.1021/i100018a002 (seen). Adds the DEA constants for law 1. The 1983 UBC thesis is free in a normal browser: https://circle.ubc.ca/handle/2429/24309
5. Chakma, Meisen, *Methyl-diethanolamine degradation: mechanism and kinetics*, Can. J. Chem. Eng. 75 (1997) 861-871, 10.1002/cjce.5450750506 (seen). Adds MDEA without piperazine.
6. Stewart, Lanning, *Reduce amine plant solvent losses*, parts 1 and 2, Hydrocarbon Processing, May and June 1994 (OSTI 7024236, 7013074). No DOI found. Adds vapour loss per amine against temperature and pressure.
7. Horvath, Cayard, Kane, NACE 06576, 10.5006/c2006-06576 (seen). Adds the H2S-pressure and temperature corrections for law 5.
8. Gunasekaran et al., *Corrosivity of Amine-Based Absorbents for CO2 Capture*, Energy Procedia 114 (2017) 2047-2054, 10.1016/j.egypro.2017.03.1339 (seen; open access, but the site refused automated reading). Adds a like-for-like amine comparison; free in a browser.
9. Kittel et al., Energy Procedia 1 (2009) 791-797, 10.1016/j.egypro.2009.01.105 (seen; open access). The primary source of the pilot plant rates.
10. Tanthapanichakoon, Veawab, McGarvey, Ind. Eng. Chem. Res. 45 (2006) 2586-2593, 10.1021/ie050575a (seen). Adds the anion ranking in MEA.

# Recalled, not read

- Piehl's limits: Kp below 0.07 mild, above 0.5 severe; Kp = mol% H2S × mol% NH3 in the dry gas (Piehl, NACE 1975/76; API RP 932-B).
- GPSA Engineering Data Book Fig. 21-4 has further rows on reclaiming and vapour loss.
- Kohl & Nielsen, *Gas Purification*, 5th ed., ch. 3: vaporisation loss about 0.45 lb/MMscf for MEA and 0.02 for DEA near 100 °F and high pressure.
- API RP 581 Part 2 has carbon steel tables for amine service by amine, loading, temperature, velocity and HSAS, and for alkaline sour water by NH4HS and velocity.
- From search summaries only: carbon steel in 2 kmol/m³ MEA at 2.6 mpy (30 °C) and 16.2 mpy (80 °C), Veawab; NH4HS rate up 40-64 % from 3.4 to 6.4 m/s at 4.5-10 wt% (NACE 2006); MDEA first order at 120 °C 2.546E-5 1/h (AIChE 2015, paper 522a).

---

# Proposed game-depth laws

Symbols: T in K, a = loading, w = wt% amine (unloaded), v = velocity in m/s, S = heat stable salt anions in wt%. Laws 1, 4 and 6 apply per zone (reboiler, hot rich, hot lean, cold).

### Law 1. Thermal degradation, only on the CO2 part of the loading (a_CO2)

- MEA: d[MEA]/dt = -2 k1 [MEA] · a_CO2 [MEA], k1 = 1.05E16 exp(-17312/T) L/(mol day) (S1 Table 4.5)
- DEA: dn/dt = -k n · min(a_CO2, 0.5)/0.5, k = 5.5E-3 exp(-6995 (1/T - 1/393.15)) 1/h (S1 Table 2.3; saturation at 0.5 from S1 pdf p. 56). The linear scaling with loading is [J].
- MDEA: dn/dt = -k n · a_CO2, k = 4E10 exp(-12555/T) 1/h (S2 Fig. 7.11)
- Use the tube-skin temperature for the film and the bulk for the sump, or the bulk alone with a skin alarm at 163 °C and a limit at 177 °C (S9).
- **Player sees**: a hotter reboiler (higher stripper pressure) or a poorly stripped amine loses amine: MEA about 5 times faster from 120 to 135 °C, MDEA about 3 times. Working amine falls and inert degradation products rise until it is reclaimed. H2S-only service is nearly free.

### Law 2. Heat stable salt build-up

- dN/dt = N_HCl + 1.0 N_O2 (with H2S) + 1.5 N_SO2 + 1.0 N_HCN - S-removal, mol amine bound per time (S4 Table 5). Removal = reclaimer, bleed and mechanical losses at the solution concentration (S4 Eq. 12).
- Without H2S: O2 destroys 1.5 mol MEA per mol O2 (S3) and leaves about 0.14 mol formate per mol O2 (S2, measured for MDEA).
- Bound amine takes no acid gas, and it is protonated, so it lowers the lean loading.
- Example [C]: 1 million Sm³/d with 10 ppmv O2 binds 0.42 kmol/d: 50 kg/d MDEA, 44 DEA or 26 MEA, the same size as the 48 kg/d of the average plant loss.
- **Player sees**: capacity falls while the titrated total stays; alarm at 1 wt%, trip advice at 3 wt%; cure is a water wash on the feed gas, tank blanketing, reclaiming or bleed. Fixing a leak makes the salts climb faster.

### Law 3. Overhead loss

- Vapour: y = p_amine / P from the mod's own activity model and vapour pressures at the top-tray temperature. No constant is needed, and the order MEA >> MDEA > DEA must come out of it.
- Entrainment: 8 kg per million Sm³ (0.5 lb/MMscf) below 80 % of flood (S8), rising steeply above it [J: ×10 at 100 %].
- Water wash trays: ordinary absorber stages with water feed; they catch vapour and drops.
- Check: a normal plant totals 16-48 kg per million Sm³ (S8).
- **Player sees**: hot or low-pressure absorbers and MEA lose the most; a wash section or gas cooler gets it back; flooding or foam empties the inventory.

### Law 4. Carbon steel in amine

CR in mm/y = CR0 · f_v · f_S

- CO2 service (no sulfide film), MEA: CR0 = 0.225 (w/30)^2.33 (a/0.4) exp(-3190 (1/T - 1/333.15)) (S16; linear loading term [J])
- CO2 service, MDEA: CR0 = 0.14, flat in loading and temperature (S13, S14: 0.13-0.18). DEA: between the two, geometric mean [J].
- H2S service (sulfide film): CR0 = 0.04 at or below the loading limit (S4 Table 6: 1.0-1.7 mpy). Above the limit take the CO2 form as the film-free rate [J]. The gas fraction of H2S at which the film holds is not in any source (S4 p. 11 says so) [J: H2S/CO2 above 1/20].
- f_v = 1 up to 1.6 m/s, then (v/1.6)² (S17). With two-phase flow use the mixture velocity (S5 p. 26).
- f_S, H2S service: 1 up to 1.4 wt%, then 1 + 1.4 (S - 1.4), which gives 6 at 5 wt% (S4 Table 6). f_S, CO2 service: 1 + 0.95 S; with oxygen 1 + 3 S hot rich and 1 + 7.7 S hot lean (S13).
- Loading limits: MEA 0.35, DEA 0.35 (0.48 in Dow design), MDEA 0.5 design and 0.7-0.8 with H2S (S10, S11).
- Check [C]: MEA 15 % / 0.35 / 100 °C gives 4 mpy and 20 % gives 8 mpy, on the accepted 5 mpy. MEA 30 % / 0.5 / 110 °C gives 39 mpy; measured > 55 (S12) and 21-42 (Regina). The CASTOR stripper outlet and the S15 plants are 5-20 times higher and are NOT reproduced; they are read as flashing, velocity or salts.
- Stainless 304L/316L: 0.005 mm/y (S12); chloride above 1,000 ppmw without H2S warns of stress cracking (S4 Table 8, note 1).
- **Player sees**: carbon steel is fine at guideline strength, loading and velocity; pushing any of them eats the hot rich line, exchanger, stripper and reboiler outlet first. The choice is more circulation, less strength, a bigger pipe, or stainless.

### Law 5. Bisulfide in the stripper overhead

c = wt% NH4HS in the condensed water.

- NH3-dominated (normal sour water stripper overhead): CR = (0.076 + 0.0875 v) · min(1, c/1.5) mm/y, v up to 6 m/s (S22 slides 17-18; the c/1.5 ramp is [J] from the left edge of slide 17).
- H2S-dominated (340 kPa H2S): CR = 0.0140 c^1.3 (1 + 2.3 v^0.7) mm/y (fit to the 30 points of S22 slide 16: 21 in their band; the other 9 miss it by at most a factor of 1.8, the worst being 15 wt% at 3 m/s, read low) [C].
- At 102 °C multiply by 1.4 (S22 slide 19). Stainless about 0.
- No deposit above 82-88 °C (S23, S24): a colder overhead line plugs.
- **Player sees**: above 2 wt% or 6 m/s the carbon steel overhead condenser and reflux line wear out; above 8 wt% only stainless holds; an overhead below 82 °C salts up.

### Law 6. Iron and solids to foam (optional)

- Corroded iron (CR × wetted area) becomes iron sulfide solids; the filter removes them. Clean amine is 1-5 ppmw; 58 % of Pall's samples were at 20 ppmw or more (S18 p. 12-14).
- Solids, condensed hydrocarbon (gas dew point above the lean amine temperature) and salts each lower the allowable vapour load of the absorber [J].
- **Player sees**: rising differential pressure, then carry-over through law 3. It closes the loop: bad operation, corrosion, solids, foam, amine loss.

## Solid and thin

- Solid: MEA kinetics; salt stoichiometry and limits; operating limits; bisulfide map; stainless against carbon steel.
- Medium: MDEA kinetics (piperazine blend, R² 0.85, large scatter); total losses (one survey figure); salt effect on corrosion (two data sets).
- Thin: DEA kinetics at reboiler loading; the loading and temperature terms of law 4; DEA corrosion in CO2 service; the H2S fraction that keeps the film; vapour loss per amine (computed, with no table to check it).
