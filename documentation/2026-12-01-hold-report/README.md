# Hold report (2026-12-01)

Purpose: a player who meets a held fluid network is pointed to the project's GitHub issues and can write one file that
holds what a developer needs to replay the hold.

Status: **Merged into `main` 2026-12-01 as 0.38.3, `0c35441bc`, not pushed.** Built and tested (`1767f0297`), the scan
test's allowed site (`9bef3c2e7`), translated (`f0368c5b4`); final lane at `0442a3fff` with the fouling batch. Not seen
in a game.

## Documents

- [HOLD_REPORT_PLAN.md](HOLD_REPORT_PLAN.md): what the player gets (a chat line, `/icheme report`, the zip, the issue
  form), the changes by file, the pitfalls, the tests and their runs, the choices open to the owner's veto.

## Code areas

- `runtime/fluid/FluidWorldAuthority.published` (the hold's log line), `capture()` (the save's path).
- `runtime/fluid/FluidCheckpointStore` (`directory`, `prepare`, `commit`), `FluidSavedData.prepare`.
- `runtime/fluid/HeldDevicesCommand` and the four `/icheme` root registrations.
- `src/main/templates/META-INF/neoforge.mods.toml`.
- Built: `runtime/fluid/HoldReport`, `HoldReportCommand`, `IslandCoordinator.unsolvable`, `FluidWorldAuthority.report`,
  the notice in `published`, `IChemE.onPlayerLoggedIn`, `en_us.json`, `.github/ISSUE_TEMPLATE/hold-report.yml`.

## Open items

- The saved topology holds player UUIDs (a pending filter-solid recovery, a queued event's recovery): the zip carries
  them, and `report.written` says so. No player name is saved.
- The issue form's `hold` label must exist on the repository for GitHub to apply it.
- The owner's veto on plan section 9.
- An in-game check of the chat lines and the command.

## History

- 2026-12-01: the owner asked for the pointer and the report after the test world's hold (batch
  `2026-12-01-fouling-step-cold-restart`). Plan written from the code on branch
  `claude/test-world-column-startup-53c7e0`. No test run (documents only).
- 2026-12-01: built on branch `claude/hold-report-b589df` as the plan says, with the owner's addition (the processor's
  model in `report.txt`, read with oshi on the IO task; what the report holds listed first in `report.txt`, in
  `report.written` and above the issue form's upload field, with a required consent checkbox), written into the plan's
  sections 2, 4, 5 and 6. `IslandCoordinator.unsolvable`, `HoldReport`, `HoldReportCommand`, the notice and hold lines in
  `FluidWorldAuthority`, `report`, the `/icheme` root's requirement moved to each operator node, `issueTrackerURL`,
  `en_us.json`, `.github/ISSUE_TEMPLATE/hold-report.yml`; `HoldReportTest` (3 tests), `IslandCoordinatorTest`
  `aHoldIsUnsolvableOnlyAtTheTopOfItsRetries`; code guide `runtime-registry.md`, `tools/load-hold/README.md`. Runs
  (`affected.mjs select --since d272d5f63`, `-PlaneTests`, `LanguageFilesTest` and `UnitTextTest` left out): `test` 429
  classes, 2670 tests, 2 failed, both in `HoldReportTest` (the test's game version and a null compound list in the
  text); `holdGates` 8 classes (12 result files), 95 tests, 0 failed; `equipmentGates` 12 classes, 164 tests, 0 failed;
  `fluidSolverRegression` not due. After the fixes and the owner's addition `HoldReportTest` 3 tests, 0 failed (only
  it loads `HoldReport`'s changed code; the language file's new values are read by no selected test).
  Printed lines against the last stored lane (`trace-floor-lane/head`, before the fouling package; that package kept no
  `test` results): the 33 junction lines' counters identical, `MIXED_GAS_COST` 310 Newton solves in both; floats moved
  only in their last digits (ledgers of 1e-16 against the 1e-12 bound, `LiquidFullTankOutletsTest` at 1e-15 relative).
- 2026-12-01: `1767f0297` reviewed (the commit's files, the stored results) and merged into
  `claude/test-world-column-startup-53c7e0` on the owner's word (`1d936e8e0`). No test run (a branch merge).
- 2026-12-01: `SimulationTimeTest.noTickToSecondConversionInTheRuntimeBypassesTheFactor` failed on `HoldReportCommand`'s wait
  message (server ticks over 20), found by the standing valve fix's selected run. The wait is a rate limit in play seconds,
  not a process duration, so the site is in the test's allowed list beside the two others. `SimulationTimeTest`: 3 tests,
  0 failed.
- 2026-12-01: merge preparation with batch `2026-12-01-fouling-step-cold-restart` (one branch; owner: "main merge"): the
  translation commit `f0368c5b4`, the code guide (`runtime-engine.md`: the unsolvable hold; `runtime-registry.md`: the
  test row), the changelog entry. Tutorial: no change (the notice in chat names the command and the link; no step or
  screen changed). No tool folder of its own.
- 2026-12-01: the final lane at `0442a3fff` passed with the fouling batch (its README has the counts): 3750 tests, 0
  failed, 141 GameTests, no new campaign hold. Version 0.38.3 (the owner's choice).
- 2026-12-01: merged into `main` as 0.38.3 (`0c35441bc`; owner: "main merge"). Not pushed.
