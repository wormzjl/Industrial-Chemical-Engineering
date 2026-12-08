# Control example 6: the changed failure

Owner: "diagnose control example 6's changed failure" (2026-12-06). The test is `ControlExamplesGameTests#theOverrideGuardHoldsTheTankAtItsLowLevel` (batch `control-example-6`).

## Expected

The yard builds the override rig, fits a level meter on the hot tank and a temperature probe on the mix pipe, and cables 8 data sockets into one line: the station, the wall, the box, the tank, three flow valves and the mix probe. The program switches on at 35 % level. The tank then falls to 20 %, and the guard holds the hot flow at the refill's 0.625 kg/s.

## What happens

Each line below was measured: it is a log line from the by-name runs.

| Run | Mix probe mount | Sockets cabled | Result |
|---|---|---|---|
| `dff17840a^` (before the Codex work) | `pipe_south` | 8 | Program on at 35.6 %. Timed out in the hold: level 18.97 %, hot 1.2 kg/s against a 0.625 kg/s refill, box LIMITED HIGH |
| `29fbdd532` and the GUI review branch | `pipe_west` | 7 | "the rig was removed; last: Waiting for the example's facts · box OFF" |
| merged batch branch `53817d828` (clear box back) | `pipe_west` | 7 | the same |

Since the Codex work, the yard's fitter gets `pipe_west` for the mix probe. This was read from the code:

- A level pipe's four taps (`InstrumentHosts.pipeMounts`) stand on top of it, in one place, with the same bounds.
- `requestSensor` keeps the mount whose bounds the look ray meets nearest, and on a tie (`<=`) the last in the list: `pipe_west` (north, east, south, west).
- The fitter (`YardKit.fit`) aims at the tap's centre above the pipe, so its pick misses the pipe block and the facing rule never applies. It gets `pipe_west` from wherever it stands. Measured twice: on the original layout, and on a first try with the outlet moved.
- This dates from Codex commit `6f1821f09` ("allow accessory installation beside connected pipes"), which removed `InstrumentHosts.clear` from `requestSensor`. Why the fitter got `pipe_south` before it is not traced.

A pipe sensor's data socket sits at `mount.point(.14, 0, 0)` and faces the mount's right side (`DataPorts`, `right = (n.z, 0, -n.x)`):

- On `pipe_west` (normal west), it faces south, into cell (6, 0, 2): the tee, which is a fluid pipe.
- On `pipe_south`, it faced east, into air.

`YardKit.cable` leaves out a socket whose cell holds a block ("leaves out the socket at …: its cell holds Block{icheme:fluid_pipe}"). So it joins 7 of the 8.

The message hides that failure. This was read from the test and from vanilla `GameTestSequence`:

1. `Run.ready()` sees the rig ready and finds `socketsJoined (7) != socketsWanted (8)`.
2. It removes the rig and throws "sockets: 8 to cable, 8 bound, 7 joined" as a `GameTestAssertException`.
3. Inside `thenWaitUntil`, vanilla `GameTestSequence.tickAndContinue` swallows that exception, so the wait retries.
4. On the next tick `rig.ready()` passes, and the next wait reads the removed rig (`alive()`).
5. That read fails on every tick until the timeout, with the last condition the first wait recorded.

The clear box restored by `0d3631161` (owner B3 A) does not refuse `pipe_west`, because a pipe joined to the host does not count as an obstruction. The owner has since removed the clear box ("remove it", 2026-12-06), so neither form of the rule decides this example.

## Owner's choice: C, with H (2026-12-06)

Owner: "C: move the probe".

- **The probe cannot simply move along the line.** On a level pipe the fitter gets the west tap, whose socket opens south. On the north-south mix run, the cell to the south is always the line's own pipe.
- **The layout change.** The mix now runs north to the back row, then one cell west, to an outlet at (4, 0, 0). The probe sits on that east-west cell, (5, 0, 0), and its socket opens into the free cell (5, 0, 1).
- **A first try, discarded.** It moved only the outlet (west of (6, 0, 0)) and kept the probe at (6, 0, 1). The fitter still took the west tap, and the tank stopped at 25.8 % with the program off (not traced).
- **H.** `Run.ready()` now fails the test on the next tick through `helper.runAtTickTime`, with its own message.
  - Measured on HEAD with H and the old layout: "sockets: 8 to cable, 8 bound, 7 joined" right after the program switched on.

Measured with C (`tmp/example6/c2-gametest.log`):
- the west tap again;
- 8 of 8 sockets cabled;
- the program on at 35.7 %;
- the hold then times out: level 19.39 % and mix 318.2 K are in band, but the hot flow is 0.0 kg/s with the box LIMITED LOW, against the 0.625 kg/s refill the guard should hold.

