# load-hold

Scratch tests and readers for held islands and saved worlds, run as tests, never committed under `src/test`: the review
world's readbacks, the motor hold's replay, `reader/` (save readers without Gradle), the hold gates' capture writer and the
stopped-partner replay.

Run a scratch test: copy it into `src/test/java/com/wormzjl/icheme/runtime/fluid/`, then
`./gradlew test --tests com.wormzjl.icheme.runtime.fluid.<Class> --max-workers=4`, read the `SCRATCH` lines (or the class's
own prefix) of `build/test-results/test/TEST-com.wormzjl.icheme.runtime.fluid.<Class>.xml`, and remove the copy.

## The review world's readbacks (batch `2026-11-27-port-lines-and-desalter-unit`)

Both load world run 2's saved world from `tmp/world-run-2/world/data` (the `data/` folder of the review world's save,
`runReviewWorldServer`); print `RB` (port lines) or `RC` (coolers) lines and assert nothing. Point the path at another save to read it.

- `RunTwoReadbackScratchTest.java`: the island from the charge pump's discharge to V-101's crude port, node by node (each
  pipe's flow and drop), and the column's saved table reference and tick.
- `RunTwoCoolersReadbackScratchTest.java`: the three pumparound coolers' utility sides, partners and heat stores, each
  tube side's enthalpy rise against its HEAT boundaries, with E-101's two sides and H-102's coils as controls.

Run as above: copy into `src/test/java/com/wormzjl/icheme/runtime/fluid/`, then
`./gradlew --offline --max-workers 4 test --tests com.wormzjl.icheme.runtime.fluid.RunTwoCoolersReadbackScratchTest`,
read the lines from `build/test-results/test/`, and remove the copy.

## A player's hold report (batch `2026-12-01-hold-report`)

`/icheme report` writes `icheme-reports/icheme-hold-report-<yyyyMMdd-HHmmss>.zip` in the game folder. Unzipped, its
`data/` folder is the readers' `data/` folder (the core record and the packs, self-contained, taken at the command), and
`report.txt` names the mod version, the Minecraft and NeoForge versions, the data packs, the fluid options (the time
factor and the wall budget among them) and the unsolvable island, which the replay needs.

## History

- 2026-11-17: `LoadHoldScratchTest`, the crude island's round-deadline hold (batch `2026-11-16-review-plant-sizing`).
- 2026-11-28: the two readbacks of world run 2's save (batch `2026-11-27-port-lines-and-desalter-unit`: the port lines'
  pressures, and the coolers' tube duties that led to F2).
- 2026-12-01: `reader/`, the readers without Gradle (batch `2026-12-01-fouling-step-cold-restart`: the owner's test
  world, read while its client ran).
- 2026-12-01: `MotorHoldScratchTest`, the motor hold's replay (same batch, `MOTOR_FEED_HOLD_REVIEW.md`).
- 2026-12-04: `OwnerHoldScratchTest`, the owner's held island replayed from a save copy (batch `2026-12-04-test-world-pump-control`).
- 2026-12-06: `HeldCaptureScratchTest`, the hold gates' capture writer, replacing `OwnerHoldScratchTest` (same batch, `HOLD_2056_REVIEW.md` section 10).
- 2026-12-06: `StoppedPartnerScratchTest` and `stall-report.patch`, island 1808 with its exchanger's partner side not moving (same batch, `STOPPED_PARTNER_REVIEW.md`).
- 2026-12-07: merge preparation: `LoadHoldScratchTest` removed as single-use (section "Removed"); `StoppedPartnerScratchTest` and `stall-report.patch` kept, as the writer of the tracked capture `run1-1808-stopped`.
- 2026-12-12: `HeldIdentityScratchTest`, the four captures at P0b's new data identity (batch `2026-12-12-pressure-limit-20-mpa`).

## The motor hold's replay (batch `2026-12-01-fouling-step-cold-restart`)

`MotorHoldScratchTest.java` loads a held save's data folder from `tmp/motor-hold/data`, reloads it as the server starts
(`EventPathWorld`, factor 4, separators and electric stores wired), runs ticks until island 1597 (`-Dmotorhold.island=<id>`
for another) dispatches, and prints that job's inputs (node states, pipe controls, port plans, reads), its outcome on the
real wall budget with the worker's time and the solver counters, and the job again with the desalter outlet's first credit
scaled (0.25 to 1.0, with its rate and bound) at two slices. `-Dmotorhold.caps=true` adds the job solved under
residual-evaluation caps with no clock, at its slice and at one tick. The `test` task passes no `-D` to its JVM: change the
two defaults in the copy. Prints, asserts nothing. Run as above.

## Readers without Gradle (batch `2026-12-01-fouling-step-cold-restart`)

`reader/`: four classes that decode a copied save's `data/` folder with plain `java` against a checkout's built classes
(`build/classes/java/main`, the dev run's classpath file), for when a dev client is running and no Gradle run is allowed.
They print and assert nothing. The time factor is 4 and the package `icheme:refinery`, as written in each class.

- `StartupReader <data> [island=<id> ...] [all] [pipes]`: the last save: every island's clock, status and shape, the
  column unit's stations, accounts and table ticks, the desalter unit, a held or named island node by node, and the unit
  headers of every pack file present.
- `OldPack <data> <pack> <online tick> [<island>=<committed> ...] [detail=<id> ...]`: an older pack still on disk, read
  with the last core's string table: its world facts and its awake islands (a certified island needs its index row and
  is skipped). The online tick and each island's committed tick are not in the pack: give them (the log's hold line has
  the committed tick).
