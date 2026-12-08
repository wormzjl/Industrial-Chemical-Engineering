# Step 0: what a flow valve's modes cost today (count review)

Batch `2026-12-08-valve-law`, step 0, approved by the owner on 2026-12-08. Diagnostics only: no solver result changes.

**The first count (sections "What ran" to "Flow valve validity") is not valid:** only 4 of its 103 flow valves stood where flow can pass. The valid count is the second count, at the end of this file.

## What ran

- `ad95d4419` adds three counters to `SolverDiagnostics`, counted in `PassiveStepSolver.solve`:
  - `valveModeChanges`: a converged pass's device change that moves a flow valve between `VALVE_OPEN` and `VALVE_REGULATING`;
  - `valveFailureOpenings`: a failed pass solved again because `DeviceModes.openStarved` or `openFailedRegulators` opened a flow valve;
  - `valveBalanceRestarts`: the regulated balance started for a flow valve's change to regulation.
- `2ff5e4b79` adds `-PholdFuzzFlowValves=true` to `tools/unified-thermo-port-forms/hold-fuzz-bundled/`:
  - a drawn valve whose hash of seed and position has bit 0 clear becomes a mass-flow control valve (0.02, 0.2, 2 or 20 kg/s);
  - the valve sits on a straight pipe joined along its facing, upright ones included;
  - at 3000, 6000 and 9000 ticks after the last placement, each flow valve gets a new target (0 to 20 kg/s), unless it is the same.
  - The option adds no random draw. That the lines are unchanged with the option off is from reading the code, not from a run.
- Runs: one compile; one 8-seed check (refused 0, 4 flow valves, 11 edits); seeds 1 to 200 once, 8 threads, with
  `-PholdFuzzCounters=true -PholdFuzzDefaults=false -PholdFuzzFlowValves=true -PholdFuzzVerbose=true`. The verbose flag only prints each
  island's end state to the Gradle log (not tracked).

## The 200-seed report

```
SUMMARY seeds=200 clean=200 threads=8 slices=120 factor=4 wallMs=37427 seedMsSum=149490 flowValves=103 retargets=247
COUNTERS implicitSolves=20761 activeSetPasses=23388 newtonSolves=28826 newtonIterations=97454 jacobianBuilds=35679 residualEvaluations=222359 stepAttempts=19521 stepAttemptsAccepted=18456 equationGateRejections=0 reconstructCalls=20638 restIntervals=13052 restStops=24 junctionCrystalSettles=0 phaseSeeds=147 phaseRefusals=88 balanceStarts= balanceIterations= balanceSweeps= balanceLaws= balanceUnconverged= balanceFlashes= newtonSolvesPreconditioned=11447 newtonIterationsPreconditioned=52113 newtonIterationsFresh=35679 newtonIterationsStale=61775 newtonStepEvaluationsFresh=114389 newtonStepEvaluationsStale=73184 newtonRefreshesStalled=13300 newtonRefreshesAged=2986 newtonRefreshesFailed=311 newtonBacktracks=90130 tagPasses=0 tagSolves=0 reactionEvaluations=0 reactionPlans=0 speciationExchanges=0 solidExchanges=0 saltExchanges=0 accountExchanges=0 valveModeChanges=3 valveFailureOpenings=0 valveBalanceRestarts=3 certificatesIssued=1093 certificatesRenewed=0 certificateWakes=35 couplingWakes=0 materialisations=661
```

- The run refused nothing (refused 0 on every seed) and wrote no `CLASS` line: every seed ran clean.
- 81 seeds have an `fvalve[` in their layout: 103 flow valves, 22 of them upright, and 247 target edits submitted.
- Counts out of 23 388 `activeSetPasses`: `valveModeChanges` 3 (1.3e-4), `valveFailureOpenings` 0, `valveBalanceRestarts` 3 (1.3e-4).
- Island end states (verbose log, end state only): 4 connections carry a `MASS_FLOW` valve, all at control revision 4. Their last modes are
  2 `VALVE_OPEN`, 1 `VALVE_REGULATING` and 1 `CLOSED`, and 3 of the 4 had flow at the end. Pressure valves in the same run: 86 drawn,
  2 in an end island.

## What I am not sure of

- I did not trace why the other 99 flow valves (and 84 of the 86 pressure valves) are in no end island. The share is low for both kinds.
- The counters count pass-level changes only. A mode that a start rule sets when a solve starts (`PassiveStepSolver` lines 500 to 526) is not
  counted. Examples: a target of 0 that starts `CLOSED`, or a starved valve that starts open.