## What stays after the fix: the guard's hold

Owner: "Yes, diagnose it" (2026-12-06). With its 8 sockets cabled, example 6 fails in the guard's hold. It is the same failure as before the Codex work, seen at another phase of one cycle.

### Expected

The tank's level is the integral of its flows: the level changes by (refill − hot) / 11.7 kg per %.

- At hot 1.5 kg/s the level falls 1.5 % a cadence (20 process s). At hot 0 it rises 1.07 % a cadence.
- The only steady hot flow is the refill's 0.625 kg/s, and it holds any level.
- So the guard should settle at level 20 %, hot 0.625 kg/s and mix (0.625 × 80 + 1 × 25) / 1.625 = 46.2 °C.

### What the code does

Read in the code:

- **The guard runs the search law, not the engine's level law.** `ProgramRun` makes a hold a native pair (the engine's law: for a level, the inventory balance of `InventoryControl`) only when both of these hold:
  - its output goes straight to one handle;
  - that handle is the one a level loop resolves to (`ControlOutputs.resolve`: `VALVE_VOLUME_FLOW`).

  The guard fails both: its output goes into a `Min` block, and its handle is `VALVE_MASS_FLOW`. So `SearchLaw` holds it.
- **The search law takes the output-to-reading map as fixed**, with the response complete within one scan: it draws a secant through the last two samples. A level has no fixed map, because its reading is the integral of the flow.
- **The box scans at every island commit** (`ControlService.decide`), not only at the cadence.
  - The trace shows 4 steps of 0.075 kg/s between rows 100 ticks apart, so about 4 scans a cadence.
  - A plan acts from the island's next slice. In most rows the hot flow is the previous scan's plan.

The cycle, measured in the trace rows 60244 to 62544:

1. **Falling.** The applied flow is above the refill, so the level falls.
   - The output steps down 0.075 kg/s a scan. The level keeps falling while the output falls, a slope that REVERSE does not allow, so there is no secant.
   - Over about 3 cadences the output goes 1.5 → 0.6 kg/s and the level 19.8 → 17.4 %.
2. **To 0.** Once the applied flow is under the refill, the level turns up and the slope becomes allowed.
   - The secant divides the 2.5 % error by a small drift.
   - The move limit (0.375 kg/s) takes the output to 0: LIMITED LOW.
3. **Rising.** At 0 the level rises about 1 % a cadence.
   - Past 20 % the output steps up 0.075 kg/s a scan.
   - When the flow passes the refill, the level turns, and the secant jumps by the move limit to 1.125 kg/s, then 1.5 kg/s.

The cycle in numbers:

- **Period:** 8 to 10 cadences (LIMITED LOW at 60244, 61244 and 62044).
- **Range:** level 17.4 to 21.4 %, mix 311 to 325 K, hot flow 0 to 1.5 kg/s.
- **Why the test fails:** it waits for the hot flow to hold near 0.625 kg/s. The flow only passes 0.625 kg/s on its way between the limits.

What the readings were:

- **Before the Codex work:** "hot 1.2 kg/s, LIMITED HIGH" is the same cycle; it matches row 60944.
- **The status column:** it shows LIMITED HIGH while the guard is mid-range. That status comes from the main hold. The mix never reaches its 52.5 °C target, so the main hold stays at its 1.5 kg/s limit and the `Min` passes the guard's output.
- **Recorded before:** the same cycle is in `documentation/2026-12-01-control-system/README.md` (2026-12-03), where no law was changed.

A model reproduces the cycle (`tmp/example6/sim.mjs`). It runs the search law on the measured plant: 11.7 kg per %, refill 0.625 kg/s, a scan every 5 process s, one scan of lag. It gives level 17.3 to 21.5 %, hot 0 to 1.5 kg/s, and about 10 cadences per cycle.

### Options for the owner

Each result is from the same model (modelled, not measured):

| Option | What changes | Result in the model |
|---|---|---|
| **A. The guard on the engine's level law** | `ProgramRun`: a hold whose output reaches one handle through `Min`/`Max` blocks only becomes a native pair. The level law answers a mass-flow handle in mass flow, with the density from the valve's pipe, as the column feed branch already does. | Settles in 3 cadences at 20.00 % and 0.625 kg/s (`tmp/example6/inventory-sim.mjs`). |
| B. The search law on the reading's rate | The secant steers the level's rate toward (sp − pv) / τ. | Still cycles: hot 0 to 1.34 kg/s, level 19.3 to 20.6 %. |
| C. The search law on what was applied | The secant uses the applied flow, with no lag. | Still cycles: hot 0 to 1.5 kg/s, level 17.9 to 21.3 %. |
| D. Step only on a settled reading | The hold waits for the reading to settle before it steps. | Ruled out by reasoning: a level off balance never settles, so the hold never steps. |
| E. Leave it | Example 6 stays a failing review test. | — |

