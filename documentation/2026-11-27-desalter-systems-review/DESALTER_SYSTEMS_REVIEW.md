# Desalter systems: review of the three attempts, and a proposal

Batch `2026-11-27-desalter-systems-review`, branch `claude/desalter-systems-review-e0b4ff` (cut from `main` `95484a59b`),
2026-11-27. Owner: "Review the work done on `claude/worldgen-desalter-systems-0181c5` ... code issue, improper structural
design, or flowsheet issue (compare with real plants), or all combined. I want a functional desalter ... some sort of
fluid island segregation is inevitable, study and propose ... what's the best for the future."

Labels: **read** = I read it in the code or the code guide; **branch** = measured or read by the branches' own sessions,
taken from their records, not repeated here; **computed** = arithmetic on those; **candidate** = not checked. No Gradle
run, no world run and no delegation was made for this review.

## Summary

1. **Verdict: all three combined. My reading is that the root is structural** (read in the code, not shown by a
   run: `main` has the same structure and passes, section 2). The flowsheet and the start procedure put the first
   flow under conditions `main` never meets; the code defects were real but incidental; the working method (one
   world run, one new rule) kept the structure out of view.
2. **The desalter is not what blocks.** It was built three ways. In two of them (the island cut and the unit) V-101
   holds its set with no hold of its own (branch). The owner's "worst case", an equipment on correlations outside the
   island solve, exists as the unit form and passes its seven gates (branch). The plant still does not run.
3. **What blocks is one line**: V-101's oil outlet, through H-101's fired coils, to the column's feed valve. In the
   unit form it is an island of 17 nodes with no desalter in it, and no step of any size converges on its first opening
   (branch: 20 attempts, 30 779 flashes, 19.3 s). So segregation alone does not solve it: each cut makes one more line
   of this kind.
4. **Structure** (section 3.1): a line holds no inventory and a junction's pressure is algebraic (read), so a line
   "starting empty" has no physical state and is filled with placeholder gas; a unit's boundary is a mass-flow target
   at every nozzle (read), so a line between two units is regulated from both ends; and the column's blueprint puts
   its feed valve at the nozzle (read), so a furnace always stands between regulators, on the hot two-phase side.
5. **Flowsheet** (section 3.2): against a real crude unit the plant has a fired startup heater ahead of the desalter,
   burners at design fire into still coils for the whole fill (120 MW a cabin for about 6 000 ticks, branch), a start
   from empty with no vent, and no single place that sets the throughput. The pressure profile itself is realistic.
6. **A functional desalter** (section 4): keep the unit form. It is a holdup with an interface level and a pressure
   set, computed outside the Newton, so it is close to both of the owner's wishes. Its limits: the pressure is stated,
   not solved; a dead end parks 14 to 24 t in its accounts against 0.16 t physically (branch, computed).
7. **Island segregation** (section 5): yes, but cut where there is real holdup and a law of its own (units), not at
   exchangers or coils. Heat equipment is separated thermally: its heat leaves the hydraulic unknowns.
8. **Proposal** (section 6): (1) the 17-node line is replayed with four toggles, once each, to rank
   its causes; (2) a port-line contract: one flow setter per line, chosen at dispatch, and no line contents; (3) a
   burner permissive and a simpler test-world start; (4) a boundary-unit kit, so a reactor, a membrane or an absorber
   is a law and a table, not another 1 000 lines of accounts and fences; (5) only if (1) shows the island solver cannot
   do a port line: a marching solve for port lines.
9. **Base for future work**: `claude/desalter-unit-build-fe47a8` (`328a228a5`). It holds the other two attempts and
   the liquid-high-point work. Section 7 sorts every rule the batch built into keep, hold and superseded.
10. **Not decided by any run**: which of the line's seed, the oil port's stated temperature, the fired coils and
    the two regulators makes island 1587 fail. Step (1) decides it, and it may show that a small fix at the port is
    enough for a functional desalter.
11. **Owner decisions** of 2026-11-27 on options O1 to O9, and what they change in the steps: section 10.
12. **Step 1 ran** (section 11, measured): the port temperature changes no input; each of the other three changes
    alone lets the held tick and 50 more commit. The hold needs the placeholder line, the fired coils and the
    regulating feed valve together. The island solver does this line, so the marching solve (O7) is not needed for it.
13. **The base traced** (section 12, measured): the control reproduces the hold to the digit. The pass loop starts
    the oil valve regulating into a line still shut at the feed valve; the failure rule then opens the oil valve,
    not the feed valve; with both open the line runs at 728 kg/s and the coils take 5 times their duty; the way back
    fails. The fix's stage is O3's: the line's flow setter chosen at dispatch, the other valve open from the start.
14. **The plan and its step 0** (sections 13 and 13.1, measured): with the feed valve started open by the series
    rule the held tick commits in 2 passes, with the coils fired or unfired. Refired after the first flow, the
    radiant outlets are at 636 and 633 K after 49 slices and still rising: each junction's mixing buffer, 580 kg,
    lags its 42 kg/s stream by 13.7 s. The burner change alone also commits, by the long path, which sizes the
    buffers on liquid oil (4.6 t, 109 s, computed). A junction's buffer follows the phase its line first saw: an
    item of its own.
    All of it on the unit branch's solver, with (v1)'s re-layout in the tree: expected on the new branch (13.2).

## 1. What was reviewed

| Branch (tip) | Form | Ahead of `main` | Holds |
|---|---|---|---|
| `claude/worldgen-desalter-systems-0181c5` (`8bfaa86a1`) | V-101 a vessel in the crude train's island, built-in pressure and interface valves (D0 to D7) | 95 commits | runs 7 to 59 |
| `claude/liquid-high-point-28489d` (`1def6e04b`) | the same form; solver work for the first fill ((c1), (z4), (t1), (b0), (t2), (x1c)) | 127 | world runs to 6, replays to 25 |
| `claude/desalter-island-cut-c1e978` (`fea8a7fe7`) | form (b): V-101 alone in an island between four cut nozzles | 104 | 1 world run |
| `claude/desalter-unit-build-fe47a8` (`328a228a5`) | form (a): V-101 a unit with a cycle, in no island | 165 | 2 world runs |

- `desalter-unit-build` contains the other three but for two document commits of the fired-heater plan (`95f828686`,
  `8bfaa86a1`) and the liquid-high-point branch's last record commit (`1def6e04b`) (read: `git log`).
- Size against `main` (read: `git diff --shortstat main...claude/desalter-unit-build-fe47a8`): 156 files, +15 221 and
  −1 484 lines. Documents +7 382 in 27 files. `src/main` +4 660 and −870 in 71 files, of which the step solver's
  package +1 088 and −88 in 14 files.
- About 68 world runs and 25 replays by the records' numbering.
- `ColumnTestWorldReviewWorld` passes on `main` `95484a59b`, without the desalter (branch:
  `TEST_WORLD_DESALTER_REVIEW.md`, "Runs").

## 2. The three forms side by side

| | In the island (runs 54 to 59; high-point run 6) | Island cut (b) | Unit (a), world run 2 |
|---|---|---|---|
| V-101 | Fills, its gas dissolves, reaches 1421 kPa. Run 54: regulates at 1421.0 kPa, 162.1 kg/s reach the tower at 637.5 K for 340 ticks | 1421.0 kPa from t ≈ 6000, no hold of its own; keeps 7.43 m³ of gas (C4) | No gas from the first gram, 1421.0 kPa throughout, 393.7 K; gates 7 of 7, closure 1e-15 |
| Where it stops | Island 1577, the whole crude train, when V-101 crosses its set and its oil valve first opens onto the line to the column. Run 6: held at 5105 on round deadlines; its replay commits in 20 s, not in the 3 s budget | No hold on the oil line. The oil port gave about 6.5 t, then 0; the column's start solve refused; 39.4 t parked in the accounts (C1) | Island 1587, the oil line alone: port, valve, H-101's coils, feed valve, port; 17 nodes, 20 compounds. Held from 6388. Replay: 20 attempts from 0.2 s down to 3.8e-7 s, all rejected |
| What the line held | Nitrogen alone in every junction from the oil valve to the feed valve (40.89 mol, 101.3 kPa, 298 K) | Placeholder nitrogen (candidate: it took the 6.5 t by packing) | The port's seed: 16.11 kg of nitrogen a junction at 1421.02 kPa and 298.15 K; 250 kPa at the column's end |
| H-101 | 120 MW a cabin with no coil flow | the same | the same |
| Column fed | For 340 ticks in run 54 only | No | No |

