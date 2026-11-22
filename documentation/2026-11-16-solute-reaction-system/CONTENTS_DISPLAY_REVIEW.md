# Contents under the composition, the hover and the copy

Package 2 of the 2026-11-22 brief. The owner's words: "For the tags display, instead of creating new tab, show the whole
stream content below the composition. When mouse-over a psuedocomponent, show its specific tags. The copy function should
copy tags as well."

## What a player sees

- **Under the composition.** A card of a stock's own material has the whole stream's Contents under its component rows,
  under a "Contents" heading: a vessel's inventory, a line's stream (a pipe's, a filter's or a heat side's junction), and a
  generator's feed. The rows are the vessel's Contents rows as before: sulfur, nickel, vanadium, asphaltenes and salt where
  it holds an oil, the free water's pH where it holds free water; resins, the acid number, hydrolysable chloride, coke fines
  and the cracked share only above 0. Fixed units (wt%, mg/kg, PTB, mg/g). A positive value below the shown resolution
  reads "<0.1", not "0.0".
- **The hover.** A component row's hover names that carrier's own tags, each in its Contents row's unit, on that carrier
  alone (the heavy cut: sulfur 2.70 wt%, nickel 45.0 mg/kg, vanadium 120.0 mg/kg, asphaltenes 11.00 wt%). Salt on one
  carrier, and a tag with no Contents row (ammonium, acid chloride, caustic, nitrogen, asphaltene cores, hydrogen given),
  reads mg/kg of the carrier: its PTB needs the oil's volume. The water's row names its dissolved tags. A Contents row's
  hover gives its meaning; the heading's says whether the stock states its tags or reads its default contents.
- **The simulator.** The stream door's glass keeps its four phase keys (main's one row) and has the Contents under the
  phase's table, scrolling in its own bar; each component row hovers its own tags. The Results page lists the picked
  streams' Contents under their composition, one column per stream.
- **The copy.** The vessel copy, the overview card copy and the simulator stream copy carry each carrier's tags
  (`SheetClipboard.Held.tags`: per component id, kg of each tag per kg of it). The JSON adds
  `"tags": [{"tag", "compound", "kg_per_kg"}]`, in the component order. The copy hints say so.

A port's accepted sample (a vessel's nozzle) shows no Contents: the view states no tags for it. The tags move by the donor
rule per carrier and scope (a dissolved tag with the liquid only), so a whole-stock ratio laid on a gas outlet would be wrong.

## Data

- `StockContents.carriers(axis, stock)`: each carrier above `TRACE` of the stock's mass that carries a tag, kg of each tag
  per kg of it, the default contents where the stock states none (as `of` reads them). Account tags stay out.
- `FluidView.Contents` appends `carriers` (component id and its tags), bounded by `MAX_CARRIERS` 512 and `MAX_TAGS` 64 in the
  record's constructor; the live JSON's bytes are bounded by `Wire.count` (`MAX_LIVE_JSON_BYTES`). A missing field reads
  none. Display data: no protocol number of its own (FORMATS.md, the `icheme-27` paragraph).
- `TankOutlets.contents(axis, node, components)` fills them; `ViewBuilder.contentsNode` gives contents to a vessel, a
  generator and now a junction. Read at the island's bucket from the committed stock: no flash, no solve.
- Simulator: `StreamContents.contents(model, stream)` builds the same view from a solved stream's tags.
- Conservation: summed back over the oil's carriers, the carriers' sulfur gives the whole stream's within 1e-6
  (`StockContentsTest.eachCarriersOwnTagsSumToTheWholeStreams`).

## Paste into a sheet feed

`Flowsheet.Crude` cannot hold per-carrier contents: it keeps one factor per tag on the default profile and per-kg-of-oil
targets for the heaviest-cut tags. A copied stream whose tags no longer follow the profile's shape (after a column split,
desalting or coking) cannot paste exactly. Options sent to the main thread (Flowsheet and SheetTags are the other
sub-thread's hot files):

- A: append `carriers` (tag → component → kg/kg) to `Flowsheet.Crude`, written as a "carriers" object under "crude";
  `SheetTags` places those tags exactly, before the factors and targets. A FORMATS row and a compat case.
- B: no format change; the paste sets factors and targets so each tag's total is exact, the split over cuts the profile's.

Not built until the decision. Today a paste carries the copied feed's crude where the copy came from a feed, as before.

## Removed

The Contents tab and the Contents key: `DeviceColumn.glassKeys`, `GlassKey` and their widths; `FluidDeviceScreen`'s
phase-4 table; `DeviceMeters.contents`, `contentsStated`, `contentsKey`, `contentsOff`; `StreamContents.meters`; the
batch's wrapping phase keys in `StreamDoors` (`PHASE_KEY`, `perRow`, `rows`); `tools/heat-gui-renders/ContentsPrototypes`.
Keys removed: `fluid.phase.contents`, `fluid.phase_tab.contents`, `fluid.contents.off`, `fluid.contents.off_port`. Tests
removed or rewritten: `DeviceColumnTest` (glass keys, Contents table on the glass), `DeviceMetersTest` (the vessel's
Contents meters, moved to `ContentsTableTest`), `CrudePagesTest` (the Contents key, the wrapping keys).

Keys added: `fluid.contents_heading`, `fluid.contents_carrier`, `fluid.contents_carrier.line`, `fluid.contents_tag.<id>`
for salt, acid chloride, ammonium, asphaltene cores, caustic, hydrogen given, nitrogen.

## Left

- Column streams: the Operation page's compositions are the solver's published fractions (`OperationView.Composition`);
  the tags live on the outlets' credits (`ColumnOperation.Credit.tags`), not on the published streams. Showing them needs
  the credits' per-carrier tags on `OperationView` and its wire. Not built in this package.
- The Results page has no row hover (its cells have no hit test).
- At 320 × 240 the simulator door's glass is about 110 px wide: its table cuts long names ("Asphal", "Hydrol"), as main's
  `Door.table` already cuts component names there ("Methan", "Isobut"). The device screens' cards wrap instead.
- The paste decision above.
