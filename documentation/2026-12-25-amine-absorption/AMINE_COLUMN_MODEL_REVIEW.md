# Review of C2 and C4 (diff d33b59441..ae2399c2b)

## Summary

Verdict: **fixes needed**. The property model is right by reading. The seed and the tests need work. Nothing was run.
[R] = read in the code. [C] = candidate that reading cannot confirm.

1. **F1, high [R]. No C2 or C4 test can start at the merged HEAD.** `AmineTestCatalog` throws when its overlay replaces a
   bundled record, and K1 has bundled records under the same file names. The recorded numbers belong to the older records.
2. **F2, high [R; effect on convergence C]. A trace of dissolved light gas spoils the seed.** The feed tray and every tray above
   take the bubble point of the whole feed. With about 1e-4 mole fraction of methane that is far below the tray's real
   temperature, down to the 280 K floor. No column test has a light gas in it.
3. **F3, high [R; as the cause of the 12 of 72 failures C]. The seed never flashes the feed.** All feed gas goes into the feed
   tray's liquid at the bubble point, and the feed's own vapour is left out of the traffic above.
4. **F4, medium [R]. The route has unguarded exits.** A thermo or seed exception in the direct rung skips the duty
   continuation; one in a continuation rung replaces the direct failure. Newton's first evaluation does not catch
   `V3ThermoException`. All end typed, but as `PROPERTY_OUT_OF_RANGE` or `INITIALIZATION_FAILURE`.
5. **F5, medium [R]. The flash's second (lean) start returns to the first start's liquid.** It cannot help where the law
   refuses the feed's composition.
6. **F6, medium [R]. Tests miss parts of the claim:** light gas, MDEA, salts, finite reflux and a set diameter in a column; the
   fugacities of water, amine and light gas in the model.
7. **F7 to F14, low and notes:** see the table.

Answers to the questions:
- **Q1, exact results.** No PR78 result can move, by reading. The density sums run over the public axis in the old order
  (`V3ActiveComponentBasis` indices rise), an absent component adds an exact 0 (densities are checked finite and above 0),
  and the Rackett expression is the same. The digest adds bytes only with a chemistry (`V3InputDigest:97`). `hashCode` keeps its value.
  `V3ColumnResult`, `V3Reflux` and `V3ColumnSpecification` are not in this diff.
- **Q2, the model.** Signs, units and the reference to apparent fractions are right. The split closes amine, carbon and sulfur
  exactly. The zero-total floor is continuous. `datasetRevision()` holds the inner identity, `amine-apparent-r1` and the
  amine's law revision, so it moves with that revision (see F12). One departure from D3: ions that only H+ balances count as
  molecular gas. It replaces the clamp at 0 and is sound.
- **Q3, refusals.** Caught and turned into a rejected step in the line search, both Jacobians, the final certificate, the
  equilibrium ratios, the condenser correction and the warm start. The audit gives a failed check; the hydraulic step
  publishes the nominal profile with a warning. Not caught locally: F4 and F7. Nothing reaches the caller untyped.
  Product pricing in the plant is not wired to a chemistry yet (C6).
- **Q4, the feed's flash.** The residual and the audit use the model's own `flashTP`: `V3AttemptLoop:236-249` computes the
  feed enthalpy that both read. The audit's condenser flash is also the model's (`V3AcceptanceAuditor:816, 896, 941`).
  `V3FeedFlash` accepts only the PR78 class, so total CO2 is never flashed as free gas. The suspicion is wrong for the flash;
  the seed uses no feed flash at all (F3).
- **Q5, seed and route.** Temperatures rise and gas falls to the sump for a gas-free or subcooled feed. The continuation runs
  only after a failed direct solve. Its last step uses the original problem object, so the duty is exact. The constants are
  fixed but not keyed to one case (F13).
- **Q6, conservation.** Balances, streams and the duty ledger stay on apparent components. No bound mole reaches the axis.
- **Q7, determinism.** No direct `Math.exp/log/pow`, no hash-ordered iteration with an effect, no shared mutable state.
- **Q8, tests.** F1, F6, F9 and F10.

Order of work: F1 first (nothing can be verified before it), then F2 and F3 as one change to the seed, then F4 and F5.

## Findings

Paths: `v3/` is `src/main/java/com/wormzjl/icheme/science/column/v3/`; `test/` is `src/test/java/com/wormzjl/icheme/science/`.

