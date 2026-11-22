# 0.36.0 merge preparation

The release is prepared on `claude/large-column-surface-shader-f22680` against local `main` at `ec5e8cbb1`. The release branch includes the cooling tower’s leaving-water target wording and the Field Guide refresh. The owner selected version 0.36.0.

| Area | Work included |
| --- | --- |
| Equipment and visuals | Combined turbine packages, optional heat recovery, revised combustion engine radiators, paired exchanger bypass, inlet and wiring fixes, and new material finishes |
| Operation | Shared equipment Overviews and composition cards, column comparisons and presets, local first-open pages, and queued edits with the latest valid conflicting setting applied |
| Tutorial | Updated equipment and column tours, guide steps and glossary, including the compact Diagram and Readings panes |
| Formats | Wire protocol `icheme-26`, fluid facts schema 36, assembly store format 3 and shape corpus 18. The separate turbine exhaust kind and old turbine selections are retired. Old exchanger, furnace and column facts in the affected formats are refused. Air cooler duty and independent lengths on air coolers and fired heaters are also refused. See [Formats](../reference/FORMATS.md). |
| Tooling | Source reachability audit flagged six classes. They are reached by the optional JEI, Iris and Distant Horizons integrations. The equipment and tutorial renderers and texture generators are under [tools](../../tools/INDEX.md). |
| Verification | The standard final lane ran against `3381895ea` on 2026-11-22. Java and headless GameTest failures block release qualification. The review-world sources compile. Locale parity passed for 5,314 keys in each locale. |

## Final lane results

| Stage | Result |
| --- | --- |
| Compilation | Passed for production, test and GameTest sources |
| Java gates | 13 failures in 4,369 tests. Equipment gates had 8 failures and hold gates had 1. The remaining 4 were in the ordinary test task. Column gates passed all 503 tests. |
| Chain-100 exact replay | Passed with zero deviation in state, temperature, phase fraction and flow. |
| Headless GameTests | 2 required failures across 142 GameTests. Both exchanger-bypass fixtures expect a validation report for the previous single-valve arrangement. |
| Watch-seed campaign | Cold random 8 of 14 clean. Bundled random 5 of 13 clean. Both selected campaign commands completed and neither distribution had a refusal. |
| Isolated budget replay | Bundled seed `145` reached the interval attempt limit (E8). Seed `941` still held at the wall deadline (F). |

The previous recovery-lane campaign provides the baseline. Among the same 14 cold seeds, three E5 holds appeared (`65`, `629`, `752`) and three cleared (`6`, `118`, `181`). Among the same 13 bundled seeds, two F holds appeared (`145`, `941`), three cleared (`118`, `678`, `707`), and `431` moved from F to E9. The one-worker replay covers the two new budget holds once each. Aggregate campaign counters cover different seed sets in the two reports.

All 33 junction reference lines were emitted. Against the recovery-lane reference, 16 have identical counters. The 12 mixed-gas cases at the five-second interval used 313 Newton solves, previously 395. Local logs and test XML are under `tmp/merge-lane/release-0360-3381895ea/head/`.

### Failing checks

| Check | Observation |
| --- | --- |
| `DcsGeometryTest` | The controller case texture exists in the main resources and is absent from the equipment gate's restricted resource inputs. |
| `EquipmentLayoutGoldenTest` | The saved layout reference differs from the generated layout table, including heater geometry and pipe positions. |
| `EquipmentPipeReflectionTest` | Both detail levels miss the recorded pipework counts for combustion engine and gas turbine. |
| `EquipmentTexturesTest` | The binding-count test expects 32 sprite entries and sees 39. |
| `PaintTest` | The expected tint for `BODY_FLANGE` differs from the current mapping. |
| `ProcessUnitTest` | The engine port assertion expects a fuel port only. The current engine also exposes its exhaust. |
| `MachineColumnTest` | The prime-mover Speed page uses 360 px in the 338 px design viewport at the tested width. |
| `CrudeUnitSampleTest.SizeAllSampleTest` | The residue cooler E-102 pressure-drop reference is 0.108 bar. The test reads about 0.05636 bar. |
| `ShaftCouplingTest` | The steam-turbine admission test throws `Unknown island 1`. |
| `DeterministicMathSourceTest` | The source scan found 12 calls in `PrimeMoverDesign` that require the deterministic math facade. |
| `AssemblyGameTests` | The assembled bypass never publishes the validation report expected before pipe removal. |
| `ExchangerChunkGameTests` | The bypass fixture fails validation before the remote edit can exercise the unloaded exchanger. |
