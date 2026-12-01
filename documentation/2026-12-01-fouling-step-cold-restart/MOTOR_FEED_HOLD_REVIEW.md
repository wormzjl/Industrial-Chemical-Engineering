# The line behind the desalter holds when the test world runs on motors fed with FE: review

2026-12-01. Subject: the review GameTest `review-column-test-world` with `CrudeUnitPlant.review(SizedPlant)`'s `motors` flag
true (`f3f10453f`). Island 1597, the line from the desalter's crude outlet through E-101's tubes and both heaters' coils to
the column's feed valve, logs `HELD: round deadline` at committed tick 5388 at every retry, and the start stops at `fed`.
With creative motors the same start passes. Diagnosis only; nothing under `src/` changed.

Labels: **measured** (a log, a save or a run of this task), **read** (in the code or a batch record), **candidate** (not
checked). Evidence in `tmp/motor-hold/` (not tracked): the parent's two logs and the held save's `data/`, the readers'
output, two offline replays (`tools/load-hold/MotorHoldScratchTest.java`) and three GameTest runs with a temporary probe
in `IslandCoordinator` (one line at each dispatch whose desalter outlet plan asks a flow, one at each completion of those
islands and of any job of 1 s or more), removed after.

## Expected

- The charge pump runs at 900 rpm in `SPEED` on its curve and fills the desalter at about 159 kg/s (0.184 m³/s at
  864.8 kg/m³); the desalter, rigid once filled, holds 1421 kPa. The pump is not in island 1597: its drive reaches the line
  only through the desalter's fill (read: island 1597 has no `Machine` pipe; its inlet is the desalter's outlet generator).
- When the desalter is brim full, its overflow goes to the crude outlet account each 100-tick cycle (20 s at factor 4) and
  the outlet asks that account over the next cycle (`DesalterCut.outletRate`: with no earlier credit, the account over one
  cycle). The first credit is the overflow of part of a cycle: 0 to about 3.2 t at 159 kg/s.
- That crude, 391 to 394 K at 1421 kPa, is let down through the desalter's crude valve into a line of nitrogen at
  248 to 251 kPa. Its light ends flash: the offline end state of one tick shows every junction two-phase at 390 K and 240
  to 320 kPa, vapour about half of each junction's volume. The nitrogen (15 junctions × 16.1 kg) leaves into the column's
  feed void at 270.9 kPa. The junction buffers are not inventory (read: code guide `fluid-interval.md`), so the model gives
  the line no fill delay: the first slice carries the crude to the column.
- Steady state: about 159 to 166 kg/s through the line, heated to 638 K, into the column at 271 kPa. The passing run
  measured 166.42 kg/s at the column's feed from t=5698 and 166.52 kg/s at t=5998.

## What the code did

1. **Measured.** The hold is the wall budget. Offline, the held job (slice 5388 to 5420, 6.4 s) ends `HELD: wall deadline`
   at 3000 ms of worker time with 2890 to 2953 ms of CPU. In GameTest run 3 (motors) every attempt took 3000 to 3002 ms of
   worker time, 2890 to 3000 ms CPU: CPU-bound, not starved. The log says `round deadline` because a result past the budget
   is dropped as late (read: `IslandCoordinator.completed`, `lateResult`; `missing`).
