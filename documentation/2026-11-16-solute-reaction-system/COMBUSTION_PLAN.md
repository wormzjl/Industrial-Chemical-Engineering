# One kinetic model for combustion and gasification

Batch `2026-11-16-solute-reaction-system`, 2026-11-17, revision 2 (one model for combustion and gasification, with methane). A plan, not yet built. It replaces the law of `DECOKING_PLAN.md` (its section 3 and WPK-4) and gives the batch's frame for reactor units (`SOLUTE_REACTION_PLAN.md` section 14) its first kinetic model.

## 1. The request

Owner, 2026-11-17, in order:

- On the decoking plan: "a combustion kinetic model might be necessary". Checked: that plan's closed form fails wherever the burn uses up the oxygen.
- On the scope: "Shared combustion module".
- "how combustion efficiency of different product stands out from eachother?" (section 4.2).
- "Could it deal with gasification situations?" (section 4.3).
- "methane, and possible one uniform kinetic model for combustion and gasification": this revision.

## 2. What exists today

- Every flame burns to completion by arithmetic: a compound's lower heating value (`combustion` sub-record, 48 records) and its formula give the heat and the products (`Flare.flameTemperature`, `Burners.waterShare`, `FiredHeaters`, `PrimeMovers`, `Stills`). A flare holds its flame at 1 700 K of stoichiometric flame temperature (owner X1b). No flame makes carbon monoxide; pollution takes sulfur dioxide and a soot index.
- A flue gas is not a stream of the network: it is a heat capacity (`Burners`, `ConvectionCoil`) and a release at a stack.
- The real compounds hold a formation enthalpy and an ideal-gas heat capacity (`thermochemistry`, `ideal_gas_cp`). They hold no entropy or Gibbs energy, so no equilibrium constant follows from them yet.
- The mod's two gasifiers (`FixedBedGasifierDesign`, `FluidizedBedGasifierDesign`) are shapes without a process model.
- The batch's rate laws (`first_order`, `transfer`, `threshold_deposit`) act on tags, as one coefficient per site. None changes a compound by a rate.

## 3. The module

`science/combustion`, pure and Minecraft-free.

