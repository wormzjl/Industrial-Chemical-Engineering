# The fixes of the water chemistry's review (package R)

2026-12-29, `claude/amine-column-proof-c4b33c`. The findings are [WATER_CHEMISTRY_REVIEW.md](WATER_CHEMISTRY_REVIEW.md)'s. **Written, not proved: no Gradle run yet.**
Marks: *measured* = seen in a probe on classes built by `javac` alone, for guidance; *read* = the code says so.

## What was wrong, and what it does now
| Finding | Cause | Now |
|---|---|---|
| A1, one liquid in two slots | *Measured*: the flash returns the pair, 799 of 800 times around four such states. *Read*: its Newton finish returned without the test for equal products, and the phase check then seeded the vessel with the second slot | The test stands on the flash's final products and in the fold every accepted phase set goes through. The larger slot keeps the liquid. Tolerance unchanged |
| B1, A2, a move that does not close | One rule for a water with an amine, another without; a certificate asked the law again and got "it moves" each time | One rule for every water: half the move is tried, down to 1/64; then the vessel keeps its split |
| B4, a law solve on the server thread | `pending` solved to know whether a home moves | The interval's start leaves with the node that it asked and the vessel kept its split. `pending` reads that and amounts, and solves nothing. Nothing new is saved |
| A vessel that never rests (C10) | *Read and measured*: the correction for the heat of binding was left out under 0.001 K; the plain step overshoots, grows from start to start and never ends | The limit is gone: every move is corrected |
| B2, a water outside its data says nothing | Only an amine had a notice | One notice, from the law's own flag, for any water. It also fires where a hot water holds a trace of an acid gas |
| B3, C1, compounds named in the tray's rate law | Two gases typed in; a mercaptan met the gas film alone | What a gas does in the film is a field of its record. A gas that passes its proton at once meets the reversible limit |
| C3 | An ion that does not react did not count in water's activity | It does: 0.933 for 0.965 at 2 mol/kg of caustic. The reference script too |
| C5, C6 | The count of masters failed late; a plan's revision left out the acid it counts as a charge | Refused by file; named |
| C7 | The soil's pH read three tags by name | Every ion by its charge and strength in the records: spent caustic reads pH 8.3 for 10.1 |
| C8 | A strong base's ions were no cations on a tray; a concentrated acid was read in two masses of water | Both cured |

Not built, by ruling: C2 (ammonia's property record keeps its revision) and C4 (no sulfide ion, S56).

**Open**: one of the 3,594 random vessels still swings, by 3 to 20 K. It is a corner: 12 mol/kg of hydrochloric acid with an amine, ending at -20 °C. *Measured*: the cubic splits its
amine water in two liquids at one split of the acid and in one at the other, and the chemistry follows the water. Before, a skip hid it. No case is added; the test counts a vessel that ends under
0 °C apart, at most one a seed. Two vessels with a trace in a full amine rest only after 40 and 107 starts, as before.

## The reversible limit
`E = 1 + (what the gas's ions carry) / (D (Ai - A0))`, Olander 1960, with every base of the water, water's own anion among them, and one root per gas and tray. D6's tray, 45 wt% MDEA at 45 °C and 50 bar:

| Gas | Pressure, Pa | Amine protonated | E before, now | Efficiency before, now |
|---|---|---|---|---|
| Hydrogen sulfide | 50,000 | 1 % | 72.6, 25.9 | 0.866, 0.757 |
| Hydrogen sulfide | 50,000 | 40 % | 44.4, 12.2 | 0.826, 0.605 |
| Hydrogen sulfide | 500 | 1 % | 7,165, 254 | 0.927, 0.910 |
| Hydrogen sulfide | 500 | 40 % | 4,343, 21.8 | 0.926, 0.728 |
| Methyl mercaptan | 500 | 1 % | gas film alone, 1.74 | 0.901, 0.366 |
| Methyl mercaptan | 500 | 40 % | gas film alone, 1.01 | 0.901, 0.251 |

With a constant without bound it is the irreversible limit it replaced; without capacity it is 1. Both are tests, and so is Olander's printed closed form.
Two choices beyond the ruling: water's own anion is a base, for else a caustic water would take no mercaptan, and it diffuses as the gas, about half its real value.

## References that moved
| Reference | Old to new | Bound |
|---|---|---|
| `AqueousLawTest`, states with 0.05 to 0.2 mol/kg of a strong ion | pressures up to +0.32 %, pH up to -0.0002 | 1e-10 |
| `AqueousLawTest`, states with 4.5 to 10 mol/kg | pressures -0.63 to +0.55 %, pH up to +0.028 | 1e-10 |
| `TrayRateLawTest`, hydrogen sulfide's rows | see above; 0.959 to 0.954 into MEA, 0.946 to 0.854 into DEA at 2 bar | 1e-9 |
| `TrayRateLawTest`, carbon dioxide's rows | not moved | 1e-9 |

Two column tests fail until their values are restated from the Gradle run. In a probe *(measured, for guidance)*:
- `V3RatedTraysTest.aStrippersGasesAreFilmLimited`: hydrogen sulfide on the reference stripper's trays 0.42 and 0.55 for 0.9 (two trays seen); its water keeps 202 mg/kg of ammonia for 162.
- `V3AbsorberEfficienciesTest.theRecycleGasOnItsOwnEfficiencies`: the top tray 0.862 for 0.897.

Ammonia still meets the gas film alone (S51), 0.95 a tray in the same stripper, though it too passes a proton both ways. Not in the ruling, not built.

The units' hydrogen sulfide (T-302, T-401, T-502, U-600's absorber) and T-601's lean loading are measured in the Gradle run.
