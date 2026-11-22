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

## The even re-spread

The owner approved it on 2026-11-22: option A in `TagSplit.split` and in a vessel's stranding rule.

**Expected.** Salt and hydrolysable chloride are dissolved brine and crystals (`DISSOLVED`, stranded `HEAVIEST_CUT`,
distribution `even`). No boiling range carries them: the oil phase carries them as a whole. At entry they stand at the
same kg per kg on every cut (`ContentProfile.even`). Any liquid that keeps them must hold them evenly again over its
cuts, weighted by each cut's mass. On the sample's RESIDUE every cut reads the same salt per kg, and the whole stream stays
at 67.25 PTB.

**What the code did.** `TagSplit.split` kept a dissolved amount on its own cut wherever the bottoms held any moles of that
cut. A cut the bottoms hold a trace of kept a share sized to the feed's moles of it. On RESIDUE (salt in kg per kg of the
cut, the cut's mass share of the stream in brackets) this gave:

| | crude_pc01 | crude_pc02 | crude_pc03 | crude_pc04 | crude_pc05 to pc12 |
|---|---|---|---|---|---|
| before | 755.6 (4.1e-9) | 42.5 (1.7e-7) | 2.28 (4.3e-6) | 0.098 (1.2e-4) | each its own |
| after | 1.24423e-4 | 1.24423e-4 | 1.24423e-4 | 1.24423e-4 | 1.24423e-4 each |

A trace cut's hover read about 4e4 PTB. `TagTransport.strand` moved an amount only off a carrier with no liquid, so a
vessel kept the same skew wherever a cut was almost all vapour.

**What changed.**
- `TagModel.cutMassWeights(t, moles, into)` sets each weight to moles × molar mass, for each cut that carries the tag and
  holds moles; every other carrier gets 0.
- `TagModel.spread(amount, weights, into)` gives each carrier `amount × w / W`. The last weighted carrier takes the
  remainder, never below 0. With no weight it returns false and changes nothing. Both helpers are pure and allocate
  nothing.
- `TagSplit.split`, for a `DISSOLVED` tag that is no account and is spread `even`: the positive amounts on every carrier
  (the cuts, the water, a compound that is no cut) are pooled. The pool goes on the bottoms' cuts by their mass. A debt
  stays by the dissolved rule. With no cut of the bottoms that carries the tag, rule A applies as before.
- `TagTransport.strand`, for such a tag stranded `HEAVIEST_CUT`: it pools the amounts on every cut and on every carrier
  with no liquid. It does not take the water's amount while the water holds liquid (the brine), nor a pure compound's
  that holds liquid. The pool is spread over the cuts that hold liquid, by their liquid mass. The pass allocates one
  scratch row and reuses it for every vessel. With no such cut nothing moves.
- No cap, field, format or wire change.

`DesalterUnit.land` and the salt law take one uniform share off every oil carrier, so their totals do not depend on how
the salt is placed. The whole RESIDUE reads 67.248 PTB before and after (`PASTE_A`).

**Moved pins** (old, then new, with the bound):

