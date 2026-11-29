# Port lines and the desalter unit

Purpose: the restart of the desalter work on a new branch from `main` (owner decision O9, 2026-11-27): the defect
fixes that stand alone, the port line's start modes, the burners, then the desalter as a unit and the test world.

Lanes: fluid step, fluid laws, thermo, plant, runtime (WP1); equipment, client and flowsheet join with WP5. Class: DEFECT.

Status: merged into `main` 2026-11-30 as 0.38.0 (`main` 0.37.3 merged in at `bfb1f9b4c`; final lane on `408f9152b`: test
675, holdGates 11, equipmentGates 38 classes, 4,554 tests, 0 failed; chain-100 exact; GameTests 141 of 141; campaign
refused 0). Open holds against `main`'s 0.37.3 lane: cold seeds 6 and 431 (Open items).
Branch `claude/port-lines-and-desalter-unit-211126`, cut from `main` `95484a59b`; worktree
`.claude/worktrees/port-lines-and-desalter-unit-211126`. The owner's standing approval (2026-11-28): finish the fixes and
merge without per-package approval.

## Documents

- [MERGE_AND_RELEASE_PLAN.md](MERGE_AND_RELEASE_PLAN.md): the merge of `main` 0.37.3, the merge preparation brought up to
  date, the final lane and the release commit (the owner, 2026-11-30).
- [PORT_LINE_AND_DESALTER_PLAN.md](PORT_LINE_AND_DESALTER_PLAN.md): the plan, copied byte for byte from the review
  branch (`4338ad4fe`): what is established, the owner's decisions P1 to P6, step 0's measurements, the branch's
  lanes and numbers, the six work packages, the guard, what is ruled out.
- The review it rests on: `documentation/2026-11-27-desalter-systems-review/DESALTER_SYSTEMS_REVIEW.md` on branch
  `claude/desalter-systems-review-e0b4ff` (`4338ad4fe`), not on this branch.

## Code areas

- WP1: `IslandCertificate`, `BalanceSteps`, `BalanceStart`, `PassiveStepSolver` (the mint of undriven junction
  sets), `PhysicalFluidTopology`, `ColumnOperation`, `ColumnSolve`.
- WP2: `StartSeeds` (the junction flash, a placeholder's taking), `PassiveStepSolver` (the adoption, the carried point's
  taken marks), `PassiveNetwork` (the placeholder mark, the mint), `PhysicalFluidTopology` (8 junction sites),
  `IslandSets`, `FluidCheckpointCodec` (state format 55), `documentation/reference/FORMATS.md`.
- WP3: `ControlConstraints` (`shutLines`), `DeviceModes` (`drivenBackward`), `PassiveStepSolver` (the accepted
  mode of a standing valve, the re-layout after a device change), `StartSeeds` (`changedArrivals`, `changedFlows`).
- WP4: `FiredHeaters` (the still span, `target`, the fuel booking), `FiredCoil` (the floors, `unplanned`),
  `PassiveStepSolver.plan` (its `FiredCoil` case).
- WP5: the desalter's shape and protocol (`DesalterDesign`, `EquipmentShape`, `ValveGeometry`, `EquipmentNetwork`,
  `NetworkProtocol`, shape fields 19, icheme-28); its sheet and spec (`DeviceColumn`, `SheetLayout`, `DesalterSizing`,
  `FluidDeviceSpec`, `Placement`); the kernels and table (`DesalterTable`, `Separation`, `Desalting`); (o1)
  (`PortAccounts`, `PortPlan`, `PassiveStepSolver.ports`, `ColumnOperation`); the unit (`DesalterCut`,
  `DesalterOperation`, `DesalterUnit`, `DesalterFacts`, `IslandCoordinator`, `PhysicalFluidTopology`, `Separators`,
  `FluidFacts`, `FluidCheckpointCodec` at state format 56); the view (`TankOutlets`, `ViewBuilder`). Follow-ups: the
  relief rule (`FluidDeviceSpec.reliefTakes`, `Placement.fittedRelief`, `FluidNetwork`), `IslandCertificate` (back to
  `main`), the connection marks (`ConnectionMarkers`, `DesalterPlantPorts`, `NozzleFaces`, `ExchangerPlantPorts`,
  `EquipmentGhost`, `PipeLayingClient`).
- WP6: the test world (`testworld/CrudeUnitPlant`, `ColumnTestWorld`), the review worlds (`ColumnOperationReviewWorld`,
  `ColumnTestWorldReviewWorld`), the sample (`flowsheet_examples/crude_unit.json`, `crude_contents.json`, the sample
  gates and `SheetFixture`, `tools/crude-unit-sample/`).

## History

- 2026-11-27: the batch opened (WP1, step 0): this README, the plan copied, the INDEX row (`435374614`).
- 2026-11-27: WP1 built by the sub-thread. The seven picks of `claude/desalter-unit-build-fe47a8` applied in order
  without a conflict (`19a1aff98` F6, `813955557` and `2b9e90162` the undriven junction set's mint, `94a017fa5`
  `ConvertersTest`, `543670aee` the pocket at its rest pressure, `65dc1a601` (e1), `a41968264` (n1)). The (e1) pick's
  test did not compile on `main` (measured): its crude-valve case used the in-island desalter's valve (D7:
  `PhysicalFluidTopology.OutletValve`, `ControlValve.desalterFeed`, `compile(..., valves)`). Its production half
  stands on `main` (read: the burner and blanket branch of the run loop did not book a side's outlet run onto its own
  junction). The parent chose option (a): `6eae402cf` keeps the blanket case alone, its assertions unchanged, so the
  (e1) gate covers the compiled lines and has no flow part. F and (r3) of `9e1b25815` ported by hand (`792755c10`):
  the feed port names the design's feed compounds for its island, a start whose feed island lacks one queues one growth
  and `ColumnSolve` refuses it naming them, and the start's state and `held` are the feed on the island's list.
  (r2) and (r4) are left out. Read: the feed port is a VOID, a fixed device, so `PhysicalRegistry.compounds` takes
  its names through `portCompounds`, with no outlet filter; `grow` skips a port whose edit is pending, and an island
  that carries the feed queues none. All four source sets compile. The selection since `19a1aff98^`
  (`affected.mjs select`): `test` 619 of 668 classes (618 run, `LanguageFilesTest` left for the translation commit),
  `holdGates` 9 of 10, `columnGates` 7 of 88, `equipmentGates` 1 of 36. Each task ran once through the lane's filter
  file (`record.init.gradle -PlaneTests`): `test` 3,793 tests, `holdGates` 96, `columnGates` 24, `equipmentGates`
  25 (from the cache); 0 failures and 0 errors. The named gates passed: `WetSteamPhTest`, `UndrivenPocketMintTest`,
  `HeatSideTopologyTest`, `ConvertersTest`, `DesalterFieldWorldTest`, `ColumnRunTest` (61 tests, among them
  `aHeldInletIslandStillReadsTheLevelOfItsSliceStart` and `aRefusedStartIsAskedAgainOnceItsFeedIslandCarriesTheDesignsFeed`:
  starts at ticks 168 and 1567, the growth at 1500, 19 design compounds). No pinned reference failed; the printed lines
  were not compared (the lane's work). The selection also names `fluidSolverRegression` (chain-100) and the GameTest
  and campaign steps as due: they are the final lane's, not run here.
- 2026-11-27: the filter file kept the lane's `left-out.txt` (262 methods), so 7 `ColumnRunTest` and 2
  `ConvertersTest` methods, the two edited test classes, had not run; one `test` invocation by name ran the 9: 0
  failures. `ConvertersTest`'s edited method (`aSupersededOrLapsedReservationIsReleased`) ran in the selection. The
  other 253 left-out methods did not run. `testClasses` does not compile `fluidGameTest` or `mcpCompat`: one more
  compile invocation did, clean. The commits `65dc1a601` to `792755c10` do not compile the test sources alone
  (`6eae402cf` fixes it). Read: the design's 19 compounds against the island cap of 64 (`IslandSets.MAXIMUM_COMPOUNDS`).
- 2026-11-27: the parent accepted WP1 (the picks equal their sources by patch-id) and asked for a gate of F's refusal,
  which `ColumnRunTest`'s fake solver never reached. `f51b95da5`:
  `ColumnSolveTest.aStartWhoseFeedIslandLacksADesignCompoundIsRefusedNamingIt`, on `tia_juana_nitrogen`. An island
  without four of the feed's compounds is refused with "does not carry 4 ... (Ethane, Propane, Isobutane, ...)"; a
  nitrogen line with "19 ... (Methane, Ethane, Propane, ...)". Each text equals `ColumnSolve.lacking` of the lacking
  compounds in world-list order. The full list's start is
  `aStartSolvesTheDesignAndItsTableClosesACycleOnTheNetworksBasis`. `test --tests ColumnSolveTest`: 16 tests, 0 failures.
- 2026-11-27: WP2 built by the sub-thread (owner: "Approve WP2", then "finish the task without my intervention").
  (c1) of batch 2026-11-26-liquid-high-point, which the owner accepted as (A2) on 2026-11-26, came over as its source's
  src hunks in three commits (`f01b9e698`, `bc1216728`, `d6b5d8cc7`): a junction a failed Newton drives to the box's
  pressure floor flashes at the root of its own balance. `LiquidHighPointTest` matched the source's pins (top 3179.14 Pa,
  42.80 kg/s, 7583 Pa with N2; the 0, 6 and 12 m tops liquid). `2ca841f59` merged `claude/port-lines-number-reservations`
  (`81b603468`, not yet on `main`): the reservation rows of state formats 55 and 56, shape fields 19 and icheme-28.
  (z4) (`eee0b6fcf`): a junction built on an empty vessel's ambient is a placeholder that takes what first reaches it
  (`StartSeeds.taken`, 1e-6 kg/s) and sends nothing before; the mark is bit 1 of a node's tag flag byte, state format 55.
  The source's adoption line after `changedArrivals` is left out: it belongs to (v1), the re-layout after a device
  change, which is not on this branch. Moved pins, the source's own: `LiquidHighPointTest`'s top 3179.14 to 3177.79 Pa
  (source 3177.8), with N2 in the supply 12.04 kPa (source 12.0); 42.80 kg/s unchanged; `PlaceholderJunctionTest`: 0 mol
  of N2 reach the void. The selection since `5c639b922` (`test` 463 of 670 classes, `holdGates` 9 of 10,
  `equipmentGates` 1 of 36) ran 2,906, 96 and 25 tests: one failure,
  `ConvertersTest.balanceModeStopsInsideItsDeadband` (the island held, "Newton line search stalled at residual 0.3156;
  active-set pass=0"), a stop point.
- 2026-11-27: the hold traced, one run each, nothing disabled (scratch prints in the worktree's `tmp/wp2-runs/`).
  Measured: the fill valve goes CLOSED to VALVE_REGULATING at a converged pass 0; the regulated balance does not
  converge; the next pass fails on the nitrogen placeholders; at 1.95 ms the open pass converges, junctions 3 and 2 take
  the water and the solve is accepted regulating at 4.985 kg/s; the interval refuses it for a reopened boundary; the
  retry starts from the same unadvanced placeholders, with the refused solve's carried point (4.985 kg/s through the
  line, the valve shut), and its pass 0 stalls at 0.3156 down to 1.9e-6 s. The baseline (`d6b5d8cc7`, no (z4)) fails
  the same passes, accepts the valve OPEN at 0.45 kg/s on compressed nitrogen, retries from that point (reopens at
  attempts 9, 12, 14, 19, 22), is accepted from attempt 22 and regulates from attempt 34. Read: the retry's flows come
  from the step solver's `carry` (written at acceptance, kept through the interval's refusal; the S2 restore runs only
  on a throw), passed by `carriedPoint`, which compares structure only for a step solve.
