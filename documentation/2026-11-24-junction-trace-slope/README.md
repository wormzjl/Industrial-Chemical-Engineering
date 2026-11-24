# Junction trace slope

Purpose: coking-random seed 15 held in the final lane of 0.37.1 on "Singular Newton Jacobian". Find the mechanism and fix it. Extended 2026-11-24 (the owner: "try fix more holds first"): the hold classes that remain in the campaign after that fix.

Lane: solver (`science/fluid/network/StepEquations`, `science/fluid/solver/PhaseLayout`, `SparseNewton`). Class: defect fix.

Status: In progress since 2026-11-24. The fix is built on `claude/hold-trace-c236d8` (`7f91ed8f8`, comment `a8d8691b7`), not merged. The owner's full lane ran on `a8d8691b7`: only the three known equipment failures of `main`, chain-100 exact, coking 15 and 77 clean. After it, six hold fixes and the removal of the one-valve exchanger bypass were built on the same branch (head `c74064529`); their selection run passes (4,138 tests), no seed was replayed and no lane has run on them. No merge preparation yet. These documents are on `claude/codex-merge-optimization-d7ebaf`.

## Documents

- [JUNCTION_TRACE_SLOPE_REVIEW.md](JUNCTION_TRACE_SLOPE_REVIEW.md): the expected behaviour, what the code did, the mechanism, the fix, its tests, the results that moved and what is left.
- [HOLD_CLASSES_REVIEW.md](HOLD_CLASSES_REVIEW.md): the ten seeds traced after the full lane, one per hold class: mechanisms, the fix forms chosen and why, what is not built.
- [SEGMENT_ARRIVALS_PLAN.md](SEGMENT_ARRIVALS_PLAN.md): fix 5b, a liquid's arrivals within the step in a port's segment decision. Refuted on its build: the threshold alone leaves no consistent segment where the line asks for more than the holdup and the arrivals. The exact law (a pinned liquid draws its holdup and its arrivals) is a package of its own.
- The trace of the hold: `documentation/2026-11-23-drum-island-hold/DRUM_HOLD_REVIEW.md`, "The two holds traced".

## Code areas

- `PhaseLayout.junctionAmountSlopes`: the exact slopes of a junction's mixing and normalization rows in its own total-amount columns.
- `StepEquations.differentiate`, `exactJunctionEntries`, `exactEntries`: the entries written in the block sweep and after the coloured sweep.
- `SparseNewton.Equations.exactEntries`: the hook the coloured sweep calls before the factorization.
- `JunctionAmountSlopeTest`.
- Tools, on the same branch: both hold-fuzz harnesses hold at the game's default budget (`dc93bd973`); the trace probes as a diff in `tools/drum-hold-replay/trace/` (`995ac582e`).

## History

- 2026-11-24: the hold traced by thread `hold-trace` (two runs of the seed alone): four empty Jacobian columns at a tee, trace amounts of 1e-22 differenced by 2e-28 against mixing rows of 1e-4. An old defect (0.7.0) that a moved trajectory met.
- 2026-11-24: the owner approved the exact slopes of the mixing rows. Built by the thread (`7f91ed8f8`): 3 new tests; the selected classes pass (`test` 427 classes and 2,759 tests, `holdGates` 87 tests). No pinned reference fails; the printed lines that moved are in the review. The seed was not replayed.
- 2026-11-24: the owner: "do a full lane first". Run once on `a8d8691b7` by the thread: 5,286 tests with the three known equipment failures of `main`, chain-100 exact, 142 GameTests, the campaign on 3 x 1000 seeds and 1000 coking seeds at the 3 s budget. Coking 15 and 77 clean; cold 995, bundled 995, defaults 1000, coking 968 clean of 1000. The watch list takes the 32 seeds that held and were not on it. Review, "The full lane".
- 2026-11-24: the owner approved tracing one seed per remaining class, then: "try fix more holds first" (no merge yet), and: "design P T will be another work package". Ten seeds traced by the thread (22 runs, probes kept in `tools/drum-hold-replay/trace/`, `5f64994a0`, `1145bc532`). Six fix forms chosen by the main thread and briefed to the thread: an exchange at the wall volume, phases named by mass density, a dead-end junction's continuity on its law flow, the pump's suction limit release, one flow for a port's segment, the closure's equilibrium rows at the step tolerance. `HOLD_CLASSES_REVIEW.md`.
- 2026-11-24: the six fixes built by the thread, one commit and one test class each (`7edf25cab`, `87669b815`, `34787127b`, `025a970d0`, `268cfe45b`, `d9eb5e4f0`). Fix 4's first form was refuted by the thread's check and rebuilt as the pass-key rule; fix 5 took the cap's saturation gap as its band. The owner: remove the one-valve exchanger bypass from the solver; checked that no saved world registers one, built as `c74064529`. One selection run at `c74064529`: 4,138 tests, 0 failures, no pinned reference moved. Diffs read and results counted by the main thread. `HOLD_CLASSES_REVIEW.md`, "The fixes built".
- 2026-11-24: fix 5b designed by the main thread (the decision against holdup plus arrivals, the pinned draw unchanged), built by the thread and refuted on fix 5's rig: with the oil marginal the line asks 1.600 kg/s over a = 1.030, pinned it gives 0.2 to 0.5 under it, and the settle that passed holds. The main thread's hand check had covered the decision, not the pinned segment's own flow. Dropped from the batch; the build kept as a diff in `tools/drum-hold-replay/trace/`.

