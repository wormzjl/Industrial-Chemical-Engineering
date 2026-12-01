# Vertical pipe rack: review

Batch `2026-12-01-equipment-visual-refinements`, branch `claude/vertical-rack-8b76d5`, sub-thread of the batch. Plan: [VERTICAL_RACK_PLAN.md](VERTICAL_RACK_PLAN.md) with the owner's answers of 2026-12-01 (L1, S2, guides every third block, the same item with a placement preview, J-a).

Class: equipment (new rack form, a saved enum value appended). No physics change: racks carry pipes.

## Summary

- **Expected.** A riser tower carries lines straight up: four legs, a guide frame every few metres, the weight on lugs at the base. Lines pass from a horizontal rack into it and out again by turning up or down at mid-block. The laying tool routes up it. The rack item places one when the player looks steeply, or onto a tower, and shows a preview before the click.
- **What the code did.** Racks were horizontal only. A horizontal cell took one riser and one drop. Nothing showed what a placement would give.
- **What changed.**
  - `RackGeometry` gains the shape `VERTICAL` (6): the tier on end.
    - `Rack.world`, `canonical`, `top`, `bottom` and `local` map one canonical frame onto both forms.
    - `tierHeight` puts every tower line at mid-depth, where the horizontal risers and drops are.
    - A tower takes tier lanes at the tier level only.
  - `levels` / `turns`: risers share their level with other risers, and drops with drops; so up to four lines turn up out of one horizontal cell.
  - `aim` works in the run's plane.
  - `steel` / `towerSteel` set a guide frame every third block face in world height, whole frames at the tower's ends, pedestals on the ground, and joins along the row. `TOWER` (512) puts posts under a tower.
  - `Framing.tower` draws four H legs, guide frames, stops, base lugs and side braces.
  - `placed(around, look, steep, sneaking)` gives the one-item rule: a tower when the look is steeper than 60 degrees, or (not sneaking) on or under a tower.
  - `preview` returns the ghost's polygons.
  - `PipeRoute.Estimate` makes run boxes along each rack's run axis (`runAxis`).
  - `PipeRackBlock` has `Shape.VERTICAL` and places by the player's pitch. `PipeRackBlockEntity` counts along the run's axis and tries vertical frames. `WorldTopologyLedger.RackShape.VERTICAL` is appended by name. `RegistryRealignment` tries vertical frames for cables.
  - New client `RackPlacementPreview` draws the placement preview.
- **Saves.**
  - `RackShape.VERTICAL` is appended in fluid facts schema 37, with no new number (owner, 2026-12-01). The corpus image `compat/fluid/schema-37/` was written again with a tower lane and its frame: `builds` gains `139:NORTH/VERTICAL`, registrations 66 to 67, lanes 1 to 2, laid 3 to 4; every total else unchanged. `FORMATS.md` rows updated.
  - The rack lane copy `rack-3` and the wire protocols are unchanged.
- **Results that move.** None. No horizontal rack result moved: the horizontal tests pass unchanged (section 3). `levels` only admits more lanes, so every saved lane stays valid.

## 1. The build against the plan

| Plan | Built | Note |
|---|---|---|
| 3.1 L1, row at mid-depth | `tierHeight` 16 | Risers and drops meet at every position and width, both facings (test). |
| 3.2 Options and exits | `takes` tier/TIER only; straight, front or back at mid-height, flat out of a side past no lane | Crossings and in-front/behind lanes refused. |
| 3.2 Shared risers | `turns`; a crossing or an over/under arm still refused beside a riser | |
| 3.3 S2 steel | Legs, guide frames (2/32 shared, 3.5/32 whole), stops, base lugs, side braces | **Deviations from the plan:** end frames are 3.5/32 deep, not 4/32, so that the largest line (0.734 m) leaving at mid-height keeps the 1/64 m clearance. The bottom frame lies at grade between the pedestals. Stops and lugs stand only on lines running straight through a cell: a 28" line turning out at mid-height bends to 2.3/32 of its centre of curvature, at the top frame's corner, where a stop stood (the clearance test found it). A tower's lines carry no spool flanges (the stops stand there). |
| 3.3 Guides every third block, whole at ends | `towerSteel` | Test. |
| 3.4 Placing (owner D4) | `placed(..., steep, ...)`, `STEEP` 60, `PipeRackBlock.steep(player)` | Building block by block: a steep look starts the tower, level looks continue it (test). |
| 3.4 Preview | `RackGeometry.preview`, `RackPlacementPreview` | Client only, no packet, computes no process state (engine schedule rules). |
| 3.5 J-a | The horizontal mid-block turn; `turns` | Route test: a pump line rises through a tower into a run's drop. |
| 4 Route | `runAxis` in `Estimate`; costs unchanged | A 31-cell tower climbed within 4 expansions per block (test). |
| 5 Saves | `RackShape.VERTICAL`, `Shape.VERTICAL`, corpus image, FORMATS | |

