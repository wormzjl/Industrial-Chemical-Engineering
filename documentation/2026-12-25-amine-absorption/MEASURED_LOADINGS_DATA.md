# Measured acid gas equilibrium over MEA, DEA and MDEA: points from open sources

Read and transcribed 2026-12-25. Numbers and units are exactly as printed. No NIST-hosted source was used.

How to read the tables:

- `basis` is one of: `wt%` (acid-gas-free solution), `kmol/m3` (acid-gas-free solution; the source gives no reference temperature for the molarity), `molal` (mol amine per kg water).
- `loading_mol_per_mol` is mol acid gas per mol amine. The Rochelle group prints "mol/molalk" (per mol alkalinity); MEA has one alkalinity per molecule, so it is the same number.
- `partial_or_total` says which pressure `pressure_value` is.
- The suffix in `source_key` after `/` is the table in the source. The source list at the end gives page, URL and basis.
- 1 psia = 6.894757 kPa, for the BULLIN96 rows.
- HUTTENHUIS07 prints the temperature as 298 K; the CSV rows give it as 25.
- Rows marked in "Cautions" under each block should not carry weight in a fit.

## 1. CO2 in MEA

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total
JOU95/T18,MEA,molal,7,40,0.0888,1.47,Pa,partial
JOU95/T18,MEA,molal,7,40,0.203,8.96,Pa,partial
JOU95/T18,MEA,molal,7,40,0.365,67.7,Pa,partial
JOU95/T18,MEA,molal,7,40,0.461,604,Pa,partial
JOU95/T18,MEA,molal,7,40,0.557,8090,Pa,partial
JOU95/T18,MEA,molal,7,60,0.119,19.3,Pa,partial
JOU95/T18,MEA,molal,7,60,0.206,57.9,Pa,partial
JOU95/T18,MEA,molal,7,60,0.389,528,Pa,partial
JOU95/T18,MEA,molal,7,60,0.504,11000,Pa,partial
JOU95/T18,MEA,molal,7,80,0.118,99.2,Pa,partial
JOU95/T18,MEA,molal,7,80,0.348,2670,Pa,partial
JOU95/T18,MEA,molal,7,80,0.46,16000,Pa,partial
JOU95/T18,MEA,molal,7,80,0.576,235000,Pa,partial
JOU95/T4,MEA,molal,7,100,0.0566,0.136,kPa,partial
JOU95/T4,MEA,molal,7,100,0.188,1.43,kPa,partial
JOU95/T4,MEA,molal,7,100,0.381,19,kPa,partial
JOU95/T4,MEA,molal,7,100,0.481,109,kPa,partial
JOU95/T4,MEA,molal,7,120,0.0247,0.0984,kPa,partial
JOU95/T4,MEA,molal,7,120,0.119,2.29,kPa,partial
JOU95/T4,MEA,molal,7,120,0.349,46.8,kPa,partial
JOU95/T4,MEA,molal,7,120,0.4115,122,kPa,partial
JOU95/T4,MEA,molal,7,120,0.536,822,kPa,partial
DUGAS09/T4.4,MEA,molal,7,40,0.252,15.7,Pa,partial
DUGAS09/T4.4,MEA,molal,7,40,0.351,77,Pa,partial
DUGAS09/T4.4,MEA,molal,7,40,0.432,465,Pa,partial
DUGAS09/T4.4,MEA,molal,7,40,0.496,4216,Pa,partial
DUGAS09/T4.4,MEA,molal,7,60,0.252,109,Pa,partial
DUGAS09/T4.4,MEA,molal,7,60,0.351,660,Pa,partial
DUGAS09/T4.4,MEA,molal,7,60,0.432,3434,Pa,partial
DUGAS09/T4.4,MEA,molal,7,80,0.271,1053,Pa,partial
DUGAS09/T4.4,MEA,molal,7,80,0.366,4443,Pa,partial
DUGAS09/T4.4,MEA,molal,7,100,0.271,5297,Pa,partial
DUGAS09/T4.4,MEA,molal,7,100,0.366,19008,Pa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,40,0.354,0.0934,kPa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,40,0.419,0.298,kPa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,40,0.500,2.48,kPa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,80,0.267,1.01,kPa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,80,0.405,7.04,kPa,partial
AUSTGEN89/T5.2,MEA,kmol/m3,2.5,80,0.591,155.6,kPa,partial
XU11/T2-1,MEA,molal,6.82,100,0.388,34,kPa,partial
XU11/T2-1,MEA,molal,6.86,120.4,0.314,50,kPa,partial
XU11/T2-1,MEA,molal,6.87,120,0.492,387,kPa,partial
```

Cautions:

- JOU95 is re-tabulated in the Rochelle report. Its Table 4 has two rows that break the trend and are left out above: 100 °C loading 0.589 at 376 kPa (the next row up is 0.571 at 509 kPa; the row sits where a loading near 0.53 to 0.54 belongs) and 150 °C loading 0.484 at 570 kPa (0.388 is given at 560 kPa). Table 18 repeats the first one. Probable copying errors in the report.
- XU11 partial pressures are not measured directly: total pressure was measured, water and MEA pressures were subtracted by Raoult's law. Repeat points differ by up to a factor 1.7 (120 °C: loading 0.387 at 62 kPa, 0.385 at 108 kPa; both left out).
- AUSTGEN89 loadings are sample S1; the duplicate sample S2 agrees within 0.004.
- Spread between laboratories at the same state: 40 °C, loading about 0.35 to 0.365: Dugas 77 Pa at 0.351, Jou 67.7 Pa at 0.365. 60 °C: Dugas 660 Pa at 0.351, Jou 528 Pa at 0.389. Interpolated in ln(p) to the same loading, Jou reads lower than Dugas by a factor of about 1.5 at 40 °C and 2.7 at 60 °C.

## 2. H2S in MEA

No open source with SINGLE-GAS H2S over MEA was readable. The rows below are the mixed-gas measurements of Muhlbauer and Monaghan (1957) in 2.5 kmol/m3 MEA; both gases were present, and both values are needed to use the row. They are H2S-dominated where possible.

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total
```

