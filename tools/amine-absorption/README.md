# Amine absorption tools

Batch `documentation/2026-12-25-amine-absorption/`.

| File | What it does |
|---|---|
| `dm-law.mjs` | The equilibrium law for hydrogen sulfide and carbon dioxide over aqueous MEA, DEA and MDEA (Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993): `constants` (against Edwards 1978), `curve`, `point`, `heat`, `check <csv>` (measured points against the law). Options `--ideal` (no interaction parameters), `--amh=<angstrom>` (the protonated amine's ion size), `--strong=<mol/kg>` (a strong acid's anion), `--summary` (a check without its rows). |
| `sour-water-law.mjs` | The sour water law (ammonia with hydrogen sulfide and carbon dioxide, Edwards 1978) on Edwards' measured points, with three activity forms, and at a refinery's strength. |
| `measured-loadings.mjs`, `measured-loadings.csv` | The measured points of the batch's `MEASURED_LOADINGS_DATA.md` as the CSV `dm-law.mjs check` reads (molarities to molalities by Weiland 1998's density; weak rows marked). |
| `refit.mjs` | A refit of chosen interaction parameters of one amine on that CSV (Nelder-Mead with a ridge), with the check's summary for the refitted set. Slow: minutes per amine. |

Run: `node tools/amine-absorption/dm-law.mjs constants`. No dependency beyond Node.
