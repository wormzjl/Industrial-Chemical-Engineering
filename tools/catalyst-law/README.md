# catalyst-law

The law check of batch `2026-12-11-catalyst-trickle-bed` (`documentation/2026-12-11-catalyst-trickle-bed/CATALYST_REACTOR_REVIEW.md`, section 6). Node only; no mod code. It runs the planned catalyst and trickle-bed laws on the bundled cuts and assays, so that a law's form and constants are checked on the mod's own inputs before any work package builds them.

## The source of the numbers

- The feeds: `src/main/resources/data/icheme/materials/properties/crude_pc01.json` to `crude_pc12.json` (boiling point, molar mass, density, formula, viscosity table, the `content` and `corrosion` blocks) and `assays/*.json` (cut amounts, content targets). The script reads them at each run.
- The constants: in the script, each with a mark in its comment. READ: seen on the paper's page (the review's sections 5 and 8 name the paper and the equation). DERIVED: arithmetic on read values. RECALLED: from memory, to be read before the build. FIT: a game fit.
- Measured points of three papers (Korsten and Hoffmann 1996, Alvarez and Ancheyta 2008, Ma, Sakanishi and Mochida 1994) stand in the script as the values the checks compare with. Points from a figure are read by eye, about ±10 %.

## How to run

From the worktree root (about six minutes; check 3 runs some sixty catalyst lives):

```bash
node tools/catalyst-law/law.mjs
```

It prints, in this order:

1. Calibration 1: the sulfur classes' constants from Ma's batch constants, with the energies and the hydrogen sulfide constant his rows give, and the rate kept when hydrogen sulfide is added, by compound.
2. Check 1: Korsten and Hoffmann's pilot points, with nothing fitted; then other forms of the hydrogen and hydrogen sulfide terms scored on the same sixteen points (the law is the first row; the others are tests), with the gas rate's effect of each form.
3. Check 2: diesel desulfurisation depth against an industrial anchor, with two, three and four sulfur classes.
4. Calibration 2: the bound sulfur of a residue on Alvarez and Ancheyta's points.
5. Calibration 3: the coke level on eleven measured levels (six papers): the forms of the catalyst term by fit, the temperature term, and the reads that are not in the fit (pressure series, the support alone, feeds without asphaltenes).
6. Check 3 (it also prints the model against measured ageing, Tamm 1981 and Dautzenberg 1978, with nothing fitted on it): catalyst life: Newson's cases (three numbers fitted at the start of a run, the metals' free share on the one measured life; his one-lump picture beside it), four designs on the heavy crude's vacuum residue, the order's sensitivity to the metals' carriers, and coke level and life against hydrogen.
7. Check 4: Stangeland's hydrocracking kernel on the twelve cuts, once through and as Mohanty's plant with recycle; hydrogen taken from the cuts' formulas; (c) the kernel's parameters fitted on read product splits of three acid supports.
8. Check 5: particle size against effectiveness and pressure drop.
9. Check 6: pilot against commercial bed heights at one space velocity: mass fluxes, pressure drop, liquid saturation, wetting.
10. Check 7: composition (`CATALYST_COMPOSITION_PLAN.md`): sweeps of loading, promoter ratio, metal pair, preparation, phosphorus and the support's pore diameter, and read recipes against the diesel anchor.

A quick run of the sulfur law only (calibration 1, checks 1 and 2; under a minute): `LAW_STOP=2 node tools/catalyst-law/law.mjs`; `LAW_STOP=3` ends after the coke level's calibration. `COKE_SURFACE` and `COKE_HYD` run the whole check on another power of the surface and strength of the hydrogenation term (0.5 and 0.6 by default); `COKE_MATSUSHITA=used` reads that paper's carbon as wt% of the used catalyst. A whole run on another form of the hydrogen and hydrogen sulfide terms: `LAW_FORM=earlier node tools/catalyst-law/law.mjs` (the law before the plan's T13; `ratio45`, `ratio10`, `blend`, `route`, `froment` are the other tests).

It throws if a kernel's shares do not sum to one or one of them is negative, if the products' mass is not the feed's plus the hydrogen, if deposit and coke exceed a pellet's pore volume, or if the fit on Newson's start does not close.

## History

- 2026-12-11: written for the design review. No fixture is made from it yet; work package K0 of the plan turns it into the reference run of the built laws, as `tools/cracking-law/` is for thermal cracking.
- 2026-12-11: built again on the eleven fetched papers (review revision 2): the sulfur classes from Ma's absolute constants, Korsten and Hoffmann's pilot as a check, a bound sulfur class, the read hindrance law and deposit density with no fill factor, Stangeland's kernel, Larachi's corrected form.
- 2026-12-11: composition laws (finished texture from the support and the oxides, the layer cap, the pair's functions, phosphorus, a chelated preparation), checks 7 and 4c, and check 3 against measured ageing, after the owner's second set of papers.
- 2026-12-11: check 1's tests of other hydrogen and hydrogen sulfide forms (Vanrysselberghe and Froment 1996; Egorova and Prins 2004), calibration 1's test on Ma's rows with hydrogen sulfide added, the quick run.
- 2026-12-11: the form in dissolved-concentration terms (`conc`) after the owner's remark on hydrogen solubility; `LAW_FORM` and `LAW_ORDER` for a whole run on a test form.
- 2026-12-11: the owner's decisions. The sulfur law is now the form in dissolved-concentration terms (order 0.25 in dissolved hydrogen, hydrogen sulfide on its ratio to hydrogen); the earlier form is the test `earlier`. The coke level falls with the dissolved hydrogen and rises with temperature (check 3d).
- 2026-12-12: calibration 3, the coke level on eleven measured levels (Richardson 1996, Gualda 1996, Matsushita 2004 in Fuel 83, 1669, Marafi 2001): per mass with the square root of the surface, a hydrogenation term and a feed term that saturates in the asphaltenes; check 3d prints Richardson's fitted curve beside the power law. The life model's sulfur sites are lost under the metals' deposit in the whole pellet.
