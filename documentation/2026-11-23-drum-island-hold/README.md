# Drum island hold

Purpose: an island of an air cooler, a drum, a flare and a tank on the test plant's gas outlet held on `round deadline` in the owner's world (0.37.0 with the cracking fixes). Find the causes and fix them.

Lane: solver (`science/fluid/network/PassiveNetwork`, `science/solute/CrackingPlan`, `science/fluid/network/SoluteExchange`, `runtime/fluid/Reactions`; read: `PassiveStepSolver`). Class: defect fix.

Status: In progress since 2026-11-23, on `claude/codex-merge-optimization-d7ebaf`. Twelve fixes built: the four of the trace holds, A1 (a) (an empty open vessel shows its surface pressure), E1 (the rest gauge reads a path), D1 (a non-finite Jacobian fails the iterate), F1 (a residue no step vents is not released), G1 (a failed regulated pass is not a repeat), H1 (the step controller holds growth below a size refused twice), H2 (an open bare valve is a plain line for the start closure), D2 (b) (an outlet's account under a thousandth of a cycle's design production is idle). On them the replay of the owner's save fills, rests, and solves the column port's restart; no hold stays. A flowing 20 s slice now takes 3 % of the 2 s budget (76 to 98 % before) and the restart slice passes whole (one run). The crumb slice is gone and the fill has no hold in run 38. Open: a port that starts or drops sharply can still miss the budget once or twice (not diagnosed). Not merged; no final lane; not seen in a client.

## Documents

- [DRUM_HOLD_REVIEW.md](DRUM_HOLD_REVIEW.md): the expected behaviour, the counts of the replay, cracking at 325 K, the fixes built and what is left.

## Code areas

