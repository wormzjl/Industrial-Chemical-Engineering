# The two routes left (M, back to main's mint; B, the booked take), read against K1 to K5 (2026-11-29)

Reading only, on the batch head `333786b56`; Route D's commits and the red G4 are left as they are. No code, no run.
**R** = read (file:line or commit), **C** = candidate (with what verifies it), **M** = measured tonight (the run named).
Common: only junctions hold fluid; pipes hold none (R `PassiveNetwork.java:350-351`). A buffer is sized once, m_J = 0.05 s x rho x A x min(v, 100 m/s); a junction whose every connection is a heat side gets 1 kg (a default, not a floor). Its mass stays pinned after that and only sets the mixing lag (R `PassiveNetwork.java:96-101,170-182`). A fitting minted on 1 atm N2 at a 0.1 m bore holds 0.0450 kg (M, stage-1 trace).

## Route M: no placeholder and no take; the mint at the compile only
**Unwound, and what each was for:**
- (z4) `eee0b6fcf` (363/58 lines, 10 files): the mark, the take, 8 compile sites, format 55. It met the owner's "no nitrogen in the system" (P2 (a)). Before it, N2-built fittings stood compressed to 500 to 730 kPa and their N2 went into the vessel (R `LiquidHighPointTest.java:95-98`). Its pins: PlaceholderJunctionTest (0 mol N2 reach the void), LiquidHighPointTest's placeholder cases, the codec's round trip of the mark (R README:83-95).
- `d9ea39117`: it refuses a carried point whose taken node is still a placeholder. It fixed `ConvertersTest.balanceModeStopsInsideItsDeadband` (stalled at residual 0.3156, R the commit).
- (v1)'s adoption half (`18cff3cdc`; the re-layout stays, C: split by hunk).
- Desalter step 5 `5f25e563f`: the port islands' junctions as placeholders (R `DesalterOperationTest:85-99`).
- Route D with its gates.
- **WP1's mint** (`813955557`, `2b9e90162`, `543670aee`): an undriven set keeps its built state at its rest pressure, independent of the mark. Unwinding it too brings back F6's 400 Pa crude-train mint (Newton then stood it on 1 Pa) and `HoldClassWorldsTest.aResidueIsBookedWithoutAClosure`'s hold (R the commits). **I read M as keeping WP1.**

**After the compile (M with WP1):**
- An undriven set keeps its built content. A ring or the CO2 loop on an empty tank holds 1 atm N2: 0.045 kg a fitting, plus 1 kg in the loop's heat-only fitting, 1.135 kg in all (M, stage-1 inventories).
- The port line behind V-101's shut outlet holds the port's N2: 3.95 kg a fitting at 1421 kPa, or 0.70 kg at the 250 kPa it settles to, 9 to 51 kg on its 13 fittings (C, by the rule). The plan's 0.15 to 0.9 t (R plan P2 (c)) counts volume the model does not hold (C).
- After the first flow these buffers keep their gas-sized mass (0.045 kg of water): the small-buffer case, everywhere (C).

