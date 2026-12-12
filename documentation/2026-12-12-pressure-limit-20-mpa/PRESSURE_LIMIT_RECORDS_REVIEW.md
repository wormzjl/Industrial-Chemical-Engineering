# P0b: the checked records and the boiler's valve: review

Package P0b of the catalyst work plan ([CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 5.1). It closes what P0 left open ([PRESSURE_LIMIT_REVIEW.md](PRESSURE_LIMIT_REVIEW.md)). The owner's decision of 2026-12-12, "Raise the checked records"; the rest by the main thread.

Status: **built and tested 2026-12-12, on branch `claude/pressure-limit-records-d6656b`; not merged.** The first picked run stopped at four hold-gate captures. The main thread chose option A, under the owner's veto: the captures were written again at the new identity. Every picked class then passed, apart from `LanguageFilesTest` (batch rule). The corpus gate fails for an older reason (section "Part 2: after option A").

## Part 2: after option A

**1. No computed value moved.** These are the readers of each changed field:

| Field | Reader | What it does with it |
|---|---|---|
| `fluid_domain.pressure_max_pascal` | `MaterialCatalog.validity` (`:2076-2082`) | parses it into the record's `Validity` |
| | `MaterialCatalog.envelope` (`:2532-2541`) | the package hull: the largest member top. It stays 30 MPa (hydrogen and others), and the cuts' 20.1 MPa is below it; the qualification prints 3.0E7 Pa before and after. The hull's evidence text names members only for its temperature ends |
| | `FluidDomain`, `PackageBinding`, `FluidThermodynamics.dataRanges` | read the hull only: an input range check and a notice; the hull did not move |
| | `MaterialCatalog.fluidValidity(package, component)` | its one reader, `CoefficientIdealGas.fitRange`, reads the temperatures only |
| `fluid_domain.evidence` | the `Validity` record | carried; no code reads it |
| `revision` | `fluidRevision`, `scientificRevision`, the column's `datasetRevision`, `RevisionNotice` | identities, compared for equality; same length, so `MAX_IDENTITY` is not near |

`ViscosityCorrelation`, `CrystalReference` and `JaegerSpanGibbsFunction` read the `pressure_max_pascal` of their own blocks: the viscosity tables, the crystal and Gibbs records. P0b changed none of these. No reader turns the cuts' or hydrogen sulfide's top into a value or a branch.

**2. The tool swaps the identity and nothing else.** It is `tools/load-hold/HeldIdentityScratchTest.java`, beside the capture writers, with its README section and a line in the captures' README. Its `IDENTITY` lines:

| Capture | Pack tokens | Core strings | Island digests changed | Topology digest | Manifest | Core fields differing | Load |
|---|---|---|---|---|---|---|---|
| owner-1801 | 13 | 2 | 0 of 2 | 1 | 1 | 4 | EXACT |
| run1-1808 | 13 | 1 | 0 of 2 | 1 | 1 | 3 | EXACT |
| run1-1808-stopped | 13 | 1 | 0 of 1 | 1 | 1 | 3 | EXACT |
| report-2056 | 13 | 1 | 0 of 1 | 1 | 1 | 3 | EXACT |

The tool asserted three things for every capture:

- Every pack byte that differs is a token's last character, `1` to `2`.
- Every core field that differs is a swapped string or one of the three digests.
- The saved digests were the units' own before the swap.

The 13 pack tokens are the topology unit's world basis: the 12 cuts and hydrogen sulfide. The island states hold none, so their digests are unchanged. A rescan finds no old token in any capture. Commit `16d50449a`.

**3. No reference of `HeldIslandCapturesTest` changed.** The test was not edited. `select --since 0653797b7` picked it with 190 `test` classes and 2 `holdGates` classes, and every one passed. All four captures load `EXACT`, and each retry gives the port plans, exchanger reads, flows and committed states the test already holds.

**The 10 heap-lost classes**, from a picks file holding only their lines of the first selection: all pass (30 tests).

**The corpus gate**, run once by name. No stored result exists: every recent run left it out. It **fails on `schema-37-boiler-slot`'s boiler units**. The expected string holds `delivery=1000000.0`, a field of `FluidDeviceSpec.Boiler` removed by `96349eedb` (Boiler one pressure, 2026-12-11). Six `expected.properties` still name it: `schema-37-boiler-slot`, `-boilers`, `-feeder`, `-internals`, `-relief` and `-towers`. The failure is older than P0b and not caused by it: today's `Boiler` record cannot print that field. The gate stops at its first failing image, so the images after it went unchecked.

What P0b moves in the gate: the corpus images hold the start commit's identity, equal byte for byte to the base captures'. They now restate at load, where they did not before. `schema-37` and `schema-37-boiler-slot` book 0.52 J against vessel energies of 1e7 to 1e9 J (printed, not asserted). That is the restate's recomputation of the saved energy; the amounts, which the gate asserts, are kept.

## Part 2: the first run (before option A)

`select --since 3e8e7cc1b` picked 1007 `test` lines, 63 `holdGates`, 139 `columnGates` and 32 `equipmentGates`, with no `FULL` line. It named the GameTests, the campaign and `fluidSolverRegression` as due: those are reported, not run. One run, `--max-workers=4`.

- **`G3F12HydroprocessingRegionTest` passes.** Naphtha and the 20.101325 MPa row are in it: 1632 requests, all converged, and the PH flash back within 0.0 mK. The worst edge steps are still P0's diesel and vacuum gas oil (64.38, 20.70 and 87.91 hundredths), all inside the declared bounds, so `DECLARED` is unchanged. Coverage is `ESTIMATED_DECLARED_ERROR` at every pressure, 20.1 MPa included. Over 388 two-phase states the engine dissolves 0.27 to 5.30 times Korsten and Hoffmann's hydrogen; the 5.30 is naphtha's, outside the correlation's oils.
- `columnGates` and `equipmentGates` pass. `BoilerSetsTest` and `FlowsheetExamplesTest` pass.
- **`HeldIslandCapturesTest` (`holdGates`) fails, all four cases** (`:45`): "the property data of package icheme:refinery changed", so a capture loads `FACTS` where it must load `EXACT`. The captures (`src/test/resources/fluid/held/`) hold the fluid identity inside gzipped packs, which the part-1 census by `git grep` could not see. A capture cannot be written again from its save: the held state exists only under the old identity, and a save reloaded on the new data restates from its facts. This is the brief's hard stop. Options went to the main thread:
  - A: write the four captures again with only the saved identity changed;
  - B: retire the four cases;
  - C: no revision bump;
  - D: no records change.
- `LanguageFilesTest` fails, as the batch rule expects before the translation commit.
- One test fork ran out of heap, as in P0, so 10 picked classes never ran: `CrudeBarrelTest`, `SteamCardsTest`, `CableTreeTest`, `CrudeUnitSimulatorSheetTest`, `DesalterMixedInletTest`, `PlantBuilderCableRouteTest`, `ControlMenuDeliverTest`, `RespiratorFilterCodecTest`, `EquipmentRepairTest` and `PipeLineCompatTest`.
- The corpus gate `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals` is in `left-out.txt` and did not run.

## Expected behaviour

- A record states the span it was checked over. P0's qualification carries hydrogen and hydrogen sulfide on the crude cuts to 20 MPa, so the twelve cut records and hydrogen sulfide's state ambient + 20 MPa (20.101325 MPa), not 2 MPa, and name the test. Nothing the engine computes reads a component's pressure top: the package envelope is the hull of the members' ranges and already reaches 30 MPa. The change is a fact about the data, and the identity that names it.
- A record's value change bumps its `revision` (rules/saves.md). A saved world on the old identity restates once at its load: amounts and temperature kept, energy and pressure recomputed, the difference booked. A column's warm seeds drop once.
- A boiler's drum stands at its set. Its firing stops above `P_high`, 1.1 times the set. Its steam table ends at 133 bar, 1.2 times the highest `P_high`. A safety valve above that could never lift. The valve is therefore taken only up to the drum's top, 101 bar, as before P0.

## P0b.3: the boiler's safety valve (read, then built)

Read at the start commit `3e8e7cc1b`:

| Question | Reading |
|---|---|
| Can a boiler's valve be set above the drum's 101 bar top? | **Yes.** Every valve check reads `FluidDeviceSpec.MAX_RELIEF` (ambient + 20 MPa since P0): the facts (`FluidDeviceSpec.java:229`), the static and instance `reliefTakes` (`:202`, `:180`), the vessel form (`FluidNetwork.java:1093`), the valve edit (`Placement.java:425`) and the fitting (`Placement.java:376`, 1.1 times the drum set). Before P0 the same constant was 101 bar. |
| Can the check tell a boiler's valve from another? | **Yes.** The spec carries `boiler`. Each caller has the spec, so one top read from it serves all of them. |
| Can a drum pass its set? | **Yes, up to about `P_high`, and never past 133 bar.** A stream-heated drum rises while its steam line holds the steam back (`BoilerOperation.java:366-372`). Above `P_high` the firing stops (`:476`, `:482`). The valve lifts where the drum stands over its set (`:405-409`). `BoilerTable.closure` clamps at the table's top row (`BoilerTable.java:155-156`, `TOP_PRESSURE` 133 bar). A valve set above 133 bar could never lift. |

Built (`5c2730d0e`): `FluidDeviceSpec.reliefTop()` and `reliefTop(Boiler)` return `BoilerLaws.MAX_SET` on a boiler and `MAX_RELIEF` elsewhere. A three-argument `reliefTakes(value, blanket, top)` holds the range check. The two-argument form keeps `MAX_RELIEF` for the desalter's readers. The facts and the instance check read the spec's top, and the vessel form passes `spec.reliefTop()`. A new case, `BoilerSetsTest.aBoilersSafetyValveStaysUnderItsDrumsTop`, checks each of these:

- 101 bar is taken.
- 102 bar is refused on the edit, on the form and in the facts.
- Another vessel takes 150 bar.

Side effect, as before P0: a drum set above 91.83 bar gets no valve at fitting, because 1.1 times its set passes 101.01 bar and `fittedRelief` returns 0. A valve fitted earlier at a lower set can still be edited up to 101 bar. A world saved on the batch branch since P0 with a boiler valve above 101 bar fails the facts check at load. Nothing outside the batch branch can hold one.

## By step

| Step | Commit | What |
|---|---|---|
| P0b.3 | `5c2730d0e` | The boiler valve's top, above |
| P0b.1 | `3bbc5ddb4` | `G3F12HydroprocessingRegionTest`: a fourth feed, naphtha (`crude_pc01` to `04`), and a pressure row at `EquipmentShape.MAX_OPERATING_PRESSURE` (20.101325 MPa) beside 20 MPa. Pressure labels and coverage keys print 20.1 MPa apart from 20 MPa. 1080 requests become 1632. The declared bounds follow the first run in part 2 |
| P0b.2 | `f3e813ea9` | The thirteen records and the two bundled examples' data identity, below |
| P0b.4 | `87eb351e4` | `BoilerTable.TOP_PRESSURE`'s comment links `BoilerLaws.MAX_SET`. The code guide names it in `steam-generation.md` ("Sets.", with the valve's top) and in `simulator-units.md` (`SteamDrum.set`, `ColumnDoor`'s steam pressure) |

## Every pin that moved

| Pin | Old | New |
|---|---|---|
| `properties/crude_pc01.json` to `crude_pc12.json`, `revision` | `crude-regrouped-r1` | `crude-regrouped-r2` |
| the same, `fluid_domain.pressure_max_pascal` | 2000000 | 20101325 |
| the same, `fluid_domain.evidence` | "...100 Pa..2 MPa is the span... above 2 MPa this record is not qualified)." | "...100 Pa..20.101325 MPa (the ambient plus 20 MPa, the largest operating pressure) is the span..., qualified at 573.15 to 703.15 K with hydrogen and hydrogen sulfide by G3F12HydroprocessingRegionTest (batch 2026-12-12-pressure-limit-20-mpa, P0b...; 2 MPa until then)." |
| `properties/chemsep_hydrogen_sulfide.json`, `revision` | `chemsep-8.3-dwsim-10.2.5-r1` | `chemsep-8.3-dwsim-10.2.5-r2` |
| the same, `pressure_max_pascal` | 2000000 | 20101325 |
| the same, `evidence` | ends "...not qualified above that." | the same, then "To 20.101325 MPa ... since batch 2026-12-12-pressure-limit-20-mpa (P0b...): qualified at 573.15 to 703.15 K and 1 mol% of the gas beside hydrogen on the twelve crude cuts by G3F12HydroprocessingRegionTest." (the form of S3's nine records) |
| `flowsheet_examples/crude_unit.json` and `small_crude_unit.json`, `basis.revision` | twelve tokens `icheme:crude_pcNN@crude-regrouped-r1` | `...@crude-regrouped-r2`. The viscosity tokens `crude-regrouped-r1-vapor` are unchanged. `FlowsheetExamplesTest` checks it |
| `BoilerSetsTest` | — | one new case (P0b.3) |
| The four hold-gate captures (`src/test/resources/fluid/held/*/`), saved identity | 13 tokens per pack and 36 to 72 in the core strings at `-r1`; the topology and manifest digests | the same tokens at `-r2`; the digests recomputed (option A, `16d50449a`) |
| `G3F12HydroprocessingRegionTest.DECLARED` | P0's four bounds | changes only if the first run in part 2 goes beyond them; each new value is then stated here with the old one |

Each record was written line by line on its CRLF working copy. The script checked that every other JSON value stayed the same (`tmp/pressure-records/records.py`, `examples.py`, single-use).

## The cost of the revision change (measured before the build)

| Reader | What a new revision does | Count |
|---|---|---|
| `MaterialCatalog.fluidRevision`, the world's `FluidBasis` | A saved world restates once at its load (`FluidCheckpointStore.java:371-372`): amounts and temperature kept, energy recomputed, the difference booked. The next save is on the new basis | 1 identity |
| `Package.scientificRevision`, the column's `datasetRevision` | Warm seeds and caches on the old identity drop (`V3LearnedRoute.java:144`), and the column starts classically once | 1 identity |
| Bundled flowsheet examples | `FlowsheetExamplesTest` asserts the current token: re-stamped | 2 files, 12 tokens each |
| Fluid corpus images (`compat/fluid/schema-37*`) | They hold the old token. The gate loads every image facts-only and checks amounts and facts, which a restate keeps. All nine hold the same identity string; whether it is today's was not read, so the gate (`everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals`) is the first part-2 result to read, and a moved expectation there is a stop, not a re-record. Not changed | 9 images |
| Frozen flowsheet images (`compat/flowsheet/format-2*`, `materials/tia-juana/flowsheet/crude_unit.json`) | The old token is a notice. No test asserts it. Not changed | 7 files |
| Neural model (`data/icheme/neural/`) | It names no record revision. Its binding compares values: `V3NeuralRegistryTest` states that a revision bump of a cut is no change | 0 |
| Java tests pinning `crude-regrouped-r1` or H2S's revision | none (`PilotCryogenicCatalogTest` pins the packages' `crude-regrouped-r2` and `-r3`, other records) | 0 |
| Format numbers, facts fields | none | 0 |

The cost was within "state dropped and rebuilt once", so the hard stop did not apply.

Writers. No tool writes these fields. `tools/crude-grades` writes only the cuts' `content`, `thermochemistry` and viscosity blocks. The ChemSep importer (`tools/compound-import/import.mjs`) writes a whole record from one selection-wide `properties_revision` and `fluid_domain`. It needs the DWSIM extract, which is not in the worktree. It has been out of step since S3 of batch 2026-11-15-supercritical-fluids (`ceefe09044`), which edited nine records in place the same way. A re-run of the importer would write those nine back to 2 MPa, and this record with them.

Left as they are: each cut's `freezing.source` and `thermochemistry.source` texts name "revision crude-regrouped-r1". They name the record revision whose molar mass the estimate used. The molar mass did not change, so the texts stay true. The Tia Juana test assays (`tjl19.json`, `tjl20.json`) carry `crude-regrouped-r1` as their own revision, not as a reference to a cut record: unaffected.

The examples were re-stamped by swapping the twelve tokens, not re-recorded with `tools/crude-unit-sample`. No value the sheets hold reads the changed field. The sample gates (`CrudeUnitSampleTest`, `SmallCrudeUnitTest`, `SmallUnitRecordingTest`) check this in part 2 if `select` picks them.

## Tests

Not run in part 1. Part 2 runs:

1. `./gradlew testClasses --max-workers=4`
2. `node tools/merge-lane/affected.mjs select --since 3e8e7cc1b`, its `PICK` lines stripped into `tmp/pressure-records/picks.txt`.
3. `./gradlew --init-script tools/merge-lane/record.init.gradle -PlaneTests=tmp/pressure-records/picks.txt <the tasks named> --max-workers=4`.
4. If the first run of `G3F12HydroprocessingRegionTest` prints a bound beyond its declared value or an `UNDECLARED` line, the bounds are copied in with the Edit tool and committed, and the rerun goes through `select --since <that run's commit>`. A naphtha edge row may cross its dew line or change its single-phase label between 1.8 and 2.2 MPa. If it does, the states go to the main thread with options; the measure and the feed are not changed. A flash that fails is a thermo finding, reported with its state, and the records commit `f3e813ea9` waits.

Expected to be picked, at least: `G3F12HydroprocessingRegionTest`, `BoilerSetsTest`, `FlowsheetExamplesTest`, `DesalterControlsTest`, `BoilerReliefTest`, `FluidFactsCompatTest`, the sample gates and the classes that load the cut records. GameTest or campaign lines that `select` names as due are reported, not run.

## Open items

- **The corpus gate's boiler expectations** (older than P0b): six `compat/fluid/*/expected.properties` still name the `delivery` field that `96349eedb` removed, so the left-out gate fails on its first boiler image. This is for the boiler one-pressure batch's owner, or a small fix of its own: write the boiler lines again without `delivery`.
- **Test heap, the third thread to meet it.** In the first picked run (task `test`, 1007 picked lines, `--max-workers=4`), one fork, Gradle Test Executor 33, ran out of heap ("failed reallocation of scalar replaced objects") after 618 s. Its 10 unfinished classes then passed in a run of their own. P0 met the same thing (15 classes, a tutorial film's `Actors.moved`).

- **The boiler valve's top.** The plan restores the value from before P0: 101 bar. Physics allows up to 133 bar, the end of the drum's table. With the 101 bar top, no valve fits at the default 1.1 times the set on a drum set above 91.8 bar, and the 101 bar top set itself can never carry a valve. A top of `BoilerLaws.high(MAX_SET)` (111.1 bar) would fit a valve at every drum set. It is a one-line change in `reliefTop`, for the main thread to choose.
- **The ChemSep importer** has not written the S3 records or this one. A per-entry `fluid_domain` and revision in its selection would let it do so. This is a tools item for later.
- **The evidence's temperature window:** settled. The thirteen evidence texts now state the 573.15 to 703.15 K the qualification covered, within r2 (main thread's decision; the commit after `2475b3aa8`).
- **Records left at 2 MPa:** 32 (`cubic_water`, 27 ChemSep compounds with ammonia among them, four light paraffins). They are a later item, as the plan rules.
