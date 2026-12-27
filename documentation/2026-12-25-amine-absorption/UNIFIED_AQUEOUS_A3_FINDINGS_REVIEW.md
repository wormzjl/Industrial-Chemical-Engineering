# Stage A3 read by a second reader: findings and rulings

2026-12-28. A review by reading of stage A3 (the columns on the one water chemistry), commits 7390debdd to a6388b4af on
`claude/determined-bhabha-7db0eb` against 2cfc2beba, by a subagent on a frozen checkout. Nothing was run. The author's own account is
`UNIFIED_AQUEOUS_A3_REVIEW.md` on that branch. The main thread read findings 1, 2, 4 and 6 in the code; the rulings are its own.
Paths are under `src/main/java/com/wormzjl/icheme/`.

## In short

- 10 findings: 3 that a player can reach (B), 7 minor (C), none that loses matter today. Finding 4 would lose the books' closure once 1 is cured
  alone, so the two are cured together.
- Findings 1, 2 and 4 have one cause: "is there an amine" is asked as more than nothing, not as a solvent's worth.
- Sound as read: two amines binding, ions to gases and back, strong ions to the bottoms, passing cycles, a water without a master (null plan), the
  drop of a state that no longer matches.

## Findings

| # | Sev. | Where | What is wrong | Input that shows it | Ruling |
|---|---|---|---|---|---|
| 1 | B | `science/plant/column/AbsorberColumn.java` 146-151; `SplitTable.java` 343, 358-360 | A solvent without amine has a limit of 0, but the floor `max(.., trays.loading(met.bottom()))` makes the table's limit positive where the bottoms hold amine the **gas** brought. `contact` then allows `limit x psi x amines(solvent)` = 0, so the share of gas that meets the trays is 0: the solve succeeds and every cycle sends the whole gas past the trays | Clean wash water on a gas with acid gas and more than 1e-6 of an amine in it (the gas of an amine absorber) | Fix: no limit unless the solvent is an amine solvent (the one measure below). Test: a wash of a gas with 1e-5 of amine |
| 2 | B | `science/column/v3/V3Chemistry.java` 37-39; `SolventFeed.java` 96, 108; `V3AqueousProperties.java` 169-173 | `perAmine = amines > anion`: with no anion any trace of amine makes the caustic count per mole of amine. A trace under 1e-6 of the feed is off the axis, so the caustic is then worth nothing on the trays while the bottoms' split counts it; a trace on the axis makes the cation tens of mol per mol of amine | Sour water with caustic, no chloride, amine at 1e-7 to 1e-5 of its moles (T-701's test feed holds 3e-6 mol/s) | Fix by the one measure below. Test: caustic alone beside a trace of amine |
| 3 | B | `science/plant/column/ColumnCycle.java` 315-347; `science/equipment/Condensate.java` 34 | An ejector's motive steam is split by the water row, which on water trays goes almost whole to the bottoms: steam that condenses at the top is booked into the sump with its duty. The sheet puts it in the free water. Mass and energy close; the place and the duty are wrong | A vacuum column with an ejector and a parted condensate on sour water or amine | Fix: the motive steam never enters the column. On water trays it leaves with the distillate, as the sheet has it. No refusal |
| 4 | C, A after 1 | `runtime/fluid/ColumnOperation.java` 1937 | The bound compounds are booked (`topology.converted`) only when the absorber's own solvent holds amine. Amine that the gas brought is bound in the bottoms by the table's shares without that booking | The input of 1, after its cure | Fix in the commit of 1: by the amines of all the step took |
| 5 | C | `WaterTrays.java` 46; `SolventColumn.java` 72 | On clean water the running column passes it to the bottoms (S52); the sheet throws `NO_GAS` and its block fails | A sheet with clean water, or a recycle whose first pass brings it | Fix: the sheet passes as the world does |
| 6 | C | `WaterTrays.java` 473 | `drift` is 0 where the solved water held no gas, so gas that later dissolves is seen by the general composition band alone (about 0.14 mol/kg unseen) | A wash solved on clean water whose recycle gathers ammonia | Fix: 1 where nothing was solved and something is there |
| 7 | C | `science/equipment/ColumnOperatingPoint.java` 187 | The trays' liquid of a saved design is inferred from its compounds, not from its solve: an oil design with an alcohol, water and an ionising gas reads as water, and the hold keeps it | An oil feed with an alcohol and a little carbon dioxide, water half to once the oil's mass | Fix without a saved field: a start with no standing liquid takes the heavier liquid of the feed |
| 8 | C | `SolventFeed.java` 324; `AbsorberBlockSolve.java` 109; `ColumnBlockSolve.java` 477 | An absorber whose treated gas salts is told to set a warmer condenser, which it has not; the sheet turns the same warning into "the bound gas of a product did not settle" | An overloaded absorber whose treated gas is over the salt's constant | Fix the words, on the sheet too (`en_us.json` only) |
| 9 | C | `runtime/fluid/FluidCheckpointCodec.java` 162; `testworld/HydroUnit.java` 378; `V3EditorDraft.java` 46; `network/AssemblyNetwork.java` 296; five test comments | Comments still describe a service; the first is a saved format's description | – | Reword |
| 10 | C | test `science/plant/column/ColumnTrayLiquidTest.java` | The test of a feed that turns from oil to water and back does separate solves on different designs with the standing liquid set by hand; the held contents and the books across a turn are not tested | – | Add one running rig whose feed turns to water and back, with its closure |

