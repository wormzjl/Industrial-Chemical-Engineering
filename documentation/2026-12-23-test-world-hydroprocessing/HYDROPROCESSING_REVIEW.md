# Hydroprocessing test world: review

## PC

Column solver faults 2 and 3, 2026-12-23. Labels: **measured** (a run of this package), **read** (the code), **candidate**
(not checked).

### Expected

- A stripper at 0.4 to 0.8 MPa takes hydrogen and hydrogen sulfide out of hot diesel. Each tray holds a liquid and a much
  lighter gas. Steam of 20 mol/s under 135 mol/s of diesel leaves almost no hydrogen sulfide in the bottoms.
- A tray that holds the same fluid as liquid and as vapour separates nothing. A column made of such trays is no answer.

### What the code did

- **Fault 2.** The audit found a tray with x = y, flashed its fluid, and passed the tray when the flash gave two phases
  (**read**). That flash proves the opposite: the fluid does split, and the tray has not split it.
- The same check had a second gap (**measured**). At the running column's closure of 1e-3 its x-y limit followed the
  closure, but its Z and enthalpy limits stayed at 1e-7, so trays collapsed to x-y of 1e-7 to 3e-6 passed.
- **Fault 3.** The cold start gives a tray above the feed nearly the feed's composition. The diesel has a gas root of its own
  only up to 0.36 MPa at 420 K, 0.41 MPa at 440 K, 0.61 MPa at 500 K and 0.90 MPa at 560 K (**measured**). Above that the
  equation of state returns the liquid when asked for the gas, and x = y closes the tray. At 0.2 MPa the root exists.

### What was built

- `V3AcceptanceAuditor.interiorPhaseIdentity`: refuses such a tray with its own text (`trivialRootText`, which gives the
  flash's vapour fraction), and uses one limit, the larger of 1e-7 and the closure, for x-y, Z and enthalpy.
- `V3ContinuationLadder.projectedSeedOrPrevious` keeps its rule through a flag. Both forms solve the same 2 of 32 strippers
  without the rise, so the form that changes nothing stayed.
- `V3ColumnCalculator.calculateInCatalog`: when both condenser branches have failed and the top is over 0.25 MPa, the column
  is solved cold at 0.2 MPa and its top pressure rises by 1.25 a leg, each leg from the last solution
  (`V3ContinuationLadder.solvePressureRise`, path `cold/pressure-rise/from-200kpa`). A failed leg is halved at most twice;
  then the first failure is returned unchanged. The first attempts of the chain are untouched. A column at 0.25 MPa or
  less, an invalid input and a fixed pumparound heat bound never reach it.

### Results (measured)

| Set | Start commit | Now |
|---|---|---|
| 32 diesel strippers, 0.4 to 0.8 MPa, running column / sheet | 4 / 4 solved | 26 / 26 solved |
| their cost in polls | 11.0 M / 9.2 M | 12.0 M / 13.9 M |
| the same 32 columns at 0.2 MPa | 28 solved | 28 solved, same polls |
| 27 strippers, 270 to 290 °C, 0.5 to 5 % hydrogen | not run | 22 solved; all 18 at 280 and 290 °C |
| 108 reboiled strippers at 0.6 MPa, 1 or 3 % hydrogen | false columns among those accepted | 104 solved, none false |
| 13 fractionators of the survey | 11 run | 12 run |
| 24 residue and vacuum gas oil strippers of the survey | failed in the survey | 24 fail |

- Fault 2 alone solves 2 of the 32: two starts had passed through a false short column. The rise is needed.
- On the start commit a reboiled search gave 292 results (running column and sheet starts): 100 accepted, 89 of them with a
  distillate within 2 % of the feed's composition.
  The survey's own feed was not stored, so its exact case was not repeated; `V3StripperStartTest` holds three like it.
- A warm start the audit refuses gets one attempt, then the cold chain runs once (**read**): no loop.
- The 32 cases are rebuilt from the survey's files; its own list was not stored.

### References that moved

Two test classes stood on columns that were false at 0.25 MPa. Tray 1 had x = y to eight digits, and a flash of its fluid gave
27 % vapour (`V3NeuralInitializationTest`) and 58 % (`V3LearnedRecoveryTest`). They now use 0.12 MPa; the first also takes a
600 K feed and 0.2 MW of boilup, for 550 K and none. No tolerance and no other assertion changed.

| Class | Distillate, light fraction before | Now |
|---|---|---|
| `V3NeuralInitializationTest` | 24.48 mol/s, 0.500 (the feed's own) | 45.34 mol/s, 1.000 |
| `V3LearnedRecoveryTest` | 60.41 mol/s, 0.667 | 47.08 mol/s, 0.9998 |

No other reference moved. Picks at `47a026d27`: `columnGates` 421, `test` 876, `holdGates` 57 passed, 0 failed, 0 skipped.

### Limits left

- Of the six strippers that fail, four fail at 0.2 MPa itself, where the start commit fails too. Two (250 and 270 °C, 0.8 MPa)
  rise to 0.72 to 0.76 MPa and stop. Their lowest tray's gas keeps its root only to 0.79 MPa at 529 K, so the cause is likely
  that limit (**candidate**). The five failures of the 27 are all at 270 °C.
- The gas is evaluated at the whole tray pressure, with steam as a dilution term only (**read**). At its own partial pressure
  the root would last longer. That changes every column, so it is a separate decision.
- A column that cannot be solved now costs more: up to 1.45 M polls, where 0.01 to 0.11 M was enough to fail before.
- The code guide's `column-v3.md` does not yet describe the rise or the new refusal. The GameTests are due and were not run.
