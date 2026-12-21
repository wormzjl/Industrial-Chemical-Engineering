# Stream template names: review

Batch [README.md](README.md). Branch `claude/sharp-thompson-41a785`, from main `009e3d633` (0.43.4).

## Expected, found, fix

- Expected: every template a feed or a generator lists reads in the player's language.
- Found: the library's mixtures did (`translation_key`); the catalog's own fluids (`FluidPresetCatalog.resolve`: the
  eight `fluid_*.json` presets and the demo slurry) were listed by their data `label`, English in every language.
- Fix: `ColumnTemplates.name(FluidPresetCatalog.Preset)` names them by `gui.icheme.fluid_preset.<id>`, the label where a
  language has no line. The key is derived on the client from the preset id: no material record, saved format, packet
  or protocol number changes. The generator's list takes both kinds of names from `ColumnTemplates.name` (its own copy
  of the library rule removed).

## Commits

- `6d294d691`: code, English lines, `ColumnTemplatesTest.theCatalogsStreamTemplatesAreLocalized`.
- `c74e8f081`: translation commit (zh_cn, fr_fr, es_es, ja_jp; `check.js` OK on all four, `stale-translations.js`
  lists none of the new keys).
- Documents and merge preparation.

## Merge checklist

- Code guide: `client-equipment-screens.md` (the `ColumnTemplates` row, a "Template names" contract, snapshot
  `6d294d691`).
- Tutorial: no change (the guide names no template).
- Tooling: none made; nothing to remove.
- Tests: `affected.mjs select --since 009e3d633` picks 427 of 811 `test` classes, 20 `equipmentGates`, 4 `holdGates`
  (the lang files are read widely), run with `tmp/preset-names/picks.txt`; the left-out
  `ColumnTemplatesTest.aStreamTemplateKeepsItsConditions`, whose call changed, run by name. All passed: `test` 427 classes (2681
  tests), `holdGates` 4 (51), `equipmentGates` 20 (234), the left-out class 6 of 6; no failure or skip.
- Final lane: not run (a fix-only patch whose selected classes pass, as 0.40.1 and 0.43.4).
- Version: 0.43.5 (patch: a fix).
