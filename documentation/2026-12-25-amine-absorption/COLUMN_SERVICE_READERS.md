# Who reads a column's service, at f62ad5099 (2026-12-26)

By a search of src/main for the service's types, accessors and texts, and a read of the matched lines. Not every file was read whole.
Paths are under `src/main/java/com/wormzjl/icheme/`. "null test" = `chemistry() == null` or `solvent() == null`, which stands for "hydrocarbon".
Left out: `EquipmentShape.Service` (a kettle's) and the line sizing's `Service`, which are other things.

## 1. Readers

### The types
- `science/equipment/ColumnService` : the enum (HYDROCARBON, AMINE, SOUR_WATER); `of` :28, `returnsCondensate` :37, `refusesEjector` :45, `absorbs`, `refusal` :56-65, `chemistry` :74-85, `reflux` :92, `beyond` :98-112
- `science/equipment/Overhead` :16-17 : RETURNS_ALL for a service with a chemistry
- `science/column/v3/V3Chemistry` :19-90 : `kind()`, `amineId`, `strongAnionPerAmine`, `SourWater`, `AMINES`, `components()`, `requireAxis`
- `science/plant/column/AqueousService` :32-129 (factories :32, :37, :42 choose by amineId or kind), `SolventService`, `SourWaterService`

### Solve: V3 core (`science/column/v3/`)
- `thermo/V3ColumnProperties` :22-25 : picks the property model by null test and kind
- `thermo/V3AqueousProperties` with `V3AmineProperties`, `V3SourWaterProperties`
- `V3ColumnCalculator` null test :284, 292, 487, 527, 535, 707; same chemistry :763, 786-790
- `V3AbsorberEfficiencies` :86, 89, 214, 231, 258, 264, 312 : amine only (casts to V3AmineProperties)
- `V3AbsorberRun` :40; `V3Admission` :155; `V3ContinuationLadder` :209; `V3IdleCondenser` :34, 105; `V3ColumnProblemResolver` :174
- `V3AqueousInitializer` :55, 225, 231; `V3HeatFeasibility` :104 (kind)
- `V3Foaming` :56-57 (kind), `V3FoamingProfile` :27, 38, 47, `V3ColumnResult` :94-96, `V3TrayHydraulics` :165
- `V3ColumnInput` :55, 116-144, 283, 334, 362, 376 (kind: steam on the axis)
- `V3InputDigest` :100-107 (kind); `V3SolveScratch` :39-56, `V3ProcessFeeds` :28, `V3AttemptLoop` :248 (chemistry as a key)
- `V3OperatingDomainValidator` :90-96 (kind, words)
- `science/masstransfer/TrayRateLaw` :39, 74, 85 : rates per amine

### Solve: plant column (`science/plant/column/`)
- `ColumnSolve` :385-388, 607-610, 649, 687-689, 726-729, 773, 789, 797, 828-834, 890, 955
- `SolventColumn` :64, 68, 82, 113; `SolventFeed` :43, 74-79, 182, 213-231 (`ionises`), 292
- `AbsorberColumn` :34, 81, 87-98, 151 : with and without an amine

### Solve: simulator sheet (`science/flowsheet/`)
- `unit/ColumnDoor` :86-95, 163-168, 179-184, 194, 209, 259, 349, 359, 410-411, 419, 504
- `unit/ColumnBlockSolve` :59, 156-158, 181, 204, 300-301, 330-336, 346-349, 456, 462, 491-493
- `unit/AbsorberBlockSolve` :111, 118-121, 137
- `sizing/ColumnSizing` :107-109, 163-169, 191, 280
- `SheetCompounds` :105-112; `SheetTags` :206-208, 224, 230, 259; `Report` :60-62

### Solve: equipment (`science/equipment/`)
- `ColumnOperatingPoint` :69-73, 142-143, 154, 192; `ColumnDesign` :62, 68, 101; `ColumnComponents` :40, 45, 83, 220, 237-241, 288
  (`solvent() != null` in ColumnOperatingPoint :128-194, ColumnTrays :80, ColumnPoint :45, Setpoints :63, ColumnDesignTags :148 means "an absorber", not a service)

### Cycle
- `science/plant/column/ColumnCycle` :371, 493-515, 642; `DriftBands` :180, 201-207, 252
- `SplitTable` :98-100, 250-311, 306 (`amineId() == null` must match `ions != null`), 457, 469, 492-495, 680, 827
- `ColumnPoint` :33; `Setpoints` :55, 62-64; `OperationView` :67
- `runtime/fluid/ColumnOperation`
  - the view: 634, 638, 1025, 1035
  - a solve's taking: 1476, 1622, 1636, 1733, 1747; an absorber's: 2284, 2309
  - booking: 1819-1829, 1915, 1978-1981, 1994-1997
  - sump site: 2109-2112, 2127
  - drift: 2325, 2335-2338; foaming: 2347, 2352, 2359
- `runtime/fluid/FluidWorldAuthority` :1806, 1949; `runtime/assembly/AssemblyService` :602
- `testworld/CrudeUnitPlant` :1453, `HydroUnit` :390, `TreatingUnitSheets` :106-107, `TreatingRig` :53-54, 271

### Saved forms
- `world/level/block/entity/ColumnDesignTags` :231, 290 : "Service", a fact in the design's shape fields
- `science/equipment/ShapeRepair` :248-251 : an unknown service becomes HYDROCARBON
- `science/flowsheet/unit/ColumnDoor` :86, 359, 504 : "service" in a saved sheet (absent = hydrocarbon)
- `V3ColumnTemplate.service()` with ColumnDoor :410-411 and `client/.../V3ClientPresets` :164-175 : saved templates
- `runtime/fluid/FluidFacts` :796-804 write, :841-854 read : the table's solvent part in state 59 (state, not a fact)

### Wire forms
- `network/ColumnWire` :64, 85 (service enum), :115-116, 162-181, 244-258 (HAS_AMINE, HAS_SOUR_WATER flags)
- `network/AssemblyNetwork` :297, 397 (service enum of the running column's view)

### Screens
- `client/gui/common/CalculatorColumn` :307-355; `client/gui/common/OperationColumn` :107, 467-472
- `client/gui/flowsheet/ColumnDoors` :93, 110-111, 120, 138, 261, 379-387, 406, 413, 545, 584, 596-598
- `client/gui/flowsheet/ColumnGlass` :214, 295; `SelectionColumn` :114, 119
- `client/gui/screens/inventory/V3ClientPresets` :164-175; `V3EditorDraft` :18-21, 47

### Beside the column: already without a service
The network (vessels, pipes) reads what a liquid holds, with two chemistries of its own:
- `science/solute/BoundGasPlan`, `BoundGas`, `BoundGasBalance`, `science/fluid/network/SoluteExchange` :397-498 : AmineLaw, by the amine held; of two amines the larger
- `science/solute/Speciation` : ammonia, hydrogen sulfide, hydrogen chloride, caustic, as tags; no carbon dioxide

## 2. Texts that name a service

### `en_us.json`
- `gui.icheme.column.group.service`, `.hint`; `gui.icheme.column.group.condenser_all.hint`, `condenser_all_sour_water.hint`
- `gui.icheme.column.service.hydrocarbon`, `.hint`, `.absorber.hint`; `.amine`, `.hint`, `.absorber.hint`; `.sour_water`, `.hint`
- `gui.icheme.column.no_draw.hint`, `no_draw_sour_water.hint`, `no_steam.hint`, `add_steam_sour_water.hint` (the last names none, its key does)
- `gui.icheme.flowsheet.door.group.service`
- `gui.icheme.flowsheet.door.status.amine_draws`, `amine_steam`, `amine_ejector`, `amine_duty`
- `gui.icheme.flowsheet.door.status.sour_water_draws`, `sour_water_steam`, `sour_water_ejector`, `sour_water_duty`
- `gui.icheme.flowsheet.column.unserved`
- Guide: `tutorial.icheme.guide.gas_treating.absorber` ("Choose Amine"), `.regenerator` ("in Amine service"), `.stripper` ("In Sour water service")
- Name an amine or sour water, not a service, and can stay: `door.loading`, `results.loading`, the `term.*`, `gui.icheme.mechanism.*`, `status.amine_little_water`; `status.second_amine` goes only if the model takes several amines

### English in code (refusals and notices)
- `SolventService` :34-37 NO_DRAWS, NO_STEAM, NO_EJECTOR, NO_DUTY; :91, 93, 95 no amine, no water, two amines; :100 UNSERVED; :48
- `SourWaterService` :30-40 NO_DRAWS, NO_WATER, NO_GAS, AMINE, NO_DUTY, NO_EJECTOR, NO_STEAM
- `AbsorberColumn` :34 UNSERVED (:31 WET_OIL names none, but rests on one liquid per tray); `AqueousService` :50
- `ColumnService` :112 "reflux ratio in amine service / in sour water service"
- `V3AmineProperties.liquidNotice`, `V3SourWaterProperties` :92, 94, 108; `V3OperatingDomainValidator` :96; `V3Chemistry` :88

## 3. AmineLaw and SourWaterLaw

### The same
- Eight of ten species: CO2, HCO3-, CO3--, H2S, HS-, H+, OH- and a carbamate of the one base; the base and its ion make ten
- The base and carbon balances leave one quadratic in the free base; every molality is a closed form in h
- Charge balance as ln(positive / negative) = 0, Newton in ln h in a kept bracket; same brackets, caps and 1e-13 tolerance; outer passes on the activity coefficients
- Water's ion product: the same Edwards 1978 row. Range 273.15 to 423.15 K. Strong ions enter only the charge balance and the ionic strength
- The code is written twice: no shared class. Shared above them: `V3AqueousProperties` (vapour, flash, enthalpy on the true composition) and `AqueousService`

### Different

| | AmineLaw | SourWaterLaw |
|---|---|---|
| Base | one amine (MEA, DEA, MDEA) | ammonia |
| Constants of CO2, HCO3, H2S, Henry | Weiland 1993 | Edwards 1978 |
| Activity of ions | extended Debye-Hückel with ion sizes, plus fitted pair interactions beta_ij, capped at 9.0 / 6.35 / 8.4 mol/kg | Bromley at B = 0, by charge only: the network's `Speciation.gamma` |
| Activity of molecules | from the pair interactions | 1 |
| Water's activity | its mole fraction, in K1 and Kw | a result only |
| Carbamate from | 2 Am + CO2 | NH3 + HCO3- |
| Strong ions | anion only, per mole of amine | anion and cation, per kg of water |
| Charge balance's cancellation | amine against strong anion | general: each total counted from its main form (`level`). This one extends to several bases |
| Passes | undamped, step halved when they stall | undamped |
| Bound form in the balances | two bound compounds per amine, with enthalpy: heat of absorption in the balance | ions are no component: the heat of ionisation is in no balance (about 4 % of a stripper's duty) |
| Least share of water (and amine) in the liquid | 0.5 | 0.2 |
| Pressure limit | 200 bar | the package's |
| Tray efficiency by rate | yes, per amine | none |
| Foaming | by dirt | clean factor only |

### The two sets of constants side by side (computed from the code's rows; Weiland over Edwards)

| °C | K1 of CO2 | K2 of HCO3 | K of H2S | Henry CO2 | Henry H2S |
|---|---|---|---|---|---|
| 25 | 1.002 | 0.993 | 1.006 | 1.047 | 0.976 |
| 40 | 0.998 | 0.992 | 0.950 | 1.020 | 0.992 |
| 80 | 0.967 | 1.035 | 0.801 | 0.988 | 1.009 |
| 120 | 0.951 | 1.093 | 0.666 | 0.986 | 0.939 |

- Alike at 40 °C within 5 %; at a reboiler's 120 °C hydrogen sulfide's constant differs by a third
- The amines' beta_ij were fitted with Weiland's constants. Edwards' constants under them would move every amine result, so one set means Weiland's for all, or a refit
- With no amine, AmineLaw has no pair terms for ammonia: an ammonia-ion beta has no source in the code today
- Known gap of SourWaterLaw: its pressure of carbon dioxide is about twice the measured one (stated in `V3SourWaterProperties`)
- A third reading of the same chemistry stands in the network (`Speciation`, record constants at 298 K with a slope); the sour law shares its activity form, not its constants
