---
name: models-and-sfx
description: Design, review, and repair IChemE equipment models and sound effects. Use for feedback on equipment geometry, pipe and cable joints, racks, collision, textures, native rendering, moving parts, or equipment audio. Covers reproducing reported visual defects, generating reference renders, and authoring or adjusting sounds.
---

# Models and sound effects (IChemE)

These are the owner's rules and the project's tools for how equipment looks and sounds. They were collected from the batches
`2026-11-03-rotating-machinery` and `2026-11-10-custom-shader-system`, including its vacuum pump, chimney and prime mover
batches. The owner judges models on rendered drawings and judges sounds by ear, never in the dev client unless they ask for that.
`AGENTS.md` still governs saves, layouts, tests and delegation.

## Models

### Where a model lives

- A unit kind's design is one `UnitDesign` subclass in `science/equipment/`, for example `PumpDesign`, `VacuumPumpDesign`
  or `PrimeMoverDesign`. It holds the sizes (`minSize`, `maxSize`, `sizeStep`, `sizes`), the constructor rows, the
  datasheet `Line`s, `moves()` and `build(ProcessUnit)`.
- `ProcessUnit` is the shared drawing kit:
  - solids, nozzles (`front`, `end`, `radial`), pipes, motors, decks, ladders, stairs and concrete tables;
  - `grilledFan`, rings and the large motor and generator bodies.
  Reuse its parts before writing new ones.
- `Mesh` holds planar convex facets with a `Material` (a paint channel, or none) and a moving-part index.
- `ShapeRasterizer` turns a shape into cells, solids and ports. `RenderDetail` changes only the drawing.
- For placed lines and racks, start with `LineGeometry`, `ConduitGeometry` and `RackGeometry`. Follow `LinePieces` or
  `PipeRackModel` when the defect appears only across cells or in a particular render context. `PipeRoute` chooses the cells
  of a new route. The line geometry draws its joints and bends.
- Block models such as the constructor and simulator cabinets are JSON, authored in `tools/pump-sprites/`. Their blockstates
  turn them by facing. Their collision boxes are built by `HorizontalShapes.byFacing` from the north boxes.

### Workflow

Use this sequence for new equipment or a substantial redraw. For a defect in a placed model, use the repair workflow below.

1. Physics and the real machine first. Find out what the real package looks like and which three to five cues make it
   recognisable. Use the family cues for the silhouette and the shared finish rules for paint and metal. [Model cues](references/model-cues.md)
2. Build it in the kind's design, from existing `ProcessUnit` parts.
3. Add drawing scenes to `tools/equipment-drawings/EngineeringExport.java` for the smallest size, the largest size and
   each option, such as a coil or a second stage.
4. Render with `./tools/equipment-drawings/update.ps1 -Check`, then with `-Only <kinds or scenes>`. Look at every
   `sheets/views/*-iso.png`, `*-+X.png` and `*--Z.png` before you call it done.
5. Share the iso views from `<worktree>/tmp/<name>/` as local previews or attachments. Where the look is an open choice,
   compare two to four options under the same camera and lighting and let the owner pick.
