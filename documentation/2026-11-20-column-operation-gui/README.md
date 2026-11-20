# Column Operation display

Status — Planned, 2026-11-20. The owner asked for diagnosis and design before implementation.

- 2026-11-20 — Traced live port, hydraulics, integrity and solver data. The owner kept the original single Setpoints panel, with units after the numbers. Rendered that layout and two physical switch options through the GUI kit.
- [COLUMN_OPERATION_GUI_PLAN.md](COLUMN_OPERATION_GUI_PLAN.md) records the evidence, proposed layout and implementation checks.

Code areas — `AssemblyScreen`, `OperationColumn`, `ColumnOperation`, `AssemblyNetwork`, the shared DCS settings and the panel kit. The design renderer is under `tools/heat-gui-renders/`.
