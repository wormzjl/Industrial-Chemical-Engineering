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

# Part 3, WPC-3: forms C and H on 200 seeds

**Harness** (tools only, on 67e68e278): the mid-run `COKING_TANKS` lines and the per-slice coke count read each island through `IslandCoordinator.presentation`: a certified island at its certificate's state for the tick it reads as, a read that changes nothing. Before, they read `observe`, a certified island at its certificate's base: WPS-1 found 7.117 kg of fines where the line printed 0.008. The seed's end reads the materialised islands after its last tick. The interval closure keeps where its worst value came from and prints it on the `COKING_SEED` line (`worstMassAt`): the slice's ticks, the island, the residual and its scale, the fluid of vessels and of junctions at the start and end, the boundaries' fluid, per solid material the nodes' start and end and what the boundaries brought, and the filter cakes' captured mass (outside the sum). Added after the runs, compiled, not run. The COUNTERS lines add the engine's certificate counters (`certificatesIssued`, `certificatesRenewed`, `certificateWakes`, `couplingWakes`, `materialisations`). The WPC-3 `reactionProbe` switch is removed.

**Runs** (seeds 1 to 200, 240 slices, 8 threads, each alone; the WPC-1 command):
- Form C (hot, coking): SUMMARY seeds=200 clean=194; refused=0 on every seed; COKING seeds=18 kg=3837.4; worst closure 2.344e-15 (seed 47).
- Form H (hot only): SUMMARY seeds=200 clean=197; refused=0 on every seed.
- Holds, all class `e:new`:
  - in both forms: seed 6 (`wall deadline`), seed 116 (`Phase/device active-set cycle`) and seed 118 (`wall deadline`);
  - in C alone: seed 15 (`wall deadline`), seed 26 (`wall deadline`) and seed 77 (`Newton line search stalled at residual 0.1046`);
  - none in H alone.
- **The world's own limit.** 19 of the 200 seeds have a tank of hot oil. The other 181: 82 place no tank; 57 have only ambient dry tanks (288 to 306 K: no hot crude reaches them); 42 have warm tanks that hold vapour only (at most 508 K). Of the 19, 18 coke; the 19th, seed 118, holds at tick 2383 before its first fines (tank 17: 753.1 K, 890.8 kg of oil, cores 0.0676 kg/kg). WPC-1's precondition of 20 seeds is out of reach in this layout; the main thread took 18 of 19 as met.
- **Replay** of the wall-deadline seeds that hold in C alone (15 and 26, once, one thread, alone):
  - Seed 26 runs clean: 465.0 kg of coke, closure 6.0e-16. Its hold in C was the deadline under 8 threads.
  - Seed 15 passes its deadline and runs to tick 13637 (slice 122). There it holds: `Newton line search stalled at residual 0.127; active-set pass=0`, the class of seed 77. Coke 471.8 kg (tanks 2 and 6: 238.5 and 233.3 kg, 710.7 and 712.9 K).
  - **Seed 15's mass closure is 8.589e-07, above 1e-9** (tags 4.0e-16): an exception. What the closure sums today (`HoldFuzzTest.World.closure`, per accepted interval on the island's model): the fluid mass (moles times molar mass) and the solids of every non-fixed node, vessels and junction buffers alike, at the interval's end less its start, against what the boundaries moved (fluid, and solids by their direction). A junction's buffer is in it; a filter's captured cake is not: a cake that grows by what the fluid leaves would show as a loss, as 106 refusals of "a closure or filter cake changed" in this seed make a candidate. Its world: crude at 753 K and 328 kPa into tank 2, tank 6 behind a 200 kPa valve, two filters, a pump and a void. Its refusals after the first coke: "a closure or filter cake changed" 106, "a solid transport transition or a phase-hold rejection" 9, "node solids changed" 1. The interval of the worst closure is not printed. Not traced (the brief: no tracing in this package).
- **Seed 77** (from the report line only): tank 2, first coke at tick 2500; 221.5 kg of coke at the hold; tick 7528, island 45; `HELD: Substep refinement exhausted: Newton line search stalled at residual 0.10463544023700783; active-set pass=0`; tank at 714.3 K with 953.9 kg of oil, cores 0.0194, fines 0.0005 kg/kg. Refusals after the first coke: "node solids changed" 43, "a solid transport transition or a phase-hold rejection" 4, "a closure or filter cake changed" 3. Its diagnosis is a package of its own.
- **Seeds 4, 15 and 6:** seed 4 runs clean and cokes (243.1 kg). Seeds 15 and 6 hold on the wall deadline under 8 threads; alone, seed 15 runs on to the Newton stall above. No hold message names the closure; the one closure failure is seed 15's exception, in the replay.
- **Smallest worlds among the holds:** seed 15 (13 blocks), then seeds 6 and 77 (24 blocks each).

**Counters, C against H** (totals; per accepted step: 29 022 in C, 24 133 in H):

