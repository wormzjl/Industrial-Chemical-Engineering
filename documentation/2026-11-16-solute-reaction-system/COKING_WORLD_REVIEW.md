# WPC-1: the hold-fuzz campaign's coking world (closed as B)

**Asked** (plan 15, WP4c's open measurement): what coke as a solid costs by the campaign's counters, and whether a vessel with a growing bed keeps a certificate, on 200 random worlds of the bundled harness, form C (hot, coking) against form H (hot only).

**Harness** (`tools/unified-thermo-port-forms/hold-fuzz-bundled/`, tools only):
- `holdFuzz.hot`: a crude generator delivers the 753 K, 1 atm equilibrium oil liquid of the harness's crude, at 753 K and the drawn pressure, at least 120 kPa.
- `holdFuzz.coking`: the shafts, health, walls and reactions are wired as `FluidWorldAuthority` lines 207 to 213 wire them; crude generators state the medium crude preset's contents.
- Per seed: an interval closure on the island command's own model, and `COKING_TANKS` lines at slice 20, slice 80 and the end.
- With both switches off nothing changes, by reading the code: the crude branch makes its two `nextDouble` draws in the old order (`u`, then the pressure); `HOT_LIQUID` is null and nothing is flashed; every new step sits behind `COKING`.

**First draw**: crude generators at 703 to 753 K, of the crude itself, into tanks placed empty (D54).
- SUMMARY seeds=200 clean=196 slices=240 factor=4; refused=0 on all 200 seeds; COKING seeds=0 kg=0; worst closure 1.93e-15 (seed 15).
- Four seeds hold, class `e:new`:
  - seed 6: `HELD: wall deadline`;
  - seed 47: `HELD: wall deadline`;
  - seed 116: `Substep refinement exhausted: Prepared viscosities belong to another model/temperature`, four times, reasons {active-set cycle 11, prepared viscosities 9};
  - seed 145: `Interval substep limit; no partial interval may commit`, 4.72 of 12.8 s.
- Counters per accepted step (25 352 of 28 056 attempts): 8.22 Newton iterations, 1.71 Newton solves. The report holds no `tagPasses`, `tagSolves` or `reactionEvaluations`: the harness's counter list does not name them. The four seeds do not join the watch list (a hot world is no lane distribution).

**Probe of the second draw** (seeds 1, 4 and 15, 240 slices, form C):
- Seed 1: its tank stays empty at 306 K; the crude line does not reach it.
- Seed 4: tank 30 holds 890.5 kg of oil at 753.1 K from slice 20 to the end.
- Seed 15: tank 2 holds 890.7 kg; tank 6 holds 281.6 kg at slice 20 and 890.6 kg from slice 80; both at 753.0 to 753.1 K.
- In every tank, cores, fines and coke stay at 0.
- The generator's liquid carries resins 0.279 and asphaltenes 0.253 kg/kg. Closure 5.9e-16. No hold.

**Why no world cokes.** Plan 7.2's site table (D4) says: "one-block tank: nothing happens". `Reactions` serves only sites of kind VESSEL or HEAT_SIDE (`Reactions.java:282`). `Integrity.kind` gives VESSEL only where `Integrity.constructed(r)` holds: a device registered with nozzle ports. Every harness tank registers without ports. The brief's world could never coke; this is not a defect. **What the runs show:** tags and mass close to 2e-15 over 200 random worlds with stated contents. Hot oil at 753 K fills tanks and holds them, with no hold, over 80 process minutes.

**Open: WP4c's certificate question**, from the code and WP4c's stored results, with no run:
- A vessel's certificate needs two intervals that repeat exactly; `IslandCertificate.discreteDifference` refuses with "node solids changed" when the vessel's solids differ between them (line 275).
- From the first coke on, `SoluteExchange` turns the fines above 1 mg/kg into `icheme:coke` at each interval's start, so the solid grows in every interval and no certificate is issued while the bed grows. WP4c's review recorded the same: "a vessel that makes coke at a steady rate gets no certificate".
- Before the first coke a certificate does replay the reaction: `CertifiedReactionsTest.aRestingResidueReactsOnItsCertificateAsByItsSlices` finds first coke at 36 to 42 minutes on the certificate, as by its slices.

## For the main thread: a constructed vessel in the fuzz world (WPC-2)

1. What it needs: a harness RESERVOIR registered with `.ports(...)`, one `PhysicalFluidTopology.Port` per pipe-facing side, as `IntegrityTest` line 59 builds it (role VESSEL, phase port BULK). `Integrity.constructed` then holds and the reactions serve it.
2. Classes: `HoldFuzzTest.World.place` and the `Block` draw for a tank; perhaps a `VesselGeometry` for a drum's level. About 30 to 50 lines, behind a switch.
3. Risk: a port lists the faces it joins, so a pipe on a side without a port no longer connects. The ports must follow the drawn neighbours, or the worlds change shape; the connection must be proved at the nozzle, not by block presence.
4. Risk: the worlds change. Form C against H stays comparable only if both forms place the same ported tanks.
5. Expected cost: WP4c's measurement. Once a bed grows, its island leaves certification ("node solids changed" each interval), and the counters show the cost of solving every slice.
