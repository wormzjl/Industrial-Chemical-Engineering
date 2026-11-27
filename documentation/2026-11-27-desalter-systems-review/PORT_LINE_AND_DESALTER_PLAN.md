# Port lines and the desalter unit on a new branch: plan

Batch `2026-11-27-desalter-systems-review`, 2026-11-27. Owner: "Write the plan" (the new branch from `main`, option
O9 (b)). The review is [DESALTER_SYSTEMS_REVIEW.md](DESALTER_SYSTEMS_REVIEW.md); its sections 10 to 12 hold the
owner's decisions, the replay table and the trace this plan rests on.

Labels: **measured** = the replays of sections 11 and 12, on `claude/desalter-unit-build-fe47a8` (`328a228a5`);
**read** = read in the code named, on `main` `95484a59b` unless a branch is named; **computed**; **candidate** = not
checked. Nothing in this plan is built. No Gradle run was made for it.

## 0. Summary

1. **What is built, in order**, on one new branch from `main`:
   - WP1 the seven general defect fixes that apply to `main` in sequence (read: `git apply`, section 4);
   - WP2 the line's first content, as the owner decides in P2;
   - WP3 the port line's start modes, behind a gate that first reproduces the hold;
   - WP4 the burners: a still coil asks no fuel;
   - WP5 the desalter as a feature and a unit, without the first-fill rules;
   - WP6 the test world and its one world run.
2. **Step 0 comes first** (section 3): two prototype replays on the saved checkpoint. The fix of WP3 is not any
   variant that was measured, and its premise is not verified: that the feed valve stands (`ControlConstraints
   .standing`) on island 1587. WP3 is written as conditional on step 0.
3. **The stage of the port-line fix** (read, the same code on `main` and on the branch): `ControlConstraints
   .standing` already chooses a series' flow setter once per solve, from the planned graph. The start-mode block of
   `PassiveStepSolver.solvePasses` then keeps an accepted CLOSED for a standing valve. That is where both port valves
   started shut in the trace. The rule: a standing valve closed with nothing driving it backward starts open while
   its series' regulator has a positive target.
4. **The stage of the burner fix** (read): `FiredHeaters.booked` gives a still coil below its set point its design
   duty as demand (the still-tubes rule). With that branch at 0, and a still span counting the burners as out, the
   coil's limit is 0 whenever a stream first arrives: variant (c)'s state, measured to commit. Fuel is asked once the coil
   flows, and the limit returns with it. No new constant.
