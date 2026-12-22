# One port-account class for the cut units

Asked by the owner on 2026-12-22: "One port-account class for the cut units". The desalter, the boiler, the trickle-bed
reactor and the cooling tower meet their lines at ports with accounts behind them. Each wrote the same machinery for itself.

## Summary

- **The machinery stands once.** `UnitCut` (all four) holds the schedule, the generator's plan, the island's growth and the
  booking. `LoggedUnitCut` (desalter, boiler, reactor) holds the dated logs, the reads, the wakes, the pruning and the outlet
  law. `UnitPorts.Kind` holds a unit's nozzles and boundary nodes.
- **Lines:** the four cut classes went from 2,433 to 1,035; the shared classes and `UnitPorts` from 41 to 1,112. A fifth cut
  unit writes its nozzles, its pressures and its law, about 200 lines, and no booking code.
- **No result moved.** Every test reference stands. No saved format, facts field or packet changed.
- A unit overrides only what its physics differs in. The differences are below.

## Where the four differed on purpose (kept)

| Difference | Unit | Why |
|---|---|---|
| An inlet's plan reads the rate its cycle planned, not a mass | Boiler | The level law sets the feedwater's rate |
| The steam rate is the last credit's over two cycles, bounded by the slice's cap | Boiler | Steam leaves as it is made; the blowdown and the others give their whole account over a cycle |
| Slices of the inlets do not end at the cycle's ticks, only the outlets' | Desalter | Its inlets are read behind the cycle |
| The wash port waits for the crude port's island | Desalter | The wash is a ratio of the crude's arrivals |
| The logs hold masses alone; `ahead()` counts a composition read before a booking | Reactor | Memory: 32,768 B a reactor |
| Outlets are compared and logs pruned once a cycle, first readings too | Reactor | |
| A unit gone is dropped once a cycle period, with its lost zones' catalyst | Reactor | `fit` drops items in the world |
| No logs; a port plans on its account as it stands | Tower | Its accounts are written only by its own cycle |

## Where they differed by accident (now one form)

None of these moves a result in a test or a steady plant.

| Was | Now |
|---|---|
| The boiler's readers woke only on the value, the desalter's also on the bound | The bound counts for all. It matters only for a reader whose bound was already past |
| A desalter's and a boiler's islands that went away stayed in three maps for the session | Dropped once a cycle period (a slow leak) |
| A tag entry of zeros was kept when nothing came back | None is kept |
| The reactor logged arrivals of 0 kg | Not logged |
| Two ledger writes a booking | One |
| The tower stopped asking at the first tower not ready | Every tower is asked. A second new tower on one island can start one cycle (5 s) earlier |
| The boiler kept a map nothing read | Removed |

## Left as it was, open

- The desalter and the boiler compare every outlet and scan every log at each decision point. The reactor does it once a
  cycle. The once-a-cycle form would do for all three. It costs time only, and a wake could then come up to one cycle later,
  so it is not changed here.

## Verification

See the batch's [README.md](README.md).
