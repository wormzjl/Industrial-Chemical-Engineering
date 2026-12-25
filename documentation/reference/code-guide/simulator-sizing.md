# Process simulator: sizing, lamps, Auto, Size all, Send to block and Import

Up: [code guide](README.md) · the sheet and its run: [process-simulator.md](process-simulator.md) · the units:
[simulator-units.md](simulator-units.md) · the Sizing page: [simulator-screen.md](simulator-screen.md)

## Read this when

- A Sizing row or lamp is wrong, or an Auto size or Size all picks the wrong equipment.
- A pressure path or a line size disagrees with a hand calculation.
- A pump's NPSH, a tank's roof, a compressor's discharge temperature or an ejector's capacity reads wrong.
- A trickle bed's rows on the Sizing tab or its door's Equipment page read wrong, or you expect Auto to size one.
- A shell boiler's rating, a steam kettle's or a pumparound kettle's rows, a feedwater path or a tower's cycles read wrong.
- Send to block or the constructor's Import misbehaves, or a sent design will not land.
- A new equipment kind must name its size class (`SizingCoverage`).

## What it does

Sizing turns a steady run into real equipment. `SheetSizing.rate` rates every unit and line of the sheet against the
`Limit` rows (red Must, yellow Should, green), on the same view of the sheet's compounds the run used. A unit's sizer
gives one `UnitSize` per buildable size, a `rate` function and an `auto` search; Auto (`Selection`) proposes the smallest
size that rates well with the owner's 20 % spare, and the player may keep a Fixed size instead. `Proposal.sizeAll`
applies every Auto size to a copy of the sheet and re-runs once, warm, where a size moves the run. Pressure paths run
from each set pressure through every line and unit side to its taker. `SheetSizing.designs` is the list Send to block
hands to the block, from which the equipment constructor imports.

The Materials tab (`science/flowsheet/metallurgy/SheetMetallurgy`) rates each unit with a wall for the four materials of
construction on the same run, by the world's own laws (`CorrosionLaw`, `ErosionLaw`; [integrity.md](integrity.md)). Its
choice is a sizing fact, and Send to block builds each structure of it.

## Class map

