# The column GameTest's warm-up: diagnosis of the head lane's failure

Batch 2026-12-08-flow-valve-pocket-hold, task 5. Branch `claude/valve-law-seed156-5d1cc1`. The head lane (`acd8b2cbf`) failed
`aColumnRunsInItsPlantStopsAndLeaves` at `warms`: 22.4535 K, 21.2211 K expected (+5.8 %, bound 5 %). One probed run, no fix.
Probe `9c7030638` (the last commit that holds it), revert `87965fafc`; `git diff acd8b2cbf -- src tools` is empty after the revert.
Labels: **measured** (this run's log), **read** (code or stored lane logs), **candidate** (not proven).

**The probed run passed and was not in the lane's state.** The batch ran alone and took 1977.98 mol; the warm was 21.029 K
against 21.244 K expected (−1.0 %). The head lane took 1301.30 mol and failed. (B), (C) and (D) are refuted as measured on O4
code. What head's window held is inferred from its stored numbers, not probed. A confirming run is the same probe in the full
GameTest set; that is the main thread's call.

## Summary

1. Expected (physics). The condenser gives its duty to the cooling water continuously. 1.93808 MW into 21.8488 kg/s at
   4180 J/(kg K) warms the water 21.22 K, a steady outlet of 319.40 K. The duty is 1.93808 MW and the condensate 332.15 K in
   the head lane, in the 2026-12-03 lane (code `0493a22a3`) and in this run. **read**
2. What the code did. The outlet runs as a pulse train, not steady: 320.9-327.2 K in a slice with heat, 298.5-300.4 K in a
   slice without. **measured** (table 1) A water slice with heat takes one whole column cycle's duty, 3.87616e7 J =
   1.93808 MW × 20.0 s, in an 18 or 16.2 s slice. **measured** In a 14.4 s slice it takes 3.80924e7 J. The outlet then sits
   at 327.14-327.15 K = condensate 332.15 K − the 5 K water approach, the `bound` in `ColumnOperation.heatRead`. **measured**
   and **read** The 6.69e5 J short per capped slice comes out in the next slice that has no new cycle: 6.68e5, 1.339e6 and
   2.008e6 J, after 1, 2 and 3 capped slices. **measured**
3. Cause. `heatRead` hands the condenser's water side all the heat owed as of its slice start less the fence, up to the
   bound. The column books each 20 s cycle as one lump. A water slice shorter than 20 s sometimes finds no new lump, so it
   gets only the remainder. The pumparound cooler already reads at the column's rate over its slice,
   `owedOverSlice(due, asked, seconds)`; the condenser and the reboiler do not. **read**
4. The test's mean. Its window is 1215 ticks (243.0 s, 12.15 cycles of duty), and its mean is quantised in deliveries.
   One delivery of 3.80924e7 J in the window is 3.80924e7 / (21.8488 × 4180 × 243) = **1.72 K = 8.1 % of 21.22 K**, above
   the 5 % bound. **measured/read**
5. Verdict: **another**, closest to (A) but not decaying. It is a standing, conserved, bounded quantisation of the heat
   passed from the column island to the water island. The deciding numbers:
   - Head's warm, 22.4535 K × 21.8488 kg/s × 4180 × 243 s = 4.983e8 J = **13.08 deliveries**. **read/candidate**
   - The 2026-12-03 lane's 20.6272 K at the same flow, duty and take = 4.578e8 J = **12.02 deliveries**. **read/candidate**
   - So the two windows are exactly one delivery apart. Both ended on a heated slice (flow 21.8488) at the same take
     (1301.30 mol).
   - This run's window received 12.00 cycles of booked heat (4.6508e8 J) against 12.15 of duty. **measured**
6. (B) refuted (conservation), **measured**:
   - Over the whole run Σ ṁ c_p (T_out − T_in) dt = 9.0768e8 J, against the booked water-side HEAT of 9.0697e8 J (0.08 %:
     the outlet node's 39.16 kg hold-up).
   - The heat in transit stays bounded between 7.7e6 and 1.20e8 J with no trend: 1.086e8, 1.133e8 and 1.109e8 J at its peaks
     (ticks 1577, 2369, 2873).
   - No MINT record was booked on the water island.
7. (C) refuted: the tube flow equals the flow the test reads in every slice (end: 21.8257 = 21.8257 kg/s). **measured**
8. (D) refuted: the water enters the tubes at 298.177 K, 0.027 K above the generator (0.13 % of the warm). **measured**
9. The water line is not touched by O4. Its junctions (2, the tube inlet; −535, the tube outlet) are not placeholders, their
   flags never changed, and both hold 39.16 kg of water from tick 57. **measured**
10. Why head's taken_mol and flow equal the 2026-12-03 lane's:
    - The flow the test reads is the last water slice's: 21.8484-21.8488 kg/s on a heated slice, 21.8213-21.8257 on an
      unheated one. **measured** Equal flows to six digits mean only that both windows ended on a heated slice.
    - The take is deterministic in the lane configuration. The 2026-12-03 lane gave 1301.30 mol in three runs, head gave
      1301.30. **read** The solo batch is a different configuration: 1977.98 mol on head's code. **measured**
    - Not shown: why O4 brings the take from 2134.13 (main's code) back to 1301.30. Also not shown: why head's window got
      one delivery more than the 2026-12-03 lane's at the same take, duty and flow.
11. Effect on the merge. O4 introduces no conservation defect (point 6). The test sits on a knife edge: 0.40.2 and main
    passed at −1.0 %, the 2026-12-03 lane at −2.8 %, and head failed at +5.8 %. One delivery is ±8.1 %. **read**

## Options for the owner (none built)

| | Option | Effect in numbers | Cost and risk |
|---|---|---|---|
| O1 | The condenser's water side (and the reboiler's heating side) read heat at the column's rate over their own slice with `owedOverSlice(due, asked, seconds)`, as the pumparound cooler does. The rest stays owed; a backlog raises `asked` through `excess / condenserHoldSeconds()` as now. | **candidate**: the outlet steady near 319.4 K every slice, instead of the 298.5 ↔ 327.15 K pulse. The window mean is within about 0.1 % of 21.22 K whatever the phase. Transit near one cycle (3.9e7 J). Conservation unchanged: heat is only deferred. The 327.15 K bound no longer binds (21.2 K < 29.0 K). | One rule removed: the condenser and reboiler exception to the cooler's form. Moves references in exchanger and column tests that read a water outlet per slice: by up to ±28 K per slice, by little on average (**candidate**, not measured). The physics favours it: a condenser delivers continuously. |
| O2 | Lengthen the test's window to whole column cycles: start and end it on a column commit, or make MEAN_TICKS a multiple of the cycle and large. | Error ≤ one delivery / window: 8.1 % now, ≤ 2.5 % at 40 cycles (MEAN_TICKS ≈ 4000 instead of 1200, +2800 ticks), ≈ 0 aligned to cycles. | Test only. The pulse train stays in the game: the GUI's outlet temperature flickers by ±28 K. |
| O3 | The test checks energy, not temperature: the booked water-side HEAT over the window against the booked duty, with the transit's change added. | Exact to about 0.1 % (this run: 4.6508e8 J delivered against 4.7095e8 J booked, the rest in transit). | Test only. It no longer checks the outlet temperature the player sees, and the pulse train stays. |

Recommendation: O1. It removes a special case, the outlet then reads what a real plant shows, and the test should pass on its
present bound with no change to the test (candidate).

## Table 1: the water island per committed slice (measured; T_in = 298.177 K throughout, MINT records 0 throughout)

Ticks are 0.2 s. "Heat" is the HEAT booked on the water island in the slice. "Water" is Σ ṁ c_p (T_out − T_in) dt and
"duty" is Σ |booked condenser duty| × dt, both cumulative from `rig.start` (tick 57). The duty sum is the probe's
integral of the duty rate over the water slices, an approximation; "Heat" and the transit are the engine's own numbers.

| Tick | Mark | dt s | T_out K | Tube = read flow kg/s | Heat J | Transit J | Water J | Booked heat J | Duty J |
|---|---|---|---|---|---|---|---|---|---|
| 57 | start | 1.6 | 298.174 | 21.8148 | 0 | 0 | −4.1e2 | 0 | 0 |
| 515 | running | 20.0 | 308.826 | 21.8350 | 1.963e7 | 9.69e7 | 1.946e7 | 1.963e7 | 1.962e7 |
| 695 | | 18.0 | 298.479 | 21.8201 | 0 | −1.4e4 | 5.744e7 | 5.736e7 | 8.751e7 |
| 1415 | | 18.0 | 321.768 | 21.8476 | 3.87616e7 | 4.73e7 | 3.640e8 | 3.643e8 | 3.638e8 |
| 1577 | | 16.2 | 298.625 | 21.8213 | 0 | 1.086e8 | 4.034e8 | 4.031e8 | 4.266e8 |
| 1658 | window start | 16.2 | 323.989 | 21.8473 | 3.8816e7 | 2.18e7 | 4.416e8 | 4.419e8 | 4.580e8 |
| 1982 | | 16.2 | 298.626 | 21.8213 | 0 | 7.7e6 | 5.585e8 | 5.581e8 | 5.836e8 |
| 2297 | | 14.4 | 327.087 | 21.8488 | 3.80923e7 | 5.86e7 | 7.122e8 | 7.125e8 | 7.057e8 |
| 2369 | | 14.4 | 299.378 | 21.8237 | 6.68e5 | 1.133e8 | 7.138e8 | 7.132e8 | 7.336e8 |
| 2801 | | 14.4 | 327.153 | 21.8488 | 3.80924e7 | 5.76e7 | 9.048e8 | 9.050e8 | 9.010e8 |
| 2873 | window end | 14.4 | 300.375 | 21.8257 | 2.008e6 | 1.109e8 | 9.077e8 | 9.070e8 | 9.289e8 |

The test's own result in this run: mean 319.179 K over 1215 ticks, warm 21.029 K, expected 21.244 K (flow 21.8257 kg/s),
**passed** ("All 1 required tests passed"). taken_mol 1977.98, feed 44.3958 mol/s at design. **measured**

The slice pattern in the window (measured): 16 water slices. 12 took a whole or capped cycle (3.81-3.88e7 J), 1 got nothing,
and 3 got a remainder (6.7e5, 1.3e6 and 2.0e6 J).

Stored lanes read (**read**):
- the head lane: `valve-law-final-lane-985331/tmp/merge-lane/head/gametests.gradle.txt`;
- the 2026-12-03 lane: `hold-report-b589df/tmp/merge-lane/{head,head-first,head-second}/gametests.gradle.txt` (taken 1301.30
  in all three; warm 20.6272 K, expected 21.2211 K, condensate 332.150 K in `head`).

## Run and probe

- The run: `./gradlew --no-configuration-cache runFluidGameTestServer -PfluidGameTestRunId=warm-probe
  -PfluidGameTestBatches=column-operation --offline --console=plain --max-workers=4`. One run, BUILD SUCCESSFUL, the batch
  alone. Log in the worktree's `tmp/pocket-hold/warm-probe-gradle.txt` (git-ignored).
- The probe: read-only accessors `FluidWorldAuthority.probeObserve()` and `probeTransits()` (no flush, no materialising),
  and a `WarmProbe` in `ColumnOperationGameTests` that logs each fresh committed result of the water island. Reverted.
- The run folder `run/fluid-gametest-warm-probe` holds the passed run's server files, not a failed world.
