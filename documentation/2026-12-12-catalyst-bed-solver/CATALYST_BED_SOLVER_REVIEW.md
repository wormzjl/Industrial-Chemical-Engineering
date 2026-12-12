# Catalyst bed solver (K3): review

Package K3 of [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 4: `science/reactor`. Branch `claude/catalyst-bed-solver-7bd3b1`, cut from the batch branch `claude/happy-cori-ebbcfb` at `3e8e7cc1b`. Part 1 (this review's first section) holds the pieces that need no K2 class; part 2 follows K2's merge.

## Expected behaviour

A trickle bed takes oil and hydrogen down through one to four catalyst zones; a zone's catalyst is one bulk with one state of wear (the owner, 2026-12-12). At each point of the march, gas and liquid are at equilibrium (plan T12); every rate reads the dissolved hydrogen and hydrogen sulfide, which Korsten and Hoffmann's correlations give from the gas's partial pressures (plan T5). Pressure falls along the bed by Larachi's trickle-flow law; the catalyst is wetted by Al-Dahhan and Dudukovic's. A cracked cut gives lighter cuts and gas by Stangeland's kernel, each row summing to 1 so that mass closes. The reactor only simulates the setup the player made (the owner, 2026-12-12): no solve looks for a temperature, a flow or a size. Inert packing is not in the model: a zone's bed is the height its items fill (plan T14).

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

## What the code does (part 2)

Part 2 follows K2's merge (`ab3d85c93`) and the main thread's decisions on part 1's open items (thermowells by zone and depth; saturation's capacity from the records' `saturable_hydrogen`; Stangeland's eq. 4 in production, Mohanty's form in the tests only; the hydraulics anchor the fixture's two beds; `BedLife` loops `BedSolve`, no fixed plug or bed-mean state in `src/main`).

| Step | Commit | What |
|---|---|---|
| K3.5 | `403d4bce8`, `ae9641b4e` | `BedKinetics`: a class's first-order rate on K2's `Activity` and `PoreDiffusion` (intrinsic constant, effectiveness, the hydrogen term); its parameters in `Row`, `Row.of(Catalytic)` |
| K3.8, K3.9 | `403d4bce8`, `ae9641b4e`, `f9bca5bc7` | `BedStream`, `BedTable` (`Axis`, zones, conversions, cracks, notices `SOLUBILITY_EXTRAPOLATED`, `LOW_WETTING`, `EXCURSION`, `PRESSURE_DROP_HIGH`, `DRY_ZONE`), `BedCycle` (the table applied to what the account took: classes by carrier, cracking by the kernel's rows, quench bounded by the valve and the account, deposits, readings). The effluent is the worked stream, so a shortage never leaves a component below 0. `BedCycle.apply(Laws, conversions, cracks, inlet)` is the zone arithmetic `BedSolve` shares |
| K3.10 | `bdee17d83` | `BedBands`: when a table stands against the account's inlet |
| K3.12 | `ae9641b4e` | `BedLife`: the life's loop; per mark a solve on the slices' states, then `Wear.lay` on each slice; a zone is spent when no slice has an open pore volume. Its solve is a function (`BedSolve` in production, the plug in the tests) |
| K3.7 | `f9bca5bc7`, `51675bb55`, `712db2a06` | `BedSolve`, zone by zone: quench mixed in; an inlet PH flash; a zone without catalyst or items passes the flow through; hydraulics on the pellet's bed void; a dry zone gives `DRY_ZONE`, rates 0. Then a march per slice on `StiffMarch`: each sulfur and nitrogen class's extent `u = -ln(share left)` and each cut's cracking extent, marched as `ln(1 + u)` at 1e-4; each cut's saturation share. The temperature along the zone is the inlet's plus a slope on the heat released, the slope from a PH flash at the zone's half. Metals by `Wear.pass` at each slice's mean temperature. The outlet by `BedCycle.apply` and a PH flash: three flashes a zone. Coke counted against the oil's asphaltenes (`51675bb55`: the reference had read 0 asphaltenes). Counters `bedSolves`, `bedFlashes`, `bedMarchSteps` |
| activity | `7b072fff4` | The support's cracking activity (the main thread's law of 2026-12-12, CATALYST_COMPOSITION_PLAN.md 3.8): `CatalystSupport.Kernel` gains `activity`, `reference_share`, `share_power` (absent: 1, 0.2, 0), read by `CatalystJson`; `zeolite_y_alumina` r2 (1.35, 0.2, 0.29); `CatalystSupport.crackingActivity(design)`; `BedSolve.Catalysts.crackingActivity` per zone multiplies each cut's cracking rate. The acid-site count does not enter the rate |
| mass | `7b072fff4` | A zone's catalyst counted by mass, on the owner's word of 2026-12-12 (`science/reactor` knows no item; the owner then said only whole 100 kg items are loaded and the rest of a zone's height is inert, which is the loading's matter): `Zone(height, catalyst, catalystKilograms)`; `checked(design, catalog)` refuses a negative or non-finite mass, a mass with no catalyst and a mass above the zone's volume at the pellet's bulk density (1e-9 relative); `capacityKilograms`, `filledHeight(kg, ...)`; `ITEM_KILOGRAMS` leaves the package. Every test keeps the mass its item count gave (20 items: 2000 kg): no number moved |
| liquid share, series cracking | `7b072fff4` | The main thread's ruling B: a class, a cut's saturation and its cracking react on the carrier's liquid share at the half-way flash (the catalyst sees the liquid's concentration; the class re-equilibrates at each flash). Series cracking: the march carries each cut's mass cracked over the zone's cut flow, and a cut's mass present is its inlet's, less what cracked, plus what heavier cuts gave it (`available`, `given`); the table's extent for a cut is the share cracked of what reached it, and `BedCycle` cracks the heaviest cut first, so at the table's own inlet the cycle gives the march's masses. Before, each cut cracked only its inlet mass in a zone: the defect behind Mohanty's miss (the law check's own code, cracking only what entered the pass, gives diesel 62.7 against its 45.6 wt% at 60 % per pass) |
| probe | `7b072fff4` | `BedSolve.HalfProbe`, `ProbeClass`, `PROBE` (a per-thread hook, null in the game): the half-zone state for the tests' factor split. A measurement probe: it leaves `src/main` before the merge (the split moves to a test-side recomputation or is dropped) |
| one state | `47a02ca9d` | A zone's catalyst is one bulk with one `CatalystState` (the owner, 2026-12-12: "keep a bed section as bulk when doing simulation, don't make it too complex"). `BedSolve.Inputs.states` is one state per zone; the march runs from the zone's top to its bottom on that one `Activity`, in two halves around the half-way flash; the metals and asphaltenes by one `Wear.pass` at the zone's mean temperature, Simpson's on the march's three states `(inlet + 4 half + outlet) / 6`; a thermowell reads straight lines between the three. `BedTable.Zone` holds `halfKelvin` and the metals laid per kg of feed (`depositPerKilogram`), with `meanKelvin()`; `BedCycle`'s deposits are per zone; `BedLife.run(pellets, states, ...)` one state per zone, a zone spent when its state has no open pore volume, the top zone's metal and mouth pore; `BedBands` on a zone's activity (2 %). `BedHydraulics` takes the pellet's bed void: every deposit lies inside the pellets, so nothing narrows the void between them (the plan's "void less the deposits" was wrong, the main thread's ruling (a)); the solve never subtracted anything, so the fixture's hydraulics cases do not move. `FixedPlug`'s states come from the fixture's `slices` (1, the records branch's regeneration). Removed: the slice count, `sliceKelvin`, `depositShares[slice][class]`, `boundaryKelvin`, `zoneSlices`, per-slice activity in `Reference` and `BedBands.Now`, the slice argument of `BedSolvePlugTest.solve` and the anchors' four fresh slices. The per-slice against bed-mean ask of part 2 fell away: the solve and the harness now hold the same one state. A test-only quarter-point probe (`BedSolve.QUARTERS`, null in the game) marches each half as two quarters for the check below; it leaves `src/main` with `PROBE` |
| march readings | `ac121288e`, `3199a3da4` | The main thread's ruling after the three-point reading missed by 11.7 K at a quarter of the adiabatic diesel (630.6 against the march's 642.3 K; the rise is front-loaded): a thermowell reads the march's own temperature at its catalyst fraction, between the two accepted steps that bracket it (no stop, no restart), each half scaled so its ends meet the flashes, `T_start + (T_march − T_start)(T_flash,end − T_start)/(T_march,end − T_start)`; the zone's mean temperature is the integral of the march's over the catalyst, scaled the same way (the wear pass, before the outlet flash, takes the second half as marched); the coke's level reads the mean dissolved hydrogen over the zone (it read the outlet's, the zone's lowest: `BedLifeSolveTest` missed its 2 % band at 100 h, coke 0.2025 against 0.1979). `StiffMarch` gains an observer of accepted steps (an overload; the old call unchanged, `CrackingPlug` unmoved). `BedTable.Zone.meanKelvin` kept. The straight lines between three points leave the code |
| columns | `aa9055bbb` | The owner's word on the reactor's memory, in the main thread's form: a zone's conversions and cracks as `BedTable.Entries` (a bit per record and component, one `double[]` in the cycle's order, one solve temperature), no object per entry; the quench price one number (it was uniform per mole); `Reference` with primitive quench flows and a component mask over the shared axis's names; `ReactorDesign.Sets` quench a `double[]`; the kernel rows and each cut's hydrogen per kg cracked shared per catalyst kernel and package cuts, and the `Axis` per component and tag set (`BedShared`, 64 entries each, least recently used out). The conservation test's random table is drawn in the columns (one temperature and kernel a zone, one metal extent a record). `BedMemoryTest` pins what a four-zone reactor keeps. Every other reference is to stay bit-equal: the `BITS` lines of the baseline run and of this one compare |
| axis | `712db2a06` | `BedTable.Axis.cutIndices` and `kernelIndex`: the kernel's cuts wherever they stand in the component list; `EngineBedThermo.axis(tags)` the bed's axis on the engine's own order (the engine puts the light gases first). `BedSolve.Cuts.of` and `BedCycle.crack` map the kernel's entries through it |

## Results that moved

Outside the package: `science/math/StiffMarch` gains an overload with an observer of accepted steps (`ac121288e`; the old call is the same code with no observer, so `CrackingPlug` and every other caller do not move; accepted by the main thread). `zeolite_y_alumina` r1 to r2 (its cracking activity 1 to 1.35 × (share / 0.2)^0.29; nothing outside the bed reads it). The liquid share (B) moves the engine anchors (isothermal, sulfur left): diesel 21.6 / 3.96 / 0.38 to 38.6 / 11.3 / 2.5 mg/kg at 335 / 345 / 355 °C, pilot 3366 / 237 to 3435 / 288 mg/kg; the all-liquid tests (`BedSolvePlugTest`, `BedLifeSolveTest`) do not move. Series cracking moves only cracking, which no test had before part 2's Mohanty case. The zone by mass moves nothing. `SolverDiagnostics` gains three counters that only `BedSolve` records. Inside, in part 2: the march's tolerance moved from 1e-5 on `u` to 1e-4 on `ln(1 + u)` (`712db2a06`); `BedSolvePlugTest`'s bands moved by at most 1e-4 (bedCut's sulfur ratio 0.9789 to 0.9788, its 100-times-the-gas ratio 1.000087 to 1.000025).

