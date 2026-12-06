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

## What stays after the fix

With its 8 sockets cabled, example 6 fails in the guard's hold, as it did before the Codex work, but the reading differs:

- before the Codex work: hot 1.2 kg/s, box LIMITED HIGH;
- now: hot 0.0 kg/s, box LIMITED LOW.

The level stays near 20 % while the hot flow reads 0, which suggests the guard is cycling between its limits. This is not traced; it is a separate defect.

A finding beside it, read in the code: a player who aims at the taps above a level pipe, rather than at the pipe itself, also gets the west tap, from any side. Only a click on the pipe applies the facing rule.

## Evidence

- Runs:
  - `dff17840a^` and `29fbdd532`: the GUI review thread's logs (worktree `codex-review-gui-runtime-0a1e8a`, `tmp/codex-gui-review/precodex-gt.log`, `base-gt.log`, `gt2.log`).
  - The merged branch: one by-name run, `tmp/example6/run.log` in this worktree.
- Code read: `ControlExamplesGameTests.Run`, `ControlExamples.Rig.step`, `ControlExamples.Rig.watch`, `YardKit.fit`, `YardKit.cable`, `DataPorts` (pipe sensor socket), and `6f1821f09`.
- Vanilla code read: `GameTestSequence` and `GameTestInfo` (NeoForge 21.1.219 sources).
