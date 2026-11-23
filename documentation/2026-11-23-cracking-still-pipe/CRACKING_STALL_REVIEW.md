# Cracking pass on a still pipe: review

2026-11-23. Subject: `HELD: round deadline` at the start of the column test world (0.37.0), repeating at one committed tick.

Labels: **measured** (counted in a run), **read** (in the code), **candidate** (not checked).

## Expected

A pipe whose flow is roundoff carries no stream and reacts nothing. At 458 K the cuts crack at 2.2e-14 to 1.4e-11 per second and the gas steps at 9e-20 to 3.6e-14 per second, so over any real residence time (seconds to minutes) the conversion is about 1e-11.

## What the code did

Headless 0.37.0 run of the review world, sub-thread's scratch commit `71914f16c` on `claude/offgas-cooler-hold-9aea4e` (instrumentation, never to merge):

- **Measured.** An exchanger side (pipe −4611686018427387888, the `CrackingPlug.run` branch) moved 1.897e-19 kg/s over an 11.4 s slice. `CrackingCoil.pass` gave it a residence time of 1.641e22 s: the passage's volume over the volume moved.
- **Read.** `pass` returned early only where the mass or the volume moved was not above 0. It had no rest test.
- **Measured.** The march used its whole budget: 20 000 steps, 8370 rejected, 0 forced, 10.6 M field evaluations, 8.3 to 9.1 s, stopped at x = 0.557 of its first cell with h = 1.6e-4. The wall budget is 3 s.
- **Measured.** The same pass ran 5 times, bit for bit; islands 1353, 1354 and 1387 read `HELD: round deadline` at committed tick 4154 each time.
- **Read.** A retry runs the pass on the same committed interval, and a halved slice does not change the residence time. The march takes no checkpoint, so a closed round does not stop its worker.
- **Measured (probes of the captured call, one input changed at a time).**

| Case | Steps | Rejected | Complete | Evaluations | ms |
|---|---|---|---|---|---|
| Captured | 20000 | 8370 | no | 10.6 M | 7919 |
| Residence time × 0.1 | 13783 | 5250 | yes | 6.9 M | 4928 |
| Residence time × 0.01 | 7691 | 2194 | yes | 3.2 M | 2342 |
| No gas steps | 4238 | 20 | yes | 0.54 M | 128 |
| No cuts | 20000 | 9709 | no | 6.4 M | 3397 |

The cost is in the reversible gas steps at a very long residence time.

## Fix A (built, owner's choice 2026-11-23)

`CrackingCoil.apply` gives no pass to a pipe still over the committed interval. Still is the engine's existing rest rule, `SolidEventIntegrator.still`: a mean mass flow (both directions, over the interval) within `PassiveStepSolver.NEWTON_TOLERANCE` (1e-9) of the island's largest, the largest taken as at least 1 kg/s. The passage stays warm for the slice, as after a pass that does not complete.

- Effect in numbers: the stream skipped is at most 1e-9 of the island's largest flow; in the captured case 2e-18 kg in the slice.
- Conservation: a skipped pass books nothing, as an incomplete one did. No saved format, no replay rule and no wire format changes.
- References: `HotCoilTest`'s and `LightCrackingEngineTest`'s printed lines (`T3_COIL`, `T3_SIDE`, `T4_COIL`) are the last lane's, digit for digit.

## B: why the march rejected its steps (diagnosed 2026-11-23, no code change)

Harness: `tmp/cracking-still/CrackingMarchTraceTest.java` (scratch, not in the tree), a copy of `StiffMarch.march` and of `CrackingPlug.run`'s field that records why each step is rejected. On the captured call it reproduces the instrumented run bit for bit (20 000 steps, 8370 rejected, 10 612 315 evaluations, the same x and h).

