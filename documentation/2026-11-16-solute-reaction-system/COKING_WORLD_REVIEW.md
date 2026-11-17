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

# Part 2, WPC-2: constructed tanks; a certified hot tank is not woken to coke (stopped, outcome b)

**Harness** (tools only, all behind `holdFuzz.hot`):
- Every drawn tank registers with one BULK nozzle (role VESSEL) on each side where the seed's whole block list has a pipe-kind neighbour whose face meets it. The sides are taken before the first placement; there is no new draw.
- One slice after the last placement, each port's join is proved by the compiler's own `Device.joins` on the registered devices. Each tank gets a line `PORTS tank= ports= joined= linked=`, where `linked` counts island-graph links (a port whose pipe run leads nowhere links nothing). A tank with joined < ports goes to the refused list.
- The per-tag closure leaves out the tags a reaction record uses or makes; mass closure still covers cuts and solids.
- `holdFuzz.materialise` (default off) makes the coking measures read materialised islands.
- The counter list gains `tagPasses`, `tagSolves`, `reactionEvaluations`, `reactionPlans` and the exchange counters.

**Probe** (seeds 4, 6 and 15; form C; 240 slices; reads not materialised; before the closure and join fixes):
- Seed 4: tank 30 holds 890.6 kg of oil at 753.1 K. Cores sit at 0.1145 kg/kg from slice 20 to 240; fines 0; island STEADY.
- Seed 15: tanks 2 and 6 at 753.1 K, cores 0.0185 and 0.0018 kg/kg, both flat; STEADY.
- Seed 6 cokes: first coke at tick 2500, 170.6 kg by slice 13 (tank 31: 722.4 K, cores 0.096, fines 0.0068). Certified 0 of 8 island-slices after the first coke ("node solids changed" 5, "a solid transport transition or a phase-hold rejection" 2, "a closure or filter cake changed" 1). It then holds: `Newton line search stalled at residual 3.14e-4`, class e:new. No replay.
- The flat cores in seeds 4 and 15 are the certificates' stored base, which `observe` reads unmaterialised. By the law, asphaltenes at 753 K (k = 0.023 per second) are spent within minutes.

**Finding, from the code (no run):**
1. `IslandCoordinator.exchangePending` reads the result `Reactions.booked` kept: the last committed solve, or the end of the last replayed span. A replay reaches it only through `Certificates.materialise` (`coupling.booked`, `ShaftTrains.booked`, `reactions.booked`); never `graphAt` the present tick.
2. It is called only from `Reactions.cadence`, once per new booked end. No certificate decision point calls it.
3. A certified island is materialised on demand only: a fence or event alignment, a snapshot read (a save), a wake, its horizon, a coupled read. Never by a view, and never by the cadence.
4. `IslandCertificate.certify` gives an exact-zero rest the horizon `Long.MAX_VALUE` while `recheckSeconds` is 0 (the default).
5. `CertifiedReactionsTest.aRestingResidueReactsOnItsCertificateAsByItsSlices` reads `graphAt` and `SoluteExchange.pending` directly. It does not run the wake path.

So a resting hot tank in a quiet world never wakes and never cokes; in the game it would wake at the next autosave. This is an engine defect of the WP4c fix-up, left to its own package (WPX-1).

The briefed probe was not run: its materialising reads would themselves book the replay and cause the wake it was meant to observe.

**Direct test for the fix:** the engine of `DecokeEngineTest` or `CertifiedReactionsTest`, with a coordinator and `Reactions` wired. One closed tank of residue at 753 K at exact rest, certified, run 10 process minutes with no snapshot read. Today: `observe` stays at the base, `exchangeWakes` is 0, coke is 0. After the fix: it wakes by itself and makes coke.

The 200-seed runs of forms C and H wait for the fix.
