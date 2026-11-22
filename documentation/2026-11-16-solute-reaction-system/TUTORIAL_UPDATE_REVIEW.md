# Tutorial update for the solute and reaction system

Merge preparation, the tutorial step of the `merge-prep` skill. Branch `claude/solute-tutorial-f5de74`, from the batch tip `ecdd447c6`. The facts here come from the code and `en_us.json` at that tip, not from the plans.

## Summary

- The batch added two tutorial items earlier: the step `crude/contents` with the card `contents` (WP9 P6), and the desalter's equipment page `equipment_desalter` with its film `page_desalter` (WP6).
- After the unit change (`TagUnits`), the card shows each tag in its page unit, salt as 150.0 mg/kg. No tutorial line names PTB, an imperial unit or a Contents tab. No line puts salt on the heaviest cut.
- Missing before this update:
  - no guide step opened the desalter's page;
  - no glossary term for the batch's new words;
  - no step named the column's Integrity readings (sour water pH, coking, coke fines);
  - three tour lines did not name what the screens now show.
- Changed: two new steps, seven glossary terms, two step sentences, one card line and three tour lines. Each is listed below.
- Form: the desalter is a step in the existing Crude unit chapter, not a chapter of its own. This is the smaller form, and the owner can still ask for a chapter. It opens the existing page and film, and it adds no new mechanism.
- The Integrity step (`unit/wear`) is in the Crude unit chapter, not the Start-up chapter. `GuideCoverageTest.theStartUpChapterAsksForEverySupplyBeforeOn` holds `start/products` as the second-last step, and this update changes no test.
- Tutorial screens or numbers found wrong: none. A fault outside the tutorial is listed under "Left".

## The list: screens, keys, numbers and terms the batch changed

