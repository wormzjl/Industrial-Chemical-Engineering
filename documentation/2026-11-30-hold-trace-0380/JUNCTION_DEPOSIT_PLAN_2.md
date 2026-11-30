# JUNCTION-DEPOSIT-2: the settle fires only where the refinement is exhausted; the third lane; 0.38.1

Owner, 2026-11-30, on your stop at cold 118 (`a940476c1`): "Narrow trigger, third lane". The third lane is granted.
The first brief's rules hold unchanged (`JUNCTION_DEPOSIT_PLAN.md`, "Rules"). Commit this file as
`documentation/2026-11-30-hold-trace-0380/JUNCTION_DEPOSIT_PLAN_2.md` before step 1.

## What was wrong (the parent's design, not your build)

The rule says a junction carries a supersaturated fluid "while a step can be solved from it". The trigger I specified
fires on the first rejected attempt, which is stricter than the rule: a step that halving would solve is not a step
that cannot be solved. Cold 118 (R, your report): 21 settles in a seed the first final lane ran clean with none; its
held interval has 40 rejections, all the reconstruction's equation gate, 984 accepted steps in 0.0188 s. Which of your
candidates (a) to (c) crawls is not traced and need not be for this change: all three need a settle in an interval that
halving could solve.

## The rule as built now

The settle runs only where `run` would throw "Substep refinement exhausted" (the exit cold 6 held on in every lane:
`HELD: Substep refinement exhausted: Newton iteration limit at residual 1.0012247e-9`, R). Once per start time; a second
exhaustion at the same start time throws as before the batch.

**By construction (C):** an interval that never reaches that exit never settles, so every seed that the first final lane
(`0ccf06f06`) ran without that exit runs as it did there, wall-deadline flips aside. The third lane checks exactly this.

## Step 1: the change (`PassiveIntervalSolver.run`, the rejection block)

Restore the block to its form before `1c82ba1a4` (no `deposited` before the reason counting; `growth.refused(step)`
unconditional for a rejection that is not a `StateChangeRejection`; `rejectedCount++;consecutiveRejects++;h=step*.5;`),
then replace the exhaustion line by:

```java
if(consecutiveRejects==1)beforeRejects=step;                       // a new local beside settledAt: the size the refinement began at
if(consecutiveRejects>=20||elapsed+h==elapsed) {
    // Refinement exhausted: no step can be solved from this start. Once per start time the junction buffers settle at their
    // crystal equilibrium (JunctionCrystals#settle) and the step loop starts again from the settled graph, at the size the
    // refinement began at.
    var deposited=elapsed!=settledAt?JunctionCrystals.settle(accepted,model,checkpoint):null;
    settledAt=elapsed;
    if(deposited==null)throw new SparseNewton.Nonconvergence("Substep refinement exhausted: ..." /* the line as it was */);
    accepted=deposited;implicit.particles(NetworkReduction.particles(model,accepted));
    SolverDiagnostics.count(SolverDiagnostics.junctionCrystalSettles);
    consecutiveRejects=0;h=beforeRejects;growth=new GrowthHold();previousStateChange=0;
}
```

- `beforeRejects`: set where `consecutiveRejects` becomes 1 (the first rejection after an accepted step or the
  interval's start). It plays the part `beforeTransition` plays for a transition search (lines 314-317's comment).
- `growth` becomes reassignable. Its records are sizes refused from the unsettled state (`GrowthHold`'s javadoc: it reads
  the interval's own attempts); kept, they would hold the settled graph's steps under half a size it never refused.
- `previousStateChange=0` as an accepted step sets it (line 392): the jump test's memory is of the unsettled state.
- Everything else in your kept-values table stands. Check the transition catch above it: it must not reach the settle.
- A settle that throws anything but the two exceptions `JunctionCrystals.settle` catches leaves through this block as
  it would from a refresh; no new catch.

Class docs (`JunctionCrystals`, the trigger's comment, `InventoryEquilibrium.mayConvert`, `VesselCrystals`): "after a
failed step" becomes "where the step refinement is exhausted"; `JunctionCrystals`' deposition paragraph gains one
sentence: on any rejected step it was tried and made cold random seed 118 hold (21 settles, a seed that needs none).

## Step 2: tests

`JunctionCrystalSettleTest`: tests 1, 2, 3 and 5 unchanged. Test 4 as kept stays (the settled graph steps and conserves).
Add test 6: the stalled rig with junction 1 **unsettled** (tank 4, junction 1 at B4's stall, tank 7, as test 4 builds
them before its settle), one interval through `PassiveIntervalSolver.solve`: it completes,
`junctionCrystalSettles` is at least 1, the ledger closes. Expected (C): the rig exhausts the refinement at the fold and
is rescued. If the unsettled rig solves without reaching the exhaustion (the fold not reproduced, as with the line),
say so in the review and assert only what it does; do not build another rig.

Run: `testClasses`, then the new class and what `affected.mjs select` names for the changed files, once.
**Results that move against step 1d's run (`tmp/step1-run/`):** none expected; list any. A pinned assertion that
fails: stop and report.

## Step 3: documents

CHANGELOG `[Unreleased]` junction line and the code guide (`fluid-interval.md`, `fluid-solver.md`): the trigger as built
now; snapshots to the new code commit. chain-100: the fixture counts 0 settles and never exhausts its refinement, so the
reference of `d2d7a269e` stands; no re-capture.

## Step 4: the third lane, once

Before it, from `tmp/final-lane/head`'s three reports: the table of watch seeds whose HELD line starts with "Substep
refinement exhausted" (these may move) and the count of the rest (these must not, class F aside).

```bash
LANE_SINCE=d2d7a269e LANE_OUT=tmp/third-lane bash tools/merge-lane/lane.sh head > tmp/third-lane-console.log 2>&1
```

In the background; `tmp/INDEX.md` row; state the selection and why each step is due. Read it against
`tmp/final-lane/head` (the reference for "must not move") and `tmp/second-lane/head`.

Expected: tests green; chain-100 exact; GameTests 141 of 141; campaign refused 0, exit 0, closures in bound; cold 6 past
tick 2,023 on island 39; cold 118 clean to its end (14,651 in the first final lane); every seed outside the table above
with the first final lane's end tick and hold line.

- **Stop and report at once**, fixing and rerunning nothing: a failed test; chain-100 not exact; a refused input; a
  closure breach; cold 6 held again on island 39 at ticks 2,021 to 2,023; a seed outside the table that differs from the
  first final lane in anything but a wall-deadline hold (that would contradict the construction).
- The GameTest `sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain` failing alone again: replay the step once,
  alone, as before; go on if it passes. Any other GameTest failure: stop.
- A wall-deadline hold new against the first final lane: replayed once, alone; go on if clean alone or held alone only
  on the wall deadline; else stop.
- A seed of the table that holds later, elsewhere or clean: report, go on. Cold 6 held later or elsewhere: report, go on.

## Step 5: the release commit

As the first brief's step 5 (`main` still at `30494c5ef`). The README and the review state: the first trigger and why it
was narrowed (cold 118), the second lane's GameTest failure and its replay, all three lanes' commits and counts, and
under "Open" the crawl after a settle (your candidates (a) to (c), not traced), the GameTest's own timing check, and the
rest of the first brief's list.

## Report and cadence

Extend `JUNCTION_DEPOSIT_REVIEW.md` (summary at most 50 lines, rewritten for the final state; the same text as your
final message). A stop comes at once. Otherwise at most one update every 50 minutes: no per-step notes, and do not end
your turn between steps.
