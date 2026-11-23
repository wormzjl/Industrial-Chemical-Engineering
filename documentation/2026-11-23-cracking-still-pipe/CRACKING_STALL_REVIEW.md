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

## Not fixed, not checked

- **B, the march's cost.** A real slow stream above the rest rule (1e-8 kg/s in an island whose largest flow is 1 kg/s, or a coil at turndown) still gets a long residence time and can use the whole step budget. Candidate cause: the step control on the reversible gas steps near equilibrium at tau × k up to 6e8. Needs its own diagnosis.
- **C, the march cannot be stopped.** It takes no checkpoint and its budget is 20 000 steps; a retry repeats it unchanged.
- **The owner's client** (island 1397, committed tick 4800): its worker was in the fired coil's branch (`CrackingPlug.hold`). No call of that branch was captured. The same residence-time line feeds it: candidate.
- **Why a 458 K side was hot.** A side turns hot where its warm form's largest share reaches 1 % (`Reactions.HOT`). Candidate: the warm form (`Reactions.passage`, `volumeFlow`) reads the same residence time from the remnant flow. Not read.
- The fix ran headless (README, history): no `round deadline` hold through online tick 6928. Not seen in a client; the owner's stalled save was not replayed.
