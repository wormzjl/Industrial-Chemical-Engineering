# Hold report: plan

2026-12-01. Owner: "In case that the user encountered a hold, point to github and enable providing sufficient
information (for reproducing the issue) for the report". Branch `claude/test-world-column-startup-53c7e0`.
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

1. **A chat line when an island is held**, on the engine's schedule (in `published`): the island, its status, and
   `/icheme report` as a click (suggests the command). To each online player who may run the command. At most one line per
   6000 online ticks; an eligible player's login makes the next held publication announce again.
2. **`/icheme report`**: for permission level 2, and for the owner of a single-player world (no cheats needed). It answers at
   once ("writing"), then writes `<game folder>/icheme-reports/icheme-hold-report-<yyyyMMdd-HHmmss>.zip` and answers with
   the path (click copies it) and the link to a new GitHub issue (click opens it). It writes a report whether or not an
   island is held.
3. **The zip** (GitHub takes a zip up to 25 MB in an issue):
   - `report.txt`: what the zip holds; mod, Minecraft, NeoForge and Java versions, OS, processor count, heap; every mod's
     id and version; the enabled data packs; the fluid options (cadence, wall budget, time factor, adaptive cadence,
     velocity limit, trace cutoff, certificate policy); the online tick; every island on one line (id, dimension, status,
     committed tick, cadence, nodes, pipes); each held island in full (status, clock, the last job's metrics, its member
     devices as `deviceLabel` writes them, at most 100); the last 100 hold lines of this session (island, committed tick,
     online tick, status).
   - `data/icheme_fluid_core.dat` and `data/icheme_fluid/fluid-<n>.pack`: the fluid world as a save writes it,
     self-contained, taken at the command.
   No log file, no world seed, no chunk data.
4. **The mod list's issue button**: `issueTrackerURL` in `neoforge.mods.toml`.
5. **An issue form** in the repository, `.github/ISSUE_TEMPLATE/hold-report.yml`: what was built or changed before the
   hold, whether it holds again after a reload, the zip (required).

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
   - `record Island(...)` lines and `static String text(List<String> environment,FluidSavedData.Capture capture,
     Function<Long,Optional<IslandCoordinator.Metrics>> metrics,Function<Long,List<String>> members,List<String> history)`:
     `report.txt`, `Locale.ROOT`, `\n` line ends, held islands first.
   - `static Prepared prepare(Path folder,String name,String text,FluidSavedData.Capture capture,models)`: on the calling
     (server) thread: `FluidCheckpointStore.directory(folder.resolve(name).resolve("data"),Runnable::run,true)` and
     `store.prepare(checkpoint,Optional.of(world),world.onlineTick(),models)` (as `FluidSavedData.prepare`, 90 to 91).
   - `Prepared.write()`: on an IO thread, in one task: `store.commit(plan)`, `report.txt`, zip `<name>.zip` (java.util.zip,
     entries `report.txt`, `data/...`), delete the unzipped folder, delete all but the `KEPT` newest
     `icheme-hold-report-*.zip` of `folder` (only names of that pattern). Returns the zip's path and size.
   - `static final class Notice`: `boolean due(long onlineTick)` (first time, or `NOTICE_TICKS` since the last),
     `void reset()`.
2. `runtime/fluid/FluidWorldAuthority.java`:
   - in `published` (2765): each logged hold line also goes into an `ArrayDeque<String>` capped at `HISTORY` (ephemeral);
     a phase hold's line from `phaseHeld` too. When a changed snapshot is `HELD` and `notice.due(onlineTick)`: the
     translatable line to each eligible player (`player.hasPermissions(2)||server.isSingleplayerOwner(profile)`).
     `debugChat` stays as it is.
   - `public HoldReport.Prepared report(Path folder,String name,List<String> environment)`: `owned()`, `capture()`, the
     text, `HoldReport.prepare`. `public void holdNoticeReset()`.
