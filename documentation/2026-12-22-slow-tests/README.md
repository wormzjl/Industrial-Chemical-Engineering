# 2026-12-22 slow tests

Owner, 2026-12-22: "try make single test run under 30s", then "merge when done". The slowest test cases were slow because the game's own code was: the time is taken out of the code they run, no check is dropped, no test is split or left out, and every result is the same to the bit.

- Review: [SLOW_TESTS_REVIEW.md](SLOW_TESTS_REVIEW.md) (what was slow, what changed, times before and after).
- Lane: fluid step, column solver, equipment geometry. Saved formats and protocols: no change. Tutorial: no change. Translations: none needed.
- Overlap: `claude/trusting-euler-189bec` (test world vacuum unit) changes `PassiveStepSolver` and `DeviceModes`, `claude/youthful-wing-08fd19` (model review) changes `EquipmentServices` and `Mesh`; whichever merges next takes this in first.

## History

- 2026-12-22: profiled the slowest cases of the 0.44.1 lane (JFR), rewrote the searches and loops they stood in, committed as `7df9f690b`.
- 2026-12-23: the final lane (`lane.sh head` at `c90c28db4`): 493 test classes, 3,638 tests, none failed; chain-100 exact; 199 GameTests passed; the campaign's 68 watch seeds end as in 0.44.1's lane, every counter equal (cold 226 and 514, coking 6, 246, 279, 431, 621 and 908 held in both). The code did not change after it.
- 2026-12-23: the cases over 30 s in the lane timed again by name, and the 23 longest tests the lane leaves out run once: ten of those still take more than 30 s (open, for the owner).
