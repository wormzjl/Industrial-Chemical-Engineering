# Tooling cleanup review

Batch `2026-11-16-solute-reaction-system`, merge preparation, 2026-11-22. Branch `claude/solute-cleanup-94baf0`, from the batch tip `ecdd447c6`. Rules: the `merge-prep` skill (Tooling cleanup, Before the merge commit) and `rules/documentation.md` (tool folders).

## Summary

- `src/main`: one class leaves for `src/test` (`Stirred`), and two links that only it or a test used go with it (`Reactor.gasMoles`, `LightCrackingPlan.concentrationConstant`). `ReactionEquilibrium` stays: the game reaches it, and `main-reach.pl` listed it only because two classes have the same name (read). The script is fixed: it now keys classes by path (8 classes listed at the tip before, 7 after). The other six classes the script lists belong to `main`, and loaders the script cannot see reach them. They stay.
- The batch diff has no probes, prints, rigs, switches or Gradle properties in `src/main`, `build.gradle` or `tools/development.gradle`. The batch only removed code from the two Gradle files (the Holland benchmark task and a task left with no class).
- Tool folders: eight `tools/INDEX.md` rows now name the batch. Three READMEs get history lines (equipment-drawings, agent-guard, merge-lane). One script from a planning folder in `tmp/` joins `tools/cracking-law/` (`plug.mjs`, the source of `BottomSiteTest`'s numbers).
- `tmp/` scripts that the batch documents name: 37. One is kept (above), 34 are one-offs whose results are in the documents, and 2 Java fixtures no longer exist (see the table).
- Data notices: the mod keeps each source and licence in the record's own `source` or `provenance`. No central notices file exists. Two gaps, where the ECCC licence was not named, are closed on the main thread's word (`b4f0e1ce4`): text only, no number or revision changed.
- `git ls-files -i -c --exclude-standard`: empty.
- Tests: the compile, then 76 `test` classes and 1 `equipmentGates` class from `affected.mjs select --since ecdd447c6`, once: 536 tests, all passed. The gametest step was left to the final lane.

## What moved

| Old path | New path | Commit | Why |
|---|---|---|---|
| `src/main/java/com/wormzjl/icheme/science/combustion/Stirred.java` | `src/test/java/com/wormzjl/icheme/science/combustion/Stirred.java` (same package) | `e93e91394` | No class in `src/main` names it. Only `StirredTest`, `BurnerTest`, `MechanismTest` and `StiffMarchTest` call it (read). |
| `Reactor.gasMoles(double[])` (`src/main/.../combustion/Reactor.java`) | `Stirred.gasMoles(Reactor, double[])`, private (test side) | `e93e91394` | `Stirred` was its only caller (read). The test-side copy reads the package-private fields `inert` and `species` and does the same sum. |
| `LightCrackingPlan.concentrationConstant(int, double)` (`src/main/.../solute/LightCrackingPlan.java`) | `LightCrackingTest.concentrationConstant(int, double)`, private | `e93e91394` | `LightCrackingTest.theLongTimeLimitIsTheModsEquilibrium` was its only caller (read). The copy takes the step's coefficients from `MECHANISM.steps().get(j).coefficients()`, the same array the plan held, and does the same arithmetic. |

The code moved to `src/test`, not to `tools/`, so no re-attach patch is needed. No data was read only by the moved class: `Stirred` takes its `Mechanism` from the caller.

Kept, with the reason:

- `science/material/ReactionEquilibrium.java`: the game reaches it through `FluidThermodynamics` → `LightCrackingPlan.of` → `combustion.Mechanism.rates` → `Mechanism.lnK` → `ReactionEquilibrium.lnK`, on every reversible step (read). `main-reach.pl` keys classes by their simple name. `src/main` has six names that two classes share (`ColumnUnit`, `JsonFields`, `Limit`, `Mechanism`, `Port`, `Reading`), so the references of `combustion/Mechanism` are lost under `integrity/Mechanism` (read in the script). A scratch variant keyed by the qualified path (`tmp/main-reach-fq/main-reach-fq.pl`) lists 4 classes: the two JEI classes, `ConversionLines` and `Stirred` (measured, before the move). A grep found importers or same-package users for each of the twelve classes that share a name.
- `StiffMarch.march(..., Predicate<double[]> stop)`: `Plug` and `CrackingPlug` pass `null`, and only `Stirred` passes a stop. The test-side `Stirred` still needs the parameter, and it is a general option of the integrator, so it stays.
- `DhBridge`, `DhGroups`, `IrisBridge`, `FluidConversionCategory`, `IChemEJeiPlugin`, `ConversionLines`: these are `main`'s. Loaders reach them by reflection or by a mod's plugin annotation, which the script cannot see.

### `main-reach.pl` fixed (main thread's word, 2026-11-22)

The script now keys classes by path. A simple name that two classes share resolves, in a file, to the class it imports by name, else the one of its own package, else those of its `*` imports, else every class of that name. A cut takes a simple name (every class of that name) or a path (that one class). `tools/merge-lane/README.md` has the entry and a history line.

| Run | Classes | Reachable | Unreachable | Listed |
|---|---|---|---|---|
| Old script, batch tip `ecdd447c6` | 1214 | 1206 | 8 | `DhBridge`, `DhGroups`, `IrisBridge`, `FluidConversionCategory`, `IChemEJeiPlugin`, `Stirred`, `ConversionLines`, `ReactionEquilibrium` |
| Fixed script, batch tip `ecdd447c6` | 1220 | 1213 | 7 | the same without `ReactionEquilibrium` |
| Fixed script, this branch (after the move) | 1219 | 1213 | 6 | the same without `Stirred` |

The old script counted 6 classes fewer: of each shared name it kept one class and dropped the other entirely. The fixed run at the tip (measured) is from a copy of `ecdd447c6`'s sources in `tmp/main-reach-fq/`, deleted afterwards. The qualified-path variant that over-approximates (`tmp/main-reach-fq/main-reach-fq.pl`, every class of a name) also hid `DhBridge`, `DhGroups` and `IrisBridge`. The import resolution is what keeps those three listed.

## Tool folders

| Folder | `tools/INDEX.md` row | README |
|---|---|---|
| `agent-guard/` | batch added | history line added (`bc695e6f0`: `-PlaneTests` counts only with `record.init.gradle`) |
| `compound-import/` | batch added | already true (`selection-hcl.json`, the calibration points' source) |
| `cracking-law/` | true | `plug.mjs` added: how to run, entry point, history |
| `crude-grades/` | batch added, status "content profile r3 2026-11-22" | already true (`content-profile.mjs` r1 to r3 with `holdup_weight`, `grades.mjs` r2 and r3, the Mooney factor) |
| `equipment-drawings/` | batch added; `2026-11-21-gas-turbine-model` moved from the status cell to the batch cell (a `main` defect) | history line added (the desalter at three sizes, `7324cc92c`) |
| `fouling-corrosion/` | true | already true (`cut-forms.mjs` replaces `fit-cuts.mjs`, `corrosion-form-r2`, the sheet fit) |
| `heat-gui-renders/` | batch added | already true (the contents, desalter and simulator renders) |
| `heating-values/` | batch added | already true (hydrogen chloride) |
| `holdout-paper-check/` | true | true |
| `machine-sounds/` | true | true (`transformer_candidates.py`) |
| `merge-lane/` | batch added, status "Coking campaign 2026-11-18; main-reach.pl by path 2026-11-22" | history lines added (the `left-out.txt` changes of WPH-1 and WPL-1, `campaign-coking` and its seeds; the `main-reach.pl` fix); the `main-reach.pl` entry describes the resolution |
| `thermo-glenn/` | true | true |
| `unified-thermo-port-forms/` | batch added, status "Hot and coking hold fuzz 2026-11-18" | already true (WPC-1, WPV-1, WPC-2, WPT-1) |
| `tutorial-recordings/`, `tutorial-renders/` | the rows do not name the batch | not changed: the `solute-tutorial` thread owns these folders |
| `hold-fuzz-bundled` | is `unified-thermo-port-forms/hold-fuzz-bundled/`, covered by that row | |

`tools/development.gradle`: the batch removed `v3MainOptimizationProbe`, a task whose class `V3MainOptimizationProbe` no longer exists on `main` either (read). That was a dead task; nothing moves.

The Holland benchmark (WPH-1, `4f9aa7724`) and the two restricted holdout tables (WPL-1, `50c7cf354`) left the tracked tree on the owner's word. They are deleted, not moved to tools, so no tool folder holds them.

## Scripts in `tmp/` that the batch documents name

All are in the main thread's worktree `fouling-corrosion-layout-b-60d7e3/tmp/`. None is over 1 MB, and none holds values from the downloaded assay sheets (`tmp/kearl-assay/` and `tmp/tag-spread/assays/` are named folders, not copied).

| Script | Named in | Decision |
|---|---|---|
| `tmp/cracking-plug/plug.mjs` | README (T3), `BottomSiteTest` comment | **Kept**: copied unchanged to `tools/cracking-law/plug.mjs` (`507f7813c`). It reads the records, and `BottomSiteTest` holds its numbers (0.334287 % cracked, 1.471266 kJ/kg). A run on the current records prints 0.334 % and 1.47 kJ/kg (measured). The test's comment now names the new path. |
| `tmp/cracking-law/law.mjs` | README (T1 planning) | One-off: its successor is `tools/cracking-law/law.mjs`, and that README's history already names it. |
| `tmp/nist-refs/compare.mjs` | README (WPN-2) | One-off: its successor is `tools/holdout-paper-check/compare.mjs`. |
| `tmp/nist-refs/gerg-eq12.mjs` | README | One-off check (no value moves). |
| `tmp/hcl-check/pr78.mjs`, `pr78-water.mjs`, `pr78-strip.mjs`, `speciation.mjs`, `column-top.mjs`, `parts.mjs` | README, `REACTION_MODELS_REVIEW.md` | One-offs: answers to the owner's questions and planning numbers, with the results in the documents. |
| `tmp/laws-audit/audit.mjs` and 21 more (`acid-side`, `combustion-fuels`, `-gasifier`, `-module`, `-real`, `-uniform`, `decoke`, `decoke-co`, `-kinetic`, `-term`, `equilibrium-from-records`, `luo-blend`, `-mooney`, `-reference`, `-residual-fuels`, `-storm`, `-subsets`, `salt-passage`, `salt-vessel`, `solute-viscosity`, `speciation`) | README, `LAWS_AUDIT_REVIEW.md`, `COMBUSTION_PLAN.md`, `DECOKING_PLAN.md` | One-offs: "run before the brief" checks of the laws. The numbers are in the documents, and the shipped constants are in the records with their sources. Some hold values typed from papers that the owner fetched, which is one more reason not to track them. |
| `tmp/reaction-models/laws-check.mjs` | README | One-off: the tables of plan revision 4. |
| `tmp/merge-main/resolve.mjs` | README | One-off: a merge's conflict resolution. |
| `tmp/solute-build/readme-append.mjs` | `HANDOFF.md` | A workflow helper of the main thread, not a measurement. It stays in `tmp/`. |
| `tmp/wp9-sheets/index-row.mjs`, `tmp/wp6-drawings/index-row.mjs` | (the folders are named) | One-offs: helpers for index rows. |
| `tmp/wpp1/seed77/Seed77CapTest.java`, `tmp/wpd1/seed77-r2/Seed77HoldFixtureTest.java` | `COKING_CLOSURE_REVIEW.md` ("not committed") | **Missing**: no longer in any worktree's `tmp/` (read; the sub-thread worktrees were cleaned). The review keeps its sentence, which already says the fixtures were not committed. |

## Third-party data notices

The mod has no central notices file for bundled data. `src/main/resources/META-INF/licenses/` holds only the EJML library licence, and `src/main/resources/assets/icheme/tutorial/PHOTO_CREDITS.md` covers photos. The pattern is per record: each record's `source` (or an assay's `provenance`) names the origin and its terms, for example ChemSep "Artistic License 2.0" and ECCC "Open Government Licence - Canada" in `methods/crude_pr78.json`. `MATERIALS.md` repeats the ECCC licence for the viscosity factor.

What the batch added, checked:

| Data | Where | Notice |
|---|---|---|
| NASA Glenn nine-coefficient thermochemistry (18 records) | `properties/*.json` thermochemistry `source` | Present: McBride, Zehe and Gordon, NASA/TP-2002-211556, "a United States government work, redistributable", the CEA page. |
| Hydrogen chloride (ChemSep 1904) | `properties/chemsep_hydrogen_chloride.json` | Present: ChemSep v8.3, Artistic License 2.0. |
| Constants from named papers (Wiehe, Ebert and Panchal, Gary and Handwerk, Luo and Gu, Hinze, the reaction and solute records) | each record's `source` | Present: each record cites its paper. These are constants and forms, not tables. |
| IAPWS water constants and Brock and Bird (1955), via `content-profile.mjs` | `properties/crude_pc01..12.json` `content.source` | Present: "IAPWS 2008", "IAPWS 2014", "Brock and Bird (1955)". |
| ECCC Alaska North Slope [2015] (2713.1) resins and asphaltenes, the base of the default profile | `properties/crude_pc01..12.json` `content.source` | **Closed** (`b4f0e1ce4`): the source cites the oil with the database (2021-01-22) and "Open Government Licence - Canada", worded as `crude_pr78.json` words it. |
| ECCC resins and asphaltenes of the oils in `grades.mjs`'s `CONTENT`, the four assays' `content.targets` | `assays/*.json` | **Closed** (`b4f0e1ce4`): each assay's `advisory_evidence` gains `CONTENT_SOURCE` with the ECCC oil of its resins and asphaltenes (Bakken 1969.1, Alaska North Slope [2015] 2713.1, Western Canadian Select 2709.1, Cold Lake Blend Winter [2015] 2712), the database, the licence, and the acid number and chloride as the batch's own values. Each line is 231 to 252 characters, under the catalog's 256-character bound for evidence. |

How they were closed (main thread's word, 2026-11-22). Both texts come from generators, so the generators changed:

- `tools/crude-grades/content-profile.mjs`: the new source text. `--write` refused a block of the same revision that differed in anything, so it now replaces in place a block that differs only in its `source` (a source text is no value) and still refuses any other difference. It wrote the 12 `crude_pcNN.json` files: 12 lines changed, each one the `content` block's `source` line; `revision` stays `content-profile-r3`, and no numeric line changed (measured: `git diff -U0` holds only the `source` lines).
- `tools/crude-grades/grades.mjs`: the evidence line `CONTENT_SOURCE` from a new per-grade map, `CONTENT_OIL`. Before the change, its output (`CRUDE_GRADES_OUT=tmp/tooling-cleanup/grades-before`) matched the 4 bundled assays byte for byte. After it, each assay differs by that one added line, and `grades.json` is identical (measured). The new output was copied in; the revision stays `generated-r3`, and amounts and targets are unchanged.
- Tests: `affected.mjs select --since b4f0e1ce4~1..b4f0e1ce4` picks 606 of 650 `test` classes, 88 `columnGates`, 9 `holdGates` and 7 `equipmentGates`, because every test loads the catalog that reads these files. Narrowed to the classes that pin the text or read these records raw or by identity: `MaterialPresetsTest` (the assays' evidence lines), `MaterialSoluteTest` (the content blocks and the tags' sources), `MaterialCorrosionTest` (reads the cut records), `MaterialCatalogTest` (the catalog's parse and identity) and `V3NeuralRegistryTest` (`columnGates`: binding by record identity). All passed, 49 tests, 0 failures (measured). No other test reads a content block's `source` or an assay's evidence (read). The final lane covers the rest, the gametest and the campaign.

## What ran

- `./gradlew --offline --max-workers 4 compileJava compileTestJava testClasses compileFluidGameTestJava`: passed (measured).
- `node tools/merge-lane/affected.mjs select --since ecdd447c6`: `test` 76/650, `equipmentGates` 1/36 (`EquipmentPipeReflectionTest`), `holdGates`, `columnGates` and the regression none. It marked the gametest step due because `Reactor.java` changed. The campaign step was skipped.
- `./gradlew --offline --max-workers 4 --init-script tools/merge-lane/record.init.gradle -PlaneTests=tmp/tooling-cleanup/picks.txt test equipmentGates`: passed, 77 classes, 536 tests, 0 failures, 0 skipped (measured, `build/test-results/`). These include `StirredTest`, `BurnerTest`, `MechanismTest`, `StiffMarchTest`, `LightCrackingTest` and `EquipmentPipeReflectionTest`. The `main-reach.pl` fix (`b55488e9f`) is in `tools/` and needs no test run.
- Not run: the gametest step. The `Reactor.java` change removes a method that no `src/main` code calls, and the final lane runs the gametests once on the final code. `LanguageFilesTest` and `UnitTextTest` were not selected and not run.
- `node tools/cracking-law/plug.mjs src/main/resources/data/icheme/materials`: prints the bottom's 0.334 % and 1.47 kJ/kg (measured).

## Changelog line (for the main thread)

- Tooling cleanup: the stirred-zone model `Stirred`, which the game never reaches, leaves `src/main` for the tests, with `Reactor.gasMoles` and `LightCrackingPlan.concentrationConstant`, which only tests called; the coil and bottom plug script joins `tools/cracking-law/`.
