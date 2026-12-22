# W2: the trickle-bed reactor in the fluid engine, review

Package W2 of `CATALYST_WORK_PLAN.md` (9.1 to 9.3), on branch `claude/catalyst-reactor-engine` from the batch branch at
`7065cd203`. The reactor's laws are K3's (`science/reactor`, [trickle-bed.md](../reference/code-guide/trickle-bed.md));
this package puts them on the engine as a cut unit, in the desalter's and the boiler's pattern.

## What was built

| Step | Where | What |
|---|---|---|
| 0 | `BedSolve`, `BedSolveAnchorsTest` | The test probes leave `src/main`: `PROBE` and `QUARTERS` become a package-private `Probes` argument; the 26 distinct `BITS` lines equal the baseline's |
| quench | `BedCycle`, `BedTable`, `BedSolve` | The quench enters a zone with its own account's energy; the table's `quenchPrice` is gone (it credited the effluent at a price the account did not pay). No `BITS` line moved |
| W2.1 | `FluidDeviceSpec.Reactor`, `ShellReactors`, `StructureRegistration`, `Placement`, `TrickleBedReactorDesign.layout` | A trickle bed registers as a vessel with reactor facts: diameter, zone heights and capacities, the injecting distributors, valve capacities, the wells, whether a design came, the outlet set, the quench sets and the two port steps. With no design it registers from its shape alone |
| W2.2 to W2.4 | `ReactorCut` | Four port nodes, four accounts; the plans; the bookings; mass-only logs |
| W2.5 | `ReactorOperation` | The cycle, the bands, the tables' order, the steps, the W3 seam `wear(reactor, deposits, seconds)` (empty) |
| W2.6 | `ProcessSolveJobs`, `ProcessSolveServices`, `ProcessSolveCoordinator`, `FluidWorldAuthority` | `ReactorCommand`, `ReactorTarget`, `ReactorRequest`, `ReactorCompletion`; a failed job is asked once more, then refused |
| W2.7 | `IslandScheduler.Kind.REACTOR_CYCLE`, `IslandCoordinator` | The external deadline kind (saved by name) |
| W2.8 | `ReactorUnit`, `ReactorFacts`, `CatalystDesigns`, `FluidFacts`, `WorldTopologyLedger` | The facts section, last in `FactsSection.ALL` inside schema 37; the ledger's reactor units; a design is interned by value |
| W2.9 | `FluidCheckpointCodec.VERSION` 58, `FluidFacts.topologyState` | The cycle state after the towers' |
| W2.10 | `ReactorOperation.cycle` | `WorldTopologyLedger.converted(made, heat, consumed tags)` |
| W2.12 | `FluidView.Reactor`, `ViewBuilder.reactorView` | The page: sets, catalyst, flows, wells, each zone's rise and mean, the bed's mean, the pressure drop, each valve's take, sulfur and nitrogen removed, conditions, notices |

The registry, the facts rebuild and the host route every cut-unit check through `Placement.cutUnit`; `DesalterCut.mine`
and `PlantSources.unitPort` know a reactor's port from a desalter's. The view's JSON gained a field; no protocol number
moved (a display-only payload, the owner's rule).

## Defects the world test found

GameTest batch `reactor` (`ReactorGameTests`) places the 0.6 m pilot as a structure, pipes its four lines and runs it. Its
first runs found three defects the unit tests could not, since they register the reactor through the facts directly:

1. **No reactor could be placed.** `TrickleBedReactorDesign` (W1) set no fluid point, so `StructureRegistration` had no
   node cell. The registration cell is now on the axis just over the bottom tangent line, inside the shell (pilot and full
   look alike); a cut unit reads no head from it.
2. **A reactor's level height was its footprint.** A designed unit's `overallLength()` is its footprint's length, and the
   spec refuses a level height that is not the geometry's. `EquipmentShape.levelHeight()` now gives a trickle bed its
   drum's height, as a kettle's.
3. **A set edit did nothing.** `FluidDeviceSpec.equals` and `hashCode` left out the reactor facts, so
   `Placement.edit` took a set change for no change. Both now include them.

And one plan reading corrected: the shape's operating pressure is a desalter's field (work plan W1.3); `ShellReactors` no
longer reads it, so a reactor registers with no outlet set until the payload or W4.4's edit brings one. The GameTest edits
30 bar in through `FluidWorldAuthority.edit`; the reactor then takes 0.023 kg/s of feed and 0.003 kg/s of hydrogen, says
`NO DESIGN RECEIVED`, and 0.57 mol reach the effluent line's void, with no account overdrawn and no read ahead.

## Decisions taken here (the main thread may veto)

1. **The sets and the steps live in the registration's facts** (`FluidDeviceSpec.Reactor`), not in the unit's state
   (plan W2.8/W2.9 put them on the unit). The port nodes' pressures are then a function of the registration, read by the
   static `boundaries` of the compile and of the facts-only rebuild; a step change is a registration revision, as a boiler's
   set change is, and W4.4's edit path is the same.
2. **The quench port's plan is from the sets**: the sum over the injecting distributors of `min(set, valve capacity)` times
   the account's room. The plan's "the last cycle's takes" can never start from 0.
3. **The account logs keep masses only** (`ReactorUnit.Entry`: nozzle, start, end, arrival, kg). A composition is read from
   the account itself: no island books past its unit's next cycle (`ready`, `inputThrough`), so at a cycle every port island
   stands at the cycle's tick and an outlet plans on what only its own island and the cycles before wrote. `ahead()` counts a
   read that found a booking after its tick; every test asserts 0. The desalter's dense tag log would cost about 2 MB a
   reactor.
4. **A reactor with no design sent** registers, takes what its lines give and passes it unconverted, saying
   `NO DESIGN RECEIVED`; with no outlet set it takes nothing and says `NO SET PRESSURE`.
5. **A job's compounds** are those the intake holds, the bed's products where the world's list has them (hydrogen, hydrogen
   sulfide, ammonia, n-butane, n-pentane) and every cut of the list; water only where held. A compound that arrives after
   the job passes the bed as it came (moles, tags and energy straight to the effluent) until a table with it applies (the
   band "a new component" asks one at once).
