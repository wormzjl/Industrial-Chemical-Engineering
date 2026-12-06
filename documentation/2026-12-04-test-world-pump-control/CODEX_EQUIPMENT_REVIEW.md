# Codex equipment, models and rendering: review and consolidation

Batch `2026-12-04-test-world-pump-control`. Review of the 58 Codex commits of 2026-12-05 and 2026-12-06 (first `dff17840a`, tip `1eb0c1335`) that touch equipment, models, rendering, blocks, items, racks, pipe laying and paint. The GUI, control, fluid runtime, test world and tutorial commits are reviewed by the batch's GUI and runtime review thread, which also owns the DCS display walls. This file replaces eight Codex reviews; the last commit that holds them is named at the end. Branch `claude/codex-review-equipment-3338c1`.

## Summary

- Five read-only reviews (racks, lines, models, client, blocks) found 105 rows: 22 defects, 9 rule breaches, the rest dead code, duplication, isolated patches, history comments and doc errors. Each row, its status and its evidence is in the findings table below.
- An all-size layout sweep (every designed kind at every constructor size and its minimum, default and maximum length, heading north, default support: 1,368 shapes, `dff17840a^` against `29fbdd532`) found 13 rows in 6 kinds whose cells changed with no layout revision bump, besides the 3 cooling-tower rows that did bump. No nozzle pipe block moved anywhere (decision L1).
- Fixed with a test: Bare paint on equipment gives back the configured new-machine finish (D2); a pipe at a fitted valve's flange keeps its offset when it loads before the vessel; the failing flat-sprite count pin. Fixed without a headless test (stated why in the table): the nozzle refresh at bind, the rack tint on meshing threads.
- Consolidated: one mode-to-line mapping for the Piping Multitool, `LineGeometry.tube` for equipment tubes, `Structure.withPaint`, one port-to-block step for valve pipes, and the model and rack consolidations listed under "Consolidation".
- Tests: 2 deleted, 11 rewritten against behaviour, 1 added per fix; no probe or one-off render was under `src/`. Tool folder `pipe-rack-reflection-probe` removed as single-use.
- Owner decisions: D1 and D2 taken; the others are listed under "Decisions" with their state.

## Decisions

