# Island 2056: "Inventory equilibrium phase cycle" (review, 2026-12-06)

Status: form A built (`aac489ad4`), not merged; evidence in section 8 (2026-12-06).

Labels: **measured** (seen in a log or a print), **read** (from the code), **candidate** (not proven).

Branch `claude/feed-stop-holds-361e09`. Sections 1 to 6 are the diagnosis; sections 7 to 9 the build of form A on the owner's answer. Input: the owner's hold report `icheme-hold-report-20261204-211015.zip` (mod 0.39.2, the batch branch at about `768ae3e6e`), copied to the worktree's `tmp/hold-2056/`. One offline replay of its save on this branch's head (`a6a09295d`), with temporary prints in `InventoryEquilibrium` and `StepPhaseRules`, removed afterwards; the print and dump lines are in `tmp/hold-2056/`. The failing call comes before any balance and any pump code, so form A (`BalanceStart`) and the pump bores (equipment shape reading) are not on its path (read).

## 1. The unit and what it should do

Read from the save, `PortPlan` and `CrudeUnitPlant`; flows are the island's last committed endpoint flows (measured).

| Node | Device | At | What it is |
|---|---|---|---|
| 2 | generator 1756 | −18, −49, −18 | the running column's offgas port: vapour, 332.15 K, 2.5 bar |
| 3 | generator 1758 | −11, −55, 3 | the column's distillate (naphtha) port: liquid, 654 kg/m³ |
| 4, 9, 10 | heat side 1797, junctions | −26, −53, −18 | the air cooler (pipe 9, `AirCooled`, 12 m) and its ends |
| 6 | reservoir 1802 | −48, −58, −17 | a closed, rigid drum, 49.5 m³ |
| 5 | void 1800 | −57, −59, −21 | a flare, behind a `FLARE` valve |
| 7 | reservoir 1838 | −55, −60, −1 | an open tank, 2 290 m³ |

