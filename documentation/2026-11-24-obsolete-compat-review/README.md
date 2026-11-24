# Obsolete compatibility review

Purpose: find the code, tests, assets and translation keys that `main` still carries for obsolete features, obsolete equipment and old worlds, after the one-valve exchanger bypass (removed on `claude/hold-trace-c236d8`) showed the pattern.

Status: 2026-11-24: A1 to A4, C1, C2 removed on `claude/obsolete-compat-review-bbc62d` (compiled; test run pending the main thread); class B planned, not built. Not merged.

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
- Main thread: the part-1 test run (affected selection of 868 classes; the lane-file form is blocked by agent-guard).
- Left from part 1: `equipment_cladding_flat` (+ `_n`, `_s`) kept for `ReflectionClassTest`; A6 (`CalculatorColumn.saveForm`) and A7 (6-field `Snapshot`) found.
- C2 needs the translation commit at merge preparation (39 keys gone from en_us only).
- B1 to B9: build per the plan, packages P1 to P3.

## History

- 2026-11-24: review of `main` at `bf71e5866`, sub-thread of the main thread; scope widened twice by the owner (tests and translation keys; old-world compatibility tied to one update is removable). No Gradle run. Scratch in `tmp/obsolete-compat-review/`.
- 2026-11-24: part 1 on `claude/obsolete-compat-review-bbc62d`: A1 `da959b83c`, A2 `0b660a1a2`, A4 `ffe76d275`, A3 `4ac9281bb` (new test helper `SnapshotBuilder`), C1 `c143d960b` (9 textures), C2 `87b008fcf` (39 en_us keys). `compileJava compileTestJava` and `testClasses compileFluidGameTestJava` pass at `--max-workers 4`. Part 2: the class B plan, the baseline rule line in `AGENTS.md` and `rules/saves.md`, the review's B0, B1, A5, B5, B7, C1 rows corrected (baseline = current number, no renumbering), rows A6 and A7 added.
