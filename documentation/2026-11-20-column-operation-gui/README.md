# Column Operation display

Status — Planned, 2026-11-20. The owner asked for diagnosis and design before implementation.

- 2026-11-20 — Traced live port, hydraulics, integrity and solver data. The owner kept the original single Setpoints panel, with units after the numbers. Rendered that layout and two physical switch options through the GUI kit.
- 2026-11-20 — The owner requested an industrial-realism switch. Replaced the first switch options with two mounts for a maintained rotary selector and rendered them in both themes.
- 2026-11-20 — Refined option A and restored it to the original right-hand Control position above Setpoints. Reviewed the light and dark renders at standard and minimum widths and both queued states.
- 2026-11-20 — Added a shallow metal case and widened the space around the selector legends. The standard panel fits all ten sample setpoints.
- 2026-11-20 — The owner selected the metal-cased rotary selector shown in the four-state preview. It remains in the original Control position above Setpoints.
- 2026-11-20 — The owner kept the enclosure and removed the metallic faceplate from the design. The legends now sit directly on the graphite case.
- [COLUMN_OPERATION_GUI_PLAN.md](COLUMN_OPERATION_GUI_PLAN.md) records the evidence, proposed layout and implementation checks.

Code areas — `AssemblyScreen`, `OperationColumn`, `ColumnOperation`, `AssemblyNetwork`, the shared DCS settings and the panel kit. The design renderer is under `tools/heat-gui-renders/`.
