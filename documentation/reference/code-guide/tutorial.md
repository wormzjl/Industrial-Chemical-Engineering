# Tutorial: the Field Guide, films, cards, help tours and equipment pages

## Read this when

- You add or change a guide chapter or step, its advancement or its criterion.
- You add a screen or a screen page (it needs a help tour or an exemption), or move a control a tour names.
- You add an `EquipmentShape.Kind` (it needs a reference item, a page, an icon and lines).
- You add or change a film, a card or a recording, or the data a recording was made from (an assay, the still law, the small crude unit).
- A tutorial text, a tour stop, a page or a film looks wrong.

## In one paragraph

The tutorial is the mod's own framework (no Ponder). A **film** is a pure function of time (`Scene.at`) over actors made from the mod's equipment geometry, drawn by the game's `SceneView` and by the offline render tool through one `Projection`. A **card** is one animated drawing on the kit's canvas with a slider, switch, options or places to press. The **Field Guide** (`GuideScreen`, item `field_guide`, key H, a one-line HUD tracker) lists chapters of steps read from `guide.json`; each step is a vanilla advancement under `icheme:tutorial/`, so progress is the game's own save. A CLIENT step is reported by the client; a SERVER step is earned by a criterion the server fires only where it already sends or stores the data. Every ordinary mod screen has a **help tour** on its `?` key. The screen dims, highlights a control and explains what it does. A film is itself a tutorial. Transient dialogs use the guidance of their owning screen. Each equipment kind has a **reference item** (creative tab "Equipment guide", JEI page) that opens its **equipment page** in the guide, with a picture and a film. Numbers a film or card shows come from **recordings** written offline by `tools/tutorial-recordings` and held to the model by gates.

The startup steps describe furnace coil order and continued operation outside loaded chunks. The fuel step links the two coil names to the glossary.

Equipment Overview tours open from local metadata where available. In compact layouts, the tour reveals Diagram for a schematic stop and Readings for a door control. The assembly tour uses the live Operation navigation keys and the Settings key or Setpoints pane.

## Class map

