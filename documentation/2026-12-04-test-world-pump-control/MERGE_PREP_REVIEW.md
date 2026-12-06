# Merge preparation for 0.40.0 (thread E)

Batch `2026-12-04-test-world-pump-control`, branch `claude/test-world-startup-crash-c29f8a` at `940246337`. Thread E of the
batch prepared everything the `merge-prep` skill requires except the render fix (thread D), the final lane, the
`mod_version` bump, the CHANGELOG version heading and the merge (main thread). Owner, 2026-12-06: "do the rendering
optimization, then merge to main", version 0.40.0. Branch `claude/merge-prep-0400-56438a`, cut at `940246337`.

## Summary

- CHANGELOG `[Unreleased]`: one line per batch of work since main's 0.39.2 (`8efd36f9f`), under Added, Changed and Fixed;
  the three lines already there (DCS values, KubeJS switch, alarm sound) kept word for word. No line for thread D.
- Probes out of `src`: the feed-stop probe (`0aa65bf7b`) and the two probe GameTests removed. Nothing moved to `tools/`.
- `tools/` cleanup: `tools/load-hold/LoadHoldScratchTest.java` removed as single-use; no folder removed.
- Code guide: 38 chapters updated in `8ec9cf589`, snapshot `940246337`.
- Tutorial: five English lines corrected; no step, advancement, film or glossary term added.
- Translation commit: zh_cn, fr_fr, es_es and ja_jp brought up to en_us.
- Tests: two passes by `affected.mjs select`; no failure left.
- `git ls-files -i -c --exclude-standard` prints nothing.

## 1. CHANGELOG

`git log --first-parent 8efd36f9f..940246337` (122 commits) and the batch folders the merges name: this batch's folder and
`2026-12-04-method-level-selection`. Lines: pump control in the test world; pump bores 65, 80 and 125 mm; the Codex GUI,
control and runtime work (`32b58cd6d`); the Codex equipment, rendering and piping work (`4f989c177`); the merge lane's
method-level selection; feed stop A and budget miss A; accessory install without the obstruction box; handrails at 1.07 m;
the level law behind a select (control example 6); `ClientHooks`; the fluid holds 1801, 1808, 2056 and 1808 with a stopped
partner, with their hold gates; the `review-operation` world's start; this probe removal.

## 2. Probes out of `src`

| What | Where | Fate | Last commit that holds it |
|---|---|---|---|
| `DesalterProbeGameTests` (`review-desalter-probe`, `review-feed-stop-probe`) | `src/fluidGameTest/.../gametest/` | removed, single-use: results in `PUMP_CONTROL_REVIEW.md` and `FEED_STOP_REVIEW.md` | `940246337` |
| `YardDumpGameTests` (`review-yard-dump`) | `src/fluidGameTest/.../gametest/` | removed, single-use | `940246337` |
| `feed_stop_probe` log lines in `restate` and `submit` | `runtime/fluid/FluidWorldAuthority.java` | removed | `940246337` |
| `columnProbe` | `runtime/fluid/FluidWorldAuthority.java` | removed (read only by the probe) | `940246337` |
| `probe(unit)`, `Pending.askedNanos`/`doneNanos`, `throughOwner`/`throughTick` | `runtime/fluid/ColumnOperation.java` | removed (read only by `probe`) | `940246337` |

Removed in `8338d8b1a`. No GameTest batch name or Gradle switch served only these: the batches were string constants in the
removed classes, run through `runReviewWorldServer -PreviewBatch=`. Every helper they called (`ColumnOperationReviewWorld.rig`,
`ControlYard.busy`, `ControlYard.stop`, `CrudeUnitPlant.review`, `ReviewBatch.named`) still has other callers.

Kept: the probe commit's change to `IslandCoordinator` (a result routed past the wall budget keeps its worker's timings in
the island's metrics). It carries no probe label and the metrics are a product diagnostic. `FluidContentionProbe` (2026-11-13,
test-only, used by the gate tests) is older than the batch and stays.

`perl tools/merge-lane/main-reach.pl .`: 6 classes unreachable, all reached by a mod loader's plugin or reflection entry
(`DhBridge`, `DhGroups`, `IrisBridge`, `FluidConversionCategory`, `IChemEJeiPlugin`, `ConversionLines` through the JEI
category). None is new in this batch. Nothing moves to `src/test`.

