# 2026-12-12 test fork heap

Lane: documents and tools, with `build.gradle`. A side thread of the catalyst batch; it merges into `claude/happy-cori-ebbcfb`.

A test JVM of task `test` ran out of heap on large picked runs: one JVM with Gradle's default 512 MiB held about 790 classes' geometry cache, static fixtures and thread-locals, plus a crude-unit film's peak. Every `Test` task now gets 1 GB, set once. The review is [TEST_FORK_HEAP_REVIEW.md](TEST_FORK_HEAP_REVIEW.md); it also holds two findings for the owner (the geometry caches' bounds against the heap, and `NetworkPhaseEngine`'s per-instance thread-local).

## History

- 2026-12-12: run 1 reproduced the failure on P0b's picks and measured what fills the heap; `maxHeapSize = '1g'` set for every `Test` task, the gates' separate line removed (main thread's choice).
- 2026-12-12: run 2 on the same picks with 1 GB: all 790 classes ran, no OutOfMemoryError; live heap after a full collection at most 434 MB, live peak at most 649 MB (margin at least 375 MB).
