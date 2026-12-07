# Contents readings: salt, hydrogen chloride and pH (2026-12-07)

**Status:** in progress since 2026-12-07. Branch `claude/competent-almeida-9251c4` from main 0.40.1 (`78119c6ed`). Not merged.

The owner reported that the desalter's brine shows no washed salt, the crude's salt reads wrong ("Salt 213196.7 mg/kg" on
the desalter's page), the overhead water shows no hydrogen chloride, and the pH stands in for the contents.

## Documents

- [CONTENTS_READINGS_REVIEW.md](CONTENTS_READINGS_REVIEW.md): the expected numbers, findings F1 to F6, the proposal A to C.

## History

- 2026-12-07: review written. F1 fixed: `TankOutlets.leaving` reads a scope's moles as the stock's moles times the
  state's phase share (the tag pass's rule), so a stream from a junction no longer reads its contents times the buffer
  over the state. Test `StockContentsTest.aStreamFromAJunctionReadsItsBuffersContentsNotTheBufferOverItsState`.
  `testClasses` compiles; no test ran (the owner's dev client was running).

## Code areas

- `runtime/fluid/TankOutlets.leaving` (a nozzle's stream contents).

## Open items

- Run `affected.mjs select --since 78119c6ed` and its picks once no dev client runs.
- F2 to F5 (proposal A, B, C) wait for the owner's word.
- F6: the owner's view on the crude's salt data (one value for every grade, the per-cut spread, 0 for an unstated stock).
- The 1 kg state behind 213 196.7 is a candidate; the owner's page should read 150.0 after the fix.
