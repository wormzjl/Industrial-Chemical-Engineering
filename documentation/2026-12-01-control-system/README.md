# Control system: review and standard model (2026-12-01)

Purpose: one control system for sensors, actuators, local controllers, the DCS and plant power: every reading a tag,
every set value a handle, every controller a program of function blocks; a composition sensor; an electrical
substation; a graphical Program page; a tutorial chapter.

Status: **Merged into `main` 2026-12-03 as 0.39.0** (`2924945ec`, not pushed). Briefs 1 to 25 are in: the core model, the
Program page, the composition sensor, the own controllers of valves, drives, generators, heat sides and in-line
movers, the DCS console (Flowsheet, Tags, Trends), Hand and alarms, the substation, a column's set points, the Field
Guide's chapter, the display wall, the test world's control yard, the heat units' duty mode removed, the performance
task and the long run. Verified by three lanes on 2026-12-03 (4 776, 1 803 and 224 unit tests with no failure,
chain-100 exact, 159 of 159 GameTests on the merged tree, no campaign seed that no earlier lane held) and a test
world run of 72 000 ticks with no hold. **Nothing of the batch has been seen in a client.** What is open is under
"Open items", first list. Every decision D1 to D9 has the owner's word (plan section 15); the decisions the main
thread took alone on 2026-12-03 are in the history lines of that day, each open to the owner's veto.

Lane: flowsheet and control (`runtime/control`, the new `science/control`). Class of brief 1: STRUCTURE.

## Documents

- [CONTROL_SYSTEM_PLAN.md](CONTROL_SYSTEM_PLAN.md): the review of the nine existing control paths, the research on real
  DCS practice, the standard model, regulation without PID and its hacks, the block library, the user interaction, the
  built-in controllers, the composition sensor, the substation, the worked cases, the work packages, the decisions.

## History

- 2026-12-01: review of `runtime/control`, `runtime/power`, `runtime/instrument`, the drives and the heat control;
  research; the design written. Branch `claude/controlling-system-standardize-fe51b9`. No code, no test run.

- 2026-12-01: owner, "all need physical connection": hack H7 withdrawn and D7 decided (no link without a cable); the
  substation redrawn with incomer and feeder terminals, each metered and switched, so it reads power only at itself.

- 2026-12-01: owner, "Data cable" for a motor and its machine; then "start by prototyping the controller". Design sheets
  of the controller's screen from `tools/heat-gui-renders/ControlPrototypes.java` (nothing built): the Program page in
  the simulator's frame with case 1 and case 2, the small windows, the Simple page, the block list; both themes. The
  sheets are in the worktree's `tmp/control-prototypes/` until the owner picks; no Gradle run, no test.

- 2026-12-01: owner on the first five sheets, "Yes, continue". Sheets 06 to 11 drawn: the reading and handle lists, the
  Templates page, the Alarms tab, a control valve's and a motor's own Control tab, the DCS's Loops and Tags pages. Not
  drawn: the DCS's Handles, Alarms, Equipment and Power pages, the substation's page, the composition sensor's page.

- 2026-12-01: owner, "Build core model". Brief 1 written (the pure model `science/control`, the handle catalog, the
  box's loop as a template program; STRUCTURE, references exact; no cadence, format or packet change) and a sub-thread
  started on it (Opus xhigh, its own worktree). The briefs stand in the main thread's worktree,
  `tmp/control-briefs/BRIEFS.md`: the session's hook refuses writes to the main checkout's `research/`.

- 2026-12-01: brief 1 built (sub-thread, branch `claude/control-core-96751c`): `eeb94a922` the pure model
  `science/control` (8 classes); `804e9256e` the handle catalog (`ControlOutput`, `ControlOutputs`, `HandleWrite`; one
  map of handle writes into `ControlPlans.commit`); `ae027bf87` the box's loop as a template program
  (`ControlTemplates`, `HoldLaws` as the regulator; statuses, orders and numbers kept); then this code guide update.
  Tests by `affected.mjs select`, task `test` only: 23 classes, 226 tests, all passed (new: `ProgramCompilerTest` 13,
  `ScanTest` 22, `SearchLawTest` 7, `ControlPurityTest` 1, `ControlOutputsTest` 7, `ControlTemplatesTest` 4). The
  GameTests and the campaign (due: `ControlLaw` changed) are left to the final lane.

- 2026-12-01: owner, "Merge it": brief 1 merged into the batch branch (`8362e3f4a`, no test run on the merge). Owner,
  "Send it": brief 2 to the same sub-thread (a delayed wire's reader at the first scan takes the output its source
  block's cells stand for; shaft power, shaft demand and electric power as equipment channels, `Sensor.Kind.POWER`,
  `Sensor.Unit.WATT`).

- 2026-12-01: owner, "Approve both": D5 (control store baseline 7, saved programs) and D1 (the hacks H1 to H6 and
  H8). Brief 3 written, not sent: a box's saved program (`ProgramFacts`, format 7, the cells saved with it), its run
  beside the simple form (today's laws for a native pair, the search law for any other hold, one status a box), and
  the queued program edit. No packet, no GUI, no cadence change; a box without a program stays exact. Design choices
  of the main thread, open to the owner's veto: a box keeps its settings beside its program (no template matching);
  a built-in controller's program gets its place with package 4; scan on change is brief 4.

- 2026-12-01: brief 2 built (same sub-thread and branch): `6c88578f3` a delayed wire with no stored output reads what its
  block's cells stand for (refined in a follow-up commit to `Block.standing` on the present cells, so a BELOW compare stands
  on and loaded cells are read; a seal-in latch starts and holds); `0405afcfd` the power channels
  (`Sensor.Kind.POWER`, `Sensor.Unit.WATT` appended; `shaft_power`, `shaft_demand` beside every shaft speed,
  `electric_power` beside a no power alarm with a store, on a generator and an in-line mover; `SELECT A MEASUREMENT` by
  `ControlLaw.regulated`; a beacon thresholds one in kW). No format number, packet layout or protocol change.

- 2026-12-01: brief 2 reviewed by the main thread (the diff and the report read; the stored results not read) and
  accepted. Owner, "Send as designed": brief 3 sent to the same sub-thread. Owner, "Merge brief 2": `d7d0839c2` merged
  into the batch branch, no test run on the merge.

- 2026-12-01: brief 3 built (same sub-thread and branch): `cddba2300` a box's saved program (`ProgramFacts`);
  `54afccc91` control store format 7 (the baseline; a panel's `program` and `cells`; corpus `control-7-*.snbt`, a new
  `control-7-program`); `2c6c44c8c` a box runs its saved program (`ProgramRun`, claims shared with the simple form, the
  valve write shared through `ControlLaw.write`; the compiler raises a plain number a later pass gives a dimension);
  `355de9294` the queued program edit (one revision a cadence for a box's settings and program edits, live refusals in
  words); then `ControlProgramGameTests` (compiled, not run) and this code guide update. Tests by `affected.mjs select`,
  task `test` and one `equipmentGates` class, all passed; GameTests and the campaign left to the final lane.

- 2026-12-01: brief 3 reviewed by the main thread and accepted: the diffs of `ControlLaw`, `HoldLaws`,
  `ControlService` and `ControlFacts` read (a box without a program takes the same path), `ProgramRun` read whole, the
  stored results of the last run read (`ProgramRunTest` 11, `ProgramEditTest` 5, `ProgramFactsTest` 12, all passed) and
  the logs of the earlier runs. Owner, "Merge brief 3": `cc30dd9a5` merged into the batch branch, no test run on the
  merge. Not seen in a world.

- 2026-12-01: brief 4 written, not sent: scan on change (H1). A box decides at the coordinator's decision point after
  a commit of an island it reads or acts on (a third hook, `Controls`, before `shafts.decide()`); the 100-tick cadence
  stays for edits, publications, beacons, equipment channels, time blocks and boxes that are not `CONTROLLING`. Plans
  are kept by box. It touches two hot files of the runtime lane (`IslandCoordinator`, `FluidWorldAuthority`). Left out
  on purpose: the output dead band (H4) and the level law's horizon floor, each the owner's option with numbers.
  Owner, "Send brief 4": sent to the same sub-thread.

- 2026-12-01: brief 4 built (same sub-thread and branch), scan on change (hack H1, owner D1): `06f446e9b` a program's
  bad handle signal reads NO SIGNAL (a dead tag with HOLD: `NO SIGNAL · LAST SETPOINT`, as a simple loop); `d04efeff5`
  the due rule (`ControlDue`: commit, facts, heartbeat, start); `a1f59906a` the wiring (the coordinator's `Controls` hook at its
  three decision points before the shaft trains, `published` marks the committed islands, `ControlService.decide`, the
  plans kept by box, a program's scan over the seconds since its last, three counters) and this code guide update.
  Review of what moved (BEHAVIOUR; no law, number in a law or saved format changed):
  - Every loop's decision instants. Old: every online tick that is a multiple of 100, on the reading last committed
    before it (up to 100 ticks stale, 20 s of process time at the time factor 4). New: the decision point after each
    commit of an island the box reads or acts on; the plan is in force for that island's next slice. Bound: the delay
    from a committed reading to its decision falls from at most 100 ticks to 0.
  - A native flow, pressure or heat loop's steady state and its transient after a set point edit: unchanged (the solve
    holds the target; edits still land at the cadence).
  - A level loop: a decision at each commit of its island, each with the same law; the correction a decision is
    elapsed / horizon of the error, the horizon at least the cadence's seconds, so at most 1, as before. Steady state
    unchanged; its recovery after a disturbance may be faster by up to one cadence (no reference number).
  - A still's, an on/off loop's and a column feed loop's decisions: at the cadence on an equipment channel (heartbeat),
    at commits on an installed sensor. A diverter's: at the cadence only (its outlet is a topology edit).
  - A plant at rest: a certified island does not commit, so its boxes on installed sensors do no scan.
  The end-to-end test on a headless world was not built: no unit test builds a `FluidWorldAuthority`, which the control
  service, its hosts and the instrument service read (see the brief's report). GameTests not run (the final lane's).

- 2026-12-01: brief 4 reviewed by the main thread and accepted: the two hot files' edits read (the hook, its three
  calls before `shafts.decide()`, the wiring, one marking line), `ControlDue` read whole, the diffs of
  `ControlService`, `ControlPlans` and `ControlLaw` read, the run logs read (all ending in success). The brief's
  statement that a headless world rig exists was the main thread's error: it had searched for the class name and not
  read the tests. Owner, "Merge brief 4": `be6e79e52` merged into the batch branch, no test run on the merge.

- 2026-12-01: owner, "Approve both": D2 and D3. Then four answers (recorded under Open items): volumes at the process
  temperature and pressure, a dedicated sample tap now, the sheets approved, the reservation waived. Brief 5 written,
  not sent: the Program page (package 3) for a new sub-thread: the program edit and press payloads on a new wire
  number, the view's program with the last scan's values, the draft with undo, the diagram, the panel, the palette,
  the pickers, nine templates, the two forms in `ControlPanelScreen`, the renders from the shipped classes.
  Found for the composition sensor (*read*): `HydrocarbonModel` already gives each compound's partial molar volume in
  a phase, so a compound's volume share at process conditions can be `n_i V_i / V_phase`, exact in the model, with no
  rule for a dissolved gas and no ideal-mixing step. The main thread's choice for package 2, open to the owner's veto.
- 2026-12-01: brief 5 built (sub-thread, branch `claude/control-page-5f7d4a`), the Program page, seven commits:
  `caf5bfe4f` the wire (`ProgramEdit`, `ProgramPress`, protocol `icheme-31`) and the view's values and handle holders;
  `dec23d431` the draft, the editor and the templates; `c9014e717` the diagram; `6b0e42c69` the frame, palette, panel
  and pickers with their gate (`ProgramPanelColumnTest`); `3ec8f47e6` the page in `ControlPanelScreen`
  (`ControlProgramPage`); `0d9cbd4b4` sheets 01 to 07 drawn from the shipped classes at four sizes, light and dark,
  and the fixes they showed; then these documents. Differences from the approved sheets: no Power family and no
  Alarms page (not in the batch); the Simple page keeps its one column with the page keys added; the pickers are the
  panel's choices, not a table; the hold's law note is not shown. Tests: the classes
  `affected.mjs select` picked, through a copy of it that strips comments (the icheme-31 bump otherwise picks
  through `MachineDuty`'s javadoc); no GameTest run, no dev-client check.
- 2026-12-01, brief 5 review fix: a Table block's points are typed and shown in the client's units, each column by its
  dimension (x: what is wired to the input, a plain number while nothing is; y: the table's output), kept in SI; a
  line over the points names both units. Sheet `05-table` shows it.
- 2026-12-01, brief 5 second review: the page's defects fixed in six commits (e93e120e7 bugs 1 to 7 and 21, 07d1e4a52
  draft safety 11 to 13 with 16, 17 and 20, 9808e862e pending and refusals 8 and 9, adeb080c1 per-frame cost 10,
  0c3ac74c9 the resolved handle 14, 5400b0a40 items 18 and 19). Each visited box keeps its draft in `ProgramSession`;
  the view carries the handle the law resolves for a box's settings (display only, no protocol change). Item 15 left:
  the page takes edit rights as the simple form does (`mayBuild`); a CHANGED answer cannot tell no access from a moved
  program without a new server word.
- 2026-12-01, brief 5 item 22 (owner decision D8): a box's program holds 128 blocks (`Program.LIMIT`, was 64), and the
  wire cap follows it, `ProgramFacts.WIRES` = 3 x 128 = 384 (256 refused full programs of 2- and 3-input blocks); limits,
  no format number. A built-in controller's limit becomes 32 (not built yet; plan section 4 says so). A 128-block row of
  the view is up to 47 kB on the wire and 233 kB by `readNbt`'s 2 MiB accounting; the 32-row page is the open item.
  Sheet `07-full` shows a full program: Fit draws a block 21 px wide at 944 by 524 and 10 by 5.6 px at 464 by 254,
  where the least zoom (0.2) leaves the program 110 px tall in an 88 px well.
- 2026-12-01, brief 5 third review: item 25 `72db06b9a` (`record.init.gradle` stops a `-PlaneTests` run that would run a
  whole task), item 24 `1478c264e` (Fit shows the whole program, down to zoom 0.08), item 23 (decision A): a DCS sends
  its selected box (`control_select`, under `icheme-31`); only that row carries the program and values, every row
  `holdsProgram`; the Program page shows the kept draft or waits until the program arrives.

- 2026-12-01: owner, "Start it": a new sub-thread started on brief 5 (`control-page`, Opus high, its own worktree, cut
  from the batch branch).

- 2026-12-01: the composition sensor's look, from references (an in-process Raman probe's product render, Endress+Hauser
  Rxn-41, looked at; retractable assemblies through a ball valve and extractive analysers, text only). Three sketched
  directions shown (`tmp/control-design/analyser-pick.html`). Owner: **A, the retractable lance** (flange, ball valve
  with its lever, retraction tube, head), and the tap **on the shell's side, in the liquid** (drums: front, low,
  reachable from the ground; floating-roof tank: its grade-level service area; sphere: a dip probe on the top platform).
  Cue list: a long slender line; a round flange; a ball valve body with a lever; a retraction tube with two collars and
  a tie rod; the family's head with the letter A; one cable from the head's bottom entry.

- 2026-12-01: the sample tap built in the game geometry, **not committed and not gated** (it waits for the owner's
  word on the look): `EquipmentInstruments` gives every reservoir a `sample_tap` probe (`Quantity.COMPOSITION`; standing
  drum: front shell, low; lying drum: the +X side below the axis; tank: the grade-level service area; sphere: a dip
  probe on the top platform, since a sphere's low shell cannot be reached), `InstrumentGeometry.lance()` draws the lance
  (0.46 m from the wall to the head, the tip 0.25 m inside), `InstrumentWiring` leaves the side tap out of the shared
  baseline's centre so it joins the row by its own branch. Drawings rendered (`tmp/equipment-drawings/analyser-tap`,
  wiring unresolved none) and one sheet shown to the owner (`tmp/control-design/sample-tap-built.png`: profile,
  close-ups, the place on each shape). Still to do there: the `sample_tap` mount name, the pipe form, the client
  renderer, the layout table and the equipment gates.
  The `control-page` thread asked how to run its tests: the `icheme-31` bump made `affected.mjs select` pick 502 of 699
  classes, about 455 only because `MachineDuty`'s javadoc names `NetworkProtocol.VERSION` (*read*: the user scan of a
  changed constant reads raw source text, comments included). Answered: no filtered list; fix the scan (comments
  stripped, literals kept) in a tools-only commit and run what `select` then picks.
  The volume law checked on real states before the readings' brief (*measured*, `tmp/control-design/VolumeLaw.java`,
  methane, n-hexane, toluene and water at 320 K 5 bar, 400 K 20 bar, 300 K 1.2 bar): the tangent's partial molar
  volumes are the equation of state's kernel only. Their sum gives the gas and the oil liquid's volume within 0.004 % to
  0.13 %, and the aqueous liquid's 19 % to 20 % too high: a phase's volume also holds the model's water volume
  correction (`WaterShare`, *read*). So the entry above, "`n_i V_i / V_phase`, exact in the model", was **wrong**. The
  rule goes to the owner as options with these numbers (Open items).

- 2026-12-01: owner, "Looks right" (the built sample tap), and volume rule **B** (Open items). The tap gated and
  committed. `affected.mjs select --since HEAD` picked 234 classes for its three files (test 196, holdGates 3,
  equipmentGates 35), run once through the lane's filter file: one failure,
  `DesalterInstrumentsTest.aDrumKeepsTheProbesTheWrenchFits`, which pins a drum's probe names (now with `sample_tap`);
  the layout table did not move (it holds no probes). That test edited and `SampleTapTest` added (one tap on every
  drum, tank and sphere of the layout test's shapes at each heading; a side tap level, in the vessel's lower half, the
  head a lance's length out and the tip inside; a sphere's a dip probe from the top; no unresolved wiring), the two
  classes run: 4 tests pass. Not run: any GameTest; nothing seen in a client. Brief 6 (the composition sensor's
  readings) written with rule B and its expected numbers on a real three-phase state
  (`tmp/control-design/VolumeRuleB.java`), not sent.

- 2026-12-01: owner, "Start it": a new sub-thread started on brief 6 (`control-analyser`, Opus high, its own worktree,
  cut from the batch branch at `f8bb41a51` or later). Two sub-threads now hold the machine's two Gradle lanes
  (`control-page`, `control-analyser`): the main thread runs no Gradle until one of them is idle.
  Its first finding: brief 6 said the simple form offers no POWER tag; it lists one and refuses it when it runs
  (`ControlLaw.regulated`), and `ControlPanelScreen` reads the kind into `ControlColumns.Variable` by name, so a new kind
  without its constant there throws in the screen (*read*, checked by the main thread). Answered: a composition tag is
  listed and refused in the simple form as a POWER tag is; the thread adds the constant; a test holds every kind's name.
  Found beside it (*read*, `ProgramRun.pair`, `ControlOutputs.resolve`): on a still's pot and a column's feed a Hold is
  a native pair whatever the tag's kind, so a composition (or a power) held there was refused. The main thread's rule,
  open to the owner's veto: in a program a pair is native only where the simple form's law regulates the tag's kind;
  any other tag is held by the search law on any handle. The thread makes that one change in `ProgramRun` and states
  the tests that move.

- 2026-12-01: the `control-page` thread fixed the selector (`dfb2981ed` on its branch, tools only: a changed constant's
  users are scanned with comments stripped). Its report: picks 558 before, 447 after; no pick names `MachineDuty`; the
  nine network classes that use `NetworkProtocol.VERSION` in code keep their reason. The 447 are 215 loaders of
  `IslandCoordinator` (brief 4), 183 readers of `en_us.json`, 9 of `ControlFacts`, 8 by the deterministic math scan, 4
  own sources: no load set was saved on the branch since `main`, so every class counts again, though 261 passed at its
  code. It asked: run all 447, or save its closing run into the shared load map first. Answered: save into a private
  copy of the map (`LANE_MAP`, in its own `tmp/`), select again, run what remains once; the shared map is not written
  by a sub-thread; `LanguageFilesTest` and `UnitTextTest` are left out by the translation rule.

- 2026-12-01: `control-analyser`, steps 1 to 3 committed on its branch (`9454d10c0`, `1cc8cf024`, `660088e29`). Step 1's
  251 picked classes ran: 1674 tests, one failure, `AccessoryStoreCompatTest.everyCorpusImage`, which reads the corpus
  folder from `src/` and met step 2's image, added while the run was going (its report; not a defect of step 1). For
  steps 2 and 3 the selector picked 625 classes, 608 of them because brief 6 put the evaluation in
  `FluidThermodynamics` and its counter in `SolverDiagnostics`. The main thread's error in the brief: it named two files
  that most of the suite loads, for an addition no existing test can see. Answered: both files go back to their content
  at step 1; the evaluation is a pure class in `runtime/instrument` on `HydrocarbonModel`'s public `prepare`, `carry`
  and `tangent` (*read*), its counter there; nothing under `src/` changes while a test run is going. The answer is
  queued behind the thread's running turn: it may start the 625-class run before it reads it.
  Accepted from its step 1: one line in `ControlPanelScreen` (`case FRACTION -> ""` in the unit symbol's switch, which
  the compiler demands); it is merged against the Program page's version.

- 2026-12-01: `control-page` could not save its closing run: its runs used the filter file without `-PlaneRecord`, so
  no load log exists (its report; the map copy is made, nothing written to the main checkout, and `src` and the build
  files are unchanged since the closing run at `0d9cbd4b4`). Answered: no run of the 447; by a script, the picks less
  the closing run's classes with a stored pass later than that commit, less the two translation classes (about 186
  expected), run once, recorded, and saved into its private map. The 261 of the closing run keep no load set. The
  briefs' common rules now say: record every larger run and save it into a private map copy.

- 2026-12-01, 20:53: `control-analyser` had steps 1 to 7 committed (`dffc65493`) and none of the main thread's answers:
  a message to a session whose turn is running waits until that turn ends, and its brief told it not to end its turn.
  So it ran steps 2 and 3's 628 picks with the thermo edits in (3924 tests, one failure, `EquipmentInfoCoverageTest`
  wanting a tutorial line for the item model of step 5, since added: its report) and was about to run 362 more. The
  main thread stopped its turn (`stop_session`; its work was committed) so the three queued answers run: the simple
  form and the native pair rule, the thermo files back to their content, then one select and one run for all of it.
  Lesson for briefs: a thread that needs a decision sends the question and ends its turn.

