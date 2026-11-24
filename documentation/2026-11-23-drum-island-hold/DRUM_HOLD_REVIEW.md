# Drum island hold: review

2026-11-23. Subject: the owner's world (column test world, 0.37.0 with the cracking fixes of `56ac71fe0`), after an air cooler, a drum, a flare and a floating-roof tank were built on the plant's gas outlet: island 1489 `HELD: Substep refinement exhausted: Phase/device active-set cycle`, then `HELD: round deadline` on 1490, 1492, 1494 and five times on 1496 at committed tick 13 156.

Labels: **measured** (counted in a run), **read** (in the code), **candidate** (not checked).

Method: the review server (`runReviewWorldServer`, wall budget 2 s; the client's is 3 s) on a copy of the owner's save, with a scratch GameTest that logs the island's publications and scratch per-thread counters in the worker (`tmp/drum-hold/`, not in the tree). Five runs; the hold sequence is the same in runs 2 to 5.

## Expected

- The line is a gas stream at 329.68 K and 1.122 bar into an air cooler (ambient 298.15 K), a drum, a vent. It is a first fill, not a line near rest as this review first said (corrected 2026-11-23, section "A1 and A2 diagnosed"): 8.08 kg/s enter an empty drum. The streams themselves move slowly (the cooler's inlet by 1e-7 K and 0.06 Pa in 4 ms), so a 20 s slice of such a line is a few steps.
- A vessel that holds 0.1 g of gas with 2.0e-24 kg of a cut marked cracked turns that into products; both progress tags (`cracked`, `cracked_paid`) end at exactly 0.

## What the code did

Island 1496 (10 nodes, 9 pipes), from the save, **measured**:

| Attempt | Slice | End | Step attempts (accepted) | Flashes on the worker | Of them, the cooler's curve |
|---|---|---|---|---|---|
| 1 | 100 ticks, 20 s | cut at the budget | 20 (5) | 586 | 370 (10 curves) |
| 2 | 50 ticks, 10 s | cut at the budget | 36 (13) | 1041 | 666 (18 curves) |
| 3 | 25 ticks, 5 s | accepted, `FULL; venting 3.64e-06 kg/s` | 36 (19) | 1332 | 851 (23 curves) |
| 4 and every later one | 50, 25, 12, 6, 3, 1 ticks | `HELD: tag amounts: must be finite and not negative, got -4.304788882405838E-41`, in 1 to 6 ms | 0 | 3 | 0 |

The counts are run 5's. Where the budget cuts an attempt they differ a little from run to run (run 3: 17 (4) and 30 (10) step attempts); attempt 3 and the holds after it are the same in every run.

### A. The slice costs more than its budget

1. **Measured.** The only heat curve sampled is the air cooler's inlet end (`AirCooled`, 288.15 K to 339.68 K): 37 flashes a curve, one curve per accepted substep and more at the start seeds. 64 % of the worker's flashes in attempt 3.
2. **Read.** `PassiveStepSolver.sideCurve` keeps a curve only while the node's state is the same object (`keeps`: `old.start()==start`). Every accepted substep makes a new state, so a stream that moved in its seventh digit is sampled again. A retry starts on a fresh `RetainedSolver` and samples all of it again.
3. **Measured.** The 5 s slice took 19 accepted substeps (0.26 s each) and 17 rejected: 12 `Newton line search stalled`, 3 `Newton iteration limit`, 1 `Matrix values must be finite`, 1 `Singular Newton Jacobian`; 182 Newton solves, 1672 iterations. The island's first hold in the client was the same family (`Phase/device active-set cycle`). Diagnosed in the section "A1 and A2 diagnosed".

### B. A hold that never clears

1. **Measured.** At the start of attempt 4, `SoluteExchange.crack` runs on vessel 1463 (gas only, 1.01e-4 kg, 325.5 K, 1.026 bar): carrier 9 holds 2.19e-11 kg with `cracked` 2.042095429913155e-24 kg and `cracked_paid` 1.4788430953693964e-27 kg. With no liquid, any cracked mass above 0 is due.
2. **Measured.** `CrackingPlan.apply` returns `cracked` 0 and `cracked_paid` −4.304788882405838e-41. `TagSet.of` refuses a negative amount; the exception is the island's hold.
3. **Read.** `apply` line 222: `tags[paid][c] = kg[paid][c] - (x - xu)` with `x = cracked + paid` and `xu = cracked`. The sum rounds on the larger term's grid (3.7e-40 at 2e-24), so `x − xu` is not `paid`.
4. **Measured.** The vessel's state does not change between retries, so every retry fails the same way: 67 such holds in the 45 s of run 2, the wait doubling to 6400 ticks.
5. **Candidate.** The hold `tag amounts … -2.58e-26` of the earlier headless off-gas rig (0.37.0) is the same line at larger amounts.

## Proposals (none built)

- **B, a fix in its stage.** `apply` splits the cracked mass into its two parts without the difference: where all of `cracked + paid` cracks, both tags end at exactly 0; where the carrier's mass limits it, the paid part is `min(paid, x − xu)`. The mass that cracks and the products are unchanged. **Read, same pattern, not hit:** line 216, `held − removed`, where the yields sum to 1 only to roundoff; the last product takes the remainder. Test: the vessel's numbers above, inline.
- **A2, the curve (owner's choice; the effect in numbers is not computed yet).** (a) keep an end's curve across substeps while its stream is the same within a tolerance on pressure and composition; (b) sample once a slice, at the slice's first state, as a coupled exchanger side reads its partner. Either removes about two thirds of this island's flashes.
- **A1, the stalls.** Needs its own diagnosis on this island (the scratch replay reproduces it): 17 of 36 attempts rejected. Done: section "A1 and A2 diagnosed".

## Not explained

- In the client the island's id changed at each of the first four holds, 3.1 s apart, with the committed tick 8 further each time. Not reproduced: the save holds only island 1496.
- In the client five attempts on 1496 missed the 3 s budget; headless the 25-tick slice passes in under 2 s.

## Cracking at 325 K (owner, 2026-11-23: "at this temperature cracking shouldn't be even considered")

Expected: none. By the records' own constants the cuts crack at about 9e-22 per second at 325.5 K (1.6e-16 of the rate at 613 K) and ethane dehydrogenates at about 8e-31 per second.

- **Read.** The cuts' law is not considered there: `thermal_cracking.json` has `minimum_kelvin` 613, and `Reactions.cracking` (vessels) and `Reactions.side` (heat sides, the hotter end) test it (`inside`).
- **Read.** What ran in the vessel is not the law but the exchange that turns progress already made (`cracked`, `cracked_paid`, carried on the cut) into products. `SoluteExchange.crackingDue` has no temperature test, and with no liquid any amount above 0 is due: here 2.0e-24 kg, 9e-14 of the 2.2e-11 kg of cut 9 in the gas (**measured**). **Candidate:** the progress was made in the hot section and came over with the gas; not traced.
- **Read.** The light compounds' gas steps have no floor: their records' window is `{}`, and `Reactions.gasPassage` runs on every heat side with no temperature test. A side turns hot on a conversion `1 − exp(−k τ)` of 1 %, so a residence time of 1.6e22 s turned a 458 K side hot. This is the cause left open in `2026-11-23-cracking-still-pipe` (the 458 K side).

Proposals (none built):

- **Floor for the gas steps.** The light gas steps take the cuts' floor, 613 K, on the hotter end (their records' `minimum_kelvin`, tested where the cuts' is). Effect: at 613 K ethane's constant is 2.7e-10 per second, a conversion of 1.6e-8 in a minute; everything dropped is below that.
- **The exchange's flag.** A vessel's cracking part is due above `CrackingPlan.FLAG` (1e-3) of the vessel's whole mass, not above 0 where it has no liquid. Progress below the flag stays on its cut and moves on with it; nothing is lost. Effect: this vessel (1.0e-4 kg) would convert from 1e-7 kg of progress, not from 2e-24 kg. A temperature floor does not fit the exchange: progress made hot must still become products where it collects cold (a tank).
- **B stays needed**: the same line runs in a hot vessel.

## Built 2026-11-23 (owner: "Build all three")

| Fix | Where | What |
|---|---|---|
| B | `CrackingPlan.apply` | The cracked mass's two parts are never a difference of their sum: where all of `cracked + cracked_paid` cracks, both tags end at exactly 0; where the carrier's mass limits it, `cracked` first and `min(paid, x − x_u)` of the rest. A bound tag's parts that exceed the carrier's amount by roundoff are taken back from the last product that carries it. |
| The exchange's flag | `SoluteExchange.crackingDue` | Due above `FLAG` (1e-3) of the liquid's mass as before, and of the vessel's whole fluid's where it holds no liquid (in place of "above 0"). |
| The gas steps' floor | `Reactions.gasPassage` | 0 where the hotter end is below the cracking record's `minimum_kelvin` (613 K), the test `side` makes for the cuts. No record changes: the floor is the cracking record's one number. |
| C, found by the replay of the three | `SoluteExchange.settles` | An account below its compound's roundoff (`n + a == n`) settles nothing and stays an account. |

**C, measured.** With the first three built, the replay passed the slice at 13 181 and then held for good on `Tag transport: a SOLUTE boundary at 1463 on a model without a speciation plan`. In vessel 1463 four accounts (ethane, propane, n-butane, isobutane; 1e-22 to 1e-20 mol) stand on 1.5e-4 to 3.7e-4 mol of their compounds: the settlement's sum is the compound's amount, so the exchange's transfer moved no compound. **Read:** the tag pass reads a settlement by the compound the transfer moved (`TagTransport.Pass.account`, `moles[k] == 0`), found none, and took the transfer for a speciation exchange. Before the fix the exchange also set such an account to 0 while its compound did not change. The three readers of `settles` (the exchange, its pending test, the tag pass) agree by the one expression.

The floor was written in the proposal as the gas steps' records' own `minimum_kelvin`; it is built on the cracking record's, so no reaction record and no revision changes.

Tests (all pass; `testClasses` compiles):

- New: `CrackingExchangeTest.aTraceOfCrackedInAGasSpaceIsNotDue`, `.aCarrierThatCracksWholeLeavesBothProgressTagsAtZero` (the vessel's amounts), `LightCrackingEngineTest.aSideBelowTheCutsFloorHasNoGasShareAtAnyResidenceTime` (458.5 K: warm; 620 K: hot; both at 1.6e22 s), `AccountExchangeTest.anAccountBelowItsCompoundsRoundoffStaysAnAccount` (the vessel's amounts).
- Run: `CrackingExchangeTest` (6), `LightCrackingEngineTest` (7), `PassageCrackingSitesTest` (4), `PassageCrackingTest` (2), `CrackingEngineTest` (4), `TagTransportTest` (42), `HotCoilTest` (3), `ReactionsTest` (16), `CertifiedReactionsTest` (18), `DecokeEngineTest` (5), `HeatSideCokingTest` (8), `BottomSiteTest` (7), `LightCrackingTest` (8), `AccountExchangeTest` (9), `StagnantJunctionTest` (2).
- References: in the classes the last lane printed, no line moved but the exact slopes' (the cracking batch's table). `BottomSiteTest` and `LightCrackingTest` have no line of that lane to compare. `affected.mjs select` names 599 of 651 classes for the branch: the final lane, not run.

The replay on the four fixes (run 8, 45 s, the same copy of the save), **measured**: island 1496 commits from tick 13 156 to rest (`STEADY: no flow`) and on to tick 310 597, with no hold that repeats. On the way: 6 `round deadline` holds and 1 `Phase/device active-set cycle` (slices of 100, 50, 25 and 12 ticks between ticks 13 156 and 13 568), each passed by a shorter slice. That is A1 and A2, not built.

The island vents 1.8 to 10.6 kg/s between ticks 13 231 and 13 562 before it comes to rest. **Candidate:** the flare, which must pass the 8.08 kg/s that enter the drum once the drum stands at its 2 bar set point; why the island then rests is not checked.

## A1 and A2 diagnosed 2026-11-23 (owner: "Diagnose them")

Method: runs 9 to 11 of the replay with scratch prints in the worker (the island's graph, every step attempt with its flows and the states of five nodes, the largest residual rows of a failed Newton, the column choice of the drain line). The probes are out of the tree (`tmp/drum-hold/probes-a1.diff`).

### The island (measured, the graph at tick 13 156)

```
column port 1378 (2.5 bar, 332 K, 16.16 kg/s)
  -> valve -> junction 62 -+-> old sink 63 (8.08 kg/s)
                           +-> air cooler 1408 -> drum 1435 (closed, empty, y -58)
                                   drum VAPOR  -> flare 1437 (valve, 2 bar, closed)
                                   drum LIQUID -> 2 m down, 247 L line -> valve -> tank 1463 LIQUID (floating roof, empty, y -60)
```

8.08 kg/s reach the drum at 309.6 K with 0.57 % of condensate (0.046 kg/s).

### Expected

A closed drum that takes 8 kg/s of gas rises to the flare's 2 bar in seconds, and its condensate runs down the 2 m leg into the tank at 0.046 kg/s. The tank's roof stands at the atmosphere, so nothing comes back.

### What the code did

1. **Measured.** The first substep, 4 s, is accepted: the drum holds 32.3 kg at 101 325 Pa in a bag of 14.4 m³ (the first fill of a closed vessel, decision D54), with 0.18 kg of liquid.
2. **Measured.** From t = 4 s every attempt from 8 s down to 8 ms is rejected (line search stalled, singular Jacobian, non-finite matrix, iteration limit; the largest residual rows are the tank's and the drain line's junction's). Steps of 2 to 4 ms are accepted, and in them the drain line's flow alternates: +1.80, −3.60, +1.79, −2.69 kg/s. That is 7.0 g into the tank in one step and all of it back in the next. The tank is empty after every second step.
3. **Measured.** The pressure difference across the tank's valve at a pass's start is +93 Pa while the tank is empty and −1196 Pa once it holds the 7 g: the tank's end reads 101 325 Pa empty and 102 614.9 Pa holding anything.
4. **Read.** An open vessel's surface stands at the atmosphere of its fill height (`PassiveNetwork.Reservoir`, chimney decision C1 B; `PhaseLayout.atmosphere`: 101 325 − 11.62 Pa a block above y 63). The tank's fill height is y −48: 102 614.9 Pa, to the digit. An empty vessel has no such state: it shows `NetworkReduction.ambient`, 101 325 Pa at any height (`PassiveNetwork.emptyVessel`, decision D54). A closed vessel's slack bag stands at 101 325 Pa at any height (`PhaseLayout.wallRow`).
5. **The mechanism (measured and read).** In a world at y −60 the tank's roof stands 1290 Pa above the filling drum. Into the empty tank the line is driven forward by 94 Pa; the first gram in the tank states the roof's pressure, and the same line is driven back by 1196 Pa until the tank is empty again. Neither layout is consistent over a step longer than a few ms, so the pass alternates (`Phase/device active-set cycle`) or the Newton stalls on the jump, and the slice misses its deadline.
6. **Measured.** Each round trip turns 6.8 g of the drum's liquid into vapour in the line's junction (a 1 kg buffer that starts at the port's 332 K; it cools 3.4 K a round trip).
7. **Read.** The drain leg's column is not a liquid leg: by decision D34 (`PortStreams.columnDensity`) 0.18 kg of liquid in a 247 L line is 2.9 kg/m³, a head of 57 Pa. A head of 1290 Pa needs about 16 kg of condensate, six minutes of it.
8. **Not read.** Which rule closes the tank's line once the tank holds 1.0e-4 kg of gas; after it the steps grow to 0.45 s. All 7 holds of run 8 lie between ticks 13 156 and 13 568.

At sea level the jump is 0 at a fill height of y 63 and has the other sign above it, so worlds near y 63 do not show the hold; the test world's floor is y −60.

### A2 in numbers (measured, run 5)

| Slice | Flashes | The cooler's curves | Flashes with one curve a slice |
|---|---|---|---|
| 20 s | 586 | 10 (370) | 253 (−57 %) |
| 10 s | 1041 | 18 (666) | 412 (−60 %) |
| 5 s | 1332 | 23 (851) | 518 (−61 %) |

The curve count follows the accepted substeps, and A1 makes most of them. Over 4 s of the fill the cooler's inlet moves 343 Pa (0.3 %) and 0.004 K: a curve kept for a slice is off by that much. **Estimate, not computed in the model:** below 0.5 % of the cooler's duty (about 340 kW).

### Proposals (none built)

- **A1 (a), recommended: an empty open vessel states its own surface pressure.** The empty tank's end reads the atmosphere at its fill height, as it does with a gram in it. The jump goes; C1 B already says what the surface is. Effect: an empty open vessel's end moves by 11.62 Pa for each block its fill height stands from y 63 (here +1290 Pa); a vessel that holds anything does not move. Here the drum then does not drain until it is full and its pressure passes the tank's less the leg's head. **Candidate until replayed:** that this removes every hold of the fill.
- **A1 (b), the owner's physics choice: a closed vessel's slack bag stands at the atmosphere of its own height.** The drum at y −58 would fill at 102 731 Pa, above the tank's roof, and drain from the first second. It changes C1 B's second half (a closed wall at 101 325 Pa): every closed vessel's first fill moves by 11.62 Pa a block from y 63, and the references of tests placed at other heights move.
- **A2: decide after A1.** With the fill taking a few substeps a slice, one curve a substep is tens of flashes, not hundreds. If still wanted: (a) keep a curve while its stream is the same within a tolerance, error bounded by the tolerance; (b) one curve a slice, error as above. Before either is built: read that the heat row gives the kept curve's duty to the stream as it is, so energy stays exact.

## A1 (a) built 2026-11-23 (owner: "Build A1 (a)")

| Where | What |
|---|---|
| `PassiveNetwork.emptyVessel`, `wallAmbient` | An empty vessel's state is the ambient at the pressure outside its own wall: an open vessel's surface (C1 B), 101 325 Pa for a closed one (the state it had). The node's own restatement of its inventory's ambient reads the same function. |
| `PassiveStepSolver` (the accepted step) | A vessel that ran dry within the step shows the same state. |
| `FluidFacts` (load) | A saved row of an empty vessel whose pressure is not its wall's is restated. No format changes. |
| `NetworkReduction.ambient(model, pressure)` | The one factory of that state. |

Tests: `ChimneyTest.anEmptyOpenVesselShowsItsSurfacePressure` (new; the owner's tank, 102 614.9 Pa). Run, all pass: `ChimneyTest` (8), `OpenTankTest` (8), `OpenTankRuntimeTest` (5), `VesselBreachTest` (3), `StillRuntimeTest` (23), `CoolingTowerTest` (25), `CoolingTowerRuntimeTest` (6), `GasBlanketTest` (6), `ConservativeTransportTest` (4), `TankOutletsTest` (6). The rest is the final lane's.

### The replay on it (runs 12 to 14, the same in all three, **measured**)

| | Before (run 8) | With A1 (a) |
|---|---|---|
| Holds of the fill | 6 `round deadline`, 1 active-set cycle, ticks 13 156 to 13 568 | 4 `round deadline`: 1 at the first slice from the load, 3 at tick 13 606 |
| The drain line's flip | every step from t = 4 s | gone: the tank stays empty at 102 614.9 Pa |
| A 100-tick slice after the fill | 0.07 to 0.45 s of worker time | 0.9 to 1.5 s (budget 2 s) |
| End | at rest from tick 14 042 | **held for good at tick 14 386**: `Matrix values must be finite`, 20 of 20 attempts at every slice length |

So the flip is fixed and the replay as a whole is not better. Two things are open.

**1. The hold at 14 386 (measured with one probe run; probes out of the tree, `tmp/drum-hold/all-a1a.diff`).**

- The non-finite entries are in the junction at the column port (node 0, behind the 2.5 bar valve), in its 11 equilibrium rows, in the column of one log phase ratio.
- At that Newton iterate the junction stands at 101 391 Pa (249 974 Pa at the slice's start) and 329.5 K. Its oil phase holds 1e-308 mol a component (subnormal doubles); the log ratio is 709.8.
- The difference step, 0.71, makes that amount exactly 0, and the equilibrium rows of a phase with a zero amount are infinite.
- **Read.** `SparseMatrix` refuses the matrix with an `IllegalArgumentException`. That is a rejected step, but not a `Nonconvergence` with its last point, so the pass never proposes to drop the phase and every step size fails the same way.
- Expected: a junction that loses its feed and falls to the sink's pressure holds gas only; its trace of oil (7e-8 mol at the slice's start) leaves the layout.
- **Candidate, not checked:** the column port's supply falls in the replay (the drop from the port to the junction is 26 Pa at this slice, 1933 Pa at tick 13 156), and the pre-fix replay was at rest before it did. The defect is in the junction's own rows, which read only its own state; the tank does not enter them.

**2. Why the slices after the fill cost 1 s and the island does not rest. Not diagnosed.** At tick 14 386 the branch to the drum is a dead leg: header 101 348 Pa, drum 101 612 Pa (full, rigid, 207.7 kg), flare 102 742.7 Pa, tank 102 614.9 Pa. The old sink (void 63, y -46) stands at 101 325 Pa, its spec, while the flare and the tank stand at the atmosphere of their heights. With the port's flow down, the header is below both outlets, so everything leaves by the sink and the air cooler keeps condensing in the leg.

Proposals (none built):

- Diagnose 1 next: where a vanishing phase's rows should leave the layout before its amounts underflow (the stage the phase active set already owns), and whether the pre-fix path passed the same event.
- The owner's world: a sink block set to 101 325 Pa at y -46 is 1.3 kPa below the local atmosphere of a flare or an open tank at y -59. Whether a plain sink should follow the height too is the owner's choice (C1 B gave it only to boundaries open to the air).

## The hold at tick 14 386 diagnosed 2026-11-23 (owner: "Diagnose it")

Method: runs 15 and 16 of the replay on A1 (a), with scratch prints of the column port's plan at every slice, of every pass and of the Newton's refresh points at the restart (`tmp/drum-hold/probes-restart.diff`; nothing of it in the tree). This replaces candidate 1 above: the port's supply does not fall at 14 386, it comes back.

### Expected

A column outlet whose account runs dry stops, and starts again when the column books product. Between the two the line stands still. At the restart the port gives 0.148 kg/s at 332 K through its valve.

### What the code did (measured unless marked)

| Island tick | The port's plan | What follows |
|---|---|---|
| 13 156 to 13 506 | 61 to 7.2 kg/s offered, 16.16 kg/s taken; the account falls from 22 342 to 2 636 mol | the fill |
| 13 606 | 7.2e-6 kg/s: 0.0026 mol left, at **39 991 J/mol** (the stream's is 2 700) | 3 `round deadline` holds; the generator now stands at 623.95 K, gas only |
| 13 618 to 14 386 | idle: target 0 | the junction behind the port (node 0) rests at 249 974 Pa, the generator's 250 000 Pa less 1 m of its 624 K gas (2.65 kg/m³, 26 Pa); every slice costs 0.9 to 1.5 s |
| 14 386 | 0.148 kg/s at 332.15 K, 2 700 J/mol: 650 mol booked | the hold |

1. **The crumb.** **Read:** an outlet takes at most `TAKE_MARGIN` (1 − 1e-6) of its account a slice (`ColumnOperation.outletPlan`), and its generator stands while its enthalpy is within a deadband of the plan's (`PassiveStepSolver.atEnthalpy`). The account's energy is debited by what the island took, so the mismatch stays in the account. **Computed:** 0.0026 mol holding 98 J too much is 39 991 J/mol; 98 J on the last slice's 2 636 mol is 0.037 J/mol, the size of the plan's own drift (2 699.734 to 2 699.767). The crumb is 1.4e-4 kg, above `TRACE_KG` (1e-9), so it is planned, and by its enthalpy the generator goes to 624 K.
2. **The start closure.** At the restart the generator holds the 332 K stream again (5.18 kg/m³): the same 1 m is 51 Pa, the static drive on the generator's line is 26 − 51 = −25 Pa, into the generator. **Read:** `OneWayClosures.closeIllegalStarts` closes a line whose start drive points the way its boundary forbids with either end's density; closed for the solve (`closed=[true, …]` in every pass).
3. **The blow-down.** The port's valve, regulating 0.148 kg/s with nothing arriving, is laid out open in pass 1. The junction's 1 kg at 2.5 bar empties into the header at 1 atm. Its trace of oil underflows; the matrix is refused (above).
4. **No way back. Read:** a start closure is reopened only by a converged step's end states (`PassiveIntervalSolver`, `reopenable`); no step converges, so the line stays closed at every step size.

### The experiment (run 16, scratch, removed)

The non-finite Jacobian reported as a `Nonconvergence` with its point, as a singular one is:

- The pass loop then drops the junction's oil (pass 4, gas only), the step converges, and the interval solver reopens the generator's line and solves again (`closed=[false, …]`). That part works as read.
- The solve with the line open does not converge either: `line search stalled` at residuals 1.6 to 228 and `iteration limit`, the header junctions changing phases from pass to pass (nodes 1, 4 and 9 between three phases, two and one). The step halves, the sequence repeats, and the slice misses the 2 s budget at every length down to one tick: 12 `round deadline` holds in place of the matrix holds.

So that change alone turns the hold into deadline holds; it does not clear it.

### What is left: the dead leg

**Measured:** from the tick the port goes idle, every slice of this island costs about 1 s although nothing flows, and pass 0 of a step with the valve shut already stalls (residual 1.65) until a junction's phases are changed. At tick 14 386 the branch holds condensate in its junctions: the drain line's junction (node 8) holds 2.75 kg in a buffer sized 0.49 m³ at 0.74 m³, with liquid water; the header junctions hold gas, oil and water at 300 to 305 K. **Candidate, not diagnosed:** stagnant junction buffers that sit on their phase boundaries, each step finding their phases again; with A1 (a) the condensate waits in the drain leg for the head the tank's roof asks (1290 Pa, physically right), and it waits in a junction's buffer. The pre-fix replay did not show it (0.07 to 0.45 s a slice, at rest from 14 042): there the flip had boiled the drum's liquid away.

### Proposals (none built)

- **D1, the Newton's guard.** A non-finite Jacobian is a failed iterate with its point (`Nonconvergence`), so the pass loop's recoveries read it. Needed for "a numerical guard is a rejected trial step"; measured not to be enough here.
- **D2, the crumb (the column's lane; the owner's choice of form).** (a) an outlet takes the account's energy in the ratio of the moles it takes, so what is left keeps the account's molar enthalpy; (b) an account below the take margin's remainder is idle. Either keeps the generator at 332 K over an idle period, and the restart's static drive at 0. Effect in numbers: 98 J and 1.4e-4 kg in this case.
- **D3, the dead leg.** Diagnose next: which rows stall with the valve shut, and whether a junction may hold a leg's condensate. It is behind the 1 s slices and behind the restart that does not converge.

## D3, the dead leg, diagnosed 2026-11-23 (owner: "Diagnose D3")

Method: runs 17 and 18 of the replay on A1 (a), with scratch prints on two idle 20 s slices (the graph at the slice's start and end, every step attempt, every pass, and the rest test's drives and verdict; `tmp/drum-hold/probes-rest.diff`, nothing of it in the tree). The candidate above (condensate waiting in a junction's buffer) is wrong: **read**, a junction's buffer is a nominal mass for mixing (`PassiveStepSolver.HOLDUP_TAU`, decision D46) and never accumulates.

### Expected

With the port idle and its valve shut nothing flows. The drum holds 1.67 kg of water, less than the 10 kg a 2 m leg needs to lift the tank's roof (813.5 Pa short at the tank's inlet). The island is at rest and costs nothing until the port gives again.

### What the code did (measured)

1. **Nothing moves.** Over a 20 s slice every flow is below 1e-14 kg/s and every node's temperature, pressure and amounts are the same to 12 digits.
2. **The slice is solved anyway.** `NetworkReduction.atRest` answers no, by `pathDriven`; no exchange and no conversion ran. The static drives it reads, Pa, each connection one way in its first end's column and the other way in its second's:

   | Connection | Down, in the upper end's column | Up, in the lower end's column |
   |---|---|---|
   | cooler inlet junction to cooler outlet junction (2 m) | +3.84 | 0 |
   | cooler outlet junction to drum (3 m) | +3.37 | 0 |
   | drum's liquid port to the drain junction (2 m) | +99.71 | 0 |

   The solved point stands in the lower ends' columns, where every drive is 0.
3. **What the solve costs.** Each 4 s step is accepted with no flow after 4 passes. After each, the controller doubles to 8 s, and the 8 s step fails in 3 to 6 passes (line search stalled, singular Jacobian, iteration limit, the junctions' phases changing from pass to pass). A slice is 5 accepted steps, 3 rejected, 33 passes, about 1 s. The same every slice, for as long as the port is idle.

### Why (read)

- **The two columns.** By decision D34 a connection has a column for each end: what that end's port would stand in it (`PortStreams.columnDensity`). The junctions' buffers kept the mixture they last mixed, with its condensate: 4.9 % liquid by mass at the cooler's outlet, 11.7 % at its inlet, 43 % in the drain junction. As BULK ends their columns are their bulk densities, liquid included (2.37, 2.56 and 3.89 kg/m³; the gas alone is 2.24 to 2.26). The drum's liquid port stands 1.67 L of water in the 247 L leg: 8.97 kg/m³. Wherever the upper end's column is the heavier, the connection is static in one column and driven in the other (the bistability `StepEquations.columnEnds` names).
- **The gauge's path.** `pathDriven` carries the largest drive from a stock node through the junctions and closes at a stock node. Nothing keeps it from leaving the drum by a connection in one column and closing at the drum by the same connection in the other: the drain leg alone reads 99.71 + 0 Pa, above the gauge's 0.1 Pa. Between two junctions the relaxation adds a connection's two columns again each round. The rule's own comment allows that it "may read a drive that is not there"; here it does, for good.
- A circulation inside one connection (down in the heavy column, up in the light) is not something the network can carry: a connection has one flow. So no step ever removes the drive the gauge reads.

**Not checked:** that the restart's stalls (above) are these same connections; why a doubled step fails where the 4 s step converges (candidate: the doubled step starts from the start estimate, which takes the driven column, and the 4 s step from the carried point).

### Proposals (none built)

- **E1, recommended: the gauge reads a path, not a connection's two columns.** A path between two gauges uses each connection once and one way; a path that returns by the connection it left by is not a drive. The drain leg then reads 99.7 − 813.5 Pa towards the tank, and the leg above reads 0 towards the sink: at rest from the tick the port goes idle. Loops of different connections stay `loopDriven`'s. No state and no flow law changes; an island the gauge wrongly kept awake rests. **Candidate until replayed:** that this island then rests, and what the restart does from rest.
- **E2, the owner's physics choice, not needed for E1:** a junction's buffer gives a stagnant connection its gas's column, not its mist's. It would shrink the differences here from 3.4 to 3.8 Pa down to 0.2 to 0.5 Pa (the temperature layering alone), still above the gauge, so it does not replace E1.
- D1 and D2 as proposed above. The order that tests one thing at a time: E1 and D1, replay, then D2.

## E1 and D1 built 2026-11-23 (owner: "Start it"; an Opus high sub-thread on the main thread's brief)

| Fix | Where | What |
|---|---|---|
| E1 | `NetworkReduction.pathDriven` | The old relaxation stays as a bound (its walks include every path: where it reads nothing, no path drives). Where it reads a drive, the paths are searched depth first: out of a node that is not a junction, through junctions each at most once, closed at a node that is not a junction by another connection. Past `PATH_EXPANSIONS` (4096) junction visits a junction the drive is read as there. |
| D1 | `SparseNewton.factor` | A Jacobian with a non-finite entry invalidates the workspace and fails the iterate as `Nonconvergence("Non-finite Newton Jacobian", x)`, as a singular one does. |

Tests new: `RestResolutionTest.aPathDoesNotReturnByTheConnectionItLeftBy`, `.aPathCrossesEachConnectionOnceInTheDirectionTravelled`, `.aPathVisitsEachJunctionOnce` (the measured drives), `SparseNewtonTest.aNonFiniteJacobianFailsTheIterateWithItsPoint`. Run by the sub-thread, all pass (`tmp/e1-d1/`): those two classes and `RestIslandTest` (4), `RestResolutionWorldTest` (3), `FlowControlTest` (14), `ActuatedValveTest` (4), `CoolingTowerRuntimeTest` (6), `PrecipitatedSolidsTest` (17), `NetworkRegimeTest` (9), `TraceStepFloorTest` (2), `ScheduledTransferTest` (6), `ConservativeTransportTest` (4), `PhaseLayoutTest` (3), `TraceTruncationLayoutTest` (9), `NitrogenInitializationTest` (4). No reference moved. The main thread read the diff against the brief. The rest is the final lane's.

### The replay on them (runs 19 to 21, measured): nothing changed in the outcome

The idle slices still cost 0.8 to 1.5 s, and the restart at tick 14 386 still misses the deadline at every slice length. The candidate "the island then rests" is refuted: two more conditions answer "not at rest" before the path rule is asked.

- **F1, the tank's residue.** The tank (open, 4 561.6 m³) holds 8.34 g of gas, 0.151 mol in 3.7 L at 310 K, the same to the last digit in every idle slice. **Read:** 3.7 L is below the bag's resolution (`PassiveStepSolver.HOLDS_NOTHING`, 1e-6 of the capacity: 4.56 L), so the vessel holds no fluid, is laid out dry and nothing vents it (decision D59 (2)); `OpenVessel.releasing` still says an open vessel holding gas has something to give, and `atRest` answers no. Two rules disagree on whether the residue is there.
- **F2, the drum's account.** At the start of every 20 s idle slice `SoluteExchange.exchange` settles an account in the drum (the account part alone; no salt, speciation, solid or cracking part), on a drum whose state is the same each time. An exchange that converted keeps the interval off the rest path. **Not diagnosed:** which account, and what gives it back every slice.

Before these builds the tank was empty in the probed idle slices and the path rule was the first to answer; D1 changes the solve at tick 13 606, and the tank now keeps a residue. **Candidate, not checked.**

Proposals (none built):

- **F1:** `releasing` asks what the step asks: a vessel that holds no fluid has nothing to give. One line, in the rule's own stage.
- **F2:** diagnose with one probe run (the account's compound and amount, and where it comes from).
- The restart can only be judged once the idle island rests: one replay after F1 and F2.

## F1 built and F2 diagnosed 2026-11-23 (owner: "Yes, both")

**F1, built in the main thread (one line).** `OpenVessel.releasing` answers no for a vessel that holds no fluid (`PassiveStepSolver.holdsNoFluid`), as `OpenVessel.releases` already gives nothing for it. Test new: `OpenTankTest.aGasResidueBelowTheBagsResolutionIsNotReleased` (the tank's numbers: 3.7 L in 4 561.6 m³ is not released and the tank alone is at rest; 10 L is released). Run, all pass: `OpenTankTest` (9), `OpenTankRuntimeTest` (5), `GasBlanketTest` (6), `RestResolutionTest` (7), `RestIslandTest` (4), `RestResolutionWorldTest` (3), `CoolingTowerTest` (25), `CoolingTowerRuntimeTest` (6), `StillRuntimeTest` (23), `VesselBreachTest` (3).

**F2, diagnosed (run 22, one probe): not a defect of its own.** Ten accounts of the drum settle in one slice, each 5e-15 to 2e-12 kg on its compound (for example 1.9e-12 kg on 775 mol). After that slice the drum holds no account and no exchange converts. In run 21 the same settlement came back every slice only because the island was still being stepped. Nothing to build.

### The replay on A1 (a), E1, D1 and F1 (run 22, measured)

| | Before any of them (run 8) | With all four |
|---|---|---|
| Holds in the fill | 6 `round deadline`, 1 active-set cycle | 3 `round deadline`: 1 at the first slice from the load, 2 at tick 13 606 (the port's supply ends) |
| Idle slices | 0.07 to 0.45 s, at rest from tick 14 042 | one slice of settlement, then at rest: under 1 ms from tick 13 781, `STEADY: no flow` from 13 881 |
| After | no hold | no hold; the certificate is replayed to tick 82 597 |

The island now rests because it is still, with the tank empty under its roof's pressure and no flip.

### What the replay does not show

- **The restart.** The rested island is replayed across tick 14 386, where the earlier runs met the port's restart; no solve is made there. **Read:** a column wakes its outlet's island by a dated wake (`ColumnOperation.wake`, `IslandCoordinator.movedAt`), and dated wakes are memory only; this island was 3 500 ticks behind its column at the save. **Candidate, not checked:** the wake for that credit was lost with the save, so a loaded island that is behind its column rests on its idle plan until the column's next credit. The restart's start closure (the generator's line closed on 25 Pa after the 624 K crumb, proposal D2) is therefore not exercised by this replay and still stands.
- The 3 deadline holds of the fill: the first slice from the load (the cold start and the cooler's curve, A2) and the slice in which the port's supply ends.
- Nothing of this has been seen in the owner's client.

## The restart case 2026-11-23 (owner: "Restart case first")

A solver-level case, four nodes, no world: `tmp/drum-hold/PortRestartTest.java.txt` (exploratory, printed; not in the tree: two of its slices fail today, and a failing test cannot be committed). It runs in 4 s.

```
port generator (2.5 bar, 332.15 K, the island's stream: 5.184 kg/m3, 2 700.3 J/mol)
  -- 1 m up --> junction -- the column's flow valve --> junction -- 1 m --> void at 1 atm
```

Eight 20 s slices on one `PassiveIntervalSolver`, the port planned as the island's was: 2 kg/s twice; the crumb (7e-6 kg/s at the enthalpy of 624 K, 39 998 J/mol); idle three times; 0.148 kg/s at 332.15 K twice. Run twice: with the one solver throughout ("carried"), and with a new solver at the two slices where the plan jumps ("fresh").

| Slice | Carried | Fresh at the jumps |
|---|---|---|
| 2 kg/s | 5 steps, 2.000 kg/s | the same |
| crumb | **fails**: `line search stalled`, `Phase/device active-set cycle` | 6 steps; the generator stands at 624.0 K, the junction at 249 974.03 Pa (the island's number) |
| idle | at rest | at rest |
| 0.148 kg/s | **fails**: `Phase/device active-set cycle` at every step size | 5 steps, 0.148 kg/s |

### Expected

A port whose plan drops to a crumb, or comes back from nothing, is solved in a few steps at the new flow.

### What the code did (measured in the carried run, the restart slice)

1. Pass 0 has the valve regulating 0.148 kg/s and starts from the flows of the slice before the plan changed: 2.0 kg/s through the generator's line and the valve, 6.7 kg/s on the void's line.
2. The Newton stalls at residual 1.75 with the valve at 0.148 kg/s and the void's line at −12.6 kg/s: out of the void, a direction with no root.
3. The recovery solves the valve open: it converges at 3.6 kg/s, more than the target, so the valve regulates again. That is pass 0 once more: `Phase/device active-set cycle`. The same at every step size down to 4 ms.

**Read:** `PassiveStepSolver.carriedPoint` asks for the same lines "whatever a flow valve's set point" (`sameLines`; a column plans one each slice), so the point of the old plan starts the solve of the new one, however far the target moved.

**In the game (read, `IslandCoordinator`):** a failed slice gives the island a new solver, so the retry runs as the fresh column does. Each jump of a port's plan costs one hold and then passes. The first hold the owner saw, `Substep refinement exhausted: Phase/device active-set cycle`, is this message.

### What the case does not show

- The start closure of proposal D2. In the fresh run the restart has the same −25 Pa on the generator's line (the junction at 249 974 Pa under a generator back at 5.18 kg/m³) and is solved in 5 steps. In the island the same restart failed on a new solver too; there the dead leg behind it was not at rest (before E1 and F1). **Not checked:** the island's restart on the builds of today.

### Proposal (not built)

- **G1: a carried point belongs to its plan.** Where a planned valve's target moved beyond the plan's own deadband (`PassiveStepSolver.VALVE_DEADBAND`, the band inside which the graph and the carry stand), the solve starts from the balance on the new target, as a solve on other states does, not from the old plan's point. A player's set point change is the same case; whether it takes the same rule is the owner's choice. Effect here: both failing slices solve on the first attempt; in the game, one hold less at each jump of a port's plan. Test: the case above with its assertions.

## G1 built 2026-11-23 (owner: "Build G1")

Built smaller than proposed, in the stage the reading found. **Read:** the pass loop already hands a flow valve that leaves its open pass back to regulation from the balance's law flows, or from the open pass's own flows where the balance does not converge (`PassiveStepSolver`, the comment at `balance.balanceStart` in the pass loop). The cycle key (`PassKey`) then refused that pass as a repeat of the regulated pass that had failed from the carried point.

| Where | What |
|---|---|
| `PassiveStepSolver`, the failed pass's last recovery (`DeviceModes.openFailedRegulators`) | The regulated pass that failed, and whose valve is now solved open, is taken out of the keys seen: its Newton reached no point from the start it was given, so it has not been decided. Once per valve per solve, as the opening is. |

Not built: dropping the carried point when a plan's target moves. A column plans a target every slice; the carry stays.

A first form (a flag in the key for a pass started from the balance) solved the restart slice and not the crumb slice, where the balance does not converge and the pass starts from the open pass's flows; it was replaced before any commit.

Test new: `PortRestartTest.anOutletsPlanThatJumpsIsSolvedOnTheCarriedSolver` (the restart case with its assertions: every slice solved whole, the valve passing its plan, the port at 624 K after the crumb, the junction under the port's hot column). Run, all pass: it and `ActuatedValveTest` (4), `BlanketDrainWorldTest` (1), `ColumnRunTest` (62), `DropLegColdStartTest` (1), `DrumFillColdStartTest` (1), `FlowControlTest` (14), `FlowValveCapacityTest` (15), `InlineFilterLineHoldTest` (4), `LevelLoopBlanketStartTest` (1), `LiquidFullBubblePointTest` (3), `LoadHoldTest` (1), `NetworkRegimeTest` (9), `PressureValveContinuationTest` (3), `PumpAheadOfFlowValveTest` (5), `PumpRateWarmStartTest` (2), `RegulatingValveHoldTest` (7), `ReliefValveWorldTest` (11), `StartHoldTest` (4), `StarvedRegulatingValveTest` (1), `ValveCavitationTest` (2).

### The replay on all five (run 23, measured)

- The fill: 4 `round deadline` holds (the first slice from the load; three where the port's supply ends), then at rest from tick 13 690 (under 1 ms a slice), `STEADY` from 13 986.
- **The restart is reached and solved.** In this run the column gives again and the island wakes at tick 18 689 (run 22's column did not, in the time the run had). No `Matrix values` hold, no active-set cycle: the island advances from 18 689 to 19 239.
- **What it costs while the port flows:** of 9 slices of 100 ticks tried, 8 miss the 2 s budget and 1 passes whole in 1.6 s; the 50 and 25 tick slices that follow pass in 0.4 to 1.8 s (2 of the 50 tick ones miss too). That is proposal A, the slice that costs more than its budget (the cooler's curve at every substep, A2, and the step attempts), not a hold that stays. Not diagnosed further here.

## The cost while the port flows, diagnosed 2026-11-23 (owner: "Diagnose the cost")

Method: runs 24 to 26 of the replay on all nine fixes, with scratch counters on every slice the port flows in after the wake, and a trace of one 20 s slice (every attempt, pass, Newton solve and iteration). The probes are out of the tree (`tmp/drum-hold/probes-cost.diff`). Time is given as shares only; the probes' prints are in it.

### The island in these slices (measured, run 26)

- The port gives 3.29 kg/s, falling by about 1 % a slice to 2.43. All of it leaves by the old sink. The branch to the drum carries −0.0005 to +0.03 kg/s.
- Header junction 101 438 Pa and 329.5 K. Drum 101 699 Pa, 207.8 kg. Flare tip 102 742.7 Pa. Tank empty, 102 614.9 Pa.
- **Correction to the sketch above** ("flare 1437 (valve, 2 bar, closed)"). **Read:** the flare's valve is its tip (`ValveSource.FLARE`), a plain open line while the tip is open; the tank's valve is a hand valve, open. Neither regulates.

### Expected

A steady vent. Over a slice nothing changes but the port's flow, by 1 %. The drum's branch is a dead leg; the flare tip and the tank stand 1.0 and 0.9 kPa above the drum, so neither takes anything. A 20 s slice is a few steps, each one Newton solve of a few iterations from the point the last step left.

### What the code did (measured; the traced slice, 20 s at 3.08 kg/s)

| | Count |
|---|---|
| Step attempts | 21: 11 accepted, 10 rejected |
| Active-set passes | 115 |
| Newton solves of the island | 115: 49 converged, 66 failed |
| Newton iterations | 1 659 |
| Jacobians built | 1 215, each about 205 to 220 residual evaluations |
| Cooler curves | 22, with 748 of the slice's 929 flashes |
| Share of the slice's time | Newton solves about 80 %, curves about 10 % |

So the curve (A2) is a tenth of the cost, not the main part: this review's "two thirds" was of the flashes, and the time is in the Jacobians.

1. **The step doubles into a size that fails, after every accepted step.** The slice went 4 s fail, 2 s pass, 4 s fail, 2 s pass, and so on: 8 of 8 attempts at 4 s failed, 8 of 9 at 2 s passed. A failed attempt tries 6 layouts on average (60 passes in the 10), each a Newton that stalls or runs to its 30 iterations. The 10 rejected attempts hold 1 090 of the 1 659 iterations (66 %) and 954 of the 1 215 Jacobians (79 %). **Read:** after an accepted step the controller doubles (`PassiveIntervalSolver.run`, `h=max(h,step)*factor`), with no memory of the size that just failed; every slice starts at 4 s by the replay rule (a start that is a function of the slice alone).
2. **An accepted step solves five times.** Its last layout is its first with two lines closed:

   | Pass | Layout | Newton |
   |---|---|---|
   | 0 | as carried | 14 iterations, 6 Jacobians |
   | 1 | liquid proposed in the header junction | 15 iterations, 7 Jacobians |
   | 2 | the flare tip's line closed (flow out of a void) | 10 iterations, 3 Jacobians |
   | 3 | the tank's line closed (flow out of a dry vessel) | singular |
   | 4 | the header's liquid dropped again | 7 iterations, 3 Jacobians |

   The same five in every accepted step. **Read:** closures last one solve and are found one a pass after a converged Newton; the start closure that would take them before pass 0 reads passive connections only (`OneWayClosures.closeIllegalStarts`), and both lines carry a valve, though a bare one.
3. **Each solve is slow from a near start.** Pass 0 starts within 0.01 to 0.04 of converged (the valve's row: the target moved). The first Newton step, cut to 0.14 of its length, takes the residual to 9 in the header junction's rows; the solve then needs 7 to 21 iterations, the last ones on the drain junction's rows (stagnant, 2.66 kg of gas and water). **Not diagnosed.**
4. **The curves.** Two a step that follows an accepted step, 34 flashes each: 80 % of the flashes, about 10 % of the time.
5. **The restart slice (runs 24 and 25).** 11 rejected attempts from 4 s down to 62.5 ms: at each size the generator's line is start-closed (the −25 Pa of the 624 K crumb, D2), the step converges, is rejected to reopen the line (`be-reopen`), and the solve with the line open fails; at 62.5 ms it passes. About 850 of that slice's 1 300 iterations. The slice misses the budget, and its retries at 10 s and 5 s repeat the same 11 rejections: the same work three times.
6. **Read:** a slice that misses its budget commits nothing; the retry at half the length starts over.

### Not diagnosed

- Why 4 s fails where 2 s converges from the same point (pass 0 stalls at a residual of 9 from a start of 0.04).
- Item 3: why the first Newton step leaves a start that is almost converged.
- The header junction's liquid, proposed and dropped in every step. **Candidate:** a column's overhead gas is on its dew line.

### Proposals (none built)

- **H1, recommended: the controller keeps a failed size for the slice.** After a Newton failure at a step size, the step does not grow back to that size in the same slice. A function of the slice alone, so a replay stays bitwise. **Computed from the trace:** rejected attempts 10 to 1; iterations 1 659 to about 680; Jacobians 1 215 to about 360. A slice whose failed size was a passing event keeps the smaller step to its end: more accepted steps, each cheap. Step sequences change, so printed references can move inside the solver's tolerance; each is stated at the build.
- **H2: an open bare valve is a plain line for the start closure.** The flare tip's and the tank's lines are then closed before pass 0, as a passive connection is. Passes 2 and 3 of each step go. **Candidate until replayed:** that the header's proposal, which the forbidden direction triggers, goes with them (five solves to one or two).
- **D2 (proposed above), now with its cost:** the crumb's start closure is the restart slice's 11 rejections, done three times here.
- **A2:** a tenth of the time. Decide after H1 and H2, when its share is known again.
- **The sink (the owner's physics choice, open above):** the lines want to flow back because the plain sink at y −46 holds the header 1.3 kPa below the flare tip and the tank. H2 is needed either way: any open line into a higher boundary meets it.
- Order that tests one thing at a time: H1, replay; H2, replay.

## H1 built 2026-11-23 (owner: "Build H1")

Built as a hold that always tries again, not as "never in the same slice". **Read before the build:** the restart slice fails at every size from 4 s down to 0.125 s at its start and then grows back through the same sizes; a size barred for the slice would have kept that slice at 62.5 ms steps, 320 of them, past what its budget allows.

| Where | What |
|---|---|
| `PassiveIntervalSolver.GrowthHold` (new, 20 lines), read in `run` | A size a failed solve refused once is tried again at once, as before. A size refused again after steps were accepted below it is the limit: the step stays at half of it or below for 4 accepted steps before the limit is tried again, then 8, 16, up to 64. A smaller size refused once meanwhile leaves the limit standing. A step accepted at a recorded size clears that record. State-change rejections, reopen rejections and transitions are not counted. The record lives for one interval and reads its own attempts only, so a replay repeats it. |

Tests new: `StepGrowthHoldTest` (5: the controller's arithmetic on the island's sequences: the steady vent takes 3 refusals in a 20 s interval where it took 10; the hold doubles to 64 and always tries again; the restart's chain holds nothing; a smaller size refused once leaves the limit; a size that passes clears its record). Run, all pass: it, `PortRestartTest` and the 41 `test` classes that read substep counts or rejection reasons (248 tests), and `ExtremeTopologyIslandTest` in `holdGates`. No printed reference moved in them. The rest is the final lane's.

### The replays (runs 27 to 31, measured)

The build had two forms. Run 28 measured the first (one record: a smaller size's refusal took the limit's hold and its pass cleared the limit). Runs 29 to 31 ran the form in the tree.

| | Before (run 26) | H1, first form (run 28) |
|---|---|---|
| A 20 s slice while the port flows: attempts, accepted, rejected | 19 to 23, 10 to 11, 9 to 10 | 13 to 20, 10 to 14, 3 to 6 |
| Newton iterations a 20 s slice | 1 335 to 1 907, mean 1 690 | 917 to 1 570, mean 1 260 (−25 %) |
| 20 s slices over the 2 s budget | 1 of 6 | 2 of 7 |
| A 20 s slice that passed, share of the budget | 76 to 98 % | 61 to 94 % |

- **Less than computed** (10 rejections to 1, iterations to 680). The slices took 13 to 14 accepted steps for 20 s, so steps below 2 s were taken. **Read from the first form's rule, not seen in a trace:** a first refusal at 2 s inherited the hold and, once 2 s passed again, cleared the 4 s limit. The form in the tree keeps the limit.
- **The form in the tree is not measured on the flowing slices.** Runs 29 and 30 never reached the restart (below). Run 31 reached it with the island's first six solves delayed in the scratch probe, and ended inside the restart's holds.
- **The fill (runs 27 to 30, both forms):** 2 `round deadline` holds, the first slice from the load and one at tick 13 606; 4 before.
- **The restart slice is not H1's:** no step is accepted before its chain ends, so the hold never acts. It missed the budget 5 times in run 28 (20 s down to 1.2 s, passed at 0.6 s) and 6 times in run 31 (passed at 0.2 s); 2 to 3 times in runs 24 to 26. That is D2's start closure.

### Seen in these runs, not diagnosed

- **An idle outlet island is replayed ahead of its column.** In runs 27, 29 and 30 (and run 22) the resting island was committed to tick 64 597 to 70 597 while the column's island stood near tick 18 700; the column's next credit then finds the island in its future (`WAITING: an exchanger's other side changed`) and the port never restarts in the run. In runs 23 to 26 and 28 the column gave first and the island woke at tick 18 189 to 18 689. With H1 the fill has fewer holds, the island rests earlier, and the race is lost more often. **Candidate:** the review server runs about 6 000 ticks a second, so every solving island lags the online tick and a resting one does not; whether a client at 20 ticks a second can show it is not checked.

### What is left of the cost

After H1 the accepted steps hold most of the work: 5 passes a step (H2), 7 to 21 iterations a solve. The restart slice's chain (D2) is now the longest hold in the replay: 5 to 6 deadline holds in a row.

## H2 built 2026-11-23 (owner: "Build H2")

| Where | What |
|---|---|
| `OneWayClosures.closeIllegalStarts` (both parts), `plain`, `bareValve` | A bare valve standing open (a valve lacking its components, a flare's open tip) is read as a passive connection is: closed before the first pass where its drive points out of a dry end, or where its start flow runs the way its boundary forbids with either end's density. The closure sets the valve's mode closed, as the pass loop's does. |
| `OneWayClosures.reopenable` | A bare valve a converged step holds closed is reopened as a closed passive connection is, where the step's own end states drive it the allowed way: the step is solved again with the line open. |

Not changed: `closeDeadHeads` (it reads no modes), and a valve that regulates (it decides its own mode in the pass loop).

Tests new: `BareValveStartClosureTest` (2: a header venting to a sink at 101 325 Pa, with an open flare tip at 102 742.7 Pa and an empty open tank at 102 614.9 Pa behind bare valves, takes one pass a step on the carried solver and passes nothing by either line; with the feed raised to 110 kPa the same lines open within the step and both carry flow). Run, all pass: it and the 59 other `test` classes that name a bare valve, a flare, a closure or substep counts, with `PortRestartTest` (61 classes, 506 tests), and `ExtremeTopologyIslandTest` and `HoldClassWorldsTest` in `holdGates`. No printed reference moved in them. The rest is the final lane's.

### The replay on H1 and H2 (run 32, measured)

The scratch probe delayed the island's first four idle solves by 2.5 s each, so that the column's island caught up and the restart was reached (see "An idle outlet island is replayed ahead of its column" above); the run was lengthened to 200 s.

| A 20 s slice while the port flows | Before (run 26) | H1 and H2 (run 32, 11 slices) |
|---|---|---|
| Step attempts, accepted | 21, 11 | 3, 3 (4 s, 8 s, 8 s) |
| Active-set passes | 115 | 3 |
| Newton iterations | 1 659 | 8 to 18 |
| Residual evaluations | about 227 000 | 430 to 850 |
| Cooler curves | 22 | 3 to 4 |
| Share of the 2 s budget | 76 to 98 % | 3 % |

- **A step is one pass:** both lines are closed before pass 0, the Newton converges in 3 to 5 iterations on one Jacobian, and the header junction's liquid is no longer proposed. The 4 s and 8 s steps converge, so the failed doublings H1 holds do not occur here.
- **All 239 slices the port flowed in were solved whole**, none over the budget. The island advanced from tick 18 989 to 31 839 in the run (run 26: 18 689 to 19 214), while the port's flow fell from 3.28 to 0.001 kg/s.
- **The restart slice passed whole** on the first try: 5 rejected attempts (4 s down to 0.25 s), 8 accepted, 452 iterations, 44 % of the budget. One run; runs 28 and 31 held 5 and 6 times there before H2.
- **The curves are now half the cost of a flowing slice** (30 of 60 ms), of a cost that is 3 % of the budget.

### The fill in run 32

- The first slice from the load passed without a hold (a deadline hold in every run before).
- **One new hold, not diagnosed:** at tick 13 556, `Substep refinement exhausted: Newton line search stalled`, 20 rejections in a row (12 stalls, 8 singular Jacobians); the retry at 50 ticks passed. **Candidate:** the slice in which the port's supply ends, which held as `round deadline` before (3 times before H1, once after), now refused inside the budget. Without the first hold the slices fall on other ticks (13 556 where they fell on 13 606), so the runs are not the same slices.
- The 4 `round deadline` holds at tick 13 706 are the probe's delays.

### What is left

- The hold where the port's supply ends (above): one hold in the fill. D2 and the plan's jump are the candidates.
- A2 (the curve): half of a cost that is now small.
- An idle outlet island replayed ahead of its column: not diagnosed.

## The hold in the fill diagnosed 2026-11-23 (owner: "Diagnose it")

Method: run 33 of the replay on H1 and H2 with every slice of the fill traced (the port's plan, the graph, each attempt, pass and failed Newton with its largest row); a four-node copy of the case (`PortRestartTest` with the island's crumb enthalpies, exploratory, removed); two scratch experiments on the island, runs 34 and 35. Probes and experiments are out of the tree (`tmp/drum-hold/probes-crumb-experiments.diff`).

**It is not a new hold.** It is the slice whose plan is the account's last crumb, proposal D2: the same slice held as `round deadline` at tick 13 606 in every earlier run. With H2 the first slice from the load no longer holds, so the slices fall on other ticks (13 556), and in run 32 the 20 rejections fit inside the budget and gave the other message.

### The plans (measured, run 33)

| Slice from tick | The port's plan | Outcome |
|---|---|---|
| 13 156 | 61.0 kg/s offered, 22 342 mol, 2 699.74 J/mol | whole: 43 attempts, 18 accepted |
| 13 256, 13 356, 13 456 | 44.9, 28.7, 12.55 kg/s; 16 426, 10 510, 4 594 mol | whole: 3 to 4 attempts each |
| 13 556 | **1.26e-5 kg/s: 0.0046 mol at 56 983 J/mol** | 19 attempts, none accepted, down to 7.6 µs |
| 13 556, 10 s | 5.46 kg/s, 999.65 mol (booked meanwhile), 2 699.83 J/mol | whole |
| 13 606 | 2.7e-6 kg/s: 0.0010 mol at 1 885 849 J/mol | whole: 3 attempts |

### Expected

When the account runs dry the outlet stops: the valve shuts and the header falls from 109.7 kPa to the sink's pressure. The 0.0046 mol the take margin left (one millionth of the last take, 0.25 g) is nothing to give.

### What the code did (measured unless marked)

1. **Read:** an outlet takes at most `TAKE_MARGIN` (1 − 1e-6) of its account a slice and plans whatever is above `TRACE_KG` (1e-9 kg) (`ColumnOperation.outletPlan`). The remainder is planned as a stream of its own, at the account's energy over its moles: 249 J too much on 0.0046 mol is 56 983 J/mol, and the generator goes to 727.6 K (the four-node case's number).
2. At every step size the regulated pass stalls from the carried point in the junction behind the port, at a residual that does not shrink with the step (7.117 from 0.5 s down to 15 µs). The valve is then solved open, which converges below 1 s, and handed back to regulation, which fails on the valve's row (36 000 to 75 000) or a singular Jacobian. No step is accepted.
3. **The four-node case passes** with the same crumbs (7e-6 and 1.26e-5 kg/s at 39 998, 56 983 and 1 885 849 J/mol): the crumb alone is not enough; it needs the island behind it, whose header must blow down in the same slice. At 1 885 849 J/mol the generator stays at 332.15 K, which is why the second crumb slice passes.

### The two forms of D2, tried on the island (scratch experiments, removed)

| | The crumb slice | The run |
|---|---|---|
| As built (run 33) | 19 attempts, 0 accepted | 1 hold |
| (a) the crumb at the stream's own enthalpy (run 34) | steps of 0.125 to 0.5 s are accepted, 6 in the budget; steps of 1 s and more fail in the tank's and the junctions' rows | 1 hold: the 20 s slice is still over the budget |
| (b) the idle plan in place of the crumb (run 35) | whole: 13 attempts, 9 accepted in steps of 0.5 to 4 s, 412 Newton iterations, 56 % of the budget | **no hold of the island, fill and restart** |

Run 35's experiment did not debit the account, so its later slices are not the game's; the slice itself and the absence of a hot generator are what it shows.

### Proposal (not built)

- **D2 (b), recommended: the margin's remainder is not planned.** An account that holds less than a thousandth of one cycle's production is idle and keeps what it holds until the next production carries it, as an account below `TRACE_KG` does today. A fixed floor would not do: the remainder is a millionth of the take, 0.25 g here and 7 g on an account of 7 t. Effect in numbers: at most 0.1 % of one cycle's product leaves one cycle later; nothing is discarded, so mass and energy stay exact. It removes the crumb slice, the generator at 624 to 728 K, and the start closure of 25 Pa at the restart.
- **D2 (a)** (an outlet takes the account's energy in the ratio of its moles) keeps the crumb slice and its valve regulating 1e-5 kg/s; measured above, it leaves the hold. Not needed with (b): the 249 J stay in the account and join the next booking, 0.25 J/mol on 1 000 mol.

### Seen, not diagnosed

- **The restart slice in run 35**, from rest and with no hot generator: 9 rejected attempts from 4 s down to 15.6 ms, then 12 accepted from 7.8 ms up; whole, at 99.9 % of the budget with the trace's prints in it. In run 32 it took 44 %. Starting an island from rest costs a chain of its own.

## D2 (b) built 2026-11-23 (owner: "Build D2 (b)")

| Where | What |
|---|---|
| `ColumnOperation.outletPlan`, `LEAST_CYCLES` (1e-3) | An outlet whose account holds less than a thousandth of one cycle's design production (the design feed of a cycle times the product's share of the feed) is idle, as one holding `TRACE_KG` or less is. The account keeps what it holds until the next production carries it. |

**Changed from the proposal: the design production, not the last credit's.** A first form compared the account with the last credit at the slice's fence. Run 36 showed it did nothing on the owner's save: the island is 3 500 ticks behind its column, the credits log holds no credit at its fence, and the crumb was planned as before. The design production is declared by the unit and its split table, so every plan reads the same number whatever the column has booked since.

Effect in numbers: at most 0.1 % of one cycle's design production stays in an account until the next production; nothing is discarded. The remainder of a take is a millionth of the account, and an account holds 24 cycles of design production, so the remainder is under a twentieth of the floor.

Tests: `ColumnRunTest.anOutletHoldingTheTakeMarginsRemainderGivesNothing` is new (half the floor plans nothing and leaves the generator at its own state; twice the floor plans a flow). Run, all pass: `ColumnRunTest` (63) and the 16 other `test` classes that reach the outlet plan or run a column, with `PortRestartTest` (122 tests). `anOutletHoldingOnlyRoundOffGivesNothing` passes unchanged. `EquipmentShapeCompatTest` (`equipmentGates`) is selected by the lane's tool and was not run: it reads no plan. The rest is the final lane's.

### The replays (runs 37 and 38, measured)

Run 37 started while the test run was finishing: its first slice ran at less than half speed, missed the budget, and every later slice fell on other ticks. Run 38 is the same replay on an idle machine.

| Slice from tick (run 38) | The port's plan | Outcome |
|---|---|---|
| 13 156 to 13 456 | 61.0, 44.9, 28.7, 12.55 kg/s offered, at 2 699.74 to 2 699.78 J/mol | whole, as before |
| 13 556, 13 656, 13 756 | **idle** | whole; no hold |
| 13 856 | idle | held by the probe's delay (2.5 s) |
| 13 856, 10 s | 5.46 kg/s, 999.65 mol booked meanwhile | 8 attempts, 1 accepted: over the budget |
| 13 856, 5 s | 10.9 kg/s | whole: 17 attempts, 8 accepted, 85 % of the budget |

- **The crumb slice is gone.** After the last take the plan is idle; no plan carries another enthalpy than the stream's; the fill has no hold up to the probe's delay (1 to 2 before).
- In run 37 the same holds on other slices: the last take is 1 157 mol offered at 3.16 kg/s after 16 kg/s, held at 20 s and 10 s, whole at 5 s; then idle with no crumb.

### What is left (not diagnosed)

- **A port that starts or drops sharply.** The restart in run 38 (from idle to 5.46 kg/s, on a new solver after the probe's hold) and the drop in run 37 (16 to 3.16 kg/s) each missed the budget once or twice and passed at 5 s. Run 32's restart took 44 % of the budget and run 35's 99.9 %.
- An idle outlet island replayed ahead of its column (runs 36 to 38 ended that way too).

## A port's sharp start and drop diagnosed 2026-11-23 (owner: "Diagnose it")

Method: the traces of runs 33, 37 and 38 (every pass with its valve modes and each failed Newton's largest row), and one scratch experiment on the island, run 40 (run 39 lost its timing to the trace's prints). Probes and experiment are out of the tree (`tmp/drum-hold/probes-valve-experiment.diff`). They are three different things.

### 1. The restart from idle: the valve is solved wide open first

**Expected.** A port that gives again regulates its flow: 5.46 kg/s through its valve, from 2.5 bar into a header at rest.

**What the code did (measured, run 38, the 10 s slice at tick 13 856).** Pass 0 holds the valve closed, as the idle slices left it, and converges. The valve then goes to open, and the open pass fails at every step size from 4 s to 62.5 ms: 8 attempts, 1 accepted, 38 passes, 546 Newton iterations, over the budget. The 5 s retry passes at 85 % after 7 more rejections.

**Read:** a closed flow valve that sees a pressure difference reopens open, and regulates only once a converged open pass shows more than its target (`DeviceModes.nextMode`). **Computed by the probe:** open, this line would pass 146.9 kg/s (148.5 kPa across it); its target is 5.46. So the solve is asked for the island at 27 times its flow before it may regulate, and that point is not reached.

**The experiment (run 40, scratch, removed):** a closed flow valve reopens regulating where its line, open on the closed pass's pressures, would pass more than its target.

| Restart slice | As built | Experiment |
|---|---|---|
| idle to 5.46 kg/s, 10 s | 8 attempts, 1 accepted, 546 iterations, over the budget (run 38) | 2 attempts, both accepted, 38 iterations, 13 % of the budget |
| idle to 3.28 kg/s, 20 s | 13 to 21 attempts, 452 to 802 iterations, 44 to 99.9 % (runs 32 and 35) | 3 attempts, all accepted, 30 iterations, 12 % |

No hold of the island in run 40 but the probe's own delays.

### 2. The drop: steps of 0.5 s (measured, run 37)

The island took 16.16 kg/s with the valve open (the offer was above what the line passes). The next plan offers 3.16 kg/s. Pass 0 (open) converges, the valve regulates, and the regulated pass converges at 0.5 s and fails at 1 s and above, its largest rows the tank's. The 20 s slice accepts 4 steps of 0.5 s in the budget and is held; the 10 s retry accepts none; the 5 s one (12.6 kg/s, near the old flow) passes. **Candidate, not diagnosed:** the open tank holds 40.8 kg of gas at its roof's pressure, its line reverses as the header falls from 126 kPa, and its phases change from pass to pass.

### 3. The first slice from the load: the tank's first gram (measured, run 33)

43 attempts, 25 rejected, 77 to 98 % of the budget; the trace's prints or a busy machine push it over (runs 37 and 39). At each of 11 step sizes from 8 s down to 3.9 ms the tank's line, closed at the start because the tank is dry, is reopened by the step's own end states, and the solve with it open fails in the tank's rows; the first step is accepted at 3.9 ms. **Not diagnosed.**

### Proposals (none built)

- **K1, recommended: a closed flow valve with a target reopens regulating** where its line, open on the closed pass's pressures, would pass more than its target; where it would pass less, it reopens open, as now. One rule in the stage that decides device modes; the pass that enters regulation already starts from the balance. The converged point is the same regulated point; only the way to it changes, so a printed reference can move inside the solver's tolerance. Measured above by the experiment.
- **The tank (items 2 and 3):** both fail in the open tank's rows, at its first gram and when its line reverses. One diagnosis for both, next if wanted.

## K1 built 2026-11-23 (owner: "Build K1")

| Where | What |
|---|---|
| `DeviceModes.nextMode`, the flow valve's closed case | A closed flow valve that sees a pressure difference and has a target reopens regulating where its line, open on the closed point's pressures (`lawFlow`), would pass more than the target; where it would pass less it reopens open, as before. A valve that stands open behind a lower target still reopens open. |

Tests new, in `PortRestartTest` (2): on a rig whose drum is still blowing down when the port goes idle, so that the idle slice is solved with the valve closed, the restart takes two passes in its first step (closed, regulating) and one a step after, and the valve passes its target; with a target of 40 kg/s, above what the line passes, the valve reopens open and passes what the line does. A first rig came to rest before any idle step was solved, so its valve was never closed and the rule was not reached; the drum was added for that. Run, all pass: `PortRestartTest` (3) with the 79 other `test` classes that name a valve or read substep counts (80 classes, 655 tests), and `ExtremeTopologyIslandTest` in `holdGates`. No printed reference moved in them. The rest is the final lane's.

### The replay (run 41, measured)

| | Before K1 | K1 (run 41) |
|---|---|---|
| Restart from idle to 5.46 kg/s, 10 s | 8 attempts, 1 accepted, 546 iterations, over the budget (run 38) | 2 attempts, both accepted, 38 iterations, 13 % of the budget |
| Restart from idle to 3.28 kg/s, 20 s | 13 to 21 attempts, 452 to 802 iterations, 44 to 99.9 % (runs 32 and 35) | 3 attempts, all accepted, 31 iterations, 11 % |
| Slices the port gives in | | 79, all whole |
| Holds of the island | | the probe's 4 delays only |

The same numbers as the experiment of run 40. The fill is unchanged: the first slice from the load takes 43 attempts and 83 % of the budget.

### What is left

- The open tank's rows: a sharp drop of the port's flow is solved in steps of 0.5 s (run 37), and the first slice from the load accepts its first step at 3.9 ms and takes 77 to 98 % of the budget. Not diagnosed.
- An idle outlet island replayed ahead of its column: not diagnosed.
- A2 (the cooler's curve): half of a flowing slice's cost, which is 3 % of the budget.

## The open tank diagnosed 2026-11-23 (owner: "Diagnose the tank")

Method: runs 42 to 44 of the replay with the drum's and the tank's states and the drain line's flow printed at the end of every Newton, and one scratch experiment, run 45. Probes and experiment are out of the tree (`tmp/drum-hold/probes-tank-experiment.diff`). The two items have different causes.

### 1. The first slice from the load: the empty tank's stored pressure

**Expected.** The tank is empty and its surface stands at 102 614.9 Pa. The drum is filling as a slack bag at 101 325 Pa. Nothing can reach the tank until the drum is full and passes the tank's pressure, so its line stays shut.

**What the code did (measured).**

1. The world loads by the checkpoint (`fluid_world status=LOADED format=54 route=EXACT`). The tank's row: empty, inventory ambient 102 614.9 Pa, **state 101 325.0 Pa** (run 43).
2. The tank's line is closed at the start, as a dry end's is. The closed step converges with the drain junction at 101 427 Pa. The reopen test compares that with the tank's state, 101 325 Pa, reads 102 Pa forward and has the step solved again with the line open (run 42).
3. With the line open the tank is laid out from what arrives, at its real 102 614.9 Pa. Nothing can enter; the Newton's iterates put 1e-5 kg in it at 442 to 6 000 K and fail in its rows. The same at 11 step sizes, 8 s down to 3.9 ms.
4. After the first step in which the tank ran dry it is restated at 102 614.9 Pa, the reopen test reads no drive and the steps grow.

**Read:** A1 (a) restates an empty vessel's state where the facts are read (`FluidFacts`), where a vessel is placed (`PassiveNetwork.emptyVessel`) and where a step leaves a vessel dry (`PassiveStepSolver`). A checkpoint builds the state from its saved temperature, pressure and amounts (`FluidCheckpointCodec.state`) and has no such line. The owner's world was saved before A1 (a), so its empty open tank carries 101 325 Pa through the load.

**The experiment (run 45, scratch, removed):** the checkpoint restates an empty vessel whose state is not at its wall's pressure.

| The first slice from the load | As built | Experiment |
|---|---|---|
| Attempts, accepted, rejected | 43, 18, 25 | 3, 3, 0 |
| Newton iterations | 942 | 73 |
| Share of the budget | 77 to 98 % | 15 % |

One vessel was restated (the tank, 101 325.0 to 102 614.9 Pa); the saved certificate was restored as before. This is a cost of worlds saved before A1 (a): once per empty open vessel, at its first slice.

### 2. A tank that holds gas and gives it back: steps under 1 s (measured, run 44)

The slice after the last take, the port idle. The tank holds 31.6 kg of gas (12.9 m3) at 102 614.9 Pa; the drum falls from 102 878 Pa, and the drain line reverses: the tank's gas flows back to the drum at 0.2 to 2.7 kg/s while the tank vents the rest.

| Step | Outcome | The tank after it |
|---|---|---|
| 4 s, 2 s, 1 s | rejected: the tank's rows, 0.27 to 1.0 kg at 15 to 368 K in the iterates | |
| 0.5 s | accepted | 16.8 kg |
| 1 s | rejected | |
| 0.5 s, four times | accepted | 8.4, 3.4, 0.66 kg, then dry |
| 0.5, 1, 2, 4 s | accepted, the line closed | dry |

13 attempts, 4 rejected, 56 to 71 % of the budget.

**Read:** an open vessel vents the gas a step starts with at the share `dt / RELEASE_TIME`, and `RELEASE_TIME` is 1 s (`OpenVessel.ventShare`). In a step of 1 s or more the vent takes all of it, the port's gas capacity is nothing (`StepEquations.released`), and the port draws the tank's 0.27 kg of water: everything the tank holds leaves within the step. The failed pass is seeded again without the gas (`drainedSeeds`), and that pass is singular. No recovery lays the tank out as running dry (decision D54's emptying layout is taken off an iterate that shows the vessel drained, and none does). Below 1 s the vent takes only its share, so each 0.5 s step halves the gas and it takes five of them.

This is behind the drop of run 37 as well: there the port's valve regulates in the same steps, and the 20 s slice does not fit the budget.

### Proposals (none built)

- **T1, recommended: the checkpoint restates an empty vessel's state**, as the facts route does: one rule, where `FluidCheckpointCodec.state` builds the node. No format changes; a state is the engine's to compute again. Measured above.
- **T2, the tank that runs dry within a step. Not recommended now.** A vessel whose vent and whose ports' capped draws together take all it holds would be laid out as emptying from the start of the pass, not off an iterate. It touches the phase-draw stage and the D54 layout, and needs its own design. The cost it removes is bounded: 4 rejected attempts and five steps of 0.5 s, once each time a tank that holds gas loses its feed.
- **The owner's world:** gas reaches the tank only because the drum's liquid drain has no level control: with 0.2 kg of liquid in the drum its drain passes 4.85 kg/s of gas into the tank. A level valve on that line would keep the gas out of the tank.

## T1 built 2026-11-23 (owner: "Build T1")

**The rule.** An empty vessel's state is only the pressure outside its wall, which the engine computes again. `FluidCheckpointCodec.state` now restates an empty vessel whose state is not at that pressure, with the same line the facts route has (`FluidFacts`, A1 (a)). No saved format changes.

**One more place than proposed.** The EXACT route compares each island's facts with its state (`FluidFacts.disagreement`), and the facts hold the vessel's saved pressure. The scratch experiment of run 45 logged `FACTS_DISAGREE island=1496 detail=vessel 1463 state`; this was not read at the time. A run with `icheme.fluid.scheduler.verify` fails on it, and the new test did. `disagreement` now accepts an empty vessel restated at its surface's pressure against a row saved at another pressure. Its inventory, solids, liquid slots and tags are compared as before. The next save writes the restated pressure into the facts.

**Test.** `FluidCheckpointCodecTest.anEmptyOpenVesselComesBackAtItsSurfacePressure`: an empty open tank at y -60 with a fill height of 12, saved at 101 325 Pa, comes back at 102 614.9 Pa with its facts as saved; a closed empty vessel keeps 101 325 Pa; a vessel that holds nitrogen comes back as saved.

**Runs.** The 152 `test` classes the selection names for the three changed files pass (1 162 tests, 1 new), and the one `equipmentGates` class.

### The replay (run 46, measured)

| The first slice from the load | Before (run 42) | T1 (run 46) |
|---|---|---|
| Attempts, accepted, rejected | 43, 18, 25 | 3, 3, 0 |
| Newton iterations | 942 | 73 |
| Share of the budget | 77 to 98 % | 17 % |

- The counts and the flows are those of the experiment of run 45. The world loads `route=EXACT` with its certificate restored, and no `FACTS_DISAGREE` line.
- The four slices of the fill pass whole (3, 4, 3 and 3 attempts; one rejected step in the second).
- The slice after the last take is unchanged: 13 attempts, 4 rejected, 64 % of the budget. That is item 2 of the tank's diagnosis (T2).
- Island 1496 has no hold in the run.

**Seen, not diagnosed.** Island 1387 (22 nodes, 22 pipes, another island of the plant) held twice on `round deadline`, at ticks 18 617 and 18 847, and passed whole after each. It did the same in 11 earlier replays (runs 12 to 39), before T1. It is not this batch's island and nothing was measured on it.

### What is left

- T2, not recommended now.
- Island 1387's two deadline holds.
- A2, A1 (b), E2 and the items of the README's list.

## Island 1387's holds diagnosed 2026-11-23 (owner: "Diagnose 1387")

Method: the stored logs of runs 12 to 46, and three probed replays, runs 47 to 49: the island's slices counted and timed (lines kept in a buffer and printed only for a slice that was not cheap), the mod's save timed, and the server thread's stack sampled in every tick longer than 200 ms. Probes are out of the tree (`tmp/drum-hold/probes-1387.diff`, `probe-1387.js`, `probe-stall.js`).

**The island (measured, run 49).** The plant's feed train: a feed source at 150 kPa and 298 K, a centrifugal pump, four exchanger sides, the fired heater's two passes (a convection coil and a fired coil each), and a control valve into the column's feed port (id 1381, 250 kPa). 22 nodes, 22 connections, slices of 4 s. The port's take climbs from 24.6 to 218 kg/s over twelve column cycles, stands at 0 for 30 slices and climbs again.

**Expected.** A feed train with a steady source solves each 4 s slice in a few Newton iterations. A slice that is solved inside its budget is applied.

**What the code did.** Two different holds carry the island's number.

### 1. `round deadline` (runs 46 and 47): a result that came back in time and was dropped

1. **Measured.** The island's own solve is cheap: 531 slices in runs 47 to 49, the dearest 338 ms, one rejected step in all. 530 were solved; the last of run 49 was cut off as the run ended.
2. **Measured (run 47).** The two held jobs finished in 90 and 189 ms. Their results were published 2.4 and 2.7 s after dispatch. In that time the server ran 210 and 538 ticks; it runs about 12 000 a second on this server. The server thread stood still.
3. **Measured.** All six publications of run 47 that took over 0.4 s end at an online tick of 4 597 modulo 6 000, which is the server's autosave tick. Six of the eight of run 46 span one. Island 1401 (3 nodes) held in the same stall as 1387.
4. **Read.** `IslandCoordinator.completed` drops a result that reaches the server thread 2 s or more after its admission (`lateResult`), and the island is held on `round deadline`. The 2 s are counted on the server thread's clock. The job has its own 2 s budget on the worker (`ProcessSolveJobs`, `FluidWallDeadline`), and both jobs were far inside it.
5. **Measured (run 48).** The stall is not the mod's save: its part on the server thread is 3 to 55 ms a save.
6. **Not located.** Runs 48 and 49 have no stall of 2 s and no hold. In run 49 the sampler saw no server tick over 300 ms, so the stall of runs 46 and 47 was not caught. **Candidates:** the autosave's chunk writes while the machine was busy (run 46 started as the test runs ended, run 47 as a compile ended), or a pause of the whole process.

The review server reaches an autosave every 0.5 s of real time, the game every 5 minutes. In the game this hold needs a stall of 2 s on the server thread while a job is out; the island then solves the slice again, 20 ticks later.

### 2. `Newton line search stalled` at tick 18 697 (runs 12 to 39): not seen since

In seven earlier replays (runs 12, 14, 20, 22, 26, 34 and 39) the island failed one slice at tick 18 697 (18 897 in run 26) on `Substep refinement exhausted: Newton line search stalled at residual 2.26`, twenty rejections in a row. In runs 20 and 26 it held for good (18 and 21 retries). In runs 46 to 49 it did not occur. The last run that shows it is run 39, before K1 and T1. **Candidate, not measured:** the slice where the port's take ends; in run 47 that slice took 3 attempts, one rejected, and 17 % of the budget. Which fix removed it is not measured, and no run was made with a fix off to find out.

**Correction.** The T1 section above says the island "did the same in 11 earlier replays". Of those eleven, six show `round deadline` (runs 27 to 39) and seven show the failure of item 2.

### Proposals (none built)

- **R1: a result its worker produced inside the job's budget is applied, however late the server thread takes it.** The late test would read the worker's own time, which the result carries, in place of the server thread's clock. A round still closes on the server's clock for a job that has not answered. It removes item 1 and its retried slice. It changes when a result may be applied, so it is the owner's choice (engine schedule). Not urgent: in the game it needs a 2 s stall.
- **R0: leave it.** The hold costs one slice solved twice, and it shows `HELD: round deadline` for 20 ticks.
- Item 2 needs nothing unless it comes back.

**Decision (owner, 2026-11-23): "Leave it".** R1 is not built; the late-result rule stays.

## The furnace's outlet temperature on startup diagnosed 2026-11-23

Owner: "I still see the furnace temperature oscillating on startup. The furnace should serve as an absolute temperature guardian and prevent any potential oscillations as long as it has enough design duty, investigate about how to fix this once and for all."

Method: the stored lines of run 49 and one probed replay, run 50 (100 s, 165 slices of 4 s of island 1387, the feed train): each radiant coil's firing share, fuel limit, heat, inlet and outlet state printed at the end of every slice. Probes are out of the tree (`tmp/drum-hold/probes-furnace.diff`, `probe-furnace.js`, `furnace-table.js`). No code changed.

**The heater (measured).** Two passes, each a convection coil and a radiant coil. Set point 638.15 K, design duty 67.6 MW a pass. The furnace page shows the temperature of each radiant coil's outlet junction (`ViewBuilder`, read). The column's feed take rises by 26.6 kg/s every 20 s (five slices), from 0 to 169 kg/s, and later stops.

### Expected

A fired heater on outlet temperature control with spare duty: what leaves the coil is at the set point, at the pressure it leaves at. A change of flow, of inlet temperature or of pressure moves the firing, not the outlet temperature. Two things are outside its reach. Fluid that is already past the coil changes temperature when its pressure changes (two-phase crude here: 0.025 to 0.035 K per kPa, measured). A furnace cannot cool.

### What the code did (run 50, pass 1's outlet, set point 638.15 K)

| Stage | Outlet temperature | Outlet pressure |
|---|---|---|
| At rest before the start | 637.2 K | 262 kPa |
| The ramp, slices 35 to 64 | 634.8 to 639.8 K, a spike in one slice of each 20 s cycle | 251 to 334 kPa |
| Steady feed, slices 65 to 94 | 635.4 rising to 637.5 K | 264 kPa |
| The feed stops, slice 95 on | 648.4 K | 694 to 706 kPa |

Four causes, each measured:

1. **The fuel arrives one slice late.** The burners ask for the fuel of the last slice's heat times 1.01 (`FiredHeaters.target`, `Burners.MARGIN`), and the coil's cap for a slice is the fuel fired in the slice before (`Burners.limit`). The cap stood at 0.8 to 40 % of the design duty through the whole ramp: the fuel was the limit, never the duty. After each step of the feed the firing share fell to 0.56 to 0.98 for two to four slices. In 36 of the 60 slices from 35 to 94 at least one pass fired below its need. The outlet fell 0.5 to 1.1 K in such a slice and 3.3 K below the set point by slice 58. In 18 of those slices the coil also took more heat than its cap, because the share is planned on the flow at the step's start (`FiredCoil.planned`) and the flow rose inside the step: 3.54 MW against a cap of 0.51 MW in slice 36.
2. **The outlet pressure moves, and the coil aims at the pressure of the step's start.** The coil delivers the enthalpy of the set point at its outlet's pressure as the step starts (`PassiveStepSolver.curvePressure`). In the first full slice after each feed step the outlet stood 30 to 83 kPa higher than at the step's start (the pump's speed is a slice plan and moves one slice behind the feed valve: 0.34, 0.43, 0.38), and one slice later it was back. Slice 36: 251 to 334 kPa, 636.8 to 639.8 K. This is the spike the page shows once a cycle.
3. **The outlet junction is a mixing buffer of 4 890 kg.** A junction's buffer is sized once, at its mint, as 0.2 s of the velocity cap's flow on the density it had then (`PassiveNetwork.sizeJunctionHoldups`; liquid crude in a 0.6 m bore gives this mass). Its mass is pinned. It now holds a mixture of 14.9 kg/m3: 328 m3. At 85 kg/s a pass its lag is 58 s, where the rule's intent is 1 % of a slice. So a coil that delivers the set point exactly moves its outlet 0.05 to 0.15 K a slice (slices 65 to 91), and a pressure change moves the temperature of all 4 890 kg at once, which the coil cannot correct.
4. **The feed stops with the pump running.** The feed valve closes, the pump stands at speed 0.61 against it, and the heater is boxed in at 694 to 706 kPa. At that pressure the same contents stand at 648.4 K, 10 K over the set point. A flow of 17.6 falling to 4.9 kg/s then circulates between the two passes, and the forward pass's coil keeps firing on it: 5.05 falling to 0.37 MW over 70 slices. When the valve opens again the pressure falls and the contents return to 636.7 K (run 49).

### Proposals (none built)

Each goes in the stage it belongs to. Together they make the outlet hold the set point whenever the duty and the fuel suffice and the contents are not already hotter than the set point.

- **P1, the fuel follows the firing (recommended first).** A lit coil's cap is its design duty while the burners have fuel. The fuel valve's target for the next slice is the fuel of the heat the coil took, plus what it still owes. The limit falls below 1 only when the fuel side did not deliver what was asked (the receiver short: LOW FUEL, NO FUEL). The receiver's 60 s reserve covers the slice of lag; that is what it is sized for. Removes cause 1 and the heat taken above the cap. `runtime/fluid/FiredHeaters` only; no solver change.
- **P2, the coil aims at its outlet's pressure of the same step.** Two forms:
  - (a) the coil's heat becomes an unknown of the step with the row "the outlet junction is at the set point", bounded by 0 and the available duty, as a control valve's regulation is bounded;
  - (b) after a step is solved, a coil whose outlet pressure moved more than a band from the pressure it aimed at is planned again at the solved pressure and the step is solved once more. Smaller; one more pass in the slices where the pressure moves.
  Removes cause 2. Recommended: (b).
- **P3, a junction's buffer follows what it holds.** The buffer is 0.2 s of the cap flow on the junction's present density, re-sized when the density leaves a band, nothing booked, as at a mint (owner decision D46 stands: the buffer is not inventory). The outlet's 4 890 kg become about 84 kg and its lag 1 s. Removes cause 3. It is a general rule, so it reaches every island whose junctions changed phase since their mint: stored references move, to be stated at the build.
- **Cause 4 is the plant's, not the furnace's.** A pump that runs against a closed feed valve boxes the heater in at its shut-off pressure. With P2 the coil stops firing once its outlet stands above the set point. What keeps the pressure down is a minimum-flow line or stopping the pump with the valve; nothing is proposed in the code.

**What stays after P1, P2 and P3 (physics, not a defect):** the outlet leaves the set point when the duty or the fuel is short, and when its contents are hotter than the set point (a pressure rise on a boxed-in heater, an inlet above the set point).

**Order:** P1, then P3, then P2, each replayed on the owner's save before the next. P2 and P3 are solver changes and move references.

## P1 built 2026-11-23 (owner: "Build P1 first", "delegate the implementations", "Start it")

Built by an Opus high sub-thread on the main thread's brief (`tmp/drum-hold/P1_BRIEF.md`); the main thread reviewed the diff, replayed the save and committed (`a543aa8ee`).

**The rule (`runtime/fluid/FiredHeaters`).**
- A lit, powered radiant coil's limit is 1 while its burners deliver: the last fuel slice whose valve had a positive target passed at least 98 % of it in mass, and it burnt. Short fuel caps the coil at the fired heat's share, as before. Unpowered, or before any fuel has arrived, the limit is as before.
- The fuel valve asks for the demand's fuel plus a debt paid over the receiver's 60 s. The debt grows by the fuel of the coil's last heat rate over the fuel island's own span and falls by what burnt, never below 0: fuel burnt with no heat taken is lost, not credited. The 1 % margin leaves the target and stays as the receiver's sizing margin.
- `LOW FUEL` reads the valve's own shortfall, so a rising demand no longer raises it.
- A change of delivery wakes the coil's island; a target that left the solved valve's deadband wakes the fuel island itself, so a debt is not replayed for a whole certificate.

**Test (the sub-thread's report, read).** `FiredHeaterFuelTest.aRisingStreamIsFiredAtOnceAndItsFuelFollows`: the water flow steps from 2.011 to 4.653 kg/s; in the step's slice the firing share and the limit are 1 and the coil takes 2 369.0 kW at once; the burners fired 1 817.9 kW against 4 205.0 kW needed, a debt of 47.7 MJ; after 13 rounds the fuel burnt is 1 092.941 MJ against 1 093.309 MJ needed. The rig gained `together`, which plans and solves both islands before either books, as the engine does: in the old order the fuel already followed and no debt formed. 200 `test` classes and 5 `equipmentGates` classes pass. Moved: the stiff-supply case fires 6 216 kW against 6 213 kW asked (about 6 275 kW with the margin).

### The replay (run 51, measured; run 50 is the same replay before P1)

| Slices 35 to 94 (the ramp and the steady feed) | Run 50 | Run 51 |
|---|---|---|
| Slices where a pass fired below its need | 36 of 60 | 0 of 60 |
| Slices where the coil's limit stood below 1 | 60 of 60 | 0 of 60 |
| Pass 1's outlet, lowest and highest | 634.8 and 639.8 K | 637.0 and 640.0 K |
| The outlet at the end of the steady feed | 637.5 K | 638.10 K |

- The sink of 3.3 K under the set point is gone. The outlet now settles at 638.10 K against 638.15 K.
- What is left is the spike of 1.1 to 2.9 K in the slice after each feed step (causes 2 and 3) and the boxed-in heater at about 700 kPa and 649 K when the feed stops (cause 4).
- After the load one slice passes with no firing (two before).

**Seen by the sub-thread, for P2.** A step whose flow rises inside it can take more than the duty: 3 673 kW from a 3 500 kW coil, because the firing share is planned on the flow at the step's start. A fuel island that books nothing (a hold) leaves the coil at its last delivery state; before P1 it left it at its last fuel figure.

**The plan for the rest.** [FURNACE_OUTLET_PLAN.md](FURNACE_OUTLET_PLAN.md): P3 (a junction's buffer follows what it holds), then P2 (the coil aims at its outlet junction's end state).

## P3's first form built and measured, not kept, 2026-11-23

The plan's section 3 said a junction's buffer could be minted again at a new mass with nothing booked. The Opus sub-thread built that (`tmp/drum-hold/p3-first-form.diff`, uncommitted) and measured it (`tmp/drum-hold/P3_PROBE_REPORT.md`). The premise was wrong: the buffers hold stream material, and a re-size creates or destroys it.

**Runs (the sub-thread's, read).** 444 `test` classes, 3 052 tests, 10 failed; 12 `holdGates` classes and 1 `equipmentGates` class, none failed. `fluidSolverRegression` was selected and not run.

**The failures, each traced to a re-size (measured with one probed run).**

| Test | Expected | With the first form | What the probe shows |
|---|---|---|---|
| `ColumnTagsTest`, methane closes over the world, four rigs | 0.7508, 0.7508, 0.6511, 0.4987 mol | 0.3845, 0.3845, 0.3841, 0.2491 mol | the miss equals the methane the window's re-sizes dropped, to the printed digits |
| `SteamTurbineConnectionTest`, three cases | residual under 1.1e-5 and 5.6e-6 mol | 1.468 and 24.10 mol | one re-size up (+1.468 mol) and one down (-24.10 mol) |
| `RegulatingValveHoldTest`, a dry line's old gas washes out | nitrogen under 1e-12 | not reached | a junction minted on gas was re-sized up 529 times (0.0129 to 6.85 kg) when liquid arrived: 30.7 mol created at its composition |
| `ColumnTagsTest`, heat per kg at 700 K | 6.3749e5 J/kg | 6.5110e5 J/kg | no re-size in the window, five before it; cause not told apart |
| `ColumnTagsTest`, the wall's pH | under 2 | 2.07 | one re-size in the window, one before; cause not told apart |

- **How often.** Each failing column rig re-sizes 7 or 8 times between ticks 3 000 and 9 000, on two junctions: 10.9 to 15.4 kg dropped and about 1 kg created. A re-size fires at each factor of 2, so a junction whose density keeps moving is re-sized again and again: 752, 535, 247, 79 kg/m3 in four steps.
- **Tags.** The tag closures pass only because `TagTransport.apply` runs on the graph before the re-size, so the re-size's tag rescale is discarded (read). A junction's tags per kg then jump by the re-size's factor for one interval (inferred, not measured).
- **On the owner's save** this form would drop about 4.8 t from each of the heater's three outlet junctions, unbooked, at the first solve.

**Read for the next form.** The step equations already take a mass source at a junction: an emptying vessel stands as a junction whose continuity row carries its drain (`StepEquations`, `netMass`), `ConservativeTransport.pinnedFlows` books that drain onto its outflows, and the reconstruction forms every node's end mass, components and solids from the booked flows. Not read: how tags follow such a release, and how the rest test and certificates treat a junction that is releasing.

### Forms for the owner (none built)

1. **The buffer's mass follows its density through its own flows (recommended).** A junction is a fitting of fixed volume. Where it holds more than its volume holds at its present density, the excess leaves with its outflow; where it holds less, it keeps part of its inflow. The solved flows include it, nothing is created or destroyed, and no band or re-mint is needed. The release per step is bounded; the bound is not forced by the physics. Proposed: at most 10 % of the junction's through-flow.
2. **Keep the first form** and take the buffers out of the closures. Material is created and destroyed at every factor of 2 in density, as measured above.
3. **Book each re-size as a boundary.** The closures hold, and material still leaves or enters the plant from nowhere, visibly.
4. **Stop at P1.** The spike of 1.1 to 2.9 K after each feed step and the 58 s lag stay; P2 cannot work.

**Form 1 on the owner's save (computed, not measured).** The three outlet junctions hold about 14.4 t more than their volume holds. With the feed valve on its target of 169 kg/s, the release replaces pumped feed: the column's feed rate does not change, and the pump delivers about 35 kg/s less for about 4 minutes, then about 17 kg/s less until about 9 minutes. In a new world there is no such stock: a line that warms up releases what its expansion displaces.

## A trial: every junction solved as a small rigid vessel (not kept)

The owner asked whether junctions as actual reservoirs would make the special cases converge better ("Run the trial"). The sub-thread built the swap as a throwaway diff on the commit, measured it and reverted it. Nothing is committed; the diff is `tmp/drum-hold/junction-vessel-trial.diff` (git-ignored).

**The form.** Inside one interval solve each junction is a closed rigid vessel of its own fixed volume (`holdupTau × area × velocity limit`), filled with the junction's state, and is a junction again at the exit, because the runtime treats every vessel as owned stock with a saved fact.

**The swap is small (measured).** 2 files, +58 / −2: `PassiveNetwork.asVessels` and `asJunctions`, called in `PassiveIntervalSolver.solve`. It stayed inside its scope bound; every class and the replay ran.

**Results against the commit, where every class passed (the sub-thread's runs, each class once).** `test`: 16 classes, 90 tests, 18 failed. `holdGates`: 12 classes, 135 tests, 13 failed.

| Class | Failed | What |
|---|---|---|
| `BlanketDrainWorldTest` | 1 | a hold: the interval's substep limit, 6.17 of 12.8 s, 603 accepted and 421 rejected |
| `HoldClassWorldsTest` | 3 | a hold (line search stalled, a crystal in a warm junction); a junction keeps vapour 0.0098 where liquid alone is expected; 30 refused solid transitions at rest |
| `JunctionSeedingGateTest` | 1 | the first step is 9.8e-5 s after 2 refused Newtons (at least 10 ms asked) |
| `RegulatingValveHoldTest` | 2 | flow 0.25 to 0.645 and 0.541 kg/s: the vessels fill |
| `ExtremeTopologyIslandTest` | 9 | energy ledger 0.5 to 16 %, a component ledger 2.7e-3 |
| `SteamTurbineConnectionTest` | 3 | energy residual 4 412 and 127 514 J against 2.5 to 3.5 J |
| `ColumnTagsTest`, `LoadHoldTest`, `VirtualJunctionHoldupTest` | 12 | moved values and ledgers |

**The replay of the owner's save, 100 s (run 53 against run 52, the commit).**

| | Run 52 | Run 53 |
|---|---|---|
| Holds | 0 | 42, all `round deadline`, all island 1496 |
| Failed Newtons | 22 | 0 |
| Island 1387 (the furnace): slices | 165 | 886 |
| Island 1387: Newton iterations per slice | 8.6 | 17.9 |

Island 1496 never commits past tick 13 159 (19 931 in run 52). The column's port never opens in run 53 (valve target 0 throughout), so the furnace is not fed and the two runs are not the same scenario from there on. Five islands end `REVALIDATING` where run 52 has them `FULL`.

**What the trial does and does not show.**
- Measured on this form: convergence is worse where it was measured (iterations per slice doubled, three new holds or stalls in the gates, one island held for the whole replay), and better nowhere. No dry vessel was seen.
- Not a clean verdict on a native vessel form: the conversion at every entry restates a buffer to fill its volume without booking it (260 of 7 032 entries in the replay, 9.8 t net, 2.65e4 kg in absolute moves), and the energy field changes from `m h` to `m u`. The ledger and closure failures above are the conversion's at least in part. Which failures are the form's own is not separated.
- Candidates, not checked: the rate solve holds every vessel at a fixed pressure, so nothing balances a line after a valve moves (the port that never opens, island 1496); the balanced start has no junction to balance (`JunctionSeedingGateTest`).
- A real change would need, beyond the swap: a start and a rate solve that find vessel pressures, the ledgers on the vessel's energy form, line contents as saved inventory, and every stored reference moved.

**Conclusion.** Junctions stay as they are. The owner's question is answered for this form: the code for the swap is small, the consequences are not, and the special cases did not get easier.

## A measurement: a line's tees as junctions and as placed one-block tanks

The owner asked how a plant performs with a real vessel in place of every junction, with no phase-aware outlets ("Measure it"). Unlike the trial above this is native: the tanks are placed blocks and real stock, nothing is converted. The sub-thread built one rig twice in a scratch test class (kept in `tmp/drum-hold/vessel-tees/`, git-ignored); no production code changed.

**The rig (read from the built graphs).** A supply, runs of ten 1 m pipes of 0.05 m bore, three tees, a dead leg with a shut valve on tee 2, a regulating flow valve and a sink at the ambient. Form J: the tees are pipe joints; tees 1 and 3 are straight joints and merge into their runs, so only tee 2 is a junction (two more junctions stand at the valves in both forms). Form V: three closed one-block tanks of 1 m³, placed empty, every pipe on a side face (a tank's side faces draw the whole mixture, `PhysicalFluidTopology`). Scenario: start as placed, double the valve's target, shut it for 60 s, reopen.

**Measured (the sub-thread's run; six worlds, no hold in any).**

| World | Start: slices; substeps accepted / rejected; Newton iterations; time to 1 % of the target | Later target changes | Closure, mass |
|---|---|---|---|
| water 300 K, J | 1; 1 / 0; 1; first slice | first slice, 4 to 7 iterations | 4.4 g of 0.25 kg passed |
| water 300 K, V | 35; 242 / 64; 2 303; 151 s | first slice, 4 to 5 iterations | 3.8 g of 2 992 kg |
| nitrogen, J | 1; 1 / 0; 1; first slice | first slice, 4 to 8 iterations | 23.7 g of 0.0125 kg |
| nitrogen, V | 7; 66 / 17; 768; 11 s | first slice, 3 to 13 iterations | 35 g of 8.39 kg |
| water 420 K (flashing), J | 1; 1 / 0; 2; first slice | first slice, 4 to 7 iterations | 3 g of 0.25 kg |
| water 420 K (flashing), V | 15; 100 / 32; 1 306; 51 s | 13 to 15 slices, 213 to 327 iterations, 36 to 46 s each | 9.1 kg of 2 016 kg |

**What the tanks do (measured).**
- They fill one after another and each becomes rigid when full: ticks 727, 1 827 and 3 027 for cold water. Until a tank is full nothing is pushed on past it.
- Full of liquid and rigid, a tank costs what a junction costs at a flow change: one slice, 4 to 5 Newton iterations.
- Holding two phases (the flashing case) every target change is a transient of its own, 36 to 51 s, because the tanks' vapour and liquid stocks move.
- Nitrogen heats on refilling a rigid tank (437 K at tee 3 during the shut): adiabatic compression, real, and not shown by a junction.

**Against the main thread's prediction.** Right: the staged fill, the lag, the two-phase cost. Wrong: no hold and no stall appeared, and a full rigid tank was no stiffer to solve than a junction on this rig. The rig is small (three tanks, one line); the furnace island and the hold classes were not run in this form.

**A side finding (read; the amounts are the sub-thread's candidates, not probed).** Both forms miss their mass closure by grams to kilograms, and both hold junctions at the valves. `TopologyChange` (line 113) carries an island's junctions across an edit with `PassiveNetwork.withJunctionStates`, which sizes each buffer again on its present state and books nothing (owner decision D46). A liquid buffer of 9.8 kg that holds vapour at the next valve edit is sized down without a booking: the flashing case's 9.1 kg. This is the committed behaviour, not the measurement's. It also means the furnace outlets' 4 890 kg buffers of the owner's save would be sized again at the next edit of that island; the replay makes no edit, so it never shows this.

## The junction buffer sized again at an edit, diagnosed (no change proposed)

The owner asked for a diagnosis of the side finding above ("Diagnose it"). Reading and the tee rig's stored output; no run.

**Expected.** What a fitting holds does not change because a set point is edited.

**What the code does (read).** Every edit that replaces an island goes through `TopologyChange`. A vessel's contents must come through unchanged, or the event is refused ("Topology event changed stock"). A junction's buffer is not stock (owner decision D46):
- the replacement has the same lines as one original (a valve's set point, a filter on a dead leg): each junction keeps its state, and its buffer is sized again on that state by the mint's rule (`PassiveNetwork.withJunctionStates`, line 113 of `TopologyChange`). The reason is recorded there: a buffer sized on a nitrogen placeholder, 0.011 kg, was carried while 21.5 kg/s of water passed, and the island held (fuzz seed 145);
- the lines changed (a pipe added or removed): the junctions are minted anew from the island's balance.
Nothing is booked in either case.

**What that does.**
1. Mass between vessels is exact whatever a buffer holds: a junction passes on exactly what it receives in every step (the mass pin, `ConservativeTransport.pinnedFlows`). Read, not measured apart.
2. A buffer's contents are material in transit. Sized down, part of it is gone; sized up, more of the stream's present mixture stands in the fitting. In a steady stream no vessel ever sees a difference. During a change of composition or temperature the part of it standing in the fitting is cut or stretched by the size ratio.
3. Measured on the tee rig: the nitrogen tee's buffer goes 0.0264 to 0.0330 kg at the target edits; the hot-water tee's 9.05877 to 9.05964 to 9.05932 kg. The flashing tank world's closure, which counts buffers as stock, misses by 9.05 kg, the mass of one liquid-sized buffer (9.06 kg): a candidate for a valve junction minted on liquid and sized again on a flashing state; the junction's own masses were not printed.
4. A fitting's lag depends on the island's edit history. The owner's furnace outlets hold 4 890 kg because they were sized on cold liquid and the island has not been edited since: a 58 s lag. After any same-lines edit while hot they would hold about 84 kg: about 1 s. The replay makes no edit, so it shows only the first.
5. Tags are rescaled with the buffer, so its contents per kilogram stay.

**Options (none recommended for building).**
- Leave it. D46 works as decided, the vessels' books are exact, and P2's second part makes the furnace's reading independent of the buffer. One sentence in the code guide's "Junction buffers are not inventory" pitfall would say that a fitting's lag follows the last edit.
- Size the buffers at every slice as well: the lag would be the same whenever the player edited, but transit material would be cut continuously. This is P3's first form, which failed ten tests on exactly that.
- Never size again at an edit: the buffer keeps its mint's size for good, and the hold of fuzz seed 145 returns.

**Proposal.** Leave it, and add one valve edit to P2's review replay, so the furnace buffers' size before and after is measured on the owner's save.

## P2 built and replayed: the fired coil's local solve

Built by the P2 sub-thread on section 4 of `FURNACE_OUTLET_PLAN.md`, committed on its own branch (`e2b7e84b1`) and merged here (`47720d100`, owner: "Merge it"). The main thread read the diff and replayed the owner's save.

**The rule as built.** A fired coil reads its set enthalpy at the pressure its outlet has in the step, on a parabola through three pressures sampled with its curve (`PassiveStepSolver.setParabola`, `CURVE_SPAN` 0.2). Where it delivers into a sized junction it also takes the heat that puts that fitting on the set point within the step: its share of the fitting's inflow times `(m_J/dt)(h_set(P) - h_J)`, clamped to the stream's own rise either way and to the duty's headroom planned at the start. The row, the block Jacobian and the booking read one function (`StepEquations.sideHeat`).

**Changed against the first plan, each found before or during the build.** The straight line became a parabola (check 1, run 52: the line misses by 0.15 K at 50 kPa). The fit is a coil's share of its fitting's inflow (the P2 thread, from the junction's row: two coils into one fitting would have alternated). The fit is bounded by the planned headroom (the P2 thread's rig: with the cap planned on the sum a moved step took 1.008 to 1.013 of the duty).

**The sub-thread's rig (`FiredCoilOutletTest`, 11 tests).** After a 56 kPa rise within one step the fitting ends at 519.9999 K against 520 K; the committed law gave 521.92 K. Two coils into one fitting: within 0.0002 K, no alternation. A coil at 95 % of its duty: the heat passes the duty only by the stream's own change in the step (0.13 % and 1.06 %). Its selection: 516 `test` classes and 13 hold-gate classes pass; no existing test moved.

**The owner's save, 100 s (runs 54 and 55 on the merged code against run 52; main thread, measured).**

| | Run 52, before P2 | Runs 54 and 55, P2 |
|---|---|---|
| First coil's outlet with the feed above 100 kg/s | 637.29 to 639.97 K | 638.15 to 638.16 K |
| Flowing slices more than 0.05 K off the 638.15 K set point | 57 of 59 | 3 of 64 |
| Idle before the feed | 637.2 K | 638.15 K |

The three slices left: 36 and 41, where the outlet's pressure stands 70 to 80 kPa higher for one slice as the feed starts and steps (the pump's speed jumps from 0.10 to 0.40 and settles at 0.34). The fitting's contents flash hotter at that pressure (639.91 and 639.14 K) and the coil takes no heat in those slices (0.00 MW): it cannot cool. And slice 37, 0.06 K under. After the feed stops the heater is boxed in at 700 kPa and 648 K, above its set point, with no heat taken, as before P2.

**Cost.** Run 55: 165 slices, 166 attempts, 1 282 Newton iterations, no hold (run 52: 173 attempts, 1 411 iterations). The extra curve samples: 37 pairs in the run, 2 to 3 ms each. Run 54 had three `round deadline` holds on the furnace island (slices 107, 108 and 122, each 2.0 s with about 30 ms in the Newton); run 55, the same solver code with a timing probe, has none and no slow slice. Not reproduced; the cause is not located (the same kind as the late results diagnosed for island 1387 earlier in this review).

**Not measured.** The buffers' size across an edit of the furnace island: the scratch edit matched none of the island's valves (pipe ids are not device ids), so no edit was made.

**Open, one remark from reading the diff.** Where a fired coil delivers into something other than a fitting, its heat can be slightly negative if the outlet's pressure rises past the point where the stream already meets the set point; the committed three-argument law has the same property for an inlet that changes within a step.

## The one-slice spikes left after P2, diagnosed (no change made)

The owner asked for this beside the plan for the other heat controls. From runs 54 and 55 and a reading of `ShaftTrains`; no new run.

**Expected.** When the column opens its feed valve, the feed pump speeds up to what the valve's flow needs, and the pressure behind the valve stays about where it was.

**What the code does.**
- Measured (run 55, the furnace probe's own line): the pump is a centrifugal pump on flow control with a set flow of 0.194 m³/s, more than the column asks for. Its speed share is 0.100 while the valve is shut, 0.402 in the first slice after the valve gets its first target (24.6 kg/s), then 0.340; at the next target (51.1 kg/s) 0.430 for one slice, then 0.384.
- Measured: in each of those first slices the pressure behind the valve, which is the whole furnace island's, stands 70 to 80 kPa higher (251 to 334 kPa, 251 to 322 kPa), and the coils' outlet fittings flash to 639.91 and 639.14 K with the coils at no heat.
- Read (`ShaftTrains`, lines 183 to 211 and 1143 to 1145): at each island dispatch the motor asks for the speed that delivers the pump's own set flow at the head booked in the last slice (`Duty.flowSpeed`), unless a flow valve in the pump's series regulated in that slice: then the speed is trimmed to leave a margin on the valve and never rises (`Duty.trimSpeed`, owner decision D4 of the pump and valve work, "Drive trims the valve"); a shut valve asks for the lowest speed.
- Candidate (the two rules fit the speeds; which rule decided each slice was not printed): in the slice where a target appears or rises the valve opens wide and does not regulate, so the next speed comes from the set-flow rule and overshoots what the valve needs; one slice later the valve regulates on the excess head and the trim pulls the speed back. The pressure bump is that one slice of excess head.

**Why P2 cannot remove it.** The fitting's contents are hotter than the set point at the higher pressure and the coil's only move is no heat. `FURNACE_OUTLET_PLAN.md` section 5 names this limit.

**Options (the owner's; none built).**
- A. The speed asked in a slice whose series valve has a mass target is the one that gives the valve's target flow with the trim's margin, not the pump's set flow. It needs the line's resistance at the new flow, which one booked slice gives only on an assumption (loss with the square of the flow above the static rise). Removes the bump; a change to the pump and valve rule D4.
- B. Limit how far the speed may rise in one slice. A smaller bump over more slices; one more constant that the physics does not force.
- C. Leave it: one slice of 1.0 to 1.8 K at each feed step, at the furnace outlet, on this plant.

## A condensing air cooler's cycle on a temperature target, diagnosed (no change made)

Found by step 0 of `HEAT_CONTROL_PLAN.md` (its rig A); the owner asked for the diagnosis ("Diagnose the cycle"). From the step 0 output (`tmp/drum-hold/heat-control-step0/`, git-ignored) and a reading of `HeatControl.setting` and `HeatCurve.lowestEnthalpyAt`; no new run.

**The rig.** Steam at 0.217 kg/s through a 5 cm inlet stub into an air cooler, on to a fitting and a sink. The cooler's pressure is not held by anything: it follows how much the cooler condenses. The target is 391.3172 K, half a kelvin under the saturation temperature at 190.5 kPa.

**Expected.** A condenser held at an outlet temperature under a floating pressure settles where the saturation temperature equals the target: it condenses a part of the steam, and that part sets the pressure. On a plateau the temperature fixes the pressure, not the heat.

**What the code does (measured: three steps of every interval, the same before and after any change).**

| Step | Outlet's pressure | Saturation there | Target against it | Planned effort | Heat | Outlet |
|---|---|---|---|---|---|---|
| 1 (1 s) | 187.1 kPa | 391.26 K | 0.06 K above: vapour | 0.0006, louvers shut | -2.0 kW | 391.26 K, 96 % vapour |
| 2 (2 s) | 193.7 kPa | 392.35 K | 1.03 K below: liquid | 0.0012, louvers shut | -3.7 kW | 392.35 K, 99.8 % vapour |
| 3 (2 s) | 121.9 kPa | 378.37 K | 12.9 K above: vapour | 0.1618 | -479 kW | 378.37 K, 5.8 % vapour |

The interval ends on step 3, so the page shows 378.37 K against 391.32 K, 12.9 K under, in every interval.

**Why (read, and the numbers above fit it).** The controller turns the target temperature into an enthalpy on the stream's curve at the pressure the step starts at, and for a cooled side a plateau's temperature names its liquid end (`HeatCurve.lowestEnthalpyAt`: "a stream cooled to its saturation temperature is all condensed there"). So where the target is at or below saturation it asks for the whole latent heat, and where it is above it asks for a few kilowatts of sensible heat. The cooler's own heat moves its pressure by 70 kPa, and the saturation temperature with it by 14 K, across the target. Each plan reads the state the last one made and lands on the other side. The wanted heat is a jump of the latent heat (about 2.2 MJ/kg, 479 kW here) at the pressure where saturation equals the target; a controller that plans before the step cannot stand on a jump.

**Where it applies.** A pure or narrow-boiling stream, a target inside the range its saturation temperature sweeps, and a pressure that follows the condensing. Rig B of step 0 has the pressure held by a restriction and settles within one interval. A mixture's curve has no flat plateau, so its target names one enthalpy and there is no jump (read, not measured here).

**Options (the owner's; none built).**
- A. Solve it in the step. The form of `HEAT_CONTROL_PLAN.md` section 3 reads the wanted heat at the outlet's pressure in the step; across saturation it must be a steep ramp instead of a jump (a band of saturation temperature, an assumption the physics does not force), so that the step settles inside it: a part condensed, the pressure where saturation meets the target. This is H1 of that plan plus the ramp.
- B. Leave the controller and say it on the page: a target inside the stream's condensing range under a floating pressure cannot be held; hold the pressure (a restriction or a back-pressure valve behind the cooler) or set the target under the lowest saturation temperature the side can reach. A status word and a hint, no solver change.
- C. Leave it as it is.

## The first step of an interval on a velocity-capped line (diagnosed 2026-11-24; the fix in build)

Found by the build of `HEAT_CONTROL_PLAN.md` section 9 on its rig A (steam through a 5 cm stub into a condensing air cooler). The build thread traced it (`tmp/set-point-plateau/SECTION9_FIRST_STEP_TRACE.md` in its worktree, git-ignored); the main thread read the trace and `PassiveStepSolver.replayStart`.

**Expected.** An island that stands still starts each interval from the state it ended the last one in, so the first step converges as every later step does.

**What the code did (measured by the trace).** The stub is at the 100 m/s cap: its law flow is 1.116 kg/s and it carries 0.217 kg/s (`saturated`). The unknown of a line in the step is the law flow. At the start of an island job `replayStart` puts the committed transported flow, 0.217 kg/s, in as the law flow (lines 328 to 329, "the law flows' stand-in"), which is on the knee of the cap and 5.1 times too small. Every other unknown starts within 4e-16 of the last converged solve. The first Newton step then moves the stub's flow from 0.217 to 0.554 kg/s and the cooler's outlet from 186.08 to 173.6 kPa, past the ramp's end; the outlet fitting goes all vapour, the active set drops its liquid, and the attempt stalls. Smaller steps (0.5 or 0.125 s) converge on a fitting laid out as vapour only at 374.3 K, 16.7 K under its saturation temperature, and are accepted, booking 6 to 10 kW against 26.5 kW. Ruled out by the same trace: the ramp's refit at the interval start (0.00025 K) and the differenced pressure column (0.19 Pa, inside the ramp).

**Two defects, both older than section 9.**
1. The stand-in for a capped line's law flow at a job start. Any line near or at the cap starts each interval off its solution; a line under 1 % of its cap is unaffected to the bit.
2. A step can be accepted with a node laid out without a phase it needs: here vapour 16.7 K under its dew point, after the passes added and dropped the liquid in turn.

**Fix of 1 (the main thread's decision, in build).** The transported flow is a one-to-one function of the law flow, `q = L (1 + (L/c)^8)^(-1/8)`, so the start takes the law flow that transports the committed flow: `L = q max(1 - (|q|/c)^8, 1e-6)^(-1/8)`. The floor keeps the inverse from losing its digits where the line is deep in the cap: the law flow then starts at 5.62 times the cap, where what the line carries is within 1.3e-7 of the cap and almost flat in the unknown. No saved format changes; the start remains a function of the committed interval alone.

**Defect 2: read, not changed in this batch.** Measured by the build thread on the replayed 0.5 s step (`SECTION9_FIRST_STEP_LAYOUT.md` beside the trace): pass 1 (gas and aqueous) fails; `foldedIterate` (`PassiveStepSolver` line 641) folds the fitting to gas only from the failed iterate, which was all vapour; pass 2 converges at 374.32 K; the phase check's flash at that state says liquid and adds the aqueous phase back; pass 3 fails from the same start and the refutation rule of decision D39 B (line 639) records the aqueous phase as refuted; pass 4 (gas only) converges, the record masks the check, and the step is accepted. So a refutation record can outrank the phase check's verdict at acceptance. The same rig on manual fans at the same air share starts cleanly from both a fresh and a replayed solver, so this needs a start far from the solution on a steep row. After the fix of 1 the build counts whether rig A still reaches such a step (expected none). A change of the rule (a converged pass that leaves an omitted phase unstable is a rejected trial step) touches every island's acceptance and needs its own campaign; it is left as an open item.

## A set point on a plateau solved in the step: built (2026-11-24; the build thread's branch, not merged yet)

`HEAT_CONTROL_PLAN.md` section 9, built by the build thread on `refs/heads/claude/heat-control-step0-7331a9` (`0e8683651` the start fix above, `ff720a9ce` section 9, `c15db5b40` the read-back); the main thread read the three diffs. The numbers are the thread's runs of `SetPointPlateauTest`.

**Expected.** A condenser or a boiling coil held at an outlet temperature under a pressure that follows its own heat settles where the saturation temperature meets the target, with a part of the stream condensed or boiled; a single-phase stream is held at its target through a change of flow or inlet within the step.

**What the code does now.** An air cooler on an outlet temperature takes, in every evaluation of the step, the cooling its target wants at the step's own flow, inlet and outlet pressure, between the louvers shut and the most air its fans give (`AirCooled.heat`), the form of the fired coil's P2. On a plateau the target's enthalpy is a ramp over 0.25 K of saturation temperature either side (`SetPointRamp`, decision E4), for the air cooler and the fired coil alike. The plateau is fitted where it is nearly straight (the owner: "it's not linear"): `1/T_sat` against `ln P` and the two end enthalpies against `ln P`, through samples at half, one and two times the start pressure. After each accepted step the air share that made the booked heat is read back (`AirCooled.readBack`) for the page, the fans' power and the next step's start; a read-back within the valves' deadband of the standing share stands, so a plant that stands still keeps its graph.

**Measured.**

| Case | Before (step 0) | Now |
|---|---|---|
| Rig A: condensing steam, the pressure following the condensing, from 101 kPa and from 195 kPa | a cycle for good, the outlet 13 K under the target at every interval's end | saturation 0.227 K from the target, 4.7 % condensed, 186.08 kPa, the same every interval; the ramp engaged in the first step |
| Rig B: condensing steam, the pressure held | -0.30 K at the end of the interval of a change | 0.0000 K |
| Water, flow +20 % | +0.09 K | 0.00000 K |
| Water, inlet +10 K | +1.01 K | 0.00049 K |
| Boiling coil (water at 3 bar through a restriction) | not measured | 0.247 K from the set point, 0.6 % boiled, the heat repeating to 0.05 % |
| Full fans | the actuator's limit | the booked heat is the law's at the most air, to every digit; the limit reads HIGHEST |

The plateau's fit over the octave, water at 122, 190 and 300 kPa, nine points: saturation temperature within 0.0011 K (the stop line was 0.05 K), the end enthalpies within 0.053 K (liquid) and 0.036 K (vapour). `FiredCoilOutletTest`'s 77 printed lines are those of P2's run; no reference moved in the selected classes (`test` 471 classes and 3,034 tests, `holdGates` 96 tests, `equipmentGates` 347 tests).

**Done differently from the plan.** The side samples for the plateau are drawn in Clausius-Clapeyron windows of 10 K either side of the estimated saturation temperature, falling back to P2's parabola where a window leaves the numerical box or holds no plateau. The air share is not only a reading: it seeds the step's start, so the plan keeps a share that was read back under the same control and forecasts it only for the first step under a new one. The deadband is the valves' (1e-3): a settled interval's steps move the share by up to 4.5e-4 of itself.

**Left.** In the interval of a set point change rig A still rejects steps (4 from the low start, 1 from the high): the change itself, not asserted. The island certificate compares no heat law and no existing test certifies an island with an air cooler; graph identity is asserted instead. A fired coil's firing is still planned at every step start (not measured). The refutation record that can outrank the phase check (above) is open.

## The exchanger's fitted bypass on its mixer's arriving streams: built (2026-11-24)

`HEAT_CONTROL_PLAN.md` section 10 (the owner: "you still have heat exchanger bypass to deal with"), built by the build thread (`67fe3eeaf`), merged into the batch branch (`0a9d47ec4`). The main thread read the diff; the numbers are the thread's runs on the paired station of `ExchangerCouplingTest` (water both sides, 5 s slices; `tmp/exchanger-bypass-verify/` in its worktree, git-ignored).

**Expected.** A bypass station holds the temperature of the mixed stream at its mixer while the exchanger has the duty and neither valve is at its stop, through a change of the feed's flow or temperature or of the other side. It sets the split, not the flow through it.

**What the code did.** Once per slice it forecast the share of the feed that must cross the exchanger and gave the two valves fixed mass flow targets summing to the feed of the slice's start. Measured: a source 20 % higher raised the feed by nothing (13.66977 kg/s to the last digit); after a change the valves stood to five digits while the mixer was 1.2 to 2.7 K off for 8 to 18 slices, because the forecast took the legs as instant and the fittings between the split, the body and the mixer hold fluid (9.5 to 88 kg each on the rig); at a stop the side's limit read NONE.

**What it does now.**
- In the step, the regulating valve's row is the energy balance of what arrives at the mixer: the sum over the connections flowing into the mixer of `q_i (h_i - h_T)` is zero, `h_T` the target's enthalpy at the mixer's pressure (section 9's parabola, or its ramp on a plateau). The mixed inflow is on the target in every evaluation, whatever lags upstream; no heat law is in the row. For a duty the row is the side's heat itself.
- One leg regulates, the other stands open, so the feed follows the line. The plan chooses the regulating leg (the bypass first; a leg that stood open short of its target hands over), gives the Newton its start from the legs' own outflows, and stands in as a mass target where the row cannot be formed (the arriving streams within 1 kJ/kg of each other, `MIX_AUTHORITY`).
- The forecast (`pairedPassageShare`, `ExchangerRelay.passageShare`) and the exception that let an upstream station raise the pinned feed are gone. The valve's mass target is read back from the booked flow after the step, standing within the valves' deadband, and the side's limit follows the valve's stop.

**Measured: the mixer's miss, slice 1 / slice 2 / worst, K.**

| Case | Before | Now |
|---|---|---|
| Feed source pressure +20 % | none: the feed did not rise | -0.73 / -1.34 / 1.34 with the bypass shut and the limit HIGHEST; -0.002 in the first slice the row holds throughout (slice 4) |
| Feed source pressure -20 % | +0.42 / +1.07 / 1.32 | +0.0003 / +0.0003 / 0.0005 |
| Own inlet +10 K | -0.52 / -0.83 / 1.20 | 0.0004 |
| Other side's inlet +10 K | +0.01 / +1.36 / 2.66 | 0.0004 / 0.0004 / 0.0005 |
| Other side's flow -20 % | +0.01 / -0.20 / 0.47 | 0.0004 |

Steady: within 0.0005 K, no cycle, no step rejected, the same valve object from slice to slice. A duty target: held to 0.00000 %. The feed after a source 20 % higher: +15.5 % in the first slice, 2.3 % over its settled value at slice 6, within 0.6 % from slice 7. Cost over 24 steady slices: 144 step attempts either way, 93 Newton iterations against 180 on a mass target (why fewer is not known). The row's Jacobian agrees with a difference of the residual to 6 digits on every kind of column. Selected classes: 606 in `test` (3,720 tests), `holdGates` 96, `equipmentGates` 25, all pass; one named pin moved (`aSlicePlanCountsTheHeatCurvesItAsksForAndSamples`: outlet 5 to 3, duty 4 to 2 curve calls and samples).

**The feed +20 % case.** With a quarter more feed the fittings between the body and the mixer still deliver the old, colder mix for two slices (the 88 kg fitting where the rig's legs meet starts at 322.9 K), so the row asks the bypass for less than nothing and the valve stands shut: the limit of the actuator, shown as such. The body's own outlet is above the target in those slices (the thread's correction of the main thread's reading).

**The way there (three forms measured).** Stage 1, the share planned per slice from the legs' outflows: the feed free, but the mixer 0.8 to 4.3 K off in the slice after a change. Stage 2 on the legs' own streams: the row exact, the mixer still 0.3 to 2.0 K off, because the fittings behind the body hold old fluid when the flows change. Stage 2 on the mixer's arriving streams: as above. Two defects the last form exposed were fixed with it: the hand-over fired on a leg that was shut, and the row was dropped in the slice after a stop.

**Left.** The unpaired fitted bypass (one valve) names no product tap, so no row forms and it stays on the per-slice mass target (read, not measured). On the rig the legs meet before the mixer through a cross connection that a built station does not have; no built station was measured. Nothing of this was seen in a client.

## The final lane (2026-11-24, on `86ce28b2d`)

Run once by the build thread: `bash tools/merge-lane/lane.sh head`, exit 0. Its output is in the build thread's worktree, `tmp/final-lane/head` (git-ignored; the campaign stamp in `tools/merge-lane/logs/steps.json` names the folder). The baseline is the lane on `f9f36a985` (2026-11-23), which held none of the drum hold, cracking, fence or heat control code. All numbers below are measured, from the two lanes' reports and `tools/merge-lane/compare.mjs`.

| Step | Result |
|---|---|
| Tests | 4,365 run, 0 failed: `test` 644 classes, `holdGates` 9, `equipmentGates` 36; `columnGates` none selected; the three equipment methods of `main` on the left-out list not run |
| Regression chain-100 | exact: deviation 0 in moles, temperature, phase fraction and flow |
| GameTests | 142 pass |
| `MIXED_GAS_COST` | newtonSolves 313 → 310 |
| Junction lines | 33 in both lanes; the integer counters identical on 29 (three 5 s mixed gas cases one solve fewer) |
| Campaign | refused 0; two new holds counted, two class moves (below) |

A printed line that moved: the liquid junction's end mismatch at 0.1 s intervals, −2.2e-15 → −5.5e-9 kg/s on 54 kg/s and −6.7e-15 → 5.5e-10 kg/s on 4.8 kg/s. The 5 s lines stood at 1.4e-9 and 9.2e-9 kg/s on the baseline already; the junction share stays under 5e-15 in both lanes; the test passes. Not diagnosed.

| Campaign (watch seeds) | Clean, baseline → head | New holds in the lane | After the one replay alone | Newton solves | Newton iterations |
|---|---|---|---|---|---|
| cold random (14) | 9 → 8 | 431 F | 431 clean: not counted | 37,618 → 44,402 | 298,156 → 354,398 |
| bundled random (13) | 6 → 4 | 12 F, 707 F | 12 clean: not counted; 707 held again: counted | 8,494 → 7,996 | 58,514 → 45,218 |
| coking random (2) | 1 → 0 | 15 E2 | not a budget class: no replay; counted | | |

No seed that held on the baseline is clean now. A held seed stops at its first hold, so part of the bundled counters' fall is seeds 12 and 707 stopping early. The cold counters rose 18 % (solves) and 19 % (iterations) with the same five E5 holds; a report totals its seeds, so no seed is named. Not diagnosed.

### Bundled 707: an island at rest passes the wall deadline (new, counted)

- Expected: island 33 is three tanks at 393 to 402 kPa joined through one tee. Its four generator lines stand closed: the generators are at 340 to 395 kPa, under the tanks. The tee's three lines carry 4e-10 to 8e-9 kg/s between tanks of 47 to 67 kg. Nothing drives the island; it rests.
- Baseline: the seed ran to its end (tick 13,068), the island FULL, no hold.
- Head: the interval from tick 12,395 passes the wall deadline, at the same tick in the lane and in the replay alone. An island that is at rest by its physics costs a round's budget.
- Cause: not found. The lane's trace gives the end state and no attempts.
- Read and ruled out: the rest gauge's path search (`2fca732de`) reads rest more often than before, never less.
- Candidates, not checked: the step controller's growth hold (`b02b2e66f`) keeping the step under a size refused early in the interval; a moved trajectory (every fix of this batch that a plain tank and pipe world reaches changes the steps before tick 12,395).

### Coking 15: a singular Jacobian at every step size (new, counted)

- Expected: island 26 carries crude at 753 K from a generator through a filter and two tees, 0.60 kg/s in, 0.58 kg/s to a void and 0.03 kg/s into a tank. Two tanks stand at 662 and 667 K with 2.8 and 2.2 kg of coke; the line from the 662 K tank to the feed tee is closed (`blocked=3` in the trace). A steady hot flow with slow coking.
- Baseline: the seed ran its 240 slices (tick 25,410), the island FULL.
- Head: from tick 16,237 every step size ends in "Singular Newton Jacobian: Sparse LU rejected a singular matrix" at active-set pass 0, 20 times; the refinement is exhausted.
- Cause: not found.
- Candidates, not checked: the cracking changes of this branch, whose batch ran no campaign (the plug's exact slopes `ae7f0aa58`, no cracking pass on a still pipe `decdf530f`, cold streams `c761d4bc4`); the island holds a hot, still, closed pipe, the case `decdf530f` changed. Coking 77 holds in this class on the baseline and here.

### Class moves (both seeds held on the baseline, at the same tick and island)

- Bundled 145, tick 2,567: wall deadline → "Substep refinement exhausted: Invalid inventory volume/energy/level height" (27 of its rejections; 13 state change, 7 line search stalls, 2 iteration limits).
- Bundled 941, tick 1,858: wall deadline → "Interval substep limit": 7.49 of 12.8 s advanced, 972 steps accepted, 52 rejected, the last a phase/device active-set cycle.
- Reading (not measured): the interval now reaches the refinement's own end before the deadline. Not replayed: a seed that is worse is not replayed alone.

### The replay's other lines

`LANE_SEEDS=12,431,707 bash tools/merge-lane/lane.sh head campaign` runs the three seeds on every harness. Bundled 431 held on a Newton iteration limit (F on the baseline; on its line). Coking 431, never run before, held on "Newton iteration limit at residual 9.996e-4": it joins `coking-random` in `tools/merge-lane/campaign-seeds.txt` (upkeep: a seed that holds in any run joins its line).

### Judgement (the main thread's; the owner: "finish the job and get this worktree merged without my intervention")

- The tests, the chain and the GameTests pass. The branch merges.
- Bundled 707 and coking 15 are defects, not capability limits, and they are new with this branch. They merge as open items: the lane rules allow one replay of a held seed and no trace, bisect or second lane, and reading the trace and the code did not find either cause. Their next measurement is the next final lane's.
- No cause above is stated beyond its label: measured where a number stands, candidate where named so.

## After the merge: the two new holds and the test worlds, first reading (2026-11-24; nothing run)

The owner: "Yes, diagnose", and "old testing world may become obsolete after recent updates, check that aspect as well". Everything here is read from the lane's reports, the code and the git history.

### The campaign's worlds

- **The wall budget is out of date (read).** Both fuzz harnesses (`tools/unified-thermo-port-forms/hold-fuzz-bundled` and `hold-fuzz-cold`, `HoldFuzzTest`) hold an island at 2 s of wall time, 1.5 s soft. The game's default is 3 s and 2.25 s since `784a35a22` (owner, 2026-11-18); that commit moved the test rigs and not the harnesses. Every class F hold of a campaign since then is counted at two thirds of the game's budget: bundled 707 here, cold 431 and bundled 12 in the lane, the seven F holds of the baseline. The 15 archived campaigns the watch list was drawn from ran at 2 s too. Whether 707's interval ends inside 3 s is not measured.
- **The rest is the game's path (read).** A seed's world is drawn again at every run and placed through the real `PhysicalRegistry` and `IslandCoordinator`; no saved world is involved. Under coking the harness wires shafts, health, walls and reactions as `FluidWorldAuthority` does, without the electric stores, burners, flares and columns its worlds do not build; of the reactions' lines the one it lacks, `reactions.powered`, has the game's default. The cadence is fixed at 100 ticks where the game adapts it (the harness's stated choice).
- **What the worlds hold (read).** Tanks, generators, voids, pipes, pumps, compressors, filters and pressure valves. No exchanger, fired heater, air cooler, column, separator or control: the campaign does not reach this batch's heat controls or the fence.

### The saved test worlds

- A column test world builds its plant once, at the world's first load; a world made earlier keeps the plant as that version built it.
- Release 0.36.0 (`2ecd25052`, 2026-11-22) retired older equipment formats: facts schema 36 requires an explicit exchanger layout and a fuel receiver on a furnace burner; shape fields 18 require an explicit exchanger layout and a column's designer fields. `EquipmentConstructorBlockEntity.readDesign` calls `ExchangerBypass.valueOf` on an exchanger design with no `ExchangerBypass` tag, which throws (read, not run; it is the cause of `main`'s failing `constructorCorpusKeepsBuiltAndDormantConfigurations`). A test world saved before 0.36.0 is out of date in this sense.
- The owner's save this batch replayed (copied 2026-11-23) loaded in every replay on this branch's code. This worktree's `run/review-world/world` dates from 2026-11-18, before those changes; nothing of this batch ran on it.

### The two holds

- **Coking 15.** The baseline and the head print the same tank lines at slice 20 and differ slightly at slice 80 (tank 2's oil 14.45 against 14.58 kg): the trajectory moved between them, and the hold is at slice 149. Read and ruled out: the capped line's start (the void line carries 0.58 kg/s of liquid against a limit near 7 kg/s). Whether the baseline's code is singular on the same state is not known.
- **Bundled 707.** The baseline solved the island every slice (FULL is a solved interval, not rest); the head's interval from tick 12,395 passes 2 s. The trace holds no attempts.
- Neither cause is found by reading. The next step is the lane rules' own: minimize and trace the two new holds (`tools/floating-roof-tanks/campaign/trace`), 707 first at the game's budget.

## The two holds traced (2026-11-24; thread `hold-trace`, branch `claude/hold-trace-c236d8`, not merged)

Five runs, each seed alone on one thread: bundled 707 three times, coking 15 twice. No fix built. The thread's report and logs are in its worktree, `.claude/worktrees/solute-t2-ab78eb/tmp/hold-trace/` (git-ignored); its commits are `dc93bd973` (both fuzz harnesses hold at the game's default budget, 3 s and 2.25 s) and `995ac582e` (the probes as `tools/drum-hold-replay/trace/hold-trace-probe.diff`). The main thread checked the harness diff, the two report lines and the dump lines quoted below.

### Bundled 707: not a hold at the game's budget (measured)

- At 3 s the seed runs to tick 13,068 with island 33 FULL, as on the baseline. The 2 s budget of the old harness was what held it.
- The interval from tick 12,395 is still the seed's costliest: 45 attempts (14 refused), 247 Newton solves, 29,880 residual evaluations, 64 % of the seed's; a quiet slice costs 3 attempts and under 120 evaluations.
- Expected: the tee between the three tanks holds 0.116 kg of liquid and a gas bubble of 0.018 mol. Once the bubble is gone the tee is liquid, 0.4 kPa above the tanks' gas, and the island costs about 3 attempts a slice.
- What the code did (measured): the first accepted 4 s step removes the bubble. After it, the first pass of every step lays the tee out with a vapour slot its start state does not hold; that pass fails (line search stall, iteration limit, twice a singular Jacobian whose null vector is the tee's vapour amount), the active set drops the vapour, proposes it again, the proposal is refuted (D39 B), and the step converges without it: 4 passes a step, steps of 0.25 to 0.5 s, 1 s refused. At tick 12,495 the tee holds gas again and the cost falls back.
- Read, candidate: the slot comes from the start seeds (`StartSeeds.initialPhaseSeeds`: a vessel's layout with what is about to arrive); the refutation holds for one solve. Both date from October; nothing of this branch touches them.
- Ruled out (measured): the growth hold (`b02b2e66f`) works as written and saves refusals here; the rest gauge was not involved.
- Options, none built: A, a junction seeded on its own start phases; B, a refutation kept for the interval; C, no change, the interval stays a cost case. The main thread's choice: C now. It joins the open item on the refutation record.

### Coking 15: four empty Jacobian columns at a tee (measured)

- Expected: crude at 753 K passes tee node 3 to the void at 0.58 kg/s; the tee holds 0.0028 kg, so it turns over in 5 ms. When the line from tank 2 reverses, the tank's cracked gases (1e-4 to 1e-3 by mass in the arriving stream) enter the tee and leave to the void. Nothing here is a limit of the model.
- What the code did: the tee holds components 20 to 23 at 1.7e-22, 1.0e-21, 6.2e-22 and 3.1e-24 (scaled amounts). Their mixing rows stand at -1.8e-4, -8.3e-4, -7.7e-4 and -1.9e-6, the arriving shares. The Jacobian differences an amount column by 1e-6 of the amount, about 2e-28: no row moves, not at 1e6 times that step. The four columns have no entry, the rank is 210 of 214, the LU rejects the matrix, and every step size from 4 s to 7.6e-6 s starts from the same point and fails the same way: 20 refusals, the hold.
- Mechanism (read): the mixing row is `weight (n_i M_i / m - x_in,i)` (`PhaseLayout.junctionRows`). With `n_i M_i / m` near 1e-22 and `x_in,i` near 1e-4, the difference of two evaluations cancels below the row's rounding (2.7e-20). The step is `StepEquations.differenceScale` with `PhaseLayout.traceDifferenceScale`, from 0.7.0; no commit of this branch changed it. A moved trajectory met an old defect; which commit moved it is not measured.
- Options: A, difference an empty amount column again with larger steps; B, write the exact slope of a junction's mixing and normalization rows in its amount columns (`M_i / m (delta_ij - n_i M_j / m)`, and `1 / amountScale`), where the block sweep now differences them; C, seed a junction at the arriving share.
- The main thread's proposal: B. The rows are linear and rational in the amounts, so their slope is known exactly; the defect is in the Jacobian and B is in the Jacobian; it gives every amount column of every junction its diagonal whatever the trace; the residuals do not change, so conservation is untouched and results move only where a difference was inexact. A stays a difference across twenty decades; C moves every junction's start and leaves the column empty for an iterate that reaches a trace.

### Seen beside the two holds (the thread's; not followed)

- Measured: the equation gate's polish (tolerance 1e-11) stalls at 1.2e-11 to 1.3e-11 on the tee's enthalpy row, its rounding floor, and refuses steps that converged at 1e-9 (707, 4 refusals in two slices).
- Candidate: a junction's volume moved from 2.4e-4 to 2.0e-3 m3 between ticks 12,395 and 12,595 (0.018 to 0.218 mol of vapour).
