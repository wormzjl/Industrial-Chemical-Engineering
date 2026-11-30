# Trace floor: review

Plan: [TRACE_FLOOR_PLAN.md](TRACE_FLOOR_PLAN.md) (owner 2026-11-30: "Plan it", then "Approve and build"; all three rules, gap 2 bound 1e-24, version 0.38.2 proposed, the pipe law near zero flow not in this batch). Branch `claude/trace-floor-0382`, from `e239a1f94` (`main` `014f97ad3` plus the remaining-holds review) with the plan merged in (`3afaf8fd2`). Labels: measured (M), read (R), computed (C), candidate.

## Summary

**Release 0.38.2 is committed on `claude/trace-floor-0382` (commit "Release 0.38.2"). It is not merged into `main` and not pushed; `main` is still `014f97ad3`.**

**Built (owner 2026-11-30, "Approve and build"; plan `TRACE_FLOOR_PLAN.md`, section 4), one commit and one test class each (M):**
- **WP2 `304e72bdd`:** the transport reconstruction reads a solved fraction in [−1e-24, 0) as zero. This is the solve's rounding of a zero (coking 441: −3.5e-150).
  - The fluid columns are read after the implicit re-solve (the plan's line 453); the solid columns, which have no re-solve, right after the main solve.
  - `ReconstructionRoundingZeroTest` passes 4 of 4, on the traced values. No graph reproduces the traced negative: the state is not kept as literals.
- **WP3 `f3efd7031`:** the trace flush covers solids. A population under 1e-24 of its node's mass (fluid and solids) leaves inventory and state and is booked on the node's FLUSH boundary, leaving the node.
  - Not in the plan: `NetworkReduction.flushable` now counts a solid trace too, so a resting island holding one still steps and flushes it. This is open to the owner's veto.
  - The codec writes every boundary's solids, and the world ledger reads no boundary, so neither drops them and no format changes.
  - `TraceFlushSolidsTest` passes 2 of 2.
- **WP1 `b0541656e`:** a liquid-full layout's balance row is scaled by its component's amount, but not below `PhaseLayout.TRACE_RESOLUTION` = 1e-10 of the node's. `TRACE_CLAMP_FRACTION` moved to `PhaseLayout`.
  - `VesselCrystals`' factor gives the same or a coarser scale.
  - The equation gate loosens by the same factor for the same traces.
  - `TraceBalanceScaleTest` passes 2 of 2. Its tank rig is of bundled 241's shape on the network model: the island's own 21-compound axis is not in the report.
- **Merge preparation (`9876fb827`):** CHANGELOG, code guide (`fluid-solver.md`, `fluid-interval.md`). FORMATS, tutorial and translations: no change.

**Selected runs** (4 workers, each package `--since` the one before):

| Package | Tests | Failed | Note |
|---|---|---|---|
| WP2 | 2,625 | 0 | |
| WP3 | 2,774 | 1 | the new test's first form; the class alone then 2 of 2 |
| WP1 | 2,650 | 2 | the new test's first form; the class alone then 2 of 2 |

Printed results moved: one line, `LiquidHighPointTest`, at 2.6e-15 relative (top pressure 7,583.164642777956 to …976 Pa). No assertion or pinned reference moved.

**The final lane** (`LANE_OUT=tmp/trace-floor-lane bash tools/merge-lane/lane.sh head`, on `9876fb827`, default selection, M):
- **Tests:** 427 test classes, 9 hold gates and 1 equipment gate: 2,892 tests, 0 failed.
- **chain-100:** exact (every deviation 0), no re-capture.
- **GameTests:** 141 of 141.
- **Campaign:** exit 0, refused 0, no closure line.

| Line | Clean, third lane | Clean, this lane |
|---|---|---|
| cold | 13 of 18 | 13 of 18 |
| bundled | 11 of 14 | 11 of 14 |
| coking | 27 of 36 | 28 of 36 |

- **Against the third lane of 0.38.1** (`tmp/third-lane/head`): every seed ends at the same tick with the same hold line except the two targets.
  - **Bundled 241:** passes tick 3,224 on island 26 and holds later, at 3,424 (committed 3,324), on the wall deadline (class F).
  - **Coking 441:** passes tick 6,028 and runs clean to its end at 25,485.
- No stop: no failed test, no refused input, no closure breach, and no seed clean in the third lane that holds now. Neither known wall-time flake failed.

**Open:**
- Bundled 241's wall-deadline hold at 3,424. It was not replayed: a held seed is not replayed to confirm a fix.
- The pipe law near zero flow (cold 101, 803), its own package.
- The other holds as REMAINING_HOLDS_REVIEW.md lists them:
  - cold 101, 226, 473, 514, 803;
  - bundled 579, 678;
  - coking 6, 118, 157, 246, 279, 431, 621, 678.
- The `flushable` reading of solids, for the owner's veto. The version choice (0.38.2 proposed), the merge into `main` and the push are the owner's.

## The build (M, R)

Order as the plan's section 4: WP2, WP3, WP1, one commit and one test class each. After each: `testClasses` and `compileFluidGameTestJava`, then `affected.mjs select` (for WP3 and WP1 `--since` the previous package's commit, so a pass stands), the new class and the selection once, 4 workers (`tmp/trace-floor-wp2`, `-wp3`, `-wp1`). chain-100, the GameTests and the campaign were left to the final lane.