1. **One mechanism for every use.** Eight steps on carbon, hydrogen and oxygen. A feed rich in oxygen burns; a feed short of oxygen gasifies; the same steps and constants do both.

   | Step | Rate | Reverse |
   |---|---|---|
   | G1 `C_x H_y + x/2 O2 → x CO + y/2 H2` | `4.4e11 exp(−30/RT) [F]^0.5 [O2]^1.25` | none |
   | G2 `CH4 + H2O ⇌ CO + 3 H2` (a heavier `C_x H_y` reforms one way) | `3.0e8 exp(−30/RT) [F] [H2O]` | by its equilibrium: this makes methane |
   | G3 `H2 + ½ O2 → H2O` | `6.8e15 T^−1 exp(−40/RT) [H2]^0.25 [O2]^1.5` | none |
   | G4 `CO + H2O ⇌ CO2 + H2` | `2.75e9 exp(−20/RT) [CO] [H2O]` | by its equilibrium |
   | S1 `C + ν O2 → CO, CO2` | `8 710 exp(−17 967/T) p_O2`; `CO/CO2 = 2 512 exp(−6 240/T)` | none |
   | S2 `C + H2O ⇌ CO + H2` | `247 exp(−21 060/T) (p_H2O − p_H2 p_CO / K)` | in the driving force |
   | S3 `C + CO2 ⇌ 2 CO` | `247 exp(−21 060/T) (p_CO2 − p_CO² / K)` | in the driving force |
   | S4 `C + 2 H2 ⇌ CH4` | `0.12 exp(−17 921/T) (p_H2 − √(p_CH4 / K))` | in the driving force |

   Gas steps in kmol, m³, s, E in kcal/mol (Jones and Lindstedt 1988; read from a secondary table, ACS Omega 6 (2021) 23643, table 3, and converted; its hydrogen order 0.5 does not fit its own constant, 0.25 does). Surface steps in g of carbon per cm² of exposed surface, atm and s (Wen and Chaung 1979, recalled; the split of S1 by Arthur 1951, recalled). The carbon is one solid: a wall's coke (exposed surface: the clean wall) and a bed's char (its particles' outer surface, `6 / (ρ d)` per kg). The regeneration rate per kg of coke of revision 1 is dropped.

2. **Every equilibrium from one thermochemistry.** The constants of G2, G4, S2, S3 and S4 follow from three carbon equilibria (S2, S3, S4), and those from the species’ Gibbs energies. The records cannot give them (checked 2026-11-17, `tmp/laws-audit/equilibrium-from-records.mjs`): their `ideal_gas_cp` is fitted on 298.15 to 900 K, is good to about 1 200 K (the three constants at 1 000 K: 2.40, 1.68, 0.0874 against 2.5, 1.76, 0.098) and wild above 1 500 K (methane −794 J/mol K at 2 000 K); the water model has none; no record holds an entropy. So the mechanism’s species (methane, oxygen, nitrogen, the two carbon oxides, hydrogen, water, sulfur dioxide, hydrogen chloride, graphite) gain a sub-record with a heat capacity to 3 000 K and the standard entropy, read from the NASA Glenn coefficients (NASA/TP-2002-211556; owner, 2026-11-17: "Nist should not be used for future reference") (CK-0), and the module’s enthalpies, entropies and `K(T)` come from it; the record’s formation enthalpy stays the heat of formation. The network’s own property model is not touched. The prototype uses lines fitted to formation Gibbs energies at 1 000 and 1 200 K: `ln K = −16 333/T + 17.26` (S2), `−20 363/T + 20.93` (S3), `10 753/T − 13.10` (S4), atm.
3. **Records.** Material kind `reactions`, a new law `kinetic`: compounds with stoichiometric coefficients, the rate `A T^b exp(−E/RT) Π c^order`, whether it reverses, the range it was fitted on (outside it the law extrapolates, with a notice); a surface variant with the solid, the rate per m², its driving force and its product split. A hydrocarbon step is written once for every compound with a `combustion` record, by its formula (sulfur to SO2, chlorine to HCl). The heat is by Hess's law: formation enthalpies for real compounds, for a cut the enthalpy its heating value implies, so a flame that burns out releases exactly today's heating value; carbon at 0.
4. **Two reactors.** A plug (a passage, a burn-out zone) and a stirred zone (a flame's root, a bed), each with a residence time and optionally a solid's exposed surface; adiabatic on the stream's heat capacity or at a stated temperature. In: amounts per second, temperature, pressure. Out: amounts, heat released, the carbon used.
5. **One stiff integrator.** Backward Euler with Newton, the step chosen by step doubling against a tolerance, on the species of the mechanism (the temperature follows from the heat released). Deterministic (`DeterministicMath`), counted in rate evaluations, never timed. A fractional order is made linear below 1e-12 kmol/m³. A step whose Newton solve had to hold an amount at 0 in its last round is rejected, so every accepted state keeps the balances of carbon, hydrogen and oxygen to rounding. A stirred zone’s steady state is the march from its start state until it rests.

## 4. Run on real inputs

`tmp/laws-audit/combustion-uniform.mjs`: the eight steps and the integrator above, the same constants in all three uses. Run again on the thermochemistry of CK-0’s records (`combustion-real.mjs`, 2026-11-17, the algorithm CK-1 builds): the tables below hold those numbers. Against the fitted lines the decoke moved by at most 4 % (800 °C: 30.2 to 29.3 kg/h; 900 °C: 84.2 to 81.1 kg/h; the heat at 900 °C −76 to −69 kW) and the beds by at most 0.1 point of a gas share and 14 kW.

### 4.1 Decoking

A coked passage: 200 m² of coke surface, 120 kg, 1 kg/s of steam with 3 % of air, 3 bar, 1 s, the gas warmed by its own burn.

| Gas temperature | Coke burnt | Time for 120 kg | By oxygen | Oxygen used | In the gas | Heat | Rate evaluations |
|---|---|---|---|---|---|---|---|
| 500 °C | 0.07 kg/h | 1 790 h | 89 % | 1 % | CO2 28 ppm | 0.6 kW | 342 |
| 600 °C | 1.03 | 117 h | 82 % | 11 % | CO2 433 ppm | 9.3 kW | 387 |
| 700 °C | 8.04 | 14.9 h | 62 % | 82 % | CO 1 ppm, CO2 3 387, H2 294 | 69.3 kW | 810 |
| 800 °C | 29.3 | 4.1 h | 18 % | 100 % | CO 204 ppm, CO2 1.21 %, H2 1.65 % | 43.3 kW | 1 125 |
| 900 °C | 81.1 | 1.5 h | 6 % | 100 % | CO 0.22 %, CO2 3.1 %, H2 5.6 % | the gas cools: −69 kW | 2 637 |

So a decoke needs gas at 700 to 800 °C, as plants run it, and takes hours; below 600 °C almost nothing burns. From 800 °C the steam gasifies most of the coke and the burn's heat is spent on it. The carbon leaves as carbon dioxide with hydrogen and a trace of monoxide. Revision 1's rate per kg of coke burnt the same wall in 8 h at 600 °C.

### 4.2 Burners, and how fuels differ

Methane and air at 298 K, a stirred flame zone of 5 ms, then 0.5 s: at 15 % of excess air no monoxide and 100.0 % of the heating value; at 5 % short of air CO 1.73 %, H2 0.71 % and 93.2 %. A flame zone has more than one steady state: 5 % short of air the zone rests at 1 050 K, partly burnt, when it starts from burnt gas, and the 0.5 s behind it burns out to the same outlet; which state a rich flame holds is a question of CK-4. Revision 1's run on seven fuels (`combustion-fuels.mjs`), at 15 % of excess air:

| Fuel | Heating value | Air per kg | Flame | Burnt in a 5 ms flame zone | At 5 % short of air | Shortest flame zone that stays lit | Most excess air that stays lit |
|---|---|---|---|---|---|---|---|
| Hydrogen | 119.9 MJ/kg | 39.3 kg | 2 595 K | 100 % | 95.0 % | 0.007 ms | 233 % |
| Carbon monoxide (moist air) | 10.1 | 2.8 | 2 319 K | 89.0 % | 95.0 % | 3.5 ms | 31 % |
| Methane | 50.0 | 19.8 | 2 158 K | 99.7 % | 93.1 % | 0.079 ms | 129 % |
| Propane | 46.3 | 18.0 | 2 183 K | 99.6 % | 93.2 % | 0.096 ms | 121 % |
| n-Hexane | 45.1 | 17.5 | 2 183 K | 99.5 % | 93.2 % | 0.109 ms | 117 % |
| Ethylene | 47.2 | 17.0 | 2 326 K | 99.6 % | 93.7 % | 0.069 ms | 131 % |
| Benzene | 40.6 | 15.2 | 2 229 K | 99.1 % | 93.3 % | 0.233 ms | 94 % |

With one constant set for every hydrocarbon (K1) the mechanism separates hydrogen, carbon monoxide and the hydrocarbons as one group; with enough air and time every gas burns out. A fuel's phase (droplets, char), its soot and the hydrocarbon families' own speeds are not in it: an option for CK-3 and CK-4 ((A) phase and soot as losses, (B) constants per family, (C) both).

### 4.3 Gasification, with methane

A stirred bed of char at a set temperature: 6 000 m² of outer surface (1 t of 1 mm char), steam 1 kg/s.

| Feed, bed | Carbon gasified | Dry gas | Heat |
|---|---|---|---|
| Oxygen 0.3 kg/s, 1 000 °C, 1 bar, 2 s | 0.458 kg/s | H2 45.2 %, CO 37.4 %, CO2 17.3 %, CH4 0.00 % | +19 kW: the bed carries itself |
| Oxygen 0.3 kg/s, 1 000 °C, 25 bar, 2 s | 0.756 | H2 40.2 %, CO 51.5 %, CO2 5.8 %, CH4 2.5 % | the bed needs 2 937 kW |
| Oxygen 0.3 kg/s, 850 °C, 25 bar, 2 s | 0.497 | H2 40.5 %, CO 32.7 %, CO2 22.1 %, CH4 4.7 % | gives 404 kW |
| Oxygen 0.3 kg/s, 750 °C, 25 bar, 20 s | 0.257 | H2 41.8 %, CO 13.0 %, CO2 42.6 %, CH4 2.6 % | gives 2 571 kW |
| No oxygen, 850 °C, 25 bar, 20 s | 0.385 | H2 47.2 %, CO 28.9 %, CO2 16.5 %, CH4 7.4 % | the bed needs 2 874 kW |

So the same model gives a synthesis gas without methane at 1 bar and a gas with 2.5 to 7.4 % of methane at 25 bar, more at the lower temperature and without oxygen, as the equilibrium asks. A pressure gasifier's 8 to 12 % holds the methane of the coal's pyrolysis too, which is not in the mechanism.

A gasifier unit needs more than the module, in the reactor design task (CK-5): the solid fuel's drying and pyrolysis as a yield record; the bed's own heat balance with its solids instead of a set temperature; the zones (a fixed bed is a stack of stirred cells against the falling solids, a fluidized bed one stirred zone and a plug above it).

## 5. Who uses it, in order

| | User | What changes | Decision |
|---|---|---|---|
| CK-0 | Heat capacities to flame temperatures and standard entropies for the mechanism’s species | Nothing in the game | In this batch |
| CK-1 | The module, its records, its tests | Nothing in the game | In this batch, after WPK-3 |
| CK-2 | Decoking (WPK-4 of `DECOKING_PLAN.md`) | The slice's term is the plug's result per kg of passing gas: the change of oxygen, monoxide, dioxide, hydrogen, methane and water (six accounts, WPK-2), the coke used, the heat | In this batch |
| CK-3 | The flare | Its release gains monoxide, unburnt gas and hydrogen chloride; whether its flame holds by the stirred zone or stays at 1 700 K (owner X1b) | Its own package; options to the owner with numbers then |
| CK-4 | Burners of a fired heater, a still and a prime mover | The flue's monoxide at the stack; a burner short of air loses heat | Its own package; options to the owner then |
| CK-5 | Reactor units (the two gasifiers, partial oxidation, an incinerator, a sulfur plant's furnace) | Their model is this mechanism in the module's reactors | The reactor design task |

`Ignition`, `Blasts` and the soot index stay as they are.

## 6. Simplifications

Owner, 2026-11-17, after the explanation of K5 and K8: "ok". Read by the main thread as the approval of K1 to K9. K10 to K12 (CK-2), put to the owner with their numbers on 2026-11-17: "Approve all three". K13 (CK-2b, the cap’s end state), put to the owner the same day: "Approve K13". K14 (found in CK-2b: S6 of the decoking plan read the end the burn itself had warmed), put to the owner the same day as inlet end or hotter end: "Inlet end".

| | Simplification | Effect |
|---|---|---|
| K1 | One global mechanism for every fuel; a hydrocarbon by its formula with methane's constants | Emissions and burn-out at game level; no flame speed. Section 4.2 |
| K2 | The gas steps were fitted on flames (above 1 000 K) and are used from 500 °C, with a notice | The shift is at equilibrium within milliseconds at 600 °C; in a real gas it takes minutes, on a hot metal wall or on ash it is fast |
| K3 | No oxidation of dry monoxide (it burns only through steam) | Dry air on hot coke leaves most of the carbon as monoxide |
| K4 | No dissociation and no nitrogen oxides | A flame's temperature is that of complete products, as `Flare` has it today |
| K5 | One carbon for coke and char, burnt and gasified on its outer surface (no pores, no ash layer); the constants recalled until source 1 is read | A decoke takes 117 h at 600 °C and 4 h at 800 °C; a porous coke would burn sooner |
| K6 | A passage's gas warms by its own burn inside the integration; the side's heat law acts in the network step (S2 of the decoking plan) | The burn sees a gas up to 32 K hotter at 3 % of air |
| K7 | The term is set at the dispatch from the last interval, at the reactions' cadence (S4 of the decoking plan) | One cadence of lag |
| K8 | A reverse runs at its forward step's constant over the equilibrium constant | The gas rests at the right equilibrium; how fast it gets there is a game value. Methane forms in the gas (4.7 % at 850 °C and 25 bar within 2 s); in a plant it forms on the char and the ash |
| K9 | The surface steps are first order in pressure against their equilibrium; no saturation, no hindrance by hydrogen or monoxide | At 25 bar the carbon gasified (0.76 kg/s) is overstated |
| K10 | A coked side gets no decoking term while the coke’s flux at the inlet state is below 1e-9 kg/(m² s) | A wall fouled to 0.6 kg/m² would lose it in 19 years at that flux. Steam at 370 °C (4.4e-11) is left out, steam at 450 °C (1.6e-9) is in. Without it every coked side in service would be solved slice by slice |
| K11 | A passage’s residence time is its volume over the volume flow of all phases together (no slip) | With liquid in the passage the gas stays as long as the liquid |
| K12 | In a passage, gas compounds other than the mechanism’s six species do not react: nitrogen and the other gases with thermochemistry are inert, the rest is a diluent | Oil vapour left in a coil does not burn in the decoke’s term (methane only until CK-3 and CK-4) |
| K13 | A wall at or below 1.2e-6 kg of coke per m² is clean; the slice that would leave less than that takes all that is left, booked to the accounts as every burn | 1 nm of coke at 1 200 kg/m³: 1e-9 m²K/W against 5e-4 for a fouled wall; 0.24 g on a 200 m² wall. Without it the cap of S4 halves the coke each slice (about 1 075 slices to underflow) and the island never returns to a certificate |
| K14 | A passage’s burn starts at its inlet: the temperature, pressure and heat capacity of the end the gas came from (replaces the hotter end of S6 for the burn and its screen) | Exact for a passage the wall does not heat. S6 started the plug one temperature rise too hot there (1 002.96 K against a supply at 973.15 K in the engine test, about 11 % less heat). A passage heated from its other side burns as at its inlet: for steam with 3 % air entering at 500 °C and heated to 700 °C the flux is read 135 times too low at the start (9.3e-8 against 1.26e-5 kg/(m² s)); the wall’s heat enters the plug with the fired coils of CK-4 |

## 7. Work packages

| WP | Content | Hot files |
|---|---|---|
| WPK-1, WPK-2, WPK-3 | As in `DECOKING_PLAN.md`; WPK-2 gains the accounts of hydrogen, methane and water | as there |
| CK-0 | A sub-record `ideal_gas_thermochemistry` (the NASA Glenn nine-coefficient ranges to 6 000 K, which hold the entropy) for the ten species, written by a tool from that report’s data; `IdealGasThermo` and `ReactionEquilibrium.lnK`; tested against the three carbon equilibria at 1 000 K and the heat capacities at 2 000 K; the engine’s datum enthalpies reported for CK-1 | `MaterialCatalog`, `tools/` |
| CK-1 | `science/combustion`: `Mechanism`, the law `kinetic` and its eight records, `Plug`, `Stirred`, the integrator; tests on the numbers of section 4 at tolerance 1e-4 against 1e-6; counters | `MaterialCatalog` |
| CK-2 | The decoking term from the plug, the tag pass's posting, the wall's booking, the engine test | `Reactions`, `TagPlan`, `TagTransport`, `Integrity` |

Pitfalls seen in the prototypes: a fixed number of cells does not converge; a stirred zone needs a lit start, or it finds the unlit state; a stirred bed’s steady state by integrating at a tight tolerance to a fixed time cost 60 000 to 190 000 rate evaluations; the march at a loose tolerance that stops at rest costs 165 to 283 (a plug: 340 to 2 640); a direct Newton solve finds other roots of a zone (an unlit or a partly burnt state); the step of the difference Jacobian must stay below the least amount that matters (1e-11 of the stream; at 1e-10 a decoke cost 190 000 evaluations); the total moles of the gas do not hold the carbon used; `√(p_CH4 / K)` has no finite slope at 0 and needs a floor.

## 8. Sources to read, in order of need

1. C. Y. Wen, T. Z. Chaung, "Entrained coal gasification modeling", Ind. Eng. Chem. Process Des. Dev. 18 (1979) 684 to 695, DOI 10.1021/i260072a020: the four surface steps.
2. W. P. Jones, R. P. Lindstedt, "Global reaction schemes for hydrocarbon combustion", Combust. Flame 73 (1988) 233 to 249, DOI 10.1016/0010-2180(88)90021-1: the primary table (C1 to C4, the hydrogen order).
3. G. J. Heynderickx, E. M. Schools, G. B. Marin, "Coke combustion and gasification kinetics in ethane steam crackers", AIChE J. 51 (2005), DOI 10.1002/aic.10401: a cracker coke's own rates, to check K5.
4. J. R. Arthur, Trans. Faraday Soc. 47 (1951) 164, DOI 10.1039/TF9514700164: the two oxides at the surface.
