# Review of C5, A1 and BoundGas (`0d58310cd..2e415d904`)

By reading. No Gradle, test or build was run, so no finding is confirmed by a run of the mod's code. The batch's own script
`tools/amine-absorption/dm-law.mjs` was run (it writes nothing) for the pressures quoted in F1.
**read** = seen in the code at the line given. **candidate** = inferred, not confirmed.
Paths: `v3/` = `src/main/java/com/wormzjl/icheme/science/column/v3/`, tests under the same package in `src/test/java`.

## 1. Summary

Sound (read):
- Feeds: the material rows, energy rows, duty ledger and global audit take every feed from the same `V3ProcessFeeds`. With
  one feed the terms, their order and the feed-tray test are the old ones.
- The efficiency row replaces only a VLE row. Its own-node and node-below derivatives agree with the row and stay in the
  band. A column with `trayEfficiencies == null` takes the old path.
- `V3InputDigest` covers the further feeds (stage, temperature, flows), the efficiencies (ids, values) and the absorber form.
- Degrees of freedom: an absorber with any other specification is refused. No solvent or no gas is a typed admission failure
  on the ordinary entry.
- `V3AbsorberEfficiencies`: the rate law gets the units it states, and each tray's own leaving vapour and liquid.
- `BoundGas`: each gas's total is conserved in every branch, little water and traces included. The amine balance follows
  from the charge balance. `split(..., State)` allocates nothing, as far as reading can show.
- No saved or wire field changed meaning. No new mutable static state, no arrays kept per column, `DeterministicMath` throughout.
- None of F1 to F16 of the earlier review came back in its old place. F6 below is a relative of the old F4.

What matters most:
- **F1 (defect).** The trace-support rules (lift, split, audit) judge an absent vapour by the equilibrium flow `K (V/L) l`.
  With an efficiency below 1 the row also passes on `(1 - E) y_in V`. A tray that enters a low-efficiency solve without
  a vapour point then takes all of that gas, is not lifted, and passes the audit: the treated gas reads far too clean.
  The path is the fallback "from equilibrium trays", or a warm start to a much lower efficiency, with a very lean solvent.
- **F2 (defect).** `V3AbsorberEfficiencies.solve` runs the seed and the rate law outside admission and outside any typed
  failure. An absorber without gas throws instead of answering, and a refusal by the rate law after an accepted solve
  loses that solution. No production code calls the class yet, so this is to fix before C6 does.
- **F3 (risk).** `BoundGas` binds gas where there is no amine. The amount is of the order of 1e-14 mol, but the stated claim
  "the bound gas never exceeds the amine" is false there and the test accepts it.

The two bit-equal claims:
- "One feed is bit-equal": holds by reading for the residual and the balances. One exception: `V3HeatFeasibility` reads a
  single feed at the sump of a chemistry column at another pressure than before (F9).
- "Efficiencies of 1 give the old residual bit-equal": **false by reading** (F8). It is equal to rounding only.

Not checked:
- Whether F1's state is reached by a real request: it needs the direct start and the start by trays to fail first.
- Whether a solve on the lagged efficiencies settles: the pass count is being changed by another thread, left out here.
- The rate law's constants and the amine law's constants against their sources.
- The recorded results (the 1,296 sweep, the 14-column probe) are the README's; I did not repeat them.

Count: 2 defects, 7 risks, 8 cleanups.

## 2. Findings