6. **Inlet targets.** The feed's and hydrogen's void asks `MAX_FEED_RATE` (1e4 kg/s) while its account has room, so the
   valve is open and the line's own flow passes.

## Numbers

- **Memory** (`ReactorMemoryTest`, four zones of 75 kg, three quench valves, 53 components, 38 tags): 24.6 kB a loaded
  reactor, 24,632 B after the K3 review's fixes (facts 5.9, state 14.4 of which the logs are shared with the cut's, run 5.9
  with the table 2.3, logs 11.6): about
  25 MB for 1,000 loaded reactors. The gate is 32 kB.
- **Closure** (`ReactorWorldClosureTest`, the 0.6 m pilot, 0.2 kg/s of one heavy cut with 1 % sulfur and 0.2 % nitrogen,
  4 g/s of hydrogen, 2 g/s of quench): components 1.7e-16, energy 8.3e-17, tags 2.4e-16 of the gross flows over 30 cycles;
  the ledger moved by exactly what the cycles made (0.0). The bed's mean 640.2 K, its drop 5.8 kPa, sulfur removed 0.90,
  nitrogen 0.26 (shares of the inlet's).
- **Save.** The facts and the state round trip bit for bit. Loaded exactly, every later cycle's take and credit equals the
  saved run's to 1e-12 (measured: the saved run's inlet islands stood certified at the save and replay their certificate,
  the loaded ones solve their first slice, and those slices' bookings differ in the last bit; the reactor adds no
  difference of its own). Loaded from the facts alone, the reactor's four lines get their islands and it converts again.
- **Steps** (`ReactorCutTest.thePortsStepOnARampWithoutChattering`): the pilot's feed valve raised from 0.5 to 5 kg/s by
  0.5 kg/s every ten cycles; the bed's drop grows from 8.9 to 24.4 kPa. The inlet ports move once, to 0.2 bar, when the
  drop passes 21.3 kPa (3.5 kg/s): one registration revision, one recompile of the four lines, on the whole ramp. At the
  closure test's 0.2 kg/s the drop is 5.8 kPa and the ports never move.
- **Results that moved.** No `BITS` line (the 26 of `BedSolveAnchorsTest`, `BedLifeSolveTest`, `BedSolvePlugTest` equal
  the K3 baseline after the quench change). `BedMemoryTest`'s zone scalar count 8 to 7 (the quench price left).
  `FluidCheckpointCodecTest`'s five-device facts 2,151 to 2,161 bytes (the reactor units' empty list on the facts and the
  state, and the sections added since the bound's last note); the bound 2,160 to 2,165.
- **The layout table** (`compat/layouts/layouts.txt`): the trickle bed's layout revision 2 to 3. The three full-size
  rows each turn one interior cell into a shell cell, the registration's (3 m by 1 bed: shell 310 to 311, interior 46 to
  45; 5 m by 1: 630 to 631, 248 to 247; 3 m by 3: 554 to 555, 101 to 100); the 1 m and pilot rows lay the same cells and
  only their revision moves. Placed reactors refresh on it. Commit `e0cdc9e92` alone fails this table by construction; the
  revision is `50dbf79b5`.
- **The four hold-gate captures** were at state format 57: read once with this build's reader let to take 57 (scratch, not
  committed) and written again at 58; every island's state is the same, each core 30 to 45 bytes longer.

## After the build

- **W2.1's payload** (`05f19c6cc`, after the batch branch's `d773e021f`): `StructureRegistration` reads
  `EquipmentShellBlockEntity.reactorDesign()` on the shell at the shape's fluid cell; empty (built by hand, the test
  world, another cell, a design that does not read) registers from the shape. Once registered, the design follows the
  unit's facts (a moved cell keeps it).
