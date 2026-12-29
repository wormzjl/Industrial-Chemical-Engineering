# V3 column calculator: input, route, seeds, audit and publication

Up: [code guide](README.md) · the equations, Newton, linear algebra and thermo:
[column-v3-solver.md](column-v3-solver.md)

## Read this when

- A column result is wrong, missing, slow or rejected, and you need to know which stage (admission, seed, continuation,
  attempt, audit, hydraulics, publication) decided it.
- You add or change a column feature: a specification, side draws, steam, pumparound heat, tray pressure drop, a
  preset or a template.
- You touch the worker service that runs a running column's solve, or the column's wire form (`ColumnWire`).
- You need to know what a published label, digest or audit check means before trusting a number in the GUI.

The column has one entry for the game, `ColumnSolve` (`calculate`; `descend` for a running column with pumparounds), and two callers: the process simulator's column unit,
on the client's run thread ([simulator-units.md](simulator-units.md)), and a running column, on the server's bounded
worker ([column-operation.md](column-operation.md)). Save design and Import: [process-simulator.md](process-simulator.md),
[equipment-structure.md](equipment-structure.md).

## What it does

The calculator simulates a crude-oil atmospheric or vacuum distillation column at steady state: a hot feed enters a
stack of equilibrium trays; vapour rises, liquid falls; a partial or total condenser at the top (node 0) runs at a
specified temperature and reflux ratio, and a reboiler or sump at the bottom (node N+1) takes a specified duty. Liquid
products can be drawn from trays, stripping steam injected low, pumparound coolers remove heat from tray zones, and water
that condenses on cold upper trays forms an immiscible free-water phase. The steady state closes every tray's component
balances, vapour-liquid equilibrium (PR78) and energy balance at once (MESH). A caller builds an immutable SI
`V3ColumnInput` and runs `V3ColumnCalculator.calculate` or `calculateWithStrategy`. The calculator screens the request,
builds a seed (the bundled learned Transformer by default, a classical sequential initializer as backup), walks
continuations from an easy surrogate to the authored request, corrects each rung with a damped banded Newton solver,
re-audits the candidate from scratch, re-solves once on a flow-dependent tray pressure profile, and returns an accepted
result or a typed failure. It never sees a Minecraft object.

## Class map

Paths under `src/main/java/com/wormzjl/icheme/`; `science/column/v3/` unless named. "pp" = package-private. Lines at the
snapshot. The solver core's classes are mapped in [column-v3-solver.md](column-v3-solver.md).

