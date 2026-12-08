# Seed 156 with a flow valve: hold diagnosis

Batch `2026-12-08-valve-law`. The owner approved this diagnosis on 2026-12-08 ("Yes, diagnose 156"). No fix is built.

Labels:
- **measured**: the one replay's trace, `tmp/seed156/probe.txt` and `report.txt` in worktree `valve-law-seed156-5d1cc1` (not tracked; the seed may not be replayed again);
- **read**: code, file:line at `fb8b05187`;
- **inferred**: from measured numbers, not from code;
- **candidate**: not proven.

## Summary

**1. Expected behaviour.** The world: a generator (3.487 bar, 353.5 K crude) feeds a junction at z=0 (node 2). Node 2 feeds a void and the LIQUID port of the lower tank (node 4, z=1, 1 m3). The tank's VAPOR port goes up through the flow valve (forward is down only) to junction node 3 (z=2). Node 3 has a 0.1 m line up to an empty upper tank (node 1, z=3).
- The lower tank stays at 101,325 Pa until its contents fill it (*inferred*: P4 held 101,325.0 Pa from 150 to 824 mol; the slack rule was not read). The crude flashes most of its volume at 1 atm, so it is full at about 180 kg (177.7 to 181.9 kg, solve #51; 192 kg at the hold, 0.227 m3 liquid and 0.773 m3 vapour).
- Liquid keeps coming at 0.51 kg/s. The vapour is the crude's own light ends (2.2 kg/m3, about 62 g/mol) and condenses as it is compressed. P4 rises until the fill stops at P4 = P2 - 835 x 9.81 x 1 m.
- With no flow into the tank, node 2 is at 2.39 to 2.50 bar and 0.80 to 0.84 kg/s go from generator to void. This is a quadratic line law fitted on two states (*inferred*): the hold (0.653 and 0.432 (kg/s)^2/bar) and the end of the run without the valve. So the final P4 is 2.31 to 2.42 bar; the bubble pressure at 352 K (not computed) decides only whether vapour remains.
- The valve is a check. Node 3 holds 5.85 kg of two-phase crude (point 3a), a 1,637 Pa column. When P4 first leaves 101,325 Pa, node 3 stands at 99.8 to 101.3 kPa (its rest on either column). From then on the forward drive P3 + 1,637 - P4 is negative: the valve is shut and passes no pressure, and node 3 stays where it was. Its line into the empty tank would need P3 > 101,325 + 1,655 = 102,980 Pa, so the upper tank stays empty.
- End state: the valve is closed against about 1.3 bar and nothing moves above the lower tank. No hold.
- Where the mod's rules, not physics, set the answer: the slack tank at 1 atm; the one-way valve; the dry upper tank at a 101,325 Pa placeholder that takes what reaches it; node 3's crude.

**2. What the code did.** 52 steps were accepted as above (48 at 1 atm, 4 with P4 rising), with two differences:
- the valve stood VALVE_OPEN at exactly 0.0 law flow;
- node 3 was not sealed. The open valve's row (drop 0) pinned P3 to P4 less a 1 m column. The column changed between steps: the tank's vapour (21.4 Pa) or node 3's bulk (1,520.6 Pa).

Once P4 passed about 103.0 kPa, each attempt went through the same three stages:
- the solve with pipe 1 shut (closed at every solve start) converged on the vapour column, with P3 = P4 - 21.8 = 104,171.6 Pa;
- the interval solver's reopen test found pipe 1 driven into the dry tank (2,847 Pa against node 3's 1,655 Pa column) and refused the step;
- the solve with pipe 1 kept open failed.

That makes 20 refusals and 20 failures, from 4 s down to 7.6e-6 s, and then the hold. The failing solves went OPEN, CLOSED, OPEN, then a repeat (7 cycles), or failed first on a pass with a near-empty upper tank (13). Tables A and B have the detail.

