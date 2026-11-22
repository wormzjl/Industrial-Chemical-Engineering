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
  - sulfur `6.11123 * max(0, (theta - 430) / 670) ^ 1.5` wt% (r2; replaced by r3, see "No cut without sulfur");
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

## No cut without sulfur, fitted to assay sheets (follow-up 3, `corrosion-form-r3`)

The owner asked about the 0 to 0.001 wt% in the naphtha: a straight-run naphtha always holds some sulfur (mercaptans,
sulfides). r2's form had a hard zero below 430 K, so `crude_pc01` and `crude_pc02` read 0. A first draft of r3 (never
committed) added a linear term and chose its constants to meet the main thread's ranges alone; on the owner's question
where the ranges come from, r3 is fitted to the cut sulfur of public assay sheets instead.

**Sheets.** Downloaded on the owner's approval into the git-ignored `tmp/tag-spread/assays/`: the TotalEnergies sheets of
Upper Zakum, Al Shaheen, Oman and Murban. The five ExxonMobil URLs (Kearl twice, Upper Zakum, HOOPS Blend, Alaska North
Slope) answered 403 with an HTML page: skipped, no replacement sought. BP's spreadsheets were not asked for. So no sweet
crude below 0.7 wt% and no bitumen blend is in the data.

**Data** (checked against those sheets; one non-overlapping set of cuts per sheet, °C; cut wt% / whole wt%):

| Crude (whole S, wt%) | 15-65 | 80-150 | 150-230 | 230-375 | 375-550 | >550 |
|---|---|---|---|---|---|---|
| Al Shaheen (2.3) | 0.03 / 0.013 | 0.07 / 0.030 | 0.2 / 0.087 | 1.4 / 0.609 | 2.6 / 1.13 | 4.9 / 2.13 |
| Upper Zakum (1.82) | 0.0018 / 0.0010 | 0.0100 / 0.0055 | 0.074 / 0.041 | 1.33 / 0.731 | 2.71 / 1.49 | 4.28 / 2.35 |
| Oman (1.29) | 0.11 / 0.085 | 0.06 / 0.047 | 0.13 / 0.101 | 0.65 / 0.504 | 1.40 / 1.09 | 3.09 / 2.40 |
| Murban (0.743) | 0.0187 / 0.025 | 0.0179 / 0.024 | 0.045 / 0.061 | 0.761 / 1.02 | 1.38 / 1.86 | 2.15 / 2.89 |
| r3 on the medium crude | 0.012 | 0.020 | 0.067 | 0.66 | 1.39 | 2.31 |

**Fit.** Least squares on the log of cut over whole sulfur, one free factor per crude (the catalog's own factor per
assay, so only the shape is fitted); a closed cut at its mid boiling point, the residue above 550 °C against the form's
mean over `crude_pc10` to `crude_pc12` on the medium crude's shares. The form's kind kept, its exponent free:

- `a * (max(0, (theta - 455) / 645) + 0.035 * (theta - 200) / 900)`, `a = 4.50188`: rms of the log residuals 0.636
  (a factor of 1.9). The best exponent, 0.89, gives 0.634; 1 was taken (a straight line, one constant fewer). The
  draft's constants give 0.945 on the same data.
