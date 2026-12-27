# Stage A3: the columns on the one water chemistry (design, before code)

2026-12-27, at `2cfc2beba`. For stage A3 of [UNIFIED_AQUEOUS_MODEL_PLAN.md](UNIFIED_AQUEOUS_MODEL_PLAN.md). **[R]** read in the code, **[M]** measured by direct calls,
**[D]** design, reasoned and not built. No A3 code exists. The measurements ran the present column code on a scratch overlay in `tmp/a3-law/` in which the two old
laws are answered by `AqueousLaw`; the overlay is a measuring tool and is not kept.

## 0. In short

- No column has a service. What its trays hold is read from its feeds at each solve: **water trays** or **oil trays**. Water trays run one property model on one plan, whatever bases and acids are there.
- What a service also decided, that the condenser returns all of its condensate, is a fact of the column's top. It becomes the player's choice on the condenser (section 4).
- **One amine alone does not move**: the numbers its 13 test classes print change by at most 7e-15 **[M]**. **Sour water strippers strip better**: 155 to 135 mg/kg of ammonia, 14.7 to 7.9 of sulfide on the reference **[M]**.
- **S41 of the plan is wrong and is not built** (section 3): a salt at the sump's strength on every tray makes a regenerator's wash water an acid of pH 1.1 that holds all ammonia **[M]**.
- Two faults of the one law on a tray, found and with a cure (section 2.3): a condenser at 30 °C, and an amine without water.
- Six questions for the main thread stand in section 11.

## 1. What is removed

| Gone | Its place |
|---|---|
| `AmineLaw`, `SourWaterLaw`, `BoundGas` (`science/solute`) | `AqueousLaw` on a plan |
| `V3AmineProperties`, `V3SourWaterProperties` | `V3AqueousProperties`, then one final class |
| `V3Chemistry.Kind`, `.AMINES`, `.amineId`, `.SourWater`, `.boundCarbonDioxide`, `.boundHydrogenSulfide` | the records; `V3Chemistry` keeps the strong ions (section 3) |
| `SolventService`, `SourWaterService`, `AqueousService` | one final class `WaterTrays` (`science/plant/column`), built from a compound list |
| `ColumnService`, its saved field, its wire enums, its selector, its 26 texts | nothing for the chemistry; `Overhead` for the condensate |
| `TrayRateLaw.MEA`, `DEA`, `MDEA` and `rates(Amine)` | the amines' records (section 5) |
| `SheetCompounds` 102 to 109 | 102 to 107: `AqueousRecords.close`, which already runs last; 109 repeats line 110 **[R]** |
| Refusals: no amine, no water, no gas, amine in sour water, two amines, `UNSERVED` | none: every such feed has an answer |

Two more name a compound by id and move to records: the salt of an off gas (`SourWaterService.salt`, ammonium bisulfide: its two gases and its line, a record of kind `solid`), and Fuller's diffusion volumes (`V3AbsorberEfficiencies` 40; as built one record of the printed table under `transport/`).

With these the five groups of [COLUMN_SERVICE_READERS.md](COLUMN_SERVICE_READERS.md) are empty but for the corrosion laws (`CorrosionStandard`, `CorrosionDigest.Amine`), which are A4's.

## 2. The property model of water trays

### 2.1 The plan **[D]**

- The column's axis holds apparent compounds, as today: water, each master's total, other gases. Bound compounds and ions never stand on it.
- `MaterialCatalog.aqueousPlan(list)`: the plan of an ordered list, compiled once and kept with the catalog, as a view of the network keeps its own. The list is the axis with every bound compound of the amines on it, and the tags are the catalog's ion tags. Without them a master keeps its ions as its molecule (F1 of A1's review), and the enthalpy would be wrong.
- `datasetRevision` ends with `AqueousPlan.revision()`, in place of the two laws' revisions.
- A water without any master (condensate with air) has a null plan: the liquid is the cubic's. This is the same class, no branch of the caller.

