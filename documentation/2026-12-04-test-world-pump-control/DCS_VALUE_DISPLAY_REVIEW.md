# DCS value display: review

Brief B of batch 2026-12-04-test-world-pump-control. The owner (2026-12-06): "value display on screen. With the screen now
connected to the DCS display, move this feature to the DCS directly."

## 1. What was there

- On main (`8efd36f9f`) a display wall had its own settings: a layout (`SHEET_READINGS`, `SHEET_CALLOUTS`, `PANES`), a
  title and up to 8 readings drawn as readouts.
- On this batch a wall mirrors its linked DCS console's current page. Codex removed the wall's own settings chain in
  `85ffc7cb4`. The saved `wall.layout`, `wall.title` and `wall.readings` stayed in the control store (format 7), drawn by
  nothing.
- A console already saves `trends`, up to 8 recorded readings, which its Trends page plots and its Flowsheet panel lists
  under Recorded.

## 2. Options and the owner's pick

An option sheet drew three places at 464 by 254 and 320 by 240, light and dark, nothing picked and an instrument picked,
with the linked wall at 5 by 3 and 2 by 1 panels:

- A, a strip on the glass (the old layout A);
- B, callouts at the sensors (the old layout B);
- C, meters in the panel, with a Values key below 600 px.

There were two ways to pick the readings: reuse Record, or keep a list of the console's own. There were three proposals
for the wall's old facts: keep them inert, carry them once into the console's list, or remove them.

**The owner picked A, the readings picked by Record, the wall's facts kept inert.** The option tool was removed after the
pick (`tools/heat-gui-renders/README.md`, History).

## 3. What was built

- `ValueStrip` (new, `client/gui/control`, no Minecraft class) draws the values.
  - **On the console:** a strip 120 px wide at the glass's left, under the zoom keys. Each reading gets a 22 px readout:
    its tag and value over its span's bar, red in an alarm. Where the readings do not all fit, the last slot says
    "and n more". At 464 by 254 and at 320 by 240 the strip holds 3 readouts and the "more" line.
  - **When it shows:** while it leaves the sheet at least 150 px beside it. It gives way while a pick's panel shows at
    464 by 254 and 320 by 240. At 944 by 524 it stays beside the panel.
  - **On the wall:** the old layout A readouts (`WallPainter` at `8efd36f9f`) in a strip at the right, a third of the
    wall and at most 158 px wide. Each readout is as large as its share of the height allows.
- `ControlFlowsheetPage`:
  - draws the strip after the glass;
  - a press on a value picks its instrument and brings its bubble to the middle;
  - sets `PlantGestures.inset`, so that Fit and centring work right of the strip. `cover()` takes the inset from the recorded list (`valuesShow`), so the opening fit already leaves the strip's room, and `drawGlass` uses the same test;
  - the viewport it tells a wall (`displayFrame`) and a restored frame use the same room.
- `PlantGestures` gains `inset(px)`, a left inset of the room that `fit` and `centre` use.
- `WallPainter.mirror`:
  - on a Flowsheet page, draws the sheet left of the strip and the strip at the right;
  - adds `Kind.READOUT` hits, which the look line reads (`DisplayWallClient.line`: tag, name and value).
  - The blink's off phase draws an alarmed readout as acknowledged (`DisplayWallTextures`).
- `WallView` gains `values`. `WallViews.readouts` reads the rows: alarm word and tone from the view's alarms, a muted value
  with no signal, the gone word for a reading no longer on the network, a bar where the row has a span.
