# 2026-12-23 tower rest

Owner, 2026-12-23: "Do this task here: Let a steady cooling tower's lines rest", the first item left open by [the desalter rest batch](../2026-12-23-desalter-rest/DESALTER_REST_REVIEW.md): a tower's makeup line and its water loop were solved nearly every cycle though its load did not change.

- Review: [TOWER_REST_REVIEW.md](TOWER_REST_REVIEW.md).
- Lane: `UnitCut` (the outlet law, moved from `LoggedUnitCut`), `TowerCut`, `TowerControls`, `TowerUnit`, `InventoryControl.steady`, `IslandCoordinator.portPlanned`.
- Saved formats: state format 58 keeps its number; a tower unit's state gains its two last credits ([FORMATS.md](../reference/FORMATS.md)). Protocols: no change.
- Tutorial: no change. Translations: none.
- Tools: none added; the world was measured with `tools/column-soak`.

## History

- 2026-12-23: built on branch `claude/tower-rest` from `claude/desalter-rest`, which must merge first or with it (its port rule is corrected there, `cb1db7899`); code `e0c6a65df`. Measured in the column test world over 20,000 ticks; affected tests and 30 server tests pass. Not merged; no final lane yet.
- 2026-12-23: merged into `main` as 0.44.9 with the desalter rest batch (owner: "Merge both"); translation commit `72eae4077`; the final lane passed on `eded09150`.
