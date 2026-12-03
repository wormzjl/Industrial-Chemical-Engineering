# Performance mods and shader packs (2026-12-03)

**Status:** in progress since 2026-12-03, branch `claude/test-world-startup-crash-c29f8a`. Not merged.

The owner's test world crashed on generation; the fix led to a compatibility check of IChemE against the popular FPS and optimisation mods and shader packs, by code audit and by dev-client runs.

## History

- 2026-12-03 `d9a24d32e`: test world crash fixed. `EquipmentShellModel.getModelData`'s 3x3x3 light cache could not hold the drum skin's reach of two cells (since `1509ec25d`): an `ArrayIndexOutOfBoundsException` while batching sections, or a silently wrong slot. `DrumSurfaceLight.cached` covers the reach with a per-axis check; `DrumSurfaceLightTest` lights a whole drum skin through it. 25 selected classes, 148 tests, pass.
- 2026-12-03: static audit (subagent) and 11 dev-client runs (sub-session, minecraft-mcp bridge); see [COMPAT_REVIEW.md](COMPAT_REVIEW.md).
- 2026-12-03 `f31d91f5a`: startup crash with Moonrise fixed. `PlantExplosion` overrides `explode()` with its own ray march; `PlantExplosionMixin` removed. 40 selected classes (204 tests) and the 7 pollution GameTest batches pass.
- 2026-12-03 `a34487ac1`, `9bf8b7fe5` (D1): the test world's main display wall was blank through the plant's whole start (fill and warm-up, still running 4 minutes into every compat run), because the monitoring station cabled and wrote the wall only after the start. Owner: the wall works without the plant starting up. `YardStation` no longer waits on the start: it cables once its sockets bind and keeps the motors' power socket cells free (the one place the start's power cable would replace its cable); `PlantBuilder.cableRoute` may pass through same-medium cable, which `lay` joins, only where no air route exists, so every earlier route is unchanged. 31 selected classes (97 tests) pass. Review GameTest `review-control-yard`: the station wrote the wall at t=6 500 (the start's drive step; the start ended done at t=12 150), 20 of 21 sockets cabled; it fails on the desalter's data gland alone, the defect already recorded on `main` (2026-12-01-control-system: the gland faces its own vessel in every heading).

## Documents

- [COMPAT_REVIEW.md](COMPAT_REVIEW.md): runs, defects, audit findings against the runs.
- `research/2026-12-03-performance-mod-compat/` (main checkout): the audit and run reports, key shots.

## Code areas

`client/model/DrumSurfaceLight`, `client/model/EquipmentShellModel`, `runtime/pollution/PlantExplosion`, `icheme.mixins.json`, `testworld/YardStation`, `testworld/ControlYard`, `testworld/PlantBuilder`.

## Open

- D2: faceted curved shells under every shader pack (Iris replaces vertex normals with face normals on Sodium chunk geometry). Owner choice.
- D3: MakeUp UltraFast darkens IChemE equipment; cause not checked.
- D1 fixed in code; not yet seen in a client. The desalter's interface reading stays off the cable until its data gland moves (a layout change, recorded in 2026-12-01-control-system).
- Audit F1 (overlay lag under Iris), F3 (rotating-part shading under a pack), F10 (ModernFix lazy models): confirmed or untested mechanisms, not fixed.
- No client relaunch with Moonrise after the fix.
- Merge: CHANGELOG, version, code guide (the pollution chapter's mixin mention, if any), on the owner's word.
