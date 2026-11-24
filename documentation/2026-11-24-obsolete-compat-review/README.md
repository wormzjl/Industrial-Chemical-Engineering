# Obsolete compatibility review

Purpose: find the code, tests, assets and translation keys that `main` still carries for obsolete features, obsolete equipment and old worlds, after the one-valve exchanger bypass (removed on `claude/hold-trace-c236d8`) showed the pattern.

Status: Review done 2026-11-24; nothing removed.

Scope (owner, 2026-11-24): the mod is not released, so worlds of older versions need not load. The general, future-proof compatibility system stays; compatibility tied to one past update is removable.

## Documents

- [OBSOLETE_COMPAT_REVIEW.md](OBSOLETE_COMPAT_REVIEW.md): summary, findings table (A dead branches, B old-world compatibility, C assets and keys, D tests, K known items) and the look-alikes kept on purpose.

## Code areas

- Client exchanger Overview (`ExchangerOverview`, `ExchangerOverviewData`, `ExchangerFigure`).
- Saves: `runtime/fluid/FluidFacts` and its sections, `FluidCheckpointCodec`, `runtime/control/ControlFacts`, `runtime/power`, `runtime/instrument/AccessoryFacts`, `InstrumentService`, `science/equipment/ShapeRepair`, `EquipmentRefresh`, `ShapeRasterizer`, `EquipmentShellBlockEntity`, `StillFuelInventory`, `Breaches`, `SavedEquipment`, the registries' aliases.
- Assets: `assets/icheme/textures/block`, `assets/icheme/lang`.

## Open items

- Owner: B0, reword `AGENTS.md` "Saves and data formats" and `rules/saves.md` for a pre-release baseline reset; then B1 to B9 in one removal batch.
- Owner: A5 and B5 after one reachability check each.
- A1 to A4, C1, C2: removals with no owner decision needed; C2 needs a translation commit.

## History

- 2026-11-24: review of `main` at `bf71e5866`, sub-thread of the main thread; scope widened twice by the owner (tests and translation keys; old-world compatibility tied to one update is removable). No Gradle run. Scratch in `tmp/obsolete-compat-review/`.
