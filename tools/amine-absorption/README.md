# Amine absorption tools

Batch `documentation/2026-12-25-amine-absorption/`.

| File | What it does |
|---|---|
| `dm-law.mjs` | The equilibrium law for hydrogen sulfide and carbon dioxide over aqueous MEA, DEA and MDEA (Deshmukh and Mather's model with the constants of Weiland, Chakravarty and Mather 1993): `constants` (against Edwards 1978), `curve`, `point`, `heat`, `check <csv>` (measured points against the law). Options `--ideal` (no interaction parameters), `--amh=<angstrom>` (the protonated amine's ion size). |

Run: `node tools/amine-absorption/dm-law.mjs constants`. No dependency beyond Node.
