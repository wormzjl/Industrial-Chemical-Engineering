# Code review: warm starts of a salted solvent (`1003a5193`) and foaming in the column model (`4cddc429f`)

Read 2026-12-26 on `git diff aedbf3f36 efd9cec44 -- src`. Nothing was run in Gradle. **read** = seen in the code at the line given; **computed** = worked out here from the read formula; **candidate** = inferred, not confirmed. Paths are under `src/main/java/com/wormzjl/icheme/science/`; `v3/` is `column/v3/`.

## 1. Summary

2 defects, 5 risks, 5 cleanups. No fault found in the balances, the law's numbers or the bit-equal claim.

**Sound**
- Conservation (read). The carried solvent is one draw on tray 1. Material rows, energy rows, their derivatives, the audit's global energy sum and the truncation support all read `liquidDraws()` or `nodeSideDrawMolPerSecond` (`v3/V3MeshResidualEvaluator.java:522,534`, `v3/V3BlockJacobianAssembler.java:284-302,472-476`, `v3/V3AcceptanceAuditor.java:174,710,753`, `v3/V3TruncationSupport.java:132`). `overhead_vapor` is gas plus draw, once. The condensing oil is only read from the vapour; no flow changes.
- The law (computed). D10's six rows: F 0, 0.231, 0.370, 0.541, 0.765, 0.779; S 0.900, 0.808, 0.752, 0.684, 0.594, 0.588; flood 71.1, 79.2, 85.1, 93.6, 107.7, 108.8 %. All agree with the plan. ψ at 80 %/0.1 = 0.0258 and 100 %/0.05 = 0.1138, as in the sources. Largest ψ is 0.415 (flow parameter 0.01, at flood), so `1 - ψ` is safe. The pad's and the head's factors are continuous at 85 and 100 %. The cap of 3000 acts on the weighted sum, as D10 says.
- `carriedShare` is `e = Lψ/(1-ψ)` with L the liquid that runs down, turned into a share of tray 1's whole liquid: algebra checked.
- Null record (read): every new branch is skipped, `V3TrayHydraulics.terms` keeps its order of arithmetic, digest and hash add nothing. The stream refactor only adds `0 * molar mass` for inactive components. Without chemistry the record is refused (`v3/V3ColumnInput.java`, constructor).
- Identity: the digest and `equals` hold all eight fields, so a later pass's factor and carry-over are part of the request.
- Pressure: the head's factor acts in the march between solves, on a frozen profile. No Jacobian term is missing, and the audit reads the same frozen pressures, so it cannot fail the audit.
- Warm starts: a seed is only a start. The solve and audit run on the target's own chemistry, so different salts cannot return the seed's answer.
- `DeterministicMath` is used for exp and pow; no static mutable state; no array kept between solves.

**Matters most**
- F1: the foaming notice is lost whenever one more notice comes after it (idle condenser, unsettled passes, a refused law).
- F2: the condensing oil is flashed at the authored uniform pressures, not at those the state was solved on.
- F3: the stop rule does not look at the carry-over, which can be off by a factor of 2 to 5 near 85 % of flood when S is "settled".
- F4: a failed later pass throws away an accepted, flooded column.

**Pass loop.** Oscillation: the draw does not change tray 1's own leaving liquid directly, and S depends on the state only through the condensing oil, so the feedback is weak (candidate). The author's stored sweep has 648 of 648 solved in 2 to 4 passes (432, 97, 119), none at the fifth. If the fifth does not settle, its result is published with a notice.

**Not checked:** how often F2 to F4 happen in numbers (needs runs); convergence under F4; the group families' names in the E-PPR78 record beyond those the weights use; the plant side, which does not exist yet.

## 2. Findings