- 2026-11-27: the correction of (z4) (`d9ea39117`), the first change beyond the plan's text, chosen by the parent: a
  carried point records the placeholders its solve took (`CarriedPoint.taken`, null where none), and `carriedPoint`
  refuses one whose taken node is still a placeholder in the input. With no placeholder on an island nothing changes
  (read: `taken` is non-null only after an adoption). One traced run: the retry starts from the balance, its pass 0
  converges in one iteration, reopens at attempts 9 and 11, accepted from attempt 12 (9.8e-4 s) regulating at
  4.985 kg/s; the slice 11 accepted and 12 rejected steps (baseline 19 and 23). The selection since `eee0b6fcf`
  (`test` 346 of 670 classes, `holdGates` 5 of 10; no test class edited) ran once: 2,078 and 87 tests, 0 failures.
  Among them `ConvertersTest` (8), `PlaceholderJunctionTest` (4), `LiquidHighPointTest` (5),
  `FluidCheckpointCodecTest` (22), `UndrivenPocketMintTest` (3), `BlanketDrainWorldTest` (1). No assertion was edited;
  no pinned reference failed; the printed lines were not compared. Read: the carried modes (`carryModes`, the movers'
  start and `refusedInlets`) do not pass through `carriedPoint`; they carry modes, not the taken states.
- 2026-11-27: WP3 stopped and open. The gate `PortLineFirstOpeningTest` (`7af0f402b`, a holdGates class) rebuilds
  island 1587's first opening from its dump (17 nodes, 17 pipes, the convection and fired coils at firing 1) in three
  cases: the line's first opening, the line shut when the offer returns to 0, the valves' roles when the demand falls
  under the offer. Step B (`0cb74fbd9`, WIP: a standing valve accepted CLOSED starts open where its line has a target
  and nothing drives it backward) and step C, (v1) (`18cff3cdc`, WIP: the next pass laid out for what its flows
  deliver after a device change, with the adoption after it; not (u1)) stay WIP commits. (v1)'s own gate,
  `JunctionWaterTraceTest.aFlowValveOpenedOntoAnAirFilledJunctionPassesItsWater` (the edit at the same revision: no
  (u1) here): 11 refused steps before the port, passes after it. The three gate cases stay red on "no refused
  substep", unedited. Measured, the first opening (slice 0.2 s), one run each:

  | | attempts | accepted | passes | Newton solves | iterations | backtracks | result |
  |---|---|---|---|---|---|---|---|
  | old branch base | 20 | - | 202 | - | - | - | held |
  | old branch with the rule | 1 | 1 | 2 | 17 | 37 | 0 | committed |
  | this branch before B | 17 | 9 | 54 | 129 | 517 | 726 | committed, 8 refused |
  | after B | 20 | 0 | 148 | 418 | 2103 | 8448 | held (residual 121.6) |
  | after B and (v1) | 13 | 7 | 58 | 153 | 845 | 3092 | committed whole, 6 refused |

  After B and (v1) the oil valve regulates at 83.5469 kg/s, the feed valve open at the same; the refusals are 5
  line-search stalls and 1 iteration limit; no attempt exhausts the slice. Measured for the layout: (v1)'s run stops at
  header 985 (two other open connections), so the junctions past it stay vapour placeholders; the failing rows sit on
  those, and after a taking at the converged-pass site on junction 30's continuity row (120.8, then 121.6). Candidate,
  not traced: that this stop is the cause. Read: the placeholders stand near 250 kPa, not the 1421 kPa they were built
  with, by the mint's rule: `mintJunctions` lays them on `DeviceModes.initialModes`, which opens a standing valve even
  on a line whose target is 0, so they settle hydrostatic with the void; left as is. Read: a junction's rows
  (`PhaseLayout.junctionRows`) are the basis-1 mass fractions, continuity (net mass flow, kg/s), enthalpy, then
  normalisation, so with 21 components row 20 is continuity and row 21 enthalpy. The parent's decision: no further rule
  is ported; WP4 goes on from this head, and its port-line case's first-slice number decides WP3.
- 2026-11-27: WP4 built (`0b0b56e89`, owner's decisions O6 and P5: fire follows flow). `FiredHeaters.booked`: a still
  radiant span (under 1e-6 kg/s) asks no demand, clears `delivering` and wakes the fuel islands; the heater is marked
  still (not saved, like `delivering`), so `target` asks no fuel, the debt included, which waits for the stream, and a
  fuel slice booked while still sets no delivery (read: with both islands dispatched together, the fuel slice planned
  while the stream flowed delivered after the still booking and latched `delivering`, so the restart fired at limit 1).
  The still-tubes rule and its comment are gone. `FiredCoil.heat`'s first form and its step form without a fitting floor
  at 0; `FiredCoil.unplanned` (moved from the plan's no-curve line before the gates' first run, then changed) fires only
  where the limit allows heat. `delivering` is not saved (read). The gates failed before the change (6 cases: the
  still-tubes demand, the latched limit, the negative heat, the no-curve firing) and pass after it. `FiredCoilTest` ran once after the change; `FiredHeaterFuelTest` twice:
  the first run (4 failures) had the stream at a 900 kPa drain, 21.8 kg/s, beyond the coil's duty (firing 0.316, the
  outlet at 361.5 K), so the lag never came; the test was edited to the 999 kPa drain (and the rise to 995 kPa) and the
  class ran again, passing.
  `FiredHeaterFuelTest` (14): the still-tubes case is replaced by four: a still coil burns nothing and its first stream
  relights the burners; the same with both islands dispatched together; a stop and a restart with a live debt (47.7 MJ,
  held through 6 still rounds, repaid after the relight); a stop beside a delivering fuel slice. Measured on the rig (water
  at 2.01 kg/s, set 443.15 K, duty 3.5 MW, 20 s slices): the first flowing slice takes no heat and asks the duty's fuel;
  the outlet stands at 443.11 K one round later (two together); the outlet buffer 9.70 kg, τ 4.8 s, τ ln 2 3.3 s. The duty
  bound is read on slice averages (5 steps each): at most 1220 kW of 3500 in the relighting rounds, 2368 kW in the rise
  before the stop. `aHeaterThatKnowsNoFuelIslandWakesTheIslands
  HoldingItsBurners` rested on the still-tubes demand: restated on a flowing stream, its assertions unchanged.
  `FiredCoilTest` (7): a stream above the set point takes 0 in every form; limit 0 takes 0 with or without a curve.
  `PortLineFirstOpeningTest.theOpeningWithTheBurnersOutCommitsAndItsOutletsReachTheSetPoint`, the plant's opening after
  WP4 (coils at limit 0 for the opening and the slice after, then 1): the opening commits whole in 3 attempts, 2 accepted,
  1 refused (iteration limit), 8 passes, 28 Newton solves, 129 iterations, 156 backtracks, the oil valve regulating and
  the feed valve open at 83.5469 kg/s. The old branch's prototype: 1 attempt, 2 passes, 17 solves, 36 iterations, 0
  backtracks; this branch's WP3 gate with the coils at firing 1: 13 attempts, 58 passes, 6 refused. 50 slices after it
  commit whole, 0 refused; the most heat over duty in a slice 0.955 (old, per step: 0.936). The radiant outlets 423.9 and
  421.5 K (slice 2), 495.3 and 489.2 K (5), 578.2 and 569.0 K (10), 638.15 and 638.15 K (50); the old branch 636.3 and
  632.7 K at its 51st. The buffers after the opening: 164.5 and 167.6 kg at the radiant outlets (old 580.45 kg), 49 to
  210 kg elsewhere. Not traced: why the buffers and the outlets' lag differ from the old branch's, or the opening's one
  refusal; the number does not separate B and (v1) from the burner change. The selection since `7af0f402b^` (`test` 346 of 670 classes, `holdGates` 6 of 11,
  `equipmentGates` 10 of 36; `FiredHeaterFuelTest` and `FiredCoilTest` left out of it: their passes after the change
  stand, only a comment changed since) ran once: 2,064, 91 and 108 tests; the only failures are WP3's three cases, red
  and unedited. No pinned reference moved; the printed lines were not compared.

- 2026-11-27: WP3 closed by the owner's choice ("Keep fix and (v1)"): step B (`0cb74fbd9`) and (v1) (`18cff3cdc`) are
  final under those WIP subjects, kept as they are; (z1) is not brought. `80eeb8f10` restates the gate on the start the
  plant reaches after WP4: the coils out (limit 0) for the opening and the slice after it, then lit. The fired start (both
  coils at firing 1 and limit 1 on the still line) cannot be reached after WP4 and is kept in the class doc as a measured
  record. `theLinesFirstOpeningCommitsWhole` is removed: the burners-out case is the first opening. "No refused substep"
  is replaced by bounds of twice the measured attempts, guards against the 13 to 20 attempts of the other starts, not
  pins: the opening (every case) at most 6; the shut case's slices at most 2 (each of its 10 slices measured no step
  attempt; 2 is twice the one attempt a stepped slice takes at least); the roles case's at most 14 (its worst, slice 1 at
  the demand of 40 kg/s, 7 attempts, 4 accepted, 3 refused, line-search stalls, 79 passes). The class ran once, by name,
  before the bounds were set: 3 tests, 0 failures; the bound edit itself has not run. The first opening, measured:

  | | attempts | accepted | refused | passes | Newton solves | iterations | backtracks | result |
  |---|---|---|---|---|---|---|---|---|
  | fired start, before B | 17 | 9 | 8 | 54 | 129 | 517 | 726 | committed |
  | fired start, B | 20 | 0 | 20 | 148 | 418 | 2103 | 8448 | held |
  | fired start, B and (v1) | 13 | 7 | 6 | 58 | 153 | 845 | 3092 | committed |
  | burners out, B and (v1) and WP4 | 3 | 2 | 1 | 8 | 28 | 129 | 156 | committed |

