# 2026-09-01-v3-holland-benchmark

Purpose: Holland Example 3-2 accuracy benchmark and in-game preset

Status: Implemented 2026-09-01. Index: [../INDEX.md](../INDEX.md).

## Documents

- [V3_HOLLAND_BENCHMARK_CASE.md](V3_HOLLAND_BENCHMARK_CASE.md)
- The file of text excerpts read from the book was removed on 2026-11-17 (owner: copied text of the book is not kept in the repository).

## Code areas

`science/column/v3/V3HollandExample32`, `IndependentHollandMeshOracle`; `v3HollandBenchmark`

## History

- Implemented 2026-09-01 (via PR #1 `bdfeff1`)

## Notes

- the strict published-number gate fails on source-table errata (pinned as `strictPublishedAccuracyAccepted=false`); a cold start at reflux 1e4 still fails (open probe).