2. **Measured.** The three runs at 3 s start the line's first crude job at committed tick 5388, the desalter's cycle tick. What
   differs is the first credit: creative motors 1698.8 mol (18.97 kg/s asked, `most` 67.7 kg/s, slice 28 ticks); motors
   3241.3 mol (36.20 kg/s, slice 32 ticks, run 3) and 4008 mol (895 kg, 44.76 kg/s, slice 32 ticks, the parent's run). The
   committed state is the same in both drives: 15 junctions of 16.1 kg nitrogen at 298 K, both valves closed.
3. **Measured.** With creative motors that job passed in 2399 ms of worker time (2312 ms CPU), 80 % of the budget, and
   the next ones took 120 to 340 ms. The line then carried 166 kg/s; nothing held.
4. **Measured.** On the held save the job cannot be solved at all at its slice: without a wall clock (residual-evaluation
   caps of 2e6 and 2e7) it fails `Substep refinement exhausted: Singular Newton Jacobian` after 20 step attempts (4.0, 2.0,
   1.0, 0.5 s ...; reasons: Newton iteration limit 3, line search stalled 12, singular Jacobian 5). One tick (0.2 s) solves
   in 6 accepted and 5 rejected substeps, but in 4088 ms of worker time with the counters on: over the budget.
5. **Measured.** The retry ladder cannot pass it. Run 3 halved the slice 6.4, 3.2, 1.6, 0.8, 0.4, 0.2 s, then retried one
   tick at growing intervals; each attempt stopped at 3000 ms. The outlet's asked rate stayed 36.195 kg/s on every rung;
   only the bound `most` grew (113 to 3619 kg/s) as the slice shrank. **Read:** `IslandCoordinator.hold` says every hold
   changes the problem; for a flow a port plan states, a shorter slice does not change the arriving rate.
6. **Measured.** The cost is not smooth in the first credit. On the held state, the credit scaled with its rate and bound,
   on the real budget: 11.19 kg/s held, 18.97 kg/s passed in 1531 to 1541 ms (3 accepted, 2 rejected substeps, the line
   carrying 18.97 kg/s to the column), 26.86, 35.81 and 44.76 kg/s held, each at slices of 6.4 and 5.6 s.
7. **Measured: not a property of the motors.** Motors held in 2 of 2 runs, creative motors passed in 2 of 2 (the parent's
   run 4 and run 2 here). **Read:** world run 3 of batch `2026-11-27-port-lines-and-desalter-unit` (creative motors,
   2026-11-28) held on the round deadline at committed 5,388 too, and its replay passed. The motors move the first credit;
   whether a credit converges in 3 s is the line's own weakness.
8. **Measured.** The start's tick offsets and fill differ by drive: fill rate 0.0401 m³/tick (motors) against 0.0413
   (creative), desalter `filled` at t=5402 against 5497; the parent's run and run 3 differ by 767 mol in the first credit
   on the same code. **Candidate:** the brim moment's place in the 5288 to 5388 cycle sets the credit.

## At a 5 s wall budget (the owner's new default)

9. **Measured.** GameTest run 4: motors, `wallBudgetMilliseconds = 5000` in the run folder's config, the code at 3 s. The
   start ran 100 ticks later (drive t=300), so the first crude job started at committed 5488, first credit 2855.6 mol
   (31.89 kg/s). Every rung (6.4, 3.2, 1.6, 0.8, 0.4, 0.2 s, then one tick again and again) stopped at 5000 to 5002 ms of
   worker time, 4937 to 5000 ms of CPU; 13 holds, the start stopped at `fed`. So 5 s does not remove the hold, and it does
   not hide a slow job either: the job has no worker time to measure, because it fails with no clock (item 4). The creative
   run's first job, 2399 ms, has 2.6 s of margin at 5 s, and 0.6 s at 3 s.
10. **Measured.** Run 4 also held island 1531 (three nodes) on the round deadline at committed 5608 and 5740, with no job of
   1 s or more of its own. **Candidate:** a short job admitted beside the 5 s one and answered late.

## Not identified

- Why the step solver fails on this opening: which junction or row the singular Jacobian and the stalled line search come
  from (no per-node trace was taken). **Candidate:** all 15 nitrogen junctions turned into flashing two-phase crude
  buffers of 1 kg in one step (end state of item 4).
- Why the drive moves the brim moment and the credit (item 8).
- The 45 s pause in both creative runs (12:30:49 to 12:31:34, 13:22:40 to 13:23:25, at the desalter's cycle tick 5488):
  no fluid job of 1 s or more ran then (probe), and 45 s is the process solver's `deadlineMilliseconds` (read).
  **Candidate:** a column or desalter job running to its deadline.

## Proposals (for the owner)

- **E (the engine, proposed).** The line's first opening from the mint is a solver defect, not a budget matter: item 4
  fails without a clock. Diagnose the step solver on this job (Opus high, its own task) with the held save as its fixture:
  `MotorHoldScratchTest` reproduces it offline in one run, and item 6 gives a passing and four failing rates on the same
  state, so a fix is checked on all five. Done when all five pass within the budget; then a hold gate from the saved job.
  Effect: the test world starts on motors, and so would any plant whose outlet first fills a gas line; this is likely also
  the earlier open item "the cold island's first job against the wall budget". Risk: solver work moves references (the
  final lane re-records them) and may touch the phase rules.
- **L (the hold ladder, an owner decision).** Item 5: halving cannot help a rate a port plan states. Options: (a) leave
  the ladder; E removes this case; (b) after a budget hold at one tick, a port plan's outlet asks a fraction of its rate
  for one slice (a smaller first credit passed in item 6 only by chance: 11.19 kg/s held, so this is not a dependable fix);
  (c) the hold report names the case. (a) is proposed; (b) rests on an assumption the physics does not force.
- **T (the test world).** Keep the `motors` flag false until E is built; then flip it and run the review GameTest once.
  A test-world change that only moves the brim moment (another start tick, another fill rate) would only redraw the credit
  of item 6, so it is not proposed. A raised wall budget does not help either: item 4 fails with no clock, and item 9
  held at 5 s.

## Runs

| Run | What | Outcome |
|---|---|---|
| replay 1 | offline, held save, world run plus the job capped | wall deadline at 3000 ms; capped: singular Jacobian; one tick 4088 ms |
| GameTest 1 | creative, probe | server crash in the probe (an inlet plan has no moles); discarded |
| GameTest 2 | creative, probe | passed; first job 18.97 kg/s, 2399 ms; done t=5998 |
| GameTest 3 | motors (flag flipped in the worktree), probe | held at 5388 on every rung, 3000 ms each; stopped at `fed` |
| replay 2 | offline, credit scaled 0.25 to 1.0 | only 18.97 kg/s passed (1.5 s) |
| GameTest 4 | motors, 5 s budget in the run folder's config, probe | held at 5488 on every rung, 5000 ms each; stopped at `fed` |