- **The K3 code review** (K3R-01 to K3R-15) was fixed on this branch, on top of W2:
  [BED_SOLVER_CODE_REVIEW.md](../2026-12-12-catalyst-bed-solver/BED_SOLVER_CODE_REVIEW.md). What W2 gained from it:
  - `CYCLE FAILED: <reason>`: a cycle that throws stops the unit's cycle (no booking, the table kept), not the tick.
  - `INLET SHIFT BOUNDED`: asks a new table at once.
  - The band check reads the cycle's own top-zone shift.
  - The quench is debited by `CycleResult.quench`. (The wear was to be laid from `CycleResult.deposits`; since W3.4 it is
    `Wear.zoneStep` on the table's pass at the catalyst clock, and no reader takes `deposits`: see the W3 section.)
  - The shown sets are in enum order.

## The W2 code review (W2R), outcomes

The review (W2R-01 to W2R-16) was read against the code first; the main thread's decisions are applied as given.

| id | outcome | commit | what changed |
|---|---|---|---|
| W2R-01 | fixed | `19029b5e1` | The cycle computes its whole booking (the takes on the axis, `BedCycle.step`, the conversions) and checks it finite before any debit; a throw or a non-finite value counts in `failed`, notices `CYCLE FAILED: <reason>; the intake passes unconverted`, and books the intake unconverted, exactly. `nextCycle` always advances. Test: `ReactorOperationTest.aResultThatIsNotFinitePassesTheIntakeUnconverted` (entries cut short of their mask: the bed cannot apply them) |
| W2R-02 | fixed | `19029b5e1` | The effluent's negative components (a hydrogen consumed to the last mole) are set to 0 and booked through `topology.minted`, as `ReactorCut.moved` books its own; the observer reads the minted moles |
| W2R-03 | fixed | `19029b5e1` | (a) A saved job whose zone count or quench set differs from the registration is dropped at `restore` and asked again (`pending` catches `RuntimeException`). (b) A layout change (diameter, heights, capacities, quench mask, valves, wells) is an urgent band reason. (c) A table on another zone count than its layout is refused before `BedCycle` (`TABLE REFUSED`), and a cycle on a layout of another zone count converts nothing (`WAITING`). Tests: `aLayoutEditAsksOneTable`, `aTableOnAnotherZoneCountNeverReachesTheBed` |
| W2R-04 | fixed | `02e5ca04e` | A converting cycle allocates 269,488 B, from 1,002,707 B (the thread's allocated bytes over 20 cycles of the closure rig, 53 compounds, 38 tags; `SolverDiagnostics.reactorCycleBytes`, counted, not timed). The bookings update the accounts' sparse tag rows in place of dense round trips (1,003 to 454 kB); the off-axis parts are summed into two reused engine-thread rows and tag sets are read by index (to 281 kB); the band check reads moles only (to 269 kB). Of the rest, the bed's own arithmetic is 63 kB. Test: `aCycleAllocatesItsWorkOnly` (prints `REACTOR_ALLOC`) |
| W2R-05 | partly | `19029b5e1`, `8797c5f9f` | `decide` runs the resend list and, after a booking, the due runs only: the runs are indexed by next cycle (`byCycle`); the due pass visits the runs due at the tick, not every run, and the schedule reads the index's head. `cycled` prunes the unit's four logs; `retire` runs once a cycle period. Left: a cycle still rebuilds the unit's saved state with its logs (299 entries in the rig; `save` allocates 10.7 kB a cycle, measured by the section counts behind W2R-04), since nothing calls a save hook before the world writes; moving it to save time is a change to the checkpoint's writer |
| W2R-06 | fixed | `19029b5e1` | The deterministic wait after a load is kept. A pending job holds its compact form; its `Inputs` are built at handoff, and a build failure is its refusal. A `QUEUE_FULL` or busy refusal is asked again 20 ticks later, from a list of the unsent runs only |
| W2R-07 | fixed | `19029b5e1` | No wall deadline: `BedSolve.solve(in, thermo, checkpoint, budget)` counts the checkpoints (`BUDGET` 2,000,000; the diesel passes 28,212); over budget is `Refused`. The service starts a reactor job with no deadline. "Null twice" stays only for a stopped service. Test: `BedShiftTest.theSolveIsBoundedByItsOwnSteps` |
| W2R-08 | fixed | `19029b5e1` | The urgent reasons are read against the newest pending job (or the job in force) and its layout |
| W2R-09 | fixed | `19029b5e1` | Designs are compared by `Objects.equals` |
| W2R-10 | verified, tests only | `801a5a374`, `8797c5f9f` | The finding's scenario is free water carried in the feed from a desalter. At 50 to 60 bar water boils at about 270 °C, so at a bed's 350 °C it is vapour at any load: no code change. Tests: `BedShiftTest.aBedCarriesWaterVapour` (1 % water vapour in the hydrogen at 350 °C and 60 bar solves and passes the water; water at ten times the gas at 350 K is refused naming the aqueous phase), and on the engine path `ReactorOperationTest.aFeedCarryingWaterConverts` (the rig's feed source at 5 mol % water converts, no table refused, water on the table's axis). A cold bed below the water's boiling point is still refused, by name |
| W2R-11 | left | | K1's `dropCatalyst` covers it (the main thread's decision) |
| W2R-12 | done before | `05f19c6cc` | The design payload read at registration |
| W2R-13 | fixed | `8d30d1920`, `8797c5f9f` | A trickle bed whose drawing lacks one of its four nozzle roles registers no ports (logged `NOZZLE_MISSING`), so no later port takes a missing one's place. Tests: `ReactorPortsTest` (every layout of 0.6, 1.5 and 3 m, one to four zones, registers FEED, HYDROGEN, QUENCH, EFFLUENT in the engine's order); `ReactorOperationTest.aReactorWithNoPortsStandsIdle` (no ports: no table, nothing thrown over 19 cycle periods) |
| W2R-14 | fixed | `6d745f85b` | W2.11 wired, option (a): the worker that solves a table also flashes its reference effluent (feed, hydrogen and every quench of the job, one second's) at the last zone's outlet temperature and the outlet set; the answer carries the state, and each converting cycle hands it to `Integrity.unitBooked` as the vessel's contents, a value, never a solve. One more kept object a reactor (the outlet state: 24,632 to 26,952 B a loaded four-zone reactor, `ReactorMemoryTest`). Tests: `theTableCarriesTheWallsOutletState` (the node at the outlet T and set P, holding the H2S made); `theWallRatesOnTheReactorsContents` (an `Integrity` as the world installs it finds the shell a vessel and rates it: `HYDROGEN_ATTACK`, 35.4 mm a process year on the rig's default carbon steel at 50 bar) |
| W2R-15 | fixed | `19029b5e1` | The test-only totals left the operation (an `Observer`; the closure tests install one); `booked` deleted; `asked` pruned of gone islands; the notice says "no table yet, the intake passes unconverted" with no table; `REACTOR_CYCLE` is last in `IslandScheduler.Kind` |
| W2R-16 | fixed | `d19f77522` | The corpus image `schema-37-reactors`: a reactor with its facts away from their defaults, two zones' catalyst (one used) and its four accounts. `FluidFactsCompatTest` 39/39. Before this the test failed on this branch (measured) at `schema-37-boiler-slot`, and on main by the same code and files (read, not run): the older images name the boiler's delivery setting that 0.43.2's S1 removed; they are now read without it (a one-line change to a shared test, for the main thread to carry to main) |

