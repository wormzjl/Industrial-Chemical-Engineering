# Single-use tools review

Task (owner, 2026-12-03): review the codebase for single-use tools and scripts and remove them.

## Result

75 of the 200 folders in `tools/` removed (1,193 tracked files). 125 folders stay. Nothing outside `tools/` changed except the indexes. No script outside `tools/` was single-use: the root holds only the Gradle wrapper, and `examples/` is cited by path from `MATERIALS.md`, `MaterialPresetsTest` and the fluid reference documents.

Restore a removed folder from the last commit that held it:

```
git checkout 515da2df1 -- tools/<folder>
```

## Rule used

A folder is single-use, and was removed, when all of these hold:

1. Its job is done: the index status is concluded, archived, done, detached, superseded, retired, a planning probe, "kept for reference", or "implemented" for a one-time probe or patch.
2. Nothing live names it: no path to it in `src/`, `build.gradle`, `tools/development.gradle`, the project skills, `AGENTS.md`, `documentation/reference/` (the code guide and the rules; `HISTORY.md` excepted, it is history) or `.github/`.
3. No kept folder uses it. Kept folders are those of rule 2 and every folder whose status is in use, in progress, retained or recently updated. A kept folder that reads, runs, compiles or copies files of another folder keeps that folder too, transitively (30 folders stay only for this reason, listed below). The frozen index archive in `index-consolidation/` names every old folder and is not counted as a use.

Five folders were kept by rule 3 only through a history line or a comment, not a use, and were removed: `ph-false-root/` (a history line in `merge-lane/README.md`), `package-rework/` (a comment in `open-thermo-data/sidecar-schema4.mjs`), `dry-ice-cost/` (`rotating-machinery/README.md` names its log archive, which is git-ignored and stays in the main checkout), `test-archive-2026-11-08/` (a history line in `simulator-sizing/README.md`), `unified-thermo-port-extrapolation/` (a comment in `unified-thermo-port-ice/edit/legacy-pin.js`).

Historical references to removed folders stay as written: `CHANGELOG.md`, `code-guide/HISTORY.md`, the batch folders' documents and the history lines of kept tool READMEs record what was true then.

## Not changed

- `.gitignore` lines for removed folders (`accessory-refinements/mcp-fixture/`, `gauge-accessories/mcp-fixture/`, `session-transcripts/**/*.jsonl.gz`, `wti-pumping-rate-hold/...`) stay: the ignored files may still be in the main checkout, and dropping the lines would show them as untracked.
- Git-ignored contents of removed folders in the main checkout (`tools/<folder>/logs/*.tar.gz`) and their large-file copies in `research/tools/<folder>/` are not touched by the merge. Deleting them is the owner's call.
- Kept only because a kept folder uses them (one-time work in their own right, removable together with their user): `benchmark-population`, `column-sump`, `decoder-floor-followup`, `fluid-in-game-rig`, `fluid-probes`, `fluid-tank-column-gui-fixes`, `hybrid-diagnosis`, `hybrid-learning`, `liquid-supply-screen`, `methane-ideal-gas`, `mover-equipment-arrows`, `mover-port-markings`, `multi-machine-framework`, `neural-budget`, `p6-pilot-acceptance`, `path-dependent-infeasible`, `pipe-junction-probe`, `pipe-laying-ingame`, `plunger-forms`, `process-control`, `storage-vessel-renders`, `trace-followup`, `training-curation`, `transformer-promotion`, `unified-thermo-consolidation`, `unified-thermo-port-m1`, `unified-thermo-port-m2`, `unified-thermo-port-m3`, `unified-thermo-port-quick-fixes`, `unified-thermo-port-test-world`.

## Verification

Documents and `tools/` only: no test run (`AGENTS.md`, "Gradle, measurement and verification"). Checked after the removal: no path to a removed folder in `src/`, the build files, the skills, `AGENTS.md` or `documentation/reference/` outside `HISTORY.md`; every row of `tools/INDEX.md` has its folder and every folder has its row.

## Removed folders

