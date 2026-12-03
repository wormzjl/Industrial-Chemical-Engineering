# Control system performance review (brief 23)

Thread `control-perf` (Opus), branch `claude/control-perf-e9de6c`, 2026-12-03. Bench: `tools/control-bench/`
(server phases as the review GameTest `ControlServerBench`, client phases on the counting canvas). Every number is
*measured* unless marked *read* (from the code) or *candidate* (not run). Allocation is the ThreadMXBean bytes a call;
CPU is thread CPU a call; the machine was shared (two Gradle clients), so CPU is a guide and allocation the measure.
No timed pair has run (step 3 waits for the main thread), and no client run (step 4).

## Summary

- Ten fixes, one commit each (perf 1 to 10; perf 9 reverted at f4db639a4 while the wall's review fixes were held,
  re-applied on them at 768398ef1). All are free (no visible change) except perf 8 and perf 9 (wire: a view equal to
  the last one sent is not sent again). The structural bits (`bits` phase: statuses, plans, program cells, every view
  sent) are equal before and after on the yard, once run-random ids, world positions, map print order and one
  controller whose status varies between runs of the same tree are masked. On the large plant the box plans are equal
  entry by entry; 31 to 37 of 180 controllers a cadence differ between LIMITED LOW and CONTROLLING while the plant
  still moves (the engine runs through the 20 cadences), falling to 7, 4 and 0 at cadences 17 to 19: the end state is
  equal. The views sent differ only as perf 8 means: 20 console views on the base, 1 on final.
- Yard (28 lines, 9 boxes, 9 consoles, 8 walls), base 2be1cbd3f → final b8ba4da57 (perfs 1 to 9) and perf 10:

| Phase (yard, walls=8) | Base kB | Final kB | Final + perf 10 kB | Views sent a cadence, base → final |
|---|---|---|---|---|
| cadence-settled | 1861 | 1627 | 1635 | — |
| cadence | 2079 | 1693 | — | — |
| watched page (tags; flowsheet, trends, box alike) | 2659 | 1978 | 1892 | 1 → 0 when unchanged |
| watched walls (8 walls) | 7914 | 4392 | 3455 | 8 → 0 when unchanged |
| decide-one / decide-all | 137 / 928 | 88 / 700 | — | — |
| edit-settings / edit-program | 2395 / 1872 | 1865 / 1637 | — | — |
| none (no control work) | 0 | 0 | — | — |

- Running yard, 2000 ticks with the engine running: a watched Tags page sent 20 views (118.1 kB) on the base and 1
  view (5.9 kB) on final; 8 watched walls sent 160 views (81.5 kB) on the base and 8 (4.1 kB) on final (perf 9 in).
- Island plants, watched Tags page a cadence: 10 islands 914 → 279 kB, 100 islands 8970 → 2054 kB (linear, about
  20 kB a host); the frozen window sends nothing on final.
- Large plant (440 lines, 180 boxes, 4 consoles, 880 sensors), base: a watched console page 349.9 MB and 118 ms a
  cadence, its cached snapshot 6.98 MB of NBT, each view sent 1.18 MB. Final (perfs 1 to 9):

| Phase (large) | Base kB | Final kB | Base → final CPU ms a call (shared machine) |
|---|---|---|---|
| cadence-settled | 11 548 | 8 265 | 2.63 → 1.79 |
| cadence | 19 704 | 15 473 | 4.51 → 3.12 |
| watched Tags page | 349 871 | 119 535 | 117.8 → 41.0; views sent 1 (1183.9 kB) → 0 when unchanged |
| watched Flowsheet page | 350 019 | 119 549 | 109.3 → 40.6; views sent 1 (1194.8 kB) → 0 when unchanged |
| decide-one / decide-all | 957 / 17 431 | 353 / 13 864 | 0.21 / 4.09 → 0.11 / 2.30 |
| none | 0 | 0 | 0.016 → 0.015 |

- Large plant memory, equal on both: control facts 1.19 MB as NBT (1.98 MB as a copy in the heap), a console's cached
  snapshot 6.98 MB as NBT (21.2 MB in the heap), the trend store 180.5 kB.
- Memory (yard): control facts 90 kB as NBT; a console's cached snapshot 6.7 kB; the trend store 146.7 kB; a wall's
  cached snapshot 7.0 kB and its view 670 B; a wall's picture on a client 0.50 MB (4 × 2 panels of 128 px, RGBA).
- Client draws: the Tags page 7 draw calls and 111.9 kB a frame (12 % over the 100 kB budget: `Measure.wrap`); the
  Trends page 58.5 kB; a wall's paint (8 × 5 and 4 × 2, layouts A, B, C) about 400 draw calls (about 292 fill runs),
  340 to 350 kB, 0.11 to 0.16 ms, once a new view.