- 2026-11-27: WP5 step 0, the port inventory (read only, no code change, no Gradle run), in the worktree's
  `tmp/wp5-inventory/INVENTORY.md`: every line of `git diff HEAD 328a228a5` (141 files, +7014 −2143) classed by blame.
  BRING +4681 / −1160 in 103 files (production +2678 / −374), HAVE +202 / −802, LEAVE +1409 / −72, WP6 +633 / −81,
  UNKNOWN +89 / −28 (docs, a guard comment, two test cases, the review worlds' start commits). Four dependencies of
  BRING on LEAVE: the surviving D1/D2 controls and outlet-valve path (`2c44b4610`), the clamp bodies of probe
  `45c510290`, the vestigial `Inventory` fields, and the pins measured with the LEAVE rules in the tree (candidate).
  Six stages proposed (shape and protocol; spec and controls; kernels and table; cut, unit and state 56; view; sample).
- 2026-11-27: WP5 built by the sub-thread (owner's standing approval): the desalter as a boundary unit, by content from
  `328a228a5`, this branch's forms kept. Commits: S1 shape and protocol `35a248b75`; S2 sheet, spec and controls
  `887368c2d`, its wash port's label `f0ab1e58c`; S3 kernels and table `5aae4455f`; S3b (o1) `fde4404e2`; S4 the cut,
  the cycle and its state (state format 56) `49d2e9d47`, its FORMATS rows folded `64d55e2a7`; S5 the view `2233f5086`.
  Taken whole: S1 `DesalterDesign`, `EquipmentShape`, `ShapeRasterizer`, `ValveGeometry`, `ConstructorColumn`,
  `EquipmentConstructorScreen`, `EquipmentNetwork`, the two block entities, `shapes-19.snbt`, `layouts.txt`,
  `EngineeringExport`; S2 `DeviceColumn`, `SheetLayout`, `FluidDeviceScreen`, `BuiltInInputs`,
  `StructureRegistration`, `DesalterSizing`, `SheetSizing`, `DesalterPrototypes`; S3 `DesalterTable`, `Separation`,
  `Desalting`, the sheet's `DesalterUnit`; S3b `PortAccounts`, `PortPlan`; S4 `DesalterFacts`, the runtime
  `DesalterUnit`, `FactsSection`, `Integrity`, `IslandScheduler`, `Reactions`, `Separators`, `WorldTopologyLedger`, the
  three `ProcessSolve` classes, `ValveSignal`, `DesalterCut` (less the probe's lines, the clamp in (o1)'s one-line
  form); S5 `TankOutlets`, `ViewBuilder`, `DesalterOperation`; with their tests. Merged by hunk: `NetworkProtocol` and
  `FORMATS.md` name this batch; `en_us.json` 16 keys; `FluidNetwork`, `Placement`, `FluidDeviceSpec`, `FluidFacts`,
  `FluidWorldAuthority`, `PhysicalRegistry` less the node fields and the D1/D2 survivors; `PhysicalFluidTopology` keeps
  (z4) and adds the cut port node at the ambient; `FluidCheckpointCodec` the units' state at 56, 55's node layout
  (decision 3); `IslandCoordinator` less (g1); `FlowControl` the unit valve's doc, not (u1); `StepEquations` the
  `massShare` line; `ColumnOperation`, `PassiveStepSolver`, `ColumnRunTest` (o1)'s hunks, not (r2) or the WARN line.
  Not brought, no BRING reader (decision 1): `Placement.desalterPressure` and `interfaceHeight`, the two
  `FluidWorldAuthority` setters, `fittedRelief`'s control line, `reliefTakes`' control clause, the relief guard of
  `FluidNetwork`'s relief edit. The node fields `interfaceSet` and `washRatio` have no reader beyond copy, `equals`,
  `hashCode` and the codec (read). Pins: none moved but the corpus: `FluidFactsCompatTest`'s writer rewrote
  `schema-37` (a `desalters=` line, registrations 65 to 66, shaped 5 to 6, moles 25896.19774227732 to
  25896.197742357537, destroyed salt 0.30890047933142123 to 0.3089004793314243). The unit's values match the source's
  stored run to about 1e-10 relative (`DesalterOperationTest`: unit load 19.738665308742114 to 19.741096545866128, fill
  overshoot 7.763e-7, field power 226.02941396544966 W; `DesalterTableTest`: N 17.660, X_salt 0.9291); closures at
  roundoff (steady moles 1.5e-15, energy 7.7e-16). `PortLineFirstOpeningTest` after (o1): 3 attempts, 1 refused, 8
  passes, as before; `ColumnRunTest`'s clamp counters 0. The sample (S6) moved to WP6 whole (parent's option C):
  `CrudeUnitSampleTest` reads `CrudeUnitPlant.STARTUP_OUTLET` and its tool builds from `CrudeUnitPlant.sized`, both WP6;
  its paths stand at HEAD's form (the worktree's `tmp/wp5-inventory/RESIDUAL.md`, "WP6: the sample"). The selection
  since `bcfc84a64` ran once per task through the filter file, leaving out `LanguageFilesTest`, `UnitTextTest` and
  `EquipmentLayoutGoldenTest` (passed at S1, nothing it loads changed since): `test` 4,052 tests, `holdGates` 99,
  `columnGates` 24, `equipmentGates` 333. One failure, `FormatsTableTest` (the 55 row still named
  `FluidCheckpointCodec#VERSION`), fixed by `64d55e2a7`; its class passes. HEAD's sample tests pass (`CrudePagesTest`,
  `DrawCallTest`, `FlowsheetExamplesTest`, `SampleMaterialsTest`, `SampleReactionsTest`, `SizingPageTest`,
  `CrudeUnitSampleTest`). The filter file keeps the lane's `left-out.txt` (307 methods); the 24 of them in classes
  WP5 brought or edited ran once more by name: `ColumnRunTest` 7, `FluidFactsCompatTest` 5 (the corpus method among
  them), `FluidPacketCodecTest` 2, `EquipmentNetworkCodecTest` 1, `EquipmentShapeCompatTest` 1, `ProcessUnitTest` 7, 0
  failures; `ProcessUnitTest`'s other 3 fail (open items). The four (o1) clamp asserts ran in the selection. The
  residual against the source (95 files) is in `RESIDUAL.md`.
