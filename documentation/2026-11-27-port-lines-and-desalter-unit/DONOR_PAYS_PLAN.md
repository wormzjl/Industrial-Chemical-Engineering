# DONOR-PAYS, stage 1: the take's sources pay for it (Route D), the term and its kill gates

Owner, 2026-11-29 21:30: "Build donor pays". You are the trace thread (Opus high); you read Route D yourself
(`tmp/routes-read/REPORT.md`). This is the build, in stages with kill gates. **Stage 1 only; then stop for the parent's check.**
Batch `2026-11-27-port-lines-and-desalter-unit`. Read `documentation/reference/rules/physics.md` and `rules/measurement.md`
first; AGENTS.md's Gradle rules hold (one Gradle run at a time from you, `--max-workers 4`, classes by name with `--tests`,
no `--rerun-tasks`, never a test with the fix off, no gate/bound/`left-out.txt` change, no dev client, no push).

## 0. Where you work

- In your own worktree: `git switch claude/port-lines-and-desalter-unit-211126` (head `498fc3963`; checked out nowhere
  else). Design A stays on `claude/elastic-mayer-b5688e` at `d7344b5db`, untouched; read its rigs with `git show d7344b5db:<path>`.
- **A commit at every stop** (`wip(donor-pays): ...`, co-author `Claude Opus 5.5 <noreply@anthropic.com>`): code, gates and
  documents. Nothing you rely on lives only in `tmp/` (an archived session loses its `tmp/`).
- Commit this brief as `documentation/2026-11-27-port-lines-and-desalter-unit/DONOR_PAYS_PLAN.md` and your stage report as
  `DONOR_PAYS_REVIEW.md` in the same folder (summary at most 50 lines, tables after), one README history line.
- Scratch in `tmp/donor-pays/` with a `tmp/INDEX.md` row.

## 1. The physics, and what the code does today

- Expected: when a stream first reaches an empty line, the line's fittings fill with that stream, and what fills them
  comes out of the line's source. The line's ambient gas is displaced out. Mass, components and energy close in every interval.
- Today (read at `498fc3963`): `StartSeeds.arrivingPhases` takes each reached placeholder (SS:238-243, `taken` 319-345),
  `sizeJunctionHoldups` (SS:300; PN:168-186: `holdupTau * rho * A_min * velocityLimit`, 1 kg floor, energy `m h`) sizes it on
  the arriving state, and `PassiveStepSolver.adopt` (PSS:2383-2391) sets it as the step's start. Nothing is booked: the
  buffer's mass appears and the placeholder's ambient vanishes. Measured (CLOSURE-0, PlaceholderJunctionTest's line): water
  0 -> 19.0123 kg with 0 booked, N2 0.80279 mol -> 0 with 0 booked, closure 1055.3 (components) and 47.5 (energy). That is
  the red-before of every gate below: cite it, do not rerun the base.

## 2. The design (the parent's choices; each is recorded for the owner's veto)

**D1. Where.** The take stays an instant restatement of the step's start, and becomes exact: `adopt` also restates the
payers. No Newton row, no `StepEquations`/`PhaseLayout` change, no saved field, no new mode. Read: each pass builds
`graph` from `original` (PSS:606) and its equations from `graph` (PSS:619), so a vessel restated in `original` reaches the
rows, the booking and the targets by itself. `taken`'s arithmetic is not touched for a direct arrival: the hydraulics of
the take as built are the premise of every kill gate.

**D2. Who pays (the roots).** For a taken junction `j`, each arrival edge `e` (the edges `taken` already sums, share
`x_e = delivered_e / mass`) names a donor `d`:
- `d` a vessel (not a junction in `original`; a vessel standing as a junction in an `emptyingGraph` pass is still a vessel)
  or a fixed node (GENERATOR, PORT): `d` is a root with share `x_e`.
- `d` a junction taken earlier in this pass: its roots, times `x_e`.
- `d` an ordinary junction (a real buffer; its mass is pinned, it cannot pay): walk back along its inflow edges at the same
  `flows` (`|flow| >= ARRIVES`, `boundaryAllowed`), shares by `transported` rate, recursively, with a visiting set. A branch
  that finds no root gives nothing; shares are renormalised over what was found; with no root at all `j` is not taken.

**D3. What is paid.** Exactly the buffer: its moles per component and its energy field (`m h` as minted), split over the
roots by share. For an arrival from an ordinary junction the buffer's composition is its roots' drawn streams
(`PortStreams.endMoles / endMass`, or `drawnStream` where the pass drew phases, on the edge leaving each root), not the
junction's own: a junction holding another composition (a trace, an old line-up) cannot bill a root for a component the
root does not hold. Temperature and enthalpy stay the arriving stream's, as today.

**D4. Energy: the root pays the buffer's whole energy field.** Read: `PassiveStepSolver.delivered` (PSS:1502-1530) adds only a
heat side's heat to the stream; pump work is not in the arriving enthalpy. So the root pays `m h_stream` plus the heat a
heat side gave the buffer's stream. Option not taken: book that heat as a `HEAT` record at the passage (it would show the
exchanger or coil delivering heat it did not, and the runtime reads those records). Effect, to be measured by G3 and G4:
a vessel root cools by `sum m_j (h_j - h_root stream) / (M_root cp)`, once, at the first arrival.

