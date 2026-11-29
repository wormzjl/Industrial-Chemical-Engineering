# Desalter systems review

Purpose: a review of the three attempts to put a desalter into the column test world's crude unit (the in-island
vessel, the island cut, the unit on a cycle), the cause of their holds by class (code, structure, flowsheet), and a
proposal for the desalter, for island segregation and for later units (reactors, membranes, absorbers).

Status: Concluded 2026-11-27 (a review; no code). Branch `claude/desalter-systems-review-e0b4ff`, cut from `main`
`95484a59b`. The owner decided options O1 to O9 on 2026-11-27 (review, section 10), O7 excepted.
Step 1, the replay of island 1587's checkpoint, ran on 2026-11-27 (review, section 11): each of three changes alone
frees the held tick. The base was then traced (section 12): the hold is the order of the two port valves' modes in
the pass loop, made unrecoverable by uncapped fired heat. The new branch's plan is written and its decisions P1 to
P6 are taken; step 0 and the combined start ran (sections 13 and 13.1): the start-mode rule commits the held tick,
with the burner change too, and the outlets then warm at the junction buffers' lag. The build's WP1 started on
2026-11-27 on its own branch; WP2 on waits for the number reservations on `main` and the owner's approval of each
package. O7 waits for the owner.

## Documents

- [DESALTER_SYSTEMS_REVIEW.md](DESALTER_SYSTEMS_REVIEW.md): the verdict, the three forms side by side, the diagnosis
  (structure, flowsheet against a real crude unit, code defects, method), the desalter's form, the segregation study,
  the proposal and its steps, the salvage table of every rule the batch built, the owner options.

- [PORT_LINE_AND_DESALTER_PLAN.md](PORT_LINE_AND_DESALTER_PLAN.md): the plan of the new branch from `main` (O9):
  what is established, the owner's decisions P1 to P6, step 0 (two prototype replays), work packages WP1 to WP6 with
  files, logic, gates and done, the guard against the old loop, what is ruled out and what is not known.

## Reviewed

- `claude/worldgen-desalter-systems-0181c5` (`8bfaa86a1`), batch `2026-11-24-test-world-desalter`.
- `claude/liquid-high-point-28489d` (`1def6e04b`), batch `2026-11-26-liquid-high-point`.
- `claude/desalter-island-cut-c1e978` (`fea8a7fe7`).
- `claude/desalter-unit-build-fe47a8` (`328a228a5`), batch `2026-11-26-desalter-unit`.

Their documents are on those branches, not on this one.

## Code areas (read only)

- `science/fluid/solver/PhaseLayout` (`junctionRows`), `science/fluid/network/ControlConstraints`, `PassiveNetwork`
  (`sizeJunctionHoldups`), `PassiveStepSolver` (`HOLDUP_TAU`).
