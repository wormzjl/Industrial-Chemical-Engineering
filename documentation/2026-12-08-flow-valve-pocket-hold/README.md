# A flow valve above a filling tank holds its island (2026-12-08)

**Status:** In progress since 2026-12-08. The owner chose O4; it is being built against the red test world. Nothing
of the fix is merged.

Found by batch [2026-12-08-valve-law](../2026-12-08-valve-law/README.md): hold-fuzz seed 156 with a flow valve. The
solver code is `main`'s (0.40.4), so the hold exists there; no stored campaign could reach it.

## The defect

- **The world:** a generator fills a tank through its liquid port. A flow valve stands on the line from a junction
  above into that tank's vapour port and points down. Above the junction is an empty tank.
- **Expected:** the valve passes nothing upward. The tank's pressure rises to about 2.3 to 2.4 bar and the fill
  stops. Nothing moves above the tank.
- **The code:** the island holds once the tank passes about 1.03 bar ("Phase/device active-set cycle").
- **The mechanism** (measured and read, `../2026-12-08-valve-law/SEED156_HOLD_REVIEW.md`):
  1. the junction above the valve holds 5.85 kg of the generator's crude that no flow delivered;
  2. the valve line's column flips between the tank's vapour (22 Pa) and that crude (1,640 Pa) from pass to pass;
  3. the open valve at zero flow passes the tank's pressure up to the junction;
  4. the line to the empty tank is reopened, the valve sends vapour up, closes, and reopens on the crude's head.

## Candidate changes (none chosen)

| Change | What it does | Open |
|---|---|---|
| O3 | A one-way device's line stands in its upstream end's column | How many columns it changes |
| O4 | A junction no source drives holds the ambient, whatever it was built on | It changes what D46 and D55 state; how many junctions |
| O1 | A one-way flow valve starts closed when its upstream side is sealed | How often that start occurs |

In a toy of the pocket each one alone solves every step of the fill. The toy does not rank them.

## Documents

- [REACH_COUNT_REVIEW.md](REACH_COUNT_REVIEW.md) (step P0): the counts and the test world's first run.
- [FIX_PLAN.md](FIX_PLAN.md): the options with their numbers, the recommendation and the build outline.

## History

- 2026-12-08: the owner asked for the fix plan ("Yes, plan the fix"). Step P0 goes to the diagnosis thread (Opus,
  high; it holds the trace and the code it read): a single-use probe that counts what O3, O4 and O1 would touch on
  the 200 flow-valve seeds without seed 156, and a test world built from seed 156's layout. Its brief is the
  thread's message of that time. The branch is cut from the valve-law batch branch, which holds the harness option.

- 2026-12-08: step P0 merged up to its review (023bdf346): probe 3ee695412 (the last commit that holds it), its
  revert d706c994c, the review b440d5ad5. One run, 199 seeds, clean 199, refused 0; its counters equal step 0d's less
  seed 156's share. The test world `FlowValveAboveFillingTankTest` (3da5bfd7f) fails with the stored hold; it stays
  on `claude/valve-law-seed156-5d1cc1` and is not merged, so this branch stays green. The main thread checked the
  counts against the run's report and that the probe left no change, then wrote `FIX_PLAN.md`.

- 2026-12-08: the owner chose O4 ("Yes, build O4"), which also rules on D46 and D55: a junction the balance leaves
  undriven is a placeholder, whatever it was built on. The diagnosis thread (Opus, high) builds it on its branch
  against the red test world: first a split of the 265 junctions into unfeedable and feedable (a gate: above 53
  feedable it reports before any change, and the main thread decides the rule's scope), then the change in
  `PassiveNetwork.mintJunctions`, the test world with its end state, the tests `affected.mjs select` picks, one
  199-seed check with flow valves on, and `O4_BUILD_REVIEW.md`. Its brief is the thread's message of that time.

## Open items

- The build of O4 is running; nothing of it is merged.
- That O4 alone turns the test world green is not shown.
- The red test world is on its own branch only.