- 2026-11-27: WP5's follow-ups (parent's review, two rounds; results in the worktree's `tmp/wp5-runs/followups/`).
  A (`a3bb1572a`): the safety valve stands above the pressure control (decision 1 restated: these are clauses inside
  `main`'s own methods). Three source lines of `2c44b4610`: `reliefTakes` refuses a set at or below the control,
  `fittedRelief` starts a fitted valve at 1.1 times it rounded up to 1 kPa, `FluidNetwork`'s relief edit refuses one at
  or below it. `2c44b4610` had no case for it; `DesalterControlsTest.aFittedSafetyValveStandsAboveThePressureControlsSet`
  (control 1e6 Pa: fitted 1,100,000 Pa; refused at the control and 1 kPa under it, taken 1 kPa over). B (`1578b4428`):
  `IslandCertificate` back to `main`'s form; its F6 line resolved slice inputs that nothing produces after step 7. C:
  (`76e704680`, owner, 2026-11-27, "Keep 0.8 m": the desalter's nozzles keep taking pipes up to 0.8 m, a larger pipe's
  neck drawn over the nozzle's own built-in parts). Measured first (probe, `tmp/wp5-runs/followups/C/`): 42 necks
  (FEED, WATER, BOOT_DRAIN on 14 sizes) did not clear even at their design pipe; BOOT_DRAIN and WATER met only their own
  valve, FEED also the static mixer, the tee and WATER's neck; LIQUID_OUTLET cleared because its valve sits at its neck's
  base. `ProcessUnitTest.NozzleRoom` now leaves a nozzle's own line out of its neck's check (its valve; on the feed the
  mixer, the tee and the wash water neck at the tee), each part rebuilt as `DesalterDesign` places it and found among the
  unit's solids by value; every other solid counts. All 42 clear at 0.8 m; TOUCHES, `NozzleBore` and `src/main`
  unchanged. `aNecksOwnLineIsNotCountedButAnotherNozzlesValveIs`: the crude valve counts against the wash water's neck and
  the wash valve against the feed's. D (`4abf69019`, owner: "you need markers on the inlet
  to make it obvious for users about where to connect oil and where to connect water, as well as outlets"):
  `ExchangerConnectionMarkers` became `ConnectionMarkers`, its mark a label, a colour and a direction, so the
  exchanger's ring, arrow and label also mark a desalter's four connections, "Crude in", "Wash water in", "Desalted
  crude out", "Brine out" (`DesalterPlantPorts`; the oil's two amber, the water's two teal). The constructor's preview of
  an unbuilt desalter draws them with the first pipe's cell, and the pipe-laying tool draws them on a built one, labels
  within 18 blocks, its hint naming the nozzle ("Crude in · free · fits up to 0.8 m"). `NozzleFaces` is the
  nozzle-to-port lookup the exchanger's and the desalter's ports share (`75d47fc93`: a desalter's port holds it, so
  `designsShareOnlyTheKit` finds no exchanger type in a desalter's file). S1's first `SentDesignTagsTest` run failed on
  `designs-2.snbt`: its expected print was HEAD's, without the three new shape fields; the class taken whole passed.
  The selection since `0cddb5f3c` (A, B, D; without `LanguageFilesTest` and `UnitTextTest`) ran once per task: `test`
  2,670 tests, `holdGates` 92, `equipmentGates` 231; one failure, `ProcessUnitTest.designsShareOnlyTheKit`
  (`DesalterPlantPorts -> ExchangerBypassRoute`), fixed by `75d47fc93`. After it and C, `ProcessUnitTest` ran whole by
  name and the selection since `4abf69019` ran once: `test` 84, `holdGates` 3, `equipmentGates` 214 (`EquipmentLayoutGoldenTest`
  among them), 0 failures. No golden, corpus or other kind's result moved.
- 2026-11-27: WP6 W1, the port (owner's standing approval; results and the pre-run checklist in the worktree's
  `tmp/wp6-run/`, the scan in `tmp/wp6-port/`). The scan first: of the 1,091 lines WP6 adds, none names a declaration
  only `328a228a5` has (read whole against the pre-port head `39f2cf85b`: 70 identifiers it lacks, each declared in
  WP6's own files or Gradle DSL); the 94 left-out symbols match
  only by common words, `mixedInlet` being (r4)'s, which WP6 brings. Read on the head: no step of the start rests on
  (r2), (g1), (z1) or (t1); `9e1b25815`'s plant lines are `cold()` and `mixedInlet` only; `fueled()` waits for the
  fuel lines and for burners that are not NO POWER, which WP4's still coil does not raise. Brought from `328a228a5`:
  the plant and the world (`6cec1f8a1`; the probe's nozzle log of `45c510290` left out, the desalter's report line at
  its form before it; `0c027b643` touches no WP6 file), the review worlds (`2221924ff`), the sample (`7ad82933c`:
  `recordCrudeUnitSample -Pwrite` on this branch writes `crude_unit.json` byte for byte the source's; its language key
  came with WP5 S2). Each commit compiles in every source set. The selection since `6cec1f8a1^` (without
  `LanguageFilesTest`), once per task: `test` 227 classes, 1,275 tests; `holdGates` 15 classes, 98 tests
  (`CrudeUnitSampleTest`, `PortLineFirstOpeningTest`); `equipmentGates` 2 classes, 29 tests; 0 failures, no hold. The
  gametest it marks due is the world run, which waits for the parent's word.
- 2026-11-27: WP6 E, the desalter's instruments (owner: "For the accessory: built-in P, T, level, optional PSV";
  results in the worktree's `tmp/wp6-run/E/`). By the existing policy (`EquipmentInstruments.automatic`, one flag on
  each probe) a desalter's pressure, temperature and level probes are built in: wired and drawn with it, three
  transmitter heads, no wrench place on them; its PSV flange stays reserved and optional. The built-in channels are
  pressure (the unit's state pressure), interface (the free water's height, as before) and the new temperature
  (`DESALTER:TEMPERATURE`, its contents' temperature), all read from the unit's published view. A drum is unchanged.
  The level changed meaning with the fitting's kind (parent's decision): the built-in level is the interface
  (`DESALTER:INTERFACE`), where the hand-fitted `level_body` read the whole liquid level, about the full height in a
  vessel that runs full; a hand-fitted level gauge on a desalter no longer exists. The three roles are dispatched
  explicitly; a `DESALTER:` role none of them reads nothing (UNAVAILABLE, as a port's unknown kind), never the
  pressure. The safety valve, option (a) (parent's decision: the owner asked for an optional PSV; a relief law belongs
  to the design-pressure package): it stays an optional fitting and stays inert on a unit desalter. No saved field,
  packet, accessory fact, layout row or golden moved (`EquipmentLayoutGoldenTest` 6 of 6). New gates:
  `DesalterInstrumentsTest` (every desalter size and heading; the drums), `GaugeAccessoriesTest` (no vessel mount on a
  desalter), `BuiltInInputsTest` (the three readings, an unknown role), `DesalterOperationTest` (a unit with a safety
  valve fitted and piped to a void: no hold, no relief connection, nothing carried). `BuiltInInputs.read` takes its
  missing views through a lambda, so a cached view reads without a world.
- 2026-11-27: WP6 W2, the one world run (parent's word; `43092e699`, the 20,000-tick timeout; report and log in the
  worktree's `tmp/wp6-run/`, the saved world in `tmp/wp6-run/world/`). The review passed (exit 0), no hold. The plan's
  (g1) observable, seen once, cleared, no rule: island 1587 held on the round deadline at committed 6,388 and the
  charge line read FULL again by 6,448 (at most 60 ticks lost, computed). Steps: valves 167, settle 187, drive 200, fuel 400, fill 6,308, warm 6,508
  (its 200-tick cap, unwarmed), fed 6,809. V-101 at 1,421.0 kPa with no gas; the feed at the tower 477.5 mol/s at
  6,509 and 615.8 mol/s (137.5 kg/s) at 6,809, against the bar of 355.2. Found, no change made: the review's wait ends
  at its first call (the source's form), so its 1,600 ticks did not run; the charge pump at its top speed gives 131.7
  of its 167.4 kg/s; H-101 at NO_FUEL through WARM, both radiant outlets at 638.1 K by 6,809; the column's composition
  solve refused (INFEASIBLE_SPECIFICATION).
- 2026-11-27: WP6 W2's follow-ups (headless; results in the worktree's `tmp/wp6-run/followups/`). The review's wait
  now holds until its end (`c22c4bfe3`, compiled, not run); `ColumnOperationReviewWorld`'s waits already did. A
  print-only probe of V3's static cooling admission at 0.867 of the design feed and 506.9 K does not reproduce the
  run's refusal (41.05 MW authored against 60.79 MW available, admitted), so it says nothing of the other cases; it
  is deleted. The charge pump's shortfall is the plant's line, not the unit's port: the port stands at the unit's set,
  1,421 kPa, as the sheet sized for; the pump at its top speed meets a line that takes 236 kPa over that set at
  548 m3/h, where the sheet sized 179 kPa at 730 m3/h (computed). The fuel rig's relight (both islands dispatched
  together) lags two 20 s slices; at the world's 100-tick cadence (5 s of play at factor 4) that is 200 ticks, past
  WARM's 200-tick cap whenever the first flow comes after the fill (computed).
- 2026-11-27: WP6 W2's read-back and B (results in the worktree's `tmp/wp6-run/readback/` and `followups/`).
  - The save (state 56, tick 6,831): the charge island 1585 (cadence 25) splits the line's drop as the open items
    state.
  - The column holds only its table from tick 446, applied at 646: alpha 1.0 at 638.15 K, the design's steam and
    pumparound duties per mole. It holds no job: the refused solve's inputs are not saved.
  - B: NO FUEL means fuel asked and not delivered. A fuel slice that asked and passed nothing raises it, as does a
    heater no fuel island books for. Fuel first asked is on its way until the fuel slice that asks for it is booked,
    and a stop clears the verdict.
  - B's gates: the relight rounds raise none, nor does a first stream's radiant slice booked before its fuel. A dead
    fuel line alarms on its first asking slice: the same round as before, or one round later when both islands are
    dispatched together.

- 2026-11-27: WP6 C and D (read-only report, then one probe and one gate; results in the worktree's `tmp/wp6-run/bubble/`).
  - C: V-101 runs at the sheet's pressure, so P-101's outlet does not set the world's flow; V-101's own set does.
    The design crude's bubble pressure with its 5 % wash is 612.3 kPa at 393.3 K and 732.2 kPa at 403.15 K (measured
    by a scratch probe, not committed); the mix holds no vapour at 1,080, 1,180 or 1,421 kPa at 393.3 K. A set of 882 to
    1,085 kPa holds both the 150 kPa margin and the pump's 20 % excess (computed). Not applied.
  - D: `aFuelLineRemovedUnderFiringRaisesNoFuelAndTheCoilTakesNoHeat`. The receiver fires its buffer for 5 rounds after
    the cut, then LOW FUEL, then NO FUEL from round 8; the coil then takes no heat. The one lent slice is 59.5 MJ of coil
    heat that no fuel repays (measured), as with any supply that runs dry.
- 2026-11-27: WP6 (i), the owner's choice: the charge pump at the centrifugal pump's head limit (`30ce71bf0`, `dababf754`,
  `53bc0bc2d`, `9977c7700`). P-101's outlet 18.8 bar (rise 1,730 kPa, head 204.0 m against PUMP_HEAD's 204.5 m), H-102's
  typed drops at its built coils' 1.06 and 1.34 bar, V-101 at its own set of 1,421.02 kPa, the wash pump at its 16 bar.
  - Correction: `30ce71bf0` gave the pump's heat as the reason the units after V-101 move. That heat is about 0.06 % of
    the column's move (measured, by a probe). The path is V-101's set in the typed-drop run: V-101 1,520.0 to 1,421.02 kPa,
    H-101's outlet 710.0 to 611.0 kPa, charge vapour 0.58607 to 0.62435, condenser +0.821 MW. In the Size-all run the
    condenser moves +0.6 kW. Gains: +8.3 kW of condenser per kPa less at H-101's outlet, +2.5 kW per K of crude (computed).
  - H-102 idle: a heater that is out reports the heat it gave, 0 (`53bc0bc2d`); it read -1.369e-3 W, the flash's closure.
  - Moved references (premises: C the change itself; V V-101's set in the typed-drop run, 99 kPa under its old remainder;
    W the crude 0.20 K warmer at V-101, 0.16 K of the pump's heat and 0.04 K of V-101's set; all measured):

    | Reference | Old | New | Bound | Premise |
    |---|---|---|---|---|
    | P-101 rise / head / rated head (sizing) | 1,450 kPa / 171.0 m / 156.32 m | 1,730 / 204.0 / 186.50 | PUMP_HEAD <= 204.5 m | C |
    | P-101 shaft / electric / motor | 319.4 / 333.4 / 400 kW | 381.1 / 397.8 / 500 | motor 1.2 x shaft | C |
    | `p101` PUMP_HEAD | 171 | 204.0 | 0.5 | C |
    | `p101sPathEndsAtTheDesalter`: H-102 step, lost, from, set | 0.80, 2.25, 16.00, false | 2.40, 3.85, 18.80, true | 0.005 | C |
    | `v101SettlesTheWashWater`: P-101 path set | false | true | - | C |
    | `theSampleSizedMovesAsThePlanSays`: charge before sizing, H-101 duty, vapour | 7.10 bar, 74.35 MW, 0.586 | 6.11, 75.22, 0.624 | 0.005 | V |
    | V-101 path: H-101, charge, lost, feed tray | 0.763, 0.034, 1.43, 2.68 bar | 0.870, 0.042, 1.54, 2.69 | 0.005 | V |
    | `h101TakesACabin` HEATER_DUTY low | 81.78 MW | 82.75 | 0.05 | V |
    | `e101`: surface low, LMTD surface, hot end, over need | 1,197.4, 483.5, 75.08, 26.8 | 1,202.7, 485.5, 75.42, 26.3 | 0.5, 0.5, 0.05, 0.5 | V |
    | `e101`: cold end, approach | 41.37, 41.36 | 41.19, 41.18 | 0.05 | W |
    | `theViscousFilmRaisesTheCleanNeeds` E-101 clean | 718.0 | 721.3 | 0.5 | V |
    | `v101SettlesTheWashWater`: settle, cold, power | 15.13, 122.1, 21.79 | 15.14, 122.3, 21.86 | 0.005, 0.05, 0.05 | W |
    | `h102IdlesInTheSteadyRun` duty | -4.68e-4 W (old) / -1.369e-3 W | 0 (fixed, not restated) | 1e-3 | - |
    | Column flood, 7.5 m and 7 m | 77.26, 88.7 | 78.54, 89.8 | 0.5 | V |
    | Condenser shell drop; air cooler surface; reflux pump rated | 0.12; 1,236; 74.5 | 0.127; 1,269; 76.2 | 0.005; 10; 0.5 | V |
    | Line probes: crude 5, charge, RESIDUE, OFFGAS, NAPHTHA | 0.086, 0.069, 0.188, 0.075, 0.176 | 0.087, 0.085, 0.187, 0.072, 0.185 | 0.0006 | V |
    | `SampleMaterialsTest` top: CS, Cr, SS, Ni | 8.6219, 8.6219, 2.5866, 0.1724 | 8.6202, 8.6202, 2.5861, 0.1724 | 1e-4 | V |
    | `SampleMaterialsTest` plain feed: CS, Cr, SS, Ni | 1.9369, 0.1162, 0.0194, 0.0194 | 1.9632, 0.1178, 0.0196, 0.0196 | 1e-4 | V |
    | crude_contents.json: top pH, top CS, bottom CS | 1.57391, 8.6219, 0.3926 | 1.57415, 8.6202, 0.4012 | recording | V |
    | Sizing log: V-101 T, settling, salt removed | 395.31 K, 17.635, 0.90102 | 395.47, 17.640, 0.90104 | - | W |
    | Sizing log: H-101 duty, vapour, cabin; E-101 approach, need | 70.665 MW, 0.38360, 77.73; 41.33, 1,192 | 70.610, 0.38362, 77.67; 41.18, 1,195 | - | W |
    | Sizing log: T-101 condenser (typed-drop run) | 29.234 MW | 30.056 | - | V |
    | Sizing log: cold start, heaters' spare, fuel; crude at H-102 | 152.6 MW, 32.6 %, 69.4 MW; 131.4 °C | 152.5, 32.7, 69.3; 131.5 | - | W |

- 2026-11-27: WP8 step 0, the column's port pressures (read only; `tmp/wp8-inventory/INVENTORY.md`). Every world port of the test column stands at the top, 2.50 bar, because its preset authors a stage drop of 0 with an 8 m diameter; the stages stand 4 to 20 kPa higher (2.54 to 2.70 bar, the sheet's solved profile). No code zeroes the drop for a diameter, and no table moves a port. Options (a) set at the start from the design's hydraulic drop, (b) moved per table, (c) per cycle; (a) recommended.

- 2026-11-27: WP7 step 0 (M0), the multistage pump's inventory (read only; `tmp/wp7-inventory/INVENTORY.md`). The 2 MPa constant bounds only the bare in-line pump; a casing is held by PumpDesign's 300 m rated head and the sizer's 204.5 m design-head MUST. The test world's charge pump with its 20 % spare (194.1 m rated) stays one stage under the plan's rule; the hydrotreater charge (300 m³/h, 20 MPa) is 12 stages. Proposed top: 3,000 m of head. Six owner questions (stage head, speed, bare pump, Auto's plunger threshold, motor cap, datasheet power).