Moved values: none of K3's references. A loaded four-zone reactor keeps 26,952 B, from 24,632 (the wall's outlet state,
W2R-14; bound: the memory test's own print). The ramp test's one-step-a-cycle count now subtracts the worker's wall steps
(`SolverDiagnostics.bedWallSteps`): 100 over 100 periods.

Runs: the select picks since `b7f16f8ff` at `d19f77522` (1,062 classes: test 997, holdGates 63, equipmentGates 2): 5,086
tests, 3 failed, the batch's three known (`SimulatorColumnsTest` twice: S1's flowsheet doors have no zh_cn keys;
`EquipmentInfoCoverageTest`: `EquipmentInfo` lists the trickle bed as shape-only). The run index and the tests after it:
`ReactorOperationTest` 8/8, `ReactorCutTest` 3/3, `ReactorWorldClosureTest` 3/3, by class; its picks fold into W3.4's.

## W3.4 to W3.6: the catalyst in the engine

Built on the K1 thread's part A (`Wear.zoneStep`, `Wear.sulfiding`, `Regeneration.burnStep`, `Regeneration.plugged`);
commits `53404ba45` (W3.4, W3.6), `bdf063c7b` (W3.5, `BedLife.zoneSpent`) and `36594c467` (the burn on the plan's
kinetic form, gas-only sulfiding, `BedCycle.zone` on an empty entry).

