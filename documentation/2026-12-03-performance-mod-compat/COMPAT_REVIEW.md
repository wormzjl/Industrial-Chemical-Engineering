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
- **D6, fixed (`e38176f21`), not a compatibility defect:** the services gate, walking each gland's lead as `DataPorts.create` does on every kind, failed on 111 shapes: a lead along a wall, in a base or in a basin lip ran past the 4 m reach. Expected: each gland's lead leaves the equipment into a free cell, so a cable laid there binds. Owner rule: the case stays on the equipment, no free-standing post where avoidable. The case now turns round its support to a face whose leads reach, outward or sideways, never toward the equipment's middle (`roundSupport`: drums, heaters, air coolers, chimneys); the induced-draft tower's basin wall is flush with its casing (owner: "Rim flush with casing"); a large motor's or generator's base is one cell wider at the case's end where the FE gland has no free cell in reach (owner: "Base one cell wider"). Still on a post: 2 air cooler, 3 vertical heater, 2 natural-draft tower, the 0.5 m vertical drum and 2 exchanger shapes (the drum and exchangers as on `main`); converters, the electric still and substations by design.
  Follow-up `d4cd0149d` (owner: "fix?"): the case search tries every clear support point before a post (`ServiceSurface.supports`), a natural-draft tower's case goes further round its basin wall, an air cooler's case sits on the corner leg's front face (owner's pick E), and `roundSupport` may turn toward the middle again. The 0.5 m drum and exchanger had no room for a case; the least sizes rise (owner's picks): a standing drum 1 m, a lying drum 1.5 m, an exchanger shell 0.75 m with tubes three shells long. Now on a post: converters, the electric still and substations only.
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

## Merge

- Code guide: `client-rendering.md` (the drum light cache, fine detail under a pack), `pollution.md` (`PlantExplosion`'s own ray march, no mixin), `wired-control-power.md` (snapshot only: the station's text came with `9bf8b7fe5`), `equipment-geometry.md` and `equipment-designs.md` (the case turned round its support, the reach check on every kind, the stepped base), `cooling-towers.md` (the basin wall flush).
- Tutorial: no change. No step, screen, key or picture names a service case's place, a saddle's height or a basin rim.
- Translation: none; `en_us.json` unchanged.
- Final lane at `dd07046c5`: 3 425 of 3 426 tests and the 159 GameTests pass; campaigns as the stored baseline (no new hold). Its one failure, the fan tower's outlet root outside the flush basin wall, fixed in `65626c6ab` and checked by a targeted run (owner: no second lane): `CoolingTowerGeometryTest`, `EquipmentLayoutGoldenTest`, `EquipmentServicesTest` (8 of 9: `passiveVesselsKeepManualTopInstrumentsAndAutomaticUnitsHaveNone` fails on `main` since `f8bb41a51` and is left out of the lane).
- After the merge, `2225772aa`: that test checks the three heads and leaves the sample tap to `SampleTapTest`; `EquipmentServicesTest` 9 of 9.
- Version: 0.39.1 (owner).
- Posted-case follow-up `d4cd0149d`: code guide `equipment-geometry.md` (every support point, the leg's front face, `minDiameter`), `equipment-designs.md` (exchanger shell 0.75 to 2.5 m, line counts), `simulator-sizing.md` (a drum's least diameter by orientation). Tutorial: no text change; the still film's receivers are 1 m drums, drawn by the film's code. Translation: the constructor's diameter and shell hints in the four languages, one commit. No tool folder made or removed; the drawing tool's least exchanger scene is 0.75 by 3 m. Final lane at `00ad33c37` since `dd07046c5`: 4 136 of 4 138 tests (both failures the removed sizes, fixed in `01cd78a16`), 159 GameTests, campaigns as the baseline except two `wall deadline` holds that replay clean. Left-out methods near the change run by name: two more removed-size fixes, four older failures (on `main` too, noted in `left-out.txt`). Test world: `review-control-yard` (all 21 plant sockets bound) and `review-column-test-world` pass.
- The four older left-out failures, fixed in `dca421f4e` (owner: "Fix four left-out test failures found on main"), each in the stage it belongs to:
  - `ProcessUnitTest.everyShaftEndMeetsAFreeBlockForItsShaft`: expected a free shaft block beyond each coupling. On the 0.3 to 0.8 m centrifugal compressor a sign plate of its case (M003, x 1.72, y 1.37 to 1.69, z 4.70 to 5.02) stood in cell (1, 1, 5), the shaft block; the case itself was not in it. `EquipmentSigns` keeps plates out of each shaft end's block as out of a nozzle's pipe block. Compressor layout 4 to 5; the 0.3 m row has 21 shell cells, not 22. Behind it, the test's list of electric kinds lacked the substation (its FE terminal by design); added.
  - `ProcessUnitTest.aPlayerClimbsEveryLadderAndGetsOffAtItsLanding`: the 4 m and larger liquid converter's floating-roof tank has its ladder 0.2 m off the shell, but the slab reached only 0.25 m past the shell. The climb zone (0.85 m out) lay over the ground, 0.15 m under the ladder's foot, below the climbable band (foot less 0.1 m): the player stood at the rungs and never got on. The slab now reaches `STANDOFF` + `Climb.REACH` (1.0 m) past the shell on the ladder's side. Liquid converter layout 3 to 4; the 4 m box grows from 12 to 13 m in x; of the table's rows only the 20 m one gains cells (20 slab cells). No nozzle moved.
  - `DeviceTourTest.everyStopStandsOnItsPageAndTheFirstOnEveryDevice`: the exchanger tour's third stop named `reading:outlet_temperature`, a key gone since the Tube, Shell and bypass sections (`c91090b66`). It names `bypass:mixed_temperature`, the reading its text describes.
  - `ColumnBlockTest.noNoteSitsOnALineOrAPartAtAnySettingOfTheDoor`: the names written out (`4f10bb1adc`) made "Condenser" (54 px at the gates' width) run into the reflux pump and "Pumparound 1" (72 px) into the tower, its tracks and the feed and steam valves (102 487 hits over the sweep). The condenser's name is centred on the free run between the tower's vapour line and the reflux pump; the pumparound mark is its tag `PA1` (the calculator's tag form, kept by the no-abbreviation rule; the part's hover still reads "Pumparound 1 exchanger"). Translations take each language's calculator tag (RC, 中). Agent's choice, open to veto.
  - A probe over every size of every kind: only the compressor and the liquid converter change cells, both with a raised revision.
  - Runs: the selection since `ebbeeab7a` (`affected.mjs select`), 3 533 tests (test 483 classes, holdGates, equipmentGates 41), all pass; 14 left-out methods by name (the four and the ColumnBlockTest and ProcessUnitTest methods near the change), all pass. The four stay left out of the lane (cost), their notes updated.
  - Code guide: `equipment-geometry.md` (signs keep out of a shaft block), `equipment-designs.md` (the converter's slab), `simulator-screen.md` (line count). Tutorial: the tour stop's anchor only, no text. No tool folder made or removed.
- Version: 0.39.2 (owner: "merge when done").
- Tools: no tool folder made or removed; `tools/column-soak/ColumnSoakReviewWorld.java` follows `ControlYard`. The survey's scratch (`tmp/gland-reach/`) is not tracked.
