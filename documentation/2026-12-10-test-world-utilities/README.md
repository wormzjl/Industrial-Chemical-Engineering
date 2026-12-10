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

## Code areas (planned)

- WP1: `science/fluid/network/BoilerLaws`, `TowerLaws`; `runtime/fluid/BoilerOperation`, `TowerControls`, `TowerCut`;
  their tests; `steam-generation.md`, `cooling-towers.md`.
- WP2: `testworld/CrudeUnitPlant`, `testworld/ColumnTestWorld`; the review GameTests' doc lines; the code guide's
  `testworld/` row.

## Open items

- The two sub-threads (WP1, WP2) and their reports.
- In-game look of the new units: not seen in a client.