**`science/flowsheet/sizing/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/)). Lines at
the snapshot. "pp" = package-private.

| Class | Role | Lines |
|---|---|---|
| [`SheetSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/SheetSizing.java) | The whole sheet sized and rated, in the physics' order: `rate` (cheap, no trial columns), `pass`, `designs` (a steam kettle's and a pumparound kettle's service, `pumparoundKettle`; a shell boiler's heater), the entries and results, `PumparoundMember`, `tower` (a cooling tower at its tile's geometry) and `treated` (its `TOWER_CYCLES` row), `Sizing.steamService`, `drum`, `shellBoiler`, `steamKettle` (also by sheet and id: a door's steam kettle or a pumparound kettle) | 884 |
| [`Proposal`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Proposal.java) | Size all: `sizeAll` (each fed tower's circulation first, `circulations`, with a warm run on it; every Auto size on a copy, its column doors and member counts with it, one warm re-run where a size moves the run), `applied`, `pruned` | 192 |
| `BlockSizing` (pp) | One sizing's column and its block: the column at its diameter, then its members and their lines; the first trial warm from the run's `Report.Warm`; a pumparound kettle's load and rows (`kettle`, `kettleRows`, `POOL_BAND` 0.5 K), on the steam kettle's sizes (`SheetSizing.Sizing.steamKettle`) | 287 |
| `PathWalk` (pp), [`PressurePath`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/PressurePath.java) | The pressure paths from each stream that starts one (a shell boiler's outlets among them; a drum's feedwater ends at `P_high`); one path: available, lost, spare (bar), `spare()`; a held fired heater ends one at its set and starts one at its outlet | 375, 75 |
| [`SizedPassages`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/SizedPassages.java) | A sized unit's passages: the world's own law of each at flow times a stream's rate, read by the sizers and the run alike; `tube`, `shell`, `bank` with a design deposit `rf` (the narrowed passage) | 319 |
| [`Limit`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Limit.java) | Every rated row with its bound, unit and source (enum; `Kind` MUST, SHOULD, RULE; `Rank` CLOSEST, QUIET, PAID); the name is the stable id; a value changes here and nowhere else | 466 |
| [`Bound`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Bound.java), [`Lamp`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Lamp.java) | A row's ceiling, floor or band (one number, `Step` steps along an axis, or given); a row's state, NONE < GREEN < YELLOW < RED | 121, 13 |
| [`Rating`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Rating.java), [`Reading`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Reading.java) | What one size does against its limits; one limit read on one size | 87, 41 |
| [`Selection`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Selection.java) | Auto: a search over sizes calling the rate function a Fixed size is rated by; a failed trial is a rating, not an exception | 66 |
| [`UnitSize`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/UnitSize.java), [`UnitType`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/UnitType.java) | A unit's size, Auto's or the player's (`shape`: what the constructor can build; `fact`: false for a size that follows from the sheet, a column's, a valve's or a cooling tower's, never written to the facts); what a tile with one function is built as | 61, 38 |
| [`SizingFacts`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/SizingFacts.java), [`DesignBasis`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/DesignBasis.java) | What the player keeps of sizing (facts of the sheet): the design basis, each item's mode, type and size; the basis's four entries (`DEFAULT`: 1.10 design flow, 50 m line length, 60 K pumparound fall, `waterHardness` 110 mg/kg, `FoulingLaw.INTAKE_HARDNESS`, at most `MAX_WATER_HARDNESS` 0.05 kg/kg; `withWaterHardness`) | 189, 40 |
| [`LineSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/LineSizing.java), [`Service`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/Service.java) | A line's bore and runs (`rate`, `auto`; usual sizes to 0.95 m, `Limit.LINE_BORE`; a line end at a unit keeps the nozzle's largest, `LINE_NOZZLE`), its drop on the network's viscosity; what a line carries, which picks its rows (the stream gives it, the player may choose; a pump's suction is boiling within `SERVICE_BOILING` 0.3 bar of the world pump's edge, the larger of the vapour pressure and the clean zone's edge, so a gas dissolved in a cold liquid counts only through that edge, D16 of batch 2026-12-10-test-world-utilities) | 188, 134 |
| [`ColumnSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/ColumnSizing.java) | A column's diameter in the world's half metres, each rated by the real solver (`ColumnSolve.calculate`, the sheet's `ColdStart.LEARNED`); no sizing fact (`fact` false: the door's diameter); `kettleFeed` and `kettleBoiled`, what a kettle reboiler boils and the hottest point it boils at, which the kettle's rating and the run's steam rule read (D11) | 249 |
| [`PumpSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/PumpSizing.java) The Pump tile's two types (`type`: Auto's choice): the smallest discharge whose rated flow fits the window (`Size`), or the smallest plunger pump model that holds the spared flow (`Plunger`, `autoPlunger`); `Duty` (flow, head, shaft power, NPSH3, proposed motor; `plungerDuty`), `Load` (`mostHead`, m: the bare pump's 2 MPa as head of the reference liquid, 204.5 m; `npsh`, `edge`, `boils`, `reducedDensity`, `pressure`, `exponent`) | 363 |
| [`CompressorSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/CompressorSizing.java) | The type by its inlet flow, then the smallest frame; stages here alone; the discharge one stage's polytropic estimate on the world's exponent | 152 |
| [`TurbineSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/TurbineSizing.java) | A steam turbine's design point, rated power, inlet steam class and exhaust | 105 |
| [`ExchangerSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/ExchangerSizing.java) | An exchanger or a kettle on `ExchangerRating`, over shells, shell sizes, tubes and the `ExchangerType` catalog (a kettle Standard only); rated on each side's design deposit (`Load.tubeFouling`, `shellFouling`); `Load.bath` (a steam kettle's tubes against its drum); `rate` and `auto` with extra rows per size (`more`); `steamAuto` over `STEAM_KETTLES` (a steam kettle's sizes: from the 1.25 m shell, each with its shell's tubes) | 292 |
| [`AirCoolerSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/AirCoolerSizing.java), [`CoolerSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/CoolerSizing.java) | An air cooler, the least face within its drop, `fans`, its tubes' design deposit (`Load.fouling`); coolers on air and tower water | 177, 96 |
| [`HeaterSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/HeaterSizing.java) | A fired heater: a vertical while the largest vertical holds the design duty with the spare, else a cabin | 102 |
| [`DrumSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/DrumSizing.java), [`TankSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/TankSizing.java) | A drum (lying with a boot for a second liquid) from the least diameter of its orientation (`EquipmentShape.minDiameter`: 1 m standing, 1.5 m lying), its gas and settling rows read on the world's law (`Separation.gasLimit` at half full, a short standing drum's limit lower, a Fixed size's demister doubling it, Auto's sizes pad-free; `Separation.numbers`); a storage tile (floating roof, fixed roof or sphere by the storage pressure) | 202, 126 |
| [`ValveSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/ValveSizing.java) | A control valve on its inlet line's bore; no sizing fact (`fact` false) | 52 |
| [`EjectorSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/EjectorSizing.java), [`VacuumPumpSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/VacuumPumpSizing.java) | The suction bore whose world set holds the spared load; the type, then the smallest model whose capacity at the suction holds it | 99, 81 |
| [`FlareSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/FlareSizing.java), [`ChimneySizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/ChimneySizing.java) | The tip that passes the design flow; the exit diameter and the height on the constructor's grid | 87, 92 |
| [`PrimeMoverSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/PrimeMoverSizing.java), [`StillSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/StillSizing.java) | The smallest engine or turbine model whose rated fuel holds the fuel heat; a batch still's pot from the constructor's list, with its heater, worm and column | 78, 138 |
| [`CoolingTowerSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/CoolingTowerSizing.java) | A cooling tower at its tile's own geometry (`Size.of` the tile's `CoolingTowerUnit.geometry`): an induced bank's cell width, fill depth, columns and rows, or a natural shell's diameter and height | 53 |
| [`SteamGeneratorSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/SteamGeneratorSizing.java) | A steam generator's drum rows: a shell boiler's `Size` (its rating, W; `shape` the least of `drums`, the kind's diameters at their default length; `area` the rating over `ShellBoilerDesign.RATED_FLUX`), `Load` (design steam, blowdown, h_g − h_f(105 °C) with a fired drum's h_g at its outlet pressure (D9), scale), `rows`, `kettleRows`, `scaleHours`, `rate`, `auto`; `EXCESS` 1.2, `KETTLE_SCALE`, `KETTLE_FILM` | 157 |
| [`AdsorberSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/AdsorberSizing.java) | An adsorber set: `Size` (a bed's diameter, the beds; `fact` false for a swing set's door), `rateSet` (a swing set on its run's speeds); the placeholder purifier's `Load` (the feed at design flow, m³/s), `rate`, `auto` | 69 |
| [`ReactorSizing`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/sizing/ReactorSizing.java) | A trickle bed as its door sets it up, rated and never sized: `Size` (the `ReactorDesign` with each zone's catalyst at 0 kg; `shape` through `ReactorLayout` on its least skirt; `fact` false), `Load` (the zones filled, each one's `Pellet` and whether its support is acid, the run's readings), `rate`; `RISE` 30 K, `RISE_ACID` 20 K; no `auto` | 165 |

**`science/flowsheet/metallurgy/`**: [`SheetMetallurgy`](../../../src/main/java/com/wormzjl/icheme/science/flowsheet/metallurgy/SheetMetallurgy.java)
(the Materials tab's rows: `rate(sheet, run, thermo, sized)` per unit, `ratings`, `auto`, `trim`, `lamp`, `designFouling`,
`digest(standard, stream, thermo)`, a column's `spots`, `hardness`; 453 lines). It
sits beside `sizing/` rather than in it: it reads the run's streams and the sizing's line speeds, writes no size, and
imports `science/integrity`, which nothing in `sizing/` needs.

Outside the package: [`science/equipment/SentDesign`](../../../src/main/java/com/wormzjl/icheme/science/equipment/SentDesign.java)
(one sent unit design: tag, member, count, shape, column; 38 lines) and
[`world/level/block/entity/SentDesignTags`](../../../src/main/java/com/wormzjl/icheme/world/level/block/entity/SentDesignTags.java)
(its NBT, `wrap` and `unwrap` the packets' list; 107 lines).

## Main flow

1. **Rate** (`SheetSizing.rate(sheet, run, thermo)`, on the runner's thread after a steady run, or quietly 10 ticks after
   the last edit): the units that read no line first (a column with its members, `BlockSizing`), then lines
   (`LineSizing`), pressure paths (`PathWalk`), and pump NPSH and valve bores last; each item rated by its sizer's `rate`
   at its Fixed or Auto size; lamps from the rows.
2. **Auto** (`Selection`): the sizer's sizes in order, those holding the need with `Limit.AUTO_SPARE` first, the smallest
   that rates well.
3. **Size all** (`Proposal.sizeAll`): first, each cooling tower whose makeup is a sheet feed gets its door's `flow` (the
   circulation) from the heat it took at the cooling water's range, `|duty| / (h(T + 10 K) − h(T))` per kg at its cooled
   water's `T` (`Proposal.circulations`), and the sheet runs once warm on it before anything is sized; then every Auto size
   applied to a copy of the sheet; where a size moves the run (a column's diameter, sized drops) one warm re-run; a run
   that is not steady sizes nothing; the result is one undoable edit.
4. **Send to block**: `SheetSizing.designs` gives one `SentDesign` per sized unit (valves left out, at most 64; a pump as
   `PumpSizing.built`, with its duty and design speed; a sheet's kettle in steam service and a column's pumparound
   kettle with `EquipmentShape.Service.STEAM_GENERATOR`; a shell boiler with its door's heater, `withBoilerHeater`, the
   grate where the door is refused), sent as
   `simulator_send_designs`; the server takes the list whole from the holder and replaces the earlier one.
5. **Import**: the constructor asks the nearest simulator within `EquipmentNetwork.IMPORT_REACH`
   (`EquipmentConstructorBlockEntity.simulator`) for its list: the saved column design first, then the sent designs; the
   player picks one and the constructor lands it ([equipment-structure.md](equipment-structure.md)).

## Contracts

- **Lamps.** MUST is red when broken, SHOULD yellow, RULE picks a type or a service and lights nothing. A unit's lamp is
  its worst row; a sheet's is its worst unit. The lamps read the bare need, so a sized unit is green with room. Lamps
  are state, never saved.
- **The spare.** `Limit.AUTO_SPARE` (RULE, at least 20 %, the owner's "always have enough excess") is what Auto adds to
  exchanger, kettle and air-cooler surface, heater duty, type and cabin count, compressor displacement, and a shell
  boiler's capacity (its rated load S_cap/1.2, `SteamGeneratorSizing.EXCESS`).
  `PATH_EXCESS` and `EJECTOR_MOTIVE_SPARE` (SHOULD, 20 %) are spares on a path and on motive steam.
- **One rule.** Auto calls the same `rate` a Fixed size calls, so an Auto size is never rated by another rule.
- **Paths.** A `PressurePath` runs from a set pressure through every step to its taker; `spare()` feeds the heater's and
  the valve's sizing; `PATH_SPARE` (MUST, at least 0 bar) is red where a supply cannot reach its taker, a steam row's
  tray included. A boiler drum's feedwater (a shell boiler's `feed`, a steam kettle's `feed`) must reach `P_high`,
  `BoilerLaws.high` = 1.1 times the drum's set; a shell boiler starts its outlets' paths, as a drum does. A fired heater with a
  coil outlet pressure ends the path that reaches it at that set, its pass valves the taker: the coils are steps at design flow
  from the inlet their law needs there (`PathWalk.heldLoss`, through a direct crossover `pair`: convection coil, crossover line,
  radiant coil), and `HEATER_SPARE` reads that path's spare. A new path starts at the heater's set outlet. `SheetSizing` rates
  only a valve taker on `ValveSizing`.
- **Columns.** `ColumnSizing` tries half-metre diameters with real solves; a trial that does not solve is red on
  `COLUMN_SOLVES`. A column with a vacuum pump has a `vacuum_pump` member in `BlockSizing`.
- **Pumps** (`PumpSizing`): the discharges are the constructor's list (`UnitSize.grid` reads `UnitDesign.sizes()`):
  `UnitRatings.PUMP_DISCHARGES`, 0.05, 0.065, 0.08, 0.1, 0.125, then 0.15 to 0.6 m by 0.05; the Sizing tab writes a
  discharge to the millimetre where it is off the hundredths (`SizingPage.discharge`). NPSH available over the liquid's p_v, or over zero pressure where it has none;
  `PUMP_NPSH_WORLD` against the greater of the clean zone's edge and 0.85 NPSH3 (`ReleasePressure.limit` as heads over
  p_v; no row where neither exists), `PUMP_NPSH` against NPSH3 plus its margin. NPSH3 is the built pump's own law
  (`requiredNpsh(size, flow, head)`): rated at the bore's flow at its design speed `builtSpeed(size, flow, head)`: for one
  stage the duty speed (`Npsh.dutySpeed`, owner D21, rated NPSH3 at most 3.3 m) rounded down to the constructor's 100 rpm
  grid, 2950 rpm up to 0.0275 m³/s, 1000 rpm at 0.2 m³/s; for more than one stage (the design head over the curve's share,
  `share`, above 300 m) 2 poles. `built(Size, Duty)` rates the bore at the design head over that share and gives the pump
  its speed as its base speed (none at 2950 rpm). `PUMP_HEAD` (MUST) reads the design head against `PUMP_MAX_HEAD`
  (3,000 m) times the share, red exactly where `built` falls back to the bare shape. The Build list (`SizingPage.buildText`)
  reads the rated flow and head, the discharge and the speed, and the stages where there are more than one
  (`pump_duty_stages`).
  A drum liquid saturated with gas has the head over its vapour pressure. On one dense suction (`State.dense()`) `PUMP_DENSITY` (SHOULD) reads its reduced density
  against 0.86, the lightest suction pumps run on carbon dioxide; no other suction reads it.
- **Plunger pumps** (`PumpSizing.Plunger`, the Pump tile's `PLUNGER` type): `PUMP_RATED` reads the spared flow against
  the model's displacement times its clearance's share at the rise (`PlungerPump.volumetricEfficiency` on `Load.pressure`
  and `Load.exponent`), `PLUNGER_RISE` (SHOULD) the rise against the relief rise, 25 MPa; no head, density or NPSH
  row. The duty's shaft power is Q times the isentropic work over 0.88 (Q·ΔP on a load with no suction pressure). Auto (`PumpSizing.type`) takes a plunger pump at most 100 m³/h where the
  head is above the centrifugal casing's (`Load.mostHead`) or the suction is one dense fluid below 0.86, else the
  centrifugal pump. The player's type key acts on a Fixed item; a kept size gives its type (`UnitFacts.typeOf`).
- **Release pressures** (`FlowThermo`, the world's rule on its own trial, a TP flash at the stream's temperature, from
  100 Pa to a ratio of 1.0005, no cache): `vapourPressure` (p_v, the compounds above their critical temperature left
  out), `zoneEdge` (E: at most the clean share of vapour), `storagePressure` (as much vapour as liquid by volume) and
  `roofStores` (storage pressure at most `ROOF_STORAGE`, which `Limit.ROOF_BUBBLE` reads). `TankSizing.Load` carries
  `storage` beside `bubble`: the type and both roof rows read the storage pressure, a sphere's design the bubble
  pressure; where the search finds none the tile reads its bubble pressure.
- **Compressors** (`CompressorSizing`): the world's law is one isothermal step, so stages live here alone; the discharge
  is one stage's polytropic estimate on the world's exponent (`CentrifugalCompressor.sigma` at its default efficiency,
  the heat capacity ratio as the network reads it), cooled back to the suction between stages. `COMPRESSOR_LIQUID` is a
  SHOULD row: a wet suction is compressed. A dense suction's liquid share is the world's, `100 w` on its liquid-like
  weight inside reduced densities 0.5 to 1.5. Its discharge exponent blends the ideal-gas one to the solved streams',
  `ln(T_out/T_in)/ln(ratio)`, by `w` (`CompressorSizing.Load.blended`): the ideal one to the bit at `w = 0`.
- **Dense suctions**: one dense fluid has no bubble pressure, and at its own temperature it never flashes, so the
  sheet's isothermal trial gives it no edge; into a pump it is `SUCTION_COLD` (`Service.of`). The world's isenthalpic
  E can still exist (carbon dioxide at 320 K and 15 MPa: 6.52 MPa). Above reduced density 0.5 (`Service.dense`, the
  screens' "Dense fluid" rule) it skips the vapour tests in either slot and takes the liquid branch (`DRAW`, `SUCTION_COLD`,
  `WATER` by its own water share, or `LIQUID`): dense-phase lines run at liquid speeds, and the class changes where the word
  does, at 0.5, not at the slot rule's 1.
- **Turbines** (`TurbineSizing`): rated power from `MachineDuty.POWERS` with `Motor.SPARE`, the lowest steam class whose
  header holds the inlet, the nearest exhaust of `MachineDuty.TURBINE_EXHAUSTS` (below the LP header); rows `TURBINE_SPARE`, `TURBINE_INLET`,
  `TURBINE_EXHAUST` (a tile exhausting at or above the LP header is red: no turbine is built for back pressure).
- **Ejectors** (`EjectorSizing`): a bore rated on the world's set at the sheet's motive pressure (`Load.motivePressure`;
  `Size.capacity` = `SteamEjector.capacity` with all its steam); Auto takes the smallest bore whose capacity holds the
  spared load; `VACUUM_SPEED` is smooth below its edge (`Bound.Step` with an exponent), its reading v(P_s) times load
  over capacity.
- **Exchangers** (`ExchangerSizing`): the candidates span the `ExchangerType` catalog (Standard and the crossflow
  types; a kettle has no crossflow shell). A crossflow candidate's surface comes from its own routing; an unreachable
  duty is a failed rating. The type travels with the size into sent designs, Import and column member choices.
- **Air coolers** use a bay width on the constructor's 0.5 m grid for both Auto selection and manual resizing. A new bay's length is twice its width. Bank counts and the across and series counts are separate arrangement settings. Fixed sizes already saved with a different length keep their dimensions until their bay width changes. `AirCoolerSizing.fans` gives the fan speed (0..1) that holds the load on the chosen face. Power goes
  with the cube of the speed; `Sized.fanPower()` is the sheet's total.
- **Design fouling**: each heat side is rated dirty, at the deposit the
  world's walls grow towards on its service (`SheetMetallurgy.designFouling`: `FoulingLaw.asymptote` of the hotter
  end's digest and solid share, the arriving (colder) end's hardness, `SheetMetallurgy.hardness`: the stream's tags, or the
  basis's `waterHardness` where it states none; a kettle's pool none; no side boils dry on a sheet). `Load.tubeFouling`, `shellFouling` and `AirCoolerSizing.Load.fouling`
  carry it: the curves take `ExchangerRating.Side.fouled`, the air cooler `HeatSides.airFilms(fans, fouling)`, and the
  design drops the narrowed passages (`SizedPassages.tube`, `shell`, `bank` with `rf`). The run's drops stay the clean
  plant's. A clean service (gas, steam, a light clean liquid) rates as before; a fired heater sizes on its duty and
  reads no film.
- **Stills** (`StillSizing`): the pot from the constructor's list; the heater at 25 kW/m², the worm at the full boil-up
  plus 20 % at 40 K, the column at an F-factor of 1.5 Pa^0.5; one fill threshold, `BatchStill.FILL`.
- **Desalters** (`DesalterSizing`): a sized desalter is built at the run's operating point (`built(size, rating)`: the rating's `operating_pressure`, `feed_rate` and `wash_ratio` where each lies in the shape's range, shape fields 19), so its built-in valves hold the sheet's sets by default. The size is the least plan area on the constructor's grid whose water settles at a number of at least 15 at design flow (`Limit.DESALTER_SETTLE`, 94 % of the water settled; `DesalterField.numbers`, the field's drops, the run's held state heated by its power); 110 to 150 °C and 3 to 8 % wash water as Should rows; the field's power read against the transformer's rating.
- **Chimneys** (`ChimneySizing`): the smallest diameter passing `AUTO_SPARE` over the design flow at the form's velocity,
  within 7.5 to 30 m/s and the 100 m/s cap; the GEP height (2.5 times the structure's, at least 10 m) within the form's
  range. **Flares**: the tip that passes the design flow with the spare. **Prime movers** and **vacuum pumps**: the
  smallest model that holds, spare first.
- **Cooling towers** (`CoolingTowerSizing`): the tile's parameters are the tower's geometry and the run cooled on that tower,
  so the size is the tile's own (`SheetSizing` `tower`), whatever the item's mode: no Auto search and no Fixed size, no
  sizing fact (`UnitSize.fact` false, as a column's and a valve's), and Send to block stores the tower the run ran. Its rows
  are `UNIT_SHAPE` and `TOWER_CYCLES` (MUST, above 1: the run's `cycles`, `SheetSizing.treated`). The Sizing tab shows the geometry as meters under the constructor's tower labels; it is changed on the
  tile's door.
- **Trickle beds** (`ReactorSizing`, `SheetSizing` `reactor`): the player lays the reactor out on the tile's door and the
  sheet only rates it, so its size is the door's setup whatever the item's mode: no Auto search, no Fixed size, no sizing
  fact, and Size all leaves it as it is. A door that does not read, or a zone naming a catalyst the sheet's library lacks,
  gives no size and no rows. `Load.of` fills each zone to its height (`TrickleBedUnit.filled`) and takes the unit's
  readings from the run; a run that read no pressure drop rates `Rating.NONE`. A row that has one value a zone or a valve
  shows the one nearest its limit; a zone with no catalyst is not read, though its drop counts for the zones under it.

  | Row | Kind | What it reads | Limit |
  |---|---|---|---|
  | `UNIT_SHAPE` | MUST | the shape the setup builds | the constructor builds it |
  | `REACTOR_CRUSH` (kPa) | MUST | the pressure drop from the bed's top to a zone's bottom | that catalyst's `Pellet.crushStrength` |
  | `REACTOR_LIMIT` (°C) | MUST | a zone's outlet temperature | that catalyst's `Pellet.limitKelvin`, where it sinters |
  | `REACTOR_TRICKLE` | MUST | 1 where a liquid and a gas enter the top zone, every zone with catalyst is wetted and the effluent still holds a gas, else 0 | 1 |
  | `REACTOR_WETTING` | SHOULD | the least wetted share of a zone's catalyst | at least `BedSolve.LOW_WETTING` 0.8 |
  | `REACTOR_RISE` (K) | SHOULD | a zone's temperature rise | 30, or 20 where the support cracks (`CatalystSupport.kernel`) |
  | `REACTOR_QUENCH` (kg/s) | SHOULD | the flow an injecting distributor took, its share of the wired quench | its valve's capacity |

  The shell's own pressure and temperature are not rated, and no row bounds the hydrogen's partial pressure: those are
  readings on the door. The rows show on the Sizing tab, whose door gives the diameter, the zones' count and the bed's
  height as meters, and on the reactor designer's Equipment page while the run is on show for that unit
  (`ReactorGlass.limits`, [simulator-screen.md](simulator-screen.md)). On a pressure path (`PathWalk`) the effluent starts
  one at the outlet's set. The feed and the hydrogen each end one that must reach the set plus the whole bed's drop, the
  quench one that must reach the set plus the drop of the zones under the first distributor that took any. Send to block carries the setup
  (`SentDesign.reactor`) with the zones at 0 kg, and the constructor builds it (`ReactorLayout`,
  [equipment-designs.md](equipment-designs.md)). The unit and its readings: [simulator-units.md](simulator-units.md).
- **Adsorber sets** (`AdsorberSizing`, the `swing_adsorber` tile; batch 2026-12-25-pressure-swing-adsorption, S1): the product
  depends on the beds, so the set is its door's, as a reactor's is (`Size.fact` false): Auto proposes nothing, and Size all
  leaves the beds and the diameter. `ADSORBER_LIFT` (SHOULD, at most 0.6) reads the run's gas speed over a bed on feed
  as a share of the speed that lifts the pellets, at the run's flow. The reading `least_diameter` on the door says which
  size would meet it. A door the run refused sizes nothing. On a pressure path the feed ends one at the product's set plus
  `AdsorberUnit.PRESSURE_DROP` (no bound where none is set), and both outlets start one. Send to block carries the shape
  alone.
- **The placeholder gas purifier** (`PurifierUnit`, type `adsorber`, off the palette): one bed works while the others regenerate, so
  `ADSORBER_SPEED` (SHOULD, at most 0.1 m/s) reads the whole feed at design flow over one open bed. The figure is a choice
  for the placeholder unit, and the size changes nothing in the run. Auto takes two beds (`BEDS`) of the least diameter on
  the constructor's grid that meets it. On a pressure path the feed ends one at the product's set plus
  `GasPurifier.PRESSURE_DROP` (no bound where none is set), and both outlets start one. Send to block carries the shape
  alone: the player types the built unit's product pressure.
- **Steam generators** (`SteamGeneratorSizing`, `SheetSizing.drum`). The drum's load is the run's readings at design flow
  (`SteamDrum.read`) and h_g − h_f(105 °C) with h_g at the world's release floor, a fired drum's outlet pressure
  (`SteamDrum.ratedEnthalpy` of its `outlet_pressure`, its set less 0.2 bar; D9 of batch 2026-12-10-test-world-utilities,
  batch 2026-12-11-boiler-one-pressure); its capacity is the
  world's, S_cap = rating/(h_g − h_f(105 °C)) (`BoilerLaws.capacity`). Rows (t/h): `BOILER_CAPACITY` (MUST, design steam within
  S_cap), `BOILER_RATED` (SHOULD, within S_cap/1.2), `BOILER_BLOWDOWN` (MUST, the design blowdown within
  `BoilerLaws.BLOWDOWN_BOUND` 0.1 S_cap), and where the heated area is known `BOILER_SCALE_LIFE` (SHOULD, the process hours
  to `FoulingLaw.FOULED`, FOULED ρ_s k_s A/ṁ, at least `WallState.DEFAULT_YEAR_PROCESS_HOURS` 500 h). A shell boiler's size
  is its rating (`SteamGeneratorSizing.Size`); Auto takes the least of the kind's drums at their default length (1.2 by 4 m,
  0.59 MW, to 3.8 by 9 m, 13.3 MW; the length follows the diameter) whose rated load holds the design steam first; its heated area is the rating over
  `ShellBoilerDesign.RATED_FLUX` (26 kW/m²). On the reference boiler (5 t/h at 10 bar, 110 % design flow) Auto takes the
  2.8 by 7 m drum, 5.603 MW. A kettle in steam service (`SheetSizing.steamKettle`) rates its tubes against its drum as a
  bath at T_sat (`ExchangerSizing.Load.bath`) through `KETTLE_FILM`, the boiling film in series with the drum's scale at
  `KETTLE_SCALE` (FOULED), and adds `kettleRows`: the drum rows on the duty it takes at design flow (its S_cap is that
  duty over the latent heat h_g − h_f(set), `SteamDrum.latentEnthalpy`, as the world's stream-heated drum, so
  `BOILER_CAPACITY` holds every feed below saturation), with no `BOILER_RATED` row; its spare is its surface's. It has one size, its shell, from the 1.25 m shell
  up (`KettleDesign.minSize(STEAM_GENERATOR)`), its tubes the length its shell gives: Auto draws only those sizes
  (`ExchangerSizing.steamAuto`, `STEAM_KETTLES`), and the page shows no tubes entry and steps the shell on the steam sizes
  (`SizingPage.steamKettle`, `stepped`).
- **Pumparound kettles** (`BlockSizing.kettle`, `kettleRows`). A pumparound whose door row's `cooler` is `kettle` is
  sized with the pumparound on the tubes, from its draw to its return, against a pool of water boiling at T_sat of its
  `steam_pressure`, as much water as the duty boils, read 0.5 K under and over T_sat (`POOL_BAND`): `ExchangerSizing.Load.of`
  with `kettle` true, the steam kettle's sizes (`SheetSizing.Sizing.steamKettle`, `ExchangerSizing.steamAuto`) and the flux row. Two rows join its cooler: `KETTLE_DRAW_APPROACH` (MUST, the draw
  over T_sat above `HeatSides.WATER_APPROACH` 5 K, where the world's kettle takes any heat) and `KETTLE_RETURN_APPROACH`
  (SHOULD, the return over T_sat at least `HeatSides.KETTLE_APPROACH` 20 K). Send to block sends that member kettle in steam
  service (`SheetSizing.pumparoundKettle`).
- **Materials** (`SheetMetallurgy`). A unit with a wall (`WALLED`: the types that build a structure with a fluid device,
  columns included) is rated on every stream on its ports, the worst governing: `CorrosionLaw.inside` per stream, plus
  `ErosionLaw.wall` on a heat side (`HEAT_SIDES`) at its line's sized speed. A stream with tags (a crude that states its
  contents) is digested as the world digests a stock (`StockDigest.of`, the function `Integrity` calls: sulfur and acid
  per kg from the tags, the strong acid's and base's ions and the caustic, water's product for the pH); a stream without
  tags on the standard's static contents. A column is one wall, read at its spots as the world's
  running column (`spots`: `ColumnParts.read` on the stream on its feed port as it enters, its own flash's liquid oil
  and free water, then its products by port,
  overhead the off gas, water the sour water, the draws in the door's order; the top from the V3 inspection through
  `ColumnPartsInput`, the reflux in moles over the distillate's oil). Each material's rating is `ColumnParts.rating`, its
  worst spot's (`CorrosionLaw.inside` alone), with that spot's mechanism, wet flag and pH (`Rated.wet`, `Rated.ph`); no spot
  is named, and Auto reads those. Lamps green at most 0.1 mm/y, yellow (amber)
  at most 0.5, red above; life `WallState.lifeProcessSeconds` at `WallState.DEFAULT_YEAR_PROCESS_HOURS` (500, the server's default: the
  client reads no server setting). Auto: the cheapest green material, else the least rate, the cheaper on a tie. A control
  valve rates its trim (`ErosionLaw.trim` at the run's drop, the inlet's density and inert solids); mixers, splitters and
  filters get no row; the corrosive air is not rated. The rows are computed on the runner's thread beside every rating
  (`SimulatorRunner.Engine.materials`, `Rated.materials`) for all four materials, so a choice changes facts only. The
  choice is `SizingFacts.UnitFacts.material` (null for Auto), saved by name; an unknown name reads as Auto and stays
  beside the row. `SheetSizing.designs(sheet, sized, material)` sets each fluid-device or column shape's material by its
  unit (a member by its block); the two-argument form uses the Manual choice, else carbon steel.
- **Saved names.** `SizingFactsFile` saves each kind's size by name (`STEAM_TURBINE`, `CHIMNEY`, `VACUUM_PUMP`,
  `PRIME_MOVER`, `PLUNGER_PUMP`, `SHELL_BOILER` with its `rating`, `ADSORBER` with its `diameter` and `beds` among them): a new kind is a new name, no format change.
  The basis's `water_hardness` is written only where it differs from the default. Member keys are `Members`' saved names.

## Laws and constants

Every limit's value is a `Limit` constant (its `Bound`, its unit, its source text); `DesignBasis.DEFAULT` holds the
design flow factor, the line length, the pumparound fall and the sheet's water hardness. A drum's limits are the world's
`BoilerLaws` constants (`BLOWDOWN_BOUND`, `HIGH_FACTOR`, `KAPPA`, `SCALE_DENSITY`, `SCALE_CONDUCTIVITY`, `BOILING_FILM`);
`ShellBoilerDesign.rating` is 130 kW per m³ of shell. The physics of each law is the world's
([fluid-laws.md](fluid-laws.md), [rotating-machinery.md](rotating-machinery.md),
[heat-exchangers.md](heat-exchangers.md)); sizing reads it through `SizedPassages` and the units' own models.

## Formats

Sizing facts are facts of the sheet (`SizingFactsFile`, in the flowsheet file); sent designs are facts of the block
(`SentDesignTags`; corpus `compat/simulator/designs-<n>.snbt`). Numbers: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| A row or lamp | `Limit`, the unit's sizer | `LimitTest`, `UnitSizingTest`, `CoolerSizingTest`, `TurbineSizingTest`, `SheetSizingTest` (the compressor's exponent, the ejector's motive pressure, `aCoolingTowerIsSizedAtItsTilesGeometry`) |
| Crossflow candidates | `ExchangerSizing` | `CrossflowSizingTest` |
| Steam generators, the water hardness | `SteamGeneratorSizing`, `SheetSizing`, `DesignBasis`, `SheetMetallurgy.hardness` | `SteamGeneratorUnitTest` (`aShellBoilerIsSizedOnItsCapacityAndRatedLoad`, `theScaleLifeIsFouledOverTheGrowth`, `aKettleInSteamServiceRaisesSteamFromItsTubesHeat`), `SheetSizingTest` (`aSheetsWaterSideDesignsOnTheStreamsOwnHardness`) |
| Pumparound kettles | `BlockSizing.kettle`, `kettleRows`, `SheetSizing.pumparoundKettle` | `SheetSizingTest` (`aPumparoundKettleIsSizedOnItsCurveAgainstItsDrumsSaturation`, `sendToBlockSendsAPumparoundKettleInSteamService`) |
| A trickle bed's rows, its size and what is sent | `ReactorSizing`, `SheetSizing` `reactor`, `designs` | `ReactorSizingTest` (a calm run meets every row; each row on its bound and past it, alone; the size is the door's, at 0 kg, and builds its reactor), `TrickleBedUnitTest` (`theBedIsRatedAsItsDoorSetsItAndSentWithItsSetup`, `aHeaterBedAndDrumSheetSolvesSizesAndLandsItsReactor`), `TrickleBedDoorTest` (`theLimitsHoldForTheRunShown`) |
| An adsorber set's rating | `AdsorberSizing` | `AdsorberUnitTest.theSetIsRatedAsItsDoorHasIt`, `PurifierUnitTest.sizeAllTakesTwoBedsForTheGas` |
| Lines and paths | `LineSizing`, `Service`, `PressurePath`, `PathWalk` | `LineSizingTest`, `ServiceTest` |
| The release pressures | `FlowThermo` | `ReleasePressureTest` (the sheet's p_v and E within 1 % of the world's PH readings) |
| The sample sheet | the whole stage | `CrudeUnitSampleTest` (`holdGates`: nested `SimulatorRunTest`, `LineSizingSampleTest`, `UnitSizingSampleTest`, `ColumnSizingSampleTest`, `SizeAllSampleTest`; filter `CrudeUnitSampleTest$*`), `SmallCrudeUnitTest` (`holdGates`) |
| Sent designs and Import | `SheetSizing.designs`, `SentDesign`, `SentDesignTags`, `EquipmentNetwork` | `SentDesignTagsTest` (the corpus), `ProcessSimulatorGameTests.aConstructorImportsTheNearestSimulatorsDesign` |
| The Materials tab | `SheetMetallurgy`, `MaterialsPage`, `MaterialsGlass`, `UnitFacts.material`, `SheetSizing.designs` | `MaterialSelectionTest`, `MaterialsPageTest`, `SimulatorTourTest`, `SampleMaterialsTest` |
| A new kind's size class | `SizingCoverage` (`src/test`) | `SizingCoverageTest` |

## Traps

- `SheetSizing.rate` runs no trial columns; Size all and the column's own rows do.
- The Sizing tab re-rates quietly: a lamp can change after an edit without a Run.
- The type of an exchanger (Standard or crossflow) is a sizing choice, not another tile.
- A sent list replaces the earlier one whole; the constructor imports from the nearest simulator only.
- A steam kettle's drum readings are on `<id>/shell`, the shell calculation's report; `SheetSizing.drum` takes the report id.
- A pumparound kettle changes nothing in the run: only `BlockSizing` and `SheetSizing.designs` read the row's `cooler`.

**Snapshot:** `1460e820a`, 2026-12-24 (batch 2026-12-23-test-world-hydroprocessing).
