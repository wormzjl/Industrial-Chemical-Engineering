# 2026-12-12 stream template names in the player's language

The owner: "stream templates should be localized".

Status: in progress since 2026-12-12 on `claude/sharp-thompson-41a785` (code and translation commits made; selected
tests running).

## What was wrong

The simulator's Stream templates dialog (a feed's Templates) and the generator's template list name two kinds of
mixtures:

- the library's mixtures (`assets/icheme/mixturepreset/`, and the player's own): already named through their
  `translation_key`;
- the catalog's own fluids (`data/icheme/materials/presets/fluid_*.json`: Water, Nitrogen, Light, Medium and Heavy crude,
  Oil sand dilbit, Carbon dioxide, Ethanol, and the demo slurry built in `FluidPresetCatalog.resolve`): named by their
  data `label`, in English, in every language.

## The fix

- `ColumnTemplates.name(FluidPresetCatalog.Preset)`: the line of `gui.icheme.fluid_preset.<id>` (`icheme:` dropped, any
  other namespace kept ahead of the path as `<namespace>.<path>`), the data label where the language has no line (a
  data pack's own preset). The key comes from the preset id on the client, so no material record, saved format or
  packet changes.
- Both lists use it; the generator's list also takes the library names from `ColumnTemplates.name`, so one helper names
  every template.
- Nine English lines and their zh_cn, fr_fr, es_es and ja_jp translations (translation commit). The demo slurry reads
  "10 % solids", with the space, as the other lines.
- `ColumnTemplatesTest.theCatalogsStreamTemplatesAreLocalized`: catalog rows take the names function, and every
  catalog preset of the bundled catalog, the demo slurry too, has its English line.

## History

- 2026-12-12: code `6d294d691`, translation commit `c74e8f081`, documents (this commit). Selected tests: run by a
  sub-thread from `tmp/preset-names/select.txt` (427 of 811 `test` classes, 20 `equipmentGates`, 4 `holdGates`: the
  lang file is read widely).

## Code areas

- `client/gui/screens/inventory/ColumnTemplates` (`streams`, `name`, `key`), `FluidDeviceScreen.mixtureChoices`.
- `assets/icheme/lang/*.json`: `gui.icheme.fluid_preset.*`.

## Open items

- Not seen in a client.
- Not merged; no CHANGELOG entry or version yet (owner's call).
