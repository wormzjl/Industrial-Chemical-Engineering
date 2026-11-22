# Decoking a heat side with air

Batch `2026-11-16-solute-reaction-system`, 2026-11-17, revision 2 (carbon monoxide). A plan, not yet built. It adds to `SOLUTE_REACTION_PLAN.md` (sections 7 and 8.4).

**Status, 2026-11-17: the closed form of section 3 (items 2 to 4), its table and S7 are withdrawn.** Owner: "a combustion kinetic model might be necessary". Integrated along the passage, the same rate laws give 49 % of the carbon as monoxide at 600 °C in steam with 3 % of air where the closed form states 0 % (the batch README, 2026-11-17). Do not build WPK-4 from this revision. Sections 2 and 4 (but for the term’s law), S2 to S6 and WPK-1 to WPK-3 stand. The owner chose a shared combustion module: the term’s law and WPK-4 are now in [COMBUSTION_PLAN.md](COMBUSTION_PLAN.md) (CK-1, CK-2).

## 1. The request

Owner, 2026-11-17: "the objective is that if it's fouled this way you can run some water through to clean it. Same as coke deposits, you can run hot air through to decoke". Asked for the form, the owner chose the full burn: the oxygen is used, the carbon oxides are made, and the heat goes into the stream. Asked to approve the simplifications of revision 1, the owner chose "Add carbon monoxide": S1 of revision 1 (all the carbon to carbon dioxide) is replaced by the split of section 3; the other five stand.

The water half is built: a wet side washes its wall's salt back into the stream (WP4d-3), and a vessel's solid salt dissolves (WP4d-4).

## 2. What exists today

- A coke deposit on a heat side's wall is part of the wall's one deposit number, `fouling` (m²K/W). Surface coking adds to it at a rate (`Reactions.depositRate`, read in `Integrity.book`). It leaves only by the cleaning event, on an idle and empty side (`Integrity.clean`).
- The tag pass books the carbon that left the oil as a `DEPOSIT` at the side's pipe. The wall does not keep it as a mass.
- A passage changes no compound (plan D4, D15). A change of a compound at a passage is posted to an account that the next vessel settles (hydrogen chloride and ammonia: WP4d-1, WP4d-2).
- The network counts energy on a datum without formation heats (`FluidThermodynamics.engineEnergy`). A reaction's heat does not appear by itself when one compound replaces another; it must be given to the stream.
- A heat side takes slice inputs at each dispatch (`HeatSide.withInputs`, `ShaftPlan`), and the plan of a slice can carry an amount read from a wall at dispatch that a certificate never replays (`TagPlan.Wash`, WP4d-3).
- Oxygen, carbon dioxide and carbon monoxide are compounds of the package.

## 3. Physics, in numbers

`C + O2 → CO2`, 393.51 kJ/mol (32.76 MJ per kg of coke). `C + ½ O2 → CO`, 110.53 kJ/mol (9.20 MJ/kg).

A deposit of resistance `Rf` is `Rf × k_d × ρ_d` kg/m² (`k_d` 1 W/m K, `ρ_d` 1 200 kg/m³): 0.6 kg/m² at `FOULED` (5e-4 m²K/W), 2.4 kg/m² at the cap. A fouled 200 m² side holds 120 kg of coke.

The law (run in `tmp/laws-audit/decoke-co.mjs`), all in closed form, on the gas that passes and the stream's temperature `T` at the side's hotter end:

1. **At the surface** the carbon leaves as both oxides, `CO / CO2 = β = 2 512 × exp(−6 240 K / T)` (Arthur 1951).
2. **In the gas** the monoxide burns on with oxygen where there is steam: the share `X = 1 − exp(−1.3e8 × exp(−15 098 K / T) × √(c_O2 × c_H2O) × τ)`, the concentrations in mol/m³ of the gas that enters, `τ` the passage's volume over the gas's volume flow (Howard, Williams and Fine 1973). Dry gas burns none of it.
3. So of the carbon burnt the share `y = (1 − X) β / (1 + β)` leaves as monoxide; a mole of carbon uses `ν = 1 − y/2` moles of oxygen and gives `(1 − y) × 393.51 + y × 110.53` kJ.
4. **The rate.** The coke's own: `R_kin = k(T) × p_O2 × m_coke`, `k = 1.67e8 × exp(−18 890 K / T)` per second and atm (157 kJ/mol, coke burning in catalyst regeneration). What the oxygen allows: `R_O2 = ṅ_O2 / ν` moles of carbon. The burn: `R = R_O2 × (1 − exp(−R_kin / R_O2))`, the module's first-order passage on the oxygen.