All values: branch (`README.md` of batch `2026-11-24-test-world-desalter`, `DESALTER_ISLAND_CUT_REVIEW.md`,
`DESALTER_UNIT_REVIEW.md` sections 6a and 6b, `LIQUID_HIGH_POINT_REVIEW.md` section 16, all at
`claude/desalter-unit-build-fe47a8@328a228a5`).

The control: `main` `95484a59b`, no desalter, passes the review world (branch). Its crude goes P-101 → the
pumparound coolers → E-101 → H-101 → the feed valve → T-101 (read: `CrudeUnitPlant.sizing` on `main`). So the same
coils and the same feed valve take a first flow there, with the same placeholder lines (S1) and the same feed valve
plan (S2). What differs on that stretch (read and branch):

| | `main` | Unit form, world run 2 |
|---|---|---|
| The line's source | P-101 on its law at the speed its drive sets; the drive holds the flow slice by slice (read: `holdCharge`, `ShaftTrain.Mode.REGULATE_FLOW`) | A generator port restated each slice at its account's enthalpy, its temperature guess the seed's 298.15 K |
| The line's seed | Not read on `main` (candidate: the mint's own, as the branch found before layer 3's fix) | 1421.02 kPa in every junction, 250 kPa at the column's end |
| Fire before the first flow | About 200 ticks: the column starts `HOT_TICKS` after the opening | About 6 000 ticks at 120 MW a cabin |
| The arriving crude | 298 K from storage | 393.6 K from V-101 |
| Regulators inside a solve | The feed valve | The oil port's valve (83.55 kg/s) and the feed valve (318.85 kg/s) |

Read across the rows:

- The structure of section 3.1 does not fail by itself: `main` runs on it. It fails under the conditions of the
  right-hand column, and no run has separated them.
- The vessel was solved twice ((b), (a)). The column was never fed in either.
- The stretch that fails is the same in the first and the third form: the first liquid through the line from V-101's
  outlet through H-101 to the feed valve. In (b) the column's start was refused first (the defect later traced as
  (r1)), so that line was not tested.
- In form (a) the failing island holds no desalter, no pump and no exchanger. It is a source, a valve, two fired
  cabins, a valve and a sink.

## 3. Diagnosis

### 3.1 Structural (the root)

**S1. A line holds nothing, and a junction's pressure is algebraic.**

- Read (`PhaseLayout.junctionRows` on `main`): a junction's rows are its mixing rows, a continuity row
  `net mass flow = 0`, an enthalpy row and a normalization. No row holds an accumulation of mass, so no row moves the
  pressure in time. An isolated junction "keeps the pressure it had" by a special row.
- Read (`PassiveStepSolver.HOLDUP_TAU`, `PassiveNetwork.sizeJunctionHoldups`, decision D46): a junction's buffer is a
  mixing relaxation, 0.05 s (times the time factor) of its line's cap flow, "not inventory". The 16.11 kg a junction
  of island 1587 holds is 0.2 s of nitrogen at 100 m/s in a 0.25 m bore (computed: 0.2 × 16.06 kg/m³ × 0.050 m² × 100).
- Expected (physics): a line that starts empty takes its own volume of liquid, then passes it on; the gas it held goes
  ahead of the front or out of a vent.
- What the model has instead: no volume to fill. "Empty" is a placeholder gas in each buffer, and the first flow is a
  run of phase changes, junction by junction, each an active-set change of the island's one Newton. The 400 Pa hull
  floor, (z1), (z4), (c1), (t2), (x1c) and island 1587 are all a first flow into such a line (my reading of the
  branch's records; the branch does not state it as one class).

**S2. A unit's boundary is a mass-flow target at every nozzle.**

- Read (`column-run.md`, "Plans"): a column's inlet valve takes `rate × gain × molar mass`, the gain from 0 to 2 on its
  account's level; an outlet's valve takes its account's production, capped.
- Read (`DesalterCut.plan` at `328a228a5`): the unit's crude inlet is a void behind a valve at `feedSet × room`; its
  oil outlet is a generator behind a valve at `outletRate`.
- Read (`ColumnBlueprint`, the link `feed`): the feed valve is a required slot at the column's nozzle. H-101 is
  upstream of it. So the column's regulator works on the furnace's outlet, two-phase at 638 K, and the coils stand
  between two regulators whenever another unit feeds the column.
- On `main` the line has one regulator inside a solve, the feed valve: the charge pump is on its law, and its
  drive's flow loop acts on the speed between slices (read: `ShaftTrain.Mode`'s Javadoc; not traced further).
  Between two units both ends state a flow inside the solve. The rule "Lower target wins" then picks one, as an
  active set.
- Island 1587 at its held slice (branch): 83.55 kg/s planned at the oil port, 318.85 kg/s at the feed valve.

**S3. One Newton carries everything, and its only failure mode is a hold.**

- Read (`fluid-step.md`): the unknowns are every node's amounts, phase splits, temperature and pressure and every
  connection's law flow. The active set is a mode per connection, a closure, a phase set per node, port segments and
  static column ends; one change a pass, at most 512 passes, inside step halving.
- Read (`runtime-engine.md`): an island that does not commit inside the 3 s wall budget is HELD, and a held island's
  time is dropped at the next event.
- Read (`fluid-step.md`, "Sides' booked heat"): a fired coil's heat is inside that Newton, a set-point law linear in
  the flow with its firing share planned from the step's start flow. In a step that starts still and ends flowing the
  coil takes 1.1 to 2.6 times its duty (branch, heater plan F3).
- The cost is the number of passes and flashes, not the island's size: 17 nodes took 202 passes and 30 779 flashes with
  no result (branch).

**S4. A rigid liquid-full vessel inside the Newton has no slack.**

- Branch (`DESALTER_HOLD_TRACE.md`): at V-101's crossing the Jacobian has a rank deficit of exactly 1; the pressure
  valve's set row states V-101's pressure a second time. Fixed by a rule on the failure path (O11).
- Read (`ControlConstraints.junctionBasis`): the series rule builds its flows from junction balances only. A rigid
  full vessel passes its inflow on as a junction does, but two regulators on its two sides are not seen as one flow.
  Whether a hold came from this is a candidate.
- Physically 0.16 t of liquid compression is all the slack a full V-101 has (branch, computed).

### 3.2 Flowsheet and operation, against a real crude unit

The plant as built (read: `CrudeUnitPlant.sizing` at `328a228a5`): crude at 25 °C and 1.5 bar → P-101 (16 bar) → the
crude sides of pumparound coolers 1 and 2 → H-102, a fired heater set to 130 °C → V-101 (its own crude and wash
inlets, wash from P-102, brine to a void) → pumparound cooler 3 → E-101 (the residue exchanger's tubes) → H-101 (two
cabins, radiant drop 5.1 bar, convection 2.5 bar) → the feed valve → T-101 at 2.5 bar.

A real crude unit (general practice, section 9): tank → charge pump → cold exchanger train → wash water and a mix
valve → desalter, liquid-full, 110 to 150 °C, its interface level on the brine valve → often a booster pump → hot
exchanger train → a flow control valve on each furnace pass, in liquid → furnace → a transfer line with no valve →
the column's flash zone.

| # | Item | Real plant | Test plant | Class |
|---|---|---|---|---|
| R1 | Where the throughput is set | One place, the furnace pass valves or the charge valve, upstream of the furnace, in liquid. Every other loop in the train holds a pressure or a level | Over the batch: P-101's drive on flow, then V-101's crude valve (D7), then the unit's `room`; the column's inlet demand always | Structural (S2) and flowsheet |
| R2 | A valve after the furnace | None | The column's feed valve, required by the blueprint (read) | Structural |
| R3 | Burners and pass flow | A low-pass-flow trip; burners are lit on proven flow | H-101 fires 120 MW a cabin into still coils for the whole fill, and the heat enters no balance (branch, heater plan F6, F7). No permissive in the plant (read: no such word in `CrudeUnitPlant`) | Engine law (owner rule of 2026-11-17) and start order |
| R4 | Heat for the desalter | The cold train. Before the column is hot the desalter runs cold or is bypassed | H-102, a 37 MW fired heater ahead of V-101, idle in the steady run (owner choice 7) | Flowsheet |
| R5 | The first fill | Cold circulation: lines and vessels are filled and vented before any fire | From empty at the crude's opening, with no gas to vent (owner, 2026-11-25) and no vent or relief in the plant (read) | Operation |
| R6 | Pressure profile | Desalter at 8 to 15 bar; the let-down in the hot train and the furnace passes | 14.2 bar at V-101; 7.6 bar in H-101's coils at design, the rest in the exchangers and the feed valve (computed from the sheet's drops) | Realistic |
| R7 | Desalter controls | Interface level on the brine; pressure by back-pressure or floating on the train | Both built in, ideal in the unit form | Realistic |