| Pin | Old | New | Bound | Why it moved |
|---|---|---|---|---|
| `TagSplitTest.eachTagClosesAndTakesItsWay`: salt on the bottoms | 4.000e-3 kg on pc11 | split between pc05 and pc11 by the bottoms' cut mass, the same per kg | 1e-18 abs, 1e-12 rel | salt is pooled and spread, not kept on the heaviest cut |
| `TagTransportTest` 9: salt stranded from the water | 1 kg on pc11 | `M11 / (M05 + M11)` on pc11, the rest on pc05 | 1e-15 | spread over the cuts with liquid by their mass |
| `TagTransportTest` 15: salt made by caustic | `reacted` on pc11 (the chloride's carrier) | `reacted` over pc05 and pc11 together (pc11 holds 2.5e-4 of 1e-3) | 1e-15 | the per-(tag, carrier) closure for salt is restated per tag over the oil's cuts |
| `crude_contents.json`, T-101 bottom carbon steel | 0.4127327343385511 mm/y | 0.41273273021111645 mm/y (-1.0e-8 relative) | 1e-9 relative (`SampleMaterialsTest`) | through the loop's closure, below (candidate, not confirmed) |
| `crude_contents.json`, T-101 top pH and top rate | 0.9412112003843964, 14.356417652321628 | 0.9412112003843963, 14.356417652321632 | 1e-9 | rounding (1 and 2 ulp) |

**Why the bottom rate moved.** The rule keeps every total, so a move of 1e-8 is not rounding. The findings, by label:
- **Measured:**
  - On the new code the sheet's one loop tears S-9 (T-101's bottoms, which go to E-101's shell and heat the crude on its
    way to H-101 and T-101). The tear closes in 3 passes: the largest move is 4.29e-2 on pass 2 and 6.96e-7 on pass 3.
  - The bottom spot's digest reads T 571.8233610624 K, sulfur 2.29404 wt% and acid 0.45686, dry and with no pH.
  - The rate is bit-identical between this step and the holdup weight (0.41273273021111645), although that step moves the
    per-cut salt by up to 20 times. So the per-cut values of salt and hydrolysable chloride do not reach the rate.
- **Read:**
  - No consumer in the loop turns per-carrier salt or hydrolysable chloride into moles or temperature. E-101's and
    H-101's side reactions change tags only, and their heat is booked on the report.
  - The particle viscosity reads asphaltenes and cores only. The bottom digest reads moles, temperature, and sulfur and
    acid per carrier.
  - The one reader of each (tag, carrier) amount is `FlowsheetSolver.tagsClosed` on the tear: each amount must move by at
    most 1e-4 of its tag's flow, judged where it is above 1e-12 of its carrier's mass.