| # | Severity | Where | What the code does | Failing input or state | Proposed fix | State |
|---|---|---|---|---|---|---|
| F1 | defect | `v3/V3HydraulicPublish.java:235-247`, `v3/V3AcceptanceAudit.java:27-32`, `v3/V3IdleCondenser.java:82`, `v3/V3AbsorberEfficiencies.java:116,123,125` | read: `foamed` makes room and puts the foaming notice **last**, which leaves the list at 16. `withNotice` on a full list removes the **last** line. The refinery package has 15 lines of its own. The same full list also makes `advisory` drop the "would not re-solve on it" warning (`:135` after `:226`, `:257`) | A regenerator above 85 % of flood by foam with an idle condenser: 15 lines + foaming = 16, then the condenser's notice replaces the foaming notice. An absorber whose passes do not settle, or whose law refuses, loses it the same way. That contradicts the stated choice that both warnings keep a place | One rule in one place: `V3AcceptanceAudit.withNotice` removes the last line that does not start with "Warning: " (the last line only where all do). Use it in `foamed` and `advisory` too, which then need no trimming of their own | fixed `5f43a1473`: `withNotice` drops the last line that is no warning. since `6f9ecda0e` one rule for every column and every line of the audit (section 4) |
| F2 | defect | `v3/V3AbsorberEfficiencies.java:176-179`, `v3/V3FoamingProfile.java:52` | read: `foaming(profile)` resolves the problem without a pressure profile, so `nodePressurePascal` is the authored uniform drop. `V3NeuralSeed` holds no pressures. The efficiencies of the same profile do march the pressures (`:185`) | A 20-tray absorber at 2 bar authored at 700 Pa per tray (13 kPa) that floods at 1.7 kPa per tray (32 kPa): the sump is read at 2.13 bar instead of 2.32, 8 % low (computed). Oil between 92 and 100 % of its dew point there counts as none. At 50 bar the error is 0.2 % | March once in `V3FoamingProfile.of` from the traffic it already builds, and pass those pressures to `condensingOil` | fixed `5f43a1473`: `V3AbsorberEfficiencies.Profile` marches once; efficiencies, oil and carry-over read the same pressures |
| F3 | risk | `v3/V3AbsorberEfficiencies.java:121`, `:132-139` | read: the stop rule compares the treated gas and S; nothing compares the carried solvent. The published draw is the one implied by the pass before | S 0.700 → 0.690 counts as settled. The top tray goes from 85.0 to 86.2 % of flood and the implied carry-over rises 5.2 times; from 85.7 %, 2.3 times; from 92.9 %, 1.2 times (computed, flow parameter 0.3). The result shows the old loss with no notice | Add the carry-over to the stop rule: its change against the treated gas's mass, for example under 0.1 % of it, so that tiny losses do not cost passes | fixed `5f43a1473`: the carried solvent stands within 5 % of itself or 1e-4 of the gas's mass |
| F4 | risk | `v3/V3AbsorberEfficiencies.java:103` | read: any pass that is not a success is returned as the answer; the accepted pass before it is dropped and `solved` stays unset. The rule is older, but foaming adds a draw and up to three more passes for it to act on | Pass 1 accepted (no carry-over yet), pass 2 with the draw does not converge: the player gets a typed failure for a flooded column, against the owner's rule that flooding is never one. Not seen in the sweep (candidate for how often) | From pass 2 on, return the last accepted pass with a notice that names the failed one. Keep cancellation as it is | fixed `5f43a1473`: the last accepted pass with a notice that names the failed solve and its code; cancellation as before |
| F5 | risk | `v3/V3InputDigest.java:119-125`, `masstransfer/FoamingLaw.java`, `v3/V3ColumnLabels.java:112-115` | read: the digest holds the record's amounts but no revision of the law; `FoamingLaw` declares none. `CORRELATION_REVISION` is unchanged. The formulation label adds "side-draws" for authored draws only | Change `FOAM_SPAN` or the 1/850 slope: a different accepted state under the same digest. The project rule is a declared revision per value change | `FoamingLaw.REVISION`, put into the digest inside the `foaming != null` block, as `V3Chemistry.REVISION` is | fixed `6662791fe`: `FoamingLaw.REVISION` (`foaming-r1`) in the digest, only with the record |
| F6 | risk | `v3/V3AbsorberEfficiencies.java:86`, `v3/V3ColumnResult.java:82-96` | read: a request with its own efficiencies goes to the calculator, solved once. Its foaming then has no condensing oil and no carry-over unless the caller brought them, and `carriedOver` null reads as "none" | An absorber above flood, dirty solvent, own efficiencies: published at 110 % of flood with no solvent lost and no word of it | Say in the result that the two parts were not worked out (an empty `condensingOil` on an absorber is that state), or let `Foaming` carry a flag. F1b must bring both through `Solved.foaming` | fixed `5f43a1473`: `Foaming.workedOut`, and a notice; false on an absorber whose request brought no profile's oil |
| F7 | risk | `v3/V3AbsorberEfficiencies.java:107-119` | read: efficiencies and foaming share one try. If the oil flash refuses (`FLASH_NONCONVERGENCE` in `thermo/V3FeedFlash.java`), the good new efficiencies are dropped, the loop ends, and the notice blames the efficiencies | A tray vapour the cubic flash does not split, at pass 1: published after one pass on the seed's efficiencies, without condensing oil or carry-over, with the wrong cause | Two tries: a refused foaming reading keeps the previous foaming, goes on with the new efficiencies and gives its own notice | fixed `5f43a1473`: that tray counts none, the notice names the tray and the flash; the passes go on |
| F8 | cleanup | `v3/V3TrayHydraulics.java:404-412`, `v3/V3TrayHydraulicsSummary.java` (`vaporLimited`) | read: the warning names the larger of dry drop and liquid head, and the head now holds the foam's factor of up to 3 | Dry 0.60, clean liquid 0.35 kPa at 105 % of flood: the liquid reads 0.82 kPa and the text says "the liquid load is too high" where the gas load is (computed) | Judge the cause on the head without the factor, or leave the cause to the foaming notice on such a tray | fixed `5f43a1473`: the cause is judged on the head without the foam's factor |
| F9 | cleanup | `v3/V3TrayHydraulics.java:391`, `v3/V3ColumnResult.java:87-94` | read: notices number trays with the condenser as tray 1 (an older habit); `Foaming.tray` counts from the top tray. An absorber has no condenser | A 10-tray absorber: the notice says "tray 11", the record says 10 | One number for both; for an absorber, without the condenser | fixed `5f43a1473`: `V3ColumnInput.trayNumber` for notices, solve events, draw diagnosis and record; an absorber counts from its top tray, with or without foaming |
| F10 | cleanup | `masstransfer/FoamingLaw.java:12,51-53` | read: the stripper's factor is "fixed", yet `systemFactor(SOUR_WATER_STRIPPER, foam)` derates it to 0.50. Only `V3Foaming.systemFactor` keeps it at 0.60. `FoamingLawTest.theLawsEnds` pins the 0.50 | F1b's sizing calling the law directly | Say on `systemFactor` that it is for amine service, and test the floor with another clean factor | fixed `6662791fe` |
| F11 | cleanup | `v3/V3ColumnCalculator.java:228-233`, `relativeDrift` | read: the drift is divided by at least 1, so for salts below 1 mol/mol the limit 0.15 (0.50 aggressive) is absolute | Salts 0 to 0.15 mol per mol of amine count as drift. No wrong answer: at worst 16 lost Newton steps before the cold start | Say so in the comment, or drop the salts from the test, since the solve certifies itself | fixed `6662791fe`: relative to the larger amount, floor 1e-6; a change from salts to none is now a cold start |
| F12 | cleanup | `v3/V3SolveReport.java:34` | read: the failure's draw diagnosis reads `sideDraws()`, so a carried draw that takes too much of tray 1 is not named | A failed pass with a large carry-over reports a withdrawal of 0 | `liquidDraws()` | fixed `5f43a1473`: named as solvent carried over |

