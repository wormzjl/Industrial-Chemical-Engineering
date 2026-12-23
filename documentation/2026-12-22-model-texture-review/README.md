# 2026-12-22 model and texture review

The owner: "Review all 3D models & textures, and suggest how could you add missing features, make them more realistic and
interesting".

Status: merged into local `main` as 0.44.3 on 2026-12-23, from `claude/youthful-wing-08fd19`. Not pushed. Built: the review's five
faults (F1 to F5), the structure sprites (S1), the default paint by family (P1), the LP hood, and the repairs of a critical
pass over every machine. The six structural repairs (owner, 2026-12-23: "All, turbine A") were merged from the same branch as
0.44.6 on 2026-12-23. The owner picks what is built next.

## Documents

- [MODEL_TEXTURE_REVIEW.md](MODEL_TEXTURE_REVIEW.md): the method, the faults, the suggestions by cost, what to leave alone.

The figures are scratch, in this worktree's `tmp/model-review/` (`model-review.html`; scripts `mock.py`, `zoom.py`,
`blockjson.py`, `page.py`; `faults.py` and `sheet.py` for the fixes, sheets in `faults/`).

## Code areas

`science/equipment` (`SteamTurbineDesign`, `ProcessUnit.towerFan`, `ChimneyDesign`, `Mesh.Material`, the mask sets of
`EquipmentServices` and `InstrumentWiring`), `client/model` (`ReflectionClass`, `EquipmentShellModel`),
`equipment_shell.json`, `tools/pbr-textures`, `tools/cooling-towers/relief`, `tools/still-sprites`. The critical pass: every
`*Design` and layout of `science/equipment`, the shared kit (`ProcessUnit`, `Access`, `Part`, `EquipmentServices`,
`EquipmentSigns`), `tools/equipment-drawings` (`faults.py`, `update.py --geometry-only`), `tools/pump-sprites`. The default
paint: `Paint`, `IChemE.defaultPaint`, `ClientConfig`, `EquipmentPaints`, the constructor's screen, block entity and packet.

## History

- 2026-12-22: every drawing scene exported at `0e44254e8`, 91 rendered with sprites, nine block models, all sprites on
  contact sheets; before and after figures of the finish suggestions on the unchanged meshes. No test run (documents only).
- 2026-12-22: the five faults fixed (owner: "Fix the five faults"); what changed and its counts are in the review, section
  "Built". 776 test classes picked by `affected.mjs select` pass on the final code (`test` 712, `holdGates` 15,
  `equipmentGates` 49). A first run stopped at the layout record: steam turbine layout revision 6.

- 2026-12-22: S1 and P1 (owner: "Paint and concrete"), the LP hood (owner: "doesn't look really good"), and the critical
  pass (owner: "analyze all the results with critic, these mistakes are so dumb"): 166 findings of four critics, 1,933 of the
  new fault search, 90 left and none a hole. Layout revisions raised on 24 kinds and the column. The first run of the picked
  classes (726 of `test`, 15 of `holdGates`, 48 of `equipmentGates`) found seven faults of the repairs, the 35 geometry
  tests the lane leaves out four more; all fixed, checked by those tests, a layout sweep and a drawn-surface sweep of every
  kind.
- 2026-12-23: `main` (0.44.1, then 0.44.2, which made the same geometry code faster) merged in, the translation commit (two
  texts), version 0.44.3 (owner: "merge this job when done"). Tutorial: no change. Final lane at `c0ea28917`: 2,825 tests of 315 picked
  classes and all 199 GameTests pass; the campaign and chain-100 load nothing that changed.
- 2026-12-23: the six structural faults (owner: "All six machines", then "All, turbine A"), drawn as before and after sheets
  first (scratch, not kept). Layout revisions raised on seven kinds; one port moves, the exhaust of large tandem
  steam turbines. The classes `affected.mjs select` picks pass on the final code
  (`test` 4,066 tests of 618 classes, `holdGates` 60, `equipmentGates` 469), and 28 of 30 geometry tests the lane leaves out; the
  two that fail are the two below, with the same messages.
- 2026-12-23: `main` (0.44.5) merged in, version 0.44.6 (owner: "Merge as 0.44.6"). Five equipment icons rendered again (engine,
  both converters, gasifier, sphere). No text changed, so no translation commit; tutorial: no change besides the icons; tools: no
  change. Final lane at `ecaebd461`: 3,662 tests of 503 picked classes, chain-100 (no
  deviation) and all 199 GameTests pass; the campaign loads nothing that changed.

## Open items

- The structural faults still left for the owner: the table at the end of the review's second "Built" section.
- Two left-out geometry tests fail on `main` too: the review, "Geometry tests the lane leaves out".
- Not seen in a client. The fixes are judged on software renders with the game's sprites.
- A player who ever used the Paint page keeps that colour for every family until they press Default.
- The owner's picks. Older open looks it repeats: jacketed lines and the column jacket (2026-12-10), R2 and R5
  (`2026-12-01-equipment-visual-refinements`).
