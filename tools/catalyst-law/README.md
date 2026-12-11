# catalyst-law

The law check of batch `2026-12-11-catalyst-trickle-bed` (`documentation/2026-12-11-catalyst-trickle-bed/CATALYST_REACTOR_REVIEW.md`, section 6). Node only; no mod code. It runs the planned catalyst and trickle-bed laws on the bundled cuts and assays, so that a law's form and constants are checked on the mod's own inputs before any work package builds them.

## The source of the numbers

- The feeds: `src/main/resources/data/icheme/materials/properties/crude_pc01.json` to `crude_pc12.json` (boiling point, molar mass, density, formula, viscosity table, the `content` and `corrosion` blocks) and `assays/*.json` (cut amounts, content targets). The script reads them at each run.
- The constants: in the script, each with a mark in its comment. READ: seen on a page (the review's section 9 names the source). DERIVED: arithmetic on read values. RECALLED: from memory, to be read before the build. FIT: a game fit.

## How to run

From the worktree root (about three minutes; check 2's sensitivity runs twelve catalyst lives):

```bash
node tools/catalyst-law/law.mjs
```

It prints:

1. The calibration of the sulfur classes on Korsten and Hoffmann's lumped rate (vacuum gas oil, 370 °C, 10 MPa).
2. Check 1: diesel desulfurisation depth for the reference catalyst and a designed catalyst, against an industrial anchor.
3. Check 2: four catalyst designs on the heavy crude's vacuum residue over 8000 hours: activity, metals held, pore mouth, end of life.
4. Check 3: hydrogen taken by hydrocracking from the cuts' formulas, with the adiabatic temperature rise.
5. Check 4: particle size against effectiveness and pressure drop.
6. Check 5: pilot against commercial bed heights at one space velocity: mass fluxes, pressure drop, liquid saturation, wetting.

## History

- 2026-12-11: written for the design review. No fixture is made from it yet; work package K0 of the plan turns it into the reference run of the built laws, as `tools/cracking-law/` is for thermal cracking.
