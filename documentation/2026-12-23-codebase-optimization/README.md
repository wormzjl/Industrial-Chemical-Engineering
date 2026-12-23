# 2026-12-23 codebase optimization

Owner, 2026-12-23: "Expand this code review to the whole codebase, optimize things where you see fit except other model thread's works", "do benchmark where you see fit, and use the test world as an example. (try not do too much hacks)", "both ram and cpu is important".

- Review: [CODEBASE_OPTIMIZATION_REVIEW.md](CODEBASE_OPTIMIZATION_REVIEW.md) (before and after, what changed, why the results are the same, what is left for the owner).
- Lane: block states, column solver, flow solver, thermodynamics, fluid runtime, control, client drawing. Left alone: the models thread's files (`science/equipment`, `client/model`) and the files of the two unmerged Codex branches. One exception: three lines of `client/model/FluidDeviceModel` that read the pipe's fitting from its new block state.
- Saved formats and protocols: no change. Tutorial: no change. Translations: none needed.
- Tools: `tools/column-soak` gains the profile of the running plant. Nothing retired.

## History

- 2026-12-23: profile of the column test world at 0.44.5, six reviews, seven packages built on branch `claude/funny-kapitsa-11e901` on `main` at 0.44.5 (`44f44c0d5`), the test world measured again. Not merged.
- 2026-12-23: the test world for 10 minutes at a fixed 5 s rhythm: engine CPU 53 % lower, and why islands do not rest (review, "Next restructuring"). Owner: this batch merges after `claude/youthful-wing-08fd19`.
- 2026-12-23: `main` at 0.44.6 merged in, version 0.44.7 (owner: "Merge both"). The final lane runs once, on the head of the batch `2026-12-23-engine-rest-rhythm` (0.44.8), which holds this one.
