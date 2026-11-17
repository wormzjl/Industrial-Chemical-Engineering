# Decoking a heat side with air

Batch `2026-11-16-solute-reaction-system`, 2026-11-17. A plan, not yet built. It adds to `SOLUTE_REACTION_PLAN.md` (sections 7 and 8.4).

## 1. The request

Owner, 2026-11-17: "the objective is that if it's fouled this way you can run some water through to clean it. Same as coke deposits, you can run hot air through to decoke". Asked for the form, the owner chose the full burn: the oxygen is used, carbon dioxide is made, and the heat goes into the stream.

The water half is built: a wet side washes its wall's salt back into the stream (WP4d-3), and a vessel's solid salt dissolves (WP4d-4).

## 2. What exists today

- A coke deposit on a heat side's wall is part of the wall's one deposit number, `fouling` (m²K/W). Surface coking adds to it at a rate (`Reactions.depositRate`, read in `Integrity.book`). It leaves only by the cleaning event, on an idle and empty side (`Integrity.clean`).
- The tag pass books the carbon that left the oil as a `DEPOSIT` at the side's pipe. The wall does not keep it as a mass.
- A passage changes no compound (plan D4, D15). A change of a compound at a passage is posted to an account that the next vessel settles (hydrogen chloride and ammonia: WP4d-1, WP4d-2).
- The network counts energy on a datum without formation heats (`FluidThermodynamics.engineEnergy`). A reaction's heat does not appear by itself when one compound replaces another; it must be given to the stream.
- A heat side takes slice inputs at each dispatch (`HeatSide.withInputs`, `ShaftPlan`), and the plan of a slice can carry an amount read from a wall at dispatch that a certificate never replays (`TagPlan.Wash`, WP4d-3).

## 3. Physics, in numbers

`C + O2 → CO2`, 393.5 kJ/mol: 32.79 MJ per kg of coke, 2.664 kg of oxygen (11.5 kg of air) and 3.664 kg of carbon dioxide per kg of coke.

A deposit of resistance `Rf` is `Rf × k_d × ρ_d` kg/m² (`k_d` 1 W/m K, `ρ_d` 1 200 kg/m³): 0.6 kg/m² at `FOULED` (5e-4 m²K/W), 2.4 kg/m² at the cap. A fouled 200 m² side holds 120 kg of coke: 1 381 kg of air, 3.93 GJ, 440 kg of carbon dioxide.

The law (run in `tmp/laws-audit/decoke.mjs`):

- The coke's own rate, first order in the coke on the wall and in the oxygen's partial pressure: `R_kin = k(T) × p_O2 × m_coke`, `k = 1.67e8 × exp(−18 890 K / T)` per second and atm (157 kJ/mol; recalled from coke burning in catalyst regeneration; a game constant until a source is read). `T` is the stream's temperature at the side's hotter end.
- What the oxygen allows: `R_O2 = ṁ_O2 × 12.011 / 31.998`.
- The burn: `R = R_O2 × (1 − exp(−R_kin / R_O2))`, the first-order passage law of the module on the oxygen. It is below both limits and reaches the oxygen's limit where the coke is hot.

| 1 kg/s of steam at 3 bar through a fouled 200 m² side | Burn, kg/s | Of the oxygen | Heat | Gas warms by | Time for 120 kg |
|---|---|---|---|---|---|
| 3 % air, 300 °C | 1.1e-6 | 0.0 % | 0.04 kW | 0 K | 3 years |
| 3 % air, 400 °C | 1.5e-4 | 5.7 % | 4.9 kW | 2 K | 225 h |
| 3 % air, 450 °C | 8.7e-4 | 33 % | 29 kW | 13 K | 38 h |
| 3 % air, 500 °C | 2.3e-3 | 89 % | 76 kW | 35 K | 14 h |
| 3 % air, 600 °C | 2.6e-3 | 100 % | 86 kW | 39 K | 12.8 h |
| 20 % air, 600 °C | 1.7e-2 | 100 % | 570 kW | 259 K | 1.9 h |
| Air alone, 600 °C | 8.7e-2 | 100 % | 2 850 kW | 2 590 K | 0.4 h |

So the burn starts near 400 °C, is limited by the oxygen from about 500 °C, and steam with a few per cent of air cleans a furnace coil in half a day, as plants do it. Air alone overheats the wall: the existing overheating mechanism (M8) then acts on the side, so the player dilutes the air.

## 4. The design