- The two ports' valves are the column's port valves (sensor `PortPlan.COLUMN_SENSOR`, `MASS_FLOW`): 2.604 kg/s of offgas and 6.627 kg/s of naphtha. They join at node 9.
- The 9.23 kg/s are cooled in the air cooler from 332 K to about 303 K (node 10 at 303.1 K, 1.108 bar) and enter the drum.
- The drum stands at 1.064 bar and 302.3 K, holding 11.5 m³ of liquid under 38 m³ of gas. Its gas goes to the flare (3.20 kg/s). Its liquid goes through a volume-flow valve set by a player (0.0079 m³/s, revision 2) to the tank (5.39 kg/s).
- The tank stands at 102 650 Pa and 302.19 K, with 37.8 m³ of light naphtha (C1 to C5, crude_pc01 and pc02) over 0.40 m³ of water.
- `CrudeUnitPlant` lays the offgas and the distillate to voids (`sinks`), so the drum, the flare and the tank are a later build on those lines (candidate: the owner's, before tick 85 858).
- Expected phases in the tank (physics): the drum's liquid is saturated at 1.064 bar. At the tank's 1.026 bar it flashes a trace of its light ends. The tank's equilibrium is oil, water and a trace of vapour: the tank's own split gives 0.643 mol, 1.9e-6 of its 339 411 mol, about 15 L (measured). An open tank vents that vapour; in the model it stands as the vessel's gas phase.

## 2. The closure that cycles (measured)

Tank 1838 (node 7), at the interval start's refresh (`PassiveIntervalSolver.solve` → `InventoryEquilibrium.completed` → `refresh` → `solve` → `passes`).

- Inventory: U = −1.003415242e10 J; wall unbounded (open); no solids. Amounts (mol): methane 46.99, ethane 780.6, propane 6 990, isobutane 7 630, n-butane 21 285, isopentane 26 240, n-pentane 37 986, crude_pc01 149 463, crude_pc02 66 428, crude_pc03 0.18, water 22 562; traces of hydrogen, olefins and HCl below 1e-6 mol.
- Committed state (the save's snapshot and last result, read with `tmp/hold-2056/reader/`): LGA, T 302.18531 K, P 102 649.8 Pa, V 38.18398 m³, U exactly the inventory's; vapour 0.643 mol (share 1.89e-6). It is already closed.
- The pass's start (corrected 2026-12-06; the first version of this review called it the committed state): at the interval start, `SoluteExchange.exchange` speciates the tank. It moves the HCl trace into the water's ion tag (molecular HCl 2.68e-10 to 7.67e-14 mol) and restates the open tank by a TP flash at its T and P (`stated` returns `atPressure`, read). That flash: LGA, V 38.177 m³; vapour 0.339 mol (share 9.99e-7, 8.1 L), liquid 317 152 mol (0.934), aqueous 22 259 mol (0.0656); its U is 5.6 kJ below the inventory's (finding F1, section 9).
- The regimes: LGA (pass 0's start) → LA (the closure) → LGA (the phase check's seed) → "LGA" seen again: cycle.

## 3. Why it cycles (measured, read)

1. Pass 0, `InventoryEquilibrium.close` (lines 338 to 344, batch 2026-11-16-solute-reaction-system WPD-2): a start phase under the vanishing share (`FluidThermodynamics.nothing`, `VANISHING_SHARE` = 1e-6) is folded before the layout. The vapour at 9.99e-7 folds. The vessel is closed in LA at the inventory's energy: T 302.18556 K, no vapour.
2. `StepPhaseRules.phaseCheck` (lines 55 to 88):
   - Its vanishing test finds the gas shrinking (`shrinking` = 2). But line 58 writes a shrinking phase to the record only while the candidate still holds it (`shrinking & phaseBits(state) & ~phaseBits(kept)`, where `state` is the candidate, which no longer holds the gas). The record (A85) stays empty.
   - The tank is not complete (wet, LA). The TP answer at 302.18556 K and 102 649.8 Pa holds vapour at 1.62e-6 of the moles, so gas is proposed (line 66).
   - The crossing and the tank's own split (line 74, `close` from a start holding the gas, which is above the share, so nothing pre-folds) converge in LGA with 0.643 mol, 1.89e-6. It is above the share, so it is not refused (line 78), and the check returns that seed (line 80). The record stays 0 (line 86).
3. Pass 1, `passes` line 236: `seen` already holds "LGA", the regime of pass 0's start, whose closure never ran in LGA because `close` folded it first. The loop throws "Inventory equilibrium phase cycle" before it closes the seed. The seed is itself a converged closure in LGA. Read: `close` line 348 returns a state already within `CLOSURE` as it is, so pass 1 would most likely have returned it.
4. Neither the A85 record nor D38 C sends the gas back. The phase check proposes it correctly, and the tank's own split confirms it. The regime key counts a layout the closure never solved. The fold inside `close` is not visible to the key in `passes`.
5. Every retry starts from the same committed state, the same restatement and the same inventory, so the cycle repeats for ever (16 retries).

## 4. A guard or a capability limit?

A numerical guard misfiring, not a capability limit. The tank has one equilibrium for what it holds, LGA with 0.643 mol of vapour, and the code finds it (the own split converges). The cycle test refuses it because its key reads a regime that `close` never solved. AGENTS.md: holds are only for capability limits, and a numerical guard is a rejected trial step, never a hold. Here the guard sits at the interval start's refresh, so it refuses the whole job, and the island stays held.

## 5. Fix options (sent to the owner's thread)

All three belong in the vessel closure's pass loop, `InventoryEquilibrium.passes`.

- **A (recommended).** Apply `close`'s pre-fold (`nothing`, D34's fold) to the pass's state in `passes`, before its regime is keyed. The key is then the layout the closure solves: pass 0 is LA, pass 1 LGA, which closes and returns. `close` keeps its pre-fold for its other callers (the step's reconstruction in `ConservativeTransport`, `VesselCrystals`). No physics assumption. Effect: the tank stated LGA with 0.643 mol of vapour (1.9e-6 of its moles, 15 L).
- **B.** Return the phase check's seed without a further pass when it is a converged own split. It removes the extra pass, but changes what the loop's last word is for every vessel.
- **C.** Write a phase the pre-fold removed into the A85 record, so the TP answer may not propose it again within the solve: the hysteresis the comment at `close` line 341 describes ("comes back only through the outer phase check"). The tank is then stated LA for this interval and gains the gas at the next one. This rests on an assumption the physics does not force (the equilibrium share, 1.9e-6, is above 1e-6), so it is the owner's choice.

