# The sour water stripper as a player's column. Build plan

2026-12-26, on `4b9f13780`. W-a to W-f and W-h are written (`b11eb6784` to `3e440bca1`), not compiled, not run; W-g waits for Q1. Paths are under `src/main/java/com/wormzjl/icheme/`. A statement about the code is **read**
unless marked. *Reasoned*: not checked by a run. *Pick*: my proposal.

## 0. What decides the package

1. **It is a third constant of `ColumnService`, `SOUR_WATER`.** The column is a regenerator in every other way: one feed, a condenser that
   returns all it condenses, off gas and bottoms. No new block, model, port, valve or blueprint.
2. **The one new thing is where the gas stands.** An amine's gas arrives in bound compounds, which are moles. A sour water's arrives as
   ions, which are tags without moles. The column must take them back into moles before its trays, or it splits 2 % of the sulfide it is given.
3. **That happens in the inlet's account.** Each cycle turns the ions that arrived into their gas there, booked as a conversion. Everything
   behind it (the step, the drift bands, the solve, the closure of the condenser) then reads apparent moles, as the column model does.
4. **No format number.** The service is a name in shape fields 22, the table's new values are optional state in 59, and the
   request's two charges take a free flag of icheme-51.

## 1. What exists

| Piece | State |
|---|---|
| Column model: `V3Chemistry.sourWater(anion, cation)`, `V3SourWaterProperties`, `V3AqueousRoute` | built, tested; 1,447 of the 1,458 strippers of its sweep solve, the rest are infeasible or at the edge |
| `SourWaterLaw` (Edwards 1978) on the trays | built, tested |
| Live steam as a feed at the sump | the model solves it: 77 mol/s in place of 3 MW, 96 mg/kg of ammonia. The plant refuses steam with water on the axis |
| Ammonium and chloride in the network, `TopSplit` | on main |
| Bisulfide in the network (W1) | on `claude/amine-column-plant`, not in this branch. Without it a sour water holds its sulfide as molecules here; the code below reads the ionisation records and names no ion, so it needs no change after the merge |
| System factor 0.60, whatever the water holds | `FoamingLaw.SOUR_WATER_STRIPPER_DESIGN`, `V3Foaming.systemFactor` |

## 2. What the player gets

Expected, for the reference of the model (10 kg/s at 95 °C, 0.30 mol/kg of ammonia, 0.20 of hydrogen sulfide, ten trays, 1.6 bar, condenser at 85 °C):

| Duty, MW | Steam, kg per m³ | Ammonia in the bottoms, mg/kg | Hydrogen sulfide, mg/kg |
|---|---|---|---|
| 2.5 | 116 | 573 | 68 |
| 3.0 | 139 | 155 | 15 |
| 3.5 | 162 | 47 | 2.9 |

0.01 mol/kg of chloride keeps 170 mg/kg of ammonia whatever the duty; as much caustic sets it free. The three hydroprocessing units' water,
7.7 kg/s together, asks about 2.3 MW and a shell of 1.5 to 2 m (*reasoned*, by scale).

- The calculator, the sheet's column and the constructor offer a third service, **Sour water**. Set points: feed rate, condenser temperature, reboiler duty.
- The feed must hold water, and ammonia or hydrogen sulfide in it, free or as ions. Otherwise the column says which is missing.
- Refused, each with its reason, as in amine service: side draws, a steam ejector (a vacuum pump stands), no heat at the sump.
- A reboiler that does not boil the water passes the feed to the bottoms, heated, as a regenerator does.

## 3. The rules

**The inlet.** For each acid or base record of the catalog that is not strong, the ions of what the cycle takes of the feed
station become their compound: `n = kg / molar mass`. The energy added is `n · e`, `e` the molecule's own enthalpy dissolved in the solved feed, which the solve
gives. So the conversion does not move the feed's temperature, by the network's rule that an ion carries no enthalpy (`SoluteExchange`, step 8). A column
without a table has taken nothing and converts nothing. What the cycle leaves in the station keeps its ions.

**The strong ions.** Chloride and caustic stay tags and go down with the water (`SolventService.salts`, as in amine service). They
reach the solve as moles of charge per kg of the feed's water. Each has a band of its own for a new solve, as the amine's strong acid has.

**The products.** The off gas leaves as molecules. In the bottoms the gases ionise again: the solve reads the bottoms' split once and the
table keeps the ionised share of each gas until the next solve. The cycle takes that share out of the bottoms as moles, at the bottoms'
own price, and writes the tag on its water. A cycle that passes the feed unsplit gives back exactly the ions it took, at the energy it took them.