- `valveModeChanges` leaves out moves to or from `CLOSED` and `VALVE_CONFLICT`, as the brief defines it. It tests `flowValve(pipe)`, which leaves out bare valves.
  `valveBalanceRestarts` keeps the solver's condition. Every harness valve has a sensor, so the two tests agree in this run.
- The harness's `Host.refused` does nothing, so `refused=` counts only throws at submission, and `retargets=` counts submitted edits.
- With 8 threads the counters are not attributed per seed, so the run does not show which seeds made the 3 changes.
- Six counter names print with no value (`balanceStarts` to `balanceFlashes`). `SolverDiagnostics` has no counter with these names. The harness already did this before this step.
- After the 8-seed check, I amended commit 2 for one code comment (the citation for upright valves). No code changed.

## Held seeds

| Seed | Class | Layout has `fvalve[` | Island shows a `ControlValve` | Last mode |
|---|---|---|---|---|
| none (200 clean) | | | | |

## Flow valve validity (main thread's addition, from the first run's verbose log)

The first 200-seed run already had `-PholdFuzzVerbose=true`, and each seed replays exactly. So a second run on the 81 seeds would print the same
island descriptions. I read them from that run's Gradle log and made no second run. The three counters for the 81-seed subset equal the
200-seed values, 3, 0 and 3: a counter needs a mass-flow `ControlValve`, and the other 119 seeds have none. Only `activeSetPasses` for the
subset is not known.

Flow-valve connections in the 420 end islands, by last mode (average flow over the last interval):

| Last mode | Connections | Average flow above 1e-9 kg/s | Seed, target, average flow |
|---|---|---|---|
| `VALVE_REGULATING` | 1 | 1 | 145: 0.2 kg/s, 0.2 |
| `VALVE_OPEN` | 2 | 2 | 4: 2 kg/s, 0.0799; 55: 20 kg/s, 0.00532 |
| `CLOSED` | 1 | 0 | 185: 2 kg/s, 0 |
| other | 0 | 0 | |
| no result | 0 | 0 | |

- 99 of the 103 placed flow valves are no `ControlValve` connection at the end. From the layouts:
  - 85 have a neighbour on only one face of their axis. The generator puts a device at the far end of its run, so they are dead ends that no flow can pass.
  - 18 have pipes on both faces, and 4 of these are the connections above. I did not trace why the other 14 are not in an island.
- Upright flow valves: control kept (the game fits a control valve on an upright straight pipe). This touched 22 of the 103, and none was registered `Passive`.
- Target edits on a valve that carried flow: the end states cannot show flow at the time of an edit. The 4 valves in islands each took all 3 edits
  (control revision 4), so at most 12 of the 247 edits reached a valve in an island. The 3 that had flow at the end took 9 of them. The other 235
  edits went to valves in no end island.

## Second count (step 0d)

Approved by the owner on 2026-12-08 ("Yes, second count"). Diagnostics only. Branch tip before this section: `0d0d2655c`.

**What ran**
- `24a656121` adds `flowValveSolves` (implicit solves whose graph holds a flow valve) and `flowValvePasses` (their passes). From then on,
  `valveFailureOpenings` and `valveBalanceRestarts` count only in those solves. All four counting places are in `PassiveStepSolver.solvePasses`.
- `0d0d2655c` changes the harness: one flow valve per seed, on a plain pipe between two boundaries.
  - The pipe must have exactly two joined neighbours on opposite faces. The join rule is the compiler's own: `Device.joins` on the
    registered forms of the two blocks. Each side must reach a tank, generator or void without passing the pipe or a boundary.
  - Of these pipes, the one with the smallest unsigned hash of seed and position is chosen. Drawn valves keep their pressure control.
  - Facing, read in `PhysicalFluidTopology`: an actuator's outlet is the face it points at (`outletAt`), and its control run is stated
    from its node (`fromStart`). So positive flow leaves through the facing face, and the valve points downstream.
  - Rule: point away from the one side that reaches a generator; else toward the one side that reaches a void; else use hash bit 3.
  - A flow tally runs per solved interval: `FVALVE` lines and the `SUMMARY` fields.
- Runs: one compile; seeds 1 to 24 on 4 threads; seeds 1 to 200 once on 8 threads, with
  `-PholdFuzzCounters=true -PholdFuzzDefaults=false -PholdFuzzFlowValves=true` and no verbose flag.
  - The 24-seed check: refused 0; 15 valves; 9 flowing (9 regulating, 6 open); regulating valves at their targets (2.0, 0.2 and 0.2 kg/s).

