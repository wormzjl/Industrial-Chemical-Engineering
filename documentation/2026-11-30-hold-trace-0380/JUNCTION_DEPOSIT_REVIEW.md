# Junction crystal deposition and its three lanes: review

Plans: [JUNCTION_DEPOSIT_PLAN.md](JUNCTION_DEPOSIT_PLAN.md) and [JUNCTION_DEPOSIT_PLAN_2.md](JUNCTION_DEPOSIT_PLAN_2.md) (the parent's briefs, committed unchanged as `962b31ce1` and `299b05b9c`). Branch `claude/hold-trace-0380-ed35dd`. Labels: measured (M), read (R), computed (C), candidate.

## Summary

**Release 0.38.1 is committed on `claude/hold-trace-0380-ed35dd` (commit "Release 0.38.1"). It is not merged into `main` and not pushed; `main` is still `30494c5ef`.**

**What the batch changes (M, R):**
- **Junction crystal deposition** (`1c82ba1a4`, narrowed in `357f3bc6a`): a junction's buffer settles at its crystal equilibrium, at constant pressure and enthalpy. It does so only where `PassiveIntervalSolver.run` would hold on "Substep refinement exhausted", once per start time. The step loop then starts again at the size the refinement began at.
  - Cold 6's junction 1 (a 92 % CO2 liquid past its spinodal, with no root for any step) freezes 0.0411 kg of dry ice at 131.53 K and becomes a stable ethane liquid. Cold 6 now runs clean to its end at tick 14,021.
  - `JunctionCrystalSettleTest` passes 6 of 6. In test 6, the unsettled stalled rig exhausts its refinement, settles once, and completes the interval.
- The equilibrium rows' exact slopes (`4e03164b4`), the pump-request test (`c8073187e`), and chain-100 re-captured (`d2d7a269e`).

**The first trigger and why it was narrowed:** `1c82ba1a4` settled on any rejected step. In the second lane, cold 118, which the first final lane ran clean, held alone at island 36, tick 2,630, on the reconstruction's equation gate after 21 settles. The owner chose "Narrow trigger, third lane". Now an interval that never reaches the exhaustion exit never settles.

**The three lanes (M; campaign exit 0, refused 0 and no closure breach in all three):**

| Lane | Commit | Tests | chain-100 | GameTests | Campaign held: cold / bundled / coking |
|---|---|---|---|---|---|
| First final | `0ccf06f06` | none due (step 2's 3,662 stood) | not exact (5e-15; re-captured later) | 141 of 141 | 6 / 3 / 9 |
| Second | `d2d7a269e` | 3,621, 0 failed | exact | 140 of 141; alone 141 of 141 | 7 / 3 / 9 |
| Third | `c7a522fea` | 2,604, 1 failed; alone 1 of 1 | exact | 141 of 141 | 5 / 3 / 9 |

**The third lane against the construction (M):**
- The 57 seeds that never reached the exhaustion exit end as in the first final lane.
- Cold 6, 118 and 431 are clean.
- Cold 101 holds later (tick 1,294). Cold 803 holds at its old tick, 2,448, with a new residual (0.183).
- The other 8 watch seeds hold as in the first final lane.

**The two lane failures, each replayed once alone and passed:**
- Second lane: the GameTest `sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain` ("Terminal ownership leaked"). Alone: 141 of 141.
- Third lane: `BlanketDrainWorldTest`. Its drain held on the wall deadline (tick 454, island 18) under the lane's load.
  - On the same `src/` it was clean in step 1b and in the replay alone, both with the same result line (low 0.0028, pad 121.35 to 123.19 kPa).

**Open:**
- The crawl after a settle (cold 118 under the first trigger): candidates (a) to (c), not traced.
- The GameTest's own timing check: `outstandingJobs()` is read in the tick of the 70th callback.
- `BlanketDrainWorldTest` reads wall time under the lane's load: a task of its own, with the wall-time cadence.
- Holds:
  - cold 101, 226, 473, 514, 803;
  - bundled 241, 579, 678;
  - coking 6, 118, 157, 246, 279, 431, 441, 621, 678.
- The wall-time cadence. The equipment tests K1 and K2 (left out).
- Snow as a phase of the junction's flash inside the step. The vessel closure's differenced equilibrium rows.
- `compare.mjs` prints no coking line.
- Merge into `main`, the version choice and the push are the owner's.

The sections below are in the order of the work. The second lane's summary as written then is replaced by the one above.

## Step 0: the law on cold 6's junction contents (scratch, one run, M)

`ScratchColdFoldCheckTest.stepZeroTheConstantPressureSettleAndTheMarch` (in `tools/drum-hold-replay/trace/ScratchColdFoldCheckTest.java.txt`) was copied into `src/test` for the run and removed after, then run alone once. The inputs are B4's junction 1 literals: 118.902688 K, 133,077.9 Pa, the slot amounts. The arriving stream is the LNG generator's (163.86 K, 5,608.6 kPa) at tank 4's feed fractions, because the B4 dump holds no arriving mass fractions or enthalpy.

| Check | Expected (C) | Measured |
|---|---|---|
| CHECK 5, dry ice | at least 95 % of the CO2 | **0.0411425 kg**, 0.9348 of 0.950029 mol (98.4 %) |
| CHECK 5, T | 125 to 136 K | **131.5295 K**, at 133,077.9 Pa |
| CHECK 5, phases | a stable liquid or none | liquid 0.6433 mol (C2H6 86.8 %, CH4 12.5 %, N2 0.54 %, CO2 0.21 %), λ_min **+0.931**; vapour 39.309 mol |
| CHECK 5, drive after | within the deadband | −8.0e-13 |
| CHECK 5, H' = H − Σ Δm·offset | to rounding | buffer of 0.934726 kg: −2.538623679e5 J → −2.322236604e5 J; residual **−5.8e-11 J (2.3e-16 relative)**; the open wall's work (−3,744.3 J) not booked |
| CHECK 6, single increments from CHECK 5's contents (crystals inert) | small ones close | 2, 5, 10, 20 and 50 % of the buffer's mass all close with a stable liquid (λ_min 0.91, 0.84, 0.59, 0.35, 0.41); the largest that closes stable: **50 %** |
| CHECK 6, the march to 95 % feed in 2 % increments | a finite count of settles, order 10 | 152 increments to feed share 0.9507; **0 settles**; no increment fails; the end liquid (CH4 85 %, C2H6 7.7 %, CO2 7.0 %) λ_min 0.534 |
| CHECK 6, the pure feed at P and its enthalpy, fluid-only | closes (0.37.3 carried it, R) | **closes**: 116.75 K, liquid 35.46 mol per kg (CH4 85.5 %, C2H6 7.5 %, CO2 7.0 %), λ_min 0.541, split Hessian λ_min +0.110; supersaturated in CO2-I by 87.4 |

**Stop rule:** not met. After the settle, a 2 % increment closes with a stable liquid. The march needs no settle at any increment. The pure feed closes fluid-only.

**Against the expectation:** settles were expected in the order of 10, and the march needed none. Once the settle has taken the CO2 out of the 92 % CO2 liquid, the LNG mixes in through methane-rich liquids that stay stable all the way to the pure feed (C). The march adds feed without outflow (the buffer grows to 1,041 mol): a phase path, not the junction's turnover.

## Step 1: what was built (`1c82ba1a4`)

- **`JunctionCrystals.settle(graph, model, checkpoint)`** (`JunctionCrystals.java`, the public-in-package static and its private one-node form):
  - It skips any node that is not a junction, or that is fixed, unsized or not competing (`VesselCrystals.competes`).
  - The buffer's solids are taken one size per solid.
  - `closed` = `ConservativeTransport.repartition(model, state, bufferMoles, false).withSolids(solids)`. It keeps T, P and the phases (R, its javadoc); only the solids are replaced, by the buffer's.
  - The open vessel is `new Inventory(V, moles, H − P V, solids, LEVEL_HEAD_HEIGHT, true).withAmbient(P)`, with V = `closed.volume()`, so `VesselCrystals.settle` takes its constant-pressure branch.
  - `H' = U' + P V'`. The node keeps its tags (`with`), is no longer a placeholder, and its state is the settle's.
  - A `Nonconvergence` or `ThermoHold` leaves the junction as it was; other exceptions pass through.
  - The wall work is not booked. The world ledger (`WorldTopologyLedger.MaterialTotal.plus`: a crystal as its component, energy plus mass × offset) closes, by the identity H' + m·offset = H (test 1 and step 0, 2.3e-16).
- **The trigger** (`PassiveIntervalSolver.run`, the `Nonconvergence|IllegalArgumentException|StateChangeRejection` block):
  - A local `settledAt` beside `reopenElapsed`. On a rejection other than a `StateChangeRejection` at a start time not yet settled, it calls `JunctionCrystals.settle(accepted, …)`.
  - When that returns a graph: the rejection is recorded (`lastRejection`, the attempt, the reason key, `rejectedCount++`), then `accepted` = the settled graph, the particle vectors are rebuilt, `junctionCrystalSettles` is counted, and the loop continues. There is no halving, no `consecutiveRejects++` and no `growth.refused`.
  - When it returns null, the block runs as before.
- **The counter**: `SolverDiagnostics.junctionCrystalSettles`, in the counters map beside `restStops` and reported by the three hold-fuzz harnesses (`tools/unified-thermo-port-forms/{harness,hold-fuzz-bundled,hold-fuzz-cold}`).
- **Docs**: `JunctionCrystals`' class comment (the amendment, the rule, cold 6's numbers, the accepted lag on the plain integrate path); `VesselCrystals` (now one of two places crystal mass moves); `InventoryEquilibrium.mayConvert`.
- Save formats: no change. A junction buffer's solids are already written (R, `FluidCheckpointCodec.state`, every node's inventory solids).

