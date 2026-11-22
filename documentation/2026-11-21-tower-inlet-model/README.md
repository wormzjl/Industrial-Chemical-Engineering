# Cooling tower instrument models

Status — In progress since 2026-11-21. The model changes are on the batch branch.

Both cooling tower models omit factory instrument hardware and wiring. The induced-draft and natural-draft towers continue to publish accepted stream and basin readings. Their service connectors and player-installed connections follow the existing control and power paths.

## History

- 2026-11-21. Removed the inlet hardware from both tower styles. Added Normal and Low native drawing cases and a regression that checks the inlet and retained basin hardware in both profiles. The standard induced-draft drawing dropped from 1,864 to 1,767 polygons and the natural-draft drawing from 2,679 to 2,565. The removed polygons were instrument steel and conduit. Restricted the earlier wiring lift to pipe and fitting surfaces, keeping curved equipment panels free of gaps while the wiring stays above flow badges. All 77 targeted tests passed.
- 2026-11-21. Removed the remaining basin temperature and level models and their wiring from both tower styles. Empty instrument plans bypass wiring mesh generation. The production sources compiled. The owner handles model tests and visual checks.
