# Tag spread: salt even over the cuts, sulfur and acid number smooth over the boiling range

Sub-thread of batch `2026-11-16-solute-reaction-system`, 2026-11-22, on the owner's "it should be balanced based on sound
principles on each pseudocomponent. Make sure other tags follows this as well". Two commits on branch
`claude/solute-tag-spread-d56d1a`: A `6d9ace206`, then B (the commit that adds this review). Not merged into the batch
branch.

## Expected physics

- **Salt and hydrolysable chloride.** A crude's salt is dispersed brine drops and crystals in the bulk oil. It belongs to
  no boiling range: every kg of the crude's cuts carries the same amount. The medium crude (91 mg/kg chloride, one sixth
  hydrolysable) carries 75.83e-6 kg of `salt` and 15.17e-6 kg of `hydrolysable_chloride` per kg of crude. The cuts are
  0.975 of its mass (2.5 % light ends, which carry none), so every cut holds 77.78e-6 and 15.56e-6 kg per kg.
- **Sulfur.** Sulfur is in the molecules and rises smoothly with the boiling point: near nothing in the naphtha, the most
  in the residue. Medium crude at 1.5 wt%: naphtha at most 0.05, kerosene 0.05 to 0.2, diesel 0.3 to 1.2, vacuum gas oil
  1.4 to 2.3, residue 3 to 6 wt%.
- **Acid number.** Naphthenic acids sit mainly in the gas oils: little in the naphtha, a peak in the vacuum gas oil
  range, less again in the residue. Each crude states its own acid number.

## What the data did

- Salt and hydrolysable chloride sat on one cut, the heaviest holding 1 % of the crude (`crude_pc12` for the medium crude,
  1717 mg/kg chloride on it, none elsewhere).
- Sulfur and acid number came from a fit with no shape: twelve free non-decreasing values minimax-fitted to four whole
  crudes (`corrosion-fit-r1`). Sulfur 0.02 wt% on every cut up to 378 °C, then 0.057, 1.2, 3, 4.7, 6; acid number 0 below
  550 °C, then 0.72, 2.5, 4.5. The assays stated no acid number, so every crude read the fit's (medium 0.45, dilbit 1.24).

## What changed

### A: salt and hydrolysable chloride even over the cuts (commit A)

- `TagKind.Distribution`: `HEAVIEST_CUT` replaced by `EVEN`, JSON `"even"`. The old JSON name is dropped, not aliased:
  a tag's distribution is in no saved format (worlds and sheets save amounts per (tag, carrier) and targets by tag id), and
  `rules/saves.md` asks an alias only for saved enums. A datapack that still says `"heaviest_cut"` is refused with the
  allowed names. `readTag` refuses `even` on a tag without the carrier `pseudocomponents`.