**3. Mechanism.**
- a. *read + measured*: the island's mint (`PassiveStepSolver.balanceStarts` 2468, `PassiveNetwork.mintJunctions` 120) left node 3 undriven (`placeholders[3]=true`). Its built inventory, the generator's fluid with 0 mol, was not marked a placeholder, so it was sized with 27.1 mol (5.85 kg) of crude at 93.1 kPa. No `MINT` record appears in any step solve's boundaries (0 of 74); what the compile books was not read. No flow ever passes node 3, so its stock stays the generator's. The printed m=834.24 kg is the generator's state restated, an intensive basis.
- b. *read*: `OneWayClosures.closeIllegalStarts` 210-213 closes pipe 1 at every solve start, because the drive points out of the dry upper tank (measured: START1 `bc[1]=true`). Node 3 is then a dead end, the valve's flow is exactly 0, and `DeviceModes` 118 (`flow<-band`) cannot fire (measured: law flow 0.0 in all 74 plain solves). Candidate A as written is out.
- c. *read*: the open row's drop of 0 at zero flow sets P3 = P4 - rho g (1 m). The rho is picked per pass (`StepEquations` 412-439, `PassiveStepSolver.columnFromFirst` 1366-1371).
  - From a rest on the vapour column the rule always picks bulk. From a rest on bulk, the bulk drive is about 0: <= 0 picks vapour, > 0 picks bulk (start flow 0.0 >= 0).
  - *measured*: code 1 (vapour, 2.22 kg/m3) is always followed by 0, and 0 by either; P3 jumps 1,500 to 1,615 Pa with it. That the sign is roundoff is a *candidate*.
- d. *measured*: from solve #55 on, the shut-line solve rests on the vapour column. *read*: `OneWayClosures.reopenable` 71-109 counts node 3 as an open junction end (the valve is VALVE_OPEN). It finds a reverse drive of (101,325 - 104,171.6) + 1,655 = -1,192 Pa < -1 Pa, and `PassiveIntervalSolver` 380-385 refuses the step. This is candidate D: the boundary is pipe 1 into the dry upper tank.
- e. *measured*, kept-open solve:
  - The OPEN pass (column 1) sends the tank's vapour up the valve and into the dry tank at -1.34 to -1.67 kg/s, so the valve goes CLOSED (118). In the CLOSED pass (column 0) node 3 rests on the dry tank at 102,980.05 Pa, and the valve's head, +428 to +442 Pa forward, makes K1 (120-127) reopen it. On these two columns both directions have drive.
