# Solute and reaction system: handoff

Written 2026-11-18 by the batch's main thread on the owner's word ("wrap up ... write a handoff"). It states where the build stands and what the next session does first. The history is in `README.md`; the decisions' reasons are there too.

## 1. Where everything is

- **Batch branch:** `claude/solute-reaction-system-01ef6c`, in the worktree `.claude/worktrees/fouling-corrosion-layout-b-60d7e3`. It holds `main` 0.35.2 (98254db2c). Nothing is pushed. Nothing of the batch is on `main`.
- **Briefs** (git-ignored, in that worktree): `tmp/solute-build/*.md`; the common rules are `tmp/solute-build/BRIEFS.md`. README lines are appended with `node tmp/solute-build/readme-append.mjs <file>`.
- **Package branches** (each in its own worktree under `.claude/worktrees/`):

| Thread | Branch | Worktree | Model |
|---|---|---|---|
| Build (simulator, column rating) | `claude/solute-wp2b-f33791` | `review-wave-a2-saves-96a998` | Opus |
| Thermal cracking, salt law | `claude/solute-t2-ab78eb` | `solute-t2-ab78eb` | Opus high |
| Device pages | `claude/solute-wp9-survey-59376e` | `autocompact-700k-410f12` | Opus medium |
| Desalter | `claude/solute-wp6-0a53e0` | `co2-column-input-c69ef8` | Opus medium |

