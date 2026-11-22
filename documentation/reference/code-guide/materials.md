# Material catalog: records, packages, identities and reload

Up: [code guide](README.md)

## Read this when

- You add a compound, a crude assay, a method, a package or a preset, or a datapack override fails to load.
- You change a property record (PR78 constants, ideal-gas Cp, viscosity, the liquid-mixture term, the water model), a
  reference spine, a crystal record, a group-interaction matrix or an E-PPR78 `rule`, a `volume_translation`, or the
  water's `ice`.
- You edit a record and need to know which revision to bump, and which identities move with it: column results,
  neural seeds, fluid worlds.
- A pair of the network package has an unexpected value (`DerivedPairs`), or a neural model does not bind
  (`TrainedPhysics`).

The PR78 arithmetic and the water formulas are in [thermo-kernel.md](thermo-kernel.md); phase answers in
[equilibrium-engine.md](equilibrium-engine.md); the network's use of the property models in
[fluid-thermo-port.md](fluid-thermo-port.md).

## What it does

A *material record* is authored JSON under `data/<ns>/materials/<kind>/`: identity and label (`components`), one
property dataset per species (`properties`, with optional `freezing`, `thermochemistry`, `flammability`, `combustion`
and `critical_volume` sub-records), pair libraries (`interactions`, with an optional E-PPR78 `rule`), group-interaction tables
(`group_interactions`), reference spines (`spine`), pure crystals (`crystals`), a water model with its ice (`water`), a
*method* (`methods`: the model, the ideal-gas source, the pair libraries in priority order, the missing-pair policy, the
water model, the column's pressure range, the liquid-mixture term), and a *package*: a method plus an ordered compound
list, each compound on its default dataset unless the package names another, and the crystals it admits. Assays are
compositions by compound; presets give operating starting points; `transport`, `solids`, `fuels` and `networks` complete
the 15 kinds. `MaterialReloadListener` reads the winning resource set, `MaterialCatalog.parse` validates it as one
transaction into an immutable SI catalog whose identities are composed from each record's declared revision (nothing is
hashed), and `MaterialRuntime` publishes it atomically and pins it per calculation. A package may be viewed on a subset
of its compounds (`restrict`), and the fluid network takes its package with water as a compound of the cubic
(`withWater`), every pair derived from the compounds' own data (`DerivedPairs`). Past its data range every material
model continues, value and slope continuous.

## Class map