| Counter | C | H | C per step | H per step |
|---|---|---|---|---|
| stepAttempts | 31 830 | 25 968 | 1.097 | 1.076 |
| newtonSolves | 56 843 | 39 500 | 1.959 | 1.637 |
| newtonIterations | 249 234 | 157 955 | 8.588 | 6.545 |
| phaseSeeds | 978 | 82 | 0.0337 | 0.0034 |
| phaseRefusals | 15 | 26 | 0.0005 | 0.0011 |
| restStops | 1 990 | 28 | 0.0686 | 0.0012 |
| tagPasses / tagSolves | 8 324 / 129 915 | 0 / 0 | 0.287 / 4.476 | 0 |
| reactionEvaluations / reactionPlans | 13 209 / 1 347 | 0 / 0 | 0.455 / 0.046 | 0 |
| speciationExchanges / solidExchanges | 3 682 / 3 871 | 0 / 0 | 0.127 / 0.133 | 0 |
| certificatesIssued / certificateWakes | 975 / 131 | 997 / 136 | 0.034 / 0.0045 | 0.041 / 0.0056 |
| materialisations | 935 | 562 | 0.032 | 0.023 |

`certificatesRenewed` and `couplingWakes` are 0 in both. `phaseSeeds` counts the step's phase seeds (`StepPhaseRules`) and the closure's gas spaces of WPS-2 (`InventoryEquilibrium.passes`) on one counter, so the report cannot tell how many of the 978 are gas spaces.

**Certificates after the first coke.** Over the 16 coking seeds that saw their first coke mid-run, 0 of 3 429 island-slices are certified after it. (Seeds 6 and 26 show their coke only at the end's materialised read: their holds came before a mid-run read saw it.) What ends a certificate there, by the islands' refusal words: "node solids changed" in 3 289 of the 3 429, the bed growing at each interval's start. Next are "a solid transport transition or a phase-hold rejection" (114, seeds 23 and 156 most), "a closure or filter cake changed" (14) and "interval lengths differ" (12). The same slices in H are not counted: form H runs no coke count, and its worlds make none.

Per coking seed (form C; first coke tick; slices solved after it; island-slices after it; certified):

| Seed | Blocks | End | Coke kg | First | Solved | Island-slices | Certified |
|---|---|---|---|---|---|---|---|
| 4 | 19 | clean | 243.1 | 2400 | 235 | 234 | 0 |
| 6 | 24 | held | 4.4 | none mid-run | 0 | 0 | 0 |
| 12 | 27 | clean | 486.1 | 2700 | 234 | 233 | 0 |
| 15 | 13 | held | 42.8 | 2000 | 2 | 1 | 0 |
| 19 | 30 | clean | 114.6 | 2300 | 313 | 246 | 0 |
| 23 | 16 | clean | 243.1 | 1800 | 235 | 234 | 0 |
| 26 | 22 | held | 9.2 | none mid-run | 0 | 0 | 0 |
| 47 | 27 | clean | 31.3 | 17000 | 85 | 84 | 0 |
| 48 | 19 | clean | 243.1 | 2300 | 238 | 236 | 0 |
| 59 | 18 | clean | 243.1 | 2000 | 235 | 234 | 0 |
| 77 | 24 | held | 221.5 | 2500 | 51 | 50 | 0 |
| 85 | 26 | clean | 212.4 | 1900 | 240 | 239 | 0 |
| 100 | 14 | clean | 243.0 | 1700 | 233 | 232 | 0 |
| 109 | 3 | clean | 210.8 | 1200 | 233 | 232 | 0 |
| 156 | 10 | clean | 471.7 | 1800 | 234 | 234 | 0 |
| 157 | 24 | clean | 232.5 | 1000 | 256 | 240 | 0 |
| 170 | 19 | clean | 186.3 | 1900 | 233 | 233 | 0 |
| 179 | 6 | clean | 398.5 | 1200 | 468 | 467 | 0 |

**Lane.** `tools/merge-lane/lane.sh` runs `campaign-coking` after the bundled call (`random`, `-PholdFuzzHot=true -PholdFuzzCoking=true -PholdFuzzSlices=240`); `campaign-seeds.txt` gains `coking-random 15,77`: the two C-only holds that remain after the replay (26 was load; 6, 116 and 118 hold in H too). The three lines hold 29 seeds.

**Premises that did not hold:** 20 coking seeds (the layout gives 19 hot-oil tanks); the wall-deadline holds as one class (seed 26 was load, seed 15 a Newton stall behind its deadline); a phase-seed count that separates WPS-2's gas spaces.

**Findings**

| # | Finding | Seed | Next |
|---|---|---|---|
| 1 | Mass closure 8.589e-07 over an interval, above 1e-9; tags close; filter cakes are outside the sum | 15 (replay, alone) | Diagnosis package of its own; `worstMassAt` answers which part |
| 2 | Seed 15's later hold: `Newton line search stalled at residual 0.127` at tick 13637 with 471.8 kg of coke | 15 (replay) | Package of its own |
| 2b | Seed 77's stall: `Newton line search stalled at residual 0.1046` at tick 7528, island 45, 221.5 kg of coke | 77 | Package of its own |
| 3 | No certificate while a bed grows: 0 of 3 429 island-slices; "node solids changed" 3 289 | 16 coking seeds | WP4c's finding, measured |
| 4 | A hold on the wall deadline under 8 threads that is load | 26 | None |
| 5 | Phase seeds ten times H's per step (0.0337 against 0.0034); gas spaces not counted apart | form C | A counter of its own if wanted |