- **Candidate, not confirmed** (the old pass count was not measured, and no run of the old commit was made):
  - Under the old rule the tear took one pass more, and that extrapolated pass moved the composition by about 1e-7 and
    the rate by 1e-8.
  - The old rule allows such a failure (`f61e70a6e`, `TagSplit` lines 51-53): a dissolved amount stays on its cut only
    while `bottom[c] > 0`, else it goes to the heaviest cut. A trace cut whose bottoms moles are exactly 0 on one pass and
    above 0 on the next sends its whole salt between the heaviest cut and itself. Under the old rule that is a large share
    of the tag (crude_pc01 held 2.5 % of RESIDUE's salt), far above 1e-4 of the tag's flow.
  - Whether a trace cut's bottoms moles cross 0 between passes was not measured.

The recording was written again with `recordCrudeContents -Pwrite` (`tools/tutorial-recordings/README.md`). Tolerances
are unchanged. No certificate or held-seed replay reads salt per carrier: `CertifiedReactionsTest` passes, and no hold gate
was selected.

**Tests.** New: `TagSplitTest.anEvenTagStandsEvenlyOnTheBottomsCutsWhateverTheirTrace` and
`TagTransportTest.aVesselHoldsItsSaltEvenlyOverItsLiquidCutsAndTheBrineKeepsItsOwn`. They check:
- a trace cut (1e-9 of its moles) reads the same salt per kg within 1e-12;
- the total equals the pooled amount to the bit;
- the water's salt joins the pool in a column, and the brine's salt stays to the bit in a vessel;
- asphaltenes, which are spread by the profile, keep today's rule.

`CrudePagesTest`'s paste test now checks that RESIDUE's cuts carry the same salt per kg within 1e-9 and that none is
above 0.05 kg/kg (`PASTE_EVEN`).

**Runs.** From `affected.mjs select --since f61e70a6e`, 81 picks: 76 `test` classes (483 tests) and `equipmentGates
EquipmentPipeReflectionTest` (51 tests), each run once. The load map has no load set for this line of commits, and the
helper sits on `TagModel`, which every pick loads, so the picks were not narrowed. Three failed, all from the rule:
`TagSplitTest` (a bound of mine, replaced by the pooled salt over the cut mass), `TagTransportTest` 15 and
`SampleMaterialsTest` (the recording). After the fixes, `TagSplitTest`, `TagTransportTest`, `SampleMaterialsTest` and
`ContentsCardTest` (it loads the recording) pass.

The brine's salt on the water:
- **Sheet** (`DesalterUnitTest`): the desalter stands before every column, and the sheet never strands, so its input is
  unchanged by construction.
- **Engine** (`SaltEntryEngineTest`): it passes at its pins (45.74 PTB in, within 0.01). Its bits were not compared,
  because no stored result holds them.

**Render.** `tmp/even-respread/render/even-respread-residue-light-cut{,-dark}.png`, 464 by 254, drawn by
`SimulatorRender.java -Donly=even`: the RESIDUE door with its lightest shown cut hovered (crude_pc04, 182.9 to 231.5 °C).
The hover reads salt 59.0 PTB, the stream's 1.24e-4 kg/kg on a lighter oil, where it read about 4e4 PTB before.

## The holdup weight

The owner approved it on 2026-11-22, as the second step of the re-spread. The owner said: "salt content is correlated to
water holdup and emulsification, and this can be correlated to viscosity and surface tension". On the spread over the
cuts: "even it has no proof but at least there is some sort of distribution". Approved for the spread of salt and
hydrolysable chloride only. Not approved: a crude's default salt, or the desalter's drop size; nothing is built there.

**Not data.** No measurement of salt per cut exists. The weight combines named open pieces in a form of the main
thread's choosing, and no data stands behind the combination.

**The form.** `h = ln(1 + mu_cut / mu_water) / sigma_ow^1.2` at 393.15 K (the desalter's design point), divided by
crude_pc12's. The pieces:
- `mu_cut`: the cut record's own liquid viscosity table at 393.15 K, read as the game reads it (`evalTable`).
- `sigma_ow = sigma_water - sigma_cut`: Antonoff's rule.
- `sigma_cut`: Brock and Bird (1955), from the record's pr78 Tc and Pc and its Tb.
- Water at 393.15 K: 0.2321 mPa s and 54.96 mN/m (IAPWS formulations). The mod's water viscosity record (IAPWS SR6-08)
  ends at 383.15 K, so the constant is used.
- Why this shape: Stokes settling goes as d²/mu, and a Hinze (1955) drop goes as d ~ sigma^0.6, so holdup goes as
  mu / sigma^1.2. Taken linearly, the viscosity's five decades would put all the salt on crude_pc12. So the viscosity
  enters by its logarithm, as an oil's viscosity blends by the logarithm of its cuts'.

The tool writes the weights (`tools/crude-grades/content-profile.mjs`, `content-profile-r3`). The main thread's expected
values agree within 1 % (crude_pc12's factor 5.50 against 5.51).

| cut | mu mPa s | sigma mN/m | sigma_ow mN/m | holdup_weight | medium crude salt mg/kg, by mass | by the weight |
|---|---|---|---|---|---|---|
| crude_pc01 | 0.1520 | 9.19 | 45.77 | 0.016327 | 77.78 | 6.99 |
| crude_pc02 | 0.2157 | 13.25 | 41.71 | 0.0238173 | 77.78 | 10.19 |
| crude_pc03 | 0.3056 | 16.09 | 38.87 | 0.0331253 | 77.78 | 14.18 |
| crude_pc04 | 0.4374 | 18.25 | 36.71 | 0.0447404 | 77.78 | 19.15 |
| crude_pc05 | 0.6487 | 19.94 | 35.02 | 0.0596027 | 77.78 | 25.51 |
| crude_pc06 | 0.9922 | 21.27 | 33.69 | 0.0778707 | 77.78 | 33.33 |
| crude_pc07 | 1.562 | 22.37 | 32.59 | 0.0996414 | 77.78 | 42.65 |
| crude_pc08 | 2.895 | 23.52 | 31.44 | 0.132298 | 77.78 | 56.62 |
| crude_pc09 | 7.556 | 24.95 | 30.01 | 0.188939 | 77.78 | 80.87 |
| crude_pc10 | 37.50 | 26.97 | 27.99 | 0.297754 | 77.78 | 127.44 |
| crude_pc11 | 314.4 | 29.68 | 25.28 | 0.47664 | 77.78 | 204.01 |
| crude_pc12 | 2.270e4 | 34.86 | 20.10 | 1 | 77.78 | 428.01 |

**What changed.**
- **Data.** Each cut's `content` block gains `holdup_weight` (dimensionless, crude_pc12 = 1, six significant digits).
  `MaterialCatalog.Content.holdupWeight` reads it; absent, it reads 1, so a record without it spreads by mass alone.
  `MaterialCatalog.holdupWeights` gives the weights on the conserved axis (1 for the water and for a compound with no
  record). `TagModel` appends `holdup`, with `holdupAt` and `withHoldup`; its old constructors give all 1s.
  `FluidThermodynamics.tagModel` sets the weights.
- **Names.** `TagKind.Distribution.EVEN` is now `HOLDUP`, JSON `"holdup"`. It was this batch's own unreleased name.
  `salt.json` and `hydrolysable_chloride.json` move to r3, with their source texts restated.
- **The rule, one function.** `ContentProfile.holdup` (was `even`): `row[c] = min(cap, target * h[c] / H)`, with `H` the
  sum of `share * h` over the carrying cuts. With all weights 1 it gives the old row to the bit; the old test's numbers
  stand as that case.
- **Users.** `MaterialCatalog.assayContent`, `SheetTags.crude` and `CrudeEntries` (the name only). The re-spread's
  weights become `TagModel.cutWeights`: mass times weight, used by `TagSplit.split` and `TagTransport.strand`.
- `DesalterUnit.land` and the world's salt law take a uniform share off every oil carrier, so placement moves none of
  their totals. `SaltEntry.reading` sums salt times each carrier's drawn share, the same on every carrier of a liquid
  draw.

**What did not move** (step 1, then step 2; every value is the same in both):
- The engine desalter: 45.740 PTB in, 4.717 out.
- The sheet desalter: 45.74 in, 4.53 out.
- RESIDUE: 67.248 PTB. The column's bottoms: 160.32 PTB (`CONTENTS_COLUMN`).
- The drum: product 45.0 PTB and inventory 44.2 PTB; hydrolysable chloride 15.3 and 15.2 mg/kg.
- Each assay's reached salt and hydrolysable chloride (`MaterialSoluteTest`, within 1e-12 of the target).
- Hydrogen chloride made behind the desalter, 0.000570782 kg/s, and 0.00241839 without it. No stored old value exists for
  these two: the first-order passage takes the same share X on every carrier, so its total is the same by construction.
- The T-101 bottom carbon steel rate: 0.41273273021111645 mm/y, bit-identical to step 1's.

**What moved** (per-cut values only; old, then new):
- Medium crude salt per cut: 77.78 mg/kg on each cut, to 6.99 to 428.01 (the table).
- RESIDUE salt per cut: 1.24423e-4 kg/kg on each cut (step 1), to 7.67e-6 (crude_pc01), 2.10e-5 (pc04), 2.24e-4 (pc11)
  and 4.70e-4 (pc12).
- The RESIDUE crude_pc04 hover: 59.0 PTB, to 10.0.
- The drum (render): crude_pc02 salt 7.81e-5 kg/kg, to 1.29e-5 (hover 6.8 PTB); crude_pc11 2.58e-4.
- Pins restated:
  - `MaterialSoluteTest` case 5 (`target / W` becomes `target * h / H`) and the two revisions (r2 becomes r3);
  - `SheetSpeciationTest` (one content per kg becomes one per kg and weight);
  - the re-spread tests in `TagSplitTest` and `TagTransportTest` (per kg becomes per kg and weight);
  - `CrudePagesTest`'s paste test.

**Tests.**
- New: `ContentProfileTest.aHoldupTagStandsInTheRatioOfItsWeights` (ratio, whole and cap) and
  `MaterialSoluteTest.theCutsHoldupWeightsSpreadTheMediumCrudesSalt` (the twelve weights present, rising, crude_pc12's 1;
  the medium crude's salt by them, its whole what the assay reached).
- New: a `holdup_weight` of 0 or below is refused.

**Runs.**
- `affected.mjs select --since 307795310` picked 1042 entries, because `MaterialCatalog` and the cut records load
  everywhere.
- I narrowed them to the picks whose test source names the tags, the contents or the changed classes: 133 entries, 77
  classes, 764 tests (713 `test`, 51 `holdGates`). Two failed, both pins of the rule (`SheetSpeciationTest`,
  `MaterialSoluteTest`'s revisions).
- After the fixes, `SheetSpeciationTest`, `MaterialSoluteTest` and `SampleMaterialsTest` pass.
- Not run: the column gates and the rest of the 1042 picks. They read no salt or hydrolysable chloride per cut, and every
  total stays.

**Renders.** In `tmp/contents-display/`, light and dark:
- `vessel-overview-built-drum-contents-hover{,-light-cut,-minimum}.png`;
- `even-respread-residue-light-cut{,-dark}.png` (also in `tmp/even-respread/render/`).

## Uniform units

The owner, 2026-11-22: "try keep the tag's displayed unit unform when you can"; for the desalter and the crude's salt entry,
"convert it to mg/kg"; and no imperial units anywhere in the game.

**The rule.** Each tag's shown unit and its scale from kg per kg are in one class, `science/solute/TagUnits`. The stock
readings (`StockContents.of`), the Contents table and a carrier's hover (`ContentsTable`), the crude's entries
(`CrudeEntries`), the desalter's meters (`DeviceMeters.desalting`, `DesalterDoor`, `DesalterStatus`), the Operation page
and the tutorial's contents card all read it.

| Tag | Unit |
|---|---|
| Sulfur, nitrogen, asphaltenes, resins, cracked share | wt% |
| Nickel, vanadium, hydrolysable chloride (as Cl), coke fines, every tag with no row of its own | mg/kg |
| Salt | mg of sodium chloride per kg: the chlorine of `salt` and `hydrolysable_chloride` times 58.443 / 35.453 |
| Acid number | mg KOH/g, shown "mg/g" (unchanged) |
| pH | none (unchanged) |

Salt is per kg of oil, so no density enters. The cut's standard density existed only for the per-volume reading. It left
`FluidView.Contents.Carrier`, `OperationView.Carrier` and the Operation snapshot's wire (`icheme-27`, the batch's own and
unreleased; the FORMATS paragraph is restated). `StockContents.ptb`, `standardVolume`, `CHLORINE_PER_PTB`, the stock's
oil liquid volume and `StockAxes`' standard densities are gone. What is stored does not change: the crude's salt target
stays kg of chlorine per kg of oil, and the copy's JSON stays kg per kg.

**What moved on the screen** (shown values only; no kg/kg value moved):

| Reading | Before | Now |
|---|---|---|
| Medium crude, salt (stream, vessel, generator, crude entry, card) | 45.7 PTB | 150.0 mg/kg |
| Desalter, salt in / out (sheet, 5 % wash, 120 °C) | 45.7 / 4.5 PTB | 150.0 / 14.9 mg/kg |
| Desalter, salt in / out (P4b design point, N 17.60, W 4.96 %) | 45.74 / 4.53 PTB | 150.01 / 14.86 mg/kg |
| Removed | 90.1 % | 90.1 % |
| Sample column bottoms (`ColumnTagsTest` CONTENTS_COLUMN) | 160.32 PTB | 468.14 mg/kg |
| Pasted RESIDUE feed (`CrudePagesTest` PASTE_A) | | 205.106 mg/kg |
| Drum V-101, crude_pc02 hover salt | 6.8 PTB | 25.5 mg/kg |
| RESIDUE, crude_pc04 hover salt | 10.0 PTB | 34.7 mg/kg |
| A cut's nitrogen on its hover | mg/kg | wt% |
| The recording's `salt_ptb` 45.73967778608047 | | `salt_mg_per_kg` 150.01023890784978 |

The salt in mg/kg is 91 mg of Cl per kg (the assay's salt and hydrolysable chloride) times 1.64846. The underlying
chlorine did not move: the medium crude's whole-crude chlorine is 9.100e-5 kg per kg of oil before and after. In the
re-recorded tutorial file only the salt field changed name and value; the hydrolysable chloride moved by one unit in the
last place (15.169699999999994 to …995). Read: step 3 does not change that row's arithmetic (`unit.scale() * sum / oilKg`,
the same order as before); the recording was last written before the holdup weight, which moved the per-cut amounts that
the sum adds. T-101's bottom rate is bit-identical (0.41273273021111645).

**No imperial units.** The player-facing texts restated:
- `contents_salt.hint`, `desalt_salt_in.hint`, `desalt_salt_out.hint`: mg of sodium chloride per kg of oil, the
  hydrolysable chloride counted.
- `equipment_constructor.surface.hint`: tubes of 19 mm on a 25 mm pitch (19.05 and 25.4 mm); 1,260 D² and 75 D² unchanged.
- The FCC converter's feed: m³/h only (`vessel.fcc_converter.feed`, `equipment_constructor.fcc_converter.feed`, its hint:
  about 330 m³/h at 9.6 m across, which was 50,000 barrels a day). `FccConverterDesign` drops the barrels argument.
- Kept, as names and not units: "barrel compressor" and "barrel casing" (a compressor type), the tutorial's "barrel" card
  (a barrel of crude as a picture), a column's or chimney's "foot" (its base).

**The layout.** A meter's "mg/kg" is wider than "PTB": on the desalter's Desalting group (464 × 254 and 320 × 240) and
the sheet desalter's door the kit puts it under the label ("Salt in / mg/kg") instead of after the box, its fallback for
a unit wider than the unit slot. The boxes stay in line.

**Tests.** `affected.mjs select --since HEAD` picked 568 classes (521 test, 11 holdGates, 36 equipmentGates); 58 that
read a changed reading, unit, record or text were run (55 by a name search over the picks, less `LanguageFilesTest`
and `UnitTextTest`, which wait for the translation commit, plus `AssemblyColumnTest`, `ConstructorColumnTest` and
`CrossflowEquipmentTest` for the FCC feed line). 644 tests ran: 643 passed; `DesalterDoorTest` failed in its own parsing (it split a meter's "value unit" text, and an empty meter whose unit moved into the label left nothing to split). Fixed, that class ran again: 2 of 2 pass. No total moved.

**Renders** (`tmp/contents-display/`, light and dark on each sheet): `vessel-overview-built-drum-contents*.png` (the drum's
Contents, its cut hovers and the water's), `desalter-*-464x254*.png` and `desalter-*-320x240*.png`, `desalter-door.png`
and `-dark`, `wp8e-*.png` and `even-respread-residue-light-cut*.png` (the simulator's stream doors),
`operation-compositions-contents*.png`.

## Left

- The tutorial recording pins T-101's bottom carbon steel rate to 1e-9 relative (`SampleMaterialsTest`), but one tear
  pass more or less moves it by about 1e-8 (the even re-spread, "Why the bottom rate moved"). The pin is tighter than the
  loop's own closure (1e-4 of each flow). Neither the bound nor the solver is changed here.
- Column streams: the Operation page's compositions are the solver's published fractions (`OperationView.Composition`);
  the tags live on the outlets' credits (`ColumnOperation.Credit.tags`), not on the published streams. Showing them needs
  the credits' per-carrier tags on `OperationView` and its wire. Not built in this package.
- The Results page has no row hover (its cells have no hit test).

- The pasted-feed render runs the sheet again; its column refuses a residue feed ("The fresh V3 acceptance audit rejected
  the converged candidate"), so only the feed's door is drawn on the new run.
- At 320 × 240 the simulator door's glass is about 110 px wide: its table cuts long names ("Asphal", "Hydrol"), as main's
  `Door.table` already cuts component names there ("Methan", "Isobut"). The device screens' cards wrap instead.
- The pasted feed's door in the render shows the Crude group on the pasted feed, beside the composition of the run before
  the paste (the render does not solve again); in game the next run solves the pasted feed.
- The Crude group's LCD reads 0.0 where the Contents table reads "<0.1" (hydrolysable chloride of a residue): the LCD keeps
  `SheetUnits.number`.
