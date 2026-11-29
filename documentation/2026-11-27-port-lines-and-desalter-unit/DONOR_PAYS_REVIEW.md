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
  - The second hold, measured with prints (the tracer is removed): the generator charges the tank at 605 kg/s; at
    t = 0.0625 s of slice 11 the tank stands liquid-full, 707.10 kg in 1 m3 at 5.837 MPa and 292.4 K, and the pump starts
    (CLOSED -> MOVER_LAW). Pass 0 converges at 4.16 kg/s round the ring. In pass 1 the take fires on four fittings
    (13.95, 13.95, 0.50 and 13.21 kg); the tank's inventory drops 707.10 -> 665.49 kg, exactly the 41.62 kg billed.
  - **Expected:** 665.5 kg in 1 m3 at about 292 K is two-phase: the slice began at 665.51 kg with 0.0955 m3 of vapour at
    5.44 MPa. The paid tank should reopen a vapour space near 5.4 MPa.
  - **What the code did:** pass 1 kept the tank's pre-take seed (707.1-710.5 kg, liquid-full) and its liquid-only phase
    set. The taken fittings' seeds stood at 0.90-1.10 MPa and 230-239 K. Newton went to a "liquid-full" tank of 667.6 kg at
    1.10 MPa and 281 K, which is not a CO2 state (it lies inside the dome; CO2 saturates near 4.2 MPa at 281 K). The worst
    rows were the energy rows of fittings n5 and n4 (1.31, 0.96). Each retry repeated it, dt 5.7e-3 down to 1.1e-8 s,
    19 Newton limits, then "Substep refinement exhausted".
  - **Where (candidate, not verified in code):** `StartSeeds.bill` closes the vessel root (`closeVessel`) and
    `PassiveStepSolver.adopt` sets its input state, but the seed list handed to the next pass keeps the root's pre-take
    seed, and the pass's phase set for that node is not restated. A paid vessel that changes phase is not followed.
    The fittings' 1 MPa seeds are not explained.
  - Proposal for the owner, not built: the bill puts each vessel root's closed state into the seeds it returns and the
    pass re-reads that node's phases. This is a second fix of G4, so it is the owner's call (options in the gaps).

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
| G4 take | s = 1, all four fittings | four taken, 41.62 kg, tank 707.10 -> 665.49 kg | met inside the solve |
| G4 tank temperature | cools below 1 K | not measured (hold) | — |
| G4 run | three ring transits, no hold | hold at slice 11 | **failed twice: stop** |

## G4 trace at slice 11 (second hold)

| t (s) | dt (s) | Event | Tank | Fittings |
|---|---|---|---|---|
| 0 | 0.1 | refused, state change 0.486 | 665.51 -> 724.53 kg, 5.44 -> 8.08 MPa | placeholders |
| 0 to 0.0625 | 0.05 to 0.00625 | 3 accepted, 5 refused on the 5 % state change | fills to 707.10 kg liquid-full, 5.84 MPa | placeholders |
| 0.0625 | 0.00625 | pass 0 converges, pump MOVER_LAW, 4.16 kg/s | 710.53 kg at 6.27 MPa | 250-310 K |
| 0.06875 | 5.7e-3 | pass 1: take; Newton limit, residual 2.56; pass 2 (suction limit) fails | inventory 665.49 kg, seed 710.5 kg, liquid-only; ends 668.9 kg at 1.24 MPa | seeds 0.9 MPa, 230 K |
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

- **G4's second hold is open.** Options for the owner: (a) allow a second fix in the bill (the root's closed state into
  the returned seeds, its phases re-read) and rerun G4 once; (b) a rig nearer the GameTest (the 605 kg/s charge is my
  assumption and is what fills the tank in one slice) as a separate check, not as a replacement for G4; (c) stop Route D.
- The taken fittings' seeds at 0.9-1.1 MPa against a 5.8-6.3 MPa tank are not explained.
- G5 to G7, the pinned tests, the CO2 loop GameTest and coking seed 431 were not run.
- The step controller's 5 % state cap is tripped once by a vessel debit (G3) and the jump rule accepts it; not studied.
- D4's tank cooling and the wall-work record were not measured in a passing interval.
- The port line (K2, `DesalterCut.java:339-342`) is not built.