5. **Departures from decided options**, each a row of section 2: O9 (one branch, with a possible first merge after
   WP4); O3 (the fix in the start modes, not a new form set at dispatch; its second half is P2); O6 (no "least
   flow" number: the fuel follows the coil's own demand, which is the flow's).
6. **The guard against the old loop** (section 6): a rule enters only behind a gate that failed before it; one world
   run; a held world run is answered by a replay of its checkpoint with toggles, not by a rule; at most two of the
   twelve first-fill rules come over on the build's own evidence, a third stops the build for the owner.
7. **Not known** (section 9): whether the hold reproduces on `main`'s solver in a rebuilt 17-node line; whether the
   coils fire again cleanly after an unfired first tick; whether the unit's gates keep their values without the
   first-fill rules.

## 1. What is established

| Fact | Label | Where |
|---|---|---|
| Island 1587's hold is: the oil valve e0 set regulating while the feed valve e10 is shut; `openFailedRegulators` opens e0; e10 then opens; 728 kg/s unregulated; the radiant coils take 344 and 318 MW against 67.6 MW; the return to regulation fails | measured | review 12 |
| Both valves start CLOSED from the accepted modes; the pass loop changes one device a pass | measured | review 12, trace |
| Each of: junctions on the oil, H-101 at limit 0, the feed valve a bare open valve, commits the tick and 50 more | measured | review 11 |
| The oil port's stated temperature changes no input | measured | review 11 |
| `ControlConstraints` is the same file on `main` and on the branch | read | `git diff main claude/desalter-unit-build-fe47a8` |
| `DeviceModes.nextMode`, `initialModes` and `openFailedRegulators` are the same on both; the branch only adds `openFailedPressureValves` (O11) | read | the same diff |
| The start-mode block's standing line is the same on both: `if(constants.standing.get(edge)\|\|…){modes.set(edge,accepted==CLOSED?accepted:VALVE_OPEN);continue;}` | read | `PassiveStepSolver.solvePasses` |
| `standing` groups the non-bare mass-flow valves that junction balances make one flow; the lowest target regulates, the others stand; a target of 0 closes the line | read | `ControlConstraints.standing` |
| A standing valve never goes to REGULATING: `nextMode` tests `!stands` on both branches of its reopening | read | `DeviceModes.nextMode` |
| A still coil below its set point asks its design duty's fuel; a coil's slice limit is 0 unless its burners delivered their last fuel or fired | read | `FiredHeaters.booked`, `FiredHeaters.plans` |
| A coil with no curve is planned at firing 1 whatever its limit | read | `PassiveStepSolver.plan`, the `FiredCoil` case |
| Not on `main`: the placeholder mark and its adoption ((z4)), the junction flash (c1), the regulated pass at the balance's pressures (t2), `openFailedPressureValves` | read | the diff |

Whether e10 is in `standing` on island 1587 was not printed. By the read of `standing` it is (e0 and e10 carry one
flow through the two passes, e0's target is the lower). The sub-thread's candidate was the other reading (e10 opened
because its law flow was under its target). Step 0 prints it.

## 2. Decisions for the owner

| # | Decision | Options | Recommended |
|---|---|---|---|
| P1 | One merge or two (O9 said one new branch) | (a) one branch, one merge after WP6; (b) the same branch order, with a first merge after WP4: the defect fixes, the port line and the burners, no desalter. COLLABORATION.md's size rule is about 1 500 production lines a batch; WP5 alone is about 3 500 (computed from the branch's diff less the first-fill rules) and stays over the rule under either option: an exception the owner accepts with this plan. It is not split because the screen's Controls group (D3), the two inlets (D7) and the operating pressure (D0) are read only by the unit; merged alone they are dead controls on `main` (read: the in-island path that read them is deleted by the unit's step 7) | (b) |
| P2 | What a port line holds before its first flow (O3's second half: "junctions built on the offered stream, no placeholder gas"; the owner on 2026-11-25: no nitrogen in the system) | **This reverses part of O3 as approved**: its text said the contract "replaces ... the placeholder adoption on port lines". (a) (z4) with (c1) come over: a junction built on a port's ambient is a placeholder that takes what first reaches it and gives nothing before. It has the effect O3's second half asked for, by the adoption in the pass loop that O3 said it would replace. Variants (c) and (d) committed with it in the tree, together with the other ten first-fill rules (measured); (z4) and (c1) alone on `main` are not measured. About 560 lines with tests, one state format number, two of the twelve first-fill rules back. (b) A new rule at dispatch: `ports` restates a line's junctions as the offered stream at the first positive plan. Not built; variant (a) is its analogue (measured: commits, 20 passes). (c) `main`'s behaviour: the lines hold nitrogen as inventory, which passes into the tower at the first flow (candidate: 0.15 to 0.9 t for this line, by its rest pressure). No number, not measured for a first opening, against both owner statements | (a) |
| P3 | The form of the port-line fix (O3's first half said "chosen at dispatch") | **This also departs from O3 as approved**: its text said the contract "replaces 'Lower target wins'". Both options here keep that rule and correct where it acts. (a) the start modes: a standing valve starts open (section 5, WP3). The choice is already made once per solve; no new valve form. Not measured: step 0a. (b) the measured form: `ports` gives the standing port valve the bare open form for the slice, and `IslandCoordinator.sameControl` gains a clause for it (read: without one the commit refuses the candidate) | (a) if step 0a commits, else (b) |
| P4 | The scope of P3 (a) | (a) every standing valve; (b) only a valve a unit plans (`PortPlan.COLUMN_SENSOR`). (a) is the series rule as the owner stated it ("the others stand open"); it may move references of `main`'s plants, each reported old and new. (b) can move none that has no two planned valves in one series | (a), with (b) as the fallback if a reference moves without a physical reason |
| P5 | The burners (O6 said "below a least pass flow the burners cut back with the flow") | (a) delete the still-tubes branch: a still coil asks no fuel and its burners count as out (`delivering` cleared); a flowing coil's fuel already follows the heat its stream takes (read: `demand = max(0, rate)` at firing 1). The first stream passes unheated until the fuel it asks has arrived (a few slices; measured in WP4's gate). No "least flow" number. (b) as (a) plus the heater plan's (f1) second half, lit burners count as delivering: the first flowing slice fires at once, at firing 1 planned from a still start, which is the uncapped heat of the trace (F3). Not recommended before the heater plan's H1 | (a) |
| P6 | Step 0 | (a) two prototype replays on the live sub-thread before any build; (b) skip: WP3's gate on the new branch is the first test of the rule | (a): the owner's rule, laws verified in planning |

### Decided (owner, 2026-11-27, asked option by option)

| # | Decision |
|---|---|
| P1 | (b) two merges: the first after WP4, the desalter unit second |
| P2 | (a) (z4) with (c1) come over, in WP2 |
| P3 | (a) the start modes, if step 0a commits; else (b) |
| P4 | (a) every standing valve; (b) is the fallback if a reference moves without a physical reason |
| P5 | (a) the still-tubes branch deleted, a still coil's burners out; no instant relight |
| P6 | (a) step 0 approved; started on the sub-thread `island-1587-replay` the same day |

All as recommended. With P1 (b) the first merge's final lane runs the fluid GameTests where what they load changed;
that is the lane's run, beside the one world run of WP6.

## 3. Step 0: the laws on the real input

On `claude/island-1587-replay-scratch-fe08fc`, the step 1 harness, the saved checkpoint at 6388. Scratch edits,
reverted; nothing committed. Each replay once.

- **0a, the start-mode rule.** Print `constants.standing` for pipes 0 and 10 at the solve's start. Scratch edit in
  `PassiveStepSolver.solvePasses`, the standing line of the accepted-mode block: a standing valve whose accepted
  mode is CLOSED starts VALVE_OPEN where (i) the lowest target of its series (`constants.series`) is positive and
  (ii) its start states do not drive it backward (its second end's pressure, with the static column, not above its
  first end's by more than 0.01 Pa). Everything else the base. Then 50 follow ticks as in step 1.
  - Expected: `standing` false for pipe 0, true for pipe 10; start modes e0 CLOSED, e10 VALVE_OPEN; pass 0 converges
    with no flow through e0; e0 goes to REGULATING (the K1 rule of `nextMode`); the tick commits in a few passes
    (variant (d): 2), with e0 regulating 83.547 kg/s, e10 open, junction 30 at 250.0 kPa; 50 of 50 follow.
  - If `standing` is false for pipe 10: the rule's premise fails. Report at once; P3 goes to (b).
  - If it holds: report the first failing pass with its three largest rows; P3 goes to (b).
- **0b, the burners alone.** The base's modes (no start-mode edit). Pipes 14 and 16 at `FiredCoil.withLimit(0)` and
  pipes 13 and 15 at flue 0 for ticks 6388 and 6389, then limit 1 from 6390 (what `FiredHeaters.plans` gives once
  the burners deliver), 50 follow ticks.
  - Expected: the first tick as variant (c) (14 passes, e0 regulating 83.547 kg/s at its end). From 6390 each radiant
    coil is planned at its start flow, about 42 kg/s: demand about 28 MW, under the 67.6 MW duty, firing 1; the
    outlets reach 638.15 K as in variant (d)'s follow (10 ticks there); no coil's heat above its duty × (1 + 1e-3).
  - If it holds at 6390: the relight needs the start-mode rule too, or the heater plan's H1; report the pass.

Done: a table as section 11's, the two `standing` bits, and for each replay the first tick's counters and the follow.

### Step 0's result (2026-11-27, measured; review section 13)

- 0a commits: `standing` false for pipe 0, true for pipe 10; the rule changed only the feed valve's start mode;
  2 passes, counters equal to variant (d)'s; 50 of 50 follow; the radiant outlets at 638.15 K from tick 6393; the
  most heat over duty 0.946. **P3 is (a).**
- A correction to the rule's wording above and in WP3: `constants.series` is null on an island with no pressure
  valve (measured), so "the lowest target of its series" is read from `standing`'s own grouping
  (`ControlConstraints.inSeries`, or the helper WP3 names), never from `constants.series`.
- The two keep-CLOSED branches (a shut line, a backward drive) did not arise; WP3's gate cases cover them.
- 0b commits, and the coils refire inside their duty (0.937), but the outlets are at 444 K after 50 ticks: the
  long first tick sizes the junction buffers on liquid oil (4 628 kg, computed; a lag of 109 s at 42 kg/s). So the
  burner change alone gives a slow start.

### The combined start (2026-11-27, measured; review section 13.1)

Owner: "Approve replay". One replay with WP3's rule and WP4's burners together (the feed valve started open, the
coils at limit 0 for two slices, then at limit 1).

- The first tick is the short path: 2 passes, 17 Newton solves, 36 iterations, 0 backtracks. 50 of 50 follow.
  The most heat over duty 0.936.
- The junction buffers are sized at that tick on two-phase oil at 393 K (284 kg/m³, velocity limit 36.07 m/s):
  580 kg on the 0.6 m lines, a lag of 13.7 s at 42 kg/s.
- The radiant outlets are at 636.3 and 632.7 K 49 fired slices after refiring, still rising 2.9 K a slice;
  none stands at 638.15 K inside the 50. Computed: a buffer heated at twice its stream's rise reaches the set
  point at τ ln 2 = 9.5 s, 48 slices.
- A correction: the "1 kg", "818.5 kg" and "4 629 kg" this plan and the review gave for junction holdups were
  state masses, not buffers. 0a's 5 ticks to the set point came with the coils fired into a still line, the start
  WP4 removes; it is not the build's expectation.
- For the build: WP4's gate and WP6 expect the outlet at its set point about τ ln 2 after refiring, τ the outlet
  junction's buffer over its stream, and the column's feed later by the buffers behind it. No rule is added for
  the lag. The ln 2 rests on the present fitting term of `FiredCoil.heat` (read on `main`: up to twice the
  stream's rise inside the duty's headroom), which WP4 keeps; without it the approach is a plain exponential.
- This is a prototype's result: the scratch rule and the coils' limit set by hand for two slices. WP3's helper
  and WP4's edits have not run; their gates decide them.
- A wider limit (2026-11-27, read; review section 13.2): every replay ran on the unit branch at `328a228a5`, with
  the twelve first-fill rules in the tree, and the oil reached the placeholders through `changedArrivals`, which
  is (v1) and is not on the new branch. "P3 is (a)" and the short path are measured for that solver and expected
  for this one. WP2 brings (z4) without the adoption line that sits in (v1)'s stage; WP3's gate decides (v1).
- Measured on this branch (2026-11-27, review section 13.3): with or without (z4), the pass after a valve goes
  CLOSED to REGULATING onto a gas-laid line fails from 1 s down to 3.9 ms; `main` creeps through at 2 ms. (z4)
  needed one correction of its own (the carried point after a taking). The count beyond this plan's text: that
  correction is one, (v1) would be two, a third goes to the owner.
- A correction of that count (2026-11-27, review section 13.5): section 6 counts the rules of its table only.
  (v1) is the first; the correction of (z4) is not one; (z1) would be the second. WP3 is left open with the
  start-mode fix and (v1) as WIP commits; WP4's port-line case with unfired coils gives the number on which the
  owner chooses.
- The item of its own, not in this build: a junction's buffer is sized once on its seed's density and velocity
  limit, so its lag at the plant's flow follows the phase its line first saw (580 kg or 4 628 kg here) and the
  excess of the line's bore over its flow (69 times here).

## 4. The branch, lanes, numbers

- Branch: cut from `main` at its tip on the day; its own worktree under `.claude/worktrees/`. Batch folder
  `documentation/2026-11-27-port-lines-and-desalter-unit/` on that branch, with this plan copied in.
- Lanes and hot files it writes (COLLABORATION.md section 2): fluid step (`PassiveStepSolver`), fluid laws
  (`FlowControl` read only, `FiredCoil`), thermo (`BalanceSteps`, one hunk), plant (`ColumnOperation`), runtime
  (`FluidWorldAuthority`, `IslandCoordinator`, `FluidFacts`, `FluidCheckpointCodec`, `PhysicalFluidTopology`,
  `FiredHeaters`), equipment, client, flowsheet. **Owner step**: no other batch holds these lanes while it runs.
- Numbers (`FORMATS.md` on `main`: state format 54, facts schema 37, protocol `icheme-27`). The branch needs: one
  state format for the placeholder mark (P2 (a)), one for the unit's cycle state, one protocol number (the desalter's
  operating pressure on its shape), one shape-field count. The unit's contents go inside facts schema 37 as an
  appended section, as built. **Owner step** before the first code commit: the reservation rows on `main`.
- Keep rows that apply to `main` in this order (read: each `git diff c^ c -- src` applied to a scratch index of
  `main`): `fb053675c`, `9434976ef`, `7060d0739`, `cc13c7f49`, `b7d2cfbd9`, `6e95aa8df`, `cacfe8f73`.
- A correction from WP1 (2026-11-27, measured by the build thread, the symbols checked on `main` by the parent):
  `6e95aa8df` applies, and its production half compiles, but its test does not: the VESSEL case of
  `HeatSideTopologyTest` needs the in-island desalter's valve types (`PhysicalFluidTopology.OutletValve`,
  `ControlValve.desalterFeed`, a `compile` with a valves map). WP1 keeps the pick and reduces the test to its
  BLANKET case in a follow-up commit; that gate covers the compiled lines only, no flow.
