# The sour water stripper as a player's column. Build plan

2026-12-26, on `4b9f13780`. The parent accepted it the same day (section 7). W-a to W-h are built and run (section 8). Paths are under `src/main/java/com/wormzjl/icheme/`. A statement about the code is **read**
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
| Bisulfide in the network (W1) | merged after the first runs. The code below reads the ionisation records and names no ion: it needed no change |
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
- Heat at the sump: a kettle, one row of live steam into the sump, or both. The steam's water leaves with the bottoms.
- Refused, each with its reason: side draws, a steam ejector (a vacuum pump stands), steam on a tray, no heat at the sump.
- An off gas so cold that its salt falls out is a notice (section 3).
- A reboiler that does not boil the water passes the feed to the bottoms, heated, as a regenerator does.

## 3. The rules

**The inlet.** For each acid or base record of the catalog that is not strong, the ions of what the cycle takes of the feed
station become their compound: `n = kg / molar mass`. The energy added is `n · e`, `e` the molecule's own enthalpy dissolved in the solved feed, which the solve
gives. So the conversion does not move the feed's temperature, by the network's rule that an ion carries no enthalpy (`SoluteExchange`, step 8). A column
without a table has taken nothing and converts nothing. What the cycle leaves in the station keeps its ions.

**The strong ions.** Chloride and caustic stay tags and go down with the water (`SolventService.salts`, as in amine service). They
reach the solve as moles of charge per kg of the feed's water. Each has a band of its own for a new solve, as the amine's strong acid has.

To the trays' law they stand in all the water that leaves the sump, live steam's too: 0.10 mol per kg of feed is 0.088 with 77 mol/s of steam.

**The products.** The off gas leaves as molecules. In the bottoms the gases ionise again: the solve reads the bottoms' split once and the
table keeps the ionised share of each gas until the next solve. The cycle takes that share out of the bottoms as moles, at the
molecule's enthalpy dissolved in them, which leaves the water's temperature as it was, and writes the tag on its water. The sheet takes the same price from the same table. A cycle that passes the feed unsplit gives back exactly the ions it took, at the energy it took them.

**Which law splits the bottoms.** The network's records (`Speciation`), not `SourWaterLaw`: a stream must not change when it enters the next
vessel at its own temperature. The trays keep `SourWaterLaw`. **So at the sump, and there alone, the two laws meet, and they differ by 7 to 13 % in
fugacity** (W1): the gas over the bottoms as a drum reads it is that far from the gas the last tray saw. `SourWaterLaw` also makes bicarbonate, carbamate and sulfide,
which no tag carries. The totals are the same either way.

**The mass, and where the proton stands.** An ion's tag is kilograms of its *atom*: nitrogen for ammonium, chlorine for chloride, sulfur for
bisulfide. So a kilogram of ammonium tag is 1.216 kg of ammonia, and no mass closes on the tags' own kilograms. Counted by moles at its
*compound's* molar mass, every ion is the whole neutral compound it came from or becomes. The proton that ammonia took is then never ammonia's: it
stands with the acid that gave it.

| In the water | Counted as | kg per mol |
|---|---|---|
| ammonium and chloride | NH3 + HCl | .01703 + .03646 = .05349, the weight of NH4Cl |
| ammonium and bisulfide | NH3 + H2S | .01703 + .03408 = .05111, the weight of NH4HS |

With chloride the proton stands in the chloride tag, as hydrogen chloride, on both sides of the column: chloride never turns into a compound here,
so ammonium that becomes ammonia in the inlet adds .01703 kg per mole and none of it is the proton. Caustic counts whole. The totals of a unit
never hold the strong ions. What it has taken counts the feed's weak ions as their compounds; what it has produced is after the bottoms' ions left the
compounds, so the two differ by those ions, which the ledger books as converted. `SourWaterColumnRunTest` holds the mass at each station and over the ledger so counted.