| # | Severity | Where | What the code does | Failing input or state | Proposed fix | State |
|---|---|---|---|---|---|---|
| F1 | defect | `v3/V3FloorLift.java:183-185, 202-204, 231-241`; `v3/V3StageEquilibriumRatios.java:122-134`; `v3/V3AcceptanceAuditor.java:780-797`; start: `v3/V3AbsorberRoute.java:62-72` | **read:** all three rules use `K V/L l` as "the flow the equilibrium row would give". The row with an efficiency gives `[(1 - E) y_in + E K x] V` (`V3MeshResidualEvaluator.java:482-483`). A LIQUID_ONLY point has no VLE row, so its material row puts all entering vapour of that component in the liquid, and neither the lift nor the audit sees it. **read:** `byEfficiency` starts at E = 1 and hands each state on. **candidate:** that a request gets there. | MEA at 40 °C and 2 bar, CO2 10 % of the gas, a solvent without CO2, 20 trays. At equilibrium a tray at loading 1e-6 stands under 3.2e-7 Pa of CO2 (script), 1.6e-11 of the feed's share and under the 1e-10 floor, so the upper trays lose their CO2 vapour. The next steps lower E towards 0.1 to 0.2. The first tray without a vapour point then takes the whole CO2 that rises to it, where its row passes 80 to 90 % on. The recorded sweep uses loadings of 0.005 to 0.25, so it does not cover this. | Let `V3StageEquilibriumRatios` give the row's own implied vapour: passed-on vapour plus `E K x V`. The lift, the two splits and the audit all read it from there. For E = 1 or no efficiency it is today's value. No new rule in the route. | **Fixed.** Confirmed by a run: on the route's steps from equilibrium trays 3 of 72 lean absorbers (30 trays, E 0.3, solvent at a loading of 0 or 1e-5) were accepted with no CO2 in the treated gas; the direct start leaves 2.1e-4 mol/s of 10. In none of the 72 did the direct start fail, so no request was seen to take that path by itself. `V3VaporEfficiencies` holds the row's efficiency and passed-on vapour, `V3StageEquilibriumRatios.Node` the implied flows and the split; the lift runs from the sump up. After: 0 of 72. |
| F2 | defect | `v3/V3AbsorberEfficiencies.java:54-66, 137-141`; `v3/V3AbsorberInitializer.java:50-51`; `science/masstransfer/TrayRateLaw.java:229-250` | **read:** the seed is built directly at `:59`, before any admission and without the route's wrapper (`V3AbsorberRoute.java:93-99`). The rate law's refusals are `IllegalArgumentException`, uncaught at `:60, 62, 64`. The text at `:49-52` promises the failure of the solve that failed, and a refusal of a request that is no absorber; `requireAmine` does not test `absorber()`. | (a) An absorber whose sump feed is all liquid: `gasKelvin = 0/0`, an exception instead of the typed "has no gas". (b) A solved profile on which `TrayRateLaw.check` refuses a tray at `:64`: the accepted second solution is lost. (c) A regenerator with a diameter: it is resolved as VAPOR_ONLY and seeded as an absorber, not refused by name. | Run `V3Admission` first, seed through the route's wrapper, turn a rate-law refusal into a typed failure of that pass, and test `input.absorber()` in the check that already exists. An accepted solution whose implied efficiencies cannot be formed stays a success. | **Fixed.** Checks, admission, seed by `V3AbsorberRoute.seed`, all typed; an accepted pass outlives a refusal of the law, with a notice. |
| F3 | risk | `science/solute/BoundGas.java:125-127, 137-152`; test `BoundGasTest.java:83` | **read:** the amine molality is floored at 1e-14, and the bound parts are formed from the law's ions at that floor. The free amine is scaled by the real `amineMoles`, the bound parts are not. | `split(MEA, 313.15, 100, 0, 0.01, 0.02, 0)`: bound compounds above 0 with no amine. My estimate is 1e-14 mol, below the rounding of the totals, but it is bound amine mass from nothing and against the class text (`:13`). | In `solve`, scale the bound parts by `amineMoles / (amineTotal * kilograms)`, 1 wherever the floor does not act, and leave the rest molecular. The gas traces are already scaled this way. The test then asserts 0. | **Fixed.** Without amine the bound gas is 0. Between 0 and the floor it is in proportion. |
| F4 | risk | `v3/thermo/V3AmineProperties.java:350, 462-466` against `:405-408` | **read:** `starts.add(ofASplit())` is evaluated before any start is tried and outside a `try`. It asks for the liquid coefficients of the same `solvent()` for which `firstLiquid` catches the refusal. **candidate:** that a feed exists where only this solvent is refused. | A feed whose liquid is accepted (`bubble.found`), and whose solvent at half a mole of gas per mole of amine is refused: the flash throws and never tries the bubble starts. Before A1.1 each start stood inside the `try`. | Build the split's start last and inside the same handling as the other two: a start that is refused is no start. | **Fixed.** By reading; no feed is known on which it acts. |
| F5 | risk | `v3/V3AbsorberInitializer.java:88` | **read:** it divides by `trays`. A column with `stageCount` 0 passes the input's limits and `V3Admission.absorberFeeds`. At n = sump = 1 the term is `0/0`. | An absorber of 0 trays with both feeds on node 1, and a component whose factor is 1 or more: NaN flows, then `INITIALIZATION_FAILURE`. | Refuse an absorber without a tray in `absorberFeeds`, by name. | **Fixed.** `admission/absorber-feeds`, "V3 absorber has no tray". |
| F6 | risk | `v3/V3AbsorberRoute.java:31, 39` | **read:** the rungs catch `V3ThermoException` and `InitializationFailure` only. **candidate:** an `IllegalArgumentException` from a rung (`continuationSeed`, `withStageGeometry`) replaces the direct solve's own failure and is published as `INVALID_INPUT`. | A direct start that ends in `NONCONVERGENCE`, followed by a rung that throws. | One wrapper around the seed of a rung, `continuationSeed` included, that gives `InitializationFailure`. `V3AqueousRoute` takes the same one. | **Fixed.** `V3AqueousRoute.fallback` for both routes; a cancellation still ends the request. |
| F7 | risk | `v3/V3ColumnCalculator.java:593-597`; `v3/V3IdleCondenser.java:38` | **read:** after a converged and accepted solve the overhead is flashed once more to see if the condenser idles, before the hydraulic correction, and not again after it. **candidate:** a flash that does not close there turns the accepted column into a property failure, and the corrected top pressure can move the overhead across its dew point. | A condenser set within the drum's small error of the dew point. The README names one such column (190, 2 K below), but its failure is another check, not this flash. | Judge "idles" in the acceptance audit on the state that is published. A flash that does not close there says "not shown to condense" and does not throw. | **Fixed.** Stands by reading. `V3IdleCondenser.close` judges the state that is published, after the hydraulic correction, once; a flash that does not close there is no proof of condensing. |
| F8 | cleanup | `v3/V3MeshResidualEvaluator.java:479-483`; `documentation/reference/code-guide/column-v3-solver.md:109`; `V3AbsorberTest.java:140` | **read:** at E = 1 the row is `log y - log(y exp(-r))`, not `r`. The claim "that row" holds to rounding; the test allows 1e-12. | Any tray with E = 1, for example step 0 of `byEfficiency`. | Take E = 1 as an equilibrium row in the test at `:479` (its passed share is 0 already), and assert equality of the bits. Or state "to rounding" in the guide. | **Fixed.** E = 1 takes the equilibrium row; the test holds the bits. |
| F9 | cleanup | `v3/V3HeatFeasibility.java:81, 88` | **read:** the sump's pressure is `top + stageCount * drop`, while the feed at the sump is flashed at `stagePascal`, the last tray's, which is the mesh's own (`V3ColumnProblemResolver.pressureProfile`: `top + (n - 1) * drop`). A single sump feed was flashed at the first one before C5. | A one-feed amine column fed at the sump, tray drop above 0: the refusal's heat differs by one tray drop. | Read both from the problem's pressure profile. | **Fixed.** The mesh's pressure for the sump as for a sump feed. Moved: README. |
| F10 | risk | `v3/V3AbsorberEfficiencies.java:56-64` | **read:** `V3ColumnProperties.of` and `MixtureViscosity` are taken from the current catalog outside `MaterialRuntime.pinned`; each inner solve pins its own. **candidate:** a catalog change between two passes mixes two catalogs in one answer. | A data pack reload during the solve. | Pin once around the whole of `solve`. | **Fixed.** One pin around all passes. No test. |
| F11 | cleanup | `v3/V3AbsorberEfficiencies.java:49, 60, 62` | **read:** efficiencies the caller sets are replaced without a word to the caller (the text says "ignored"). | `with(input, 0.5, 0.5)` returns the rate law's values. | Refuse a request that has its own: such a request goes to the calculator. | **Fixed.** Refused, `INVALID_INPUT`. |
| F12 | cleanup | `v3/V3MeshResidualEvaluator.java:496-498` | **read:** the efficiency jumps from 0 to 1e-6 where the entering vapour of a component goes from above 0 to exactly 0. | E = 0 on a tray whose lower neighbour loses its vapour point. | Use the least efficiency at every tray; the sump keeps its exact 0. | **Fixed.** 1e-6 on every tray. The sump keeps 0 for what the gas brings. |
| F13 | cleanup | `v3/V3ColumnSpecification.java:74`; `v3/V3ColumnInput.java:271-273` | **read:** `Absorber.controlledQuantity()` is `REBOILER_DUTY`, and `Copy.specification` replaces by that quantity. | `Copy.specification(new ReboilerDuty(..))` on an absorber drops the absorber form and leaves a column with one of three specifications. | `Copy.specification` refuses to replace the absorber form by a control. | **Fixed.** |
| F14 | cleanup | `v3/thermo/V3AmineProperties.java:39` | **read:** `REVISION` is still `amine-apparent-r1` although A1.1 changed what the flash answers. No format saves a chemistry yet. | A result stored by an identity from before A1.1. | Bump it with the next change of the model, at the latest before C6 saves one. | **Fixed.** `amine-apparent-r2`. |
| F15 | cleanup | `src/main/java/com/wormzjl/icheme/science/flowsheet/unit/ColumnDoor.java`, `from(V3ColumnInput, ..)` | **read:** it refuses total reflux and the absorber, but drops a chemistry, further feeds and efficiencies in silence. Wire, editor, operating point and sizing refuse all of them by `beyondThePlantForm`. Its callers today pass plant-form inputs (the simulator screen and the test world's plants; **candidate** for the screen). | `ColumnDoor.from` of a regenerator with ordinary controls and live steam gives the door of a column without either. | The same `beyondThePlantForm` refusal as its neighbours, in place of the two single cases. | **Fixed.** Total reflux keeps its own refusal: the plant form has it. |
| F16 | cleanup | `v3/V3AqueousInitializer.java:61-65, 101, 120-135` | **read:** the liquid of a further feed is added from its stage down (`added`), but the trays above the first feed are seeded from the washed overhead alone and do not read it. Seed only; the solution does not depend on it where Newton converges. | A second liquid feed above the first in an amine column. The README records one failing class there (a nearly all vapour second feed); I did not tie it to this. | Read `added[n]` in the loop above the feed tray too. | **Fixed** in an amine column, one line. 144 regenerators with a second feed above the first: solved from the seed directly 99 before, 140 after; all 144 solve either way. Sour water's seed is as it was. |
| F17 | risk | `v3/V3SolveScratch.java:55-68` | **read:** the feed flash is stored by a model identity, temperature, pressure and flows; the chemistry's strong anion is not part of it. Harmless while one calculation has one chemistry. | Two chemistries with different heat stable salts inside one `V3SolveScratch.within`. No caller does this today. | Put the strong anion in the model's identity. | **Fixed.** The request's chemistry is part of the key. |

## 3. Claims without a test

- "Efficiencies of 1 are the equilibrium row": tested to 1e-12 on the residual and 1e-7 on a solved column, not to the bit.
- "One feed is the same to the bit": a digest pin and older references. The 14-column probe is in the README, not in a test.
- The absorber's two fallback routes, by trays and by efficiency. Only the 1,296 sweep reaches the first (8 columns by the README), and
  it is left out of the lane. Nothing asserts that the second one ever answers.
- Efficiencies together with removed trace points (F1), and a solvent with no acid gas at all at low efficiency.
- The efficiency row's Jacobian on the amine model, whose derivatives are probes; the fixture is a PR78 crude.
- Several feeds together with side draws, stripping steam or stage heat.
- A second feed above the first in an amine column; a third feed in an absorber; further feeds in the liquid-supply screen.
- `V3AbsorberEfficiencies`: no solvent, no gas, a request that is no absorber, given efficiencies, a rate law that refuses.
- "The absorber's digest differs from the other forms": in a comment of `V3ColumnInputTest`, without an assertion.
- The refusals of the wire, sizing and operating point: only the text of `beyondThePlantForm` is tested.
- `BoundGas`: "allocates nothing"; a liquid the law does not settle; conservation of a dry liquid (`BoundGasTest.java:105`
  reads the flag only); bound gas at most the amine with no amine (F3).
- An absorber of 0 trays (F5).

## 4. After the fixes

Of section 3 these have tests now: the bits of the row at E = 1, the start from equilibrium trays, efficiencies with removed trace points,
the efficiency Jacobian on the amine model, several feeds with a draw, live steam and stage heat, each refusal of
`V3AbsorberEfficiencies`, the absorber's digest, an absorber without a tray, and bound gas without amine. Still without one: the catalog
pin (F10), the split's start (F4), the start by trays (reached by the sweep alone), a third feed in an absorber, further feeds in the
liquid-supply screen, the refusals of the wire, the sizing and the operating point, and that `BoundGas` allocates nothing.
