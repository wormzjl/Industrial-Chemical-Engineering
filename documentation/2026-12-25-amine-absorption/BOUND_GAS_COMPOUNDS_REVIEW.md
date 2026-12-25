# Bound gas as non-volatile compounds: kernel measurement

2026-12-25, branch `claude/amine-kernel-probe-5b4aa4`. Measured with `tools/amine-absorption/probe/AmineProbe.java` on the mod's
own classes (plain `javac`, no Gradle, no file of `src/main` changed). TP answers only; no PH or UV request was measured.

**Section 8 holds what was built (K1): form H with a corrected MDEA record and an enthalpy offset, in the bundled catalog.**
Sections 1 to 6 measure the records before that, with MDEA's old acentric factor; the generated records of forms A, B, C1, C2 and I
are at commit `690422d2e`.

## 1. Summary

**Verdict.** Inside the brief's limits no candidate passes: A, B and C (two steps) all fail. A form outside those limits, **H**,
passes P1 to P4 and P6 for all three amines and P5 for MEA and DEA. It misses P5 for MDEA by 0.29 K, and it leaves one hole in the engine.

| Candidate | P1 phases | P2 vapour | P3 oil | P4 answers | P5 boiling | P6 density, Cp |
|---|---|---|---|---|---|---|
| A: no groups, Tc 1.3x, ω + 0.6 | fails, MDEA | fails, MEA 4.5e-6 | fails, MEA 1.5e-2, DEA 1.0e-3 | pass | pass | fails |
| B: A with the amine's groups | fails, MEA and MDEA | fails, MEA 4.1e-6 | fails, all; MEA 1.0 | pass | pass | fails |
| C1: B, Tc 1.6x, ω about 2 | fails, MDEA | pass | fails, all; MEA 0.88 | pass | pass | fails |
| C2: C1 with one OH more | fails, MDEA | pass | fails, all; MEA 6.9e-2 | pass | pass | fails |
| **H** (section 4) | pass | pass, 1.4e-10 | pass, 1.4e-4 | pass | MEA, DEA pass; MDEA +3.29 K, limit 3 | pass |

- **Two causes lie in the water-amine pair, not in the bound compound.** The derived pair splits MDEA and water into two
  liquids from 80 °C up (121 of 1530 states; the real pair mixes fully), and its steep temperature dependence puts the unloaded
  solutions' Cp 4 to 33 % too high. A constant k_ij of -0.10 in a pair library cures both.
- **What a record has to offer:** the amine's group counts (they make the engine treat the compound as polar); a pair
  library (water-amine -0.10, water-bound -0.10, amine-bound 0, bound-bound 0, hydrocarbon-bound +0.10); a cohesion
  close to the amine's (Tc 1.8 to 2.3x with a small ω, instead of 1.2 to 1.6x with a large one). All of it is data.
- **The hole** (cause and fix: [DRY_END_REVIEW.md](DRY_END_REVIEW.md), closed since): with no aqueous liquid left the engine often had no answer. Superheated steam with 1e-2 to 1e-12 of a bound
  compound: 240, 85 and 76 of 420 states fail for MEA, DEA, MDEA. The free amines (1 failure in 1260) and two heavy crude cuts
  (0) do not do this. In the network such a state is a hold.
- **P5 for MDEA** is measured against a Step 1 value that is itself doubtful: 50 % MDEA boiled 0.06 K *below* water. An ideal
  solution would boil near 124.7 °C; H gives 123.44 °C. The main thread decides whether the line stands.
- **The amines alone** (ChemSep records, derived pairs): 30 % MEA boils at 123.73 °C at 2 bar, 30 % DEA at 121.63, 50 % MDEA at
  120.15. Amine in the vapour at 120 °C: 12 400, 137 and 80 ppm. Density at 25 °C is low by up to 1.7, 2.5 and 4.9 %.
- **MDEA's volatility is wrong at the source.** The kernel's vapour pressure is 0.001 of ChemSep's own equation 101 at 40 °C and
  0.033 at 120 °C: the record's ω (1.165) contradicts its vapour-pressure curve, which implies 0.548. Amine loss needs this settled.
- **Viscosity** is 36 to 88 % low; no law for aqueous amines exists in the mod.
- **Chosen, not measured:** every k_ij (from scans of miscibility and boiling), the bound compounds' Tc and ω, the H2S compounds'
  volume (+20 mL/mol), the homomorphs (N-butane for MEA, N-hexane for DEA and MDEA).
- **Heat of absorption in the enthalpy** (section 6): the datum is fixed at 0 for the ideal gas at 298.15 K and no record field shifts it. The acentric factor
  can: form I meets the planning values within 5.5 kJ/mol from 40 to 120 °C, but MEA + H2S then fails P2 (2.1e-8) and 8 grid states have no answer.
  An offset field in the record would do it cleanly; that is new code.
- **Cost:** the three extra compounds cost nothing on a feed without them (the same counters). A gas, oil and loaded-amine
  flash takes 170, 106, 112 kernel evaluations at 40 °C and 50 bar against 73 for water, and 263, 209, 201 against 58 at 122 °C and 2 bar.

## 2. For the plan

1. Settle the dry end before building: either bound gas is released before the last water leaves (a rule of the exchange
   site), or the engine learns to start a liquid of the bound compound. As it stands, a line of steam with entrained amine holds.
2. The records imply a heat of uptake; an exchange site must book the real heat less this one, or the records must carry it (section 6). Integral from loading 0 to 0.3, kJ/mol of gas, 40 / 120 °C:

| | Records of H, CO2 or H2S | Law of 1993, CO2 at loading 0.3 | Law of 1993, H2S at loading 0.3 |
|---|---|---|---|
| MEA 30 % | -88 / -96 | -86 / -102 | -47 / -53 |
| DEA 30 % | -34 / -44 | -67 / -60 | -40 / -48 |
| MDEA 50 % | -41 / -50 | -46 / -74 | -31 / -53 |

