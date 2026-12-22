# 2026-12-22 slow tests

Owner, 2026-12-22: "try make single test run under 30s", then "merge when done". The slowest test cases were slow because the game's own code was: the time is taken out of the code they run, no check is dropped, no test is split or left out, and every result is the same to the bit.

- Review: [SLOW_TESTS_REVIEW.md](SLOW_TESTS_REVIEW.md) (what was slow, what changed, times before and after).
- Lane: fluid step, column solver, equipment geometry. Saved formats and protocols: no change. Tutorial: no change. Translations: none needed.
- Overlap: `claude/trusting-euler-189bec` (test world vacuum unit) changes `PassiveStepSolver` and `DeviceModes`, `claude/youthful-wing-08fd19` (model review) changes `EquipmentServices` and `Mesh`; whichever merges next takes this in first.

## History

- 2026-12-22: profiled the slowest cases of the 0.44.1 lane (JFR), rewrote the searches and loops they stood in, committed as `7df9f690b`.
