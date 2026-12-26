# Survey: the solute, speciation and reaction code as it stands (for one shared model)

Read 2026-12-26 at `b2e1cfafd`, by reading alone; nothing was run. Every line is **read** unless it starts with *reasoned*.
Paths: `S/` = `src/main/java/com/wormzjl/icheme/science/`, `R/` = `src/main/java/com/wormzjl/icheme/runtime/fluid/`,
`M/` = `src/main/resources/data/icheme/materials/`, `CG/` = `documentation/reference/code-guide/`,
`SP` = `documentation/2026-11-16-solute-reaction-system/SOLUTE_REACTION_PLAN.md`, `AP` = `documentation/2026-12-25-amine-absorption/AMINE_ABSORPTION_PLAN.md`.

## 1. Representation

- An ion is a tag: kg on one carrier compound, no mass, volume, heat capacity or pressure of its own; no flash, step or identity reads it (`S/solute/TagKind.java:11-13`).
- The kg count the `molar_mass_kg_per_mol` unit of the record, which for the three volatile ions is the **element**, not the ion: ammonium 0.014007 (N), bisulfide 0.032065 (S), acid_chloride 0.035453 (Cl); caustic 0.039997 (NaOH) (`M/solutes/*.json`). Mol = kg / that mass (`S/solute/TagModel.java:114-126`).
- Storage: `TagSet`, kg `[tag][carrier]` on the model's conserved axis, compounds then water last (`S/solute/TagModel.java:7-17`; `CG/solutes-reactions.md:22-23`). A stock without a `TagSet` has its default profile. It hangs on `PassiveNetwork.Inventory.tags` (`SP:141`).
- An ion tag is an **account**: it may be below 0, a debt of its compound that a holdup settles (`TagModel.java:133-138`, `244-259`; `CG/solutes-reactions.md:114-118`).
- Movement: `TagTransport`, once per solved interval after the solve, never per step (`S/fluid/network/TagTransport.java:17-21`). Scopes ALL, LIQUID, GAS, FREE; ions on water use FREE, the water of the aqueous liquid, else its liquid (`:65-70`; `CG/solutes-reactions.md:121-124`).
- The pass strands a dissolved tag whose carrier has no liquid (`TagTransport.java:268-309`). `ammonium` and `bisulfide` name `heaviest_cut` but only the water carries them, and the target must carry the tag (`TagModel.java:149-157`), so they stay on the water carrier (*reasoned* from these two).
- 40 tag records in `M/solutes/` (the guide says 39, `CG/solutes-reactions.md:23`). w = water, p = cuts, c = other compounds:

| Group | Tags |
|---|---|
| Ions with an ionisation record | `ammonium` (w, dissolved, cation), `bisulfide` (w, dissolved, anion), `acid_chloride` (w p, class acid_gas, anion) |
| Strong cation, no ionisation record | `caustic` (w p, dissolved, cation) |
| Other water tags, no charge | `hardness`, `dissolved_salts`, `degraded_amine` (w); `salt`, `hydrolysable_chloride` (p w, spread by holdup) |
| Accounts of non-ionising compounds (w p c, bound) | `water_`, `hydrogen_`, `oxygen_`, `carbon_monoxide_`, `carbon_dioxide_`, `methane_`, `ethane_`, `ethylene_`, `propane_`, `propylene_`, `n_butane_`, `isobutane_`, `butene_1_`, `isobutene_account` |
| A cut's contents | `sulfur`, `hindered_sulfur`, `refractory_sulfur`, `nitrogen`, `acid`, `nickel`, `vanadium`, `asphaltene_nickel`, `asphaltene_vanadium`, `asphaltenes`, `resins`, `asphaltene_cores`, `coke_fines`, `cracked`, `cracked_paid`, `hydrogen_given`, `hydrogen_taken` |

