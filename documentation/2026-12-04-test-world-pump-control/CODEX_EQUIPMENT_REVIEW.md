# Codex equipment, models and rendering: review and consolidation

Batch `2026-12-04-test-world-pump-control`. Review of the 58 Codex commits of 2026-12-05 and 2026-12-06 (first `dff17840a`, tip `1eb0c1335`) that touch equipment, models, rendering, blocks, items, racks, pipe laying and paint. The GUI, control, fluid runtime, test world and tutorial commits are reviewed by the batch's GUI and runtime review thread, which also owns the DCS display walls. This file replaces eight Codex reviews; the last commit that holds them is named at the end. Branch `claude/codex-review-equipment-3338c1`.

## Summary

- Five read-only reviews (racks, lines, models, client, blocks) found 105 rows: 22 defects, 9 rule breaches, the rest dead code, duplication, isolated patches, history comments and doc errors. Each row, its status and its evidence is in the findings table.
- An all-size layout sweep (every designed kind at every constructor size and its minimum, default and maximum length, heading north, default support: 1,368 shapes) found 13 shapes in 6 kinds whose cells Codex changed without a layout revision bump, each bisected to its commit (L1: revisions bumped). No nozzle pipe block moved anywhere; no role has more than one nozzle (M7).
- Owner and batch-thread decisions D1, D2, M1 to M7, L1, B1 to B4, C-1 to C-4 and R1 to R4 are all built, each with a test where one can run headless.
- Defects fixed: the nozzle finish refresh at bind, Bare equipment paint (D2), a pipe that loads before its valve host, the rack tint on meshing threads, a grid bay's hidden corner post, the PSV removal path (B1), install sight and obstruction (B2, B3), the retired-kind FE socket, the horn's range (C-1), `Math.hypot` in the desalter feed supports. Corpus: `schema-37-grid` and `rack-3-grid`.
- Consolidated without moving any cell or drawing (proved by the sweep and the 243-scene drawing export): one radial nozzle rule, one tube side count, the feed material chosen once, `LineGeometry.tube`, `Structure.withPaint`, one ghost helper, one grid flange rule, the dead rack code, the game-unreached reflection code moved to `src/test`.
- Tests: 4 deleted for guarding no behaviour, 13 more removed with the R1 behaviour, 20 rewritten against behaviour, one added per fix. Four tests Codex left failing are rewritten (two unit, two GameTest); no lane candidate.
- My own slip: `786a2242a` broke the compile (an "extra copy" that widened a type); `05ded6eb5` restores it.

## Decisions

