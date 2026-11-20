# 2026-11-20 equipment overview

Purpose: establish the shared equipment Overview layout using the column's composition view and the drum as the pilot.

Status: Planned. The proposed drum layout and the narrow-window options are ready for owner review.

## Documents and tools

- [EQUIPMENT_OVERVIEW_PLAN.md](EQUIPMENT_OVERVIEW_PLAN.md) covers the three-area layout, drum data and figure, shared composition and copy, compact choices and rollout.
- [Equipment overview renders](../../tools/heat-gui-renders/README.md) describes the headless previews for both themes. Generate them from the worktree with the normal GUI prototype tool and the drum filter.

## Code areas for the build

- Device overview layout and readout builders in client/gui/common, with a Minecraft-free vessel figure and column-derived shared composition panel.
- FluidDeviceScreen and SheetClipboard for local selection and copying, and scheduled FluidView data for connected nozzle samples.
- Existing vessel geometry, equipment nozzle placement, instruments and accessory controls for the drum's figure.

## History

- 2026-11-20. Audited the drum's published data and drew the horizontal inventory, selected feed, vertical vessel and two compact layout options. Narrowed the cutaway to give the composition table more width. Checked both themes (preview commit `6ab536f41`). Production implementation awaits layout approval.