### 2.2 One split for every liquid **[D]**

1. Totals per kg of water, all in the water (the tray link). A compound at 0 is read at a trace, as both old models do, so its coefficient is finite.
2. `AqueousLaw.solve`, then the true composition: each gas's molecule; each amine's bound compounds (`state.bound(gas, amine)`); the free amine. Ions that no amine pairs leave the composition: no mass, no volume, no heat (S42).
3. Coefficients: every dissolving master from the law's pressure, every amine the cubic's times its own free share, the rest the cubic's.
4. `amine` becomes a set: `waterAndAmine` and `isSolvent` sum over the amines of the axis, `freeAmineShare(a)` is per amine.

The two old models differ in four constants. One value serves both. The first three were run **[M]**: seven amine classes print the same digits with them, and the stripper sweep accepts the same 1,448. The pressure limit is reasoned: no stripper stands near it.

| Constant | Amine | Sour water | One value |
|---|---|---|---|
| Least share of water and amines in the liquid | 0.5 | 0.2 | 0.2 |
| Gas in the liquid a gaseous feed is started from | 0.5 per amine | 0.1 per water | 0.5 per amine + 0.1 per water |
| Largest molality the law is asked | 100, gases only | 100, gases only | 400, every master |
| Largest pressure | 200 bar | the package's | 200 bar |

The notice is one text, "holds a liquid outside the data of its water's chemistry", from `state.outsideRange`. The 10 mol/kg of `V3SourWaterProperties.DATA_MOLALITY` becomes `pair_range_mol_per_kg` of `ammonium` and `bisulfide`, as chloride has its 3. A drum of the network then says it too.

### 2.3 Two faults of the law on a tray **[M]**

| Case | What happens | Cause | Cure |
|---|---|---|---|
| The reference stripper with its condenser at 30 °C | "flash did not converge" on the one law; today it solves at 30 and fails the same way at 25 | the reflux drum needs 104 mol/kg of ammonia; the model reads no gas above 100, and the coefficient has a kink there | the cap at 400. 30 °C solves (738 mg/kg, 746 today), and 25 °C too, which today fails (1,042) |
| An amine without water (55 million mol/kg) at 250 to 313 K | no answer. The old law gives one, for it does not ask whether the charges are closed **[R]** | *candidate*: the charge balance does not close within its tolerance there | the cap covers the amines too; `everyLiquidIsFinite` passes |

The cap is only a guard: such a drum is past the point where solid ammonium bisulfide falls out, about 40 °C, which the column says already.

## 3. The strong ions: S41 is not built

S41 puts the sump's strong ions, per kg of water, on every tray. **[M]**, a regenerator of 16 trays, feed on tray 3, 0.05 mol of anion per mol of amine:

| | Salt with the amine (today) | S41 |
|---|---|---|
| MDEA, CO2 0.05, H2S 0.30: lean sulfide, mol/mol | 1.0e-5 | 0.4e-5 |
| DEA, the same: lean sulfide | 7.9e-4 | 5.8e-4 |
| MEA, CO2 0.45: lean CO2 | 0.1373 | 0.1367 |
| Amine on the top tray, MEA, MDEA, mol/kg | 0.0042, 0.00011 | 0.011, 0.00048 |
| Wash water, 100 °C, 0.1 mol/kg of ammonia and of sulfide, anion 0.2 for none: pH, ammonia's pressure | 6.8, 391 Pa | **1.1, 0.0008 Pa** |

Above the feed there is no amine and so no salt. With S41 the wash trays would hold every mole of ammonia as its chloride, and ammonia could never leave T-601 with the acid gas (its case 1, `TEST_WORLD_TREATING_PLAN.md` 7.3).