### WP2, the rounding zero (`304e72bdd`)

- `ConservativeTransport.readRoundingZeros(double[])`: a solved fraction in `[-TRACE_FLUSH_FRACTION, 0)` becomes +0. Further below zero, or not finite: left for the bookings to refuse, as before.
- **Where the code differs from the plan (R):** the plan's line 453 is the implicit re-solve of a fluid component that came out negative (B3), not the main solve. The fluid columns are read there, right after that re-solve and before `drawn` reads it. A component the main solve leaves non-negative never passes it, and one it leaves negative is re-solved as before, so every step accepted before is unchanged to the bit.
- The solid columns have no re-solve. They are read right after the main solve (all three of its forms: one factorization, fluid and solids apart, the melting solve), before any booking reads them. This is the solids' own place, which the plan asked to state.
- The class comment gains the sentence on the rounding of a zero.
- `ReconstructionRoundingZeroTest`, 4 of 4: the traced values −3.5e-150, −6.0e-172, −`Double.MIN_VALUE` and −1e-24 read as +0. −1e-20, the next double below −1e-24, NaN and −∞ are left. Zero and positive fractions are unchanged to the bit; the bound is the flush fraction.
  - **No graph:** coking 441's traced state is not kept as literals (the probe printed that junction's fractions and flows, not its neighbours' states). So the test covers the reading on the traced values, as the plan allows.
  - **A fraction below the bound is not built:** the matrix is diagonally dominant, so only rounding gives a negative, and none below −1e-24 was met.
- **Selected run:** 2,625 tests (403 classes, 6 hold gates, 1 equipment gate), 0 failed. Printed lines against step 1b's run: only line order, timings and allocation bytes differ.

### WP3, the flush covers solids (`f3efd7031`)