- One rule, `ContentProfile.even(massShares, carries, target, cap)`: every carrier that carries the tag and holds a share
  gets `min(cap, target / W)`, `W` their summed share in index order. `MaterialCatalog.assayContent` (the carriers are the
  package's petroleum fractions) and `SheetTags.crude` (the carriers are the tag's cut carriers, on the feed's oil shares)
  both call it. `ContentProfile.heaviest` and its test are gone; `TagModel.heaviestCut` (stranding) stays.
- `solutes/salt.json`, `solutes/hydrolysable_chloride.json`: `"distribution": "even"`, revisions `salt-r2`,
  `hydrolysable_chloride-r2`, the source says the amount is dispersed through the oil. Solute revisions are in no fluid or
  column identity, so no package or assay revision moves.
- Javadoc and comments made true: `Flowsheet.Crude`, `CrudeEntries` (the bisection stays: the reading is linear in the
  target up to the cap), `TagModel`, the `ContentSpec` javadoc. Code guide: `materials.md` (a crude's contents),
  `process-simulator.md`, `simulator-screen.md`; `FORMATS.md` sheet row (the targets' meaning is unchanged).
- Stranding is unchanged (`heaviest_cut`), and no re-spreading rule was added.
- `DesalterUnit.land` (the sheet desalter's salt law) takes the law's shares off the salt on every oil carrier of both
  outlets, the brine's dissolved cuts included, as the world's entry terms take them off every oil carrier and
  `SaltEntry.reading` counts every oil carrier's liquid. The outlets' totals do not change (that salt is in the brine
  either way); only the readings `chloride_in` and `chloride_removed` count it. See the next section.

### B: sulfur and acid number as forms of the boiling point (commit B)

- `tools/fouling-corrosion/cut-forms.mjs` replaces `fit-cuts.mjs` and writes the `corrosion` blocks (`--write` changes
  only the sulfur, acid, source and revision lines). `theta` = the cut's mid boiling point, K, as `content-profile.mjs`:
  - sulfur `6.11123 * max(0, (theta - 430) / 670) ^ 1.5` wt%;
  - acid number `0.81997 * exp(-((theta - 740) / 150) ^ 2)` mg KOH/g;
  - both scaled so the medium crude reads 1.5 wt% and 0.3. Revision `corrosion-form-r2`, `estimated` true, the source
    states the forms and constants.
- Each assay states its own acid number in its targets (`acid_number`: light 0.1, medium 0.3, heavy 1.5, dilbit 2.5), from
  `tools/crude-grades/grades.mjs` (`CONTENT[...].acid`), regenerated as `generated-r3` (otherwise byte for byte).
- Code guide `integrity.md` and `materials.md`; tools READMEs and `tools/INDEX.md`.

| Cut | theta °C | Sulfur old | Sulfur new | Acid old | Acid new |
|---|---|---|---|---|---|
| crude_pc01 | 59 | 0.02 | 0 | 0 | 0.0005 |
| crude_pc02 | 109 | 0.02 | 0 | 0 | 0.0028 |
| crude_pc03 | 159 | 0.02 | 0.0009 | 0 | 0.012 |
| crude_pc04 | 207 | 0.02 | 0.126 | 0 | 0.041 |
| crude_pc05 | 256 | 0.02 | 0.347 | 0 | 0.114 |
| crude_pc06 | 305 | 0.02 | 0.634 | 0 | 0.255 |
| crude_pc07 | 354 | 0.02 | 0.972 | 0 | 0.463 |
| crude_pc08 | 414 | 0.057 | 1.453 | 0 | 0.724 |
| crude_pc09 | 500 | 1.2 | 2.240 | 0 | 0.781 |
| crude_pc10 | 600 | 3 | 3.287 | 0.72 | 0.373 |
| crude_pc11 | 700 | 4.7 | 4.461 | 2.5 | 0.073 |
| crude_pc12 | 800 | 6 | 5.748 | 4.5 | 0.006 |

These are the default profile (factor 1, the medium crude). Each assay's factor (sulfur, acid): light 0.289, 0.446;
medium 1.000, 1.000; heavy 1.065, 6.42; dilbit 1.546, 10.38. Before, every crude read the fit's acid number (light
0.08, medium 0.45, heavy 1.57, dilbit 1.24) and the medium crude's sulfur came from a factor of 1.461 on a profile that
gave 1.03 wt%.

## A dissolved tag on a light cut follows the cut into the water (Part A, kept: option A)

- **Mechanism (code read and run).** `PhaseSplit.split` and the world's vessel split (`TagTransport`, the same rule) give
  a `dissolved` tag on cut `c` to each liquid outlet by `c`'s moles in it, the aqueous outlet included. A light cut
  dissolves slightly in the water, so the salt now on the light cuts leaves with the brine at that cut's water
  solubility. On `crude_pc12` (the old placement) this was 0. Every amount is conserved; no total and no PTB moves.
- **Size, measured.** Largest share of a tag fed: 1.1e-7 (engine desalter at the design point, hydrolysable chloride;
  salt 3.4e-8); sheet desalter 7.3e-8 of the chloride that entered on the oil; sheet cold drum 1.05e-8. Each closure now
  asserts the share under 1e-5. Hotter vessels, lighter crudes and higher water ratios were not run: the 1e-5 asserts
  hold where these tests run (320 to 393 K, the medium crude). Follow-up check, sheet desalter at 423 K and 10 bar (a
  temporary case, not kept): light crude with 8 % wash water 7.9e-7 of the chloride that entered on the oil, medium crude
  with 5 % 2.2e-7. Largest measured anywhere: 7.9e-7, under 1e-5.
- **Decision (main thread, 2026-11-22): option A**, keep the laws and restate the pins; the closures keep their bounds
  and count the salt that rides a cut into the aqueous outlet as leaving with the brine.
- **Option B, recorded, not taken:** a dissolved tag on a cut splits only over the non-aqueous liquid outlets (dispersed
  brine and metals do not follow hydrocarbon dissolved in water), in `PhaseSplit` and `TagTransport` together. It would
  move the pins of asphaltenes, resins, nickel and vanadium at the same 1e-7 level for no visible number.
- The sheet desalter's readings needed `land` to count the brine's oil carriers (above): without it the reading of what
  entered and the field-off removal missed the brine's cuts by 7.3e-7, and no closure in the test could see the split.

| Pin | Old | New | Bound | Restated as |
|---|---|---|---|---|
| `SaltEntryEngineTest` design point, salt on the oil out against fed (1 - X) less the vessel's loss | 0.5657997235 | 0.5657994644 kg | 1e-9 of the fed | the oil out plus the brine's cuts (2.59e-7 kg salt, 1.70e-7 kg hydrolysable) |
| `DesalterUnitTest` powered, the reading of what entered | 0.01450745245 (the feed's) | 0.01450744181 | 1e-12 | the reading counts the brine's cuts (`land`): equal again |
| `DesalterUnitTest` field off, `chloride_removed` | 0.0016156638 | 0.0016156626 | 1e-9 of the in | the same (`land`): equal again |
| `DesalterUnitTest` powered, the door's Removed | not reached | | 1e-9 | `1 - (oil out + brine's cuts) / in`, an identity |
| `SheetSpeciationTest` cold drum, the salt leaves with the oil | 0.0031756020521 | 0.0031756020186 kg/s | 1e-9 | the oil plus the water's cuts (3.35e-11 kg/s) |
| `ColumnTagsTest` the bottoms' salt only on its heaviest cut | | | exact | only on cuts the bottoms hold, none on the water, some on the heaviest |
| Tutorial `crude_contents.json`, bottom carbon steel rate (A alone) | 0.36374557291 | 0.36374557664 mm/y | 1e-9 | re-recorded (`recordCrudeContents -Pwrite`) |

Unmoved: the medium crude reads 45.74 PTB; the sheet desalter 45.74 to 4.53 PTB, 90.1 % (the batch's 45.7 to 4.5); the
engine `SaltEntryEngineTest` 45.740 to 4.717 PTB (law 4.707; the brief's 4.72).

## Moved results of Part B

The per-cut values above move every reading that takes a cut's sulfur or acid number: corrosion rates on columns and
heat sides, product sulfur, the acid readings, the sulfur dioxide of burnt fuel, the tutorial recording. Asserted pins
that moved:

| Pin | Old | New | Bound | Why |
|---|---|---|---|---|
| `MaterialCorrosionTest` cut values and revision | the fit, `corrosion-fit-r1` | the forms, `corrosion-form-r2` | exact | the data; the acid number no longer rises with the cut (it peaks on `crude_pc09`) |
| `MaterialCorrosionTest` whole crudes | each assay within 44 % (sulfur) and 52 % (acid) | the medium crude within 1e-5 at factor 1; every assay's targets met to 1e-12, uncapped | | each assay states its own acid number |
| `MaterialSoluteTest` content block override, `crude_pc11` sulfur | 0.047 | 0.0446063 | 1e-15 | the data |
| `MaterialSoluteTest` bundled crudes, acid | factor 1 on the profile | the target met | 1e-9 | the assays' new `acid_number` |
| `SampleMaterialsTest` plain sample column, carbon, chrome, stainless steel, nickel alloy (mm/y) | 1.6747, 0.2798, 0.0167, 0.0167 | 1.8500, 0.1110, 0.0185, 0.0185 | 1e-4 | the default profile's sulfur is the medium crude's 1.5 wt% (it gave 1.03); its residue acid number falls (4.5 to 0.006 on `crude_pc12`) |
| `ColumnTagsTest` 700 K sump, the cracking's heat | 1.033347164e6 J | 1.024019329e6 J | 1e-6 | less mass cracked: the column took 1.4 % less feed over ticks 3000 to 9000 (traced below) |
| Tutorial `crude_contents.json`, bottom carbon steel rate | 0.36374557664 | 0.41772645794 mm/y | 1e-9 | re-recorded; sulfur 1.5 wt% and 45.74 PTB unchanged, the top's pH and rate unchanged |

Readers of the per-cut values that do not go through a crude's factor: `MaterialCatalog.sulfurShares` and
`acidNumbers` feed `CorrosionStandard`'s static values, which a stock or stream that states no contents reads
(`SheetMetallurgy` for a stream without tags, `ColumnParts` for a product without contents). Those are the default
profile, factor 1, the medium crude; a stock with contents reads its tags. No integrity law reads the static value where
the stream's tags exist. Not changed.

The dilbit's sulfur factor (1.546) would put 8.9 wt% on `crude_pc12`, above the tag's 8 wt% cap: the fit caps that cut and
raises the others, the whole still 3.74 wt% (not flagged capped). Its vacuum gas oil then reads about 2.3 to 3.5 wt%,
above the Kearl summary's 1.6 wt% gas oil: one shape with one factor per crude cannot give a dilbit's flatter profile.
Its acid number after the factor is at most 8.1 (reader 20).

## The 700 K sump's heat, traced (follow-up)

Two runs of `aHotLongSumpCokesAndItsDepositFoulsTheTrays`, on commit B's data and on commit A's cut and assay files, with
a print of the ledger's terms over ticks 3000 to 9000 (kept: `T3_BOTTOM700`) and a temporary print of the residence
every 300 ticks (not kept).

| Term | A's data | B's data | Change |
|---|---|---|---|
| Heat booked (the pin) = moles made at the rig's price less the ledger's energy | 1.033347164e6 J | 1.024019329e6 J | -0.90 % |
| Moles made | 12.1193380 | 12.0206685 | -0.81 % |
| Of them hydrogen sulfide | 0.3240847 | 0.2504124 | -22.7 % |
| Coke fines credited | 0.2866402 kg | 0.2832565 kg | -1.18 % |
| Feed energy the column took | 1.868670e6 J | 1.842683e6 J | -1.39 % |
| The last cycle's residence | 3600.0 s | 5286.0 s | |

- **The term that moved** is the cracking's own heat, `x_u heatPerKg(c)` summed over the cracked carriers
  (`CrackingPlan.apply`, record `thermal_cracking` in the sump, `BottomSite`). The rig prices every product alike per mole, so
  the booked heat is that sum alone; it has no sulfur or acid term. It fell with the mass cracked (the fines fell alike).
- **The hydrogen sulfide** fell 22.7 %, near what B's sulfur alone gives: the medium crude's residue cuts went from 4.38, 6.87
  and 8 (capped) to 3.29, 4.46 and 5.75 wt%, 0.65 to 0.75 of before. It does not enter the booked heat.
- **Why less was cracked:** the column's cycles take what its feed station holds, and that schedule is unsettled in both
  runs: residences of 0, 3600, 4253, 1.67e6, 15632 and 5494 s over ticks 5400 to 9000 on B's data, and 4571, 26766, 10452
  and 3682 s settling to 3600 s from tick 7200 on A's. The two data sets give two different schedules, and the sump
  converts `1 - exp(-k tau)` of each cycle's bottoms, so the summed cracking differs. What in B's data moves the schedule
  is not traced (candidate: the stated contents' outlets certify at other slices, as `ColumnTagsTest`'s WP7a note says
  for a plant whose stated contents replace its start-up stocks). The rig has no walls, so no corrosion term enters.
- **Verdict:** the move follows from B's data through the rig's feed schedule, not through any sump law; no law is
  wrong. The pin is fragile: it sums a transient. Proposal for the main thread: pin the heat per kg cracked (or
  run the rig until its cycles settle) instead of the total over the window.

## Tests run

- Part A: `testClasses`; of `affected.mjs select --since 89f757e3b` (1040 picks: 817 `test`, 143 `columnGates`, 61
  `holdGates`, 19 `equipmentGates`), the 43 `test` classes whose source names salt, hydrolysable chloride, contents,
  `ContentProfile`, `assayContent`, `SheetTags`, the desalter, `SaltEntry`, `StockContents` or `CrudeEntries`: 436
  tests, 5 failures (the pins above). After the restatement, on the tree of commit A alone, the 6 changed classes
  (`SaltEntryEngineTest`, `DesalterUnitTest`, `SheetSpeciationTest`, `SampleMaterialsTest`, `DesalterDoorTest`,
  `SizingCoverageTest`): 33 tests, 0 failures.
- Part B (A and B together): the picks whose source names corrosion, integrity, sulfur, the acid number,
  `SheetMetallurgy`, `ColumnParts`, the contents recording or releases: 71 `test` classes (797 tests), 3 `holdGates` and 1
  `equipmentGates` classes: 6 failures, the pins above and A's `SheetSpeciationTest` (not yet restated then). Then the 5
  edited classes (`SampleMaterialsTest`, `MaterialSoluteTest`, `ColumnTagsTest`, `SheetSpeciationTest`,
  `ContentsCardTest`): 44 tests, 1 failure (the sample rates, pinned after it); `SampleMaterialsTest` again: 7 tests, 0
  failures.
- Not run, left to the batch's final lane: the rest of the picks (about 900 classes, the 143 `columnGates` among them);
  `LanguageFilesTest` and `UnitTextTest` (no language file changed). Printed references that read a cut's sulfur or acid
  number move and are re-recorded there.

## What is left

- The batch's final lane over the unrun picks.
- The 700 K rig's heat pin rests on an unsettled feed schedule (below); a steadier pin is the heat per kg cracked.
- The dilbit's flatter sulfur profile (above) would need a second constant per crude; not proposed.
