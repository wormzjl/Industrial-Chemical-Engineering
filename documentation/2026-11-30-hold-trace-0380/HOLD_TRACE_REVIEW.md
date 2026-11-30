# Hold trace on 0.38.0: the pump-request test, cold 6, cold 431

Plan: [HOLD_TRACE_PLAN.md](HOLD_TRACE_PLAN.md). Trace only; nothing is fixed, and no gate, bound or list changed. Head is `30494c5ef`. The baseline is release 0.37.3 (`abf489f7b`) in the scratch worktree `.claude/worktrees/hold-trace-0373-scratch` under the main checkout; it is kept, with a clean tree, and its runs are in its `tmp/hold-trace/`. The head runs are in this worktree's `tmp/hold-trace/`. Probe: `tools/drum-hold-replay/trace/hold-trace-0380-probe.diff` (`64a9e94b3`) with `ScratchSharedSourceTraceTest.java.txt`. `src/` was clean at every commit. Runs: A 2, B 2, C 1, each alone. Labels: measured (M), read (R), computed (C), candidate.

## Summary

**A. `SharedSourceDepletionQualificationTest.excessivePumpRequest…`** (runs A1 head, A2 0.37.3)
- Expected (C): the source is a bag (`rigid=false`, ambient 101.325 kPa, D54): 0.103 mol of N2 in 0.001 m3 at 300 kPa. Drawn taut to 101.3 kPa (34-46 % left, 257 K adiabatic), then slack and collapsed at 101.3 kPa (ratio 1.005 needed, 3 allowed): empty in about 0.21 s. The 11-21 % left of the plan holds only for a rigid tank.
- Did (M):
  - The 1 s step stalls; the run-dry test (`PassiveStepSolver.java:683`, `StepEquations.java:695`) empties the source and is refused on a change of 0.662.
  - The 0.5 s step shows the same 0.662 and is accepted as `be-jump` (`PassiveIntervalSolver.java:381`).
  - The source ends empty: inventory 0 mol, state the ambient's 40.886 mol (`PassiveNetwork.java:231`). The receiver gains all 0.10307 mol; the ambient's 101.3 J is booked.
  - The check at `SharedSourceDepletionQualificationTest.java:314` compares state and inventory, and fails.
- Since when (M, tables side by side): 0.37.3 empties the source alike. It then reads the empty source's ambient 1.1454 kg as its mass (change 1.273 at every size) and halves to the attempt cap: "Interval substep limit", so the test passed through its refusal branch. `e5a2a3779` (0.38.0, `stateChange`, `PassiveIntervalSolver.java:603`) reads that mass as 0 (change 4.9e-14), and the interval completes (commit R, term M).
- Options:
  - **(b), proposed:** the emptying is intended; the check skips an empty vessel, or asserts inventory 0 and state the ambient.
  - **(a):** the rig is built rigid (11-21 % left, suction at or above 33.9 kPa).
  - A candidate, not run: the run-dry test does not read the mover's rise limit (it matters for a rigid gas tank).

**B. Cold 6** (runs B1 head, B2 0.37.3)
- Did (M):
  - 100 attempts, 0.2 s down to 2.4e-17 s; 31 accepted, 65 stalls.
  - From the fifth failed solve on, the largest row is junction 1's (id 5) `equilibrium#2`: −0.0176 at 3.4 ms, then −1.000e-9 for every dt from 1e-14 s to 2.4e-17 s.
  - Junction 1 holds LNG at 118.9 K and 133 kPa, with 3.94e-5 m3 of liquid in 0.363 m3.
- Row and floor (M), refuting the rounding hypothesis:
  - The floor is about 2e-15 (one-ulp column moves at most 2.2e-15; re-evaluation 0).
  - Along the fresh Newton direction the Jacobian predicts +1.0e-9; the residual moves −2.1e-11 at a = 1e-2 and −2.5e-14 at a = 1e-4 (true slope about −2.3e-10, C).
  - The direction is junction 1's phase-ratio unknowns; smallest pivot 3.6e-8 against about 3e-3.
  - The stall is a Jacobian row disagreeing with the residual along a near-singular direction.
- What 0.38.0 changed (M; corrected 2026-11-30, see HOLD_FIXES_REVIEW.md step 2a):
  - Both codes accept the same first 0.1 s step (state change 0.0038714513657918 on both), which fills tank 4 with 3.484 kg. Tank 4 is then the same on both codes to 12 digits.
  - What differs after that step is junctions 0 and 1: minted LNG gas (1.0 kg each) on 0.37.3, still the ambient N2 (1.1454 kg, 298 K) on head. 0.37.3 completes the interval (10 accepted, 7 refused).
