# Test world utilities

Purpose: the test world makes its own steam and cools its own condenser water. Fuel-fired shell boilers replace the
steam generator. An induced-draft cooling tower, a circulation pump and a closed loop replace the condenser's
once-through water. A drum's feed and a tower's makeup are no longer capped, so a fill runs as fast as its line allows.

Lanes (`COLLABORATION.md` section 2): WP1 fluid laws (`BoilerLaws`, `TowerLaws`) and runtime (`BoilerOperation`, `TowerCut`,
`TowerControls`), no hot file; WP2 `testworld/`, no hot file. Class: WP1 PHYSICS (owner's option, with numbers); WP2 a
new plant build in the test world, no reference moves outside `testworld/`.

Status: in progress since 2026-12-10, planned 2026-12-10, on the owner's request ("Complete the test world with a fuel fired steam generator for steam,
and a water cooling tower to cool the condenser water") and the owner's answer on the start ("Filling rate should not be
limited").

## Documents

- [TEST_WORLD_UTILITIES_PLAN.md](TEST_WORLD_UTILITIES_PLAN.md): the plant today, WP1 (no cap on a fill), WP2 (the
  boilers, the tower loop, the start step `UTILITIES`), what is ruled out, the pitfalls.
- [FILL_UNCAPPED_REVIEW.md](FILL_UNCAPPED_REVIEW.md): WP1 as built: the port check, the caps removed, `LEVEL_LOW`, GIVE's
  bound, the tower's water in transit, the overshoot numbers, the hidden give run's limit (options for the owner).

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
- 2026-12-10: AGENTS.md audit at the owner's request. `COLLABORATION.md` and `rules/physics.md` were read late, the
  choices above were first taken as "open to veto" instead of offered as options, and the index status was stale (fixed
  `7ea5e309d`). The briefs file was not written to `research/`: the worktree hook blocks writes to the main checkout.
- 2026-12-10: the owner confirmed that both caps go, the boiler's feed cap and the tower's makeup cap ("Both caps").
  WP1 and WP2 run in their own sessions. WP2 found that the tower is the rule's 6 cells of 8 m (384 m²), not 3 of 12 m;
  the plan was corrected (`bef521bf7`).

- 2026-12-10: WP1 built on `claude/optimistic-swartz-5ac677` (from main 0.42.2, `f6b305ab7`): no feed or makeup bound; a
  fill port saturates (129.0 kg/s at 1000 and 2000 kg/s asked); `LEVEL_LOW` a plain level alarm (D2), on a tower at 0.9 of its level, on a boiler drum at the larger of that and the halfway point to the low-low (D10); GIVE's bound on the
  plan in force, at least `TowerLaws.steadyMakeup`; the tower's level law counts the water in transit in GIVE (an empty
  432 m³ basin stood 82 % over its level without it). Review: FILL_UNCAPPED_REVIEW.md.
- 2026-12-11: WP2 done on `claude/trusting-khayyam-82d58c`. The 15-minute run passed (30 of 30 reports steady) and
  `review-control-yard` passed. On the way: D12, the owner's A (a fuel boiler's fuel flange at its −x face; from 3.2 m its
  pipe block lay in the head ring; layout revision 4), and D13, a pipe before a cooling tower's makeup or blowdown nozzle
  now draws joined (`PhysicalFluidTopology.builtFaces`). Open findings: the column's steam valve reads 2/3 of its flow, a
  desalter BRINE overdraw at the server's stop. Review: TEST_WORLD_UTILITIES_REVIEW.md.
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
- 2026-12-11: D18, the world column's start table on the delivered steam (the rig had rebuilt the column from the
  preset's 533.15 K steam), and D19, the circulation pump held stopped with its flow set before its motor runs (no run-out
  before the start). On `d5c7c89ec` the 15-minute run passed in one run (30 of 30, no refusal, σ 5.56) and the control yard
  passed.

## Code areas (planned)

- WP1: `science/fluid/network/BoilerLaws`, `TowerLaws`; `runtime/fluid/BoilerOperation`, `TowerControls`, `TowerCut`;
  their tests; `steam-generation.md`, `cooling-towers.md`.
- WP2: `testworld/CrudeUnitPlant`, `testworld/ColumnTestWorld`; the review GameTests' doc lines; the code guide's
  `testworld/` row.

## Open items

- The two sub-threads (WP1, WP2) and their reports.
- In-game look of the new units: not seen in a client.