(no single-gas rows)

Mixed gas, H2S + CO2 in MEA (both pressures are partial pressures):

```csv
source_key,amine,basis,concentration,T_C,loading_H2S,loading_CO2,p_H2S,p_CO2,pressure_unit,partial_or_total
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.820,0.108,94.79,2.72,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.742,0.104,59.06,2.13,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.684,0.112,18.67,0.37,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.556,0.181,21.73,1.24,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.488,0.172,6.96,0.15,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.384,0.165,2.32,0.04,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.284,0.172,1.04,0.05,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,40,0.114,0.174,0.16,0.01,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.549,0.076,126.26,10.27,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.489,0.083,84.26,7.61,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.453,0.082,71.99,7.01,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.412,0.081,53.73,5.65,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.381,0.073,42.13,3.81,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.299,0.075,29.86,3.27,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.224,0.084,15.73,2.41,kPa,partial
MUHLBAUER57/T6.7,MEA,kmol/m3,2.5,100,0.093,0.251,10.04,12.09,kPa,partial
```

Cautions: CO2 pressures at or below 0.05 kPa carry one significant digit. The 40 °C rows at H2S loading 0.684 (18.67 kPa) and 0.556 (21.73 kPa) differ in CO2 loading, so the order of the H2S pressures is not an error by itself.

