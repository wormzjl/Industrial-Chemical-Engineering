# The two columns that do not start on U-400's oils: cause and proposal

2026-12-29. By reading, by the plant thread's stored runs and by a hand model. Option A is approved and written (section 7), not compiled and not run; sections 2 and 3 describe the code before it (`8f2e92f22`). The cases are S and F of `HYDROPROCESSING_REALISM_PLAN.md`, section 6.7 (on the plant's branch).

**In short**
- **Both columns exist. What fails is their cold start, and in both for one reason:** the first seed gives every tray the feed's own composition, and this feed has no vapour root at the seed's temperatures. "Vapour" then returns the liquid, every K is 1, and the seed separates nothing.
- **S** ends there: the first grid (4 trays, no steam) is a column of one fluid from the condenser to the sump. The 8 trays are never tried. The rise in pressure does run, and its anchor at 0.2 MPa ends on the same root.
- **F** starts with four of its six nodes so and two separated. Newton has to take the residue out of the upper trays through some 20 e-folds, and stops on the way. A feed 2.6 K hotter solved in the plant thread's run; on the plain chain it fails too (section 8).
- **Proposal: a K for the seed that does not need a vapour root** (option A), in the seed's own stage. It makes the rise in pressure and the hotter dry start candidates for removal.

**Marks.** *Measured*: in a stored run. *Read*: in the code. *Computed*: by the hand model (`tmp/heavy-end/`, Peng-Robinson on the package's constants, not the mod's solver). *Candidate*: not established.
Classes are under `science/column/v3/`. Stored runs: the plant thread's `tmp/r-sizing/aud.txt`, `col2.txt`, `col3.txt`. They hold S on 12 trays with its feed on 4, not on 8 trays.

## 1. The physics

**What the feed is.** 82 mol/s, 31.5 kg/s; an eighth of its moles is crude_pc10 to pc12 (boiling at 595, 692 and 822 °C).

| At the feed tray *(computed)* | S, 0.301 MPa, 311 °C | F, 0.173 MPa, 360 °C |
|---|---|---|
| Vapour without steam | 3.0 %, 2.5 mol/s | 10.9 %, 8.9 mol/s |
| Vapour over the steam | 18 %, 14.8 mol/s | 46 %, 38 mol/s |
| pc12 in that vapour, share of its feed | 4e-10 | 7e-8 |

**S at rest** *(computed, flash cascade, closed to 0.001 mol/s)*: off gas 1.7, distillate 8.2, bottoms 72.0 mol/s.

| Tray | °C | Liquid, mol/s | Oil vapour, mol/s | Vapour, % of the tray's oil |
|---|---|---|---|---|
| 1 | 247 | 10.6 | 18.1 | 63 |
| 2 | 281 | 8.5 | 20.5 | 71 |
| 3, feed | 308 | 84.6 | 18.4 | 18 |
| 8 | 305 | 79.6 | 9.7 | 11 |
| sump | 300 | 72.0 | 7.6 | 10 |

Tray 2 is two phases, and so is every other. The 0.8 to 2.5 % of vapour in the audit's text is another fluid's: the unseparated feed's at the seed's temperature.
"Tray 2" in the audit's text is the *first* tray under the condenser: it counts the condenser as 1 *(read, `trivialRootText`)*.

**F at rest.** At reflux 4 it is measured: off gas 2, naphtha 10, bottoms 70 mol/s at 304 °C. At reflux 2 the same column with a feed at 1.9 bar instead of 3.3 is measured too: 2, 16 and 64 mol/s at 311 °C. Its feed is 2.6 K hotter at the tray, 362.5 against 359.9 °C *(computed)*. The hand model has not settled on the 24 trays; nothing is taken from it here.

**The 4-tray columns without steam, which the ladder asks first, exist too** *(computed, closed)*: tray 1 of S at 239 °C with 90 % vapour, of F at 251 °C with 65 %.

