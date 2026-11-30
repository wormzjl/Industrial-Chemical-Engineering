# JUNCTION-DEPOSIT: a junction's buffer freezes where its fluid can no longer be stated; then the second lane and 0.38.1

Owner, 2026-11-30, on your stability check (`2eef37073`): "Build it first": junction crystal deposition is built in this
batch, before the merge. This amends D23 ("crystal mass moves only in a vessel's refresh") and D61 ("below its melting
point a crystal in a junction is inert; nothing freezes there"). The second lane is granted ("Trace cold 6 first").
The parent (Fable) made the design below; you build it as written. Where the code contradicts a statement here, stop
and report; do not redesign.

## Rules

- Read first: `rules/physics.md`, `rules/measurement.md`, `rules/saves.md` (no format change is expected: a junction
  buffer already saves its solids; if one would change, stop), `.claude/skills/merge-prep/SKILL.md`, the code guide's
  `fluid-solver.md`.
- Your worktree and branch only (`claude/hold-trace-0380-ed35dd`). One Gradle invocation at a time, `--max-workers 4`
  outside the lane, classes by `--tests` from `node tools/merge-lane/affected.mjs select` (after `testClasses`), no
  `--rerun-tasks`, no `cleanTest`. No dev client, no push, no merge into `main`, no bare `git stash`, no `git add -f`.
- A held seed is not replayed to confirm the fix; its next run is the lane's. Never run a test with the fix disabled.
- Conservation stays exact. No gate, bound or pinned reference is edited to pass (chain-100's re-capture in step 4 is the
  one decided exception). No time measured or reported. Labels M, R, C, candidate.
- Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Commit this brief as `documentation/2026-11-30-hold-trace-0380/JUNCTION_DEPOSIT_PLAN.md` before step 0.

## Physics

**Expected.** LNG with a few percent CO2 let down to 133 kPa near 119 K snows: dry ice forms in the line. The model's
accepted simplification (D23 (5), D61) is that a line carries the supersaturated fluid to the next vessel, whose refresh
freezes it. That needs a fluid-only state the network can carry. In cold 6's junction 1, while LNG displaces the
placeholder nitrogen, there is none: the CO2-rich liquid is past its spinodal (your run: lambda_min -0.0782, tm -7.98
toward an ethane liquid; fluid-only truth is two liquids and a gas, which the layout has no slot for). With crystals the
same contents have a stable state (0.0409 kg dry ice, an ethane liquid, lambda_min +0.932).

**What the code does.** The step's Newton has no root for any step size and the island holds. A vessel in the same
situation is covered: `InventoryEquilibrium.refresh` lets the crystal test decide when the fluid cannot be closed
(`VesselCrystals.settle(..., isClosed=false, ...)`). A junction has no such path.

**The rule built here.** A junction carries a supersaturated fluid while a step can be solved from it. A step whose
equations fail starts again with every junction buffer at its crystal equilibrium, at the junction's pressure and
enthalpy (the vessel's own closure, slack at that pressure). Nothing else changes: no deposit at an interval's or a
segment's refresh, none while steps solve.

**Why not at every refresh or every step (ruled out by the parent).** A junction turns over in `HOLDUP_TAU` = 0.05 s
times the time factor, so a deposit once per interval is washed out in the first tenth of a second and cannot keep
junction 1 solvable; a deposit at every step puts dry ice in every supersaturated cold line (deposition closures across
the cold campaign) in an amount that follows the step size (the buffer's share per step: about tau/dt of the equilibrium
rate). The complete model, snow as a phase of the junction's flash inside the step, is a batch of its own. What stays
simplified: the stream's steady supersaturation still freezes at the next vessel.

## Step 0: the law on real inputs (scratch only, one run)

Extend `tools/drum-hold-replay/trace/ScratchColdFoldCheckTest.java.txt` (copied into `src/test` for the run, back after,
never committed in `src/`):

- **CHECK 5, the constant-pressure settle.** Junction 1's B4 contents presented as step 1's `settle` presents them (an
  open inventory whose ambient is 133,077.9 Pa, energy U = H - P V). Print: dry ice kg, T, the phases and their amounts,
  the liquid's lambda_min, the drive after (`VesselCrystals.drive`), and the residual of
  `H' = H - sum_k (m_k' - m_k) offset_k`. Expected (C, from your fixed-volume run): at least 95 % of the CO2 as dry ice,
  T between 125 and 136 K, a stable liquid or none, the identity to rounding.
- **CHECK 6, the march.** From CHECK 5's contents, crystals inert, mix the arriving stream in at constant pressure
  (junction 1's arriving mass fractions and specific enthalpy from the B4 dump; if the dump lacks them, the LNG
  generator's stream, 163.86 K and 5,608.6 kPa, and say so) in increments of 2, 5, 10, 20 and 50 % of the buffer's mass,
  closing each fluid-only (`InventoryEquilibrium.solve` on the open inventory). Record the largest increment that closes
  with a stable liquid. Then march to 95 % feed, settling after each increment that fails, and count the settles. Last,
  the pure feed at that pressure and enthalpy, fluid-only: does it close (0.37.3 carried it, R)?
- Expected (C): small increments close; a finite count of settles (order 10); the pure feed closes fluid-only.
- **Stop and report** if, right after a settle, a 2 % increment does not close, or the march needs a settle at every
  increment up to the pure feed, or the pure feed does not close fluid-only. The rule above then cannot carry the seed and
  the parent decides. Otherwise write the numbers in the review and go on without asking.

## Step 1: build

**1a. `JunctionCrystals.settle`** (`science/fluid/network/JunctionCrystals.java`), static:
`static PassiveNetwork settle(PassiveNetwork graph, FluidThermodynamics model, Runnable checkpoint)`; null when no
junction changes (the graph is then untouched, same instance for the caller).

For each node that is a junction, not `fixed()`, not `empty()`, not unsized (`PassiveNetwork.unsized`), and for which
`VesselCrystals.competes(model, node.inventory(), node.state())`:
1. `P = node.state().pressure()`. The buffer's solids `oneSizePerSolid()` as the refresh does (`InventoryEquilibrium.java:96-97`).
2. `closed` = the junction's state at the buffer's own amounts and solids: `ConservativeTransport.repartition(model,
   node.state(), bufferMoles, false)` with the buffer's solids (read its javadoc: it must keep T, P and the phases; if
   it does not, use the method `VesselCrystals.settled` uses for the same purpose and say which).
3. The buffer as a vessel that is slack at P: `V = closed.volume()`; `U = inventory.internalEnergy() - P*V` (a junction's
   energy field is its enthalpy, `m_J h`: `PassiveNetwork.mintedJunction`'s javadoc);
   `vessel = new PassiveNetwork.Inventory(V, bufferMoles, U, solids, PassiveStepSolver.LEVEL_HEAD_HEIGHT, true).withAmbient(P)`.
   Open: `wallCapacity()` is infinite, so `VesselCrystals.settle` takes its constant-pressure branch
   (`crystalsAtPressure`, `JointClosure.open()`), the wall is never taut and never rigid.
4. `var s = VesselCrystals.settle(model, vessel, closed, checkpoint)`; null: this junction is at its equilibrium, next.
5. The new buffer: `H' = s.inventory().internalEnergy() + P*s.state().volume()`;
   `node.inventory().with(s.inventory().moles(), H', s.inventory().solids()).withPlaceholder(false)` (`with` keeps the
   tags and the rest). The new node state: `s.state()`. It is at the buffer's amounts; the old state may have been at
   another scale. Every reader the parent found scales by the mass ratio (`mintedJunction`, the refresh's junction branch
   `InventoryEquilibrium.java:99-105`, `StepEquations.junctionInflow`); confirm it for the readers of a junction's
   `state()` amounts, and if one needs the old total, restate `s.state()` at it and say where.
6. `s.wallWork()` is **not** booked and no boundary record is made: in enthalpy form the wall work cancels
   (`H' = U - P(V'-V) + P V' - sum dm offset = H - sum dm offset`), and the ledger counts a crystal as its component
   with its offset (`JunctionCrystals`' class doc, last paragraph). Prove it by the test's ledger audit (1b (4)); if the
   audit does not close without a record, stop and report with the number.

A failure inside one junction's settle (`SparseNewton.Nonconvergence`, `ThermoHold`) leaves that junction as it was
(catch those two only; a checkpoint's cancellation passes through).

**1b. The trigger** (`PassiveIntervalSolver.run`, the `catch(SparseNewton.Nonconvergence|IllegalArgumentException|
StateChangeRejection rejected)` block near line 424), as its first statements, before `growth.refused`:
- a local `double settledAt=Double.NaN;` beside `reopenElapsed`;
- `if(!(rejected instanceof StateChangeRejection) && elapsed!=settledAt)`: set `settledAt=elapsed`; call
  `JunctionCrystals.settle(accepted, model, checkpoint)`; when it returns a graph: `accepted=` that graph,
  `SolverDiagnostics.count(SolverDiagnostics.junctionCrystalSettles)` (a new `LongAdder` beside `restStops`,
  `SolverDiagnostics.java:126`, reported wherever `restStops` is), the rejection recorded as the block records it
  (`lastRejection`, the reason key, `rejectedCount++`), **no** halving, **no** `consecutiveRejects++`, `continue`.
  When it returns null the block runs as today.
- One settle per start time: the retried step that fails again halves as today, and the next start time may settle again.

**Pitfall: what the interval read from its start graph.** A junction now holds a crystal population that the interval's
start did not have. List every value `run`, `integrate`, `integrateToTransition` and `SolidEventIntegrator.solve` derive
once from the start graph and keep across steps (the parent found: the particle vectors, `implicit.particles(...)` at
`PassiveIntervalSolver.java:140` and `rates.particles(...)` at `SolidEventIntegrator.java:323`; `last`; the stage guard
built on the segment's graph; `rateFlows`), and for each say in the review why it stays valid for the settled graph or
rebuild it at the settle (the particle vectors are rebuilt from the settled graph). On the plain `integrate` path
(`StageGuard.NONE`) the new crystals are carried without a deposition check until the next interval's start decides
`SolidMobility.monitored`; that lag is accepted, state it in the class doc. On the solid-event path the guard may declare
a deposition in the pipe that leaves the junction: that is the intended behaviour, not a failure.

**1c. Class docs.** `JunctionCrystals`: the amendment (owner, 2026-11-30, batch 2026-11-30-hold-trace-0380), the rule in
the words of "The rule built here", cold 6's numbers. `VesselCrystals` line 17 ("the one place crystal mass moves") and
`InventoryEquilibrium.mayConvert`'s comment: name the junction's settle as the second place. No history beyond that.

**1d. Test class** `JunctionCrystalSettleTest` (`src/test/java/com/wormzjl/icheme/science/fluid/network/`), literals
with their origin (run B4, step 0):
1. Junction 1's contents: `settle` returns a graph; dry ice and T as step 0 measured; per component, fluid moles plus
   crystal moles equal the buffer's before to 1e-12 relative; the enthalpy identity of 1a (6) to rounding; the drive
   after within `VesselCrystals.DEADBAND`; a second `settle` returns null.
2. A warm junction (300 K, nitrogen with CO2) and a cold junction below saturation: null.
3. A fixed node and an empty junction: never touched.
4. The island: the smallest graph that holds before this change at the same fold, built from the trace's start of tick
   2,021 (the LNG generator, its pipe, a placeholder-nitrogen junction, the receiver, as the seed has them; add
   junction 0 and tank 4 if the fold needs them), one interval through `PassiveIntervalSolver.solve`: it completes,
   `junctionCrystalSettles` is at least 1, and the ledger closes by the audit pattern of
   `SharedSourceDepletionQualificationTest.auditFiniteLedger` (components with crystals counted as their component;
   energy with their offsets) within that class's bound. That this rig held before is B1 to B4's evidence; do not run
   it with the change removed. If no small rig reaches the fold, say so and keep 1 to 3 plus a step-level rig on the
   stalled state.
5. A graph whose steps all solve, with a supersaturated junction (the pure feed, if step 0 shows it closes): the counter
   stays 0.

**Test run:** `testClasses`, then the new class and what `affected.mjs select` names for the changed files, once.
**Results that move:** only a run with a failed step at a time when a junction is supersaturated can move. List each
moved printed line with old and new values. A pinned assertion that fails: stop and report; edit none.

## Step 2: merge preparation brought up to date

- `CHANGELOG.md` `[Unreleased]`: the Jacobian line no longer says it fixes cold 6 (it makes the equilibrium entries
  exact; cold 6's cause was the fold). One line for the junction deposit with its commits and this folder, and the
  amendment of D23 and D61.
- Code guide `fluid-solver.md` (and the chapter that describes crystals, if another): the rule, the trigger, the
  counter; snapshot line to the last code commit.
- `FORMATS.md`: no row (confirm that a junction buffer's solids are written today). Tutorial: grep the guide's English
  lines for a statement that crystals form only in vessels; none: record "tutorial: no change"; one found: stop and report.
- Probes and the scratch test stay in `tools/drum-hold-replay/trace/` with README lines; `src/` holds none.
- `git ls-files -i -c --exclude-standard` empty; `git diff --check` clean.

## Step 3: chain-100's reference

After steps 1 and 2 are committed: re-capture (`-PfluidRegressionCapture=true`, as commits `e616970c9`, `77152ecaf`,
`2f052f28f`, `4521b65c8` did), one commit, its message stating old and new values and the bound (the first final lane
measured 5.257e-15 relative in state, 1.705e-13 K, 3.331e-16 phase fraction, 2.996e-12 relative in flow, against the
declared 1e-6, 1e-4 K, 1e-6, 1e-3). If the junction change moves it beyond those figures' order, stop and report.

## Step 4: the second lane, once

```bash
LANE_SINCE=0ccf06f06 LANE_OUT=tmp/second-lane bash tools/merge-lane/lane.sh head > tmp/second-lane-console.log 2>&1
```

In the background; `tmp/INDEX.md` row. `LANE_SINCE` is the first final lane's commit (check that lane.sh takes it as
written; if the form differs, use the form its header documents and say so). State the selection and why each step is
due. Read it with `compare.mjs` against `tmp/final-lane/head` and `tmp/merge-lane/head`, the 68 watch seeds in a table.

Expected: every selected test green; chain-100 exact against step 3's reference; GameTests 141 of 141; campaign refused
0, harness exit 0, every closure in its bound; cold 6 past tick 2,023 on island 39.

- **Stop and report at once**, fixing and rerunning nothing: a failed test or GameTest, chain-100 not exact, a refused
  input, a closure breach, cold 6 held again on island 39 at ticks 2,021 to 2,023, or a watch seed that was clean in the
  first final lane and now holds in a class other than F.
- Cold 6 held later or elsewhere, bundled 241, coking 678, cold 101 and 803 as before: report, go on.
- A new wall-deadline hold: replayed once, alone; both readings reported; go on if clean alone.

## Step 5: the release commit (only after a lane with no stop)

`git rev-parse --short main` is still `30494c5ef`, else stop. One commit in the pattern of `94bd9cf35`: `[Unreleased]`'s
entries under `## [0.38.1] - 2026-11-30`, `mod_version=0.38.1`, the batch's row in `documentation/INDEX.md` and its
README (status, both lanes' commits and counts, what stays open). No merge into `main`. Keep `hold-trace-0373-scratch`.

## Report and cadence

`documentation/2026-11-30-hold-trace-0380/JUNCTION_DEPOSIT_REVIEW.md`, committed: step 0's numbers beside the
expectations; what was built (file:line, commits); the kept-values list of 1b; the tests' numbers; what moved; the lane
per task, against both earlier lanes; what stays open (bundled 241, coking 678, cold 101, 803, 226, 473, 514, coking
279, 431, 441, 621, bundled 678; the cadence; the equipment tests; snow as a phase of the junction's flash; the vessel
closure's differenced equilibrium rows). Summary at most 50 lines, the same text as your final message.

A stop comes at once with its options and numbers. Otherwise at most one update every 50 minutes: no per-step notes,
and do not end your turn between steps.