- No tag exists for bicarbonate, carbonate, carbamate, a protonated amine or sulfide S2−.
- An amine's bound gas is different: six **compounds** with moles, one amine plus one gas each: `Monoethanolamine`, `Diethanolamine`, `Methyldiethanolamine` + `CarbonDioxide` or `HydrogenSulfide` (`M/components/*_carbon_dioxide.json`, `*_hydrogen_sulfide.json`; `M/packages/refinery.json`, revision `refinery-tier1-r7`).
  - Properties `M/properties/bound_*.json` (`bound-gas-r1`): PR78 constants set so the compound stays in the aqueous liquid (Tc 1335 to 1544 K), density, ideal-gas Cp, viscosity (the amine's), formation enthalpy and heating value, and `enthalpy_offset_j_per_mol` (+5,700, +42,500; −28,500, −2,500; +38,900, +58,900 for MEA, DEA, MDEA with CO2, H2S). The offset carries the heat of absorption (the MEA CO2 record's `source`: 85 kJ/mol at 80 °C).
  - Binary constants chosen by scan: `M/interactions/amine_water_pr78.json`. At most 1.4e-10 of a bound compound in a vapour (`AP:77-80`).
  - The amine ids and the pairing are hard-coded: `S/solute/BoundGas.java:68-75`, `S/solute/BoundGasPlan.java:15-20`, `S/column/v3/V3Chemistry.java:35`.

## 2. Records and the existing per-system plan

- Class `Reaction.Ionisation` (`S/reaction/Reaction.java:605-641`), one law of the sealed `Reaction.Law` (`:126`). Files `M/reactions/{ammonia,hydrogen_chloride,hydrogen_sulfide,water}_ionisation.json`.
- Fields: `kind` (`acid`, `base`, `water`), `volatile` (one compound), `ion` (one tag), `constant_at_reference`, `reference_kelvin`, `slope_kelvin`, `strong`, optional `bromley` (acids only); the record around it has `id`, `revision`, `source`, window, sites, enthalpy (`none` in all four).
- Constant: one exponential, `K_ref exp(slope (1/T − 1/T_ref))` (`:638`). It relates the ion to the compound's **fugacity**, dissociation over Henry in one number: acid `K = γ² h m / f`, base `K = m/(h f)` (`:608-610`). `AmineLaw` and `SourWaterLaw` have separate dissociation and Henry constants with `ln T` and `T` terms (`S/solute/AmineLaw.java:64-72`, `SourWaterLaw.java:54-73`).
- Charge and molar mass come from the ion's tag record (`TagKind.Ion`: none, cation, anion, "one charge per mole", `TagKind.java:18-19`, `48`); no charge above 1 can be stated.
- The catalog allows one record per volatile and one water record (`S/material/MaterialCatalog.java:1509-1521`). So a second dissociation has no form today. Also no form for a reaction of two solutes (carbamate), an interaction parameter, an ion size, or a non-volatile base.
- Carbon dioxide has no ionisation record on purpose: "a CO2 record would enrol CO2 as a volatile acid wherever it meets water" (`S/solute/Speciation.java:146-148`). Its K1 and K2 are constants in code (PHREEQC, `:150-165`), used for hard water's pH alone.
- Amine and sour water constants are Java constants, not records (`AmineLaw.java:106-143`, `SourWaterLaw.java:61-73`); revisions in code: `weiland-1993-r1`, `weiland-1993-shared-r1`, `edwards-1978-r1`.
- No identity reads a solute or reaction record: editing one restates no world and moves no column result (`CG/solutes-reactions.md:396`).
- **A plan per compound list exists**: `SpeciationPlan` (`S/solute/SpeciationPlan.java:17`): entries (law, volatile's index, ion tag's index, molar mass), water's law, caustic's tag and molar mass, water's index. Null where no listed volatile has a record (`:53-67`): such an island costs one null test (`:12-13`).
  - Built once in the constructor of a fluid model with its `TagModel` (`S/fluid/thermo/FluidThermodynamics.java:534-535`), beside `BoundGasPlan`, `SolidPlan`, `AccountPlan`, `SaltPlan`, `CrackingPlan` (`:535-548`).
  - Cached with the model: `FluidThermodynamics.on(compounds, water)` keeps one view per ordered compound list (water in the list where wet) in `whole.views` (`:243-257`). That list is the key. An island keeps its model until its list is formed again (`:226-232`).
- The list is made complete by `IslandSets`: ions bring their volatile (`R/IslandSets.java:297-305`), salts (`:280-290`), accounts (`:263-274`), cracking products (`:250-257`), and an amine with a gas and water brings the bound compound and the reverse (`:312`; `BoundGasPlan.java:83-92`).
- The plan is a list of indices; it chooses no algebra and holds no reduced species set. `Speciation.solve` takes a `List<Species>` built anew at each call (`S/fluid/network/SoluteExchange.java:750-760`).