| Item the player meets | Where | Tutorial before | Now |
|---|---|---|---|
| Contents under every composition (vessel, nozzles, pipes, generators, column products, simulator doors and Results) | `ContentsTable`, `CONTENTS_DISPLAY_REVIEW.md` | card `contents` and step `crude/contents`; no term; tours did not say | term **contents** on `crude/contents`; tour `fluid_device.vessel.3` names the contents under the phase |
| A cut's own contents on its row's hover; Copy with the contents; exact paste | same | not named | covered by the term's "Screens list them under the composition"; no step (a hover detail) |
| Salt in mg of sodium chloride per kg (was PTB in plans) | `TagUnits.SALT` | card row: 150.0 mg/kg (true) | term **salt** gives the unit in words |
| Hydrolysable chloride, mg/kg as Cl | `TagUnits.HYDROLYSABLE` | card row and line (true) | term **hydrolysable chloride** |
| Sulfur, asphaltenes, resins (wt%); nickel, vanadium (mg/kg) | card rows | card rows (true); metals line said "the heaviest cut" | metals line: "the heaviest cuts" (the metals spread over the cuts above 550 °C, `TAG_SPREAD_REVIEW.md`) |
| Acid number, mg KOH/g | `TagUnits.ACID`; Materials rating per stream (`SheetMetallurgy`) | not named | term **acid number** on `simulator/materials` |
| Coke fines, mg/kg; they become solid coke in a vessel | `coke_fines` record, `SoluteExchange` | not named | term **coke fines** on new step `unit/wear` |
| Electric desalter: Desalting group (Wash water, Salt in, Salt out, Removed) | `DeviceColumn.desalting`, vessel Overview tour | page and film, no step | new step **`unit/desalter`** opens its page; term **wash water**; tour `fluid_device.vessel.5` names the desalter's salt in and out |
| Desalter's simulator unit and door | `DesalterDoor` | not named | no step (the simulator chapter follows the small unit, which has no desalter) |
| Column Integrity readout: Fouling, Corrosion, Reactions (sour water pH, sump residence, conversions) | `OperationReadouts` INTEGRITY | tour stop said Fouling and Corrosion | tour `assembly.operation.5` adds Reactions; new step `unit/wear`; term **sour water pH** |
| Simulator Reactions group on a heater and a column | `ReactionRows` | not named | no step (the small unit's run shows it; the terms cover the words) |
| Simulator crude page: contents entries, targets, pasted contents | `UnitDoors`, `door.crude.*` | not named | no step: a step needs an owner choice of where it goes in the simulator chapter |
| Road card: "First the salt and water are washed out of the crude." | card `road` | true | unchanged |
| Barrel card: "Unwanted guests: sulfur (%s by mass), salt and water." | card `barrel` | true | unchanged |
| Desalter page lines (serves, needs, place) and film caption | `en_us.json` | true (design point 120 °C, 5 % wash water: the page names no number) | unchanged |

## What each new or changed text says

Steps:
- `crude/contents`: "A crude carries {contents} besides its cuts, such as {salt} and {hydrolysable chloride}. Open the card and press every row to see where each bites."
- `simulator/materials`: "The Materials tab rates each part's metal for what flows in it, sulfur and {acid number} included. Auto takes the cheapest metal that stays green."
- `unit/desalter` (new, page `equipment_desalter`, after `unit/tower`): "A full unit washes the salt out of the crude with {wash water} in a desalter, before the furnace. Read its page to its end." Advancement "Salt out".
- `unit/wear` (new, read, after `unit/desalter`): "On a running column, Integrity on the Operation tab shows its {sour water pH} and its hot sump's coking; {coke fines} leave with the bottoms." Advancement "Wear and tear".

Glossary (term: definition):
- contents: what a stream carries besides its compounds, such as salt, sulfur and metals, per kg of oil or water; screens list them under the composition.
- salt: stable chloride salts in crude, as mg of sodium chloride per kg of oil; a desalter washes most out, and what stays ends in the residue. The `salt` record is the stable salts (sodium chloride), `stranded: heaviest_cut`; `chloride_hydrolysis` uses only `hydrolysable_chloride`, so salt makes no hydrogen chloride in the mod.
- hydrolysable chloride: chloride bound in the oil; a desalter takes out less of it than of salt (`Desalting`: settling number 0.2 of the salt's; at the design point, 5 % wash water and 120 °C, 76.4 % against 92.8 %). Heated, it gives hydrogen chloride (`chloride_hydrolysis`, from 393 K), which eats a column's top.
- acid number: how acid an oil is, in mg of potassium hydroxide per g of oil; above about 0.5, its acids eat hot steel (`CorrosionLaw.ACID_ONSET = 0.5`, window 493 to 673 K; the screen's hint `contents_acid.hint` gives 0.5 too).
- wash water: fresh water mixed into crude ahead of a desalter, a few percent of the oil, to take up its salt; it settles out as brine.
- sour water pH: how acid the water that condenses at a column's top is; the lower the number, the faster it eats carbon steel.
- coke fines: small grains of coke made in hot heavy oil and carried along with it; in a vessel they settle out as solid coke.

Card and tours:
- `card.contents.metals`: "Never boils: rides the heaviest cuts into the residue."
- `tour.fluid_device.vessel.3`: "... where present, its contents under it, or use Copy ..."
- `tour.fluid_device.vessel.5`: "... corrosion, a desalter's salt in and out, and settings ..."
- `tour.assembly.operation.5`: "... from wall loss in Corrosion; Reactions shows the sour water pH and the sump's coking."

## Left

- No step for the simulator's crude page (contents entries, targets, paste) or its Reactions group. A step would need the owner's choice of where it goes, because the bundled small unit states no contents.
- No new tour stop for the Desalting group: the vessel tour's sentence names it. A stop (`group:device_group.desalting`) needs the gates' vessel sample to show that group.
- Recordings: none rewritten. `crude_contents.json` was written by `recordCrudeContents -Pwrite` at `ed057125b` and holds the card's numbers. Its open item (the T-101 bottom rate pinned at 1e-9 against a 1e-8 move per tear pass, `HANDOFF.md` section 10) is not part of the tutorial and is left to the main thread.
- No dev-client check. The renders are software renders (`tools/tutorial-renders`, mode `solute`); the film renders are in the film screen's one skin.

## Tests

Selected with `node tools/merge-lane/affected.mjs select --since ecdd447c6` after the guide commit `6e6d0943d`.

- The selection has 322 classes on `test`, 5 on `holdGates` and 8 on `equipmentGates`, because `en_us.json` is read by many tests. Only tutorial keys changed, so the run takes the selection's 34 tutorial and tour classes (`science.tutorial.*`, `client.gui.tutorial.*`, `AssemblyTourTest`, `DeviceTourTest`, `ScreenToursTest`, `SimulatorTourTest`).
- First run: 152 tests, 1 failure. `GuidePageTest.theMediaKeysAndTheTermStandWhereTheStepsAsk` pins the crude chapter's underlined terms; its expected list now has contents, salt and hydrolysable chloride.
- `GuidePageTest` alone after the edit: 8 of 8.
- Not run: `LanguageFilesTest` and `UnitTextTest` (they wait for the translation commit); the other selected classes (they read only non-tutorial keys); `SmallCrudeUnitTest` and `SmallUnitRecordingTest` (no recording changed).

Renders: `tmp/tutorial-update/renders/` in the branch's worktree (`solute-step-*.png`, `solute-card-contents-rows.png`, `solute-card-contents-sizes.png`, `solute-terms.png`, `solute-page-desalter.png`, `tour-assembly-operation.png`, `tour-fluid_device-vessel-solute.png` and `-dark`, `page_desalter-stop1.png`).

Corrections from the main thread's review: the definitions of salt and hydrolysable chloride restated from the records (above), and four lines' colon spacing restored. Still open for the main thread: the contents card's salt line ("Heat makes acid water at the sample column's top ... desalt it") gives salt the acid that only the hydrolysable chloride makes. Its numbers come from the sample column, whose acid comes from the hydrolysable chloride. Moving them to the hydrolysable chloride's line changes `Contents.line` and `ContentsCardTest`. Not changed here.
