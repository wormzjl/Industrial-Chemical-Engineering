# Client: the GUI kit, the shared frame and the client settings

Up: [code guide](README.md). The screens built on the kit: [client-screens.md](client-screens.md) (fluid devices, heat units, machines, dialogs, controllers) and [client-equipment-screens.md](client-equipment-screens.md) (constructor, datasheet, assembly, the column door). Drawing in the world: [client-rendering.md](client-rendering.md). The owner's GUI rules, the build recipes and the render workflow are in the `gui-creation` skill ([SKILL.md](../../../.claude/skills/gui-creation/SKILL.md)); this chapter does not repeat them.

## Read this when

- You change the GUI kit (`client/gui/common/kit`): rows, alignment, groups, scrolling, the light or dark panel, a widget's look, draw-call batching, the shared input order of the kit screens.
- You change a part of the frame every device or machine page shares (`FluidGuiLayout`: the title keys, tabs, door view, footer, display keys) or the title strip and its name entry.
- You change a display unit (temperature, pressure, flow time basis), the composition basis, the panel theme or another client setting (`ClientConfig`, `icheme-client.toml`).
- You change number formatting, the component search, the composition editor, the paint swatch or the column schematic two screens share.
- A screen loses typed text on a rebuild, a typed E closes it, a hover or a click lands on the wrong row, or a door scrolls wrong.
- You add a translation key, or a screen shows a raw key.
- You must check a GUI in the dev client through the MCP bridge.

## What it does

Every IChemE screen is a control-panel door drawn through one kit. A Minecraft-free builder turns a screen's state into `Column.Row`s; `Column.place` lays them out top to bottom in one pass from the width, and one placement answers the drawing, the widgets' slots, the clicks and the hovers. The screen keeps a game widget at each slot (`KitDoor.keep`), places the rows again each frame for their texts, and moves the kept widgets when the view scrolls, so a scroll rebuilds nothing. A `Skin` draws the rows: `Skin.PLAIN`, or the light and dark panel doors of `PanelSkin`. The kit draws on a `Canvas`, which is the game's `GuiGraphics` in the game (`GuiCanvas`) and an image in the render tools, so the gates and `tools/heat-gui-renders/` place and draw what the screen draws. Loops of fills draw inside `Canvas.batch`, one draw call in the game. The theme and the display units are client settings shared by every screen; they send nothing, and the wire keeps SI values. Every screen keeps the player's GUI scale.

## Class map

