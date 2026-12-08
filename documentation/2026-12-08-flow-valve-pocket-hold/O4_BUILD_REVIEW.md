# O4 build: every undriven junction is a placeholder (2026-12-08)

Labels: **measured** (a run), **read** (code). Branch `claude/valve-law-seed156-5d1cc1`, start `536666345` (the plan's merge).

**Summary.**
- **Split (step 0, measured).** Of the 265 fluid-built undriven junctions, 14 are feedable and 251 unfeedable. 14 is under the gate's 53, so the rule is "undriven".
  - The first P2 attempt failed at compile (a broken character literal in the harness) and ran no seeds; it was amended to `71c1fd108`.
- **Change (read).** `balanceStarts` decides every junction not built as a placeholder on the ambient, both whether it rests and its state. `mintJunctions` marks every undriven unsized junction.
  - The first form (`6f6b25d73`) decided only the state on the ambient. That left LiquidHighPointTest's water-built line mixed and three of its tests stalled.
  - `1f73b7dd7` fixed the change, not the test.
- **Scope of `1f73b7dd7` (read).** It also moves the undriven verdict onto the ambient's density. One junction kind changes beyond the 265: a junction no source drives (the balance holds a receiver for it, `Start.rests`) whose rest the built fluid's head took to 0 or below, and which the balance therefore stated.
  - Before, it took the balance's state; now it rests on the ambient and is a placeholder.
  - Only additions: a lighter column never takes a positive rest to 0 or below.
  - No count without a new run: P2 counted on the old verdict.
  - LiquidHighPointTest needs it: its water-built 24 m top had no rest under water (101,325 Pa less 235 kPa of head) and kept the balance's water, while the fittings below it became placeholders. That mixed line stalled at its first started step. The rule as first built still read the built fluid for the verdict, so it was not "whatever it was built on".
- **Test world (measured).** Both methods are green.
  - At tick 3,400: no hold, no valve flow, the upper tank empty, and the junction above the valve a placeholder holding only nitrogen.
  - At tick 20,000 the fill is at its asymptote: the flow into the lower tank decays monotonically, the hydrostatic balance holds and the tank's mass never falls (table below).
  - The first form of that method was red on a 1e-6 kg/s bound of mine. That was the wrong test: a fill against a compressing, condensing vapour space does not stop. It was restated in `c42891a20`.
- **Picked tests (measured).** Two passes. In the last pass the only failure was that method, now restated and green. Four tests that stated the old rule were restated.
- **Quick check (measured).** 199 of 199 clean, `refused=0`; every counter is equal or lower than P0's.
- **Conservation (read).** No sizing books anything (D46). A later first arrival is one `MINT` record at the fitting (`StartSeeds.minted`), as for the ambient-built placeholders.
- **Saved formats.** None touched. The placeholder flag is in the checkpoint already (`FluidCheckpointCodec` 618).
- **P2 `71c1fd108` is the last commit holding the probe; R2 is `342def2e4`.**

| Split (P2, seeds 1-155 and 157-200, flow valves on) | Count |
|---|---|
| Fluid-built undriven junctions at a mint (per compile, as P0) | 265 |
| Unfeedable (seed 156's kind) | 251 |
| Feedable | 14, in seeds 21, 55, 89, 116 and 200; each from a generator |
| Unfeedable examples | seed 6 (0.78 kg); seed 14 (fvalve, 0.045 kg); seed 33 (15 at 0.007 kg) |

**The feedable test (read).** It searches upstream from the junction through junctions. A junction is feedable when the search reaches a node that is not a junction over lines that each may carry flow toward the junction. A line qualifies when:
- it is not against a mover's or a non-bare valve's forward way;
- `PassiveStepSolver.boundaryAllowed` allows it (blocked ways, out of a void, into a generator, out of a dry end, a tower).

The test is structural: it ignores start modes and closures, and it takes movers and non-bare valves as forward-only. It sat in `PassiveNetwork.mintJunctions` (`probeFeedable`), and `HoldFuzzTest` printed a per-seed `SPLIT` line. P2's counters equal P0's.

| What changed | File, method |
|---|---|
| A junction not built as a placeholder is decided on `NetworkReduction.ambient`: its rest, its placeholder verdict and its state | `PassiveStepSolver.balanceStarts` |
| Every undriven unsized junction is marked; the test `built.inventory().placeholder()` is dropped | `PassiveNetwork.mintJunctions` |
| Comments restated | `mintJunctions`, `balanceStarts`, `Mint`, `PhysicalFluidTopology` junction build |

| Test world (`FlowValveAboveFillingTankTest`) | Expected | Measured |
|---|---|---|
| Hold to tick 3,400 / 20,000 | none | none / none (before O4: tick 2,861) |
| Valve's largest committed flow | 0 | 0.0 kg/s |
| Upper tank | empty | empty |
| Junction above the valve | placeholder, no fluid | placeholder; 298.15 K, 101 336 Pa, nitrogen only |
| Lower tank at 20,000 | 2.3 to 2.4 bar with a 1 m head (diagnosis) | 2.149 bar under 1.868 m (1 m line, 0.868 m level); the diagnosis's head was wrong |
| Generator to the void | near 0.8 kg/s | 0.877 kg/s in; 0.876 kg/s to the void |

| Fill end (lower tank; feed junction at z = 0, tank bottom at z = 1) | 5,000 | 10,000 | 15,000 | 20,000 |
|---|---|---|---|---|
| Flow into the tank, kg/s (generator's) | 0.402 (1.032) | 0.140 (0.934) | 0.0148 (0.883) | 9.73e-4 (0.877) |
| Tank pressure, Pa / mass, kg | 140,396 / 392.5 | 196,388 / 659.7 | 213,341 / 719.8 | 214,855 / 724.8 |
| Liquid level, m (liquid density, kg/m3) | 0.468 (836.0) | 0.790 (834.7) | 0.862 (834.5) | 0.868 (834.4) |
| Feed junction pressure, Pa (its stream, kg/m3) | 185,325 (616) | 214,149 (723) | 227,996 (766) | 229,519 (770) |
| Residual: line on the stream, level on the liquid, Pa | 35,049 | 4,206 | 88.9 | 5.83 |
| Same on the tank's liquid alone, Pa | 32,895 | 3,112 | -582.9 | -622.5 |
| Line's loss at that flow, Pa | 27,008 | 3,823 | 91.2 | 5.98 |

The assertions are made at tick 20,000 only:
- the flow decays at every sample;
- the end flow is below 0.5 % of the generator's flow and below its value at tick 10,000;
- the residual equals the loss within 1 % of the 14,658 Pa head: 5.83 against 5.98 Pa;
- the tank's largest mass fall between ticks is 0.0 kg;
- plus the three that already passed (no hold, the valve never carried flow, the upper tank empty).

Notes on the table:
- **Mass.** The mass gained between samples matches the integral of the inflow: 60 kg against about 56 kg from tick 10,000 to 15,000, and 5.0 against 5.1 kg from 15,000 to 20,000. No mass goes elsewhere.
- **Density.** On the tank's liquid alone the residual misses the loss by 4.2 % of the head. The 1 m line stands in the junction's stream (7.7 % vapour by volume at 2.3 bar), not in the tank's settled liquid.
- **Mid-fill.** At ticks 5,000 and 10,000 the residual and the loss differ by up to 30 %. My loss reads the tank's liquid properties on a stream that carries vapour, and the residual's level reads the tank's state at a commit while the flow is a slice's average.

| Picked tests (`select --since`) | Classes | Result |
|---|---|---|
| Pass 1, since `536666345` (on `801b7e0bb`) | test 571, holdGates 10, equipmentGates 1 (no FULL line; LanguageFilesTest dropped) | test: 3,573 tests, 8 failed: the fill end, LiquidHighPointTest 3, PlaceholderJunctionTest 1, UndrivenPocketMintTest 3; holdGates and equipmentGates 0 failed |
| Pass 2, since `801b7e0bb` (on `20fcbc05e`) | test 417, holdGates 8 | test: 2,575 tests, 1 failed (the fill end); holdGates: 96 tests, 0 failed |
| After `c42891a20` (a test edit: that class) | FlowValveAboveFillingTankTest | 2 tests, 0 failed |

| Moved reference (`20fcbc05e`) | Old assertion | New assertion | Bound | Pinned by |
|---|---|---|---|---|
| PlaceholderJunctionTest `aJunctionBuiltOnAFluidIsNoPlaceholder`, now `aJunctionNoSourceDrivesIsAPlaceholderWhateverItWasBuiltOn` | `assertFalse(placeholder(),"a fitting no source drives, built on a fluid, is no placeholder")` | `assertTrue(placeholder(),"... is a placeholder")` | exact | `eee0b6fcf`, (z4): option (z4) of batch 2026-11-24-test-world-desalter (owner, 2026-11-25), brought by 2026-11-27-port-lines-and-desalter-unit: "one built on a fluid keeps that fluid as its guess" |
| UndrivenPocketMintTest `aPocketOpenToAVoidRestsAtTheVoidsPressure`, pressure | `101325-rho g z` on the built 2 bar gas (2.2614 kg/m3): 101,103.2 Pa at z = 10 | the same on the ambient (1.1454 kg/m3): 101,212.7 Pa | 1 Pa | `2b9e90162`, batch 2026-11-24-test-world-desalter F6: "an undriven junction set rests at its lowest receiver's pressure" |
| Same, content | `assertEquals(gas.mass(),s.mass(),...,"keeps its built content")`: 2.2614 kg | removed; now: a placeholder, gas only, at the ambient's 298.15 K | | as above |
| `aPocketBelowItsReceiverKeepsItsPressure`, now `aPocketBuiltBelowItsReceiverRestsOnTheAmbient` | `assertSame(gas,state)`: 50,000 Pa | rests as the open pocket: 101,325 and 101,212.7 Pa | 1 Pa | `543670aee`: "a pocket built at or below its rest pressure keeps its built state" |
| `aSealedPocketKeepsItsBuiltState`, now `aSealedPocketHoldsTheAmbient` | `assertSame(gas,state)`: 200,000 Pa | ambient pressure 101,325 Pa; mass 1.1454 kg | 1e-6 Pa; 1e-9 relative | `813955557`: "a junction set no source drives keeps the state it was built with" |

| Quick check (199 seeds, flow valves on) | P0 | O4 |
|---|---|---|
| SUMMARY | clean=199 refused=0 | clean=199 refused=0, flowing 63, regulating 37, open 53, retargets 286 |
| implicitSolves / activeSetPasses | 20 824 / 24 449 | 20 810 / 24 160 |
| newtonIterations / newtonBacktracks | 106 831 / 74 885 | 103 280 / 63 662 |
| stepAttempts / stepAttemptsAccepted | 19 540 / 18 771 | 19 526 / 18 768 |
| valveModeChanges / valveFailureOpenings | 411 / 29 | 407 / 28 |

**Not sure.**
- **For the main thread: the rule is wider than the gate measured** (the scope bullet above). The extra junctions are in neither split number and are not counted over the seeds. The one known case, LiquidHighPointTest's top behind a stopped pump fed by a generator, is the feedable kind. That case is read from its stall and its fix, not traced.
- **The fill end: my numbers.** The 20,000 end tick, the 0.5 % share (the main thread's), the 1 % head tolerance and the 1e-6 kg mass rounding are mine; I set them before the run.
  - The status `FULL` means a full solve committed (`ProcessSolveJobs` 86), not a full tank. The 13,161 of the run without the valve was no anchor.
  - The asymptote's cause (the vapour space compressing and condensing) is the main thread's reading. The table shows the decay and the closed balance, not the mechanism.
  - The line's column is read on the junction's bulk stream, which `StepEquations.columnEnds` takes for a line its first end fills. This was read, not traced for this line.
- **A world without nitrogen.** Every mint with a junction not built as a placeholder now calls `NetworkReduction.ambient`, which throws on a model without nitrogen (`initialNitrogenCharge`). Whether a catalog the lane uses (the cold one) lacks nitrogen was not checked. The picked tests passed.
- **Lane steps not run here.** `select` printed `STEP regression`, `gametest` and `campaign` as due, and `fluidSolverRegression 1/1` with no `PICK` line. None of these ran here; they are the final lane's.
- Pressure choice. A fluid-built junction starts from `NetworkReduction.ambient` at 101 325 Pa and 298.15 K, not from an open vessel's surface ambient.
- "No stock" is read as "the ambient's buffer only": a sized placeholder holds nitrogen, which `StartSeeds.minted` nets out.
- Takes in undone passes (read). At a device mode change, `changedArrivals` may lay a take; its record waits in the solve's `TakeLedger` and is merged only at acceptance. No take rule was changed (ambient-built placeholders share them). In seed 156's world the junction above the valve took nothing.
- LiquidHighPointTest's water-built tests now start from the same fittings as its placeholder tests; whether to prune them is open.
