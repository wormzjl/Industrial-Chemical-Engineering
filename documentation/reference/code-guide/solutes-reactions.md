# Solutes and reactions: tags, contents, speciation, salts, cracking and the salt at entry

Up: [code guide](README.md)

## Read this when

- A crude's sulfur, metals, salt, acid number or another content reads wrong on a page, a sheet or a column product.
- You add or change a `solutes` record (a tag) or a `reactions` record, or a cut's `content` or `corrosion` block.
- A tag does not move, strands on the wrong cut, does not close, or a debt (an account below 0) appears.
- The free water's pH, the ammonium chloride salt, a wet side's wash, thermal cracking, a hot coil or the desalter's
  removal is wrong.

The catalog that reads the records is [materials.md](materials.md); the interval the tag pass follows is
[fluid-interval.md](fluid-interval.md); decoking and the kinetic mechanism are [combustion.md](combustion.md); the walls
the deposits act on are [integrity.md](integrity.md); a column's tags are [column-run.md](column-run.md); a sheet's tags are
[process-simulator.md](process-simulator.md).

## What it does

A *tag* is an amount (kg) of a solute carried by one carrier compound: a crude cut, the water, or (class `bound`) any other
compound. A tag has no mass, volume, heat capacity or pressure of its own, so no flash, step, certificate or identity reads
it. A stock holds its tags as a `TagSet`, kg `[tag][carrier]` on its model's axis (`TagModel`: the model's compounds, then
the water; 39 tags with the bundled records). A *part tag* (`part_of`) is a plain tag of its parent's class that the catalog alone relates to its parent: on a cut's `content` block its value is its share of the parent, and a crude's contents put it at that share of the parent's final value (`ContentProfile.parts`), so an assay's factor or target on the parent scales it. No pass keeps a part under its parent: a law that removes some of a parent (cracking's sulfur to hydrogen sulfide) can leave a part slightly above its share, and the reactor reads it scaled down. A stock without a `TagSet` holds its default contents: each cut's profile
from its properties record. The water carries two tags of its own, `hardness` and `dissolved_salts`; plain Minecraft water
brings 110 mg/kg of each through its conversion rule.

A *transformation* is a `reactions` record (`Reaction`): what it uses and makes, by tag id, its law, its window and its
sites (`VESSEL`, `HEAT_SIDE`, `COLUMN_BOTTOM`; `CATALYST_BED`: the `catalytic` records' only site, and thermal cracking's too; the trickle-bed reactor's cycle runs both, `MaterialCatalog.bedReactions`, and nothing here reads it). The server reads each site's last committed state at the walls' cadence
(`runtime/fluid/Reactions`) and stores a coefficient per record; the island's next slice applies them in the tag pass
through a `TagPlan`. The tag pass (`TagTransport`) runs once per interval after the solve: it moves every stock's tags by
what the pipes moved, books what crossed the island's boundary (a take's `MINT` record removes the placeholder's
ambient whole, and the buffer it adds has the contents of what arrived, `Rows.filled`; it has the model's default contents
where nothing arrived from outside the junctions that filled, as every other boundary's addition has), strands a dissolved tag whose carrier lost its liquid and
applies the plan. A vessel's speciation, salt and accounts settle at the next interval's start (`SoluteExchange`).

The readings a player sees (`StockContents`, `TagUnits`) are pure functions of a stock's amounts: a vessel's page, a sheet's
stream and a column's products read the same numbers, the oil's per kg of oil and the free water's per kg of that water.

## Class map

**`science/solute/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/solute/)), pure, no Minecraft class. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`TagKind`](../../../src/main/java/com/wormzjl/icheme/science/solute/TagKind.java) | A `solutes` record: `Carrier` (`PSEUDOCOMPONENTS`, `WATER`, `COMPOUNDS`), `TagClass` (`BOUND`, `DISSOLVED`, ...), `Stranded` (`HEAVIEST_CUT`, `WATER`, `STAY`; exactly for a dissolved tag), molar mass, `particulate`, `Ion`, `Distribution` (`PROFILE`, `HOLDUP`), `maximumPerKgCarrier`, hazard, `Solid`, sum group, `BurnsTo`, `partOf` (a part tag's parent: same carriers, class, stranded rule and molar mass, no sum group or `burns_to`; K1 of batch 2026-12-12-catalyst-records) | 149 |
| [`TagModel`](../../../src/main/java/com/wormzjl/icheme/science/solute/TagModel.java) | The tag axis of one fluid model: `profile`, `molarMass`, `carries`, `cutLowerKelvin`, the holdup weights (`holdupAt`, `withHoldup`), the accounts (`accountAt`, `accountsOf`, `set`); the plans it carries (`aqueous`, `solids`, `salts`, `accountPlan`, `cracking`); `perKg` and `mol`, the one home of a stock's per-kg and per-mol readings; `heaviestCut`, `cutWeights`, `spread`, `less` | 290 |
| [`TagSet`](../../../src/main/java/com/wormzjl/icheme/science/solute/TagSet.java) | A stock's amounts, immutable; `of` (strict, or with the account mask), `defaults`, `plus`, `rescaled`, `mapped`; `adopt` takes an array made for it without a copy; a row of zeros is one shared array | 163 |
| [`ContentProfile`](../../../src/main/java/com/wormzjl/icheme/science/solute/ContentProfile.java) | A crude's contents from its numbers: `contents` (factor times profile, capped), `whole`, `fit` (the factor that gives a whole-crude target), `holdup` (a `HOLDUP` tag's row), `bounded` (sum groups), `parts` (each part its share times its parent's final row) | 210 |
| [`StockContents`](../../../src/main/java/com/wormzjl/icheme/science/solute/StockContents.java) | A stock's readings: `Axis` (which carriers are oil, the tags' indices), `Stock`, `of` (a `Reading`: the oil's rows, the free water's rows and the pH its `Stock` states; `water`, `asDefault`; nothing is solved), `Ions` (the free water's acid, base, caustic and bicarbonate alkalinity, one count for its rows and its pH), `oilKg`, `carriers` (each carrier's own tags, `Carried`; account tags left out); `TRACE` | 324 |
| [`TagUnits`](../../../src/main/java/com/wormzjl/icheme/science/solute/TagUnits.java) | Each tag's shown unit and its scale from kg per kg: `Unit`, the rows (`ROWS`), the free water's (`WATER_SALT`, `WATER_ACID`, `WATER_BASE`, `WATER_CAUSTIC`, `WATER_HARDNESS`, `WATER_DISSOLVED_SALTS`, `WATER_TDS`, mg/kg; `WATER_CONDUCTIVITY`, µS/cm), `of`, `other`, `salt`; `SODIUM_CHLORIDE_PER_CHLORINE`, `ACID_UNIT`, `CONDUCTIVITY_PER_TDS` | 95 |
| [`PhaseSplit`](../../../src/main/java/com/wormzjl/icheme/science/solute/PhaseSplit.java) | A vessel's tags into its phase outlets by the tag's class (a sheet's drum and kettle) | 98 |
| [`Speciation`](../../../src/main/java/com/wormzjl/icheme/science/solute/Speciation.java) | The soil water's pH (`SoilWater`, its one caller): `acidSidePh` in its closed form and, with a bicarbonate alkalinity, its seven-argument form; `baseIons`, `carbonicK1`, `carbonicK2` | 103 |
| [`WaterReader`](../../../src/main/java/com/wormzjl/icheme/science/aqueous/WaterReader.java) | What the free water of a stock is, for what reads one it does not solve (walls, contents, a column's products): `pH` (one solve, NaN where it does not settle), `balance` (the acid its bases leave: a sum), `whole` (a gas with its ions), `bound`, `amines`, `part` and `waters` (the aqueous part of a liquid no flash parted), `Tags` and `Ions` | 246 |
| [`AqueousLaw`](../../../src/main/java/com/wormzjl/icheme/science/aqueous/AqueousLaw.java), [`AqueousState`](../../../src/main/java/com/wormzjl/icheme/science/aqueous/AqueousState.java) | The equilibrium of a water with any set of acids and bases: `solve` into a caller-owned state (molalities, activity coefficients, pH, the fugacities, and each master's homes: `molecular`, `tagged`, `bound`). Called by `AqueousExchange`, an oil column's receiver (`TopSplit`), and for a column on water trays by its property model (`V3AqueousProperties`) and its products (`WaterTrays.homes`) | 505, 90 |
| [`AqueousRecords`](../../../src/main/java/com/wormzjl/icheme/science/aqueous/AqueousRecords.java), [`AqueousPlan`](../../../src/main/java/com/wormzjl/icheme/science/aqueous/AqueousPlan.java) | Its records (masters, species, constants, pair terms, strong ions, an amine's `Rate` on a tray, a `Solid` of two gases, an amine's `Attack` on steel, and the `Hardness` with its master; `materials/aqueous/`, `MaterialCatalog.aqueous`; `ofTag`, and `close`, the rule that completes an island's or a sheet's list) and what one list of compounds takes from them: the matrix, the homes' places (`tagged`, `tag`, `bound`), the strong ions, and by the masters present the parts with their `Algebra` | 415, 399 |
| [`SolidPlan`](../../../src/main/java/com/wormzjl/icheme/science/solute/SolidPlan.java), [`SaltPlan`](../../../src/main/java/com/wormzjl/icheme/science/solute/SaltPlan.java), [`AccountPlan`](../../../src/main/java/com/wormzjl/icheme/science/solute/AccountPlan.java) | A model's tags that become solids, its salt records with their two gases, its `account` records with their compounds | 47, 73, 47 |
| [`CrackingPlan`](../../../src/main/java/com/wormzjl/icheme/science/solute/CrackingPlan.java), [`LightCrackingPlan`](../../../src/main/java/com/wormzjl/icheme/science/solute/LightCrackingPlan.java) | The cracking table mapped on a model's list (`ready`, `apply`, `spent`, `due`); the light compounds' kinetic steps (`light`) | 239, 138 |
| [`Desalting`](../../../src/main/java/com/wormzjl/icheme/science/solute/Desalting.java) | The salt law at entry: `removal`, `meeting`, `land` (a removal's landing on a table's oil carriers: the sheet's desalter and the desalter unit's cycle call it); `WASH_SCALE`, `HYDROLYSABLE` | 107 |

**`science/masstransfer/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/masstransfer/)), pure.

