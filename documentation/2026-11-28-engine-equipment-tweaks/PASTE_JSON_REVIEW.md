# Pasting copied JSON into a feed

The owner, 2026-11-28: "Allow pasting copied json to simulator input stream".

## Expected

- A copy made anywhere in the game, or a composition written by hand, reaches a simulator feed through the system clipboard: the player copies, opens the feed's Composition tab and presses Paste.
- The newest copy wins, whether it was made in the game or outside it.

## What the code did

- Two copies put JSON on the system clipboard: a tank's composition card (`SheetClipboard.vesselCompositionJson`) and a column stream's card (`columnStreamJson`). Both also kept the copy in the game's memory (`SheetClipboard.held`).
- Two copies kept it in memory only: a tank page's Copy (`FluidDeviceScreen.copyContents`) and a stream's Copy in the simulator (`StreamDoors.copy`).
- A feed's Paste and Paste with T and P read the memory alone. The JSON on the system clipboard was never read back, so a copy from another session, another world or a text file could not be pasted, and the two keys stood off until a copy was made in this session.

## The owner's choice

Two forms were put to the owner: (A) Paste reads the system clipboard's JSON first, and every copy writes its JSON there; (B) a separate key, Paste JSON, reads the system clipboard alone. The owner chose A.

## The change

### Reading a clipboard text (`SheetClipboard.read`)

- A text is a composition where it is a JSON object with a `components` array. Any other text (a note, a sheet, a number) is no composition, and Paste takes the game's last copy, as before.
- Each component has an `id` and one amount that every component states, preferred in this order: `mole_fraction`, `molar_amount_mol`, `molar_flow_mol_s`. A repeated id adds up.
- Read where present: `source` (else "the clipboard"), `temperature_kelvin`, `pressure_pascal`, `tags` (tag, compound, kg per kg), and a feed's `crude`, in the sheet file's own form (`FlowsheetFile.crude`, now public).
- Not read: `phases` and `solids`. A copy holds the whole composition and no solids, as the memory copy always did.
- A composition that cannot be read is refused, not passed over for an older copy: a component with no amount every component states, a negative or non-numeric amount, a blank id, a temperature or pressure not above zero, a damaged tag or crude, or a text over 1 M characters that starts as an object. The door says "The clipboard holds JSON with components this cannot read." and the feed does not change.
- An empty `components` array is a copy of nothing: Paste places nothing, as with an empty copy in memory.

### Paste (`SheetClipboard.pasting`, `StreamDoors.paste`)

- Paste takes the system clipboard's composition, else the game's last copy. With neither it says "The clipboard holds no composition.".
- What it took from the system clipboard becomes the game's copy, so the Clipboard group on the door names it.
- Paste and Paste with T and P are always active on a feed now, since the door does not read the system clipboard each frame. Their hovers say where they take from.
- The paste law is unchanged (`SheetClipboard.paste`): mapped by component id, the feed keeps its flow, a component the sheet lacks is named.

### Copy writes JSON everywhere

- `SheetClipboard.json(held, order)` writes a copy: its source, its conditions where they are numbers, each part's mole fraction, its carriers' tags and a feed's crude. `read` gives back the same composition, conditions, tags and crude.
- A stream's Copy in the simulator writes it in the sheet's component order. A tank page's Copy writes it in boiling-point order, as the composition card does.
- The simulator screen installs the system clipboard (`SheetClipboard.Board`) when it opens. The doors stay free of Minecraft classes.

### Texts (`en_us.json`)

- `gui.icheme.flowsheet.door.hint_paste`, `hint_paste_state`, `clipboard_text`, `paste_refused` and `paste_none`.

## Not covered

- Mass-basis JSON (`mass_fraction`, `mass_kg`, `mass_flow_kg_s` alone) is refused: turning it into moles needs each component's molar mass. The game's own copies always state mole fractions.
- Solids in a tank's JSON are not pasted, as before.
- A JSON object with no `components` (a feed cut from a sheet file, say) is no composition: Paste lays the game's last copy, and only the message's source name shows it.
- The door's Clipboard group shows the game's copy, not the system clipboard's text, until a paste takes it.

## Tests

- `SimulatorBlockTest`:
  - `aCopysJsonReadsBackToTheSameComposition`: a feed's copy with crude and tags, and a column's copy, through JSON and back.
  - `aClipboardTextIsACompositionOnlyWhereItNamesComponents`: other text passes over; hand-written JSON reads; nine damaged forms are refused.
  - `aFeedsPasteTakesTheSystemClipboardsJsonFirst`: the door through a test clipboard, covering JSON first, a note leaving the game's copy, hand-written JSON, a refused composition, Copy writing JSON, and nothing anywhere.
  - The existing `aFeedsDoorCopiesPastesAndSaysWhatItLeftOut` runs with no system clipboard installed, as before.
  - The said-keys list gains the five new keys, so a missing English line fails.
- `ContentsTableTest.aCardsJsonReadsBackAsTheCardsCopy`: a tank card's JSON (inventory, stream, and a stream of nothing, which writes no mole fractions) reads back as the card's own copy, with its conditions and tags. `read` is public for it.
- `affected.mjs select --since ff37f440a`, less `LanguageFilesTest` and `UnitTextTest` (they wait for the translation commit): 280 result classes, 1801 tests, in `test`, `equipmentGates` and `holdGates`. One fails, `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`: every door fits in Chinese, but the two new Paste hovers (`door.hint_paste`, `hint_paste_state`) have no `zh_cn` line until the translation commit.

## Not verified

- Not seen in game: the system clipboard through `Minecraft.keyboardHandler`, and the hovers.
