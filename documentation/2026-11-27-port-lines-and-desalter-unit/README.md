# Port lines and the desalter unit

Purpose: the restart of the desalter work on a new branch from `main` (owner decision O9, 2026-11-27): the defect
fixes that stand alone, the port line's start modes, the burners, then the desalter as a unit and the test world.

Lanes: fluid step, fluid laws, thermo, plant, runtime (WP1); equipment, client and flowsheet join with WP5. Class: DEFECT.

Status: In progress since 2026-11-27 (WP1). Branch `claude/port-lines-and-desalter-unit-211126`, cut from `main`
`95484a59b`; worktree `.claude/worktrees/port-lines-and-desalter-unit-211126`. WP1 approved by the owner on
2026-11-27 ("Approve WP1"); WP2 to WP6 wait for their format numbers on `main` and the owner's approval, package by
package.

## Documents

- [PORT_LINE_AND_DESALTER_PLAN.md](PORT_LINE_AND_DESALTER_PLAN.md): the plan, copied byte for byte from the review
  branch (`4338ad4fe`): what is established, the owner's decisions P1 to P6, step 0's measurements, the branch's
  lanes and numbers, the six work packages, the guard, what is ruled out.
- The review it rests on: `documentation/2026-11-27-desalter-systems-review/DESALTER_SYSTEMS_REVIEW.md` on branch
  `claude/desalter-systems-review-e0b4ff` (`4338ad4fe`), not on this branch.

## Code areas

- WP1: `IslandCertificate`, `BalanceSteps`, `BalanceStart`, `PassiveStepSolver` (the mint of undriven junction
  sets), `PhysicalFluidTopology`, `ColumnOperation`, `ColumnSolve`.

## History

- 2026-11-27: the batch opened (WP1, step 0): this README, the plan copied, the INDEX row.

## Open items

- The number reservations on `main` before WP2's first code commit (plan, section 4): two state formats (the
  placeholder mark, the unit's cycle state), one protocol number, one shape-field count. Owner step.
- The owner's O7 (the marching solve, review section 6.3): open, decided after step 1's table; the plan rules it out
  for this branch (step 1 measured that the solver does the line).
- An item of its own, not in this batch: a junction's buffer is sized once on its seed's density and velocity
  limit, so its lag at the plant's flow follows the phase its line first saw (580 kg or 4 628 kg on the test
  world's heater lines) and the excess of the bore over the flow (review section 13.1).
- WP2 to WP6: not started.
