# Piping Multitool

The former laying item is named Piping Multitool. Hold it and Shift-right-click in the air to open settings. Choose a mode and save. The tool stores its bore and both colors when switching modes.

| Mode | Interaction |
|---|---|
| Pipe, Data cable, Power | Select the two endpoints to lay a line. |
| Pipe Resize | Right-click a pipe to resize that section. Shift-right-click a pipe to resize its run. |
| Paint | Right-click a pipe or rack lane to paint it. Shift-right-click to paint its run. Right-click any shell block to paint the whole assembled machine. |

Primary paint controls the pipe or equipment body. Secondary paint controls flanges or structural steel. Bare steel removes pipe paint and restores the default finish of the corresponding equipment channel.

Run painting uses the resize traversal and its 4,096-pipe limit. Painting a run or machine requires all affected cells to be loaded and editable. Repainting writes the existing paint facts and refreshes the loaded drawing copies. A machine keeps its registered identity, shape, name and attached bypass parts.

The unified item retains the existing `icheme:pipe_laying_tool` registry ID. The standalone sizing item and the old tool mode flags are removed. `icheme:pipe_laying_mode` stores the selection by name and defaults to Pipe when absent. The menu opening data and settings packet carry the mode under `icheme-35`.

## Verification

Compilation and 67 tests across six selected settings, layout, format and codec classes passed. The software previews covered both themes at 320 × 240 and 464 × 254. The full Paint page fits at both sizes.

Five headless GameTests passed. The new fixture used the same item for single-pipe paint, run paint, whole-shell paint, bare and default finishes, and a queued bore change. The existing line-clearance batch checked structural placement for fluid pipe, data cable and power.

## Column pipes, nozzles and connector boxes

Paint mode accepts a physical pipe owned by a running column when its loaded copy and registration agree and the player may edit it. Paint writes the existing line paint fact and preserves the process registration.

Each equipment nozzle derives its finish from the line that actually joins it. The neck follows the primary paint, and the flange follows the secondary paint. Each channel returns to its equipment finish when bare or disconnected. Connector cases, connector doors and instrument junction covers use their dedicated textures without equipment paint.

Three headless GameTests passed. They cover ordinary paint, a pipe owned by a zero-feed column, and the finish published to the client after pipe placement, repainting and removal. Another 115 focused paint, texture, layout, wiring, geometry and reflection checks passed. The offline comparison uses production meshes and game textures for a column, an exchanger and both connector box styles.
