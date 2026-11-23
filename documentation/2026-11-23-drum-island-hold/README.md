# Drum island hold

Purpose: an island of an air cooler, a drum, a flare and a tank on the test plant's gas outlet held on `round deadline` in the owner's world (0.37.0 with the cracking fixes). Find the causes and fix them.

Lane: solver (`science/fluid/network/PassiveNetwork`, `science/solute/CrackingPlan`, `science/fluid/network/SoluteExchange`, `runtime/fluid/Reactions`; read: `PassiveStepSolver`). Class: defect fix.

Status: In progress since 2026-11-23, on `claude/codex-merge-optimization-d7ebaf`. Four fixes built (the holds that never cleared, and the cracking that cold streams were given); A1 (a) built: an empty open vessel shows its surface pressure, and the drain line's flip is gone. The replay on it ends in another hold that never clears, diagnosed: the column port restarts after an idle period and the generator's line is closed at the start. The idle island itself is motionless but never taken as at rest (the rest gauge reads a connection's two columns as a drive), diagnosed, not built. Not merged; no final lane; not seen in a client.

## Documents

- [DRUM_HOLD_REVIEW.md](DRUM_HOLD_REVIEW.md): the expected behaviour, the counts of the replay, cracking at 325 K, the fixes built and what is left.

## Code areas

- `science/solute/CrackingPlan.java`: `apply` (the two progress tags' parts; a bound tag's remainder).
- `science/fluid/network/NetworkReduction.java` (`pathDriven`): E1. `science/fluid/solver/SparseNewton.java` (`factor`): D1.
- `science/fluid/network/PassiveNetwork.java` (`emptyVessel`, `wallAmbient`), `NetworkReduction.ambient`, `PassiveStepSolver` (the dry end state), `runtime/fluid/FluidFacts.java` (an empty row restated at load): A1 (a).
- `science/fluid/network/SoluteExchange.java`: `crackingDue` (the flag where a vessel holds no liquid), `settles` (an account below its compound's roundoff).
- `runtime/fluid/Reactions.java`: `gasPassage` (the cracking record's floor).
- Tests: `CrackingExchangeTest` (2 new), `LightCrackingEngineTest` (1 new), `AccountExchangeTest` (1 new), `ChimneyTest` (1 new), `RestResolutionTest` (3 new), `SparseNewtonTest` (1 new).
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

## Open items

- F1 (an open vessel that holds no fluid is not releasing): proposed, not built. F2 (the drum's account every slice): to diagnose. Then one replay: does the island rest, and what does the restart do from rest.
- D1 (a non-finite Jacobian as a failed iterate) and D2 (the account's crumb, form a or b): proposed, not built.
- A1 (b) and a plain sink's pressure by height: the owner's physics choices, not built.
- A2: decided after A1, on the new counts.
- The island vents 1.8 to 10.6 kg/s for about 300 ticks in the replay: the flare is the candidate; why the island then rests is not checked.
- The client's changing island ids at the first four holds.
- Whether the earlier rig's `tag amounts … -2.58e-26` hold is B.
- The final lane (599 of 651 `test` classes selected for the branch); a check in the owner's client.