- Same form: cold 101 and 803 (pass 0, 1.598e-9 and 1.530e-9). Their rows are not known, so one mechanism is not stated.
- Options:
  - **(1), proposed:** make junction 1's equilibrium rows' Jacobian agree with the residual. One locating run (per-column central difference at the stall) first.
  - **(2):** accept a stall within k·1e-9 (k = 2 passes cold 6, 101 and 803; it hides real stalls up to 2e-9).
  - **(3):** trace why junctions 0 and 1 stay at the ambient while flow passes them (candidates `eee0b6fcf`, `cbae6c358`, `31f6d90e2`).

**C. Cold 431** (run C1 head; no baseline run)
- Did (M):
  - Alone on one thread: no wall deadline. Island 42 instead holds at 9,785 on an E-class line-search stall (residual 1.72, pass 1, 0 of 23 attempts accepted).
  - The item stops there, as the brief says.
  - The lane's two hold ticks, 2,685 and 4,985, are where this run's two heaviest intervals start: 493 and 629 Newton solves, against 115-219 in the four before 2,685.
  - Both intervals are full of solid deposition: 7 and 6 transitions inside a step, deposition blocks on 9 pipes, and 20 and 30 state-change refusals.
- Why the tick moves (R): the slice cadence follows wall time (`IslandClock.java:116`, from `IslandCoordinator.java:918`): ×1.25 after three intervals at or over the 2.25 s soft budget, ×0.9 after ten under 0.56 s. The trajectory, and the interval that meets 3 s, follow the machine's load.
- Options: (1) adapt the cadence on counters, not wall time; (2) trace the 2,685 interval per attempt; (3) trace the 9,785 hold.

**Not known:** the wrong Jacobian term (B; located in HOLD_FIXES_REVIEW.md step 2b); the rows of cold 101 and 803; the wall times of C's intervals (not measured).
**Listed only (lane review):** cold 72, 226, 473, 514; coking 397, 707.

## Item A: the pump-request test

| Seed (class, seeds) | Expected | What the code did | Fix form chosen |
|---|---|---|---|
| `excessivePumpRequest…` (test, 1 method; passed 2026-11-24 and on 0.37.3) | A bag of 0.001 m3 holding 0.103 mol of N2 at 300 kPa and 350 K, under a compressor of 0.01 m3/s and ratio 3, into 1 m3 at 101.3 kPa: drawn taut to 101.3 kPa (34-46 % left), then slack and collapsed at 101.3 kPa (ratio 1.005 needed): empty in about 0.21 s (C) | A1 (head, M): 1 s step: run-dry pass, change 0.662, refused. 0.5 s step: change 0.662, `be-jump`, source empty, receiver +0.10307 mol. Then two quiet 0.25 s steps; accepted 3, refused 1. The check at line 314 compares the ambient's 40.886 mol with an inventory of 0. A2 (0.37.3, M): the same 0.5 s emptying, then change 1.273 (the ambient's 1.1454 kg as mass) at every size, 1,014 accepted and 10 refused, steps down to 1.1e-308 s; "Interval substep limit", the refusal branch passes | Not chosen (owner): (b) the test skips an empty vessel, proposed; (a) a rigid rig |

Step table, head (A1, M):

| Attempt | Step s | Verdict | Change | Source at end | Compressor |
|---|---|---|---|---|---|
| 0 | 1.0 | refused (be-state) | 0.662 (pressure) | empty; P 101,325 Pa | 0.00289 kg/s, law |
| 1 | 0.5 | accepted (be-jump) | 0.662 | empty | 0.00577 kg/s, law |
| 2 | 0.25 | accepted | 4.9e-14 | empty | 0, closed |
| 3 | 0.25 | accepted | 0 | empty | 0, closed |