**The one measure (1, 2, 4).** One function says whether a liquid is an amine solvent, with one floor, and the three places read it: the absorber's
limit, the measure of the strong ions, the booking of bound compounds. The author says which floor and why (the 0.1 % of S50's ramp, or the 1e-6 under
which an amine is off the axis), and what a liquid just over it does: no jump of a result at the floor.

## Asked of the author, to answer with numbers

- `AmineColumnRunTest.ammoniaLeavesWithTheGas`: the bound for monoethanolamine went from more than 0.5 of the ammonia to the gas to 0.05 to 0.3, with
  more than 0.9 for a new methyldiethanolamine case. Which species holds the ammonia in the first case and where does it leave; was the old bound wrong?
- The six doubts the reader could not confirm: an amine just over 1e-6 switching its gases from equilibrium trays to rate efficiencies; `Run.ions`, an
  array of the world list's size kept per running column, on oil trays too (working arrays belong to the engine thread's caller); a reopened sheet with
  water between one and two times the oil choosing the other liquid; a wholly gaseous feed on the sheet without the flash at the condenser's
  temperature that a running start makes; a strong acid that comes as a molecule, not as an ion; a sheet or template with the old `service` key read
  as parted with no word.

## Tests removed in the range, and what took over

| Removed | Took over | Not carried over by name |
|---|---|---|
| `AmineLawTest` (13) | `AqueousLawTest`: 108 printed states at 1e-11, monotony, smoothness | Each species' value (now two pressures, pH, ionic strength); extrapolation outside the temperature range |
| `SourWaterLawTest` (11) | `AqueousLawTest.sourWaterStaysNearEdwards`, the smoothness test, `SourWaterSpeciationTest` | An anion drives sulfide out and a cation ammonia, as a test of the law (partly in `WaterTraysTest`) |
| `BoundGasTest` (6) | `WaterTraysTest`, `AqueousLawTest` | Nothing that matters |
| `SolventServiceTest` (4), `SourWaterServiceTest` (9) | `WaterTraysTest` | Refusals whose rule is gone |
| `ColumnServiceTest` | `ColumnPointTest` (renamed); `ColumnTrayLiquidTest` (new) | – |

Ruling: the two "not carried over" lines of the laws come back as cases of `AqueousLawTest` (each species at three states; one state outside the
temperature range with its notice; an anion and a cation alone).

## Not read by the reviewer

`testworld/*` beyond the `service` / `condensate` key of the five cases; the code guide's and the tutorial's text; the bodies of the GUI tests; the
other four languages; `tools/`; the merge e6fef3f10.
