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
- **The hover** (the main thread's hover A). A component row's hover names that carrier's own tags on that carrier alone,
  each in its Contents row's unit; a tag with no Contents row (ammonium, acid chloride, caustic, nitrogen, asphaltene
  cores, hydrogen given) in mg/kg of the carrier. A cut's salt reads PTB on the cut's own standard volume (salt and
  hydrolysable chloride, as the whole stream's row counts both), the hydrolysable chloride beside it in mg/kg; salt and
  hydrolysable chloride are on every cut. The render's drum (the catalog's default profile, a residue cut): the naphtha cut
  crude_pc02 sulfur 0.03 wt%, salt and hydrolysable chloride 15.6 mg/kg; the residue cut crude_pc11 sulfur 3.75 wt%,
  nickel 74.4, vanadium 198.3 mg/kg, asphaltenes 19.83 wt%, resins 29.53 wt%; no metal below the residue cuts. The
  water's row leads with the free water's pH, then its dissolved tags in mg/kg of water. `FluidView.Contents.Carrier`
  carries the carrier's standard density (oil cuts) and whether it is the water, for this. A Contents row's hover gives
  its meaning; the heading's says whether the stock states its tags or reads its default contents.
- **The simulator.** The stream door's glass keeps its four phase keys (main's one row) and has the Contents under the
  phase's table, scrolling in its own bar; each component row hovers its own tags. The Results page lists the picked
  streams' Contents under their composition, one column per stream.
- **The copy.** The vessel copy, the overview card copy and the simulator stream copy carry each carrier's tags
  (`SheetClipboard.Held.tags`: per component id, kg of each tag per kg of it). The JSON adds
  `"tags": [{"tag", "compound", "kg_per_kg"}]`, in the component order. The copy hints say so.

- **The column's streams** (review correction 5a). The Operation page's composition cards have the stream's Contents under
  them, with the row hover: the feed's held stock and each product's last cycle (its newest credit's moles and the tags the
  cycle gave them), read as a stock on the contents axis (`ColumnOperation.contents`), the sour water with the column's
  sour pH. `OperationView.contents` (`Tagged`: kind, index, readings, carriers) is added by
  `FluidWorldAuthority.columnView` and crosses after the reactions in the Assembly snapshot (`icheme-27`, the batch's own
  unreleased number). Measured in `ColumnTagsTest` at tick 9000: distillate sulfur 0.094 wt%, bottoms 3.14 wt%, nickel
  46.8 mg/kg, salt 160 PTB; salt on no product but the bottoms.