3. New `runtime/fluid/HoldReportCommand.java` (as `HeldDevicesCommand`): `node()` = `Commands.literal("report")` requiring
   level 2 or the single-player owner. Runs on the server thread: refuses within `REPORT_TICKS` server ticks of the last
   report (`report.wait`, naming it); else gathers the environment lines (`ModList`, `SharedConstants`,
   `server.getPackRepository().getSelectedIds()`, `IChemE.fluidOptions`, `Runtime`), `world.report(FMLPaths.GAMEDIR.get()
   .resolve(HoldReport.FOLDER),name,environment)`, answers `report.writing`, then `IOUtilities.withIOWorker(()->...)`:
   `write()`, and `server.execute` the answer: `report.written` (path; `ClickEvent.Action.COPY_TO_CLIPBOARD`) and
   `report.issue` (`OPEN_URL`, `HoldReport.NEW_ISSUE`), or `report.failed` with the exception's message and an ERROR log.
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
   It holds your plant's fluid network (devices, positions, contents, the names you gave) and the game's versions and
   settings. Click to copy the path."), `.issue` ("Open a GitHub issue and attach the file: %s"), `.failed`, `.wait`.
   The status inside the notice is the engine's English text, cut to 120 characters.
8. `.github/ISSUE_TEMPLATE/hold-report.yml` (an issue form: `name`, `description`, `labels: [hold]`, `body` with the
   three fields of section 2 item 5).

## 5. Pitfalls

- `capture()` throws for an island with no device (2436): catch it in the command and answer `report.failed`.
- The IO pool is not sequential: commit, zip and prune in one task, never two.
- `OPEN_FILE` is refused from a server; use `COPY_TO_CLIPBOARD` for the path.
- Island ids change at every replacement: no per-island key in the notice's rate limit.
- Before promising "nothing else" in `report.written`, read `WorldTopologyLedger.Snapshot` and the checkpoint for player
  names or UUIDs. If one is saved there, name it in the text and report it.
- A dedicated server writes the zip on the server; the same text serves (the path is the server's).
- `HeldDevicesCommand` answers in literal English (operator text); the report's lines are translatable (player text).
- The four root registrations run in no fixed order: all four drop the root requirement, or the first one wins.

## 6. Tests

New `src/test/java/com/wormzjl/icheme/runtime/fluid/HoldReportTest.java` (`@TempDir`, as `FluidCheckpointStoreTest`):

1. `aReportHoldsTheFluidWorldAndNamesTheHold`: a checkpoint with a held island and a running one (the held snapshot as
   `FluidCheckpointStoreTest` 91 builds it); `prepare`, `write`; unzip; `FluidCheckpointStore.directory(<unzipped>/data,
   Runnable::run,false).read(models)` gives both islands as the store's own round-trip test compares them; `report.txt`
   holds the held island's id, its full status, its committed tick, and the environment lines; the unzipped folder is gone.
2. `theNoticeIsDueOncePerFiveMinutes`: due at the first call, not 5999 ticks later, due at 6000; due again after `reset()`.
3. `onlyTheTenNewestReportsAreKept`: 11 writes leave the 10 newest zips and touch no other file of the folder.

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

- The three tests and the selection pass; `git status` holds only the files of sections 4, 6 and 7.
- One commit on the package's branch, not pushed; no merge, version or changelog.
- Reported: the commit, each run's command and counts, anything that moved, what the player-identity read found.

## 9. Open to the owner's veto (chosen here)

- The command also serves a single-player owner without cheats, so the `/icheme` root loses its level-2 requirement (each
  operator command keeps it on its own node).
- Every held island is announced, capability and phase holds too; the line says "if your plant should run".
- `.github/` is a new top-level folder (repository settings, no document or script).
- The device screen's status line is unchanged; a hint there is GUI work for another package.
- The zip leaves out `icheme_control.dat`, `icheme_assemblies.dat` and `icheme_accessories.dat`: the held island's state
  carries its dispatched controls, and those files were not read for player identities.
- Not seen in a client: the chat lines, the clicks and the command need an in-game check, the owner's to start.
