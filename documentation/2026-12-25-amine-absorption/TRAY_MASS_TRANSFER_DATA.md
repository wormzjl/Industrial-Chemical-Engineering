# Tray mass transfer, enhancement factors and check numbers for amine absorbers

Read on 2026-12-25. Every number comes from a source that was opened, unless it is marked:

- **[INF]**: my reading, arithmetic or inference.
- **[ASSUMED]**: an input that I chose for the worked example.
- **[RECALLED]**: known, but not found in a readable source. See section 7.

## 0. Read first

1. **Three printed formulas in the ChemSep web book are wrong or incomplete.** Each was checked against a second source or by units.
   - Zuiderweg's interfacial area has the exponent 0.37 for both regimes. The MDPI reprint gives **0.37 for spray and 0.53 for froth-emulsion**. Use the MDPI pair.
   - Fuller's formula has square roots of the diffusion volumes. The correct form has **cube roots** [RECALLED]. With square roots the diffusivity comes out 2.5 to 3 times too low for the two examples [INF].
   - The Harris and Hughmark formulas are garbled in the text version. They are not transcribed.
2. **The Chan and Fair gas-side correlation fails outside its range.** It gives a negative kG·a above 1.19 of flooding, and it falls to zero at turndown (example 1 runs at about 15 % of flooding). The AIChE N_G does neither.
3. **Example 2 as specified floods.** 1 kmol/s of gas at 2 bar in a 2 m column is 5.1 m/s, about twice flooding. It is worked at 0.25 kmol/s instead.
4. **CO2 absorption is governed by the area, not by kL.** In the pseudo-first-order regime E·kL = sqrt(k2·C·D), so kL cancels. The interfacial area is then the most important correlation. [INF]
5. **The computed H2S efficiency (about 0.87) is higher than the reported tray values (0.50 to 0.56).** Section 6.5 lists what lowers it.

## 1. Sieve-tray correlations

### Sources

| Key | Source | Kind |
|---|---|---|
| **CS** | Kooijman and Taylor, *ChemSep Technical Documentation*, October 1998, section 5.2.1. http://www.chemsep.org/downloads/docs/book.htm (plain HTTP only) | Reprint, SI units |
| **HIX** | R. M. Hix and S. Lynn, *Reactive Absorption of Hydrogen Sulfide by a Polyglycol Ether Solution of Sulfur Dioxide*, Ph.D. thesis, LBL-28266, December 1989, pp. 41-52. https://escholarship.org/content/qt4t84x52r/qt4t84x52r.pdf | Reprint of Chan and Fair; equations read from the page images |
| **MDPI** | *Influence of Pressure on Gas/Liquid Interfacial Area in a Tray Column*, Appl. Sci. 2020, 10, 4617, p. 9, eqs 17-25. https://www.mdpi.com/2076-3417/10/13/4617 | Reprint, open access; equations read from the page image |

No original (AIChE 1958, Chan and Fair 1984, Zuiderweg 1982, Scheffe and Weiland 1987) was readable.

### 1.1 Definitions (HIX eqs 3-1 to 3-6, pp. 42-43)

```
E_OV = (y_in - y)/(y_in - y*) = 1 - exp(-N_OV)        y* = m x_local
N_OV = [ 1/N_V + lambda/N_L ]^-1
N_V  = kV a_i tV        N_L = kL a_i tL        lambda = m V / L
E_MV = (y_in - y_out)/(y_in - m x_out)
```

With reaction, `kL* a_i = phi kL a_i` replaces kL·a_i in N_L (HIX eq 3-23, p. 47); phi is the enhancement factor E.

### 1.2 Liquid holdup and contact times

HIX eqs 3-12 to 3-16 and 3-19, pp. 45-46 (hL and hw in **cm**; Q_L in m3/s; q_L = flow per metre of weir, m3/(m s); Aa in m2; Ua in m/s):

```
tL    = hL Aa / (100 QL)
hL    = phi_e hw + 1533 phi_e C (qL/phi_e)^(2/3)
phi_e = exp(-12.55 Ks^0.91)
C     = 0.0327 + 0.0286 exp(-1.378 hw)
Ks    = Ua [ rhoV/(rhoL - rhoV) ]^(1/2)
tV    = (1 - phi_e) hL / (100 phi_e Ua)
```

The same in SI (CS; all lengths in **m**):

```
hL      = alpha_e [ hw + C (QL/(alpha_e Wl))^0.67 ]
alpha_e = exp{ -12.55 [ us (rhoV/(rhoL-rhoV))^0.5 ]^0.91 }
C       = 0.50 + 0.438 exp(-137.8 hw)
tL      = hL Z Wl / QL
tV      = (1 - alpha_e) hL / (alpha_e us)
```