| Class | Role | Lines |
|---|---|---|
| **Game glue** | | |
| [`network/ColumnWire`](../../../src/main/java/com/wormzjl/icheme/network/ColumnWire.java) | A column's input, component choices, saved design and display result on the wire, for Save design, a constructor's template and a run's stored results; every decoder bounds what it reads (`readInput`, `readChoices`) | 387 |
| [`network/V3InspectionCodec`](../../../src/main/java/com/wormzjl/icheme/network/V3InspectionCodec.java) | Bounded byte form of the per-node inspection and audit (`encode`, `decode`) | 88 |
| [`runtime/ProcessSolveCoordinator`](../../../src/main/java/com/wormzjl/icheme/runtime/ProcessSolveCoordinator.java) | The one server-thread router of worker completions (`drainCompletedCalculations`, `stopCalculations`) | 91 |
| [`runtime/ProcessSolveServices`](../../../src/main/java/com/wormzjl/icheme/runtime/ProcessSolveServices.java) | Lifecycle adapter of the bounded service; of its job families ([runtime-engine.md](runtime-engine.md)) a running column unit's solve (`submitColumnUnit`) alone reaches V3 | 661 |
| [`runtime/ProcessSolveJobs`](../../../src/main/java/com/wormzjl/icheme/runtime/ProcessSolveJobs.java) | The worker side: the command each family runs and its result (`ColumnUnitCommand` among them); no Minecraft type | 203 |
| [`runtime/BoundedCpuSolveService`](../../../src/main/java/com/wormzjl/icheme/runtime/BoundedCpuSolveService.java) | Generic bounded worker pool: one job per owner, a ready queue, deadlines, cooperative cancellation (`trySubmit`, `Admission`, `TerminalStatus`, `CancellationToken`) | 870 |
| **Contract** | | |
| [`V3ColumnInput`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnInput.java) | Immutable SI request (`SCHEMA_VERSION`); limits `MIN_STAGE_COUNT`, `MAX_STAGE_COUNT`, `MAX_SIDE_DRAWS`; `usesTrayHydraulics`, `absorber`; the parts no plant form carries (`beyondThePlantForm`) | 539 |
| [`V3Chemistry`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3Chemistry.java) | That the trays hold water, null for oil trays: the strong anion and cation and what they are counted per (`WATER` without either); the axis water trays can run on (`requireAxis`) and which compounds are amines | 95 |
| [`V3ColumnSpecification`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnSpecification.java) | The three controls (nested `ControlledQuantity`): condenser outlet T, the reflux (`OrganicRefluxRatio`, or `TotalReflux`), reboiler duty; or `Absorber` alone, a column without condenser and reboiler | 90 |
| `V3Reflux` (pp) | The reflux split, stated once: returned and distillate fractions, `total`, `returnsLiquid` | 43 |
| [`V3SideDrawSpec`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SideDrawSpec.java), [`V3SteamFeedSpec`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SteamFeedSpec.java), [`V3PumparoundSpec`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3PumparoundSpec.java) | Feature rows and their pp arithmetic (draw withdrawal, steam node feeds and `upwardVaporProfile`, pumparound stage heat, `Split`) read by the residual, the audit and the streams | 37, 36, 97 |
| [`V3ColumnPresets`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnPresets.java) | The column's reading of a server column preset (`MaterialPresets.Column`): `input(preset, catalog)`, `validate`, `matches` | 73 |
| [`V3ColumnTemplate`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnTemplate.java) | A column with no feed and no package: trays, set points and connections as a `columnpreset` file holds them; `designFeed` (a template scales to the current feed) | 123 |
| [`V3Admission`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3Admission.java) (pp) | The request-only gates (`requestOnlyAdmission`: total draw below feed, `liquidSupplyScreen`, `staticCoolingAdmission`, `sumpBoilingAdmission`, `absorberFeeds`) and their verdict `RequestAdmission` | 194 |
| `V3LiquidSupplyScreen`, `V3HeatFeasibility` (pp) | The request-only liquid-supply check of each draw; necessary bounds on authored cooling and on the duty that boils a solvent (`sumpBoiling`) | 180, 187 |
| **Route** | | |
| [`V3ColumnCalculator`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnCalculator.java) | Stateless façade: the entry points (`calculate`, `calculateWithStrategy`, `calculateWithoutPressureRise`, `calculatePressureRise` with its `mayRiseInPressure`, `calculateWithAcceptedProfile`) and the catalog pin, the branch order (`calculateInCatalog`, `preferredCondenserBranch`), `calculateBranch` (the direct and base solves of a dry-top column or a pot, the continuation, the material-closed fallback, the coarse finite-difference recovery, the published failure), the warm start (`warmStartPass`, `warmCompatible`, `retargetWarmSeed`), the gates (`publishesSuccess`, `publishesRequestedGeometry`), `withPriorSupportNotes`, `diagnostics`, `closureTolerance`, and aliases the tests and tools read | 928 |
| `V3LearnedRoute` (pp) | The learned route: `calculateInCatalog` (validation, the screens, the candidates under `budgetPolls`, the classical backup), `correctNeuralSeed`, `neuralRungBudget`, `neuralExtension`, `initializationEvent`, `neuralFailure` | 232 |
| `V3ContinuationLadder` (pp) | The stage grid (`solveStageContinuation`, `continuationStageCounts`, `recoverContinuationStage`), the pressure legs (`requiresPressureContinuation`, `solvePressureContinuation`), the rise in pressure (`risesInPressure`, `pressureRiseAnchor`, `solvePressureRise`), the seed hand-off (`continuationSeed`, `projectedSeedOrPrevious`), `recoverWithBubblePointProjection`, `hasCondenserPhaseMismatch`, `initializeForSolve`, the auxiliary inputs (`withStageGeometry`, `withoutSideDraws`, `withoutPumparounds`, `withoutSteamWithSurrogateDuty`, `withTopPressure`) | 597 |
| `V3AqueousRoute` (pp) | The cold start of a request with chemistry: the whole request from its own seed, then a column of fewer trays refined to it (`continuationStageCounts`, `continuationSeed`); `fromAnotherDuty`: the last start of a request nothing else solved, the same column on twice and then on 0.3 of its reboiler's duty, in two warm steps to its own (path `cold/aqueous/duty-continuation`, an event with that duty; a deadline inside it leaves the request's own failure, whose summary then begins with it, as an absorber's last start does); `refluxed`: from the column without reflux it found; `fallback`: a chain of rungs that ends on an exception is a failed one, and the request's own failure is published | 165 |
| `V3AbsorberRoute` (pp) | The cold start of an absorber: the whole request from its own seed, then a column of fewer trays, then equilibrium trays brought to the set efficiencies in four steps (`byEfficiency`) | 97 |
| [`V3TrayEfficiencies`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3TrayEfficiencies.java) | Murphree vapour efficiencies of named components on every tray: an input of a solve | 69 |
| `V3AbsorberEfficiencies` (pp) | `TrayRateLaw` on every tray of an accepted profile (`of`), and the first solve of an absorber on them (`solve`: from the seed, then from each solution until the treated gas stands, at most five passes, on one catalog; every refusal typed, and an accepted solution outlives a refusal of the law). With `V3Foaming` the same solves carry its condensing oil and carry-over, and end only when no tray's system factor moves by 0.01 and the carried solvent by 5 % of itself or 1e-4 of the gas. A pass that fails after an accepted one leaves that one standing, with a notice. `Profile` is the accepted state at its marched pressures, which every reading takes. A request that brings its own efficiencies is the calculator's. No caller outside the tests yet | 359 |
| `V3RatedTrays` | The same trays for a boiled column (`solve`, around every solve of `ColumnSolve`, the ladder of pumparound duties too): passes of the caller's solve on the efficiencies the profile before implies, until they stand within 0.005; without a diameter, and on oil, one pass on equilibrium trays | 60 |
| `V3AbsorberRun` | The entry for a running absorber, one call per solve: without a profile the first solve's passes, with the last answer's `Lagged` (profile, efficiencies, foaming) one warm solve; `settled` false asks the caller for one more: an efficiency it took is 0.005 or more from the one its profile implies, or its foaming moved. A solve that fails on the lagged values gives way to a first solve, a request refused as such does not. Without chemistry nothing is lagged | 74 |
| [`V3Foaming`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3Foaming.java), `V3FoamingProfile` (pp) | What foams a column's solvent: the caller's oil, salts, degraded amine, solids, clean system factor and mist pad, and the oil each tray condenses and the solvent carried over, which `V3FoamingProfile.of` reads from an accepted absorber (`weights`: what counts as oil; a tray whose flash fails counts none, with a notice) | 66, 97 |
| `V3FeatureRamp` (pp) | `recoverWithDrawRamp` (steam, then stage heat, then draws, or one coupled homotopy): `rampSteps`, `steamRampFractions`, `fastRampSteps`, `rampRungBudget`, `INTERMEDIATE_RUNG_BUDGET`, the heat bounds (`requireCoolingBelowBaseCondenserDuty`, `condensationCappedTray`); nested `RampStep`, `EnergyShiftLog`, `HeatSubdivisions` | 713 |
| `V3AttemptLoop` (pp) | One rung's solve: `solveSingleProblem` (feed flash, `prepareAttempt` with the floor lift, the Newton attempt on the rung's Jacobian route, `audit`, the floor-support and wet-set refreshes with the free-water continuation), `feedFlash`, `correctCondenserPhase`, `runRung` | 526 |
| `V3HydraulicPublish` (pp) | The publication seam `publishAccepted` (digest, duty ledger, profile) and the tray pressure profile: `trayHydraulics`, `hydraulicCorrection` (`HYDRAULIC_CORRECTION_BUDGET_POLLS`), `summarised`, `advisory` | 241 |
| [`V3RampKind`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3RampKind.java), [`V3AttemptCode`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3AttemptCode.java), [`V3AuditFamily`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3AuditFamily.java) | Enums that carry their texts: a ramp rung's kind (`steam-ramp`, `wet-ramp`, `heat-ramp`, `draw-ramp`, `coupled-ramp`); why a Newton attempt stopped; an acceptance check's family | 31, 47, 44 |
| `V3SolvePass`, `V3SolvePolicy`, `RungOptions`, `ContinuationJacobianPolicy`, `PreparedAttempt`, `PhaseCorrection`, `CondenserAttempts`, `HydraulicPublication`, `NeuralProgress` (pp) | Shared types: one solve's pass and evidence; the chain's cutoff, closure and property model (`OFF`, `OFF_FAST`, `properties(input)`); how a rung's Newton solve runs (`RungOptions.of`); the Jacobian route (`NONE`, `STAGE_LOCAL_BLOCKS`, `PRESSURE_LOCAL_PREDICTOR`); an attempt's frozen problem, support, wet set and seed; a rung's pass after its condenser correction; the request's attempt history; what the hydraulic step publishes; the learned pass's in-flight evidence | 38, 81, 20, 16, 19, 12, 40, 11, 95 |
| `HydraulicBudgetExceeded`, `NeuralBudgetExceeded`, `InitializationFailure`, `PathDependentHeatBound` (pp) | The two poll budgets' exceptions; a classical seed that failed (`INITIALIZATION_FAILURE`); a heat bound read off the continuation state (`NONCONVERGENCE`, `PATH_DEPENDENT_BOUND_SUFFIX`) | 9, 10, 14, 41 |
| `V3TruncationFallback` (pp) | Retries a failed chain with the optional cutoff off | 55 |
| [`V3SolveStrategy`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SolveStrategy.java), [`V3SolveControl`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SolveControl.java) | Warm-start policies (`AGGRESSIVE`, `DRIFT_SPEC`); the cooperative checkpoint (cancellation, deadline) | 14, 15 |
| [`V3InitializationOptions`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3InitializationOptions.java) | Learned or classical `Mode` (`LNN_FIRST`, `LNN_ONLY`, `CURRENT_ONLY`), `WetStart`, the iteration cap, `budgetPolls` (`DEFAULT_BUDGET_POLLS`), `Correction.PROGRESS` | 93 |
| **Seeds** | | |
| `V3ColumnInitializer` (pp) | Classical seed: `Mode` `SEQUENTIAL_MATERIAL_VLE` or `MATERIAL_CLOSED`; `projectMaterialBalancesAtFixedTemperature` | 1205 |
| `V3AqueousInitializer` (pp) | The seed of a request with chemistry: the sump and the feed tray at bubble points of the model, a flashing feed's vapour and the light gases sent overhead, steam from the reboiler's duty, the gas stripped tray by tray, the condenser flashed; in sour water the ammonia that goes round with the reflux (`sourReflux`); `bubblePoint` | 311 |
| `V3AbsorberInitializer` (pp) | An absorber's seed after Kremser: the absorption factor of each gas between the lean and the rich solvent, whose K are against the gas that enters (the vapour a lean solvent gives by itself is none at the column's pressure), the gas profile by it, the solvent's vapour, the liquids by balance, the rich solvent's temperature by the feeds' enthalpy | 163 |
| `V3IdleCondenser` (pp) | A condenser set above the overhead's dew point: the request without reflux on `VAPOR_ONLY`, `idles`, the publication with the condenser no hotter than the top tray and its notice (`close`; no duty from the tray's temperature up, sensible cooling below it), the start of the refluxed column just below the switch (`refluxed`), how far a drum stands from its flash (`departure`) | 161 |
| [`V3DrumAsSolved`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3DrumAsSolved.java) | The scope of one calculation, or of a caller's ladder of them (`within`): the second run of a refused one, in which a column runs without reflux or a pass stands on its drum | 127 |
| `V3EnergyShiftPredictor` (pp) | Temperature-only energy correction at fixed flows for a rung whose stage heat or steam changed | 330 |
| [`V3NeuralInitializer`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3NeuralInitializer.java), [`V3NeuralRegistry`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3NeuralRegistry.java) | The learned-seed interface; the bundled registry (`bundled()`, `registry.json`), the SHA-pinned payload reader (`TransformerArtifact`, sidecar schema 5), `bind`, `Lumping` (`of`, `delump`) | 40, 249 |
| `V3AnchorTransformerInitializer` (pp, nested `NativeAnchor`) | The shipped Transformer and its material-closed input anchor; `supported` (formulation revision, topology, pressure window, global bounds, `Family.holds`); `propertyRevision` | 417 |
| [`V3NeuralSeed`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3NeuralSeed.java), [`V3GeneralNeuralFeatures`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3GeneralNeuralFeatures.java), [`V3FactorizedNeuralFeatures`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3FactorizedNeuralFeatures.java) | The seed on the public axis (`stateFor`); the input encoding (`global`, `nodes`); the output side (`decode`, `targets`) | 107, 117, 156 |
| **Acceptance and output** | | |
| `V3AcceptanceAuditor` (pp), [`V3AcceptanceAudit`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3AcceptanceAudit.java) | A fresh physical audit of a candidate from its state, never a cached residual; checks and advisories (`Check`, `hasFamily`; `with`: in a full audit a plain line gives way to a warning, and a plain line does not enter) | 1171, 95 |
| [`V3ConvergenceEvidence`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ConvergenceEvidence.java) | The final Newton step's certificate | 95 |
| [`V3TrayHydraulics`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3TrayHydraulics.java), [`V3TrayHydraulicsSummary`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3TrayHydraulicsSummary.java) | Sieve-tray pressure drop, flooding and the entrainment limit on the accepted state; its bounded summary | 430, 70 |
| [`V3ColumnResult`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnResult.java), [`V3ColumnOutcome`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnOutcome.java), [`V3SolverDiagnostics`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SolverDiagnostics.java), [`V3SolverFailureCode`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3SolverFailureCode.java) | Accepted result (`accepted`); success or typed failure (`Failure.withdrawal`: the largest share of its tray's liquid a side draw asks where the solve ended; `drawBound`: lower side draws may solve it, by the paths `DRAW_BALANCE_PATH` and `LIQUID_SUPPLY_PATH` or a `withdrawal` above 0; `coolingBound`); bounded evidence; the eight failure codes | 160, 87, 57, 13 |
| [`V3ColumnStreamProperties`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnStreamProperties.java), [`V3ColumnDutyLedger`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnDutyLedger.java), [`V3ColumnInspection`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnInspection.java) | Products (at most `MAX_STREAMS`, 4 plus one per side draw: overhead vapour or water vapour, liquid distillate, bottoms, free water), the energy summary (`fromAccepted`), the per-node profile | 268, 123, 83 |
| [`V3ColumnDisplayResult`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnDisplayResult.java), [`V3InputDigest`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3InputDigest.java) | The persistable, sendable presentation certificate; SHA-256 of the resolved input and revisions | 79, 195 |
| [`V3ColumnLabels`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnLabels.java) | `FORMULATION_REVISION`, `ASSUMPTIONS_REVISION`, `WET_ASSUMPTIONS_REVISION`, `HEAT_ASSUMPTIONS_REVISION`, `DERIVED_PAIRS_SUFFIX`; `formulationRevision`, `assumptionsRevision`, `closureSuffix`, `seedFormulationRevision`, `initializationFormulationRevision` | 127 |
| `V3SolveReport`, `SolveTelemetry` (pp) | What a solve publishes about itself: bounded events (`boundedEvent`, `mergedEvents`, `stageTraceEvent`, `flashTraceEvent`), failure details (`sideDrawDiagnostic`, `waterDiagnostic`), `boundedSolvePath`, `terminalFailure`, `failedAudit`, `failureCode`, `withdrawal`; one attempt's direction counters | 191, 98 |

Test tree: `V3TestInputs`, `V3JacobianOracle`, `V3ManufacturedFlash`, `V3WaterPhaseQualification`. The solver has no
textbook accuracy benchmark: the Holland 1981 Example 3-2 benchmark and its independent MESH oracle are gone with the
book's transcribed tables.

## Main flow

1. **Caller.** Both callers use `ColumnSolve.calculate(input, seed, catalog, screen, cold, checkpoint)` inside
   `MaterialRuntime.with` on the input's package: `ColumnSolve.warm` keeps the seed only on the input's basis and with
   no wet tray; with it, `calculateWithStrategy` (`AGGRESSIVE`). What a solve with no seed, or one whose warm pass does
   not answer, starts from is the caller's `ColumnSolve.ColdStart`. The simulator (`ColumnBlockSolve`, and the sizing's
   trials in `ColumnSizing`) on the client's run thread passes `LEARNED`, from the seed its column ended on in the
   steady run it starts from (`Report.Warm`): `calculate` with the bundled model (`V3NeuralRegistry.bundled().bind`)
   on `LNN_FIRST`, `AUTO`, 16 iterations, `DEFAULT_BUDGET_POLLS`, at the strict closure. A Stop is the checkpoint's
   cancellation and drops the seeds (`FlowsheetRun.cold`). A running column: `ProcessSolveServices.submitColumnUnit`
   admits a `ColumnUnitCommand` under the solve deadline; `ColumnSolve.run` passes `CLASSICAL` from the table's seed:
   `calculateWithStrategy` alone, which with no seed is V3's fast classical first solve (`OFF_FAST`). With pumparounds it
   goes through `ColumnSolve.descend` ([column-operation.md](column-operation.md)): each try
   `calculateWithoutPressureRise`, then at most one `calculatePressureRise`.
