# Versteeg, van Dijck, van Swaaij 1996: CO2 + alkanolamine kinetics, extracted constants

Source: Chem. Eng. Comm. 144 (1996) 113-158, DOI 10.1080/00986449608936450. Page numbers are the journal's (PDF page = journal page - 111).
Copied as printed. **[INF]** marks my own reading, inference or arithmetic; it is not in the paper.

## 0. Read first: two printed equations do not match the paper's own data

| Printed | Check | Result |
|---|---|---|
| Eq. 42 (MDEA) `k2 = 3.1 x 10^5 exp(-5080/T)`, p. 141 | Table XIII and Fig. 9, p. 142 | **[INF]** The printed equation gives 0.0122 at 298 K; the table has 4.3e-3 (Versteeg and van Swaaij), 4.8e-3 (Blauwhoff), and 5.3e-3 from the Tomcej and Otto fit; the line drawn in Fig. 9 reads about 5e-3. The equation is 2.1 to 2.9 times the Versteeg and van Swaaij values at all five temperatures (293 to 333 K). With slope 5080 K the table needs a pre-factor of about 1.1e5 to 1.5e5. |
| Eq. 37 (Brønsted, primary/secondary) `ln k2 = pKa + 17.60 - 7188/T`, p. 136, repeated p. 137 (Fig. 8) and p. 152 | Fig. 8 lines, p. 137 | **[INF]** At 298 K and pKa 9.5 the equation gives 19.7; the Fig. 8 line reads about 5, and the MEA data are 4.5 to 7.5. The figure needs a constant of about 16.2, not 17.60 (factor of about 4 in k2). |

The digits 3.1, 5080, 17.60 and 7188 are clear in the scan, and the PDF's text layer agrees. These are inconsistencies of the paper, not reading errors.

## 1. Mechanisms (pp. 115-118, 130)

Primary and secondary amines, zwitterion mechanism (Caplow 1968, Danckwerts 1979), p. 116:

- Eq. 6: `CO2 + R1R2NH <-> R1R2N+HCOO-` (k2 forward, k-1 back)
- Eq. 7: `R1R2N+HCOO- + B <-> R1R2NCOO- + BH+` (kb, k-b)
- Eq. 8: `R_CO2 = - [CO2][R1R2NH] / ( 1/k2 + k-1/(k2 Σkb[B]) )` mol·m^-3·s^-1
- Eq. 9a, deprotonation fast ("as for instance is found experimentally for aqueous MEA"): `R_CO2 = - k2 [CO2][R1R2NH]`
- Eq. 9b (p. 117), deprotonation limiting: `R_CO2 = - (k2/k-1) [CO2][R1R2NH] Σkb[B]`

Written out for DEA, Eq. 34, p. 130 (units printed "mol·m^3·s^-1", **[INF]** misprint for m^-3):

`R_CO2 = - [CO2][Amine] / ( 1/k2 + 1/( (k2 kH2O/k-1)[H2O] + (k2 kOH-/k-1)[OH-] + (k2 kAm/k-1)[Amine] ) )`

p. 130: for aqueous amine solutions the OH- deprotonation term "could be neglected without loss of accuracy"; not allowed for amine-promoted carbonate solutions.

Tertiary amines, base catalysis of CO2 hydration (Donaldson and Nguyen 1980), Eq. 12, p. 118: `CO2 + R1R2R3N + H2O -> R1R2R3NH+ + HCO3-` (k2).
The paper prints no separate rate equation for it. The text gives overall order two (p. 141), so **[INF]** `R_CO2 = - k2 [CO2][R1R2R3N]`. No reaction in non-aqueous solvents.

Pseudo-first-order regime, p. 126: Eq. 26 `2 < Ha << E_CO2,inf`; Eq. 27 `Ha = sqrt(k_ps.f.o D_CO2)/kL`; Eq. 28a (film) `E_CO2,inf = 1 + D_Amine[Amine]/(γ_Amine D_CO2 [CO2]_i)`. Eq. 28b (penetration) is garbled in print: its first term appears as `sqrt(o2 D_Amine)`; do not use it from this paper. Eq. 28 holds only for irreversible reactions (p. 127).
**[INF]** k_ps.f.o is the rate divided by [CO2]: k2[MEA], k2[MDEA], or [DEA] times the bracket of Eq. 34.

## 2. Aqueous MEA (pp. 128-130)

**Eq. 33, p. 129 (also Fig. 4, p. 130): `k2 = 4.4 x 10^8 exp(-5400/T)` m^3·mol^-1·s^-1**