## 3. The law

- `Speciation.solve` (`S/solute/Speciation.java:61-94`): one unknown, pH; one charge balance over **all** entries, `h − Kw/h + (caustic + Σ base ions − Σ acid ions)/W = 0` (`:199-205`). So ammonia, hydrogen sulfide and hydrogen chloride meet in one pH.
- Per entry `ions = N r/(1 + r)`, `r = K F W/(γ² h)` (acid) or `K h W F` (base), `N` compound plus ion, `F` the compound's fugacity per molecular mole in the whole vessel, in atm (`:207-215`). `F` counts as constant while the split moves.
- `Speciation.gamma(b, I) = 10^(−0.511 √I/(1+√I) + (0.06 + 0.6 b) I/(1 + 1.5 I)² + b I)`, Bromley, A at 25 °C for every temperature (`:50-55`, `:24`). Applied to an acid with a `bromley` value; 1 for every base and for Kw (`:81`).
- Method: bisection on pH from −2 to 15, 80 halvings, times 3 fixed passes of γ (`:25-26`, `:78-92`). No tolerance, no convergence test, no failure result. No free water: ions 0 and pH NaN (`:68`). Bad input throws.
- *Reasoned* from the code: 3 × 81 balance evaluations a solve, each with one `pow`.
- `SoluteExchange` solves a second time on the restated vessel where a molecular share moved by more than 1 % (`SoluteExchange.java:50-51`, `:329-340`).
- When it solves: a strong record's total present, or a debt beside its compound, or caustic with any entry, or an acid **and** a base (`:322-323`). Hydrogen sulfide alone is not solved.
- Left out: carbon dioxide and its ions, carbamate, amines, any second dissociation, hardness and dissolved salts in the ionic strength, water's activity.
- The other two laws have carbonate, bicarbonate, carbamate and Newton in `ln h` inside a bracket, passes until no molality moves by 1e-13, at most 200, `converged` and `outsideRange` flags, allocation-free into a caller's `State` (`AmineLaw.java:21-34`, `:191-242`; `SourWaterLaw.java:17-32`, `:118-164`). None of the three holds S2− (`AP:25-26`).
- Activity forms differ: `AmineLaw` extended Debye-Hückel with A and B from water's density and dielectric constant plus β_ij (`AmineLaw.java:197-199`, `:323-341`) and a cap per amine (`:82-88`); `SourWaterLaw` calls `Speciation.gamma(0, I)` to the power z² (`SourWaterLaw.java:134-138`).
- Each of the two eliminates its balances into **one quadratic**, possible with a single carbamate-forming base (`AmineLaw.java:271-275`, `SourWaterLaw.java:192-196`). *Reasoned*: two carbamate formers in one liquid do not reduce to it.
- **Differences on the same water**, pinned or recorded: network over `SourWaterLaw` 1.07 (40 °C) to 1.13 (110 °C) in both fugacities (`CG/solutes-reactions.md:207-210`).
- **Two pH laws stand beside the solve**: `Speciation.acidSidePh` nets the strong acid, the first base and caustic, with hardness as closed bicarbonate (`Speciation.java:105-112`, `:179-192`). Displays and walls read this one, not the solved pH (`S/solute/StockContents.java:239-250`, `S/integrity/CorrosionStandard.java:240-245`, `S/pollution/SoilWater.java:101`). Sour water without strong acid reads 7.0 there (`CG/solutes-reactions.md:210-211`).

## 4. Where and when it runs