- 2026-12-01, 21:02: `control-page` reported brief 5 finished: 8 commits on `claude/control-page-5f7d4a`, tip
  `dfb2981ed` (steps 1 to 7, then the selector fix), not merged. Its runs: step 1, 345 classes, 2143 tests; the closing
  run, 261 classes, 1636 tests; the 188 classes with no stored pass, 1184 tests, recorded and saved into its private
  map; no failure. No GameTest ran and nothing was seen in a client. Its stated differences from the approved sheets:
  no Power family and no Alarms page (not this batch's brief); the Simple page keeps one column with page keys; the
  pickers are choices in the panel with server paging; a tag shows its ID only; below 480 wide the panel lies over the
  palette; no hold law note. The main thread's review: the wire and the server's side read in full (`ControlNetwork`,
  `NetworkProtocol` icheme-31, `ControlService`, `ControlLaw`, `ProgramRun`, `ControlPublication`), no finding: an edit
  and a press are queued with the edits and answered on the cadence; a press is pending in the box's memory and makes
  the box due. Sheets 01, 04, 05 and 06 looked at from 320 to 944 wide (copies in `tmp/control-design/page-sheets/`,
  four shown to the owner). The client's classes (about 3300 lines) were judged by their tests and the sheets, not
  read line by line; `ControlProgramPage` (919 lines) has no test. One finding sent back to the thread: a Table's
  points are typed in SI while every other entry is in the client's units. One question to it: below 480 wide the
  footer has no Undo and Redo keys.

- 2026-12-01: owner, "Review it": a subagent (Opus high, fresh brief, read only, runs nothing) reviews the Program
  page's client classes line by line at `dfb2981ed`, from an export of that commit in `tmp/control-page-review/`.

- 2026-12-01, 21:12: `control-analyser` reported brief 6 built: 12 commits on `claude/control-analyser-a0e64d`, head
  `8f43c30b7`, not merged. Steps 1 to 8, then the main thread's three answers: `945f86305` (a pair is native only on a
  kind the simple form regulates), `b6491ba7d` (`ControlColumns.Variable.COMPOSITION`), `7ef29836d` (the thermo files
  back to their content, the evaluation in `runtime/instrument/PartialVolumes`), and `8f43c30b7` (the item's guide
  line). Its runs (its report): section 6.3's tables hold within 1e-5 through the direct call; 357 classes, 2226 tests,
  two failures: `LanguageFilesTest` (it waits for the translation commit) and `TutorialTextTest` (a guide line of 19
  words, cut to 14, that class rerun alone and passing; the other 261 readers of `en_us.json` were not rerun, a cut by
  hand that the final lane covers). A volume channel costs one evaluation a row (3 a vessel), none again at the same
  committed tick. No test result moved with the `ProgramRun` change. Not proven: the simple form's refusal through
  `ControlLaw.decide` (no unit test builds a live authority); no GameTest (compiled only), no regression step, nothing
  seen in a client; the item's icon is the temperature probe's face.
  The main thread's review: read in full, no finding: `CompositionReading` (rule B as decided), `PartialVolumes`, the
  `Sensor` diff (channels, their saved form, `readComposition`: a pipe without flow keeps its value, the same tick is
  not evaluated twice), `InstrumentService`, `ControlInput`, `ControlHosts`, the `ProgramRun` change, the renderer; the
  thermo files' diff against the base is empty. Not read line by line: the tests, the GameTest, the screens' no-row
  edits. Sent back, one commit: `ControlPublication.sensorLocation` finds a composition input's mount by its sensor's
  mount (it showed at the host block), and the unused `ProgramRun.SELECT_A_MEASUREMENT` goes.

- 2026-12-01, 21:25: both follow-ups are in, both diffs read by the main thread.
  `control-page`, `ecc75a690`: a Table's points are typed and shown in the client's units, each column by its
  dimension, with a line naming both units (`x °C, y kg/s`), kept in SI; sheet `05-table` looked at; its 265 picks ran
  recorded, 1690 tests, no failure. Its answer on undo: below 480 wide the footer leaves Undo and Redo out, Ctrl+Z and
  Ctrl+Y still work for a player who may build, and nothing on that page says so (open: a hover that is drawn there).
  `control-analyser`, `71a2d9fd8` and `75a791f8a`, now the branch's tip: `ControlPublication.mount` places a composition
  channel at its sensor's sample tap, the unused status constant is gone; 34 picks ran recorded, 292 tests, one failure
  in the new test's own made-up mounts (a probe depth of 0), fixed and that class rerun. Brief 6's branch is final; the
  merge waits for the owner's word. Brief 5's branch waits for the subagent's review of its client classes.

- 2026-12-01, 21:20: the subagent's review of the Program page's client classes (at `dfb2981ed`; it read the eleven
  builder classes and `ControlProgramPage` whole) returned 20 findings; most sit in `ControlProgramPage`, the class with
  no test. Confirmed in the code by the main thread (*read*): a pick on an unpicked Tag takes the reading's first
  dimension and not the template's (a level template's 50 % becomes 50 m); the client's check before Apply lets a
  template's unpicked placeholder through; the Simple key is off for a reader, who cannot go back; typed text is kept
  across a unit key and a box change; numbers between 0.001 and 1 show one or two significant figures and write the
  rounded value back; Revert drops the undo history without a confirm; a click on a connected input pin unwires it.
  The reviewer's reading, to be checked by the thread: the tiles are hit-tested in another rectangle than they are
  drawn in; Limit, Compare and Ramp entries lose their unit while any part of the draft does not compile; a press and
  a pending Apply show no pending state; the switch to Simple hides a refusal; the diagram, the catalog and a full
  compile are built every frame; a DCS's change of box discards a draft; "Open as diagram" picks a heater's outlet
  where the server's law would run nothing; edit rights by `mayBuild()`; four small ones; and the tests' gaps. All 20,
  with the missing Ctrl+Z hint, sent to `control-page` as a second review round: fix by group, check each first, report
  each as fixed, false or left. Brief 5 is not ready to merge.

- 2026-12-01 (the `control-analyser` thread's own line): brief 6 (the composition sensor's readings) built on `claude/control-analyser-a0e64d`, one commit a step
  (9454d10c0 kind, unit, sample tap mount, `AT` label; 1cc8cf024 up to four channels a saved fact, accessory row of
  `FORMATS.md` and a corpus image; 660088e29 the shares and rule B's partial volumes, section 6.3's tables reproduced;
  811bf8f2e readings and one control input a channel, read in `FRACTION`; 193166ce0 the item; 0265df342 the lance on
  the vessel, no device-screen row; dffc65493 a GameTest, compiled only). Partial volumes cost one evaluation a row and
  committed state (`SolverDiagnostics.compositionEvaluations`), none on a repeat of the same tick. Not run: any
  GameTest, the regression chain; nothing seen in a client. The simple form refuses a composition through
  `ControlLaw.regulated`, as a power, and the panel lists it (`ControlColumns.Variable.COMPOSITION`). Answers of
  the same day: in a program a pair is native only on a kind the simple form regulates (`ProgramRun.pair`), so a
  composition holds a still's reflux through the search law; the partial volumes moved out of the solver's files into
  `runtime/instrument/PartialVolumes` (`FluidThermodynamics` and `SolverDiagnostics` as at 9454d10c0).