- f. *measured*: whatever reaches the dry tank is laid out (phase 32 to 3), from 0.19 kg down to 7e-18 kg at 10 to 494 K. The passes on it fail (line search 7, iteration limit 1, singular 5), or the third OPEN pass repeats a converged key and `PassiveStepSolver` 657 throws the cycle (7). Candidate B is out (no pass had node 3 sealed). Candidate C applies to the column code only (node 3's phase code stays 3).
- g. *read*: `PassiveIntervalSolver` 379 clears the reopened set at each new step size. P3 jumps to P4 - 21.8 at any dt (measured, 4 s to 7.6e-6 s), so refinement cannot help.

**4. Does the batch's row remove it?** No (*read*, `VALVE_LAW_PLAN.md` sections 3 and 5; *candidate* until built).
- At y = 0 the row's flow branch is 1, so drop = 0: the same pin as VALVE_OPEN (b to d).
- CLOSED for a reverse flow and the reopening on head > 0.01 Pa both stay (e).

**5. Options for the owner** (none recommended):
- **O1, start active set (`relieveSealedPockets`, D58):**
  - D58 closes a running mover whose side is sealed; O1 extends it to a one-way flow valve. Node 3 is sealed once pipe 1 is boundary-closed, so the valve starts CLOSED, and node 3 keeps its pressure by the existing row (*read*: `StepEquations` 374-388, "A junction no open connection reaches keeps the pressure it had").
  - With no open line, node 3 is no reopen end, and K1 stays shut once P3 + 1,637 < P4. Removes the pin (b, c). Rests on the valve's one-way rule. K1 may still reopen it while the forward drive is > 0 (before P4 rises). Not proven.
- **O2, closures (`OneWayClosures.reopenable` and `closeIllegalStarts`):** a run whose junction end no open line can feed (node 3: the valve only takes from it) is neither reopened nor left open at a start. Both are needed: accepted, step #55 commits P3 = 104,589 Pa, and the dry rule alone would leave pipe 1 open at the next start. Rests on an assumption the physics does not force: the junction's 5.85 kg is ignored as a supply. P3 would keep following P4.
- **O3, columns (`StepEquations` 439):** a one-way device stands in its allowed direction's donor column. Removes the flips and the mismatch in e. It only moves the reopen to P4 > about 104.6 kPa, with an 18 Pa window where e can return (arithmetic). Partial alone.
- **O4, compile (`mintJunctions`):** a junction the mint leaves undriven is a placeholder whatever it was built on, so node 3 holds the ambient. This removes the 1,637 Pa column behind c and e, and matches "filled when flow first reaches it, booked as `MINT`". Whether it alone removes the hold is not shown.
- In the row: a third branch for the reverse side (`min(y, loss - drive)`) makes the one-way rule part of the row and removes CLOSED for a reverse flow. A node left in no flowing line keeps its pressure by the row read in O1.

**6. Not sure of.**
- The bubble pressure at 352 K, and so whether vapour remains.
- Whether O1, O3 or O4 alone removes the hold; no option was built or run.
- Whether the compile mint of 3a is the intended "kept guess" of `mintJunctions` or a breach of the `MINT` rule. Its owner should decide.
- The slack-tank rule, inferred, not read.
- The probe: commit `0b9b6fd6b` is the last commit that holds it (printing only, `icheme.probe156`, passed by `JAVA_TOOL_OPTIONS`); `f770f2d92` reverts it.
- The replay changed nothing: its HELD line and STATE block match the stored report line for line, and only the counters line was added.

## A. The failing interval (committed tick 2761, measured)

| Attempt | Step (s) | Pipe 1 shut: result | P3 end (Pa) | Pipe 1 kept open: result |
|---|---|---|---|---|
| 0-1 | 4 | converged, reopen [1] | 104,589.3 | line search stalled, pass 0 |
| 2-9 | 2 to 0.25 | converged, reopen [1] | 104,381 to 104,198 | line search x3 (pass 0), iteration limit (pass 0) |
| 10-11 | 0.125 | converged, reopen [1] | 104,184.7 | line search, pass 3 |
| 12-19, 22-23 | 0.0625 to 0.002 | converged, reopen [1] | 104,178 to 104,172 | singular, pass 5 or 4 (x5) |
| 20-21, 26-27 | 0.0039, 0.0005 | converged, reopen [1] | 104,172 | line search, pass 5 or 4 |
| 24-25, 28-39 | 0.001 to 7.6e-6 | converged, reopen [1] | 104,171.6 | cycle: pass 4 repeats pass 2 (x7) |

The committed start of every attempt: P3 = 102,556.6, P4 = 104,193.4 Pa, the tank 890.9 mol. The 20 kept-open failures are consecutive, so refinement was exhausted, and `JunctionCrystals.settle` found nothing to settle, so the island held.

## B. One kept-open solve (#80, dt 0.98 ms, measured)

| Pass | Valve | Upper tank | Column of pipe 4 | Result |
|---|---|---|---|---|
| 0 | OPEN | dry | 1 (vapour) | converged: valve -1.67 kg/s, pipe 1 -1.67 kg/s into the dry tank, so the valve goes CLOSED |
| 1 | CLOSED | dry | 0 (bulk) | converged: P3 102,980.05, valve head +441.6 Pa, so the valve goes OPEN |
| 2 | OPEN | laid out (phase 3) | 1 | converged as pass 0, so CLOSED |
| 3 | CLOSED | phase 3, 7e-18 kg | 0 | converged as pass 1, so OPEN |
| 4 | OPEN | phase 3 | 1 | key repeats pass 2 (converged): "Phase/device active-set cycle" |

## C. Before the hold (measured)

| Solves | P4 (Pa) | Tank (mol) | P4 - P3 (Pa) |
|---|---|---|---|
| #3 to #50 | 101,325.0 | 150 to 804 | 21.4 or 1,520.6, column 1 or 0 |
| #51 to #54 | 102,056 to 104,193 | 824 to 891 | 1,549.7, 21.6, 1,602.0, 1,636.7 |
| #55 (fails) | 104,611 | 891 | 21.8, reopen |