## 3. `tools/` cleanup

Every `tools/` folder this batch or the merged Codex work added to or used was checked: `load-hold`, `column-soak`,
`heat-gui-renders`, `merge-lane`, `control-bench`, `crude-unit-sample`, `process-sounds`, `equipment-drawings`,
`pipe-laying-renders`, `pump-sprites`, `pbr-textures`, `reflection-render`, `tutorial-renders`,
`custom-equipment-rendering-poc`, `agent-guard`. All are writers, renderers, lane tools or readers that run again; none
meets the single-use rule. `pipe-rack-reflection-probe` was already removed by the equipment review.

`tools/load-hold/`: `LoadHoldScratchTest.java` removed in `338e7e8ea` (restore with
`git show 8338d8b1a:tools/load-hold/LoadHoldScratchTest.java`): the round-deadline hold, which budget miss A removed; it decoded
an old pack at fixed offsets. `StoppedPartnerScratchTest.java` and `stall-report.patch` were removed in the same commit and
put back in the next: the scratch test wrote the tracked gate capture `run1-1808-stopped`, which
`src/test/resources/fluid/held/README.md` names by path, so it is a fixture writer and stays (it needs the patch's `STALL_DEBUG`).

Kept in `load-hold/`: `HeldCaptureScratchTest` (the hold gates' capture writer), the stopped-partner replay, `reader/`, the
two run-2 readbacks and the motor hold replay (each takes another save). `tools/INDEX.md` row and the folder README updated. No folder went to the
"Removed folders" list.

## 4. Code guide

code guide: 38 chapters updated in `8ec9cf589`, each snapshot line `940246337`, 2026-12-06; `README.md` 149 lines, package file
counts by `map.mjs --readme`, `map.mjs --check` passes. Facts read from the code. The main changes:

- control and DCS: `wired-control-power.md`, `process-control.md`, `client-screens.md`, `runtime-presentation.md` (stream
  keys, names and routes, `pickStream`, the wall mirroring its terminal at 2 to 16 by 1 to 10, the values strip, the alarm sound);
- piping and equipment: `pipe-laying.md`, `instrument-accessories.md` (Multitool modes, snap to rack, install by aim and line of
  sight only), `equipment-geometry.md`, `equipment-designs.md`, `equipment-structure.md` (tube supports, conduit bends, pump bores
  from `UnitRatings.PUMP_DISCHARGES`, ladder sounds);
- solver and runtime: `fluid-step.md`, `fluid-interval.md`, `fluid-laws.md` (off-plateau start, the balance start, the vessel
  closure keyed on its layout), `runtime-engine.md`, `runtime-registry.md`, `runtime-units.md`, `runtime-saves.md`,
  `column-run.md`, `column-operation.md`, `shaft-trains.md`, `rotating-machinery.md` (`REGULATE_HEAD`);
- simulator: `simulator-units.md`, `process-simulator.md`, `simulator-sizing.md`, `cooling-towers.md`, `simulator-screen.md`;
- client: `client-kit.md`, `client-equipment-screens.md` (`ClientHooks`), `effects.md` (wall text shader, alarm sounds),
  `client-rendering.md` (display-wall and test rows, line counts; no cable or reflection text, which is thread D's);
- verification: `verification.md`, `verification-tests.md`, `verification-campaigns.md` (method-level selection, `build`
  runs `assemble` only, `HeldIslandCapturesTest`, `ClientBoundaryTest`, the review world in `tools/column-soak/`);
- snapshot and line counts only: `fluid-solver.md`, `heat-units.md`, `heat-exchangers.md`, `integrity.md`, `solutes-reactions.md`.

Not re-read: older prose in rows the batch did not change (parts of `client-kit`, `AssemblyScreen`, older GameTest blurbs,
older rows of `equipment-structure` and `equipment-designs`), refreshed for line counts only. Stale Javadocs seen in the code,
not changed (no behaviour change in scope): `ControlExamples.Example.ready()` says 60 % where `SWITCH_ON` is 35;
`ControlPublication.pageView` on `recorded`; `ControlNetwork.WallDisplay` names `wallView`. `client-rendering.md`'s snapshot
line moved here too: thread D's edit of the same line will conflict; keep the later of the two.

## 5. Tutorial

tutorial: five en_us lines changed in `f5bfea074`, no key added or removed, no step, advancement, film or glossary term added.

- `tutorial.icheme.guide.control.alarm`: the beacon's page chooses one of eight horn sounds.
- `tutorial.icheme.guide.control.console`: the Flowsheet shows Recorded values at its left.
- `tutorial.icheme.tour.control.console.6`: Add a reading records a reading; Trends plots it and the strip shows its value.
- `tutorial.icheme.tour.alarm_beacon.settings.1`: the page also sets which of eight sounds the beacon plays.
- `tutorial.icheme.item.pipe_rack.serves`: steel bays that join side by side and stack.

Checked and current: the four pump control steps (labels and status words match `MachineColumn`), the Piping Multitool's
modes in `building.lines`, the display screen step and its tours, the Items browser and JEI shortcut, the simulator furnace
coils. No guide line names handrails, an obstruction box or the old pipeline tool. `tutorial.md`: counts and snapshot line.

## 6. Translation commit

`889588345`. Per locale: 217 new keys, 61 removed, and 97 (zh_cn), 60 (fr_fr), 59 (es_es), 71 (ja_jp) lines rewritten for
changed English. Applied in en_us key order by a script that writes the files byte-identical when nothing changes.
Checks on the final files: `check.js` OK 6 380 keys in each; `stale-translations.js`: no key missing or stale; the lines it
still lists as changed (41, 4, 2, 15) are the reviewed lines whose translation stayed word for word; `status-words.js`: no
dropped status word in a translated line (the older misses are untouched). No old term left (display wall, the old pipe tool
names) in any language. New coinages for the owner's review: "Piping Multitool" as 管道多功能工具, Multioutil de tuyauterie,
Multiherramienta de tuberías, 配管マルチツール; the eight alarm sound names. `LanguageFilesTest` and `UnitTextTest` were not run
(the final lane runs them). `width.js`: of the delta, only `gui.icheme.vessel.port.*`, `vessel.kind.exchanger.crossflow` and
`equipment_constructor.pump_discharge.hint` fall under `UnitTextTest`'s prefixes; the vessel lines keep their old width in
every language and the hint is a wrapped tooltip.

## 7. Tests

| Pass | Since | Picks | Result |
|---|---|---|---|
| 1, after the probe removal | `940246337` | `test` 362 lines, `holdGates` 2 | test: 258 classes, 1 736 tests, 1 failure, `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese` (waited for the translation commit); holdGates 2 classes pass |
| 2, after the tutorial and translation | `338e7e8ea` | `test` 425 lines, `holdGates` 24, `equipmentGates` 28 (`UnitTextTest` left out) | test: 341 classes, 1 997 tests, 0 failures (the Chinese door test passes); holdGates 8 classes, 50 tests; equipmentGates 11 classes, 151 tests; no failure |

In pass 2 a test JVM crashed in the C2 compiler (`Internal Error (type.cpp:1283)`, while compiling `Stills::arrive`, code
this branch did not change); the 91 classes it had not run were run once more alone and passed. The crash log is in the
worktree's `tmp/merge-prep/`. No GameTest was run: no GameTest batch's code changed (the removed probes were run only by name).
`select` printed no `FULL` line. Pass 1 printed `STEP gametest due` and `STEP campaign due` (the removed probe GameTests and
`ColumnOperation` changed since main): the final lane runs them. The tutorial's tests in pass 2: `GuideFileTest` 10,
`GuideCoverageTest` 11, `TutorialTextTest` 5, all pass. After the documents: `select --since 889588345` picks only the 21
classes with no load set, which pass 2 ran; no run. Logs and PICK files: the worktree's `tmp/merge-prep/` (not tracked).

## 8. Before the merge commit

- `git ls-files -i -c --exclude-standard`: nothing.
- Open, English: `gui.icheme.control.flowsheet.record.hint` and `.recorded.hint` still say "display wall" where the
  rest of en_us says "display screen"; not changed here (an en_us change needs another translation and test pass).
- After thread D merges, the guide's line counts for D's classes go stale: rerun `node tools/code-guide/map.mjs --check`.
- Left for the main thread: thread D's merge and its CHANGELOG line, the final lane, `mod_version` 0.40.0, the version
  heading, the merge to main.