2. **Warm start** (`calculateWithStrategy`): `warmCompatible` judges the seed (same package, basis, stage count, feed
   tray, draw, steam and pumparound trays; top pressure, feed temperature, condenser temperature, each feed flow and the
   reboiler duty within a relative drift of 0.50 under `AGGRESSIVE`); `warmStartPass` corrects it; else the cold route.
3. **Learned route** (`V3LearnedRoute.calculateInCatalog`): `validateInput`, the liquid-supply screen and static
   cooling; the model's candidates, each corrected by `correctNeuralSeed`, under one budget of control polls
   (`budgetPolls`; the event records `neuralPolls`). A candidate whose audit carries a water-dew-point advisory is kept
   while the loop looks for a clean one. With nothing accepted, `LNN_ONLY` returns the failure and `LNN_FIRST` makes one
   classical restart from the original input.
4. **Classical route** (`calculateInCatalog`): `V3Admission.requestOnlyAdmission`, `preferredCondenserBranch` (a seed
   flash of a 4-tray surrogate), `calculateBranch` → `V3ContinuationLadder.solveStageContinuation` or
   `solvePressureContinuation` → `V3FeatureRamp.recoverWithDrawRamp` → `V3AttemptLoop.solveSingleProblem` per rung.
   A rung that only solves and corrects its condenser phase goes through `runRung`. Fallbacks: a material-closed cold
   seed, `recoverWithBubblePointProjection`, a coarse-FD recovery; a failed preferred branch tries the alternate once.
   Where no branch solves (`calculateBranches`) and the top is above 250 kPa, `calculatePressureRise` solves the column cold
   at 200 kPa and raises it to the request; where that fails too, the first failure is the outcome. An invalid input, a
   property range, an infeasible specification, an internal error and a path-dependent heat bound never reach it. A caller with other requests
   to try first solves with `calculateWithoutPressureRise` and asks for the rise once, after them (`calculatePressureRise`).
   **The drum refuses no column.** Where all of this is refused, `V3DrumAsSolved` runs it once more (`calculateRefused`): a request is solved
   without reflux where its condenser condenses nothing (one with chemistry has that in its first run), or refluxed from that column where it condenses a
   little; then, only where a converged pass was refused for `CONDENSER_PHASE` alone, the request runs again and that pass is published as solved
   (`V3AttemptLoop.asSolved`), the check a notice; the column without reflux takes its place where its own drum is nearer to its flash. Every other request
   keeps its first failure and is not solved again. An accepted column never reaches the second run, so its answer is untouched.