**The report (seeds 1 to 200)**
```
SUMMARY seeds=200 clean=199 threads=8 slices=120 factor=4 wallMs=76458 seedMsSum=199809 flowValves=121 flowing=63 regulatingValves=37 openValves=53 retargets=286
COUNTERS implicitSolves=20940 activeSetPasses=24621 newtonSolves=30510 newtonIterations=107878 jacobianBuilds=37732 residualEvaluations=230738 stepAttempts=19651 stepAttemptsAccepted=18842 equationGateRejections=1 reconstructCalls=21167 restIntervals=13198 restStops=26 junctionCrystalSettles=0 phaseSeeds=314 phaseRefusals=134 balanceStarts= balanceIterations= balanceSweeps= balanceLaws= balanceUnconverged= balanceFlashes= newtonSolvesPreconditioned=11831 newtonIterationsPreconditioned=51721 newtonIterationsFresh=37732 newtonIterationsStale=70146 newtonStepEvaluationsFresh=105755 newtonStepEvaluationsStale=78408 newtonRefreshesStalled=11919 newtonRefreshesAged=3412 newtonRefreshesFailed=133 newtonBacktracks=76312 tagPasses=0 tagSolves=0 reactionEvaluations=0 reactionPlans=0 speciationExchanges=0 solidExchanges=0 saltExchanges=0 accountExchanges=0 valveModeChanges=411 valveFailureOpenings=29 valveBalanceRestarts=396 flowValveSolves=12876 flowValvePasses=15982 certificatesIssued=1127 certificatesRenewed=0 certificateWakes=31 couplingWakes=0 materialisations=694
CLASS e:new seeds=1 smallest=156 list=[156]
```
- Refused: 0 over all seeds. **Gate: flowing 63 (40 or more), regulatingValves 37 (10 or more), openValves 53 (10 or more): gate met.**
- Shares, over `flowValvePasses` (15 982) and over `activeSetPasses` (24 621):
  - `valveModeChanges` 411: 2.57 % and 1.67 %;
  - `valveFailureOpenings` 29: 0.18 % and 0.12 %;
  - `valveBalanceRestarts` 396: 2.48 % and 1.61 %.
- Passes per solve: 1.241 with a flow valve (15 982 / 12 876); 1.071 without (8 639 / 8 064).
- Against the first run (same seeds, 4 valves in flow), first then second:
  - `implicitSolves` 20 761 and 20 940; `activeSetPasses` 23 388 and 24 621; `newtonIterations` 97 454 and 107 878;
  - `stepAttempts` 19 521 and 19 651; `stepAttemptsAccepted` 18 456 and 18 842; `newtonBacktracks` 90 130 and 76 312.
- The 121 valves by what they did: every one stood in a solved island at least once. 58 stood there but never flowed.
  10 flowed regulating only, 26 open only, and 27 in both modes. 40 are upright.
  - By facing: 87 `facing=layout` and 34 `facing=hash`. 61 of the 63 flowing valves are `layout`, and only 2 of the 34 `hash` valves flowed.

**What I am not sure of**
- The tally counts every solved candidate result. The harness cannot see at that point whether the coordinator commits it, so a refused
  interval's result counts too.
- I did not trace why 58 valves never flowed. Two parts are likely: a `hash` valve set against the flow passes nothing (a flow valve passes one way),
  and a line with no driving difference carries nothing. The split between the two is not measured.
- `valveModeChanges` counts both directions between `VALVE_OPEN` and `VALVE_REGULATING`, and only pass-level changes. Modes set by a start rule
  when a solve starts (`PassiveStepSolver` lines 500 to 526) are in no counter.
- Seed 156's hold status names a "Phase/device active-set cycle" but not which device cycled. I did not replay or trace it.

**Held seeds**

| Seed | Class | Layout has `fvalve[` | Held island has a `ControlValve` | That connection's last mode | Status (start) |
|---|---|---|---|---|---|
| 156 | e:new | yes, `fvalve[2.0kg/s]@0,2,1>DOWN`, `facing=hash` | yes: pipe 4, junction at 2 m to the tank's vapour port | `VALVE_OPEN`, flow 0 (tally: 21 intervals, never flowing) | HELD: Substep refinement exhausted: Phase/device active-set cycle; reasons: Backward-Euler boundary reopened 20, line search stalled 7, singular Jacobian 5, active-set cycle 7, iteration limit 1 |
