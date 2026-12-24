# column-soak

Stability soak of the default column test world (owner, 2026-11-18: "do a stability test on your side and see if
anything's drifting abnormally"). Not a gate; never committed under `src/`.

- `ColumnSoakReviewWorld.java`: a review GameTest (`icheme_review`, batch `review-column-soak`). It builds and starts the
  plant as `ColumnTestWorldReviewWorld` does (its sets written once; it comes up by itself), then runs it unpaced for 24 000 ticks
  (20 minutes of game time), held to 20 ticks a second of wall time. Every 100 ticks it writes each island's status, clock and solver counters to
  `soak-islands.csv`, and each non-pipe device's status, pressure, temperature, mass, flow, level and heat to
  `soak-devices.csv`, both in the game directory (`run/review-world/`). It only reads.
  - It builds the plant with the test world's own build (`testworld/ColumnTestWorld.build`), so it soaks whatever that
    build places. The control examples' yard is built beside it after the plant, as the preset builds it, by
    `testworld/ControlYard.build`.
  - `soak-control.csv`, every 100 ticks: each controller (a panel with settings, not a wall): name, status word, sensor
    tag and reading, availability, its level decision and its box's last write; then every sensor's reading by tag.
  - First hold: the first island whose status starts with `HELD` is written to `first-hold.txt` (tick, island, hold
    text), and its hold report (`/icheme report`'s content) to `soak-hold-<tick>/`, both in the `out` folder.
  - A start that stops logs the drive units (`column_soak stopped`: each shaft unit, its block, block entity and data
    port) and fails the run, unless `continueStopped=true`.
  - The vacuum unit east of the crude unit is built with it and started after it, as the preset does; its column's phase
    is in `soak-vacuum.csv`. Every run before 2026-12-23's engine rest rhythm batch soaked the crude unit and the yard alone.
  - Settings, optional, in `run/review-world/column-soak.properties`: `ticks` (length, default 24 000), `out` (the hold
    folder, default the game directory), `continueStopped` (default `false`), `vacuum` (default `true`), `clock` (default
    `true`; `false`: a tick waits for the solves instead of the clock, so 12 000 ticks take one to three minutes; processor
    samples of two such runs compare, wall times do not).
  - Not proven yet: the hold capture runs only when a hold occurs, and none has occurred in a run of this version.
    `soak-control.csv`'s rows are proven by the control batch's long run (72 000 ticks, 17 panels: the yard's 8
    controllers and 9 stations).
- `drift.py <dir> [window]`: fits a line per device and quantity over the last part of the soak (default the second
  half) and lists those beyond the bands: temperature 0.5 K/min, pressure 1 kPa/min and 1 %/min, mass, flow and heat
  1 %/min, level 1 cm/min, scatter 5 %. Per island: statuses, held samples, commit lag, rejected substeps.

- `ColumnTestWorldReviewWorld.java`: the column test world's preset path without a client (batch
  `review-column-test-world`, moved out of `src/fluidGameTest` on 2026-12-06). It loads the preset, builds the plant through
  `ColumnTestWorld.build`, waits until the plant is up by its own controls, then reviews 1 600 ticks: the charge and wash pumps
  hold their discharge targets, the desalter takes its wash water and the column's feed still carries the charge. It logs
  `review_operation` lines. Run it the same way as the soak, with `-PreviewBatch=review-column-test-world` and its own
  file copied in and removed after.

Run (no dev client open; one Gradle lane):

```
cp tools/column-soak/ColumnSoakReviewWorld.java src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/
./gradlew runReviewWorldServer -PreviewBatch=review-column-soak --max-workers=4
python -I tools/column-soak/drift.py run/review-world
rm src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/ColumnSoakReviewWorld.java
```

## Profile

CPU, garbage and live heap of the running plant, before and after a change (batch `2026-12-23-codebase-optimization`). Copy
the soak in as above, then run it in a folder of its own and take the class histogram while it runs (a full collection):

```
./gradlew runReviewWorldServer -I tools/column-soak/profile.gradle -PbenchDir=tmp/bench/before -PbenchTicks=6000 -PreviewBatch=review-column-soak --max-workers=4 > tmp/bench/before.log
bash tools/column-soak/histogram.sh tmp/bench/before 5000
java -Dfrom=<epoch ms> -Dto=<epoch ms> tools/column-soak/JfrInclusive.java tmp/bench/before/soak.jfr 30
python -I tools/column-soak/compare.py tmp/bench/before tmp/bench/after tmp/bench/again
```

`from` is the log's "column_soak started", `to` 300 s later. `-Dunder=Class.method` keeps the stacks that hold a method.

## The reaction test world

`ReactionSoakReviewWorld.java` (batch `review-reaction-soak`) soaks the units of the reaction test world, built and set as the world does, from when each has reached its marks by itself. It uses the column soak's sampler: copy both files in,
and remove both after. `-PbenchUnits=U-300,U-400` runs those units alone; without it all three.

```
cp tools/column-soak/ColumnSoakReviewWorld.java tools/column-soak/ReactionSoakReviewWorld.java src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/
./gradlew runReviewWorldServer -I tools/column-soak/profile.gradle -PbenchDir=tmp/bench/u300 -PbenchTicks=12000 -PbenchClock=false -PbenchUnits=U-300 -PreviewBatch=review-reaction-soak --max-workers=4 > tmp/bench/u300.log
```

`soak-islands.csv` ends with `awake_for`: why the network was not at rest when it was last compared (`certificationRefusal`). `python -I tools/column-soak/awake.py <dir>...` prints each network's share at
rest per 12,000 ticks and its three commonest reasons.

`soak-cost.csv` has each network's solves, replays and processor time over the soak. `soak-beat.csv` has how long the server thread is in the tick's listeners, the mod's engine among them, by the tick's place in
the units' cycle of 100 ticks: run it with the clock (`-PbenchClock=true`), so that the solves come back as they do in play.

## Unloaded plant review

The unloaded save review uses a fresh, disposable game directory. Put a copy of the two-heater save in its `world/` subdirectory and run the command below from the worktree. The review prepares spawn outside the plant, checks both creative sources, the heater nodes and the column shell every tick, changes the column condenser set point by 0.01 K, and checks for an accepted table and actual FE receipts during 6,000 ticks.

```powershell
.\gradlew.bat runReviewWorldServer -I tools/column-soak/unloaded-save.gradle -PunloadedSaveDir=tmp/unloaded-chunks/review -PreviewBatch=unloaded-save --max-workers=4
```

Use a separate empty game directory and `-PreviewBatch=unloaded-fixtures` for the targeted power, still, alarm and blast GameTests. The fixture batch also accepts a single case such as `unloaded-still`.

The five follow-up fixes have an isolated review group, `-PreviewBatch=chunk-dependencies`. Individual selectors are `chunk-exchanger`, `chunk-binding`, `chunk-dcs`, `chunk-water`, `chunk-blast-loaded` and `chunk-blast-mixed`. Use `-PreviewBatch=exchanger-restart-prepare` in a fresh disposable game directory, then `-PreviewBatch=exchanger-restart-verify` in the same directory, to exercise startup before an exchanger is visited, a saved pool with a stale intake switch and the saved blast cleanup of a sleeping tank.

## History

- 2026-11-18: written for the owner's stability question after a hold in the test world.
- 2026-11-18: feed batch `review-column-soak-feed` (column phase and conditions in `soak-column.csv`, ends 10 s after the first TRIP): the feed stop is a CLOSURE trip while the heater still warms up; fixed-MW pumparound specs have no solution for the cooler feed.
- 2026-11-18: burner batch `review-column-soak-burners` (`soak-burners.csv`: burners, radiant coils, fuel valves): the burners fire what the coils ask (firing 1, fuel 98-101 % of asked, 74 % of full fire); the cold feed is the coils' holdup warming after a cold start.
- 2026-11-18: save batch `review-column-soak-save` (6 000 ticks, nothing built): soaks the world in `run/review-world/world`, a copy of a client's save (`run/saves/<name>`, copied fresh before each run, since the run saves over it). The columns are found by their members' status, and every chunk with a device (plus one around) is force-loaded, as a player standing at the plant would. The owner's save without forced chunks: the creative power sources did not tick, so `NO POWER` at tick 2000 (batch `2026-11-18-unloaded-chunks`).
- 2026-12-03: control system batch, long run (72 000 ticks with the yard, no hold; `documentation/2026-12-01-control-system/LONG_RUN_REVIEW.md`).
- 2026-12-03: control system batch, brief 24: length setting, `soak-control.csv`, first-hold capture, stopped-start diagnostics and `continueStopped`. Proof run (2400 ticks, `continueStopped`, the batch branch at c13ed3c79 with this thread's perfs 1 to 10): all six files written, 336 island rows all STEADY, no hold; `soak-control.csv` header only (no controllers in the test world yet). The start stops at DRIVE: two charge-pump motors register at an origin cell that is air, so their data ports never bind (sent to the main thread).
- 2026-12-23: codebase optimization batch: `profile.gradle`, `JfrInclusive.java`, `histogram.sh` and `compare.py` (section "Profile").
- 2026-12-23: engine rest rhythm batch: the vacuum unit, `soak-vacuum.csv`, the settings `vacuum` and `clock` (`-PbenchClock=false` with `profile.gradle`).
- 2026-12-24: test world hydroprocessing batch: `ReactionSoakReviewWorld.java` and the setting `units` (`-PbenchUnits`); the column `awake_for` of `soak-islands.csv` and `awake.py`; `soak-cost.csv` and `soak-beat.csv`.
