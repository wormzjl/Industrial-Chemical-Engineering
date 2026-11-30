# Hold trace on 0.38.0

Purpose: the 0.38.0 final lane (62 watch seeds) left cold 6 and cold 431 held, which did not hold in main's 0.37.3 lane; coking 431 holds one island on main. The owner (2026-11-30): "run a full lane first before tracing". First the full lane on main's tree, read against the full lane of 2026-11-24; then the trace, on a brief from the main thread.

Lane: measurement (`tools/merge-lane/`), then solver. Class: measurement, then defect fix.

Status: In progress since 2026-11-30. Branch `claude/hold-trace-0380-ed35dd`, cut from `main` at `30494c5ef` (0.38.0 plus the desalter review documents).

## Documents

- [HOLD_TRACE_PLAN.md](HOLD_TRACE_PLAN.md): the main thread's brief for the trace (items A, B, C).
- [HOLD_TRACE_REVIEW.md](HOLD_TRACE_REVIEW.md): the trace: per item the expected behaviour, what the code did with file:line, the options; the step and interval tables.
- [HOLD_FIXES_PLAN.md](HOLD_FIXES_PLAN.md) and [HOLD_FIXES_REVIEW.md](HOLD_FIXES_REVIEW.md): the fixes after the trace, the merge preparation and the final lane: the brief and its review.
- [FULL_LANE_REVIEW.md](FULL_LANE_REVIEW.md): the full lane on `30494c5ef`: expectations, command, summary, the held seeds per line against three earlier lanes, the hold classes, the failed tests.

## History

- 2026-11-30: full lane, `LANE_FULL=owner bash tools/merge-lane/lane.sh head --all`, once on `30494c5ef`. Output in the worktree's `tmp/merge-lane/head/` (not tracked). 5,404 tests, 4 failed, all on `left-out.txt`: the three equipment failures of 2026-11-24 again, and `SharedSourceDepletionQualificationTest`'s pump-request test, which is new. chain-100 exact, 141 of 141 GameTests, and the 33 junction lines identical. Campaign clean of 1000: cold 992, bundled random 997, defaults 1000, coking 990, refused 0. One replay alone (bundled 59 and 678, coking 26): only 678 held again. Watch list + cold 72 226 473 514 and coking 397 707 (`ab587ef43`, 68 seeds). Review: `FULL_LANE_REVIEW.md`.

- 2026-11-30, trace item A (2 runs, head and 0.37.3; probe `hold-trace-0380-probe.diff`, `b7969e9a8`): the pump-request test's source is a bag that the compressor empties at 0.5 s on both codes; 0.37.3 then refused the interval on the empty vessel's ambient mass and the test passed through its refusal branch; `e5a2a3779` lets the interval complete, and the test's ledger check fails on the empty vessel. Proposed: the check skips an empty vessel.
- 2026-11-30, trace item B (2 runs): cold 6 stalls on junction 1's `equilibrium#2` at 1.000e-9, whose rounding floor is about 2e-15: the Jacobian row disagrees with the residual along a near-singular direction (pivot 3.6e-8). On 0.37.3 the island starts with junctions minted with LNG and tank 4 holding 3.48 kg; on head with ambient junctions and an empty tank 4.
- 2026-11-30, trace item C (1 run): cold 431 alone on one thread does not hold on the wall deadline; it holds at 9,785 on a line-search stall instead. The lane's hold ticks start the run's two heaviest intervals (493 and 629 Newton solves, solid deposition); the slice cadence follows wall time. The baseline worktree `.claude/worktrees/hold-trace-0373-scratch` (0.37.3) is kept.
- 2026-11-30, fixes step 1 (c8073187e, the class alone: 3 of 3): the pump-request test asserts an emptied bag as empty with its ambient state, and leaves left-out.txt; a rigid source keeps the compressor ratio limit (33.9 kPa, 15.5 % left). Step 2: 2a read (tank 4 fills from the flow on both codes; the trace review corrected); 2b run B3 (cold 6, third and last run): the stall is the block sweep forward-difference truncation error (1e-7 to 1.2e-5 relative) on junction 1 equilibrium rows along a near-singular direction; no undeclared column, colour conflict or kink. Stop at 2c: options to the parent (exact tangents, a smaller step, central differences, a stall tolerance).

