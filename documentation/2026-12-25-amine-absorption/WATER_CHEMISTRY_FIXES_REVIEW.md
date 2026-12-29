# The fixes of the water chemistry's review (package R)

2026-12-29, `claude/amine-column-proof-c4b33c`. The findings are [WATER_CHEMISTRY_REVIEW.md](WATER_CHEMISTRY_REVIEW.md)'s. **Proved under Gradle and in both game reviews; three limits of the plants fail and wait for their sizing (last section).**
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
| `V3AbsorberEfficienciesTest`, recycle gas on MDEA | tray 1 0.897 to 0.862, tray 10 0.826 to 0.642 | 0.01 |
| `V3AbsorberRunTest`, a quarter less solvent, dirty | treated gas 0.822 to 1.678 mol/s | 0.04 |
| `V3FoamingTest`, percent of flood | clean 0.659 to 0.666, dirty 1.108 to 1.119 | 0.005, 0.01 |
| `V3FoamingTest`, the sweep | the looser bound (1e-3) holds from 0.99 of flood on the top tray, for 1: one solvent of 648 reads 0.9996, and the next ones carry 4e-5 less | |
| `V3RatedTraysTest`, hydrogen sulfide on the reference stripper | 0.9 on every tray to 0.42 to 0.63 (tray 2: 0.416 and 0.494; tray 5: 0.550 and 0.618) | 0.01 |
| `V3RatedTraysTest`, ammonia left over equilibrium trays' | 1.22 to 1.52 (162 to 202 mg/kg); with less ammonia 2.33, inside its 2.3 | 0.03 |
| The test treater (`AbsorberRunTest`, `ColumnSolveAbsorberTest`, `FlowsheetAbsorberTest`) | 3.6 to 8.4 ppm; running 3.7 to 8.2 | 5 % to 0.5 ppm |
| The same, fresh solves at 0.8, 1.1, 1.2, 1.3, 1.5 of its gas | 2.9, 6.7, 54, 340, 1,019 to 3.7, 25, 128, 400, 1,036 ppm; the table reads at most 119 ppm too clean near the limit, for 50 | 120 |
| `AbsorberRunTest`, a swing of 20 % | at most 102 ppm under a fresh solve, for 47: now bounded by the peak's own fresh solve | 0.9 of it |
| `ColumnSolveAbsorberTest`, the gas of an outage | 6.8 ppm; its band is 0.3 to 10, was 5; a warm start is followed until it stands, for its first solve is 23 % off | 10 % |

Not from this package, found by its run: `AqueousSolventDataTest` (18 Henry records, was 15) and `TagSetTest` (the ions of sulfur dioxide and the mercaptans are accounts) were left behind by the
packages of those compounds. Their own runs lost a test process to the known fault of the JDK's compiler on `Stills::arrive`, with every class it had left, and the loss was not seen then. It happened again
here; the 343 classes it left were run after it.

## The proof under Gradle
4,787 tests of `select`'s picks since `4b74ce6b4` with the save and compound tests that the lane leaves out. No `FULL` line. All pass but four:
- **T-302's treated gas**, `HydroDieselUnitTest.theSheetMakesThePlansProducts`: 6.85 ppm on a limit of 5.
- **T-601's lean loading**, `TreatingUnitTest.theAbsorbersGetTheirLeanSolvent`: 0.00373 on 0.0033 within 10 %.
- **T-701's ammonia**, `SourWaterUnitTest.theWaterIsStripped`: 69 mg/kg for 55, over the test's 60; the unit's limit of 100 holds.
- `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`: a line without its translation, as before; the translation commit's.

The first three are the plants' sizing. Neither the law nor a limit was touched. No stored case is stale by its test (each stream within 0.2 %); they show the old hydrogen sulfide until they are made again with the new sizes.

| | Sheet, old to new | Joined world, old to new |
|---|---|---|
| T-302, treated gas, ppm of hydrogen sulfide | 2.16 to 6.85 | 2.65 to 8.21 |
| T-401 | 0.46 to 0.46 | 0.56 to 0.68 |
| T-502 | 0.52 to 0.54 | 0.62 to 0.79 |
| T-601, lean loading | 0.00334 to 0.00373 | 0.0034 to 0.0038 |
| T-701, ammonia in the stripped water, mg/kg | 55 to 69 | not in this world |
| T-701, hydrogen sulfide in it, mg/kg | 2.1 to 3.9 | not in this world |

U-600 has no absorber of its own in the code. The sheets take the lean solvent at 0.0033; the world's comes at 0.0038, so its gas is worse than the sheets'.

Both game runs passed with no job cut off and none held: `review-reaction-build`, and `review-reaction-world` to tick 15,537 (before 16,759). The three units and U-600 reach every mark within 6,301 ticks (before 6,457).

Open: ammonia still meets the gas film alone (S51), 0.95 a tray, though it too passes a proton both ways. Not in the ruling, not built.

## Open after the proof (2026-12-29, STORAGE_CUT_PLAN.md section 10)

**Written, not run: an absorber's warm start settles in its own job.** It took one pass on the trays of the state before and read 23 % off after an outage. It now goes on
for up to five passes, as a first solve does (`V3AbsorberEfficiencies.solveOn`). The bound of `theGasOfAnOutageIsSolvedFromAnyStart` goes from "follow it until it stands, 10 %" to 2.7 % of the
job's own answer: what 756 steps left on trays within 0.005. To watch at the proof: the longest job, five warm solves in one.

**Open, not built: the table reads up to 119 ppm too clean near the solvent's limit.** A table is one solve: each compound's share at the top is fixed, and past the limit loading the rest of the
gas goes by. The trays pinch gradually before that.

| Gas, share of the solved | 0.8 | 1.0 | 1.1 | 1.2 | 1.3 | 1.5 |
|---|---|---|---|---|---|---|
| Table of 1.0, ppm of hydrogen sulfide | 8.4 | 8.4 | 8.4 | 8.4 | 397 | 1,116 |
| A fresh solve | 3.7 | 8.4 | 25 | 128 | 400 | 1,036 |

It shows for 160 to 280 s of process time, until the new state's own table applies. The form for a later batch: a table of two solves, the second on more gas (0.95 of the limit loading, at most 1.2
times the gas); between them the logarithm of each acid gas's share at the top runs straight in the rich loading, past the second the bypass starts from it. *Computed* on the numbers above: 33 ppm
at 1.1, 128 at 1.2, so about 10 ppm too dirty at the worst. It costs one more warm solve a table and a state field.

**Open, not built: a desalter's contents get no water chemistry.** Its table flashes them; its ions stay as they arrived (*read*: only `SoluteExchange`, the sheets and the columns ask the law).
