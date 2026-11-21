# Furnace GUI review

Status — In progress since 2026-11-21. Client and runtime presentation. Defect and GUI change. Both furnace layouts use the built Overview on the batch branch. See the [furnace GUI review](FURNACE_GUI_REVIEW.md) for the approved layout and original findings.

- 2026-11-21. Traced the Overview, Control and Datasheet through their shared builders. Rendered the existing Control in both themes at standard and compact sizes. Proposed a single operator Overview with coil, combustion and equipment condition groups.
- 2026-11-21. Implemented the single Overview, queued burner stop fallback, independently sampled coil ports and fuel buffer pressure publication. Passed 146 focused checks and 141 required headless GameTests. Rendered 11 furnace previews and 12 cooling regression previews in both themes.
