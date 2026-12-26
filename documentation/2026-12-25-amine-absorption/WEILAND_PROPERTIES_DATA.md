# Weiland 1997 and 1998: density, viscosity and heat capacity of CO2-loaded MEA, DEA, MDEA

Numbers are as printed. Text marked **[inference]** or **[external]** is not from the papers.

- **1998**: Weiland, Dingman, Cronin, Browning, J. Chem. Eng. Data 1998, 43, 378-382.
- **1997**: Weiland, Dingman, Cronin, J. Chem. Eng. Data 1997, 42, 1004-1006.

Both PDFs have a clean text layer that agrees with the page images. No digit is unreadable. Three printed values look like misprints (section 5).

## 1. Basis definitions

- **Loading**: 1998 p. 381, under eq 5: "alpha is the CO2 loading (mol of CO2/mol of amine)". Tables of both papers: "loading (mol/mol)". 1998 p. 378: "moles of CO2 per mole of amine".
- **Mass %**: neither paper has a sentence "mass % is on a CO2-free basis". What they state is the preparation:
  - 1998 p. 378: a batch of known amine concentration was made; part was saturated with CO2; unloaded and loaded parts were mixed, giving samples "having a fixed amine-to-water ratio but with varying loading".
  - 1997 p. 1004: the same method, all samples "having the same amine to water ratio"; the original CO2-free solutions were made by weighing.
  - 1998 p. 381, eq 5: Omega "is the mass percent amine", with no basis given.
- **[inference]** The mass % in all tables is therefore CO2-free: amine/(amine + water). The density correlation confirms it. At 40 mass % MEA, loading 0.50, the calculated minus measured density is +0.011 on the CO2-free basis and +0.038 on a total-solution basis; at 40 mass % DEA, +0.004 against +0.017; at 50 mass % MDEA, +0.0002 against +0.0053.

## 2. Density correlation (1998, pp. 379-380, eqs 1-4, Table 6)

```
rho = (xAm*MAm + xH2O*MH2O + xCO2*MCO2) / V                                 (1)
V   = xAm*VAm + xH2O*VH2O + xCO2*VCO2 + xAm*xH2O*V* + xAm*xCO2*V**          (2)
VAm = MAm / (a*T^2 + b*T + c)                                               (3)
V** = d + e*xAm                                                             (4)
```

rho in g mL^-1; V in mL mol^-1; T in kelvin; x = mole fractions of amine, water and CO2 (CO2 counted as total CO2 beside unreacted amine and water).

Table 6, "Parameters for Density Correlations" (p. 380). `(-7)` means x10^-7 **[inference, confirmed by the checks]**.

| | MEA | DEA | MDEA |
|---|---|---|---|
| a | -5.351 62(-7) | -6.912 9(-7) | -4.860 99(-7) |
| b | -4.514 17(-4) | -2.066 3(-4) | -4.249 35(-4) |
| c | 1.194 51 | 1.217 08 | 1.205 28 |
| d | 0 | 0 | 12.983 |
| e | 0 | 0 | 397.72 |
| M | 61.09 | 105.14 | 119.17 |
| VCO2 | 0.047 47 | 0.044 31 | -2.855 8 |
| V* | -1.821 8 | -2.965 7 | -6.65 |
| std. dev. | 0.002 21 | 0.006 28 | 0.007 4 |

- Table 6 prints no units. **[inference]** Volumes are mL mol^-1; the std. dev. is g mL^-1.
- The paper gives **no value or source for VH2O(T)**, nor for MH2O and MCO2. The user must supply them.
- Range (p. 380): loading up to 0.6 mol/mol for MEA and DEA, up to 0.8 for MDEA; "to a maximum temperature of 398 K". No amine mass % limit and no lower temperature are stated for density.
- Data accuracy (p. 378): hydrometers at 25 °C; unloaded densities "within ±0.1% of reported values".
- Blends: eq 2 with a term per amine and no amine-amine interaction. DEA + MDEA is overpredicted by up to nearly 0.7%.

## 3. Viscosity correlation (1998, p. 381, eq 5, Table 7)

```
eta/etaH2O = exp{ [(a*W + b)*T + (c*W + d)] * [alpha*(e*W + f*T + g) + 1] * W / T^2 }     (5)
```

eta, etaH2O in mPa·s; W (printed Omega) = mass percent amine (30, not 0.30); T in K; alpha = mol CO2/mol amine.

Table 7, "Parameters for Solvent Viscosity":