This is Bennett, Agrawal and Cook 1983, already in the mod.
Links to it: residence time = hL × bubbling area / Q_L; froth height hf = hL/alpha_e; Zuiderweg's area contains hL inside its group.

### 1.3 AIChE 1958 (CS)

```
N_V = (0.776 + 4.57 hw - 0.238 Fs + 104.8 QL/Wl) / sqrt(ScV)
Fs  = us sqrt(rhoV)            kg^0.5 m^-0.5 s^-1
ScV = muV / (rhoV DV)
N_L = 19700 sqrt(DL) (0.4 Fs + 0.17) tL
```

hw in m, QL in m3/s, Wl in m, us (on the bubbling area) in m/s, D in m2/s, tL in s. CS applies it to sieve and bubble-cap trays.
HIX eq 3-17 gives the same liquid side: `kL a_i = (0.40 Fva + 0.17)(197 DL^(1/2))` s^-1, with DL in cm2/s. 197 × 100 = 19700, so they agree. [INF]
MDPI eq 17 prints it as (4.127e8 D)^0.5 (0.21313 Fs + 0.15) tL. That is `20315 (0.213 Fs + 0.15)`: about half the F-factor slope of CS and HIX. Not used, because CS and HIX agree with each other.

### 1.4 Chan and Fair 1984

| Source | Formula | Units |
|---|---|---|
| CS | `N_V = (10300 Ff - 8670 Ff^2) sqrt(DV) tV / sqrt(hL)` (CS prints it factored) | DV m2/s, hL m |
| HIX eq 3-20 | `kV a_i = DV^(1/2) (1030 f - 867 f^2) / hL^(1/2)` s^-1 | DV cm2/s, hL cm |

- f = Ua/Ua,flood. The two agree after conversion (a factor of 10). [INF]
- Liquid side: the AIChE N_L above.
- Data bank: 143 binary distillation efficiencies on commercial-scale sieve trays, about 13 to 2800 kPa. Average deviation 6.3 %, against 22.9 % for AIChE (HIX p. 45).
- Eddy diffusivity (HIX eq 3-22): `De = 6.675e-3 Ua^1.44 + 0.922e-3 hL - 5.62e-3`, hL in cm. It gave a negative value on HIX's small tray (pp. 74-75).

### 1.5 Zuiderweg 1982

Mass-transfer coefficients (CS), m/s:

```
kV = 0.13/rhoV - 0.065/rhoV^2                  rhoV in kg/m3; independent of diffusivity
kL = 2.6e-5 muL^-0.25     or     kL = 0.024 DL^0.25
```

Interfacial area (MDPI eqs 19-20), total area on the tray in m2:

```
spray             FP <= 3.0 lw hcl/Ab :  aI = (40 Ab/phi^0.3) [ us^2 rhoV hcl FP/sigma ]^0.37
froth-emulsion    FP >  3.0 lw hcl/Ab :  aI = (43 Ab/phi^0.3) [ us^2 rhoV hcl FP/sigma ]^0.53
```

- FP = (ML/MV) sqrt(rhoV/rhoL), on mass flows (CS symbol list). On volume flows it is (QL/QV) sqrt(rhoL/rhoV) (MDPI eq 25).
- phi = hole area / bubbling area. sigma in N/m. Ab = bubbling area.
- Clear liquid: `hcl = 0.6 hw^0.5 (FP P Ab/(lw Np))^0.25`, with P = hole pitch and Np = number of passes (MDPI eq 24). Not needed: use Bennett.
- **No validity range is printed in either reprint.** Take it from the original.

### 1.6 From point efficiency to tray efficiency (HIX eqs 3-8 to 3-11, p. 44)

```
liquid mixed (Pe = 0)      : E_MV = E_OV
liquid plug flow (Pe = inf): E_MV = (exp(lambda E_OV) - 1)/lambda
between:  E_MV/E_OV = [1 - e^-(eta+Pe)]/{(eta+Pe)[1 + (eta+Pe)/eta]} + (e^eta - 1)/{eta [1 + eta/(eta+Pe)]}
          eta = (Pe/2){ [1 + 4 lambda E_OV/Pe]^0.5 - 1 }        Pe = ZL^2/(De tL)
```

AIChE De, SI, × 1.25 for sieve trays (HIX eq 6-3, p. 75): `De = 1.25 [0.00378 + 0.0171 Ua + 3.68 rw qL + 0.00180 hw]^2`, hw in cm. The square is hard to read in the scan. [INF]

### 1.7 Scheffe and Weiland 1987 (valve trays)

Not found in a readable source. ChemSep 6.5 release notes only say that the program contains it (seen in a search result).

## 2. Enhancement factors