## Tests (part 1)

New: `BedFixtureTest` (the fixture's `hydraulics`, `kernel` (rates and rows, 3 sets × 12 cuts), `sulfurTerms` (48 cases: the terms, the Arrhenius factor, the refractory class's rate through the bundled `desulfurisation_refractory` record), `saturation`'s `capacity` (12 cuts, formulas from `crackingSpecies`) and `equilibrium` (9 states through the bundled `saturation` record), at 1e-9; the Henry constants of every case's stated properties; the cuts' edges from the records; the kernel's carbon balance), `BedThermoTest`, `ReactorDesignTest`.

Runs (`affected.mjs select`, `--max-workers=4`; scratch in `tmp/k3-part1/`):

| Run | At | Since | Picked | Result |
|---|---|---|---|---|
| 1 | `d6bbd1356` | `3e8e7cc1b` (start) | `test` 757 of 816 classes (4828 tests; the `SolverDiagnostics` edit is loaded by nearly every class), `holdGates` 11 of 12 classes (15 result files) | `holdGates` green. `test`: 2 failed. `LanguageFilesTest.everyTranslationHasTheEnglishKeysAndArguments`: the batch's `en_us.json` keys wait for the translation commit (AGENTS.md: it fails until then; not this package's). `BedFixtureTest.theKernelsHydrogenClosesTheCarbon`: the test named the light products `nButane`; their record ids are `N-butane`, `N-pentane` |
| 2 | `f12b8101c` | `d6bbd1356` | `test` 6 classes (`BedFixtureTest`, `BedThermoTest`, `ReactorDesignTest`, `CatalystCatalogTest`, `CatalyticRecordTest`, `G3F12HydroprocessingRegionTest`) | green: `BedFixtureTest` 7 of 7, `BedThermoTest` 4, `ReactorDesignTest` 3 |

