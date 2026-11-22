# Column designer readouts

In progress since 2026-11-20.

- 2026-11-20. Added Basic info and Compositions, placed equipment design specifications, and a Process Simulator loaded with the test world's sizing case. Verified with focused tests, software renders and the headless world preset. Commits: `5c0035e38`, `9192888d2`, `e24ccf8b3`, `c2cc1db25`. [Review](COLUMN_DESIGNER_READOUTS_REVIEW.md)

- 2026-11-20. Restored full petroleum-cut names in Compositions by reusing the shared material formatter. The focused tests and both panel sizes passed (`f712764e4`).

- 2026-11-20. Removed the estimated suffix from composition names in both detail modes. The 24 focused tests and both panel sizes passed (`32c6d5a5a`).

- 2026-11-20. Proposed inline and selected-stream P/T and phase-share summaries. Reviewed accepted stream data and rendered both layouts at standard and minimum sizes. [Stream summary proposal](COLUMN_STREAM_SUMMARY_PLAN.md)

- 2026-11-20. Adopted Organic phase as the player-facing label in both composition-summary layouts and refreshed the previews.

- 2026-11-20. Reworked the phase summary as aligned phase columns and a conditions-and-phase table. Checked both themes and sizes.

- 2026-11-20. Added multi-stream previews with individually framed sections and an open-sided header variant. Reused the schematic port colors for the stream markers.

- 2026-11-20. Implemented the approved framed stream sections with P/T, phase shares, and reading provenance. The affected tests and both render themes passed. The focused headless preset verified accepted feed, solved PA, and distinct cooling-water conditions (`4326bdd2d`, `e7bad581e`).

- 2026-11-20. Proposed inline and dedicated phase inspection plus a full-stream Copy action using the process clipboard. Checked both themes and the compact phase selectors. [Phase inspection and Copy proposal](COLUMN_PHASE_INSPECTION_PLAN.md)

- 2026-11-20. Refined the inline design with a permanent Whole stream tab, a full-width overall table, and an inset phase table. Checked both themes at standard and minimum window sizes.

- 2026-11-20. Designed paired process-side PA draw and return cards, with a separate unavailable-return state for the duty model. Rendered the pair in both themes and checked the standard and minimum window layouts.

- 2026-11-20. Implemented phase inspection, whole-stream process clipboard Copy, and paired PA cards. A matching single cooler publishes its modeled process outlet temperature and bulk composition. Verified the layouts in both themes and the stream sources on a fresh headless column preset. The shared snapshot is now `icheme-16`. [Review](COLUMN_DESIGNER_READOUTS_REVIEW.md)

- 2026-11-20. Sorted compositions by normal boiling point, added stream and component rates, and exported full-stream JSON to the system clipboard with molar and mass rates. Verified with focused tests, standard and minimum software renders, and a fresh headless column preset. The shared snapshot is now `icheme-17`. [Review](COLUMN_DESIGNER_READOUTS_REVIEW.md)

The changes span the assembly GUI, scheduled Operation publication, Process Designer's column export, placed-shape NBT, and the standard column test world.
