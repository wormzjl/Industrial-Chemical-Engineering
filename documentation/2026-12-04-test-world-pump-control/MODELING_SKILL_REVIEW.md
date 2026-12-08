# Modeling skill review

Reviewed `models-and-sfx` at `ae4122f37` on `claude/test-world-startup-crash-c29f8a`, using this batch’s model, render, collision and audio work. The priority is a short repair path for an existing build. The current steps for designing new equipment already cover real-machine cues, shared drawing parts, size variants and reference views.

## Findings

### 1. Reproduce the reported build and identify both renders

High priority. The skill’s workflow starts at the unit design and calls for minimum and maximum reference scenes and three standard views. That is useful for new models. The saved five-step offset reproduced the hole at the 800 mm rack exit. A top-down view of the actual seven-bay branch exposed two independent beam offsets. The user also called out reuse of an older capture in this chat. [Skill workflow](../../.claude/skills/models-and-sfx/SKILL.md#workflow) · [Rack exit and girder review](PIPE_RACK_GRID_REVIEW.md#rack-exit-surface-blind-flange-and-branch-girder)

Add a repair workflow that loads the reported parameters or recreates a minimal equivalent fixture. Record the target worktree, branch, source revision and relevant uncommitted inputs for each render. Match the camera, scale, light and fixture where they affect the comparison. Use the reported view first, then the additional view that exposes the defect. Name any fixture differences. A cached image can serve as a baseline when its source and setup match. The exporter already records a source digest and rejects changes during export. The digest covers main Java and assets, so record changed exporter code and fixture inputs separately. Use a local preview or attachment available to the current client. [Exporter](../../tools/equipment-drawings/update.py) · [Drawing tools](../../tools/equipment-drawings/README.md)

### 2. Review the joint and its placed behavior together

High priority. The model map covers authored unit geometry, rasterization and static block models. It omits the boundary where shared geometry becomes clipped, joined, painted, targeted or drawn in a different context. A tangent floor and a beam touching the end plane suppressed a blind flange. The rack icon used directional flags that hid a corner. A visible heater walkway left half a block of player clearance. [Rack exit and girder review](PIPE_RACK_GRID_REVIEW.md#rack-exit-surface-blind-flange-and-branch-girder) · [Walkway and nozzle review](EQUIPMENT_PIPE_JOINTS_REVIEW.md) · [Skill model map](../../.claude/skills/models-and-sfx/SKILL.md#where-a-model-lives)

Trace one connection centreline, diameter and end seat through the affected geometry, cell ownership, collision, selection and render path. Add the smallest neighboring case that could regress. Examples include capped and joined ends, touching and overlapping geometry, rack junctions on both axes, or placed and item views. For walkways, ladders and fans, test passage, contact or fall blocking through the actual occupied cells. Preserve registered port positions and saved layout facts unless the change is approved. Keep route selection and rendered bend geometry distinct when diagnosing why a line takes the wrong path.

### 3. Match the verification to the defect

High priority. The verification section names the layout golden and several geometry classes as default steps, without directing agents to the affected-class selector. It also leaves the reach of reference renders implicit. A cable still darkened at its first bend after the light-sampling change because its lead and bend used different shader layers. A textured software export can show a seam, texture and base normal shading, while runtime lightmaps, layered depth, animated motion, and native reflections need renderer-specific or live evidence. [Skill verification](../../.claude/skills/models-and-sfx/SKILL.md#verify-a-model) · [Cable lighting review](CABLE_SOCKET_RENDER_REVIEW.md#directional-shade-at-the-bend) · [Texture renderer](../../tools/equipment-drawings/README.md#textured-views)

Select only affected classes under the existing rules and reuse stored passes. Run the layout golden when the affected path can change layout, and keep its references unless the intended layout changes. Report separately what a native mesh or sprite render showed, what a geometry check or headless scenario exercised, and what was observed in the graphical client. Keep the existing limit of one owner-requested client check per task. For performance work compare the same scene and settings, and state which stage was measured. The rack probe trial measured sampling a baked atlas. Runtime capture cost remained open. [Measurement rules](../reference/rules/measurement.md#no-repeated-tests) · [Client check rules](../reference/rules/in-game-checks.md) · [Probe trial](PIPELINE_PAINT_REVIEW.md#cached-pipe-rack-probe-trial)

### 4. Put finish ownership in the shared modeling cues

Medium priority. The modeling rules explain detail budgets and which parts should have real geometry. They leave paint inheritance to each model. Several exchanges concerned different objects called a flange. The latest choice gives casing flanges and end-cover rings the body finish. Nozzle necks and terminal flanges derive their finishes from the connected line’s primary and secondary finishes. An exposed run can inherit that finish when it has one defined source port. Bolts, gaskets and connector boxes keep their assigned materials. Motor casing covers with dedicated textures are distinct from external connector boxes. [Paint and connected pipework](PIPELINE_PAINT_REVIEW.md#body-paint-on-casing-flanges) · [Motor covers](EQUIPMENT_JOINTS_REVIEW.md#motor-enclosure-textures) · [Modeling rules](../../.claude/skills/models-and-sfx/SKILL.md#rules)

Add the finish rules in `references/model-cues.md`. Check a painted and a bare or disconnected case when the affected renderer handles them differently. For seam defects, compare the rings, normals and texture coordinates across the join. For finish changes, compare the ordinary texture and the native reflection material if both paths draw the part. Keep the existing guidance to model silhouette and use relief textures for small surface detail.

### 5. Clarify the scope of older rules

Medium priority. The pressure-vessel rule starts with a broad prohibition on level gauges and later permits the sensor item. Name the disallowed modeled glass-tube detail and the supported Digital Level Meter explicitly. The same section and model cues leave large columns and gasifiers outside the work as a standing rule. Clarify the historical batch scope so it does not block a directly requested fix to a column’s pipe finish or a shared casing feature. Keep the owner approval rule for moves to saved nozzle layouts. [Accessory installation](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#accessory-installation-beside-pipes-2026-12-05) · [Column pipe paint](PIPELINE_PAINT_REVIEW.md#column-pipes-nozzles-and-connector-boxes) · [Pressure-vessel rule](../../.claude/skills/models-and-sfx/SKILL.md#rules)

### 6. Cover sound reuse and playback changes

Lower priority for modeling. The sound workflow prescribes three synthesized candidates. Keep that for a new sound with an open creative choice. For an agreed vanilla sound or a playback adjustment, reuse the chosen asset and verify the affected playback behavior. The running-loop range change needed the sound asset, mixer selection and source-watch reach to agree. The metal ladder step used Minecraft’s existing sound and needed the constructed-ladder contact and cadence. [Equipment audio](EQUIPMENT_AUDIO_REVIEW.md) · [Sound workflow](../../.claude/skills/models-and-sfx/SKILL.md#workflow-1)

## Proposed edit boundary

Add **Repair a reported model** beside the new-design workflow, update **Verify a model** to refer to the existing test and client rules, and put the finish examples in `model-cues.md`. Clarify the two older rules and the sound reuse branch in place. This review uses the tracked evidence and prior checks from the chat. The skill and product code were not edited, and there was no new build, test or live run.

## Follow-up

Updated the skill and model cues on the owner’s request. The new repair workflow records the fixture and render source, follows the relevant placed geometry paths and uses the existing affected-test and client rules. The model cues record the agreed finishes, and the sound workflow now covers playback and asset reuse. [Skill](../../.claude/skills/models-and-sfx/SKILL.md) · [Model cues](../../.claude/skills/models-and-sfx/references/model-cues.md)
