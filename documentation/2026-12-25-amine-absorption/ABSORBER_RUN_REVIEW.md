# Code review: running absorber, 200 bar, duty continuation, high-pressure flash

Batch `2026-12-25-amine-absorption`. A fresh reviewer's read of the column thread's second part, filed by the main thread on
2026-12-26. The thread that works a finding off adds its state to the table.

Commits `7cbb5b747`, `86e704d9f`, `50aa20f41`, `0d1cfdf60`, read 2026-12-26 at `ef3a07299`. No Gradle, no test, no Java was run.
**read** = seen in the code at the line given. **computed** = worked out here by hand (Peng-Robinson with no pair constants, or the read formula). **candidate** = reasoned, not verified.
Paths are under `src/main/java/com/wormzjl/icheme/science/column/v3/` unless a longer one is given.

## 1. Summary

Two defects, eight risks, seven notes. Conservation: no fault found.

**Most important**
- F1: `settled` ignores an acid gas that was absent from the last profile. The unit then keeps a table on wrong efficiencies.
- F2: `settled` compares the profiles of two different requests and never compares the efficiencies used with the ones implied.
- F3: the flash answers LIQUID when neither one-phase test gave an answer. The new density rule takes away the start that covered this case.
- F6: the last start multiplies the work of an unsolvable request by up to about 4. Its deadline replaces the typed failure.

**By question**
1. Running absorber. At a constant request the calls repeat the first solve's passes, with the same limits (read). F1, F2, F9, F14 and F15 are the gaps. No static mutable state (read).
2. 200 bar. `MAXIMUM_PASCAL` was the only place of the 75 bar figure in code and tests (read); the plan names it as history. Refusal text: F13. Low-pressure assumptions: F10. Documents: F12.
3. Duty continuation. It never returns an answer for another duty: the last step is the request itself, and `calculateBranch` solves and audits the request again (read, `V3AqueousRoute.java:95`, `V3ColumnCalculator.java:321,612`). It runs only after a failure, so a request that solved before is bit-identical (read). It is bounded: 2 requests, 2 duties, 3 steps. On failure the first failure is returned unchanged, except on cancellation (F6). Crude columns and absorbers never enter it (read, `V3ColumnCalculator.java:291-294`).
4. Flash rule. "Under its dew point" is a fugacity test (`firstSolution`), and its algebra is right (checked by hand). Three fixed thresholds stand beside it: `aqueous`, `DENSE` 0.5 and `DRY_SUM` 0.5 (F3, F4, F5). No hydrocarbon column reaches the class (read).
5. Exact results: section 3. Crude columns are bit-identical. For regenerators and strippers it is likely, not proven (F8).
6. Tests: section 4.

**Mass and energy on a tray (read).** The trays' equations use fugacities, not this flash. The flash gives a feed's enthalpy and vapour share, the seeds, the condenser audit and the idle test. A wrong phase loses no moles: the balances use the feed's own flows. It gives the feed the enthalpy of the wrong phase, so the column closes on a wrong feed enthalpy.

**Not judged without a run**
- How often F2 to F5 happen, and their size in ppm or watts.
- Whether any regenerator or stripper moves in its last digits (F8).
- The time of a failing request against the 45 s deadline (F6).

## 2. Findings

