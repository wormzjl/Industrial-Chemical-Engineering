# Trace floor: plan

Owner, 2026-11-30, on the trace of the remaining holds (`../2026-11-30-hold-trace-0380/REMAINING_HOLDS_REVIEW.md`):
"I'm seeing a lot of trace values, shouldn't they been dealt with truncation?", then "Plan it". Code read on `main`
`014f97ad3` (0.38.1). Labels: measured (M), read (R), computed (C), candidate. Nothing is built; each rule below is a
small physics simplification and needs the owner's approval before it is built (`rules/physics.md`).

## 1. What truncation exists (R)

| Rule | Constant | Threshold | Effect |
|---|---|---|---|
| Component flush | `PassiveIntervalSolver.TRACE_FLUSH_FRACTION` | 1e-24 of a node's amount | removed at an accepted step, booked as a `FLUSH` boundary; fluid components only |
| Trace phase (D34) | `FluidThermodynamics.PHASE_TRACE_FRACTION` | 1e-9 of a node's fluid moles | the phase does not exist |
| Empty vessel (D59) | `PassiveStepSolver.HOLDS_NOTHING` | 1 mL per m3 | the vessel holds no fluid |
| Newton trace clamp | `PassiveStepSolver.TRACE_CLAMP_FRACTION` x `PhaseLayout.BULK_DIFFERENCE_FLOOR` | 1e-10 of a node's amount | the amount no longer bounds the step and a trial keeps 1 % of it (`StepEquations.project`) |
| Flash trace cutoff | `FluidThermodynamics.DEFAULT_TRACE_CUTOFF_MOLE_FRACTION` | 1e-6 | a trace phase is folded into the retained one |

## 2. The three gaps

### Gap 1: a trace's balance row is scaled by the trace itself (bundled 241)

- **Superseded (2026-11-30):** the 1e-10 check below read the probe's amount unknown (n/N) as mol; see [BUNDLED_241_CRAWL_REVIEW.md](BUNDLED_241_CRAWL_REVIEW.md). The floor is built at 1e-5 (`BALANCE_RESOLUTION`, `4b8d543ff`).

- **Expected.** A component at 1e-18 of a tank's contents cannot hold an island: nothing reads it, and the step does
  not resolve an amount under 1e-10 of its node (the clamp).
- **What the code does (R, M).** A layout whose seed has under 1 % vapour by volume "resolves traces"
  (`PhaseLayout.java:129-131`): each component's balance row is divided by the component's own amount, floor 1e-30.
  The Newton tolerance, 1e-9, is then 1e-9 of the trace. Bundled 241's tank node 2 (all liquid, about 4,040 mol) holds
  6.6e-15 mol of component 20. Its row's entry is 1.5e14 = 1/6.6e-15 (M, the trace). The row stands at 2.26e-4, which is
  1.5e-18 mol; every other row of the island is at 1e-14 (M). The trace is fed by flows of 1e-10 kg/s between two
  tanks at one pressure, rounding of a 57 kg/s island, so the row never settles (candidate for the oscillation).
- **The rule.** A balance row is stated no finer than the amount the step resolves: its scale is the component's own
  amount, but not below 1e-10 of the node's amount. This is the clamp's own number, made one constant.
- **On the traced numbers (C).** New scale 1e-10 x 4,040 = 4.0e-7 mol. The row at the hold: 1.5e-18 / 4.0e-7 =
  3.7e-12. At the first attempt (8 s): 1.4e-2 x 6.6e-15 / 4.0e-7 = 2.3e-10. Both under 1e-9: the first step converges.
- **Effect.** In a liquid-full vessel, a component under 1e-10 of the contents is solved to 1e-19 of the contents (for
  4,000 mol: 4e-16 mol, about 7e-18 kg of water) instead of 1e-9 of itself. Its stock is still booked exactly from
  the flows by the reconstruction. Components at or above 1e-10 of the contents, and every vessel with a gas space, are
  unchanged.

### Gap 2: a rounding negative in the reconstruction (coking 441)