**[D]** In its place, one rule for both kinds: **a salt goes with what does not boil.** Where the feed's amines outweigh the strong anion, the strong ions of a tray are in proportion to its amines; else to its water, as S36.
`V3Chemistry` is then `(strongAnion, strongCation, perAmine)`, not null where the trays hold water. Both of today's columns keep their exact form, and T-701's trace of amine (3e-6 mol/s) changes nothing. Caustic counts in an amine solvent too, by the same measure.

**Changed 2026-12-28** (`UNIFIED_AQUEOUS_A3_CURES_REVIEW.md`): `perAmine` made a step at a trace of amine, 9 % of a caustic water's sulfide. The two measures are now one: a mole of amine counts as 18 kg of water, so the record holds two numbers.

## 4. What each column reads

### 4.1 Water or oil trays (S43) **[D]**

Read at each request, from one flash of the feeds as they enter (an absorber: its solvent and its gas). A feed that names no water is oil and costs no flash.

| The feeds' liquids | Trays |
|---|---|
| The aqueous liquid is the heavier | water trays, section 2 |
| The same, but the feed holds an alcohol and nothing that ionises | the cubic with water on the axis (`ColumnWater`), as today, to the bit |
| The oil liquid is the heavier | oil trays, as today, to the bit |
| No liquid at all | the choice in force; at a start, the same question at the condenser's temperature |

