# catalyst-law

The law check of batch `2026-12-11-catalyst-trickle-bed` (`documentation/2026-12-11-catalyst-trickle-bed/CATALYST_REACTOR_REVIEW.md`, section 6). Node only; no mod code. It runs the planned catalyst and trickle-bed laws on the bundled cuts and assays, so that a law's form and constants are checked on the mod's own inputs before any work package builds them.

## The source of the numbers

- The feeds: `src/main/resources/data/icheme/materials/properties/crude_pc01.json` to `crude_pc12.json` (boiling point, molar mass, density, formula, viscosity table, the `content` and `corrosion` blocks) and `assays/*.json` (cut amounts, content targets). The script reads them at each run.
- The constants: in the script, each with a mark in its comment. READ: seen on the paper's page (the review's sections 5 and 8 name the paper and the equation). DERIVED: arithmetic on read values. RECALLED: from memory, to be read before the build. FIT: a game fit.
- Measured points of three papers (Korsten and Hoffmann 1996, Alvarez and Ancheyta 2008, Ma, Sakanishi and Mochida 1994) stand in the script as the values the checks compare with. Points from a figure are read by eye, about ±10 %.

## How to run

From the worktree root (about eight minutes; check 3 runs some sixty catalyst lives and fits the metals' constants on them):

```bash
node tools/catalyst-law/law.mjs
```

`node tools/catalyst-law/law.mjs --fixture` is the same whole run (about eight minutes); at its end it writes `tools/catalyst-law/catalyst-law.json`, the constants and cases the build's tests compare with, and checks that every number in it is finite.

It prints, in this order:

1. Calibration 1: the sulfur classes' constants from Ma's batch constants, with the energies and the hydrogen sulfide constant his rows give, the promoter's lift by class, and the rate kept when hydrogen sulfide is added, by compound.
2. Check 1: Korsten and Hoffmann's pilot points; then other forms of the hydrogen and hydrogen sulfide terms scored on the same sixteen points (the law is the first row; the others are tests), with the gas rate's effect of each form; the fit of the law's two powers (K0.1); the pilot with the hydrogenation function at a share of its fresh value (K0.4).
3. Check 2: diesel desulfurisation depth against an industrial anchor, with two, three and four sulfur classes.
4. Check 2b: the hydrogen a diesel takes (sulfur by route, nitrogen, saturation's capacity, equilibrium and rate) and its adiabatic rise against a plant's bed.
5. Calibration 2: the bound sulfur of a residue on Alvarez and Ancheyta's points (the capacity by fit), asphaltene conversion on their asphaltene points, and the bed cut in two against the bed in one piece (K0.7).
6. Calibration 3: the held coke (whole layer, clearing hydrogen, energy, precursors) on measured levels and two pressure series, its hardening on a plant's 0.9 °C a month, and what is not in the fit (Tamm's first loss, Toulhoat, Dautzenberg, Chen, Gualda's sites, the support alone, a vacuum gas oil against a read level).
   Calibration 5 follows it: acid removal, the constant with the coke at its level, and its checks.
7. Check 3 (it also prints the model against measured ageing, Tamm 1981 and Dautzenberg 1978, with nothing fitted on it): catalyst life: Newson's cases (the start fitted on his numbers; the enrichment and free nickel's factor on the pilot's metals, free vanadium's constant on the one measured life; his one-lump picture beside it), the runs at one product sulfur, the pilot's nickel and vanadium, four designs on the heavy crude's vacuum residue, the order's sensitivity to the metals' carriers, and coke level and life against hydrogen.
8. Check 4: Stangeland's hydrocracking kernel on the twelve cuts, once through and as Mohanty's plant with recycle; hydrogen taken from the cuts' formulas; (c) the kernel's parameters fitted on read product splits of three acid supports; nitrogen on the acid function (K0.5).
9. Check 5: particle size against effectiveness and pressure drop.
10. Check 6: pilot against commercial bed heights at one space velocity: mass fluxes, pressure drop, liquid saturation, wetting.
11. Check 7: composition (`CATALYST_COMPOSITION_PLAN.md`): sweeps of loading, promoter ratio, metal pair, preparation, phosphorus and the support's pore diameter, and read recipes against the diesel anchor.

A quick run of the sulfur law only (calibration 1, checks 1, 2 and 2b; under a minute): `LAW_STOP=2 node tools/catalyst-law/law.mjs` (`LAW_STOP=2b` ends at the same place); `LAW_STOP=3` ends after the coke level's calibration; `LAW_STOP=3a` ends check 3 after the runs at one product sulfur and the plant's case. `LAW_KM`, `LAW_ENRICH` and `LAW_RNI` pin free vanadium's constant, the enrichment and free nickel's factor in place of their fits in check 3, for a quicker run. `LAW_GATE=0` is a test: the asphaltene metals on the free metals' constant (the form before K0.3). `LAW_BOUND=share` is the bound sulfur's rule before the capacity: four times the resins' and asphaltenes' mass share of the cut's sulfur. `LAW_N` and `LAW_M` set the two powers of the test form `fit` (`LAW_FORM=fit`), on the dissolved hydrogen and on the hydrogen ratio (0.45 and 0.2 by default); check 1 moves them for its own rows and puts the pins back after them. `COKE_SURFACE` and `COKE_HYD` run the whole check on another power of the surface and strength of the hydrogenation term (0.5 and 0.6 by default); `COKE_MATSUSHITA=used` reads that paper's carbon as wt% of the used catalyst. A whole run on another form of the hydrogen and hydrogen sulfide terms: `LAW_FORM=earlier node tools/catalyst-law/law.mjs` (the law before the plan's T13; `ratio45`, `ratio10`, `blend`, `route`, `froment` are the other tests).

## The records' constants

`node tools/catalyst-law/records.mjs` (seconds) writes every number each catalytic reaction record takes from the fixture (the constant, energies, orders, sizes, capacities, the saturation block and the kernel's nitrogen weight) under `src/main/resources/data/icheme/materials/reactions/` from the fixture, in SI, and steps the revision of each record where one moved; `--check` changes nothing and exits 1 if a record's number differs from the fixture (within 4 ulp). Run it after every reference run that rewrites the fixture, then copy the fixture to `src/test/resources/com/wormzjl/icheme/science/catalyst/` byte for byte (`CatalystLawFixtureTest` asserts the copy).

It throws if a kernel's shares do not sum to one or one of them is negative, if the products' mass is not the feed's plus the hydrogen, if deposit and coke exceed a pellet's pore volume, or if the fit on Newson's start does not close.

## History

- 2026-12-11: written for the design review. No fixture is made from it yet; work package K0 of the plan turns it into the reference run of the built laws, as `tools/cracking-law/` is for thermal cracking.
- 2026-12-11: built again on the eleven fetched papers (review revision 2): the sulfur classes from Ma's absolute constants, Korsten and Hoffmann's pilot as a check, a bound sulfur class, the read hindrance law and deposit density with no fill factor, Stangeland's kernel, Larachi's corrected form.
- 2026-12-11: composition laws (finished texture from the support and the oxides, the layer cap, the pair's functions, phosphorus, a chelated preparation), checks 7 and 4c, and check 3 against measured ageing, after the owner's second set of papers.
- 2026-12-11: check 1's tests of other hydrogen and hydrogen sulfide forms (Vanrysselberghe and Froment 1996; Egorova and Prins 2004), calibration 1's test on Ma's rows with hydrogen sulfide added, the quick run.
- 2026-12-11: the form in dissolved-concentration terms (`conc`) after the owner's remark on hydrogen solubility; `LAW_FORM` and `LAW_ORDER` for a whole run on a test form.
- 2026-12-11: the owner's decisions. The sulfur law is now the form in dissolved-concentration terms (order 0.25 in dissolved hydrogen, hydrogen sulfide on its ratio to hydrogen); the earlier form is the test `earlier`. The coke level falls with the dissolved hydrogen and rises with temperature (check 3d).
- 2026-12-12: calibration 3, the coke level on eleven measured levels (Richardson 1996, Gualda 1996, Matsushita 2004 in Fuel 83, 1669, Marafi 2001): per mass with the square root of the surface, a hydrogenation term and a feed term that saturates in the asphaltenes; check 3d prints Richardson's fitted curve beside the power law. The life model's sulfur sites are lost under the metals' deposit in the whole pellet.
- 2026-12-12: package K0, the reference run (review revision 6). The sulfur law's two powers fitted (0.45 and 0.2), route shares and the promoter by route, hydrogen per sulfur atom by route, check 2b (saturation and the adiabatic rise), type II layers on the direct route only, the life law at one product sulfur with four metal classes and asphaltene conversion, the bound sulfur as a capacity, nitrogen on the acid function; the switches above and `--fixture`, which writes `catalyst-law.json`.
- 2026-12-12: nitrogen removal (K0 addendum). `hdn(f, cat, o, state)`, a free and a bound class (`K_NF`, `K_NB`, `N_CAP`, `E_N`, `ORDER_N`), fitted in calibration 2: the free class on Yao 2012's light cycle oil, the bound class on Alvarez and Ancheyta's twelve nitrogen points. The life law's rows carry the pellet state (`st`). The fixture gains the constants and the case `nitrogenPlug`.
- 2026-12-12: the promoter's molar mass by pair (`PROM_M`: NiO 74.69, CoO 74.93; one lumped 74.8 before, found by K2 against the phase records). The shapes quadrilobe and ring in `SHAPES`, derived as the trilobe is. A fixture case `standingRun`: a life with no hold at a fixed setup, for the build's loop. Fixture pellets `quadrilobe` and `ring`. What moved: the constants are stated per site of the reference catalyst, so most did not move; three did: `K_NF` (1.1e-5), `COKE_LEVEL` (2.6e-5) and `boundCarrier_nm` (2.7e-6); 450 of the fixture's case numbers moved, by at most 0.17 %.
- 2026-12-12: `records.mjs` (K2 of batch 2026-12-12-catalyst-records): the catalytic records' constants from the fixture, with `--check`. Its first run moved `denitrogenation` to r2 (the free nitrogen's constant, through the promoters' molar masses); the ten other records stood.
- 2026-12-12: check 4 (d), printed only (no fixture change): the acid function's activity by support, `1.35 x (share / 0.2)^0.29` for zeolite Y in alumina against amorphous silica-alumina, derived from the composition plan's read series with the cracking energy. K0 had left this law out; K3 found the gap.
- 2026-12-12: `LAW_SLICES` (default 1): a bed's wear is one state, as a zone's in the game (the owner: a bed section is one bulk); 20 before. The metals' calibration refits (free vanadium 3.43e-2 to 7.56e-2, nickel's ratio 0.065 to 0.034). Another value is a test and writes no fixture.
- 2026-12-25: acid removal (batch 2026-12-25-acid-removal). `hda(f, cat, o, state)` and `acids(f, whole)`, calibration 5 after calibration 3 (it needs the coke's level): the energy on US 9,127,215, the constant on US 6,063,266 with the coke in. The fixture gets `K_ACID`, `E_ACID`, `ORDER_ACID` and the case `acidPlug`; no other number moved. `records.mjs` writes `deoxygenation`.
- 2026-12-25: the coke law revised (batch 2026-12-25-catalyst-life): hydrogen split on the sites clears the surface of held coke, `1/(1 + r²)`; coke hardens on the sites with time, `1/(r + 0.06)`; precursors count resins; the cover is counted against the surface, not the oil. One term fewer at the same errors. `COKE_LEVEL`, `COKE_FORM`, `COKE_H2` leave the fixture; `COKE_LAYER`, `COKE_H0`, `COKE_RESIN`, `COKE_SURFACE`, `COKE_COVERED`, `COKE_AGE`, `COKE_AGE_R0` join it, with `aged` on the wear cases. The metals' constants refit (free vanadium 7.56e-2 to 8.42e-2, nickel's ratio 0.034 to 0.044), the bound sulfur's, bound nitrogen's and the acids' constants as well (+5, +6, -2 %).