No `FULL` line in either run.

## Tests (part 2)

| Class | What | Band (measured) |
|---|---|---|
| `FixedPlug`, `FixedPlugTest` | The law check's own fixed scheme in the test sources: `sulfurPlug`, `nitrogenPlug` (2), `bedCut`, `residueZone`, `standingRun`'s seven marks through `BedLife`, saturation's plugs | 1e-9 (capacity and hydrogen 1e-5, from the records' six digits) |
| `BedSolvePlugTest` | `BedSolve` on `IsothermalBedThermo`, one zone, against the plug | sulfur in `-ln(1-x)`: +1.8 % (sulfurPlug), -2.1 % (bedCut), band 3 %; at 100 times the gas: 3e-4, band 1e-3; nitrogen -0.2 and -0.3 %, band 0.5 %. Cause: the solve's gas phase (hydrogen falls as it is consumed; the hydrogen sulfide's share counts the inert butane), the plug's pressure is hydrogen alone. A table the solve made closes in `BedCycle` (mass, components, tags, energy at 1e-12) and the cycle at its inlet removes the solve's sulfur at 1e-9 |
| `BedLifeSolveTest` | `BedLife` + `BedSolve` against the harness's `standingRun` to 2000 h, at the law check's wetting | metals, nickel, vanadium, asphaltenes, site activity, metal mean and top, coke, mouth pore: band 2 % (coke +0.9 to +1.4 %, the rest within 0.6 %). Sulfur in `-ln(1-x)`: -1.5 % to 0, band 3 %. Nitrogen: -3.9 % to -2.1 %, band 5 %. Cause: per-slice states in the solve against the bed-mean state in the harness, and the falling hydrogen |
| `BedSolveAnchorsTest` | On `EngineBedThermo` (held isothermal for the sulfur and cracking anchors). Bands on the extent `ln(S in / S out)`, against the law check's own numbers today and the read. Diesel, chelated catalyst, 6 MPa, space velocity 1.67: extent 5.484 / 6.717 / 8.228 at 335 / 345 / 355 °C, the law check's 6.085 / 7.620 / 9.628 (-9.9, -11.9, -14.5 %; its check 2 now prints 21, 5, 1 mg/kg, the plan's 17, 4, 0 are older), the plant's read band 6.50 to 7.06 (8 to 14 mg/kg): 345 °C inside, 335 and 355 °C 16 % beyond its edges; bands 20 % and 20 %. Pilot, reference catalyst, 370 °C, 10 MPa: extent 1.762 and 4.242 at 4.58 and 0.85, the law check's 1.673 and 3.973 (+5.3, +6.8 %; its pilot prints 3753 and 376 mg/kg today, the plan's 3600 and 450 are older), the paper's 1.609 and 3.689 (+9.5, +15.0 %); bands 10 % and 20 %. The factor split (below). Mohanty like with like (below). The adiabatic diesel rises 57 to 64 K. Hydraulics: no band (see Open items). 3 flashes a zone; under 400 steps a zone (42 to 243) | see the left |
| `CrackingActivityTest` | Zeolite Y 1.35 at a fifth of the support; at the hydrocracking record's 88.3 kJ/mol, shares 0.2, 0.5, 0.7 reach one conversion at 390, 379.2, 375.3 °C (read 390, 379.5, 375, US 7,192,900); silica-alumina 1, gamma alumina 0; a zeolite support without its block refused | 1 K |
| `ReactorDesignTest` (mass) | The bed's height follows the mass: 86 kg of the reference catalyst in a 0.4 m vessel make a bed 1 m high (a test of the law, not a loading: only whole 100 kg items are loaded, the owner); a mass above the zone's capacity is refused | 1e-12 |
| `BedBandsTest`, `BedCycleShortageTest`, `BedCycleConservationTest` | The bands; a quench or hydrogen shortage; conservation on random tables | 1e-12 |