| Id | Question | Options (recommended first) | State |
|---|---|---|---|
| D1 | aba054951 removed the item `icheme:pipeline_tool` and the components `pipeline_tool_settings`, `pipe_laying_data`, `pipe_laying_power` with no alias | A alias; B accept the loss before release | B (2026-12-06): recorded in FORMATS.md, saves row "Piping Multitool item components" |
| D2 | Bare paint on equipment wrote `Paint.DEFAULT`, not the configured new-machine finish | A `IChemE.defaultPaint()`; B reword | A (2026-12-06): fixed, `e62b6bcf9` |
| M1 | dff17840a moved the three induced-draft tower rows (revision 6 to 7; 12 m shell 946 to 950, 14 m 1366 to 1370; fan-disc collision) | A approve; B revert | A (owner, 2026-12-06): approved; recorded in the `CoolingTowerDesign` layout history |
| M2 | a9ad91196 made service cases, service covers and instrument junction covers unpainted, reversing the 2026-11-06 rule "painted as the equipment it is mounted on" | A keep; B body paint | A (owner, 2026-12-06): service cases, service covers and instrument junction covers are unpainted; this supersedes the 2026-11-06 rule |
| M3 | Net flange finishes after 616dadb55 and 63c8514d2: casing rings in body paint, nozzle flanges after the line, pump flange pairs fixed steel | A confirm; B other | A (owner, 2026-12-06): casing rings in body paint; nozzle flanges after the joined line (bare: the material's own); pump flange pairs fixed steel |
| M4 | Desalter and motor service conduit is fixed bronze; the generator stays steel | A generator bronze; B keep | A (owner, 2026-12-06): the generator conduit turns bronze |
| M5 | Desalter valve covers carry the English words OIL IN, WATER IN, OIL OUT, BRINE OUT | A colour and arrow; B keep words | A (owner, 2026-12-06): colour and arrow, no words |
| M6 | Grate-boiler drain and substation breather keep ball corners | A tangent bends; B leave | A (owner, 2026-12-06): tangent bends |
| M7 | `ShapeRasterizer.registerFinishCoverage` throws on the placement and render path if a role has more than one nozzle | A keep; B log and draw unfinished | A (owner, 2026-12-06): kept; the sweep confirms no role has more than one nozzle at any constructor size |
| L1 | 13 rows in 6 kinds changed cells with no revision bump (see "Layout sweep") | A bump the revisions; B make the changes cell-neutral | A (owner, 2026-12-06): revisions bumped for the six kinds; golden table revision column only |
| B1 | Wrench removal of a pipe PSV keeps the joint its discharge pipe gave the host, so the process line runs into the relief line | A drop the joint; B keep and tell | A (owner, 2026-12-06) |
| B2 | Accessory install has no line-of-sight test (976567e48) | A sight ray ignoring the host and its joined pipes; B keep | A (owner, 2026-12-06); the drum-top-pipe fix stays |
| B3 | Nothing stops an accessory from being drawn inside a solid block | A collision test skipping host and joined pipes; B A plus other hosts; C accept | A (owner, 2026-12-06) |
| B4 | After a re-fit the kept cable does not bind to the new socket's fresh id | A record; B remount adopts an unbound endpoint at the same cell and face | A (owner, 2026-12-06): recorded here and in `instrument-accessories.md` |
| B5 | Induced towers are set to target mode at three call sites | A `CoolingTower.induced` starts in target mode; B document | not this review: the GUI and runtime thread owns those files |
| C-1 | The alarm horn is selected to 48 blocks but its asset cuts off at 16 (predates Codex) | A `attenuation_distance` 48 and one radius table; B select within 16 | A (owner, 2026-12-06) |
| C-2 | Ladder steps: one per block, upward only, local player only | A vanilla cadence and descent; B keep, fix the comment | A (owner, 2026-12-06) |
| C-3 | The small motor's terminal lid has no reflection class or sheen | A paint class and sheen; B leave | A (owner, 2026-12-06) |
| C-4 | `ReflectionLaw.sample` and `ReflectionClass.labSmoothness/labF0` are reached only by tests and `tools/reflection-render` | A documented exception; B move to `src/test` | B (owner, 2026-12-06) |
| R1 | 3c9b380d1: straight, corner, tee and vertical racks can no longer be placed (vertical rack: owner D4 of batch 2026-12-01) | A restore vertical placement; B confirm removal and delete the placement code | B (owner, 2026-12-06): grid bays only; `RackGeometry.placed`, `steep`, `preview` and their tests removed; saved directional racks keep the code that loads, realigns and draws them |
| R2 | Grid posts are measured from the minimum X and Z of the loaded part of the rack; extending a rack west or north moves every intermediate post | A even world stations; B document; C save the anchor | owner, 2026-12-06: save the anchor (`GridAnchor`, rack-3); extending a rack west or north still moves its posts, which the owner accepted |
| R3 | The whole exposed rack face acts as a ladder, slowing a player who walks beside it | A only when pushing into the face; B only at posts; C keep | A (batch thread, 2026-12-06) |
| R4 | The drawing exporter draws no grid flanges | A draw them as the game does; B leave | A (batch thread, 2026-12-06) |

## Findings

Severity: defect, breach (an `AGENTS.md` or rules-file rule), dead, dup (duplication), patch (isolated patch), history, doc. Status: fixed (commit), decision (table above), open (proposed, not done, with the reason), kept (checked, no change).

| file:line (at `29fbdd532`) | sev | what | status |
|---|---|---|---|
| `FluidDeviceBlockEntity.java:213` (a9ad91196) | defect | Only the paint tool told the joined nozzles; a paint copy corrected at bind left their finish stale on clients | fixed `a507760f5`, refresh moved into `copyPaint`, the one place the copy changes; the tool path is proven by `PipelinePaintGameTests#publishesTheFinishOfEachConnectedNozzle`; the bind path has no headless observable (the shell's update tag is computed on read) |
| `EquipmentStructure.java:155` (aba054951) | defect | Bare on equipment wrote `Paint.DEFAULT` | fixed `e62b6bcf9` (D2) with the GameTest change |
| `ModItems` (aba054951) | breach | Item and three components removed with no alias or record | fixed `9ff8c85cd` (D1 B), FORMATS row |
| `FluidDeviceBlockEntity.computeFaces` with `EquipmentShellBlockEntity.onLoad` (3cb4e46fb) | defect | A pipe at a drum's fitted PSV or blanketing valve flange lost its offset when it loaded before the drum | fixed `fea2c5a96`, refresh when the valve host enters the index; GameTest `aPipeLoadedBeforeItsDrumTakesTheReliefFlangeWhenTheDrumLoads` |
| `EquipmentClient.java:92` (3c9b380d1) | defect | The rack tint handler rebuilt the whole drawn rack and read neighbour block entities of the live level on meshing threads, per tinted quad | fixed `786a2242a`, reads the published model data; no visible change, no test covers tints |
| `EquipmentTexturesTest:146` (c5dd69268, 00bdc3a55) | defect | Count pin 72 against 77 entries: the test failed at the tip | fixed `786a2242a`, pin dropped (per-entry checks stand) |
| `PipeRackModel.java:124` (3c9b380d1) | defect | A placed grid rack without model data hid its north-west corner post | fixed `5ddacc8fa` (`PipeRackBlockEntity.bareSteel`); `PipeRackGeometryTest#aPlacedGridBayWithoutModelDataDrawsAllFourCornerPosts` proves the frame rule |
| `src/test/resources/compat/` (3c9b380d1) | breach | No corpus image for `RackShape.GRID`, seam lanes 16 and 17, rack-copy options 15 and 16 | fixed `60605f57d`: `schema-37-grid` facts image and `rack-3-grid.snbt` (both seam options and a saved anchor); FORMATS rows |
| `layouts.txt` tower rows (dff17840a) | breach | Rows moved with no owner approval recorded | M1 A: approved, recorded in `CoolingTowerDesign` (`71300da38`) |
| 6 kinds (sweep) | breach | Cells changed at sizes outside the golden table with no revision bump | fixed `71300da38` (L1 A), each row bisected to its commit (see "Layout sweep") |
| `Mesh.java:73,99` (a9ad91196) | breach | Connector boxes made unpainted, reversing a recorded decision | M2 A: kept unpainted; the rule supersedes the 2026-11-06 rule |
| `Mesh.java:167` (616dadb55, 63c8514d2) | breach | Flange finishes changed twice in 13 h, no owner words | M3 A: confirmed (casing rings in body paint, nozzle flanges after the line, pump flange pairs fixed steel) |
| `PipeRackBlock.java:102` (3c9b380d1) | defect | Directional and vertical racks cannot be placed | R1 B: grid bays only; placement and preview code removed `5ddacc8fa`; saved directional racks still load and draw |
| `PipeRackAnchors.java:53` (0a10f7d6b, ae4122f37) | defect | Steel and collision depend on unsaved, load-dependent state | R2 (owner: save the anchor): fixed `5ddacc8fa`, `GridAnchor` appended in rack-3; extending west or north still moves posts (accepted) |
| `LivingEntityClimbMixin`, `PipeRackBlock.java:188` (9c1b43bae) | defect | Ladder zone is the whole face | R3 A: fixed `5ddacc8fa`, a face climbs only while pushed into; unit test and the rack-climbing GameTest |
| `Placement.java:333` (3cb4e46fb) | defect | PSV removal leaves a through path into the relief line | B1 A: fixed `a5e496c71` with the GameTest change |
| `InstrumentHosts.java:284` (976567e48) | breach | No sight test for installing | B2 A: fixed `0d3631161` with GameTests |
| `InstrumentHosts` (6f1821f09, 976567e48) | defect | No obstruction test at all | B3 A: fixed `0d3631161` with a GameTest |
| `SoundBudget.java:71` (332607d31) | defect | Horn range mismatch; name switch | C-1 A: fixed `63b4c20ad`, `FxSoundsTest` checks the table against the assets |
| `StructureRefresh.java:173` (1c5d9420b missed path) | defect | Removing a retired-kind structure leaves its FE socket | fixed `3d87c2406`; no harness can place a retired-kind structure, so no test |
| `RackGeometry.java:2131` (6f87c2217) | defect (candidate) | `gridBearing` sees only posts built so far, so a girder over a wide opening can miss a later transfer post | open: build posts first, then girders; needs a render to confirm |
| `PipeRackBlockEntity.java:736` (0a10f7d6b) | patch | `onLoad` redraws before the anchor is known (two block updates per bay per load, the first with wrong-parity steel) | fixed `5ddacc8fa`: the saved anchor lets `onLoad` drop the early redraw |
| `PipeRackBlockEntity.java:652,756` (4bf17738e) | patch | Grid flange stations are worked out on the client from neighbour collision; `redraw(true)` resends updates to make clients recompute | partly fixed `5ddacc8fa`: one shared rule, `RackGeometry.gridFlanges`, for the client and the exporter; still computed on the client (O3 not taken) |
| `RackGeometry.java:1249`, `EngineeringExport.java:306` | dead | `spool()` is always false for grid racks; the exporter draws no grid flanges | R4 A: fixed `0f44d01e8`, the exporter draws grid flanges by the shared rule |
| `RackGeometry.java:435-517,86,457,1706` | dead | `placed`, `steep`, `STEEP`, `preview` reached only by tests and one tool | removed `5ddacc8fa` (R1) |
| `RackGeometry.java:526,546,905,1693,1751,1833`, `PipeRackBlockEntity.java:132` | dead / breach | Grid branch of `steel()`, 4- and 5-argument `gridSteel`, test-only overloads, a `cap` ternary whose branches are equal, a test-only `Drawn` constructor | removed `5ddacc8fa` |
| `RackGeometry.java:2052` (0a10f7d6b) | patch | `quarter` collision split exists for a test's box count | removed `5ddacc8fa` (members, collision union and bearings unchanged) |
| `RackGeometry.java:2005` (a50a5fed9) | patch | Flange clearance recognised by array identity, checked in three places | fixed `5ddacc8fa`, typed `Clearance` |
| `RackGeometry.java:53,695` | dup | `lane != 15` and `option >= 14` hard-coded; comment calls lane 15 a vessel accessory port | fixed `5ddacc8fa`, `RackGeometry.PLACES` and `PORT_LANE`, the comment corrected |
| `PipeAnchor.java:181-284` (5f9f50b17) | dup | Headroom checked at six sites | kept: `room()` has one caller and the other five checks do not go through it |
| `FORMATS.md:15,25`, `pipe-laying.md:100` | doc | Lane 15 called "a process or accessory outlet"; it is `PORT_LANE`, a running column's port. The two rows count lanes on two bases (registry lane = option + 1) | fixed `60605f57d`, `0f44d01e8` |
| `LineGeometry.java:118` (ae4122f37) | patch (candidate) | `keepsOverhang` keeps any off-centre pipe mesh beyond its cell, decided from mesh bounds; the overhang cannot be picked | open, tied to the rack exit; proposal: the rack decides it, as `beyond` does for oversized lines |
| `FluidLineBackend.java:71` (3cb4e46fb) | patch | Server reads joints from the registry, client from the block copy | open: needs a check of why the copy differs at a relief-outlet host |
| `PipeLayingClient.java:254` (3cb4e46fb) | patch | Relief face removed from the preview's changed faces at the call site | open, low priority |
| `ConduitBend.java` (3c27c7b3c) | dup (design) | A second sweep generator for offset two-ended conduits; pipes keep the fitted mesher | kept: merging changes pipe visuals; the code guide states it |
| `LineToolSession.java:314`, `LineProfile.of` | dup | Mode mapped to the line three times | fixed `23eeb6a29` |
| `PipeLayingToolItem.java:172` | dup | Tooltip used the Paint group key | fixed `23eeb6a29` |
| `PipeLayingToolItem.java:87,158` | patch | Paint and settings refused a stack whose settings component was removed | fixed `23eeb6a29` |
| `LineGeometry.conduit(Mesh,…)` (34a2b899b, 4bf17738e) | dup | The conduit sweep drew equipment tubes under a conduit name, with a one-caller overload | fixed `23eeb6a29`, `LineGeometry.tube` |
| `LinePlacement.java:93`, `PipeRoute.java:208` (3c9b380d1) | breach (minor) | Overloads without `snapToPipeRack` have no production caller | kept: removing them edits 33 call sites in tests outside the Codex commits |
| `en_us.json:326` `item.icheme.pipeline_tool.configure`, `:4564` `message.icheme.sensor.blocked` | dead | Keys of removed code | `item.icheme.pipeline_tool.configure` sent for removal; `message.icheme.sensor.blocked` is used again by B3 |
| `EquipmentServices.java:262,1158` (34a2b899b) | patch | Bronze feed by kind check plus a pass that recolours every `PIPE` polygon | fixed `0ffbfa92e`, the feed material chosen once; M4 `32d22f546` |
| `ProcessUnit.java:1688` (f5f009cc7) | patch | `kind == MOTOR` inside the shared motor kit | fixed `0ffbfa92e`, the caller passes the lid material |
| `ExchangerDesign:105`, `KettleDesign:105`, `EjectorDesign:75` (a7aa9d174) | dup | The same narrow-shell rooted-nozzle rule copied per kind | fixed `0ffbfa92e`, `ProcessUnit.radialNozzle` |
| `SubstationDesign:201`, `TrickleBedReactorDesign:243`, `PumpDesign:418`, `ProcessUnit.line` | dup | `r < .05 ? 6 : 12` restated | fixed `0ffbfa92e`, `ProcessUnit.tubeSides` |
| `PrimeMoverDesign:976` | dup | Re-derives `TubeSupport`'s plate length | fixed `0ffbfa92e`, `TubeSupport.footHalfLength`; `TubeSupport.draw` keeps its own arithmetic order (one ulp apart on a third of inputs) |
| `ReliefValveGeometry:175`, `BlanketValveGeometry:104` | dup | Port radius restates the build formula | fixed `0ffbfa92e`, one private `pipeRadius()` |
| `CabinHeaterDesign:481` (3aec36c72) | patch | Roof walkway inferred from `width == ROOF_WALK` | fixed `0ffbfa92e`, an explicit roof flag |
| `FlareStackDesign:69`, `EquipmentServices:1013`, `PrimeMoverDesign:978`, `EbullatedBedReactorDesign:217` | dup | Four embed depths for one support-seating step | kept: unifying moves geometry by millimetres |
| `CabinHeaterDesign:235` | dup | Radiant nozzles hand-roll the root `rootedNozzle` later made common | kept: moving them changes the start by 0.02 m |
| `EquipmentServices:1015,1118`, `DesalterDesign.feed` | dup | Index arithmetic on the feed's point list | open (C5: a `Feed` record) |
| `EquipmentServicesTest#desalterFeedClears…` | gap | The "wrap between transformers" branch is untested and the test's indices would fail there | open |
| `ProcessUnit.java:1817` | dup | `sweptHeader` re-implements the tangent-elbow pipe | open (C9, larger refactor) |
| `Mesh.java:190` with `equipment_shell.json` `pump_flange_*` | dup | Two alias mechanisms; the JSON keys serve `tools/equipment-drawings/textured.py` | kept: the drawings read the JSON keys |
| `InlineMoverGeometry.java:127` (86e41b281) | breach (minor) | `flowPassage` widened for a test; magic Bezier points | open |
| `DesalterDesign:210`, `EquipmentServices:1108`, `ShapeRasterizer:1100`, `DelayedCokerDrums:288` | history | History wording; the owner citation for the 1 m root was deleted | fixed `0ffbfa92e`; the owner citation restored |
| `ShellVariant.java:41` | dead | `Key` used only by its test since a9ad91196 | fixed `786a2242a` |
| `PipeReflectionIndex.java:110` | dead (withdrawn) | Read as an extra copy | kept: `List.copyOf` widens `List<LineLook>` to `List<PipeSurface>`; removing it in `786a2242a` broke the compile, restored |
| `InstrumentRenderer.java:243` | dup | Three ghosts repeat the aim gate | fixed `0d3631161`, one ghost helper on the server's rule |
| `EquipmentShellModel.java:274` | dup | Nozzle fall-back repeats the body dispatch | open (C2; a full merge is not exact) |
| `WorldTopologyLedger.Structure` / `EquipmentStructure.repaint` | patch | Repaint wrote all seven fields by hand | fixed `13a849392`, `withPaint` |
| `InstrumentService.java:124` | dup | Valve pipe cell computed twice | fixed `13a849392` |
| `FluidDeviceBlockEntity.java:205` | doc | Javadoc said paint flows one way at bind | fixed `13a849392` |
| `FluidDeviceBlock.onRemove`, `InstrumentService.clearLegacy` | patch | Mover socket retirement written twice | open (C1: relies on vanilla calling `onRemove` for a same-block state change; needs the two GameTests) |
| `EquipmentStructure.java:571` | dup | Terminal rule repeats `PowerPorts.eligible` | open (in `runtime/power`, the other thread's file) |
| `PIPELINE_PAINT_REVIEW` (811b4b01b, 297c7db7d) | breach (doc) | GPU timing tables and three dev-client sessions in a task that is neither a performance task nor an owner-requested check | kept as conclusions below; the timing numbers stay in the folded review's last commit |

## Layout sweep

| Shape (kind, size, length) | Revision (Codex; now) | Shell cells (before, after) | Causing commit (bisected) |
|---|---|---|---|
| INDUCED_DRAFT_COOLING_TOWER 10 m, 1 to 3 cells | 6 to 7 (bumped by Codex) | 684, 686; 722, 724; 760, 762 | dff17840a, fan-disc collision (M1 approved) |
| INDUCED_DRAFT_COOLING_TOWER 12 m and 14 m, 1 to 3 cells | 6 to 7 (bumped by Codex) | +4 each (12 m × 2: 946, 950; 14 m × 2: 1366, 1370) | dff17840a |
| CABIN_HEATER 4.0 × 48 | 8, unchanged; 9 | 2406, 2402 | c5dd69268, smoothed header elbows |
| FLUIDIZED_BED_BOILER 12×2, 14×2, 14×3, 16×2, 16×3 | 2, unchanged; 3 | 7698, 7700; 10291, 10293; 9926, 9928; 11847, 11849; 11579, 11581 | 1e59a7275, drain tube-support clamps |
| BATCH_STILL 1500 | 3, unchanged; 4 | 41, 39 | 4bf17738e, condenser tangent bends |
| FLUID_CONVERTER 2×2, 2×24 | 4, unchanged; 5 | 64, 63; 424, 423 | 34a2b899b, closed service conduit joints |
| GAS_CONVERTER 2×2, 2×24 | 2, unchanged; 3 | 69, 68; 426, 425 | 34a2b899b |
| DESALTER 4.0×6, 4.5×6 | 8, unchanged; 9 | 168, 170; 194, 195 | 1e59a7275, FE conduit straps |

Method: a one-off probe (`LayoutSweepProbeTest`, never committed; source kept in the batch's `tmp/codex-equipment-review/sweep/` until the batch closes) builds every designed kind at every constructor size and at its minimum, default and maximum length, heading north, default support, single bank, and writes the box, shell and interior counts, the stamp, the nozzle pipe cells and the revision. It ran at `dff17840a^` and `29fbdd532` (no Claude commit touches `science/equipment/` between them), then at eleven commits in between to name the commit per row. The golden table's revision column follows the bumps (L1); its cells did not move, since none of its 168 rows is among the moved shapes.

Correction: Codex's review stated that all 189 desalter diameter and length pairs matched. They did not: at the default support and heading north, 4.0 × 6 and 4.5 × 6 gained shell cells. Nozzle pipe blocks, boxes and interiors are unchanged in every row; no role has more than one nozzle at any swept shape (M7). Not swept: other headings, supports, banks, duty variants (pump heads), exchanger types and still options.

## Behaviour after the Codex commits

### Piping Multitool, routes and lines

- One item, `icheme:pipe_laying_tool`, named Piping Multitool. Modes Pipe, Data cable and Power lay lines through `LineToolSession`; Pipe Resize and Paint are item interactions of `PipeLayingToolItem`. Shift and use in the air opens settings; bore and both paints are kept across modes.
- Saved components: `pipe_laying_settings` (bore, absent 0.05 m), `pipe_laying_paint` (absent bare), `pipe_laying_secondary` (absent the primary), `pipe_laying_mode` (by name, absent or unknown `PIPE`), `pipe_laying_snap_to_rack` (only false stored). Wire `icheme-35` (mode) and `icheme-38` (snap).
- Pipe Resize: a click queues one pipe's bore, limited by `largestBoreBeside`; Shift resizes the run (`resizeLine`, up to 4,096 pipes; a rack lane by its width). Replies on the engine schedule.
- Paint: a click paints a pipe or rack lane, Shift the run (same traversal and limit), a shell click the whole machine; every affected cell loaded and editable; column-owned pipes accepted. Bare removes a pipe's paint fact and gives equipment the configured new-machine finish.
- Nozzle finish: neck after the joined line's primary, flange after its secondary, sent as the presentation-only `NozzleFinishes`; a bare channel bakes the material's own (steel flanges, body-paint necks). Exposed runs with one source port (twin-cell heater headers, compressor headers, stirred-reactor spools, still water lines, adsorber headers and tails) follow that port.
- Routes: elbow cost 1.5, +0.5 for adjacent elbows, +0.35 for an elbow at a connected end; rack discount only with Snap on. Server admission does not depend on costs or Snap. Generated cables: shortest first, then fewer bends, then straighter socket approaches, best arrival per direction within a distance layer.
- Geometry: an off-centre turn prefers one offset with a bend of at least one diameter; a too-tight transition tries tangent bends on the direct path before ball corners (rack exit at (-39, -59, -7): 92 facets with internal caps to 144 in one open surface). A straight run is one strip per cell with a block-anchored texture phase (522 bore, axis and detail combinations checked offline; the check was not committed). An offset two-ended plain conduit uses `ConduitBend` (M-103 feed: 92 to 192 facets). Socket leads seat in the gland (`GLAND_FRONT` 0.05); leads and rack cables sample light per vertex and draw in the solid block layer (the M-103 bend's 0.40 underside factor is gone).
- Generated test-world pipes use `#CED1CF` with bare flanges; equipment bodies `#E4E4DA`; the structure channel `#A6ADAE` (was `#889091`), also the construction default.

### Equipment models

- OH2 pump: bearing face closed around the shaft; bracket and seal chamber seat on the recessed cover; flush and seal-pot tubes reach into the gland; a saddle and strap on the Plan 11 flush tube from DN150 (28 steel facets and two fastener faces per pump). In-line pump and compressor discharge passage tapers inside the scroll.
- Built-in conduits (desalter transformer feed, motor and generator feed) use the fitted conduit mesher, bronze `SERVICE_CONDUIT` (desalter feeds 108 to 180 facets, motor 24 to 132; the generator turned bronze in this review, M4). The substation, turbine, still and converter feeds stay steel pipe. The large motor's conduit ends in a 120 mm entry box on the casing (it ended about 101 mm outside). Motor cooler and small terminal lid have their own body-painted sprites.
- Nozzle roots: 15 kinds use `rootedNozzle` (root inside the carrier, taper to the connected size, 0.02 m overlap); cells and bore slots are computed without the root (`keepFootprint`).
- Collision added: cabin heater headers and crossover, still goosenecks, stirred-reactor spools, liquid-ring discharge cross-leg, grate-boiler economiser header, compressor necks, air-cooler risers, engine charge-air and exhaust branches; thin tubes collide at a radius of at least √2/16 m. Induced-tower fan discs: sampled rotor collision cells are shell cells (layout 7).
- Tangent bends (fitted sweep) on the grate-boiler drain and the substation breather (M6, +18 facets each, no cell moved).
- Tube supports: BB5 drain and lube suction, substation breather, converter conduit (at most 2 m apart), desalter FE conduit, AE-35 service tubes, EBR motor line, flare pilots, grate-boiler economiser header, FBB drain (22, 28 or 46 steel facets per mount).
- Cabin heater upper walkway: narrow 0.13 m guards and a front deck extended 1/8 block: 0.875 m clear (was 0.50 m for a 0.60 m player).
- Desalter built-in valves use the inline closed casting; four positioner covers with stream-coloured pipe-marker bands and a flow arrow into or out of a vessel wall, no words (M5). Stirred reactor pipework 1,122 to 786 facets; four-bed trickle bed 888 to 1,032.
- Flanges: casing rings in body paint (`BODY_FLANGE`), nozzle flanges after the joined line (bare: the material's own), pump flange pairs fixed steel (M3, owner-confirmed). Service cases, service covers and instrument junction covers are unpainted (M2, supersedes the 2026-11-06 rule). Exchanger mesh 2,999 to 3,072 polygons by tiling.

### Pipe racks

- Every new rack is a `GRID` bay; bays join horizontally and vertically; lines run along either axis (options 0–3 north–south, 4–7 east–west, 8 centre and risers). Directional racks (straight, corner, tee, vertical) come only from saves and the registry's realignment, and still draw and collide (R1 B).
- Frame: H posts on plates and piers, perimeter girders 5.5/32 deep, knee braces (drawn only), bents at most two blocks apart, measured from the least of each loaded bay's position and its saved anchor (`GridAnchor`, R2): removing bays or unloading chunks no longer moves posts; extending west or north does, quarter columns where four bays meet, one capped column per inside corner, transfer steel under a setback, sleepers and pipe shoes. A 5 × 4 aligned fixture went from 1,128 to 2,904 polygons.
- Wide pipes (5–6 positions, up to 0.95 m) take a seam with the west (option 15, registry lane 16) or north (option 16, lane 17) neighbour; one registration in the owning bay; the neighbour gets derived `Spanning`; the two cells above are reserved (`Headroom`); the intermediate tier clears when either upper bay exists; a wide blind end recedes about 0.152 block at 0.95 m.
- Grid flanges are worked out on the client from neighbour collision by `RackGeometry.gridFlanges`, the rule the drawing exporter also uses (R4); a flange may touch grade and a shared end plane.
- Placement: a full-block outline lets a click on the open centre stack the next tier. An exposed side acts as a ladder only while the player pushes into it (R3), with metal footsteps; walking beside a rack keeps normal speed and fall damage.

### Blocks, sockets and accessories

- Breaking an in-line pump or compressor, wrench-removing it, or dismantling powered equipment retires its FE socket and its leads; the laid cable keeps its endpoint. After a remount the new FE socket has a fresh id, so a kept cable binds only when its last cell is re-laid, as data sockets do (B4, recorded). Removing a retired-kind structure retires its FE socket too. Saved lead copies queue their parents and their own cell and rebuild before reconciling. Clients regather sockets when a host changes.
- Accessories install with the mount in sight (blocks of the host and pipes joined to it do not block the ray), on a vessel click, or (pipe PSV) on a pipe click, and only where the accessory's box crosses no other block's collision shape (B2, B3). Removal and channel edits share the sight rule. Ghosts follow the same rule and turn red when obstructed.
- The pipe tool targets a fitted PSV's discharge flange and a blanketing valve's supply flange; a pipe-mounted PSV's discharge pipe adds a joint to the host; removing the valve leaves the discharge pipe disconnected (B1): the host drops its outlet joint (unless every face is a joint, a hand-placed pipe) and the discharge pipe its joint toward the host. A valve fitted again does not rejoin a discharge pipe left in place; its last cell is re-laid.
- Nameplates draw only for the active client level. Force Unicode Font no longer changes the GUI scale (GUI thread).

### Client rendering and sound

- Native reflection: each class carries an environment blur in the vertex colour's green byte (paint 173, steel 87, cladding 145, galvanised 217, cast 189, copper 120); bounded premultiplied blend; vertex format and batches unchanged. The brushed and satin comparisons and the probe trial found the probe hard to tell apart at normal viewing distance. The small motor's terminal lid takes the paint class and sheen (C-3). The law's Java twin (`ReflectionLawMirror`) and the LabPBR finish table (`LabFinish`) live in `src/test` (C-4).
- One selection radius table mirrors the assets' `attenuation_distance`: 25 running equipment loops 32 blocks (owner: twice the distance), the alarm horn 48 (its asset now says 48, C-1), the wall weep and any other kind 16. Ladder steps: vanilla metal step at 0.15, at vanilla's cadence (one per 1/0.6 block of climb), up or down, local player only (C-2).

## Consolidation

Behaviour-preserving changes, with their proof. The all-size layout sweep at the head matches the Codex tip in every cell, box, nozzle and stamp of all 1,368 shapes (only the L1 revisions differ). The 243 drawing scenes of every constructor kind parse identical to the Codex tip except the three intended changes (generator feed material M4; grate boiler and substation +18 facets each, M6). The six `PIPE_RACK_GRID_*` scenes have identical steel; `PIPE_RACK_GRID_OPENING` gains only its grid flanges (R4: +60 flange and +208 bolt facets, all 706 earlier facets kept).

| Change | Commit | Proof |
|---|---|---|
| Lines: mode-to-line mapping, tooltip key, null-safe settings, `LineGeometry.tube` | `23eeb6a29` | drawings identical; line tests |
| Blocks: `Structure.withPaint`, valve pipe cell, javadoc | `13a849392` | `PipelinePaintGameTests`, `AccessoryPipePortGameTests` |
| Client: dead `ShellVariant.Key` | `786a2242a` | `ShellVariantTest`; the "extra copy" was not extra and is restored (`05ded6eb5`) |
| Models: `radialNozzle`, `tubeSides`, feed material chosen once, lid material from the caller, `VALVE_FLANGE`, roof flag, `footHalfLength`, one valve pipe radius, history comments | `0ffbfa92e` | sweep and drawings identical; `EquipmentLayoutGoldenTest` |
| Racks: dead grid branches and overloads, equal-branch `cap`, `quarter` split, typed `Clearance`, `PLACES`/`PORT_LANE`, one flange rule | `5ddacc8fa`, `0f44d01e8` | rack drawings: steel identical; `PipeRackGeometryTest` |
| Accessories: one ghost helper on the server's aim rule | `0d3631161` | accessory GameTests |
| Reflections: game-unreached law and LabPBR table to `src/test` | `57d5957f1` | `ReflectionLawTest`, `ReflectionClassTest`, `EquipmentTexturesTest` |

Not done: `TubeSupport.draw` keeps `.027 * (r / .015)` (the helper's order differs by one ulp on about a third of inputs and could move vertices); `ProcessUnit.sweptHeader` (C9), the desalter `Feed` record (C5) and the motor conduit-stub check stay; the two `snapToPipeRack` overloads stay (33 test call sites outside the Codex commits); `PipeAnchor.room()` folds only one of six checks.

## Tests

Only tests Codex added or changed were judged. Deleted, each with its reason; rewritten tests now assert behaviour, not implementation.

| Test | Change | Reason |
|---|---|---|
| `ReflectionClassTest#theClassesUseTheSatinFinishTable` | deleted | A copy of the enum's tuning arguments; the LabPBR maps are checked against the textures |
| `ShellVariantTest#theCacheKeepsTheVariantsOfOneCellApart` | deleted | Tested only the dead `ShellVariant.Key` |
| `ProcessUnitTest#theSmallStirredReactorHeadSpoolsHaveTangentBends` | deleted | Asserted mesh primitives (no sphere, a torus); a corner-protrusion assert needs design-internal points |
| `ProcessUnitTest#quenchRisersSweepIntoTheShellAtEachInjection` | deleted | Same: primitive asserts on design-internal riser paths |
| `PipeRackGeometryTest`: 11 directional placement tests, the steep-look test and the preview test | deleted | R1 removed the behaviour they tested; the side-by-side join and the two-wide turn are rebuilt by hand (`straightRacksSideBySide…`, `aTwoWideTurnNests…`) |
| `LineGeometryTest#rackExitKeepsThePortionOfItsOffsetSweepInTheNextCell` | rewritten | Asserted which helper ran; now asserts a vertex beyond the cell |
| `ConduitGeometryTest#shortConnectorLeads…` | rewritten | Expected value came from the mesher `lead()` calls; now asserts the lead's span |
| `ConduitGeometryTest#socketOpeningIsRecessed…` | rewritten | Pinned the implementation constant; now asserts the opening is behind the ring |
| `ReflectionClassTest#labPbrMaps…` | rewritten | Dropped the material tally |
| `ReflectionLawTest#jacketHasADirectionalBand…` | rewritten | Numbers were the law's own output; now asserts the band |
| `EquipmentTexturesTest#theShellModelNamesEveryFlatSprite` | rewritten | Count pin failed and guarded nothing the per-entry checks miss |
| `ProcessUnitTest#fixedPipeReducersKeepTheirConnectedFlangeFaces` | rewritten | A hand list of reviewed kinds and two `radiusAt` pins; now every golden shape with a kept-footprint root, flange face asserted |
| `ProcessUnitTest#eachDesalterValveHasItsOwnUnpaintedStreamLabel` | rewritten | Dropped the channel pin |
| `ProcessUnitTest#builtInEquipmentTubesUseFittedElbows` | rewritten as `builtInStillTubesAreDrawnAsRunsWithTheirFinish` | The pump and boiler parts always passed without the primitive check |
| `PipeRackGeometryTest#gridRackSharesSteel…`, the central-column and group tests | rewritten | Box-count and table pins replaced by drawn-slice and geometry asserts |
| `AccessoryInstallGameTests` (two tests) | rewritten | Install through walls is no longer behaviour (B2); both PSV paths and both analog gauges still install in sight |
| `AccessoryPipePortGameTests#assertConnected` | rewritten | Compared with the production valve point; now with a flange derived from the valve geometry |
| `PipelinePaintGameTests#paintsSelectedPipesAndAConstructedShell` | changed | Builds and checks with the configured finish (D2) |
| `EquipmentPipeReflectionTest#checkReflectiveBody` | rewritten | Compared the placed pass with the whole body; now checks the placed pass and each nozzle layer, then counts the whole body (24 CSV rows moved, listed under "Moved references") |
| `ReflectionSkySamplesTest#…ShadowTransitions` | rewritten | The mid-cell mean is no rim reference with one strip per cell |
| `PipeLayingGameTests#completingTheRackCrossingAddsAnInteriorPost` | rewritten as `aSharedRackCornerStandsOnAPostOnlyWhileItIsAnInsideCorner` | Assumed world-parity stations and an open inside corner, both changed by 0a10f7d6b |
| `ConduitLayingGameTests#cableBlocksUseTheSharedPipeShape…` | changed | An offset conduit collides as its own line's boxes since 3c27c7b3c; a centred one keeps the shared pipe shape |
| Added, one per fix | added | `AccessoryPipePortGameTests#aPipeLoadedBeforeItsDrum…`, `AccessoryInstallGameTests#aGaugeWhoseDialWouldCrossAStoneBlockIsRefused`, `EquipmentServicesTest#motorGeneratorAndDesalterFeedsAreBronze…`, `PipeRackGeometryTest#aPlacedGridBayWithoutModelData…` and `#anExposedGridFaceIsALadderOnlyWhile…`, the R3 rack-climbing GameTest assert, `FxSoundsTest` radius table both ways |

No probe, trial record or one-off render was under `src/`. Lane candidates: see "Verification".

## Tool folders

| Folder | Verdict |
|---|---|
| `pipe-rack-reflection-probe` | removed (single-use; result written above); restore from `13a849392` |
| `pipe-laying-renders` | kept (renderer); the `grid` and `preview` scenes went with R1 |
| `pbr-textures`, `equipment-drawings`, `custom-equipment-rendering-poc`, `reflection-render`, `pump-sprites` | kept: named by skills, rules or live code; `reflection-render` now compiles against the test classes |
| `pipe-laying-system/consolidation` (batch 2026-10-26, concluded) | breaks: `ConsolidationDigestTest` calls the removed `RackGeometry.placed`; proposed for removal at merge prep |

## Verification

Codex's reviews report focused unit selections, GameTests and offline renders, plus dev-client sessions for the reflections. Not verified by anyone: audio in a client, nameplates after world recreation, the live reflection pass on the straight-pipe seam, the grid rack in a client (ladder feel, chunk-load realignment, flange recompute), connector and accessory ghosts.

This review's runs, all at the branch head unless stated:

- Unit tests: `affected.mjs select --since 29fbdd532..HEAD` picked 749 `test` filters, 37 `holdGates` and 76 `equipmentGates` (all 41 classes, `EquipmentLayoutGoldenTest` among them). 3,651 `test` and 420 `equipmentGates` tests ran. My three failures were fixed and rerun (`FormatsTableTest`, the corner-post case of `PipeRackGeometryTest`, `DeterministicMathSourceTest`). Failing at the Codex tip as well, checked there: `EquipmentPipeReflectionTest` (31 cases) and `ReflectionSkySamplesTest` (3), both fixed below; `FxShaderProgramTest` (`wall_text`), `SimulatorColumnsTest`, `SizingCoverageTest` and `TutorialTextTest` (the batch's GUI thread); `LanguageFilesTest` and `UnitTextTest` (the translation commit).
- GameTests by batch: `accessory-install`, `accessory-item-install`, `accessory-pipe-ports`, `alarm-beacon`, `composition-sensor`, `console-open`, `control-hand`, `control-loop`, `control-program`, `level-loop`, `level-loop-blanket`, `level-loop-blanket-direct`, `socket-lead-cleanup`, `psv-flare`, `psv-flare-small`, `psv-flare-inert`, `pipeline-paint`, `nozzle-paint`, `refinery-pipe-paint`, `inline-pump-break`, `drive-control-bind` (31 tests); `rack-grid-center`, `rack-grid-climbing`, `rack-grid-routing`, `rack-grid-seam`, `rack-grid-stacking`, `registry-first-realign-rack`, `pipe-laying`, `conduit-collision`, `conduit-hand-placement`, `conduit-rack-anchor` (18 tests). `level-loop-blanket` and `psv-flare-small` failed once in the 31-test run (waiting for the plant's removal) and passed when replayed once alone, at the head and at the commit before the accessory change. `rack-grid-center` and `conduit-collision` failed at the Codex tip too; their tests were stale and are rewritten (below). A failed GameTest run left its server running; it was stopped by hand.
- Layout: the all-size sweep (1,368 shapes) at the head against the Codex tip: no cell, box, nozzle or stamp change; only the six L1 revisions.
- Drawings: the 243 scenes of every constructor kind parse identical to the Codex tip except generator feeds (`PIPE` to `SERVICE_CONDUIT`, M4) and the grate boiler and substation (+18 facets each, M6). Rack scenes: steel identical; `PIPE_RACK_GRID_OPENING` gains its grid flanges (R4).
- Corpus: `FluidFactsCompatTest` and `PipeLineCompatTest` with `schema-37-grid` and `rack-3-grid`.
- Not run: the final lane (the batch's), an in-game check.
- `reflection-render` run once without Gradle against the test classes (README run line): five scenes, two views each, no missing class.

Lane candidates: none. Every Codex-added test in this area with a recorded time ran under 0.04 s; the costly rack tests (`PipeRackGeometryTest#everyLaneStaysInItsBlockAndClearOfTheSteel`, 14 s, and `#everyFlangeStandsClearOfTheSteel`, 4.6 s) are older and already on `left-out.txt`. Times of the other Codex-added tests were not kept: a later filtered run replaced the result files.

### Moved references

`pipe-reflections.csv` (pipe, fitting, cladding, other pipework polygons, body polygons without pipework), Codex tip against head. Cause: the Codex model commits (fitted tubes and conduits, rooted nozzles, tube supports, flange materials) and M6; every reflective polygon is still drawn by the placed pass or by its nozzle layer, and every reflective pipe polygon keeps the mill mark. Bound: the test compares exactly.

| Row | Old | New |
|---|---|---|
| PUMP NORMAL | 1580,748,0,972,9919 | 2055,1440,0,288,10369 |
| PUMP LOW | 676,228,0,0,7142 | 950,0,0,228,7322 |
| COMBUSTION_ENGINE NORMAL | 3708,108,0,174,7821 | 3708,216,0,66,7821 |
| COMBUSTION_ENGINE LOW | 3708,36,0,30,7786 | 3708,0,0,66,7786 |
| GAS_TURBINE NORMAL | 1908,3273,0,9188,28586 | 1908,3423,0,9042,28653 |
| GAS_TURBINE LOW | 1186,2137,0,4454,24732 | 1186,2089,0,4502,24787 |
| STEAM_TURBINE NORMAL | 3471,2337,0,933,11412 | 3471,2337,0,933,12384 |
| STEAM_TURBINE LOW | 3471,1497,0,933,10110 | 3471,1497,0,933,11082 |
| STIRRED_REACTOR NORMAL | 2100,476,0,42,7359 | 1536,476,0,42,7359 |
| STIRRED_REACTOR LOW | 2100,280,0,42,6549 | 1536,280,0,42,6549 |
| TRICKLE_BED_REACTOR NORMAL | 1093,1745,0,111,9371 | 1425,1745,0,111,9371 |
| TRICKLE_BED_REACTOR LOW | 1093,449,0,111,7606 | 1425,449,0,111,7606 |
| EBULLATED_BED_REACTOR NORMAL | 2075,5226,0,375,35508 | 2075,5226,0,375,35602 |
| EBULLATED_BED_REACTOR LOW | 2075,1346,0,375,26334 | 2075,1346,0,375,26428 |
| FLUID_CONVERTER NORMAL | 136,14,0,0,21698 | 136,14,0,0,22200 |
| FLUID_CONVERTER LOW | 136,14,0,0,17937 | 136,14,0,0,18439 |
| GAS_CONVERTER NORMAL | 162,302,0,0,21420 | 162,302,0,0,21922 |
| GAS_CONVERTER LOW | 162,78,0,0,6077 | 162,78,0,0,6579 |
| FLUIDIZED_BED_BOILER NORMAL | 3271,0,278,232,54003 | 3237,0,278,232,54191 |
| FLUIDIZED_BED_BOILER LOW | 3271,0,278,232,52371 | 3237,0,278,232,52559 |
| GRATE_BOILER NORMAL | 1524,72,84,120,28506 | 1572,72,84,120,28708 |
| GRATE_BOILER LOW | 1524,72,84,120,28234 | 1572,72,84,120,28436 |
| FLARE_STACK NORMAL | 182,0,0,0,728 | 182,0,0,0,956 |
| FLARE_STACK LOW | 182,0,0,0,728 | 182,0,0,0,956 |

`ReflectionSkySamplesTest`: the rim was referenced as the mean of the samples at x 1.5 and 2.5 (230.82 in the support case); since `d1b42b706` (one strip per cell) those samples interpolate through the rim vertex, which reads 229.15. The code is right; the test now asserts the rim lies between the shaded and lit cells and is the same from either side (within 1).

## Folded reviews

`CABLE_SOCKET_RENDER_REVIEW.md`, `EQUIPMENT_AUDIO_REVIEW.md`, `EQUIPMENT_JOINTS_REVIEW.md`, `EQUIPMENT_PIPE_JOINTS_REVIEW.md`, `PIPELINE_PAINT_REVIEW.md`, `PIPE_RACK_GRID_REVIEW.md`, `PIPE_ROUTING_REVIEW.md` and `TEST_WORLD_VISUAL_DEFECTS_REVIEW.md` are folded into this file and removed. Their contradictions are resolved above in favour of the code (the flange-finish sections, the even-seam rack section, the inward-post section, the lane-15 wording); their GPU and client-session timings are dropped, the conclusions kept. The last commit that holds them is `fbbffddc5`: restore one with `git checkout fbbffddc5 -- documentation/2026-12-04-test-world-pump-control/<name>`.
