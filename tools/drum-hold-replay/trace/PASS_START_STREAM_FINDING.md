# Form A, a pass starts each flow in the stream its segment draws: built, parked (2026-11-24)

**Status:** works on cell F; does not cover the 0.1 s cells; not committed; to be taken up if a held seed traces to a liquid's flow started on a gas stream.

**Why parked although M1 to M5 hold (the main thread, 2026-11-24):** run C shows the cushion leaves through the vapour slot's ratio variables, and the .99 step rule does not bound them. A bound there may cover cell F too. Form A is judged again once that is settled.

The form is the one in `PORT_LIQUID_RUNOUT_PLAN.md` (batch `2026-11-24-junction-trace-slope`), section "The form proposed", with owner approval of 2026-11-24. It was built on `e39526d25` (src equal to `c74064529`) and kept as `pass-start-stream.diff`.

- `pass-start-stream-probes.diff` (applied on top of it) holds the measurement probes and the scratch classes `ScratchFormATest`, `ScratchFormATraceTest` and `PassThroughTankRig`.
- The thread's report is `.claude/worktrees/solute-t2-ab78eb/tmp/form-a/REPORT.md`.

## What was built

- **The law:** a start flow is kept only with the stream it was solved in.
- **`PassiveStepSolver.CarriedPoint.pinned`:** for each connection and end, the phases that end's segment pinned in the pass whose law flows the carried point holds.
  - It is filled from `StepEquations.pinnedMasks()` at the five `new CarriedPoint` in `solvePasses`, and `withModes` keeps it.
  - It is 0 for the job start's stand-in, `none`, `withoutFlows` and the 9-argument constructor: the plain port stream.
- **`StepEquations.startStreams`** replaces `segments = startSegments()`. It runs at most 3 rounds:
  - Where the decided segment at a connection's leaving end pins other phases than the carried mask (0 where the start flow did not come from the carry), the start flow is restated.
  - The restated flow is the root of the connection's own hydraulic row under the decided segments, with every other unknown at the start point. The search stays on the start's own side: first between the smallest normal flow and the start flow, otherwise doubling outward to 1e6 kg/s. It is bisected to the bit.
  - The segments are then decided again with the last decision standing (`startSegments(standing)`).
- **Not restated:** a mover's connection; one with an actuator unknown; a closed one; one at rest; one restarted in its allowed direction; one at a junction that `restateFlashFlows` restated.
- The `segments` field stays final; its rows are filled in place.

## Measured (pass-through rig)

- **M1** (cell F: 1.7917 MPa, 2.84 g film, 0.05 s), as the split run predicted:
  - the start 0.377502 is restated to 0.050742 kg/s;
  - the first pass converges in 15 iterations, at q 0.072764 kg/s;
  - the tank ends with 34.826 g of oil and 24.514 g of gas at 101325 Pa;
  - the step is accepted with no recovery, and the ledger is 0.
- **M2** (bundled seed 941's settled state, one 0.1 s step, then its 20 s interval):
  - The settle (256 steps at 3.9 ms) has no failed pass.
  - The 0.1 s step's first pass (start 0.0546) hits its iteration limit, and its fold removes the 2.84 g oil film.
  - The third pass converges at c74064529's answer: 72.69 g of oil at 100918.3 Pa.
  - The interval completes with 10 accepted and 5 rejected steps, the same as c74064529. Its first 1 s substep folds the cushion away and `flashes` restores a gas, as on c74064529.
- **M4:** SegmentBandTest passes 3 of 3.
- **M5:** the ledger is within 5e-15 relative in every converged cell.
- **No pass used a second or a third round**, and no exclusion was met.
- **M3: no regression on the grid.** 32 of the 36 cells (3 feeds × 4 films × 3 steps) are accepted, and c74064529 holds the same 4 cells by the same failure kinds (below). The 4 held cells:
  - **2.84 g at 0.1 s, all three feeds:**
    - the first pass is pinned, from a restated 0.03096 kg/s, and the line search stalls at 6.4 to 7.2;
    - the iterate has moved the cushion into the liquid slot (gas 2e-12 to 3e-298 kg, 89 to 116 g of liquid at 254 to 275 K);
    - `foldedIterate` removes the cushion, and the sealed second pass hits its iteration limit (0.35 to 0.48).
  - **1.3325 MPa, 72.7 g at 0.05 s:** "Phase/device active-set cycle". The passes go pinned (converged), sealed (converged), then pinned again.
- **Run C** (1.7917 MPa, 2.84 g, 0.1 s on form A, iteration 0):
  - The start rows by kind (largest weighted residual):

    | kind | residual | row |
    |---|---|---|
    | tank energy | 7.20 | node1:energy, the start norm's row |
    | tank mass | 0.159 | balance[c11] |
    | tank volume (wall) | 0 | - |
    | tank equilibrium | 9.3e-14 | equilibrium#6 |
    | hydraulic | 7.0e-20 (port), 9.1e-16 (feed) | edge1, edge0 |

  - The largest relative moves of the direction:
    - the vapour-slot ratio variables of c10 and c9, from −0.78 and 1.09 to about −32.9 and −30.3;
    - the liquid-slot amounts n[c7..c12, s1], each about 25 times its value.
  - The full step (alpha 1) is accepted by **norm descent**, 7.20 to 6.37. alphaMax is 1 and nothing sets it: no amount falls, and the gas leaves through the vapour-slot ratio variables.
  - At the trial at alpha 1, nothing is refused. The step takes the tank's gas from 24.31 g to 1.1e-9 kg (oil 100.3 g, 266.1 K, 100772 Pa) and reverses the port onto the void's air (q +0.0310 to −0.0095 kg/s).
  - Iterations 1 to 3 are refused trials: "A phase vanished inside a fixed-regime Newton trial", 18 to 24 backtracks each. Then the line search stalls.
  - `foldedIterate` removes the cushion, and the sealed pass fails.
- **The 4 held cells on c74064529** (one invocation; the main thread's cancellation reached the thread after the run was made, and the result stands):
  - c74064529 holds all four in the same way.
  - In the 0.1 s cells, the pinned first pass from 0.3775 stalls with the cushion in the liquid slot. The fold removes the cushion, and the sealed pass stalls.
  - The 72.7 g cell cycles through the same three passes.

## Read: why cell F ends at 0.022434 m3 and exactly 101325 Pa

The rig's tank is a closed bag, not a rigid vessel:
- `Reservoir(id, z, state)` gives `Inventory(state.volume(), …)` with `rigid` false, and a closed vessel's ambient is `AMBIENT_PRESSURE`.
- A bag becomes rigid only once its wall has carried its contents (`ConservativeTransport.java:710`: `withRigid(true)` when `PhaseLayout.taut`).
- On the slack branch, `PhaseLayout.taut` is false: (V − cap)/cap ≥ 2(P_amb − P)/P_amb fails at V < cap and P = P_amb. The wall row then holds P at the ambient, and the bag takes its contents' own volume.
- In F the gas cooled from 335.7 to 330.9 K and 1.34 g of it left through the port, so the bag shrank by 4.5 %.
- Bundled seed 941's settled state went taut at 101424 Pa and became rigid, which is why `flashes` (rigid vessels only) fires in S and not in F.

## Reading

- Form A removes F's cause: a liquid's law flow (0.3775 kg/s) set on a gas stream whose own law flow is 0.0507.
- In the 0.1 s cells the cushion leaves on the first Newton step whatever the start flow. There, the start flow is one cause of two, and no campaign seed is tied to either.
- The form is parked until a held seed traces to a liquid's flow started on a gas stream.
