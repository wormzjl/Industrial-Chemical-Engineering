# Control system performance review (brief 23)

Thread `control-perf` (Opus), branch `claude/control-perf-e9de6c`, 2026-12-03. Bench: `tools/control-bench/`
(server phases as the review GameTest `ControlServerBench`, client phases on the counting canvas `ControlBench`).
Every number is *measured* unless marked *read* (from the code) or *candidate* (not run). Allocation is the
ThreadMXBean bytes a call; CPU is thread CPU a call on a shared machine (two Gradle clients), so CPU is a guide and
allocation the measure. No timed pair has run (step 3) and no client run (step 4): see "Not measured yet".

Trees: *baseline* 2be1cbd3f (brief 20 merged, before any fix; no walls in the bench yet); *base* c13ed3c79 (the batch
branch with briefs 20 and 22, no fix; the bench with 8 walls); *final* b8ba4da57 (perfs 1 to 9 on the same batch
state); *+ perf 10* 0089bc78d.

## Summary

- Ten fixes, one commit each. Free (nothing the player sees, no saved byte, no status word changes): perfs 1 to 7 and
  10. Wire (a packet is not sent; nothing the player sees): perf 8 and perf 9. Reverted and re-applied: perf 9
  (2c2c69066, reverted at f4db639a4 while the wall's review fixes were held, re-applied on them at 768398ef1).
- Results stay exact (the `bits` phase: every status, write, plan, program cell and view sent over 20 cadences):
  - yard: equal before and after, once run-random ids, world positions, map print order and one controller whose
    status varies between two runs of the same tree are masked;
  - large: the box plans equal entry by entry; 31 to 37 of 180 controllers a cadence differ between LIMITED LOW and
    CONTROLLING while the plant still moves, falling to 7, 4 and 0 at cadences 17 to 19 (the end state is equal); the
    views sent differ only as perf 8 means (20 console views on the base, 1 on final);
  - pixels: no fix touches client code (*read*: perfs 1 to 10 change only server classes), so the render sheets are not
    compared.
- The biggest saving is on a large plant's open console page: 350 MB and 118 ms a cadence on the base, 120 MB and
  41 ms on final, and nothing sent while its view stands (it sent 1.18 MB a cadence).
- What is left is mostly not control code: 92.5 % of a settled yard cadence's allocation samples are in the fluid
  engine's presentation; on a large plant, a console page's full snapshot (7 MB of NBT) is built once a cadence for
  any open page.

## Yard (28 lines, 9 boxes, 9 consoles, 2 beacons, 8 walls of 4 by 2)

| Phase | Baseline kB | Base kB | Final kB | + perf 10 kB | Views sent a cadence, base → final |
|---|---|---|---|---|---|
| cadence-settled (nothing watched, readings constant) | 1789 | 1861 | 1627 | 1635 | — |
| cadence (readings moving) | 2008 | 2079 | 1693 | — | — |
| watched Tags page | 2570 | 2659 | 1978 | 1892 | 1 (5.9 kB) → 0 when unchanged |
| watched Flowsheet page | 2573 | 2662 | 1979 | 1893 | 1 (5.7 kB) → 0 |
| watched Trends page | 2577 | 2666 | 2035 | — | 1 (7.4 kB) → 1 (the plot moves) |
| watched Controller box page | 2591 | 2698 | 1996 | — | 1 (6.8 kB) → 0 |
| 8 watched walls | — | 7914 | 4392 | 3455 | 8 (4.1 kB) → 0 when unchanged |
| decide, one island / every island | 118 / 859 | 137 / 928 | 88 / 700 | — | — |
| edit: settings / program, to its answer | — | 2395 / 1872 | 1865 / 1637 | — | — |
| none (no panel, beacon or watcher) | 0 | 0 | 0 | — | — |

- Running yard, 2000 ticks with the engine running: a watched Tags page sent 20 views (118.1 kB) on the base and 1
  (5.9 kB) on final; 8 watched walls sent 160 views (81.5 kB) on the base and 8 (4.1 kB) on final (perf 9 in).
- Island plants, a watched Tags page a cadence: 10 islands 914 → 279 kB, 100 islands 8970 → 2054 kB (linear, about
  20 kB a host on final); the frozen window sends nothing on final.
- Memory: control facts 90 kB as NBT; a console's cached snapshot 6.7 kB; the trend store 146.7 kB; a wall's cached
  snapshot 7.0 kB and its view 670 B; a wall's picture on a client 0.50 MB (4 × 2 panels of 128 px, RGBA: the budget
  exactly).

## Large plant (440 lines, 240 valved, 180 boxes, 4 consoles, 20 beacons, 880 sensors)