- In the network: `SoluteExchange.exchange`, called at one place, `PassiveIntervalSolver.solveKept` (`S/fluid/network/PassiveIntervalSolver.java:183`): once at each interval's start, after the port plans and heat coupling, before the inlet decision, the rest test, the crystals' refresh and the steps (`:169-206`). Never inside the step's Newton.
- Per **vessel** only: `RESERVOIR` nodes not fixed and not empty (`SoluteExchange.java:78`). Junctions, pipes, heat sides and fixed nodes exchange nothing. What arrives within an interval is split at the next start (`:21`).
- One solve per vessel over all phases together (F over gas, oil, aqueous slots), on the aqueous slot's water (`:265-271`, `:762-786`).
- An interval is an island's slice: cadence 5 play seconds by default, 1 to 20 configurable, lengthened up to 20 under load (`src/main/java/com/wormzjl/icheme/IChemE.java:107-108`), cut at fences (`R/IslandClock.java:72`).
- Order of the parts in one vessel: accounts, salt dissolving (wet), **speciation**, **bound gas**, dry salt, solids, cracking (`SoluteExchange.java:80-95`). Each part books its own transfer.
- So ammonia with hydrogen sulfide and an amine with hydrogen sulfide in one vessel are two solves in sequence with two pH values. The amine's balance sees the water's `acid_chloride` as its only strong ion, no ammonium and no caustic (`:402-409`, `:423-425`; simplification S30, `AP:657`). Of two amines only the one with more moles takes part (`BoundGasPlan.java:56-69`).
- A certified (resting) island replays its interval's `SOLUTE` transfers as rates (`R/IslandCertificate.java:167-173`) and ends its certificate where `SoluteExchange.pending` finds a vessel off its split by amounts alone, no law solve (`SoluteExchange.java:125-178`, `:435-457`; `IslandCertificate.java:397-440`). That test runs on the server thread.
- Other callers of the laws:

| Site | Law | Where |
|---|---|---|
| A running column's receiver, each cycle | `Speciation.solve` | `S/plant/column/TopSplit.java:122` from `R/ColumnOperation.java:1976` |
| A stripper's bottoms | `Speciation.solve`, not the trays' law | `S/plant/column/SourWaterService.java:140-143`, reason `:22-24` |
| Simulator drum, kettle, column top | `SoluteExchange.speciate`, `TopSplit.splitWith` | `S/flowsheet/SheetTags.java:131-151`, `:285` |
| An amine column's stages | `BoundGas.splitWithTraces` → `AmineLaw` | `S/column/v3/thermo/V3AmineProperties.java:161` |
| A stripper's stages | `SourWaterLaw` | `S/column/v3/thermo/V3SourWaterProperties.java:106` |
| Vessel bound gas | `BoundGasBalance` → `BoundGas.split` → `AmineLaw` | `SoluteExchange.java:425`, `S/solute/BoundGasBalance.java:109` |
| Plant side of an amine column | `AmineLaw`, `BoundGas.split` | `S/plant/column/SolventService.java:180`, `:279` |

- Units cut off the islands (desalter, boiler drum, tower basin, reactor, purifier) hold water and tags and call no speciation: no match for the laws in their `R/*Operation.java`.
- Counters: `speciations` (solves), `speciationExchanges`, `boundGasSolves`, `boundGasExchanges`, `boundGasSkips` (`S/fluid/diagnostics/SolverDiagnostics.java:155-170`); tag pass `tagPasses`, `tagFactorizations`, `tagSolves` (`:140-142`).
- Documented budget: per vessel at most 3 fugacity evaluations, one root in pH, one TP flash where an amount moved; an island without a record's species pays nothing (`SP:565`). The amine's cap: 400 law solves per answer (`BoundGasBalance.java:12-13`).

## 5. The flash

