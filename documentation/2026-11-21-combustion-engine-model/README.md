# Combustion engine exhaust and radiator model

Status: In progress since 2026-11-21. Lane: equipment. Class: DEFECT. Worktree branch: `claude/large-column-surface-shader-f22680`.

The owner reported a detached chimney root, coolant pipes ending in midair, flickering fan cowls, and an unreadable radiator pack. The owner confirmed that the package should have no chimney. The repair covers the engine's three high-speed and four medium-speed models. See [the model review](COMBUSTION_ENGINE_MODEL_REVIEW.md) for the source-backed design.

## History

- 2026-11-21. Reviewed the screenshots and native geometry. Rebuilt the radiator assembly and fan cowls (175746918). Following the owner's correction, removed the chimney and silencer and put the plume origin at the engine flange (0d4d5d47b). Exported and inspected normal- and low-detail drawings (63bb82dfe), and compared the footprint and connection cells for all 28 model and heading combinations. The owner runs model tests and in-game checks.