- **A vessel's leaving nozzles** (correction 5b). Each leaving stream carries the stock's tags by the tag transport's donor
  rule (`TankOutlets.leaving`, set on the nozzle's `FluidView.Port` in `ViewBuilder`): per carrier and scope the stream takes
  the stock's tag per mole of the carrier in that scope (bound: every phase; dissolved: the liquids, the water's free water
  alone where there is any; acid gas: the liquids where the vessel holds liquid of the carrier, else the gas) times its own
  moles there. The committed stock and the accepted stream: no flash, no solve. An entering stream shows none (its donor
  is the line). A gas stream reads no Contents, as a vessel of gas reads none (the readings are per kg of oil or the free
  water's pH).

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

## Paste into a sheet feed (the main thread's paste A)

- `Flowsheet.Crude` appends `carriers`: tag id → component id → kg per kg of that carrier, not negative. Absent: none
  stated, today's behaviour. `FlowsheetFile` writes it as a "carriers" object under "crude". Format 2 stays: a new field
  with the old behaviour as its default needs no number (`FlowsheetFile.FORMAT`'s rule; the WP8b `targets` set the
  precedent). A reader before it keeps the object as a later field and runs the tags on the profile. FORMATS.md row
  updated; compat image `compat/flowsheet/format-2-crude-carriers.json`, `FlowsheetFileTest.aCrudeKeepsItsStatedCarriers`.
- `SheetTags.crude(model, components, crude, moles)` places a stated tag exactly, kg = kg/kg × moles × M on each carrier
  the feed holds, ahead of the factors and targets; a carrier the feed does not hold adds nothing. A tag stated and given a
  factor or a target too refuses the feed with `crude.twice` and the tag's name. A tag stated on no carrier is none of it.
- `SheetClipboard.paste`: a copy with its carriers' tags pastes them as the crude's `carriers`, labelled as the held crude
  (else by the copy's source); the held crude's factors and targets stay for tags the copy does not state.
- The feed's Crude group: a short line "N tags as copied" and, where stated cuts are missing from the feed, "N cuts not
  held"; the sentences, and the missing cuts' names, are in their hovers. A carrier the feed does not hold adds nothing.
- A stated tag on a compound that does not carry it refuses the feed (`crude.content.carrier`, the tag and the compound
  named). No cap: a stream's own tags exceed it on a trace cut (see Left). A typed value on a stated tag scales its carriers by one ratio, the split
  kept (`CrudeEntries.scaled`, bisection on the ratio); 0 clears them.
- Checked (`CrudePagesTest.aPastedStreamStatesItsTagsPerCarrierExactly`): the sample's RESIDUE (9 tags on 12 carriers)
  pasted into the CRUDE feed gives each carrier its copied kg/kg within 1e-12, and the whole crude's sulfur 2.2940 wt%,
  nickel 24.61 mg/kg and salt 67.25 PTB, the RESIDUE's own Contents within 1e-9.
- The world side stays on `FluidDeviceSpec.contents`, as before.

## Removed

The Contents tab and the Contents key: `DeviceColumn.glassKeys`, `GlassKey` and their widths; `FluidDeviceScreen`'s
phase-4 table; `DeviceMeters.contents`, `contentsStated`, `contentsKey`, `contentsOff`; `StreamContents.meters`; the
batch's wrapping phase keys in `StreamDoors` (`PHASE_KEY`, `perRow`, `rows`); `tools/heat-gui-renders/ContentsPrototypes`.
Keys removed: `fluid.phase.contents`, `fluid.phase_tab.contents`, `fluid.contents.off`, `fluid.contents.off_port`. Tests
removed or rewritten: `DeviceColumnTest` (glass keys, Contents table on the glass), `DeviceMetersTest` (the vessel's
Contents meters, moved to `ContentsTableTest`), `CrudePagesTest` (the Contents key, the wrapping keys).

Rows: hydrolysable chloride directly under salt; the free water's pH after the oil's rows.

Keys added: `fluid.contents_heading`, `fluid.contents_carrier`, `fluid.contents_carrier.line`, `fluid.contents_tag.<id>`
for salt, acid chloride, ammonium, asphaltene cores, caustic, hydrogen given, nitrogen; `flowsheet.door.crude.carriers`,
`flowsheet.door.crude.carriers_absent` (each with `.hint`), `flowsheet.crude.twice`, `flowsheet.crude.content.carrier`.

## Tests and renders

Run through the lane's init script with `--max-workers 4`. Part 1: 26 classes and `CrudePagesTest` + `CrudeUnitSampleTest`.
Hover A and paste A, from `affected.mjs select --since aef56d71f` narrowed to the tests of the changed classes:
`FormatsTableTest`, `ContentsTableTest`, `CrudePagesTest`, `DesalterDoorTest`, `SimulatorBlockTest`,
`SimulatorColumnsTest`, `FluidPacketCodecTest`, `StockContentsTest`, `DesalterUnitTest`, `FlowsheetFileTest`,
`SheetSpeciationTest`, `SheetTagsTest` (152 tests), and `holdGates CrudeUnitSampleTest` (41 tests). All pass except the two known Chinese
fits in `SimulatorColumnsTest`. `FormatsTableTest` first failed on the `icheme-27` reservation row the main 0.36.0 merge
(7a623345f) added: a row with no constant. It is now a sentence under the table, and the test passes.

Review corrections (1 to 6, 5a, 5b), from `affected.mjs select --since 5ed580dc8` narrowed to the changed classes' tests:
`FormatsTableTest`, `ContentsTableTest`, `OperationColumnTest` (a column stream's Contents and its hover), `CoolingOverviewTest`,
`CoolingOverviewDataTest`, `CrudePagesTest`, `SimulatorColumnsTest`, `DesalterDoorTest`, `AssemblyNetworkCodecTest` (the
contents on the wire), `ColumnTagsTest` (the column's streams), `FluidPacketCodecTest`, `StockContentsTest` (the donor rule
on a leaving stream), `TankOutletsTest`, `LiquidFullTankOutletsTest`, `OpenTankRuntimeTest`, `PresetContentsTest`,
`SheetTagsTest`, `DesalterUnitTest` and `holdGates CrudeUnitSampleTest`; after option A again `SheetTagsTest`, `CrudePagesTest`
and `CrudeUnitSampleTest`. All pass except the two known Chinese fits. `ColumnRunTest` left out: the column's change adds a
method the cycle never calls.

Renders in `tmp/contents-display/`, light and dark: `vessel-overview-built-drum-contents{,-minimum,-hover,-hover-light-cut,
-hover-minimum,-tall}.png` (the drum flashed by the engine with a residue cut; hovers on crude_pc11, crude_pc02 and the
water; the three outlets' Contents by `TankOutlets.leaving`), `desalter-running-{464x254,320x240}{,-desalting}.png`,
`wp8e-{464,320}{,-dark}.png`, `wp8e-door{,-dark}.png` (its last door the CRUDE feed pasted from RESIDUE on the sheet run
again: Crude group and Contents both sulfur 2.29 wt%, nickel 24.6, vanadium 65.6 mg/kg, asphaltenes 6.56 wt%, salt 67.2
PTB), `operation-compositions-contents{,-320x240}.png` (the distillate's and a residue bottoms' Contents). No number of mine
reads the column wall rates.

## Left

- Column streams: the Operation page's compositions are the solver's published fractions (`OperationView.Composition`);
  the tags live on the outlets' credits (`ColumnOperation.Credit.tags`), not on the published streams. Showing them needs
  the credits' per-carrier tags on `OperationView` and its wire. Not built in this package.
- The Results page has no row hover (its cells have no hit test).
- **Defect, not fixed here (TagSplit.split):** a dissolved tag on a cut the column's bottoms hold a trace of stays on that cut
  whole (`TagSplit` javadoc, lines 17-18), in the world's column (`ColumnOperation`), the still and the sheet alike.
  Measured on the sample's RESIDUE: salt 755.6, 42.5, 2.28 and 0.098 kg per kg on crude_pc01 to crude_pc04, at 4.1e-9,
  1.7e-7, 4.3e-6 and 1.2e-4 of the stream's mass; a trace cut's hover reads about 4e4 PTB. A transport rule: with the owner
  as options (the main thread). The paste stays exact over it: stated carriers have no cap (the main thread's option A).
- The pasted-feed render runs the sheet again; its column refuses a residue feed ("The fresh V3 acceptance audit rejected
  the converged candidate"), so only the feed's door is drawn on the new run.
- At 320 × 240 the simulator door's glass is about 110 px wide: its table cuts long names ("Asphal", "Hydrol"), as main's
  `Door.table` already cuts component names there ("Methan", "Isobut"). The device screens' cards wrap instead.
- The pasted feed's door in the render shows the Crude group on the pasted feed, beside the composition of the run before
  the paste (the render does not solve again); in game the next run solves the pasted feed.
- The Crude group's LCD reads 0.0 where the Contents table reads "<0.1" (hydrolysable chloride of a residue): the LCD keeps
  `SheetUnits.number`.