- 2026-11-30, fixes step 2c, the parent's option 1 (4e03164b4): the equilibrium rows' entries in a node's own columns in closed form (PhaseLayout.equilibriumEntries, both sweeps); EquilibriumRowSlopeTest 4 of 4; the selected classes once (566 test classes and 11 hold gates, 3,662 tests, 0 failed; 29 classes print moved last digits, listed in HOLD_FIXES_REVIEW.md). Step 3, run C2: cold 431 alone runs to its end with the fix, no hold at 9,785.
- 2026-11-30, merge preparation: CHANGELOG [Unreleased] (two Fixed lines, one Changed); code guide fluid-solver.md (the equilibrium rows' closed form, the block sweep trap; snapshot 4e03164b4); tutorial: no change; translations: none (en_us.json untouched); tooling: the probes and scratch tests in tools/drum-hold-replay/trace/ with their README lines, the tools/INDEX.md row; main-reach.pl lists nothing this batch added; left-out.txt: the pump-request method removed, the three equipment records say they fail since 2026-11-23 (OBSOLETE_COMPAT_REVIEW K1, K2); FORMATS.md: no change.
- 2026-11-30, step 5 (final lane on 0ccf06f06): cold 6 still held, bundled 241 and coking 678 newly held; the stop. Oracle extension (1af8828e6): EquilibriumRowSlopeTest at crystals, a coked cracking stock and a phase without a tangent, 7 of 7.
- 2026-11-30, step 6 (the owner's choice "trace cold 6 first"), run B4: junction 1's two-phase equations have a fold (no root, exact Jacobian with smallest pivot 5e-10 to 1e-8; best reduction along the Newton step 4e-15); (a) and (c) refuted, (b) holds as a fold; the stop with options (a stability check first). Probe trace/hold-trace-0380-b4-probe.diff.
- 2026-11-30, step 7 (the parent's option 1, the check; ScratchColdFoldCheckTest once): B4's liquid past its spinodal (lambda_min -0.078), split a saddle (-0.018); an ethane liquid wanted (tm -7.98); CO2-I 36 times supersaturated; a vessel with the same contents deposits 0.041 kg of dry ice, +15 K, to a stable root in 9 iterations; crystals form only at a vessel's refresh (read); the bundled 241 and coking 678 table. Options to the owner.
- 2026-11-30, the junction deposit (owner: "Build it first"; JUNCTION_DEPOSIT_PLAN.md, JUNCTION_DEPOSIT_REVIEW.md): step 0 (0.0411 kg of dry ice at 131.53 K, no settle needed on the march), JunctionCrystals.settle and its trigger (1c82ba1a4; JunctionCrystalSettleTest 5 of 5; the small rig does not reach the fold), merge preparation (73466d7f6), chain-100 re-captured (d2d7a269e). Second lane on d2d7a269e: tests 3,621 of 3,621, chain-100 exact, cold 6 clean, campaign exit 0 and refused 0; stopped on one GameTest (completion budget, "Terminal ownership leaked"; an island with no junction); no release commit.
- 2026-11-30, the parent's option 1: the lane's GameTest step failed once (140 of 141) and passed on its replay alone (141 of 141). Cold 431 alone holds only on the wall deadline (island 37, tick 2,093). Cold 118 alone holds at island 36, tick 2,630, on "Interval substep limit" (40 rejections, all on the reconstruction's equation gate, last 1.81e-8), where the first final lane ran it clean: a stop; no release commit. Cold 101 and 803 now hold later: 101 at tick 1,295 (line search stalled, residual 0.141), 803 at 2,568 (reconstruction equation gate 9.6e-6).

## Open
- The GameTest sixtyFifthTerminalWaitsForTheNextTickWithoutAZeroBudgetDrain: a candidate timing race in its own check (outstandingJobs read in the tick of the 70th callback); not traced.
- Cold 118 (island 36, tick 2,630, reconstruction equation gate after junction settles): the parent's decision.

- The owner's choice per item of HOLD_TRACE_REVIEW.md (A: test check or rigid rig; B: Jacobian, stall tolerance or earlier trace; C: cadence or further trace). Nothing is built.
- The four failed left-out tests: under the upkeep rule they leave `left-out.txt`. Not edited here, and not fixed.
- `compare.mjs` prints no line for the coking campaign.