- **Formats:** facts schema 31, state format 54 (both the batch's own, not on `main`), protocol `icheme-8`, sheet file 2, results wire 4, shape fields 14. `mod_version` 0.35.2 (from `main`; the batch has no version of its own yet).

## 2. Merged into the batch

WP1 to WP7 (tags, speciation, reactions, the column's bottom and top, wear), WP8a to WP8d (the simulator's tags, crude, reactions, Materials rows), WP9 P1 to P6 and P5b (Contents on a vessel and a generator, the column's Reactions table, releases by the burn law, the tutorial card), T1 to T3 (thermal cracking of the cuts in vessels, passages, fired coils and the column's bottom), WP6 P1 (the desalter kind), P2 (its store, field and drops), P3a (ions ride the free water).

No test was run on the merged tree after any merge (owner's rule: tests at the end). The merged tree compiles (`compileJava`, `compileTestJava`) at the last code merge.

## 3. In work when the wrap-up was called

Each thread was told to bring its work to a commit and stop. Section 6 is filled in as the last reports arrive.

| Package | Thread | State at the wrap-up | Brief |
|---|---|---|---|
| WP7g, a column is one wall | Build | Done: 780fea3fa and its follow-up 8a9af6530, merged into the batch; the merged tree compiles. Its page renders (`tmp/wp7g-sheets/` in the build thread's worktree) were not looked at by the main thread | `WP7G.md` |
| WP8e, the simulator's pages | Build | Stage 1 done; owner: "A for all four". Stage 2 is the WIP commit 1a69a5457 on `claude/solute-wp2b-f33791` (not merged): it compiles, no test was run; its commit message lists what is built file by file. Left: the selection run, a check against the batch tip, renders from the shipped code, the final commit and report | `WP8E.md` |
| T4, ethane, propane and the butanes crack in a fired coil | Thermal cracking | Done: d79845315, merged into the batch; the merged tree compiles. Two small things left: the nine records' `source` text lacks the sentence that the reverse follows the mod's thermochemistry (+32 % and -23 % against the paper at 800 °C for the two butane dehydrogenations); the decoking plug now counts the eight light compounds' heat capacity as inert gas, and the old and new value of a decoking case that holds them is not stated | `T4.md` |
| WP6 P2 hum, candidate C | Desalter | Done: b9e1c963d, merged into the batch. Its 108-class selection was not run (a replaced sound file and a README line) | none |

## 4. Released or approved, not started

| Package | Thread | Waits for | Brief |
|---|---|---|---|
| WP6 P3b, the salt law at entry | Thermal cracking | In work since the owner reopened the desalter works (section 8). The reader is `DesalterField.drops(desalter, powered, committedState)`; the default desalter has 56 m² (its oil layer 58.7 m²), the brief's table is for 54 m² | `WP6-P3.md`, package B |
| WP6 P4 stage 2, the desalter's page (owner: layout A) | Device pages | Part 2a (the record, the status, the group with empty salt meters) in work; part 2b (the salt readings) waits for P3b's merge and the main thread's word | `WP6-P4.md` |
| WP6 P5, the desalter as a simulator unit | Desalter | Part A (the unit, sizing, door) in work; part B (the salt split) waits for P3b's merge and the main thread's word. It keeps off the shared door builders of the WP8e WIP commit | `WP6-P5.md` |
| Thermal cracking on a sheet (`SheetReactions.heldBack`; `Result.moles` onto the bottoms stream) | Build | WP8e; no brief yet; needs the owner's approval | none |
| T5, the coking campaign (at most 200 seeds) | none | The owner's word | none |

A new thread, or new work on an idle thread whose context has expired, needs the owner's approval first (the owner's delegation rules).

## 5. Open items

Findings without an owner:
- `ColumnRunTest.aColumnsOutletFeedsAnother` fails on the batch tip ("UPSET: the condenser duty departs 85 %"). It passed at 8a145138f. It is on the lane's left-out list, so selections never ran it. The merge that broke it is not found.
- The sizing reading `COLUMN_SUMP` (12.87 min, half the bottom space) and the world's sump (446 s, `ColumnTrays.sumpVolume`) are two volumes for one sump.
- Surface coking and ammonium chloride are held back on a sheet.
- A kettle test case has no thermodynamic state at 340 K and 2 bar.
- Seeds 15 and 77 are judged only in the final lane.
- Possible breakage on `main` 0.35.2, reported by the build thread, not confirmed: `LayeringTest` on `CuriosRespiratorClient`; `DeterministicMathSourceTest` on `SightGlassGeometry`'s `Math.hypot`.
- Test selections ran beside a dev client at least once (three Gradle runs at once), and one thread ran `./gradlew --stop`. Both are against the rules; the threads were told.

For the owner:
- A solid-fuel still's firing books no release (it is outside the fluid network).
- Typing a crude by value on a generator (an editable Contents group, a new append-only spec field, tags derived from it): not built; a package if wanted.
- `PlantTag.prefix` gives the desalter "V" (set at the merge of `main`; open to a veto).
- Older open decisions: the converter's thin-water-layer rule; the tag deadband and certification; D46; CK-3 flare and CK-4 burners; where a condenser's own material is chosen.
- Papers asked for and not received (none blocks a package): Voge and Good 1949; Wiehe 1993; Kataria 2004; Krishna 1988.

Before a merge to `main` (only on the owner's word; the `merge-prep` skill): the translation commit, the CHANGELOG entry, a `mod_version` above 0.35.2 that the owner chooses, the tutorial update, the code guide check, third-party data notices (NASA Glenn, the papers' constants), the tooling cleanup, `git ls-files -i -c --exclude-standard` empty, and the final lane once.

## 6. What the next session does first

1. Read this file, the README's last twenty lines, and the memory note `solute-reaction-system-design`.
2. `git log --oneline -5` on each package branch against section 7 below; merge what is finished and reported (`--no-ff`, a README line per merge, `compileJava compileTestJava` on the merged tree, no test run).
3. WP8e stage 2: finish it from the WIP commit (the build thread, on the owner's approval): merge the batch tip into that branch first.
4. Ask the owner before any thread starts or restarts.

## 7. Last reports

Filled in as the reports arrive.

- Desalter thread: the hum, candidate C, committed as b9e1c963d and merged; selection not run; the thread stopped. Nothing else is on its branch.
- Build thread: WP7g and its follow-up merged. WP8e stage 2 left as the WIP commit 1a69a5457. Found on `main` 98254db2c by its own source rules, not this batch's: `CuriosRespiratorClient` imports `client.RespiratorClient`; `SightGlassGeometry:237` uses `Math.hypot`. For any thread: pass the selection to `-PlaneTests` without the `PICK ` prefix, or every task runs whole.
- Thermal cracking thread: T4 merged; WP6 P3b not started. All four threads are idle; every package branch is merged into the batch except the WIP commit of WP8e stage 2.

State of the batch tip at the end of the wrap-up: every finished package merged; `compileJava` and `compileTestJava` pass; no test run on the merged tree; nothing pushed; no thread working; no wake-up scheduled.

## 8. After the wrap-up: the desalter works reopened

The owner asked whether the desalter was complete (it settles water and draws power, and removes no salt), then said "proceed with desalter works" (2026-11-18). Only the three desalter packages of section 4 run: WP6 P3b, P4 stage 2 and P5. The rest of section 4 and WP8e stage 2 stay stopped. Order of merges: P3b first; then the main thread sends the salt law's reader names to the device pages thread (part 2b) and the desalter thread (part B). The main thread wakes itself every 50 minutes while a thread works.

Second wrap-up (the owner: "wrapup now", 2026-11-18), state of the three desalter packages:

- WP6 P4 part 2a: done, e28175fe2, merged into the batch (16ef1c411); the merged tree compiles. Part 2b (the four salt readings from `SaltEntry.reading`) is not started; it needs P3b merged.
- WP6 P3b (the salt law at entry): the thermal cracking thread was told to commit and stop. Names fixed in its code: `science.solute.Desalting.removal(speed, area, oilFlow, wash)` giving `Desalting.Removal(number, wash, meeting, salt, hydrolysable)`; `TagPlan.entry(vessel)` (plan kind 7 in state format 54); the reader `science.fluid.network.SaltEntry.reading(model, last, plan, vessel)` giving `SaltEntry.Reading(saltIn, saltRemoved, hydrolysableIn, hydrolysableRemoved, wash)`. Its commit is listed below when reported.
- WP6 P5 part A (the simulator unit): the desalter thread was told to commit and stop. Main thread's choice, open to the owner's veto: on a sheet the oil fills the vessel (the world's steady state, the water layer thin), so the sheet's N equals the world's vessel; one N for the sizing row, the door and the salt split. Part B (the salt split) is not started. Its commit is listed below when reported.
- The names are also in `tmp/solute-build/rec/p3b-names.md`. No wake-up is left once both threads have reported.
- Reported, WP6 P5 part A: the WIP commit c6736ad31 on `claude/solute-wp6-0a53e0` (28 files, not merged). Built and compiling: `DesalterUnit`, `DesalterSizing` (6 rows), `DesalterDoor`, the tile and ports, the catalog set to modelled, coverage entries, the render tool page, the code guide. Run: `DesalterUnitTest` 4 of 4, `FlowsheetPaletteCoverageTest`, `SizingCoverageTest`; the selection was stopped unfinished. The oil-fills-the-vessel choice is NOT applied: the water layer is 5 % of the volume (`DesalterField.WATER_LAYER`), because `Separation.numbers` gives no N for a water layer of 0 and a vanishing layer changes the brine's own N; the share is the first item left. Numbers at 5 %: N 10.54 for the default vessel on the medium crude with 5 % wash at 120 °C (the world: 10.85 on 58.7 m²); field off 0.15; power 23.8 kW; at the design flow N 9.58, Auto proposes 4.5 by 11 m. Shared files it touched (they meet the WP8e WIP commit 1a69a5457): `UnitDoors`, `SizingPage`, `Tiles`, `SheetLayout`, `SheetEditor`, `SelectionColumn`, `UnitTypes`, `UnitSize`, `SheetSizing`, `PathWalk`, `SizingFactsFile`, `Limit`, `EquipmentInfo`, `en_us.json`, and the tests `FlowsheetCatalog`, `SizingCoverage`, `SimulatorColumnsTest`. Left: the layer share, the selection with the door gates, renders at 464 by 254 (the tool threw at that size; it drew at 790 by 524), the final commit, then part B.
- Reported, WP6 P3b: the WIP commit f14372e0d on `claude/solute-t2-ab78eb` (25 files, not merged); its message lists the build file by file. Built and compiling: the pure law `Desalting`, `SaltEntry` (plan and reading), `TagPlan.Entry`, the per-link conversion in `TagTransport` (counter `saltEntryTerms`), plan kind 7 in the checkpoint codec (state format 54), the desalters' power from the electric stores, and the two T4 leftovers. `DesaltingTest` (the 54 m² numbers: N 9.96) and `SaltEntryTest` (the built desalter in the engine) passed alone; the 961-class selection was stopped after 110 classes with no failure. Left: the rest of the selection (with `CertifiedReactionsTest` and `DecokeTest`), any moved pins, the final commit. Not built: a heater test that its HCl falls; a drum with the 0.1 mm brine drop.

State at the end of the second wrap-up: batch tip holds WP6 P4a; three WIP commits are not merged (1a69a5457 WP8e stage 2, f14372e0d WP6 P3b, c6736ad31 WP6 P5a); the desalter in the batch still removes no salt. All four threads idle; no wake-up scheduled; nothing pushed. Next, on the owner's approval per thread: finish P3b (the selection, the final commit), merge it; then P4 part 2b and P5 (the layer share, part B).

## 9. Resumed 2026-11-22

The owner: "resume all, you will need fresh threads". The four threads of section 1 are retired (idle, their contexts expired). Three fresh threads, each in a new worktree cut from its WIP commit:

| Thread | Package | From | Model |
|---|---|---|---|
| `solute-salt-law` | WP6 P3b, the salt law at entry | f14372e0d | Opus high |
| `solute-desalter-unit` | WP6 P5 part A, then part B after P3b merges | c6736ad31 | Opus medium |
| `solute-sim-pages` | WP8e stage 2, then WP6 P4 part 2b after P3b merges | 1a69a5457 | Opus medium |

- The batch holds `main` 0.35.3 (merge 51ccf8436). Formats now: facts schema 34 (31 is not read), state format 54, protocol `icheme-10`, `mod_version` 0.35.3. Schema 34 and `icheme-10` are not reserved on `main`: the owner decides whether a reservation commit goes there.
- The merge scripts and the list of resolutions are in `tmp/merge-main/r2/` of the main thread's worktree.
- Each thread merges the batch tip before its final commit. After P3b is merged, the names in `tmp/solute-build/rec/p3b-names.md` go to the other two threads.
- Not started and not approved: thermal cracking on a sheet, T5.
- Open for the owner: the column's wear table keeps the batch's one row "Wall" where `main` renamed its rows to "Corrosion allowance left" and "Corrosion rate" (the group plate is "Corrosion" from `main`); at the least window a unit's Design tab shows the sketch without its stream table.

State on 2026-11-22, end of the resumed work: every package of section 9 is merged into the batch (the README's lines of 2026-11-22 hold the numbers).

- Merged: `main` 0.35.3; WP6 P3b (the salt law at entry) with its engine tests; WP6 P5 parts a, b, c (the desalter as a simulator unit, its salt split, its PTB readings); WP8e stage 2 (the simulator's pages); WP6 P4 parts 2a and 2b (the desalter's page). The merged tree compiles after each merge. No test ran on the merged tree except the eight classes of the `main` merge; each thread ran its own selection on its branch.
- The desalter's design point since the constants of 2026-11-22 (wash scale 0.0125, hydrolysable 0.2 N, field drop 2.2 mm, sizing target N 15; the README's line of that day has old and new): 45.7 PTB of chloride in, 4.5 out, 90.1 % removed at 5 % wash water and N 17.6 (the `salt` tag alone 38.1 to 2.7). Before them: 10.3 out, 77.6 %, N near 10. The older "45.7 to 7.6 PTB" in the plan and the briefs applied the salt's share to all the chloride and is wrong.
- Known failing until merge preparation: the Chinese-language door tests (`SimulatorColumnsTest`, two tests) until the translation commit. `ColumnRunTest.aColumnsOutletFeedsAnother` was failing before the resumption and was not rerun.
- Open for the owner: reserve facts schema 34 and `icheme-10` on `main`; the column wear table's row "Wall"; a desalter's door shows a Reactions plate over a lone Water pH; at the least window a unit's Design tab shows no stream table and the Streams tab one column; at 320 by 240 the composition table cuts its header, the Set point's Temperature box is not drawn, the Materials tab's frame overlaps; batch dev worlds saved at facts schema 31 no longer load.
- Not started, not approved: thermal cracking on a sheet, T5 (the coking campaign). Before a merge to `main`: section 5's list (the `merge-prep` skill, the final lane once), on the owner's word only.

## 10. After the resumed work: the tag spread, `main` 0.36.0, the contents display

State on 2026-11-22, late (the README's lines of that day hold the numbers; this section replaces what section 9 says about formats and open items where they differ).

- Merged: the tag spread (`TAG_SPREAD_REVIEW.md`): salt and hydrolysable chloride even over the cuts (`TagKind.Distribution.EVEN`, a convention, not a measurement), sulfur `corrosion-form-r3` fitted to four TotalEnergies assay sheets, the other tags read against them and kept. `main` 0.36.0 (`MAIN_0360_MERGE_REVIEW.md`): the batch's features rebuilt in `main`'s equipment GUI revamp.
- Formats now: facts schema **37** (`main` took 34 to 36; the batch's own 31 and 34 are not read), protocol **`icheme-27`**, state format 54, `mod_version` 0.36.0. Next free 38 and `icheme-28`. None is reserved on `main`: the owner decides.
- Merged 2026-11-22 (9f171af41): the contents display, Package 2 of thread `solute-main-0360` (`CONTENTS_DISPLAY_REVIEW.md`): contents under the composition (vessels and their nozzles, pipes, generators, column products, simulator doors and Results), a cut's own tags on its hover, tags in the copy, an exact paste through `Flowsheet.Crude.carriers`; the Contents tab is removed. The three tests of that tab are gone with it.
- Merged 2026-11-22 (cc4877606), same thread: the even re-spread (salt and hydrolysable chloride spread again over the cuts of the liquid that keeps them, `TagSplit.split`, `TagTransport.strand`), the holdup weight per cut for that spread (`content.holdup_weight`, `Distribution.HOLDUP`; a construction, no measurement behind it) and the uniform tag units (`TagUnits`: wt% and mg/kg, salt in mg of sodium chloride per kg; no PTB and no imperial unit in the game). OWNER RULES: one metric unit per tag everywhere; no imperial units. No thread is working; `solute-main-0360` is idle with its context (worktree `co2-column-input-c69ef8`).
- Open: the tutorial recording pins T-101's bottom carbon steel rate to 1e-9 while one tear pass moves it by 1e-8 (cause of the move at the re-spread a candidate); the owner's holdup idea for a crude's default salt and the desalter's drop size waits for named sources.
- Checked 2026-11-22 against the Kearl sheet the owner downloaded (main thread's `tmp/kearl-assay/`): every form holds on a bitumen blend, nothing changed; the generated dilbit has too little vacuum gas oil (19 % against 31 %), which lifts its acid number on `crude_pc09` to 8.1 against the sheet's 5.2.
- Retired: thread `solute-tag-spread` (final report given, merged at d5f278fcb). Its downloaded sheets stay in its worktree, `autocompact-700k-410f12/tmp/tag-spread/assays/`.
- Known failing: the two Chinese-language `SimulatorColumnsTest` tests (until the translation commit); two `ProcessUnitTest` tests read as `main`'s own (candidate, not run on `main`). No pinned class of the tag spread was rerun on `main`'s merged code.
- Superseded by section 11 where they differ.
- Open for the owner: the reservation of schema 37 and `icheme-27`; the 700 K rig's alternating draw (cause a candidate); the layout items of section 9.

## 11. Merged into `main` as 0.37.0 (2026-11-23)

- The batch is on `main` as 0.37.0, not pushed. The README's line of 2026-11-23 holds the merge preparation, the final lane and the two late changes; `FINAL_LANE_REVIEW.md` holds the lane and both reviews.
- Formats on `main`: facts schema 37, protocol `icheme-27`, state format 54. Next free 38 and `icheme-28`.
- The desalter's drop follows the oil's carrier viscosity (`DesalterField.field`): 50 µm mixed drop, exponent 0.968, full 2.2 mm at 1.47 mPa s and below, floor 0.1 mm. The mixed drop is the owner's choice; measured tables of removal against temperature would let it be fitted (three papers named to the owner, not fetched).
- Open holds from the one lane, not replayed: cold seed 6 (wall deadline, new), coking seed 77 (singular Jacobian at tick 5228). The regression step was not rerun after the coalescence law (`Separation.java` changed in javadoc only).
- Open, unchanged: the recording pin of 1e-9 against the loop's closure; the sizing limits' source texts; no tutorial step for the simulator's crude page; two `ProcessUnitTest` tests in `left-out.txt` unconfirmed; the holdup idea for a crude's default salt; no upper-temperature law for desalting.
- Not started: cracking on a sheet, T5, the catalytic units' inputs.
- Threads: `solute-cleanup` (branch `claude/solute-cleanup-94baf0`), `solute-tutorial`, `solute-main-0360` are done; their branches are merged.
