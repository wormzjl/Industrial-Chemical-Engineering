# O4 build: every undriven junction is a placeholder (2026-12-08)

Labels: **measured** (a run), **read** (code). Branch `claude/valve-law-seed156-5d1cc1`, start `536666345` (the plan's merge).

**Summary.**
- **Split (step 0, measured).** Of the 265 fluid-built undriven junctions, 14 are feedable and 251 unfeedable. 14 is under the gate's 53, so the rule is "undriven".
  - The first P2 attempt failed at compile (a broken character literal in the harness) and ran no seeds; it was amended to `71c1fd108`.
- **Change (read).** `balanceStarts` decides every junction not built as a placeholder on the ambient, both whether it rests and its state. `mintJunctions` marks every undriven unsized junction.
  - The first form (`6f6b25d73`) decided only the state on the ambient. That left LiquidHighPointTest's water-built line mixed and three of its tests stalled.
  - `1f73b7dd7` fixed the change, not the test.
- **Test world (measured).** It is green at tick 3,400: no hold, no valve flow, the upper tank empty, and the junction above the valve a placeholder holding only nitrogen.
  - At tick 20,000 there is still no hold, no valve flow and the upper tank is empty. But the lower tank still takes 9.73e-4 kg/s against the 1e-6 bound, so `fillEndsWithTheValvePassingNothing` is red. This is a finding; the world and the bound are not tuned.
- **Picked tests (measured).** Two passes. In the last pass the only failure is that method. Four tests that stated the old rule were restated.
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
| Lower tank at 20,000 | fill stopped, 2.3 to 2.4 bar | 2.149 bar, 724.8 kg, still taking 9.73e-4 kg/s (0.483 kg/s at tick 3,361) |
| Feed junction (z = 0) | | 2.295 bar: 14.66 kPa over the tank, about 2 m of crude (1 m line, 1 m level head) |
| Generator to the void | near 0.8 kg/s | 0.877 kg/s in; 0.876 kg/s to the void |

| Picked tests (`select --since`) | Classes | Result |
|---|---|---|
| Pass 1, since `536666345` (on `801b7e0bb`) | test 571, holdGates 10, equipmentGates 1 (no FULL line; LanguageFilesTest dropped) | test: 3,573 tests, 8 failed: the fill end, LiquidHighPointTest 3, PlaceholderJunctionTest 1, UndrivenPocketMintTest 3; holdGates and equipmentGates 0 failed |
| Pass 2, since `801b7e0bb` (on `20fcbc05e`) | test 417, holdGates 8 | test: 2,575 tests, 1 failed (the fill end); holdGates: 96 tests, 0 failed |

| Moved reference (`20fcbc05e`) | Old | New | Bound |
|---|---|---|---|
| PlaceholderJunctionTest: fitting no source drives, built on a fluid | not a placeholder | a placeholder | exact |
| UndrivenPocketMintTest open pocket: upper junction (z = 10) pressure | 101 103.2 Pa (2 bar gas, 2.2614 kg/m3) | 101 212.7 Pa (ambient, 1.1454 kg/m3) | 1 Pa |
| Same: junction content | its built 2 bar gas, 2.2614 kg | the ambient, 1.1454 kg | |
| Pocket built at 0.5 bar | kept 50 000 Pa (same object) | rests as the open pocket | 1 Pa |
| Sealed pocket | kept its built 200 000 Pa | the ambient, 101 325 Pa | 1e-6 Pa |

| Quick check (199 seeds, flow valves on) | P0 | O4 |
|---|---|---|
| SUMMARY | clean=199 refused=0 | clean=199 refused=0, flowing 63, regulating 37, open 53, retargets 286 |
| implicitSolves / activeSetPasses | 20 824 / 24 449 | 20 810 / 24 160 |
| newtonIterations / newtonBacktracks | 106 831 / 74 885 | 103 280 / 63 662 |
| stepAttempts / stepAttemptsAccepted | 19 540 / 18 771 | 19 526 / 18 768 |
| valveModeChanges / valveFailureOpenings | 411 / 29 | 407 / 28 |

**Not sure.**
- **For the main thread: the rule is wider than the gate measured.** `1f73b7dd7` moved the undriven verdict itself onto the ambient's density. An undriven junction whose rest the built fluid's head took below zero is now a placeholder; before, the balance stated it.
  - The 14 / 251 split was counted on the old verdict, so these junctions are in neither number and are not counted over the seeds.
  - The one known case is LiquidHighPointTest's 24 m top, behind a stopped pump fed by a generator: the feedable kind. This is read from its stall and its fix, not traced.
- **The fill tail.** The 1e-6 kg/s bound and the 20,000 end tick are mine.
  - The status `FULL` means that a full solve committed (`ProcessSolveJobs` 86), not that the fill ended. The island showed it at tick 3,361 while the tank still took 0.48 kg/s, so the 13,161 of the run without the valve was no anchor for the end.
  - At 20,000 the fill runs at 9.7e-4 kg/s, about 500 times less than at tick 3,361: a slow approach, not a stop. Candidate causes, not shown: gas dissolving as the pressure rises; the tank's temperature.
  - The brief's assertion that the tank's pressure equals the junction's less the liquid head was not made; the pressures are only printed. The 14.66 kPa read as about 2 m of crude is a candidate: the density was not computed.
  - The diagnosis's "2.3 to 2.4 bar" may be the feed junction's 2.295 bar, not the tank's state pressure.
- **A world without nitrogen.** Every mint with a junction not built as a placeholder now calls `NetworkReduction.ambient`, which throws on a model without nitrogen (`initialNitrogenCharge`). Whether a catalog the lane uses (the cold one) lacks nitrogen was not checked. The picked tests passed.
- **Lane steps not run here.** `select` printed `STEP regression`, `gametest` and `campaign` as due, and `fluidSolverRegression 1/1` with no `PICK` line. None of these ran here; they are the final lane's.
- Pressure choice. A fluid-built junction starts from `NetworkReduction.ambient` at 101 325 Pa and 298.15 K, not from an open vessel's surface ambient.
- "No stock" is read as "the ambient's buffer only": a sized placeholder holds nitrogen, which `StartSeeds.minted` nets out.
- Takes in undone passes (read). At a device mode change, `changedArrivals` may lay a take; its record waits in the solve's `TakeLedger` and is merged only at acceptance. No take rule was changed (ambient-built placeholders share them). In seed 156's world the junction above the valve took nothing.
- LiquidHighPointTest's water-built tests now start from the same fittings as its placeholder tests; whether to prune them is open.
