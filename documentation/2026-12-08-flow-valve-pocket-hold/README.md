# A flow valve above a filling tank holds its island (2026-12-08)

**Status:** In progress since 2026-12-08. O4 is built and on the valve-law batch branch; the test world is green.
The merge documents are written (`MERGE_REVIEW.md`). **Not ready to merge:** the final lane failed one GameTest (a
column's cooling water warms 5.8 % more than its duty gives). Diagnosed (`GAMETEST_WARM_REVIEW.md`): the condenser
hands its water whole 20 s cycles of heat, so the test's mean is quantised by 8.1 % against its 5 % limit; that
code is `main`'s. In a run of the test alone on this code, energy is conserved and O4 does not touch the water line.
This batch changed the test's outcome in the lane; how is not traced. The owner's choice of a fix is open. Not on
`main`.

Found by batch [2026-12-08-valve-law](../2026-12-08-valve-law/README.md): hold-fuzz seed 156 with a flow valve. The
solver code is `main`'s (0.40.4), so the hold exists there; no stored campaign could reach it.

## The defect

- **The world:** a generator fills a tank through its liquid port. A flow valve stands on the line from a junction
  above into that tank's vapour port and points down. Above the junction is an empty tank.
- **Expected:** the valve passes nothing upward. The tank's pressure rises and the fill slows toward the generator's
  head. Nothing moves above the tank. Measured after the fix: 2.149 bar under a 1.87 m head at tick 20,000, the
  fill on an asymptote. The diagnosis's "2.3 to 2.4 bar and the fill stops" assumed a 1 m head.
- **The code:** the island holds once the tank passes about 1.03 bar ("Phase/device active-set cycle").
- **The mechanism** (measured and read, `../2026-12-08-valve-law/SEED156_HOLD_REVIEW.md`):
  1. the junction above the valve holds 5.85 kg of the generator's crude that no flow delivered;
  2. the valve line's column flips between the tank's vapour (22 Pa) and that crude (1,640 Pa) from pass to pass;
  3. the open valve at zero flow passes the tank's pressure up to the junction;
  4. the line to the empty tank is reopened, the valve sends vapour up, closes, and reopens on the crude's head.

## The changes weighed (O4 chosen by the owner and built)

| Change | What it does | State |
|---|---|---|
| O4 | A junction no source drives holds the ambient, whatever it was built on | Built. It changes what D46 and D55 state; 265 junctions in 199 seeds |
| O3 | A one-way device's line stands in its upstream end's column | Not built; 337 column choices in 199 seeds |
| O1 | A one-way flow valve starts closed when its upstream side is sealed | Not built; 523 solve starts in 199 seeds |

In a toy of the pocket each one alone solves every step of the fill. The toy does not rank them.

## Documents

- [REACH_COUNT_REVIEW.md](REACH_COUNT_REVIEW.md) (step P0): the counts and the test world's first run.
- [FIX_PLAN.md](FIX_PLAN.md): the options with their numbers, the recommendation and the build outline.
- [O4_BUILD_REVIEW.md](O4_BUILD_REVIEW.md): the build. The split, the change, the test world with its end state, the
  picked tests, the moved references, the quick check.
- [GAMETEST_WARM_REVIEW.md](GAMETEST_WARM_REVIEW.md): the diagnosis of the final lane's failed GameTest. The
  condenser's water reads whole column cycles; the series per water slice; options O1 to O3.
- [MERGE_REVIEW.md](MERGE_REVIEW.md): the merge preparation of the branch (this batch and the valve-law batch): the
  changelog, the version proposal, the code guide, the tutorial, the tooling cleanup and the final lane.

## History

- 2026-12-08: the owner asked for the fix plan ("Yes, plan the fix"). Step P0 goes to the diagnosis thread (Opus,
  high; it holds the trace and the code it read): a single-use probe that counts what O3, O4 and O1 would touch on
  the 200 flow-valve seeds without seed 156, and a test world built from seed 156's layout. Its brief is the
  thread's message of that time. The branch is cut from the valve-law batch branch, which holds the harness option.

- 2026-12-08: step P0 merged up to its review (023bdf346): probe 3ee695412 (the last commit that holds it), its
  revert d706c994c, the review b440d5ad5. One run, 199 seeds, clean 199, refused 0; its counters equal step 0d's less
  seed 156's share. The test world `FlowValveAboveFillingTankTest` (3da5bfd7f) fails with the stored hold; it stays
  on `claude/valve-law-seed156-5d1cc1` and is not merged, so this branch stays green. The main thread checked the
  counts against the run's report and that the probe left no change, then wrote `FIX_PLAN.md`.

- 2026-12-08: the owner chose O4 ("Yes, build O4"), which also rules on D46 and D55: a junction the balance leaves
  undriven is a placeholder, whatever it was built on. The diagnosis thread (Opus, high) builds it on its branch
  against the red test world: first a split of the 265 junctions into unfeedable and feedable (a gate: above 53
  feedable it reports before any change, and the main thread decides the rule's scope), then the change in
  `PassiveNetwork.mintJunctions`, the test world with its end state, the tests `affected.mjs select` picks, one
  199-seed check with flow valves on, and `O4_BUILD_REVIEW.md`. Its brief is the thread's message of that time.

- 2026-12-08: O4 merged into the valve-law batch branch (dfeede446). Commits: split probe 71c1fd108 (the last that
  holds it) and its revert 342def2e4; the change 6f6b25d73 and its refinement 1f73b7dd7; the test world's assertions
  801b7e0bb and c42891a20; the restated tests 20fcbc05e; the review 8e4bfb497 and 177c09954.
  - The split: 251 of the 265 junctions are unfeedable, 14 feedable, so the rule is "undriven".
  - The change: `PassiveStepSolver.balanceStarts` decides a junction not built as a placeholder on the ambient (its
    rest, its verdict, its state); `PassiveNetwork.mintJunctions` marks every undriven junction. No saved format.
  - The test world: green. No hold to tick 20,000, no flow through the valve, the upper tank empty, the junction
    above the valve a placeholder. The fill ends on an asymptote: 0.00097 kg/s into the tank at tick 20,000, falling
    at every sample, the tank at 2.149 bar under a 1.87 m head. The diagnosis's 2.3 to 2.4 bar assumed a 1 m head.
  - Picked tests: 571 then 417 test classes and the hold gates; the only failures were three tests of
    `LiquidHighPointTest` under the first form (fixed in the change) and four assertions that stated the old rule,
    restated with old and new values in the review.
  - The quick check: 199 of 199 seeds clean with flow valves on; passes 24,449 to 24,160, Newton iterations 106,831
    to 103,280, backtracks 74,885 to 63,662.
  - The main thread read the production diff and the test world's assertions, and checked the split, the quick
    check's lines and the first picked run's failures against the thread's stored reports; it ran nothing.
  - Not covered: the lane's `regression`, `gametest` and `campaign` steps, and the cold, defaults and option-off
    fuzz worlds. The quick check is one distribution with flow valves on.
  - The test world's hydrostatic balance is read on two densities, accepted by the main thread: the 1 m feed line on
    the junction's stream (770 kg/m3, what fills it), the tank's level on its settled liquid (834 kg/m3). On one
    density the residual would miss the line's loss by 4.2 % of the head.

- 2026-12-08: the owner asked for the merge preparation ("Yes, prepare the merge"). The main thread wrote the
  changelog lines, the code guide (four chapters), the tool index row and `MERGE_REVIEW.md`; one thread (Opus,
  medium) runs the batch's one final lane on its own branch and reports it. Read before the lane: a game network
  already reads the nitrogen ambient at its compile, so O4 adds no failure for a basis without nitrogen; no class of
  `src/main` became unreachable. The version and the merge are the owner's.

- 2026-12-08: the final lane ran once on `acd8b2cbf` (thread on `claude/valve-law-final-lane-985331`). 2,739 unit
  tests passed, chain-100 is exact, the campaign shows no new hold and `refused=0`. One of 184 GameTests failed:
  `aColumnRunsInItsPlantStopsAndLeaves`, the cooling water's warm-up 22.45 K against 21.22 K expected (limit 5 %).
  `main`'s code for that test is the code of the last lane that passed it (`f905ee2a6`, read), so this batch moved
  it. The main thread sent the diagnosis to the build thread (Opus, high): code reading and one probed run of that
  GameTest batch, to decide between a backlog released in the test's window and a standing energy imbalance; no
  fix. The lane's table and the moved printed lines are in `MERGE_REVIEW.md`.

- 2026-12-08: the diagnosis merged into the batch branch (049ace60d): probe `9c7030638` (the last commit that holds
  it), its revert `87965fafc`, the review `3cd74664f` and `c20460a66`. One run of the batch `column-operation`
  alone; it passed (21.029 K, 1977.98 mol taken), so it was not in the lane's state. Measured on this code: energy
  conserved to 0.08 %, the transit bounded, no placeholder and no `MINT` on the water line, the outlet swinging
  between 298.5 and 327.2 K as the water takes whole 20 s cycles of the condenser's heat. The main thread read
  `ColumnOperation.heatRead` (the condenser and the reboiler read all that is owed; only the pumparound's cooler
  reads at the column's rate) and checked the review's table against the probe's log at four ticks and its result
  lines. The lane's 13 deliveries are arithmetic on its stored line. The options go to the owner.

- 2026-12-08: the owner chose "Plan O1", then "finish this whole task and get this merged with a minor version
  bump". The main thread read `ColumnOperation.heatRead`, `rate`, `room`, `owed`, the relay's use of the due heat
  and the F2 tests, and ran a toy (`tmp/condenser-rate/toy.mjs`, scratch): a lump per cycle reproduces the probed
  run's booked heat within 0.05 % of a lump and the lane's 22.45 K at one window start; the rate rule keeps the
  test's mean within 0.1 % at every phase. `CONDENSER_RATE_PLAN.md` holds the design: one statement in `heatRead`,
  on the heat's magnitude so that the reboiler's negative due takes it too. The build thread (Opus, high) builds
  it, runs the picked tests and the GameTest batch, and, past a gate, the lane again.

## Open items

- **The failed GameTest** (above). The batch is not ready to merge until O1 is built and the lane is green.
- O1's one choice the physics does not force: a backlog drains over the 240 s hold, the cooler's form, where the
  condenser took it at the bound. Open to the owner's veto.
- Not shown: how this batch changes the test's outcome in the lane. The plant's take in the full GameTest set went
  from 2134.13 to 1301.30 mol; the run alone on the same code took 1977.98 mol; the 2026-12-03 lane had 1301.30 mol
  and 12 deliveries. Conservation was measured in the run alone, not in the lane's set.
- The test's later stages (the cut feed, Stop, the kept contents, the accounts) have not run on O4 in the lane's
  full set: the test stopped at the warm-up. They passed in the run alone. The next lane's GameTest step is their
  first run there.
- O1 has unread parts: F2 of 2026-11-28 (`../2026-11-27-port-lines-and-desalter-unit/README.md`) gave the cooler the
  rate rule and kept "the condenser's water and the reboiler read all that is owed, as before", with no reason
  recorded against the wider rule; `ColumnRunTest.aPumparoundCoolerIsOwedItsHeatAtTheDutysRate` pins "the
  condenser's water handed all its transit"; the reboiler's due is negative, and `owedOverSlice` passes a negative
  due whole, so the reboiler needs a signed form. O1's effects are candidates until a plan checks them.
- Of the test-only options only O3's balance was measured (0.1 % in the run alone). O2's error for a window on whole
  cycles is not shown: deliveries land on water slices, with caps and remainders.
- Not on `main`. The merge, the version and any push are the owner's (`MERGE_REVIEW.md`).
- The refinement is wider than the split measured: a junction whose rest the built fluid's head took to 0 or below,
  which the balance stated before, now rests on the ambient. The one known case is `LiquidHighPointTest`'s top; how
  many such junctions the seeds hold is not counted.
- Closed (read, 2026-12-08): a basis without nitrogen. `NetworkReduction.ambient` throws on one
  (`FluidThermodynamics.initialNitrogenCharge`), and `balanceStarts` now calls it at a mint. Every game network is
  already compiled with that ambient (`FluidFacts` 995, `PhysicalRegistry` 196 and 655), so such a basis fails at
  the compile, before any mint. O4 adds no failure there. A graph a test builds directly was not read.
- Four assertions that pinned earlier rules are restated. The owner's choice of O4 covers the first ("a junction
  built on a fluid keeps it", (z4)). The other three reverse earlier fixes in effect; read from their commits:
  - `813955557` (an evacuated train was minted at 400 Pa or at a 4 bar seed): its cause stays gone, an undriven
    junction now takes the ambient, not a number of the balance.
  - `2b9e90162` (a junction kept at its built 3.7 bar above empty tanks held `HoldClassWorldsTest`): the rest at the
    lowest receiver's pressure stays, on the ambient's density. `HoldClassWorldsTest` and `DesalterFieldWorldTest`
    were in the first picked run and passed unchanged (read from the run's log).
  - `543670aee` ("a pocket built below its rest pressure keeps it", after a 0.5 bar pocket was raised to 1 atm):
    this one is reversed. A pocket built below 1 atm now reads the ambient's 1 atm as a placeholder. It holds no
    fluid, so nothing is raised or created, but a pocket in a vacuum part of a plant no longer shows its built
    vacuum. No test covers a sub-atmospheric line started through such a junction.
- `balanceStarts` has one caller, `mintJunctions` (read), so the change acts only at a mint.
- `LiquidHighPointTest`'s water-built tests now start as its placeholder tests do; whether to prune them is open.
- The proof of the fix is the test world: red on `3da5bfd7f` (in this branch's history, on `main`'s solver), green
  on the fix. Seed 156 itself was not run on the fix and may not be replayed; the lane's campaign does not turn
  the flow-valve option on, so only the test world guards this hold.
- Not built: O3 (the column flicker, 107 accepted solves in 199 seeds) and O1.
