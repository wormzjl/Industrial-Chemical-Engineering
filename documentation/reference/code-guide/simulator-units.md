# Process simulator: the units (`science/flowsheet/unit`)

Up: [code guide](README.md) · the sheet and its run: [process-simulator.md](process-simulator.md) · sizing:
[simulator-sizing.md](simulator-sizing.md)

## Read this when

- A unit's balance, readings or door are wrong; a unit refuses (a note `…refused…`) or warns.
- The column on the sheet disagrees with the world's column, a utility feed's flow is wrong, or the column's water goes
  the wrong way (steam, distillate, on the axis).
- A batch still on the sheet gives the wrong cuts, or a still refuses its charge.
- A mover's power, a turbine's work, an ejector's or vacuum pump's duty, a flare's or chimney's readings look wrong.
- A shell boiler's or a steam kettle's steam, blowdown, heat or scale, or a cooling tower's makeup and blowdown, read wrong.
- A trickle bed on the sheet refuses, reads wrong sulfur, temperatures or pressure drop, or its catalyst life ends at the wrong hour.
- An adsorber set reads the wrong purity, recovery or outlet temperature, or a splitter on set flows is short.
- You add a unit model or a door row.

## What it does

Each tile of the sheet has a `UnitModel` here: its ports (the roles its calculations read), its reversible passages, and
the calculations a wired unit gives the run. Each unit closes its own mass and energy balance on the world's own laws
where the world has the device: the pump's and compressor's closures, the steam turbine's shaft power, the ejector's
correlation, the vacuum pump's curve, the flare's and chimney's laws, the prime mover's Willans line, the batch still's
law, the cooling tower's spray exchange, the boiler drum's blowdown law (`BoilerLaws`, the world's boiler unit averaged over its
cycle: [steam-generation.md](steam-generation.md)), the trickle bed's solve and cycle ([trickle-bed.md](trickle-bed.md)). The column is one BLOCK calculation that calls the world's V3 solver, with one calculation per heat side. A heat
side whose inlet is a sheet feed of water alone sets that feed's flow, as a plant's controller opens its valve.

## Class map