Option A in more detail:

- **Why it works behind a selector:** the inventory balance takes its flow from the volume the island booked through the valve, which is what was applied. While the main hold has the valve, the guard's next answer is still right. The law keeps no integral, so nothing winds up.
- **Pitfall: the hold's limits.** A native law ignores the hold's limits. Here the `Min` with the main hold bounds the guard from above, and the law's floor at 0 bounds it from below.
- **Pitfall: the reach of the rule.** The widened native-pair rule applies to every program that puts a select block before a handle.
- **Not covered:** the cascade (example 5) is a slow process, not an integrating one. Option A does not touch it.

### Built: option A (owner: "Yes, build A", 2026-12-06)

What changed:

- **`ProgramRun.reach`** replaces `soleHandle`. It returns the one handle a hold's output reaches, straight or through `Min` and `Max` blocks only. The rule that a hold whose handle is closed does not run now covers a hold behind a select too.
- **`ProgramRun.pair`:**
  - behind a select, a hold is a native pair only on a control valve's flow or pressure handle, and the write names the handle, as any other hold's write does;
  - a level also pairs with its valve's mass-flow handle (`ControlOutputs.resolve` gives the volume-flow one), straight or behind a select.
- **`ProgramRun.inHoldUnit`:** behind a select, and for a level on a mass-flow handle, the law's answer is put in the hold's own dimension. A volume flow and a mass flow turn into each other by the density in the valve's pipe. Where no density is known the hold is refused with NO DENSITY. Other straight pairs are unchanged.
  - Why the straight level case converts too: the plan in force takes its handle kind from the valve law's source (`ControlOutputs.valveKind`). A volume target on a mass-flow handle would be filed under the volume-flow handle.
  - No program in the repository has a straight level hold on a mass-flow handle. The Override template is the only one with a select.
- **`Plant.density`** (`ControlLaw`): the new `density` component of `FluidWorldAuthority.InstrumentReading`, the observed pipe's fluid density.

Measured (`tmp/example6/a-gametest.log`, one by-name run):

- `theOverrideGuardHoldsTheTankAtItsLowLevel` passes.
- The trace:
  - the program came on at 35.7 %;
  - the main hold held 1.5 kg/s, at its limit, down to 23 %;
  - the mix overshot to 326.6 K and the main hold came off its limit for two cadences;
  - from 21.2 % the guard led and brought the level to 20.00 % with hot 0.626 kg/s in 6 cadences;
  - the mix was then at 320.5 K and still cooling toward 46.2 °C (319.4 K).

The model's 3 cadences left out the main hold's swing.

Not rerun after the straight-case follow-up: example 6's GameTest, whose path (behind a select) did not change; its unit-test picks were rerun.

Open:

- **The trace's guard columns.** `guard_out`, `guard_prev_out` and `guard_prev_pv` read the search law's cells, which a native guard leaves empty (NaN).
- **Limits on the Program page.** A native hold ignores its limits, as straight native pairs already did. The guard's limits read 0 to 1.5 kg/s, but its output can show above 1.5 kg/s while the main hold leads, because the `Min` takes the lower value.
- **Example 5.** The cascade's limit cycle stays.

A finding beside it, read in the code: a player who aims at the taps above a level pipe, rather than at the pipe itself, also gets the west tap, from any side. Only a click on the pipe applies the facing rule.

## Evidence

- Runs:
  - `dff17840a^` and `29fbdd532`: the GUI review thread's logs (worktree `codex-review-gui-runtime-0a1e8a`, `tmp/codex-gui-review/precodex-gt.log`, `base-gt.log`, `gt2.log`).
  - The merged branch: one by-name run, `tmp/example6/run.log` in this worktree.
  - The guard's hold: the trace `tmp/example6/c2-gametest.log`; the models `tmp/example6/sim.mjs`, `sim-nolag.mjs` and `inventory-sim.mjs`; option A's run `tmp/example6/a-gametest.log`.
- Code read: `ControlExamplesGameTests.Run`, `ControlExamples.Rig.step`, `ControlExamples.Rig.watch`, `YardKit.fit`, `YardKit.cable`, `DataPorts` (pipe sensor socket), and `6f1821f09`.
- Vanilla code read: `GameTestSequence` and `GameTestInfo` (NeoForge 21.1.219 sources).