- R4 put a fired heater into V-101's feed line. Findings (i2), (h1), (h3), (e1), (k2) and (r4) are on it (branch).
- R5 costs 6 300 to 6 500 ticks of fill before the event under test in every world run (branch: fill at 6308 and 6504).
- The start grew from `main`'s VALVES, SETTLE, DRIVE, FUEL, WARM, FIRST_SOLVE to VALVES, SETTLE, DRIVE, FUEL, FILL,
  WARM, FED (read: `ColumnTestWorld.Start.Step` on both), each new wait placed round a solver limit.

### 3.3 Code defects (real, incidental)

Each was a defect whatever the plant, found because this plant reached it (all branch):

- A pure fluid's equal-fugacity search stepped below 0 K (F6 layer 1).
- A certificate kept its slice input and added it twice (layer 2); a certified desalter can heat on energy its store
  never gave (F7, open).
- The mint put undriven sections on the balance's hull floor, 400 Pa (layer 3).
- A heat side's outlet run was booked on the wrong junction when it ended at a built-in valve (e1).
- The column's save pruned the level a lagging island still had to read (n1).
- The column's start solved its design feed on an island list that lacked its compounds, and dropped them without a
  word (r1, F).
- A port valve kept a target above its account (o1).
- Fired heater findings F1 and F2 (a coil that cools; firing 1 whatever the limit), planned, not built.
- A JDK C2 crash compiling `Stills::arrive` stops test runs (open).

None of them is why the plant does not run now.

### 3.4 The method

- The only test of the whole was the review world: 1 512 devices, about 6 500 ticks before the event, seven review
  batches on one server, a 3 s budget that load can break.
- Each run was traced to one cause and answered with one rule. Section 7 counts 12 such rules, in the step solver,
  the runtime and the column. `rules/physics.md` asks for the opposite: a fix in its stage that removes special cases.
- There was no test between a unit case and the world until island 1587, which is small, saved and replayable.

### 3.5 What is not decided

Island 1587's failed passes were not traced (branch: "the replay counted the attempts, not the passes"). Four
candidates, the differences from `main` in section 2, none ranked by a run:

