# Test world utilities

Purpose: the test world makes its own steam and cools its own condenser water. Fuel-fired shell boilers replace the
steam generator. An induced-draft cooling tower, a circulation pump and a closed loop replace the condenser's
once-through water. A drum's feed and a tower's makeup are no longer capped, so a fill runs as fast as its line allows.

Lanes (`COLLABORATION.md` section 2): WP1 fluid laws (`BoilerLaws`, `TowerLaws`) and runtime (`BoilerOperation`, `TowerCut`,
`TowerControls`), no hot file; WP2 `testworld/`, no hot file. Class: WP1 PHYSICS (owner's option, with numbers); WP2 a
new plant build in the test world, no reference moves outside `testworld/`.

Status: merged into `main` as 0.43.0 on 2026-12-11; the final lane passed at `bab935ae2`; not pushed. In progress since 2026-12-10, planned 2026-12-10, on the owner's request ("Complete the test world with a fuel fired steam generator for steam,
and a water cooling tower to cool the condenser water") and the owner's answer on the start ("Filling rate should not be
limited").

## Documents

- [TEST_WORLD_UTILITIES_PLAN.md](TEST_WORLD_UTILITIES_PLAN.md): the plant today, WP1 (no cap on a fill), WP2 (the
  boilers, the tower loop, the start step `UTILITIES`), what is ruled out, the pitfalls.
- [FILL_UNCAPPED_REVIEW.md](FILL_UNCAPPED_REVIEW.md): WP1 as built: the port check, the caps removed, `LEVEL_LOW`, GIVE's
  bound, the tower's water in transit, the overshoot numbers, the hidden give run's limit (options for the owner).
- [TEST_WORLD_UTILITIES_REVIEW.md](TEST_WORLD_UTILITIES_REVIEW.md): WP2 as built: the boilers and the tower loop, the sheet
  (D6 to D11, D16), the fixes D12 to D19, the 15-minute runs, the probes and run options, the follow-ups.

## History

- 2026-12-10: plan written on main 0.42.0 (`34fe76e29`).
  - Read: `CrudeUnitPlant`, `ColumnTestWorld`, `BoilerLaws`, `TowerLaws`, `TowerCut`, `ColumnCycle`'s cooling and steam
    shares, `SteamGeneratorSizing`, `PumpSizing`, `CoolingTowerSizing`, and the 2026-12-09 test world sizing log.
  - Asked the owner how the start should wait for the boilers. The first fill would take about 15 min of play under the
    feed cap (2 × capacity) and the half-level trip. The owner: "Filling rate should not be limited".
  - My choices, open to the owner's veto:
    - the sizing sheet and the bundled example stay as they are;
    - the feedwater comes from a 15 bar, 105 °C generator, not a pump;
    - the steam is saturated, with 1.4 MW less into the sump, reported and not built;
    - the tower's held-account bound uses the makeup's plan in force.
- 2026-12-10: the owner picked each open choice (plan, "The owner's decisions"):
  - D2: `LEVEL_LOW` is a plain level alarm ("reaches low level");
  - D3: the tower's held account is bounded by the makeup's plan in force;
  - D4: saturated steam;
  - D5: intake water in both units;
  - D6: the boilers and the tower loop go on the sizing sheet ("Put them on the sheet"), so the bundled CDU example
    changes.
- 2026-12-10: the owner confirmed that both caps go, the boiler's feed cap and the tower's makeup cap ("Both caps").
  WP1 and WP2 run in their own sessions. WP2 found that the tower is the rule's 6 cells of 8 m (384 m²), not 3 of 12 m;
  the plan was corrected (`bef521bf7`).
- 2026-12-10: AGENTS.md audit at the owner's request. `COLLABORATION.md` and `rules/physics.md` were read late, the
  choices above were first taken as "open to veto" instead of offered as options, and the index status was stale (fixed
  `7ea5e309d`). The briefs file was not written to `research/`: the worktree hook blocks writes to the main checkout.
- 2026-12-10: D7, the owner chose a closed cooling-water loop on the sheet ("Closed loop"). WP2 found that a torn loop
  through today's tower tile closes at zero flow, because the tile has only `in` and `out` and a tear starts empty. So
  `CoolingTowerUnit` gets an optional makeup inlet that the tower sets, an optional blowdown outlet and a circulation
  `flow`, which Size all sets from the condenser's duty. A sheet without these ports runs as before.
- 2026-12-10: D8, the main thread's, taken from D4: the column door's steam row states the steam the boilers deliver (the
  mixer's outlet temperature from the sheet's run), not the preset's 533.15 K. This applies to the bundled example and to
  the world column's design specs. Otherwise every run of the example warns `column.steam_cool`.
- 2026-12-10: D9, the owner chose "Sheet follows world". WP2 found that the sheet's fired drum (`SteamDrum.fired`) stated
  its steam at h_g(P_set) throttled to the delivery pressure, 441 K for 10.2 to 5 bar. The world (`BoilerOperation`, Q1 B)
  books it saturated at the delivery pressure, 425 K: 16 K and 0.18 MW apart on the column's steam. The sheet's fired
  drum now states steam at h_g(T_sat(delivery)), with the difference in the drum's heat; a kettle is unchanged. D8's
  steam row follows at about 425 K.
- 2026-12-10: WP1 built on `claude/optimistic-swartz-5ac677` (from main 0.42.2, `f6b305ab7`): no feed or makeup bound; a
  fill port saturates (129.0 kg/s at 1000 and 2000 kg/s asked); `LEVEL_LOW` a plain level alarm (D2), on a tower at 0.9 of its level, on a boiler drum at the larger of that and the halfway point to the low-low (D10); GIVE's bound on the
  plan in force, at least `TowerLaws.steadyMakeup`; the tower's level law counts the water in transit in GIVE (an empty
  432 m³ basin stood 82 % over its level without it). Review: FILL_UNCAPPED_REVIEW.md.
