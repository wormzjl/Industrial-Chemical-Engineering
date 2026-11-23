# Drum island hold

Purpose: an island of an air cooler, a drum, a flare and a tank on the test plant's gas outlet held on `round deadline` in the owner's world (0.37.0 with the cracking fixes). Find the causes and fix them.

Lane: solver (`science/solute/CrackingPlan`, `science/fluid/network/SoluteExchange`, `runtime/fluid/Reactions`; read: `PassiveStepSolver`). Class: defect fix.

Status: In progress since 2026-11-23, on `claude/codex-merge-optimization-d7ebaf`. Four fixes built (the holds that never cleared, and the cracking that cold streams were given); the island's cost (the air cooler's heat curve sampled again every substep, the Newton stalls) is diagnosed in part and not built. Not merged; no final lane; not seen in a client.

## Documents

- [DRUM_HOLD_REVIEW.md](DRUM_HOLD_REVIEW.md): the expected behaviour, the counts of the replay, cracking at 325 K, the fixes built and what is left.

## Code areas

- `science/solute/CrackingPlan.java`: `apply` (the two progress tags' parts; a bound tag's remainder).
- `science/fluid/network/SoluteExchange.java`: `crackingDue` (the flag where a vessel holds no liquid), `settles` (an account below its compound's roundoff).
- `runtime/fluid/Reactions.java`: `gasPassage` (the cracking record's floor).
- Tests: `CrackingExchangeTest` (2 new), `LightCrackingEngineTest` (1 new), `AccountExchangeTest` (1 new).
- `documentation/reference/code-guide/solutes-reactions.md`: the accounts', the cracking plan's and the light compounds' paragraphs.
- Read, not changed: `PassiveStepSolver.sideCurve`, `HeatCurve.sample`, `IslandCoordinator.hold`, `TagTransport.Pass.account`.

## History

- 2026-11-23: the owner's client held island 1496 (thread dumps: workers in `HeatCurve.sample`). The owner saved and closed the client; the main thread replayed a copy of the save on the review server five times with a scratch GameTest and scratch worker counters (`tmp/drum-hold/`: the test, the probes' diff, the logs; nothing of them in the tree). Two causes measured, no code changed.
- 2026-11-23: the owner: at this temperature cracking should not be considered. Read: the cuts' law has its 613 K floor; the vessel's exchange and the light gas steps had none. Three fixes proposed.
- 2026-11-23: built in the main thread (owner: "Build all three"): B, the exchange's flag, the gas steps' floor. The replay on them found a fourth cause at the same vessel (an account below its compound's roundoff), measured with one probe run and fixed. `testClasses` passes; 15 test classes pass (4 tests new); no printed reference of the last lane moved beyond the exact slopes'. The replay on the four fixes brings the island to rest with no hold that repeats.

## Open items

- A2: the form of the curve's keep rule (by a tolerance, or once a slice), after its effect in numbers. The owner's choice.
- A1: why the island rejects about half of its step attempts near rest. With the fixes the replay still takes 6 `round deadline` holds and 1 active-set hold before it rests.
- The island vents 1.8 to 10.6 kg/s for about 300 ticks in the replay: not explained.
- The client's changing island ids at the first four holds.
- Whether the earlier rig's `tag amounts … -2.58e-26` hold is B.
- The final lane (599 of 651 `test` classes selected for the branch); a check in the owner's client.