- Residuals (ln, cuts in the table's order): Al Shaheen 0.00 0.34 0.20 -0.14 -0.26 -0.14 (rms 0.19); Murban 0.42 -0.13
  -0.39 0.15 0.00 -0.06 (0.26); Oman 1.49 0.37 -0.04 -0.72 -0.69 -0.41 (0.73); Upper Zakum -1.83 -0.63 0.19 0.79 0.76
  0.71 (0.99).
- **One shape serves sweet and sour.** The sourest (Al Shaheen) and the sweetest (Murban) fit best. The two large
  residuals are each crude's own naphtha: Oman's light naphtha holds 993 mg/kg mercaptan sulfur (ratio 0.085), Upper
  Zakum's naphtha almost none (0.001); the naphtha ratios scatter by a factor of 60 at one boiling point, which no smooth
  form follows. No per-crude shape is proposed.
- Leaving one crude out moves the kerosene and heavier cuts by at most about 10 % and the naphtha by a factor of 3.5
  (`crude_pc01` 0.012 to 0.042): the data fix the middle and heavy cuts, not the naphtha.

| Cut | r2 | draft (ranges only) | r3 (fitted) |
|---|---|---|---|
| crude_pc01 | 0 | 0.00709553 | 0.0231906 |
| crude_pc02 | 0 | 0.0180456 | 0.0319613 |
| crude_pc03 | 0.000876489 | 0.0397467 | 0.0405882 |
| crude_pc04 | 0.125816 | 0.175872 | 0.225862 |
| crude_pc05 | 0.347473 | 0.391748 | 0.574586 |
| crude_pc06 | 0.633805 | 0.667007 | 0.923939 |
| crude_pc07 | 0.971846 | 0.991506 | 1.27284 |
| crude_pc08 | 1.45257 | 1.4539 | 1.70517 |
| crude_pc09 | 2.23997 | 2.21458 | 2.32092 |
| crude_pc10 | 3.28733 | 3.2324 | 3.0364 |
| crude_pc11 | 4.46063 | 4.37957 | 3.75187 |
| crude_pc12 | 5.74758 | 5.64487 | 4.46734 |

Against the main thread's ranges (now a loose sanity check only): `crude_pc01` 0.023 (range 0.001 to 0.01),
`crude_pc04` 0.226 (0.05 to 0.2), `crude_pc07` 1.27 (0.3 to 1.2), `crude_pc09` 2.32 (1.4 to 2.3) and `crude_pc10` 3.04
are at or just outside; the data put more sulfur in the diesel and less in the residue than the ranges did.

**The cap and the heavy crudes.** Sulfur factors on r3: light 0.247, heavy 1.224, dilbit 1.744. The heavy crude's
`crude_pc12` reads 5.47 wt%, the dilbit's 7.79: under the 8 wt% cap, which no longer cuts any bundled crude (the draft's
dilbit read 8.83, capped). The highest residue value read is 5.2 wt% (Al Shaheen above 580 °C); no sheet read reaches
the cap. The comparison with Kearl and Upper Zakum cut by cut for the heavy crude and dilbit is not made: Kearl's sheet
was refused. **No bitumen blend was read**: all five ExxonMobil URLs answered 403. So the dilbit's `crude_pc12` at
7.79 wt% sulfur and its largest acid number, 8.1, lie above every value read (5.2 wt% and 0.9) and are unchecked.

| Pin | r2 | r3 | Bound |
|---|---|---|---|
| `MaterialCorrosionTest` cut sulfur, revision | the r2 row | the r3 row, every cut above 0 (new assert) | exact |
| `MaterialSoluteTest` override, `crude_pc11` sulfur | 0.0446063 | 0.0375187 | 1e-15 |
| `SampleMaterialsTest` plain sample rates (carbon, chrome, stainless, nickel alloy), mm/y | 1.8500, 0.1110, 0.0185, 0.0185 | 1.8034, 0.1082, 0.0180, 0.0180 | 1e-4 |
| Tutorial `crude_contents.json` bottom carbon steel rate | 0.41772645794 | 0.41273273434 mm/y | 1e-9 |
| `ColumnTagsTest` 700 K heat booked | 1.024019329e6 J (summed) | 6.374877047e5 J per kg destroyed (option B, below) | 1e-6 |

## The other tags against the same sheets (scope extension)

The owner extended the rule to every crude tag with a profile over the cuts. From the same four sheets (no other source):
acid number on the kerosene and the residues; total nitrogen, nickel, vanadium, C7 asphaltenes and Conradson carbon on
the vacuum distillate (375-550 °C) and the residues (above 375, 550 and 580 °C); basic nitrogen on the distillate only.
No sheet gives resins: the resins form stays, not checked against cut data. Whole-crude anchors are not touched.

