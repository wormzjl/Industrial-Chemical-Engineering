# Catalyst shop screen review (C1.6 and C2)

Branch `claude/catalyst-shop-screen`, from the batch head `7065cd203`, 2026-12-21. C1.6 is the shop's Test run. C2 is the shop's screen, option A of `CATALYST_SCREENS_PLAN.md` 3.2. This package takes no protocol number. Its one wire change, the shop's design list, joined `icheme-43` by the main thread's word (see "The saved designs").

## What was built

| Part | Files | What it does |
|---|---|---|
| C1.6 trial | `science/reactor/CatalystTrial` | Builds the three standard feeds from the catalog's cuts. Tests a design on one reference zone: one `BedSolve` on the fresh sulfided catalyst, then its `BedLife` over 20 000 h in 500 h steps. A refusal of the design or of a solve becomes `Refused(reason)`. |
| C1.6 runner | `client/gui/common/CatalystTestRunner` | Runs the test in the form of `SimulatorRunner`: a low-priority daemon thread that runs one test at a time. It publishes each feed's outcome as it comes. An edit (`cancel`), a new run or `close` stops the run at its next checkpoint and drops what it had. The runner reads and writes no process state and sends no packet. |
| C2 column | `client/gui/common/CatalystShopColumn`, `CatalystShopDraft` | Builds the rows of the four pages and fixes the frame's places. The draft holds the entries as typed and reads them back into a design. A draft loaded from a design reads back equal to that design, so copied items stack. A refusal names its field and is the column's last row. |
| C2 glass | `client/gui/common/PelletGlass` | Draws the pellet's section in all five forms, with the rim the free metals reach. Draws one pore to scale beside a 0.8 nm sulfur compound, a 1.5 nm free metal and a 5 nm asphaltene. Draws a table of properties on bands, then the sites against the reference as bars. Also draws the Test page's stacked entries. |
| C2 screen | `client/gui/screens/inventory/CatalystShopScreen`, `CatalystShopMenu`, `CatalystShopGeometry` | Puts the pages on `KitDoor`, `KitWidgets` and `DoorInput`. A press shows "Waiting for the shop's answer" until `menu.answer()` changes. The slots are inactive on Design and Test and stand in one block under the tabs. |
| Renders | `tools/heat-gui-renders/CatalystShopRender` | Draws the shipped code for `-Donly=catalyst-shop-built`. Option B's sheet left `CatalystScreenOptions`. |

## The three feeds and the reference bed

Each feed is made of the cuts `crude_pc01..12` by boiling range. A cut whose range lies inside the feed's range counts whole. A cut that crosses an end counts by the share of its range inside. Every counted cut is one unit of mass, and no assay is read. Each cut carries its own record's contents (`MaterialCatalog.contentProfile`). The hydrogen is pure.

The reference bed is one zone, 7 m high and 1 m across: 5.50 m³, full of the design's catalyst.

| Feed | Cuts (mass shares) | Standard density | Sulfur | Nitrogen | Nickel + vanadium | Temperature | Pressure | Space velocity | Hydrogen | Oil | Hydrogen flow | Liquid flux | Wetting |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Diesel, 250 to 370 °C | 5 .253, 6 .407, 7 .341 | 870.4 kg/m³ | 0.955 wt% | 367 mg/kg | 0 | 340 °C | 60 bar | 1.5 /h | 250 Nm³/m³ | 1.994 kg/s | 25.55 mol/s | 2.54 kg/m²s | 0.96 |
| Vacuum gas oil, 370 to 550 °C | 7 .075, 8 .463, 9 .463 | 923.1 kg/m³ | 1.958 wt% | 1490 mg/kg | 0 | 370 °C | 100 bar | 1.0 /h | 500 Nm³/m³ | 1.410 kg/s | 34.07 mol/s | 1.80 kg/m²s | 0.83 |
| Atmospheric residue, above 370 °C | 7 .031, 8 to 12 .194 each | 970.1 kg/m³ | 3.000 wt% | 3792 mg/kg | 179.6 mg/kg | 380 °C | 150 bar | 0.3 /h | 800 Nm³/m³ | 0.444 kg/s | 16.35 mol/s | 0.57 kg/m²s | 0.53 |

The reference catalyst (`nickel_molybdenum_1994`), from `CatalystTrialTest`, with the bed held at each feed's temperature:

| Feed | Sulfur removed | Nitrogen removed | Metals removed | Free metal effectiveness | Sulfur removed after 2000 h | Spent |
|---|---|---|---|---|---|---|
| Diesel | 95.5 % | 83.7 % | none in the feed | 0.91 | 90.5 % | not in 20 000 h |
| Vacuum gas oil | 91.8 % | 71.3 % | none in the feed | 0.76 | 86.4 % | not in 20 000 h |
| Atmospheric residue | 98.2 % | 93.1 % | 73.3 % | 0.67 | 94.3 % | not in 20 000 h (see open item 1) |

