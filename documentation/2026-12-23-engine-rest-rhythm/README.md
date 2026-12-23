# 2026-12-23 engine rest rhythm

Owner, 2026-12-23: "Build both", on the two changes proposed in [the codebase optimization review](../2026-12-23-codebase-optimization/CODEBASE_OPTIMIZATION_REVIEW.md) ("Next restructuring, from a longer run"): solve light islands every 5 s instead of every 1 s, and let a running column wake only the islands it affects.

- Review: [ENGINE_REST_RHYTHM_REVIEW.md](ENGINE_REST_RHYTHM_REVIEW.md).
- Lane: the fluid runtime (`IslandClock`, `IslandCoordinator`, `ExchangerCoupling`, `ColumnOperation`, the cut units' wake comparison).
- Saved formats and protocols: no change. Tutorial: no change. Translations: none needed.
- Tools: none added; `tools/column-soak` builds the vacuum unit too and can run without the clock.

## History

- 2026-12-23: built on branch `claude/engine-rest-rhythm`, on top of `claude/funny-kapitsa-11e901`; the test world measured over 12,000 ticks with both columns, against that branch and `main` 0.44.5. Not merged; it follows that branch.
- 2026-12-23: the optimization batch at 0.44.7 (with `main` at 0.44.6) merged in, version 0.44.8 (owner: "Merge both"); the final lane passed on `cb8ba2abf`; merged into `main`.
