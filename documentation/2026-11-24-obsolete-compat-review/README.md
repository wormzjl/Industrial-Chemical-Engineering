# Obsolete compatibility review

Purpose: find the code, tests, assets and translation keys that `main` still carries for obsolete features, obsolete equipment and old worlds, after the one-valve exchanger bypass (removed on `claude/hold-trace-c236d8`) showed the pattern.

Status: 2026-11-24: A1 to A4, C1, C2 removed on `claude/obsolete-compat-review-bbc62d` (compiled; lane test step run, one expected failure before the translation commit); class B built on the branch (A6, A7, P1 to P3; A5 and B5 kept whole as live, main thread's option (a)); lane test step run, one expected failure before the translation commit. Not merged.

Scope (owner, 2026-11-24): the mod is not released, so worlds of older versions need not load. The general, future-proof compatibility system stays; compatibility tied to one past update is removable.

## Documents

- [OBSOLETE_COMPAT_REVIEW.md](OBSOLETE_COMPAT_REVIEW.md): summary, findings table (A dead branches, B old-world compatibility, C assets and keys, D tests, K known items) and the look-alikes kept on purpose.
- [OBSOLETE_COMPAT_PLAN.md](OBSOLETE_COMPAT_PLAN.md): the build plan for class B below each format's current baseline: sites, corpus and tests, FORMATS.md rows, old-world behaviour, packages P1 to P3, runs, pitfalls, decisions D1 to D4.

## Code areas

- Client exchanger Overview (`ExchangerOverview`, `ExchangerOverviewData`, `ExchangerFigure`).
- Saves: `runtime/fluid/FluidFacts` and its sections, `FluidCheckpointCodec`, `runtime/control/ControlFacts`, `runtime/power`, `runtime/instrument/AccessoryFacts`, `InstrumentService`, `science/equipment/ShapeRepair`, `EquipmentRefresh`, `ShapeRasterizer`, `EquipmentShellBlockEntity`, `StillFuelInventory`, `Breaches`, `SavedEquipment`, the registries' aliases.
- Assets: `assets/icheme/textures/block`, `assets/icheme/lang`.

## Open items

- Main thread or owner: plan decisions D1 (shells and drafts with no saved number), D2 (B5 in P2), D3 (`powerReady`), D4 (a deferred `pressure_valve` at schema 37 is refused).
- Left from part 1: `equipment_cladding_flat` (+ `_n`, `_s`) kept for `ReflectionClassTest`; A6 (`CalculatorColumn.saveForm`) and A7 (6-field `Snapshot`) found.
- C2 needs the translation commit at merge preparation (39 keys gone from en_us only).
- B1 to B9: build per the plan, packages P1 to P3.

## History

- 2026-11-24: review of `main` at `bf71e5866`, sub-thread of the main thread; scope widened twice by the owner (tests and translation keys; old-world compatibility tied to one update is removable). No Gradle run. Scratch in `tmp/obsolete-compat-review/`.
- 2026-11-24: part 1 on `claude/obsolete-compat-review-bbc62d`: A1 `da959b83c`, A2 `0b660a1a2`, A4 `ffe76d275`, A3 `4ac9281bb` (new test helper `SnapshotBuilder`), C1 `c143d960b` (9 textures), C2 `87b008fcf` (39 en_us keys). `compileJava compileTestJava` and `testClasses compileFluidGameTestJava` pass at `--max-workers 4`. Part 2: the class B plan, the baseline rule line in `AGENTS.md` and `rules/saves.md`, the review's B0, B1, A5, B5, B7, C1 rows corrected (baseline = current number, no renumbering), rows A6 and A7 added.
- 2026-11-24: part-1 test run, the lane's own test step once (`LANE_OUT=tmp/obsolete-part1/lane LANE_WORKERS=4 LANE_FORKS=4 bash tools/merge-lane/lane.sh head test` at `6261ad015`): test 477 classes, 2890 tests, 1 failure; holdGates 12 classes, 89 tests; columnGates 70, 374; equipmentGates 12, 149 (UnitTextTest passed); 3502 tests in all. The one failure is `LanguageFilesTest.everyTranslationHasTheEnglishKeysAndArguments`: es_es, fr_fr, ja_jp and zh_cn each hold the 41 keys removed from en_us (C2 39, A1 2), and nothing else; the translation commit clears it. No other failure, no pinned reference moved. The GameTest and campaign steps are due (WorldTopologyLedger changed) and are left to the batch's final lane.
- 2026-11-24: class B build (owner approval), P1: A6 `9b6b151b4`, A7 `d55164bdf`, B1 `673ead927` (fluid facts read only schema 37; a facts record ending before a baseline field refuses; fluid corpus schema-1 to 36 and the extra images gone), B2 `79b8f16e1` (no envelope: refused, the D4 reset gone), B9 `4e494b7c9` (pollution schema 1 set aside). A5 held: FiredHeaterFuelTest, ReleasesTest and SteamHeaterCoilTest compile the VOID-kind burner. Runs: the edited test classes only (FluidFactsCompatTest 36, IntegrityTest 26, FluidCheckpointCodecTest 21, FluidCheckpointFormatTest 8, PollutionStoreCorpusTest 1, GroundStoreTest 5, WorldTopologyLedgerTest 16, FormatsTableTest 1; all pass).
- 2026-11-24: class B build, P2: B3 `66fa1ae9a` (control store reads only format 6; `powerReady` required, written true, ignored; `migratePower`, `restoreLegacyShells` and the legacy terminal shells gone; corpus `control-6-*.snbt`), B4 `f9b1ded50` (accessory store reads only facts schema 7; the sensors, modular-valve and state fields required; corpus `schema-7*.snbt`). B5 held: the baseline fluid image holds a saved `pressure_valve` control and about 20 test worlds register `PressureValve` valves. Runs: ControlSystemTest 32, AlarmSettingsTest 5, AccessoryStoreCompatTest 9, GaugeAccessoriesTest 14, LiquidLevelGaugeTest 3, SensorStoreTest 4, FormatsTableTest 1; all pass.
- 2026-11-24: class B build, P3: B8 `896288fd2` (the `column_calculator_v3` aliases and their GameTest), B7 `c833c4dd4` (the pre-W3 PUMP and CENTRIFUGAL_COMPRESSOR arm of `restoredControl`), B6 with K1 `093d4ff96` (decision D1: a shell cell, build record or simulator design whose shape lacks a field shape fields 18 requires, or a cell without `Box` or `LayoutRevision`, reads as retired and its structure is removed whole; a draft without one proposes the default design; the condensing-turbine alias, the absent-field defaults, the `Layout` stamp read and the shell's `StillFuel` copy gone; corpus shapes-1 to 17 gone, the constructor and simulator images written again at the baseline), rack images `401a0c307` (rack-1 and pipe-1 kept: current encodings). Runs: CrossflowEquipmentTest 6, EquipmentShapeCompatTest 26, EquipmentRefreshTest 10, SentDesignTagsTest 6, FluidFactsCompatTest 36, FormatsTableTest 1; all pass (the constructor and simulator images took one writing run each, as their tests ask).
- 2026-11-24: class B test run, the lane's own test step once (`LANE_OUT=tmp/obsolete-classb/lane LANE_WORKERS=4 LANE_FORKS=4 bash tools/merge-lane/lane.sh head test` at `0c04c7b1c`): test 658 classes, holdGates 10, columnGates 88, equipmentGates 36, fluidSolverRegression 1; 4936 tests, 1 failure: `LanguageFilesTest.everyTranslationHasTheEnglishKeysAndArguments`, the 41 keys of part 1 in es_es, fr_fr, ja_jp and zh_cn and nothing else (the translation commit clears it). No pinned reference moved. The regression, GameTest and campaign steps are due (`ControlFacts`, the deleted corpus images) and are left to the batch's final lane. A5 and B5 kept whole (main thread, option (a)); the plan's section 8 lists what stayed and why.
