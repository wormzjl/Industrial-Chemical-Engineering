# 2026-12-12 catalyst records: package K1

Package K1 of the catalyst and trickle-bed work ([2026-12-11-catalyst-trickle-bed](../2026-12-11-catalyst-trickle-bed/README.md), [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) sections 2.1 and 3.1): the data the catalyst laws read. A `catalytic` law and the site `catalyst_bed` on reaction records, eleven catalytic records, five tags (four of them part tags), the cuts' part shares and saturable hydrogen, the catalyst supports, phases and designs with a catalog of their own (`science/catalyst`). No existing unit reads any of it. Started on the owner's word of 2026-12-12 to build autonomously.

Status: in progress since 2026-12-12, branch `claude/catalyst-records-55c28b` from `main` at `0b53c269f` (0.43.3); not merged. No merge, push, CHANGELOG entry or version bump without the owner.

## Documents

- [CATALYST_PELLET_REVIEW.md](CATALYST_PELLET_REVIEW.md): K2, the pellet, activity and wear: what was built by step, the public API, units, what moved, the tests, the values taken, the open items.
- [CATALYST_RECORDS_REVIEW.md](CATALYST_RECORDS_REVIEW.md): what was built by step, the law's fields and units, what moved, the tests, the open items.

## Code areas

`science/reaction/Reaction`, `science/material/MaterialCatalog`, `science/solute/TagKind`, `science/solute/ContentProfile`, `runtime/fluid/Reactions` (one case), the new `science/catalyst`; data under `materials/solutes`, `materials/reactions`, `materials/catalyst_*`, the twelve cuts' `content` blocks, `materials-index.json`, `en_us.json`; `tools/crude-grades/content-profile.mjs`; `build.gradle` (the column and equipment gates' class lists).

## History

- 2026-12-12, K1 (sub-thread, Opus): K1.1 to K1.8 built, one commit per step (`63884c12f` to `f8a448f2a`), tests at `7c5f5c8a0`, fixes at `bb52b728f`. Main thread's decisions taken (`7e52f2550`, `779f16f82`); K1.9 dropped (dimethyl disulfide is its own package); nitrogen records added on the K0 addendum at `6bf1ef229`. Picked classes green in run 4 (test 780 classes, 4916 tests; the gates 15, 84, 13 classes), `verifyMaterialIndex` passes.
- 2026-12-12, K2 (sub-thread, Opus): `science/catalyst` pellet, diffusion, activity, coke, wear and burn (K2.3 to K2.8, `b083fee51`, `500f1ab9a`), the design's `texture` field with the five designs at finished (r2), `tools/catalyst-law/records.mjs` (`e98ea04c1`; `denitrogenation` r2), the fixture copy (`6c6d2605b`); K2.9 moved to K3 on the main thread's decision. Fixture test green at 1e-9 (run 7). Review: [CATALYST_PELLET_REVIEW.md](CATALYST_PELLET_REVIEW.md).
- 2026-12-12, one state per bed (sub-thread, Opus; the owner: a bed section is one bulk): the law check's fixture at `LAW_SLICES` 1; `demetallation_vanadium` and `demetallation_nickel` r2 (`be73c0edd`); the wear case reads its slices from the fixture, "bed section" for "slice" (`f0129eebf`). Section "One state per bed" in both reviews.

## Open items

See the review's Open items: dimethyl disulfide as its own package; the values taken without a source (support limits, length ratio, a design's texture basis).