Main source **VSV**: W. P. M. van Swaaij and G. F. Versteeg, *Mass transfer accompanied with complex reversible chemical reactions in gas-liquid systems: an overview*, Chem. Eng. Sci. 47 (1992) 3181-3195, pp. 3183-3185. https://ris.utwente.nl/ws/files/6514891/Swaaij92mass.pdf (equations read from the page images).
Second source **HZDR**: *Reactive absorption of CO2 in NaOH: detailed study of enhancement factor models*, manuscript pp. 8-10, doi 10.1016/j.ces.2017.03.029. https://www.hzdr.de/publications/PublDoc-9556.pdf

| Case | Formula | Where |
|---|---|---|
| Hatta number | `Ha = sqrt(k1 DA)/kL`, with k1 = k2 CB for a second-order reaction | VSV 17; HZDR 16 |
| Pseudo-first-order, film | `E = Ha/tanh(Ha)` | VSV 19 |
| Pseudo-first-order, surface renewal | `E = sqrt(1 + Ha^2)` | VSV 20 |
| Instantaneous, irreversible, film | `Einf = 1 + DB CB/(nuB DA CA,i)` | VSV 25; HZDR 24 |
| Instantaneous, penetration | `Einf = sqrt(DA/DB) + [CB/(nuB CA,i)] sqrt(DB/DA)` | VSV 26; HZDR 22 (for Einf >> 1) |
| van Krevelen and Hoftijzer, **implicit** | `E = Ha·eta/tanh(Ha·eta)`, `eta = sqrt((Einf-E)/(Einf-1))` | VSV 24; HZDR 19 |
| **DeCoursey 1974, explicit** | `E = -Ha^2/[2(Einf-1)] + sqrt{ Ha^4/[4(Einf-1)^2] + Einf Ha^2/(Einf-1) + 1 }` | VSV 33; HZDR 17 |
| **Wellek 1978, explicit** | `(E-1)^-n = (Einf-1)^-n + (Ha/tanh Ha - 1)^-n`, n = 1.35 | VSV 28 |

