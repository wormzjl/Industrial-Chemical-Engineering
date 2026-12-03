# Control system performance review (brief 23)

Thread `control-perf` (Opus), branch `claude/control-perf-e9de6c`, 2026-12-03. Bench: `tools/control-bench/`
(server phases as the review GameTest `ControlServerBench`, client phases on the counting canvas `ControlBench`).
Every number is *measured* unless marked *read* (from the code) or *candidate* (not run). Allocation is the
ThreadMXBean bytes a call; CPU is thread CPU a call on a shared machine (two Gradle clients), so CPU is a guide and
allocation the measure. The timed pairs (step 3) ran with the machine alone: see "Timed pairs"; no client run (step 4):
see "Not measured yet".

Trees: *baseline* 2be1cbd3f (brief 20 merged, before any fix; no walls in the bench yet); *base* c13ed3c79 (the batch
branch with briefs 20 and 22, no fix; the bench with 8 walls); *final* b8ba4da57 (perfs 1 to 9 on the same batch
state); *+ perf 10* 0089bc78d.

## Summary

- Ten fixes, one commit each. Free (nothing the player sees, no saved byte, no status word changes): perfs 1 to 7 and
  10. Wire (a packet is not sent; nothing the player sees): perf 8 and perf 9. Reverted and re-applied: perf 9
  (2c2c69066, reverted at f4db639a4 while the wall's review fixes were held, re-applied on them at 768398ef1).
- Results (the `bits` phase: every status, write, plan, program cell and view sent over 20 cadences):
  - yard: equal before and after, once run-random ids, world positions, map print order and one controller whose
    status varies between two runs of the same tree are masked;
  - large: the bench is not run-to-run exact, so `bits` cannot show the large plant exact. Two runs of the final tree
    differ by 25 to 30 of 180 statuses a cadence (LIMITED LOW against CONTROLLING), falling to 16, 2 and 0 at cadences 17
    to 19, and by 1910 other lines; base against final differs by 31 to 37 statuses (7, 4, 0 at cadences 17 to 19) and
    1935 other lines, about as much (measured). What varies: each run starts its window at another online tick (3219,
    3221, 3235: the chunked build takes a run-dependent number of ticks, measured), so the plant is at another point of
    its settling; and the engine may settle differently on worker threads (*candidate*, not checked). The differences
    are not a one-cadence shift: at most 3 of about 30 statuses equal the other run's next or last cadence before
    cadence 16 (measured). The views sent differ as perf 8 means (20 console views on the base, 1 on final). The
    exactness of perfs 1 to 10 on the large plant rests on the yard's `bits`, the unit tests and the reading of each
    fix, not on this phase;
  - pixels: no fix touches client code (*read*: perfs 1 to 10 change only server classes), so the render sheets are not
    compared.
- The biggest saving is on a large plant's open console page: 350 MB and 118 ms a cadence on the base, 120 MB and
  41 ms on final (timed alone: 104 and 35 ms), and nothing sent while its view stands (it sent 1.18 MB a cadence).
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

- After the lane fixes (1dde7d3ee, counters only, one run, same phases and windows as perf 10): cadence-settled 1635 →
  1629 kB, watched Tags page 1892 → 1899 kB, watched Flowsheet page 1893 → 1901 kB, 8 watched walls 3455 → 3508 kB
  (6.6 kB a wall a cadence more); views sent unchanged (0 when unchanged). The settled phase's −6 kB is the run-to-run
  spread, so the pages' +7 to +8 kB lie inside it; the walls' +53 kB lies above it. The tree holds 80 commits since
  perf 10 (0089bc78d): the plant sheet's ends at pump and valve nodes (2026af811) and its in-line roles (1dde7d3ee),
  the in-line movers in a row's outputs (c1aecd2c6), the examples' resize (21b04a2ce) and the station's port fix
  (7c6fceb10) among them; this run does not split the walls' +53 kB among them.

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
| frame:flowsheet, 944 × 524 (sheet 20's crude unit) | 93 (13 fill runs, 12 text runs, 68 sprites) | 29.0 kB | 0.027 ms; the shown map built again each frame |
| frame:flowsheet, 464 × 254 | 77 (6 fill runs, 3 text runs, 68 sprites) | 21.5 kB | 0.015 ms |
| frame:program-cascade (a box's Program page, cascade template) | 6 | 9.5 kB | 0.008 ms; the diagram built once |
| frame:program-full (every block kind) | 5 | 13.6 kB | 0.015 ms |
| frame:control (a box's Control page, simple loop, 246 × 254) | 6 | 46.5 kB | 0.014 ms |

The Alarms, Equipment and Wall pages have no sheet builder and are not on the canvas; they draw rows with the same kit
as the Tags page, the heaviest row page measured (*candidate*: at or under Tags' 111.9 kB a frame). The Loops page is
gone (brief 13). Every client time is from a shared machine.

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

The main thread's budgets stand as written; the last column is a proposed correction, not a replacement. Where a budget
is exceeded, "Made of" says what the excess is.

| Budget (main thread) | Final | Met | Made of | Proposed budget |
|---|---|---|---|---|
| none: 0 bytes | 0 B (yard and large) | yes | — | as written |
| cadence-settled follows the boxes, not the sensors: within 20 % from 400 to 4000 unwatched sensors | large, +perf 10: 7559 kB, 1.56 ms at 880 sensors (400 free); 6002 kB, 2.05 ms at 4480 (4000 free) | memory yes: it does not grow (−21 %, 1 point past the band, downward); CPU no: +31 % shared, +51 % alone (timed pair: 1.10 → 1.65 ms) | a cadence reads only the hosts of its due boxes, watched views, alarms and plots, no free sensor's (*read*: `ControlService.readings`), but it walks every sensor's entry without reading it (`readings`, `ControlDue.atCadence`, `alarms.run`): a *candidate* for part of the CPU rise; the memory drop is a *candidate* of run to run settling (the engine settles a little differently each run); the 4000 run's heap was 7 to 11 GB against 2 to 3 GB | as written |
| cadence:yard, nothing watched: 0.5 ms, 100 kB | 0.25 ms (shared), 1635 kB (+ perf 10) | CPU yes; memory no, by 16 times | the engine's presentation under `ControlService.readings` (`IslandSets.presented`, `PipePresentation`, `ViewBuilder.view`): 92.5 % of the allocation samples, which the budget did not count; control's own sites about 1 % each | 0.5 ms and 100 kB for control's own work, plus the engine's presentation of the hosts read, budgeted in the engine's lane (today about 1.5 MB on the yard) |
| cadence:large, nothing watched: 5 ms, 2 MB | 3.12 ms (shared), 15.5 MB | CPU yes; memory no, by 7.7 times | the same: the engine's presentation of the hosts the due boxes, beacons and plots read | 5 ms and 2 MB for control's own work, plus the engine's presentation (today about 13 MB) |
| one open page a cadence: 1 ms, 300 kB, 16 kB sent; nothing sent when unchanged | yard: +0.11 ms, +257 kB, 0 B sent unchanged, 5.9 kB changed; large: +39 ms, +111 MB, 0 B unchanged, 1.18 MB changed | yard yes; large no | the console's full snapshot (6.98 MB of NBT, every host the console reaches) built once a cadence for any open page, and the page's view cut from it | as written; on a large plant only once a view is built from its page's part (the first proposal) |
| one wall watch: new data only when changed, 8 kB | 0 B unchanged, about 0.5 kB a view | yes | — | as written |
| decide, one island: follows that island's boxes | yard 88 kB against 700 kB for all; large 353 kB against 13.9 MB | yes | — | as written |
| a screen's frame: 400 draw calls, 100 kB | Tags 7 draw calls, 111.9 kB; Trends 58.5 kB; Flowsheet 93 draw calls, 29.0 kB; Program 6, 9.5 to 13.6 kB; Control 6, 46.5 kB | Tags no, by 12 %; the others yes | `Measure.wrap` of the rows' texts, every frame | as written |
| a wall's paint: on a new picture only, at most one each 5 s in a steady plant | once a new view (*read*; perf 9 sends none while unchanged); an unacknowledged alarm's blink repaints each second | no while an alarm blinks | the blink's off phase is a new picture | as written (the blink proposal meets it) |
| a wall's frame: 1 draw call, 0 bytes, no upload | not measurable headless | the client run | — | as written |
| a wall's texture: cols × rows × 128² × 4 bytes | 0.50 MB for 4 × 2 | yes | — | as written |

## Timed pairs (machine alone, 2026-12-03, 18:24 to 19:01)

Base c13ed3c79 (control-perf-bench-scratch) against final 99e456e71 (this branch's head, its source equal to the batch head
0493a22a3, control-perf-after-scratch); one pair a claim, each phase 60 s warm-up and 60 s measurement, every run in a fresh
world. No other Gradle run: the machine's Gradle client count, sampled every 5 s over the whole chain (431 samples), was
never above 1 (the bench's own client), so no phase was void. Wall ms is the mean a call; CPU, thread CPU a call.

| Claim (shared machine) | Base ms | Final ms | Change | Base → final kB | Holds |
|---|---|---|---|---|---|
| large, watched Tags page: 118 → 41 ms | 103.7 | 35.4 | −66 % | 356 369 → 113 765 | yes; alone 104 → 35 ms |
| large, cadence (readings moving): 4.5 → 3.1 ms | 4.16 | 2.52 | −39 % | 19 730 → 15 110 | yes; alone 4.2 → 2.5 ms |
| large, cadence-settled: 2.6 → 1.8 ms | 1.36 | 1.19 | −12 % | 5 744 → 6 285 | CPU a little; allocation not in this pair (below) |
| large, decide every island: 4.1 → 2.3 ms | 3.75 | 2.15 | −43 % | 17 416 → 13 523 | yes; one island 0.20 → 0.11 ms (956 → 353 kB) |
| yard, 8 watched walls (shared: final 1.12 ms) | 1.29 | 0.78 | −39 % | 7 879 → 3 524 | yes |

| Scaling budget, final tree, cadence-settled | 400 free sensors (880) | 4000 free sensors (4480) | Change | Within 20 % |
|---|---|---|---|---|
| CPU ms a call | 1.10 | 1.65 | +51 % | no |
| kB a call | 5 825 | 5 206 | −11 % | yes |

- The large plant's settled cadence is not run-to-run exact (see the Summary's `bits`): the base's settled allocation
  was 11 548 kB in its first run and 5 744 kB in this one, the final's 8 265 kB and 6 285 kB; each run starts its window
  at another online tick (3313 and 3476 here). So the settled phase's −12 % CPU and +9 % allocation in this pair lie
  inside the plant's spread; the claim 2.6 → 1.8 ms is not confirmed alone. The other four claims' changes are far
  larger than that spread.
- The scaling budget is not met on CPU: 4000 free sensors cost 0.55 ms a cadence more than 400, about 0.15 µs a free
  sensor. *Candidate*, as read before: a cadence walks every sensor's entry without reading it (`readings`,
  `ControlDue.atCadence`, `alarms.run`). Not built (documents only); a proposal below.
- The bench's `decide-none` warm-up count prints negative (an int overflow of a counter of the bench, 2.4 million calls
  a second); its measured count and times are right.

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
| A view assembled only from the parts its watcher shows: a console page from its page's part of the snapshot (the Tags rows of its page, the sheet for Flowsheet), a wall from its sheet tiles, bubbles, tile words, alarms and up to 8 rows | free | Large plant: an open page +111 MB and +39 ms a cadence over a settled one (the full 7 MB snapshot); Yard, the realistic plant: an open page +257 kB and +0.11 ms, a watched wall about 228 kB and 0.11 ms a cadence (8 walls +1.8 MB, +0.87 ms). *Candidate*: about 70 % of a wall's 228 kB, most of a large page's 111 MB | main thread: not in this batch; it changes how `ControlPublication` builds for every consumer: its own brief and review after the merge |
| An engine presentation cache per island, keyed by the accepted snapshot | free | 92.5 % of a settled cadence's samples; the cadence budgets' gap | the fluid engine's lane |
| A blink without a repaint (draw the off phase from the same picture) | visible | an unacknowledged alarm repaints a wall each second, against the budget's one paint each 5 s | the owner's choice |
| Cache `Measure.wrap` a frame | free | Tags page 111.9 kB a frame, 12 % over budget | client |
| Batch the wall paint's fills | free | about 292 of 400 draw calls a paint are fill runs | client; a paint is rare |
| `refreshColumnMembers` keyed by a revision | free | small | |
| A cadence's sensor walks over the due and alarmed sensors only, not every entry | free | the scaling budget: +0.55 ms a cadence at 4000 free sensors, alone (+51 %) | *candidate*: the walk is the read cause, not measured apart |

## The three wall findings, after the wall's review fixes (0c9ae1876)

| Finding | Now | Evidence |
|---|---|---|
| The first watcher of a wall gets no view until the next cadence | Gets the view of the station's last published snapshot at its watch; one read of the snapshot, nothing built | measured: `WallFeedTest.theFirstWatcherGetsTheViewOfTheStationsLastSnapshotAtOnce` (1 sent at the watch) |
| Each new texture target gets a new `ResourceLocation`, so a new memoized `RenderType` for ever | One fixed location an origin (`display_wall/x_y_z`), registered again on a new target; the memo grows by one per wall origin a client meets, not per repaint or resize | read: `DisplayWallTextures.Entry` |
| A client can ask for one wall's full view every tick | At most one view a wall a player a cadence: watching and dropping every tick for 5 ticks sends 1 view and reads the snapshot once; a client asks again only after 40 ticks with no view | measured: `WallFeedTest.aPlayerGetsAWallsViewAtMostOnceACadence`, `anEqualViewIsNotSentAgainButANewWatcherAndAClientAskingAgainGetIt`; read: `DisplayWallClient.ASK_AGAIN` |

## Not measured yet, and why

- The client run (step 4: GPU frame time, a wall's frame, the first screenshots): it needs the test world's yard with
  its cables (examples 4 and 5 stopped on a cable route in the first yard run) and the machine alone.
- The wall phases on the real yard: they need the yard's cables; the bench's 8 walls stand in for them.
- The Alarms, Equipment and Wall pages' frames: no sheet builder puts them on the counting canvas; the client run sees
  them.

## The branch's review (read-only, main thread's subagent, 2026-12-03)

No high or medium defect; two low findings, both fixed:

| Finding | Fix | Test |
|---|---|---|
| Perf 8's early return in `ControlPanelMenu.send` also skipped the guide's `TutorialTriggers.controlShown`: a guide step listening while a page stays open on a steady plant never completed | The trigger reads every cadence's view again, as before the skip; a skipped view is the one the client holds, read without a copy (`ControlPanelMenu.deliver`) | `ControlMenuDeliverTest`: an unchanged view skips the send and still fires the trigger |
| A motor bound at its origin before `ShaftParts.shell` kept that cell's copy of its port after the next bind moved the port to its first shaft end: two cells held one port id (`DataControlRenderer` gathers by id) | A port's copy follows the port: `ControlHosts.bindUnit` clears the copy at the port's recorded owner and at the structure's origin when either is loaded, is not the bound cell and holds that id; an unloaded one at a later bind; no chunk loaded | `DriveControlGameTests.aMotorBoundAtItsOriginAndThenAtItsFirstShaftEndLeavesOneCopyOfItsPort` (compiled; the lane runs it) |

Found clean by reading: `IdOrder` (text order equals unsigned msb then lsb at all 8 sites; no `UUID.compareTo` site
touched; the saved sensor-number assignment and `ControlPlans`' order identical), `ControlFacts`' port and panel views,
`InstrumentService.byHost` (its unread `sensorRevision` removed), `WallFeed.held`, the menu skip's replays, `Stops`,
the early returns, `viewer()` and `PlantSources.key`, `ShaftParts.shell`'s edge cases, threads, the tests.

## Tests

- Each fix's `select` picks ran and passed. Perf 10: 43 classes, 323 tests; 181 classes that `select` picks only
  through `FluidWorldAuthority`'s class file are left to the final lane (main thread's rule, as for perf 1). Perfs 1
  to 9: 126 classes that load `FluidWorldAuthority` and no control class are left to the lane (125 test, 1
  holdGates). Perf 9 again: `WallFeedTest`'s 7 cases pass (16 classes picked).
