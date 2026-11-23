# P3 "follow the density": shelved (owner, 2026-11-23, "Shelve P3")

The furnace's set point is reached by P2 alone; junction buffers keep their fixed mass. This folder holds the P3 form as it
stood at its final run, on top of commit 1294a11a0 (branch claude/codex-merge-optimization-d7ebaf).

## What is here

- `p3-density-form.diff`: `git diff` of the 13 tracked files (+340 / −64).
  - Rule: `PassiveStepSolver` (`BUFFER_SHARE`, `BUFFER_BAND`, `BUFFER_APPROACH`, `bufferShares`, the `solve` overload), `StepEquations` (the share in the junction's continuity row), `ConservativeTransport` (`pinnedFlows` and `reconstruct` with shares), `PassiveIntervalSolver` (shares planned per step from the start flows), `PassiveNetwork` (`bufferTarget`, `bufferMass`, `bufferOffTarget`), `IslandCertificate` (refusal "a junction's buffer is off its density's target", after `exactZero`, junctions with inflow and outflow only).
  - Code guide: `fluid-interval.md`, `fluid-step.md`, `runtime-engine.md`.
  - Tests restated on the rule: `RegulatingValveHoldTest` (share bound per pipe; washout bound 1e-12 → 1e-8), `VirtualJunctionHoldupTest` and `JunctionLedger` (mass fixed in band, bounded move outside; ledger bounds on the moving mass), `SteamHeaterCoilTest` (rig in a helper; new rest test).
- `untracked/src/test/java/com/wormzjl/icheme/science/fluid/network/JunctionBufferDensityTest.java`: the new test (3 tests: liquid to gas, gas to liquid, at target).
- To restore: `git apply p3-density-form.diff`, then copy the test back. In `tools/drum-hold-replay/shelved/` the test is `JunctionBufferDensityTest.java.txt` (its place in the tree: `src/test/java/com/wormzjl/icheme/science/fluid/network/JunctionBufferDensityTest.java`).

## Constants

`BUFFER_SHARE = .1` (largest share of the inflow per step), `BUFFER_BAND = .01` (band around the target), `BUFFER_APPROACH = .25` (part of the gap closed per step below the limit, owner "Damp it").

Rule: `share = clamp(BUFFER_APPROACH (held − target) / (dt In), ±BUFFER_SHARE)`; 0 in band, with no inflow or outflow, or with the start flows unknown. The junction passes on `(1 + share)` of what it receives.

## Final run (affected selection --since HEAD, each class once)

| Task | Classes | Tests | Failed |
|---|---|---|---|
| test (6 batches of ≤ 75) | 445 | 3 056 | 2 |
| holdGates | 12 | 135 | 2 |
| equipmentGates | 1 | 26 | 0 |
| fluidSolverRegression | 1 | 1 | 0 |
| columnGates | none selected | | |

Results: `tmp/drum-hold/p3-final/` (per-batch logs and XML).

## The three failures

1. `ColumnTagsTest.aHotLongSumpCokesAndItsDepositFoulsTheTrays`, `T3_HEAT700_PER_KG`: 637487.7047 → 640278.8683 J/kg (+0.44 %).
   - The pin is a window, ticks 3000 to 9000, and the rig's junctions are still off target in it. The feed junction holds 4.70 of 8.03 kg; the off-gas junction 8.34 against 0.44 kg.
   - The damping does not change it.
2. `SteamTurbineConnectionTest.aControlValveUpstreamSetsTheTurbinesFlowAndItsWorkFollows`, line 127: turbine flow 0.5000000000000002 → 0.5011189787424174 kg/s (+0.22 %; tolerance 5e-5 kg/s).
   - Power 53334.47 → 53629.20 W.
   - The junction between valve and turbine is still approaching after 6 × 5 s.
3. `ExtremeTopologyIslandTest` [3] ALTERNATING_BOTH_SIDES (holdGates), cadence oracle at t = 5 s, supplied mass of the 5 s run against the 0.1 s run:
   - spread 1.00: 4.6270 against 4.7226 (−2.03 %)
   - spread 0.20: 1.3320 against 1.3598 (−2.05 %)
   - `CADENCE_TOLERANCE` is 0.02; undamped the difference was 0.0016–0.0036.
   - No hold.

## Open defect

The approach is per step, not per time. `BUFFER_APPROACH` closes a quarter of the gap per step, whatever the step's length (read from the code, not probed). So a 0.1 s run closes 1 − 0.75^50 of a gap in 5 s, a 5 s run 1 − 0.75^n over its few substeps, and the same plant moves differently by step size. The limit `BUFFER_SHARE dt In` is time-consistent. A time-based approach, `1 − exp(−dt / T_a)` per step, was proposed and not chosen.

Other measured facts:
- Undamped (gain 1), the boiling junctions of `SteamHeaterCoilTest` ran a period-2 cycle: held 0.0317 ↔ 0.0442 kg, vapour fraction 0.33 ↔ 0.43, the share changing sign every step (probe: `tmp/drum-hold/p3-probe-steam/`).
- Damped, they came to rest in band (probe: `tmp/drum-hold/p3-probe-steam2/`).
- A slow gas line releases slowly: J4 of the 700 K rig, 7.9 kg at 1.5e-4 kg/s, about 51 000 s uncertified.
- The certificate horizon (item 4) was dropped: `drift()` counts junction moles against the 1e-6 budget, and a junction at its limit moves about 1e-4 per interval.

Probe logs stay where they are: `tmp/drum-hold/p3-probe-700/`, `p3-probe-steam/`, `p3-probe-steam2/`, `p3-item5/`, `p3a-tests*/`.