## Open items

- The final lane on the final code, then merge preparation and the merge (the owner's word).
- `BlanketDrainWorldTest`'s printed course moves by order 1 from tick 760 under a change at round-off (candidate: the blanket valve's cycling). Its assertions pass.
- The enthalpy entry of a trace column stays differenced.
- The six fixes of `HOLD_CLASSES_REVIEW.md` are built on `claude/hold-trace-c236d8`; none is verified on its seed, and the chain-100 regression, the GameTests and the campaign have not run on them (the next final lane). The full lane on `a8d8691b7` no longer stands as the batch's lane.
- Bundled 941 stays held after fix 5: a liquid's capacity at a port counts no liquid arriving within the step. Fix 5b (the threshold with arrivals, the owner: "Design 5b first") was built and refuted (`SEGMENT_ARRIVALS_PLAN.md`, "Refuted"); it left the batch. Open as its own package: a pinned liquid draws its holdup plus its arrivals, read from the pass's inflows.
- `BlanketDrainWorldTest`'s printed course moved again from tick 400 (not split by commit); fix 6 is not shown on a crystal tank; fix 1's energy booking against the reaction heat is read, not checked.
- Not built: cold 65 and 919, bundled 431 (the phase active set's rules); cold 101 and 803 (the step's own stall at 1.5e-9); coking 441; bundled 579, coking 678 and 698 (wall deadline, not traced).
- The one-valve (unpaired) exchanger bypass leaves the solver (the owner, 2026-11-24; it replaces the open item of `2026-11-23-drum-island-hold` on its per-slice target). Built as `c74064529` on `claude/hold-trace-c236d8` (`HOLD_CLASSES_REVIEW.md`, "The one-valve exchanger bypass"). Left: the client's `paired` flags and the code guide's sentence.
  - Checked first (read, 2026-11-24): no saved world registers a one-valve station. `FluidWorldAuthority.operate` is the only production caller of `ExchangerRelay.PhysicalBypass`, and takes the passage valve from `ExchangerTrim.Owned.bind`: the saved pipe at `route.exchangerValveIndex()`. `ExchangerBypassRoute.of` builds the two-valve route only, `Owned.from` needs the saved pipe count to equal the route's, and `WorldTopologyLedger.Structure` refuses ids of 0 or less and duplicates. The one-valve names `TUBE` and `SHELL` existed only in commits `84eee721d` to `2ecd25052` (2026-11-21 and 22), after the 0.35.3 release and before 0.36.0's, so no released build wrote them; a world holding them, or an exchanger with no saved layout (facts schema 34 or less), is refused whole: `FluidFacts.heatUnit` ("unknown ExchangerBypass", "exchanger without a saved bypass layout", no alias), `EquipmentShellBlockEntity.readShape` (`valueOf`). `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals` asserts both refusals.
  - Removed: `PhysicalBypass`'s two short constructors, `paired()` and a passage valve of 0 (the feed tap always given, the product tap with a controller); in `PassiveStepSolver.couple` the `paired` flag, the one-valve target `(1 - share) feed` and the taps' fallbacks, in `mixing` too; `ExchangerCoupling.streamWithFeed`'s absent feed tap; `HeatPresentation`'s `trim.exchangerValve()==0`; `ExchangerCouplingTest.physicalTrim` and its two tests (`fittedPhysicalTrimMovesTheRealValveAndKeepsTheHeatLedger`, `aReversedFittedBranchNeverPlansAForwardTrimTarget`), kept on `pairedTrim` only where no paired test asserts the same. A built station takes the same branches as before: no reference may move.
  - Not touched: the assembly's external bypass line (`Operation.bypass`, `bypassed` in `couple`; `c9d02476c` restores those), which has no `PhysicalBypass`. The code guide's "One valve takes the bypass part" (`heat-units.md`) goes at merge preparation.
- A sealed vessel has no design pressure or temperature: coking 274's tank reaches 11.6 MPa committed and nothing relieves or ruptures. The owner, 2026-11-24: "design P T will be another work package". Not part of this batch; the fixes here only keep the solver from holding on such a state.
