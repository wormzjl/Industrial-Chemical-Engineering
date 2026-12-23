# Codebase optimization: review

Owner, 2026-12-23: "Expand this code review to the whole codebase, optimize things where you see fit except other model thread's works", "do benchmark where you see fit, and use the test world as an example. (try not do too much hacks)", "both ram and cpu is important".

Six reviews (column solver and flowsheet; server, world and control; client; fluid runtime; thermodynamics; flow solver) read against one profile of the column test world. Built: what removes work whose answer is already known, or memory nobody reads. Not built: anything that trades accuracy for speed (last section).

## Result

The column test world (39 islands, about 1,950 devices, 20,824 equipment cells), 6,000 ticks on a dedicated server, `tools/column-soak`. CPU and garbage over the 300 s after its start; live heap by class histogram at tick 5,000. One pair, machine otherwise idle. The world held the crude unit and the control yard, not the vacuum unit; the same comparison with it is in [the engine rest rhythm review](../2026-12-23-engine-rest-rhythm/ENGINE_REST_RHYTHM_REVIEW.md).

| | Before (0.44.5) | After | Change |
|---|---|---|---|
| Live heap | 949 MB | 435 MB | −54 % |
| of it block states and their tables | about 575 MB, 245,015 states | 66,839 states | |
| Live objects | 20.3 million | 9.5 million | −53 % |
| Engine threads, CPU samples | 5,889 | 2,920 (again: 2,958) | −50 % |
| Engine threads, allocated | 15.5 GB | 9.3 GB (9.6) | −40 % |
| Server thread, CPU samples | 287 | 179 (174) | −38 % |
| Server thread, allocated | 13.5 GB | 6.6 GB (6.7) | −51 % |
| Garbage collections, total pause | 17, 246 ms | 9, 101 ms (9, 33 ms) | |

The client was not measured. Block states are shared where client and server run in one process; a separate client saves the same amount for itself.

## What changed

| Where | What was done twice, or kept for nothing | Now |
|---|---|---|
| Block states (`5a2f6a02a`) | Six fitting properties of a pipe multiplied into 165,888 block states, each with its tables in memory; 2,304 for each of nine devices | One `FITTING` property of the 13 fittings that exist: 4,992 and 384 |
| Column solver (`e3514a0a0`) | A finite-difference probe decoded the whole column; the accepted trial was evaluated again by the next step; each free-water problem built its ledger and layout; the column block flashed each product about three times | A probe decodes what it moved; the accepted residual and its properties go on with the state; one layout a solve and one ledger a search; each product flashed once |
| Flow solver (`a7f3a77b0`) | A set point's pressure line took 66 flashes to read two numbers; every smooth part of a heat curve flashed the middle of its 16 divisions; a cooling tower's exchange was solved for every Jacobian column; a solver at rest held its last graph and command | Two flashes; a middle flash only where the even points do not already prove the chord; the exchange kept for a pass; nothing of the job at rest |
| Thermodynamics (`5749c83c6`) | A flash formed every temperature derivative and read none; trial points were differentiated before a Newton step needed it; the other root mixed again; a three-slot feed's stability test converged a point it threw away; `StrictMath.cos` allocated; workspaces were kept per thread and per node | Outputs without temperature terms; derivatives where a step starts; mixing sums kept for a composition; the test ends at the proof; `FdlibmCos`; workspaces lent by the model |
| Fluid runtime (`e9c54ced2`) | An island's state was padded to the world's list again for every reader; every zero tag row and pure composition was an array of its own; the last save's islands stayed in memory; ledger maps were copied at each read | Padded once for all readers; shared arrays; the checkpoint let go after the save; live read-only views |
| Control and world (`6bccd0042`) | A console built the same rows for every controller it lists; built-in channels (an MD5 each), the plant sheet's saved tag and rack cables were made again each cadence; every block-shape query took one global lock | Built once and kept until they change; racks looked up by lane; a lock-free last answer |
| Client and shell cells (`f9da18261`) | Every shell cell parsed and kept its own copy of the equipment's design; glands, sight glasses and driver sounds were worked out every frame, before the distance test; consoles rebuilt their tables each frame | One design a structure, shared by its cells, with its collision shape; meshes cut once (`QuadMesh`); distance first; tables kept until an input changes |

Tried and dropped: the kernel's loops written by hand for vector instructions were never faster and up to 26 % slower (gaps in the compound list, short runs), and a separate pass for the temperature terms cost a plain evaluation 21 to 30 %. The kernel does both in one pass, as before. Not flashing a junction that already holds its step's mixture within 1e-6 (`d81b82212`, reverted) passed every test, but saved 4 %, not the 17 % it could reach, and in its one run the heater coils read 0.016 K and 8 Pa apart from the three other runs, which agree to every digit.

## Why the results are the same

- **Engine answers.** `EngineDigestTest`: 429 recorded requests, every result equal to the bit. The evaluation counts, which fell on 80 lines and rose on none, stand in a file of their own (`engine-digest-diagnostics.txt`), so a change of cost no longer hides in a change of results.
- **Kernel.** The bench's checksum over every output bit is the same on the old and the new classes, on three supports. `FdlibmCos`: over a million arguments bit for bit against `StrictMath`.
- **Heat curves.** `HeatCurveTest`: 36 crude, water, pure and mixed streams sampled both ways have the same knots, 60,835 checks for 80,419.
- **Column solver.** The recorded columns and the neural seed's references are unchanged; a probe's residual equals a full evaluation's to the bit.
- **Lent workspaces.** A borrowed one gives a new one's bits at another temperature and support (`PreparedRefillTest`), also between four threads (`NetworkPhaseEngineTest`).
- **The test world.** Three runs were compared, one of the old code and two of the new; no island was held in any. Old and new agree to every printed digit in the feed line wherever both stand at one process time (2,011 of 2,100 rows), and in every vessel to tick 400. Solver threads finish in real time, so what they finish earlier takes effect earlier: the column's background re-solve at tick 420 took about 2 s instead of 4, its new table came into use about 3 s of play earlier, and the two product tanks it fills differ from there by 0.05 to 0.4 kg of 400, fading to 0.04 kg at the end. The two runs of the new code differ from each other by one 5 kg pour in a batch tank.

