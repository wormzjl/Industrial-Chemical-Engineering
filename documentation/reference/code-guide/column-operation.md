# Column operation: the split table, the cycle, conditions and solves (the plant layer)

Up: [code guide](README.md) · the running column in the engine (ports, accounts, fence, utilities, power, saves, the
tab): [column-run.md](column-run.md)

## Read this when

- A running column's status reads `LIMITED`, `UPSET` or `RE-SOLVING`, or a column alarm (`alarm_upset`,
  `alarm_off_table`, …) is raised, and you need to know which condition bound and why.
- A running column's product split, duties per feed, flood fraction or live drop look wrong.
- A solve was asked, refused or not asked again, and you need the drift band or the solve policy behind it.
- Where a running column's feed water goes (steam, distillate, on the axis), or a note says two liquids would settle.
- You change the split table, the cycle, a condition, a drift band, rule A or B, or the set points.

Not here: the tray solver ([column-v3.md](column-v3.md)), the parts check ([machine-assemblies.md](machine-assemblies.md)),
the condenser's wall ([heat-exchangers.md](heat-exchangers.md)), the island scheduler ([runtime-engine.md](runtime-engine.md)).

## What it does

A real column takes feed and steam and gives products at steady state after hours of holdup. The game does not march
its trays. One V3 solve gives a **split table**: the share of each component that leaves by each product, the duties
per mole of feed, and each product's state. Every cycle a running column takes the feed its inlet accounts hold, splits
it by the table and closes the energy on the condenser. Each limit (a short feed, steam or utility, a full product,
flooding, a member without power) allows a share of the set feed, and the lowest share binds; a condenser that would
depart too far from its solved duty trips the cycle. When the feed, the steam or the set points leave their **drift
bands**, a new solve is asked. This chapter is the plant layer, `science/plant/column` and `science/plant/port`: the
arithmetic, Minecraft-free and engine-free. The engine side, which holds the accounts, times the cycles and the solves
and plans the ports, is `runtime/fluid/ColumnOperation` ([column-run.md](column-run.md)).

## Class map