**Where the whole feed has a vapour root** *(computed: the vapour side's limit of the isotherm)*

| °C | 45 | 98 | 151 | 205 | 234 | 258 | 297 | 311 | 360 |
|---|---|---|---|---|---|---|---|---|---|
| Highest pressure, bar | 0.35 | 0.53 | 0.78 | 1.10 | 1.32 | 1.53 | 1.92 | 2.08 | 2.74 |
| Without pc10 to pc12 | 0.51 | 0.78 | 1.13 | 1.61 | 1.93 | 2.23 | 2.81 | 3.05 | 4.04 |

The code's note names a diesel that loses its root from 3.6 bar up at 150 to 170 °C. Here it is 0.8 bar there.

## 2. S through the solver

1. **The seed** *(read, `V3ColumnInitializer`)*: temperatures in a straight line from the condenser's to the feed's over the nodes; the feed's composition everywhere; K = φ(liquid) / φ(vapour) of it (`phaseRatios`). With one root both are the same number. Replayed *(computed)*: **K = 1 for every component on all six nodes**.
2. **Nothing in the seed notices.** The traffic grid takes the candidate with the smallest sum-rate mismatch, and a column that separates nothing has none: 2e-16. The bubble-point step finds a slope of zero and leaves the temperatures *(read)*.
3. **Newton stays there** *(measured)*: 6 and 7 iterations to residuals under 1e-12. In a neighbour the solved condenser vapour at 45 °C holds 0.61 mol/s of pc12, and the first residual at 0.2 MPa is already 4e-14: the seed *is* the root.
4. **The grid's own rescue is skipped.** One fluid also fails the condenser's check, so the pass counts as a phase mismatch: no correction, no recovery, and the all-liquid condenser is not tried *(read, `stages`, `correctCondenserPhase`, `allowsColdRecovery`; the event "phase transition unavailable" is measured)*. The recovery would not help: it projects the failed state with the same `phaseRatios` *(read)*.
5. **The hotter dry start runs and ends at 4 trays too** *(read: the feed is under its 4 % of vapour)*. Its feed is at 462 °C, and four of six nodes still start on one fluid *(computed)*.
6. **The rise in pressure runs.** `allowsPressureRise` is false only after a heat bound. The anchor's pressure is **typed, 200 kPa**. Its own cold chain ends on the same root in its first grid *(measured: a second refused audit follows the first, and the condenser flash in it moves with the pressure in the 5 bar case, 0.0083 to 0.0129)*. The rise then gives null and **the caller returns the first chain's failure**, so the message never says that it ran.
7. **A lower anchor does not cure it**: the seed's coldest tray asks for 0.5 bar, its condenser for 0.35 *(computed)*.

So the text "rejected the converged candidate" is right to refuse, and is about the 4-tray column without steam.

## 3. F through the solver

1. **The same seed, half of it** *(computed)*: nodes 0 to 3 at K = 1, nodes 4 and 5 separated. pc12 in the vapour is 0.36 of its feed on node 3 and 6e-11 on node 4 under it. Without pc10 to pc12 the feed tray has its root (1.93 bar against 1.61) and starts separated: this fits the plant thread's 6 of 6 *(candidate: the link itself is not run)*.
2. **What has to sink** *(computed, the 4-tray column's answer)*, as shares of the feed: tray 1 holds 1.6e-7 of pc10, 3e-11 of pc11, 3e-18 of pc12; tray 2 holds 3e-9 of pc12. The support's floor is 1e-10. So **pc11 and pc12 on tray 1, and the residue in the condenser**, have to pass under it, from 0.1 to 0.4 at the start.
3. **The refresh** *(read)*: a rung of the ladder does go through it. `STALLED_SUPPORT_FLOOR` counts as a release: full budget, not counted as a stall, but at most 3 refreshes (1 at the running column's closure), and it ends at once where the refreshed support is the same. The recovery then does it once more. So up to 8 Newton attempts stand behind the one message. `INTERMEDIATE_RUNG_BUDGET` has no part: it serves only the steam ramp's inner rungs.
4. **The singular system, a candidate:** a tray of one fluid is singular by itself. Its equilibrium rows, weighted by its composition, add up to zero, and its split between "liquid" and "vapour" is free. `sank()` asks only whether *any* point has sunk, so the attempt blames the floor. The baseline's lines decide it.
5. **Why reflux 4 passes, a candidate: chance.** The two seeds are alike: the same four nodes at K = 1, pc12 at 0.46 against 0.36 *(computed)*. Measured over the feed's temperature:

| Feed, °C | 350 | 360 | 360 at 1.9 bar | 370 |
|---|---|---|---|---|
| Reflux 2 | fails, 128 iterations | fails, 4 | **solves** | fails, 1 |
| Reflux 4 | fails, 18 | **solves** | | **solves** |

## 4. Cures

**A. The seed's K where a node's two phases are one fluid. Recommended.** In `phaseRatios`, the one place that makes the seed's K: where a node's K are all 1 to rounding, take Wilson's K at that node's temperature and pressure instead, as the feed's flash starts (`V3FeedFlash`) and as the still's column does. The next sweep has two compositions, and the vapour's has a root: 6 bar and more on every node of S and F *(computed)*.
- No threshold and no word of heavy oil: one fluid is what the audit already refuses.
- The recovery's projection uses the same function, so it then leaves the root instead of keeping it.
- It changes the start of every column whose seed has such a node; crudes near 2 bar are likely among them *(candidate)*. Their answers may move within the closure, and iteration counts will. To be stated with old and new values.
- *A2, another source:* the feed flash's own two phases at the node's temperature. No new call in the seed, but it needs a feed that splits, and it gives the residue 10 to 1e5 times less volatility on the cold nodes *(computed)*. Second choice.

**B. A trial step onto one fluid is a rejected step.** In the line search: a candidate with a tray whose phases have become one fluid is shortened, if its last state had two. A numerical guard, never a hold. It costs one comparison per tray and trial. It keeps a good start from falling back; it does not make one. **Only if A's runs show such a fall.**

**C. The rise's anchor from the fluid's own limit, not typed.** Not recommended: S would need an anchor under 0.5 bar, a vacuum column to start a stripper.

**D. For F alone, more refreshes or a finer `sank()`.** Not proposed: a number fitted to one case, on a system that A takes away. If F still stops after A, its baseline lines say where.

**What A may remove**, each as its own step with the tests that brought it:
- the rise in pressure: `solvePressureRise`, its anchor, five constants, three entry points of `V3ColumnCalculator` and the second road in `ColumnSolve` (`V3StripperStartTest`; its case for the rise asked alone would go);
- the hotter dry start, `dryStartKelvin` (U-500's T-501). It may stay needed: it also answers a feed with hardly any vapour.

## 5. The tests, written and not built

`V3HeavyFeedStartTest`, the feed table as stored input:
- `aStripperOfAHeavyOilStartsCold`: S, bottoms 72 ± 3 mol/s, every tray separated, no residue in the distillate;
- `aFractionatorOfAHeavyOilStartsColdAtALowReflux`: F, bottoms 64 ± 3 mol/s, the same.

Both are expected to fail today, with path, events and refused checks in the message. Their feed is at its tray's temperature, as the simulator's column block gives it. They take the simulator's backup chain.

## 6. Baseline runs for the next Gradle turn

Nothing with a rule off. One class at a time, `columnGates --tests`, after `testClasses`. On the tree before A, once: `git checkout --detach 8f2e92f22`, then back to the branch.

| | Run | What it settles |
|---|---|---|
| 1 | `V3HeavyFeedStartTest` | both fail as section 6.7 says, from the stored table alone |
| 2 | `V3HeavyFeedBaseline` (`tmp/heavy-end/`, copied beside the test for the run, then taken out): S, F, F at reflux 4, F 2.6 K hotter, each at the simulator's and at the running column's closure | one line for each attempt: support refreshes, points kept, iterations, residual; before and after it each node's temperature, largest x − y and sunk points |

Run 2 answers: that S's first iterate has x − y = 0 on every node, F's on four; whether F's singular attempts still hold a tray of one fluid; how many refreshes it spends; that the anchor at 0.2 MPa is S's second chain; whether the running column's closure fails too, which no stored run says.

After A, and only then: the two tests, `V3StripperStartTest`, `V3VacuumStartupTest`, `V3ColdStartTest`, and what `select` picks.

## 7. Option A as written

- **Where:** `V3ColumnInitializer.phaseRatios` itself. Its callers are the first seed of a grid without steam (once, and twice in each of its sweeps) and the material projection, which serves the recovery and the step to the next grid. A node the topology gives one phase keeps its 1.0.
- **What:** a node whose liquid and vapour are one fluid takes Wilson's K, bounded as the others (`boundedRatio`).
- **"One fluid" is the audit's question**, by the audit's own two functions and constant (`V3AcceptanceAuditor.apart`, `oneRoot`, `ONE_FLUID` 1e-7, taken out of `interiorPhaseIdentity` with its result unchanged). The exact case, every ln K at 0, would miss the seed: its two compositions are normalised from different amounts and differ by 2e-16 *(computed)*.
- Two differences from the audit. The flash is not asked: a seed's node has to start as two phases whatever its feed does. The water in the vapour is not counted: the ratio is the oil's own, and over steam an oil on one root has none either.
- **Wilson's K** comes from the function the feed flash calls, through `V3ThermoModel.wilsonRatios`. A model without one answers null and keeps its own ratios: the water trays', whose liquid and gas are never one fluid.
- **Not touched:** the learned start's features (their anchor is the material-closed seed, which asks for no ratio), the residual, the audit's verdicts, the rise in pressure, the hotter dry start.
- A third test, `theFirstSeedOfAHeavyOilGivesNoNodeOneFluid`: every node of both first seeds has two compositions.

**Open, not in this step:** where the rise in pressure ends without an answer, the caller returns the first chain's failure, so the message does not say that the rise was tried.

## 8. Option A as run, 2026-12-29: both columns solve, three pinned tests fail, ruling asked

**Before (`8f2e92f22`), measured.** S is refused by the audit (tray 2 one fluid). F does not converge at 4 trays. F at reflux 4 and F with a feed 2.6 K hotter fail too. Each at both closures.

**With A (`b169223c9`), measured.** The three tests pass, and all eight probe cases solve on `cold/stage-continuation`, with no rise in pressure. Of the 1,695 tests picked since `e823c20b5` four fail; one is the Chinese text that waits for the translation commit.

| Test | What it pins | Before | Now |
|---|---|---|---|
| `V3ColumnCalculatorTest.fiftyCelsiusPartialCondenserSeedIncludesEthaneInLiquidAndEquilibriumBalances` | each component balance of the seed within 1e-9 mol/s | 1.1e-13 at most | 1.5e-8 at most, 7 of 576 rows over |
| `V3BlockJacobianAssemblerTest`, `capped-condenser` | the seed's condenser vapour reaches the steam's cap | vapour 180 mol/s | 35 mol/s, cap not reached |
| `V3CondenserPhaseTransitionTest`, cutoff 0 | a condenser phase transition on the way | recorded | none; the column solves, two-phase, accepted |

**What the first shows** *(measured, the seed alone; the old figures from the old initializer class over the same build)*: the seed's inside flow runs away on many trays.

| Medium crude, first seed | Largest liquid flow before, mol/s | Now |
|---|---|---|
| 30 trays, 250 kPa, 725 mol/s of feed; 13 of 32 nodes start on one fluid | 1,053 | 6.6e7 |
| 30 trays, 110 kPa; one node starts on one fluid | 3.5e7 | 4.4e7 |
| 4 trays, 110 kPa | 1,037 | 1,322 |

So the runaway is older than A; trays of one fluid hid it at 250 kPa. Most chains start at 4 trays. The literature preset's warm start begins at 15: 280 band factorizations for 204 *(the old figure from a run before later column commits, so A as its cause is a candidate)*.

**Options** (ruled: A, the mechanism and a probe first, section 9): (A) keep the seed's K and bound the inside flow in the search of the seed's traffic; the bound is an assumption, to be proposed after a probe of good seeds; (B) keep it and restate the three pins; (C) take it out. Proposed: A, and the third pin restated as solved, two-phase and accepted.

## 9. The runaway: a sweep that stops too early

**Mechanism** *(measured, medium crude at 110 kPa on 30 trays, before section 7's cure)*. The seed starts on a straight line of temperatures, 323 to 638 K, with constant overflow. On that line one cut has K V/L under 1 above tray 9 and over 1 below it: it rises from below, falls from above and leaves at neither end. The tray balances then hold only with a circulation: 94.5 mol/s fed, 3.4e7 on tray 9. The balances are right; the temperatures are not.
The seed's sweeps move each tray to its bubble point. They end at sweep 0: the energy balance on these first compositions gives a negative vapour product, no candidate is left, and the first guess stands. A tray of one fluid has K = 1 and traps nothing, which hid it at 250 kPa.

**Probe** *(measured in scratch copies, with section 7's cure)*: the largest inside flow over the feed.

| Seed | First guess | As it ends now | Sweeps carried on |
|---|---|---|---|
| presets, medium crude and methane, 4 trays | 1.8 to 7.2 | 1.8 to 10 | 1.1 to 3.5 |
| the residue unit's columns, 4 trays | 1.1 to 1.5 | the same | 1.2 to 1.5 |
| medium crude, 250 kPa, 30 trays | 9.1e4 | 9.1e4 | 1.0 |
| medium crude, 110 kPa, 30 trays | 6.1e4 | 6.1e4 | 1.5 |

**The cure, before it was written** (section 10): where the energy balance gives no traffic, the sweep searches the constant-overflow grid again with the present K and goes on (`refinePartialCondenserTraffic`). No bound and no new number; total reflux keeps its rule. With it all 36 columns tried solve, and the worst balance row is 2.3e-13 mol/s. Without section 7's cure the fractionator solves and the stripper still fails, so both stay. Cost: up to 100 sweeps, about 7,000 property calls for a seed of 4 trays *(computed from the code)*.
**The pins**: 1 should pass as it is. 2 needs less steam in its fixture. 3: the path lives, the four 40-tray presets take it; the 110 kPa column starts two-phase now, so the event moves to the medium crude.

## 10. The sweeps go on (2026-12-29)

Written as section 9 has it (`constantOverflowGrid`, main thread's ruling of 16:44) and run: the picks since `e362c5fd3`, 2,866 tests, only the known Chinese text fails. The three `V3HeavyFeedStartTest` pass.

**The pins**
- 1, the seed's balance to 1e-9 mol/s: passes, not touched.
- 2, the capped condenser's Jacobian: 1 mol/s of steam for 2. The seed's condenser vapour is 36 mol/s where it was 180, and carries 1.86 mol/s of water, so all of the 1 leaves as vapour.
- 3, the condenser's transition: asked of the medium crude on 40 trays, whose overhead flashes to 5 % vapour. The 110 kPa column is stated as solved, two-phase and accepted.

**Moved references** (before both cures, with section 7's alone, now)

| Figure | Before | Section 7 | Now | Bound |
|---|---|---|---|---|
| literature warm start, band factorizations | 204 | 280 | 203 | over 0 |
| heavy crude preset, polls | 646,189 | 641,566 | 641,675 | 4,000,000 |
| oil sand dilbit preset, polls | 554,781 | 554,157 | 556,354 | 4,000,000 |
| reflux water base case, polls | 124,414 | 123,972 | 123,601 | 40,000,000 |
| dry draws, checkpoints | not kept | 399,202 | 374,180 | 1,000,000 |

The columns' flows, temperatures and duties are the same to 1e-7 of themselves in every solved case that prints them; closures move at rounding level.

**Cost of one seed**, property calls (fugacities and enthalpies) *(measured, medium crude, two-phase condenser)*

| Trays | Stops at the first sweep | Sweeps go on |
|---|---|---|
| 4, dry | 66 | 6,612 |
| 4, the preset without steam | 3,366 | 6,612 |
| 15, dry: the first grid of a running column of 32 trays or more | 198 | 19,834 |
| 30, dry | 378 | 37,864 |
| 30, the preset without steam | 756 | 37,864 |
| 40 | 84 | 84 |

The inside flow over the feed on 15 trays: 89 at 110 kPa and 150 at 250 kPa before, 0.95 and 1.0 now.

Where the sweeps go on, all 100 are taken. On 40 trays (from 38 on in the dry column) the first grid finds no positive traffic at all, before and after, and the seed stays the material-closed one. A chain is seeded on its first grid and carries that answer to the next, so a cold start pays the 4-tray figure, a running column's the 15-tray one *(read)*.

**Why all 100** *(measured on the dry column)*: there is a stop test, and it is not reached. It asks for 1e-6 of the feed in the traffic, 1e-5 in ln K and 1e-5 K in the temperatures at once. For the first 20 to 45 sweeps the trays move from the straight line at the damped limit of 2.5 K a sweep; after that each change is about 6 to 13 % smaller than the one before. At sweep 100 the largest step is 2e-4 K on 4 trays at 110 kPa and 0.06 K on 15. The mismatch of the tray sums stands still from sweep 20 to 50 on.

**Not cured by it**: `ColumnTurningFeedRunTest`, an oil column whose feed turns to sour water. The same six cold solves in a row fail on 4 trays while the feed is a mixture of the two, with other residuals; the column solves again on water at the same tick.