## What changed

| Fix | Commit | What | Effect (measured) |
|---|---|---|---|
| perf 1 | dd81187b4 | A cadence's reads share each island's presentation (one viewer a call) | island10 watched 914 → 595 kB |
| perf 2 | 6336fbe43 | The instrument store indexes its sensors by host | part of the yard's 1789 → 1618 kB |
| perf 3 | 74c499d4c | A column with no plan allocates nothing (`columnSetpoints`) | 0 B by construction (read) |
| perf 4 | 6039a8986 | Ids sort by their bits, not their text | part of 1789 → 1618 kB |
| perf 5 | ef2fc5fd2 | Facts' panels and ports copied once a change; the stopped set once a cadence | part of 1789 → 1618 kB |
| perf 6 | c3c308986 | A console snapshot's picker bases (labels, choices) built once | watched 2570 → 2210 kB |
| perf 7 | 6a60c9bfb | A plant sheet's key presents each island once (`ControlService.owners`) | watched pages and walls |
| perf 8 | fd956b800 | A cadence's page view equal to the last sent is not sent again (wire) | 1 → 0 views; replays and the tutorial trigger kept |
| perf 9 | 768398ef1 (first 2c2c69066, reverted) | A wall's view equal to the one its watcher holds is not sent again; a new watcher and a client asking again still get it (wire) | 8 → 0 wall views |
| perf 10 | 0089bc78d | A plant sheet's key reads each island as stored, not presented | walls 4392 → 3455 kB, a page 1979 → 1893 kB |

## What is left

- 92.5 % of a settled yard cadence's allocation samples are in the fluid engine (`IslandSets.presented`,
  `PipePresentation`, `ViewBuilder.view` under `ControlService.readings`); control's own sites are about 1 % each.
- A watched wall costs about 228 kB a cadence after perf 10 (0.36 MB/s for eight), mostly snapshot parts it never
  shows: the tag list and its labels, sensor locations, channels, handles, holders, readBy, stopped (JFR sample counts).

## Proposals (not built)

| Proposal | Kind | Numbers | Note |
|---|---|---|---|
| An engine presentation cache per island, keyed by the accepted snapshot | free | 92.5 % of the settled cadence's samples | the fluid engine's lane, out of scope |
| A wall's view from less than a full snapshot (sheet tiles, bubbles, tile words, alarms, its up to 8 rows) | free | candidate: about 70 % of 228 kB a wall | main thread: not built, a second builder to keep in step |
| A blink without a repaint (draw the off phase from the same picture) | visible | an unacknowledged alarm repaints a wall each second, against at most one paint each 5 s | owner's choice |
| `refreshColumnMembers` keyed by a revision | free | small | |
| Batch the wall paint's fills | free | about 292 of 400 draw calls are fill runs | |
| Cache `Measure.wrap` per frame | free | Tags page 111.9 kB a frame, 12 % over budget | |

## Not proven

- No timed pair and no client run yet (steps 3 and 4 wait for the main thread and the yard).
- Perf 10's picks ran (43 classes, 323 tests, all pass); 181 classes that `select` picks only through
  `FluidWorldAuthority`'s class file are left to the final lane (main thread's rule, as for perf 1).
- Not run for perfs 1 to 9: the classes that load `FluidWorldAuthority` and no control class: 126 (125 test, 1 holdGates).
- Perf 9 again (768398ef1): `WallFeedTest`'s 7 cases pass (16 classes picked); the classes that load
  `ControlPublication` only through `FluidWorldAuthority` are left to the final lane.
- The large plant's final numbers are perfs 1 to 9 (b8ba4da57); perf 10 was measured on the yard only.

## The three wall findings, after the wall's review fixes (0c9ae1876)

| Finding | Now | Evidence |
|---|---|---|
| The first watcher of a wall gets no view until the next cadence | Gets the view of the station's last published snapshot at its watch; one read of the snapshot, nothing built | measured: `WallFeedTest.theFirstWatcherGetsTheViewOfTheStationsLastSnapshotAtOnce` (1 sent at the watch) |
| Each new texture target gets a new `ResourceLocation`, so a new memoized `RenderType` for ever | One fixed location an origin (`display_wall/x_y_z`), registered again on a new target; the memo grows by one per wall origin a client meets, not per repaint or resize | read: `DisplayWallTextures.Entry` |
| A client can ask for one wall's full view every tick | At most one view a wall a player a cadence: watching and dropping every tick for 5 ticks sends 1 view and reads the snapshot once; a client asks again only after 40 ticks with no view | measured: `WallFeedTest.aPlayerGetsAWallsViewAtMostOnceACadence`, `anEqualViewIsNotSentAgainButANewWatcherAndAClientAskingAgainGetIt`; read: `DisplayWallClient.ASK_AGAIN` |
