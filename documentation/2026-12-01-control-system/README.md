# Control system: review and standard model (2026-12-01)

Purpose: one control system for sensors, actuators, local controllers, the DCS and plant power: every reading a tag,
every set value a handle, every controller a program of function blocks; a composition sensor; an electrical
substation; a graphical Program page; a tutorial chapter.

Status: **In progress since 2026-12-01.** Briefs 1 to 4 of the core model are merged into the batch branch. Nothing
of the batch has run in a world. D1, D2, D3, D5, D7 and D8 are decided; D4, D6 and D9 (plan section 15) are open.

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

## Code areas (to change)

- `runtime/control/**`, `runtime/power/**`, `runtime/instrument/Sensor`, `network/ControlNetwork`.
- `runtime/fluid/ShaftTrains` (drive regulation), `ElectricStores` (power tags), `science/fluid/network/HeatControl`.
- `client/gui/screens/inventory/ControlPanelScreen`, `client/gui/common/ControlColumns`, a new Program page.
- A new equipment kind (substation) and a new sensor item (composition).

## Open items

- The owner's decisions D4, D6 and D9 (D1, D2, D3, D5, D7 and D8 decided 2026-12-01).
- The DCS view page: each of its 32 box rows carries the box's program and last values, read in one `readNbt` with a 2 MiB
  accounting quota. Worst case (8-point tables, 16-character ids) a row counts 116 kB at 64 blocks and 233 kB at 128, so
  a page of full programs exceeds the quota (about 9 such rows fit) and the client cannot decode it. Fewer rows a page,
  or the program only for the box the page shows, is the parent's or owner's choice.
- Composition sensor, the owner's answers of 2026-12-01: the volume basis uses volumes at the **process temperature
  and pressure** (not the catalog's reference density); it mounts on a **dedicated sample tap** on every reservoir
  shape from its first build (not on the temperature taps). Open from these: the rule for a compound with no liquid
  root at process conditions (a dissolved light gas), which goes to the owner as options with numbers
  (`CoefficientTranslations.pureLiquidVolume` gives the untranslated EOS volume, *read*); the tap's place and the
  analyser's look, the main thread's work from real references, before the readings' brief.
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
