# Desalter systems review

Purpose: a review of the three attempts to put a desalter into the column test world's crude unit (the in-island
vessel, the island cut, the unit on a cycle), the cause of their holds by class (code, structure, flowsheet), and a
proposal for the desalter, for island segregation and for later units (reactors, membranes, absorbers).

Status: Concluded 2026-11-27 (a review; no code). Branch `claude/desalter-systems-review-e0b4ff`, cut from `main`
`95484a59b`. Its options O1 to O9 wait for the owner.

## Documents

- [DESALTER_SYSTEMS_REVIEW.md](DESALTER_SYSTEMS_REVIEW.md): the verdict, the three forms side by side, the diagnosis
  (structure, flowsheet against a real crude unit, code defects, method), the desalter's form, the segregation study,
  the proposal and its steps, the salvage table of every rule the batch built, the owner options.

## Reviewed

- `claude/worldgen-desalter-systems-0181c5` (`8bfaa86a1`), batch `2026-11-24-test-world-desalter`.
- `claude/liquid-high-point-28489d` (`1def6e04b`), batch `2026-11-26-liquid-high-point`.
- `claude/desalter-island-cut-c1e978` (`fea8a7fe7`).
- `claude/desalter-unit-build-fe47a8` (`328a228a5`), batch `2026-11-26-desalter-unit`.

Their documents are on those branches, not on this one.

## Code areas (read only)

- `science/fluid/solver/PhaseLayout` (`junctionRows`), `science/fluid/network/ControlConstraints`, `PassiveNetwork`
  (`sizeJunctionHoldups`), `PassiveStepSolver` (`HOLDUP_TAU`).
- `science/assembly/ColumnBlueprint` (the `feed` link).
- On `claude/desalter-unit-build-fe47a8`: `runtime/fluid/DesalterCut` (`plan`, `give`), `IslandCoordinator.Ports`,
  `testworld/CrudeUnitPlant` (`sizing`, the rig's start), `testworld/ColumnTestWorld` (`Start.Step`).

## History

- 2026-11-27: the review written in the main thread from the four branches' records and the code reads above. No
  Gradle run, no world run, no delegation. Scratch copies of the branches' documents in `tmp/desalter-review/`.

## Open items

- Owner options O1 to O9 (review, section 8).
- Not decided by any run: which of the line's seed, the oil port's stated temperature, the fired coils and the two regulators makes island 1587 fail
  (review, section 3.5); step 1 of the proposal decides it.
- The refinery and simulator practice of sections 3.2 and 5 is named from memory, not read in this session (review,
  section 9).