## 3. CO2 in DEA

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total
BULLIN96/T1,DEA,wt%,20.2,49.8,0.00663,0.00005,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.00856,0.00008,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.00903,0.00008,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.00985,0.00009,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.01113,0.00013,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.01424,0.00021,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.02249,0.00053,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.02762,0.00082,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.03679,0.0015,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.05035,0.0027,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.07418,0.0063,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.1098,0.0137,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.1482,0.0295,psia,partial
BULLIN96/T1,DEA,wt%,20.2,49.8,0.2331,0.0800,psia,partial
MSHEWA95/T5.5,DEA,wt%,25,80,0.294,0.47,bar,partial
MSHEWA95/T5.5,DEA,wt%,25,80,0.395,0.32,bar,partial
MSHEWA95/T5.5,DEA,wt%,25,120,0.149,1.27,bar,partial
MSHEWA95/T5.5,DEA,wt%,25,120,0.215,0.87,bar,partial
MSHEWA95/T5.5,DEA,wt%,25,120,0.219,0.87,bar,partial
```

Cautions:

- MSHEWA95 DEA rows are not usable as a check: the pressure FALLS as the loading rises at both temperatures, which equilibrium does not allow. They are also not direct measurements (see the source list). They are listed only because they are the only open DEA rows above 50 °C.
- So the sound single-gas CO2-DEA data are at one temperature (49.8 °C) and loadings up to 0.23. For higher loadings use the CO2-dominated rows of LEE74 in section 7 (50 °C).

## 4. H2S in DEA

All rows contain a small residual CO2 loading, given in the last columns. It is comparable to the H2S loading in the first rows, so put both gases in the model there.

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total,residual_CO2_loading,p_CO2_psia
BULLIN96/T4,DEA,wt%,20.2,49.8,0.00472,0.0004,psia,partial,0.002500,0.00005
BULLIN96/T4,DEA,wt%,20.2,49.8,0.00844,0.0008,psia,partial,0.002500,0.00005
BULLIN96/T4,DEA,wt%,20.2,49.8,0.01703,0.0027,psia,partial,0.002495,0.00008
BULLIN96/T4,DEA,wt%,20.2,49.8,0.03089,0.0085,psia,partial,0.002492,0.00011
BULLIN96/T4,DEA,wt%,20.2,49.8,0.04953,0.0235,psia,partial,0.002482,0.00018
BULLIN96/T4,DEA,wt%,20.2,49.8,0.07458,0.0519,psia,partial,0.002471,0.00027
BULLIN96/T4,DEA,wt%,20.2,49.8,0.1053,0.0989,psia,partial,0.002448,0.00044
BULLIN96/T4,DEA,wt%,20.2,49.8,0.1383,0.167,psia,partial,0.002431,0.00056
BULLIN96/T4,DEA,wt%,20.2,49.8,0.1802,0.279,psia,partial,0.002404,0.00075
BULLIN96/T4,DEA,wt%,20.2,49.8,0.2404,0.512,psia,partial,0.002356,0.0011
BULLIN96/T5,DEA,wt%,20.2,40.0,0.2588,0.403,psia,partial,0.002431,0.00055
BULLIN96/T5,DEA,wt%,20.2,40.0,0.2996,0.525,psia,partial,0.002404,0.00075
BULLIN96/T5,DEA,wt%,20.2,40.0,0.3556,0.785,psia,partial,0.002360,0.0011
BULLIN96/T5,DEA,wt%,20.2,40.0,0.4081,1.123,psia,partial,0.002307,0.0014
```

Cautions: the detection limit for H2S is about 0.0005 psia (precision 0.0005 to 0.001 psia), so the 0.0004 and 0.0008 psia rows are at the limit. Nothing above 50 °C was found in an open source. For loadings 0.4 to 1.0 use the H2S-dominated rows of LEE74 in section 7 (50 °C).

