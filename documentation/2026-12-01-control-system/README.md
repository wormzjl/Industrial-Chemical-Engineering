# Control system: review and standard model (2026-12-01)

Purpose: one control system for sensors, actuators, local controllers, the DCS and plant power: every reading a tag,
every set value a handle, every controller a program of function blocks; a composition sensor; an electrical
substation; a graphical Program page; a tutorial chapter.

Status: **In progress since 2026-12-01.** Brief 1 of the core model is merged into the batch branch; brief 2 is with
the sub-thread; brief 3 is written. D1, D5 and D7 are decided; D2 to D4, D6, D8 and D9 (plan section 15) are open.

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

## Code areas (to change)

- `runtime/control/**`, `runtime/power/**`, `runtime/instrument/Sensor`, `network/ControlNetwork`.
- `runtime/fluid/ShaftTrains` (drive regulation), `ElectricStores` (power tags), `science/fluid/network/HeatControl`.
- `client/gui/screens/inventory/ControlPanelScreen`, `client/gui/common/ControlColumns`, a new Program page.
- A new equipment kind (substation) and a new sensor item (composition).

## Open items

- The owner's decisions D2 to D4, D6, D8 and D9 (D1, D5 and D7 decided 2026-12-01).
- Control store format 7: `COLLABORATION.md` asks for a "reserved by" row in `FORMATS.md` on `main` before the first
  code commit. Not done: it needs the owner's word (a documentation-only commit on `main`).
- The GameTests of the control law have not run since brief 1 (`ControlLaw` changed): due at the final lane.
- The owner's view of the controller's design sheets (the frame, the blocks' look, the panel, the Simple page).
- Three statements marked *candidate* in the plan, checked before their package's brief: a column's drift band and
  solve on a set point change; a pure liquid's volume without a flash; a column member pump's duty on the data bus.
- A detailed brief and an approval for each work package.
- Read `documentation/reference/COLLABORATION.md` before packages run side by side.