| Class | Role | Lines |
|---|---|---|
| [`TrayRateLaw`](../../../src/main/java/com/wormzjl/icheme/science/masstransfer/TrayRateLaw.java) | The Murphree vapour efficiencies of hydrogen sulfide and carbon dioxide on a sieve tray that holds water: `solve` from a caller-filled `Tray` into a caller-owned `State` (a `Gas` each; the interface area, its regime, the liquid side, the properties); `gasFilm`, the efficiency of a gas that only takes up a proton (ammonia). An amine's data are its record's `Rate`. Called by the column's `V3AbsorberEfficiencies` | 262 |
| [`FoamingLaw`](../../../src/main/java/com/wormzjl/icheme/science/masstransfer/FoamingLaw.java) | The foaming of an amine solvent: `oilWeight`, `foam`, `systemFactor`, `entrainedShare`, `padHolds`, `carriedShare`, `liquidHead`; no state, `REVISION` bumped with any number | 101 |

**`science/reaction/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/reaction/)), pure.

| Class | Role | Lines |
|---|---|---|
| [`Reaction`](../../../src/main/java/com/wormzjl/icheme/science/reaction/Reaction.java) | A `reactions` record: `Use`, `Make` (`Placement`), `Site`, `Window`, the laws `FirstOrder`, `Transfer` (at once, `Limit`), `ThresholdDeposit`, `Ionisation`, `Equilibrium`, `Account`, `Kinetic` (`Mechanism` `COMBUSTION` or `CRACKING`), `Cracking`, `Catalytic` (`Family`, `Size`, `Bound`, `Saturation`, `Kernel`: a trickle bed's reaction, site `CATALYST_BED` alone, read by no island, plan or site); `enthalpyJoulePerKg`, `order` | 713 |
| [`TagPlan`](../../../src/main/java/com/wormzjl/icheme/science/reaction/TagPlan.java) | The coefficients the tag pass applies over one interval: per node and pipe the first-order terms, the at-once records, `Crack`, `Salt`, `Entry`, `Wash`, `Burn`, the hot pipes (`hotIds`) and the paid cracking (`withPaid`); `steady()`, `EMPTY` | 371 |
| [`SiteReaction`](../../../src/main/java/com/wormzjl/icheme/science/reaction/SiteReaction.java) | Records acting on one site's tags for one residence time: a column's bottom and a sheet's heat side; `crack` | 235 |
| [`SaltEquilibrium`](../../../src/main/java/com/wormzjl/icheme/science/reaction/SaltEquilibrium.java) | `reacted(pa, pb, K)`, `depositionKelvin` | 36 |
| [`Cracking`](../../../src/main/java/com/wormzjl/icheme/science/reaction/Cracking.java), [`CrackingPlug`](../../../src/main/java/com/wormzjl/icheme/science/reaction/CrackingPlug.java) | The thermal cracking table (`Table`: ladder, products, rate, heat, hydrogen); the hot coil's plug (`hold`, `Gas`) on `science/math/StiffMarch` | 160, 327 |

**The network and the server**

| Class | Role | Lines |
|---|---|---|
| [`science/fluid/network/TagTransport`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/TagTransport.java) | The tag pass of a solved interval: scopes `ALL`, `LIQUID`, `GAS`, `FREE`; `strand`; `minted`, the contents a mint's junctions take from the balance's flows, or at rest from what they are joined to; `Planned` (`settleWashes`, `settleBurns`, `settleSalts`, `entry`); `salt` | 1625 |
| [`science/fluid/network/SoluteExchange`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/SoluteExchange.java) | At an interval's start, per vessel: `account`, `salt`, the water chemistry, `solid`, `crack` (`exchange`), `fugacityPerMole`, `pending()`; `THRESHOLD`, `SALT_STEADY`, `SECOND_SOLVE` | 531 |
| [`science/fluid/network/AqueousExchange`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/AqueousExchange.java) | One holdup's water chemistry: `answer` (its split among molecules, ions and bound compounds, for a vessel and a sheet's), `vessel` (the answer booked as at most two `AQUEOUS` transfers), `pending`, `Approach` (a sheet's drum on its way to rest); `MOST_IONS` | 559 |
| [`science/fluid/network/SaltEntry`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/SaltEntry.java) | The salt law's inputs at a vessel (`plan`) and what the pass did with it (`reading`) | 135 |
| [`science/fluid/network/DesalterField`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/DesalterField.java) | A desalter's field: its power and the drops it leaves (`drops`); [process-control.md](process-control.md) | 113 |
| [`science/fluid/network/CrackingCoil`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/CrackingCoil.java), [`SurfaceCoking`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/SurfaceCoking.java) | The hot coil in the engine's job (`apply`, `accounts`); what the threshold coking law reads from a fluid | 302, 99 |
| [`runtime/fluid/Reactions`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/Reactions.java) | The sites and their coefficients at the walls' cadence: `plan(island)`, `side`, `passage`, `gasPassage`, `volumeFlow`, `depositRate`, the decoking screen; `EVALUATIONS`, `MOVE`, `HOT`, `WARM`, `CRACK_SCREEN` | 1054 |
| [`science/fluid/conversion/ConversionRule`](../../../src/main/java/com/wormzjl/icheme/science/fluid/conversion/ConversionRule.java), [`ConversionRules`](../../../src/main/java/com/wormzjl/icheme/science/fluid/conversion/ConversionRules.java) | A fluid conversion rule; `ToIChemE.contents` (kg of each water tag per kg of the stream's water, by tag id), refused `UNKNOWN_TAG` or `CONTENTS`; `ConversionRules.contents(fluid)`, `Names.waterTag` (a water tag's `maximum_per_kg_carrier`) | 242, 143 |
| [`runtime/fluid/Converters`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/Converters.java), `Placement.waterIntake` | A converter's or a liquid hopper's fill states its rule's contents on its `PortPlan` (`Converters.tags`, through `FluidDeviceSpec.stated`); a placed water intake states `minecraft:water`'s in its spec's contents (a fact) | 577 |
| [`runtime/fluid/AccountTags`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/AccountTags.java) | A column station's or a still's account tags by tag id, saved in the facts (`onAxis`, `of`) | 65 |

## Main flow

1. **Data.** `MaterialCatalog.parse` reads the `solutes` and `reactions` records and each property record's `content` and
   `corrosion` blocks; `MaterialCatalog.tags`, `contentProfile`, `holdupWeights`, `assayContent`, `ionisations`,
   `equilibria`, `crackingTable` serve them. Solute and reaction revisions are in no identity.
2. **Model.** `FluidThermodynamics` builds a model's `TagModel` with its plans; the island's list grows the compounds a plan
   needs (`IslandSets`: ions, salts, accounts, the cracking ladder).
3. **Entry.** A generator, a preset or an assay states its contents (`MaterialCatalog.assayContent`, a preset's
   `contents`); a sheet's feed states a `Flowsheet.Crude` (`SheetTags.crude`). Water from Minecraft states its rule's
   `to_icheme.contents`: a converter's fill, a liquid hopper's fill and a placed water intake. A rule without contents
   leaves the stream's default profile.
4. **Sites.** At the walls' cadence `Reactions` reads each site's island's last committed result and stores the
   coefficients; at dispatch `Reactions.plan(island)` gives the island its `TagPlan` (with the washes and the hot pipes).
5. **The job.** Before the solve: `Decoke.apply` and `CrackingCoil.apply` on the committed interval. The interval's start:
   `SoluteExchange` settles accounts, salts and the water chemistry (`AqueousExchange`). After the solve: `TagTransport` runs the pass with the plan.
6. **Readings.** `ViewBuilder` reads `StockContents.of` and `StockContents.carriers` into `FluidView.Contents`
   ([runtime-presentation.md](runtime-presentation.md)); a nozzle's stream reads its donor's tags by the pass's rule
   (`TankOutlets.leaving`); the screens show them in `TagUnits`, in two groups, Oil and Free water
   ([client-screens.md](client-screens.md)).

## Contracts

- **Amounts.** Every value of a `TagSet` is finite and not below 0, except on an account (`TagModel.accountAt`): the ion
  tag of an acid's or a base's `ionisation` record, or the tag of an `account` record. An account below 0 is a debt of its
  compound in transit that a holdup settles. `TagSet.of(kg, carriers, accounts)` and `TagModel.set` build a set with a debt;
  `TagSet.of` without the mask refuses one; `plus`, `rescaled` and `mapped` keep the sign. A ledger total (`MaterialTotal`,
  `Restated.removedTags`) takes the signed value.
- **Carriers.** A tag rides `PSEUDOCOMPONENTS` (the cuts), `WATER`, or `COMPOUNDS` (every component that is neither a cut nor
  the water). Only `bound` tags ride a compound: a compound in transit that moves with its carrier over every phase.
- **Classes in the pass.** A `bound` tag moves with its carrier's moles in every phase. A dissolved tag rides its carrier's
  liquids; on the water carrier a dissolved tag, and an acid gas where it is liquid, ride the free water (scope `FREE`): a
  node whose end state holds water in an aqueous phase holds them on that water, and a link moves them with the stream's
  aqueous row only. A node without free water, and its links, use the liquid water.
- **Stranding.** A dissolved tag on a carrier with no liquid moves by its `stranded`: `HEAVIEST_CUT` to the heaviest cut
  that carries it and holds liquid (`TagModel.heaviestCut`: the largest cut lower bound, ties the higher index), `WATER` to
  the water where it carries the tag and holds liquid, `STAY` nowhere. A debt strands as an amount.
- **The re-spread of a `HOLDUP` tag** (salt, hydrolysable chloride). In a vessel (`TagTransport.strand`) such a tag that is
  no account pools its amounts on every cut and on every carrier with no liquid (the water and a pure compound that hold
  liquid keep theirs), then spreads the pool over the cuts that carry it and hold liquid by liquid mass times holdup weight
  (`TagModel.cutWeights`, `TagModel.spread`). A column's split (`TagSplit.split`) pools the whole amount over every carrier
  and spreads it over the bottoms' cuts the same way. A debt never enters the pool.
- **Plans are state.** A `TagPlan`'s coefficients, a site's hot flag and the stored evaluations are computed again and never
  saved, except the plan entries the checkpoint carries with a certificate ([FORMATS.md](../FORMATS.md), state format).
  A wash and a burn are never kept: a certificate takes `plan.steady()`, and `Certificates.qualify` compares the
  dispatched plan with the plan read now, so an island that is washing is not certified. `IslandCertificate.rate`
  replays a `SOLUTE` or `AQUEOUS` transfer as a rate (`BoundaryTransfer.Kind.conversion`): times its span, on another start stock, so an account gives what
  its transfer moved and may owe it until the span's arrivals repay it.
- **Counters** (`SolverDiagnostics`): `reactionRates`, `saltPostings`, `saltWashes`, `saltEntryTerms`, `decokeBurns`,
  `crackingPlugs`, `crackingPlugSteps`.
- **The 1 % rule.** A stored coefficient is replaced only where it moves by more than `Reactions.MOVE` (1 %) of the
  larger value or crosses 0, so a steady island keeps one plan. A cracking term is planned only where
  `k × interval ≥ CRACK_SCREEN` (1e-9).

## Laws and constants

- **A stock's readings** (`StockContents.of`). The oil is the hydrocarbon carriers (formula with carbon and no N, O, S or
  Cl), by their whole moles. Sulfur, nitrogen, asphaltenes, resins and `cracked` (with `cracked_paid`) in wt% of the oil; nickel,
  vanadium, hydrolysable chloride and coke fines in mg/kg; the acid number in mg KOH/g (shown "mg/g"); salt in mg of sodium
  chloride per kg of oil: the chlorine of `salt` and `hydrolysable_chloride` on the oil carriers over the oil's kg, times
  58.443 / 35.453. The H/C ratio counts the formulas' atoms from five carbons up, with `hydrogen_taken` added and
  `hydrogen_given` taken off (`hydrogenCarbon`). No density enters. The free water's rows are mg per kg of the aqueous liquid's water (`Stock.aqueous`):
  its salt, the water carrier's `salt` and `hydrolysable_chloride` as sodium chloride (the oil's basis); hydrogen chloride
  and ammonia, each the compound's moles plus its ion account's (a debt taken off, never below 0) times the
  compound's molar mass; the caustic tag's kg. The free water's pH is the water chemistry's on all it holds (`WaterReader`), sulfide, bicarbonate and amines too. The free water's hardness (as calcium carbonate) and dissolved salts
  (as sodium chloride) read mg per kg of it; its total dissolved solids are the two plus the salt row; its conductivity is
  the total over 0.7 (`CONDUCTIVITY_PER_TDS`), µS/cm, display only. A row is NaN without its tag or compound on the axis, or with the oil
  (the free water, for the water's rows) below `TRACE` (1e-9) of the stock's moles or no free water's kg; a stock without
  tags reads its default contents (`stated` false).
- **A nozzle's stream** (`TankOutlets.leaving`): every tag of the donor stock, an account and its debt included, per mole
  of its carrier in its scope times the stream's moles there: a bound tag every phase, a dissolved tag the liquids, an acid
  gas the liquids where the stock holds liquid of the carrier, else the gas; on the water with free water a dissolved tag and
  an acid gas the aqueous row (scope `FREE`). A scope's moles are the stock's moles times the state's share of the carrier
  in that scope, so a junction reads on its buffer; `TankOutlets.contents` reads a junction's phases and free water the same
  way.
- **A desalter unit's outlets** (`DesalterOperation.cycle`, step 7, `DesalterOperation.draw`): each outlet draws its
  fractions of the phases as they stood before the cycle's draws, and takes each tag by its carrier's mole share of what
  stands, except a dissolved or acid-gas tag on the water where the contents hold free water: that goes with its fraction
  of the aqueous phase over the fraction the outlets before it left, `min(1, fractions[AQ] / (1 − drawn))`; the water
  dissolved in the oil it draws carries none.
- **Units** (`TagUnits`): sulfur, nitrogen, asphaltenes, resins and the cracked share in wt%; salt in mg of sodium chloride
  per kg; the acid number in mg KOH/g; every other tag in mg/kg. The readings, the composition card's contents table and a
  carrier's hover, the crude's entries, the desalter's meters and the column pages read this one table.
- **A crude's contents.** A `PROFILE` tag (the default) stands at `min(cap, factor × profile)` on each cut
  (`ContentProfile.contents`); an assay's whole-crude target gives its factor (`ContentProfile.fit`). A `HOLDUP` tag has no
  profile and no factor: a target stands at `min(cap, target × h / H)` on every cut the crude holds, `h` the cut's holdup
  weight and `H` the cuts' summed mass share times their weights (`ContentProfile.holdup`). The weight is the `content`
  block's `holdup_weight` (`MaterialCatalog.Content.holdupWeight`, `holdupWeights`, `TagModel.holdupAt`; 1 where absent;
  bundled 0.016 on `crude_pc01` to 1 on `crude_pc12`), written by `tools/crude-grades/content-profile.mjs` from viscosity
  and oil-water tension. `MaterialCatalog.assayContent` and `SheetTags.crude` (targets per kg of the feed's oil) share the
  rule.
- **What takes the acids.** The `acid` tag is consumed by one record, `deoxygenation` (`Catalytic`, site `CATALYST_BED`; [trickle-bed.md](trickle-bed.md)): one mole of
  the tag is one acid group. Desalting, heat and distillation leave the tag as it is.
- **Sulfur and acid number per cut.** The `sulfur` and `acid` tags' profile is each cut's `corrosion` block
  (`sulfur_mass_percent / 100`, `acid_number × 1e-3`; revision `corrosion-form-r3`, smooth forms of the mid boiling point
  scaled to the medium crude, `tools/fouling-corrosion/cut-forms.mjs`). Each assay states its own whole-crude sulfur and acid
  number as targets.
- **The water's tags** (`hardness`, `hardness-r1`; `dissolved_salts`, `dissolved_salts-r1`): carrier `water`, class
  `dissolved`, stranded `water`, distribution `profile`, at most 0.05 kg/kg, no ion, so the water chemistry does not see
  them. `hardness` counts calcium and magnesium with their bicarbonate as calcium carbonate (0.10009 kg/mol), dissolved
  or as a boiler's sludge; `dissolved_salts` the neutral salts as sodium chloride (0.05844 kg/mol), which neither scale nor
  move the pH. `fluid_conversion/minecraft/water.json` (revision 2) states 1.1e-4 kg/kg of each. A rule's `contents` names
  only tags the water carries, each within 0 to its maximum, on a rule that gives water. A boiler drum and a cooling tower
  concentrate them ([steam-generation.md](steam-generation.md)); the walls' scale reads `hardness`
  ([integrity.md](integrity.md)).
- **Burn products.** A `solutes` record's optional `burns_to` (`TagKind.BurnsTo`: a component id and its moles per mole of
  the tag's unit); absent, the air books nothing of it. The sulfur tag's is one sulfur dioxide.
- **One water chemistry in every holdup** (`AqueousExchange`; the law below, one solve for all acids and bases of the water). At an interval's start
  each vessel with free water that holds an acid with a base, a strong acid, ions or bound gas is split: each molecule at its fugacity
  over all phases (`F = P / Σ n_p/φ_p`, `SoluteExchange.fugacityPerMole`; the capacity is `H/(F W)`, `AqueousPlan.capacity`), an amine by what of it
  stands in the water. An ion's home is the tag of its compound (chloride, bisulfide, bisulfite, the mercaptides, bicarbonate, ammonium; kg of the atom, all on the water
  carrier) or the compound of a gas bound to an amine. One weak gas alone is not split, unless its first ion's constant in pure water at 298.15 K is above 1e-4 mol/kg (`AqueousPlan.ionises`: sulfur dioxide). Pipes and exchangers convert nothing.
  - Ions carry no heat: where only they move, the vessel is restated at its temperature and pressure and books the difference of internal energy; a
    second solve follows where a molecule moved by more than 1 % of its total. A move within 1e-9 of the total is not made.
  - A bound compound's enthalpy holds the heat of absorption: where gas binds, the vessel keeps its internal energy and its temperature moves. The
    answer is taken at the temperature it ends at (a bracketed secant in the heat the move frees over the heat capacity), or a solution under
    a large cap would overshoot. A move within 1e-6 of a home (or 1e-12 of the largest total) is not made. The ambient's work on a vessel that is not
    rigid is left out.
  - Booking: two `AQUEOUS` transfers at most, a kind only this closure books: the ions' with its energy (the tag pass books the same moles on the tags) and the bound
    gas's at 0 J, which moves no tag (`SoluteExchange.binds`); the bound one first where the amine gives back what the tags take. An account of the same
    compound (carbon dioxide's) settles before both, in a `SOLUTE` transfer. Ions that stand on another carrier than the free water are put on it, a move of its own.
  - A total below 0 (a debt larger than its compound) is not solved: it takes the molecule and the gas an amine has bound, and the tag keeps the rest. Without free water every
    ion goes back to its compound and bound gas stays.
  - A move whose flash or closure has no answer is a rejected trial: half of it is tried, down to 1/64 (`LEAST_SHARE`). No answer at all (no part closes, the law does not
    converge, more than 100 mol of ions of one sign per kg of water, `ions`): the vessel keeps its split until the next start (`aqueousSkips`). One rule for every water, with
    an amine or without: none holds an island. An amine on a list that lacks its compound with a gas the vessel holds takes no part (`AqueousPlan.lacks`).
    `speciations` counts the law's solves: one for a vessel at rest, no flash. The thread's `Water` holds all but an answer's arrays.
  - `AqueousExchange.pending` solves nothing. It reads amounts (ions stand off the water, a weak acid beside a base is all molecule or all ions, an acid that ionises alone is all
    molecule) and what the interval's start left with the node (`WaterReadings.Reading.kept`: asked, and it kept its split): such a vessel is due again only where the next interval starts.
    A certificate is issued only where nothing is due at its base, so a load needs no saved mark: what shows itself there was asked.
  - A sheet's drum, kettle and desalter take the same answer (`SheetTags.speciate`), at the stream's enthalpy where gas binds, and ask again until nothing moves: 2 to 10 answers,
    each taken ahead of the fugacities read by the secant over the last two (`AqueousExchange.Approach`), where plain repeats took up to 53 near a bubble point; a running
    column's receiver solves the same law on its sour water (`TopSplit`). An island and a sheet list a bound compound wherever its amine, gas and water can
    meet, and the parts wherever the compound can arrive (`AqueousRecords.close` on the finished list, `IslandSets.boundGas`); an island
    loaded on an older list asks once to grow (`Reactions.boundGases`, `Reactions.ions`).
  - One range notice for any water: the law's own flag (`AqueousState.outsideRange`), kept with the node's pH where the water is solved (`WaterReadings.Reading.outside`), becomes
    `DataRangeNotices.WATER_CHEMISTRY`. `FluidThermodynamics.dataRanges` adds the amine in too little water.
  - Two liquids of one composition are one phase (`FluidTpEquilibrium.onePhase`): the flash joins them in its final products and `FluidThermodynamics.folded` in every accepted phase set,
    since the share between them says nothing and the chemistry reads the aqueous slot's water.
  - Ammonia and hydrogen sulfide at 1 mol/kg each and 40 °C are 95 % ions. The pH is on activity.
- **The one water chemistry** (`AqueousLaw`; mol per kg of water, Pa, K), for every vessel, sheet and column. A solve takes any set of records: an ion is
  masters (neutral compounds with a total), protons given off and waters taken up, with a constant that is a product of records.
  - Constants: Weiland, Chakravarty and Mather 1993 for the amines and the two acid gases, Edwards 1978 for ammonia and water's product, chloride against hydrogen
    chloride's fugacity. Activities (Deshmukh and Mather): `ln g_i = −2.303 A z² √I/(1 + B a_i √I) + 2 Σ_j β_ij m_j`, water's activity its mole fraction; A and B
    from the water module's density and Akerlof and Oshry's dielectric constant, held above 623.15 K.
  - The molecule's capacity (mol per kg of water at the activity 1) is the caller's link to the other phases: in the water alone on a tray, `H/(F W)` in a vessel.
  - At a hydrogen ion each part of the masters is solved by its structure: alone (linear), a pair (a quadratic), a star on one hub (one rising equation), else
    Newton on a convex function. The charge balance, counted from each total's main form so that a strong ion equal to a total cancels exactly, is solved in `ln h`
    inside a bracket; the passes repeat the activity coefficients (`converged`).
  - A strong acid's anion and caustic's cation enter the charge balance, the ionic strength and water's activity, and no pair term.
  - Homes: a carbamate stands in its amine's bound compound; a gas's other anions are shared over the cations by charge, an amine's part to the bound compound and
    the rest to the gas's tag; anions beyond the cations count as the molecule.
  - A pair set states its model's temperature range, a species the molality its pair terms hold to: past them the answer extrapolates and says so (`outsideRange`).
    Above an amine's `pair_cap_mol_per_kg` (MEA 9, DEA 6.35, MDEA 8.4) the pair sum takes the molalities times cap over total, so that the pressures still
    rise with loading (MDEA's published set alone turns at 56 wt%); `outsideRange` is set there too.
  - `AqueousPlan.revision()` names the revision of every record a plan reads. A `Solid` record (ammonium bisulfide) is no part of a solve: a column warns of an off gas
    under its point (`WaterTrays.salt`).
  - Checked against measured points in the batch's reviews (`UNIFIED_AQUEOUS_A3_REVIEW.md`). The references are `tools/amine-absorption/aqueous-law.mjs`, `dm-law.mjs` for
    one amine and `sour-water-law.mjs` for Edwards' method.
  - No class of the solvers, the plant's columns or the sheet names a compound of this chemistry (`LayeringTest.theSolversNameNoGasOfTheWater`): a new one is new records.
- **A water tray's efficiencies** (`TrayRateLaw`; SI), in an absorber, a stripper and a regenerator. Two films, the liquid mixed: `1/NOG = 1/NG + λ/(E NL)`,
  `E_MV = 1 − exp(−NOG)`, `λ = (He/RT)(QG/QL)`; every other component stands at equilibrium. NG and NL are the AIChE's (1958):
  `(0.776 + 4.57 hw − 0.238 Fs + 104.8 QL/Wl)/√Sc` and `19700 √D (0.4 Fs + 0.17) tL`. The interface area is Zuiderweg's
  (1982), `40 φ^−0.3 X^0.37` in spray and `43 φ^−0.3 X^0.53` in froth. The two do not meet at the switch, `FP = 3 Wl hL/Ab`,
  so between half and twice it the logarithm of the area goes from one to the other by a smoothstep in `ln FP`. It enters
  through the Hatta number alone, `Ha = √(k2 [free amine] D)/kL`. The gas at the interface is the vapour's own equilibrium. What a gas does in the film is its record's
  (`AqueousRecords.Absorption`), and no class names one:
  - `at_a_rate` (carbon dioxide): Wellek (1978) with the film model's irreversible limit.
  - `at_once` (hydrogen sulfide, the mercaptans): a proton passes at once and may come back, so E is the film model's for a reversible reaction (Olander 1960; van Swaaij and
    Versteeg 1992, equation 41): `E = 1 + (what the gas's ions carry)/(D (Ai − A0))`, every base and the gas on their equilibria at both ends of the film. The tray's own ions
    give the constants, one root per gas and tray (`TrayRateLaw.reversible`). Water's own anion is a base, so a caustic water takes a mercaptan. The ions diffuse as the bases on the mean, that
    anion as the gas.
  - Its ends: 1 without capacity (a mercaptan over MDEA: 1.0 to 1.8, 0.25 to 0.37 a tray), `1 + D_ion r/D` for a trace (`r` ions beside a molecule). The two-film sum is linear in the
    driving force, with E taken at the vapour's pressure, its lowest; under a large driving force in a lean solvent E falls to the irreversible limit `1 + Σ D_B [B]/(D Ai)`,
    which bounds it there: the free base is all there is to bring.
  - no record (ammonia, sulfur dioxide, hydrogen chloride): the gas film alone.
  Rate
  constants: Pinsent 1956 (ammonia, a base like the amines), Versteeg 1996 (MEA), Tomcej and Otto (MDEA), a zwitterion set at 25 °C with MEA's temperature factor (DEA).
  Properties: the diffusivity in water and, for carbon dioxide, the Henry constant its rates were fitted with (Versteeg 1996, in its record: not the plan's, which is 5 % above it at 45 °C and 25 % below at 120 °C), the diffusivity by the viscosity
  ratio to the power −0.8, that ratio by Weiland 1998 on the sum of the loadings; the gases at once diffuse as carbon
  dioxide, with the water chemistry's Henry constants; the amines by Snijder 1993; the gas by Fuller (`transport/gas_diffusion_volumes.json`, `FluidData.diffusionVolumes`); water's surface tension (IAPWS).
  Without a base every gas with a record meets the two films alone (enhancement 1).
  No clear liquid, or a gas load far above flooding (NG at 0), gives an efficiency of 0; no gas flow the gas film alone.
  `tools/amine-absorption/tray-rate-law.mjs` is its reference.
- **The pH that is read** (`WaterReader`; walls, contents, a column's parts). The one law on all the masters of the records, whatever the list
  names, so every water has a pH. The water holds each ion and what each molecule has in the water by the stock's flash; a gas over it counts
  at its Henry constant and partial pressure, `c = 1 + H V/(P W)` with `V` mol of vapour; a strong acid goes whole to the water; what an oil dissolved stays
  there. A vessel's own answer takes fugacities from the equation of state: the two agree within 0.02 (`WaterReaderTest`). Hardness is
  closed calcium bicarbonate, 2 mol a mole: 110 mg/kg reads 8.28 at 25 °C and 7.80 at 180 °C. Above 12 mol of strong ions per kg the water
  is read as one at 12. No water, records or temperature, or a solve that does not settle: NaN. It moves nothing; `waterReadings` counts its solves.
- **Where a water is read.** Once, where its state is made; everything after reads the number. A node's stands in `PassiveNetwork.Reservoir.pH`: the
  interval's solver takes the closure's own answer (`AqueousExchange.vessel`) and reads every other wet node, and a vessel of hard water, on the waters
  the interval starts from (`WaterReadings`). It is state and not saved: the first commit after a load makes it again. A compile keeps
  the readings of the vessels and fittings it keeps. A unit's comes with its table or cycle, a sheet
  stream's with its run (`FlowStream.pH`). No draw, view, wall or control read solves a water (`WaterReadingsTest`).
- **The soil's pH** (`Speciation.acidSidePh`). A column of soil holds tags and no compound. The caustic takes the acid first, then the
  base up to the rest; with hardness the water is a closed carbonate system, solved by bisection, K1 and K2 from PHREEQC's analytic
  expressions (pK1 6.35, pK2 10.33 at 25 °C). `SoilWater`'s anchors were set by it.
- **Acid meets hard water** (`hardness_in_water`, revision `hardness_in_water-r1`): a `transfer` at once with free water
  required, at vessels, heat sides and column bottoms: uses `acid_chloride` 1 and `hardness` 1.41159 kg per kg (one
  calcium carbonate per two hydrogen chloride), makes `salt` 1 (placement `same`), no carbon dioxide, no heat. It sorts
  after `caustic_in_water`, so the caustic takes the acid first.
- **Accounts.** An `account` record (`Reaction.Account`, `{"type":"account","compound":"<id>"}`: one used tag, no made tag;
  `MaterialCatalog.checkAccount`: a known compound, one account per compound) makes its tag the account of a compound that
  does not ionise, kg at the compound's molar mass. A vessel settles it at the interval's start (`SoluteExchange.account`):
  the account joins its compound (one below the compound's roundoff, whose sum is the compound's amount, stays an account:
  `SoluteExchange.settles`); `IslandSets.accounts` grows the compound for a stock holding one. A compound the island
  does not list keeps its account.
- **Solids from tags.** A tag's `solid` block (material, size in µm, `flag_mass_fraction`) and the heat of the record that
  makes it (`enthalpy`: `"none"` or `{"joule_per_kg_made": q}`, `Reaction.enthalpyJoulePerKg`) form `SolidPlan`, read by
  `SoluteExchange` at the interval's start.
- **The salt** (`Reaction.Equilibrium`: `constant(T) = exp(intercept − slope / T)`, bar², the product of the two gases'
  partial pressures over the solid; uses the two gases' accounts, one mole each, makes no tag; the bundled
  `ammonium_chloride`: ln K = 34.29 − 21 193 K / T, solid 1 530 kg/m³, 1 570 J/kg K, 50 µm, solubility 0.3 kg per kg of
  water). `SaltEquilibrium.reacted(pa, pb, K)` is the positive root's part where `pa pb > K`, else 0.
  - *In a vessel* (`SoluteExchange.salt`): a dry vessel sets its solid to `s = reacted(T_a, T_b, K/(F_a F_b))`,
    `T = n + s0`, `F` each gas's fugacity per mole in bar; no move at or below `SALT_STEADY` (1e-6) of the larger total. A
    wet vessel dissolves `x = min(s0, max(0, 0.3 W / M − d))`, `d` the smaller of each gas's compound plus account. One
    `SOLUTE` transfer carries the solids gained or lost and the internal energy's difference (no heat).
  - *At a dry heat side* (`TagPlan.Salt`: `K` at the stream's colder end that is not empty and that end's pressure, where it
    holds gas and lies in the window): `Planned.settleSalts` sweeps the live links in flow order; per link
    `xi = min((reacted(P n_a / n_gas, P n_b / n_gas, K) / P) n_gas, n_a, n_b)` mol, booked as a `DEPOSIT` at the pipe and
    posted as a debt on the receiver's water carrier. No heat, no reverse reaction.
  - *The wash of a wet side*: a heat side whose colder end holds free water and passes liquid water is wet
    (`Reactions.Site.wet`). Per wet side whose wall holds salt, `TagPlan.Wash` offers `load × area` kg; the pass
    (`Planned.settleWashes`) dissolves `x = min(offer, solubility × free water passed)`, booked per account as a `DEPOSIT`
    and landing on the receiver's water. The wall's salt load is [integrity.md](integrity.md).
- **The burn of a coked side** (`TagPlan.Burn`, six account tags and their kg per kg passed, `Decoke.term`):
  `Planned.settleBurns` gives each link's receiver `m kgPerKg[t]` of each account, a gain as a `DEPOSIT` entered and a source,
  a loss as a `DEPOSIT` left and a debt. The law is [combustion.md](combustion.md).
- **An amine's thermal loss** (`Reaction.Degradation`, `{"type":"degradation"}`: `amine`, `rate_per_second`,
  `reference_kelvin`, `activation_kelvin`, optional `loading_cap` and `concentration_order`; bundled
  `monoethanolamine_degradation`, `diethanolamine_degradation`, `methyldiethanolamine_degradation`; no `uses`, one tag in `makes`).
  The share lost per second is `rate_per_second exp(−E (1/T − 1/Tref)) min(a, cap) C^order`, `a` mol of carbon dioxide per mol of amine, `C` mol of amine per
  litre; hydrogen sulfide alone degrades nothing. `BottomSite` runs it on a `Solvent` at the bottoms' temperature. How long a bottom's record acts is its law's answer to `Reaction.Hold`
  (`Law.seconds`): this law's the sump and the reboiler's kettles (`HeatSides.kettlePool`) on the corrosion year's clock, times
  `8760 / corrosion.yearProcessHours`; every other law's the sump. No more goes than the amine that holds no gas; it becomes the water tag `degraded_amine`,
  kg for kg; its moles, its enthalpy and the tag are booked by `WorldTopologyLedger.converted`. A sheet holds it back (reading 0)
  where the bottoms hold that amine.
- **Thermal cracking** (`Reaction.Cracking`, `{"type":"cracking"}`: `size_rate` {`linear`, `offset`}, `reference_kelvin`,
  `activation_kelvin`, `scale`, `gas_share`, `size_exponent`, `gas` [{`compound`, `share`, `saturated`}], `lightest_liquid`,
  `heat_joule_per_mole_made`, `heat_joule_per_mole_hydrogen`; bundled `thermal_cracking`). `saturated` and the last heat are the catalyst bed's
  ([trickle-bed.md](trickle-bed.md)); a cracking law names the site `catalyst_bed` exactly where it states that heat. `Cracking.Table`: the ladder (the lightest liquid and the cuts by
  carbon number), per cut its products (fragments 5 to `round(n) − 1` by the lever rule on the ladder, the gas share on the
  gas compounds), `rate(c, T) = scale kRef(n) kept exp(−E (1/T − 1/Tref))`, the heat per kg cracked and the hydrogen given
  per kg. `tools/cracking-law/` is its reference run and writes `CrackingTest`'s fixture.
  - Tags: `cracked` (bound, on the cuts: the kg the law has turned over), `cracked_paid` (what a hot coil cracked) and
    `hydrogen_given` (dissolved, `stay`). `asphaltene_reaction` makes 0.825 cores and 0.175 `cracked`, `resin_reaction` 0.55
    and 0.45.
  - `CrackingPlan` maps the table on the island's list: a cut is `ready` where every product (and hydrogen sulfide, where
    the axis has sulfur) is listed; `apply` converts `cracked` into products, shared by the exchange and the pass. A
    vessel's exchange is due above `FLAG` (1e-3) of its liquid's mass, of its whole fluid's where it holds no liquid
    (`SoluteExchange.crackingDue`); below it the progress stays on its cut.
  - A vessel: `Reactions` plans a `TagPlan.Crack` per ready cut. A heat side: `X_c = 1 − exp(−k_c τ)`, `k_c` the 3-point
    Simpson mean of `rate` over the passage, `τ` the passage's volume over the whole stream's volume flow
    (`Reactions.passage`, `volumeFlow`). A column's sump: `SiteReaction.crack` from `BottomSite`.
  - The hot coil: a side turns hot where its largest share reaches `Reactions.HOT` (1 %) and warm again below `WARM` (0.5 %).
    In the job `CrackingCoil.apply` runs `CrackingPlug` on the committed interval: `dX_c/dt = k_c(T)(1 − X_c)`,
    `dT/dt = (wall − Σ w_c heat_c k_c (1 − X_c)) / cp`, marched by `StiffMarch` on `(X_c, T / T_in)`. The plug's field is a
    `StiffMarch.Sloped` (`CrackingPlug.field`): its Newton takes closed-form slopes by the shares and the gas extents
    (`CrackingPlug.Rates.slopes`, from `Mechanism.slopes` plus the volume's `r_j / N` in `LightCrackingPlan`), a forward
    difference by `T / T_in` alone, since a difference step far above a trace gas amount gives a wrong slope; a field
    without slopes (combustion's `Plug`) marches on forward differences. `SolverDiagnostics.crackingPlugEvaluations` counts
    the plug fields' calls beside `crackingPlugs` and `crackingPlugSteps`. A fired coil's wall
    heat is held at its set point by a secant on `Q = D − q(Q)` (`CrackingPlug.hold`), never below 0: the reaction heat `q`
    is above 0 where the light compounds' steps run back, and a stream they heat past the set point gets none. A complete pass sets the pipe's
    reaction heat, the coil's `FiredCoil.reaction` and the plan's paid cracking (`TagPlan.withPaid`); an incomplete one leaves
    the slice warm. A pipe still over the committed interval gets no pass and stays warm: the rest rule of the solids
    (`SolidEventIntegrator.still`, a mean flow within `NEWTON_TOLERANCE` of the island's largest, at least 1 kg/s).
    Counters `crackingPlugs`, `crackingPlugSteps`.
  - The light compounds: nine `kinetic` records of the set `cracking` (the primary steps of ethane, propane, n-butane and
    isobutane after Sundaram and Froment, first order, the dehydrogenations reversible on `Mechanism.lnK`), their species'
    accounts, `LightCrackingPlan` on `CrackingPlan.light`. A side's gas share (`Reactions.gasPassage`) is 0 where its hotter
    end is below the cracking record's `minimum_kelvin` (613 K), as the cuts' is. The plug marches them in the same state (`CrackingPlug.Gas`);
    `CrackingCoil.accounts` books `Σ_j ν_ij ξ_j` as the accounts' kg per kg (`TagPlan.Burn`), settled at the receiver at 0 J.
- **The salt leaves the oil as it enters a vessel** (`Desalting.removal(v_s, A, Q, W)`): `N = v_s A / Q`,
  `E = 1 − exp(−W / WASH_SCALE)` (0.0125), `X_salt = E N / (1 + N)`, `X_hyd = E n / (1 + n)` with `n = HYDROLYSABLE × N`
  (0.2); no oil flow gives `X = E`. `SaltEntry.plan` reads a vessel's last committed interval (a reservoir with a geometry,
  not fixed, not open, no pool or tower, holding oil): `W` the free water's mass over the oil's over every link into it, `Q`
  the oil volume that left per second (what entered where nothing left), `v_s` from `Separation.settling` with the brine
  drop of an island vessel, 0.1 mm (`Separation.DROPS`; a desalter is no island node: its unit's table reads the same law
  on its contents with `DesalterField.drops` at the oil's viscosity, with the field on `DesalterField.field`, 50 µm grown by
  coalescence to `exp(G (1.47 mPa s / mu)^0.968)` times, 2.2 mm at the design viscosity and below, 0.1 mm at the least;
  `NO_FIELD`, 0.1 mm, otherwise, and its cycle lands the share with `Desalting.land`), the oil's
  density and viscosity (with its particles), the water's density, and `A` the oil layer's plan area at its mid-height.
  `Reactions` plans a `TagPlan.Entry` (`X_salt`, `X_hyd`, `N`, `W`) where a share is above 0. In the pass
  (`Planned.entry`) an oil carrier keeps `1 − X` of what it moves on each link into a vessel that ends with free water;
  what converts lands on the receiver's water carrier as the same tag, kg for kg. A standing vessel settles nothing; the
  hydrolysable chloride is never coupled to the separator's carry-over. `SaltEntry.reading` serves the desalter's page.

## Formats

- Facts: a device spec's stated `contents` (a water intake's hardness and dissolved salts), a vessel's tags, the ledger totals' tag masses, a column station's and a still's
  account tags (`AccountTags`), the walls' salt and coke loads: facts schema `FluidFacts.SCHEMA`.
- State: every node's tags, the interval's tag bookings, a certificate's plan entries (kinds 0 to 7), the boundary kinds
  `SOLUTE`, `REACTION`, `MINT` and `AQUEOUS`, heat law tag 6: state format `FluidCheckpointCodec.VERSION`.
- Wire: `FluidView.Contents` (with `carriers`, then the free water's hardness, dissolved salts, TDS and conductivity), a
  nozzle's leaving `contents`, `OperationView.contents`: `NetworkProtocol.VERSION`. The conversion rules' sync
  (`FluidNetwork.ConversionRulesSync`) carries a rule's `to_icheme.contents`, written only where stated.
- The conversion rule file's `to_icheme.contents` (optional; `minecraft:water` revision 2).
- The sheet file's `crude` (`factors`, `targets`, `carriers`): `FlowsheetFile.FORMAT`.

Numbers and their notes: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Tests (`--tests` filter) |
|---|---|
| Records, profiles, units | `ReactionTest`, `ContentProfileTest`, `TagSetTest`, `StockContentsTest`, `PresetContentsTest`, `MaterialCatalogTest` |
| The tag pass and stranding; a mint's contents | `TagTransportTest`, runtime `MintedContentsTest`, `TagLedgerTest`, `StagnantJunctionTest`, `VesselStateFollowsContentsTest`, `ColumnTagsTest` |
| The water's tags, the conversion rule's contents, the hard-water pH | `StockContentsTest`, `ConversionRuleTest`, `ConvertersTest`, `WaterIntakeOutfallTest`, `WaterReaderTest`, `CorrosionStandardTest`, `MaterialReactionTest`, `ReactionsTest` (`hardness_in_water`), `TagTransportTest` |
| Speciation, accounts, salts, the pH that is read, the soil's | `WaterReaderTest`, `SpeciationTest`, `SourWaterSpeciationTest` (hydrogen sulfide and ammonia against Edwards' method, a vessel, a drum), `SoluteExchangeTest`, `AccountExchangeTest`, `SaltEquilibriumTest`, `SaltExchangeTest` |
| The water chemistry | `AqueousLawTest` (108 states of one amine, 40 mixtures of the reference script, a band to Edwards, order, smoothness, the vessel's link, homes, 5000 random waters, bits), `AqueousPlanTest` (records, algebras) |
| Bound gas in a vessel | `BoundGasExchangeTest` (uptake, release, displacement, two amines, DEA, excess gas, liquid-full, oil and slack vessels, rest, `pending`, law solves, ranges, notices, skips, chloride, tags, island list), `BoundGasIslandTest` (the list in a world, on an older save and from the facts) |
| An absorber tray's efficiencies | `TrayRateLawTest` (twelve trays of the reference script, order, limits, smoothness, the passage from spray to froth, bits) |
| The foaming of a solvent | `FoamingLawTest` (the plan's sized column, the sources' entrainment points, the ends, order) |
| Sites and plans | `ReactionsTest`, `CertifiedReactionsTest`, `ReactionHeatTest`, `SurfaceCokingTest`, `HeatSideCokingTest` |
| An amine's thermal loss | `DegradationTest` (the weekly losses), `AmineColumnRunTest` (the hot hold-up's rate, kg for kg) |
| Cracking | `CrackingTest`, `CrackingPlugTest`, `LightCrackingTest`, `CrackingExchangeTest`, `PassageCrackingTest`, `PassageCrackingSitesTest`, `CrackingEngineTest`, `LightCrackingEngineTest` |
| The salt at entry, the desalter | `DesaltingTest`, `SaltEntryTest`, `SaltEntryEngineTest`, `DesalterFieldTest`, `DesalterFieldWorldTest`, `DesalterReservoirTest`, `DesalterStatusTest`, `DesalterDrawTest` |

## Traps

- No identity reads a solute or reaction record: editing one restates no world and moves no column result.
- A `HOLDUP` tag takes a target; a factor for it is ignored. A `PROFILE` tag takes a factor; a target for it refuses a
  sheet's feed with the tag's name, as does a tag stated per carrier that also has a factor or a target.
- `TagModel.heaviestCut` needs a cut lower bound: the water and a pure compound are never a target.
- A record whose law uses or makes no tag (`Equilibrium`, `Cracking`, `Degradation`) is skipped by the tag pass's record
  loop and by `Reactions`' first-order sites; its own path applies it.

**Snapshot:** `fd737df26`, 2026-12-26 (batch 2026-12-25-amine-absorption, main 0.44.14 merged in).
