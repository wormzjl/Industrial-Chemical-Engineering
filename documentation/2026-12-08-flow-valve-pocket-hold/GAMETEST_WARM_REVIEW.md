# The column GameTest's warm-up: diagnosis of the head lane's failure

Batch 2026-12-08-flow-valve-pocket-hold, task 5. Branch `claude/valve-law-seed156-5d1cc1`. The head lane (`acd8b2cbf`) failed
`aColumnRunsInItsPlantStopsAndLeaves` at `warms`: 22.4535 K, 21.2211 K expected (+5.8 %, bound 5 %). One probed run, no fix.
Probe `9c7030638` (the last commit that holds it), revert `87965fafc`; `git diff acd8b2cbf -- src tools` is empty after the revert.
Labels: **measured** (this run's log), **read** (code or stored lane logs), **candidate** (not proven).

## Summary

1. Expected (physics). The condenser gives its duty to the cooling water continuously. 1.93808 MW into 21.8488 kg/s of
   water at 4180 J/(kg K) warms it 21.22 K. The outlet stands steady at 298.18 + 21.22 = 319.40 K. **read** The booked duty
   is 1.93808 MW in every stored lane: head, 0.40.2 and main (expected × flow × 4180).
2. What the code did. The water does not warm steadily. The outlet runs as a pulse train: in a slice with heat, 324-327 K;
   in a slice without, 298.6-300.4 K. **measured** (table 1) Every slice with heat carries one whole column cycle's duty:
   3.87616e7 J = 1.93808 MW × 20.0 s. It does so whatever its own length: 18, 16.2 or 14.4 s. **measured** A water slice is
   shorter than the column's 20 s cycle. So about one water slice in four finds no new cycle booked and gets nothing
   (14.4/20 = 72 % of the slices are heated). **measured**
3. Cause. `ColumnOperation.heatRead` hands the condenser's water side all the heat owed as of its slice start less the fence.
   The column books a cycle's heat as one lump. The pumparound cooler already gets the rate-limited form,
   `owedOverSlice(due, asked, seconds)`; the condenser and the reboiler do not. **read**
   (`ColumnOperation.java` heatRead's javadoc and body)
4. The test's mean. The test takes the time mean of the outlet over a window of 1215 ticks (243.0 s), which spans 12.15
   column cycles of duty. The water receives whole cycles, so the mean is quantised. One cycle in the window is
   3.876e7 / (21.8488 × 4180 × 243) = **1.75 K = 8.2 % of 21.22 K**, above the 5 % bound. **measured/read**
5. Verdict: **another**, closest to (A) but not decaying. It is a standing, conserved, bounded quantisation of the heat
   passed from the column island to the water island. The deciding numbers, **measured**:
   - Over this run's window the water's booked HEAT was 4.6508e8 J = **12.00 cycles**, against a duty of 4.7095e8 J =
     12.15 cycles. Warm 21.029 K against 21.244 K expected: −1.0 %, a pass.
   - Head's 22.4535 K is ≈ 12.85 cycles, so its window caught one delivery more (**candidate**; head had no probe).
   - One cycle more or less moves the result by ±8.2 %, so a pass or a failure depends only on the phase of the window
     against the column's cycles.
6. (B) refuted (conservation):
   - Over the whole run, Σ ṁ c_p (T_out − T_in) dt = 9.0768e8 J against the booked water-side HEAT of 9.0697e8 J
     (0.08 %, the outlet node's 39.16 kg hold-up). **measured**
   - The heat in transit stays bounded between 7.7e6 and 1.20e8 J (0.2 to 3.1 cycles) with no trend. Its peaks were
     1.086e8 J at tick 1577, 1.133e8 J at tick 2369 and 1.109e8 J at tick 2873. **measured**
   - No MINT record was booked on the water island in the run. **measured**
7. (C) refuted: the tube flow equals the flow the test reads in every slice (end: 21.8257 = 21.8257 kg/s). **measured**
8. (D) refuted: the water enters the tubes at 298.177 K, 0.027 K above the generator's 298.15 K (0.13 % of the warm).
   **measured**
9. The mint and the water line. The two water-line junctions (2, the tube inlet; −535, the tube outlet) are not
   placeholders. Their flags never changed in the run, and both hold 39.16 kg of water from the first committed slice
   (tick 57). **measured** O4 does not touch the water line.
10. Why head's taken_mol and water flow equal the 2026-12-03 lane's:
    - The water flow the test reads is the last water slice's flow. A heated slice ends at 21.8484-21.8488 kg/s, an
      unheated one at 21.8213-21.8257 kg/s. **measured** So 21.8488 says only that the window ended on a heated 14.4 s
      slice. 0.40.2's and main's 21.8257 and this run's 21.8257 each say the window ended on an unheated one.
    - This run reproduced 0.40.2's warm, 21.0290 K, to four digits with a different taken_mol. The outcomes are discrete
      phase states, not a smooth function of the code. **measured** (this run) and **read** (stored lanes)
    - taken_mol. This run, on head's code, took 1977.98 mol; head's lane took 1301.30. taken_mol therefore depends on the
      run (the engine's phase when the rig starts: this batch alone against the full GameTest set), not on the code alone.
      **measured** The six-digit match of head with the 2026-12-03 lane is **candidate** only: the same feed-line reach
      in a full-lane run, with O4's feed-line placeholders taking what the 2026-12-03 code's junctions took. Not shown.
    - taken_mol does not set the warm. The duty is the same 1.93808 MW in every lane (point 1). A different take moves only
      the moment the column runs, and with it the window's phase against the 20 s cycles. **candidate**, consistent with
      this run.
11. Effect on the merge. O4 introduces no conservation defect here (point 6). The test was already on a knife edge:
    0.40.2 and main passed at −1.0 %, the 2026-12-03 lane read 20.63 K (−2.8 %), and head failed at +5.8 %. The spread is
    ±1 cycle, ±8.2 %. **read**

## Options for the owner (none built)

| | Option | Effect in numbers | Cost and risk |
|---|---|---|---|
| O1 | The condenser's water side (and the reboiler's heating side) read heat at the column's rate over their own slice, `owedOverSlice(due, asked, seconds)` as the pumparound cooler already does. The rest stays owed; a backlog raises `asked` through `excess / condenserHoldSeconds()` as now. | Outlet steady at ≈ 319.4 K every slice instead of the 298.6 ↔ 327.1 K pulse. The window mean is within ≈ 0.1 % of 21.22 K whatever the phase. Transit ≤ about one cycle (3.9e7 J). Conservation unchanged (heat is only deferred). | One rule removed: the condenser and reboiler exception to the cooler's form. Moves references in exchanger and column tests that read a water outlet per slice; those move by up to ±28 K per slice and not at all on average. The physics favours it: a condenser delivers continuously. |
| O2 | Lengthen the test's window to whole column cycles: start and end it on a column commit, or make MEAN_TICKS a multiple of the cycle and large. | Error ≤ one cycle / window: 8.2 % now; ≤ 2.5 % at 40 cycles (MEAN_TICKS ≈ 4000 instead of 1200, +2800 ticks); ≈ 0 when aligned to cycles. | Test only; leaves the pulse train in the game (the GUI's outlet temperature flickers by ±28 K). |
| O3 | The test checks energy, not temperature: the booked water-side HEAT over the window against the booked duty, with the transit's change added. | Exact to ≈ 0.1 % (this run: 4.6508e8 J delivered + transit change against 4.7095e8 J booked). | Test only; no longer checks the outlet temperature the player sees. Leaves the pulse train. |

Recommendation: O1. It removes a special case, the outlet then reads what a real plant shows, and the test passes on its
present bound with no change to the test.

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
| 2297 | | 14.4 | 327.087 | 21.8488 | 3.8092e7 | 5.86e7 | 7.122e8 | 7.125e8 | 7.057e8 |
| 2369 | | 14.4 | 299.378 | 21.8237 | 6.68e5 | 1.133e8 | 7.138e8 | 7.132e8 | 7.336e8 |
| 2801 | | 14.4 | 327.153 | 21.8488 | 3.8092e7 | 5.76e7 | 9.048e8 | 9.050e8 | 9.010e8 |
| 2873 | window end | 14.4 | 300.375 | 21.8257 | 2.008e6 | 1.109e8 | 9.077e8 | 9.070e8 | 9.289e8 |

The test's own result in this run: mean 319.179 K over 1215 ticks, warm 21.029 K, expected 21.244 K (flow 21.8257 kg/s):
**passed**, with "All 1 required tests passed". taken_mol 1977.98, feed 44.3958 mol/s at design. **measured**

Slice pattern in the window (measured): 16 water slices, 12 with a whole cycle (3.81-3.88e7 J), 1 with nothing and 3 with a
remainder (6.7e5, 1.3e6 and 2.0e6 J).

## Run and probe

- The run: `./gradlew --no-configuration-cache runFluidGameTestServer -PfluidGameTestRunId=warm-probe
  -PfluidGameTestBatches=column-operation --offline --console=plain --max-workers=4`. One run, BUILD SUCCESSFUL, the batch
  alone. Log in the worktree's `tmp/pocket-hold/warm-probe-gradle.txt` (git-ignored).
- The probe: read-only accessors `FluidWorldAuthority.probeObserve()` and `probeTransits()` (no flush, no materialising),
  and a `WarmProbe` in `ColumnOperationGameTests` that logs each fresh committed result of the water island. Reverted.
- The run folder `run/fluid-gametest-warm-probe` holds the passed run's server files, not a failed world.
