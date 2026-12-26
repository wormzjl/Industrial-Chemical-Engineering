# Stage A2: one closure for a vessel's water chemistry (design, before code)

2026-12-26. Answers the seven points of A2's step 0 for `UNIFIED_AQUEOUS_MODEL_PLAN.md`. **[R]** read in the code at 5b1a359da, **[M]** measured by direct calls, **[D]** design, reasoned and not built.
`F` is a gas's fugacity per mole of its molecule over all phases (Pa/mol), `W` the free water (kg), `H` its Henry constant. A *home* is where a master's ionised part stands: a tag, or a bound compound.

## 1. The closure of one vessel
1. **[D]** Totals per master: the molecule, its tag's kg over its molar mass, its bound compounds. A total below 0 (a debt) enters the law as 0; its compound is set to 0 and the tag keeps the debt, as `speciate` does today **[R]**.
2. **[D]** First solve at the vessel's T, `F` from its state. Capacity per master: `H/(F W)` for a gas, `101325/(F W)` for hydrogen chloride, all in the water for an amine (`AqueousPlan.capacity`).
3. **[D]** Nothing past its floor: end, with 1 solve and no flash. The floor is today's **[R]**: 1e-9 where only tags move, 1e-6 for every home where a bound compound does. All homes move together or none.
4. **[D]** **No bound compound moves**: as `speciate` ends **[R]**. Flash at T and P on the new amounts; where a compound moved more than 1 % of its total, one more solve with `F` of that flash, and one more flash. T stays.
5. **[D]** **A bound compound moves**: what is iterated is the end temperature T' at kept internal energy, `T' = T + sum q_g d_g(T')/C`, by the secant of today's `exchanged` **[R]**, `F` held at the start state's. Each trial is one law solve for all homes.
   The trial's tag amounts carry no heat into this sum: their energy is booked by its own rule (2). What `F` moves meanwhile is taken by the next interval's start, as for the bound gas today.
6. **[D]** One closing equilibrium on the end amounts (`InventoryEquilibrium.solve`, at the inventory's energy plus the tags' part), in place of today's one per part.

| Per vessel, at most | Law solves | Flashes at T and P | Closing equilibria |
|---|---|---|---|
| No move | 1 | 0 | 0 |
| Tags only | 2 | 3, as today **[R]** | 1, rigid vessels only |
| `m` bound compounds move | 1 + 30 | 3 + m: before, at T + 1, after the tags, one per bound compound | 1 |
| Today, both parts, one amine and two gases **[R]** | 2, and up to 31 balances of many solves each | 3 + 4 | 2 |

The balances of today solve the law once per step of a root in each gas; the vessel link does it in one solve **[M]** (A1's tests: within 1.4e-14 of the tray link).

## 2. The booking
- **[D]** One solve, two `SOLUTE` transfers at the vessel, each only where it moves something: *tags* (molecule to tag) with the difference of internal energy of two flashes at the vessel's T and P; *bound* (molecule and free amine to bound compound) with 0 J, the compound's enthalpy holding the heat. Both rules are today's **[R]**.
- **[D]** Order: tags, then bound. Where the amine gives gas back that the tags take up, bound goes first, so that no amount between the two is below 0; the tags' energy is read on the amounts it leaves.
- **[D]** `Exchanged` holds a list of transfers and one node. No state is closed between them.
- **`IslandCertificate`: no change [R]**: lines 172 and 584 read `SOLUTE` by kind, solids and node.
- **`TagTransport` changes [R]**: carbon dioxide has an account already (`carbon_dioxide_account`), and gets an ion tag. Two faults follow in lines 555 to 574:
  a tag transfer of carbon dioxide is taken for an account's and throws "settles nothing"; an account's transfer is also given to `exchange`, which would book it on `bicarbonate`.
  **[D]** A transfer is the account's where it is the node's first and `SoluteExchange.settles` answers on the start stock, which is exactly when the exchange made that part, on the same numbers. Such a transfer goes to `account` alone; every other to `exchange`.

## 3. The trigger and `pending`
- **[D]** Solve where there is free water and one of: a home that is not 0; a base and an acid (by the sign of the proton in the records, an amine is a base); a strong ion with any master; hydrogen chloride. Water with one weak gas alone is not solved, as today **[R]**.
- **[D]** No free water: every tag goes back to its compound; bound gas stays bound. Both as today **[R]**.
- **[D]** `pending` stays on amounts, with no solve and no flash (a certificate asks on the server thread **[R]**): today's tests of a tag off the water or without water, and for every weak gas beside a base: all molecule, or all in its homes, above 1e-6 of the base.
- **[D]** It skips a vessel whose homes hold above 100 mol of ions per kg of water: the law gives it no answer, and its island must be able to rest.

## 4. What `IslandSets` takes from the records
- **[D]** `ions`, `salts`: the compound of the master whose `ion_tag` is held, in place of `Reaction.Ionisation.volatileId`. `boundGas`: amine, gas and bound compound from the masters' records, in place of `BoundGasPlan.AMINES`; read on the whole set, to a fixed point. `accounts` and `cracking` stay.
- **[R]** The same lists stand in `Reactions.ions` (551) and `TagModel.accountsOf` (249); both follow.
- **[D]** A list that lacks a bound compound its amine and gas can make is not solved until the island has grown.

## 5. No answer, little water, debts
- **[D]** No answer (not converged, or above 100 mol of ions per kg of water): the vessel keeps its split until the next start, counted in `boundGasSkips`; it is never held. The ions are counted, not the totals: hydrogen chloride over a film of water stands mostly in the gas.
- **[D]** This takes the place of `MAXIMUM_GAS_MOLALITY` (the same 100, on one gas) and of `MINIMUM_WATER_FRACTION`, which the network then does not read; the columns do until A3 **[R]**. `FluidThermodynamics:444`'s notice reads the ions' molality.
- **[M]** The law converges past 100: to about 140 mol/kg of ammonium or amine chloride, and hydrogen chloride over a film of water to 12 mol/kg.

## 6. Queries the callers need, and what A1 lacks
- **[D]** On `AqueousPlan`: per master its compound, tag, molar mass, strong or weak, base or acid; whether a list lacks a home; the trigger's test on amounts; water's index. A1 has the first two and `bound(gas, amine)` **[R]**.
- **[R]** 20 main files outside `science/solute` and `SoluteExchange` name `Speciation`, `SpeciationPlan`, `BoundGasPlan`, `TopSplit` or `Reaction.Ionisation`. Those of the network and the sheets move in A2. The columns' own (`AqueousService`, `SourWaterService`, `SolventFeed`, `SolventFoaming`, `ColumnPartsInput`) keep their classes until A3, so
  `SpeciationPlan`, `BoundGasPlan` and `Reaction.Ionisation` can go in A2 only where these five read the queries above. **[D]** They do: the change is the reader, not their law.
- **[R]** Corrosion and soil (`CorrosionDigest`, `CorrosionStandard`, `StockDigest`, `SoilWater`) keep `Speciation.acidSidePh` until A4.
- **[M]** The pH is on activity: +0.08 at an ionic strength of 0.1, +0.13 at 1. A moved reference.

## 7. A sheet's drum and a column's receiver
- **[R]** A sheet moves only tags today (`SheetTags.speciate`), never bound gas. **[D]** It calls the same closure with two functions of its own: the closing state (kept enthalpy at the stream's pressure, where the world keeps internal energy in its wall) and the energy it reads (enthalpy).
  The mass and enthalpy that become tags still leave on `report.leaves`; bound gas is a compound and leaves nothing.
- **[D]** `TopSplit` solves the same law with the vessel link on the receiver's phases. Per product, an ion goes to its tag on the sour water; gas bound to an amine to its bound compound there. Its rule for a weak acid that the products hold (hydrogen sulfide **[R]**) holds for carbon dioxide too.

## 8. Tests
- **Rewritten with their class:** `SpeciationTest`, `SourWaterSpeciationTest`, `BoundGas*` of the network, the ionisation part of `MaterialReactionTest`.
- **Numbers or counts move** (chosen by search, not each opened): `SoluteExchangeTest`, `BoundGasExchangeTest`, `SaltExchangeTest`, `BoundGasIslandTest`, `SheetSpeciationTest`, `TopSplitTest`, `ColumnTagsTest`, `TagLedgerTest`, `CertifiedReactionsTest`, `SourWaterServiceTest`, `ColumnSolveSourWaterTest`, `SourWaterColumnRunTest`,
  `FlowsheetSourWaterTest`, `FlowsheetAmineColumnTest`, `DesalterUnitTest`, `HydroCrackerUnitTest`, `TreatingUnitTest`.
- **Records or the tag axis:** `MaterialSoluteTest`, `AmineRecordsTest`, `RefineryImportTest`, `FluidCheckpointCodecTest`.
- **Left out of `select`, by name:** the four `FluidFactsCompatTest` methods, `FluidCheckpointStoreTest.tenThousandIslandsSaveAndLoadThroughTheIndex`, `ColumnSolveTest.aSavedPointOnARemovedPackageStarts`.
- **New [D]:** a vessel with MDEA, ammonia, both gases and chloride (one pH, every element closes, the amine's gas falls as ammonia rises); repeated starts of it end at no move within 3; an account and a tag transfer of carbon dioxide at one node, in one interval; a sheet's drum against the world's vessel at one T and P; a vessel past 100 mol/kg rests.
## 9. Ammonia's Henry record (built before the rest, S38) [M]
`chemsep_ammonia.json` holds `henry_in_water` in Edwards' form (`molal_series`), the coefficients of the law's `ammonia_henry`; a test holds the two equal. Of ammonia's 61 pairs only water's changes: k −0.276 to −0.257 at 25 °C and −0.249 at 100 °C. The cubic's fugacity over `H m`, before and now:

| mol/kg | 0 | 1 | 3 | 5 |
|---|---|---|---|---|
| 40 °C | 0.722, now 1.016 | 0.793, now 1.099 | 0.938, now 1.265 | 1.083, now **1.427** |
| 110 °C | 0.723, now 0.998 | 0.764, now 1.039 | 0.841, now 1.114 | 0.912, now **1.181** |

Above the plan's 10 % at 5 mol/kg. Edwards' own term for ammonia with itself, which the law leaves out (S44), is 1.142 and 1.063 of it at 5 mol/kg. One constant k cannot meet both ends. A local-composition cell for this pair (alpha 0.1, two energies at 25 and 100 °C) holds 0.96 to 1.05 of `H m` from 0 to 5 mol/kg at 40 and 110 °C, and 1.27 and 1.06 at 10; its hot vapour is not checked.

## 10. To rule
- Ammonia above 1 mol/kg of molecule: the record as it is, or the cell.
- The order "bound first where the amine gives back" (2), and one closing equilibrium for both transfers (1.6). Neither changes a steady state; they decide what one interval books.