- `ControlPublication`:
  - a Tags row appends `span` where the instrument has one (a level's height);
  - the console's Flowsheet view's `recorded` rows are now the recorded readings' whole Tags rows (`values(root)`);
  - a linked wall's Flowsheet view appends the same list as `values`.
  - All three are display-only, so there is no protocol change (owner rule 2026-11-18). No saved field changed and no
    corpus image is needed.
- `en_us.json`: `control.flowsheet.values.more`, plus the Recorded and Record hints, which now say where the values stand.

**The values ride the snapshot on the engine's schedule.** Opening the page replays the cached view; nothing forces an
update.

## 4. Tests and renders

Tests: see section 6.

New or extended tests:

- `ValueStripTest`: where the strip shows at the three sizes, its slots and the "more" line, a press's slot, texts whole
  in their slots, fit and centre right of the inset.
- `WallViewsTest.theValuesReadTheRecordedRowsInOrderWithTheirAlarmsAndSpans`.
- `WallPainterTest.theLinkedWallDrawsTheConsolesValuesInAStripAtItsRight`, at 5 by 3 and 2 by 1.
- `ConsoleValuesTest`.

Renders (`ControlPrototypes -Donly=dcs-flowsheet`, shipped classes):

- `16-shipped-flowsheet-values-<size>.png` and `16-shipped-flowsheet-values-instrument-<size>.png`, at 944 by 524,
  464 by 254 and 320 by 240, light and dark;
- `16-shipped-flowsheet-values-wall-5x3.png` and `-2x1.png`.

They are in the worktree's `tmp/dcs-value-display/shipped/renders/`.

## 5. Calls of mine, open to the owner's veto

- The strip's size: a fixed 120 px width, so the sheet never moves as values change, and 22 px slots with the bar.
- The strip gives way below 150 px of sheet.
- A wall shows as many readouts as fit, with no "more" line: a 2 by 1 wall shows 4 of 5, as the old wall did.
- A press on a value picks the instrument.
- The wall shows the values only while its console shows the Flowsheet page, because the wall mirrors that page.
- A bar shows only where the instrument reports a span, today a level gauge (its height). Other readings show no bar.

## 6. Results

**Pass 1** at `6becd2da0`: `select --since 39dec1673`, 505 `PICK` lines less `LanguageFilesTest` and `UnitTextTest`.

| Task | Tests | Failed | Notes |
| --- | --- | --- | --- |
| `holdGates` | 50 | 0 | |
| `equipmentGates` | 151 | 0 | |
| `test` | 1614 | 2 | 1 skipped; 263 of 362 classes ran |

- **The two failures:**
  - `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, known; it waits for the translation commit.
  - `ValueStripTest.aConsoleReadoutShowsItsTagAndValueWholeAndTheMoreLineInItsSlot`. Its stand-in text for "and n more"
    (the key and the number, 31 characters) was wider than the slot. The test now fills the English line as the game
    does; the code is unchanged.
- **The 99 classes that did not run:** a test executor's JVM crashed in HotSpot's C2 compiler (`ShouldNotReachHere`,
  `type.cpp:1283`, while compiling `Stills::arrive`; JDK 21.0.11), so its classes never ran. This is not from this change.
  The crash logs are in the worktree's `tmp/dcs-value-display/`.

**Pass 2:**

- **What ran:** the 99 classes that did not run, plus `select --since 6becd2da0`'s 19 `PICK` lines (with the fixed
  `ValueStripTest`).
- **`test`:** 112 classes, 582 tests, 0 failed.
- **`holdGates`:** 4 tests, 0 failed.

**GameTests:** `runFluidGameTestServer -PfluidGameTestBatches=display-wall,dcs-console`, all 10 passed.

**Pass 3:** after the opening-fit fix in `ControlFlowsheetPage`, `select --since 7cc676f75`'s `PICK` lines: `test` 18 classes, 47 tests, 0 failed; `holdGates` 4 tests, 0 failed. `select` skips the GameTests (nothing they load changed).

The render tool's sample bubbles now read the same rows as the strip, as in the game: `host.reading` and `WallViews.value` format alike, and both take the same sensor reading.

## 7. Open

- Nothing covers the linked view's `values` end to end in a world. `ConsoleValuesTest` covers the rows, and
  `WallPainterTest` and `WallViewsTest` cover the client.
- Nothing of this has been seen in a game client.
