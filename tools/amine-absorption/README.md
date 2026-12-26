# Amine absorption tools

Batch `documentation/2026-12-25-amine-absorption/`. The scripts are the references of the batch's laws (`AmineLaw`, `SourWaterLaw`,
`TrayRateLaw`), run against measured points; the record scripts write the amines' and the bound compounds' bundled records, and
the probe measures those records on the thermodynamic kernel.

## Entry points

| File | What it does |
|---|---|
| `dm-law.mjs` | The equilibrium law for hydrogen sulfide and carbon dioxide over aqueous MEA, DEA and MDEA (Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993): `constants` (against Edwards 1978), `curve`, `point`, `heat`, `check <csv>` (measured points against the law). Options `--ideal` (no interaction parameters), `--amh=<angstrom>` (the protonated amine's ion size), `--strong=<mol/kg>` (a strong acid's anion), `--summary` (a check without its rows). |
| `sour-water-law.mjs` | The sour water law (ammonia with hydrogen sulfide and carbon dioxide, Edwards 1978) on Edwards' measured points, with three activity forms, and at a refinery's strength; `point <C> <N> <S> <CO2>` (one state in full digits; `--form=`, `--anion=`, `--cation=`), `constants <C>`. |
| `tray-rate-law.mjs` | The rate law of an absorber's tray (plan D6): Murphree efficiencies of hydrogen sulfide and carbon dioxide; `worked` (D6's numbers on the note's assumptions and on D6's properties), `point --<input>=<value>` (one tray in full digits). The reference of `science/masstransfer/TrayRateLaw`. |
| `measured-loadings.mjs`, `measured-loadings.csv` | The measured points of the batch's `MEASURED_LOADINGS_DATA.md` as the CSV `dm-law.mjs check` reads (molarities to molalities by Weiland 1998's density; weak rows marked). |
| `refit.mjs` | A refit of chosen interaction parameters of one amine on that CSV (Nelder-Mead with a ridge), with the check's summary for the refitted set. Slow: minutes per amine. |
| `selection-amines.json` | The `tools/compound-import` selection of the three amines (ChemSep). |
| `weiland-rows.mjs`, `weiland-rows.json` | Weiland's measured density, viscosity and Cp rows as JSON, read from the batch's data document; the flagged misprints left out. |
| `bound-candidates.json`, `bound-records.mjs` | The bound-gas compounds (amine + CO2, amine + H2S), their pair libraries and the amines with moved volume anchors: settings and the script that writes `records/`. |
| `records/` | Records the probe lays over the bundled ones: `amines`, `amines-anchored`, `bound-H`, `pairs`. Generated, never loaded by the mod. The other forms are at commit `690422d2e`. |
| `catalog-records.mjs` | Writes the bundled records of the amines, the bound compounds and their pair library (`src/main/resources/data/icheme/materials/`) from `records/` and `bound-candidates.json`; needs `tmp/dwsim-data/`. |
| `probe/AmineProbe.java`, `probe/run.sh` | The kernel measurement: `t1` (amines), `t2 <candidate> all` (pass lines), `t3` (counters), `t4` (water-amine pair), `scan`, `grid`, `edge`, `heat` (enthalpy of a bound compound against its parts), `whole` (the shipped list: fits, pair sources, identities, blends of two amines). `-Damines=bundled` measures the shipped records. Compiled with `javac` into `tmp/amine-probe/`, no Gradle. |
| `probe/tables.mjs` | The review's failure and worst-case tables from the output of `t2`. |

## How to run

From the repository root. The law scripts need Node alone:

```bash
node tools/amine-absorption/dm-law.mjs constants
node tools/amine-absorption/sour-water-law.mjs constants 25
node tools/amine-absorption/tray-rate-law.mjs worked
bash tools/amine-absorption/probe/run.sh whole
```

The probe needs a JDK and the jars of the Gradle cache. The commands of the record work, in order: section 7 of `BOUND_GAS_COMPOUNDS_REVIEW.md` in the batch folder.

## History

- 2026-12-25: `dm-law.mjs` with the batch's papers (`ec4de491d`); `sour-water-law.mjs` on Edwards' points (`91670ae4a`).
- 2026-12-25: the record settings, scripts and the kernel probe (`fed137e62`, `5531dc48a`); the law on 206 measured points and
  `tray-rate-law.mjs` (`dbc147414`); `catalog-records.mjs` writes the shipped records (`c7cc138dc`).
- 2026-12-25: single states in full digits as references of the Java classes (`b048d4f03`, `b316e769e`, `fc2db24d2`,
  `32b876424`); bound hydrogen sulfide weighs its amine plus its gas (`8480bceae`).
