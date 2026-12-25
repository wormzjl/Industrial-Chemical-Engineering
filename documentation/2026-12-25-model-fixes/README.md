# 2026-12-25 model fixes

Owner reports from the game, with screenshots, on the gas purifier, the compressor, the hydroprocessing reactors, valves
and an exchanger's cable, and: "this kind of dumb corners appears to be quiet common in the models, fix all you
can find and update the modeling skill accordingly when done".

Status: built on `claude/suspicious-shtern-64301f`, from `c4ed27224` (0.44.12). Not merged. No version, changelog entry or
translation yet: they go in at the merge. No text changed.

## Documents

- [MODEL_FIXES_REVIEW.md](MODEL_FIXES_REVIEW.md): the reports, what was wrong, what was built, the checks, the moved results.

## Code areas

`science/equipment`: the kit (`ProcessUnit.tee`, `header`, `line`, `valve`), `LineGeometry.tube`, `Mesh.head`,
`InstrumentWiring`, `ShapeRasterizer`, `HydroprocessingParts` and the designs named in the review. `client/model/ReflectionClass`,
`equipment_shell.json`, `tools/pbr-textures`, `tools/equipment-drawings` (`corners.py`), the `models-and-sfx` skill.

## Open

- Nothing has been seen in a client.
- A large column draws a plain head on a clad body, as before.
- The control valve keeps its actuator's collision box, because its data cable's port is on it.
- The tees and corners of placed pipelines, an exchanger bypass's among them, are drawn by the pipe model and are unchanged.

## History

- 2026-12-25: all nine reports, the corner sweep over every kind and the skill (`b425dd3be` and the commit after it).
