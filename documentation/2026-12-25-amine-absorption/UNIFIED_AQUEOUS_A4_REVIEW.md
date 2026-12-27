# Stage A4 as built: one pH for the readers

2026-12-28. The plan is [UNIFIED_AQUEOUS_MODEL_PLAN.md](UNIFIED_AQUEOUS_MODEL_PLAN.md), section 6, A4. **No Gradle run yet**: results are direct calls of the test classes, or probes. *Measured*, *read* and *reasoned* are marked.

## What changed
- **One reader**, `WaterReader` (`science/aqueous`): the one law on the water of a stock that something reads and does not solve. A vessel's walls, its contents page, a
  sheet's streams, a column's spots all ask it. It knows every master of the records, so a list without an acid or a base (a boiler feed, a cooling tower) has a pH too.
- **What it counts**: every ion, strong ion and dissolved molecule, the amines with what they hold bound, the hardness, and a gas over the water at its partial pressure.
  So a stock whose water nobody solved (a junction, a stream before its drum) reads as the vessel that would solve it.
- **Against the vessel**: seven mixtures at 40 and 80 °C, closed by the network's own answer, read back within 0.0175 of the pH they were solved at (*measured*, `WaterReaderTest`).
- **The ionised gases count** in the partial pressures of the corrosion law (`CorrosionStandard.digest`): hydrogen sulfide, ammonia, carbon dioxide.
- **The amines are records**: `CorrosionDigest.Amine` and the formulas are gone. Three records of a new type, `attack`, hold each amine's place between the two measured laws (1, 0.5, 0)
  and its loading limit (0.35, 0.35, 0.5). A mixture of amines takes the mean over its moles; before, the larger amine alone. An amine without such a record is refused when the catalog loads. They
  enter no fluid's identity.
- **Special cases that went**: the pH of an amine water (none before), `unheld` on the acid chloride's rate (the pH counts the amine now, so it was counted twice), water's own product as an argument through eight methods,
  `StockDigest.Ions`, `netStrongAcid`, `waterProduct`.
- **Guards** (`LayeringTest`): the walls' package names no compound of the water; `acidSidePh` has one caller.

## Choices
- **The reader solves again** what a vessel solved, on its state. The other form, a pH kept on each vessel, would be a stored value for every node and none for pipes, sheets and products. It removes the netted form from every reader but the soil.
- **The column's receiver keeps its own pH** (`TopSplit`, shown as "Sour water pH"): it is solved with the off gas over it, and its product alone has lost the ammonia that stayed in that gas. The condenser's wall now reads the same number (2.593; 2.569 before).
- **Carbon dioxide's ions count too** (*an assumption*): one rule for all gases, and what a water of ammonia and carbon dioxide read before stage A2. A real wall at pH 8 is attacked less than that.
- **Vapour is ideal in the reader** and a molecule's activity coefficient in the water is taken once; both are inside the 0.0175.

## What moved
*Measured* on the crude, sour water, treating and diesel sheets, stage A3's build against this one, carbon steel:

| Where | Old: mm/y, pH | New: mm/y, pH | Why |
|---|---|---|---|
| Crude column T-101, governing spot | 8.620, 1.574 | 8.201, 1.636 | pH on activity |
| Its sour water, drum D-201 | 2.523, 2.569 | 2.475, 2.593 | The same |
| Sour water drum D-701 | 0.066, 6.67 | 0.299, 7.89 | Ions counted |
| E-701, P-701 | 0.108, 6.67 | 0.523, 7.89 | Ions counted |
| Stripper T-701 | 0.104, 6.07 | 0.503, 7.14 | Ions counted |
| Cold separator D-301 | 0.159 (sour water), 6.69 | 0.513 (ammonium bisulfide), 7.34 | Ions counted |
| Diesel absorber T-302, the rich amine | 0.040 (amine), none | 0.052 (ammonium bisulfide), 8.32 | The solvent holds ammonia as ions |
| U-600, every amine wall | 0.013 and 0.040, none | the same, 7.28 to 10.10 | Only the pH is new |

- The sour water rows are **not a new law**: from stage A2 to here the ionised part was missing from the partial pressure and the rates were too low. *Reasoned*, not run: they are back where a build without ionised sulfide had them.
- **Consequence for the plant**: carbon steel in the sour water service loses about 0.5 mm/y, four to five times what this batch showed since stage A2. The test world's materials were not looked at.
- Pinned numbers: hydrogen chloride at 0.00274 mol/kg pH 2.56 → 2.585 (bound 0.01); exactly neutralised by ammonia 7.00 → 5.93 (the full chemistry's answer, given as 5.90 by the older plan); 110 mg/kg of hardness 8.32 → 8.28 (0.005), with 100 mg/kg of acid at 311 K 3.26 → 3.29 and 1.11 → 1.09 mm/y;
  `ColumnPartsTest`'s condenser 1.9446 → 1.9874 and 4.174 → 4.033 mm/y, its wet top at 370 K 0.9446 → 1.0305 and 14.32 → 13.36 mm/y; neutral water at 180 °C 5.33 → 5.69.
- No saved format, wire format or format number moves. A wall's saved loss is a fact and stays.

**Later (2026-12-28):** a water is now read where its state is made, not by each reader: `UNIFIED_AQUEOUS_A4_CURES_REVIEW.md`.

## What still has a pH of its own
| Where | Why |
|---|---|
| `SoilWater`, by `Speciation.acidSidePh` | A column of soil holds tags, no compound; its hazard index was anchored on this form. The only caller left |
| The units on accounts: desalter, boiler drum, tower basin, reactor, purifier | Unchanged, as ruled: they settle their ions by accounts and solve no water. Their walls and contents read `WaterReader` |

## Open
- **The top and the condenser of a column that returns its condensate** (T-601, T-701) are read dry or not at all: the parts are read from the products, and the returned water is in none. They are a real stripper's most attacked places. Older than A4; not changed here. **Cured 2026-12-28**, [RATED_TRAYS_REVIEW.md](RATED_TRAYS_REVIEW.md), section 2.
- An amine beside ammonia at an absorber's pressure: the "partial pressure" of a liquid without vapour is its mole share times 100 bar (as before), which overstates it.

## Tests by direct call
65 classes that read a wall, a digest or a stock's contents. What fails is known and older: `TreatingUnitTest` 3 and `SourWaterUnitTest` 4 (stored numbers, package T), `OperationColumnTest` 2 (the game's language files). Oil columns: the same bits.

## What waits for Gradle
The picks of `affected.mjs select` with A2's and A3's; the GameTests that read a wall (`IntegrityGameTests`).