**The first-opening hold** (R plan section 1): e0 regulating with e10 shut, e0 forced open, 728 kg/s, the coils at 344 and 318 MW against 67.6 MW. On the old branch's replay each of these alone freed it (R, measured there): oil in the junctions, H-101 at limit 0, a bare open feed valve. WP4 (a still coil burns nothing) and step B do not depend on the mark and stay, so the hold should not return (C). The WP4 gate opens in 3 attempts (R README), but with placeholders. Verify: `PortLineFirstOpeningTest` on mintJunctions' N2.
**Formats:** the branch writes 56 (55's mark bit plus the desalter state); `main` is at 54 (R FORMATS.md:12-13). A format has one baseline, moved only on the owner's word (R `rules/saves.md:8`). The owner rules: keep 56 with bit 1 reserved and refused, or renumber. The branch's saves with the bit set would be refused (C).
**Size (C):** about 600 lines out, about 6 test classes restated. LiquidHighPointTest's pin goes back from 3,177.79 to main's 3,179.14 Pa (R README:91-93).

| M | Verdict | Why |
|---|---|---|
| K1 | not known | the water-built line passes, 3,179.14 Pa and 42.79959 kg/s (M tonight); the N2-built line sent 500 to 730 kPa N2 into the vessel before (z4) (R); there is no siphon figure |
| K2 | the hold passes (C) | WP4 alone freed the replay (R); with no take, the account sees only flows (R `DesalterCut.java:410-416`); 9 to 51 kg of N2 reach the void (C) |
| K3 | not known | 0.045 kg N2 fittings at the pump's suction; never run |
| K4 | not known | 1.135 kg of N2 in the loop; the closure is exact, since there is no take (R); the proxy rig never ran on the compile's mint |
| K5 | passes (C) | 0.41906 kg looks like a gas-minted buffer that a take filled (C); with no take it stays pinned. Verify: replay 431 |

**Owner gives up:** "no nitrogen in the system" and P2 (a); **rules on** the format. **One run:** K1, LiquidHighPointTest's placeholder line rebuilt on mintJunctions' N2 under M.

## Route B: the take as built, every take booked, no vessel debited
- **Leaves `bill`:** the payers, the cap, `TAKE_SHARE`, the halving, D6's `closeVessel`, `owned`, the payer seed line (`82b5392d0`), adopt's payer loop. **Stays:** Arrival, rootsOf and walk (to find a fixed root), the fixed root's EXCHANGE, FLUSH, TakeLedger, the check from the pre-take graph. **New:** one positive record at the fitting where no root is fixed (an EXCHANGE or a new kind, C).
- **Readers of a material record at a non-fixed node:**
  - `IslandCertificate:133` calls it a flush and gives that interval no certificate (`:339`, the last interval only, R). A take's interval is not stationary anyway, so it costs that one interval and nothing waits on it (C).
  - `Releases` turns a FLUSH into a gas release at its node, so the ambient's N2 is released (R `:220,269,309`). It counts an EXCHANGE only at a chimney, flare, burner, fuel or outfall, never at a fitting (R `:310-313`).
  - The port accounts, ColumnOperation, Converters, FiredHeaters and the outfall read only their own nodes (R, step 0). The GameTest ledger sums the records, so it closes (C). Pollution goes through Releases (R). Saves: not read.
- **The precedent:** a same-lines recompile sizes every junction afresh on its carried state, booking nothing (R `PassiveNetwork.java:147-169`, owner D46). The unbooked change is m_J(now) - m_J(at its mint). By the rule (C): +39.1 kg for a 0.1 m fitting minted on 1 atm N2 and full of water since; -1.2 kg for a 39 kg water fitting heated to 358 K. No interval check sees it, since it falls between intervals (R); the GameTest ledger restarts at the revision (R `DenseFluidGameTests.java:146-148`). A take is the same kind of mint, one interval earlier.
- **How much a take mints:**
  - Island 1587 (the port line and H-101's passes, 15 fittings; coil tubes hold no fluid, R `PassiveNetwork.java:176-178`) took 164.5 and 167.6 kg at the radiant outlets and 49 to 210 kg elsewhere (R README WP4, measured on its gate): 0.7 to 3.2 t. **The 30.5 to 34.5 t is too high by about ten times** (C).
  - G1 took 19.01 kg and G2 156.66 kg (M).
  - Small buffers at 1 kg a fitting would mint about 15 kg on 1587. They are legal wherever a full one is (mass only sets the lag, R). G3 primed at 1.667 kg with 2 refused steps (M); at 83.5 kg/s a 1 kg lag is 12 ms (C: stiffness).
- **Size (C):** about 130 lines out of StartSeeds and PassiveStepSolver, about 20 in; G3 and G4 restated to assert the record.

| B | Verdict | Why |
|---|---|---|
| K1 | passes (M) | a fixed root: G2 exact at both pumps; LiquidHighPointTest unmoved (3,177.79 Pa, 42.79968 kg/s) |
| K2 | the hold passes (R); the account is not known | the hydraulics are the take as built, and the WP4 gate committed (R); the take's EXCHANGE enters V-101's account (R `DesalterCut.java:410-416`); can it exceed the account (`:339-342`)? (C) |
| K3 | not known | never run on the take as built with full buffers (117.5 kg declared against a 10 kg tank); G3 primed only at 1.667 kg (M) |
| K4 | passes (C) | the hydraulics are the baseline's: 80 slices whole, the take converged, 27.7 kg/s (M); booked, so it closes (C); 3 transits need 120 slices (M: 2.38 at 80) |
| K5 | passes (C) | a fixed crude root gives an exact record, as in G1 (M); verify by replaying 431 |

**Owner rules:** a take is a mint like a compile's (D46 extended); at a vessel root the fill is declared, not paid, against AGENTS.md's exact conservation. **One run:** K3, CLOSURE-1's ring on the take as built with full buffers and the fitting record.

## Gaps and opinion
- Not read or not run: K1 under M; K3 under either route; the port account against a take; seed 431's take (inferred from 0.419 kg); saves; tags; the split of `18cff3cdc` by hunk; island 1587's buffers fitting by fitting.
- Opinion: B. It deletes code inside the measured term, and K1, K4 and K5 rest on measured hydraulics. M undoes P2 (a) and WP5's step 5, brings the N2 back, and leaves K1 and K3 unknown on a mint this branch has not run.