5. **A rung** (`solveSingleProblem`, its `RungOptions`): feed flash, `prepareAttempt` (lifts the seed with
   `V3FloorLift.liftFloorSupport`, derives support and wet set), `V3SimultaneousColumnSolver.solve`, the audit, at most 3
   floor-support and 3 wet-set refreshes ([column-v3-solver.md](column-v3-solver.md)).
6. **Publication** (`V3HydraulicPublish.publishAccepted`, both routes): `trayHydraulics` when the diameter is above 0
   and the one bounded correction, then `V3ColumnResult.accepted` with `V3InputDigest`, `V3ColumnDutyLedger.fromAccepted`,
   streams and inspection.
7. **Completion.** A running column's: `IChemE.onServerTickPost` → `ProcessSolveCoordinator.drainCompletedCalculations`
   (at most 64 a tick) to its request's handler. The simulator takes its outcome on its own thread.

## Contracts

- **Units and indexing.** Feeds are component molar flows (mol/s) on the package's public axis; K and Pa absolute; W,
  positive into the column (pumparound coolers negative); reflux L/D, organic reflux over external organic liquid
  distillate. Nodes: 0 condenser (temperature specified, no T unknown, no energy row), 1..N trays, N+1 sump. The GUI
  shows N+2 total trays and feed f+1.
