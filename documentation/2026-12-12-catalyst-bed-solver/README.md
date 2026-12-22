# 2026-12-12 catalyst bed solver: package K3

Package K3 of the catalyst and trickle-bed work ([2026-12-11-catalyst-trickle-bed](../2026-12-11-catalyst-trickle-bed/README.md), [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) sections 1.3, 2.1 and 4): the trickle bed as pure code, `science/reactor`. Built in two parts: part 1 the pieces that need no `science/catalyst` class of K2; part 2, after K2 is merged into the batch branch, the kinetics, the solve, the table, the cycle, the bands and the life.

Status: part 1 built 2026-12-12 on branch `claude/catalyst-bed-solver-7bd3b1` from the batch branch at `3e8e7cc1b`; part 2 held until K2 is merged. Not merged into the batch branch. No merge to `main`, push, CHANGELOG entry or version bump.

## Documents

- [CATALYST_BED_SOLVER_REVIEW.md](CATALYST_BED_SOLVER_REVIEW.md): expected behaviour, what the code does by step with its commits, results that moved, tests, the values taken here, open items.
- [BED_SOLVER_CODE_REVIEW.md](BED_SOLVER_CODE_REVIEW.md): the K3 code review's 15 findings (K3R-01 to K3R-15) with each outcome (a commit, or why it is no defect) and the results that moved.

## Code areas

The new `science/reactor` (`ReactorDesign`, `BedThermo`, `Phases`, `EngineBedThermo`, `Solubility`, `BedHydraulics`, `StangelandKernel`, `RateTerms`, `BedKinetics`, `BedStream`, `BedTable`, `BedCycle`, `BedBands`, `BedSolve`, `BedLife`); three counters in `science/fluid/diagnostics/SolverDiagnostics`; tests under `src/test/java/.../science/reactor`; the law check's fixture copied byte for byte to `src/test/resources/com/wormzjl/icheme/science/catalyst/catalyst-law.json` (the same blob as K2's); the code guide's chapter [trickle-bed.md](../reference/code-guide/trickle-bed.md) and its row in the guide's map.

## History

- 2026-12-12, K3 part 1 (sub-thread, Opus high): K3.1 to K3.4, K3.6, K3.11 and the K2-free part of K3.5 (`4870e6097`, `d6bbd1356`, test fix `f12b8101c`); `BedFixtureTest` against the fixture at 1e-9; picked classes green at `f12b8101c` (run 1: 757 test classes and 11 hold-gate classes, the one failure of this package fixed; `LanguageFilesTest` waits for the translation commit); documents.

- 2026-12-12, K3 part 2 (sub-thread, Opus high): K3.5, K3.7 to K3.10, K3.12 (`403d4bce8` to `a8e3ca319`); the plug harness at 1e-9; `BedSolve` against the plug, the life and the engine's anchors at stated bands; picked classes green at `712db2a06`, the last test-only commit's class green; documents.
- 2026-12-12, K3, one state per zone and the reactor's memory (`47a02ca9d` to the branch head): a zone's catalyst one bulk with one state (the owner); the records branch's fixture merged; thermowells, the zone's mean temperature and the coke's hydrogen from the march, scaled to the flashes (the three-point reading missed by 11.7 K; now within 0.27 K of a flash at the well); the kept table in columns, the axis and kernel rows shared (about 2.4 kB a four-zone reactor on the plug's axis, from about 49 kB counted on the refinery package), bit-equal by the `BITS` hashes; `BedMemoryTest`; runs green at `3199a3da4` (baseline, 132 classes), `241a448df` (168 classes, one fixed by `ReactorDesign.Sets`' equality) and the rerun (40 classes).
- 2026-12-12, K3 part 2, the main thread's rulings (`7b072fff4`): reactions on the liquid share; series cracking (a defect found by Mohanty's case: products did not crack in their zone); the support's cracking activity (zeolite r2); a zone's catalyst by mass; the anchors on the extent with the factor split; Mohanty like with like.
- 2026-12-22, the K3 code review fixed on the W2 branch `claude/catalyst-reactor-engine` (W2 sub-thread, Opus high; `e0c5b5323`, `1f868be99`, `f70c8929c`, `635a79fd1`, `791e4d58d`, `d92a3f30a`, `3c215e4b0`): shared laws checked where a table is born; each zone shifts on its own inlet at one composition, bounded at 100 K for the rates; the march runs the whole zone (option A); one metal basis and no zone deposit; eager reference pellets; [BED_SOLVER_CODE_REVIEW.md](BED_SOLVER_CODE_REVIEW.md).

## Open items

See the review's Open items.