**For F1b, not findings here.** `V3AbsorberEfficiencies.foaming` returns the *old* request's oil, salts and solids with the new two parts: the plant must put its own counted amounts in each cycle (read). `plant/column/SplitTable` knows draws from `input.sideDraws()` only, so a split table read from node flows would miss the carried solvent (candidate). `overhead_vapor` then holds the solvent's bound acid gas: a treated-gas specification must subtract `carriedOver` (read).

## 3. Claims without a test

- "Another amine does not start warm" (comment of `aSaltedSolventStartsWarm`): the body varies only the anion. A drift beyond the limit and the sour water branch of `sameChemistry` have no test either.
- "The same to the bit without the record": no test in this change set; older references cover it only as far as they reach.
- Both notices keep their place when another notice follows (F1 breaks it).
- What is published when the passes do not settle on S; a failure after an accepted pass; a refused oil flash. The sweep never reaches five passes.
- The condensing oil at the solved pressures (F2): the hexane test is at 50 bar, where the error does not show.
- The foaming notice and the head's factor on a regenerator at low pressure, where the drop matters.
- The sweep is left out of the lane (`tools/merge-lane/left-out.txt:381`): its monotony claim holds only when run by name.

Tests that prove their claim on independent numbers: the plan's table and the entrainment points in `FoamingLawTest`; `assertCloses` in `V3FoamingTest` (feeds against products, by component, mass and enthalpy). Recorded values rather than proofs: 6.35e-4 kg/s, 0.0148, 2288 mg/kg.

