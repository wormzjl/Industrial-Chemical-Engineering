# Performance mods and shader packs (2026-12-03)

**Status:** in progress since 2026-12-03, branch `claude/test-world-startup-crash-c29f8a`. Not merged.

The owner's test world crashed on generation; the fix led to a compatibility check of IChemE against the popular FPS and optimisation mods and shader packs, by code audit and by dev-client runs.

## History

- 2026-12-03 `d9a24d32e`: test world crash fixed. `EquipmentShellModel.getModelData`'s 3x3x3 light cache could not hold the drum skin's reach of two cells (since `1509ec25d`): an `ArrayIndexOutOfBoundsException` while batching sections, or a silently wrong slot. `DrumSurfaceLight.cached` covers the reach with a per-axis check; `DrumSurfaceLightTest` lights a whole drum skin through it. 25 selected classes, 148 tests, pass.
- 2026-12-03: static audit (subagent) and 11 dev-client runs (sub-session, minecraft-mcp bridge); see [COMPAT_REVIEW.md](COMPAT_REVIEW.md).
- 2026-12-03 `f31d91f5a`: startup crash with Moonrise fixed. `PlantExplosion` overrides `explode()` with its own ray march; `PlantExplosionMixin` removed. 40 selected classes (204 tests) and the 7 pollution GameTest batches pass.
- 2026-12-03 `a34487ac1`, `9bf8b7fe5` (D1): the test world's main display wall was blank through the plant's whole start (fill and warm-up, still running 4 minutes into every compat run), because the monitoring station cabled and wrote the wall only after the start. Owner: the wall works without the plant starting up. `YardStation` no longer waits on the start: it cables once its sockets bind and keeps the motors' power socket cells free (the one place the start's power cable would replace its cable); `PlantBuilder.cableRoute` may pass through same-medium cable, which `lay` joins, only where no air route exists, so every earlier route is unchanged. 31 selected classes (97 tests) pass. Review GameTest `review-control-yard`: the station wrote the wall at t=6 500 (the start's drive step; the start ended done at t=12 150), 20 of 21 sockets cabled; it fails on the desalter's data gland alone, the defect already recorded on `main` (2026-12-01-control-system: the gland faces its own vessel in every heading).
- 2026-12-03 `6610d038a` (D5): the desalter's data cable reaches its service case. At 1 m saddles the case on the front saddle stood in the shell's bottom block row; both glands faced along the vessel and their leads ran through the shell past `DataPorts`' 4 m reach, which then fell back to a shell cell. A post off the vessel and a head mount were shown and rejected (owner: "it should be on the equipment", then "Taller saddles"): the shell's bottom stands at 2 m, the case back on the front saddle in the free row under the vessel. Layout revision 8, the five desalter rows of the layout table moved (box one block higher, nozzles up one). The case search and the services gate check that each lead finds a free cell within reach, on the desalter only. 2 903 tests of the selection pass; review GameTest `review-control-yard` passes (16 tests), the monitoring cable reaching all 21 sockets.
- 2026-12-03 `5b6977ad1` (D2): owner chose "Finer facets under packs". `RenderDetail.FINE`: under a shader pack (the FLAT variant) a shell's rounds of 24 sides or more draw twice the sides and a head twice the bands; a finer piece in a cell no normal facet reaches is drawn by the shell cell beside it. `FineDetailTest` (area kept, facets doubled, a boot's 16 sides kept). Not seen in a client.

- 2026-12-04 `e38176f21`, `1493ddc28` (D6): the cable-reach survey on every kind. The services gate now walks each gland's lead as `DataPorts.create` does (own cells and interior, 4 m reach) on every kind: 111 shapes failed (most a lead running along a wall or in a base). The owner wants no case on its own post where the equipment can hold it ("try not use individual post whenever possible"). Fixes: `EquipmentServices.roundSupport` turns the case round its support to a face whose leads reach (drums, heaters, air coolers, chimneys), outward or sideways, never toward the equipment's middle (on the 0.5 m vertical drum that turn had put the case under the shell between its legs, where the instrument cable found no face: `fittedProbeRoutesQualifyAtConstructorSizeExtremesAndBothDetails` failed, and the drum went back to its post); the induced-draft tower's basin wall flush with its casing ("Rim flush with casing"); a large motor's or generator's base one cell wider at the case's end where no free cell lies within reach of the FE gland ("Base one cell wider"); `shaftEnd` reaches 5 columns. Revisions: motor and generator 5, cooling towers 5, air cooler, vertical heater and chimney 4, drum layout 3; the layout table's rows of these kinds moved (cabin heater: terminal only). `EquipmentServicesTest` 8 of 9 and `EquipmentLayoutGoldenTest` 6 of 6 pass; `passiveVesselsKeepManualTopInstrumentsAndAutomaticUnitsHaveNone` fails on `main` too: it expects a drum's three top probes, and the control system's sample tap (`f8bb41a51`) made four; it is in `left-out.txt`, so no lane ran it since. Renders in `tmp/gland-reach/` (not tracked).

## Documents

- [COMPAT_REVIEW.md](COMPAT_REVIEW.md): runs, defects, audit findings against the runs.
- `research/2026-12-03-performance-mod-compat/` (main checkout): the audit and run reports, key shots.

## Code areas

`client/model/DrumSurfaceLight`, `client/model/EquipmentShellModel`, `runtime/pollution/PlantExplosion`, `icheme.mixins.json`, `testworld/YardStation`, `testworld/ControlYard`, `testworld/PlantBuilder`, `science/equipment/DesalterDesign`, `science/equipment/EquipmentServices`, `science/equipment/RenderDetail`, `science/equipment/ShapeRasterizer`, `science/equipment/MotorDesign`, `science/equipment/CoolingTowerDesign`, `science/equipment/AirCoolerDesign`, `science/equipment/VerticalHeaterDesign`, `science/equipment/ChimneyDesign`.

## Open

- D2: finer facets built (`RenderDetail.FINE`), not seen under a pack; the light still steps per facet, at half the angle (4.5 degrees on a 4 m shell).
- D6: every kind's glands reach a free cell; still on their own post: 2 air cooler shapes, 3 vertical heater shapes, 2 natural-draft tower shapes, and the 0.5 m vertical drum and 2 exchanger shapes (these three as on `main`); converters, the electric still and substations by design. None seen in a client.
- `EquipmentServicesTest.passiveVesselsKeepManualTopInstrumentsAndAutomaticUnitsHaveNone` fails on `main` since the drum's sample tap (`f8bb41a51`, batch 2026-12-01-control-system); not this batch's.
- D3: MakeUp UltraFast darkens IChemE equipment; cause not checked.
- D1 fixed in code; not yet seen in a client.
- Audit F1 (overlay lag under Iris), F3 (rotating-part shading under a pack), F10 (ModernFix lazy models): confirmed or untested mechanisms, not fixed.
- No client relaunch with Moonrise after the fix.
- Merge: CHANGELOG, version, code guide (the pollution chapter's mixin mention, if any), on the owner's word.