Paths under [`src/main/java/com/wormzjl/icheme/client/`](../../../src/main/java/com/wormzjl/icheme/client/) unless noted. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| **The kit (`gui/common/kit`)** | | |
| `Column` | Rows placed top to bottom from the width (`place`, `Metrics.DEFAULT` or `COMPACT`): `Group`, `Line`, `Paragraph`, `Choice`, `Field`, `Wide`, `Reading`, `Words` (a name the plant gives, lit in a meter's window under its label), `Setting`, `Buttons` of `Button` (`latched`, `soft`), `Bar`, `Split`, `Gauge` (a labelled bar of one share, its value and unit in a meter's box and unit places, a group's bars from one x to one x), `Gap`; a `Placed` row keeps its rect, slots, texts, hover and mark (a gauge's bar); `slots`, `action`, `hover`, `draw`; `BOX`, `UNIT`, `STEP`, `INSET`, `BESIDE_PITCH` (a label beside its box in two lines, 9 px a line, centred on the box: `besideTop`); a `Choice`'s set title colour wins over the accent of the chosen one | 693 |
| `Rect` | A rectangle in GUI pixels | 33 |
| `Measure` | Text width, cut and wrap: the game font (`GuiCanvas.measure`), `Measure.fixed(6)` in tests and tools; `LINE` | 61 |
| `Canvas` | Where the kit draws: fills, lines, text, clip, `sprite`, `batch` | 51 |
| `Sprite` | A rectangle of a texture by name, place and texture size | 8 |
| `Palette` | The instrument palette (ARGB) and the assembly report's teal, yellow and red | 15 |
| `Format` | `number`: one decimal, three significant figures below 0.05; `meter`: a `Reading`'s value rounded to the `METER_DIGITS` (5) its window holds, the full value in the row's hover; `entry`: an entry's value at rest without the zeros that end it | 49 |
| `HeldDraws` | What a batch holds back (texts and sprites with their boxes) so its fills go out in one run, and the draw calls that makes, counted as 1.21.1 `GuiGraphics` makes them | 201 |
| `Skin` | How a screen and its rows draw: page, title, status, buttons (`Press` `REST`, `OFF`, `CURRENT`, `PRIMARY`, `DUE`), display keys (`softKey`, `softKeys`), `recess`, `field`, `meter`, the glass (`well`), an item slot's well (`slot`, the sunk socket), a door with no latch (`plainPage`), groups, marks, bars, splits, scroll bars, `Icon`; `Skin.PLAIN` | 290 |
| `PanelSkin` | The light door (`PanelSkin.LIGHT`, RAL 7035, red LED meters) and the dark door (`.DARK`, RAL 7016, amber meters): engraved plates, 7-segment LCD entries (`segments`), LED meters, IEC 60073 button colours, beveled metal scroll thumbs with grip marks and a green drag tint; an item slot as a socket sunk in the door (`slot`), the door without its latch (`plainPage`, the feeder's) | 432 |
| `ScrollView` | A viewport over a taller column: an offset and its own 8 px bar; input only while shown and inside; `thumb(bar, content, offset)`, the bar's thumb, shared with pages that lay out their own bars | 134 |
| `KitWidgets` | Game widgets kept at their slots in a scrolled column, shown only wholly inside | 39 |
| `KitDoor` | A door's columns in one view with one bar (`layout`, `place`, `placeAll`), the kept widgets (`keep`), `draw`, `action` (the `Choice` under a door point), `choice` (its row, where a choice's hover stands beside the column), `wheel`, `press`, `drag`, `release`, static `hint` | 213 |
| `DoorInput` | Static input order shared by kit screens: `press` (the tour, `SkinField.clickOutside`, the door), `wheel`, `overlay` (the tour, else the hint); its `Overlay` is what a tour implements | 51 |
| `EditFocus` | `ends`: a press outside the focused entry ends its edit, as Enter does (Minecraft-free) | 18 |
| `GuiCanvas` | The canvas on `GuiGraphics` with the game font: scissor, linear sprite blits (blended with the target's alpha kept, `blendFuncSeparate`, so a sprite drawn into a framebuffer leaves its opacity), `batch` held as `HeldDraws` says, `release`, `drawOut`, `of(g, font)` one per frame, `measure` | 242 |
| `ScaledCanvas` | A picture laid out in its own px drawn onto another canvas at `scale` (`withNativeText`): fills and sprites scaled, a fill at least 1 px; text at its native size on whole pixels, its `measure` in the picture's px rounded up so the layout reserves room. The display wall's face in its framebuffer (`DisplayWallTextures`) | 81 |
| `FrameBatchEvents` | Calls `GuiCanvas.drawOut` first on the container screen's background and foreground events and `ScreenEvent.BackgroundRendered`, so another mod's draw inside `render` lies over the screen's | 37 |
| `SkinButton` | The game's button drawn by a skin: `of(spec, slot, action, skin)`, `latched`, `primary`, `due`, `soft`, `icon`, `sign` | 90 |
| `RotarySwitch`, `RotarySwitchWidget` | Panel-mounted two-position selector. A `Column.Selector` gives `KitDoor` one centred widget slot. Its position and action come from the form. The amber pilot follows the associated pending request. | |
| `SkinField` | The game's `EditBox` drawn by a skin (box and resting value; the game's text and cursor while focused): `onEnter`, `onCommit`, static `clickOutside` | 107 |
| `FlowsheetPainter` | Flowsheet drawing on a design grid (the assembly block, the simulator's sheet and its heat units): `fit`, lines with arrows (`arrow(points, back, reverse)` gives an `Arrow` at either end of a route, `drawHead` fills it), vessels, shells, valves, labels in a scaled font (`MIN_FONT`) drawn only where they fit (`tag`, `place`; with an enlarged font, as on a display wall, a label too wide shrinks to its room where it fits at the grid's scale held to `MIN_FONT`..1, else it is left out); `Look` | 390 |
| **Shared frame and widgets (`gui/common`; `DisplayUnit` in `science/display`)** | | |
| `CompositionCard`, `CompositionTable` | Composition headers, phase controls, banded component rows and their click and scroll positions. Supply the sample title, conditions, quantities and fractions from the screen's published data. The same layout serves column streams and vessel inventory and nozzle samples. A stock's contents table stands under a card's rows (`withContents`), folded under its heading with a mark until opened (`CompositionTable.folding`, `MARK`; a folded table places its heading row alone, and `actionAt` gives the heading's `Action.fold`; the screen keeps the set of opened cards), and `Layout.rowHint` gives a component row's or a contents row's hover. | |
| `FluidGuiLayout` | The device and machine pages' frame, Minecraft-free: `imageWidth`, `imageHeight`, `titleKeys`, `DOOR_TOP`, `DOOR_FOOT`, `doorView`, `fits`, `footer`, `softKeys`, `side`, `tabs` | 78 |
| `TitleStrip` | A screen's title row, Minecraft-free: the kind's plate, the name's place (`NAME`, `NAME_MIN`), `text`, `textAt`, the theme and help keys (`keys`, `keysWidth`, `placeKeys`) | 78 |
| `NameEntry` | The name's entry of the device, assembly and datasheet screens: `seed`, `follow`, `renames`, `box` (Enter saves), `forget`, `draw` | 145 |
| `ProcessUi` | `number`, `pressure`, `materialName`, `Label`, `button`, `restoreCursor`, `textKeyPressed`, `tableRow`; `NumericDraft` (short text over an exact SI value in a display unit), `ProcessScroll` (a draggable row scroll bar) | 135 |
| `DisplayUnit` | `display`/`si`; `PressureUnit` (Pa, kPa, bar, MPa), `TemperatureUnit` (`CELSIUS`, `KELVIN`), `FlowRateUnit` (per second, minute, hour; `next`) | 56 |
| `ComponentDropdown` | A search `EditBox` with a bounded overlay list; typing never rebuilds the screen | 97 |
| `ComponentSearch` | Deterministic ranking of component ids and names: exact, prefix, substring, typo distance, subsequence | 66 |
| `RelativeComposition` | Relative amounts per component on a mole or mass basis, full precision until edited | 84 |
| `PaintSwatch` | One palette colour as a button, outlined white while edited (the constructor's paint page, the pipe tools) | 56 |
| `ColumnDiagram` | The column schematic of the column door and the constructor on the kit's `Canvas`: shell (`HALF`), trays, feed, draw, pumparound and steam marks (`MARK`) | 59 |
| **Client root** | | |
| `ClientConfig` | `icheme-client.toml` (sections `gui`, `units`, `equipment`, `effects`): `theme`, `skin`, `toggleTheme`, the units and `basis`, `streamConditions`, `guideHud`, `renderDetail`, `lodScale`, `lodView`, `operationUnits`, the effects switches, `equipmentPaint` (default `Paint.CONSTRUCTION_DEFAULT`), `rememberEquipmentPaint` | 288 |
| [`ClientHooks`](../../../src/main/java/com/wormzjl/icheme/ClientHooks.java) (package root, common code), `ClientHookCalls` | What common code asks of the client (`Calls`, each default a no-op; `client()`, `install`) and the client's answers, which reach the client-only classes; the contract and the hook list in [client-rendering.md](client-rendering.md) | 172, 178 |
| `IChemEClient` | `setup` installs the client hooks (`ClientHooks.install(new ClientHookCalls())`, [client-rendering.md](client-rendering.md)); registers the menu screens, one reload listener (the guide's pages and `DisplayWallTextures.reloaded`), key and HUD layer; clears client caches on logout | 90 |
| `TourAnchors`, `DeviceTour`, `ScreenTours`, `AssemblyTour` | Where the help tours' stops stand on each screen's doors (the feeder's `ScreenTours.FEEDER`, `feeder.slots`; [tutorial.md](tutorial.md)) | 57, 147, 218, 64 |
| [`GuiScaleMixin`](../../../src/main/java/com/wormzjl/icheme/mixin/GuiScaleMixin.java) (package `mixin`, the client list of `icheme.mixins.json`) | With Force Unicode Font on, vanilla's `Window.calculateScale` rounds an odd GUI scale up to even (Auto 4 instead of 3 at 1280 by 720), on every screen and in the Video Settings limit; the mixin passes `forceUnicode = false` there, so the font choice leaves the player's scale alone. It sets no scale (the one exception to the `gui-creation` skill's rule 9). `require = 0`: if the method moves, vanilla's rounding returns | 22 |

The dev-client bridge mod is [`src/mcpCompat`](../../../src/mcpCompat/java/com/wormzjl/icheme/mcpcompat/) (not shipped): `McpCompatibilityMod`, and the mixins `ScreenInputMixin` (the bridge's click, type and paste to the focused widget), `HotkeyMixin` (Ctrl+A in the focused `EditBox`), `WindowHandleMixin` (the window's own GLFW handle), `BackgroundCursorMixin` (no cursor grab while the window is in the background), `UseItemMixin`, `MinecraftInputInvoker`; its `neoforge.mods.toml` requires `mcpmod` `[0.4.28,0.5.0)` (the mixin targets kept their v0.4.18 signatures).

## Main flow

A kit screen, from open to close:

1. `init` builds the rows from the screen's state (a builder's `rows`/`columns`), lays out the door (`KitDoor.layout`, `placeAll`) and keeps a widget at each slot (`KitDoor.keep`: a `SkinField` for a `Field` or `Wide`, a `SkinButton` for a `Button` or a `Setting`'s steppers, a `RotarySwitchWidget` for a `Selector`).
2. Each frame: `GuiCanvas.of(g, font)`, the rows placed again for their texts (equal rows and measure return the same columns, `placeAll`), `KitDoor.draw` through the `Skin`, the hover's hint; screens that batch their frame draw it in one `GuiCanvas` batch, and `FrameBatchEvents` sends out what it holds at the frame's end.
3. Input: `DoorInput.press` (the tour, then `SkinField.clickOutside`, then the door's bar) and the screen's own handlers; `KitDoor.action` for a `Choice`; `DoorInput.wheel` scrolls the view (`KitWidgets` moves the kept widgets); keys go first to a focused entry (`ProcessUi.textKeyPressed`).
4. A display key or the theme key changes `ClientConfig` (saved at once) and redraws; a screen's Apply sends SI values through its own server path ([client-screens.md](client-screens.md)).
5. A change of the page's signature (rows with widgets, footer, states) rebuilds the widgets; `rebuild` restores focus and cursor by editor key.
6. `removed` ends the screen; nothing changes the GUI scale.

## Contracts

- **Builders are Minecraft-free.** The rows, the frame (`FluidGuiLayout`, `TitleStrip`) and the drawings with hit tests hold no Minecraft class, so tests and the render tools use them. `KitDoor`, `KitWidgets`, `GuiCanvas`, `SkinButton`, `SkinField`, `NameEntry` hold game classes and belong to the screens.
- **One placement serves everything.** Drawing, slots, `Column.action` and `Column.hover` come from the same placed column; a group's plate hover says more, and sentences go to hovers, never on the door.
- **Labels beside their boxes.** Each entry's, meter's and setting's label stands beside its box in two lines at most, words whole, where it fits; else above its box alone, `ABOVE_GAP` (4 px) lower after a label beside its box. A ratio unit wider than its place breaks at its slash there; one that cannot is the label's last line. A `Gauge` group keeps one rule so its bars start at one x. `DeviceColumnTest.assertInLine` holds it.
- **Widgets come first.** Rows with widgets stand before rows whose texts follow the plant, so a widget never moves while values change; the builders' gates test it.
- **One key per widget.** Two widgets with one key in a placed column throw (`Column.slots`); keys are unique across a door's columns.
- **Scrollbars.** Both panel themes draw a recessed rail and a beveled metal thumb with two grip marks; dragging adds a subdued green tint. Colours come from the door palette and the fills share one canvas batch. The existing 8 px bar and input geometry stay the same.
- **The GUI scale is the player's.** No screen sets it; `KitLayoutTest` fails on a `setGuiScale` call. A door that does not fit scrolls. `GuiScaleMixin` only keeps Force Unicode Font from changing it.
- **Display units are presentation.** `ClientConfig`'s units, basis and theme are kept for every screen in `icheme-client.toml`; the keys convert the drafts and the shown values and send nothing. Before the config loads, `ClientConfig` reads its defaults and its setters do nothing.
- **Information detail is presentation.** `gui.information_detail` defaults to `NORMAL`. `DETAILED` adds thermodynamic evidence, data-range details and model metadata. The screen builders receive the level from `ClientConfig` and filter at display time, so either level can read the same cached result.
- **Drafts keep exact values.** `ProcessUi.NumericDraft` holds a short text over the exact SI value: untouched text returns the exact bits across any number of unit changes; a value below 1 shows 4 significant digits; a blank stays blank. `RelativeComposition` normalises on use, and its basis toggle converts through the molecular weights.
- **Draw calls.** In 1.21.1 each unmanaged `GuiGraphics` fill or text flushes and a blit draws at once. A loop of fills draws inside `Canvas.batch` (one call); `HeldDraws` holds texts and sprites until a fill or text would cover them, a clip changes or the batch ends, so every pixel lands as the call order would.
- **Text alignment.** Text origins snap to physical pixels independently of the Unicode font choice; dynamic texts take the same path as static labels.
- **Threads.** Screens run on the client thread; they draw what the server sent and compute no process state (AGENTS.md, "Engine schedule").

## Laws and constants

- Layout: `Column.BOX` (an entry's or meter's box) and `Column.UNIT` (the unit after it) align the boxes and units within a column. Equipment Overview groups use a narrow suffix column and split long ratio units across two lines; `Column.STEP` (a stepper); `Column.INSET` (a group's inset); `ScrollView` takes a 30 px wheel step.
- The device frame (`FluidGuiLayout`): `imageWidth` clamps the window to its range, `side(width)` is the door column's right edge, `DOOR_TOP` and `DOOR_FOOT` bound the door's view, `footer` shrinks Close and Apply before the four display keys (`softKeys`).
- The title strip: the plate at the left, the name's place `TitleStrip.NAME` wide (less where the keys need room; none below `NAME_MIN`), the name cut to `DeviceName.MAX` letters ([equipment-geometry.md](equipment-geometry.md)).
- `ProcessUi.pressure` rounds to 0.1 Pa and prints kPa through `PressureUnit.KILOPASCAL`; every `PressureUnit` keeps the 0.1 Pa resolution. The wire carries kelvin.
- `ComponentSearch`: NFKD, lower case, punctuation dropped; bands exact, prefix, substring, typo (Damerau distance 1 for 3 to 5 letters, 2 from 6), subsequence; an empty query keeps catalogue order.
- `FlowsheetPainter.MIN_FONT` is the smallest label scale; a label that does not fit is not drawn.

## Formats

The client config `icheme-client.toml` is a client file, never sent. No saved or wire format is owned here; the payloads the screens send are in [FORMATS.md](../FORMATS.md) under the protocol row of their network class.

## Tests and gates

All in `test` (`src/test/java/com/wormzjl/icheme/client/`); run with `--tests`:

| Test | Proves |
|---|---|
| `KitLayoutTest` | The kit's rules: rows in order and apart, a `Wide` row across the width, no text cut, hovers and clicks from one placement, a scroll clamped and a hidden view inert, a widget shown only wholly inside, groups and plates, each label beside its box in two lines where it fits, else above it alone, ratio units broken at the slash, boxes and units in line, two columns in one view, equal rows give the same column (`equalRowsGiveTheSameColumn`), no `setGuiScale` |
| `FlowsheetPainterTest` | The grid fitted and centred, a label only where it fits, marks inside their box |
| `HeldDrawsTest` | A batch lays every pixel as the call order would and counts its draws by kind |
| `EditFocusTest` | A press outside the focused entry ends its edit; one on it keeps it |
| `FluidGuiConsistencyTest` | Unit switches keep untouched SI values; every pressure unit's resolution and label; the phase bases; footer, key tray and tabs at every width |
| `TitleStripTest`, `NameEntryTest` | The plate, the name's place and the keys apart at every window; a reader's name cut to its place; the entry's follow and rename |
| `ProcessPresentationTest` | The basis switch, the Celsius default, untouched values kept exact |
| `LanguageFilesTest` | Every lang file holds en_us's keys, no key twice, the same arguments Minecraft fills (run after the translation commit, AGENTS.md "Translations") |
| `DrawCallTest` (in `gui/flowsheet`), `FrameBatchDrawsTest` | Draw calls counted as the game makes them; a door's frame in one batch in both themes |

The look is judged on renders of `tools/heat-gui-renders/` (`GuiPrototypes`, `HeatDiagramRender`; `-Dcount` prints each page's draw calls), as the `gui-creation` skill says. `ComponentSearch` and `ProcessUi.textKeyPressed` have no test.

**Dev-client checks.** AGENTS.md, "GUI and in-game checks": only on the owner's request, through the `runMcpClient` lane ([verification.md](verification.md)) with the bridge jar tracked in `tools/minecraft-mcp-bridge/` (`prepareMcpControlMod` copies the file `build.gradle` names into `run/mcp-client/mods/` and removes other bridge jars); `-PmcpClientWidth`/`-PmcpClientHeight` size the window without desktop input. The `mcpClient` run sets `mcp.background_input=true`, `mcp.remote_control=true` (bridge 0.4.27+ refuses a remote `enter_control_mode` without it) and `mcp.screenshot.dir` to the worktree's `tmp/` (0.4.28 writes `screenshot_to_file` only there). The procedure is the `minecraft-mcp` skill ([SKILL.md](../../../.claude/skills/minecraft-mcp/SKILL.md)).

## Traps

- `rebuild` clears every widget; a new widget must be registered under a stable editor key, or a rebuild loses its focus. `ComponentDropdown` stays expanded across a rebuild only for the key `search`, and a screen routes its `popupClick`, `popupScroll`, `popupDrag` and `popupRelease` before its own handling.
- A focused text field takes every key but Escape and Tab (`ProcessUi.textKeyPressed`); every container screen with an entry routes keys through it first, or a typed E closes the screen.
- `ProcessUi.restoreCursor` runs every frame and releases a grabbed mouse.
- Tests measure with `Measure.fixed(6)`; the game font is narrower for i, l, t and k. A close fit is judged on a render.
- `GuiCanvas.release` must run before anything draws past the canvas (as `SkinField` does before the game draws its focused text), or held texts land under it.
- Translations: only `lang/en_us.json` changes during a batch; the other four files follow in the translation commit (AGENTS.md, `translation-commit` skill). A missing key shows the raw key; the builders' `everyText…HasItsEnglishLine` gates catch it for builder texts, nothing for a screen's own `tr` calls. Status words the server builds (`LIMITED`, `LOW LIMIT`, `DUTY INSUFFICIENT`), data-range notices and hold reasons arrive as English text with no lang key.

**Snapshot:** `1bc97c6aa`, 2026-12-26 (batch 2026-12-25-reactor-readings).