## 4. What the fixes changed

All twelve findings stood. Values, old and new (plain runs of the code before and after; an absorber with the record unless said):

| What | Old | New |
|---|---|---|
| Flue gas with 2 mol/s of `crude_pc03`, 20 trays, 1.3 m, authored 700 Pa per tray: oil on the last tray, lowest system factor | 64 mg/kg, 0.871 | 110 mg/kg, 0.853 |
| The same authored without a drop: oil, factor, solves | 0, 0.900, 3 | 108 mg/kg, 0.854, 4 |
| Tray number in an absorber's notices (10 trays) | 11 | 10 |

Unchanged: the recycle gas's flood, drop and carried solvent, clean and dirty; 14 columns without the record, bits, digest and texts.

**One rule for every column** (`6f9ecda0e`, decided by the batch's main thread). `V3AcceptanceAudit.with` writes every line: in a full audit the
last plain line gives way to a warning, the last warning only where all 16 are warnings, and a plain line stays out. The
auditor's six checks of the bound and the branch on the foaming record are gone. No stored fixture, digest, example sheet or
test world case holds an audit line this changes (1,014 stored files searched, packed ones unpacked where they are gzip or zlib).
The moved text, the medium crude (steam, three pumparounds) on the world's package in a 5 m column, line 16 of 16:

- old: `smallest cooled-tray vapor leaving/entering ratio: tray 17 at 0.8587`
- new: `Warning: tray pressure drop is too high: tray 34 is at 163% of flood (drop 1.84 kPa: dry 1.62, liquid 0.22 kPa); the vapor load is too high for a 5.0 m column; widen the column, or cut feed, steam, reboiler duty or reflux`

Its state is the same to the bit. A pumparound's reading alone filled the audit, so a flooded crude column with one did not
say in its audit that it floods. At 8 m, unflooded, nothing changes.

Tests for section 3: `V3FoamingTest` (`oilCondensesAtThePressureTheTraysMake`, `aFlashThatFailsCountsNoOil`, `foamingThatDoesNotSettleSaysSo`, `whatWasNotWorkedOutIsNotNone`, `aRegeneratorsNoticesKeepTheirPlace`, `aFoamingTrayIsJudgedOnItsCleanHead`, `aFailureNamesTheCarriedSolvent`), `V3AbsorberEfficienciesTest` (`aNoticeStandsInTheResult`, `anAcceptedSolutionOutlivesAFailedPass`), `V3AmineRegeneratorTest` (`aSaltedSolventStartsWarm`, `aColumnWithoutFoamingIsTheOneItWas`), `V3SourWaterStripperTest.sourWaterWhoseSaltsDriftStartsWarm`. The sweep also asks that no case ends at the fifth solve and that the carried solvent stands; it stays out of the lane.
