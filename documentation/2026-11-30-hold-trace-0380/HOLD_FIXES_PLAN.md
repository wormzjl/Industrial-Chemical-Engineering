# HOLD-FIXES: the fixes after the trace, the merge preparation, the final lane, the release commit (0.38.1)

Owner, 2026-11-30: "finish the fixes and get this merged"; the delegation approved ("approve all"): this thread, Opus
high, builds A, B and C as below, prepares the merge and runs the final lane once. The parent reads every diff and makes
the merge into `main` itself. No push. Your trace review (`fcbae37ac`) is read and checked; its three corrections of the
parent's plan stand (the bag, the refuted rounding floor, the stop on C).

Not in this batch: the wall-time cadence (`IslandClock.performanceSample`: a design change, listed for the owner) and the
three equipment test failures (model and layout work, an own task).

## Rules

- Read first: `rules/physics.md`, `rules/measurement.md`, `rules/saves.md` (only if a format is touched: none is
  expected; if one would be, stop), `.claude/skills/merge-prep/SKILL.md`, `documentation/reference/code-guide/README.md`
  and the chapter of the code you change.
- Your worktree and branch only (`claude/hold-trace-0380-ed35dd`). One Gradle invocation at a time, `--max-workers 4`
  outside the lane, classes by `--tests` from `node tools/merge-lane/affected.mjs select` (after `testClasses`), no
  `--rerun-tasks`, no `cleanTest`. No dev client. No push, no merge into `main`, no bare `git stash`, no `git add -f`.
- A held seed is never replayed to confirm a fix (`rules/measurement.md` line 21): a fix is proven by its own test class
  on the traced state, and the seed's next run is the final lane's. Never run a test with a fix disabled.
- Every fix goes in the stage it belongs to and removes the special case it makes unnecessary. One commit and one test
  class a fix. Conservation stays exact. No gate, bound or pinned reference is edited to pass; a moved reference is a stop.
- No time measured or reported. Labels M, R, C, candidate. Commits end with
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Commit this brief as `documentation/2026-11-30-hold-trace-0380/HOLD_FIXES_PLAN.md` before step 1.

## Step 1 (A): the pump-request test says what an emptied bag is; a rigid tank keeps the compressor's limit

