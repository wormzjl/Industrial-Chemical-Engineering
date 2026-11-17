# WP7 survey: tags through the column's, still's and converter's accounts

Read-only survey for the WP7 briefs (plan section 15, row WP7), on the batch tip 05519f0e7. No run, no code change. Paths are
under `src/main/java/com/wormzjl/icheme/`; `runtime/fluid/` is `rf/`, `science/fluid/network/` is `net/`.

## 1. Inlet

- A column inlet's port is a **VOID**, a fixed node (`PassiveNetwork.Reservoir.fixed()`: GENERATOR, VOID or PORT, `net/PassiveNetwork.java:188`). Its `PortPlan` has `moles == null` (`net/PortPlan.java`, class comment).
- **What the tag pass books there.** What a pipe brings to a fixed receiver is booked as `TagTransport.Boundary(nodeId, EXCHANGE, kg, -1)`: left the island (`net/TagTransport.java:578` for a fixed-to-fixed link, `:602` for the solved `toFixed`). `kg` is per tag per carrier on the **island model's** tag axis (`Boundary` doc, `TagTransport.java:52-56`). Amounts are positive, except an account's debt (WP4d-1).
- **Where ColumnOperation reads the amounts.** `ColumnOperation.booked` (`rf/ColumnOperation.java:1134-1144`) reads only `result.boundaries()` of kind EXCHANGE at port nodes: moles, energy and solids, mapped by `onWorld`. `credit` (`:1158-1171`) puts an inlet's arrivals into the station's account (a fact) and into a `Span` (state, `:1170`) that the cycles take. The tags of the same interval are in `result.tagBoundaries()` of the same `Result`, at the same node ids and with the same kind. A certificate's replay carries them too (`IslandCertificate.replay`, the `difference` of two spans), so tags can ride the same spans with no new read.

## 2. Outlet

