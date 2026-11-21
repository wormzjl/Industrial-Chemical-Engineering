# Combustion engine exhaust and radiator model

Status: In progress since 2026-11-21. Lane: equipment. Class: DEFECT. Worktree branch: `claude/large-column-surface-shader-f22680`.

The owner reported a detached chimney root, coolant pipes ending in midair, flickering fan cowls, and an unreadable radiator pack. The owner's reference photo establishes an upright cooler at the free end, exposed cylinder banks and manifolds on the skid, and a top exhaust pipe connection near the shaft end. The model covers the engine's three high-speed and four medium-speed sizes. See [the model review](COMBUSTION_ENGINE_MODEL_REVIEW.md) for the design and drawings.

## History

- 2026-11-21. Reviewed the screenshots and native geometry. Rebuilt the radiator assembly and fan cowls (175746918). Following the owner's correction, removed the chimney and silencer and put the plume origin at the engine flange (0d4d5d47b). Exported and inspected normal- and low-detail drawings (63bb82dfe), and compared the footprint and connection cells for all 28 model and heading combinations. The owner runs model tests and in-game checks.
- 2026-11-21. Rebuilt the engine package from the owner's reference photo, with a vertical end radiator at every size and a pipe-laying exhaust fitting (df0082bb6). Layout revision 3 retains the fuel and shaft locations in all 28 size and heading combinations. Compiled the source and exported drawings at both detail levels. Model tests and in-game checks are reserved for the owner.
- 2026-11-21. Corrected the 5 MW inline engine using the W9L32 outline as a reference for the block and manifold (777ce8cce). Layout revision 4 keeps the connection cells across all 28 combinations. Compiled and inspected both detail levels. Model tests and in-game checks remain with the owner.
- 2026-11-21. Inclined the 5 MW inline cylinder bank, its head covers and exhaust runners at the owner's direction (7895962d9). Used the existing 25° bank angle. The final compile and both offline detail views passed inspection. All 28 layout rows match revision 4.
- 2026-11-21. Applied the owner's new top reference to the 5 MW set (37501eadf). Added a raised exhaust jacket, separate beveled head covers, and a swept charge-air return at the shaft end. Compiled and inspected both offline detail levels. All 28 occupied-cell and connection layouts match revision 4.
- 2026-11-21. Extended the photo-based top assembly to all seven sizes (b23258c56). Inspected all fourteen Normal and Low scenes (09f060be2). Layout revision 5 updates the V-bank shell cells and retains the bounding boxes and pipe and shaft connections across all 28 placements. Model tests and the in-game check remain with the owner.