**1a. The stale check.** `SharedSourceDepletionQualificationTest.auditFiniteLedger`, the loop at lines 310-315: for a
RESERVOIR that is `empty()` the state is the ambient's by design (`PassiveNetwork.java:231`, `stateChange`'s javadoc), so
assert there that the inventory holds no amounts and no solids, and that the state is the ambient state the vessel's
inventory names (pressure and temperature of `inventory.ambient()`, to the bit if the engine builds it so; say how you
read it). Every other RESERVOIR keeps the equality to 1e-8. In `excessivePumpRequest…`, the bounded branch asserts what
your run A1 measured as physics, not as digits: the source ends empty, the receiver holds the source's 0.10307 mol more
(to the ledger's tolerance), accepted steps > 0. The refusal branch stays. Then the method leaves
`tools/merge-lane/left-out.txt` (line 162): it failed, so by the list's rule it runs in the lane again.

**1b. The rigid rig (measure first).** A new test in the same class: the same graph with the source's inventory rigid
(`Inventory.withRigid(true)`), 0.001 m3 of nitrogen at 350 K and 300 kPa, `Compressor(0.01 m3/s, ratio 3)`, receiver
1 m3 at 1 atm, 1 s. Expected (C): the suction never falls below a third of the discharge, so the source ends at or above
about 33.8 kPa and between 10 % and 25 % of its charge (11.3 % isothermal, 21 % adiabatic); it is not empty; the ledger
closes by the class's own audit. Write the expectation in the review, then run the class once.
- It passes: commit the test with 1a. Done.
- It fails (the rigid tank is emptied or drawn under the limit): **stop and report**: the numbers, the rule that emptied
  it (`PassiveStepSolver.java:683`, `StepEquations.java:695`: does the run-dry test read the mover's rise limit and the
  vessel's `rigid`?), and the form of a fix. The parent decides the form. Commit 1a alone meanwhile, with the rig as a
  `.java.txt` under `tools/drum-hold-replay/trace/`.

**Test run for step 1:** the class alone.

## Step 2 (B): cold 6, the row's Jacobian agrees with its residual

**2a. One read, no run:** where 0.37.3 gave tank 4 its 3.484 kg at the start of tick 2,021 (the generator is placed at
that tick, so no flow can have filled it). Candidate: the compile-time fill that 0.38.0's fill from the flow replaced.
One paragraph with file:line on both codes; if 0.38.0's empty tank is the physically right start, say so.

**2b. The locating run (one run, the seed's third and last):** cold 6 alone with the probe, at the last failed solve
(dt about 1e-14 s). For junction 1's (id 5) `equilibrium#2` row: every Jacobian entry of the row beside a central
difference of the residual in that column (step per column about cbrt(2^-52) times max(|x|, the column's scale); give
the difference's own error from two step sizes); the same for the other equilibrium rows of junction 1; the row's
declared columns against the columns whose difference is not zero; the colour of each of those columns and any other
column of the same colour that touches the row; how each entry was built (analytic tangent, block, coloured difference,
chord: the solver's own counters name these paths).
From it, name the wrong entry or entries and the code that built them. The kinds the parent expects, in its order:
(i) a dependence the declared pattern omits; (ii) two columns of one colour that both touch the row; (iii) a
one-sided difference across a kink of the row near the vanishing liquid (3.94e-5 m3 of 0.363 m3); (iv) a wrong analytic
tangent.

**2c. The fix.**
- Kind (i), (ii) or (iv): build it. (i): the pattern declares the dependence where the pattern is built, for every row
  of that kind, not for this junction alone. (ii): the colouring's conflict rule covers the case. (iv): the tangent is the
  derivative of the residual as coded. State the derivation in the commit message.
- Kind (iii), or anything that needs a tolerance, a band, a floor or a special case for a junction: **stop and report**
  with options and numbers. The parent chooses the form.
- **Test class** (new, in `src/test/java/.../science/fluid/network/`): the stalled state of cold 6 rebuilt as a small
  graph (junction 1 with its neighbours, amounts, energies and flows from your trace, in the test's source as literals
  with their origin), asserting: (1) each Jacobian entry of the junction's equilibrium rows equals the central
  difference within the difference's error; (2) the step from that state converges under 1e-9 in a handful of
  iterations at dt 1e-14 s and at 3.4e-3 s (where the row stood at -0.0176). Before the fix the same test fails on (1):
  that failure, seen once in 2b's numbers, is the proof; do not run the test with the fix removed.
- Cold 101 and 803: no run. If the fixed code path is the one their HELD lines point to, say so as a candidate; the lane decides.

**Test run for step 2:** the new class and the classes `affected.mjs select` names for the changed files, once.

**Results that move:** an exact Jacobian changes Newton's path wherever that entry was wrong. List every printed line
that moves in the selected classes with old and new values. A pinned assertion that fails: stop and report; edit none.

## Step 3 (C): cold 431's stall at tick 9,785 (two runs left)

The lane never reaches it (the seed stops at its first hold), so it is a hold of its own: "line search stalled at
residual 1.72, pass 1, 0 of 23 attempts accepted".
- Run 1 (head, after step 2's fix is committed, alone, one thread, probe on island 42 from tick 9,785): does it still
  hold? If step 2's fix cleared it, record that and stop the item. If it holds: the failed solve's history, the largest
  row with its node and kind, the direction, the pivots, what happens in the interval (deposition transitions, a phase
  appearing, a vessel emptying), and the same Jacobian-against-difference table for the largest row.
- A plain defect of kinds (i), (ii) or (iv): fix it as in step 2, with its own test class and commit (run 2 is the
  reserve for a second look, not for confirming the fix).
- Anything else: the mechanism in the review with options; no fix. That is an acceptable end of this item.
- The wall-deadline holds at 2,685 and 4,985: not traced further. One line in the review: with the cadence on wall time
  they follow the machine's load.

## Step 4: the merge preparation (after steps 1 to 3; the code is then final)

By the `merge-prep` skill, each item recorded in the batch README:
- `CHANGELOG.md`, `[Unreleased]`: one line for the batch: what is fixed (the junction row's Jacobian; the pump-request
  test's emptied bag; whatever step 3 fixed), its commits and folder `documentation/2026-11-30-hold-trace-0380/`; the
  full lane of 2026-11-30 and the six seeds that joined the watch list.
- Code guide: the chapter(s) that describe the code changed in steps 2 and 3 (facts from the code, the snapshot line).
  A step that changed only a test: "code guide: no change" for it.
- Tutorial: nothing a player meets changes: record "tutorial: no change". Translations: `en_us.json` is untouched: none.
- Tooling: the probes and scratch tests are in `tools/drum-hold-replay/trace/` with their README lines; `tools/INDEX.md`
  row if it changed; `perl tools/merge-lane/main-reach.pl .` lists nothing this batch added; `src/` holds no probe.
- `left-out.txt`: the pump-request method removed (step 1). The three equipment methods stay listed, and their records
  say the truth: "fails since 2026-11-23, known own task (OBSOLETE_COMPAT_REVIEW K1, K2)" in place of "no failure in N
  lanes". No other line changes.
- `documentation/reference/FORMATS.md`: no row changes (no saved or wire format is touched). If one is, stop.
- `git ls-files -i -c --exclude-standard` is empty; `git diff --check` clean.

## Step 5: the final lane, once

```bash
LANE_OUT=tmp/final-lane bash tools/merge-lane/lane.sh head > tmp/final-lane-console.log 2>&1
```

`LANE_OUT` keeps this morning's full lane (`tmp/merge-lane/head/`, the same code before the fixes) as the baseline. In
the background, defaults, no `--all`, no second lane, no step run again. State the selection and why each step is due.
Read it with `node tools/merge-lane/compare.mjs tmp/merge-lane/head tmp/final-lane/head` and the 68 watch seeds beside
this morning's lane.

Expected: every selected test green (the pump-request method among them); chain-100 exact; GameTests 141 of 141; the 33
junction lines' integer counters unchanged or each change explained by step 2; campaign refused 0, harness exit 0, every
closure in its bound; **cold 6 clean** (the fix's proof on its seed); cold 101 and 803 clean or held as before; no watch
seed held that was clean this morning.

Outcomes:
- chain-100 not exact, a failed test or GameTest, a refused input, a closure breach, cold 6 still held, or a watch seed
  newly held in a class other than F: **stop and report at once**; fix nothing, rerun nothing.
- A new wall-deadline hold: replayed once, alone; both readings reported; go on if it is clean alone.
- A printed line that moved and that step 2's review lists: go on.

## Step 6: the release commit (only after a green lane)

`git rev-parse --short main` is still `30494c5ef`; if not, stop. One commit in the pattern of "Release 0.38.0"
(`94bd9cf35`): `[Unreleased]`'s entries under `## [0.38.1] - 2026-11-30` (`[Unreleased]` stays, empty);
`mod_version=0.38.1` (a patch: fixes; the parent's choice, open to the owner's veto before a push); the batch's row in
`documentation/INDEX.md` and its README: status, the lane's commit and counts. It changes no code, so no test follows.
Do not merge into `main`. Keep the scratch worktree `hold-trace-0373-scratch`; the parent removes it after the merge.

## Report and cadence

`documentation/2026-11-30-hold-trace-0380/HOLD_FIXES_REVIEW.md`, committed: per step the expectation written first, what
was built (file:line, the commit), the test's numbers, what moved; the lane per task (classes, tests, failed), the
references, the campaign against this morning's lane; what stays open (cold 72, 226, 473, 514; coking 397, 707; bundled
678; the cadence; the equipment tests). Summary at most 50 lines, the same text as your final message.
A stop comes at once with its options and numbers. Otherwise at most one update every 50 minutes; no per-step notes.