- Order: overall two, one in amine (pp. 128-129).
- Range: "advised to apply Equation (33) only up to temperatures of 313 K" (p. 129). No lower limit is stated; the Table VII data start at 278 K.
- Table VII concentrations: up to 4800 mol·m^-3 (Clarke 1964, 298 K).

| T, K | arithmetic [INF] | k2, m^3·mol^-1·s^-1 |
|---|---|---|
| 298.15 | 5400/298.15 = 18.1117; exp(-18.1117) = 1.362e-8; x 4.4e8 | **5.99** |
| 313.15 | 5400/313.15 = 17.2441; exp(-17.2441) = 3.243e-8; x 4.4e8 | **14.3** |

Agrees with Table VII at 298 K (4.70 to 7.50).

## 3. Aqueous DEA (pp. 129-133)

**No recommended expression and no temperature dependence.** p. 132: "at 298 K the kinetics of DEA are well established and in line with the zwitterion mechanism. The influence of the temperature is scarcely correctly studied." No single reaction order is valid (2 to 3 overall). Use Eq. 34 with a set from Table VIIIb.

Table VIIIb, p. 131, as printed:

| Reference | T, K | DEA, mol·m^-3 | k2 *1 | kAm *2 | kH2O *3 | kOH- *4 |
|---|---|---|---|---|---|---|
| Laddha and Danckwerts 1981 | 298 | 0-2880 | 1.41 | 1.20 | - | - |
| Laddha and Danckwerts 1982 I | 284 | 0-2000 | 0.89 | 0.56 | - | - |
| Blauwhoff et al. 1983 # | 298 | 0-2380 | > 7.3 | 0.48 | 3.7 | 8.52 |
| Sada et al. 1985 | 303 | 0-1500 | 1.10 | 1.32 | - | - |
| **Versteeg and Oyevaar 1989** | 298 | 0-4358 | **3.24** | **0.71** | **1.7** | - |
| Crooks and Donnellan 1989 | 298 | 0-60 | ∞ | 0.87 | 1.4 | - |
| Littel et al. 1992 III | 303 | 0-3000 | 4.36 | 1.30 | 8.5 | - |
| Littel et al. 1992 III | 318 | 0-3000 | 7.31 | 1.36 | 18.2 | - |
| Littel et al. 1992 III | 333 | 0-3000 | ∞ | 1.31 | 4.3 | - |

Footnotes as printed: *1 k2, m^3·mol^-1·s^-1; *2 kAm, 10^3·m^6·mol^-2·s^-1; *3 kH2O, 10^6·m^6·mol^-2·s^-1; *4 kOH-, 10^4·m^6·mol^-2·s^-1; # re-evaluated by Versteeg and van Swaaij 1988 II.

- **[INF]** Scale: the columns hold 10^3·k and 10^6·k, so kAm = 0.71e-3 and kH2O = 1.7e-6 m^6·mol^-2·s^-1. Check: this gives k1 = 6.95e3 s^-1 at 4358 mol·m^-3, and Fig. 5 reads about 7e3. By the same reading kOH- = 8.52e-4, which nothing in the paper lets me check.
- **[INF]** kAm, kH2O, kOH- in the table are the groups k2·kb/k-1 (third-order units; Eq. 35, p. 133, defines k_H2O,depr = k2 kH2O/k-1).
- **[INF]** The Versteeg and Oyevaar 1989 row is the best base: p. 132 names it as the critical review, in agreement with Hikita and Barth, and it spans the widest concentration range. The paper does not label it "recommended".
- p. 132: Littel's 303 K correction for reversibility "is questionable". p. 141: Blauwhoff's kOH- group is underestimated and gives only "an impression of the magnitude".
- One-temperature-only: every row. The only DEA Arrhenius forms are in Table VIIIa, p. 131, "not according to the zwitterion mechanism": Blanc and Demarais 1981, `k2 = 2.81·10^7 exp(-5237/T)`, 293-333 K, 0-4000; Barth et al. 1986, `k2 = 1.29·10^3 exp(-2792/T)`, 283-313 K, 0-21; Hikita et al. 1977 I, `kAm = 2.57·10^6 exp(-6390/T)` (m^6·mol^-2·s^-1), 278.8-313.3 K, 0-719.
- Eq. 41a, p. 141 (Littel 1992 II, 298 K only), deprotonation by an amine base in a blend: `ln[k2 kAm/k-1] = 1.69 pKa - 22.7`. **[INF]** pKa is that of the deprotonating base.

Spot check **[INF]**. k_app = 1/(1/k2 + 1/(kAm[DEA] + kH2O[H2O])), at [DEA] = 2000 mol·m^-3, with [H2O] = 45000 mol·m^-3 (my assumption):

