# Performance mods and shader packs (2026-12-03)

**Status:** in progress since 2026-12-03, branch `claude/test-world-startup-crash-c29f8a`. Not merged.

The owner's test world crashed on generation; the fix led to a compatibility check of IChemE against the popular FPS and optimisation mods and shader packs, by code audit and by dev-client runs.

## History

- 2026-12-03 `d9a24d32e`: test world crash fixed. `EquipmentShellModel.getModelData`'s 3x3x3 light cache could not hold the drum skin's reach of two cells (since `1509ec25d`): an `ArrayIndexOutOfBoundsException` while batching sections, or a silently wrong slot. `DrumSurfaceLight.cached` covers the reach with a per-axis check; `DrumSurfaceLightTest` lights a whole drum skin through it. 25 selected classes, 148 tests, pass.
- 2026-12-03: static audit (subagent) and 11 dev-client runs (sub-session, minecraft-mcp bridge); see [COMPAT_REVIEW.md](COMPAT_REVIEW.md).
- 2026-12-03 `f31d91f5a`: startup crash with Moonrise fixed. `PlantExplosion` overrides `explode()` with its own ray march; `PlantExplosionMixin` removed. 40 selected classes (204 tests) and the 7 pollution GameTest batches pass.

## Documents

- [COMPAT_REVIEW.md](COMPAT_REVIEW.md): runs, defects, audit findings against the runs.
- `research/2026-12-03-performance-mod-compat/` (main checkout): the audit and run reports, key shots.

## Code areas

`client/model/DrumSurfaceLight`, `client/model/EquipmentShellModel`, `runtime/pollution/PlantExplosion`, `icheme.mixins.json`.

## Open

- D2: faceted curved shells under every shader pack (Iris replaces vertex normals with face normals on Sodium chunk geometry). Owner choice.
- D3: MakeUp UltraFast darkens IChemE equipment; cause not checked.
- D1: the test world's main display wall is blank, R0 included; separate from compatibility.
- Audit F1 (overlay lag under Iris), F3 (rotating-part shading under a pack), F10 (ModernFix lazy models): confirmed or untested mechanisms, not fixed.
- No client relaunch with Moonrise after the fix.
- Merge: CHANGELOG, version, code guide (the pollution chapter's mixin mention, if any), on the owner's word.