| Step | What | Numbers (tests) |
|---|---|---|
| W3.4 | Each converting cycle steps every zone holding the table's catalyst by `Wear.zoneStep` on the table's pass and conditions (kept in force, `Wearing`), over the cycle's process hours times `8760 / catalyst.yearProcessHours` (new config key, default 500); the oil scaled by the feed taken over the reference feed (no feed: no step). One `CatalystState` per zone. Bands: a zone's activity (`Activity.sites`) moving 2 %; a load or unload (a flag, no cycle runs from the item handler) | 0.0243 process hours a cycle; the rig's coke 0.0029 to 0.0049 kg/kg over 20 cycles (`ReactorWearTest`) |
| W3.6 | Sulfiding takes its H2S and H2 from the cycle's gas, zone by zone down the bed, never more than the gas holds; its gases and heat fold into the cycle's one booking; the zone's mass is the oxide's and does not move (final review, below). Heat on a rise from the records' formation enthalpies (`MaterialCatalog.formationEnthalpies`, new: H2S has no ideal-gas block) and `Regeneration.SOLID_HEAT`: 174 kJ per mol Mo | an oxide under 2 % H2S in its hydrogen: the top zone's share 0.0096 to 0.0174 in 20 cycles (the gas's rate; the kinetic rate would be 4.7 %), the lower zone waits; the unit closes to 1.2e-17 |
| W3.5 | Oxygen with no fuel burns the zones' coke and sulfide down the bed (`Regeneration.burnStep`): the carbon at the rate of the `carbon_oxidation` surface steps (Wen and Chaung's rate, Arthur's CO/CO2 branch ratio, as `Decoke` runs them) on the pellets' outer surface over the cycle's catalyst hours, capped by the oxygen the gas still holds; a sulfide with no coke burns the share the oxygen reaches. A zone sinters at its inlet temperature plus its burn's heat over the gas's ideal-gas heat capacity. The inlet temperature is the node at the far end of the pipe that reaches each inlet port, read at booking (the port node's own state is a stand-in at 298.15 K). Oxygen with a fuel (a flammability record or a cut): `OXYGEN_WITH_FUEL`, the intake passes. No table is asked on oxygen | 1 % O2 in N2 at 700 K: the top zone's coke 0.11967 to 0.11926 over 20 cycles, sintered 0.0085; the lower zone waits; the unit closes to 1e-16. At 450 K: no light-off (under 1e-7 of the coke). A sulfided zone with no coke over a coked one: its share 0.991 to 0.986, the coke below waits (`ReactorBurnTest`) |
| W3.6+ | A cycle with no feed still wears: no metal, no coke laid (the coke's level is the zone's own), the gas sulfides or strips the bed. `BedCycle.zone` on an entry with no values (`BedTable.Entries.none`: a table solved with no oil, a zone with no catalyst) converts nothing: **every gas-only cycle failed before** (`CYCLE FAILED`, index out of bounds; a W2 defect). A failed cycle logs its trace once | the feed shut, 2 % H2S in the hydrogen: the top zone's share 0.0212 to 0.0287 over 20 cycles, coke unchanged (`ReactorWearTest`) |
| plug | `CATALYST_PLUGGED` (appended to `BedCycle.Condition`, with `BURNING` and `OXYGEN_WITH_FUEL`): `Regeneration.plugged` on a zone's state with `Regeneration.freeCarrier(records)`; `BedLife.run` takes the free carrier and its rows' `zoneSpent` is the same rule | no BITS line reads `zoneSpent`; no test asserted it |

**The hooks for W4 (`da4b0cf68`, `6125012d3`).**

- Quench control plans: `ReactorCut.Plans`, `controlPlans`; `ReactorCut.planned(id, x)` puts a plan in place of its valve's
  stored set (NaN: none; 0 is a plan) for the cycle, its port plans and the tables it asks; the facts keep the stored set.
  `FluidWorldAuthority` wires `REACTOR_QUENCH` handle k+1. A quench set change (stored or planned) asks no table at once:
  the quench-flow band reads it, so a loop moving each cadence does not ask a table each cycle. `aQuenchPlanDrivesTheValve`:
  0.002 to 0.004 kg/s on the plan, back on NaN. `ControlSystemTest.aThermowellLoopWorksTheQuenchValveAndNeverTheSavedSet`: below.
- Conditions the alarms read: `CATALYST_PLUGGED` (a zone `Regeneration.plugged`) and `NOT_SULFIDED` (a zone's sulfided
  share under `ReactorOperation.SULFIDED_LEVEL` = 0.9; the activity scales with the share).
