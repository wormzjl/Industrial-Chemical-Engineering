# 2026-12-23 desalter rest

Owner, 2026-12-23: "Fix the desalter", the first item left open by [the engine rest rhythm batch](../2026-12-23-engine-rest-rhythm/ENGINE_REST_RHYTHM_REVIEW.md): its crude, wash water and brine lines were solved every cycle though nothing in them changed. While it was being built the owner added: "the desalter should be able to operate with gas, the oil outlet is on the top anyway" and "The desalter outlet is basically controlled by a PCV, there is no reason that it cannot handle gas".

- Review: [DESALTER_REST_REVIEW.md](DESALTER_REST_REVIEW.md).
- Lane: the cut units (`UnitCut`, `LoggedUnitCut`, `DesalterCut`, `DesalterOperation`, `BoilerCut`, `ReactorCut`), `IslandCoordinator.portPlanned`, the column's port wakes, `DesalterTable`, `PassiveStepSolver.stands`, the desalter's view and texts.
- Saved formats: no change. Protocol: the desalter's view lost its `gas` field (display data).
- Tutorial: no change. Translations: three texts reworded and two removed in `en_us.json`; the translation commit belongs to the merge.
- Tools: none added; `tools/heat-gui-renders/DesalterPrototypes.java` follows the view.

## History

- 2026-12-23: built on branch `claude/desalter-rest` from `main` 0.44.8 (`f0954ba31`); measured in the column test world over 44,000 ticks with both columns; affected tests and 30 server tests pass (code `81782fc93`). Not merged; no final lane and no translation commit yet.
- 2026-12-23: two faults of the port rule corrected (a burner's fuel valve that never opened again; a trace from a drained outlet), found by the [tower rest](../2026-12-23-tower-rest/README.md) batch; `DesalterOperationTest.anInletAllButShutOpensAgain` added.
- 2026-12-23: merged into `main` as 0.44.9 with the tower rest batch (owner: "Merge both"); translation commit `72eae4077`; the final lane passed on `eded09150`.
