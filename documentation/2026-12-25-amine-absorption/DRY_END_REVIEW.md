# The dry end: why steam with a trace of a bound compound has no answer (H1)

2026-12-25, branch `claude/amine-kernel-probe-5b4aa4`. Diagnosis (H1) and, in the last section, the fix as built. The diagnosis was read in
[ThreeSlotFlash.java](../../src/main/java/com/wormzjl/icheme/science/thermo/phase/ThreeSlotFlash.java) and measured with an instrumented copy of it in `tmp/`. Line numbers are those of `106bd8365`.

## Summary

- **Expected.** Superheated steam with a trace of an involatile, water-loving compound leaves a little strong solution. Steam at 110 °C and 1 bar with 1e-6 of
  MEA's bound CO2: a liquid of 87 mol% water, about 8e-6 of the feed. It exists on the kernel in all 401 failing states of the 420-state steam grids.
- **What the engine does.** It finds that liquid, starts it again up to three times, and each time turns it into steam in one step. Then it reports `UNSTABLE_PRODUCT`.
- **Cause.** The new liquid starts as the audit's trial, almost pure bound compound. Water is so welcome there that the next substitution
  step asks for a liquid of more than 100 % water. The phase fractions answer with "everything is this liquid"; the slot then
  takes the feed's composition, which is steam.
- **Evidence.** 1 200 states lost a reseeded slot and all 1 200 failed; every failure seen lost one. In 7 392 states of eight mixtures of
  the older catalog 29 were reseeded and none was lost.
- **Built** (form A). Where a reseed gains no phase, the phase starts once more by the Newton finish on the Gibbs energy, which cannot climb back to the refused state.
  The dry-end grids and traces have no state without an answer left; the 7 392 older states are the same to the bit.

## The path through the code

1. `slotSystem` seeds three slots: a vapour, Wilson's liquid of the non-polar compounds, a water-rich liquid. The second is
   almost pure bound compound (0.993 in the example). The third is water at 1e-6 of everything else; above water's boiling point its lower-Gibbs root is the vapour.
2. `slotFractions` (line 412) minimises Michelsen's Q at fixed ln phi. A host keeps a share only while Σ z_i φ_new,i / φ_host,i > 1.
   For steam with a trace that is K = φ_water(liquid) / φ_water(steam) > 1. Here K = 0.48: the liquid takes the whole feed.
3. `slotSubstitution` (line 270) sets the slot's composition to its share of the feed, now the feed itself: 1e-6 bound, the rest water.
   `evaluateSlot` (line 210) takes the lower-Gibbs root there: compressibility 0.992, steam. The liquid is gone. `dropDuplicates` removes the other slots as copies.
4. The audit finds the one product unstable (distance -1.3e4) with the trial 0.99984 bound compound, 1.6e-4 water, liquid root.
5. The reseed (line 199) puts exactly that trial in an absent slot. K is 0.48 again, and step 3 repeats. Each slot is reseeded once (not once in all, as section 4 of the
   kernel review said); after the third, line 192 fails.

The substitution at 110 °C and 1 bar, water in the liquid now and after the next step (the answer is where the two are equal, 0.87):

| Water now | 0.0002 | 0.2 | 0.4 | 0.6 | 0.7 | 0.8 | 0.85 | 0.9 |
|---|---|---|---|---|---|---|---|---|
| K | 0.48 | 0.53 | 0.60 | 0.73 | 0.83 | 0.99 | 1.09 | 1.22 |
| Water next | 2.08 | 1.89 | 1.66 | 1.37 | 1.20 | 1.01 | 0.92 | 0.82 |

Any liquid with less than 80 % water is lost in one step. Beside the answer the step overshoots as well: its slope there runs from -0.7 to -2.0 for MEA,
-0.3 to -0.9 for DEA and -0.2 to -0.8 for MDEA, and below -1 the plain step moves away from the answer. A better starting composition alone is therefore not enough for MEA.

**Why a crude cut is kept.** Water is unwelcome in oil: K is 106 to 460 in the seeded liquid of `crude_pc09` and `crude_pc12`. The first fractions already give that liquid
a tiny share, so no reseed happens (0 in 840 states). The free amines have K of 0.94 to 3.2 and reach their answer from the seeds; the one DEA failure
is a reseed lost at K = 1.00. At loading 0.5 the bound compound is a real share of the feed, the sum of point 2 exceeds 1, and 126 reseeds are kept.

## Counts

"At once": the first fractions after the reseed give it the whole feed. "Later": a later step does. "Other": the slot is absent at the next audit without having taken the feed.

