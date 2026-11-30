# HOLD-TRACE: the new failed test, cold 6 and cold 431 on main 0.38.0 (trace only; no fix)

Parent, 2026-11-30, after your full-lane review (`3ed123a58`, read and checked: thank you). The owner approved this
trace in the same thread. Three items, in this order. Each ends in: the expected behaviour in numbers; what the code did,
with file:line; fix forms as options for the owner. **Nothing is fixed, no gate, bound or list changes.**

Correction to my lane brief: it said the three equipment failures of 2026-11-24 were "fixed since". That was not checked
and is wrong; your review shows it. They are a known own task (`OBSOLETE_COMPAT_REVIEW.md` K1, K2) and not part of this trace.

## Rules

- As in the lane brief: your worktree only; one Gradle invocation at a time; no time measured or reported (cost by
  counters); no push, no merge; no `--rerun-tasks`; scratch only under a worktree's `tmp/` with an `INDEX.md` row.
- Read first: `documentation/reference/rules/physics.md` (the report order, verified mechanisms), `rules/measurement.md`,
  `tools/drum-hold-replay/README.md` ("The hold trace", `trace/run-seed.sh`, `trace/seed-678-probe.diff`),
  `documentation/2026-11-24-junction-trace-slope/HOLD_CLASSES_REVIEW.md` (the pattern: its table's three columns).
- **Runs:** each seed alone, one thread, at most three runs a seed (the owner's form of 2026-11-24); the test class at
  most three runs. Write what each run is to decide before you start it. A run that decides nothing new is not made.
- **Probes** never stay in the code. The stored probe diffs do not apply on this tree (checked: `hold-trace-probe.diff`
  fails in `InventoryEquilibrium`, `PassiveStepSolver`, `SoluteExchange`, `StepEquations`). Rebase what you need, and
  before the first run save the rebased diff as `tools/drum-hold-replay/trace/hold-trace-0380-probe.diff` and commit
  that file (work is never only in the working tree or `tmp/`). Apply, run, `git apply -R`; the branch's `src/` is clean
  at every commit. A probe prints; it changes no arithmetic. If a seed stops holding with the probe applied, report that
  and stop the item.
- **Baseline:** one scratch worktree of release 0.37.3, `git worktree add --detach
  D:/Minecraft/Modding/1.21/CreateChemE/.claude/worktrees/hold-trace-0373-scratch abf489f7b`, with its own `tmp/`. It is
  for the baseline runs below and nothing else; keep it at the end and name it in the report.
- A mechanism is stated only as measured (M), read (R) or candidate. Never run a test with a fix or rule disabled.

## Item A: `SharedSourceDepletionQualificationTest.excessivePumpRequest…` (passed 2026-11-24, fails now)

**The rig (R, the test's `pumpGraph(.001, 300000, 101325, .01)`):** source RESERVOIR 0.001 m3 of nitrogen at 350 K and
300 kPa (C: 0.103 mol, 2.89 g); receiving RESERVOIR 1 m3 of nitrogen at 298.15 K and 1 atm (C: 40.886 mol); one pipe,
1 m by 20 mm, with `Compressor(0.01 m3/s, ratio 3)`; one interval of 1 s.

**Expected (C, parent):** a compressor of ratio 3 delivers into about 101 kPa only while its suction stands above about
34 kPa. The source drains in about V/Q = 0.1 s to that pressure and the flow stops. What stays: between 11 % of the
charge (isothermal, 34/300) and 21 % (adiabatic: (34/300)^(1/1.4), at about 188 K). The source is never empty.

**What the code did (R, from the lane's result file):** `auditFiniteLedger` line 314: a RESERVOIR of the result has
state amounts `[19] = 40.8859005…` and inventory moles `[19] = 0.0`. The conservation asserts before it passed.
Candidate reading: it is the *source*, emptied to nothing, wearing the ambient state an empty vessel carries (1 m3,
1.1454 kg of nitrogen = 40.886 mol, `PassiveIntervalSolver.stateChange`'s javadoc); the receiving tank's start is the same
number, so the index alone does not say which node.

**Candidates, in the parent's order (none verified):**
1. `e5a2a3779` (0.38.0, "Fill from the flow, step 0"): `stateChange` reads an emptied vessel's mass as 0. Before it, a
   step that emptied this source gave a mass change of 1.1454/(900 x 0.001) = 1.27 against `STATE_CAP` 0.05 and was cut.
   Open against it: the pressure term, |101,325 - 300,000| / 300,000 = 0.66, should still cut that step. Read why it does not.
2. The 0.37.2 hold fixes on the path of a draining vessel: `d9eb5e4f0` (a failed pass's key is solved again),
   `34787127b` (a junction's sole connection; "a junction standing for an emptying vessel keeps its row").
3. Other 0.38.0 changes: `BalanceStart`, `ControlConstraints`, `StartSeeds` (the drained seeds), `PassiveStepSolver`.

**Work:**
- Read: how a vessel is allowed to empty within a step (`solver.emptyings`, the drained seeds in `StartSeeds`, D54) and
  whether that rule looks at the mover's ratio limit or at the phase (a gas vessel never empties through a ratio-limited
  compressor; a liquid tank under a pump does); how `Compressor`'s ratio limit enters the pipe's row.
- Run 1 (head, the class alone, a scratch print in the test or a probe): which node mismatches; per accepted and
  rejected step its size, the source's moles, pressure and temperature, the compressor's flow, the `stateChange` terms
  (pressure and mass) and the verdict (`be-state`, `be-floor`, `be-jump`), whether an emptying pass was used; the
  boundary records; the final fraction left.
- Run 2 (baseline worktree, the class alone, the same print): pass or fail on 0.37.3, and the same step table. It says
  which release changed it; with the tables side by side, which step first differs.
- Report: the commit that changed the behaviour (M or R, say which); whether the full emptying is the engine's intended
  rule for this case or a defect against the physics above; options: (a) the emptying is the defect (where, and the
  form of a fix), (b) the emptying is intended and the test's check must skip an empty vessel. Numbers for both.

## Item B: cold random seed 6 (E5; clean on 2026-11-24 and in the 0.37.3 lane; holds identically in both 0.38.0 runs)

**Known (M, your lane's report, lines 11-37):** the LNG generator (163.86 K, 5,608.6 kPa) is placed at tick 2,021;
island 39 holds at tick 2,023, committed 2,021: "Newton line search stalled at residual 1.0000103106699854E-9;
active-set pass=0", 65 times, with 3 state-change refusals and 1 iteration limit. `NEWTON_TOLERANCE` is 1e-9
(`PassiveStepSolver.java:88`): the solve stands 1e-14 above it. At the committed state: junctions 3, 5, 6, 8 hold LNG
(0.88 to 5.56 MPa); junctions 0 and 1 are at the ambient (1.6 and 6.4 mol of nitrogen: placeholders); tanks 4 and 7 are
empty; node 2 is a void. Pipes: 5->4 (tank 4 fills from junction 5 at 1.05 MPa), 4->1, 1->7, 0->1, pump 0->3
(0.001 m3/s, 500 kPa).

**Expected (candidate, to be put in numbers by you):** LNG at about 1 MPa enters empty tank 4 and flashes; the tank
starts to fill; junction 1 is taken once tank 4 holds fluid at a step's start (TAKE-FILL), then tank 7 and junction 0
follow. Nothing in this is ill posed.

**Same class (R):** cold 101 (1.5978e-9) and cold 803 (1.5298e-9) stall the same way and hold in all four lanes since
2026-11-24. Hold fix 6 (`025a970d0`) moved only the closure's equilibrium rows to the step tolerance; these stall in the
step's own solve. One mechanism may cover all three: say so only if cold 6's row is of the kind theirs is (read their
HELD lines; no run of 101 or 803).

**Hypothesis (candidate):** the residual's largest row has a rounding floor at or above 1e-9 (2^-53 times the sum of the
magnitudes of its terms), so no step can lower the norm and the converged solve is refused for 1e-14.

**Work:**
- Run 1 (head, `run-seed.sh`-style: cold, seed 6, island 39, from 2,021, one thread): for the first, second and last
  failed solve: the norm per Newton iteration (did it fall to about 1e-9 and stop?); at the stall the row with the
  largest residual: its node, its kind (component, energy, wall, law, continuity, equilibrium), its value, the magnitudes
  of its terms and the floor they give; the line search's smallest trial and the norm there; which nodes are
  placeholders, which were taken in the step, what `StartSeeds.taken` did; the step sizes tried.
- Run 2 (baseline worktree, the same probe as far as it applies, the same seed and ticks): the same island at tick
  2,021: what junctions 0 and 1 and the tanks held there on 0.37.3, and the first interval's solve history.
- Report: the row and its floor (M); what 0.38.0 changed for this island (M: the two states side by side); the options
  (for example a tolerance tied to the row's rounding, as fix 6 did for the closure; or what in the take makes the row
  large), each with its number. No option is built.

## Item C: cold random seed 431 (F, wall deadline; clean on 2026-11-24 and in the 0.37.3 lane)

**Known (M):** island 42 holds on the wall deadline: at committed 2,685 in the 0.38.0 lane and alone, at committed
4,985 in your full lane. Budget 3 s hard, 2.25 s soft (`IslandCoordinator.java:59`). The last block is placed at tick
2,158 (`gen[LNG 151K 2158kPa]`, three tanks, a pump, two valves; 64.8 kg of crystals in 10 vessels at the end).

**Questions:** what one interval of island 42 spends its budget on, in counters, and since when; why the committed tick
differs between runs of the same code (read what the soft budget changes in `IslandCoordinator`: does the trajectory
depend on wall time after it?).

**Work:**
- Read first: the seed's lines in the 0.37.3 lane's report and in both 0.38.0 reports (the harness's verbose and
  counter lines, if any) for island 42.
- Run 1 (head, alone, one thread, the `seed-678-probe.diff` form rebased: each step attempt with size, verdict and
  reason, passes per step, Newton solves and iterations, takes): island 42 from tick 2,585. Per interval: attempts,
  accepted, rejected by reason, Newton solves. Name the first interval whose counts leave the level of the ones before
  it, and what happens in it (a take, a vessel emptying or filling, a phase appearing, crystals).
- Run 2 (baseline worktree, the same): the same intervals' counts on 0.37.3.
- Report: the interval and its counts on both codes (M); the mechanism if the trace shows it, else what was ruled out;
  options. If one thread alone does not reproduce the hold, report the counts of the heaviest interval and stop.

## Deliverables (committed on your branch; nothing merged)

- `documentation/2026-11-30-hold-trace-0380/HOLD_TRACE_REVIEW.md`: the summary (at most 50 lines: per item expected, did,
  options, and what is not known), then a table per item in the form of `HOLD_CLASSES_REVIEW.md`. This brief committed
  as `HOLD_TRACE_PLAN.md` before the first run. The batch `README.md` gets one history line per item and the index row
  its status.
- `tools/drum-hold-replay/trace/`: the rebased probe diff and any scratch test as `.java.txt`, with their lines in that
  folder's `README.md` (how to apply and run, the history line) and `tools/INDEX.md` if its row changes.
- The other new holds are listed only, as your lane review has them: cold 72, 226, 473, 514; coking 397, 707.

## Stops, report, cadence

- A stop at once, with options: a probe changes the result; an item needs more than three runs; a finding that makes
  another item's plan wrong; anything that needs a design choice.
- One final message: the review's summary and where the tables are. At most one update every 50 minutes in between; no
  turn-ending progress notes (your lane notes came once per step: once per 50 minutes is the limit).