**`science/flowsheet/unit/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/)). Lines at the
snapshot. "pp" = package-private.

| Class | Role | Lines |
|---|---|---|
| [`ColumnUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ColumnUnit.java) | The column as one block: its ports a pure function of its door (`FEED`, `OVERHEAD`, `DISTILLATE`, `WATER`, `BOTTOMS`, the draw, steam and pumparound ports: `drawPort`, `steamPort`, `pumparoundIn`, `pumparoundOut`), `add` (a mole fraction onto the axis; an id the axis lacks fails the column), `catalogFor(thermo, waterOnAxis)`, `SCREEN` (the liquid-supply screen ratio the sheet's column solves at: V3's default) | 194 |
| `ColumnBlockSolve` (pp) | The block's own solve: the feed flashed to the feed tray's solved pressure (`FEED_ROUNDS`), water by `ColumnWater.onAxis`, the products back through the world's flash, the condenser duty as the closure on its own streams (`ColumnSolve.closure`), the steam CHECK; the inlets' solids (particles to the bottoms, crystals melted), the frozen test; keeps the last state and leaves it on its report | 575 |
| [`ColumnDoor`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ColumnDoor.java) | The column's door as a sheet holds it (record; `of`): the calculator's Column page less the feed; nested `Draw`, `Steam`, `Pumparound` (its row's `cooler` by name, `EXCHANGER` where absent or `KETTLE`, and a kettle's `steam_pressure`, `STEAM_PRESSURE` 10 bar absolute where absent; `kettle()`), the vacuum choice | 406 |
| `ColumnSides` (pp) | The sheet sides of the column's heat pairs: the condenser's, the kettle's and each pumparound cooler's utility side, a regulated side's feed and its rules | 151 |
| [`ExchangerUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ExchangerUnit.java) | An exchanger or kettle reboiler, specified by outlet temperature on one side or by area; a saved duty mode is refused (`unit.setting target`). A kettle's `service` (`steam`: `steam(params)`): its shell a boiler drum, `SteamDrum.heated` | 285 |
| [`ExchangerRating`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ExchangerRating.java) | A counterflow exchanger on the world's two heat curves: the surface a duty needs and the duty a surface gives; `Side.fouled(rf)`, a side at a design deposit; `Side.bath(T, film)`, a pool boiling at T that takes any heat (a steam kettle's drum) | 133 |
| [`SteamDrum`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/SteamDrum.java) | A boiler drum at steady state: `water` (a stream's hardness and salts, or the sheet's water), `saturation`, `ratedEnthalpy` (h_g − h_f(105 °C)), `latentEnthalpy` (h_g − h_f(set), a kettle's), `capacity`, `feedForSteam`, `feedForHeat`, `fired` (the feed sets the steam, stated saturated at the outlet pressure, D9), `heated` (a heat boils what it can), `read`, `set`, `target`; `INTAKE_SALTS`, `SET`, `MIN_SET` | 300 |
| [`ShellBoilerUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ShellBoilerUnit.java) | The `shell_boiler` tile: ports `feed` (required, utility), `steam`, `blowdown`; the door's `steam` (`STEAM_DEFAULT` 5 t/h), `heater` (`solid`, `liquid`, `electric`; `heater(params)`), the drum's `pressure`, `tds` | 68 |
| [`CoolerUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/CoolerUnit.java) | Outlet temperature target, the coolant in at 25 °C. Air or Water is a sizing type only. A saved duty mode is refused (`unit.setting target`). | 79 |
| [`CoolingTowerUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/CoolingTowerUnit.java) | The two tower tiles, `INDUCED` (`induced_draft_cooling_tower`: cell width, fill depth, columns, rows and a target temperature, 298.15 K by default) and `NATURAL` (`natural_draft_cooling_tower`: the base diameter, passive); `geometry(induced, params)` builds the world's `CoolingTower` from the tile; `defaults(type)`; the basin's treatment (`tds`, `TDS_DEFAULT` 550 mg/kg; `makeupSolids`; readings `makeup`, `blowdown`, `cycles`); the basin's `makeup` and `blowdown` ports and the door's `flow`, `circulation` (D7) | 305 |
| [`FiredHeaterUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/FiredHeaterUnit.java) | Radiant and convection coils, each fired to an outlet temperature within one shared firing limit (`limit`). `coils` `apart` (what a new tile gets): four ports, the convection coil optional, `radiant_in` required. `coils` absent or `series`: one passage `in`, `out`. `separateCoils(params)`. The optional coil outlet pressure `pressure` (`outletPressure(params)`) and its pass valves | 269 |
| [`MoverUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/MoverUnit.java) | A pump or a compressor on the world's closures (`FlowControl.Pump`, `Compressor`), target Outlet or Rise; a Pump tile sized as a plunger pump (`Passages.pumpType`) on its isentropic work; the proposed driver (`driver`, `POLES`) | 108 |
| [`TurbineUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/TurbineUnit.java) | A steam turbine: steam in, exhaust out at the door's pressure (`EXHAUST_PRESSURE` by default), shaft power out of the sheet by `FlowControl.Turbine.shaftPower` | 72 |
| [`EjectorUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/EjectorUnit.java) | A steam ejector set as one tile: ports `SUCTION`, `MOTIVE`, `DISCHARGE`; `DISCHARGE_PRESSURE`, `MOTIVE_PRESSURE`, `STEAM_SHARE`; the suction's gas by `EjectorLaw.gasAsAir`; `motive` (also the column's vacuum rule) | 114 |
| [`VacuumPumpUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/VacuumPumpUnit.java) | A vacuum pump on the world's `VacuumPump` law for a type and a model, a set discharge; `pick` gives a column's pump | 133 |
| [`PrimeMoverUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/PrimeMoverUnit.java) | A combustion engine or a gas turbine on the world's law: the fuel leaves through the combustor, its heat gives the shaft power on the model's Willans line; a gas turbine's steam coil (`ExhaustCoil`) | 166 |
| [`FlareUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/FlareUnit.java) | A flare stack: the stream leaves through the flame; the door sets the tip | 82 |
| [`ChimneyUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ChimneyUnit.java) | A chimney: the stream leaves to the atmosphere through the stack (`Chimney.draft`) | 70 |
| [`BatchStillUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/BatchStillUnit.java) | A batch still as the steady sheet sees it: one batch a cycle, each cut, the vent and the residue as cycle-averaged flows | 340 |
| [`StillBatch`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/StillBatch.java) | One batch, start to end, on the world's law (`BatchStill.step`): the recorded points, `Finish` (`SETTLED` among them) | 262 |
| [`VesselUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/VesselUnit.java) | A drum or storage tank: a flash with one outlet per phase, optionally held at a set temperature; a saved duty mode is refused (`unit.setting heat`). | 81 |
| [`DesalterUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/DesalterUnit.java) | An electric desalter: crude in through `in` and its wash water through its own optional port `wash` (a crude that carries its wash water leaves it unwired), the two joined at the vessel's pressure (`feed`; a wash water below it is noted, `desalter.wash`, as its valve cannot pass it), oil and brine out, liquid-full at the crude's pressure less a drop or a set pressure; the door's `diameter` and `length` (`shape`, the constructor's 3.5 by 16 m by default) and `field` (on by default). The field draws `DesalterField.power` at the vessel's temperature (settled to 1e-9 in at most 6 flashes), which enters the liquid as the unit's duty; with the field off or gas in the vessel (a notice) no power and `NO_FIELD` drops. The oil carries the water its layer does not settle and the brine the oil its water layer does not (`Separation.carried` on `DesalterField.numbers`); gas leaves with the oil; the water's ions with the brine. The salt law at entry (`Desalting.removal`) at the unit's own N and W (`washRatio`, the law's free water over the oil): the oil's `salt` and `hydrolysable_chloride` lose `X_salt` and `X_hyd` to the brine's water, kg for kg (`land`); readings `chloride_in`, `chloride_removed`, `salt_removed` | 220 |
| [`TrickleBedUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/TrickleBedUnit.java) | The `trickle_bed` tile: ports `feed` and `hydrogen` (required), `quench` (optional), `effluent`; settings `diameter`, `zones` (`height`, `catalyst` by the sheet library's name), `quench` (`on`, `capacity`, `flow`), `thermowells` (`zone`, `depth`), `pressure` (the outlet set), `age_hours`; `design(params, library)` (the setup as Send to block carries it, catalyst at 0 kg), `filled` (each named zone filled to its height), `life`, `pluggedAt`; `COMPOUNDS` the sheet adds; the readings' names (`zone`, `well`, `quenchFlow`) | 654 |
| [`AdsorberUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/AdsorberUnit.java) | The `swing_adsorber` tile, a pressure swing set: ports `in`, `product`, `off_gas`; its door's settings, their defaults and limits (`pressure`, `beds`, `diameter`); the solve and its start; the readings' names | 270 |
| [`PurifierUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/PurifierUnit.java) | The placeholder gas purifier, type `adsorber`, off the palette: ports `in`, `product`, `off_gas`; the door's `pressure_mode` (`inlet` or `set`) and `pressure`; `pressure(params, feed)`; the readings' names | 74 |
| [`ValveUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ValveUnit.java) | A control valve, isenthalpic to a set outlet or a set drop | 35 |
| [`MixerUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/MixerUnit.java) | Adds amounts and enthalpy at the lowest inlet pressure, warning if they differ | 59 |
| [`SplitterUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/SplitterUnit.java) | Every outlet at the inlet's state; each row of outlets has its own id, which names its port; shares, or set flows with one row that takes the rest | 107 |
| [`FilterUnit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/FilterUnit.java) | The solids leave the sheet as cake, the fluid goes on | 33 |

## Main flow

The column block, the one unit with more than one calculation:

1. `ColumnUnit.calculations`: the BLOCK (`ColumnBlockSolve`), one calculation per heat side (`ColumnSides`), the
   utility feeds' calculations, the steam CHECK.
2. `ColumnBlockSolve.solve` takes the inlets' solids out (`Solids`): inert particles are held for the bottoms, a crystal
   melts into its compound with its true energy (the stream holds only its stored part; the offset is booked as it
   enters). It flashes the feed at its own enthalpy to the feed tray's solved pressure (V3 has no feed
   pressure); its `run` decides water by `ColumnWater.onAxis` on the flashed feed and builds the V3 input from the door and the feed.