**`science/material/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/material/)). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`MaterialCatalog`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialCatalog.java) | Parser, validator and immutable store of the 15 kinds. Records `Property` (`criticalMolarVolume`), `CriticalVolume` (`CUBIC_RATIO`), `Pr78` (with `MathiasCopeman`), `Validity`, `Freezing` (`CRYSTAL_ANCHOR_TOLERANCE`), `Thermochemistry` (`ELEMENTS`), `Flammability`, `Combustion`, `Water` (with `Ice`), `Corrosion`, `Assay`, `Package`, `NrtlPair`, `GroupCounts`, `Homomorph`, `FluidAppearance`, nested `FluidData`; private `Method`, `Entry`, `Records`, `Definition`, `build`. Views and lenses: `restrict`, `withWater` (`CUBIC_WATER`), `inferenceView`, `lens`. Identities: `fluidRevision`, `spineRevision`, `propertyRevision` (`MAX_IDENTITY`). Data reads: `requireSpine`, `volumeTranslation`, `viscosity`, `liquidMixture`, `fluidValidity`, `groupCounts`, `henryInWater`, `homomorph`, `modifiedUnifacTables`, `heatingValues`, `formulas`, `conservedComponents`; `bundled()` | 1637 |
| [`DerivedPairs`](../../../src/main/java/com/wormzjl/icheme/science/material/DerivedPairs.java) | The PR78 kernel of a compound list with every pair derived from the compounds' data: one source per unordered pair, the first that applies (`LIBRARY`, `HYDROGEN`, `HENRY`, `ACTIVITY`, then the others of its class comment), the Huron-Vidal excess and the Mathias-Copeman coefficients; `derive`, `Result` (with `identity`); the activity fits on a parallel first pass | 822 |
| [`ModifiedUnifac`](../../../src/main/java/com/wormzjl/icheme/science/material/ModifiedUnifac.java) | The modified UNIFAC (Dortmund) table and the activity coefficients it gives from `group_counts`; its water-hydrocarbon block | 337 |
| [`HenryConstant`](../../../src/main/java/com/wormzjl/icheme/science/material/HenryConstant.java) | A gas's `henry_in_water` sub-record, the IAPWS G7-04 form on the water's Wagner-Pruss line | 55 |
| [`WaterRecords`](../../../src/main/java/com/wormzjl/icheme/science/material/WaterRecords.java) | `constants(MaterialCatalog.Water)`: the water record as the water module's `WaterConstants` (no cache) | 24 |
| [`ReferenceSpine`](../../../src/main/java/com/wormzjl/icheme/science/material/ReferenceSpine.java) | Kind `spine`, an `IdealGasFunction`: 1 to 16 contiguous segments (`helmholtz_ideal_terms`, `nasa9`, `nasa7`) covering 298.15 K, h(298.15 K) the formation enthalpy and s(298.15 K, 1e5 Pa) the standard entropy chained across joins; the E-PPR78 `groups` and the `coverage`; `GAS_CONSTANT`, `CEA_GAS_CONSTANT`, `DEFAULT_MAXIMUM_CP_STEP_FRACTION` | 532 |
| [`CoefficientIdealGas`](../../../src/main/java/com/wormzjl/icheme/science/material/CoefficientIdealGas.java) | A `shifted_polynomial_5` fit as an `IdealGasFunction` on the network's sensible datum; Cp held past the fit's range | 106 |
| [`CrystalReference`](../../../src/main/java/com/wormzjl/icheme/science/material/CrystalReference.java) | Kind `crystals`: model `Kind.SEGMENTS` or `Kind.JAEGER_SPAN_2012`, anchored at the triple point to the fluid family's liquid; `usable()`, `missing()`; Cp, dv/dT, dv/dP held past its ranges | 540 |
| [`JaegerSpanGibbsFunction`](../../../src/main/java/com/wormzjl/icheme/science/material/JaegerSpanGibbsFunction.java) | The CO2-I Gibbs function (Jäger and Span 2012); g0, g1 from the anchor (`integrationConstants`) | 259 |
| [`GroupInteractionMatrix`](../../../src/main/java/com/wormzjl/icheme/science/material/GroupInteractionMatrix.java) | Kind `group_interactions`: symmetric A_kl, B_kl in MPa (`UNITS`), at most 64 groups | 119 |
| [`GroupContributionInteractions`](../../../src/main/java/com/wormzjl/icheme/science/material/GroupContributionInteractions.java) | The E-PPR78 pairs of one package, resolved at load (`resolve`, `RULE_EPPR78`, `REFERENCE_TEMPERATURE`); a pair with an explicit constant is kept out | 233 |
| [`Eppr78Groups`](../../../src/main/java/com/wormzjl/icheme/science/material/Eppr78Groups.java) | The 40 groups of scheme `SCHEME` and their sources | 116 |
| [`VolumeTranslation`](../../../src/main/java/com/wormzjl/icheme/science/material/VolumeTranslation.java) | A property's `volume_translation` (`TYPE`): the saturated-liquid anchor at a reduced temperature; `shift` = v_ref − v_PR,L on a one-component kernel | 72 |
| [`CoefficientTranslations`](../../../src/main/java/com/wormzjl/icheme/science/material/CoefficientTranslations.java) | The volume translations of a package without a spine (`of`) and `pureLiquidVolume` on the kernel's `Root.LIQUID` root (`pureKernel`) | 72 |
| [`SpinePackageData`](../../../src/main/java/com/wormzjl/icheme/science/material/SpinePackageData.java) | A spine package's components, pairs, translations, ideal gas and formation datum as numbers (`formationEnthalpies`, `formationRevision`); read by the network's `HydrocarbonModel` and the engine's `PackageBinding` | 149 |
| [`MaterialCoverage`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialCoverage.java) | A grade (`qualified`, `estimated_declared_error`, `research_only`, `unavailable`) and its evidence; required on spine and crystal records | 41 |
| [`CrystalPhasesUnavailable`](../../../src/main/java/com/wormzjl/icheme/science/material/CrystalPhasesUnavailable.java), [`IdealGasFitUnavailable`](../../../src/main/java/com/wormzjl/icheme/science/material/IdealGasFitUnavailable.java) | Typed refusals: a projected neural inference view given a package with crystals; a consumer of the fits given a spine package | 39, 29 |
| [`TrainedPhysics`](../../../src/main/java/com/wormzjl/icheme/science/material/TrainedPhysics.java) | The phase physics a neural model was trained on, as values (`read`); `compare`, `matches` on the request's active compounds (`RELATIVE_TOLERANCE`, `GRID_INTERVALS`, `PAIR_TOLERANCE`); nested `Water` | 269 |
| [`JsonFields`](../../../src/main/java/com/wormzjl/icheme/science/material/JsonFields.java) | The one reader of typed JSON fields (`MAX_TEXT`); `revision`, `token`; every message starts with the field label | 93 |
| [`MaterialAxis`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialAxis.java) | Ordered identity axis, `MAX_CONSERVED_COMPONENTS`; `project` refuses to drop nonzero material | 40 |
| [`MaterialRuntime`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialRuntime.java) | Volatile published catalog and a ThreadLocal pinned (catalog, package) context: `publish`, `active`, `current`, `with`, `pinned`, `water`, `reset` | 31 |
| [`MaterialPresets`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialPresets.java) | Column and fluid presets, the `networks` record, assay to mole fractions (`moleFractions`); a column preset as plain numbers (`Specifications`, `Draw`, `Steam`, `Pumparound`); `MAX_PRESETS` | 116 |
| [`MaterialName`](../../../src/main/java/com/wormzjl/icheme/science/material/MaterialName.java) | Label descriptor: id, translation key, fallback, kind, NBP cut bounds | 44 |
| [`ViscosityCorrelation`](../../../src/main/java/com/wormzjl/icheme/science/material/ViscosityCorrelation.java) | Pure-phase mu(T) (`ANDRADE`, `SUTHERLAND`, `POWER_SUM`, `LOG_TABLE`), continued past its range, capped at `MAXIMUM_VISCOSITY` | 127 |
| [`LiquidMixtureCorrection`](../../../src/main/java/com/wormzjl/icheme/science/material/LiquidMixtureCorrection.java) | A method's `cut_pair_v1` term (`Rule`): delta = G((Σ_C x)² − Σ_C x²) added to Σ x ln mu | 74 |
| [`LiquidParticles`](../../../src/main/java/com/wormzjl/icheme/science/material/LiquidParticles.java) | A method's `liquid_particles` block (`mooney_excess_v1`): the particle factor's tags and constants, its default band and revision, which the method's identity names; `MaterialCatalog.liquidParticles` | 51 |
| [`SolidMaterialCatalog`](../../../src/main/java/com/wormzjl/icheme/science/material/SolidMaterialCatalog.java) | `solids` records, apart from the fluid axis: `SolidMaterial` (U = cp(T − 298.15 K)) and `Crystal` (a crystal formed from the fluid, u = c(T − 298.15) + u0) | 67 |
| [`SolidFuelCatalog`](../../../src/main/java/com/wormzjl/icheme/science/material/SolidFuelCatalog.java) | Kind `fuels`: an item's or tag's fuel, its heat in a firebox = mass × lower heating value, mass = bulk density over the 9 items of a cubic metre; `energy` for an item without a record | 104 |

**`material/`** (the Minecraft adapter)

| Class | Role | Lines |
|---|---|---|
| [`MaterialReloadListener`](../../../src/main/java/com/wormzjl/icheme/material/MaterialReloadListener.java) | prepare = read every `materials/**.json` + `parse` + the column's preset check (`V3ColumnPresets.validate`); apply = `MaterialRuntime.publish`; registered in `IChemE` | |
| [`ConversionReloadListener`](../../../src/main/java/com/wormzjl/icheme/material/ConversionReloadListener.java) | Reads `data/<ns>/icheme/fluid_conversion/**/*.json` after the materials, on the catalog they published; a rule whose fluid's mod is absent is skipped, a refused rule logged alone. The rules: [fluid-laws.md](fluid-laws.md) | |

## Main flow

1. **Datapack JSON.** Minecraft's resource manager picks the highest-priority file at each path; a replacement is a
   whole record. Bundled files are in [`src/main/resources/data/icheme/materials/`](../../../src/main/resources/data/icheme/materials/);
   [`materials-index.json`](../../../src/main/resources/materials-index.json) lists all 130 and serves `bundled()` only.
2. **`MaterialReloadListener.prepare`** keys every file as `data/<ns>/<path>`, calls `MaterialCatalog.parse`, then
   `V3ColumnPresets.validate` (each column preset's input and the column's problem check inside
   `MaterialRuntime.with`, a refusal named `<file>: <reason>`). A throw aborts the reload before `apply`. The parser
   imports no solver type.
3. **`MaterialCatalog.parse`** groups records by kind, refuses duplicate ids per kind and an unknown kind (`bases` with a
   hint), then validates in order: components (default datasets, catalog-wide aliases), spines, crystals,
   group-interaction tables, properties with their sub-records, water, interactions, methods, transport, assays,
   packages (compound lists after `extends`, then `build`: datasets, pairs, spines, crystals, assays, envelope,
   identities), presets, solids, fuels and the network record. It returns only a fully valid catalog.
4. **`apply`** calls `MaterialRuntime.publish` (a volatile write). `IChemE.onServerStopped` calls `reset()`.
5. **Consumers.**
   - Column: `V3CatalogPropertyPackage` copies a `Package` into its components; it refuses a non-`pr78` package and a
     spine package (`IdealGasFitUnavailable`); a package with crystals builds, and the crystal equilibrium of its products decides
     ([column-v3.md](column-v3.md)). Its kernel is derived like the network's.
   - Network: `FluidThermodynamics.on` runs each island on the network package restricted to its compounds
     (`restrict`), with water in the cubic (`withWater`) and pairs from `DerivedPairs`; a spine package takes
     `SpinePackageData` ([fluid-thermo-port.md](fluid-thermo-port.md)).
   - Engine: `PackageBinding` is its one reader of the catalog ([equilibrium-engine.md](equilibrium-engine.md)).
   - Process simulator: a sheet runs on the network package restricted to its feeds' compounds (`SheetCompounds`) and
     shows `RevisionNotice` when the data differ from the identity its file holds ([process-simulator.md](process-simulator.md)).
   - Server: `ProcessSolveServices` pins the catalog per request; `FluidWorldAuthority.refreshProperties` compares the
     active catalog to the world's and holds islands on a change.

## Contracts

**Validation rules across records** (all in `parse` unless named):

- A package names `method`, `components` (an id, or `{id, properties, spine}`), optional `extends` (the parent's
  compounds first; cycles refused), `crystals` and `advisory_evidence`; a field of the method or a dataset is refused;
  1 to 99 distinct compounds. A compound without a dataset named by the package or as its default is refused.
- The column range is the intersection of the datasets' ranges at the method's pressures (a view keeps its parent's);
  the fluid envelope is the hull of their `fluid_domain`s and the water's triple point.
- The method's pair libraries are read in order: the first that names a pair gives it. Under `missing_interactions:
  error` every pair must be given; at most one library carries a `rule`, and only a method with `ideal_gas: spine`
  takes one; a `rule` needs model `pr78` and type `eppr78`.
- Under a spine method each compound takes its spine record, with a molar mass within 1e-4 relative of the dataset's;
  `ideal_gas_cp` is absent under a spine method and required under a `fit` method (one ideal-gas source per species).
- Every assay is held by some package (one that has all its non-zero compounds); an assay's `package` field is refused.
- A `freezing` sub-record agrees with every crystal of its compound within `Freezing.CRYSTAL_ANCHOR_TOLERANCE`; a water
  `ice` names a usable crystal of `Water` anchored at the water's triple point; with a `networks` record, the network
  package's water model must carry `ice` (refused last, naming the water file and the field).
- Package `crystals` name package components, without duplicates. Crystal and solid ids differ.
- `solids` and `fuels` records read through `JsonFields`; an error names the file and the field.

**Identities, not hashes** (AGENTS.md "Saves and data formats"). Each record declares its `revision`, a token
(`JsonFields.revision`). An edit of a record bumps that record's revision; every identity that names the record moves
with it. Neither a package record's nor a method record's own `revision` is in any identity: the identity lists the
method's physics fields, the datasets and the libraries, so a package edit alone, a compound added to a package, or a
library added for other compounds moves no identity of a view without them. Assays and the `freezing`,
`thermochemistry`, `flammability`, `combustion`, `hazard` and `corrosion` sub-records are in no identity. `hazard` (`MaterialCatalog.Hazard`: channel TOXIC or CORROSIVE, a reference in ppm, its source and its own revision) and `flammability` feed the pollution standard ([pollution.md](pollution.md)). `corrosion` (`MaterialCatalog.Corrosion`: a crude cut's sulfur, acid number and fouling number, its own revision) feeds the integrity laws' standard ([integrity.md](integrity.md)).

**Thermochemistry to flame temperatures** (CK-0 of the solute and reaction batch).
- What carries it: nine gases have an `ideal_gas_thermochemistry` sub-record: methane, oxygen, nitrogen, carbon
  monoxide, carbon dioxide, hydrogen, the water model, sulfur dioxide and hydrogen chloride. Graphite has
  `carbon_thermochemistry` on `solids/coke.json`.
- What the block holds: the NASA Glenn nine-coefficient ranges, to 6 000 K, from `tools/thermo-glenn/`, and the
  standard entropy at 298.15 K and 1 bar. It is in no identity and carries its own revision.
- What the reader refuses: a gap, an overlap, a non-finite number, a first range that starts above 300 K, and a stored
  entropy that the coefficients do not give. Each refusal names the field.
- Access: `MaterialCatalog.idealGasThermo(id)` (a component id, `Water`, or `icheme:coke`). It returns an
  `IdealGasThermo`, which has cp, H, S at 1 bar and G.
- What H is: the record's own formation enthalpy plus the source's H(T) − H(298.15). Graphite's formation enthalpy is 0.
- The reference point at 298.15 K (the source's H(298.15) and the stored entropy) is the first range's polynomial,
  also where that range starts at 300 K.
- A property request outside the data range holds cp at the value at the end of the range. The caller gives the
  notice, through `minimumKelvin`/`maximumKelvin`/`outside`.
- `ReactionEquilibrium.lnK` gives −Σν G/(RT).
- Nothing else reads these yet. The network's ideal gas is still `ideal_gas_cp` or the spine.

| Identity | Composed of, in order | Used for |
|---|---|---|
| `Package.scientificRevision()` | `method=model:<m>,ideal-gas:<fit\|spine>,missing-interactions:<policy>,pressure-pascal:<min>..<max>[,liquid-mixture:<rev>];properties=<dataset>@<rev>,…;interactions=<library>@<rev>,… (libraries that give a pair among its compounds)[;group-interactions=<table>@<rev>];water=<id>@<rev>` | the column's `datasetRevision`, the simulator's tokens and warm starts, the sheet file's data identity |
| `fluidRevision(pkg)` | the scientific revision, `;viscosity=<record>/<phase>@<rev>,…`, `;critical-volume=<record>@<rev>,…` (only where a member has one), `;ice=<crystal>@<rev>`, `;fluid-data=` + `FluidData.revision(held)` (each transport record with an entry for a held compound or the water, `type@revision`, sorted) | the fluid world basis, the network's model revision, the viscosity cache, the package part of `ThermoIdentity` |
| `spineRevision(pkg)` | `spine:`, each spine `<id>@<rev>` in component order, each crystal `<id>@<rev>`; "" without either | the engine's `ThermoIdentity`, `SpinePackageData.formationRevision` |

- A view's identities name only its compounds' records, datasets in axis order; reordering a view's compounds moves
  them. Every identity is at most `MAX_IDENTITY` characters; `parse` refuses a package whose fluid identity is longer.
  A viscosity-only edit moves `fluidRevision` and leaves the column's identity alone; so does a `critical_volume` edit
  (the column's `physicsContent` leaves the critical volume out). Absent, `criticalMolarVolume` is the cubic's
  `3.9513730355914 x 0.07780 R Tc / Pc`.
- `physicsContent(pkg, axis)` (package-private) is canonical JSON of the model, the axis's constants, the k sub-matrix,
  the NRTL pairs, the water's numbers and the resolved E-PPR78 terms. Tests compare by it; no production code does.
- **The neural check binds by value.** `TrainedPhysics.matches` on the request's view of its active compounds: scalars
  and functions of T within `RELATIVE_TOLERANCE` on `GRID_INTERVALS` + 1 points, pairs within `PAIR_TOLERANCE`; no id,
  revision or package id takes part. `inferenceView(pkg, active, trained)` is the lens of one inference: the request's
  records for its active compounds, pairs between two active compounds from the request and the others from the
  trained values; it keeps the request's column range, water and identity and is never published. It is empty when the
  values differ, when the view resolves a pair by an E-PPR78 rule, or when a compound has no PR78 record with a fit; a
  view with a crystal is refused.
- **One transaction.** `parse` sees the whole winning set and returns a complete catalog or throws an
  `IllegalArgumentException` prefixed with the resource path; nothing is published on failure, so the last valid
  catalog stays active. `MaterialRuntime.with(catalog, packageId, action)` pins a context and restores the enclosing
  one in `finally`; `active()` returns `bundled()` before the first publish.
- **Water in the cubic.** `withWater(packageId)` gives the network its package with Water on `CUBIC_WATER` after the
  package's compounds and the water's ice among its crystals; no package record names it, so the column, the presets and
  the package's own identity are unchanged. It returns the package itself where it names Water, where it is a lens, or
  where its method takes the ideal gas from spines (there is no water spine: such a network stays dry). `lens` is true
  for a package without a definition, which keeps its own matrix.
- **Derived pairs.** One source per pair, the first that applies: `LIBRARY` (a classical pair of the package's
  libraries), `HYDROGEN` (k_ij = 0), `HENRY` (water with a gas that carries `henry_in_water`: a classical k_ij at 298.15
  and 373.15 K that gives the Henry constant), `ACTIVITY` (two liquids with modified UNIFAC counts, one a solvent:
  NRTL-form alpha and two energies fitted to the group model at 298.15 and 373.15 K), then the later sources of the
  class comment. `Result.identity` enters the derived contract's revision. A pseudo-cut takes paraffinic group counts
  only in a scheme whose table the catalog holds. `derive` fits the activity pairs the cache lacks on a parallel first
  pass, one task per key, each with its own kernel and workspace, so the doubles do not depend on the thread; a fit that
  throws stays uncached and the pair loop throws it. The cost is paid when the whole-list model builds: world start,
  `/reload`, the client's first simulator open.

## Laws and constants

- Assay to mole fractions (`MaterialPresets.moleFractions`): mole as is; mass / M; standard liquid volume ×
  `volume_scale / amount_total` × rho / M; then normalised. `V3CatalogPropertyPackage.crudeFeed` has its own copy.
- Heating values: `Combustion` is the lower heating value (J/mol; products CO2, water vapour, SO2, N2) built offline by
  `tools/heating-values/`; `heatingValues(packageId)` in the network's conserved order (0: burns as an inert);
  `formulas` the atoms of `FORMULA_ELEMENTS` (C, H, N, O, S, then Cl). Chlorine leaves a flame as hydrogen chloride, each
  atom with one hydrogen (`Flare.burntHydrogen`, the tool's Hess sum), so hydrogen chloride burns as an inert.
- A stock's readings (WP9 P1 of batch 2026-11-16-solute-reaction-system): `science/solute/StockContents.of(Axis, Stock)`,
  pure. The oil is the hydrocarbon carriers (formula with carbon and no N, O, S or Cl), by their whole moles; sulfur,
  asphaltenes, resins and `cracked` in wt% of it, nickel, vanadium, hydrolysable chloride and coke fines in mg/kg, the acid
  number in mg KOH/g, salt in mg of sodium chloride per kg (the chlorine of `salt` and `hydrolysable_chloride` on the oil
  carriers over the oil's kg, times 58.443 / 35.453; no density enters), the free water's pH by `Speciation.acidSidePh` on the speciation
  plan's strong acid and base (compound plus ion tag) and caustic. A row is NaN without its tag, or with the oil (the free
  water, for the pH) below 1e-9 of the stock's moles; a stock without tags reads its default contents (`stated` false).
  Each tag's shown unit and its scale from kg per kg are in one place, `science/solute/TagUnits` (sulfur, nitrogen,
  asphaltenes, resins and the cracked share in wt%; salt in mg of sodium chloride per kg; the acid number in mg KOH/g as
  "mg/g"; every other tag in mg/kg): the readings, the Contents table and a carrier's hover, the crude's entries, the
  desalter's meters and the column pages read it.
  `TagModel.perKg` and `TagModel.mol` are the one home of the per-kg and per-mol readings of a stock, the wall's digest and
  a column's parts.
- A crude's contents (plan 5.1, D13): a tag's `distribution` (`TagKind.Distribution`) is `profile` (the default: a factor
  on the cuts' default profile, `ContentProfile.contents`, a target fitted by `ContentProfile.fit`) or `holdup` (salt and
  hydrolysable chloride: dispersed brine belongs to the oil as a whole, so a target stands at `min(cap, target * h / H)` on
  every cut the crude holds, `h` the cut's holdup weight and `H` the cuts' summed mass share times their weights,
  `ContentProfile.holdup`; no profile, no factor). The weight is the cut content block's `holdup_weight`
  (`MaterialCatalog.holdupWeights`, `TagModel.holdupAt`; 1 where absent), written by `tools/crude-grades/content-profile.mjs`
  from viscosity and oil-water tension: a construction, not a measurement. The one rule serves
  `MaterialCatalog.assayContent` and `SheetTags.crude` (targets per kg of the feed's oil). Where a carrier's liquid is gone
  a dissolved tag strands by its `stranded` (`TagModel.heaviestCut`), whatever placed it. A `holdup` tag stranded on the
  heaviest cut keeps its weights in a vessel: `TagTransport.strand` pools it off every cut and every carrier without liquid
  (not the water while it holds liquid) and spreads it over the cuts with liquid by liquid mass times weight
  (`TagModel.cutWeights`, `TagModel.spread`).
  The `sulfur` and `acid` tags' default profile is each cut's `corrosion` block (`sulfur_mass_percent / 100`,
  `acid_number * 1e-3`; `corrosion-form-r3`, smooth forms of the mid boiling point scaled to the medium crude,
  `tools/fouling-corrosion/cut-forms.mjs`); each assay states its own whole-crude sulfur and acid number as targets.
- A tag's burn product (WP9 P5): a `solutes` record's optional `burns_to` (`TagKind.BurnsTo`: a component id and its moles
  per mole of the tag's unit); absent, the air books nothing of it. The sulfur tag's is one sulfur dioxide (`sulfur-r2`).
  Solute revisions are in no fluid identity.
- Speciation (plan 7.4 of batch 2026-11-16-solute-reaction-system): a `reactions` record whose law is
  `Reaction.Ionisation` (kind acid, base or water; the volatile compound and its ion tag; `constant(T) = K_ref exp(slope
  (1/T − 1/T_ref))`; `strong`; an acid's Bromley B) uses and makes no tag, so the tag pass and `Reactions` skip it;
  `ionisations()` lists them. `science/solute/Speciation.solve` is the pure law on one holdup's free water: ions
  `N a/(1 + a)` (acid, `a = K F W/(γ² h)`) or `N b/(1 + b)` (base, `b = K h W F`), the charge balance by bisection on pH
  from −2 to 15 (80 halvings), three passes with γ (Bromley, A = 0.511 at every temperature) at the last pass's ionic
  strength; no free water gives no ions and a NaN pH. `SpeciationPlan` (on `TagModel.speciation`) lists a model's acids and
  bases whose volatile it lists, their ion tags and molar masses, water's product and `caustic`; the interval's start calls
  the law through `SoluteExchange` ([fluid-interval.md](fluid-interval.md)), and the tag pass books its `SOLUTE` transfer
  on the ion tag mole for mole (`TagTransport`: all on the water carrier where the vessel holds free water, from every
  carrier in proportion where not). `IslandCertificate.rate` replays `SOLUTE` as a rate. A unit on accounts solves the
  law too: a running column's receiver splits the gases of each cycle on its sour water (`TopSplit`,
  [column-run.md](column-run.md)), its `F` from `SoluteExchange.fugacityPerMole` over given phase amounts. The law on
  one holdup, steps 1 to 7 without the network, is `SoluteExchange.speciate` (a restate function in, null where nothing
  moves); the world's vessel and a sheet's drum or kettle (`SheetTags.speciate`, [process-simulator.md](process-simulator.md))
  both call it. A sheet's column calls `TopSplit.splitWith` with a `Lone` (the products' own shares) for the table.
- Solids from tags (plan 5.5, WP4c): a tag's `solid` block (material, size in µm, `flag_mass_fraction`) and the heat
  of the record whose first made tag it is (`enthalpy`: `"none"` or `{"joule_per_kg_made": q}`, q finite and not 0, at
  most one record per tag, the tag needing a solid block; `Reaction.enthalpyJoulePerKg`; `core_coking-r3` states
  none, the cracking law carrying the heat) form `SolidPlan` (on `TagModel.solids`, null where no tag has a block), which `SoluteExchange` reads
  at the interval's start ([fluid-interval.md](fluid-interval.md)).
- A vessel's salt is a solid (WP4d-4, owner 2026-11-17 "Solid in vessel"): an `equilibrium` law's optional `solid` block
  (`ammonium_chloride-r2`: `icheme:ammonium_chloride`, 50 µm; the solid 1 530 kg/m³, 1 570 J/kg K) forms `SaltPlan` (on
  `TagModel.salts`, null where the model lists not both gases). `SoluteExchange.salt` at the interval's start: a dry vessel
  (after the speciation part) sets its solid to `s = SaltEquilibrium.reacted(T_a, T_b, K/(F_a F_b))`, `T = n + s0`, `F`
  each gas's fugacity per mole in bar read from the vessel's state (the interval start's refresh closes the vessel to its
  volume and energy, so the next pass reads the same F within 1.2e-6), no move at or below `SALT_STEADY` (1e-6) of the
  larger total (`pending()` uses the same); a wet vessel (before the speciation part) dissolves
  `x = min(s0, max(0, 0.3 W / M - d))`, `d` the smaller of each gas's compound plus account (common ion: with 1 kg of
  water, 0.056 mol of both gases lowers x by 1 %; one gas alone changes nothing). One `SOLUTE`
  transfer with the solids gained (+1) or lost (-1) and the internal energy's difference at T and P (no heat); the tag pass
  moves no tag for it (`TagTransport.salt`); `pending()` names the vessel in its solid part; `IslandSets.salts` lists both
  gases for a stock holding the solid. The brief's 10 m³ vessel at 373.15 K and 1.5 bar: 2.3467e-2 mol (1.255 g).
- Accounts (plan 7.5, D15, WP4d-1): the ion tag of an acid's or a base's `ionisation` record (`acid_chloride`,
  `ammonium`) is an account, `TagModel.accountAt` (`TagModel.accountsOf` over the catalog's records, whether or not a
  model lists the volatile). Its amount may be below 0, a debt of its compound in transit that a holdup settles; every
  other tag is refused below 0. `TagSet.of(kg, carriers, accounts)` and `TagModel.set` build a set with a debt;
  `TagSet.of` without the mask stays strict; `plus`, `rescaled` and `mapped` keep the sign. The tag pass carries a debt as
  an amount (an account's row is never set to 0 or flushed as roundoff; a negative booking is turned to the other
  direction, so every `Boundary` stays not negative); stranding moves it as an amount; an at-once record whose used
  account holds a debt on a carrier reacts the net from the carriers above 0. A ledger total (`MaterialTotal`,
  `Restated.removedTags`) takes the signed value; `IslandSets.ions` and `Reactions.ions` grow a volatile for an account
  other than 0; `Reactions`' site evaluation and the corrosion and particle reads see no account. WPK-2: an `account`
  record (`Reaction.Account`, `{"type":"account","compound":"<component id>"}`, its one used tag the account, no made tag,
  `MaterialCatalog.checkAccount`: a known compound, one account per compound, a tag that is no ion and no other record's)
  makes its tag an account too, the account of a compound that does not ionise: `oxygen_account`, `carbon_monoxide_account`,
  `carbon_dioxide_account`, `hydrogen_account`, `methane_account`, `water_account`, kg at the compound's dataset molar mass,
  `acid_chloride`'s maximum; WPK-2b (`-r2`): class `bound` (a compound in transit moves with its carrier over every
  phase, in proportion to the carrier's whole flow) and carried by the water, the cuts and the carrier `compounds`
  (`TagKind.Carrier.COMPOUNDS`, every component that is neither a cut nor the water), so a dry gas carries one; no other
  tag rides on a compound. The class is read only by the tag pass (its scope, the stranding of dissolved tags, the
  systems it shares, a made tag's placement): no digest, profile, release or view reads it. On the water carrier a
  dissolved tag, and an acid gas where it is liquid, are ions and ride the free water (WP6 P3a, scope `TagTransport.FREE`):
  a node whose end state holds water in an aqueous phase holds them on that water, and a link it sends moves them with the
  stream's aqueous row only (an oil port's dissolved water carries none); a node without free water, and its links, use
  the liquid water, so no ion strands where the only water is dissolved in the oil. Every other carrier's dissolved tag
  rides its liquids. `AccountPlan` holds per record its tag, molar mass and
  compound index on the model (-1 where the island does not list it: the account stays); a vessel settles it at an
  interval's start (`SoluteExchange.account`) and `IslandSets.accounts` grows the compound for a stock holding one.
- Salts (plan 7.5, WP4d-1): a `reactions` record whose law is `Reaction.Equilibrium` (`constant(T) = exp(intercept −
  slope / T)`, bar², the product of the two gases' partial pressures over the solid; the salt's molar mass, density and
  solubility) uses its two gases' accounts, one base's ion and one acid's (`MaterialCatalog.checkEquilibrium`), one mole of
  each, and makes no tag; `equilibria()` lists them; `ammonium_chloride-r1` (ln K = 34.29 − 21 193 K / T). The window may
  forbid free water (`Window.freeWaterForbidden`). `science/reaction/SaltEquilibrium` is the pure law: `reacted(pa, pb, K)`
  (the positive root's part where `pa pb > K`, else 0) and `depositionKelvin`. `Reaction.order` skips it.
- Thermal cracking (THERMAL_CRACKING_PLAN.md section 5, T1): a `reactions` record whose law is `Reaction.Cracking`
  (`{"type":"cracking"}`: `size_rate` {`linear`, `offset`}, `reference_kelvin`, `activation_kelvin`, `scale`,
  `gas_share`, `size_exponent`, `gas` [{`compound`, `share`}], `lightest_liquid`, `heat_joule_per_mole_made`) uses and
  makes no tag and names its compounds in its law (`MaterialCatalog.checkCracking`: each a component);
  `thermal_cracking-r1` is the bundled one. `science/reaction/Cracking` is its pure table on a model's species
  (`MaterialCatalog.crackingSpecies`, `crackingTable`: the conserved list with each formula's carbon and hydrogen, its molar
  mass and the cut flag): the ladder (the lightest liquid and the cuts by carbon number), and per cut its row of products
  (fragments 5 to `round(n) - 1` by the lever rule on the ladder, the gas share on the gas compounds; what lands on the cut
  or above dropped, the row divided by `kept`), `rate(c, T) = scale kRef(n) kept exp(-E (1/T - 1/Tref))`, the heat per kg
  cracked (`heat` per mole made) and the hydrogen given per kg (atomic masses 12.011 and 1.008, constants of the class);
  `tools/cracking-law/` is its reference run and writes `CrackingTest`'s fixture. T2 runs it in vessels: the tags
  `cracked` (bound, on the cuts, no default: the kg of a cut the law has turned over) and `hydrogen_given` (dissolved,
  `stay`); `asphaltene_reaction-r2` makes 0.825 cores and 0.175 `cracked`, `resin_reaction-r2` 0.55 and 0.45 (cores
  first, placement `same`). `CrackingPlan` (on `TagModel.cracking`, null without the table or the tag) maps the table on
  the island's list by compound id: per cut its products, yields, heat and hydrogen, `ready` where every product (and
  hydrogen sulfide, where the axis has sulfur) is listed; `apply` is the one expression the exchange and the tag pass share.
  `Reactions` gives a vessel a `TagPlan.Crack` per ready cut (`k = rate(c, T)` where `k × interval ≥ 1e-9`, the 1 % rule)
  and asks one growth per island for a cut holding `cracked` that is not ready (`IslandSets.held` lists the ladder, the
  gases and hydrogen sulfide). A heat side gets a passage share per cut (T3, `Reactions.passage`): `X_c = 1 - exp(-k_c tau)`,
  `k_c` the 3-point Simpson mean of `rate` at the ends and the middle (the first-order records' form; on an Arrhenius rate
  that rises 68-fold along the pass it is 1.0481 times the exact mean, 4.8 % high, which stands because the warm form only
  holds below 1 % per pass), `tau` the passage's volume over the whole stream's volume flow (`Reactions.volumeFlow`, the
  record's kind choosing it over the oil liquid's), the window on the hotter end, kept at or above the screen; saved as
  plan kind 6. T3 stage 2, the hot coil: a side turns hot where its warm form's largest share reaches `Reactions.HOT`
  (1 %), warm again below `WARM` (0.5 %); `Site.hot` is engine state, never saved (a reloaded side starts warm), and the
  plan carries the hot pipes (`TagPlan.hotIds`, dispatch only). In the job, after `Decoke.apply`, `CrackingCoil.apply`
  runs the plug (`science/reaction/CrackingPlug`) on the committed interval: unknowns `X_c` and `T` along the residence
  time, `dX_c/dt = k_c(T)(1 - X_c)`, `dT/dt = (wall - sum w_c heat_c k_c (1 - X_c)) / cp`, marched by
  `science/math/StiffMarch` on `(X_c, T / T_in)`; `w_c` the carrier's mass moved less the spent tags and the cracked mass
  it carried, per kg of the stream; `cp` the donor stream's mean on its own heat curve (`HeatCurve.sample`, the solver's
  span) to the outlet temperature. A fired coil's wall heat is even (`Q / tau`) and held at its set point by a secant on
  `Q = D - q(Q)`, capped by the duty (`CrackingPlug.hold`); an exchanger side gives each cell's heat of its march without
  reaction over its share of the time. A complete pass sets the pipe's reaction heat `q` (added to a decoke's), the coil's
  `FiredCoil.reaction` (its demand is `β |ṁ| (h_set - h_in - q)`) and the plan's paid cracking (`TagPlan.paid`, `w_c X_c`
  kg per kg); an incomplete one leaves the slice warm. Counters `crackingPlugs`, `crackingPlugSteps`. The tag
  `cracked_paid` (bound, on the cuts, `cracked_paid-r1`) is what a hot coil cracked: `CrackingPlan.spent` and `due` count
  it, `apply` converts it by the same rows and takes the heat for `cracked` only, `StockContents`' cracked row is the sum.
  The tag pass and the exchange are in [fluid-interval.md](fluid-interval.md). T3 stage 3 cracks a column's sump by the
  same plan (`SiteReaction.crack`, called by `BottomSite`): ready cuts turn into their products at once through `apply`,
  others keep `cracked`: [column-run.md](column-run.md).
- The light compounds' cracking (THERMAL_CRACKING_PLAN.md section 5.4, T4): nine `kinetic` records of the set
  `"mechanism":"cracking"` (`Reaction.Kinetic.mechanism`, default `combustion`; a cracking step is a gas step), Sundaram and
  Froment's primary steps of ethane, propane, n-butane and isobutane, first order, `k = A exp(-E/RT)`, the dehydrogenations
  reversible on the mod's own `K_c` (`Mechanism.lnK`: the records' formation enthalpies and the Glenn shapes of
  `tools/thermo-glenn/`). Eight accounts (`<compound>_account`, tag and record, as the decoking burn's) carry their moles.
  `science/solute/LightCrackingPlan` (on `CrackingPlan.light`, null where a species has no account) holds the steps on a
  model's list, each species' account and each step's standard heat `sum nu_i Hf_i`. A heat side's switch counts the gas
  share (`Reactions.gasPassage`: per reactant moved in the gas row, `1 - exp(-tau sum_j k_j)`, Simpson's `k` over the ends)
  as a cut's; an island with no tag but a reactant has only that share read (`View.light`). In the job the plug marches
  the steps in the same state (`CrackingPlug.Gas`: extents `xi_j` offset by the reverse room the held atoms allow, the gas
  amounts from the transfer's gas row per kg moved plus what the cuts make at `X_c`, the other gas inert, the donor's
  pressure); the heat `-sum xi_j H_j` adds to `q`, and `CrackingCoil.accounts` books `sum_j nu_ij xi_j` as the accounts'
  kg per kg (`TagPlan.Burn`, summed with a decoking burn on the pipe), settled at the receiver at 0 J. Below the switch
  the steps make nothing. A cut's n-butane, propane and ethane crack further in the same march.
- The salt at a dry heat side (plan 7.5, WP4d-2): `Reactions.side` gives a heat side a salt term (`TagPlan.Salt`: the
  constant `K` at the stream's colder end that is not empty, bar², and that end's pressure, bar) where that end holds gas
  and lies in the window (a wet end has none) and the island may hold both gases (`View.gases`: the model lists the
  compound, or a node holds the account other than 0); one `reactionRates` count; the 1 % rule on both numbers. The tag
  pass (`TagTransport.Planned.settleSalts`, after the shared systems and before the at-once records) solves each account of
  a live term alone per carrier, then sweeps the live links (a link that moved gas) in flow order: per link, of its gas
  `n_gas`, each gas's moles `n = compound's gas moles + account kg / M` (a debt an earlier side posted counts),
  `xi = min((reacted(P n_a / n_gas, P n_b / n_gas, K) / P) n_gas, n_a, n_b)` mol; the two accounts' `xi M` kg are booked as
  a `DEPOSIT` at the pipe (and in `used`) and posted as a debt on the receiver's water carrier (a fixed receiver: less
  delivered), whose system is solved again so the next link reads it. Flow order: a link is after another when its donor is
  reachable from that one's receiver over links that moved anything, not through a fixed node; the lowest pipe id among the
  links after no other, the lowest in a loop (one sweep: a loop's later debt reaches the earlier side in the next
  intervals). Path independent at steady passage: two sides at 393.15 K and 373.15 K take what one at 373.15 K takes. No
  heat, no reverse reaction, no salt in a vessel (WP4d-4). `saltPostings` counts the posting links.