- 2026-11-27: WP7 step 1, the sizer's head limit on the casing's range and the charge pump at its 20 % spare (`f778ecf92`, then the
  1B commits). Part A: the PUMP_HEAD row reads the design head against `PumpDesign.MAX_HEAD` (300 m rated) times the curve's
  share at the design flow (`PumpSizing.share`), red exactly where `built` falls back; `mostHead` keeps the bare pump's 2 MPa
  as head (204.5 m) for Auto's type alone. Part B: P-101 at 19.5 bar gives 1.207 of the run's flow into V-101 at its set
  (19.4 bar: 1.198; computed on its law). Correction: the constant's comment gave 1.147 at 18.8 bar; the same method gives
  1.143 (it was not recomputed when the outlet moved from 16 bar). Premise of the moves, measured: heat, P-101's extra 15.42 kW
  of shaft work warms the crude 0.040 K ahead of V-101, the brine carries 1.41 kW out and H-101 fires 13.97 kW less (energy
  from P-101's suction to H-101's outlet closes at 0.0 W); water, V-101 0.040 K warmer keeps 0.0017 mol/s more water in the
  oil (brine -0.0017), which reaches the overhead. E-101's surface checked against its LMTD: 56.5895 to 56.5525 K, +0.79 m2
  computed against +0.71 measured.

    | Reference | Old | New | Bound | Effect |
    |---|---|---|---|---|
    | `LimitTest` PUMP_HEAD value | 2e6 Pa | 300 m | exact | Part A |
    | `UnitSizingTest` 731 m3/h at 210 m on 0.30 m | red (204.5 m) | green (304.5 m); 320 m red | lamp | Part A |
    | `p101` PUMP_HEAD | 204.0 | 212.3 | 0.5 | P-101 |
    | `p101sPathEndsAtTheDesalter` from | 18.80 | 19.50 bar | 0.005 | P-101 |
    | `v101SettlesTheWashWater` DESALTER_COLD | 122.3 | 122.36 °C | 0.05 | heat |
    | `e101` EXCHANGER_SURFACE low | 1202.7 | 1203.4 m2 | 0.5 | heat |
    | `theSampleSizedMovesAsThePlanSays` H-101 duty | 75.22 | 75.21 MW | 0.005 | heat |
    | `SampleMaterialsTest` top carbon steel, chromium | 8.6202, 8.6202 | 8.6200, 8.6200 mm/a | 1e-4 | water |
    | crude_contents.json top pH, top CS, bottom CS | 1.574151, 8.620197, 0.4011630 | 1.574173, 8.620040, 0.4011632 | recording | water |
    | Sizing log P-101 rise, head, rated head, shaft, motor | 1,730 kPa, 204.0, 186.50, 381.1 kW, 500 kW | 1,800, 212.3, 194.05, 396.5, 500 | - | P-101 |
    | Sizing log V-101 T, power; E-101 cold end, approach; H-101 duty, cabin | 395.4685 K, 24.73 kW; 41.18, 41.18; 70.610 MW, 77.67 | 395.5086, 24.75; 41.14, 41.15; 70.596, 77.66 | - | heat |

