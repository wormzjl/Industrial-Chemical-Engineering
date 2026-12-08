# Step 0: what a flow valve's modes cost today (count review)

Batch `2026-12-08-valve-law`, step 0, approved by the owner on 2026-12-08. Diagnostics only: no solver result changes.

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
