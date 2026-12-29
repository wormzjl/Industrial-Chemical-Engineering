# Amine absorption plan

Batch `2026-12-25-amine-absorption`. Revision 3, 2026-12-25 (the checks M1 to M4 and M6 are in; liquid hydrocarbon and foaming added on the owner's word). Sections marked **open** wait for a check that is running;
no package that rests on one starts before it is closed.

## 1. What is built

A refinery amine unit and its neighbours, with the equipment a player already has wherever it exists:

| Piece | Form |
|---|---|
| Absorption column | New. Lean solvent in at the top tray, gas in under the bottom tray, no condenser, no reboiler. Sieve trays. Hydrogen sulfide and carbon dioxide leave the gas by a rate law per tray; everything else is at equilibrium |
| Amine regenerator | The distillation column in aqueous service: rich amine fed near the top, a kettle reboiler, a partial condenser whose water is all refluxed, the wet acid gas as the only overhead product |
| Sour water stripper | The same column: sour water on tray 1 or 2, reboiler duty or live steam, ammonia and hydrogen sulfide overhead |
| Lean and rich exchanger, coolers, pumps, flash drum, filter, tank | Existing equipment; the fluid network carries the loaded solvent |
| Solvents | MEA, DEA and MDEA as compounds; six bound-gas compounds (section 2, D2) |
| Amine loss and corrosion | Vapour loss from the phase equilibrium, thermal degradation and heat stable salts as contents of the solvent, a corrosion law on the walls (**open**, section 3, M6) |
| Reaction test world | In each hydroprocessing unit an absorber ahead of the placeholder purifier (the purifier stays); one regeneration unit for the three; a sour water stripper on the units' sour water |

Not in this batch: a pressure swing unit, a Claus unit, packing, amine blends, foaming.

## 2. Decisions

**D1. The equilibrium law** is Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993:
ten solute species (amine, protonated amine, carbamate, CO2, bicarbonate, carbonate, H2S, bisulfide, H⁺, OH⁻; sulfide left
out, its constant is below 1e-13), mass action with extended Debye-Hückel activity coefficients and eight interaction
parameters per amine. It is solved as the existing `Speciation.solve` is: a bisection on pH with the amine and carbon
balances in closed form, the activity coefficients by repeated passes. It lives outside the kernel (owner, 2026-11-16,
"Level 1: speciation"). Reference implementation: `tools/amine-absorption/dm-law.mjs`.

- Table I of the paper is on a kmol basis. Its amine rows are the acid constants of the protonated amines
  (pKa at 25 °C: MEA 9.50, DEA 8.88, MDEA 8.52). Against Edwards 1978 at 25 and 100 °C the carbonic, bicarbonate and
  sulfide constants and the two Henry constants stand at ratios of 0.73 to 1.06.
- The paper prints no ion size for a protonated amine; the script takes the carbamate's (4.5 Å MEA, 6.0 Å DEA and MDEA).
  With 3 Å or 9 Å in its place a pair's mean below moves by at most 0.2.
- **Checked against measured loadings (M2).** 232 points from open sources (`MEASURED_LOADINGS_DATA.md`, as
  `tools/amine-absorption/measured-loadings.csv`); 26 are weak by their own source's account and stay out.

  | Pair | Points | Measured over law, mean | Scatter | Where it stands |
  |---|---|---|---|---|
  | MEA, CO2 | 42 | 0.59 | 1.6 | Right under a loading of 0.2 (0.98 to 1.47). From 0.25 to 0.6 the law reads 1.3 to 1.7 times high against Dugas 2009 and Austgen 1989. Jou 1995 above 0.35 is 2 to 9 times under the law, and 1.5 to 2.7 under Dugas |
  | MEA, H2S | 16 | 0.62 | 1.3 | Only with CO2 beside it (Muhlbauer and Monaghan 1957); no single-gas point is open |
  | DEA, CO2 | 11 | 0.68 | 1.15 | One series, 50 °C, loadings to 0.23 |
  | DEA, H2S | 13 | 1.06 | 1.16 | 40 and 50 °C, loadings to 0.41 |
  | MDEA, CO2 | 40 | 0.80 | 1.4 | 23 wt%: 0.85. 50 wt%: 0.78 up to a loading of 0.04; above 0.3 the law flattens and reads 2.5 times low at 0.67 (Austgen) and 3.1 at 0.42, 25 °C (Huttenhuis) |
  | MDEA, H2S | 35 | 1.01 | 1.4 | 23 wt%: 0.93 to 1.09. 50 wt%: 1.5 at 40 °C under a loading of 0.1, 0.79 to 1.64 up to 0.92 (Sadegh 2013) |
  | Both gases together | 49 | 0.73 to 1.11 by pair | 1.2 to 1.5 | DEA 0.91 and 1.11, MDEA 0.73 and 0.86, MEA's CO2 0.86 |

  In loading, a factor of 1.7 on CO2 over 30 wt% MEA is 0.014 at the rich end (40 °C, 0.45 to 0.5) and 0.03 at the
  lean end (120 °C, 0.2 to 0.35).
- **The published parameters stand** (`weiland-1993-r1`). A refit was run (`tools/amine-absorption/refit.mjs`): the
  root mean square factor falls from 1.88 to 1.42 for MEA (three parameters, two of them moving by 60 and 95 kg/kmol),
  from 1.43 to 1.32 for MDEA (all eight), from 1.40 to 1.38 for DEA. It is not taken: the laboratories differ from each
  other by as much, and interaction parameters that large are what flattens the 50 wt% MDEA curve. A parameter set is
  data with a revision, so a later set changes no code. Weak places to know: CO2 in 50 wt% MDEA above a loading of
  0.3; anything in DEA above 50 °C (no open point).
- **Beyond the fitted strengths.** From 56 wt% MDEA the published parameters make the fugacity of CO2 fall as the loading
  rises (at 60 wt% and 40 °C from a loading of 0.38; 54 wt% is still sound): found by the `amine-law` thread's sweep of 0.1
  to 60 wt%. A column could not solve on that. Rule: above a cap (MEA 35 wt%, DEA 40 wt%, MDEA 50 wt%) the interaction
  terms are those of a solution at the cap strength with the same loadings; the rest of the law keeps the real
  molalities, and the state carries an outside-range notice. Under the cap no number changes. Open until the thread's
  sweep shows the fugacities rising with loading to 70 wt% (S12).
- Heats of absorption, the law's own slope against calorimetry, kJ per mol:

  | Solution | Law, 40 / 80 / 120 °C | Measured |
  |---|---|---|
  | MEA 30 wt%, CO2, loadings to 0.3 | −86 to −88 / −93 to −96 / −102 to −111 | −82 at 40 °C, −85 at 75 °C (Kabadi 2007); −81 / −90 / −102 (Mathonat) |
  | MDEA 50 wt%, CO2 | −46 / −61 / −76 | −54 at 40 °C, −55 at 75 °C (Kabadi); −49 / −55 / −58 at 30 wt% (Mathonat). The law's amine constant has no 1/T term and is stated for 25 to 60 °C: 15 to 18 high at 120 °C |
  | DEA 30 wt%, CO2 | −67 to −73 / −65 to −68 / −60 to −62 | none read |
  | H2S at 40 °C | MEA −47 to −49, DEA −40 to −42, MDEA −31 to −33 | none read |

**D2. The bound gas in the fluid network** is a compound: one per amine and gas, one mole of amine and one of gas each,
non-volatile, in the aqueous liquid. A tag has no mass, and at a loading of 0.5 the bound gas with its protonated amine
is about a quarter of a 30 wt% MEA solution. Pipes, pumps, exchangers and drums carry it as any liquid compound; it does
not flash. **Measured on the kernel (M1, `BOUND_GAS_COMPOUNDS_REVIEW.md`):**

- The records that work ("form H"): the amine's own group counts, a critical temperature 1.8 to 2.3 times the amine's
  with a small acentric factor, and a pair library (water with amine −0.10, water with bound −0.10, hydrocarbon with
  bound +0.10). One aqueous liquid in every state of the grid, at most 1.4e-10 of a bound compound in a vapour and
  1.4e-4 in an oil, density within 2 % and heat capacity within 5 % of Weiland's rows. All of it is data.
- Two faults lay in the water and amine pair, not in the bound compound: the derived pair split MDEA and water into two
  liquids from 80 °C and put the heat capacities 4 to 33 % high. The library pair cures both.
- **The heat of absorption rides in the compound's enthalpy**, so it travels with the stream, a site converts at
  constant enthalpy and books no heat. Every compound's enthalpy is 0 as an ideal gas at 298.15 K and no record field
  moves it, so the property record gets one optional field, an enthalpy offset (package K1). Targets at 80 °C, kJ per
  mol of gas: MEA with CO2 −85, DEA −68, MDEA −55 (MEA and MDEA measured, DEA the law's slope); with H2S −48, −42 and −35
  (the law, 40 to 80 °C). Form H alone gives −91, −40 and −46 for both gases.
- MDEA's record contradicts itself: the kernel's vapour pressure is 0.001 to 0.03 of the record's own equation. Its
  acentric factor is corrected (K1), or MDEA's vapour loss would be wrong by that much.
- **The dry end is a hole in the engine.** Where all the water has boiled off a loaded solution, the flash often has
  no answer (superheated steam with a trace of a bound compound: 240, 85 and 76 of 420 states for MEA, DEA, MDEA).
  A free amine and a heavy crude cut in the same place are answered. In the network that is a hold, and a hold is not
  allowed for it: package H1 diagnoses and fixes the engine. Until then a lean solvent boiled dry holds its line.
- Cost: nothing on a feed without amines; a gas, oil and loaded solvent flash takes 106 to 263 kernel evaluations
  against 58 to 73 for water.
- The mod has no viscosity law for aqueous amines: the network reads 36 to 88 % low (S13).

**D3. A column solves on apparent components**: water, amine, total CO2, total H2S (sour water: total ammonia), and the
light gases. A chemistry property model on the column's thermo boundary gives, for a liquid, the fugacity of each weak
electrolyte from the law, the fugacity of water, amine and the inert gases from the cubic on the molecular liquid, and
the enthalpy as the network's own enthalpy of that liquid with its bound compounds. At a column's ports bound compounds
become apparent moles and back; the same enthalpy function on both sides makes the column's and the network's energy
books one.

**D4. The regenerator and the sour water stripper run on the distillation column (V3)**, changed in five places
(analysis of 2026-12-25 with code sites: section 5):

| # | Change | Why |
|---|---|---|
| C1 | The column's property model becomes an interface with one factory | Eleven classes are typed to the PR78 class; the residual, the Jacobian (finite differences where a model has no derivatives) and the audit already go through the narrow interface |
| C2 | The chemistry property model | D3; its own TP flash, because the feed flash uses Wilson K and the cubic's stability test |
| C3 | A total reflux specification | Today the ratio is reflux over liquid distillate; all water refluxed is a ratio of infinity, which the input, the seed and the stream table refuse |
| C4 | A seed and a continuation for aqueous service | The classical seed starts every tray at the feed's loading and the sump near the feed's temperature; the pressure rise rung anchors at 200 kPa |
| C5 | More than one process feed | Live steam into a column whose liquid is water is a feed of water vapour at the sump; the steam row is refused with water on the axis |
| C6 | The plant and the sheet in aqueous service | Water forced onto the axis, bound compounds and ion tags to apparent moles and back, the overhead's readings, the assembly's slots (no water boot, no distillate valve), a foaming factor on the flood limit |

Crude columns stay bit-identical through every one of them (section 5, "Exact results").

**D5. The absorber is the same solver core with its own driver**: the residual, the ledger, the block Jacobian, the band
LU, the Newton and the audit are reused; the condenser branches, the continuation ladder and the classical seed are
not. It needs an absent condenser (node 0 a pass-through), the gas as a feed at the sump node (admitted today), and a
per-component Murphree vapour efficiency in the equilibrium row, `ln y_n − ln[(1 − E) y_{n+1} + E K_n x_n]`, which
keeps the block band. A second solver would copy the energy rows, the damping, the certificate and the publication.

**D6. The rate law of the absorber's trays** gives each tray a Murphree vapour efficiency for H2S and one for CO2; every
other component is at equilibrium. Forms and sources as read: `TRAY_MASS_TRANSFER_DATA.md`. SI units.

| Step | Form | Source |
|---|---|---|
| Clear liquid height `hL`, liquid time `tL = hL Ab / QL` | the column's own tray hydraulics | Bennett 1983, in the mod |
| Gas transfer units | `NG = (0.776 + 4.57 hw − 0.238 Fs + 104.8 QL/Wl) / sqrt(Sc)`, `Fs = us sqrt(ρG)` | AIChE 1958, from the ChemSep documentation |
| Liquid transfer units | `NL = 19700 sqrt(DL) (0.4 Fs + 0.17) tL` | the same; a second reprint agrees |
| Interface area per bubbling area | `A' = 40 φ^−0.3 X^0.37` (spray), `43 φ^−0.3 X^0.53` (froth, where `FP > 3 Wl hL / Ab`), `X = us² ρG hL FP / σ` | Zuiderweg 1982, from a reprint |
| Film coefficient, for the Hatta number only | `kL = NL hL / (tL A')` | derived |
| Hatta number, CO2 | `Ha = sqrt(k2 [free amine] D) / kL` | `k2`: Versteeg 1996 |
| Enhancement | `(E − 1)^−1.35 = (E∞ − 1)^−1.35 + (Ha / tanh Ha − 1)^−1.35`, `E∞ = 1 + D_amine [free amine] / (ν D [gas at the interface])`; H2S reacts at once: `E = E∞` | Wellek 1978, as van Swaaij and Versteeg 1992 print it |
| Efficiency | `1/NOG = 1/NG + λ / (E NL)`, `λ = (He / RT) (QG / QL)`, `E_MV = 1 − exp(−NOG)` | two films, liquid mixed on the tray |

- Rate constants, m³/(mol s), as read (`VERSTEEG_KINETICS_DATA.md`): MEA `4.4e8 exp(−5400/T)` (5.99 at 25 °C); MDEA
  `1.62e5 exp(−5134/T)` (Tomcej and Otto; the paper's own equation 42 is 2.3 times its tables); DEA by the zwitterion
  set at 25 °C (`1/(1/3.24 + 1/(0.71e-3 [DEA] + 1.7e-6 [water]))`, 1.0 at 2 kmol/m³) with MEA's temperature factor, a
  choice: the paper gives none. ν is 2 for MEA and DEA (carbamate), 1 for MDEA and for H2S.
- Properties: CO2 in water `D = 2.35e-6 exp(−2119/T)` m²/s and `He = 2.82e6 exp(−2044/T)` Pa m³/mol (Versteeg 1996), `D`
  in the solution times (water's viscosity over the solution's)^0.8; H2S diffuses as CO2 and takes the law's Henry
  constant; the amines' diffusivities from Snijder 1993; the gas side by Fuller; the surface tension is water's.
- In numbers (a 2 m tray, 50 mm weir, 45 °C), as built in `TrayRateLaw` on the properties above (the note assumed a
  surface tension of 0.050 and 0.060 N/m and read 0.87, 0.042 and 0.24): H2S into 45 wt% MDEA at 50 bar, NG 2.62,
  NL 1.21, E 73: efficiency 0.87. CO2 into the same solvent, Ha 0.53, E 1.09: 0.041. CO2 into 30 wt% MEA at 2 bar,
  Ha 21, E 20: 0.23, and 0.11 to 0.19 with 20 to 60 % of the MEA free.
- Zuiderweg's two area fits meet with a jump (the froth fit 0.59 times the spray fit at 50 bar, 0.79 at 2 bar). The law
  blends them in the logarithm of the area over a factor of 2 either side of the switch, so that a running absorber's
  lagged efficiencies cannot swing between two states (S20). Reported for plant absorbers: MDEA 0.50 to 0.56 for H2S and
  0.05 to 0.08 for CO2; MEA 0.10 to 0.20 for CO2. In these examples MEA takes CO2 about five times as well per tray as
  MDEA: the selectivity a player picks an amine for.
- H2S is not tuned down to the plant figure: that needs NG times 0.34, a fit to one plant. A player's absorber reaches
  an H2S specification with about two thirds of a real column's trays (S6).
- The efficiencies are inputs of a solve, taken from the last accepted profile: the cycle before in a running unit, a
  second pass in a first solve. They are not unknowns of the Newton.

**D7. Exchange sites.** The law acts on every stage of a column and at a column's ports. A vessel that holds loaded
solvent (flash drum, tank) exchanges at an interval's start, as the speciation of ammonia and hydrogen chloride does;
that is a later package, and until then a drum flashes only what is dissolved, not what is bound. Pipes and exchangers
never exchange: a rich line stays liquid to the regenerator's feed, where the column's feed flash releases the gas.
At 100 °C a rich 30 wt% MEA solution at a loading of 0.45 stands near 0.5 bar of CO2, under the 4 to 6 bar of a rich
line, so no gas is lost to this rule ahead of the letdown.

**D8. Sour water stays on tags.** Ammonia and hydrogen chloride ionise on free water today; hydrogen sulfide gets its
`ionisation` record and a bisulfide tag (the solute plan left both to this design), so a wet separator holds ammonia
and hydrogen sulfide as ammonium bisulfide by the existing exchange. Constants: Edwards 1978, Tables 1 and 3. The
stripper takes the tags as apparent moles and splits its products by the law. At 2 wt% of ammonium bisulfide 2 % of
the water's mass rides as tags; an amine's 25 % does not (D2). Checked (M4, `tools/amine-absorption/sour-water-law.mjs`):
on Edwards' Table 8 (ammonia 5 to 9 molal with H2S at 80 °C) the law with the game's Bromley form (`Speciation.gamma`
at B = 0, the 0.06 term included; as built in `SourWaterLaw`) gives the measured partial pressure of H2S times 0.55 to
0.93 and of ammonia times 0.73 to 0.92; Edwards' own model gives the total pressure times 0.78 to 0.96. At a
refinery's strength (0.05 to 1 molal) the Bromley and the Debye-Hückel forms differ by 0 to 4 %. With carbon dioxide
(Table 7, 100 °C) the law is 2.1 to 2.3 times high on its pressure: carbon dioxide in sour water is not claimed.

**D9. Amine loss and corrosion** in four parts, each on something the mod has. Sources and numbers as read:
`LOSS_CORROSION_SOURCES.md`.

| Part | Law | Where |
|---|---|---|
| Vapour loss | None of its own: the free amine is a component, so the treated gas and the acid gas carry what the equilibrium gives. A plant's total is 16 to 48 kg per million m³ of gas | the columns |
| Thermal degradation | Amine is lost in hot liquid in proportion to the CO2 it holds. MEA: `−d[MEA]/dt = 2 k1 [MEA] [CO2]`, `k1 = 1.05e16 exp(−17312/T)` L/(mol day) (Davis 2009). MDEA: `4e10 exp(−12555/T)` per hour times the CO2 loading (Closmann 2011). DEA: `5.5e-3 exp(−6995 (1/T − 1/393.15))` per hour times `min(loading, 0.5)/0.5` (thin). H2S alone degrades nothing. The lost amine becomes a solute tag, `degraded_amine`, kg for kg | a reaction of the regenerator's bottom and kettle on their residence time, as the column's bottom site runs cracking today; time on the corrosion year |
| Heat stable salts | A strong acid's anion in the solvent holds one amine protonated per charge: the law's charge balance takes it as an input. Lean 30 wt% MEA at 120 °C and 0.15: CO2 6.1 kPa, 8.4 with 0.3 mol/kg of anion. Lean 45 wt% MDEA at 120 °C and 0.01: H2S 0.92 kPa, 3.3. Rich 30 wt% MEA at 40 °C and 0.45: CO2 1.15 kPa, 2.5: it strips more easily and carries less | the chloride tag of the solute system; hydrogen chloride in an absorber's gas goes to the solvent whole |
| Corrosion | A new mechanism on carbon steel, the loaded amine's attack. With CO2 alone, MEA: `0.225 (w/30)^2.33 (α/0.4) exp(−3190 (1/T − 1/333.15))` mm/y (w wt%, α the CO2 loading); MDEA 0.14; DEA the geometric mean of the two. With H2S at a twentieth of the CO2 or more a sulfide film holds it at 0.04 up to the loading limit (MEA and DEA 0.35, MDEA 0.5); it comes on from a fortieth and goes over 0.05 of loading past the limit (S28). Salt anions (S, wt%): with CO2 alone times `1 + 0.95 S`, as the source note has it; on the sulfide film times `1 + 1.4 (S − 1.4)` above 1.4. Where the amine is less than the acid, the water's own mechanisms act by the share it does not hold (S27); the flat rates ramp up from zero gas (MDEA to a loading of 0.05, the film to 0.01). Stainless 0.005 | `CorrosionLaw`, `Mechanism` (appended); the wet acid gas of the regenerator's overhead and the stripper's bisulfide are mechanisms the mod has (sour water, wet CO2, ammonium bisulfide) |

- In numbers. Hot amine lost per week: MEA 30 wt% at a loading of 0.4, 2.2 % at 120 °C and 10 % at 135 °C; MEA 20 wt%
  at 0.12, 0.43 % and 2.2 %; MDEA at 0.01, 0.09 % and 0.3 %. On the corrosion year (500 process hours by default,
  17.5 times real time) a lean 30 wt% MEA bottom at 120 °C and a loading of 0.15 to 0.2 loses 35 to 43 % of the hot
  hold-up in a year of the game: 6 to 7 % of an inventory of which a sixth is hot. Corrosion: MEA 15 wt% at 0.35 and
  100 °C, 0.11 mm/y (0.13 is the accepted limit);
  30 wt% at 0.5 and 110 °C, 1.0 mm/y.
- The player's tools: a cooler reboiler (a lower regenerator pressure), a weaker or less loaded solvent, a bleed with
  fresh amine, stainless steel on the hot rich line, the exchanger and the regenerator.
- Not built: entrainment (8 kg per million m³ below 80 % of flood), foaming, a reclaimer. A velocity factor only if
  a wall's booking already holds its velocity.
- Thin: DEA's degradation at a reboiler's loading; the corrosion law's loading and temperature terms (another amine's
  measurements); the share of H2S that keeps the film (a judgement).

**D10. Liquid hydrocarbon and foaming** (owner, 2026-12-25: a player will let liquid hydrocarbon into the inlet, so foaming
has to be in the code).

- What happens in a plant. Liquid hydrocarbon reaches an amine column in the gas feed (no knock-out drum, or one that
  carries over), by condensing inside where the solvent is colder than the gas's hydrocarbon dew point, or with a
  solvent that picked it up before and was never skimmed. It does not dissolve; it rides as a second liquid and
  stabilises the froth. The froth stands higher, the trays flood at a lower gas load, and near flood the gas carries
  solvent out. Clean amine does not foam: solids, degradation products and salts stabilise a foam as well.
- What the column would do without this package (read, not run): its trays hold one aqueous liquid. A feed's oil has no
  place on them, and the check that exists (`ColumnWater`'s settling note, "two liquids on trays") only reports.
- The design:

| Part | Form | Where |
|---|---|---|
| A feed's oil liquid | A column in aqueous service splits each feed at its nozzle by the flash the network has: gas and aqueous liquid go to the stage, the oil liquid goes round the trays and joins the bottoms at constant enthalpy. Nothing is lost: the rich solvent leaves with its oil, a three-phase drum downstream skims it, and unskimmed oil comes round again with the lean solvent | the column's ports (C6) |
| Oil that condenses inside | After each accepted solve every tray's vapour is flashed once on the cubic; the oil liquid that would form is that tray's condensing load. It stays in the solve's vapour (S14) | the absorber's driver (A1) |
| The foaming tendency | `T = (c/850 + 0.375 s + 0.3 d) (1 + min(x, 200)/200)`, `F = T/(1 + T)`: c the weighted oil liquid passing the trays in mg per kg of solvent (feeds' oil and condensing load; at most 3000), s the salt anions and d the `degraded_amine` in wt%, x the solids in mg/kg. No state: it follows the cycle's flows | F1 |
| The derated trays | The flood fraction is divided by a system factor `S = S0 − 0.40 F`, at least 0.50: `S0` 0.90 for an absorber, 0.95 for a regenerator; a sour water stripper 0.60 fixed. It acts where fouled trays derate today (`Rooms.trays`). HIGH LOAD and FLOODING come earlier; a FOAMING notice names the cause. The sizer designs on 0.80, 0.85 and 0.60. From 85 % of flood the trays' liquid head in the live pressure drop rises to twice at flood | F1, `Condition`, `ColumnStatus`, the column's sizing |
| Solvent carried over | The top tray throws up `e = L ψ/(1 − ψ)`, ψ from Fair's entrainment chart (Souza 2025's fit, by percent of flood and flow parameter); a mist pad keeps 98 % of it up to 85 % of flood and none at flood. The rest leaves with the gas: a liquid draw of the solve joined to the overhead product, sized from the last accepted profile as the efficiencies are. This is D9's entrainment loss | F1 on A1's driver |
| The cures | A knock-out drum ahead of the absorber, the lean solvent kept warmer than the gas, a three-phase flash drum on the rich line, a filter, a bleed: equipment and controls the mod has | the player |

- The oil's weight in c, by what the laboratories found (`FOAMING_SOURCES.md`): heavy oil and aromatics foam a solvent,
  light paraffins hardly do. Weight 1 for a compound boiling above 445 K (C10 and heavier) and for aromatics, 0.2 from
  300 to 445 K (C5 to C9), 0 below. The slope 1/850 is a fit to one measured series (foam height 1.13, 1.55, 2.3, 3.1
  and 4.4 times the clean solvent's at 100, 500, 1000, 1750 and 3500 mg/kg); above about 3000 mg/kg more oil adds no foam.
- In numbers, a column sized at 80 % of flood on its design factor:

  | Oil, mg/kg | Solids, mg/kg | Salts, wt% | Degraded, wt% | F | S | Percent of flood |
  |---|---|---|---|---|---|---|
  | 0 | 0 | 0 | 0 | 0 | 0.90 | 71 |
  | 0 | 0 | 0.8 | 0 | 0.23 | 0.81 | 79 |
  | 500 | 0 | 0 | 0 | 0.37 | 0.75 | 85 |
  | 1000 | 0 | 0 | 0 | 0.54 | 0.68 | 94 |
  | 1000 | 200 | 0.8 | 0.5 | 0.76 | 0.59 | 108 |
  | 3000 | 0 | 0 | 0 | 0.78 | 0.59 | 109 |

  A gas with 1000 mg/kg of liquid at half a kg of gas per kg of solvent brings 500 mg/kg each pass; behind an
  overloaded separator more than that was measured. A sound column rides through one cause and floods when an oil
  slug meets a dirty solvent. Carry-over at 80 % of flood is about 0.02 % of the gas by mass, the size of a plant's
  normal loss.
- Solid: the system factors for amine service (0.73 to 0.85 in the tray makers' tables) and how they apply; the
  entrainment chart up to 90 % of flood; that clean amine does not foam and solids only stabilise a foam. Thin: the
  weight 0.2, the slopes for salts and degradation products, the clean value 0.90, the mist pad's 98 %.
- The regenerator foams by the same tendency and derates the same way; what it carries over returns as reflux.
- Not built: antifoam, a carbon filter (oil is a second liquid, and a drum skims it), solids made by corrosion, the
  loss of tray efficiency by entrained liquid.

## 3. Checks before a package builds

| # | Check | State |
|---|---|---|
| M1 | Bound-gas compounds in the kernel: phases, volatility, density, heat capacity, enthalpy datum, cost | Done: D2 |
| M2 | The law against measured loadings of the six amine and gas pairs | Done: D1 |
| M3 | Tray transfer units and the absorber's efficiencies in numbers | Done: D6. The test world's three absorbers are computed with A1's code |
| M4 | The sour water law on Edwards' tables | Done: D8 |
| M5 | A regenerator solved by the column in test scope: 10 to 25 trays, 1.8 to 2.2 bar, duty ±50 %, lean loading against duty | Done in C4: 144 of 144 solve from the seed. 30 wt% MEA at 0.45 on 16 trays gives lean loadings 0.239, 0.173 and 0.105 at 6, 7.5 and 9 MW (4.4, 4.2 and 4.0 MJ per kg of CO2; by hand 0.25, 0.20, 0.15). Open before C6: a feed above its bubble point fails in 12 of 72 random columns; a duty too small to boil is not a typed refusal yet |
| M6 | Loss and corrosion laws from read sources | Done: D9 |
| M7 | Foaming: system factors, what amount of hydrocarbon, solids and salts foams a solvent, carry-over against flood | Done: D10 |

## 4. Packages and threads

Two Gradle lanes on the machine. A thread works in its own worktree and merges into the batch branch when its
package is reviewed.

| Package | Content | Needs | Thread, model |
|---|---|---|---|
| M1 | Kernel measurement, the amines' and bound compounds' records in an overlay | — | `amine-kernel`, Opus high; done, merged |
| C1, C3 | Property model interface; total reflux | — | `column-service-property`, Opus high (solver code, exact results); done, reviewed, merged |
| J1 | The law in Java (`science/solute/AmineLaw`) with the strong anion input and the strength cap, tests against the script | — | `amine-law`, Opus medium; done, merged (14 tests) |
| K1 | The enthalpy offset field; MDEA's acentric factor; the three amines and the six bound compounds in the catalog and the refinery package | M1 | `amine-kernel`; done, merged. The wide run (1,038 classes, 6,564 tests): 57 failures, 44 corrected and passing (an extra advisory line, recorded data naming the compound list, pins), 13 the column tests' on the old overlay |
| H1 | The dry end: the flash loses a bound compound's liquid in one substitution step (`DRY_END_REVIEW.md`); a lost reseeded slot starts once more by descent on the Gibbs energy (form A: no answered state moves) | K1 | `amine-kernel`; done, merged: steam and boiling grids 0 unanswered (before 401 and 798), 7,392 older states bit-equal, a rescue 91 to 281 kernel evaluations |
| J2 | The sour water law in Java (`SourWaterLaw`, Edwards' constants, strong ions, `Speciation`'s activity form) for the stripper's stages | J1 | `amine-law`; done, merged (20 classes, 144 tests) |
| J3 | The tray rate law (D6) as a pure class `science/masstransfer/TrayRateLaw` with its reference script | — | `amine-law`; done, merged (13 tests) |
| C2, C4 | Chemistry property model (`V3AmineProperties`), the aqueous seed and route, the regenerator in test scope | C1, C3, J1, K1 | `column-service-property`; done, reviewed, fixed, merged (3,187 tests in 462 picked classes; the sweep 216 of 216). 30 wt% MEA at 0.45 on 16 trays: lean loading 0.162 at 7.5 MW on the shipped records. A condenser hotter than the top tray idles: no duty, no reflux, a notice. Of 220 random regenerators 157 solve, 61 are refused for too little duty, 2 fail |
| C5 | Extra process feeds, live steam | C4 | `column-service-property`; done, merged, under review. The reference regenerator on 187 mol/s of steam at the sump and no duty: lean loading 0.156 (0.162 reboiled) |
| A1 | The absorber in test scope: the model's flash by phase role (review F15), Murphree rows, a column without condenser and reboiler, a Kremser seed, efficiencies from J3; also without chemistry | C2, C5, J3 | `column-service-property`; built, merged, under review. Of 1,296 absorbers all solve (1,288 directly). Tray efficiencies on the columns' own profiles: H2S into MDEA at 50 bar 0.83 to 0.90, CO2 0.043; CO2 into MEA at 2 bar 0.09 to 0.23. A first solve repeats until the treated gas moves by less than 5 %, at most five passes |
| C2b | The sour water stripper's column model on `SourWaterLaw` (apparent totals, strong ions as inputs), the stripper in test scope | J2, C5 | `column-service-property`; done, merged (`9ef0eaa60`) with the 17 review fixes; 1,434 of 1,458 strippers of its sweep solve (11 refused as infeasible, 13 fail in two edge groups); 3,461 picked tests pass |
| C6 | Aqueous service in the plant and on the sheet: ports with a feed's oil liquid sent round the trays (D10), split table, assembly, door, sizing | C4 | `amine-kernel`, Opus high: the survey and build plan is `COLUMN_PLANT_SERVICE_PLAN.md`, accepted with its ten questions answered (below); C6a (engine) in work, C6b (door, sheet, formats) after its review. C6a (steps a1 to a3 and a5), the shared `BoundGas` and the trip rule merged (`a380b3563`), under review; step a4 and C6b wait for the format numbers. C6a as built: a cold loop at 6 MW from 40 °C boils by itself (first accepted solve after 66 s of play, lean loading within 0.02 of its end after 405 s; at 9 MW per 30 kg/s 165 s); 3,131 selected tests pass |
| A2 | The absorber as equipment, running unit, sheet tile and door, sizing, Send to block | A1, C6 | Opus medium, the look built in the main thread |
| W1 | Hydrogen sulfide's ionisation record, the bisulfide tag, sour water in vessels, sheet drums and receivers | J2 | `amine-kernel`; built, merged 2026-12-26 with the hydrocracking unit retuned |
| N1 | Vessel exchange for bound compounds in `SoluteExchange`: the law's fugacity equals the vessel's, at constant enthalpy; the split rule shared as `science/solute/BoundGas` | J1, K1 | `amine-law`; done, merged, its review (`VESSEL_EXCHANGE_REVIEW.md`) worked off and merged (`40e364cd2`): 6,889 picked tests pass in 1,073 classes. Before the review: Its 13 tests pass, and 5,534 of the 5,535 its changes reach (the one red is the language file test, which waits for the translation commit) |
| L1 | Loss and corrosion (D9): the mechanism, the degradation reaction and its tag (the anion is C6a's) | J1, C6a | `amine-kernel`; built, merged, under review |
| F1 | Liquid hydrocarbon and foaming (D10): the tendency, the system factor, the notice, the carry-over draw | C6, A1 | F1a, the law and the column model in test scope: built, merged (`3c14ef0be`), under review; 648 of 648 absorbers of its sweep solve; a 1.4 m absorber at 66 % of clean flood reads 73 % on clean solvent and 111 % on a dirty one, which carries 1.5 % of the gas's mass in solvent. F1b, the plant side (`Rooms`, conditions, ports, sizing), waits for C6b; it must pass the foaming record on where a request is rebuilt (`SolventFeed`, `ColumnSizing`) and give the flooding warning a place among a column's 16 lines |
| T1 | Reaction test world: three absorbers, the regeneration unit, the stripper, their controls | A2, C6, W1 | Opus high |
| G1 | Pages, tutorial chapter, translations | A2 | Opus medium |

Format numbers this batch takes: state format 59, wire `icheme-50`, shape fields 22 (a column's service); facts by
appended sections on schema 37 where no field changes meaning; the refinery package `refinery-tier1-r7`. The
reservation rows on `main` are not made yet (the owner's word); the pressure swing batch, whose plan also named 59, is
told to take the next numbers.

Owner, 2026-12-25: the numbers are not reserved yet. No code is committed on them. What waits: the column state's
saved step (C6a step a4), the player's side of the column (C6b), the saved service field and with it the absorber and
the sour water stripper as plant equipment. What goes on without them: the laws, the column models in test scope,
the vessel exchange, loss and corrosion, foaming in the column's hydraulics.

Main took wire `icheme-50` with 0.44.14 (the hydroprocessing batch). When this batch reserves its numbers, the wire is
the next free one then (`icheme-51` as of 2026-12-26); state format 59 and shape fields 22 are still free on main.

**Reserved, 2026-12-26** (the owner: "reserve them and continue"; `bf76304cd` on `main`): state format 59, shape fields 22,
wire `icheme-51`. The batch's absorber and stripper go under the same three numbers. A reservation row becomes the real
row in the commit that declares its number.

### The second part (from 2026-12-26)

The first part, the calculation, is in `main` as 0.45.0. The owner, 2026-12-26: the job is done when a player can build and
run the unit; nothing more merges into `main` before that, and no part is proposed for a merge.

| Order | Package | Thread | Starts |
|---|---|---|---|
| 1 | C6a step a4, then C6b (b1 to b5): a column in amine service saved, started from its assembly, on the sheet, on the wire and on its screens | `amine-kernel` | 2026-12-26 |
| 1 | A2's survey and build plan (`ABSORBER_EQUIPMENT_PLAN.md`); the column model's entry for a running absorber; the test world's three absorbers in numbers | `column-service-property` | 2026-12-26 |
| 2 | A2 on the plant side and F1b: the absorber runs, foams and is sized | `column-service-property` | when C6b is merged and the plan accepted |
| 2 | T1, first part: W1 merged, the regeneration unit in the reaction test world, the retune of the hydrocracking unit | `amine-kernel` | when C6b is merged |
| 3 | The sour water service on the plant side: the stripper as equipment | `column-service-property` | when A2 is merged |
| 3 | T1, second part: the three absorbers, then the stripper | `amine-kernel` | when A2 is merged; the stripper after its package |
| 4 | G1: the pages, the Field Guide chapter, the bound compounds' names, the notices a player reads, translations | `amine-law` | when A2 is merged |

State, 2026-12-26 10:15. Merged into the batch branch (`ef3a07299`): C6a step a4 and C6b (`amine-kernel`: a player sets a
column's service, sizes it on a sheet, builds it and starts it; state format 59, shape fields 22, `icheme-51`, and the
simulator's run results at format 5, which holds a column's request in the wire's bytes), and the column thread's part
(`ABSORBER_EQUIPMENT_PLAN.md`, `V3AbsorberRun`, the amine model to 200 bar, a high-pressure flash fix, the sour water sweep
solving whole). In work: the review of C6b by the column thread (`COLUMN_PLAYER_SIDE_REVIEW.md`), the review of the column
thread's part by a fresh reviewer, and at `amine-kernel` the test world's treating plan (`TEST_WORLD_TREATING_PLAN.md`),
then W1 and the hydrocracking unit's retune. The C6b files stay `amine-kernel`'s until that review's findings are closed.

Decided, 2026-12-26 10:25:

- `COLUMN_PLAYER_SIDE_REVIEW.md` (the column thread's read of a4 and C6b: 4 defects, 2 risks, 5 notes, 26 sites for A2). `amine-kernel`
  fixes F1, F3, F4 and F7 to F11 before the absorber's plant side starts. F2 and F6: a column in amine service under vacuum takes
  a vacuum pump, and the steam ejector is refused there with its reason (S33). F5: an unknown service name is repaired to
  hydrocarbon, as a kettle's service is, with the alias rule written at the enum; the letter of the saves rule ("never discard a
  fact") is not kept there, by that precedent: open to the owner's veto.
- `TEST_WORLD_TREATING_PLAN.md` (`amine-kernel`): its six questions as picked. No knock-out drum; the acid gas ends in a void that
  stands for the Claus unit; the let-down is at the absorber; the condenser stands at 60 °C so that the loop loses water and one
  make-up is enough; 8 MW of constant reboiler duty; the regeneration unit (T1.1 to T1.4) is built before the absorbers.
- Order at `amine-kernel`: the review's fixes, then W1 with the hydrocracking unit's retune, then T1.1 to T1.4. W1 reaches the batch
  branch only with its retune.

Decided, 2026-12-26 11:30 (`ABSORBER_EQUIPMENT_PLAN.md` section 12, Q8): **an absorber has no gas set.** It takes the gas that comes, as a
real one does behind its compressor and as a trickle-bed reactor's feed does in the mod; the player sets the solvent's flow, in kg/s
(`solventFlow`, the optional field of facts schema 37, in place of the ratio `solventPerFeed` decided before). A gas set that caps would
throttle a recycle loop unless the player set it above the loop's flow and designed the column for that. The test world's plan loses
its factor of 1.2. A column whose design pressure is above what the loop gives takes no gas: the player is told so by a notice.

Decided, 2026-12-26 11:45 (the form superseded at 13:35, below): **the draw of two liquids at a bottom nozzle** (found by `amine-kernel` on the hydrocracking unit retuned
for W1, `83febe3bd`: the island of both stages holds while the unit comes up). *Read* by me in `PhaseDraw.Segment.mixed` and
`StepEquations.capacities`: a bottom nozzle asks each liquid for its equal-volume share and takes the one that runs out at its stock
over the step, so 5 kg of free water under a draw of 34 kg/s leave within one step of any length, and a halved step doubles the
water's share of the line (up to about 55 % by mass under 0.27 s). *Measured* by the thread on the saved hold: the feed line at 50 %
water, 512 K for 609 K; the job solves once the draw is limited. *Candidate*: that this loop started the hold. The law is to become
S34 (the thread's form A): the smaller liquid's share of the nozzle's volume flow is its layer's height over the nozzle's bore, at
most one half; the stock over the step stays only as an upper limit. A boot on D-504 is not the fix (no plant is laid out around an
engine fault). It is built by `amine-kernel` after the absorber, from a plan (`BOTTOM_NOZZLE_DRAW_PLAN.md`) that I review first; it
changes the network solver's files (`PhaseDraw`, `StepEquations`), so the pressure swing batch gets a notice before it is built.

Decided, 2026-12-26 13:35: **S34 becomes the draw by layer** (`BOTTOM_NOZZLE_DRAW_PLAN.md`, `c9deb6d32` on `claude/amine-column-plant`,
by reading). The plan found the owner's decision D3 B of 2026-11-17 (`2026-11-17-dynamic-settling/DYNAMIC_SETTLING_PLAN.md`, sections 5
and 7, taken and never built): a settled vessel's bottom outlet gives the heavier liquid first. So the lower liquid's share of the
nozzle's volume flow is its layer's height over the window the nozzle sees (its bore, or the liquid's whole height where that is
less), up to all of the flow; my "at most one half" is withdrawn. For a thin layer (D-504: 1.6 mm at 0.4 kg/s of water) the numbers
are the same. It changes what a bottom nozzle gives from every vessel that holds two liquids: the lower one, then the mix within
one bore of the interface, then the upper one. The bore is the run's narrowest section. D3 B's own package names one hold campaign
of at most 200 seeds; it runs once, in the build, after the absorber.
The plan as revised (`738ea50b0`, filed in this folder) is accepted. The turbid half of D3 B is not in the fluid step (no vessel
holds a dispersion band), so it stays an open item of the dynamic settling batch. No test world drum settles differently under it.

Decided, 2026-12-26 (during A2, on the column thread's plant test of a running absorber): **when an absorber asks a new solve** (S35).
*Measured* by the thread: a gas swinging by 20 % of the design asked 40 solves in 240 cycles, the most the spacing allows; and fresh
solves at a fixed solvent give 3.6 ppm of hydrogen sulfide at the design gas, 6.7 at 1.1 times, 54 at 1.2, 340 at 1.3, while the rule
of section 4 (gas by from 5 % short of solvent) read 252 at 1.1 and 711 at 1.2. So: gas goes by untreated only where the solvent
would pass its limit loading (0.376 there, from the amine model at the sump's temperature, saved with the table); and a band's
crossing counts once it has stood, 6 cycles toward a heavier load and 60 toward a lighter one. The standing count is a property of a
band, 0 for every band of today's columns. The thread's script gives about 1 solve in 240 cycles for the swing and at most 47 ppm of
error; the plant test measured 0 to 8 solves and at most 48 ppm shown (the S35 row has the numbers).

Decided by the owner, 2026-12-26 13:35: **the full scope stays** ("Keep full scope", to my proposal to move the bottom nozzle's draw
law with W1's retune and the stripper's plant side to follow-up batches). The order below holds. From here: no package outside it is
opened (a finding off the path is noted, not built), and a package gets one review, by the other thread, with its fixes in the
thread that wrote it.

Decided by the owner, 2026-12-26 13:40: **a waiting thread may write code without running Gradle** ("Yes, write only"). So "one active
build thread" means one thread that compiles and tests at a time. `amine-kernel` writes the draw law's code now (its plan's steps 1 and
2, on `claude/amine-column-plant`, not compiled, not run) while the absorber is built; it compiles and proves it when it is the build
thread. The pressure swing batch has its notice (its branches change no file under `science/fluid/network`, read 13:40).

Decided by the owner, 2026-12-26: the absorber keeps the tray column's model ("Keep tray column"); no 3D model of its own.

State, 2026-12-26 13:20: the fixes of `COLUMN_PLAYER_SIDE_REVIEW.md` (F1 to F11, `e3ea05adf`, `7f001e98c`) are merged into the batch
branch (`16196ecd9`); select's picks since `8f1030805` passed on them (741 classes, 5,106 tests, the thread's stored results). Step 1 of
the order below is done; step 2, the absorber as equipment, is next. `amine-kernel` holds and writes `BOTTOM_NOZZLE_DRAW_PLAN.md`.

State, 2026-12-26 15:05: **the absorber as equipment is merged into the batch branch** (A2.1 to A2.7, F1b and its band, `049a52383` to
`83032723e`; as built: `ABSORBER_EQUIPMENT_PLAN.md` section 13). The thread reports select's 435 picked classes green, 10 world tests
by batch name, among them one that builds an absorber and presses Start; its stored results show no failure. No client look yet. A
reviewer reads the diff; the fixes are the column thread's. `amine-kernel` now builds and proves the draw law (S34), then W1's retune.

Decided, 2026-12-26 15:25, on `ABSORBER_EQUIPMENT_REVIEW.md` (a reviewer's read of A2: 5 defects, 3 risks, 12 notes; conservation, wire,
engine schedule and crude columns found right). All findings are fixed by the column thread. Rulings beyond the proposed fixes:

- F2: liquid hydrocarbon that arrives with the gas is split at the gas nozzle and joins the bottoms, as D10's first row says, and it
  counts in the foaming tendency with the solvent's own oil, as D10's third row says ("feeds' oil and condensing load").
- F6: the first solve is asked once both streams have been taken for 6 cycles in a row; the rule "more than 50 % over" goes; a changed
  solvent set asks a solve at once, as every set point does. S35's two standings stay.
- F7: the loading band takes the two standings; the composition and enthalpy bands stay as they are.
- N1: regenerators do move with A2 (foam and the clean factor in the request, the sizing on 0.85): each moved value is stated with its
  old value, new value and bound in the review's State column.

State, 2026-12-26 16:15: **the draw by layer (S34) and W1's retune are proved** on `claude/amine-column-plant` (`59a1f6ea5` to `9bb4b7077`),
by the thread's report: the code move alone left 6,999 tests exact; the law's picks pass and move only the claims written for the old
draw (`ProcessOutletTest`, `PhasePortPriorityTest`); the held job of the hydrocracking unit solves in its budget (22,106 residual
evaluations for 53,516 and out of time); the unit comes up with no island held. *Measured* by me: the campaign's 68 watch seeds against
the stored lane with `compare.mjs`, no new hold, none refused. D-501 of that unit holds 10 % of its height, not 5: at 5 % it carried
16 % of its wash water with the oil (1.52 of 1.80 kg/s left by the boot; 1.794 at 10 %), and the ammonia slowed R-502. The unit's last
product then arrives 5,785 ticks after the settings, of the 6,000 allowed. The branch reaches the batch branch after it has merged the
absorber and its picks pass. The absorber's review fixes are written by the column thread and are being tested.

State, 2026-12-26 16:45: **the absorber's review fixes are merged, tested** (`9029a6110` to `39a5e88a8`; select's picks since `adc22ba60`:
679 classes, 4,622 tests, no failure, counted by me in the thread's stored results; ten world test batches by its report). Measured by
the thread: a regenerator's flood on clean solvent goes from 0.610 to 0.642 (the 30 kg/s check regenerator at 1.8 m; the clean factor
0.95); a swing of the gas's hydrogen sulfide from 0.52 to 0.63 % asks no solve; gas first or solvent first both end at 3.594 ppm with
one solve each, without the 50 % rule; the trays' flood cuts U-300's gas at 7.3 times its design. Found while testing, and to be fixed
in the route's start (T1 of the review): an absorber's first solve fails where the solvent is no warmer than the gas (the treater:
gas 45 °C, solvent 25 to 45 °C fails, from 47 °C solves); until then its gas goes by untreated. T2 and T3 of the review are open items.
`amine-kernel` has Gradle and builds U-600 (T1.1 to T1.4, written); the column thread writes T1's fix, then the sour water service's plan.

Decided, 2026-12-26 17:00, on `SOUR_WATER_SERVICE_PLAN.md` (the column thread, `ace51fb19` on its branch): the stripper as a player's column
is a third service of the tray column, `SOUR_WATER`. The feed's ions become moles in the inlet's account each cycle and ions again in
the bottoms, both booked as conversions. No new format number. A kettle or live steam at the sump, both; the bottoms' ions by the
network's own records, the trays by Edwards' law; no drawn ammonia water; solid ammonium bisulfide at a cold condenser gets a notice
and no deposit, and the notice only if its temperature comes from a sourced constant.

Decided, 2026-12-26 17:15: **the lean solvent pumps of the test world** (`amine-kernel`, building U-600: it comes up by itself, all marks
at 1,986 ticks, lean loading 0.0033 at rest, measured by the thread). *Measured* by it: a plunger pump whose drive holds a discharge
pressure does not speed up when the valve behind it asks for more flow (P-603 stayed at 14.02 kg/s for a set of 17). A plunger pump's
speed sets its flow, and its pressure is the system's: 250 bar for 0.4 % of speed against a valve that holds a flow. So the plant
takes the scheme a real one has: each lean pump runs at its design flow with the 20 % spare, and a spillback line to D-602 with a
valve that holds the discharge pressure carries the rest; the absorber's solvent valve is the one knob. No engine change: a fix that
read the valve's set through the pipe is against the owner's rule on control links. That a pressure-holding drive on a plunger pump
says nothing to the player is an open item for the owner.

State, 2026-12-26 17:20: **the batch branch holds W1 with the hydrocracking unit's retune, the draw by layer (S34) and the regeneration
unit U-600** (T1.1 to T1.4; merge of `c6f917a1a`). By the thread's report: U-600 comes up by itself, every mark by 1,986 ticks, lean
loading 0.0033 at rest, levels at their sets, mass, amine and sulfide closed; the world of four units comes up with no network held
(last marks at 4,257, 5,701, 5,785 and 1,986 ticks of 6,000). The lean pumps hold 1.2 times their absorber's solvent and a spillback
holds each discharge pressure: with U-400's solvent set at the design, 15 % up and at half, its flow is 14.100, 16.215 and 7.050 kg/s
and the other two do not move. Counted by me: its last stored run, 55 classes, 387 tests, no failure. In work: the column thread
tests the first solve's fix (T1 of the absorber's review) and the sour water service it wrote (`SOUR_WATER_SERVICE_PLAN.md`, W-a to
W-h); `amine-kernel` writes the three absorbers and the lines between the units (T1.5 to T1.7).

State, 2026-12-26 17:55: **the batch branch holds the sour water service (W-a to W-h, live steam included) and the fix of an absorber's
first solve** (merge of `a1b9ea314`). By the column thread's report: the treater's first solve settles in one call with solvent from
25 to 45 °C at 1.0, 1.35 and 2.7 kg/s; 16 regenerators and 96 of their cycles are the bits of the build before; the reference stripper
leaves 572.7, 154.9 and 46.8 mg/kg of ammonia at 2.5, 3.0 and 3.5 MW (plan 573, 155, 47), the same with its sulfide arriving as
bisulfide; moles, mass per station, the ledger and energy close within 1e-9; 5,753 tests in 849 classes and ten world test batches.
Counted by me: its last stored runs only, 31 classes, 263 tests, no failure (the earlier ones are overwritten). Not rendered: the
service's screens. In review: the sour water service (a reviewer, read-only). In work: `amine-kernel` has Gradle and builds T1.5 to
T1.7 (the three absorbers and the lines to U-600, written); the column thread writes the guide package G1 (the thread it was planned
for is archived).

Decided, 2026-12-26 17:55: **a valve edit's buffer refill is not booked** (`amine-kernel`'s question). Read: `PassiveNetwork.withJunctionStates`
sizes a carried junction's buffer again and books nothing, by the owner's decisions D46 (2026-10-13: a buffer is a virtual holdup, not
inventory) and of 2026-10-19. The mint rule is for a junction's first fill. No engine change; the treating unit's test closes its
balance over vessels and boundaries with the junction term, as the engine's own tests do.

Decided, 2026-12-26 18:05: **a sheet with a solved absorber could not be stored** (`amine-kernel`, *measured* in the unit tests of U-300
and U-500: `EncoderException`, "The column's wire form has no tray efficiency"; a defect the absorber as equipment left). *Read*: an
absorber's solve leaves the Murphree efficiencies it found in its result's input, `ColumnWire.writeInput` refuses such an input, and
nothing under `client/` or `science/flowsheet/` reads them but `ColumnSizing`, which takes them off. The rule: a display's input is
what was asked, a fact; the efficiencies are state of the solve. The sheet's absorber makes its display from the asked input, as the
calculator's and the plant's absorbers are sent; the wire's refusal stays, because an input that holds efficiencies is solved once
with them (`V3AbsorberEfficiencies`), and a stored one that reached a request would solve a changed gas with old values. No wire or
format number. Built by `amine-kernel` in its Gradle turn, with a test that stores and reads back such a sheet.

Decided, 2026-12-26 18:20, on `SOUR_WATER_SERVICE_REVIEW.md` (a reviewer, by reading: 4 defects, 4 risks, 12 notes; conservation, the
saved formats, the engine schedule, the two laws at the sump and the salt constant found right; F1, F2 and F4 read by me as well):
- F1: a refused state holds what `drifted` reads (the two charges, the gas content, the amine's anion, the foaming factor), and one
  method answers "the same state?" for the table in force and for a refused state, in both services.
- F2: the service gives the words for what does not boil; a passing column whose set steam did not come says so (STEAM_SHORT).
- F3: the feed nozzle's corrosion spot takes the feed as the network carries it, its ions in the tags, as a pipe and the sheet do.
  Open item for the owner, not built: no line counts ionised sulfide for the ammonium bisulfide attack (0.06 mm/year for 0.27 with
  the ions counted, the reference water at 5 bar), since W1 made most of a sour water's sulfide an ion.
- F4: the bottoms' moles per mole of feed count the live steam's water. R2: one threshold says whether a feed holds gas.
- R1: accepted as simplification S36 (section 6). R3: the known failure stays at a deadline, as ruled for the duty continuation
  (`ABSORBER_RUN_REVIEW.md` F6), and its reason says the last start ran out of time; both callers.
- R4 and the notes N1 to N3, N5 to N9, N12: as proposed. N4, N10, N11: nothing.
The column thread writes the fixes after the guide package, and tests them in its next Gradle turn.

State, 2026-12-26 18:45: both threads stopped on the usage limit and the app was restarted; both work again. On `claude/amine-column-plant`
(`amine-kernel`, Gradle): a sheet with a solved absorber is stored (`bdde14f90`), T1.5 to T1.7 compile and the three sheets settle
(`bfa03d080`); the world runs are open. On `claude/determined-bhabha-7db0eb` (the column thread, no Gradle): the guide package G1 (the
Field Guide's chapter Gas treating, seven read steps, 16 terms; five refusals of the sheet say what to do) and every ruling of the
sour water review, written and not run by Gradle. Decided on its open points: seven steps stand; the salt is named ammonium bisulfide
everywhere, as the tag and the corrosion mechanism are; this batch's refusals written in Java end with what the player can do; a
running amine column shows the acid gas in the solvent that leaves, in mol per mol of amine, as the sheet does.

Decided, 2026-12-26 19:50: **U-400 and U-500 miss the 6,000 ticks with their absorbers in the loop** (`amine-kernel`, *measured*, each
unit alone, tip `1312f1f0d` of `claude/amine-column-plant`: U-300's last mark at 4,829 ticks for 4,257; U-400's distillate and
levels and U-500's products not by 6,000; sheets, stored cases, 2,262 picked tests, six game test batches and U-300's review pass;
the joined world not run). Two causes. (1) *Read* by me: `ColumnOperation.giveRate` aims every outlet at half of a 24-cycle buffer,
a time constant of 12 cycles, so the recycle compressor gets its treated gas about 1,000 ticks late. That is a receiver's level,
and the top vapour of a column with no condenser has no receiver: simplification S37 (section 6), built by the column thread.
(2) *Measured* by the thread, cause not known: the treated gas stops for 100 to 200 ticks when a solved table takes force (T-401,
T-502, and T-502 again at tick 3,700, after which R-501 loses its hydrogen and P-501 stands about 1,000 ticks). `amine-kernel`
diagnoses it by reading and its stored traces. The limit of 6,000 ticks is the owner's rule and is not raised. The plant thread's
branch is not merged until T1.5 to T1.7 are proved. `bdde14f90` (a display's input is what was asked) is accepted. The column
thread has Gradle: its review fixes, the guide package, then S37.

Decided, 2026-12-26 20:15: **the treated gas's stop at a new table** (`amine-kernel`, by reading and its traces; commit `4e5775eaf` on its
branch, a first form, not run). *Read*: a column's outlet gives nothing while its line's network lacks one compound of its account
(`ColumnOperation.outletPlan`) and asks for the longer list; in the cycle where a new table takes force the ask comes with the next
planned slice, up to one cycle later. An absorber is the first column whose product flows before its first solved table. *Measured*:
X-401's and X-501's inlets got no hydrogen in that cycle; R-501 then fell under its hydrogen permissive and P-501 stood about 1,000
ticks (400 without gas, 300 the permissive's timer, 300 the pump and the empty line: the permissive stays). The rule, one for every
column and outlet: an outlet gives what its line's list carries of its account, at that share of its rate, and the rest waits at its
own enthalpy until the list has grown, as the cut units have it. Not taken: an absorber's outlets naming every compound the unit
holds, which would put the amine and the bound compounds on the recycle gas loop's list. The column thread builds it after S37.

**Owner's decision, 2026-12-26 20:30: one model for all.** Asked what a column does with a mixture of everything, the answer was that
the player sets one of three services and a feed outside it is refused or solved with part of its chemistry left out. The owner
chose against that: the service a player sets goes, and one water chemistry covers the amines, ammonia, hydrogen sulfide, carbon
dioxide and the strong ions together, with oil as a second liquid; a column takes its chemistry from what it holds. Its plan is
`UNIFIED_AQUEOUS_MODEL_PLAN.md` (in work, the merged law run on real inputs first). What stands under any model goes on meanwhile:
S37, the fix of the gas stop, the sour water review's fixes, the equipment of T1.5 to T1.8.

**Owner's rule, 2026-12-26 21:00, for every reaction model.** "All reaction model needs to be developed with this in mind. Actually
computed combination in practice can be based on compound matrix of a given system for the sake of performance." So the one water
chemistry is not a law written for four bases: reactions and species are records, one solver solves them, and a plan compiled once
per system from the compounds it holds says which species and reactions exist there and which exact algebra is the cheapest. The
amine law and the sour water law become records of it. Asked whether that is the column's tray liquid alone, the owner answered:
"Yeah I mean whole network". So the one model serves the fluid network's drums, pipes and vessels and the columns alike; the
network's own ionisation records and its plan per island are its starting point. `UNIFIED_AQUEOUS_MODEL_PLAN.md` puts the stages
and what each moves to the owner.

**One active build thread** (the owner, 2026-12-26 10:40: "use only 1 active build thread"). The table's parallel rows above no
longer run side by side. The order, one thread building at a time, the other holding or reading:

1. `amine-kernel`: the fixes of `COLUMN_PLAYER_SIDE_REVIEW.md`; it then stops.
2. `column-service-property`: the fixes of `ABSORBER_RUN_REVIEW.md`, then A2.1 to A2.7 and F1b (the absorber as equipment).
3. `amine-kernel`: the draw of two liquids at a bottom nozzle (S34), W1 with the hydrocracking unit's retune, T1.1 to T1.4 (the
   regeneration unit), then T1.5 to T1.7 (the absorbers in the three units, the lines between them).
4. `column-service-property`: the sour water service on the plant side; then `amine-kernel`: T1.8, the stripper in the world.
5. `amine-law`: G1 (pages, the Field Guide chapter, translations).

One thread at a time owns the plant's column files: `amine-kernel` through C6b, then `column-service-property` through A2,
F1b and the sour water service.

The absorber's frame (2026-12-26, mine, open to the survey's findings): it is the tray column a player already builds, with
neither a condenser nor a reboiler in its assembly. The role comes from what is built; the service fact says which
property model. No new block or model unless the column kind cannot stand without its exchangers. Its efficiencies, its
carry-over and its condensing load come from the last accepted profile (D6). Built with everything on, it comes up by
itself: gas without solvent passes untreated with a notice, solvent without gas passes.

`ABSORBER_EQUIPMENT_PLAN.md` (the `column-service-property` thread, `11778dd8c`) is accepted, 2026-12-26. Decided on its
questions: the amine model's limit goes to 200 bar (S31; the residue and hydrocracking units stand at 145 and 131 bar);
"no condenser" is a fact of the design, `Condenser.NONE`; the solvent's set point is an optional field of facts schema
37; the lagged numbers are not saved; foam derates in the solve and a band asks the next solve, `Rooms.trays` stays the
fouling's alone (the solved flood fraction already holds the factor); a lean oil absorber is allowed where no water is
on the axis, if a run case shows it needs no code of its own; the cycle's rule for two inlets keeps a margin of 5 %.
The purifier stays downstream of each absorber (the owner, 2026-12-25).

Decisions on C6 (2026-12-25, from the survey's questions): a column's service is a fact the player sets (hydrocarbon,
amine solvent; sour water later), and which amine it is comes from the feed; a feed that does not fit is refused with
its reason; no blended solvents in a column (a second amine above 1e-3 of the first is refused). In amine service a
cycle that passes (no table, or a refused solve) takes the reboiler's duty into the bottoms up to the solvent's
boiling point, so that a cold loop warms through its exchanger and boils by itself (S22). An idle condenser's
remainder closes on the bottoms' energy. The chloride tag is the law's strong anion and stays in the bottoms. A
feed's oil goes to the bottoms through the split table's rows. One limit of 32 advisory lines, warnings first.

## 5. The column's changes, with their sites

Paths under `src/main/java/com/wormzjl/icheme/science/column/v3/` unless named.

### C1. The property model as an interface

- What exists. `thermo/V3ThermoModel` (five methods) is what `V3MeshResidualEvaluator`, `V3AcceptanceAuditor`,
  `V3StageEquilibriumRatios`, `V3FloorLift`, `V3ColumnInitializer`, `V3EnergyShiftPredictor`, `V3HeatFeasibility`,
  `V3ColumnDutyLedger`, `V3CondenserPhaseTransition`, the finite-difference Jacobian and the Newton read.
  `V3BlockJacobianAssembler.assembleLocal` uses `V3ThermoDerivatives` where a model has it and central differences
  through the interface where not (`localProbe`), so a model without derivatives already solves.
- Typed to the final class `V3PengRobinsonThermo` today: `V3AttemptLoop`, `V3ColumnCalculator` (built at three
  sites by `fromRegisteredPackage(input.packageId())`), `V3ContinuationLadder`, `V3FeatureRamp`,
  `V3HydraulicPublish`, `V3LearnedRoute`, `V3OperatingDomainValidator`, `V3TrayHydraulics`,
  `V3ColumnStreamProperties`, `V3ColumnResult`, `V3Admission`. They read more than the five methods: the dataset
  revision, the pressure range, advisories, molar mass, critical constants, acentric factor, standard density.
- The change. One interface `thermo/V3ColumnProperties extends V3ThermoModel` with exactly those reads (compile
  decides the list); `V3PengRobinsonThermo implements` it; one factory `V3ColumnProperties.of(input, catalog)` takes
  the place of the three `fromRegisteredPackage` sites; the eleven classes take the interface. The auditor's three
  `instanceof V3PengRobinsonThermo` branches (advisories, the data-range check, the carry-over check) become
  interface methods, so no model skips them silently.
- Exact results. The PR78 object is the same object behind a wider static type: no arithmetic moves. Proof: a
  pass-through decorator in the test tree that forwards every call, derivatives included, gives the same state bits,
  digest and streams on `V3TestInputs.mediumCrudeInput`, `mediumCrudeDry` and one aqueous input; a second decorator
  that hides the derivatives is accepted within the closure (the finite-difference path), not bit for bit.
  `V3IdentityTest` and `V3ExactWarmStartSweepTest` stay green.
- Pitfall: `V3PengRobinsonThermo` asserts its workspace's owner; a decorator hands out the inner model's workspace.

### C3. Total reflux

- What exists. `V3ColumnSpecification.OrganicRefluxRatio` is reflux over the liquid distillate (the record's comment
  says otherwise and is corrected); the fraction of the condensed liquid that returns is `R / (1 + R)`, written out
  in six places: `V3MeshResidualEvaluator.organicRefluxFraction`, `V3ColumnInitializer`, `V3FloorLift`,
  `V3AcceptanceAuditor` (twice), `V3TruncationSupport`, `V3ColumnStreamProperties`.
- The change. A record `V3ColumnSpecification.TotalReflux` under the same controlled quantity: all condensed liquid
  returns and the vapour is the only overhead product. One helper gives the fraction to the six sites: the old
  expression for a ratio, exactly 1 for total reflux. The condenser branch is `TWO_PHASE`; the system stays square,
  the vapour is the outlet.
- What must learn it: the classical seed (it divides by `1 − f` and wants a distillate above zero at four sites),
  `V3ColumnStreamProperties` (no `distillate_liquid` stream; consumers already take a missing stream),
  `V3LiquidSupplyScreen` (it uses `R × D`), `V3DegreeOfFreedomLedger`, `V3InputDigest`, `ColumnWire` (a new enum
  value by name; the column's wire gets no compatibility work), the labels.
- Ruled out: a large finite ratio in its place. The seed sets the reflux to `(1 + R) × 0.2 F`, so a ratio of 100
  starts twenty feeds of reflux.
- Proof. The ledger's structural rank; on the pilot aqueous catalog a water and ethanol column with nitrogen in the feed,
  so that the condenser is two-phase with a vapour product (no test covered that before): every component closes with
  no distillate stream; a ratio R leaves a distillate that falls as 1/(1 + R), and at 1e10 it agrees with total reflux
  within the closure (a ratio of 200 still sends 0.18 mol/s out, so it is not the comparison).
- Built (2026-12-25, reviewed): the wire, the sheet's door and the editor refuse the new record until C6 gives it a wire
  form; the record's reader in `ColumnOperatingPoint` is C6's too.

### Exact results

A change that generalises keeps the crude path's floating-point order: the primary feed is not folded into a loop
(C5 adds extra feeds after the existing terms), a null efficiency vector takes the old equilibrium row and cache
(A1), the aqueous seed is its own class chosen by service (C4). Each package states which references it ran.

## 6. Simplifications and additions, for the owner's veto

| # | Simplification | Effect |
|---|---|---|
| S1 | One bound compound per amine and gas, one to one, though MEA's and DEA's carbamate takes two amines per CO2 | The law still counts the carbamate; only the network's free-amine count is high, by up to the bound CO2. It moves the amine's vapour loss, not the loading |
| S2 | The heat of absorption is one number per bound compound with its heat capacity, not the law's own slope | MEA with CO2: −85 against a measured −81 to −102 from 40 to 120 °C; it falls to −61 at a loading of 0.5 as bicarbonate forms |
| S3 | Pipes and exchangers do not exchange (D7) | None ahead of the regenerator's letdown at the stated pressures |
| S4 | Replaced by S54, 2026-12-28: the regenerator's and the stripper's trays were equilibrium stages | See S54 |
| S5 | Sour water's ions are tags without mass (D8) | 2 % of the sour water's mass at 2 wt% ammonium bisulfide |
| S6 | H2S's tray efficiency is what the two films give, 0.7 to 0.9, not the 0.50 to 0.56 a plant model used | An H2S specification with about two thirds of a real absorber's trays |
| S7 | In the rate law the solution has water's Henry constant for CO2 and water's surface tension, and H2S diffuses as CO2 | The interface area about 10 % low; CO2's physical solubility in the amines was in no readable source |
| S8 | The published equilibrium parameters stand, though a refit halves MEA's misfit (D1) | CO2 over MEA reads 1.3 to 1.7 times high above a loading of 0.25: 0.01 to 0.03 in loading |
| S9 | Degradation runs on the corrosion year, 17.5 times real time at the default | In real time a week of play loses under 0.1 % of the amine |
| S10 | DEA's rate constant takes MEA's temperature factor | No DEA value above 25 °C in the zwitterion form |
| S11 | No reclaimer and no antifoam | Clean-up is a drum, a filter and a bleed |
| S12 | Above 35 wt% MEA, 40 wt% DEA or 50 wt% MDEA the interaction terms stay at the cap strength's (D1) | None inside the guideline strengths; beyond them the law stays monotonic instead of following the published fit |
| S13 | The network's viscosity of an amine solution is the kernel's mixing rule, 36 to 88 % low; the tray rate law takes Weiland's correlation | Line pressure drops a little low; no effect on the absorber's rates |
| S14 | Hydrocarbon that condenses inside an absorber counts for foaming but stays in the solve's vapour | The treated gas leaves with it and drops it in the next line, not in the rich solvent |
| S15 | A light paraffin liquid (C5 to C9) foams a fifth as much as heavier oil or an aromatic | The laboratories find pentane to heptane neutral; plants report foam from condensate. A player who feeds pure hexane gets little foam. Kept by the owner, 2026-12-25 ("Keep it weaker") |
| S16 | One foaming law for the three amines; no antifoam | The one comparison read has MDEA foaming more than MEA |
| S17 | MDEA's ideal-gas heat capacity carries 75 J/(mol K) more than its record's fit (K1) | Without it a 50 wt% solution's heat capacity is 7 to 10 % low; the vapour that carries it is under 0.1 % of the gas |
| S18 | One pair constant, −0.045, between any two amines' compounds (K1) | A blend of two amines stays one liquid (MEA with MDEA split in 162 of 216 states without it, 7 with it); blends are not otherwise fitted |
| S20 | The tray's interface area is a blend of Zuiderweg's spray and froth fits across their switch | At the switch the geometric mean of the two; outside a factor of 2 of it each fit alone |
| S21 | An absorber's sump is a stage in heat and water equilibrium with the entering gas, with no acid gas transfer | The gas does not bubble through a sump; the stage costs the gas a little water and heat |
| S22 | In amine service a passing column heats what passes with its reboiler, up to boiling; other services pass unheated as today | A regenerator fed below about 40 to 50 °C would never start otherwise. The same law for every service would move crude columns' passing states: an option, not built |
| S23 | In amine service a column's trip measures its departure against the reboiler's duty, not the condenser's | A regenerator's condenser duty is a small remainder, so half of it is a tight trip: 12 to 29 passing cycles on the way up, with rich solvent sent to the lean line. The larger of the two duties for every service would move crude columns: an option |
| S26 | A liquid under half water by moles (MEA above about 77 wt%) has no water of its own and exchanges nothing. (Until stage A2 only the larger of two amines in a vessel exchanged its gas; now every amine of a water does.) | A nearly dry solvent in a vessel keeps the gas it holds, with a notice. Outside the law's range the exchange goes on by extrapolation, with a notice (review F2) |
| S27 | An amine holds acid mole for mole; the share of the acid beyond it attacks by the water's own mechanisms, the rest by the amine's law, and the two add | No step from water to solvent. Water at 60 °C under 1 bar of CO2 falls from 1.39 mm/y to under 0.001 at 1.2 wt% of MEA. Before: a threshold at 1 wt%, a factor of 10,000 there, and no acid attack on an amine with too much hydrogen chloride |
| S28 | The sulfide film comes on in line from 2.5 % to 5 % of H2S in the CO2, and goes in line over 0.05 of loading past its limit | The sources give a rule of thumb, not a law. 30 wt% MEA at 110 °C: 0.04 mm/y at 0.35, 0.39 at 0.375, 0.79 at 0.40; before, a step from 0.04 to 0.69 at 0.35 |
| S29 | A vessel that is not rigid keeps its internal energy when an amine takes up or gives back gas: the ambient's work on the changed volume is not applied | 3 to 4 % of the heat of absorption, in an open tank only; a rigid vessel is exact. The account exchange does the same |
| S30 | Closed by stage A2 (2026-12-26): the ammonium of a vessel's water stands in the same charge balance as its amine and its chloride | None |
| S31 | The amine model runs to 200 bar (75 before, the pressure of its proofs) without a pressure term on the dissolved gas | The true pressure of hydrogen sulfide and carbon dioxide over the solvent is 7 % above the shown one at 50 bar, 21 % at 145 bar and 30 % at 200 bar (35 cm³/mol, 45 °C); the shown one reads low by 6, 17 and 23 %. A treated gas shown at 1.0 ppm is 1.2 at the residue unit's pressure, and the solvent holds some 10 % more than it would. The term would move every absorber's result |
| S32 | An absorber's tray hydraulics take an ideal gas's density, and the tray rate law a partial pressure where a fugacity belongs (both older than the 200 bar limit, which makes them larger; `ABSORBER_RUN_REVIEW.md` F10) | In a hydrogen loop at 145 bar the gas's compressibility is 1.05: flood reads 2 % low. In a gas of 30 % carbon dioxide in methane at 145 bar it is 0.74: flood reads 16 % high, and the hydrogen sulfide at the interface about twice too high, so its tray efficiency reads low. The equilibrium itself uses the cubic's fugacities. Not changed: the three test world loops are hydrogen |
| S33 | A column in amine service under vacuum takes a vacuum pump; a steam ejector is refused there, with its reason | A column that returns all its condensate has no water outlet for the ejector's condensed steam: it would thin the solvent (the review's estimate, not run: 1 to 2 kg/s into 30 kg/s) and take about 0.3 MW off the condenser's reading. A regenerator runs at 1.5 to 2 bar; few players put one under vacuum |
| S34 | Built 2026-12-26 (`BOTTOM_NOZZLE_DRAW_PLAN.md`, section 11): where a vessel holds two liquids, a bottom nozzle draws the lower one at its layer's height over the window the nozzle sees (its bore, taken as the run's narrowest section, or the liquid's whole height where that is less), up to all of the flow. It carries out the owner's D3 B of 2026-11-17 | A real nozzle draws both layers once the interface is within a critical height of it (about 0.17 m for 0.045 m³/s); the bore stands for that height. D-504 of the hydrocracking unit settles at a 1.6 mm layer and 0.4 kg/s of water in 34 kg/s (the thread's figures, computed). Today both liquids leave in equal volumes and the scarcer one at its stock over the step, which depends on the step |
| S35 | In build: an absorber's table stands on the heaviest load it has seen. A load 5 % heavier asks a new solve once it has stood 6 cycles, a lighter one once it has stood 60; between solves gas goes by untreated only from 5 % under the solvent's equilibrium loading (the cycle's own margin) | *Measured* by the column thread in `AbsorberRunTest`, gas at 1 ± 0.2 of the design over 240 cycles: 0 solves at a period of 40 or 60 s and 8 at 300 and 1200 s, where the rule before asked 40. The treated gas then reads 3.5 to 42 ppm of hydrogen sulfide (300 s) and 2.9 to 48 (1200 s); the rule before read up to 785. A swing shorter than the standing time reads the mean load's table: 3.6 ppm at a peak that a settled solve puts at 54. A real column's solvent hold-up evens such a swing out, so neither number is the truth there. On the table solved at the design gas, 1.3 times the gas reads 410 ppm for a fresh solve's 340, and 1.5 times 1,127 for 1,019 |
| S36 | Built 2026-12-26, open to the owner's veto: in sour water service every tray holds the strong ions (chloride, caustic) at the sump's strength per kg of water. The stripping trays carry about 13 % more water than the bottoms (3 MW on 10 kg/s), so the trays pass down more ammonium than the bottoms' chloride holds, and the sump strips little of the surplus | The stripped water reads high in ammonia by about 8 % of what the chloride holds: 157 mg/kg of 1,920 at 0.10 mol/kg of chloride, 78 of 990 at 0.05, 16 of 246 at 0.01 (the reviewer's tray balance, 9 stages; the run gave 1,905). More duty does not remove it; it errs to the dirty side. The exact form gives each tray the ions by its own water and moves every salted reference by up to 9 % |
| S37 | In build, open to the owner's veto: the top vapour of a column without a condenser has no receiver. Its account holds 4 cycles of its make and not 24 (the column thread's measurement, 2026-12-26: the outlet's island solves up to one cycle after the column's cycle, so at 2 cycles the line never rests and one phase of five cuts a 40 s swing; at 4 it rests and nothing is cut); every product that leaves a reflux drum or a sump keeps 24. The model holds no vapour on any column's trays, nor in a reactor | The treated gas reaches 95 % of its make in 3 to 5 cycles; under the old rule the third cycle gave 24 %, and a shut outlet closed the gas inlet in cycle 15, now in cycle 4 to 5. Neglected: the gas that pressurises the absorber's shell at the start, about 50 kmol in a 10 m³ shell at 138 bar, near 55 s of U-400's recycle gas (my estimate, not run). No steady flow or composition moves; only absorbers change |
| S45 | Built 2026-12-26, open to the owner's veto: the gas feed of a column without a condenser has no vessel at its nozzle either. Its inlet aims at 1 cycle of what the column takes and not 6, so a treated gas's line that takes less than the make reaches the gas's line as back pressure; every other inlet keeps 6. A full outlet of the treated gas is a limit only while it holds back more than 1 % of what arrives: after that it sets the flow and is said no more | *Measured* on the treater, the line at five phases, 1 cycle against 2 and 6. A line that takes 20 % less, counted from the outlet's first full cycle: the gas's line feels it in 3 to 5 cycles, 6 to 8, 21 to 23; 1 % less: 95, 190, 574. What waits in the inlet: one cycle, two, six. At rest 194 to 200 of 200 cycles, 196 to 200, 185 to 194; no 40 s swing of 20 % is cut at any. The line open again passes at most 2.0 times the steady gas in a cycle, 2.7, 5.9. Steady flows stand. Neglected: the gas a real shell packs as its pressure rises |
| S46 | Built 2026-12-26 (`49d40debd`), ruled by the main thread: ammonia's pair with water is the aqueous law's Henry constant (Edwards 1978), the rule every other gas has, one constant k at every strength. A local-composition cell for the pair would be a source for one pair, weaker at 0 °C and unchecked in the hot vapour | *Measured* by direct call, ammonia's fugacity by the cubic over `H m`, before and now, at 0, 1, 3 and 5 mol/kg of molecule: at 40 °C 0.722/1.016, 0.793/1.099, 0.938/1.265, 1.083/1.427; at 110 °C 0.723/0.998, 0.764/1.039, 0.841/1.114, 0.912/1.181. Against Edwards with his own ammonia term (1.142 and 1.063 of `H m` at 5 mol/kg, taken linear below): up to 1 mol/kg from 23 to 28 % low to within 7 % high; at 3 mol/kg and 40 °C from 14 % low to 17 % high; at 5 mol/kg from 5 % low to 25 % high at 40 °C and 11 % high at 110 °C. Sour water holds its ammonia mostly as ammonium, so its molecule stands under 1 mol/kg (the test world's strongest, U-400's, 0.22) |
| S47 | Built 2026-12-27, open to the owner's veto: an absorber asks a solve only of a state that has stood. Every band but a new component's stands 6 cycles past it with both streams alike from cycle to cycle, or 12 cycles where they keep moving; the first solve and the 60 cycles toward a lighter load are as before | A real change of the gas's heat or composition gets its table 6 to 12 cycles (2 to 4 min of process time) later than before; until then the old table reads it. A surge asks none. *Measured*, U-500: a surge asked at once by its enthalpy left T-502 a table that let 300 to 1,900 ppm through for 6 cycles |
| S48 | Built 2026-12-27: a fitting that stands still under a vessel's liquid outlet, on something at least 5 % lighter than what the outlet gives, takes the same mass of that and gives its own to the vessel ([SUCTION_LINE_REVIEW.md](SUCTION_LINE_REVIEW.md)) | The trade takes one cycle; in P-502's line (21 m of 0.25 m pipe, 6 m under D-502) the gas takes about 40 s to rise. A pocket of gas at a high point under the outlet's height is not kept. The fitting keeps its mass, so its liquid is a small volume until it flows, and the gas is pressed into the vessel: D-502 (22 m³, nearly empty) goes up by 5 % once, 2.0 to 2.1 bar, a 1 m³ tank half full on a 0.1 m line by a third (*computed*, time factor 4); a fitting whose gas needs more than half the space over the vessel's liquid does not trade |
| S49 | Built 2026-12-27: a valve that feeds a gas space holds its pressure by the balance of the gas, which the engine reads from the vessels joined to the sensor ([MAKEUP_PRESSURE_REVIEW.md](MAKEUP_PRESSURE_REVIEW.md)) | A real controller does not see the gas its loop holds: it is tuned by hand for the loop's size. Here the engine supplies that, so the player gives the set pressure alone. *Measured*, 10 m³ at 138 bar giving 0.5 to 1 kg/s: within 0.5 % after 12 decisions (4 min of process time, 1 min of play), at most 0.23 % over, 1.9 % where a decision acts a whole cadence late. A reactor's own gas and the lines' are not counted. **Second part, 2026-12-27**: what a machine draws from the sensed side counts too, by its volume flow, so a compressor's suction line without a vessel is held as well, the draw's change carried on for one reading because in a loop it comes round again. *Measured*: within 1 % after 16 decisions on lines alone, 22 to 51 in a loop; a loop filled from empty goes 10 to 33 % over its set |
| S50 | Built 2026-12-27, open to the owner's veto: a stripper's clean foaming factor goes from a sour water's 0.60 to an amine's 0.95 as the amines go from 0 to 0.1 % of the liquid's moles, in proportion; an absorber's stays 0.90 | The two ends are the published factors; nothing published lies between them. A water with 0.05 % of amine reads 1/0.775 of a non-foaming liquid's flood, for 1/0.60 or 1/0.95. No unit of the test world stands between the ends: T-701 holds 3e-6 mol/s of amine, T-601 11 % |
| S51 | Built 2026-12-27, open to the owner's veto: ammonia in an absorber's gas meets the resistance of the gas film alone, `1 - exp(-NG)` a tray, since it only takes up a proton in the liquid | Its share of a tray is above hydrogen sulfide's on every tray and under 1 (`TrayRateLawTest`); under 1e-4 of what ten trays are brought stays in the treated gas (`V3AbsorberEfficienciesTest.ammoniaAndASecondAmine`). Since S54 in strippers too. Left out: the liquid's film where the solvent is short of a proton, a caustic one |
| S52 | Built 2026-12-27 (ruling of 23:08), open to the owner's veto: a column whose trays hold water without a gas passes its feed to the bottoms, warmed by the sump up to its boiling point, and takes no more of the reboiler's duty; it solves when a gas comes (over 1e-6 of the feed's moles) | A real one boils at the set duty, and all of its vapour condenses and comes back: the same bottoms, but the condenser takes the duty the reboiler gives over that point (the reference stripper at 3 MW on 10 kg/s from 95 °C: about 0.85 MW warms the water, 2.1 MW go round). With a condensate parted by a ratio it would give a distillate of clean water, and this one gives none |
| S53 | As built since stage A4, for the owner's veto: a wall's wet carbon dioxide law counts the gas's ions with its molecule, as it does hydrogen sulfide's and ammonia's | *Measured*, a water at 60 °C and 5 bar with 0.3 mol/kg of ammonia and 0.21 of carbon dioxide, pH 8.0: 0.098 mm/y of carbon steel with the ions, 0.005 with the molecule alone, a factor of 19 (17 to 22 over 40 to 85 °C and 0.3 to 1 mol/kg). Neither is the law's own pressure, that of the gas over the water: 0.16 bar, 0.41 mm/y. Option, not built, in [RATED_TRAYS_REVIEW.md](RATED_TRAYS_REVIEW.md) |
| S54 | Built 2026-12-28, open to the owner's veto: every tray that holds water is on the rate law, whatever stands in the water and in absorber, stripper and regenerator alike; without a diameter, and on oil, equilibrium trays. Ammonia is a base with a rate as an amine is. Replaces S4 | *Measured*: the reference stripper leaves 162 mg/kg of ammonia for 133, with carbon dioxide in its water 289 for 127; T-701 53 for 31; T-601 0.0033 in loading for 0.0033; a monoethanolamine's regenerator the same. Left out: gases that do not ionise (at equilibrium), and carbon dioxide's reaction with hydroxide |
| S55 | Built 2026-12-28, open to the owner's veto: the wall at the top of water trays meets the water that stands under the vapour there, the receiver's under the off gas and the top tray's under what leaves it, for no product holds a returned condensate | *Measured* against the solve: the receiver's water within 1 %; the top tray's ammonia and sulfide within 10 % on T-701 and its rate within 1 %, T-601's sulfide 0.012 for 0.029 mol/kg and its rate within 3 % |
| S24 | Sour water's ions carry no enthalpy, in the network and in the stripper alike | No heat of ionisation: about 4 % of a stripper's duty |
| S25 | Only an amine's loss acts in the reboiler's kettles as well as in the column's sump; every other bottom record acts in the sump alone | Option, not built: one hold-up, sump plus kettles, for every record. It moves crude and flowsheet results wherever a kettle meets a cracking or hydrolysis record |
| S57 | Built 2026-12-29 by ruling: a gas that passes its proton at once meets the reversible limit (Olander 1960), for hydrogen sulfide and the mercaptans alike. D6's irreversible limit is its end for a constant without bound. Left out: carbonate and bicarbonate as bases in the film; water's own anion diffuses as the gas, about half its real value | D6's tray (45 wt% MDEA, 45 °C, 50 bar), hydrogen sulfide with 1 % and 40 % of the amine protonated: 0.866 to 0.757 and 0.826 to 0.605 at 0.5 bar, 0.927 to 0.910 and 0.926 to 0.728 at 500 Pa. Methyl mercaptan, which met the gas film alone (0.901): 0.25 to 0.37. Carbon dioxide does not move |
| S19 | A regenerator strips leaner than a plant's at the same duty | The law's high CO2 pressure (S8), and equilibrium stages until S54, which moves a monoethanolamine's loading by nothing: 0.105 at 4.0 MJ per kg of CO2 where a plant stands near 0.2 |

Additions the request did not name: hydrogen sulfide's ionisation and the bisulfide tag in sour water (D8); the total
reflux specification and extra process feeds on every distillation column (C3, C5); heat stable salts through the
chloride tag (D9); the `degraded_amine` tag (D9); one new corrosion mechanism (D9).

## 7. Open items

- **A defect this batch's first merge exposed in `main` 0.45.0** (found by the pressure swing batch, 2026-12-26; read in the
  code here, measured on that batch's branch, not run on `main`): a world saved before 0.45.0 that holds a batch still with
  tagged accounts does not load its fluid network. The nine compounds change the compound list, so every saved world is
  rebuilt from its facts; `FluidFacts.rebuild` (line 1114) sets a still's new accounts before its tags, and `StillUnit`'s
  check of the tags against the accounts throws. The line is older than this batch. The test that guards it,
  `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals`, is left out of the lane
  (`tools/merge-lane/left-out.txt`), so the final lane did not run it. The fix is the pressure swing batch's, one commit;
  whether it goes to `main` as a patch is the owner's.
  **Fixed in 0.45.1** (`c13fb8a00`, the owner's word; written here at that batch's request, `a78462f92`): a still's accounts
  and tags are set together. The guard test then failed on its own comparison of the desalters', reactors', purifiers',
  boilers' and tower units' accounts (62 compounds against lines recorded on 53); it now compares them on the image's saved
  compound list, and it left the lane's left-out list. On `main` with the fix: the guard's class 39 tests, the selector's
  picks 218 classes in `test` (1,503 tests), 105 tests in `holdGates`, 35 in `equipmentGates`, no failure.
- W1 moves the hydrocracking unit of the test world: its cold separator's water now takes the ammonia as ammonium
  bisulfide (1.28 mol/s each), the ammonia reaching the second reactor falls from 0.0060 to 0.0005 mol/s, its
  conversion rises from 0.59 to 0.71 and the treating loop runs empty at today's make-up. **Closed 2026-12-26**: W1 is
  merged and the unit retuned. Its hydrogen inlet is 678 K (703 K on aged catalyst), its conversion 0.58, its make-up as
  before (`SOUR_WATER_IONISATION_REVIEW.md`, last section). T1's absorbers move the same cases again, by little.
- The vessel's three amine notices (law extrapolated, too little water, a second amine) show at the detailed
  information level only, like every data-range notice: a player at the default level does not see why an amine takes
  up nothing.
- 13 of 1,458 sour water strippers of the sweep fail in two edge groups (11 more are refused as infeasible).
- Code only tests reach until the absorber is equipment: `V3AbsorberEfficiencies`, `V3FoamingProfile`, `TrayRateLaw`.
- M5's edges after A1.1: 1 of 220 random regenerators fails (a condenser check at 1.2e-8 against 1e-8, where the trace
  floor drops 5e-9 mol/s of amine); the band below the idle switch is closed (a condenser idles down to the dew point).
- CO2 into 30 wt% MEA at 2 bar leaves 9 to 11 % of it on 20 trays, not the 1 % of my hand estimate: the absorption
  heat stands the middle trays near 89 °C and the solvent there holds the gas back. A real absorber shows the same bulge.
- Hydrogen's Henry constant in water is 15 times the measured one on the package's pair data (119 GPa); in 45 wt% MDEA
  it is near the measured by chance. It sets what a flash drum on a rich line gives off. Not changed.
- A regenerator's steady lean line rests in 104 of 200 cycles: a trace of free CO2 at 2e-5 of the stream wakes the
  engine's rest rule. Outside this batch's packages so far.
- A liquid plug in a gas line hardly drains (seen in `AmineColumnRunTest`'s plant, cause not looked for). An off-gas port
  built full of rich DEA solvent (40.3 mol, about 1 litre; 0.2 m bore, 2.0 to 1.5 bar) still held 39.0 mol after 2,100
  ticks and let 217 of the 2,874 mol of gas made pass, 0.5 to 6 mol/s of 29. The receiver filled and the feed fell
  from 31 to 4 kg/s by tick 4,140. The test's port now starts with nitrogen. It matters where solvent gets into a gas line in play.
- An ethanol column's air condenser is sized without the overhead's water (56.5 m² against 70.3): a follow-up that
  moves a result.
- The test world's regeneration unit needs about 300 kJ of reboiler duty per kg of solvent to come up within 5
  minutes of play (C6a's come-up table).
- At 7 MPa the model's flash calls a gas-free solvent all vapour and leaves 243 of 1,800 mostly gaseous feeds
  unclosed (review F15): A1's.
- The refinery package holds 15 of the 16 advisory lines a column's audit takes; an amine column's own notices can
  pass 16: C6's.
- One rounding allowance for both Newton paths of the three-slot flash (H1 keeps the wider one to the rescue): an
  option that moves answered states in their last digits.
- `SourWaterLaw` and `AmineLaw` each hold the root search and the quadratic; sharing one could move `AmineLaw`'s
  last bits.
- The six bound compounds are offered in the fluid pickers, by intent: a rich solvent source needs them. Their names
  are G1's.
- Ammonia with an amine has no pair data (0): ammonia that reaches an amine loop is ideal against the solvent.
- The network adds a steam-table correction to liquid water's enthalpy that no V3 column reads (69 to 82 J/mol, 40 to
  120 °C; about 15 kW on a 7.5 MW regenerator): C6 states where the difference is booked.
- `V3ExactWarmStartSweepTest.physicallyAcceptedLiquidOnlyState…` (left out of the lane) fails, and failed before this
  batch's first column commit (`91670ae4a`): not this batch's, for the owner's list.
- The H2S bound compounds' volume (no density data read; 20 mL/mol over the amine is an estimate).
- No open single-gas H2S point over MEA, and nothing for DEA above 50 °C. A thesis that tabulates both opens in a
  browser only: https://repository.mines.edu/server/api/core/bitstreams/3e129898-6c0e-45d2-b6a5-1d347f11539d/content
- Papers that would firm the thin places, in order of need; none blocks a package:
  1. Veawab and others 1999, https://doi.org/10.1021/ie9901630: corrosion against loading, temperature and strength for
     MEA, DEA and MDEA (D9's corrosion law).
  2. Chan and Fair 1984, https://doi.org/10.1021/i200027a032: the gas side on sieve trays (D6's H2S efficiency).
  3. Kennard and Meisen 1985, https://doi.org/10.1021/i100018a002: DEA's degradation constants.
  4. Zuiderweg 1982, https://doi.org/10.1016/0009-2509(82)80001-8: the range of the interface area.
- The stale advisory in `packages/refinery.json` that says the column refuses CO2 views: the code admits them
  (`CrystalPackageConsumersTest`); to be corrected with K1 if it is outside the package identity.