| Folder | Files | Status in the index before removal |
|---|---|---|
| `accessory-refinements/` | 5 | Concluded 2026-10-26 (batch in 0.12.0) |
| `backward-compat/` | 1 | Concluded 2026-10-26 (batch in 0.13.0) |
| `batch-still-column/` | 3 | Kept for reference since 2026-11-10 |
| `capacity-followup/` | 29 | Concluded 2026-09-13 |
| `chunk-loading-review/` | 1 | Concluded 2026-10-26 (batch in 0.13.2) |
| `column-cold-feed/` | 2 | Planning probe 2026-11-17 |
| `column-gui-mcp/` | 7 | Detached 2026-09-24 (`43bf7c5`) |
| `crystal-junction-holds/` | 7 | Implemented 2026-10-20 |
| `cutoff-handle-flicker/` | 7 | Archived 2026-10-24 |
| `drum-hold-replay/` | 38 | Archived 2026-11-30 |
| `drum-outlet-sweep/` | 2 | Implemented 2026-10-28 |
| `dry-ice-cost/` | 60 | Implemented 2026-11-03 |
| `dwsim/` | 30 | Concluded 2026-09-10 |
| `equipment-geometry-estimate/` | 2 | Concluded 2026-10-15 |
| `equipment-service-probes/` | 11 | Implemented 2026-11-09 |
| `fluid-device-controls-display/` | 1 | Archived 2026-10-23 |
| `fluid-display-followups/` | 4 | Archived 2026-10-23 |
| `fluid-format-reset/` | 1 | Archived 2026-10-23 |
| `fluid-gui-consistency/` | 10 | Archived 2026-10-24 |
| `fluid-step-cost/` | 19 | Kept for reference since 2026-11-15 |
| `fluid-world-inspector/` | 21 | Archived 2026-10-23; world dump to research/ 2026-11-05 (O5) |
| `functional-pumps-compressors/` | 1 | Archived 2026-10-23 |
| `g3-qualification/` | 4 | Concluded 2026-09-25 (P3 WP9b) |
| `gas-solid-equilibrium-scans/` | 5 | Concluded 2026-09-25 (P4 stage 2a) |
| `gauge-accessories/` | 15 | Concluded 2026-10-26 (batch in 0.12.0) |
| `glfw-focus-probe/` | 5 | Concluded 2026-10-16 |
| `inline-mover-accessories/` | 12 | Concluded 2026-10-26 (batch in 0.12.0) |
| `integration/` | 4 | Implemented 2026-09-14 |
| `junction-cost/` | 6 | Archived 2026-11-19 |
| `lnn-gap/` | 44 | Implemented 2026-09-14 |
| `old-mover-removal/` | 2 | Implemented 2026-10-28 |
| `p6b-runtime-failures/` | 11 | Concluded 2026-09-26 (P6b) |
| `package-rework/` | 9 | Kept for reference since 2026-11-04 |
| `ph-false-root/` | 13 | Implemented 2026-11-02 |
| `phase-cost-probe/` | 3 | Detached 2026-09-25 by `8a10bfd` (P3 WP11) |
| `phase-equilibrium-scans/` | 27 | Concluded 2026-09-24 (P2 phase side) |
| `pipe-thermal-loss/` | 6 | Concluded 2026-09-24 |
| `pipeline-check-valve/` | 8 | Archived 2026-10-24 |
| `pipeline-shutoff-valve/` | 2 | Archived 2026-10-23 |
| `pipeline-sight-glass/` | 2 | Archived 2026-10-23 |
| `pipeline-tool/` | 1 | Archived 2026-10-23 |
| `post-release-followups/` | 15 | Implemented 2026-10-19 |
| `pressure-valve-accessory/` | 22 | Archived 2026-10-24 |
| `rack-frame-probe/` | 2 | Implemented 2026-11-09 |
| `rack-slot-clearance/` | 3 | Superseded 2026-10-26 (layered rack) |
| `retired/` | 5 | Retired 2026-09-14 |
| `session-transcripts/` | 2 | Concluded 2026-09-27 (reference material) |
| `sight-glass-flow-direction/` | 6 | Concluded 2026-10-26 (batch in 0.12.0) |
| `sight-glass-ratio-seams-sound/` | 13 | Concluded 2026-10-26 (batch in 0.12.0) |
| `skirt-shadow/` | 5 | Implemented 2026-10-27 |
| `solid-co2-qualification/` | 4 | Concluded 2026-09-25 (P4 stage 1) |
| `stability-cost-probe/` | 3 | Detached 2026-09-25 by `8a10bfd` (P3 WP11) |
| `stale-worktrees-archive/` | 2 | Archived 2026-10-21 |
| `tangent-plane-stability-scans/` | 7 | Concluded 2026-09-24 (P1 item 3) |
| `tank-gauge-enclosure/` | 12 | Concluded 2026-10-26 (batch in 0.12.0) |
| `tank-indicator-ports/` | 195 | Archived 2026-10-24 |
| `test-archive-2026-11-02/` | 12 | Archived 2026-11-02 (`c1b35ce2d`) |
| `test-archive-2026-11-08/` | 9 | Archived 2026-11-08 (`da982f268`) |
| `unified-thermo-holds-review/` | 15 | Concluded 2026-10-18 (analysis only) |
| `unified-thermo-port-extrapolation/` | 8 | Done 2026-10-16 |
| `unified-thermo-port-extrapolation-plan/` | 2 | Done 2026-10-16 |
| `unified-thermo-port-m3-arrival/` | 6 | Done 2026-10-16 |
| `unified-thermo-port-m3a/` | 7 | Done 2026-10-16 |
| `unified-thermo-port-m4/` | 13 | Done 2026-10-16 |
| `unified-thermo-port-review/` | 7 | Done 2026-10-16 |
| `v3-cold-core-benchmark/` | 11 | Implemented 2026-09-05 |
| `wp11-closeout/` | 8 | Concluded 2026-09-25 (P3 WP11) |
| `wp4-chain-deviation-probe/` | 3 | Detached 2026-09-25 by `8a10bfd` (P3 WP11) |
| `wp4-runtime-diagnosis/` | 11 | Concluded 2026-09-25 |
| `wp5-legacy-digest/` | 3 | Concluded 2026-09-25 (P3 WP5); data copy removed 2026-11-05 (O5) |
| `wp7-network-integration/` | 14 | Concluded 2026-09-25 (P3 WP7) |
| `wp7b-engine-fixed-point/` | 6 | Concluded 2026-09-25 (P3 WP7b) |
| `wp7c-hot-gas-label/` | 6 | Concluded 2026-09-25 (P3 WP7c) |
| `wp7d-engine-defects/` | 19 | Concluded 2026-09-25 (P3 WP7d) |
| `wti-pumping-rate-hold/` | 296 | Concluded 2026-10-26 (batch in 0.12.0); world dump to research/ 2026-11-05 (O5) |
