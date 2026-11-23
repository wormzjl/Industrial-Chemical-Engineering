# Drum island hold

Purpose: an island of an air cooler, a drum, a flare and a tank on the test plant's gas outlet held on `round deadline` in the owner's world (0.37.0 with the cracking fixes). Find the causes.

Lane: solver (`science/fluid/network/PassiveStepSolver`, `science/solute/CrackingPlan`). Class: defect diagnosis.

Status: Diagnosed in part on 2026-11-23, on `claude/codex-merge-optimization-d7ebaf`. No code change. Two causes measured (the air cooler's heat curve sampled again every substep; a negative `cracked_paid` of roundoff that holds the island for good); the Newton stalls of the island are not diagnosed.

## Documents

- [DRUM_HOLD_REVIEW.md](DRUM_HOLD_REVIEW.md): the expected behaviour, the counts of the replay, the proposals.

## Code areas (read, not changed)

- `science/fluid/network/PassiveStepSolver.java`: `sideCurve`, `keeps`.
- `science/fluid/network/HeatCurve.java`: `sample`.
- `science/solute/CrackingPlan.java`: `apply` (lines 216 and 222); `science/fluid/network/SoluteExchange.java`: `crack`.
- `runtime/fluid/IslandCoordinator.java`: `hold` (the retry ladder).

## History

- 2026-11-23: the owner's client held island 1496 (thread dumps: workers in `HeatCurve.sample`). The owner saved and closed the client; the main thread replayed a copy of the save on the review server five times with a scratch GameTest and scratch worker counters (`tmp/drum-hold/`: the test, the probes' diff, the logs; nothing of them in the tree). No test run: no code changed.

## Open items

- The owner's choices: fix B (`CrackingPlan.apply`); a 613 K floor for the light gas steps; the exchange's flag on the vessel's whole mass; the form of A2 (keep the curve by a tolerance, or sample once a slice), after its effect in numbers.
- A1: why the island rejects 17 of 36 step attempts near rest.
- The client's changing island ids at the first four holds.
- Whether the earlier rig's `tag amounts … -2.58e-26` hold is B.