A test costs 41 bed solves a feed: the fresh bed, then one solve every 500 h to 20 000 h.

The residue removes more of its sulfur and nitrogen (98.2 % and 93.1 %) than the diesel does (95.5 % and 83.7 %). Its space velocity is 0.3 /h against the diesel's 1.5 /h, so it spends five times as long in the bed (7.3e6 against 1.4e6 in `Wear.Conditions.residence`), at 380 °C against 340 °C. A first assertion that the diesel's sulfur goes more easily failed on this. It was replaced: the conditions differ, and physics forces no such order at them.

## Values taken here (open to veto)

1. **The test bed is held at the feed's temperature, as a pilot reactor in its furnace is** (`CatalystTrial.Held`: the engine's phases, no rise). The first run used one adiabatic zone with no quench. Its outlets reached 371, 464 and 518 °C, and the residue went above the supports' 500 °C limit. Every reading came out near full removal (residue 99.999999 %), so the test could not tell designs apart. The form is the one `BedSolveAnchorsTest.Isothermal` uses. This is not a temperature mode in a unit: the reactor's own bed stays adiabatic.
2. **The bed is 7 m high, the largest zone.** The liquid's flux is space velocity × height × density, so the diameter cancels. A 2 m bed wetted the residue's pellets at 0.34. At 7 m the wetting is 0.96, 0.83 and 0.53.
3. **"Effectiveness" is the free metal's** (the 1.5 nm class, `Wear.Pass.effectiveness()[0]`), labelled "Free metal effectiveness". The bed solve exposes no sulfur effectiveness. The plan's wording differs.
4. **The screen's size:** the image is the window less 16 px, between 304 × 224 and 464 × 254.
5. **Compact pane:** under 441 px of width, the Design and Test pages show the door or the glass, one at a time, behind the keys "Entries" and "Pellet" (or "Results"). This is the equipment Overviews' compact rule. A glass beside the 190 px column needs 216 px (`GLASS_LEAST`): the 62 px pellet, its gap, and the pore with its widest label, "Sulfur compound 0.8 nm" (about 130 px). At 304 px it would be 79 px.
6. **Fixed slots:** a container slot keeps the place its menu gave it (`Slot.x`/`y` are final). The Input and Output groups and the inventory therefore stand at the left under the tabs on Make and Regenerate. The controls stand to their right.
7. **"Metals reach" before a test:** the rim is not drawn, and the table's row "Metals reach" reads "Run a test". After a test, the rim's depth is the free metal's effectiveness in the atmospheric residue's test.
8. **The count is a typed entry, "Items", 1 to 64.** At 304 px the Make column is 104 px wide. A stepped setting there lays its − key over its + key: the kit reserves a 23 px unit suffix on every row and refuses a narrower one, and `Column.labelled` clamps the − key to the row's left edge. A bad count is refused on the column's last row with the shop's own text.
9. **A reader may run the test.** It touches nothing. Every other key that edits a value or asks the shop is inactive for a reader.
10. **The door keeps its bar's room in every state** (`CatalystShopColumn.tallest`), so a press, a wait or an answer never narrows the column under its widgets. On Make and Regenerate the lines whose length varies (the design's name, the input in words) stand under the keys. A press or an answer scrolls the column to its last row. A tab press clears the last answer.

## Where the plan and the code differ

- The plan's "Effectiveness" column is item 3 above.
- The plan's Make page has a name entry (CATALYST_REACTOR_PLAN 9.1). The design's name is edited on Design, and Make shows it.
- C2.4's "a press sets a waiting flag": the screen compares `menu.answer()` by identity, because C1.5's `Answer` carries no sequence.
- The plan names no saved-designs list on the screen, and no C1.5 packet carried the shop's designs to the client. The main thread chose option A on 2026-12-21; see the next section.

## The saved designs (the main thread's option A, 2026-12-21)

