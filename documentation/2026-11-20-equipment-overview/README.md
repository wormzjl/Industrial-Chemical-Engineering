# 2026-11-20 equipment overview

Purpose: establish the shared equipment Overview layout using the column's composition view and the drum as the pilot.

Status: In progress since 2026-11-20. The remaining operating layouts from the coverage audit are implemented on the batch branch.

Lanes: client and runtime presentation, with render tools and documentation. Class: GUI and presentation, with solver references intact.

## Documents and tools

- [Equipment Overview coverage audit](EQUIPMENT_OVERVIEW_COVERAGE_REVIEW.md) records the ported operating pages and the data available on each.

- [EQUIPMENT_OVERVIEW_REVIEW.md](EQUIPMENT_OVERVIEW_REVIEW.md) records the production scope, presentation protocol, verification, and settling-data dependency.

- [EQUIPMENT_OVERVIEW_PLAN.md](EQUIPMENT_OVERVIEW_PLAN.md) covers the three-area layout, drum data and figure, shared composition and copy, compact choices and rollout.
- [Equipment overview renders](../../tools/heat-gui-renders/README.md) describes the headless previews for both themes. Generate them from the worktree with the normal GUI prototype tool with the drum and storage filters.

## Code areas for the build

- Device overview layout and readout builders in client/gui/common, with a Minecraft-free vessel figure and the shared `CompositionCard` and `CompositionTable` for published samples.
- FluidDeviceScreen and SheetClipboard for local selection and copying, and scheduled FluidView data for connected nozzle samples.
- Existing vessel geometry, equipment nozzle placement, instruments and accessory controls for the three vessel figures, plus the accepted band state for the unsettled view.

## History

- 2026-11-22. Audited the current registered screens and device entry points. The standalone kettle, still and ejector plus the generic reservoir, pipe and fitting pages still use their older operating layouts.

- 2026-11-20. Audited the drum's published data and drew the horizontal inventory, selected feed, vertical vessel and two compact layout options. Narrowed the cutaway to give the composition table more width. Checked both themes (preview commit `6ab536f41`). Production implementation awaits layout approval.

- 2026-11-20. Added floating-roof tank and storage sphere designs, separated the shared tab rail and message display, and drew a drum with an illustrative unsettled organic and aqueous band. Checked both themes at standard and minimum sizes.

- 2026-11-20. Moved fitted accessory settings below Readings on the main-page design and rendered blanketing and safety valve settings in the standard and compact layouts.

- 2026-11-20. Built and verified the drum and both storage-vessel overviews, inline accessory controls, and shared composition card on the scheduled exact-nozzle snapshot. The wire is now `icheme-18`. The fresh fluid world passed its 137 required tests.

- 2026-11-20. Extracted the common composition card and component table used by column streams, vessel inventories and vessel nozzles (`af8450319`). Wide cards use stacked phase tabs, while narrow vessel panes keep compact controls. The affected selection passed 350 distinct tests after correcting the new comparison's percentage expectation. All 12 column sheets were byte-identical, and 11 vessel sheets rendered.

- 2026-11-20. Used the cutaway’s dense-fluid classification for composition and the vessel JSON export (`5ee268512`). Confirmed the same Dense fluid selection on either side of the storage-row boundary. The 103 focused tests passed, 23 ordinary GUI sheets matched their baselines, and the new dense-fluid sheet was checked in both themes.

- 2026-11-20. Widened the vessel Readings pane and aligned all its units beside their values. Updated the corrosion labels (`0399c090a`). The 99 focused tests passed, and 12 software sheets covered the compact, standard and wide layouts in both themes.

- 2026-11-20. Scoped device status to local releases and attached pipes (`e41730efd`). Added Gas–liquid separation warnings and a single scrollable list of vessel inventory and all inlet and outlet samples (`4ffa0eae0`). The 195 focused tests and all 141 required fluid GameTests passed. Checked 13 vessel sheets in both themes and matched all 12 column sheets to their baselines.

- 2026-11-20. Centered the shared vessel drawing in tall panes and labeled the fill height, liquid interface and datum (`57b08e79e`). Centered the summary measurements in the shared composition header (`bacdf1cf4`). The 65 focused tests passed. Rendered 14 vessel sheets and 12 column sheets in both themes.

- 2026-11-22. Ported the kettle reboiler, batch still, steam ejector, one-block reservoir, inline filter, control valve, diverter valve, instrumented pipe and pipe-mounted safety valve to the shared Overview (`db929bfeb`). Retained existing controls and diagnostics. Production compiled, 88 isolated GUI tests passed, and the software tool rendered 22 standard and compact sheets in both themes.