- `science/solute/CrackingPlan.java`: `apply` (the two progress tags' parts; a bound tag's remainder).
- `runtime/fluid/ColumnOperation.java` (`outletPlan`, `LEAST_CYCLES`): D2 (b).
- `science/fluid/network/OneWayClosures.java` (`closeIllegalStarts`, `reopenable`, `plain`, `bareValve`): H2.
- `science/fluid/network/PassiveIntervalSolver.java` (`GrowthHold`, read in `run`): H1.
- `science/fluid/network/PassiveStepSolver.java` (the pass loop's failed-regulator recovery): G1.
- `science/fluid/network/OpenVessel.java` (`releasing`): F1.
- `science/fluid/network/NetworkReduction.java` (`pathDriven`): E1. `science/fluid/solver/SparseNewton.java` (`factor`): D1.
- `science/fluid/network/PassiveNetwork.java` (`emptyVessel`, `wallAmbient`), `NetworkReduction.ambient`, `PassiveStepSolver` (the dry end state), `runtime/fluid/FluidFacts.java` (an empty row restated at load): A1 (a).
- `science/fluid/network/SoluteExchange.java`: `crackingDue` (the flag where a vessel holds no liquid), `settles` (an account below its compound's roundoff).
- `runtime/fluid/Reactions.java`: `gasPassage` (the cracking record's floor).
- Tests: `CrackingExchangeTest` (2 new), `LightCrackingEngineTest` (1 new), `AccountExchangeTest` (1 new), `ChimneyTest` (1 new), `RestResolutionTest` (3 new), `SparseNewtonTest` (1 new), `OpenTankTest` (1 new), `PortRestartTest` (new class, 1), `StepGrowthHoldTest` (new class, 5), `BareValveStartClosureTest` (new class, 2), `ColumnRunTest` (1 new).
- `documentation/reference/code-guide/solutes-reactions.md`: the accounts', the cracking plan's and the light compounds' paragraphs.
- Read, not changed: `NetworkReduction.atRest`, `pathDriven` and `drives`, `OneWayClosures.closeIllegalStarts`, `SparseNewton.solve`, `ColumnOperation.outletPlan`, `PortStreams.columnDensity`, `PassiveNetwork.Reservoir` and `emptyVessel`, `PhaseLayout.atmosphere` and `wallRow`, `PassiveStepSolver.sideCurve`, `HeatCurve.sample`, `IslandCoordinator.hold`, `TagTransport.Pass.account`.

## History

- 2026-11-23: the owner's client held island 1496 (thread dumps: workers in `HeatCurve.sample`). The owner saved and closed the client; the main thread replayed a copy of the save on the review server five times with a scratch GameTest and scratch worker counters (`tmp/drum-hold/`: the test, the probes' diff, the logs; nothing of them in the tree). Two causes measured, no code changed.
- 2026-11-23: the owner: at this temperature cracking should not be considered. Read: the cuts' law has its 613 K floor; the vessel's exchange and the light gas steps had none. Three fixes proposed.
- 2026-11-23: built in the main thread (owner: "Build all three"): B, the exchange's flag, the gas steps' floor. The replay on them found a fourth cause at the same vessel (an account below its compound's roundoff), measured with one probe run and fixed. `testClasses` passes; 15 test classes pass (4 tests new); no printed reference of the last lane moved beyond the exact slopes'. The replay on the four fixes brings the island to rest with no hold that repeats.
- 2026-11-23: A1 and A2 diagnosed (owner: "Diagnose them") with three probed replays (runs 9 to 11; probes out of the tree, `tmp/drum-hold/probes-a1.diff`). The island is a first fill, not a line near rest. The stalls are a 1290 Pa jump at the tank's first gram. Two forms proposed for A1; A2 waits for A1. No code changed.
- 2026-11-23: A1 (a) built in the main thread (owner: "Build A1 (a)"): three places, about ten lines. 10 test classes pass (1 test new). Replayed three times (runs 12 to 14): the flip is gone, 4 deadline holds are left in the fill, slices after the fill cost 1 s, and the island holds for good at tick 14 386 on `Matrix values must be finite`. One probe run located it in the column port's junction.
- 2026-11-23: the hold at tick 14 386 diagnosed (owner: "Diagnose it") with two probed replays (runs 15 and 16; `tmp/drum-hold/probes-restart.diff`). The chain: the account's last crumb at 39 991 J/mol, a generator left at 624 K, a start closure of 25 Pa at the restart, a blow-down, a refused matrix. A scratch experiment (the refused matrix as a failed iterate) reopened the line and then missed the deadline in the dead leg. No code changed.
- 2026-11-23: D3 diagnosed (owner: "Diagnose D3") with two probed replays (runs 17 and 18; `tmp/drum-hold/probes-rest.diff`). The idle island does not move, and `NetworkReduction.pathDriven` keeps it awake: three connections read 3.4 to 99.7 Pa in their upper end's column and 0 in the lower's. 33 passes and 1 s a slice. E1 proposed. No code changed.
- 2026-11-23: E1 and D1 built by an Opus high sub-thread on the main thread's brief (owner: "Start it"; the first start failed on a stale sign-in, the retry ran). 15 test classes pass, 4 tests new; the main thread reviewed the diff. Replayed three times (runs 19 to 21): the outcome did not change. Two more conditions keep the idle island awake: the tank's 8.34 g gas residue (F1) and an account that settles in the drum every slice (F2).
- 2026-11-23: F1 built in the main thread (owner: "Yes, both"), one line with its test; 10 test classes pass. F2 diagnosed with one probe run: ten trace accounts settle once, nothing to build. Replay (run 22): 3 deadline holds in the fill, then the island rests in under 1 ms a slice and is `STEADY` from tick 13 881, no hold after.
- 2026-11-23: the restart case (owner: "Restart case first"): a four-node solver case, 4 s, kept in `tmp/drum-hold/PortRestartTest.java.txt`. On one solver the crumb slice and the restart slice fail (the old plan's carried point, an active-set cycle); with a new solver at the two jumps both solve. G1 proposed. No code changed.
- 2026-11-23: G1 built in the main thread (owner: "Build G1"), smaller than proposed: the regulated pass that failed and whose valve was opened is not counted as seen by the cycle key. `PortRestartTest` is its test; 21 test classes pass. Replay (run 23): the island rests, wakes at tick 18 689 when the column gives again, and solves the restart; 8 of 9 slices of 100 ticks miss the budget and pass shorter.
- 2026-11-23: the cost while the port flows diagnosed (owner: "Diagnose the cost") with three probed replays (runs 24 to 26; `tmp/drum-hold/probes-cost.diff`). Newton solves are about 80 % of a slice and the cooler curves about 10 %. Rejected step doublings hold 66 % of the iterations; an accepted step solves five times, closing the flare tip's and the tank's lines again in every step. H1 and H2 proposed. No code changed.
- 2026-11-23: H1 built in the main thread (owner: "Build H1") as a hold that always tries again: `PassiveIntervalSolver.GrowthHold`. 43 test classes and one hold gate class pass, 5 tests new. Replayed five times (runs 27 to 31): the first form cut a flowing 20 s slice's rejections from 9 to 10 down to 3 to 6 and its iterations by 25 %, less than computed; the form in the tree is not measured on those slices, because three of its replays did not reach them. The fill has 2 deadline holds (4 before). Seen: an idle outlet island replayed ahead of its column.
- 2026-11-23: H2 built in the main thread (owner: "Build H2"): the start closure and the reopening read an open bare valve as a passive connection. 61 test classes and two hold gate classes pass, 2 tests new. Replay (run 32, idle solves delayed in the probe to reach the restart): a flowing 20 s slice is 3 steps of one pass, 8 to 18 Newton iterations (21 attempts, 115 passes, 1 659 before); all 239 flowing slices solved whole; the restart slice passed whole. One new hold in the fill at tick 13 556, not diagnosed.
- 2026-11-23: the hold in the fill diagnosed (owner: "Diagnose it") with one traced replay (run 33), a four-node copy of the case and two scratch experiments (runs 34 and 35; `tmp/drum-hold/probes-crumb-experiments.diff`). It is the crumb slice of D2, not a new hold: 0.0046 mol planned at 56 983 J/mol, no step accepted at any size. With the crumb at the stream's enthalpy the slice still misses the budget; with the idle plan in its place it is solved whole and the island has no hold in the run. D2 (b) proposed. No code changed.
- 2026-11-23: D2 (b) built in the main thread (owner: "Build D2 (b)"): an outlet's account under a thousandth of one cycle's design production is idle. A first form on the last credit did nothing on the owner's save (run 36: an island behind its column has no credit at its fence) and was replaced before any commit. 17 test classes pass, 1 test new. Replays (runs 37 and 38): no crumb is planned, the generator stays at the stream's enthalpy, the fill has no hold up to the probe's delay. A restart on a new solver and a drop from 16 to 3.16 kg/s each missed the budget and passed at 5 s.

## Open items

- The cost of a slice while the port flows: H1 and H2 built; 3 % of the budget in run 32. H1's own share is not measured apart (with H2 the failed doublings do not occur).
- A port that starts or drops sharply: the restart from idle and a drop from 16 to 3.16 kg/s missed the budget once or twice in runs 37 and 38 and passed at 5 s. Not diagnosed.
- The restart slice from rest took 99.9 % of the budget in run 35 (44 % in run 32): 9 rejected attempts down to 15.6 ms. The same item.
- An idle outlet island replayed ahead of its column (runs 22, 27, 29, 30): the port never restarts in the run. Not diagnosed; may be the review server's tick rate. Not diagnosed: why 4 s fails where 2 s converges; the first Newton step from a near start; the header junction's liquid proposed and dropped each step.
- D2: form (b) built. Form (a) was tried on the island and left the hold; not needed.
- The fill's 3 deadline holds (the first slice from the load, the slice where the port's supply ends); A2 belongs here.
- A1 (b) and a plain sink's pressure by height: the owner's physics choices, not built.
- A2: half of a flowing slice's cost, which is now 3 % of the budget.
- The island vents 1.8 to 10.6 kg/s for about 300 ticks in the replay: the flare is the candidate; why the island then rests is not checked.
- The client's changing island ids at the first four holds.
- Whether the earlier rig's `tag amounts … -2.58e-26` hold is B.
- The final lane (599 of 651 `test` classes selected for the branch); a check in the owner's client.