All three sets of constants are recalled, not read from their sources in this task: game constants until they are (section 7).

| 1 kg/s through a fouled 200 m² side, 3 bar, 1 s in the passage | CO share of the carbon | Of the oxygen | Heat | Gas warms by | Time for 120 kg | In the gas |
|---|---|---|---|---|---|---|
| Steam, 3 % air, 400 °C | 17.7 % | 5.2 % | 4.2 kW | 2 K | 225 h | CO 40 ppm, CO2 185 ppm |
| Steam, 3 % air, 450 °C | 21.9 % | 30 % | 25 kW | 11 K | 37 h | CO 296, CO2 1 054 |
| Steam, 3 % air, 500 °C | 12.6 % | 87 % | 72 kW | 33 K | 13.7 h | CO 465, CO2 3 220 |
| Steam, 3 % air, 550 °C | 1.2 % | 100 % | 85 kW | 39 K | 12.7 h | CO 48, CO2 3 929 |
| Steam, 3 % air, 600 °C | 0 % | 100 % | 85 kW | 39 K | 12.8 h | CO2 3 953 |
| Steam, 20 % air, 600 °C | 0 % | 100 % | 569 kW | 259 K | 1.9 h | CO2 2.8 % |
| Dry air alone, 500 °C | 44 % | 94 % | 2 330 kW | 2 120 K | 0.3 h | CO 11 %, CO2 14 % |
| Dry air alone, 600 °C | 66 % | 100 % | 2 230 kW | 2 020 K | 0.3 h | CO 21 %, CO2 11 % |

So the burn starts near 400 °C and is limited by the oxygen from about 500 °C. Steam with a few per cent of air cleans a furnace coil in half a day and leaves carbon dioxide with a little monoxide below 550 °C, as plants see it (they follow the carbon dioxide; the monoxide reads a few per cent at most). Dry air burns the coke to a gas that is one fifth monoxide and overheats the wall: the existing overheating mechanism (M8) acts on the side, and the monoxide is a hazard where it is vented.

## 4. The design

1. **The wall's coke is its own fact.** A wall holds three deposits: its scale (`fouling`, m²K/W, the Kern–Seaton part), its coke (kg per m² of the clean wall, new) and its salt (kg per m², WP4d-3). The resistance the level reads is `fouling + coke / (k_d ρ_d) + 10 × salt / (ρ_salt k_d)`. Surface coking's growth goes to the coke, with the cap it has today. The cleaning clears all three.
2. **Accounts for compounds that do not ionise.** A record law `account` gives a compound an account tag without a speciation law: `oxygen_account`, `carbon_dioxide_account` and `carbon_monoxide_account`, kg of the compound. A vessel settles it as it settles a debt today: the compound becomes the total, the account 0, or the debt waits. An island whose stock holds such an account lists the compound.
3. **The burn's record.** `coke_burn`, law `burn_off` (the constants of section 3), site `heat_side`, uses the oxygen's account, makes the two oxides', with the two heats.
4. **At a dispatch**, where a side's wall holds coke and its last interval passed oxygen: `Reactions.plan(island)` adds a term to the slice's plan, read from the wall then: per kg of passing gas the carbon burnt, its monoxide share and the heat (`R`, `y` and the heat of section 3 over the mass flow), never more than half the wall's coke at the last interval's flow. A certificate's plan never holds it (`plan.steady()`), so a decoking island is solved slice by slice.
5. **In the step**, the side's connection gives that heat to what passes it, per kg, beside its own heat law: exactly 0 at no flow, as every heat of a connection. It is booked at the connection as a boundary of its own kind, `REACTION`, so an exchanger's coupling, which reads the `HEAT` booking, does not count it as heat owed to the other side.
6. **In the tag pass**, from what passed: carbon burnt = mass passed × the term's carbon per kg. The oxygen's account falls by `ν` moles per mole of carbon (a debt), the two oxides' accounts rise by `1 − y` and `y` moles (on the receiver's water carrier, as the salt's debts); the coke is booked as a `DEPOSIT` entered at the side's pipe.
7. **At the booking**, `Integrity` lowers the wall's coke by that `DEPOSIT` over the clean wall's area, as it books the salt.

