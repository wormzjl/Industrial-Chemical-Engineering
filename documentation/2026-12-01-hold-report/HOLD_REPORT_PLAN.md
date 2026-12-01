# Hold report: plan

2026-12-01. Owner: "In case that the user encountered a hold, point to github and enable providing sufficient
information (for reproducing the issue) for the report"; then "only report unsolvable holds". Branch `claude/test-world-column-startup-53c7e0`.
Read in the code at `83ab6e9c0`; nothing here was run.

## 1. Today (read)

- A held island shows its engine status raw in the device screen's status line (`FluidDeviceScreen.statusText`, 1750:
  `HELD: round deadline`). No word on what to do.
- The server log gets one WARN per publication (`FluidWorldAuthority.published`, 2765:
  `fluid_island=1611 committed_tick=15637 status=HELD: round deadline`), a phase hold its own line (`phaseHeld`, 2588).
- Chat only with `fluid.debugChat` on (2770), a literal line.
- No issue address anywhere: `neoforge.mods.toml` has no `issueTrackerURL`, the repository no `.github/`.
- The repository is public and its issues are on (`gh repo view`, 2026-12-01):
  `https://github.com/wormzjl/Industrial-Chemical-Engineering`.
- What reproduced the owner's hold (batch `2026-12-01-fouling-step-cold-restart`): the save's `data/icheme_fluid_core.dat`
  and `data/icheme_fluid/*.pack` (1.2 MB), the hold lines of the log, the wall budget of the run folder's config, the mod
  version. A held island is saved held at its committed tick and its retry is the same computation, so a checkpoint
  taken while it is held replays the hold (`tools/load-hold`: the readers and `LoadHoldScratchTest` take a `data/` folder).

## 2. What the player gets

1. **A chat line when an island's hold is unsolvable** (section 2a), on the engine's schedule (in `published`): the
   island, its status, and `/icheme report` as a click (suggests the command). To each online player who may run the
   command. At most one line per 6000 online ticks; an eligible player's login makes the next such publication announce
   again. A hold the player can solve, or one the retries may still clear, gets no line.
2. **`/icheme report`**: for permission level 2, and for the owner of a single-player world (no cheats needed). It answers at
   once ("writing"), then writes `<game folder>/icheme-reports/icheme-hold-report-<yyyyMMdd-HHmmss>.zip` and answers with
   the path (click copies it) and the link to a new GitHub issue (click opens it). With no unsolvable hold standing it
   writes nothing and says so (`report.none`).
