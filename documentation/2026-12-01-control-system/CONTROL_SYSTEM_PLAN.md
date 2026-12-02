# Control system: review, research and design (2026-12-01)

Status: **design for the owner to validate. Nothing is built.** Code facts below are marked *read* (read in the code or
the code guide at `60f104f17`) or *candidate* (not yet checked; checked before the package's brief).

## 1. Summary

- **Today** the control system is nine separate paths (section 2). A control box runs exactly one loop (one sensor, one
  output, one target). A valve, a motor, a heat unit, a column and a converter each have their own control settings,
  status words, packets and screens. Outputs have no catalog. Power has no demand signal and no priority.
- **Proposal: one model.** Every reading is a **tag**. Every settable value is a **handle**. Every controller, a control
  box or one built into equipment, runs a **program**: a function block diagram from tags to handles. The DCS runs no
  program; it views and operates everything its data cables reach.
- **No PID.** A `Hold` block closes a loop by one of three laws, chosen by the compiler: **native** (the engine holds
  the target inside the solve, no lag), **balance** (a one-step inversion of a volume or heat balance) or **search** (a
  secant on the last two samples, settled in two to four scans). The player sets a measurement, a target and limits.
  There is no tuning.
- **Fast and cheap.** A program is evaluated only when one of its inputs changed, at the engine's decision point after
  a round, in one sorted pass of plain arithmetic. Section 5 lists the hacks this rests on, for approval.
- **Two forms, one engine.** The **simple form** (Measure, Hold at, Acts on) is a template program with its parameters
  shown. "Open as diagram" shows the same program in the **Program page**, the graphical editor.
- **New equipment.** A composition sensor on pipes and reservoirs (section 9). A constructable electrical substation
  that meters and switches the power lines on its terminals, dispatches producers and sheds feeders (section 10).
- **Order.** Seven work packages (section 14): the core model first with every existing result exact, then the
  composition sensor, the editor, the built-in controllers, the substation, the DCS pages, the tutorial.
- **Owner decisions** are in section 15: the hacks, three simplifications, one saved-format baseline, the unfinished
  third example of the request.

## 2. Review: what exists

| # | Path | Where (*read*) | What it does | Limits |
|---|---|---|---|---|
| 1 | Control box loop | `ControlSettings`, `ControlLaw.decide`, `ControlPlans` | One sensor, one output, one target, action INLET/OUTLET; decided every 100 ticks | No arithmetic, no logic, one loop a box |
| 2 | Valve's own signal | `ValveSignal`, `FlowControl.ControlValve` | A control valve regulates on a pressure probe or flowmeter the player selects | Pressure and flow only; no level |
| 3 | Drive regulation | `ShaftUnit.Settings.mode`, `ShaftTrains.decide`, `SpeedControl.regulate` | A motor holds its machine's flow or discharge pressure | Needs a data cable to the machine on its own shaft; one duty |
| 4 | Heat unit control | `HeatControl` (MANUAL, OUTLET_TEMPERATURE, DUTY) | Dead-beat on the side's own law; an air cooler inside the Newton | Its own settings and page |
| 5 | Governors | `ShaftPlan.Kind.GOVERNOR`, `PrimeMovers` | Turbine admission and fuel follow the shaft demand | Internal, not on the bus |
| 6 | On/off loop | `ControlLaw.onOff`, `ControlSettings.onOff` | An automated shutoff valve switches at a target with a 2 % band | One comparison, no latch |
| 7 | DCS commands | `ColumnCommands`, `ConverterCommands` | Start, Stop, Apply (64 values); converter settings | One packet family per equipment kind |
| 8 | Alarm beacon | `AlarmLaw`, `AlarmSettings`, `ControlAlarms` | Above/below a target, or any alarm on the bus | Its own settings and law |
| 9 | Self-acting fittings | blanketing valve, safety valve | Planned every step | Not controllers; stay as they are |

Findings:

- **R1.** A box holds one loop. None of the four cases of the request can be built.
- **R2.** `ControlLaw.Decision` has six nullable results (valve, heat, firing, reflux, outlet, feed). A new actuator kind
  edits `Decision`, `ControlPlans` and `ControlService.runControllers`.
- **R3.** Inputs are a catalog (`BuiltInInputs`), but read through a switch on role strings (`"STILL:"`, `"MOVER:"`, ...).
  Outputs have no catalog: what a device accepts follows from its kind inside `ControlLaw`.
- **R4.** A native loop needs its sensor and output on one island (`NOT SAME PROCESS`); a cadenced loop does not. The
  player cannot see the rule.
- **R5.** Every box is polled every 100 online ticks (`ControlService.CADENCE`), whether or not an input changed.
- **R6.** Alarm and analyser channels are refused as loop inputs (`SELECT A MEASUREMENT`): no interlock can be built.
- **R7.** Two loops on one output give `OUTPUT CONFLICT`. There is no priority or override.
- **R8.** Power: `PowerGrid.tick` moves FE from every source to every sink in rotation. A generator's load is the room
  in its own store. No demand signal, no priority, no shedding. The data bus carries only `NO_POWER` and shaft speed.
- **R9.** `Sensor.Unit` has nine units: no power, no fraction, no ratio.
- **R10.** Status words are free strings, different on each path.

What works and stays: stable sensor IDs, the compiled data bus, the catalog of equipment channels, the level law
(`InventoryControl`), the in-solve valve and heat regulation, queued edits with revisions, the alarm channels.

## 3. Research: how a real DCS does it

| Real practice | What it is | In the game |
|---|---|---|
| Function block diagram (IEC 61131-3 FBD; FOUNDATION Fieldbus blocks) | Blocks with typed pins, wired, run in a fixed scan in a sorted order | The program (section 6) |
| Tag names (ISA-5.1) | `FIC-101`: measured variable, function, loop number | Tags keep their IDs (`F-0012`); a controller and a handle get a tag too |
| Block mode (Man, Auto, Cascade, Remote) and bumpless transfer | Who writes a set point; a mode change starts from the present value | Handle modes HAND, AUTO, REMOTE (section 4) |
| Signal status (Good, Uncertain, Bad) and fail action | A bad input propagates; the output holds, goes safe or is released | Quality on every wire; a fail action on every handle |
| Cascade | A master's output is a slave's set point (TIC to FIC) | A `Hold` writes a flow handle, which is itself held natively |
| Ratio and feed-forward | A flow follows another flow times a ratio; a disturbance moves the output before the error shows | `Ratio`, `Linear`, `Table` blocks before a handle |
| Override (constraint) control | Two controllers, a low or high selector takes one; external reset stops the other winding up | `Min` and `Max` blocks. The laws keep no integral, so nothing winds up |
| Split range | One output works two valves over two parts of its range | `Split` block |
| Signal characteriser | A piecewise-linear function of a signal | `Table` block |
| Calculation block | A typed expression of a few inputs | `Calc` block |
| Interlocks, cause and effect (IEC 61511 practice) | Causes (trips) latch effects (valves, drives) until a reset | `Compare`, `Latch`, `Timer` blocks and an operator reset |
| Sequences (IEC 61131-3 SFC, ISA-88) | Steps with transition conditions | `Sequence` block (package 6, optional) |
| Alarms (ISA-18.2) | HH, H, L, LL with a dead band, priority, acknowledge | `Alarm` block; the beacon becomes an output of it |
| Faceplate and overview (ISA-101) | One small panel a loop: PV, SP, output, mode, alarms | The DCS's Loops page and a controller's faceplate |
| Power management system | Load sharing, dispatch within machine limits, spinning reserve, load shedding by dynamic priority tables | The substation (section 10) |

Vendor block names recalled from memory, not confirmed by this search: DeltaV `RTO`, `SGCR`, `CALC`, `CSEL`, `SPLTR`;
Experion `RATIOCTL`, `AUTOMAN`, `GENLIN`, `OVRDSEL`; CENTUM `RATIO`, `SPLIT`, `AS-H/M/L`, `CALCU`. The design copies the
concepts, not any vendor's set.

Sources: [Rosemount FOUNDATION Fieldbus blocks manual](https://s1-auth.emerson.com/documents/automation/manual-foundation-fieldbus-blocks-rosemount-en-76248.pdf),
[Emerson, key features of the DeltaV PID block](https://d1-live.emerson.com/documents/automation/white-paper-key-features-of-deltav-pid-function-block-deltav-en-56298.pdf),
[Emerson, DeltaV PID, ratio and bias-gain blocks](https://www.emersonautomationexperts.com/papers/InterestingUsefulFeaturesDeltaVPIDController.pdf),
[Honeywell Experion C300](https://process.honeywell.com/us/en/products/process-automation/distributed-control-systems-dcs/experion-pks/controllers/experion-pks-c300-controller),
[ABB, power management functions](https://library.e.abb.com/public/acc769267a6622af05257296005555ac/IndIT_PMS_Functions.pdf),
[ABB, load shedding](https://library.e.abb.com/public/ab7eafd2df65ca5dc1257288004a086c/30-34%20SRAS07_72dpi.pdf),
[SEL, refinery power management](https://selinc.com/api/download/124886/).

## 4. The standard model

```
 sensors, equipment channels, power channels      control box / built-in controller        actuators, set values
            TAGS  ------------------------------->       PROGRAM       ------------------------->  HANDLES
        (value, unit, quality, tick)               (blocks, wires, memory)                  (value, unit, range, mode)
                      \_______________________  data network: what a cable reaches  ______________________/
                                                DCS: view all, operate all, run nothing
```

- **Tag.** `(id, host, channel, dimension, unit, value, quality, tick)`. Sources: installed sensors, equipment channels
  (today's `BuiltInInputs`), new power channels (electric power W, demand W, store share, a machine's shaft power and
  required speed), a program's published values. Dimensions: pressure, temperature, mass flow, volume flow, level,
  speed, power, fraction, state (on/off or an alarm), number. `Sensor.Unit` gains `WATT` and `FRACTION`.
- **Handle.** `(host, channel, dimension, unit, low, high, mode, holder)`: the mirror of a tag. Each equipment kind
  declares its handles in one catalog (`ControlOutputs`, beside `BuiltInInputs`). First list, completed by a code sweep
  in package 1:

  | Equipment | Handles |
  |---|---|
  | Control valve | flow (mass or volume), upstream pressure, opening |
  | Automated shutoff valve, diverter valve | open; outlet |
  | Motor, creative motor, turbine, prime mover | run, speed, power limit |
  | Pump or compressor casing, in-line mover | run, flow, discharge pressure |
  | Generator | run, power target |
  | Exchanger side, air cooler, kettle, fired heater | outlet temperature, duty, manual effort, low limit |
  | Cooling tower | fans |
  | Column | start, feed rate, condenser temperature, reflux ratio, reboiler duty, each steam, draw and pumparound |
  | Batch still | firing, reflux ratio |
  | Fluid converter | mode, rate, dead band, thresholds |
  | Desalter | interface level, pressure |
  | Alarm beacon | state |
  | Substation | each terminal's breaker and priority; the dispatch rule |

- **Handle modes.** HAND: the value on the equipment's own page, as today's saved setting. AUTO: written by the
  equipment's built-in controller. REMOTE: written by a control box. A handle has one holder. A second writer gets
  `HELD BY <tag>`. A DCS operator can take a handle to HAND and give it back; the hand value starts at the present value.
  The saved setting stays underneath and resumes when the holder lets go, as today.
- **Quality.** GOOD or BAD (no cable, no signal, unavailable, unit mismatch). BAD passes through math blocks. A handle
  written BAD takes its **fail action**: hold the last value (default), go to a set value, or release to HAND.
- **Program.** Blocks, wires and block memory, owned by one controller. One per control box (at most 128 blocks), one
  per built-in controller (at most 32; owner, D8). Compiled at Apply: every input wired or defaulted, dimensions agree, no loop
  without a memory block. A program that does not compile is refused with the block named; the last good one keeps
  running.
- **Hosts.** A control box. Equipment with a built-in controller: control valve, shutoff valve, motor, creative motor,
  casing, generator, heat unit, column, still, converter, substation. The DCS and the beacon hold no program.
- **Visibility.** Every link is a physical connection (owner, 2026-12-01: "all need physical connection"). A controller
  sees its own equipment's tags and handles, a sensor mounted on it included, and every host its data cables reach
  (`DataBus`, as today). Nothing is read through a shaft, a pipe or a power cable. A substation reads power only at its
  own terminals (section 10).
- **Status words.** One set for every path: `OFF`, `HAND`, `CONTROLLING`, `LIMITED LOW`, `LIMITED HIGH`, `NO SIGNAL`,
  `NO DATA LINK`, `HELD BY ...`, `TRIPPED`, `HELD` (the box has no block). Equipment words (`STEAM LIMITED`, ...) stay.

## 5. Regulation without PID, and the hacks

The `Hold` block takes a measurement (PV), a target (SP) and one handle (MV). The compiler picks its law:

| Law | When | How | Reaction |
|---|---|---|---|
| **Native** | PV and MV are a pair the engine regulates: a valve and its line's flow, a valve and its upstream pressure, a heat unit and its outlet temperature or duty, a drive and its machine's flow or discharge pressure, on one island | The target goes to the device's own law as a slice input, as `ControlPlans` and `ValveSignal` do now. The solve holds it at every step | None: exact in the same solve |
| **Balance** | Level by a flow; a mixing temperature by two flows; a ratio | One-step inversion of the balance: `InventoryControl.target` for a level (*read*); `x = (Tset − Tcold)/(Thot − Tcold)` for a mix, then a search trim for unequal heat capacities | One scan |
| **Search** | Any other pair that rises or falls steadily (a temperature by a utility valve, a pressure drop, a composition) | The secant through the last two samples, a bounded step, a dead band: `SpeedControl.regulate` made general (*read*: "settles in two to four slices") | Two to four scans |

The direction (direct or reverse) is learned from the first two samples, or set by the player. A `Hold` whose MV sits at
a limit says `LIMITED LOW` or `LIMITED HIGH` and holds no hidden state, so it leaves the limit at once.

Hacks (H1 to H6 and H8 approved by the owner, 2026-12-01):

- **H1. Scan on change.** Evaluate a program only when a tag it reads has a new accepted tick, an operator edit landed
  or a timer is due. The place is the coordinator's decision point after a round, beside `shafts.decide()` and
  `ports.decide()` (*read*, `runtime-engine.md`). The 100-tick poll of every box goes. Effect: reaction within one
  slice of the island that owns the measurement; no work for a plant at rest.
- **H2. Promotion into the solve.** A `Hold` on a native pair is bound inside the solve even when its target comes from
  other blocks (a cascade, an override). Only the target moves at scans.
- **H3. Jump to the steady state.** Balance and search laws ask for the final value in one move. No ramp, unless the
  player adds a `Ramp` block. The fluid step is implicit, so a jump is safe for the solver.
- **H4. Output dead band.** A handle change below 0.1 % of its span is not sent: it would wake a resting island and
  drop its certificate for nothing (as `ShaftTrain.SPEED_DEADBAND`).
- **H5. One sorted pass.** A wire loop must pass through a memory block (`Hold`, `Latch`, `Timer`, `Ramp`, `Totalizer`),
  which gives last scan's value. No iteration inside a scan.
- **H6. Loops across islands.** A sensor on one island and a valve on another run on the balance or search law at
  scans. `NOT SAME PROCESS` goes. The status shows the law in use.
- **H7. Withdrawn** (owner, 2026-12-01). It let a drive read its shaft and a substation its power circuit without a
  data cable. Every link needs a physical connection (section 4).
- **H8. Readings are reads.** A composition, a power demand and every other new tag is taken from state the engine has
  already committed. No flash, no probe, no solve is run for a reading.

A column's set points are costly to change: a change outside its drift band asks a new solve (*candidate*: check
`column-operation.md` before the brief). Its handles fold all writes of one scan into one Apply, at most one a column
cycle, and a write inside the drift band changes no table.

## 6. Block library

| Family | Blocks |
|---|---|
| Sources | `Tag`, `Entry` (an operator's number, switch or push button, shown on the faceplate), `Constant` |
| Math | `Add`, `Subtract`, `Multiply`, `Divide`, `Linear` (a·x + b), `Table` (up to 8 points, straight lines between), `Min`, `Max`, `Limit` (low, high), `Ramp` (rate a process second), `Calc` (a typed expression of up to 4 inputs) |
| Logic | `Compare` (above or below, with a dead band), `And`, `Or`, `Not`, `Latch` (set, reset), `Timer` (delay on, delay off, pulse; process seconds), `Switch` (a state picks one of two values) |
| Regulate | `Hold` (section 5), `Ratio`, `Split` (one value to two handles over two ranges), `Totalizer` (integrates a flow; reset) |
| Power | `Dispatch` (a demand to N producers: priority, share of capacity, or weights from tags), `Shed` (supply against demand to N switches by priority) |
| Sinks | `Handle`, `Alarm` (priority, text; listed on the DCS, drives beacons), `Publish` (a computed value as a tag) |

Wires carry a number with its dimension, or a state. A pin refuses a wire of another dimension. A plain number fits any
numeric pin. Latches, totalizers, hand values and `Entry` values are saved as facts; a search law's samples are state.

## 7. User interaction

**Simple form** (a valve's, a drive's, a heat unit's Control tab; a control box's first page):

```
 CONTROL
 Measure   [ L-0007  D-101 level      v ]      42.1 %
 Hold at   [   50.0 ] %                        mode  HAND | AUTO
 Acts on   [ this valve                v ]     law   balance
 Limits    [    0.0 ] to [   12.0 ] kg/s       fail  hold last
 [ Open as diagram ]                           status  CONTROLLING
```

- Measure lists the tags this controller can see, own equipment first, by ID with the location on hover.
- A control valve with a level tag is a level valve, with a pressure probe a pressure valve, with a flowmeter a flow
  valve. The direction comes from the topology where one path joins valve and vessel (`controlAction`, *read*).
- "Open as diagram" makes the form's loop a program on the Program page. A controller is in one form or the other:
  its settings stay saved beside a program and act again when the program is dropped ("Simple", with a confirm). No
  program is read back into the form.

**Program page** (design size 464 by 254; drawn on the HMI glass; pan and zoom as the simulator's sheet):

```
 +-- PROGRAM  TIC-0003 ----------------------------------------------------- [Simple] [Templates] [?] -+
 | SOURCES  |                                                                          | HOLD  "T mix"  |
 | Tag      |  [T-0012 mix]--PV-\                                                       | Law    search  |
 | Entry    |  [Entry 65 C]--SP--[HOLD T mix]--x--[SPLIT]--a--[MIN]--[FV-0004 flow]     | Action auto    |
 | Constant |  [Entry 8 kg/s]----------------total-^   |        ^                      | Low    [ 0.0 ] |
 | MATH     |                                          b        |                      | High   [ 1.0 ] |
 | LOGIC    |  [L-0007 hot tank]--PV--[HOLD min 20 %]--max------/                      | Fail   hold    |
 | REGULATE |                                          \--[FV-0005 flow]               |                |
 | POWER    |                                                                          | PV   63.8 C    |
 | SINKS    |   values on the wires: last scan; amber = pending; red = BAD             | Out  0.412     |
 +----------+------------------------------------------------------------------------- +----------------+
 | CONTROLLING · search · scan 14:02:10                             [Revert]  [Apply]                    |
 +------------------------------------------------------------------------------------------------------+
```

- Place: press a block in the palette, then the glass. Wire: press an output pin, then an input pin. Select: press a
  block; its entries show in the right column, built from the kit's rows. Delete, undo, redo, copy and paste as the
  simulator's sheet (`SheetEditor`).
- The page shows the running program's last values on its wires. Edits are a local draft. Apply compiles it and queues
  one edit; the pilot is amber until the engine answers (`rules/engine-schedule.md`). The running program is replaced
  whole, and memory blocks that keep their identity keep their values.
- One editor at a time a controller. A reader sees the live diagram.
- At 320 by 240 the palette folds to one key and the right column to a dialog.
- Templates: level valve, pressure valve, flow valve, cascade, ratio, split range, override, duty and standby pump,
  filter changeover, high-level cut-off. A template asks for its tags and handles, then is an ordinary program.

**DCS** (view and remote operation of everything its cables reach):

| Page | Shows | Operates |
|---|---|---|
| Loops | One faceplate a controller: tag, PV, SP, output, mode, status | Mode, set point, `Entry` values; opens the controller's Program page |
| Tags | Every tag: ID, value, unit, quality; filter by kind | Nothing |
| Handles | Every handle: value, mode, holder | Take to HAND and give back |
| Alarms | Active and unacknowledged alarms by priority | Acknowledge |
| Equipment | A generated page per equipment from its handle catalog; the column's Operation door stays | The handles; Start and Stop |
| Power | Each substation: demand, supply, reserve, its terminals | Feeder priorities and breakers, dispatch rule |

One packet family replaces `ColumnCommand` and `ConverterCommand`: a handle write with a request sequence.

## 8. Built-in controllers

| Equipment | Simple form | Change from today |
|---|---|---|
| Control valve | Flow, pressure, level or any tag by search | Adds level (the box's law) and search; `ValveSignal` becomes its program |
| Automated shutoff valve | Opens above or below a target, with a latch option | The on/off rule becomes `Compare` and `Latch` |
| Motor, creative motor | Follows its machine's flow or discharge pressure target; or a remote tag (a drum level, a column member pump's required duty) | A data cable to the machine, as today; a column's member pumps through the column's data port. Without a cable it runs at its set speed and carries the shaft's load, which needs no signal |
| Turbine, prime mover | Speed, as now | Its speed and run become handles |
| Generator | Power target: its circuit's demand, or the substation's share | New. Its driver follows through the shaft demand, as today's governors do (chain control) |
| Heat unit | Outlet temperature or duty | `HeatControl` stays the native law; its targets become handles |
| Column, still, converter, desalter | Their own pages | Their set points become handles; no new behaviour |

A built-in controller in AUTO holds its own handles. A control box that writes one takes it to REMOTE.

## 9. Composition sensor

- **Item** `composition_sensor`, an analyser. Mounts: a straight pipe (as a temperature sensor) and a reservoir's sample
  tap (a new mount beside the temperature taps of drums, tanks and spheres; geometry in its package, with the
  `models-and-sfx` skill).
- **Reads** the committed state of its host (H8): a vessel's moles and volume by phase (`FluidView.State.phaseMoles`,
  `phaseVolumes`, *read*); a pipe's flowing stream (`PipeInfo.contents`, *read*). A pipe without flow keeps its last
  reading as `NO FLOW`, as a temperature sensor does.
- **Screen**: the shared composition card, by phase, with the display keys mol, mass and vol.
- **Tags**: up to four channels a sensor. A channel is one number: a compound's fraction in a phase or overall, a
  phase's share of the whole, or a solute tag's content (sulfur, salt, water cut). Basis mol, mass or vol; unit
  fraction, shown as % or ppm. A loop or an alarm takes a channel as any tag.
- **Volume basis** (owner, 2026-12-01; it replaces S1): volumes at the process temperature and pressure. A phase's
  share by the phase volumes the state holds, exact. A compound's volume in a phase, rule B: its moles times the
  equation of state's partial molar volume, for every compound but water; water takes the rest of the phase's volume,
  which also holds the model's water volume correction. One property evaluation a phase a reading, none for a mole,
  mass or phase-share channel.
- **No analyser delay** (S2): a real chromatograph answers in minutes; this one reads the committed state.
- Format: `Sensor.Kind` gains a kind and the accessory facts a sensor's channel list, absent meaning none.

## 10. Electrical substation

**Replaced by brief 18 (2026-12-02).** The owner gave the substation one power socket (`SUBSTATION_LOOK_REVIEW.md`,
section 5): it stands on one power circuit as that circuit's buffer, a store charged by the circuit's producers and
drawn by its consumers, at most its rated power each way, with no incomers, feeders, meters, breakers or shedding.
What brief 18 built is in the batch README's history and in the code guide (`wired-control-power.md`, the substation).
The text below is the first design, kept as written.

- **Equipment.** A constructable kind (`rules/equipment.md`, the `models-and-sfx` skill): a transformer bay with a
  power terminal and a data socket, sized by its rated power with the 20 % spare of the design rule.
- **Terminals.** The substation has several power terminals (their count from its size). The player sets each as an
  **incomer** (a line from producers) or a **feeder** (a line to consumers). Each terminal has a meter and a breaker.
  All FE passes through the substation: incomers, its bus, feeders. The lines on two terminals are separate circuits;
  two terminals joined to one circuit are refused (`LOOP`). A circuit with no substation works as today.
- **Reads at its own terminals** (H8): the FE each incomer gave and each feeder took over the last period, and the FE
  each feeder asked for and did not get, all by-products of the transfer the grid already does. It reads nothing
  behind a terminal: one feeder is one load to it, whatever stands on that line. A block of another mod on a line is
  metered the same way.
- **Dispatch.** Total demand goes to the producers by one rule: **priority** (the first to its capacity, then the
  next), **share** (by capacity), or **program** (weights from tags, such as fuel tank levels). A generator's power
  target is its own handle, reached over a data cable; its driver follows through its shaft. A producer with no data
  cable to the substation is not dispatched: it gives what it gives.
- **Shedding.** With supply below demand, the substation opens feeder breakers from the lowest priority up, in place of
  the rotation that starves every consumer. The player groups loads by feeder, as in a real plant. Units on an open
  feeder run their stores down and say `NO POWER`; the feeder says `SHED`.
- **Transfer.** `PowerGrid.tick` keeps moving FE each tick; through a substation it follows the table of feeder shares,
  renewed on the stores' cadence, not at every tick.
- **Limit** (S3, for approval): the substation passes at most its rated power and says `OVERLOAD` above it. No
  transformer loss, no voltage, no reactive power.
- **Control system.** The substation is a controller with a built-in program (`Dispatch`, `Shed`). It publishes total
  demand, supply, reserve and each terminal's power as tags, and raises `OVERLOAD`, `SHEDDING` and `NO RESERVE`. A
  unit's own electric power is that unit's tag, read over its data cable.

## 11. Worked cases

1. **Mix temperature with two valves, a flow range, level first.** `Hold` (T mix, search) gives the hot share x.
   `Split` gives hot = x·F and cold = (1 − x)·F, with F from an `Entry` inside `Limit` (the flow range). A second `Hold`
   (hot tank level at its minimum, balance) gives the most the tank may give. `Min` takes the lower hot flow: the level
   wins. Two `Handle` blocks write the valves' flows, each held natively. A variant divides F by the same factor, so
   the temperature holds and the flow falls.
2. **Filter changeover.** `Subtract` (inlet pressure − outlet pressure), or the filter's own drop channel. `Compare`
   above the target. `Latch`, reset by an `Entry` push button on the DCS. The latch opens the standby pair of shutoff
   valves and, through `Not`, closes the duty pair. `Alarm` "FILTER CHANGED".
3. **A set point by a linear correlation: the pressure-compensated temperature** (owner, 2026-12-01: "I'm only making
   an example, research about real control cases"). A tray temperature shows composition only at one pressure, so real
   columns hold a temperature corrected to a base pressure by a straight line: `Tag` (column pressure) to `Linear`
   (slope in K per bar, about 3 K/bar at a light column's top) gives the correction, `Add` puts it on the operator's
   `Entry`, and the `Hold` on the tray temperature takes that as its set point and writes the reflux flow handle. The
   furnace of the request follows the same pattern where its outlet temperature must follow the flash zone's pressure:
   `Tag` to `Linear` to `Limit` to the heater's outlet temperature handle. Real fired heaters (sources in the batch
   README): the outlet temperature controller sets a fuel flow or pressure controller, feed flow feeds forward, and
   low and high fuel pressure overrides act through low and high selectors (`Min`, `Max`); in the game the heater's
   native law does the firing, so the case shows the selectors on a valve pair (case 1).
4. **A column on a downstream level.** `Tag` (level %) to one `Table` per set point (feed rate, reflux ratio, draws,
   pumparounds), each to its column handle. One Apply a scan (section 5).
5. **Cascade**: `Hold` (tray temperature) writes a reflux flow handle. **Ratio**: wash water = 5 % of the crude flow at
   a desalter. **Split range**: a drum's pressure by a blanketing valve below and a flare valve above. **Duty and
   standby**: a pump's `NO POWER` or low discharge pressure for 10 s starts the standby. **Batch dose**: `Totalizer`
   closes a valve at 12 m3. **High-level cut-off**: a level above 90 % latches the feed valve shut.
6. **Power**: a gas turbine first and a steam turbine second by priority; a generator's weight from its fuel tank
   level; the air coolers' feeder opens before the charge pumps' feeder.

## 12. What the request did not mention

Proposed inside this batch: signal quality and fail actions; handle modes and one holder; operator entries and push
buttons on the DCS; latches with reset; timers; a totalizer; a ramp; loops across islands; standard alarms with
priorities; templates; one editor at a time; block limits; a rate limit on column set points; the power tags.

Pulled into this batch by the owner (D9, 2026-12-01): trends on the DCS (a page that plots chosen tags over time; a
history store on the server and a display packet; its sheet is drawn and shown first).

Proposed as later batches, not built here: sequences (`Sequence` block); copying a program onto an
item; redstone in and out of a control box; forcing a tag for a test; rated design pressure and trips (its own
package, owner 2026-11-24).

## 13. Formats, cost, tests

- **Control store** (`ControlFacts.FORMAT` 6): a new baseline 7 (the mod is not released; owner, 2026-12-01:
  approved). A panel keeps its `settings` (the simple form) and gains an optional `program`: its blocks with their
  places on the sheet, its wires, its run switch, and its memory cells. A handle is saved as its host and kind by
  name, a tag as its id. While a panel holds a program its settings do not act. Where a built-in controller's
  program is saved is decided with package 4.
- **Accessory facts**: a new sensor kind and its channels, with defaults. **Fluid facts**: no field changes meaning;
  `ShaftUnit.Settings.mode` and the valve's `sensor` stay and are read as HAND values.
- **Wire**: the control packets change freely (no compatibility work).
- **Cost.** A scan is one pass over at most 128 blocks of plain arithmetic, run only on change. Counters, not timing:
  scans a round, blocks evaluated, handle writes sent, islands woken by a write.
- **Results that move.** Package 1 moves code only: every existing loop, as a template program, gives the same plans,
  and every reference stays exact. Later packages state each moved result.
- **Tests**: a law test per block; a compiler test per refusal; each template against today's path; the four cases as
  runtime tests on small networks; GameTests for one box program, one valve, one substation.

## 14. Work packages

| # | Package | Content | Difficulty | Waits on Gradle |
|---|---|---|---|---|
| 1 | Core model | Tags, the handle catalog, programs, compiler, evaluator, modes, quality; every existing path as a template; scan on change | Very hard | yes |
| 2 | Composition sensor | Item, mounts, readings, channels, card | Standard | yes |
| 3 | Program page and simple form | The editor, the templates, the Control tabs | Hard | yes |
| 4 | Built-in controllers | Valve, shutoff valve, drives, generator, heat units; search and balance laws for new pairs | Hard | yes |
| 5 | Substation and power | The equipment kind, power tags, dispatch, shedding | Hard | yes |
| 6 | DCS pages | Loops, Tags, Handles, Alarms, generated Equipment pages, Power, Trends (D9) | Standard | yes |
| 7 | Tutorial and merge | A guide chapter on the control system with the cases as steps; merge preparation | Standard | yes |

Package 1 is built in parts, each with its own brief to one sub-thread. Brief 1 (owner, 2026-12-01: "Build core
model"): the pure model (`science/control`), the handle catalog and the control box's loop as a template program, on
the present 100-tick cadence and the present saved format, every result exact. The later parts put the valve's own
signal, the drive's regulation, the heat targets, the alarm beacon and the DCS's commands on the model. Brief 2: the
first-scan rule of a delayed wire, and power readings as equipment channels. Scan on change (H1) and the control store
baseline 7 (D5) have the owner's word since 2026-12-01 and come with brief 3: saved programs, then scan on change.

Order: 1, then 2 and 3 side by side, then 4, 5, 6, then 7. Each package gets a detailed brief (files, classes, laws
with numbers, pitfalls, test commands) after this design is validated, and its own approval. Read
`documentation/reference/COLLABORATION.md` before two run side by side.

## 15. Decisions for the owner

| # | Decision | Recommendation |
|---|---|---|
| D1 | The hacks H1 to H6 and H8 (H7 withdrawn) | **Decided 2026-12-01: approved** |
| D2 | S1: a compound's liquid volume share by ideal mixing | Approved 2026-12-01, then **replaced the same day**: volumes at the process temperature and pressure, rule B (section 9) |
| D3 | S2: no analyser delay | **Decided 2026-12-01: approved** |
| D4 | S3: a substation with a rated power, no losses | **Decided 2026-12-01: rated power only** |
| D5 | Control store baseline 7 | **Decided 2026-12-01: approved** |
| D6 | Case 3: the measurement the furnace set point follows | **Owner 2026-12-01: an example only, from real control cases.** Case 3 is the pressure-compensated temperature (section 11) |
| D7 | Links without a cable (a valve on a vessel's nozzle line, a drive on its shaft, a substation on its circuit) | **Decided 2026-12-01: none.** Every link needs a physical connection |
| D8 | Block limits: 64 a box, 16 built in | **Decided 2026-12-01: 128 a box, 32 built in** |
| D9 | Later batches of section 12 | **Decided 2026-12-01: DCS trends come into this batch; the others stay later** |