| Phase | Base kB | Final kB | Base → final CPU ms a call (shared machine) |
|---|---|---|---|
| cadence-settled | 11 548 | 8 265 | 2.63 → 1.79 |
| cadence | 19 704 | 15 473 | 4.51 → 3.12 |
| watched Tags page | 349 871 | 119 535 | 117.8 → 41.0; views sent 1 (1183.9 kB) → 0 when unchanged |
| watched Flowsheet page | 350 019 | 119 549 | 109.3 → 40.6; views sent 1 (1194.8 kB) → 0 when unchanged |
| decide, one island / every island | 957 / 17 431 | 353 / 13 864 | 0.21 / 4.09 → 0.11 / 2.30 |
| none | 0 | 0 | 0.016 → 0.015 |

- Memory, equal on both trees: control facts 1.19 MB as NBT (1.98 MB as a copy in the heap); a console's cached
  snapshot 6.98 MB as NBT (21.2 MB in the heap); the trend store 180.5 kB (32 rings of 1440 floats).
- Perf 10 was measured on the yard only; the large plant's final numbers are perfs 1 to 9.

## Client draws (counting canvas, baseline code; no fix changed client code)

| Phase | Draw calls | Allocated a frame | Note |
|---|---|---|---|
| frame:tags (64 rows, 3 pages, readers named) | 7 | 111.9 kB | 12 % over the 100 kB budget: `Measure.wrap` |
| frame:trends (8 pens of 720 points) | — | 58.5 kB | the points decoded from the view tag each frame |
| wall:paint, 8 × 5 and 4 × 2, layouts A, B, C | about 400 (about 292 fill runs) | 340 to 350 kB | 0.11 to 0.16 ms, once a new view |

## What changed, fix by fix

Where a fix was not measured alone, its row says which fixes the before and after numbers cover together.

| Fix | Commit | What | Before → after (measured unless marked) |
|---|---|---|---|
| perf 1 | dd81187b4 | A cadence's reads share each island's presentation (one viewer a call) | island10, a watched page: 914 → 595 kB a cadence |
| perf 2 | 6336fbe43 | The instrument store indexes its sensors by host | with perfs 4 and 5: yard cadence-settled 1789 → 1618 kB |
| perf 3 | 74c499d4c | A column with no plan allocates nothing (`columnSetpoints`) | 0 B a call after (*read*: a map lookup and an empty result); before, one map a call |
| perf 4 | 6039a8986 | Ids sort by their bits, not their text | with perfs 2 and 5: 1789 → 1618 kB |
| perf 5 | ef2fc5fd2 | Facts' panels and ports copied once a change; the stopped set once a cadence | with perfs 2 and 4: 1789 → 1618 kB |
| perf 6 | c3c308986 | A console snapshot's picker bases (labels, choices) built once | yard, a watched page: 2570 → 2210 kB |
| perf 7 | 6a60c9bfb | A plant sheet's key presents each island once (`ControlService.owners`) | with perfs 8 and 9, base → final: a watched page 2659 → 1978 kB, 8 walls 7914 → 4392 kB |
| perf 8 | fd956b800 | A cadence's page view equal to the last one sent is not sent again (wire) | views sent 1 → 0 a cadence while unchanged; 2000 running ticks 20 views (118.1 kB) → 1 (5.9 kB); replays and the tutorial trigger kept |
| perf 9 | 768398ef1 | A wall's view equal to the one its watcher holds is not sent again; a new watcher and a client asking again still get it (wire) | 8 → 0 wall views a cadence while unchanged; 2000 running ticks 160 views (81.5 kB) → 8 (4.1 kB) |
| perf 10 | 0089bc78d | A plant sheet's key reads each island as stored, not presented | 8 walls 4392 → 3455 kB; a watched page 1979 → 1893 kB |

## Budgets (section 3.3 of the brief) against final

| Budget | Final | Met |
|---|---|---|
| none: 0 bytes | 0 B (yard and large) | yes |
| cadence-settled follows the boxes, not the sensors: within 20 % from 400 to 4000 unwatched sensors | not measured yet | — |
| cadence:yard, nothing watched: 0.5 ms, 100 kB | 1693 kB | no, by 17 times: 92.5 % of it is the engine's presentation under `readings`; the budget did not count it |
| cadence:large, nothing watched: 5 ms, 2 MB | 3.12 ms (shared), 15.5 MB | CPU yes; memory no, by 7.7 times, the same cause |
| one open page a cadence: 1 ms, 300 kB, 16 kB sent; nothing sent when unchanged | yard: +257 kB over settled, 0 B sent when unchanged, 5.9 kB when changed; large: +111 MB, 41 ms, 1.18 MB when changed | yard yes; large no (the full snapshot) |
| one wall watch: new data only when changed, 8 kB | 0 B unchanged, about 0.5 kB a view | yes |
| decide, one island: follows that island's boxes | yard 88 kB against 700 kB for all; large 353 kB against 13.9 MB | yes |
| a screen's frame: 400 draw calls, 100 kB | Tags 7 draw calls, 111.9 kB; Trends 58.5 kB | Tags no by 12 % |
| a wall's paint: on a new picture only, at most one each 5 s in a steady plant | once a new view (*read*, and perf 9 sends none while unchanged); an unacknowledged alarm's blink repaints each second | no while an alarm blinks (a visible proposal) |
| a wall's frame: 1 draw call, 0 bytes, no upload | not measurable headless | the client run |
| a wall's texture: cols × rows × 128² × 4 bytes | 0.50 MB for 4 × 2 | yes |