3. The running column's solve, `ColumnSolve.calculate(input, warm, catalog, ColumnUnit.SCREEN, ColdStart.LEARNED,
   checkpoint)` on `catalogFor(thermo, waterOnAxis)`: warm from the last seed where `ColumnSolve.warm` keeps it, else
   (or where the warm pass does not answer) the learned start with the bundled model at the strict closure.
4. The products come back through the world's flash at V3's temperature and pressure. The condenser's duty is
   `ColumnSolve.closure` on the block's own streams (the flashed feed, the steam supplies, the ejector's motive steam
   and its free water, on water trays its distillate, the reboiler and the stage heats), so the block's heat balance closes; V3's own duty stays on the
   display. The duty reaches its side by a link. The held particles leave with the bottoms at its state; the heat that
   takes them there from their inlets' is the reboiler's (its duty, or the kettle's link `reboiler heat`). A kettle on a
   water-only feed has its steam's flow set by `ColumnSides.steam`: the steam condenses for the kettle only above the link
   `kettle boil` (the bottom tray's liquid boiled by the reboiler's duty, `ColumnSizing.kettleBoiled`, as the sizing rates
   the kettle) plus `HeatSides.WATER_APPROACH`, 5 K, the world's kettle approach. Colder steam keeps its typed flow with
   `column.steam_low` (D11 of batch 2026-12-10-test-world-utilities). A column with
   particles and no bottoms fails `column.solids.no_bottoms`. A product that holds a crystal at its state
   (`ColumnSolve.frozen`, the crystal equilibrium at its flash's enthalpy), or a coldest tray colder than every product that
   does (`ColumnSolve.coldestTray`), fails `column.frozen` (the compound, the port or tray, the temperature, the crystal).
5. The block leaves its seed on its report (`Report.Warm`), so the next run from this steady one starts there.

## Contracts

- **An absorber** (a door whose condenser is `NONE`). `ColumnUnit` gives it four ports: `feed` (the gas), `solvent`, `overhead` and `bottoms`.
  `AbsorberBlockSolve` builds the request (`ColumnDoor.absorber`) and calls the running absorber's solve (`AbsorberColumn`); the products
  are `SplitTable.meet`'s at the solved ratio, the bottoms closing moles and energy, and `SheetTags.contact` splits the tags. `Report` reads
  the rich solvent's `loading`. It fails without a gas or a solvent, and under ambient pressure (`column.absorber_vacuum`).
- **Water trays** (`ColumnBlockSolve.wet`): the feed's flash says what the trays hold (`ColumnSolve.trays`), and no setting does. The feed's ions enter the block as gases and what the bottoms ionise
  leaves as tags (`SheetTags.sourWater`), both booked on the report. The readings are the lean `loading` where
  the bottoms carry an amine, else `stripped/<compound>` for each gas that ionises in them, what they hold in all forms, kg per kg of water.
  The setting `condensate` parts the condensate by the reflux ratio, with a distillate of water, or returns all of it, with none. Its live steam comes down its row's port as any steam does; `column.salt` warns of a cold off gas, with its temperature and the salt's point. An ion leaves at the running column's price (`Ions.leaving`).
- **What the trays hold** is a reading of the door before a run too (`ColumnDoors.water`, kept in `SheetState.trays`), and what such trays do not take
  (a side draw, steam onto a tray, a sump without heat) is said there and by the run. So is an amine
  that comes to trays of oil (`column.unserved`).
- **The column against the world.** The block calls the running column's own solve (`ColumnSolve.calculate`), with its
  own cold start (`LEARNED`; the world's is `CLASSICAL`) and at V3's default screen ratio, on the sheet model's view
  of the sheet's compounds with or without water (`catalogFor`: `FlowThermo.catalog()` is the list without water, the
  model appends it). On the axis the whole feed enters V3 on the list with water; a steam row with a flow fails
  `column.steam_on_axis`; a solved liquid that would settle warns `column.two_liquids` and
  `column.two_liquids_distillate`. Off the axis the feed's water is a steam feed and an aqueous liquid fails
  `column.liquid_water`. The sizing trials (`ColumnSizing`, the same call) and the warm seed's check take the same
  catalog; a warm seed on the other list is dropped, and `ColumnSolve.warm` drops a seed with a wet tray
  ([column-operation.md](column-operation.md)).
- **Heat sides.** A pumparound or the reboiler has its duty on the door, so what passes through its cold side depends on
  nothing the column solves but, for the reboiler, the inlets' particles' heat; the condenser's duty is an answer. Each pair is checked once the sheet stands, for heat that
  cannot flow that way. An air-then-water condenser has the exchanger's pair on its water trim: the water takes the
  trim's share (`ColumnSolve.trim`), the air the rest.
- **Utility feeds.** A heat side whose inlet is a sheet feed of water alone sets that feed's flow: cooling water to carry
  the duty to 5 K under the process cold end, 10 K above its inlet at most (`HeatSides.coolingWaterOutlet`); steam to
  leave as saturated condensate; stripping steam at its row's rate through an isenthalpic inlet valve to the stage
  pressure, its supply read against the stage by a CHECK once the sheet stands (`column.steam_pressure`, an error).
- **Vacuum.** Where the top is under ambient pressure the column's `Vacuum` choice puts an ejector set on the vapour
  line (its load what the condenser cannot condense; its Motive port takes the ejector tile's rule; the steam condenses
  with the overhead and joins the condenser's duty) or a vacuum pump on the receiver's vapour outlet, taking only the
  vent, its model picked by `VacuumPumpUnit.pick`. V3 solves at its own pressures: the ejector moves no product's
  pressure.
- **Movers** (`MoverUnit`): a pump's shaft power is the ideal work over the best efficiency of a centrifugal pump rated
  at the tile's duty (`CentrifugalPump.rated`, Corripio); a Pump tile whose sizing holds the plunger pump (the player's type
  or its kept size's, `Passages.pumpType` from `SizedPassages`; none: a centrifugal pump) the isentropic work on its inlet's
  exponent (`PlungerPump.isentropicWork`) over 0.88; a compressor's is the world's closure's, the polytropic work;
  all of it heats the discharge. Readings `power`, `hydraulic` (a pump), `efficiency`, `head`, and the proposed driver,
  a `POLES`-pole IE3 motor rated by `Motor.ratingFor` (readings `motor`, `motor_efficiency`, `electric`). A pump warns
  `pump.bubble_point` where its liquid boils 0.1 % under its pressure; one dense fluid has no bubble point, so never.
- **Turbine** (`TurbineUnit`): η is `SteamTurbine.typicalEfficiency` of a turbine rated at its own power; an exhaust at or
  above the inlet is refused.
- **Ejector** (`EjectorUnit`): the world's `SteamEjector` uses the sheet's correlation, so a sheet-sized set runs its
  sheet duty; the sheet and the world count the suction's vapour as air by one `EjectorLaw.gasAsAir`.
- **Vacuum pump** (`VacuumPumpUnit`): the world's law for a type and a model (0: the smallest that holds the load with
  the spare), a set discharge; readings `power`, `capacity`, `load`, `model`, `rise` and the motor; fails at blank-off.
- **Prime mover** (`PrimeMoverUnit`): warns at the wrong phase, over the rated fuel and a low supply; a gas turbine's
  free pair is its steam coil, read at the water's inlet and its bubble point.
- **Flare, chimney.** `FlareUnit` reports the heat released, the heating value, the flame temperature and the most the
  tip passes (`Flare.gas`), and warns at FLAME OUT, over capacity and solids. `ChimneyUnit`'s door sets the form, exit
  diameter, height and nearby structure's height; it reads exit velocity, draft, friction, entry and exit losses, the
  inlet pressure needed, solids and opacity, and warns NO DRAFT, ABOVE RATING, HOT STACK and a stack under GEP height.
- **Batch still** (`BatchStillUnit`, `StillBatch`): one batch a cycle on the world's law (`BatchStill`, the still's
  column on the sheet model's `NetworkStageThermo`). The charge is on the column's basis, the sheet's axis with water
  last. A charge whose liquid stays one boils; one that settles into two liquids at the pot's start is refused
  (`still.water`, `StillColumn.twoLiquids`); a pot that settles during the batch ends it (`StillBatch.Finish.SETTLED`,
  `still.settles`), the rest residue. A recorded point's composition is what reaches the cut: the condenser's liquid,
  none while a partial condenser vents its gas alone. One fill threshold, the law's `BatchStill.FILL`: the sizing's
  yellow and the run's `still.full` warning both read it; a charge above the pot's volume fails `still.overfull`. The
  door's Batch tab draws the run's `Report.Series`.
- **Vessels** (`VesselUnit`): a drum stands at its inlet's pressure; a storage liquid a roof stores stands at ambient and
  its dissolved gas leaves by the Gas outlet, any other at the higher of ambient and its bubble pressure, never above
  the inlet.
- **Heat targets.** The exchanger, kettle, cooler and fired heater take an outlet temperature, the exchanger and kettle
  also an area; a vessel's `heat` is `none` or `temperature`. A sheet whose `target`, `convection_target` or `heat` names
  anything else (a duty) fails `unit.setting`.
- **Fired heater** (`FiredHeaterUnit`): set apart, the convection coil fires first and its heat (the link `taken`) comes off
  the limit before the radiant coil fires. A wired convection outlet with no convection inlet fails `unit.free_inlet`. A
  coil at the limit falls short and warns `heater.limit`; one set below its inlet passes the stream and warns
  `heater.cools`. Unsized, the heat side's records react in the Auto heater's coils of the whole duty: the convection coil
  counts its inlet fired to the radiant set point at its own outlet pressure less the radiant typed drop.
- **Coil outlet pressure** (`FiredHeaterUnit.PRESSURE`, Pa; batch 2026-12-11-crude-heater-outlet): absent, the coils lose their
  drop from the inlet. Set, the pass valves let the stream down at constant enthalpy, carrying its enthalpy exactly, to the inlet
  from which the coils leave it at the set: the set plus the typed drops, or a bracketed search on the coils' law (secant steps,
  a halving every third round, within `SAME_OUTLET` 100 Pa; a trial under `FLOOR_SHARE` 0.5 of the set counts as one the coils
  cannot pass). The search books no duty (its trials read on a scratch report); the law climbs from no drop. The valves stand
  before the pair in series, before the convection coil where a drawn crossover joins it straight to the radiant coil (the
  search then runs through both), else at the radiant coil's inlet. Reading `valves`, Pa. An inlet that cannot reach the set
  runs the coils from it and warns `heater.outlet_short`; a set at or under 0 fails `unit.setting`.
- **Cooling towers** (`CoolingTowerUnit`): with its basin's ports free, one calculation, steady throughflow with no basin. The world's
  `TowerExchange.spray` on the tile's `CoolingTower` gives each compound's loss to the air and the energy exchanged; the
  outlet leaves at `CoolingTower.PRESSURE` at the feed's enthalpy less that energy, solids kept. The mass and enthalpy that
  leave are booked on the sheet's boundary (`report.leaves`). Readings `duty` (negative), `evaporation`,
  `fill_temperature`, `outlet_temperature`, and on an induced tower `fan_power` and `fan_speed`. A target the tower cannot
  reach warns `cooling_tower.target_limit`; a feed that leaves whole to the air warns `cooling_tower.no_liquid` (with
  solids it fails `cooling_tower.no_carrier`); a geometry the world refuses fails `cooling_tower.geometry`. Tags split
  between the retained liquid and the vented moles by `PhaseSplit`. A sheet with a tower also carries nitrogen and oxygen
  (`SheetCompounds`, [process-simulator.md](process-simulator.md)). The basin's treatment (`treat`): the makeup's dissolved
  solids `f` are the world's `TowerLaws.tds` of the sheet's water (its hardness counts, since nothing boils in a basin, plus
  `SteamDrum.INTAKE_SALTS`), the door's `tds` target `b` within `TowerLaws.TDS_MIN` to `TDS_MAX` (250 to 5000 mg/kg, else
  `unit.setting tds`); `cycles` = b/f, `blowdown` = `TowerLaws.steadyBlowdown(E, b/f)` = E/(N − 1), `makeup` = E + B. On the
  default sheet water (220 mg/kg) and 550 mg/kg: 2.5 cycles, B = 2E/3, M = 5E/3. A makeup at or above its target warns
  `cooling_tower.tds_target` and reads no blowdown. Drift is left out. The basin's ports (D7 of batch
  2026-12-10-test-world-utilities): an optional `makeup` inlet (`MAKEUP_IN`, a utility port) and an optional `blowdown`
  outlet (`BLOWDOWN_OUT`). Wired, the makeup joins the spray's cooled water at `CoolingTower.PRESSURE` (amounts and
  enthalpy added) and the blowdown leaves that basin water at its state at `treat`'s B, the rest going out; `makeup` then
  reads what the basin took. A sheet feed of water alone on the makeup is the tower's to set (a calculation of its own,
  `makeup utility`, books it in as a heat side's utility feed is): `M = flow + B − (in − E)`, at least 0, so the outlet
  carries the door's `flow` (kg/s; the tower's reference water, 2 kg/s per m² of fill, where the door states none). A
  closed loop through the tower thus has a circulation: the first pass from an empty tear sends it all from the makeup, the
  next the evaporation and blowdown alone. A makeup from another unit enters as it comes. Size all sets `flow`
  ([simulator-sizing.md](simulator-sizing.md)).
- **Steam generators** (`SteamDrum`, `ShellBoilerUnit`, a kettle in steam service). The drum stands at its set `P_set`
  (`pressure`, `SteamDrum.set`: from `SteamDrum.MIN_SET`, the world's least relief plus `BoilerLaws.OUTLET_LOSS` 0.2 bar,
  to `BoilerLaws.MAX_SET`, 101 bar, else `unit.setting pressure`; `SteamDrum.SET` 10.2 bar by default). The drum
  has one pressure: its steam and blowdown leave at its outlet, `BoilerLaws.outlet(P_set)` = P_set − 0.2 bar (batch
  2026-12-11-boiler-one-pressure). Its steam is stated at h_g of the world's release
  floor (Q1 B): a fired drum's at h_g(T_sat(outlet)), saturated at the outlet, the difference from h_g(P_set) counted in its
  heat (D9 of batch 2026-12-10-test-world-utilities), a kettle's at h_g(P_set) throttled to the outlet; its blowdown at
  h_f(P_set) at the outlet. The blowdown law holds the drum's salts at the door's `tds` target `b` (`BoilerLaws.TDS_MIN` to
  `TDS_MAX`, 500 to 5000 mg/kg, 3000 by default): B = S f/(b − f), so (b − f)/b of each kg of feed leaves as steam; a feed at
  or above the target fails `steam_generator.feed_salts`. The salts are `dissolved_salts` plus 1.648 times the chlorine of
  `salt` and `hydrolysable_chloride`; the hardness precipitates, so it is no salt: the drum water holds c = F H/(B + κ S)
  and the scale grows at κ S c (`BoilerLaws.KAPPA` 0.015). A water that states no tags is the sheet's water (the basis's
  `waterHardness`, `WiredUnit.Utilities.waterHardness`, and 110 mg/kg salts), and its outlets state none; a tagged water
  carries its own tags, the blowdown taking the water's less the scale's hardness. Other compounds pass to the steam at the
  enthalpy they came with and warn `steam_generator.other_compounds`. Readings (`SteamDrum.read`): `steam`, `blowdown`,
  `feed` (kg/s), `blowdown_share` (B/S), `heat` (W), `tds`, `drum_hardness`, `feed_tds`, `feed_hardness` (kg per kg), `scale`
  (kg/s), `drum_pressure`, `outlet_pressure`, `drum_temperature`.
  - The shell boiler is fired (`SteamDrum.fired`): the feed sets the steam and the heat is the answer, the unit's duty. A
    feed of water alone from the sheet's edge is set to make the door's `steam`. Its `heater` is read only by Send to block;
    an unknown name fails `unit.setting heater`.
  - A kettle in steam service (`service` `steam`; `reboiler` by default, another name `unit.setting service`) takes only
    the tubes' outlet target on the tube side (area or a shell target fails `unit.setting service`): the tube side's heat
    goes by the link `heat` to the shell, a drum `SteamDrum.heated` with its gas outlet the steam and its liquid outlet the
    blowdown. Mass and energy set both: S h_g + B h_f = F h_F + Q. An edge feed is set by `feedForHeat` to carry the heat at
    the law's blowdown; a feed short of that reads above its target (`steam_generator.tds_high` above 1.1 b), and one the
    heat boils whole warns `steam_generator.boils_dry`, the steam taking the rest of the heat superheated, so energy closes.
    The CHECK `rating` reads the tubes against the drum as a bath at T_sat through the clean boiling film
    (`BoilerLaws.BOILING_FILM`, 5000 W/m²K): readings `approach`, `area_needed`; a process side not above T_sat warns
    `exchanger.heat_cross`.
  - The world's boiler unit, its heaters and its cycle: [steam-generation.md](steam-generation.md).
- **Pumparound kettles.** A column door's pumparound row with `cooler` `kettle` is cooled by a kettle in steam service at
  its row's `steam_pressure`. The run is the same as an exchanger's (its sheet side stays the pumparound's ports); the cooler
  kind travels in the door's choices (`ColumnDoor.choices`), and sizing and Send to block read it
  ([simulator-sizing.md](simulator-sizing.md)). An unknown name fails `unit.setting cooler`; a pressure not above 0 or above
  `BoilerLaws.MAX_SET` (101 bar) fails `unit.setting steam_pressure`.
- **Trickle bed** (`TrickleBedUnit`; the laws: [trickle-bed.md](trickle-bed.md)). It simulates the setup the door states and
  searches nothing: no temperature, flow or size. The feed brings its temperature. Each zone naming a catalyst of the sheet's
  library (the sheet's `catalysts`, `WiredUnit.Utilities.catalyst(name)`: a design by value under a name;
  [process-simulator.md](process-simulator.md)) is filled with it to its height (`ReactorDesign.capacityKilograms`). One
  calculation: one `BedSolve` on fresh sulfided catalyst, or on catalyst worn over `age_hours` of this feed and setup
  (`BedLife.aged`: each step half the age it starts at, at least `AGE_STEP_HOURS` 100 h; 12 bed solves for a year), then one steady cycle, `BedCycle.step`
  on that table over one second with no limit on the outlet, so everything taken leaves. Each injecting
  distributor takes its flow set of the wired quench, kg/s, top first, as the built valve does. Quench wired beyond the sets
  goes around the bed to the effluent (`trickle_bed.quench_round`); short of them the lower distributors get less
  (`trickle_bed.quench_short`); a set above its valve's capacity warns `trickle_bed.quench_capacity` and still flows; a set
  above 0 with no stream on `quench` warns `trickle_bed.quench_unwired`. Oxygen in the inlets burns first
  ([trickle-bed.md](trickle-bed.md)). The effluent stands at the outlet set whatever the inlets bring; an
  inlet below the set plus the bed's drop warns `trickle_bed.inlet_pressure`. Mass and each component close by the cycle's
  balance; the reactions' heat is booked as entering the sheet (`Report.enters`, reading `reaction_heat`), the duty 0. The
  table's notices and the cycle's conditions but `QUENCH_SHORT` warn as `trickle_bed.<name>`; a refused solve
  fails `unit.solve`; a library name the sheet lacks, or a setting out of `ReactorDesign.checked`'s range, fails
  `unit.setting` with its field. A sheet with a trickle bed carries `COMPOUNDS` (hydrogen, hydrogen sulfide, ammonia,
  methane, ethane, propane, isobutane, n-butane, n-pentane, water). Readings: the effluent's sulfur and nitrogen (kg per kg of its cuts) and the shares removed,
  `conversion` (the cuts at or above 370 °C that left lighter), `hydrogen_consumed`, `pressure_drop`, `least_wetting`, the
  inlet, mixed inlet and mean temperatures, the effluent's temperature and pressure, the hydrogen's partial pressures in
  and out, each zone's rise, mean, outlet, inlet, half-way temperature, drop and wetting (`zone_<n>_<what>`), each
  thermowell (`well_<n>`), each distributor's quench taken (`quench_<n>_flow`), and the top zone's fluxes, liquid density
  and viscosity for the sizing.
  - **The catalyst life** (`TrickleBedUnit.life`): after a run, on the runner's thread (`SimulatorRunner.Lives`,
    [simulator-screen.md](simulator-screen.md)), never on the tick or render thread: from `age_hours` over `BedLife.SPAN_HOURS`
    20 000 h in `BedLife.STEP_HOURS` 500 h steps, one `BedSolve` a step on the run's inlets as they stand (`BedLife.run`). A
    step gives the product's sulfur, the bed's drop and the mean working share of sites. A zone's end hour is the first step
    at which its pore mouth is plugged in service (`pluggedAt`, on `Regeneration.plugged`; the record's
    `pluggedHours`); whether a burn opens it again is the shop's (`Regeneration.spent`, [catalyst.md](catalyst.md)). A refused
    step ends the life there with its hour and reason; a bed with no catalyst or no feed has no steps and says which
    (`Life.none`).
  - **Sizing** (`sizing/ReactorSizing`, [simulator-sizing.md](simulator-sizing.md)) rates the reactor as its door sets it and
    never sizes it: Auto proposes nothing and Size all leaves it. Must rows: the drop at each zone's bottom under its
    catalyst's crush strength, each zone's outlet under its limit temperature, a liquid and a gas in every zone with
    catalyst; Should rows: the least wetting at least 0.8, each zone's rise at most `RISE` 30 K (`RISE_ACID` 20 K on an acid
    catalyst), each quench flow within its valve (`Limit.REACTOR_QUENCH`). Its `Size` is what Send to block carries
    (`SentDesign.reactor`) and the constructor builds (`ReactorLayout`, [equipment-designs.md](equipment-designs.md)).
- **Splitter** (`SplitterUnit`, `mode` `shares` or `flows`; exactly one row states no number and takes the rest). Set flows
  are served in row order from what arrives, and the rest row takes what is left. A splitter that gets less than its flows
  ask solves on what arrives, reads what they miss as `short` (mol/s) and leaves `splitter.over` as `Report.unsettled`, so a
  gas loop fills from an empty tear and a settled run that is still short fails with it. Shares over 1 are refused at once.
- **Adsorber set** (`AdsorberUnit`, on `science/adsorption/`, [adsorption.md](adsorption.md)): a pressure
  swing set as its door has it. Settings: `adsorbent` (an id of the adsorbent records), `beds` 2 to 4, `diameter`,
  `charge` (share of the bed depth `AdsorberBeds.depth`), `pressure_mode` and `pressure`, `tail_pressure`,
  `step_mode` `time` or `feed` with `adsorption_time` or `feed_volumes`, `purge`, `equalizations` (absent: the most the
  beds have). One outside its limits refuses the unit with `purifier.<setting>`; none is clamped and nothing is searched.
  The beds work at the product's pressure plus `PRESSURE_DROP` 0.5 bar. The model bed (`SwingBed`, 20 cells) runs to its
  steady cycle (`SwingSteady`) on the feed's compounds the adsorbent has data for, at the feed's temperature at that
  pressure, with the records' ideal-gas heat capacities. The product is the cycle's; every other compound, the solids and
  the tags leave with the tail gas, which is the feed less the product by compound and in energy, so both close. Notes:
  `purifier.not_held` (over 0.1 % of the feed has no data), `purifier.no_product`, `purifier.unsettled`,
  `purifier.pressure`. A solve starts where the last one ended, from pass to pass and from run to run (`Report.Bed`, dropped
  with a column's warm start by `Report.cold`); a new bed, or one the kept state does not suit, starts as clean adsorbent in
  the light gas (`SwingSolid.light`). The drop and the lifting speed read one viscosity, the feed mixture's. The world's
  unit runs the same bed, cycle and sequencer, one bed cycle at a time ([runtime-units.md](runtime-units.md)).
  The bed from a record, its first fill and its readings are `AdsorbentBed`, which `AdsorbentTrial` shares: a process record's
  pilot trial at 0.8, 1 and 1.2 times its adsorption time, the catalyst shop's Test ([catalyst.md](catalyst.md)).
- **Placeholder gas purifier** (`PurifierUnit`, type `adsorber`, off the palette, run by the test world's three hydroprocessing sheets, on `science/purifier/GasPurifier`; batch 2026-12-23-test-world-hydroprocessing): the
  adsorber set as a placeholder for an amine absorber and a pressure swing unit. `HYDROGEN_RECOVERY` 99 % of the hydrogen and
  `SLIP` 0.1 % of every other compound leave as product, whatever the size, load or age; the rest, all solids and all tags
  leave as off gas. Both leave at the one temperature at which they carry the feed's energy (`GasPurifier.split`), so the
  unit has no duty. The product stands at the feed's pressure less `PRESSURE_DROP` 0.5 bar, or at the door's set; the off gas
  at `GasPurifier.offGasPressure` (5 bar, at most 0.5 bar over the product), never above the feed's. A feed under the
  set plus the drop warns `purifier.pressure`; a product pressure not above 0 fails `unit.pressure`. Readings `temperature`,
  `off_gas_pressure`, `sulfide_in`, `sulfide_out` (mole shares), `hydrogen_out`, `hydrogen_lost` (mol/s). The world's unit
  no longer runs this law ([runtime-units.md](runtime-units.md)).
- **Refusals.** Each unit refuses what the world's device refuses, as a `FlowsheetFailure` whose note key the solver
  shows.

## Laws and constants

- Mixer: amounts and enthalpy add; the outlet at the lowest inlet pressure.
- Valve: isenthalpic. Splitter: the inlet's state on every outlet.
- Cooler coolant in at 25 °C; cooling water out at min(T_in + 10 K, process cold end − 5 K).
- `TurbineUnit.EXHAUST_PRESSURE`, `EjectorUnit.DISCHARGE_PRESSURE` (`SteamEjector.RATED_DISCHARGE`),
  `EjectorUnit.MOTIVE_PRESSURE` (`SteamEjector.RATED_MOTIVE`), `MoverUnit.POLES`.
- Boiler drum: B = S f/(b − f), F = S b/(b − f); salts = dissolved salts + 1.648 Cl; c = F H/(B + κ S), scale κ S c. The
  reference boiler (5 t/h, the drum at 10.2 bar delivering 10 bar, feed at 105 °C, 110 mg/kg hardness and salts, 3000 mg/kg):
  blowdown 3.81 % of the steam, about 3.26 MW, the drum water at 2152 mg/kg hardness, scale 0.161 kg/h.
- `SteamDrum.SET` 10.2 bar, `SteamDrum.MIN_SET`, `ShellBoilerUnit.STEAM_DEFAULT` 5 t/h, `ColumnDoor.STEAM_PRESSURE` 10 bar,
  `CoolingTowerUnit.TDS_DEFAULT` (`TowerLaws.TDS_DEFAULT`, 550 mg/kg); the drum's limits are `BoilerLaws` constants.

## Formats

A unit's settings are the file's `Params` ([process-simulator.md](process-simulator.md)); a run's reports are results
(state). Numbers: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| A unit's balance or door | `unit/*`, `UnitTypes` | `FlowsheetUnitsTest` (every unit closes mass and energy), `FlowsheetColumnDoorTest`, `EjectorTest` |
| The column on the sheet against the world's solver | `ColumnUnit`, `ColumnBlockSolve`, `ColumnDoor` | `FlowsheetColumnTest`, `ColumnEjectorTest` (both `holdGates`) |
| A utility feed's flow | `FlowsheetCompiler`, `WiredUnit.Utilities`, `ColumnSides` | `UtilityRegulationTest` (`holdGates`) |
| The column with water | `ColumnBlockSolve`, `ColumnWater` | `FlowsheetAqueousColumnTest` (`theEthanolRectifierExampleRunsOnTheNetworkPackage`, on the bundled catalog) |
| The batch still | `BatchStillUnit`, `StillBatch` | `BatchStillUnitTest` (`aNaphthaWithItsDissolvedWaterIsOneLiquidAndBoils`) |
| The release pressures a storage vessel reads | `VesselUnit`, `FlowThermo` | `ReleasePressureTest` |
| A fired heater's coils | `FiredHeaterUnit` | `PassageEndsTest`, `SampleReactionsTest` (`anUnsizedConvectionCoilReactsInTheSizedHeatersCoil`), `FlowsheetExamplesTest` |
| A cooling tower tile | `CoolingTowerUnit`, `SheetCompounds` | `CoolingTowerCompoundsTest`, `SheetSizingTest` (`aCoolingTowerIsSizedAtItsTilesGeometry`), `SteamGeneratorUnitTest` (`aTowersBlowdownHoldsItsTarget`, `planThreeEightsTowerAgreesWithTheWorld`), `CoolingTowerBasinTest` (the basin's ports, the closed loop, Size all's circulation) |
| A trickle bed on the sheet, its life and its rating | `TrickleBedUnit`, `ReactorSizing` | `TrickleBedUnitTest` (a diesel loses its sulfur and the balances close; rated and sent with its setup; a heater, bed and drum sheet solves, sizes and lands its reactor; an aged catalyst leaves more sulfur; no hydrogen, no run; a quench set is a flow; oxygen in the hydrogen burns), `TrickleBedLifeTest` (a zone ends at the first step `Regeneration.plugged` names, and the life reads that rule alone), `ReactorSizingTest` |
| A splitter, the adsorber set | `SplitterUnit`; `AdsorberUnit`, `SwingSteady`; the placeholder's `PurifierUnit`, `GasPurifier` | `FlowsheetUnitsTest` (`aSplitterTakesFlowsAndRefusesMoreThanArrives`, `aGasLoopOnSetFlowsFillsFromEmpty`); `AdsorberUnitTest`, `AdsorbentTrialTest`, `PurifierUnitTest`, `GasPurifierTest` |
| A boiler drum, the shell boiler, a kettle in steam service | `SteamDrum`, `ShellBoilerUnit`, `ExchangerUnit` | `SteamGeneratorUnitTest` (the blowdown share, mass and energy closed, the sheet's hardness, a fixed feed, a refused feed, a tagged water, `aKettleInSteamServiceRaisesSteamFromItsTubesHeat`, `aDrumFedShortBoilsDryAndClosesEnergy`) |

## Traps

- `ColumnBlockSolve` keeps the last state, so each pass starts from it; a Stop drops it (`FlowsheetRun.cold`), and the
  next run's column takes the learned start.
- `Report.Start.LAST` is reported for any warm seed the block holds, also a wet one that `ColumnSolve.warm` then drops.
- A heat side is a calculation of its own: heating the feed of the same column from a pumparound is no loop.
- `CoolerUnit`'s Air or Water is a sizing type only; the run's law is the same for both.
- `TopologyCompiler.Kind.TURBINE` maps to the turbine tile; `MOTOR`, `GENERATOR` and `GEARBOX` stand on it as
  DRAWING_ONLY and size nothing (`FlowsheetCatalog.DRIVER`). The diverter valve is the splitter.
- A kettle in steam service has no tile of its own: it is the `kettle` tile with `service` `steam`. Its drum's readings
  are on its shell calculation's report (`<id>/shell`), not the unit's.

**Snapshot:** `e88b2d8d1`, 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption).
