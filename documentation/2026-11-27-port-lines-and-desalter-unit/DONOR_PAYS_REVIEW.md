# DONOR-PAYS stage 1: review (2026-11-29)

Route D ("the donor pays"), built by `DONOR_PAYS_PLAN.md` D1 to D10 on `claude/port-lines-and-desalter-unit-211126`.
Commits: `14e496198` plan, `02cf68b55` test restored, `04a214d69` term, `ab0dce2b5` gates, `2ef4697ea` the one fix and the stop.

## Summary

**Stopped at kill gate G4** (owner's stop rule: a second failure of the same gate). G1, G2 at both pumps and G3 pass.
No rule was added to get past G4. Neither the CO2 loop GameTest nor coking seed 431 is certified by this stage.
The port line (K2: V-101's port account, `DesalterCut.java:339-342`) is not built.

Expected physics for every gate: a taken fitting's buffer is paid by its source (a vessel, or a fixed node by one EXCHANGE
record); the placeholder's ambient leaves by a FLUSH record; every interval closes at 1e-12 / 1e-10 from the pre-take graph.

- **G1, the line (fixed root): passes.** The generator pays 19.012276959572855 kg, equal to the two buffers (expected
  19.013). N2 0.8027927799799796 mol leaves by FLUSH, exactly. Closure 0 / 1.4e-18, against 1055.3 / 47.5 before.
- **G2, the high-point line: passes at both pumps.** 4 fittings taken at slice 3 (expected 5: my count was wrong, the
  supply drives the first fitting at the mint; the assertion was corrected). The generator pays 156.658 kg and 156.639 kg,
  each equal to the buffers. Rig pump: top 3,185.5 Pa (expected 3,177.8 +- 60), 42.79948 kg/s. Slow pump: top
  3,181.9 Pa, 24.970701871802497 kg/s, the same digits as run 3. Closure at most 1.7e-15 / 3.3e-16.
- **G3, the ring (short vessel root): passes; the pump primes.** Take at slice 10; the tank held 10 kg against 117.5 kg
  of full buffers, so D5's cap set each fitting at 1.6667 kg (expected 1.67). The tank paid 5.000 kg (10 -> 6 kg, the 1 kg
  is the slice's inflow). Ring flow 49.43 kg/s; 2 refused steps; closure 4.1e-16 / 5.1e-16.
- **G4, a CO2 loop: holds at slice 11, twice.**
  - The first hold was a defect in my new code, fixed once (commit `2ef4697ea`): a seed's 1e-12 trace of a component the
    tank holds none of set the vessel cap to 0, every take was given back, and the give-back returned a new but unchanged
    seed list, so the pass solved its own key again ("Phase/device active-set cycle"). Fix: a vessel root bills only the
    components it holds; a full give-back returns the same seeds.
  - Second hold (measured, prints): the generator charges the tank at 605 kg/s; the step from t = 0.0625 s ends with it
    liquid-full, 707.10 kg in 1 m3 at 5.837 MPa, and the pump starts. In the step from 0.06875 s, pass 1 takes four
    fittings at about half a buffer (13.95, 13.95, 0.50, 13.21 kg against 27.9, 27.9, 1.0, 26.4); D5's cap gives 1, so
    most likely D6's closure refused the full bill once (not printed). The tank pays 707.10 -> 665.49 kg, the bill exactly.
  - **Expected:** 665.5 kg in 1 m3 near 292 K is two-phase (the slice began there with 0.0955 m3 of vapour at 5.44 MPa).
  - **What the code did:** pass 1's tank seed is pass 0's converged state, 710.53 kg at 6.269 MPa, liquid-only (measured).
    The fittings' seeds are 1.0 kg at 0.90 MPa and 230 K, on CO2's saturation line. Newton ends at a "liquid-full" tank of
    667.6 kg at 1.10 MPa and 281 K, inside the dome, not a CO2 state; worst rows the energy rows of n5 and n4. 19 retries
    down to dt 1.1e-8 s, then "Substep refinement exhausted".
  - **Where (read):** `StartSeeds.java:316-317` never puts a vessel root's closed state into the seeds it returns; the
    fittings' seeds are `taken(...).state()` (`StartSeeds.java:254-258`), arithmetic this stage may not touch.
    Two candidates, not separated: the stale tank seed, and the fittings' 1 MPa seeds. A second fix of G4 is the
    owner's call; the seed fix alone may not free it (options in the gaps).

What moved: no reference result. G2's slow-pump values match run 3 digit for digit. The rig pump's 42.79948 kg/s
differs from run 1's 42.7997 by 2.2e-4 kg/s, read at a different slice, so this is not a like-for-like comparison.

Choices: D3 the vessel pays per kg of the components it holds; D4 the root pays each buffer's whole energy field;
D5 `TAKE_SHARE` 0.5 and `TAKE_FLOOR` 1e-3 kg (1 g), halving at most 3 times; D7 the ambient leaves by FLUSH.

Not run: G5 to G7, the pinned tests, the CO2 loop GameTest, coking seed 431, any lane. Five gate runs and three compiles,
one at a time, `--max-workers 4`, classes by `--tests`.

## Step 0: answers (read only)

| Question | Answer | Where |
|---|---|---|
| D8: does a rate solve take? | No: `rateOnly` returns early in `initialPhaseSeeds` and `changedArrivals`; site 840 is guarded by `!rateOnly` | `PassiveStepSolver`, `StartSeeds` |
| D9: BalanceStart's graph | Changes states only, not inventories | `BalanceStart.java:720` |
| D10: readBack, cold rate seed | readBack touches pipes only; `coldRateSeed` leaves inventories unchanged | `PassiveStepSolver` |
| D8: the check | `checkConservation` reads the junction term and skips fixed nodes; the take's records merge into the projection, read from the pre-take nodes | `StepObservations.checkConservation`, `PassiveStepSolver.TakeLedger` |
| D7: FLUSH readers | `Releases` treats FLUSH as a one-time gas release at the node; `IslandCertificate` gives no certificate to an interval with a material boundary at a non-fixed node | `Releases`, `IslandCertificate` |
| D2: EXCHANGE readers | Port accounts, fuel, outfall; none reads a junction's or a generator's record from a take | `ColumnOperation:1860,1870`, `Converters:503`, `DesalterCut:410,421`, `FiredHeaters:187`, `FluidWorldAuthority:538` |
| Tags | A taken buffer takes no tags; the bill takes none | `PassiveNetwork:80-83` (`mintedJunction`) |
| G4 rig numbers | Read: default `FluidDeviceSpec` volume 1 m3, charge 9 MPa and 295 K, utilities 365 K and 285 K at 3 bar. Assumed: bore 0.1 m, `InlineMovers.design(.1,true)`, tubes with a 1 m2 `HeatSide` | GameTest and `FluidDeviceSpec` |

None of the answers broke D1 to D10.

## Expectations beside measured values

| Gate | Expected (written before the run) | Measured | Verdict |
|---|---|---|---|
| G1 buffers / paid | 2 x 9.5063 = 19.013 kg, one EXCHANGE | 19.012276959572855 kg, one EXCHANGE | met |
| G1 FLUSH | -0.80279 mol N2 | -0.8027927799799796 mol | met |
| G1 closure | <= 1e-12 / 1e-10 | 0 / 1.4e-18 | met |
| G2 fittings | 5 x 39.16 = 195.8 kg | 4 fittings, 156.658 kg (rig), 156.639 kg (slow) | count wrong in the expectation |
| G2 rig pump | top 3,177.8 +- 60 Pa, 42.7997 kg/s | 3,185.5 Pa, 42.79948 kg/s | met |
| G2 slow pump | top about 3,182 Pa, 24.97 kg/s | 3,181.9 Pa, 24.970701871802497 kg/s | met |
| G2 closure | <= 1e-12 / 1e-10 | 1.7e-15 / 3.3e-16 | met |
| G3 per fitting | about 1.67 kg (cap 0.0426) | 1.6667 kg | met |
| G3 tank | 10 -> 5 kg by the bill | paid 5.000 kg; 10 -> 6 kg with 1 kg inflow | met |
| G3 prime | yes, ring > 1 kg/s | 49.43 kg/s | met |
| G3 closure | <= 1e-12 / 1e-10 | 4.1e-16 / 5.1e-16 | met |
| G4 take | s = 1, all four fittings | four taken at s about 0.5, 41.62 kg, tank 707.10 -> 665.49 kg | not met: s about 0.5, most likely one halving |
| G4 tank temperature | cools below 1 K | not measured (hold) | — |
| G4 run | three ring transits, no hold | hold at slice 11 | **failed twice: stop** |

## G4 trace at slice 11 (second hold)

| t (s) | dt (s) | Event | Tank | Fittings |
|---|---|---|---|---|
| 0 | 0.1 | refused, state change 0.486 | 665.51 -> 724.53 kg, 5.44 -> 8.08 MPa | placeholders |
| 0 to 0.0625 | 0.05 to 0.0125 | 2 accepted, 4 refused on the 5 % state change | fills | placeholders |
| 0.0625 | 0.00625 | accepted; pass 0 converges, pump MOVER_LAW, 4.16 kg/s | ends 707.10 kg liquid-full, 5.84 MPa | placeholders |
| 0.06875 | 5.7e-3 | pass 0 converges (710.53 kg, 6.27 MPa); pass 1 takes; Newton limit 2.56; pass 2 (suction limit) fails | inventory 665.49 kg, seed 710.53 kg liquid-only; ends 668.9 kg at 1.24 MPa | seeds 1.0 kg, 0.9 MPa, 230 K |
| 0.06875 | 2.8e-3 to 1.1e-8 | the same, 18 more times | ends 667.6 kg at 1.10 MPa, 281 K | worst rows n5, n4 energy |

## Diff by file (since `498fc3963`)

| File | + / - | What |
|---|---|---|
| `StartSeeds.java` | 210 / 12 | `Arrival`, `Bill`, `bill`, roots and walk, cap, floor, halving, records, `owned`, the payers |
| `PassiveStepSolver.java` | 59 / 19 | `Seeded` with payers and records, `TakeLedger`, `adopt`, the check from the pre-take graph |
| `ConservativeTransport.java` | 25 / 7 | `closeVessel` factored out of `reconstruct` |
| `PassiveNetwork.java` | 5 / 3 | javadocs |
| `PlaceholderTakeClosureTest.java` | 184 / 33 (on CLOSURE-1's file) | gates G1 to G4 and their helpers |

## Gaps

- **G4's second hold is open.** Options for the owner: (a) allow a second fix in the bill (each vessel root's closed state
  into the returned seeds, `StartSeeds.java:316-317`) and rerun G4 once; it may not suffice, since the fittings' 0.9 MPa
  seeds come from `taken`; (b) a rig nearer the GameTest (the 605 kg/s charge is my assumption and fills the tank in
  one slice) as a separate check, not as a replacement for G4; (c) stop Route D.
- Why the G4 take was halved is inferred (s about 0.5 on all four fittings), not printed.
- **The branch is red:** G4 fails at HEAD. Route D is `02cf68b55..2ef4697ea` (test, term, gates, fix); `src/` at
  `498fc3963` is the tree without it.
- **The passes ran with prints in:** gates-5 ran with the trace hook in `PassiveIntervalSolver` and `PassiveStepSolver`
  and a tracer and catch blocks in the test. The committed tree at `2ef4697ea` differs by those prints only and was not
  run as committed.
- Raw evidence is scratch that an archive deletes: `tmp/donor-pays/gates-5-out.txt` (the trace), `tmp/trace-26/hook.js`
  and `tmp/donor-pays/tracer.js` (the prints).
- The batch's row in `documentation/INDEX.md` was changed from "Ready to merge" to "Open" (2026-11-29); for the parent to confirm.
- G5 to G7, the pinned tests, the CO2 loop GameTest and coking seed 431 were not run.
- The step controller's 5 % state cap is tripped once by a vessel debit (G3) and the jump rule accepts it; not studied.
- D4's tank cooling and the wall-work record were not measured in a passing interval.
- The port line (K2, `DesalterCut.java:339-342`) is not built.

## 2026-11-29 G4 check: expectations, written before the runs

## Step 1, the baseline (G4's rig, the four production files at 498fc3963, take with no bill)

- Slices 0 to 10 run as in stage 1: no take happens before slice 11 (stage 1 printed 4 placeholders left at slice 9 and at
  slice 11's start), and before the take the base and Route D run the same code. Slice 11 starts at 665.51 kg, 5.44 MPa,
  290.9 K, two-phase (0.0955 m3 of vapour), pump CLOSED (its suction is not liquid), the charge at 605 kg/s.
- The tank goes liquid-full at about t = 0.0625 s of slice 11 (707.1 kg, 5.84 MPa); the pump starts (MOVER_LAW).
- The take, at the same point (t = 0.06875 s, pass 1): four fittings with full buffers (about 27.9, 27.9, 1.0 and 26.4 kg),
  not paid for. The tank stays at its inventory, 707.1 kg liquid-full, so its seed (pass 0's 710.5 kg at 6.27 MPa) and its
  inventory agree. The fittings' seeds come from `taken`, as in stage 1: 1.0 kg at about 0.90 MPa and 230 K.
- **Do the 0.90 MPa seeds let the pass converge? Expected yes, with low confidence (about 60/40).** In stage 1, Newton
  drove the tank to 1.1 MPa: the tank's liquid-only layout was given 665 kg in 1 m3. Here the tank holds what its seed
  says, so the tank's rows start near their root. The fittings' rows still start 5 MPa low: that is the risk.
- After the take: the liquid-full tank, charged at 605 kg/s, rises to about 9 MPa within the slice (slice 11 showed
  +17 kg for +2.2 MPa), then the charge stops. The pump circulates liquid CO2; the heater (365 K wall) takes it past the
  critical temperature (304 K), the cooler (285 K) brings it back.
- **Three transits are at risk even without a hold.** The buffers hold about 83 kg. Slices 12 to 79 are 6.8 s, so three
  transits need at least 3 x 83 / 6.8 = 37 kg/s round the ring. Stage 1's pass 0 had 4.16 kg/s at the pump's start (a
  transit of 20 s). I expect the flow to rise once the tank is liquid at 9 MPa, but I have not read the in-line pump's
  curve: I cannot say if it reaches 37 kg/s.
- Verdict: passes if every slice commits whole and at least three transits run after the take.

### Baseline measured (one run, scratch commit `cb8445654` on `claude/donor-pays-g4-baseline-scratch`)

- Every slice commits whole; no hold. Slices 0 to 10 as in stage 1 (slice 10 ends at 665.51 kg, 5.44 MPa, 0.0955 m3 vapour).
- The take fires in slice 11 (15/8 substeps; reasons: state change 5, line search stalled 2, Newton limit 1): buffers
  27.78, 27.79, 1.00 and 23.54 kg, the fittings at 8.26-8.29 MPa and 296-300 K, liquid. The tank ends 725.84 kg at 8.27 MPa.
- After it: the charge stops at slice 12 (tank 731.06 kg, 9.00 MPa); the pump runs 27.7 kg/s; the tank's pressure rises
  9.00 -> 9.85 MPa by slice 79 at constant mass (the heater warms a liquid-full closed ring, 298.5 -> 300.5 K).
- Transit 80.1 kg / 27.67 kg/s = 2.89 s; 69 slices after the take = 6.9 s = **2.38 transits, short of 3**.
- Against the expectations: the take converged (expected yes); the flow (27.7 kg/s) is below the 37 kg/s three transits need
  in 80 slices. The verdict as written fails on the transit count alone, not on a hold.

### Step 2 expectations, written before the run (the parent's decision (b): G4 at 120 slices, 2026-11-29)

The change: a vessel that pays is seeded by its closed state (`StartSeeds`, before `flashSeeds`, the one return every
adopting site reads). The pass derives each node's phases from its seed (`PassiveStepSolver.java:644`), so the paid
tank's phases follow it. The bill's own closure is unchanged, so its share is unchanged.
- **G4's share:** s = 0.5 again (most likely; the inputs of the bill's closure do not change). The tank pays about 41.6 kg
  (half of about 83 kg; the base's buffers were 80.1 kg in all): 707.1 -> about 665.5 kg. That is two-phase near
  5.4 MPa and 291 K with about 0.095 m3 of vapour (slice 10's state at 665.51 kg). At s = 1 it would be about 627 kg and
  0.17 m3 of vapour. The test prints each buffer against the base's and D5's cap (0.5 x 707 / 80.1 = 4.4, so 1): a share
  below the cap means the closure refused the full bill, since a halving comes only from a refused closure.
- **The pump on that suction:** in slices 0 to 10 a two-phase tank kept it CLOSED or INLET_WRONG_PHASE. So I expect it to
  stop in the take's step or the next one. The charge (605 kg/s) refills the 41.6 kg in about 0.07 s, the tank is
  liquid-full again, and the pump restarts within slice 11 or 12. From there it runs like the base: about 27.7 kg/s and
  9.0 MPa, rising with the heater.
- **The tank's temperature (D4):** the buffers are sized at the arriving state, about the tank's own, so the bill takes
  about the tank's specific energy. The vapour that opens cools the liquid slightly: below 1 K.
- **G4's verdict:** every slice whole; about 108 slices after the take at 2.9 s a transit gives about 3.7 transits;
  closure 1e-12 / 1e-10.
- **G1 and G2** have fixed roots, no payer: the same digits as stage 1 (G1 19.012276959572855 kg; G2 3,185.49 Pa,
  42.79948 kg/s and 3,181.885 Pa, 24.970701871802497 kg/s).
- **G3's tank** is a vessel root: its seed is now its closed state (6 kg after paying 5 kg). The buffers stay 5.0 kg; the
  refused steps (2) and the ring flow (49.43 kg/s) may move in the last digits.
- **LiquidHighPointTest** takes from a generator (a fixed root): the seed change does nothing there. Its placeholder
  cases print as on the stage-1 tree, within the bounds (3,170 +- 60 Pa).

## 2026-11-29 G4 check: report (baseline, then step 2; stopped for good)

**G4 holds again at the take in slice 11 with the seed change in. By the brief, Route D's G4 stops for good.** The branch
`claude/port-lines-and-desalter-unit-211126` is red at G4 (code `82b5392d0`); G1 to G3 and LiquidHighPointTest pass.
Neither the CO2 loop GameTest nor coking seed 431 is certified. The port line (K2, `DesalterCut.java:339-342`) is not built.

**Baseline** (one run, scratch `cb8445654` on `claude/donor-pays-g4-baseline-scratch`, kept, the four production files as at
`498fc3963`):
- Every slice committed whole. The take converged in slice 11 (15/8 substeps). Its buffers were 27.78, 27.79, 1.00 and
  23.54 kg, **80.1 kg in all, not paid** (the tank stayed at 725.8 kg, then 731.1 kg at 9.00 MPa).
- The pump then ran 27.7 kg/s: a 2.89 s transit, 2.38 transits in the 69 slices left. The parent counted this as "the base
  does not hold on this rig" and set G4 at 120 slices (decision (b)), for the owner's veto. Only the slice count changed.

**Step 2** (`82b5392d0`: a paying vessel is seeded by its closed state; one run on the committed tree):

| Gate | Expected | Measured |
|---|---|---|
| G4 | the tank pays about 41.6 kg (s = 0.5), two-phase near 5.4 MPa; the pump stops, then restarts; three transits in 120 slices | **holds in slice 11** at the take: "Substep refinement exhausted: Newton iteration limit at residual 2.638764033430897; active-set pass=2"; 5 state-change refusals, 20 Newton limits |
| G1 | 19.012276959572855 kg | 19.012276959572855 kg, closure 0 / 1.4e-18 (unmoved) |
| G2 rig | 3,185.49 Pa, 42.79948 kg/s | 3,185.4908 Pa, 42.79948267615035 kg/s (unmoved) |
| G2 slow | 3,181.885 Pa, 24.970701871802497 kg/s | the same digits (unmoved) |
| G3 | 5.0 kg paid, 2 refused, 49.43 kg/s | 5.0 kg, 2 refused, 49.43018909573415 kg/s (last digits only: ...435 before) |
| LiquidHighPointTest | as before, 3,170 +- 60 Pa | placeholders into vessel and void: 3,177.79 Pa, 42.79968 kg/s; plain line: 3,179.14 Pa, 42.79959 kg/s; with N2: 7,583.19 Pa (placeholders 12,036.3 Pa) |

- **Same hold as stage 1's second?** Same slice, same step family and the same reasons: 5 state-change refusals and
  19 or 20 Newton limits (stage 1's last residual 1.31; here 2.64). The seed change did not free it.
- **The share s and its reason were not printed.** The slice held before it committed, so the gate's take print never ran.
  Stage 1's s was about 0.5 (41.62 kg paid against about 83 kg). D5's cap was 1, so the closure refused the full bill
  once (inferred). Under Route D the tank pays about half of the base's 80.1 kg of buffers.
- **Mechanism: no cause assigned, nothing more run.** What the runs establish: on the base, the same `taken` seeds
  converge without a debit; with the debit, the hold stays whether or not the paid tank seeds the pass. Open candidates:
  - the fittings' `taken` seeds (0.90 MPa) against a debited, two-phase tank;
  - the pump on a two-phase suction in the take's step;
  - the closure's refusal of the full bill.
- **LiquidHighPointTest against the references** (3,177.8 Pa, 42.7997 kg/s): 3,177.79 Pa and 42.79968 kg/s, unmoved at
  the printed digits. Run 1's 42.7997012966472 differs by 1.9e-5 kg/s; it is another run of the rig, not this test's
  stored value. With N2 the plain line gives 7,583.19 Pa, as the README records (7583 Pa).
- **Why G2's rig pump printed 3,185.5 Pa and 42.7995 kg/s:** G2 reads its end after 80 started slices (slice 82).
  LiquidHighPointTest reads after 5 started slices (slice 7). The same rig 75 slices later stands 7.7 Pa higher at the top
  and 2.0e-4 kg/s lower in flow; both are inside the gate's bounds (3,170 +- 60 Pa, 42.8 +- 0.2 kg/s). No cause is assigned.
- Not run: G5 to G7, the pinned tests, the CO2 GameTest, seed 431, any lane.
