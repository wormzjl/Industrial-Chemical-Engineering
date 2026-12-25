# Amine absorption plan

Batch `2026-12-25-amine-absorption`. Revision 1, 2026-12-25. Sections marked **open** wait for a check that is running;
no package that rests on one starts before it is closed.

## 1. What is built

A refinery amine unit and its neighbours, with the equipment a player already has wherever it exists:

| Piece | Form |
|---|---|
| Absorption column | New. Lean solvent in at the top tray, gas in under the bottom tray, no condenser, no reboiler. Sieve trays. Hydrogen sulfide and carbon dioxide leave the gas by a rate law per tray; everything else is at equilibrium |
| Amine regenerator | The distillation column in aqueous service: rich amine fed near the top, a kettle reboiler, a partial condenser whose water is all refluxed, the wet acid gas as the only overhead product |
| Sour water stripper | The same column: sour water on tray 1 or 2, reboiler duty or live steam, ammonia and hydrogen sulfide overhead |
| Lean and rich exchanger, coolers, pumps, flash drum, filter, tank | Existing equipment; the fluid network carries the loaded solvent |
| Solvents | MEA, DEA and MDEA as compounds; six bound-gas compounds (section 2, D2) |
| Amine loss and corrosion | Vapour loss from the phase equilibrium, thermal degradation and heat stable salts as contents of the solvent, a corrosion law on the walls (**open**, section 3, M6) |
| Reaction test world | In each hydroprocessing unit an absorber ahead of the placeholder purifier (the purifier stays); one regeneration unit for the three; a sour water stripper on the units' sour water |

Not in this batch: a pressure swing unit, a Claus unit, packing, amine blends, foaming.

## 2. Decisions

**D1. The equilibrium law** is Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993:
ten solute species (amine, protonated amine, carbamate, CO2, bicarbonate, carbonate, H2S, bisulfide, H⁺, OH⁻; sulfide left
out, its constant is below 1e-13), mass action with extended Debye-Hückel activity coefficients and eight interaction
parameters per amine. It is solved as the existing `Speciation.solve` is: a bisection on pH with the amine and carbon
balances in closed form, the activity coefficients by repeated passes. It lives outside the kernel (owner, 2026-11-16,
"Level 1: speciation"). Reference implementation: `tools/amine-absorption/dm-law.mjs`.

- Table I of the paper is on a kmol basis. Its amine rows are the acid constants of the protonated amines
  (pKa at 25 °C: MEA 9.50, DEA 8.88, MDEA 8.52). Against Edwards 1978 at 25 and 100 °C the carbonic, bicarbonate and
  sulfide constants and the two Henry constants stand at ratios of 0.73 to 1.06.
- The law's own heats of absorption (from d ln p / d(1/T) at 30 wt% MEA, 40 °C): CO2 −84 to −87 kJ/mol up to a loading
  of 0.4, H2S −47 to −49. MDEA 50 wt%: CO2 −46, H2S −31 to −33 at 40 °C; its amine constant has no 1/T term and is
  stated for 25 to 60 °C, so its heats at 120 °C (−72 to −76) are an extrapolation.
- **Open (M2):** the law against measured loadings. The 50 wt% MDEA curve flattens between loadings of 0.2 and 0.8
  (13 to 47 kPa of CO2 at 40 °C), which the 23 wt% curve does not; the paper dropped a quarter of the 4.28 M points
  it had. If the measured points confirm a misfit, the parameters of MDEA are refitted here on the open data with the
  paper's objective, and the refit is stated with its points.
- The paper prints no ion size for a protonated amine; the script takes the carbamate's (4.5 Å MEA, 6.0 Å DEA and MDEA).

**D2. The bound gas in the fluid network** is a compound: one per amine and gas, one mole of amine and one of gas each,
non-volatile, in the aqueous liquid. A tag has no mass, and at a loading of 0.5 the bound gas with its protonated amine
is about a quarter of a 30 wt% MEA solution. Pipes, pumps, exchangers and drums carry it as any liquid compound; it does
not flash. The compound's enthalpy stands below its amine and its gas by the heat of absorption, so the heat travels with
the stream and no site books it separately. **Open (M1):** the kernel measurement (thread `amine-kernel`): one aqueous
liquid, none of it in vapour or oil, the measured densities and heat capacities. If no record passes, the fallback is
electrolyte terms in the kernel, and that goes to the owner before any work.

