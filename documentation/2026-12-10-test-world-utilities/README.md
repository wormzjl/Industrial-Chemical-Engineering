# Test world utilities

Purpose: the test world makes its own steam and cools its own condenser water. Fuel-fired shell boilers replace the
steam generator. An induced-draft cooling tower, a circulation pump and a closed loop replace the condenser's
once-through water. A drum's feed and a tower's makeup are no longer capped, so a fill runs as fast as its line allows.

Status: planned 2026-12-10, on the owner's request ("Complete the test world with a fuel fired steam generator for steam,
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
    - the tower makeup's cap goes with the boiler's, as the same fill rule;
    - the tower's held-account bound uses the makeup's plan in force.

- 2026-12-10: WP1 built on `claude/optimistic-swartz-5ac677` (from main 0.42.2, `f6b305ab7`): no feed or makeup bound; a
  fill port saturates (129.0 kg/s at 1000 and 2000 kg/s asked); `LEVEL_LOW` on a level not rising; GIVE's bound on the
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
