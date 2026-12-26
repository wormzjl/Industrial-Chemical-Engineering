# Review of stage A1: the one water chemistry (commits bf7d7966b, 9b4370ab5)

By reading and reasoning. Nothing was compiled and no test was run. The only program run was `aqueous-law.mjs` (`point`, `plan`).
Paths: `L` = AqueousLaw.java, `P` = AqueousPlan.java, `R` = AqueousRecords.java, `S` = AqueousState.java, `LT` = AqueousLawTest.java, `PT` = AqueousPlanTest.java.

## Defects

**F1. An amine on a list without an acid gas gets a home that does not exist** (read: P:96-102, L:434-446, L:462-466)
- `binder[a]` is set only when a gas of the *plan* names the amine in `bound`. A list such as {MEA, HydrogenChloride, Water} has no such gas, so `binder[MEA]` is false.
- `homes` then treats the protonated amine as a taggable ion. It adds it to `tagged(MEA)`, whose `tag` is -1, and leaves only the free amine in `molecular(MEA)`. S:57-60 promises the opposite: "for an amine, bound to no gas (protonated or not)".
- Number (reasoned): 1 mol/kg of MEA with 0.5 of hydrogen chloride puts about 0.5 mol/kg, half the amine, on tag -1. In A2 that is an index error or lost amine.
- The element sum still closes over the three homes. Every homes test uses a list with both gases, so no test sees it.
- Smallest fix: set `binder` from all the records (any master whose `bound` has the amine's compound as a key), not from the plan's masters. Test: MEA + HCl + Water, `tagged(MEA) == 0`, `molecular(MEA) == total`.

**F2. An absent gas's capacity can refuse the whole solve** (read: L:73; SoluteExchange.solve, "Steps 3 to 5")
- The capacity check runs for every master, also one whose total is 0 and which the solve then ignores.
- The network gives a fugacity per mole of 0 for a compound with total 0 (`f = total[e] > 0 && w > 0 ? ... : 0`). The documented `c = H / (F W)` is then infinite, and `solve` throws for any vessel whose list names a gas it does not hold. An island's list is completed, so that is a common vessel.
- Smallest fix: check the capacity only where `total > 0`.

**F3. The pair terms lose their revision** (read: R:91, R:208-216; V3AmineProperties.java:59)
- `pairs(...)` checks `id`, `revision` and `source`, then drops them. `PairTerm` has only two ids and beta.
- Today `V3AmineProperties` puts the amine's revision, which covers its interactions, into `datasetRevision`. From these classes A3 cannot: a changed beta with its bumped revision would leave the identity unchanged, against the rule "a value change bumps the revision of the record that holds it".
- Neither `AqueousRecords` nor `AqueousPlan` gives the revisions of what a plan uses.
- Smallest fix: keep the pair set as a record with id and revision, and give the plan one `revision()` text over the records it picked.

**F4. The cap on the pair terms is not tested** (read: LT:55-59, 90, 123-164, 257, 397)
- The largest amine totals compared with a number are MEA 7.02 (cap 9), DEA 4.08 (6.35), MDEA 8.39 (8.4). Above a cap, only the flag `outsideRange` is checked (LT:397).
- With `state.scale` always 1, or applied twice, every test passes. Size of the effect, from the script: MEA 12, CO2 4 mol/kg, 40 °C gives 68.32 Pa with the cap and 63.47 without (7 %).
- The code itself reads right (L:77, L:409-413, against AmineLaw:206 and 337-338).
- Smallest fix: add states above each cap to `oneAmineAloneIsTheAmineLaw`; AmineLaw has the same cap.

## Risks

**R1. Hydrogen chloride in a vessel: the undamped passes oscillate above about 4 mol/kg** (reasoned from L:98-133 and hydrochloric_acid_pair.json)
- Where most of the acid is in the gas, its fugacity is held and `m = sqrt(K f) / g`. With `2 beta = 0.264` kg/mol and no cap, one pass multiplies an error by about `-0.264 m` (Debye-Hückel takes off 0.08 at 4 mol/kg). Beyond 1 in size, a pass moves away from the answer.
- 4 mol/kg stands at about 2 Pa of hydrogen chloride at 25 °C: a gas with some 20 ppm at 1 bar over a film of water. At 1 atm the answer is about 19 mol/kg and the factor about -5, which needs the step at 1/4.
- A halving comes only every 25 passes, and can be skipped: 25 is odd, so two checks of a 2-cycle compare its two different phases (L:127-130). I expect convergence at 120 to 170 of the 200 passes. This was not run.
- On a tray the total fixes the molality and there is no loop. The random test holds at most 1 mol/kg (LT:258), so no test is near it.
- Options: a cap on this term, or a check interval of an even number. Test first: HCl in a vessel at 2 to 1e5 Pa.

**R2. S39's notice above 3 mol/kg has no place in the records** (read: hydrogen_chloride.json, L:77-78)
- `outsideRange` rises only from the temperature or a master's `pair_cap`. Hydrogen chloride has none, so 10 mol/kg reads as inside the range.
- A `pair_cap` of 3 is not the answer as built: the cap compares with the master's *total*, and in a vessel a gas's total counts every phase, so a dry gas over little water would be scaled for acid it does not hold.
- Without a record field A2 would have to name the compound in code. Option: a limit on the ions' molality, read after the solve.

**R3. Hydrogen chloride is tested at 25 °C and on a tray only** (read: LT:330-347, LT:207)
- Its slope of 9000 K is in no test: a wrong sign or size passes. It changes K by a factor of about 430 from 25 to 100 °C.
- Its capacity is in the random test for the element sums alone; `aVesselAtATraysPressures...` covers ammonia and the two gases.
- Fix: compare the constant with `Reaction.Ionisation.constant` at 40 and 120 °C, and add the acid to the vessel test.

**R4. The share between cations is not tested** (read: LT:227-285)
- One amine alone gives a share of 1, the trace test checks an upper bound, and the random test checks sums and "not above the amine".
- A share weighted by the bases' totals in place of their cations passes the first two; the random test catches it only where a compound then exceeds its amine. No test compares `bound` of two amines, or of an amine with ammonia or sodium, with `[AH+] / sum`.
- Fix: one state of MEA + MDEA + ammonia + a strong cation against the formula, and one with anions beyond the cations against the molecule's part.

**R5. `converged` says nothing about the charge balance** (read: L:121-122, L:150-166)
- `root` returns after 100 steps whatever is left, also when the root lies outside 1e-18 to 1e4. The molalities then stop moving and `converged` is true with open charges.
- Reasoned: it needs over 1,000 mol/kg of free hydroxide at 0 °C, so only a film of water beside caustic. Cheap fix: let `root` report that it ended by its cap.

## What A2 will find missing or awkward

1. **No Henry constant for the caller.** `c = H / (F W)` needs it at every trial temperature of the bound gas's secant. `plan.henry`, `plan.constants` and `state.logConstant` are package-private. Best: a method on the plan or law that takes `F` (Pa/mol), `W` (kg) and T and returns the capacity.
2. **Hydrogen chloride's capacity is `101325 / (F W)`** with the network's `F` in Pa/mol, since its activity is in atm. The plan (2.4, 2.7) says `1 / (F W)` and L:18-20 gives only `H / (F W)`. Taken literally it is wrong by 1e5. The method of item 1 removes the trap.
3. **Little water.** `BoundGas` refuses to read a liquid below 1e-6 of water or above 100 mol/kg of gas (BoundGas.java:21-25); `Speciation` reads any water. The new law has no such limit or flag. One solve must choose, and a skip would now also skip ammonium and chloride.
4. **No answer.** `Speciation.solve` always returns one. This law can return `converged = false` with values that are not finite. The bound gas skips the vessel then; for the ion tags that is new behaviour to decide.
5. **Debts.** A negative total throws (L:72). The caller must clamp it and keep the account, as `SoluteExchange.speciate` does today.
6. **"A base and an acid are both present" (2.6)** has no query. It follows from the signs of the species' protons; the plan could answer it per mask.
7. **A home the system does not list** (`bound(g, a) == -1`, `tag(m) == -1`) still receives moles in the state, and nothing says so. A2 needs a check at the plan's build, or lists that are always complete.
8. **pH** is `-log10` of the activity (L:137); `Speciation`'s is of the molality. Every reader of the network's pH moves by the hydrogen ion's coefficient. The plan's table of moved references does not list it.
9. **The state's owner.** `SoluteExchange` is static and has no place for a state; it must come in as an argument from the engine thread.

## Names in the four classes (the owner's rule)

| Where | What | Verdict |
|---|---|---|
| R:102, used at R:108 and P:126 | `hydrogen_ion` | Allowed: the charge balance is solved over it, and its record is checked |
| P:145 | `Water` | Allowed: the solvent. `CubicPhaseEvaluator.WATER` already holds this text |
| L:49-51, 473-489 | water's molar mass, density, dielectric constant | Allowed: the solvent. A second copy of AmineLaw's until A3 |
| L:36 | 273.15 to 423.15 K, "the range of the constants" | Against the spirit: it is Weiland's and Edwards' range in code. A new constant of another range cannot say so |

No amine, gas, ion tag or service is named in code. Comments name some as examples.

## Notes

- **N1.** LT:117-122 does not state the densities passed to `--density=`, so the 40 states cannot be made again as written. With 0.99218, 0.95835 and 0.94311 g/cm3 (40, 100, 120 °C) three of them come back within about 1e-6. The plan's text still says 1e-12 for this test; it is 1e-10.
- **N2.** `aMadeUpChemistrySolves` checks elements but not charges, though its comment says the balances close. The element balances hold at any hydrogen ion, so the level of a species with a count of 2 (L:204-205) is untested. It reads right.
- **N3.** `Part` and `parts(int)` are public and hand out the cached arrays of a plan that threads share. Only tests in the package use them.
- **N4.** L:110: a master without a molecule in the water takes its capacity without `exp(ln)`, but its species and pressure use that coefficient. They agree while no pair term names such a master; `parse` does not refuse one.
- **N5.** P:244-250 takes the least *cap* for a species of two capped masters; the as-built text speaks of the lower *scale*. No record has such a species.
- **N6.** R:84 refuses a neutral species. The script's made-up set has two, so its proof covers more than the Java law accepts.
- **N7.** R:107-111 demands the hydrogen ion's record but not hydroxide's. Without it, pure water has no anion and the solve ends at the bracket.
- **N8.** The order of the masters follows the list, so two lists of the same compounds in another order agree to rounding, not to the bit.
- **N9.** The rate constant of plan 2.1 is not a field yet, and an unknown field is refused. A3 adds it.

## Checked and found right (read, unless marked)

- All 14 rows taken from AmineLaw and SourWaterLaw, the 24 pair terms (kg/kmol, times 1e-3), sizes, caps, scales; the acid's constant has the form of `Reaction.Ionisation.constant`; 0.132 kg/mol.
- Mass action worked out from the reactions: amine cation `Ka^-1`; carbamate `Kc Ka`; ammonium `Kb / Kw` with no water; ammonia's carbamate `Kc K1` with no water; bicarbonate `K1 a_w`; carbonate `K1 K2 a_w`; hydroxide `Kw a_w`; chloride `K f / h`. Charge is `-p` in every species file.
- The charge balance by levels, its slope, and the bracket with a wrong or missing slope; the closed forms and their slopes for ALONE, PAIR and STAR; the hub's tangents never pass the root.
- GENERAL: the matrix is the second derivative of a convex function, the step descends, the search is bounded, the matrix used for the slopes is a fresh one.
- Zero and `-0.0` totals, capacity 0, no master: no logarithm or division of 0. A NaN ends in bounded loops with `converged = false`.
- Homes with both gases listed: every element closes; carbamate + share is at most carbamate + cation, so at most the amine; the share is exactly 1 with one amine and no other cation while the cations cover the anions; the split is continuous as an amine or ammonia goes to 0.
- The sub-plan cache: final fields, an atomic array, equal builds, at most 2^masters entries (128 for all seven of today's). No allocation in `solve` once state and mask are known. No array in the plan belongs to a unit.
- Every `exp`, `log`, `log10` and `pow` is DeterministicMath's.
- The matrix test equals the script's `plan MDEA NH3 CO2 H2S`. Tests 1, 3 and 5 of the plan are there with their bounds; 2, 4 and 6 are there with the gaps named above.
