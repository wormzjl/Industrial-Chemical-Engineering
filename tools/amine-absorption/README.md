# Amine absorption tools

Batch `documentation/2026-12-25-amine-absorption/`. The scripts are the references of the batch's laws (`AqueousLaw`, and before it one amine's and sour water's,
`TrayRateLaw`), run against measured points; the record scripts write the amines' and the bound compounds' bundled records, and
the probe measures those records on the thermodynamic kernel.

## Entry points

| File | What it does |
|---|---|
| `dm-law.mjs` | The equilibrium law for hydrogen sulfide and carbon dioxide over aqueous MEA, DEA and MDEA (Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993): `constants` (against Edwards 1978), `curve`, `point`, `heat`, `check <csv>` (measured points against the law). Options `--ideal` (no interaction parameters), `--amh=<angstrom>` (the protonated amine's ion size), `--strong=<mol/kg>` (a strong acid's anion), `--summary` (a check without its rows). |
| `sour-water-law.mjs` | The sour water law (ammonia with hydrogen sulfide and carbon dioxide, Edwards 1978) on Edwards' measured points, with three activity forms, and at a refinery's strength; `point <C> <N> <S> <CO2>` (one state in full digits; `--form=`, `--anion=`, `--cation=`), `constants <C>`. |
| `tray-rate-law.mjs` | The rate law of an absorber's tray (plan D6): Murphree efficiencies of carbon dioxide, hydrogen sulfide and methyl mercaptan; `worked` (D6's numbers on the note's assumptions and on D6's properties), `reversible` (the gases at once beside the irreversible limit, and Olander's closed form), `point --<input>=<value>` (one tray in full digits). The reference of `science/masstransfer/TrayRateLaw`. |
| `measured-loadings.mjs`, `measured-loadings.csv` | The measured points of the batch's `MEASURED_LOADINGS_DATA.md` as the CSV `dm-law.mjs check` reads (molarities to molalities by Weiland 1998's density; weak rows marked). |
| `refit.mjs` | A refit of chosen interaction parameters of one amine on that CSV (Nelder-Mead with a ridge), with the check's summary for the refitted set. Slow: minutes per amine. |
| `selection-amines.json` | The `tools/compound-import` selection of the three amines (ChemSep). |
| `weiland-rows.mjs`, `weiland-rows.json` | Weiland's measured density, viscosity and Cp rows as JSON, read from the batch's data document; the flagged misprints left out. |
| `bound-candidates.json`, `bound-records.mjs` | The bound-gas compounds (amine + CO2, amine + H2S), their pair libraries and the amines with moved volume anchors: settings and the script that writes `records/`. |
| `records/` | Records the probe lays over the bundled ones: `amines`, `amines-anchored`, `bound-H`, `pairs`. Generated, never loaded by the mod. The other forms are at commit `690422d2e`. |
| `catalog-records.mjs` | Writes the bundled records of the amines, the bound compounds and their pair library (`src/main/resources/data/icheme/materials/`) from `records/` and `bound-candidates.json`; needs `tmp/dwsim-data/`. |
| `probe/AmineProbe.java`, `probe/run.sh` | The kernel measurement: `t1` (amines), `t2 <candidate> all` (pass lines), `t3` (counters), `t4` (water-amine pair), `scan`, `grid`, `edge`, `heat` (enthalpy of a bound compound against its parts), `whole` (the shipped list: fits, pair sources, identities, blends of two amines). `-Damines=bundled` measures the shipped records. Compiled with `javac` into `tmp/amine-probe/`, no Gradle. |
| `probe/tables.mjs` | The review's failure and worst-case tables from the output of `t2`. |

## One water chemistry: `aqueous-law.mjs`

The equilibrium of MEA, DEA, MDEA and ammonia, any of them together, with carbon dioxide, hydrogen sulfide and strong ions: the
law that joins `dm-law.mjs` and `sour-water-law.mjs`. Three layers:

- **Records** (`RECORDS`, at the top): the masters (neutral compounds with a total), the named constants over temperature, the
  species (their masters, protons released `p`, water taken up `w`, charge, ion size, the product of constants), the gases'
  Henry constants, the interaction sets with their cap, the strong ions. A new compound is new records.
- **Plan** (`plan(masters)`, cached by the list of masters): the species those masters can form, their matrix, and the cheapest exact
  algebra for each connected part: `linear` (one master), `pair` (one coupling, a quadratic), `star` (several masters on one hub,
  one equation) or `general` (Newton on a convex function).
- **Solver** (`solve(T, totals, options)`): names no compound except the hydrogen ion. `speciate(T, bases, C, S, options)` is its
  result as the checks read it.

`hardWired` is the same chemistry written out by hand on the constants of the two older scripts: the reference of the solver.

| Command | What it checks |
|---|---|
| `check1`, `check2 [csv]` | One amine alone, on a grid and on the measured points, against `dm-law.mjs`, without the interaction cap and with it. |
| `check3` | Ammonia alone against `sour-water-law.mjs` (`bromley`): Edwards' measured points, a refinery's strength, the stripper's water, the constants. |
| `check4` | Mixtures: ammonia in MDEA, MEA with MDEA, MEA with DEA and ammonia, and the limit of a trace base. |
| `check5 [states] [seed]` | Random states: failures, passes, the largest residual of each balance, the five worst states. |
| `proof records [states]` | Every state of the five checks through the records and through the reference, and the structures the plans chose. Minutes. |
| `proof general\|made-up [states]` | The general solve in place of the star; record sets with made-up species that are no star. Minutes. |
| `proof carbamate`, `proof cost`, `proof plans` | What the corrected ammonia carbamate moves; evaluations by structure; the matrix, water alone, one master alone, masters with a total of 0. |
| `plan <master> ...` | A system's plan and its matrix. |
| `point <C> --MDEA= --NH3= --CO2= --H2S= --anion= --cation=` | One state in full digits (also `--MEA=`, `--DEA=`). |

Options of the checks and of `point`: `--nocap` (no cap on the amine's molality in the interactions; `AqueousLaw` has the cap,
`dm-law.mjs` does not), `--general`, `--hardwired` (the reference), `--dmroot` (the reference with `dm-law.mjs`'s form of the
quadratic's root, which does not converge in some states where a strong anion exceeds the base), `--oldcarbamate` (water's activity
left in the ammonia carbamate, the form before its correction), `--density=<g/cm3>` (water's, in place of `dm-law.mjs`'s stand-in; the
states of `AqueousLawTest` take the engine's, up to 8e-4 from it).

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
