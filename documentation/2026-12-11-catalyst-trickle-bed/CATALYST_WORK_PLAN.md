# Designed catalysts and the trickle-bed reactor: work plan

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-12. The packages of [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) section 12, each written out so that the thread that builds it needs no further design: the files, classes and methods; the logic with its numbers; what is ruled out; the pitfalls; the tests; what done is. The design stays in the design plan ("plan 5.2" below), the composition in [CATALYST_COMPOSITION_PLAN.md](CATALYST_COMPOSITION_PLAN.md) ("composition 3.4"), the laws' numbers in [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md) and `tools/catalyst-law/law.mjs` ("the law check").

- **Code facts** were read on `main` at `95de8d5ef` (0.43.2) on 2026-12-12 by five read-only sweeps (notes `survey-*.md` in the main checkout's `research/2026-12-11-catalyst-trickle-bed/`). Classes and methods are named, never lines. A brief written from this plan checks its names again at its own start commit.
- **This plan starts nothing.** The build waits for the owner's word (O4). It reserves no number and starts no thread.
- **Open inputs** are named where they block a step: the owner's O2 (package W2), the owner's picks on three sets of option sheets (S2, C2, W4), and K0's settled constants (K1 to K3).

## 1. How the work runs

### 1.1 Batches and order

Each batch is its own branch, merges on the owner's word and leaves `main` working.

| Batch | Packages | Class | Production lines (a count, not measured) | Needs | Leaves `main` with |
|---|---|---|---|---|---|
| 0 | P0 | PHYSICS: a limit moves, after a thermo check | 150 | nothing | A 20 MPa limit; boilers unchanged |
| A0 | K0 | documents and tools | 0 (the law check, a fixture) | nothing | The reference run of every law and its fixture |
| A1 | K1, K2 | new records, a new pure package | 700 and 1100 | A0 | The records, the tags and `science/catalyst`; nothing uses them yet |
| A2 | K3 | a new pure package | 1500 | A1 | `science/reactor` |
| D1 | W1 | equipment shape and look | 500 | shape number 21 | A trickle bed with stated zones and pilot sizes; still cells only |
| B | S1, S2 | simulator | 900 and 700 | A2, D1 | A modelled trickle bed in the simulator that sizes and sends its design |
| C | C1, C2 | item and block | 700 and 700 | A1 | Catalyst items and the shop |
| D2 | W2, W3, W4 | runtime, controls, pages | 1600, 700 and 900 | A2, D1, C; P0 for a set above 10 MPa | A reactor that runs in the world |

- A batch above 1500 lines splits at a package boundary (D2: W2 alone, then W3 with W4).
- Side by side: P0 with anything; D1 with A1 and A2; C with A2, D1 and B. At most two Gradle invocations run on the machine at a time, so at most two build threads work at once.
- Each batch's merge carries its own merge preparation (`merge-prep` skill): the CHANGELOG entry, the version proposal, the translation commit, the code guide and the tutorial update. The tutorial's hydrotreating chapter comes with D2.

### 1.2 Who does what

| Work | Thread | Model, effort |
|---|---|---|
| K0; every brief; the review of every thread's diff; every merge of a thread branch into its batch branch | Main thread | Fable |
| The reactor's look with stated zones and at pilot sizes (W1's geometry); the content of the three sets of option sheets | Main thread (the owner's rules on looks and option sheets) | Fable |
| P0 | Sub-thread | Opus, high: a thermo defect may show |
| K3, W2 | Sub-thread each | Opus, high: a solver with exact conservation; the engine's port and cycle code |
| K1, K2, S1, C1, W1's fields and goldens, W3, W4; S2 and C2 after the picks | Sub-thread each | Opus, medium: a clear brief |
| Reading sweeps and lookups | Subagent | Sonnet, medium |

Every package that runs Gradle is a sub-thread in its own worktree (`.claude/worktrees/<name>/`), never a subagent. Its brief is a section of `research/2026-12-11-catalyst-trickle-bed/BRIEFS.md` in the main checkout, written from this plan in the eight points of `documentation/reference/COLLABORATION.md` section 5.

### 1.3 Common to every package

Each brief repeats these.

- **Read first:** `AGENTS.md` whole; `documentation/reference/code-guide/README.md`; then the rules files, chapters and skills the package names.
- **Tests.** After `./gradlew testClasses`, run `node tools/merge-lane/affected.mjs select --since <the thread's start commit, later its last pass>` with the batch branch's `tools/merge-lane`. Strip `PICK ` from its `PICK` lines into a file under the worktree's `tmp/` and run `./gradlew --init-script tools/merge-lane/record.init.gradle -PlaneTests=<file> <the tasks they name>` (the second Gradle on the machine with `--max-workers=4`). No `PICK` line: no run. A `FULL` line: no run; report it. Never a hand list, a package tree or a whole task; never `check` or `slowGates`. A new test class is named in the package below with what it proves; `select` picks it because it changed.
- **A test resource** goes under `src/test/resources/com/wormzjl/icheme/<the reading test's package>/` and its test names the file in a string constant (as `CrackingTest` names `cracking-cases.json`): `affected.mjs` then maps it to that class. A resource that no class names makes `select` answer `FULL`.
- **GameTests** are run by their batch name before the batch merges, never left as compiled only.
- **Texts:** only `src/main/resources/assets/icheme/lang/en_us.json`, keys appended in the batch's own block, labels written out in full. `LanguageFilesTest` and `UnitTextTest` are not run before the translation commit.
- **Working copies are CRLF:** edits with the Edit tool or line-based scripts, never `sed -i` or `perl -0`.
- **Saves** (`rules/saves.md`): facts are append-only and default to the earlier behaviour; enums by name; a state that does not match is dropped and rebuilt; a facts or shape change adds its corpus image.
- **Engine schedule** (`rules/engine-schedule.md`): nothing computes on the tick or in a packet handler; a player's input is a queued event shown as pending; a page is cached data.
- **Conservation** of mass, components, tags and energy is exact in every step.
- **Reporting:** a sub-thread reports on a decision needed (at once, with options), every 50 minutes at most (a few lines), and at the end. It never ends its turn to report progress.
- **Not allowed:** a dev client, real desktop input, a merge to `main`, a push, a format number that is not reserved.

### 1.4 Numbers, reserved on the owner's word (O4)

Checked on `main` at `95de8d5ef`: none of these is taken or reserved.

| Counter | On `main` | This work | Taken by |
|---|---|---|---|
| Equipment shape fields | 20 | 21 | W1 |
| Fluid checkpoint state format | 57 | 58 | W2 |
| Fluid facts schema | 37 | stays 37: `ReactorFacts` is a section appended inside it | W2, W3 |
| Network protocol | `icheme-42` | one new number for each batch that changes a payload, in merge order: B (the import list carries a reactor payload), C (the shop's packets), D2 (the reactor's views and edits) | S1, C1, W2 |
| Process simulator sheet file | 2 | stays 2: new optional keys | S1 |

The reservation is a documentation-only commit on `main` that adds "reserved by `2026-12-11-catalyst-trickle-bed`" rows to `documentation/reference/FORMATS.md`, before the first code commit of the batch that takes the number.

### 1.5 How these documents reach a build thread

The batch's documents and the law check are on the branch `claude/happy-cori-ebbcfb`, which is not merged: a thread started from `main` sees none of them. Two ways, both the owner's word:

1. **A documentation-only merge into `main`** (it changes only `documentation/` and `tools/`, so it needs no CHANGELOG entry and no version). Every later thread then starts from `main`. Recommended.
2. Each batch branch is cut from this branch. `main`'s later changes then come in by merging `main` into the batch branch.

### 1.6 The band a law is settled in

Told to the owner on 2026-12-11: the model aims at "something reasonable" across vendors, about a factor 2 in a rate, which is about 20 K in the temperature for a target. K0 settles each open law of the design plan's section 11 by one of three exits and writes which one into that row:

1. **Read:** its constants come from a measurement that was read on the page.
2. **Fitted inside the band:** its constants are fitted on measured points, and the check it belongs to is inside the limit stated in its step below.
3. **A stated fit:** no measurement separates it. It ships as a constant with its source, and K0 prints the result's change when the constant moves across its plausible range.

K0 does not wait for a paper that may not exist. A row that says "if one is published" gets one search and one fetch list to the owner; then it takes exit 3.

## 2. Batch A0, package K0: the reference run

- **Goal.** Every law of the design plan's section 11 run on real inputs, each row closed by an exit of 1.6, and a fixture that K2 and K3 reproduce.
- **Thread.** Main thread; reading subagents (Sonnet or Opus, medium) for papers. No Gradle. Tool: `node tools/catalyst-law/law.mjs` (about 6 minutes; `LAW_STOP=2` and `LAW_STOP=3` for the quick runs).
- **Lane.** Documents and tools. Nothing in `src/` but the fixture file of step K0.9.

| Step | What | Data it is fitted or checked on | Free parameters | Exit limit |
|---|---|---|---|---|
| K0.1 | **The sulfur law, one joint fit.** The two powers of T13 (on the dissolved hydrogen; on its ratio in the hydrogen sulfide term), the hydrogen sulfide constant by pair, the route shares, the promoter by route, a nitrogen term on the hydrogenation route | Ma 1994's class constants and his three rows with hydrogen sulfide added; Egorova and Prins 2004, Tables 1 and 2; Nakamura's pair data (composition 3.4); the pilot's sixteen points; the diesel anchor; calibration 2's twelve residue points | The two powers (0.25 to 0.45; 0.2 to 1); `kH2S` of the cobalt and tungsten pairs; the direct share of the hindered and refractory classes inside the reads (0.68 to 0.88 on dibenzothiophene, 0.25 to 0.40 on the dimethyl compound); the promoter's factor on the hydrogenation route (2 to 10); the nitrogen constant | Pilot: sixteen points within a factor 1.35; the pressure row each within 25 %; the gas rate's effect at least 1.6 at both space velocities (measured 2.1 and 3.5). Ma's three rows within 0.12. Residue within 1.35. The read modern recipes reach 10 mg/kg inside 335 to 355 °C ± 20 K. If no set meets all, the best set is kept and the missed set is named with its size |
| K0.2 | **Hydrogen per sulfur atom by class**, from the routes' stoichiometry in place of the recalled 3 and 5: 2 on the direct route and 5 on the hydrogenation route of a dibenzothiophene, 3 for the easy class | The route shares of K0.1; a diesel's chemical hydrogen consumption with K0.6 | none | Read, and one check on the diesel's hydrogen |
| K0.3 | **The life law.** The asphaltene class with `asphaltene_conversion`; nickel and vanadium apart; a run at one product sulfur with the temperature raised to hold it, to the catalyst's limit temperature; the filling of the mesopores along a macropore | The plant's life (4500 to 5000 h); Alvarez and Ancheyta's nickel, vanadium and asphaltene points (today 96 % removed against a measured 49 %); Chen 2022's metal uptake; Tamm 1981's profiles and pressure pair; Dautzenberg 1978's end; the patent's two capacities | The free share; the two metals' constants and energies; the asphaltene conversion's constant; the macropore law's one constant | The plant's life by fit. Alvarez and Ancheyta's metals within 15 points of removal at each temperature. Mean over peak within 0.1 of Tamm's. The sulfur's fall starts when the metals' activity is between 0.25 and 0.75 of its start (measured 0.38 to 0.6). Life ratios inside a factor 2 of the measured or modelled ones: smaller particle 1.7, pores of 13 nm against 8 nm 2, macropores 1.3 |
| K0.4 | **Coke.** A cover by function (direct route, hydrogenation, acid) in place of one cover; acid sites; the surface's power and the hydrogenation term; the level above 15 MPa | Gualda 1996, Table 5; a spent distillate hydrocracking catalyst's 10 wt% of carbon; calibration 3's eleven levels | The three covers; a term for acid sites | Covers fitted on the one table (exit 3: one paper). The level on a vacuum gas oil at 15 MPa and 390 °C within a factor 1.5 of the read 10 wt%. Acid sites: the two reads disagree, so no term unless that check fails. The surface's power and the level above 15 MPa: exit 3 as they stand |
| K0.5 | **Hydrocracking.** The kernel's `B` and `C` from the acid support and the feed's paraffins; the absolute rate and its nitrogen and ammonia terms | Stangeland 1974's curves; Mohanty 1991's plant; Ward 1993's three splits; Kobayashi 2007's nitrogen | A map of two constants per acid support | Mohanty's plant within 5 wt% for each product (met today). The three splits within 8 wt% (8 and 4 today: accepted, no second kernel shape). Nitrogen: read |
| K0.6 | **Saturation:** a cut's capacity for hydrogen and the equilibrium share against temperature and pressure | A diesel's hydrogen consumption; the plant's 14 K rise | The capacity rule against a cut's formula; one equilibrium constant with its heat | The rise within 20 %; the consumption within a factor 1.5 |
| K0.7 | **The bound sulfur's memory** between two reactors: a capacity form (sulfur bound per kg of resins and asphaltenes, released as they convert) against a sixth tag | A first bed's product run through a second, against Chen 2022's two beds and Alvarez and Ancheyta's plant row (88 % against the pilot's 76 %) | none: a choice of form | The capacity form is taken unless it misses the second bed by more than the band; the choice goes into K1's brief |
| K0.8 | **The type II factor above one layer** on the hydrogenation route (the model gives 4.8 where 2.5 is read) | Rinaldi's read value; check 7's recipes | The cap's value on the hydrogenation route | Within the read 2.5 ± 0.5 |
| K0.9 | **The fixture.** `law.mjs --fixture` writes `src/test/resources/com/wormzjl/icheme/science/catalyst/catalyst-law.json`: the constants, and cases with every input and output at 17 digits | The settled law check | none | Written; the README states the command |

- **The fixture's cases** (K2 and K3 name them): for each of six designs (the reference, the four of check 3, one chelated recipe) the pellet (texture, densities, sites by function, crush strength); effectiveness for six molecule sizes at three temperatures; the class constants on four catalysts at four temperatures and three pairs of dissolved concentrations; the coke level for calibration 3's eleven cases; twenty wear steps of one slice; the hydraulics of check 6's two beds; the kernel's rows for the twelve cuts at three parameter sets; one zone's march on stated inlet properties (so that it needs no flash).
- **Ruled out.** A second sulfur law form by route with its own hydrogen sulfide constant: Ma's rows speak against it (review, check 1). Fitting the coke's temperature term on Gualda's batch series: a closed batch. Waiting for a measurement above 15 MPa.
- **Pitfalls.**
  - The law check takes its densities, viscosities and solubilities from simple correlations (`rhoT`, `mu`, `lamH2`); the build takes the phase split, densities and viscosities from the engine's flash and only the solubilities from the correlations (plan T5). Fixture cases therefore state those properties as inputs.
  - JavaScript's `Math.exp`, `Math.pow` and Java's differ in the last digit: the fixture is compared at a relative 1e-9, as `cracking-cases.json` is at 1e-12 for simpler arithmetic.
  - Matsushita's carbon basis moves the coke level by 14 % (`COKE_MATSUSHITA=used`): the fixture is written on the default.
  - A page read comes before a constant carries a result: three transcription slips were found on the pages in this batch.
- **Done.** Every row of the design plan's section 11 says read, fitted inside the band or a stated fit, with its numbers. The review's checks print their anchors met or the miss named. The fixture is committed with the command that wrote it. The review, the two plans and the README are on the final run.

## 3. Batch A1

### 3.1 Package K1: records, the `catalytic` law, tags

- **Goal.** The data the laws read: a law type and a site on reaction records, the reaction records, five tags, the cuts' new content, support, phase and design records, one compound. No behaviour changes: no existing unit reads any of it.
- **Thread.** Sub-thread, Opus, medium. Lane: `science/reaction`, `science/solute`, `science/material` (hot file `MaterialCatalog`: this package holds it while it runs; no other batch in the thermo lane at that time).
- **Read first.** `rules/saves.md`; code guide chapters on the material catalog and on solutes and reactions; `tools/compound-import/README.md`; `tools/crude-grades/` for the content profile script.
- **Start from.** The fixture's `records` block: K0 freezes the field list below.

| Step | Files, classes, methods | Change |
|---|---|---|
| K1.1 | `science/reaction/Reaction`: `Site`, the sealed `Law`, the compact constructor's use and make counts | Add `Site.CATALYST_BED` (last constant). Add `record Catalytic(...)` to the permits list; it uses 0 tags and makes 0, as `Kinetic` and `Cracking` do. Fields: `Family family` (`DESULFURISATION`, `DENITROGENATION`, `DEMETALLATION`, `ASPHALTENE_CONVERSION`, `SATURATION`, `HYDROCRACKING`); `String consumes` (a tag) and `Optional<String> part` (its part tag; absent: what the parts leave); `Optional<String> makes` (a compound: `HydrogenSulfide`, `Ammonia`); `double directShare`; `double constant`, `referenceKelvin`, `activationJoulePerMole`; `double hydrogenOrder`, `ratioPower`, `hydrogenSulfideConstant`, `hydrogenSulfideHeat`, `nitrogenConstant`; `Size size` (the cut's own molecule, or a fixed diameter in nm); `double hydrogenPerUnit`, `heatJoulePerMoleHydrogen`; `String referenceCatalyst` (a design record's id); for `HYDROCRACKING` a nested `Kernel(rateSlope..., a, b, c rules)` as K0.5 settles |
| K1.2 | `science/material/MaterialCatalog`: `readReaction` (the law `switch`, its default message, the site `switch` and its message), a new `readCatalytic(JsonObject, Map<String,TagKind>)`, a new `checkCatalytic(Reaction, componentNames, tags, designs)` beside `checkCracking` in `parse` | JSON `"type": "catalytic"`, `"sites": ["catalyst_bed"]`. Every key is read by name and an unknown key is refused (`law.<key>: unknown field`), as `readCracking` does. `checkCatalytic`: the tags exist; a part's parent is `consumes`; the compound exists; the reference catalyst exists; a catalytic record's only site is `catalyst_bed` and no other law may name that site |
| K1.3 | Every place that lists the laws or the sites: `runtime/fluid/Reactions.applies`, `vessel`, `side`; `science/plant/column/BottomSite.apply`; `science/flowsheet/SheetReactions.records`; `science/flowsheet/SheetCompounds`; `science/fluid/thermo/FluidThermodynamics` (its plans per law); `science/reaction/SurfaceCoking` | A `Catalytic` record gives no term anywhere: these classes skip it as they skip `Kinetic`. The sealed interface makes the compiler name every `switch` that must gain the case. No `TagPlan` term, no `TagTransport` change, no checkpoint plan kind: an island never runs a catalytic record; the reactor's cycle does (K3, W2) |
| K1.4 | `science/solute/TagKind`: a new component `Optional<String> partOf`; `MaterialCatalog.readTag` (key `part_of`); `MaterialCatalog.readContent`; `science/solute/ContentProfile` (`contents`, `whole`, `fit`, `bounded`); `MaterialCatalog.assayContent` | A part tag has its parent's carriers, class, stranded rule, distribution and molar mass (checked), no `sum_group` and no `burns_to`. On a cut's `content` block a part's value is **its share of its parent on that cut**, 0 to 1. `ContentProfile` computes parents first, then each part as share × parent, so an assay's factors and targets scale parts with their parents. Parts of one parent sum to at most 1 on a cut (checked) |
| K1.5 | `src/main/resources/data/icheme/materials/solutes/`: `hindered_sulfur.json`, `refractory_sulfur.json` (parts of `sulfur`, bound), `asphaltene_nickel.json`, `asphaltene_vanadium.json` (parts of `nickel`, `vanadium`, dissolved, `stranded: stay`), `hydrogen_taken.json` (bound, on pseudocomponents, molar mass 0.002016, maximum as K0.6 gives); `src/main/resources/materials-index.json` | Five records, each with `revision` `<id>-r1` and its source line. One index row per file (`verifyMaterialIndex` fails the build otherwise) |
| K1.6 | `properties/crude_pc01.json` to `crude_pc12.json`: the `content` block; `tools/crude-grades/content-profile.mjs` | The script writes: `hindered_sulfur` and `refractory_sulfur` as shares (together 0 at a boiling point of 270 °C rising to 0.6 from 350 °C, split 26 to 15: plan 4.2); `asphaltene_nickel`, `asphaltene_vanadium` 0.33; and a new reserved key `saturable_hydrogen` (kg per kg, from K0.6's rule), read by `readContent` beside `holdup_weight`. Each cut's content `revision` is bumped |
| K1.7 | New kinds `catalyst_supports`, `catalyst_phases`, `catalyst_designs` under `materials/`; a new `science/catalyst/CatalystCatalog` with `parse(Map<String,String> resources)` in the form of `science/material/SolidFuelCatalog`; the kind set in `MaterialCatalog.parse`; the `MaterialCatalog` constructor and `build`; an accessor `catalysts()`; `materials-index.json` | Records (K2 defines the classes): supports (gamma alumina, silica-alumina, zeolite Y in alumina, titania, silica, alpha alumina: skeleton density, acid site density, largest surface, largest temperature, monolayer capacity); phases (molybdenum, tungsten, cobalt, nickel, platinum, palladium: oxide molar mass and density, role, functions); designs (the reference catalyst and composition 6's recipes). Each with a `revision`; in no package identity |
| K1.8 | `materials/reactions/`: `desulfurisation_easy.json`, `_hindered`, `_refractory`, `_bound`, `denitrogenation.json`, `demetallation_nickel.json`, `demetallation_vanadium.json`, `demetallation_asphaltene_nickel.json`, `demetallation_asphaltene_vanadium.json`, `asphaltene_conversion.json`, `saturation.json`, `hydrocracking.json`; `materials-index.json` | The constants of the fixture's `records` block, each record's `source` naming its paper and the law check |
| K1.9 | `tools/compound-import/` (`import.mjs` with a selection file); `components/`, `properties/`, `packages/refinery.json` | Dimethyl disulfide, if the ChemSep set holds it: the file is not in the repository, so the thread asks the main thread for the data set's path first. If it is absent the step is dropped and named in the report: a presulfided delivery and a sour feed still activate a catalyst (plan 10). Sulfur dioxide exists on `main`; nothing to add |

- **Decided here (mine).**
  - **A part tag is a plain tag in the engine.** It moves and mixes as any tag of its class; `part_of` lives in the catalog only (content as a share, checks). The one law that consumes a parent in bulk is the reactor's, and its cycle takes the parts with it. Where another law removes some of a parent (thermal cracking turns the sulfur of gas products into hydrogen sulfide), a part can stand slightly above its share; the reactor reads each cut's parts scaled down to their parent when they exceed it (K3). Ruled out: a follow rule in `TagTransport`, `SiteReaction` and `CrackingPlan` that scales parts whenever a parent changes: three hot paths for a deviation as large as the sulfur of cracked gas.
  - **The wear and pellet constants are Java constants** of `science/catalyst` with their sources, pinned by the fixture; the reaction constants are records. Ruled out: a record kind for the wear law's constants: one more kind and no reader but one class.
  - **Three record kinds, one catalog class of their own.** Ruled out: reading them inside `MaterialCatalog`: it is the lane's hot file and they name nothing of the thermo.
- **Pitfalls.**
  - `readReaction` does not refuse unknown top-level keys and `uses`, `makes` and `enthalpy` are required even when empty: the new records write `"uses": []`, `"makes": []`, `"enthalpy": "none"`, `"window": {}`.
  - The checkpoint drops a saved tag plan whose record revision moved; catalytic records are in no plan, so their revision bumps cost nothing saved.
  - The new tags appear on every stream that carries a cut: sample cards and the tags pages list them. Their lang keys go in with K1.5.
  - `ContentProfile`'s sum-group bound and holdup weights are untouched; a part is not a member of a sum group.
  - `V3ColumnPresets.validate` runs on every reload: a preset that lists tags by hand may need the parts.
- **Tests.**
  - New `science/reaction/CatalyticRecordTest`: every bundled catalytic record loads with the fixture's constants (1e-12); each invalid field is refused naming it (the `refused(resources, path, field)` helper of `MaterialReactionTest`); a catalytic record on another site, and another law on `catalyst_bed`, are refused.
  - New cases in `science/material/MaterialSoluteTest`: the five tags load; a part with another class than its parent is refused; a cut's parts scale with an assay's sulfur target (the medium crude at 1.5 wt%: each cut's `hindered_sulfur` equals its share times its sulfur to 1e-12); parts above 1 in sum are refused.
  - New `science/catalyst/CatalystCatalogTest`: the bundled supports, phases and designs load; a design naming a missing support or phase is refused; a record with no revision is refused.
  - `MaterialCatalogTest` and `CrackingTest` are picked by `select` and stay green unchanged.
- **Done.** The build's `verifyMaterialIndex` passes; the picked classes pass; no existing reference moved (a STRUCTURE result for everything that existed); the thread's report lists every `switch` it extended.

### 3.2 Package K2: `science/catalyst`

- **Goal.** A catalyst's design, its pellet, its activity and its wear as pure code, equal to the law check at 1e-9.
- **Thread.** Sub-thread, Opus, medium. Lane: a new package `science/catalyst` (no hot file). No Minecraft class, no engine class: `java.util`, the records of K1.7 and `science/math` only.
- **Read first.** Composition plan whole; design plan 3; `tools/catalyst-law/law.mjs` (the functions named below are the formulas).

| Step | Class | From the law check | Content |
|---|---|---|---|
| K2.1 | `CatalystDesign` (record) with `Form`, `Preparation`, `Delivery` enums and `Loading(phase, massShare)`, `Additives`, `Zeolite`; `CatalystDesign.checked(...)` | the design objects of checks 3 and 7 | The fields of plan 3.1 in SI. `checked` refuses a value outside plan 3.1's ranges and composition 5's shop limits, naming the field; it never repairs. `equals` by value: two equal designs stack as items |
| K2.2 | `CatalystSupport`, `CatalystPhase` (records, read by K1.7) | `RHO_OXIDE`, `PAIRS` | The record fields of K1.7 |
| K2.3 | `Pellet` (record) and `Pellet.of(CatalystDesign, CatalystCatalog)` | `onSupport`, `pellet`, `SHAPES`, `CHELATED`, `phosphorus` | Finished surface, pore volume and pore diameter after the oxides take their volume; porosity; pellet and bulk density; bed void and the length `L` by form; the monolayer cover at 4.2 atoms per nm²; dispersed base metal with the cap of 1 layer (1.6 chelated); the promoter curve with its maximum at 0.3; sites and the four functions (direct, hydrogenation, demetallation, acid) by pair, preparation and phosphorus, the larger of preparation and phosphorus; crush strength `σ0 exp(−b ε)` |
| K2.4 | `PoreDiffusion` | `Fh`, `TAU`, `Deff`, `stokes`, `dMol`; `eta` | `F(λ) = (1 − λ)^3.5`, 0 from λ = 1; tortuosity 1.4; macropores of 100 nm as a parallel path; the molecule's diameter from a molar mass and density; `eta(φ) = tanh φ / φ`, 1 below 1e-6 |
| K2.5 | `CatalystState` (record: coke, nickel, vanadium, mouth deposit, mouth layer share, sintered share, sulfided share, process hours) and `Activity.of(Pellet, CatalystState)` | the slice state and `aC`, `cov`, `aSite`, `act` in `life` | Activity of a function = fresh sites × sulfided share × (1 − coke's cover by function) × (1 − sintered) × (1 − the share of the open pore volume the metals' deposit fills, at least the mouth layer's); the narrowed pore diameters for `PoreDiffusion` |
| K2.6 | `CokeLaw` | `cokeLevel`, `cokeFeed`, `FAST`, `TAUSLOW`, calibration 3's constants | `level(Pellet, asphaltenes, dissolvedHydrogenRatio, kelvin)`: 17.5 g per 100 g × (surface / 200)^0.5 × (1 + 0.6 × missing hydrogenation) × (0.65 + 0.35 a / (a + 0.002)) × ratio^−0.5 × exp(−27 100 / R (1/T − 1/653.15)), with K0.4's final constants; `step(coke, level, dtProcessSeconds)`: three quarters at once on a fresh slice, the rest by the exact exponential with 60 h, never above the open pore volume |
| K2.7 | `Wear` | the loop body of `life` | `step(CatalystState, Rates, Pellet, dt)`: metals laid over each class's shell, the mouth layer's share, the pore mouth's narrowing, the deposit never above the open pore volume (the excess is returned as not removed, so the cycle leaves that metal in the oil); sintering above the phase's limit temperature; sulfiding and its loss (plan 3.3) |
| K2.8 | `Regeneration` | none (plan 3.4) | `burn(CatalystState, kelvin)`: coke to 0, sulfided share to 0, sintering if above the limit, a chelated preparation back to standard; what a burn cannot return stays. `spent(state, pellet)`: a closed pore mouth |
| K2.9 | `CatalystLife` | `life` with K0.3's run at one product sulfur | The run-length predictor the shop's Test page and the designer's Run length page call: a list of (process hours, temperature needed, what limits). Pure; called on the simulator's thread or a worker, never on the tick |

- **Ruled out.** A fill factor on the deposit (the read density gives the capacities). A hash of a design as its identity (an item carries the design by value). Any property call: K2 takes viscosity and dissolved concentrations as arguments.
- **Pitfalls.**
  - Units: the law check works in cm³, g and nm; K2 is SI inside and converts at `Pellet.of` and at the constants, once, with the conversion written at the constant.
  - `Math.pow` with a negative base in the hindrance: guard λ ≥ 1 first.
  - Determinism: `exp`, `log` and `pow` go through `science/math/DeterministicMath` (and `DeterministicPow`), as every result that is saved or compared across machines does; `tanh` is written from its `exp`.
  - A state is saved on items rounded to twentieths (plan T9): rounding is the item codec's (C1), never `Wear`'s.
- **Tests.** New `science/catalyst/CatalystLawFixtureTest` reads `catalyst-law.json` (same package, so `select` maps it): every pellet field, effectiveness, coke level and the twenty wear steps at 1e-9. New `CatalystDesignTest`: each range refusal names its field; equal designs are equal. New `WearTest`: deposit and coke never exceed the pore volume over 10 000 random steps (asserted on the open volume, to 1e-12); a burn returns coke and never metals.
- **Done.** The fixture test passes at 1e-9; the package imports nothing outside `java.*`, `science/math` and K1.7's records; no existing class changed.