On 0.37.3 (A2, M): attempts 0 and 1 are the same, with change 1.269 (the mass term with the ambient's 1.14535 kg). From attempt 2 on: change 1.27261 at every size, refused and `be-jump` in turn, down to 1.1e-308 s. 1,024 attempts, 0.667 s of 1 s advanced.

## Item B: cold 6

| Seed (class, seeds) | Expected | What the code did | Fix form chosen |
|---|---|---|---|
| Cold 6 (E5, 1; also 101 and 803 in the same form) | LNG from the generator (163.9 K, 5.56 MPa) reaches tank 4 at about 1.05 MPa through junction 5. Junction 1 takes what reaches it; tanks 4 and 7 fill. Every step from 0.2 s down has a root | B1 (head, M): junction 1's `equilibrium#2` stays at −1.000e-9 for dt from 1e-14 s to 2.4e-17 s. Rounding floor about 2e-15; the Jacobian predicts +1.0e-9 along its direction, the residual moves −2.1e-11 at a = 1e-2; smallest pivot 3.6e-8. 100 attempts, 31 accepted, 65 stalls, then held. B2 (0.37.3, M): junctions 0 and 1 minted with LNG gas at 2,021, tank 4 holding 3.48 kg; the interval completes with 10 accepted and 7 refused | Not chosen (owner): (1) the row's Jacobian, proposed, one locating run first; (2) a stall tolerance k·1e-9; (3) trace tank 4's earlier fill |

Island 39 at the start of the first failed solve (M). Correction of 2026-11-30: these are not the same point. On 0.37.3 that solve is attempt 3, after an accepted 0.1 s step; on head it is attempt 0, the interval's start. At the same point (the start of attempt 3, after the same accepted 0.1 s step), head's tank 4 holds the same 3.4843062292126 kg and 193.57545830378 mol, while its junctions 0 and 1 are still at the ambient. The table as first written:

| Node | 0.37.3 | 0.38.0 head |
|---|---|---|
| junction 0 (id 1) | 1.0 kg LNG gas, 164.5 K, 2.62 mol held | ambient N2, 1.1454 kg, 298 K, 1.61 mol held |
| junction 1 (id 5) | 1.0 kg LNG gas, 168.4 K, 10.47 mol held | ambient N2, 1.1454 kg, 6.42 mol held |
| tank 4 (id 23) | 3.484 kg, 193.6 mol, 116.7 K, liquid 0.00447 m3 | empty (ambient state) |
| tank 7 (id 30) | empty | empty |
| junctions 3, 5, 6, 8 | LNG, 1.12 to 5.56 MPa | the same to 4 digits |

The last failed solve on head (B1, M): history 1.645e-7, 4.11e-8, 2.33e-8, ... 1.666e-9, 1.177e-9, 1.020e-9, then 1.000e-9 at line-search steps 0.031, 0.0039, 6.1e-5, 1.2e-7, 6e-8 (24 backtracks, exhausted). The largest direction components are junction 1's ratio unknowns c2, c1, c0 (−8.0e-4, −5.2e-4, −4.5e-4), then pipe 3's flow (−3.1e-6).

## Item C: cold 431

| Seed (class, seeds) | Expected | What the code did | Fix form chosen |
|---|---|---|---|
| Cold 431 (F, 1; held at committed 2,685 in the 0.38.0 lane and alone, 4,985 in the full lane) | Each interval of island 42 inside the 3 s budget; the same trajectory whatever the load | C1 (head, alone, one thread, M): no wall deadline. A hold at 9,785 instead, E-class: a line-search stall at residual 1.72, pass 1, 0 of 23 attempts accepted. The lane's two hold ticks are where this run's two heaviest intervals start. The slice cadence follows wall time (R) | Not chosen (owner): (1) cadence on counters; (2) trace the 2,685 interval; (3) trace the 9,785 hold |

Island 42 around the holds (C1, M; intervals of 100 ticks):

| Interval | Newton solves | Iterations | Backtracks | Attempts (accepted) | Passes |
|---|---|---|---|---|---|
| 2,485–2,585 | 174 | 1,505 | 1,874 | 38 (20) | 96 |
| 2,585–2,685 | 219 | 2,164 | 3,024 | 87 (63) | 152 |
| **2,685–2,785** | **493** | **5,166** | **12,085** | **97 (54)** | **283** |
| 2,785–2,885 | 153 | 1,443 | 2,942 | 31 (19) | 85 |
| 4,885–4,985 | 244 | 2,351 | 3,340 | 83 (61) | 158 |
| **4,985–5,085** | **629** | **6,262** | **13,724** | **181 (131)** | **391** |
| 5,085–5,185 | 487 | 4,758 | 7,836 | 102 (62) | 265 |
| 9,785–9,885 (held) | 153 | 2,152 | 10,040 | 23 (0) | 99 |
