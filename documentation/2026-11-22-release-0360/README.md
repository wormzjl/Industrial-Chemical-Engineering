# 0.36.0 release preparation

Prepare the equipment, operations GUI, and Field Guide batch for `main`.

- [Merge preparation review](RELEASE_0360_REVIEW.md)
- [Save compatibility audit](COMPATIBILITY_REVIEW.md)
- [Release notes](../../CHANGELOG.md)
- [Code guide](../reference/code-guide/README.md)

- 2026-11-22. Prepared version 0.36.0, included the approved cooling tower wording, repaired the equipment test compilation, and audited release documentation and tooling.
- 2026-11-22. Stopped the merge lane, removed the requested legacy save paths and reviewed other compatibility behavior against main.
- 2026-11-22. Removed the remaining air-cooler duty, independent equipment lengths and oversized elbow paths. Updated the column and heat-equipment review-world generators.
- 2026-11-22. Ran the final lane on `3381895ea` and replayed the two new budget holds once. The Java and headless GameTest failures block merge qualification.
- 2026-11-22. Repaired the failed Java checks and migrated the bypass fixtures to the paired station. All targeted checks and the paired restart review passed.