**Acid number** (`corrosion-form-r2` constants kept). Cut / whole, mg KOH/g: Oman (0.58) kerosene 0.03 / 0.052, above
375 °C 0.9 / 1.55, above 550 °C 0.5 / 0.86. The form on the medium crude: 0.091, 1.63, 0.63; with one factor per crude
the residuals are -0.46, 0.05, 0.42. The other three crudes (whole 0.05 to 0.13) report 0.1 on every residue, the
sheets' resolution, and a kerosene at or above their whole; fitted together they flatten the form (centre 985 K, width
385 K) on rounding alone. Oman alone, three points for three constants, is met exactly by centre 770 K, width 155 K: not
a fit. So the form stays: the one informative sheet agrees within a factor of 1.6, and its peak above 375 °C (the
distillate by difference about 1.3) supports a vacuum gas oil peak. Highest value read 0.9 against the 20 mg KOH/g
reader bound; the dilbit's largest cut after its factor is 8.1, far above anything read (Kearl was refused, so not
checked against a bitumen blend).

**Nitrogen** (`content-profile-r2` kept). Shares of the whole on the sheets: vacuum distillate 0.16 to 0.38, above
550 °C 0.57 to 0.81, below 375 °C 0.02 to 0.12 by balance; the form on the medium crude 0.25, 0.69, 0.07. Conc / whole
with one factor per crude (distillate, above 375, above 550): rms 0.156 in ln (residuals within 0.32). The best two
constants (start 635 K, power 1.25) give 0.097 but put no nitrogen below 362 °C, against the 2 to 12 % the sheets'
balances leave there. Highest read 0.47 wt% (Oman above 580 °C) against the 2 wt% cap; the medium crude's `crude_pc12`
0.755 wt%.

**Nickel, vanadium, asphaltenes** (the residue split r, 0.2, 0.5, 1 on `crude_pc10` to `crude_pc12`). The distillate
holds no metals on any sheet (0 to 1 mg/kg), so r = 0 below `crude_pc10` holds; it holds 1 to 6 % of the C7 asphaltenes
(the form: 0). Above 550 °C: 0.97 to 1.03 of each metal, 0.95 to 1.00 of the asphaltenes. The only split inside the
residue the sheets give is the 550-580 °C slice (the bottom 30 K of `crude_pc10`): its concentration over the mean
above 550 °C is 0.00 to 0.16 for the metals (mean 0.08), 0.01 to 0.36 for the asphaltenes (mean 0.25), 0.15 to 0.28 for
the Conradson carbon; the form, taking `crude_pc10` as uniform, gives 0.40. What `crude_pc11` against `crude_pc12`
holds is not constrained. Highest read: nickel 62 mg/kg, vanadium 134 mg/kg (above 580 °C), asphaltenes 10 wt%; caps
2000 mg/kg, 5000 mg/kg and 60 wt%: no real cut reaches one, none cuts a bundled crude (dilbit `crude_pc12` asphaltenes
0.475).

