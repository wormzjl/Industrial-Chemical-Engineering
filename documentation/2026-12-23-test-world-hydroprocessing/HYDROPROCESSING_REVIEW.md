# Hydroprocessing units: review

Each package adds its own part. The plan is [HYDROPROCESSING_PLAN.md](HYDROPROCESSING_PLAN.md).

## P1. Engine and sheet faults

2026-12-23, branch `claude/hydro-p1-engine-c5d66e` from `cbada79a8`. Five faults of section 2 of the plan: 1, 4, 5, 6 and 7. All five are fixed.
Causes are marked **measured** (a run showed it) or **read** (seen in code).

| Fault | Commit | Expected | Found | Fix |
|---|---|---|---|---|
| 1 | `2dda197f0` | The gas is the vapour, whatever the oil weighs | Measured: of 162 separator states (diesel, gas oil, residue; 318 to 423 K; 50 to 195 bar) 61 refused, 20 with oil in the gas slot | `DryCore.threePhaseResult` names the phase of least mass density the vapour. After: 0 and 0 |
| 4 | `dc533673d` | A recycle fills over its first passes | Read and measured: the set-flow splitter threw on the first pass | It serves its rows in order from what arrives and reports `short`. A finished run that is still short names it with `splitter.over`; a settled one fails |
| 5 | `d153b3675` | What a bed takes is at most what arrives | Measured on random beds: up to -8.6e-22 kg of vanadium and -1.8e-18 kg of sulfur | Each take in `BedCycle` is bounded by what is left, and the books use the bounded amount |
| 6 | `4eb74bf8d` | The vacuum sheet's products carry sulfur as the world's do | Read: the feed stated no contents | `CrudeUnitPlant.Residue` carries each tag's content of each compound; the vacuum feed states them |
| 7 | `443ac08be` | Gas and oil at 89 °C and 149 bar | Measured: a stability trial ran out of steps; there is no third liquid | An unresolved product is tested again on ten times the steps, as an unresolved feed already was |

### Fault 1
- The plan found no diesel state affected. On this wider grid diesel is: 1 refused at 170 bar and 6 swapped at 170 bar and over. U-300 runs at 47 bar, so it is not.
- `BalanceSteps` (the 1.5 molar volume rule) is unchanged. It runs only on feeds of two compounds. Hydrogen, oil and water are three, and hydrogen
  with oil alone has one liquid. Water with one heavy cut does pass the rule's limit from 60 bar, and PH still answered all 15 three-phase
  states from 2 to 90 bar (measured), because the search closes on the step without it.
- `ThreeSlotFlash` orders two phases by volume and hands them to `twoPhaseResult`, which names by density: confirmed by a test (gas
  1.97e-4 and oil 3.59e-4 m³/mol). No other code in `src/main` compares molar volumes to find the vapour; ports, separators and views read the phase's kind.
- Test bounds that differ from the brief, because the physics does: steam counts with the gas (about 10 % at 423 K and 50 bar), and the oil is judged by
  mass (over 95 %), since dissolved hydrogen and hydrogen sulfide bring it to 67 mol% in the worst state.

### Fault 4
- No new text key: `splitter.over` reads "The outlets ask for more than comes in."
- An empty inlet on set flows is short too, so such a sheet now fails where it was silent before. A loop that did not close stays NOT_STEADY and names the splitter.

### Fault 5
- Three subtractions were at fault: a heteroatom's classes taken one by one (seen on the evidence sheets `HB*` too), a metal leaving with its
  asphaltene, and the last cut's remainder when a cut cracks.
- A cut cracked whole could also end below zero moles by a rounding; it now leaves whole.
- The world's reactor runs the same `BedCycle.step` and gives its tags to the same check, so it could have met the fault. It cannot now.
- `U500e` did not show the fault on this code, before the fix or after.

### Fault 6
- The two gas oils: 26.40 kg/s, 1.385 % sulfur, 753.0 ppm nitrogen (expected 1.38 and 753). Every size, bore, line and pump is equal with and without the contents.
- Found beside it: a sheet's stored results (`SimulatorResults`) hold no contents. The test world's simulator shows them only after the player presses Run. Not changed.

### Fault 7
- The trace at 361.76 K: gas 1,018 mol/s (90 % hydrogen, 9.6 % hydrogen sulfide) and oil 115 mol/s. Each is the other's stationary trial at a distance under 1e-13.
- The third trial starts from pure water. Water stands at a fifth of what a water phase needs, so its distance is +0.80, no phase. That point is a saddle;
  the trial leaves it slowly and used its 100 steps up.
- 4 of 26,528 states between 300 and 640 K and 50 and 195 bar were refused before, 0 after. No tolerance changed.
- The rule is one method for both flashes (`DryCore.productStability`). Only states refused before can move.

### Moved references

| Quantity | Old | New | Bound |
|---|---|---|---|
| `NetworkPhaseEngineTest`, methane with carbon dioxide at 186 K and 2.86 MPa, fluid phases alone | refused, `UNRESOLVED_PRODUCT` | vapour and liquid | Both products proved stable, distance -1.7e-15. The network's own request, which carries crystals, answers as before |

The test keeps its check of the typed hold on a result built for it. No number of another test moved.

### The three sheets on this code

| Sheet | Status | Passes | Against the plan's runs |
|---|---|---|---|
| `U300` | STEADY | 6 | every stream and reading equal as printed |
| `U400e0.7` | STEADY, the E-402 warning gone | 12 | the same |
| `U500e` | STEADY | 18 | the same |

### Tests
The picker's classes against `cbada79a8` (no `FULL` line), without `LanguageFilesTest` as the brief asks, run once on `4eb74bf8d`: 913 classes, 5728 tests, 0 failed, 0 skipped.
By task, classes and tests: `columnGates` 78 and 440; `equipmentGates` 1 and 35; `holdGates` 16 and 104; `test` 818 and 5149.
New tests: two each in `PhaseNamingTest`, `FlowsheetUnitsTest` and `BedCycleConservationTest`, one each in `NetworkPhaseEngineTest` and `VacuumUnitPlantTest`.

### Not done
- No game was started, and no GameTest, regression step or campaign was run: the picker marks all three as due for the final lane.
- The code guide is not updated (`equilibrium-engine.md` lines 80, 109 and 189 to 195, `simulator-units.md` line 260, `trickle-bed.md`): package P9.