- The flash sees the compounds' molecular moles alone. After the solve the compound is set to `N − ions`, the ions to the tag on the water (`SoluteExchange.java:814-822`, `:343-359`).
- A molecule's solubility in water is the **cubic's**: the pair constant with water is derived from the gas's Henry record where it has one (`S/material/DerivedPairs.java:34`; `henry_in_water` in the CO2, H2S and HCl records among others, not in ammonia's). The network never reads the Henry constants of `AmineLaw` or `SourWaterLaw` for a molecular phase; the column does (`V3SourWaterProperties.java:23-26`).
- For an amine the balance is `f_law(liquid's total) = F n`: the law's fugacity against the cubic's molecular gas (`BoundGasBalance.java:3-9`).
- Iteration: speciation: solve, TP flash, at most one more solve and flash. Bound gas: closed on the end temperature by a secant of at most 30 passes (`SoluteExchange.java:484-496`, `:525-541`). Afterwards a rigid vessel is closed at its wall and energy (`:824-844`).
- Enthalpy: ions carry none. The vessel's internal energy changes by the difference of two flashes at the same T and P with and without the compound (`:34-36`, `:280-282`), so what leaves with the ions is the molecule's own energy; there is **no heat of ionisation** (records' `enthalpy` is `none`; S24, `AP:665`: about 4 % of a stripper's duty).
- Bound gas: the heat of absorption is in the compound's enthalpy; the vessel keeps its internal energy, 0 J booked, its temperature moves (`:477-496`).
- Mass: a compound that became ions leaves the fluid's mass (`SheetTags.java:123-128`; S5, `AP:635`: 2 % of the water at 2 wt% ammonium bisulfide). Level, density, pumps and flows do not see it (*reasoned* from D1).
- Ions do not lower water's vapour pressure or activity in the network or on the stripper's trays (`V3SourWaterProperties.java:23-26`).
- Failure: a flash without an answer in the speciation part holds the island at that node (`SoluteExchange.java:97-98`); in the bound-gas part the vessel keeps its gas until the next start, counted (`:498-507`).
- Without free water: every ion goes back to its compound at the next start (`Speciation.java:68` with `:324-326`, `:357-358`). In the interval in which ions arrive they stay ions on the water carrier and leave with the water dissolved in the oil. That is the open item (amine batch `README.md:416-417`; measured in `SOUR_WATER_IONISATION_REVIEW.md`, last paragraph).
- "Free water" is the aqueous slot: of two liquids the wetter, of one liquid only where water is at least half by moles (`FluidThermodynamics.java:1548-1566`). MEA above about 77 wt% therefore exchanges nothing (S26, `AP:653`).

## 6. Books

- Network: one `BoundaryTransfer` of kind `SOLUTE` per vessel and part, the fluid's change of moles and internal energy (`S/fluid/network/ConservativeTransport.java:77-85`, the enum: EXCHANGE, FLUSH, VENT, SPILL, HEAT, ATMOSPHERE, SHAFT, DEPOSIT, SOLUTE, REACTION, MINT).
- The tag pass reads those transfers and books `−dn M` kg on the ion tag, as `SOLUTE` with direction +1 or −1, so moles and kg over molar mass sum to 0 (`TagTransport.java:39-45`, `:869-895`). It tells the parts apart by what they move: solids, a bound compound, a cut, an account's compound, else speciation (`:561-574`). Bound gas moves no tag (`:565-566`).
- What closes is the element (N, S, Cl), not the mass: hydrogen of an ionised molecule is in no tag (*reasoned* from the molar masses in section 1).
- Units on accounts: `WorldTopologyLedger.converted(made, joule, consumed)`: moles made (signed), energy and tag kg consumed, on the constructed and destroyed totals (`R/WorldTopologyLedger.java:642-660`). Callers: the column (`R/ColumnOperation.java:1890, 1897, 1940, 1963, 1989`) and the reactor (`R/ReactorOperation.java:804`).
- A column, by service (`ColumnOperation.java:1884-2001`):
  - crude: every ion returns to its gas; `TopSplit` gives strong acids and bases to the overhead, splits them on the sour water, and keeps the column's split for a weak acid (`TopSplit.java:9-27`); `TagSplit` does the rest: bound by carrier, dissolved to the bottoms (`S/plant/column/TagSplit.java:10-35`);
  - amine: bound compounds are taken apart and bound again (`ColumnOperation.java:1886-1890`); strong acid and dissolved tags go down with the solvent (`AqueousService.java:126-158`), weak ions through `TopSplit` (`:160-164`);
  - sour water: ions become gas in the inlet at the molecule's enthalpy (`ColumnOperation.java:1891-1898`), a share of the bottoms becomes ions again (`:1951-1963`).
- A cut unit passes tags in its accounts with moles, energy and solids (`R/UnitCut.java:55-57`, `:389-394`); it converts none.

## 7. Every other reaction model

"Data" = its reactions are records; "chosen" = what is computed follows from the compounds or tags present.