**Decision (main thread, 2026-11-22): keep r 0.2, 0.5, 1** for nickel, vanadium and asphaltenes; `content-profile-r2`
stays, no data changed, no pin restated. The main thread's reading, an estimate: the slice is the bottom 30 K of
`crude_pc10`, not its mean. With r on the line through the cut mids (r10 at 600 °C, 0.5 at 700 °C), the slice's mean is
the line at 565 °C, `r10 - 0.35 (0.5 - r10)`: r10 0.2 gives 0.095, over the mean above 550 °C (0.4987 on the medium
crude's shares) a slice ratio of 0.190. Checked here on the medium crude's shares: the sheets' 0.08 (metals) and 0.25
(asphaltenes) give r10 0.158 and 0.224; their ranges, 0.00 to 0.16 and 0.01 to 0.36, give 0.130 to 0.188 and 0.133 to
0.271. r10 0.2 lies inside what the one constraint allows for both; 0.05 and 0.12 would match the cut's mean to its
lightest slice. Not taken, recorded (kg per kg of cut, medium crude's anchors; `crude_pc01` to `crude_pc09` 0 in both):

| Tag | r2 `crude_pc10`, `crude_pc11`, `crude_pc12` | not taken | r10 |
|---|---|---|---|
| nickel | 2.97445e-5, 7.43613e-5, 1.48723e-4 | 8.57357e-6, 8.57357e-5, 1.71471e-4 | 0.05 |
| vanadium | 7.93187e-5, 1.98297e-4, 3.96593e-4 | 2.28628e-5, 2.28628e-4, 4.57257e-4 | 0.05 |
| asphaltenes | 0.0793187, 0.198297, 0.396593 | 0.051215, 0.213396, 0.426792 | 0.12 |

## The 700 K rig: the window, the heat per kg (follow-up 4, option B)

- **The checks read the window, not the last cycle.** `aHotLongSumpCokesAndItsDepositFoulsTheTrays` asserts the
  deposit (0.4 of the coke from the fines credited over ticks 3000 to 9000) above 0 and the trays' fouling above 0; the
  last cycle's share and its asymptote stay a print. On the draft the last cycle passed whole (share 0, the old check
  failed); on r3: deposit 0.1846072 kg, fouling 1.583935e-4, last cycle residence 4686.5 s, share 1.71e-2.
- **The heat is pinned per kg the ledger booked as destroyed** over the window (the cracking's reactants, net of the
  cuts each conversion made). r3: 1.027178778e6 J over 1.611291904 kg, **6.374877047e5 J/kg** (the draft: 1.019871379e6
  J over 1.591878082 kg, 6.406717891e5 J/kg, -0.5 %). Old pins, each a sum over the window: 1.033347164e6 J (fit-r1,
  commit A's data), 1.024019329e6 J (form-r2). They
  summed an unsettled draw (below): the mass cracked followed the rig's schedule, not a law. The per-kg heat is the
  cracked cuts' mass-weighted `heatPerKg`; it moves only with which cuts crack.
- **Trace, one pair of runs** (the draft's data and commit A's cut and assay files, a temporary print every cycle, 100 ticks, not
  kept). The column's takes are bit-equal through tick 1600: 2.5 mol and -6.537929348e4 J each cycle. Certificates (0 of
  6 islands after tick 500 in both) and holds (none in both) never differ. **First cycle that differs: tick 1700, the
  take:** 1.11844341 mol on the draft, 1.14413182 mol on A's data (residence 8046.9 and 7866.2 s), the first cycle that takes
  less than 2.5 mol. Before it only the data differ: the sulfur the cracking converts (tick 700: 2.7366e-4 kg on the draft,
  2.7507e-4 kg on A's).
- **The alternation is the rig's.** From about tick 4000 both runs take 2.5 mol one cycle and nothing the next (residence
  0 in the empty cycle); the draft's window ends on an empty cycle, A's on a full one. A real column's level control draws the
  bottoms every moment at a steady residence; it does not alternate. Candidate, not checked: the feed's source delivers
  in lumps two cycles apart, and what makes the tick-1700 take depend on the tags (no mass of their own) is not traced
  (a drift trigger was not printed). No law changed.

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

## The 423 K desalter's own report (follow-up 5)

The sheet desalter at 423.15 K, the same feeds as the follow-up's check (light crude with 8 % wash water, medium with
5 %), at 10 bar and above. A temporary test method, removed.

| Crude | Pressure | Note `desalter.gas` | Power | `settling_water` | Wash | Removed | Water in oil |
|---|---|---|---|---|---|---|---|
| light | 10 bar | raised | 0 W | 0.2908 | 7.67 % | 0.1965 | 0.0226 |
| light | 15 bar | none | 40 044 W | 32.16 | 7.92 % | 0.9507 | 0 |
| light | 20, 30, 50 bar | none | 40 045 W | 32.09, 31.96, 31.71 | 7.92 % | 0.9507, 0.9505, 0.9501 | 0 |
| medium | 10 bar | raised | 0 W | 0.1676 | 4.89 % | 0.1225 | 0.0308 |
| medium | 15 bar | none | 40 026 W | 18.07 | 4.94 % | 0.9024 | 0 |
| medium | 20, 30, 50 bar | none | 40 026 W | 18.03, 17.93, 17.75 | 4.94 % | 0.9023, 0.9019, 0.9012 | 0 |