**Which law splits the bottoms.** *Pick*: the network's records (`Speciation`), not `SourWaterLaw`. The two differ by 7 to 13 % in fugacity (W1). With the
network's law a bottoms that enters a drum at its own temperature changes nothing there. `SourWaterLaw` also makes bicarbonate, carbamate and sulfide,
which no tag carries. The trays keep `SourWaterLaw`. The totals are the same either way.

**Closure.** Per gas: compound plus ions taken equals compound plus ions given. Both conversions are booked in the ledger
(`converted`), as the receiver's are today.

## 4. The code

`SolventFeed`, `SplitTable.Solvent`, `SolventColumn` and the cycle read a `SolventService`, which knows one amine. What they ask of it becomes the
interface **`AqueousService`** (water's place, apparent moles, what is solvent, the products' binding, the chemistry of a request).
`SolventService` implements it unchanged and **`SourWaterService`** beside it. No `if (service == ...)` in the solve or the cycle.

| Step | Files | What |
|---|---|---|
| W-a | `ColumnService`, `SourWaterService` (new), `ColumnDesign`, `ColumnOperatingPoint`, `Setpoints` | The constant; its chemistry, its refusals; the feed's ions to moles and the bottoms' ions as pure functions |
| W-b | `AqueousService` (new), `SolventService`, `SolventFeed`, `SplitTable.Solvent`, `ColumnSolve`, `SolventColumn` | The solve and its table: ionised shares per product, the dissolved molecules' enthalpy, both charges |
| W-c | `ColumnOperation` | The inlet's conversion, the bottoms' ions, the charges' bands, the start |
| W-d | `FluidFacts`, `ColumnWire`, `ColumnDesignTags`, `FORMATS.md` | The table's optional state; the request's charges |
| W-e | `ColumnDoor`, `ColumnBlockSolve`, `SheetTags`, `SheetCompounds`, `ColumnSizing` | The sheet: the same service, the same two conversions, Size all with the factor 0.60 |
| W-f | `ColumnDoors`, `CalculatorColumn`, `SelectionColumn`, `ColumnGlass`, `V3ClientPresets`, `en_us.json` | The third position of the service, its texts; ammonia and sulfide of the bottoms in mg/kg |
| W-g | `ColumnDesign`, `ColumnSolve`, `ColumnBlockSolve`, `V3ColumnInput` | Live steam (Q1) |
| W-h | tests; `column-operation.md`, `column-run.md`, `simulator-units.md`, this folder | |

## 5. Formats

| Format | Change | Number |
|---|---|---|
| Shape | a third name of the column's service | 22, as reserved |
| State | the table's solvent: ionised shares, dissolved enthalpies, the cation; absent for an amine | 59, as reserved. State only: a mismatch asks one solve |
| Wire | the request: a flag and two doubles | icheme-51, as reserved |
| Facts | none. The inlet's conversion moves tags to moles of the same station | 37 |

## 6. Tests

- `SourWaterServiceTest`: ions to moles and back close per gas; chloride and caustic to charges; each refusal.
- `ColumnSolveSourWaterTest`: the reference as the network carries it, with ammonium in tags, solves to the model's bottoms; the bottoms' shares are the network's law; heat closes.
- `SourWaterColumnRunTest`: the running column. Ammonia, sulfide, water, chloride and energy close over inlets, products and ledger; a feed whose ammonia arrives half as ions gives the products of one that arrives as molecules; a passed cycle gives back its ions; the duty moves the bottoms' ammonia.
- `ColumnBlockSolveTest`: the sheet and the running column agree on the same feed.
- With W1 merged: the same with bisulfide, by the same tests, whose feeds are speciated by the network.
- Moved references expected: none. Every hydrocarbon and amine table keeps its values to the bit.

## 7. Decisions

| | Question | Pick |
|---|---|---|
| Q1 | Kettle, live steam, or both? | **Both.** One steam row, into the sump, which the solve gives the model as a feed of water. It needs W-g only. In amine service it stays refused: it thins a circulating solvent, and no purge is there to hold the balance |
| Q2 | The law that splits the bottoms | **The network's** (section 3) |
| Q3 | The side products: a drawn ammonia water (finite reflux) | **Not offered.** The model solves it; the player gets one off gas, as in the treating plan |
| Q4 | The off gas below the condenser's salt point: ammonium bisulfide falls out as a solid under about 50 °C at these pressures (*reasoned*) | **A notice at the condenser temperature, no deposit.** The default stands at 85 °C. A deposit is `ammonium_chloride`'s way and a package of its own |

Q1 holds W-g alone. Q2 is one method. Q3 and Q4 add nothing to the other steps. W-a to W-f start now.
