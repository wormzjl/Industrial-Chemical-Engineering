# crude-grades

**Purpose:** these scripts generate the open crude data of work packages O3 and O4:
- the four generated crude grades, as assay records and client-preset drafts;
- the Twu 1985 liquid-viscosity tables of the twelve shared cuts;
- the one-term liquid-mixture pair coefficient G, refitted to ECCC whole-crude viscosities.

**Batch:** [2026-11-04-open-thermo-data](../../documentation/2026-11-04-open-thermo-data/README.md); see the decisions E10 to E14 in `OPEN_DATA_PLAN.md` and section 6 of `CRUDE_GRADES_REVIEW.md`.

**Status:** generator. The scripts write nothing under `src/`, except `content-profile.mjs --write` (the cuts' `content` blocks); O4 copied the cut tables and the `liquid_mixture` block into the material records, and O3 the assays and the presets. Since then `validate.mjs`'s "current rule" is the O4 rule, and `method.mjs`'s `current_java_equivalent` describes the removed form.

## How to run

The scripts need Node 18 or later and no packages. Run them from the repository root, in this order:

```
node tools/crude-grades/cut-tables.mjs   # 1  cut-viscosity/crude_pcNN.viscosity.liquid.json, summary.json
node tools/crude-grades/fit-g.mjs [csv]  # 2  g-fit.json, g-fit.md
node tools/crude-grades/grades.mjs       # 3  assays/<id>.json, grades.json
node tools/crude-grades/method.mjs       # 4  crude_pr78.liquid_mixture.json (needs 2)
node tools/crude-grades/presets.mjs      # 5  presets/mixturepreset, presets/columnpreset, presets/README.json (needs 3)
node tools/crude-grades/validate.mjs     # 6  validation.md, validation.json (needs 2, 3)
node tools/crude-grades/thermochemistry.mjs  # 7  thermochemistry/ and flammability/crude_pcNN.json wrappers (O9)
node tools/crude-grades/content-profile.mjs [--write]  # 8  the cuts' content blocks and holdup weights: prints them; --write puts them in properties/crude_pcNN.json
```

**Inputs:**
- The bundled material records under `src/main/resources/data/icheme/materials/`, read only:
  - `properties/crude_pc*.json` and the seven light-end records;
  - `methods/crude_pr78.json`.
- The Tia Juana client templates the presets are sized against: `reference/tia_juana.mixturepreset.json` and `reference/tia_juana.columnpreset.json`, the files bundled under `src/main/resources/assets/icheme/` until O3 (copied from 8396d8d98).
- The ECCC CSV. The default path is the main checkout's `research/2026-11-04-open-thermo-data/eccc-oil-database/`. Override it with the variable `ECCC_CSV` or the first argument of `fit-g.mjs`.

**Output:** `tmp/crude-grades/out/`, or the folder in the variable `CRUDE_GRADES_OUT`. JSON files use 2-space indentation and CRLF line ends, the same as the working-tree copies of the bundled files.

**The CSV is untrusted data.** The script decodes it as ISO-8859-1 and splits it into fields; no field is ever evaluated. Its source and licence: Environment and Climate Change Canada, *Environment Canada Crude Oil and Petroleum Product Database*, 2021-01-22. Contains information licensed under the Open Government Licence - Canada.

## Entry points and library

| File | Role |
|---|---|
| `cut-tables.mjs` | Builds the Twu 1985 + ASTM D341 kinematic viscosity, times the Rackett density anchored at the standard density, capped at 1e12 Pa s. The table has 608 nodes from 293.15 to 900 K, on the template grid of `crude_pc05.json`. Revision `twu-1985-d341-r1`. |
| `fit-g.mjs` | Fits G by least squares in ln mu to the ECCC crude set, with exclusion rules R1 to R5. |
| `grades.mjs` | Builds the light, medium, heavy and oil-sand dilbit grades. Each is a Riazi 1989 TBP distribution on the shared cuts, shape first, with each grade's `content` targets (sulfur, resins, asphaltenes, acid number, chloride). Revision `generated-r3`. |
| `method.mjs` | Writes the proposed `liquid_mixture` block (`cut_pair_v1`, revision `eccc-cut-pair-r1`) and its exact equivalent for the current Java. |
| `presets.mjs` | Writes the mixture and column preset drafts. These need a solver check. |
| `validate.mjs` | Writes the per-grade validation against the ECCC references, and each cut table's ratio to the Dalia table. |
| `thermochemistry.mjs` | O9 form S2: the cuts' thermochemistry and flammability sub-records, estimated: formula CHx from Cragoe 1929 hydrogen at the cut's molar mass, formation enthalpy back-computed so that Hess gives Cragoe's net heat; Burgess-Wheeler lower limit (LFL x LHV = 4319 vol% kJ/mol), no upper limit. Revisions `cragoe-1929-chx-r1`, `burgess-wheeler-r1`. `tools/compound-import/insert-subrecord.mjs <key> <out>/<key> src/main/resources/data/icheme/materials` writes them in. |
| `content-profile.mjs` | Batch 2026-11-16-solute-reaction-system, WP1: the cuts' default solute profile, a `content` sub-record (revision `content-profile-r1`) for nitrogen, resins, asphaltenes, nickel and vanadium, one form over the cut's mid boiling point per tag, its constant fitted so that the medium crude has 0.15 wt% N, 9 wt% resins, 3 wt% asphaltenes, 15 mg/kg Ni and 40 mg/kg V. Checks each value against its tag's cap and asphaltenes plus resins below 0.9. Prints the blocks and the medium crude's whole values; `--write` inserts the blocks after each cut's `corrosion` block. Since `content-profile-r3` each block also holds `holdup_weight` (the holdup weight): `h = ln(1 + mu_cut / mu_water) / sigma_ow^1.2` at 393.15 K over crude_pc12's, `mu_cut` the record's liquid viscosity table (`evalTable`), `sigma_ow = sigma_water - sigma_cut` (Antonoff), `sigma_cut` by Brock and Bird (1955) from the record's pr78 Tc, Pc and its Tb, water 0.2321 mPa s and 54.96 mN/m (IAPWS); a construction, not a measurement. It prints each cut's viscosity, tension, oil-water tension and weight, and the medium crude's content over the even content. |
| `lib/materials.mjs` | Loads the records and evaluates the game's `log_table` and its liquid-source rule. |
| `lib/correlations.mjs` | API gravity, Twu 1985, ASTM D341 and the Rackett density. |
| `lib/grades.mjs` | The Riazi distribution, the cut bins, the light-end split, the yields and the solvers. |
| `lib/mixture.mjs` | The mixture rule: ln mu = sum x ln mu_i + G (x_cut^2 - sum x_i^2). |
| `lib/eccc.mjs` | The CSV reader. |
| `lib/out.mjs` | The JSON and text writers. |
| `reference/` | The two Tia Juana client templates `presets.mjs` sizes the grades against (input only). |

## History

- 2026-11-04: Promoted from the research scripts in `tmp/crude-grades/` (CRUDE_GRADES_REVIEW sections 1 to 5), after the owner's decisions E10 to E14. In the same change:
  - the density rule for nu to mu moved from the API MPMS 11.1 expansion to the Rackett form, which holds up to 900 K;
  - G was refitted on the full ECCC crude set.
- 2026-11-04: O4 applied the outputs: the 12 cut tables (`twu-1985-d341-r1`) into `properties/crude_pc01..12.json` and the proposed block (`cut_pair_v1`, G = 1.0956, `eccc-cut-pair-r1`) into `methods/crude_pr78.json`. A re-run on 50d6c506f gave every output byte for byte.
- 2026-11-05: O3 applied the outputs: the four assays (`generated-r1`) into `assays/`, the medium grade's column draft as the default column preset `presets/column_medium_crude.json` (unchanged after the solver check, CRUDE_GRADES_APPLY_REVIEW.md), and the client drafts into `assets/icheme/columnpreset/` and `mixturepreset/` with their en_us names. The Tia Juana client templates left `src/main`, so `presets.mjs` reads their copies in `reference/`; a re-run of `presets.mjs` on the same `grades.json` gave every preset output byte for byte.
- 2026-11-08 (O9 form S2, decision E23): `thermochemistry.mjs` added; its 12 + 12 wrappers (`tmp/o9-combustion/s2-crude/`; Hess gives R3's F1 heat for every cut) inserted into `properties/crude_pc01..12.json` by `tools/compound-import/insert-subrecord.mjs`. See COMBUSTION_DATA_APPLY_REVIEW.md.
- 2026-11-16 (batch 2026-11-16-solute-reaction-system, WP1): `content-profile.mjs` added; `--write` put the `content` blocks (`content-profile-r1`) into `properties/crude_pc01..12.json`.
- 2026-11-17 (same batch, WP3b step 1b): `content-profile.mjs` re-anchored to the measured medium crude (resins 6 wt%, asphaltenes 4 wt%, Alaska North Slope [2015]) with the residue shares 0.2, 0.5, 1; `--write` now replaces a block of an older revision in place and wrote `content-profile-r2` (crude_pc12: resins 0.333 + asphaltenes 0.397 = 0.729, was 0.875).
- 2026-11-17 (same batch, WP3b step 2): `grades.mjs` writes each assay's `content` block (`targets`: the specification's sulfur, the resins and asphaltenes of the ECCC oil named in `CONTENT`, 91 mg/kg chloride with one sixth hydrolysable) and the evidence line `SULFUR_CARRIED`; the four assays regenerated as `generated-r2`, otherwise byte for byte.
- 2026-11-17 (same batch, WP5v, form A, owner: "A, G as today"): `lib/mixture.mjs` holds the particle factor (`mooney_excess_v1`: Mooney on the excess of a liquid's asphaltenes and cores over its cuts' default contents, Luo and Gu 2007); `fit-g.mjs` reports the residuals with it at the unchanged G (representable rms of ln 0.638 to 0.577), `grades.mjs` and `validate.mjs` print each grade's viscosity with it. G and every written output are unchanged.
- 2026-11-22 (same batch, tag spread): `grades.mjs` puts each grade's own acid number in its `content` block's targets (`acid_number`: light 0.1, medium 0.3, heavy 1.5, dilbit 2.5 mg KOH/g, the values the fouling and corrosion plan took); the four assays regenerated as `generated-r3`, otherwise byte for byte. The cuts' sulfur and acid number are now forms written by `tools/fouling-corrosion/cut-forms.mjs`.
- 2026-11-22 (same batch, CONTENTS_DISPLAY_REVIEW.md, the holdup weight): `content-profile.mjs` writes `holdup_weight` into each block, `content-profile-r3` (crude_pc01 0.016327 to crude_pc12 1).
- 2026-11-22 (same batch, tooling cleanup, `TOOLING_CLEANUP_REVIEW.md`): the ECCC licence named where the batch's data rests on ECCC oils. `content-profile.mjs`'s source text cites Alaska North Slope [2015] (2713.1) with the database (2021-01-22) and "Open Government Licence - Canada", worded as `methods/crude_pr78.json` words it; `--write` now replaces in place a block of the same revision that differs only in its source text (a source text is no value), and wrote the twelve `crude_pcNN.json` blocks with every number and `content-profile-r3` unchanged. `grades.mjs` writes the evidence line `CONTENT_SOURCE` in each assay (the ECCC oil of its resins and asphaltenes, the database and the licence; acid number and chloride the batch's own); the four assays gain that one line, otherwise byte for byte, still `generated-r3`.
- 2026-12-12 (batch 2026-12-12-catalyst-records, K1): `content-profile.mjs` writes the part tags' shares (`hindered_sulfur`, `refractory_sulfur`: together 0 at a normal boiling point of 270 C to 0.6 from 350 C, split 26 to 15; `asphaltene_nickel`, `asphaltene_vanadium`: 1.26 a / (1.26 a + r)) and `saturable_hydrogen` (half a mole of H2 per mole of aromatic carbon, aromatic share 0.4 (2.2 - H/C)), `content-profile-r4`.