## 5. CO2 in MDEA

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.00142,0.00004,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.00318,0.00017,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.00588,0.00056,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.01190,0.00225,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.02634,0.0097,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.06089,0.0429,psia,partial
BULLIN96/T10,MDEA,wt%,23.0,40.0,0.1023,0.0963,psia,partial
BULLIN96/T16,MDEA,wt%,50.0,40.0,0.00137,0.00029,psia,partial
BULLIN96/T16,MDEA,wt%,50.0,40.0,0.00247,0.00092,psia,partial
BULLIN96/T16,MDEA,wt%,50.0,40.0,0.00441,0.00278,psia,partial
BULLIN96/T16,MDEA,wt%,50.0,40.0,0.01015,0.01271,psia,partial
BULLIN96/T16,MDEA,wt%,50.0,40.0,0.02951,0.0807,psia,partial
BULLIN96/T17,MDEA,wt%,50.0,40.0,0.03705,0.1453,psia,partial
BULLIN96/T19,MDEA,wt%,23.0,50.0,0.00186,0.00011,psia,partial
BULLIN96/T19,MDEA,wt%,23.0,50.0,0.00379,0.00039,psia,partial
BULLIN96/T19,MDEA,wt%,23.0,50.0,0.01101,0.00338,psia,partial
BULLIN96/T19,MDEA,wt%,23.0,50.0,0.02993,0.0225,psia,partial
BULLIN96/T19,MDEA,wt%,23.0,50.0,0.07181,0.1163,psia,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.00603,0.0056,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.0215,0.0452,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.0740,0.419,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.113,0.887,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.362,6.95,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,2.0,40,0.842,92.8,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,4.28,40,0.00314,0.0102,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,4.28,40,0.0140,0.118,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,4.28,40,0.0367,0.585,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,4.28,40,0.105,3.04,kPa,partial
AUSTGEN89/T5.3,MDEA,kmol/m3,4.28,40,0.671,93.6,kPa,partial
HUTTENHUIS07/T1,MDEA,wt%,35,25,0.048,0.170,kPa,partial
HUTTENHUIS07/T1,MDEA,wt%,35,25,0.143,1.001,kPa,partial
HUTTENHUIS07/T1,MDEA,wt%,35,25,0.270,3.037,kPa,partial
HUTTENHUIS07/T2,MDEA,wt%,50,25,0.047,0.441,kPa,partial
HUTTENHUIS07/T2,MDEA,wt%,50,25,0.424,37.07,kPa,partial
SADEGH13/T7-10,MDEA,wt%,49.96,60.00,0.31,110.00,kPa,total
SADEGH13/T7-11,MDEA,wt%,49.96,70.00,0.20,110.00,kPa,total
SADEGH13/T7-12,MDEA,wt%,49.96,80.00,0.11,110.00,kPa,total
MSHEWA95/T5.5,MDEA,wt%,50,80,0.243,1.78,bar,partial
MSHEWA95/T5.5,MDEA,wt%,50,80,0.288,2.36,bar,partial
MSHEWA95/T5.5,MDEA,wt%,50,120,0.016,0.18,bar,partial
MSHEWA95/T5.5,MDEA,wt%,50,120,0.021,0.204,bar,partial
MSHEWA95/T5.5,MDEA,wt%,50,120,0.035,0.77,bar,partial
MSHEWA95/T5.5,MDEA,wt%,50,120,0.08,1.14,bar,partial
```

Cautions:

- BULLIN96: CO2 pressure precision is 0.00001 to 0.00003 psia, so rows below about 0.0001 psia carry 10 to 75 % error. Rows at 0.00001 to 0.00002 psia were left out.
- HUTTENHUIS07 rows are at 6.9 bar total with methane make-up gas. At 34.5 and 69 bar the acid gas pressure is higher at the same loading (the source tables have those rows). Its 50 wt%, 298 K series scatters: 0.111 at 2.379 kPa but 0.139 at 2.143 kPa; 0.238 at 7.206 kPa but 0.265 at 5.492 kPa; at 34.5 bar 0.936 at 986.80 kPa but 1.105 at 351.37 kPa.
- SADEGH13 rows: 110 kPa is the TOTAL pressure (CO2 + water vapour). The author states a systematic error at 80 °C that pulls all measured loadings down, and the volumetric and titration results at 70 and 80 °C differ. Weak data.
- MSHEWA95 rows come from a wetted-wall column rate experiment, with the pressure computed through a fitted factor whose stated error is 12 to 52 % on these rows. Order of magnitude only. They are the only open CO2-MDEA single-gas partial pressures above 50 °C that were found.
- For 100 °C with CO2 use also JOU86 in section 7.

## 6. H2S in MDEA

The BULLIN96 rows contain a residual CO2 loading (last column). HUTTENHUIS07 and SADEGH13 have no CO2, but methane as make-up gas.

```csv
source_key,amine,basis,concentration,T_C,loading_mol_per_mol,pressure_value,pressure_unit,partial_or_total,residual_CO2_loading
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.00719,0.00055,psia,partial,0.000782
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.01285,0.0022,psia,partial,0.000785
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.02952,0.0113,psia,partial,0.000814
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.04950,0.0290,psia,partial,0.000825
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.09533,0.0915,psia,partial,0.000841
BULLIN96/T8,MDEA,wt%,23.0,40.0,0.2095,0.379,psia,partial,0.000844
BULLIN96/T9,MDEA,wt%,23.0,40.0,0.3052,0.764,psia,partial,0.000727
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.00219,0.0004,psia,partial,0.000077
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.00627,0.0030,psia,partial,0.000082
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.01281,0.0107,psia,partial,0.000120
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.02337,0.0312,psia,partial,0.000132
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.04205,0.0822,psia,partial,0.000146
BULLIN96/T13,MDEA,wt%,50.0,40.0,0.09336,0.325,psia,partial,0.000158
BULLIN96/T18,MDEA,wt%,23.0,50.0,0.01030,0.0032,psia,partial,0.00360
BULLIN96/T18,MDEA,wt%,23.0,50.0,0.02197,0.0125,psia,partial,0.00360
BULLIN96/T18,MDEA,wt%,23.0,50.0,0.05444,0.0598,psia,partial,0.00358
BULLIN96/T18,MDEA,wt%,23.0,50.0,0.1392,0.310,psia,partial,0.00342
HUTTENHUIS07/T3,MDEA,wt%,35,25,0.042,0.156,kPa,partial,0
HUTTENHUIS07/T3,MDEA,wt%,35,25,0.165,1.495,kPa,partial,0
HUTTENHUIS07/T4,MDEA,wt%,50,25,0.028,0.153,kPa,partial,0
HUTTENHUIS07/T4,MDEA,wt%,50,25,0.062,0.609,kPa,partial,0
HUTTENHUIS07/T4,MDEA,wt%,50,25,0.105,1.484,kPa,partial,0
SADEGH13/T9-3,MDEA,wt%,50,49.8,0.44,52.67,kPa,partial,0
SADEGH13/T9-3,MDEA,wt%,50,49.8,0.60,95.36,kPa,partial,0
SADEGH13/T9-3,MDEA,wt%,50,49.8,0.79,210.73,kPa,partial,0
SADEGH13/T9-3,MDEA,wt%,50,49.8,0.92,386.37,kPa,partial,0
SADEGH13/T9-2,MDEA,wt%,50,69.9,0.27,65.76,kPa,partial,0
SADEGH13/T9-2,MDEA,wt%,50,69.9,0.51,175.86,kPa,partial,0
SADEGH13/T9-2,MDEA,wt%,50,69.9,0.70,365.02,kPa,partial,0
SADEGH13/T9-2,MDEA,wt%,50,69.9,0.92,890.68,kPa,partial,0
```

Cautions:

- HUTTENHUIS07 rows are at 6.9 bar total. SADEGH13/T9-3 is at about 15 bar total, SADEGH13/T9-2 at about 70 bar total, both with methane. Sadegh states that 55 bar more total pressure raises the H2S partial pressure by 28 % at the same loading, so a low-pressure model should read BELOW the 69.9 °C rows by roughly that amount.
- No open single-gas H2S-MDEA rows at 100 or 120 °C were found. Nearest: the JOU86 rows in section 7 at 100 °C with CO2 loading 0.004 to 0.008.

## 7a. Mixed gas, H2S + CO2 (both pressures are partial pressures)

```csv
source_key,amine,basis,concentration,T_C,loading_H2S,loading_CO2,p_H2S,p_CO2,pressure_unit,partial_or_total
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.360,0.007,10.40,0.23,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.699,0.002,48.90,0.14,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.873,0.005,97.10,0.66,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.077,0.523,3.70,23.90,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.346,0.226,16.68,13.17,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.209,0.164,5.47,5.44,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,40,0.003,0.594,0.14,28.70,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.147,0.008,20.30,3.84,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.268,0.006,60.20,6.00,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.386,0.004,126.00,7.13,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.075,0.098,12.40,72.80,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.060,0.191,14.00,225.00,kPa,partial
JOU86/T6.9,MDEA,kmol/m3,3.04,100,0.210,0.244,118.00,529.00,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.989,0.048,629.49,33.58,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.831,0.053,289.23,18.13,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.564,0.040,38.20,1.48,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.370,0.067,10.07,0.90,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.117,0.077,0.88,0.22,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.092,0.400,4.14,9.38,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.092,0.490,7.38,27.10,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.029,0.662,6.41,109.63,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.012,0.865,14.41,704.64,kPa,partial
LEE74/T6.8,DEA,kmol/m3,2.0,50,0.041,1.221,129.62,5764.71,kPa,partial
BULLIN96/T3,DEA,wt%,20.3,49.6,0.05071,0.1156,0.0858,0.0492,psia,partial
BULLIN96/T12,MDEA,wt%,23.0,40.0,0.2082,0.0906,0.385,0.1838,psia,partial
BULLIN96/T15,MDEA,wt%,50.0,40.0,0.07950,0.04870,0.274,0.2423,psia,partial
```

Cautions:

- The source table of JOU86 prints some CO2 loadings as 0.000 or 0.001 and some CO2 pressures as 0.01 to 0.04 kPa; those rows were left out. Its 40 °C series at near-zero CO2 scatters: H2S loading 0.215 at 4.30 kPa against 0.194 at 1.96 kPa; loading 0.448 at 8.38 kPa against 0.360 at 10.40 kPa. Austgen's fitted model is 22 to 47 % below the measured CO2 pressure on the six 100 °C rows above.

## 7b. Heats of absorption of CO2 (measured by calorimetry, kJ per mol CO2, negative = heat released)

Isothermal flow calorimetry at 100 psig, KABADI07 Tables 4.1 and 4.2 (p. 33-34). `dH_sat` is the integral heat at the saturation loading `alpha_sat`; `dH_inf` is the heat at infinite dilution of CO2 (the plateau at low loading).

```csv
source_key,amine,wt%,T_C,alpha_sat,dH_sat,dH_inf
KABADI07/T4.2,MEA,30,15,0.89,-60.6,-78.2
KABADI07/T4.2,MEA,30,40,0.85,-60.2,-82.0
KABADI07/T4.2,MEA,30,75,0.71,-69.1,-84.8
KABADI07/T4.1,MDEA,30,15,1.23,-40.0,-48.0
KABADI07/T4.1,MDEA,30,40,1.12,-44.0,-50.7
KABADI07/T4.1,MDEA,30,75,0.82,-52.8,-54.8
KABADI07/T4.1,MDEA,50,15,1.08,-45.0,-51.0
KABADI07/T4.1,MDEA,50,40,1.00,-47.7,-53.7
KABADI07/T4.1,MDEA,50,75,0.65,-53.8,-54.8
```

Literature values at infinite dilution, as re-tabulated in KABADI07 Tables 4.9 and 4.10 (p. 49-50):

```csv
original,amine,wt%,T_K,dH_inf
Mathonat et al. [47],MEA,30,313.15,-81
Mathonat et al. [47],MEA,30,353.15,-90
Mathonat et al. [47],MEA,30,393.15,-102
Carson et al. [7],MEA,30,298.15,-82
Mathonat et al. [46],MDEA,30,313.15,-49
Mathonat et al. [46],MDEA,30,353.15,-55
Mathonat et al. [46],MDEA,30,393.15,-58
Merkley et al. [48],MDEA,40,288.7,-49
Merkley et al. [48],MDEA,40,333.2,-56
Merkley et al. [48],MDEA,40,388.7,-61
Merkley et al. [48],MDEA,40,422.07,-65
Carson et al. [7],MDEA,30,298.15,-48.7
```

Caution: the 30 wt% MDEA value at 15 °C is -48.0 in Table 4.1 and -47.9 in Table 4.9 of the same report.

## Sources

| Key | Citation | Read at | Page, table | Concentration basis as stated | Pressure |
|---|---|---|---|---|---|
| BULLIN96 | J. A. Bullin, W. J. Rogers, "Collection of VLE Data for Acid Gas - Alkanolamine Systems Using Fourier Transform Infrared Spectroscopy", Final Report DOE/CE/40938-6, Texas A&M University, November 1996 | https://www.osti.gov/servlets/purl/442173 (scan) | p. 38-44, Tables 1-20; uncertainties p. 6 | wt% amine in the aqueous solution; loading as "mole ratio" gas/amine | partial, psia, measured by FTIR; cell at 14-16 psia with nitrogen. Loading error 2-5 % except at the lowest loadings |
| AUSTGEN89 | D. M. Austgen, "A Model of Vapor-Liquid Equilibria for Acid Gas-Alkanolamine-Water Systems", Ph.D. dissertation, University of Texas at Austin, 1989 (own measurements) | https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/02/Austgen_Dissertation_1989.pdf (scan) | p. 157, Tables 5.2 and 5.3 | kmol/m3, "amine concentration is CO2 free"; temperature of the molarity not in the table | partial, kPa |
| MUHLBAUER57 | Muhlbauer and Monaghan (1957), as cited in AUSTGEN89 | same file as AUSTGEN89 | p. 255-256, Table 6.7 | 2.5 kmol/m3 (acid gas free) MEA | partial, kPa |
| LEE74 | Lee et al. (1974a), as cited in AUSTGEN89 | same file | p. 257-258, Table 6.8 | 2.0 kmol/m3 (acid gas free) DEA, 50 °C | partial, kPa |
| JOU86 | Jou et al. (1986), as cited in AUSTGEN89 | same file | p. 259-261, Table 6.9 | 3.04 kmol/m3 (acid gas free) MDEA | partial, kPa |
| JOU95 | F.-Y. Jou, A. E. Mather, F. D. Otto, "The Solubility of CO2 in a 30 Mass Percent Monoethanolamine Solution", Can. J. Chem. Eng. 73(1), 140-147, 1995 | re-tabulated by Q. Xu in "CO2 Capture by Aqueous Absorption, Summary of 2nd Quarterly Progress Reports 2009", G. T. Rochelle, UT Austin: https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/06/Rochelle-2009-CO2-Capture-by-Aqueous-Absorption-Summary-of-2nd-Quarterly-Progress-Reports-2009.pdf | stamped p. 175 Table 4 (kPa), p. 185 Table 18 (Pa) | the report prints 7 m; the original title says 30 mass % | partial |
| DUGAS09 | R. Dugas, section 4.4 in the same 2009 progress report (the data of the 2009 dissertation) | same file as JOU95 | stamped p. 128 Table 4.4 (repeated p. 185 Table 19) | m = mol MEA per kg water | partial, Pa, from a wetted wall column at zero flux |
| XU11 | Q. Xu, "Thermodynamics of CO2 Loaded Aqueous Amines", Ph.D. dissertation, University of Texas at Austin, 2011 | https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/02/Xu-2011-Thermodynamics-of-CO2-Loaded-Aqueous-Amines.pdf | p. 28-29, Table 2-1 | m = gmol/kg water | CO2 pressure derived from measured total pressure; the table prints both |
| HUTTENHUIS07 | P. J. G. Huttenhuis, N. J. Agrawal, J. A. Hogendoorn, G. F. Versteeg, "Gas solubility of H2S and CO2 in aqueous solutions of N-methyldiethanolamine", J. Petroleum Science and Engineering 55, 122-134, 2007 | https://pure.rug.nl/ws/files/14491655/2007J.-Pet.-Sci.-Eng.Huttenhuis-P.pdf | p. 124 Tables 1 and 2, p. 125 Tables 3 and 4 | wt% MDEA in the aqueous solution | partial, kPa; total pressure 6.9, 34.5 or 69 bar with methane |
| SADEGH13 | N. Sadegh, "Acid Gas Removal from Natural Gas with Alkanolamines: A Modeling and Experimental Study", Ph.D. thesis, Technical University of Denmark, 2013 | https://www.cere.dtu.dk/-/media/centre/cere/publications/phd-thesis/2013/negar_sadegh_2013.pdf | p. 184-186 Tables 7-10 to 7-12; p. 225-226 Tables 9-2 and 9-3 | mass % MDEA in the unloaded solution | Tables 7-x: TOTAL 110 kPa. Tables 9-x: H2S partial, kPa, with total 15 or 70 bar (methane) |
| MSHEWA95 | M. Mshewa, "Carbon Dioxide Desorption/Absorption with Aqueous Mixtures of Methyldiethanolamine and Diethanolamine at 40 to 120 °C", Ph.D. dissertation, University of Texas at Austin, 1995 | https://sites.utexas.edu/rochelle/wp-content/uploads/sites/3310/2015/02/Mshewa-1995-Carbon-Dioxide-DesporptionAbsorption-with-Aqueous-Mixtures-of-Methyldiethanolamine-and-Diethanolamine-at-40-to-120-C.pdf (scan) | p. 76, Table 5.5; method p. 75-76 | "initial unloaded solution" wt% | partial, bar; computed from the rate data through equation 5.2 with a regressed factor, not read directly |
| KABADI07 | V. N. Kabadi, "Heat of Dissolution Measurements for CO2 in Mixed Alkanolamine Solvents", Final Technical Report, DOE award DE-FG26-03NT41912, North Carolina A&T State University, October 2007 | https://www.osti.gov/servlets/purl/1006282 | p. 33-34 Tables 4.1 and 4.2; p. 49-50 Tables 4.9 and 4.10 | wt% amine | 100 psig total |

## Looked for and not usable

- Refused automated reading (dropped, not worked around): shareok.org (1988 Oklahoma State thesis, H2S and CO2 in protonated DEA), repository.mines.edu (thesis "Predictions of the solubility of acid gases in ...", its Chapter 2 tabulates H2S-MEA and H2S-DEA data), HAL (Skylogianni 2020, Sidi-Boumedine related records), OGST/IFP (DEA at 339 K, Barreau 2006 and 2008), UBC cIRcle (Kennard 1983: CO2-DEA at 100 to 200 °C; Chakma 1987: CO2-MDEA), core.ac.uk, repositories.lib.utexas.edu, Polimi, Uva.
- IUPAC Solubility Data Series vol. 32 (H2S in alkanolamines) is served at iupac.github.io as well as by NIST. It is the compilation NIST hosts, so it was not opened or used. Owner's decision whether the IUPAC copy counts.
- Read, but no usable table: AspenTech white paper AT-05415 (lists the data sources only), Patil 2006 (figures only). Judged from the list of tables only: Posey 1996, Glasscock 1990, Bishnoi 2000, DTU thesis of Faramarzi (model comparison tables).