**Live steam.** The sump's steam row is the one a hydrocarbon column has. The request keeps it as a row; the solve reads it as a process feed of
water at the sump (`V3ColumnInput.withSteamOnAxis`), for on this axis water is a compound like any other. The table holds the steam's water in the
bottoms' and the off gas's rows. A sump under its boiling point condenses the steam it is given, up to that point, and leaves the rest in its line: a column on
steam alone warms its feed as one on a kettle does. In the cycle each mole of condensed steam counts at the boiling sump's own enthalpy per mole. That is
exact at the solved state and off by the sump's share of dissolved gas, about 1 % of the condensate's heat, away from it.

**The off gas's salt.** Under `p(NH3) p(H2S) = K` ammonium bisulfide (also called hydrosulfide) falls out of the gas. K: `log10 (K / atm²) = 14.82 - 4705 K / T`, J. S. Lewis,
*The clouds of Jupiter and the NH3-H2O and NH3-H2S systems*, Icarus 10 (1969), read as printed in equation 30 of Li, Ingersoll and Oyafuso (arXiv:1801.05529).
Moeckel et al. (arXiv:2209.03513, CC BY 4.0, equation 15) print 14.83 and 4715 for it, also base 10; a third paper (arXiv:2509.04034, equation 11) prints
the numbers of the first as a natural logarithm. Base 10 is the right one: its slope is 90 kJ per mole of solid, two gases' worth; a natural one's 39.

Run on the reference's off gas (all of the feed's gases, 3 mol of ammonia to 2 of hydrogen sulfide, at 1.6 bar with the water of its own temperature):

| Top, bar | Ammonia to hydrogen sulfide | Salts under, °C |
|---|---|---|
| 1.3 | 3 : 2 | 35.1 |
| **1.6** | **3 : 2** | **38.8** |
| 1.6 | 5 : 1 | 34.2 |
| 3.0 | 3 : 2 | 50.6 |

My guessed 50 °C was wrong by 11 K. The second and third papers state the constant for 180 to 300 K (Carlson et al. 1987): at 312 K it is used **12 K past
its range**. I found no readable table of the measured pressures (Isambert 1881, Magnusson 1907) to check it there.

**Closure.** Per gas: compound plus ions taken equals compound plus ions given. Both conversions are booked in the ledger
(`converted`), as the receiver's are today.

## 4. The code

`SolventFeed`, `SplitTable.Solvent`, `SolventColumn` and the cycle read a `SolventService`, which knows one amine. What they ask of it becomes the
interface **`AqueousService`** (water's place, apparent moles, what is solvent, the products' binding, the chemistry of a request).
`SolventService` implements it unchanged and **`SourWaterService`** beside it. No `if (service == ...)` in the solve or the cycle.

| Step | Files | What |
|---|---|---|
| W-a | `ColumnService`, `SourWaterService` (new), `ColumnDesign`, `ColumnOperatingPoint`, `Setpoints` | The constant; its chemistry, its refusals; the feed's ions to moles and the bottoms' ions as pure functions |
| W-b | `AqueousService` (new), `SolventService`, `SolventFeed`, `SplitTable.Solvent`, `ColumnSolve`, `SolventColumn` | The solve and its table: per ionisation record the share that is an ion in the bottoms and the molecule's enthalpy dissolved in the feed and in the bottoms; both charges |
| W-c | `ColumnOperation` | The inlet's conversion, the bottoms' ions, the charges' bands, the start |
| W-d | `FluidFacts`, `ColumnWire`, `ColumnDesignTags`, `FORMATS.md` | The table's optional state; the request's charges |
| W-e | `ColumnDoor`, `ColumnBlockSolve`, `SheetTags`, `SheetCompounds`, `ColumnSizing` | The sheet: the same service, the same two conversions, Size all with the factor 0.60 |
| W-f | `ColumnDoors`, `CalculatorColumn`, `SelectionColumn`, `ColumnGlass`, `V3ClientPresets`, `en_us.json` | The third position of the service, its texts; ammonia and sulfide of the bottoms in mg/kg |
| W-g | `V3ColumnInput`, `ColumnService`, `ColumnDesign`, `ColumnOperatingPoint`, `SolventFeed`, `ColumnSolve`, `SolventColumn`, `ColumnCycle`, `ColumnOperation`, `ColumnDoor`, `ColumnBlockSolve`, `ColumnSizing`, `ColumnDoors`, `CalculatorColumn`, `en_us.json` | Live steam into the sump (Q1), and the salt's notice (Q4) |
| W-h | tests; `column-operation.md`, `column-run.md`, `simulator-units.md`, this folder | |

