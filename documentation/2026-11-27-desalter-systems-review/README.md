# Desalter systems review

Purpose: a review of the three attempts to put a desalter into the column test world's crude unit (the in-island
vessel, the island cut, the unit on a cycle), the cause of their holds by class (code, structure, flowsheet), and a
proposal for the desalter, for island segregation and for later units (reactors, membranes, absorbers).

Status: Concluded 2026-11-27 (a review; no code). Branch `claude/desalter-systems-review-e0b4ff`, cut from `main`
`95484a59b`. The owner decided options O1 to O9 on 2026-11-27 (review, section 10); O7 waits for step 1's table.
Step 1, the replay of island 1587's checkpoint, ran on 2026-11-27 (review, section 11): each of three changes alone
frees the held tick. O7 and a traced control replay (N1) wait for the owner.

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

- 2026-11-27: the owner's decisions, asked option by option: O1 the unit; O2 the four-variant replay of island
  1587's checkpoint; O3 the port-line contract after step 1; O4 keep H-102; O5 from empty; O6 fire follows the pass
  flow; O8 the kit with the first new unit; O9 a new branch from `main`. O4, O5, O8 and O9 are not the review's
  recommendations; section 10 states what they change.

- 2026-11-27: step 1 (owner: "Approve step 1"), a sub-thread on Opus high in the scratch worktree
  `claude/island-1587-replay-scratch-fe08fc` at `328a228a5`, nothing committed there. Three replays of island 1587's
  checkpoint at 6388, one each; the base from world run 2's stored result. Measured: the port temperature changes no
  input (not run); the junctions on the offered oil, H-101 unfired, and the feed valve an open line each commit the
  held tick in one attempt (20, 14 and 2 passes against the base's 202 with none accepted) and the 50 ticks after it.
  The parent checked the table against the test outputs. Its report, scratch test and outputs: that worktree's
  `tmp/island-1587-replay/`, with copies in this worktree's `tmp/island-1587-replay/`.

## Open items

- O7, the marching solve: recommended no after step 1; the owner's word is open.
- N1 (review, section 11): one traced replay of the base in the step 1 harness, the control and the pass trace at
  once; needs the owner's word.
- Not traced: how the placeholder line, the fired coils and the regulating feed valve meet in the base's passes.
- A liquid junction's mixing lag as its buffer is sized (109 s at a coil end in variant (a), computed): an item of
  its own, not traced.
- The scratch worktree `island-1587-replay-scratch-fe08fc` stays until the owner says it may go (it holds the saved
  world's copy).
- The new branch from `main` (O9): the independence of each "keep" row of section 7 is not checked.
- Not decided by any run: which of the line's seed, the oil port's stated temperature, the fired coils and the two regulators makes island 1587 fail
  (review, section 3.5); step 1 of the proposal decides it.
- The refinery and simulator practice of sections 3.2 and 5 is named from memory, not read in this session (review,
  section 9).
