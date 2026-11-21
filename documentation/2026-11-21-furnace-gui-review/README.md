# Furnace GUI review

Status — In progress since 2026-11-21. Client and runtime presentation. Defect and GUI change. Both furnace layouts use the built Overview on the batch branch. See the [furnace GUI review](FURNACE_GUI_REVIEW.md) for the approved layout and original findings.

- 2026-11-21. Traced the Overview, Control and Datasheet through their shared builders. Rendered the existing Control in both themes at standard and compact sizes. Proposed a single operator Overview with coil, combustion and equipment condition groups.
- 2026-11-21. Implemented the single Overview, queued burner stop fallback, independently sampled coil ports and fuel buffer pressure publication. Passed 146 focused checks and 141 required headless GameTests. Rendered 11 furnace previews and 12 cooling regression previews in both themes.
- 2026-11-21. Equipment Overview units use 80% text size. The furnace suffix reservation shrank from 36 to 29 GUI px (`7cd96a4aa`). Passed 102 focused checks. Rendered 57 dual-theme preview sheets across furnace, cooling, vessel and boundary Overviews and inspected representative standard and compact views.
- 2026-11-21. Made compact Overview units bold and reserved their full stroke width (`29a0a4b27`). The furnace uses a 30 px unit slot. Passed 102 focused checks and rendered both themes at standard and minimum sizes.
- 2026-11-21. Restored regular, full-size Overview unit text and split long ratio units at the slash in a shared 24 px suffix column (`d59595055`). Passed 102 focused checks and reviewed 57 dual-theme software previews across furnace, cooling, vessel and boundary Overviews at standard and minimum window sizes.
- 2026-11-21. Replaced requested firing with actual firing as a percentage of the built rating. Added absorbed coil duties and their split to the schematic and published temperature and pressure to nozzle hovers (`aa6075ae4`). Passed the combined 149-check GUI run and inspected 11 dual-theme furnace previews.