**D3. A column solves on apparent components**: water, amine, total CO2, total H2S (sour water: total ammonia), and the
light gases. A chemistry property model on the column's thermo boundary gives, for a liquid, the fugacity of each weak
electrolyte from the law, the fugacity of water, amine and the inert gases from the cubic on the molecular liquid, and
the enthalpy as the network's own enthalpy of that liquid with its bound compounds. At a column's ports bound compounds
become apparent moles and back; the same enthalpy function on both sides makes the column's and the network's energy
books one.

**D4. The regenerator and the sour water stripper run on the distillation column (V3)**, changed in five places
(analysis of 2026-12-25 with code sites: section 5):

| # | Change | Why |
|---|---|---|
| C1 | The column's property model becomes an interface with one factory | Eleven classes are typed to the PR78 class; the residual, the Jacobian (finite differences where a model has no derivatives) and the audit already go through the narrow interface |
| C2 | The chemistry property model | D3; its own TP flash, because the feed flash uses Wilson K and the cubic's stability test |
| C3 | A total reflux specification | Today the ratio is reflux over liquid distillate; all water refluxed is a ratio of infinity, which the input, the seed and the stream table refuse |
| C4 | A seed and a continuation for aqueous service | The classical seed starts every tray at the feed's loading and the sump near the feed's temperature; the pressure rise rung anchors at 200 kPa |
| C5 | More than one process feed | Live steam into a column whose liquid is water is a feed of water vapour at the sump; the steam row is refused with water on the axis |
| C6 | The plant and the sheet in aqueous service | Water forced onto the axis, bound compounds and ion tags to apparent moles and back, the overhead's readings, the assembly's slots (no water boot, no distillate valve), a foaming factor on the flood limit |

Crude columns stay bit-identical through every one of them (section 5, "Exact results").

**D5. The absorber is the same solver core with its own driver**: the residual, the ledger, the block Jacobian, the band
LU, the Newton and the audit are reused; the condenser branches, the continuation ladder and the classical seed are
not. It needs an absent condenser (node 0 a pass-through), the gas as a feed at the sump node (admitted today), and a
per-component Murphree vapour efficiency in the equilibrium row, `ln y_n − ln[(1 − E) y_{n+1} + E K_n x_n]`, which
keeps the block band. A second solver would copy the energy rows, the damping, the certificate and the publication.

**D6. The rate law of the absorber's trays** (two films, per tray and gas): H2S reacts at once, so its tray efficiency
is the gas film's; CO2 is limited by its reaction in the liquid film, enhancement by the Hatta number with the rate
constants of Versteeg 1996 as read (`VERSTEEG_KINETICS_DATA.md`): MEA `k2 = 4.4e8 exp(−5400/T)` m³/(mol s) (5.99 at
25 °C); MDEA `1.62e5 exp(−5134/T)` (Tomcej and Otto, 5.4e-3 at 25 °C; the paper's own equation 42 is 2.3 times its
tables); DEA by the zwitterion set at 25 °C (apparent 1.0 at 2 kmol/m³), its temperature law a choice to state.
MEA takes CO2 about a thousand times faster than MDEA; that is the selectivity a player chooses an amine for.
**Open (M3):** the trays' transfer units (source and numbers), and the efficiencies they give at the test world's
three absorbers.

**D7. Exchange sites.** The law acts on every stage of a column and at a column's ports. A vessel that holds loaded
solvent (flash drum, tank) exchanges at an interval's start, as the speciation of ammonia and hydrogen chloride does;
that is a later package, and until then a drum flashes only what is dissolved, not what is bound. Pipes and exchangers
never exchange: a rich line stays liquid to the regenerator's feed, where the column's feed flash releases the gas.
At 100 °C a rich 30 wt% MEA solution at a loading of 0.45 stands near 0.5 bar of CO2, under the 4 to 6 bar of a rich
line, so no gas is lost to this rule ahead of the letdown.

**D8. Sour water stays on tags.** Ammonia and hydrogen chloride ionise on free water today; hydrogen sulfide gets its
`ionisation` record and a bisulfide tag (the solute plan left both to this design), so a wet separator holds ammonia
and hydrogen sulfide as ammonium bisulfide by the existing exchange. Constants: Edwards 1978, Tables 1 and 3. The
stripper takes the tags as apparent moles and splits its products by the law. At 2 wt% of ammonium bisulfide 2 % of
the water's mass rides as tags; an amine's 25 % does not (D2). Checked (M4, `tools/amine-absorption/sour-water-law.mjs`):
on Edwards' Table 8 (ammonia 5 to 9 molal with H2S at 80 °C) the law with the game's Bromley form gives the measured
partial pressure of H2S times 0.54 to 0.90 and of ammonia times 0.73 to 0.92; Edwards' own model gives the total
pressure times 0.78 to 0.96. At a refinery's strength (0.05 to 1 molal) the Bromley and the Debye-Hückel forms differ
by 1 to 7 %. With carbon dioxide (Table 7, 100 °C) the law is 2.0 to 2.2 times high on its pressure: carbon dioxide in
sour water is not claimed.

