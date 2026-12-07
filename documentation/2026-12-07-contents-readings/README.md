# Contents readings: salt, hydrogen chloride and pH (2026-12-07)

**Status:** implemented 2026-12-07 (0.40.2). Branch `claude/competent-almeida-9251c4` from main 0.40.1 (`78119c6ed`), merged into `main` on the owner's "Merge as 0.40.2"; the F9 fix merged as 0.40.3 on the owner's "Merge, no lane".

The owner reported that the desalter's brine shows no washed salt, the crude's salt reads wrong ("Salt 213196.7 mg/kg" on
the desalter's page), the overhead water shows no hydrogen chloride, and the pH stands in for the contents.

## Documents

- [CONTENTS_READINGS_REVIEW.md](CONTENTS_READINGS_REVIEW.md): the expected numbers, findings F1 to F9 (F9 fixed after 0.40.2), the proposal A to C
  (built).

## History

- 2026-12-07: review written. F1 fixed: `TankOutlets.leaving` reads a scope's moles as the stock's moles times the
  state's phase share (the tag pass's rule), so a stream from a junction no longer reads its contents times the buffer
  over the state. Test `StockContentsTest.aStreamFromAJunctionReadsItsBuffersContentsNotTheBufferOverItsState`.
  `testClasses` compiles; no test ran (the owner's dev client was running). Commit `28f24d32f`.
- 2026-12-07: F7 fixed: `TankOutlets.contents` reads a junction's phases and free water on its buffer, so its pH no
  longer reads log10(buffer over state) too low. Test `StockContentsTest.aJunctionsWaterReadsItsPhOnItsBuffer`.
  Compiled; not run. F1 is labelled a candidate for the owner's 213 196.7 until the owner's page confirms it.

- 2026-12-07: the owner's whole Contents table fits F1: every bound tag and the salt tag read 1 456.90 times the
  medium crude's values. New observation F8: 14.7 % of the hydrolysable chloride is gone before the desalter, not traced.
- 2026-12-07, package C (owner: "Build A, B, C"; Opus build thread): `DesalterOperation.cycle` step 7 gives a dissolved
  or acid-gas tag on the water `held × min(1, fractions[AQ])` where the contents hold free water (F3). Commit
  `4c615ab90` with its test fix squashed. Test `DesalterOperationTest.theSaltOnTheWaterLeavesWithTheFreeWaterAlone`, the
  per-draw form (main thread's pick (a)): measured over 30 cycles, each outlet's salt on water is its draw's aqueous
  fraction of what stood before it to 2.2e-18, and the oil outlet, drawing the water dissolved in its oil but no aqueous phase in all 30, took none of it (the rule
  before took its whole-water share). The
  brief's three-way equality per mole of aqueous water does not hold where the oil dissolves water: new open finding F9.
  No existing reference moved (the desalter tests assert closures, not outlet salt values).
- 2026-12-07, package B: `TankOutlets.leaving` applies the donor rule to every tag, an account's debt included, and on
  wet water gives a dissolved tag and an acid gas the aqueous row (F5). Commit `b9965cfb6`. Test
  `StockContentsTest.aWetVesselsWaterOutletReadsTheVesselsPh`, passed.
- 2026-12-07, package A: `StockContents.Reading` gains the free water's salt, hydrogen chloride, ammonia and caustic in mg
  per kg of free water, the pH from the same amounts; `FluidView.Contents` and the Assembly Operation snapshot carry
  them (display data, no protocol number, FORMATS.md); the Contents table in two groups, Oil and Free water, with
  heading rows (`CompositionTable` group rows); the sheet's Results page and stream door show the groups; only the
  column's sour water passes free water (F2, F4). Commit: the package A commit, with these documents. Tests `ContentsTableTest`, `StockContentsTest`,
  `FluidPacketCodecTest`, `AssemblyNetworkCodecTest`, `OperationColumnTest`, passed. Renders: `VesselOverviewRender`
  `desalter-water`, `-sour`, `-held` (both themes, 464 by 254 and 320 by 240, scrolled to the end) and `desalter-water-tall`.
- 2026-12-07, tests: `affected.mjs select --since 78119c6ed`, 806 picks (528 `test` classes, 14 `holdGates`, 25
  `equipmentGates`): 3 385 tests, 2 failed: `LanguageFilesTest` (expected until the translation commit) and the new C
  test's closure, a test fault (it closed each tag per carrier, and the field moves salt from the oil to the water); fixed
  to close per tag and run again with `select --since` the A commit's picks (before the squash, `288599be5`): 32 classes (those that load `DesalterOperationTest`), 0 failures; the closure 4.7e-15 of the salt that entered.
  Then the C test counts the cycles where the oil outlet drew water and the whole-water check ran (30 and 30 of 30), run
  with its picks: 32 classes, 0 failures. Then a group row takes its name's line alone where the table stacks its rows
  (`CompositionTable.place`, gated in `ContentsTableTest.aGroupsHeadingIsAGroupRowOnNoBand`), run with its picks: 34
  classes, 0 failures. Results saved in the worktree's `tmp/contents-build/results-run1` to `-run4`.
- 2026-12-07, review and merge: the build thread's branch `claude/contents-readings-build-248a97` (tip `922602312`) read
  by the main thread (engine, readings, table, wire) and fast-forwarded into the batch branch. The two junction cases of
  `StockContentsTest` (F1, F7) passed in run 1 (15 tests, 0 failures). Not merged to `main`.
- 2026-12-07, F8 traced (owner: "Trace F8 first"): the idle startup heater H-102 holds the crude about 5 minutes at
  131.5 °C in its 63.5 m³ of coils; by hand 13.4 to 14.6 % of the hydrolysable chloride becomes `acid_chloride` there,
  against 14.7 % on the owner page. Read and computed from the client log; no run. No code change.
- 2026-12-07, merge preparation (owner: "Prepare the merge"): the desalter tour's Contents line, the code guide, the
  translation commit (zh_cn, fr_fr, es_es, ja_jp), the CHANGELOG under `[Unreleased]`, the tooling checks (nothing to
  remove) and the final lane; see the review's Merge preparation section. No version bump, not merged.
- 2026-12-07, version 0.40.2 (owner: "0.40.2", "Merge as 0.40.2"): `mod_version`, the CHANGELOG section, this status
  and the index row; merged into `main`. Not pushed.
- 2026-12-07, F9 fixed (owner: "F9 only"): `DesalterOperation.cycle` step 7 draws each outlet's fractions of the phases
  before the cycle's draws (`DesalterOperation.draw`), and the water's ions go with the share of the aqueous phase standing
  at the outlet's turn. Commits `b9b51a9bd`, `327d5fa95`. Measured: the brine draws 0.5973 % of the aqueous phase a cycle;
  the oil outlet's water was short by 0.596 % before. The table's age (the phases read on the table's shares until the next
  table) stays by design. Tests `select --since 1874b340f`: 316 tests, 0 failures. Not merged.
- 2026-12-07, version 0.40.3 (owner: "Merge, no lane"): the F9 fix merged into `main`. The final lane was not run on it:
  the lane of 0.40.2 ran before this engine change. Tutorial and translation: no change (no player-facing text). The
  oil outlet's ion share is tested on the hand case only. Not pushed.

## Code areas

- `runtime/fluid/TankOutlets.leaving` (a nozzle's stream contents; every tag by the donor rule, scope FREE on wet water).
- `runtime/fluid/DesalterOperation.cycle` step 7 (the outlets' tags).
- `science/solute/StockContents` (`Reading`'s free water rows, `Ions`), `TagUnits` (the water units).
- `runtime/fluid/FluidView.Contents`, `network/AssemblyNetwork` (the wire), `runtime/fluid/ColumnOperation.tagged`.
- `client/gui/common/ContentsTable`, `CompositionTable` (group rows), `client/gui/flowsheet/ResultsPage`, `StreamDoors`.

## Open items

- The owner's page after the fix (sulfur 1.50 wt%, salt about 146 mg/kg expected) is the last check of F1.
- F8 is closed (owner, 2026-12-07: "look pretty fine for me"): H-102 stays in line. Not traced: V-101 and an acid account on an oil cut.
- F6: the owner's view on the crude's salt data (one value for every grade, the per-cut spread, 0 for an unstated stock).
- Nothing of this batch is seen in a client: the owner's client runs the main checkout's build.
