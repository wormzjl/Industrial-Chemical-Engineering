# WPS-1: the coking tanks' hold ("Newton line search stalled"), diagnosed

One replay of seed 4, alone, form C, 240 slices, 1 harness thread, with an uncommitted probe (`-Dwps1.probe`). It held as before: island 35, tick 2328, committed 2228, residual 7.127172782068758e-4. Seed 15 not replayed (below); seed 6 not run. No fix built.

**Expected (physics).** Tank 30 is rigid (wall capacity -1 m³: filled, so its wall row is V = 1 m³ at any P) and liquid-full: 935.92 mol, 753.076 K, **402 974 Pa, bubble 172 584 Pa** (230 kPa above it: compressed liquid, not on its bubble line). At the interval start the solid part turns **7.117 kg** of fines into coke (not 0.008 kg: the `COKING_TANKS` line reads the certified base). 6.06 mol of heavy cut leave the liquid (-7.66e-3 m³), the coke takes 5.93e-3 m³: the contents shrink by 1.69e-3 m³ (1.7e-3 of the tank). The coke's heat (0.5 MJ/kg, endothermic) takes 3.56 MJ: about -1.3 K. The liquid's compressibility, read from the speciation exchange one slice earlier (+5.6e-4 of volume raised P from 261 to 394 kPa), is about 4.2e-9 per Pa. So 403 kPa of margin takes up the 1.7e-3 shrink, and the cooling takes about 7e-4 more. The tank should fall to its bubble pressure (about 172 to 175 kPa) and open a gas space of about 1.4e-3 m³ (0.14 %, about 0.04 mol), 1.3 K cooler. Liquid, gas and solids: the model can show this state. It is no capability limit.

**What the code did.** `PassiveIntervalSolver.solveKept` → `InventoryEquilibrium.conversions` (the tank now holds solids, so it "may convert") → `refresh` → `solve` → `passes` (pass 0, regime L) → `close` → `SparseNewton.solve` on the liquid-only layout. The `SoluteExchange.solid` TP restate was 0.99831 m³ against the 1 m³ wall, and its U was 3.56 MJ above the inventory's. The liquid alone cannot fill the wall at any positive pressure: a liquid-only root needs about -170 kPa. The Newton stalls at the pressure floor: T 751.758 K, **P 1.007 Pa**, V 0.999287 m³. Rows: wall -7.127e-4 (the held residual), energy -8.86e-5 scaled (U 71.9 kJ short), every component row 0. `passes` folds the failed iterate, finds regime L again and rethrows. A failed closure proposes nothing (D28 A', D39, D40 A), and the phase check that would add the gas runs only on a converged candidate. `refresh` names the node and rethrows. This is outside the substep catch, so `ProcessSolveJobs` gives "HELD:".

**This batch's or older.** The mechanism is older: the rigid rule (2026-11-10) together with "a failed closure proposes nothing" in the refresh's pass loop. Any interval-start refresh that shrinks a rigid, liquid-full vessel by more than about κ·P (1.7e-3 at 4 bar) holds it. The steps do not hold: their controller halves, and the phase check runs on each converged step. So a full tank that cools or drains crosses its bubble line one step at a time. The trigger is this batch's. Before WP4c, nothing shrank a rigid full vessel by a finite jump at the interval start. The same kind of jump: WP4c's solid part, WPK-2's account part (`InventoryEquilibrium.solve`), and WP4d-4's dry salt (NH3 + HCl to a solid, which shrinks). Not checked: crystal freezing through `VesselCrystals`' joint closure. The brief's candidate 1 holds, with these corrections: not on the bubble line, 7.1 kg not 0.008 kg, and `conversions`, not `completed`. Candidate 2: the speciation part ran in all three exchanges (acid chloride given back as HCl, +2.7 mol in the first), but it expands the contents and does not fail. Candidates 3 and 4: the exchange did not throw. The rigid rule is the setting, not the defect.