**D9. Amine loss and corrosion** (**open**, M6, sources being read): vapour loss needs no law, the free amine is a
component of the overhead and of the treated gas; thermal degradation in the reboiler and heat stable salts from
strong acids are contents of the solvent that take amine out of service; a wall law reads the rich loading, the
temperature, the velocity and the salts. A reclaimer is not built: a bleed and fresh amine are the player's tools.

## 3. Checks before a package builds

| # | Check | State |
|---|---|---|
| M1 | Bound-gas compounds in the kernel: phases, volatility, density, heat capacity, enthalpy datum, cost | Running (thread `amine-kernel`) |
| M2 | The law against measured loadings of the six amine and gas pairs | Data being collected from open sources |
| M3 | Tray transfer units and the absorber's efficiencies in numbers | Sources being read |
| M4 | The sour water law on Edwards' tables | Done: D8 |
| M5 | A regenerator solved by the column in test scope: 10 to 25 trays, 1.8 to 2.2 bar, duty ±50 %, lean loading against duty | Part of C4; nothing of C6 starts before it |
| M6 | Loss and corrosion laws from read sources | Sources being read |

## 4. Packages and threads

Two Gradle lanes on the machine. A thread works in its own worktree and merges into the batch branch when its
package is reviewed.

| Package | Content | Needs | Thread, model |
|---|---|---|---|
| M1 | Kernel measurement, the amines' and bound compounds' records in an overlay | — | `amine-kernel`, Opus high |
| C1, C3 | Property model interface; total reflux | — | `column-service`, Opus high (solver code, exact results) |
| J1 | The law in Java (`science/solute`), records for its constants, tests against the script | M2 | `amine-law`, Opus medium |
| K1 | The three amines and the bound compounds in the catalog and the refinery package | M1 | with J1 |
| C2, C4 | Chemistry property model, the aqueous seed, the regenerator and reboiled stripper in test scope | C1, C3, J1, K1 | `column-service` |
| C5 | Extra process feeds, live steam | C4 | `column-service` |
| A1 | Absent condenser, Murphree rows, the absorber's driver and seed, the tray rate law | C2, C5, M3 | `column-service` or a second solver thread |
| C6 | Aqueous service in the plant and on the sheet: ports, split table, assembly, door, sizing | C4 | Opus high |
| A2 | The absorber as equipment, running unit, sheet tile and door, sizing, Send to block | A1, C6 | Opus medium, the look built in the main thread |
| W1 | Hydrogen sulfide's ionisation, the bisulfide tag, sour water on the sheet | J1 | Opus medium |
| N1 | Vessel exchange for bound compounds | J1, K1 | Opus medium |
| L1 | Loss and corrosion | M6, C6 | Opus medium |
| T1 | Reaction test world: three absorbers, the regeneration unit, the stripper, their controls | A2, C6, W1 | Opus high |
| G1 | Pages, tutorial chapter, translations | A2 | Opus medium |

Format numbers reserved: state format 59, wire `icheme-50`; facts by appended sections on schema 37 where no field
changes meaning; the refinery package `refinery-tier1-r7`.

## 5. The column's changes, with their sites

Paths under `src/main/java/com/wormzjl/icheme/science/column/v3/` unless named.

### C1. The property model as an interface

- What exists. `thermo/V3ThermoModel` (five methods) is what `V3MeshResidualEvaluator`, `V3AcceptanceAuditor`,
  `V3StageEquilibriumRatios`, `V3FloorLift`, `V3ColumnInitializer`, `V3EnergyShiftPredictor`, `V3HeatFeasibility`,
  `V3ColumnDutyLedger`, `V3CondenserPhaseTransition`, the finite-difference Jacobian and the Newton read.
  `V3BlockJacobianAssembler.assembleLocal` uses `V3ThermoDerivatives` where a model has it and central differences
  through the interface where not (`localProbe`), so a model without derivatives already solves.
- Typed to the final class `V3PengRobinsonThermo` today: `V3AttemptLoop`, `V3ColumnCalculator` (built at three
  sites by `fromRegisteredPackage(input.packageId())`), `V3ContinuationLadder`, `V3FeatureRamp`,
  `V3HydraulicPublish`, `V3LearnedRoute`, `V3OperatingDomainValidator`, `V3TrayHydraulics`,
  `V3ColumnStreamProperties`, `V3ColumnResult`, `V3Admission`. They read more than the five methods: the dataset
  revision, the pressure range, advisories, molar mass, critical constants, acentric factor, standard density.