| Model | Class | Records or code | Chosen from the mixture |
|---|---|---|---|
| Chloride hydrolysis, caustic, hardness, resins, asphaltenes, core coking | `Reaction.FirstOrder`, `Transfer`; `R/Reactions.java`, `S/reaction/TagPlan.java`, `SiteReaction.java` | Data (tags only) | Yes: a record is read where the island holds its first used tag and the window fits (`Reactions.java:29-31`) |
| Surface coking of a wall | `Reaction.ThresholdDeposit`, `S/fluid/network/SurfaceCoking.java` | Data | By tag |
| Ammonium chloride solid | `Reaction.Equilibrium`, `S/solute/SaltPlan.java`, `S/reaction/SaltEquilibrium.java` | Data | Yes, a plan per model |
| Thermal cracking of cuts | `Reaction.Cracking`, `S/reaction/Cracking.java`, `S/solute/CrackingPlan.java` | One record, algebra written for it | Yes, mapped on the list |
| Light compounds in a hot coil | `Reaction.Kinetic` set `cracking`, `S/solute/LightCrackingPlan.java`, `S/reaction/CrackingPlug.java` | Data (9 records), general stoichiometry | Yes |
| Combustion, gasification, reforming, shift; decoking | `Reaction.Kinetic`, `S/combustion/Mechanism.java`, `Plug.java`, `Decoke.java` | Data, general stoichiometry, reversible on thermochemistry | The species are those the records name; the decoking of a heat side is its use |
| Trickle bed: sulfur, nitrogen, metals, acids, saturation, hydrocracking | `Reaction.Catalytic`, `S/reactor/BedKinetics.java`, `BedCycle.java`, `StangelandKernel.java` | Records with a closed set of forms; products limited to H2S, NH3, water (`BedCycle.java:103`) | By class of tag |
| Oxygen in a reactor | `S/reactor/Oxidation.java` | Code; constants in the class | Yes, by formula |
| Sulfiding, stripping, burning, coke and wear of a catalyst | `S/catalyst/Regeneration.java`, `Wear.java`, `CokeLaw.java`, `Activity.java` | Code, catalyst records for data | No |
| Amine thermal loss | `Reaction.Degradation`, `S/plant/column/BottomSite.java` | Data (one per amine), column bottoms only | By the amine |
| Fired heaters, boilers, engines, gas turbines, flares | `R/FiredHeaters.java`, `PrimeMovers.java`, `Flares.java`, `S/fluid/network/Burners.java` | No kinetics: heating value from each compound's record | Yes, summed over compounds |
| Desalter | `S/solute/Desalting.java`, `S/fluid/network/SaltEntry.java` | Transfer law, code | By tag |
| Gas purifier | `S/purifier/GasPurifier.java` | Fixed shares, code, a placeholder | No |
| Fluid conversion (Forge) | `S/fluid/conversion/ConversionRule.java`, `ConversionLaws.java` | Rule files; a mapping, no reaction | No |
| Corrosion | `S/integrity/CorrosionLaw.java`, `CorrosionStandard.java`, `Mechanism.java` | Code, mechanism by mechanism, on a digest | Indices by formula (`CorrosionStandard.java:7-10`); amines by formula (`:29-33`) |
| Fouling, erosion, scale | `S/integrity/FoulingLaw.java`, `ErosionLaw.java`, `S/fluid/network/BoilerLaws.java` | Code | By tag and phase |
| Soil water pH | `S/pollution/SoilWater.java` | Code, on `acidSidePh` | Four named tags |
| Tray rate enhancement | `S/masstransfer/TrayRateLaw.java`, `S/column/v3/V3AbsorberEfficiencies.java:37` | Code, constants per amine, two gases | No |

- Which column chemistry runs is set by the service: `V3Chemistry.Kind` AMINE_SOLVENT or SOUR_WATER (`S/column/v3/V3Chemistry.java:23-24`, `:67-70`), `AqueousService.serving` (`S/plant/column/AqueousService.java:41-46`). 22 main files name `V3Chemistry`.

## 8. Saved formats

| Format (row of `documentation/reference/FORMATS.md`) | Constant | Holds |
|---|---|---|
| Fluid facts schema 37 (`:16-17`) | `FluidFacts#SCHEMA` (`R/FluidFacts.java:47`) | A vessel's moles by compound and tags by id; a generator's stated contents; column, still, desalter, boiler, tower, reactor and purifier accounts with tags; ledger totals' tag masses |
| Checkpoint state 59 (`:12`) | `FluidCheckpointCodec#VERSION` (`R/FluidCheckpointCodec.java:164`) | Node tags and tag bookings (tag ids listed by name since 57), `SOLUTE` boundaries by kind ordinal (`:441`), a certificate's plan entries, a column table's `Solvent` part: amine id, per product the bound shares of CO2 and H2S, anion, `Ions` (cation, ionised share per compound) |
| Equipment shape fields 22 (`:20`) | shape | A column's service |
| Simulator sheet file 2 (`:33`), run results 5 (`:35`) | `FlowsheetFile#FORMAT`, `SimulatorResults#FORMAT` | A crude's contents; stream tags are never saved; a stored column report with its chemistry |
| Wire `icheme-51` | `NetworkProtocol#VERSION` (`src/main/java/com/wormzjl/icheme/network/NetworkProtocol.java:104`) | Contents views, the column request with its chemistry |