- **Measured.** 8357 of the 8370 rejected steps are the Newton of the full step not converging in its 12 rounds, on the entry of the reversible step propane = propylene + hydrogen. Its rounds converge linearly (a factor 0.5 to 0.75 a round) and end at 1e-12 to 2e-11, above the 1e-12 it must reach. 4 rejections are the error control.
- **Measured.** At those states (337 to 349 K) hydrogen is 8e-12 to 4e-11 of the reacting gas and propylene 2e-5. The Jacobian's forward difference steps that entry by 4.9e-7 (1e-6 of the entry, which carries its room, 0.49): 10 000 times the hydrogen there. The slope it gets for the step's own rate is 2.6 % off (h times the slope: -4435 by the march's step, -4325 by a step of 1e-11), on a slope of 4000 coupled to the temperature.
- **Measured.** With the difference at 1e-11 alone (no relative part), or with the relative part at 1e-9, the captured pass completes: 4255 steps, 21 rejected, 0.89 M evaluations, outlet 0.6596 of the inlet temperature (302.4 K). Steps of 1e-12 and 1e-13 give the same; 1e-14 adds rejections (roundoff).
- **Refuted.** The clamp at 0 in the rates (`LightCrackingPlan.rates`, `Mechanism.rates`) is not the cause in the captured pass: the same counts without it. A central difference is worse (it steps hydrogen below 0, into the clamp).
- **Measured, the gas alone** (the captured gas without the cuts, a probe): no difference step completes it (best: 1e-11, x = 0.016 of the first cell). There propane is 3e-12 and hydrogen 5e-16 of the gas; a step of 1e-11 takes propane below 0, and the slope of propane's own irreversible step reads -1.3 in place of -3312.
- **Cause, in one line.** The difference step is larger than the trace amounts that set the stiff slopes (a product of a reversible step, or a reactant nearly used up), so the Newton has a wrong Jacobian and the step control shrinks h until the error per step passes anyway.
- **Measured, real slow streams.** The same feed, adiabatic, as the code is: 700 K and 1e3 s, 700 K and 1e5 s, 650 K and 1e6 s, 600 K and 1e7 s, 550 K and 1e8 s, 500 K and 1e9 s complete in 756, 1940, 1805, 1573, 1194 and 548 steps with 3 to 6 rejections (0.11 to 0.40 M evaluations); the smaller difference changes none of them. B needs a residence time that drives hydrogen to a trace (1e20 s and more here), which fix A no longer passes.

## C: the fired coil's hold multiplies marches (measured 2026-11-23, no code change)

`CrackingPlug.hold` on the same feed, no cap, as the code is (secant rounds, march steps of all rounds):

| Inlet to set point | Residence time | Rounds | March steps |
|---|---|---|---|
| 673 K to 733 K | 120 s (the visbreaker test's) | 5 | 2454 |
| 673 K to 733 K | 1e3 s | 6 | 5225 |
| 673 K to 733 K | 1e4 s | 6 | 8479 |
| 673 K to 733 K | 1e5 s | 8 | 18049 |
| 600 K to 733 K | 1e4 s | 6 | 9635 |
| 458.5 K to 620 K | 1e4 s | 4 | 691 |
| 458.5 K to 620 K | 1e6 s | 7 | 7548 |

A fired coil at a hundredth to a thousandth of its flow costs 8500 to 18 000 march steps a slice, 3.5 to 7 times its normal pass and near the 20 000 steps of the stalled pass. Candidate for the owner's client hold (island 1397, the `hold` branch): not captured. A step costs about 210 field evaluations (three implicit solves, each round a difference Jacobian of 23 columns).

Options, none built:

- Exact slopes for the plug's field (the rates' derivatives by the amounts, closed form), `StiffMarch` taking a Jacobian: removes B in both probes and most of a step's evaluations. Touches `Mechanism` (shared with combustion), `LightCrackingPlan`, `CrackingPlug`, `StiffMarch`.
- A difference of 1e-11 alone for the plug: cures the captured pass, not the gas alone. Moves the cracking references within the march's tolerance.
- The hold's cost: fewer secant rounds (a start from the last slice's wall heat), or a budget in steps for the whole hold that leaves the slice warm.

## Exact slopes (built 2026-11-23, owner's choice)

Plan: [EXACT_SLOPES_PLAN.md](EXACT_SLOPES_PLAN.md). Written by an Opus subagent from the plan, reviewed and run in the main thread.

