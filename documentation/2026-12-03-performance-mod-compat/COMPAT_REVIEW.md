# Performance mods and shader packs: compatibility review

IChemE 0.39.0 on NeoForge 21.1.219, Minecraft 1.21.1. Two checks, 2026-12-03:

- a static audit of the render and mixin code against the other mods' jars (`research/2026-12-03-performance-mod-compat/AUDIT_REPORT.md`);
- 11 dev-client launches through the minecraft-mcp bridge, a new `icheme:column_test` world each, six fixed viewpoints (`research/2026-12-03-performance-mod-compat/RUNS_REPORT.md`, shots in `shots/`).

Versions tested (Modrinth, sha512-checked): Sodium 0.8.13, Sodium Extra 0.9.5, Iris 1.8.14-beta.1, Embeddium 1.0.15, Distant Horizons 3.3.3, ModernFix 5.28.0, FerriteCore 7.0.3, ImmediatelyFast 1.6.15, Entity Culling 1.12.2, Lithium 0.15.4, Moonrise 0.1.0-beta.15, ScalableLux 0.1.0.1, Noisium 2.3.0. Shader packs: Complementary Reimagined r5.10, BSL 10.1.8, Photon 1.4, Sildur's Vibrant 2.02 Extreme, MakeUp UltraFast 9.6b. Not tested: LambDynamicLights (needs Fabric API), More Culling (needs Cloth Config), Radium (replaced by Lithium's NeoForge build).

## Runs

| Run | Mods | Result |
|---|---|---|
| R0 | none | Works. The test world generates (crash fix `d9a24d32e`). Main display wall blank (D1) |
| R1 | Sodium, Sodium Extra, ModernFix, FerriteCore, ImmediatelyFast, Entity Culling, Lithium, Noisium | Works, as R0 |
| R2 x5 | R1 + Iris, each pack | Works; faceted drum light (D2) in every pack; MakeUp darkens IChemE equipment (D3) |
| R3 | Embeddium, ModernFix, FerriteCore, ImmediatelyFast, Entity Culling | Works, as R0; display wall not culled; drum gloss clean at grazing angles |
| R4 | Sodium, Moonrise | Crash at startup (D4), fixed in `f31d91f5a` |
| R5 | Sodium, ScalableLux, Lithium | Works, as R0 |
| R6 | Sodium, Iris, DH 3.3.3, Complementary | Works, with D2; far plant drawn as grey voxel shapes |

Every run that started: no ERROR line and no held network. No IChemE class in any WARN except one mip-level note on `controller_front` (96x104).

## Defects

- **D4, fixed:** with Moonrise the game stopped at bootstrap. `PlantExplosionMixin`'s `@Redirect`s into `Explosion.explode` failed to apply after Moonrise rewrote that method, and `defaultRequire: 1` made the failure fatal. Lithium replaces the same loop (audit F7). `PlantExplosion` now overrides `explode()` with Minecraft's block ray march over its own terrain view; the mixin is removed. Not yet relaunched with Moonrise in a client.
- **D2, mitigated (owner: "Finer facets under packs"):** under every shader pack a curved shell lights in one flat step per facet. Read in Iris 1.8.14's jar: with Sodium, `XHFPTerrainVertex.write` computes one face normal per quad from its four corners (`NormalHelper.computeFaceNormalManual`) and writes it for all four vertices. Sodium's chunk vertex carries no model normal. The smooth vertex normals IChemE bakes are therefore lost on chunk geometry under a pack. A shell has `4 ceil(0.75 pi D)` facets (40 for a 4 m drum, a 9 degree step). Under a pack the chunk drawing now doubles a shell's facets (`RenderDetail.FINE`): a 4.5 degree step. Not seen in a client.
- **D3, open:** under MakeUp UltraFast, IChemE equipment draws dark slate while vanilla blocks look normal. Cause not checked.
- **D5, fixed (`6610d038a`), not a compatibility defect:** no data cable reached a desalter (its glands' leads ran in its shell past the 4 m reach). Saddles 2 m high, the case on the front saddle in the free row under the vessel.
- **D1, fixed (`9bf8b7fe5`), not a compatibility defect:** the control yard's main display wall was blank in every run, R0 included. The monitoring station waited for the plant's whole start before cabling and writing the wall; it now cables once its sockets bind, whatever the start does.

## Audit findings against the runs

| Audit | Run result |
|---|---|
| F1 one-frame overlay lag under Iris (confirmed in the Iris 1.8.14 jar: `FullyBufferedMultiBufferSource.endBatch(RenderType)` is empty) | Not caught: the background client repaints about 1 s after a turn. Still a confirmed mechanism |
| F2 no shadows from stage-event geometry under a pack | Shells, column, drums, pipes, heaters cast shadows; pump and motor cast one under Sildur's. The test world has no cooling tower or floating roof |
| F4 stale vertex format after a pack toggle | Not seen (K off and on) |
| F5 shells flat under packs | Seen: no relief under any pack |
| F6 Sodium slice margin | Confirmed in Sodium 0.8.13: `LevelSlice.NEIGHBOR_BLOCK_RADIUS = 2`, and `shadeQuad` keeps baked light by per-channel maximum |
| F7/F8 explosion mixin | Seen as D4 with Moonrise; fixed |
| F10 ModernFix lazy models | Not checked: the bridge could not trigger F3+T |
| F11 DH silhouettes | DH 3.3.3 draws grey voxel shapes at 300 and 500 blocks |
| F13 Embeddium gloss | Not seen |
| F14 Entity Culling display wall | Not seen (pad wall) |
