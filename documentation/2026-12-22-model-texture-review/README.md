# 2026-12-22 model and texture review

The owner: "Review all 3D models & textures, and suggest how could you add missing features, make them more realistic and
interesting".

Status: in progress since 2026-12-22. The review is done; its five faults (F1 to F5) are fixed on
`claude/youthful-wing-08fd19`, not merged. The owner picks what is built next.

## Documents

- [MODEL_TEXTURE_REVIEW.md](MODEL_TEXTURE_REVIEW.md): the method, the faults, the suggestions by cost, what to leave alone.

The figures are scratch, in this worktree's `tmp/model-review/` (`model-review.html`; scripts `mock.py`, `zoom.py`,
`blockjson.py`, `page.py`; `faults.py` and `sheet.py` for the fixes, sheets in `faults/`).

## Code areas

`science/equipment` (`SteamTurbineDesign`, `ProcessUnit.towerFan`, `ChimneyDesign`, `Mesh.Material`, the mask sets of
`EquipmentServices` and `InstrumentWiring`), `client/model` (`ReflectionClass`, `EquipmentShellModel`),
`equipment_shell.json`, `tools/pbr-textures`, `tools/cooling-towers/relief`, `tools/still-sprites`.

## History

- 2026-12-22: every drawing scene exported at `0e44254e8`, 91 rendered with sprites, nine block models, all sprites on
  contact sheets; before and after figures of the finish suggestions on the unchanged meshes. No test run (documents only).
- 2026-12-22: the five faults fixed (owner: "Fix the five faults"); what changed and its counts are in the review, section
  "Built". 776 test classes picked by `affected.mjs select` pass on the final code (`test` 712, `holdGates` 15,
  `equipmentGates` 49). A first run stopped at the layout record: steam turbine layout revision 6.

## Open items

- Not seen in a client. The fixes are judged on software renders with the game's sprites.
- The GameTests are due before the merge (`select` says so); not run.
- The brick chimney's constructor hint changed in `en_us.json` ("brick or concrete" is now "brick"): the other languages
  follow in the translation commit.
- The owner's picks. Older open looks it repeats: jacketed lines and the column jacket (2026-12-10), R2 and R5
  (`2026-12-01-equipment-visual-refinements`).