## 5. Formats

| Format | Change | Number |
|---|---|---|
| Shape | a third name of the column's service | 22, as reserved |
| State | the table's solvent: the cation and one entry per weak acid's or base's record (its compound, the ionised share, the two dissolved enthalpies); absent for an amine | 59, as reserved. State only: a mismatch asks one solve |
| Wire | the request: a flag and two doubles | icheme-51, as reserved |
| Facts | none. The inlet's conversion moves tags to moles of the same station | 37 |

## 6. Tests

- `SourWaterServiceTest`: ions to moles and back close per gas; chloride and caustic to charges; each refusal.
- `ColumnSolveSourWaterTest`: the reference as the network carries it, with ammonium in tags, solves to the model's bottoms; the bottoms' shares are the network's law; heat closes.
- `SourWaterColumnRunTest`: the running column. Ammonia, sulfide, water, chloride and energy close over inlets, products and ledger, and the mass at each station; the same on live steam, and on too little of it to boil; a feed whose ammonia arrives half as ions gives the products of one that arrives as molecules; a passed cycle gives back its ions; the duty moves the bottoms' ammonia; a refused solve is asked again as the chloride moves, and once only while it stands; a steam line that empties is named; caustic frees the chloride's ammonia.
- `SourWaterColumnRunTest.theSheetAndTheRunningColumnGiveOneAnswer`: the sheet and the running column agree on one feed with ions and chloride, down to the bottoms' temperature, their ammonium and the corrosion rate at the feed nozzle. `FlowsheetSourWaterTest` holds the sheet to the model's numbers.
- With W1 merged: the same with bisulfide, by the same tests, whose feeds are speciated by the network.
- Moved references expected: none. Every hydrocarbon and amine table keeps its values to the bit: beside the tests, 12 regenerators' tables and 72 of their cycles are compared as bits with the build of `767c314e8`. One that moves goes to the parent before anything else.

## 7. Decisions

Accepted by the parent on 2026-12-26, all four as picked, Q4 on the condition that its temperature comes from a sourced constant.

| | Question | Decided |
|---|---|---|
| Q1 | Kettle, live steam, or both? | **Both.** One steam row, into the sump, which the solve gives the model as a feed of water. It needs W-g only. In amine service it stays refused: it thins a circulating solvent, and no purge is there to hold the balance |
| Q2 | The law that splits the bottoms | **The network's** (section 3) |
| Q3 | The side products: a drawn ammonia water (finite reflux) | **Not offered.** The model solves it; the player gets one off gas, as in the treating plan |
| Q4 | The off gas below the condenser's salt point: ammonium bisulfide falls out as a solid under about 50 °C at these pressures (*reasoned*) | **A notice, no deposit**, from the constant of section 3: 38.8 °C for the reference, not 50. The default stands at 85 °C. A deposit is `ammonium_chloride`'s way and a package of its own |

## 8. Measured (2026-12-26)

Ammonia in all its forms and hydrogen sulfide in the bottoms, mg per kg of their water. Table: section 2. Solve: one solve on the network's feed. Running: the column in a plant.

| Heat | Ammonia, table | Solve | Running | Hydrogen sulfide, table | Solve |
|---|---|---|---|---|---|
| 2.5 MW | 573 | 572.7 | 571.1 | 68 | 68.06 |
| 3.0 MW | 155 | 154.9 | 154.9 | 15 | 14.73 |
| 3.5 MW | 47 | 46.8 | | 2.9 | 2.86 |
| 77 mol/s of live steam, no kettle | 96 | within 5 | 97.2 | | |
| 3.0 MW, 0.10 mol/kg of chloride | | | 1904.8 | | |
| The same with a third of the ammonia arriving as ammonium | | | 1904.8 | | |
| 77 mol/s of live steam, 0.10 mol/kg of chloride | | 0.0900 mol/kg over 0.0878 of chloride | 1531.6 | | |