The main thread's candidate holds (read in the unit's report): at 423 K and 10 bar the feed flashes a gas, the grids are
shorted (`DesalterField.holds`), the power is 0 and the drops settle as the no-field 0.1 mm (N below 1). From 15 bar the
same feed holds no gas and removes 90 to 95 %. The pressure that holds no gas lies between 10 and 15 bar (not bisected).
A real hot desalter is held above its feed's bubble pressure for the same reason. No law changed.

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
- Follow-ups 3 to 5 (r3 fitted, option B), the 5 classes that pin the sulfur (`MaterialCorrosionTest`,
  `MaterialSoluteTest`, `SampleMaterialsTest`, `ColumnTagsTest`, `ContentsCardTest`, after the tutorial re-record): 39
  tests, 2 failures (the sample rates and the 700 K heat per kg, pinned after it); `SampleMaterialsTest` and
  `ColumnTagsTest` again (a temporary print of the four rates): 20 tests, 1 failure (the rates, pinned from the print);
  `SampleMaterialsTest` again: 0 failures. The 700 K trace pair and the 423 K report: temporary methods, removed.
- The batch branch at 7f959b458 (`main` 0.36.0) merged in (8c9b50532): `compileJava compileTestJava` only, no test run.
  The sulfur pins above were measured before that merge; no pinned class was rerun on main's code.
- Not run, left to the batch's final lane: the rest of the picks (about 900 classes, the 143 `columnGates` among them);
  `LanguageFilesTest` and `UnitTextTest` (no language file changed). Printed references that read a cut's sulfur or acid
  number move and are re-recorded there.

## What is left

- The batch's final lane over the unrun picks.
- Open, not worked on: the 700 K rig's draw alternates 2.5 mol and 0 between cycles; cause a candidate, not checked.
- No bitumen blend read (Kearl refused): the dilbit's heaviest sulfur and acid values are unchecked.
- The dilbit's flatter sulfur profile (above) would need a second constant per crude; not proposed.

## The bitumen blend check: Kearl (main thread, 2026-11-22)

The owner downloaded ExxonMobil's Kearl sheet (reference KEARL23B, a 3.8 wt% sulfur blend of acid number 2.1); it is kept
in the main thread's `tmp/kearl-assay/`, not in the repository. Each form was read on the sheet's own yields and cut
boiling points with one factor to its whole-crude value (`tmp/kearl-check/`); the residue above 550 °C is one cut on the
sheet. No data changed.

| Tag | Form over the sheet | Reading |
|---|---|---|
| Sulfur (`corrosion-form-r3`) | 0.94 to 1.09 on every cut from 250 °C up, 0.99 on the residue; 1.2 at 200 to 250 °C; 0.60 to 3.3 on the naphtha and kerosene, which hold 0.2 % of the sulfur | The form holds on a bitumen blend. Rms 0.48 in ln over twelve cuts, the naphtha's scatter again |
| Acid number (`corrosion-form-r2` constants) | 0.81 to 1.19 from 300 °C up, the residue 0.84 with the form summed over three slices of it (an estimate of its spread); 1.7 at 250 to 300 °C, 5.3 at 200 to 250 °C; 0.13 to 0.32 on the naphtha, whose values are at the sheet's resolution | Kept. The best two-sided refit (centre 735 K, widths 130 and 170 K) gains 0.11 in ln from 250 °C up and loses the naphtha |
| Nitrogen (`content-profile-r2`) | 0.93 to 1.12 from 450 °C up, 1.5 at 370 to 450 °C, 2.9 to 10 below 370 °C, where the sheet has 0.6 % of the nitrogen and the form 2.7 % | Kept: the TotalEnergies balances leave 2 to 12 % below 375 °C |
| Nickel, vanadium, asphaltenes | none below 550 °C on the sheet, as the form; on the mod's dilbit shares the mean above 550 °C is 0.89 of the sheet's (the generated dilbit has 40 % above 550 °C, the sheet 36 %) | Kept. The split inside the residue is not on the sheet |

- **The dilbit's `crude_pc12` sulfur, 7.79 wt%**: the sheet's highest value is its residue's mean, 6.6 wt%, which the form
  meets (0.99); the cut is the top of that residue. Read as consistent, not read directly. The 8 wt% cap stays.
- **The dilbit's highest acid number, 8.1 on `crude_pc09`**: the sheet's highest is 5.2 (500 to 550 °C). On the sheet's own
  yields the form peaks at 5.2. The mod's value is higher because the generated dilbit has 19 % of its mass between 378
  and 550 °C where the sheet has 31 % between 370 and 550 °C, and its target is 2.5 against 2.1: the generated grade's
  boiling curve (its `DILBIT_LIMIT` note), not the form.
