# tutorial-renders

Software renders of the tutorial films (batch `2026-11-12-tutorial-system`, phase P0), so the owner reviews every
film stop on a sheet instead of in the game.

`TutorialRender.java` calls `Scene.at` at each stop of each film (`science/tutorial/films/Films`) and draws the frame
through the same `Projection` the game's `SceneView` uses, on the HMI glass of a 464 by 254 film screen
(`client/gui/tutorial/FilmLayout`, the light panel skin's well), at 3 px a GUI px, with the English caption under it.
Polygons are rasterised with a z-buffer, the mod's sprites (`models/block/equipment_shell.json`), the default paint tint
and the game's directional shade per vertex (no sheen). Back faces are culled as the chunk renderer culls them; a cut
actor is drawn two-sided, as the game's view draws it. Dots are depth-tested discs on a dark rim, in the kinds' fixed
colours (`Track.Kind`). The caption is set in a sans-serif font, not the game's: its wrap can differ, its words cannot.

## Run

From the worktree root, after `./gradlew compileJava`:

```
./gradlew --offline --init-script tools/tutorial-renders/render.init.gradle renderTutorial -PtutorialRenderOut=tmp/tutorial-renders
```

Options: `-PtutorialFilms=still_inside` (a comma list; default every film), `-PtutorialFrames=n` (passed as
`-Dframes=n`: n frames between stops). The init script adds a source set for the tool alone, compiled against the main
output; it changes no production or test source set and runs no test.

## Outputs

- `<film>-stop<n>.png`: stop n.
- `<film>-sheet.png`: every stop side by side.
- `<film>-frames.png` (with frames): one row a stop's way, its start to its stop.

Each image's footer line gives the film, the time and the stop.

## Guide, tours and cards (P1)

For the GUI refresh, the default `GuideRender` invocation draws both batch-still tours with the shared Overview components. Use `p5b` for the column Structure and Operation tours in both themes and sizes, and `p6` for equipment and dialog anchor coverage, including compact Readings. The current preview destination is `tmp/tutorial-gui/`.

`GuideRender.java` (default package, compiled with `tools/heat-gui-renders` against the main and test outputs; task
`renderTutorialGuide`, run after `renderTutorial`) draws the shipped `GuidePage` and `TourLayout` in the game's bitmap
font: `guide-<state>.png` (new, step-3-current, chapter-done; light and dark at 464 by 254), `guide-small.png` (320 by
240 window), `tour-guide.png`, `tour-fluid_device-still.png` (the still page built as GuiPrototypes builds it, with
its `?` key), `card-<name>.png` for every card (P2a: chain at 1, 5, 16, 40 carbons; barrel, medium at 0, 200 and
400 °C, light and heavy at 200 °C; products in each band; road unpressed and with one box of each mark; three_parts at
heat 0, 0.5, 1; each with a dark 320 by 240 frame), `guide-crude.png` (chapter 1 open). `FieldGuideIcon.java` writes the Field Guide's placeholder
texture: `java tools/tutorial-renders/FieldGuideIcon.java src/main/resources/assets/icheme/textures/item/field_guide.png`.

## The steam chapter (steam generation WP10)

`SteamRender.java` (`renderTutorialGuide -PtutorialGuideOnly=steam`): `steam-step-<step>.png` for each of the nine steps current, `steam-card-water.png` (0, 45 and 90 % boiled off) and `steam-card-blowdown.png` (500, 2000, 3000 and 5000 mg/kg), each in the four frames, and `steam-terms.png` (the eight terms' hovers).

## Equipment icons (P3)

`HydrotreatingRender.java` (`renderTutorialGuide -PtutorialGuideOnly=hydrotreating`): the chapter and the paged door (`hydrotreating-<theme>.png`), five of its steps, the `pore` card in service and after a burn at four hours (`hydrotreating-card-pore-<theme>.png`), four terms, and the Catalyst Shop's four tours (`CoverageRender.catalystShop`). `-PtutorialGuideOnly=boundary` draws the chapter on splitting a plant (`boundary-<theme>.png`), its steps, its card with the switch off and on (`boundary-card.png`) and its two terms. `-PtutorialGuideOnly=adsorption` draws the adsorption chapter the same way (`adsorption-<theme>.png`), four of its steps and its six terms (`adsorption-terms.png`).

`IconRender.java` (task `renderTutorialIcons`, same source set) bakes the icon of every equipment reference item:
each `EquipmentShape.Kind` at its native reference size (the constructor's default, as
`tools/equipment-drawings/EngineeringExport.java` builds it; a drum lying), its whole drawing
(`ShapeRasterizer.renderPreview`, the constructor ghost), one orthographic view from the south-east 30 degrees above the
horizon, the mod's sprites, default paints and the game's directional shade, 8 by 8 samples a pixel, cut out (a pixel
is the body's where half its samples are), a one-pixel dark rim, 64 by 64 px (owner, 2026-11-12: 32 px was too coarse), transparent background. A kind more than
3.5 times taller than wide shows its top 3.5 widths (flare stack, steel stack, brick chimney). The kettle is turned 90
degrees so it does not read as the exchanger.

```
./gradlew --offline --init-script tools/tutorial-renders/render.init.gradle renderTutorialIcons -PtutorialRenderOut=tmp/tutorial-renders
```

It writes `src/main/resources/assets/icheme/textures/item/equipment_<kind>.png` (committed) and
`<out>/p3/icons-sheet.png` (every kind at 4x and at 1x on a dark and a light slot, with its name). Options, as JVM
properties (`JAVA_TOOL_OPTIONS`): `-DiconPreview=true` (the sheet only, textures untouched), `-DiconSize=n`,
`-DiconCap=r`, `-DkettleTurn=deg`, `-DiconCase=none|plate|blueprint|brackets` (the case behind the body; blueprint is the
owner's choice and the default), `-DiconCases=true` (only `icons-cases.png`, the cases side by side in slots).

## Entry points

- `render.init.gradle`: tasks `renderTutorial` (`TutorialRender`), `renderTutorialGuide` (`GuideRender`, and with
  `-PtutorialGuideOnly=p5|p5b|p6|solute|control` `PageRender`, `StageBRender`, `CoverageRender`, `SoluteRender`, `ControlRender`), `renderTutorialIcons` (`IconRender`).
  The source set compiles this folder and `tools/heat-gui-renders` (less `FieldGuideIcon.java`) against the main and
  test outputs; the cards are `client/gui/tutorial/cards` since e6fe48dc8.
- `FieldGuideIcon.java`: a single-file program (`java tools/tutorial-renders/FieldGuideIcon.java <png>`).
- `film-command/`: the detached `/icheme-film` command (below); `.txt` and `.patch`, so the source set does not compile it.

## Detached code: the `/icheme-film` command

The P0 client command `/icheme-film <name>` (`client/gui/tutorial/FilmCommand.java` and its registration
`IChemEClient.registerCommands`) was removed in cace5dd6d (code review finding 7). Stored copies:
`film-command/FilmCommand.java.txt` is `git show cace5dd6d^:src/main/java/com/wormzjl/icheme/client/gui/tutorial/FilmCommand.java`;
`film-command/attach.patch` is `git diff cace5dd6d cace5dd6d^` of that file and `IChemEClient.java`. To attach it again for
a look in the game, from the worktree root: `git apply tools/tutorial-renders/film-command/attach.patch`, then
`./gradlew compileJava`. Do not merge it: the guide opens every film.

## History

- 2026-11-12, P0: the tool, for the film `still_inside`.
- 2026-11-12, P1: GuideRender (guide, tours, card) and FieldGuideIcon.
- 2026-11-12, P2a: card sheets for chain, barrel, products and road; the crude chapter.
- 2026-11-12, P2b: TutorialRender draws the whole film screen in the game font (overlays, fires, liquids) and prints
  "LABELS NOT PLACED" when a label has no room; films still_build and still_run; `card-pot_temperature.png` (start,
  early, before and past the cut, end) and `guide-still.png` (chapter 2 at both sizes).
- 2026-11-12, P3: IconRender, the 38 equipment item icons and their contact sheet.
- 2026-11-12, P4b: films still_tray and small_tower; GuideRender draws `guide-tower.png` and `guide-simulator.png`
  (each chapter open, light and dark, both sizes, at its top and end), `card-reflux.png` (pot still, ratio 1, ratio 2),
  `card-compare.png`, `card-balance.png` and `tour-fluid_device-still_column.png`. The simulator's tours are drawn by
  `tools/heat-gui-renders/SimulatorRender.java -Donly=tours` (its README's command, with `build/classes/java/test` on the
  class path): `tour-simulator-<page>.png` and `-dark`, each stop on the small crude unit after its run.
- 2026-11-13, P5: `PageRender.java` (run by `renderTutorialGuide -PtutorialGuideOnly=p5`, which renders only its set):
  `pages-1..6.png` (every equipment page, light, at 464 by 254 and in the 320 by 240 window), `pages-dark.png`,
  `card-unit_map.png` and `guide-unit.png`; films `crude_unit` and `unit_*` through `-PtutorialFilms`. IconRender's
  reference bodies now come from `ReferenceShapes` (main), which the page films share. HeatDiagramRender keeps an item
  sprite's own colours under a white tint.
- 2026-11-13, P5 stage B: `StageBRender.java` (run by `renderTutorialGuide -PtutorialGuideOnly=p5b`): the assembly
  screen's two tours stop by stop (`tour-assembly-structure.png`, `tour-assembly-operation.png`, the pages as
  GuiPrototypes and OperationPrototypes draw them, the anchors from `AssemblyTour`), `card-limit.png`, `guide-building.png`
  and `guide-start.png`; the film `unit_build` through `-PtutorialFilms=unit_build`.
- 2026-12-05: the coverage preview uses the current display wall source picker and Program layouts, the five Piping Multitool modes and the dedicated equipment Overview tours. The solute preview uses the Electric Desalter tour.
- 2026-11-13, P6: `CoverageRender.java` (run by `renderTutorialGuide -PtutorialGuideOnly=p6`): one sheet a help tour P6
  added, `tour-<page>.png` (and `-dark` for `fluid_device.vessel` and `control.loop`), stop by stop on the variants the
  tour gates check (`DeviceTourTest.samples`, `ScreenToursTest`'s builders), the page drawn from the anchor maps. The
  generic page films (`page_<kind>`) through `-PtutorialFilms`.
- 2026-11-13, code review: the `/icheme-film` command detached (cace5dd6d, `film-command/`); the tools follow the cards
  and `Labels` to `client/gui/tutorial/` (e6fe48dc8).
- 2026-11-13, P6 correction (3063488da): every page film is one stop; films and page sheets rendered again in
  `tmp/tutorial-renders/p6/`.
- 2026-11-13, merge preparation: entry points, the detached command's stored copies.
- 2026-11-18, batch `2026-11-18-tutorial-photos`: a prototype drew two ways to show a chapter's photo over the shipped
  page, A (a banner over the steps) and B (a thumbnail row with View, and a viewer); the owner picked B. The prototype
  is replaced by `PhotoRender.java`, run as `GuideRender <out> photos` (compile with `tools/heat-gui-renders` on the
  source path, `src/main/resources` on the class path): every chapter's list at 464 by 254 light and dark and at 312 by
  232, every photo in the viewer, three at 312 by 232. `HeatDiagramRender.Java2dCanvas` draws a `textures/tutorial/`
  sprite in its own colours.
- 2026-11-22, batch `2026-11-16-solute-reaction-system` (merge preparation): `SoluteRender.java`, run as `renderTutorialGuide -PtutorialGuideOnly=solute`. It renders the batch's changed steps with each one current, the contents card (every row pressed), the glossary hovers of its seven terms (the box is the render's, not the game's tooltip), the desalter's page, the Operation tour and the vessel Overview tour, at 464 by 254 and 312 by 232, light and dark. `CoverageRender.device` is package-private for it.
- 2026-12-03, batch `2026-12-01-control-system` (brief 19): `ControlRender.java`, run as `renderTutorialGuide -PtutorialGuideOnly=control`. It renders the control chapter with each of its 14 steps current, the loop card at Auto and Hand over the slider, the five case cards at every moment, the hovers of its seven terms, the substation's page, the photo rows of the control and simulator chapters and the viewer on each of their three photos, at 464 by 254 and 312 by 232, light and dark. `SoluteRender.step` and `terms` take a file prefix and a term list for it.
- 2026-12-03, batch `2026-12-01-control-system` (brief 25, merge preparation): `ControlRender` takes the term `display_wall` and renders the chapter's 15th step, `control/wall`.