| T, K | set | arithmetic | k_app, m^3·mol^-1·s^-1 | k_ps.f.o, s^-1 |
|---|---|---|---|---|
| 298 (used for 298.15) | Versteeg and Oyevaar | 0.71e-3·2000 + 1.7e-6·45000 = 1.4965; 1/(1/3.24 + 1/1.4965) | **1.02** | 2047 |
| 303 | Littel | 2.60 + 0.3825 = 2.9825; with k2 4.36 | 1.77 | 3542 |
| 318 | Littel | 2.72 + 0.819 = 3.539; with k2 7.31 | 2.38 | 4769 |
| **313.15** | none in the paper | - | **not available** | - |

At 313.15 K the paper supports only non-zwitterion fits: Blanc and Demarais k2 = 2.81e7·exp(-16.7236) = 1.53 (0.661 at 298.15 K); Hikita kAm = 2.57e6·exp(-20.4056) = 3.53e-3 (1.27e-3 at 298.15 K). Any DEA temperature law is a modelling choice.

## 4. Aqueous MDEA (pp. 141-142)

**Eq. 42, p. 141: `k2 = 3.1 x 10^5 exp(-5080/T)` m^3·mol^-1·s^-1** (see section 0: about 2 to 3 times the tabulated data).

- Order: overall two (p. 141).
- Range: none stated with Eq. 42. Table XIII data span 288-348 K; p. 151 calls TEA and MDEA kinetics "well established over a wide range of temperatures".

Table XIII, p. 142:

| Reference | T, K | MDEA, mol·m^-3 | k2, m^3·mol^-1·s^-1 |
|---|---|---|---|
| Blauwhoff 1983 | 298 | 0-1630 | 4.8·10^-3 |
| Barth 1984 | 298 | 0-20 | 3.2·10^-3 |
| Yu 1985 | 313-333 | 0-2500 | 2.18·10^4 exp(-4632/T) |
| Haimour and Sandall 1987 | 288-308 | 0-1700 | 8.74·10^9 exp(-8625/T) |
| Versteeg and van Swaaij 1988 III (re-evaluated by Littel 1990) | 293 / 298 / 303 / 318 / 333 | 0-3000 | 3.3 / 4.3 / 7.7 / 12.4 / 26.8 ·10^-3 |
| Tomcej and Otto 1989 | 298-348 | 0-3350 | 1.62·10^5 exp(-5134/T) |
| Crooks and Donnellan 1990 | 298 | 0-600 | 3.5·10^-3 |
| Benitez-Garcia 1991 | 298 | 0-1140 (one digit marked in the scan: 1140) | 7.8·10^-3 |
| Rangwala 1992 | 298-333 | 0-2484 | 1.15·10^6 exp(-5770/T) |

Yu's exponent of ten: 4 as I read it; the superscript is small (4 or 5 possible). **[INF]** 10^4 is consistent: it gives 0.0198 at 333 K, matching Yu's Fig. 9 point.

| T, K | Eq. 42 as printed [INF] | Tomcej and Otto [INF] | Rangwala [INF] |
|---|---|---|---|
| 298.15 | 5080/298.15 = 17.0384; 3.984e-8 x 3.1e5 = **0.01235** | exp(-17.2195) x 1.62e5 = 5.39e-3 | exp(-19.3527) x 1.15e6 = 4.53e-3 |
| 313.15 | 5080/313.15 = 16.2223; 9.011e-8 x 3.1e5 = **0.02793** | exp(-16.3947) x 1.62e5 = 0.0123 | exp(-18.4257) x 1.15e6 = 0.0114 |

**[INF]** Tomcej and Otto's fit follows the Fig. 9 line, covers 298-348 K, and has nearly the same slope as Eq. 42; it is a data-consistent substitute from the same paper.

## 5. Other amines

| Amine | k2 | Range | Where |
|---|---|---|---|
| DGA | recommended `2.9 x 10^8 exp(-5326/T)` m^3·mol^-1·s^-1; order two | valid to 318 K | Eq. 36, p. 135 |
| TEA | recommended `1.3 x 10^4 exp(-4514/T)` m^3·mol^-1·s^-1; order two | not stated; data 293-333 K | Eq. 43, p. 143 |
| DIPA | none recommended. 298 K, 0-4000 mol·m^-3 (Versteeg and van Swaaij 1988 II): k2 2.70, kAm 0.198, kH2O 0.84 (scales as Table VIIIb) | 298 K; temperature effect "not known yet" | Table IX, p. 133 |
| AMP | none recommended. 298 K (Bosch 1990): k2 10.0, kAm 0.127, kH2O 8.36 (same scales). Alper 1990: `1.06·10^7 exp(-5014/T)`, 278-298 K | as listed | Table XVIII, p. 150 |

