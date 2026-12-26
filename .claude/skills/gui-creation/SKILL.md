---
name: gui-creation
description: Rules, workflow and build recipes for every IChemE GUI, from one new key or label to a whole screen, including pages, tabs, dialogs, panel columns, fields, meters, buttons, drawings on the glass, GuiPrototypes renders and option sheets, window scale, and the GUI side of a server action (client/gui/**, FluidDeviceScreen, the column calculator, the equipment constructor, the assembly screen). Use before designing, prototyping, building, fixing or reviewing any of these, and whenever the owner comments on how a screen looks or works ("align", "cut", "too big", "should scale", "looks weird", "cannot click").
---

# GUI creation (IChemE)

The owner's rules for every screen, from batch `documentation/2026-10-28-gui-toolkit/` (plan sections 10 to 18,
`GUI_REVIEW.md`). The owner judges screens on rendered images, not in the dev client.

## Workflow

1. Read `documentation/2026-10-28-gui-toolkit/README.md` and `GUI_REVIEW.md` for the current state.
2. Prototype a new design with `tools/heat-gui-renders/GuiPrototypes.java` and show both themes, including the scrolled
   ends. Where the owner has already approved the layout and asked to port it, reuse that layout and render the port
   for verification. Show choices when the design itself is still open.
3. Build the rows in a builder class with no Minecraft classes (as `HeatControlColumn`, `DeviceColumn`,
   `DialogColumns`, `ConstructorColumn`, `AssemblyColumn`, `CalculatorColumn`), so the gates and the render tool place
   the same rows the screen draws. A drawing with hit tests goes in its own Minecraft-free class (`AssemblyBlock`, `HeatFlowsheet`).
4. Gate it (below), render the shipped code again, look at every sheet, then commit.
5. No dev-client check unless the owner asks for one.

The steps for each kind of job are in `references/`. Read the one the job needs:

| Job | Read |
| --- | --- |
| A prototype, an option sheet, a builder, a key, a page, a dialog, a device row, a drawing, the finish | `references/recipes.md` |
| A press that changes something on the server | `references/server-actions.md` |
| A page that does not fit, a screen's scale, a design height | `references/fit-and-scale.md` |
| An equipment Overview, a process-port sample or a composition card | `references/equipment-overviews.md` |

## The kit (`client/gui/common/kit/`)

Builders, tests and the render tool use the Minecraft-free part. `KitDoor`, `KitWidgets`, `GuiCanvas`, `SkinButton`
and `SkinField` hold Minecraft classes and belong to the screens.

- `Column.place(rows, x, y, width, measure, Column.Metrics.COMPACT)`. Rows: `Group` (a framed function group under a
  plate), `Line`, `Paragraph`, `Choice` (a mark and a title, an action key), `Field` (an entry), `Reading` (a meter),
  `Words` (a reading in words, its window under its label),
  `Buttons` of `Button` (`latched` for a mode position, `soft` for a display key), `Selector` (a two-position rotary control), `Bar`, `Split` (a share bar
  with one legend line a share), `Gap`, `Setting` (an LCD entry with − and + steppers before its box, for values the
  player steps; its box stays in line with the other entries).
- `Skin`: `Skin.PLAIN` and `PanelSkin.LIGHT` / `PanelSkin.DARK` (the client's theme, `ClientConfig.skin()`).
- In the game: `GuiCanvas` (the canvas), `ScrollView` (a viewport with its own bar), `KitWidgets` (keeps widgets at
  their content slots and moves them as the view scrolls: no rebuild on scroll), `SkinButton` (`SkinButton.of` makes a
  column's button), `SkinField`, `KitDoor` (a door's columns: one view, one bar where the window is short, kept
  widgets, drawing and hover, `action(x, y)` for a press on a `Choice`; two columns side by side share the view and the
  bar, `layout(areas, bar, rows, m)`; used by the dialogs, the constructor, the assembly screen, the column calculator
  and the device screen), `DoorInput` (the shared input order: the help tour, `SkinField.clickOutside`, the door; the
  tour over the page, else the hint; a screen's own handlers go after it, before `super`).
- The name's entry in a title strip: `NameEntry` beside `TitleStrip` (draft, follow on tick, `renames()`, `box`, `draw`).
- A loop of fills (a shape drawn dot by dot, row by row or segment by segment) draws inside `Canvas.batch`: one draw
  call in the game, where each fill outside a batch is its own. `DrawCallTest` holds the counts; the render tools'
  `-Dcount` prints each page's draw calls.
- A dialog: title at (10, 10), column from `DialogColumns.TOP`, push buttons from `DialogColumns.footer` (two or more
  share the width, Save the primary one at the right; Done alone stands at the right; a dialog may have none). Tables
  go on the HMI glass, as the datasheet's.
- A screen with tabs (the device screen, the calculator): tabs always shown, the current one latched, a page that is
  not available yet off with its hover saying when. The constructor moves between its pages by keys instead.
- A screen with pages rebuilds its widgets only when its signature changes: what its widgets show and where they stand
  (`FluidDeviceScreen`: page, tabs, selection, button states; `EquipmentConstructorScreen`: slots and button states).

## The panel rules

1. Function groups in frames under flat plates of one or two words. Sentences go to hovers, never on the door.
2. Mount an equipment's two-position operating switch directly on the panel using the shared rotary selector, then
   show its target. A reader sees the selector at its current position. An editor sees their draft position, and the
   amber pilot means the associated command is queued. Keep it interactive while a command is queued. A latched mode
   key whose press has a meaning of its own still acts (the
   constructor's current kind opens its design; owner report 2026-10-28); `SkinButton` draws it latched.
3. Wrap labels and stack buttons to keep text legible. Put a label beside its box in two lines wherever it fits, words
   whole; only a label that needs three lines, or holds a word wider than its share, goes above its box, alone (owner,
   2026-12-09: "Put text in 2 lines when you can, this applies to all gui"). The kit breaks a ratio unit wider than
   its place at the slash, beside the box (mg/kg, kmol/min, µS/cm, m²K/kW). Keep the door free of timestamps, raw
   engine lines and duplicate status. Show the status on the message display and the engine's own line in its hover.
4. The door holds switches, set points and meters; the HMI glass (`Skin.well`) holds tables and drawings.
5. What the player types is an LCD entry (`Column.Field`); what the plant reads is an LED meter (`Column.Reading`).
6. Display keys (a unit, a basis) change what the screens show, not the plant: flat black keys (`soft`) in a tray
   engraved into the door. Push buttons (Close, Apply) stay raised. Only a key that confirms is primary (Apply, a
   dialog's Save, Solve, Build); a key that opens or shows (Datasheet, Open unit, Templates, the calculator's Save
   form) is a plain push button.
7. The theme and the units are the client's (`icheme-client.toml`, `ClientConfig`), one switch for every screen, never
   sent to the server. Controls cross the network in SI. The theme key shows a sign (`Skin.Icon.THEME`), not a word.
8. Every screen draws through the kit and the light or dark theme.
9. Every screen keeps the player's GUI scale (owner, 2026-11-07: "Preserve the player's GUI scale across IChemE
   screens"). Nothing sets it; `KitLayoutTest` fails on a `setGuiScale` call. A screen takes its size from the window
   at that scale, and what does not fit scrolls in its door. Design and render every screen at 464 by 254, and check
   it at the smallest GUI window, 320 by 240. Never size a widget from the player's GUI scale. The rule in code and
   what to do with a page that does not fit are in `references/fit-and-scale.md`.

## When the owner comments on a screen

The owner reports what they see. Find the cause in the code before you change the screen.

| The owner says | Look at |
| --- | --- |
| "cut", "cannot read" | Rule 3: wrap labels and units, stack buttons. Check a close call on a render: the tests' font is wider. |
| "align", "looks weird" | Alignment, below: boxes and units at one place. |
| "too big", "should fit", "slider", "scale" | `references/fit-and-scale.md`. Scale before a new layout. |
| "cannot click", "does nothing" | Is the key active? A latched key may still act (rule 2). Does `act` take its key? |
| "it says X, but I did Y" | The server path first (`references/server-actions.md`). The constructor's "save a design first" was a press lost on close, not a screen fault. |

Words can differ from the code's: the owner's "templates" in the constructor meant a column design. When a word could
mean two things, ask. When a fix changes what the player sees, or rests on an assumption, render the options.

## Alignment (owner: "make alignment a rule for GUI creating")

- In a column, every entry's and meter's box is `Column.BOX` (46 px) wide at one place in its row, and its unit sits
  after it in one place, `Column.UNIT` (23 px). Boxes and units stand in line down the whole column, whatever unit a
  row holds. Never size a box from its own unit or value.
- Keep units immediately after the value or entry, including long units such as kmol/min, m³/min and mm/y. A ratio
  unit wider than the place breaks at its slash onto two lines there (the default; `Group(..., wrapUnits=false)`
  keeps it whole). Use the standard place, `Column.UNIT`; widen a column's shared place only for a unit that cannot
  break so (the vessel Overviews' 24 px, for kmol and /min in the tests' font). Every group of one column takes the
  same place.
- Each label decides alone (owner, 2026-12-09): beside its box in two lines at most, words whole, where it fits; else
  above its box, wrapped to the row, while the other labels of its group stay beside. A label above its box right after
  a label beside its box starts `Column.ABOVE_GAP` (4 px) lower, so it does not read as that label's third line. Fit more labels beside by
  widening the pane or reflowing the panes, never by shortening a label. A `Gauge` group keeps one rule for its bars:
  all its labels beside the bars, or all above, so the bars start at one x.
- Buttons in a row share its width; where a text does not fit, every button of the row stacks to the full width.
- Shared frame parts come from one layout class (`client/gui/common/FluidGuiLayout`: `footer`, `softKeys`, `tabs`,
  `side`), so every page puts its keys, tabs and columns at the same places.
- Gate: `DeviceColumnTest.assertInLine(column, what)` on every case at every width the door can take (see the gates
  below).

## Stable widgets

- Keep the rows before a widget stable as values change. Controls usually precede live rows. Equipment Overview
  accessory controls sit below the fixed Readings group. The screen places widgets at a rebuild and reads texts again
  each frame.
- A widget never moves while the plant's values change (`DeviceColumnTest.aWidgetKeepsItsSlotWhileTheReadingsChange`).
- A warning that follows what the player types (no range, no size) is the column's last row, and the panel is sized
  for the rows with it, so neither the panel nor a widget moves while the player types (`DialogColumnsTest`).
- No cut text in a table either: a long name wraps in its column, its other cells on its first line. Where a word is
  wider than its column, the table stacks (the name across the glass, its other cells on the line under it).
- Entries on the glass are told apart (owner: "different lines needs some distinguishing", picked "B: bands"): every
  second entry's lines lie on a faint band (`DialogColumns.BAND`), a wrapped line on its entry's band.
- Opening a screen replays the last published snapshot; a GUI never asks for a solve (`AGENTS.md`, engine schedule).

## Gates for a column builder

As in `HeatControlColumnTest`, `DeviceColumnTest`, `DialogColumnsTest`, `ConstructorColumnTest`,
`AssemblyColumnTest` and `CalculatorColumnTest`:
- every text the builder names has its English line (`HeatControlColumnTest.Recording`, which fills lines as the
  game does; a line with no arguments, such as "Volume %", stands as written; `new Recording("gui.icheme.")` for keys
  outside `gui.icheme.fluid.`);
- at every width the door can take: rows inside the column, no text wider than its row, widgets at least 40 px, plates
  in one line, one widget per key, units whole, `assertInLine`. A door that follows the window sweeps its range in
  steps of 7 (300 to 790 in `HeatControlColumnTest` and `DeviceColumnTest`, 320 to 760 in `AssemblyColumnTest`,
  `MIN_WIDTH` to `MAX_WIDTH` in `CalculatorColumnTest`). A door of fixed width tests that width and that width less
  the bar (`DialogColumnsTest`, `ConstructorColumnTest`);
- what each kind or mode shows, for an editor and for a reader.
- `KitLayoutTest` holds the kit's own rules; `FluidGuiConsistencyTest` the frame layout; `HeatDiagramTest` checks
  that no language key is defined twice.

## Texts

- English lines in `src/main/resources/assets/icheme/lang/en_us.json` under `gui.icheme.*`. Plates and labels are
  short and written out in full: no abbreviations ("Temp.", "Top P", "ΔP", "Conv. in T", "PA 1"; owner, 2026-12-01:
  "shouldn't use simplifications in GUI"). A long label wraps beside its box or stands above it. Units, tags (CV1, the
  calculator's D1, PA1 and S1 marks) and names that are themselves acronyms (NPSH, FCC, CFB) stay. Hints say what a
  control does and end with "Then press Apply." where Apply sends it.
- Remove the keys a change leaves without a user; check with a search over `src` and `tools` first.

## Renders

From the worktree root, after `./gradlew compileJava` (and `compileTestJava` for `GuiPrototypes`, whose machine pages take `MachineColumnSamples` from the test classes):

```
java -Duser.language=en -Djava.awt.headless=true -cp "build/classes/java/main;build/classes/java/test" tools/heat-gui-renders/GuiPrototypes.java src/main/resources/assets/icheme/lang/en_us.json tmp/gui-prototypes
java -Duser.language=en -Djava.awt.headless=true -cp build/classes/java/main tools/heat-gui-renders/HeatDiagramRender.java src/main/resources/assets/icheme/lang/en_us.json tmp/heat-gui-renders
```

Both draw in the game's bitmap font from the Minecraft resources jar (`build/moddev/artifacts/`), at 464 by 254 GUI
px (the design size), and print each column's height against its view. The fluid device pages are drawn at the size a
window takes for them (`-Dwindow=2560x1440`, 1920x1080 by default; the tool prints the scale). Show the owner the
sheets (in the Claude app, with `SendUserFile`).

## Pitfalls

- In the tools, import `client.gui.common.FluidGuiLayout`: it names no Minecraft class, so a tool compiles with it
  without the game's classes on the class path.
- Tests measure with `Measure.fixed(6)`; the game font is narrower for i, l, t and k. Check close calls on a render.
- Working copies are CRLF (autocrlf): edit them with the Edit tool or line-based perl (`\r?$`), never `sed -i` or
  `perl -0`. `printf >>` appends an LF line to a CRLF file.
- Perl `s{...}{...}` breaks on an unbalanced brace in the replacement, and `$/` in a pattern is a variable.