| | MEA | DEA | MDEA |
|---|---|---|---|
| a | 0 | -0.0724 | -0.1944 |
| b | 0 | -3.4363 | +0.4315 |
| c | 21.186 | 54.319 | 80.684 |
| d | 2373. | 3628. | 2889.1 |
| e | +0.01015 | -0.0015 | +0.0106 |
| f | 0.0093 | 0 | 0 |
| g | -2.2589 | +0.2104 | -0.2141 |
| std. dev. | 0.0732 | 0.1355 | 0.4728 |

- The std. dev. has no printed unit. **[inference]** It is mPa·s.
- The paper gives **no value or source for etaH2O(T)**.
- Range (p. 381): up to 60 mass % MDEA, 77.2 mass % DEA, 40 mass % MEA; loading up to 0.5 for MDEA and DEA, 0.6 for MEA; maximum temperature 398 K.
- Measurement precision (p. 378): repeat kinematic viscosity ±0.2%; eta = kinematic viscosity x measured density.
- Blend rule, eq 6: `eta_mix = w1/(w1+w2)*eta1 + w2/(w1+w2)*eta2`, each single-amine viscosity taken at concentration w1 + w2 and the same loading. Within about 10% at worst.

## 4. Measured density and viscosity, 25 °C (1998, p. 379, Tables 1-3)

rho in g·mL^-1, eta in mPa·s. "-" = no value printed. All single-amine rows are here. Blend Tables 4 and 5 (66 rows) are skipped.

### Table 1, MDEA

| loading | 30%: rho | eta | 40%: rho | eta | 50%: rho | eta |
|---|---|---|---|---|---|---|
| 0.00 | 1.027 | 3.27 | 1.035 | 5.40 | 1.044 | 9.66 |
| 0.05 | 1.031 | 3.27 | 1.043 | 5.49 | 1.049 | 9.81 |
| 0.10 | 1.037 | 3.31 | 1.050 | 5.61 | 1.059 | 10.19 |
| 0.15 | 1.043 | 3.32 | 1.054 | 5.72 | 1.066 | 10.33 |
| 0.20 | 1.049 | 3.34 | 1.062 | 5.73 | 1.076 | 10.70 |
| 0.25 | 1.052 | 3.36 | 1.070 | 5.94 | 1.084 | 11.13 |
| 0.30 | 1.058 | 3.36 | 1.077 | 6.00 | 1.092 | 11.36 |
| 0.35 | 1.062 | 3.36 | 1.083 | 6.13 | 1.100 | 11.97 |
| 0.40 | 1.067 | 3.38 | 1.091 | 6.30 | 1.108 | 12.38 |
| 0.45 | 1.072 | 3.38 | 1.098 | 6.37 | 1.116 | 12.74 |
| 0.50 | 1.078 | 3.40 | 1.105 | 6.48 | 1.124 | 12.88 |

60 mass % MDEA:

| loading | rho | eta |
|---|---|---|
| 0.00 | 1.053 | 17.44 |
| 0.06 | 1.061 | 17.75 |
| 0.13 | 1.071 | 19.22 |
| 0.19 | 1.080 | 20.73 |
| 0.25 | 1.088 | 21.97 |
| 0.32 | 1.100 | 23.95 |
| 0.38 | 1.112 | 25.36 |
| 0.44 | 1.119 | 27.00 |
| 0.51 | 1.128 | - |
| 0.57 | 1.136 | - |
| 0.64 | 1.148 | - |

### Table 2, DEA

| loading | 10%: rho | eta | 20%: rho | eta | 30%: rho | eta | 40%: rho | eta |
|---|---|---|---|---|---|---|---|---|
| 0.00 | 1.009 | 1.80 | 1.021 | 1.97 | 1.035 | 3.10 | 1.045 | 5.29 |
| 0.05 | 1.012 | - | 1.025 | 1.97 | 1.039 | - | 1.053 | - |
| 0.10 | 1.014 | 1.83 | 1.030 | - | 1.047 | 3.21 | 1.062 | 5.53 |
| 0.15 | 1.017 | - | 1.035 | 2.00 | 1.050 | - | 1.069 | - |
| 0.20 | 1.019 | 1.83 | 1.039 | - | 1.059 | 3.32 | 1.078 | 5.88 |
| 0.25 | 1.021 | - | 1.043 | 2.04 | 1.064 | - | 1.086 | - |
| 0.30 | 1.023 | 1.84 | 1.049 | - | 1.071 | 3.48 | 1.094 | 6.16 |
| 0.35 | 1.025 | - | 1.052 | 2.09 | 1.076 | - | 1.102 | - |
| 0.40 | 1.027 | 1.85 | 1.057 | - | 1.083 | 3.55 | 1.111 | 6.51 |
| 0.45 | 1.030 | - | 1.062 | 2.16 | 1.090 | - | 1.119 | - |
| 0.50 | 1.032 | 1.86 | 1.167 (suspect) | - | 1.094 | 3.66 | 1.127 | 6.90 |