- The three film, penetration and renewal forms differ by at most 7.6 %, at Ha = 1 (VSV p. 3183). van Krevelen-Hoftijzer is within 3 % of numerical solutions (VSV p. 3183).
- HZDR p. 8: DeCoursey needs Einf >= 1; limit E with max(E, 1).
- OSTI 1827025 (https://www.osti.gov/servlets/purl/1827025, p. 16, eq 15) prints Wellek with `Ha - 1` in place of `Ha/tanh(Ha) - 1`. **That form breaks for Ha <= 1**, which is the MDEA case. Use the VSV form. [INF]

**Reversible instantaneous reaction, for H2S.** A + B <-> E + F with K = CE CF/(CA CB), film model (Olander 1960), VSV eqs 41 and 41a:

```
Einf = 1 + (DB/DA) psi/(CA,i - CA,0)
psi  = 1/2 { [ (DF/DE - 1) sqrt(K CA0 CB0) + (DF/DB) CA,i K ]^2
             + 4 [ (DB/DE) CB,L + sqrt(K CA,0) ] (DF/DB) K CA,i }^0.5
       - 1/2 [ (DF/DE + 1) sqrt(K CA0 CB0) + (DF/DB) K CA,i ]
```

**[INF] Check eq 41a before use.** The term `sqrt(K CA,0)` as printed does not have the units of a concentration; `sqrt(K CA0 CB0)` does. For unloaded amine (CA0 = 0) and equal DB, DE, DF both reduce to `psi = 1/2 { sqrt[(K CA,i)^2 + 4 CB K CA,i] - K CA,i }`.

**Built (2026-12-29)**: the same film model with every base of the water, by one root in the hydrogen ion at the interface (`TrayRateLaw.reversible`). With one base and the gas's own ions it is eq 41a with `sqrt(K CA0 CB0)` (`TrayRateLawTest.theReversibleLimitIsOlanders`).

**Reversible CO2 + MEA** (OSTI 1827025 eq 14a, from Danckwerts and Weiland; Keq = [MEAH+][MEACOO-]/([CO2][MEA]^2)):

`Einf = 1 + (D_MEACOO/D_CO2) sqrt(Keq) [MEA] / { [1 + 2 (D_MEACOO/D_MEA) sqrt(Keq [CO2]i)] ( sqrt[CO2]b + sqrt[CO2]i ) }`

The grouping under the square root is hard to read in the source. Check it before use. [INF]

## 3. Physical properties

### 3.1 CO2 in water and in amine solutions

From `versteeg1996-kinetics.md` in this folder (Versteeg et al. 1996, pp. 120-123):

- `D_CO2,water = 2.35e-6 exp(-2119/T)` m2/s. `D_N2O,water = 5.07e-6 exp(-2371/T)` m2/s.
- `He_CO2,water = 2.82e6 exp(-2044/T)`. `He_N2O,water = 8.55e6 exp(-2284/T)`, Pa m3/mol.
- Analogy: `He_CO2/He_N2O` in the solution equals the ratio in water; `D_solution = D_water (eta_water/eta_solution)^0.80`.

Other viscosity exponent: Freguia 2002 (UT Austin, eq 3.24, after Pacheco 1998) uses `D_CO2 = D_CO2,water (eta_water/eta_solution)^0.545` for loaded MEA. https://sites.utexas.edu/rochelle/files/2015/02/Freguia-2002-Modeling-of-CO2-Removal-from-Flue-Gases-with-Monoethanolamine.pdf

**Not found:** a readable correlation with constants for N2O or CO2 physical solubility in MEA, DEA or MDEA solution. Until Wang 1992 or Versteeg 1988 is fetched, use the value for water. [INF]

### 3.2 Amines in water

Snijder, te Riele, Versteeg and van Swaaij, J. Chem. Eng. Data 38 (1993) 475-480. https://pure.rug.nl/ws/files/3305943/1993JChemEngDataSnijder.pdf (original, read). D in m2/s, C in mol/m3, T in K.

| Amine | Correlation | C range | T range | Fit | Eq |
|---|---|---|---|---|---|
| MEA | `ln D = -13.275 - 2198.3/T - 7.8142e-5 C` | 43-5016 | 298-333 | 6 % | 8 |
| DEA | `ln D = -13.268 - 2287.7/T - 19.699e-5 C` | 9-4013 | 298-348 | 7 % | 10 |
| MDEA | `ln D = -13.088 - 2360.7/T - 24.727e-5 C` | 8-4010 | 298-348 | 9 % | 12 |

- The paper prints MDEA as "- (-2360.7/T)". That sign is a misprint: only -2360.7/T reproduces Table VI. Check at 298 K, 2008 mol/m3: 0.46e-9 calculated, 0.46e-9 measured. [INF]
- Alternative (eq 15): `D0/D = (eta_solution/eta_water)^0.6`, 7 % average error, 25 % maximum.

### 3.3 H2S

- **Henry, water:** `Hscp = 1.0e-3 mol/(m3 Pa)` at 298.15 K, `d ln H/d(1/T) = 2100 K` (Edwards et al. 1978, as listed in R. Sander's compilation, https://henrys-law.org/henry/casrn/7783-06-4). Measured values there: 9.1e-4 with 1700 K (Rinker and Sandall 2000). So He = 1557 Pa m3/mol at 318.15 K. [INF]
- **Diffusivity, water:** no readable correlation with constants. Hayduk-Laudie (CS section 2.2): `D = 8.62e-14 eta_w^-1.14 V^-0.589` m2/s, eta in Pa s, V in m3/kmol. With V = 0.0329 [RECALLED, LeBas] it gives 3.07e-9 at 318 K, 2 % above CO2. **Simplest: D_H2S = D_CO2.** [INF]
- A Delft MSc thesis (van der Geest 2022) states that no literature data exist for H2S diffusivity in aqueous MDEA.

### 3.4 Gas diffusivity, Fuller

CS section 2.2.10, with the volume exponent corrected to 1/3 (section 0):

`DV = 1.013e-2 T^1.75 sqrt(1/Ma + 1/Mb) / { P [Va^(1/3) + Vb^(1/3)]^2 }`: m2/s, T in K, P in Pa, M in g/mol.

Volumes (CS Table 2.6): C 15.9, H 2.31, O 6.11, N 4.54, S 22.9, ring -18.3; H2 6.12, N2 18.5, O2 16.3, CO 18.0, CO2 26.9, NH3 20.7, H2O 13.1, air 19.7.
By summing atoms [INF]: H2S 27.52, CH4 25.14.

## 4. Check numbers

### 4.1 Tray efficiencies

| H2S | CO2 | System | Source |
|---|---|---|---|
| about 50 % | about 5 % | "typical trayed MDEA absorber" | US 7,147,691 B2 (2006), column 6. https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/7147691 |
| **56.0 %** | **8.0 %** | MDEA 36 wt%, 20 trays, 55 bar, feed 380 ppm H2S and 4.8 % CO2, amine at 55.7 C. Specified in a model that matches the plant | Patil, Malik and Jobson, IChemE Symp. Ser. 152 (2006) 460-468, Table 1. https://skoge.folk.ntnu.no/prost/proceedings/distillation06/CD-proceedings/paper044.pdf |
| **39 %** | **2.7 %** | The same plant's **regenerator**: 20 trays, 3 bar, feed on tray 4 at 97.2 C | same |
| - | 10-20 % | MEA absorber tray columns, "typical" | Freguia 2002, chapter 3 (link in 3.1) |
| - | 25 % (specified) | MEA, flue gas; one stage stands for about 1 m of **packing**, not a tray. Stripper: 100 % | Oi, SIMS 2007. https://ep.liu.se/ecp/027/008/ecp072708.pdf |
| 3 real trays per ideal stage | same | MDEA absorber design rule | MacKenzie et al. 1987 (Signalta). https://www.bre.com/PDF/Design-and-Operation-of-a-Selective-Sweetening-Plant-Using-MDEA.pdf |
| 2 real trays per ideal stage | same | MDEA **stripper**: "trays have been found to be more efficient" | same |
| 16 ± 9 % (40 C), 18 ± 8 % (30 C) | - | **Physical** absorption in a glycol ether, one small sieve tray, 122 kPa, 25.4 mm weir. Chan and Fair predicted it to about 10 % | HIX pp. 73-75, 85 |
| just under 20 %; 33-35 % | - | H2S strippers for hydrocarbon (valve trays; calming-section trays). Plant 15 ppm H2S; Chan-Fair 12, AIChE 5, 50 %-efficiency model 0.08 | Taylor et al., Distillation Absorption 2010, pp. 401-406. https://skoge.folk.ntnu.no/prost/proceedings/distillation10/DA2010%20Conference%20Proceedings/5.%20Modeling%20&%20Simulation/OR30%20Taylor%20Rate%20Based%20Modeling%20of%20Two%20Commercial.pdf |

Weak sources, not to be used as targets: a forum post with CO2 at 0.02 and 0.15 for 40 wt% MDEA in two HYSYS versions; an acid-gas-enrichment paper that was seen only as a search summary.

### 4.2 CO2 slip (CO2 that stays in the gas)

| Slip | Trays and conditions | Source |
|---|---|---|
| about 70 % | 20 trays, 1.83 m, 15 wt% MDEA, 78 psig, 8 % H2S, 1.5 % CO2, 2.5 s per tray (program: about 80 %) | Bullin and Polasek 1982. https://www.bre.com/PDF/Selective-Absorption-Using-Amines.pdf |
| 40 % | **DEA**, 11 psig, 2 s per tray; equilibrium would give 5 % | same |
| 65 / 58 / 66 % [INF] | Signalta tests A / B / C: 20 trays, 393-432 psia, 32-36 wt% MDEA; CO2 2.99→2.05, 3.08→1.95, 3.02→2.13 %; 2.9 to 6.7 s per tray, split amine feed. H2S 0.31-0.43 % to 0.6-3.7 ppm. The table's columns are garbled in the text layer | MacKenzie et al. 1987, Table I |
| 93 % (froth-regime model: 68 %) | Iowa plant, spray regime. H2S 1 ppmv (froth-regime model: 27) | Weiland, Hatcher and Nava, Distillation Absorption 2010, pp. 623-628. https://skoge.folk.ntnu.no/prost/proceedings/distillation10/DA2010%20Conference%20Proceedings/7.%20Equipment%20Design%20&%20Operation/OR49%20Weiland%20Designing%20Trays%20for%20Selective%20Treating.pdf |

**Slip against tray count, one column** (Weiland 2010; 65 barg, 50 wt% MDEA, 3.2 m, one pass, feed 750 ppmv H2S and 2.5 % CO2; simulated):

| Trays | H2S out, ppmv | CO2 out, % | CO2 out / in [INF] | CO2 efficiency per tray that gives it [INF] |
|---|---|---|---|---|
| 12 | 24 | 1.62 | 0.65 | 3.6 % |
| 18 | 17 | 1.45 | 0.58 | 3.0 % |
| 18, four-pass | 5.2 | 1.9 | 0.76 | 1.5 % |

With no back pressure, slip = (1 - E)^n [INF]: E = 0.04 gives 61 % at 12 trays, 48 % at 18, 44 % at 20.

### 4.3 Hydraulics and coefficients

| Quantity | Value | Source |
|---|---|---|
| Liquid residence time per tray | 2-5 s for weirs of 2-4 in; design cases 1.75-2.6 s | Bullin, Polasek and Donnelly 1990. https://www.bre.com/PDF/The-Use-of-MDEA-and-Mixtures-of-Amines-for-Bulk-CO2-Removal.pdf |
| Worked tray | 100 gpm, 42 in column, 2 in weir, froth 3.1 in at the outlet, 2.3 s | MacKenzie 1987 |
| Weir height | 2 or 3 in | Butwell and Kroop 1983, OU Laurance Reid. https://ou.edu/content/dam/pacs/laurance-reid/documents/resources-docs/4_fundamentals_of_gas_sweetening_by_k_f_butwell_and_l_kroop.pdf |
| Trays | absorber about 20; regenerator about 20, plus 2-5 and 4-6 water-wash trays | same |
| Interfacial area on sieve trays | 2-5 cm^-1 (200-500 m2/m3) | HIX p. 51, citing Sharma and Gupta 1967 |
| kL | about 0.1 cm/s (from kL·a = 0.3 s^-1 and a = 3 cm^-1) | HIX p. 51 |
| kL·a, measured | 0.337 s^-1 (H2S), 0.307 (SO2), 24 % above the correlation | HIX p. 76 |
| Souders-Brown factor | typically below 0.12 m/s | Weiland 2010, p. 624 |
| Froth to spray | begins below 45-50 m3/(m h). Spray raises kG by up to ten times or more and lowers kL by the same factor, in the simulator's correction | Weiland 2010, pp. 624-625 |

Not found: a printed kG on an amine tray.

## 5. Sources that refused automated reading

OGST 2017 (ogst170023), core.ac.uk, UBC open library, Aalto, Regina, ScienceDirect and journals.flvc.org returned 403. They were dropped.

# Recommended set for a per-tray efficiency

## 6.1 The set

| Step | Correlation | Section |
|---|---|---|
| hL, alpha_e, tL | Bennett 1983 (in the mod) | 1.2 |
| N_G | **AIChE 1958**: `(0.776 + 4.57 hw - 0.238 Fs + 104.8 QL/Wl)/sqrt(ScV)` | 1.3 |
| kL·a_i, N_L | **AIChE 1958**: `19700 sqrt(DL)(0.4 Fs + 0.17)`, × tL | 1.3 |
| Area per bubbling area, A' = aI/Ab | **Zuiderweg 1982**, 40/0.37 (spray) and 43/0.53 (froth) | 1.5 |
| kL, only to get Ha | `kL = kL·a_i hL / A'` | [INF] |
| E | **Wellek 1978** with n = 1.35, on Ha/tanh(Ha) and Einf (film) | 2 |
| Properties | D_CO2 and He (water) + eta^-0.8; Snijder; Fuller; D_H2S = D_CO2; Weiland 1998 viscosity and density | 3 |
| Efficiency | `1/N_OG = 1/N_G + lambda/(E N_L)`, `E_OG = 1 - exp(-N_OG)`, `E_MV = E_OG` | 1.1, 1.6 |

Why AIChE and not Chan-Fair for N_G [INF]: it needs no flooding velocity, stays positive, and rises at turndown. Chan-Fair fits its own data bank better (6.3 % against 22.9 %); use it as a check between about 0.3 and 0.9 of flooding.
AIChE's N_G also turns negative at a very high F-factor (Fs about 13 at the weir load of the examples; 3.3 with no weir and no liquid). Limit Fs to its flooding value.

**lambda is the physical one**: `lambda = (He/RT)(QV/QL)`, He in Pa m3/mol of the *molecular* gas. The chemistry enters only through E and through y*.

## 6.2 Assumptions of both examples [ASSUMED]

- Downcomers 8.8 % of the section each, weir 0.7 D: Ab = 2.59 m2, Wl = 1.40 m. Hole area 10 % of Ab.
- Unloaded amine. T = 318.15 K. He of water used for the solution. Ideal gas.
- eta_water = 0.594 mPa s and water density 990.2 kg/m3 (standard property formulas, [RECALLED]). Viscosity ratio and density from Weiland 1998: 45 % MDEA 5.60 and 1027 kg/m3; 30 % MEA 2.44 and 1000 kg/m3.
- Gas viscosity 9.2e-6 (hydrogen) and 1.2e-5 Pa s (methane + CO2). sigma 0.050 (MDEA) and 0.060 N/m (MEA).
- Flooding at Ks = 0.09 m/s, used only for the Chan-Fair check.

## 6.3 Example 1: 1 kmol/s H2 with 1 % H2S, 50 bar, 45 C, 30 kg/s of 45 wt% MDEA

Hydraulics

| Quantity | Arithmetic | Value |
|---|---|---|
| Gas flow, density | 1000 × 8.3145 × 318.15/50e5; 50e5 × 0.002337/(8.3145 × 318.15) | 0.529 m3/s; 4.417 kg/m3 |
| us, Fs, Ks | 0.529/2.59; 0.2043 sqrt(4.417); 0.2043 sqrt(4.417/1022.4) | 0.2043 m/s; 0.429; 0.01343 m/s |
| alpha_e | exp(-12.55 × 0.01343^0.91) | 0.780 |
| QL; C; hL | 30/1026.8; 0.50 + 0.438 e^-6.89; 0.780 [0.05 + 0.5004 (0.02922/(0.780 × 1.4))^0.67] | 0.02922 m3/s; 0.5004; 0.0735 m |
| hf, tL | 0.0735/0.780; 0.0735 × 2.59/0.02922 | 0.094 m; **6.5 s** |
| FP; 3 Wl hL/Ab | (30/2.337) sqrt(4.417/1026.8); 3 × 1.4 × 0.0735/2.59 | 0.842; 0.119: froth |
| A' | (43/0.10^0.3)[0.2043² × 4.417 × 0.0735 × 0.842/0.050]^0.53 | **39.2 m2/m2** (416 m2/m3 of froth) |

Transfer units

| Quantity | Arithmetic | Value |
|---|---|---|
| D(H2S in H2); Sc | Fuller; 9.2e-6/(4.417 × 1.497e-6) | 1.497e-6 m2/s; 1.391 |
| **N_G** | (0.776 + 0.2285 - 0.1022 + 2.187)/1.179 | **2.62** |
| N_G, Chan-Fair | f = 0.149, outside its useful range | 0.62 |
| D_CO2 in solution | 3.010e-9 × 5.60^-0.8 | 7.59e-10 m2/s |
| kL·a_i; **N_L** | 19700 × 2.755e-5 × (0.1717 + 0.17); × 6.52 | 0.1854 s^-1; **1.21** |
| kL | 0.1854 × 0.0735/39.2 | 3.48e-4 m/s (Zuiderweg's own: 1.08e-4) |

**H2S** (D = 7.74e-10, kL = 3.51e-4; C_MDEA = 3877 mol/m3; D_MDEA = 4.75e-10)

- CA,i at most 0.01 × 50e5/1557 = 32.1 mol/m3.
- Irreversible Einf = 1 + 4.75e-10 × 3877/(7.74e-10 × 32.1) = **75.2**.
- E N_L/lambda = 75.2 × 3.51e-4 × 39.2 × 1.699/0.2043 = 8.61 (RT/He = 1.699).
- N_OG = 1/(1/2.62 + 1/8.61) = 2.01. **E_OG = 0.87** (0.44 with the Chan-Fair N_G). The gas film holds 77 % of the resistance.
- With the reversible form and an *illustrative* K = 40: psi = 1680, Einf = 33, E_OG = 0.79. With K = 10: Einf = 19.5, E_OG = 0.70. Take K from the mod's equilibrium law.

**CO2, as 1 % in the same gas** (D in H2 = 1.502e-6, so N_G is the same, 2.62)

- k2 = 1.62e5 exp(-5134/318.15) = 0.0159 m3/(mol s). k1 = 61.6 s^-1.
- **Ha** = sqrt(61.6 × 7.59e-10)/3.48e-4 = **0.622**. Einf = 223.
- **E** = Ha/tanh(Ha) = **1.126** (Wellek 1.126, DeCoursey 1.178).
- lambda = (4571.5/2645.3)(0.529/0.02922) = 31.3. E N_L/lambda = 0.0435.
- N_OG = 0.0428. **E_OG = 0.042**.

## 6.4 Example 2: 10 % CO2 in methane, 2 bar, 45 C, 30 kg/s of 30 wt% MEA

**At 1 kmol/s the tray floods:** us = 5.11 m/s, Fs = 6.1, Ks = 0.193 m/s against about 0.09. No correlation applies; Chan-Fair gives a negative kG·a. The example uses **0.25 kmol/s**, about 54 % of flooding.

| Quantity | Value |
|---|---|
| QV; rhoV; us; Fs; Ks | 3.307 m3/s; 1.424 kg/m3; 1.277 m/s; 1.524; 0.0482 m/s |
| alpha_e; hL; hf; tL | 0.452; 0.0519 m; 0.115 m; **4.5 s** |
| FP; regime; A' | 0.240 > 0.084; froth; **58.3 m2/m2** (508 m2/m3 of froth) |
| D(CO2 in CH4); Sc | 1.008e-5 m2/s; 0.836 |
| **N_G** | (0.776 + 0.2285 - 0.3627 + 2.246)/0.914 = **3.16** (Chan-Fair 2.08) |
| D_CO2 in solution | 3.010e-9 × 2.44^-0.8 = 1.475e-9 m2/s |
| kL·a_i; **N_L**; kL | 0.590 s^-1; **2.64**; 5.25e-4 m/s (Zuiderweg's own: 1.33e-4) |
| k2; C_MEA; D_MEA | 18.7 m3/(mol s); 4911 mol/m3; 1.168e-9 m2/s |
| **Ha** | sqrt(18.7 × 4911 × 1.475e-9)/5.25e-4 = **22.2** |
| Einf (nu = 2, CA,i = 4.375 mol/m3) | 1 + 1.168e-9 × 4911/(2 × 1.475e-9 × 4.375) = 445 |
| **E** | Wellek **21.9**, DeCoursey 21.7, Ha/tanh(Ha) 22.2 |
| lambda; E N_L/lambda | 190.5; 0.304 |
| N_OG; **E_OG (CO2)** | 0.277; **0.24** |

Free MEA is consumed by loading. With kL and viscosity held constant [INF]:

| Free MEA, fraction of total | 1.0 | 0.6 | 0.3 | 0.2 |
|---|---|---|---|---|
| E_OG (CO2) | 0.24 | 0.20 | 0.14 | 0.12 |

H2S in this gas would see the same N_G, so the gas-film limit is 1 - exp(-3.16) = 0.96. Not worked further: the example gas has no H2S.

## 6.5 How the results compare with section 4

| | Calculated | Reported |
|---|---|---|
| CO2 in MDEA | 0.042 | 0.05, 0.08; 0.015-0.036 from the Weiland slip table |
| CO2 in MEA | 0.24 fresh, 0.12-0.20 loaded | 0.10-0.20 |
| H2S in MDEA | 0.87 (0.70-0.79 reversible) | 0.50-0.56 |

- **CO2 agrees without tuning.** Its N_G hardly matters.
- **H2S is high.** Known causes in the sources: the reaction is reversible, and Einf falls with loading. Not covered by the sources: entrainment and maldistribution. AIChE's own average error is 22.9 %, on distillation data.
- **If H2S must match about 0.55, one constant factor on N_G is the smallest change.** With the irreversible Einf, E_OG = 0.55 needs N_OG = 0.80, so N_G = 0.88, a factor of 0.34. This is a fit to one plant, not a law, so it is the owner's choice. [INF]
- **kL from kL·a_i/A' is 3 to 4 times Zuiderweg's own kL**, so the choice of kL is a real uncertainty [INF]:

| kL used | MDEA: Ha, E, E·kL (m/s), E_OG | MEA: Ha, E, E_OG |
|---|---|---|
| from kL·a_i/A' (recommended) | 0.62, 1.13, 3.9e-4, **0.042** | 22.2, 21.9, **0.24** |
| Zuiderweg, 2.6e-5 muL^-0.25 | 2.00, 2.07, 2.2e-4, **0.024** | 87, 81, **0.23** |

Both MDEA values lie inside the reported range.

## 7. Recalled, not read

| Item | Where it should be |
|---|---|
| Fuller's cube roots | Fuller, Schettler, Giddings, Ind. Eng. Chem. 58(5), 18 (1966). A search summary of a University of Michigan page confirmed the equation, but not the exponent |
| LeBas volume of H2S, 32.9 cm3/mol | Standard property handbooks |
| Water viscosity and density formulas in 6.2 | Any steam table; the mod has its own |
| Zuiderweg's stated range for kV | Zuiderweg 1982 |

## 8. To fetch, in order of need

| Paper | DOI | DOI seen in a search result? |
|---|---|---|
| Chan and Fair, Ind. Eng. Chem. Process Des. Dev. 23, 814 (1984) | 10.1021/i200027a032 | yes |
| Zuiderweg, Chem. Eng. Sci. 37, 1441 (1982) | 10.1016/0009-2509(82)80001-8 | yes |
| Wang, Xu, Otto, Mather, Chem. Eng. J. 48, 31 (1992): N2O solubility in amines | - | no |
| Versteeg and van Swaaij, J. Chem. Eng. Data 33, 29 (1988): CO2 and N2O solubility and diffusivity | 10.1021/je00051a011 | no, unconfirmed |
| Pacheco and Rochelle, Ind. Eng. Chem. Res. 37, 4107 (1998): selective H2S removal with MDEA | - | no |
| Tamimi, Rinker, Sandall, J. Chem. Eng. Data 39, 330 (1994): H2S diffusivity in water, 293-368 K | 10.1021/je00014a031 | yes |
| Scheffe and Weiland, Ind. Eng. Chem. Res. 26, 228 (1987): valve trays | - | no |
| DeCoursey, Chem. Eng. Sci. 29, 1867 (1974) | - | no; formula confirmed in two reprints |
| Wellek, Brunson, Law, Can. J. Chem. Eng. 56, 181 (1978) | 10.1002/cjce.5450560205 | yes; formula confirmed in a reprint |
| AIChE, *Bubble Tray Design Manual* (1958) | none | - |
| Pacheco, Ph.D. dissertation, UT Austin (1998) | none | not found online |