- **Expected.** A component a junction does not hold, with no flow of it, stays at 0.
- **What the code does (R, M).** `ConservativeTransport` solves each component's end fractions by a sparse LU. Its
  matrix is diagonally dominant, so the exact solution is never negative (the class's own comment, lines 428-436).
  The check at line 476 is `w<0`, with no allowance for the solve's rounding. Junction id 3: stock 0, right-hand side 0,
  through-flow 9.6e-21 kg/s, solved as -3.5e-150 at 4 s and -6.0e-172 at 7.6e-6 s; refused 20 times (M).
- **The rule.** A solved fraction in [-1e-24, 0) is the rounding of a zero and is stated as 0, before the streams read
  it. The bound is the flush fraction: a fraction that small would be flushed at the same step's acceptance anyway. A
  fraction below -1e-24, or not finite, is refused as today.
- **Effect.** At most 1e-24 of a node's mass per component (1.8e-24 kg in this 1.83 kg junction). Nothing is created:
  the exact solution is 0, and the mass continuity check (1e-8) stays.
- **For the owner:** the bound. 1e-24 reuses one constant (recommended). A tighter bound (for example 1e-100) also
  clears coking 441 (values at 1e-150 and below) but adds a second number with no physical meaning.

### Gap 3: solids are never flushed

- **Expected.** A solid that washes out of a fitting is gone after some turnovers.
- **What the code does (R, M).** `flushTraces` (`PassiveIntervalSolver.java:499`) removes fluid components only. A
  population decays geometrically and never reaches zero: coking 441's junctions carry 1.5e-74, 1.0e-55, 8.8e-72,
  1.4e-93 and 2.5e-28 kg (M, the lane's state). The flush was made for the same decay of a fluid component, which ended
  near 1e-303 mol in an overflowing Jacobian entry (its javadoc). Cold seed 85's 3.4e-93 kg of dry ice in an empty tank
  was met by a rule at its own site (`ConservativeTransport.java:466-470`).
- **The rule.** The flush covers a node's solid populations as it covers its fluid components: a population under 1e-24
  of the node's mass is removed at an accepted step and booked as a `FLUSH` boundary carrying those solids.
- **Effect.** At most 1e-24 of a node's mass per population and flush, booked. No hold of today is traced to a solid
  remnant; this closes the class before a decay reaches the subnormal range (C: 1e-300 after about 690 turnovers).
- **Format.** `BoundaryTransfer` already carries solids for every kind and `FLUSH` exists (R, record at line 70,
  `FORMATS.md` "written as any boundary's solids are"). No saved format changes; the build confirms it in the codec.

## 3. Not in this batch, and why

- **Raising the flush fraction** toward 1e-10: a trace that keeps arriving (bundled 241's) would be flushed at every
  step, and an interval with a flush gets no certificate (R, `flushTraces` javadoc).
- **Dropping a trace from the layout** (no unknown, no row; carried by the reconstruction alone): the same convergence
  as gap 1's rule for a change in layout membership, decode and state restatement. Larger, no further gain today.
- **A remnant floor in the phase predicates** (set aside 2026-11-09, bundled seed 514): that seed ran clean in the full
  lane on 0.38.0 (M, end 14,773, no hold). No hold of today traces to it.
- **The pipe law near zero flow** (cold 101, 803): a Jacobian that is not the law's slope (M). Not a truncation. It
  needs one more traced run of each seed to name the wrong column, which needs the owner's word. Its own package.
- **Small real phases** (cold 514's 2.5 mL, coking 678), **cold trial states** (cold 226, 473), **vacuum lines**
  (coking 279, 621): not small amounts in the sense of a floor.

## 4. Build (one thread, three commits in this order; each with its own test class)

Rules for the build: `rules/physics.md`, `rules/measurement.md`, `rules/saves.md` (no format change is expected; one
that would change is a stop), the code guide's `fluid-solver.md` and `fluid-interval.md`. A held seed is not replayed to
confirm a fix. No test is run with a rule removed. A pinned assertion or reference that moves is a stop.

### WP2 first: the rounding zero (`science/fluid/network/ConservativeTransport.java`)

- Right after `solved[c]=SparseLuSolver...solveMultiple(...)[0];` (line 453) and before `drawn[edge][c]` reads it:
  every entry `w` with `-PassiveIntervalSolver.TRACE_FLUSH_FRACTION <= w < 0` becomes 0. The loop that solves spans the
  conserved columns; confirm that the solid columns pass the same line, else state the solids' own place.
- Lines 476-477 keep their throws for what is left negative or not finite. The class comment at 428-436 gains one
  sentence: the solve's rounding of a zero is read as zero, at the flush fraction.
- Pitfall: the clip must come before the streams (`drawn`) and the junction bookings read `solved`, or a stream books
  the negative while the node states 0.
- Test `ReconstructionRoundingZeroTest` (`src/test/.../science/fluid/network/`): (1) the smallest graph of coking
  441's traced state (junction id 3 and what joins it, the flows of the trace as literals with their origin) through one
  step: it completes, the junction holds exactly 0 of component 20, the ledger closes by the class's audit. (2) A
  fraction solved below the bound still throws: built by a graph, or stated as not constructible if the M-matrix
  never gives one. If no small graph reproduces the negative, the test covers the helper on the traced values
  (-3.5e-150, -6.0e-172, -1e-20, NaN) and the review says so.

### WP3: the flush covers solids (`science/fluid/network/PassiveIntervalSolver.java`, `flushTraces`)

- Per non-fixed node, after the fluid components: the node's mass is its fluid's plus its solids' (the method
  `PassiveNetwork` uses for a junction buffer's mass, line 85-91, for a junction; a vessel's inventory the same way).
  Each population with `0 < massKg < TRACE_FLUSH_FRACTION * mass` is removed from the inventory's solids and from the
  state's solids (a junction's state carries the same populations at its own scale: remove them by key).
- The inventory keeps its energy field, as the fluid flush does (the removed share is under the last bit).
- Booked on the same `BoundaryTransfer` of the node: `moles` the removed components (zeros when none), `solids` the
  removed populations, `solidDirection` the value that means "leaving the node" (read it at
  `ConservativeTransport.java:531`), kind `FLUSH`. One record a node, as today.
- The state is restated by `flashTP` only when a fluid component left; else `old.withSolids(kept)`.
- Confirm before building: `WorldTopologyLedger` and `FluidCheckpointCodec` read a `FLUSH` boundary's solids. If
  either drops them, stop and report.
- Javadoc of `TRACE_FLUSH_FRACTION` and `flushTraces`: the rule covers what a node holds, fluid and solid. If the
  per-site rule of cold seed 85 (`ConservativeTransport.java:466-470`) can no longer be reached, say so in the review;
  do not remove it in this batch.
- Test `TraceFlushSolidsTest`: a junction and a vessel, each 1 kg of fluid with 1e-30 kg of one solid and 1e-3 kg of
  another: after an accepted step the first population is gone from inventory and state, the second stays, one `FLUSH`
  boundary carries the removed solids, the ledger closes, no certificate is issued for that interval. A vessel that
  holds only solids is flushed by the same share of its own mass.

### WP1: the balance row's floor (`science/fluid/solver/PhaseLayout.java`)

- `TRACE_CLAMP_FRACTION` (1e-6) moves from `PassiveStepSolver.java:45` to `PhaseLayout` (public, its javadoc with it;
  `TRACE_RETENTION` stays). `PassiveStepSolver` and `StepEquations` read it from there. New
  `public static final double TRACE_RESOLUTION=TRACE_CLAMP_FRACTION*BULK_DIFFERENCE_FLOOR;` (1e-10): the share of a
  node's amount below which the step holds a trace instead of solving it, and so the finest scale of a balance row.
- Line 131: `Math.max(1e-30,totals[c])` becomes `Math.max(TRACE_RESOLUTION*amountScale,totals[c])`. The 1e-30 guard
  goes: `amountScale` is at least 1e-12, so the floor is at least 1e-22.
- Nothing else changes: the difference scales, the clamp floors and a non-resolving layout's `amountScale` stay.
- Reader to check: `VesselCrystals.java:417` (the one caller of `componentScale`): its factor
  `scale/max(scale, totals[c])` now reads the floored scale; show that its two cases (a trace beside its crystal, a bulk
  component) give the row the same or a coarser scale, never a finer one.
- Pitfalls: (a) the vessel closure (`InventoryEquilibrium.solve`) uses the same layout, so a trace's state amount
  may differ from its inventory by up to 1e-21 of the node after a closure; a test that compares state and inventory
  per component relative to the component fails there for such a trace: list it, do not edit it, stop. (b) The
  equation gate reads the same rows, so it loosens for the same traces by the same factor; say so in the review.
- Test `TraceBalanceScaleTest` (`src/test/.../science/fluid/solver/` or beside the layout's tests): (1) a liquid-full
  seed with components at 1e-6 and 1e-18 of the total: `componentScale` is the first's own amount and
  `TRACE_RESOLUTION*amountScale` for the second; a seed with a gas space gives `amountScale` for both, as before.
  (2) Bundled 241's tank node 2, tank node 3 and the junction and pipes between them, from the trace's committed
  state as literals: one 8 s interval completes with no iteration-limit rejection; the ledger closes.

### Test runs

After each commit: `testClasses`, then the new class and what `node tools/merge-lane/affected.mjs select` names for the
changed files, once, `--max-workers 4`. **Results that move:** WP2 and WP3 none expected outside their own tests. WP1
changes when a liquid-full vessel's step converges, so printed lines of crude rigs may move at rounding level: list each
with old and new values; a pinned assertion that fails is a stop.

### Merge preparation, lane, release

- CHANGELOG `[Unreleased]`: one line a rule. Code guide: `fluid-solver.md`, `fluid-interval.md`. `FORMATS.md`: no row.
  Tutorial and translations: no change.
- The final lane once, on the final code (`LANE_OUT=tmp/trace-floor-lane`, the selection `affected.mjs` gives).
  Expected: tests green; GameTests 141 of 141; campaign exit 0, refused 0, closures in bound; bundled 241 past tick
  3,224 on island 26; coking 441 past tick 6,028 on island 31. chain-100: WP1 may move it; a move is reported with old
  and new values and the bound, and re-captured only on the parent's word.
- Stops: a failed test or GameTest that is not one of the two known wall-time flakes (each of those is replayed once,
  alone); a refused input; a closure breach; a watch seed clean in the third lane of 0.38.1 and now held in a class
  other than F.
- Proposed version: 0.38.2 (a patch: fixes). The owner chooses.

## 5. Decisions for the owner

1. The three rules of section 2, each on its own.
2. Gap 2's bound: 1e-24 (recommended) or a tighter one.
3. Whether the pipe-law package (cold 101, 803) joins: it starts with one more traced run of each seed.
4. The build delegation and the version, when the plan is approved.