- The salt leaves the oil as it enters a vessel (plan 8.1, WP6 P3b). `science/solute/Desalting.removal(v_s, A, Q, W)` is
  the pure law: `N = v_s A / Q`, `E = 1 - exp(-W / 0.0125)`, `X_salt = E N / (1 + N)`, `X_hyd = E n / (1 + n)` with
  `n = 0.2 N`; no oil flow gives `X = E`. `science/fluid/network/SaltEntry.plan` reads its inputs from a vessel's last
  committed interval (a reservoir with a geometry, not fixed, open, a pool or a tower, holding oil): `W` the free water's
  mass over the oil's (water left out) over every link into it, `Q` the oil volume that left per second (what entered
  where nothing left), `v_s` from `Separation.settling` with the brine drop of `DesalterField.drops` (a desalter's field
  on: 2.2 mm; off, or any other vessel: 0.1 mm), the oil's density and viscosity (with its particles), the water's
  density, and `A` the oil layer's plan area at its mid-height. `Reactions` evaluates it per vessel site and plans a
  `TagPlan.Entry` (`X_salt`, `X_hyd`, `N`, `W`) where a share is above 0, under the 1 % rule; `powered` reads the
  authority's electric stores. In the tag pass `salt` and `hydrolysable_chloride` are solved alone per carrier
  (`TagTransport.Planned.entry`): on each link into a vessel with an entry that ends with free water, an oil carrier keeps
  `1 - X` of what it moves; what converts lands on the receiver's water carrier as the same tag, kg for kg (`sources`), so
  salt and chlorine close by identity; `saltEntryTerms` counts the planned link shares. `SaltEntry.reading` gives what
  entered on the oil carriers and what left the oil, for the desalter's page. A standing vessel settles nothing; the
  hydrolysable chloride is never coupled to the separator's carry-over.
