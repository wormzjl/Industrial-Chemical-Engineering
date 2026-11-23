# Drum island hold: review

2026-11-23. Subject: the owner's world (column test world, 0.37.0 with the cracking fixes of `56ac71fe0`), after an air cooler, a drum, a flare and a floating-roof tank were built on the plant's gas outlet: island 1489 `HELD: Substep refinement exhausted: Phase/device active-set cycle`, then `HELD: round deadline` on 1490, 1492, 1494 and five times on 1496 at committed tick 13 156.

Labels: **measured** (counted in a run), **read** (in the code), **candidate** (not checked).

Method: the review server (`runReviewWorldServer`, wall budget 2 s; the client's is 3 s) on a copy of the owner's save, with a scratch GameTest that logs the island's publications and scratch per-thread counters in the worker (`tmp/drum-hold/`, not in the tree). Five runs; the hold sequence is the same in runs 2 to 5.

## Expected

- The line is a gas stream at 329.68 K and 1.122 bar into an air cooler (ambient 298.15 K), a drum, a vent. It is near rest: between substeps the cooler's inlet moves by 1e-7 K and 0.02 to 0.06 Pa. A 20 s slice of such a line is a few steps.
- A vessel that holds 0.1 g of gas with 2.0e-24 kg of a cut marked cracked turns that into products; both progress tags (`cracked`, `cracked_paid`) end at exactly 0.

## What the code did

Island 1496 (10 nodes, 9 pipes), from the save, **measured**:

| Attempt | Slice | End | Step attempts (accepted) | Flashes on the worker | Of them, the cooler's curve |
|---|---|---|---|---|---|
| 1 | 100 ticks, 20 s | cut at the budget | 20 (5) | 586 | 370 (10 curves) |
| 2 | 50 ticks, 10 s | cut at the budget | 36 (13) | 1041 | 666 (18 curves) |
| 3 | 25 ticks, 5 s | accepted, `FULL; venting 3.64e-06 kg/s` | 36 (19) | 1332 | 851 (23 curves) |
| 4 and every later one | 50, 25, 12, 6, 3, 1 ticks | `HELD: tag amounts: must be finite and not negative, got -4.304788882405838E-41`, in 1 to 6 ms | 0 | 3 | 0 |

The counts are run 5's. Where the budget cuts an attempt they differ a little from run to run (run 3: 17 (4) and 30 (10) step attempts); attempt 3 and the holds after it are the same in every run.

### A. The slice costs more than its budget

1. **Measured.** The only heat curve sampled is the air cooler's inlet end (`AirCooled`, 288.15 K to 339.68 K): 37 flashes a curve, one curve per accepted substep and more at the start seeds. 64 % of the worker's flashes in attempt 3.
2. **Read.** `PassiveStepSolver.sideCurve` keeps a curve only while the node's state is the same object (`keeps`: `old.start()==start`). Every accepted substep makes a new state, so a stream that moved in its seventh digit is sampled again. A retry starts on a fresh `RetainedSolver` and samples all of it again.
3. **Measured.** The 5 s slice took 19 accepted substeps (0.26 s each) and 17 rejected: 12 `Newton line search stalled`, 3 `Newton iteration limit`, 1 `Matrix values must be finite`, 1 `Singular Newton Jacobian`; 182 Newton solves, 1672 iterations. The island's first hold in the client was the same family (`Phase/device active-set cycle`). **Not diagnosed**: which equation stalls.

### B. A hold that never clears

1. **Measured.** At the start of attempt 4, `SoluteExchange.crack` runs on vessel 1463 (gas only, 1.01e-4 kg, 325.5 K, 1.026 bar): carrier 9 holds 2.19e-11 kg with `cracked` 2.042095429913155e-24 kg and `cracked_paid` 1.4788430953693964e-27 kg. With no liquid, any cracked mass above 0 is due.
2. **Measured.** `CrackingPlan.apply` returns `cracked` 0 and `cracked_paid` −4.304788882405838e-41. `TagSet.of` refuses a negative amount; the exception is the island's hold.
3. **Read.** `apply` line 222: `tags[paid][c] = kg[paid][c] - (x - xu)` with `x = cracked + paid` and `xu = cracked`. The sum rounds on the larger term's grid (3.7e-40 at 2e-24), so `x − xu` is not `paid`.
4. **Measured.** The vessel's state does not change between retries, so every retry fails the same way: 67 such holds in the 45 s of run 2, the wait doubling to 6400 ticks.
5. **Candidate.** The hold `tag amounts … -2.58e-26` of the earlier headless off-gas rig (0.37.0) is the same line at larger amounts.

## Proposals (none built)

- **B, a fix in its stage.** `apply` splits the cracked mass into its two parts without the difference: where all of `cracked + paid` cracks, both tags end at exactly 0; where the carrier's mass limits it, the paid part is `min(paid, x − xu)`. The mass that cracks and the products are unchanged. **Read, same pattern, not hit:** line 216, `held − removed`, where the yields sum to 1 only to roundoff; the last product takes the remainder. Test: the vessel's numbers above, inline.
- **A2, the curve (owner's choice; the effect in numbers is not computed yet).** (a) keep an end's curve across substeps while its stream is the same within a tolerance on pressure and composition; (b) sample once a slice, at the slice's first state, as a coupled exchanger side reads its partner. Either removes about two thirds of this island's flashes.
- **A1, the stalls.** Needs its own diagnosis on this island (the scratch replay reproduces it): 17 of 36 attempts rejected on a line near rest.

## Not explained

- In the client the island's id changed at each of the first four holds, 3.1 s apart, with the committed tick 8 further each time. Not reproduced: the save holds only island 1496.
- In the client five attempts on 1496 missed the 3 s budget; headless the 25-tick slice passes in under 2 s.

## Cracking at 325 K (owner, 2026-11-23: "at this temperature cracking shouldn't be even considered")

Expected: none. By the records' own constants the cuts crack at about 9e-22 per second at 325.5 K (1.6e-16 of the rate at 613 K) and ethane dehydrogenates at about 8e-31 per second.

- **Read.** The cuts' law is not considered there: `thermal_cracking.json` has `minimum_kelvin` 613, and `Reactions.cracking` (vessels) and `Reactions.side` (heat sides, the hotter end) test it (`inside`).
- **Read.** What ran in the vessel is not the law but the exchange that turns progress already made (`cracked`, `cracked_paid`, carried on the cut) into products. `SoluteExchange.crackingDue` has no temperature test, and with no liquid any amount above 0 is due: here 2.0e-24 kg, 9e-14 of the 2.2e-11 kg of cut 9 in the gas (**measured**). **Candidate:** the progress was made in the hot section and came over with the gas; not traced.
- **Read.** The light compounds' gas steps have no floor: their records' window is `{}`, and `Reactions.gasPassage` runs on every heat side with no temperature test. A side turns hot on a conversion `1 − exp(−k τ)` of 1 %, so a residence time of 1.6e22 s turned a 458 K side hot. This is the cause left open in `2026-11-23-cracking-still-pipe` (the 458 K side).

Proposals (none built):

- **Floor for the gas steps.** The light gas steps take the cuts' floor, 613 K, on the hotter end (their records' `minimum_kelvin`, tested where the cuts' is). Effect: at 613 K ethane's constant is 2.7e-10 per second, a conversion of 1.6e-8 in a minute; everything dropped is below that.
- **The exchange's flag.** A vessel's cracking part is due above `CrackingPlan.FLAG` (1e-3) of the vessel's whole mass, not above 0 where it has no liquid. Progress below the flag stays on its cut and moves on with it; nothing is lost. Effect: this vessel (1.0e-4 kg) would convert from 1e-7 kg of progress, not from 2e-24 kg. A temperature floor does not fit the exchange: progress made hot must still become products where it collects cold (a tank).
- **B stays needed**: the same line runs in a hot vessel.

## Built 2026-11-23 (owner: "Build all three")

| Fix | Where | What |
|---|---|---|
| B | `CrackingPlan.apply` | The cracked mass's two parts are never a difference of their sum: where all of `cracked + cracked_paid` cracks, both tags end at exactly 0; where the carrier's mass limits it, `cracked` first and `min(paid, x − x_u)` of the rest. A bound tag's parts that exceed the carrier's amount by roundoff are taken back from the last product that carries it. |
| The exchange's flag | `SoluteExchange.crackingDue` | Due above `FLAG` (1e-3) of the liquid's mass as before, and of the vessel's whole fluid's where it holds no liquid (in place of "above 0"). |
| The gas steps' floor | `Reactions.gasPassage` | 0 where the hotter end is below the cracking record's `minimum_kelvin` (613 K), the test `side` makes for the cuts. No record changes: the floor is the cracking record's one number. |
| C, found by the replay of the three | `SoluteExchange.settles` | An account below its compound's roundoff (`n + a == n`) settles nothing and stays an account. |

**C, measured.** With the first three built, the replay passed the slice at 13 181 and then held for good on `Tag transport: a SOLUTE boundary at 1463 on a model without a speciation plan`. In vessel 1463 four accounts (ethane, propane, n-butane, isobutane; 1e-22 to 1e-20 mol) stand on 1.5e-4 to 3.7e-4 mol of their compounds: the settlement's sum is the compound's amount, so the exchange's transfer moved no compound. **Read:** the tag pass reads a settlement by the compound the transfer moved (`TagTransport.Pass.account`, `moles[k] == 0`), found none, and took the transfer for a speciation exchange. Before the fix the exchange also set such an account to 0 while its compound did not change. The three readers of `settles` (the exchange, its pending test, the tag pass) agree by the one expression.

The floor was written in the proposal as the gas steps' records' own `minimum_kelvin`; it is built on the cracking record's, so no reaction record and no revision changes.

Tests (all pass; `testClasses` compiles):

- New: `CrackingExchangeTest.aTraceOfCrackedInAGasSpaceIsNotDue`, `.aCarrierThatCracksWholeLeavesBothProgressTagsAtZero` (the vessel's amounts), `LightCrackingEngineTest.aSideBelowTheCutsFloorHasNoGasShareAtAnyResidenceTime` (458.5 K: warm; 620 K: hot; both at 1.6e22 s), `AccountExchangeTest.anAccountBelowItsCompoundsRoundoffStaysAnAccount` (the vessel's amounts).
- Run: `CrackingExchangeTest` (6), `LightCrackingEngineTest` (7), `PassageCrackingSitesTest` (4), `PassageCrackingTest` (2), `CrackingEngineTest` (4), `TagTransportTest` (42), `HotCoilTest` (3), `ReactionsTest` (16), `CertifiedReactionsTest` (18), `DecokeEngineTest` (5), `HeatSideCokingTest` (8), `BottomSiteTest` (7), `LightCrackingTest` (8), `AccountExchangeTest` (9), `StagnantJunctionTest` (2).
- References: in the classes the last lane printed, no line moved but the exact slopes' (the cracking batch's table). `BottomSiteTest` and `LightCrackingTest` have no line of that lane to compare. `affected.mjs select` names 599 of 651 classes for the branch: the final lane, not run.

The replay on the four fixes (run 8, 45 s, the same copy of the save), **measured**: island 1496 commits from tick 13 156 to rest (`STEADY: no flow`) and on to tick 310 597, with no hold that repeats. On the way: 6 `round deadline` holds and 1 `Phase/device active-set cycle` (slices of 100, 50, 25 and 12 ticks between ticks 13 156 and 13 568), each passed by a shorter slice. That is A1 and A2, not built.

Not explained: the island vents 1.8 to 10.6 kg/s between ticks 13 231 and 13 562 before it comes to rest.