- 2026-12-10: WP1 done on `claude/optimistic-swartz-5ac677` (`5f4732a37` to `60b463b2b`, from main 0.42.2): no cap on a
  fill, D2 and D3. Its port check: a target far above its line leaves the valve open with no hold. The tower's level law
  now counts the water in transit in GIVE; without it an uncapped fill rose to +81.5 % of the level. Its 677 selected
  classes and the `shell-boiler` and `cooling-tower` GameTests pass. Review: `FILL_UNCAPPED_REVIEW.md`. Open for the
  owner: on steam kettles from a 1.25 m bundle, 0.9 of the level stands under the low-low, so `LEVEL_LOW` never comes
  before `BOIL_DRY`.
- 2026-12-10: D10, the owner chose B for `LEVEL_LOW` on boiler drums: below the larger of 0.9 of the level and the
  halfway point between the level and the low-low (the 0.42.1 threshold), whatever flows in. On every drum size the
  alarm then comes before `BOIL_DRY`; the tower keeps 0.9. WP1 builds it.
- 2026-12-10: D11, the owner chose to fix the sheet's reboiler steam rule. `ColumnSides.steam` compared the steam's
  saturation temperature with the column's bottoms (583.0 K), not with what the kettle boils at (584.6 to 599.9 K). On
  the new example, 100 bar steam (583.9 K) then condensed into a kettle with a cold end of −0.7 K, and
  `CrudeUnitSampleTest.aReboiledColumnTakesAKettle` read RED. The rule now compares with the kettle's boiling outlet
  plus its approach, and the test's steam goes to 160 bar. WP2 builds it.
- 2026-12-10: the owner: "fix bugs, get a 15min stabilized run, and merge it to main". WP2 runs `review-operation`
  holding the plant 15 min of play after DONE and fixes what that run shows. A merge-prep thread (Opus medium) is
  proposed: the CHANGELOG, the translation commit, the code guide, the tutorial, the tooling cleanup and the final lane,
  on the joined branch. The version waits for the owner's choice. The owner: "merge prep only when everything's
  done". The merge-prep thread starts only after WP1 and WP2 have finished and are joined.
