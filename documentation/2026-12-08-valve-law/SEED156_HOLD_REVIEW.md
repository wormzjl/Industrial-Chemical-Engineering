# Seed 156 with a flow valve: hold diagnosis

Batch `2026-12-08-valve-law`. The owner approved this diagnosis on 2026-12-08 ("Yes, diagnose 156"). No fix is built. Labels: **measured** (the one replay's trace), **read** (code, file:line at `fb8b05187`), **candidate** (not proven).

## Summary

**1. Expected behaviour.** The world: a generator (3.487 bar, 353.5 K crude) feeds a junction at z=0 (node 2). Node 2 feeds a void and the LIQUID port of the lower tank (node 4, z=1, 1 m3). The tank's VAPOR port goes up through the flow valve (forward is down only) to junction node 3 (z=2). Node 3 has a 0.1 m line up to an empty upper tank (node 1, z=3).
- The mod's slack rule holds the lower tank at 101,325 Pa until its contents fill it. The crude flashes about 77 % of its volume at 1 atm, so the tank is full at 192 kg (0.227 m3 liquid, 0.773 m3 vapour; measured from solve #51 on). Liquid then keeps coming at 0.51 kg/s. The vapour is the crude's own light ends (2.2 kg/m3, about 62 g/mol), and as it is compressed it condenses into the liquid. So P4 rises to the lower of the bubble pressure of the tank's contents at 352 K (not computed) and the fill-stop pressure.
- The fill stops when P4 = P2 - 835 x 9.81 x 1 m. With no flow into the tank, the line laws measured at the hold (0.653 and 0.432 (kg/s)^2/bar) put node 2 at 2.50 bar with 0.80 kg/s from generator to void. The run without the valve gives 2.39 bar and 0.84 kg/s. So P4 settles at 2.31 to 2.42 bar.
- The valve is a check. Once P4 > P3 + rho3 g (1 m), with rho3 = 167 kg/m3 (node 3's two-phase crude, a 1,637 Pa column), it is shut and passes no pressure. Node 3 stays at about 1.026 bar. Its line into the empty tank needs P3 > 101,325 + 1,655 = 102,980 Pa, so it stays shut too, and the upper tank stays empty.
- End state: the valve is closed against about 1.3 bar and nothing moves above the lower tank. No hold.
- Where the mod's rules, not physics, set the answer: the slack bag at 1 atm; the one-way valve; the dry upper tank at a 101,325 Pa placeholder that takes what reaches it; node 3's crude (point 3a).
- Correction to the brief's estimate: P4 does not rise from 1.04 bar. It stays at 1 atm until the tank is full, and the vapour condenses rather than standing as a cushion.

**2. What the code did.** For 48 accepted steps it ran as above, with two differences:
- the valve stood VALVE_OPEN at exactly 0.0 law flow;
- node 3 was not sealed. The open valve's row (drop 0) pinned P3 to P4 less a 1 m column, and that column flipped between the tank's vapour (21.4 Pa) and node 3's bulk (1,520.6 Pa) from step to step, with no pattern in which one.

Once the tank was full and P4 had passed about 103.0 kPa, each attempt went through the same three stages:
- the solve with pipe 1 shut (the dry-end rule closes it at every solve start) converged on the vapour column, with P3 = P4 - 21.8 = 104,171.6 Pa;
- the interval solver's reopen test found pipe 1 driven into the dry tank (2,847 Pa against node 3's 1,655 Pa column) and refused the step;
- the solve with pipe 1 kept open failed.

That makes 20 refusals and 20 failures, from 4 s down to 7.6e-6 s, and then the hold. Every kept-open solve had the same pass pattern (table B): OPEN, then CLOSED, then OPEN, then a repeat (7 cycles), or a pass with a near-empty upper tank that failed first (13).

**3. Mechanism.**
- a. *read + measured*: the island's mint (`PassiveStepSolver.balanceStarts` 2468, `PassiveNetwork.mintJunctions` 120) left node 3 undriven (`placeholders[3]=true`). Its built inventory was not marked a placeholder, though: it was built on the generator's fluid with 0 mol. So it was sized with 27.1 mol (5.85 kg) of crude at 93.1 kPa and booked nowhere; no `MINT` record appears in any solve (measured, 0 of 74). This crude gives node 3 its 167 kg/m3 column. Since no flow ever passes node 3, its state and stock stay the generator's (the printed m=834.24 kg is the generator's state object restated, an intensive basis).
- b. *read*: `OneWayClosures.closeIllegalStarts` 210-213 closes pipe 1 at every solve start (dry upper tank, drive toward node 3; measured START1 `bc[1]=true`). That leaves node 3 a dead end behind the valve: the valve's flow is exactly 0, so `DeviceModes` 118 (`flow<-band`) can never fire. *measured*: law flow 0.0 in all 74 plain solves. Candidate A as written is out.
- c. *read*: the open row holds drop = 0, so at zero flow P3 = P4 - rho_col g (1 m). `StepEquations` 412-439 picks rho_col per pass from the two ends' columns. *measured*: the column code for pipe 4 is 1 (vapour, 2.22 kg/m3) or 0 (bulk), changing between steps, and P3 jumps 1,500 to 1,615 Pa with it.
- d. *measured*: from solve #55 on, the shut-line solve rests on the vapour column at P3 = P4 - 21.8. *read*: `OneWayClosures.reopenable` 71-109 counts node 3 as an open junction end (the valve is VALVE_OPEN). It finds a reverse drive of (101,325 - 104,171.6) + 1,655 = -1,192 Pa < -1 Pa, and `PassiveIntervalSolver` 380-385 refuses the step. This is candidate D: the boundary is pipe 1 into the dry upper tank.
- e. *measured*, kept-open solve:
  - The OPEN pass sends the tank's vapour up through the valve and on into the dry tank at -1.34 to -1.67 kg/s. That is a reverse flow, so the valve goes CLOSED (118).
  - In the CLOSED pass node 3 rests against the dry tank at 102,980.05 Pa (101,325 + its column). Its head, read on node 3's bulk column (code 0), is +428 to +442 Pa forward, so K1 (120-127) reopens it VALVE_OPEN.
  - The open pass after that uses the vapour column (code 1) again and reverses again.
  - Measured: the open passes use column 1 and the closed passes column 0. Both directions have drive, because the two columns differ by 1,600 Pa over the 1 m.