**Seed 15, no replay.** Its printed fines (0.024 kg) are also the certified base, so they do not measure the exchange at 2137. The mechanism explains a hold one slice after the first coke. The 39 kg exchange at 2000 passed while the tanks still had margin (tank 6 had a gas space; tank 2's margin is not known). The next exchange shrank a full rigid tank past κ·P. Unverified: which tank, and by how much.

**Pre-step calls that make a numerical failure a hold** (all before the substep catch, `PassiveIntervalSolver` line 360; none has a smaller step to retry):
1. `implicit.ports`: the column port's `flashTP`. A flash failure holds.
2. `implicit.couple`: `ExchangerRelay.plan` per side. Not checked for solves.
3. `SoluteExchange.exchange`: the account part's closure; the speciation, salt and solid parts' `flashTP` (rethrown with the node, line 80).
4. `decideInlets` and `NetworkReduction.atRest`: reads only, no solve found.
5. `InventoryEquilibrium.conversions`: per vessel that may convert, closure and `VesselCrystals.settle`. **This hold.**
6. `InventoryEquilibrium.completed`: the same closure for every other vessel.

**Fix proposal (owner's choice; not built).**
- **A (recommended), in the closure stage.** In `InventoryEquilibrium.passes`, failed-closure branch: take a rigid (or taut) vessel whose failed iterate holds no gas, stands short of its wall (wall row < 0) and lies below its contents' bubble line (the TP answer at the iterate holds a gas). Seed it at its crossing on the inventory's own targets: `equilibriumAtVolume` at the inventory's U and wall volume, less the solids (the call `StepPhaseRules.crossing` makes, but on the inventory's targets, not on the failed iterate's). Then run the pass again in L+G. This covers every interval-start jump. It amends D40 A for this one condition, so the owner must decide.
  - Failure modes: the UV answer may not converge, and then the hold stands (rarer). A gas seed driven under `VANISHING_SHARE` is refused (A85), but only for shrinks below about 1e-6, where a liquid root exists anyway. D40 A's slush case does not return, because the seed is the engine's answer, not the iterate. A vessel with free water (L+A) needs the same rule for its gas. Cost: one UV flash and one closure for each such start.
- **B, in the exchange.** `SoluteExchange`'s solid, salt and speciation parts state the vessel by `equilibriumAtVolume` (the new U, the wall's volume) instead of a TP flash at the old T and P. The booked energy keeps its TP difference. This removes the three restatements whose volume is not the vessel's.
  - Failure modes: the account part and any other jump at the interval start are still exposed. A UV failure falls back to TP, and the hold returns. Cost: one UV flash for each exchanged vessel in each interval.
- **C (rejected).** Fill the harness tanks off the bubble line. The tank is already 230 kPa above its bubble line, and the game reaches this state (a pumped hot tank, rigid once filled).

**Counters that would move.** The holds of seeds 4 and 15 (and probably 6) go. Seed 4's COKING kg rises from 0 to at least 7.1. `phaseSeeds` (0 on seed 4) gains 1 for each such start; `newtonSolves` gains 1 to 2. `solidExchanges` and `certifiedAfter` do not change (the bed still grows each interval). A tools follow-up: the harness's `COKING_TANKS` and `COKING_SEED` reads give the certified base, not the state at the hold.

## Built: WPS-2 (option A, 2026-11-18)

The owner chose "A, closure stage". `InventoryEquilibrium.passes` seeds a rigid vessel once per solve. The condition: its pass holds no gas, gas is not in the A85 record, its failed closure folds back to the same phases, and the last iterate's volume (fluid and solids, `State.volume`) is below the wall's. The seed is `gasSpace`: `equilibriumAtVolume` on the inventory's amounts, its energy less the solids' at the pass's temperature, and the wall's volume less the solids', warm-started at the pass's T and P. There is no TP test at the iterate. Where the seeded passes fail, the first failure is rethrown. The crystal refresh's joint closure proposes nothing (`Closure.gasSpace` defaults to null). D40 A is amended in `2026-09-24-coolprop-low-temperature/D40_SEEDS_PUMP_START_UV_STEP.md`, and the code guide states it in `fluid-interval.md`.

Tests (`RigidGasSpaceTest`; `CertifiedReactionsTest.aRigidLiquidFullHotResidueCokesWithNoHoldAndOpensAGasSpace`):
- The hold's kind: 890.6 kg of oil (99 % heavy cut, 1 % light) in 1 m³ at 753.15 K and 307 015 Pa, 230 kPa above its 77 015 Pa bubble pressure. 6.943 kg of coke makes the TP restate 2.15e-3 short of the wall. Closed: 751.88 K (−1.27 K), 76 871 Pa (37 Pa under the bubble pressure there), gas 1.80e-3 of the volume (0.022 mol), one seed. Volume, energy and amounts are the inventory's.
- A shrink of 1e-4: liquid only, 279 626 Pa, no seed.
- A bag: the wall goes slack at 101 325 Pa (bubble 77 kPa), with no gas and no stall.
- Oil over free water, rigid, at 420 K and 667 kPa: closed at 418.52 K and 419 842 Pa with gas 1.58e-3, beside both liquids.
- The engine case: rigid residue at 753.15 K and 230 767 Pa (bubble 767 Pa), 30 s slices. First coke at 1.0 min, gas space from 1.5 min, no hold. At 2.5 min: 732.23 K, 374 Pa (its bubble pressure), 138.1 kg of coke, gas 4.46e-2 of the volume. Mass closes to −1.3e-16 and energy to 1.1e-16 relative, against the start plus the booked transfers.

## The stack (where the `Nonconvergence` is built; it carries no phase hold, so `at(node)` keeps it)

```
Newton line search stalled at residual 7.127172782068758E-4
  at SparseNewton.solve(SparseNewton.java:319)
  at SparseNewton.solve(SparseNewton.java:192)
  at InventoryEquilibrium.close(InventoryEquilibrium.java:246 on 95c4bd6b5)
  at InventoryEquilibrium$1.close(InventoryEquilibrium.java:144)
  at InventoryEquilibrium.passes(InventoryEquilibrium.java:188)
  at InventoryEquilibrium.solve(InventoryEquilibrium.java:143)
  at InventoryEquilibrium.refresh(InventoryEquilibrium.java:107)   node 30
  at InventoryEquilibrium.refresh(InventoryEquilibrium.java:78)
  at InventoryEquilibrium.conversions(InventoryEquilibrium.java:41)
  at PassiveIntervalSolver.solveKept(PassiveIntervalSolver.java:138 on 95c4bd6b5)
  at PassiveIntervalSolver.solve(PassiveIntervalSolver.java:111)  (KeptFactors.around)
  at RetainedSolver.solve(RetainedSolver.java:88)
  at ProcessSolveJobs$FluidIslandCommand.solve(ProcessSolveJobs.java:85)
  at HoldFuzzTest$World.tick(HoldFuzzTest.java:340)
```
