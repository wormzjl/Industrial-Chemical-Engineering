# WPD-1: seed 15's mass closure and seed 77's stall, diagnosed

Two traced runs, each alone: form C, 240 slices, 1 harness thread, batch tip 802c197cc plus an uncommitted probe (`-Dwpd1.probe`). Both seeds held as in the campaign: seed 15 at tick 13 637 and seed 77 at tick 7 528, with the same messages. No fix built.

## Seed 15's mass closure: the harness's sum, not the engine

- **Expected.** A filter that takes coke out of a stream holds it. The engine books the capture this way: the donor loses the stream, solids included. The solids go to the connection's cake, `InlineFilter.captured` (`ConservativeTransport` lines 572–580, through `Projection.filters`). There is no boundary transfer. The step's own audit counts the cakes (`StepObservations` lines 207–211). The cake is a fact of the save (`FluidFacts.Filter`: device, capacity, captured populations, energy).
- **What the harness does.** `HoldFuzzTest.closure` sums the fluid and solids of every non-fixed node against the boundaries, but not the cakes. So every gram a filter catches reads as lost.
- **Numbers.** The first interval over 1e-12 is ticks 5 237–5 337, island 26: the cake rose from 4.5e-12 to 1.228e-3 kg, and the residual is −1.228e-3 kg. The worst interval is ticks 5 337–5 437: the cake rose by 1.380 g, the residual is −1.380 g of 1 607 kg, which is the reported 8.589e-07. The filter is on the crude line from junction 21 (where tank 2's line joins) to junction 16; that line carried the coke to it. In every interval the residual matches the cake's change to within 3e-13 kg. With the cakes counted, the worst interval over all 142 is 3.5e-16. The engine is cleared. Junction buffer resizing at the interval start (D46) is 0 in every printed interval.
- **Proposed correction (tools only, the harness's).** Add each pipe's `filter().captured().massKg()`, start and end, to the closure's stock sums `s` and `e`. Keep the `cakes` part in `worstMassAt` as a part. A filter cleaned by a player would need a boundary of its own; the harness has none.
- **Whose.** This is WPC-3's harness. Cakes have been outside the sum since WPC-1 added the closure. Seed 26 closes because it has no filter.

## Seed 77's hold and seed 15's hold: a step bound of 3e-16 at the interval's first step

- **Expected.** Seed 77's tank 2 (1 m³, rigid, 222.0 kg of coke making 0.185 m³ of bed, 714.3 K) stood at balance with its line: 204 973 Pa, line flow 3e-10 kg/s. At the interval start, the exchange turned 0.48 kg more fines into coke. The TP restate was then 1.09e-4 m³ short of the wall, more than the liquid's margin over its bubble line takes up. So the closure opened a gas space (WPS-2, as built), 9.3e-5 m³, and the pressure fell to 185 353 Pa: 19.62 kPa below the line. The step should then let about 0.1 kg of crude in over a few seconds, closing the gas space, and return to balance.
- **What the code did.** The step's first Newton starts at the carried flows. Its only large row is the tank's line law (edge 3), at −0.1046 of the island's pressure scale: exactly the 19.62 kPa drop. The direction asks for −0.92 kg/s on that edge. But `StepEquations.maximumStep` caps the step at alpha0 = 2.95e-16. That rule caps the step for any amount or solid moment above its clamp floor whose direction falls (`.99 x / −d`). All 10 backtracks give the same norm, 0.10463544; the line search stalls, and the iterate equals the start. The cap does not depend on dt, so all 20 halvings, from 4 s down to 7.6e-6 s, fail at the same point. "Substep refinement exhausted" follows, and the island holds.
- **The capping unknown was not printed** (inferred, not measured). The only near-empty stock in the island at that point is junction 11, beside the tank: it holds 4.8e-22 kg of coke dust. Solid moments are amount unknowns for `maximumStep`, and the trace projection (`project`, `TRACE_RETENTION`) exempts solids, so dust that the opened flow would carry off caps the whole island's step.
- **Seed 15's hold has the same signature.** Tank 6 (rigid, 233.6 kg of coke) stood at hydrostatic balance with junction 8: 275 720 Pa = 266 986 Pa + ρg × 1 m. Its exchange left the TP restate 7.0e-5 short of the wall. Here the liquid's own root sufficed: the closure fell to 241 807 Pa with no gas. The line law (edge 2) then holds −0.1270 of the scale, exactly the 33.9 kPa drop. The iterate never moves, at any of 20 step sizes. That run did not record alpha0, and its printed junctions hold no solids, so the capping unknown there is not known.
- **This batch's or older.** The rule (`maximumStep`, the clamp floors, solids exempt from `project`) is older. A numerical guard here acts as a hold, against `rules/physics.md`: halving dt cannot lift a cap set by the state. The trigger is this batch's: the exchange's shrink at the interval start makes the first step begin out of balance, so a stock the opened flow would empty caps it. WPS-2 is not the cause: seed 15's hold comes without a gas space, and WPS-2 seeded 9 gas spaces in seed 15 and 10 in seed 77 that all ran on. One of seed 15's was the old tick-2137 hold: residual 0.006148, the WPS-1 value.
- **Fix proposal** (place: `StepEquations.maximumStep` and `project`, the trace rule's own stage; the owner chooses):
  - **A: the solid moments follow the fluids' trace rule.** A solid moment at or below a dust share of its node no longer caps the step. The trial keeps `TRACE_RETENTION` of it, as `project` does for a fluid trace. This removes the separate solid exemption.
    - Failure modes: a trial solid moment near 0 must stay nonnegative for `decode`; conservation is untouched, because the booking (`ConservativeTransport`) states the amounts; step paths that shrank to dust today move, so their pins may move.
  - **B: a cap below about 1e-12 rejects the trial step and seeds its pass again.** For example, an accepted step's `flushTraces` books the dust out of the junction (as it does for fluid traces), then the step is solved again.
    - Failure modes: dust that arrives within the step comes back; a junction's coke goes out of the world as booked dust.
  - **C: the cap reads the unknown's share of its node** (`x / node total`), not its difference floor.
    - Failure modes: a real near-empty vessel that a step drains loses its exact approach to 0, and `runsDry` must take over.
- **Before any build: one probe line confirms the capping column** (`maximumStep`'s argmin, its node, its value). That would be a third run, which this brief excludes. The main thread decides.

## Stacks

```
seed 15 and seed 77 (same frames):
Substep refinement exhausted: Newton line search stalled at residual 0.12702225953969762 (seed 77: 0.10463544023700783); active-set pass=0; reasons={...=20}
  at PassiveIntervalSolver.run(PassiveIntervalSolver.java:390 on 802c197cc)
  at PassiveIntervalSolver.integrateToTransition(PassiveIntervalSolver.java:231)
  at SolidEventIntegrator.solve(SolidEventIntegrator.java:375)
  at PassiveIntervalSolver.solveKept(PassiveIntervalSolver.java:166)
  at PassiveIntervalSolver.solve(PassiveIntervalSolver.java:111)  (KeptFactors.around)
  at RetainedSolver.solve(RetainedSolver.java:88)
  at ProcessSolveJobs$FluidIslandCommand.solve(ProcessSolveJobs.java:85)
inner: SparseNewton.solve (line search stalled) <- PassiveStepSolver.solve, active-set pass 0 (line 621: no seed changed)
```

## WPT-1 step 1: the dust cannot cap; the capping column is still unknown

- **The dust is ruled out.** A solid moment is encoded per the node's whole mass (`PhaseLayout:123`, `solidScale = max(1e-12, seed.mass())`), and its clamp floor is 1e-6 × max(1e-6, encoded): 1e-12 of the node's mass in kg. Junction 11 holds 5.86 mol of liquid, about 5 kg, so its 4.8e-22 kg of dust encodes to about 1e-22, ten orders below its floor. `maximumStep` skips it. The inference above ("the capping unknown was not printed") is withdrawn; fix A was not built.
- **Two direct fixtures converge.** A rigid 1 m³ tank with 222 kg of coke, beside junction 11 with its dust and a generator at 244 kPa: first after an exchange (the closure found a liquid root at 147 kPa, no gas), then as printed at the hold (714.24 K, 185 353 Pa, a gas space of 9.34e-5 m³). Both first steps converge at dt = 4 s; the dust columns sit at 6e-23 to 6e-22 against floors of 1e-12. The fixtures carry a two-cut crude, not the seed's.
- **The capping column is still unknown; a fluid trace is the candidate.** A fluid trace's clamp floor is 1e-6 of its own seed value (`resolveTraces`), so every trace stands above its floor at a pass's start and any falling trace can bound the step. Seed 77's tank layout has 44 columns, vapour slots for about 19 components; a heavy component's vapour amount in the new gas space, or a trace of the seed's crude, would fit alpha0 = 2.95e-16. One probe line settles it: `maximumStep`'s argmin when alpha < 1e-12, with its column, node id, component and slot (or solid moment), value, clamp floor, difference floor and direction. That is a third run of seed 77, alone, form C, 240 slices, 1 thread, and waits for the owner.
- **The harness's cake sum (tools only).** `HoldFuzzTest.closure` now counts each pipe's `filter().captured().massKg()` at the start and the end in its stock sums, and `worstMassAt` keeps the cakes as a part. Not run.

## The converter world's stall (WPP-1)

One run of `ConvertersTest` (eb74564bb's form, on the batch tip 45ee89dac) with an uncommitted probe: `maximumStep`'s argmin wherever alpha < 1e-12, and each Newton's last ten alpha0 / accepted alpha / residual where it stalls or reaches its limit. The island held as the build thread saw it: island 11, committed 4654, "Newton line search stalled at residual 5.0128e-10", reasons 154 stalls, 16 iteration limits, 15 step passes (9 stalled, 6 at the limit). The 9 lines by which eb74564bb's `Converters.java` differs only inline `bottomLiquid`; the closure test does not call it. The probe stopped at its 60-line limit inside the held slice (ticks 4628–4728), so the last failures are not printed.

- **Expected.** The converter's oil tank sits a few pascals off balance at each interval; every Newton takes full steps to its tolerance.
- **What the code did.**
  - No step was capped. No alpha below 1e-12 in the whole run; in every printed solve near the hold, alpha0 = 1. (alpha0 fell below 1 only at ticks 628–728, to 1e-8 at the least, in a pass that later reached its limit at residual 6.4.)
  - The failures come from closures. 40 of the 60 lines are Newtons with tolerance 1e-11: `InventoryEquilibrium.CLOSURE`, a vessel's wall closure (`PhaseLayout.wallClosure`), or the junction split that `StepPhaseRules` solves. The probe printed only that they are anonymous `PhaseLayout` equations, not which one.
  - Their residuals stand at 1e-11 to 8.5e-10, the scale of the reported 5.01e-10. Their line searches accept only 1/64 to 1/4096 of a full step, alternating up and down (for example 3.4e-10, 2.3e-10, 2.8e-10, 1.9e-10). Or they accept none at all: a single step, then stalled at 3.8e-10 to 8.5e-10.
  - The step passes (`StepEquations`, tolerance 1e-9) behave the same way at 1e-9 to 2e-6. They take full steps down to about 1e-9, then accept only 1/16 to 1/256 of a step.
  - This is a residual at its rounding floor: about 1e-10 for these closures, against a tolerance of 1e-11. No direction lowers it further, so the line search stalls, and the substep halvings cannot help.
- **Not the seeds' mechanism.** In seeds 77 and 15 the step pass's first Newton holds a residual of 0.10 to 0.13, which is one line law out by the whole 19.6 kPa or 33.9 kPa drop. alpha0 is 2.95e-16, so the iterate never moves. Here alpha0 = 1 and the residual is at rounding. Only the message is shared. This run proves nothing about the seeds' cap, and the candidate is still a fluid trace.
- **Proving it for the seeds without running them.** Build the seed-77 island from its printed state with the seed's own crude (the harness's medium-crude preset with its stated contents, not a two-cut oil), and read `maximumStep`'s argmin in a test. The two-cut fixtures of WPT-1 did not cap.
- **Fix proposals for this stall** (place: the closures' acceptance, `SparseNewton`'s line search or the closures' tolerance; the owner chooses):
  - **A: accept at the rounding floor.** A closure whose line search cannot lower a residual already below a floor (for example 1e3 × the tolerance, 1e-8) accepts its iterate. A rejected trial step, per `rules/physics.md`, not a hold. Failure modes: a closure that is genuinely 1e-8 off is accepted; conservation is untouched, because the booking states the amounts. Pins: none moves on a path that converges today.
  - **B: tolerance from the closure's own scale.** The 1e-11 becomes a multiple of the rounding of the rows (energy and volume at the vessel's scale). Failure modes: the tolerance moves on every vessel, so the step paths' pins move.
  - **C: name the closure first.** One more probe line, the equations' `getClass().getName()` and the caller's frame, before choosing between A and B. That is a second run of `ConvertersTest`, alone, and needs the main thread's word.
- **Probe lines that matter** (the hold's slice):
```
WPP1 [island 11 ticks 4628-4728] STALLED StepEquations residual 1.190874e-09 tolerance 1.000e-09 steps 9: alpha0 1, accepted 1 down to 1.19e-9, then 0
WPP1 [island 11 ticks 4628-4728] STALLED (closure) residual 5.837733e-10 tolerance 1.000e-11 steps 3: 1/4.768e-07/5.837733e-10 twice, then 0
WPP1 [island 11 ticks 4628-4728] ITERATION LIMIT (closure) residual 1.196920e-10 tolerance 1.000e-11: alpha0 1, accepted 3.125e-02, residual 3.4e-10..1.2e-10 alternating
WPP1 [island 11 ticks 4628-4728] STALLED (closure) residual 8.499689e-10 tolerance 1.000e-11 steps 1: 1/0/8.499689e-10; caps so far 0
```

## The converter world's stall named, and seed 77's island on its own crude (WPP-1, follow-ups)

**Option C: one more run of `ConvertersTest`, alone.** The hold was the same: island 11, committed 4654, 5.0128e-10. The probe stopped at its 400-line limit, at ticks 4653–4703.

- **Which closure.** 362 of the 400 failures are `PhaseLayout.wallClosure`, reached from `InventoryEquilibrium.close:295` ← `ConservativeTransport.reconstruct:163` ← `PassiveStepSolver.solvePasses:746`: the restate after each step pass. The vessel is node 1, the converter's tank. It is open (capacity infinite), 428.4 kg, 298.13 K, 101 301.8 Pa, 0.4953 m³, liquid and vapour. The tolerance is `InventoryEquilibrium.CLOSURE` = 1e-11 (line 266), already there at the 2026-10-21 rename, so older than this batch. The other 38 failures are the step passes (`StepEquations`, tolerance 1e-9).
- **Correction: not a rounding floor.** WPP-1 read the stall as a residual at its rounding floor. The rows show otherwise.
  - The balance rows are at rounding. The amount rows' largest term is 1.0 of its scale, with values near 1e-16. The energy row: U = −1.291e8 J against an energy scale of 1.291e8, value 4e-14 to 2e-12. The wall row is 0. Nothing large stands against the 1e-11.
  - The residual sits in the equilibrium rows. Row 32 is the largest in 320 of the 362 failures (row 21 in 42), with rows 28–32 rising from −5.5e-11 to −9.9e-11 in one sample. These are the last five equilibrium rows, which by the row order are the vapour/liquid fugacity rows of the heaviest components that keep a vapour slot in the open tank (component names not printed). Over the failures the residual runs from 1.0e-11 to 9.7e-10, median 4.7e-11.
  - Their spread under 4-ulp nudges of the iterate is 2.0e-14 to 4.4e-14. So the residual is 400 to 40 000 times above rounding, and a full Newton step should remove it (each row is linear in its own log-ratio unknown, slope −1). Yet the line search accepts 1/16 to 1/4096 of a step, the residual alternates, or it accepts none.
  - So the Newton direction does not lower these rows. The likely cause, inferred: these components' vapour is a trace (at 298 K, a heavy cut's vapour mole fraction is far below 1e-15), and the decode or the trace rule does not follow the unknown there. Not proven.
- **What brings it.** Nothing in the closure reads the converter. Its generator and void only keep the island flowing, so the tank is restated after every pass. From the code, any open vessel of a heavy crude at ambient with a vapour slot meets the same rows. The converter world is the first test that restates such a tank for thousands of ticks.
- **Fix proposals** (the owner chooses):
  - **A: name it first.** At a failing closure, print the failing rows' components, their decoded vapour amounts, and the Jacobian column of each row's own unknown against a central difference. One more run of `ConvertersTest`.
  - **B: a vapour trace leaves the closure's layout.** A component whose vapour mole fraction is below the trace cutoff (`TraceTruncationPolicy`) loses its vapour slot in the closure, as `reactivate` and the frozen support already allow for a step's layout. Failure modes: a slot that returns at once (hysteresis). Pins: paths with heavy vapour traces move.
  - **C: the balance rows decide the closure.** Accept a closure whose amount, energy and wall rows are within 1e-11 and whose equilibrium rows are within 1e-8. A trace's vapour carries about 1e-20 mol, and an ln-fugacity error of 1e-8 moves no mass. Failure mode: a component that is not a trace is left 1e-8 off its equilibrium. Pins: none on paths that converge today.

**Seed 77's island on the harness's crude, with no seed run.** A test fixture (`tmp/wpp1/seed77/Seed77CapTest.java`):

- **What it holds.** The network model; the Tia Juana feed (`TiaJuanaTestCatalog`, `tjl20_methane_nitrogen`); its 753 K, 1 atm equilibrium liquid, as the harness's hot generator gives it. The tank is rigid, 1 m³, with 221.96 kg of coke, at 714.2432 K and 185 352.9 Pa, at the printed state.
- **The tank's nitrogen.** On the hot liquid alone the tank has no gas at that pressure (776.2 mol of liquid). The harness places every tank holding N₂ at 1 atm (about 40 mol in 1 m³). With 1.81 mol of N₂ added, the tank fills the wall with 9.3405e-5 m³ of gas holding 2.926e-3 mol (the seed: 9.3405e-5 m³ and 2.941e-3 mol), mostly N₂ (1.67e-3 mol) with light cuts.
- **The island.** The generator at 244 kPa, junctions 15, 1 and 11 at their printed pressures (11 with its 4.8e-22 kg of dust), the tank on a 0.02 m line from junction 11, and two voids.
- **Result: no cap.** The first step converges at dt = 4 s. In its first two Newton iterations, no amount's `.99 x / −d` falls below 1.
- **What it still lacks against the seed's island.**
  - The liquid: 777.6 mol against the seed's 809.8 mol in the same volume. The seed's oil is about 4 % lighter per mole after 5 000 ticks of coking and mixing; its per-component amounts, the traces included, were not printed.
  - The carried edge flows: the seed's first Newton starts at 3.47 kg/s through the line, the fixture at the pipes' own start.
  - The island's own compound list (20 compounds) and its compressor, filters and junction holdups (junction 11: 6.28e-3 m³).
  - The contents (tags) are not among them: `StepEquations` reads no tags.
- **Still unknown.** The seeds' capping column. A probe line in the harness run (the tank's per-component amounts at the hold) would let the fixture carry them; without it, the fixture cannot reach the seed's composition.

## The converter world's closure: a vanishing bubble, not a held trace (WPP-1, option A)

One more run of `ConvertersTest`, alone. At each failing `wallClosure` of node 1, the probe printed the four largest equilibrium rows: their components and slots, the decoded amounts, the share of each slot against the trace cutoff, the Jacobian entry of each row on its own unknown three ways (the build's tangent column, a forward difference on the equation of state, a central difference), and the full and 1/16 trial steps. 362 failures were printed. Same hold.

- **The expectation is refuted: nothing is held at a floor.**
  - The failing rows are the vapour/liquid rows of crude_pc02 to crude_pc05 (row 32 = crude_pc05; 320 failures) and of methane to isobutane (row 21 = methane; 42 failures).
  - Every one of the 1 448 amounts read stands above the trace cutoff, 1e-6 of its slot. The smallest share is crude_pc05 at 5.5e-6, with 4.6e-10 mol of vapour against 207.8 mol of liquid.
  - The decode is exact: v = n / (1 + e^(−r)), no floor. The closure has no `project` (`SparseNewton.Equations` default), so `TRACE_RETENTION` does not act in it.
  - The Jacobian is right: on each row's own unknown, the tangent, forward and central entries agree to six digits (−0.99999249 for crude_pc05, −0.52450 for methane).
  - So the amount does follow its unknown, and the row is a live equation.
- **What fails: the bubble's size is nearly singular.**
  - The tank is open, at 298.13 K and 101 301.8 Pa, with 1 905 mol of liquid and 5.9e-5 to 8.6e-5 mol of vapour: a vapour fraction of about 4e-8, some 2 mL of gas.
  - The rows want own-unknown changes of 1e-11 to 1e-9. The Newton direction instead moves every vapour log-ratio by one common amount: 5.7e-5 to 96, median 1.2e-2, the same for every row of a solve. That common shift is the bubble's size.
  - At fixed pressure (the open wall) and fixed energy, only the energy row decides the size, through the bubble's latent heat. At a vapour fraction of 4e-8 that row hardly feels the size. Its own value is at rounding: median 3.9e-14, up to 1.7e-11, of U = −1.29e8 J. Divided by a near-zero sensitivity, it becomes a large common shift.
  - The full step therefore raises the norm: by a median 2 200 times, from 3.1 to 1.5e11 times. The fugacity rows take the shift's second-order part, and the line search finds no descent below about 1e-10.
- **Why this world.** The open tank holds live crude: the dry medium crude with its dissolved methane to butanes, fed at 200 kPa. At ambient the oil sits at its bubble point. The open wall vents what the oil gives off, so the tank stays at that point with a vapour of near zero size. Nothing in the closure reads the converter; from the code, any open vessel of live crude at its bubble point meets this. The D34 fold acts only below `FluidThermodynamics.PHASE_TRACE_FRACTION` = 1e-9 of the vessel, and 4e-8 is above it. The closure, its 1e-11 and the 1e-9 fold are older than this batch.
- **Fix proposals** (place: the closure's own stage, `InventoryEquilibrium.close` and its layout's support; the owner chooses):
  - **A: fold a vanishing phase in the closure's support.** A phase below a share of its vessel's amount (for example the trace cutoff, 1e-6) leaves the support before the Newton, not only after it as D34 does. The 8e-5 mol fold into the liquid.
    - Exactness: the equilibrium stays exact for every component in the phases kept, and conservation is exact (folded, not dropped).
    - Pins: vessels that today keep a phase between 1e-9 and 1e-6 of their amount.
    - Failure modes: a vessel crossing that share alternates unless the fold has the reactivation's hysteresis; a just-forming phase appears later, one share later.
  - **B: the bubble's size as the closure's unknown.** Take the vapour fraction as one unknown, scaled by the slot's own amount, so the energy row's sensitivity is not divided by a near-zero total.
    - Exactness: unchanged.
    - Pins: every two-phase vessel's iterates; the converged states agree to tolerance.
    - Failure mode: a larger rework of `PhaseLayout`.
  - **C: an open vessel's vapour is not held** (design): the open wall vents every vapour at once. Physically right for an open tank, but it changes what open vessels hold; owner design.

Probe lines (option A run, the first failure; `tmp/wpp1/run-a.txt`):
```
WPP1 [island 11 ticks 4628-4728] STALLED residual 5.837733e-10 tol 1e-11: wallClosure <- InventoryEquilibrium.close:295 <- ConservativeTransport.reconstruct:163; node id 1 RESERVOIR; T 298.1347 P 101301.76 L 1.904606e+03 mol V 5.852325e-05 mol
  row 21 Methane vapour: f 5.838e-10; vapour 2.772830e-05 mol (share 0.474); J own tangent -0.524501523 forward -0.524501538 central -0.524503024; d own -3.697643e-04 (wanted 1.1e-09); at x+d: f 1.799e-09
WPP1 ... ITERATION LIMIT residual 9.918512e-11: row 32 crude_pc05 vapour: f -9.919e-11; vapour 4.722533e-10 mol (share 5.501e-06, cutoff 1e-6: above); J own -0.999992489 (all three); d own 5.266979e-04 (wanted -9.9e-11); at x+d: f -2.594e-09
```

## Seed 77's cap named: hydrogen chloride in junction 11 (the owner's one further run)

Seed 77 alone, form C, 240 slices, 1 harness thread, with the probe uncommitted: `maximumStep`'s argmin and its next three bounds wherever alpha < 1e-12, and at the hold every node, pipe and start flow at full precision. The hold was the same: island 45, tick 7528, residual 0.10463544023700783. The run's only bounds below 1e-12 are the hold's 20 step sizes, every one on the same column.

- **The capping unknown.** Junction 11's hydrogen chloride, liquid slot (the total; local column 19, column 88).
  - The junction holds 6.87e-24 mol of it (encoded 1.17e-24 of its 5.86 mol amount scale). Its clamp floor is 1.17e-30, which is 1e-6 of its own value: a resolved fluid trace's floor follows its seed (`differenceFloors`, `resolveTraces`), so every trace stands above its floor at a pass's start.
  - Its direction is −5.35e-4 encoded (−3.1e-3 mol), 4.6e20 times what the junction holds, so alpha = 2.17e-21. The next three bounds (methane, ethane, n-pentane at the same junction) are about 30.
- **Why the direction is negative.**
  - Tank 2 holds 3.11 mol of HCl in its liquid (about 3.3e-3 mol per kg of oil), from the crude's chloride. Of its 2.94e-3 mol of gas, 1.40e-3 mol is HCl.
  - Pipe 3 runs from the tank to junction 11. Its start flow is −3.08e-10 kg/s: at rest, slightly toward the tank. Junction 11 is fed HCl-free crude from junction 1 (3.47 kg/s) and drains to void 13.
  - The junction's stock rows read the line's stream on the live upwind (`StepEquations` line 1282, `donorAt`: `flow>=0` picks the first end, the tank). The Jacobian's column for pipe 3 is a one-sided difference of 1e-6 kg/s, which crosses the start flow's zero. So it samples the tank as the donor and states that each kg/s on that line moves the tank's HCl concentration through the junction.
  - Newton asks for −0.9 kg/s on the line into the tank. Through that column it takes the tank's concentration out of the junction: of the order of dt × 0.9 kg/s × 3.3e-3 mol/kg, about 1e-2 mol at dt = 4 s. Found −3.1e-3 mol.
  - The physics: the opened flow leaves the junction for the tank, carrying the junction's own HCl. The HCl-free feed flushes the rest, so the amount falls by at most its 6.9e-24 mol.
  - The frozen donor of the junction mixture (`junctionDonorFirst`, lines 196–203, the same defect class at zero flow) does not reach these rows. At a start flow of exactly 0 the tank is the donor outright.
- **Seed 15.** Its printed state has the same signature: rigid coked tank 6 at balance with its line, the line law out by the whole 33.9 kPa drop, the iterate unmoved at all 20 step sizes. That run printed neither the line's start flow, nor junction 8's HCl, nor alpha0, so the same column is likely but not shown.
- **Regression fixture without the seed** (`tmp/wpd1/seed77-r2/Seed77HoldFixtureTest.java`, not committed). It rebuilds the island from the DUMP alone: six nodes, six pipes, and the start flows as the solver's carried point (`PassiveStepSolver.carry`), on the island's own 22 compounds. It caps on the same column at 2.17e-21, and the step stalls at residual 0.10463544023700783, the seed's to the bit. With the tank line's start flow at exactly 0 it caps the same way.
- **Fix proposals** (place: `StepEquations`' trace rule, `maximumStep` and `project`; the owner chooses):
  - **A: a fluid trace's floor relative to its node.** As for a solid moment, set the clamp floor to `TRACE_CLAMP_FRACTION` of the node's amount scale, not of the trace's own value. 1.17e-24 is then far below its floor; it no longer caps, and `project` keeps `TRACE_RETENTION` of it.
    - Exactness: the converged point and conservation are unchanged; the booking states the amounts.
    - Pins: paths where a fluid amount below 1e-6 of its node bounds a step today.
    - Failure mode: a small real amount drained in one step is projected, not approached by the `.99` rule.
  - **B: a bound below 1e-12 does not bound.** An amount whose `.99 x / −d` falls under 1e-12 leaves `maximumStep` for that iteration and is projected as a trace. A numerical guard then rejects or reshapes a trial step instead of holding, as `rules/physics.md` asks.
    - Exactness: unchanged.
    - Pins: none moves on a path that converges today. This run's only bounds below 1e-12 were the hold's.
    - Failure mode: an amount that really empties within 1e-12 of a step is clipped by `project`, not approached.
  - **C: the derivative at the switch** (outside the trace rule; named for the record). The stock rows read the frozen donor of the pass as the mixture does, or the edge column's difference stays on the start flow's side. It removes the false direction itself.
    - Pins: every step whose line starts within 1e-6 kg/s of rest, which is many settled islands.
    - Failure mode: an active-set change for every line that reverses.

Probe lines (`tmp/wpd1/seed77-r2/gradle.txt`):
```
WPD1 CAP #1 [island 45 ticks 7428-7528] pass 0 newton iter 0 residual 1.046354402e-01 dt 4: ARGMIN column 88 node id 11 JUNCTION local 19 = HydrogenChloride liquid (total) value 1.173112070e-24 clampFloor 1.173112070e-30 differenceFloor 1.173112070e-24 direction -5.402772305e-04 bound 2.149601878e-21; next column 69 Methane liquid value 1.707655090e-05 direction -5.697656435e-07 bound 2.967147209e+01; ...
  PIPE 3 id=1868221486761268157 1->2 x0=-3.0783413686403360e-10 (tank 2 -> junction 11)
  NODE 1 id=2 RESERVOIR state T=714.2432 P=185352.9 G: HCl 1.3966975e-03 of 2.9406e-03 mol | L: HCl 3.1145252 of 809.82 mol
  NODE 2 id=11 JUNCTION state T=753.0109 P=187512.2 L: HCl 6.873374423e-24 of 5.8591 mol
SEED77_FIXTURE step failed at dt 4: Newton line search stalled at residual 0.10463544023700783; active-set pass=0
```

## WPD-2 fix 1: a fluid trace's step floor is relative to its node (built)

- **The change.** `StepEquations` (the clamp floors): a fluid amount's floor is `TRACE_CLAMP_FRACTION × max(PhaseLayout.BULK_DIFFERENCE_FLOOR, differenceFloors[column])`. `BULK_DIFFERENCE_FLOOR` (1e-4) names the bulk floor `PhaseLayout` already put under an unresolved layout's amounts (its two uses read the constant now).
  - The unit: the total amount unknown is the component's amount over the node's summed amounts (`PhaseLayout.encode`, `amountScale`), so the floor is at least 1e-10 of the node in every layout. `componentScales` scale rows, not unknowns.
  - Unchanged: the difference floors, `project` and `maximumStep`.
- **Regression** (`TraceStepFloorTest`; the island from the probe's dump as a test resource):
  - With the line at −3.1e-10 kg/s the step is accepted at dt = 4 s in 4 Newton iterations, residual 4.3e-10. With the line exactly at rest it takes 5, residual 5.6e-12. The smallest alpha over the step's Newtons was 4.2e-5 and 1.4e-2 (temporary print, not committed).
  - The junction's HCl stands below its floor of 1e-10 (it was 2.2e-21 bounding the step before). Crude enters the tank at 0.034 kg/s, 0.13 kg in the step.
- **Picked set.** `affected.mjs select --since HEAD`: 330 test classes (2 094 tests), 5 hold-gate classes (87 tests) and `FluidSolverRegressionTest`: 0 failures, 0 errors. The three-tank pumped fill the constant names, on the lane's left-out list, passes alone: steady, certified at tick 6700. chain-100: 3 accepted, 0 rejected, 19 Newton iterations.
  - No pin failed its bound. No stored results of this branch existed to diff the printed references against.

## WPD-2 fix 2: a vanishing phase leaves the closure before its Newton (built, option a)

- **The share test.** `FluidThermodynamics.belowShare` takes `open` beside `rigid`: an open vessel's gas (`inventory.open()`, a wall with no capacity limit) is judged by its moles alone. D38 C's volume test exists because folding a gas moves a liquid node's pressure. An open wall fixes the pressure, so a fold cannot move it. Everywhere else D38 C and E5 stand.
  - One test for every reader. The closure's fold (`InventoryEquilibrium`), `vanishing`, `nothing` and `collapsing`, the outer phase check and its D39 B refusal (`StepPhaseRules`), the active set (`PhaseActiveSet.open`) and the collapse proposal (`PassiveStepSolver`) all pass `open`; a junction is never open.
  - A closed slack bag (`wallCapacity` = +volume, not open) is left as it is: the code gives no reason to treat it as open.
- **The closure.** `InventoryEquilibrium.close` folds every fluid phase of its starting state below the share (`nothing`) by D34's rule before the layout. Nothing leaves the vessel. The phase comes back only through the outer phase check, whose D39 B refusal is the hysteresis.
  - D38 C's "a phase that does not shrink keeps the trace share alone" now holds everywhere but the closure's start (the `VANISHING_SHARE` javadoc and `fluid-interval.md` say so).
  - The fold's effect in the converter world's tank: 1.7 J of 1.29e8 J, about 2e-6 K, and no pressure change.
- **Regression** (`VanishingPhaseClosureTest`, live crude at its bubble point, 1 905 mol):
  - An open tank's bubble of 4.4e-8 by moles (4.1e-6 by volume) folds and the tank closes: no vapour, every amount exact, energy row −1.3e-15, at its ambient.
  - An open tank's vapour at 1e-5 stays. An open tank heated 2 kJ boils on (share 1e-3, rising).
  - A closed tank pressed taut to 316 kPa with a 3.8 mL bubble (2.6e-7 by moles) keeps it, bit for bit against the run before the fix.
  - The first form of the closed case sat at 101.30 kPa, below its 101 325 Pa ambient with V at capacity: on the slack/taut switch of the closure. It stalled at residual 1.95e-4 before the fix as after. A tank exactly at that switch may stall in play too; not followed here.
- **Picked set** (`affected.mjs select --since HEAD`, before at HEAD and after, same picks): test 461 classes, 2 875 tests; holdGates 13 classes, 96; equipmentGates 23; `FluidSolverRegressionTest`. Failures: `LanguageFilesTest` alone, both times (the translation commit). No hold.
  - One pin moved: `PhasePortPriorityTest` drain-5.0, a closed nitrogen tank drained of its water. At slice 28 its 7.6e-8 water folds at the closure's start: end pressure 101 325.042894 → 101 325.042910 Pa (+1.6e-5), T +1.3e-8 K, the gas vented in the slice 6.9977247e-4 → 6.9977234e-4 (−1.9e-7 relative). Dry at slice 28 as before; the test's bounds hold.
  - Otherwise every printed reference is unchanged; only timings and allocation counters move (S1 bytes a step 146 492 → 146 609 and 143 280 → 143 184).