3. **Record fields that cannot say what is needed.** The liquid's volume in the network comes from `standard_liquid_density_kg_per_m3`
   at `standard_temperature_kelvin` and `standard_pressure_pascal`, or from a `liquid_volume_reference_points` transport record,
   which takes precedence. Either gives one constant shift per compound: no temperature slope, no dependence on
   composition. H therefore moves the amines' anchors by -2.8, -7.3 and -10.3 mL/mol so that the *solution* has its density; a pure amine
   is then too dense. The parser refuses a heat of fusion of 0 (ChemSep's blank for MDEA); the field is left out.
4. An amine with no aqueous liquid beside it lands in the oil slot: a single liquid is called aqueous only from half
   water by moles (code guide, not measured here).
5. The water-amine library also changes how much unbound gas the solution holds. Henry constant over that in water at 40 °C,
   derived / library: CO2 0.77 / 0.77 (MEA), 1.80 / 0.55 (DEA), 0.44 / 0.36 (MDEA); H2S 0.62 / 0.63, 1.09 / 0.45, 0.30 / 0.26.

## 3. Step 1: the amines alone

Group counts, as the brief expected: MEA CH2 1, OH 1, CH2NH2 1; DEA CH2 3, OH 2, CH2NH 1; MDEA CH2 4, OH 2, CH3N 1.

### Pair sources

| Pair | Source | Values |
|---|---|---|
| Water with each amine | ACTIVITY (Dortmund counts) | DEA: the fit is held to one liquid at 100 °C where the group model has two (the kernel's own notice) |
| H2S with an amine | HOMOMORPH | k_ij at 25 °C 0.055 (MEA), 0.040 (DEA, MDEA) |
| CO2 with an amine | HOMOMORPH | 0.114, 0.110 |
| Methane with an amine | HOMOMORPH | 0.020, 0.031 |
| Hydrogen with an amine | HYDROGEN | 0 |
| Propane, crude_pc06 with an amine | ACTIVITY | |
| Amine with amine | ACTIVITY | |

No pair with a free amine is MISSING. H2S and CO2 see an amine as its paraffin: no physical affinity is in the pair.

### Boiling and volatility

In this section's tables, "a / b" is a: the ChemSep records with derived pairs, b: the water-amine library (-0.10) with the anchored records that H uses.

| Solution (amine mole fraction) | °C | Bubble pressure, kPa | Amine in the vapour, ppm mol | γ water | γ amine |
|---|---|---|---|---|---|
| MEA 30% (0.1122) | 40 | 6.49 / 6.41 | 2638 / 2044 | 0.987 / 0.975 | 0.67 / 0.51 |
| MEA 30% (0.1122) | 80 | 42.27 / 41.44 | 6717 / 4179 | 0.996 / 0.979 | 0.93 / 0.57 |
| MEA 30% (0.1122) | 100 | 90.67 / 88.81 | 9426 / 5560 | 0.997 / 0.980 | 1.03 / 0.60 |
| MEA 30% (0.1122) | 120 | 177.88 / 174.24 | 12430 / 7142 | 0.996 / 0.981 | 1.11 / 0.63 |
| MEA 30% (0.1122) | 130 | 242.10 / 237.17 | 14000 / 8006 | 0.995 / 0.981 | 1.14 / 0.64 |
| MEA 15% (0.0495) | 40 | 7.01 / 6.99 | 957.9 / 661.2 | 0.997 / 0.994 | 0.59 / 0.41 |
| MEA 15% (0.0495) | 80 | 45.20 / 44.97 | 2694 / 1414 | 0.999 / 0.995 | 0.91 / 0.47 |
| MEA 15% (0.0495) | 100 | 96.74 / 96.20 | 3827 / 1916 | 0.999 / 0.995 | 1.02 / 0.51 |
| MEA 15% (0.0495) | 120 | 189.53 / 188.44 | 5056 / 2499 | 0.999 / 0.995 | 1.09 / 0.54 |
| MEA 15% (0.0495) | 130 | 257.83 / 256.32 | 5685 / 2821 | 0.998 / 0.995 | 1.12 / 0.55 |
| DEA 30% (0.0684) | 40 | 7.08 / 7.00 | 2.6 / 1.5 | 1.027 / 1.017 | 2.05 / 1.19 |
| DEA 30% (0.0684) | 80 | 45.56 / 44.88 | 27.3 / 12.8 | 1.030 / 1.015 | 2.45 / 1.13 |
| DEA 30% (0.0684) | 100 | 97.29 / 95.83 | 65.2 / 29.7 | 1.029 / 1.014 | 2.48 / 1.11 |
| DEA 30% (0.0684) | 120 | 190.04 / 187.30 | 136.7 / 62.1 | 1.027 / 1.012 | 2.46 / 1.10 |
| DEA 30% (0.0684) | 130 | 258.10 / 254.48 | 190.5 / 86.9 | 1.025 / 1.011 | 2.45 / 1.10 |
| MDEA 50% (0.1313) | 40 | 7.03 / 6.80 | 0.4 / 0.3 | 1.094 / 1.058 | 1.48 / 1.08 |
| MDEA 50% (0.1313) | 80 | 46.68 / 43.34 | 7.8 / 3.9 | 1.132 / 1.051 | 2.25 / 1.06 |
| MDEA 50% (0.1313) | 100 | 100.89 / 92.27 | 27 / 11.6 | 1.144 / 1.046 | 2.68 / 1.05 |
| MDEA 50% (0.1313) | 120 | 199.02 / 179.74 | 79.8 / 29.8 | 1.153 / 1.041 | 3.14 / 1.06 |
| MDEA 50% (0.1313) | 130 | 271.22 / 243.76 | 129.5 / 45.8 | 1.155 / 1.038 | 3.36 / 1.07 |
| MDEA 35% (0.0753) | 40 | 7.16 / 7.05 | 0.3 / 0.2 | 1.048 / 1.032 | 2.19 / 1.36 |
| MDEA 35% (0.0753) | 80 | 46.63 / 45.15 | 7.9 / 2.6 | 1.062 / 1.029 | 3.97 / 1.29 |
| MDEA 35% (0.0753) | 100 | 100.12 / 96.34 | 29.2 / 7.6 | 1.067 / 1.026 | 5.02 / 1.26 |
| MDEA 35% (0.0753) | 120 | 196.54 / 188.14 | 90.2 / 19.2 | 1.070 / 1.024 | 6.12 / 1.25 |
| MDEA 35% (0.0753) | 130 | 267.46 / 255.52 | 148.4 / 29.3 | 1.070 / 1.023 | 6.62 / 1.25 |

| Solution | 1.8 bar, °C | 2.0 bar, °C | 2.1 bar, °C |
|---|---|---|---|
| Water alone | 116.91 | 120.21 | 121.76 |
| MEA 30% | 120.37 / 121.03 | 123.73 / 124.40 | 125.31 / 125.98 |
| MEA 15% | 118.38 / 118.56 | 121.71 / 121.89 | 123.27 / 123.46 |
| DEA 30% | 118.29 / 118.74 | 121.63 / 122.09 | 123.20 / 123.66 |
| MDEA 50% | 116.88 / 120.05 | 120.15 / 123.44 | 121.69 / 125.03 |
| MDEA 35% | 117.25 / 118.60 | 120.55 / 121.95 | 122.10 / 123.52 |

Kernel vapour pressure of the pure amine over ChemSep's equation 101 at 40, 100, 120 °C and the boiling point: MEA 1.107, 1.061, 1.058, 1.044;
DEA 0.474, 0.599, 0.662, 1.039; MDEA 0.001, 0.016, 0.033, 0.243.

### Density, heat capacity, viscosity at 25 °C (Weiland's unloaded rows)

| Solution | Density, measured g/mL | error % | Cp, measured J/(g K) | error % | Viscosity, measured mPa s | error % |
|---|---|---|---|---|---|---|
| MEA 10% | 1.002 | -0.45 / +0.02 | 4.061 | +12.25 / -0.63 | 1.77 | -44.62 |
| MEA 20% | 1.007 | -0.88 / +0.05 | 3.911 | +20.95 / -0.66 | 1.72 | -36.22 |
| MEA 30% | 1.013 | -1.40 / -0.00 | 3.734 | +26.57 / -0.08 | 2.52 | -50.30 |
| MEA 40% | 1.017 | -1.70 / +0.16 | 3.634 | +25.94 / -1.69 | 3.41 | -56.95 |
| DEA 10% | 1.009 | -0.72 / -0.01 | 4.047 | +9.17 / +0.03 | 1.80 | -44.25 |
| DEA 20% | 1.021 | -1.38 / +0.04 | 3.915 | +18.48 / -0.18 | 1.97 | -41.18 |
| DEA 30% | 1.035 | -2.16 / -0.01 | 3.778 | +25.99 / -0.44 | 3.10 | -55.44 |
| DEA 40% | 1.045 | -2.47 / +0.41 | 3.566 | +33.48 / +1.17 | 5.29 | -67.49 |
| MDEA 30% | 1.027 | -3.01 / -0.42 | 3.787 | +4.39 / +0.13 | 3.27 | -64.37 |
| MDEA 40% | 1.035 | -3.67 / -0.21 | 3.585 | +6.47 / +1.71 | 5.40 | -75.28 |
| MDEA 50% | 1.044 | -4.32 / +0.02 | 3.407 | +7.21 / +2.50 | 9.66 | -83.53 |
| MDEA 60% | 1.053 | -4.85 / +0.39 | 3.174 | +9.12 / +4.90 | 17.44 | -88.44 |

Density at 40 °C against Weiland's correlation (the paper prints no measured row): MEA 30 % -1.03 / +0.40 %, MEA 15 % -0.56 / +0.16, DEA 30 %
-2.00 / +0.16, MDEA 50 % -4.06 / +0.32, MDEA 35 % -3.16 / -0.10.

### Two liquids, and the term that makes them

Amine mole fraction 0.01 to 0.99, 0 to 140 °C, 2 and 50 bar, 1530 states per amine, every one answered. Derived pairs: MEA 0 and DEA 0 split, **MDEA 121**
(80 to 140 °C, mole fraction about 0.02 to 0.28). Library: 0, 0, 0.

The term is the Dortmund model's own amine-water energy, positive and growing with temperature: ln γ of 2 % MDEA in water goes from 1.23 at 25 °C to 2.93 at 120 °C, and
ln(xγ) falls with x from 80 °C (DEA from 100 °C).

| Water-amine pair | Split states of 192 (MEA, DEA, MDEA) | Cp of the main solution, J/(g K) (measured 3.734, 3.778, 3.407) | Boils at 2 bar, °C |
|---|---|---|---|
| Derived | 0, 0, 21 | 4.726, 4.760, 3.653 | 123.73, 121.63, 120.15 |
| k_ij 0 | 26, 109, 115 | 3.685, 3.709, 3.427 | 121.57, 119.97, 117.40 |
| k_ij -0.05 | 0, 37, 55 | 3.708, 3.735, 3.459 | 123.10, 121.04, 120.44 |
| **k_ij -0.10** | 0, 0, 0 | 3.731, 3.761, 3.492 | 124.40, 122.09, 123.44 |
| k_ij -0.15 | 0, 0, 0 | 3.754, 3.788, 3.525 | 125.58, 123.13, 126.41 |

Other group counts do not cure it: MDEA as CH2 3, CH3 1, OH 2, CH2NH2 1 gives one liquid but keeps a Cp excess of 0.18 J/(g K).

## 4. Step 2: the bound compounds

Common to all: ideal-gas Cp the amine's plus the gas's, volume at 25 °C the amine's plus 2.0 / 2.5 / 6.7 mL/mol (CO2) or 20 (H2S, an estimate), Pc and viscosity the amine's.
Cases: i liquid alone, ii hydrogen, iii hydrogen, methane and propane, iv the gas of iii and 0.2 mol of crude_pc06. 192 states per solution. Points: 40 °C at 2, 50 and 150 bar,
100 °C 2.5 bar, 122 °C 2 bar, 130 °C 1.5 bar.

### Why each step was taken

- **A** (the control) did not split MEA or DEA: its pairs are MISSING, not repulsive. It fails on volatility and oil. MDEA's three failures are at loading 0 and 0.1.
- **B** gains nothing on P2 (the same Tc and ω). With the amine's groups the hydrocarbon pair becomes ACTIVITY, and oil takes the compound where water has boiled off.
- **C1**, driven by P2: Tc 1.6x and ω + 1.4 / 1.0 / 0.8 (about 2) bring the vapour to 3e-15 or less.
- **C2**, driven by P3: one OH more brings the oil share down 13-fold for MEA, not enough. The implied heat of uptake is by then about -200 to -240 kJ/mol. No setting in the
  brief's range touches MDEA's split or the Cp error, which are there at loading 0.

Boiling rise from loading 0 to 0.5: A +0.40, +0.61, +1.44 K (MEA, DEA, MDEA); B +0.19, +0.16, -0.06; C1 -0.05, +0.12, -0.10; C2 -0.20, +0.02, -0.04.

### H, and the steps to it

Steps, with the library named in section 1: D (one OH more, a stronger water pair) salted the free amine out; E (amine's groups, water-bound 0) split and leaked; F (no groups) passed the phases but
missed P2 for MEA by 3x and P6. G gave the bound compound the amine's own cohesion √a/b. With the attraction density e = (δw - δa)² + 2 k_wa δw δa of water and amine, δ = √a/b, a bound compound
of cohesion δb mixes like the amine at k_wb = (e - (δw - δb)²) / (2 δw δb); with δb = δa this is k_wa itself, which is why -0.10 works for both. G had no group counts, so the engine
took the compound for a non-polar one and started its *oil* slot with it: on 18 468 states (40 to 130 °C, 1.5 to 150 bar, cases i to iv) 92 had no answer. H is G with the amine's counts: 1.

| H | MEA | DEA | MDEA |
|---|---|---|---|
| Tc over the amine's | 2.3 | 1.9 | 1.8 |
| ω | 0.40 | 0.55 | 0.70 |
| Ideal-gas Cp | the amine's alone | amine + gas | amine + gas |
| Volume, correction beyond the common rule, mL/mol | -4 | -8 | -10 |
| Volume anchor of the free amine moved by, mL/mol | -2.8 | -7.3 | -10.3 |

Outside the brief's limits: the Tc factor, the pair library, MEA's Cp, the volume corrections and the moved anchors.

H, worst case per solution (H2S alone gives the same figures as CO2 alone):

| Solution | Loading CO2+H2S | States | Lines broken | Largest bound fraction in a vapour | Largest share of a bound compound in the oil | Boiling point at 2 bar, rise |
|---|---|---|---|---|---|---|
| MEA | 0.00+0.00 | 24 | 0 | 0 | 0 | - |
| MEA | 0.10+0.00 | 24 | 0 | 1.2e-10 (iv, 130 °C 1.5 bar) | 3.9e-5 (130 °C 1.5 bar) | +0.52 K |
| MEA | 0.30+0.00 | 24 | 0 | 1.3e-10 (iv, 130 °C 1.5 bar) | 1.4e-5 (130 °C 1.5 bar) | +1.61 K |
| MEA | 0.50+0.00 | 24 | 0 | 1.4e-10 (iv, 130 °C 1.5 bar) | 8.7e-6 (130 °C 1.5 bar) | +2.74 K |
| MEA | 0.25+0.25 | 24 | 0 | 7.0e-11 (iv, 130 °C 1.5 bar) | 8.7e-6 (130 °C 1.5 bar) | +2.74 K |
| DEA | 0.00+0.00 | 24 | 0 | 0 | 0 | - |
| DEA | 0.10+0.00 | 24 | 0 | 2.3e-11 (iv, 130 °C 1.5 bar) | 1.4e-4 (130 °C 1.5 bar) | +0.11 K |
| DEA | 0.30+0.00 | 24 | 0 | 6.2e-11 (iv, 130 °C 1.5 bar) | 1.3e-4 (130 °C 1.5 bar) | +0.36 K |
| DEA | 0.50+0.00 | 24 | 0 | 1.0e-10 (iv, 130 °C 1.5 bar) | 1.2e-4 (130 °C 1.5 bar) | +0.64 K |
| DEA | 0.25+0.25 | 24 | 0 | 5.0e-11 (iv, 130 °C 1.5 bar) | 1.2e-4 (130 °C 1.5 bar) | +0.64 K |
| MDEA | 0.00+0.00 | 24 | 0 | 0 | 0 | - |
| MDEA | 0.10+0.00 | 24 | 0 | 5.7e-12 (iv, 130 °C 1.5 bar) | 6.0e-5 (130 °C 1.5 bar) | +0.38 K |
| MDEA | 0.30+0.00 | 24 | 0 | 1.5e-11 (iv, 130 °C 1.5 bar) | 5.2e-5 (130 °C 1.5 bar) | +1.15 K |
| MDEA | 0.50+0.00 | 24 | 0 | 2.5e-11 (iv, 130 °C 1.5 bar) | 4.8e-5 (130 °C 1.5 bar) | +1.90 K |
| MDEA | 0.25+0.25 | 24 | 0 | 1.2e-11 (iv, 130 °C 1.5 bar) | 4.8e-5 (130 °C 1.5 bar) | +1.90 K |

Every answer has exactly the expected phases; where MEA at loading 0 is above its dew point (130 °C 1.5 bar, cases ii to iv) the aqueous liquid is absent.
Wider miscibility scan (5 to 70 mass %, loading 0 to 1, 0 to 140 °C, 50 bar, 832 states each): 0 splits for all three.
With free CO2 and H2S in the gas as well (5 % each, 48 states each): no failure.

How far the two chosen k_ij may move (t2 and the wider scan):

| Change | Effect |
|---|---|
| Water-amine -0.08 | MDEA splits in 25 of 832 states; 2 MEA states without an answer; MDEA boils at 122.24 °C, inside P5 |
| Water-amine -0.12 | MDEA Cp +5.30 % (over the limit), boils at 124.63 °C |
| Water-bound -0.085 | DEA splits in 57, MDEA in 111 of 832; 2 MEA states without an answer |
| Water-bound -0.115 | 2 DEA states without an answer |
| Water-bound -0.13 | nothing in t2 or the scan; boiling rise to loading 0.5 of 3.68, 1.35, 3.61 K |
| H's records without the library | fails P1, P3, P6 |

On the 18 468 states each of these forms left 1 to 3 without an answer; H leaves 1 (MEA alone, loading 0.05, 130 °C 1.5 bar).

### Where H has no answer

All failures are `UNSTABLE_PRODUCT` ("not stable, after a reseed"): the engine converges on phases without the bound compound's liquid, its audit finds that liquid, and each new start (one per
slot, up to three) loses it again. The product's tangent-plane distance is as low as -1e7: a missing phase, not rounding. The cause in the code is traced in [DRY_END_REVIEW.md](DRY_END_REVIEW.md).

| States | MEA | DEA | MDEA |
|---|---|---|---|
| Superheated steam, 1 to 40 K above water's boiling point, 1 to 5 bar, 1e-2 to 1e-12 of the bound CO2 compound | 240 of 420 | 85 | 76 |
| The same with the free amine | 0 | 1 | 0 |
| The same with crude_pc09, with crude_pc12 | 0, 0 | 0, 0 | 0, 0 |
| The main solution at 100 to 140 °C, 1.0 to 2.5 bar, loading 0.001 | 229 of 656 | 19 | 0 |
| The same at loading 0.1 | 112 | 0 | 0 |
| The same at loading 0.5 | 0 | 0 | 0 |
| A trace (1e-2 to 1e-14) in the gas, in the gas with 2 % water, in the cut, 40 to 130 °C | 0 of 3900 | 0 | 0 |
| A trace in water, over its whole range | 54 of 1300 | 27 | 27 |
| A trace in the cut with 5 % water; with gas, cut and water | 24; 13 of 1300 | 5; 0 | 5; 0 |

The trace failures lie at 120 °C 1.5 bar and 130 °C 1.5 and 2.5 bar only, above water's boiling point.
MDEA boils dry above the scanned range, so its zero is no evidence that it is immune.

### P6, all candidates

Limits 2 % (density) and 5 % (Cp); the three rows flagged as misprints are left out.

| Candidate | Property | Solution | Rows | Mean error % | Worst row, error % | At | Rows over the limit |
|---|---|---|---|---|---|---|---|
| A | Density | MEA | 43 | -1.17 | -1.79 | 40%, loading 0.05 (1.0135 against 1.0320) | 0 |
| A | Cp | MEA | 24 | +23.80 | +36.84 | 40%, loading 0.40 (4.3283 against 3.1630) | 24 |
| A | Density | DEA | 43 | -1.74 | -2.50 | 40%, loading 0.10 (1.0355 against 1.0620) | 17 |
| A | Cp | DEA | 38 | +20.65 | +33.48 | 40%, loading 0.00 (4.7598 against 3.5660) | 38 |
| A | Density | MDEA | 44 | -3.66 | -4.85 | 60%, loading 0.00 (1.0019 against 1.0530) | 44 |
| A | Cp | MDEA | 39 | +11.39 | +20.11 | 60%, loading 0.64 (3.4220 against 2.8490) | 37 |
| B | Density | MEA | 43 | -1.13 | -1.78 | 40%, loading 0.05 (1.0137 against 1.0320) | 0 |
| B | Cp | MEA | 24 | +25.71 | +38.04 | 40%, loading 0.50 (4.2916 against 3.1090) | 24 |
| B | Density | DEA | 43 | -1.72 | -2.48 | 40%, loading 0.10 (1.0357 against 1.0620) | 17 |
| B | Cp | DEA | 38 | +28.25 | +44.26 | 40%, loading 0.50 (4.7290 against 3.2780) | 38 |
| B | Density | MDEA | 44 | -3.61 | -4.85 | 60%, loading 0.00 (1.0019 against 1.0530) | 44 |
| B | Cp | MDEA | 39 | +12.87 | +26.15 | 60%, loading 0.64 (3.5941 against 2.8490) | 38 |
| C1 | Density | MEA | 43 | -0.64 | -1.70 | 40%, loading 0.00 (0.9997 against 1.0170) | 0 |
| C1 | Cp | MEA | 24 | +24.96 | +40.14 | 40%, loading 0.50 (4.3571 against 3.1090) | 24 |
| C1 | Density | DEA | 43 | -1.49 | -2.47 | 40%, loading 0.00 (1.0191 against 1.0450) | 6 |
| C1 | Cp | DEA | 38 | +26.88 | +39.63 | 40%, loading 0.50 (4.5771 against 3.2780) | 38 |
| C1 | Density | MDEA | 44 | -3.35 | -4.85 | 60%, loading 0.00 (1.0019 against 1.0530) | 41 |
| C1 | Cp | MDEA | 39 | +13.34 | +29.06 | 60%, loading 0.64 (3.6769 against 2.8490) | 38 |
| C2 | Density | MEA | 43 | -0.65 | -1.70 | 40%, loading 0.00 (0.9997 against 1.0170) | 0 |
| C2 | Cp | MEA | 24 | +25.34 | +40.55 | 40%, loading 0.50 (4.3697 against 3.1090) | 24 |
| C2 | Density | DEA | 43 | -1.49 | -2.47 | 40%, loading 0.00 (1.0191 against 1.0450) | 6 |
| C2 | Cp | DEA | 38 | +26.92 | +39.61 | 40%, loading 0.50 (4.5764 against 3.2780) | 38 |
| C2 | Density | MDEA | 44 | -3.34 | -4.85 | 60%, loading 0.00 (1.0019 against 1.0530) | 41 |
| C2 | Cp | MDEA | 39 | +14.93 | +33.13 | 60%, loading 0.64 (3.7929 against 2.8490) | 38 |
| H | Density | MEA | 43 | -0.03 | +0.89 | 40%, loading 0.50 (1.1572 against 1.1470) | 0 |
| H | Cp | MEA | 24 | -0.79 | -2.92 | 40%, loading 0.50 (3.0182 against 3.1090) | 0 |
| H | Density | DEA | 43 | -0.25 | -0.88 | 20%, loading 0.45 (1.0526 against 1.0620) | 0 |
| H | Cp | DEA | 38 | -0.27 | -2.20 | 40%, loading 0.50 (3.2057 against 3.2780) | 0 |
| H | Density | MDEA | 44 | -0.32 | -1.69 | 40%, loading 0.50 (1.0863 against 1.1050) | 0 |
| H | Cp | MDEA | 39 | +0.88 | +4.90 | 60%, loading 0.00 (3.3295 against 3.1740) | 0 |

### Failures in full

A state may break more than one line. P1 shows the phases found, P2 the largest bound mole fraction in the vapour, P3 the share in the oil.

**Candidate A**

| Solution | Line | Case | Point | Loading CO2+H2S: value |
|---|---|---|---|---|
| DEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.0e-3; 0.00+0.10: 1.0e-3 |
| MDEA | P1 | i | 100 °C 2.5 bar | 0.00+0.00: 0 gas, 2 aqueous, 0 oil; 0.10+0.00: 0 gas, 2 aqueous, 0 oil; 0.00+0.10: 0 gas, 2 aqueous, 0 oil |
| MEA | P2 | i | 130 °C 1.5 bar | 0.10+0.00: 1.6e-6; 0.30+0.00: 2.2e-6; 0.50+0.00: 2.5e-6; 0.00+0.10: 1.6e-6; 0.00+0.30: 2.2e-6; 0.00+0.50: 2.5e-6; 0.25+0.25: 1.3e-6 |
| MEA | P2 | ii | 100 °C 2.5 bar | 0.10+0.00: 1.2e-8; 0.30+0.00: 2.5e-8; 0.50+0.00: 3.3e-8; 0.00+0.10: 1.2e-8; 0.00+0.30: 2.5e-8; 0.00+0.50: 3.3e-8; 0.25+0.25: 1.6e-8 |
| MEA | P2 | ii | 122 °C 2.0 bar | 0.10+0.00: 8.5e-7; 0.30+0.00: 1.1e-6; 0.50+0.00: 1.2e-6; 0.00+0.10: 8.5e-7; 0.00+0.30: 1.1e-6; 0.00+0.50: 1.2e-6; 0.25+0.25: 5.9e-7 |
| MEA | P2 | ii | 130 °C 1.5 bar | 0.10+0.00: 4.1e-6; 0.30+0.00: 4.3e-6; 0.50+0.00: 4.5e-6; 0.00+0.10: 4.1e-6; 0.00+0.30: 4.3e-6; 0.00+0.50: 4.5e-6; 0.25+0.25: 2.2e-6 |
| MEA | P2 | iii | 100 °C 2.5 bar | 0.10+0.00: 1.2e-8; 0.30+0.00: 2.5e-8; 0.50+0.00: 3.3e-8; 0.00+0.10: 1.2e-8; 0.00+0.30: 2.5e-8; 0.00+0.50: 3.3e-8; 0.25+0.25: 1.6e-8 |
| MEA | P2 | iii | 122 °C 2.0 bar | 0.10+0.00: 8.5e-7; 0.30+0.00: 1.1e-6; 0.50+0.00: 1.2e-6; 0.00+0.10: 8.5e-7; 0.00+0.30: 1.1e-6; 0.00+0.50: 1.2e-6; 0.25+0.25: 5.9e-7 |
| MEA | P2 | iii | 130 °C 1.5 bar | 0.10+0.00: 4.2e-6; 0.30+0.00: 4.3e-6; 0.50+0.00: 4.5e-6; 0.00+0.10: 4.2e-6; 0.00+0.30: 4.3e-6; 0.00+0.50: 4.5e-6; 0.25+0.25: 2.2e-6 |
| MEA | P2 | iv | 100 °C 2.5 bar | 0.10+0.00: 1.2e-8; 0.30+0.00: 2.5e-8; 0.50+0.00: 3.3e-8; 0.00+0.10: 1.2e-8; 0.00+0.30: 2.5e-8; 0.00+0.50: 3.3e-8; 0.25+0.25: 1.6e-8 |
| MEA | P2 | iv | 122 °C 2.0 bar | 0.10+0.00: 9.1e-7; 0.30+0.00: 1.1e-6; 0.50+0.00: 1.2e-6; 0.00+0.10: 9.1e-7; 0.00+0.30: 1.1e-6; 0.00+0.50: 1.2e-6; 0.25+0.25: 6.0e-7 |
| MEA | P2 | iv | 130 °C 1.5 bar | 0.10+0.00: 4.2e-6; 0.30+0.00: 4.4e-6; 0.50+0.00: 4.5e-6; 0.00+0.10: 4.2e-6; 0.00+0.30: 4.4e-6; 0.00+0.50: 4.5e-6; 0.25+0.25: 2.3e-6 |
| MEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 7.2e-3; 0.30+0.00: 2.7e-3; 0.50+0.00: 1.8e-3; 0.00+0.10: 7.2e-3; 0.00+0.30: 2.7e-3; 0.00+0.50: 1.8e-3; 0.25+0.25: 1.8e-3 |
| MEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.5e-2; 0.30+0.00: 5.2e-3; 0.50+0.00: 3.2e-3; 0.00+0.10: 1.5e-2; 0.00+0.30: 5.2e-3; 0.00+0.50: 3.2e-3; 0.25+0.25: 3.2e-3 |

**Candidate B**

| Solution | Line | Case | Point | Loading CO2+H2S: value |
|---|---|---|---|---|
| DEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 2.4e-3; 0.30+0.00: 2.6e-3; 0.50+0.00: 2.6e-3; 0.00+0.10: 2.4e-3; 0.00+0.30: 2.6e-3; 0.00+0.50: 2.6e-3; 0.25+0.25: 2.6e-3 |
| DEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 1.2e-2; 0.30+0.00: 1.2e-2; 0.50+0.00: 1.2e-2; 0.00+0.10: 1.2e-2; 0.00+0.30: 1.2e-2; 0.00+0.50: 1.2e-2; 0.25+0.25: 1.2e-2 |
| DEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.9e-2; 0.30+0.00: 1.9e-2; 0.50+0.00: 1.8e-2; 0.00+0.10: 1.9e-2; 0.00+0.30: 1.9e-2; 0.00+0.50: 1.8e-2; 0.25+0.25: 1.8e-2 |
| MDEA | P1 | i | 100 °C 2.5 bar | 0.00+0.00: 0 gas, 2 aqueous, 0 oil; 0.10+0.00: 0 gas, 2 aqueous, 0 oil; 0.30+0.00: 0 gas, 2 aqueous, 0 oil; 0.50+0.00: 0 gas, 2 aqueous, 0 oil; 0.00+0.10: 0 gas, 2 aqueous, 0 oil; 0.00+0.30: 0 gas, 2 aqueous, 0 oil; 0.00+0.50: 0 gas, 2 aqueous, 0 oil; 0.25+0.25: 0 gas, 2 aqueous, 0 oil |
| MDEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 2.2e-3; 0.30+0.00: 2.3e-3; 0.50+0.00: 2.4e-3; 0.00+0.10: 2.2e-3; 0.00+0.30: 2.3e-3; 0.00+0.50: 2.4e-3; 0.25+0.25: 2.4e-3 |
| MDEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 1.3e-2; 0.30+0.00: 1.3e-2; 0.50+0.00: 1.3e-2; 0.00+0.10: 1.3e-2; 0.00+0.30: 1.3e-2; 0.00+0.50: 1.3e-2; 0.25+0.25: 1.3e-2 |
| MDEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 2.1e-2; 0.30+0.00: 2.1e-2; 0.50+0.00: 2.1e-2; 0.00+0.10: 2.1e-2; 0.00+0.30: 2.1e-2; 0.00+0.50: 2.1e-2; 0.25+0.25: 2.1e-2 |
| MEA | P1 | iv | 130 °C 1.5 bar | 0.10+0.00: 1 gas, 0 aqueous, 1 oil; 0.00+0.10: 1 gas, 0 aqueous, 1 oil |
| MEA | P2 | i | 130 °C 1.5 bar | 0.10+0.00: 7.7e-7; 0.30+0.00: 1.5e-6; 0.50+0.00: 2.0e-6; 0.00+0.10: 7.7e-7; 0.00+0.30: 1.5e-6; 0.00+0.50: 2.0e-6; 0.25+0.25: 1.0e-6 |
| MEA | P2 | ii | 100 °C 2.5 bar | 0.10+0.00: 4.5e-9; 0.30+0.00: 1.4e-8; 0.50+0.00: 2.3e-8; 0.00+0.10: 4.5e-9; 0.00+0.30: 1.4e-8; 0.00+0.50: 2.3e-8; 0.25+0.25: 1.1e-8 |
| MEA | P2 | ii | 122 °C 2.0 bar | 0.10+0.00: 4.6e-7; 0.30+0.00: 7.7e-7; 0.50+0.00: 9.9e-7; 0.00+0.10: 4.6e-7; 0.00+0.30: 7.7e-7; 0.00+0.50: 9.9e-7; 0.25+0.25: 4.9e-7 |
| MEA | P2 | ii | 130 °C 1.5 bar | 0.10+0.00: 3.2e-6; 0.30+0.00: 3.7e-6; 0.50+0.00: 4.1e-6; 0.00+0.10: 3.2e-6; 0.00+0.30: 3.7e-6; 0.00+0.50: 4.1e-6; 0.25+0.25: 2.0e-6 |
| MEA | P2 | iii | 100 °C 2.5 bar | 0.10+0.00: 4.6e-9; 0.30+0.00: 1.4e-8; 0.50+0.00: 2.3e-8; 0.00+0.10: 4.6e-9; 0.00+0.30: 1.4e-8; 0.00+0.50: 2.3e-8; 0.25+0.25: 1.1e-8 |
| MEA | P2 | iii | 122 °C 2.0 bar | 0.10+0.00: 4.6e-7; 0.30+0.00: 7.7e-7; 0.50+0.00: 9.9e-7; 0.00+0.10: 4.6e-7; 0.00+0.30: 7.7e-7; 0.00+0.50: 9.9e-7; 0.25+0.25: 4.9e-7 |
| MEA | P2 | iii | 130 °C 1.5 bar | 0.10+0.00: 3.2e-6; 0.30+0.00: 3.7e-6; 0.50+0.00: 4.1e-6; 0.00+0.10: 3.2e-6; 0.00+0.30: 3.7e-6; 0.00+0.50: 4.1e-6; 0.25+0.25: 2.0e-6 |
| MEA | P2 | iv | 100 °C 2.5 bar | 0.10+0.00: 4.5e-9; 0.30+0.00: 1.4e-8; 0.50+0.00: 2.3e-8; 0.00+0.10: 4.5e-9; 0.00+0.30: 1.4e-8; 0.00+0.50: 2.3e-8; 0.25+0.25: 1.1e-8 |
| MEA | P2 | iv | 122 °C 2.0 bar | 0.10+0.00: 4.6e-7; 0.30+0.00: 7.7e-7; 0.50+0.00: 9.9e-7; 0.00+0.10: 4.6e-7; 0.00+0.30: 7.7e-7; 0.00+0.50: 9.9e-7; 0.25+0.25: 4.9e-7 |
| MEA | P2 | iv | 130 °C 1.5 bar | 0.10+0.00: 2.7e-6; 0.30+0.00: 3.7e-6; 0.50+0.00: 4.1e-6; 0.00+0.10: 2.7e-6; 0.00+0.30: 3.7e-6; 0.00+0.50: 4.1e-6; 0.25+0.25: 2.0e-6 |
| MEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 1.6e-2; 0.30+0.00: 1.6e-2; 0.50+0.00: 1.6e-2; 0.00+0.10: 1.6e-2; 0.00+0.30: 1.6e-2; 0.00+0.50: 1.6e-2; 0.25+0.25: 1.6e-2 |
| MEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 3.4e-1; 0.30+0.00: 1.9e-1; 0.50+0.00: 1.5e-1; 0.00+0.10: 3.4e-1; 0.00+0.30: 1.9e-1; 0.00+0.50: 1.5e-1; 0.25+0.25: 1.5e-1 |
| MEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.0e+0; 0.30+0.00: 4.7e-1; 0.50+0.00: 3.1e-1; 0.00+0.10: 1.0e+0; 0.00+0.30: 4.7e-1; 0.00+0.50: 3.1e-1; 0.25+0.25: 3.1e-1 |

**Candidate C1**

| Solution | Line | Case | Point | Loading CO2+H2S: value |
|---|---|---|---|---|
| DEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 2.6e-3; 0.30+0.00: 3.1e-3; 0.50+0.00: 2.9e-3; 0.00+0.10: 2.6e-3; 0.00+0.30: 3.1e-3; 0.00+0.50: 2.9e-3; 0.25+0.25: 2.9e-3 |
| DEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 8.6e-3; 0.30+0.00: 8.8e-3; 0.50+0.00: 8.7e-3; 0.00+0.10: 8.6e-3; 0.00+0.30: 8.8e-3; 0.00+0.50: 8.7e-3; 0.25+0.25: 8.7e-3 |
| DEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.3e-2; 0.30+0.00: 1.3e-2; 0.50+0.00: 1.3e-2; 0.00+0.10: 1.3e-2; 0.00+0.30: 1.3e-2; 0.00+0.50: 1.3e-2; 0.25+0.25: 1.3e-2 |
| MDEA | P1 | i | 100 °C 2.5 bar | 0.00+0.00: 0 gas, 2 aqueous, 0 oil; 0.10+0.00: 0 gas, 2 aqueous, 0 oil; 0.30+0.00: 0 gas, 2 aqueous, 0 oil; 0.50+0.00: 0 gas, 2 aqueous, 0 oil; 0.00+0.10: 0 gas, 2 aqueous, 0 oil; 0.00+0.30: 0 gas, 2 aqueous, 0 oil; 0.00+0.50: 0 gas, 2 aqueous, 0 oil; 0.25+0.25: 0 gas, 2 aqueous, 0 oil |
| MDEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 1.7e-3; 0.30+0.00: 1.9e-3; 0.50+0.00: 1.9e-3; 0.00+0.10: 1.7e-3; 0.00+0.30: 1.9e-3; 0.00+0.50: 1.9e-3; 0.25+0.25: 1.9e-3 |
| MDEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 1.0e-2; 0.30+0.00: 1.0e-2; 0.50+0.00: 1.0e-2; 0.00+0.10: 1.0e-2; 0.00+0.30: 1.0e-2; 0.00+0.50: 1.0e-2; 0.25+0.25: 1.0e-2 |
| MDEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.6e-2; 0.30+0.00: 1.6e-2; 0.50+0.00: 1.6e-2; 0.00+0.10: 1.6e-2; 0.00+0.30: 1.6e-2; 0.00+0.50: 1.6e-2; 0.25+0.25: 1.6e-2 |
| MEA | P3 | iv | 100 °C 2.5 bar | 0.10+0.00: 1.2e-2; 0.30+0.00: 1.1e-2; 0.50+0.00: 1.1e-2; 0.00+0.10: 1.2e-2; 0.00+0.30: 1.1e-2; 0.00+0.50: 1.1e-2; 0.25+0.25: 1.1e-2 |
| MEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 2.3e-1; 0.30+0.00: 1.3e-1; 0.50+0.00: 9.9e-2; 0.00+0.10: 2.3e-1; 0.00+0.30: 1.3e-1; 0.00+0.50: 9.9e-2; 0.25+0.25: 9.9e-2 |
| MEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 8.8e-1; 0.30+0.00: 3.4e-1; 0.50+0.00: 2.2e-1; 0.00+0.10: 8.8e-1; 0.00+0.30: 3.4e-1; 0.00+0.50: 2.2e-1; 0.25+0.25: 2.2e-1 |

**Candidate C2**

| Solution | Line | Case | Point | Loading CO2+H2S: value |
|---|---|---|---|---|
| DEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.2e-3; 0.30+0.00: 1.2e-3; 0.50+0.00: 1.2e-3; 0.00+0.10: 1.2e-3; 0.00+0.30: 1.2e-3; 0.00+0.50: 1.2e-3; 0.25+0.25: 1.2e-3 |
| MDEA | P1 | i | 100 °C 2.5 bar | 0.00+0.00: 0 gas, 2 aqueous, 0 oil; 0.10+0.00: 0 gas, 2 aqueous, 0 oil; 0.30+0.00: 0 gas, 2 aqueous, 0 oil; 0.50+0.00: 0 gas, 2 aqueous, 0 oil; 0.00+0.10: 0 gas, 2 aqueous, 0 oil; 0.00+0.30: 0 gas, 2 aqueous, 0 oil; 0.00+0.50: 0 gas, 2 aqueous, 0 oil; 0.25+0.25: 0 gas, 2 aqueous, 0 oil |
| MDEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 1.8e-3; 0.30+0.00: 1.7e-3; 0.50+0.00: 1.6e-3; 0.00+0.10: 1.8e-3; 0.00+0.30: 1.7e-3; 0.00+0.50: 1.6e-3; 0.25+0.25: 1.6e-3 |
| MEA | P3 | iv | 122 °C 2.0 bar | 0.10+0.00: 2.1e-2; 0.30+0.00: 1.0e-2; 0.50+0.00: 7.4e-3; 0.00+0.10: 2.1e-2; 0.00+0.30: 1.0e-2; 0.00+0.50: 7.4e-3; 0.25+0.25: 7.4e-3 |
| MEA | P3 | iv | 130 °C 1.5 bar | 0.10+0.00: 6.9e-2; 0.30+0.00: 2.5e-2; 0.50+0.00: 1.6e-2; 0.00+0.10: 6.9e-2; 0.00+0.30: 2.5e-2; 0.00+0.50: 1.6e-2; 0.25+0.25: 1.6e-2 |

## 5. Step 3: counters

One TP flash of the gas of case iii, 1 mol of water (or of solution) and 0.2 mol of crude_pc06. Base list `icheme:refinery`, 52 compounds and water; the longer list adds one amine and its two bound compounds (H).
Kernel evaluations / derivative evaluations / flash iterations / Newton steps / Rachford-Rice steps.

| Feed | MEA | DEA | MDEA |
|---|---|---|---|
| 40 °C 50 bar, base list, no amine | 73 / 3 / 6 / 0 / 24 | 73 / 3 / 6 / 0 / 24 | 73 / 3 / 6 / 0 / 24 |
| 40 °C 50 bar, list + 3, feed the same | 73 / 3 / 6 / 0 / 24 | 73 / 3 / 6 / 0 / 24 | 73 / 3 / 6 / 0 / 24 |
| 40 °C 50 bar, list + 3, feed with free amine | 104 / 3 / 6 / 0 / 23 | 91 / 3 / 6 / 0 / 25 | 93 / 3 / 7 / 0 / 26 |
| 40 °C 50 bar, list + 3, feed with amine and both bound | 170 / 4 / 8 / 0 / 32 | 106 / 5 / 8 / 0 / 30 | 112 / 6 / 9 / 0 / 38 |
| 122 °C 2 bar, base list, no amine | 58 / 3 / 5 / 0 / 20 | 58 / 3 / 5 / 0 / 20 | 58 / 3 / 5 / 0 / 20 |
| 122 °C 2 bar, list + 3, feed the same | 58 / 3 / 5 / 0 / 20 | 58 / 3 / 5 / 0 / 20 | 58 / 3 / 5 / 0 / 20 |
| 122 °C 2 bar, list + 3, feed with free amine | 222 / 8 / 24 / 0 / 77 | 176 / 8 / 24 / 0 / 93 | 210 / 7 / 26 / 0 / 92 |
| 122 °C 2 bar, list + 3, feed with amine and both bound | 263 / 8 / 29 / 0 / 127 | 209 / 8 / 25 / 0 / 99 | 201 / 9 / 22 / 0 / 86 |

## 6. The enthalpy of a bound compound

Asked later by the main thread: can the network's own enthalpy carry the heat of absorption, h_bound - h_amine - h_gas = ΔH, with no separate booking? Measured by `heat H` and `heat I`; code sites are
read, not run.

### What sets the datum

- Every compound's enthalpy is 0 as an ideal gas at 298.15 K. `CoefficientIdealGas.enthalpy` integrates the record's `ideal_gas_cp` from there, the parser accepts no other `reference_kelvin`
  (`MaterialCatalog.java:886`), and `V3PropertyComponent.idealGasEnthalpy` does the same in the column. **The property record has no enthalpy offset.** The liquid's enthalpy is that integral plus the cubic's
  departure, so the difference asked for is, at 25 °C, all departure.
- `TranslatedPengRobinson` already subtracts an offset per compound (`datumOffsets`), but `HydrocarbonModel` fills it only for a package with reference spines, with the spine's own formation enthalpy: zero again.
- `thermochemistry.formation_enthalpy_j_per_mol` is read by no stream enthalpy. Its readers are reactions: combustion (`Mechanism`, `Reactor.java:93`), light cracking (`LightCrackingPlan.java:56`), the
  catalyst's sulfiding (`ReactorOperation.formation`) and oxygen's burn on the bed (`Oxidation.of`). Set to -500 kJ/mol on the bound compounds, it moved nothing (table below).

### How conversions book their heat today

Because every datum is 0 at 298.15 K, making one compound from another carries no heat by itself, and each site adds a stated heat to the stream. `WorldTopologyLedger.converted(made, joule, consumed)` (line 649)
only keeps the world's totals: moles made go to the constructed side, moles used to the destroyed side, `joule` to the constructed energy; it changes no stream. The trickle bed computes the heat from its
records (J per mole of hydrogen, `BedCycle.java:626`), sets the effluent's enthalpy to the inlets' plus that heat (line 402), and `ReactorOperation.java:804` books the same joule; on the flowsheet
`TrickleBedUnit.java:289` takes the difference of those enthalpies and shows it as `reaction_heat`. The column (`ColumnOperation.java:1810` and `:1834`) moves its products' moles at their partial molar enthalpies,
takes the cracking's heat off the bottoms, and books both; its acid gas and ion conversion has no reaction heat. A vessel does it in `SoluteExchange.crack` (line 224): enthalpy after less before, less the heat, as one
`SOLUTE` transfer. If a bound compound's enthalpy holds the heat, a site converts at constant total enthalpy, books `joule` 0, and the temperature follows; adding a heat as well would count it twice.

### What H gives, and which field moves it

Partial molar enthalpies in the main solutions at loading 0.3 of the one gas, 5 bar, less the ideal gas's, kJ/mol. Converting 0.01 mol instead gives the same within 0.1.

| Compound | Planning value | H: 40 / 80 / 120 °C | Shift H needs | I: 40 / 80 / 120 °C | I: Tc over the amine's, ω |
|---|---|---|---|---|---|
| MEA + CO2 | -85 | -87.3 / -90.7 / -94.7 | +2 to +10 | -81.6 / -85.2 / -89.4 | 2.3, 0.374 |
| MEA + H2S | -50 | -87.2 / -90.5 / -94.3 | +37 to +44 | -44.7 / -49.5 / -54.7 | 2.3, 0.21 |
| DEA + CO2 | -70 | -34.8 / -39.5 / -44.7 | -35 to -25 | -66.2 / -69.7 / -73.8 | 1.9, 0.68 |
| DEA + H2S | -45 | -34.8 / -39.5 / -44.7 | -10 to 0 | -40.1 / -44.7 / -49.6 | 1.9, 0.572 |
| MDEA + CO2 | -55 | -41.7 / -45.8 / -50.3 | -13 to -5 | -51.1 / -54.9 / -59.0 | 1.8, 0.745 |
| MDEA + H2S | -40 | -41.7 / -45.8 / -50.3 | +2 to +10 | -36.2 / -40.5 / -45.2 | 1.8, 0.674 |

**Yes, a field moves it: the acentric factor**, about -20 to -25 kJ/mol per +0.1. It is not a free offset, for it moves the volatility and the cohesion too. In each cell: the difference at 40 / 80 / 120 °C for the CO2
compound; its mole fraction in the vapour at the solution's bubble point at 130 °C.

| Change on every bound compound of H | MEA | DEA | MDEA |
|---|---|---|---|
| as recorded | -87.3 / -90.7 / -94.7; 4.4e-13 | -34.9 / -39.6 / -44.7; 7.6e-13 | -41.7 / -45.8 / -50.3; 6.0e-13 |
| thermochemistry.formation_enthalpy_j_per_mol of -500 000 | -87.3 / -90.7 / -94.7; 4.4e-13 | -34.9 / -39.6 / -44.7; 7.6e-13 | -41.7 / -45.8 / -50.3; 6.0e-13 |
| fit range 393.15 to 394.15 K, polynomial holding -20 kJ/mol | -107.0 / -110.0 / -113.8; 4.4e-13 | -54.4 / -58.2 / -63.1; 7.6e-13 | -61.1 / -64.1 / -68.2; 6.0e-13 |
| acentric factor + 0.1 | -109.6 / -112.2 / -115.4; 2.2e-14 | -59.0 / -62.8 / -67.1; 3.7e-14 | -62.6 / -65.9 / -69.6; 4.6e-14 |
| acentric factor - 0.1 | -65.1 / -69.3 / -74.1; 8.4e-12 | -10.0 / -15.7 / -21.7; 1.7e-11 | -20.7 / -25.6 / -30.9; 7.8e-12 |
| critical temperature x 1.05 | -96.1 / -99.6 / -103.7; 5.1e-14 | -43.9 / -48.8 / -54.2; 7.3e-14 | -51.9 / -56.1 / -60.7; 5.2e-14 |
| critical temperature x 0.95 | -78.4 / -81.7 / -85.6; 3.8e-12 | -25.8 / -30.4 / -35.3; 7.8e-12 | -31.5 / -35.5 / -39.9; 6.7e-12 |
| water-bound k_ij - 0.02 (library) | -92.2 / -95.5 / -99.5; 2.0e-13 | -41.4 / -46.0 / -51.0; 2.9e-13 | -46.5 / -50.5 / -54.9; 3.1e-13 |

- **Form I** is H with ω set per compound to meet the planning value at 80 °C. It stays within 5.5 kJ/mol of it from 40 to 120 °C (it grows by 7 to 10 kJ/mol over that range).
- I against the pass lines: P1, P3 and P6 pass; P5 as H. **P2 fails for MEA + H2S only, 2.1e-8** (limit 1e-9): a heat 36 kJ/mol weaker makes the compound that much more volatile. P4 fails in 3 of 576 states, and
  the grid of 18 468 states leaves 8 without an answer against H's 1. The MDEA scan splits in 9 of 832 states, all at 0 °C.
- Raising MEA + H2S's Tc to 2.8x with ω 0.05 does not rescue P2 (5.4e-9) and adds a split and an oil leak (tried once, record not kept).
- **The fit with a false range** reaches any constant offset in the network: a fluid range of 393.15 to 394.15 K holds the heat capacity outside it and leaves the polynomial's integral from 298.15 K free. It cannot be used: the
  column limits the fit by the package's range, not the compound's (`V3PengRobinsonSession.caloricTemperature`), so it would read the polynomial itself, and every state would carry a data-range notice.
- **A constant offset would need code**, outside the kernel: one optional record field, read where `CoefficientIdealGas` and `V3PropertyComponent` integrate the fit. It would leave phases, volatility and
  Cp of H as they are. That is a recommendation, not built or tested.

## 7. Commands

From the repository root, in order. The probe compiles into `tmp/amine-probe/classes`. It leaves the bundled amines out and lays its own records
over the rest; `PROBE_OPTS="-Damines=bundled"` measures the shipped ones (section 8). Forms A, B, C1, C2 and I need the tree of `690422d2e`.

```
powershell -NoProfile -ExecutionPolicy Bypass -File tools/compound-import/Extract-DwsimData.ps1 -OutDir tmp/dwsim-data
node tools/compound-import/import.mjs tmp/dwsim-data tools/amine-absorption/selection-amines.json tmp/amine-import --materials src/main/resources/data/icheme/materials
node tools/amine-absorption/weiland-rows.mjs
node tools/amine-absorption/bound-records.mjs
```

The first two make `records/amines/` (copied from the import's output, tracked). The probe is `bash tools/amine-absorption/probe/run.sh <mode>`; H needs
`PROBE_OPTS="-Dpairs=H.json -Damines=amines-anchored"` before it.

| Table | Mode |
|---|---|
| Section 3, first value; second value | `t1`; `t1` with `PROBE_OPTS="-Dpairs=water.json -Damines=amines-anchored"` |
| Water-amine pair | `t4` |
| Failures, P6 | `t2 A all`, `t2 B all`, `t2 C1 all`, `t2 C2 all`, output through `node tools/amine-absorption/probe/tables.mjs failures <output>` |
| H, worst cases | `t2 H all` (with the options), then `tables.mjs worst <output>` |
| H, 18 468 states; no answer | `grid H`; `edge H` (with the options) |
| The k_ij moves | `LIB_water_bound=-0.085 node tools/amine-absorption/bound-records.mjs H` (or `LIB_water_amine`), then `t2 H` and `grid H`; run `bound-records.mjs` once more afterwards |
| G and the other steps | `node tools/amine-absorption/bound-records.mjs G`, then `grid G` with `-Dpairs=G.json` |
| Counters | `t3 H` (with the options) |
| Section 6 | `heat H`; `heat I`, `t2 I all`, `grid I` with `-Dpairs=I.json` |
| Section 8 | `heat H`, `t2 H all`, `edge H`, `whole` (the list, its fits, blends) with `-Damines=bundled`; `node tools/amine-absorption/catalog-records.mjs` writes the bundled records |
| Heat of the 1993 law | `node tools/amine-absorption/dm-law.mjs heat MEA 0.30` (`DEA 0.30`, `MDEA 0.50`) |

## 8. What was built (K1)

Form H, with P5 for MDEA waived, is in the bundled catalog: package `refinery-tier1-r7`, method `crude-pr78-r6`, pair library
`icheme:amine_water_pr78` (`amine-water-r1`), nine components with their datasets. `tools/amine-absorption/catalog-records.mjs` writes them.

**Enthalpy offset.** A property record may carry `enthalpy_offset_j_per_mol`: a constant on the ideal-gas enthalpy, added in
`CoefficientIdealGas.enthalpy` and `V3PropertyComponent.idealGasEnthalpy`, in no heat capacity, entropy or fugacity. No existing
record carries it; five compounds at three temperatures keep their bits at both sites (`EnthalpyOffsetTest`). Two other classes read the fit and stay as they were:
`TrainedPhysics` compares heat capacities, and `TranslatedPengRobinson` integrates coefficients that only tests hand it.

**MDEA's acentric factor: 1.1649 to 0.5479**, from the record's own vapour-pressure equation at a reduced temperature of 0.7 (519.33 K,
117.8 kPa). Kernel over equation:

| | 40 °C | 100 °C | 120 °C | 247 °C |
|---|---|---|---|---|
| Before | 0.001 | 0.016 | 0.033 | 0.243 |
| After | 0.643 | 1.273 | 1.393 | 0.995 |

MDEA in the vapour over 50 wt%: 222 ppm at 40 °C (before 0.3) and 983 ppm at 120 °C (before 30). The equation's heat of vaporisation rises
with temperature (51.5 kJ/mol at 40 °C, 56.9 at 120 °C), which no liquid does so far from its critical point: its low end is doubtful.

Two things broke and were set again; the bound compounds of MDEA did not need to move:

- Water with MDEA and with its bound compounds stays one liquid at k_ij -0.20 for the water-amine pair (0 of 832 states split; 7 at
  -0.19, 37 at -0.18, 713 of 1530 in the wider unloaded scan at -0.10). The water-bound pair stays -0.10.
- The solution's Cp fell 7 to 10 % low at any constant k_ij. **75 J/(mol K) is added to MDEA's ideal-gas Cp.** This was not in the brief. It acts on
  sensible heat only; the vapour that carries it is under 0.1 % of the gas.

**Amines that meet.** The list derived the pairs between two amines' compounds from their groups, and a blend split (MEA with MDEA in 162 of 216
states). One k_ij of -0.045 between them leaves 0, 7 and 1 of 216 (MEA-DEA, MEA-MDEA, DEA-MDEA). Not in the brief either.

**Pass lines on the shipped records**: P1 to P4 and P6 pass for all three; P5 passes for MEA and DEA and is +3.86 K for MDEA (124.01 °C at 2 bar,
waived). Bound compound in the vapour at most 1.4e-10. Viscosity is still 36 to 93 % low.

**Heat of absorption**, h(bound) - h(amine) - h(gas) in the reference solution at a loading of 0.3, kJ/mol:

| | Offset, J/mol | 40 °C | 80 °C | 120 °C | Target at 80 °C |
|---|---|---|---|---|---|
| MEA + CO2 | +5 700 | -81.6 | -85.0 | -89.0 | -85 |
| MEA + H2S | +42 500 | -44.7 | -48.0 | -51.8 | -48 |
| DEA + CO2 | -28 500 | -63.3 | -68.0 | -73.2 | -68 |
| DEA + H2S | -2 500 | -37.3 | -42.0 | -47.2 | -42 |
| MDEA + CO2 | +38 900 | -52.0 | -55.0 | -58.6 | -55 |
| MDEA + H2S | +58 900 | -32.0 | -35.0 | -38.6 | -35 |

**In the list.** 61 compounds, 62 with water (an island takes 64 and water). The package's identity is 3 546 characters and its fluid
identity 13 855 (limit 21 000). Deriving every pair of the list takes 509 fits, 327 before.
Of the pairs of the nine with the others, 73 have no source and stay at 0 (ammonia, carbonyl sulfide, methyl mercaptan, neon, helium, krypton, xenon,
hydrogen chloride with all nine; cyclohexane with MDEA). **Ammonia with an amine is among them, which the sour water side meets.**

**No mark keeps a compound out of a picker.** `FluidDeviceScreen` and `FeedGlass` list the whole axis; hydrogen chloride is offered too, and the
ions are tags, not compounds. The six bound compounds are therefore offered as they stand.

**After the wide test run** (`select --since 98238351a`, 1 038 test classes of the merged tree):

- The package's advisory line on the amines is out again. A column's audit takes 16 lines, the package had 15, and with a second note of the column's own
  the audit refused a converged column (water and carbon dioxide columns, five tests).
- Recorded data that names the compound list was written again: the three flowsheet examples (the list), the three stored hydroprocessing cases (each flow and temperature the same
  to the bit), the engine digest (24 lines, water at place 61 instead of 52, every number the same). The held-island captures load on the list they were saved on.
- A world saved before the amines loads with its facts; the state is built again (the fluid data's identity moved).

Records beyond the brief: heats of formation, combustion data and critical volumes of the nine; the flammable limits of MEA and DEA and the toxic limit of MEA (NIOSH Pocket
Guide; it has no MDEA entry). A bound compound's heat of formation is the sum of its parts, so that burning it frees the amine's heat; its
binding heat is in the offset only.