## 2. Renders

From `tools/pipe-laying-renders` (scenes `tower` and `preview`, added to the tool), scratch in `tmp/vertical-rack/renders/` of this worktree:

- `tower-iso.png`, `tower-iso2.png`, `tower-front.png`, `tower-low.png`:
  - a run on the ground whose four lines turn up into a four-block tower;
  - one line turns out of the tower's front at y 3;
  - three lines rise into a run on the tower.
  - Clash check (`-Dclash=true`): 0 pipe samples inside steel of 960 459, 273 members (the closest approach, 0.00/32 m, is a line resting on a horizontal beam, as designed); the horizontal `exits` scene stays at 0 of 628 802.
- `preview-iso.png`, `preview-iso2.png`: the placement preview at the game's alpha:
  - a level look on the ground (a horizontal rack);
  - a steep look (a tower);
  - the next block on a built tower;
  - a refused cell in red.
  - Frame in ghost blue, the row's bars paler, position 0 and the facing's arrow amber.

Not checked in a client (no in-game check unless the owner asks): the live chunk model, collision and the preview's look over real terrain and shaders.

## 3. Tests

- Compile: `testClasses compileFluidGameTestJava`, 4 workers: passed.
- Selection: `node tools/merge-lane/affected.mjs select --since 569e0c808`. It picked `test` 248 classes, `holdGates` 4 and `equipmentGates` 21; `RackGeometry` and `WorldTopologyLedger` are loaded widely. Changes to it:
  - left out `LanguageFilesTest` and `UnitTextTest` (translation rule; no text changed anyway);
  - put back the left-out methods of the edited or regenerated tests: `PipeRackGeometryTest.everyLaneStaysInItsBlockAndClearOfTheSteel` and `.everyFlangeStandsClearOfTheSteel` (extended to towers), `PipeRouteTest.everyAimedRouteAlongARunIsOneTheServerLays` (`aim` refactored), and `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals` (image written again).
- Corpus image: the old `schema-37/` was set aside and the corpus test run alone. It wrote the new image under `build/compat/` and failed by design, as when batch 2026-11-26-desalter-unit wrote it again. The image was copied into the corpus.
- Run 1 (`-PlaneTests`, `record.init.gradle`, 4 workers):
  - `test`: 247 classes, 1681 tests, 0 failed;
  - `holdGates`: 4 classes (8 with nested), 78 tests, 0 failed;
  - `equipmentGates`: 20 classes, 246 tests, 1 failed: `PipeRackGeometryTest.everyLaneStaysInItsBlockAndClearOfTheSteel`. A 28" lane in a tower, from the top out of the front, met the top frame's front guide stop. The stop's corner was 11.69/32 from the bend's centre line; the line's radius is 11.74/32.
- Fix: guide stops and base lugs stand only on lines running straight through a cell.
- Run 2: `PipeRackGeometryTest` 34 of 34 and `PipeRouteTest` 26 of 26 passed.
  - Why only those two: the fix changes only `Framing.tower`'s lane loop. Only tests that draw a vertical rack's steel reach it, and these are those classes. `FluidFactsCompatTest` builds a vertical frame's points only.
- Rule breach: the corpus generator run (7 s) started while two other Gradle runs were on the machine. The count read 2 and the run did not wait.
- Not run: GameTests, the final lane, a campaign (not asked for); `LanguageFilesTest` and `UnitTextTest`.

## 4. Open

- An older build refuses a world that holds a tower (an unknown shape name reads as damaged facts).
- An elevated horizontal rack (a run on a tower) draws pedestals under its cells that stand on nothing, as any horizontal rack in the air does today. This is existing behaviour, not changed here.
- No GameTest for laying up a tower (the fluid GameTests run in the final lane).
