# Catalyst records (package K1): review

Package K1 of [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md) section 3.1, with section 2.1's table taking precedence: the data the catalyst laws read. No existing unit reads any of it. Branch `claude/catalyst-records-55c28b`, cut from `main` at `0b53c269f` (0.43.3).

## Expected behaviour

Nothing a player sees changes. The catalog reads three new record kinds and eleven reaction records, five new tags ride the cuts as any tag of their class, and each cut's default contents gain the part tags' shares. A catalytic record acts at the catalyst bed alone, which nothing runs before K3 and W2.

## What was built, by step

| Step | Commit | Change |
|---|---|---|
| K1.1 | `63884c12f` | `Reaction.Site.CATALYST_BED`; `Reaction.Catalytic` (fields below) in the sealed `Law`; the record's constructor: a catalytic law uses and makes no tag and acts at `CATALYST_BED` alone, and no other law acts there |
| K1.2 | `89bbf9c29` | `MaterialCatalog.readCatalytic` (every key by name, an unknown key refused), the law and site switches, `checkCatalytic` (compound, reference design, part of the consumed tag, carried tags are parts) |
| K1.3 | `f3cc203fb` | `Reactions.applies` skips a catalytic law. Every other reader selects its laws by `instanceof` (no `switch` over the law exists): `BottomSite`, `SheetReactions`, `SheetCompounds`, `FluidThermodynamics`' plans, `SurfaceCoking` (now `science/fluid/network/SurfaceCoking`), `TagPlan`, `Integrity`, `IslandSets`, `Decoke` need no case |
| K1.4 | `6eef5477d` | `TagKind.partOf`; `readTag` (`part_of`), `checkPart` (parent's carriers, class, stranded rule, distribution, molar mass); `readContent` (a part's value is a share 0 to 1, parts of one parent sum to at most 1); `ContentProfile.parts`; `contentProfile` and `assayContent` put each part at its share of its parent's final row; a part takes no factor of its own |
| K1.5 | `aa83926fb` | Tags `hindered_sulfur`, `refractory_sulfur` (parts of `sulfur`, bound), `asphaltene_nickel`, `asphaltene_vanadium` (parts of `nickel`, `vanadium`, dissolved, stay), `hydrogen_taken` (bound, 0.002016 kg/mol); index rows; text keys |
| K1.6 | `6885d99f5` | `tools/crude-grades/content-profile.mjs` r4: the parts' shares and `saturable_hydrogen` on the twelve cuts (`content-profile-r4`); `Content.saturableHydrogen`, `MaterialCatalog.saturableHydrogen` |
| K1.7 | `0979c4e6f` | `science/catalyst`: `CatalystDesign` (with `checked`), `CatalystSupport`, `CatalystPhase`, `CatalystJson`, `CatalystCatalog`; kinds `catalyst_supports` (3), `catalyst_phases` (6), `catalyst_designs` (5); `MaterialCatalog.catalysts()` |
| K1.8 | `f8a448f2a` | Nine catalytic records written from the fixture's `constants` by a scratch generator not kept (SI, 17 digits; `CatalyticRecordTest` checks every constant against the fixture at 1e-12); denitrogenation held then |
| Tests | `7c5f5c8a0` | `CatalyticRecordTest`, `CatalystCatalogTest`, five cases in `MaterialSoluteTest`; `MaterialReactionTest`'s list leaves the catalytic records to `CatalyticRecordTest` |
| Fixes | `bb52b728f` | `checkCatalytic` compared a part with its own parent; `build.gradle`'s column and equipment gate class lists gain `science/catalyst` (the catalog reads it) |
| Fixes 2 | `7e52f2550`, `779f16f82` | Saturation's reference pressure named `reference_hydrogen_pascal` (the oil's dissolved hydrogen at 618.15 K and 5 MPa, apart from `hydrogen_reference_concentration`); hydrocracking's source names Mohanty eq. 22, the first stage (0.9906e7; the second's 0.7844e7), observed with the feed's nitrogen present; `RefineryImportTest` drops the catalytic records before the import (they name hydrogen sulfide); `MaterialReactionTest`'s revision loop and type message; the pore diameter compared at 7 digits |
| Nitrogen | `6bf1ef229` | Two `denitrogenation` records (free and bound) from the law check's nitrogen fit (main thread, K0 addendum `98ec8bb54`, `941a02cd9`; the three `tools/catalyst-law` files taken as they are): first order in the class's nitrogen on the hydrogenation function, the dissolved hydrogen to the power 1, absolute (the record's constant is the fixture's `K_NF` or `K_NB` over Ma's reference hydrogen, (cm3/(g s))(cm3/mol) in SI), 105 kJ/mol at 633.15 K, 6 hydrogen per nitrogen, 64.9 kJ per mole of hydrogen, makes `Ammonia`; the bound one `bound(0.02, resins and asphaltenes)` and the 2.62 nm carrier. `bound` is allowed on a denitrogenation record |
| K1.9 | none | Dropped on the main thread's decision 9: dimethyl disulfide is a package of its own |

## The `catalytic` law's fields (SI)

`family`; `consumes` (a tag; absent for hydrocracking) and `part`; `makes` (a compound); `direct_share`; `constant`, `reference_kelvin`, `activation_joule_per_mole`; `hydrogen_order`, `hydrogen_reference_concentration` (Ma's dissolved hydrogen, mol/m³), `ratio_power`; `hydrogen_sulfide_constant` (m³/mol), `hydrogen_sulfide_reference_kelvin`, `hydrogen_sulfide_heat`; `nitrogen_constant` (per kg/kg); `size` (`own` or a diameter); `hydrogen_per_unit` or `hydrogen_direct` and `hydrogen_hydrogenation`; `heat_joule_per_mole_hydrogen`; `reference_catalyst`; `bound` (capacity and holders); `becomes` and `carried`; `saturation` (power, heat, half temperature, half fugacity, `reference_hydrogen_pascal` 5e6, the tag taken); `kernel` (reference boiling temperature, ammonia weight). Against the plan's K1.1 list: added `hydrogen_reference_concentration` (Ma's dissolved hydrogen for the ratio term), `hydrogen_sulfide_reference_kelvin` (643.15 K; the class constants' is 633.15 K), `bound` (capacity, holders; desulfurisation of no part and denitrogenation), `becomes` and `carried` (asphaltene conversion), `saturation` (with `reference_hydrogen_pascal`) and `kernel` (`reference_boiling_kelvin`, `ammonia_weight`); `hydrogen_direct` and `hydrogen_hydrogenation` as fields beside `hydrogen_per_unit`; `consumes` made optional (hydrocracking consumes no tag). Each is forced by a value the plans state.

Units by family: nitrogen m³/(kg s) (m³/mol) (the fixture's K over Ma's dissolved hydrogen, times 1e-3 × 1e-6; the dissolved hydrogen enters absolute to the power 1); the sulfur classes m³/(kg s) (m³/mol)^0.45 (the fixture's (cm³/(g s))(cm³/mol)^0.45 times 1e-3 × 1e-6^0.45); metals and asphaltenes m³/(kg s) (fixture cm³/(g s) × 1e-3); saturation 1/s at unit space velocity (−ln 0.87 × 1.67 per hour); hydrocracking kg of oil per kg of catalyst per second for the 638 K cut (Mohanty's 0.9906e7 exp(−10 620/T) per hour at 653.15 K).

## Results that moved

- No existing reference moved by design: no unit reads the records. The changed data an existing path reads: each cut's `content` block (new keys, revision r4; in no identity), five more tags on every stream that carries a cut (sample cards and tag pages list them), and the tag axis (38 tags in place of 33; the checkpoint names tags by id, format 57 unchanged).
- No saved or wire format number moved; `FORMATS.md` needs no row (the three kinds are datapack records with `schema_version` 1, as every material record).

## Tests

Every run took the classes `node tools/merge-lane/affected.mjs select` picked (no FULL line), `LanguageFilesTest` and `UnitTextTest` left out until the translation commit, with `--max-workers=4`. `verifyMaterialIndex` passes at `6bf1ef229`.

| Run | Commit | Since | test | holdGates | columnGates | equipmentGates |
|---|---|---|---|---|---|---|
| 2 | `bb52b728f` | `0b53c269f` | 791 classes, 4964 tests, 8 failed | 15, 103, 0 | 84, 450, 0 | 25, 297, 0 |
| 3 | `779f16f82` | `0b53c269f` | 788 classes, 4960 tests, 1 failed; 13 classes lost to a test-executor heap OOM (as in run 2) | 15, 103, 0 | 84, 450, 0 | 24, 296, 0 |
| 4 | `6bf1ef229` | `779f16f82`, plus the four lost classes `select` no longer named | 780 classes, 4916 tests, 0 failed (the 13 lost classes ran) | 15, 103, 0 | 84, 450, 0 | 13, 161, 0 |

Run 2's failures: `CatalystCatalogTest` (a pore diameter written to 7 digits), `MaterialReactionTest` ×2 (its revision loop met the catalytic records; the law type message), `RefineryImportTest` ×3 (its pre-import catalog has no hydrogen sulfide: the catalytic records leave it, by law type), `LanguageFilesTest` (expected before the translation commit), and the OOM. Run 3's: `MaterialReactionTest`'s site set (`ALL` now leaves `CATALYST_BED` out). `select`'s STEP notes: regression, GameTest and campaign due (`Reactions.java` changed): not run here, for the batch.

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

1. Denitrogenation: settled by the main thread's fit (K0 addendum); two records in K1. The plug case `nitrogenPlug` is K3's.
2. Dimethyl disulfide (K1.9): ChemSep v8.3 holds it; adding it to `icheme:refinery` is a compound package of its own (as hydrogen chloride's), and moves every network flash's axis. Dropped (main thread, decision 9). The hydrogen chloride package `0ceb4aeab` it would follow touched 23 files: properties, thermochemistry, `Burners`, `Flare`, `Releases`, `CorrosionStandard`, heating values, PR78 pairs and 8 test files.
3. Recalled, not read, open for the main thread to source (main thread's decision: kept so the records give the law check's pellets, which K2's fixture test compares at 1e-9; each source text says so): the skeleton density 3.2 g/cm³ on the three supports (the law check's; Newson 1975 eq. 37 gives 3.0, read; a change is a law-check change); the largest surfaces 400, 400 and 450 m²/g and silica-alumina's acid sites 0.2 mmol/g (the shop's limits); the four oxide densities (the law check's `RHO_OXIDE`). Taken without a source, open to veto: the support records' largest temperature 773.15 K (the review's burn limit, no per-support value); 4.2 atoms per nm² on every support (as the law check); a length ratio of 3 on every design (no source states one); a trilobe of 1.3 mm where a recipe states no pellet (the law check's recipe pellet); the middles of read ranges in two designs. Titania, silica and alpha alumina have no records (later records, composition plan 3.1); designs with no stated texture (nickel-tungsten, noble, midbarrel, naphtha, tail gas) have none.
4. A design's texture: the sources state the finished catalyst's surface and pore volume; the design stores the support's (composition plan 8). K2's pellet will turn the support's into the finished one, so the reference design's texture needs back-computing there or a field that says which it is.
5. `hydrogen_taken`'s `maximum_per_kg_carrier` is 1 (no hard maximum, 2.1); the capacity is each cut's `saturable_hydrogen`.
6. A part can stand above its share after a law that removes some of its parent (cracking); the reactor scales it down (K3), as decided in 3.1.
