# Hold trace on 0.38.0

Purpose: the 0.38.0 final lane (62 watch seeds) left cold 6 and cold 431 held, which did not hold in main's 0.37.3 lane; coking 431 holds one island on main. The owner (2026-11-30): "run a full lane first before tracing". First the full lane on main's tree, read against the full lane of 2026-11-24; then the trace, on a brief from the main thread.

Lane: measurement (`tools/merge-lane/`), then solver. Class: measurement, then defect fix.

Status: In progress since 2026-11-30. Branch `claude/hold-trace-0380-ed35dd`, cut from `main` at `30494c5ef` (0.38.0 plus the desalter review documents).

## Documents

- [FULL_LANE_REVIEW.md](FULL_LANE_REVIEW.md): the full lane on `30494c5ef`: expectations, command, summary, the held seeds per line against three earlier lanes, the hold classes, the failed tests.

## History

- 2026-11-30: full lane, `LANE_FULL=owner bash tools/merge-lane/lane.sh head --all`, once on `30494c5ef`. Output in the worktree's `tmp/merge-lane/head/` (not tracked). 5,404 tests, 4 failed, all on `left-out.txt`: the three equipment failures of 2026-11-24 again, and `SharedSourceDepletionQualificationTest`'s pump-request test, which is new. chain-100 exact, 141 of 141 GameTests, and the 33 junction lines identical. Campaign clean of 1000: cold 992, bundled random 997, defaults 1000, coking 990, refused 0. One replay alone (bundled 59 and 678, coking 26): only 678 held again. Watch list + cold 72 226 473 514 and coking 397 707 (`ab587ef43`, 68 seeds). Review: `FULL_LANE_REVIEW.md`.

## Open

- The trace of the holds, on the main thread's brief.
- The four failed left-out tests: under the upkeep rule they leave `left-out.txt`. Not edited here, and not fixed.
- `compare.mjs` prints no line for the coking campaign.
