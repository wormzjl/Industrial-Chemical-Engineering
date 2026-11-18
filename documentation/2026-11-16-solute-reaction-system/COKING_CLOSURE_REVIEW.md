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
