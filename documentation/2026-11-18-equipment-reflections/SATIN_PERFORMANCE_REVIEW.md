# Native equipment surface effect benchmark

The native satin effect added 0.033 ms of median GPU time in the render stage that draws it. Whole-frame throughput fell 7.3% in this plant view.

| Measure | Off | On |
| --- | ---: | ---: |
| Frames across four ten-second windows | 69757 | 64631 |
| Mean throughput, frames/s | 1744.0 | 1615.9 |
| Mean frame interval, ms | 0.573 | 0.619 |
| Median frame interval, ms | 0.507 | 0.549 |
| 95th percentile frame interval, ms | 0.816 | 0.859 |
| 99th percentile frame interval, ms | 2.023 | 2.136 |
| Median whole-frame GPU interval, ms | 0.197 | 0.234 |
| Median after-solid-blocks GPU interval, ms | 0.0061 | 0.0389 |
| Median elapsed render-thread time in that stage, ms | 0.0313 | 0.0577 |
| Reflection draw calls / triangles submitted per frame | 0 / 0 | 7 / 117,044 |

## Setup

- Worktree at `aa03df14c`, 2026-11-19. One `runMcpClient` session in a separate copy of the satin test world. NVIDIA GeForce RTX 4070 Ti, driver 610.88, 1280 × 720, VSync off, maximum frame-rate slider at 260 (unlimited). Native AUTO path, no external shader pack, NORMAL equipment detail, reflection strength 1 and range 96 blocks.
- The client registered 16 equipment structures when the probe selected the column at (0, −60, 0). Clear noon, time of day locked. All eight samples reported spectator camera (29.5, −37.46, 31.5), yaw 137.291°, pitch 11.190°.
- The probe switched the production `ClientConfig.REFLECTIONS` value and requested a chunk remesh on transitions. The first window had 20 s warm-up and each subsequent window 8 s. Each measured window ran for 10 s. Counts exclude remeshing during the warm-ups.
- Frame intervals are render-frame completion to completion. GPU timestamps bracket the frame and the highest- through lowest-priority handlers of `AFTER_SOLID_BLOCKS`. Stage measurements include other handlers active in both settings. Queries were read asynchronously 16 frames later, with zero unavailable results. The renderer reported constant draw counts in each enabled window.
- Mean FPS is total frames divided by total measured seconds. Percentile summaries are the medians of the four window percentiles for each setting. Whole-client FPS varied between windows. The stage timing isolates the graphics change more closely. This comparison covers one scene, camera, resolution and GPU.

## Measured windows

| Window | Surface effect | Frames | Mean FPS | Frame p95, ms | GPU frame p50, ms | GPU stage p50, ms |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 1 | Off | 17135 | 1713.5 | 0.811 | 0.200 | 0.0061 |
| 2 | On | 14559 | 1456.1 | 1.013 | 0.233 | 0.0389 |
| 3 | On | 15574 | 1557.5 | 0.895 | 0.233 | 0.0389 |
| 4 | Off | 15952 | 1595.3 | 0.917 | 0.198 | 0.0061 |
| 5 | On | 17191 | 1719.2 | 0.766 | 0.234 | 0.0389 |
| 6 | Off | 18661 | 1866.2 | 0.748 | 0.197 | 0.0061 |
| 7 | Off | 18009 | 1800.9 | 0.820 | 0.197 | 0.0061 |
| 8 | On | 17307 | 1730.8 | 0.824 | 0.234 | 0.0389 |

The worktree's ignored `tmp/surface-bench/` folder holds the client-only sampler, launch script, isolated world, log and per-window CSV. The benchmark client exited after the eighth window.