- 2026-12-10: version 0.43.0, chosen by the main thread when the owner said "decide by yourself". The batch changes model
  rules a player meets: the boiler and tower fill laws and `LEVEL_LOW`, the tower tile's new ports and circulation, the
  sheet's fired-drum steam and its reboiler steam rule, and the test world's plant.
- 2026-12-10: WP1 final at `bb96876bb`, D10 included. The halfway point is the larger term at every shell boiler and
  kettle size, so a drum's alarm volume is 0.42.1's; only the inflow condition is gone. The 677 selected classes and
  both GameTest batches pass. The main thread read the source diff (12 files, 586 lines added and 70 removed,
  most of them tests).
- 2026-12-11: D12, the owner chose one rule for all sizes. The 15-minute run could not build: on a fuel-fired shell boiler
  of 3.2 m and up the FUEL nozzle opened into the boiler's own door ring (`ShellBoilerDesign.fuelLine`, `plane =
  floor(side − NECK)`, from 0.42.1), so no pipe could join it. The fuel flange now sits at the boiler's −x face for every
  size: 1.2 to 2.8 m are unchanged, and the FUEL pipe block of 3.0 to 3.8 m moves one cell west. A new test checks that
  every nozzle opens onto a free cell. WP2 builds it.
  Built form: `plane = min(floor(side − NECK), floor(a − r − 0.03))`. The first formula, `floor(min(side, a − r − 0.03) −
  NECK)`, also grew the 2.6 and 2.8 m boxes by one cell. 1.2 to 2.8 m are unchanged; on 3.0 to 3.8 m the FUEL pipe block
  moves from (0,1,0) to (−1,1,0) and no box changes. No nozzle faces its own unit on any of the 808 designed shapes.
  The shell boiler's layout revision goes from 3 to 4.
- 2026-12-11: WP2's 15-minute run passed on `27164dec6`: 30 of 30 reports steady, the column on a solved table, both
  boilers at their set, the basin at its level, the circulation 0.3 % over design, the fill's outlet at 298.15 K, no
  island held. First steam came 229 s of play after the check. `review-control-yard` passed 15 of 15. D13: a pipe before
  a tower's makeup or blowdown nozzle is now drawn joined (an older defect). The owner asked to fix bugs before the
  merge, so WP2 now fixes its findings:
  - the boilers' cycles that do not balance;
  - CAVITATION on the circulation pump;
  - the steam valve reading 2/3 of its flow;
  - the world's condenser and bottoms against the sheet;
  - the desalter's BRINE overdraw at the stop.
  It then reruns the hold.
- 2026-12-11: WP2 done on `claude/trusting-khayyam-82d58c`. The 15-minute run passed (30 of 30 reports steady) and
  `review-control-yard` passed. On the way: D12, the owner's A (a fuel boiler's fuel flange at its −x face; from 3.2 m its
  pipe block lay in the head ring; layout revision 4), and D13, a pipe before a cooling tower's makeup or blowdown nozzle
  now draws joined (`PhysicalFluidTopology.builtFaces`). Open findings: the column's steam valve reads 2/3 of its flow, a
  desalter BRINE overdraw at the server's stop. Review: TEST_WORLD_UTILITIES_REVIEW.md.
- 2026-12-11: D14 (WP2, `c2d9e6bfd`): `ControlConstraints.standing` held the column's steam valve open behind the two
  boiler port valves' 8.17 kg/s sum whenever its target was above 4.083 kg/s. That caused the boilers' unbalanced cycles
  and the valve reading 2/3 of its flow.
- 2026-12-11: D15, decided by the main thread. The circulation pump's CAVITATION is the world's Gülich inception rule:
  sigma 3.71 is under 4, with NPSH available 8.17 m against an NPSH3 of 2.20 m. No dissolved air is involved. The test
  world's pump gets a flooded suction (its eye below the basin's water, aiming for sigma ≥ 4.5), as a real tower pump
  has; no rule changes. Follow-up: the sheet passes HI's 1 m margin while the world shows CAVITATION below 4 × NPSH3.
- 2026-12-11: D16 (WP2, `8824d942b`): the sheet's `Service.of` classes a pump suction as boiling by the world pump's
  edge, the larger of the vapour pressure and the clean zone's edge, not by a bubble pressure that counts dissolved air.
  It moves no sizing reference: the review plant's cold water holds no gas, so it was a cold suction before too. D17
  (WP2, `4c9462035`, the save/load follow-up in progress): the desalter and boiler cuts had no `replayThrough`, so a save
  replayed BRINE past a cycle that had not run. Item 4 is left as a follow-up. On the final run, from crude 4 to the coil
  outlet the world adds 104.9 MW against the sheet's 97.3 MW, about 7.1 MW more into the column, and its condenser runs
  7.4 MW over the sheet's sized 25.95 MW. The candidate cause, inferred and not read: the world's coil outlet stands near
  the column's pressure (270.9 kPa) where the sheet's stands at 1295 kPa, so more crude vaporizes.
- 2026-12-11: WP2 fixes before the merge, on the main thread's request. D14: the column's steam inlet stood open behind
  its boilers' rows in every other cycle (`ControlConstraints.standing`); the steam valve now reads 5.958 kg/s and both
  drums hold 1 020 kPa with steam equal to feed. D16: the sheet's suction class reads the pump's own limit. D17: a
  desalter's and a boiler's port island replays only to its unit's next cycle, and a load books no replay before the
  ports stand (no more BRINE overdraw). D15 (pump `CAVITATION` at σ 3.71): recorded, no change. The world's 33.3 MW
  condenser against the sheet's 25.95 MW: the charge path, a follow-up. The 15-minute run (30 of 30) and the control
  yard (15 of 15) passed on `74a905f8c`.
- 2026-12-11: D15, the main thread's choice C: the circulation pump's suction is flooded. The tower stands on a 4 m
  plinth, its basin outlet level with the pump's suction; σ 3.71 → 5.51, no `CAVITATION` after the start, no rule
  change. On `ff177c4e4` the 15-minute run failed once on report 1 (the column's first composition solve stalled) and
  passed on its replay (30 of 30); the control yard passed.
- 2026-12-11: D15 as built (WP2, `ff177c4e4`): a 4 m plinth, the smallest whole-block raise that puts the pump's eye (4.5
  m) under the basin's lowest operating water (4.9 m). Sigma went from 3.71 to 5.51, with no CAVITATION after the start.
  The hold failed once at report 1, then passed its one replay 30 of 30. The failure: the column's first composition
  solve was refused, stepping from a start table built on the design's 533.2 K steam to the delivered 417.5 K. The
  main thread counts that, and the pump's full-speed runout before the start (sigma 1.86), as this batch's bugs. WP2
  now fixes them: D18, the start table on the delivered steam; D19, the pump's flow set before its drive runs. It
  then reruns the hold.
- 2026-12-11: D18, the world column's start table on the delivered steam (the rig had rebuilt the column from the
  preset's 533.15 K steam), and D19, the circulation pump held stopped with its flow set before its motor runs (no run-out
  before the start). On `d5c7c89ec` the 15-minute run passed in one run (30 of 30, no refusal, σ 5.56) and the control yard
  passed.
- 2026-12-11: merge prep (Opus medium, worktree `agitated-rhodes-a430ea`), tutorial: no change. No Field Guide step names a fill rate, `LEVEL_LOW`, the tower tile's ports or Circulation, or where the boiler's fuel nozzle stands beyond "fuel nozzle on its flank", still true; the Steam chapter's towers step (makeup to the Water nozzle, blowdown to a drain, both run themselves) stays true without the cap. The `contents` card reads `crude_contents.json`, re-recorded by WP2 (`392befd79`) on the new example (bottom corrosion 0.401 to 0.353 mm/y), so it shows the new number with no line changed.
- 2026-12-11: merge prep, code guide (`e69133f1d`, follow-up `d4b70d94c`): 15 chapters checked against the branch's code and their snapshots set (steam generation, cooling towers, simulator units and sizing, equipment designs, verification and verification tests, the README's testworld row and module counts, runtime registry, engine and units, fluid step and laws, simulator screen, wired control). The stale steam-line trap on `icheme:refinery` is removed. `FORMATS.md` needs no change (the tower's `flow` is a door parameter, the layout revision no format row).
- 2026-12-11: merge prep, translation commit (`032482f68`): `port.makeup`, `door.tower.circulation` added and `column.steam_low` rewritten in zh_cn, fr_fr, es_es and ja_jp; `check.js` OK and no key missing in each. Older `english_changed` entries that `stale-translations.js` lists (zh 44, ja 17, fr 7, es 1) are from earlier batches and were left alone.
- 2026-12-11: merge prep, tooling cleanup (`aee4a2ebd`): `main-reach.pl` names no class of this batch; no test-only code in `src/main`; `tools/crude-unit-sample` kept (live), no folder removed; `tools/heat-gui-renders` unchanged against main.
- 2026-12-11: merge prep, CHANGELOG `[0.43.0] - 2026-12-11` and `mod_version=0.43.0` (`aaec0176d`).
- 2026-12-11: merge prep, batch documents: this README's merge-prep section, the history in date order, the status and the index row.
- 2026-12-11: the final lane at `bab935ae2` passed: 3 355 tests, chain-100 exact, 190 GameTests, the campaign's 8 holds
  those of main's last lane. `everyNozzleFacesACellOutsideItsUnit` stays in the lane: the lane was past its 8-minute
  ceiling on main's line already, and the test is the lane's only run of the nozzle pipe-cell check.
- 2026-12-11: the final lane passed at `bab935ae2`. It ran 3 355 tests with 0 failures, chain-100 exact, and 190 of 190
  GameTests; the campaign's holds are the same seeds at the same ticks as main's last lane. Merged into `main` as 0.43.0
  by the main thread, on the owner's "merge it to main"; not pushed.

## Merge prep

- Tutorial: no change (history, 2026-12-11): nothing a Field Guide step states moved; the `contents` card reads its re-recorded numbers.
- Code guide: `steam-generation.md`, `cooling-towers.md`, `simulator-units.md`, `simulator-sizing.md`, `equipment-designs.md`,
  `verification.md`, `verification-tests.md`, `README.md`, `runtime-registry.md`, `runtime-engine.md`, `runtime-units.md`,
  `fluid-step.md`, `fluid-laws.md`, `simulator-screen.md`, `wired-control-power.md` (`e69133f1d`, follow-up `d4b70d94c`).
- Translation commit: `032482f68` (three keys, four languages).
- Tooling cleanup: nothing to move or remove (`aee4a2ebd`); `ReviewBatch.HOLD`, `Rig.held` and `PlantBuilder.why` stay.
- Version: 0.43.0 (`aaec0176d`). Final lane: passed at `bab935ae2` on 2026-12-11 (review, "The final lane").

## Code areas

- WP1: `science/fluid/network/BoilerLaws`, `TowerLaws`; `runtime/fluid/BoilerOperation`, `TowerControls`, `TowerCut`; their tests.
- WP2: `testworld/CrudeUnitPlant`, `ColumnTestWorld`, `PlantBuilder`; the sheet's `CoolingTowerUnit`, `SteamDrum`, `ColumnSides`,
  `ColumnBlockSolve`, `Proposal`, `Service`, `ColumnSizing`; `ShellBoilerDesign` (D12); `PhysicalFluidTopology.builtFaces` (D13);
  `ControlConstraints` (D14); `DesalterCut`, `BoilerCut`, `PhysicalRegistry.load` (D17); the flowsheet client's tower door and
  ports; the review GameTests (`ReviewBatch.HOLD`, `ColumnOperationReviewWorld`); `crude_unit.json`.

## Open items

- In-game look of the boilers, the tower and the loop: not seen in a client.
- WP2's follow-ups (review, "Follow-ups"): the sheet's coil outlet pressure against the world's (item 4), the NPSH margin
  against `CAVITATION`, the preview's replay bound, the two left-out `ProcessUnitTest` failures from before this batch.