- **Plan.** `ColumnOperation.outletPlan` (`rf/ColumnOperation.java:1080-1108`) plans from the station's account as of the fence, on the island's list (`onIsland`), with the account's solids and its enthalpy per mole.
- **Dispatch.** `PassiveStepSolver.ports` (`net/PassiveStepSolver.java:1577-1600`), called from `PassiveIntervalSolver.solve` at `:118` on the interval's initial graph. It rebuilds the generator's state by a flash at the planned T (or at the account's H), scaled to the node's volume. Its inventory is `new Inventory(volume, totalAmounts(state), U, solids)` (`:1598`), with **no tags**. A generator already at the planned shares within the deadband keeps its node as it was.
- **What the generator supplies.** The tag pass takes each node's start from the interval's **initial** graph (decision D-c, `TagTransport.java:336-339`): `start = inventory.tags()`, or `model.defaults(moles)` when the inventory has none. A fixed donor supplies `start[g][t][c] * moved[l] / held[g]` per link (`:572-574`) and is booked as `EXCHANGE, +1` (entered) at the generator. Today, therefore, a column product enters its island at the package's default profile on its own cut moles.
- **What a stated product needs.** The generator's inventory must carry a `TagSet` on the island axis, scaled to the node's moles: `Inventory.withTags` in `ports`, for example from a new `PortPlan` field. The deadband path must leave it unchanged. The pass's `EXCHANGE +1` booking at the generator is exactly what the outlet gave: the account's tag debit.

## 3. Today's behaviour, in numbers

All numbers are arithmetic from the data, not a run.
- **Rig.** The column preset `presets/column_medium_crude.json`: 0.18326 standard m3/s of medium crude, API 31, SG 0.8708, so 159.4 kg/s = 573 900 kg/h.
- **Stated contents.** The assay's content targets (`assays/medium_crude.json`, `content.targets`): sulfur 1.5 wt%, asphaltenes 4 wt%, chloride 91 mg/kg with a hydrolysable share of 0.1667.
- **Default profile.** `MaterialCatalog.contentProfile` (`science/material/MaterialCatalog.java:1582`): sulfur is each cut's `corrosion.sulfur_mass_percent`: 0.02 % on pc01-pc07, 0.057 / 1.2 / 3 / 4.7 / 6 % on pc08-pc12, 1.027 wt% over the crude; asphaltenes 0.0793 / 0.198 / 0.397 kg/kg on pc10-pc12, 4.000 wt%, fitted to the medium crude; salt and hydrolysable_chloride: no profile (0 on every cut).
- **Products.** The column conserves each compound, so its products together carry the default profile of the feed's cuts.

| tag | in at the inlet, kg/h | out in the products, kg/h | difference, kg/h |
|---|---|---|---|
| sulfur | 8 609 | 5 893 | -2 716 (32 % lost) |
| asphaltenes | 22 957 | 22 957 | 0 (the profile is fitted to this crude) |
| salt (kg of Cl) | 43.5 | 0 | -43.5 (all lost) |
| hydrolysable_chloride | 8.7 | 0 | -8.7 |

Neither leg is booked in `WorldTopologyLedger`: the inlet's EXCHANGE -1 and the outlets' EXCHANGE +1 are island-boundary bookings only. A world closure over tags therefore breaks at every column today.

## 4. Axes

- **Tag index.** It is the catalog's, the same for every model: `MaterialCatalog.tags`, taken whole in `FluidThermodynamics.tagModel` (`science/fluid/thermo/FluidThermodynamics.java:488-499`).
- **Carriers.** They are the model's conserved list. The world model's `tagModel()` is the tag axis of the world list (used so by `TagLedgerTest`, line 368).
- **Mapping between an island and the world.** `TagSet.mapped(int[] map, int carriers)` (`science/solute/TagSet.java:109`) with the compound map `IslandSets.map(from, to)` (`rf/IslandSets.java:33`). Island to world: `paddedNode`, `:187-191`. World to island: `node`, `:116-121`. Bookings: `tagBoundaries` (`:154-158`). There is no tag counterpart of `PortAccounts.onIsland` / `onWorld`. `onIsland` returns null where a compound with moles is missing; a tag map would need the same rule (refuse, or grow the island, V2).
- **What WP2c's facts use.** Tags saved by id, each a per-compound array on the saved list. They are read back through `FluidFacts.Axis.tags(saved, target, removed)` (`rf/FluidFacts.java:1031-1046`): a missing tag, or an amount on a missing compound, goes to `removed`.

## 5. ColumnCycle.step and SplitTable

- **Moles from the feed.** In `science/plant/column/ColumnCycle.java` (the 12-argument `step`, from line 258): the feed taken is `feed.part(feedTaken / feedTotal)` (~line 333); the steam taken is pooled into `pooled` (~:335-346); `table.split(pooled)` gives the products' moles (~:348); each product is an `Account(split[k], energy(k, split[k]))` (~:350-353).
- **SplitTable.** A record (`SplitTable.java:48`): `axis` is the network's component ids, water last; `products` is a `List<Product>`, one per product port solved, in the table's own order; find one by `product(port, index)` (`:455`); `Product.recovery` is a `double[]` over the axis (`:59`); each component's rows sum to 1 exactly (`:178-183`); `split(taken)` (`:335`) gives the last product with a share the remainder, so moles close exactly; `waterBelow` (K) only sends the outlet's energy difference to the cooling water or to the air (`:34`, `ColumnOperation.water`); it routes no material; water with no solved water condenses with the distillate (`:19-21`).
- **Inert solids, the pattern for a dissolved tag.** They wait at the inlet station with the `Span`. At the cycle every solid that arrived by its tick goes to product `BOTTOMS, 0` (`rf/ColumnOperation.java:952-959`), credited in the outlet's `Credit(tick, product, moved)`. A table with no bottoms leaves them at the inlet.

## 6. Stills and converters

- **Still.** **Accounts:** `StillUnit.head` and `venting`, both `ColumnCycle.Account`, on the world list (`rf/StillUnit.java:24`). **Credit:** the pot's VENT and SPILL boundaries (`rf/Stills.java:413-416`) go through `arrive` (`:490-509`), which divides each component by the column answer's liquid share (`StillHead.divide`, `science/plant/still/StillHead.java:149`). **Debit:** `PortAccounts.debit` on the outlet's EXCHANGE booking (`Stills.java:516-518`). **Composition:** a still's cut is the shares by component only. **Where a tag would enter and leave:** it enters at the pot's VENT/SPILL tag removals (both in `TagTransport.REMOVALS`, `:67-68`) and leaves at the outlet generator, as for a column (`Stills.java:396`).
- **Converter.** **Account:** `ConverterUnit.account`, in litres of `accountFluid` (`rf/ConverterUnit.java`). It has no composition: a forward rule's stream is `PortPlan(fill, ..., rule.toIChemE().temperature(), per.moles(litres))` (`rf/Converters.java:385`), and the generator supplies the default profile. **Reverse:** `booked` (`:412` on) turns the drain void's EXCHANGE moles into litres (`m / rho`). Its tags leave at the void (EXCHANGE -1) and are booked nowhere. **Plan 5.4:** a Forge conversion takes its tags out of the game's axis, booked as left. Today nothing books them.

## 7. The ledger

- `WorldTopologyLedger` holds the units' facts (`columns`, `stills`, `converters`, `:532-618`). It keeps no live total of the accounts. Its totals are only `constructed` and `destroyed` (`MaterialTotal(moles, energy, solidMasses, tagMasses)`, `:32`; `tagMasses` signed for a debt, `:30`). A removed column or still books its accounts' moles as destroyed (`removeColumn` `:544-551`, `removeStill` `:598-608`); neither books tags. A removed converter books nothing (`:618`).
- **Closures today.** They are summed by the tests: islands, plus the stations' accounts (`ColumnRunTest:227-229`, `:281`), plus destroyed, less constructed. `TagLedgerTest` reads island tags and the two `tagMasses` (`:261-275`, `:364-368`).
- **For the accounts' tags to join.** Each account needs its tags, the removals need to book `tagMasses` as destroyed, and a converter needs a "left" booking.

## 8. Saves

- **Column** (`rf/ColumnFacts.java:37-50`, facts): a station is port, index, device, valve, `account(moles, energy)` (`FluidFacts.account`, `rf/FluidFacts.java:399-402`), then its solids; the totals are `taken` and `produced` accounts; the last fields are schema 29's `trayFouling`, `wallLoss` and `material`. The cycle's credits log is state (`ColumnUnit.State.Credit`, `FluidFacts.java:551`, `:573`).
- **Still** (`rf/StillFacts.java:32-36`, facts): the head and venting accounts, after the stages count.
- **Converter** (`rf/ConverterFacts.java:32`, facts): `accountFluid` and `account` (litres), then the remainder before them.
- **Schema 31** (`FluidFacts.java:98-104`, unreleased) already says "the accounts' tags, a column unit's parts and a wall's salt join inside the same schema in later packages". Append points: after each station's solids; after the still's `condensed`; after the converter's `account`; after the column's `material`, for the parts.
- **Reading old saves.** A save without tag fields must read as **none stated**: the account's moles at the package's default profile, as an absent vessel `tags` reads (schema 31's rule), so that a column whose account never had tags behaves as it does today.

## 9. Tag kinds through a split

- **Kinds** (`science/solute/TagKind.java:38-42`): Carrier is PSEUDOCOMPONENTS, WATER or COMPOUNDS; TagClass is BOUND, DISSOLVED or ACID_GAS; Stranded is HEAVIEST_CUT, WATER or STAY. Stranding happens in one vessel (`TagTransport.strand`, `:252-268`): a DISSOLVED tag on a carrier with no liquid moves to the heaviest cut that carries it and holds liquid (or to the water); STAY stays; an account's debt strands as an amount. The pass solves BOUND on every phase, DISSOLVED on the liquids and ACID_GAS on the liquids where held, otherwise on the gas (`:458`, `:536`, `:1091`).
- **The catalog's tags** (`materials/solutes/*.json`): BOUND: `sulfur`, `nitrogen` and `acid` on the cuts; the six `*_account` tags on water, cuts and compounds (accounts, signed). DISSOLVED on the cuts with STAY: `asphaltenes`, `resins`, `asphaltene_cores`, `coke_fines`, `nickel`, `vanadium`. DISSOLVED on water and cuts with HEAVIEST_CUT: `salt`, `hydrolysable_chloride`, `caustic`. DISSOLVED on water with HEAVIEST_CUT: `ammonium`. ACID_GAS on water and cuts: `acid_chloride`.
- **Rule A, "product p takes `recovery[c][p]` of each (tag, carrier c)".** Exact for BOUND and for the accounts: a linear map, so a debt splits with its sign. Salt or ammonium on water goes wherever the water goes (overhead, as distillate or sour water), not to the bottoms. Acid_chloride on water goes overhead too, which is physical.
- **Rule B, "a dissolved tag takes the liquid's way: to the bottoms" (plan 5.4).** Fine for the cut-carried STAY tags (asphaltenes and the metals are heavy-cut). For salt on water the tag reaches a bottoms account where its carrier, the water, is absent. It must then strand: by `HEAVIEST_CUT` onto the bottoms' heaviest cut, the physical result (salt leaves with the residue), or onto a product with no carrier at all. Either rule needs a stranding step per product account, or a carrier remap at the split.

## 10. Design choices

1. **Account tag storage.** (a) A `TagSet` on the world list beside the moles, saved by id. (b) kg per tag only, spread by profile at the outlet. **(a)**
2. **Inlet read.** (a) `result.tagBoundaries()` EXCHANGE -1 at the void, in `booked`. (b) Rebuild from moles at the default profile. **(a)**
3. **Split law.** (a) By carrier recovery (rule A) for every class. (b) Rule A for BOUND and accounts, all DISSOLVED and ACID_GAS by class (bottoms, overhead). (c) Recoveries per tag from the V3 solve. **(b)**
4. **Stranding at a split.** (a) `TagTransport.strand` on each product account after the split. (b) Remap to the carrier's own product before the split. **(a)**
5. **Outlet supply.** (a) A `PortPlan` `TagSet` set on the generator's inventory in `ports` (the deadband keeps it). (b) A stated spec on the port device. **(a)**
6. **Outlet debit.** (a) The pass's EXCHANGE +1 at the generator, exact. (b) A share of the tags by the moles given. **(a)**
7. **Converter conversions.** (a) Book the reverse tags as destroyed `tagMasses` (plan 5.4). (b) Refuse a tagged stream. **(a)**
8. **Format.** (a) Append to schema 31 (unreleased). (b) A new schema 32. **(a)**
9. **Ledger closure.** (a) A ledger method summing the units' account tags. (b) Test-side sums only, as for moles today. **(a)**
10. **Still head.** (a) Divide the tags by the liquid share of their carrier (`StillHead.divide`). (b) By class, as for the column. **(b)**