The parent thread agrees with the mechanism and picks A. It asked the owner (2026-12-06), who had asked for a diagnosis only. The owner chose A (2026-12-06, "Yes, build A"): section 7.

Build notes for A (the parent's design):
- The pre-fold is stated once. `Closure` gets a method that returns the layout its `close` will solve. Its default returns the state unchanged. The vessel's own closure returns the state folded by `FluidThermodynamics.nothing(state, rigid, open)`, the fold `close` runs today (lines 343 and 344). `close` calls that method instead of its inline fold, and `passes` keys `seen` on its result.
- The crystal refresh's joint closure (`VesselCrystals.JointClosure.close`) lays out its start as it is, with no pre-fold (read), so it keeps the default.
- A true cycle, a layout actually solved twice, still throws.

Evidence plan for A:
1. A unit test from section 2's tank: the restated LGA start at vapour share 9.99e-7 with the inventory's U. It must return LGA with about 0.643 mol of vapour. The replay of this review is the before; the test is never run with the fix disabled.
2. The selected tests and the hold gates (`affected.mjs`).
3. chain-100.
4. One replay of this save.
5. Whether the change reaches other solves' paths decides the 200-seed comparison (`rules/measurement.md`).

## 6. The session's earlier holds (from the report alone; the islands no longer exist)

Classed by the campaign classifier's rules (`tools/phase-ports-probes/hold-fuzz/classify.sh`):

| Island | Committed tick | Status | Class |
|---|---|---|---|
| 1887 | 40 598 | Substep refinement exhausted: Newton line search stalled at residual 1.017, pass 1 (rejections: singular 22, active-set cycle 45, line search 62, iteration limit 66) | E5 |
| 1888 | 41 140 | the same, at residual 5.33 then 4.18, pass 1 | E5 |
| 2050 | 58 100 | line search stalled at residual 111.57093691978602, pass 0 | E5 |
| 2051 | 58 115 | the same residual to the last digit, pass 0 | E5 |
| 2056 | 85 858 | Inventory equilibrium phase cycle | E9 (no rule matches "phase cycle") |

- 2050 and 2051 failed at the same residual 15 ticks apart (candidate: the same unit re-formed by an edit, with the same failing start).
- 1887 and 1888 fail differently from 2056: in the step's Newton, not in a vessel's refresh.

## 7. The change (form A, `aac489ad4`)

All in `InventoryEquilibrium` (read and built):
- `laidOut(model, state, inventory)` states the WPD-2 pre-fold once: a phase under `VANISHING_SHARE` (`FluidThermodynamics.nothing(state, rigid, open)`) is folded by `model.folded`; a state with nothing under the share comes back as it is. `close` calls it in place of its inline fold.
- `Closure.laidOut(start)` returns the layout the closure's `close` solves. Its default is the start as it is. The vessel's own closure (`solve`) returns `InventoryEquilibrium.laidOut(model, start, inventory)`. `VesselCrystals.JointClosure` keeps the default, because its `close` does not pre-fold. These are the only two `Closure` implementations and the only two `passes` callers in `src/main` (read).
- `passes` keys `seen` on `regime(closure.laidOut(state))`. For tank 1838, pass 0 keys LA (the layout `close` solves) and pass 1 keys LGA, which closes and returns.
- A layout closed twice still throws "Inventory equilibrium phase cycle" (read; no test asserts this throw).
- Which solves it reaches (read): only a vessel closure whose pass starts with a phase under the share. There, the folded layout is now counted where the unfolded start was counted before.
  - A later pass whose start lays out to that folded layout now throws. Before, that layout was closed a second time, and that close could have returned.
  - A later pass that starts in the unfolded layout, as tank 1838's seed did, now closes.
- New test: `OpenTankTraceVapourTest`.

## 8. Results

Base: every run below is on `2b0903dd3` (island 1808's form A, parked unmerged) plus this change. `aac489ad4` touches only `InventoryEquilibrium.java` and the new test. Its path, the interval start's refresh, comes before any balance (read), so it does not depend on form A. Hold 2056's fix alone on the batch branch was not run: chain-100 exact there is inferred, not measured.

1. Unit test, `OpenTankTraceVapourTest` (measured):
   - The tank is the save's: island 2056's 27 compounds, the inventory at full precision, started from the exchange's TP flash at its T and P.
   - Start: LGA, 0.339172 mol of vapour (share 9.993e-7).
   - Closed: LGA, T 302.185315 K, P 102 649.78 Pa, vapour 0.643027 mol (share 1.8945e-6), V 38.183984 m³. That is the committed state of section 2 (V 38.18398443 m³, T 302.18531465 K).
   - Amounts and energy are the inventory's, and P is the ambient.
   - The test was never run with the fix disabled. Section 3's replay is the before.
2. Selection, `affected.mjs select` after `testClasses` (measured): `test` 419 classes, 2 657 tests, 0 failed; `holdGates` 89 tests, 0 failed.
3. chain-100 (measured): no reference moved by this change.
   - The deviation line and every non-timing counter are identical to the run of `2b0903dd3` (FEED_STOP_REVIEW.md section 10).
   - Exact mode fails only by island 1808's round-off move, already stated there: moles 3.929e-15 relative (node 50, moles[15], 11.303629404655327 to 11.303629404655283); temperature 1.705e-13 K (node 6); phase fraction 3.331e-16 (node 42); flow 4.218e-12 relative (pipe 13, 5.97e-15 kg/s against an allowance of 3.14e-8 kg/s).
4. One replay of the save on `aac489ad4` (measured, `tmp/hold-2056/replay-after-lines.txt`): island 2056 retries the interval 85 858 to 85 878, which is accepted (advance SOLVED). Status SOLVING.
5. 200-seed quick check (measured; `rules/measurement.md` calls for it because the change reaches other solves' paths, section 7):
   - The form of `aac489ad4` against the stored check of today's form (`2b0903dd3`, `tmp/active-set/quick-c/`), on the lane's four campaign calls.
   - Cold random 200/200 clean, bundled random 200/200, bundled defaults 200/200, coking random 199/200 (seed 6, E1, as before).
   - refused = 0 in all 800 seeds. The hold classes are the same.
   - Every counter is equal, among them newtonSolves (63 611, 27 747, 4 976, 73 929), activeSetPasses, phaseSeeds and phaseRefusals. No outcome moved on these seeds.
   - The check does not count closures that start with a phase under the share. So it does not show that the direction in section 7 that can now throw was reached.
   - No campaign: it is not in the owner's evidence list.

## 9. Findings (no fix built)

- **F1 (measured; cause a candidate).** The exchange's TP flash and the vessel closure disagree at the same T and P: 0.339 against 0.643 mol of vapour, and 5.6 kJ in U (5.6e-7 relative). The trace phase lies at the 1e-6 level, where the TP flash's tolerance may decide it (candidate). After the fix, it is not on the hold's path.
- **F2 (read; not reached by hold 2056).** In `passes`' failure branch, `closure.iterate(state, failure.lastVariables())` decodes the failed Newton's variables on the layout of the unfolded `state`. When `close` pre-folded, its Newton ran on the folded layout, so the decode reads the variables against the wrong phases. Hold 2056's closure converged, so this branch never ran. A fix would decode on `closure.laidOut(state)`. It is left as an option for the owner.


