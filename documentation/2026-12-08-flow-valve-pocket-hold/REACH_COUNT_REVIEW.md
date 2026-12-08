# Step P0: what O4, O3 and O1 would touch, and the test world (2026-12-08)

**What ran.** Probe commit `3ee695412` (the last commit holding it; reverted by `d706c994c`) adds counters behind `SolverDiagnostics.ENABLED`, counting only. One hold-fuzz run, flow valves on, seeds 1-155 and 157-200, 4 threads, defaults off, 120 slices, factor 4 (SUMMARY with its time fields left out):
`SUMMARY seeds=199 clean=199 threads=4 slices=120 factor=4 flowValves=120 flowing=63 regulatingValves=37 openValves=53 retargets=286`; every seed `refused=0`; no hold.

**Count-only check (measured).** Step 0d's 200-seed counters (`../2026-12-08-valve-law/STEP0_COUNT_REVIEW.md`) minus seed 156's own replay (`tmp/seed156/report.txt`) equal this run's exactly: implicitSolves 20 940 - 116 = 20 824, activeSetPasses 24 621 - 172 = 24 449, newtonIterations 107 878 - 1 047 = 106 831, flowValveSolves 12 876 - 94 = 12 782, flowValvePasses 15 982 - 150 = 15 832, certificatesIssued 1 127 - 3 = 1 124, materialisations 694 - 2 = 692; valveModeChanges 411, valveFailureOpenings 29, valveBalanceRestarts 396, flowing 63, retargets 286 unchanged.

## Counts (measured; file:line in `3ee695412`)

| Option | Counter | Count | Definition |
|---|---|---|---|
| O4 | o4Mints | 723 | `mintJunctions` calls that size an unsized junction (one per island compile, FluidFacts:1002, PhysicalRegistry:696). PassiveNetwork:125-137 |
| O4 | o4SizedJunctions | 2 085 | unsized junctions those calls sized |
| O4 | o4Undriven | 699 | of those, `mint.placeholders()[i]`: no source drives it, the balance left its build state |
| O4 | o4UndrivenAmbient | 434 | of those, built on the ambient placeholder (marked today) |
| O4 | o4UndrivenFluid | 265 | of those, built on a fluid the island holds (seed 156's kind; O4 would mark these) |
| O4 | o4MintsWithFluidGuess | 138 | mints with at least one such junction |
| O4 | o4UndrivenFluidMilligrams | 294 264 394 mg | sum of those junctions' sized buffer mass (294.3 kg; mean 1.11 kg) |
| O3 | o3Choices | 19 780 | one-way lines (set below) per `StepEquations` column choice. StepEquations:440-454 |
| O3 | o3Forced | 5 278 | of those, the column already forced by a dry end (`only >= 0`) |
| O3 | o3NotDonor | 3 255 | of the 14 502 free, the column read off the end that is not the donor (22 %) |
| O3 | o3NotDonorOver1Pa | 337 | of those, `abs(first - second) g abs(dz) > 1 Pa` |
| O1 | o1FlowValves | 11 875 | flow valves (`flowValve`) per solve start, `!rateOnly`, after `relieveSealedPockets`. PassiveStepSolver:588-596 |
| O1 | o1UpstreamSealed | 929 | not boundary-closed, `sealedWithout(first, e, -1)`: the upstream junction pocket can take no inflow (D58) |
| O1 | o1UpstreamSealedRunning | 523 | of those, starting `VALVE_OPEN` or `VALVE_REGULATING` (O1 would start these closed) |
| O1 | o1DownstreamSealed / Running | 28 / 4 | `sealedWithout(second, e, 1)`: the downstream pocket can let nothing out |
| flicker | flickerAcceptedSolves | 19 433 | accepted solves. PassiveStepSolver:980-991, fields 2381-2382 |
| flicker | flickerSolves / Lines | 493 / 550 | solves (lines) with an open line at rest (abs flow <= 1e-10 kg/s now and at the previous accepted solve of the same pipes and nodes) whose `columnCodes` entry changed |
| flicker | flickerSolvesOver100Pa / Lines | 107 / 107 | of those, a junction end of the line moved > 100 Pa between the two solves |

**The one-way set for O3 (read, StepEquations:444-446).** A line whose control is a `FlowControl.Mover`, or a `FlowControl.Valve` that is not bare, with its forward way not blocked: donor its first end. Or a passive or bare line with exactly one blocked way (`pipe.blocked(1) != pipe.blocked(-1)`): donor its first end when the reverse is blocked, else its second.

## Test world: first result (measured)

`FlowValveAboveFillingTankTest` (src/test/java/com/wormzjl/icheme/runtime/fluid/) builds seed 156's ten blocks at their ticks on `EventPathWorld` at factor 4. Exact specs from a replay of the harness's draws (`tmp/pocket-hold/draw/Seed156.java`): crude 353.5195514436079 K, 348 651.4015822029 Pa; every label and tick matches the stored list. Run once, alone; it fails at its first assertion:
`holds at [Held[tick=2861, island=18, committed=2761, status=HELD: Substep refinement exhausted: Phase/device active-set cycle; reasons={Backward-Euler boundary reopened=20, Newton line search stalled at residual #; active-set pass=#=7, Newton iteration limit at residual #; active-set pass=#=1, Singular Newton Jacobian: Sparse LU rejected a singular matrix; active-set pass=#=5, Phase/device active-set cycle=7}]]`.
Tick, island, committed tick and reason counts equal the stored hold. The flow and empty-tank assertions were not reached; in the stored replay (`tmp/seed156/report.txt`) the valve's largest flow over 21 solved intervals is 0.0 and the upper tank (node id 3, z = 3) holds 0 mol at the hold.

## Unsure points

- O4 counts are per compile, not per distinct junction: a junction recompiled is counted again, its mass too. Whether O4 changes any of the 265 beyond the mark (their later solves) is not counted.
- O3 counts every `StepEquations` build, accepted or not, so one line counts once per pass. A different column is not a different result; 337 is only where the head gap exceeds 1 Pa. The set includes pressure valves, movers and check-blocked passive lines, not flow valves alone; the donor of a passive line is my reading of `blocked`.
- O1 is counted at the solve start only; a valve sealed by a later pass's modes is not counted. "Running" is the start mode, before any pass.
- The flicker compares consecutive accepted solves on one solver with the same pipe identities and node ids; a structure change resets it. A junction moving > 100 Pa beside a flip does not show that the flip moved it.
- The run includes the harness's target edits (286), so the counts include the periods after them.
- The probe was checked count-only through the counters above, not by comparing results bit for bit. It did not run on seed 156, so that each counter fires on the known case is read, not measured; O1 takes `first()` as the valve's upstream end, as `relieveSealedPockets` does for a mover (PassiveStepSolver:2401).
- `NO_FLOW` = 1e-9 kg/s in the test is my bound, not the brief's.
- The test world uses `EventPathWorld`, which wires the desalter cut as the coordinator's ports (as FluidWorldAuthority does); the harness's World does not. The hold is the same.