- The wash of a wet side (WP4d-3): the wall keeps the salt booked at its pipe ([integrity.md](integrity.md)). A heat side
  whose colder end holds free water and passes liquid water is wet (`Reactions.Site.wet`, with its clean wall's area, `Integrity.cleanWall`); at each
  dispatch `Reactions.plan(island)` adds to the stored plan, per wet side whose wall holds salt, a `TagPlan.Wash` (`load x
  area` kg at the record's solubility, 0.3 kg per kg of water); an island without a wet side gets the stored instance. The
  tag pass (`Planned.settleWashes`, before every system) dissolves `x = min(offer, solubility x free water passed)`, split
  between the pipe's links by their water, the last taking the remainder, booked per account as a `DEPOSIT` entered and made,
  landing on the receiver's water as a source (a dry side further on reads the ions). A wash is never kept: a certificate's
  summary and the codec take `plan.steady()`; `Certificates.qualify` compares the dispatched plan with the plan read now, so
  an island that is washing is not certified. The cadence tells the coordinator of each island whose wet side holds salt
  (`plansMoved`). `saltWashes` counts the pipes that washed.
- The burn of a coked side (CK-2): a `TagPlan.Burn` per pipe holds six account tags and their kg per kg of what passes
  (`Decoke.term`). The tag pass (`Planned.settleBurns`, after the washes, before every system) gives each link's receiver
  `m kgPerKg[t]` kg of each account, `m` the link's mass passed: a gain as a `DEPOSIT` entered at the pipe and a source, a
  loss as a `DEPOSIT` left and a debt, spread over the carriers that carry the account by the mass each moved; a fixed
  receiver gets it as delivered. Every burn tag must be an account. A burn is never kept (`plan.steady()` drops it).
  `decokeBurns` counts the pipes that burnt.
- Liquid mixture: `crude_pr78`'s G on `crude_pc01..12` (`LiquidMixtureCorrection.Rule`); a method without the term
  has none.

| Limit | Where |
|---|---|
| Compounds per package 1..99; axis at most `MaterialAxis.MAX_CONSERVED_COMPONENTS` with water; an island 64 and water (`IslandSets.MAXIMUM_COMPOUNDS`) | `MaterialCatalog.build` |
| Text fields non-blank, at most `JsonFields.MAX_TEXT` | `JsonFields` |
| A declared revision: `[A-Za-z0-9][A-Za-z0-9_.-]{0,63}` | `JsonFields.revision`, `token` |
| A composed identity: `MAX_IDENTITY` characters | `MaterialCatalog.parse` |
| Presets: `MaterialPresets.MAX_PRESETS` per family, one `networks` record; column preset stages 2..64 | `MaterialPresets.read` |
| Cp reference exactly 298.15 K; a fit's lower end in (record min, 298.15] K | `parse` |
| Spine segments 1..16 containing 298.15 K; a Cp step at a join at most `maximum_cp_step_fraction` | `ReferenceSpine` |
| Group table 1..64 groups, MPa | `GroupInteractionMatrix` |
| Volume anchor: Tr in (0, 1), T = Tr·Tc within 1e-9 relative | `VolumeTranslation.read` |
| Viscosity: power sum 1..16 terms, table 2..2048 nodes, cap `MAXIMUM_VISCOSITY` | `ViscosityCorrelation` |
| Solid reference 298.15 K | `SolidMaterialCatalog.SolidMaterial.REFERENCE_TEMPERATURE` |

**Bundled data** (all `icheme:`). Packages, all on the method `crude_pr78` (`crude-pr78-r4`): `tjl20_methane` (methane,
six light ends, the 12 cuts; the column presets' package), `tjl20_methane_nitrogen` (with Nitrogen) and the network
package `refinery` (`refinery-tier1-r6`: the 24 Tier 1 compounds, CarbonDioxide, Ethanol, the rare gases Argon, Neon,
Helium, Krypton and Xenon, HydrogenChloride, the CO2-I crystal; 52 compounds, the world list with water 53; the rare gases' pairs in
`dwsim_refinery_pr78_rare_gases`). `FluidMaterialCatalog.NETWORK_PACKAGE` is `icheme:refinery`; the runtime
reads the network record (`networkPackage(catalog)`). The column runs on `refinery` and its views, CO2 among its
components. Record counts: components 53, properties 53 (`cubic_water` among them: water's record for the
cubic, critical constants, a Mathias-Copeman alpha, group counts), interactions 4, methods 1, group_interactions 2
(`eppr78_2022`, `modified_unifac_dortmund`), crystals 2 (`crystal_carbon_dioxide_i`, `crystal_ice_ih`), water 1
(`water-iapws95-shomate-r4`, with `datum_vaporization_enthalpy`), packages 3, assays 4 (the generated grades of
`tools/crude-grades/`), presets 9 (one column preset, `medium_crude`, and eight fluid ones), networks 1, transport 5,
solids 1, fuels 5. The game ships no spine, no E-PPR78 package; the kinds and their code stay. Field reference:
[MATERIALS.md](../../../MATERIALS.md) (this chapter and the code win where they differ).

**Test overlays** (outside `data/` on the test classpath): `src/test/resources/materials/tia-juana/`
(`TiaJuanaTestCatalog`, `TiaJuanaExtension`: the TJL20 assay, the column presets `tia_juana`, the literature case
`tjl19_dwsim`), `pilot-cryogenic/` (`PilotCryogenicTestCatalog`: method `pilot_eppr78` with `ideal_gas: spine` and
`missing_interactions: error`, four spines, the E-PPR78 table, CO2-I) and `PilotAqueousTestCatalog` (`pilot_aqueous`).

## Formats

The catalog saves nothing itself. Its identities are what saved state is keyed on: the world basis, the column's
staleness, the sheet file. Numbers: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| A compound or dataset | `materials/components`, `properties`, a package's `components`, `materials-index.json`; `tools/compound-import/` | `MaterialCatalogTest`, `MaterialPresetsTest`, `MaterialAuthoringTest`, `RefineryImportTest`, `RestrictedPackagePhysicsTest`, `EthanolMainDataTest` |
| A crude feed | `materials/assays`, `tools/crude-grades/` | `MaterialPresetsTest`, `RegroupedCrudeTest` |
| A method | `materials/methods`, `MaterialCatalog.Method` | `MaterialCatalogTest`, `LiquidMixtureCorrectionTest` |
| Sub-records | `MaterialCatalog.readFreezing`, `readThermochemistry`, `readFlammability`, `readCombustion`, `readCriticalVolume`; tests read them through `SubRecords` | `MaterialCatalogTest` (`freezingSubRecordsAreInNoIdentity`, `aFreezingSubRecordIsValidatedAndAgreesWithItsCrystalAnchor`, `aCriticalVolumeSubRecordParsesFallsBackToTheCubicsAndMovesOnlyTheFluidIdentity`), `MaterialThermochemistryTest` |
| A revision or an identity | `MaterialCatalog` (`build`, `Method.identity`, `physicsContent`), `JsonFields.revision`, `FluidData.revision` | `MaterialCatalogTest` (`everyPackageIdentityListsTheDeclaredRevisionOfEachRecordItNames`, `aViscosityRevisionBumpMovesOnlyTheFluidIdentity`, `aPackageRecordEditAloneMovesNoIdentity`, `aDatasetRevisionBumpMovesEveryViewThatHoldsItsCompoundAndNoOther`), `PilotCryogenicCatalogTest`, `MaterialFluidDataTest`, `FluidFactsCompatTest` |
| A validation rule | `parse`, a record class's `read`, `JsonFields` | `MaterialCatalogTest.invalidReloadCannotPublishPartialCatalog`, `MaterialFluidDataTest` (`aNetworkWaterModelWithoutIceFailsLoadingWithItsFileAndField`, `aMalformedSolidRecordFailsWithItsResourceAndField`) |
| Derived pairs, the water's records | `DerivedPairs`, `ModifiedUnifac`, `HenryConstant`, `WaterRecords` | `DerivedPairsTest` (`theParallelFitsEqualEachPairFittedAlone`), `AqueousSolventDataTest`, `PengRobinsonKernelHuronVidalTest` |
| Spines, crystals, E-PPR78 | `ReferenceSpine`, `CrystalReference`, `JaegerSpanGibbsFunction`, `GroupContributionInteractions` | `ReferenceSpineTest`, `MethaneSpineTest`, `CrystalReferenceTest`, `JaegerSpanGibbsFunctionTest`, `GroupContributionInteractionsTest`, `PilotCryogenicCatalogTest`, `RefineryCarbonDioxideCatalogTest` |
| Volume calibration | `CoefficientTranslations`, `VolumeTranslation`, `SpinePackageData`, `transport/liquid_calibration.json` | `PilotVolumeAnchorTest`, `MaterialFluidDataTest`, `HydrocarbonModelTest` |
| A package one consumer cannot use | `CrystalPhasesUnavailable`, `IdealGasFitUnavailable` | `CrystalPackageConsumersTest`, `SpineNetworkPathTest` |
| The neural check | `TrainedPhysics`, `inferenceView` | `V3NeuralRegistryTest`, `V3BundledModelTest` |
| Viscosity, liquid mixing, appearance | `ViscosityCorrelation`, `LiquidMixtureCorrection`, `FluidAppearance` | `ViscosityTest`, `LiquidMixtureCorrectionTest`, `MixtureViscosityTest`, `FluidAppearanceTest` |
| Reload and publication | `MaterialReloadListener`, `MaterialRuntime` | `MaterialCatalogTest.runningContextKeepsBothPrAndWaterAcrossPublicationAndRestoresAfterFailure`; GameTest `MaterialReloadGameTests` (`materialReloadIsAtomic`, `columnPresetsLoadWithRevisionChecks`) |

Helpers: `MaterialTestBasis`, `SubRecords`, and the catalog extensions `TjlReferenceExtension`, `TiaJuanaExtension` on
`CatalogScopedExtension`. Tests of a crude without a literature reference use the bundled medium crude preset. `verifyMaterialIndex` (a build check before
`processResources`) fails a bundled file missing from `materials-index.json`.

## Traps

- **An edit without a revision bump moves nothing.** No identity reads a record's content, so a changed number under
  the same revision keeps column results current and restates no world. The neural check is the one content
  comparison: it reads values, so a changed number can unbind a model whatever its revision.
- A compound's default dataset is the one every package takes unless its entry names another: changing it moves every
  package and view that holds the compound.
- `restrict` keeps the package id: callers that cache by model key on the compound list (`FluidThermodynamics.on`,
  `FluidCheckpointCodec.PackageKey`).
- For an E-PPR78 pair, `Package.interactions()` holds 0.0; read `groupContributions()`.
- The `shifted_polynomial_5` polynomial is evaluated in four places: the column's `V3PropertyComponent`, the network's
  `TranslatedPengRobinson`, `CoefficientIdealGas` (engine and crystals) and `TrainedPhysics`. The fit's lower end
  (`idealGasMinimumTemperature`) is read by the network only.
- `fluid_domain` is outside the neural check; its property record's revision covers it.
- `MaterialRuntime.water()` without a pinned context reads the water of `icheme:tjl20_methane`.
- The sub-records have no accessor in `src/main` but `Combustion`: tests read the others through `SubRecords`.
- `missing_interactions: zero` means an absent pair is k = 0. Every hydrogen pair is zero by rule.
- Only a package's `crystals` list competes (`refinery`: CO2-I, anchored to the fit family's own CO2 liquid). Ice Ih
  comes into every network package through `Water.ice`.
- An NRTL package parses, but the column refuses it.
- Water's alpha function (`cubic_water`) leaves the cubic's saturation temperature up to 0.43 K off Wagner-Pruss near
  100 to 200 bar (an open data item).
- [`examples/material-override`](../../../examples/material-override/) is the bundled `tjl20_methane` record with only its
  density, `source` and `revision` changed (`MaterialPresetsTest` pins it); on a running world the reload guard holds
  the network (`HELD: property data changed`), as designed.
- `FluidAppearance` is in no identity, so editing it holds no world. The 12 crude colours are a precomputed palette
  (`tools/sight-glass-bubbles/palette.py`, main checkout), not an optical model.
- Ethanol's activity fits cost about four times water's, because a pair the group model gives one liquid also scans
  `SCAN_POINTS` points per trial (`DerivedPairs.Context.shape`, `oneLiquid`); a list without ethanol pays nothing.

**Snapshot:** `c004a4c57`, 2026-11-16.