| Id | Severity | File:line | What is wrong, with the input that shows it | Proposed fix |
|---|---|---|---|---|
| F1 | high | `test/material/AmineTestCatalog.java:64-65` | [R] `overlay` throws `IllegalStateException` when a key exists. At HEAD `materials-index.json:255-268` lists `components/monoethanolamine.json` and the rest, the same names as in `tools/amine-absorption/records/amines-anchored` and `bound-H`. The static `CATALOG` then fails to load, and all of `V3AminePropertiesTest`, `V3AmineRegeneratorTest` and `AmineColumnEnthalpyTest` fail with it. The merge did not touch these tests. The pinned heats (-90.6, -89.7, -39.3, -38.8 kJ/mol) and lean loadings (0.239, 0.173, 0.105) were taken before K1's enthalpy offsets. | Use the shipped records (`icheme:refinery`) and delete the overlay. Measure the heats and loadings again; state old and new values. The plan already lists the move to shipped records. |
| F2 | high | `v3/V3AqueousInitializer.java:42-51, 150-167` | [R] `feedKelvin` is the bubble point of the whole feed, light gases included. At 280 K and 2 bar methane's K is of the order of 1e4 (estimate from Henry's constant), so a mole fraction near 1e-4 already gives `sum K x > 1` at the lower bracket; bisection then returns 280 K with no error. Trays 1 to the feed tray start there while the sump is near 397 K. In `rise` (line 113) water's K at 280 K is about 0.005, so the feed tray's methane vapour is hundreds of times the steam. `lean` keeps a tenth of the light gas too, so near 1e-3 the sump's bubble point also falls. Input: the 16 tray MEA case with `solvent.moles(0.45, 0, 1e-3)`. [C] Whether Newton still recovers. | Leave components that the law does not bind out of both bubble points; seed them as vapour that leaves at the feed tray. Treat a bubble point at a bracket end as a failed estimate. Combine with F3. |
| F3 | high | `v3/V3AqueousInitializer.java:45, 50, 60-68, 80-81` | [R] The feed's temperature is never read. The feed tray holds all of the feed as liquid (`gas = feed.clone()`, water `feed + steam`). The steam is `duty / latent`, with no share from the feed's vapour, and the overhead water is that steam alone. Input: MEA 30 wt% at loading 0.45 or more, with a feed temperature above its bubble point at the feed tray. The seed is then too cold at the feed tray, has too much gas below it and too little vapour above it. [C] That this causes the 12 failures of 72. | Flash the feed with `thermo.flashTP` at the feed tray. Where it is two-phase, send its vapour up with the steam, its liquid down, and start the tray from the flash. Add flashing feeds to the sweep. |
| F4 | medium | `v3/V3AqueousRoute.java:28, 35-39`; `v3/V3SimultaneousColumnSolver.java:306-315`; `v3/V3ColumnCalculator.java:577-592` | [R] `seed` throws `InitializationFailure`, and `rung` can throw `V3ThermoException`: from the feed flash, or from Newton's first evaluation, which catches only `IllegalArgumentException`. In the direct rung either one leaves the route, so the continuation never runs. In a continuation rung either one replaces the direct failure's evidence. `PROPERTY_OUT_OF_RANGE` also counts as a failure of the request itself (`endsTheRequest`, line 299), so the other condenser branch is not tried at finite reflux. Input: a feed whose flash does not close (F5) is reported as out of the property range. | In the route, treat a seed or thermo exception as a failed rung: try the continuation after the direct one, return the direct failure after a continuation one. In the solver, catch `V3ThermoException` beside `IllegalArgumentException` at line 308 (crude results stay exact: only a thrown case changes). |
| F5 | medium | `v3/thermo/V3AmineProperties.java:289-301, 329-335` | [R] The lean start only supplies the first K values. With lean K values the acid gases stay in the liquid; where `sum z K <= 1`, `phases` gives share 0 and `liquid = z`. The first `residual(u)` therefore asks the law for the feed's own composition again. If the law refused it in the first start, it refuses it in the second. Input: z = {water 0.30, amine 0.02, CO2 0.68} at 373 K and 2 bar, the "mostly vapour" case the comment names. A z without water has no start at all and always fails. [C] How often the law refuses such a z. | Start the second attempt from the split itself: a lean liquid of the water and amine, the gas in the vapour, and a K from `y/x` of that split. Add a test with a feed that is mostly gas. |
| F6 | medium | `test/column/v3/V3AmineRegeneratorTest.java`; `V3AmineTestInputs.java:47-55`; `V3AminePropertiesTest.java:53` | [R] Every column case has methane 0, no salt, total reflux and `PRESCRIBED_DROP_DIAMETER`. The amine model's density and the hydraulic correction are never run in a column. No column test in the tree uses MDEA (the README reports a sweep of it). `ln phi` of water, amine and methane is never compared with the inner model on the true composition: losing `- log(moles)` at `V3AmineProperties:230` would fail no direct check. | Add one column with methane, one with a diameter, one with MDEA. Add a model test for water, amine and methane: `phi x P` equals the inner fugacity of the true composition. |
| F7 | low | `v3/V3FiniteDifferenceJacobian.java:161-163`; `v3/V3SimultaneousColumnSolver.java:434, 618` | [R] Where a column's plus and minus probes are both refused, the code throws `IllegalStateException`. The Newton does not catch it there, and the calculation ends as `INTERNAL_ERROR`. This is older code, but the law refuses scattered states (the test at 423 K and 97 mol/kg of CO2 shows it), so the amine model makes it reachable. [C] No concrete column state found. | Turn it into a typed attempt failure. |
| F8 | low | `flowsheet/sizing/ColumnSizing.java:154`; `equipment/ColumnOperatingPoint.java:107`; `client/.../V3EditorDraft.java:131, 405` | [R] These copies of an input use the shorter constructors, so the chemistry is dropped without a word and the column would solve on PR78. Only `ColumnWire:109` refuses. No production caller sets a chemistry today. | C6 carries it. Until then refuse a chemistry there as the wire does. |
| F9 | low | `test/column/v3/V3AmineRegeneratorTest.java:68-76` | [R] The test's name promises a typed failure, but it accepts `NONCONVERGENCE` or `LINEAR_SOLVE_FAILURE`, which any solver defect also gives. It does not show that the duty is the reason. Open in the plan (M5). | When the low-duty refusal is built, assert its code and its text. |
| F10 | low | `build.gradle:544`; `AmineTestCatalog.java:26, 60-63` | [R] The test catalog reads `tools/amine-absorption/records` from disk, and that folder is not an input of `columnGates`. After an edit of a record there, Gradle can call the gate up to date and keep the old pass. | Goes away with F1. |
| F11 | low | `v3/V3AqueousRoute.java:35-42` | [R] Each continuation step resolves on the first problem's condenser branch, though `runRung` may have moved the accepted step to the other branch. `V3FeatureRamp:239` keeps the previous one. Finite reflux only. | Take the branch from the accepted pass. |
| F12 | note | `v3/thermo/V3AmineProperties.java:77`; `solute/AmineLaw.java:106-115` | [R] The law's shared constants (carbonic, sulfide, Henry, water) have no revision of their own. Editing one moves `datasetRevision()` only if all three amine revisions are bumped by hand. | Add a revision for the shared constants to the identity. |
| F13 | note | `v3/V3AqueousInitializer.java:23-28, 60`; `V3AqueousRoute.java:21-22` | [R] Limits of the seed: above about 1.8 MPa water boils over the 480 K bracket and the bubble point stops there; `Math.clamp` throws where `0.8 * feed water < 0.02 * feed` (under 2.5 % water), a typed seed failure; side draws and stage heat are not seeded or ramped. The shares and the factor 2 in 4 steps are general choices without a stated source. | State the range in the class comment; widen the bracket when the stripper or an absorber needs it. |
| F14 | note | `v3/V3AcceptanceAuditor.java:359-366` | [R] `withLiquidNotice` stands between `withSteamContinuationAdvisory` and that method's javadoc, so the steam text now documents nothing. | Move the method above the comment. |
| F15 | note | `v3/thermo/V3AmineProperties.java:392-407` | [C] At absorber pressure (7 MPa, 40 °C) the cubic has no separate vapour root for a mostly water mixture. The flash then starts with a "vapour" on the liquid root and might settle on a false water-rich split. Not a regenerator state; no test covers it. | Check it before A1: flash a lean and a rich solvent at 7 MPa. |
| F16 | note | `v3/thermo/V3AmineProperties.java:151, 266` | [R] `Arrays.stream(...).sum()` allocates in the notice and the density. Both run only at audit and publication. The fugacity call allocates its result and one copy, as PR78 does. | None needed. |