- **Limits** (`V3ColumnInput`, `V3ColumnProblemResolver.validateInput`): `stageCount` 0..`MAX_STAGE_COUNT` (0 is a pot:
  condenser and sump only); feed tray 1..N+1; side draws at most `MAX_SIDE_DRAWS` on trays 1..N, total below the feed;
  steam at most 2, up to N+1, at least 5 K superheat at injection pressure, total at most the feed, zero reboiler duty
  needs sump steam; pumparounds at most `MAX_PUMPAROUNDS`, 1 ≤ return ≤ draw ≤ N, finite nonzero duty, `RETURN_TRAY` or
  `UNIFORM` split; diameter (0, 15] m with sieve-tray hydraulics, 0 a prescribed uniform drop for tests only (the server
  refuses it: `REJECTED_INPUT: Set the column diameter`).
- **Water on the axis.** A basis may name `Water` (`V3ColumnProblemResolver.WATER`): one more compound of the cubic, its
  enthalpy the cubic's alone. A steam row is refused where the basis names Water with a feed above 0 (`waterOnAxis`,
  `STEAM_WITH_WATER_ON_AXIS`). Off the axis, water's vapour is the authored upward steam profile plus free water from
  the tray above, and free water forms on wet trays ([column-v3-solver.md](column-v3-solver.md)).
- **Pumparounds** model the heat effect only: no circulating stream, no return temperature.
- **What publishes.** A seed, a continuation rung, a parametric water state and a stored display result are never
  results. Success needs the requested problem reached, `Attempt.Converged`, `audit.accepted()` and the closure gates
  (`publishesSuccess`); only the authored request at requested geometry with a solved wet set publishes
  (`publishesRequestedGeometry`).
- **Convergence gates** (`V3ConvergenceEvidence`): scaled residual and final log-flow change at most the closure
  (default 1e-8, at most 1e-3); linear backward error at most 1e-12; temperatures per coordinate against
  1e-6 K + 1e-9 T.
- **Audit families** (`V3AuditFamily`): `FINITE_TOPOLOGY`, `LOCAL_COMPONENT_BALANCE`, `EQUILIBRIUM`, `ENERGY_BALANCE`,
  `GLOBAL_ENERGY_BALANCE`, `CONDENSER_PHASE`, `CONDENSER_ENERGY_BALANCE`, `SIDE_DRAW_SPLIT`, `TRUNCATION_MASS_DEFECT`,
  `PHASE_TRUNCATION_DEFECT`, `WATER_PROFILE`, `WATER_BALANCE`, `WATER_DEW_POINT`, `FREE_WATER_SPLIT`,
  `INTERIOR_PHASE_IDENTITY`, `CARRY_OVER`; a failure audit uses `UNAVAILABLE`. The three residual families and the
  condenser split are bounded by `max(EQUILIBRIUM_LIMIT, closure)` (`closureLimit`). A dry tray below its water dew
  point passes with a warning; an invalid modelled wet tray fails. `INTERIOR_PHASE_IDENTITY` checks positive
  liquid/vapour pairs and refuses a tray whose two are one fluid: compositions, roots and enthalpies alike within the
  larger of 1e-7 and the closure. A TP flash of the combined flows chooses the text: one phase is a tray at or above its
  mixture's critical point (lower the pressure or change the cut); two phases is a trivial root (`trivialRootText`). The
  ladder's seed rule (`projectedSeedOrPrevious`) uses the same check, its roots and enthalpies always within 1e-7, and lets the trivial root pass, since the
  projection may separate the tray. `CARRY_OVER` always passes: under a drum that decants free water, tray 1's free water leaves with the vapour
  and decants in the drum (tray 1 books its latent heat, the condenser duty falls by the same); above the entrainment
  limit (`V3TrayHydraulics.entrainmentLimitMolPerSecond`) the column publishes with a warning naming the tray; a
  carry-over seed is not warm-startable.
- **Failures.** `INFEASIBLE_SPECIFICATION` comes only from request-only gates; a state-dependent heat bound
  (`PathDependentHeatBound`) publishes `NONCONVERGENCE`. The eight codes: `INVALID_INPUT`, `INFEASIBLE_SPECIFICATION`,
  `PROPERTY_OUT_OF_RANGE`, `INITIALIZATION_FAILURE`, `LINEAR_SOLVE_FAILURE`, `NONCONVERGENCE`,
  `ACCEPTANCE_AUDIT_FAILURE`, `INTERNAL_ERROR`. Hydraulics cannot fail a request: a failure there publishes the first
  accepted state with a warning.
