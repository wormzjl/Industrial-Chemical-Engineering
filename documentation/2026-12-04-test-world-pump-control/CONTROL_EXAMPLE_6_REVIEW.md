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

- `YardKit.fit` tries the kind's mounts in order, each from 1.6 m in front, and keeps the first that `requestSensor` takes.
- Codex commit `6f1821f09` ("allow accessory installation beside connected pipes") removed `InstrumentHosts.clear` from `requestSensor`. The mount before `pipe_south` is no longer refused.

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

## Options for the owner

- **A (proposed): the yard fits a mount whose socket can be cabled.**
  - `YardKit.fit` skips a mount when the cell its data socket faces holds a block other than a data cable. It does what a player would do.
  - The change is in the test-world builder only.
  - Example 6 would get `pipe_south` again, with 8 sockets.
- **B: a pipe sensor's socket faces a free side.**
  - `DataPorts` takes the mount's right side, else its left (`point(-.14, 0, 0)`), else up: the first whose neighbour cell is air or a data cable.
  - Every player gains it. A wired socket keeps its face (`DataPorts.remount`).
  - It changes where new sockets appear in game.
- **C: move example 6's mix probe off the tee.** It fixes this plan only, and the trap stays for others.
- **H (with any of them): a setup fault fails the test at once with its own message.**
  - `Run.ready()` schedules the throw through `helper.runAtTickTime(tick + 1, …)`.
  - Vanilla `GameTestInfo.tickInternal` runs those entries in a try block and fails the test with the exception.

## What stays after the fix

Once its 8 sockets are cabled, example 6 should return to its older failure: the guard does not hold the hot flow at 20 %. The hot flow stays at 1.2 kg/s with the box LIMITED HIGH, and the tank falls past its low level. This was measured before the Codex work. It is a separate defect, not diagnosed here.

## Evidence

- Runs:
  - `dff17840a^` and `29fbdd532`: the GUI review thread's logs (worktree `codex-review-gui-runtime-0a1e8a`, `tmp/codex-gui-review/precodex-gt.log`, `base-gt.log`, `gt2.log`).
  - The merged branch: one by-name run, `tmp/example6/run.log` in this worktree.
- Code read: `ControlExamplesGameTests.Run`, `ControlExamples.Rig.step`, `ControlExamples.Rig.watch`, `YardKit.fit`, `YardKit.cable`, `DataPorts` (pipe sensor socket), and `6f1821f09`.
- Vanilla code read: `GameTestSequence` and `GameTestInfo` (NeoForge 21.1.219 sources).
