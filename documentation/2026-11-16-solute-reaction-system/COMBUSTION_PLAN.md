# A shared combustion kinetic module

Batch `2026-11-16-solute-reaction-system`, 2026-11-17, revision 1. A plan, not yet built. It replaces the law of `DECOKING_PLAN.md` (its section 3 and WPK-4) and gives the batch's frame for reactor units (`SOLUTE_REACTION_PLAN.md` section 14) its first kinetic model.

## 1. The request

Owner, 2026-11-17, on the decoking plan: "a combustion kinetic model might be necessary". Checked: the closed form of that plan fails wherever the burn uses up the oxygen (the batch README, 2026-11-17). Asked for the scope (the decoking passage only, or a shared module), the owner chose: "Shared combustion module".

## 2. What exists today

- Every flame burns to completion by arithmetic: a compound's lower heating value (`combustion` sub-record, 48 records) and its formula give the heat and the products (`Flare.flameTemperature`, `Burners.waterShare`, `FiredHeaters`, `PrimeMovers`, `Stills`). A flare holds its flame at 1 700 K of stoichiometric flame temperature (owner X1b). No flame makes carbon monoxide; pollution takes sulfur dioxide and a soot index.
- A flue gas is not a stream of the network: it is a heat capacity (`Burners`, `ConvectionCoil`) and a release at a stack.
- The real compounds hold formation enthalpies (`thermochemistry`); the reactor frame books a reaction's heat by Hess's law from them.
- The batch's rate laws (`first_order`, `transfer`, `threshold_deposit`) act on tags, as one coefficient per site. None changes a compound by a rate.

## 3. The module

`science/combustion`, pure and Minecraft-free, three parts.