- 2026-11-27: WP8 step 1, the column's ports at their stage pressure from the start's own solve (`d3216e372`, `4e8137b7b`;
  the owner's "Set at start", "from the start"). Step A, computed on the default crude column at its design feed: the start's
  drop 21,349.3 Pa (dry 5,755.9, liquid 15,593.4), 547.42 Pa an interval; targets feed (tray 37) 269.707 kPa, draws
  (10, 18, 28) 254.93, 259.31, 264.78, bottoms and the sump's steam 271.349, overhead 250.000. The solved draws stand 1.0 to
  1.5 kPa below the uniform split; the bottoms match.
  - The solve: `ColumnSolve.Job` carries the feed's and each steam's pressure. A START (no state: the first start, a restart,
    a rebuildProbes solve) takes the design's stage pressure on V3's rule (`PortConditions.stage`, `top + (min(j, N) - 1) *
    drop`, where the solve took `top + j * drop` before); a solve of a taken state takes its ports' registered pressures.
    So every START shares the design's reference.
  - The ports: one rule for every port (`PortConditions.pressure`). They move once, at the first table of a run (both
    install sites), by the table's `flood().drop(1)` over N - 1; not at restore, not by a later table, not by a
    rebuildProbes solve; nothing where the table has no hydraulics. `ColumnOperation.move` submits each as its
    registration at revision + 1, and `FluidWorldAuthority.tick` calls it after `runtime.tick`, so the edit is queued in
    the install's tick. A queued event is saved with the world, so a save loses no move, except that of a port that had
    an event queued at the install (its move waits in memory for it): such a world keeps that port at the estimate until
    a restart, as a loaded world kept every port before (accepted). A queued event is saved with the world (read:
    `FluidCheckpointCodec.encodeTopology` writes the events; not tested). It applies when the islands fenced for it are
    aligned at its tick (read, `PhysicalRegistry`): 2 ticks after its submission on the rig (measured), so the cycle that
    installs the table and the plans dated before the edit applies demand on the old pressures. A restart builds the
    unit with no state (read, `startColumn`), so its run starts without a table and moves again.
  - Growth: `move` submits a port waiting to grow in its own edit after `runtime.tick`, a tick before `grow` would (at the
    top of the next tick). The alternative is to leave such a port to `grow`, which takes the move with it.
  - Moved references: none. The prediction (no test counting revisions, events or initializations moves; only
    `ColumnCarbonDioxideTest`, the one fixture with an authored drop, prices its feed 700 Pa lower, pinned by nothing)
    held. Gates since `6216ab04a`: test 342 classes, 2,189 tests; holdGates 13 classes, 90 tests; equipmentGates 2, 5. The two
    failures were the new tests themselves, each passing on its rerun by name: the run test read the queued event after one
    tick; the solve test's first fixture, tia_juana_nitrogen at an authored 5 kPa a tray, failed to converge in V3 (a failed
    convergence in a selected test, on a fixture of this package; the drop goes to V3 as before), so it uses step A's
    547.4 Pa. The run test then got the bottoms as a generator outlet (250 to 254 kPa, its node at its stage, RUNNING).
    The nine real-preset solves of `ColumnSolveTest` the selection leaves to the final lane (line 56's among them) and the
    edited lines 56 and 265 are value-neutral at drop 0 by arithmetic (read, not run).
  - Not proven: no world run, so the call in `FluidWorldAuthority.tick` and a hold at the ports' recompile are not
    exercised headless. The first taken-state solve after a START reads the same feed enthalpy at 269.7 kPa where the
    start read 250 kPa, about 0.75 K on V3's feed temperature (computed in step A; the Fake does not solve).
  - Candidates, not built: the draws at their solved stage (`SplitTable.Product.pressure()`, 1.0 to 1.5 kPa below the
    uniform split); the design's interval as V3's nominal drop; the sump's liquid head; `V3EditorDraft` line 134.
- 2026-11-27: WP7 step 2, the multistage pump (owner: "2-pole speed"; the form an API 610 BB5 barrel; results in the
  worktree's `tmp/wp7-run/`). Step A (`177d3f7a1`, a test only): a casing rated 530.1 m³/h at 2,410.6 m at 2,950 rpm
  lifts a 750.7 kg/m³ liquid 20.0002 MPa on its own law (MOVER_LAW, 0.571 of its rated flow, 2,716.6 m, 2,283 kW of
  shaft), carried over three 5 s slices with the boundaries balanced; the bare in-line pump's 2 MPa does not enter.
  Step B (`fc0ec8a2e`): the casing's top 3,000 m in stages of up to 300 m (`UnitRatings.stages`; both kept for the
  owner's veto), one stage's impeller, a pump of more than one stage built at 2 poles with no base speed and its NPSH3
  at that speed (10.09 m for the 0.25 m bore at its rated flow, 3.04 m at today's 1,200 rpm), one stage on D21; the
  ".barrel" variant (`PumpDesign.barrelPump`), a datasheet stages line above one stage, three en_us lines; the sound
  is the pump's loop by kind. Drawing scenes `318ea1857` (renders in the worktree's `tmp/wp7-renders/`). Moved
  references, all predicted: `LimitTest` 300 to 3,000; `UnitSizingTest`'s fallback (now 3,400 m) and its red head
  (now 3,100 m). Gates since `177d3f7a1`: test 389 classes, 2,507 tests; holdGates 10, 51; equipmentGates 35, 342. The
  owner found the barrel's look too bare; the parent redraws it. Its golden layout rows and pipe-reflection pins are
  owed with the final model: `EquipmentLayoutGoldenTest.shapes()` does not list the barrel, and with it out both
  classes pass on unchanged `layouts.txt` and `pipe-reflections.csv` (the present pumps did not move).
- 2026-11-27: WP7 step 2, the barrel's final look and its pins. The look is the parent's (`d7f12cdc1`, merged by
  fast-forward), drawn from the references in the review batch's `MULTISTAGE_PUMP_PLAN.md` section 5c; the owner: "Looks
  right". The pins are in: the three barrels back in `EquipmentLayoutGoldenTest.shapes()`, three new rows in
  `layouts.txt` (every present row identical), and `pipe-reflections.csv`'s PUMP rows restated as new-shape pins
  (NORMAL 256/180/0/240, body 2,331 to 1,424/388/0/492, body 6,363; LOW 256/60/0/0, body 1,908 to 1,388/108/0/0, body
  4,090). Polygons (computed from the drawings' geometry): 2,192, 2,430 and 2,454 for the smallest, hydrotreater and
  largest barrels, against 1,214, 1,320 and 1,230 for the bare barrel. Gates since `c2da8cc60`: test 358 classes, 2,339
  tests; equipmentGates 35 classes, 342 tests; no failures beyond the predicted pins, both classes passing on their rerun
  by name. Moved references: only those predicted. Not run: holdGates' 5 selected classes (the parent's list named test
  and equipmentGates).
- 2026-11-27: WP7 step 2, the barrel's small lines (drains and their header, the seal pots' and the lube oil's lines) at normal
  detail only, the balance line kept at low (the parent's `717cb2e50`, merged by fast-forward). As predicted, only
  `pipe-reflections.csv` PUMP,LOW moved: pipes 1,388 to 520; its fittings 108, cladding 0, other 0 and body 4,090, PUMP,NORMAL
  and every layout row unchanged. Gates since `a635e6932`: test 358 classes, 2,339 tests; holdGates 9 classes, 48 tests;
  equipmentGates 35 classes, 342 tests; the one failure was the predicted pin, passing on its rerun by name.
- 2026-11-27: the second world run (owner: "do it"; one headless run from empty on `470a8cb6f`; report, log, save and
  read-back in the worktree's `tmp/world-run-2/`). Exit 0, all 7 required tests passed, no hold, no NO_FUEL line. The
  review ran its whole 1,600 ticks (fed 6,005, end 7,605, five reports), against the first run's end at 6,809. Feed at the
  end 714.32 mol/s, 1.006 of the design 710.33 (0.87 in the first run); P-101 at its top speed, 159.42 kg/s held by V-101's
  crude valve, discharge 1,977 kPa (computed); V-101 at 1,421.0 kPa, no gas, interface 0.455 m, brine flowing from about
  6,805. The column: the start's table near online 685 (computed from its age); SOLVE_REFUSED at 6,005 (pumparound cooling
  2.384 MW authored, 1.857 MW available; the first run's 18.46 and 14.14 MW, not traced), then a COMPOSITION solve accepted
  (table 6,079, applied 6,279) and RUNNING on it to the end. The ports in the save at their stage pressures (feed 270.927,
  draws 255.232, 259.882, 265.695, bottoms and steam 272.671 kPa); the move's tick is not logged. Still open: WARM ends on its
  cap because the charge temperature reads NaN (both runs); H-101's burners fire 120.08 MW against a 67.61 MW demand; E-101
  still warming at the end (482.7 K, rising), H-101's duty falling; the pumparound coolers' tube duties far under the booked.
- 2026-11-28: the second world run's save read back for the pumparound coolers (owner: "Run readback"; one print-only run;
  the worktree's `tmp/world-run-2/readback/COOLERS.md`). Each pumparound has one utility side, an exchanger tube (7, 10,
  13), partnered with its shell, which points back; each pair's store is exactly one cycle of its duty (261.9, 420.2,
  264.8 MJ). The logged duty is the HEAT boundary exactly: coolers 0 and 1 book 4.0 and 5.9 MW while their streams rise 10.9
  and 18.6 MW (computed, outlets flat), cooler 2 books 0 with a 1.7 MW rise against 13.2 MW owed. Controls: H-101's coils
  close (radiant exactly, convection within 0.6 %), E-101's shell within 0.1 %, its tube 4.0 MW apart while still warming.
  Not explained: where the coolers' other heat enters, cooler 2's shortfall, and every store at exactly one cycle.
- 2026-11-28: F2 (FIXES-1, owner: "finish the fixes and do the merge"): a pumparound's cooler is owed its heat at the duty's
  rate. `ColumnOperation.heatRead` hands a pumparound cooler at most what the column asks over the slice
  (`owedOverSlice(due, asked, seconds)`, asked = rate + excess over the hold); the condenser's water and the reboiler read
  all that is owed, as before; the relay is unchanged. Before it, a cycle's lump went to the first slices at the wall's bound
  (about 1.17 times the duty for four slices, the fifth the rest, computed from run 2's save). Gates: `ColumnRunTest`
  `aPumparoundCoolerIsOwedItsHeatAtTheDutysRate` (ten cycles on the L5 rig: every read at most the rate's slice, each slice
  books the duty within 1 %, the store at most a cycle and a slice, the condenser's water handed all its transit) and
  `aPumparoundCoolersCutHandsALumpOutAtTheRate` (the cut alone). On that rig a slice is one cycle (5 s), so the cut does not
  bind there; the world's 4 s slices on 20 s cycles are world run 3's. The L5 wall tests stay green.
- 2026-11-28: F1 (FIXES-1): the warm step reads the charge line. `CrudeUnitPlant.chargeTemperature()` reads its node's state
  where the line's end is one, else its line gauge (`FluidView.pipeInfo().reading()`), else NaN: in runs 1 and 2 the end
  was no node of its island, so `charge_K` read NaN on every warm line and `hot()` could never pass (WARM ended on its
  200-tick cap). The charge pump's discharge print takes the same fallback. `hot()`, `HOT_BAND` and `HOT_TICKS` stay.
- 2026-11-28: F3 (FIXES-1): the review's report prints, at every report, the desalter's salt over its last slice (salt in and
  out with the oil, mg NaCl per kg of oil, the share removed, the wash's share) and each of its nozzles' line flow, kg/s, and
  the fired heaters' burners (demand, firing, fuel, alarms) as the warm step prints them (`heaterReadings`, now shared).
  Log lines only: no assert, no translation key.
- 2026-11-28: world run 3 on F2, F1 and F3 (`6fc0b7610`; report, log and save in the worktree's `tmp/world-run-3/`). It
  failed: the start stopped at FED at online 11,697 ("fed not reached"), the review never ran. 39 HELD lines, all on the
  round deadline, where run 2 had none: the charge island (1594) and its neighbours from committed 5,388 (before the fill
  ended), and 1609, 1611, 1612 held from 7,700 to the end. The column's feed swung between shut and up to 1.94 times the
  design (308 kg/s), then 0 from 8,398. F1 reads: `charge_K` finite on every warm line, 581.1 K at the cap (below the band,
  so WARM ended on its cap again). F3's lines print. Reported to the parent at once (FIXES-1 section 5); nothing reverted;
  the analysis (`tmp/world-run-3/REPORT.md`) waits for the parent's word on F2. Also found: the selection runs leave out `left-out.txt`'s methods, so `ProcessUnitTest`'s
  heavy nozzle and room methods never ran on the barrels; run by name, only main's two known failures, which stop before
  the barrels; on a scratch copy with the barrels alone both pass.
- 2026-11-28: world run 4, the one replay of run 3 on the same code (parent's decision; `tmp/world-run-4/REPORT.md`). Outcome
  A: no hold, all 7 required tests passed, the review ran its length (fed 5,998, end 7,598, feed 1.005 of the design). F2's
  test: the three pumparound coolers' tubes book 13,093 / 21,012 / 13,238 kW at every report, their duties, cooler 2's outlet
  429 to 430.5 K; E-101's sides agree within 1.4 %. V-101 removes 0.90 of the salt (146.4 to 14.5 mg/kg). So run 3's first
  hold (committed 5,388 to 5,397, before any fed cycle) was the 3 s wall budget passed by chance near the fill's end, and the
  start is sensitive to that budget (open item). Known to fail on the branch: `ProcessUnitTest`'s
  `everyUnitsDecksAreWalkedAndLaddersClimbed` (GAS_TURBINE) and `everyNozzleLeavesAFreeBlockForItsPipe` (COMBUSTION_ENGINE),
  main's defects, in `left-out.txt`; both stop before the barrels, which pass both checks on a scratch copy at 2 and 4 poles
  (not a committed test).
- 2026-11-28: WP7 step 3, the sizing page's stages and the hydrotreater sheet case. `SizingPage.buildText` names the stages
  where a pump's rated head is more than one stage (new key `sizing.size.pump_duty_stages`, en_us only): the hydrotreater
  charge on the 0.25 m bore reads "530 m³/h at 2411 m, discharge 0.25 m, 2950 rpm, 9 stages"; one stage keeps today's key
  and text (P-101: "1039 m³/h at 194 m, discharge 0.35 m, 900 rpm", the bore and figures of the
  world log's sizing line, not the brief's 0.30 m). Fit (m, the Build view): the line is 336 px at x 32; it stands
  whole in a 400 px glass, crosses a 320 px glass by 44 px, and on the 270 px narrow glass today's one-stage line (270 px)
  crosses too: the table does not wrap a long cell, so a shorter word cannot make it fit there (open item for the parent).
  `UnitSizingTest.theHydrotreaterChargeIsSizedFromItsStreamToABarrel`: the load from a stream and a 20.0 MPa rise by
  `Load.of` (water at 300 K on a 750.7 kg/m³ line, NPSHa 15 m set on the load), head 2,716.7 m, type centrifugal; Auto picks
  the 0.20 m bore, not step 2's 0.25 m (300 m³/h is 56.6 % of 0.25 m's rated flow, under PUMP_RATED's 70 %, its only miss;
  0.20 m at 88.4 %, every row met); share 1.0397, rated 2,613.0 m, 9 stages of 290.3 m, 2 poles, 2,950 rpm, no base speed,
  the barrel; NPSH3 6.511 m at 300 m³/h, so 15 m is green and 5 m red (under the 5.534 m world floor); the sizer's shaft
  2,108 kW (best efficiency at 300 m³/h; step 2's 2,283 kW is the world law's), motor 2,800 kW; 80 m³/h is a plunger pump.
  Selection since f6b1b870a: 253 test classes (the lang file), holdGates 6, equipmentGates 6; all passed but the two new
  tests' first predictions, which were corrected (P-101's bore, Auto's bore, the shaft's quantity); no reference moved.
- 2026-11-28: merge prep, step 1, tooling cleanup (`bffa3c9ac`): the review world's two readback scratch tests to
  `tools/load-hold/` (README section and history; `tools/INDEX.md` row). `main-reach`: 6 unreachable classes, none of this
  batch. The method sweep found one accessor read only by a tool, `CrudeUnitPlant.SizedPlant.sheetFile()`
  (`tools/crude-unit-sample`); no gate needs it, left as it is.
- 2026-11-28: merge prep, step 2, the tutorial (`44966e3b5`): the desalter's guide line names the interface (a new term),
  its needs line its own two inlets, the vessel tour's readings line its interface and Controls. No line changed for the
  pump's stages, the Build text, the pipe tool's marks or the column's port pressures: no guide line states them.
- 2026-11-28: merge prep, step 3, the translation commit (`e24d2c16b`): zh_cn, fr_fr, es_es and ja_jp, 25 new keys and 4
  changed lines each; `tools/localization` check OK at 5,454 keys; `LanguageFilesTest` and `UnitTextTest` passed.
- 2026-11-28: merge prep, step 4, the code guide (`f6908d31a`): 23 chapters at `ab6327a21` (the desalter unit, fire follows
  flow, the ports at stage pressure, the multistage pump, (c1), (z4), (v1), B, F2's `owedOverSlice`, the connection
  markers). The guide had still named the desalter's field a `ScheduledTransfer` through `Separators`, and the fluid step
  chapter lacked (c1), (z4) and (v1). `FORMATS.md` matched the code (state 56, icheme-28, shape fields 19).
- 2026-11-28: merge prep, step 5, the CHANGELOG under `[Unreleased]` (`ef7cf0431`), no version heading.
- 2026-11-28: merge prep, step 6, this README's open items sorted and the INDEX row (ready to merge).
- 2026-11-28: merge prep, step 7, the checks: no tracked ignored file, a clean tree. `affected.mjs select --since ab6327a21`
  (the lang files and `guide.json`): the first run failed `TutorialTextTest`'s two limit methods on step 2's four lines (over
  14 and 25 words; step 2's own run had not included the class). Shortened in en_us and the four translations
  (`8ea63bb9a`); the rerun of all 381 picks passed: test 246 classes, 1,434 tests; holdGates 10, 51; equipmentGates 6, 86.
- 2026-11-28: the final lane on `60d5e946a` (`lane.sh head`, 8 workers; `tmp/merge-lane/head/`) ran and failed. Tests: test
  675 classes, holdGates 11, columnGates 7, equipmentGates 38; 4,550 tests, 0 failed, 0 skipped. chain-100 exact; the 33
  junction lines identical. Failed (measured): the GameTest `DenseFluidGameTests.aClosedCarbonDioxideLoopCrossesItsCriticalPointEveryCircuitWithNoHold`,
  "the components do not close", island 3743, 4 intervals, worst component closure 0.9965 (bound 1e-12), energy 0.063
  (bound 1e-10); the campaign's coking seed 431, a new class X, CLOSURE mass 7.842e-01, ticks 1,374 to 1,376, island 32:
  vessels 29.70 to 89.10 kg with 59.40 kg in, junctions 0.419 to 325.68 kg with nothing booked. Campaign refused 0 on all
  three lines. The merge is blocked; no release commit. Step 0 of the diagnosis (`CLOSURE-0`) follows.

- 2026-11-28: CLOSURE-1, option (a) tried (the parent's decision, standalone): a reached placeholder keeps its buffer and
  loses its mark. Measured: the line gate closes at 1.8e-15 with the nitrogen arriving exactly (0.8027928 mol to the void);
  the ring gate (an empty tank, three fittings on its ambient behind a stopped pump, charged, the pump started) closes at
  2.7e-16 but the pump never primes: the suction fitting keeps 0.011 kg of ambient gas (a junction's mass is pinned),
  INLET_WRONG_PHASE, then CLOSED. Not committed; kept as the worktree's `tmp/closure-1/option-a.patch`. The choice between
  the remaining routes is the owner's.

- 2026-11-28: FILL-0, step 0 of the owner's route "Fill from the flow" (read, probes and a save read; no production
  change): fittings stood in by empty vessels of V = holdupTau*A*100 fill at the line's free flow and pass nothing until
  full, a pump primes once its suction floods, gas, flashing and dead-end rigs solve, closure 6e-14 or better (measured, at
  the game's factor 4). At factor 1 every empty vessel under 0.0255 m3 stops the interval (`stateChange` counts its
  ambient state's mass). A bag's U and a junction's m h differ by P V exactly. The review world's oil line would fill
  47.7 t, at most 1,496 ticks. Design A recommended to the parent. Report and probes in the worktree's `tmp/fill-0/`
  (probe tests uncommitted).

- 2026-11-28: FILL-1 step 0, the empty-vessel phantom (decision D-F5's vessel half, a defect of `main`):
  `PassiveIntervalSolver.stateChange` reads an empty vessel's mass after the step from its inventory (0), not from its
  state (the 1 m3 ambient's 1.1454 kg), which made 1.1454/(900 V) the change of every vessel that stayed empty and
  stalled every one under 0.0255 m3. Gate `EmptyVesselStepTest` (two 0.0098 m3 vessels in series): 9.5063 and 9.5062 kg,
  69/28 steps over 10 slices (before: the substep limit in slice 0, FILL-0's P1). Selection 358 test classes and 7 hold
  gates, 2,143 tests: no printed reference moves against the lane on `60d5e946a` (timing, allocation counters and one
  object hash only). The chain-100 regression is the lane's.

- 2026-11-28: FILL-1 step 1, design A ("Fill from the flow") stopped by the parent at four stops, not disproven. (1) The
  CO2 ring masses: the expectation (21 kg) was wrong; the hand-over rule held. (2) A throttled CO2 ring shut without a
  recompile refused (singular Jacobian, a closed two-phase ring with no vessel); the game's shut recompiles and it
  circulated at 27.0 kg/s, so not reachable; a dead end of handed-over junctions froze at 14.1 bar beside a 9 MPa
  source. (3) Rule A (hand over once a taut bag passes on what it takes) held the CO2 loop in slice 1, 927/92 steps
  over 0.0026 s, where the first rule ran 7.32 circuits. (4) The falling leg: under the bag law the high-point line held
  in slice 8 (the reopen check read the plain graph) and its empty-vessel twin held in slice 17 (a bag at the ambient
  vents every fitting: free drain about 70 kg/s against 38 to 43 fed, the top never left 1 atm); under D-F6 the line
  filled in order and the top reached main's siphon state (3,178 Pa, 42.80 kg/s), then held in started slice 26 as
  fitting 5 turned taut (line search stalled at residual 8.87, untraced). Decisions D-F1 to D-F6 were tried and are
  NOT in the tree (only D-F5's vessel half, step 0 above, is). The diffs (`step1-uncommitted*.diff`, `step1-df6.diff`,
  which applies on `e5a2a3779`), the gate class (`FillFromFlowTest.java.final`), the probes and the reports are in the
  worktree's `tmp/fill-1/`.

- 2026-11-29: DONOR-PAYS stage 1 (Route D, the take's sources pay), stopped at kill gate G4. The term (`StartSeeds.bill`,
  `PassiveStepSolver.TakeLedger`, `ConservativeTransport.closeVessel`) passes G1, G2 at both pumps and G3 (the ring primes
  at 49.4 kg/s on a 10 kg tank paying half), each closing at 1e-15 or better. G4 (a CO2 loop) held twice at slice 11: the
  first a defect fixed once (a 1e-12 trace set the vessel cap to 0); the second after the take, when the tank paid 41.6 kg
  from a liquid-full 707 kg and the next pass kept its liquid-only seed (Newton went to 1.1 MPa). Not certified: the CO2
  loop GameTest, coking seed 431; K2 not built. `DONOR_PAYS_REVIEW.md`.

- 2026-11-29: DONOR-PAYS G4 check (the owner's "baseline first"). The baseline (the take as built, scratch
  `claude/donor-pays-g4-baseline-scratch`) commits every slice and converges at the take, 2.38 transits in 80 slices; G4
  set at 120 slices (the parent's decision). Step 2 (a paying vessel seeded by its closed state, `82b5392d0`) still holds
  at the take in slice 11: Route D's G4 stops for good, no cause assigned. G1 to G3 and LiquidHighPointTest unmoved.

- 2026-11-29: ROUTES-READ-2 (reading only): Route M (back to main's mint) and Route B (the booked take) against K1 to K5;
  B passes K1 (measured), K4 and K5 (candidates), K3 not known under either; the take on island 1587 mints 0.7 to 3.2 t, not
  30.5 to 34.5 t. `REMAINING_ROUTES_REVIEW.md`.

- 2026-11-29: BOOKED-TAKE (the owner's "Yes, it is a mint"). The take as built did not prime the ring (its fittings took
  the placeholders' N2 from the pass point; D16 A's vapour lock); TAKE-FILL reads the donor at the step's start and primes
  it (49.4309 kg/s). Port records against accounts read; the parent chose that no source pays: a take is booked at its
  fitting as one EXCHANGE (`StartSeeds.minted`). G1 to G5 and the seven pinned classes pass. Not certified: the CO2
  GameTest, seed 431, the port line in a world. `BOOKED_TAKE_REVIEW.md`.
- 2026-11-29: TWO-GATES: the dense GameTests pass 4 of 4; seed 431 threw in the tag pass on the take's EXCHANGE at a
  junction (`TagTransport.java:426`). `BOOKED_TAKE_REVIEW.md`.
- 2026-11-30: TAKE-KIND (BOOKED-TAKE step 4): the take's record is its own kind, MINT (ordinal 10, FORMATS state 56),
  removed whole by the tag pass and added at the default contents (`02e67febf`). Run 1 passes (2,327 + 89 tests). Seed 431
  closes mass and tags (3.3e-16, 3.5e-16) and holds island 40 at 2,010, as its baselines (92009e62c, main's 0.37.3 lane) did: the
  seed's own (the parent's (c)). The dense GameTests pass 4 of 4. `BOOKED_TAKE_REVIEW.md`.
- 2026-11-30: MERGE-AND-RELEASE phase 1 (the owner: "Yes, merge main in"): `main` 0.37.3 merged (`bfb1f9b4c`), 19
  conflicts by the plan's table: protocol `icheme-30`; ValveGeometry's outline on `main`'s casting radius (its literals
  match `main`'s body and top); layouts.txt row by row (5 rows `main`'s, 8 this batch's, none on both); CHANGELOG, INDEX,
  11 code guide chapters with both sides. No compile fix. `EquipmentLayoutGoldenTest` (6), `EquipmentNetworkCodecTest`
  (19), `FluidPacketCodecTest` (36) pass: the golden table matches the merged code.
- 2026-11-30: MERGE-AND-RELEASE phase 2, the merge preparation brought up to date: CHANGELOG `[Unreleased]` (the take is a
  mint, MINT, `icheme-30`, the merge line); code guide: the take in fluid-step, fluid-interval and solutes-reactions, the
  row counts of the files changed since `95484a59b` in 24 chapters, their snapshots `bfb1f9b4c`; tutorial: no change
  since the preparation (both sides' guide inputs merged: GuideFileTest 11 and GuideCoverageTest 12 tests pass); translations: no
  gap (check.js OK on all four; the stale flags and ja's status words are `main`'s too), no translation commit; tooling:
  `main-reach` 6 unreachable, the preparation's, none this batch's; `AGENTS.md` and `rules/physics.md` gain the take's rule.
- 2026-11-30: MERGE-AND-RELEASE phase 3, the final lane on `408f9152b` (`lane.sh head`, defaults; `tmp/merge-lane/head/`):
  stopped. Tests green: test 675 of 677, holdGates 11, equipmentGates 38, columnGates none; 4,554 tests, 0 failed.
  chain-100 exact; the 33 junction lines identical; `MIXED_GAS_COST` 310 as `main`'s; GameTests 141 of 141. Campaign,
  refused 0 on every line; against `main`'s 0.37.3 lane: bundled the same holds; coking the same but 431 F -> E5 (its
  island 40, as predicted); cold: new holds 6 (E5) and 431 (F, wall deadline), fixed 65 (E5). Cold 6 is a held seed
  `main`'s lane does not hold: a stop, nothing fixed or rerun, no release commit.
- 2026-11-30: the parent's decision on the lane's stop (cold 6 a new open hold; cold 431 replayed once alone): cold seed
  431 alone on the cold line (`tmp/merge-lane/replay-cold-431/`, 1 seed, 8 threads) holds as in the lane: island 42,
  committed 2,685, HELD at tick 2,785, "wall deadline", 0 refused, 10 crystal vessels (61.60 kg, the lane's figure). In
  `main`'s 0.37.3 lane the seed is clean (end 14,158). A stop: no fix, no release commit.


## MERGE-AND-RELEASE: the final report (2026-11-30)

**`main` 0.37.3 merged in, the merge preparation brought up to date, the final lane run once, release 0.38.0 committed
(`94bd9cf35`). Not merged into `main`, not pushed; `main` is `abf489f7b`; `git status` clean.**
- **Merge** `bfb1f9b4c` (from `967c0ed2e` plus the plan, `31e280ceb`), 19 conflicts by the plan's table:
  - protocol `icheme-30`: the constant, both codec tests, the FORMATS rows and paragraph; state 56, shape fields 19 stand;
  - ValveGeometry: this batch's three methods on `main`'s `casting` radius; `pressureOutline`'s literals match `main`'s
    body and top;
  - `layouts.txt` row by row: 5 rows `main`'s, 8 this batch's, none on both;
  - CHANGELOG, INDEX and 11 code guide chapters hold both sides.
- **Checks:** `PipeObservation` takes `main`'s `ValveWear` with no ambiguous constructor. Nothing `main` removed came back
  (Clean payload, CLEAN action, old door). `Releases.source` keeps MINT unreleased. The lang files parse, 5,430 keys, no
  duplicate. One compile, no fix.
- **Golden:** `EquipmentLayoutGoldenTest` 6, `EquipmentNetworkCodecTest` 19, `FluidPacketCodecTest` 36 pass: the table
  matches the merged code, nothing re-recorded.
- **Preparation** `408f9152b`:
  - CHANGELOG `[Unreleased]`: the take a mint (MINT), `icheme-30`, the merge line.
  - Code guide: the take in fluid-step, fluid-interval and solutes-reactions; line counts of 24 chapters; snapshots
    `bfb1f9b4c`.
  - Tutorial: no change since the preparation; GuideFileTest 11 and GuideCoverageTest 12 pass.
  - Translations: check.js OK on four, no gap, no translation commit. Tooling: `main-reach` shows the preparation's 6.
  - `AGENTS.md` and `rules/physics.md`: the take's rule.
- **Lane** on `408f9152b` (defaults; regression, GameTests and campaign due by changed paths):
  - test 675 of 677 classes, holdGates 11, equipmentGates 38, columnGates none; 4,554 tests, 0 failed;
  - chain-100 exact; 33 junction lines identical; `MIXED_GAS_COST` 310 as `main`'s; GameTests 141 of 141;
  - printed lines: 32 classes differ from `main`'s lane. Not judged: this batch's first lane folder is gone;
  - campaign, refused 0 everywhere, coking closure 3.415e-15 as `main`'s. Against `main`'s 0.37.3 lane:
    - bundled: the same holds;
    - coking: the same, with 431 F -> E5 (island 40, pre-existing);
    - cold: new holds 6 (E5) and 431 (F; alone, the same hold), and 65 no longer holds.
- **Release** `94bd9cf35`: `## [0.38.0] - 2026-11-30`, `mod_version=0.38.0`, the batch's status. No code, no test.
- **Stale:** every pass measured on `967c0ed2e` went stale at the merge. Run on the merged tree: the compile, the three
  codec and golden classes, the two guide tests, the lane, the one cold 431 replay.
- **Open:** cold 6 and cold 431 holds (Open items, with their history; not traced); the printed lines' 32 classes;
  coking 431's island 40 (pre-existing).

## Open items

- **Cold seed 6** holds on this tree and not in `main`'s 0.37.3 lane: E5, island 39, committed 2,021, held at tick 2,023,
  "Newton line search stalled at residual 1.00001e-9" (`tmp/merge-lane/head/`). It held at island 39, committed 2,021 to
  2,024, in 9 of 22 stored older lanes (as "wall deadline"; at end 2,023 in
  `fouling-corrosion-wp6-materials-tab-439886/tmp/junction-lag/hold-followup/lane/head` and
  `.../junction-lag/perf-prepost/recovery-lane/head`), and is clean on `main` since 2026-11-24. Not traced. Candidate (C):
  the first interval after the LNG generator's placement, beside empty tanks, with two placeholders on the ambient.
- **Cold seed 431** holds on this tree and not in `main`'s 0.37.3 lane: class F, island 42, committed 2,685, held at tick
  2,785 on the wall deadline, in the lane and alone (`tmp/merge-lane/replay-cold-431/`). It held at island 42 in 17 of 23
  stored older lanes, 2026-11-16 to 2026-11-24, at end 2,785 in `fouling-corrosion-wp6-materials-tab-439886/tmp/merge-lane/head`,
  `.../separator-tests/head` and `.../unloaded-chunks/final-lane/head`; the 0.36.0 and solute batch final lanes merged
  with it held. Clean in `main`'s last two lanes. No placeholder at the hold. Not traced. Candidate (C): a step over the
  3 s wall budget.
- Cold seed 65 no longer holds (E5 in `main`'s 0.37.3 lane). Coking seed 431's hold at island 40 (committed 2,010) is
  pre-existing (`main`'s 0.37.3 lane holds it), not traced.

### Closed by this batch

- The placeholder take's closure that failed the first lane (the CO2 loop GameTest and coking seed 431): a take is a
  mint, booked as one MINT record at the fitting (`31f6d90e2`, `02e67febf`; BOOKED_TAKE_REVIEW.md).
- The code guide lines of WP4, WP5, WP8, (c1) and (z4) (merge prep, step 4); `LanguageFilesTest` and `UnitTextTest` with
  the translation commit (step 3).
- The charge pump against the built line (WP6 C, step 4): settled by WP7 step 1. P-101 at 1,950 kPa (head 212.3 m, rated
  194.0 m, shaft 396.5 kW, motor 500 kW) gives 1.207 of the run's flow into V-101 at its set (computed). Choices (i) to
  (iv) withdrawn.
- WP6's warm step that never passed its band check: F1 reads the charge line, so `charge_K` is finite on every warm line
  (run 3, measured).
- The pumparound coolers' uneven duty: F2; world run 4 books 13,093 / 21,012 / 13,238 kW at every report (measured).
- WP3: closed by the owner (B and (v1) kept, (z1) not brought).
- The number reservations (`81b603468`, merged here at `2ca841f59`) reach `main` with this batch's merge.

### Carried to a later batch

- The start's sensitivity to the 3 s wall budget per island round (`wallBudgetMilliseconds`): a round near the fill's end
  that passes it holds the charge islands and the start fails at FED (run 3); runs 2, 3 and 4 waited 2 s, 3 s and 2 s at
  the fill's end (candidate: no job time is logged). Why later: a budget question of the scheduler, not of this batch's laws.
- The warm step ends on its 200-tick cap (`HOT_TICKS`) 1.25 K under the band (measured). Why later: counting the cap from
  the first flow (at least 300 ticks) is a choice for the owner.
- The Build list's Size cell does not wrap: a barrel's line crosses a 320 px glass by 44 px; today's one-stage line
  already crosses the 270 px glass by 28 px, on `main` too (the requirement lines wrap, so the text is readable there).
  Why later: a table layout change of its own.
- The burners' demand line reads the radiant coil alone (candidate, not traced). Why later: a reading, not a law.
- The let-down after the oil port: the port valve takes about 1,030 kPa at the desalter (W2, measured), so PA 3's cooler,
  E-101 and H-101 run two-phase from their inlets (1.6 % vapour by mole at PA 3's inlet, 78 % at H-101's outlets). Why
  later: where the line's pressure is let down is a design point of its own.
- The junction buffers' sizing: a buffer is sized once on its seed's density and velocity limit, so its lag follows the
  phase its line first saw (580 kg or 4,628 kg on the heater lines; review section 13.1). Why later: an item of its own.
- The relight's extra firing: a stream's first slice after the burners relit asks the duty's fuel (6.2 MW fired for one
  slice against 2.2 MW the next, rig). Not measured: a stop shorter than a slice; the duty bound per step. A fuel line
  removed after its first booking leaves the burners delivering on their last verdict (read). Why later: the fired
  heater's slice law.
- The fuel lend: a supply that runs dry lends the coil one slice of heat no fuel repays (about 59.5 MJ, measured). Why
  later: the lending design's question (P1 of batch 2026-11-23-drum-island-hold).
- A safety valve on a unit desalter is inert: the unit vessel is no island node, so no relief connection is compiled.
  The two `FluidNetwork.prepareEdit` refusals stay ungated (no test reaches `prepareEdit`). Why later: the design-pressure
  package gives the unit a relief law.
- WP3's untraced part: the one refusal of the burners-out opening (an iteration limit); the stall at 120.8 on junction
  30's continuity row; the shut case's slices with no step attempt. The restated bounds (`80eeb8f10`) have not run;
  `carryModes` does not go through `carriedPoint` and no rig with a mover and placeholders tests it. Why later: no hold
  of world runs 2 and 4 rests on it.
- V3 at an authored drop of 5 kPa a tray: `ColumnSolveTest`'s tia_juana_nitrogen fixture did not converge (iteration
  budget; the side draw on tray 19 asked 515.4 kmol/h). The drop reaches V3 as before WP8. Why later: a V3 question; a
  player can type such a drop.
- The WP8 candidates, not built: the draws at their solved stage (1.0 to 1.5 kPa below the uniform split); the design's
  interval as V3's nominal drop; the sump's liquid head. Why later: refinements on the port rule.
- Run 3's unexplained part beyond the wall budget: 1609, 1611 and 1612 held from 7,700 and the feed swung to 1.94 times
  the design before 0 (measured, `tmp/world-run-3/REPORT.md`). From run 2's readback, every cooler store at exactly one
  cycle (read). Why later: run 4 on the same code ran clean.
- After unit step 7 nothing in `src/main` puts a `ScheduledTransfer` into a graph, so `IslandCoordinator`'s
  `candidate.resolved()` and `Result.resolved()` have no producer (read); left as on `main`. Why later: a removal of its own.
- `CrudeUnitPlant.SizedPlant.sheetFile()` is read only by `tools/crude-unit-sample` (read). Why later: a tool's accessor.
- A start with a table standing (`rebuildProbes`) takes the new feed branch: its `held` is the feed island's (read, not
  measured). Why later: no test reaches it.
- Sensors already fitted on a desalter's probes lose their mount; `InstrumentService.recoverInvalidSensors` gives the item
  back within 100 ticks (read). Why later: no released world holds one.

### For the owner

- An in-game check, not started: the desalter's marks, its necks over its own valve with a pipe above design size, its
  three heads and cables, and the barrel pump's look; `tools/equipment-drawings` was not rendered here (Python is a stub).
- `ProcessUnitTest`'s `everyUnitsDecksAreWalkedAndLaddersClimbed` (GAS_TURBINE) and `everyNozzleLeavesAFreeBlockForItsPipe`
  (COMBUSTION_ENGINE) fail on `main` too (measured on `95484a59b`), in `left-out.txt`: `main`'s defects.
- O7, the marching solve (review section 6.3): open; ruled out for this branch (step 1 measured that the solver does the line).

### For the final lane (the next step of this batch)

- `fluidSolverRegression`, the fluid GameTests and the campaign are due (`ColumnOperation`, `FluidWorldAuthority`,
  `PassiveStepSolver`, `BuiltInInputs` changed). `left-out.txt` names `CrudeUnitSampleTest.sevenAndAHalfMetresFloodsPastTheShould`,
  which WP6 renamed (`sevenMetres...`), so the renamed test runs in the lane.
- The review's GameTest has `timeoutTicks = 20000` (the parent's decision for W2): a run that never ends fails the test.
  `run/review-world/` must be cleared before any further run.