- `StiffMarch.Sloped`: a field that gives its slopes; its implicit steps take `I − h J_f` in place of forward differences. A field without slopes (combustion's `Plug`) runs the same difference loop as before (`StiffMarchTest` passes unchanged).
- `Mechanism.slopes`: the gas steps' rates' slopes by the amounts at a fixed volume, closed form; `rates` is untouched. `LightCrackingPlan` is the plug's `Rates` and adds the volume's `r_j / N`.
- `CrackingPlug.field`: the segment's field with its slopes, exact by the shares and the extents, one forward difference by `T / T_in`.
- Counter `SolverDiagnostics.crackingPlugEvaluations`; `CrackingPlug.Result` and `Held` carry `evaluations` (one per call of the field).

Measured (`CrackingPlugSlopesTest`, the captured call's numbers inline):

| Case | Before | After |
|---|---|---|
| The captured pass (1.6e22 s) | 20 000 steps, 8370 rejected, 10 612 315 evaluations, no result | 4255 steps, 77 340 evaluations, complete, `T_out / T_in` 0.659569 |
| The captured gas alone | no result at any difference step | 1807 steps, 33 374 evaluations, complete, `T_out / T_in` 0.948271 |
| `hold` 673.15 K to 733.15 K over 1e4 s | 6 rounds, 8479 steps, about 1.78 M evaluations (8479 steps at 210) | 6 rounds, 8479 steps, 152 664 evaluations |

The plan's harness gave 116 010 evaluations and 1811 steps for the first two: it counted a slopes call as two evaluations, and it took its slopes with `Math.pow` where the code uses `DeterministicMath`.

### References that moved

The plan expected none at the printed digits; that was wrong. Bound: the march's tolerance, 1e-6 of each entry a step (`CrackingPlug.TOLERANCE`); every assertion of the tests holds. Candidate reason, not checked: where the old Newton missed its tolerance the step was rejected, and the march took another sequence of steps.

| Line | Before | After |
|---|---|---|
| `HotCoilTest` `T3_COIL` interval 1, firing | 231.6486 kJ/kg | 231.6487 kJ/kg |
| `T3_COIL` interval 1, largest X | 43.2993 % | 43.2994 % |
| `T3_COIL` interval 2, reaction | -43.3878 kJ/kg | -43.3879 kJ/kg |
| `T3_COIL` interval 2, the plug's wall | 231.7180 kJ/kg | 231.7181 kJ/kg |
| `T3_COIL` interval 4, firing; reaction; largest X | 232.0081; -43.7165; 43.6055 % | 232.0082; -43.7166; 43.6056 % |
| `T3_COIL` products | 0.969052 kg | 0.969053 kg |
| `T4_COIL` the light steps of the last interval | 5.535929e-01 J/kg of 43.716540 kJ/kg | 5.535939e-01 J/kg of 43.716580 kJ/kg |
| `LightCrackingEngineTest` `T4_COIL` interval 1, ethane's extent | 13.106220093853832 mol/kg | 13.106220093853668 mol/kg |
| `T4_COIL` interval 2, ethane's extent | 13.107436538182988 mol/kg | 13.107436536957863 mol/kg |
| `T4_COIL` interval 4, ethane's extent | 13.111233309600781 mol/kg | 13.111233316438266 mol/kg |

`T3_COIL` interval 3, both `T3_SIDE` lines and the `T4_COIL` vessel line are unchanged. The final lane records the new lines.

## Not fixed, not checked

- B is fixed by the exact slopes. C is 12 times cheaper a step and otherwise as it was: the hold still runs a march a secant round, the march takes no checkpoint, and a retry repeats it unchanged.
- **The owner's client** (island 1397, committed tick 4800): its worker was in the fired coil's branch (`CrackingPlug.hold`). No call of that branch was captured. The same residence-time line feeds it: candidate.
- **Why a 458 K side was hot.** A side turns hot where its warm form's largest share reaches 1 % (`Reactions.HOT`). Candidate: the warm form (`Reactions.passage`, `volumeFlow`) reads the same residence time from the remnant flow. Not read. Read on 2026-11-23: it was the light gas steps' share (`Reactions.gasPassage`), which had no floor; built in `../2026-11-23-drum-island-hold/`.
- The fix ran headless (README, history): no `round deadline` hold through online tick 6928. Not seen in a client; the owner's stalled save was not replayed.