| # | Severity | File and line | Fault | Scenario | Proposed fix |
|---|---|---|---|---|---|
| F1 | defect | `V3AbsorberEfficiencies.java:216`, `:170` | read: `moved` skips a gas whose flow in the last profile was 0. A gas that appears counts as no movement | The compound is on the axis, its flow was 0. The gas then brings 20 mol/s of H2S and no CO2. `from[c]` is 0, so `moved` = 0. Without foaming `settled` is true (read). The warm start is refused (drift over 15 %), so the solve is cold, but on efficiencies read at zero partial pressure. There the enhancement limit is infinite (`TrayRateLaw.limit`), so the liquid film has no resistance and the H2S efficiency is too high (candidate for the size). By plan section 5 nothing asks again | Count a gas with `from = 0` and `to > 0` as moved by 1 |
| F2 | risk | `V3AbsorberEfficiencies.java:148-150`, `:170`; contract in `V3AbsorberRun.java:28` | read: in a first solve `moved` compares two passes of one request. In `solveOn` it compares the last request's profile with this one's. The change of the request and the lag of the efficiencies are one number and can cancel. The efficiencies taken and those implied are never compared | The branch's own test has a first call at under 0.7 of the true H2S (0.82 mol/s), so under 0.57. If the state before had left about the same amount, `moved` is under 5 %, `settled` is true and the result stays a third short (candidate). The other way round, a 10 % richer gas on unchanged efficiencies asks one solve too many | With a start, also ask that no efficiency differs from the implied one by a set amount (for example 0.01), or never settle where the last request differs from this one |
| F3 | risk | `thermo/V3AqueousProperties.java:545-547`, `:279`, `:450`, `:290` | read: a vapour trial with at least `aqueous` water and amine and Z under 0.5 now throws. For a feed that is mostly water at high pressure this removes `firstLiquid` and also `ofASplit`, which reads the vapour's coefficients at the feed's composition. Only the bubble test's starts are left. If that test does not settle, line 290 returns LIQUID with no warning | Water with 15 % methane at 303 K and 145 bar has one root, Z = 0.13 (computed), so `ofASplit` always throws there. If `firstVapour`'s Newton stops, the answer is one liquid with all gas dissolved, and its enthalpy enters the energy balance (candidate; the author's 9,720 mixtures show no failure, but this path would not be a failure) | In `ofASplit` read the vapour at the rest of the gas, not at the whole feed. At line 290 return LIQUID only where the bubble test ended on a dense, water-like vapour; else throw |
| F4 | risk | `thermo/V3AqueousProperties.java:353-376`, `:270`, `:276` | read: `firstPhase` refuses a result that is the feed itself (`COLLAPSED`). `firstSolution` has no such test and no test that its liquid is at least `aqueous` water and amine. On the feed's own composition its sum is 1 to rounding, and `sum <= 1` returns VAPOR before any split is tried. Also `composed(-1)` shifts the gases by ln(sum), which is right for water and amine only; that is a poorer start, not a wrong answer | Hydrogen with 2 % water and no acid gas, so that liquid and vapour coefficients are the cubic's on one root: a Newton that ends on the feed gives "vapour" or not by the last bit (candidate) | Apply the same `COLLAPSED` test and return `unsettled`; ask `share >= aqueous`. Shift only water and amine in `composed` |
| F5 | risk | `thermo/V3AqueousProperties.java:344`, `:288` | read: where `firstLiquid` does not settle, its last sum under 0.5 skips `firstSolution`, and after failed splits the answer is VAPOR. The sum is of an iterate that solves nothing. So here the phase rests on a fixed threshold, not on a fugacity | A wet gas over its dew point whose first Newton stops at a sum of 0.4, and whose splits do not settle: "vapour", and its water enters as steam. The feed enthalpy is then high by about 43 kJ per mole of water that should have condensed (candidate) | Run `firstSolution` whenever the first test does not settle. Keep `DRY_SUM` only where that one does not settle either, or remove it |
| F6 | risk | `V3ColumnCalculator.java:316-324`; `V3AqueousRoute.java:53-54,90-104` | read: a failed request now runs up to 2 requests x 2 duties x (direct + up to 4 grids + 2 steps), each up to 128 iterations. For 16 trays that is up to 3,584 more, against about 1,280 for the two cold chains before (computed upper bounds). A start that is found but not accepted runs the cold chain again. A cancellation leaves `calculateChemistry`, and the typed failure in `outcome` is lost. On the sheet a failed warm solve and then the learned route's classical backup each run it (`plant/column/ColumnSolve.java:372-373`) | A running stripper with no solution: before, NONCONVERGENCE with its text. Now the 45 s deadline (`IChemE.java:87`) can end it (candidate). `ColumnOperation.java:1354` takes a deadline as transient, waits 30 s, solves all of it once more and then shows the deadline as the reason | Catch the cancellation around the last start and return `outcome`, as `V3HydraulicPublish` keeps its accepted answer. Give the last start its own allowance in control polls |
| F7 | defect | `V3ColumnCalculator.java:321`, `:679`; `runtime/fluid/ColumnOperation.java:1338` | read: the answer is published by `warmStartPass`, so its path is `warm/aggressive` or `warm/drift-spec`, on a request that had no warm start. No event names the other duty, and the iteration count is that of the last short pass. `ColumnOperation` sets `r.warm` from the word "warm" in the path (I did not trace its readers) | The first solve of the stripper at 3 bar, 2 MW, 80 °C reports a warm solve of a few iterations after hundreds. The sweep's "median and at most" iterations leave this work out, and the project judges cost by counters | Give the pass a path of its own, `cold/aqueous/duty-continuation`, and one event with the duty it came from |
| F8 | risk | `thermo/V3AqueousProperties.java:344`, `:273-277` | read: `firstSolution` runs at any pressure where `firstLiquid` does not settle. If it settles, a new start goes into the list, in some cases first. The split then closes on another path: the same answer to 1e-12, not the same bits | A flashing feed of a regenerator at 2 bar whose drop test did not settle before: the feed's enthalpy moves in its last digits, and the column with it (candidate). The README says that up to 10 bar no answer moved; it does not say to the bit | Compare the stored regenerator and stripper references to the bit once, or add `firstSolution`'s start after the old ones |
| F9 | risk | `V3AbsorberRun.java:65-68`; `V3ColumnCalculator.java:699-726` | read: `serves` checks trays, component axis, efficiencies and foaming. It does not check pressure, diameter, flows, temperatures or strong ions. Another amine is excluded, since the axis names it. Where the drift is over 15 % the solve starts cold, but still on the old efficiencies and carry-over. Nothing but `settled` tells the caller | The same column moved from 47 to 145 bar: one cold solve on the efficiencies of 47 bar | With F1 and F2 corrected this is enough. Else drop the lagged values where the warm start is refused |
| F10 | risk | `V3TrayHydraulics.java:243-249` (`vaporDensity`); `masstransfer/TrayRateLaw.java` (`films`, `limit`); `V3AbsorberEfficiencies.java:262-276` | read: the hydraulics take an ideal-gas density. The rate law takes the gas flow with Z, but its partition He/(RT) without Z, and it divides a partial pressure, not a fugacity, by the Henry constant. All are older than these commits; 200 bar makes them larger. The equilibrium itself does use the cubic's vapour fugacities (read) | Computed at 45 °C. Hydrogen loop, 145 bar: Z 1.05, flood 2 % low. 30 % CO2 in methane, 145 bar: Z 0.74, flood 16 % high. H2S fugacity coefficient at 145 bar: 0.79 in hydrogen, 0.47 in methane, so in methane the interface gas reads 2.1 times too high and the H2S efficiency low (candidate for the size) | No change for the three hydrogen loops. State it beside S31 for a natural gas treater, or pass the model's Z and fugacity to both, which moves results |
| F11 | note | `V3AqueousRoute.java:37-42`; `V3ColumnCalculator.java:328`, `:652-654` | read: a `V3ThermoException` inside a rung (a flash that did not converge) is published as PROPERTY_OUT_OF_RANGE. That code is not in `UNSOLVED`, so the last start is not tried | A stripper whose cold start meets one refused flash ends as "property out of range", though it is inside the range | Type a numerical refusal after admission as NONCONVERGENCE for columns with chemistry |
| F12 | note | `AMINE_ABSORPTION_PLAN.md:440` (S31); `ABSORBER_EQUIPMENT_PLAN.md:242`; README | computed: exp(vP/RT) is 1.07, 1.21 and 1.30 at 50, 145 and 200 bar. So the true pressure is 21 % and 30 % **above** the shown one, and the shown one reads low by 17 % and 23 %. The code comment "about a fifth low" is near enough. The README names eight pressures up to 250 bar for the 324 absorbers, the plan seven up to 200 | The owner's veto on S31 rests on these figures | Correct the wording, and use one list of pressures |
| F13 | note | `V3OperatingDomainValidator.java:94-95` | read: above 200 bar the text is "Resolved maximum pressure ... Pa(a) exceeds this dry package's maximum of 2.0E7 Pa(a)", code PROPERTY_OUT_OF_RANGE. A column of amine solution is not a dry package, and players read bar. A marched profile that passes 200 bar only at the bottom is published on the set drop with a warning, not refused (`V3HydraulicPublish`, `isAdmissible`) | A request at 205 bar | "The column's 205 bar is over the amine model's 200 bar" |
| F14 | note | `V3AbsorberEfficiencies.java:164-168` | read: where the rate law refuses the new profile, the answer keeps the efficiencies it was given and says `settled` = true. In a running unit these can come from a state many solves back, and they go on to the next call. A notice says so each time | A tray outside the law's input after a step in the gas | In a run return `settled` = false, or null efficiencies so that the next call is a first solve |
| F15 | note | `V3AbsorberRun.java:22`, `:45-49` | read: `Lagged` holds 2(n+2)c + 2(n+2) doubles of profile and 3n+1 lagged numbers; the profile's request holds another 3n+1 (those it was solved with). For 15 trays and 12 components that is 442 + 46 + 46 = 534, the lagged ones boxed (computed). A column already keeps such a seed; the plan counts 3n+1 only. Also: a typed refusal (pressure, no gas) on lagged values is asked twice, and `passes` says 2 | 534 numbers a column | Accept, and correct the plan's count. Skip the first solve after INVALID_INPUT, INFEASIBLE_SPECIFICATION and PROPERTY_OUT_OF_RANGE |
| F16 | note | `V3ColumnCalculator.java:320-322` | read: for the request without reflux, a solved column whose condenser would condense a little is recorded in a new `CondenserAttempts` and dropped. `calculateFromSeeds` uses the same find as a start for the column with reflux | A stripper just under the switch: solved without reflux from another duty, then reported as failed (candidate) | Keep the attempts object and try `refluxedStart` once more |
| F17 | note | `thermo/V3AqueousProperties.java:355`, `:463`, `:504-505` | read: a residual that returns infinity leaves `out` as it was. A difference probe that lands there fills one matrix column with the numbers of the column before. The step is then wrong, and the halving refuses it | One lost iteration, or a stop and a false "not found" near the edge of a solution | Refuse the column where the probe returns infinity: probe the other way |

## 3. Exact results

| Changed line | Who reaches it | Effect |
|---|---|---|
| `V3ColumnCalculator` `calculateChemistry`, `UNSOLVED` | Columns with chemistry and a condenser | Success returned at once: bit-identical (read). A crude column goes to `calculateBranches`: untouched (read) |
| `V3AqueousRoute.fallback` made generic | Chemistry and absorbers | Same code, bit-identical (read) |
| `MAXIMUM_PASCAL` | Regenerators, absorbers | Read in two range comparisons only (`V3OperatingDomainValidator`, `isAdmissible`). Up to 75 bar both answer as before: bit-identical (read) |
| `V3AbsorberEfficiencies` | Absorbers with chemistry | Without a start the passes, the stop rule and the notices are the old ones: bit-identical (read) |
| Flash: `mayBeLiquid` | Regenerators, strippers, absorbers | No change for a feed with at least `aqueous` water and amine (read). Under it, a mixture that was a liquid is not one now. For sour water that is under 20 % water, which can be real ammonia liquor; no column's feed is that (candidate) |
| Flash: `DENSE` | The same | At 1.5 to 3 bar water keeps a vapour root of Z 0.97 (computed, 303 K, 2 bar), so the rule does not act there. At 313 K the root is there at 10 bar and gone at 20 bar (computed) |
| Flash: `firstSolution` | The same | Not proven to the bit: F8 |
| Everything else in the four commits | None | - |

**Continuity in the feed.** At a bubble or a dew point the split's share goes to 0, so phase and enthalpy are continuous (read). At `solvent = aqueous` the answer can jump, but only for a mixture that is half gas and still tests as a liquid, which amine solutions are not (candidate). F3 to F5 are where a jump can come from. The README reports one loop gas of 155,520, on its dew point, that is still refused: the solve then fails as PROPERTY_OUT_OF_RANGE (read, F11).

## 4. Tests

| Test | Proves its name? |
|---|---|
| `theFirstCallIsTheFirstSolve` | Yes, to the bit |
| `singleSolvesReachTheFirstSolvesAnswer` | Yes, for one step whose first call moves the gas far. It cannot show F1 or F2 |
| `theLoopOfAResidueHydrotreater` | Yes for 145 bar. At 205 bar it checks the code, not the text |
| `anotherColumnsValuesAreNoStart` | For trays, axis and foaming. Not for pressure, diameter or flows (F9) |
| `aStartThatFailsGivesWay`, `withoutChemistryEveryCallIsOneSolve` | Yes |
| `aStripperAtTheEdgeIsReachedFromAnotherDuty` | Partly: it checks the answers, not that the other duty was used, nor that the result's own duty is the 2 MW asked. It stays green if a seed solves them later |
| `aLoopsGasIsAVapourAndItsWaterALiquid` | Phases and shares only: no equal fugacities, no enthalpy |
| `aPhaseIsKnownByItsRoleAtAnAbsorbersPressure` | Yes, at 70, 145 and 200 bar |

No test for:
- a gas that appears (F1), or a changed request whose treated gas stays the same (F2);
- a rate law that refuses in a run (F14);
- the failure text, the path label and the cost of the last start, or a cancellation inside it (F6, F7);
- regenerators and strippers to the bit across the flash change (F8);
- the flash across a dew point or across `aqueous`, and the new flash rules on sour water;
- a column between 145 and 200 bar. The sweeps are left out of the lane.