**What the interval reads from its start, and why each value stays or is rebuilt (R):**

| Value | Where | At the settle |
|---|---|---|
| Particle vectors (WP5v) | `implicit.particles(...)`, `PassiveIntervalSolver.solveKept` | rebuilt from the settled graph (`NetworkReduction.particles`) |
| The rate solver's particle vectors | `rates.particles(...)`, `SolidEventIntegrator.solve:323` | kept: `rates` serves only the interval start's rate solves (`portRate`), which run before any step |
| `last` (the previous accepted step) | `run` | kept: its flows are start guesses; its states feed the start-of-step guard, which judges the pipes' flows at t0; the settled junction's crystals are judged by `checkFilters` on the step's result states |
| `carriedFlows` / `carriedModes` | keyed by `flowKey` (pipes and closures) | kept: the settle changes node inventories only, not pipes |
| `rateFlows` | one rate solve at the segment start | kept: start guesses only |
| `coldSeed` | keyed by graph identity | recomputed (the settled graph is a new instance) |
| The stage guard and `still` | built on the segment's start graph (`SolidEventIntegrator.guard`) | kept: pipe geometry and still pipes; it may declare a deposition in the pipe leaving the junction (the intended behaviour) |
| `growth`, `reopened`, the jump test's memory | `run` | kept; the settle path records no refused size |
| The plain `integrate` path (`StageGuard.NONE`) | `solveKept` | the new crystals are carried with no deposition check until the next interval's start decides `SolidMobility.monitored` (the accepted lag, in the class comment) |