- Keep rows that do not apply alone and are ported by hand: F and (r3) of `9e1b25815` (`ColumnOperation`,
  `ColumnSolve`, two `ColumnRunTest` cases) in WP1; (o1) (`9fa7d8ca1`, `66a7fd145`, `fdd525927`) and the rig's
  `4f2d18b85` with the unit in WP5 and WP6.

## 5. Work packages

Common to every package: read `AGENTS.md`, `rules/physics.md`, `rules/measurement.md`, and the code guide chapter
named. After each change: `./gradlew testClasses --max-workers 4`, then `node tools/merge-lane/affected.mjs select
--since <the package's first commit>^`, then `./gradlew <task> --tests <each class it lists> --max-workers 4` for
each task it names. Never a hand list, a whole task or a forced rerun. `LanguageFilesTest` and `UnitTextTest` wait
for the translation commit. Every moved reference is reported with its old and new value and its bound. A named new
gate is also run by name once.

### WP1. The general defect fixes

- `git cherry-pick` the seven commits in the order of section 4, one commit each, documents left out of each pick
  (`-- src` hunks only; the batch's own README records them).
- By hand, F and (r3): in `ColumnOperation`, the feed port names the design's feed compounds for its island
  (`compounds`), a start whose feed island lacks one queues that port's growth, and a start's recorded state is the
  design's feed on the feed island's list, so a refused start is asked again when the list or the feed moves; in
  `ColumnSolve.solve`, a start whose design feed holds a compound the island lacks is refused, naming them. Not
  (r2) (the inlet's demand before a table) and not (r4) (the test world's warm wait).
- Gates, by name: `WetSteamPhTest`, `UndrivenPocketMintTest`, `HeatSideTopologyTest`, `ColumnRunTest` (the method
  `aHeldInletIslandStillReadsTheLevelOfItsSliceStart` and `aRefusedStartIsAskedAgainOnceItsFeedIslandCarriesTheDesignsFeed`),
  `ConvertersTest`, `DesalterFieldWorldTest`.
- Expected: the branch's records name no moved pin for these commits beyond `ConvertersTest`'s own change.
- Pitfall: `fb053675c` adds a case to `DesalterFieldWorldTest`, which exists on `main`; it runs on `main`'s in-island
  desalter and is retired in WP5 with that path, the unit's gate 6 standing in.
- Done: seven picks and one hand port, each with its gate passing and the selection clean.

### WP2. The line's first content (as P2 decides)

For P2 (a): hand-port (c1) (`91dbab001`, `a632ea8a8`, `4f2e909d3`) and (z4) (`af3cac86e`) from
`claude/liquid-high-point-28489d`. (c1)'s first commit applies to `main`; the others meet `StartSeeds` and
`FluidCheckpointCodec` as the branch had them (read: `git apply --check`).

- Files: `InventoryEquilibrium` (the junction's flash, the exception the owner accepted as (A2)), `StartSeeds`
  (the adoption), `PassiveStepSolver` (the placeholder taken at the solve's start), `PassiveNetwork`
  (`placeholderJunction`, `Inventory.placeholder`), `PhysicalFluidTopology` (a junction built on an empty vessel's
  ambient), `IslandSets`, `FluidCheckpointCodec` and `FORMATS.md` (the mark; state format 55 on this branch).
- Not brought with them: (z1), (t1), (b0), (t2), (x1c), which touched the same files after (z4).
- Gates: `PlaceholderJunctionTest`, `LiquidHighPointTest`, `FluidCheckpointCodecTest`.
- Pitfall: on the high-point branch (z4) stood on (g1), (u1), (v1) and (z1). A gate of its own that fails without
  one of them is section 6's case, not a reason to bring the rule silently.
- For P2 (c): nothing is built here. For P2 (b): a plan of its own first.

### WP3. The port line's start modes (conditional on step 0a and P3)

1. **The gate first**, `PortLineFirstOpeningTest` (hold gates): island 1587 rebuilt without a world. A GENERATOR
   built as a unit's port is (`NetworkReduction.ambient` at 1 421 019.66 Pa), a `ControlValve.port()` on its run,
   0.25 m lines, two parallel passes each a `ConvectionCoil` then a `FiredCoil` (duty 67.6118 MW, set 638.15 K),
   a header, a `ControlValve.port()` into a VOID at 250 kPa. The hold needs three conditions together (measured:
   each one removed alone frees it), so the test states all three and does not leave them to the build:
   - the junctions as the saved island had them: with P2 (a), `PassiveNetwork.placeholderJunction` on the port's
     ambient (nitrogen, 298.15 K) at 1 421 019.66 Pa for the 13 junctions from the oil valve to the header, and on
     the void's ambient at 250 kPa for the two before the feed valve; with P2 (b) or (c), junctions as `main` mints
     them (`PassiveNetwork.mintJunctions`), nitrogen as inventory. Under (b) or (c) a gate that does not hold is the
     expected reading of variant (a), not a failure of the rebuild;
   - both radiant coils at firing 1 and limit 1, set in the graph (burners that delivered, the state before WP4);
   - both valves as planned mass-flow valves, accepted CLOSED.

   Its first interval has both valves planned at 0 and is accepted with no flow. The slice under test plans the generator at 83.547 kg/s of the oil (the 20 mole shares and
   -24 566.96 J/mol of `inputs.out.txt`, written into the test as constants) and the feed valve at 318.845 kg/s.
   The two exchanger passages of the real island carry no heat in the replays and are left out (stated in the test).
2. **Run it once before any fix.** Expected: HELD as the base, with e0 CLOSED then REGULATING then opened by
   `openFailedRegulators`, and e10 CLOSED then OPEN (read the modes from the solver's diagnostics). That failure is
   the fix's proof.
   - If it does not hold on this branch's solver: build no fix here. Record the counters, keep the test as a
     passing gate of the line, and move the rule's proof to the unit's own oil line in WP5.
3. **The fix**, in `PassiveStepSolver.solvePasses`, the accepted-mode block, the standing line. Today: a standing
   valve keeps an accepted CLOSED and otherwise starts VALVE_OPEN. Change: an accepted CLOSED is kept only where
   the lowest target of the valve's series is 0 (the line is shut) or the start states drive the valve backward;
   elsewhere it starts VALVE_OPEN. Whether the line is shut is read through a new package-private helper in
   `ControlConstraints` beside `standing` (the same `Line` grouping; no second statement of the rule; not
   `constants.series`, which is null without a pressure valve). For P4 (b)
   the test `PortPlan.COLUMN_SENSOR.equals(sensor)` is added to the condition.
   - Logic: `standing` says which valve regulates. A standing valve that is shut while its regulator has a target
     leaves the regulator a dead end, and a junction holds no mass, so that pass has no solution (measured: pass 1,
     residual 892 on the continuity rows).
   - Expected after it (variant (d), measured with the bare form): the first tick commits in one attempt, a few
     passes, e0 REGULATING at 83.547 kg/s, e10 VALVE_OPEN, junction 30 at 250.0 kPa, and the next 50 ticks commit.
   - Gate cases beside the first opening: the offer returns to 0 and the line shuts with no hold; the demand falls
     under the offer and the two valves change roles with no hold.
4. For P3 (b) instead: in `ports`, after the plans are applied, each planned valve that `standing` marks takes
   `ControlValve(ON_OFF, targetPressure, 1, volumeTarget, COLUMN_SENSOR, revision)` for the slice, and
   `IslandCoordinator.sameControl` accepts that form as it accepts the planned mass-flow form.
- Pitfalls: `acceptedEndpointModes` can hold failed trials (the block's own comment); the head test reads the
  solve's start states, not the last iterate. The rule must not touch a valve with a held opening
  (`heldOpenings`). One device change a pass stays as it is.
- Done: the gate held before, passes after; the selection; every moved reference stated.

### WP4. The burners (as P5 decides; the heater plan's F1, F2 and H2)

- `FiredHeaters.booked`, the `flow<STILL` branch: `demand = 0`. The class comment's "its design duty for still
  tubes" goes with it.
- `FiredHeaters.booked`, the same branch: a span in which the coil stands still clears `delivering` (the burners
  are out on no flow). Read: `delivering` is written only inside `if(asked>0)` of the fuel span, so without this a
  heater that fired once keeps limit 1 through a still period, and its restart fires at once from a still start:
  P5 (b)'s behaviour, the trace's uncapped heat. The change of `delivering` wakes the other island as the existing
  `wasDelivering != h.delivering` test does; read that wake before writing it from the radiant span.
- `PassiveStepSolver.plan`, the `FiredCoil` case: with no curve, `coil.withFiring(coil.available()>0?1:0)` (F2).
- `FiredCoil.heat`, all three forms: `firing × max(0, |ṁ| × rise)` (F1; the fitting branch already floors at 0).
- Logic: with no fuel asked and `delivering` cleared, `fired` is 0 and `FiredHeaters.plans` gives the coil
  `Burners.limit(0, duty) = 0`: a still coil has no heat to give when a stream arrives, at the first light and at
  every relight. That stream finds
  firing 0, the booking then reads `demand = duty` (the inlet is under the set point), the fuel is asked, and the
  limit returns once it is delivered.
- Gate: `FiredHeaterFuelTest.stillTubesBelowTheSetPointKeepTheBurnersLit` is replaced by its opposite: a lit, still
  coil below its set point asks no fuel and burns none over N slices; the first flowing slice takes no heat; the
  outlet stands on its set point within a number of slices the test measures and then pins (expected about
  τ ln 2 over the slice, τ the outlet junction's buffer over the stream; 48 slices on island 1587, where 49 gave
  636.3 K); at no accepted step is
  the coil's heat above its duty × (1 + 1e-3). A second case stops the stream of a heater that has fired and starts
  it again: no fuel while still, limit 0 at the restart's first slice, the same lag back to the set point.
  `FiredCoilTest`: a stream above the set point takes 0 heat in every
  form; a coil at limit 0 takes 0 with or without a curve.
- Expected moves: every test whose first stream left a heater at its set point (the still-tubes rule's promise).
  Each is listed old and new.
- Not here: the heater plan's H1 (the in-step heat bounded at the duty) and H3 (the page's stack). H1 stays open.
- Done: the gates, the selection, the moved references listed.

### WP5. The desalter: feature and unit

Brought from `claude/desalter-unit-build-fe47a8` by content, not by commit: its 64 source commits interleave with
the first-fill rules.

- New files whole: `DesalterTable`, `DesalterOperation`, `DesalterCut`, `DesalterUnit` (runtime), `DesalterFacts`,
  their tests, the valve and mixer models, `tools/crude-unit-sample`.
- Shared files by hunk, each hunk named by the commit it came from: D0 (`e6baea977`, `768d21bda`), D3
  (`9cb473042`), D5 to D7 (`ba11d2cee`, `a152780b4`, `dc90aefb7`, `5327a5366`, the D7 laws of `98932f36d`), the
  sample (`d70b5c561`, `324e4b60a`, `a60e69f02`, `de2b2207d`, `a9436343a`), the cut's line side (`b0e9a7492`), the
  unit's steps 2, 3, 6, 7, 8 (`71e2b3a02`, `a0dc2dfe0`, `e4883169f`, `4c26be171`, `9b3307a56`, `865a5ed0a`), step 5
  (`5f25e563f`) only with P2 (a), and (o1).
- Never brought: D1 and D2's in-island path (`2c44b4610`, deleted again by step 7), the island cut's island D, the
  probes (`0c027b643`, `45c510290`), and the hunks of (g1), (u1), (v1), (z1), (t1), (b0), (t2), (x1c), O11, (r2).
- The method: for each shared file, `git diff main claude/desalter-unit-build-fe47a8 -- <file>` is read hunk by hunk
  against `git log -L` or `git blame` on the branch, and a hunk goes over only if its commit is in the list above.
  A hunk that cannot stand without a left-out hunk is section 6's case.
- The unit's gates (`DesalterTableTest`, `DesalterOperationTest`, `DesalterCutTest`, `DesalterControlsTest`,
  `DesalterFieldWorldTest`, the codec's and the facts' cases) run by name. Their values were measured with the
  first-fill rules in the tree (review of the unit, section 2): each value that moves is stated old and new with
  its bound. The closures (moles 1.7e-15, energy 4.4e-15, salt 1.0e-15) and the layer (1.047198 m³) are laws'
  values and are expected to stand; the lag (232 ticks) and the flows of gate 5 may move.
- `FORMATS.md`, the code guide chapters the unit changed, `en_us.json` only.
- Done: the unit's gates, the selection, chain-100 exact, the moved references listed.

### WP6. The test world and its run

- `testworld/CrudeUnitPlant` and `ColumnTestWorld` as the branch has them for the unit (H-102 kept, from empty,
  the rig reading V-101 by volume, `Rig.fed` refusing a held island's reading, the warm wait on the mixed inlet),
  without the two probe log lines.
- With WP4 the start's FUEL step lights heaters that burn nothing until they flow; the start's waits are unchanged.
- One world run: `./gradlew runReviewWorldServer -PreviewBatch=review-column-test-world`, a fresh world, in the
  background. Expected (computed from the records): fill at about 6 300 to 6 500 ticks; V-101 at 1421.0 kPa with no
  gas; the oil line's first opening commits; the feed reaches the tower at about 83 kg/s rising to the design's
  159 kg/s as the unit's credits grow; H-101's radiant outlets within 6 K of 638.15 K about 50 slices after the
  burners refire (measured on island 1587, review 13.1), the column's feed later by the header's and the feed
  valve junction's buffers.
- If it holds: no rule. Save the held island's checkpoint, replay it once with toggles as step 1 did, and report.
- Done: `ColumnTestWorldReviewWorld` passes once, or a replay table of what held.

## 6. The guard

1. No solver rule enters without a gate that failed before it, on this branch's solver.
2. One world run (WP6). A second needs the owner's word.
3. A hold in a gate or in the world run is answered by a replay of its saved state with toggles and counters.
4. The twelve first-fill rules, and what would bring each over:

| Rule | The observable that brings it over | Expected on this branch (candidate) |
|---|---|---|
| (z4), (c1) | P2 | P2 (a): brought in WP2 |
| (g1) | An island recompiled by a compound growth or the column's start has no accepted job and holds on the round deadline at that tick | Possible: the unit grows its oil island's list |
| (u1) | A job right after a set-point edit starts cold (`sameLines` false in the log) and holds | Not expected: the unit's sets are plans, not edits |
| (v1) | A valve opens onto a junction laid out for gas and the pass's iterate falls in temperature | Was "covered by P2 (a) for port lines": refuted as written (2026-11-27, read). The replays' placeholders took the oil through (v1)'s re-layout after a device change, which is not on this branch; (z4) alone takes at the solve's start and after a converged pass. Expected to be the first rule WP3's gate brings over |
| (z1) | At the first flow into parallel passes the junctions past the header have no liquid slot | Possible on H-101's passes |
| (t1) | The wash line holds at its first positive plan, singular, P-102 shut behind its closure | Possible |
| (b0) | A port valve stands VALVE_OPEN at a target of 0 and its island holds | Not expected: `main` closes an accepted REGULATING at target 0 |
| (t2) | After a regulated balance the next pass lays a down leg out as vapour at siphon pressures | Not expected: the unit's inlet is a void at 1421 kPa, not an empty vessel |
| (x1c) | A choked line restarts past its cap and lands on the forbidden side of a void | Not expected with the start modes fixed |
| O11 | A pressure valve regulates into a dead end | Not expected: the unit has no in-island pressure valve |
| (r2) | The column never asks its feed because it has no table | Not expected with F and (r3) |

5. At most two rules of that table (beside P2's) come over on the build's evidence, each with its own gate and the
   main thread's review. A third stops the build, and the owner chooses between it and O9 (a).

## 7. Ruled out

- A marching solve (O7): the solver does the line (measured).
- A change to `openFailedRegulators` or to the order of device changes in the pass loop: with the start modes right
  the failure path is not reached; a change there moves every plant.
- The heater plan's instant relight before H1: it is the trace's uncapped heat.
- Removing H-102 or a charged start: O4 (b), O5 (b).
- The boundary-unit kit: O8 (b).
- A cherry-pick of the unit's commits in order: they interleave with the first-fill rules in the same files.

## 8. Delegation

- Step 0: the live sub-thread `island-1587-replay` (its context holds the harness), two replays. Opus high. It needs
  the owner's word (P6).
- WP1 to WP6: one sub-thread on the new branch's worktree (Gradle runs wait), Opus high, a fresh brief per package
  sent to the same thread while its context is live; the main thread reads each package's diff and report before
  the next one starts. Each start needs the owner's approval.
- The briefs are written from this plan into the main checkout's `research/2026-11-27-port-lines-and-desalter-unit/
  BRIEFS.md` (COLLABORATION.md section 5).

## 9. Not known

- Whether the 17-node line holds on `main`'s solver before the fix (WP3 step 2 has both branches).
- Whether e10 stands on island 1587 (step 0a).
- Whether a non-bare standing valve at VALVE_OPEN behaves as the bare valve of variant (d) in pass 0 (step 0a).
- Whether the coils refire cleanly after an unfired first tick (step 0b).
- The relight lag in slices (WP4's gate measures it).
- Which of the unit's gate values move without the first-fill rules (WP5).
- P2 (c)'s nitrogen mass: a range computed from the buffers' sizes at two pressures, not measured.