## Defects found and fixed on the way

- A refused temperature preparation left the old temperature's stamp on half-new kernel tables; the next use at the old temperature would have read them.
- `TankRenderer.renderGaugeCovers` could never draw; removed.

## What a player may notice

- Existing worlds load. A pipe's fittings are read from the registry when its chunk loads, so only a sight glass's window direction returns to its default once.
- Equipment built during play joins the client's watch for instrument readings up to 1 s later.
- No saved format, wire format, translation or tutorial step changed.

## Checks

- The affected classes `select` picks since 0.44.5 (1,362 picks: `test`, `holdGates`, `columnGates`, `equipmentGates`): 6,404 results, none failed.
- 191 GameTests in 158 batches by name on the final source, all passed.
- The test world three times (above), no island held.
- The final lane ran on the head of the next batch, which holds this one ([its review](../2026-12-23-engine-rest-rhythm/ENGINE_REST_RHYTHM_REVIEW.md)): passed, chain-100 exact, the campaign's holds unchanged. Not seen: the client in game (Tags page and trend picker, a flowsheet with an alarm, sight glasses, cable glands, fans, nameplates).
- Kernel bench, old against new: stability test 33 to 38 % faster on a crude or a full list and 12 % on two compounds; a plain evaluation 3 to 9 % slower; evaluation with derivatives 3 to 5 % faster on the lists and 24 % slower on two compounds (0.06 µs).

## Left for the owner

Each moves results or drops a check, so none was built. Shares are of the engine's CPU before this batch, estimated by the reviewers.

| Item | Saves | What it changes |
|---|---|---|
| Seed a flash from its neighbour on the same curve or search | 10 to 20 % | ln phi within 1e-10; a phase at rounding size may stay |
| Audit one product of a three-phase answer instead of all | 15 to 20 % | In theory one is enough; the others are extra chances to find a missed phase |
| End an audit trial that lands on another product | 6 to 10 % | Verdicts can differ only for a second minimum within 1e-4 of a product |
| Leave a junction unflashed at a step's start where it already holds its mixture (built, measured, reverted) | 4 %; up to 17 % at a wider tolerance than 1e-6 | Seen in one run: the coils' readings by 0.016 K and 8 Pa |
| Take the coupling's heat curve as the step's own | 2 to 4 % | Temperatures within the curve's 0.2 K tolerance |
| Start a warm column solve on its own tray pressures | up to one Newton solve of two | Last digits, and which solves fall back to the cold start; needs a campaign |
| Build a device page's data only when its menu opens | about an eighth of the server thread | The first frame would read values at the opening, up to 5 s fresher than the last publication ("a replay only reads cached data") |

## Next restructuring, from a longer run

The test world again on this branch's code for 12,000 ticks, with `fluid.adaptiveCadence=false` (every island solves each 5 s, the default starting rhythm) and the reason each island does not rest logged every 100 ticks. No island held. First 300 s against the run above:

| | Adaptive rhythm (today) | Fixed 5 s |
|---|---|---|
| Engine CPU samples, 300 s | 2,958 | 1,387 |
| Flow solver samples a minute, minutes 3 to 5 | 467 to 507 | 221 to 238 |
| Engine allocation, 300 s | 9.6 GB | 4.0 GB |

1. **The rhythm falls to 1 s where the load is light** (`IslandClock.performanceSample`, floor 20 ticks): 24 of 33 islands solve every 1 to 1.1 s while the engine publishes every 5 s. Proposed: a floor of 5 s, and a saved clock below it raised at load. Longer rhythms for slow computers stay. Results move: at tick 6,000 the product flows by up to 0.6 %, the crude to the heaters by 0.9 K (0.1 K after their convection coils). An effect of an edit shows up to 5 s later instead of 1 s.
2. **A running column wakes its neighbours every cycle** (`ColumnOperation.levels` and `owe`, no threshold), so the evidence for rest is dropped each 5 s (`Certificates.inputsChangedAt`). 12 islands read "first qualifying interval" in every sample from tick 8,000 to 12,000, with product flows moving 2e-6 to 4e-6 a cycle. The other cut units wake an island only where what its plan read moved by more than `DEADBAND` (1e-3; `LoggedUnitCut.woken`). Proposed: the column's ports on `LoggedUnitCut`. Which of the 12 the column alone keeps awake was not traced one by one; the saving is not measured.
3. Heat curves are 38 to 41 % of the engine's CPU: the first row of the table above (a flash seeded from its neighbour).

Read from the same runs:

- The slow approach to steady in the first 5 minutes is the plant's own: outlet buffers of 480 s of production drained about half full (240 s; 213 to 264 s measured), the fuel drums (495 s; 454 to 473), the cooling basin (531 s; 528 to 552).
- E-101's sides read 32.7 and 30.6 MW at the adaptive rhythm and 31.03 and 31.03 MW at 5 s. The heat in transit is constant from tick 6,000 at 5 s. At the adaptive rhythm the sampled slice is always the same one of the column's cycle; the transit there was not logged.
- Two control examples' islands (no flow) rest and are woken at every second solve. Candidate, not traced: `ControlPlans` reports a plan as changed by equality, without a threshold.
- "WAITING: an exchanger's other side changed" is shown for every cause of a wake (`Certificates.end`).