- State 60 is reserved by the pressure swing batch (`FORMATS.md:14`).
- No speciation result is saved as such: a vessel's split is its moles and tags; the plans are rebuilt.
- A saved tag id the data lacks goes to the removed tags; a compound the package no longer has marks the world for restatement, mapped by id through aliases (`CG/runtime-saves.md:47`, `:81`; `FluidFacts.java:1355`).
- **What a change of an amine's bound gas from compounds to ion tags would touch**:
  - data: 6 components, 6 properties, `amine_water_pr78.json`, `packages/refinery.json` and its revision; new `solutes` records;
  - network: `BoundGas`, `BoundGasPlan`, `BoundGasBalance`; `SoluteExchange.boundGas`, `bind`, `pending`; `TagTransport.java:565-566`; `IslandSets.java:312`; `FluidThermodynamics.amineRanges` (`:430-450`);
  - heat and mass: the heat of absorption (in the bound compounds' enthalpy) and about a quarter of a 30 wt% MEA solution's mass (`AP:72-74`) have no place on a tag;
  - column: `V3AmineProperties` takes its enthalpy from the bound compounds (`:19-24`); `V3Chemistry.boundCarbonDioxide`/`boundHydrogenSulfide`; `SolventService`, `SolventFeed`, `Setpoints`, `SplitTable.Solvent` and `Entering`, `ColumnOperation.java:1886-1912`;
  - readers: `CorrosionStandard` (loading from the bound compounds, `:112-151`), `BottomSite` (loss of free amine), `SheetCompounds`, `ColumnBlockSolve`, `AbsorberBlockSolve`, `ColumnDoor(s)`, `V3ClientPresets`, `testworld/Treating*`;
  - saves: vessel and account moles in facts 37; state 59's solvent part; `u600.case`; the three bundled flowsheet examples that list the compounds.

## 9. Tests and references

- Law: `SpeciationTest` (plan's pH table within 0.01, HCl's pressure within 1 %, pK values, bits of the closed form), `AmineLawTest` (72 states of `tools/amine-absorption/dm-law.mjs`), `SourWaterLawTest` (20 states of `sour-water-law.mjs`), `BoundGasTest`.
- Vessel: `SoluteExchangeTest` (12; also the count of solves, 2 then 1, and no flash on a steady vessel), `SourWaterSpeciationTest` (share ionised 0.9306 ± 0.002, H2S 1.198 and NH3 0.942 of the law's pressures ± 0.01, pH 7.6), `BoundGasExchangeTest` (23), `AccountExchangeTest`, `SaltExchangeTest`, `TagTransportTest`, `TagLedgerTest` (chlorine and nitrogen exact; certificates).
- Column and sheet: `TopSplitTest`, `TagSplitTest`, `ColumnTagsTest`, `SheetSpeciationTest`, `SourWaterServiceTest`, `ColumnSolveSourWaterTest`, `SourWaterColumnRunTest`, `AmineColumnRunTest`, `V3AminePropertiesTest`, `V3SourWaterPropertiesTest`, `CorrosionStandardTest`, `StockContentsTest`.
- Sweeps left out of the lane, by name (`tools/merge-lane/left-out.txt:380-383`): 216 regenerators, 1,296 absorbers, 1,458 strippers, 648 foaming absorbers.
- **References that move with the network's law**: `src/main/resources/data/icheme/test_world/u300.case`, `u400.case`, `u500.case`, `u600.case`. Adding the one H2S record moved U-300 to U-500's products, purifier gas, exchanger sizes and one furnace set point (733 → 678 K); full list in `SOUR_WATER_IONISATION_REVIEW.md`, "Moved references".
- Facts images `src/test/resources/compat/fluid/schema-37*` hold tags.
- Hold campaign: the coking set's crude generators state the medium crude preset's contents, chloride among them (`tools/unified-thermo-port-forms/hold-fuzz-bundled/src/HoldFuzzTest.java:71-78`), so a vessel there can hold hydrogen chloride's ions once chloride hydrolyses (*reasoned*). The cold set's generators carry CO2 (`hold-fuzz-cold/src/HoldFuzzTest.java:61`). chain-100: not established (last section).

## 10. Constraints already ruled or recorded

- Tags without moles: owner, 2026-11-16: "solute 'tags' the pseudocomponent and water, and they retain their physical properties" (solute batch `README.md:12`); D1, D2 (`SP:69-70`).
- **D12** (`SP:76`): one speciation law, mass action between a compound the cubic sees and ions it does not, one charge balance, at an interval's start and in units on accounts, **never inside the step's Newton or the kernel**; "Later acids and bases (H2S, CO2, amines) add records, not rules."
- D3 to D5: three phase classes; tags move after the interval; a transformation is a record (`SP:71-73`). D6: tag reactions book no heat (`SP:74`). D15: every chemical change is a record of the reaction module; an ion tag is its compound's account (`SP:80`).
- **An ion may name a compound**: "For an amine the bound gas is 7 to 10 % of the solution's mass, too much for a tag without mass: a record's `ion` may then name a compound. That is the amine batch's decision" (`SP:329`). It was not built as a record: `ion` must be a tag (`MaterialCatalog.java:1499-1501`).
- Owner, 2026-12-25: bound gas as non-volatile compounds, not tags (amine batch `README.md:17-18`; D2 `AP:72`); sour water on tags (D8 `AP:167`).
- D7: pipes and exchangers never exchange (`AP:160-165`; S3 `AP:633`).
- Owner, 2026-12-26: one model for all; reactions and species as records, one solver, a plan compiled per system; the whole network (`AP:519-533`). The plan's own text: the network's ionisation records and plan per island are the starting point.
- Salt: "This is basically a reaction, needs to be handled by the reaction module" (solute `README.md:27`). A salt cannot exist with free water (`SP:356-360`). Hydrolysable chloride is never coupled to carry-over (`CG/solutes-reactions.md:358-359`).
- One equation of state: the aqueous solvents batch (2026-11-11) puts water, amines and gases on the one cubic with derived pairs; ions stay outside it (D12; "Level 1: speciation", `AP:28-29`).
- Performance: an island without a record's species pays a null test (`SP:565`, `SpeciationPlan.java:12-13`); memory per tagged stock was judged at 13 tags by 13 carriers (`SP:569`), there are 40 now. Results are bitwise equal on every JDK through `DeterministicMath` (`CG/README.md:23`).
- Rules that bind a redesign: no range holds an island, properties extrapolate with a notice; conservation exact; saved fields append-only (`AGENTS.md`, "Physics and defects", "Saves and data formats").
- Known misfits a shared law inherits: CO2 over MEA 1.3 to 1.7 times high above a loading of 0.25 (`AP:41`), CO2 over sour water 2.0 to 2.3 times high and "not claimed" (`AP:175-176`), 56 wt% MDEA and above needs the interaction cap (`AP:57-62`).
- `HANDOFF.md` section 11 states formats at the merge (state 54, facts 37) that are out of date; facts are still 37, state is 59.

## 11. What I could not establish by reading

- Whether a campaign world ever has free water beside carbon dioxide or an acid, and whether chain-100's fluid holds any species of a record: I searched the harness files for names, not each composition.
- Which rule gives ammonia's pair with water in the network: it has no `henry_in_water` and no pair in the interaction files, but has group counts; I did not follow `DerivedPairs` to its branch (activity fit, or missing = 0).
- How many vessels solve the law in a running plant, or its share of a slice: the counters exist, no recorded figure was found.
- Whether two exchange parts in one vessel (ammonia's, then an amine's, on one hydrogen sulfide) settle or alternate from start to start: no test I read holds both; the order alone is read.
- Whether the bundled flowsheet examples hold any amine or only list the nine compounds as part of the package's list (they name each once).
- How the mass that leaves the fluid as ions shows in a plant's overall mass check: the ledgers are per component and per tag; I found no total mass audit across both.