**The factor split** (the main thread's request): the engine case's half-zone state (`BedSolve.HalfProbe`) beside the law check's plug at half the catalyst, the extent after each swap from the law check's value to the code's.

| Factor on the extent | Diesel 345 °C | Pilot at 0.85 | Values (code / law check) |
|---|---|---|---|
| sites | 1.000 | 1.000 | fresh, both |
| dissolved hydrogen | 1.004 | 1.012 | diesel 285 / 282 mol/m³ (5.56 / 5.00 MPa of hydrogen: no inert in the code's gas), pilot 574 / 551 |
| hydrogen sulfide and its term | 1.027 | 0.983 | diesel 3.43 / 3.94 mol/m³, pilot 5.05 / 4.55 |
| wetting | 0.843 | 0.967 | diesel 0.789 / 1 (check 2 is fully wetted), pilot 0.237 / 0.250 |
| viscosity (effectiveness) | 0.994 | 1.029 | diesel 2.07e-4 / 1.72e-4 Pa s, pilot 3.10e-4 / 4.05e-4 |
| the carriers' liquid share | 0.873 | 0.957 | diesel 72 % of the oil liquid, pilot 89 % |
| the liquid's mass flow (residence) | 1.250 | 1.077 | |
| the liquid's density | 0.939 | 1.049 | diesel 625 / 683 kg/m³, pilot 773 / 720 |
| product, the code's half-zone estimate over the law check's | 0.886 | 1.068 | |
| unexplained (the solve over its estimate, against the plug over its own) | 0.994 | 0.999 | asserted within 2 % |

**Mohanty like with like.** (a) The code on an all-liquid isothermal thermo, silica-alumina's kernel (the code has only Stangeland's form), recycle to extinction above pc07, 65.7 % per pass: diesel 56.31, jet fuel 34.67, naphtha 7.37, butanes 1.64 wt%; the law check's `crack()` on the same set at 65.7 %: 56.31, 34.67, 7.37, 1.64 (band 0.1 wt%). (b) The same on the engine, 380 °C and 15 MPa held: 60.37, 32.14, 6.15, 1.34 wt% at 66.1 % per pass (the lighter cuts' vapour share cracks less), pinned at 0.05 wt%. The named difference to the plant (50.5, 29.4, 15.8, 4.5 wt%): the silica-alumina kernel is fitted to a distillate-selective catalyst (US 4,419,271), and Mohanty's catalyst's kind is not printed; with his printed set (B 0.7, Mohanty's form) the law check meets the plant within 5 wt% at 60 % per pass. No band to the plant.

Runs (part 2; `select --since`, `--max-workers=4`, `LanguageFilesTest` and `UnitTextTest` left out):

| Run | Since | Picked | Result |
|---|---|---|---|
| 3 | at `403d4bce8` | 784 `test`, 15 `holdGates`, 84 `columnGates`, 13 `equipmentGates` files | green |
| 4 | `403d4bce8` | 34 | 1 failure: the shortage bound's last 1e-12 (fixed in the test) |
| 5 | `bdee17d83` | 35 | `BedCycleShortageTest`: the effluent re-summed below 0 (fixed: the effluent is the worked stream) |
| 6 to 8 | `ae9641b4e` | 40 | green |
| 9 | `f9bca5bc7` | 41 | green |
| 10 | `51675bb55` | 42 (`test` 38 of 826 classes; no gate class) | green |
| — | — | `BedSolvePlugTest` alone after `a8e3ca319` (test only) | green, 4 of 4 |

One state per zone (`47a02ca9d`, on the records branch's fixture: free vanadium 3.4269e-2 to 7.5624e-2, nickel's factor 0.06467 to 0.03369, `slices` 1): the all-liquid tests and the engine anchors move with the zone's one state and the metals' constants; the numbers are in the section "One state per zone" below.

No `FULL` line.

## One state per zone

The owner's word (2026-12-12): a bed section is one bulk in the simulation. What it costs: the metals' profile down a zone (the top no longer takes the metals first; `BedLife.Row` reads the top zone's metal and mouth pore), and the temperature between the march's three states.

The three-point reading (straight lines between inlet, half-way and outlet) missed the 3 K bound on the adiabatic diesel at 335 °C: 630.6 K at a quarter of the catalyst against the march's 642.3 K (−11.7 K), 658.7 against 659.5 at three quarters; the rise is front-loaded (34 of its 56 K in the first quarter). It left the code (the main thread's ruling, row "march readings").

The march readings, on the baseline run at `3199a3da4` (`BedSolveAnchorsTest.theDieselsSulfurAtThreeTemperatures`; the reference a flash at the well's depth on the extents marched so far, as the half-way flash is made; bound 3 K):

| Inlet | Depth | Well | Flash there | Difference |
|---|---|---|---|---|
| 335 °C | 0.25 | 639.41 K | 639.69 K | −0.27 K |
| 335 °C | 0.75 | 659.28 K | 659.30 K | −0.02 K |
| 355 °C | 0.25 | 660.14 K | 660.38 K | −0.24 K |
| 355 °C | 0.75 | 675.15 K | 675.16 K | −0.01 K |

The well at half-way reads the half-way flash (653.04 and 671.33 K). The zone's mean over the catalyst: 648.30 K at 335 °C (Simpson's on three points gave 647.44), 666.59 at 355 °C.

Results that moved with the march readings (`ac121288e`; old: the run at `47a02ca9d`, with Simpson's mean and the outlet's hydrogen), `BedLifeSolveTest`, solve against the harness at 100 h (bound 2 % on the wear's columns, 3 and 5 % on sulfur's and nitrogen's extents): coke 0.20255 to 0.20059 (harness 0.19791: +2.35 % to +1.36 %), sites 0.56152 to 0.56549 (0.57093), metals 0.45431 to 0.45532 (0.45669), sulfur 0.43532 to 0.43688 (0.44154), nitrogen 0.24776 to 0.24922 (0.25771). At 2000 h: coke 0.20932 (0.20771, +0.78 %), sites 0.22337 (0.22485), metals 0.36318 (0.36388). The coke's level at the mean dissolved hydrogen meets the band, so the level's hydrogen factor was not needed. The isothermal anchors, the pilot, Mohanty and the plug tests do not move (their wear does not enter their readings; isothermal means are the inlet's).

## Memory a reactor holds

The owner (2026-12-12): "try minimize the reactor ram footprint, there will be a lot of reactors in a single world"; read as about 1,000 loaded reactors in one world. Counted from the code at `47a02ca9d` (fields and array lengths; no heap dump), for one four-zone reactor on the refinery package: 52 components (12 of them the crude's cuts), 38 tags, every sulfur and nitrogen class on every cut. Sizes on a 64-bit JVM with compressed references: a header of 12 B, a reference 4 B, objects rounded to 8 B, an array 16 B plus its items. No reactor block exists yet, so "held between two updates" is what the plan keeps: the facts, the zones' states, the table the cycle applies until the bands ask a solve, and the outlet stream.

**Per reactor today, about 49 kB** (49 MB for 1,000):

| Item | Count | Bytes | Reader |
|---|---|---|---|
| `BedTable.Conversion` objects | 120 a zone (6 sulfur and nitrogen records × 12 cuts, 12 saturations, 3 metal and asphaltene records × 12 cuts), 64 B each, and their list | 8.2 k a zone | `BedCycle.zone` every cycle: extent, temperature, activation, hydrogen, target |
| `StangelandKernel.Row` in each `Crack` | 12 a zone, about 176 B each | 2.1 k a zone | `BedCycle.crack` every cycle |
| `BedTable.Crack` objects | 12 a zone, 56 B each | 0.7 k a zone | `BedCycle.crack` |
| `Quench.price` | 52 doubles, zones 2 to 4 | 0.43 k a zone | `BedCycle`: the quench's enthalpy; every entry is the same number (the price is uniform per mole) |
| a zone's scalars, wells, deposits | about 15 doubles | 0.2 k a zone | the cycle's readings, `BedLife`, the GUI |
| `Axis` | 52 names, 52 molar masses, 52 flags, 38 tags, 38 masses, 38 parents | 1.4 k | everything; the same for every reactor on the package |
| `Reference` | 52 feed shares, a `Set<String>` of 52, a boxed `List<Double>` of quench flows, 4 activities | 1.1 k | `BedBands` |
| `CatalystState` | 8 doubles a zone | 0.3 k | the life step |
| `ReactorDesign` | facts; `Sets.quench` a boxed `List<Double>` | about 0.3 k | the solve |

Beside the aim: **the outlet `BedStream` is 17 kB**: `moles[52]` and `tags[38][52]`, dense, where only the 12 cuts carry tags (38 × 12 would be 3.7 kB). It is the stream the network takes; its form is the network's matter, not this package's alone.

**(a) Shared by every reactor**, one instance by reference: the reaction records (already: `List.copyOf` copies references), the catalog and pellet data, the `Axis` of a component set (today built per thermo; to be one per package and tag set), the class layout (which record rides which carrier), each record's activation energy, and the kernel rows and each cut's hydrogen per kg cracked (they depend only on the catalyst design's kernel and the package's cuts: one per design and package, today rebuilt in every solve and kept in every table).

**Built** (`aa9055bbb`), the main thread's decisions: the columns, the shared axis and kernel rows; not `float` and not one hydrogen per record (each moves results). Counted by `BedMemoryTest` (run at `241a448df`): a four-zone reactor on the plug's axis (17 components, 12 cuts, 11 catalytic records, the `bedCut` feed) keeps 230 numbers in 20 arrays and 13 objects, **about 2.4 kB** beside its outlet stream. On the refinery package's 52 components the most a zone can hold is 171 values (every class on every cut, every saturation and crack), a 13-long mask and its scalars: about 7.7 kB a four-zone reactor, over the 6.9 kB counted above by the carrier bits the cycle's exact order needs. The test pins the form, not a number of the feed: a zone keeps its 8 scalars, its wells, its 4 deposits and its entries (the mask of a bit per record and component, the values, one solve temperature) and nothing else; its values at most an entry per record and cut; the reference its 6 scalars, the feed's shares, the quench flows, the zones' activities and a component mask; every component a primitive, a primitive array or a shared reference (`kernel`, `names`); the four states 8 numbers each; and at most 8 kB.

**Bit-equal**: the 26 `BITS` lines (every solve of `BedSolveAnchorsTest` and `BedSolvePlugTest`, the Mohanty recycles' effluents, the life's rows) of the run at `aa9055bbb` equal the baseline's at `3199a3da4` to the bit; the rerun after `ReactorDesign.Sets`' equality (`bc989283f`, 40 classes) prints the same. The conservation test's random table is drawn in the columns now (one solve temperature and kernel a zone, one metal extent a record, the quench at one price), so its draws are new; its closures hold at 1e-12.

**The outlet `BedStream` stays as it is**: the main thread asked for its tags over the 12 cuts only, but the tags' own records name other carriers (the accounts ride water, the cuts and any compound; the salts ride the water), so a cut-only grid would drop mass. A grid per tag over its own carriers (most tags on the 12 cuts, the accounts on every component) would hold about 8 kB in place of 16; it touches every `tags[t][c]` in `BedCycle` and the network's conversion of its stream: an open item.

**(b) Per engine thread**: everything the solve and the cycle allocate (the march's state and field arrays, `Klass`, `Saturable`, `Crackable` lists, `Half`, the flashes' work, `BedCycle`'s `Work` and its stream copies of 17 kB each). Today they are allocated per call and become garbage: none is held by a reactor, a zone or a table, and there is no `ThreadLocal` in `science/reactor` or `science/catalyst` but the two static test probes (null in the game; they leave before the merge). The proposal: one `BedWorkspace` a thread, made by the engine worker and passed as an argument to `BedSolve.solve` and `BedCycle.run`, never a per-instance `ThreadLocal`. This cuts allocation, not what a reactor holds.

**(c) Per reactor, the proposal** (the main thread's rule, open to the owner's veto). The table cannot be dropped: the cycle applies it every cycle, and recomputing it in the march is a solve (three flashes and a few hundred march steps) every 5 s per reactor, the cost the table exists to avoid. It can be held as columns: a zone's entry one `double[]` over the shared class layout, with no per-entry object:

- each class's extent and hydrogen per unit (72 + 72; the hydrogen is the solved route share's, it varies by carrier);
- each cut's saturation target (12), the metals' three extents and the asphaltenes' one (one number each over every carrier: the code writes the same extent on each);
- each cut's cracking extent (12);
- the zone's solve temperature (one: every entry of a zone carries the same mean), the quench price (one: it is uniform per mole), the three temperatures, heat, pressure drop, wetting, the 4 deposits, the wells (2 typical).

That is about 186 doubles, 1.5 kB a zone, 6.0 kB for four; with the reference as 65 doubles and a component mask, and the four states, **about 6.9 kB**, from 49. No result moves: every number kept is the one the cycle reads today.

Over the 4 kB aim by about 2.9 kB (6.0 kB for the zones, 0.5 for the reference, 0.3 for the states), all of it the class columns the cycle reads every cycle. Two ways under it, each a result that moves, for the owner:

1. The 172 class and cut columns in `float`: about 4.1 kB. The cycle's arithmetic stays in doubles, so conservation stays exact; the conversions move by the rounding of `k τ`, about 6e-8 relative.
2. One hydrogen per record and zone in place of one per class (6 in place of 72): about 4.7 kB; with (1) as well, about 3.0 kB. It moves the hydrogen taken by the spread of the route share between cuts, not yet measured.

The gate, after the form is chosen: a test that counts the doubles of a zone's entry and of a reactor's kept result on the heavy feed and pins them, so a later per-lump array fails it.

## Values taken here (mine, open to veto)

- The single-phase bed: Ergun's 150 and 1.75 (the textbook constants; no source in the plans). Gas alone: no liquid, wetting 1 (plan K3.4 states the wetting). Liquid alone: the void full, wetting 1. No flow: no gradient.
- Dissolved gases with no gas phase: the liquid holds all of it, moles over the liquid's volume (a mass balance; the plans name only the partial-pressure route).
- An aqueous phase in a bed flash is `Refused` (the bed's model has one liquid, the oil's).
- `standardDensity` counts the cuts alone (`petroleum_fraction`), mixed by volume; 0 with no cut. The plan names the cuts' standard densities; what other liquid components add is left out.
- The notice range has a top only (above 380 °C, a gravity above 0.97), as the plan states it; no lower bound.
- `ReactorDesign`: one distributor between each two zones (none above the first); a distributor with its quench off has capacity 0 and set 0; a flow set above its valve's capacity stands (the cycle bounds it and names `QUENCH_SHORT`); the outlet pressure above 0 and at most `EquipmentShape.MAX_OPERATING_PRESSURE` (P0's 20 MPa above ambient); thermowells measured down from the first zone's top, inside the zones' set span; a zone without catalyst holds 0 items.
- The kernel refuses `B` outside -2 to 1 (where a share would go negative: the law check's own check) and a negative `C`; the entry written as 1 less the others is the row's largest.
- `FixedBedThermo` (tests only): the law check's diesel bed's density and viscosity, gas heat capacities 29, 36, 38 J/(mol K), cuts 2.9 kJ/(kg K).

- Part 2, `BedSolve`: the flashes at the outlet pressure set (the bed's pressure drop left out of the flashes); a quench priced uniformly per mole (its enthalpy over its moles); the heat capacity's estimate where the thermo gives none, 29.3 J/(mol K) for the gases and 2800 J/(kg K) for the rest; `PRESSURE_DROP_HIGH` when the cumulative drop passes the zone's pellet's crush strength; `EXCURSION` 100 K above the pellet's limit stops the march; a thermowell below a zone's bed reads the zone's outlet; `LOW_WETTING` under 0.8; the march's tolerance 1e-4 on `ln(1 + u)`.
- One state per zone: the wear's pass takes Simpson's mean with the march's own outlet temperature (the outlet flash comes after the extents, which need the pass's metals); the table's `meanKelvin()` takes the outlet flash. The half-way flash's extents are solved at the mean of the inlet and the march's half-way temperature; the zone's at the wear pass's mean.
- Part 2, saturation and cracking: saturation's target share read from the equilibrium at the march point's hydrogen fugacity; saturation and cracking scaled by the zone's site activity and wetting, as the classes are. Cracking's acid function is 1 (a kernel present: the record's rate), pending the main thread's answer on scaling by the support's acid sites.
- Part 2: the space velocity's basis is the feed's real standard density, not `999 sg`.
- Part 2, tests: `IsothermalBedThermo` (fixed temperature and properties, cuts liquid, the rest gas, heat capacity infinite); an inert butane gives the plug's hydrogen partial pressure.

## Open items

Part 1's items 1, 3, 4 and 5 are settled by the main thread's decisions (the plug harness at 1e-9 and the solve at a band; the fixture's two beds; the records' capacity; Stangeland's eq. 4). Open:

1. **The half-zone probe** (`BedSolve.HalfProbe`, `PROBE`) is a measurement hook in `src/main`; it leaves before the merge (the split then recomputes from public pieces in the test, or the split test goes).
2. **Hydraulics on the engine**: no band. The engine vaporises a quarter to a third of the diesel, so the long bed carries 2.86 kg/(m² s) of liquid and 2.25 of gas (16.6 kg/m³) where the law check takes 4.84 and 0.30 (7.0 kg/m³): 178.5 against 120.3 mbar/m; the short bed 28.5 against 23.7. `BedFixtureTest` proves the law at the law check's own inputs.
3. **The plan's numbers to expect are older than the law check**: diesel 17 / 4 / 0 (now 21 / 5 / 1 mg/kg), pilot 3600 / 450 (now 3753 / 376), check 6's second bed 36.5 mbar/m (the fixture 120.3).
4. **Cracking's activity, not modelled**: the metals covering the acid support (Kobayashi: 0.80 and 0.59 of the rate at 1.4 and 3.3 times the metal; the oxide's dilution alone gives 0.96 and 0.79), and the zeolite's unit cell (no single trend read).
5. Vapour-phase hydrotreating (a class's vapour share does not react; a dry zone's rates are 0 with `DRY_ZONE`).
6. The code guide's map row for `science/reactor` is folded into the catalyst row, keeping the guide's README under 150 lines.
7. **For the owner, not built**: a crust on the bed's top or deposits between the pellets that raise the pressure drop over a run (scale, iron, fines; coke between pellets once the pores close). Every deposit the model lays is inside the pellets, so the pressure drop moves only with the flows and properties.
8. **One workspace a thread** (`BedWorkspace`, made by the engine worker and passed in; never a per-instance `ThreadLocal`): it cuts allocation, not what a reactor holds. Not now (the main thread).
9. **For W2, where the reactor's kept stream is decided: the outlet stream's tags over each tag's own carriers** (the tags ride water, the cuts and other compounds; a per-tag carrier set holds about 8 kB in place of 16 a reactor, exact, but touches the cycle and the network's stream conversion): see "Memory a reactor holds".
