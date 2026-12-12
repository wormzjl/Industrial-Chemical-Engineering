# Catalyst bed solver (K3): review

Package K3 of [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 4: `science/reactor`. Branch `claude/catalyst-bed-solver-7bd3b1`, cut from the batch branch `claude/happy-cori-ebbcfb` at `3e8e7cc1b`. Part 1 (this review's first section) holds the pieces that need no K2 class; part 2 follows K2's merge.

## Expected behaviour

A trickle bed takes oil and hydrogen down through one to four catalyst zones. In a slice, gas and liquid are at equilibrium (plan T12); every rate reads the dissolved hydrogen and hydrogen sulfide, which Korsten and Hoffmann's correlations give from the gas's partial pressures (plan T5). Pressure falls along the bed by Larachi's trickle-flow law; the catalyst is wetted by Al-Dahhan and Dudukovic's. A cracked cut gives lighter cuts and gas by Stangeland's kernel, each row summing to 1 so that mass closes. The reactor only simulates the setup the player made (the owner, 2026-12-12): no solve looks for a temperature, a flow or a size. Inert packing is not in the model: a zone's bed is the height its items fill (plan T14).

## What the code does (part 1)

| Step | Commit | What |
|---|---|---|
| K3.11 | `4870e6097` | `SolverDiagnostics`: `bedSolves`, `bedFlashes`, `bedMarchSteps`, in the named counters. Counted by `BedSolve` in part 2 (not inside a `BedThermo`, so the tests' form counts too) |
| K3.1 | `d6bbd1356`, test fix `f12b8101c` | `ReactorDesign(diameterMetres, zones, distributors, thermowellMetres, sets)`, `Zone(heightMetres, Optional<CatalystDesign>, items)`, `Distributor(quench, valveCapacityKilogramsPerSecond)`, `Sets(outletPascal, quenchKilogramsPerSecond)`; `checked` names the refused field (a zone's catalyst through `CatalystDesign.checked`, its field prefixed); `itemCapacity(height, diameter, bulkDensity)`, `filledHeight(items, diameter, bulkDensity)`, `area()`, `height()`. No inlet temperature, flow or mode |
| K3.2 | `d6bbd1356` | `BedThermo`: `components()`, `tp(kelvin, pascal, moles, checkpoint)`, `ph(pascal, joule, moles, guessKelvin, checkpoint)`, `standardDensity(moles)`; a flash answers the sealed `Flash`: `Phases` or `Refused(reason)`. `Phases(kelvin, pascal, liquidMoles, gasMoles, liquidDensity, gasDensity, liquidViscosity, gasViscosity, enthalpy)` with `moles()`, `holdsLiquid()`, `holdsGas()`, `partialPressure(i)`. `EngineBedThermo(FluidThermodynamics)`: `equilibriumTP`, `equilibriumPH`, the phase accessors by label, `fluidEnthalpy()`; a null, an `IllegalArgumentException` (with `ThermoRefusal`) or an aqueous phase is `Refused`; a checkpoint's cancel passes. The tests' `FixedBedThermo` (test sources) |
| K3.3 | `d6bbd1356` | `Solubility`: `gravity(standardDensity)`, `hydrogenLambda(kelvin, gravity)`, `hydrogenSulfideLambda(kelvin)`, `henry(lambda, liquidDensity)` (Pa m³/mol), `outside(kelvin, gravity)`, `of(phases, standardDensity, hydrogen, hydrogenSulfide, molarMass)` → `Dissolved(hydrogen, hydrogenSulfide, hydrogenHenry, hydrogenSulfideHenry, notice)` |
| K3.4 | `d6bbd1356` | `BedHydraulics`: `trickle(liquid, gas, ρL, μL, ρG, σ, equivalentDiameter, bedVoid)` → `Flow(pressureGradient, liquidSaturation, wetting)`; `of(...)` chooses trickle, Ergun on the gas (no liquid, wetting 1) or Ergun on the liquid; `equivalentDiameter(L) = 6 L`; `SURFACE_TENSION` 0.009 N/m |
| K3.6 | `d6bbd1356` | `StangelandKernel`: `Form` (`STANGELAND`, `MOHANTY`), `Cut`, `cuts(boiling, lower, upper)` (the open edges), `row(cuts, j, B, C, form)` → `Optional<Row>` (`butanes`, `pentanes`, `cuts[]`, `kept`, `largest`; `total()` exactly 1), `stangelandRate(A, boilingKelvin)`, `mohantyRate(boilingKelvin)`, `hydrogenPerKilogram(row, feed, cuts, butanes, pentanes)` |
| K3.5 (part without K2) | `d6bbd1356` | `RateTerms`: `arrhenius`, `sulfurHydrogen(Catalytic, kelvin, cH2, cH2S, pairFactor)`, `classRate(Catalytic, kelvin, siteRatio, direct, hydrogenation, termDirect, termHydrogenation)`, `saturationShare(Saturation, kelvin, fugacityPascal)`, `aromaticShare`, `saturationCapacity(carbon, hydrogen, molarMass)`; the law constants are K1's records |

Units: SI inside; the correlations' and the kernel's own units converted at the constants (Celsius at 273.15; 22.414 Nl/mol; Pa per MPa; the specific gravity over 999.016 as the law check takes it). `exp`, `pow`, `cbrt` through `DeterministicMath`. The package imports nothing from Minecraft or `runtime`.

## Results that moved

None: a new package; `SolverDiagnostics` gains three counters that nothing records yet.

## Tests (part 1)

New: `BedFixtureTest` (the fixture's `hydraulics`, `kernel` (rates and rows, 3 sets × 12 cuts), `sulfurTerms` (48 cases: the terms, the Arrhenius factor, the refractory class's rate through the bundled `desulfurisation_refractory` record), `saturation`'s `capacity` (12 cuts, formulas from `crackingSpecies`) and `equilibrium` (9 states through the bundled `saturation` record), at 1e-9; the Henry constants of every case's stated properties; the cuts' edges from the records; the kernel's carbon balance), `BedThermoTest`, `ReactorDesignTest`.

Runs (`affected.mjs select`, `--max-workers=4`; scratch in `tmp/k3-part1/`):

| Run | At | Since | Picked | Result |
|---|---|---|---|---|
| 1 | `d6bbd1356` | `3e8e7cc1b` (start) | `test` 757 of 816 classes (4828 tests; the `SolverDiagnostics` edit is loaded by nearly every class), `holdGates` 11 of 12 classes (15 result files) | `holdGates` green. `test`: 2 failed. `LanguageFilesTest.everyTranslationHasTheEnglishKeysAndArguments`: the batch's `en_us.json` keys wait for the translation commit (AGENTS.md: it fails until then; not this package's). `BedFixtureTest.theKernelsHydrogenClosesTheCarbon`: the test named the light products `nButane`; their record ids are `N-butane`, `N-pentane` |
| 2 | `f12b8101c` | `d6bbd1356` | `test` 6 classes (`BedFixtureTest`, `BedThermoTest`, `ReactorDesignTest`, `CatalystCatalogTest`, `CatalyticRecordTest`, `G3F12HydroprocessingRegionTest`) | green: `BedFixtureTest` 7 of 7, `BedThermoTest` 4, `ReactorDesignTest` 3 |

No `FULL` line in either run.

## Values taken here (mine, open to veto)

- The single-phase bed: Ergun's 150 and 1.75 (the textbook constants; no source in the plans). Gas alone: no liquid, wetting 1 (plan K3.4 states the wetting). Liquid alone: the void full, wetting 1. No flow: no gradient.
- Dissolved gases with no gas phase: the liquid holds all of it, moles over the liquid's volume (a mass balance; the plans name only the partial-pressure route).
- An aqueous phase in a bed flash is `Refused` (the bed's model has one liquid, the oil's).
- `standardDensity` counts the cuts alone (`petroleum_fraction`), mixed by volume; 0 with no cut. The plan names the cuts' standard densities; what other liquid components add is left out.
- The notice range has a top only (above 380 °C, a gravity above 0.97), as the plan states it; no lower bound.
- `ReactorDesign`: one distributor between each two zones (none above the first); a distributor with its quench off has capacity 0 and set 0; a flow set above its valve's capacity stands (the cycle bounds it and names `QUENCH_SHORT`); the outlet pressure above 0 and at most `EquipmentShape.MAX_OPERATING_PRESSURE` (P0's 20 MPa above ambient); thermowells measured down from the first zone's top, inside the zones' set span; a zone without catalyst holds 0 items.
- The kernel refuses `B` outside -2 to 1 (where a share would go negative: the law check's own check) and a negative `C`; the entry written as 1 less the others is the row's largest.
- `FixedBedThermo` (tests only): the law check's diesel bed's density and viscosity, gas heat capacities 29, 36, 38 J/(mol K), cuts 2.9 kJ/(kg K).

## Open items

1. **Part 2, for the main thread before it starts: the march against the fixture at 1e-9.** Section 4 asks the one-zone march cases (`sulfurPlug`, `nitrogenPlug`, `residueZone`, `bedCut`) and K3.12's `standingRun` at 1e-9, and K3.7 builds the march on `StiffMarch`. The law check's plug is its own fixed scheme: 400 equal steps, each a factor `exp(-k η τ/400)` with the hydrogen sulfide term from the step's start (`hds`), and `life` loops it per 20 h with slice states. An adaptive `StiffMarch` reaches the plug's exact solution, which differs from the 400-step product by its step error, far above 1e-9. Options: (a) the tests pin `BedKinetics`' rates by running the law check's fixed scheme in the test (or in a small pure `FixedPlug` beside `BedSolve`), at 1e-9, and `BedSolve`'s march is checked against the same cases at a stated band (its error against the 400-step scheme); (b) `BedSolve` marches the law check's fixed scheme itself (no `StiffMarch`); (c) the march cases at a band, not 1e-9. Recommended: (a), the plan's `StiffMarch` kept and the laws pinned exactly.
2. **Plan T8's example** (a 0.4 m pilot zone of 1 m holds one item) needs a bulk density of at least 796 kg/m³; the reference pellet's 685 kg/m³ gives 86 kg, no whole item. W1's pilot sizes may need a taller zone or the example a correction.
3. **Check 6's second bed**: the work plan's numbers to expect say 36.5 mbar/m and wetting 0.68; the fixture's case `hydraulics` holds, for its second bed (twelve times the first's fluxes), 120 mbar/m and wetting 1. The anchor test of part 2 takes its band from one of them: which?
4. **Saturation's capacity in part 2**: the cuts' `saturable_hydrogen` (K1, six digits) or the formula (`RateTerms.saturationCapacity`, the fixture's to 1e-9). The fixture tests the formula.
5. **Hydrocracking's rate curve**: Stangeland's eq. 4 with the support's `A`, or Mohanty's eq. 9 (the record's constant is Mohanty's at the 638 K cut). Both are built and pinned.
6. The code guide's map row for `science/reactor` is folded into the catalyst row, keeping the guide's README under 150 lines.
7. `CatalystDesign`'s 13-argument constructor is used by `ReactorDesignTest`; K2 keeps it, so the merge needs no change there.