**`science/plant/column/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/plant/column/)) and
**`science/plant/port/`**. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`Port`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/Port.java) | `FEED`, `STEAM`, `OFF_GAS`, `SOUR_WATER`, `DISTILLATE`, `DRAW`, `BOTTOMS`; saved by name; `inlet()`, `gas()` | 20 |
| [`Setpoints`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/Setpoints.java) | The player's numbers, a fact: design and set feed rate, condenser temperature, reflux ratio; reboiler, steam, draws and pumparounds per mole of feed; `of(point)`, `withFeedRate` (capped at the design rate), `withCondenserTemperature`, `withRefluxRatio`, `withReboilerPerFeed`, `withSteamPerFeed`, `withDrawPerFeed`, `withPumparoundPerFeed` (a controller's plans, brief 17), `intensivelyDiffers`, `compatible` | 115 |
| [`PortConditions`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/PortConditions.java) | A port's pressure and temperature estimated from the design (`estimate`); a stage's pressure (`stage`) and a port's on a given tray interval (`pressure`) | 69 |
| [`SplitTable`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/SplitTable.java) | The table: `axis`, `products` (`Product`: port, index, recovery by component, temperature, pressure), `reboilerPerFeed`, `pumparoundPerFeed`, `condenserPerFeed`, `reference` (`Reference`), `held`, `condenserWaterPerFeed`, `waterBelow`, `airArea` (`FAN_STEPS` fan speeds), `flood` (`Flood`, `NONE`), `pumparoundDraw`, `sump` (`Sump`: the normal level's volume, `ColumnTrays.sumpVolume` of the solve's diameter, and the bottoms' liquid molar volume; `NONE` at a prescribed drop; `residence`, the bottom site's time, [column-run.md](column-run.md)); `Reference.pumparounds` (the duties per feed it was solved at); `of`, `split`, `perFeed`, `product`, `waterShare`, `waterTakes`, `airFeed`, `fans`, `withFlood`, `withPumparoundDraw`, `drawTemperature`, `bottomsTemperature`; `WATER_ALWAYS`, `WATER_NEVER`; on water trays `solvent` (`Solvent`: its `WaterTrays`, per product the shares bound and ionised, the ions' dissolved enthalpies, the strong ions, the oil, `idle`, `boiling`, `unboiled`), null on oil trays, `boils` | 615 |
| [`ColumnCycle`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/ColumnCycle.java) | One cycle as arithmetic: `Account`, `Rooms` (what each utility can still pass, the air's most feed, unpowered fans and pumps, the trays' capacity left `trays`, 1 clean; `NONE`, `withTrays`), `Step` (`conditions`, `binding`, `tripped`, `passing`), `step`; `TRIP_DEPARTURE` | 555 |
| [`Condition`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/Condition.java) | One constant per failure, each in one `Rank` (`NOT_READY`, `NOTICE`, `LIMIT`, `OFF_TABLE`, `TRIP`) with its status word. `Active` carries the condition, value, index and text. A full outlet also carries its port identity for the Operation readout. `binding`, `find`, `HIGH_LOAD_FRACTION`, `MAX_TEXT`, `RULE_A` | 154 |
| [`ColumnStatus`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/ColumnStatus.java) | `phase` and `line` from a condition list: one pure formatter | 78 |
| [`Refusal`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/Refusal.java) | Every Start and first-solve refusal as a constant with its text (`text(parameters)`): `FIRST_SOLVE`, `NO_NOZZLE`, `TOO_MANY_UTILITY_UNITS`, `NO_DRIVER` among them | 47 |
| [`DriftBands`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/DriftBands.java) | The bands and `Trigger`; `check` (a table's, and a reference's without the closure); `reference` (a refused state as a reference); `STRONG_ANION`, which the engine reads | 126 |
| [`ColumnSolve`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/ColumnSolve.java) | The worker's job: `Job` (with the pumparound duties it solves at, and the feed's and each steam's pressure: the design's stage pressures by default, `stagePressure`, `steamPressures`), `Taken`, `Steam`, sealed `Outcome` (`Solved` with `advisories`, warnings first, `MAX_ADVISORIES`, `drawCurves`: each pumparound's draw liquid, `drawCurve`, from `DRAW_CURVE_LOW`; `Failed` with `transientFailure` and, on water trays, the `unboiled` table; `Frozen`, a product holding a crystal); `run`; `frozen` (the crystal test of a product); `calculate` (the one V3 solve of a column's input, for the running column and the sheet's column block alike) with its `ColdStart` (`CLASSICAL`, `LEARNED`); `descend` (a column with pumparounds: the asked duties, then a ladder of others, then one rise in pressure), `PUMPAROUND_SHARES`; `lowered` (the side draws cut to what their trays bring), `DRAW_SHARES`; `warm` (the seed screen); `closure` (the condenser duty as the energy closure on one basis); `trim` (an air-then-water condenser's water share), `airArea`; `SUPERHEAT` | 958 |
| [`WaterTrays`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/WaterTrays.java) | What stands between the network's streams and water trays, worked out from the compounds' list alone: `may` and `heavier` (which liquid the trays hold; `hold` for a sheet), `freed` (a feed's ions as their gases), `apparent`, `homes` and `network` (what a liquid product binds and ionises, by the network's own law), `dissolved` (a molecule's enthalpy in the water), `loading`, `solutes`, `refuses` and the texts of what water trays do not take | 445 |
| [`Condensate`](../../../src/main/java/com/wormzjl/icheme/science/equipment/Condensate.java) | The player's fact beside the condenser's kind: `PARTED` by a reflux ratio, or `RETURNED` whole. With the condenser it gives the `Overhead` | 40 |
| [`SolventFeed`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/SolventFeed.java) | One amine or sour water solve's feed: its oil, V3's basis and flows, `specific` (the enthalpy its temperature is read by), `boiling`, `table` (the solved table as the network's), `price`, `notice` | 240 |
| [`ColumnWater`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/ColumnWater.java) | Where a column's feed water goes and whether its liquids settle, the one rule of the running column and the sheet's column block: `onAxis` (`SHARE`), `settling` (`TRACE`, `Settling`) | 118 |
| [`OperationView`](../../../src/main/java/com/wormzjl/icheme/science/plant/column/OperationView.java) | What the Operation tab shows: `Phase`, `conditions`, `accepted`, `Stream`, `Duty` (`DutyKind`; booked, and asked at the set feed: a pumparound's set point), `Solve`, `Trays`, `Wear` (tray fouling; the column's one wall: its wall left, the rate at its worst spot and its material, and that spot's mechanism, wet flag and pH; no spot named), `compositions`, `airCondenser`, `ejector`, `sourPh` and `Bottom` (the sump's residence time and each bottom record's `Conversion`, from the last cycle; `withReactions`), `contents` (each stream's `Tagged`: its readings and its carriers' own tags, the feed's held stock and each product's newest credit, `ColumnOperation.contents`, added by `FluidWorldAuthority.columnView` on the contents axis; only the sour water passes its water as free water, its pH the column's own from `TopSplit` (`Reading.withPh`), so the off gas shows no free water; the Operation page shows them under the compositions; `AssemblyNetwork` writes each stream's fifteen readings, the free water's four after the eleven), `held` (each set point a data-network controller holds, by its entry's key, the value in force in SI; `withHeld`, from `ControlService.columnHeld`, empty where the set points refuse the plans), `idle`, `binding`, `ruleA`, `refused` | 432 |
| [`PortAccounts`](../../../src/main/java/com/wormzjl/icheme/science/plant/port/PortAccounts.java) | The port arithmetic the column, the cut units and the batch stills share: `CYCLE_TICKS`, the one grid of the units' cycles (`cycleAfter`; `cycleAt` moves a saved tick onto it), `FENCE_TICKS`, `onIsland`, `onWorld`, `mass`, `less`, `idle`, `debit` (with `Overdrawn`), `keep` | 279 |

## Main flow

**One solve** (on a worker, asked by `ColumnOperation.request`):

1. `ColumnSolve.run(job, model, screen, checkpoint)`: `ColumnWater.onAxis` decides the list (with water, or without:
   `model.on(compounds, false)`); a V3 input with the design's trays and the set ratios times the feed taken;
   `ColumnSolve.calculate(input, seed, catalog, screen, ColdStart.CLASSICAL, checkpoint)`: `warm` keeps the last solve's
   seed only on the same basis and with no wet tray (a START solve has none); `V3ColumnCalculator.calculateWithStrategy`
   (`AGGRESSIVE`) under the catalog, warm from that seed, else V3's own classical cold chain. With pumparounds `descend`
   runs instead. After a cooling bound, a nonconvergence or a linear solve failure (`retried`) it tries the job's
   `fallbacks`, the set points' duties and the shares of them (`PUMPAROUND_SHARES`), and takes the first that solves. None
   of these tries rises in pressure ([column-v3.md](column-v3.md)). Where none solves, or the first failure is of another
   kind, one rise runs, at the first duties tried whose failure allows it (`V3ColumnCalculator.mayRiseInPressure`); where
   that fails too, the first failure stands. Where a failure left the side draws standing
   (`V3ColumnOutcome.Failure.drawBound`), the draws are lowered last (`lowered`), at the last duties
   that failed so. The column is solved without draws; what its draw trays hold (`supply`) bounds the shares worth a solve
   (`DRAW_SHARES` 75, 50, 25, 10 %, up to `DRAW_SUPPLY` 2/3 of it), and the first that solves stands, with the note "side
   draws at N % of their set points: their trays' liquid". Where none does the column runs without draws ("no side draws:
   their trays are dry"): the table has no row for them, and the next solve begins with the set draws. A running column without pumparounds that
   solves from nothing takes the column without draws first, and skips the set draws where `supply` is under them. With a table in
   force at lowered draws (`Job.draws`, from `ColumnOperation.drawShare`; within `DRAW_BAND` 0.01 of the set points it
   counts as 1) the next solve asks the set draws once at the asked duties, then the standing share over the `fallbacks`,
   then the shares under it.
2. `SplitTable.of` maps the V3 streams to ports and prices each product; `trim`, `airArea`, the `Flood` record and the
   pumparound draw temperatures complete it; `ColumnWater.settling` adds its notes.
3. The `Outcome` (`Solved`, `Failed` or `Frozen`) returns to the engine, which applies the table at its fixed tick. An
   `IllegalArgumentException` and a `V3ThermoException` are a `Failed` with their message, the state's refusal.

**One cycle** (`ColumnCycle.step`, called by the engine's `cycle`):

1. The engine hands in what the accounts hold, the set points in force, each product's room, each utility's room
   (`Rooms`) and the members' power.
2. `step` lists every LIMIT that holds with the share of the set feed it allows: `FEED_SHORT`, `PRODUCT_FULL`,
   `COOLING_SHORT` (the water's room; the air's most feed, or `NO_POWER` where some banks have none), `NO_POWER` of
   each unpowered pump, `HEATING_SHORT`, `FLOODING`, `STEAM_SHORT` under rule A. The binding one sets `alpha`.
3. It takes the steam by rule A or B, splits feed and steam by the table, and books each pumparound's duty: its set
   point × the feed taken, up to its cooler's room; a cooler short of it is the notice `PUMPAROUND_SHORT` (its value the
   share taken), never a feed cut. It closes the condenser duty: energy out less energy in, less the reboiler at the
   table's ratio and the pumparounds as booked.
4. It trips (`CLOSURE`) where the condenser would heat the overhead or depart more than `TRIP_DEPARTURE` from the
   solved duty plus what the pumparounds left it. A table whose condenser condenses nothing (`SplitTable.idle`: no reflux, no distillate) has no
   condenser duty; its energy closes at the bottoms. Every trip passes the feed (`PASSING`, `ColumnCycle.pass`) and still asks its solve; a table without a
   bottoms holds instead (takes nothing). A passing column is one stage (`Flash`, built by `StageFlash` in the network's model):
   - the feed flashes with its own heat at the top's pressure. The liquid goes down; the vapour is cooled to the condenser's set temperature:
     gas to `OFF_GAS`, water to `SOUR_WATER`, condensed oil to `DISTILLATE`. Side draws and pumparounds give nothing.
   - without a condenser the vapour leaves as it is. Without a boot the water joins the condensate. Without a distillate outlet the condensate goes down, and
     the bottoms then stand at no more than their boiling point (`Flash.boiling`), the condenser taking the rest.
   - the reboiler heats the bottoms up to their boiling point; live steam goes into a sump of water alone.
   - the feed is bounded by what is there, by each outlet's room (`Pass`: its buffer is of the pass's own make where that is more than the table's) and by the condenser's water and air. Books close by construction. Otherwise
   it adds `HIGH_LOAD` where the worst tray stands at `HIGH_LOAD_FRACTION` of flood or more.
5. Once the cycle's bottoms joined their account, that store is flashed at the bottoms' pressure with its own heat (`ColumnCycle.settle`, `Flash.rises`), on every
   cycle, passing or not. What boils off joins this cycle's overhead products through the condenser and passes no tray; what has no outlet stays. An absorber is left out.
6. `ColumnStatus.phase` and `line` make the status from the step's conditions.

## Contracts

- **The table.** `SplitTable.of` maps `overhead_vapor` to `OFF_GAS`, `distillate_liquid` to `DISTILLATE`, `free_water`
  to `SOUR_WATER`, `bottoms_liquid` to `BOTTOMS`, `side_liquid_tray_N` to `DRAW`. Each component's row sums to 1 within
  1e-12. A component without solved feed borrows the row of the component nearest in normal boiling point; unsolved
  water goes to the distillate; on the axis water is a solved compound. The table, its reference and the products'
  prices stay on the world list, mapped by id.
- **Product prices.** `condenserPerFeed` is the closure on the network's energy basis (`ColumnSolve.closure`: out less
  in, the reboiler and the pumparounds), not V3's (V3's own duty stays as `solvedCondenser`). Each product is priced by one flash: its enthalpy per mass at its solved temperature, pressure
  and composition, times each compound's molar mass; on water trays `SolventFeed.price` states the phase the column gave
  it in place of the flash. A cycle prices a product as Σ n_i h_i, so no property call runs on
  the server thread; the sum is exact at the solved composition, and off it the price is out by the compounds'
  differences in enthalpy per mass (`ColumnSolveTest` prints and bounds it); the cycle books the difference at the
  outlets.
- **The condenser's shares** (the job carries the design's `ColumnComponents.Condenser`):

  | Condenser | `condenserWaterPerFeed` | `waterBelow` | `airArea` |
  |---|---|---|---|
  | EXCHANGER | the whole duty | `WATER_ALWAYS` | empty |
  | AIR_COOLER | 0 | `WATER_NEVER` | top tray to the receiver |
  | AIR_THEN_WATER | `trim`: the overhead from the split to the receiver | `HeatSides.AIR_SPLIT_TEMPERATURE` | top tray to the split |

  `trim`: the top tray's vapour with its water vapour (V3's inspection node 1), flashed at the condenser's pressure; the
  split is `HeatSides.airSplit(top, receiver)`, never below the receiver nor above the top vapour; the trim never
  exceeds the whole duty. `airArea`: the overhead's curve (`HeatCurve.sample`) marched against 25 °C air with
  `HeatSides.airFilms` at each fan step from natural draught to full; none where the overhead already arrives at the
  air's outlet, `Double.MAX_VALUE` where the outlet is at or below 25 °C.
- **Flooding.** `Flood` is V3's `V3TrayHydraulicsSummary` reduced to the worst tray's flood fraction per mol/s of feed,
  the tray, whether vapour limits it, the total dry drop and liquid head; `Flood.NONE` at a prescribed drop. At one
  table the flood fraction is proportional to the feed taken, so `FLOODING` allows 1/(fraction at the set feed). It is
  Fair's flood fraction alone: no downcomer backup check. The live drop is `Flood.drop(ratio)`: the dry part by the
  square of the feed ratio, the liquid head as solved; port pressures do not move with it.
- **Feed water** (`ColumnWater`). On the axis where the feed holds a compound that names a homomorph above `SHARE` of
  its moles (a hydrocarbon never does): the column runs on the island's list with water, and a taken steam with a rate
  is refused (`STEAM_WITH_WATER_ON_AXIS`). Off the axis, feed water enters as steam at the feed tray if it is at least
  `SUPERHEAT` above its boiling point there and a steam slot is free (`steamAtFeedTray` applies V3's own steam admission:
  Wagner-Pruss at the injection pressure, the feed temperature inside the water data), else it follows the distillate
  with a note. After an accepted solve on the axis, `settling` flashes each tray's liquid and the distillate where water
  and a non-polar compound each pass `TRACE`; a liquid that would settle is a note (`two liquids on trays …`), never a
  failure. A seed with wet trays is dropped. A feed near the share may flip between the two rules from one solve to the
  next.
- **Conditions.** One list of `Condition.Active` per cycle and solve; the status line, the Operation tab and the
  column's alarm channels all read it. LIMITs: `FEED_SHORT`, `STEAM_SHORT`, `PRODUCT_FULL`, `COOLING_SHORT`,
  `HEATING_SHORT`, `FLOODING`, `NO_POWER`. OFF_TABLE: `OFF_TABLE` (a solve pending, its trigger as
  text), `SOLVE_REFUSED`. TRIPs: `CLOSURE`, `FROZEN` (a product of the solve holds a crystal, `ColumnSolve.frozen`), `LEAKING`
  (the unit's wall is through, [integrity.md](integrity.md)). NOTICEs: `SETPOINT_REFUSED`, `ADVISORY` (the solve's advisory texts, at most
  `MAX_ADVISORIES`, those that begin with "Warning:" first), `FEED_WATER_ROUTED`, `UNMETERED`, `HIGH_LOAD`, `TRAYS_FOULED`, `THIN_WALL`, `WEEPING`, `PUMPAROUND_SHORT`,
  `PASSING` (its alarm UPSET). Fouled trays
  divide both flood fractions by `Rooms.trays`, so HIGH LOAD and FLOODING come earlier. `Condition.binding` takes the TRIP, else the LIMIT
  with the lowest share (the first of equal ones). No limit asks a solve. Engine state, saved nowhere.
  A refused solve's `SOLVE_REFUSED` is said while the table kept does not serve what the column takes (`Run.served`); the refusal itself is remembered until
  a solve is accepted, so that its state is not asked again. An absorber says `FLOODING` where its load is over the trays' limit (it cuts nothing), and `PRODUCT_FULL` alone where
  the treated gas's outlet cuts it more: gas that waits in the inlet's account passes no tray. An outlet that lets 99 % of what arrives by is
  no limit: its line sets the gas's flow.
- **Status words** (`ColumnStatus`): STARTING or NOT READY before a table; UPSET for a TRIP, LIMITED for a LIMIT, else
  RUNNING; `LIMITED: <word>, N %` (the binding condition's word: `condenser`, `reboiler`, `flooding`, `power`, …),
  `RE-SOLVING: <trigger>; …`, then the refusals and notices. A passing cycle reads RUNNING, `PASSING: <trip text>; the
  column runs as one stage`. Start refusals are said after `NOT READY: `.
- **Rule B** (the default) takes what steam there is; `STEAM_SHORT` with share 1, so it binds only where nothing else
  does, and the drifting steam ratio asks a STEAM_RATIO solve. **Rule A** (set by a refused STEAM_RATIO solve): steam
  limits the whole take, feed and steam cut together at the table's ratio (`RULE_A`). A successful STEAM_RATIO solve
  clears it; so does a cycle, tried first under rule B, whose steam is no longer short or whose shortage left the
  refused state's bands. A passing cycle names each set steam that did not come (`STEAM_SHORT`, by rule B), and no rule A stands over one.
- **Set points.** `Setpoints.intensivelyDiffers` decides a SETPOINT solve; a change of feed rate alone is not one,
  because the column's equations are homogeneous in their extensive inputs (only THROUGHPUT reads the rate). An absorber's `solventFlow` is one. A
  controller's plans stand in the saved set points at every read (`ColumnOperation.setpoints`, brief 17; [process-control.md](process-control.md)),
  so a planned set point outside the drift bands solves once, and the saved ones return when the plan goes.
- **Pumparound duty.** The cycle asks each pumparound its set point; its cooler decides what it takes. Booked off the
  table's duty by more than `PUMPAROUND`, the engine solves at the duty relaxed half way from the table's to the booked
  one (`ColumnOperation.relaxed`, `PUMPAROUND_RELAXATION`, at most the set point, at least `PUMPAROUND_FLOOR` of it), and
  at the booked duty itself once the half-way one is within `PUMPAROUND` of it (`reached`). Where a duty does not solve, the
  job's `fallbacks` follow (the half-way step, the set points, the table's own), then the rest of `descend`'s ladder. A solve that comes back to the table's own
  duties is not asked again until the state taken leaves its bands (`Run.settled`). So a
  short cooler settles its table in a few solves, its draw trays hotter and the condenser larger.
- **Water trays.** The trays hold the heavier liquid of what the column takes, an absorber's of its solvent, read by one flash at each
  request (`ColumnSolve.trays`); no setting names it. The liquid in force stays until the other is twice as heavy (`WaterTrays.TURNS`); a start,
  and a sheet's first pass, stand on none (`Job.water` null) and take the heavier. Where the feed is a gas whole, they ask at the condenser's temperature. A feed without water is on oil without a flash. One with an alcohol and
  nothing that ionises keeps the cubic with water on its axis (`ColumnWater`). The table says which it was (`SplitTable.solvent`), a
  design its own list (`ColumnOperatingPoint.water`).
  The axis counts all of a gas at once: its molecule, what an amine binds (a compound in the network) and its ions (tags without moles).
  `WaterTrays` takes a feed apart and gives the three homes back at each liquid product, by the law a vessel asks (`AqueousLaw`), so a drum
  behind the column changes nothing at the same temperature. `SolventFeed` reads the feed: its temperature is where the network's enthalpy of
  the column's own flashed phases is the enthalpy taken, so a flashing feed pays for the gas it releases; its liquid oil goes round the trays to
  the bottoms. An amine of a trace is off the axis and leaves with the bottoms.
  Water trays take no side draw and no steam onto a tray, and need heat in the sump (`WaterTrays.refuses`). Water
  without a gas is no failure (S52): `ColumnSolve.through` gives the table that passes it to the bottoms, up to its boiling point, in force until
  a gas comes (`Failed.gasless`); a sheet passes it too, with a warning (`ColumnBlockSolve.clean`). Live
  steam into the sump is a process feed of water (`V3ColumnInput.withSteamOnAxis`); `Solvent.boiling` is then per mole of feed and steam, and
  `ColumnCycle.boils` counts the steam's heat over it. A reflux ratio parts the condensate as on oil: the distillate is water with its ions.
  The trays' gases are on the rate law, as an absorber's (`V3RatedTrays`).
  Four rules are its own in the cycle:
  - with an idle condenser (`idle`) the column passes where the
    reboiler does not boil its feed (`boils`);
  - a passing cycle's boiling point is the table's own (`boiling`), not the flash's: the solved feed's
    enthalpy and the heat V3's own admission asks (`V3SumpBoiling`), so solve and cycle give one answer at the feed solved;
  - the trip weighs the condenser's departure on the reboiler's duty, not on the condenser's own;
  - a refusal for too little heat carries a table that splits nothing (`SplitTable.unboiled`), which the engine runs until a
    solve is accepted. That refusal alone ends when the feed taken boils (`Refused.unboiled`); any other stands by its bands, and a
    set point solve that gives no such table refuses the set points asked.

  The table is saved with its solvent part (state format 59); a part that does not read drops the state, and the column solves again.
  The strong ions, a strong acid's anion and caustic's cation, do not distil. They stand with what does not boil: per kg of a tray's water, a mole of
  amine counting as 18 kg of it (`V3Chemistry.holds`), so no trace of amine makes a jump. An ejector's motive steam meets no tray: it leaves
  whole with the distillate, at water's own enthalpy (`SplitTable.motive`). An off gas colder than its salt's point is an advisory (`SourGasSalt`).
  The system factor goes from 0.60 for a sour water to 0.95 for a clean amine as the amines go from none to 0.1 % of the liquid (S50).
  One floor says what an amine solvent is, that 0.1 % (`FoamingLaw.SOLVENT`): `WaterTrays.holdsAmine` gives an absorber its amine's limit, a reading its
  loading, and the strong ions weigh amine and water alike there. The books of what amines bind ask for any amine at all (`rebound`).
- **The condensate** (`Condensate`, a fact of the player's). Where all of it goes back there is no distillate, tee or water outlet
  (`Overhead.RETURNS_ALL`). So a steam ejector under vacuum is refused, on oil as on water, and so is water that comes to an oil column's
  condenser (`WaterTrays.NO_OUTLET`).

  `ColumnPoint.of` reads a built column's saved point: the request and the set points, per mole of the network's feed, or why the
  column runs on neither.

  The hot bottom loses amine for good ([solutes-reactions.md](solutes-reactions.md), an amine's thermal loss).

  A strong acid's anion holds amine (`Taken.strongAnion`, band `STRONG_ANION`) and stays in the bottoms' water, as does
  every other tag dissolved in the solvent's water but a weak ion: `TagSplit` alone would give the gas a share by its water vapour.
- **An absorber** (`ColumnComponents.Condenser.NONE`: no condenser, reflux, reboiler, draw, pumparound or steam). `ColumnTrays.overhead()`
  answers what a column's overhead does (`Overhead`: `REFLUX_RATIO`, `RETURNS_ALL`, `NONE`). The gas is its `FEED`, under the last tray
  (`feed()` = `trays + 1`); the solvent enters over the top tray (`Port.SOLVENT`, the REFLUX nozzle).
  The gas goes by in the network, through the column's own gas space: [column-run.md](column-run.md), "An absorber's gas". Its trays count from the top one:
  `ColumnTrays.count`, `SplitTable.trayNumber`, `V3ColumnInput.trayNumber`; in every other column the condenser is tray 1.
  - The player sets the solvent's flow, kg/s (`Setpoints.solventFlow`); the gas has no set and comes as its line brings it.
  - `AbsorberColumn.solve` calls V3's running absorber: up to five solves a job settle the tray efficiencies. Short of settled the
    unit keeps its table and asks again (`next`); after five calls in a row it stops asking and says so in a notice.
  - `ColumnCycle.contact` runs a cycle on `SplitTable.meet`. With `x` the solvent per gas taken over the solved ratio, `psi` =
    min(1, 1/(.95 x)) of the solvent meets gas, and `phi` of the gas meets solvent; the rest leaves as it came. For an oil `phi` is
    min(1, x/.95). An amine takes the acid gas of all it meets up to its limit (`Reference.Entering.limit`), and only past it gas goes by.
    The limit is 5 % under the loading whose gas pressure in the sump equals the feed gas's (`WaterTrays`' law at the gas's pressures).
    The network books what the solvent took of the gas and gave it, so moles and energy close exactly. Nothing cuts the gas: a flood is a notice
    and a higher drop, a blocked gas line raises the gas space's pressure. The bottoms' room cuts the solvent. Before the first solve the gas passes untreated (`UNTREATED`).
  - Its bands beside a column's: `SOLVENT_RATIO`, `LOADING` (the solvent's own, and what both inlets bring), the solvent's composition and
    enthalpy, `PROFILE` (the efficiencies not settled yet) `FOAMING`, and `PRESSURE` (the gas space's, 5 % off the table's: `PRESSURE_BAND`). A component its table did not hold asks at once. Every other
    band has to stand (`Crossing.standing`, counted by `DriftBands.asks` on `Standing`): 6 cycles past it (`HEAVIER_STANDING`), and 60 where only the load (solvent per gas,
    throughput, acid gas) is lighter than the table's (`LIGHTER_STANDING`), so that the table reads too dirty. The two streams must also have come alike
    for the last 6 cycles, each within the bands of the throughput, the solvent per gas and the compositions of the cycle before; a state that keeps
    moving asks 6 cycles later. So a surge of gas is no state to solve. The count is of the table in force and is not saved. The first solve waits until both streams have been taken for 6 cycles in a row. A changed `solventFlow` is a set point and asks at once.
  - Where an amine leaves water trays, absorber or regenerator, the Operation tab's Basic info shows the acid gas per mole of amine in the bottoms (`OperationColumn.solvent`).
    The client works it out from the bottoms' composition in the snapshot (`WaterTrays.loading`); no field carries it.
    A limit names the share of the set solvent.
  - The liquid of the trays is read from the solvent, never from the gas. An amine's trays read their rates' efficiencies, a water without
    one is at equilibrium. Under ambient pressure an absorber is refused.
- **Foaming in a plant** (`SolventFoaming`, F1b): each solve of an amine column or absorber takes what the solvent holds that foams it (oil,
  salts, degraded amine, solids) and the fouled trays' factor; the table's flood carries the factor (`SplitTable.Flood`), a moved factor
  asks a solve, and `FOAMING` is the notice. Liquid oil that comes with an absorber's gas falls into the sump at the gas's nozzle
  (`SolventFeed`): it leaves with the bottoms and foams the solvent (`gasOil`). Oil that a tray's gas drops (`condensing`) derates that tray in the
  solve, and the notice names it. Between two solves the gas's oil follows only where the solved gas carried some; gas that goes by
  untreated keeps its oil. The laws: [column-v3.md](column-v3.md), `V3Foaming`.

## Laws and constants

`DriftBands.check`, in this order, on what a cycle took against the table's `Reference`:

| Trigger | Band (constant) |
|---|---|
| COMPONENT | a share over `NEW_COMPONENT`, in the feed or a steam, of a component whose row the table borrowed |
| COMPOSITION | the feed's shares over `COMPOSITION` from the reference, summed |
| ENTHALPY | the feed's specific enthalpy over `ENTHALPY_KELVIN` of its own slope from the reference |
| STEAM_RATIO | a steam's ratio over `STEAM_RATIO` from the solved one, relative to the larger of solved and set |
| PUMPAROUND | a pumparound's booked duty per feed over `PUMPAROUND` from the reference's, relative to the larger |
| THROUGHPUT | the fed share of the design rate over `THROUGHPUT` from the table's `alpha` |
| CLOSURE | the closed condenser duty over `CLOSURE` from the solved one |

The second form, `check(reference, held, step, demand)`, checks the first six against any reference without the
closure. A refused state is the same state (`ColumnOperation.same`) while its set points hold, no band of these is left, and nothing below them has
drifted either (`drifted`, one test for the table in force and for a refused state: the strong ions, the dissolved gases, the foam). `SETPOINT` comes first in the engine's
cycle; `START` is the first solve. Last, on water trays, a strong ion off the table's by `STRONG_ANION` per mole of the
amines and `STRONG_IONS` per kg of the water (`WaterTrays.strongBand`) asks COMPOSITION, and a passing cycle that left no band asks CLOSURE.
A gas the water dissolves asks where it is off the solved by `SOUR_GAS` of what they were, asks COMPOSITION: they are 1 % of the feed's moles.

- A port's pressure (`PortConditions.estimate`): V3's stage pressure (`PortConditions.stage`), top pressure plus
  (j − 1) stage drops for tray j (j held to 1 to the tray count), the sump at the bottom tray's, the condenser's ports
  at the top pressure; at the feed's, the steam's or the condenser's temperature. Only a product's temperature comes
  from a table. `PortConditions.pressure(design, interval, port, index)` is the same rule on a given interval between
  trays: the feed at its feed tray, a steam at its stage, a draw at its tray, the bottoms at the bottom tray, the
  condenser's ports at the top; NaN for a draw or steam the design lacks. The running column moves its ports to it
  ([column-run.md](column-run.md)).
- A solve's feed and steams enter at the job's pressures (`Job.feedPressure`, `steamPressures`): their taken enthalpy
  becomes a temperature there. A start's job stands at the design's stage pressures; a running column's at its ports'
  registered pressures. A START whose feed island does not carry every compound of the design's feed is refused
  (`Failed`, `lacking`: "the feed line does not carry N of the design's compounds yet (...)") until it does.
- Fans (`SplitTable.fans(airSurface, feed)`): the least fan speed whose surface per feed (`airArea`, linear between the
  steps) the built banks reach, 0 where natural draught holds; their power `HeatSides.fanPower`, by the cube of the
  speed; `airFeed(airSurface)`, the surface over the full-speed area, is the most feed full fans hold.
- Port arithmetic (`PortAccounts`): `CYCLE_TICKS` online ticks a cycle, `FENCE_TICKS` the batch still's fence (the
  running column reads at a fence of 0, `ColumnOperation.fence()`, [column-run.md](column-run.md)); an outlet's debit
  takes its energy by share and reports an overdraw.

## Formats

`Port` and the set points are saved by the engine's facts; the table is engine state ([column-run.md](column-run.md)).
Numbers: [FORMATS.md](../FORMATS.md).

## Tests and gates

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| What a cycle takes, a limit, a rule, the trip, the bands, the split's sum | `ColumnCycle`, `DriftBands` | `ColumnCycleTest` (components and energy close over a thousand cycles of drifting feed; rules A and B; a full buffer; the trip; every limit listed and the lowest binding; each utility's room bounds its own duty; flooding against a short feed; a booking difference to the water below the split) |
| A table, its streams, prices, shares, flooding | `SplitTable.of`, `ColumnSolve.run`, `trim`, `airArea` | `ColumnSolveTest` (a START table closes a cycle on the network's basis; half the feed at a prescribed drop gives the same table; a saved point on a removed package starts; the trim rule; the air-then-water water share at receivers of 45, 38 and 30 °C; the pricing bound; `theFloodPerFeedIsLinearInTheThroughputBand`) |
| Feed water, settling | `ColumnWater` | `ColumnWaterTest`, `ColumnSolveTest` |
| Water trays: which liquid, the feed, the shares bound and ionised, the idle condenser, the boiling limit, the refusals | `WaterTrays`, `SolventFeed`, `SplitTable.Solvent`, `ColumnSolve.trays` | `WaterTraysTest`, `ColumnTrayLiquidTest`, `ColumnSolveAmineTest`, `ColumnSolveSourWaterTest`, `ColumnPointTest`, `ColumnCycleTest`; in the running world `AmineColumnRunTest`, `SourWaterColumnRunTest` ([column-run.md](column-run.md)) |
| A port's conditions | `PortConditions` | `PortConditionsTest` |
| The shared port arithmetic | `PortAccounts` | `PortAccountsTest` (the lists' mapping, the mass, an account as of the fence, the debit, a dated log's window, the two constants) |
| A new condition, its rank, word or alarm | `Condition`, `ColumnStatus`, `EquipmentAlarm.of`; the tab's key in `OperationColumn` | `OperationColumnTest`, `BuiltInInputsTest` |
| Everything in the running world | the engine | `ColumnRunTest` ([column-run.md](column-run.md)) |

## Traps

- `ColumnSolve.SUPERHEAT` is public because the simulator's sizing `Limit` reads it; `ColumnSolve.trim`, `calculate`
  and `closure` are called by the sheet's column block too (`ColumnBlockSolve`; `calculate` also by `ColumnSizing`'s
  trials). The sheet's column block and the running column read the same `ColumnWater` rule.
- A table's `condenserPerFeed` is not V3's condenser duty: it is the closure on the network's energy basis.
- `Setpoints.withFeedRate` caps at the design rate: there is no turndown floor, and no feed above the design.
- `DriftBands.check` without the closure is for refused states only; a running table's check includes it.
- The sheet and the world share one solve but not their cold start: `ColdStart.CLASSICAL` here (V3's fast classical
  first solve at the gameplay closure), `LEARNED` on the sheet (the learned start at the strict closure). A cold result
  of the same input can differ between them within the gameplay closure.
- The sheet's feed water still goes its own way: an aqueous liquid in the feed is refused there, and its water joins V3
  as steam at the feed tray with no superheat test, where this solve lets water V3 does not admit follow the distillate.

**Snapshot:** `d6e5eb530`, 2026-12-25 (batch 2026-12-25-amine-absorption).
