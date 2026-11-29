# load-hold

Scratch test of the crude island's round-deadline hold (batch `2026-11-16-review-plant-sizing`, `LOAD_HOLD_REVIEW.md`).
Run as a test, never committed under `src/test`.

- `LoadHoldScratchTest.java`: loads a copy of a world's fluid checkpoint from `tmp/load-hold/world/data` (the `data/`
  folder of a save), reloads it into `EventPathWorld` at factor 4, runs ticks and prints each job's solver counters;
  decodes island 1402 from an older pack (offsets of `fluid-3.pack` hard-coded) and runs it beside the other islands;
  solves the island's first job from the committed interval and fresh, with the pump's speed stepped, and with
  rebuilt but equal graphs. Prints, asserts nothing.

Run: copy it into `src/test/java/com/wormzjl/icheme/runtime/fluid/`, then
`./gradlew test --tests com.wormzjl.icheme.runtime.fluid.LoadHoldScratchTest --max-workers=4`, read the `SCRATCH` lines
of `build/test-results/test/TEST-com.wormzjl.icheme.runtime.fluid.LoadHoldScratchTest.xml`, and remove the copy.

## The review world's readbacks (batch `2026-11-27-port-lines-and-desalter-unit`)

Both load world run 2's saved world from `tmp/world-run-2/world/data` (the `data/` folder of the review world's save,
`runReviewWorldServer`); print `RB` (port lines) or `RC` (coolers) lines and assert nothing. Point the path at another save to read it.

- `RunTwoReadbackScratchTest.java`: the island from the charge pump's discharge to V-101's crude port, node by node (each
  pipe's flow and drop), and the column's saved table reference and tick.
- `RunTwoCoolersReadbackScratchTest.java`: the three pumparound coolers' utility sides, partners and heat stores, each
  tube side's enthalpy rise against its HEAT boundaries, with E-101's two sides and H-102's coils as controls.

Run as above: copy into `src/test/java/com/wormzjl/icheme/runtime/fluid/`, then
`./gradlew --offline --max-workers 4 test --tests com.wormzjl.icheme.runtime.fluid.RunTwoCoolersReadbackScratchTest`,
read the lines from `build/test-results/test/`, and remove the copy.

## History

- 2026-11-17: `LoadHoldScratchTest`, the crude island's round-deadline hold (batch `2026-11-16-review-plant-sizing`).
- 2026-11-28: the two readbacks of world run 2's save (batch `2026-11-27-port-lines-and-desalter-unit`: the port lines'
  pressures, and the coolers' tube duties that led to F2).