- The choice in force stays until the other liquid is twice as heavy. It is state: the table holds it, and a design is read by its own list (water on it is water trays; an oil design's list never names water **[R]**).
- The lighter liquid goes round the trays into the bottoms at its nozzle's temperature (D10). Above 5 % of the heavier the column says so.
- **[M]** The bundled units are far from the edge: U-300's stripper 22.7 kg/s of oil and no aqueous liquid, U-500's fractionator 15.7 and none, T-601 none and 23.0, T-701 none and 6.38.

### 4.2 The top: does the condensate come back? **[D]**

`Overhead` today follows from the service **[R]**. A column's hardware cannot follow from what flows through it, so it becomes a choice of the player beside the condenser's kind: **Condensate: parted by a reflux ratio** (default) or **all returned**.

| | Parted by a ratio | All returned |
|---|---|---|
| Oil trays | as today | solves where no water comes to the condenser (`V3TotalRefluxTest` **[R]**); with steam or feed water refused: the condensed water has no outlet |
| Water trays | **new**: the distillate is the aqueous condensate with its own ions and bound gas; the receiver's water outlet stays empty. The model solves it **[M]** (ratio 3: 109 mg/kg) | as amine and sour water columns today |

### 4.3 Each kind of column, by what it holds

| Column | Trays | What it reads from the plan |
|---|---|---|
| Crude, vacuum, fractionator, an oil's stripper | oil | nothing; its receiver's water is A2's |
| Absorber with an oil | oil | nothing |
| Amine absorber | water | amines, acid gases, ammonia that the gas brings; rates of the amines (section 5) |
| Amine regenerator | water | the same; ammonia gathers in the reflux and leaves with the acid gas |
| Sour water stripper, a trace of amine too | water | ammonia, acid gases, chloride, caustic; the amine leaves with the bottoms |
| Water wash on a gas, a condensate stripper, a mixture of everything | water | whatever is listed: none of them runs today |

### 4.4 Capability limits of water trays, one text each

| Limit | What the player can do |
|---|---|
| No side draws | remove them; the liquid leaves at the bottoms |
| No steam onto a tray | set it to the sump. **An amine column takes live steam into its sump too**, which its service refused |
| No heat in the sump | a reboiler duty, or live steam |
| All condensate returned under vacuum: no steam ejector | a vacuum pump. This is the top's, not the chemistry's |

The screen states what was found, in the group that held the selector: "Trays hold: water with methyldiethanolamine, ammonia, hydrogen sulfide". It is a reading, not a control.

## 5. Between the network and the trays **[D]**

`WaterTrays`, one class on the network's plan, in place of the three services:

- **In**: `freed` for every column on water trays: tags become their gas, bound compounds their parts. Today an amine column leaves ammonium and bisulfide in its feed to `TopSplit`; on water trays `TopSplit` is no longer asked.
- **Out**: at every liquid product one solve of the law with the vessel link gives the bound shares and the ionised shares together. Today the bound shares come from the tray link and the ionised ones from the vessel link. So a drum behind the column finds its own answer.
- **Traces**: an amine under 1e-6 of the feed is off the axis and leaves with the bottoms. Today it follows the largest amine, or the water.
- **`SplitTable.Solvent`**: per liquid product a share per bound compound and per ion, in place of two arrays and `Ions`.
- **Per mole of feed**: set points count an ion as its gas and bound gas as bound, as both kinds do today **[R]** (`Setpoints` 64).
- **Bands**: `LOADING` where the solvent holds amine; the drift of the dissolved gases (`SOUR_GAS`) over all masters that are gases; the strong ions by section 3's measure.
- **An absorber's limit** (`SolventService.limit`): the law at the gas's pressures, per mole of amines; a solvent without amine takes the oil's rule, whose limit is 0.
- **Foaming**: the clean factor goes from a sour water's 0.60 to an amine's 0.95 as the amines go from 0 to 0.1 % of the liquid's moles; an absorber's stays 0.90 **(S50)**. The foam law then needs no kind.
- **The sump's loss** (`BottomSite.Solvent`): one entry per amine.

**Rates.** An amine's rate constant, viscosity and diffusivity rows go into a block `rate` of its master record, with their sources; the plan's 2.8 names the species, but MDEA's species is the bicarbonate all bases share. With several amines `Ha² = D Σ k_b [B_b]`, the limit sums over them, and the viscosity's logarithm is weighted by mass. One amine keeps its bits.
Efficiencies are read wherever a base has a rate. Ammonia in an absorber's gas takes the gas film alone, `1 - exp(-NG)`, since it only takes up a proton **(S51)**; every other gas is at equilibrium, as today.

## 6. Formats

Read with `git grep`: `main` has shape fields 21, state 60 and `icheme-52`, and no `ColumnService` **[R]**. So nothing below is in a released save, and the batch's numbers can stay.

| Format | Change | Number |
|---|---|---|
| Equipment shape fields | `Service` goes; `Condensate` comes, `RETURNED`, written only then. A fact of the player's | 22 |
| Fluid state | `SplitTable.Solvent` as in section 5, and the trays' liquid | 61 |
| Wire | the column input's two chemistry flags become one with `(anion, cation, perAmine)`; two service enums go, `Overhead` and the trays' liquid come | `icheme-53` |
| Sheet file, templates | `service` goes, `condensate` comes | 2 |
| Sheet results | the column's wire form | 5 |

The batch's own test worlds and scratch saves are made again. The five `.case` files name a service once each **[R]**: `service` becomes `condensate` by one scripted edit, and A5 solves them again. `FORMATS.md` in the same commit.

## 7. The solver around the model **[D]**

- `chemistry() != null` keeps its meaning, "water trays", in the null tests of `science/column/v3` (15 lines **[R]**); none of them changes, so **an oil column's path is to the bit**. The seven tests of `kind()` go: `V3ColumnProperties` (one class), `V3AbsorberEfficiencies` (a base with a rate), `V3Foaming` (S50), `V3ColumnInput.withSteamOnAxis` (every water tray), `V3InputDigest` (one form), and two that only choose a word.
- `V3AqueousInitializer`: the solvent is water and the amines; `components()` is the plan's masters. `sameChemistry` compares the strong ions and their measure; the axis is compared beside it already.
- `V3InputDigest`: one form, `v3-chemistry-r2`. A digest without chemistry does not move; an amine's does.
- `V3AbsorberRun.withoutChemistry` serves a water without a rated base too.

## 8. References that move

**[M]** by direct calls of 19 test classes on both laws; the new values with section 2.2's constants. Bound: as each test has it.

**Amine columns**: regenerator, absorber, efficiencies, foaming, enthalpy, `ColumnSolve`, the sheets, the running columns: 159 tests in 13 classes. All pass today; on the one law all but the one below (and `everyLiquidIsFinite`, which section 2.3's cap cures).
The largest change of a printed number is 6.7e-15. Rounding also moves how many cycles an island rests, by at most 6 of 400.

| Reference | Now | New |
|---|---|---|
| `aColumnWithoutFoamingIsTheOneItWas`: the bit sum of its profile and its request digest | -8049952903522831084 | another; the test then pins the new bits and says why |

**Sour water strippers**: 10 trays, 1.6 bar, 0.30 mol/kg of ammonia, 0.20 of sulfide.

| Bottoms, mg/kg | Ammonia, now | New | Sulfide, now | New |
|---|---|---|---|---|
| 2.5 MW | 572.5 | 511.8 | 68.0 | 43.3 |
| 3.0 MW | 155.1 | 135.1 | 14.7 | 7.90 |
| 3.5 MW | 46.9 | 40.9 | 2.86 | 1.13 |
| 3 MW, diameter 1.2 m | 153.0 | 133.2 | 14.5 | 7.78 |
| 3 MW, ratio 3 | 125.1 | 108.9 | 11.2 | 5.79 |
| Live steam, 77 mol/s | 97.4 | 84.8 | 8.28 | 4.11 |
| Condenser 115 °C, idle | 65.1 | 56.7 | 4.66 | 2.04 |
| Condenser 40 °C | 454.4 | 425.4 | 52.7 | 35.0 |
| Chloride 0.01 mol/kg | 295.5 | 284.7 | 0.0047 | 0.0005 |
| The same at 4.5 MW | 189.0 | 188.8 | 0 | 0 |
| Chloride and sodium 0.01 | 160.7 | 140.9 | 17.6 | 10.3 |
| Running column, chloride with caustic (`causticFrees…`) | 193.4 | 175.7 | | |
| At the edge: 16 trays, 1.2 bar, mol/kg | 0.00988 | 0.00848 | | |

| Other | Now | New |
|---|---|---|
| Ionised in the bottoms at 2.5 MW, ammonia and sulfide | 0.0645, 0.9829 | 0.0504, 0.9865 |
| Heat a feed at 95 °C lacks to boil | 0.31 MW | 0.28 MW. So 7 mol/s of steam, 0.28 MW, now just boils it, and `steamThatDoesNotBoilTheWaterLeavesWithIt` takes less steam |
| Vapour in the sump of the barely boiling column | 4.06 mol/s | 4.20 |
| Sweep of 1,458 columns: accepted, the rest cannot boil | 1,447 | 1,448 |
| `aDeadlineInTheLastStart…`: the seeds' own failure | `NONCONVERGENCE` | `ACCEPTANCE_AUDIT_FAILURE` |

Temperatures move by 0.02 K at most, the condenser's duty by 0.3 %, the overhead's water not at all.

**The units' sheets.** U-600 does not move in any of its printed digits. U-700: stripped water 37.3 to 31.4 mg/kg of ammonia, 2.00 to 0.69 of sulfide; sour gas 0.44531 to 0.44537 kg/s. U-300, U-400 and U-500 were not run: their rich solvents hold ammonia, today as a dissolved gas. U-400 has the most, 0.0083 mol/kg: in its rich solvent at 60 °C 79 % of it becomes ammonium and the sulfide's pressure falls by 0.36 % (28,752 to 28,649 Pa) **[M]**.

**Not computed, since they need the new class:** the bound shares of a product by the vessel link (*candidate*: under 0.1 % of an amine's gas, S38); T-601 and the three absorbers with their ammonia; a distillate on water trays.

## 9. Tests

| Class | Change |
|---|---|
| `V3AminePropertiesTest`, `V3SourWaterPropertiesTest` | one `V3AqueousPropertiesTest`; their cases stay, and add: MDEA with ammonia, two amines, amine and ammonia with chloride, water with no master; water-only against the cubic to the bit; a drum of 104 mol/kg |
| `V3AmineRegeneratorTest` | + **ammonia in the feed (T-601's 1 to 980)**: solves cold and warm, closes, ammonia leaves with the acid gas alone; with 0.05 of anion as well |
| `V3AbsorberTest`, `V3AbsorberEfficienciesTest` | + a gas that brings ammonia; two amines; a water wash |
| `V3SourWaterStripperTest` | the values of section 8; + a trace of amine moves nothing beyond 1e-6 |
| `TrayRateLawTest` | rates from the records, to the bit |
| `SolventServiceTest`, `SourWaterServiceTest`, `ColumnServiceTest` | `WaterTraysTest`: every element closes from the network to the trays and back, for each mixture; the tray liquid's choice and its hysteresis |
| `ColumnSolve*`, `*RunTest`, `Flowsheet*Test` | no service; + an amine column on live steam; a sour water with a reflux ratio; a feed that turns from oil to water and back; a design built as the default column and fed sour water |
| `EquipmentShapeCompatTest`, `ColumnWireTest`, `IntegrityTest`, `ColumnTemplatesTest` | the formats of section 6 |
| `AmineLawTest`, `SourWaterLawTest`, `BoundGasTest` | their states move into `AqueousLawTest` as pinned numbers, so that the old laws can go. The scripts in `tools/amine-absorption/` stay as the reference |
| Guard, new in `LayeringTest` | no class of `science/column`, `science/plant/column`, `science/flowsheet`, `science/fluid` names an amine, ammonia or an acid gas by id |

## 10. Order, and what waits for Gradle

Each step is a commit that compiles, checked by direct calls.

1. The records' `rate` block, `aqueousPlan` on the catalog, `V3Chemistry`, `V3AqueousProperties`. **Gate:** the five mixtures of the plan solve as columns, T-601's ammonia first. It gathers in the reflux as in a sour water's, but above an amine: no measurement here covers it. If it does not solve, I stop and report.
2. Efficiencies, foaming, the solver's words and digest.
3. `WaterTrays`, `SolventFeed`, `SplitTable`, the running column's cycle, the tray liquid.
4. `Overhead` as a fact, the formats, `FORMATS.md`.
5. Sheets, templates, screens, texts in `en_us.json` (26 go, about 10 come), the guide's chapter; the renders of the column's page.
6. The old laws and services removed; the guard; the review.

**Waits for Gradle**, after A2's own proof: `select`'s picks for A2 and A3; by name the left-out sweeps (stripper, regenerator and absorber cold starts, the warm start sweep), the corpus and codec tests, the hold gates of the columns; the game tests `regenerator`, `sour-water` and one absorber's.
Counters to compare: V3 iterations, law solves and flashes per request. An oil column whose feed names water gets one flash more per request.

**Another thread's files.** `testworld/*` is the plant thread's. `CrudeUnitPlant`, `HydroUnit`, `HydroUnitRig`, `TreatingRig`, `TreatingUnit` and `TreatingUnitSheets` name a class that goes, `LoopAbsorber` and `SourWaterUnitSheets` the setting **[R]**. Steps 3 to 6 do not compile without them.

## 11. Questions

| # | Question | Options | I propose |
|---|---|---|---|
| 1 | The condensate as a choice of the player (4.2) | A: the choice, beside the condenser's kind. B: derived from the design's trays at the build, fixed after | **A**: equipment does what the player built; B hides a chemistry in the hardware |
| 2 | S41 (section 3) | A: salts go with the amines, else with the water. B: S41 | **A**, on the measurement |
| 3 | A reflux ratio on water trays (4.2) | A: built, with a distillate of water. B: refused, "return all of the condensate" | **A**: else a default column fed sour water refuses |
| 4 | Format numbers (section 6) | A: 22, 61 and `icheme-53` stay. B: the state takes 62 | **A**, if no test world of the batch has to be kept |
| 5 | Who edits `testworld/*` (section 10) | A: I, after package T is merged, name changes only. B: the plant thread, on my branch's classes | **A** |
| 6 | S50 (clean foaming factor by the amine's share) and S51 (ammonia by the gas film) | open to the owner's veto | as written |

## Annex: edits in the plant thread's files, names only

Made on this branch so that it compiles (ruling of 2026-12-27, question 5). The plant thread's side of these files wins the merge; the list is then applied again. `WaterTrays` is `science.plant.column.WaterTrays`; each import of `SolventService` goes.

| Step | File | Old | New |
|---|---|---|---|
| 3 | `testworld/HydroUnitRig` (two places) | `SolventService.HYDROGEN_SULFIDE` | `"HydrogenSulfide"` |
| 3 | `testworld/TreatingRig` | `SolventService.HYDROGEN_SULFIDE` | `"HydrogenSulfide"` |
| 3 | `testworld/TreatingRig` | `new SolventService(TreatingUnit.AMINE, axis).loading(moles)` | `WaterTrays.on(axis).loading(moles)` |
| 3 | `testworld/TreatingUnitSheets` | `SolventService.HYDROGEN_SULFIDE` | `"HydrogenSulfide"` |
| 3 | `testworld/TreatingUnitSheets` | `new SolventService(TreatingUnit.AMINE, axis).network(apparent, temperature, 0)` | `WaterTrays.on(catalog, axis).network(apparent, temperature, V3Chemistry.WATER)` |
| 3 | test `testworld/HydroSizing` | `SolventService.holdsAmine(` | `WaterTrays.holdsAmine(` |
| 3 | test `testworld/TreatingUnitTest` (five places) | `new SolventService(TreatingUnit.AMINE, …)`, `SolventService.HYDROGEN_SULFIDE` | `WaterTrays.on(HydroSizing.CATALOG, …)`, `"HydrogenSulfide"` |
| 4 | `testworld/CrudeUnitPlant` | `choices.withService(ColumnService.of(input))` | `choices.withCondensate(Condensate.of(input))` |
| 4 | `testworld/HydroUnit` | the same, and the import `equipment.ColumnService` | the same, and `equipment.Condensate` |
| 4 | `testworld/LoopAbsorber` | `"service":"AMINE",` in the door's text; `absorber(…, lean.temperature())` | gone; `absorber(…, lean.temperature(), true)` |
| 4 | `testworld/TreatingUnitSheets`, `testworld/SourWaterUnitSheets` | `"service":"AMINE"`, `"service":"SOUR_WATER"` | `"condensate":"RETURNED"` |
| 4 | `data/icheme/test_world/u300.case`, `u400`, `u500` | the absorber's line `"service": "AMINE",` | gone |
| 4 | `u600.case`, `u700.case` | `"service": "AMINE"`, `"service": "SOUR_WATER"` | `"condensate": "RETURNED"` |
| 4 | test `testworld/TreatingUnitTest`, `testworld/SourWaterUnitTest` | `Setpoints.of(point, ColumnService.of(design))` | `Setpoints.of(point)` |
| 6 | `testworld/TreatingUnit`, `testworld/TreatingRig` (four places), tests `testworld/HydroChecks`, `testworld/TreatingUnitTest` | `V3Chemistry.boundHydrogenSulfide(AMINE)`, `V3Chemistry.boundCarbonDioxide(AMINE)`, and the import | `AMINE + "HydrogenSulfide"`, `AMINE + "CarbonDioxide"` |
| 6 | test `testworld/SourWaterUnitTest` | readings `stripped_ammonia`, `stripped_sulfide` | `stripped/Ammonia`, `stripped/HydrogenSulfide` |

The five `.case` files are gzip of a byte 1, the sheet's length in four bytes, the sheet and its results: an edit of the sheet's text corrects the length.