- `science/assembly/ColumnBlueprint` (the `feed` link).
- On `claude/desalter-unit-build-fe47a8`: `runtime/fluid/DesalterCut` (`plan`, `give`), `IslandCoordinator.Ports`,
  `testworld/CrudeUnitPlant` (`sizing`, the rig's start), `testworld/ColumnTestWorld` (`Start.Step`).

## History

- 2026-11-27: the review written in the main thread from the four branches' records and the code reads above. No
  Gradle run, no world run, no delegation. Scratch copies of the branches' documents in `tmp/desalter-review/`.

- 2026-11-27: the owner's decisions, asked option by option: O1 the unit; O2 the four-variant replay of island
  1587's checkpoint; O3 the port-line contract after step 1; O4 keep H-102; O5 from empty; O6 fire follows the pass
  flow; O8 the kit with the first new unit; O9 a new branch from `main`. O4, O5, O8 and O9 are not the review's
  recommendations; section 10 states what they change.

- 2026-11-27: step 1 (owner: "Approve step 1"), a sub-thread on Opus high in the scratch worktree
  `claude/island-1587-replay-scratch-fe08fc` at `328a228a5`, nothing committed there. Three replays of island 1587's
  checkpoint at 6388, one each; the base from world run 2's stored result. Measured: the port temperature changes no
  input (not run); the junctions on the offered oil, H-101 unfired, and the feed valve an open line each commit the
  held tick in one attempt (20, 14 and 2 passes against the base's 202 with none accepted) and the 50 ticks after it.
  The parent checked the table against the test outputs. Its report, scratch test and outputs: that worktree's
  `tmp/island-1587-replay/`, with copies in this worktree's `tmp/island-1587-replay/`.

- 2026-11-27: N1 (owner: "Approve traced replay"), the same sub-thread: one traced replay of the base in the step 1
  harness (review, section 12). Measured: the control reproduces the hold to the digit, every counter equal. The pass
  loop sets the oil valve regulating into a line still shut at the feed valve (pass 1 fails on continuity rows);
  `openFailedRegulators` opens the oil valve; the feed valve then opens, the line runs unregulated at 728 kg/s and
  the radiant coils take 344 and 318 MW against a 67.6 MW duty; the oil valve's return to regulation fails. The same
  in all 20 attempts. Scratch prints reverted; nothing committed.

- 2026-11-27: the plan written (owner: "Write the plan"), in the main thread, from reads of `main`'s
  `PassiveStepSolver.solvePasses`, `DeviceModes`, `ControlConstraints`, `FiredHeaters` and `FiredCoil`, the branch's
  commit list, and `git apply` checks of the keep rows on a scratch index of `main` (seven apply in sequence). The
  port-line fix's stage: the start-mode block keeps an accepted CLOSED for a standing valve. The burner fix's
  stage: the still-tubes branch of `FiredHeaters.booked`. Neither is built or run.

- 2026-11-27: the owner's decisions on the plan, asked option by option, all as recommended: P1 two merges; P2
  (z4) with (c1) come over; P3 the start modes if step 0a commits; P4 every standing valve; P5 the still-tubes
  branch deleted; P6 step 0 approved. Step 0 sent to the sub-thread `island-1587-replay` (two prototype replays).

- 2026-11-27: step 0 (review section 13; the plan's "Step 0's result"), the same sub-thread, two replays, scratch
  edits reverted, nothing committed. Measured: 0a, the feed valve stands (`standing` true) and, started open, the
  held tick commits in 2 passes with variant (d)'s counters, 50 of 50 follow, the outlets at 638.15 K from tick
  6393; P3 is (a). 0b, the burners alone commit and refire inside their duty (0.937), but the outlets are at 444 K
  after 50 ticks. The parent checked both against the outputs. (Its junction figures, 4 629 kg against 1 kg, were
  state masses, not buffers: corrected by the next line.)

- 2026-11-27: the combined start (owner: "Approve replay"; review section 13.1), the same sub-thread, one replay
  with both scratch changes on, reverted, nothing committed. Measured: the first tick is the short path (2 passes);
  50 of 50 follow; heat over duty at most 0.936; the junction buffers are 580 kg, sized on two-phase oil at
  36 m/s; the radiant outlets are at 636.3 and 632.7 K after 49 fired slices, none at 638.15 K. Computed: a lag of
  13.7 s a buffer at 42 kg/s; 4 628 kg and 109 s when sized on liquid oil. The parent checked the counters, the
  sizing lines, the buffer masses and the follow lines against the output, and read the sizing rule on `main`.

- 2026-11-27: the build's first package started (owner: "Approve WP1"): a new sub-thread on Opus high,
  `port-lines-build`, in its own worktree cut from `main` `95484a59b`, batch
  `2026-11-27-port-lines-and-desalter-unit`. WP1 only: seven picks, the hand port of F and (r3), the selected
  tests. Its brief is in this worktree's `tmp/port-lines-briefs/BRIEFS.md` (the write hook refuses the main
  checkout's `research/`) and, in full, in the call that started it. WP2 on waits for the number reservations.
- 2026-11-27: WP1, a decision asked by the build thread: the test of pick `6e95aa8df` (e1) does not compile on
  `main` (its crude-valve case needs the in-island desalter's valve types; checked on `main`). Decided in the main
  thread: the pick stays, the test is reduced to its blanket-valve case in a follow-up commit (topology only).
  The plan's section 4 carries the correction.
- 2026-11-27: WP1 built on `claude/port-lines-and-desalter-unit-211126` (head `73887b730`, not merged, not pushed):
  seven picks, the e1 test cut to its blanket case, the hand port of F and (r3). Checked by the parent: each pick
  equals its source (patch-id); the hand port holds no (r2) or (r4) symbol; `holdGates` 96, `columnGates` 24 and
  `equipmentGates` 25 tests and the 9 left-out methods with 0 failures in the stored results; the `test` run's
  log ends in success. Not checked: the `test` run's 3 793 tests by class, its results being overwritten by the
  later 9-method run. Deviations: the classes went to Gradle through the lane's filter file, not `--tests` (619
  classes); three commits do not compile their test sources alone. A follow-up was sent: a gate in
  `ColumnSolveTest` for the start refusal, which no test ran. Left for the final lane: chain-100, the GameTests,
  the campaign.
- 2026-11-27: WP1's follow-up done (head `5c639b922`): `ColumnSolveTest.aStartWhoseFeedIslandLacksADesignCompoundIsRefusedNamingIt`
  drives a real START on an island lacking four of the design's feed compounds and on a nitrogen line lacking all of
  them; both are refused with the naming text. Checked by the parent: the test's diff, and 16 tests with 0 failures
  in the stored result. WP1 is complete on its branch; nothing is merged or pushed.
- 2026-11-27: the number reservations prepared (owner: "Prepare the branch"): branch
  `claude/port-lines-number-reservations`, one commit `81b603468` on `main` `95484a59b`, four inserted rows in
  `documentation/reference/FORMATS.md`: state format 55 (WP2, the placeholder mark), state format 56, shape fields
  19 and `icheme-28` (WP5, the unit). Built from a scratch index, no checkout; not merged. Read, not run:
  `FormatsTableTest` skips a row whose value starts with "reserved by".
- 2026-11-27: a correction found while briefing WP2 (owner: "Approve WP2"; review section 13.2). Every replay ran
  on the unit branch at `328a228a5` with the first-fill rules in the tree, and the placeholders took the oil through
  (v1)'s re-layout after a device change, which the new branch does not have. The step 0 results are measured for
  that solver and expected for the new branch; the plan's guard row for (v1) is corrected. Also read: the three
  (c1) commits' `src` hunks apply to the build branch in sequence; (z4) does not apply and is ported by hand; no
  later commit of the old branches changed (z4)'s own functions.
- 2026-11-27: WP2 started on the build thread (owner: "Approve WP2", then "finish the task without my intervention,
  you have my approval"). Its brief: this worktree's `tmp/port-lines-briefs/WP2.md`. (c1) by three `src` applies,
  (z4) by hand at state format 55, without the adoption line that sits in (v1)'s stage. The reservation branch is
  not on `main`; the build branch merges it directly, on the owner's word. The main thread now carries WP2 to WP6
  on that thread without a per-package approval; merges into `main`, pushes, version bumps, a second world run and a
  third first-fill rule stay with the owner.
- 2026-11-27: WP2 stopped at one held test after (z4), `ConvertersTest.balanceModeStopsInsideItsDeadband`; the
  rest of its selection and its named gates passed with the source's values. Two traced runs by the build thread
  ((z4) and the commit before it) and a read of the interval's retry; the parent read both traces and the two
  code sites (review section 13.3). Decided in the main thread: a correction of (z4) at the carried point, scoped
  to placeholders; one traced run decides it; (v1) is not brought with it.
- 2026-11-27: WP2 built on the build branch (head `36a7fe2c1`, not merged, not pushed): (c1) in three commits whose
  `src` hunks equal their sources (patch-id, checked by the parent); the reservation branch merged into the build
  branch; (z4) by hand at state format 55, eight junction build sites; the correction of (z4) at the carried point
  (`d9ea39117`). Measured by one traced run with the correction: the retry starts from the balance, the first
  slice has 11 accepted and 12 rejected steps against the baseline's 19 and 23, and the valve regulates its
  4.985 kg/s from the first accepted step. Recounted by the parent from the stored results: the selection after
  (z4), 2 906 tests with the one failure; the selection after the correction, `test` 2 078 and `holdGates` 87
  tests, 0 failures, the named gates among them. Read by the build thread, not tested: `carryModes` does not go
  through `carriedPoint`.
- 2026-11-27: WP3 started on the build thread. Its brief: this worktree's `tmp/port-lines-briefs/WP3.md`. The gate
  first, run once before any fix; the start-mode fix; (v1) specified and held for the main thread's word on the
  gate's evidence.
- 2026-11-27: WP3 stopped at step B (review section 13.4). The gate, committed on the build branch as `7af0f402b`,
  commits before the start-mode fix with 8 refused attempts and holds with it (`0cb74fbd9`, a WIP commit). The
  parent read the trace's first attempt: the pass after the oil valve's mode change runs on nitrogen placeholders
  and fails, (v1)'s case. Decided: (v1) released on top of the fix, the second and last change beyond the plan's
  text; a failure after it stops the build for the owner.
- 2026-11-27: WP3 stopped again (review section 13.5): with the fix and (v1) the gate commits in 13 attempts with 6
  refused, about its cost before either change. The parent corrected its count of the plan's guard (table rules
  only) and decided: no further rule now; WP3 stays open, the fix and (v1) as WIP commits; WP4 next, whose
  port-line case with unfired coils gives the number for the owner's choice.
- 2026-11-27: WP4 built on the build branch (`0b0b56e89`, head `f512467ac`; review section 13.6). The parent
  read its production diff and recounted the stored results (`test` 2 064 with 0 failures, `holdGates` 91 with
  WP3's 3 known red cases, `equipmentGates` 108 with 0). The port-line opening with the burners out, the fix and
  (v1) in: 3 attempts, 1 refused, 8 passes; the outlets at 638.15 K by slice 50. Put to the owner: how WP3 closes.
- 2026-11-27: the owner closed WP3 ("Keep fix and (v1)"): the start-mode fix and (v1) stay, (z1) is not brought, the
  gate's three red cases are restated on the burners-out start (the fired start into a still line is a state the
  plant cannot reach after WP4). Sent to the build thread with WP5's step 0, a read-only inventory of the unit's
  port (this worktree's `tmp/port-lines-briefs/WP5-0.md`).
- 2026-11-27: WP3's closure checked on the build branch (`80eeb8f10`, `ab585bfc4`): `PortLineFirstOpeningTest` 3
  tests, 0 failures; each case's first opening 3 attempts, 1 refused, 8 passes (read from the stored results).
- 2026-11-27: WP5's inventory made by the build thread (`bcfc84a64`; its worktree's
  `tmp/wp5-inventory/INVENTORY.md`): 141 files differ from `328a228a5`, +7014 −2143; to bring +4681 −1160 (103
  files, production +2678 −374); already here +202 −802; left +1409 −72; WP6 +633 −81; unclassed +89 −28. Reviewed
  by the parent against the source's lines, and its open cases decided inside the plan's guard:
  - D1/D2's parts that survive the unit's step 7 (the controls' facts, the set-point inputs, the relief guard, the
    outlet-valve compile path) come, each only where a line or test of the unit reads it.
  - The account clamps come in (o1)'s own one-line form (`9fa7d8ca1`, read); the probe's WARN lines stay out.
  - The node's `interfaceSet` and `washRatio` are not brought: at the source head they are set from the spec at five
    sites and read only by copies, `equals`, `hashCode` and the codec (read, by a grep the build thread repeats), so
    state format 56 here is state 55's node layout plus the units' state.
  - (o1)'s solver hunk sits in `PassiveStepSolver.ports` on lines whose text equals the source's before (o1) (read);
    it gets a stage of its own (S3b) with the port-line gate's counters.
  - The corpus images of facts schema 37 are written again on the build branch, not copied; on the source their
    `moles` and salt moved in the 11th to 15th digit when the desalter joined the corpus world (read).
  - Code guide lines wait for merge prep; the review worlds and `testworld/**` are WP6.
- 2026-11-27: WP5 sent to the build thread at 16:04 (brief: this worktree's `tmp/port-lines-briefs/WP5.md`): stages
  S1 shape and protocol, S2 spec, controls and screen, S3 kernels and table, S3b (o1), S4 cut, unit and state 56, S5
  view, S6 sample. A hold in a gate is replayed once and stops the build; no rule left out comes over.
- 2026-11-27: WP4's two `FiredHeaterFuelTest` runs explained. Read by the parent in the build worktree's
  `tmp/wp4-runs/after.txt` and `after-2.txt`: `compileJava` up to date in both, `compileTestJava` up to date in the
  first and run in the second; the first failed 4 of 21 (the four new cases), the second passed. So the production
  code was the same and only the test changed. The build thread's account of the change (from its notes, not read
  again): the cases' stream asked more heat than the coil's duty, so the outlet never reached its set point; the
  stream was lowered inside the duty.
- 2026-11-27: WP5 stopped at S6 with S1 to S5 committed on the build branch (`35a248b75`, `887368c2d`, `5aae4455f`,
  `fde4404e2`, `49d2e9d47`, `2233f5086`; their gates pass by the build thread's report, not yet checked by the
  parent). The stop: the sample's `CrudeUnitSampleTest.h102IdlesInTheSteadyRun` reads
  `CrudeUnitPlant.STARTUP_OUTLET` (403.15 K), a constant that stands with the startup heater in WP6's plant (read
  by the parent at `328a228a5`: the only test-world read in the sample's tests), and `tools/crude-unit-sample`
  writes the sample from that plant. Decided by the parent: the sample (S6) moves to WP6 whole, so it lands with
  the plant it is written from; WP5 ends at S5. Two conditions sent: the wash port's label key comes now if S2's
  wash inlet reads it; the old sample's tests stay in the final selection, and a failure of the old sample on S2's
  sheet stops the build.
- 2026-11-27: WP5 built through S5 on the build branch (head `0cddb5f3c`, not merged, not pushed) and reviewed by
  the parent.
  - Checked in the stored results (`tmp/wp5-runs/` of the build worktree): every stage gate at 0 failures after two
    reruns in S1; the final selection `test` 4 052, `holdGates` 99, `columnGates` 24, `equipmentGates` 333, with one
    failure, `FormatsTableTest` (the state 55 row still named `VERSION`), fixed by `64d55e2a7` and run again alone.
  - Read: the port line's first opening is unchanged after (o1) at 3 attempts, 1 refused, 8 passes; no behavioural
    pin of the unit moved; the closures stand at roundoff (moles 1.5e-15, energy 7.7e-16); the corpus values equal
    the source's (moles 25896.197742357537); the old sample's tests pass on S2's sheet, so the sample waits for WP6.
  - Measured by the parent on `main`'s source (`95484a59b`, `tmp/process-unit-baseline/`): of three `ProcessUnitTest`
    methods the lane leaves out, two fail on `main` (`everyUnitsDecksAreWalkedAndLaddersClimbed`, GAS_TURBINE 7 × 4;
    `everyNozzleLeavesAFreeBlockForItsPipe`, COMBUSTION_ENGINE 4 × 1) and one passes on `main` and fails with S1
    (`everyNozzleNeckAtItsLargestStandsClear`; the two necks first written here were the ends of a list of 42,
    corrected below). The third is WP5's.
  - A fault of the parent's brief: decision 1 brought a part of D1/D2 "only where a line or test of the unit reads
    it", which left out three clauses inside `main`'s own methods (read on both branches): the safety valve's set
    must stand above the desalter's pressure control in `FluidDeviceSpec.reliefTakes`, in `FluidNetwork`'s relief
    edit, and in `Placement.fittedRelief`'s default (1.1 times the control set). The build head refused a control
    set at the safety valve's but took a safety valve edited down to the control set.
  - Sent as follow-ups: (A) those three lines with a gate; (B) `IslandCertificate`'s F6 line, whose only case went
    with the in-island field: removed if no slice input can still leave unresolved transfers, gated otherwise;
    (C) the desalter's nozzle necks: the numbers first, then the desalter joins `NozzleBore`'s existing rule if each
    neck stands clear at its design pipe, and a stop otherwise. No accepted touch is added.
- 2026-11-27: the owner asked whether the desalter has its own feed rate control of oil and of water. Read on the
  build branch: the crude valve holds the feed rate set, kg/s (`DesalterCut` line 314, `spec.feedSet()`), and the
  wash valve holds the wash ratio times the crude arriving (line 317, `spec.ratioSet()`), the form of the owner's
  D7 choice "Crude flow + wash ratio". Owner's decision: "Keep the ratio". No absolute wash-water rate set is added.
- 2026-11-27: WP5's follow-ups A and B built (`a3bb1572a`, `1578b4428` on the build branch): the three relief lines
  with `DesalterControlsTest.aFittedSafetyValveStandsAboveThePressureControlsSet` (fitted set 1 100 000 Pa on a
  control of 1e6 Pa; 3 of 3 pass by the build thread's report); `IslandCertificate` back at `main`'s form, because
  nothing in `src/main` puts a `ScheduledTransfer` into a graph once step 7 took the field out of the island.
- 2026-11-27: a correction of the parent's own record. The neck failure of
  `everyNozzleNeckAtItsLargestStandsClear` is not two necks: "DESALTER 2 × 6 FEED" and "5 × 32 WATER" were the first
  and the last entry of a long list. Measured by the build thread's probe: 42 necks, FEED, WATER and BOOT_DRAIN on
  all 14 gated sizes, none clear even at its design pipe; each first meets solid where D5 and D7 put that nozzle's
  built-in valve (candidate cause: a valve's casting is drawn round its nozzle's own line, so the gate counts the
  neck's own valve as a clash; `main`'s desalter has no built-in valves). `NozzleRoom` is the test's own class, not
  `src/main` (read). Follow-up C waits on one more measurement: every contact interval and its solid, and the necks
  with their own valve set aside. If all 42 contacts are the neck's own valve and nothing else is met at 0.8 m, the
  gate takes one rule (a nozzle's own built-in valve is not counted against its neck); otherwise the build stops.
  No accepted touch is added and no pipe limit changes; both are the owner's.
- 2026-11-27: the owner asked for markers on the desalter's inlets and outlets ("to make it obvious for users about
  where to connect oil and where to connect water, as well as outlets"). Read: every nozzle already has direction
  arrows (`PortMarkings`), which make the two inlets look alike and the two outlets look alike; an exchanger has a
  flange ring, an arrow and a role label at each connection (`ExchangerConnectionMarkers`). Sent as follow-up D:
  the desalter's four nozzles get the exchanger's marks through one shared marker, labelled "Crude in", "Wash water
  in", "Desalted crude out", "Brine out", and the pipe-laying hint names them the same way. Not seen in a client
  until WP6's world run.
- 2026-11-27: follow-up C's second measurement (the build thread's probe, `tmp/wp5-runs/followups/C/probe-4.*` of
  the build worktree; nothing changed). On all 14 sizes: BOOT_DRAIN's and WATER's necks meet only their own valve
  and stand clear end to end without it, at the design pipe and at 0.8 m. FEED's neck is a built-in line of about
  3.9 m (2 m desalter): the static mixer at 0.92 to 1.71 m, the tee where WATER's neck joins at 2.20 to 2.40 m, the
  crude valve at 3.09 to 3.53 m. Without its own valve it still meets the mixer, the tee and WATER's neck at the
  design pipe, and WATER's neck at 0.8 m on every size. LIQUID_OUTLET passes only because its valve sits at the
  neck's start, where the gate's scan begins past the casting. So the condition of the gate rule failed and the
  rule was not applied. The source plan's sentence on a larger line's neck through a casting is a plan's note, not
  an owner's decision (read by the build thread). The choice is put to the owner: a valved nozzle limited to its
  design pipe (the still's fuel nozzle is the precedent), or 0.8 m kept with the neck drawn over the built-in
  parts. C is parked on the build branch; the 42 necks stay failing in a method the lane leaves out.
- 2026-11-27: follow-up A's last check: no test reaches `FluidNetwork`'s edit, so the relief guard's message
  stays ungated (the clause in `reliefTakes` and the fitted default are gated).
- 2026-11-27: the owner decided follow-up C: "Keep 0.8 m". The desalter's nozzles keep taking pipes up to 0.8 m and
  a larger pipe's neck stays drawn over the nozzle's own built-in parts; no pipe limit, no `NozzleBore` change, no
  accepted touch. Sent to the build thread: in the test's own `NozzleRoom`, a nozzle's own built-in line (its
  valve; for the feed also the tee and the static mixer) and the branch nozzle's neck where it joins that line at
  its tee are not counted against that nozzle's neck; every other solid is, along the whole neck. A neck that
  still meets something stops the build. The look with an oversized pipe is not seen in a client.
- 2026-11-27: WP5's follow-ups A to D built on the build branch (head `39f2cf85b`, not merged, not pushed) and
  reviewed by the parent.
  - Checked in the stored results (`tmp/wp5-runs/followups/`): the selections since WP5's head, `test` 2 670,
    `holdGates` 92, `equipmentGates` 231 with one failure (`designsShareOnlyTheKit`, fixed by `75d47fc93`), then
    `test` 84, `holdGates` 3, `equipmentGates` 214 at 0 failures. `ProcessUnitTest` by name fails only `main`'s two
    defects and, once, the new case's own count (fixed, rerun alone, passed).
  - C (`76e704680`, read): the rule sits in the test's `NozzleRoom` only; each part of a nozzle's own line is
    rebuilt as `DesalterDesign` places it and must be found among the unit's solids, or the test throws; all 42
    necks clear at 0.8 m; `aNecksOwnLineIsNotCountedButAnotherNozzlesValveIs` shows the crude valve still counts
    against the wash water's neck and the wash valve against the feed's.
  - D (`4abf69019`, `75d47fc93`, read): `ExchangerConnectionMarkers` became `ConnectionMarkers`, one ring, arrow
    and label for an exchanger with a bypass and for a desalter; `DesalterPlantPorts` names the four connections
    ("Crude in", "Wash water in", "Desalted crude out", "Brine out"; the oil's two amber, the water's two teal, the
    exchanger's colours). By the build thread's read, not seen in a client: with the pipe-laying tool in hand the
    marks show within 48 blocks and the labels within 18; aiming at a nozzle the hint reads "Crude in · free · fits
    up to 0.8 m"; a constructor's preview shows the same marks. On a desalter these marks replace the class
    squares, and with them the grey "connected" colour, the assembly tool's colour and frame and the assembly line
    of the hint, as they already do on an exchanger with a bypass.
  - WP5 is built. Left for a client: D's marks, the neck of an oversized pipe, the D3 controls page.
- 2026-11-27: WP6 sent to the build thread at 17:46 (brief: this worktree's `tmp/port-lines-briefs/WP6.md`), split
  at the run. W1 brings the test world, the review worlds, `DesalterMixedInletTest` and the sample (moved from S6),
  checks the sample by running its tool, and ends in a pre-run checklist: the start's waits against the expected
  timeline, a ceiling (the review's timeout is `Integer.MAX_VALUE`, read), how a held island is saved and read back
  without Python at state 56, which rows of the plan's guard table the log can show, how a fresh world is made.
  W2, the one world run, starts on the parent's word. Read by the parent at `328a228a5`: `Rig.fueled()` waits for
  the fuel tanks and for powered burners, not for firing, so the burner change does not stall it; `9e1b25815`'s
  plant lines are the warm wait on the mixed inlet only.
- 2026-11-27: a correction of what the parent told the owner. The WP6 run is `runReviewWorldServer`, a server with
  no screen: it cannot show D's marks or an oversized pipe's neck. Those need a client check that the owner starts.
- 2026-11-27: the owner on the desalter's accessories: "built-in P, T, level, optional PSV". Read on the build head:
  a desalter has three probes (`pressure_top`, `temperature_top`, `level_body`) and one reserved flange for a safety
  valve, as a drum has; `EquipmentInstruments.automatic` (the built-in policy) is false for a desalter, so its
  instruments are fitted by hand; `BuiltInInputs` gives it a pressure and an interface input and no temperature.
  Sent to the build thread as item E, inside WP6's W1 and before the run: the three probes built in by the existing
  policy (level reads the interface's height), a `DESALTER:TEMPERATURE` input, the safety valve left optional, and
  a read of what a fitted safety valve does on a unit desalter. A saved-format, packet or golden change stops it.
- 2026-11-27, 18:00: the owner is away for 2 hours: "decide by yourself in this period". The parent's reading, until
  about 20:00: choices that would otherwise go to the owner as options are the parent's (design, the form of a
  rule or a gate, releasing the one world run), each recorded with its reason for the owner to overturn. Not
  covered: a merge into `main`, a push, a version bump, removing another session's worktree, a dev client, and a
  second world run (the plan's guard keeps it for the owner).
- 2026-11-27: WP6's W1 port committed on the build branch (`6cec1f8a1`, `2221924ff`, `7ad82933c`, record
  `85e435d09`; not yet reviewed by the parent; the checklist follows with item E).
- 2026-11-27: item E's read by the build thread (its worktree's `tmp/wp6-run/E/READ.md`), and three choices taken
  by the parent in the owner's absence, for the owner to overturn:
  - Read: the built-in policy is a probe's `manual` flag; only manual probes are wrench mounts; a built-in probe
    is a transmitter head wired to a `BuiltInInputs` channel and shows no value on the model. A desalter's hand-
    fitted probes read the unit's view: the set pressure, the table's temperature, and the whole liquid level,
    not the interface. A sensor already fitted loses its mount and is refunded within 100 ticks.
  - Decided: the built-in level is the interface (`DESALTER:INTERFACE`), because a desalter runs full and its
    whole level says nothing. So a hand-fitted level gauge on a desalter no longer exists.
  - Decided: the channel dispatch names its three roles; an unknown `DESALTER:` role no longer reads as pressure.
  - Decided: a fitted safety valve on a unit desalter stays optional and inert (the build thread's option (a)).
    Read: the unit's vessel is in no island, the cycle holds the set, and the edits keep the valve's set above it,
    so the valve cannot lift. Refusing the fitting would go against the owner's "optional PSV"; a relief law in the
    unit's cycle belongs to the owner's design-pressure package. One gate case pins that it compiles and holds
    nothing.
- 2026-11-27: WP6's W1 and item E built on the build branch (head `5ca5f9244`, not merged, not pushed), reviewed by
  the parent.
  - Checked in the stored results (`tmp/wp6-run/` of the build worktree): the selection since the port's first
    commit, `test` 1 275, `holdGates` 98, `equipmentGates` 29 and the 12 left-out methods, 0 failures; E's selection
    `test` 895 and `equipmentGates` 345 with one failure each, both in the new tests' own code, then the changed
    classes 32 of 32.
  - Read: the test world's files differ from `328a228a5` only by the probe's log lines in `CrudeUnitPlant`; the
    sample's tool writes `crude_unit.json` byte for byte the source's (the build thread's run); the plant fits no
    instrument on the desalter by hand; E's production change is the `manual` flag from the built-in policy, the
    `DESALTER:TEMPERATURE` input and the explicit dispatch.
  - The build thread's checklist (`tmp/wp6-run/CHECKLIST.md`): no start step rests on a rule left out; the
    timeline expects the fill at 6 300 to 6 500 online ticks and the review's end near 8 600; each start step gives
    up after 6 000 ticks; the task makes a fresh world and leaves its folder; a clean stop saves state 56.
  - The run is held for one check, by reading and arithmetic: `fed()` and the review's end need 0.5 of the design
    feed's moles; the checklist has 0.52 by mass at 83 kg/s and no molar figure, and the sample's commit calls the
    desalter "unsized". Asked: the desalter's feed and ratio sets in the plant, the unit's steady oil outlet in
    mol/s against the pass figure, and the ticks to reach it.
  - Decided by the parent for the run (the owner away): a 20 000-tick timeout on the review's test, one line, a
    deliberate difference from the source; no kill for length; on a hold the start's own patience ends it and the
    server saves; no read-back and no replay until briefed; no log line added for solver counters.
- 2026-11-27: the pass figure checked by the build thread (read and computed; build head `853e36b5f`). The plant's
  V-101 is sized, not the fallback case: `feedSet()` 159.42 kg/s and `ratioSet()` 0.050, beside a charge pump of
  167.39 kg/s. The design feed is 710.33 mol/s, so the review's bar is 355.2 mol/s (79.7 kg/s of oil). The crude
  is dry, so the oil out equals the crude valve's take: 710 mol/s at the set, 1.00 of the design. The old run 2's
  fill gave 132 kg/s arriving (computed from 189.67 m³ over about 5 860 ticks; cause of the shortfall under the set
  not traced), 0.83 of the design. Either is over the bar. A correction: the plan's "83 kg/s at the tower" was the
  saved island's opening flow, not a plant figure. In runs 1 and 2 the oil never reached the tower. A test timeout
  fails the test and the server then saves and stops (read in the NeoForge sources); the plant's build takes no
  game tick. The prerequisite tasks up to `prepareReviewWorldServerRun` passed from the cache.
- 2026-11-27, 18:50: W2 released by the parent (the owner away, inside the plan's one run): the 20 000-tick timeout
  first, then `runReviewWorldServer -PreviewBatch=review-column-test-world`, once, in the background.
- 2026-11-27: the one world run (build commit `43092e699`; log, report and world copy in the build worktree's
  `tmp/wp6-run/`). Read by the parent in the log: "All 7 required tests passed", build successful, one HELD line.
  It proves the unit, the port line and a fed column, not a running column.
  - Measured: valves 167, settle 187, drive 200, fuel 400, fill 6 308 (the old run 2's tick), warm 6 508 on its
    200-tick cap with hot=false, fed 6 809. V-101 at 1421.0 kPa with no gas, 190.22 m³ of oil and 7.83 m³ of water,
    393.3 K; at 6 809 running, interface 0.406 m. The oil line first carried flow between 6 408 and 6 448. The
    column's feed read 477.5 mol/s (106.6 kg/s) at 6 509 and 615.8 mol/s (137.5 kg/s, 506.9 K) at 6 809, against the
    bar of 355.2 mol/s. H-101's radiant outlets 638.1 K at 6 809. No old run brought oil to the tower.
  - Island 1587 held once on the round deadline at committed tick 6 388 and cleared: the plan's observable for (g1),
    seen once, no rule.
  - Qualifier 1, read by the parent in `ColumnTestWorldReviewWorld`: the review's second wait returns without
    throwing after its first accepted sample, so the review ended at 6 809 and its 1 600 ticks never ran. The form is
    the source's.
  - Qualifier 2: at 6 809 the column's solve was refused (INFEASIBLE_SPECIFICATION: 18.46 MW of pumparound cooling
    authored, 14.14 MW available) and the feed left as bottoms; no solved table.
  - Qualifier 3: the plant ran feed-short at 0.87. The charge pump at its top speed gave 131.7 of its 167.39 kg/s
    (0.152 of 0.194 m³/s at a rise of 1 506.7 kPa), so the pump, not V-101's crude valve, set the flow.
  - H-101's burners asked 67.6 MW and read NO_FUEL from the first flow through the warm step's end; fired by 6 809.
  - A gap in the parent's pre-run list: it set each wait against a timeline and never asked whether each wait can
    block.
- 2026-11-27: four headless follow-ups sent to the build thread, no world run: the wait's fix (test-only, one
  line, "not run"); a probe that first reproduces the column's refusal at 0.867 of the feed and 506.9 K, then solves
  at 0.867 and 1.00 at the design temperature; the pump's sized duty against the measured point and the pressure the
  unit's crude port presents, for a verdict of plant sizing or the unit's port; the ticks from first flow to first
  fuel in the two-island rig against the world's 60 or more.
- 2026-11-27: the four follow-ups' results (build head `fe891a5ef`; by the build thread's report, not yet checked by
  the parent beyond the wait's code).
  - The wait: fixed in `c22c4bfe3`, compiled, not run. A failing sample inside it is only retried (read), so a bad
    second run would show as the 20 000-tick timeout with its last message.
  - The column's refusal: not reproduced. The probe at 0.867 of the feed and 506.9 K gave 41.05 MW authored against
    60.79 MW available, admitted (measured); the log had 18.46 against 14.14. Read: the refused job was the START at
    about tick 5 269, before the feed reached the tower. So the refusal at 6 809 is an old job's, and whether the
    column solves on the arrived feed is not known.
  - The charge pump: plant sizing, not the unit's port (read and computed). Sized 730 m³/h at a rise of 1 450 kPa
    and 900 rpm; measured 548 m³/h at 1 506.7 kPa at that top speed, on its curve. The unit's crude port presents
    its set, 1 421 kPa, as the sheet assumed. The line from P-101 to V-101 took 236 kPa at 548 m³/h, about 418 kPa
    at 730 m³/h by a quadratic law, against 179 kPa allowed by the sheet. Where the extra drop sits: not known.
  - NO_FUEL: by design of the burner change (measured in the rig, computed for the world). The first flow is
    followed by two rounds without fire; a round is the island's slice up to its cadence, 100 ticks at the start
    value. The world agrees: flow by 6 448, both outlets at 638.1 K by 6 809. The warm step's cap counts 200 ticks
    from the fill, and here the first flow came 140 ticks after it, so the cap cannot pass on temperature.
- 2026-11-27: decided by the parent (the owner away): a read-back of the saved world, one headless run by name, for
  the line's pressure profile and the column's saved job; and a fix of the NO_FUEL alarm in the relight rounds
  (raised only when fuel asked in an earlier span did not come), with its gates. Left for the owner: the warm
  step's cap, the pump or the line's sizing, and a second run.
- 2026-11-27: the read-back of the saved world (the build thread's scratch class, deleted; state 56 at tick 6 831;
  by its report).
  - The charge line, island 1585, 131.7 kg/s: 1 662.6 kPa at the discharge to 1 421.0 kPa at V-101's port, 241.6 kPa,
    of which 225.2 friction and 16.3 static (measured from the save; the split computed). H-102's convection and
    radiant coils, 316 m at 0.146 m each: 75.3 + 59.9 = 135.2 kPa. The two pumparound exchangers' crude sides:
    78.3 kPa. Plain pipe: 10.3 kPa. The unit's port valve: 1.4 kPa, wide open.
  - Read: the sheet lists H-102 at count 0 and allows nothing for its coils. Scaled to 167.4 kg/s the coils take
    about 218 kPa, more than the sheet's whole 179 kPa. So the shortfall is the startup heater kept in series
    (the owner's O4) without its drop in the pump's sizing: a flowsheet matter, not the unit and not the solver.
  - The column's refusal stays unexplained: the save holds no job's inputs. It holds the design's start table
    (from tick 446, alpha 1.000, feed 638.15 K). A correction by the build thread: the refused solve was not the
    START; it was a later job. Candidate only: 18.46 MW over the saved pumparound duty is 277 mol/s, 0.39 of the
    design, an early cold feed. No job was outstanding at 6 809 (read in the log).
- 2026-11-27: the NO_FUEL alarm fixed on the build branch (`0fccd83cc`; diff read by the parent). It is raised when
  a fuel slice that asked passed nothing, or when no fuel island books for the burners; one in-memory flag, nothing
  saved. `FiredHeaterFuelTest` 16 of 16 and the selection at 0 failures by the build thread's report. The review's
  wait fix (`c22c4bfe3`) read by the parent: one `assertTrue` on the deadline.
- 2026-11-27: two read-only proposals asked for the owner's decision: the pump and H-102 (size for the built line,
  larger-bore coils, or a bypass), and a defect met in passing that `main` may share: a fuel line removed while a
  heater fires leaves it firing with no fuel booked.
- 2026-11-27: the two proposals (the build worktree's `tmp/wp6-run/CD_REPORT.md`; by the build thread's read and
  arithmetic; the sheet's three entries read by the parent).
  - The pump is not sized from the line: the sheet sets P-101's outlet at 1 600 kPa (rise 1 450 kPa), and V-101 has
    no set of its own, so it stands at what the run leaves, 1 421 kPa = 1 600 less 179 (H-102's typed drops, 50 + 30,
    and the exchangers' 99). The world's path at the set flow takes about 380 kPa (coils 218.5, exchangers 126.6,
    lines and valve 18.9, rise 16.3). The typed drops ignore flow, and the sheet's path does not count elevation.
  - Raising P-101's outlet raises V-101 with it, so it gains under 1 %. The levers are what the sheet counts and
    V-101's own pressure.
  - Options, computed: (1a) H-102's typed drops at its coils' values: 0.965 of the set flow, short. (1b) 1a plus a
    set pressure on V-101: 1 180 kPa gives 1.05 of the set flow, 1 080 kPa gives the 20 % excess; pump unchanged.
    (2) larger-bore coils: 0.92, short. (3) a bypass round H-102: 1.05, but only because the sheet's typed 80 kPa
    happens to cover what its path leaves out. The build thread recommends 1b at 1 080 kPa.
  - The parent's objection: that figure was checked against water's vapour pressure only. A desalter's pressure is
    set by the crude's bubble pressure. Asked: the bubble pressure of the crude and of the crude with its wash at
    V-101's temperatures, and the lowest set that keeps the mix liquid with 150 kPa of margin, beside the 1 085 kPa
    the pump's excess allows.
  - The fuel line removed while firing: no defect by reading. The burners keep an island of their own; its slice
    books the buffer and then nothing, so the heater stops and alarms. `main` is the same. A gate case is added.
- 2026-11-27: the bubble pressure and the fuel-line gate (build head `0d45694f3`; by the build thread's report).
  - Measured by a scratch probe on the plant's model and the design feed (deleted, not committed): the bubble
    pressure of the crude alone and of the crude with its wash is 405.0 and 612.3 kPa at 393.30 K, and 449.8 and
    732.2 kPa at 403.15 K. At 393.3 K the mix holds no vapour at 1 080, 1 180 or 1 421 kPa.
  - Computed: with 150 kPa of margin the lowest set is 882 kPa; the pump's 20 % excess allows at most 1 085 kPa. So
    option 1b holds with the pump unchanged for a V-101 set between 882 and 1 085 kPa.
  - Read: the sheet's desalter checks no bubble pressure; with gas at the set it warns, gives the field no power
    and sends the gas out with the oil. The world's unit does the same with no hold.
  - The gate `aFuelLineRemovedUnderFiringRaisesNoFuelAndTheCoilTakesNoHeat` passes (class 17 of 17): after the cut
    the receiver fires its buffer for 5 rounds, LOW_FUEL in round 6, NO_FUEL from round 8, then no heat. Open, for
    the owner: round 7 is one lent slice of about 59.5 MJ of coil heat that no fuel repays.
  - Asked before 1b's set is chosen: the oil line's pressures from V-101 to the tower in the saved world, because a
    lower V-101 set also lowers what drives that line.
- 2026-11-27: the oil line in the saved world (island 1587, 137.52 kg/s; a second scratch read, deleted; by the
  build thread's report). Measured: 1 421.0 kPa at V-101's oil port; the port valve takes 1 031.8 kPa; then 389.2
  kPa falling to 250.0 at the column, 92 kPa of friction and 47 of static. Computed for 159.42 kg/s: the line needs
  about 387 kPa at V-101 (511 with the two-phase friction doubled), so it does not bind anywhere in the window. The
  sheet's spare for that path and the world's agree within 2.4 % at 1 421 kPa.
  - A design point met there, for the owner, not built: the oil flashes at the port valve, so the preheat
    exchangers and H-101 run two-phase from their inlets (1.6 % vapour by mole at the first exchanger, 78 % at the
    outlets). A real unit lets the pressure down after the preheat.
- 2026-11-27, 19:41: decided by the parent in the owner's absence, for the owner to overturn: option 1b at a V-101
  set of 1 000 kPa, on the build branch, headless only. The sheet gets H-102's typed drops at its coils' values and
  a set pressure for V-101; the pump stays. The reason: 1 000 kPa stands 268 kPa over the highest bubble pressure
  (732 kPa), 85 under what the pump serves with its 20 % excess (1 085 kPa), and far over what the oil line needs.
  A sizing that moves, a new warning or gas at V-101 stops the build. No world run.
- 2026-11-27: 1b at 1 000 kPa stopped by its own rule and withdrawn; nothing of it committed (the build worktree's
  `tmp/wp6-run/sample-1b/`). Measured in the sample's sizing log, old against new: T-101 from 7.50 to 8.00 m with its
  condenser from 29.23 to 35.39 MW, E-101 and a pumparound cooler resized, three lines resized, H-101's duty from
  70.66 to 73.33 MW and its outlet vapour from 0.384 to 0.541, the V-101 path's spare from 10.08 to 5.13 bar. P-101
  and V-101's own results did not move beyond rounding. Cause (the build thread's read): on the sheet every unit
  after V-101 takes V-101's pressure less its drops, so H-101's outlet stood 4.2 bar lower at the same 638.15 K and
  carried more vapour to the column.
  - What this shows: the sheet lets the oil line's pressure down at the column, the world lets it down at V-101's
    port valve (H-101's outlet at 2.6 bar and 78 % vapour, measured). The column's design rests on that place. It
    is the design point already listed for the owner, and it is not this fix's to settle.
- 2026-11-27, 19:45: decided by the parent in the owner's absence, in place of 1b: V-101 keeps 1 421 kPa, now as its
  own set, so nothing after it moves; H-102's typed drops at its coils' values; P-101's outlet set raised to the
  smallest value that gives 1.20 times the run flow through the world's line at full speed. The numbers come before
  any sample is written. Only P-101's rows and the streams before V-101 may move; anything else stops the build.
- 2026-11-27, 19:48: that fix stopped at its numbers, before any sample was written (the build thread, read and
  computed). The pump law reproduces the run's point (1 506.7 kPa at 0.1523 m³/s). For 1.20 times the run flow
  (0.2212 m³/s) into V-101 at 1 421 kPa the line needs a rise of 1 762.7 kPa; the smallest outlet set is 1 950 kPa:
  rise 1 800 kPa, head 212.3 m, shaft 396.5 kW, motor 500 kW. The sizer's PUMP_HEAD is a MUST of 204.5 m (the
  world's 2 MPa of added pressure at water reference; a rise of 1 734 kPa on this crude), so that pump is refused.
  At the limit (outlet 1 880 kPa, rise 1 730 kPa, head 204.0 m, motor 500 kW) the pump gives 1.147 of the run flow.
  Today's pump gives 0.818.
  - The choices, passed to the owner by the parent, because they turn on the owner's own 20 % rule and on the plant's
    layout, and two of the parent's choices on this line were stopped within ten minutes: (i) the pump at the head limit, 1.147 and
    not 1.20; (ii) two charge pumps in series; (iii) a bypass round H-102 for the steady run, which takes 218.5 kPa
    out of the line; (iv) reading the 20 % rule on the rated flow, which holds today.
  - The build worktree is returned to its head; 1b's diff is kept in its `tmp/wp6-run/sample-1b/`.
- 2026-11-27: the owner asked what the pump limit is ("afterwards there needs to be a 20MPa pump for hydrotreating")
  and then chose "do both, and the multistage pump only need addition of new model (maybe some different back model
  perhaps)". Read on the build branch: the limit is `FlowControl.Pump.MAXIMUM_ADDED_PRESSURE`, 2 MPa at water
  reference, mirrored by the sizer's `Limit.PUMP_HEAD` (204.5 m) and beside `PumpDesign.MAX_HEAD` (300 m); the
  centrifugal law itself has no stage and no limit; the plunger pump goes to 25 MPa in four models of at most
  100 m³/h; there is no multistage centrifugal pump.
  - Sent to the build thread: the charge pump at the present limit (V-101 set at 1 421 kPa, H-102's typed drops at
    its coils' values, P-101's outlet 1 880 kPa: 1.147 of the run flow, short of the 20 % spare), headless only.
  - Written by the parent: `MULTISTAGE_PUMP_PLAN.md` in this folder. Stages derived from the rated head, so no saved
    field; one top limit of 25 MPa in place of 2 MPa; a third casing form (a BB5 barrel); packages M0 to M4. Not
    built: its delegation waits for the owner's approval.
- 2026-11-27: the charge pump at the limit stopped once more before its commit, and was accepted by the parent with
  its moves (the build worktree's `tmp/wp6-run/sample-i/`; measured in the sizing log by the build thread). No
  equipment size, line, run count or lamp moved. P-101: rise 1 450 to 1 730 kPa, head 171.0 to 204.0 m, shaft 319.4
  to 381.1 kW, motor 400 to 500 kW. After V-101, small moves: V-101 395.31 to 395.47 K, H-101's duty 70.665 to
  70.610 MW, E-101's approach 41.33 to 41.18 K, T-101's condenser 29.234 to 30.056 MW. The reason accepted: the
  larger pump puts 61.7 kW more shaft work into the crude and V-101 holds its set, so the crude arrives 0.16 K
  warmer (energy conserved). The condenser's 2.8 % is not traced; H-101's outlet temperature and pressure did not
  move. A new constant keeps the wash pump at its old outlet. Every moved figure goes into the build batch's README
  as old, new and bound; a pin tighter than its move with another premise stops the build.
- 2026-11-27: the owner approved the multistage pump's build ("Build thread now"): on the build thread and the
  port-line branch, as a further package, WP7. Its step 0, a read-only inventory, is sent (brief: this worktree's
  `tmp/port-lines-briefs/WP7-0.md`) and starts after the charge pump fix is committed and reported.
  - A correction of the plan by the parent, computed: the pump's limit is a rise at water reference scaled by the
    pumped fluid's density, so a top of 25 MPa gives only 18.75 MPa on a 750 kg/m³ feed. 20 MPa on a 700 kg/m³ feed
    needs about 28.6 MPa at water reference; 30 MPa is proposed, and the inventory confirms the rule first.
- 2026-11-27: the charge pump at the limit is committed on the build branch (`30ce71bf0`, `dababf754`) and its
  gates stop on the parent's own condition (the build thread's runs, `tmp/wp6-run/sample-i/sel/`). The selection:
  `test` 1 278 with 2 failures, `holdGates` 52 with 14, `equipmentGates` 31 with none. 16 pins fail. Three state the
  change itself (the pump's head 171 to 204.0 m, H-102's step 0.80 to 2.40 bar, the charge before sizing). Thirteen
  do not, and each moves by more than its tolerance: on the column side by 1.3 to 2.7 % (flood 77.26 to 78.54 %,
  the air cooler's surface 1 236 to 1 269 m², the reflux pump 74.5 to 76.24 %), before the column by under 1 %. No
  size moved. No pin is edited.
  - The parent's decision: hold the pins and trace first. The change adds about 0.19 K to the crude; H-101's
    outlet temperature and pressure do not move and its vapour goes from 0.38360 to 0.38362; a column fed that
    should move by parts in ten thousand. Asked: a table of everything that enters T-101, old and new; the size
    of the loop through the pumparound exchangers; a three-point probe if no input moved; and where the idle
    H-102's duty of -0.00137 MW comes from. WP7's inventory waits for this trace. The branch is red on those 16.
- 2026-11-27: the trace (the build thread's probe, deleted; its worktree's `tmp/wp6-run/sample-i/trace/`; measured).
  The column's answer is smooth, and the input that moved is V-101's pressure in the sample's typed-drop run, not
  the pump's heat.
  - The sample has two runs. In the Size-all run V-101 stood at 1 421.02 kPa before and after, and nothing moves:
    condenser 25.96722 to 25.96782 MW. In the typed-drop run, which the 13 pins read, V-101 was the run's remainder,
    1 520.0 kPa, and is now its set, 1 421.02 kPa. H-101's outlet goes from 710.0 to 611.0 kPa at the same 638.15 K,
    the charge's vapour from 0.58607 to 0.62435, the condenser from 29.234 to 30.056 MW.
  - Three points (crude 0.19 K warmer, as is, colder): condenser 29.23471, 29.23422, 29.23374 MW. Gain about
    2.5 kW per K, so the pump's heat gives about 0.5 kW of the 821 kW; the pressure path gives 8.3 kW per kPa.
    The pumparound duties are specified, so the preheat train carries nothing back into the column.
  - A correction of the parent's earlier line: the moves after V-101 are not the pump's heat. The parent accepted
    that reason on a candidate.
  - The idle H-102's reading is the flash's closure across its typed drop, in W, reported as duty (read): -4.7e-4 W
    before, hidden under the pin's 1e-3; -1.37e-3 W now.
  - Decided by the parent: V-101 keeps 1 421 kPa in both runs. The 13 pins are restated on that premise and the 3
    on the change, none loosened. A heater that is out reports the heat it gave, 0, in that one branch. Then the
    gates, and WP7's inventory follows.
- 2026-11-27: the owner on the column: "column in/output pressure should at its stage pressure (top P+dP), not top
  pressure". Read by the parent on the build branch: `PortConditions.estimate` already gives a port its stage's
  pressure, `P_top + (j - 1) * drop`, from the operating point's prescribed `stageDrop`, "before the column's first
  solve"; that field is "the calculator's; with a diameter the hydraulics replace it"; `ColumnOperation.drop` gives
  the live drop and says "port pressures do not move with it". Measured in the world run: the feed void at 250.00
  kPa, the sheet's feed tray at 2.68 bar. Candidate, not verified: with a diameter the prescribed drop is 0, so
  every port stands at the top pressure. A read-only step 0 is briefed (this worktree's
  `tmp/port-lines-briefs/WP8-0.md`); its delegation waits for the owner's approval.
- 2026-11-27: the owner approved it ("Approve"). WP8's step 0 is sent to the build thread, to run after the charge
  pump's pins are green and before WP7's inventory.
- 2026-11-27, 21:11: the charge pump at the head limit is built and green on the build branch (head `464540697`,
  not merged, not pushed), checked by the parent.
  - Commits: `30ce71bf0` (P-101's outlet at 18.8 bar, H-102's typed drops at its coils' values, V-101 at its own
    set of 1 421 kPa), `dababf754` (the recorded contents), `53bc0bc2d` (a fired heater that is out reports the
    heat it gave), `9977c7700` (the pins), `464540697` (the record).
  - Checked in the stored results (`tmp/wp6-run/sample-i/final/`): `test` 1 576, `holdGates` 98, `equipmentGates` 31,
    0 failures. Read: the pins commit touches two test files, leaves no print, and keeps each tolerance's constant;
    the heater fix is one line that gives the outlet the inlet's enthalpy plus the heat given.
  - The pins moved on three premises, by the build thread's table: the change itself (the pump's head 171 to
    204.0 m, the path's loss 2.25 to 3.85 bar); V-101's set in the typed-drop run (flood 77.26 to 78.54 %, H-101's
    duty 74.35 to 75.22 MW there, the onward path); and the crude 0.20 K warmer at V-101 (E-101's cold end and
    approach, V-101's settling and power). The third premise was not in the parent's instruction; it is the pump's
    heat with its measured gain, and it is accepted.
  - Open: P-101 stands at the centrifugal pump's limit with 14.7 % spare until the multistage pump (WP7).
- 2026-11-27: WP8's step 0, the column's port pressures (the build worktree's `tmp/wp8-inventory/INVENTORY.md`; by
  the build thread's read; nothing built).
  - The parent's candidate is refuted as a rule and holds for this column: no code zeroes the drop for a diameter,
    but the test column's preset (`column_medium_crude.json`, also the sample's door) authors a stage drop of 0 with
    an 8 m diameter. So `PortConditions.estimate` puts every port at the top pressure, 2.50 bar, and no table moves a
    port: only the column's start writes a port's pressure.
  - Against the sheet's solved profile (measured from its stored path lines): kerosene, tray 10, 4 kPa under its
    stage; diesel, tray 18, 8 kPa; AGO, tray 28, 13 kPa; the feed, tray 37, 19 kPa; the bottoms and the sump's steam
    20 kPa; the overhead ports at their stage. The profile is near uniform, 0.44 to 0.53 kPa a tray.
  - Read: a port's pressure is a field of its registration, re-derived at the start, so a change needs no format
    change. Energy stays exact either way; today a draw priced at its tray is flashed again 4 to 13 kPa lower at
    its port. `ColumnSolve` prices the feed and the steam at top + j drops where `PortConditions` uses j - 1; they
    agree only because the drop is 0.
  - Options: (a) set at the start from the design's hydraulic total spread over the trays, with the solve on the
    same rule: ports move by +4.6 to +20.0 kPa, no format change, no recompile in the run, up to about 15 kPa off at
    half feed; (b) moved when a table is applied: a checkpoint append and up to 8 island recompiles a table;
    (c) every cycle: every port island recompiles every 5 s. The build thread recommends (a). Put to the owner.
  - Met in passing, not traced: `V3EditorDraft` line 134 never reads its drop field back; the sump's level head is
    in no profile; whether the world's saved point holds its design hydraulics cannot be told without a run.
- 2026-11-27: the owner chose "Set at start". The parent's read before the brief (nothing built, nothing sent):
  - Read: the test world's column saves no clean hydraulic reference. `CrudeUnitPlant` lines 757 and 934 call the
    two-argument `ColumnDesign.of`, and `SizedPlant` (line 541) drops the sized column's layout. A constructor
    template saves none either (`EquipmentNetwork` line 886). So option (a) as put to the owner would move no port in
    the test world: the inventory's candidate is refuted, and the parent's +4.6 to +20.0 kPa rested on it.
  - Read: V3's own stage rule is j - 1 (`V3ColumnProblemResolver` line 238, `V3HeatFeasibility` lines 43 and 52);
    `ColumnSolve` lines 412, 438 and 509 use j. The 23,000 Pa of two tests are fixtures, not the sample's column.
    The inventory's +12.3 kPa for tray 28 is a slip: 27 intervals of 512.8 Pa are +13.8 kPa (computed).
  - Put to the owner: where a column with no saved reference gets its ports' pressures. P1, the saved design only
    (the test world made to carry the sized run's reference; a template stays at the top pressure). P2, from the
    start's own solve (each port registered once when the start's table is applied; every sized column covered).
    In both, the solve takes the feed and the steam at the port's registered pressure, not at a second rule.
  - The fix's brief is a draft (`tmp/port-lines-briefs/WP8-1.md`): its build was not in the owner's approval of the
    read-only step, so it waits for the owner's word.
- 2026-11-27, 21:37: WP7's step 0, the multistage pump's inventory (the build worktree's
  `tmp/wp7-inventory/INVENTORY.md`; nothing built). It corrects the plan (`MULTISTAGE_PUMP_PLAN.md` section 5a):
  - Read by the parent: a casing has two limits, not three: `PumpDesign.MAX_HEAD`, 300 m on the rated head, and the
    sizer's MUST, the bare in-line pump's 2 MPa as 204.5 m against the design head (`Limit` line 117, `PumpSizing`
    lines 138, 143, 287). The build thread's read, not the parent's: the 2 MPa constant bounds no casing.
  - Computed by the build thread: the charge pump with its 20 % spare is one stage (design 212.3 m, rated 194.1 m);
    only the sizer's MUST refuses it. So the parent's "two-stage charge pump" and "14 stages" were wrong, and the
    test world will show no barrel pump. 300 m³/h at 20 MPa on 750 kg/m³ is 2,411 m rated.
  - Sent to the build thread under the owner's approval of WP7's build (`tmp/port-lines-briefs/WP7-1.md`): the
    sizer's row on the casing's own range (the load's head against 300 m times the curve's share at its flow), then
    the charge pump at 1.20 of the run's flow (computed: 19.5 bar). Headless only.
  - Kept by the parent, for the owner's veto: the top as a head, 3,000 m; the stage head at 300 m, so no pump that
    can be built today changes form; the bare pump's 2 MPa, Auto's plunger choice, the motor table and the
    datasheet's power unchanged.
  - Open, the owner's: the speed of a multistage pump (the NPSH rule's 900 to 1,200 rpm with impellers of about
    1.0 m a stage, or 2-pole speed with about 0.4 m and about 10 m of NPSH asked of the suction), and the look.
- 2026-11-27: the owner on the column's ports: "from the start, but the start might be unstable". Taken as the
  choice of the start's own solve and as the approval of WP8's build; the caution is a requirement of the design.
  - Read by the parent before the send: a boundary device whose spec changes is initialised again from the new spec
    (`PhysicalRegistry` lines 556 and 572 to 577), so a re-registration moves a port; with no table the column
    demands nothing of a port (`ColumnOperation` lines 1405 to 1407, 1630, 1697); the start solves the design's feed
    at the set rate, not what the plant delivers (lines 1202 to 1210); line 1410 asks a START solve on a loaded
    running column, so the first table of a run marks the start, not the trigger.
  - The design (`tmp/port-lines-briefs/WP8-1.md`, sent, queued behind WP7's step 1): the saved reference is not
    read; at a run's first table each port is registered once at top + (j - 1) times that table's drop over the
    N - 1 intervals; a refused start, a later table and a restored run move nothing; the solve takes the feed and
    the steam at the port's registered pressure. Before any edit the build thread computes the start reference's
    enthalpy offset against the drift band, the one path by which the move could ask a solve right after the start.
  - Not proven headless: a hold at the port islands' recompile. A loaded world keeps its ports until a restart.
- 2026-11-27: WP7's step 1 (the build thread's report; its branch at `f778ecf92`, not merged, not pushed).
  - Part A, the sizer's head limit on the casing's own range, is built and green (measured: test 2,335 with
    `UnitSizingTest` 58 of 58 after one slip of the test's own, holdGates 51, equipmentGates 342). The row reads the
    load's head against 300 m times the curve's share at its flow; `mostHead` stays 204.5 m and only Auto's type
    choice reads it. Moved, as predicted before the run: `LimitTest` line 35, 2e6 Pa to 300 m; `UnitSizingTest`
    line 81, restated at 320 m. A slip of the parent's brief: the curve's share at 0.70 of the rated flow is
    1.0945; 1.0938 is at 730 over 1,039 m³/h.
  - Part B, the charge pump at 19.5 bar (1.207 of the run's flow, computed; 19.4 bar gives 1.198), stopped on the
    parent's rule: a stream after V-101 moves. Measured from the sample tool's log: V-101 is 0.040 K warmer, H-101's
    duty 14.0 kW lower, the column and everything after H-101 unchanged. Computed: the 15.4 kW of extra shaft work
    warms the crude 0.039 K. The old comment's 1.147 at 18.8 bar was wrong; the method gives 1.143.
  - Decided by the parent, for the owner's veto: 19.5 bar stands (the owner's 20 % spare), on one check before any
    pin is restated: the energy from P-101's suction to H-101's outlet closes within 0.5 kW from the two logs (the
    shaft work against H-101's duty and the brine's enthalpy; the parent expects about 1.4 kW in the brine). The
    premise is not taken on the computation alone: the last one taken so cost 16 pins. Then WP8's step 1 starts.
- 2026-11-27: the charge pump's energy check (the build thread's probe, its worktree's `tmp/wp7-run/energy`; measured).
  - It closes at 0.0 W from P-101's suction to H-101's outlet: P-101's shaft +15,420 W and V-101's power +17 W in;
    H-101 -13,970 W and E-101 -6.5 W; the brine +1,409 W and the charge +52 W out. The parent's expected 1.4 kW in
    the brine holds. The water closes too: 0.0017 mol/s more of it stays in the desalted crude and less in the brine,
    V-101 being 0.040 K warmer.
  - Two failing pins lay outside the parent's set, so the build thread stopped again: E-101's surface, 1,202.7 to
    1,203.4 m² (the crude enters 0.040 K warmer; computed, its end temperatures not yet read), and the column top's
    carbon steel and chromium rate, 8.6202 to 8.6200 mm/a (measured chain: the water reaches the overhead, the top
    pH rises 2.2e-5). The parent's "everything after H-101 unchanged" was too strong: the water moves the overhead.
  - Decided by the parent, for the owner's veto: 19.5 bar stands. E-101's surface is restated only after its mean
    temperature difference is read from the two logs and gives the move. Any further pin is restated only if it lies
    downstream of V-101's temperature or of the water in the oil, moves with the premise's sign and by at most 1 part
    in 1,000, and keeps its tolerance; more than 12 pins in all stops the work.
- 2026-11-27, 22:08: WP7's step 1 is built and green on the build branch (head `6216ab04a`, not merged, not pushed),
  checked by the parent on the diff `f778ecf92~1..6216ab04a`: 12 files; `Load.of` takes the bare pump's 2 MPa, so
  `mostHead` stays 204.5 m; `built` and the row read one share; no tolerance changed; the tree is clean.
  - P-101 stands at 19.5 bar, 1.207 of the run's flow into V-101 at its set (computed on its law): head 212.3 m,
    rated 194.0 m, one casing, 0.35 m bore, 500 kW motor, the flow at 70.3 % of the rated flow as before. The open
    item "P-101 at the limit with 14.7 % spare" is closed. Not seen in a world.
  - E-101's check (computed from the logs' temperatures): its mean temperature difference falls from 56.590 to
    56.553 K, a surface 0.79 m² larger against 0.71 m² measured, inside the pin's band.
  - Restated: 6 pins, 7 values, each by the parent's four conditions: P-101's head (204.0 to 212.3 m) and its path's
    start (18.80 to 19.50 bar); V-101's temperature (122.3 to 122.36 °C), E-101's surface (1,202.7 to 1,203.4 m²) and
    H-101's duty (75.22 to 75.21 MW) by the heat; the column top's carbon steel and chromium rate (8.6202 to
    8.6200 mm/a) by the water. Nothing failed behind a first assert.
  - Measured by the build thread: the selection since `f778ecf92`, test 1,278, holdGates 52, equipmentGates 31; after
    the restatement the sample's classes 39 of 39 and `SampleMaterialsTest` 7 of 7.
  - A slip of the parent's brief stands in a comment of `PumpSizing.share` (1.0938 is not at 0.70 of the rated flow);
    sent back for the next commit. WP8's step 1 has started.
- 2026-11-27: WP8's step A (the build thread's probe, scratch; its worktree's `tmp/wp8-run/stepA/STEP_A.md`;
  computed on the model). It stopped on the brief's rule: the move can be lost on a save.
  - The default crude column's start solve drops 21.35 kPa: 5.76 kPa dry and 15.59 kPa of liquid head. So the feed's
    port goes to 269.7 kPa and the bottoms to 271.3, not the 268.5 and 270.0 the parent gave from the sheet's
    20 kPa. The uniform split stands 1.0 to 1.5 kPa above the solved draws. At half feed the dry part falls to a
    quarter, so the ports stand about 4.3 kPa high there, not the "up to 15 kPa" the parent quoted to the owner.
  - The start's reference: the feed's enthalpy at 638.15 K is 569.6 J/mol lower at 269.7 kPa than at 250.0 kPa,
    0.747 K on its slope, inside the 1 K band.
  - Read by the build thread: a table installed at tick t queues its moves in memory; the edit is submitted and
    applied at t + 1; a world saved between keeps the table and loses the moves.
  - Decided by the parent: no move at a restore and no saved flag. At a restore the table in force may be a later
    one, so a move there would break the owner's requirement and the recorded rule that a loaded world keeps its
    ports. The loss is benign: such a world stands where every loaded world stands. A flush of the pending moves in
    the same tick is taken only if it is one call. Every START job (the first start, a restart, the rebuild after a
    load) keeps the design input's pressure, and only a solve of a taken state reads the port's registered one: so
    the 0.747 K step between two starts never appears. Read by the parent: `DriftBands` lines 82 to 84 compare
    enthalpies, so the port's move does not touch the band. The draws' own solved pressure is a candidate, not built.
- 2026-11-27: WP8's step 1 is built and green on the build branch (head `4b355b385`, not merged, not pushed), checked
  by the parent on the diff `6216ab04a..4b355b385` (11 files).
  - The solve: a job carries the feed's and each steam's pressure; the three lines that used `top + j` drops read
    them. A start (the first, a restart, the rebuild after a load) keeps the design input's stage pressure by V3's
    rule; a solve of a taken state reads the ports' active registrations.
  - The ports: at the first table of a run, at both install sites, each port more than 1 Pa off its stage pressure
    is registered again at it, once; nothing at a restore, at a later table or without hydraulics. The edit is
    queued in the install's tick by one call after the cycles, and a queued event is saved with the world (the build
    thread's read), so only a port with an event already queued at the install can lose its move on a save.
  - Measured by the build thread: the selection since `6216ab04a`, test 2,189, holdGates 90, equipmentGates 5; no
    revision, event or initialization count and no reference moved, as it predicted before the run. Its run test
    moves a void inlet (150 to 253.69 kPa) and a generator outlet (250 to 254.00 kPa) to their stages.
  - Not proven: no world run, so the tick's call and a hold at the recompile are not exercised. Not traced: the build
    thread's first solve fixture, an authored 5 kPa a tray, did not converge in V3; it was replaced by 547 Pa.
  - Asked for, then the thread stops: a run-test case for a port with an event already queued, and the batch
    README's stale open item. WP7's multistage pump waits for the owner on its speed and look.
- 2026-11-27: WP8's closing items are in (the build branch's head `c05bd3d87`, clean, not merged, not pushed): the
  run-test case for a port with an event already queued (the move is kept while the event waits and submitted once
  after it; `ColumnRunTest` 71 of 71, the build thread's run), and the batch README's open items. The build thread
  has stopped; the parent's wake-up is cancelled. Open, the owner's: the multistage pump's speed and look, a second
  world run, a look in a dev client, merge preparation.
- 2026-11-27, 22:59: the owner on the multistage pump's speed: "2-pole speed". Recorded in
  `MULTISTAGE_PUMP_PLAN.md` section 5b; WP7's step 2 is sent to the build thread under the owner's approval of
  WP7's build (`tmp/port-lines-briefs/WP7-2.md`).
  - The form is the BB5 barrel, not an open choice: read by the parent in
    `2026-11-03-rotating-machinery/PUMP_TYPES_REVIEW.md`, the casing rule the owner's BB2 pick rests on puts a
    flammable liquid above 100 bar in a radially split casing and names the BB5 as the hydrotreater charge pump. The
    parent had promised the owner a choice between BB5 and BB3; that is withdrawn, the look is judged on renders.
  - The order: the law's gate first, in a test only (a casing rated 2,411 m in an island at 20 MPa: the build
    thread's read that 2 MPa bounds no casing is proven by nothing yet); then the range (3,000 m), the stages (up to
    300 m each, derived from the head), the speed and the barrel in one commit; then renders and a stop.
  - A figure to correct with the renders: the parent's "about 10 m of NPSH" is the 0.25 m bore's; a larger bore
    asks more at 2-pole speed (a table is asked of the build thread).
- 2026-11-27, 23:17: the owner on the build thread's first barrel: "model looks too bare you have to do it by
  youself", then "find some good reference first".
  - The cause is the parent's brief ("a long plain barrel", seal pots ruled out), not the builder.
  - The build thread is told: no rework of the barrel's drawing; commit step B as the functional base when its gates
    pass (its step A, the law's gate, is committed at `177d3f7a1`: by its report a casing rated 2,411 m raises
    20 MPa with no cap; not yet read by the parent); then stop.
  - References found and viewed by the parent, with the cue list, in `MULTISTAGE_PUMP_PLAN.md` section 5c: four
    makers' BB5 pumps (Sulzer CP and GSG, Flowserve HDO/HSO, KSB CHTR) and a real package's photographs. A fifth
    maker's page asked for a bot check and was left.
  - Next, the parent's own work: the barrel's look on a branch from the build thread's head, in the parent's
    worktree, rendered with `tools/equipment-drawings`, shown to the owner as iso views.
- 2026-11-27: the multistage pump's functional base is committed on the build branch (head `c2da8cc60`, clean, not
  merged, not pushed; the build thread's report, its diff not yet read by the parent): the 3,000 m range in 300 m
  stages, the 2-pole sizer, the build thread's barrel, its tests, three drawing scenes.
  - Its step A, measured by it: a casing rated 2,411 m raises 20.0002 MPa in an island, no cap.
  - Its gates, measured by it: test 2,507, holdGates 51, no failure. One reference it had not predicted: the pinned
    sums of reflective polygons over all pump shapes grew, because three barrels joined the summed list.
  - Decided by the parent: the base goes in without the barrels in the pinned shape list, since the parent redraws
    the barrel. `EquipmentLayoutGoldenTest` (6 of 6) and `EquipmentPipeReflectionTest` (51 of 51) pass with their
    two files untouched, so the present pumps did not move. Owed with the final model: the barrel's layout rows and
    its reflection pins.
  - The build thread has stopped; the wake-up is cancelled. The parent now switches this worktree to a model branch
    cut from `c2da8cc60` (`claude/barrel-pump-model-271126`); this README is next written when it switches back.
- 2026-11-27, 23:38: the barrel pump's model, built by the parent itself (branch `claude/barrel-pump-model-271126`,
  one commit `d7f12cdc1` on the build thread's `c2da8cc60`; not merged, not pushed; no test run on it).
  - What it draws, from the references of the plan's section 5c: the head on a ring of studs with tall nuts, a boss,
    a step against the barrel's flange and a lifting eye; a reduced drive end; forged necks on reinforcing bosses;
    four gusseted feet on capped pedestals tied across; the flanged balance line into the suction neck; two drains to
    a header with hand valves; glands, a seal pot at each end, a larger thrust housing, junction boxes; the lube
    oil's flat reservoir under the barrel, its filter and pump, its line into both housings.
  - Three render rounds with `tools/equipment-drawings` (this worktree's `tmp/equipment-drawings/`, views copied to
    `tmp/barrel-model/`). After the first: a stage shortened to 0.28 of its impeller and 0.03 m, so the hydrotreater
    case's branches stand two blocks apart; the base back to two blocks wide. The owner on the second: "Looks
    right", then, on a crop of the lube line by the drive housing, "not connected". Read by the parent: that line
    ran level with the housing's underside and never touched it; the upper seal line stopped 3 cm short of its
    chamber; the balance line ended at the suction neck's surface; the reservoir had no line to its pump. All four
    are joined in the third round, which also shows the smallest and the largest size without broken geometry.
  - The owner asked for the size basis. Answered: every size follows the duty (the bore from the rated flow at
    3 m/s, the stages from the head over 300 m, a stage's impeller from its head at 2-pole speed, the barrel 2.1
    impellers across). A consequence stated to the owner: the barrel is about 1 m across at every bore, so the
    smallest bore shows a short fat barrel with thin necks.
  - Sent to the build thread: merge the branch, put the three barrels back into the pinned shape list, accept
    their three layout rows, restate the two pump rows of the reflection pins, run the selection; stop, changing
    nothing in the drawing, if a geometry gate fails. The owner's two open questions were not answered and are
    dropped: the nozzle arrangement stays as drawn ("Looks right"), and "a different back model" was never
    explained.
- 2026-11-27, 23:47: the model is merged on the build branch (head `a635e6932`, clean, not pushed), checked by the
  parent: the drawing identical to `d7f12cdc1`, three layout rows added and none removed, the pump's two reflection
  rows restated.
  - Measured by the build thread: test 2,339 and equipmentGates 342, the only failures the five predicted pins;
    `ProcessUnitTest` passes, so the six barrels (2 and 4 poles) pass the nozzle, room and free-block gates as
    drawn. Not run by it: the selection's 5 holdGates classes; asked for now.
  - A correction of the parent to the owner: the barrel pump is 3 blocks wide, not 2 (3 by 3 by 7 for the
    hydrotreater size; the layout rows). Read: `ProcessUnit.centre` makes a width odd, so that the shaft and the top
    nozzles stand on a block centre. The build thread's bare barrel was 3 wide as well.
  - Polygons (the build thread's count from the export): the hydrotreater barrel 2,430 against 1,320 bare and
    1,366 for the BB2; bolts and pipes make most of the gain. Decided by the parent, for the owner's veto: the
    normal view stays (the owner asked for it and has seen it); the small lines leave the low detail
    (`717cb2e50` on the model branch, sent for merge with its one moved pin).
- 2026-11-27: the owner asked "is the test world with desalter running fine now?". Answered: not proven. The one
  world run was before the wait fix, the alarm fix, the charge pump's spare and the column's ports; in it the
  desalter held its set with no gas and the plant fed the column, but the review ended early, the column ended in
  SOLVE_REFUSED and the feed was short at 0.87.
  - The owner approved a second run ("do it"). Sent to the build thread (`tmp/port-lines-briefs/WORLD-RUN-2.md`):
    one headless run of the review world from empty, after the barrel's last pin is committed, alone on the machine,
    the first run's world kept, expectations written before the run, read against the first run's five open points
    and the new parts (P-101 at 19.5 bar, the ports' move at the first table, every later solve). No rerun, no fix,
    no further run proposed.
- 2026-11-27: the barrel's far-view trim is merged and pinned on the build branch (head `470a8cb6f`, clean, not
  pushed; the pin's diff read by the parent). Only the pump's LOW reflection row moved, its pipe count 1,388 to 520,
  as predicted. Measured by the build thread: test 2,339, holdGates 48, equipmentGates 342, the one failure the
  predicted pin. The selection also names the game tests for `PumpDesign`: left to the final lane. The second world
  run has started.
- 2026-11-28: the second world run (the build thread's `tmp/world-run-2/REPORT.md`, read by the parent; build head
  `7f262f7ee`, clean, not pushed). Exit 0, "All 7 required tests passed", one run, no rerun.
  - New against the first run (measured in the log): the review ran its whole length, fed at 6,005 and its end at
    7,605; no hold, no overdraw, no clamp, island 1587 FULL in the save; no NO_FUEL alarm; the feed 714.32 mol/s at
    the end, 1.006 of the design 710.33 (the first run's 355.2 was the step's half share); V-101 at 1,421.0 kPa
    throughout with no gas, full at 5,504 against 6,308, its interface flat from 7,205, the brine flowing.
  - The column: SOLVE_REFUSED once at 6,005 (2.384 MW of pumparound cooling authored against 1.857 MW available; the
    first run's 18.46 against 14.14 MW not traced), then a COMPOSITION solve accepted (table 6,079, applied 6,279) and
    RUNNING on it to the end.
  - The ports, read in the save: feed 270.927 kPa, draws 255.232, 259.882 and 265.695, bottoms and steam 272.671,
    the overhead ports 250.000. Computed by the parent: each is the top plus its tray intervals times 581.3 Pa, a
    drop of 22.67 kPa, so the stage rule holds on every port. No hold at a recompile. The move's tick is not logged.
  - Still wrong, none traced: H-101's burners fire 120.08 MW against a demand of 67.61 MW; the warm step ends on its
    cap in both runs because the charge temperature reads NaN; the plant is not steady at the end (E-101's tube
    outlet still rising, 465.5 to 482.7 K over the last 800 ticks; H-101's absorbed duty falling, 88.1 to 78.3 MW);
    the pumparound coolers' tube duties read 4.0 and 5.9 MW against 13.1 and 21.0 MW booked, and 0 on the third.
  - Not logged: P-101's 1.20 margin (it runs at top speed and delivers the crude valve's set, 159.42 kg/s, at a
    discharge of 1,977 kPa). The wake-up is cancelled; the build thread has stopped.
  - Corrections after the parent read the run's log itself (`icheme-lines.txt`):
    - The firing figures are per cabin and from the warm step only (online 5,604 to 5,704). They compare fuel heat
      with the radiant coil's duty: at warm tick 140 a cabin absorbs 94.7 MW (radiant 63.4, convection 31.3) of
      120.1 MW fired, 79 %; at the cap 68.9 of 113.6 MW, 61 % (computed). So "fires above demand" is not shown as a
      defect; what is open is that the firing lags a falling demand. The fed run logs no firing figure; at 7,605
      the cabins absorb 39.8 and 38.5 MW.
    - Not steady, but settling: the steps between reports shrink (E-101's outlet +10.7 then +6.5 K; H-101's
      absorbed duty -6.7 then -3.1 MW; steam +0.49 then +0.23 kg/s toward the table's 5.96). Computed.
    - The column's drop: the parent told the owner 21.35 kPa with the feed at 269.7 kPa; the save has 22.67 kPa and
      270.927 kPa. Not traced. The ports sit 9, 17, 27, 36 and 39 whole intervals above the top (40 trays); the
      tray numbers were not compared, so the stage rule is consistent with the save, not proven on each port.
    - The desalter's salt removal is not measured in the run. The log holds only the sizer's design line (chloride
      removed 0.901, wash 4.96 %, 24.7 kW) and, in the run, the vessel's status, pressure, temperature, interface,
      water volume and the wash and brine lines' states.
    - The pumparound coolers, the most serious open point: their shell sides are part of the column and read 0; their
      tubes take 3.98, 5.95 and 0 MW, 9.9 MW in all, against 47.3 MW the column books. Where the other 37.4 MW goes
      is not traced.
- 2026-11-28: the owner said "Trace them" (the warm step's NaN and the pumparound cooling gap). Read-only, by the
  parent, in the build worktree at `7f262f7ee` and in run 2's log. Nothing changed, nothing run.
  - The NaN, traced (read): `CrudeUnitPlant.chargeTemperature()` (1499) reads `view(chargeEnd).state()`, and
    `chargeEnd` is the last cell of the charge line (1107). A view's state is set only for a device that is a
    node of its island's graph and not empty (`ViewBuilder` 282 to 284; `FluidView` line 9: "a null state denotes a
    zero-holdup pipe segment"). Which of the two holds for this cell was not checked; the log reads NaN on all ten
    warm lines of both runs. The pipe's temperature is its line
    gauge, `pipeInfo().reading()` (`ViewBuilder` 466 to 470). The same read gives `discharge_kPa=-` on P-101's
    discharge. Its cost in run 2 (computed): the radiant outlets entered the 10 K band between warm ticks 140 and
    160, so 40 to 60 ticks, less the line's lag.
  - The pumparound duty path (read): a cycle books each pumparound's duty into a store between the cooler's shell
    and its tube side (`ColumnOperation.owed`, `owe`, 2038 to 2067). The tube side takes it as a rise of its stream,
    bounded by the draw tray less the approach and by its own wall against the draw liquid
    (`ExchangerRelay.column`, `wallHeat`, 476 to 501). What it cannot take stays owed, up to 12 cycles of the design
    duty (`room`, 2022), then the cycle is cut. A pumparound with no utility side keeps its duty as the column's
    own (`FluidWorldAuthority` 1556). No heat is lost on any of these paths.
  - Coolers 1 and 2: two measurements disagree, not reconciled. The temperatures: the crude enters at 298.15 K and
    159.42 kg/s; H-102's two coils read 404.7 and 404.6 K, flat and above its 403.15 K set, so it adds nothing;
    V-101 holds 394.7 to 394.9 K for 1,600 ticks. Computed (cp about 2.07 kJ/kg K, the parent's estimate, 10 %
    either way): 298.15 to 404.7 K takes about 35 MW; the two pumparounds book 34.1 MW. The duty reading: 3,978 kW
    at three reports running and 5,947 or 5,948 kW, 30 % of the booked. It is the heat of the tube island's last
    interval over that interval's length (`ViewBuilder` 364, 406 to 411). A value that repeats to the kW is a
    steady rate, not a chance slice; why it differs from the temperatures is not traced.
  - Cooler 3: short on both measurements. Its duty reads 0 at all five reports, its outlet 399.7 K against V-101's
    394.9 K. Computed from E-101 (27.4 MW to 482.7 K): the crude reaches E-101 at 400 to 410 K, so cooler 3 gives 0
    to 5 MW of the 13.2 MW booked. Two candidates, not told apart: it has no heat partner, so its duty is the
    column's own; or it has one and its wall passes little, so the heat piles up in the store and the column is cut
    (read in the comments at `ColumnOperation` 1502, not in `ColumnCycle.step`). The save decides all three coolers
    at once: each pumparound's utility sides, their partner and the store's level (booked less delivered).
  - This replaces "37.4 MW not traced" above: 8 to 13 MW of it is cooler 3; whether the other 24 MW is delivered
    (the temperatures) or held in the store (the duty reading) is open.
- 2026-11-28 00:21: the owner said "Run readback". The brief `tmp/port-lines-briefs/READBACK-COOLERS.md` sent to the
  build thread (reused, idle 20 minutes; Opus medium): one print-only readback of run 2's save, the column's utility
  sides, their partners and stores for the three pumparounds, and each cooler tube side's booked heat against its
  flow times its enthalpy rise, with E-101 and H-102 as controls. No code change, no world run. A wake-up at 01:11.
- 2026-11-28: the coolers readback read (the build thread's `tmp/world-run-2/readback/COOLERS.md` and
  `coolers-output.txt`; build head `46df65894`, clean; one run, exit 0; the wake-up cancelled). Save at online tick
  7,627; the two crude islands committed at 7,590 and 7,588, 20-tick slices of 4.0 s.
  - Read in the save: every pumparound has its cooler's tube side as its utility (7, 10, 13), each with its shell
    as heat partner (8, 11, 14), held by the column. "No heat partner" on cooler 3 is ruled out.
  - Read in the save: each store holds one cycle of its duty to six figures (261.867, 420.238, 264.769 MJ). Read in
    the code: a store changes only by a cycle's `owe` and by the tube island's own bookings (`ExchangerCoupling`
    224, 401 to 404), by a load (`FluidWorldAuthority` 159) and by a removed device (2726); the save writes the
    live map (2449); the fence is 0 (`ColumnOperation.fence`, 348). The table's ticks (6,079, applied 6,279) put the
    cycles on ...79, so the last lump was owed at 7,579, inside the islands' last slice, which read the column as of
    its start: it stands unread, and before it every store was empty. Computed: over a cycle each crude side books
    all its pumparound owes, 13.09, 21.01 and 13.24 MW.
  - Cooler 3 is not reconciled on its stream: its whole duty puts the crude at -24.3 kJ/kg (about 430 K) on the
    mean; its outlet node reads -96.6 kJ/kg and E-101's inlet node, the next down the line, -82.8 kJ/kg (405.7 K).
    The store says it took its heat; the two nodes show little of it at the save's instant. A shorter, larger
    burst early in the cycle fits both (candidate). Each side's heat per slice over one cycle decides.
  - What the 30 % reading is (read, computed): the last slice before the next lump. Cooler 1's give-back there is
    24,950 J/kg on 159.423 kg/s for 4.0 s, 15.91 MJ, the rest of a 261.87 MJ lump; cooler 3's lump was gone before
    it. Every report and the save read that same slice, so the figure repeats. The heat arrives unevenly within
    the 100-tick cycle (`ExchangerRelay.column`, 479: all that is due over the slice, less what the ceiling and the
    wall cut). Computed: (lump less the last slice) over four slices is 15.37 and 24.78 MW, 1.17 and 1.18 times the
    duty on coolers 1 and 2, so four slices at one bound and a fifth with the rest; the wall's bound (`wallHeat`,
    491) is the candidate. The split itself is not measured.
  - A check on the read enthalpies (computed): cooler 1's inlet plus its whole duty gives -217.0 kJ/kg; cooler 2's
    inlet node, the next down the line, reads -219.0 kJ/kg (340.8 K), while cooler 1's own outlet node reads 334.9 K
    at that instant. Cooler 2's inlet plus its whole duty gives about 403.6 K; H-102's coils read 404.7 K.
  - The parent's earlier readings withdrawn: "37.4 MW not traced", "a steady rate, not a chance slice" and
    "cooler 3 gives 0 to 5 MW". All three took one slice of an uneven cycle for the whole.
- 2026-11-28 00:32: the owner: "ok finish the fixes and do the merge, you will no longer need my approvals and will
  work standalone". Read by the parent as: this batch only; delegations, design choices, the version and the merge
  into `main` without asking; no push (not named); no dev client. The parent's choices, each open to the owner's veto:
  - Fixed in this batch: (F1) the warm step reads the charge line's gauge; (F2) a pumparound's cooler is owed its
    heat at the duty's rate, not all that is due at once (`ColumnOperation.heatRead`: for a pumparound the heat
    handed over is at most the asked rate times the slice; the condenser's water, the reboiler and the batch still
    keep their rule: their rate sizes a valve and their holds differ); (F3) the review's report prints the
    desalter's salt reading, its four flows, and the burners at every report. Then one third headless world run.
  - F2's place: first drafted as a bound in `ExchangerRelay.column` keyed on the read's stream. Moved to `heatRead`
    before the brief went out: the utility's kind is known there, the relay's key would be off after every reload
    until the draw curves are sampled, and `ColumnOperation` is already this batch's file (the plant lane's hot
    file; `ExchangerRelay` is not in this batch).
  - F2's baseline: the relay's rule is pinned on `main` by `ExchangerRelayTest` (106: the whole due in one slice;
    108 to 111: a short surface takes the wall's heat). The world's split stays computed.
  - F2's trip-wire: it is one commit. A moved reference that is not a pumparound cooler's slice, a hold, or a
    refusal it can reach, in the selection, world run 3 or the lane: revert it, merge without it, carry it as a
    batch of its own.
  - Also in this batch, after the fixes: WP7 step 3 (the sizing page's stages line, the hydrotreater sheet case).
    Still owed to the owner: the NPSH table by bore at 2-pole speed.
  - Option not taken for F2: one rate rule for every column read (it would move the condenser's and the still's
    references on no measured defect). Option not taken: leave the uneven split and only average the display (the
    crude's temperature would still swing down the train).
  - Not in this batch, kept in the build README's open items: the let-down after the desalter's oil port, the
    junction buffers' sizing, the relight's extra firing, the safety valve on a unit desalter, the fuel lend.
- 2026-11-28 00:41: the brief `tmp/port-lines-briefs/FIXES-1.md` sent to the build thread (reused, idle 14
  minutes): F2, F1, F3, the selection, world run 3. A wake-up at 01:31.
  - Candidates, not traced: the pulses as the cause of E-101's 4.0 MW gap between its tube's rise and its booking,
    of H-102's 0.29 MW rise with no firing, and of part of the plant not being steady at the end.

- 2026-11-28 01:06: the fixes built and world run 3 (build thread; `c69506cad` F2, `009ebb418` F1, `6fc0b7610` F3,
  `adb033b69` the run's line). The diffs are as briefed (read). The selection passed with nothing moved (the thread's
  figures: test 149 classes, 1,011 tests; holdGates 3; equipmentGates 5). F2's gate rig runs slices of one cycle, so
  its cut does not bind there; only a world run exercises it in the engine.
  - Run 3 failed: the start stopped at FED at 11,697. 39 round-deadline holds against none in run 2; the column's feed
    swung between 0 and 1.94 times the design (measured, the thread's report `tmp/world-run-3/REPORT.md`).
  - F1 works: `charge_K` is finite on every warm line (394.2, then 545 to 581.1 K); the warm step still ends on its cap.
  - The thread attributed the failure to F2 by the files each commit touches. Not taken, for these reasons. (read) A
    cycle's pumparound duty is its table's per-feed duty times the feed it took (`ColumnCycle` 366 to 371), so nothing
    is owed and F2 is inert before the first fed cycle. (measured) The first three holds (committed 5,388 to 5,397) and
    the 308 kg/s at the first fed tick (5,698) both come before any fed cycle. (read) A round-deadline hold is a job
    answered past the wall budget, 3 s by default (`IslandCoordinator` 58, 864, 877). (measured) Each hold group follows
    a 3 s or longer wait of the server thread; run 2 waited 2 s at the same place and held nothing; the WP6 run's log
    has one such hold, before F2 existed. (candidate) The charge islands' solve near the fill's end stands at the 3 s
    budget, and run 3 fell on the wrong side of it; the cold line at the warm cap and the feed's swings follow.
  - Decision (the parent's, standalone): no revert now; one replay on the same head, alone on the machine (world run
    4), expectations written first. With a clean start and the coolers at 13,093 / 21,012 / 13,238 kW, F2 stays.
    With a hold again before the first fed cycle, or the coolers not at their duties, F2 is reverted as unverified in
    the engine and carried as its own batch. Either way the start's sensitivity to the wall budget is an open item.
  - Withdrawn from the thread's earlier reports (its own correction): the barrels were never put through
    `ProcessUnitTest`'s left-out nozzle and room methods; on a scratch copy with only the barrels both pass.
  - WP7 step 3 and the merge preparation are briefed (`tmp/port-lines-briefs/WP7-3.md`, `MERGE-PREP.md`), not sent:
    they wait for the decision on F2.
- 2026-11-28 01:10: world run 4, the one replay of run 3 on the same code (build thread, `f6b1b870a`; report
  `tmp/world-run-4/REPORT.md` in its worktree; the figures below read by the parent in the run's log). Exit 0, the 7
  required tests passed, no HELD line. F2 stays; FIXES-1 is closed.
  - F2's test, at every report from 5,998 to 7,598 (measured): the coolers' tubes book 13,093 / 21,012 / 13,238 kW (run
    2: 3,978 / 5,948 / 0), their outlets 341.8, 404.5 and 429.0 to 430.5 K; E-101's tube and shell agree within 1.4 %
    (15 % apart in run 2's save). So cooler 3's heat does reach its stream, and the E-101 gap was the uneven delivery.
  - The start (measured): fill 5,497, warm on its cap at 626.9 K (1.25 K under the band), first fed line 166.30 kg/s,
    review end 7,598 at 1.005 of the design feed. H-102 fires 17.6 MW at 5,998 and nothing by 7,598.
  - The desalter, F3's lines (measured): salt 149.2 to 146.4 mg/kg in, 15.6 to 14.5 out, removed 0.895 to 0.901
    (sizing 0.901); crude in 159.42, wash 7.97, oil out 159.47, brine 7.89 kg/s at 7,598.
  - Still moving at the end: E-101's tube outlet (+15.3 K over three reports), H-101's absorbed duty (-9.9 MW), the
    stripping steam (5.74 toward 5.96 kg/s). The column refuses its first solve at 5,998 and accepts a COMPOSITION
    solve by 6,398, as in run 2.
  - Burners: fired over radiant plus convection is 0.88 at 7,598 (computed), so the earlier "firing above demand" is
    the demand line reading the radiant coil alone (candidate, from the numbers only).
  - The wall budget: runs 2, 3 and 4 waited 2 s, 3 s and 2 s between t=5,356 and the fill's end; only run 3 held. That
    the charge islands' solve there stands at the 3 s budget stays a candidate (no job time is logged). Open item.
  - Sent: WP7 step 3 (`tmp/port-lines-briefs/WP7-3.md`).
- 2026-11-28 02:00: WP7 step 3 and the merge preparation (build thread). WP7 step 3 (`ab6327a21`): the Build list
  names a barrel's stages (a new key; a one-stage pump reads as before); the hydrotreater charge from a stream through
  the sizer: Auto picks the 0.20 m bore (0.25 m misses the SHOULD row of 70 % of the rated flow), 9 stages of 290.3 m,
  2 poles, 2,950 rpm, NPSH3 6.51 m at 300 m3/h. Choices taken standalone, open to the owner's veto: "9 stages" stays
  whole though the Build list's Size cell does not wrap (a barrel's line crosses a 320 px glass by 44 px; today's
  one-stage line crosses the 270 px glass by 28 px on `main` too): carried; the datasheet keeps its water rating.
  Merge preparation (`bffa3c9ac` to `60d5e946a`, read): the two readback tests to `tools/load-hold/`; the tutorial's
  desalter lines (own inlets, the interface as a new term, its Controls), shortened to the guide's word limits; the
  translations in two commits (not squashed); 23 code guide chapters at `ab6327a21`; the changelog under
  `[Unreleased]`; the open items sorted. Selection 381 classes green (the thread's figure). Version to write at the
  release commit: 0.38.0 (minor: the unit desalter, the multistage pump, the ports' pressures). The review batch's
  documents go to `main` after the batch, as a documentation-only merge.
  - Sent: the final lane and the release commit (`tmp/port-lines-briefs/LANE.md`).
- 2026-11-28 02:24: the final lane on `60d5e946a` FAILED; the merge is blocked, no release commit (build thread's
  report; figures its own, not yet read by the parent in the lane's files). The test step passed (4,550 tests, 0
  failed), chain-100 exact, the 33 junction lines identical. Failed: the GameTest
  `DenseFluidGameTests.aClosedCarbonDioxideLoopCrossesItsCriticalPointEveryCircuitWithNoHold` (component closure
  0.9965 against 1e-12) and the coking campaign's seed 431 (mass closure: junctions 0.419 to 325.68 kg with no
  boundary flow).
  - The parent's read of the code (not yet tied to either failure): (z4)'s take mints mass inside a solve.
    `StartSeeds.taken` returns the placeholder with an unsized buffer, `arrivingPhases` sizes it on the arriving state
    (`sizeJunctionHoldups`: `holdupTau * rho * area * velocityLimit`), and `PassiveStepSolver.adopt` puts it into the
    solve with nothing booked (its comment cites D46). A buffer minted on an ambient gas and re-minted on a liquid
    gains the density ratio (computed: 325.68 / 0.419 = 777). On `main` a buffer is minted only where an island is
    compiled, before a ledger's origin, and keeps its mass inside a revision.
  - So the batch's placeholder package (the owner's P2 (a), `eee0b6fcf`, `d9ea39117`) breaks conservation as the
    lane's two ledgers define it. It was not seen earlier because the GameTests and the campaign are the lane's alone.
  - Sent: step 0, read-only with one unit probe (`tmp/port-lines-briefs/CLOSURE-0.md`): the mechanism on the
    placeholder rig, both failures tied to it from stored output, what a fix must fit, five options ((a) the take
    keeps the amounts, (b) a placeholder holds nothing and fills from the flow, (c) the donor pays, (d) the mint is
    booked, (e) (z4) leaves the batch), and the rest of the lane's output (34 printed classes, the new hold classes).
  - Rule for the choice (the parent's, before the report): no gate, bound, left-out or watch-seed change; the amounts
    a line holds come through its pipes; if no option fits the existing structure without rewriting an owner decision
    (D46, D55, (z4)), the batch is not merged and the options go to the owner. After any fix: one lane and one world
    run on the final code, and the changelog and code guide lines on the take are corrected.
- 2026-11-28 02:40: closure step 0 read and the fix chosen (build thread's report `tmp/closure-0/REPORT.md` in its
  worktree, `5bfcb025b`; its figures, the code lines read by the parent).
  - Confirmed at unit cost (measured, one probe run on the placeholder rig): in the slice of the take 19.01 kg of
    water appear and 0.8028 mol of nitrogen are deleted with nothing booked (expected +18.99 kg, computed first); the
    next four slices close. Seed 431 tied (computed): its vessels close alone, the residual 325.26 kg is all junction
    buffer, and 325.681 / 0.41906 = 777.2 is crude over nitrogen density (777.1); the baseline without (z4) closed at
    3.7e-16. The GameTest is consistent, not shown (no node print). Nothing else changes a committed junction amount.
  - In the test world the take minted 30.5 to 34.5 t of crude at H-101's passes (the thread's candidate), so run 4's
    start held minted buffers.
  - Options, and the one taken standalone, for the owner's veto. Taken: (a) a placeholder that something reaches
    loses its mark and is a junction like any other; its buffer keeps its amounts, its ambient gas leaves with the
    stream; the take's re-mint is removed. Exact, less code, no format or gate change. Its cost: the line's own
    ambient gas goes downstream once, 1/777 of the liquid buffers' mass, 39 to 44 kg of nitrogen through H-101's
    passes into the column (computed), where the mint before (z4) sent 811.7 kg and the take sent 0: the owner's "no
    nitrogen" becomes "the line's own ambient gas, once". Not taken: (b) a buffer that fills from the flow (the
    complete physics of a line's volume; needs a new junction regime; carried); (c) the donor pays (30 t out of the
    donor in one step); (d) the mint booked as a boundary (mass still created); (e) (z4) leaves the batch (the mint's
    811.7 kg of compressed nitrogen returns).
  - A second lane follows the fix: the parent's choice under the standalone word (`AGENTS.md` allows none without
    the owner), because the merge rule asks the lane on the final code. Then world run 5, expectations first.
  - From the lane's other output (read by the thread, no run): printed lines of 34 classes differ from a baseline 35
    commits before `main`; not stated in the build README with old and new: the crude unit sample's lines (E-101
    clean 847.2 to 721.7, WARM_START 31,956 to 254,008), `ColumnRunTest`'s fence lines, `SampleMaterials` 1.8035 to
    1.9632 mm/y, `SampleReactions` H-101 73.05 to 75.21 MW; flagged: `ConvertersTest` reverse (stored 1,436 to 1,435 L)
    and `InlineFilterLineHoldTest` (junction state mass 1.0 to 997.05). The second lane's report must give each its
    package or "not stated". Campaign: every held seed is on its watch line; cold 6 is E5 where the baseline was
    clean, coking 279 went F to E5.
  - Sent: the fix, the lane, world run 5 and the documents' corrections (`tmp/port-lines-briefs/CLOSURE-1.md`).
- 2026-11-28 02:50: option (a) WITHDRAWN; the merge stays blocked; the choice goes to the owner. The build thread
  built (a) as briefed (uncommitted, kept as a patch in its `tmp/closure-1/`) and stopped on its ring gate.
  - Measured by the thread: the line gate closes at 1.8e-15 and the buffers' nitrogen arrives exactly (0.8027928 mol);
    the ring gate (an empty tank, three fittings behind a stopped pump, the tank charged, the pump started) closes at
    2.7e-16, but the pump never primes: the suction fitting, once reached, keeps its 0.011 kg of ambient gas, the
    inlet reads gas (INLET_WRONG_PHASE, then CLOSED) and every flow stays 0.
  - Read by the parent: a junction's mass is pinned (out = in), so a junction at a shut outlet cannot flood; and on
    this branch the mint leaves an undriven set on its built state (`balanceStarts` 2423 to 2434, WP1's mint
    commits), where `main` gives every junction the balance's state (2319). So removing (z4)'s two commits alone
    ((e)) leaves the same ring on its ambient gas (candidate, not run): the take as built is what primes such a line
    in this batch.
  - The routes by two tests (mass exact; a shut pump's suction floods), each with the owner decision it touches:
    exact and floods: (b) a buffer that fills from the flow (a new junction regime; D46's pinned buffer), (c) the
    donor pays (about 30 t out of the donor in one step at H-101), back to `main`'s mint (unwinds WP1's mint, the
    batch's first-opening hold fix, and P2 (a)). Exact, does not flood: (a), (e). Floods, not exact: the take as
    built, (d) the mint booked, the ledgers restarted at a take; these pass only if the owner rules that a take is a
    mint like a compile's, which changes the conservation rule (D46 extended).
  - Corrections to the 02:40 line: the 811.7 kg of nitrogen is batch 11-24's figure from before WP1's mint commits,
    not this branch's; it is not recomputed. "The GameTest would fail under (a)" and the GameTest's tie to the take
    are candidates, not shown. Run 4 passed on a start that held minted buffers, so no world run certifies any route.
  - Owed table delivered (computed from `Npsh.rated`, `(N * sqrt(Q) / 200)^(4/3)`, at the bore's rated flow, 3 m/s):
    NPSH3 at 2 poles (2,950 rpm) per bore 0.05 to 0.60 m: 1.18, 2.97, 5.10, 7.49, 10.09, 12.86, 15.80, 18.88, 22.09,
    25.42, 28.86, 32.41 m; one stage keeps 2.7 to 3.3 m at its D21 speed (2,950, 2,950, 2,100, 1,500, 1,200, 1,000,
    900, 700, 700, 600, 500, 500 rpm).
- 2026-11-28 09:41: the owner's choice on the routes: "Fill from the flow" ((b)). A line built on an empty vessel
  holds nothing, and what it holds afterwards comes through its pipes. The build tree is clean at `7ed8c58eb` (read),
  the option (a) patch kept in its `tmp/closure-1/`. The first lane's printed moves are attributed by code path in
  its `tmp/closure-1/PRINTED.md` (the thread's table): most are this batch's own packages, not stated in its README
  with old and new; `InlineFilterLineHoldTest`'s junction masses are WP1's mint, not the take; `ConvertersTest`'s
  reverse line is not attributable by reading.
  - Sent: step 0 of the fill (`tmp/port-lines-briefs/FILL-0.md`), no production change: first whether the two failed
    gates can pass unchanged when their lines fill from their sources (an early stop to the owner if not); what sets
    the fill volume (the time factor, the acoustic bound, the built pipe); six readings; probes on rigs with the
    fittings as empty vessels (line, ring, gas, flashing stream, dead end) and the hand-over to a junction as a
    record check; the rule's edges; what the fill does to the review world's start, in ticks. Two candidate designs:
    A, a marked junction solved as an empty bag of its buffer's volume while it fills (the reverse of
    `PhaseActiveSet.emptyingGraph`); B, a filling term on the junction's own row. The parent writes the build plan
    from the report.
- 2026-11-28 10:19: step 0 of the fill reported (the build thread's `tmp/fill-0/REPORT.md`, README `a581ac6cb`; no
  production change, two probe classes uncommitted). Measured on rigs with the fittings as empty vessels: the bag
  law fills a line from its flow with no production change, closure 6e-14 or better (line, ring with a pump, gas,
  flashing stream, dead end); a shut pump's suction floods. No stop: the CO2 loop's and seed 431's sources are
  unlimited (read; the two rigs were not run with the fill). Found on the way: `PassiveIntervalSolver.stateChange`
  counts an empty vessel's after-mass from its 1 m3 ambient state (1.1454 kg), which stalls every empty vessel
  under 0.0255 m3 (measured at factor 1). Computed from run 4's save: the oil line would fill 47.7 t in at most
  1,496 ticks (candidate).
  - The build plan sent (`tmp/port-lines-briefs/FILL-1.md`), design A: a marked junction is solved as an empty bag
    while it fills, inside the step solver. The parent's decisions, made under the standalone word, for the owner's
    veto:
    - D-F1, the volume that fills: the lesser of the mint's rule at the velocity cap (20 m of the pipe at the
      game's time factor) and half the built volume of the junction's pipes. Not taken: the rule everywhere (a
      one-metre line would hold back 10 times its pipes, 87 to 667 kg); the built volume everywhere (the oil line
      321 m3, a fill of about 7,300 ticks).
    - The hand-over: the mark clears when the bag is taut and has stopped filling (net rate times the buffer's lag
      at most 0.05 of its mass), not at the moment it turns taut, which would pin a gas buffer anywhere between the
      ambient's and the line's density by the slice's length.
    - D-F2: the junction's record keeps the bag's internal energy; nothing is booked. Cost (computed): its first
      buffer reads `P_ambient / rho` low against the inflow, 0.024 K for water, 17 K for nitrogen at 5 bar, under
      0.1 K for carbon dioxide at 9 MPa, for one buffer lag.
    - D-F3: a line a source drives at the compile that first builds it is still minted full, free (the charge line's
      16.4 t and the wash line's 0.51 t in the review world, candidates). Once marked, no mint clears or sizes a
      junction.
    - D-F4: a recompile carries a marked junction as it is. D-F5: a filling junction is capped per step as a vessel,
      and the empty-vessel phantom is fixed first in its own commit.
    - The review world's start waits for the line to fill (about 1,500 ticks later than run 4); the caps of its
      steps are restated from computed bounds.
    Order: step 0 (phantom), step 1 (solver, unit gates with a CO2 ring at 9 MPa, a gas line at two slice lengths,
    a one-metre line), a stop for the parent, then the runtime, the start, a second lane and world run 5.
- 2026-11-28 10:51: the fill's step 1 stopped for the parent (the build thread's `tmp/fill-1/STEP1_REPORT.md`; step 0,
  the empty-vessel phantom, is committed as `e5a2a3779`; step 1 is not committed). Measured: 9 of 10 unit gates
  pass, closure at most 3.3e-15 everywhere; a line fills from its flow, a shut pump's suction floods, the pump then
  runs; a one-metre line (1 L fittings) does not stall. Six production files, +151 / -170.
  - A correction of the line above this one: the hand-over rule does NOT hold a gas fitting until it has the
    line's pressure. As built it hands a full fitting over once what it still gains in 1 s (4 s at the game's time
    factor) is less than what it holds. Measured on a carbon dioxide ring charged at 2 kg/s through a valve: the
    fittings handed over with 0.160, 2.065 and 0.166 kg (2.39 kg) where their volumes at 9 MPa would hold about
    63 kg; the ledger still closes. And D-F2's nitrogen figure: measured 23,200 J/kg, not the 18 kJ/kg and 17 K
    computed (the fitting fills hot, 418 K against 298 K); water 101.6 J/kg as computed.
  - The parent's decision, for the owner's veto: the rule stays as built, and the gate's 21 kg per fitting was the
    parent's wrong expectation. A junction's mass is sized by a rule and pinned after it, on `main` as here; it was
    never the line's holdup. No test on one fitting gives the line's pressure in a chain (the first fitting stood in
    a real steady state at 1.07 bar while the next one filled); a test on the whole line would keep every liquid
    fitting a rigid vessel until its line is through (the oil line's 15 for about 1,500 ticks), at a step cost
    nobody has measured. Not taken, carried to the open item on the junction buffers' sizing.
  - Sent (`tmp/port-lines-briefs/FILL-1-STEP1-ANSWER.md`), each before step 1 commits: the CO2 gate restated to what
    the failed GameTest asserts (the ring circulates across the critical point with no hold, closing on every
    slice); step independence on the throttled fill; a marked junction that is carried still empty is never minted
    where a source now drives it (read in the diff: it would be); the readers not yet checked, solute tags first,
    with a tag closure gate through a fill. Then steps 2 and 3, the second lane and world run 5 without another
    stop.
- 2026-11-28 11:09: the fill's step 1 stopped a second time (the build thread's `tmp/fill-1/STEP1_ANSWER_REPORT.md`;
  step 1 still not committed, 7 files, +185 / -170).
  - Measured, passing: a loop like the failed GameTest's (an empty 20 L tank, a pump, a heater, a cooler, four
    marked fittings, charged with carbon dioxide at 9 MPa through a valve) runs 7.3 circuits across the critical
    point with no hold, closing at 5.4e-15 and 9.1e-16 on every slice; salt tags close at 2.1e-16 through a fill
    and across the hand-overs.
  - Read and fixed by the thread: every control edit (a valve toggle, a controller edit) recompiles the island and
    re-mints its junctions with nothing carried, so a valve's opening dropped every mark and every filling
    fitting's contents. The marks and contents are now carried through such a recompile, gated.
  - What that reading also means, a correction of this file's earlier lines: a fitting that has handed over is an
    ordinary junction, and the next control edit re-mints it free on the balance's state, as on `main`. "Holds
    exactly what was delivered" and the fill volume of D-F1 last within a revision. The fill removes the creation
    of mass inside a revision (what the two failed lane gates measure), not the mint at a recompile.
  - The stop: a ring of three fittings with no vessel, charged through a 2 kg/s valve, then shut and its pump
    started. At 0.1 s slices it circulates at 27.47 kg/s; at 0.025 s it is refused (singular Jacobian). The
    thread's cause (the fill's small buffers) is a candidate, not shown: the 0.1 s run holds the same 2.39 kg and
    runs; the hand-over masses agree (2.0649 against 2.0245 kg); the runs part after the hand-over (9 MPa against
    14.1 bar and 243 K at 4 s); its comparison ring on `main`'s mint ran at 9 MPa, not at 14.1 bar.
  - Sent (`tmp/port-lines-briefs/FILL-1-STEP1-ANSWER-2.md`): the mechanism slice by slice, whether 14.1 bar at
    243 K is two-phase, one like-for-like probe, and whether the game's own shut (a recompile) ever leaves the
    ring as the rig has it. Then one of two, without a stop: (A) if a dead-end set of handed-over fittings froze,
    a fitting hands over only when it passes on what it takes, so a fitting with no outflow stays a vessel, gated
    with a liquid chain of 15; (B) if the refusal is the state or the case cannot be reached in the game, no rule
    change and the ring an open item. No set rule and no buffer floor in this batch.
- 2026-11-28 11:17: the fill's step 1 stopped a third time (the build thread's `tmp/fill-1/STEP1_ANSWER2_REPORT.md`).
  - The ring's cause, measured: not the buffers. Once the last fitting has handed over, the interval solver's rest
    gauge reads a dead end of junctions behind a source as at rest, so the ring keeps the pressure of its last
    hand-over: 14.1 bar and 243 K (on carbon dioxide's saturation line, two-phase) at 0.025 s slices, where the
    0.1 s run hands over mid-slice and its remaining steps put the ring at the source's 9 MPa. The refusal after
    the shut is of that two-phase ring. It cannot be reached in the game: the shut is a control edit, the
    recompile mints the ring at the source's state (20.2 kg a junction) and it circulates at both slice lengths.
    The frozen reading can be reached without an edit.
  - The thread built the narrow rule (A: a fitting hands over only when flow passes through it, so a dead end
    stays a vessel). Measured: the ring then agrees at both slice lengths (7.6745 against 7.6748 kg at 43.0 bar)
    and a liquid chain of 15 fittings still hands over one at a time; but the loop like the failed GameTest's
    holds in its first slice (927 accepted and 92 refused steps over 0.0026 s; the tank on the frost line at
    1.61 bar and 192.7 K, three fittings of 4 to 30 g standing as dead-end vessels beside a dry pump), where the
    first rule ran 7.32 circuits.
  - The parent's decision, for the owner's veto: the first rule stays (a full fitting hands over once what it
    gains in 1 s, 4 s at the game's time factor, is less than what it holds). It has no reachable hold, only the
    frozen reading on a dead-end gas line; rule A has a reachable hold in what a player does to charge a loop.
    Open items carried to the build batch's README with their numbers: the frozen dead end and its two candidate
    fixes (the rest gauge; rule A once its frost stall is traced), rule A's stall, a closed two-phase junction ring
    with no vessel as a candidate capability limit, the junction buffers' sizing.
  - Sent (`tmp/port-lines-briefs/FILL-1-STEP1-ANSWER-3.md`): back to the first rule, the gates restated, then the
    step 1 commit, steps 2 and 3, the second lane and world run 5.
- 2026-11-28 11:27: the fill's step 1 stopped a fourth time, on a liquid (the build thread's
  `tmp/fill-1/STEP1_POINT5_REPORT.md`; all 13 unit gates pass on the first rule; step 1 not committed).
  - Measured: `LiquidHighPointTest`'s line (a pump lifting 1.5 bar water over a 24 m high point, a 30 m down leg,
    into an empty vessel or a void) holds at its 8th slice under the fill: 264 accepted and 760 refused steps in
    3.78e-4 s, 479 of the refusals a boundary reopened. The two low fittings fill and hand over; at the high point
    the fitting holds 0.95 kg, the one below it on the down leg holds 0 with 49 kg/s leaving it, the lowest 1.2 kg.
    On `main` (the take) this case passes. It can be reached in the game: it is the test world's charge line and
    the port line of island 1587, reduced.
  - Not known: the mechanism. Candidates (the thread's): an empty fitting on a falling leg passes flow on as fast
    as it is fed and flips between empty and not; the fall through the down leg.
  - The parent's reading, a candidate: a fitting solved as a bag at the ambient's pressure can drain downhill
    before it is full, which a line does not do in this model (a junction line is full bore). If a falling leg's
    fittings never back up, they never hand over, and the line never reaches `main`'s end state.
  - Sent (`tmp/port-lines-briefs/FILL-1-POINT5-TRACE.md`): the trace only, no fix and no rule: the same rig with
    real empty vessels at the fittings; which node and pipe reopen; computed, whether a falling leg can ever fill;
    the count of fittings on falling legs in the review world's oil and charge lines. Then a stop. If the bag's
    law itself fails on a falling leg and a rule on top of it fails too, design A is stopped and the cost of
    "fill from the flow" goes back to the owner with the numbers.
- 2026-11-28 11:38: the trace of the high-point hold (the build thread's `tmp/fill-1/POINT5_TRACE_REPORT.md`, no
  production change).
  - Measured: the same rig with real empty vessels at the fittings holds too (slice 17: 845 accepted and 179
    refused steps; the two fittings on the falling leg enter the emptying set 226 and 251 times and their pipes
    flip between closed and 65 to 84 kg/s). The stand-in holds nine slices earlier because one check
    (`implicit.reopenable`) reads the plain graph while the solve ran on the stand-in graph (479 reopenings).
  - Computed with the code's friction law: a falling leg never fills. A bag stands at 1 atm, the pipe below the
    high point drains about 70 kg/s freely against 38 to 43 kg/s fed. The high point stays at 1 atm and 38.09 kg/s,
    where the full line runs a siphon at water's vapour pressure and 42.8 kg/s. No probe of step 0 had a falling
    leg. In run 4's save the charge line has 5 fittings on falling legs (1 to 18 m) and the oil line 7 (2 to 10 m).
  - So the bag's law does not describe a closed line: it vents every fitting to the ambient.
  - The parent's decision D-F6, for the owner's veto: a fitting that is still filling takes what reaches it and
    passes nothing on, so a line fills in order along the flow, as a front in a full-bore pipe. Its hand-over is
    unchanged. Cost, to be measured: the flow into the line pauses for a step each time a fitting completes. Not
    taken: bags that drain (they hold, and never reach the full line's state).
  - Sent (`tmp/port-lines-briefs/FILL-1-POINT5-RULE.md`): the reopen check on the pass's graph and one audit of
    such reads; D-F6 by the closure the solver already has for a vessel that sends nothing; gates in order:
    `LiquidHighPointTest`, `PortLineFirstOpeningTest`, a tee, the 13 unit gates. If either of the first two holds
    under D-F6, the thread stops, design A is stopped, and the cost of "fill from the flow" goes back to the owner
    with the numbers of the four stops.
- 2026-11-29 19:55 (written a day late; the events are of 2026-11-28 11:41 to 11:47): **design A of "fill from the
  flow" is stopped by the parent, not disproven.** The build tree is back at step 0 (`e5a2a3779`), closed out in
  the build batch's `498fc3963`; the last tree is kept as its `tmp/fill-1/step1-df6.diff`. D-F1 to D-F6 were tried
  and are NOT in the tree: the owner has nothing of them to veto.
  - D-F6 measured (the thread's `tmp/fill-1/DF6_STOP_REPORT.md`): under "a filling fitting passes nothing on" the
    high-point line fills in order and the top reaches `main`'s siphon state (3,178 Pa, 42.80 kg/s); it then holds
    at slice 26, as the fitting below the top turns full (line search stalled at residual 8.87; 21 state-change
    refusals). Not traced, so the cost to finish design A is not known. `main` passes this case in 5 slices.
  - The four stops: (1) a throttled gas ring holds 2.39 kg where its volumes hold about 63 kg (the parent's wrong
    expectation); (2) a vessel-less ring refused at one slice length (frozen by the rest gauge at 14.1 bar; the
    refusal needs a shut the rig made without a recompile); (3) the through-flow hand-over rule holds a carbon
    dioxide loop on the frost line; (4) a line over a high point holds, under the bag's law and under D-F6.
  - A correction of this file's line of 11:10: "every control edit recompiles" is wrong. Read by the thread (its
    `tmp/rescore/STOP.md`, not run): a device edit recompiles (a hand valve or shutoff toggle, a screen edit of a
    valve target, a pump's set flow or a generator, a sensor selection, a governor binding) and the mint then
    sizes the junctions free; a pump started or stopped by its drive, a controller's output, a regulating or check
    valve moving by its own law are slice inputs: no recompile, no mint. So the line buffers are kept across a
    drive start and re-minted across a device edit, on every route.
  - What that does to the routes of 09:40: option (a)'s defect (a shut pump's suction stays gas-bound) was measured
    on a rig that starts its pump with no recompile, which is the game's path for a drive start; the withdrawal
    stands for drive starts. The review world starts its pumps with a screen edit in the same tick, which does
    mint.
  - Still owed before the routes go back to the owner: where the take fires inside a revision in the two failed
    gates and the review world; what the two failed ledgers restart on; whether the engine may raise a recompile
    when a placeholder is first reached (the third route). A reading, sent to a subagent.
- 2026-11-29 20:14: the re-score's reading, by a read-only subagent (`tmp/rescore/REPORT-CDE.md` in the review worktree;
  nothing run). All of it is read, with the candidates named.
  - Where the take fires: inside a solve in all three cases. A compile marks every junction of an island whose
    lowest-id boundary is an empty vessel or a desalter's port; the mint clears the mark only where the balance
    drives the junction's set, and it sees the compiled graph only (drive speeds and port plans arrive as slice
    inputs). The loop GameTest: its ring touches only the empty tank, so the take is that test's common path. Seed
    431: one of 34 coking seeds; the take fired right after a generator's add, whose mint by the rule should have
    stated the line on crude (not explained). The review world: the lines behind V-101's ports, by a port's plan or
    a valve's own law (candidate; run 4 printed no marks).
  - What the two failed ledgers restart on: the GameTest's restarts on a new island id or revision and does not
    check the first interval of a revision; the campaign's checks each interval alone and never spans a recompile.
    So neither sees the free re-sizing of every junction buffer that a device edit or a grow-style revision bump
    makes today, on `main` as here.
  - A recompile raised when a placeholder is reached: there are precedents for engine-raised recompiles (the
    grow hooks, `Reactions` from committed results), but it comes after the reaching interval has committed, and no
    partial interval may commit. Only a take moved into the mint, between two intervals, would pass both gates as
    they are; that needs the arrival held back for the interval that finds it and a mint that sizes the reached
    junctions. It moves where the mass appears; it does not remove it. Not designed.
  - Not known: why seed 431's mint left its buffers on the ambient; whether run 4 took at all and on which
    islands; the cost of a compile in counters.
- 2026-11-29 20:23: the routes put to the owner again, with what the re-score read: every device edit already
  re-sizes all line buffers free, so the choice is whether a line's first fill must still create nothing. The
  owner's choice: "Trace the fill once": stay on fill from the flow, one bounded trace of the slice-26 hold, then a
  report before anything more is built. Not chosen: donor pays; option (a); a refill at a recompile.
  - The trace brief: `tmp/port-lines-briefs/TRACE-26.md` (a fresh thread in its own scratch worktree at
    `498fc3963`, the patch applied, at most three test runs, no fix; Opus high). The app refused to start it on
    this turn, so it stands as a card for the owner to start.
- 2026-11-29 20:29: the trace thread was started by the owner and stopped before its first run: the build
  batch's worktree is gone. Measured: the build session ("Port lines build") and the island 1587 replay session are
  archived, the app removed their worktrees, and with the build worktree went everything in its git-ignored
  `tmp/`: the fill patch (`tmp/fill-1/step1-df6.diff`) and its gate class, the option (a) patch
  (`tmp/closure-1/option-a.patch`), the reports of FILL-0, CLOSURE-0/1 and the four stops, the first lane's output
  and the logs of world runs 3 and 4. Not in the Recycle Bin. The branch `claude/port-lines-and-desalter-unit-211126`
  and its commits are intact (`498fc3963`). Auto-archive is off; the parent did not archive them.
  - Recoverable: the archived session's transcript holds every edit script and shell edit that made the patch.
    The parent extracted the 84 file-changing events of 2026-11-28 10:20 to 11:42 (`tmp/recover-fill/`, read
    only). Sent to the trace thread (`tmp/port-lines-briefs/TRACE-26-RECOVER.md`): replay them in its own worktree,
    three checks against the known diff sizes (+151/-170, +185/-170, +213/-172), then ONE WIP commit on its own
    branch so the patch is in git, then the trace. The reports written with the Write tool are in the same
    extract. Not recovered yet: the option (a) patch (its events are earlier, 2026-11-28 01:00 to 02:49). Not
    recoverable: the lane's output and the world runs' logs (their figures stand in this file and in the build
    batch's README).
  - Lesson: a patch kept only in a session worktree's `tmp/` is lost when the session is archived. Work set aside
    goes into a WIP commit.
- 2026-11-29 20:53: the patch is recovered and the slice-26 hold is traced (the trace thread's report, copied to
  `tmp/trace-26/REPORT.md` here with its dump; one test run).
  - Recovery, measured: the replay of the transcript's 84 events gives the three known diff sizes (+151/-170,
    +185/-170, +213/-172) with the original's per-file counts; it compiles. In git, not pushed, on
    `claude/elastic-mayer-b5688e`: `5e03b33a1` (the seven production files) and `d7344b5db` (`FillFromFlowTest`,
    13 gates, compiled, not run). The run reproduces the old digits (slice 25: 35.359 kg; the hold at slice 26,
    residual 8.8732).
  - The mechanism, measured: fitting 5 fills as a slack bag to 39.154 kg and turns full. Under D-F6 it is a dead
    end, so the line starts to stop: in 41 microseconds the top's vapour pocket collapses, the top goes from
    3.2 kPa to 84.7 kPa, fitting 5 to 196.5 kPa, the flow from 42.80 to 38.93 kg/s. There the hand-over test fires:
    with a lag of 0.05 s it passes as soon as the inflow is under the fitting's mass per second (39.16 kg/s), 91 %
    of the running flow. Fitting 5 is then a junction that opens into the next empty fitting, and the top has to
    flash again from compressed liquid; the vapour-pressure path fails there (the top turns vapour only, the
    down leg's flow law is off by about 1.74 MPa) at every step down to 6e-12 s.
  - So: D-F6's full stop at each fitting, cut short by the hand-over test, ending in the high point's
    vapour-pressure set. Not the vessel's wall law as far as this dump shows (the twin with a real vessel was not run). Computed with the code's pump curve: a real dead head would
    lift the top by 504 kPa and fitting 5 by 582 kPa at each fitting on a falling leg.
  - A fix, a candidate, not built (the thread's): hand the fitting over inside the step in which it turns full, as
    a member of the pass's active set like the emptying set, so the flow never stops; about 40 to 60 lines in
    `PassiveStepSolver.solve` and `PhaseActiveSet.filledResult`, no new law; it removes the rate test and its
    fraction. Not known: whether the high point then keeps its vapour pressure through the hand-over.
- 2026-11-29 21:03: the fix idea tested without building it (the trace thread's run 2, section 2 of
  `tmp/trace-26/REPORT.md`; tree clean at `d7344b5db`). It fails its test.
  - Read: the hand-over test is a flow test, `rho * A * 5 m/s` on the rule's volume (39.15 kg/s for this rig's
    fittings; lower where half the built volume is the lesser).
  - Measured, with the pump sized for a 25 kg/s siphon (under the threshold): fitting 3 and the top hand over at
    the end of the step in which they turn full, as predicted, but each still climbs towards the dead head inside
    that one step (fitting 3 to 450 kPa, its flow from 34.76 to 3.39 kg/s; the top to 215 kPa, 18.07 to 3.30 kg/s).
    The run holds at slice 33, at the top's hand-over: the down leg opens into the next fitting, an empty bag at
    1 atm 18 m below, the top is driven to the 1 Pa floor and the vapour-pressure branch does not fire (no root on
    the down leg's flow law; 41 kPa off at every step size). Fittings 5 and 6 were never reached. So a prompt
    hand-over alone does not carry a line over a high point.
  - Read: a hand-over inside the step needs a term for the mass delivered into the fitting in that step (a
    junction's mass is pinned), a mirror of the emptying set's drain term in the continuity row, the pinned
    flows and the energy booking: about 120 to 180 lines (candidate), not 40 to 60. That is the filling term the
    build plan ruled out as design B.
  - Not run on the D-F6 tree at all: the 13 unit gates (the CO2 loop and the throttled ring among them),
    `PortLineFirstOpeningTest`, the tee, the pinned tests.
  - Where design A stands: five stops; to finish it needs the filling term and a high point that keeps its vapour
    pressure beside a filling fitting, which fails at 25 kg/s and held at 42.8 kg/s only until the next fitting
    turned full. The cost is not bounded. The route goes back to the owner.
- 2026-11-29 21:08: the control of run 2 (the trace thread's run 3, its last; section 3 of
  `tmp/trace-26/REPORT.md`; its tree clean at `d7344b5db`). Measured: the same 25 kg/s rig on `498fc3963`, the take
  as built with no patch, passes: a steady siphon from the first slice, the top at 3,182 Pa, 24.97 kg/s in every
  pipe, no hold in 150 slices, no placeholder left. So run 2's hold is the fill's own: under the take the high
  point's vapour-pressure path stands at this pump; under the fill the hand-over at a state near the dead head
  leaves it no root.
  - Where that leaves design A, for the owner: five stops; to finish it needs the filling term (about 120 to 180
    lines, a candidate) and a high point that keeps its vapour pressure beside a filling fitting; the 13 unit
    gates, the port-line test, the build plan's steps 2 and 3, the second lane and a world run have not run on
    this tree. The cost is not bounded. Option (a) is not a route on its own: its pump never primes on a drive
    start (measured), and a drive start is the ordinary start (read). Donor pays is not read; the take between
    two intervals is read as feasible, not designed, and not exact.
- 2026-11-29 21:12: the owner's choice: "Stop and read". Design A of "fill from the flow" is set aside at five
  stops (its code stays in `5e03b33a1` and `d7344b5db` on `claude/elastic-mayer-b5688e`, not pushed, not for merge).
  Sent to the trace thread (`tmp/port-lines-briefs/ROUTES-READ.md`; a reading, no code, no run, no commit; Opus
  high): two routes against the take as built at `498fc3963`: the donor pays (the take stays, and what it puts
  into the reached fittings is taken out of where the stream comes from), and the take between two intervals (the
  re-sizing outside any interval, as a device edit's mint; not exact). Each against five cases: the high-point
  line, the port line's first opening, a drive-started pump behind a tank that was empty when built, the CO2 loop
  GameTest, coking seed 431 and its unexplained mint. The reading names its own gaps.
- 2026-11-29 21:25: the two routes read (the trace thread's report, copied to `tmp/routes-read/REPORT.md` here; a
  reading of `498fc3963`, nothing run; its verdicts on the cases are candidates unless marked).
  - The donor pays. Read: the take's donor is any node that is not a placeholder; behind a chain of taken fittings
    the debit walks back to the line's source, a vessel or a fixed node (a generator, a port's plan). A fixed donor
    pays by one boundary record; a vessel donor must be debited in its balance and its booking; the existing
    scheduled transfers will not do (they book as matter leaving the island), so it is a term of its own. A donor
    that holds less than the rule's mass gives a smaller buffer (legal: the buffer only sets the mixing lag); the
    take must not wait, since a waiting placeholder is option (a). Energy closes only if the pump's work and a
    heated passage's heat along the chain are booked (candidate). Cases: the high-point line passes (candidate;
    the take's hydraulics are measured at both pumps); the CO2 loop and seed 431 pass (candidates; 431's donor is
    its generator); the drive-started pump passes (candidate); the port line is not known (V-101's port account
    was not read). Size (candidate): 150 to 300 lines in 4 to 6 files, a new term, no saved field.
  - The take between two intervals. Read: no solve can finish today with a reached placeholder untaken; it needs
    a closure of the placeholder's pipes for one interval, a result field, and an engine-raised recompile handed
    the reached set; the GameTest passes only with a revision bump and a cold restart at every arrival. It breaks
    "conservation stays exact in every change" by design. Size (candidate): 100 to 200 lines plus test harnesses.
  - The reading's own gaps: the compile and the driven-set rule (seed 431's mint stays unexplained); the desalter
    port accounts; takes in a refused step and in the changed-arrivals pass; a donor that is running dry in the
    same step; tags and solids; gas at the velocity limit; saves and certificates; whether the take as built
    passes the port line, the ring and the loop at all (only the high-point line is measured).
  - The thread's opinion: read or build the donor pays; it keeps conservation exact and leaves the take's
    hydraulics as they are.
- 2026-11-29 21:47: **the owner's choice: "Build donor pays"** (Route D, in stages with kill gates). Stage 1's brief is
  `tmp/port-lines-briefs/DONOR-PAYS.md` (the thread commits it as `DONOR_PAYS_PLAN.md` in the port-lines batch folder), sent to
  the trace thread (Opus high, reused inside its hour) on `claude/port-lines-and-desalter-unit-211126` from `498fc3963`, a
  commit at every stop. The parent's design choices, each open to the owner's veto: (D1) the take stays an instant
  restatement of the step's start in `adopt` and becomes exact, no Newton row changes; (D2) the payers are the roots of each
  arrival: a vessel or fixed node, through just-taken junctions, walked back through ordinary junctions by flow share;
  (D3) the root pays exactly the buffer's moles and energy field, and behind an ordinary junction the buffer is its roots'
  streams; (D4) the root pays the buffer's whole energy field, a heat side's heat included (read: `delivered` adds only that
  heat, PSS:1502-1530; pump work is not in the arriving enthalpy), option not taken a `HEAT` record at the passage; (D5) a
  vessel root pays at most half of what it holds, its buffers scaled together, never a hold; (D7) one EXCHANGE record at a
  fixed root and one record for the placeholder's ambient; (D8) the solver's own check runs from the pre-take graph with the
  take's records merged; (D10) a rate solve bills nothing. Read while planning: CLOSURE-1's ring holds about 10 kg in its tank
  at the pump's start against 3 x 39.15 kg of fittings, so the short-donor rule decides the ring gate (the reading's "K3
  passes" assumed the tank was not short). Kill gates G1 to G4 (the line, the high-point line at both pumps, the ring, a CO2
  loop on the GameTest's numbers), each with per-interval closure from the dispatched graph; the owner's stop rule: a kill
  gate that holds stops the build, no further rule. Stage 1 certifies neither the CO2 loop GameTest nor seed 431, and does
  not build the port line.
- 2026-11-29 22:25: **donor pays, stage 1: three kill gates pass, the fourth held twice; the build stopped by the owner's
  rule** (the thread's report: `DONOR_PAYS_REVIEW.md` in the port-lines batch folder, branch
  `claude/port-lines-and-desalter-unit-211126` at `e41eaa820`; copies of it, of the expectations and of G4's trace in
  `tmp/donor-pays/`). Measured: G1 the line, the generator pays 19.0123 kg by one EXCHANGE record, 0.80279 mol N2 leaves by
  one FLUSH record, closure 0 / 1.4e-18 (1055.3 / 47.5 before); G2 the high-point line at both pumps, 4 fittings (the first
  is driven at the mint), 156.66 and 156.64 kg from the generator, the slow pump's top 3,181.9 Pa and 24.970701871802497 kg/s,
  the control's digits, closure 1.7e-15 / 3.3e-16; G3 the ring, the tank held 10 kg against 117.5 kg of full buffers, each
  fitting took 1.6667 kg, the tank paid 5.000 kg, the pump primes (49.43 kg/s), closure 4.1e-16 / 5.1e-16. G4 (a CO2 loop
  on the GameTest's numbers; bore, pump and tube sides assumed) holds at slice 11: the first hold was a defect of the new
  code (a seed's trace set the cap to 0), fixed once; the second: the tank, liquid-full at 707.10 kg, is restated at
  665.49 kg (two-phase by expectation) while the pass's seed for it stays the earlier pass's 710.53 kg liquid-only state,
  and the Newton ends on a liquid-full tank at 1.10 MPa, not a CO2 state. The parent's check of the diff (read): `adopt`
  writes a payer's closed state into `inputStates` only, never into the pass's seeds (the brief's D6 did not ask for it:
  the brief's omission); candidates not separated: that stale seed, and the fittings' seeds at 0.90 MPa and 230 K, which are
  the take's own arithmetic. Also read: `bill` clamps a payer's negative amount to zero silently (a conservation hazard if
  it ever fires) and its closure catch does not name `ThermoHold`. Disclosed by the thread: the passes ran with trace prints
  in the tree; the committed tree was not run as committed; the branch is red at G4. Not run: G5 to G7, the pinned tests,
  the GameTest, seed 431, a lane. The term is 290 lines in four files. The gates' own code, read: each asserts its
  placeholders at the mint (2, 4, 3, 4), a take with buffers above zero that the roots paid, and closure from the
  interval's start graph against `result.graph()` with the boundaries and the pump work. G2 at the rig's pump printed
  3,185.5 Pa and 42.7995 kg/s against the reference 3,177.8 Pa and 42.7997 kg/s (the gate's bound is 3,170 +- 60 Pa): not
  shown unchanged, only the slow pump reproduces the control; `LiquidHighPointTest` itself was not run. Put to the owner,
  in this order: (1) a baseline, G4's rig on the take as built, hydraulics only, one run (a new rig's baseline, not a proof
  run with a fix off); (2) only if that passes, the payer's closed state as its seed and one rerun on the committed tree
  without prints, G1 to G3 and `LiquidHighPointTest` in the same run; (3) stop and report either way. Or stop Route D.
- 2026-11-29 22:27: **the owner: "Yes, baseline first".** Sent to the build thread (`tmp/port-lines-briefs/DONOR-PAYS-G4.md`):
  step 1, one baseline run of G4's rig on the take as built (a scratch branch, `claude/donor-pays-g4-baseline-scratch`, hydraulics
  only); if it holds, stop: G4 is then no verdict on Route D. Step 2, only if it passes: a vessel that pays is seeded by its
  closed state, then one run on the committed tree without prints, G1 to G4 and `LiquidHighPointTest`; if G4 holds again, stop
  for good. A dated section in `DONOR_PAYS_REVIEW.md` either way.
- 2026-11-29 22:30: **G4's baseline: the take as built does not hold on the rig** (the thread, one run, scratch `cb8445654`,
  measured): every slice commits whole; the take fires in slice 11 and converges, buffers 27.78, 27.79, 1.00 and 23.54 kg
  (80.1 kg), fittings liquid at 8.26 to 8.29 MPa; the charge stops at slice 12 with the tank at 731.06 kg and 9.00 MPa; the pump
  runs at 27.7 kg/s. It misses the verdict as briefed on the transit count alone: 69 slices after the take are 2.38 transits
  (2.89 s each), the rig is 80 slices long. So stage 1's second hold comes with the debit (consistent, not proven). The
  parent's choice, open to the owner's veto: G4 runs 120 slices (three transits need the take plus 8.7 s), its criteria and
  bounds unchanged; step 2 goes ahead (the seed change, one run on the committed tree). The baseline covers 80 slices: a hold
  or miss after slice 80 is reported as not covered, with no cause assigned.
- 2026-11-29 22:36: **donor pays stops at the CO2 loop gate, for good by the owner's rule.** Step 2 (`82b5392d0`: a vessel
  that pays is seeded by its closed state, two lines in `StartSeeds`; G4 at 120 slices; one run on the committed tree, no
  prints): G4 holds again at the take in slice 11 ("Substep refinement exhausted: Newton iteration limit at residual 2.64;
  active-set pass=2", 5 state-change refusals, 20 Newton limits), the same slice and step family as before. G1 unmoved
  (19.012276959572855 kg, 0 / 1.4e-18), G2 unmoved (3,185.4908 Pa and 42.79948 kg/s after 80 slices; the slow pump's digits),
  G3 5.0 kg paid, pump primes (49.43 kg/s, last digits moved), `LiquidHighPointTest` unmoved at its references (3,177.79 Pa,
  42.79968 kg/s at slice 7; with gas 7,583.19 Pa): G2's 3,185.5 Pa was the same rig read 75 slices later. Established by
  the two runs: on the base the take converges on this rig with no debit (80.1 kg of buffers, not paid); with the debit the
  step holds whether or not the paid tank seeds the pass. No cause assigned. Candidates: the debit takes the tank, liquid-
  full for one substep, back into two phases in the step whose pump flow fired the take, and an instant debit does not
  shrink with the step, so refinement cannot pass it (the parent's reading, not traced); the fittings' 0.90 MPa seeds
  against the debited tank; the bill's closure refusing the full bill (the share was not printed: the slice never
  committed). The batch branch is red at G4 (`333786b56`); Route D is `02cf68b55..82b5392d0` on it; the baseline probe is
  on `claude/donor-pays-g4-baseline-scratch` (`cb8445654`). Evidence copied to `tmp/donor-pays/` here. Not run: G5 to G7,
  the pinned tests, the GameTest, seed 431, a lane. What stands of Route D: exact closure in every interval on the line,
  the high-point line and the short-tank ring, with the take's hydraulics unmoved where the root is fixed.
- 2026-11-29 22:40: **the owner: "Yes, read both".** The routes left from the table of 2026-11-28, put to the owner after
  donor pays stopped: back to `main`'s mint (the only exact route not read: no placeholder, no take, the mint at the compile;
  it unwinds WP1's mint, the batch's first-opening hold fix, and P2 (a)), and the booked take (the take as built, a fixed
  root's record as measured in G1 and G2, any other take a record at the fitting; not exact, it needs the owner's ruling that
  a take is a mint like a compile's). A reading only, no code and no run, by the thread (Opus high):
  `tmp/port-lines-briefs/ROUTES-READ-2.md`, against K1 to K5 with tonight's rig numbers; its report is committed as
  `REMAINING_ROUTES_REVIEW.md` in the port-lines batch folder. Route D's commits and the red G4 stay on the batch branch until
  the owner chooses.
- 2026-11-29 22:50: **the two routes left, read** (the thread, reading only; `REMAINING_ROUTES_REVIEW.md` in the port-lines
  batch folder, batch branch `55069b2c3`; copy in `tmp/routes-read-2/`). Labels as the thread gave them.
  - Route M as read keeps WP1's mint and removes the mark and the take: unwinding WP1 too brings back the 400 Pa crude-train
    mint and `HoldClassWorldsTest`'s hold (read, the commits). So it is option (e) of 2026-11-28: an undriven set keeps its
    ambient N2 (0.045 kg a fitting at 0.1 m; 9 to 51 kg on the port line's 13 fittings, candidate), the owner's "no nitrogen"
    and P2 (a) are given up, about 600 lines leave, format 56's mark bit needs a ruling. K1 not known (the N2-built line),
    K2's hold passes (candidate), K3 and K4 not known, K5 passes (candidate). The parent's note: option (a)'s measured ring
    (a suction fitting that keeps its ambient gas never primes) most likely applies to K3 here too (candidate).
  - Route B, the booked take: the take as built, no vessel debited; a fixed root pays by its EXCHANGE record (measured in G1,
    G2), any other take is one positive record at the fitting, the ambient leaves by FLUSH. About 130 lines leave `bill`,
    about 20 enter. Readers (read): `IslandCertificate` gives the take's interval no certificate and nothing waits on it
    (candidate); `Releases` turns the FLUSH into a gas release of the ambient N2 and counts an EXCHANGE only at its own
    kinds of node; the accounts read only their own nodes. The precedent (read): a same-lines recompile re-sizes every
    junction unbooked, +39.1 kg for a 0.1 m fitting minted on N2 and full of water since (by the rule). K1 passes
    (measured), K2's hold passes (read) and the port account is not known, K3 not known (the ring was never run on the take
    as built with full buffers: 117.5 kg against a 10 kg tank), K4 and K5 pass (candidates on measured hydraulics). It needs
    the owner's ruling that a take is a mint like a compile's: at a vessel root the fill is declared, not paid.
  - Corrected: island 1587's take is 0.7 to 3.2 t on 15 fittings (164.5 and 167.6 kg at the radiant outlets, 49 to 210 kg
    elsewhere, read from WP4's gate); the earlier 30.5 to 34.5 t was about ten times too high (candidate). A 1 kg buffer a
    fitting would mint about 15 kg there; G3 primed on 1.667 kg (measured).
  - Not read or run: K1 under M, K3 under either route, the port account against a take, seed 431's take, saves, tags.
    The thread's opinion: B.
- 2026-11-29 22:55: **the parent's check of the reading, before the owner is asked.**
  - "Back to `main`'s mint" as listed on 2026-11-28 (exact and floods) was not read against K1 to K5 in that form: with WP1
    unwound two holds return (read from the commits, not run); with WP1 kept it is option (e), exact, does not flood. So the
    "exact and floods" cell of that table is now empty: fill from the flow stopped at five stops, donor pays at its kill gate.
  - Island 1587's take: 0.7 to 3.2 t is 15 fittings times the 49 to 210 kg a fitting of WP4's gate rig, a bound and not a
    sum; the world's own island was never measured and the mint goes with the bore squared. Both figures (that and the
    earlier 30.5 to 34.5 t) are candidates.
  - Under Route B island 1587's take is not minted: its root is V-101's outlet port, so it is an EXCHANGE record at a port.
    Read by the parent (`DesalterCut.java` at the batch head): `booked` (402 to 428) sums every EXCHANGE record at a port
    node and `credit` (432 to 454) takes a generator port's from the account by `PortAccounts.take`, each component clamped
    at zero, an overdraw counted and logged (`desalter status=OVERDRAWN`), never held; the plan's bound (`give`, 327 to 343:
    the account over the slice times `TAKE_MARGIN`) limits the flow, not a take's record. So a take larger than the account
    at the first opening is paid as far as the account goes and the rest is clamped: minted, with an error logged. How much
    the account holds at the first opening is not read. The fixed-root record has only run with a generator (G1, G2). K2 is
    the batch's target and Route B's main risk.
  - Still candidates in the reading: "nothing waits on the certificate" of a take's interval, and what a FLUSH release of
    the ambient N2 at a fitting does in game (`Releases`).
- 2026-11-29 23:00: **the owner's ruling: "Yes, it is a mint"** (asked: "Do you rule that a take is a mint like a
  compile's?"). What the owner was told: the take stays as built and no vessel is ever debited; where the line's source is
  a generator or a port the source pays by one boundary record; where it is a vessel the fill is a declared record at the
  fitting, not paid for; the numbers the ruling rests on (the ring 117.5 kg declared against a 10 kg tank, the CO2 rig
  80.1 kg, a recompile's +39.1 kg a fitting by the rule); the port line as the main risk (a charge above the account is
  clamped and logged). Sent to the thread (Opus high, reused): `tmp/port-lines-briefs/BOOKED-TAKE.md`, three steps: (1) the
  ring's baseline on the take as built with full buffers, one run on a scratch branch; (2) a reading of a port root's
  record against its account, then a stop for the parent's choice (a port pays, or a port-rooted take is declared at the
  fitting; no split rule); (3) the build: the take's arithmetic and buffer exactly as at `498fc3963`, no vessel restated,
  one EXCHANGE per fixed root that pays, one net record per taken fitting (no separate FLUSH), its kind chosen after reading
  the two failed gates' ledgers and the certificate; the vessel payer, the cap, the halving and `closeVessel` leave; every
  stored reference unmoved to the last digit. For merge prep: AGENTS.md's "conservation stays exact" needs a line the
  owner approves (a take is a mint, booked). Anything other than "the port pays" differs from what the owner was told and
  is reported as such.
- 2026-11-29 23:04: **the booked take stopped at its first step: on the take as built the ring's pump does not prime**
  (the thread, one run, scratch `64737e205` on `claude/booked-take-ring-baseline-scratch`; `BOOKED_TAKE_REVIEW.md` on the
  batch branch, `6d72163b4`; copy in `tmp/booked-take/`). Measured: every slice commits whole; at the pump's start (slice
  10) the three fittings take 9.7463, 9.7569 and 9.7517 kg (29.25 kg, nothing booked), not the 39.15 kg each expected; each
  stands at 1 atm and 298.19 K, two-phase, 11 to 14 % vapour by volume; the tank keeps 11.000 kg; the pump is CLOSED from
  slice 10 to 17, runs one slice at PUMP_SUCTION_LIMIT (20.10 kg/s, slice 18), then CLOSED to the end; the fittings' masses
  do not change. So K3 fails on the take's own hydraulics, the batch's code since (z4), whatever the closure route; and G3
  under Route D (primed at 49.43 kg/s) was never evidence about full buffers: its 1.667 kg is half the tank over three.
  The line of 2026-11-28 that the take as built is what primes such a line (a candidate then) is refuted on this rig.
  Mechanism not traced. The parent allowed one traced run, prints only, on the scratch branch (the standing mandate; no
  fix): why a taken fitting is two-phase at 1 atm and 298 K (which component makes the vapour and where it comes from),
  why the pump stays shut pass by pass, why Route D's fittings primed (liquid-only by `owned`, or their mass); and, by
  reading only, what `main` would mint on this rig. Steps 2 and 3 of the booked take are not started.
- 2026-11-29 23:10: **the ring's trace: the take fills the fittings with the placeholders' own nitrogen, and the vapour lock
  shuts the pump** (the thread, one run, prints only, scratch `72bd01133`; `BOOKED_TAKE_REVIEW.md` on the batch branch,
  `6b61ce092`; copy in `tmp/booked-take/`). Measured unless marked:
  - Expected: at the pump's start the ring's fittings fill with the tank's water and the pump primes on water.
  - What the code did: the tank held no N2 at slice 9's end (10.000 kg of water). In slice 10 the pass before the take ran
    the pump at 0.0821 kg/s on a suction of placeholder N2 gas; on that pass's point the tank's state held 7.32e-2 mol of
    N2. `taken` reads the donor's pass state (`current.get(donor)`, read), so every arrival brought 7.142e-3 mol of N2 per
    kg; the split at the seed's 1 atm leaves 6.36e-4 mol/kg dissolved and puts 91 % into a gas, 14 % by volume. The buffer
    is then sized at 856.8 kg/m3 and a velocity limit of 28.97 m/s: 9.746 kg, not 39.15 kg.
  - The pump: D16 A's vapour lock (`MoverSuction.vapourLocks`, `DeviceModes.nextMode`, read). The take's step ran at 49.43
    then 42.3 kg/s on a two-phase suction at 84 to 89 kPa; two steps later the lock read the suction fitting at 87.9 kPa
    against a floor of 101.325 kPa (its liquid saturated with N2 at 1 atm): head 0, locked, CLOSED. Slices 11 to 17 the
    same at every solve. Slice 18: floor 98.29 kPa, unlocked for one slice (44.3, 20.1 kg/s), CLOSED again from 19 (the
    3 kPa fall of the floor is not traced).
  - Why Route D's ring primed (read, candidate): `owned` zeroed every component the tank's inventory holds none of, so D's
    1.667 kg buffers held water only; the difference is the N2 left out, not the buffer's mass.
  - `main`, by reading (candidate): no placeholder; the fittings are minted on the empty tank's ambient, 0.045 kg of N2
    each, which washes into the tank when water reaches them; whether its suction then locks is not known.
  - So the take as built draws its composition from a pass point that already moved the placeholders' ambient into the
    vessel: the ambient that "never leaves" (`taken`'s javadoc) partly does, and returns in the take, minted.
- 2026-11-29 23:15: **the owner: "Yes, fix and rerun"** (asked: "Fix the take's fill and rerun both baselines?"). Told with
  the trace: the ruling was given on "the take stays as built", which no longer holds; and the CO2 baseline was not a clean
  control, since donor pays differed from the take by the debit and by `owned` (which kept the line's nitrogen out of the
  buffers), so "the hold comes with the debit" is confounded and the take's pass on the CO2 rig was on a take that
  probably carried nitrogen (candidate). The parent's choice of fix, open to the owner's veto: `taken` reads each arrival's
  stream from the donor as it stood at the step's start, not from the pass point; `owned` is not chosen (it does nothing
  for a source that legitimately holds the ambient's component, a blanketed tank). Sent: `tmp/port-lines-briefs/TAKE-FILL.md`
  (the thread, Opus high, reused): three reads first, then one run on `claude/take-fill-baseline-scratch`: the ring must
  prime, the CO2 rig must run 80 slices with no hold, `LiquidHighPointTest` and `PlaceholderJunctionTest` keep their
  digits; every buffer's composition printed. A failed check stops with no fix; a pass goes on to the booked take's step 2.
- 2026-11-29 23:20: **the take's fill fixed on a scratch branch: both kill checks pass** (the thread, one run, scratch
  `8f446eb1f` with the change, prints `2067b6c45`; `BOOKED_TAKE_REVIEW.md` on the batch branch, `8985b5841`). Measured:
  - The ring primes: the tank's start state is 10.000 kg of water with no N2 (its pass state held 7.32e-2 mol); each
    fitting takes water only, liquid, 39.1538 kg (117.46 kg, the rule's size); the pump runs MOVER_LAW at 49.4309 kg/s from
    slice 10 to 29; every slice whole.
  - The CO2 rig does not hold: 80 slices whole, 27.79 kg/s. At the take the tank's start state held no N2 and its pass
    state 0.8404 mol, which is what the take as built minted into the buffers there (about 0.1 mol over 80 kg, computed):
    the earlier baseline's take did carry nitrogen, a little. Buffers 27.764, 27.779, 1.000 and 25.088 kg against the
    baseline's 27.785, 27.786, 1.000 and 23.542; the fourth is +6.6 %, not traced.
  - The change as built: `taken` reads each arrival from the donor's node in the graph the stage is handed (its state at
    the step's start); a donor taken earlier in the call at its taken state; a donor vessel that held no fluid at the
    step's start delivers nothing (a guard, part of the change: without it an empty tank's ambient would be taken).
  - Fixed roots: `PlaceholderJunctionTest` 5 of 5 and `LiquidHighPointTest` 5 of 5 pass; the four plain lines are identical
    to the digit; the three placeholder lines moved by at most 3e-14 relative (3177.7857732209404 -> ...208445 Pa and the
    like), within every bound. The stored lines were the Route D tree's (`82b5392d0`), not the take as built's: the
    parent's wrong reference in the brief. The parent allowed one base run of `LiquidHighPointTest` on the take as built
    (no full-digit output of `498fc3963` exists any more) to say which side moved them; with every line identical or
    within 1e-12 relative the thread goes on to the booked take's step 2, the port root's record against its account.
- 2026-11-29 23:25: **the port reading, and the parent's choice: a port never pays** (the thread's answers in
  `BOOKED_TAKE_REVIEW.md`, batch branch `357ee01a6`; copy in `tmp/booked-take/`).
  - The reference: `LiquidHighPointTest` on the take as built (`cb8445654`), 5 of 5, full digits recorded. The take's fill
    moves only its three placeholder lines, by at most -3.91e-14 relative, within the bounds; the start-state read moved
    them, not Route D's tree. The 1e-12 condition is met.
  - Read: `PortLineFirstOpeningTest` has no account. The small desalter tests credit 88.6 kg of oil in the first cycle
    against a take of about 6 kg a fitting (candidate; ratio about 0.07). Island 1587 in a world: 0.7 to 3.2 t against
    about 420 kg in a cycle at 83.5 kg/s (candidates; ratio 1.7 to 7.7): it overdraws, `PortAccounts.take` clamps, the
    excess is minted unpaid and OVERDRAWN is logged (asserted zero in `DesalterOperationTest:242-243`,
    `CertifiedReactionsTest:832`, `ColumnTagsTest:222,561`). Energy is debited in full; a taken buffer has no tags, so a
    tagged account keeps the salt of what left (about +7 % salt per kg for the small unit, candidate). `booked` sums every
    EXCHANGE at the port into one gift entry, so `rate` and `room` would read the take as flow.
  - The choice (the parent's test, set before the answers: the account covers the record with margin in every case and
    energy and tags stay right): not met, so a port-rooted take is declared at the fitting and the account is untouched.
    No split rule. **This differs from what the owner was told** ("a generator or a port pays"); it rests on the owner's
    ruling that a take is a mint.
  - Also the parent's, open to veto: only a GENERATOR pays, and only as the direct donor or through fittings taken in the
    same call; the walk back through ordinary junctions (never run under a gate) leaves, and such an arrival is declared
    at the fitting. A gate G5 for a port-rooted take is added. Step 3, the build, is started: the take's fill as its own
    first commit, then the records, the gates, the pinned classes in one run.
- 2026-11-29 23:30: **the parent's final choice of the record: nobody pays; every take is booked at its own fitting.** The
  thread reported two facts while building (read): in the solver a unit's port is a GENERATOR node, told apart only by the
  interval's PortPlan map; and the high-point line is generator, a minted fitting, the pump, four placeholders, so with no
  walk back through an ordinary junction its generator pays nothing, as on most real lines. So "a generator pays" needs a
  walk no gate has run and a lookup that keeps every kind of unit port out. The choice, open to the owner's veto: one
  EXCHANGE record per taken fitting, at the fitting, net (the buffer less the placeholder's ambient); no source is ever
  charged, as at a compile's mint, which is the owner's ruling. This replaces "a generator or a port pays" (told to the
  owner at 22:55) and "only a generator, directly" (told at 23:26): **the owner is told again.** Read by the thread: the
  kind is EXCHANGE (`FluidCheckpointCodec` saves the kind by ordinal, :756, so an appended kind would change state format
  56); both failed gates' ledgers sum every kind (`DenseFluidGameTests` 150-153; the lane's `HoldFuzzTest`, :457);
  `IslandCertificate:133` flags a material EXCHANGE at a node that is not fixed, so the take's interval gets no
  certificate. On the batch branch so far: `217495f7d` (the four production files back to `498fc3963`, Route D's term
  out) and `cbae6c358` (the take's fill, identical to the measured scratch `8f446eb1f`). Every gate now also asserts that a
  fixed node's record over the take's interval is exactly what its pipes carried.
- 2026-11-29 23:39: **the booked take is built; its five gates and seven pinned classes pass** (the thread;
  `BOOKED_TAKE_REVIEW.md` on the batch branch, `4b94bb49a`; copies of it and of the gate class in `tmp/booked-take/`).
  - Commits on the batch branch: `217495f7d` (the four production files back to `498fc3963`, Route D's term out),
    `cbae6c358` (the take's fill), `31f6d90e2` (the booking and the gates), `e4b37547a` (a compile fix of the gates),
    `eb7a66997` (G5's one fix, in the gate's rig: its plan named a pipe where `PortPlan.valve` is a node id).
  - The production change against `498fc3963`, read by the parent: `StartSeeds` 36/8 (`taken` reads the donor's node in the
    graph, `minted` writes one EXCHANGE a fitting of the buffer less the placeholder's inventory, amounts and energy),
    `PassiveStepSolver` 49/16 (`Seeded.takeRecords`, `TakeLedger`, `adopt`, the check from the pre-take graph, the merged
    `Result`), `PassiveNetwork` 5/3 (javadocs); `ConservativeTransport` back to its text.
  - Measured (one run on `e4b37547a`, then the gate class alone after G5's fix): G1 19.012276959572855 kg taken,
    18.989788004310164 kg declared, the generator charged 0, closure 0 / 1.4e-18; G2 156.658 and 156.639 kg, 3185.4908 Pa and
    42.79948 kg/s, 3181.8851 Pa and 24.97070 kg/s, closure 1.7e-15 / 2.9e-16; G3 three buffers of 39.1538 kg, the tank
    charged 1.8e-15 kg, 49.430894223565986 kg/s (the probe's digits), closure 3.6e-16 / 5.1e-16; G4, 120 slices, 81.632 kg
    declared, 27.676 kg/s, 10,286,670 Pa at slice 119 (expected about 10.3 MPa), 3.70 transits, closure 4.5e-13 / 9.8e-16;
    G5 a port-rooted take, the port charged 0, closure 0 / 1.6e-16. Pinned: `PlaceholderJunctionTest` 5/5,
    `LiquidHighPointTest` 5/5, `JunctionWaterTraceTest` 4/4, `PassiveStepSolverTest` 10/10, `DesalterOperationTest` 9/9
    (242-243 untouched), `DesalterFieldWorldTest` 4/4, `PortLineFirstOpeningTest` 3/3.
  - The gates' code, read by the parent: every node's charge by the take is asserted zero, the fittings' records plus
    their ambient equal the buffers, no fitting holds a component its sources did not hold, closure from each interval's
    start graph. G4's component closure, 4.5e-13, is within its 1e-12 bound and the largest of the five.
  - Open: `LiquidHighPointTest`'s printed lines of that run were not kept (a later run cleared the results folder); its
    pass stands, its digits against the take-fill run rest on reading. The parent does not rerun it: the lane prints it.
    Untraced: the CO2 rig's fourth buffer at +6.6 % on the first baseline (candidate: its arrival now reads the donor's
    step-start state, not the heated pass state); the old take's one-slice unlock. Not run: the CO2 loop GameTest, coking
    seed 431, the port line in a world, any lane; no merge preparation.
- 2026-11-29 23:47: **the two failed gates on the booked take: the reads, and the run forms** (the thread, batch branch
  `ce4468369`). Read: no allowed form runs one GameTest alone (`runFluidGameTestServer` filters by namespace only,
  `build.gradle:119-122`; `icheme_dense_test` holds the loop and its three siblings); seed 431 has a single-seed form
  (lane.sh's coking line, :94, with `-PholdFuzzSeeds=431`). G4's take interval closed at 3.9e-16; its worst, 4.547e-13, is
  exactly 2^-41 in a later interval (a rounding signature; the slice and component are not in the stored output). The
  GameTest's ledger counts the fittings' records (every node, every kind); expected cumulative closure 1e-15 to 1e-13 at
  "the charge", where the take falls inside the revision. Seed 431: fittings fed by the generator are taken at 1,374, those
  behind an empty tank at 1,375 or later; the replay prints no records and no marks, so its mint question stays open. The
  `affected.mjs` selection since the first lane's `60d5e946a`, listed and not run: `test` 484 of 677 classes (the seven
  pinned ones, `ConvertersTest` and 474 more), holdGates 11 of 11, equipmentGates 1 of 38, the gametest and campaign steps
  due. The parent's choice: the dense namespace once (four GameTests, the lane's own invocation), then seed 431 alone on
  the coking line; no build change; a failure stops. The lane's rerun waits for the owner's word.
- 2026-11-29 23:59: **the two failed gates on the booked take: the CO2 loop passes, coking seed 431 stops in the tag
  pass** (the thread, batch branch `081f1f813`, `BOOKED_TAKE_REVIEW.md`; each run once). Measured:
  - The dense GameTest namespace, 4 of 4 pass. The closed CO2 loop's checked revision: 30 intervals, no hold, closure
    1.83e-16 (components) / 3.22e-16 (energy) against 1e-12 / 1e-10. Its siblings: 4.7e-16 / 1.9e-16, 0 / 1.9e-16,
    3.4e-16 / 2.4e-16.
  - Coking seed 431 ends at tick 1,377 with an exception, not a hold: `Tag transport: an exchange of amounts at 1,
    neither a scheduled transfer nor a fixed node` (`TagTransport.java:426`, from `PassiveIntervalSolver.solve:117`).
    The take's record is an EXCHANGE with amounts at a junction; the tag pass accepts an EXCHANGE only at a scheduled
    transfer or a fixed node. The unit gates and the GameTests hold no tagged island, so none reached it.
  Read by the parent (the batch head's `TagTransport`, `Releases`, `IslandCertificate`, `FluidCheckpointCodec`):
  - `TagTransport:360`: a node with no stored tags starts at `model.defaults(moles)`. `mintedJunction` writes no tags,
    so a compile's mint carries the default contents, not none (the thread's 'carries none' was `tags == null`).
  - A kind other than EXCHANGE at a node that is not fixed is accepted: positive amounts enter `added[kind]` and are
    booked at the default contents (`:438`, `rhs` `:620-625`); negative ones leave by the `REMOVALS` switch.
  - `Releases.source` is true for FLUSH (a gas release at the node) and false by default; `IslandCertificate:133`
    refuses a certificate for any material record at a node that is not fixed, whatever its kind, unless it is a rate.
  - The codec writes kinds by ordinal (396/408, 756/770). `main` is `abf489f7b` (0.37.3) and its state row says 54:
    formats 55 and 56 are still this batch's alone. `main` has moved since the batch's base `95484a59b`.
  **The parent's choice (standing mandate; open to the owner's veto):** the take's record gets its own kind, `MINT`,
  appended last, and the tag pass books it as any boundary's addition: the minted buffer carries the default contents,
  as a compile's mint does; the ambient leaves whole (`case FLUSH, MINT`). The three tag options, for the record:
  - none: the buffer holds only the tags that arrived (under-states a line's salt for its first transit);
  - the default (taken): right where the source is at the default contents; over-states salt on a line after a
    desalter by the minted kg times (default less actual), once per first fill;
  - the source's own: the physics; not built (the take would have to carry the tag stream).
  Not taken: a clause in the EXCHANGE branch (keys the take by elimination and leaves the buffer diluted, unlike a
  compile's mint); FLUSH (released as gas). Brief `tmp/port-lines-briefs/TAKE-KIND.md`, sent 23:59 to the same thread
  (Opus high): reads of every tagged-only reader first, one commit with the FORMATS row, then
  `PlaceholderTakeClosureTest` with the selection for `StartSeeds` and `TagTransport`, seed 431 alone, the dense
  namespace again (its pass above was on the EXCHANGE form and no longer stands once the kind changes). No lane.
- 2026-11-30 00:22: **the take's record as MINT: seed 431 closes its mass and its tags; its one hold is on `main` too** (the
  thread, batch branch `02e67febf` code, `343282e2c` report; each run once). The parent read the diff: the kind appended
  last (ordinal 10), the take's records of that kind, `REMOVALS` plus MINT and `case FLUSH, MINT` in the tag pass, the
  FORMATS row; 17 lines added, 7 removed. Read by the thread: the removal switch is the only exhaustive switch on the
  kind; `Releases`, `Integrity`, `DesalterCut`, `ColumnOperation`, `Stills` ignore MINT; the certificate counts it as a
  flush; both ledgers sum every kind. Measured:
  - Run 1: 374 test classes (2,327 tests) and 7 holdGates classes (89 tests), 0 failed; the gates' digits as before
    (G1 18.989788004310164 kg, G3 49.430894223565986 kg/s). `ConservativeTransport`'s other loaders wait for the lane.
  - Run 2, coking seed 431 alone: no exception; mass closure 3.3e-16, tags 3.5e-16 (worst: island 33, -3.6e-13 kg of
    1,065 kg); refused 0; end 2,110 with one hold, class e:new: island 40, committed 2,010, 'Newton line search stalled
    at residual 155.6'.
  - The parent's brief said 'no hold'; that was wrong. Read by the parent: `main`'s last lane (the 0.37.3 tree,
    `engine-equipment-tweaks-1a734d/tmp/merge-lane/head/campaign-coking-random-report.txt:191-193`, 34 seeds on 8
    threads) has seed 431 with holds 1, e:new, island 40, committed 2,010, 'wall deadline'; the solute batch's lane
    (`92009e62c`) the same. The hold is the seed's own, at the same island and tick. Its status alone differs from the
    lane's; it is not traced.
  - A moved result: island 40 at 2,010 against the baseline: 76.1 against 77.9 kg/s from the crude generator, tank 26
    518.9 against 528.3 kg, tank 10 45.2 against 42.6 kg (the take's course; candidate). Bound: the campaign's closure.
  - Seed 431's tags are resins and asphaltenes (0.2791 and 0.2525 kg/kg, the thread's candidate figures): a buffer
    minted with no tags would have been crude without them.
  The parent's choice: the hold is taken as pre-existing; the dense GameTest namespace runs once now (its earlier pass
  was on the EXCHANGE form). No traced replay of island 40 in this batch; it is an open item.
- 2026-11-30 00:24: **both gates that failed in the first lane pass on their own on the final tree** (the thread, batch branch
  `967c0ed2e`; code `02e67febf`; documents only after it; the worktree clean). The dense GameTest namespace, run once on
  the MINT form (run id `booked-mint-1130`): 4 of 4 pass, no hold. The closed CO2 loop: 30 intervals, 1.83e-16
  (components) / 3.77e-16 (energy). Letdown 4.7e-16 / 1.9e-16; plunger 0 / 2.0e-16; two nozzles 3.4e-16 / 2.4e-16.
  - Moved against the run on `081f1f813` (bound 1e-12 / 1e-10, met): the loop's energy closure 3.22e-16 -> 3.77e-16, its
    heat 6.97138e8 -> 6.97096e8 J; the plunger rig 15 -> 16 intervals. These islands hold no tags and no reader treats
    MINT at a junction differently from EXCHANGE there (read); the thread's candidate is the GameTest's interval timing.
    Not traced.
  - Not run: the lane (its first run failed on these two gates; a rerun is the owner's word), chain-100,
    `ConservativeTransport`'s other loaders, any world. `main` is at 0.37.3 (`abf489f7b`) and is not merged into the batch.
  - Open, for the owner: the MINT kind and the default tag contents (veto); the AGENTS.md line (a take is a mint, booked);
    seed 431's island 40 hold (pre-existing on `main`, not traced); seed 431's mint question (the report shows no
    records); `LiquidHighPointTest`'s digits on the final tree; no gate of its own for the empty-source guard; the CO2
    rig's fourth buffer (+6.6 %); the old take's one-slice unlock.
- 2026-11-30 00:27: **the parent's checks of the line above, and three corrections.** Read in the thread's worktree
  (`tmp/two-gates/`): run 1's Gradle output ends BUILD SUCCESSFUL for `test` and `holdGates` with 374 classes listed
  (the per-class results of `test` were overwritten by the seed's run; 11 holdGates files, no failure); the dense log
  has the four lines above, 'All 4 required tests passed', no hold; the gate's three added lines assert one MINT record
  per taken fitting.
  - 'The final tree' was too much: it is the batch head before `main` 0.37.3 is merged in. Every pass here goes stale
    at that merge.
  - The moved GameTest figures are run-to-run variation (read, stored lane logs of older trees in
    `engine-equipment-tweaks-1a734d`, `solute-t2-ab78eb` and the batch's worktree): the plunger rig ends at 15, 16 or
    17 intervals from run to run, with energy closure 1.901084402683015e-16 at 15 and 1.9656843581139912e-16 at 16,
    the digits of tonight's two runs; the loop's energy closure ranges 2.1e-16 to 7.5e-16 at 30 intervals. The letdown
    and two-nozzles lines are identical to the last digit between tonight's runs.
  - The salt a default-tag mint over-states on a line after a desalter is not computed in kg: the model's default salt
    was not read. `main`'s compile mint gives every junction the same defaults (`TagTransport:360`), so the option
    taken matches `main`'s behaviour.
  More open items: MINT on a tagged island has no gate of its own (one campaign seed exercises it); no run shows the
  minted tag amounts (the report prints no records; only the closure is measured, and 0.2791 and 0.2525 kg/kg stay
  candidates).
- 2026-11-30 00:34: **the owner: 'Yes, merge main in', then 'do merge prep and merge to main when done, no need to ask
  further'.** The parent's preview of the merge of `main` (`abf489f7b`, 0.37.3) into the batch (`967c0ed2e`), by
  `git merge-tree` with no worktree touched: 47 files changed on both sides, 19 conflict (`NetworkProtocol`,
  `ValveGeometry`, two codec tests, `layouts.txt`, CHANGELOG, INDEX, FORMATS, 11 code guide chapters). Read:
  - FORMATS: `main` changed only the protocol rows (27 to 29); the batch has state 56, shape fields 19, protocol 28.
    No number was taken twice for different content.
  - `layouts.txt`: 157 rows, 5 changed only on `main`, 8 only on the batch, none on both.
  - `main` added no reader of boundary kinds; its solver change is observational (`PipeObservation.ValveWear`).
  The parent's choices (the owner's word covers them; each can be changed before a push): protocol `icheme-30` for
  the two together; version 0.38.0 (a new unit and a solver change); the final lane as part of the merge preparation
  (the skill: it has run once on the final code; the first lane failed on code that is gone); the AGENTS.md line: 'A
  junction built on an empty line is filled when flow first reaches it. That fill is a mint: it is booked as one MINT
  boundary record at the fitting, and no source, vessel or port is charged.'
  Brief `tmp/port-lines-briefs/MERGE-AND-RELEASE.md`, sent 00:34 to the same thread (Opus high; it holds the batch's
  worktree and waits on the compile and the lane): the merge, the preparation brought up to date, the lane once, the
  release commit. The parent then merges into `main` locally. No push.
- 2026-11-30 01:06: **`main` 0.37.3 merged into the batch, the preparation brought up to date, the final lane run once: its
  tests and GameTests are green; the cold campaign holds one seed `main`'s lane does not** (the thread; merge
  `bfb1f9b4c`, preparation `408f9152b`, lane on that commit, report `a17e77989`). Checked by the parent:
  - The merge: 19 conflicts by the plan, no compile fix; protocol `icheme-30`; the merged `layouts.txt` is the union
    of the two sides' rows (144 shared, 5 `main`'s, 8 the batch's); `EquipmentLayoutGoldenTest` and both codec tests
    pass on the merged code. The preparation changed documents only; the AGENTS.md line and its rule in
    `rules/physics.md` are in; no translation gap, no tutorial change.
  - The lane (the thread's figures): test 675 of 677 classes, holdGates 11, equipmentGates 38; 4,554 tests, 0 failed;
    chain-100 exact; the 33 junction lines identical; GameTests 141 of 141; refused 0 on every campaign line.
  - Campaign holds against `main`'s 0.37.3 lane: bundled the same; coking the same (seed 431's island 40); cold: seed
    65 no longer holds, seed 431 holds on the wall deadline (class F, island 42, tick 2,785), seed 6 holds (E5).
  - Cold seed 6, read by the parent in the lane's report: island 39, tick 2,023, committed 2,021, the tick the LNG
    generator (164 K, 5,609 kPa) is placed; junctions 0 and 1 are placeholders, tanks 4 and 7 empty; 'Newton line
    search stalled at residual 1.00001e-9' (65 stalls). The same seed held at this island at committed 2,021 to 2,024
    in nine stored lanes of older trees (2026-11-16 to 11-22, as wall deadline, with the junctions minted and tank 4
    filling) and passes on `main` since. On this tree it is a new hold against `main`, in the batch's own first-fill
    area. Not traced (candidate: the first step's take beside empty vessels under a flashing feed).
  - The lane script fails a campaign only on the harness's exit status (closure, refusals, exceptions); holds on the
    watch seeds are measurements (`compare.mjs`). `rules/measurement.md` 19-21: only a new budget-class hold is
    replayed alone; a worse seed is listed and diagnosed from the lane's trace, not replayed or traced by a run.
  **The parent's choice (the owner: 'no need to ask further'):** cold seed 6 is recorded as a new open hold and does
  not stop the merge; cold seed 431 is replayed once, alone; if it does not hold alone, the release commit follows.
  The merge into `main` stays local and unpushed, so the owner can still refuse it.
- 2026-11-30 01:09: **cold seed 431 holds alone too; both cold holds are the campaign's two known flip seeds at their old
  ticks** (the thread's replay, batch `81b468182`: island 42, committed 2,685, held at 2,785, wall deadline, as in the
  lane). Read by the parent in the stored cold reports of older lanes (23 with seed 431, 22 with seed 6, under
  `.claude/worktrees/*/tmp/`):
  - Cold seed 431 held on the wall deadline at island 42 in 17 of 23, 2026-11-16 to 11-24, four at exactly end 2,785 /
    committed 2,685. The final lanes of 0.36.0 (held at 3,485) and of the solute batch (held at 6,885) had it held, and
    both merged. Clean in `main`'s last two lanes. At tonight's hold the island has no placeholder.
  - Cold seed 6 held at island 39, committed 2,021 to 2,024, in 9 of 22 (as wall deadline; twice at exactly end 2,023 /
    committed 2,021), on trees with no placeholder. Clean on `main` since 2026-11-24. The line above called it 'in the
    batch's own first-fill area'; with these lanes that is too strong: older trees with minted junctions held at the
    same tick. What holds is: this seed's first interval after the LNG generator's placement flips with how the
    junctions start.
  - Both are regressions against `main`'s 0.37.3 lane and neither is traced. Candidates: seed 6 as above; seed 431 a
    step over the 3 s wall budget.
  **The parent's choice:** both are open holds, stated in the batch README; the release commit follows. No trace run
  and no fix in this batch: a held seed's one replay is made, and their diagnosis is a task of its own.
- 2026-11-30 01:11: **the batch is on `main` as 0.38.0** (`945502f4a`, a local merge by the parent in the main checkout, not
  pushed; the batch's release commit `94bd9cf35`, its final report `4b73733f0`). Checked before the merge: since the
  lane's commit `408f9152b` only CHANGELOG, the batch README, the index and `mod_version` changed; no ignored file is
  tracked; `main` was `abf489f7b` and an ancestor of the batch. After it: `main`'s tree equals the batch head.
  Left open by the batch, for the owner:
  - cold seeds 6 and 431 hold on this tree and not in the 0.37.3 lane (the campaign's known flip seeds; not traced);
  - coking seed 431's island 40 hold (on `main` before this batch; not traced);
  - the choices made alone: MINT with the default tag contents, `icheme-30`, 0.38.0, the AGENTS.md line;
  - nothing of the batch has run in a world; the port line and the desalter unit are judged by gates and the lane;
  - MINT on a tagged island has no gate of its own; the empty-source guard has none; seed 431's mint question;
  - the scratch branches `claude/donor-pays-g4-baseline-scratch`, `claude/booked-take-ring-baseline-scratch`,
    `claude/take-fill-baseline-scratch` and Design A on `claude/elastic-mayer-b5688e` are kept, not merged.

## Open items

- Whether the port line's first opening commits on the new branch without (v1)'s re-layout after a device change:
  not measured; WP3's gate decides it (review section 13.2).
- Decided by the owner on 2026-11-27: the start-mode fix and (v1) stay; (z1) is not brought. Not traced: the one
  refused attempt of the burners-out opening; the stall at 120.8 on the continuity row of the last junction before
  the feed valve (review sections 13.5 and 13.6).
- The first merge (P1 (b): WP1 to WP4, no desalter) needs merge prep, a final lane and the owner's merge; none
  is started. The owner on 2026-11-27: "After WP5 and WP6", so no merge prep before the unit and the world run.
- The number reservations (`claude/port-lines-number-reservations`, `81b603468`) are not on `main`; the merge is
  the owner's. `main` stood at `95484a59b` when WP5 was sent, so state 56, shape fields 19 and `icheme-28` stand.
- WP5's follow-ups A, B and C (the history above) are with the build thread; WP6 waits for them.
- Two defects on `main`, outside this batch, for the owner: `ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed`
  fails for GAS_TURBINE 7 × 4 (its climb from 0 to 16.08 m) and `everyNozzleLeavesAFreeBlockForItsPipe` fails for
  COMBUSTION_ENGINE 4 × 1 (measured on `95484a59b`). The lane leaves both methods out for their time ("no failure in
  18 lanes"), so nothing has watched them since. Not traced, not fixed.
- O7, the marching solve: recommended no after step 1 and the trace; the owner's word is open.
- An item of its own, not in the build: a junction's buffer is sized once, on its seed's density and velocity
  limit, so its mixing lag at the plant's flow follows the phase its line first saw (580 kg and 13.7 s on
  two-phase oil, measured; 4 628 kg and 109 s on liquid, computed) and the excess of the line's bore over its
  flow (69 times on island 1587's two-phase seed, 545 on liquid). Review section 13.1.
- The combined start is a prototype's result (the scratch rule, the coils' limit set by hand); WP3's and WP4's
  own code has not run.
- Not printed: 0a's and variant (a)'s buffers. Why 0a stood on its set point 5 ticks after its opening is a
  candidate (fired from the first tick, buffers adopted hot).
- Before WP2: the owner merges `claude/port-lines-number-reservations` into `main`, the build branch merges
  `main`, and the owner approves the package. Read on 2026-11-27: `main` is at `95484a59b` (state format 54,
  facts schema 37, `icheme-27`); of the local worktrees' branches only the four reviewed desalter branches, the
  logo branch and the MATLAB tool are ahead of `main`. Whether a session with no worktree here holds a lane is the
  owner's to say.
- The heater plan's H1 (a coil's in-step heat bounded at its duty, F3) is open; O6 does not cover it.
- Not decided, not needed for the plan: why the second regulated balance does not converge (review, section 12).
  The feed valve opening without regulating at pass 2 is answered: it stands (`standing` true, measured in step 0),
  and a standing valve is shut or open, never regulating (read, the start-mode block).
- The scratch worktree `island-1587-replay-scratch-fe08fc` stays until the owner says it may go (it holds the saved
  world's copy).
- The new branch from `main` (O9): seven "keep" commits apply to `main` in sequence (`git apply` on a scratch
  index, the plan's section 4); none is compiled or run there.
- The refinery and simulator practice of sections 3.2 and 5 is named from memory, not read in this session (review,
  section 9).