## Step 1d: tests

The selected test run: `affected.mjs select --since HEAD` named 554 `test` classes and 11 hold gates (plus `fluidSolverRegression`, step 3's). They ran once with the new class (`tmp/step1-run/`): 3,621 tests, 1 failure, which was this class's test 4.

| Test | Result (M) |
|---|---|
| 1. cold 6's junction settles | 0.0411425 kg of dry ice at 131.5295 K, 133,077.9 Pa. Components conserved to 1e-12 relative, H' = H − m·offset to 1e-12 relative, the state at the buffer's amounts, the drive after within the deadband, and a second settle returns null |
| 2. warm (300 K, 5 % CO2) and undersaturated (150 K, 0.1 % CO2) junctions | null |
| 3. a generator, a void and an unsized junction holding the supersaturated state | null, the graph untouched |
| 4. (first form) the LNG line, generator → 5 mm restriction → placeholder junction → void | **failed**: 20 slices, 20 steps accepted, 0 settles. The junction stands supersaturated (largest drive 4.85) and every step solves, so this small rig does not reach the fold |
| 4. (as kept) the step-level rig on the stalled state | tank 4 (B3), junction 1 at B4's stall, tank 7 (B3), with the junction settled. Three 0.1 s intervals complete and the ledger closes. The solid events close pipe 41 (junction → tank 7) at t0 for deposition (0.0125 m/s against 2.09 m/s). Tank 4's own refresh freezes 0.753 kg; the island holds 0.794 kg of dry ice. A settled graph as the start of the solid events, not a flowing step out of the junction |
| 5. the line, junction minted on the feed and on a placeholder | 20 slices each, 0 settles, the junction supersaturated (drive 4.85); ledgers within 2.1e-8 (components) and 1.7e-10 (energy) of their bounds |

The class was then run three times alone (`tmp/step1-run/class-rerun*.txt`): after test 4's change to the rig, after giving the rig's tanks their own volumes (the first form rested), and with a print of each slice's rejection reasons. The last run gave 5 of 5.

**Results that move:** none. Against step 2's run (`tmp/hold-trace/step2-run/printed.txt`), 11 classes differ only in line order, object hashes, timings, allocations or new test lines (`tmp/step1-run/moved.mjs`).

## Steps 2 and 3

- `73466d7f6`:
  - The CHANGELOG `[Unreleased]` gains the junction deposit line (the amendment of D23 and D61). The Jacobian line now says it made the equilibrium entries exact and that cold 6's cause was the fold.
  - Code guide: `fluid-interval.md` (the rule, the trigger, the counter, the line counts) and `fluid-solver.md`, snapshots `1c82ba1a4`.
  - FORMATS.md: no row. Tutorial: no change (no English line says crystals form only in vessels). Translations: none.
  - `git ls-files -i -c --exclude-standard` is empty, `git diff --check` is clean, and `src/` holds no scratch class.
- `d2d7a269e`, chain-100 re-captured. Against the old capture: state 5.257e-15 relative (pressure; moles 4.383e-15), temperature 1.705e-13 K, a free-water volume 1.08e-14 relative, flow 2.996e-12 relative. The declared gate is 1e-6, 1e-4 K, 1e-6 and 1e-3. These are the first final lane's figures; the fixture counts 0 junction settles.

## Step 4: the second lane (`LANE_SINCE=0ccf06f06 LANE_OUT=tmp/second-lane bash tools/merge-lane/lane.sh head`, on `d2d7a269e`, M)

`lane.sh` takes `LANE_SINCE` as written.
- Selection: test 554 of 679 classes and holdGates 11 of 11, because `PassiveIntervalSolver` and `SolverDiagnostics`, loaded by nearly every fluid test, changed. Column and equipment gates: none. chain-100, the GameTests and the campaign are due, because `SolverDiagnostics` changed.

| Step | Result |
|---|---|
| test + holdGates | 3,621 tests, 0 failed |
| chain-100 | exact (every deviation 0) |
| GameTests | **140 of 141**: `sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain` failed ("Terminal ownership leaked") |
| Campaign | 68 watch seeds; harness exit 0 on every line; refused 0; no closure breach; junction settles: cold 199, bundled 0, coking 0 |

| Line | Morning lane (`30494c5ef`) | First final lane (`0ccf06f06`) | Second lane (`d2d7a269e`) |
|---|---|---|---|
| cold random (18) | held 6, 72, 101, 226, 431, 473, 514, 803 | held 6, 101, 226, 473, 514, 803 | held 101, **118 F**, 226, **431 F**, 473, 514, 803; **6 clean** (end 14,021) |
| bundled random (14) | held 59, 431, 678 | held 241, 579, 678 | held 241, 579, 678 |
| coking random (36) | held 6, 26, 246, 279, 397, 431, 441, 621, 707, 908 | held 6, 118, 157, 246, 279, 431, 441, 621, 678 | the same nine |

Cold seeds against the first final lane (M):
- 101 held at tick 1,281 then; now at 1,295 (line search, residual 0.141).
- 803 held at 2,448 then; now at 2,568 (equation gate 9.6e-6; class E5 → E4).
- 226, 473 and 514 hold as before.
- 118 and 431 are wall-deadline holds (class F). Cold 431 already flipped between these classes across lanes, with the wall-time cadence (HOLD_TRACE_REVIEW.md, C).

Coking was compared by hand from the seed lines; `compare.mjs` prints no coking line.

## The parent's option 1: the replays (M)

**GameTest step, replayed once alone** (`tmp/second-lane-gametest-replay/`, the lane's own command for the step, not stamped): **141 of 141 passed.** So the GameTest step failed once in the lane (140 of 141, `sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain`, "Terminal ownership leaked") and passed on its replay. The test goes under "Open" as a candidate timing race in its own check: `outstandingJobs()` is read in the same tick that the 70th callback ran (`FluidCompletionBudgetGameTests.java:85`). Not traced; a task of its own.

**Cold 118 and 431, each replayed once alone** (`tmp/second-lane-seed-replays/`, the cold harness, one seed, one thread):

| Seed | First final lane | Second lane (8 threads) | Alone (1 thread) | Junction settles alone |
|---|---|---|---|---|
| cold 118 | clean, end 14,651 | island 36, tick 2,630 (committed 2,598): wall deadline | **island 36, tick 2,630 (committed 2,598): "Interval substep limit; no partial interval may commit": advanced 0.0188 of 2.446 s, 984 steps accepted, 40 rejected, every rejection "Conservative reconstruction fails equation gate" (last 1.81e-8)** | 21 |
| cold 431 | clean, end 14,158 | island 37, tick 2,093: wall deadline | island 37, tick 2,093 (committed 2,091): wall deadline | 18 |

**The stop (the parent's rule for step 2):** cold 118, held alone, holds in another class (an E-class substep limit on the reconstruction's equation gate) at a place where the first final lane ran clean. Cold 431 holds alone only on the wall deadline, which the rule lets pass. No release commit; step 5 not done.

What the hold's state shows (R, `cold-118-report.txt`, STATE island 36):
- Island 36 holds a tank (id 1: 131.5 K, 377 kPa, 1.98 kg of solids), an LNG generator (154 K, 2.9 MPa), a void, and six junctions.
- Two of the junctions hold crystals: id 26 holds 0.0693 kg and id 35 holds 0.1190 kg. The other four hold none, at 121 to 131 K and 101 to 328 kPa.
- The seed counted 21 junction settles. Whether those two junctions' crystals came from a settle, or were carried from the tank, is not read.

Candidates (not traced, not confirmed; the brief allows no trace of a held seed):
- (a) The reconstruction's equation gate refuses steps out of a junction whose crystals the settle put there: its booking against the Newton point's solid rows, at the junction's new seed share.
- (b) The interval's start values kept across a settle (`last`'s states read by the start-of-step guard) disagree with the settled junction.
- (c) The hold is not the settle's: the interval runs on a trajectory that the earlier settles changed, and this island hits a reconstruction gate case of its own.

The first final lane ran this seed clean, and the only solver change since is the junction settle, so (a) to (c) all point to the settle's consequences.

## The narrowed trigger (JUNCTION_DEPOSIT_PLAN_2.md) and the third lane

**Built (`357f3bc6a` code and test, `c7a522fea` documents; brief `299b05b9c`):**
- `PassiveIntervalSolver.run`'s rejection block is back to its form before `1c82ba1a4`.
- At the exhaustion exit (20 rejections in a row, or a step below the clock's resolution), the junction buffers settle once per start time. The step loop then starts again from the settled graph:
  - at the size the refinement began at (`beforeRejects`, set when `consecutiveRejects` becomes 1);
  - with a new `GrowthHold` and `previousStateChange = 0`.
- If the settle returns null, or the refinement is exhausted a second time at the same start time, the interval holds as before.
- `JunctionCrystals.settle` is unchanged. The class docs, CHANGELOG and code guide say "where the step refinement is exhausted".
- The transition catch is a block of its own and cannot reach the settle.

**Test 6** (the stalled rig, junction 1 unsettled, one interval, M): 20 line-search stalls, the refinement exhausted, 1 settle (0.0411425 kg). The interval completes, the ledger closes, and the solid events then close both pipes for deposition. The rig reproduces the fold.

**Selected run** (`tmp/step1b-run/`, `affected.mjs select --since 299b05b9c`: test 390 classes, holdGates 7): 2,604 tests, 0 failed. No result moved against step 1d's run: the 6 classes that differ do so only by line order and timings, plus test 6's new lines.

**Before the lane, from the first final lane's reports** (`tmp/step1b-run/third-lane-table.txt`, R):
- 11 watch seeds held on "Substep refinement exhausted" and may move: cold 6, 101, 226, 473, 803; bundled 241; coking 279, 431, 441, 621, 678.
- The other 57 must not move, wall-deadline holds aside. Of these, 50 ran clean; 7 held: bundled 579 and 678, coking 6, 118, 157, 246 (wall deadline), and cold 514 (interval substep limit).

**The third lane** (`LANE_SINCE=d2d7a269e LANE_OUT=tmp/third-lane bash tools/merge-lane/lane.sh head`, on `c7a522fea`, M):
- Selection: test 390 of 679 classes and holdGates 7 of 11, because `PassiveIntervalSolver` and the class docs changed since `d2d7a269e`. chain-100, the GameTests and the campaign are due.

| Step | Result |
|---|---|
| test + holdGates | **2,604 tests, 1 failed**: `BlanketDrainWorldTest.aBlanketedDrumOverfilledOnItsFeedDrainsWideOpenWithoutAHold`, "the wide-open drain: holds [Held[tick=454, island=18, committed=390, status=HELD: wall deadline]]" (`EventPathWorld.assertKeptUp:253`) |
| chain-100 | exact (every deviation 0; the fixture settles nothing) |
| GameTests | 141 of 141 |
| Campaign | 68 watch seeds; harness exit 0 on every line; refused 0; no closure breach |

**The campaign against the construction (M):**
- Every seed of the 57 ends at the first final lane's tick with its hold line.
- Cold 118 and 431 are clean, as in the first final lane.
- Of the 11 that may move:
  - cold 6 is clean (end 14,021);
  - cold 101 holds later, at tick 1,294 ("Substep refinement exhausted: Newton iteration limit at residual 3.06e-8");
  - cold 803 holds at its first-lane tick, 2,448, with a new residual (line search stalled at 0.183);
  - the other 8 hold exactly as in the first final lane.
- So the trigger now changes only seeds that reach the exhaustion exit.

**The stop:** a failed test (the brief's first stop rule). Nothing fixed or rerun, and no release commit.
- The test is a runtime world whose drain holds on its **wall deadline** (island 18, tick 454). The fill went as before: tick 327, peak 309.8 kPa, the same pad band 121.4 to 123.2 kPa. The run took 8.0 s.
- The same test passed on this code in step 1b's run (4.5 s, 4 workers). It also passed in four earlier runs today: the morning lane (7.9 s), step 2's run (6.1 s), step 1's run (5.8 s), and the second lane (16.3 s).
- A wall-deadline hold reads wall time, and the lane runs 8 forks beside the campaign's harness compile. Candidate: the machine's load, not the code (C).

Options for the parent:
1. Replay that test class once, alone (`--tests com.wormzjl.icheme.runtime.fluid.BlanketDrainWorldTest`). If clean, the lane has no other stop and step 5 goes ahead. Proposed.
2. Treat it as a wall-deadline flake, the class the campaign forgives, and go to step 5 without a replay.
3. Look at the world test's wall-deadline budget as a task of its own (it reads wall time inside a unit test).

## The parent's option 1 on the third lane's stop: the replay (M)

**`BlanketDrainWorldTest`, replayed once, alone** (`test --tests com.wormzjl.icheme.runtime.fluid.BlanketDrainWorldTest --max-workers 4`, no other Gradle or campaign running; `tmp/third-lane-test-replay/`): **1 of 1 passed, `BLANKET_DRAIN_RESULT held=clean`.**

`src/` is the same in all three runs: `c7a522fea` changes only the CHANGELOG and two code guide chapters (R, the parent's check).

| Run | Load | Drain result |
|---|---|---|
| Step 1b (`357f3bc6a`) | the selected classes, 4 workers | clean, low 0.0028, pad 121.35 to 123.19 kPa |
| Third lane (`c7a522fea`) | the lane, 8 forks, beside the campaign's harness compile | held at tick 454, island 18: wall deadline |
| Replay alone (`c7a522fea`) | this class alone | clean, low 0.0028, pad 121.35 to 123.19 kPa (the same line as step 1b) |

So, on the same code, the lane run held on wall time and the two runs without the lane's load did not. The test goes under "Open" as a world test that reads wall time under the lane's load: a task of its own, with the wall-time cadence. The lane has no other stop, so step 5, the release commit, went ahead.
