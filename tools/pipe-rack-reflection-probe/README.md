# Pipe rack reflection probe experiment

This dev-client experiment samples one captured environment inside the native equipment reflection pass. Six 90° Minecraft views make a 384 × 128 atlas with three 128 × 128 octahedral tiles. The offline bake filters the same surroundings at 6°, 17°, and 30° in linear light. The material's existing blur byte selects a tile. The shader samples once inside the probe's fade radius and blends the result into the ambient reflection. A sphere around the capture regulates influence. The probe has a fixed origin and uses directional lookup.

## Run the experiment

1. From the IChemE worktree, run `python tools/pipe-rack-reflection-probe/pack.py`. Select the resulting `rack-reflection-probe.zip` in the dev client's resource packs.
2. Copy `RackProbeExperiment.java` into `src/mcpCompat/java/com/wormzjl/icheme/mcpcompat/`, and its mixin into that directory's `mixin/` folder. Add `RackProbeExperimentMixin` to the client array in `src/mcpCompat/resources/icheme_mcp_compat.mixins.json`. Use the `runMcpClient` lane at 1920 × 1080.
3. In a scratch world, turn camera FOV effects down to zero, use first-person spectator, hide the HUD, and fix the weather and daylight. At the capture point, run `/rackprobe fov 90` and `/rackprobe anchor`. Keep the camera position fixed. With the bridge, capture six PNGs in yaw/pitch order `px (-90, 0)`, `nx (90, 0)`, `py (0, -90)`, `ny (0, 90)`, `pz (0, 0)`, and `nz (180, 0)`.
4. From the worktree with Python, NumPy and Pillow, run `python tools/pipe-rack-reflection-probe/bake.py --self-test tmp/pipe-rack-probe/faces tmp/pipe-rack-probe/local-probe.png`. This checks orientation and bakes the atlas for the already running client.
5. Set `/rackprobe fov 70` and take matched shots with `/rackprobe off` and `/rackprobe on 7 0.85`. For paired timings, attach the existing frame-time probe under the compatibility source set before launching. Set its `TIMED` array to `AFTER_SOLID_BLOCKS` to bracket the stage containing the draw, and run `/fpsprobe 5 12 <label>` for each case. The archived probe's unused sound autopilot switch needs a fallback for newer noise kinds. [Frame-time probe](../custom-equipment-rendering-poc/frame-time-probe/README.md)
6. Remove the mixin entry and the three attached Java files after the session. Restore the original FOV effects and resource packs.

The comparison and fixture coordinates are in the [batch review](../../documentation/2026-12-04-test-world-pump-control/PIPELINE_PAINT_REVIEW.md#cached-pipe-rack-probe-trial).
