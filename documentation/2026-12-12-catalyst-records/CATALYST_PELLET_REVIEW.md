# Catalyst pellet, activity and wear (package K2): review

Package K2 of [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 3.2, with section 2.1's table taking precedence: a catalyst's pellet, activity and wear as pure code in `science/catalyst`, equal to the law check at 1e-9. Branch `claude/catalyst-records-55c28b`, fast-forwarded to the batch branch at `cf541f325` (K1 merged, P0, the plans).

## Expected behaviour

Nothing a player sees changes: no unit calls the new classes before K3 (the reactor's loop) and C1 (the item). The five catalyst design records gain `"texture": "finished"` and step to r2; the reference design's pore diameter is written with all its digits. `denitrogenation` steps to r2: its constant moved by 1.1e-5 when the law check counted each promoter by its own molar mass. No other record's value moved. No format number is taken; no GUI and no text key.

## What was built, by step

| Step | Commit | Change |
|---|---|---|
| Start | `cf541f325` | Fast-forward to the batch branch; `testClasses` green with K1 and P0 together |
| Fixture | `6c6d2605b` | `tools/catalyst-law` from the batch branch at `d0d336237` (`PROM_M` by pair, `SHAPES.quadrilobe` and `.ring`, pellets `quadrilobe` and `ring`, case `standingRun` for K3), and its byte-equal copy `src/test/resources/com/wormzjl/icheme/science/catalyst/catalyst-law.json` |
| Records tool | `e98ea04c1`, this commit (the bound carrier fix) | `tools/catalyst-law/records.mjs`: every number a catalytic record takes from the fixture, in SI (constant, reference temperature, energy, hydrogen order, Ma's hydrogen, ratio power, hydrogen sulfide constant and heat, direct share, hydrogen per unit or by route, carrier diameter, bound capacity, the saturation block, the kernel's nitrogen weight), the revision stepped where one moved; `--check` exits 1 on a difference (4 ulp). Its first run: `denitrogenation` r2; its second, on every number: the two bound records r2. `CatalyticRecordTest` reads every expected value from the fixture copy (`FIXTURE`), no hand copy |
| K2.1 | (K1.7) | `CatalystDesign`, `CatalystSupport`, `CatalystPhase`, `CatalystCatalog` unchanged but for the texture field: `CatalystDesign.Texture` (`SUPPORT`, the default; `FINISHED`), the last component, with the 13-argument constructor kept; `CatalystJson` reads and writes `texture` |
| K2.3 to K2.8 | `b083fee51` | `Pellet`, `PoreDiffusion`, `CatalystState`, `Activity`, `CokeLaw`, `Wear`, `Regeneration`; the five designs at `finished`, r2; `CatalystLawFixtureTest`, `CatalystDesignTest`, `WearTest`; `CatalystCatalogTest`'s reference at r2 with the full pore diameter |
| K2.9 | none | Moved to K3 on the main thread's decision: a life at a setup is a loop of the bed solve, the deposit rates and `Wear.step`, and the bed solve is K3's. `science/catalyst` keeps the wear side only and no copy of the sulfur plug. The fixture's `heldRun` stays the law check's measure; no test of the mod reads it (it records the hold's temperature only at the marks and no properties) |

The public API K3's loop is written from:

- `Pellet.of(CatalystDesign, CatalystCatalog) -> Pellet`; `Pellet.shape(Form) -> Shape`
- `PoreDiffusion.hindrance(double lambda)`, `moleculeDiameter(double molarMass, double density)`, `bulk(double kelvin, double viscosity, double diameter)`, `effective(double bulk, Pellet, double diameter, double mesopore)`, `modulus(Pellet, double constant, double effective)`, `effectiveness(double modulus)`, `effectiveness(Pellet, double constant, double effective)`
- `Activity.of(Pellet, CatalystState, double cokeReference) -> Activity`; `Activity.effective(double bulk, Pellet, double diameter)`
- `CokeLaw.level(Pellet, Pellet reference, double asphaltenes, double hydrogenRatio, double kelvin) -> Level`; `level(double surface, double hydrogenation, double asphaltenes, double hydrogenRatio, double kelvin)`; `feed(double asphaltenes)`; `start(double level)`; `step(double coke, double level, double hours, double openVolume)`
- `Wear.step(Pellet, CatalystState, List<MetalClass>, double[] metal, Conditions) -> Step(state, pass, notRemoved)`; `Wear.pass(...) -> Pass`; `Wear.lay(Pellet, CatalystState, List<MetalClass>, Pass, Conditions) -> CatalystState`; `Wear.open(Pellet, CatalystState)`; `Wear.sinter(Pellet, CatalystState, double kelvin, double hours)`; `Wear.sulfide(CatalystState, double sulfurDemand, boolean hydrogenSulfide, double kelvin, double hours) -> Sulfiding`; `Wear.sulfurDemand(CatalystDesign, CatalystCatalog)`; `Wear.Rate.at(double kelvin, double sites)`
- `Regeneration.burn(Pellet, CatalystState, double kelvin, double hours) -> Burnt(design, state)`; `Regeneration.spent(Pellet, CatalystState)`
- `CatalystState.fresh(double sulfided)`, `CatalystState.metal()`

## Units at the boundary

The law check works in cm³, g and nm; K2 is SI inside. A rate constant is m³ per kg of catalyst per second (the fixture's cm³/(g s) times 1e-3); a residence is kg of catalyst × s per m³ of oil (the law check's g s/cm³ with the bulk density in kg/m³, without its /1000); the sulfides' volume 0.615e-3 m³/kg; coke 1000 kg/m³. The metals' and the asphaltenes' constants multiply the pellet's absolute `demetallation` sites (kg of molybdenum trioxide of equal atoms per kg times the promoter's curve), not sites against the reference catalyst: the law check's form, which K3 must keep.

## Results that moved

- `denitrogenation` r1 to r2: 1.0555039152233513e-8 to 1.0555159418298648e-8 (SI), by 1.1e-5, the law check's `K_NF` through the promoters' molar masses. Bound: none; it is a fitted constant.
- `desulfurisation_bound` and `denitrogenation_bound` r1 to r2: the bound carrier's `diameter_metres` 2.6222387329421397e-9 to 2.6222458103094663e-9 m (by 2.7e-6), the fixture's `boundCarrier_nm`, solved again in the law check's check 3 on the promoters' molar masses. Found by the main thread: `records.mjs` first wrote `constant` alone and `CatalyticRecordTest` held a hand copy of the old value. Both now take every number from the fixture (`records.mjs` writes and checks each; the test reads the fixture copy).
- The five designs r1 to r2: `texture` finished, source text corrected; `nickel_molybdenum_1994`'s pore diameter 7.619048e-9 to 7.61904761904762e-9 m.
- `CokeLaw.LEVEL` follows the refitted fixture (`500f1ab9a`).
- No existing class outside `science/catalyst` changed; no reference of an existing test moved.

## Tests

Every run took the classes `node tools/merge-lane/affected.mjs select` picked (no FULL line), `LanguageFilesTest` and `UnitTextTest` left out until the translation commit, `--max-workers=4`.

| Run | Commit | Since | test | holdGates | columnGates | equipmentGates |
|---|---|---|---|---|---|---|
| 5 | `cf541f325` + work | `cf541f325` | stopped: the fixture changed under it (the main thread's decisions) | | | |
| 6 | `b083fee51` | `cf541f325` | 780 classes, 4918 tests, 3 failed (all in `CatalystLawFixtureTest`) | 15, 103, 0 | 84, 450, 0 | 13, 161, 0 |
| 7 | `500f1ab9a` | `b083fee51` | 28 classes, 208 tests, 0 failed | | | |
| 8 | `7cb6b88c4` | `500f1ab9a` | 780 classes, 4918 tests, 0 failed | 15, 103, 0 | 84, 450, 0 | 13, 161, 0 |
| 9 | `bcb5fa6ef` (one state per bed, the 1 GB test fork merged) | `7cb6b88c4` | 796 classes, 4977 tests, 0 failed (`LanguageFilesTest` left out, as a batch does) | 15, 103, 0 | 84, 450, 0 | 13, 161, 0 |

Run 6's three failures had one cause: the new fixture refitted calibration 3's coke level (`COKE_LEVEL` 0.17901922985837332 to 0.17901457147753191, by 2.6e-5; the main thread's note named only `K_NF`), which `CokeLaw.LEVEL` still held; the coke levels, the wear steps (through the cover) and the constants missed. Every pellet, the reference record and the effectiveness case matched at 1e-9 on the first run. The test-executor heap OOM of K1's runs 2 and 3 did not recur in runs 6 and 7. `select`'s STEP notes: regression, GameTest and campaign due (data under `materials/` changed): not run here, for the batch.

## Values taken that no source or plan states (mine, each a named constant marked "stated, no source")

1. Crush strength 31 MPa × exp(−5 ε) (`Pellet.CRUSH_STRENGTH`, `CRUSH_POWER`): 1.4 MPa at a porosity of 0.62, the screens plan's figure.
2. A zeolite's framework aluminium 1 / (0.060 (1 + Si/Al)) mol per kg of zeolite (`Pellet.TETRAHEDRON`); a support's and a zeolite's acid sites times the share of the catalyst that is not oxide.
3. A design with no support: skeleton 3200 kg/m³ and 4.2 atoms per nm² (`Pellet.BARE_SKELETON`, `BARE_MONOLAYER`).
4. Sintering above the limit temperature: first order in what is unsintered at (T − limit) / 50 K per 100 h (`Wear.SINTER_KELVIN`, `SINTER_HOURS`); the limit is the support's largest temperature.
5. Sulfiding above 503.15 K with hydrogen sulfide: toward 1 with 10 h; its loss in hot gas without it: 1000 h (`Wear.SULFIDING_HOURS`, `UNSULFIDING_HOURS`).
6. The sulfur a sulfided catalyst holds: two per base metal atom and one per promoter atom (NiS and CoS for Ni3S2 and Co9S8) (`Wear.sulfurDemand`).
7. The demetallation function equals the sites (the law check's own form; accepted).
8. Two promoters in one design: the pair is cobalt's where cobalt outweighs nickel; two base metals: tungsten's molar mass where there is any tungsten. A noble-metal design without a base metal has no sites and no functions (no law for it yet).
9. Boron and fluorine take no pore volume and change nothing (no law read for them).
10. `nickel_molybdenum_residue` (US 5,928,499) and `nickel_molybdenum_phosphorus_diesel` (a commercial catalyst's sheet) read as finished textures: the sources describe the catalyst; the patent's own wording was not re-read.

## One state per bed (2026-12-12)

The owner: a bed section is one bulk when simulating (plan row T16). The law check's `LAW_SLICES` is 1 (20 before); the fixture was written again with `node tools/catalyst-law/law.mjs --fixture` (the brief's command without `--fixture` runs the check but writes nothing) and copied byte for byte to the test resources (`be73c0edd`). Compared number by number (`tmp/catalyst-law/compare.mjs`):

Constants (what a record or a Java constant holds), 2 moved:

| Constant | Old | New | Move | Where it lives |
|---|---|---|---|---|
| `freeVanadium` (cm3/(g s) at 380 C) | 0.034269479193250414 | 0.07562362726553118 | +121 % | `demetallation_vanadium` r1 to r2: `law.constant` 3.4269479193250415e-5 to 7.562362726553117e-5 m3/(kg s) |
| `nickelFactor` (free nickel against free vanadium) | 0.06467270065773574 | 0.03369452431575296 | -47.9 % | `demetallation_nickel` r1 to r2: `law.constant` 2.2162997695615873e-6 to 2.5481021477438792e-6 m3/(kg s) |

No Java constant moved (`CokeLaw`, `Wear`, `Activity`, `PoreDiffusion`, `Pellet` keep theirs; `CatalystLawFixtureTest` checks them against the new fixture). The nine other records hold every number (`records.mjs --check` exits 0). Nothing in `CatalystSupport`, `CatalystJson`'s support part, `zeolite_y_alumina.json`, `science/reactor` or `world/item` moved.

Case results (what K3's tests read), 372 numbers moved:

| Case | Numbers | Largest relative move | What it is |
|---|---|---|---|
| `residueZone` | 4 | 4.0 % | the start's metals 0.5625 to 0.5689, nickel 0.3535 to 0.3677, vanadium 0.6409 to 0.6444 removed |
| `standingRun` | 74 | 471 % | `slices` 20 to 1; at 8000 h product metals 1.37e-6 to 6.0e-7, mean site activity 0.042 to 0.071 |
| `heldRun` | 16 | 55 % | the course's values; the end stays at 700 h |
| `wear` | 278 | 1.2e5 % | `slices` 20 to 1; the trace is the bed's one state, not the inlet slice: at 400 h metal 0.408 to 0.136 kg/kg, mouth fill 0.78 to 0.31, sites left 0.24 to 0.46 |

The plant's case still ends at 4800 h (the plant 4500 to 5000 h): calibration 3 refits the metals on it. `records.mjs` now writes a number below 1e-3 in exponent form, as the records hold them. The two records' source sentences state the new constants and r2. `CatalystLawFixtureTest` reads `slices` and the trace's length from the fixture (no 20 of its own); `CatalyticRecordTest` expects r2 on the two metals' records. The javadocs of `science/catalyst` and the code guide say "bed section" where they said "slice".

## Open items

1. K2.9 is K3's: the loop of bed solve, deposit rates and `Wear.step`, with the fixture's `standingRun` (added by the main thread) as its test.
2. A noble-metal catalyst has no pellet functions: hydrogenation on platinum or palladium needs its own law.
3. The test-executor heap OOM of K1's runs: see the run table.