1. The seed: nitrogen at 1421 kPa and 298 K in every junction, against 250 kPa at the far end (S1).
2. The oil port's state: solved at the account's enthalpy from the seed's 298.15 K guess, 95 K under the oil's (the
   unit review's candidate (1)). The cheapest to fix: a few lines in `DesalterCut.give`.
3. The fired coils: design fire for about 6 000 ticks, set-point heat inside the Newton, on a first flow (S3).
4. The two regulators: 83.55 kg/s against 318.85 kg/s on one line with no capacity (S2).

If 1 or 2 decides it, the desalter runs after a fix at the port, and the structural steps are an improvement, not a
condition.

The experiment that decides: section 6.4, step 1.

## 4. A functional desalter

| | A. Unit on its cycle (form (a), built) | B. Vessel in the island with real valves (D1, D2, built, then deleted in (a)'s step 7) |
|---|---|---|
| What it is | Contents (about 160 t), an interface held by `InventoryControl`, the pressure at its set, settling and salt by `Separation` and `Desalting`, priced by a table job; four nozzles with accounts | A rigid reservoir node; the oil valve regulates the pressure and the brine valve the interface inside the island's solve |
| Evidence | Gates 7 of 7; closure 1e-15; salt removal 0.929; a step of the feed reaches the oil line in 232 ticks; no hold of its own in two world runs (branch) | Reached its set and regulated in run 54; before that the O11 singularity; its island was the whole crude train (branch) |
| The owner's wish 1, a reservoir with level and pressure control | The level is a state and is controlled. The pressure is a statement: P = set from the first gram | Both are states |
| The owner's wish 2, robust | Yes: no row of it is in a Newton | No: S4, and every hold of the train stops it |
| Limits | No dead-head rise, no relief. A dead end parks 14 to 24 t in its accounts against 0.16 t physically (computed). A step in composition lags 956 s, as a mixed vessel does | The rules of S4 for every later liquid-full unit |

Recommended: **A**. It is also the form a column, a still and a converter already have, so it is the form a reactor, a
membrane or an absorber will take. The owner's option B stays possible later for a plain surge drum with a gas cap,
which the island solver handles on `main`.

What A still needs to be functional in a plant: the line to the next unit (section 6), not more work on the unit.

## 5. Island segregation: study

The owner's reading: heat equipment is too complex for one island, so some segregation is inevitable.

What the records support:

- For it: in forms (b) and (a) V-101 no longer holds, and a hold on one line no longer stops the train (branch: the
  crude and wash port lines "held briefly at 6403 and committed again").
- Against it as a full answer: island 1587. The smallest island of the plant, cut on both sides, is the one that does
  not solve.
- On heat: with H-101 unfired the tick at 5101 still did not commit (replay 20), so the coils' heat is not the sole
  cause; fired, the expected mode set never converged, and unfired it did in 11 of 13 passes (replay 22). Heat makes
  the first flow harder; it is not the root (branch).

Where to cut, and where not:

| Cut | Verdict | Reason |
|---|---|---|
| The two sides of an exchanger in two islands, coupled by the heat in transit (`ExchangerCoupling`) | Exists; keep | Each side's fluid is its own network |
| At a unit with real holdup and its own law: column, still, desalter, later reactor, absorber, membrane | Exists for four kinds with accounts: `ColumnOperation`, `Stills`, `Converters`, `DesalterCut` (read: they implement `IslandCoordinator.Ports`; `Ejectors` and `Separators` use the hook for plans only); make it the rule | The holdup is real, so the account is physics, and a cycle's lag is small against its residence time (V-101: 20 s against 956 s) |
| At an exchanger's passage or a coil, as a unit with accounts | Do not | It has no holdup. Each cut parks a cycle's flow (159 kg/s × 20 s = 3.2 t, computed) and delays a pressure change by a cycle; this train has seven such items |
| Inside a line: hydraulics apart from heat and phase | Proposed (section 6.2) | This is the segregation heat equipment needs: thermal, not geographic |

Dynamic process simulators partition the same way: a pressure and flow network solved together, with composition
and energy advanced per holdup and less often (section 9). This engine's units and accounts are already that
partition's holdups. Its lines are not yet its resistances: they still carry phase and energy unknowns and a
placeholder content.

## 6. Proposal

### 6.1 Rules

1. Process equipment with a law of its own is a unit on a cycle. It holds the inventory. Plain tanks and drums with a
   gas cap stay island nodes.
2. A line between two boundary nodes holds no contents (D46, kept) and no placeholder. What leaves it is what its
   upstream end offers.
3. A line has one flow setter, chosen at dispatch from the two ends' plans, not by an active set inside the solve.
4. A fired coil takes heat only on flow.
5. Each new structure rule deletes the special cases it replaces (section 7, "hold").

### 6.2 The port-line contract

For an island whose boundaries are unit ports, pumps' supplies and voids:

- An outlet port offers a stream (composition, enthalpy per mole) at its unit's pressure and temperature, and a rate
  its account can give. Today its state is restated at the port node's seed temperature, 298.15 K, 95 K under the
  oil's (branch, candidate (s2)).
- An inlet port is its unit's pressure and a demand.
- The coordinator plans the pair together: flow = the least of the offer, the demand and what the line passes wide
  open. The valve at the other end stands open for the slice. "Lower target wins" leaves the pass loop for these
  lines.
- The line's junctions are built on the offered stream at the first slice with a flow. This is one rule at the
  build, in place of the ambient guess and of (z4)'s adoption in the pass loop. Conservation stays exact as it is
  for a buffer today (D46): the rule states where the buffer's mass is booked when it is sized and replaced, and its
  gate closes moles and energy over the first opening.
- Later, as an owner option: a line's own volume as a booked delay (a line pack), if a fill time should be seen.

### 6.3 If the island solver cannot do a port line (decided by step 1)

A marching solve for port lines that are a chain, with parallel groups (H-101's two cabins):

- One unknown a branch, the mass flow. March from the source: each element's drop from the same `Pipe.pressureDrop`
  and valve kernels, each heat from the same `HeatLaw` kernels, one PH flash an element.
- The end pressure should fall as the flow rises, so a bracketed root finds the flow (candidate: a duty-limited
  coil or the velocity cap could break the monotony; a gate must show it). No active set, no phase layout, no seed.
- Cost for island 1587: about 17 elements × 40 trials, some 700 flashes (computed), against 30 779 with no result.
- It is a second solve strategy, not a second set of laws: the kernels are shared. It is still a risk of a twin, so it
  waits for step 1's evidence and the owner's word.
- Branched networks, tank farms and utility headers stay on the island solver, where `main`'s gates pass.

The same split, hydraulics first and heat and phase in a downstream sweep, is the long-term direction for every
island. It is a rewrite of `PassiveStepSolver` and `StepEquations` (4 700 lines) and moves every reference. Not
proposed now.

### 6.4 Steps

1. **Island 1587, ranked.** First on its saved checkpoint at 6388 (the unit branch's replay,
   `tmp/desalter-unit-build/world-run-2/` in that worktree), because a rebuilt case failed to reproduce a hold once
   before (O11). Four variants, each replayed once, alone: (a) the junctions built on the offered oil in place of
   the seed; (b) the oil port stated at V-101's temperature; (c) H-101 at limit 0; (d) the feed valve open with no
   target. Done: a table of commit or hold with the solver's counters for the base and each variant. Then the same
   line as a unit case built by `PlantBuilder`, shown to hold as the checkpoint does; it becomes a gate in
   `holdGates` once it passes. The table ranks section 3.5 and chooses between a port fix alone, 6.2, and 6.2 with
   6.3.
2. **The port-line contract** (6.2) on the desalter's oil and brine lines and the column's feed line. Done: the gate
   of step 1 commits its first opening inside the 3 s budget and runs to the design flow; (z4)'s adoption and the
   port seed are deleted for these lines.
3. **The burner permissive** (heater plan H2) and the plain fixes F1 and F2. Done: a still coil burns no fuel, and
   the fired heat closes on the coil, the flue and the stack.
4. **The test world**: no H-102 (option F-a), a plant charged with crude at rest (option F-d), the start back to
   `main`'s steps plus one wait for the feed. Done: `ColumnTestWorldReviewWorld` passes; one run.
5. **The boundary-unit kit**, extracted from `DesalterCut` and `DesalterOperation` (1 008 lines, the newest and
   smallest pair): accounts and their logs, the fence and waits, the cycle grid, the table job and its apply tick,
   wakes, growth of the island's list, the save, the view's contents. The next unit is written on it; the column and
   the still move to it only when they are next changed. Done: the desalter on the kit with every reference exact.
6. Merge preparation for the desalter batch, when the owner says so.

Steps 1 to 4 are one batch, in this order. Step 5 is its own batch and may run beside steps 3 and 4.

## 7. Salvage: every rule the batch built

Sorted by reading the records. Whether each "keep" stands alone on `main` without the rest is a candidate until its
diff is checked.

**Keep: a defect whatever the plant, with its gate.**

| Item | Commit | Gate |
|---|---|---|
| Equal-fugacity search halves toward 0 K (layer 1) | `fb053675c` | `WetSteamPhTest` |
| A certificate holds the resolved interval (layer 2) | `fb053675c` | `DesalterFieldWorldTest`'s certified replay, retired with the in-island path; the unit's gate 6 stands in (branch) |
| The mint: an undriven junction set rests at its lowest receiver's pressure (layer 3) | `9434976ef`, `7060d0739`, `b7d2cfbd9`, `cc13c7f49` | `UndrivenPocketMintTest`, `ConvertersTest` |
| (e1) every run end booked on its device's own junction | `6e95aa8df` | `HeatSideTopologyTest` |
| (n1) a column keeps each port's log back to its island's committed tick | `cacfe8f73` | `aHeldInletIslandStillReadsTheLevelOfItsSliceStart` |
| F, (r3) a start refuses a feed island short of the design's compounds, and is asked again | `9e1b25815` | `ColumnRunTest` (two cases) |
| (o1) no standing target above the account; every clamp counted | `9fa7d8ca1`, `66a7fd145` | the unit's and the column's closure cases |
| The start's feed check refuses a held island's last reading | `4f2d18b85` | the review world |

**Keep: the desalter as a feature.** D0 (the operating pressure on the shape), D3 (the screen), D5 and D6 (the valve
models and glands), D7 (two inlets and the static mixer body), the rebuilt sample and its re-pinned gates, and the
unit: `DesalterTable`, `DesalterOperation`, `DesalterCut`, `DesalterUnit`, `DesalterFacts`, `Separation.layer`,
`Desalting.land`.

**Hold: a rule for the first-fill event. Decide after step 2; each one that step 2 makes unnecessary is deleted.**

| Rule | Commit | Where |
|---|---|---|
| (g1) a recompiled island carries what it keeps | `f4b3e01c8` | runtime |
| (u1) a set-point edit is the same lines | `167b0cb9f` | step |
| (v1) Group L again after a device change; a closure lays out nothing | `167b0cb9f`, `3784e11ea` | step |
| (z1) the re-layout's estimate spreads past a header | `3639e602f` | `StartSeeds` |
| (z4) a placeholder takes what first reaches it; state format 56 | high-point branch | topology, codec |
| (c1), (A2) a junction's flash at a liquid high point | high-point branch | `InventoryEquilibrium` |
| (t1) an opening flow valve starts the movers its closure sealed | `e2e706c78` | `DeviceModes` |
| (b0) a flow valve set to no flow starts shut | `e2387cc58` | step |
| (t2) a regulated pass starts at the balance's pressures | `5997f2891` | step |
| (x1c) a choked line starts at the law flow of its last flow | `a008a8ea6` | `StepEquations` |
| O11 a pressure valve regulating into a dead end stands open | `1cca51589` | `DeviceModes` |
| (r2) the feed inlet demands before the first table | `9e1b25815` | `ColumnOperation` |

**Superseded.** The in-island controls `DesalterInterface` and `DesalterLevels` (deleted by the unit's step 7); the
island cut's island D and stubs (deleted by the unit); the rig's brine valve and its BRINE, CHARGE and (s1) steps; the
start's warm wait if H-102 goes.

**Probes to remove before any merge** (branch): the `CLAMPED` log lines and the nozzle streams on the test world's
desalter line.

## 8. Owner options

| # | Decision | Options | Recommended |
|---|---|---|---|
| O1 | The desalter's form | (A) the unit, as built; (B) back to the in-island vessel with real valves | A |
| O2 | The first step | (a) step 1, island 1587's checkpoint with its four variants; (b) trace island 1587's passes as the unit review's (s1); (c) another world run | (a): it ranks four causes at once and leaves a gate |
| O3 | The port-line contract (6.2) | (a) build it after step 1; (b) keep "Lower target wins" and the placeholders, and fix the event in the solver | (a) |
| O4 | F-a, the startup heater H-102 | (a) remove it, and the wash stays shut until V-101 is warm, as in a real unit: cold, the wash leaves with the oil (run 55 at 299 K: N = 0.011, 98.9 % of the wash carried into the oil; that wet feed dropped the column's feed target in run 54; branch). Until then the crude passes unwashed, no salt removed against 93 %, with a COLD notice; (b) keep it. Not offered: no heater with the wash running cold, which sends the water to H-101 and the tower | (a), as a pair: no heater, and a warm permissive on the wash |
| O5 | F-d, the test world's first state | (a) built charged with crude at rest, as a plant after cold circulation; an exception to D54 for this build only; saves about 6 400 ticks a run; (b) from empty | (a) |
| O6 | The burner permissive (heater plan H2) | (a) fire follows the pass flow below a least flow; (b) the still-tubes rule of 2026-11-17 stays | (a) |
| O7 | The marching solve (6.3) | Decided after step 1's table, not now | wait |
| O8 | The boundary-unit kit (step 5) | (a) its own batch after step 2; (b) with the first new unit; (c) not now | (a) |
| O9 | The four branches | (a) continue on `desalter-unit-build`; bring the two heater-plan commits and `1def6e04b` to it; mark the other three superseded by it; (b) a new branch from `main` with the "keep" rows only | (a) now; (b)'s pruning happens at merge preparation through the "hold" table |

## 9. Sources, and what was not checked

- Refinery practice in section 3.2 is general practice, named from memory and not read in this session: crude
  distillation and desalting as in Gary, Handwerk and Kaiser, *Petroleum Refining: Technology and Economics*, and
  Jones and Pujadó, *Handbook of Petroleum Processing*; the low-pass-flow trip as in API RP 556. The partition of
  section 5 is that of the Aspen HYSYS Dynamics pressure-flow solver, from memory. If the owner wants any of these as
  a cited basis, they are read first.
- Not checked by me: every "branch" value; the duplication between the six `Ports` implementers (their headers and
  the guide were read, no line count of shared code was made); the cost figure of 6.3; whether each "keep" row applies
  to `main` alone.
- The ranking of section 3.5 is open by design.
- Not examined: closed loops of units (an absorber and its stripper, a reactor's recycle). With an account at each
  unit and each line's flow the least of offer and demand, a closed loop needs one inventory left free; the contract
  of 6.2 does not yet say which. An open item for the kit's plan (step 5).

## 10. Owner decisions (2026-11-27)

Given in the session after the review, option by option:

| # | Decision | Against the recommendation |
|---|---|---|
| O1 | (A) the unit on its cycle | as recommended |
| O2 | (a) island 1587's checkpoint with its four variants | as recommended |
| O3 | (a) the port-line contract, built after step 1 | as recommended |
| O4 | (b) keep H-102 | not (a) |
| O5 | (b) the test world starts from empty | not (a) |
| O6 | (a) fire follows the pass flow | as recommended; it revises the still-tubes rule of 2026-11-17 |
| O7 | waits for step 1's table | as recommended |
| O8 | (b) the boundary-unit kit with the first new unit | not (a) |
| O9 | (b) a new branch from `main` | not (a) |

What the decisions change in section 6.4:

- **Step 1** is unchanged. It is a measurement on `claude/desalter-unit-build-fe47a8`'s saved checkpoint, so it runs
  in a scratch worktree of that branch and commits nothing there. Its table is recorded in this batch.
- **O9 (b)**: the work moves to a new branch from `main`, in this order:
  1. the "keep" rows of section 7, each first shown to stand alone on `main` with its own gate (their independence
     is a candidate today);
  2. the desalter as a feature and the unit (O1), without the 12 "hold" rules;
  3. the port-line contract (O3) on the unit's and the column's port lines. The unit's port nodes rely on (z4)
     today (the unit plan's step 5), and (z4) is a "hold" rule, so 2 and 3 land together or the unit's port gates
     wait for 3;
  4. the burner permissive (O6) with the heater plan's F1 and F2;
  5. the test world as it is (O4, O5) and its one world run.

  A "hold" rule comes over only where step 1's table or a gate on the new branch shows it is needed, each as its own
  decision. The four old branches are then superseded; bringing their documents to `main` is a documentation-only
  merge, the owner's call.
- **O4 (b) and O5 (b)**: the start keeps its FILL and WARM steps, and every world run keeps about 6 400 ticks of
  fill before V-101's oil outlet first opens (branch: 6308 and 6504). The wash runs from the start on a crude that
  H-102 heats (run 57: 403.15 K at 19.49 MW, branch), so the cold-wash case of O4 (a) does not arise while H-102
  fires.
- **O6 (a) with O5 (b)**: H-101 no longer fires through the fill, so candidate 3 of section 3.5 loses its 6 000
  ticks of fire before the first flow. Step 1's variant (c) measures the same condition on the checkpoint.
- **O8 (b)**: step 5 leaves this batch. Its open item, closed loops of units (section 9), goes with it to the first
  new unit's plan.

## 11. Step 1: island 1587 replayed (2026-11-27)

Owner: "Approve step 1". A sub-thread (Opus high) in the scratch worktree `claude/island-1587-replay-scratch-fe08fc`
at `328a228a5`; nothing committed there. Its report, scratch test (`Island1587ReplayScratchTest`) and outputs are in
that worktree's `tmp/island-1587-replay/`. Labels below: measured = by the sub-thread's runs; the parent checked the
counters, the result lines, the follow counts and the last tick's values against the test outputs, and that the
scratch worktree has no tracked change.

Three replays, one each, on the saved checkpoint at committed tick 6388, with the base's settings (one tick, a 20 s
budget, no exchanger reads). The base is the stored result of world run 2 and was not run again.

Expected (computed from the model's PH reads): 83.547 kg/s of oil leaves V-101's port at 1421.02 kPa and 393.64 K,
liquid. It splits into H-101's two passes and lets down to 250 kPa at the column; unheated there it is 392.55 K with
4.1 mol % of vapour, 66 % by volume. The feed valve's target, 318.85 kg/s, is above what the port offers, so that
valve should stand open and the oil valve regulate.

| Case | Result | Attempts / accepted | Passes | Newton solves / iterations / backtracks | Phase seeds | Forbidden plateau | Flash calls | 3 s budget |
|---|---|---|---|---|---|---|---|---|
| Base (stored) | HOLD: substep refinement exhausted | 20 / 0 | 202 | 674 / 4399 / 24 124 | 0 | 32 | 30 779 | outside |
| (b) the oil port stated at 393.65 K | not run: no input changes | | | | | | | |
| (a) the junctions on the offered oil | COMMIT | 1 / 1 | 20 | 59 / 273 / 894 | 3 | 0 | 1 548 | inside |
| (c) H-101 unfired | COMMIT | 1 / 1 | 14 | 54 / 344 / 1 613 | 3 | 0 | 2 053 | inside |
| (d) the feed valve an open line | COMMIT | 1 / 1 | 2 | 17 / 37 / 0 | 0 | 0 | 1 689 | inside |

The 50 ticks after it, on the same plans: 50 of 50 commit in (a), (c) and (d), each with one attempt and one pass. At
the last one the oil valve regulates at 83.547 kg/s, the feed valve is open at 83.547 kg/s, junction 30 stands at
250.0 kPa, and the passes carry 42.2 to 42.5 and 41.1 to 41.3 kg/s. The radiant coils: (a) 5.57 and 5.23 MW, outlets
446.2 and 444.7 K, still rising; (c) no heat, 392.8 K; (d) 28.27 and 27.83 MW, both outlets at the 638.15 K set point
from tick 6398.

What it shows (measured):

- **The port temperature is ruled out** (candidate 2 of section 3.5). The PH equilibrium returns 393.6446 K from a
  guess of 298.15 K and of 393.65 K, and `PassiveStepSolver.ports` builds the same generator from both. The base's
  generator already stood at 393.64 K.
- **Each of the other three changes alone removes the hold.** So the hold needs all three together: the line as
  nitrogen placeholders, the coils at their design fire, and the feed valve as a regulator with a target the line
  cannot pass. None of them is the cause by itself, and the table ranks none above the others.
- **The island solver does this line.** In every committing case it lands on the expected state in one attempt and
  keeps it for 50 ticks at one pass a tick. The marching solve (6.3, O7) is not needed for it.

What it does not show:

- Only (c) is one clean change. (a) also drops the placeholder mark and makes the buffers about 50 times larger (31
  to 1 575 kg on the fittings, 91 to 4 628 kg at the coils' ends). (d) also makes the valve bare, which lets the
  balance take reverse flow through it (read: `BalanceStart`).
- No control: the base was not run in the new harness. Its inputs match the base's printed lines and its solve call
  is the base's (compared and read by the sub-thread).
- How the three meet in the base's passes: not traced. Candidates: the feed valve regulating toward 318.85 kg/s on a
  line that passes 83.5; fired heat entering junctions laid out as nitrogen. Whether `openFailedRegulators` opened
  the feed valve in the base is not known.
- Why the heat ramps slowly in (a) and at once in (d). Candidate (computed): (a)'s buffers are sized on the oil at
  the velocity cap, so a coil end's 4 628 kg is a mixing lag of 109 s at 42.45 kg/s. A liquid junction's lag as its
  buffer is sized is an item of its own.
- The follow ticks reuse one plan and debit no account: they show that the line runs, not the unit's balance.

Against the decided steps (candidate: a variant is not the built rule):

| Variant | The decided step it stands for |
|---|---|
| (a) | O3, the contract: the line's junctions built on the offered stream |
| (d) | O3, the contract: one flow setter a line, so the feed valve stands open while the offer is under its demand |
| (c) | O6, fire follows the pass flow: no flow at the first opening, so no fire |

Each decided step alone would remove this hold by the table, so O3 and O6 together are two independent covers.

For the owner:

- O7, the marching solve: recommended **no**. The solver does the line.
- N1, one more replay on the live sub-thread: the base in the same harness with a per-pass print (the feed valve's
  mode and flow, each coil's in-step heat, the placeholders' adoption). It is the missing control and the trace at
  once, and it names the stage in which the three conditions meet. Recommended. It needs the owner's word: the base
  has been replayed once.
- N2, without it: the plan of the new branch (O9) is written next, and its world run is the test.

## 12. The base traced, the control (2026-11-27)

Owner: "Approve traced replay" (N1). The same sub-thread and worktree; one replay of the base in the step 1 harness,
with scratch prints in `PassiveStepSolver.solvePasses` and `SparseNewton`, reverted after the run (kept as a patch
beside the outputs). Nothing committed; the worktree has no tracked change. Measured = by that run; the parent
checked the counters, the first attempt's passes, the coils' heat lines and the other attempts' lines against the
trace files.

**The control reproduces the hold** (measured): the same detail to the digit ("Newton iteration limit at residual
6.565903773247241; active-set pass=6") and every counter equal to the stored base (20 attempts, 0 accepted, 202
passes, 674 Newton solves, 4 399 iterations, 24 124 backtracks, 3 098 Jacobian builds, 32 forbidden-plateau passes,
30 779 flash calls, 1 607 579 state calls). The budget was 60 s, so the prints could not end the job early. Section
11's table stands.

Expected (section 11): the oil valve e0 regulates 83.547 kg/s, the feed valve e10 stands open under its 318.85 kg/s
target, the line lets down to 250 kPa, and each radiant coil takes heat only as flow passes, about 28 MW at 42 kg/s,
inside its 67.6 MW duty.

What the first attempt (0.2 s) did (measured):

| Pass | e0, oil valve | e10, feed valve | Result | What follows |
|---|---|---|---|---|
| 0 | CLOSED | CLOSED | converges, no flow; the line 1420 kPa | e0 goes to REGULATING; its regulated balance converges (e0 83.547, e10 0 kg/s); junction 13 takes the oil |
| 1 | REGULATING, 83.547 kg/s | CLOSED | fails at once: residual 892 on the continuity rows of 1116, -705 and -707 | `openFailedRegulators` opens e0, the only regulating flow valve; its one opening a solve is spent |
| 2 | OPEN | CLOSED | converges, no flow; the line 1461 kPa | e10 goes to OPEN; the other 14 placeholders take the oil |
| 3 to 7 | OPEN | OPEN | five failures on equilibrium and continuity rows, re-laid each time | the line at 728 to 779 kg/s |
| 8, 9 | OPEN | OPEN | converge at 728.5 and 727.7 kg/s; 1420, 605 and 272 kPa at junctions 13, 985 and 30 | the radiant coils take 344 and 318 MW at firing 1, outlets 565 K, two-phase; e0 goes back to REGULATING; its regulated balance does not converge |
| 10, 11 | REGULATING | OPEN | fail: residual 605, then 110 on junction 30's continuity; e10's law flow reversed | e0 cannot be opened again: the attempt throws |

The other 19 attempts follow the same course (measured): e0 CLOSED, REGULATING, OPEN by `openFailedRegulators`,
and in 16 of them REGULATING again; e10 CLOSED, then OPEN. e10 regulates in none of the 202 passes.

Expected against what the code did, in plain words:

1. The pass loop changes one device a pass, and it started the upstream valve first. Pass 1 asks 83.5 kg/s into a
   line still shut at its far end, and a junction holds no mass (S1), so that pass has no solution.
2. The failure rule then opens the valve that was right, the oil valve, and can do so once. When the feed valve
   opens in its turn, no regulator stands between 1421 and 250 kPa: 728 kg/s, 8.7 times the plan.
3. At that flow the fired coils take 5 times their duty, because their firing share was planned at the step's
   start, when nothing flowed, and nothing in the step bounds the heat at the duty (read by the sub-thread:
   `FiredCoil`; the heater plan's F3). The coil outlets go two-phase.
4. The oil valve's way back to regulation starts from that point, and fails.

Where each condition sits, and its stage (measured sequence; stages read):

| Condition | Where it acts | Stage |
|---|---|---|
| The placeholder line (S1) | Pass 1: a regulated flow into a dead end has no slack to go to | `DeviceModes.nextMode` after pass 0; the adoption in `StartSeeds` |
| Two port valves on one line (S2) | Passes 1 to 9: they leave CLOSED one at a time, upstream first; the failure rule opens the wrong one | `DeviceModes.nextMode`, `openFailedRegulators`: an active set decided inside the solve |
| The fired coils (S3, heater plan F3) | Passes 8 to 11: 5 times the duty at the unregulated flow | `FiredCoil`'s planned share |

Each variant of section 11 removes one link: (a) no dead nitrogen line at pass 1; (c) no heat at the unregulated
flow; (d) the feed valve open from the start, so e0 regulates into an open line (2 passes). Which link each breaks
in its own run was not traced (candidate).

What this settles:

- The mechanism of island 1587's hold is the order of two port valves' modes inside the pass loop, on a line with
  no slack, made unrecoverable by uncapped fired heat. S1, S2 and S3 of section 3.1 each have a measured part in it.
- The stage of the fix is the one the owner chose in O3: a port line's flow setter is chosen at dispatch, and the
  other valve stands open from the slice's start. Variant (d) is that state, and the cheapest first tick of all.
- O6 covers the first tick (no flow, no fire). It does not bound a coil's heat at its duty when the flow rises
  inside a step: that is the heater plan's H1 (F3), still open.
- O7: no marching solve.

Not decided, and not needed for the plan: why e10 goes to OPEN and not to REGULATING at pass 2 (candidate: its law
flow on the nitrogen point is under its target); why the second regulated balance does not converge; whether e10's
reversed law flow in passes 10 and 11 is an allowed state or only an iterate. No further replay is proposed.

Next: the plan of the new branch from `main` (O9), written by the main thread for the owner's approval.

## 13. Step 0 of the plan: the two laws on the checkpoint (2026-11-27)

Owner: "Approve step 0" (the plan's P6). The same sub-thread and worktree; two replays, one each, scratch edits
reverted, nothing committed, no tracked change. The plan is
[PORT_LINE_AND_DESALTER_PLAN.md](PORT_LINE_AND_DESALTER_PLAN.md). Measured = by those runs; the parent checked the
printed premise, the counters and the follow lines against the outputs.

**0a, the start-mode rule: commits; the premise holds.**

- Measured: `standing` is false for the oil valve and true for the feed valve. So section 12's open point is
  settled: the feed valve opened at pass 2 because it stands, not because its law flow was under its target.
- The rule changed one start mode, the feed valve's, from CLOSED to VALVE_OPEN (its line not shut, 0.0 Pa of
  backward drive). The oil valve kept its accepted CLOSED.
- Pass 0 converges with no flow; the oil valve goes to REGULATING; all 15 placeholders take the oil; pass 1
  converges and is accepted. Counters: 1 attempt, 2 passes, 17 Newton solves, 37 iterations, 0 backtracks, 1 689
  flash calls: equal to variant (d)'s, counter for counter.
- 50 of 50 follow ticks commit. The radiant outlets stand at 638.15 K from tick 6393, 5 ticks after the opening.
  The most heat over duty in any accepted step is 0.946.
- Not tested: the two branches that keep a valve CLOSED (a shut line, a backward drive). Neither arose here.
- Read by the sub-thread: `constants.series` is null on this island (it holds no pressure valve), so the rule
  cannot read a series from it. It used `ControlConstraints.inSeries`, the grouping `standing` itself uses.

**0b, the burners alone: commits; the outlets do not reach their set point in 50 ticks.**

- The first tick, unfired, is variant (c)'s path: 14 passes, the oil valve opened by `openFailedRegulators` at pass
  1, accepted at pass 13 with the oil valve regulating 83.547 kg/s.
- From 6390, at limit 1, every slice commits (48 of 50 in one pass). Firing 1; the most heat over duty 0.937. So the
  coils refire cleanly and inside their duty.
- But the outlets rise about 1 K a slice: 394 K at 6390, 444.5 and 443.1 K at 6438. At that pace the set point is
  at least 200 slices further (computed).
- Why (measured states, computed balance): each radiant coil gives about 63 MW, of which 5.4 MW is the stream's
  own rise and 57.9 MW heats the outlet junction's buffer: 11.0 MJ/K, which is 2.4 kJ/kg K over 4 629 kg. Energy
  closes; the ramp is that buffer warming up. The 4 629 kg is the junction state's mass as printed; it equals the
  sizing rule on liquid oil (computed, 13.1). The buffer itself was not printed in this run.

What it settles for the plan:

- P3 is (a): the start modes. The helper reads the series from `standing`'s own grouping, not from
  `constants.series`.
- The burner change alone is not enough for a prompt start: it commits, but through the long path, which sizes
  the junction buffers on liquid oil.

### 13.1 The combined start, and a correction (2026-11-27)

Owner: "Approve replay". The same sub-thread; one replay with both scratch changes on (the rule; the coils at limit
0 for slices 6388 and 6389, then at limit 1), 50 follow ticks, the buffers printed; reverted, nothing committed.
The parent checked the counters, the sizing lines, the buffer masses and the follow lines against the output.

**Correction.** Until this run section 13 said that a junction holds 1 kg after 0a's path, 818.5 kg where the oil
was seeded and 4 629 kg after the long path. Those three numbers were junction *state* masses (`State.mass()`),
read as buffers. A junction's buffer is its inventory record. In this run the state of each junction prints
1.000 kg while its buffer is 580 kg, so a state's mass does not give the buffer, and "1 kg after 0a's path" was a
misreading. Not traced: why 0b's state mass equals the sizing rule on liquid oil. 0a's and variant (a)'s buffers
were not printed.

Measured:

- The first tick takes the short path. The feed valve starts open; pass 0 converges with no flow; the oil valve
  goes to REGULATING; all 15 junctions are sized and adopted; pass 1 converges at 83.547 kg/s with 0 MW; accepted.
  1 attempt, 2 passes, 17 Newton solves, 36 iterations, 0 backtracks, 1 491 flash calls (0a: 37 and 1 689; 0b: 14
  passes).
- The buffers are sized once, at that pass, on the seed's state: two-phase oil at 393 K, 284 kg/m³, a velocity
  limit of 36.07 m/s. 580.45 kg at each radiant outlet and at the header after the passes, 579.26 kg at the radiant
  inlets, 197 kg on the smaller lines. The same masses at every point read up to the last state; the follow slices
  size nothing.
- 50 of 50 follow slices commit (41 in one pass, 9 in two). The most heat over duty in any accepted step is 0.936.
- The radiant outlets: 392.75 K unfired (6389); 402.0 and 401.8 K (6390); 427.6 and 426.8 K (6393); 476.9 and
  475.1 K (6400); 636.3 and 632.7 K (6438), still rising 2.9 K a slice. No slice is at 638.15 K in 49 fired
  slices. The header after the passes is at 527 K in the last state.

Read (`main`): `m_J = HOLDUP_TAU × the time factor × the largest over its connections of ρ_seed × minimum area ×
velocityLimit(seed)`, 0.05 s × 4 = 0.2 s here; `velocityLimit` is the lower of 100 m/s and the state's isothermal
acoustic bound. The rule's comment: "its mixing lag at full flow is tau".

Computed:

- The line's area: 2 902.25 kg/s over 284.6 kg/m³ × 36.07 m/s = 0.2827 m², a 0.6 m bore. Its velocity-cap flow is
  69 times the stream (42.28 kg/s), so the buffer's lag at the plant's flow is 580.45 / 42.28 = 13.7 s, not 0.2 s.
- Read (`FiredCoil.heat` on `main`): into a fitting the coil gives its stream's rise plus the fitting's own
  demand, the second clamped to the first and to the duty's headroom, so up to twice the stream's rise. Measured:
  56.9 MW against a stream's rise of 28.2 MW at 6438. A mixed buffer heated so reaches the set point at
  τ ln 2 = 9.5 s, 48 slices at a constant heat capacity. Measured: 636.3 K after 49. The burner change keeps that
  term.
- On liquid oil the same rule gives 0.2 s × 818.5 kg/m³ × 100 m/s × 0.2827 m² = 4 628 kg, 0b's 4 629 kg: a lag of
  109 s, the set point about 380 fired slices out.
- The expectation given before the run, the outlets on their set point within about 5 slices of refiring, was the
  parent's, from the misread 1 kg. It was wrong.

Candidate: 0a stood on its set point at 6393 because it fired from the first tick, so its buffers were adopted from
a heated arrival (574 K in its first tick, measured) and sized on a lighter state. Its buffers were not printed.
That start, coils at limit 1 into a still line, is the one the burner change removes.

What it settles:

- With both changes on as the prototype has them, the first opening is the short path (measured). The prototype
  is the scratch rule and the coils' limit set by hand for two slices. The build's own code (the helper in
  `ControlConstraints`, the edits to `FiredHeaters.booked`, to the no-curve plan and to `FiredCoil.heat`) has not
  run; its gates decide it.
- The warm-up after refiring is the buffers' lag: about 10 s of process time a buffer at this flow, and the
  buffers stand in series (the radiant outlet, the header, the feed valve's junction). The burner gate and the
  world run expect that, not 5 ticks.
- Physics: a fired heater's outlet answers a firing change in tens of seconds to minutes (from memory, not read),
  so a 10 s lag is not a wrong plant. What the physics does not support is the rule's result: one fitting lags by
  13.7 s or by 109 s as the phase of its seed at the first flow, and both are far from the 0.2 s the rule names,
  because this plant's lines carry 1/69 of their velocity-cap flow on the two-phase seed and 1/545 on liquid.

The item of its own, restated (not in this build): **a junction's buffer is sized once, on its seed's density and
velocity limit, so its mixing lag at the plant's flow follows the phase its line first saw and the excess of the
line's bore over its flow** (580 kg on two-phase oil, measured; 4 628 kg on liquid, computed).

### 13.2 What the replays did not measure (2026-11-27, read while briefing WP2)

- Every replay of this review (step 1, the traced base, 0a, 0b, the combined start) ran in the scratch worktree at
  `328a228a5`, the unit branch, with all twelve first-fill rules in the tree. None ran on `main` or on the new
  branch.
- In 0a and in the combined start the oil reached the placeholders through `changedArrivals`: the pass loop's
  re-layout of every junction after a device change. That stage is (v1) (`167b0cb9f`, "Group L after a device
  change"). It is not on `main` and not on the new branch (read: no `changedArrivals` there). (z4)'s taking at a
  device change is one line inside that stage.
- (z4) has two sites of its own: the solve's start, on the start flows, and after a converged pass, on that pass's
  flows. At the first opening the start flows are still, so on the new branch the pass that sets the oil valve
  regulating runs on the placeholders' nitrogen, and only a converged pass lets them take the oil. (v1)'s own record
  is a pass of that kind that stalled (run 40 of batch 2026-11-24-test-world-desalter).
- So "P3 is (a)" and "the short path with both changes" are measured for the unit branch's solver. For the new
  branch they are expected, not measured. The plan's guard row "(v1): covered by P2 (a) for port lines" is refuted
  as written. Sections 13 and 13.1 called the result a prototype's because of the scratch rule and the hand-set
  limit; that caveat was too narrow.
- What decides it: WP3's gate on the new branch. If it fails where the oil valve first regulates, (v1) is the first
  rule the plan's guard lets over, with its own gate.

### 13.3 The first measurement on the new branch (2026-11-27, WP2's stop)

After (z4) one test that passed before it holds: `ConvertersTest.balanceModeStopsInsideItsDeadband`, a fill valve
that opens onto a line built while its vessel stood empty. Two traced runs of that test by the build thread, one
on (z4) (`eee0b6fcf`) and one on the commit before it (`d6b5d8cc7`), the baseline; the parent read both traces.

Measured, the same in both: the pass after the valve goes CLOSED to REGULATING runs on the line's nitrogen (no
junction is laid out for the water), the regulated balance does not converge, and the pass fails at every step
from 1 s down to 3.9 ms, 9 attempts. At 2 ms a pass with the valve open converges.

- The baseline creeps: no junction is restated; the nitrogen is compressed and pushed into the vessel; the interval
  retries for a reopened boundary five times; the step is accepted from attempt 22 and the valve first regulates
  its 4.985 kg/s at attempt 34.
- (z4): at 2 ms junctions 3 and 2 take the water and the step is accepted with the valve regulating 4.985 kg/s. The
  interval retries it for the reopened boundary. The retry starts from the unadvanced start, the placeholders,
  with the refused solve's carried point (4.985 kg/s through the line), and its first pass stalls at every step.

Read: the step solver's `carriedPoint` test compares the structure only, for a step solve; the interval's reopen
retry keeps the refused solve's point on purpose, and the baseline's retry converges from it.

So two things, of different ages:

- The older one, on `main`: a valve that opens onto a gas-laid line costs tens of attempts at millisecond steps.
  This is (v1)'s case, now measured on this branch's solver (section 13.2 gave it as read).
- (z4)'s own: a point found after a taking is carried onto a start that has not taken. The correction chosen, in
  (z4)'s stage: the carried point records which placeholders its solve took, and does not start a solve in which
  one of them is still a placeholder. Not chosen: restoring the carried point at every refusal of the interval,
  which changes every reopen retry on every island.
- The count: this correction is the first change beyond the plan's text; (v1) would be the second; a third stops
  the build and goes to the owner.

### 13.4 The port line's first opening on the new branch (2026-11-27, WP3's stop at step B)

The gate `PortLineFirstOpeningTest` rebuilds island 1587 from its dump, with the three conditions stated. One run
before the start-mode fix, one after it, one traced; the parent read the trace's first attempt.

| First opening, one 0.2 s slice | Attempts | Accepted | Passes | Result |
|---|---|---|---|---|
| This branch, before the fix | 17 | 9 | 54 | commits, with 8 refused attempts; oil valve regulating 83.547 kg/s, feed valve open |
| This branch, with the fix | 20 | 0 | 148 | held |
| Old branch, base (section 12) | 20 | 0 | 202 | held |
| Old branch, with the rule (section 13) | 1 | 1 | 2 | committed |

- The old branch's hold is not reproduced on this branch before the fix: the line opens, slowly. The start-mode fix
  alone makes it hold. The verdict of sections 3 and 12, the start modes as the cause, is the old branch's; on this
  solver the first opening's cost is the pass after the oil valve's mode change.
- Measured, with the fix, at the slice's own step: the feed valve starts open, pass 0 converges, the oil valve goes
  CLOSED to REGULATING, the regulated balance does not converge, and the next pass runs on the 15 nitrogen
  placeholders and fails. That is (v1)'s case. From 0.05 s down a pass on nitrogen converges, the placeholders take
  the oil at the converged-pass site, and the next regulated pass stalls at 120.8 on the last junction before the
  feed valve at every step size (not traced).
- Not the saved island's state: the gate's placeholders stand at 248 to 251 kPa at the slice's start, where the
  dump has 13 of them at 1 421 kPa (asked of the build thread: the mint's rule or the test's construction).
- Decided in the main thread: (v1) is released on top of the fix, as the second and last change beyond the plan's
  text. If the gate still fails with both, the build stops and the next change is the owner's.

### 13.5 The fix and (v1) together, and WP3 left open (2026-11-27)

(v1) ported on top of the start-mode fix, both as WIP commits on the build branch. One run of the gate, one traced.

| First opening, one 0.2 s slice | Attempts | Accepted | Passes | Iterations | Backtracks | Result |
|---|---|---|---|---|---|---|
| This branch, before the fix | 17 | 9 | 54 | 517 | 726 | commits, 8 refused |
| With the fix | 20 | 0 | 148 | 2 103 | 8 448 | held |
| With the fix and (v1) | 13 | 7 | 58 | 845 | 3 092 | commits, 6 refused |
| Old branch, with the rule | 1 | 1 | 2 | 37 | 0 | committed |

- Measured: the two changes together bring the line back to about the cost it had before either. (v1)'s own
  gate fails before it (11 refused steps) and passes after it.
- Measured, the layout: after the oil valve's mode change (v1) lays out the five junctions up to the header as oil.
  Its run stops at the header, which has two other open connections, and the ten junctions past it stay vapour
  placeholders; the passes that fail sit on those junctions. Candidate for the cause, not traced: that stop. It is
  the observable of (z1) in the plan's guard table ("the re-layout's estimate spreads past a header").
- Still there, not traced: the stall at 120.8 on the continuity row of the last junction before the feed valve,
  after a taking at the converged-pass site whose regulated balance does not converge.
- Read by the build thread: the gate's placeholders stand near 250 kPa because the mint lays them on
  `DeviceModes.initialModes`, which opens a standing valve even where its line's target is 0; a row 20 is a
  junction's continuity row.
- "One attempt, two passes" was measured on the old branch with all twelve first-fill rules in the tree. For this
  branch's set it is expected only.

A correction of the count. Sections 13.3 and 13.4, and the parent's messages to the owner, gave "the second and
last change beyond the plan's text" as the plan's guard. The guard counts the rules of its table only: (v1) is the
first, the carried-point correction of (z4) is not one, and (z1) would be the second. The stricter count was the
parent's own.

Decided in the main thread: no further rule now. The gate did not hold before the fix; it failed only on "no
refused substep", an assertion the WP3 brief added. By the plan's own step 2 a gate that does not hold builds no
fix; the fix was built on that assertion, not on a hold. And the gate's first case rests on coils at firing 1 into
a still line, the state WP4 removes. So WP3 stays open with the fix and (v1) as WIP commits and its three cases
red and unedited; WP4 is built next, and its port-line case measures the first opening with unfired coils. The
owner chooses on that number: keep the fix and (v1) as they are, bring (z1), or drop the fix as the plan's step 2
says.

### 13.6 The opening the plant sees after the burner change (2026-11-27, WP4)

WP4 is built on the build branch (`0b0b56e89`): a still coil asks no fuel and puts its burners out, the first
stream relights them. Beyond the brief's hunks, read by the parent in the diff: a `still` flag on the heater (not
saved), so that a fuel slice planned while the stream flowed cannot latch the delivery after the stream stopped,
and a debt asks no fuel while the coil is still; `FiredCoil.unplanned()`; a package-private read of the debt for
the gate.

The port-line gate's new case, the first opening with the burners out, with the start-mode fix and (v1) in:

| First opening, one 0.2 s slice | Attempts | Refused | Passes | Iterations | Backtracks |
|---|---|---|---|---|---|
| Burners out (the fix, (v1), WP4) | 3 | 1 | 8 | 129 | 156 |
| Coils at firing 1 (the fix, (v1)) | 13 | 6 | 58 | 845 | 3 092 |
| Old branch, the combined start | 1 | 0 | 2 | 36 | 0 |

- Measured: the opening commits whole, the oil valve regulating and the feed valve open at 83.5469 kg/s; the 50
  slices after it commit with none refused; the radiant outlets are at 424 and 422 K at slice 2, 578 and 569 K at
  slice 10, and both at 638.15 K at slice 50; the most heat over duty in a slice is 0.955 (a slice average, where
  the old branch's 0.936 was per accepted step).
- Measured: the outlet junctions' buffers are 164.5 and 167.6 kg, where the old branch had 580 kg. Not traced.
- Not separated: the number has the fix, (v1) and the burner change all in. The one refusal (an iteration limit) is
  not traced and not tied to the header.
- Recounted by the parent from the stored results: `test` 2 064 tests with 0 failures; `holdGates` 91 with the 3
  known red cases of WP3; `equipmentGates` 108 with 0. One thing not reconciled: the stored results hold a run of
  `FiredHeaterFuelTest` after the change with 4 failures and a second with none, where the report says one run.
- The three red cases of WP3 rest on coils at firing 1 into a still line. After WP4 a still coil is out, and a
  load starts every heater not delivering, so the plant cannot reach that state (read).

The owner's choice on WP3, with this number: keep the fix and (v1) and restate the three cases on the burners-out
start; bring (z1); or measure the opening without the fix (one run with a fix off, which needs the owner's word)
and drop it if it earns nothing.