- `Revs <data> <pack>@<tick> ...`: the registrations with a revision above 0 in each pack, the core's index rows and
  package table. A diff of two packs shows which devices an event edited.
- `Walls <data> <pack>@<tick> ...`: each heat side's wall facts (fouling, salt, coke) and the deposit level they give.

Run: `bash tools/load-hold/reader/run.sh <checkout with build/> tmp/<name>/reader <Class> tmp/<name>/data [args]`.
Copy the save's `data/` folder first: the game deletes a pack once two later saves no longer name it.

## Hold gate captures (batch `2026-12-04-test-world-pump-control`)

`HeldCaptureScratchTest.java` writes a hold gate's capture for `HeldIslandCapturesTest` (`src/test/resources/fluid/held/`,
its README) from a copy of a save's `data/` folder. A player's hold report, unzipped, is one.

For each case (name, folder, held island) it does the following. Prints, asserts nothing.

- Reloads the whole world as the server starts (one synchronous worker, factor 4) and runs it to the tick before the held
  island's retry.
- Keeps the held island, the islands that hold its exchangers' partner sides, and the cut desalter of any port node among
  them: the desalter's registration, its accounts and its live nozzle logs.
- Writes that with the save's codec to `tmp/hold-gates/fixtures/<name>/`, each pack gzipped.
- Runs the whole world through the retry, reloads the capture as the gate does and replays it.
- Prints both retries' port plans, exchanger reads, flows and outcomes, and `SAME <name> flows=true` when the flows agree.

To run it:

1. Copy the class into `src/test/java/com/wormzjl/icheme/runtime/fluid/`.
2. Edit `ALL` or the `capture.only` default. The `test` task passes no `-D`.
3. Run `./gradlew test --tests com.wormzjl.icheme.runtime.fluid.HeldCaptureScratchTest --max-workers=4`.
4. Read the `SCRATCH` lines in `build/test-results/test/`, then remove the copy.
5. Copy the folder to `src/test/resources/fluid/held/<name>/` and add a test to the gate.

Results: `HOLD_2056_REVIEW.md` section 10.

It replaced `OwnerHoldScratchTest.java`, the owner hold readback. That class reloaded a save, ran it to the held island's
retry and solved that job again with a 60 s limit, printing time and counters (`FEED_STOP_REVIEW.md` sections 8 to 10).
Restore it with `git show 2ef2f3778:tools/load-hold/OwnerHoldScratchTest.java`. The reload and the run to the retry moved
into the gate; the capture writer above prints the retry's outcome.

## A capture at a new data identity (batch `2026-12-12-pressure-limit-20-mpa`, P0b)

`HeldIdentityScratchTest.java` writes the four captures again when a record revision they name steps, and the data the
engine reads stays the same. A capture's held state exists only under the identity it was saved on, so a save cannot be
captured again on new data. The tool takes these steps:

- It swaps each listed token in the core record's strings and in the packs. The old and new tokens have the same length.
- It recomputes the island, topology and manifest digests with the codec's functions.
- It asserts that every changed pack byte is a token's last character and every changed core field is a swapped string or a
  digest.
- It asserts that the capture loads `EXACT` on today's catalog.
- It writes to `tmp/pressure-records/held-out/<name>/` and prints one `IDENTITY` line per capture.

Run it as a scratch test (above), then copy each folder over `src/test/resources/fluid/held/<name>/`. For another revision
step, edit `CUT`, `SULFIDE` and `swap`. Results: `PRESSURE_LIMIT_RECORDS_REVIEW.md`.

## A capture at a new state format (batch `2026-12-25-pressure-swing-adsorption`, W2)

`HeldFormatScratchTest.java` writes the four captures again when the state format steps and the step changes nothing a
capture holds (58 to 60: an adsorber set's cycle state; 60 to 61: a column table's amine service; 61 to 62: the storage tanks' units, and a unit's port nodes renumbered for sixteen slots, by the tool as commit `df5a04488` holds it; 62 to 63: the check valves' cycle states). It steps each unit's format number and `StateFormat`, recomputes
the digests and the manifest, and asserts that the capture loads `EXACT`. It writes to `tmp/held-format/<name>/`. Run it as
a scratch test (above), then copy each folder over `src/test/resources/fluid/held/<name>/`. For another step edit `FROM`;
a step that changes a captured unit's state needs the capture made again from its save.

## Removed

Removed 2026-12-06 in the merge preparation of batch `2026-12-04-test-world-pump-control` as single-use (its run done and
written up). Restore it with `git show 8338d8b1a:tools/load-hold/<file>`.

- `LoadHoldScratchTest.java`: the crude island's round-deadline hold (batch `2026-11-16-review-plant-sizing`, `LOAD_HOLD_REVIEW.md`);
  that hold no longer exists (budget miss A, `FEED_STOP_REVIEW.md`), and it decoded island 1402 at offsets of an old pack.
