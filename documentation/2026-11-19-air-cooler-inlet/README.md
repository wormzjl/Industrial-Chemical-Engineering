# Air cooler inlet and pipe finish

Equipment model batch, in progress since 2026-11-19. The change is verified on the task branch and awaits integration.

## History

- 2026-11-19 — Corrected the air cooler inlet and outlet seats in `AirCoolerDesign`, excluded the fixed process piping from reflections, and added connected-pipe regressions and drawing scenes. [Model review](AIR_COOLER_INLET_REVIEW.md)
- 2026-11-19 — Mounted FE and data on opposite sides of the front legs at 0.50 m above grade. Both approaches were checked across 48 size, bank and heading combinations. Reviewed the reflection mesh for every constructor kind and recorded the remaining pipe findings. [Pipe reflection review](PIPE_REFLECTION_REVIEW.md)
- 2026-11-19 — Corrected piping and fittings on all 20 identified kinds. Compared 139 reference shapes at both detail levels against the previous meshes and passed 158 selected tests. [Results](PIPE_REFLECTION_REVIEW.md#fix-and-verification)