1. **The wall's coke is its own fact.** A wall holds three deposits: its scale (`fouling`, m²K/W, the Kern–Seaton part), its coke (kg per m² of the clean wall, new) and its salt (kg per m², WP4d-3). The resistance the level reads is `fouling + coke / (k_d ρ_d) + 10 × salt / (ρ_salt k_d)`. Surface coking's growth goes to the coke, with the cap it has today. The cleaning clears all three.
2. **Accounts for compounds that do not ionise.** A record law `account` gives a compound an account tag without a speciation law: `oxygen_account` and `carbon_dioxide_account`, kg of the compound. A vessel settles it as it settles a debt today: the compound becomes the total, the account 0, or the debt waits. An island whose stock holds such an account lists the compound.
3. **The burn's record.** `coke_burn`, law `burn_off` (the constants of section 3), site `heat_side`, uses the oxygen's account, makes the carbon dioxide's, heat 32.79 MJ per kg of coke.
4. **At a dispatch**, where a side's wall holds coke and its last interval passed oxygen: `Reactions.plan(island)` adds a term to the slice's plan, read from the wall then: the heat the passing gas takes, J per kg of gas (`R × 32.79 MJ / ṁ`), never more than half the wall's coke at the last interval's flow. A certificate's plan never holds it (`plan.steady()`), so a decoking island is solved slice by slice.
5. **In the step**, the side's connection gives that heat to what passes it, per kg, beside its own heat law: exactly 0 at no flow, as every heat of a connection. It is booked at the connection as a boundary of its own kind, `REACTION`, so an exchanger's coupling, which reads the `HEAT` booking, does not count it as heat owed to the other side.
6. **In the tag pass**, from what passed: coke burnt = mass passed × the term / 32.79 MJ. The oxygen's account falls by 2.664 kg per kg of coke (a debt), the carbon dioxide's rises by 3.664 kg (on the receiver's water carrier, as the salt's debts); the coke is booked as a `DEPOSIT` entered at the side's pipe.
7. **At the booking**, `Integrity` lowers the wall's coke by that `DEPOSIT` over the clean wall's area, as it books the salt.

Conservation: carbon closes over the wall's coke, the carbon dioxide's account and the compound; oxygen over the account and the compound; energy: the `REACTION` boundary is exactly the coke burnt times 32.79 MJ/kg.

## 5. Simplifications, for the owner's approval

| | Simplification | Effect |
|---|---|---|
| S1 | All the carbon burns to carbon dioxide; no carbon monoxide | A real decoke gives 10 to 30 % of monoxide at 600 to 700 °C, which would lower the heat by up to 20 % and need a second gas record |
| S2 | All the heat goes into the gas on the coked side; the wall passes it on only by the side's own heat law | In an exchanger the other side warms through the hotter gas, not straight from the burning wall |
| S3 | The heat of burning is constant, 32.79 MJ/kg; the coke's own heat content is left out | The true heat at 600 °C differs by under 1 % |
| S4 | The term is set at the dispatch from the last interval (its oxygen, temperature and flow) | One slice of lag. If the flow more than doubles within one slice while the last coke burns, the wall is set to 0 and the excess, at most that slice's burn, is counted in a diagnostics counter |
| S5 | The oxygen and the carbon dioxide change at the next vessel, not in the pipe | Between the side and that vessel the gas keeps its oxygen (1 % on its heat capacity at 2 % of oxygen); a stream that reaches a vent without a vessel carries the change as accounts |
| S6 | The rate reads the stream's temperature at the hotter end, not the wall's skin | In a fired coil the skin is hotter than the gas, so the burn starts a little late |

## 6. Work packages

After WP4d-4, in stage B, in the build's thread, each with its full brief and its numbers run first.

| WP | Content | Hot files |
|---|---|---|
| WPK-1 | The wall's coke as its own fact and the three-part resistance; no behaviour changes (every existing value within roundoff, each stated) | `Integrity`, `IntegritySection`, `PhysicalRegistry` |
| WPK-2 | The law `account`, the two tags and records, the settlement and the island's list | `SoluteExchange`, `SpeciationPlan`, `IslandSets` |
| WPK-3 | The connection's reaction heat per kg in the step and its booking kind `REACTION` | `ConservativeTransport`, `PassiveStepSolver`, the checkpoint's boundary kinds |
| WPK-4 | The record `coke_burn`, the term at dispatch, the tag pass's posting, the wall's booking; the engine test: a coked coil decoked by steam and air, and overheated by air alone | `Reactions`, `TagPlan`, `TagTransport`, `Integrity` |

Later, not in this plan: carbon monoxide; burning a vessel's coke bed; the flare's and the burner's view of the accounts.