- 2026-12-01, 21:28: owner, "Merge brief 6": `claude/control-analyser-a0e64d` at `75a791f8a` merged into the batch
  branch as `6a21b5670` (one conflict, this file's history, both sides kept). No test run on the merge; the merged tree compiled
  (main, test and GameTest sources). The count of partial volume evaluations is `PartialVolumes.evaluations()` (the
  thread's line above still names the first form's `SolverDiagnostics` counter, which does not exist).

- 2026-12-01, 21:40: the owner's four last decisions. D4: the substation's only limit is its rated power. D8: **128**
  blocks a box and **32** a built-in controller (the plan had 64 and 16; the Program page is built on 64: the change is
  sent to `control-page`). D9: **the DCS's trends come into this batch**; the Sequence block, the program copy item,
  redstone in and out, forcing a tag, and design pressure with trips stay later. D6: "I'm only making an example,
  research about real control cases": three searches, kept short. What real plants do, with the sources:
  a fired heater's outlet temperature controller sets a fuel gas flow or pressure controller (a cascade), the feed
  flow feeds forward, and low and high fuel pressure overrides act through low and high selectors
  (https://www.chemengonline.com/fired-heaters-best-practices-for-the-control-of-fuel-gas/ ,
  https://www.thechemicalengineer.com/features/practical-process-control-part-18-fired-heaters-part-2/ );
  a tray temperature is corrected to a base pressure by a straight line, the pressure-compensated temperature, about
  3 °C/bar at a column's top in the worked example
  (https://www.thechemicalengineer.com/features/practical-process-control-part-14-pressure-compensated-temperatures/ ,
  https://www.ogj.com/home/article/17241555/technology-new-simpler-equations-calculate-pressure-compensated-temperatures );
  on a crude unit the furnace's outlet temperature is a constrained or economic variable of a multivariable controller
  and cut points are inferred from the flash zone's temperature, pressure and steam
  (https://www.ogj.com/general-interest/companies/article/17233746/japan-refiner-implements-crude-unit-multivariable-controller ).
  Not found: a published scheme that resets a furnace's outlet set point by one straight line. So case 3 of the plan
  is now the pressure-compensated temperature, the sourced linear correlation, with the furnace as its variant (the
  outlet set point following the flash zone's pressure, the main thread's reading of the same physics, not a cited
  scheme). The plan's sections 4, 9, 11, 12, 14 and 15 carry the decisions and rule B.

- 2026-12-01, 22:20: `control-page` reported its second round, tip `de550feb5` (ten commits since `ecc75a690`). Its
  record: findings 1 to 14 and 16 to 21 fixed, by group; 15 left (the page takes edit rights as the simple form does,
  and a CHANGED answer cannot tell no access from a moved program without a new server word); each visited box keeps
  its draft (`ProgramSession`, with its test); the view carries the handle the law resolves for a box's settings.
  Item 22: `Program.LIMIT` 128, and `ProgramFacts.WIRES` 384 = 3 x 128 (256 refused programs inside the block limit:
  its call, the smaller change, accepted). Its new finding: a row of the view carries the box's program and last
  values, up to 47 kB on the wire and 233 kB by `readNbt`'s 2 MiB accounting at 128 blocks, so a DCS page of 32 full
  programs cannot be decoded by the client (about 9 such rows fit; at 64 blocks about 18). A fitted 128-block program
  at 464 by 254 is cut at the top and the bottom (sheet `07-full`, looked at): Fit stops at the least zoom.
  **A rule was broken in its last run:** its filter file kept the `PICK` prefix on each line, no line matched, and the
  whole `test` task ran (704 classes, 4495 tests, 18 minutes; all passed but `LanguageFilesTest`, which waits for the
  translation commit). A whole task is the final lane's alone; the result is saved in its private map only.
  The main thread's review: the round's server changes read in full, no finding; the fixes of 1, 3, 4, 6, 12 and 13
  spot-checked in the code. Sent back, a third and last round: the view carries a program and its values only for the
  box the page shows; Fit fits the whole program (below the wheel's least zoom if it must); `record.init.gradle`
  refuses a filter file that gives a running test task no filter, or holds a line that does not parse.

- 2026-12-01, 22:31: `control-page` reported the third round, tip `efa8007b0`. Its finding on the way: the server's
  menu did not know which box a DCS page shows (the selection was the client's alone), so the main thread's "the
  client asks nothing new" was wrong. Decided: a new client-to-server message `control_select` (menu, box) under
  `icheme-31`, the batch's own number, not on `main` yet; the server takes a box the menu reaches, else the selection
  stays, and replays the cached view. Only the shown box's row carries `program` and `values`; every row carries
  `holdsProgram`. A page of 32 full 128-block programs: 53,943 B on the wire and 267,561 B by `readNbt`'s accounting
  (cap 2,097,152 B); before, about 7.46 MB (its numbers, from its test). Fit shows a full program whole, down to a
  zoom of 0.08; the wheel's range is unchanged. `record.init.gradle` stops the build at configuration on a line that is
  not `<task> [!]<filter>` and on a test task with no line; both refusals were shown, no task ran. One recorded run of
  42 picks, 344 tests, no failure. Not proven: nothing ran in a client (the select-then-replay round trip least of
  all), no GameTest, no final lane.
  The main thread's review: the round's server side and the lane script's change read in full, no finding; sheet
  `07-full` at 464 by 254 looked at: the program is whole and clear of the zoom keys (the sheet's foot note still says
  Fit stops at the least zoom: stale). Brief 5's branch is final; its merge waits for the owner's word. It will
  conflict with brief 6's merged changes in the control files both touched; the main thread resolves and compiles.

- 2026-12-01, 22:34: owner, "Merge brief 5": `claude/control-page-5f7d4a` at `efa8007b0` merged into the batch
  branch as `8884bd384`. Conflicts in five documents only (this file's status and open items, the plan, the two indexes' rows, a code
  guide's snapshot line), each resolved with both branches' facts; the code files merged by themselves. The merged tree
  did not compile at first: `ProgramReadings.dimension`, the Program page's switch over every `Sensor.Unit`, did not
  know brief 6's `FRACTION`. One case added in the merge commit, the mirror of the server's
  `ControlTemplates.dimension`; then the main, test and GameTest sources compile. No test run on the merge. The
  reading picker's filter `A` takes fraction readings (*read*), so a composition channel can be picked in a program.

- 2026-12-01, 22:44: owner, "Built-in controllers": brief 7 written (`tmp/control-briefs/BRIEFS.md`), package 4's
  first part, a valve's own controller. The main thread's design, open to the owner's veto: a built-in controller is a
  panel of the control store that its equipment hosts (`Panel` gains the appended fact field `host`; format 7 stays),
  so the simple form, programs, scan on change, plans, claims and both pages serve it with no second mechanism. Its
  bus endpoint is its host's own data port; it always reaches its own host. Modes are who holds the claim, with no new
  saved state: HAND the registry setting, AUTO the host's own panel, REMOTE a control box, which wins (the hosted
  panel reads `HELD BY` and resumes when the box lets go). 32 blocks (D8). Hosts in this part: a control valve that no
  equipment or column works, and an automated shutoff valve. The valve's registry law and `ValveSignal` are not
  changed. Screens: the valve's screen gains Overview | Control | Program; Control and Program open the control panel
  screen on the hosted panel. Two differences to judge on the sheets: the Control tab keeps the shipped Simple page's
  one column (sheet 09 draws two), and a hosted panel that was opened and never enabled shows on a DCS as an off loop.
  *Read* before the brief: `ControlService` (`loaded`, `accessible`, `applyEdits`, `claims`, `claimCounts`,
  `runControllers`), `ControlFacts` (`heldPanel` is a set that only `RegistryRealignment` fills), `ControlHosts`,
  `ControlPublication.holders`, `ValveSignal`, `ControlOutputs.resolve`. Later parts of package 4: drives and the
  generator's chain; heat units and the pages whose set points become handles. Not started: the sub-thread waits for
  the owner's approval.

- 2026-12-01, 22:46: owner, "Start it": brief 7 sent to the live `control-page` thread (Opus high, its own worktree
  and branch `claude/control-page-5f7d4a`, which first merges the batch branch at `d95bf90c9`). It reports at most
  every 50 minutes; its branch merges into the batch branch only on the owner's word.

- 2026-12-01, 23:37: brief 7's final report read and its diff reviewed by the main thread: nine commits on
  `claude/control-page-5f7d4a`, `5df05f9ea` to `5d4b1bed4` (34 files, 1171 lines added). The server, wire and client
  diff read in full; sheets 08 (the Control tab at 464 by 254, the Program tab at 320 by 240) looked at. Its runs, as
  it reports them (not rerun): steps 1 to 6 with 300, 257, 32, 64, 241 and 215 classes, one failure in step 1 and four
  in step 6, all its own and fixed (33 classes, 271 tests after the fix); step 2 ran 257 classes a second time after it
  wiped the stored results by a single-class rerun (its own breach, self-reported). The design is built as written:
  `Panel.host`, `ControlFacts.hosted`, one bus endpoint (`ControlHosts.endpoint`), the yield rule
  (`ControlService.yielding`, `stopped`), `Program.BUILT_IN_LIMIT`, `control_host` under `icheme-31`, the valve's
  three tabs. Three findings sent back, not yet fixed: (1) *read*: `ControlPublication.view` asks an immutable bus
  set whether it contains a null endpoint (an unwired DCS with its menu open, a hosted panel whose host has no port):
  a throw in the server's tick; (2) a hosted panel whose host may no longer hold a controller refuses edits but still
  runs: to check whether its plan can reach the valve, and to stop it if so; (3) sheet 08's Overview sample lists a
  level sensor in the valve's own Sensor group, which `ValveSignal.choices` cannot list. Differences from sheet 09,
  for the owner: one column on the Control tab; no Hand / Auto selector (the simple form's Off / On switch is it, and
  the state line leads with Hand, Auto or Remote); the title reads "Valve controller" without the valve's ID. Not
  proven: `HostedValveGameTests` is compiled only; nothing ran in a client.

- 2026-12-01, 23:52: brief 7's review round checked by the main thread against the diff (`61fec7957`, `f141d4876`,
  `6e94d859b`, `bea1229f0`; branch head `bea1229f0`): the three findings are fixed. (1) the view's filter and
  `reaches` share `ControlHosts.within`, false where there is no endpoint; a test shows the unwired DCS's set throws
  on a null lookup and the filter does not ask it (its run: 41 classes, 333 tests, no failure). (2) the thread found
  the case by reading: a valve that becomes a running column's boundary valve keeps the player's law, so its own
  controller's loop took the column branch and wrote the column's feed. Now `hostsController(host)` is false there
  (`FluidWorldAuthority.columnBoundary`), and one rule, `ControlService.reserved` inside `stopped`, keeps such a panel
  from running: no claim, the status `OUTPUT RESERVED`, running again when its host may hold one (its run: 155
  classes, 1027 tests, no failure). A valve its equipment takes was already safe (`controlReserved`). (3) sheet 08's
  Overview sample lists `FT-0021 / FLOW`. Left open, for package 4's next part: on a running column's boundary valve
  the client still shows the Control and Program tabs, and a press opens nothing; an unnamed valve controller shows on
  a DCS as `LC-` and eight hex digits, not its valve's ID, and its own screen does not name its valve. Brief 7's
  branch is final; its merge waits for the owner's word.

- 2026-12-01 (the `control-page` thread's own line): brief 7 (a valve's own controller, package 4 part 1) built on
  `claude/control-page-5f7d4a`, one commit a step: `5df05f9ea` `Panel.host`, `ControlFacts.hosted`, the corpus image
  `control-7-hosted` (format 7 kept); `7c1c16563` one bus endpoint (`ControlHosts.endpoint`); `3dddc2e0f` HAND, AUTO
  and REMOTE (a box wins: `ControlService.yielding`, "HELD BY <box>"); `f49e0882d` 32 blocks (`Program.BUILT_IN_LIMIT`);
  `a0aeac56a` `control_host` (`ControlNetwork.HostOpen`, `ControlService.openHosted`); `3546d7c70` and `6386d0a81` the
  screens (the valve's Overview | Control | Program, sheet 08 rendered at 464x254 and 320x240 and looked at; one column
  where sheet 09 drew two); `fe23c905a` `HostedValveGameTests` (compiled, not run); this line and the code guide.
  Every step's picks run recorded and saved (private map); no final lane, no dev client. Open to the owner's veto: a
  DCS lists a valve's controller opened and never enabled as an off row; the automated shutoff valve hosts one where
  its source is `ON_OFF` and its sensor is not a column's (read as "no equipment works it").

- 2026-12-01, 23:53: owner, "Merge brief 7": `claude/control-page-5f7d4a` at `bea1229f0` merged into the batch
  branch. One conflict, in this file's history (both sides' lines kept); the code merged by itself. The main, test and
  GameTest sources of the merged tree compile; no test run on the merge.

- 2026-12-01, 23:59: owner, "Drives and generator": brief 8 written (`tmp/control-briefs/BRIEFS.md`), package 4's
  second part. The main thread's design, open to the owner's veto: a motor, a creative motor, a steam turbine, a
  prime mover and a generator host a controller as a valve does (brief 7's panel), and gain handles: a driver's run
  and set speed; a motor's and a creative motor's flow and discharge pressure of the one casing they regulate; a
  generator's run and power target. A write is an order, a slice input that overlays `ShaftUnit.Settings` in
  `ShaftTrains` and is never saved; with no order every train steps as today. The laws are the valve's with the
  casing in the valve's place: a flow by the series ratio (`goal × Q_machine / measured`), a discharge pressure by
  the line's loss (`P_discharge + goal − measured`), a level by the inventory balance through the pump's flow; a
  driver's own speed and a generator's own electric power are their targets. The chain is today's: the generator's
  load is the driver's demand, and its governor follows. Not in it: a casing's own handles, in-line movers, a
  generator following a demand reading (it needs the substation's tags), any change to a saved format. It also closes
  brief 7's two open items (a hosted screen names its host; the tabs stand off where the host may not hold a
  controller). *Read* before the brief: `ShaftTrains` (`step`, `generators`, `driver`, `Duty`), `ShaftTrain`,
  `SpeedControl`, `ShaftUnit`, `ControlPlans`, `HoldLaws`, `ControlLaw.decide`, `ProgramRun.pair`, `ControlOutputs`,
  `BuiltInInputs`' shaft channels. *Candidate*, for the thread to confirm first: shaft units and fluid devices share
  one identity space. Not started: the sub-thread waits for the owner's approval.

- 2026-12-02, 00:02: owner, "Start it": brief 8 sent to the live `control-page` thread (Opus high, its own worktree
  and branch `claude/control-page-5f7d4a`, which first merges the batch branch at `9a6d36e74`). It reports at most
  every 50 minutes; its branch merges into the batch branch only on the owner's word.

- 2026-12-02, 00:34: owner, "main has moved, merge it and finish the job while i'm asleep". `main` at `1dfdd5a16`
  (0.38.4, the equipment visual refinements batch, 346 files) merged into the batch branch as `c09b5a4af`. Conflicts
  in five documents only (the index, four code guide chapters), resolved with main's text and the batch's rows; the
  code merged by itself and compiles (main, test, GameTest); no test run on the merge. *Read*: main did not move the
  wire protocol (`icheme-31` is still the batch's alone) or a format row the batch touches. Main's new GUI rule
  (`gui-creation`: every label written out, no abbreviations; units, tags and acronym names stay) applies to the
  batch's screens: a sweep of the control screens' texts is due before the batch's merge.
  **The night's working rule, the main thread's reading of the owner's words** (open to correction): the batch's
  remaining packages go to the one live sub-thread (`control-page`, Opus high) one after another, each on a written
  brief, with no further ask; the main thread reviews every report against its diff and merges a reviewed branch
  into the batch branch (compile only); design choices are taken and recorded here with their sheets, to be judged
  on waking. Not taken without the owner: a merge to `main`, a push, a version bump, merge preparation and the final
  lane, a second thread or a subagent, an in-game check.

- 2026-12-02, 00:36: brief 9 written while brief 8 builds (`tmp/control-briefs/BRIEFS.md`), package 4's third part:
  a heat unit's controllable side (an exchanger side, an air cooler, a kettle's tubes) and an in-line pump or
  compressor host a controller and gain handles: beside the existing outlet temperature, a side's duty (W) and its
  effort (0 to 1); a mover's run and its set flow. The plans overlay the device's own control for the slice, as the
  outlet plan does now; a mover's failure and want of power win over a controller. Laws: an in-line pump's flow by
  the valve's series ratio, a level by the inventory balance through the pump. A fired heater is not controllable
  today and gets no handle; a column's, a still's, a converter's and a desalter's set points wait for a fourth part.
  It is sent after brief 8's branch is reviewed and merged.

- 2026-12-02, 00:53: the DCS's Trends page drawn as a design sheet (D9: "its sheet is drawn and shown first"):
  `tmp/control-prototypes/13-dcs-trends.png`, from `tools/heat-gui-renders/ControlPrototypes.java`
  (`-Donly=trends`), light and dark at 624 by 344. Nothing of it is built; the owner has not seen it. The main
  thread's choices: up to 8 readings a console, chosen with the reading picker; each on its own scale, least to
  most over the span; spans of 5 minutes, 30 minutes and 2 hours of play time; a cursor that follows the pointer,
  its values in the table; a row's colour and number are its line's (never colour alone). The server keeps one point
  a reading every publication (5 s of play time) for 2 hours, for the readings a console plots, with or without an
  open screen; the history is state that is not saved (a restart starts the plot empty; a reading with no signal
  leaves a gap); a console's chosen readings are a fact (an appended field of its panel). The DCS gains a seventh
  tab, Trends, between Alarms and Equipment.

- 2026-12-02, 00:57: brief 8's final report read and its diff reviewed by the main thread (branch head
  `9da349e5f`; the engine, control, client, wire and menu diff read in full; sheets 12, a motor's Overview and
  Control tab and a generator's Control tab, looked at). Its runs, as it reports them (not rerun): steps 1 to 6 with
  216, 190, 185, 24, 26 and 248 classes, five failures in all, each in its own new tests or a template it had to
  teach the run handles, all fixed. Built as written: `DriveOrder`, `ShaftTrains.settings(u)` at every deciding read
  (the step, the driver, the generators, both dispatch plans, the STOPPED word), one regulated-machine function
  shared by the step and the law, `HoldLaws.drive`, the hosts, `control_host` from a machine page. *Read*, from its
  report: at a decision point the controllers scan and the plans commit before the trains step, so a reading reaches
  the speed in the same decision point; shaft units and fluid devices share one allocator. Three findings sent back:
  (1) *read*: a flow order of 0 (a level pump whose vessel stands below its target) says `NO DUTY TARGET` and keeps
  the last speed, so the pump keeps emptying the vessel: it should go to its lowest speed; (2) a gas turbine stopped
  by an order does not call the stop's recovery cutoff that a player's stop calls: to prove equal by reading, or to
  make a stop one event; (3) texts: the machine page's tab hovers say "valve", and "pump flow" and "pump discharge"
  name a pump on a compressor's motor. Differences from sheet 09, for the owner: one column; no "Acts on" choice
  (the handle follows the reading's kind); the title by kind, the host named by the name entry's hint; the machine
  Overview reads "Held by <name>: <word>" while an order is in force. Not proven: `DriveControlGameTests` is compiled
  only; a prime mover has no own speed channel, so its speed handle is a program's write only; nothing ran in a client.

- 2026-12-02, 00:58: brief 10 written (`tmp/control-briefs/BRIEFS.md`), package 6's first part: the DCS console's
  screen as pages under tabs. Loops: one faceplate a controller (target entry, Hand and Auto, Open, Reads and Output
  meters, status; a program shows its first entry and push button), from a small `face` the server adds to each
  listed row; Tags: every reading on the console's data network in a table, filtered and paged on the server by
  kind and a find text; Alarms and Equipment: what the console shows today, under their tabs. The main thread's
  choices: no tab for a page that is not built; the Handles page with a console's HAND override, alarm
  acknowledgement, generated equipment pages and Power are later parts; Trends is brief 11 (sheet 13). It is sent
  after brief 9.

- 2026-12-02, 01:04: brief 11 written (`tmp/control-briefs/BRIEFS.md`): the DCS's Trends page from sheet 13. A
  console's chosen readings are one appended fact field of its panel (at most 8; format 7 stays); the history is a
  ring of 1440 points a reading (one a cadence of 100 ticks: 2 hours of play time; 46 kB a console), sampled on the
  controllers' cadence from the readings it already takes, never saved; the page gets at most 240 points a reading
  (the mean of 2 samples on the 30-minute span, of 6 on the 2-hour span; 7.7 kB a publication), only while the
  Trends tab shows. It is sent after brief 10.

- 2026-12-02 (the `control-page` thread's own line): brief 8 (drives and generators, package 4 part 2) built on
  `claude/control-page-5f7d4a`, one commit a step (two where a step's own tests were fixed): `c1a8f44ea` and
  `cf8939838` the handle kinds (a run handle takes no loop template); `411cc82c0` and `c432e0900` orders
  (`DriveOrder`, `ShaftTrains.settings`, `Host.order`, `ControlPlans.driveWrites`); `167533266` the laws
  (`HoldLaws.drive`, `ControlOutputs.drive`, `ShaftTrains.machine`, `ProgramRun.pair` on a unit; it also holds step 4's
  world edits, `controlReserved` and `columnTrain`); `4bb40d4a5` the hosts (`BuiltInHosts.drive`, `openHosted` for a
  unit); `8f07560ea` `control_host` from a machine page and back; `9f86ebf79` and `4bb7e13c4` the screens (the machine
  page's three tabs, `Held by <name>: <word>`, a valve's tabs off under a running column, a hosted controller named by
  its host's label, the title by host kind; sheet 12 rendered at 464x254 and 320x240 and looked at; sheet 08's invented
  holder line dropped); `606fcaffa` `DriveControlGameTests` (compiled, not run); this line and the code guide. The
  identity space is one (read: one allocator). Every step's picks run recorded and saved (private map); no final
  lane, no dev client.

- 2026-12-02 (the `control-page` thread's own line): brief 8's review, three findings fixed on its branch, one
  commit each: `80f5495fc` an order for no flow slows the pump to its lowest speed (no NO DUTY TARGET); `5da65d968`
  a gas turbine's stop is one event whoever orders it (`ShaftTrains.ran`: the coil's gas cut at that tick, its island
  woken); `d1b7342f2` the doors' hovers name this equipment, a drive's handles read machine flow and discharge
  pressure (sheet 12's picker and glass rendered at 320 and looked at). Before them `377652636` (main's GUI rule).

- 2026-12-02, 01:22: brief 8's review round checked by the main thread against the diff (`80f5495fc`, `5da65d968`,
  `d1b7342f2`, `b27996bbe`; branch head `b27996bbe`) and the branch merged into the batch branch under the night's
  working rule. (1) An order whose target is not above 0 asks the casing's lowest speed, stepped down as the
  shut-valve trim steps it; a unit's own unset target still says `NO DUTY TARGET`. (2) The thread found by reading that
  an order's stop was not a player's stop (only the fuel closed; the recovery coil's gas ran to the published slice's
  end and its island was not woken): one function, `ShaftTrains.ran`, now runs where a unit's run in force goes from
  true to false, for a player's edit and an order alike. *Read* by the main thread: a player's edit of an already
  stopped gas turbine no longer repeats the cutoff, which had nothing left to cut; no number should move (the
  thread's run of 184 classes passed). (3) The doors' hovers name "this equipment"; a drive's handles read "machine
  flow" and "discharge pressure". Its answers: the level balance has booked volumes for a casing's pipe
  (`IslandCoordinator.transported` books every non-passive pipe); the abbreviations the control screens of briefs 5
  and 7 show are listed under Open items. The merge: conflicts in four documents only (this file's history, the
  index row, two code guide snapshot lines); the code merged by itself over `main` 0.38.4 and compiles (main, test,
  GameTest); no test run on the merge.

- 2026-12-02, 01:24: brief 9 was **not sent**. The app refused the message that would have started it on the
  `control-page` thread ("Unsanctioned Communication"): a new brief is a new delegation and needs the owner's approval
  by name, as the owner's own rule says. The main thread's reading of "finish the job while i'm asleep" in the line
  of 00:34 was wrong on that point: it covered the review round and the merge of brief 8 (follow-ups to an approved
  delegation), not a new brief. Nothing was sent by another route. The wake-ups are stopped (no sub-thread works).
  Ready for the owner's word, in this order, each on its written brief in `tmp/control-briefs/BRIEFS.md`: brief 9
  (heat units and in-line movers), brief 10 (the DCS's tabs, Loops and Tags), brief 11 (Trends). Until then only
  main-thread preparation goes on (briefs and design sheets).

- 2026-12-02, 01:26: the composition sensor's page drawn as a design sheet and briefed (main-thread preparation;
  nothing built; the owner has not seen it): `tmp/control-prototypes/14-analyser.png`
  (`ControlPrototypes.java`, `-Donly=analyser`) and brief 12 in `tmp/control-briefs/BRIEFS.md`. *Read*: the channels
  can be set today only by `InstrumentService.channels`, which no screen calls, so in the game the sensor reads
  nothing until this page exists. The main thread's choices: the page is an Analyser tab on the screen of the host
  the sensor stands on (the host's data is there; a sensor has no screen of its own); the glass shows what the
  sensor sees by phase, in the basis of the display keys, with the rows "Share of all" and "Water cut"; a channel
  is set by pressing a cell and then Use selected on one of the four channels, so no chain of pickers is needed
  (a first layout with a row of keys for the subject, the phase and the basis stacked ten keys a channel and was
  dropped on its render); Apply sends the four channels at once. Opus medium is enough for it.

- 2026-12-02, 09:51: owner, "Start 9 to 12": briefs 9, 10, 11 and 12 are approved, one after another on one new
  thread. `control-page`'s cache had expired (idle since 01:22), so a new thread started: `control-build`
  (`local_bfeafe2e-1e9e-4cd3-9be6-00a8281d2c25`, Opus high, a fresh brief, its own worktree cut from the batch
  branch at `cd5831506`). It builds brief 9 first; each next brief starts on the main thread's word after the
  one before is reviewed and merged into the batch branch (compile only). It reports at most every 50 minutes.
  Brief 12 was sized for Opus medium; on the one thread it runs at the thread's effort.

- 2026-12-02, 09:55: `control-build` stopped before brief 9's step 1 with a contradiction it read in the code, which
  the main thread confirmed by reading: a defect older than this batch. **Expected:** an exchanger's heat follows
  its two streams and its area; one side's outlet can be trimmed only by passing part of that side round the
  exchanger, and since 2026-11-21 (`84eee721d`) the built exchanger has that path only where a bypass is fitted
  (`HeatUnit.physicalBypassOnly()` is true for every exchanger side, its own `controller()` is null, and the trim
  works two real valves through `ExchangerRelay.PhysicalBypass`). **What the code did:** a control box's outlet
  plan (`HEAT_OUTLET`, `ControlPlans.apply`) still gave the exchanger's heat side a control and an internal bypass
  share, so a box held an exchanger's outlet with an actuator the equipment does not have, bypass fitted or not.
  **Decided by the main thread, as the physics forces it; owner, 2026-12-02: "Keep it":** an exchanger side's heat
  handles exist only where its bypass is fitted; a plan overlays the trim and works the two valves; an exchanger
  with no bypass offers no heat handle and a loop on it answers `NO BYPASS FITTED`; a kettle's tubes and an air
  cooler keep today's path. It moves an existing behaviour: a control box's outlet loop on an exchanger without a
  bypass no longer acts. The thread lists every test whose expectation moves, with its old and new value. Its
  setup (*measured* by it): the load map copied from brief 8's, `select --since` picks 3 classes with no load set.
- 2026-12-02 (the `control-build` thread's own line): brief 9 (heat units and in-line movers, package 4 part 3)
  built on `claude/control-build-2a0bee`, one commit a step: `c87d8c5b2` the handles (HEAT_DUTY, HEAT_EFFORT,
  MOVER_RUN, MOVER_FLOW; an exchanger side offers heat handles only where its bypass is fitted, owner decision A of
  2026-12-02); `d4e0b4b50` heat orders (`HeatOrder`; on an exchanger the order takes the trim's place in the fitted
  bypass's operation, `FluidWorldAuthority.trimControl`; a running column's fan sides, reflux and pumparound pumps
  reserved); `2658858fb` mover orders (`MoverOrder`, under the shaft plans; the electric store and the health read the
  control in force, `moverInForce`); `3059a1590` the laws (the side's own duty input `<side>_duty`, NO BYPASS FITTED,
  MOVER_FLOW by the series ratio and the valve's balance); `143c6173e` the hosts (`hostWord`, the titles by kind,
  `HostData` display data, the way back through the shell cell); `8c109c5d3` the screens and words (sheet 15 rendered
  at 464x254 and 320x240, light and dark, and looked at); `2165f6eb2` the parent's review points (one member rule,
  `ColumnUnit.Members.reserves`; a repaired pump under a flow order switched back on); `f00b19400`
  `HeatMoverControlGameTests` (compiled, not run); `935baeeb6` this line and the code guide; `66c0dc1f8` and the next
  commit the main thread's review (a mover's record from its registration at every dispatch, `ControlPlans.moverStands`;
  BYPASS CONTROL UNAVAILABLE on the fact `FluidWorldAuthority.trimReady`). Every step's picks ran recorded and
  saved (private map); no final lane, no dev client.

- 2026-12-02, 11:09: brief 9 reviewed by the main thread (the whole diff of `935baeeb6` read) and merged into the
  batch branch (`1c7f9ad98`, branch head `9fe19f1d4`). The review's one defect, *read*, not run: `ControlPlans.apply` consumed a mover's
  release at the call, but the coordinator keeps the applied graph only when its candidate is accepted
  (`IslandCoordinator`: a refused submit or candidate keeps the old graph), so a mover whose controller let go could
  keep the order's set flow for good. Fixed in `66c0dc1f8`: the record is the registration with the order over it at
  every dispatch (`ControlPlans.moverStands`), nothing kept between dispatches. Also there: BYPASS CONTROL UNAVAILABLE
  is decided from the fact `FluidWorldAuthority.trimReady`, not the view's word. Accepted as built: the order on a
  fitted bypass (`trimControl`), the stop order under the shaft plans (`moverInForce`; failed over unpowered over an
  order's stop), the duty channel, the column-member reservation, sheet 15. The thread's runs 3 to 11 passed on its
  branch (*measured* by it, picked by `select --since`); the merged tree compiles (main, test, GameTest) and had
  no test run. Moved expectations, as the thread lists them: `ControlOutputsTest` (an exchanger side with no bypass
  offered HEAT_OUTLET, now none), `BuiltInInputsTest` (an exchanger's channels 12 to 14), `ProgramLoopDraftTest` (its
  two exchanger cases on the fitted side), `ControlTemplatesTest` (MOVER_RUN among the run handles). Moved
  behaviour: a box's loop on a running column's fan side, reflux pump or pumparound pump answers OUTPUT RESERVED.

- 2026-12-02 (the `control-build` thread's own line): brief 10 (the DCS's pages part 1, package 6) built on
  `claude/control-build-2a0bee`, one commit a step: `7f3430613` the view (`DcsView`: each row's `face`, the
  `tags` list filtered and paged on the server at 64, Read by from the facts, `control_browse` with the tab, kind,
  find text and page, display data under `icheme-31`); `fbc559647` the builders (`DcsColumns`: the frame in whole
  faceplate columns, the faceplates, the Tags rows and table; `DcsColumnsTest`); `6e4a1f6b6` the screen
  (`ControlPanelScreen`: tabs Loops, Tags, Alarms, Equipment; Hold at in the client's unit, Hand and Auto as the
  controller's edit, Open with Back; one submit for the box form and the faceplates); `ab488f680` the sheets
  (`tools/heat-gui-renders/DcsSheets.java`, 464x254, 320x240 and 944x524, light and dark, looked at) and, from them,
  a shorter Tags page; this line and the code guide; then the main thread's review (the page keys under the Tags
  table, the find text sent once it stands 5 ticks and a view taken only when built for the kind and text last sent,
  the samples' IDs in their real forms). Departures from sheets 10 and 11, by the brief: no Handles or
  Power tab, the kind keys written out, a sensor's Name is what it reads (a sensor has no name of its own). Every
  step's picks ran recorded and saved (private map, runs 1 to 4; run 4, the last, 206 classes, all passing); no final lane, no dev client.

- 2026-12-02, 11:56: brief 10 reviewed by the main thread (the server and screen diff of `821de0051` read; sheets
  10 and 11 looked at in three sizes) and merged into the batch branch (`6709debff`, branch head `6965b00b3`).
  Three changes came from the review, in `6965b00b3`: the Tags page's keys under the table (two table rows showed
  at 464x254 and none at 320x240; now the header and five lines, and one line: *measured* by the thread on the
  renders); the find text sent once a burst of typing (5 client ticks) where every letter had the server replay
  the whole view, and a view's list taken only when built for the kind and text last sent; the samples and the
  width test on the real ID forms (`PT-0021`, `HX-0104 / SHELL`). One Tags replay of a full console (32 rows, 64
  tags) is 24,992 bytes (*measured* by the thread, `DcsViewTest.aFullConsolesTagsReplayStaysSmall`). Loops accepted
  as built. Its run 5 (18 classes) passed; the merged tree compiles (main, test, GameTest) and had no test run.
  Left for brief 11's start: the Tags table's ID column takes the width of the longest ID on the page, so one
  heat side's label (`HX-0104 / SHELL`) wraps every name at 464x254.

- 2026-12-02, 12:11: owner, "For the DCS, I want something like the simulator flowsheet and you can click each
  equipment/instrument to view/change its parameters". A new page of the console, **Flowsheet**, its first tab.
  *Read*: the simulator's sheet is drawn by classes with no Minecraft class (`client/gui/flowsheet/SheetLayout`,
  `SheetPainter`, `SheetView`, the symbols of `Symbol`) from a `Flowsheet` of units at places and streams between
  ports, so a plant built in the world can be drawn by the same code once the server gives it as such a sheet.
  Design sheet 16 (`ControlPrototypes.flowsheetSheets`, `-Donly=flowsheet`; `16-dcs-flowsheet.png`,
  `16-dcs-flowsheet-pump.png`, `16-dcs-flowsheet-464x254.png`), drawn through the shipped layout and painter on
  the bundled crude unit example standing in for a built plant; nothing built. The main thread's choices on it,
  open to the owner: (1) only what the console's data cables reach is drawn and can be changed (owner, D7); a
  pipe run between two reached equipment is a stream; (2) an instrument is a round bubble with its value, a
  controller a square one with dashed signal lines to what it moves, an alarm red on its instrument, an
  equipment's state beside its tag; (3) one press picks and shows a panel beside the sheet (readings, the values
  a player may set, who holds them), Open page shows the equipment's own screen with a key back; a change is the
  queued edit the equipment's own page sends, the console still runs nothing; (4) each equipment is placed from
  where it stands in the world and a player may drag it, the places saved on the console (an appended fact).
  *Candidate*, to read before the brief: the streams from `PhysicalFluidTopology`'s nodes and links with the
  pipe devices contracted; a device menu valid from a console (today's menus are valid at the block).

- 2026-12-02, 12:21: owner, "Yes, write brief", then "things should be consolidated into the main flowsheet
  page whenever possible". Sheet 16 redrawn so (five images: nothing picked, an equipment, a controller, an
  instrument with its trend, a small window): Flowsheet is the console's main page; the panel beside the sheet
  takes the place of the Loops, Alarms and Equipment pages (a controller's faceplate, the alarm list, a column's
  and a converter's Open page), a find entry picks by ID or name, and only the full table (Tags) and the full plot
  (Trends) stay tabs. It removes three tabs brief 10 built; their builders are reused in the panel. Brief 13
  written (`tmp/control-briefs/BRIEF-13.md`, Opus high, after briefs 11 and 12): the plant sheet on the server
  from the compiled network, the page, the places fact. *Read* for it: `TopologyCompiler.compile` folds a plain
  pipe of two links into a run and keeps every other device and every tee, so the compiled network's nodes and
  pipes are already the sheet's tiles and streams; `SheetLayout` takes a unit's ports from its simulator model and
  its symbol from the sizing's fixed type, and draws a unit it cannot place as a placeholder box. *Candidate*,
  the brief's step 1: each model's port ids, a built column's design door on the server, the kinds with no
  simulator model. Brief 14 (an equipment's own screen from the console, set values in the panel) is not written.

- 2026-12-02, 12:25: owner, "Start 13 after 12": brief 13 (the DCS's Flowsheet page, the consolidated design
  of sheet 16) goes to the `control-build` thread after briefs 11 and 12 are reviewed and merged, Opus high. Its
  removal of the Loops, Alarms and Equipment tabs was stated to the owner with the sheet.

- 2026-12-02 (the `control-build` thread's own line): brief 11 (the DCS's pages part 2, Trends, from sheet 13) built
  on `claude/control-build-2a0bee`, one commit a step. Step 0 `fd2e256af`, `e3a1417c0`: the Tags table's ID column
  at the widest sensor ID form, a longer ID wrapping in it (2 tags whole and a third's first line before a scroll at
  464x254, the header and one tag's first line at 320x240: *measured* on the renders). `3dea8c52d` the fact
  (`Panel.trends`, at most 8, format 7 kept, corpus `control-7-trends`), its edit and `control_trend`;
  `0d71655cd` `TrendStore` and the sampling; `5860210fc` the view and the spans (`Tab.TRENDS`, `control_browse`'s
  `span` and `picking`), with `8bfb2fc0b` (five tabs in the shared tab row, the span's seconds through
  `SimulationTime`) and `f121db301` (at 320x240 the tabs take their texts' widths: an equal fifth cut "Equipment");
  `7b3ef409e` `TrendPlot`, the Trends table and rows, the picker, `Table.entryAt`; `892dcda3a` the screen;
  `9230bf2df` the sheets (`DcsSheets`: 464x254, 320x240, 624x344, light and dark, looked at), from which the lines'
  numbers moved apart and a third's time mark that does not fit is left out; this line and the code guide.
  Departures from sheet 13: no Handles or Power tab; the 30-minute span is a point every 10 s and 2 hours every 30 s
  (the sheet said 5 s); the third marks read "20 min", "3 min 20 s", "80 min"; At the cursor is empty with the
  pointer off the plot; Remove's row stands on a faint accent band. Every step's picks ran recorded and saved
  (private map, runs 0 to 9; the last, 28 classes, all passing); no final lane, no dev client.

- 2026-12-02 (the `control-build` thread's own line): brief 12 (the composition sensor's page, from sheet 14) built
  on `claude/control-build-2a0bee`, one commit a step, after brief 11's follow-up `a730f5be1` (`TrendStore.prepare`
  keeps its rings; `DcsColumns.WELL_W` 12: a table's last text pixel 3 px inside its glass at 624x344 and 464x254,
  *measured*). `8e850a3ce` the card (`CompositionCard` on the live data's `analysers`, null without a composition
  sensor; `PartialVolumes.Cache` shared by the channels and the card) and `sensor_channels` with its refusals;
  `54128ce72` `AnalyserColumns` and its gates; `691d2ab27` the screen (`AnalyserPage`, the tab, the draft, Apply
  pending, the basis keys, the tour `fluid_device.analyser`); `b0638dbe9` the sheets (`AnalyserSheets`: 464x254,
  320x240, light and dark, looked at), from which NO FLOW moved above the card's header and a channel's words start
  with a capital; this line and the code guide. Test-only fixes `daae3ba45`, `7e4bc36d2` and the tour lines
  `8df8d69a6`. Departures from sheet 14: a drum's tabs are Overview, Datasheet, Analyser (the sheet's Composition
  tab is a generator's page); the basis keys replace the unit keys on this page; NO FLOW above the header; a
  channel not set shows its meter with a dash. Every step's picks ran recorded and saved (private map, runs 0 to 6).
  No final lane, no dev client.

- 2026-12-02 (the `control-build` thread's own line): brief 13 (the DCS's Flowsheet page, from sheet 16, with the
  column ruling 7a) built on `claude/control-build-2a0bee`, one commit a step: `fd71bdf43` the built-to-sheet table
  (`PlantKinds`, fix `95f7c4c4f`); `2471701d2` and `4e1d61e52` the plant sheet on the server (`PlantSheet`,
  `PlantSources`, a COMPLETE column one tile); `94c9accb7` tile places (`Panel.places`, format 7 kept, corpus
  `control-7-places`; `control_place`); `0f6264a67` the bubbles in the view (`PlantBubbles`; fixes `5f2914b82`,
  `4d601c980`); `d9e74f83f` `PlantOverlay` and `FlowsheetPanel` (fix `07ff197e2`: three draw passes);
  `b745e4923` the page on the console (`ControlFlowsheetPage`, `PlantGlass`, `PlantGestures`; the Loops, Alarms and
  Equipment tabs go; fix `0ddc7948f`, the tour's stops); `a50d23ca4` the sheets (`FlowsheetPageSheets`: 944x524,
  464x254, 320x240, light and dark, eight cases, looked at), from which a tile shows its ID, fit and a find leave out
  the panel's cover, the find entry hides where it has no room, a placeholder says "Not drawn" and its state, and the
  tool's clips nest; `445df06ea` `PlantSheetGameTests` (compiled only); this line and the code guide. The main
  thread's review of steps 1 to 4 and of step 6's choices, in one later commit: a column's fittings are parts with
  their devices (a fitting's slot was never found: `units()` holds a fitting's position too); nodes and inner pipes carry
  their slots; the names and the movers' state words leave the cached sheet for `tileWords` each publication; a
  mover reads failed, no power, no driver, on or off from its published view; the cache's key is its values, compared
  with equals, and now holds the fluid world's islands and revisions (the old key moved on control facts only, so a
  pipe laid or a pump switched did not rebuild the sheet); a tee's id and its stub's are its key and port; a Trends
  row is chosen at one press and shown with "Show on flowsheet". Departures
  from sheet 16: the title strip has no name entry or theme key; the footer is Close and Apply; a controller's bubble
  shows its ID only, no mode or target; tiles show no state words (the panel does); the panel's alarm and controller
  lines are choices with marks, the alarm not red; a picked bubble has a square ring; a bubble's label can overlap a
  tile's tag; forty default tiles stand in rows.
  Every step's picks ran recorded and saved (private map, runs 0 to 13; the last, 184 classes, 1153 tests, all
  passing, *measured*). No final lane, no dev client, no GameTest run.

- 2026-12-02, 12:35: brief 11 reviewed by the main thread (the facts, the service and `TrendStore` diff read;
  the Trends sheets looked at, 624x344 and 464x254) and merged into the batch branch (`ae2c0ec02`, branch head
  `ef11f97c3`); no change asked before the merge. *Read*: the cadence brings the rings in line with the facts,
  then takes the readings (the plotted readings' hosts among them), then samples, then publishes, so a reading
  chosen is sampled in the same cadence and the plot's right edge is the publication's tick; the spans are
  minutes of play (`SimulationTime.playSeconds`: ticks over 20, no time factor). The thread's last runs passed
  (202 and 28 classes, *measured* by it); the merged tree compiles (main, test, GameTest) and had no test run.
  Two small things go to the thread with brief 12's start: `TrendStore.prepare` makes a new ring for every
  plotted reading at every cadence and drops it (46 kB a console a cadence); a table's text can end on its
  glass's last pixel (`DcsColumns.tableWidth` takes 8 px where the well's inside is 12 px narrower).

- 2026-12-02, 13:14: brief 12 reviewed by the main thread (the instrument service, the card, the partial
  volume cache and the wire read; the Analyser sheets looked at, 464x254 and 320x240) and merged into the batch
  branch as built (`3a42b3fec`, branch head `35b52b69b`). *Read*: the card's numbers are `CompositionReading`
  values of channels the sensor could hold, so the page calculates nothing of its own; the card and the
  channels share one cache a sensor, keyed by the committed tick; a host with no composition sensor carries
  nothing more. The thread's last run passed (194 classes, *measured* by it); the merged tree compiles (main,
  test, GameTest) and had no test run. With it the four briefs the owner started as "9 to 12" are merged.
  Brief 13 (the DCS's Flowsheet page; owner, "Start 13 after 12") is sent to the `control-build` thread.

- 2026-12-02, 13:50: brief 13's step 1 report read by the main thread, and one ruling sent (the brief's
  section 7a). The thread had given a built tower the sheet's column ports and left its reflux, vapour return and
  pumparound runs open. *Read*: the sheet's column is a block (`ColumnBlock`) that draws one part for each slot of
  `ColumnBlueprint` and whose ports are the assembly's outside ends, and a built column's stored `AssemblyReport`
  names what fills each of the same slots, a COMPLETE column holding them (`AssemblyService.columnHolds`). So a
  COMPLETE built column is one tile that stands for its whole assembly: its members, valves, tee and inner pipes
  are no tiles or streams of their own, a run that leaves it meets the block's port by the slot it leaves at, a
  press on a part picks that member, and a column that is not COMPLETE is a placeholder tower with its members
  as ordinary tiles. The thread's turn was stopped twice by the main thread so that the ruling reached it during
  step 2 (a message to a working thread waits for its turn's end); its other step 1 choices stand.

- 2026-12-02, 13:50: brief 14 written (`tmp/control-briefs/BRIEF-14.md`; not started, it needs the owner's
  named approval and brief 13 merged): an equipment's own page opened from the console and a key back, one reach
  rule for a page (within its own reach of the equipment, or within 8 blocks of where the player stood when it
  opened, as `MachineNetwork.openUnit` already has it), the equipment panel's Outputs (who holds each value a
  controller may set) and a key that gives an equipment its own controller. *Read*: an equipment's settings are
  one form on an edit path that has its menu in every step (`FluidNetwork.edit`, `applyEdits`; a shaft unit's on
  `MachineNetwork.receive`), so entries for an equipment's own values in the console's panel, as design sheet 16
  drew them, need either a second copy of each device's form rules or both edit paths opened to a second kind of
  session. The brief leaves them out and says so (its section 3); which form is built is the owner's choice.

- 2026-12-02, 13:58: owner, "Start 14 after 13": brief 14 goes to the `control-build` thread as written (no entries
  for an equipment's own values in the console's panel) after brief 13 is reviewed and merged, Opus high.

- 2026-12-02, 14:17: brief 13's server side (steps 1 to 4, branch head `4d601c980`; the thread's run 8, 196 classes,
  passed, *measured* by it) read by the main thread while the client steps are built: `PlantSheet`, `PlantSources`,
  `PlantBubbles` and the publication's part. Accepted in structure; five fixes asked before step 6. *Read*: a
  column's fittings (its valves, an in-line pump, the tee) are folded into the column's tile but are given no
  device, so their parts are empty; an inner pipe's ends are node ids that a fitting's ends never match, so a
  sensor between two valves anchors at the tower; a tile's state, name and ID are built inside the cached sheet
  and go stale where the cache's key does not move; the state word reads a mover's switch, so a pump with no
  power reads running; the cache's key is a 32-bit hash. Two questions go with them (which end of a heat side's
  pipe is its inlet; a tee's ID from list order). Nothing of brief 13 is merged.

- 2026-12-02, 15:20: brief 13 reviewed by the main thread and merged into the batch branch (`1b6aa98f0`,
  branch head `b2233e053`). *Read*: the review commit's server changes (a fitting is a slot whose member is not
  among the report's members; each node carries its slot; names and state words go out each publication as
  `tileWords`; the state word comes from the mover's published view; the cache's key is a list of values
  compared with `equals`, the fluid world's revisions among them), the English lines and the report; the shipped
  sheets looked at (nothing picked and a column's valve picked at 944x524). The thread's last run passed (200
  classes, 1289 tests, *measured* by it); the merged tree compiles (main, test, GameTest) and had no test run;
  the GameTest class has not run. Open from the review, sent to the thread as a small commit before brief 14: a
  bubble's label can stand on a tile's tag or under a pipe (FIC-0101 on P-101 on the sheet); an equipment's own
  channels are missing from its panel's Readings (the brief asked for them; a column's valve reads "No
  reading"); `PlantSources.state` calls `world.view` for every mover each publication (*candidate*: whether that
  is a read of the presented view and whether it can throw). Brief 14 (owner, "Start 14 after 13") is sent.
- 2026-12-02: the review of brief 13's small commit (thread on `claude/control-build-2a0bee`). A bubble and its
  label miss every tile's tag and pill (rings to 100 px, corners, least overlap where none is free); a label over a
  stream's line or a column frame's edge stands on the glass's colour; Fit takes in the bubbles (TIC-0102 and
  LIC-0107 lay past the sheet's edge). The panel's Readings add the picked tile's own channels (`PlantReadings`).
  *Read*: `world.view` builds a view (`ViewBuilder`) and can throw; the word now comes from the cached
  `publishedView`. *Measured*: PlantOverlayTest, PlantReadingsTest, FlowsheetPanelTest and PlantBubblesTest pass
  (15 tests); the picks (328 classes) run once after the visibility commit (main thread, option B).
- 2026-12-02: the visibility commit (owner: the DCS sees only connected equipment and instruments; "Column brings
  it"). An unreached source or sink is an open end with no name; an unreached in-line pump, compressor, valve,
  ejector or filter ends its runs open (no line through a valve the console cannot see); a tee is drawn only where
  tees alone join it to a drawn tile. A sensor at a position of a column's stored report (footprint, fitting) is
  reached through the column's cable (`refreshColumnMembers`). Fit leaves the find entry clear. *Read*: a column
  that is not COMPLETE still lists its stored report's units, drawn as their own tiles through its cable; its
  footprint serves its sensors the same way. *Measured*: PlantSheetTest, ControlSystemTest, PlantGesturesTest and
  PlantSourcesTest pass.
- 2026-12-02: brief 14 step 1 (reading). *Read*: `recover` hands items over (`Placement.recoverFilter` queues a
  `Recovery` for the player, `FluidWorldAuthority.deliverRecoveries` puts a `RecoveredSolidsItem` in their inventory),
  so it takes the "Stand at the equipment" refusal with `stillFuel`; no other handler of `FluidNetwork` or
  `MachineNetwork` moves items (`GaugeMenu` and `PipelineToolMenu` do, but no page opens them). The client's hosted
  menu has `host` 0, so its `stillValid` and `canEdit` take the box branch and answer false; no client code calls
  either (the screen's rights come from the view), so the hosted reach is the server menu's alone. The design stands.

- 2026-12-02: brief 14 steps 2 to 9 (thread on `claude/control-build-2a0bee`). One reach rule for every page
  (`FluidDeviceMenu.reach`: the page's own, or the distance it was opened from plus 8 blocks; items only at the
  equipment); `control_console_open`, `control_console_back` and `control_console_controller`; the panel's
  Outputs, Open page and Add controller (`pickOutputs`, `pickAdd`); `ConsoleReturn` and Back to console in the
  device, machine and built-in controller footers; each console's view kept by panel id (`ConsoleViews`, 8). Found
  while drawing the sheets and fixed in their own commits: a member of two units opened the first unit's page (the
  packet now carries the unit); Back on the row above covered a built-in controller's door and the device page's
  notice. *Measured*: each step's picks passed (steps 2 to 6: 131, 223, 224, 197 and 81 classes; the fixes 8, 48
  and 33; step 8 32), no failure left. `ConsoleOpenGameTests` is compiled only. Sheets in `tmp/control-build/b14/sheets`.

- 2026-12-02, 15:34: owner, "make sure dcs only have visibility on connected equipment & instrument, column
  multistructure only need to connect to the column itself". The merged plant sheet checked against it by the main
  thread. *Read*: it holds for tiles and bubbles (both come from `visibleHosts`; a reached column brings its
  report's units and its fittings; an unreached device at a run's end is an unnamed open end) and for the Tags,
  Trends and alarm lists. It does not hold in three places, sent to the thread for the small commit before brief
  14: an unreached source or sink is drawn as a pill with its label; an unreached in-line pump, compressor or
  valve is folded, so a line runs unbroken through a device the console does not see; a tee anywhere on the island
  becomes a tile, so a console that reaches one drum would draw every tee of the pipe network. The main thread's
  reading, for the owner to correct: an instrument on a pipe needs its own connection, inside a column's assembly
  too; a column that is not complete still brings the units its stored report names.

- 2026-12-02, 15:40: owner, on an instrument on a pipe inside a column's assembly, "Column brings it": the column's
  cable reaches the instruments on its inner lines as it reaches its units, for every list that reads
  `visibleHosts`. Sent to the thread for the same small commit (`ControlHosts.refreshColumnMembers`, from the bound
  instrument hosts' positions against the stored report's footprint and fittings).

- 2026-12-02, 16:50: brief 14 reviewed by the main thread and merged into the batch branch (`49b3cee61`,
  branch head `b4dcc8310`), with the review commit of brief 13 (`5e63575a6`) and the visibility commit
  (`e111850d6`). *Read*: `ConsoleOpens` (the target comes from the console's cached sheet; dimension and loaded
  cell checked before a page opens), the reach rule in `FluidDeviceMenu`, the hosted `ControlPanelMenu`, the
  item refusals in `FluidNetwork`, the three packets' handlers (checked at receipt, no process update),
  `consoleController`, `workedBy`, `ControlOutputs.offered`, `refreshColumnMembers` with instruments, the
  client's `ConsoleReturn`; five shipped sheets looked at (an equipment, a column's valve, a refusal at 464x254,
  nothing picked, a valve's page with Back to console). Nothing sent back. The thread's last run passed (8
  classes at `b4dcc8310`, *measured* by it); the merged tree compiles (main, test, GameTest) and had no test
  run; `ConsoleOpenGameTests` and `PlantSheetGameTests` have not run. Small, left as built: the page's `asked`
  set keeps the sequence of an Add controller that succeeded (no answer comes; no effect seen); the render of
  a valve's page draws no title strip or tabs (the tool, not the screen). No brief is approved after this one.

- 2026-12-02, 17:58: owner, "Write brief 15": brief 15 written (`tmp/control-briefs/BRIEF-15.md`; not
  started, it needs the owner's named approval). A manual output in Hand: a switched-off loop may hold a hand
  value (`ControlSettings.hand`, an appended fact, format 7 kept), captured from its last write where the edit
  asks (`holdOutput`), written by the rule a program's handle is written by, edited on the faceplate and on the
  controller's own page, given back by Release. Alarm acknowledgement: one acknowledged state an alarm
  (`AlarmBook`, engine state), acknowledged at a console (`control_alarm_acknowledge`) or at a beacon; a beacon
  on Any alarm derives its lamp from it. *Read* while writing: Hand today drops the loop's plan, so the
  equipment's own setting acts from the next cadence (a step in the output); `Scan.Result.alarms`, a program's
  `Alarm` block's output, has no reader in production code; a beacon on Any alarm stays acknowledged when a
  second alarm rises. The main thread's choices, open to the owner's veto: Hand keeps the output (Release
  gives it back) in place of today's release; the switch reads Hand and Auto on the controller's own page too;
  equipment alarms sort as priority 2; only an editor acknowledges; an acknowledged alarm's bubble is a red
  ring with no fill, no blinking; Acknowledge all exists. Not in it: instrument alarm limits, shelving, a
  journal, a hand value for a program, entries for an equipment's own values.

- 2026-12-02, 18:01: owner, "Start brief 15": brief 15 started on a new build thread (`control-build-15`,
  Opus high, its own worktree cut from the batch branch at `a4650c58c`; the thread that built briefs 5 to 14 is
  retired, its context expired). Its step 1 is reading with five candidates; a failed one is a decision.

- 2026-12-02: brief 15 steps 1 to 9 (thread on `claude/control-build-15-f05d99`). Hand: `ControlSettings.hand`
  (appended, format 7 kept, corpus `control-7-hand`), captured from the loop's last write where the edit asks
  (`holdOutput`), written by the rule a program's handle is written by (status `HAND`, settled), the faceplate's
  and the own page's Hand and Auto switch, Output entry (a state handle's two positions on a selector) and Release.
  Alarms: `AlarmBook` (engine state), program alarms on a console's list and on the beacons, Any alarm from the
  book, `control_alarm_acknowledge`, Acknowledge and Acknowledge all, the red status line with the alarm not
  acknowledged first, the acknowledged bubble's red ring. *Measured*: each step's picks passed after its own fixes
  (steps 2 to 7: 231, 73, 264 with 16 and 1 rerun, 50 with 1 rerun, 257 and 98 classes); no older class failed.
  `ControlHandGameTests` is compiled only. Sheets in `tmp/control-build/b15/sheets`, every one looked at.

- 2026-12-02, 19:20: brief 15 reviewed by the main thread and merged into the batch branch (`b6356001b`,
  branch head `e283c08f2`). *Read*: steps 2, 3, 5 and 6 and the screen's part of step 4; seven shipped sheets
  looked at. One defect found and fixed by the thread (`21539978c`): a second settings edit sent before the view
  returned released the held output (the last form of a cadence replaces the first; a later one found the loop
  already off). `holdOutput` now means "keep the output": from Auto the last write, already off the held value,
  none stays none; the client sends it on every edit of a loop in Hand but Release and an edit that sets a
  value, and no longer sends the view's held value back. Two small points on step 5 (`e283c08f2`): the raised
  alarms are collected before any sort; a program held at a conflict keeps its last scan's alarms, stated and
  tested. The 322 lines of step 2's selection were 235 classes and 87 left-out method lines; 231 classes ran
  (*measured* by the thread, as its last run of 56). The merged tree compiles (main, test, GameTest) and had no
  test run; `ControlHandGameTests` has not run. Outside the brief's area, kept and open to veto: a status line
  in the red tone is now red on every message display (`PanelSkin.status`; the simulator's ERROR lines).
  The thread's report file was not found; its message holds the same items. No brief is approved after this one.

- 2026-12-02, 19:38: owner, told what remained: **"continue building, also the substation act as a power
  buffer and needs to be connected to the power network to function"**. The substation (plan section 10) so holds
  energy on its bus (producers charge it, consumers draw from it) and does nothing unless its power terminals
  are cabled into a power circuit. The main thread's reading, not the owner's words: D4 (its rated power as its
  only transfer limit) and the plan's terminals, dispatch and shedding stand; the buffer's size is not given and
  goes to the owner as options. *Read*: the grid has no central store today (`PowerGrid.tick` moves FE from
  each source to the sinks in rotation; a consumer's own store holds 10 s of its rated energy). The order the
  main thread proposes: brief 16 (the labels in full, the two failing layout tests, the console's help tour;
  written, `tmp/control-briefs/BRIEF-16.md`, not started), then the set points of a column, a still, a converter
  and a desalter as handles, then the substation (its look built by the main thread from real references
  first), then the tutorial chapter. Each start needs the owner's named approval.

- 2026-12-02, 19:43: two owner answers. Brief 16: "Live thread": it is sent to the thread that built brief
  15 (`control-build-15`, Opus high; the brief is sized Opus medium, the owner chose the warm thread), delivered.
  The substation's buffer, asked as seconds of rated power (60 s, 10 s, 10 min, a design figure): **"scalable
  equipment with fixed capacitance per size"**. So the substation is a constructable kind with sizes, and each
  size holds one fixed energy capacity: the player chooses the size, never the capacity by itself. Not given,
  the main thread's to propose with numbers in the substation's brief: each size's capacity and rated power.
- 2026-12-02: brief 16 steps 1 to 5 (thread on `claude/control-build-15-f05d99`). The two failing layout tests fixed
  at their cause: main's `4f10bb1ad` wrote the pumparound cooler out ("Pumparound %s cooler"), which the
  constructor's one-line Import keys cut at 172 (each design is now a choice row, its name wrapping, parent's option
  A); `10be85f5d` put the value lead before the contents card's pressed line, five lines in 38 px at 312 (the
  sulfur line shortened). The Program page's labels and block signs written out (signs as keys, tiles at least
  46 px, the tiny arrangement below 512 px, the filter keys two a row, a block its prefix numbered shown as its
  kind and number), the sweep of the other control texts (filter A reads Analysis), the console's help tour
  (`control.console`, six stops; a stop the tab shown lacks is skipped), the code guide.

- 2026-12-02, 20:03: owner: **"do the substation model here"**. The main thread drew the substation from real
  references (a substation transformer, container battery storage, open capacitor racks, a compact secondary
  substation's kiosk): a switchgear kiosk with one FE gland a power terminal, an oil-filled transformer in its
  bund, and the buffer in three looks for the owner's pick (A battery cabinets, B capacitor racks, C an
  electrical house), at 1, 40 and 630 MW. Proposed with it: eight sizes from 1 to 630 MW, 2 to 8 terminals, 60 s
  of rated power as each size's fixed capacity. On the branch `claude/control-substation-model` (`929e31dfb`),
  not on the batch branch: the kind is registered only as far as the drawings need, and only `compileJava` ran.
  The references, the options, the size table and what is not done are in `SUBSTATION_LOOK_REVIEW.md` on that
  branch.

- 2026-12-02, 20:15: two owner rulings on the substation. The buffer's look: **"A, battery cabinets"**. And,
  on the model's one FE gland a switchgear cubicle: **"One power socket is enough"**. The model on
  `claude/control-substation-model` (`7770cdf88`) is now look A alone with one power socket, its standard
  service case's on a post at the kiosk's end, and three sprites of its own (porcelain, a battery cabinet's
  door, a switchgear cubicle's front). The main thread's reading of one socket, not the owner's words: the
  substation stands on one power circuit as its buffer, so plan section 10's incomer and feeder terminals, the
  meters and breakers a feeder, shedding by feeder and `LOOP` do not apply as written; the rated power as the
  transfer limit, dispatch over data cables and the circuit's tags and alarms can stay. The size table (eight
  sizes, 60 s of rated power) is not answered. Only the compile ran (898 classes are picked for the change);
  the kind is not yet in the constructor, the tutorial or the block registration. Also this hour: brief 16's
  thread asked how to fix `ConstructorColumnTest` (main's `4f10bb1ad` wrote "Pumparound" out on an Import
  key); the main thread chose pick-list rows (`Column.Choice`), open to the owner's veto.

- 2026-12-02, 20:28: owner, on the sheet that showed the substation at 1, 6.3, 40 and 630 MW: **"jump from 40 to
  630 is too sharp"**. The sheet had left out 100 and 250 MW; shown all eight sizes at one scale and asked whether
  the growth was acceptable: **"Yes, keep it"**. The eight sizes and the model's growth stand (substation branch
  `b8bc57fb2`, a drawing scene a size). The capacity of 60 s of rated power a size was not asked again and stays a
  proposal.

- 2026-12-02, 20:35: brief 18 written, not sent: the substation's registration and its logic from one
  power socket (`tmp/control-briefs/BRIEF-18.md` in the main thread's worktree; number 17 is kept for the
  set-point handles). It replaces plan section 10. The design, the main thread's, open to the owner's veto: a
  ledger unit of its own with one two-way electric store (in and out each limited to the rated power a tick,
  D4); the power grid moves energy in three passes a circuit (producers to consumers, the surplus to buffers,
  buffers to the consumers still short; never buffer to buffer), which also ends two two-way blocks of other
  mods passing FE to each other (*read*, `PowerGrid.tick`); the tags `charge` and `electric_power` and the
  alarms `NO_POWER`, `LEVEL_LOW`, `OVER_CAPACITY` on its data socket; no dispatch or shedding program in it: a
  control box holds the charge through a generator's power handle, a rule block sheds a motor. *Read*
  (`ElectricStores.feJoules`, `Store.capacity`): every store is sized in play time and one FE carries
  `joulesPerFE` times the time factor, so the first proposal, 60 s of process time, was 15 s of play at the
  default factor 4, less than a fan's own store (40 s). Proposed instead: 5 min of play at rated power (1 MW
  holds 1,200 MJ and 630 MW holds 756 GJ at factor 4; 1.2e8 and 7.56e10 FE, the sizes from 40 MW up read
  clamped at 2.1e9 FE by another mod's block). The capacity is the owner's to decide; step 3 waits for it.
  A new facts section for the unit means a schema number or an appended section, and a corpus image.

- 2026-12-02, 20:36: owner, on how much a substation holds at its rated power: **"5 min of play"**. The
  capacity is the rated power times 6000 ticks of process time (1 MW holds 1,200 MJ and 630 MW holds 756 GJ at
  the default time factor 4). Brief 18 holds it; the brief is not started (it needs the owner's named approval,
  brief 16 merged and the model's branch merged into the batch branch).

- 2026-12-02, 20:39: brief 16 reviewed by the main thread (the diff, and the sheets of the Program page,
  the pickers, the Import page and the console's tour) and merged into the batch branch (`f68b3f65d`); the
  merged tree compiles (`compileJava compileTestJava compileFluidGameTestJava`), no test ran on it. No finding
  that holds the merge. Left for the owner's veto, the thread's choices: the latch's sign reads "Latch" and a
  handle's "Output"; the picker's filters read "Analysis" and "State and number" while the console's kind
  key reads "State"; the small palette applies below 512 px (was 480); template block names (`pv`, `sp`,
  `rst`) still show as saved. Not done: design sheets 08 to 11 keep the old signs; the palette sheet's
  caption still says 480.

- 2026-12-02, 20:53: owner, on brief 18: **"Yes, start it"**. The substation's model merged into the
  batch branch (`199a9f859`; the merged tree compiles, no test ran on it; the kind is drawn only). Brief 18
  started on a new thread, `control-substation` (Opus high, its own worktree cut from the batch branch): the
  live thread `control-build-15` is on Opus medium, the wrong effort for a change to the grid's transfer rule
  and a saved format, so it was not reused.

- 2026-12-02: brief 18 steps 1 to 7 (thread on `claude/control-substation-ffb5f3`). The substation registered
  (`2da9aa7eb`); its `BufferUnit`, a ledger fact in an appended facts section of schema 37, no new number, by the
  one-baseline rule of `rules/saves.md` (`2c29b5204`); its `ElectricStores.Kind.BUFFER` store (rated power over 6000
  ticks of play, in and out each at most rated power a tick, counted apart), its hosted two-way port, the section
  read as `optional()` and the corpus image `schema-37-buffers` (`schema-37` unchanged) (`82d1fdb3b`); the power
  grid's three passes, a buffer being a terminal whose storage can both receive and extract at the tick (the main
  thread's option B, `5937b9fe4`); the channels `charge` and `electric_power` and the alarms NO POWER, LEVEL LOW and
  OVER CAPACITY on its data socket (`7185401a6`); its own page (`SubstationScreen`, the main thread's option B; the
  machine pages' presentation generic over its view; two display-only payloads, no protocol number; a three-stop
  help tour, as `HelpCoverageTest` demands) (`36becba51`); the documents (this line, the code guide's power chapter,
  `equipment-designs.md`, `client-screens.md`, `FORMATS.md`, plan section 10 marked replaced, the review's size
  table corrected). Gates: each step's picks from `affected.mjs select`, recorded and passed; step 6 ran 595
  classes, as step 5's load sets were lost to a rerun before their save.

- 2026-12-02, 23:04: brief 18 reviewed by the main thread (the grid, the store, the saved section, the
  ledger, the registration, the channels and alarms, the page's network and menu; the page's sheets at three
  sizes in both themes; the model's drawings with the moved service case) and merged into the batch branch
  (`d83c8f7c2`); the merged tree compiles, no test ran on it, nothing ran in a world. No finding that holds
  the merge. During the build, the main thread's decisions: the grid's buffer is decided by what a storage can
  do at the tick, not by its port kind (the thread's finding: every face of another mod's block is `POWER_BOTH`);
  the service case stands in the first cell clear of the cell the kiosk's end wall touches; the page is its own,
  not a branch of the shaft machines' page. Refused: the thread asked to rebuild lost pass records from run logs
  after its permission check refused it; the 595 picks were run instead. The thread moved saved load sets to a
  later commit with its own scripts in steps 1 and 3 (`rekey.mjs`, `fold.mjs`): private map only, to be covered
  by the final lane. Open to the owner's veto: a click on a substation opens its page, the datasheet behind a
  push button; two two-way storages of other mods on one circuit no longer exchange power; a broken substation
  loses its energy; NO POWER under one tick of rated power, LEVEL LOW under 20 %, OVER CAPACITY when the rated
  power cut a move in the last cadence; the size shown in MW in the constructor and the power in kW on the page.
  Noted: the corpus images' reload test is a slow method left out of the lane's filter files, so a facts change
  needs it run alone (step 2's defect was found that way).

- 2026-12-02, 23:10: owner, "Write brief 17". Brief 17 written, not sent (`tmp/control-briefs/BRIEF-17.md`
  in the main thread's worktree): the set points of a column, a converter and a desalter as handles. *Read*: the
  batch still's two set points and a column's feed rate are handles already, each a plan in `ControlPlans` that
  the engine reads over the saved fact; the brief gives the rest that form, so no saved set point changes and
  the saved value is in force again when the holder lets go. *Read*: a column set point other than the feed rate
  asks a solve when it changes at all (`Setpoints.intensivelyDiffers`), so a band rule stands in front of a
  column's handles. Three decisions wait for the owner: the bands (proposed: condenser 1 K; reflux, reboiler,
  draw 2 %; steam 2 % and pumparound 5 %, the drift bands' own constants; at most one change a column cycle);
  the scope (proposed: no start and stop handle; a converter's run and rate only; a desalter's pressure,
  interface, crude flow and wash ratio); an index on a handle (a saved program's handle reference gains one
  appended field and the program edit packet one, so the protocol number moves to `icheme-32`). Parts of the
  design marked *candidate* in the brief are confirmed by the build thread in its step 0.

- 2026-12-02, 23:12: owner, to brief 17's three proposals and its start: **"Yes, start it"**. Taken as
  proposed: the bands in front of a column's handles (condenser temperature 1 K; reflux ratio, reboiler duty and
  a draw 2 %; a steam ratio 2 %; a pumparound duty 5 %; at most one change a column cycle); the scope (no start
  and stop handle; a converter's run and rate; a desalter's pressure, interface height, crude flow and wash
  ratio); an index on a handle, with the protocol number `icheme-32`. Brief 17 sent to the live thread
  `control-substation` (Opus high, idle 10 minutes, the batch's procedure and load map in its context).

- 2026-12-03: brief 17 built on `claude/control-substation-ffb5f3`, one commit a step: 1 `77a0c3a47` the handles in
  the catalogue; 2 `b2d8ab5a3` and `ca78d46ae` the plans and the column's band rule; 3 `6940ba654` a column runs on
  its planned set points; 4 `0f01a0e07` and `9f3eb0cb3` a converter's and a desalter's plans; 5 `52df769ba` and
  `66d2f08f5` a handle's index saved and on the wire (`icheme-32`, control store still format 7 with an appended
  field, corpus image `control-7-setpoint`); 6 `87f1fa47a` and `ab86cd784` the pages: "Controller: <value in force>"
  under each entry a plan holds, whatever its value (the parent's rule), one builder (`ControllerHeld`) for the
  column's, the converter's and the desalter's pages and the still's door. Moved behaviour: the still's line stood
  only where the plan differed from the setting; it now stands while a plan is in force. A column whose set points
  refuse the plans shows no line; its Solver tab lists the notice Set points refused (SETPOINT_REFUSED). Runs, each recorded and saved: steps 1 and 2
  one run, steps 3 and 4 the 315 picks (1 failure, fixed in step 4's follow-up), step 5 139 classes (2 failures, the
  image, fixed), step 6 the 429 picks (2441 tests, 3 failures, all in `OperationColumnTest`'s new gate code, fixed in
  the follow-up; `OperationColumnTest` alone then 32 of 32). `LanguageFilesTest` and `UnitTextTest` wait for the
  translation commit. Sheets: `operation-held*`, and `-Dheld=true` on the converter's and the desalter's Overviews.

- 2026-12-03, 00:41: brief 17 reviewed by the main thread (the handles, the plans and the band rule, the
  column's reads, the converter's and the desalter's plans, the saved index, the view fields and their wire
  forms, the pages' shared line, the sheets of the column's, the converter's and the desalter's pages in both
  themes) and merged into the batch branch (`d9909e1ba`); the merged tree compiles, no test ran on it, nothing
  ran in a world. No finding that holds the merge. During the build, the main thread's decisions: the line
  "Controller:" stands whenever a plan is in force, at the saved value too; each set-point handle is its own
  claim; step 6's 429 picks (over the brief's stop point of 300) run once, the count being honest (`FluidView`
  and `en_us.json` changed). Sent back: `OperationColumnTest.java` stored with CRLF in step 6's commit (one lone
  CR on a line kept git from converting the file), fixed in the follow-up. Accepted: the held gate checks the
  entries' boxes with the page's own fit check, not `assertInLine` (that page's units are wider than a device
  column's unit place, with or without a hold). Noted: a line coming or going moves the rows under it and
  rebuilds the widgets, as the still's door did before; the engine's plan-refusal detail is English text.

- 2026-12-03, 10:18: owner, to what comes next: **"Tutorial chapter"**. Brief 19 written by the main thread
  (`tmp/control-briefs/BRIEF-19.md`): a Field Guide chapter `control` after `start`, 14 steps and 7 glossary
  terms; two server steps on one new criterion `icheme:control_state`, fired where a control view goes to a
  player (`ControlPanelMenu.send`); six cards, five of them the Program page's own diagram of a worked case
  (cascade, ratio, override, filter changeover, the pressure-compensated temperature of D6) with the values
  `Scan.run` gives at two or three moments, a hold's answer stated per moment; the substation's page as a step;
  a render set `ControlRender`. No saved format, no packet, no process behaviour. Found while planning: the photo
  tool rewrites every PNG from originals that are no longer on this machine, so the brief makes it keep a PNG
  whose original is missing. Waits for the owner: the chapter's photograph (a download) and the thread's start.

- 2026-12-03, 10:23: owner, to brief 19's photograph (the main thread had proposed a power station's control
  room, or a control valve): **"A is not modern control, you can use it as an old control system reference. I think
  a actual DCS image is already present"**. Taken: the chapter shows two photos, then and now: the control room
  as the older system (`control_old`, Yovko Lambrev, CC BY 3.0, one download) and the control screens the
  simulator chapter has already (`simulator`, CC0, the same id in both chapters). Brief 19's sections 2 and 4.4
  carry it. The thread's start still waits for the owner's named approval.

- 2026-12-03, 10:25: owner: **"you can use something like aspen or dwsim's screenshot for process simulator
  image instead"**. Taken: the control screens photo leaves the simulator chapter for the control chapter
  (`control_now`, its PNG renamed), and the simulator chapter gets a DWSIM 2.0 screenshot of a distillation
  column's flowsheet from Wikimedia Commons (`Dwsim 20 ubuntu.jpg`, GPL version 2 or later, 187 KB), cropped to
  the flowsheet. An Aspen screenshot is not redistributable and is not used. It is the guide's first picture
  under the GPL: open to the owner's veto. Brief 19's sections 2 and 4.4 carry it; the start still waits.

- 2026-12-03, 10:27: owner, to brief 19's start: **"Yes, start it"**. Started on a new thread
  `control-tutorial` (Opus medium: an implementation package with a full brief; the earlier build thread had been
  idle for over nine hours), in its own worktree from the batch branch at `8cf480434`.

- 2026-12-03, 10:41: owner: **"design a multiblock display screen that shows the flowsheet as well as
  desired process parameters in world (show me the design and interaction method first)"**. Shown: a design page
  (the wall in the world, three layouts on the shipped console sheet, the interaction, a Wall page). Owner, to the
  layouts: **"A, others selectable"** (A, sheet and readings, is the default; B, sheet with callouts, and C,
  panes, are chosen on the wall's page). Brief 20 written (`tmp/control-briefs/BRIEF-20.md`): a `display_panel`
  block whose panels form a wall when they fill a rectangle (2 by 1 to 8 by 5); the wall is a console record with
  one appended optional `wall` compound (format 7 kept); its picture is the console's own sheet painter drawn
  into one texture a wall at 128 px a block, sent to clients that watch it, as a gauge's reading is; look and
  right-click on the wall, all operation on the station's screen. The main thread's choices, open to veto: its
  own station (no mirror), the sizes, look and right-click, a join of two walls refused. Corrected against the
  design page: the sheet's letters are 6 cm tall at full zoom (readable within about 6 blocks), a readout's value
  19 cm; a readout shows its instrument span, no normal band (the mod has no alarm limits yet). The panel's look
  is the main thread's own package. Starts after brief 19 merges (shared files); waits for the owner's approval.

- 2026-12-03, 10:42: owner, to brief 20's start: **"Yes, after brief 19"**. Brief 20's thread (Opus high, its own
  worktree) starts once brief 19 is reviewed and merged into the batch branch.

- 2026-12-03, 10:46: owner, on thread starts: **"I think I have removed that requirement from general claude.md,
  how can you automate this"** (the per-delegation approval; what remains is the app's own refusal of a start on a
  turn the owner did not begin). So brief 20 started now, in the owner's turn, on a new thread `control-wall` (Opus
  high, its own worktree from `f2b3bad56`), with a hold: it does not edit `en_us.json`, `tours.json` or
  `ControlPanelMenu.java` until the main thread messages it that brief 19 is merged. Two build threads run Gradle,
  one invocation each, 4 workers; the main thread runs none meanwhile.

- 2026-12-03, 10:49: owner: **"update the test world generation with dcs and big screen monitoring (no control
  needed); on its sides, add a few prebuilt individual control examples, name them first"**. Named and taken ("Yes,
  all seven"): Level hold, Pressure hold, High-level cutoff (simple form or a small program, west of the wall);
  Ratio, Cascade, Override, Filter changeover (a Controller box with a template's program, east of it). Brief 21
  written (`tmp/control-briefs/BRIEF-21.md`): in the world type "IChemE column test", a Control station and a 7 by
  4 display wall south of the spawn point, cabled to the plant and reading sensors fitted on it, with no controller
  on the plant; the seven examples in one row with the wall, each its own island on water or nitrogen from boundary
  ends, charged so it runs at once, with a sign that says what to try. Each example's steady state is the main
  thread's hand calculation, not run. It goes to the thread `control-wall` after briefs 19 and 20 merge.

- 2026-12-03, 10:59: owner, a list of work: **"The controlling system example should include one non-steady
  control. And all of them needs DCS and big screen display"**; **"Remove heat exchange control duty mode. Remove
  furnace and AC duty mode and leaves only temperature control mode, remove that GUI category entirely. no backward
  compat for this change"**; **"After all tasks are done, bench & optimize the CPU/RAM performance of the whole new
  controlling system as well as the GPU performance of the UI & big screen. Column auto regulation is a bit tricky
  since the solver is slow and I don't expect it to function very well at current stage so don't put too much
  resources there. Do a long run of the test world and fix any new holds, and merge."** Taken:
  - Brief 21 changed: an eighth example, "Fill and drain cycle" (a latch between two level limits: the level swings
    between 20 and 80 % and never settles); every example has its own Control station and its own 4 by 2 display
    wall (the main thread's reading of "all of them"; each example is its own data network). Brief 20's watch
    limit goes from 4 to 8 walls a player, and a wall keeps its last picture when no longer watched.
  - Brief 22 written (`tmp/control-briefs/BRIEF-22.md`): `HeatUnit.Mode.DUTY`, a bypass trim's duty mode, the heat
    law's duty target and the handle `HEAT_DUTY` go; an exchanger side keeps outlet temperature and ratio; a fired
    heater, an air cooler and a kettle's tubes lose their "Control mode" group and hold an outlet temperature;
    no alias and no migration (a save that names the removed constants is refused; no baseline moves). The main
    thread's readings, open to veto: the handle `HEAT_DUTY` goes with the mode; an air cooler's fixed fan speed
    is no longer a setting of its page.
  - Order of work: briefs 19 and 20 (running); then 22 on brief 19's thread and 21 on brief 20's; the panel's look
    (main thread); then the performance task (a control system bench for CPU and memory, the screens' and the
    wall's draw cost; little on a column's set-point regulation); then a long run of the test world with its
    hold fixes; then merge preparation, the final lane and the merge to `main` (the owner's word given here; the
    version is still the owner's choice).
- 2026-12-03: owner, on the version for the merge: **"Yes, 0.39.0"**.
- 2026-12-03, 11:10: owner: **"i'll be afk for the next 5h, you should decide on your own, any issues can be discussed
  after the merge"**. Taken: the main thread decides what it would have asked (each such decision gets a line here
  and is open to the owner's veto after the merge); still not done without the owner: a push. Started in that turn,
  on hold: the thread `control-perf` (Opus high), for brief 23 (`tmp/control-briefs/BRIEF-23.md`: the bench
  `tools/control-bench/`, budgets, fixes that change no result or pixel done without asking, anything visible
  reported) and brief 24 (`BRIEF-24.md`: the soak of `tools/column-soak/` run for one hour of game time on the test
  world with the yard, its holds read physics first, one replay). Its step 0 (reading, no Gradle) started at once.
  Decision of the main thread, open to veto: brief 23 includes **one client run** through the bridge (the fx-bench
  method, no desktop input) for the GPU time of the wall, the console and a box's Program page, because a counting
  canvas does not measure the GPU and nothing of the wall has been seen in a client.
- 2026-12-03, 11:30: brief 23 step 0 reported (`0cdffc83f` on `claude/control-perf-e9de6c`): no `ControlService` can be
  built without a server (`FluidWorldAuthority` takes a `MinecraftServer`). Decisions of the main thread, open to veto:
  the server bench is a review GameTest (`icheme_review`, batch `review-control-bench`, the soak tool's pattern: kept
  in `tools/control-bench/`, copied in for a run, never committed under `src/`); the thread may edit
  `runtime/instrument` for a per-host index and a store revision (same order, no saved byte); sorts by
  `UUID.toString()` go to one unsigned comparator that keeps their order; a column with no plan allocates nothing
  (one early return, no more work on a column's set points). The three threads share the two Gradle slots: each
  counts the running Gradle wrapper clients before an invocation and starts only below two.
- 2026-12-03, 12:00: decisions of the main thread, open to veto. Brief 20: its hold on the three shared files lifted
  with care rules (brief 19 not yet merged; the merge resolves any overlap); its Wall page runs the 60 classes its
  code and `tours.json` reach, the 243 readers of `en_us.json` wait for the final lane. Brief 23: the before and
  after comparison is structural (statuses, keys, shapes; two runs of one code differ in their numbers, because the
  engine's solves end on worker threads); `FluidWorldAuthority.viewer()` added so one cadence builds an island's
  presentation once, not once a host (about 90 % of a cadence's allocation, measured in the yard plant).
  **Incident:** the Gradle count check I gave matched only `GradleWrapperMain`; a wrapper runs as
  `-jar gradle-wrapper.jar`, so three Gradle clients ran for about 36 s. The check now uses `jcmd -l` on both forms;
  all three threads have it.
- 2026-12-03: brief 19 built on `claude/control-tutorial-dd42c3`, one commit a step: 1 `f21cf916e` the criterion
  `icheme:control_state` (`ControlCondition`, fired once per `controllers` row from `ControlPanelMenu.send`; program
  = `holdsProgram` or a `program` view, the parent's form); 2 `7bf8ec6fd` the six cards, `Card.State.units` and
  `Card.wide` (a case card takes the glass's whole width and hides the chapter door; the filter at 0.85 of its
  template's spacing; the parent's decision); 3 `a4d719f12` the chapter, its 14 advancements, 7 terms and lines
  (step 0: line 2 says "switch it to Auto", the parent's option A); 4 `91ebd8a84` the photos `control_old`,
  `control_now` (the old `simulator.png`, byte for byte) and the DWSIM `simulator`, `PhotoAssets` keeping a PNG whose
  original is missing (the 13 others byte-identical); 5 `9a3d1f291` `ControlRender` and what its sheets showed: wire
  values the painter dropped for want of room (the ratio's wild flow and output; the last hold-to-valve wire of the
  cascade, override and compensated cases; the filter's pressures and limit), fixed by spacing in the cards only (the
  Program page's templates unchanged), with a test that every output's wire shows its value at 464 by 254; the
  compensated case's wires uncrossed; the loop card's texts apart at 312 by 232. Runs, each recorded and saved:
  step 1 62 classes (314 tests), step 2 222 + 16 classes (1379 + 82 + 74 tests), steps 3 and 4 230 classes each
  (1308 + 82 + 74 tests; step 3's one failure, `GuidePageTest`'s chapter list, fixed), step 5 32 classes (128 tests);
  0 failures at each step's end. Nothing ran in a world or a client.
- 2026-12-03, 12:10: brief 19 reviewed by the main thread (the diff; the card, step, term and photo sheets in both
  themes and at the small window) and merged into the batch branch, compile only. Follow-ups, given to brief 22's
  thread: the tour line `tour.control.loop.2` says On and Off where the selector reads Hand | Auto; the Program
  page's templates drop wire values for want of room, as the cards did; the cards' temperatures, chosen in kelvin,
  read 76.85 °C.

- 2026-12-03: brief 20, the display wall, built on `claude/control-wall-346bad` (Opus high, its own worktree), steps 1 to 8 in order 1, 3, 2, 4, 6, 5, 7, 8 (step 2 needs step 3's fact): `WallShapes` (`03b307c12`); the fact `wall`, `WallEdit`, `icheme-33` (`c2621827d`); the block, item, block entity, stand-in model and the wall rules at a placement and a removal (`c1204d03b`); `WallPainter` and sheet 20 (`e28d66281`); `WallFeed`, `WallWatch`, `WallDisplay` (`093c61de2`); the Wall tab and its tour (`c7d072062`); the world drawing, the look line and `WallOpen` (`b9b9c562b`, compile only); the documents. Each step's picks pass; the readers of `en_us.json` (243 at step 5, 247 at step 7) left to the final lane on the main thread's decision. Brief 19 merged into this branch at the batch branch's 096563643, compile only.
- 2026-12-03, 12:43: brief 20 merged into the batch branch. Its tree is the one the thread compiled after it merged
  brief 19 (`dcaa69c1d`: main, test and GameTest sources); no test ran on the merge. Looked at by the main thread: the
  27 wall sheets (three layouts, four sizes, alarm states, hit lists) and the Wall page's eight sheets. A review of
  the diff by a subagent (Opus high: saves, packet handlers, the multiblock's rules, the client drawing, leaks) is
  running; its findings go to the wall thread with brief 21. Decisions of the main thread, open to veto: brief 22's
  review rig (`HeatExchangerReviewWorld`'s kettle tubes) holds a 120 °C outlet in place of a 0.5 MW duty; a new air
  cooler is off with its fans at full speed and its page offers On with a 40 °C outlet draft; briefs 22 and 23 leave
  the classes picked only for `en_us.json` or for `FluidWorldAuthority`'s class file to the final lane.
- 2026-12-03, 12:49: the display panel's look, built by the main thread from references (owner rule: the main
  thread builds a look). `tools/pump-sprites/DisplayPanelAssets.java` replaces brief 20's stand-in: dark glass with
  hairline seams, a slim dark trim on each edge with no neighbour (1 px proud, over the picture's edge), a status
  lamp at the wall's lower right corner, and a detailed back (slotted rack uprights that run on from panel to panel,
  a service hatch, louvres, an ID plate, an earth stud, a fan grille, a cable gland); 21 faces a panel; the cue list
  and the reference files are in the tool's README. Judged on the software preview of a 7 by 4 wall
  (`probes/wall_preview.py`), front, rear and grazing views; not seen in a client. The block's collision box and its
  blockstate properties are unchanged; the item shows one framed panel. The look is the main thread's choice, open
  to the owner's veto.
- 2026-12-03, 12:55: the review of brief 20's diff (a subagent, Opus high, read only) found nine defects; all nine went
  to the wall thread to fix before brief 21's step 1. Two are high, each ending in "Duplicate controller facts" and a
  world that refuses to load: (1) a wall record stays on its old origin cell when that panel is broken and the rest is
  no wall, so a Control station or a Controller box placed there registers a second record at that position; (2) a
  panel that arrives without an item placement (`/setblock`, a structure) or beside an unloaded chunk joins two walls,
  and the winner's record moves onto the loser's. Decisions of the main thread: a record's position is always a cell
  that holds one of its own panels (a component that is no wall anchors its record at its lowest, then leftmost
  panel; no special case for walls in the position index); a component holding two or more records changes none of
  them and shows a state word until the parts are apart again. The other seven: a chunk read with no loaded check
  in `ControlPanelMenu.stillValid` (every tick, every control menu), the face culled with its origin's section, Back
  from a wall's station, the first watcher's view a cadence late and a watch never sent again, one memoized
  `RenderType` for every texture target ever made, a neighbour read with no loaded check, a view sent again on every
  watch packet. Clean by the review: saves otherwise, packet bounds, pistons and contraptions, the off-screen draw's
  state, server-side leaks, dedicated-server safety.

- 2026-12-03: brief 22 built on `claude/control-tutorial-dd42c3` (the owner's word: the heat units' duty control mode
  removed, no backward compatibility): 1 `ac154095d` the handle `HEAT_DUTY` and its law; 2 and 3 in one commit
  `e8ff44d59` (they share files and do not compile apart; the parent accepted) `HeatUnit.Mode.DUTY`, the trim's duty
  mode and `HeatControl.Target.DUTY` with every branch (the step solver's duty row of a bypass, the duty mix target),
  `FORMATS.md`'s removed names, the review rig's kettle on a 120 °C tube outlet (393.15 K, low limit 0), and the page:
  the "Control mode" group only on an exchanger side (outlet temperature and ratio; a feed-only side ratio), none on
  a fired heater, an air cooler or a kettle's tubes, no fan speed choice, a fitted bypass's Auto with its temperature
  only; 4 `dc5727c3e` the code guide and the kettle pool's note; 5 `f814064f3` brief 19's follow-ups: the Program
  page's templates take the cards' spacing (the cards now use the templates' own places) with the gate
  `ProgramDiagramTest.everyTemplatesOutputWiresShowTheirValuesAt464`, the cases' kelvins read round (80.00 and
  82.00 °C, the override 70.00 °C, the compensated bias 348.65 K), `tour.control.loop.2` says Auto and Hand. No
  protocol number taken (the trim payload's legal ordinals OFF 0 and OUTLET_TEMPERATURE 1 unchanged); no corpus image
  named a removed constant. Runs, each recorded: step 1 253 classes (1478 + 82 + 74 result files), steps 2 and 3 559
  classes (3378 + 98 + 174 tests), step 5 66 classes (382 + 30 tests; its one failure, the new gate at the override's
  fitted zoom, fixed and its class run again, 9 tests); 0 failures at each step's end. Not run: the classes whose only
  changed input is `en_us.json` (62 at steps 2 and 3, 174 at step 5), as the parent decided; they run in the final lane.- 2026-12-03, 13:30: brief 22 reviewed by the main thread (its report in this file's lines above; the air cooler's,
  the fired heater's and the exchanger's page sheets in both themes: no "Control mode" group on the first two, a
  thermal trim's Manual and Auto with its temperature on the third) and merged into the batch branch; the merged
  tree compiles (main, test and GameTest sources); no test ran on the merge. The thread's last commit had stored
  this file with CRLF line ends in the repository (every line differed); the merge takes the three texts with LF
  and keeps both sides' lines. Brief 25 written (`tmp/control-briefs/BRIEF-25.md`: merge preparation, first part:
  the CHANGELOG entry, the code guide, the tutorial's display wall step, the tooling cleanup) for the tutorial
  thread; the translation commit, the version line and the final lane wait for the final code.
- 2026-12-03, 13:48: decisions of the main thread on the performance thread's questions (open to the owner's veto).
  (1) Its fix 10 (`PlantSources.key` reads the stored island through a new one-line `FluidWorldAuthority.islandShape`,
  not the presented one; *measured* by the thread, yard with eight walls: 4392 → 3455 kB a cadence) makes `select`
  pick 321 classes, because every class that loads `FluidWorldAuthority` is picked. As for its fix 1: a class picked
  only through that file's class file is left to the final lane (no existing method of the file changed); the picks
  of the commit's other files run. (2) A watched wall costs about 228 kB a cadence after the fixes (7914 → 3455 kB
  for eight on the yard, 1820 kB above the settled cadence); a wall's view built from less than a full station
  snapshot (*candidate*: about 70 % less) is not built: a second builder is a second path to keep in step, and the
  cost is under the 300 kB line. It goes into the performance review as a proposal. (3) Brief 24's harness parts
  (the length property, `soak-control.csv`, the hold report capture) start now with one short run; the long run
  waits for the yard.
- 2026-12-03, 13:55: brief 25 (merge preparation, first part; the tutorial thread, Opus medium) reviewed by the main
  thread and merged into the batch branch: the CHANGELOG entry under `[Unreleased]` (Added, Changed, Removed; its
  format and protocol numbers checked against `FORMATS.md`, `NetworkProtocol.VERSION` and `main`: `icheme_control`
  6 → 7, `icheme-30` → `icheme-33`; a marked line holds the place of briefs 21, 23 and 24), the code guide checked
  against the branch (snapshot lines at `c13ed3c79`; `README.md` 149 lines), the Field Guide's display wall step
  `control/wall` after `console` with its advancement and the term "display wall" (its sheet looked at in both
  themes and at 320 by 240), the tool rows. The thread's run: 99 classes, 587 tests, 0 failures (*read* in its
  report). No Java under `src/` changed, so no compile on the merge. Corrected by the main thread after the merge:
  the CHANGELOG's Control station line named a Loops page, which brief 13 replaced with the Flowsheet
  (`DcsView.Tab`: Flowsheet, Tags, Trends, Wall). Left for the second part: the marked line, `tools/control-bench/`'s
  row, the snapshot lines after the last merges.
- 2026-12-03, 13:55: the translation's first pass started before the code is final, to save waiting (a decision of
  the main thread, open to the owner's veto): four subagents (Sonnet, medium effort: a translation pass is
  mechanical work), one a language (zh_cn, fr_fr, es_es, ja_jp), each on the 763 lines its file lacks and the 15 to
  52 lines whose English changed (`tools/localization/stale-translations.js`), with work lists and a join script in
  `tmp/control-translate/`. Nothing is committed until `en_us.json` is final (the wall's fixes and the yard may add
  lines); the lines added after this pass get a second, small pass, and the batch gets one translation commit.
- 2026-12-03, 14:00: the wall thread's fixes for the nine defects of brief 20's review read by the main thread and
  picked into the batch branch (`7fb938ca1`: defects 1 and 2; `0c9ae1876`: defects 3 to 9; by cherry-pick, so the
  performance thread gets them without the yard's first version, which the wall thread still reworks). A record
  whose component is no wall stands on that component's lowest, then leftmost panel; a component holding two or
  more records moves none and shows TWO WALLS JOINED (a new `WallShapes.State`, saved by name; one new English
  line). The thread's runs (*read* in its report): 47 classes and 357 tests, then 62 classes and 446 tests, 0
  failures; `WallShapesTest`'s two-records case now expects no record and no move (it expected the first to move).
  One case left open by the fix, sent back to the thread as a further commit (a decision of the main thread): in
  the joined state a record whose origin panel is broken while the parts are still joined stands on an empty cell
  again; such a record moves to the lowest, then leftmost panel inside its own rectangle that no other record
  stands on. The picked tree compiles (main, test and GameTest sources); no test ran on the pick.
- 2026-12-03, 14:06: the translation's first pass is in the working tree, not committed (zh_cn 816, fr_fr 780, es_es
  779, ja_jp 790 lines written; each file 6224 of 6224 keys, `tools/localization/check.js` OK). The main thread
  read samples of each and corrected 13 lines (`tmp/control-translate/review-fixes.js`): the Japanese "Unit %s of
  %s" (a count and its total), the French latch wording (réarmer, as the file's machine Reset), and the
  substation's lines below. `status-words.js` lists 9 to 16 dropped status words a language, all in lines older
  than this batch (VDU, CFB, NPSH, the driver names, GOVERNED): not changed here, for the owner. The two language
  tests were run once on this tree to keep their failures out of the final lane: `LanguageFilesTest` passes;
  `UnitTextTest` failed twice, both from brief 18, which could not run it before the translation: (1) the
  equipment gate's class list lacked `science/fluid/SimulationTime`, which `ElectricStore.bufferMinutes` reads for
  the substation's rating line (`NoClassDefFoundError`): the class is added to the list in `build.gradle`; (2) the
  substation's kind line was 443 px wide against 411 in English ("oil-filled" removed: 397 px), and its French and
  Spanish kind, constructor and datasheet lines were too wide (shortened). After both, `UnitTextTest` passes
  (`94cbd15fe`). English lines the translators found unclear, left as they are: the Program page's `sign.tag`
  "Tag" beside `block.tag` "Reading"; the filter keys `filter.n` "Speed" and `filter.a` "Analysis".
- 2026-12-03: brief 21, the test world's control yard, built on `claude/control-wall-346bad` (brief 20's thread, Opus
  high), one commit a step: the place rule, pads and signs with `ControlYardTest` (`c9263a837`); the monitoring station
  and `ControlYardGameTests` (`3044c6399`, compile only); examples 1, 2, 3 and 8 with `ControlExamplesTest`
  (`1babef742`); examples 4 and 5 (`547b04d6c`); examples 6 and 7 and `ControlExamplesGameTests` (`ab4ffab07`, compile
  only); the documents. Tests: 14 picked classes, 94 tests, one failure (an inverted assertion in `ControlYardTest`,
  fixed and re-run alone). No engine, law, format, packet, screen, block, template or language change; no flag field.
  Rig numbers changed against the brief, by the drum shapes the code accepts (diameters in 0.5 m steps, whole-metre
  tangents): the lying drum 11.5 m³, the standing drum and the tanks 4.42 m³, the hot tank 1.83 m³ (about 12, 4 and 2);
  the vessels start empty (a placed vessel is empty), not at 60 % or 50 %. A DCS runs no program, so each example with
  a program or a hosted loop has a local controller box on its pad, watched by the pad's station.
- 2026-12-03: brief 20's review fixes on `claude/control-wall-346bad`: 1 and 2 (`814d2f34e`: a record stands on one of
  its own panels; a component holding two records moves nothing and shows TWO WALLS JOINED) and 3 to 9 (`fd783ada6`).
  Tests: 47 picked classes, 357 tests, then 62 classes, 446 tests, no failure (the language readers left out). A
  result the review called clean changed: `WallShapesTest`'s two-records case now keeps both records untouched.
- 2026-12-03: brief 21 rework (`5aba894e9`): the parent's layout (main wall at S-10 on a base of 4, station at S-4
  facing south, operator at S-3 facing north; pads the same way), the plant's nine sensors fitted at the build, examples 1,
  3, 6 and 8 on a 1.047 m³ tank so each shows its point within five minutes. Tests: 15 picked classes, 97 tests, no
  failure (one plan error found and fixed first).
- 2026-12-03: the parent's review of brief 20's fixes: a joined record whose origin panel broke at the seam moves onto a
  free panel of its own rectangle (`67434e4bc`); the pads' west strip a walkway, every rig east of x 4, the box facing
  west (`6761b8224`). Tests: 40 picked classes, 335 tests, no failure.
- 2026-12-03, 14:21: brief 21 (the test world's control yard) merged into the batch branch (`dbd72d5ae`; the merged
  tree compiles: main, test and GameTest sources; no test ran on the merge; the thread's run, *read* in its report:
  40 classes, 335 tests, 0 failures; its GameTests compiled only; **nothing of the yard has run in a world**). The
  main thread checked the examples' hand calculation in `ControlExamples`' class comment (tank 1.047 m³; example 1:
  522 kg to 50 % at 2 kg/s, 261 s; example 3: 988 kg to 90 % at a net 4 kg/s, 247 s; example 6: 623 kg to 60 % in
  249 s, then 458 kg down to 20 % at a net 1.5 kg/s, 305 s, mix 46.2 °C; example 8: 705 kg each way at 5 kg/s, a
  period of 282 s): the numbers hold. A read-only review of the yard's code runs on a subagent (Opus high); its
  findings go to the wall thread. Decisions of the main thread (open to the owner's veto): the wall thread's layout
  change accepted (the main thread's own layout put the Control station's 2.0 m monitor in the sight line: the main
  wall stands on a base 4 blocks high, a pad's station stands at its south-west corner and the pad's west strip is
  a walkway); in the runs that follow, the yard's and the wall's files stay with the wall thread and the plant and
  the soak harness with the performance thread.
- 2026-12-03, 14:21: the test world's start stops at its DRIVE step (*measured* by the performance thread on the
  batch tip; on `main` too by *reading*, never run there: since the plant's motors went to FE power, `b21c35337`,
  2026-12-01). Expected: a motor's data port binds at its own structure. The code binds only where a shell block
  stands at the shaft unit's registered position, the corner of the structure's bounding box; for 64 motor shapes
  and 4 pump shapes (*measured* on `ShapeRasterizer`, every size and heading) that corner holds no shell cell, so
  the plant's two charge-pump motors never bind and `chargeDriven()` stays false. Decision of the main thread: one
  reader for a shaft unit's shell, at its shaft end cell (a shaft leaves its casing there) where the measurement
  over every kind, size and heading confirms it, else the corner first and then the shaft ends; saved unit
  positions do not move. The performance thread builds it with a test over every shape and a world test.
- 2026-12-03, 14:38: the yard's first world run and its code review, and the decisions of the main thread on both
  (open to the owner's veto). The run (*measured* by the performance thread on the batch branch plus its motor bind
  fix `7356175ef`, 2 400 ticks after the start's end): the start passes DRIVE at tick 400 and ends at tick 6103, no
  hold in 24 samples, the yard builds with shift 0 (`control_yard done` near tick 6700), but cable routes are
  refused (`No free cable path`): examples 4 and 5 stop, examples 2, 3, 6, 7 and 8 leave one or two sockets out,
  the plant's station binds 12 of 21 sockets. The review (a subagent, Opus high, read only) found eight defects,
  three medium: (1) a valve on a north-south line has its socket one cell west, and the rigs' lines at x 4 put those
  sockets inside the walkway the main thread asked for, where no cable may run (example 3's cutoff, example 8's
  feed shutoff and example 7's A valves are never driven; the unit test did not model socket cells): the walkway
  becomes x 0 to 2 and x 3 the socket and cable lane, and the unit test models every fitting's socket; (2) a chunk
  the yard shares with the plant loses its force-load when the plant's start ends: one ledger with an owner a
  claim; (3) a reload loses example 6's switch-on and the station's cabling, and a watch has no patience limit: the
  limit is added, the reload case stays a known limit of the test world's jobs (open item). Low: example 6 reached
  its guard at 554 s, not within 300 s (its switch-on level is lowered); example 7 waited 60 s for sockets that do
  not exist; a comment on fact writes; a timed-out GameTest left its rig. All went to the wall thread, which also
  takes `PlantBuilder`'s cable routing for this fix and proves the examples in a world. The one-hour run waits for
  it. The performance thread's other points: the timed pairs (5 claims, about 35 minutes with the machine alone)
  run after the long run; a console page's view built only from its page's part of the snapshot (+111 MB and 41 ms
  a cadence for an open page on the large plant, *measured* on a shared machine) is not built in this batch and
  stands with the wall's lean view as the review's first proposal. A read-only review of the performance thread's
  source changes runs on a second subagent (Opus high).
- 2026-12-03: the yard's first world run (the performance thread's short run) left 11 example sockets out and stopped
  examples 4 and 5. Causes (*read* in its log and the code): every left-out socket was the west socket of a valve at
  x 4, inside the walkway's cable reservation (x 0 to 3, all heights), all six neighbours reserved or the valve's own
  pipe; examples 4 and 5 stopped because the old chain's lay walled in the socket at (4, 0, 8) with its own first leg
  (its pre-check searched with fewer cells taken than the lay did) and threw. Fixes on `claude/control-wall-346bad`:
  the yard's cable is a tree (`CableTree`: the search that decides a socket is the one that lays it, every leg from
  any cell of the cable laid so far; a socket no run reaches is left out, never a fault); the rigs one cell further
  east (the feed valves on an east-west run with their sockets south, example 7's branch A at x 5); the walkway kept
  at x 0 to 3. The plant's own cables are untouched (`PlantBuilder.lay` and `cableRoute` not edited). The parent's
  review in the same pass: one ledger of forced chunks with an owner per claim (`ForcedChunks`: the plant's builder,
  the yard), example 5's and 6's holds given limits (the search law refused them, SET LIMITS), example 6 on at 35 %
  (337 kg in 135 s, then 172 kg to 20 % in 115 s), example 7's program on once its supply runs, the watch ended
  after twice the hand-calculated time, the ports phase waits only for fittings with a data socket, nine plant
  sensors (not five), the yard's facts written on the server tick (javadoc), and every example GameTest removes its
  rig and lets its chunks go on every exit. The example GameTests are review tests (`icheme_review`), run only when
  named.
- 2026-12-03, 15:00: the wall thread's fix for the yard's refused cables and the review's eight items merged into the
  batch branch (`a5db36177`; the merged tree compiles; the thread's unit runs *read* in its report: 17 picked
  classes, `ControlExamplesTest` 6, `CableTreeTest` 4, `ForcedChunksTest` 3 and the equipment gate's 26, all
  passing; its example GameTests 1 to 8 and the yard test were still running in a world at the merge). The causes
  it *read* from the run's log: the eleven left-out sockets were the west sockets of valves at x 4 inside the
  walkway; examples 4 and 5 stopped because the cable was laid as a chain whose earlier leg walled in a later one
  (the main thread's guess, a shared front cell, was wrong). The fix: the yard's cable is one tree grown from the
  whole cable laid so far (`testworld/CableTree`, pure), the walkway stays x 0 to 3 and the rigs stand one cell
  east; `PlantBuilder`'s routes are not edited. The review of the performance thread's source changes (a subagent,
  Opus high, read only) found no high or medium defect and two low ones, both fixed by that thread (`76de7ffbc`:
  the Field Guide's control trigger fires every cadence again, also when an unchanged view is not sent;
  `561e883d0`: a port's copy follows the port when a motor's bind moves to its shaft end cell). The one-hour run
  of the test world was released to the performance thread at 15:00, with an early check after the yard's build.
- 2026-12-03, 15:08: brief 23 (the performance thread's branch at `12b589e22`) merged into the batch branch
  (`5c3bda149`; the merged tree compiles: main, test and GameTest sources; no test ran on the merge; the thread's
  last picked run, *read* in its report: 116 classes, 810 tests, 0 failures; its new GameTests compiled only):
  `tools/control-bench/`, the ten performance fixes and the two fixes of their review, `PERFORMANCE_REVIEW.md`,
  the shaft unit's shell read at its first shaft end cell (`ShaftParts.shell`, `7356175ef`: the rule holds for all
  2 420 shapes of every shaft kind, 1 549 of them with no shell cell at the corner, *measured* by the thread), and
  the soak harness's length property and `soak-control.csv`. On the main thread's question about the large bench
  plant's `bits` (31 to 37 of 180 statuses a cadence differing between the base and the final tree): a second run
  of the final tree differs from the first by 25 to 30 statuses a cadence, so the same tree differs from itself by
  as much (*measured*; each run's window starts at another online tick, 3219, 3221 and 3235); the review says so
  in place of "results stay exact" for the large plant, whose exactness rests on the yard's `bits`, the unit
  tests and the reading of each fix. The one-hour run's early check (*measured*, started 15:02): every pad's cable
  joined, no refused route, no example stopped; the plant's station still binds 12 of 21 sockets (candidate: the
  yard looks for a block at a unit's corner cell) and example 3 read 100 % with no feed and no drain where its
  table expects a drain after the latch: both sent to the wall thread. Order chosen for the end (main thread): the
  final lane first, then the timed pairs with the machine alone, then the merge.
- 2026-12-03: the yard's GameTests run (wall thread, `runReviewWorldServer`, *measured*): examples 1, 2, 4, 7 and 8 pass;
  3, 5 and 6 fail. Example 3: at the default time factor (4) a cadence is 20 process seconds, 80 kg at its net 4 kg/s
  (7.6 %), so the latch at 90 % shuts the feed only once the tank is full (91.5 % at one cadence, 100 % at the next);
  the liquid-full tank then sits at 0.77 bar with feed and drain at 0, its vent passing nothing (*candidate*: the
  rigid full vessel). Examples 5 and 6 do not settle in 7 200 process seconds (5: cold 0.3 kg/s and mix 56.7 °C;
  6: level 15.6 %, hot 4.8 kg/s). The station binds 19 of 21 sockets once a unit's port is found by its structure's
  origin (`7c6fceb10`); the two motors stayed out on that tree, before the shaft end port fix merged. Three bound
  sockets take no cable: two cabin heaters' (their cells hold creative power blocks) and the desalter's (its cell
  holds a shell). The example GameTests judge a valve by its flow: a box's switch is a plan in the solve, not an
  edit of the valve's registration (`288bb2c74`).
- 2026-12-03, 15:35: the examples sized for the default time factor (wall thread, `21b04a2ce`): every flow a quarter
  (1 feed 0.5 kg/s; 2 feed 0.0125; 3 feed 1.5, drain 0.5; 4 A 1; 5 hot 0.5; 6 refill 0.625, cold 1, the holds 0 to
  1.5; 7 supply 0.75; 8 feed and drain 1.25), the hand table in process seconds and seconds of play with the level a
  cadence moves, and the rule in the class comment and a unit test: no example moves a level more than 2.5 % a
  cadence at the default factor where a program acts (the largest, example 8, 2.1 %; example 3 2.0 % at its latch).
  No valve or bore changed. *Measured* (`runReviewWorldServer`, examples 1 to 8 and the yard in one run): 1, 2, 3, 4,
  7 and 8 pass; 5 and 6 fail, both in a limit cycle of the search law (5: cold 0 to 1 kg/s, mix 48 to 59 °C, its
  mean 52.6 °C; 6: the guard takes the hot valve and cycles 0 to 1.5 kg/s, level 17 to 21 %), traced a row a cadence
  in `tmp/control-examples/trace-ex5.csv` and `trace-ex6.csv`; open items, the laws unchanged. The yard test binds
  all 21 of the station's sockets and fails only on the three that take no cable (sent to the performance thread).
- 2026-12-03, 15:35: the yard's examples in a world, and the decisions of the main thread (open to the owner's veto).
  First world runs of the example GameTests (wall thread, *measured*): examples 1, 2, 4, 7 and 8 passed; 3, 5 and 6
  failed. **Example 3** was the main thread's sizing error: it sized in play seconds, and at the default time
  factor 4 a cadence is 20 process seconds, so the tank moved 7.6 % a cadence, the latch at 90 % saw 91.5 % and its
  write landed at 100 %. Every example's flow is now divided by 4 (`21b04a2ce`, merged at `237b2d82f`, the tree
  the thread compiled): the table gives process and play seconds and the level moved a cadence, at most 2.5 %
  where a program acts (a unit test holds the rule). After the resize (*measured*, one review run of examples 1 to
  8 and the yard): 1, 2, 3, 4, 7 and 8 pass; 5, 6 and the yard's station test fail. The station test fails on the
  desalter's interface reading only: all 21 sockets bind, and the cable leaves out three (below).
  **Example 5, cascade** (*measured*, 360 rows in the thread's `tmp/control-examples/trace-ex5.csv`): the outer
  hold's output runs from limit to limit in a cycle of about 13 cadences (cold 0 to 1 kg/s, mix 48 to 59 °C; the
  mean is right: 325.76 K against 325.65). The mix temperature follows a step of the cold flow over several
  cadences (327.74, 327.47, 326.84, 325.82, 324.95, 324.39 K after the first step, toward 325.65 K), and the box
  decides more than once a cadence (in 320 of 357 rows the hold's cells had moved between rows). *Read* in
  `SearchLaw`: the law takes "the pv it gets now" as "what the last output gave", a response complete within one
  scan. So the law is given a process slower than its scan and steps again before its last move has arrived.
  **Example 6, override** (*measured*, 333 rows, `trace-ex6.csv`): the guard does take the valve after the
  resize, but both holds wind up at their limit while the other leads, and the level cycles 17.3 to 21.3 % with
  the hot flow between 0 and 1.5 kg/s; a level integrates its flow, which the secant does not expect. No law and
  no template is changed in this batch: both are open items for the owner with options (a hold that steps only on
  a settled reading; a hold that tracks what was applied, for a cascade and behind a selector), and their two
  GameTests stay review tests run by name. **A liquid-full tank** (example 3 before the resize, trace
  `gt-3trace2.log`): at 100 % it sat at 0.77 bar with no feed, no drain and nothing through its vent; noted for
  the owner as a fluid question. **Three plant sockets take no cable** (*read* and computed by the performance
  thread): the two cabin heaters' data cell holds the creative power block the plant builder places on the
  terminal box's first free face (a rig fault; that thread fixes it after the long run); the desalter's data gland
  faces its own vessel in every heading, so its cable cell is one of its own shell cells and no data cable can
  reach a desalter (an equipment layout defect on `main` too; reported, not fixed: a moved gland changes a layout).
- 2026-12-03, 16:06: merge preparation, second part, by the main thread. The long run is accepted (the performance
  thread's `LONG_RUN_REVIEW.md`, merged at `27df9af2b`: 72 000 online ticks from 15:02 to 16:03 with no hold; 25
  islands, 19 953 accepted steps, none rejected; examples 1, 2, 4 and 7 in band the whole hour and example 8
  cycling 18.8 to 80.1 % with a period of 71.7 s of play; the rigs in that run are the ones before the resize, and
  examples 3, 5 and 6 read as the line of 15:35 says). The translation commit is made (`16b7452c5`; every file
  6224 of 6224 keys; `stale-translations.js` still lists 41, 4, 3 and 15 lines whose English changed and whose
  translation stays: the main thread sampled them, the English had only spelled out an abbreviation). The
  CHANGELOG's entries are complete under `[Unreleased]` (the yard, the bench and its savings, the shaft end port
  fix under Fixed, the long run); the code guide's chapters carry the performance fixes (that thread, `b036b63ae`)
  and the display wall's and the test world's rows (`d9ef0e7fa`); `main-reach.pl` lists six classes, none of this
  batch; no git-ignored file is tracked. Left: the performance thread's cabin heater rig fix with its short yard
  run, the final lane, the timed pairs with the machine alone, the version line (0.39.0, the owner's word) and the
  merge to `main`.
- 2026-12-03, 16:36: the final lane at `0f7b11469` (`lane.sh head`, 16:15 to 16:31, exit 0; output in
  `tmp/merge-lane/head/`, not tracked), read by the main thread. `test` 706 of 763 classes, `holdGates` 10 of 11,
  `equipmentGates` 40 of 40: 4 776 tests, 0 failed (`LanguageFilesTest` and `UnitTextTest` among them). Chain-100
  exact. **GameTests: 142 of 159 passed, 17 failed** (11 are tests of this batch, which had only run by name in
  their build threads; 6 are tests of `main` whose files this batch did not change). Campaigns, against the lane
  of 2026-12-01 at `0442a3fff` (15, 13 and 31 clean): cold 15 of 18 clean (holds 226, 473, 514, the same three),
  bundled 14 of 14 (579 clean now), coking 30 of 36 (6, 246, 279, 431, 621 as before, and 118 on the wall
  deadline, which the lanes of 0.38.1 and 0.38.2 also held): no seed holds that no earlier lane held, so no new
  hold. The 17 GameTests (*read* in the log, causes are candidates until the threads report): the plant sheet
  test's failure leaves reservoir #448 and pump #449 registered and every later wait for a plant's removal
  names them (6 or 7 tests); a failed test keeps its blocks and two neighbours meet them; the two display wall
  tests fail in one second on pads 6 cells apart with rigs 5 panels long; own roots to explain are the level
  valve's own controller (level at 100 % where 50 % is asked), the plant sheet's single stream, the turbine not
  following its generator's order (450 kW against 225 kW), the inline pump's controller in HAND, and the console
  that was not placed. Decision of the main thread: both live threads diagnose and fix their sets (performance
  thread 14, wall thread 3), a fix goes where the fault is and no assertion is weakened; then a second lane with
  `LANE_SINCE=0f7b11469`; the timed pairs wait until after it, and the merge waits for 159 of 159.
- 2026-12-03, 16:48: three GameTests of the final lane at `0f7b11469` fixed (wall thread; the batch head merged first).
  Display wall: each test counted every wall in the dimension and the five start in one tick, so the refused-join
  test's two walls failed the split and gap tests (*read*); each now counts the walls on its own pad and removes its
  panels (`e0998f050`). Console open: its console cell held the barrier shell the GameTest framework builds round
  its one-cell template, so a player's placement was refused (*measured*: `minecraft:barrier`), and its edit set a
  mass flow on a valve with no sensor selected, which `ValveSignal.select` acknowledges and leaves at its old target
  (*measured*: "Applied", 1.0 kg/s); the console stands at (2, 2, 2) and the edit selects a flowmeter fitted on the
  valve (`41c36834e`). `-PfluidGameTestBatches` runs named fluid batches alone (`fcf1e9819`). *Measured*: the
  display-wall and console-open batches, 6 tests, pass together in a fresh world; production code unchanged.
- 2026-12-03, 16:49: the wall thread's three GameTest fixes reviewed and merged by the main thread (`83928ed28`; test
  code only, the source tree the thread ran: 6 of 6 tests of the batches `display-wall` and `console-open` in one
  fresh world). The main thread's candidate for the wall tests (panels joining across the pad border) was wrong:
  the cause was `walls()` counting every wall record of the dimension while the batch's five tests start in one
  tick. The console test was stale in two points (its cell held the framework's barrier; its edit set a target on
  a valve with no sensor selected). The code guide's verification row names the new option
  `-PfluidGameTestBatches`. Noted for the owner, not changed: an edit that sets a control valve's target while no
  sensor is selected is answered "Applied" and changes nothing; this is the valve sensor rule of 2026-11-17 on
  `main` (`ValveSignal.select` keeps the targets), reached here by a hand-built payload; whether the screen can
  send it, and whether the server should refuse it, is open.
- 2026-12-03, 16:55: the performance thread's roots for its 14 GameTests (its timed update, *measured* in clean worlds
  one class at a time; fixes not yet in), and the main thread's decisions (open to the owner's veto). A correction
  first: `HostedValveGameTests`, `PlantSheetGameTests`, three of the five `DriveControlGameTests` and
  `HeatMoverControlGameTests` were committed compiled only (`fe23c905a`, `445df06ea`, `606fcaffa`, `f00b19400`);
  the lane was their first world run. **Three product defects:** (1) a generator draws a data socket that nothing
  binds (the 100-tick loop binds motors only), so its own controller answers NO DATA LINK and the turbine never
  follows its order; (2) `ControlPublication`'s output list leaves out an in-line mover, so an in-line pump's own
  controller shows no output (HAND) while it controls; (3) the console's plant sheet gets a tile's port only from
  the compiler's tank contacts, which exist for reservoirs only, so every stream between a pump and an in-line
  valve is dropped (one stream where three stand). **Rig faults:** an unbounded feed of 1 050 kg/s through a fully
  open level valve (the hosted valve's and the in-line pump's drums stay full); a motor's cable that reaches its
  probe and not its pump; a per-tick FE feed that runs on after the plant is removed. **The cascade:** a failed
  test keeps its plant, and `PlantBuilder.removed()` checks every registration in a box of 24 to 27 blocks while
  neighbours stand 6 to 7 apart; all six failures of `main`'s tests follow from it. Decisions: the plant sheet's
  fix goes in `PlantSources` (the sheet's own stage: the ends found from the node's ports and the compiled pipes,
  resolved on a topology change), not in the compiler, so the fluid core and its references stay untouched, with
  a unit test on an island from the real compiler (brief 13's tests fed hand fixtures); the generator is bound in
  the same loop through `ShaftParts.shell`; in-line movers join the output list; `PlantBuilder.removed()` stays
  as on `main` (an open item: a failed GameTest fails its neighbours).
- 2026-12-03, 17:53: the performance thread's lane fixes reviewed and merged by the main thread (the source tree the
  thread ran: its 14 batches in one fresh world, 15 tests pass; picks of 365 and 114 classes pass; a test world
  start of 2 400 ticks with no hold). Reviewed by reading: the generator's bind, the in-line movers in a row's
  outputs, `PlantSources.nodeContact` with its test on the real compiler's island, `PlantSheet.sense`'s in-line
  roles, the rigs (their assertions now ask the level in band and a flow through the regulating device), and the
  motor's pressure order: `ShaftTrains.Machine.pressure` is the casing's suction plus the booked rise (both Pa,
  as `Duty.trimSpeed` reads them), the pressure the curve turns into a speed, where it was the far node of the
  casing's pipe. Decisions of the main thread (open to the owner's veto): the plant sheet test follows the
  owner's rule of 2026-12-02 (an unreached source or sink is an unnamed open end; option B, a boundary reached
  without a cable, refused); the pressure order's base is accepted as what the physics forces. `PlantBuilder.lay`
  joins a standing cable in a socket's cell; *read* by the thread: no two `lay` calls of `CrudeUnitPlant` end in
  one cell, so the test world's build is the long run's. The CHANGELOG's cost line takes the final tree's
  counters (settled 1 629 kB, an open page 1 900 kB, eight walls 3 508 kB a cadence; the walls' +53 kB since the
  tenth fix is not split among the 80 commits between). Next: the second lane with `LANE_SINCE=0f7b11469`.
- 2026-12-03, 18:05: the second lane at `a78e3ca48` (`LANE_SINCE=0f7b11469`, 17:53 to 18:03, exit 0; output in
  `tmp/merge-lane/head/`, the first lane's kept in `tmp/merge-lane/head-first/`), read by the main thread. `test`
  274 of 763 classes and `holdGates` 1 of 11: 1 803 tests, 0 failed; the regression skipped (it loads nothing
  that changed). Campaigns: cold 15 of 18 clean (226, 473, 514), bundled 13 of 14 (579 on the wall deadline, as
  in the lane of 2026-12-01), coking 30 of 36 (6, 118, 246, 279, 431, 621): the first lane's seeds, no new hold.
  **GameTests: the server stopped after about 110 of 159 tests** on a `NullPointerException` in
  `PlantSources.tankPort` (line 409, `placed.members.get(tank).shape()`): first as the failure of
  `arestoreddcsrunsanunloadedcolumnanditsmembers` (batch `column-dcs-unloaded`), then in the batch `column-dcs`
  from the control publication inside the server's tick, which ended the tick loop. *Read*: a regression of
  `2026af811`: a node that is no reservoir used to leave `tankPort` with no contact; with `nodeContact` it goes
  on, and a node on a column's tile that is no member of it has no entry. The thread's 14 batches held no
  console on a column. Back to the performance thread (the fix, a unit test of the case, the three batches
  together); then a third lane with `LANE_SINCE=a78e3ca48`. Open item for the owner: an exception in a sheet's
  build, which is display data, ends the server's tick loop.
- 2026-12-03, 18:22: the flowsheet's column fitting fix merged (`0493a22a3`, the performance thread's `3b5d73c30`,
  reviewed by reading) and the third lane on it (`LANE_SINCE=a78e3ca48`, 18:13 to 18:20, exit 0; output in
  `tmp/merge-lane/head/`, the second lane's in `head-second/`), read by the main thread. `test` 30 of 763
  classes: 224 tests, 0 failed. **GameTests: 159 of 159 pass.** Campaigns: cold 15 of 18 clean (226, 473, 514),
  bundled 14 of 14, coking 29 of 36 (6, 246, 279, 431, 621, and 118 and 157 on the wall deadline; 157 is in the
  held lists of the lanes of 0.38.1 and 0.38.2): over the three lanes of today no seed holds that no earlier lane
  held, so the batch has no new hold. Across the three lanes: 4 776, 1 803 and 224 unit tests with no failure,
  chain-100 exact in the first (not selected after: no change reaches it). Decisions of the main thread (open to
  the owner's veto): the merge to `main` goes on these three lanes with no fourth; the control publication's
  missing catch (an exception in a console's snapshot stops the server, where a device page's failure is caught
  for its page in `FluidPresentation`) is left as an option for the owner, not built now. The timed pairs are
  released to the performance thread with the machine alone.
- 2026-12-03, 19:03: the timed pairs read and merged by the main thread (`12f6d01c7`, documents only), and its
  decisions (open to the owner's veto). Four of the five claims hold with the machine alone (a large plant's
  watched Tags page 103.7 to 35.4 ms, its cadence 4.16 to 2.52 ms, decide every island 3.75 to 2.15 ms, the yard's
  eight watched walls 1.29 to 0.78 ms); the settled cadence's 1.36 to 1.19 ms lies inside the plant's run to run
  spread and is not claimed. The CHANGELOG's cost line now gives the timed numbers. **The scaling budget is not
  met on CPU**: the settled cadence costs 1.10 ms at 400 free sensors and 1.65 ms at 4 000 (+51 %, budget 20 %),
  0.55 ms a cadence of 5 s, about 0.15 µs a free sensor; allocation does not grow (−11 %). The thread's proposal
  (a cadence walks only the due and the alarmed sensors) is not built: the cost is 0.011 % of a cadence's time at
  4 000 free sensors, and the cause is a candidate, not measured apart. It stays in `PERFORMANCE_REVIEW.md` for
  the owner. Not measured: the client side (GPU of the pages and of the display wall), which needs a client run.
- 2026-12-03, 19:04: **merged into `main` as 0.39.0** (`2924945ec`, a merge with `--no-ff` of the batch head
  `e66c254b2`; `main` stood at `1dfdd5a16` and had not moved, so the merged tree is the batch head's and no test
  ran on the merge; not pushed). The version line is the owner's word ("Yes, 0.39.0"); the version step moved the
  CHANGELOG's entries under `[0.39.0] - 2026-12-03`. The status and the open items after the merge are at the top
  of this file and under "Open items"; the index row follows.

## Code areas (to change)

- `runtime/control/**`, `runtime/power/**`, `runtime/instrument/Sensor`, `network/ControlNetwork`.
- `runtime/fluid/ShaftTrains` (drive regulation), `ElectricStores` (power tags), `science/fluid/network/HeatControl`.
- `client/gui/screens/inventory/ControlPanelScreen`, `client/gui/common/ControlColumns`, a new Program page.
- A new equipment kind (substation) and a new sensor item (composition).

## Open items

**After the merge (2026-12-03), for the owner.** The lists below this one were written during the build; where they
say "compiled only" or "never run", the three lanes of 2026-12-03 ran every required GameTest.

- Not seen in a client: every screen of the batch, the display wall's drawing in the world, the sounds. The
  performance task's client run (GPU of the pages and of the wall) was not done; that side is judged by draw call
  counters and software renders only.
- The search law assumes a response within one scan. Example 5 (cascade) runs from limit to limit in a cycle of
  about 13 cadences and example 6 (override) winds up; no law or template was changed. Options: a hold that steps
  only on a settled reading; a hold that tracks what was applied. Their two GameTests are review tests run by name.
  Example 6 fixed on 2026-12-06 in batch 2026-12-04-test-world-pump-control (`CONTROL_EXAMPLE_6_REVIEW.md`): a level
  hold behind a select now runs the engine's level law; example 5 stays open.
- An exception in a console's snapshot stops the server: the control publication has no catch, where a device
  page's failure is caught for its page (`FluidPresentation`). Found by the second lane; the null that showed it is
  fixed (`3b5d73c30`), the catch is not built.
- No data cable can reach a desalter: its data gland faces its own vessel in every heading (a layout defect on
  `main` before this batch; a moved gland changes a layout). The yard station's review test fails on it.
- A liquid-full tank at 0.77 bar with no flow through its vent (example 3 before its resize): a fluid question.
- The scaling budget is not met on CPU: a settled cadence costs 1.10 ms at 400 free sensors and 1.65 ms at 4 000
  (+51 %, budget 20 %; 0.55 ms a cadence). The proposal (walk only due and alarmed sensors) is not built.
- Proposals not built: a console page's lean view (an open page on a large plant costs 114 MB and 35 ms a
  cadence) and a display wall's lean view (about 228 kB a wall); the walls' +53 kB a cadence since the tenth
  performance fix is not traced to a commit.
- An edit that sets a control valve's target while no sensor is selected is answered "Applied" and changes nothing
  (the valve sensor rule of 2026-11-17); whether the screen can send it is not checked.
- GameTest harness: a failed test keeps its plant and `PlantBuilder.removed()` checks a box of 24 to 27 blocks, so
  one failure fails its neighbours (17 failures from about 8 roots in the first lane).
- Test world: a world closed before the yard's jobs end does not resume them; a reload loses example 6's
  switch-on and the station's cabling.
- The soak harness records no alarms, and its hold capture has not been proven on a hold.
- Texts: 41, 4, 3 and 15 lines (zh, fr, es, ja) whose English changed keep their translation (sampled: an
  abbreviation spelled out); 9 to 16 status words a language are missing in lines older than this batch; the
  Program page says "Tag" on a sign and "Reading" on a block for the same thing.
- Campaign holds standing, none new: cold 226, 473, 514; coking 6, 246, 279, 431, 621; on the wall deadline and
  flipping between lanes: coking 118 and 157, bundled 579.
- Column auto regulation was kept small on the owner's word (2026-12-03): a loop on a running column's set points
  works poorly while the solver is slow.
- Not pushed. The thread branches (`claude/control-perf-e9de6c`, `claude/control-wall-346bad`,
  `claude/control-tutorial-dd42c3` and the earlier build branches) are merged and can be removed with their worktrees.

- The control yard (brief 21): nothing run in a world; both GameTest classes compiled, never run. Not proven: that
  every sensor mount and socket of the plant takes its cable (a socket on a blocked cell is left out with a warning);
  the examples' steady states and events. *Candidate* (hand calculation) times in process time from an empty start:
  in seconds of play at the default factor (since `21b04a2ce`): example 1 261 s to 50 %, 3 247 s to the cutoff, 8 175 s to its first 80 % and a period of 282 s, 6 135 s to its
  turn-on at 35 % and 115 s more to the guard at 20 %, 2 100 to 200 s; the plant's cables only after its start ends.
  Not checked: that a flowmeter tap fitted before the start's first step leaves the start's steps as they were. A
  world closed before the yard's jobs end keeps what stands and does not resume them; an existing world (flag built)
  gets no yard. A world closed while example 6 or 7 waits to switch its program on reopens with the program off (a
  later choice: example 6 arms itself with a Compare and a Latch in its own program). Open to veto: the boxes on the
  pads, the tank and the flows, example 6 written off and turned on at 35 %, example 7 written off until its supply runs,
  the rigs one cell east with the walkway kept at x 0 to 3, the
  main wall's base of 4 (not 2) and the pads' walls in their west halves.
- The display wall (brief 20): nothing run in a world or a client; the world drawing (`DisplayWallTextures`, `DisplayWallRenderer`), the look line and the right-click are compiled only. *Candidate*: the target's picture stands upright with its top at v = 1; `RenderType.text` draws it unshaded at full bright; the draw at `RenderFrameEvent.Pre` survives a shader pack. Not run: the readers of `en_us.json` (243 at step 5, 247 at step 7), the GameTest `DisplayWallGameTests`, the campaign. Open to veto: layout B's callouts placed by the painter's own search (not `PlantOverlay.place`); the blink's off phase draws an unacknowledged bubble or readout as acknowledged (the alarm rows stay); a right-click on the alarm line opens the Flowsheet page with nothing picked; `control_wall_open` taken into `icheme-33`; the state word of a group that forms no wall on its lower-left panel; TOO SMALL a word this build added.

- Set points as handles (brief 17, merged into the batch branch 2026-12-03, compile only): nothing run in a world or a client; no test on a
  merged tree. *Candidate*: no solve or table hangs on a converter's or a desalter's set points. Not checked: a
  desalter's boundaries keep its spec's pressure while its cycle uses the plan. The DCS's converter page shows no
  "Controller:" line (its view carries no plan). Open to veto: REBOILER offered only where the design has one; a
  column's plan change wakes no island; a set point's fact-dependent clamps taken at the read; the word OUTPUT
  WRITTEN TWICE; two hosts (the column and its feed valve) giving two claims on one set point; a pumparound planned at
  the other sign refused whole (the saved set points act, SETPOINT_REFUSED); a liquid hopper offers no converter handle;
  the desalter's pressure plan clamped just below a fitted safety valve's set; `icheme-32` taken with no reservation
  on `main`.

- The substation (brief 18): nothing run in a world or a client; no test on a merged tree. A broken substation loses
  its stored energy, as a broken motor does. Open to veto: two two-way storages of other mods on one circuit no
  longer pass FE to each other; the charge channel's scale (content over capacity, span 1); OVER CAPACITY when a move
  leaves less than one FE of the tick's rated room; NO POWER and LEVEL LOW both standing when it is empty; IDLE
  below 1 W either way; meter values whole from 1000 up; the glass's cabinets and nameplate; the page's tour.

- The DCS's pages part 1 (brief 10, merged): nothing run in a world or a client; the faceplates' status
  keeps two lines (a longer status grows its faceplate); `ControlPanelScreen` is now 1516 lines for a box, a built-in
  controller and a console. The Tags page's Name and what the find text matches are English built on the server
  (`ControlInput.tagName`), not translated on a client.
- The DCS's Trends (brief 11, merged): nothing run in a world or a client; the history
  starts empty after every load (by design, state); `ControlPanelScreen` is now 1720 lines. Open to veto: the tabs
  sized to their texts at the smallest window; the thirds' marks in min and s; the eight colours past sheet 13's four
  (lime, pale yellow, tan, periwinkle). A table's text may end on its glass's last pixel at 624x344 (the well inside
  is 4 px narrower than `DcsColumns.tableWidth` assumes; brief 10's Tags table too): *read* on the renders.
- The composition sensor's page (brief 12, merged): nothing run in a world or a client;
  the screen's presses, draft and pending state are compiled and drawn by the tool, not tested in a game. A pipe
  host holds one sensor (the occupied rule), so the sensor chooser shows only where a host carries two cards.
  Open to veto: the tab's place (after Datasheet, before a host's Control and Program); NO FLOW above the header.
- The DCS's Flowsheet page (brief 13, merged): nothing run in a world or a client;
  `PlantSheetGameTests` is compiled only and counts three tiles and the product pill where the brief says four tiles;
  `ControlPanelScreen` is now 1864 lines. Open to veto: the departures from sheet 16 in the thread's line; a column's
  or converter's Open page relies on its host being in the tile's hosts; the find entry loses focus when a find picks.
- A console's Open page (brief 14, merged): nothing run in a world or a client;
  `ConsoleOpenGameTests` is compiled only. A datasheet opened from the console returns to it when closed (parent's
  ruling 2026-12-02: no room for a Back key there). Open to veto: Add controller on a column member's own host; at 320x240 the panel's
  Open page and Add controller are below its fold (the panel scrolls).
- Hand and alarm acknowledgement (brief 15, merged): nothing run in a
  world or a client; `ControlHandGameTests` is compiled only. Moved results: a beacon on Any alarm reads ACTIVE when
  a second alarm rises after an acknowledgement (was ACKNOWLEDGED; two `AlarmLawTest` cases replaced); the
  simulator's ERROR status lines are now red (`PanelSkin.status`); a console lists alarms not acknowledged first,
  then by priority, then by label; a box's own page lists its program alarms. Open to veto: on a valve, a box in
  Hand reads mode AUTO or REMOTE, not HAND; a beacon's hand acknowledgement takes the settings at the cadence; the
  pending key reads "Waiting for application".

- Every decision D1 to D9 has the owner's word (2026-12-01; the plan's section 15). From them, still to do: the worked
  cases from real practice (D6) in the tutorial chapter (the DCS's Trends page, D9, is brief 11).
- A valve's own controller (brief 7, merged): `HostedValveGameTests` is compiled only and nothing ran in a client. A
  DCS lists a valve controller that was opened and never enabled as an off row. Its other two open items closed in
  brief 8.
- Drives and generators (brief 8, on `claude/control-page-5f7d4a`): `DriveControlGameTests` is compiled only and
  nothing ran in a client. A prime mover has no own `shaft_speed` channel, so its DRIVE_SPEED is a program's write
  only; a creative motor's speed order is capped at its own set speed; a run order does not reset a trip or start a
  gas turbine's stop recovery as the page's Configure does. Later parts: heat units and in-line movers; the pages
  whose set points become handles.
- Heat units and in-line movers (brief 9, merged): `HeatMoverControlGameTests` is compiled
  only and nothing ran in a client. The fired heater has no handle (one would need a FIRING set point on
  `HeatUnit.Control` read by `FiredHeaters` and the burners' plans, and a reserve rule for a column's furnace). An
  in-line pump's direction in the GameTest is the pipe's own and never ran.
- Drives and generators (brief 8, merged): `DriveControlGameTests` is compiled only (its turbine plumbing and
  pressure targets never ran); the mover's side of `controlAction` is unrun; a prime mover has no speed channel of
  its own, so its speed handle is a program's write only; a creative motor's speed order is capped at its own set
  speed; a generator's simple form holds only its own electric output until the substation gives a demand reading.
- The labels in full and the console's tour (brief 16): nothing run in a client; the tour's six stops are gated on the
  anchor maps (464x254, 320x240, 952x532) and drawn by `CoverageRender`, not seen on the screen. Left: the block names
  the templates and the built-in programs give (`pv`, `sp`, `dp`, `lim`, `rst`, `lat`, `inv`, `k`, `va`, `vb`,
  `temp`) show as captions; they are saved ids (`ControlTemplates`' programs), a rename is its own change. The
  brief 5 design sheets 08 to 11 (`ControlPrototypes`) keep the old signs. Open to veto: SR reads Latch and SET reads
  Output (the brief's table had SET as Latch); filter X reads "State and number" (the table had Composition) and A
  reads Analysis (the table had Analyser), as the console's kind keys; word signs in sentence case (Tag, On, Push,
  Ramp, Not, Hold); the tiny arrangement up to 512 px; the zoom and step keys keep their signs (+, -, <, >).
- The Program page (brief 5, merged): nothing of it has run in a client, the box selection's round trip least of all;
  `ControlProgramPage` is tested only through the logic moved into `ProgramSession`; edit rights are the simple form's
  (`mayBuild`), and a CHANGED answer cannot tell no access from a moved program without a new server word (review
  finding 15, left); a fraction reading shows as a plain number from 0 to 1; sheet `07-full`'s foot note is stale.
- Composition sensor, the owner's answers of 2026-12-01: the volume basis uses volumes at the **process temperature
  and pressure** (not the catalog's reference density); it mounts on a **dedicated sample tap** on every reservoir
  shape from its first build (not on the temperature taps). The look (A, the lance) and the place (side, in the liquid)
  are chosen and built, and the owner judged the built model: "Looks right" (2026-12-01). A compound's volume share
  inside a phase, **decided 2026-12-01: rule B**: `n_i V_i / V_phase` for every compound but water, with the kernel's
  partial molar volumes from one property evaluation a phase, and water takes the rest (the phase's volume also holds
  the model's water volume correction). Not taken: A, `n_i V_i / sum n_j V_j` (a trace in water reads 19 % low of
  itself); C, the correction's own derivative in the tangent (exact; a change in the thermo lane). Cost: one evaluation
  a phase a reading, only for a compound's channel on the volume basis; mole, mass and phase-share channels read the
  state alone.
- The sample tap exists on drums, tanks and spheres. A desalter (its instruments are built in) and a cooling tower's
  basin are reservoirs without one: the owner's call whether they get one.
- Brief 6 (the composition sensor's readings, package 2; `tmp/control-briefs/BRIEFS.md`) is merged. Still to do for the
  sensor: its page (choosing the channels, the composition card; its sheet is drawn and shown first), its own item
  icon (it wears the temperature probe's), a solute tag's content. The brief's choices, open to the owner's veto: a channel is a compound's share in
  a phase, a phase's share or the water cut (a solute tag's content is left for later); a channel's tag is named by its
  content; the label `AT-0003`; a composition tag is a program's tag only, not the simple form's; on a pipe the sensor
  looks as a temperature sensor (no lance); the device screens show no composition row until the sensor's page.
- The controller's design sheets 01 to 11: **approved** by the owner on 2026-12-01 as the basis of the real screens.
  Still to draw and show before their packages: the DCS's Handles, Alarms, Equipment and Power pages, the substation's
  page, the composition sensor's page.
- Format and wire numbers: the owner **waived** the reservation on `main` for this batch (2026-12-01); the rows reach
  `main` with the batch's merge.
- The GameTests of the control law have not run since brief 1 (`ControlLaw` changed): due at the final lane, with
  the new `ControlProgramGameTests` (compiled, never run). Brief 4 moved when every loop decides and has no
  end-to-end test: the final lane is its first proof in a world. `LevelLoopGameTests` reads the level loop's decisions
  and reports them in cadences: the one to watch.
- The owner's options, each with numbers before it is built: the output dead band (H4), and a lower horizon floor for
  the level law now that it decides at each commit.
- Brief 4's report, unsure: `controlWakes` does not count a still's fuel island woken through `Stills.replanned`; a
  sensor fitted after a cadence is seen at the next cadence only.
- Three statements marked *candidate* in the plan, checked before their package's brief: a column's drift band and
  solve on a set point change; a pure liquid's volume without a flash; a column member pump's duty on the data bus.
- A detailed brief and an approval for each work package.
- Read `documentation/reference/COLLABORATION.md` before packages run side by side.
- Brief 19 (the Field Guide's control chapter): nothing ran in a world or a client; the two server steps
  (`control/valve`, `control/program`) are proven only by `ControlConditionTest` and the coverage tests. At 312 by
  232 the filter case draws at zoom 0.42 and shows no texts (under the painter's 0.5); the other cases 0.54 to 0.66.
  The Program page's templates drop the same wire values the cards did (the ratio's, the last hold-to-valve wire
  of the cascade, override and filter templates) for want of room between blocks: the cards space their own drafts,
  the page is untouched. The cards' wire values show the case table's kelvin numbers in degrees (350 K reads
  76.85 °C). The DWSIM screenshot carries its own tooltip over the reboiler duty. The GPL picture and the advancement
  titles, the loop card's words and the XV-0031 and XV-0032 ids are the thread's choices, open to veto.
- Brief 22 (the duty mode removed): nothing ran in a world or a client; the kettle's outlet hold is proven by
  `ExchangerCouplingTest` (bypass between 0 and 1, outlet 393.15 K ± 0.1, pool heat and boil-up within 2 %). Moved or
  removed results: the kettle's duty test is now an outlet test; `ExchangerCouplingTest`'s fitted case 5 (a duty
  held to 0.01 %) and its duty curve case went; `HeatControlTest`'s duty asserts (100 kW, 367 kW at the high limit)
  and `ExchangerMixingShareTest`'s duty shares went; the natural draught case now holds outlets (347.5 K at the low
  limit, 297.5 K at effort 0.5). The sheets show the Control mode group only on a feed-only exchanger side; an
  exchanger side offering both choices and the kettle's tubes are proven by `HeatControlColumnTest`, not seen. At
  464 by 254 a template of three or four rows fits the 88 px well below the painter's text zoom (0.5) and shows no
  value until zoomed in; the gate checks zoom 1 and the fitted zoom where texts draw. Open to the owner's veto: a new
  air cooler is OFF with its fans at full speed; its page shows On and a 40 °C outlet draft; the first Apply makes
  it hold its outlet; no stored record is rewritten, so a stored air cooler in OFF with its fans above 0 keeps
  running at that speed. Also the main thread's readings of brief 22: the handle `HEAT_DUTY` went with the mode, and
  a fixed fan speed is no longer a setting of the page (a Controller box can still write the fans through
  `HEAT_EFFORT`).
- 2026-12-03, 15:30: the column test world's start stopped at its drive step (performance thread, fixed at 7356175ef).
  Expected: a motor's data socket binds at its own structure; its shaft leaves its casing at its shaft end, so that cell
  is always a shell cell. What the code did: the motor bind loop (`FluidWorldAuthority`, every 100 online ticks) looked
  for the shell only at the unit's registered position, its structure's origin, the corner of its bounding box; that
  corner is no shell cell in 1549 of the 2420 shaft shapes (*measured*: every shaft kind, size and heading; a 1400 kW
  motor facing south or west among them), so the two charge-pump motors (units 1571, 1573) never bound,
  `chargeDriven()` stayed false and the start timed out at DRIVE. Baseline (*read*, never run there): on `main` since
  the test world's motors went to FE power (b21c35337, 2026-12-01); the origin-only bind dates from 2260953dd. The fix:
  one reader, `ShaftParts.shell(level, unit)`, at the unit's first shaft end cell (a shell cell in all 2420 shapes,
  *measured*, now `ProcessUnitTest.everyShaftMachinesFirstShaftEndIsAShellCell`), used by the motor bind loop and by a
  unit's machine page (`MachineNetwork.openUnit`, which read the structure at the origin for its reach and its
  Datasheet button). The registered position stays the unit's identity; no saved field changes. A world GameTest,
  `DriveControlGameTests.aMotorWithNoCellAtItsOriginBindsItsDataSocket`, compiled; the lane runs it. Picks: 43
  classes, 418 tests, all pass; 177 classes picked only through `FluidWorldAuthority` are left to the final lane.
- 2026-12-03, 16:05: brief 24's long run (performance thread): 72 000 ticks after the start on 00ca841b1, no hold, 19 953
  accepted steps and 0 rejected over 25 islands; examples 1, 2, 4 and 7 at their points the whole hour, example 8 cycling
  18.8 to 80.1 % with a period of 1 433 ticks, examples 3, 5 and 6 off their points; the cabin heaters' data sockets
  blocked by the rig's power block, the desalter's facing its own vessel. [LONG_RUN_REVIEW.md](LONG_RUN_REVIEW.md).
- 2026-12-03, 16:20: the cabin heaters' rig fault (performance thread, `a7856e261`): `CrudeUnitPlant.Rig.power` put the
  creative power block on the terminal box's first free face, which is the data socket's cable cell; it now skips the
  socket's lead cells (`DataPorts.leadCell`, taken out of `DataPorts.create`). *Measured*, two short yard runs (2 400
  ticks, before and after the merge of the batch head at 83a045ce8): `devices=1528 structures=23`, every start step
  reached (drive, fuel, fill, warm), H-101's coils at 638.15 K, the station cables 20 of 21 sockets, the desalter's the only
  one left out (its own shell, a layout defect), no hold. Picks: 90 classes, 646 tests, all pass.
- 2026-12-03, 17:55: the final lane's control GameTests at 0f7b11469 fixed (performance thread). Roots: a generator was
  never bound to its data socket (`7d29b9ed5`); an in-line pump's or compressor's handles were left out of a row's outputs
  (`c1aecd2c6`); a plant sheet stream ending at a pump or valve node found no end, as the compiler keeps a contact for
  reservoirs only (`PlantSources.nodeContact`, `2026af811`); `PlantBuilder.lay` replaced a cable standing in a socket's
  cell and cut the first cable off (`acfa287a0`); a motor's pressure order read the far node of its line, a fixed void,
  and walked the pump to its dead head (`ShaftTrains.machine` now its suction plus the booked rise, `85dddb404`); the
  level rigs fed more than their valve or pump could pass, and the pressure rig made no head (`b1f183749`, `a8ac5d9cf`);
  an in-line device's a and b ends are its in and out, a role before pill, flow and id, and an unreached end is an
  unnamed open end (option A, the main thread's choice under the owner's rule of 2026-12-02, `1dde7d3ee`). *Measured*: the 14 batches in one fresh world, 15 tests, all pass
  (level 49.99 % at 7.78 kg/s through the hosted valve, 7.81 kg/s through the in-line pump; PIC 481.6 kPa against
  486.0 at 2154 rpm); picks 365 and 114 classes pass; a short test-world start (2 400 ticks) reaches warm with 1528
  devices, 6 motors wired, no hold, 21 tests pass; the yard's counters in [PERFORMANCE_REVIEW.md](PERFORMANCE_REVIEW.md).
- 2026-12-03, 18:15: the second lane's server stop fixed (performance thread, `3b5d73c30`). Expected: a stream ending at a
  COMPLETE column's fitting valve ends at its slot's block port (feed, steam/n, draw/n, bottoms, overhead, water,
  distillate), as a fitting pipe's ends do. What the code did: since `2026af811` such a valve, a node the compiler keeps,
  has a contact; `tankPort` then read the column's member map, where a fitting has no entry, and threw; the control
  publication has no catch, so the server's tick loop ended (column-dcs, column-dcs-unloaded; *measured*: the nine
  fitting valves of each rig's column). `PlantSources.tilePort` now holds the tile's part: no missing member, shape,
  device or facing throws. *Measured*: column-dcs, column-dcs-unloaded and plant-sheet in one fresh world, 3 tests pass;
  30 picked classes pass. Open: a device page's publication catches a failure for its page (`FluidPresentation`), the
  control publication does not, so any exception in a console's snapshot stops the server.
- 2026-12-03, 19:05: the timed pairs (performance thread, machine alone, 18:24 to 19:01; base c13ed3c79 against final
  99e456e71, its source the batch head 0493a22a3; no phase void, the Gradle client count never above the bench's own). Large
  plant: watched Tags page 103.7 → 35.4 ms, cadence 4.16 → 2.52, decide every island 3.75 → 2.15, cadence-settled 1.36 →
  1.19 (inside the plant's run-to-run spread, not confirmed alone); yard, 8 watched walls 1.29 → 0.78 ms. The scaling
  budget is not met on CPU: 400 → 4000 free sensors 1.10 → 1.65 ms (+51 %), allocation −11 %. In
  [PERFORMANCE_REVIEW.md](PERFORMANCE_REVIEW.md), with a proposal (a cadence walks only due and alarmed sensors).
