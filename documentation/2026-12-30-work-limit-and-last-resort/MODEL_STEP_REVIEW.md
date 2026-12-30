# Package C: the model's step where the exact step first fails

**Branch:** `claude/booking-from-start-27ecae`, from `9c717e511`. **Status:** built; stopped at the picked lane tests with three failures of behaviour, waiting for a ruling (section "Lane tests"). Not merged.

## Summary

Where the exact solve of a time step fails, the step is now tried once on a pressure and flow balance of the island and booked exactly from its start. If that try is refused, everything stands as the failed solve left it and the shorter exact step follows, as before.

- **Cases (29):** all solved, 165 steps taken and 19 refused (before: 174 and 28), x0.78 of the state calls. 26 cases end as before to the last printed digit.
- **Saved jobs (19):** all solved, 115 and 10 (before: 116 and 11), x0.99 of the state calls.
- **Bounds:** no vessel (1 %) and no flow (6 % of the largest) is over its bound. Fittings over 2 K: one case and one job, the same job in both sets (2.59 K).
- **Lane tests:** 880 picked classes, 3,652 tests, 3 fail, all on behaviour. No numeric reference moved.
- The first failures on the cases and the jobs are all failures of the search; none is of another kind.

## What was built

| Commit | Content |
|---|---|
| `598925418` | C0: the scope and the two-round rule, tried in the probe |
| `11cf60c8f` | C1: `PressureFlowModel` |
| `f0c3833e2` | C2, C3: `PassiveStepSolver.modelStep`, the refusals, the counters of `SolverDiagnostics` |
| `9bd94f02e` | C4, C5: the interval counts model steps, does not certify on them and says so |
| `345e46335` | C6: `PressureFlowModelTest`, `ModelStepTest`, one test in `IslandCertificateTest` |
| `0a267138a` | The probe's prototype retired; `598925418` is the last commit that holds it |
| `91825bae7` | C5 as ruled: the constant in `DataRangeNotices`, its key on the screen |

The model step is refused, and the exact search goes on, for: an island with a filter or solids, an empty line first reached, a vessel that is dry or runs dry, a balance without an answer, rounds that do not stand, a booking the conservation audit refuses.

## Where it differs from the brief

- **A refused try restores the state the failed exact solve left**, not the state before that solve. The shorter step then starts exactly as it does without the package. Proof (C0, probe): with every try refused, all 29 cases equal the runs before to the last digit.
- **Two model rows were wrong in the trial's prototype too** and are corrected in `PressureFlowModel`: past the 100 m/s cap a line's row vanished, so a 200 m line at rest read its cap (0.67 kg/s) for 0.25; and a line between two standing pressures was not swept when the Newton stalled.

## C0: scope and rule, in the probe

| Form | Solved | Taken/refused | Calls | Over a bound: vessel, flow, fitting |
|---|---|---|---|---|
| Before | 29 | 174/28 | 10,587,949 | - |
| Trial's form f | 29 | 162/16 | x0.77 | 0, 1, 2 |
| First scope (empty lines and dry vessels left out) | 29 | 165/19 | 8,222,688 (x0.78) | 0, 0, 1 |
| **With the two-round rule (taken)** | 29 | 165/19 | 8,217,050 (x0.78) | 0, 0, 1 |
| Without the early answer | 29 | 165/19 | 8,222,688 | 0, 0, 1 |

- The two-round rule (the rounds stand when two in a row are under the bound) costs nothing on the cases and 0.8 % on the jobs. It cures the wrong answer on `U-500-2752_4514` with 20 rounds: 6.32 % flow error without it, 0.048 % with it.
- Of 13 tries on the cases, 6 stood; 4 were refused because the rounds did not stand and 3 at an empty line.

## C7: replay gate on the production build

| | Solved | Taken/refused | Calls | Equal to before, last digit |
|---|---|---|---|---|
| Cases | 29 of 29 | 165/19 | x0.78 | 26 |
| Jobs | 19 of 19 | 115/10 | x0.99 | 18 end states show no difference at the comparison's digits |

The cases whose cost moved; all others are unchanged:

| Case | Taken/refused before | now | Calls before | now | |
|---|---|---|---|---|---|
| bottoms-pump-outruns | 3/1 | 2/0 | 56,622 | 38,398 | x0.68 |
| bottoms-pump-starts | 7/4 | 7/4 | 93,981 | 95,462 | x1.02 |
| header-spillback-opens | 7/4 | 3/0 | 48,071 | 11,789 | x0.25 |
| hydrogen-network-3701 | 11/3 | 11/3 | 1,815,594 | 1,840,325 | x1.01 |
| starved-quench | 4/1 | 4/1 | 1,543,898 | 1,563,733 | x1.01 |
| valves-in-turn | 7/4 | 3/0 | 3,217,873 | 855,462 | x0.27 |

Three cases carry the whole gain: valves-in-turn alone gives 2.36 of the 2.37 million calls saved.

## Lane tests

Picked by `affected.mjs select --since 9c717e511`: 881 classes, no `FULL` line; run without `LanguageFilesTest`. By the run's record, the model step starts in 32 of the 880 classes, `ModelStepTest` among them: those are the classes in which an exact step fails.

| Test | What happened | Proposed |
|---|---|---|
| `DropLegColdStartTest.aLegNothingFlowsThroughStandsOnItsColumn` | **A defect of the step.** The flows stand, the booking from the start ends its 12 rounds without agreeing with its guide, and the step is accepted. The foot fitting reads 2,712, 4,272 and 5,832 K on the next steps, reaches the 6,000 K box, and the island holds | `ConservativeTransport.FromStart` says whether the last booking agrees with its guide; `modelStep` refuses one that does not |
| `BoundPumpTest.aPumpOnBoilingWaterStandsBoundAndHoldsNothing` | It looks for steam in the tee at the ends of eight 20 s slices. Steam still stands there within the slices, none of the ends falls on it | The same 160 s in 40 slices of 4 s |
| `NetworkRegimeTest.aRejectedTrialRestartsFromTheSameConservedStateAtTheSmallerStep` | It forces one failure; the model takes that step, so nothing is rejected | Force the next checkpoint call too, so the model's try fails and the restart is tested |

Tried in scratch classes: all three tests pass with these changes, and the six cases above keep their exact call counts. The jobs were not rerun with them.

## Open

- **The notice's prefix.** "outside data range:" does not describe this notice, nor the amine one. A neutral marker is a small GUI change for the owner to rule on; it is not part of this package.
- In a model step a pump that stands at zero flow is reported `MOVER_LAW`; the exact step says `CLOSED`.
- After a model step an air cooler's share and a bypass valve's target keep their last reading, and asked ports get no new answer for that step.
- A flow valve set above a choked line's flow bounds the line 0.15 % under its cap.
- Not in the model's scope: solids, filters, an empty line's first fill, dry vessels.
- The 2.59 K fitting of `joined-8052_16985` (bottoms-pump-outruns) is not traced.
