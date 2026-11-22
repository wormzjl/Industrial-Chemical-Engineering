# Equipment reflections (2026-11-18)

Status: Base pass in 0.35.3. Equipment and pipeline satin finishes under client review on `claude/large-column-surface-shader-f22680`.

Owner, 2026-11-18: "Improve equipment surface effect, need some better metal reflections", "use shaders if
necessary"; from the main thread's software preview: "Build B, and make every custom shader in the mod configurable".
B is a view-dependent reflection pass in the mod's own shader over the chunk-meshed equipment.

## History

- 2026-11-18: the pass and the switches built (commits on the branch; the main thread designed it, an Opus sub-thread
  built it). Sheen decision (a): the shells bake no sheen while the pass draws (`ShellVariant.REFLECTED`), with a fade
  over the last quarter of the range. Depth pull measured in `ReflectionDepthTest` (0 failing pixels in 180 cases).
  21 plain sprites got LabPBR `_flat` maps. Selected tests on the final code: 52 + 4 classes, 407 tests, 0 failures;
  the seven new or changed classes before them. `REFLECTION_PASS_REVIEW.md`.
- 2026-11-18, part 3 (owner: "Improve sight glass bubble animation, it should be moving with the fluid direction"): bubbles carried by the published speed with the rise on vertical runs, a stratified horizontal run, stretch with speed, phase kept by integration; the `sight_glass` shader and its switch; the speed byte on the sight glass display (no protocol number: owner, display-only data); `SightGlassMotionTest`; `tools/sight-glass-frames/`; review section 12.
- 2026-11-18, part 4 (owner, from the client: the large column "very weird from below", "too shiny", the heater crossover, the platforms, "in-line with pipes", "doesn't need to reflect color", "doesn't need to be real reflection"): the pass is a grey gloss (the horizon's brightness by Fresnel plus the sun's highlight, the base kept by 1 - F), no sky image and no colour; STEEL and CLADDING F0 0.20, new GALVANISED for grating; structure pipe runs (`Mesh.Facet.run`) left out as laid pipes are. Review section 13. Branch `claude/large-column-surface-shader-f22680`.

- 2026-11-19: Satin paint and rougher pump castings use broad highlights. Bare steel and jacketed vessels pick up a stronger directional band. The native pass caps the grazing share, keeps grating subdued and omits tagged pipe runs and fittings at both detail levels. Pump separators and seal pots use vessel paint. Commits `157209343` and `86e81ec1a`. Checks passed for the renderer and textures (618 tests), then for the pump and nozzle changes (332 tests).

- 2026-11-19: Measured the native satin effect in eight matched plant-view windows. The GPU stage gained 0.033 ms per frame and mean throughput fell 7.3% at 1280 × 720 on an RTX 4070 Ti.

- 2026-11-19: Indexed the satin mesh and removed texture subdivisions on uniformly lit flat faces. Matched plant benchmark recovered 54.7% of the GPU stage overhead. Both detail levels matched the reference across the tested shadows.

- 2026-11-19: Applied satin finishes to laid pipelines, rack fluid lanes, connection nozzles and metallic pipework on equipment. Pipe and flange paint select their finishes independently. Normal and low detail use the geometry and connection sizes of the chunk model. Verified 425 selected tests including the final pipeline-geometry rerun. In the four-block elbow and flanged spool software render, 880 reflection triangles at NORMAL and 496 at LOW followed the same line. The earlier indexed-mesh timings were measured before pipeline geometry joined the pass.

- 2026-11-20 — Added fine mill grain and continuous world-space tonal variation to laid pipe, fluid rack lanes, fitting stubs and equipment pipework at both detail levels. Painted pipe has gentler variation. Compared three parallel 18-block runs in a software render.
- 2026-11-20 — Fixed the angled shoulder on wide pipe elbows directly above equipment nozzles. A shorter weld neck leaves room for a tangent quarter bend while retaining the mating flange. Compared the original and revised geometry at both detail levels and checked the mesh seams in all four horizontal directions.

- 2026-11-20 — Corrected the repeating reflection shadow under a laid pipe over solid ground. In an offline five-block run of 0.5 m pipe, the maximum horizontal variation in reflected skylight on a uniform floor fell from 76.60% to 0.07% of the full range at both detail levels. Across 48 drawn diameters it stayed below 0.26% after the fix. Open air stayed uniform, and the support edge and roof shadow remained visible. All 116 tests selected across 16 affected classes passed.