### Table 3, MEA

| loading | 10%: rho | eta | 20%: rho | eta | 30%: rho | eta | 40%: rho | eta |
|---|---|---|---|---|---|---|---|---|
| 0.00 | 1.002 | 1.77 | 1.007 | 1.72 | 1.013 | 2.52 | 1.017 | 3.41 |
| 0.05 | 1.006 | - | 1.015 | - | 1.023 | - | 1.032 | - |
| 0.10 | 1.011 | 1.80 | 1.022 | 1.83 | 1.033 | 2.72 | 1.043 | 3.76 |
| 0.15 | 1.016 | - | 1.030 | - | 1.044 | - | 1.056 | - |
| 0.20 | 1.018 | 1.83 | 1.038 | 1.90 | 1.054 | 2.92 | 1.070 | 4.30 |
| 0.25 | 1.021 | - | 1.046 | - | 1.065 | - | 1.082 | - |
| 0.30 | 1.024 | 1.87 | 1.053 | 1.98 | 1.073 | 3.21 | 1.096 | 4.97 |
| 0.35 | 1.029 | - | 1.059 | - | 1.085 | - | 1.114 | - |
| 0.40 | 1.034 | 1.92 | 1.066 | 2.12 | 1.095 | 3.51 | 1.126 | 5.90 |
| 0.45 | 1.038 | - | 1.072 | - | 1.106 | - | 1.139 | - |
| 0.50 | 1.042 | 1.93 | 1.179 (suspect) | 2.22 | 1.117 | 3.82 | 1.147 | 6.73 |

## 5. Suspect printed values [inference]

| Where | Printed | Likely | Evidence |
|---|---|---|---|
| 1998 Table 2, 20% DEA, 0.50, rho | 1.167 | 1.067 | Row before is 1.062; the correlation gives 1.0632 |
| 1998 Table 3, 20% MEA, 0.50, rho | 1.179 | 1.079 | Row before is 1.072; the correlation gives 1.0778 |
| 1997 Table 2, 40% DEA, 0.35, Cp | 3.239 | 3.329 | The point in the paper's own Figure 2, scaled from the 0.05 and 0.50 points of that series, reads 3.329 (the other points then fall on their table values) |
| 1998 Tables 2, 3: all 10% DEA and 10% MEA viscosities | 1.80-1.86, 1.77-1.93 | unknown | The correlation is 31-33% lower at every loading (about 1.2 unloaded). 10% MEA is printed more viscous than 20% MEA (1.77 against 1.72) |

Do not use the blend viscosities without care: in Table 4 the 5:45 DEA:MDEA column repeats the 30% MEA column of Table 3 (except 2.21 for 3.21 at loading 0.30), the 10:40 column repeats 40% MEA, and the 20:30 column of Table 5 repeats that of Table 4.

## 6. Heat capacity, 25 °C, J g^-1 K^-1 (1997, p. 1004, Tables 1-3)

Per gram of sample: the method measures the temperature rise "of a known mass of sample". **[inference]** So Cp is per gram of loaded solution, CO2 included, while the mass % label is CO2-free.

### Table 1, MDEA

| loading | 30% | 40% | 50% | 60% |
|---|---|---|---|---|
| 0.00 | 3.787 | 3.585 | 3.407 | 3.174 |
| 0.05 | 3.761 | 3.531 | 3.366 | - |
| 0.10 | 3.703 | 3.528 | 3.342 | - |
| 0.13 | - | - | - | 3.087 |
| 0.15 | 3.684 | 3.526 | 3.298 | - |
| 0.20 | 3.684 | 3.473 | 3.294 | - |
| 0.25 | 3.636 | 3.460 | 3.208 | 3.005 |
| 0.30 | 3.607 | 3.384 | 3.163 | - |
| 0.35 | 3.545 | 3.365 | 3.136 | - |
| 0.38 | - | - | - | 2.976 |
| 0.40 | 3.496 | 3.350 | 3.132 | - |
| 0.45 | 3.436 | 3.287 | 3.120 | - |
| 0.50 | 3.436 | 3.240 | 3.094 | - |
| 0.51 | - | - | - | 2.886 |
| 0.64 | - | - | - | 2.849 |

### Table 2, DEA