- The change. One interface `thermo/V3ColumnProperties extends V3ThermoModel` with exactly those reads (compile
  decides the list); `V3PengRobinsonThermo implements` it; one factory `V3ColumnProperties.of(input, catalog)` takes
  the place of the three `fromRegisteredPackage` sites; the eleven classes take the interface. The auditor's three
  `instanceof V3PengRobinsonThermo` branches (advisories, the data-range check, the carry-over check) become
  interface methods, so no model skips them silently.
- Exact results. The PR78 object is the same object behind a wider static type: no arithmetic moves. Proof: a
  pass-through decorator in the test tree that forwards every call, derivatives included, gives the same state bits,
  digest and streams on `V3TestInputs.mediumCrudeInput`, `mediumCrudeDry` and one aqueous input; a second decorator
  that hides the derivatives is accepted within the closure (the finite-difference path), not bit for bit.
  `V3IdentityTest` and `V3ExactWarmStartSweepTest` stay green.
- Pitfall: `V3PengRobinsonThermo` asserts its workspace's owner; a decorator hands out the inner model's workspace.

### C3. Total reflux

- What exists. `V3ColumnSpecification.OrganicRefluxRatio` is reflux over the liquid distillate (the record's comment
  says otherwise and is corrected); the fraction of the condensed liquid that returns is `R / (1 + R)`, written out
  in six places: `V3MeshResidualEvaluator.organicRefluxFraction`, `V3ColumnInitializer`, `V3FloorLift`,
  `V3AcceptanceAuditor` (twice), `V3TruncationSupport`, `V3ColumnStreamProperties`.
- The change. A record `V3ColumnSpecification.TotalReflux` under the same controlled quantity: all condensed liquid
  returns and the vapour is the only overhead product. One helper gives the fraction to the six sites: the old
  expression for a ratio, exactly 1 for total reflux. The condenser branch is `TWO_PHASE`; the system stays square,
  the vapour is the outlet.
- What must learn it: the classical seed (it divides by `1 − f` and wants a distillate above zero at four sites),
  `V3ColumnStreamProperties` (no `distillate_liquid` stream; consumers already take a missing stream),
  `V3LiquidSupplyScreen` (it uses `R × D`), `V3DegreeOfFreedomLedger`, `V3InputDigest`, `ColumnWire` (a new enum
  value by name; the column's wire gets no compatibility work), the labels.
- Ruled out: a large finite ratio in its place. The seed sets the reflux to `(1 + R) × 0.2 F`, so a ratio of 100
  starts twenty feeds of reflux.
- Proof. The ledger's structural rank; on the pilot aqueous catalog a water and ethanol column with nitrogen in the
  feed, so that the condenser is two-phase with a vapour product (no test covers that today): total reflux against
  a ratio of 200 warm-started from it agree within the closure; every component closes with no distillate stream.

### Exact results

A change that generalises keeps the crude path's floating-point order: the primary feed is not folded into a loop
(C5 adds extra feeds after the existing terms), a null efficiency vector takes the old equilibrium row and cache
(A1), the aqueous seed is its own class chosen by service (C4). Each package states which references it ran.

## 6. Simplifications, for the owner's veto

| # | Simplification | Effect |
|---|---|---|
| S1 | One bound compound per amine and gas, one to one, though MEA's and DEA's carbamate takes two amines per CO2 | The law still counts the carbamate; only the network's free-amine count is high, by up to the bound CO2. It moves the amine's vapour loss, not the loading |
| S2 | The heat of absorption is one number per bound compound with its heat capacity, not the law's own slope | The law's value moves by 3 kJ/mol in 85 up to a loading of 0.4 (MEA, 40 °C), then falls to −61 at 0.5 as bicarbonate forms |
| S3 | Pipes and exchangers do not exchange (D7) | None ahead of the regenerator's letdown at the stated pressures |
| S4 | The regenerator's and the stripper's trays are equilibrium stages | A player sets fewer trays than a real column's 20; an efficiency for them can follow A1's rows |
| S5 | Sour water's ions are tags without mass (D8) | 2 % of the sour water's mass at 2 wt% ammonium bisulfide |

## 7. Open items

- M1 to M6 (section 3).
- The H2S bound compounds' volume (no density data read yet; 20 mL/mol over the amine is an estimate).
- DEA's rate constant above 25 °C (Versteeg gives none in the zwitterion form).
- The stale advisory in `packages/refinery.json` that says the column refuses CO2 views: the code admits them
  (`CrystalPackageConsumersTest`); to be corrected with K1 if it is outside the package identity.
