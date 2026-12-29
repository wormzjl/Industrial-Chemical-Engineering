# V3 column solver core: problem, equations, Newton, linear algebra and thermo

Up: [code guide](README.md) · the calculator's route, seeds, audit and publication: [column-v3.md](column-v3.md)

## Read this when

- A rung's Newton attempt stalls, meets a singular matrix, or stops with an attempt code (`STALLED_SUPPORT_FLOOR` and
  the others of `V3AttemptCode`).
- You add an equation, an unknown or a feature row, or change the degree-of-freedom ledger, the residual, the Jacobian
  or the band LU.
- A trace component appears or vanishes at a tray (support, floor, reinsertion).
- Free water on the trays, the condenser's phase branch or the column's steam and water are wrong.
- The column's PR78 session, its feed flash or its package admission misbehave.

## What it does

The calculator's every rung hands one resolved problem to this core: `V3ColumnProblemResolver` turns an input into a
`V3ColumnProblem` (topology, pressures, support, wet set), `V3DegreeOfFreedomLedger` enumerates its unknowns and rows
and proves the system square and structurally full rank, `V3MeshResidualEvaluator` assembles the MESH residual,
`V3BlockJacobianAssembler` the stage tri-block Jacobian, and `V3SimultaneousColumnSolver` runs a damped Newton method on
log flows and kelvin, each step a banded LU solve (`V3BandedPivotedSolver`). The thermo boundary
(`v3/thermo`) evaluates fugacities, enthalpies and flashes on the shared PR78 kernel; `V3WaterProperties` holds the
column's water on the shared water module. Support (which component phases are unknowns at a node) and the wet-tray set
are frozen inside one Newton solve and refreshed between solves. `science/column/still` holds the batch still's own
column, on its own thermo boundary.

## Class map

Paths under `src/main/java/com/wormzjl/icheme/science/column/`; `v3/` unless named. "pp" = package-private. Lines at the
snapshot.