Paths are relative to `src/main/java/com/wormzjl/icheme/`. Every class under `science/tutorial/` and `runtime/tutorial/` and `TutorialNetwork` loads with no client class (`TutorialNetworkCodecTest`'s loader gate).

| Class or package | Role |
|---|---|
| `science/tutorial/scene/` (11) | `Scene` (title key, actors, tracks, stops; `at(t)` pure), `Track` (camera, visible, cut, caption, dots, label, legend, flame, level and the rest; a track acts on (from, to]), `Frame`, `Actor`/`Actors` (polygons from the mod's geometry), `Clip` (cutaways), `DotMotion` (dots by a fixed hash, no `Random`), `Bodies` (fires and liquids), `Projection` (the one orthographic projection), `Series` and `Value` (recorded channels, linear between points) |
| `science/tutorial/films/` (11) | `Films` (name to builder; built anew on Watch), `StillInside`, `StillBuild`, `StillRun` (+ `StillRunData`), `StillTray`, `SmallTower`, `CrudeUnit` (`crude_unit`, `unit_build`), `EquipmentFilms` (7: the crude unit's kinds), `PageFilms` (29 `page_<kind>`, one stop, nozzles named), `PagePicture` (a page's still picture) |
| `science/tutorial/guide/` (17) | `Guide` (chapters with their photo ids, steps, media, check, criterion; derived lang keys), `GuideFile`, `Progress`, `Glossary`, `Marked` (`{term:words}`), `Tour`, `TourFile`, `Pages`, `PageFile`, `Photos` and `PhotoFile` (a photo's PNG size and thumbnail focus; caption, name and texture derived from its id), the conditions `StillCondition`, `SheetCondition`, `AssemblyCondition`, `ColumnCondition`, `ControlCondition`, `BoilerCondition` |
| `science/tutorial/cards/` | Recording readers: `BarrelData` (`crude_barrel.json`, also `compute` for the recorder), `StillTraysData`, `SmallUnitData`, `CrudeContentsData` (`crude_contents.json`); `BlowdownCase`, the `blowdown` card's numbers: a 10 bar drum on intake water at a dissolved-solids target `c`, blowdown `f/(c − f)` per kg of steam, cycles `c/f`, heat lost, and hours to FOULED at `ShellBoilerDesign.RATED_FLUX` (26 kW/m²) on `BoilerLaws.KAPPA`, `SCALE_DENSITY`, `SCALE_CONDUCTIVITY` and `FoulingLaw.FOULED`, with steam-table enthalpies at 10 bar |
| `science/tutorial/equipment/` | `EquipmentInfo` (item id `equipment_<kind>`, name key, serves/needs/place/status lines, shape-only kinds), `ReferenceShapes` (each kind at the constructor's default size: icons, pictures, page films) |
| `runtime/tutorial/TutorialTriggers` | The eleven criteria (`DeferredRegister` of `TRIGGER_TYPE`, registered from `IChemE`) |
| `network/TutorialNetwork` | On the mod's protocol `NetworkProtocol.VERSION`: `StepDone`, `Hello` (to server), `Progress` (to client); `earned` on `AdvancementEarnEvent` |
| `client/gui/tutorial/` (13) | `GuideClient` (guide, pages, photos, progress, key, reload), `GuideScreen` and `GuidePage` (Minecraft-free layout; a chapter's photo row over its steps, `PhotoRow`, and the photo viewer in place of them, `PhotoPlace`), `GuideHud`, `FilmScreen`, `FilmLayout`, `FilmOverlay`, `Labels`, `SceneView` (render thread; one vertex buffer per actor list), `CardView`, `HelpTour`, `TourHost`, `TourLayout` |
| `GuideItemsScreen`, `GuideItemsPage`, `GuideItemCatalog` | The Items tab searches and filters registered IChemE items by localized name, ID and category. The catalog and JEI take an item's lines from `EquipmentInfo.descriptionKeys` (a reference item's page, else its own lines) under `EquipmentInfo.heading`, and its guide step from `ItemGuideLinks`. The page draws its bars with `ScrollView.thumb`, the screen's own law. A wide panel shows list and description side by side. A compact panel shows a list or a full-width detail. The screen keeps list state when switching chapters or opening a related lesson. |
| `client/gui/tutorial/cards/` (19) | `Card` (its `State` carries the client's `ProgramUnits`; `wide()` cards take the glass's whole width and hide the chapter door), `Cards` (name to builder), `Bars`, and the 20 cards: `water` (`WaterCard`: a pot boiled off up to 90 %, hardness and dissolved salts rising as 1/(1 − x) from the intake's 110 mg/kg each), `blowdown` (`Blowdown` on `BlowdownCase`: a slider from 500 to 5000 mg/kg in steps of 500; the blowdown bar turns red where the target asks more than the valve's most at full load, 12 % of the steam), `three_parts`, `chain`, `barrel`, `contents` (the medium crude's Contents rows; pressing one says where it bites), `products`, `road`, `pot_temperature`, `reflux`, `compare`, `balance`, `unit_map`, `limit`, `control_loop` (`ControlLoop`: a drum's level in Auto and Hand), and the five worked control cases of `ControlCase` (wide): `control_cascade`, `control_ratio`, `control_override`, `control_filter`, `control_compensated`, each the Program page's own `ProgramDiagram` of a template's draft (case 5 built in the card) with example ids, a real `Scan.run` at each moment of a stepped slider and each hold's answer stated |
| `client/gui/common/` `TourAnchors`, `DeviceTour`, `ScreenTours`, `AssemblyTour`; `client/gui/flowsheet/SimulatorTour` | Minecraft-free anchor maps: where each stop stands on a page, in the screen's own coordinates; the screens resolve the same maps the gates check. DCS Flowsheet, Tags and Trends share `ScreenTours.CONSOLE`. The wall’s source picker and the controller Program editor have their own tours; so has the feeder's item screen (`feeder.slots`, anchors from `FeederLayout.tourFrame`). The simulator routes its sheet tabs, unit and stream inspectors, feed tabs and column editor pages through `SimulatorTour`. A stop is skipped when its anchor is unavailable on the active view |
| `world/item/FieldGuideItem`, `EquipmentInfoItem`; `registry/ModItems`, `ModCreativeTabs.EQUIPMENT_GUIDE` | The Field Guide; one reference item per kind (builds nothing, no recipe, no loot; use opens its page). Client calls stay behind the client-side check |
| `compat/jei/IChemEJeiPlugin` | JEI Information pages for every reference item and every other mod item. The Field Guide key opens the hovered JEI item's entry in the Items tab. The plugin also supplies the fluid conversion category (one recipe per rule the server sent, catalysts the two converters' reference items; rules that arrive later reach the running recipe manager), and the placeholder crude oil removed while another mod's is in `c:crude_oil`; found by `@JeiPlugin`, named by nothing in the mod |
| `compat/jei/FluidConversionCategory` | The category: the fluid slot (a tag's source fluids) and a scroll box of the rule's text. The text: `science/fluid/conversion/ConversionLines` ([fluid-laws.md](fluid-laws.md)) |

## Main flow

1. First join: the advancement `icheme:tutorial/root` (trigger `minecraft:tick`) rewards the loot table `icheme:tutorial/field_guide`: one Field Guide.
2. Login: `IChemEClient` calls `GuideClient.hello()`, which clears the local progress and sends `Hello`. The server answers with `Progress`: the paths under `tutorial/` of every tutorial advancement that player has done, the root left out. It answers a player at most once in 20 ticks (`HELLO_TICKS`, a weak map of the last answer).
3. The player opens the guide (item use or key H while no screen is open). `GuideScreen` lays out `GuidePage`; a chapter key opens its steps; Watch opens a `FilmScreen`, Open shows a card in place of the steps, a `page:` step opens an equipment page.
4. A CLIENT step: `GuideClient.report(step)` marks it done at once and sends `StepDone`; the server fires `icheme:guide_step` with that step (ids over 64 characters are ignored). Only the advancement listening to that criterion with that step completes, so a client cannot complete a SERVER step.
5. A SERVER step: the server fires its criterion at the site in the table below. When any tutorial advancement is earned, `TutorialNetwork.earned` sends `Progress` again. No tick work and no polling.

<details><summary>The criteria and where each fires</summary>

Each criterion mirrors the game's `ConstructBeaconTrigger`: an instance record with an optional player predicate and a record codec. Every site is a place where the server already sends a view to that player or stores what the player sent; none runs a solver, materialises an island or applies a queued event (AGENTS.md, "Engine schedule").

| Criterion | Fired from | Conditions |
|---|---|---|
| `guide_step` | `TutorialNetwork.stepDone` (the client's `StepDone`) | `step` (`<chapter>/<step>`) |
| `equipment_built` | `EquipmentNetwork`, after `EquipmentStructure.place` of a constructor build | `kind` (an `EquipmentShape.Kind` name), `column` (a still with its column) |
| `still_state` | `FluidNetwork.deliver`, each scheduled publication or open replay a still's menu receives | `StillCondition`: `status` list, `min_filled`, `min_pot_temperature` (K), `liquid` (at the spout), `column`, `min_reflux` |
| `still_stopped` | `FluidNetwork`'s still settings edit with firing 0, read against the stored view (`world.stored`; code review finding 1) | none; fires only if the still was firing |
| `diverter_switched` | `FluidDeviceBlock`, a diverter valve turned by hand and accepted | none |
| `sheet_run` | `ProcessSimulatorNetwork.receive(SheetPart)`, after the block took the whole body; `SimulatorResults.ranOnBody` reads the results' head | `SheetCondition`: `max_heater_outlet` (K), `heater` (a unit tag) |
| `design_sent` | `ProcessSimulatorNetwork.receive(SendDesigns)`, after `block.send` | none |
| `assembly_state` | `AssemblyNetwork`'s presentation `send`, the scheduled view to an open assembly screen | `AssemblyCondition`: `status` (NOT_VALIDATED, CHECKED, COMPLETE) |
| `column_state` | the same send, when the view carries an Operation view | `ColumnCondition`: `phase` list, `product` (an outlet port's rate above 0) |
| `boiler_state` | `FluidNetwork.deliver`, each scheduled publication or open replay a menu receives whose view carries a boiler page (`FluidView.Boiler`: `pressure()`, `setInForce()`, `steam()`, the last cycle's) | `BoilerCondition`: `band` (the drum within that share of the set in force; a drum with no cycle yet meets no band), `steaming` (the steam rate above 0) |
| `control_state` | `ControlPanelMenu.send`, after `ControlNetwork.send`, each scheduled snapshot or open replay a control panel's menu receives; once per row of its `controllers` | `ControlCondition`: `status` list (the row's `status`), `program` (the row holds a program: `holdsProgram`, or a `program` view) |

Client steps a screen reports: `simulator/open` (the bundled small unit opened) and `simulator/size` (Size all's sizes landed) in `ProcessSimulatorScreen` (`SimulatorTour.OPEN_STEP`, `SIZE_STEP`); `simulator/sheet` when the sheet page's tour is finished (its last stop shows the `simulator/balance` card); `building/lines` when the assembly screen's Structure tour is finished (`AssemblyScreen.LINES_STEP`); `welcome/guide` (the guide opened) and `welcome/help` (its tour finished) in `GuideScreen`. Otherwise a `read` step reports on its key, a film or card step when it ends, a `page:` step when its page is scrolled to its end.

</details>

<details><summary>Data files and their formats</summary>

All under `src/main/resources/assets/icheme/tutorial/` are client assets: no compatibility work; each reader refuses an unknown field.

- `guide.json` (`GuideFile`): `terms` (term id to its defining step) and `chapters` in order, each `{id, photos?, steps}` (`photos`: photo ids, no duplicate, the viewer's order); a step `{id, media?, check?, criterion?}`. Media: none, `units`, `read`, `card:<name>`, `film:<name>`, `page:<item id>`. `check` is `client` (default) or `server` with a `criterion`. Ids `[a-z0-9_]{1,32}`. Refused: a duplicate id, an unknown film or card, a term whose step is not in the guide. At this snapshot: 52 terms; eleven chapters, `welcome` (3), `crude` (7: `contents` after `barrel`), `still` (9: `fire` fills the solid firebox through Open feeder and defines feeder), `tower` (5), `simulator` (8), `unit` (6: `desalter`, the desalter's page, and `wear`, the column's Integrity readings, after `tower`), `building` (7), `start` (10), `steam` (9, after `start/end`: the `water` card, `boiler` on the shell boiler's page as a server step on `equipment_built` kind `SHELL_BOILER` (diameter and heater chosen; coal through the feeder, liquid fuel or power), `steam` on `boiler_state` (`band` 0.02, `steaming` true; it defines safety valve), the `blowdown` card, `scale` (read), `kettle` on the kettle's page (Steam generator from the 1.25 m shell), three read steps `superheat`, `towers`, `condensate`; nine terms: hardness, saturation, safety valve, blowdown, cycles of concentration, scale, condensate, superheat, makeup; its photo is still `start`'s), `control` (19, `control/loop` parented to `steam/condensate`: the loop card, the valve's own controller and the Program page as server steps on `control_state`, the Controller box, the pump's page and three read steps on a motor that follows its pump, the five case cards, the Control station, the display wall, alarms, set points written by a program, the Composition Sensor, the substation's page), `catalyst` (6 read steps, `catalyst/shop` parented to `control/reserve`: the shop, Design, Test, Make, wear in a reactor bed, Regenerate; three terms: catalyst, plugged, spent; no photo; `ItemGuideLinks` sends the catalyst shop to `catalyst/shop` and the catalyst item to `catalyst/wear`). `start/products` stays the second-last step (`GuideCoverageTest`), so a read step after it goes in another chapter.
- `tours.json` (`TourFile`): page name (`guide`, `fluid_device.still`, `simulator.sheet`, `constructor.paint`) to `{film?, show?, stops: [{anchor, wait?}]}`, at most 7 stops. Use widget keys and named anchors such as `reading:<meter>`, `tab:<id>`, `figure`, `glass`, `readout:<id>` and `group:<plate key>`. The last stop can open a film (`film`), a guide step (`show: "chapter/step"`) or an equipment reference (`show: "page:equipment_<kind>"`). A step can be text, a card or a film. Shared equipment screens can supply the selected kind’s reference through `TourHost.withRelatedPage` when the tour has no authored destination.
- `pages.json` (`PageFile`): `unit` (the crude unit's chain, 9 pages, in order) and `pages`: item id to `{film?, tour?}`. Every kind's item id must have an entry; other ids only from `PageFile.ITEMS` (`pressure_control_valve`). A page's name and lines are the reference item's own keys (`EquipmentInfo.nameKey`, `pageKeys`). 44 pages, 39 with a film.
- `photos.json` (`PhotoFile`, written by `tools/tutorial-photos/PhotoAssets.java`): photo id to `{w, h, fx, fy}`, the PNG's size and the thumbnail's focus as shares. The PNGs are `textures/tutorial/photo/<id>.png` (indexed, 256 colours, at most 384 px and 150 KB; `NativeImage` takes PNG only), drawn through `Canvas.sprite`; their credits ship in `tutorial/PHOTO_CREDITS.md`. Keys `tutorial.icheme.photo.<id>` (caption, ending "Photo: <author>") and `.name` (the viewer's key, where a chapter has several); `tutorial.icheme.guide.view`. 16 photos, at least one a chapter. A photo whose original is missing keeps its PNG when the tool runs.
- `recordings/*.json`: `crude_barrel.json` (per grade: components in boiling order, six band shares, the boiled-off curve 250 to 900 K every 5 K, sulfur), `still_run.json` (at most 240 points of time, pot and head K, level, distilled and vented shares, rate, part, status; lines `first`, `naphtha`, `kerosene`, `end`), `still_trays.json` (pot still and 4 trays at reflux 1 and 2: two cuts each), `small_unit.json` (the small unit at H-101 390 °C and 370 °C: products and duties), `crude_contents.json` (the medium crude's Contents as a generator of its preset shows them; the sample crude unit's T-101 with that crude: its top's pH and carbon steel rate and its bottom's, from the column's parts; the cracking record's lower temperature; sulfur dioxide per kg of the sulfur tag). Read once when a film or card is built.
- `data/icheme/advancement/tutorial/`: `root.json` and one file per step, `<chapter>/<step>.json`, parented to the step before it; display keys `tutorial.icheme.advancement.<chapter>.<step>[.description]`, no toast, no chat.
- Language keys (all in `en_us.json`): `tutorial.icheme.guide.<chapter>[.<step>]`, `tutorial.icheme.term.<id>[.def]` (definition at most 25 words), `tutorial.icheme.tour.<page>.<n>`, `tutorial.icheme.film.<name>[.s<n>]`, `tutorial.icheme.card.*`, `tutorial.icheme.equipment.<kind>.{serves,needs,place}`, `tutorial.icheme.item.*` (JEI lines of the other items). A text writes a temperature as `{373.15 K}`; `Guide.temperatures` shows it in the client's unit.
- Also bundled: `columnpreset/small_crude.json` (14 trays, 1.0 m, one middle draw, one pumparound), `mixturepreset/small_crude.json` (medium crude at 39.96 kmol/h, 657.15 K) and `flowsheet_examples/small_crude_unit.json` ([process-simulator.md](process-simulator.md)).

</details>

<details><summary>Client caches and what drops them</summary>

- `GuideClient.guide()`, `pages()`, `photos()` and `HelpTour.of`'s tour map are read once. A resource reload (a language change is one; the listener is registered in `IChemEClient`) calls `GuideClient.reloaded()`: all four drop and `generation` counts up.
- `GuideScreen`, `GuideHud` and `HelpTour` lay out only when their key changes: generation, language, progress, the open chapter, card or page, the size, the temperature unit (code review finding 4).
- `GuideClient.progress` is replaced by each server `Progress` and cleared at login.
- Films and cards are built anew when opened (`Films.build`, `Cards.build`), never at load; a page's picture is built when the page opens. `SceneView` keeps one vertex buffer per actor polygon list (a cut keeps at most the current and the next) and closes them with the view.
- The client config `guide_hud` (`ClientConfig.guideHud`, default on) hides the tracker.

</details>

<details><summary>How to add a step, a tour, a page, a film, a card or a photo</summary>

- **A photo:** only a redistributable photo with no person in it. Put its original in the tool's originals folder, add its row (id, file, crop, focus) to `PhotoAssets.PHOTOS` and run the tool (`tools/tutorial-photos/README.md`): it writes the PNG and `photos.json`. Name the id in its chapter's `photos` in `guide.json`; add its caption (and `.name` where the chapter has several) to `en_us.json` and its row to `PHOTO_CREDITS.md`. `PhotoCoverageTest` checks all four.

- **A step:** add it to its chapter in `guide.json`; its sentence `tutorial.icheme.guide.<chapter>.<step>` in `en_us.json`; its advancement `data/icheme/advancement/tutorial/<chapter>/<step>.json` parented to the step before (and the next step's parent moved to it). A CLIENT step listens to `icheme:guide_step` with `"step": "<chapter>/<step>"` and needs media or a screen that reports it. A SERVER step names its criterion in the file and the advancement; no two steps share a trigger with the same conditions. A new criterion goes in `TutorialTriggers` with its condition record in `science/tutorial/guide/`, fired only where the server already sends or stores the data.
- **A tour:** give the screen a `TourHost` with its page name and an anchor resolver (the screen's anchor map in `DeviceTour`, `ScreenTours`, `AssemblyTour` or `SimulatorTour`, door rows through `TourAnchors`), its `?` key placed by `TitleStrip.keys`; add the tour to `tours.json` and its sentences `tutorial.icheme.tour.<page>.<n>`. Use the last stop’s **Show me** when there is a relevant lesson or reference. The linked view returns to the originating screen. List any screen exempt from tours in `HelpCoverageTest`.
- **A kind's page:** a new `EquipmentShape.Kind` gets its reference item by the loop in `ModItems` (`EquipmentInfo.itemIds`), lines `tutorial.icheme.equipment.<kind>.*`, an item model and an icon (`IconRender`), an entry in `pages.json` and, if it can be cut, a page film (`PageFilms.KINDS`, or its own in `EquipmentFilms`). A renamed `Kind` constant needs an item alias from the old id (`ModItems.ITEMS.addAlias`).
- **A film:** a builder class in `science/tutorial/films` with its `NAME`, registered in `Films`; places from the shape's own geometry (`ShapeRasterizer`, `ReferenceShapes`, `EquipmentFilms.face`), numbers from a recording; captions `tutorial.icheme.film.<name>.s<n>`. Render its stops with `tools/tutorial-renders` before review.
- **A card:** a `Card` in `client/gui/tutorial/cards`, registered in `Cards`; a pure function of its state, reading a recording once when built.
- **A recording:** a recorder in `tools/tutorial-recordings` (and in `src/test` where its gate reruns the same code), the reader in `science/tutorial/`, a gate that holds the file to the model within 1e-9.

</details>

## Change the layer that owns it

| Change | Owner | Proof |
|---|---|---|
| A step's order, media, check or criterion | `guide.json`, the advancement files, `TutorialTriggers` | `GuideFileTest`, `GuideCoverageTest`, `ProgressTest`, `TutorialTextTest` |
| A chapter's photos, the photo row or the viewer | `guide.json`, `photos.json`, the PNGs, `PHOTO_CREDITS.md`, `GuidePage` | `PhotoCoverageTest`, `GuideFileTest`, `GuidePageTest`, `TutorialTextTest` |
| What a criterion accepts | `StillCondition`, `SheetCondition`, `AssemblyCondition`, `ColumnCondition`, `ControlCondition`, `BoilerCondition` | `StillConditionTest`, `SheetConditionTest`, `ColumnConditionTest`, `ControlConditionTest`, `BoilerConditionTest` |
| The wire, Hello's admission, the server side's class loading | `TutorialNetwork` | `TutorialNetworkCodecTest` |
| A tour's stops or a screen's anchors | `tours.json`, the anchor maps | `HelpCoverageTest`, `DeviceTourTest`, `ScreenToursTest`, `AssemblyTourTest`, `SimulatorTourTest`, `TourLayoutTest` |
| A film's frames | `science/tutorial/scene`, `films/` | `SceneTest`, `SeriesTest`, `StillInsideFilmTest`, `StillBuildFilmTest`, `StillRunFilmTest`, `TowerFilmsTest`, `UnitFilmsTest`, `PageFilmsTest` |
| The guide's page, a card, a label | `GuidePage`, `cards/`, `Labels`, `CardView` | `GuidePageTest`, `CardViewTest`, `LabelsTest`, the card tests in `client/gui/tutorial/cards` |
| A reference item, its lines, its JEI page | `EquipmentInfo`, `ModItems`, `IChemEJeiPlugin` | `EquipmentInfoCoverageTest` |
| A recording | `tools/tutorial-recordings`, the readers | `CrudeBarrelTest`, `StillRunRecordingTest`, `StillTraysRecordingTest`, `SmallUnitRecordingTest` (holdGates), `SampleMaterialsTest.theTutorialRecordingIsTheSample` (`crude_contents.json`, on that test's own sample run) |

## Tests that document it

- `science/tutorial/` (`test`): `GuideFileTest` (11), `GuideCoverageTest` (13: every step has its advancement with the criterion its check asks, no two steps share a trigger and its conditions, the start-up chapter asks for every supply before On, the root gives the Field Guide once, the still, tower and simulator steps hold the recordings' numbers, every kind has a page, the steam chapter's steps, media and `boiler_state` conditions), `BoilerConditionTest` (3), `cards/SteamCardsTest` (3: the blowdown card at plan 1.3's rows on its 40 kW/m² reference, other targets, the water card's concentration), `TutorialTextTest` (6: every text has its English line within its limits, every marked term is defined on the step of its first use, no line names a value in a fixed unit), `PageFilmsTest` (3: every page has a film or is picture only; an inside stop keeps its dots on the body and its leaders on drawn nozzles), `SceneTest` (12), `SeriesTest`, `MarkedTest`, `ProgressTest`, `StillConditionTest`, `EquipmentInfoCoverageTest` (6), the film tests, `StillRunRecordingTest` (5), `StillTraysRecordingTest` (4), `cards/CrudeBarrelTest`. Helpers: `FilmChecks`, `MinecraftFree`, `TutorialText`, the recorders `StillRunRecorder`, `StillTraysRecorder`.
- `client/gui/tutorial/` (`test`): `HelpCoverageTest` (6: every tour has at most seven stops and its lines, every screen has a tour or is exempt), `GuidePageTest`, `CardViewTest`, `LabelsTest`, `TourLayoutTest`, `cards/*CardTest`.
- `client/gui/common/` `DeviceTourTest`, `ScreenToursTest`, `AssemblyTourTest`, `ColumnConditionTest`; `client/gui/flowsheet/` `SimulatorTourTest`, `SheetConditionTest`; `network/TutorialNetworkCodecTest` (3: payloads round-trip, a Hello answered at most once a second, the server side loads in a loader that refuses client classes).
- `holdGates`: `client/gui/flowsheet/SmallCrudeUnitTest` (the small unit's one real fail S-6 and its larger-than-needed lamps) and `SmallUnitRecordingTest` (helper `SmallUnitRecorder`).
- Fluid GameTests: `TutorialUnitGameTests` (2: the guide's small crude tower runs at its design feed).

## Tools

- `tools/tutorial-renders/`: software renders of every film stop, the guide pages, tours, cards, equipment pages and the item icons (`renderTutorial`, `renderTutorialGuide`, `renderTutorialIcons` by its init script). `-PtutorialGuideOnly=solute` (`SoluteRender`) renders what the solute batch added or changed: its steps, the contents card, its glossary hovers, the desalter's page and the two tours, at both sizes and in both themes. `-PtutorialGuideOnly=control` (`ControlRender`) does the same for the control chapter: its 15 steps, the six cards at every option and moment, its eight terms, the substation's page, the photo rows and viewers. `-PtutorialGuideOnly=steam` (`SteamRender`) draws the steam chapter's two cards bare at the card areas of `CardViewTest`, then its steps, in both themes. The simulator's tours: `tools/heat-gui-renders/SimulatorRender.java -Donly=tours`.
- `tools/tutorial-photos/`: `PhotoAssets.java` writes the photo PNGs and `photos.json` from the originals (crop, 384 px, 256 colours). The photo renders: `GuideRender <out> photos`.
- `tools/tutorial-recordings/`: writes the five recordings (`recordCrudeBarrel`, `recordStillRun`, `recordStillTrays`, `recordSmallUnit`, `recordCrudeContents`).
- `tools/tutorial-column/`: the small crude tower candidates (P4, D4) and `bundle.js`, which writes the bundled preset, stream and example.
- Removed: the P0 client command `/icheme-film` (cace5dd6d); re-attach it as `tools/tutorial-renders/README.md` says.

## Terms

- **Step**: one line of a chapter, one advancement; CLIENT (reported) or SERVER (a criterion).
- **Film**: a `Scene`, played to each stop and waiting there. **Card**: an interactive drawing. **Tour**: a screen page's stops, opened by `?`.
- **Reference item**: `equipment_<kind>`, which builds nothing and opens the kind's page.
- **Recording**: a JSON file of numbers written offline from the model and held to it by a gate.
- **Photo**: a redistributable photograph of a chapter's subject, shown as a thumbnail row over its steps and whole in the viewer.

**Snapshot:** `9a9fd2ca2`, 2026-12-10.