- The menu's opening data carries the shop's designs after its position: at most 32 names and designs, each design through `CatalystDesignCodec`.
- `CatalystShopNetwork.Designs` (S→C) carries the list again after every accepted Save and Delete. It goes to each player whose open menu is that shop's, on that player's own container. The block entity still has no update tag.
- A list over 32 entries, or an entry `CatalystDesign.checked` refuses, fails `writeEntries` and `readEntries` alike (`CatalystShopNetworkCodecTest`).
- The number stays `icheme-43`, which has not left the batch branch; S1 holds `icheme-44` and W2 `icheme-45` on their branches. The pins keep their value; their comments, the `NetworkProtocol` javadoc and the FORMATS rows say so.
- On the Design page, the group "Saved designs" stands under the widgets, since its length varies. A press on a name loads that design into the draft. "Delete design" removes the saved design that has the draft's name.
- The GameTest records what the server sends through `CatalystShopNetwork.sendThrough`, since NeoForge's `FakePlayer` drops every packet (its `FakePlayerNetHandler.send` is empty; read in the 21.1.219 sources). It asserts that a Save sends the answer and then the list, that a Delete does the same, and that a refused Delete sends the refusal alone.
- At 320 by 240 (304×224 image), Make fits whole with its answer. Regenerate's column is 154 px in a 132 px view, and Make's is 151 px while it waits, so the last row lies below the fold there. A press scrolls the column to its end, so the answer shows.

## Tests and runs

- New: `CatalystTrialTest` (3), `CatalystTestRunnerTest` (2), `CatalystShopColumnTest` (6). All 11 pass.
- `affected.mjs select --since 7065cd203`, run after the three commits, gave 627 `PICK` lines and no `FULL` line. Most come from `en_us.json`, which most text tests read. `LanguageFilesTest` and `UnitTextTest` were left out, as the batch rules say, which left 625 lines: 461 class filters and 100 method exclusions for `test`, 5 and 19 for `holdGates`, 19 and 21 for `equipmentGates`. One run with `--continue` gave 488 result classes and 3134 tests: 0 failures, 0 errors, 0 skipped.
- After the review fixes (`17df09a50`), `select --since 81261b436` gave 51 `test` lines, no `FULL` line: 47 classes, 283 tests, all pass.
- After the sender and the tighter tests: `CatalystShopColumnTest` (with a 32-design list) and `CatalystShopNetworkCodecTest` (the refused entry now decoded unconditionally) pass, 10 tests; GameTest batch `catalyst`, run id `catalyst-sends`: 3 of 3 passed. Then `select --since 30cda17a9`: 25 `test` lines, no `FULL`: 25 classes, 99 tests, all pass.
- After the design list (`70e245f5c`), `select --since 47735662b` gave 630 lines (566 `test`, 24 `holdGates`, 40 `equipmentGates`; `en_us.json` changed), no `FULL`: 483 classes, 3155 tests, all pass.
- After the design list: `CatalystShopColumnTest` and `CatalystShopNetworkCodecTest` pass (10 tests); GameTest batch `catalyst` with the Save-then-list assertion (run id `catalyst-designs`): 3 of 3 passed.
- GameTest batch `catalyst` (`runFluidGameTestServer -PfluidGameTestBatches=catalyst -PfluidGameTestNamespaces=icheme_fluid_test -PfluidGameTestRunId=catalyst-screen`, a fresh world): all 3 required tests passed. The run covers the menu's slot classes and the network's burn constants.

## Renders

Light and dark, scrolled to the column's end, in `tmp/shop-screen/renders/`. Each sheet is `catalyst-shop-built-<case>-<size>.png`. The cases are design, untested-glass, design-picking, test-running, test-done, make, make-waiting and regenerate, plus design-glass at 304x224. The sizes are 464x254 (the design size), 441x240 (the narrowest screen that keeps the glass beside the column) and 304x224 (the 320 × 240 GUI window less its 8 px margins).

## Open items

1. **The pore-mouth fill levels off below "closed" (measured; the cause is a candidate).** On the residue held at 380 °C, the reference catalyst's mouth fill was 0.22 at 2000 h, 0.68 at 8000 h, 0.946 at 12 000 h, and still 0.946 at 20 000 h. Over the same span its sulfur removal fell from 98.2 % to 24 %. `Regeneration.spent` (fill ≥ 1 − 1e-9) therefore never fires: the Test page says "Not in 20 000 h", and the shop would regenerate this catalyst. The adiabatic first run (518 °C) did close the mouth: fill 1.0 by 4000 h. Candidate cause, read but not run alone: `Wear.java` lines 82 and 91 take the metals' effective diffusivity from `activity.mouthPore()`, so removal, and the deposit laid in the mouth, slow as the mouth narrows. Below some temperature they may approach the closure without reaching it. The law is K2's, so whether a nearly closed mouth counts as spent is for the main thread or the owner. No run shows the "Spent after" column filled, so its text "%s h" has no demonstrated case.
2. The item texture and the shop block's model are still placeholders.
3. No in-game check.
4. A follow-up in the shared kit: `Column.labelled` places a setting's − key at `max(x, box.x − STEPPERS)`, so on a row narrower than about 105 px the two keys overlap. Nothing else in the repository uses a setting that narrow today.