| loading | 10% | 20% | 30% | 40% |
|---|---|---|---|---|
| 0.00 | 4.047 | 3.915 | 3.778 | 3.566 |
| 0.05 | - | 3.878 | 3.699 | 3.535 |
| 0.10 | 4.034 | 3.850 | 3.663 | 3.486 |
| 0.15 | - | 3.834 | 3.648 | 3.465 |
| 0.20 | 3.987 | 3.798 | 3.639 | 3.416 |
| 0.25 | - | 3.792 | 3.616 | 3.405 |
| 0.30 | 3.965 | 3.761 | 3.565 | 3.372 |
| 0.35 | - | 3.763 | 3.547 | 3.239 (suspect) |
| 0.40 | 3.946 | 3.740 | 3.527 | 3.315 |
| 0.45 | - | 3.729 | 3.515 | 3.295 |
| 0.50 | 3.923 | 3.711 | 3.474 | 3.278 |

### Table 3, MEA (the 30% column is headed "30 wt")

| loading | 10% | 20% | 30% | 40% |
|---|---|---|---|---|
| 0.00 | 4.061 | 3.911 | 3.734 | 3.634 |
| 0.05 | 4.015 | - | - | - |
| 0.10 | - | 3.823 | 3.656 | 3.508 |
| 0.20 | 3.917 | 3.766 | 3.570 | 3.343 |
| 0.30 | 3.915 | 3.670 | 3.457 | 3.238 |
| 0.40 | 3.891 | 3.648 | 3.418 | 3.163 |
| 0.50 | 3.857 | 3.597 | 3.359 | 3.109 |

- **Correlation**: none is given. The lines in Figures 1 and 2 (MDEA, DEA) are least-squares linear fits in loading and in Figure 3 (MEA) quadratic fits (p. 1005); the coefficients are not printed. No temperature dependence is given.
- **Method** (p. 1004): electrical heating of a known mass in a stirred Dewar flask, calibrated with water and salt solutions, measured from below to above 25 °C.
- **Accuracy**: repeatability ±1%; standard systems within ±1% of reported values. Loading and amine by titration (Weiland and Trass 1969); constituents weighed to ±0.1 g.
- Blend Tables 4 and 5 (p. 1006, 12 rows) are skipped.

## 7. Self-check

Inputs the papers do not give, all **[external]**: MH2O = 18.015, MCO2 = 44.01, water density 0.99705 g/mL at 25 °C (VH2O = 18.0683 mL/mol), etaH2O = 0.890 mPa·s. T = 298.15 K, T^2 = 88893.4. Basis: 100 g of amine + water, CO2 on top. The arithmetic was run in a script; the steps are below.

### Density

Pure amine molar volumes (eq 3):

- MEA: 61.09/(-0.047573 - 0.134590 + 1.19451 = 1.012348) = 60.345
- DEA: 105.14/(-0.061451 - 0.061607 + 1.21708 = 1.094022) = 96.104
- MDEA: 119.17/(-0.043211 - 0.126694 + 1.20528 = 1.035375) = 115.098

| Row | mol amine / water / CO2 | xAm / xH2O / xCO2 | Mean M |
|---|---|---|---|
| MEA 30%, 0 | 0.491079 / 3.885651 / 0 | 0.112202 / 0.887798 / 0 | 22.8481 |
| MEA 30%, 0.50 | 0.491079 / 3.885651 / 0.245539 | 0.106242 / 0.840637 / 0.053121 | 23.9723 |
| DEA 40%, 0 | 0.380445 / 3.330558 / 0 | 0.102518 / 0.897482 / 0 | 26.9469 |
| DEA 40%, 0.50 | 0.380445 / 3.330558 / 0.190223 | 0.097519 / 0.853721 / 0.048760 | 27.7789 |
| MDEA 50%, 0 | 0.419569 / 2.775465 / 0 | 0.131319 / 0.868681 / 0 | 31.2986 |
| MDEA 50%, 0.50 | 0.419569 / 2.775465 / 0.209784 | 0.123228 / 0.815158 / 0.061614 | 32.0818 |
| MDEA 60%, 0.64 | 0.503482 / 2.220372 / 0.322229 | 0.165288 / 0.728927 / 0.105785 | 37.4846 |

V = amine + water + CO2 + V* term + V** term:

