# fouling-corrosion

Writer of the `corrosion` sub-record of the twelve crude cuts (`crude_pc01` to `crude_pc12`): sulfur (wt%) and acid
number (mg KOH/g) as smooth forms of the cut's mid boiling point. Batch `2026-11-16-fouling-corrosion` made the
sub-record (WP1, plan section 6.4); batch `2026-11-16-solute-reaction-system` (tag spread, `TAG_SPREAD_REVIEW.md`)
replaced its fit by these forms.

## Run

From the repository root:

```bash
node tools/fouling-corrosion/cut-forms.mjs           # print the constants, the values, the checks and each assay's factor
node tools/fouling-corrosion/cut-forms.mjs --write   # and write them into properties/crude_pcNN.json
```

`--write` replaces the `sulfur_mass_percent`, `acid_number`, `source` and `revision` lines of each cut's `corrosion`
block and nothing else (line ends kept). A block of the same revision with other values is refused: bump `REVISION`.

## Method (`corrosion-form-r3`)

`theta` is the cut's mid boiling point in K, as `tools/crude-grades/content-profile.mjs` takes it.

- Sulfur `a_S * (max(0, (theta - 455) / (1100 - 455)) + 0.035 * (theta - 200) / (1100 - 200))` wt%: sulfur sits
  in the molecules and rises with the boiling range, from a trace in the naphtha (its mercaptans and sulfides: the
  small second term, which keeps every cut above 0) to the most in the residue. r3 is fitted by least squares on the log
  of cut over whole-crude sulfur, one free factor per crude (the catalog's own factor), and checked against the
  TotalEnergies assay sheets of Upper Zakum, Al Shaheen, Oman and Murban; a residue cut is compared with the form's mean
  over the model cuts in its range, on the medium crude's shares. The kerosene and heavier cuts are fixed to about 10 %
  (leave one crude out); the naphtha scatters by a factor of 60 between the sheets and is not.
- Acid number `a_A * exp(-((theta - 740) / 150) ^ 2)` mg KOH/g: the naphthenic acids sit mainly in the gas oils, with
  little in the naphtha, a peak in the vacuum gas oil range and less again in the residue.
- `a_S = 4.50188`, `a_A = 0.81997`: the medium crude (basis mass, the light ends carry neither) reads 1.5 wt% sulfur and
  acid number 0.3.

The values are the default profile of the `sulfur` and `acid` tags (`MaterialCatalog.contentProfile`). Each assay
states its own whole-crude sulfur and acid number in its `content` block's targets; the catalog meets each with one
factor on these values. The fouling numbers are not fitted: TEMA rows (light cuts 0, crude and heavy 0.0005, residue
0.0018); the law raises the 0.0005 class to 0.0009 from 260 °C (`FoulingLaw.asymptote`).

| Cut | 01 | 02 | 03 | 04 | 05 | 06 | 07 | 08 | 09 | 10 | 11 | 12 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Mid boiling point, °C | 59 | 109 | 159 | 207 | 256 | 305 | 354 | 414 | 500 | 600 | 700 | 800 |
| Sulfur, wt% | 0.023 | 0.032 | 0.041 | 0.226 | 0.575 | 0.924 | 1.273 | 1.705 | 2.321 | 3.036 | 3.752 | 4.467 |
| Acid number | 0.0005 | 0.0028 | 0.012 | 0.041 | 0.114 | 0.255 | 0.463 | 0.724 | 0.781 | 0.373 | 0.073 | 0.006 |

| Assay | Sulfur target | At factor 1 | Factor | Acid target | At factor 1 | Factor |
|---|---|---|---|---|---|---|
| light_crude | 0.2 | 0.810 | 0.247 | 0.1 | 0.224 | 0.446 |
| medium_crude | 1.5 | 1.500 | 1.000 | 0.3 | 0.300 | 1.000 |
| heavy_crude | 3 | 2.452 | 1.224 | 1.5 | 0.234 | 6.42 |
| oil_sand_dilbit | 3.74 | 2.145 | 1.744 | 2.5 | 0.241 | 10.38 |

The dilbit's factor puts 7.79 wt% on `crude_pc12`, under the sulfur tag's 8 wt% cap: the cap no longer cuts any bundled
crude (the heavy crude's `crude_pc12` reads 5.47). The highest residue sulfur on the sheets checked is 5.2 wt% (Al
Shaheen above 580 °C). Its largest acid number after the factor is 8.1, inside the reader's [0, 20].

## History

- 2026-11-16, `corrosion-fit-r1` (batch 2026-11-16-fouling-corrosion, WP1): `fit-cuts.mjs` fitted twelve free
  non-decreasing values to the four assays' whole crudes (minimax); the shared cuts could not meet them (worst residual
  43 %), and the result put 0.02 wt% sulfur on every cut to 378 °C and no acid below 550 °C.
- 2026-11-22, `corrosion-form-r2` (batch 2026-11-16-solute-reaction-system, tag spread): `fit-cuts.mjs` replaced by
  `cut-forms.mjs`; each assay states its own acid number, so no fit across the assays is needed.
- 2026-11-22, `corrosion-form-r3` (same batch): the sulfur form gains the linear term, so no cut reads 0 (r2 had 0, 0
  and 0.0009 wt% on `crude_pc01` to `crude_pc03`); the acid number is unchanged.
  Its constants are fitted to the four TotalEnergies sheets above (before: chosen to meet the main thread's ranges).