- f. *measured*: once something reaches the dry upper tank it is laid out non-dry (phase 32 to 3) and holds 4e-4 kg down to 1e-17 kg, at 10 to 494 K. The passes on it fail: line search 7, iteration limit 1, singular 5. Otherwise the third OPEN pass repeats a converged key, and `PassiveStepSolver` 657 throws the cycle (7).
  - Candidate B is out: no pass had node 3 sealed with both its lines closed. The singular Jacobians came with pipe 1 open and the upper tank near empty.
  - Candidate C applies to the column code only. Node 3's phase code stays 3, and the junction donor of pipe 1 changes only with the valve's mode.
- g. *read*: `PassiveIntervalSolver` 379 clears the reopened set at each new step size, so every halving reopens pipe 1 again. Refinement cannot help: P3 jumps to P4 - 21.8 at any dt (measured, 4 s to 7.6e-6 s).

**4. Does the batch's row remove it?** No (*read*, `VALVE_LAW_PLAN.md` sections 3 and 5; *candidate* until built).
- At y = 0 the row's flow branch is (yT - y)/yT = 1, so drop = 0: the same pressure pin as VALVE_OPEN, and steps b to d stand.
- CLOSED stays for a reverse flow, and the closed valve's reopening on head > 0.01 Pa stays (K1 only becomes the start rule). So the in-solve flip of step e stands too.

**5. Options for the owner** (none recommended; each needs a check before it is built):
- **O1, device stage (`DeviceModes.nextMode`):** decide a one-way valve at zero flow by its forward drive, read on its forward column (the first end's fluid), the same column for the open and the closed test:
  - OPEN with |flow| <= band and drive < -band goes CLOSED;
  - CLOSED reopens only at drive > +band.

  Removes: the pin through a shut check valve and the column mismatch of step e. It rests on the physics of a check valve, plus one modelling choice: a junction with every line closed keeps its own pressure. Whether such a node has a row is not checked (no pass reached it).
- **O2, closure stage (`OneWayClosures.reopenable`, `closeIllegalStarts`):** a junction end counts as open only if an open line may deliver into it. Node 3 is fed by nothing (the valve only takes from it), so pipe 1 would never be reopened. Removes the trigger. It rests on an assumption the physics does not force: a junction's own stock (here 5.85 kg) is ignored as a supply. P3 would keep following P4 (harmless here).
- **O3, column stage (`StepEquations` 439):** a one-way device stands in its allowed direction's donor column. This removes the step-to-step flip (1,600 Pa) and the open/closed mismatch. The reopen is only pushed back to P4 > about 104.6 kPa, and there is an 18 Pa window where the cycle could return (arithmetic). Partial on its own.
- **O4, compile stage (the mint, `mintJunctions`):** a junction the mint leaves undriven is a placeholder whatever it was built on, so node 3 holds the ambient and no crude. That would also enforce "filled when flow first reaches it, booked as `MINT`". It removes the 1,637 Pa column behind steps c and e. Whether that alone removes the hold is not shown.
- The row of section 4 can carry the one-way rule as a third branch (`min(y, loss - drive)` on the reverse side). That would make O1 part of the row and remove CLOSED for a reverse flow. It would need the same pressure row for a node left with no flowing line.

**6. Not sure of.**
- Which branch of `columnFromFirst` gives the flips: the code shows a flip at zero start flow, but the branch values were not traced.
- Whether a fully sealed junction has a pressure row (O1).
- The bubble pressure of the tank's contents at 352 K, and so the true final P4.
- Whether O4 alone, or O3 alone, removes the hold.
- Whether the compile mint of point 3a breaks the `MINT` rule or is the intended "kept guess" of `mintJunctions`: it is booked nowhere. Its owner should decide.
- The probe: commit `0b9b6fd6b` is the last commit that holds it (printing only, property `icheme.probe156`, passed by `JAVA_TOOL_OPTIONS`); `f770f2d92` reverts it.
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
