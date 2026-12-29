# World from above

Draws a built plant of a saved Minecraft world, without the game: a plan from above and cuts across it. Batch `2026-12-25-amine-absorption`, 2026-12-29, for the units beside their pipe racks.

```text
python tools/world-from-above/above.py run/review-world/world tmp/<name>/plan.png --cut z=-7565240 --cut x=1915400
```

- `region.py` reads the region files (blocks, block entities); `above.py` draws. Needs numpy and Pillow.
- Equipment and lines have the paint they are saved with, lighter the higher they stand. Racks are outlines with their lines on them; data cables are orange, power cables purple, sources green, sinks red.
- A tick at the edge is 10 blocks. `--cut` writes `<name>-z<z>.png` or `<name>-x<x>.png` beside the plan, seen from the south or the east.
- `--log run/review-world/logs/latest.log` writes the tags of the large pieces (heaters, reactors, columns, compressors) on the plan, from the log's `world_piece` lines.
- The world must be saved and closed: the review server's is, once its batch has ended.