6. Verify the change and commit it under the project rules. [Verify a model](#verify-a-model)

### Repair a reported model

1. **Reproduce the reported case.** Verify the target worktree, branch and revision before using a previous capture or
   starting a delegated render. Use the reported build or a minimal equivalent fixture. Record the parameters that can
   change the result, such as equipment size and facing, pipe bore and offset, neighboring bays, or connected and capped
   ends. Record the model and fixture changes included in each comparison.
2. **Trace the affected paths.** For a joint, check the centreline, diameter and seat through the mesh, per-cell clipping
   and ownership, collision and selection wherever they affect the symptom. Include a nearby case that could regress,
   such as tangent versus intersecting clearance or placed versus item geometry. For a walkway, ladder or fan, exercise
   passage, climb contact or fall blocking through the actual occupied cells. Keep the expected ports and layout facts.
3. **Render the relevant view from current sources.** Match the fixture, camera, scale and relevant lighting before and
   after. Use the reported angle and add the view that exposes the defect, such as a top view for rack alignment or an
   end view for flange clearance. Reuse a baseline when its source and setup are known and match the comparison. The
   drawing exporter records `snapshot` and `sourceDigest` for main Java and assets. Record changed exporter code and
   fixture inputs separately. Share the resulting images with their verification limits. [Drawing tools](../../../tools/equipment-drawings/README.md)

### Rules

- Every family looks distinct. The owner's words on one model were "looks alike with other rotating equipments": a new
  kind must not read as a generic box and motor. Give it its own silhouette, such as a separator vessel, combustor cans,
  a filter house or a cooling tower stack.
- When the owner says a model "doesn't look like it at all", review it against the real package cue by cue. Send the
  fixes as a numbered list, for example G1 or E3, ordered by how much each fix helps.
- No flat black rectangles. They read as holes. Use louvre bars, filter rows, fins or a spoked grille. Only an open
  stack top or an open fan ring is dark.
- No weld seams. The owner's words on 2026-11-15: "these should not be visually presented". Do not draw plate
  courses or weld lines on a shell, in the mesh or in a sprite. Insulation band straps on cladding are not seams
  and stay (owner, 2026-11-15: "Keep straps").
- Leave glass-tube level gauges off authored pressure-vessel models, including drums, spheres, exchangers and columns.
  The player-installed Digital Level Meter is supported on its designated sensor mounts.
- A manway sits on the vessel's axis (owner, 2026-11-15: "Manhole should be on the axis normally"). Do not shift it
  off the centreline in a model or in a sketch.
- Detail goes into normal textures, not polygons. The owner's words on 2026-11-15: "Take advantage of the normal
  texture system to implement details without increasing polygon too much, keep performance in mind and decrease
  poly when you can". Bolts, straps, pads, fins, louvres and panel frames are relief from one height field
  (`tools/pbr-textures/`; chunk sprites follow decision X5 A of `2026-11-10-custom-shader-system`). Polygons are
  for parts with a silhouette. Count a mesh's polygons by material before and after a change.
- No dumb corners (owner, 2026-12-25: "fix all you can find"). Real pipework turns through a bend, branches at a tee and
  changes size through a reducer. [Pipe corners and branches](#pipe-corners-and-branches)
- Collision follows what a player would walk into. A thin line gets a solid (`ProcessUnit.MIN_TUBE_COLLISION_RADIUS`, set by
  the kit). A valve's handwheel, yoke or actuator gets none: only its body is solid (owner, 2026-12-25: "they are blocking
  the way"). The control valve keeps its actuator box, which holds the data cable's port. The widened radius is for
  collision only; what hides a flow arrow is read from the drawn radius.
- A finish runs on across a joint. The head of a clad vessel is `CLADDING` like its shell, with the jacket following the
  dome, and an exposed pipe has the finish of the port it belongs to.
- For a finish change, identify which part owns the finish, including equipment paint, a connected line or a fixed
  material. [Finish ownership](references/model-cues.md#finish-ownership)
- Proportions come from the real machine. A stack is tall and slender above a transition piece, not a squat silo.
  Ducts join what they feed, and no part floats in the air.
- Nozzle pipe blocks may stand next to each other. The owner lifted the old one-free-block rule on 2026-11-10. Lay
  nozzles out as the real machine has them and keep existing layouts unless the owner approves a layout change.
  The large-column and gasifier exclusions were for the earlier visual redesign. Apply a requested local finish or
  joint repair to those families when it falls within the task.
- Saved structures refresh to the current layout (`EquipmentRefresh`). A nozzle pipe block that moves on an existing
  kind or size needs the owner's approval. When you extend a range, draw the new look only above the old range, as the
  steam turbine sections above 45 MW do, so that existing sizes keep their rows.
- New kinds join the simulator and the constructor (`AGENTS.md`, "New equipment"): `FlowsheetCatalog`, the tile and lang
  line (`FlowsheetPaletteCoverageTest`), and a `ConstructorColumn.Equipment` category.

### Pipe corners and branches

A ball at a corner, two cylinders pushed into each other and an equal-bore branch without a body all read as mistakes.

| Place | Use |
| --- | --- |
| A corner in a line | `ProcessUnit.line` (or `roundedTube`, `pipe`): one polyline through the corner, which draws a 1.5 D bend, tighter where a leg is short. Do not draw one cylinder per leg. |
| A nozzle that turns at a vessel | `ProcessUnit.elbow`, or `HydroprocessingParts.footElbow` |
| A branch about as wide as its run | `ProcessUnit.tee`: a body `teeBody(r)` wide and `teeHalf(r, rb)` to each side. At a reactor's top: `HydroprocessingParts.inletTee`. |
| A small branch on a large run | The branch may enter the run directly. |
| A change of bore | A frustum (reducer), never a step |
| The end of a header | Past its last tee, with a cap |

- Start a neck or line 0.03 m inside the fitting it leaves. Facets that only touch leave a slit.
- An exposed corner must not move a nozzle's port. If the solid cells change, raise the kind's layout revision.
- The instrument cable is routed, not drawn (`InstrumentWiring`). On a lying vessel it goes round the shell at the saddle's
  station and straight down the web to the case. A long slantwise or returning leg means the route fell back to
  `SurfaceJoints`: give it a station where the shell and the support meet. `InstrumentWiringTest` holds the lying vessels.

### Moving parts

- A part turns through the moving-part index on its facets. `UnitDesign.moves()` says the kind has moving parts, and
  `MachineAnimation` draws them apart from the chunk mesh with `RotationAnimation`. `VisualRotation` maps the process rpm
  to the speed you see.
- Use the existing turning parts: `grilledFan` at `ProcessUnit.FAN_SPEED`, `PUMP_SPEED` or `CRANK_SPEED`, the coupling
  hub, a load shaft in an open guard, a damper or flywheel rim.
- Moving parts use unpainted materials only, so they need no tint.

### Block models and facing

- The front of a block model, with its controls or screen, faces the player who placed it.
- If the block's facing property also means something else, turn the model in the blockstate, not the property, and
  read the collision shape of the opposite facing. For example, the constructor's `FACING` is its build direction (owner
  fix 2026-11-10). Changing the property's meaning would move saved builds.

### Verify a model

- Reuse existing results where they still apply. Use `node tools/merge-lane/affected.mjs select` after `testClasses`
  and pass the affected classes to `--tests`, within the task's scope. Include `EquipmentLayoutGoldenTest` when layout
  can change. Update only approved layout rows in `src/test/resources/compat/layouts/layouts.txt`. A shape-field change
  needs a corpus image under `src/test/resources/compat/`. [Measurement rules](../../../documentation/reference/rules/measurement.md) · [Save rules](../../../documentation/reference/rules/saves.md)
- After a mesh change, export every kind (`python tools/equipment-drawings/update.py --geometry-only --output-dir <new folder>`,
  about a minute), then run `corners.py` for ball, bare and pointed joints and `faults.py` for slits and loose parts. Compare
  the smallest and the largest size with the start commit, since a joint that closes at one size can open at another.
  [Drawing tools](../../../tools/equipment-drawings/README.md)
- Native mesh and textured software views cover surfaces, joints, packaged sprites and baked shading. Geometry checks
  and headless scenarios can exercise occupied cells, hits and placement. For defects involving world light, depth,
  animated parts, chunk updates or reflections, check the affected render path and report what remains unverified in
  game. At most one client check per task, when the owner requests it. [In-game rules](../../../documentation/reference/rules/in-game-checks.md) · [Minecraft MCP skill](../minecraft-mcp/SKILL.md)
- In performance work, compare matched scenes and settings and identify the measured stage. For example, sampling a
  cached reflection probe and capturing that probe have separate costs.

## Sound effects

### Where sounds live

- Files: `src/main/resources/assets/icheme/sounds/<name>.ogg`. Each has an entry in `assets/icheme/sounds.json` with
  `"stream": false` and the subtitle key `subtitles.icheme.<name>`. Add the subtitle line to `en_us.json` only.
- Registration: `ModBlocks` (`loop("...")` and the one-shot events).
- Playback is client-only and adds no server state (`AGENTS.md`, engine schedule).
  - `FxSounds` is the single loop budget: at most 12 loops, chosen by level at the listener four times a second, with 3 dB of
    hysteresis; sources of one kind within 6 m merge.
  - The machines' loops come from their watches: `DriverSounds` for drivers and `MoverSounds` for casings. The noise
    watch covers valves, vents, fans, water and burners.
- Pitch is the rpm over the loop's authored rpm, clamped to 0.5 to 2 (`UnitDesign.soundPitch` and the `*_LOOP_RPM`
  constants). When a family's speeds span more than four times, author one loop per speed band. Engines have one at
  1500 rpm and one at 600 rpm.
- A one-shot plays on an event that the client already sees:
  - a block event with client prediction (the hand valve turn, `TURN_EVENT`);
  - the speed crossing zero in the driver watch (the prime movers' start and stop).

### Workflow

For an agreed existing sound or a playback adjustment, reuse the asset and check the affected behavior. [Verify a sound](#verify-a-sound)
Use the candidate workflow below when the owner is choosing the character of a new sound.

1. Take the sound's frequencies and level from the machine and the process.
   - Blade pass = rpm/60 × blades.
   - Firing = cylinders × rpm/120.
   - Gear mesh = teeth × rpm/60.
   - Motor hum = 100 Hz.
   - A valve's level follows its pressure drop: Lw = 70 + 20 log10(ΔP / 20 kPa).
2. Synthesise three candidates, A, B and C, named `<sound>_<letter>_<style>.ogg`, that differ in character. Synthesis
   is the default route (decision X8 A). Recipes are in `references/sound-recipes.md`.
3. Put them in `<worktree>/tmp/<name>/` and in the main checkout's `research/<batch>/sounds/`. Share previews or
   attachments with one line per candidate. Ask the owner to pick and keep the current sound in use until they do.
4. Install the pick:
   - copy it into `assets/icheme/sounds/`;
   - wire it (sounds.json, registration, the watch or the event);
   - record the owner's words, bytes, RMS and peak in the tool's README history.
5. The owner judges sounds by ear. Offer an in-game check; do not start one.

### The owner's taste

- "Too dirty" and "needs to be cleaner" mean too much broadband noise. Build pulses as damped modal rings (two or three
  modes, a few ms each) rather than noise bursts. Keep the broadband floor 12 to 15 dB under the pulses, halve the
  jitter, and keep the low end, such as the exhaust thump or the body. When asked for cleaner, offer two steps: noise down,
  and no noise except a faint low rumble.
- Avoid a plain buzz. Give each pulse its own decay, add small cycle-to-cycle jitter, and add the machine's secondary sources
  (valve train, turbo whistle, inlet hiss) at a lower level.
- A recorded sample is used only when the owner chooses it.
  - Downloading needs the owner's explicit yes, with the file name, source and size.
  - Use the CC0 previews on freesound.org. Keep the downloads in git-ignored `tmp/<name>/` and never stage them.
  - Record the provenance (author, id, URL, licence) in the tool README.
  - Clean a recording with `tools/process-sounds/valve_turn_cc0.py clean`: spectral subtraction with a profile from the
    clip's own quiet part, then a downward expander.

### Tools

- `tools/process-sounds/`: the process loops (`make_loops.py`) and the candidate scripts (`valve_candidates.py`,
  `ejector_candidates.py`, `valve_turn_synth.py`, `valve_turn_cc0.py`, `prime_candidates.py`).
- `tools/machine-sounds/`: the machine loops (pump, compressor, motor, turbine, and the plunger pump's candidates in `plunger_candidates.py`).
- Run them with the authoring Python, isolated:
  `C:/Users/wormz/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe -I <script> <output folder>`.
  The scripts add `tools/pump-compressor-controls/python-deps` (numpy, soundfile, which also reads MP3) to their path.
  That folder is git-ignored: install it from `tools/pump-compressor-controls/requirements.txt` (the command is in the file),
  or copy it from the main checkout's `research/tools/pump-compressor-controls/python-deps/`.
- Write output only under `<worktree>/tmp/<name>/`, with a row in `tmp/INDEX.md`.

### Verify a sound

- Loop: the script prints bytes, RMS, peak, and the seam step against the mean step between samples. The seam step
  should be of the order of the mean step or below.
- RMS: the pump loop's 0.0926 (a pilot flame a third of it).
- One-shot: silent first and last samples, peak 0.7.
- When changing audible range, check the asset attenuation, mixer selection and source-watch reach together. For
  a reused movement sound, check the trigger and cadence against the actual movement and contact.
- An asset-only audio change needs no Gradle run. For wiring or playback code, use the affected checks under
  [Verify a model](#verify-a-model). Subtitle lines wait for the translation commit (`LanguageFilesTest`).