- **Packages.** The column is vapour-liquid without crystal equations. It builds a package that admits crystals (the
  network's `refinery` with CO2-I, CO2 a column component): whether a compound solidifies is the crystal equilibrium of
  each solved product on the network's thermo (`ColumnSolve.frozen`), which gives `ColumnSolve.Frozen` in the world and
  `column.frozen` in the simulator. It refuses a reference spine package, typed (`IdealGasFitUnavailable`,
  `REJECTED_INPUT`), even when the network runs that package; it runs on views without one.
- **Property model.** The route, the audit, the hydraulics and the published result read one [`V3ColumnProperties`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ColumnProperties.java). `V3ColumnProperties.of(input)` is the only place a request becomes a model: `V3AmineProperties` or `V3SourWaterProperties` for a request with chemistry, else PR78; `V3SolvePolicy` carries it through a solve, and a test hands its own to the package-private `V3ColumnCalculator.calculate(input, control, observer, model)`. Two things stay on PR78: the learned model's anchor (`V3AnchorTransformerInitializer`), with the arithmetic it was trained on, and the static `columnIdentity` behind a published result's `datasetRevision`.
- **Identity.** `datasetRevision()` is `V3PengRobinsonThermo.columnIdentity(catalog, packageId)`: the package's
  `scientificRevision`, then `;` and the identity of the pairs the column evaluates (`DerivedPairs.Result.identity`), at
  most `MaterialCatalog.MAX_IDENTITY` characters; a lens keeps the bare scientific revision. Seeds, digests, the
  published result and the simulator's warm seed key on it, so a pair-record edit retires them; a record's revision bump
  makes earlier results `STALE`.
- **Labels** (`V3ColumnLabels.formulationRevision(input, cutoff, closure)`): dry `v3-dry-mesh-r23` (`r24` with a
  cutoff), draws `r25-side-draws`, draws and heat `r26-side-draws-stage-heat`, heat only `r27-stage-heat`, steam
  `v3-wet-mesh-r34-steam`, steam and heat `r35`; each family adds `-phase-r1-derived-pairs-r1` before the optional
  closure suffix. The learned start's check reads `seedFormulationRevision` (without `DERIVED_PAIRS_SUFFIX`).
  Assumptions `v3-dry-assumptions-r4`, `v3-wet-assumptions-r3`, with `+v3-heat-assumptions-r1` for heat. The digest adds
  the water-data revision, the pumparound split rule, and the diameter with `v3-sieve-tray-bennett-r1`.
- **The learned seed** (`V3NeuralRegistry.bind`): `UNAVAILABLE` for a package with crystals, for a request whose active
  compounds' values are not the model's trained physics (`TrainedPhysics`), and for off-axis compounds above the
  model's share or without a lump. A bound request is read on the model's axis: each off-axis compound joins its lump,
  and the seed is split back by feed share. `supported` takes at most 3 draws, 4 pumparounds, 2 steam feeds.
- **Threads.** Workers never see Minecraft objects; the configuration and the catalog are captured at admission, so a
  reload does not affect an in-flight solve.

## Laws and constants

- **Continuations** (`V3ContinuationLadder`): stage grid 4, 8, 15, then 30 doubling, then the request
  (`continuationStageCounts`; 40 trays: 4-8-15-30-40). A request with features first solves a surrogate without draws
  and stage heat, steam replaced by surrogate reboiler duty. Where that column does not stand on its first grid and its feed
  gives under 4 % of vapour without the steam, it starts again from a feed as hot as makes that 45 % (`dryStartKelvin`), and the steam's ramp brings it back to its own temperature. Every grid rung takes stage-local block steps from its seed
  (`STAGE_LOCAL_BLOCKS`). Pressure: a top pressure at most 100 kPa starts from a 150 kPa anchor, 10 kPa steps above
  110 kPa, 5 kPa below (feature cases 5 kPa throughout).
- **Pressure rise** (`V3ContinuationLadder.solvePressureRise`, path `cold/pressure-rise/from-200kpa`): from the 200 kPa
  solution (`pressureRiseAnchor`: the authored drop per tray, no hydraulic correction) the top pressure rises by 1.25 a leg, each leg from the last solution with all features on; a failed leg is
  halved in ratio at most twice, 24 iterations a leg. Heavy feeds need it: above a few bar at a cold tray's temperature
  the feed's own fluid has no vapour root, so a cold seed closes on x = y.
- **Feature ramp** (`V3FeatureRamp`): steam, then heat, then draws; 4 heat increments (subdivided at most 4 times, 2
  per rung), 8 draw increments when heat is authored. Intermediate steam rungs use `INTERMEDIATE_RUNG_BUDGET` (stop if
  the residual has not halved over 12 iterations, floor 1e-3).
- **Zero reflux and a dry top.** At exact zero organic reflux the resolver sets the first possible liquid stage to the
  feed or an earlier negative-duty pumparound return; `V3ColumnTopology.dryTopTrayCount` is the vapour-only prefix, whose
  stages keep component and energy balances and vapour flow with zero liquid and no VLE rows. The calculator tries an
  authored dry-prefix problem before auxiliary anchors; a pot tries its authored topology. At zero reflux the empirical
  wet-start supply threshold is bypassed, the exact necessary supply bound kept.
- **Total reflux.** `TotalReflux` returns all condensed liquid: the returned fraction is exactly 1, the condenser is `TWO_PHASE` with no alternate branch, its vapour is the only overhead product, and no `distillate_liquid` stream is published. The unknowns and rows are those of a ratio. The supply screen has no verdict (the condenser's heat, not the feed, bounds the reflux), and the learned model declines. A ratio's column approaches it as 1/(1 + R), the distillate it still loses. The door and the editor author it where the condensate is `RETURNED`.
- **Chemistry.** A request with a `V3Chemistry` holds apparent components: water, any amines, all of each gas the water chemistry reads, other gases. The bound compounds of the network's streams never stand on its axis; the resolver refuses one there, or an axis without water (`INVALID_INPUT`), and the calculator a stage-trace cutoff. It takes no learned seed, pressure anchor or rise: `V3AqueousRoute` starts it. A reboiler duty below the heat that brings the feed to its bubble point at the sump is `INFEASIBLE_SPECIFICATION` before any solve (`input/sump-boiling`). A condenser set above the overhead's dew point idles (`V3IdleCondenser`, path `/idle-condenser`): nothing condenses, no reflux, the overhead the top tray's vapour, a notice in the audit. Its duty is 0 from the top tray's temperature up and the vapour's cooling below it, where the dry trays' pressure drop leaves a band of a few tenths of a kelvin. The result's own request is then that column, reflux 0 and the condenser no hotter than the tray. Only a column with chemistry does; `VAPOR_ONLY` is never tried for a crude.
- **Absorber.** With `V3ColumnSpecification.Absorber` as its only specification a column has no condenser and no reboiler. Its feeds are the solvent, a liquid on tray 1, and the gas, a vapour at the sump; without one of them the request is `INFEASIBLE_SPECIFICATION` (`admission/absorber-feeds`). Node 0 hands the top tray's vapour on at its temperature (`VAPOR_ONLY`, no duty by construction, no other branch, no rise in pressure), the sump is a stage without duty, and the two products are `overhead_vapor` and `bottoms_liquid`. Side draws, steam beside the axis and stage heat are refused. It runs with a chemistry or without.
- **What the plant's forms refuse.** `V3ColumnInput.beyondThePlantForm` names what they do not carry: a chemistry, no condenser or reboiler (an absorber), a second process feed, tray efficiencies. The editor (`V3EditorDraft`), the sizing (`ColumnSizing`), the column door (`ColumnDoor.from`), the wire (`ColumnWire`) and the operating point (`ColumnOperatingPoint.of`) each ask it and refuse such a request with those words; the learned route goes past it to the classical one. Total reflux is not on that list. The editor, the door and the wire refuse it where they read the reflux ratio, and the operating point for want of a ratio. The sizing has no check of its own: its request comes from the column's block, whose door always writes a ratio.
- **Pressure limits.** The cubic package's own (20 bar); water trays' is 200 bar, to which absorbers and their flash are proven. The water takes no pressure term: at 145 bar the acid gas over it reads about a fifth low.
- **The flash of a request with chemistry** (`V3AqueousProperties.flashTP`) knows a phase by its role: under a fifth of water and amine it is no liquid, over that and as dense as water no vapour. The first liquid under a gas is asked per mole of liquid; where that does not settle, per mole of its water and amine (`firstSolution`), which has the same sign. The first vapour over a solution that has none at its pressure is asked at twice the solution's partial pressures (`standsOverItsBubble`): over its bubble pressure there, it is a liquid at more. A mixture on which no test settles is refused, a rejected trial; after admission a column's failure on it is `NONCONVERGENCE`.
- **Tray hydraulics** (`V3TrayHydraulics`, revision `v3-sieve-tray-bennett-r1`): orifice dry drop, Bennett-Agrawal-Cook
  clear liquid, Fair flooding (Lygeros-Magoulas fit), a fixed tray (0.6 m spacing, 10 % downcomer, 10 % holes, 50 mm
  weir, 12.7 mm holes). The liquid's density is the property model's (`liquidDensityKgPerCubicMetre`; PR78: Rackett from the 60 F density). A dry tray has the gas-orifice drop only. The profile is marched from the accepted traffic; if
  the total drop differs from the nominal by more than 10 %, the request is re-solved once warm (half step, then full),
  within 64 iterations and `HYDRAULIC_CORRECTION_BUDGET_POLLS`, so the profile does not depend on the machine; the
  summary event lists each correction's polls.
- **A water tray's rate efficiencies** (`science/masstransfer/TrayRateLaw`): [solutes-reactions.md](solutes-reactions.md), "Laws and constants"; a column reads it through `V3AbsorberEfficiencies`, a boiled one by `V3RatedTrays`.
- **Evidence.** The audit keeps 16 lines, and the world's package has 15 of its own. `V3AcceptanceAudit.with` is the one rule for every column: a "Warning: " line takes the place of the last plain line where the 16 are full (of the last warning only where all are warnings), a plain line then stays out. So a pumparound's reading gives way to the flooding warning.
- **Foaming.** A request with `V3Foaming` divides each tray's percent of flood by its system factor (`FoamingLaw`), lets the tray's liquid head rise near flood and names the foam in a notice from 85 % of flood. Notices and `V3ColumnResult.foaming` number trays by `V3ColumnInput.trayNumber`: the condenser is tray 1, an absorber counts from its top tray. `FoamingLaw.REVISION` is in the digest of such a request. An absorber's top tray loses liquid by a draw (`V3ColumnInput.liquidDraws`) that `overhead_vapor` holds and `V3ColumnResult.foaming` states apart; a condenser returns it. Oil that would condense on a tray counts for the foam and stays in the vapour. Null is a column whose trays are not asked. Only the absorber's first solve finds the last two, and a result whose request brought neither says so (`workedOut`); no wire or saved format carries the record, and no plant code sets it yet.
- **Fixed in code**: `MAXIMUM_NEWTON_ITERATIONS` 128; `Correction.PROGRESS` (extension blocks of 8 to 48, stop when the
  residual has not fallen below 0.9× over 8 iterations above 1e-6); 64 completions drained per tick.
- **Configuration** (`icheme-common.toml`, `IChemE`): `solver.workers` (0 automatic, limit `automaticWorkerLimit`),
  `solver.readyQueueCapacity`, `solver.deadlineMilliseconds` (from admission, queue time included, polled
  cooperatively), `solver.gracefulShutdownMilliseconds`, `forcedShutdownMilliseconds`, and
  `columnV3.columnV3LiquidSupplyScreenRatio` (the only column key a running column reads; 0 leaves only the ρ ≥ 1
  refusal). Every solve runs at cutoff 0. An `AGGRESSIVE` request with no warm seed (a running column's cold solve)
  runs on `V3SolvePolicy.OFF_FAST`, at the gameplay closure `AGGRESSIVE_CLOSURE_TOLERANCE`; every other at the strict
  closure.
- **Data.** The default input is the network record's `default_column_preset`, `medium_crude` (package
  `icheme:tjl20_methane`, 40 trays, feed tray 37 at 638.15 K). Tia Juana is a test overlay (`TiaJuanaTestCatalog`; the
  literature case `literature_tia_juana` on `tjl19_dwsim`, `V3TestInputs.literatureCduInput()`). The learned model is
  `icheme:v3-column-open-r34-u1-v2` (`registry.json`).

## Formats

`V3ColumnInput.SCHEMA_VERSION`, the inspection blob (bounded, length-checked), the saved design (`ColumnDesignTags`) and
the protocol the column's packets ride on (`NetworkProtocol.VERSION`): [FORMATS.md](../FORMATS.md). `ColumnWire`
carries a `V3ColumnInput`, the `ColumnComponents.Choices` (with each exchanger's type, checked on decode), a saved design
and a `V3ColumnDisplayResult`; decoders bound every list and refuse non-finite doubles with `DecoderException`. Wire
formats get no compatibility work (AGENTS.md).

## Tests and gates

All under `src/test/java/com/wormzjl/icheme/`, `science/column/v3/` unless named. The column's tests run in
`columnGates` ([verification.md](verification.md)).

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| Request refused before any solve | `V3Admission`, `V3LiquidSupplyScreen`, `V3HeatFeasibility` | `V3LiquidSupplyScreenTest`, `V3PathDependentInfeasibilityTest`, `V3PumparoundContractTest` |
| Input limits | `V3ColumnInput`, `V3ColumnProblemResolver` | `V3ColumnInputTest`, `V3SideDrawContractTest`, `V3SteamFeedContractTest`, `V3PotColumnTest`, `V3ColumnFeedAndDrawLimitsTest`, `ColumnWireTest` |
| Continuation, ramp, recovery | `V3ContinuationLadder`, `V3FeatureRamp`, `calculateBranch` | `V3StageContinuationTest`, `V3ContinuationSeedTest`, `V3BoundedSolvePathTest`, `V3LearnedRecoveryTest`, `V3PumparoundSteamCalculatorTest` |
| The drum's own flash where liquid and vapour start as one fluid (a naphtha with no light ends): the plain flash says whether it splits | `V3AcceptanceAuditor.flashAtWaterMoleFraction` | `V3HeavyFeedStartTest.aFractionatorOfAStrippedOilGivesNoGas` |
| The rise in pressure, a trivial root on a tray | `V3ContinuationLadder.solvePressureRise`, `V3ColumnCalculator`, `V3AcceptanceAuditor.interiorPhaseIdentity` | `V3StripperStartTest`; the ladder of duties before it `ColumnSolveTest.theDutiesRiseInPressureOnceAndOnlyAfterAllOfThemFailed` |
| Condenser phase | `V3AttemptLoop.correctCondenserPhase`, `preferredCondenserBranch`, `V3DrumAsSolved` | `V3CondenserPhaseAuditTest`, `V3CondenserPhaseTransitionTest`, `V3DrumAsSolvedTest`, `ColumnWithoutRefluxTest` |
| Zero reflux, dry top, false interior phase | resolver, initializer, calculator, auditor | `V3VacuumStartupTest`, `V3ExactWarmStartSweepTest` |
| Property model | `V3ColumnProperties`, `V3SolvePolicy` | `V3ColumnPropertiesTest` |
| Total reflux | `V3Reflux`, the ledger, initializer, `calculateBranches` | `V3TotalRefluxTest` |
| An absorber, tray efficiencies | `V3ColumnSpecification.Absorber`, `V3TrayEfficiencies`, `V3AbsorberRoute`, `V3AbsorberInitializer`, `V3AbsorberEfficiencies`, `V3AbsorberRun`, `V3RatedTrays` | `V3AbsorberRunTest`, `V3AbsorberTest` (its sweep of 1,296 is left out of the lane: run it by name when the model or the seed changes), `V3AbsorberEfficienciesTest`, `V3RatedTraysTest`, `V3BlockJacobianAssemblerTest` |
| A foaming solvent | `V3Foaming`, `V3FoamingProfile`, `V3TrayHydraulics` (`Tray.systemFactor`), `FoamingLaw` | `V3FoamingTest` (its sweep of 648 is left out of the lane: run it by name when the law or the absorber's passes change), `FoamingLawTest` |
| A column on water trays | `V3Chemistry`, `V3AqueousProperties`, `V3AqueousRoute`, `V3AqueousInitializer` | `V3AminePropertiesTest`, `V3SourWaterPropertiesTest`, `V3AqueousColumnTest`, `V3AmineRegeneratorTest`, `V3SourWaterStripperTest` (the last two's sweeps are left out of the lane: run them by name when the model or the seed changes) |
| Learned seed | `V3NeuralRegistry`, `V3AnchorTransformerInitializer`, `V3LearnedRoute` | `V3NeuralInitializationTest`, `V3NeuralRegistryTest`, `V3BundledModelTest` (`aFourthSideDrawIsAValidInputTheBundledModelDeclines`), `CrystalPackageConsumersTest` |
| Tray hydraulics | `V3TrayHydraulics`, `V3HydraulicPublish` | `V3TrayHydraulicsTest`, `V3TrayHydraulicsColumnTest` |
| Closure, labels, display | `V3ConvergenceEvidence`, `V3ColumnLabels`, `V3ColumnDisplayResult` | `V3ConvergenceClosureTest`, `V3ColumnDisplayResultTest`, `V3IdentityTest` |
| Wire | `ColumnWire`, `V3InspectionCodec` | `ColumnWireTest`, `V3InspectionCodecTest` |
| Templates and presets | `V3ColumnTemplate`, `V3ColumnPresets`, `V3ClientPresets` | `V3ColumnTemplateTest`, `V3ClientPresetsTest` (corpus `compat/presets/`), `V3LiteraturePresetTest`, `V3MethaneColumnTest`, `MaterialPresetsTest` |
| Water in the column | `V3CatalogPropertyPackage`, the resolver | `V3AqueousColumnTest` |
| Worker admission, deadline, shutdown | `ProcessSolveServices`, `BoundedCpuSolveService` | `BoundedCpuSolveServiceTest`, `ProcessSolveServicesRequestTest` |

End to end: `V3ColumnCalculatorTest`, `V3SideDrawCalculatorTest`, `V3PumparoundCalculatorTest`. Independent
references: `IndependentIdealMeshOracleTest`, `V3StructuralMatchingOracleTest`, `V3Sotelo2019SideDrawCaseTest`. Slow sweeps: `V3ColdStartTest`, `V3ExactWarmStartSweepTest`.

## Traps

- "Dry" in class names (`V3DryMeshState`, `V3DryMeshCoordinateMap`, "dry-V3 façade") names the hydrocarbon basis:
  these carry free water too.
- `Dwsim` in method names is a numerical approach's name; no external simulator runs. The `tjl19_dwsim` package was
  reconstructed with DWSIM offline.
- There is one bubble-point projection, `V3ContinuationLadder.projectedSeedOrPrevious`; no preconditioner framework.
- `V3InitializationOptions.Mode` (the route) and `V3ColumnInitializer.Mode` (the classical seed's kind) are different
  enums; the calculator picks the classical mode per call site.
- `V3ColumnInput` keeps one shorthand constructor (side draws only; `V3TestInputs.mediumCrudeDry` uses it); tests build
  inputs with `V3TestInputs.dry(...)`.
- The selected attempt's Newton count in the diagnostics is not the total work over all rungs and refreshes.
- `MAX_SIDE_DRAWS` is above what the bundled model was trained on (3 slots): a fourth draw always takes the classical
  route.
- Save design checks structure only (`ColumnDesign.of`); it never runs the solver. Import reads the saved design, not
  the input.

**Snapshot:** `6f9ecda0e`, 2026-12-26 (batch 2026-12-25-amine-absorption).