**D5. A vessel root pays at most half of what it holds.** Scale `s <= 1`, one factor for every buffer billed to that root in
this restatement: `s = min(1, min over components c with bill_c > 0 of 0.5 n_root,c / bill_c)`. The buffers are minted at
`s x` the mint's mass on the same state. Then the root is closed at its debited amounts (D6); if that closure fails
(`ThermoHold`, `Nonconvergence`), halve `s`, at most three times; then the junctions of that root are not taken in this
pass. Never a hold, never an overdraw. A buffer below `TAKE_FLOOR` (propose a value from what you read; the parent's
start: 1 g) is not taken: an unsized junction (zero moles and energy, PN:71-75) is minted free at the next solve's entry,
so a zero buffer must never be written. A fixed root is not capped in stage 1 (a port plan's allowance is stage 2).

**D6. Restating a vessel root.** New inventory `old.with(moles - bill, energy - billEnergy, solids)`; its state by the same
closure the booking uses for every vessel (CT:686-698: `InventoryEquilibrium.close(model, state, booked, supports, workFrom,
checkpoint)` with `workFrom` the bag volume of the old state, then the wall's work `ambient * (bagVolume(new) - workFrom)`
taken out of the energy and booked as an EXCHANGE record at the vessel). Factor that block into one helper both sites call;
do not copy it. A rigid vessel gives no wall record.

**D7. The records** (sign: into the island positive, as CT:649):
- a fixed root: one `BoundaryTransfer(rootId, +moles, +energy)`, kind EXCHANGE, as its own outflow is booked;
- the placeholder's ambient: one record at the junction of `-moles, -energy` of what the placeholder held. Kind: read the
  runtime's readers of `Kind` first (pollution reads VENT and SPILL); the parent's lean is FLUSH ("a one-time flush of a
  vessel's trace or gas"). Say which and why;
- a bag root's wall work (D6).

**D8. Two baselines, one check.** The take's records describe dispatched -> adopted; `checkConservation(original, projection)`
(PSS:898) checks adopted -> end. Keep the pre-take reservoirs of every node an adopt changed, and when the solve took
anything run the check once from that pre-take graph with the take's records merged into the projection's `boundaries`,
`externalMoles` and `externalEnergy`; the `Result` (PSS:918) carries the merged lists. So the solver's own gate covers the
take. The interval already sums each step's `boundaries` (PIS:399).

**D9. All four adopt sites, one ledger per solve.** PSS:573, 808, 815, 847. `Seeded` carries the bills; `adopt` applies
them and adds to the solve's take ledger. Everything is solve-local, so a refused step's retry (PSS:2364-2372) starts from
the unadvanced graph and bills afresh: nothing is paid twice.

**D10. A rate solve bills nothing and records nothing.** Read: `coldRateSeed` (PIS:532-547) writes a rate solve's junction
states onto `node.inventory()` unchanged, so no rate solve's inventory reaches a committed graph. In `rateOnly`, `adopt`
stays as it is today.

## 3. Step 0: read before you write (no code; answers go into the report; about 30 minutes)

Stop and report to the parent at once if an answer breaks D1 to D10.
1. D8/D9/D10 against the tree: every path by which a restated node's inventory or a `Result`'s boundaries can reach a
   committed graph or an account without passing PSS:918 (rate solves, `balanceStart`'s graph at PSS:557, carried points,
   `polishRefusedPoint`).
2. `StepObservations.checkConservation` (182-220) on a merged projection: the junction term, the fixed-node skip (191).
3. Who reads `Result.externalMoles/externalEnergy` and each `Kind` in the runtime (port accounts, pollution, heaters,
   `ShaftPlan`): what a new EXCHANGE record at a generator and the ambient's record do there.
4. What a placeholder and a taken buffer hold of tags (`Inventory.tags`), solutes and solids, and what `withJunctionStates`
   does to them: the bill must leave every tag ledger exact (if a buffer takes no tags, say so with the line).
5. The CO2 loop GameTest's rig numbers (`DenseFluidGameTests` 231-260): the reservoir block's volume, the pipe bore, the
   pump, the charge (CO2, 295 K, 9 MPa), the utilities (water 365 K and 285 K, 3 bar). G4 is built from these.

## 4. Expectations, written before any run (`tmp/donor-pays/EXPECTATIONS.md`, then into the report)

- G1 line: generator pays 2 x 9.5063 = 19.013 kg by one record; the ambient's record -0.80279 mol N2; closure <= 1e-12 / 1e-10.
- G2 high point: 5 x 39.16 kg = 195.8 kg from the generator; every printed value of `LiquidHighPointTest` identical (the root
  is fixed, no state changes): top 3,177.8 Pa and 42.7997 kg/s at the rig's pump, top 3,182 Pa and 24.97 kg/s at 25 kg/s.
- G3 ring (read from CLOSURE-1's rig: 1 m3 tank, 10 kg/s from slice 0, pump started at slice 10, three fittings on 0.1 m):
  each fitting sizes at 0.05 x 997 x 7.854e-3 x 100 = 39.15 kg, 117.5 kg in all; the tank holds about 10 kg at the pump's
  start. **The donor is short by twelve times: D5 decides this gate.** Expected: `s` about 0.043, about 1.7 kg per fitting,
  tank 10 -> 5 kg; the pump primes (the fittings hold water) and runs. Write whether you expect it to prime on 1.7 kg
  buffers, and why, before the run.
- G4 CO2 loop: compute from step 0's numbers the buffers' sizes, the tank's content at the first circulation, `s`, and the
  tank's temperature change from D4 (heater side +, cooler side -). Assert that change in the gate.

## 5. Build order (a commit after each)

1. `PlaceholderTakeClosureTest` back in the tree: `D:/Minecraft/Modding/1.21/CreateChemE/.claude/worktrees/desalter-systems-review-e0b4ff/tmp/recover-fill/events-closure/`
   (`007-write-...java`, then the two `node -e` edits `009`, `010`; `MANIFEST.txt` gives the order). Its interval closure is
   the campaign's form: the dispatched graph against `result.graph()` plus boundaries and pump work, every interval alone.
2. The term: `StartSeeds` (roots and bills beside `taken`; `Seeded` carries them), `PassiveNetwork` (a package-private mint
   at a given mass), `ConservativeTransport` (the vessel-closure helper of D6), `PassiveStepSolver` (`adopt`, the take
   ledger, D8's check, the `Result`). Javadocs say what the take now books; "nothing is booked" leaves `taken`, `adopt`,
   PN:100 and the mint's javadoc.
3. Kill gates, in this order. **Each asserts three things:** placeholders exist at the mint (`inventory().placeholder()`);
   the take fired inside a checked interval, with a bill above zero that equals the buffers' moles and energy; every
   interval closes from its dispatched graph at 1e-12 (components) and 1e-10 (energy), the take's interval included.
   - **G1** the line (PlaceholderJunctionTest's rig; a fixed root).
   - **G2** the high-point line at both pumps (the rigs of `LiquidHighPointTest` and of your run 3), per-interval closure added.
   - **G3** the ring (CLOSURE-1's rig; a short vessel root; the pump primes and runs; the tank drops by exactly the bill).
   - **G4** a CO2 loop on the GameTest's numbers (tank, pump, heater tube, cooler tube, charged from a generator while it
     circulates), at least three circuits after the take, no hold.
4. Only if G1 to G4 pass: **G5** a live header (generator -> junction -> void, flowing) with a valved branch through two
   placeholders to an empty vessel; the valve opens: the generator's record equals the buffers, the header junction's buffer
   is unchanged, closure holds. **G6** a root that is emptying in the take's step (D54). **G7** a refused step's retry bills once.
5. Pinned tests, by name: `PlaceholderJunctionTest`, `LiquidHighPointTest`, `PortLineFirstOpeningTest`,
   `JunctionWaterTraceTest`, `PassiveStepSolverTest`. A reference that moves is stated with old, new and bound; a test that
   asserted the unbooked take is restated and named. The full `affected.mjs` selection is not stage 1.

Commands: `./gradlew test --tests "com.wormzjl.icheme.science.fluid.network.<Class>" --max-workers 4` (several `--tests`
after the one task); `compileTestJava` first after the term.

## 6. The stop rule (the owner's)

**If a kill gate (G1 to G4) holds or cannot close, stop.** Commit the state, report the mechanism in numbers (expected,
what the code did, where), and add no rule to get past it. One fix of a plain defect in your own new code is allowed;
a second failure of the same gate is a stop. Do not touch `taken`'s arithmetic, the hand-over, the mint's rule or any gate's
bound to pass.

## 7. Report (`DONOR_PAYS_REVIEW.md`, committed; the same text as your final message)

Physics order. Step 0's answers (read, file:line). The expectations beside the measured values, per gate. What moved, with
old, new and bound. The choices D3, D4, D5 (value of `TAKE_FLOOR`) and D7's kind as options with the one taken. The diff's
size by file. **State plainly that neither the CO2 loop GameTest nor coking seed 431 is certified by this stage, and that
the port line (K2: V-101's port account, `DesalterCut.java:339-342`) is not built.** Then the gaps you see. Then stop.

Cadence: no progress messages. The parent hears from you only on a decision required (at once, with options), on a timed
update at most every 50 minutes if you are still working (a few lines), and at the end.
