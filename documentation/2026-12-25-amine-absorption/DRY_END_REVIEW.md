# The dry end: why steam with a trace of a bound compound has no answer (H1)

2026-12-25, branch `claude/amine-kernel-probe-5b4aa4`. Diagnosis only: nothing of the engine is changed. Read in
[ThreeSlotFlash.java](../../src/main/java/com/wormzjl/icheme/science/thermo/phase/ThreeSlotFlash.java) and measured with an instrumented copy of it in `tmp/`.

## Summary

- **Expected.** Superheated steam with a trace of an involatile, water-loving compound leaves a little strong solution. Steam at 110 °C and 1 bar with 1e-6 of
  MEA's bound CO2: a liquid of 87 mol% water, about 8e-6 of the feed. It exists on the kernel in all 401 failing states of the 420-state steam grids.
- **What the engine does.** It finds that liquid, starts it again up to three times, and each time turns it into steam in one step. Then it reports `UNSTABLE_PRODUCT`.
- **Cause.** The new liquid starts as the audit's trial, almost pure bound compound. Water is so welcome there that the next substitution
  step asks for a liquid of more than 100 % water. The phase fractions answer with "everything is this liquid"; the slot then
  takes the feed's composition, which is steam.
- **Evidence.** 1 200 states lost a reseeded slot and all 1 200 failed; every failure seen lost one. In 7 392 states of eight mixtures of
  the older catalog 29 were reseeded and none was lost.
- **Proposal.** Where a reseeded slot is lost, start it once more by the Newton finish on the Gibbs energy, which cannot climb back to the refused state.
  No older result in those grids moves. Not built.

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

## Proposed fix, for a decision

In `slotSystem`, at the reseed. The audit has just proved that a small amount of the trial phase lowers the Gibbs energy, and the Newton finish
(`slotNewton`, line 574) only accepts steps that lower it. So start there instead of with a substitution step:

1. host = the audited product less β of the trial; new slot = β of the trial, β = half of the largest amount the feed allows, halved until the Gibbs energy falls below the
   audited one. (Half alone is not always enough: it lies below in 361 of the 401 states.)
2. `slotNewton` from there, then the audit as today. Where Newton fails, today's path.

| Form | Where it acts | What moves |
|---|---|---|
| **A, recommended** | Only for a reseeded slot that the substitution then lost | Nothing in the grids above: no state that lost a slot was ever answered. States that fail today get an answer |
| B | Every reseed; one path instead of two | The 29 reseeded older states, in the last digits (both finishes stop at 1e-10), and the recorded kernel evaluations |

A is exact and adds a second way to start a phase. B is the simpler structure and needs references moved. Neither is run: that Newton converges from this start is
expected from the descent, not measured.

**Not proposed:** a richer starting composition (the step diverges beside the answer for MEA); damping the substitution (moves every
three-slot result); a fourth reseed (the same step again).

## Tests that would prove it

1. Steam at 110 °C and 1 bar with 1e-6 of MEA's bound CO2: a vapour and one liquid, water between 0.87 and 0.88, equal fugacities to 1e-9, components conserved. With it one state each for DEA and MDEA.
2. The probe's `edge H` with 0 failures in the steam and boiling grids and in the traces (today 54, 27 and 27 of 1 300 in water).
3. Unchanged to the bit under A: `AqueousEquilibriumTest` with its recorded kernel evaluations, `AqueousNetworkGatesTest`, `WetGasGatesTest`,
   `SteamWithATraceOfOilTest`, `SwingingSubstitutionTest`, `PhaseNamingTest`.
4. A network line that carries steam with entrained loaded amine and does not hold.