3. **The zip** (GitHub takes a zip up to 25 MB in an issue):
   - `report.txt`: first a plain list of what the report holds (the plant's fluid network: devices, positions, contents,
     the names the player gave; the UUID of any player still owed solids from a removed filter, which the saved topology
     keeps; the game's, the mods' and Java's versions; the data packs; the fluid settings; the operating system; the
     processor's model and core counts; the heap size) and what it does not (no log file, no world seed, no chunk data)
     (owner addition, 2026-12-01); then mod, Minecraft, NeoForge and Java versions, OS, processor count, heap; the
     processor's name, physical and logical core counts and frequency (`processor: unknown` when oshi fails); every mod's
     id and version; the enabled data packs; the fluid options (cadence, wall budget, time factor, adaptive cadence,
     velocity limit, trace cutoff, certificate policy); the online tick; every island on one line (id, dimension, status,
     committed tick, cadence, nodes, pipes, `UNSOLVABLE` where it is); each unsolvable island in full (status, clock, the last job's metrics, its member
     devices as `deviceLabel` writes them, at most 100); the last 100 hold lines of this session (island, committed tick,
     online tick, status).
   - `data/icheme_fluid_core.dat` and `data/icheme_fluid/fluid-<n>.pack`: the fluid world as a save writes it,
     self-contained, taken at the command.
   No log file, no world seed, no chunk data.
4. **The mod list's issue button**: `issueTrackerURL` in `neoforge.mods.toml`.
5. **An issue form** in the repository, `.github/ISSUE_TEMPLATE/hold-report.yml`: what was built or changed before the
   hold, whether it holds again after a reload, the zip (required); above the upload field a list of what the zip holds
   (as `report.txt` starts), and a required checkbox: "I have read what the report file holds (report.txt lists it) and
   I agree to post it publicly." (owner addition, 2026-12-01)

## 2a. An unsolvable hold (owner, 2026-12-01)

Read in `IslandCoordinator` (900 to 906, `hold` 946 to 978): a held attempt is one of

| Hold | Status | Whose | Reported |
|---|---|---|---|
| A capability limit (`island.capability`, 486) | `HELD: an island carries at most ...` | the player's: the status says what to change | no |
| A phase hold, parked when reproduced (963) | `HELD (phases): ...` | the player's: change what the island mixes | no |
| A refused candidate (`refusal`, 890) | `HELD: candidate identity or interval mismatch` | the engine's, off the ladder, retried | no |
| A missing result (round deadline, wall budget, a worker's exception) or a numerical hold | `HELD: ...` | the engine's: the retry ladder | at the ladder's top |

The ladder: the slice halves to one tick, then each hold at one tick waits `cadence << holdStreak` and raises
`holdStreak`, up to `MAXIMUM_RETRY_DOUBLINGS` (6). **Unsolvable**: the island is held, has no capability limit, is not
phase-parked, and `holdStreak` has reached `MAXIMUM_RETRY_DOUBLINGS`: six retries at one tick failed in a row and the
wait stands at 64 cadences. At a cadence of 20 ticks that is 1260 online ticks (63 s) of failed retries after the slice
reached one tick. Anything that changes the island's inputs clears the count (`inputsChanged`, 986), and an accepted
interval too (908): the island is then no longer unsolvable. The count is not saved: after a reload a hold is announced
when its retries reach the top again.

## 3. Rules it rests on

- Engine schedule (`rules/engine-schedule.md`): the chat line leaves from `published`, a publication. The command answers
  at once and never waits for the engine. It takes `FluidWorldAuthority.capture()`, the save's own path (pending events
  applied, certified islands materialised, as any autosave does); it starts no solve and advances no time.
- Saves: no saved format, field or number changes. The zip's `data/` is the current checkpoint format, written by the
  store; the game never reads a report. No row in `FORMATS.md`. No packet.
- Translations: `en_us.json` only.

## 4. Changes

1. New `runtime/fluid/HoldReport.java` (no server types; testable):
   - `static final String ISSUES="https://github.com/wormzjl/Industrial-Chemical-Engineering/issues"`,
     `NEW_ISSUE=ISSUES+"/new?template=hold-report.yml"`, `FOLDER="icheme-reports"`, `KEPT=10`, `HISTORY=100`,
     `NOTICE_TICKS=6000`, `REPORT_TICKS=1200`.
   - `HOLDS`, the disclosure lines `report.txt` starts with; `static Text text(List<String> environment,
     FluidSavedData.Capture capture,Set<Long> unsolvable,Function<Long,Optional<IslandCoordinator.Metrics>> metrics,
     Function<Long,List<String>> members,List<String> history)`: `report.txt` but its processor line, `Locale.ROOT`, `\n`
     line ends, held islands first; `record Text(before,after)` with `with(String processor)`, which puts the processor
     line after the environment lines. `HoldReport` takes the processor line as a string.
   - `static Prepared prepare(Path folder,String name,Text text,FluidSavedData.Capture capture,models)`: on the calling
     (server) thread: `FluidCheckpointStore.directory(folder.resolve(name).resolve("data"),Runnable::run,true)` and
     `store.prepare(checkpoint,Optional.of(world),world.onlineTick(),models)` (as `FluidSavedData.prepare`, 90 to 91).
   - `Prepared.write(String processor)`: on an IO thread, in one task: `store.commit(plan)`, `report.txt` (`text.with(processor)`), zip `<name>.zip` (java.util.zip,
     entries `report.txt`, `data/...`), delete the unzipped folder, delete all but the `KEPT` newest
     `icheme-hold-report-*.zip` of `folder` (only names of that pattern). Returns the zip's path and size.
   - `static final class Notice`: `boolean due(long onlineTick)` (first time, or `NOTICE_TICKS` since the last),
     `void reset()`.
2. `runtime/fluid/IslandCoordinator.java`: `public boolean unsolvable(long id)`: `owned()`; false for an unknown id;
   `island.held&&island.capability==null&&!island.phaseParked&&island.holdStreak>=MAXIMUM_RETRY_DOUBLINGS`. No new state.
2a. `runtime/fluid/FluidWorldAuthority.java`:
   - in `published` (2765): each logged hold line also goes into an `ArrayDeque<String>` capped at `HISTORY` (ephemeral);
     a phase hold's line from `phaseHeld` too. When a changed snapshot's island is `unsolvable` and `notice.due(onlineTick)`: the
     translatable line to each eligible player (`player.hasPermissions(2)||server.isSingleplayerOwner(profile)`).
     `debugChat` stays as it is.
   - `public Optional<HoldReport.Prepared> report(Path folder,String name,List<String> environment)`: `owned()`; empty
     when no island is `unsolvable` (asked before `capture()`, so a refused report captures nothing); else `capture()`,
     the text (the unsolvable ids marked), `HoldReport.prepare`. `public void holdNoticeReset()`.
3. New `runtime/fluid/HoldReportCommand.java` (as `HeldDevicesCommand`): `node()` = `Commands.literal("report")` requiring
   level 2 or the single-player owner. Runs on the server thread: refuses within `REPORT_TICKS` server ticks of the last
   report (`report.wait`, naming it); else gathers the environment lines (`ModList`, `SharedConstants`,
   `server.getPackRepository().getSelectedIds()`, `IChemE.fluidOptions`, `Runtime`), `world.report(FMLPaths.GAMEDIR.get()
   .resolve(HoldReport.FOLDER),name,environment)`; empty: answers `report.none` and writes nothing; else answers
   `report.writing`, then `IOUtilities.withIOWorker(()->...)`:
   `write(processor())`, and `server.execute` the answer (`report.written` before `report.issue`): `report.written` (path; `ClickEvent.Action.COPY_TO_CLIPBOARD`) and
   `report.issue` (`OPEN_URL`, `HoldReport.NEW_ISSUE`), or `report.failed` with the exception's message and an ERROR log.
   `processor()` (owner addition, 2026-12-01) runs in that IO task, once, and keeps its line: the oshi calls of
   `net.minecraft.SystemReport.putProcessor`, `new oshi.SystemInfo().getHardware().getProcessor()`, then
   `getProcessorIdentifier().getName()`, `getVendorFreq()`, `getPhysicalProcessorCount()`, `getLogicalProcessorCount()`;
   any `Throwable` gives `processor: unknown`.
4. The `/icheme` root: Brigadier merges a repeated literal onto the first registration and keeps that one's requirement
   (`CommandNode.addChild`, 73 to 81, read in brigadier 1.3.10). So `EquipmentStructure.registerCommands` (575),
   `ShaftCommand` (49), `IntegrityCommands` (49) and `PollutionCommands` (41) drop `requires` from the root and put
   `requires(source->source.hasPermission(2))` on their own child node (`equipment`, `devices`, `shaft`, `integrity`,
   `pollution`). `report` is registered beside `devices` (`EquipmentStructure`, 577).
5. `IChemE.onPlayerLoggedIn` (322): for an eligible player (level 2 or the single-player owner) also
   `world.holdNoticeReset()`. The held-devices line keeps its level-2 rule.
6. `src/main/templates/META-INF/neoforge.mods.toml`: top-level `issueTrackerURL="<HoldReport.ISSUES>"`.
7. `en_us.json`: `message.icheme.hold.notice` ("IChemE: fluid network %s is held: %s. If your plant should run, %s writes
   a report for a GitHub issue."), `message.icheme.hold.report.writing`, `.written` ("IChemE: report written: %s (%s kB).
   It holds your plant's fluid network (devices, positions, contents, the names you gave, the game id of any player still
   owed solids from a removed filter), the game's and mods' versions, your settings, your operating system and your
   processor's model. report.txt inside lists it all. Click to copy the path."), `.issue` ("Open a GitHub issue and attach the file: %s"), `.failed`, `.wait`, `.none` ("IChemE: no fluid network is
   held past its retries, so there is nothing to report. A held network's status says what to change.").
   The status inside the notice is the engine's English text, cut to 120 characters.
8. `.github/ISSUE_TEMPLATE/hold-report.yml` (an issue form: `name`, `description`, `labels: [hold]`, `body` with the
   three fields of section 2 item 5, the list of what the zip holds above the upload field and the required checkbox).

## 5. Pitfalls

- `capture()` throws for an island with no device (2436): catch it in the command and answer `report.failed`.
- The IO pool is not sequential: commit, zip and prune in one task, never two.
- `OPEN_FILE` is refused from a server; use `COPY_TO_CLIPBOARD` for the path.
- Island ids change at every replacement: no per-island key in the notice's rate limit.
- Before promising "nothing else" in `report.written`, read `WorldTopologyLedger.Snapshot` and the checkpoint for player
  names or UUIDs. If one is saved there, name it in the text and report it. (Read at the build: no name; a UUID in a
  pending filter-solid recovery and in a queued event's recovery, `FluidFacts.Recovery`, `WorldTopologyLedger.Recovery`.)
- oshi can take long the first time: never on the server thread. A failure never fails the report.
- A dedicated server writes the zip on the server; the same text serves (the path is the server's).
- `HeldDevicesCommand` answers in literal English (operator text); the report's lines are translatable (player text).
- The four root registrations run in no fixed order: all four drop the root requirement, or the first one wins.

## 6. Tests

New `src/test/java/com/wormzjl/icheme/runtime/fluid/HoldReportTest.java` (`@TempDir`, as `FluidCheckpointStoreTest`):

1. `aReportHoldsTheFluidWorldAndNamesTheHold`: a checkpoint with a held island and a running one (the held snapshot as
   `FluidCheckpointStoreTest` 91 builds it); `prepare`, `write`; unzip; `FluidCheckpointStore.directory(<unzipped>/data,
   Runnable::run,false).read(models)` gives both islands as the store's own round-trip test compares them; `report.txt`
   starts with the list of what it holds, holds the processor line it was given, the held island's id, its full status,
   its committed tick, and the environment lines; the unzipped folder is gone.
2. `theNoticeIsDueOncePerFiveMinutes`: due at the first call, not 5999 ticks later, due at 6000; due again after `reset()`.
3. `onlyTheTenNewestReportsAreKept`: 11 writes leave the 10 newest zips and touch no other file of the folder.

In `IslandCoordinatorTest` (its rig completes attempts by hand), one test, `aHoldIsUnsolvableOnlyAtTheTopOfItsRetries`:
missing results in a row: false while the slice halves and while `holdStreak` is below 6, true at 6; false again after
an accepted interval, and after a fence changes its inputs; false for a parked phase hold (as the class's phase hold
test makes one, 387) and for a capability hold (as `MixedSetMergeTest` 93).

Runs, each alone, never a test task while a dev client runs (check for the `fml.modFolders` java process first):
`./gradlew --offline --max-workers 4 testClasses`; `node tools/merge-lane/affected.mjs select`; the selection by task, each
`--tests` filter after its own task (the lane's `-PlaneTests` way, as batch `2026-12-01-fouling-step-cold-restart` ran it);
copy each run's `build/test-results` under `tmp/` before the next run. `LanguageFilesTest` and `UnitTextTest` are not run.
No GameTest, no campaign, no lane. Nothing printed is expected to move.

## 7. Documents (same commit)

- This batch's `README.md` (history line: commit, runs, counts) and its row in `documentation/INDEX.md`.
- `documentation/reference/code-guide/`: the chapter whose class map holds `FluidWorldAuthority` and `HeldDevicesCommand`
  gets `HoldReport` and `HoldReportCommand`.
- `tools/load-hold/README.md`: a player's report unzips to the readers' `data/` folder; `report.txt` names the mod version
  and data packs the replay needs.

## 8. Done

- The four tests and the selection pass; `git status` holds only the files of sections 4, 6 and 7.
- One commit on the package's branch, not pushed; no merge, version or changelog.
- Reported: the commit, each run's command and counts, anything that moved, what the player-identity read found.

## 9. Open to the owner's veto (chosen here)

- The command also serves a single-player owner without cheats, so the `/icheme` root loses its level-2 requirement (each
  operator command keeps it on its own node).
- "Unsolvable" is read as section 2a: not the player's to solve and not cleared by the retries. A refused candidate is
  not reported. The command refuses while no hold is unsolvable, also in the first minute of one.
- `.github/` is a new top-level folder (repository settings, no document or script).
- The device screen's status line is unchanged; a hint there is GUI work for another package.
- The zip leaves out `icheme_control.dat`, `icheme_assemblies.dat` and `icheme_accessories.dat`: the held island's state
  carries its dispatched controls, and those files were not read for player identities.
- Not seen in a client: the chat lines, the clicks and the command need an in-game check, the owner's to start.