1. **A mechanism from records.** Material kind `reactions`, a new law `kinetic`: compounds with stoichiometric coefficients, the rate `A T^b exp(−E/RT) Π c^order` (kmol, m³, s), an optional reverse by `ln K = a + b/T`, the temperature range it was fitted on (outside it the law extrapolates, with a notice). A surface variant takes a wall's or a bed's deposit as a reactant: a rate per kg of deposit and atm of the gas, and a split of its products. A hydrocarbon step is written once for every compound with a `combustion` record, by its formula (`C_x H_y` to `x CO + y/2 H2`; sulfur to SO2, chlorine to HCl). The heat is by Hess's law: formation enthalpies for real compounds, for a cut the enthalpy that its heating value implies, so a flame that burns out releases exactly today's heating value; coke is carbon at 0.
2. **Two reactors.** A plug (a passage, a burn-out zone: residence time, optionally a deposit) and a stirred zone (a flame's root: residence time, steady state). Both adiabatic on the stream's heat capacity or with a stated heat. In: amounts per second, temperature, pressure. Out: amounts, heat released, the deposit used.
3. **One stiff integrator.** Backward Euler with Newton, the step chosen by step doubling against a tolerance, on the species of the mechanism (the temperature follows from the heat released). Deterministic (`DeterministicMath`), counted in rate evaluations, never timed. A fractional order is made linear below 1e-12 kmol/m³ so the Jacobian stays finite.

The first mechanism, `icheme:global_combustion` (run in `tmp/laws-audit/combustion-module.mjs`):

| Step | Rate, kmol/m³/s, E in kcal/mol | Source |
|---|---|---|
| `C_x H_y + x/2 O2 → x CO + y/2 H2` | `4.4e11 exp(−30/RT) [F]^0.5 [O2]^1.25` | Jones and Lindstedt 1988 (methane's constants) |
| `C_x H_y + x H2O → x CO + (x + y/2) H2` | `3.0e8 exp(−30/RT) [F] [H2O]` | the same |
| `H2 + ½ O2 → H2O` | `6.8e15 T^−1 exp(−40/RT) [H2]^0.25 [O2]^1.5` | the same |
| `CO + H2O ⇌ CO2 + H2` | `2.75e9 exp(−20/RT) [CO] [H2O]`, reverse by `ln K = 4 577.8/T − 4.33` | the same; K recalled (Moe 1962) |
| `C(coke) + ν O2 → CO, CO2` | `1.67e8 exp(−18 890/T)` per s, atm and kg of coke; `CO/CO2 = 2 512 exp(−6 240/T)` | recalled (coke burning in regeneration; Arthur 1951): to be replaced by the read values of source 1 in section 8 |

The four gas constants were read from a secondary table (ACS Omega 6 (2021) 23643, table 3, in mol and cm³) and converted; the table's hydrogen order (0.5) does not fit its own constant, 0.25 does. The primary paper is source 2.

## 4. Run on real inputs

A coked passage (1 kg/s, 3 bar, 1 s, 120 kg of coke on 200 m²), the gas warmed by its own burn:

| Gas | Coke burnt | Time for 120 kg | Oxygen used | CO share of the carbon | In the gas | Heat | Rate evaluations |
|---|---|---|---|---|---|---|---|
| Steam, 3 % air, 400 °C | 0.56 kg/h | 216 h | 5.4 % | 0.41 % | CO 1 ppm, CO2 234, H2 43 | 4.5 kW | 288 |
| 450 °C | 3.96 | 30 h | 35.5 % | 0.24 % | CO 4, CO2 1 659, H2 518 | 29.0 kW | 328 |
| 500 °C | 11.9 | 10.1 h | 96.8 % | 0.08 % | CO 4, CO2 4 966, H2 2 341 | 76.8 kW | 728 |
| 600 °C | 14.2 | 8.4 h | 100 % | 0.20 % | CO 12, CO2 5 918, H2 4 019 | 75.3 kW, +34 K | 1 224 |
| 700 °C | 15.7 | 7.6 h | 100 % | 0.43 % | CO 28, CO2 6 516, H2 5 248 | 72.1 kW | 1 648 |
| Steam, 20 % air, 600 °C | 101 | 1.2 h | 100 % | 4.3 % | CO 0.18 %, CO2 4.0 %, H2 3.0 % | 486 kW, +221 K | 4 552 |
| Dry air, 500 °C | 592 | 0.2 h | 100 % | 94 % | CO 27 %, CO2 1.6 % | 1 731 kW, +1 573 K | 23 536 |

So in steam the carbon leaves as carbon dioxide with a trace of monoxide and some hydrogen, as plants read it (carbon dioxide followed, monoxide 0 to 10 %); once the oxygen is used the steam still turns the surface's monoxide into carbon dioxide and hydrogen. Dry air leaves the monoxide unburnt and overheats the wall. The tolerance 1e-3 against 1e-6 at 600 °C: carbon +0.35 %, heat −0.13 %, 384 against 6 640 evaluations.

A burner (methane and air at 298 K, a stirred zone of 5 ms, then 0.5 s of burn-out, no heat loss, a constant heat capacity):

| Excess air | Stirred zone | After the burn-out |
|---|---|---|
| 15 % (the burners' design) | 2 153 K, CO 683 ppm | CO 0 ppm, no methane |
| 0 % | 2 405 K, CO 1 809 ppm | CO 0.3 ppm |
| −5 % (short of air) | 2 364 K, CO 1.7 % | CO 2.0 % dry, H2 0.43 % |
| 100 % | 1 341 K, CO 6 343 ppm | CO 0 ppm |
| 200 % | does not light: 298 K, all methane unburnt | methane 3.4 % |

So the same module gives a burner short of air its monoxide and lost heat, and a flame that is too lean goes out by itself.

### How the mechanism tells fuels apart

Owner, 2026-11-17: "how combustion efficiency of different product stands out from eachother?" Run (`tmp/laws-audit/combustion-fuels.mjs`), a burner at 15 % of excess air, the hydrocarbon step by formula with methane’s constants (K1):

| Fuel | Heating value | Air per kg | Flame | Heat released in a 5 ms flame zone | After 0.5 s | At 5 % short of air | Shortest flame zone that stays lit | Most excess air that stays lit |
|---|---|---|---|---|---|---|---|---|
| Hydrogen | 119.9 MJ/kg | 39.3 kg | 2 595 K | 100 % | 100 % | 95.0 % | 0.007 ms | 233 % |
| Carbon monoxide (moist air) | 10.1 | 2.8 | 2 319 K | 89.0 % | 100 % | 95.0 % | 3.5 ms | 31 % |
| Methane | 50.0 | 19.8 | 2 158 K | 99.7 % | 100 % | 93.1 % | 0.079 ms | 129 % |
| Propane | 46.3 | 18.0 | 2 183 K | 99.6 % | 100 % | 93.2 % | 0.096 ms | 121 % |
| n-Hexane | 45.1 | 17.5 | 2 183 K | 99.5 % | 100 % | 93.2 % | 0.109 ms | 117 % |
| Ethylene | 47.2 | 17.0 | 2 326 K | 99.6 % | 100 % | 93.7 % | 0.069 ms | 131 % |
| Benzene | 40.6 | 15.2 | 2 229 K | 99.1 % | 100 % | 93.3 % | 0.233 ms | 94 % |

So with K1 the module separates hydrogen (burns at once, wide limits), carbon monoxide (slow, narrow limits, nothing without steam) and the hydrocarbons as one group: with enough air and time every gas burns out, and they differ by heating value, air demand and flame temperature, as today. It does not give what separates fuels in a plant: a fuel’s phase (a heavy oil’s droplets and a solid’s char need time and more excess air and leave unburnt carbon), soot (olefins and aromatics), and the hydrocarbon families’ own speeds (with one constant set a heavier fuel even looks a little slower, by its fewer moles; in a real flame methane is the slowest). This is an option for CK-3 and CK-4: (A) phase and soot as losses on top of K1; (B) constants per hydrocarbon family from their sources; (C) both.

### Gasification

Owner, 2026-11-17: "Could it deal with gasification situations?" The two gasifiers of the mod (`FixedBedGasifierDesign`, `FluidizedBedGasifierDesign`) are shapes without a process model. Run (`tmp/laws-audit/combustion-gasifier.mjs`): the four gas steps, the stirred reactor and the integrator as planned, and three surface steps on a bed of char (with oxygen, with steam, with carbon dioxide; constants of Wen and Chaung 1979, recalled), at a set bed temperature; 1 t of 1 mm char, the gas 2 s in the bed:

| Feed | Carbon gasified | Dry gas | Heat |
|---|---|---|---|
| Steam 1 kg/s, 900 °C, 1 bar | 0.149 kg/s | H2 60.8 %, CO 17.6 %, CO2 21.6 % | the bed needs 1 343 kW |
| Steam 1 kg/s, oxygen 0.3 kg/s, 1 000 °C, 1 bar | 0.458 kg/s | H2 44.3 %, CO 39.8 %, CO2 15.9 % | −33 kW: the bed carries itself |
| Steam 1 kg/s, oxygen 0.6 kg/s, 1 000 °C, 1 bar | 0.570 kg/s | H2 35.8 %, CO 42.0 %, CO2 22.2 % | gives 3 490 kW |
| Steam 0.3 kg/s, air with 0.6 kg/s of oxygen, 1 000 °C, 1 bar | 0.363 kg/s | H2 5.8 %, CO 15.6 %, CO2 12.6 %, N2 65.9 % | gives 5 634 kW |

So the module’s chemistry gives a water gas, a synthesis gas at its self-carrying oxygen share, and a producer gas, each near what such gasifiers make, with two more surface records (the steam step is the one K5 leaves out; decoking above 800 °C needs it too). A gasifier unit needs more, outside the module, in the reactor design task (CK-5): the solid fuel’s drying and pyrolysis (volatiles, tar, sulfur and nitrogen gases) as a yield record; the bed’s own heat balance with its solids instead of a set temperature; methane (a pressure gasifier makes 8 to 12 %; the mechanism makes none: its reforming step has no reverse, and the char’s step with hydrogen is missing); surface rates that saturate with pressure (first order in pressure overstates 25 bar); and the zones (a fixed bed is a stack of stirred cells against the falling solids, a fluidized bed one stirred zone and a plug above it).

## 5. Who uses it, in order

| | User | What changes | Decision |
|---|---|---|---|
| CK-1 | The module, its records, its tests | Nothing in the game | In this batch, after WPK-3 |
| CK-2 | Decoking (WPK-4 of `DECOKING_PLAN.md`) | The slice's term is the plug's result per kg of passing gas: the change of oxygen, monoxide, dioxide, hydrogen and water (five accounts, WPK-2), the coke burnt, the heat | In this batch |
| CK-3 | The flare | Its release gains monoxide, unburnt gas and hydrogen chloride; whether its flame holds by the stirred zone or stays at 1 700 K (owner X1b) | Its own package; options to the owner with numbers then |
| CK-4 | Burners of a fired heater, a still and a prime mover | The flue's monoxide at the stack; a burner short of air loses heat | Its own package; options to the owner then |
| CK-5 | Reactor units (partial oxidation, gasifier, incinerator, a sulfur plant's furnace) | Their model is a mechanism on this module | The reactor design task |

`Ignition`, `Blasts` and the soot index stay as they are.

## 6. Simplifications, for the owner's approval

| | Simplification | Effect |
|---|---|---|
| K1 | One global mechanism of four gas steps for every fuel; a hydrocarbon by its formula with methane's constants | Emissions and burn-out at game level; no flame speed. The primary paper has constants for C1 to C4, which may replace the one set |
| K2 | The mechanism was fitted on flames (above 1 000 K) and is used in a passage at 400 to 700 °C, with a notice | The shift is at equilibrium within milliseconds at 600 °C; in a real gas it takes minutes, on a hot metal wall it is fast. The monoxide is 0.2 % of the carbon; without the shift it would be 49 % |
| K3 | No oxidation of dry monoxide (the mechanism burns it only through steam) | Dry air leaves 94 % of the carbon as monoxide and gives 1.7 MW where the full burn gives 2.3 MW |
| K4 | No dissociation and no nitrogen oxides | A flame's temperature is that of complete products, as `Flare` has it today |
| K5 | The coke's rate and its two oxides are recalled values until source 1 is read; the coke's gasification by steam is left out until then | At 600 to 700 °C the steam's share is small; plants above 800 °C use it |
| K6 | A passage's gas warms by its own burn inside the integration; the side's heat law acts in the network step (S2 of the decoking plan) | The burn sees a gas up to 34 K hotter at 3 % of air |
| K7 | The term is set at the dispatch from the last interval, at the reactions' cadence (S4 of the decoking plan) | One cadence of lag |

## 7. Work packages

| WP | Content | Hot files |
|---|---|---|
| WPK-1, WPK-2, WPK-3 | As in `DECOKING_PLAN.md`; WPK-2 gains the accounts of hydrogen and water | as there |
| CK-1 | `science/combustion`: `Mechanism`, the law `kinetic` and its records, `Plug`, `Stirred`, the integrator; tests on the numbers of section 4 at tolerance 1e-4 against 1e-6; counters | `MaterialCatalog` |
| CK-2 | The decoking term from the plug, the tag pass's posting, the wall's booking, the engine test | `Reactions`, `TagPlan`, `TagTransport`, `Integrity` |

Pitfalls seen in the prototype: a fixed number of cells does not converge; the dry-air case at 600 °C passed the error test in 3 steps (to be checked against the tight tolerance in CK-1's tests); a stirred zone needs a lit start, or it finds the unlit state.

## 8. Sources to read, in order of need

1. G. J. Heynderickx, E. M. Schools, G. B. Marin, "Coke combustion and gasification kinetics in ethane steam crackers", AIChE J. 51 (2005), DOI 10.1002/aic.10401: the coke's rate with oxygen and with steam.
2. W. P. Jones, R. P. Lindstedt, "Global reaction schemes for hydrocarbon combustion", Combust. Flame 73 (1988) 233 to 249, DOI 10.1016/0010-2180(88)90021-1: the primary table (C1 to C4, the hydrogen order).
3. J. R. Arthur, Trans. Faraday Soc. 47 (1951) 164, DOI 10.1039/TF9514700164: the two oxides at the surface.