- 2026-11-20 — Fixed the near-camera reflection streak beneath the shell-and-tube exchanger in `b78dc4978`. Replayed the affected view on the GPU and screened the other equipment and line fixtures. The 570 affected tests passed.

- 2026-11-20 — Smoothed lighting on the horizontal drum barrel, heads and boot. The hard edge in the saved V-101 replay dropped from eight brightness levels to one at normal detail, and low detail now picks up the same underside shadow. Verified 120 selected tests across 17 classes.

- 2026-11-20 — Added a contact shadow at the curved joint where the vertical boot meets a horizontal drum. The saved V-101 close-up shows a softer transition at both detail levels. All 395 focused rendering and equipment tests passed.

- 2026-11-20 — Combined closely spaced bottom access levels where one clear ladder flight reaches the next landing. C-101 now has four landings and four manways. Compared both render detail levels, checked the layout refresh with all 15 process pipes attached and passed 429 selected tests.

- 2026-11-22 — Replaced the shared paintable shell and head albedos with finer satin grain at 32 texels/m, matching the laid pipe's texel density. Both albedos average grey 236 and the matching flat maps retain the satin-paint finish. The exchanger channel cover, casing flanges and equipment-side nozzle flanges use the same body paint and finish as the shell. The pipe-run flange and the dark fasteners use their own finishes. Compiled the two changed model classes, verified the generated sprites and compared matched Normal and Low software renders. Minecraft and model test suites are reserved for the owner.

## Documents

- [COLUMN_LOWER_ACCESS_REVIEW.md](COLUMN_LOWER_ACCESS_REVIEW.md) records the lower landing change, the before-and-after drawings and the saved-layout refresh.

- [HORIZONTAL_DRUM_REVIEW.md](HORIZONTAL_DRUM_REVIEW.md) records the saved V-101 lighting, the normal- and low-detail replay and the shell lighting regression checks.

- [CLOSE_CAMERA_REVIEW.md](CLOSE_CAMERA_REVIEW.md) records the heat-exchanger underside reproduction, the horizontal-drum control and the screen of other equipment and line fixtures.

- [INDEXED_MESH_REVIEW.md](INDEXED_MESH_REVIEW.md) records recovery against the original run, geometry counts and shadow verification.

- [SATIN_PERFORMANCE_REVIEW.md](SATIN_PERFORMANCE_REVIEW.md) records the on/off frame and GPU results, scene and measurement method.

- [REFLECTION_PASS_REVIEW.md](REFLECTION_PASS_REVIEW.md): the law and table, how it draws, the depth pull and its
  measurement, counts, the sheen decision, the shader and switch table, tests, what is not verified, owner options O1 to O5.

## Code areas

`client/EquipmentReflectionRenderer`, `client/model/ReflectionClass`, `ReflectionLaw`, `ReflectionDepth`,
`ReflectionMesh`, `ShellVariant` (REFLECTED), `EquipmentShellModel` (sheen by variant), `EquipmentBodyRenderer`;
`client/fx/FxShaderProgram`, `FxShaders`, `FxPath` (per kind), `FxBatch`; `InstrumentRenderer` (wiring switch);
`ClientConfig` (`[effects]` keys); part 3: `science/equipment/SightGlassGeometry` (the motion law), `client/SightGlassRenderer`, `runtime/fluid/PipePresentation` (`SightGlass.speed`, `flow`), `network/FluidNetwork` (the speed byte), `FxRenderTypes.SIGHT_GLASS`, `assets/icheme/shaders/core/sight_glass.*`, `tools/sight-glass-frames/`; `assets/icheme/shaders/core/equipment_reflection.*`; the shell model JSON's flat keys
and 63 sprite files; `tools/pbr-textures/equipment_textures.py`; `tools/reflection-render/`.

## Open items

- A dev-client look at the sight glass bubbles (owner's call).

- A dev-client look (owner's call): the look in daylight, at night and in rain, near and at the range edge, with Sodium,
  with a pack (the `_flat_s` maps).
- Owner options O2 (moving parts), O3 (range edge), O4 (metal highlight colour), O5 (options screen).