**[INF]** At 298.15 K: DGA 5.06, TEA 3.46e-3, both in line with their tables. Eq. 41b, p. 141, DIPA at 298 K: `ln[k2 kAm/k-1] = 1.57 pKa - 22.7`.

## 6. Brønsted relations (k2 in m^3·mol^-1·s^-1)

- Primary/secondary, Eq. 37, pp. 136, 152: `ln k2 = pKa + 17.60 - (7188/T)`, up to 313 K. Does not reproduce Fig. 8, see section 0.
- Tertiary, Eq. 44, pp. 145, 152: `ln k2 = 1.3 pKa + 11.48 - 8270/T`. Fig. 15 (p. 150) covers 283 K ≤ T ≤ 333 K with ±50% lines; accuracy "about" the spread of the data. **[INF]** At 298 K and pKa 8.6 (read from Fig. 13) it gives 6.1e-3 for MDEA, consistent with Table XIII and not with Eq. 42.
- pKa values: figure only (Figs. 8, 13, 14). The reference list has Perrin 1965 and Littel, Bos and Koop, J. Chem. Eng. Data 35, 276-277, 1990 II.

## 7. CO2 + OH-

No expression or value given. p. 119 cites Pohorecki and Moniuk, Chem. Eng. Sci. 43, 1677-1684, 1988 for an overview. CO2 + H2O (Eq. 13): Pinsent et al., Trans. Faraday Soc. 52, 1512-1520, 1956; negligible in amine solutions (p. 118).
p. 119: OH- can be depleted at the interface, so the OH- contribution is overestimated in many tertiary-amine studies.

## 8. H2S, and the N2O analogy

- H2S, p. 115, Eqs. 2-3: `H2S + R3N <-> HS- + R3NH+`; `H2S + OH- <-> HS- + H2O`. "Infinitely fast equilibrium reactions as only a proton transfer takes place (Danckwerts, 1970)"; locally at equilibrium in the liquid; no rate constants needed.
- Solubility, p. 119, Eqs. 17-18: CO2 solubility = C1 x N2O solubility, C1 = ratio of the two in water (Laddha et al., Chem. Eng. Sci. 36, 229-230, 1981).
- Water, p. 120, from Versteeg and van Swaaij, J. Chem. Eng. Data 33, 29-34, 1988 I: Eq. 19 `He_CO2 = 2.82 x 10^6 exp(-2044/T)` Pa·m^3·mol^-1; Eq. 20 `He_N2O = 8.55 x 10^6 exp(-2284/T)` Pa·m^3·mol^-1; Eq. 21 `C1 = 3.04 exp(-240/T)`.
- Diffusivity in water, p. 123, same source: Eq. 22 `D_CO2 = 2.35 x 10^-6 exp(-2119/T)` m^2·s^-1; Eq. 23 `D_N2O = 5.07 x 10^-6 exp(-2371/T)` m^2·s^-1.
- In amine solution, p. 123: Eq. 24 `(D_N2O η^0.80)_solution = (D_N2O η^0.80)_water`, less satisfactory for AMP; Eq. 25 `(D_Am η^0.60)_solution = (D_Am η^0.60)_water` (Snijder et al., J. Chem. Eng. Data 38, 475-480, 1993).
- N2O solubility model for amine solutions, 293-363 K (pp. 120, 123): Wang et al., Chem. Eng. J. 48, 31-40, 1992. Its parameters are not in this paper.
- Limit, p. 120: the analogy holds for aqueous MDEA (Haimour and Sandall 1984) but not over the complete concentration range (Kreulen et al. 1993); its boundaries "are not known yet".

## 9. Limits and warnings

- Primary/secondary relations hold to about 313 K; no reliable data above (pp. 151, 152).
- High loading: kinetics in strong electrolyte or highly loaded solutions "are still not known" (p. 140). Extrapolating to high ion concentrations gives "probably" "very doubtful values"; activities instead of concentrations may help (p. 151).
- Ionic strength: adding Na2CO3 raised the rate more than tenfold, and the neutral salt Na2SO4 also raised the constants; the effect of K2CO3 on MEA was weaker than on DEA (p. 140). No correlation given.
- Reversibility: enhancement departs from E = Ha at lower Ha as the equilibrium constant falls (p. 127), and more so at higher temperature (p. 128).
- Tertiary amines: small primary/secondary contamination strongly raises the apparent rate (pp. 141, 143, 153).
- Desorption/reverse-reaction data are very limited (p. 151).