| Class | Role | Lines |
|---|---|---|
| **Problem** | | |
| [`V3ColumnProblemResolver`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnProblemResolver.java) | Validates input, builds topology and pressure profile (`pressureProfile`), proves the ledger; `validateInput`, `resolve(input, branch[, profile])`; `WATER` | 255 |
| [`V3ColumnProblem`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnProblem.java) | The resolved immutable problem: pressures, support, wet set, water profile (`waterVaporFlow`, `nodePressurePascal`); nested `WaterCondenserRegime` | 430 |
| [`V3ColumnTopology`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ColumnTopology.java) | Node map and condenser branch; `dryTopTrayCount` | 119 |
| [`V3DegreeOfFreedomLedger`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3DegreeOfFreedomLedger.java) | Enumerates unknowns and rows, checks count and structural rank, fixes the order; int tables (an index table in `UnknownId` order, sorted references, Kuhn's matching); `Equation` records built only when `equations()` is read; `equationIds()`; nested `ContractDiagnostic` | 555 |
| [`V3StageBlockLayout`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3StageBlockLayout.java) | Validates and exposes the ledger's contiguous per-node block layout, with the index of every row and column; one a solve | 234 |
| [`V3ComponentBasis`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3ComponentBasis.java), `V3ActiveComponentBasis` (pp) | The public axis (at most 64 compounds); the exact-zero elimination to active coordinates | 58, 66 |
| [`V3FeedSpec`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3FeedSpec.java), `V3ProcessFeeds` (pp) | A process feed beside the first: flows, temperature, stage; what the feeds bring to each node in moles and watts, and the problem with all of them as one for the classical seed | 45, 80 |
| `V3OperatingDomainValidator` (pp) | The pressure profile against the package envelope; may ask for pressure continuation (`PROPERTY_OUT_OF_RANGE`) | 129 |
| **State and equations** | | |
| `V3DryMeshState` (pp) | Internal state: component liquid and vapour flows, temperatures, free water; never leaves the solver; `Neighbour` builds a probe's state from the moved entries alone | 211 |
| `V3DryMeshCoordinateMap` (pp) | Log-flow and kelvin Newton coordinates in ledger order | 172 |
| `V3MeshResidualEvaluator`, `V3MeshResidual` (pp) | MESH residual assembly; the scaled vector held flat (`size`, `equation(i)`, `scaledValue(i)`; `rows()` for tests); `Reference`: a state's stage properties, equilibrium terms and phase energies, which an evaluation of a state beside it takes for every phase left as it was; `Evaluated`: a residual with its `Reference`, handed on with the state a line search takes, so the next iteration works neither out again | 838, 110 |
| `V3StageEquilibriumRatios` (pp) | Per-node K = exp(ln φ_L − ln φ_V) of a candidate and the flow a component's row would give its absent phase, for deciding and auditing it | 171 |
| `V3VaporEfficiencies` (pp) | The vapour efficiency of each row and the vapour the row passes on: read by the residual and by `V3StageEquilibriumRatios` | 73 |
| `V3WetTraySet`, `V3FreeWaterContinuation` (pp) | The trays with free water, frozen for one solve; the parametric free-water search, every problem of it on the first one's ledger | 303, 467 |
| [`V3CondenserPhaseBranch`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/V3CondenserPhaseBranch.java), `V3CondenserComponentPhases`, `V3CondenserPhaseTransition` (pp) | The hydrocarbon condenser branch (`TWO_PHASE`, `LIQUID_ONLY`, `VAPOR_ONLY`); its component rule; the request-local condenser flash projection | 8, 42, 119 |
| `V3TruncationSupport` (pp) | Per-phase support (`BOTH`, `LIQUID_ONLY`, `VAPOR_ONLY`, `ABSENT`), `TRACE_FLOOR_FRACTION`, the floor refresh decisions, `Reachability`, `SupportPoints.sank` | 816 |
| `V3FloorLift` (pp) | Before an attempt derives its support (`liftFloorSupport`): restores a removed point its neighbours deliver to (`deliveredInflow`, `reinsertRemovedPoint`), a one-phase point's absent phase (`liftAbsentPhase`), caps a retained point far above its inflow (`capOversizedPoint`, `OVERSIZED_SEED_FACTOR`); `componentFloor` | 242 |
| **Jacobian and Newton** | | |
| `V3BlockJacobianAssembler`, `V3BlockJacobian` (pp) | The stage tri-block Jacobian: exact material rows and local thermo probes (`assembleLocal`); an off-band guard | 625, 146 |
| `V3FiniteDifferenceJacobian` (pp) | The whole-system FD Jacobian (`evaluateCompact`, `evaluate`), for the coarse-FD recovery; every probe reads the base point's `Reference` | 364 |
| `V3SimultaneousColumnSolver` (pp) | Damped Newton, Armijo search, fallbacks, the final-step certificate (`verifyFinalNewtonCorrection`); `solve`, `RungBudget`, `Attempt`; nested `NewtonTrace`; a refused certificate leaves its fine Jacobian and direct solve to the step from the same state (`FineSystem`) | 1176 |
| `V3NormalEquations` (pp) | Attempt-local normal products for the regularized correction's damping trials | 169 |
| `V3SolveScratch` (pp) | The banded solver's workspace and the local Jacobian's blocks, one set per calculation (`within`); counts band factorizations by call site (`Factorization`); keeps the untruncated feed flash (`FEED_FLASHES`) | 184 |
| [`V3BandedMatrix`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/linalg/V3BandedMatrix.java) (`linalg/`) | Band storage | 85 |
| [`V3BandedPivotedSolver`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/linalg/V3BandedPivotedSolver.java) | Row-equilibrated LU with partial pivoting inside the band (dgbtrf layout, an array per row, a column in one slot for the rows of a block of 64); `solve`; `holdsNegativeZero`; the pooled `Workspace` counts entries updated, full-width entries and full-width solves | 484 |
| **Thermo (`v3/thermo`)** | | |
| [`V3ThermoModel`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ThermoModel.java), [`V3ThermoDerivatives`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ThermoDerivatives.java) | The hydrocarbon property boundary (fugacity, enthalpy, TP flash; the phase argument `PengRobinsonKernel.Root`); its optional derivatives | 22, 29 |
| [`V3ColumnProperties`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ColumnProperties.java) | What the column reads of its model beyond `V3ThermoModel`: identity, evidence, data range, pressure bounds, the truncated flash, molecular weights, the liquid's density, a notice of a liquid read outside the model's data (`liquidNotice`); `of(input)`, the factory | 68 |
| [`V3AqueousProperties`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3AqueousProperties.java) | The one property model of water trays: `AqueousLaw`'s gas fugacities and split on the compounds its axis lists, the PR78 model for the vapour and everything else | 850 |
| `V3AqueousProperties` (pp) | The base of both: a law gives its gases' fugacities and splits the liquid, the PR78 model of the package answers the rest on the true composition; the flash, each phase known by its role; no derivatives | 597 |
| [`V3PengRobinsonThermo`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3PengRobinsonThermo.java) | The PR78 façade on a registered package: `fromRegisteredPackage`, `flashTP`, `columnIdentity` | 348 |
| `V3PengRobinsonSession` (pp) | One package's allocation-free PR78 arithmetic on the shared kernel (`kernelFor`): the derived pairs (`V3PropertyPackage.derivedPairs`), else the authored matrix; the feed's stability test on that kernel (`stability`, retried with the engine's larger budget when unresolved) | 287 |
| [`V3PropertyPackage`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3PropertyPackage.java), `V3CatalogPropertyPackage` (pp), [`V3PropertyComponent`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3PropertyComponent.java) | The package selected before a solve; the catalog adapter (`require`, `identity`, `crudeFeed`, `feedEngine` built on first use; refuses a non-`pr78` and a spine package); one hydrocarbon's SI data | 44, 101, 69 |
| `V3FeedEngine` (pp) | `FluidTpEquilibrium` on the derived evaluator of the package's compounds without water, fluid phases only, an open domain: the split of a feed the flash proves unstable and cannot split, with whether its lighter phase is the column's vapour by its own state (`Split`); none for a feed with water or a lens | 116 |
| [`V3CrudeFeed`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3CrudeFeed.java) | A normalised assay vector on a registered package | 55 |
| `V3FeedFlash`, `V3TruncatedFlash` (pp, nested `Support`), [`V3FeedPhase`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3FeedPhase.java), [`V3FlashResult`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3FlashResult.java), [`V3FlashTruncationEvidence`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3FlashTruncationEvidence.java) | The rigorous TP flash and its outcome; the reference-checked truncated flash and its evidence | 409, 405, 8, 113, 91 |
| [`V3FugacityResult`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3FugacityResult.java), [`V3FugacityDerivatives`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3FugacityDerivatives.java) | One phase's result and its first derivatives on the public axis | 60, 111 |
| [`V3ThermoWorkspace`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ThermoWorkspace.java), [`V3ThermoException`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3ThermoException.java) | Caller-owned scratch; the typed property failure | 64, 34 |
| [`V3WaterProperties`](../../../src/main/java/com/wormzjl/icheme/science/column/v3/thermo/V3WaterProperties.java) | The column's water on the water module (`WagnerPruss`, `Iapws97Region1`, `SteamIdealGas`, `SteamVirial`, `WaterDatum`): saturation, the steam as the network's second-virial gas, the liquid on IF97 Region 1 and the datum (`liquidEnthalpyOffset`), `saturationPressurePascal`, `wagnerPruss`, `steamContinued`, `withSteamContinuationAdvisory` | 276 |
| **The still's column (`still/`)** | | |
| [`still/StillColumn`](../../../src/main/java/com/wormzjl/icheme/science/column/still/StillColumn.java) | The batch still's column: the bubble-point method (Wang and Henke) with its energy-balance flow update, in pot mode, quasi-steady; `solve`, `Split`, `Profile`, `Bubble`; documented with the still in [batch-still.md](batch-still.md) | 1260 |
| [`still/StageThermo`](../../../src/main/java/com/wormzjl/icheme/science/column/still/StageThermo.java) | What the still's column reads of its thermo (the basis's constants, a phase's H and V, ln φ at a prepared temperature, a wet liquid's TP split); implemented by the plant layer's `NetworkStageThermo` | 68 |


## Main flow

One rung, inside `V3AttemptLoop.solveSingleProblem` ([column-v3.md](column-v3.md)):

1. `V3ColumnProblemResolver.resolve(input, branch[, profile])` → `V3ColumnProblem` (with its ledger proved).
2. Feed flash (`V3FeedFlash`, or the truncated flash at a positive cutoff), kept untruncated per calculation in
   `V3SolveScratch`. Wilson's K, then successive substitution on the PR78 K-values. Where that gives no answer (no
   two-phase bracket at the Wilson endpoint, the Rachford-Rice root lost, the iterations out) the engine's
   `TangentPlaneStability` on the column's kernel decides: stable is one phase (the endpoint's phase; else liquid where
   the reduced density is at least 1 on one root, the root of lower Gibbs energy on two). Unstable is first read for its
   kind (`towardsVapour`, rule B): where neither the test's stationary phase nor the feed, each on its root, is the
   column's vapour (reduced density below 1, or on a supercritical isotherm of its own composition), the feed would only
   form a second liquid and is one liquid (the endpoint's answer, or one phase with the detail `SECOND_LIQUID`), with no
   restart and no engine call; the trays' notes report a liquid that would settle. Unstable towards a vapour starts or
   restarts the iteration once from the test's stationary phase, and then takes the engine's split (`V3FeedEngine`, no
   feed with water, enthalpies on the column's roots). A split counts only where its lighter phase is the column's vapour
   (the column's own split read on its vapour root, the engine's by the engine's own phase); a split into two liquids is
   one liquid. At the Wilson endpoint no path refuses: with no vapour-liquid split the endpoint's answer stands. Off it, a
   feed unstable towards a vapour with no split, or an unresolved test, stays `FLASH_NONCONVERGENCE`.
3. `prepareAttempt`: `V3FloorLift.liftFloorSupport`, then `V3TruncationSupport` and `V3WetTraySet` for this attempt.
4. `V3SimultaneousColumnSolver.solve`: per iteration `V3MeshResidualEvaluator` (residual), `V3BlockJacobianAssembler.assembleLocal`
   (or the FD Jacobian), `V3BandedPivotedSolver.solve`, the Armijo line search, the fallbacks; at convergence `verifyFinalNewtonCorrection`.
5. Back in the attempt loop: the audit; a floor-support refresh (at most 3) or a wet-set refresh (at most 3) and the
   next attempt.

## Contracts

- **Rows** (`V3MeshResidualEvaluator`, ordered by the ledger): component material balances scaled by local throughput,
  hydrocarbon VLE with a log water-dilution correction, tray and sump energy balances (stage heat, steam enthalpy,
  free-water transport), one water-saturation row per solved wet tray. Summation is implicit through normalised
  compositions. Unknown counts depend on support and wet set: use the ledger, not a formula.
- **Tray efficiencies.** Where a request gives a component a vapour efficiency E on tray n, its equilibrium row is `ln y_n - ln[(1 - E) y_in + E K_n x_n]`, `y_in` the vapour from tray n + 1 with what a feed brings to tray n (`efficiencyResidual`). It is formed from the equilibrium row, and E = 1 is that row to the bit. A tray's E is at least 1e-6. A tray that has lost a component's vapour still passes on what rises to it, so the lift, the splits and the audit of absent phases ask the same row (`V3StageEquilibriumRatios.Node`), not K alone. The reboiler is at equilibrium; an absorber's sump has E = 0, since it does not bubble its gas. A component that the entering vapour lacks keeps at least 1e-6. The row reads the vapour of the node below: `equilibriumByVaporBelow` writes that block in closed form, inside the band; the own-node derivatives follow from the equilibrium row's. The audit reads the same row.
- **Several feeds.** `V3ColumnInput` states its first feed in fields and the others in `furtherFeeds`, each at a tray or the
  sump, flashed by the column's own model at its stage's pressure. The active axis is the union of the feeds. Rows, support
  (`V3ColumnProblem.isFed`: a point a feed brings a component to is kept whole and is a root of its paths), ledger, audit
  (which then closes the whole column's energy too) and digest take each at its stage. The classical seed knows one feed, so it
  starts from all of them at the first one's stage; the aqueous seed takes each at its own. A copy of a request goes through
  `V3ColumnInput.copy()`, which keeps every field it is not told to change. Live steam into a column whose liquid is water is
  such a feed. The wire, the door, the sizing, the operating point and the editor refuse a second feed ([column-v3.md](column-v3.md),
  "What the plant's forms refuse").
- **Dry top.** The vapour-only prefix keeps component and energy balances and vapour flow, with liquid exactly zero and
  no VLE rows; the ledger derives a square system from the phase map. General dry middle sections are not an
  active-set feature. The initializer uses total component traffic across a missing-liquid section; `prepareAttempt`,
  stage interpolation and `V3NeuralSeed.stateFor` keep absent phases, and a newly appearing liquid is seeded from local
  vapour and downstream draw demand (numerical guesses, never published floors). The projection guard refuses a
  collapsed-phase seed and, for dry layouts, needs a better frozen-scale residual merit without worse energy closure.
- **The seed's ratios** (`V3ColumnInitializer.phaseRatios`: the first seed of a grid without steam and the material projection). K comes from the fugacities of the node's own two compositions. Where the two are one fluid (one composition on one root, the audit's own question: `V3AcceptanceAuditor.apart`, `oneRoot`, `ONE_FLUID`) every K would be 1 and the seed would separate nothing, so that node starts from Wilson's K (`V3ThermoModel.wilsonRatios`, the feed flash's start). A cold seed gives each node the feed's composition, and a heavy oil has no vapour root of its own at such a node. A property model that forwards to another forwards `wilsonRatios` too; null, the default, keeps the fugacities' ratios.
- **The seed's sweeps** (`refinePartialCondenserTraffic`) move each tray to its bubble point and the traffic to the energy balance's. Where that balance gives no traffic, as the first compositions of a wide-boiling feed often do, the sweep takes the best of the constant-overflow grid (`constantOverflowGrid`) at its present ratios and goes on, up to 100 sweeps. Left on the straight line of temperatures of the first guess, a cut whose K V/L is under 1 in the upper trays and over 1 in the lower ones circulates at many times the feed. A total-reflux column has no such grid in its sweep and stops there.
- **Support.** An always-on floor `TRACE_FLOOR_FRACTION` of the component flow scale removes negligible points even at
  cutoff 0. Support is fixed inside one Newton solve and refreshed between solves (reinsertion hysteresis ×10, at most 3
  refreshes, at most 1 after a stall with a 16-iteration polish budget). A sinking point is held at its floor only when
  dropping it cuts a feed path (`Reachability`). A release (`STALLED_SUPPORT_FLOOR`) is not a stall: the solve held a
  cut-path point for 12 iterations without halving its residual, or a point that began live, off the feed tray, sank
  below the hold level when the Newton step failed; the refresh drops it and the next attempt has the full budget. A
  positive optional cutoff also enables `V3TruncatedFlash` and the `V3TruncationFallback` retry.
- **Equilibrium-free cycles** (`breakEquilibriumFreeCycles`). A liquid-only point above a vapour-only one leaves the pair's material rows singular, so the upper point keeps both phases. The condenser and tray one are exempt at a reflux ratio (determinant 1 − R/(1 + R)) and included at total reflux, where it is 0.
- **Apparent and true composition.** `V3AqueousProperties` answers per apparent mole: `ln phi_i = ln(f_i / (x_i P))` and the enthalpy of the true moles one apparent mole makes. `split` takes the axis to the network's compounds: per gas the molecule, the share each amine holds bound and the share left as ions, and per amine what is free, each from the solved speciation (`AqueousState.bound`, `tagged`); with several amines a gas's bound share parts by their protonated charge. The heat of absorption is in the bound compounds' records; adding one would count it twice. A gas or an amine of zero is read at a trace, so every coefficient is finite; too little water is read at a floor, with a notice. A liquid the law does not settle (a few states of MDEA above 20 mol of gas per kg of water) is a `V3ThermoException`, which every trial step rejects. The slope of the fugacities in the amine jumps at the law's interaction cap: take no finite difference across it. A column reads the cubic's enthalpy of water; the network adds its steam-table correction (`WaterShare`), 69 to 82 J per mole of liquid water from 40 to 120 °C.
- **Ions.** Those no amine pairs are no component of the cubic: they carry no enthalpy, take no volume and do not thin the water, as the network holds them (tags). The strong ions stand at one strength on every stage, per kg of its water with a mole of amine as 18 kg of it (`V3Chemistry`). A liquid past the solutions the law is checked on gets a notice, and one over 400 mol of a solute per kg of water is read there.
- **The flash of water trays.** A phase is known by its role, never by the root the cubic returns: the liquid is the aqueous one, on the chemistry's coefficients, the vapour the other, on the cubic's at its own composition. A feed is a liquid where the first vapour over it (solved on its own composition from the law's fugacities) sums to less than one, a vapour where the first liquid under it does; between, Newton on ln K with the Rachford-Rice share of the smaller phase, whose liquid keeps half its moles of water and amine. A trial that ends on the feed's own composition is no phase; where no test finds one, the feed is one phase, a liquid if water and amine are more than half of it. A feed without them is a vapour. The model has one liquid: a feed's oil is split off before the column.
- **Derivatives.** Only the stage-local blocks read `V3ThermoDerivatives`. A column under `LOCAL_BLOCK_JACOBIAN_MINIMUM_COORDINATES` (96) takes the whole-system FD Jacobian and never asks for them.
- **Wet trays.** A tray whose vapour is supersaturated in water gains a free-water unknown F_n and a saturation row; the
  telescoped balance W_n = steam at or below n + F_(n−1) keeps the Jacobian banded. The sump is never wet.
  `V3FreeWaterContinuation` holds F_n as parameters (4 sweeps, 12 solves per tray, 6 admitted trays) before a certifying
  simultaneous solve; each parametric solve takes stage-local block steps, as a continuation rung does, and parametric
  states never publish. A side draw takes S/L of the tray's liquid; free water is not
  drawn with it.
- **Condenser.** The hydrocarbon branch and the water regime (`NONE`, `FREE_WATER`, `ALL_VAPOR`) are separate; one warm
  correction per rung (`V3AttemptLoop.correctCondenserPhase`). A drum whose phase alone fails refuses no column ([column-v3.md](column-v3.md), step 4).
- **Returned water.** `V3ColumnInput#refluxFreeWaterMolPerSecond` (`R_w`, default 0, no wire or saved field) is free water
  a decanting drum returns with the reflux: a liquid water feed to tray one at the drum's enthalpy. It joins the
  authored profile at tray one only (`W_1 = steam + R_w - F_1`); `WaterCondenserSplit` returns it and decants the rest;
  the condenser duty books it leaving the drum. Every term sits behind `R_w > 0`. The audit recomputes it from the input.
- **The PR session** evaluates inside `NumericalBox`. Outside a caloric fit's ends it continues H with the edge Cp,
  keeping value and slope; an accepted extrapolation adds a notice. `V3PengRobinsonSession.kernelFor` builds the shared
  kernel from the package's derived pairs (`DerivedPairs.derive`), so the column and the network solve one equation of
  state on one list; a lens keeps its own matrix.
- **The column's water** (`V3WaterProperties`): `saturationPressurePascal` and `wagnerPruss` take 0 < T ≤ Tc (the
  supercooled branch below the triple point) and refuse above Tc; the steam's enthalpy and heat capacity hold the
  Shomate fit's end heat capacity past its data, and an accepted state with steam there gets one advisory, never a hold.
  No network class calls it: the network reads the same module functions.
- **Determinism.** Column numerics use `DeterministicMath`.
- **Threads.** A calculation's scratch (`V3SolveScratch.within`) is opened at the calculator's entry and dropped when
  it returns; every class here is immutable or attempt-local.

## Laws and constants

- **Pressures** (`V3ColumnProblemResolver.pressureProfile`): condenser and tray 1 at the top pressure, tray j at
  P_top + (j − 1)·drop, the sump equal to tray N.
- **Newton** (`V3SimultaneousColumnSolver`): a banded direction from the local stage blocks (exact material derivatives
  and local thermo probes) or the stage-coloured FD Jacobian; Armijo coefficient 1e-4, 20 line-search steps (40 for the
  coarse recovery); damped Gauss-Newton and normalised-gradient fallbacks limited to 0.25 log-flow and 10 K per step.
- **Band LU** (`V3BandedPivotedSolver`): the swap and update stop at the pivot rows' extent
  ju = max(ju, min(pivotRow + ku, n − 1)); a band holding a −0.0 after row scaling takes the full width
  (`holdsNegativeZero`), so the bits are a full-width elimination's; the update (`subtract`) runs as vector
  arithmetic on two arrays at one index; the growth maximum reads a row in its own pass, and only where the row's bound
  (its own plus the multiplier times the pivot row's) passes the maximum so far.
- **Factorization counts** (`V3SolveScratch.Factorization`): an accepted solve's last solver event reads
  `band factorizations: newton n, local block n, verify direct n, verify damped n, damped fallback n, total n`.
- **Energy shift** (`V3EnergyShiftPredictor`, [column-v3.md](column-v3.md)): at most 40 K per tray.

## Formats

The core saves nothing. Saved and wire formats of the column: [FORMATS.md](../FORMATS.md).

## Tests and gates

All under `src/test/java/com/wormzjl/icheme/science/column/v3/` unless named; they run in `columnGates`.

| Change | Owner | Tests (`--tests` filter) |
|---|---|---|
| An equation, unknown or feature | ledger, resolver, residual evaluator, block assembler, auditor | `V3DegreeOfFreedomLedgerTest`, `V3MeshResidualEvaluatorTest`, `V3BlockJacobianAssemblerTest`, `V3FiniteDifferenceJacobianTest`, `V3OperatingDomainValidatorTest` |
| Newton, linear algebra | `V3SimultaneousColumnSolver`, `linalg/*` | `V3SimultaneousColumnSolverTest`, `V3NormalEquationsTest`, `V3NewtonMatrixTest`, `V3BandedPivotedSolverTest` (the extent and the −0.0 band against a dense full-width reference), `V3PivotGrowthTest`, `V3BandFactorizationCountTest` |
| Trace components, support | `V3TruncationSupport`, `V3FloorLift`, the attempt loop's refresh | `V3TraceFloorSupportTest`, `V3TruncationSupportTest`, `V3PhaseTruncationTest`, `V3TruncationStructureTest`, `V3FlashTruncationColumnTest` |
| Free water, steam | `V3WetTraySet`, `V3FreeWaterContinuation`, `V3WaterProperties` | `V3FreeWaterTrayTest`, `V3WaterPhaseQualificationTest`, `V3WaterPropertyDerivativesTest` |
| PR session, package admission | `V3PengRobinsonSession`, `V3CatalogPropertyPackage` | `V3PengRobinsonKernelTest`, `CrystalPackageConsumersTest`, `RegroupedCrudeTest`, `V3AqueousColumnTest` |
| The model of water trays | `V3AqueousProperties`, `AqueousLaw` | `V3AminePropertiesTest`, `V3SourWaterPropertiesTest`, `V3AqueousColumnTest`; `AmineColumnEnthalpyTest` (in `test`) |
| Feed flash | `V3FeedFlash`, `V3FeedEngine` | `V3FeedFlashOnePhaseTest`, `V3FeedFlashStabilityTest` (the 181, the 102 and a sample of the 721 states of the review's grid, from `feed-flash-stability-states.tsv`; rule B on the wet 320 K distillate), `V3FeedFlashEquivalenceTest`, `V3PengRobinsonThermoTest`; `ColumnFeedOnePhaseOracleTest` (in `test`) |
| The still's column | `StillColumn`, `StageThermo` | `BatchStillTest`, `StillHeadTest` ([batch-still.md](batch-still.md)) |

Fixtures: `V3TestInputs`, `V3AmineTestInputs`, `V3JacobianOracle` (the FD Jacobian and block extraction), `V3ManufacturedFlash`,
`V3TjlReferenceCatalog`, `V3ZeroPairCrudePackage` (the medium crude with zero pairs, the rank-one kernel fixture).
Column tests run on the game's medium crude preset (`V3TestInputs.mediumCrudeInput`, `mediumCrudeDry`, `crudeBinary`).

## Traps

- `V3BlockJacobianAssembler`'s class comment still describes FD extraction; that extraction lives in the test tree
  (`V3JacobianOracle.assemble`), and the production class holds only `assembleLocal`.
- "Dry" in `V3DryMeshState` names the hydrocarbon basis: free water is carried too.
- The feed flash calls the equilibrium engine (`TangentPlaneStability`, `V3FeedEngine`): the column gate group loads
  `science/thermo/phase` and the stability test, so a change there reruns `columnGates`.
- `V3TruncatedFlash.Support.PhaseSupport` is the column's own enum, not the kernel's `PhaseSupport`.
- `V3WaterProperties` and the network share the water module: a change to a module function moves the column and the
  network together (both gate groups list the module in `build.gradle`).
- The Rust column library (a band LU through JNI, default off) was archived on 2026-11-17: `tools/rust-column-archive/`.

**Snapshot:** `6f9ecda0e`, 2026-12-26 (batch 2026-12-25-amine-absorption).