- **`PassiveIntervalSolver.flushTraces`:** per non-fixed node, after the fluid components, each population with `0 < massKg < TRACE_FLUSH_FRACTION x PassiveNetwork.bufferMass(node)` (fluid plus solids, a vessel's the same way) is collected.
  - The node's inventory and its state lose those populations by key; the junction's state carries them at its own scale.
  - The state is flashed only when a fluid component left; otherwise it is `old.withSolids(kept)`. The inventory keeps its energy field.
  - One `FLUSH` record a node: the removed moles (zeros when none), the removed populations, `solidDirection` −1 (leaving, as a withdrawal's at `ConservativeTransport.java:537`).
- **Read before building (R):**
  - `FluidCheckpointCodec` writes every boundary's solids and direction whatever its kind (line 396).
  - `WorldTopologyLedger` reads no `BoundaryTransfer`.
  - The step's solid balance (`StepObservations`) sums every boundary's solids by direction.
  - `IslandCertificate.carriesMaterial` counts solids, so an interval with a solids-only flush is not certified.
  - Neither the codec nor the ledger drops a FLUSH boundary's solids, so there is no stop. No saved format changes.
- **A reader the plan did not name (R, built):** `NetworkReduction.flushable` (decision D16: a node an accepted step would flush is not at rest) read fluid components only. A resting island holding only a solid trace would then never step, so the flush would never run. It now reads the solid populations at the same share of the node's mass. This is within the rule ("as it covers its fluid components"), and it is the owner's to veto.
- **Cold seed 85's per-site rule** (`ConservativeTransport.java`, a kept vessel stated with the solids it holds): still reachable. It acts inside the step's reconstruction, before the flush.
- **`TraceFlushSolidsTest`, 2 of 2:**
  - **Rig:** a vessel and a junction, each 1 kg of nitrogen with 1e-30 kg of the demo particle and 1e-3 kg of coke, beside a second vessel, at rest. The junction is sized before the interval.
  - **What it checks:** the trace leaves inventory and state; the coke stays; each node books one FLUSH carrying the trace, leaving the node; the solid ledger closes per population.
  - **The certificate:** the summary reads the interval as flushed and issues no certificate. Its refusal names the node solids' change, which the certificate reads before the flush.
  - **A closed 1 m³ vessel holding only 1 kg of coke and 1e-30 kg of the particle:** it is flushed by the same share of its own mass.
- **Selected run:** 2,774 tests, 1 failed: this test's first form, whose ledger read the junction before its sizing. The rig then sized the junction first, and the class alone passed 2 of 2. Printed lines: allocation noise only.

### WP1, the balance row's floor (`b0541656e`)

- **`PhaseLayout.TRACE_CLAMP_FRACTION`** (1e-6) moved from `PassiveStepSolver` with its javadoc. `TRACE_RETENTION` stays there, with the sentences that are its own. `StepEquations` imports the constant from `PhaseLayout`.
- **New `PhaseLayout.TRACE_RESOLUTION = TRACE_CLAMP_FRACTION x BULK_DIFFERENCE_FLOOR`** (1e-10). In a resolving layout a balance row's scale is `max(TRACE_RESOLUTION x amountScale, totals[c])`, which replaces the 1e-30 guard. Nothing else changed.
- **`VesselCrystals` (the one caller of `componentScale`)** divides a crystal's component row by `max(scale, totals[c])`:
  - with the floored scale that divisor is the same or larger, never smaller;
  - a bulk component (scale = its own amount, at or above the floor) is unchanged;
  - a trace beside its crystal is unchanged where its total, crystal included, exceeds the floor, and coarser where it does not.
- **Pitfall (a):** no test comparing state and inventory per component failed in the selection.
- **Pitfall (b):** the equation gate reads the same rows, so it loosens by the same factor for the same traces: a component under 1e-10 of a liquid-full node is gated at 1e-9 × 1e-10 of the node instead of 1e-9 of itself.
- **`TraceBalanceScaleTest`, 2 of 2:**
  - **The scales:** a liquid-full seed keeps its own amount for a component at 1e-6 and is floored at 1e-10 of the node for one at 1e-18. A seed with a gas space gives `amountScale` for both, as before.
  - **Why the 241 literals were not usable:** bundled 241's island ran on its own 21-compound axis, which the report does not name (water is its component 20, the network model's 52). So the second test is of the trace's shape on the network model's crude pseudo-components.
  - **The second test's rig:**
    - one 1 m³ tank full of tank id 7's oil;
    - one 1 m³ tank of the same oil with tank id 9's 290.8 mol of free water;
    - joined by a 20 mm pipe (1 m; the length is not in the report) at 304.54 K and 294.5 kPa.
  - **Its result:** the 8 s interval completes with no iteration-limit rejection, and the ledger closes. Whether this rig held before the rule is not known: no test is run with a rule removed.
- **Selected run:** 2,650 tests, 2 failed: this test's first form (the literals on the wrong axis). The class alone, rewritten, passed 2 of 2.
- **Printed lines moved (the plan expected this at rounding level):** one line, `LiquidHighPointTest` LIQUID_HIGH_POINT_GAS:

  | Value | Before | After |
  |---|---|---|
  | Top pressure | 7,583.164642777956 Pa | 7,583.164642777976 Pa |
  | Top temperature | 298.19123952331364 K | 298.19123952331404 K |
  | Flow | 42.598364073532444 | 42.598364073532466 |
  | Fitting nitrogen | 0.04182411109706195 | 0.041824111097061814 |

  All are within 2.6e-15 relative. No assertion moved.

## The final lane (M)

Output in the worktree's `tmp/trace-floor-lane/head/` (console `tmp/trace-floor-lane-console.log`), not tracked. The selection, from `main`: 427 of 682 test classes, 9 of 11 hold gates, 1 of 38 equipment gates; chain-100, the GameTests and the campaign due (`ConservativeTransport`, `PhaseLayout` changed). Per line against the third lane of 0.38.1, seed by seed (end tick and hold line; `tmp/trace-floor-wp1/cmp.cjs`): cold identical (held 101, 226, 473, 514, 803); bundled identical but 241 (now wall deadline at 3,424; held 241, 579, 678); coking identical but 441 (now clean; held 6, 118, 157, 246, 279, 431, 621, 678).

## Bundled 241 replayed alone (the parent's request, M)

Once, alone, one thread, on the head `adc8887e6`, the bundled hold-fuzz harness as the lane runs it, no probe (`tmp/trace-floor-241-replay/`, not tracked):

| Run | End | Hold |
|---|---|---|
| Final lane, 8 threads | 3,424 | island 26, committed 3,324: wall deadline |
| Alone, 1 thread | 3,424 | island 26, committed 3,324: wall deadline |

The seed holds on its wall deadline alone too, at the same tick and island, refused 0. Under the wall-deadline rule a hold alone only on the wall deadline is not a stop. Not traced and not run again; it stays under "Open" as a budget-class hold of its own.

## The balance row's floor at 1e-5 of the node (owner: "Approve A, build"; `4b8d543ff`, M)

**Why.** The 1e-10 floor was too low ([BUNDLED_241_CRAWL_REVIEW.md](BUNDLED_241_CRAWL_REVIEW.md)). What a solve leaves undetermined in a liquid-full tank moves through its pipes at every Newton iteration: up to 2.8e-15 of the tank, the same at every step size. That flow carries the other tank's water in. So a row cannot be met if it is scaled finer than 2.8e-15 / 1e-9 = 2.8e-6 of the node; rounded up, 1e-5. The plan's 1e-10 check read the probe's amount unknown (n/N) as mol.

**The change.**
- `PhaseLayout.BALANCE_RESOLUTION = 1e-5`, a constant of its own with that derivation in its Javadoc. It replaces `TRACE_RESOLUTION` (the clamp product) in the componentScales line. The comment above that line now says the floor is at least 1e-17.
- Unchanged: `TRACE_CLAMP_FRACTION`, `BULK_DIFFERENCE_FLOOR`, the clamp floors, `TRACE_RETENTION`, `TRACE_FLUSH_FRACTION`, `resolveTraces`.
- `TraceBalanceScaleTest` (2 of 2):
  - the constant is now 1e-5;
  - the trace (1e-18) is floored at 1e-5 of the node;
  - the case kept on its own scale moved from 1e-6 to 1e-4 of the node, because 1e-6 now falls under the floor.
- Documents: the CHANGELOG line under [0.38.2] and code guide `fluid-solver.md` (snapshot `4b8d543ff`). The plan's gap 1 is marked superseded.

**The selected run** (`affected.mjs select --since 919bc91ab`): 389 test classes, 6 hold gates and 1 equipment gate, 4 workers. 2,609 tests, 0 failed. chain-100 was not run (no lane in this package).

**Printed values that moved** (against the trace-floor lane's run on `9876fb827`; no assertion, gate or pinned reference moved, none edited):

| Class | Lines | Largest move | Example (old → new) |
|---|---|---|---|
| `LiquidFullTankOutletsTest` (F2 slices) | 61 | 7.7e-13 relative | flow 0.9936929783837247 → 0.9936929783844931 |
| `PhasePortPriorityTest` (slices and run) | 30 | 1.4e-11 relative (pressure) | 195,774.85849955387 → 195,774.8584968914 Pa |
| `OpenTankTest` | 1 | 3.7e-14 relative | vented 1.7315820379365727 → 1.7315820379365086 |
| `LiquidHighPointTest` | 1 | 5.3e-15 relative | top 7,583.164642777976 → 7,583.164642777936 Pa |

- The `PhasePortPriorityTest` run's printed ledger worsts moved at rounding level and are not asserted:
  - component: 4.49e-16 → 8.16e-16;
  - energy: 1.37e-15 → 1.31e-15.
- The other moved lines are timings, allocations and map order: `CrudeUnitSampleTest`, `BatchStillTest`, `ExchangerRelayTest`, `ColumnRunTest`, `MixedGasJunctionTransientTest`, `PassiveStepSolverTest`.

**Bundled 241, once, alone, one thread** (the bundled harness as the lane runs it, no probe, plain budget; `tmp/trace-floor-241-floor5/`):
- holds = 0, refused = 0;
- end 13,397;
- 471 step attempts, 451 accepted;
- 574 Newton solves, 1,281 Newton iterations.

This is the main thread's scratch result exactly. Island 26 ends FULL, not STEADY.

**Open.**
- Island 26 steps every interval instead of certifying: a rounding-level flow keeps delivering a trace that the flush removes. That is the zero-flow package, together with the pipe law near zero flow (cold 101, 803).
- The floor has not been in a lane yet.