- Mass at the inlets, at the products, between the two and over the ledger, every compound and the energy hold within the tests' 1e-9 of what came in (the printed mass, moles and energy within 1e-14), on a kettle, on live steam, and while the column passes its feed.
- A steady column asks one solve, two with chloride in its feed (its first is of the design's water), and none after.
- 16 regenerators, four of them unboiled, and 96 of their cycles are the same bits as in the build of `767c314e8`.
- **With bisulfide** (the batch branch merged): 0.19 of the feed's 0.20 mol/kg of hydrogen sulfide arrives as bisulfide beside as much ammonium. The bottoms hold 14.73 mg/kg of
  hydrogen sulfide and 154.9 of ammonia, the same as of a feed of molecules; 97.5 % of that sulfide and 6.8 % of the ammonia leave as ions (0 and 3.9 % without the record). Every number of the table stays.
- **Found by the runs:** the solve gave the trays the chloride per kg of feed water while live steam thinned it, so 0.088 mol/kg of chloride held 0.102 of ammonia. Corrected; now 0.090.

**Left in the column model: simplification S36** (`AMINE_ABSORPTION_PLAN.md`, section 6; accepted as built, open to the owner's veto). Its trays hold a strong ion at one molality, the sump's, while the water on them is about 11 % more than in a kettle's sump. So with a kettle
the model frees ammonium in the sump that chloride should hold: at 0.10 mol/kg of chloride the free ammonia of the bottoms reads 0.011 mol/kg, on
steam alone, where the two waters are alike, 0.002. The review's tray balance puts the excess at 157 mg/kg of 1,920 at 0.10 mol/kg of chloride, 78 of 990 at 0.05 and
16 of 246 at 0.01; more duty does not remove it. The bottoms read less clean than they are.

## 9. After the review

The fixes of `SOUR_WATER_SERVICE_REVIEW.md` by the rulings in the batch plan's section 4, in the code since 2026-12-26. They were compiled with `javac` and their classes run
without Gradle; the Gradle run is due.

- **F1.** `ColumnOperation.Asked` is the state a solve was asked of: the reference, the compounds held, and `Beside`, the two charges and the foam's system factor. One method, `same`,
  tells a refused state, a settled one and rule A's from another; it and the table in force share `drifted`. **What a player sees change:** a stripper whose first solve, of the design's
  water, was refused for too little heat is asked again once its feed's chloride or caustic is read. At 0.20 MW on 0.10 mol/kg of chloride it now runs, as a flash with 5,101 of 5,109 mg/kg of ammonia
  left, where it passed its feed for good. An amine column is asked again in the same way.
- **F2.** The service words what does not boil ("the heat in the sump does not boil the water") and what a departure is a share of. A passing cycle names each set steam that did not come, by rule B,
  in every service; rule A never cuts one. The solve's own refusal names live steam, the reboiler, both or neither, and says water, not solvent.
- **F3.** The nozzle takes the feed's moles without the ions' and its tags with them. Sheet and running column give 0.0340 mm/year both, at the port's 1.6 bar.
- **F4.** `SplitTable.perFeed` adds the reference's steam ratios to the water. 16 regenerators and 96 cycles keep their bits against `767c314e8`.
- **R2.** A feed holds gas where one of the two stands over `DriftBands.NEW_COMPONENT`. **R3.** Both last starts say "The last start ran out of time; a changed set point tries again" before the known failure.
- **N1.** The draws' refusal, live steam, the foam, the salt and whether there are ions are the service's. **N2, N7.** `Solvent.Ions` holds one entry per record, with both enthalpies.
  **N5.** At a 30 °C condenser the solve and the sheet warn, with the off gas's temperature and the salt's point, 40 °C for that drier gas.

Chloride and as much caustic, 0.10 mol/kg each, leave 186 mg/kg of ammonia at 3 MW where water without them has 155: the law's activity of the salt, not a defect.
