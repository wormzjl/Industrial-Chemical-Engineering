# Network rows model

An isothermal model of one backward-Euler network step in Node: fittings with a volume, each device (pipe, check valve, flow valve, back-pressure valve, pump, compressor) as one equation with no chosen state. It tests the form of proposal P1 in [ENGINE_STRUCTURE_REVIEW.md](../../documentation/2026-12-30-engine-structure-review/ENGINE_STRUCTURE_REVIEW.md). It is not the engine's solver: no heat, phases or composition, static columns fixed, dense matrix.

**What it cannot show:** in the engine a fitting's pressure can fall as more flows in, because liquid evaporates and cools the gas. The review's check on held jobs measured this, so "one answer per step" holds for this model only.

| File | Run | Gives |
|---|---|---|
| `model.mjs` | (imported) | The equations, the Newton, and the fallback with extra storage |
| `cases.mjs` | `node cases.mjs` | Nine cases from eight recorded holds at fitting volumes of 0, 1 and 20 m of line |
| `random.mjs` | `node random.mjs 1 170 > a.json` | Random networks 1 to 170 at four volumes (stops at 40 s) |
| `merge.mjs` | `node merge.mjs a.json b.json` | The counts of several runs together |
| `scale.mjs` | `node scale.mjs 100 30` | Newton iterations and device changes at 100 fittings, 30 networks (stops at 45 s) |

Each run is one process on one core; run several side by side.
