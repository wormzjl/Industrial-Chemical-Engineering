# Form H of the port's liquid run-out: built and refuted (2026-11-24)

`PORT_LIQUID_RUNOUT_PLAN.md` (batch `2026-11-24-junction-trace-slope`), form H. It was built on `20e30a3ae` (src equal to `c74064529`) and kept as `port-runout-h-refuted.diff`.

## What was built

- **Arrivals:** the arrivals part of `segment-arrivals-refuted.diff`.
- **`PhaseDraw.Segment.beyond(flow, c, a, band, standing, phase)`:**
  - pinned above a(1+g);
  - not pinned under c(1−g);
  - between, the standing segment's answer, sealed where none stands;
  - fix 5's band to the bit where a == c, and the plain comparison where band == 0.
- **`Segment.sealedBetween`:** a mask of the liquids left sealed with c < q ≤ a(1+g).
- **The retry:** after `drainedSeeds` and before `openFailedRegulators`, `StepEquations.runOutRetry` gives a segment that pins those liquids. The next pass's `startSegments` takes it as the standing segment at its first round. Each end is retried once per solve.
- **Measurement:** the scratch class `ScratchPortRunOutHTest` and the shared `PassThroughTankRig`. The per-pass trace lines (`H pass`, `H conv`, `H fail`, `H dec`) came from a temporary print, which is not in the diff.

## Measured

- **M1:** 35 of 36 cells converge (films 2.84 g, 10 g, 72.7 g and 200 g; three feeds; steps 3.9 ms, 0.05 s and 0.1 s).
  - Where the retry fires, the change of state costs one failed pass: the sealed pass fails, and the pinned pass converges above c. Measured examples: 0.702 kg/s against c 0.697; 0.083 against 0.046.
  - **The refuting cell** (feed 1.3325 MPa, film 2.84 g, 0.1 s: c 0.023, m_in 0.617, a 0.640):
    - pass 0 decides sealed at 0.378 kg/s (between c and a) and fails;
    - its failure changes the seeds, so the seed recovery comes first and the retry is not reached;
    - pass 1 decides sealed again from a flow under c, so the retry's trigger (c < q) does not hold;
    - pass 1 fails, and the step holds.
- **M2:** SegmentBandTest's settle holds at step 84 of 256. Steps 0 to 83 have no failed pass.
  - Step 84: c 0.720, m_in 0.727, a 1.447. The decision flow is 1.442, just under a, so it decides sealed.
  - The sealed pass hits the iteration limit (residual 0.166).
  - The retry pins the oil (pinned decision at 0.948, above c), and that pass stalls in the line search (residual 0.051).
  - Both passes start from the same flows (0.7272 and 1.4421 kg/s), so the retry's start is not the cause.
  - `drainedSeeds` gives nothing after the pinned failure.
- **M3 to M5:** not reached, since M2 stops the scripted run. The ledger is exact to 1e-15 relative in every M1 cell that converged.

## Reading (candidate, not proven)

- At step 84 the sealed answer sits on its own edge: q ≈ a, so the film ends near zero.
- The pinned answer's Newton stalls there too. The plan's claim that the pinned root exists above c wherever the sealed one has none is not borne out numerically at this point. Whether a pinned root exists here was not established.
- The refuting M1 cell shows that the retry's trigger reads only the last pass's decision flow. A seed change between the passes moves that flow under c.