## What is left and why

- The engine's presentation: 92.5 % of a settled yard cadence's allocation samples (`IslandSets.presented`,
  `PipePresentation`, `ViewBuilder.view` under `ControlService.readings`); control's own sites are about 1 % each.
  The fluid engine's lane (section 5 of the brief rules it out here).
- A large plant's console snapshot: 6.98 MB of NBT built once a cadence while any page of that console is open; each
  page's view is cut from it (1.18 MB for Tags). It scales with every host the console can reach.
- A watched wall: about 228 kB a cadence after perf 10, mostly snapshot parts it never shows (the tag list and its
  labels, sensor locations, channels, handles, holders, readBy, stopped: JFR sample counts).

## Proposals (not built)

| Proposal | Kind | Numbers | Note |
|---|---|---|---|
| An engine presentation cache per island, keyed by the accepted snapshot | free | 92.5 % of a settled cadence's samples; the cadence budgets' gap | the fluid engine's lane |
| A console page's view from its page's part of the snapshot (the Tags rows of its page, the sheet for Flowsheet) | free | large: a page 119.5 MB a cadence, of which most is the full 7 MB snapshot (*candidate*) | a second builder to keep in step, as below |
| A wall's view from less than a full snapshot (sheet tiles, bubbles, tile words, alarms, its up to 8 rows) | free | *candidate*: about 70 % of 228 kB a wall a cadence | main thread: not built |
| A blink without a repaint (draw the off phase from the same picture) | visible | an unacknowledged alarm repaints a wall each second, against the budget's one paint each 5 s | the owner's choice |
| Cache `Measure.wrap` a frame | free | Tags page 111.9 kB a frame, 12 % over budget | client |
| Batch the wall paint's fills | free | about 292 of 400 draw calls a paint are fill runs | client; a paint is rare |
| `refreshColumnMembers` keyed by a revision | free | small | |

## The three wall findings, after the wall's review fixes (0c9ae1876)

| Finding | Now | Evidence |
|---|---|---|
| The first watcher of a wall gets no view until the next cadence | Gets the view of the station's last published snapshot at its watch; one read of the snapshot, nothing built | measured: `WallFeedTest.theFirstWatcherGetsTheViewOfTheStationsLastSnapshotAtOnce` (1 sent at the watch) |
| Each new texture target gets a new `ResourceLocation`, so a new memoized `RenderType` for ever | One fixed location an origin (`display_wall/x_y_z`), registered again on a new target; the memo grows by one per wall origin a client meets, not per repaint or resize | read: `DisplayWallTextures.Entry` |
| A client can ask for one wall's full view every tick | At most one view a wall a player a cadence: watching and dropping every tick for 5 ticks sends 1 view and reads the snapshot once; a client asks again only after 40 ticks with no view | measured: `WallFeedTest.aPlayerGetsAWallsViewAtMostOnceACadence`, `anEqualViewIsNotSentAgainButANewWatcherAndAClientAskingAgainGetIt`; read: `DisplayWallClient.ASK_AGAIN` |

## Not measured yet, and why

- Timed pairs (step 3): they need the machine alone; the main thread gives the window after the wall thread's cable
  fix. Every CPU time above is from a shared machine.
- The client run (step 4: GPU frame time, a wall's frame, the first screenshots): it needs the test world's yard with
  its cables (examples 4 and 5 stopped on a cable route in the first yard run) and the machine alone.
- The wall phases on the real yard: they need the yard's cables; the bench's 8 walls stand in for them.
- The scaling budget (400 to 4000 unwatched sensors) and the console pages not yet on the canvas (Loops, Alarms,
  Flowsheet, Equipment, Wall, a box's Control and Program pages): headless; to run next.

## Tests

- Each fix's `select` picks ran and passed. Perf 10: 43 classes, 323 tests; 181 classes that `select` picks only
  through `FluidWorldAuthority`'s class file are left to the final lane (main thread's rule, as for perf 1). Perfs 1
  to 9: 126 classes that load `FluidWorldAuthority` and no control class are left to the lane (125 test, 1
  holdGates). Perf 9 again: `WallFeedTest`'s 7 cases pass (16 classes picked).