- The page (`FluidView.Reactor`, display only: no protocol number): `zoneDesigns` (design name, "" for none);
  `zoneActivity` (`Activity.sites`, the last cycle's, 0 where unknown) and `zoneMouthFill` (`Activity.mouthFill`);
  `zoneSulfided`, `zoneSintered`, `zoneCoke` (kg/kg, the facts); `zoneCapacityKilograms` (whole items of the zone's design,
  `ReactorCatalyst.capacity` times 100 kg; 0 with none); `quenchOpenings` (the quench taken over the valve's capacity; no
  valve pressure drop exists: the quench port takes at its set, the island fixes the pressure); `zoneInletKelvin` (the
  table's plus the cycle's shift: index k+1 is under distributor k), `inletKelvin`, `outletKelvin` (the last zone's inlet
  plus its rise), which the channels `inlet_temperature` and `outlet_temperature` read; `allowedPressureDrop` (the weakest
  catalyst's crush strength, the bound `PRESSURE_DROP_HIGH` reads); `hydrogenPerFeed` (mol of H2 consumed a kg of feed taken:
  no standard liquid volume at hand); `catalystRefusal` (`running`, `hot`, `pressure` or null).
- Hot rigs in chrome steel (`EventPathWorld.placeReactor`, the reactor GameTest): the wall test reads SULFIDATION 2.19 mm/y.

Decisions taken here (the main thread may veto):

- **Sulfiding is the gas's.** The catalyst's clock runs `8760 / 500` = 17.5 times the gas's, so a step can ask more H2S than
  a cycle's gas holds; conservation caps it (the share moves as far as the gas allows, the top zone first). A fresh oxide
  therefore sulfides only on H2S fed with it, as a plant spikes DMDS: it is inactive, so the bed makes none of its own.
- **The burn's surface is the pellets' outer surface** (the `carbon_oxidation` record's K5: carbon burnt on its outer
  surface, no pores), `kg / (pellet density × volume over outer surface)`. Its constants are the record's, "recalled by the
  main thread and not yet read from the paper" (the record's own note). The light-off follows: about 600 to 650 K at 0.5 bar
  of oxygen (estimate from the rate, not measured here); at 700 K the burn is oxygen-bound in the rig.
- **The burn runs on the catalyst's clock** (kinetics over catalyst hours, as the coke was laid), the oxygen on the gas's:
  conservation caps the burn at the oxygen a cycle brings.
- **The burn's temperature** is the inlet gas's plus the adiabatic rise over the gas alone (the bed's own heat capacity is
  not held): an upper bound on the sintering temperature. A zone the oxygen does not reach is not stepped, so it does not
  sinter in the hot gas; a zone a trace reaches does.
- **The coke has no mass in the catalyst's mass fact** (option A, the main thread's decision): the burnt coke's products
  (its carbon as CO2 and CO, its hydrogen as water, its sulfur as SO2) are booked as one MINT record at the reactor a burn
  cycle (`topology.minted`, the observer's `coke` row); the oxygen they took and the sulfide's burn stay the conversion
  (`1eace1602`). `ReactorBurnTest.oxygenInNitrogenBurnsTheCokeDownTheBed`: the unit and the ledger close to 1e-16 with the
  MINT record and miss by 2.2e-3 without it; 3.25 mol of CO2 minted over 20 cycles. Option B (the table charges the oil for
  the coke) is not built: an owner item.
- **Metals on the catalyst run on its clock** (the plan's catalyst year, kept): `ReactorWearTest.aFeedsMetalsAreLaidAtTheCatalystClock`
  (20 mg/kg nickel, 60 mg/kg vanadium) runs the path once: the oil lost 1.129 g over 20 cycles (consumed tags), the zones laid
  2.374 g, a ratio of 2.1 where the clock is 17.5. The two laws disagree: the wear's laydown per gas hour (`Wear.zoneStep`
  on the table's pass) is about 0.12 of the cycle's removal (`BedCycle`'s extents). Open for the K1 thread.
- **A burn cycle books no wall wear** (the main thread's decision): the burn gas's own attack on the wall is not modelled,
  and the table's state is the oil's.
- **Oxygen with hydrogen** is refused as oxygen with oil is (both are fuels); the plan named oil only. The shares from which
  each counts: the final review, FR-19.
- **A sulfide's loss** books its heat since the final review (`Regeneration.sulfidingHeat`, K1): a strip and a rise back sum to 0.

Moved values: a loaded four-zone reactor keeps 31,248 B (from 26,952: the table's wear inputs; facts 6,248 from 5,888 as
the states move); a converting cycle allocates 274,336 B (from 269,488; 273,968 at `53404ba45`).

## The final review's engine side (2026-12-22)

| Row | Outcome | Where, and the test |
|---|---|---|
| FR-02, FR-14 | fixed | A zone's mass is the oxide's: only a load, an unload or a rebuild moves it; the sulfur and oxygen are the state's. `ReactorWearTest.aSulfideAndABurnBalanceTheirSulfurOnOneMass` (15,000 kg: 1,195.394 kg S taken, the same given) and `aBedSulfidedAndBurntGivesBackItsSulfur` (engine: 5.315 mol each way, net 4e-15) |
| FR-03 | fixed | No feed and no hydrogen: `Shown.readings` is null, the page and the channels read no temperature, rise or drop, and the bed does not wear. The quench taken is shown apart. `ReactorOperationTest.aStoppedBedReadsNoTemperature` |
| FR-04 | fixed | `ReactorOperation.fit` at the first cycle on a changed layout: new zones empty; a lost zone and the whole items over a shortened zone's room dropped at the vessel's node once its chunk is loaded (until then they stay facts); tables on another zone count dropped once. A refresh keeps the design, outlet set and sets by place (it reset them all on a new zone count). `aRebuiltReactorsZonesFollowItsDrawing`, `aRefreshKeepsTheSetsByTheirPlace` |
| FR-06, FR-07, FR-08, FR-16, FR-20 | already built | `da4b0cf68` (plans, `NOT_SULFIDED`, inlet and outlet temperature), `1eace1602` (the MINT, no wall wear in a burn) |
| FR-10 | built by K1 (`c4156c898`) | A loaded reactor counts as running until its first cycle. `Shown.intake()` (feed, hydrogen or quench) is there for `refusal`, which reads feed and hydrogen only |
| FR-11 | fixed | The hook is wired since `da4b0cf68`; the unused `onReactorCatalyst` is removed |
| FR-15 | the engine's side of K1's `CatalystState.reduced` | `ReactorWearTest.aStripAndARiseBackMakeNoWaterAndNoHeat` (stripped to 0.896 and back: 1.10 mol of H2S given and taken back to 4e-11, no water, heat -98.4 kJ and back to 4e-6 J); `ReactorBurnTest.aReducedZoneTakesItsOxygen` (7.385 mol, the oxides' oxygen) |
| FR-13 | fixed | `reactor status=REMOVED unit= catalyst_kg=` in the log |
| FR-17 | fixed | The burn passes the carbon its rate asks, not a rescaled one; `burnStep` ends the zone. Short of oxygen, the share of the zone it reaches burns and is mixed with the rest (`CatalystState.mean`) |
| FR-18 | fixed | Oxygen and fuel are read on what the cycle takes. `ReactorBurnTest.whatTheQuenchAccountKeepsIsNoIntake` (both cases) |
| FR-19 | fixed | `OXYGEN_SHARE` and `FUEL_SHARE`, 1e-4 of the intake by mass (the fuels summed); carbon monoxide is no fuel. `aTraceOfOxygenPassesAndCarbonMonoxideIsNoFuel` |
| FR-21 | fixed | `da4b0cf68` applied the shop's rule but did not intern the design, and its test burnt a standard one. `aZoneBurnsToItsEnd` now burns a chelated design |
| FR-23 | fixed | The heat capacity held at its data's end, with a notice (`OUTSIDE DATA RANGE`). No test of its own |
| FR-24 | fixed | The notice says "change it" where `Regeneration.spent`. `aPluggedZoneSaysWhetherABurnOpensIt` |
| FR-25 | fixed | The flag is cleared when a table is asked. No test of its own |
| FR-26 | measured, trimmed | Two metal classes: 32,712 B of 32,768; the wear now keeps of each pass only its per-class scalars. `ReactorMemoryTest` gates both feeds |
| FR-27 | fixed | The orphaned Javadocs |

Read by no account or closure check: the mass fact as the solid's side of the sulfiding. `Wear.Conversion.solid` has no
reader in the engine now.

Loading against the outlet set (K1's question): at 1.5 bar, under the loading pressure, a reactor that takes feed or hydrogen
refuses `RUNNING`; at a set of 0 its cycle takes nothing from its accounts, so it is stopped, not hidden
(`ReactorOperationTest.aReactorThatTakesIntakeRefusesLoadingAtAnyOutletSet`).

Consequence for loading: every cycle with readings took intake, so `HOT` never answers alone once `refusal` reads
`Shown.intake()`.

## The two owed tests (`b5517b206`), and what they found

- **A loop on the quench valve** (`ControlSystemTest.aThermowellLoopWorksTheQuenchValveAndNeverTheSavedSet`): a program (tag
  `thermowell_3`, constant, hold, handle `REACTOR_QUENCH` 1) run by `ProgramRun` against a running reactor's cycles
  (`ReactorLoopRig`). The first plan, 0.001 kg/s, is the next cycle's quench exactly; the well goes from 639.91 K to 643.87 K on
  a target of 643.91 K at 0.00095 kg/s; the facts keep 0.002 kg/s. Let go, the valve passes 0.002 kg/s and the well reads
  635.73 K, 0.02 K off the same reactor run as long with no controller (the bed has aged). The wiring in between
  (`ControlService`, its cables, `FluidWorldAuthority`'s one line) is the test's own copy.
- **A rebuilt reactor in a world** (GameTest `aRebuiltReactorDropsALostZonesCatalystAndLoadsANewOne`): the registry's record of the
  structure is set to the other zone count and its chunks' load re-aligns it, the path found that changes a standing reactor's
  zones. Three zones to two: zone 3's 3 items drop at their state, zone 1 keeps its 3, the registration is the same. Two to
  three: the third zone is empty and takes 3 items.

Three defects no engine test could see, fixed with them:

1. The page of any reactor with an empty zone failed (`ViewBuilder.reactorView` read an empty zone's state; since
   `da4b0cf68`): `fluid_presentation status=FAILED` in the log and no page for the player. The earlier GameTest passes did
   not assert it.
2. The re-alignment never restated a reactor (`StructureRegistration.restoreBinding` asks `EquipmentShape.reservoir`, which a
   reactor is not), so a rebuilt one kept its old facts. It now compares the reactor's facts with its drawing's.
3. A reactor with no line has no run and no cycle, so its zones were never fitted. `ReactorCut`'s pass over the units (once
   a cycle period) now does it.

## Runs

- W3.4 to W3.6 and the run index: the select picks since `d19f77522` at `bdf063c7b` (1,257 classes: test 1,022,
  holdGates 63, equipmentGates 33, columnGates 139): 5,770 tests, 3 failed, the batch's three known (`SimulatorColumnsTest`
  twice, `EquipmentInfoCoverageTest`).
- GameTest batch `reactor`, by name, at `83930b6b5`: 2 of 2 passed.
- The kinetic burn, gas-only wear and `BedCycle.zone`: the picks since `bdf063c7b` at `36594c467` (71 classes): 383
  tests, 1 failed (`ReactorOperationTest.aResultThatIsNotFinitePassesTheIntakeUnconverted`: its broken table, bits with no
  values, read as no entry; fixed in `a1b849486`, only an entry with no bit and no value is none). The picks since
  `36594c467` at `a1b849486` (71 classes): 383 tests, 0 failed. GameTest batch `reactor` at `a1b849486`: 2 of 2 passed.
- After the merge of batch head `8d13ea112` and the W4 hooks: the picks since `a1b849486` at `6125012d3` (972 classes: test
  860, holdGates 50, equipmentGates 62): 4,232 tests, 3 failed: `SimulatorColumnsTest` twice (known) and
  `TutorialTextTest.everyTextHasItsEnglishLineWithinTheLimits` (`tutorial.icheme.guide.hydrotreating.simulate` over 25 words:
  the tutorial merge `2c0266ab3`'s text, not this branch's). `EquipmentInfoCoverageTest` passes. S2's classes on the fixed
  bed: `TrickleBedUnitTest` BAND diesel sulfur 7493.1 to 537.2 mg/kg, mixed inlet 593.8 K, outlet 614.6 K, drop 11,240 Pa,
  least wetting 0.726; the sheet: heater outlet 608.2 K, drum gas 0.3210 kg/s, oil 0.7092 kg/s (no earlier value on file
  here). GameTest batch `reactor` at `6125012d3`: 2 of 2 passed. A loaded four-zone reactor keeps 31,368 B (gate 32 kB); a
  converting cycle allocates 275,120 B.
- The final review's fixes on batch head `398e75cdd`: the picks since `6125012d3` at `690309e0d` (947 classes): 4,573 tests, 2
  failed: `SimulatorColumnsTest` twice (known). They cover the MINT, metals and merge commits too, whose own run was cut off.
  GameTest batch `reactor`: 2 of 2 passed. A loaded four-zone reactor keeps 31,192 B (from 31,368), 32,520 B on a feed with
  nickel and vanadium (gate 32,768 B); a converting cycle allocates 275,960 B (from 275,120).
- On batch head `d2ddb9bfe` with the strip, reduced-burn and outlet-set tests: the picks since `690309e0d` at `70144d85e` (862
  classes): 4,297 tests, 2 failed, the same two. GameTest batch `reactor`: 3 of 3 passed.
- On batch head `c86c2539d` with the two owed tests and their fixes: the picks since `70144d85e` at `b5517b206` (945 classes):
  4,676 tests, 2 failed, the same two. GameTest batch `reactor`: 4 of 4 passed.

See the package's report to the main thread for each run's picks and result (the run records are in `tmp/w2/`).

## Open

- **The memory gate's room** on a feed with two metals is 248 B.
- **The registered vessel's size is the bed count's.** A trickle bed's `tangentLength` is its number of beds, and its
  `fluidGeometry()` reads it as metres: the pilot registers a 0.6 m by 1 m drum, 0.339 m³, against a real tangent of
  `Zones.tangent()`. Nothing in the engine reads it (an account's room is from its rates; the vessel is no island node);
  only the page's tank shows it. Options: (a) the geometry on the layout's tangent; (b) leave it to W4, which draws the page.
- **Files outside the brief's hot list** changed here: `EquipmentShape.levelHeight` and `fluidDevice`,
  `TrickleBedReactorDesign` (public, `layout`, the fluid point, layout revision 3), `PilotReactorLook.AXIS` (package
  visible), `compat/layouts/layouts.txt`, `FluidDeviceSpec` (the `Reactor` record, `equals`, `hashCode`),
  `StructureRegistration`, `PlantSources`, `DesalterCut`, `ViewBuilder`, `FluidView`, `PhysicalRegistry`, `Placement`.
- **The wall's node carries no tags**: the wall reads the H2S as a compound; the oil's sulfur by tag is not on the node.
- **The wall after the feed stops** keeps the last converting cycle's rate: the wall is booked only on a cycle that
  converts, and `Integrity` re-rates a unit only on a newer booking. A cold, idle reactor reads its hot rate until it
  converts again (read, not run).
- **The burn's inlet temperature is not saved**: after a load a burn waits (`BURN WAITING`) until an inlet books once.
- **The effluent's clamp as a component empties**: the burn's first cycles clamp 9.1e-12 mol (booked as a mint, exact);
  the steady runs clamp none.
- **A reactor's default metallurgy** is the rig's carbon steel: hydrogen attack at 35 mm a process year at 50 bar and
  350 °C. Real beds are Cr-Mo steel with a stainless overlay; the trickle bed's default and its choices are the owner's.
