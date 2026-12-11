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

## 4. Batch A2, package K3: `science/reactor`

- **Goal.** The bed as pure code: hydraulics, one solve that returns a table, one cycle that applies a table by arithmetic, and the bands that ask a new solve (plan 5).
- **Thread.** Sub-thread, Opus, high. Lane: a new package `science/reactor`; one added line group in `science/fluid/diagnostics/SolverDiagnostics` (counters). No Minecraft class and no `runtime` class.
- **Read first.** `rules/physics.md`; plan 4.3 and 5; code guide chapters on the thermo engine and on the column's run (the `SplitTable`, `ColumnCycle` and `DriftBands` this package mirrors); `science/reaction/CrackingPlug` as the model of a march on `StiffMarch`.

| Step | Class | Content |
|---|---|---|
| K3.1 | `ReactorDesign` (record): diameter; `List<Zone>` top to bottom (`height`, `CatalystDesign`, item count); `List<Distributor>` (quench on or off, valve capacity kg/s); thermowell heights (at most 12); `OperatingPoint` (outlet pressure set, inlet temperature, each quench's mode and set) | Plan 5.1. `checked` refuses, naming the field: 1 to 4 zones, a zone of 0.5 to 7 m, a diameter on W1's list. Item capacity of a zone = `floor(zone volume × bulk density / 100 kg)` (plan T8) |
| K3.2 | `BedThermo` (interface) with `Phases` (record: liquid and gas moles by component, liquid and gas density and viscosity, enthalpy, temperature, pressure) | The only door to properties: `tp(kelvin, pascal, moles)`, `ph(pascal, joule, moles, guessKelvin)`, `standardDensity(moles)` (the liquid's density at 20 °C from the cuts' standard densities, for the solubility law). Production form `EngineBedThermo` wraps `science/fluid/thermo/FluidThermodynamics` (`on(compounds)` for the model; `equilibriumTP`, `equilibriumPH`; `phaseMoles`, `phaseMass`, `phaseVolume`, `phaseSpecificEnthalpy`, `phaseViscosity`; `PortStreams.phaseDensity`); a returned null or a refusal becomes a refused solve, never a guess. Tests use a fixed-property form |
| K3.3 | `Solubility` | Korsten and Hoffmann's two correlations (the law check's `lamH2`, `lamH2S`, `henry`): dissolved hydrogen and hydrogen sulfide in mol/m³ from the gas's partial pressures (`y_i P` from the flash's gas moles; the engine has no partial-pressure accessor), the temperature and the liquid's standard density. Outside the measured range (above 380 °C, a density above 0.97) it extrapolates and sets a notice flag on the table (plan T5) |
| K3.4 | `BedHydraulics` | The law check's `hydro`: Larachi 1991's pressure gradient and liquid saturation, Al-Dahhan and Dudukovic 1995's wetting, the bed void less the deposits of the slice, the hydraulic diameter from the pellet's `6 L`. Surface tension is one constant, 0.009 N/m (recalled; the engine gives none): K0.9 pins it. A zone with no liquid uses the gas-phase form (Ergun) and wetting 1 |
| K3.5 | `BedKinetics` | The rate of each catalytic record on a slice: K2's `Activity` and `PoreDiffusion`, the record's constant, energy, hydrogen order and inhibition terms on K3.3's dissolved concentrations, wetting as the law check applies it (`o.wet` in `hds`). A cut's parts read scaled to their parent where they exceed it (K1's decision) |
| K3.6 | `StangelandKernel` | The law check's `products`: the product shares of each cut over the lighter cuts and the light gases, integrated over each product's boiling range; each row sums to 1 to the bit (its largest entry is 1 less the others); a cut too light to crack has no row. Hydrogen per kg cracked = the products' formula hydrogen less the feed's |
| K3.7 | `BedSolve.solve(ReactorDesign, List<Reaction> catalytic, states by zone and slice, Inlet feed, Inlet hydrogen, Inlet quench, BedThermo, Runnable checkpoint)` returning `BedTable` or `Refused(reason)` | Per zone, top to bottom: (1) the inlet = the zone above's outlet plus the distributor's quench, mixed at constant enthalpy by `ph`; (2) hydraulics at the inlet's phases; (3) the march on `StiffMarch.march` over the zone's height in two halves, the state being the cuts' moles, the tags' kg by class, the gas species' moles and the temperature **rise** above the zone's inlet (the march wants states at or above 0; every reaction here gives heat); properties are those of the last flash: the inlet's for the first half, a `ph` flash at the half-way composition and enthalpy for the second; (4) the outlet by a `ph` flash at the inlet's enthalpy plus the heat released, so the zone's energy is exact and the march's own rise serves the kinetics only. Three flashes a zone. `checkpoint` is called in every march step and flash (the worker's cancel and budget) |
| K3.8 | `BedTable` (record) | Per zone: for each reaction and lump the extent `k τ` at the solved state with its activation energy; the cracking matrix; hydrogen and heat per unit converted; the temperature profile at the thermowell heights and at each slice; the pressure drop; the wetting; the deposit rates per slice per kg of feed; each quench's price (enthalpy per mole by component at the header's state). Also the limits (plan 5.6), the notice flags and the inputs it was solved at (`BedBands`' reference) |
| K3.9 | `BedCycle.step(BedTable, Taken taken, double room, states, sets)` returning `CycleResult` (moles made by component, signed; tags consumed and made; hydrogen consumed; heat; the effluent's moles, tags and energy; deposit rates per slice; readings; conditions) | Plan 5.3, arithmetic only, no property call. Order: scale the intake by the effluent's room; rescale each extent to the cycle's space velocity and inlet temperature; conversions `1 − exp(−k τ)`; hydrogen needed (plan 4.3) against the hydrogen taken, every conversion scaled by the share held (`HYDROGEN_SHORT`); apply conversions and the cracking matrix; a quench in temperature mode by the energy balance on the table's prices, bounded by its valve's capacity and by what the quench account holds (`QUENCH_SHORT`); the effluent = everything taken plus what was made less what was consumed; energy out = energy in + heat |
| K3.10 | `BedBands.check(reference, now)` returning a reason or none | Plan 5.4's bands: a new component; the composition (sum of the shares' moves above 0.01); hydrogen partial pressure 3 %; inlet temperature 3 K; flow 20 %; a quench 5 %; any slice's activity 2 %; a set point; a catalyst loaded. The caller spaces non-urgent solves 600 ticks apart and lets one pend |
| K3.11 | `SolverDiagnostics`: `bedSolves`, `bedFlashes`, `bedMarchSteps` (`LongAdder`, counted when `ENABLED`) | Cost is judged by these, never by time (plan 6). Targets asserted in a test: 3 flashes a zone; march steps under 400 a zone on the anchors |

- **Numbers to expect** (the law check's, through its own property correlations; through the engine's thermo they move, so K3's anchor test has bands):
  - Diesel, the designed chelated catalyst, 6 MPa, space velocity 1.67: about 17, 4 and 0 mg/kg of sulfur at 335, 345 and 355 °C.
  - The pilot gas oil at 370 °C and 10 MPa: 3600 mg/kg at space velocity 4.58 and 450 at 0.85 (measured 4000 and 500).
  - Mohanty's plant with recycle: each product within 5 wt%.
  - Check 6's two beds: 23.7 and 36.5 mbar/m, wetting 0.53 and 0.68.
- **Ruled out.** A gas-liquid transfer resistance (gas and liquid are at equilibrium in a slice: plan T12). Reading the engine's dissolved hydrogen (every hydrogen pair is zero by rule: plan T5). Carrying temperature itself as a march state (it must stay above 0 and would dwarf the amounts; the rise is carried). A property call in `BedCycle`. A hold on a state outside the data range (a notice; AGENTS.md, thermo validity).
- **Pitfalls.**
  - `StiffMarch` is autonomous and budgets 20 000 steps; an `Outcome` that is not `complete` is a refused solve with its reason, never a partial table.
  - A runaway zone is a result, not a failure: the march stops at the catalyst's limit temperature plus 100 K through its `stop` predicate and the table carries `EXCURSION`.
  - The cracking matrix must keep each row's sum at exactly 1 after the rescale of extents: rescale the extent, never the row.
  - `hydrogen_given` is repaid before `hydrogen_taken` grows (plan 4.1): both are tags, and the hydrogen balance counts both.
  - Exactness: `CycleResult` is built so that the effluent's moles are the intake's plus `made`, summed in one fixed order; the test asserts to 1e-12 relative, as `ColumnCycleTest` does.
  - `equilibriumTP` throws outside `NumericalBox` and returns null without convergence: both become `Refused`.
- **Tests** (all in the `test` task; `science/reactor` is not in a gate group).
  - `BedCycleConservationTest.everyComponentTagAndTheEnergyCloseOverAThousandDriftingCycles`: a fixed seed, a feed, a hydrogen rate and a temperature that drift; a table solved every 50 cycles on the fixed-property thermo. Asserts each cycle: mass in = mass out (1e-12); sulfur in = sulfur out + the sulfur of the hydrogen sulfide made, the same for nitrogen and the metals to the deposit; gas hydrogen consumed = plan 4.3's four terms; energy in + heat = energy out.
  - `BedFixtureTest`: hydraulics, the kernel's rows and the one-zone march on stated properties against `catalyst-law.json` at 1e-9 (the fixture is read from `science/catalyst`'s resource folder by its full path in a string constant).
  - `BedSolveAnchorsTest` (the engine's thermo, the bundled catalog through `FluidTestSupport`): the four anchors above inside a factor 1.5 in sulfur left, 5 wt% plus 2 for Mohanty's products, 30 % for the pressure gradient; and the counters' targets.
  - `BedBandsTest`: each band trips at its bound and not inside it; `BedCycleShortageTest`: hydrogen short, the effluent full and a quench short each scale and name their condition, and still close.
- **Done.** The conservation test passes at 1e-12 over a thousand cycles; the fixture test at 1e-9; the anchors inside their bands, or the miss reported to the main thread with its numbers before anything is tuned; no class outside `science/reactor` changed but `SolverDiagnostics`.

## 5. Batch 0, package P0: the pressure limit to 20 MPa

- **Goal.** The owner's decision O1 ("Yes, 20 MPa"): the largest operating pressure and the largest relief set rise from ambient + 10 MPa to ambient + 20 MPa, after a check that the thermo holds there. Boilers keep their own top.
- **Thread.** Sub-thread, Opus, high. Lanes: thermo tests, equipment (`EquipmentShape`, a hot file), runtime (`FluidDeviceSpec`), `network/FluidNetwork`. It waits for nothing and may run first.
- **Read first.** `rules/physics.md` (thermo validity: no hold outside a data range), `rules/measurement.md`, the code guide's steam-generation chapter.

| Step | Files, classes, methods | Change |
|---|---|---|
| P0.1 | New `src/test/java/com/wormzjl/icheme/science/thermo/qualification/G3F12HydroprocessingRegionTest`, in the form of `G3F11SupercriticalRegionTest.m6PairsOfTheCutsWithLightGases` (`G3Support.bundledNetwork()`, the crude presets, `engine.tp(EquilibriumRequest.tp(t, p, basis, feed, PhaseCompetition.FLUID_ONLY), ...)`, `hold(key, worst)`, the `DECLARED` list, `assertHeld()`) | The medium and heavy crudes' diesel (`crude_pc05` to `07`), vacuum gas oil (`08` to `10`) and residue (`10` to `12`) with hydrogen at 300, 800 and 1500 Nm³/m³ and 1 mol% hydrogen sulfide; TP flashes at 573.15, 623.15, 673.15 and 703.15 K and 2, 5, 10, 15 and 20 MPa, and a PH flash back at each state's enthalpy. It asserts: every flash returns; the PH flash returns the TP temperature within 0.01 K; the phase amounts, the liquid's density and its enthalpy are continuous across 2 MPa, where the cuts' data range ends (steps of 0.1 MPa from 1.8 to 2.2 MPa: no jump above 1 % a step). It prints the engine's hydrogen in the liquid beside Korsten and Hoffmann's solubility: a comparison, not an assertion (no rate law reads the engine's value). Run once, copy the printed `UNDECLARED` lines into `DECLARED`, run again |
| P0.2 | Stop rule | If a flash fails or a property jumps, P0 stops here: the finding goes to the main thread with the state and the numbers, and no limit moves |
| P0.3 | `science/fluid/network/BoilerLaws`: a new constant `MAX_SET = AMBIENT + 1e7` | The boiler's own top, the value both limits have today. `BoilerTable.TOP_PRESSURE` (133 bar, 1.2 × 1.1 × the top set) is unchanged |
| P0.4 | The four readers of the limit that mean a drum: the `Boiler` compact constructor in `runtime/fluid/FluidDeviceSpec`; `network/FluidNetwork.boilerSets` (and its message "at most 101 bar"); `science/flowsheet/unit/SteamDrum.set(Params)`; `science/flowsheet/unit/ColumnDoor.steamPressure(row)` (a pumparound kettle's drum) | Each reads `BoilerLaws.MAX_SET` in place of `EquipmentShape.MAX_OPERATING_PRESSURE`. No boiler behaviour changes |
| P0.5 | `science/equipment/EquipmentShape.MAX_OPERATING_PRESSURE`; `runtime/fluid/FluidDeviceSpec.MAX_RELIEF` | Both to `AMBIENT + 2e7`. Their other readers follow with no edit: a shape's `operatingPressure` and the spec's (desalter), `DesalterSizing.built`, the constructor screen's clamp, `EquipmentConstructorBlockEntity`, `EquipmentShellBlockEntity`'s read, `FluidDeviceSpec.reliefTakes` and `desalterPressure`, `FluidNetwork`'s desalter set edit, `DesalterCut.plannedPressure`, `BoilerCut.drumSet` (its upper bound is the stored set) |

- **Logic.** A wider accepted range; nothing saved changes meaning; a value saved inside the old range reads as before. A boiler's safety valve may now be set above a drum at its top set, which the old shared limit did not allow.
- **Ruled out.** A rated pressure, a wall thickness or a rupture law: the owner's ruling of 2026-11-24 makes design pressure its own package. A hold above 2 MPa: the cuts extrapolate with a notice. New hydrogen pairs: the owner's rule keeps every hydrogen pair at zero.
- **Pitfalls.** `BoilerSetsTest.theServerChecksEachRange` pins "at most 101 bar" and a refused 102 bar: both must stay true, which is why P0.4 comes before P0.5. Tests that use 100 bar kettles (`CrudeUnitSampleTest`, `UtilityRegulationTest`, `SteamGeneratorUnitTest`) stay inside the boiler's top. `EquipmentShapeCompatTest` refuses a desalter pressure of 0.5 bar: the lower limit does not move. The qualification family runs in `test` and is no lane step.
- **Tests.** The new qualification class. One new case each, added to existing classes: `EquipmentShapeCompatTest` (a desalter shape at 15 MPa reads back; one at 21 MPa is dropped with its repair line), `BoilerSetsTest` (102 bar still refused), `DesalterControlsTest` (a relief valve set at 190 bar is taken; one at 201.5 bar refused).
- **Done.** The qualification test holds with its declared bounds; the picked classes pass; the boiler tests are unchanged; the review of the batch states the old and new limit and that no reference moved.

## 6. Batch D1, package W1: the reactor's shape and look

- **Goal.** A trickle bed whose zones have stated heights, with pilot diameters, stated thermowell points and a distributor between each two zones. Still cells only: nothing registers with the fluid engine.
- **Thread.** The look is the main thread's (the owner's rule: any look is built here, from real references, with the `models-and-sfx` skill). The fields, the codec, the goldens and the constructor row are a sub-thread's, Opus, medium, after the look is fixed. Lane: equipment (hot file `EquipmentShape`). Needs shape number 21 reserved.
- **Read first.** `rules/equipment.md`, `rules/saves.md`, the `models-and-sfx` skill, the code guide's equipment-designs chapter.

| Step | Files, classes, methods | Change |
|---|---|---|
| W1.1 | `science/equipment/EquipmentShape`: three new record components, appended, with an overloaded older constructor and `withZones(...)`, `withThermowells(...)`, `withQuench(...)` copies, as fields 19 and 20 were added | `zoneHeights` (`List<Double>`, metres, top to bottom, 0.5 to 7 each, at most 4; empty = today's computed beds), `thermowells` (`List<Double>`, metres above the bottom tangent line, at most 12; empty = today's three per bed), `quenchMask` (an int: bit `i` set = the distributor under zone `i + 1` injects; default all set). Only on `Kind.TRICKLE_BED_REACTOR`; `IllegalArgumentException` elsewhere |
| W1.2 | `world/level/block/entity/EquipmentShellBlockEntity`: `readShape`, `writeShape` | Written only when not default, read by name (`ZoneHeights`, `Thermowells`, `QuenchMask`). Absent = default with no repair. Out of range, or on another kind = dropped with a repair line, as fields 19 and 20 |
| W1.3 | `EquipmentShape`: `operatingPressure` (field 19) | Allowed on `TRICKLE_BED_REACTOR` too: the reactor's outlet pressure set rides on the shape as the desalter's does |
| W1.4 | `science/equipment/UnitDesign.Sizes`; `TrickleBedReactorDesign` | `Sizes` gains a list of extra sizes below `minSize` (`0.4, 0.6, 0.8`: plan T11); every reader of `minSize`, `maxSize` and `sizeStep` (the constructor's size row, `DesalterUnit.shape`'s kind of check) goes through one `Sizes.allows(size)` and `Sizes.next(size, direction)`. Layout revision 2 to 3 |
| W1.5 | `TrickleBedReactorDesign`: `tangentLength`, `bed(d)`, the quench risers, the thermowells, `catalyst(d, beds)`, `held()` | With stated zones: tangent length = top zone + Σ zone heights + a quench zone under each zone but the last (`quenchZone = 1 + 0.1 D` where the distributor injects; 0.4 m where it only redistributes). Risers and their drawn valves only at injecting distributors. Thermowells at the stated heights. `held()` gives each zone's volume. With an empty `zoneHeights` every figure is today's, bit for bit |
| W1.6 | The nozzle order in `TrickleBedReactorDesign` | Declared in the order FEED, HYDROGEN, QUENCH, EFFLUENT. All four are `PortClass.BULK`, and W2 matches a nozzle to its unit slot by the count of its class in declaration order. If today's order differs, changing it moves nothing a player sees; the golden pins it |
| W1.7 | `client/gui/common/ConstructorColumn.design` | A manual design keeps the diameter, bed count and skirt rows; stated zones arrive only by import from a simulator (as a column's trays do). One reading row shows each zone's height and volume when they are stated |
| W1.8 | `src/test/resources/compat/layouts/layouts.txt`; `EquipmentLayoutGoldenTest.line()`; `EquipmentShapeCompatTest`; a new `src/test/resources/compat/.../shapes-21.snbt`; the `SHAPE_FIELDS` constant; `documentation/reference/FORMATS.md` | The three new components are stripped from a golden line when default (in both tests), so the three existing trickle-bed lines stay as they are but for `revision 3`. New lines: a 0.4 m one-zone pilot, a 0.8 m two-zone pilot, a 3 m three-zone reactor with one distributor that does not inject. The corpus image holds a shape with every new field; `SHAPE_FIELDS` 21; the FORMATS row (`FormatsTableTest` compares it) |
| W1.9 | `tools/equipment-drawings/update.ps1 -Check`, then `-Only TRICKLE_BED_REACTOR` | The reference drawings of the kind |

- **The look, before any code** (main thread): references of a pilot hydrotreater (a 0.4 to 0.8 m shell on a frame, flanged heads, a thermowell bundle) and of a commercial reactor's quench piping; then the design at 0.4, 0.6 and 0.8 m: the top elbow, the tee and the skirt do not scale down below about 1 m (a 60 mm feed nozzle, a platform wider than the shell), so the pilot sizes get a frame in place of a skirt and no top deck. Renders of each size go to the owner before the goldens are recorded.
- **Ruled out.** Zones as separate vessels. A second quench nozzle (plan T1: one header; the cut unit has four slots). Editing zone heights in the constructor (they are a simulator result).
- **Pitfalls.** `science/equipment` tests run in the `equipmentGates` task from a copied class path with hand lists in `build.gradle`: a new test class there must be added to the gate's list or it fails with `NoClassDefFoundError`. A golden line is the shape's `toString`: a new component changes every line unless it is stripped when default. `EquipmentShape` is the equipment lane's hot file: no other batch in that lane while W1 runs. Layout revision 3 re-lays placed reactors of revision 2 by the usual path; W1 states in its review what a placed reactor does on load.
- **Tests.** `EquipmentLayoutGoldenTest` and `EquipmentShapeCompatTest` (existing, extended); a new case in `ConstructorColumnTest` (the trickle bed's rows with and without stated zones); `FormatsTableTest`.
- **Done.** The three old lines unchanged but for the revision; the new lines recorded once after the owner has seen the renders; the corpus image reads; the drawings' check passes.

## 7. Batch B

### 7.1 Package S1: the simulator's trickle bed

- **Goal.** The `trickle_bed` tile becomes a modelled unit that solves on the sheet, sizes itself and sends its design to a constructor.
- **Thread.** Sub-thread, Opus, medium. Lane: flowsheet and control (hot file `SheetSizing`). One protocol number.
- **Read first.** `rules/equipment.md`; the code guide's process-simulator chapter; the `gui-creation` skill's `references/server-actions.md` for the import path.

| Step | Files, classes, methods | Change |
|---|---|---|
| S1.1 | New `science/flowsheet/unit/TrickleBedUnit implements UnitModel`; `science/flowsheet/UnitTypes.MODELS` | Ports `in("feed")`, `in("hydrogen")`, `optionalIn("quench")`, `out("effluent")`. `calculations(WiredUnit)`: one calculation that reads the three inlets, builds a `ReactorDesign` from the unit's `Params`, runs `BedSolve.solve` with fresh catalyst or with catalyst aged to `age_hours` by `CatalystLife`, writes the effluent with `u.write`, and reports with `report.reading`: sulfur and nitrogen out (mg/kg), conversion to lighter cuts, hydrogen consumed, each zone's rise and average temperature, the pressure drop, the least wetting; `report.duty` 0; a `Note.warning` for each of plan 5.6's conditions. A refused solve throws `FlowsheetFailure("unit.solve", reason)` |
| S1.2 | The unit's `Params` keys (no door record class exists; settings are JSON keys) | `diameter`; `zones` (rows of `height`, `catalyst`: a name in the sheet's library); `quench` (rows of `mode` `flow` or `temperature`, `set`, `capacity`, `on`); `thermowells` (heights); `pressure` (the outlet set); `inlet_temperature` (a reading only: the feed stream brings it); `age_hours` (0 = fresh) |
| S1.3 | `science/flowsheet/Flowsheet` (a new field); `FlowsheetFile.read` and its writer; a new `src/test/resources/compat/flowsheet/format-2-catalysts.json` | A new optional root key `catalysts`: a list of `{name, design}` (K2's design as JSON by the codec of C1 if it exists by then, else by a Gson form of the same fields). Written after `sizing` only when not empty; absent reads as empty. `FORMAT` stays 2. A unit that names a missing catalyst is refused with `unit.setting`, `catalyst` |
| S1.4 | The eight places a modelled type is listed: `client/gui/flowsheet/Tiles` (the tile's lit flag, a `prefix` case `"R"`); `SheetEditor.defaults` (a one-zone default with the reference catalyst); `SheetLayout`'s port places (feed and hydrogen at the top, quench at the side, effluent at the bottom); `UnitDoors.door` (S2's door; until S2 a plain door of entries); `SelectionColumn` (the readings of S1.1); `sizing/SheetSizing.Sizing.first`; `sizing/PathWalk.start` and `walk` (the reactor ends a pressure path at its inlets and starts one at its effluent: it holds its own pressure) | As the desalter's cases |
| S1.5 | New `science/flowsheet/sizing/ReactorSizing` in the form of `DesalterSizing` (`Size`, `Load.of`, `rate`, `auto`, `built(size, rating)`); `UnitSize`'s permits list; `Limit` constants with `limit.<name>` lang keys; `SizingFactsFile`'s two switches; `client/gui/flowsheet/SizingPage`'s six switches | `Size(diameter, zoneHeights)`. Rows (plan 7.3). MUST: pressure drop under the weakest zone's crush limit; each zone's outlet under its catalyst's limit temperature; trickle regime. SHOULD: wetting at least 0.8; rise per zone at most 30 K (20 K with an acid catalyst); bed over particle diameter at least 20; Mears' bed-length criterion; each quench valve's capacity; outlet hydrogen partial pressure. Auto: the smallest diameter of W1's list and zone heights that meet every MUST with `Limit.AUTO_SPARE` 20 %, each trial a real `BedSolve`. `built` returns W1's shape with `withZones`, `withThermowells`, `withQuench`, `withOperatingPressure` |
| S1.6 | `science/equipment/SentDesign` (a second nullable payload `ReactorDesign reactor` beside `column`); `SentDesignTags` (key `Reactor`); a new `ReactorDesignTags` (NBT of the zones' expected catalysts, each valve's capacity, the quench sets and modes); `SheetSizing.designs`; the constructor's `Design` record and `Design.landed(sent)`; `network/EquipmentNetwork`'s `ConstructorPayload`, `writeDesign`, `readDesign`; `NetworkProtocol.VERSION` | The constructor's check becomes: a column shape has a column payload, a trickle-bed shape has a reactor payload, any other shape has neither. An unreadable entry is kept as saved, as today. The shell block entity keeps the payload beside its shape (W2 reads it at registration). A new image `src/test/resources/compat/simulator/designs-reactor.snbt` for `SentDesignTagsTest` |
| S1.7 | Tests' catalogues: `src/test/.../client/gui/flowsheet/FlowsheetCatalog` (`TRICKLE` becomes `modelled`); `SizingCoverage` (`sized(ReactorSizing.Size.class)`); `SizingCoverageTest.samples()`; `SimulatorColumnsTest.sheet()` | The coverage tests then demand the tile, the port rule, the size class and the door |

- **Ruled out.** A table and cycles in the simulator (it solves the steady state directly; the table exists for the world's unit). Carrying the catalysts inside the shape (a shape is geometry; the expected catalysts are a payload, as a column's design is).
- **Pitfalls.** A recycle on the sheet solves the unit once per pass: three flashes a zone each time; the counters of K3.11 are read in a test on the sample sheet. `Params` keeps and writes back unknown keys, so a mistyped key is silent: the unit reads every key through `Params.number`, `rows` and `text` without a fallback where a value is required. The payload change is a wire change: one protocol number, with its FORMATS row.
- **Tests.** New `science/flowsheet/TrickleBedUnitTest` (a diesel case meets K3's anchor through the sheet; a unit with no hydrogen wired is refused naming the port; an aged catalyst lowers the conversion); `science/flowsheet/sizing/ReactorSizingTest` (Auto meets every MUST with the spare; each row trips at its bound); `SentDesignTagsTest` and `EquipmentNetworkCodecTest` (a reactor payload round trip; a reactor payload on a drum's shape refused); the sheet file corpus; the four coverage tests.
- **Done.** A sheet with a furnace, a trickle bed and a separator solves and sizes; Send to block lands a reactor design on a constructor in a test; the picked classes pass.

### 7.2 Package S2: the reactor designer

- **Open input.** The owner's pick on the option sheets. Nothing of the screen is built before it.
- **Thread.** The sheets' content: main thread. The prototype code and then the screen: sub-thread, Opus, medium. Lane: client.
- **Read first.** The `gui-creation` skill and its `references/recipes.md` and `fit-and-scale.md`.

| Step | Files, classes | Content |
|---|---|---|
| S2.1 | `tools/heat-gui-renders/GuiPrototypes.java` | Option sheets at 464 by 254, both themes, of plan 9.2: (A) the elevation on the glass at the left with the door's pages at the right; (B) the elevation as a narrow strip with the profiles beside it; each with the pages Reactor, Catalyst, Profiles, Run length, Equipment. Sent to the owner |
| S2.2 | New `client/gui/flowsheet/TrickleBedDoor` with `design(Rows, SheetContext, String)` in the form of `DesalterDoor`; the `UnitDoors.door` case | Groups under plates: Vessel (diameter, pressure), Zones (a `Setting` row a zone: height; a `Choice` for its catalyst), Distributors (mode selector, set, capacity), Thermowells. Edits write SI values into `Params` through `Door.Actions` |
| S2.3 | New `client/gui/flowsheet/ReactorGlass implements Door.Glass`, drawing through a Minecraft-free `ReactorElevation` (hit tests for a zone or a point), inside `Canvas.batch` | The vessel to scale: zones coloured by catalyst, distributors, thermowell points; beside it the chosen profile against height (temperature, sulfur, nitrogen, conversion, hydrogen partial pressure, pressure) from the unit's last solve |
| S2.4 | The Run length page | `CatalystLife`'s list on the unit's feed: the temperature needed against process hours and what ends the run. Computed with the sheet's solve, never on a press |

- **Tests.** `SimulatorColumnsTest` (the door at every width from 300 to 790), `DoorUnitsTest`, a new `TrickleBedDoorTest` (what an editor and a reader see; every text has its English line), `KitLayoutTest`; renders of the shipped code in both themes.
- **Done.** The gates pass; the renders are sent to the owner; no dev-client check unless the owner asks.