| States | Lost at once | Later | Other | Lost and answered |
|---|---|---|---|---|
| All grids, three amines (steam 420 each; boiling 656 at seven loadings each) | 1 158 | 21 | 21 | 0 |
| Eight older mixtures: water with cuts, ethanol, hexane, toluene, ammonia and H2S; hydroprocessing effluent; methane and toluene with little water. 20 to 400 °C, 0.1 to 150 bar | 0 | 0 | 0 | 0 |

The baseline stands on the shipped records: steam 240, 85 and 76 of 420 (MEA, DEA, MDEA); boiling at loading 0.001 229, 19 and 0 of 656.
At the exact liquid the whole-condensation Gibbs energy is below the steam's in 397 of the 401 states; in the other four (MEA, 1e-10 and 1e-12) it is
above by less than 1 RT per mole of the compound. Those four were not followed up.

## The fix as proposed

Form A was chosen. What was built differs in two points: "As built".

In `slotSystem`, at the reseed. The audit has just proved that a small amount of the trial phase lowers the Gibbs energy, and the Newton finish
(`slotNewton`, line 574) only accepts steps that lower it. So start there instead of with a substitution step:

1. host = the audited product less β of the trial; new slot = β of the trial, β = half of the largest amount the feed allows, halved until the Gibbs energy falls below the
   audited one. (Half alone is not always enough: it lies below in 361 of the 401 states.)
2. `slotNewton` from there, then the audit as today. Where Newton fails, today's path.

| Form | Where it acts | What moves |
|---|---|---|
| **A, recommended** | Only for a reseeded slot that the substitution then lost | Nothing in the grids above: no state that lost a slot was ever answered. States that fail today get an answer |
| B | Every reseed; one path instead of two | The 29 reseeded older states, in the last digits (both finishes stop at 1e-10), and the recorded kernel evaluations |

A is exact. B keeps the substitution as its fallback, so both forms have two ways to start a phase.

**Not proposed:** a richer starting composition (the step diverges beside the answer for MEA); damping the substitution (moves every
three-slot result); a fourth reseed (the same step again).

## As built

`ThreeSlotFlash.slotSystem` and `descendFrom`, tests `DryEndTest` and `EntrainedAmineTest`.

- **One trigger.** The audit asked for a phase and the reseed gained none (no more phases present than before it). This also covers a slot that takes the place of one of two
  phases: 33 traces in oil with 5 % water (MEA 23, DEA 5, MDEA 5) stayed without an answer under the narrower "slot absent, or alone".
- **The start.** Half of the largest amount of the trial that the refused product can give, halved until the Gibbs energy lies below the audited products'. After 20 halvings (2^-21 of what it can
  give) the descent is given up, and today's path goes on: the next absent slot, else `UNSTABLE_PRODUCT`. No state measured came to that.
- **The rounding allowance.** The Newton finish accepts a step when the Gibbs energy falls, up to 1e-15 of the size of the terms summed. For near-ideal steam that size is about 0.02, but the sum runs over
  one mole of feed and rounds at 1e-15 of 1. A new phase of 1e-6 to 1e-12 of the feed then had good steps refused: the residual fell to 3e-4 and stood there. 23 steam states failed so (MEA 14, DEA 4,
  MDEA 5). In a descent the size is now at least 1 (`DESCENT_GIBBS_SCALE`).

| States (bound CO2; H2S the same) | MEA | DEA | MDEA |
|---|---|---|---|
| Superheated steam, 420: without an answer, before and now | 240, 0 | 85, 0 | 76, 0 |
| Solution boiling, 4 592 at seven loadings: before and now | 762, 0 | 36, 0 | 0, 0 |
| Kernel evaluations per rescue: steam, boiling (mean) | 127, 194 | 137, 199 | 143, - |
| Kernel evaluations per rescue, most | 281 | 220 | 192 |

- Every rescue took one descent and at most 27 Newton steps. The free amine's one failing DEA state is answered too.
- `edge H`: 0 failures in all its 54 grids. The four MEA states at 1e-10 and 1e-12 are among the steam states and end with a vapour and a liquid.
- The 7 392 states of the older mixtures: 0 enter the new path, every amount, status and counter the same to the bit.
- `EntrainedAmineTest`: a generator of steam at 398 K and 1.5 bar with a thousandth of loaded amine, a fitting and the air. 170 mol of steam pass in 20 s, the fitting holds steam with
  drops at 397.7 K, every compound conserved.

**Open option, not built:** the same rounding allowance for every Newton finish of the three slots. Tried on the 7 392 older states it moved none, but only 4 of them use that finish, so this
says little. It could accept a step that today is halved, and so move the last digits and the counters of any mixture whose three-slot answer ends in Newton.
