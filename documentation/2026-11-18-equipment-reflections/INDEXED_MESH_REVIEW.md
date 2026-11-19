# Indexed satin mesh benchmark

The indexed renderer recovered **54.7% of the incremental GPU stage time** in the baseline column view. Subtracting the effect-off control in each run gives 32.768 µs before and 14.848 µs after, a saving of 17.920 µs per frame.

| Measurement | Baseline off | Baseline on | Indexed off | Indexed on | On minus off, before → after |
| --- | ---: | ---: | ---: | ---: | ---: |
| Median GPU stage, ms | 0.006144 | 0.038912 | 0.006144 | 0.020992 | 0.032768 → 0.014848 |
| Median elapsed render-thread stage, ms | 0.03125 | 0.05770 | 0.03240 | 0.05285 | 0.02645 → 0.02045 |
| Median whole-frame GPU interval, ms | 0.197120 | 0.233984 | 0.200704 | 0.211456 | 0.036864 → 0.010752 |
| Mean frame interval, ms | 0.5734 | 0.6189 | 0.6029 | 0.6005 | 0.0455 → -0.0024 |
| 95th percentile frame interval, ms | 0.8156 | 0.8595 | 0.9170 | 0.8227 | 0.0439 → -0.0942 |
| Mean throughput, FPS | 1744.0 | 1615.9 | 1658.7 | 1665.4 | — |

The same seven regions submitted 80,612 triangles in every enabled window, down from 117,044 (31.1% fewer). The old sequential stream held 351,132 vertex records. The indexed buffers hold 93,895 (73.3% fewer). Region-owned GPU buffer payload fell from 11,236,224 bytes of BLOCK vertices to 3,820,184 bytes including indices (66.0% smaller). This accounting excludes allocator overhead and the vanilla shared sequential index buffer.

The indexed on/off FPS difference was smaller than the spread between windows. The small apparent advantage with the effect on does not establish a throughput gain from enabling it. Median stage time is the more repeatable measure here. The timed windows cover steady rendering after warm-up. Rebuild latency was not measured separately.

## Reproduction

Benchmark method and baseline windows are in [the original report](SATIN_PERFORMANCE_REVIEW.md). Production changes are `bd0a271be` and `031c4118a`. The rerun used a new copy of the same source world and the same sampler, with one extra geometry log after each enabled window. Native RTX 4070 Ti, driver 610.88, 1280 × 720, normal detail, VSync off, unlocked frame rate, 96-block reflection range, strength 1. Sixteen structures loaded, fixed spectator camera (29.5, −37.46, 31.5) at yaw 137.291°, pitch 11.190°, clear noon. No other Gradle invocation ran during measurement.

The first window had 20 seconds of warm-up, the rest eight seconds each. Each window measured ten seconds. Mean FPS uses total frames divided by measured seconds. Percentile summaries use the median of the four window percentiles per setting. There were 132,956 measured frames and zero unavailable GPU timestamp results.

| Window | Effect | Frames | Mean FPS | Frame p95, ms | GPU frame p50, ms | GPU stage p50, ms |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 1 | Off | 15739 | 1574.0 | 0.980 | 0.201 | 0.006144 |
| 2 | On | 17119 | 1712.0 | 0.798 | 0.211 | 0.020480 |
| 3 | On | 17165 | 1716.6 | 0.792 | 0.211 | 0.020480 |
| 4 | Off | 16813 | 1681.4 | 0.897 | 0.202 | 0.006144 |
| 5 | On | 16862 | 1686.3 | 0.848 | 0.212 | 0.021504 |
| 6 | Off | 17539 | 1754.0 | 0.834 | 0.201 | 0.006144 |
| 7 | Off | 16254 | 1625.4 | 0.937 | 0.201 | 0.006144 |
| 8 | On | 15465 | 1546.6 | 0.939 | 0.212 | 0.021504 |

## Lighting and geometry checks

- Coalescing uses only the original corners of planar flat-shaded faces. The renderer checks every original skylight sample before omitting edges. An interior sample that differs from the corners restores the original triangles and their interpolation. Curved faces retain their original normals and triangles.
- The region remembers all sampled blocks, including samples omitted from the GPU buffer. It checks them over 20 game ticks and queues a rebuild when local skylight changes. Vertex indexing preserves triangle order and all packed shader inputs, including seams in material, normal and light.
- Software raster comparison used a horizontal drum and a large column, both NORMAL and LOW, in full daylight and under a simulated roof band. All eight 520 × 420 comparisons produced identical RGB pixels. The shadow itself changed 25,735 drum pixels per detail level, and 12,155 / 12,141 column pixels at NORMAL / LOW. These renders cover the reflection geometry and satin law; they do not exercise native fog, hardware depth precision or occluder intersections.
- The selected test run passed 982 tests. After the light monitor and emission refinements, the final affected shadow, mesh and pipe checks passed 51 tests. The indexed packing tests compare the expanded vertex attributes against vanilla and exercise both 16- and 32-bit indices.

Scratch sampler, renders and raw windows are under `tmp/surface-bench-indexed/` in this worktree.