| Row | V, mL/mol | rho calc | measured | diff | std. dev. |
|---|---|---|---|---|---|
| MEA 30%, 0 | 6.7708 + 16.0410 + 0 - 0.1815 + 0 = 22.6304 | 1.0096 | 1.013 | -0.0034 (-0.33%) | 0.00221 |
| MEA 30%, 0.50 | 6.4112 + 15.1889 + 0.0025 - 0.1627 + 0 = 21.4399 | 1.1181 | 1.117 | +0.0011 | 0.00221 |
| DEA 40%, 0 | 9.8524 + 16.2160 + 0 - 0.2729 + 0 = 25.7955 | 1.0446 | 1.045 | -0.0004 | 0.00628 |
| DEA 40%, 0.50 | 9.3720 + 15.4253 + 0.0022 - 0.2469 + 0 = 24.5526 | 1.1314 | 1.127 | +0.0044 | 0.00628 |
| MDEA 50%, 0 | 15.1146 + 15.6956 + 0 - 0.7586 + 0 = 30.0516 | 1.0415 | 1.044 | -0.0025 | 0.0074 |
| MDEA 50%, 0.50 | 14.1833 + 14.7285 - 0.1760 - 0.6680 + 0.4707 = 28.5386 | 1.1242 | 1.124 | +0.0002 | 0.0074 |
| MDEA 60%, 0.64 | 19.0244 + 13.1705 - 0.3021 - 0.8012 + 1.3764 = 32.4680 | 1.1545 | 1.148 | +0.0065 | 0.0074 |

MEA 30% unloaded is 1.5 standard deviations off. Table 6 was read again in the text layer and the image; the transcription is right.

Over all single-amine rows, without the two suspect densities, the largest differences are:

- MEA: +0.0112 at 40%, 0.50 (5 standard deviations); every other row within 0.0047.
- DEA: +0.0044 at 40%, 0.50.
- MDEA: +0.0065 at 60%, 0.64.

### Viscosity

A = (aW + b)T + cW + d; B = alpha(eW + fT + g) + 1; exponent = A·B·W/T^2.

| Row | A | B | exponent | eta calc | measured | diff | std. dev. |
|---|---|---|---|---|---|---|---|
| MEA 30%, 0 | 3008.58 | 1 | 1.01534 | 2.457 | 2.52 | -0.063 (-2.5%) | 0.0732 |
| MEA 30%, 0.50 | 3008.58 | 1.40920 | 1.43082 | 3.722 | 3.82 | -0.098 (-2.6%) | 0.0732 |
| DEA 40%, 0 | 3912.78 | 1 | 1.76066 | 5.177 | 5.29 | -0.113 (-2.1%) | 0.1355 |
| DEA 40%, 0.50 | 3912.78 | 1.07520 | 1.89307 | 5.909 | 6.90 | -0.99 (-14.4%) | 0.1355 |
| MDEA 50%, 0 | 4153.93 | 1 | 2.33647 | 9.207 | 9.66 | -0.453 (-4.7%) | 0.4728 |
| MDEA 50%, 0.50 | 4153.93 | 1.15795 | 2.70551 | 13.316 | 12.88 | +0.44 (+3.4%) | 0.4728 |

The three unloaded rows are within the standard deviation. Range of the differences over all loadings, in %:

| | 10% | 20% | 30% | 40% | 50% | 60% |
|---|---|---|---|---|---|---|
| MEA | about -33 | -2.9 to -5.8 | -0.7 to -2.6 | +9.5 to +15.2 | | |
| DEA | about -31 | -5.3 to -9.0 | -3.7 to -9.9 | -2.1 to -14.4 | | |
| MDEA | | | -5.1 to -2.7 | -4.1 to -2.1 | -4.7 to +3.4 | -1.8 to +9.8 |

- **DEA with loading**: the error grows steadily with loading, so eq 5 as printed gives too weak a CO2 effect. Table 7 was read again: e = -0.0015 is printed clearly. **[inference, not proven]** With e = +0.0015 the 0.50 rows become 3.48 against 3.66 at 30% and 6.57 against 6.90 at 40% (both -4.8%). A sign misprint is possible; the paper does not settle it.
- **MEA 40%**: 10-15% too high at every loading, unloaded included.

## 8. Volume added per mole of bound CO2 at 25 °C [inference]

VCO2 in Table 6 is not the partial molar volume in the solution, because the interaction terms change with composition too. The mean volume added from loading 0 to 0.50 at a fixed amount of amine and water, mL per mol CO2:

| Solution | From the correlation | From the measured densities |
|---|---|---|
| MEA 30% | 0.22 | 2.0 |
| DEA 40% | 0.30 | 2.5 |
| MDEA 50% | 5.5 | 6.7 |

A density error of 0.001 g/mL in one row moves the measured figures by about 0.4 mL/mol.