Conservation: carbon closes over the wall's coke, the two oxides' accounts and compounds; oxygen over the three accounts and compounds; energy: the `REACTION` boundary is exactly the carbon burnt times the heat the term states.

## 5. Simplifications

Approved by the owner with the choice of section 1 (S2 to S6), and new with the monoxide (S7, S8: for the owner's veto).

| | Simplification | Effect |
|---|---|---|
| S2 | All the heat goes into the gas on the coked side; the wall passes it on only by the side's own heat law | In an exchanger the other side warms through the hotter gas, not straight from the burning wall |
| S3 | The two heats of burning are constants; the coke's own heat content is left out | The true heat at 600 °C differs by under 1 % |
| S4 | The term is set at the dispatch from the last interval (its oxygen, steam, temperature and flow) | One slice of lag. If the flow more than doubles within one slice while the last coke burns, the wall is set to 0 and the excess, at most that slice's burn, is counted in a diagnostics counter |
| S5 | The oxygen and the oxides change at the next vessel, not in the pipe | Between the side and that vessel the gas keeps its oxygen (1 % on its heat capacity at 2 % of oxygen); a stream that reaches a vent without a vessel carries the change as accounts |
| S6 | The rate reads the stream's temperature at the hotter end, not the wall's skin | In a fired coil the skin is hotter than the gas, so the burn starts a little late Since 2026-11-17 the burn reads the inlet end instead (K14 of `COMBUSTION_PLAN.md`, the owner: "Inlet end"); the stream’s temperature, not the skin’s, stands |
| S7 | The monoxide's afterburn reads the gas that enters (its oxygen and steam) and one residence time, in closed form | Where the burn uses up the oxygen the afterburn is overstated, so the monoxide share is understated there (the table's 1.2 % at 550 °C and 0 % above); the oxygen used and the heat follow the stated share, so every balance stays exact |
| S8 | The afterburn's law is used below its measured range (it was fitted from 840 K up) | Between 400 and 560 °C the monoxide share rests on an extrapolation; the share there is 12 to 22 % |

## 6. Work packages

After WP4d-4, in stage B, in the build's thread, each with its full brief and its numbers run first.

| WP | Content | Hot files |
|---|---|---|
| WPK-1 | The wall's coke as its own fact and the three-part resistance; no behaviour changes (every existing value within roundoff, each stated) | `Integrity`, `IntegritySection`, `PhysicalRegistry` |
| WPK-2 | The law `account`, the three tags and records, the settlement and the island's list | `SoluteExchange`, `SpeciationPlan`, `IslandSets` |
| WPK-3 | The connection's reaction heat per kg in the step and its booking kind `REACTION` | `ConservativeTransport`, `PassiveStepSolver`, the checkpoint's boundary kinds |
| WPK-4 | The record `coke_burn`, the term at dispatch, the tag pass's posting, the wall's booking; the engine test: a coked coil decoked by steam and air, and overheated by dry air | `Reactions`, `TagPlan`, `TagTransport`, `Integrity` |

Later, not in this plan: burning a vessel's coke bed; the flare's and the burner's view of the accounts; a release of the monoxide's account at a vent as a hazard.

## 7. Sources to read

The constants of section 3 are recalled. In order of need:

1. J. R. Arthur, "Reactions between carbon and oxygen", Trans. Faraday Soc. 47 (1951) 164 to 178, DOI 10.1039/TF9514700164: the ratio of the two oxides at the surface.
2. J. B. Howard, G. C. Williams, D. H. Fine, "Kinetics of carbon monoxide oxidation in postflame gases", Symp. (Int.) Combust. 14 (1973) 975 to 986, DOI 10.1016/S0082-0784(73)80089-X: the afterburn.
3. A source for the coke's own rate (coke burning in catalyst regeneration); none is named yet.

Plant practice read in this task (patents and trade pages, search of 2026-11-17): a decoke is followed by the carbon dioxide in the effluent, the air raised step by step, the end at 0.1 to 1 % of carbon dioxide; the monoxide is an optional second reading, 0 to 10 %.
