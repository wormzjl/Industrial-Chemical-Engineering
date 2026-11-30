# Flow difference side

**Status:** Built 2026-11-30 on branch `claude/trace-floor-0382` (version stays 0.38.2); not merged into `main` and not pushed. Not run in a lane.

A connection's flow column of the step Jacobian is differenced on the flow's own side, never across zero flow. This batch addresses two problems:
- the holds of cold seeds 101 and 803 (the pipe law near zero flow, `../2026-11-30-hold-trace-0380/REMAINING_HOLDS_REVIEW.md`);
- bundled 241's slow interval (`../2026-11-30-trace-floor/BUNDLED_241_CRAWL_REVIEW.md`, section "Cold 101 and 803").

Both came from a forward difference that crossed zero flow.

## Documents

- [FLOW_DIFFERENCE_SIDE_REVIEW.md](FLOW_DIFFERENCE_SIDE_REVIEW.md): the expected behaviour, what the code did, the rule, the test, the runs, the moved values and the three seeds.

## Code areas

- `science/fluid/solver/SparseNewton.java`: `Equations.differenceSide` and the coloured sweep.
- `science/fluid/network/StepEquations.java`: the override and the block sweep's edge loop.

## History

- 2026-11-30: built (owner: "Approve, build"; brief from the main thread).
  - `b1de3cc1c`: the rule and `FlowDifferenceSideTest` (2 of 2).
  - Selected run: 2,731 tests, 0 failed.
  - Cold 101 and 803, alone on one thread: both clean to their ends (13,292 and 14,441).
  - Bundled 241, alone: clean to 13,397 with 1,189 Newton iterations (1,281 on the 1e-5 floor alone).

## Open

- Bundled 241's island 26 still steps every interval instead of replaying (it ends FULL): a rounding-level flow keeps delivering a trace that the flush removes.
- A chord Jacobian kept across a flow's change of sign was not looked at.
- The trace-floor batch's lane (`9876fb827`) predates the 1e-5 floor and this rule; neither has been in a lane.