| Id | Question | Options (recommended first) | State |
|---|---|---|---|
| D1 | aba054951 removed the item `icheme:pipeline_tool` and the components `pipeline_tool_settings`, `pipe_laying_data`, `pipe_laying_power` with no alias | A alias; B accept the loss before release | B (2026-12-06): recorded in FORMATS.md, saves row "Piping Multitool item components" |
| D2 | Bare paint on equipment wrote `Paint.DEFAULT`, not the configured new-machine finish | A `IChemE.defaultPaint()`; B reword | A (2026-12-06): fixed, `e62b6bcf9` |
| M1 | dff17840a moved the three induced-draft tower rows (revision 6 to 7; 12 m shell 946 to 950, 14 m 1366 to 1370; fan-disc collision) | A approve; B revert | open |
| M2 | a9ad91196 made service cases, service covers and instrument junction covers unpainted, reversing the 2026-11-06 rule "painted as the equipment it is mounted on" | A keep; B body paint | open |
| M3 | Net flange finishes after 616dadb55 and 63c8514d2: casing rings in body paint, nozzle flanges after the line, pump flange pairs fixed steel | A confirm; B other | open |
| M4 | Desalter and motor service conduit is fixed bronze; the generator stays steel | A generator bronze; B keep | open |
| M5 | Desalter valve covers carry the English words OIL IN, WATER IN, OIL OUT, BRINE OUT | A colour and arrow; B keep words | open |
| M6 | Grate-boiler drain and substation breather keep ball corners | A tangent bends; B leave | open |
| M7 | `ShapeRasterizer.registerFinishCoverage` throws on the placement and render path if a role has more than one nozzle | A keep; B log and draw unfinished | open |
| L1 | 13 rows in 6 kinds changed cells with no revision bump (see "Layout sweep") | A bump the revisions; B make the changes cell-neutral | open |
| B1 | Wrench removal of a pipe PSV keeps the joint its discharge pipe gave the host, so the process line runs into the relief line | A drop the joint; B keep and tell | open |
| B2 | Accessory install has no line-of-sight test (976567e48) | A sight ray ignoring the host and its joined pipes; B keep | open |
| B3 | Nothing stops an accessory from being drawn inside a solid block | A collision test skipping host and joined pipes; B A plus other hosts; C accept | open |
| B4 | After a re-fit the kept cable does not bind to the new socket's fresh id | A record; B remount adopts an unbound endpoint at the same cell and face | open |
| B5 | Induced towers are set to target mode at three call sites | A `CoolingTower.induced` starts in target mode; B document | open |
| C-1 | The alarm horn is selected to 48 blocks but its asset cuts off at 16 (predates Codex) | A `attenuation_distance` 48 and one radius table; B select within 16 | open |
| C-2 | Ladder steps: one per block, upward only, local player only | A vanilla cadence and descent; B keep, fix the comment | open |
| C-3 | The small motor's terminal lid has no reflection class or sheen | A paint class and sheen; B leave | open |
| C-4 | `ReflectionLaw.sample` and `ReflectionClass.labSmoothness/labF0` are reached only by tests and `tools/reflection-render` | A documented exception; B move to `src/test` | open |
| R1 | 3c9b380d1: straight, corner, tee and vertical racks can no longer be placed (vertical rack: owner D4 of batch 2026-12-01) | A restore vertical placement; B confirm removal and delete the placement code | open |
| R2 | Grid posts are measured from the minimum X and Z of the loaded part of the rack; extending a rack west or north moves every intermediate post | A even world stations; B document; C save the anchor | open |
| R3 | The whole exposed rack face acts as a ladder, slowing a player who walks beside it | A only when pushing into the face; B only at posts; C keep | open |
| R4 | The drawing exporter draws no grid flanges | A draw them as the game does; B leave | open |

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
| `PipeRackModel.java:124` (3c9b380d1) | defect | A placed grid rack without model data hid its north-west corner post | in progress (rack consolidation) |
| `src/test/resources/compat/` (3c9b380d1) | breach | No corpus image for `RackShape.GRID`, seam lanes 16 and 17, rack-copy options 15 and 16 | in progress (owner request via the batch thread) |
| `layouts.txt` tower rows (dff17840a) | breach | Rows moved with no owner approval recorded | decision M1 |
| 6 kinds (sweep) | breach | Cells changed at sizes outside the golden table with no revision bump | decision L1 |
| `Mesh.java:73,99` (a9ad91196) | breach | Connector boxes made unpainted, reversing a recorded decision | decision M2 |
| `Mesh.java:167` (616dadb55, 63c8514d2) | breach | Flange finishes changed twice in 13 h, no owner words | decision M3 |
| `PipeRackBlock.java:102` (3c9b380d1) | defect | Directional and vertical racks cannot be placed | decision R1 |
| `PipeRackAnchors.java:53` (0a10f7d6b, ae4122f37) | defect | Steel and collision depend on unsaved, load-dependent state | decision R2 |
| `LivingEntityClimbMixin`, `PipeRackBlock.java:188` (9c1b43bae) | defect | Ladder zone is the whole face | decision R3 |
| `Placement.java:333` (3cb4e46fb) | defect | PSV removal leaves a through path into the relief line | decision B1 |
| `InstrumentHosts.java:284` (976567e48) | breach | No sight test for installing | decision B2 |
| `InstrumentHosts` (6f1821f09, 976567e48) | defect | No obstruction test at all | decision B3 |
| `SoundBudget.java:71` (332607d31) | defect | Horn range mismatch; name switch | decision C-1 |
| `StructureRefresh.java:173` (1c5d9420b missed path) | defect | Removing a retired-kind structure leaves its FE socket | open: fix is to remove the power ports owned by the cleared shell cells; no harness can place a retired-kind structure, so it is not landed untested |
| `RackGeometry.java:2131` (6f87c2217) | defect (candidate) | `gridBearing` sees only posts built so far, so a girder over a wide opening can miss a later transfer post | open: build posts first, then girders; needs a render to confirm |
| `PipeRackBlockEntity.java:736` (0a10f7d6b) | patch | `onLoad` redraws before the anchor is known (two block updates per bay per load, the first with wrong-parity steel) | open, tied to R2 |
| `PipeRackBlockEntity.java:652,756` (4bf17738e) | patch | Grid flange stations are worked out on the client from neighbour collision; `redraw(true)` resends updates to make clients recompute | open (option O3: server drawn state; costs neighbour reads on the server thread) |
| `RackGeometry.java:1249`, `EngineeringExport.java:306` | dead | `spool()` is always false for grid racks; the exporter draws no grid flanges | decision R4 |
| `RackGeometry.java:435-517,86,457,1706` | dead | `placed`, `steep`, `STEEP`, `preview` reached only by tests and one tool | waits on R1 |
| `RackGeometry.java:526,546,905,1693,1751,1833`, `PipeRackBlockEntity.java:132` | dead / breach | Grid branch of `steel()`, 4- and 5-argument `gridSteel`, test-only overloads, a `cap` ternary whose branches are equal, a test-only `Drawn` constructor | in progress (rack consolidation) |
| `RackGeometry.java:2052` (0a10f7d6b) | patch | `quarter` collision split exists for a test's box count | in progress |
| `RackGeometry.java:2005` (a50a5fed9) | patch | Flange clearance recognised by array identity, checked in three places | in progress (typed clearance) |
| `RackGeometry.java:53,695` | dup | `lane != 15` and `option >= 14` hard-coded; comment calls lane 15 a vessel accessory port | in progress |
| `PipeAnchor.java:181-284` (5f9f50b17) | dup | Headroom checked at six sites | in progress |
| `FORMATS.md:15,25`, `pipe-laying.md:100` | doc | Lane 15 called "a process or accessory outlet"; it is `PORT_LANE`, a running column's port. The two rows count lanes on two bases (registry lane = option + 1) | in progress |
| `LineGeometry.java:118` (ae4122f37) | patch (candidate) | `keepsOverhang` keeps any off-centre pipe mesh beyond its cell, decided from mesh bounds; the overhang cannot be picked | open, tied to the rack exit; proposal: the rack decides it, as `beyond` does for oversized lines |
| `FluidLineBackend.java:71` (3cb4e46fb) | patch | Server reads joints from the registry, client from the block copy | open: needs a check of why the copy differs at a relief-outlet host |
| `PipeLayingClient.java:254` (3cb4e46fb) | patch | Relief face removed from the preview's changed faces at the call site | open, low priority |
| `ConduitBend.java` (3c27c7b3c) | dup (design) | A second sweep generator for offset two-ended conduits; pipes keep the fitted mesher | kept: merging changes pipe visuals; the code guide states it |
| `LineToolSession.java:314`, `LineProfile.of` | dup | Mode mapped to the line three times | fixed `23eeb6a29` |
| `PipeLayingToolItem.java:172` | dup | Tooltip used the Paint group key | fixed `23eeb6a29` |
| `PipeLayingToolItem.java:87,158` | patch | Paint and settings refused a stack whose settings component was removed | fixed `23eeb6a29` |
| `LineGeometry.conduit(Mesh,…)` (34a2b899b, 4bf17738e) | dup | The conduit sweep drew equipment tubes under a conduit name, with a one-caller overload | fixed `23eeb6a29`, `LineGeometry.tube` |
| `LinePlacement.java:93`, `PipeRoute.java:208` (3c9b380d1) | breach (minor) | Overloads without `snapToPipeRack` have no production caller | kept: removing them edits 33 call sites in tests outside the Codex commits |
| `en_us.json:326` `item.icheme.pipeline_tool.configure`, `:4564` `message.icheme.sensor.blocked` | dead | Keys of removed code | sent to the batch thread for removal |
| `EquipmentServices.java:262,1158` (34a2b899b) | patch | Bronze feed by kind check plus a pass that recolours every `PIPE` polygon | in progress (model consolidation C4) |
| `ProcessUnit.java:1688` (f5f009cc7) | patch | `kind == MOTOR` inside the shared motor kit | in progress (lid material passed by the caller) |
| `ExchangerDesign:105`, `KettleDesign:105`, `EjectorDesign:75` (a7aa9d174) | dup | The same narrow-shell rooted-nozzle rule copied per kind | in progress (`radialNozzle`) |
| `SubstationDesign:201`, `TrickleBedReactorDesign:243`, `PumpDesign:418`, `ProcessUnit.line` | dup | `r < .05 ? 6 : 12` restated | in progress (`tubeSides`) |
| `PrimeMoverDesign:976` | dup | Re-derives `TubeSupport`'s plate length | in progress |
| `ReliefValveGeometry:175`, `BlanketValveGeometry:104` | dup | Port radius restates the build formula | in progress |
| `CabinHeaterDesign:481` (3aec36c72) | patch | Roof walkway inferred from `width == ROOF_WALK` | in progress |
| `FlareStackDesign:69`, `EquipmentServices:1013`, `PrimeMoverDesign:978`, `EbullatedBedReactorDesign:217` | dup | Four embed depths for one support-seating step | kept: unifying moves geometry by millimetres |
| `CabinHeaterDesign:235` | dup | Radiant nozzles hand-roll the root `rootedNozzle` later made common | kept: moving them changes the start by 0.02 m |
| `EquipmentServices:1015,1118`, `DesalterDesign.feed` | dup | Index arithmetic on the feed's point list | open (C5: a `Feed` record) |
| `EquipmentServicesTest#desalterFeedClears…` | gap | The "wrap between transformers" branch is untested and the test's indices would fail there | open |
| `ProcessUnit.java:1817` | dup | `sweptHeader` re-implements the tangent-elbow pipe | open (C9, larger refactor) |
| `Mesh.java:190` with `equipment_shell.json` `pump_flange_*` | dup | Two alias mechanisms; the JSON keys serve `tools/equipment-drawings/textured.py` | kept: the drawings read the JSON keys |
| `InlineMoverGeometry.java:127` (86e41b281) | breach (minor) | `flowPassage` widened for a test; magic Bezier points | open |
| `DesalterDesign:210`, `EquipmentServices:1108`, `ShapeRasterizer:1100`, `DelayedCokerDrums:288` | history | History wording; the owner citation for the 1 m root was deleted | in progress |
| `ShellVariant.java:41` | dead | `Key` used only by its test since a9ad91196 | fixed `786a2242a` |
| `PipeReflectionIndex.java:110` | dead | Extra copy | fixed `786a2242a` |
| `InstrumentRenderer.java:243` | dup | Three ghosts repeat the aim gate | open, tied to B2 |
| `EquipmentShellModel.java:274` | dup | Nozzle fall-back repeats the body dispatch | open (C2; a full merge is not exact) |
| `WorldTopologyLedger.Structure` / `EquipmentStructure.repaint` | patch | Repaint wrote all seven fields by hand | fixed `13a849392`, `withPaint` |
| `InstrumentService.java:124` | dup | Valve pipe cell computed twice | fixed `13a849392` |
| `FluidDeviceBlockEntity.java:205` | doc | Javadoc said paint flows one way at bind | fixed `13a849392` |
| `FluidDeviceBlock.onRemove`, `InstrumentService.clearLegacy` | patch | Mover socket retirement written twice | open (C1: relies on vanilla calling `onRemove` for a same-block state change; needs the two GameTests) |
| `EquipmentStructure.java:571` | dup | Terminal rule repeats `PowerPorts.eligible` | open (in `runtime/power`, the other thread's file) |
| `PIPELINE_PAINT_REVIEW` (811b4b01b, 297c7db7d) | breach (doc) | GPU timing tables and three dev-client sessions in a task that is neither a performance task nor an owner-requested check | kept as conclusions below; the timing numbers stay in the folded review's last commit |

## Layout sweep

`LayoutSweepProbeTest` (one-off, not committed; source in `tmp/codex-equipment-review/sweep/`) at `dff17840a^` and `29fbdd532`. No Claude commit touches `science/equipment/` in that range, so every difference is Codex's.

| Shape (kind, size, length) | Revision | Shell cells | Likely cause |
|---|---|---|---|
| INDUCED_DRAFT_COOLING_TOWER, all 12 rows | 6 to 7 | 12 m and 14 m sizes +4 | fan-disc collision (dff17840a), M1 |
| CABIN_HEATER 4.0 × 48 | 8, unchanged | 2406 to 2402 | upper walkway (3aec36c72) or header collision (f3ec5938f) |
| FLUIDIZED_BED_BOILER 12×2, 14×2, 14×3, 16×2, 16×3 | 2, unchanged | +2 each | drain clamps (1e59a7275) |
| BATCH_STILL 1500 | 3, unchanged | 41 to 39 | tangent condenser bends (4bf17738e) |
| FLUID_CONVERTER 2×2, 2×24; GAS_CONVERTER 2×2, 2×24 | 4 and 2, unchanged | −1 each | conduit clamps (1e59a7275) |
| DESALTER 4.0×6, 4.5×6 | 8, unchanged | +2, +1 | FE conduit straps (1e59a7275) |

Codex's review stated that all 189 desalter diameter and length pairs matched; this sweep, at the default support and heading north, finds two that do not. Nozzle pipe blocks, boxes and interiors are unchanged in every row. Not swept: other headings, supports, banks, duty variants (pump heads), exchanger types and still options.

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
- Built-in conduits (desalter transformer feed, motor feed) use the fitted conduit mesher, bronze `SERVICE_CONDUIT` (desalter feeds 108 to 180 facets, motor 24 to 132). The large motor's conduit ends in a 120 mm entry box on the casing (it ended about 101 mm outside). Motor cooler and small terminal lid have their own body-painted sprites.
- Nozzle roots: 15 kinds use `rootedNozzle` (root inside the carrier, taper to the connected size, 0.02 m overlap); cells and bore slots are computed without the root (`keepFootprint`).
- Collision added: cabin heater headers and crossover, still goosenecks, stirred-reactor spools, liquid-ring discharge cross-leg, grate-boiler economiser header, compressor necks, air-cooler risers, engine charge-air and exhaust branches; thin tubes collide at a radius of at least √2/16 m. Induced-tower fan discs: sampled rotor collision cells are shell cells (layout 7).
- Tube supports: BB5 drain and lube suction, substation breather, converter conduit (at most 2 m apart), desalter FE conduit, AE-35 service tubes, EBR motor line, flare pilots, grate-boiler economiser header, FBB drain (22, 28 or 46 steel facets per mount).
- Cabin heater upper walkway: narrow 0.13 m guards and a front deck extended 1/8 block: 0.875 m clear (was 0.50 m for a 0.60 m player).
- Desalter built-in valves use the inline closed casting; four labelled positioner covers (M5). Stirred reactor pipework 1,122 to 786 facets; four-bed trickle bed 888 to 1,032.
- Flanges: casing rings in body paint (`BODY_FLANGE`), nozzle flanges after the line, pump flange pairs fixed (M3). Exchanger mesh 2,999 to 3,072 polygons by tiling.

### Pipe racks

- Every new rack is a `GRID` bay; bays join horizontally and vertically; lines run along either axis (options 0–3 north–south, 4–7 east–west, 8 centre and risers). Directional racks only load from saves (R1).
- Frame: H posts on plates and piers, perimeter girders 5.5/32 deep, knee braces (drawn only), bents at most two blocks apart measured from the loaded component's minimum X and Z (R2), quarter columns where four bays meet, one capped column per inside corner, transfer steel under a setback, sleepers and pipe shoes. A 5 × 4 aligned fixture went from 1,128 to 2,904 polygons.
- Wide pipes (5–6 positions, up to 0.95 m) take a seam with the west (option 15, registry lane 16) or north (option 16, lane 17) neighbour; one registration in the owning bay; the neighbour gets derived `Spanning`; the two cells above are reserved (`Headroom`); the intermediate tier clears when either upper bay exists; a wide blind end recedes about 0.152 block at 0.95 m.
- Grid flanges are worked out on the client from neighbour collision; a flange may touch grade and a shared end plane.
- Placement: a full-block outline lets a click on the open centre stack the next tier. Exposed sides climb as ladders (R3) with metal footsteps.

### Blocks, sockets and accessories

- Breaking an in-line pump or compressor, wrench-removing it, or dismantling powered equipment retires its FE socket and its leads; the laid cable keeps its endpoint (B4 for re-fits). Saved lead copies queue their parents and their own cell and rebuild before reconciling. Clients regather sockets when a host changes.
- Accessories install within reach, on a vessel click, or (pipe PSV) on a pipe click; no obstruction or sight test (B2, B3). Removal and channel edits keep reach plus sight.
- The pipe tool targets a fitted PSV's discharge flange and a blanketing valve's supply flange; a pipe-mounted PSV's discharge pipe adds a joint to the host (B1 for removal).
- Nameplates draw only for the active client level. Force Unicode Font no longer changes the GUI scale (GUI thread).

### Client rendering and sound

- Native reflection: each class carries an environment blur in the vertex colour's green byte (paint 173, steel 87, cladding 145, galvanised 217, cast 189, copper 120); bounded premultiplied blend; vertex format and batches unchanged. The brushed and satin comparisons and the probe trial found the probe "difficult to distinguish at normal viewing distance"; timings are in the folded review.
- 25 running equipment loops carry `attenuation_distance` 32 and are selected within 32 blocks (owner: twice the distance). Ladder steps: vanilla metal step at 0.15, local player, upward (C-2).

## Consolidation

Behaviour-preserving changes made, with their proof:

| Change | Commit | Proof |
|---|---|---|
| Lines: mode-to-line mapping, tooltip key, null-safe settings, `LineGeometry.tube` | `23eeb6a29` | compile; `LineContractTest`, `PipeLayingGameTests`, `ConduitLayingGameTests`; drawings |
| Blocks: `Structure.withPaint`, valve pipe cell, javadoc | `13a849392` | `PipelinePaintGameTests`, `AccessoryPipePortGameTests` |
| Client: dead `ShellVariant.Key`, extra copy | `786a2242a` | `ShellVariantTest`, compile |
| Models and racks | in progress | drawings `-Only` for the touched kinds and `PIPE_RACK_GRID_*`, golden test |

## Tests

| Test | Change | Reason |
|---|---|---|
| `ReflectionClassTest#theClassesUseTheSatinFinishTable` | deleted | A copy of the enum's tuning arguments; the LabPBR maps are checked against the textures |
| `ShellVariantTest#theCacheKeepsTheVariantsOfOneCellApart` | deleted | Tested only the dead `ShellVariant.Key` |
| `LineGeometryTest#rackExitKeepsThePortionOfItsOffsetSweepInTheNextCell` | rewritten | Asserted which helper ran; now asserts a vertex beyond the cell |
| `ConduitGeometryTest#shortConnectorLeads…` | rewritten | Expected value came from the mesher `lead()` calls; now asserts the lead's span |
| `ConduitGeometryTest#socketOpeningIsRecessed…` | rewritten | Pinned the implementation constant; now asserts the opening is behind the ring |
| `ReflectionClassTest#labPbrMaps…` | rewritten | Dropped the material tally |
| `ReflectionLawTest#jacketHasADirectionalBand…` | rewritten | Numbers were the law's own output; now asserts the band |
| `EquipmentTexturesTest#theShellModelNamesEveryFlatSprite` | rewritten | Count pin failed and guarded nothing the per-entry checks miss |
| `PipelinePaintGameTests#paintsSelectedPipesAndAConstructedShell` | changed | Builds and checks with the configured finish (D2) |
| `AccessoryPipePortGameTests#aPipeLoadedBeforeItsDrum…` | added | The flange-offset fix |
| `ProcessUnitTest` (5 methods), `PipeRackGeometryTest` (2 methods) | in progress | Primitive and count asserts replaced by geometry asserts |

No probe, trial record or one-off render was under `src/`. Valid but costly tests for the routine lane: see "Lane candidates".

## Tool folders

| Folder | Verdict |
|---|---|
| `pipe-rack-reflection-probe` | removed (single-use; result written above); restore from `13a849392` |
| `pipe-laying-renders` | kept (renderer; README now names the 2026-12-06 scenes) |
| `pbr-textures`, `equipment-drawings`, `custom-equipment-rendering-poc`, `reflection-render`, `pump-sprites` | kept: named by skills, rules or live code; `custom-equipment-rendering-poc` now generates the shipped `rack_steelwork.png` |

## Verification

Codex's reviews report focused unit selections, GameTests (`inline-pump-break`, `socket-lead-cleanup`, `accessory-install`, `accessory-item-install`, `accessory-pipe-ports`, `pipeline-paint`, `nozzle-paint`, `refinery-pipe-paint`, `rack-grid-seam` and the rack scenarios) and offline renders, plus dev-client sessions for the reflections. Not verified by anyone: audio in a client, nameplates after world recreation, the live reflection pass on the straight-pipe seam, the grid rack in a client (ladder audio, branched placement, chunk-load realignment, flange recompute), connector and accessory ghosts. Codex reported three `ProcessUnitTest` failures and "12 equipment geometry-count mismatches" as out of scope; the first three match known left-out failures (K1, K2).

This review's runs: see "Verification runs" (filled at the end of the task).

## Folded reviews

`CABLE_SOCKET_RENDER_REVIEW.md`, `EQUIPMENT_AUDIO_REVIEW.md`, `EQUIPMENT_JOINTS_REVIEW.md`, `EQUIPMENT_PIPE_JOINTS_REVIEW.md`, `PIPELINE_PAINT_REVIEW.md`, `PIPE_RACK_GRID_REVIEW.md`, `PIPE_ROUTING_REVIEW.md` and `TEST_WORLD_VISUAL_DEFECTS_REVIEW.md` are folded into this file; their contradictions are resolved above in favour of the code (the flange-finish sections, the even-seam rack section, the inward-post section, the lane-15 wording). Restore them from the commit named when they are removed.
