# A flow valve on one row (2026-12-08)

**Status:** Planned; the main thread recommends not building the row (2026-12-08, the plan's section 11). The owner's
ruling to stop the law is open. Seed 156's hold is fixed by O4 in batch
[2026-12-08-flow-valve-pocket-hold](../2026-12-08-flow-valve-pocket-hold/README.md). The counters and the harness
option of this batch are prepared for the merge with that fix (its `MERGE_REVIEW.md`); not on `main`.

Earlier on the same day: step 0 was built and ran, but its count was not valid: the fuzz worlds put no flow
through their flow valves. The second count (step 0d) is valid: the mode changes are 2.57 % of the passes of solves
with a flow valve (1.67 % of all passes), and one seed (156) held in its flow valve's island. The restated stop rule
says go on, by 0.57 points; the rule as first written says stop. Seed 156 is diagnosed: the proposed row would not
remove its hold; a one-way branch in the row and an undriven junction as a placeholder would bear on it. The law is
not built. Later the same day a toy showed the one-way branch alone goes singular, and the owner chose the
placeholder rule (O4) as the fix, built in the pocket-hold batch.

The owner asked whether a control valve modelled as a pressure drop source makes the fluid solver easier or harder,
then whether the current rule can be improved, then for the one-row law as a proposal with numbers.

## Answer so far

- The solver already finds the drop that meets the valve's target: the drop is an unknown of the valve's connection.
  A set drop would be harder (not passive, ill-conditioned, targets no longer exact).
- The valve's two limits are modes today (open, regulating). The proposal states them in one row,
  "the drop is 0, or the flow is on the target", with one start rule.
- The hold-fuzz worlds hold pressure valves only, so no campaign has run a flow valve's modes and none can count their
  cost. Step 0 adds a flow-valve option to the harness and three counters.
- Step 0's 200 seeds ran with no hold and counted 3 mode changes, 0 rescued passes and 3 balance restarts in 23,388
  passes. By the stop rule as written (0.013 %, no hold) that says "stop", but it is not the cost: 85 of the 103 flow
  valves stood at a dead end and 4 were in an island at the end. The generator places every device at the far end of
  its run (read, bundled and cold harness), so a valve carries flow only where a later item joins its far face and
  leads to a boundary. By the run's layouts 4 flow valves and 2 pressure valves, of 189 valves in seeds 1 to 200, stand
  between two boundaries (`tmp/valve-law/trace.mjs`, scratch; the 4 are the 4 in an island).

## Documents

- [VALVE_LAW_PLAN.md](VALVE_LAW_PLAN.md): the proposal. Expected behaviour, what the code does, the two forms, the toy
  numbers, the rules one by one, the results that move, the measurement and the owner's options.
- [STEP0_COUNT_REVIEW.md](STEP0_COUNT_REVIEW.md): step 0's 200-seed run, the counters and the validity table of the
  flow valves; the second count (step 0d).
- [SEED156_HOLD_REVIEW.md](SEED156_HOLD_REVIEW.md): the hold of seed 156 with a flow valve. Expected behaviour, what
  the code did, the mechanism (measured, read, candidate), options O1 to O4.

## History

- 2026-12-08: code read (`StepEquations.edgeRows`, `DeviceModes`, `ControlConstraints`, `PassiveStepSolver` pass loop,
  `BalanceStart`, `HoldFuzzTest`); toy check `tmp/valve-law/toy.mjs` (scratch, not tracked); proposal written
  (f0793a9fd), then revised after a review. No Gradle run. The toy changed the proposal four times:
  - the target as a cap in the line's law did not converge with full Newton steps, so the row keeps the drop unknown;
  - the drop is scaled by the connection's drive, not by the island's pressure;
  - the flow branch is stated on the law's flow (the carried flow reproduces the record 5.25 to -75.9 kg/s);
  - the reopening test K1 and the start above a mover's bound stay, as the row's start rule.

- 2026-12-08: the owner took step 0 ("Yes, step 0"). One thread (Opus, medium) builds it on its own branch: three
  counters in `SolverDiagnostics`, the option `-PholdFuzzFlowValves=true` in the lane's bundled harness, then 200 seeds on
  today's code. Its brief is the main thread's scratch file `tmp/valve-law/STEP0_BRIEF.md` (not tracked; the worktree guard refuses a
  write to the main checkout's `research/`). Lane: fluid step
  (`PassiveStepSolver`, counters only) and tools; no other unmerged branch touched these files on that day.

- 2026-12-08: step 0 merged into the batch branch (41cf3614b): the counters (ad95d4419), the harness option
  (2ff5e4b79), the review (04ebce06e, 9cdb72157). One run, 200 seeds, option on, `-PholdFuzzVerbose=true`: clean 200,
  refused 0, 103 flow valves, 247 target edits. The main thread read both diffs: the production change only counts;
  with the option off the layout and the `SEED` and `SUMMARY` lines are as before (read, not run). No test of the
  production change ran; it waits for the batch's final lane. The stop rule is not applied (see "Answer so far").
  The `COUNTERS` line gains the three names with the option off too; the lane's `compare.mjs` reads counters by name
  (read), so a stored lane still compares.

- 2026-12-08: the owner took the second count ("Yes, second count"), step 0d. The gate and the restated stop rule are
  in the plan's section 8, written before the run. The step 0 thread (Opus, medium) carries it out on its branch; its
  brief is the scratch file `tmp/valve-law/STEP0D_BRIEF.md`. Read for the brief, from the first run's report and log
  (scratch scripts `tmp/valve-law/candidates.mjs`, `end-devices.mjs`): 121 seeds hold a pipe a flow valve can be fitted
  on; a flow valve passes flow one way only; the end islands of the first run held 3 pump and 7 compressor
  connections (166 and 64 drawn).

- 2026-12-08: step 0d merged into the batch branch (5f29ca010): counters `flowValveSolves` and `flowValvePasses`
  (24a656121), one flow valve per seed on a pipe between two boundaries with a flow tally (0d0d2655c), the review's
  "Second count" (2df70d63e). Runs: one compile, seeds 1 to 24, seeds 1 to 200 once. Gate met (63 flowing, 37
  regulating, 53 open). 411 mode changes, 396 balance restarts and 29 failure openings in 15,982 passes; seed 156 held.
  The main thread read both diffs and checked the review's lines against the stored report. The result is in the
  plan's section 8. No test of the production change ran (counting statements only); it waits for the batch's final
  lane. Seed 156 was read from the report only, not replayed.

- 2026-12-08: the owner took the diagnosis of seed 156 ("Yes, diagnose 156"). One thread (Opus, high) on its own
  branch: code reading, one replay of the seed alone with a single-use pass probe, then `SEED156_HOLD_REVIEW.md`
  (expected behaviour, what the code did, the mechanism, fix options). No fix is built. Its brief is the thread's first
  message. The owner also started the proposed session "Hold-fuzz: devices in line" (its own batch folder,
  `2026-12-08-hold-fuzz-in-line`, cut from this batch's branch); it changes the bundled harness on its own branch.

- 2026-12-08: the seed 156 diagnosis merged into the batch branch (a658e1f61): probe 0b9b6fd6b (the last commit that
  holds it), its revert f770f2d92, the review 1597e6c77 and 5c0a1593f. One replay, alone; the hold repeated line for
  line. The main thread read the review and the code it cites (`OneWayClosures.reopenable` and `closeIllegalStarts`,
  `PassiveIntervalSolver` 379 to 385, `PassiveNetwork.mintJunctions`) and solve #80 of the trace (`tmp/seed156/probe.txt`
  in the thread's worktree): the review's table B stands line for line. The outcome is in the plan's section 8. The session "Hold-fuzz: devices in
  line" finished on its own branch (`claude/distracted-khorana-44748d`, batch folder `2026-12-08-hold-fuzz-in-line`,
  not merged here): with its option on, 33 pumps, 13 compressors, 14 pressure valves and 23 filters carried flow in
  200 seeds, and seeds 55 and 70 held.

- 2026-12-08: the owner said to continue. The diagnosis thread (Opus, high) builds a toy of the pocket on the
  trace's numbers: today's rules, the row with a one-way branch, O1, O3, O4 and two combinations, validated first
  against the review's table B. The main thread's hypothesis, to be refuted or kept: the cycle comes from the
  valve line's column, which flips between the tank's vapour and the junction's crude, not from the valve's mode
  rules. No Gradle run, no production change.

- 2026-12-08: the toy merged into the batch branch (5e10c9fc1; review section cda23557f; script
  `tmp/seed156/toy.mjs` in the thread's worktree, scratch). It reproduces the trace's cycle (pass 1: 102,980.05 Pa;
  head +443.9 Pa against +441.6 Pa). The one-way branch alone goes singular; O1, O3 or O4 alone solves every step.
  The main thread checked the section against the toy's output file and wrote the plan's section 11: do not build
  the row; fix the hold as its own package.

- 2026-12-08: the owner chose O4 for seed 156's hold and then asked for the merge preparation ("Yes, prepare the
  merge"). The fix, its build and the preparation of this branch are recorded in batch
  `2026-12-08-flow-valve-pocket-hold` (`O4_BUILD_REVIEW.md`, `MERGE_REVIEW.md`). This batch's part of the merge: the
  five counters and the harness option; its changelog line is under Changed.

## Code areas (if it is built)

`science/fluid/network/`: `FlowControl.Mode`, `StepEquations.edgeRows`, `DeviceModes`, `PassiveStepSolver` (start modes,
pass loop, `saturates`, `couples`), `BalanceStart.BalanceNet`, `StartSeeds`; `science/fluid/diagnostics/SolverDiagnostics`;
`tools/unified-thermo-port-forms/hold-fuzz-bundled/src/HoldFuzzTest.java` (step 0).

## Open items

- The row is not built (the plan's section 11). Seed 156's hold is fixed by O4 in batch
  [2026-12-08-flow-valve-pocket-hold](../2026-12-08-flow-valve-pocket-hold/README.md), on this branch, not on `main`.
- The toy is not the solver (no flash, a given tank pressure, one geometry, 7 of the 20 failed solves reproduced).
- Whether a campaign of the lane turns the flow-valve option on is not decided.
- Seed 156 was not run on the fix. O4's proof is the test world of the seed's layout; O3 and O1 were not built or
  run. The seed may not be replayed again, and the lane does not turn the flow-valve option on.
- The plan's sections 3 to 5 still state the two-branch row. They are not revised for the one-way branch.
- Ruled (owner, "Yes, build O4"): the crude in the undriven junction is not kept; an undriven junction is a
  placeholder, whatever it was built on.
- How the 411 mode changes spread over the seeds is not known.
- Why 58 of the 121 valves never carried flow is not traced (32 of the 34 hash-faced valves are among them).
- The flow tally counts every solved result, a refused interval's too.
- The fuzz campaigns barely run a device in flow: in seeds 1 to 200 the end islands hold 6 valve, 3 pump and 7
  compressor connections (189, 166 and 64 drawn). The generator places each device at the far end of its run. Not
  changed in this batch; the owner has not been asked. The filters are not reconciled (13 between two boundaries by
  layout, 184 filter connections in the end islands).
- The five counters and the harness option have no test of their own. The option-off identity was from reading
  until the batch's final lane, whose campaign runs the harness with the option off (`MERGE_REVIEW.md` of the
  pocket-hold batch).
- The start rule's mode choices and the moves to and from `CLOSED` are not counted by the counters.
- The plan's section 5 is a candidate list until the 200-seed check.
- The drive scale's floor for a line at rest is not chosen.
