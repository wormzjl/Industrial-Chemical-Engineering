# Steam generation: build review

The build of `STEAM_GENERATION_PLAN.md`, one section per work package. Labels as the plan's: [code] read in the code,
[calc] computed, [measured] from a test run, [premise] a premise read first by the package.

## WP1 Water tags and sources (2026-12-08, sub-thread `steam-wp1`, branch `claude/steam-wp1-a05581`)

Start commit `9c29340bb` (the batch branch: main 0.40.4 and the plan). Commits, in order:

| Commit | What |
|---|---|
| `a7567d646` | records `hardness` and `dissolved_salts`; `minecraft:water`'s `to_icheme.contents` (110 / 110 mg/kg, revision 2) and its parser; converters, the liquid hopper and the water intake stating them; the counter measurement |
| `cfa4ae73d` | the free water's hardness, dissolved salts, total dissolved solids and conductivity readings (`TagUnits`, `StockContents`, `FluidView.Contents`, the column streams' contents on the assembly wire, `ContentsTable`, the sheet's results, `en_us.json`) |
| `cca45489c` | section 3.1a's closed bicarbonate pH law in `Speciation.acidSidePh`; the hardness on the caustic's route (`StockContents`, `CorrosionStandard.digest`, `StockDigest`, `Integrity.digest`, `ColumnParts` products) |
| `7806491ad` | state format 57: an island's state names its tags (the owner's decision, below); `FORMATS.md`'s state rows |
| `2340c4166` | the four hold-gate captures written again at format 57 on the 33-tag axis |
| `d8957492b` | my own test assertions corrected after the first runs (below) |
| `626ba3147` | `LightCrackingEngineTest`'s moved route, `FORMATS.md`'s format-57 detail row (the intake balance, printed there, is asserted again in the next commit) |
| `b5f52db80` | the codec's writer refuses a tag set off the listed axis; `WaterIntakeOutfallTest`'s window ends at the last booked result, its exact balance restored |
| `07dc88ed3` | the intake test's tag balance through the steady replay (below) |
| (this document) | this section and the README history line |

### What was built

- **Records:** carrier `water`, class `dissolved`, stranded `water`, distribution `profile`, maximum 0.05 kg/kg, no
  `ion` (so `Speciation.solve`, the column's sour-water pH, does not see them); `hardness` as CaCO3 (0.10009 kg/mol),
  `dissolved_salts` as NaCl (0.05844 kg/mol). They sort into the tag axis (now 33 tags).
- **The rule's contents:** `to_icheme.contents`, tag id to kg per kg of the stream's water. Absent reads none. An unknown
  tag or one the water does not carry (`UNKNOWN_TAG`), a value outside 0 to the tag's maximum, or contents on a rule
  without water (`CONTENTS`) are refused by name. `toJson` writes it only when stated, so the client's copy reads back
  equal.
- **Sources:** a converter's fill (and a liquid hopper's) states the rule's contents on its `PortPlan` (the same
  rule as `FluidDeviceSpec.stated`); a rule without contents keeps null tags, as before. A placed water intake states
  the `minecraft:water` rule's contents in its spec (`Placement.waterIntake` with contents, read from
  `ConversionRuntime.active()`); the old signature, and `FluidDeviceSpec.water()`, stay pure.
- **Readings:** hardness, dissolved salts, TDS (hardness + dissolved salts + 1.648 × the water's `salt` and
  `hydrolysable_chloride` chlorine, the salt row) and conductivity (TDS / 0.7, µS/cm) per kg of free water, in the
  Free water group after the salt, each shown only above 0; the pH stays last.
- **pH law:** `acidSidePh(acid, base, caustic, alkalinity, water, Kw, T)`: today's netting, then
  `h + A + s − Kw/h − A (K1 h + 2 K1 K2)/(h² + K1 h + K1 K2) = 0` by bisection (−2 to 15, 80 halvings); K1, K2 from
  PHREEQC's analytic expressions beside the law; 2 eq per mole of hardness. Zero (or NaN, or negative) alkalinity calls
  today's closed form: bit for bit, tested at 25, 80 and 180 °C. A hard water without its temperature reads no pH.
- **The wall:** the 12-argument `CorrosionStandard.digest` takes the hardness (mol); the 11-argument form passes 0.
  `StockDigest.Indices` and `Integrity`'s contents find the tag; `ColumnPartsInput.Tags` reads it from a product's tags
  and `ColumnParts` sums it over a part's products. `ColumnOperation` (a hot file) is unchanged.
- **Wire:** the conversion rules sync payload (`FluidNetwork.ConversionRulesSync`) gains `to_icheme.contents`. It needs
  the batch's protocol number at the reservation (the owner: wait; `icheme-41` not reserved, `NetworkProtocol` not
  changed). The readings are display only (JSON live data and the assembly wire, appended): no number.

### Measured counters (plan 8a, first step) [measured]

On `CoolingTowerRuntimeTest`'s pumped loop (makeup generator into an induced-draught tower), ticks 400 to 2400, 21
committed intervals of the tower's island (`theTagPassCountersOnPureAndHardMakeup`):

| Makeup | tagPasses | tagFactorizations | tagSolves | Per interval |
|---|---|---|---|---|
| pure | 0 | 0 | 0 | 0 / 0 / 0 |
| 110 / 110 mg/kg | 20 | 20 | 40 | 0.95 / 0.95 / 1.90 |

The plan's expectation, 0, 0, 0 and 1, 1, 2, holds; one of the 21 intervals took no tag pass (not traced). The record's counters (acid meeting hard water) are not measured: the record is not built.

### Premises read

| Premise | Read |
|---|---|
| Facts store tags by id, so new records shift no saved fact | true: `FluidFacts.tagIds` / `byId` [code] |
| The checkpoint state's tags | positional at format 56 (a count, no ids): a saved state on 31 tags was refused on 33 and turned `HeldIslandCapturesTest` red. Now by name, format 57: below |
| `PortPlan.tags`, a generator's tags from its plan | true: `PassiveStepSolver` rescales them to the generator's moles [code] |
| The intake's spec has a `contents` field | true (D-o, facts schema 37); its `equals` ignores contents [code] |
| A column's products carry hardness | routed: the products' tags come from the column's tag split, so a hardness the feed water carries reaches the parts' digest; 0 where none does. Not run on a column |
| The desalter test worlds take intake or converter water | false: no unit test or GameTest desalter world places an intake or a converter; their wash water is a stated generator. No reference moves there |
| `TagTransportTest`'s two P2 cases | not written: they test existing behaviour (a basin's `ATMOSPHERE` loss, a steam-only junction) and were not needed by WP1's code; left for WP2/WP7, which read them |

### State format 57: tags by name (the owner's decision, 2026-12-08)

The owner overrode the first plan (the captures rewritten on the positional 33-tag axis): "should by name", "no back
compat". Built in `7806491ad`:

- `FluidCheckpointCodec`: after an island's `wet` flag its state lists the island model's tag ids (a count, then each
  id as a string reference). Every tag set in it, a node's tags and an interval's tag bookings, writes its rows that
  hold any amount: a count, then per row its index on that list and its sparse amounts. A reader maps the list by id
  onto its model's axis: a tag the list lacks reads 0; an id the model lacks refuses the state, and the island is
  rebuilt from its facts. A tag record added no longer drops any state; one removed drops the states that list it.
- `VERSION` 56 → 57, no reader for 56: every saved state is refused whole once and rebuilt from facts. This is the
  batch's state format 57 (plan 3.10); WP3's boiler state joins the same number. The reservation commit on main waits
  on the owner; main is not touched. `FORMATS.md`: the state row names 57, the format-56 row hands 58 to the next batch.
- `FluidCheckpointCodecTest`: the test of the count refusal became
  `aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSendsTheLoadToTheFacts` (a tag added: EXACT, salt by id bit
  for bit, the new tag 0; `hardness` removed: FACTS with the reason, salt rebuilt from facts). `CheckpointImages`
  passes the tag ids it now needs.
- **The captures** (`2340c4166`): the one-off tool `tmp/held-recapture/HeldRecaptureScratchTest.java` with
  `tmp/held-recapture/HeldCodec56.java` (a private copy of the format-56 codec at `cca45489c`, its unit writers removed;
  never under `src`). It reads each capture with the copy on the bundled catalog less `hardness` and `dissolved_salts`
  (31 tags, time factor 4), widens every tag set by id to the 33-tag axis (the two new rows 0), writes it with this
  build's store to `tmp/held-recapture/out/<name>/` (packs gzipped) and reloads it as the gate does. Command: copy both
  files into `src/test/java/com/wormzjl/icheme/runtime/fluid/`, run
  `./gradlew test --tests com.wormzjl.icheme.runtime.fluid.HeldRecaptureScratchTest --max-workers=4`, read the
  `RECAPTURE` lines in `build/test-results/test/`, copy `out/<name>/` over `src/test/resources/fluid/held/<name>/`,
  remove both copies. Result [measured]: all four reload `EXACT` (owner-1801 2 islands, 4 tag sets widened; run1-1808
  2, 8; report-2056 1, 18; run1-1808-stopped 1, 0). A later tag record needs no recapture: the captures name their tags.
- **Facts corpus images** (`compat/fluid/schema-37*`) hold a format-56 state, now refused, so they load from facts.
  Their test (`everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals`, a left-out method, run by name in run 6) forces
  the facts route and passes. Not written again (the facts corpus is frozen): left to the parent, who asked that any
  state corpus image hold the same state at 57.
- **Writer guard:** a tag set whose row count is not the listed axis is refused at the write (`tags(Writer, TagSet, int)`).
  The rows are named by `FluidFacts.tagIds(packageModel)`, `packageModel` being `models.apply(entry.key())`, the model
  the reader maps by: the same axis.
- **CHANGELOG note:** state format 57: an island's state names its tags. Every existing world's island state is refused
  once on first load and rebuilt from facts, as the saves rule says; facts are unaffected.

### Moved references

One existing test's reference moved, by the owner's format decision: `LightCrackingEngineTest.aSaveWrittenBeforeTheAccountsLoads`
(a save on the axis before the eight account tags) loaded FACTS (old: another tag count) and now loads EXACT (new: the
state names its tags; the accounts read 0, the tank's salt by id); bound: the route only, the salt check unchanged.
`FluidCheckpointCodecTest`'s count refusal became the by-name test (above). Otherwise no unit test world takes intake or converter water with acid (unit-test intakes
use the pure signature, converter tests the fixture rules). `HeldIslandCapturesTest`'s captures are a load, not a
value: written again at format 57, above. GameTests (`converter-liquid`, `water-intake`, `water-intake-unloaded`, `waste-outfall`) now place
hard intake water through `placeWaterIntake`; they assert water amounts only. Not run here (the lane's step).

### Tests [measured]

Every run ran `affected.mjs select`'s `PICK` lines (prefix stripped), `--max-workers=4`, the second lane.

| Run | Since | Picks | Result |
|---|---|---|---|
| run 2 | `9c29340bb` | test 990, holdGates 65, columnGates 139, equipmentGates 42 lines | holdGates 103 tests, 3 failed (`HeldIslandCapturesTest`, the 31 → 33 axis: the owner's decision followed); columnGates 84 classes and equipmentGates 24 green; test 4741, 4 failed: `LanguageFilesTest` (expected before the translation commit, left out after), and my three new tests' expectations (fixed in `d8957492b`). Its test results were overwritten by a diagnostic run; run 3 repeats them |
| run 3 | `9c29340bb` | test 989 lines (`LanguageFilesTest` and `UnitTextTest` out) | 4739 tests, 1 failed (my intake balance, below), 1 skipped. Gradle Test Executor 8 ran out of heap in `Mesh.polygon` (equipment meshes, no WP1 code): 18 classes did not run, taken into run 4 |
| run 4 | `cca45489c` (+ run 3's 18) | test 437 + 13, holdGates 14, equipmentGates 2 lines | test 2071 tests, 3 failed: `FormatsTableTest` (the format-56 detail row; fixed in the docs), `LightCrackingEngineTest.aSaveWrittenBeforeTheAccountsLoads` (moved: below), my intake balance; holdGates 53 tests green, `HeldIslandCapturesTest` 4/4 on the format-57 captures; equipmentGates `EquipmentShapeCompatTest` 27/27 |
| run 5 | `d8957492b` | test 33 lines | 19 classes, 118 tests, all green (`LightCrackingEngineTest`, `WaterIntakeOutfallTest`, `FluidFactsCompatTest` and the classes that load them) |
| run 6 | `626ba3147` (+ `FormatsTableTest`'s pick since `cca45489c`, + the left-out corpus method by name) | test 15 lines | 9 classes, 33 tests, all green: `FormatsTableTest` 1/1 (the format-57 row), `FluidFactsCompatTest.everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals` 1/1, `WaterIntakeOutfallTest` with the window measurement (below) |
| run 7 | the same list, after the intake's exact balance was restored | test 15 lines | all green, `WaterIntakeOutfallTest` 6/6 (the list was run whole again: a repeat of 8 unchanged classes) |
| run 8 | `626ba3147` (the codec's writer guard) | test 222, holdGates 3, equipmentGates 1 classes | all green: test 222 classes, 1543 tests; holdGates 53 tests (`HeldIslandCapturesTest` 4/4); equipmentGates `EquipmentShapeCompatTest` 27/27 |
| run 9 | `b5f52db80` (the intake test's window through the replay) | test 13 lines | 7 classes, 31 tests, all green; `WaterIntakeOutfallTest` 6/6 with the closure through the replay |
| run 10 | after the batch merge (`795d9bec4`), the reservoir drawing's pool fill | `select --since 795d9bec4`: test 20 classes, no FULL | 20 classes, 92 tests green |
| run 11 | the kettle's heat record and names (option a) | `select --since b521613be`: test 55 lines, no FULL | 293 tests, 1 failed: `SizingPageTest.theDoorFitsInEveryViewForEveryItemInChinese`, WP9's new key `gui.icheme.flowsheet.sizing.water_hardness` has no zh_cn line (the translation commit's; not WP8's code) |
| run 12 | after WP4 (`9e066b0b7`), the heaters' supply | `select --since 9e066b0b7`: 729 lines, no FULL (test 658 with 203 exclusions, holdGates 28, equipmentGates 41) | 3153 tests, 3 failed, all Chinese gates on other packages' new flowsheet keys (the translation commit's): `SizingPageTest` (`sizing.water_hardness`, WP9), `SimulatorColumnsTest` twice (`door.*`, `tile.shell_boiler`, WP9 and WP4); holdGates and equipmentGates green |

**GameTests [measured]** (after `b5f52db80`, one run, `runFluidGameTestServer -PfluidGameTestRunId=wp1-gt
-PfluidGameTestBatches=...`, `--max-workers=4`, the second lane beside one other worktree's Gradle). `select` marks the
step due by path (the codec changed), which names no batch; the batches run are the ones that save or reload the fluid
checkpoint and the ones WP1's water sources reach: `fluid-persistence-certified`, `fluid-world-unloaded`,
`fluid-property-reload`, `material-resource-reload`, `fluid-presentation-load`, `assembly-reload`, `column-dcs-unloaded`,
`still-unloaded-fuel`, `exchanger-unloaded-edit`, `chunk-load-pipe-joint`, `water-intake`, `water-intake-unloaded`,
`waste-outfall`, `converter-liquid`, `converter-gas`, `liquid-hopper`: 16 batches, one test each, all passed ("All 16
required tests passed"). No stamp written: the lane's whole GameTest step stays due. Not run here: the other GameTest
batches, `slowGates`, `check`.

**The steady replay's tags: no defect; the window [measured].** On the intake-to-outfall line (`WaterIntakeOutfallTest`,
hard water, 625.4 kg of water through) each tag entered 1.2393e-3 kg (1.1e-4 × the water, as stated) and left 5.648e-4
kg by the last solved interval, which ends with the line holding 6.745e-4 kg more, exactly its bookings. The island
then went `STEADY: replaying 0.9970 kg/s` and its replayed state held 1.339e-4 kg more. By design (solute batch, D-h and
D-j; `IslandCertificate`'s class doc) tags move under a certificate, and a replayed span books them as the difference of
two spans (`IslandCertificate.replay`, `span`, `difference`) through `coupling.booked` to the ports. The test now records
every span the coupling books (a port recorder beside the world's own): island 7's spans from tick 21 to 347, the replay
247 to 347 among them, book 8.0841e-4 kg of each tag and the line holds 8.0841e-4 kg more; asserted to 1e-9. The first
reading's window stopped at the last solved result.

### Left out

- The record `hardness_in_water` and its tests (awaiting the owner), so "hydrogen chloride meeting it at a vessel
  leaves as salt" of WP1's Done is not built.
- Q7, WP2 to WP12, `FluidWorldAuthority` (not needed).
- `MaterialCatalogTest` in the plan's test list is `MaterialSoluteTest` in the code (the solute records' class).

## WP2 Fouling by hardness (2026-12-08, sub-thread `steam-wp2`, branch `claude/funny-stonebraker-57cbaa`)

Start commit `75eb693e0` (`select --since`); the branch was fast-forwarded to the batch tip `47c2ee7be`. Commits, in order:

| Commit | What |
|---|---|
| `79e168f2e` | `FoulingLaw.asymptote(digest, solidShare, hardness, boilsDry, keyTemperature)` (the two-argument form removed), `INTAKE_HARDNESS` 1.1e-4 kg/kg; `StockDigest.hardness` |
| `7888f7b95` | `Integrity.evaluate` only, with three new private helpers: `hardness`, `boilsDry`, `keyTemperature` |
| `bcd3c2d97` | `SheetMetallurgy.designFouling` and a new `hardness(stream, model)` |
| `f787fc071` | tests |
| (this document) | this section, the README line, the code guide's two fouling sentences (`integrity.md`, `simulator-sizing.md`) |

### What was built

- **The law** (plan 3.7): water rows `min(CAP, 0.5 (base × hardness / 110 mg/kg + solids))`. The row is picked by the
  key temperature passed in. A side that boils dry: `CAP min(1, hardness / 110 mg/kg)`. An oil side keeps the oil's rule,
  so an oil digest wins over `boilsDry`.
- **The hardness read** (`StockDigest.hardness`, shared by the walls and the sheet): the tag `hardness` in kg, scaled
  by the state's moles over the holdup's (a junction's relaxation state, as the digest's pH read does), over the kg of
  water in the state's aqueous liquid. That is the free water the digest's `wet` and its pH read. Not `TagModel.perKg`,
  which divides by the water in every phase and reads low on a boiling node. It returns 0 with no tags, no tag, no free
  water or a non-finite ratio. The tag's default profile on water is 0 (asserted in `TagTransportTest`), so "a stock with
  no tags holds none" agrees with "a null stock is at its defaults".
- **`Integrity.evaluate`:** the hardness is read at `cold` (else `node`). The key is `HeatSide.hottestWall()` (it
  already existed) where `pipe.heat()` is a `HeatSide` with `coupled()`, else the hotter end's digest temperature.
  `boilsDry` holds where the colder end's digest is wet, the hotter end's is not, both ends differ, and the flow (over
  `IDLE_FLOW`) leaves the colder end.
- **The sheet:** the hardness of the arriving stream (the one that is not the hotter end), 110 mg/kg where it states no
  tags; the key is the hotter end's temperature; `boilsDry` false (below).

### Premises read

| Premise | Read | Result |
|---|---|---|
| S3: the water tags along a passage whose outlet carries no liquid | [code] `TagTransport`: an `ATMOSPHERE` removal books only the gas scope (line 445), so a dissolved tag stays; a junction whose free-water scope held and moved nothing (`S_i = 0`) passes its amount with its total flow. [measured] the two P2 cases below | true |
| S5: `Integrity.evaluate` reaches the side's law in the committed graph | [code] `PassiveStepSolver.plan` and `couple` write the solved side into the pipe (`pipe.withHeat(planned)`); `PassiveIntervalSolver` steps from that `accepted` graph; `TagTransport.apply` rebuilds the result on `graph.pipes()`. `IntegrityTest.theHottestSolvedWallPicksTheWaterRow` proves only `evaluate`'s read of a `HeatSide` on a hand-built result graph, not the solver's write | true [code] |

### A decision taken, open to veto (reported to the parent at once)

The plan's test for a side that boils dry ("colder end wet, hotter end not") also matches a **condensing** side: steam
in at the hotter end, condensate out at the colder end. By S3 a once-through coil's steam carries its feed's hardness,
so such a condenser would have moved from 0 to the cap. The plan lists no such move. Built **A**: digests plus flow
direction (the flow leaves the wet colder end). Option B, the digests alone, is the one-line removal of the flow test
in `Integrity.boilsDry`.

### Gaps left to the parent

- **The sheet has no side that boils dry:** the plan gives the sheet no `boilsDry`. A once-through boiling coil sized
  on a sheet designs on 0 while the world's wall goes to the cap. Not built: it would be an unlisted moved reference.
- **Sheets with tagged streams (a decision, options below):** [code] a sheet stream carries tags only downstream of a
  feed that states crude contents (`SheetTags.crude`, `FlowsheetSolver` line 472: a unit whose inlets state none gives
  outlets that state none). A water feed stating nothing stays at 110 mg/kg, as today. A water-only side whose water came
  with a crude (wash water after the desalter, brine, sour water) carries the crude's tags, whose hardness default is 0,
  so it now designs on 0 where it designed on 0.000175 or 0.00035: an unlisted moved reference. The world's wall on the
  same water also reads 0, so the sheet still sizes for what the wall grows to. Options: **A** (kept) the stream's own
  hardness; **B** 110 mg/kg wherever the stream's hardness reads 0 while the water came from a stated crude. B departs from
  the world. No picked sample moved (`SheetSizingTest`, `CrudeUnitSampleTest`, `SmallCrudeUnitTest` pass unchanged); the
  tagged branch of `SheetMetallurgy.hardness` is tested since the follow-up (below).
- **Junction basis scaling:** covered since the follow-up (below).
- **Equal end temperatures:** `Integrity.colder` then picks the second node, so its hardness is read. Today's rule for
  the digests; the tests tag both ends where the temperatures are equal.
- **Commits:** `79e168f2e` to `bcd3c2d97` compile only together (the brief's split: law, `Integrity`, sheet).

### Moved references

| Reference | Old | New | Bound |
|---|---|---|---|
| Water side on water without hardness (untagged stock, condensate) | 0.000175 / 0.00035 m²K/W | 0 | exact |
| Water side on intake water (110 mg/kg) | 0.000175 / 0.00035 | the same | exact (110/110 is 1.0 in IEEE) |
| Water side at 275 / 550 mg/kg (tower water at 2.5 / 5 cycles), cool row | 0.000175 | 0.0004375 / 0.000875 | 1e-15 |
| The same, warm row | 0.00035 | 0.000875 / 0.00175 | 1e-15 |
| A side that boils dry (S3), intake water | 0 | 0.002 (FOULED after 144 h at 500 h) | 1e-18 |
| A side that boils dry on condensate | 0 | 0 | exact |
| S5: 30 °C water on a 70 °C solved wall, intake water | 0.000175 | 0.00035 | 1e-15 |
| S5 downward (not in the plan's list): 60 °C water on a 40 °C solved wall | 0.00035 | 0.000175 | 1e-15 |
| `IntegrityTest.aFlowingHeatSideFoulsTowardItsAsymptote`, `aDepositStepQueuesOneRestateAfterItsFactsReachTheLedger`: their rigs now carry intake water (before: untagged water, which now lays nothing) | `step(0, 0.000175, 3600, 500)`; level 1 after 4 h at τ 10 h | the same | 1e-12, exact |

### Tests [measured]

- `select --since 75eb693e0` after `testClasses` and `compileFluidGameTestJava`: no FULL; 477 `test` and 17 `holdGates`
  PICK lines (345 of 783 and 5 of 12 classes); `columnGates`, `equipmentGates`, `fluidSolverRegression` none; STEP
  gametest and campaign due (`Integrity` changed). No `LanguageFilesTest` or `UnitTextTest` was picked.
- Run 1 (the PICK lines, `--max-workers=4`): 2471 tests, 2 failed, both in my own test code. (a) The steam junction case
  built an unsized junction, which holds no moles; it now gets a sized steam inventory. (b) `IntegrityTest`'s restate
  case ran on untagged water, the moved reference above; its rig now carries intake water. The hold gates passed.
  XMLs kept in `tmp/wp2/run1-xml/`.
- Run 2 (the two edited classes): `IntegrityTest` 29 of 29, `TagTransportTest` 44 of 44.
- GameTests `integrity_drum, integrity_fouling, integrity_material, integrity_repair_key, integrity_trim` (namespace
  `icheme_fluid_test`, run id `wp2`): all 5 passed.
- New: `FoulingEffectTest.hardnessScalesTheWaterRowsOfThePlansTable`; `IntegrityTest.aWaterSideScalesByTheHardnessOfItsColderEnd`,
  `aSideThatBoilsDryEndsAtTheCapTimesItsHardnessShare`, `theHottestSolvedWallPicksTheWaterRow`;
  `TagTransportTest.anOpenBasinsAtmosphereLossKeepsItsDissolvedTags`, `aSteamOnlyJunctionPassesTheWatersTagsWithItsFlow`.
- Not run: the campaign (the final lane's).

### Payloads and formats

No saved or wire format changed. No hot file touched. `Integrity` edits are confined to `evaluate` and three new private
methods below it.

### Left out

The `hardness_in_water` record and Q7 (awaiting the owner).

### Follow-up: the two missing tests (2026-12-08, the parent's request after the merge)

- `IntegrityTest.aJunctionsHardnessIsReadOnItsStatesBasis`: a junction whose inventory holds ten times its state's water,
  at twice the intake's hardness per kg, lays twice the row. Read unscaled it would lay 20 times, which is the cap.
- `SheetSizingTest.aSheetsWaterSideDesignsOnTheStreamsOwnHardness`: no tags give the row (110 mg/kg); tags without hardness
  give 0; 275 mg/kg gives 2.5 times the row; the colder end is read, whether it is the inlet or the outlet.
- [measured] `select --since f787fc071`: 16 `test` classes, no FULL, no gates. All 16 passed (`IntegrityTest` 30 of 30,
  `SheetSizingTest` 28 of 28).

## WP12 The soil's pH and the tags on the ground (2026-12-08, sub-thread `steam-wp12`, branch `claude/great-lederberg-8356d0`)

Start commit `75eb693e0` (the worktree fast-forwarded to the batch tip `47c2ee7be`). Plan sections 3.13 (Q8 A, linear) and
8a "WP12". Commits, in order:

| Commit | What |
|---|---|
| `8bfcc9cbd` | new `science/pollution/SoilWater`: the tag table, the two pH anchors, the references derived from them at class load, a column's pH |
| `4c096072e` | `Releases`: the listed tags gathered per source (keyed by the device), deposited as `tag:<id>` at a spill, an outfall and a flare's foot; coke fines with a spill's or an outfall's solids; a deposit of tags alone lands |
| `d9082e324` | `GroundSnapshot` carries each published column's pH; `GroundField.waterShares` skips `tag:` entries; `PollutionEngine.Outcome` carries the snapshot built on the worker |
| `f414ed064` | the meter's ground line adds "Soil water pH 5.0" (`pollution.icheme.meter.ground_ph`, `en_us.json` only) |
| `30ff40f88` | tests |
| (this document) | this section, the README line, `FORMATS.md`'s pollution row |

### What was built

- `SoilWater` [code]: column water 1.0238e6 kg (`REFERENCE_WATER` × 0.01801528 kg/mol), Kw 1e-14 at 298.15 K (a test pins it
  to the `water_ionisation` record), background hardness 110 mg/kg (1125 mol as CaCO3), pH by `Speciation.acidSidePh` with
  the carbonate (WP1's law). References: `acid_chloride` 7216 mol and `caustic` 353 mol (from pH 5.0 and 9.0 at index 0.3,
  bisection at class load), `ammonium` 256 mol (3.5 mg N/kg), the salts 10 238 kg of TDS (`salt` and
  `hydrolysable_chloride` as NaCl, `TagUnits.SODIUM_CHLORIDE_PER_CHLORINE`). Channels: acid and caustic CORROSIVE,
  ammonium and the four salts TOXIC.
- `Releases`: an open vessel's SPILL and a waste outfall deposit their listed tags whole; a flare by its water's liquid
  share at the tip (`Flame.liquid`) times the unburnt share while it burns, that share alone while it is out. Vents,
  chimneys, burners and destroyed devices deposit no tags. A tag's kg becomes moles by its record's molar mass; only
  positive amounts of the listed tags count (accounts and the cut-bound tags never reach the ground).
- The pH is solved in `GroundSnapshot.of`, for a published column (byte above 0) that holds `tag:acid_chloride`,
  `tag:ammonium`, `tag:caustic` or `tag:hardness`; NaN elsewhere. The index stays the amount's (Q8 A).
- Beyond the plan's file list: `PollutionEngine.Pass.run` builds the snapshot on the worker and `Outcome` carries it, so
  the solve runs off the server thread (`complete` installs it; a load still builds it once at `restore`). Cost by
  counters: one 80-halving bisection per published column with a pH entry, at most 16 384 per pass.
- The meter prints the pH under the ground line, in its colour, only where the ground line prints (index 0.01 and above).
  The map and its wire are unchanged. Wire payloads: none changed (the meter's lines are chat components).

### Premises read

- No compound id holds a colon [code]: the world axis is the package's component names (`components/*.json` ids, none
  with a colon) plus `Water`; nothing generates ids. The component loader's regex (`MaterialCatalog`,
  `[A-Za-z][A-Za-z0-9_.:-]{0,127}`) would admit a colon, so the `tag:` prefix is safe on the shipped data only; a data
  pack naming a component `tag:x` would be read as a tag. WP12 relies on this guard but does not add it; the loader is
  not changed (the parent's decision, 2026-12-08).
- A vessel's node id is its device id [code]: `WorldTopologyLedger.active` is keyed by `device.id()`, and an `Edit` refuses
  a replacement whose device id differs. The tag outs key by `r.device().id()`, as the compounds do.
- The releases' tests: `ReleasesTest` (recorder of releases) and `OutfallReleasesTest` (recorder of deposits); both
  extended.
- **Reads false:** the plan's flare rule (3.13, "its water's liquid share at the tip") assumed the flame's liquid holds
  the free water. `Flame.liquid` is the hydrocarbon liquid's share only (`Flares.java:183-197`, phase 0 of the stream);
  free water at a tip counts as vapour, and with no oil liquid the flame has no liquid at all. So water's liquid share is
  the water dissolved in oil, about 0. Options went to the parent: A (as written), B (a free-water share in
  `Flares.Liquid`, read by the tags only), C (A, the gap left to a later package).
- **Decision C (the parent, 2026-12-08):** tags follow their water as the flare code treats it; `Flares` unchanged. A
  water tag falls by the share of its water that `Flame.liquidOf` counts as liquid, times the unburnt share while the
  flame burns, whole while it is out: in practice a flare drops no water tags. Physics: at a burning tip free water
  flashes in the flame and its salts leave with the plume, so this holds there. With the flame out, free water should
  rain to the foot with its tags; today's flare code sends free water to the air as vapour, flame out or not (a
  pre-existing simplification), and the tags follow their water rather than diverge from it. The code built is C (the
  same as A). The parent corrects plan 3.13.

### WP1 interplay

Every intake water now carries 110 mg/kg hardness and 110 mg/kg dissolved salts, so any spill or outfall of plain water
deposits `tag:hardness` and `tag:dissolved_salts` [calc]: 220 mg/kg of TDS, index 2.1e-5 per tonne spilled on one
column; a steady 10 kg/s outfall of intake water holds about 46 kg, index 0.0045 (below the meter's 0.01). The natural
column's own background stays implicit (not stored). Tower and boiler blowdown read as plan 3.13's table (0.011, 0.0006).

### Moved references

None. No existing assertion changed; `ReleasesTest.aSpilledSourWaterBooksNoAcidGas` (no gas of an ion tag) stands.

### Tests [measured]

- `select --since 75eb693e0` after `testClasses` and `compileFluidGameTestJava`: 666 PICK lines (`test` 471 classes,
  `holdGates` 6, `equipmentGates` 14); the `en_us.json` key selects every class that reads the lang file. Not run before
  the translation commit: `LanguageFilesTest`, `UnitTextTest`. Run with `record.init.gradle -PlaneTests`, 4 workers:
  `test` 3057 tests, `holdGates` 61, `equipmentGates` 159; 0 failures, 0 errors, 0 skipped.
- New or extended: `SoilWaterTest` (6: natural 8.32, 2.25 kmol acid 4.51, 1 kmol NaOH 10.12, the pair 8.32, references
  7216 and 353 within 0.5 %, 256 mol, 10 238 kg, Kw against the record), `GroundSnapshotTest` (1), `GroundFieldTest`
  (`theWaterSharesLeaveTheTagsOut`), `PollutionStoreTest` (`aTagEntryOnTheGroundRoundTrips`), `ReleasesTest` (3: a spill's
  tags with their weights, a vent's none and clean water nothing, a flare's rain share), `OutfallReleasesTest` (an
  outfall's tags and fines).
- The selection marks the GameTests and the campaign due (`Releases` changed). GameTests run by batch name:
  `ground-pollution`, `ground-pollution-blocks`, `waste-outfall`, `water-intake`, `pollution_meter`: all 5 passed. Not
  stamped (a partial run). The campaign is the final lane's.

### Left out

- For a later flare package: an out flare's free water, and its tags, falling to the foot (decision C above). Coke
  fines at a flare: unchanged (not booked there before either).
- `FORMATS.md`: the pollution row names the `tag:` prefix; no schema number.

## WP3 The boiler unit (2026-12-08, sub-thread of `steam generator works`, branch `claude/goofy-wescoff-65144b`)

Start commit `47c2ee7be` (WP1 and its follow-ups merged; the select base). Commits, in order:

| Commit | What |
|---|---|
| `a8056c5db` | step 1, a code move: `UnitPorts` (the cut units' port identities, out of `DesalterCut`); references exact |
| `423edbd88` | steps 4 and 5: `BoilerTable`, `BoilerLaws` and their tests |
| `1134634c3` | step 8: `EquipmentAlarm` `HIGH_TDS`, `BLOWDOWN_HELD`, `DRUM_PRESSURE_HIGH`; `en_us.json` |
| `0440b976f` | step 7: `Integrity.unitBooked(..., metalTemperature)`, M8 on a fired wall; the desalter passes 0 |
| `13ad77062` | steps 2, 3 and 6 in one commit (the facts name the cut's nozzles and boundaries, the compile and the cut need the facts: none compiles apart): boiler facts, `BoilerUnit`, `BoilerFacts`, the state in format 57, the compile, `BoilerCut`, `BoilerOperation`, `PlantSources`, `BOILER_CYCLE`; `BoilerOperationTest`, `BoilerCutTest`, `IntegrityTest`'s boiler gate |
| `83306c713` | the corpus image `schema-37-boilers`, `FluidFactsCompatTest`, the `FORMATS.md` rows |
| (this document) | this section and the README history line |

### What was built

- **Facts.** `FluidDeviceSpec.Boiler(area, rating, heater, delivery, set, tds, limit)`, `Heater` by name, written behind
  the spec's optional mark after the desalter's seven (which a boiler then writes too); `pressureSet()` (the desalter's
  `controlPressure()`, else the drum set) for the safety valve's rules (`Placement.fittedRelief`, `reliefTakes`,
  `FluidNetwork`'s valve edit). `BoilerUnit` (four accounts, the drum's contents, `scaleKg`, `heatLeft`) in
  `BoilerFacts`, last in `FactsSection.ALL`; `BoilerUnit.State` in state format 57 after the desalter units' (no new
  number). `WorldTopologyLedger.boilers()`, `boiler(id)`, `removeBoiler(id)` (the scale booked destroyed as
  `hardness`), `accountTags` with the units and the scale.
- **Compile.** `PhysicalRegistry.outlets`: the four valves by `BoilerCut.Nozzle` (FEEDWATER BULK 0, STEAM VAPOR 0,
  BLOWDOWN LIQUID 0, FUEL BULK 1); `OutletValve` carries its slot; `unitVessel` takes any vessel whose four slots are a
  unit's. `BoilerCut.boundaries`: feedwater at `P_high`, steam and blowdown at the delivery pressure, fuel at 1.5 bar,
  all at the ambient while a fitted valve refuses the set; a fitted relief node at the stored set. `DesalterCut` skips
  boiler ports (`mine`). `PlantSources` maps a boiler's port nodes to its tile.
- **The cut and the cycle.** `BoilerCut` (`DesalterCut`'s account and log machinery) and `BoilerOperation`: the eight
  steps of plan section 3.3 on a table built on a common-pool worker and handed back on the server thread; a scheduler
  kind `BOILER_CYCLE` (one external deadline per kind, so boilers cannot share `DESALTER_CYCLE`). A refused set shows
  the drum as it stands with the notice. Alarms: LEVEL_LOW, BOIL_DRY (firing 0), DRUM_PRESSURE_HIGH (above `P_high`,
  firing 0), BLOWDOWN_HELD (the account above 2 C `B_max`), HIGH_TDS (the law's rate at `B_max` and the drum above 1.1
  times its target, judged before a held line zeroes the rate).
- **The wall.** The cycle hands `Integrity.unitBooked` the table row's saturated liquid and `T_mid` (scaled by
  firing/rating; 0 for a kettle). M8 replaces the digest's inside rate where it is larger.

### Plan corrections [measured]

- **(a) `S_cap` on the network's datum.** The plan's `S_cap = rating/(h_g − 440 kJ/kg)` takes 440 kJ/kg from the
  steam tables. The network model's datum differs: at 10 bar it gives `h_g` 239.1 kJ/kg and `h_f` −1784.9 kJ/kg, so
  `h_g − 440` was −200.9 kJ/kg and every capacity came out 0 (no feed, no steam: the first run's gates). Now
  `BoilerLaws.FEED_TEMPERATURE` = 378.15 K and `S_cap = rating/(h_g − h_f(378.15 K))` on the model: 2346.9 kJ/kg at
  10 bar (steam tables 2778.1 − 440.2 = 2337.9 kJ/kg, +0.4 %); `S_cap` of the 3.26 MW test drum 1.3891 kg/s.
- **(b) The firing's credits above the drum's marginal energy.** The plan's `firing = out − in + (U* − U)/τ` holds only
  where the feed balances the mass: on the network datum the liquid's enthalpy is about −1785 kJ/kg, so a drum with no
  feed and a blowdown at `B_max` read `out − in` = 0.017 × 239 − 0.085 × 1785 = −148 kW and fired 36 kW: steam fell to
  0.017 kg/s and the level fell for 20000 ticks without BOIL_DRY. Now each credit and take counts above
  `BoilerTable.marginalEnergy(T_set) = (u_f v_g − u_g v_f)/(v_g − v_f)` (the energy a kg more or less moves in a drum of
  fixed volume at its pressure). Where the feed balances the mass over a cycle the mass terms cancel and the firing is
  the plan's. Per cycle they do not: the level law fed in steps (the feed alternated, about 1.27 and 0.17
  kg/s on a steady 0.68 kg/s load, until (d)), so the old law's datum term also underfired the drums with feed. Under the old law
  the gates' drums read exactly 1000.0 kPa, the floor (10 of 12 readings; the shut header 1046 kPa), against about
  1017 kPa after the fix with the steam at the valve's take; the release readings (0.507 kg/s on a 0.767 kg/s take,
  0.415 on 0.682) are single-cycle snapshots, the valve's flow then unread. With no feed the drum now fires `S h_fg`
  and BOIL_DRY comes at tick 7138.
- **(c) The steam port's rate.** The plan's `min(cap, m/(2C))` reads the account at each slice start, so the rate fell
  through every cycle. Now `min(cap, m_credit/(2C))`, the account as of its last credit, held through the cycle: at a
  steady load the account stands at twice the release after each credit and the rate equals the release. The step
  gate's flow then follows in 5 ticks.
- **(d) The level law's sample pairing (the main thread's diagnosis, fixed `7d771f8f9`).** Step 7 sampled the level
  after the feed's take at step 1 but gave `InventoryControl.target` the last cycle's feed as the interval's mean
  (`r.level.drawn()`): the volume change over (k, k+1] holds cycle k+1's feed, so the balance read `u(k−1) − u(k) + s`
  for the outflow `s`. Without the error term the loop is `u(k+1) + u(k) − u(k−1) = s`, roots 0.618 and −1.618: a
  growing alternation bounded by the clamps 0 and 2 `S_cap` (1.27 and 0.17 kg/s on 0.68; the main thread's simulation
  `tmp/steam-research/calc/feedloop.py` in the main checkout: as coded 1.65, 0, 1.944, 0, ...; paired 1.07, 0.875,
  0.777, ..., 0.680 by cycle 12 with no overshoot). Fix (a): the mean is this cycle's feed volume over the interval
  (the desalter samples before its take instead; here the sample after the take is what the decision needs, so the
  mean moved, not the sample). The salts' sample (step 6) was paired already: it stands after the feed and before its
  own draw, so the change over (k, k+1] holds cycle k's draw, which `drawn` stores. After the fix [measured]: at
  0.8 `S_cap` the feed holds 0.7062 to 0.7093 kg/s over 100 cycles, mean 0.70772 against an outflow of 0.70771,
  lag-1 correlation −0.003; the drum stands at its 1020 kPa set (it sat at the 1000 kPa floor before).
- **The design load (gate 3), a deviation the main thread accepted.** 100 % is `S_cap`/1.2 (the design excess rule).
  Before (d) a step to 0.95 `S_cap` dipped to 0.593 of 0.810 kg/s for some cycles. After (d) the 0.95 `S_cap` step
  (0.486 to 0.810 kg/s) is followed in 5 ticks, the steam's lowest share 1.00, the feed 0.504 to 1.209 kg/s over the
  40 cycles after the step; the `S_cap`/1.2 step's feed 0.442 to 1.070 kg/s.
- **The blowdown window (gate 4).** 1000 cycles: the drum holds about 100 times a 200-cycle window's salts in, and
  0.05 % of drift moved the 200-cycle ratio 6 % (0.0356 against 0.0381).

### Premises read

- `PlantSources`: an unmapped port node folds into nothing; the boiler's ports now map to its tile.
- `Integrity.digest` scales tags by the state's amount over the held moles, so one mole of saturated liquid per table
  row with the drum's tags serves (no worker job per cycle).
- `WorldTopologyLedger.removeDesalter` books holdings as destroyed; `removeBoiler` mirrors it with the scale.
- `IslandCoordinator.Ports.both` merges two cuts' plans.
- Port classes: FEEDWATER (BULK), VAPOUR_OUTLET (VAPOR), LIQUID_OUTLET and DRAIN (LIQUID) exist; WP4's layout must
  order FEEDWATER as the first BULK port and FUEL as the second.
- The table against the model [measured, `BoilerTableTest`]: 4.5 bar `h_fg` 2124.2 kJ/kg, `v_g` 0.41547 m³/kg; 10 bar
  2024.1 and 0.19598 (steam tables 2015.3 and 0.1944); 17 bar 1939.0 and 0.11827.

### The EXACT save's continuation [measured]

`BoilerCutTest` loads by route EXACT and runs the saving world on beside the loaded one. After (d) the feed island is
steady and certifies: in the world that saved, 48 ticks after the save (tick 4048); in the loaded world not at that
tick, since an island's certification evidence (its stationary streak, `Certificates.qualify`) is not saved. The saving
world then replays the certificate's interval where the loaded world solves, and the bookings part slightly (the
blowdown account 7.1407 against 7.1013 mol at the same tick). The gate now holds the continuation's drum within 1e-4
(measured 8.5e-6 on the water, 9.0e-6 on the energy, the scale to 2e-7), not bit for bit. A save that kept the evidence
is engine work, beside the certification follow-up. Saving the cut's reads and wakes was tried and changed nothing (not
kept).

### Moved references

None: step 1 moved code only (`DesalterCutTest`, `DesalterOperationTest`, `DesalterControlsTest` in the selection,
below). The desalter's `Integrity.unitBooked` call passes metal 0, the old path.

### Tests [measured]

Development runs of the new and edited classes (each a test added or edited, run by name): `BoilerTableTest` 3/3,
`BoilerLawsTest` 4/4, `BoilerOperationTest` 7/7, `BoilerCutTest` 2/2 (the last run, option B, at `13ad77062`),
`IntegrityTest` whole class green with the boiler gate, `FluidFactsCompatTest` 37/37 with the new image.

| Run | Code | Picks | Result |
|---|---|---|---|
| selection | `83306c713` | `select --since 47c2ee7be`: test 599/787, holdGates 10/12, equipmentGates 14/44, columnGates none, regression skipped; no FULL. `LanguageFilesTest` and `UnitTextTest` left out (the translation commit's) | 866 lines |
| run 1 | `83306c713` | `test holdGates equipmentGates`, `--max-workers=4`, the record init script | all green: test 598 classes, 3643 tests; holdGates 14 classes, 101 tests; equipmentGates 13 classes, 159 tests; 12 min 25 s |
| run 2 | `7d771f8f9` (the level fix) | `select --since 33468035c`: test 21/787, the rest none; no FULL | all green: 21 classes, 151 tests (`BoilerOperationTest` 8/8 with the steady-feed gate, `BoilerCutTest` 2/2) |
| GameTests | `7d771f8f9` | `runFluidGameTestServer -PfluidGameTestRunId=wp3-gt -PfluidGameTestBatches=...`, `--max-workers=4`: the persistence and unload batches WP1 ran (`fluid-persistence-certified`, `fluid-world-unloaded`, `fluid-property-reload`, `material-resource-reload`, `fluid-presentation-load`, `assembly-reload`, `column-dcs-unloaded`, `still-unloaded-fuel`, `exchanger-unloaded-edit`, `chunk-load-pipe-joint`, `water-intake-unloaded`) and `console-open` (it opens a desalter's view; no batch is named for the desalter) | "All 12 required tests passed". Not run: `review-operation` (a review world, a whole crude column with its desalter, run only when asked), the other batches, the campaign (the final lane's) |

Gate numbers after (d) [measured]: conservation over 100 cycles water 3.5e-15, energy 1.8e-14, tags with the scale
6.5e-13 (relative); a shut header peaks at 1036.2 kPa (set 1020, bound 1080), the account at 8.522 kg = 2 C `S_cap`,
firing 0; the step 0.4261 to 0.7102 kg/s followed in 5 ticks and held; the blowdown 0.038061 of the steam (110/2890 =
0.038062), the drum at 3000.0 mg/kg over 1000 cycles; a cold 1 m³ drum at the delivery pressure by tick 5437; FEEDWATER unpiped
LEVEL_LOW at 1738 then BOIL_DRY at 7138, STEAM unpiped the account at 2 C `S_cap` and the release stopped, BLOWDOWN
unpiped HIGH_TDS and BLOWDOWN_HELD; no hold, `clamped()` 0 and `overdrawn()` 0 in every gate. `FormatsTableTest` and
the desalter's `DesalterCutTest`, `DesalterOperationTest` and `DesalterControlsTest` (step 1's proof) were picked and
passed. No JUnit test reaches `FluidWorldAuthority`'s boiler wiring or the worker table path (every test uses
`INLINE`); the GameTest batches above load the authority, though none places a boiler.

### Follow-up: cut-unit outlets never certify

- **What.** A cut unit's outlet island is woken by its own bookings: `BoilerCut.credit` and `DesalterCut.credit` call
  `woken(key, mass(held), end)` for an outlet after the island's debit, which moves the account past the deadband from
  what the plan read; `IslandCoordinator.movedAt` then drops the island's interval evidence (`inputsChangedAt`). So no
  port island certifies (refusal "first qualifying interval" at every interval), the desalter's [read] and the boiler's
  [measured]. It costs solver time, not results.
- **The hold it hides.** With the boiler's wake limited to the blowdown (`if(p.nozzle==Nozzle.BLOWDOWN)` in place of
  `if(!p.nozzle.inlet)`) and the steam rate held from the last credit, the steam island certified at a steady load (gate
  7 as planned passed, certified by tick 6001). Gate 3's valve edit (0.4261 to 0.7102 kg/s at online tick 6000, the
  4 m³ drum) then built island 14 from the certified island's replayed state with no solver caches, and it held at tick
  6004 (committed 6000): "Substep refinement exhausted: Newton line search stalled at residual 4.629259964026897;
  active-set pass=1; reasons={Newton line search stalled ... =12, Newton iteration limit ... =8}". The port's plan
  stood at `S_cap` (the account full), above what the header took; before certification the same step solved warm and
  was followed in 5 ticks.
- **Saved.** `D:/Minecraft/Modding/1.21/CreateChemE/.claude/worktrees/goofy-wescoff-65144b/tmp/boiler-hold/` (git-ignored,
  row in `tmp/INDEX.md`, `README.md` there): the checkpoint image at tick 6000 before the edit and at tick 6004 held,
  in the corpus layout (not `HeldIslandCapturesTest`'s), never reloaded. The sure replay: the one-line `credit` change
  above and gate 3, which held twice at the same residual.
- **Taken (the batch's main thread, option B).** The self-wake stays for both units; gate 7 asserts the island runs uncertified
  (`theSteamIslandRunsUncertifiedAsTheDesaltersDo`; the message of `13ad77062` says "the owner's thread": it was the main
  thread's decision). The follow-up, its own package after WP3, fixes both units' wakes
  together, diagnoses the cold re-solve of a certified line after an edit, and flips gate 7 to certifying.

### Follow-up: cut-unit outlets certify (2026-12-09, same sub-thread, from batch tip `ea70d168f`)

#### Mechanism [read and measured, before any fix]

- **(a) Why the outlets' self-wake exists [read].** `woken(key, now, tick)` queues a dated wake for every island whose
  last plan read the account `key` at a mass that `now` leaves by more than `DEADBAND·max + TRACE_KG` (1e-3, 1e-9 kg);
  `flushWakes` hands it to `IslandCoordinator.movedAt`. Three bookings call it: a cycle's credit or take (`moved`:
  `BoilerCut` line 216, outlets; `DesalterCut` line 304, every nozzle), an island's own booking (`credit`: `BoilerCut`
  line 400, outlets; `DesalterCut` line 524, every nozzle), and an inlet's rate change (`replanned`). For a certified
  island `movedAt` materialises to the tick and ends the certificate: that is the wake's purpose, a replay must not run
  on a plan whose input moved (an account the cycle refilled or emptied). For an awake island it only drops the interval
  evidence (`Certificates.inputsChangedAt`). The booking-time call reads the island's own debit as an input change: the
  account leaves the slice-start read by the slice's take (steam: 0.426 kg/s over a 5-tick slice from 7.18 kg is 1.5 %,
  15 times the deadband), so the evidence drops every slice and the refusal stays "first qualifying interval".
- **What certification needs from a port node [read].** `Certificates.qualify` compares two consecutive accepted
  intervals; a generator owns no stock (`Summary.moles[n]` null), so it enters only through the flows and the discrete
  check (a fixed node's inventory, T and P must repeat exactly). The port's plan reaches the graph through
  `PassiveStepSolver.ports`: the generator is restated only when its composition or enthalpy leaves the deadband
  (`ENTHALPY_DEADBAND` · R · T), the valve only when the target leaves `VALVE_DEADBAND`. A steady account therefore keeps
  the graph, and a steady outlet can certify once nothing else drops the evidence.
- **How a replay treats a port's plan [read].** `materialise` replays the certificate's base interval: the generator
  stands at the base's state, the flows at the base's averages; the span is booked through `coupling.booked` to
  `ports.booked`, so the cut debits the account at the base's rate and enthalpy. No plan is made during a replay.
- **(b) The held case, replayed once [measured].** The one-line `credit` change (the steam wake off) and gate 3, with a
  scratch trace of the stalled Newton's rows and of the pass start; one uncertified run of the same gate for the start
  it is compared with; the saved image `tmp/boiler-hold/before-step/` read, not solved. Logs in this worktree's
  `tmp/cut-certify/`.
  - *The state the cold re-solve starts from.* The edit at tick 6000 rebuilds the island from the certified island's
    replayed graph (certified since 4937, base interval [4837, 4937], horizon 6837, junction 95.25 mol of saturated
    vapour at 453.107 K, generator 283.2 mol of vapour at 453.109 K, h 4307.614 J/mol). `ports` restates the steam
    generator from the plan: the account at tick 6000 holds 398.54 mol at h = 4307.529 J/mol, 0.085 J/mol under the
    base's saturated vapour, so at the port's 10 bar it lies on the dew line: the PH equilibrium gives T = 453.10889522 K
    with a vapour volume fraction of 0.99999999. `enthalpyTemperature` keeps only that temperature, and `flashTP` at the
    saturation temperature of a pure component cannot tell the phases apart: it returned saturated liquid, 49 239 mol in
    the generator's volume (the blowdown generator's exact T and moles: the same flash). The island's own junction stands at
    95.25 mol (the image); 1933.6 mol is the failing pass's seed, after the restated generator. The uncertified run at the same tick starts from a vapour generator (492.26 K, 255.7 mol) and a vapour
    junction (7.93 mol).
  - *The port's plan against the header's take.* Identical in both runs: S_cap = basis/2C = 0.8522 kg/s (account
    7.17985 kg), against 0.4261 kg/s before the edit and 0.7102 after. The plan is not the cause.
  - *Where the line search stalls.* The junction's rows (`PhaseLayout.junctionRows`): the first pass (two-phase
    junction, 6 unknowns) stalls on the enthalpy row, 227.3; the last, after 12 line-search stalls and 8 iteration
    limits down the substep refinement, on the amount normalisation row `Σn/amountScale − 1` = −4.629, the enthalpy row
    next (1.69), the junction iterate at 224 K and 8.6 bar. The header junction must take the enthalpy of saturated
    liquid arriving at 0.71 kg/s and more.
- **So.** The hold is a port-state defect: a pure-component outlet whose account lies in
  or on the two-phase dome at the port's pressure is restated as liquid. Physically a steam outlet is saturated vapour
  at quality 1 − 1e-8; the generator should hold the PH state's phase split. 0.085 J/mol is outside `ENTHALPY_DEADBAND` · R · T
  (1e-5 × 8.314 × 453 = 0.038 J/mol), so the restatement comes at the first plan after any certificate end, an edit or
  the horizon's revalidation alike. The awake run is no clean reference either: at the same tick its generator stood
  at 492.26 K, which steam from a 454 K drum cannot be [candidate, not traced: a slice with a liquid generator debits
  at −32 156 J/mol, not +4 308, and leaves the difference in the account].

#### The fix (the main thread approved the `ports` edit, 2026-12-09)

- **The port's state (`PassiveStepSolver.ports`).** Where the T,P re-flash misses the account's enthalpy (the existing
  `atEnthalpy` test), the generator holds the PH equilibrium's state, its phase split kept, scaled to its volume
  (`equilibriumState`); where the re-flash passes, nothing changes. Outlets that take the branch: a pure fluid at its
  saturation line, the boiler's steam (on the dew line, the hold's case) and blowdown (drum liquid flashing at the port,
  quality about 0.08 %) [candidate for the blowdown]. The column's outlets take it too (`ColumnOperation` plans them by
  enthalpy): `ColumnTagsTest`'s printed column totals, which held the outlets' booking differences, now equal the
  ledger's conversions in all four cases (below, moved references) [measured; the branch as their cause is a candidate,
  not instrumented]. The desalter's outlets: not instrumented.
- **The wakes (both cut units).** A plan's reads are the island's state (`IslandCoordinator.portRead`, by port
  identity, saved with the island; the dated wakes too, `portWake`, `flushPortWakes`), so a certified island is still
  woken after a load. An island's own booking no longer wakes it; other readers still are (the desalter's wash ← crude).
  The plan's inputs move at the cycle: `moved` as before, and `cycled` compares each outlet account's readers at every
  cycle tick, so a cycle that credits nothing (BOIL_DRY, firing 0) still wakes a certified outlet. Each plan states its
  bound on its own account (the near port's identity): an outlet's take over a cycle, which the account must cover, and
  a desalter inlet's room threshold `r T`, past which its own arrivals close the room it planned with.
- **The outlets that take their whole account** (the blowdown, the desalter's oil and brine) aim at `TAKE_MARGIN`
  (1 − 1e-6) of it, and their plan's bound (`PortPlan#most`) is their own rate, so no valve target standing within the
  deadband above the plan (0.12 % measured, a FACTS load) takes more than the account a certified island replays.
  Before, with no outlet certified, an awake slice's cap bounded it.
- **A desalter inlet's set is a read** (`5e3b44411`). The crude set and the wash ratio (0 where the pressure set refuses)
  a plan multiplied by its room are read on a key of their own (the port identity with bit 62 flipped), and each
  decision compares them with the unit's sets now (`setsMoved`): a control loop's plan moves them with no booking
  (`DesalterControlsTest`: a certified crude island kept 20 kg/s after the loop planned 10).
- **The saved logs.** Each booking writes the unit's saved state's logs (`BoilerUnit.State`, `DesalterUnit.State`), not
  only the cycle's save: a save between cycles carried an account with bookings its log lacked, and `asOf` read the
  crude account 63 kg against 27 after a load (an old defect; no island certified across a save before).
- **Exact continuation.** The island state appends (format 57, tagged records, absent in older images) the certification
  streak (count, last interval's start and starting graph, its plan; the interval's end is the committed tick and its
  result the last result) and the port reads with the pending wake. `Certificates.inputsChanged` touches the island when
  it drops evidence, so a cached unit never keeps a dropped streak. `BoilerCutTest` is bit for bit again (its
  `BOILER_CONTINUATION` print removed); `DesalterCutTest`'s EXACT continuation stays 0 and 0 (a lockstep of 6000 ticks,
  every account equal at every tick, run once for the diagnosis).
- **Tests changed.** Gate 7 is `theSteamIslandCertifiesAtASteadyLoad`: certified at tick 6001, 200 cycles, no hold, no
  overdraw or clamp, the steam at its load. Gate 3 records that the steam island stands certified at the step. Gate 6's
  FEEDWATER case records which outlet islands stand certified when BOIL_DRY cuts the firing: the steam island does
  (`certifiedAtDry=1`), it is awake two cycles later, and `sound()` holds (no hold, overdraw or clamp), so a cycle that
  credits nothing wakes a certified outlet (`cycled`) [measured]. Both cut
  tests take the store's save before reading `before` (a save materialises a certified island) and `DesalterCutTest`
  materialises both worlds before the continuation's comparison (the reads after the load materialised one).

#### Edits beside other packages (for the merge)

- `FluidCheckpointCodec`: the island state only: `islandState` (writer, after the certificate fields) and the island
  reader (after the certificate fields), `APPENDED_STREAK`/`APPENDED_PORT_READS`, the plan reader split into a count
  overload, the class javadoc's state sentence. Nothing in the topology's state (WP7 appends the cooling towers there).
- `BoilerCut`: `credit` (signature and wake), `woken`, `read`/`take`, `cycled`, `decide` (one call), `flushWakes`,
  `give` (reads, take, bound), `outletRate`, `retire`. Not `ready` or `heatRead` (WP5).
- `BoilerOperation`, `DesalterOperation`, `FluidFacts`: not touched.

#### Step 4: the certified feed line [measured, a probe not kept]

The feed island certifies (tick 4047, the small drum at 0.8 `S_cap`; on gate 3's large drum it is awake at the step:
the level law's feed moves 0.4 % per cycle, past the 1e-3 deadband). An edit of the feed line's generator (20 to 18
bar) at the certified island: no hold, no overdraw, no clamp, the feed 0.7092 kg/s 40 cycles later. An inlet is a void:
no generator is restated.

#### Moved references

| Reference | Old | New | Bound |
|---|---|---|---|
| Gate 3, followed after (ticks) | 5 (uncertified) | 4 (certified at the step) | ≤ 2 cycles (40) |
| Gate 7 | runs uncertified (−1) | certified at 6001 | certifies |
| Gate 4, blowdown ratio | 0.03806140594425384 | same, bit for bit | ±3 % |
| UNIT_STEADY oil (kg/s) | 19.742082879396996 | 19.742082898405222 | 1 % |
| UNIT_STEP lag (ticks) | 232 | 233 | test's |
| UNIT_DEAD_END crude account, t ≥ 16000 (kg) | 351.2749 | 350.0000 | the valve shut (unchanged) |
| UNIT_DEAD_END crude account, t ≤ 12000 (kg) | 27.0 | 0.0 | none |
| UNIT_LOAD oilBefore (kg/s) | 19.738677196650386 | 19.738677215895606 | 1 % |
| UNIT_LOAD FACTS oilAfter (kg/s) | 19.740514230269742 | 19.74069863833763 | 1 % |
| UNIT_SALT heldOil (kg) | 0.04932 → 0.04302 | 0.04666 → 0.04035 | none (an account's level) |
| WP7C_CLOSURE column totals (J): ammonia, bottom700, acid, bottom620 | 4.260941e5, −2.091097e6, 4.263597e5, 4.127763e5 | −2.655216e2, −2.448181e6, −1.414375e−3, −1.358338e4 (each now the ledger's conversions) | none (printed only) |
| WP7C_CLOSURE chlorine closure, worst | 4.808e−16 | 3.914e−16 | 1e−12 |
| Gate 6 FEEDWATER, LEVEL_LOW / BOIL_DRY (tick) | 1738 / 7138 | 1737 / 7137 | LEVEL_LOW before BOIL_DRY |
| Gate 6 FEEDWATER reading two cycles after BOIL_DRY: steam, blowdown (kg/s) | 0, 0 | 0.1186, 0.08522 (the accounts still held 2.64 and 0.426 kg) | none (the gate asserts firing 0) |
| Gate 1 conservation, water / energy / tags (relative) | 3.5e−15 / 1.8e−14 / 6.5e−13 | 4.6e−15 / 1.8e−14 / 6.6e−13 | 1e−12 |
| Gate 2 header peak (kPa) | 1036.2 | 1036.15 | 1080 |

The old values: the desalter's and the column's from `tmp/wp3/lane1-xml/` (WP3's run at `83306c713`: before the level
law's fix and without WP2 and WP12, which touch neither); the boiler's from WP3's (d) above (after the level law's fix;
no stored print of `BoilerCutTest` after it, so its `BOILER_VALVE` and `BOILER_LOAD` prints have no old value). The diff
is scripted (`tmp/cut-certify/refdiff.py`, timing fields removed) over every class in both runs: 322 classes, 12 with
moved lines, of which 4 move only by timing or allocated bytes (`ExtremeTopologyIslandTest`,
`LiquidJunctionTransientTest`, `MixedGasJunctionTransientTest`, `ReliefValveWorldTest`) and one by a packed size of
one byte (`CrudeUnitSampleTest$SimulatorRunTest`, 24528 to 24529). Select 2's XMLs came back from the build cache
(no test ran). Not compared: the 186 picks that only select 1 ran (`tmp/cut-certify/select1-only.txt`, among them
`ColumnSetpointEditsTest`, `BatchStillTest`, `StillHeadTest`, `PortRestartTest`, `DesalterDrawTest`): select 1 failed
one class, so nothing was cached and later runs overwrote its XMLs. The final lane's output covers them.

#### Tests [measured]

| Run | What | Result |
|---|---|---|
| Replay | the held case once (steam wake off, gate 3), with a scratch trace of the stalled rows; one uncertified run of the same gate; the image `before-step` read | the mechanism above |
| select 1 | `select --since ea70d168f` (before `5e3b44411`): 620 test, 49 holdGates, 2 equipmentGates PICK lines | 2826 tests, 1 failed (`DesalterControlsTest`, the set read, fixed in `5e3b44411`); holdGates green; equipmentGates from cache |
| select 2 | `select --since 9f32016b9`: 448 test, 35 holdGates, 2 equipmentGates PICK lines | test 314 classes, 2041 tests, 0 failed; holdGates 9 classes, 82 tests, 0 failed; equipmentGates up to date |
| GameTests | `runFluidGameTestServer -PfluidGameTestBatches=` the 12 batches of WP3's run plus `tutorial-unit` | all 13 required tests passed |
| Probes | not kept: the certified feed line's edit (step 4); the desalter's islands over 40000 ticks | as stated; below |
| Cache restore | select 2's command again, for its XMLs (the reference diff) | `test` from the cache, `holdGates` up to date: no test ran |
| Gate 6 record | `BoilerOperationTest` (the edited class) | 8/8 passed; `certifiedAtDry=1`, `certifiedAfter=0` |

`select` also names the regression step (due) and the campaign (due): the final lane's, not run.

#### Left

- **The desalter's outlets certify, and do not stay certified** [measured, probe]: oil at tick 537, brine at 538, nothing
  overdrawn; after the next wake they refuse "a fixed node changed" [measured]; the cause [candidate]: the credits' composition drifts, so `ports`
  restates the generator each slice and the discrete check wants a fixed node exactly repeated. A port generator
  restated within a tolerance is a design question (the evidence's rule), for the owner or a later package.
- **The wash island never certifies** ("first qualifying interval") [measured]; the cause [candidate]: its plan reads the crude account's mass, which the
  crude island's every booking moves. Its plan uses the crude arrival rate and its own room; a bound read as the
  inlets' would let it certify. Not an outlet: outside this follow-up.
- The steam island's horizon lies about 1 M ticks past its base in gate 7's run (1900 ticks in the held image), so no
  revalidation was run; gate 3 is the certificate end with the restated generator. The drift behind that horizon was
  not read.
- The awake run's 492 K steam generator and gate 6's flows after BOIL_DRY: traced in the next section.

#### Follow-up: the 492 K steam generator and the flows after BOIL_DRY (2026-12-09)

Traced on the batch tip `7a5451791` (WP5 and WP9 merged) with a scratch trace, every tick, of the steam account's molar
enthalpy, each slice's debit at the steam generator and the generator's state, on gate 3's rig and gate 6's FEEDWATER
rig; the same trace at WP3's tip `98762336a` (a scratch worktree). The trace is not kept.

**1. The steam generator above the drum: the port's flash, before this follow-up; fixed by `9f32016b9`** [measured].

- Expected: the steam account stores steam at h_g of the floor (4307.6 J/mol). Every credit is at it and every debit at
  the account's own state, so its molar enthalpy never moves, and released steam is never hotter than the 454 K drum (no
  heat reaches it; throttling saturated steam to the floor cools it).
- At WP3's tip: the first credits (tick 347, gate 3's rig) bring 336.54 mol at 4307.6 J/mol. The port's T,P re-flash
  states the generator liquid at 453.109 K (vapour 0 kg), and its first three slices debit 61.17 mol at h_f,
  −32 156.3 J/mol. Each mole that leaves as liquid leaves its latent heat (36 464 J/mol) in the account: 275.37 mol at
  12 407.9 J/mol ((336.54 × 4307.6 + 61.17 × 32 156.3) / 275.37). The next PH flash of that account is superheated
  steam: the generator at 535.9 K, then 498.1 K as credits at 4307.6 dilute it (the credit's molar enthalpy solved from
  the account's balance: 4307.6), and each new liquid slice raises it again. Highest: 686.6 K (gate 3's rig, tick 5438)
  and 872.9 K (gate 6's FEEDWATER rig, tick 5737). The 492.26 K at tick 6000 of the base `ea70d168f` is the same path.
  The credits were right; the port's state was not.
- Now: the generator holds the PH state (`9f32016b9`): 453.109 K throughout, the account at 4307.60 J/mol, every debit
  at 4307.6. Gate 6's FEEDWATER case asserts both (`0023928d8`): the account's molar enthalpy spread 7e−11 J/mol (bound
  1), the generator at most 0.0019 K above the drum (bound 1 K).

**2. Gate 6 after BOIL_DRY: the accounts' stock and the drum's stored heat; the blowdown's interlock is an owner
choice** [measured]. The cycles fall at ticks 7037, 7137, 7237, 7338; the decision at 7137 raises BOIL_DRY and the
firing is 0 from it.

- Steam, 7137 to 7237: the account goes from 473.05 mol (8.52 kg, its 2 C `S_cap` stock) to 293.10 mol: 212.87 mol
  debited, 32.92 mol credited. The credit is 0.593 kg, 0.1186 kg/s over the 5 s cycle: the drum's stored heat (1.19 MJ
  at 2015 kJ/kg; its split between the water and the metal not read) raising steam as the drum falls to its floor
  (999 918 Pa, 453.11 K). After 7237 nothing is credited; the account empties, 146.55 mol at 7338, 0 at 7438.
- Blowdown: the law (step 6 of `BoilerOperation.decide`) draws while the drum stands at or above the delivery pressure.
  At 7237 it drew 0.426 kg (0.08522 kg/s: HIGH_TDS opens it fully, since the feed is 0 and the drum concentrates). From
  7338 the drum is below the delivery pressure and it draws nothing; the account empties by 7438.
- Why it read 0 before: WP3 raised BOIL_DRY at 7138, so the gate printed at 7338, after the next cycle's update; now it
  is 7137 and the print at 7337 shows the 7137 to 7237 cycle. One tick of phase, not physics.
- BOIL_DRY is the level below `LOW_LOW` of the level volume, not an empty drum: the drum holds 0.32 m³ of water at
  pressure, so an open blowdown valve drains it. Whether the low-low trip also closes the blowdown is a control choice
  the physics does not force. Options for the owner: (A) leave it, the blowdown follows the pressure, as now; (B) the
  trip closes the blowdown with the firing (step 6 reads the last decision's BOIL_DRY; 0.426 kg kept in this case).
  **Decision B taken (main thread, 2026-12-09) and built:** step 6 draws nothing while the last decision's level sample
  stands below `LOW_LOW` (the saved `r.level`, so a load keeps the trip), and resumes when a decision samples the level
  at `LOW_LOW` or above, as the firing does; HIGH_TDS still shows. Gate 6 [measured]: after the trip no blowdown is
  credited (0.0 kg), and the drum's water falls 0.593089 kg in two cycles, the release its stored heat raises to the
  floor (`BoilerTable.releaseTo` of the state the trip left, equal within 1e−9). Select since `5bdd75298`: 28 classes,
  190 tests, 1 failed: `SizingPageTest`'s Chinese door, WP9's key `gui.icheme.flowsheet.sizing.water_hardness` not yet
  in `zh_cn` (the translation commit's; picked because `DeterministicMathSourceTest` scans `BoilerOperation`).

**3. The desalter's outlets: no churn** [measured; one hour of online time, 72 000 ticks, `UNIT_STEADY`'s rig, the
same probe at WP3's tip].

| Island | WP3's tip: certified ticks, issued/ended, solves, substeps | Now |
|---|---|---|
| Crude | 0, 0/0, 732, 2171 | 71 264, 2/1, 20, 35 |
| Wash | 0, 0/0, 732, 2169 | 0, 0/0, 732, 2169 |
| Oil | 12 428, 1/1, 609, 1791 | 12 427, 1/1, 609, 1791 |
| Brine | 16 527, 1/1, 568, 1668 | 16 526, 1/1, 568, 1668 |

The oil and brine islands certify once and end once per hour, as they did at WP3's tip: the refusal "a fixed node
changed" ends the one certificate, it is no cycle. It costs nothing over the old awake islands; the crude island saves
712 of its 732 solves.

### Left out

- The `hardness_in_water` record and Q7 (the brief). FUEL burning and NO_FUEL (WP4): the fuel plan is 0 and gate 6
  has no FUEL case. The kettle's shell in steam service compiling no node (WP5: no `service` field yet); the level
  volume is `0.65 h` for every boiler. The drum set's edit path in `FluidNetwork` (WP8); `BoilerCutTest` tests the
  refusal through a registry edit.
- A shared base for `DesalterCut` and `BoilerCut` (their account and log machinery is a copy): a follow-up.
- `FormatsTableTest`: no number moved (state format 57, facts schema 37), so no row value changed; the rows' text did.

## Q7 and the neutralisation record (2026-12-09, sub-thread of `steam generator works`, branch `claude/steam-acid-c2ffba`)

Base `ea70d168f` (the night's decisions), also the `select --since` base. Commits: `9527458d5` Q7 B, `b1aed594b` the
record, `542cbfbea` the tests, and this review.

### What was built

- **Q7 B.** The acid chloride attack is 0 where the water holds no strong acid after its bases. `Speciation` factors its
  netting out bit for bit (`baseIons`, `netStrongAcid`: the acid less the caustic, then less the base up to the rest);
  both `acidSidePh` forms use it. `CorrosionDigest` gains `strongAcid` (`netStrongAcid > 0`, set in
  `CorrosionStandard.digest`, false where there is no pH); `CorrosionLaw`'s ACID_CHLORIDE case needs it. The pH readings
  are unchanged. A digest built by hand with a pH (13 arguments) keeps `strongAcid = true`, so it reads the pH alone, as
  before.
- **The record.** `materials/reactions/hardness_in_water.json`, revision `hardness_in_water-r1`: uses `acid_chloride` 1
  and `hardness` 1.4115871717485122 (0.10009 / 2 / 0.035453, CaCO3 per two HCl), makes `salt` 1 (placement `same`), law
  `transfer` at once, window `free_water` required, sites vessel, heat_side and column_bottom, enthalpy `none`, no CO2.
  Modelled on `caustic_in_water`; settled after it (catalog order), so the caustic takes the acid first. Index line in
  `materials-index.json`; one `en_us.json` key.

### Counters [measured]

- Tag pass where acid meets hard water (`TagTransportTest` 16a), passes / factorizations / solves: no plan [1, 5, 12],
  without the record [1, 5, 12], with it [1, 5, 12]. The record adds no tag-pass work.
- Q7 B at a hot neutral wall: 453.15 K pH 5.3284, rate 0.4183 mm/y before, 0 after; 523.15 K pH 4.8982, 0.5917 mm/y
  before, 0 after. WP1's wall lines unchanged (2.5618 / 1.9445; 3.2623 / 1.1057).

### Selection and what ran [measured]

- `select --since ea70d168f` gave 1225 PICK lines: test 776 of 789, holdGates 12 of 12, columnGates 84 of 88,
  equipmentGates 18 of 44, with the fluidSolverRegression, GameTest and campaign steps due. Why: the record is a material
  file, and every class that loads `MaterialCatalog` reads it.
- On the main thread's decision (option B) the selection is treated like a FULL line. Ran: the 5 added or edited classes
  (`CorrosionStandardTest`, `SpeciationTest`, `MaterialReactionTest`, `ReactionsTest`, `TagTransportTest`),
  `CorrosionLawTest`, `IntegrityTest`, `ColumnPartsTest`, `FoulingAndWallTest`, `MaterialSelectionTest`,
  `MaterialsPageTest` and every `Desalter*` pick: 26 classes, 213 tests, 0 failures, 0 skipped. The due GameTest batches
  by name (`integrity_drum`, `integrity_material`, `integrity_repair_key`, `integrity_trim`, `integrity_fouling`): 5 of 5
  passed.
- Waits for the final lane: the rest of the 1225 lines (holdGates, columnGates, the other equipmentGates and test
  classes), the regression and the campaign steps.

### Moved references

- None. No existing assertion failed; no desalter test carries hardness (grep: 0), so the record moves no desalter value.
- One changed assertion: `MaterialReactionTest` required every record's source to name the solute batch; it now requires
  each record's own batch (this record names 2026-12-04-steam-generation, plan 3.1a).

### Decisions for the main thread

- **The draft's heater.** A saved draft's `Still{Heater:liquid}` now builds a burner on a shell boiler, as it builds an oil
  fire on a still. Reason: one heater field per draft, no payload or draft field added; the three names map one to one
  (solid, liquid → fuel, electric) and a still heater on any other form builds nothing. Alternative: a draft field of its own.
- **Bodies changed against "change no existing helper":** `WorldTopologyLedger.removeDesalter` and `removeBoiler` (book
  through `destroyedPlus`, results exact) and `Placement.placeVessel` (its body moved into a private overload that takes the
  boiler facts, null for every other vessel).
- **The hand list of run 4** (above) went beyond `select`'s picks.
- **Volume.** `EquipmentShape.volume()` gives the shell boiler 2:1 heads (πD³/12), as a drum; the drawn drum and the rating
  have flat plates. The fluid volume is D/(3L) larger: +13 % on 1.2 × 3 m and on 2.8 × 7 m (the GameTest's LOW_LOW 1.33 m³
  rests on it). Left as is for the look's package to decide the heads; a flat-plate case in `volume()` would remove the 13 %.
- **Not mine:** `FluidCheckpointCodecTest` fails on the merged tip (above).
- `kettle-steam`'s `DRUM_PRESSURE_HIGH` at 15 to 16 bar predates the merge: WP5's own record shows it.

### Open points

- Alkalinity is not in the Q7 B gate: the netting counts the caustic and the ammonia only. Acid below the water's
  bicarbonate alkalinity still reads at or under 5.5 when hot (110 mg/kg hardness at 180 °C: acid at 90 % of the
  alkalinity 6.03, at 99 % 5.12, attack active). It matters only between the mixing point and the first vessel, where
  the record removes the acid.
- Under B the rate steps from 0 to about 0.42 mm/y at any positive net acid on a hot wall; no smoothing added.
- No desalter world has hard wash water: the record is not exercised in a world.

## WP5 The kettle in steam service (2026-12-09, sub-thread of `steam generator works`, branch `claude/elated-maxwell-67d99e`)

Start commit `638cd8de6` (WP3 merged into the batch branch; the select base). Commits, in order:

| Commit | What |
|---|---|
| `8db9ee629` | the shape field `Service` (`REBOILER`, `STEAM_GENERATOR`) on `EquipmentShape`, saved by name, shape fields 20, corpus image `shapes-20.snbt`, `KettleDesign`'s datasheet line, `FORMATS.md`, `en_us.json` |
| `9655b169f` | the registration: a kettle in steam service registers its shell with boiler facts (`KettleHeat.boiler`), heater `PROCESS`, area `UnitRatings.tubeSurface`; `FluidWorldAuthority.UnitVessel` carries them |
| `8b5e0ec25` | `KettleHeat` (the source behind `BoilerOperation.Heat`), `BoilerCut.heatRead`, step 2's transit |
| `a9574b87e` | `KettleSteamTest`, `ExchangerRelayTest`'s scaled bath, the GameTest batch `kettle-steam` |
| `d2ff0ef7a` | three corpus tests strip `, service=REBOILER]` from a shape's toString (the selection's two failures); one left-out test's older strip |
| (this document) | this section and the README history line |

### What was built

- **The field.** `EquipmentShape.Service`, the record's last component; the 21-argument constructor reads
  `REBOILER`. Only a kettle takes a service other than `REBOILER`. The tag `Service` is written only when it is not
  `REBOILER`. An unknown name, or a service on another kind, reads a reboiler with a repair line. Room is left for
  WP4's `SHELL_BOILER` under the same number (the field is saved by name). No nozzle was added: FEED is the
  FEEDWATER (BULK 0), VAPOUR_OUTLET the STEAM (VAPOR 0), LIQUID_OUTLET the BLOWDOWN (LIQUID 0).
- **The registration.** `StructureRegistration.registerUnit` gives the shell `KettleHeat.boiler(area)`: no rating,
  heater `PROCESS`, delivery 10 bar, set 10.2 bar, the default TDS target, limit 1. `restateUnit` keeps the held set
  points and takes the drawing's area (a refresh lost the facts before). The shell keeps its
  `HeatUnit(KETTLE, SHELL, tubes)`: `EquipmentStructure.unitRecords`, the transit facts (the tube side holds the transit,
  its id the lower) and `Device` validation need it. With the four boiler valves, `PhysicalFluidTopology.unitVessel`
  takes the shell as a unit: it compiles no node and no pool.
- **The bath (`KettleHeat.read`, through `BoilerCut.heatRead`).** The tube side reads a `Partner` with a
  `Bath(T_sat, 1/(1/h_boil + R))`: the drum's temperature at its last cycle, and `R` the scale's resistance, which moves
  in 5e-5 steps (`BoilerLaws.resistance`). There is no partner before the first cycle, while the set is refused, while
  the drum is empty, and under `DRUM_PRESSURE_HIGH` or `BOIL_DRY`. The valve its control works is attached by
  `KettleHeat` (`coordinator.operation(side)`), since `ExchangerCoupling.reads` attaches it only when `ceiling > 0`.
  A bath is restated only when T moves more than 0.1 K, the film more than 1 % of itself, or the partner comes or goes.
  Each restatement is dated by its cycle's tick, read as of a slice's start (`Stated` log, 64 kept), and wakes the
  tube island through `movedAt` as of that tick.
- **The heat (`KettleHeat.give`, step 2).** The cycle takes `coordinator.transitAsOf(tubes, shell, tick)` signed into
  the drum and owes it back (`owe(tubes, shell, -due)`), as `ColumnOperation` and `Stills` do. No heat law and no
  `HEAT` boundary was added. The fired path and `FREE` are unchanged in code.
- **The order.** A cycle waits for the tube island through its tick (`KettleHeat.through`, in `BoilerOperation.due`).
  A tube slice from `s` waits until its drum has cycled through `s` (`KettleHeat.ready`, one clause in
  `BoilerCut.ready`). So what a slice reads and what a cycle takes depend on ticks only.

### Premise read (true: no fallback built)

`ExchangerCoupling.reads` asks `ports.heatRead` first. `PassiveStepSolver.couple` takes `pool = partner.pool()`, so a
`Partner` with a `Bath` plans with `ExchangerRelay.plan(side, stream, bath, read)`, the path a pool takes, with no
give-back. `ExchangerCoupling.booked` adds every `HEAT` boundary's −joule to the pair's transit, keyed by the lower
side identity. A unit-answered bath is therefore honoured, and the debit through `transitAsOf`/`owe` is exact.
`ExchangerRelayTest.aBathWhoseFilmHoldsAScaleMovesLessHeatByItsSeriesResistance` pins the bath path with a scaled
film.

### Recomputed targets [measured, `KettleSteamTest`]

The rig: a bundle 0.5 m over tubes 3 m (56.25 m²), a 300 °C stream at 120 bar and 2 kg/s, feedwater at 105 °C with
110 mg/kg of salts and of hardness, steam to 5 bar, blowdown to the ambient.

| Item | Plan | Measured |
|---|---|---|
| T_sat (table) at 10 / 17 bar | — | 453.11 K / 477.56 K |
| Tube outlet at 10 / 17 bar | the pinch | 453.11 K / 477.57 K |
| Duty at 10 bar | — | 1144420 W |
| Duty at 17 bar | — | 928985 W |
| Ratio 17 to 10 bar | "about 0.80", the linear `(T_in − T_sat)/(T_in − T_sat,10)` = 0.7963 | 0.8118, the share of the stream's enthalpy above T_sat (recomputed: 0.8118). The plan's linear form takes c_p constant; the liquid's c_p rises with its temperature, so the hot part of the curve holds more than its linear share |
| Steady duty | — | 1136888 W |
| Steam | the duty balance 0.4817 kg/s | 0.4820 kg/s |
| Blowdown | 110/(3000 − 110) of the steam | 0.01835 kg/s |
| Drum salts | 3000 mg/kg | 0.003000 |
| Bypass outlet | 523.15 K target | 523.16 K |
| Superheat (an exchanger on the steam line, 300 °C water at 1 kg/s) | superheated steam | outlet 571.62 K at 500619 Pa, T_sat 425.07 K: 146.55 K of superheat |

Every cycle's `transitAsOf(cycleTick)` is 0 to rounding after its take: the energy the stream gave is the energy the
drum gained.

### Measured counters

`KettleSteamTest`'s steady run: the tube island certified at tick 6076; `restated` 1, `woken` 1, `taken` 148. The
steady kettle restates its bath once (the first statement) and its tube island keeps its graph and certifies. The
outlet islands run uncertified (WP3's known engine behaviour, left alone).

### The GameTest [measured]

`KettleSteamGameTests` (batch `kettle-steam`, timeout 9000 ticks) places a minimum-size kettle in steam service through
the authority (`AssemblyGameTests.plant`): tubes from 300 °C at 120 bar into 119.5 bar, FEED from 105 °C at 20 bar,
VAPOUR to 5 bar, LIQUID to the ambient. It asserts that the shell's boiler is `PROCESS` on `tubeSurface`, that a
reading comes with steam and duty above 0, that the shell has no island, that the tubes do not hold, and that nothing
was overdrawn or clamped. It reaches `FluidWorldAuthority`'s boiler wiring and the `worker()` table path, which no
JUnit test reaches. Result: "All 1 required tests passed". Its log line: tick 1855, P 1610764 Pa, T 474.94 K, level
0.7177, steam = feed 1.2778 kg/s, duty 10859311 W, alarms `[DRUM_PRESSURE_HIGH]`, tubes SOLVING, `restated` 2,
`taken` 1.

### An open point for the main thread: the stream's duty is not capped

[read, `BoilerOperation` lines 230 to 232] A kettle's `S_cap` is `area × KETTLE_FLUX` (40 kW/m², WP3) over
`h_g − h_f(105 °C)`, so its release stops at that rate. The tube side's duty is the stream's (`ε C ΔT` on the bath),
not capped. In the GameTest the stream (an unthrottled 0.5 bar drop at 300 °C) gave 10.9 MW while the release held
1.28 kg/s (about 3 MW of steam). The drum rose to `P_high` and the bath was withdrawn (`restated` 2). The GameTest
ends at its first reading (`taken` 1), so it proves the wiring and the worker path, not a steady kettle in a world.
That the duty then goes on and off by cycle is [candidate], not measured. The totals stay exact and
`DRUM_PRESSURE_HIGH` shows. The steady gates (1.14 MW on 56.25 m², 20 kW/m²) are under the flux. `KETTLE_FLUX` is a
rating flux [cand] (plan section 1.3, "the heated surface at 40 kW/m²"), not a burnout flux: boiling water on a bundle
takes several times more before its film breaks down. The 10.9 MW is then the real duty of an unthrottled stream, and
the release cap is the model's limit. Options, for the owner:

- **A.** Leave it: the withdrawn bath acts as the relief; the player sees `DRUM_PRESSURE_HIGH` and throttles.
- **B.** The bath's film is capped so the duty cannot pass `area × KETTLE_FLUX`: one clause in `KettleHeat.cycled`. It
  holds the duty to the rating, which a real bundle does not; a cap at a burnout flux would need its own source.
- **C.** A `PROCESS` kettle's `S_cap` follows the duty taken in the last cycle, not the flux. The release then matches
  any stream; the drum's pressure then rises only as the steam line limits it.

Not built: each changes a law the brief or WP3 set.

### Hooks outside the brief's narrow scope

One clause each, all needed by the brief's design:

- `BoilerOperation.due` waits on `kettles.through` and calls `kettles.cycled` after each cycle;
- `decide()` calls `kettles.flush()`; `forget` calls `kettles.forget`;
- `BoilerCut.ready` adds `operation.kettles().ready(...)`;
- `StructureRegistration` registers and restates the facts;
- `FluidWorldAuthority`: `UnitVessel.boiler`, `boilers()` and `islandOf(id)` (the last two for the GameTest).

### Choices made, open to veto

- `BOIL_DRY` counts as no partner, as `DRUM_PRESSURE_HIGH` does: a dry shell moves no heat.
- A new kettle's delivery is 10 bar and its set 10.2 bar (the plan's reference header).

### Moved references

None. A reboiler kettle is unchanged: its shape has no `Service` tag and its shell registers no boiler. The corpus
images before `shapes-20` read as they did; the toString checks strip `", service=REBOILER]"`.

### Payloads and formats

Shape fields 20 (`FORMATS.md` row). The shape NBT carries `Service` through `EquipmentNetwork`'s structure payload
(`writeShape`) and the constructor's existing paths; no protocol number moved. No facts schema or state format moved:
the boiler facts are WP3's.

### Tests [measured]

Development runs, each a test added or edited, run by name: `EquipmentShapeCompatTest` 29/29 (`equipmentGates`),
`KettleSteamTest` 4/4, `ExchangerRelayTest` 6/6.

| Run | Code | Picks | Result |
|---|---|---|---|
| GameTests | `a9574b87e` | `runFluidGameTestServer -PfluidGameTestRunId=wp5-gt -PfluidGameTestBatches=kettle-steam`, `--max-workers=4` | "All 1 required tests passed" |
| selection | `a9574b87e` | `select --since 638cd8de6`: test 593/790, holdGates 7/12, equipmentGates 43/44, columnGates none, regression skipped; no FULL. `LanguageFilesTest` and `UnitTextTest` left out (the translation commit's) | 880 lines, `test holdGates equipmentGates`, `--max-workers=4`, the record init script: test 592 classes, 3788 tests, 1 failed (`SentDesignTagsTest.everyCorpusImageReadsAsItWasSaved`); holdGates 11 classes, 65 tests, green; equipmentGates 42 classes, 427 tests, 1 failed (`EquipmentLayoutGoldenTest.everyLayoutIsTheRecordedOne`); 10 min 19 s |
| by name | `d2ff0ef7a` | the two failed classes (edited) and two left-out tests near the change: `CrossflowEquipmentTest.constructorCorpusKeepsBuiltAndDormantConfigurations`, `EquipmentShapeCompatTest.anySavedValueReadsToAValidShapeOrARetiredKind` | all green: `SentDesignTagsTest` 6/6, `EquipmentLayoutGoldenTest` 6/6, the two left-out tests 1/1 each |

Both failures were the record's toString: the new last component (`, service=REBOILER]`) blocked each test's strip
chain of trailing defaults. `d2ff0ef7a` strips it first, as `EquipmentShapeCompatTest` does; no image changed. The
left-out constructor corpus test also failed before this batch [read: not run at the base], on
`, operatingPressure=0.0]` (shape fields 19, never stripped there; hidden by its `!`): it now strips that too. The per-class XMLs of the selection were replaced by the
by-name runs; the totals are the run log's.

### Left out

- The level volume is still `0.65 h` for every boiler; a kettle's bundle top is about 0.81 D (the advisor's note).
- No constructor or page UI to set the service (WP8, WP11); the boiler's `FluidView` (WP8).
- The open point above (the duty cap).
- ~~The bath log is held in memory only: after a load, a kettle's tubes read no partner until the drum's first cycle.~~
  Fixed by the follow-up below (the bath is rebuilt from the drum; a continuation gate covers both id orders).
- `EquipmentShape.withConnections` and `withDuty` rebuild through the 17-argument constructor, which drops the fields
  after it (`exchangerBypass`, `operatingPressure`, `feedRate`, `washRatio`, and now `service`); pre-existing. No kettle
  reaches them [read: `withDuty` only for `hasDuty()` machines, `withConnections` only on a drum].

### Follow-up: the main thread's two requests for WP6 (2026-12-09)

Commits `104674fc6`, `0672472e5`, `ff942d086` (code and gate), and this text.

- **One structure for "a cycle waits for its heat source".** `BoilerOperation.Heat` gains
  `default boolean through(long unit, Heater heater, long tick)`, true. `portsThrough` asks the drum's source once
  (`source(heater)`: `kettles` for `PROCESS`, else the source `heat(Heat)` set), after its port islands. The kettle's wait
  for its tube island moved from the clause in `BoilerOperation.due` into `KettleHeat.through` (now the override). WP6's
  column source implements `through`; WP4's fired sources keep the default. The bath's restatement stays where it was:
  `kettles.cycled` after each cycle in `due`. WP6 has two dispatch points to extend: `source()` and step 2's inline
  `PROCESS` test (unchanged).
- **The transit across a save and a load, either id order [measured].** The save keys the transit by the lower side
  identity and writes it into the lower-id side's `HeatUnit.transitJoule` (`withHeatTransits`); the load seeds it by the
  same key (`heatTransits()`, `FluidWorldAuthority` line 179). The shell keeps its `HeatUnit` as a boiler unit, so either
  side holds it: no fix was needed. The gate `KettleSteamTest.theTransitAndTheBathSurviveALoadWhicheverSideHasTheLowerId`
  saves as `capture` does (islands, then facts with the transits) at a tick where the tubes have booked past the drum's
  last cycle, and seeds the loaded transit by hand as line 179 does (the authority's own load of a kettle is not run):

  | Case | Transit saved | Lower-id side holds it | Loaded transit | Drum facts, cycle state | Rebuilt bath | Duty per cycle, 30 cycles | Drum water / energy |
  |---|---|---|---|---|---|---|---|
  | tubes' id lower | 4149640.4 J | yes, the other 0 | bit for bit; equal as of the next cycle | exact | 453.972339 K = the last cycle's | within 2.1e-6 | 1.0e-5 / 1.0e-5 |
  | shell's id lower | 568443.9 J | yes, the other 0 | bit for bit; equal as of the next cycle | exact | 453.972336 K = the last cycle's | within 2.2e-6 | 2.5e-4 / 2.5e-4 |

  The drums are held to 1e-3. The cause of their parting is a candidate, not read: an earlier save point (before
  `ff942d086` moved the saving world's start) gave 5.0e-4 with the tubes' id lower and 8.4e-7 with the shell's, so it
  follows the save point, not the id order or the transit's size. It shows in the first cycle after the load (a whole
  cycle's blowdown, about 0.018 kg/s, drawn in one world and not the other, with the feed's swing), then 0.0008 to
  0.003 kg/s of blowdown, while each cycle's duty agrees. Seen beside it: the islands certify differently after a load
  (certification evidence is not saved, WP3). An open point for the main thread (WP6 reads the same unit): which port
  decision flips at the first cycle after a load.
- **Found by the gate, fixed: the bath after a load.** The baths are state and not saved, so a loaded kettle's tubes read
  no partner and moved no heat until the drum's next cycle. `KettleHeat.ready` now rebuilds the bath where the log is empty
  and the drum holds its cycle state (`stated`): from the drum as it stands (`BoilerOperation.standing`, the closure of its
  contents on the steam table; contents and scale are facts and change only at a cycle), by `cycled`'s rules, dated at the
  last cycle. It equals the last cycle's reading (table). A new drum, or one loaded by facts, reads no partner until its
  first cycle, as before. `BoilerOperation.tableNow` asks for the table under the `cycling` guard: a table that comes in
  during a slice's readiness runs no cycle there (`tableIn`'s callback would have run `due()` inside the coordinator's
  readiness poll).
- **Moved references.** None: `KettleSteamTest`'s numbers are the WP5 ones (restated 1, woken 1, taken 148, certified at
  6076, duty 1136888 W, steam 0.4820 kg/s). The GameTest's first reading comes at a tick that differs from run to run
  (1855, 2101, 2459 over three runs of this package, the duty 10.86 MW in each, `DRUM_PRESSURE_HIGH` in each).
- **New `BoilerOperation` edits outside the file list:** `Heat.through`, `portsThrough`, `source`, `tableNow`, `standing`.
- **Tests.** `KettleSteamTest` 5/5 by name. `select --since 0672472e5`: test 24/790, the other tasks none, no FULL; run with
  the record init script without `KettleSteamTest` (passed on this code): 23 classes, 158 tests, all green
  (`BoilerOperationTest`, `BoilerCutTest` among them). GameTest `kettle-steam`: "All 1 required tests passed".


### Follow-up: the duty cap, choice C (2026-12-09, after the WP5 merge)

On the batch tip `7a5451791` (merged in, a fast-forward). Commits `a3fcea8e7` (code), `7ce2127c3` (gates), this text.

- **Built.** `BoilerOperation`: for a non-fired heater (PROCESS and COLUMN) the capacity `S_cap` is computed after step 2 on
  the duty the cycle just took (the heat its stream gave over the cycle just ended), so the drum raises steam at the rate its
  heat comes in. `area × KETTLE_FLUX` stands while the source gives none (before its bath is stated, withdrawn above
  `P_high` or dry), so the feed and blowdown bounds (2 `S_cap`, 0.1 `S_cap`) stand from the start. After a load the first
  cycle takes the saved transit, so it has a duty too. Fired heaters keep their rating. Nothing reads the capacity before
  step 2. `BoilerLaws.KETTLE_FLUX`'s comment states its new role.
- **The header that takes less [measured].** `KettleSteamTest.aHeaderThatTakesLessHoldsTheDrumAtItsHighPressureWithItsTotalsExact`:
  a 0.2 kg/s header under the 0.48 kg/s the 1.14 MW stream raises. The drum reaches `P_high` (1122 kPa) in 30 of 60 cycles,
  the bath withdraws there (the duty swings from 0 to 1.14 MW), the drum peaks at 1179 kPa (1.051 `P_high`: the alarm's
  cycle and the next still take heat booked before the withdrawal, about 1.5 cycles of duty, 2 K). The unit's water and
  energy close to 6.2e-15 and 3.9e-15 with the heat taken; every cycle took its whole transit.
- **The GameTest: not shown in the world.** The steam line's island (the `VAPOUR_OUTLET` line, island 24) holds from tick
  1574 in every run of this package, the WP5 ones too: "Package icheme:refinery holds no water: its ideal-gas data has no
  water record" (`NetworkPhaseEngine.basis`: the refinery package's network is dry for water vapour). The earlier runs
  ended at the first reading, before the steam account filled. With the line held, the account fills, the release stops
  and the drum stands above `P_high` (21 bar, feed and duty 0, cycle 5 on). The GameTest now logs 30 cycles and each line's
  island and status, and asserts the wiring only. Pre-existing and outside WP5 (a world's steam line on the refinery
  package): **an open point for the main thread**, before any boiler's steam is checked in a world.
- **The drum parting after a load, re-measured [measured].** On the tip that saves the islands' certification streaks and
  port reads: water 5.4e-8 (tubes' id lower) and 1.4e-6 (shell's id lower), from up to 5.0e-4. Not quite gone; the gate's
  tolerance moved from 1e-3 to 1e-5. The islands still certify differently after the load [read, the gate's line], and the
  saved world reads the bath its cycles stated last within the deadbands [candidate].
- **Moved references [measured].** `KettleSteamTest`'s steady run: the duty unchanged (1136888 W); steam 0.4820 to
  0.4818 kg/s (duty balance 0.4817), blowdown 0.01835 to 0.01830 kg/s, salts 0.003000 to 0.002999, the tube island
  certified at 6076 to 6147 (the feed and blowdown bounds tightened from 2 `S_cap` at 2.25 MW to 2 `S_cap` at 1.14 MW).
  The 10 to 17 bar ratio stays 0.8118; the bypass outlet 523.16 K; the superheat 146.55 to 146.52 K.
- **Tests.** `KettleSteamTest` 6/6 by name. `select --since 7a5451791` (the merged tip): test 25/791, the other tasks none,
  no FULL; run without `KettleSteamTest`: 24 classes, 170 tests, 1 failed:
  `SizingPageTest.theDoorFitsInEveryViewForEveryItemInChinese`, the key `gui.icheme.flowsheet.sizing.water_hardness` (WP9)
  with no zh_cn text: the translation commit's, not this change's. GameTest `kettle-steam`: passed (the wiring).

### Follow-up: the kettle's service in the constructor (2026-12-09, the main thread's request)

Plan 3.10: a kettle's service is a constructor choice. Before this, only the repair path set `Service`, so a player could
not build a kettle in steam service.

- **The row.** The constructor's KETTLE design shows a framed group "Service" right after its Size group, with two latched
  position keys, "Reboiler" and "Steam generator" (keys `service:REBOILER`, `service:STEAM_GENERATOR`). The hover says what
  each service does. No other kind shows the group. Renders: `tools/heat-gui-renders/GuiPrototypes.java`,
  `-Donly=equipment-constructor-kettle-` (both services, both themes, the scrolled end); the kettle's column is 332 px in
  a 170 px view and scrolls, as the other constructor pages do.
- **Saved as built.** `EquipmentConstructorBlockEntity.Design` appends `service` (default `REBOILER`); `shape()` gives the
  shape `withService(service)` for a kettle and `REBOILER` for every other kind, so a service chosen on a kettle and then
  carried to another kind builds a reboiler. The draft writes `Service` by name only when it is not `REBOILER`; an unknown
  name reads as a reboiler with the repair line `service <name> -> reboiler`. `landed` (Send to block) takes a kettle's
  service from the sent shape; `rebase` merges it as an edited field.
- **Wire: `icheme-41`.** `ConstructorPayload` appends `service` by ordinal, guarded by `Field.SERVICE`. `NetworkProtocol.VERSION`
  moved to `icheme-41` (pins in `EquipmentNetworkCodecTest`, `FluidPacketCodecTest`; `FORMATS.md` rows and paragraph).
  **Not reserved on main:** the main thread reserves it (COLLABORATION.md). WP4's constructor change is a payload change too
  and shares this number.
- **Send to block (WP9's file).** `SheetSizing.designs()`: a sheet's single kettle whose door is in steam service
  (`Sizing.steamService`) is sent with `Service.STEAM_GENERATOR`; a reboiler kettle and a column's member kettle are unchanged.
- **Files.** Kettle rows only: `ConstructorColumn` (`Design.service`, `service(...)` group, one `if` after the size group),
  `EquipmentConstructorScreen` (the `service` field and its `service:` action), four `en_us.json` keys
  (`gui.icheme.equipment_constructor.service`, `.hint`, `.reboiler`, `.steam_generator`). Shared, **merge risk with WP4**:
  the new last component of `EquipmentConstructorBlockEntity.Design` (every wither passes `service`; a 22-argument
  constructor keeps the old calls) and of `EquipmentNetwork.ConstructorPayload` (a 26-argument constructor keeps the old
  calls), `NetworkProtocol`, `SheetSizing.designs`, `GuiPrototypes` (`kettleConstructors`).
- **Gates.** `ConstructorColumnTest`: a steam kettle joins the width sweep; `aKettleChoosesItsServiceBesideItsSize` (both
  keys, the latch follows the draft, the group sits after Size, no `service:` key on other kinds).
  `EquipmentNetworkCodecTest.aKettlesServiceCrossesWithTheDraftAndBuildsInSteamService`: the round trip, a steam kettle
  through the sent-design tags, `landed`, the payload codec and `design(...).shape()` reads `STEAM_GENERATOR`; the draft
  tag, the repair, guarded writes; a drum with a steam service builds a reboiler. `SteamGeneratorUnitTest`: the sheet's
  steam kettle is sent as `STEAM_GENERATOR`.
- **Read, not run.** The press reaches the server: `ConstructorPayload.of` marks a field edited by comparing each `Field`
  getter on the import's base and the draft, so `SERVICE` needs no hand flag. The build keeps it: `EquipmentNetwork.build`
  → `constructor.vessel(design)` → `design.shape(facing)` → `EquipmentStructure.place(..., vessel.shape(), ...)`, and the
  shell writes `Service` (WP5's `writeShape`). No draft corpus image was added: the draft's tag is shape fields 20's
  `Service` under its own rule, as the desalter's draft `OperatingPressure` (shape fields 19) added none; the codec gate
  writes, reads and repairs it.
- **Stale, WP9's.** `SteamGeneratorSizing.kettleRating` says surface × `KETTLE_FLUX` is the rating "as the world registers
  it"; under choice C the world registers that only as the floor before a duty is taken. Not changed (WP9's file).
- **Tests [measured].** `select --since 1bebf5f0a`: test 445/791, holdGates 7/12, equipmentGates 24/44, no FULL (the
  protocol class loads widely); run without `LanguageFilesTest` and `UnitTextTest`: test 285 classes, 1836 tests, 8 failed;
  holdGates 11 classes / 53 green; equipmentGates 23 / 210 green. Mine, fixed in `48f7a5977` and run by name
  (ConstructorColumnTest 14/14, EquipmentNetworkCodecTest 20/20): the latched service key is inactive like every
  constructor position key (the gate expected it active); the slot sweep's design list lost its pairing; the material codec
  test's hand-written bytes lacked the service byte. `FormatsTableTest` ran against the table before its `icheme-41` edit;
  one row's value cell was missed, fixed; 1/1 by name. Left-out `CrossflowEquipmentTest.constructorCorpus…` (the
  `Design.toString` reader) 1/1 by name. Not this change's (no file of theirs touched): `SizingPageTest` and
  `SimulatorColumnsTest` (two) Chinese fits on WP9's flowsheet keys (`gui.icheme.flowsheet.door.*`,
  `tile.shell_boiler`, `sizing.water_hardness`; none of the four constructor keys is listed): the translation commit's;
  `FluidCheckpointCodecTest.aStateNamesItsTags…`: "hardness_in_water.json: uses[1].tag: unknown tag hardness, not a
  solutes record" (WP1's record against that test's catalog) [candidate: pre-existing on the batch tip, not baselined].

## WP9 Simulator units and sizing (2026-12-09, sub-thread `steam-wp9`, branch `claude/steam-wp9-ab9d00`)

Start commit `ea70d168f` (the batch tip; the `select --since` base). Commits, in order:

| Commit | What |
|---|---|
| `cc9f31861` | the units and rows: `SteamDrum`, `ShellBoilerUnit` (tile `shell_boiler`), the kettle's `service`, the towers' treatment, `SteamGeneratorSizing`, the `Limit` rows, the paths to `P_high`, the doors, tiles, Sizing page and English keys |
| `0907f70af` | the sheet's water hardness: `DesignBasis.waterHardness`, `WiredUnit.Utilities`, `SheetMetallurgy.designFouling` with the basis's hardness, `FORMATS.md` |
| `16c738112` | tests |
| `905f5be77`, `822de0ee3` | fixes from the selections (below) |
| `253785cf2` | after WP4 and WP5's merge (`9e066b0b7` merged in): a stream-heated kettle's capacity is its duty (choice C), its run check against the drum's bath, the shell boiler's heater on its door and in Send to block (below) |
| `443df502d` | after WP7's merge (`bd39dcc18` merged in): the towers' blowdown by `TowerLaws.steadyBlowdown`, the makeup's solids by `TowerLaws.tds`, the door's target within the world's 250 to 5000 mg/kg |
| `ce501ff75` | the advisor's review: a kettle in steam service sizes its tubes against the bath (`ExchangerSizing.Load.bath`), a drum that boils dry closes energy, no infinite `tds` reading; the corpus image `format-2-steam.json`; the tower on plan 3.8's numbers |
| (this document) | this section and the README line |

`cc9f31861` and `0907f70af` compile only together (the units read the hardness through `WiredUnit.Utilities`).

### Expected behaviour [calc, then measured on the game's model]

The reference boiler (plan 1.3, WP3's gates): 5 t/h of steam, the drum at 10.2 bar delivering 10 bar, feed at 105 °C,
the sheet's water at 110 mg/kg hardness and the intake's 110 mg/kg dissolved salts, target 3000 mg/kg.

- Blowdown law at steady state: `B = S f/(b − f)` = 1.3889 × 110/2890 = 0.05286 kg/s (3.81 % of the steam, WP3's gate
  0.038061); feed `F = S b/(b − f)` = 1.4418 kg/s.
- Heat: `S h_g(P_set) + B h_f(P_set) − F h_F` ≈ 3.26 MW on the steam tables (plan 3.6); the model's `h_g − h_f(105 °C)`
  is 0.4 % above the tables (WP3 correction (a)).
- Hardness: at steady state `F H = (B + κ S) c`, so the drum water holds c = 1.4418 × 110e-6/(0.05286 + 0.015 × 1.3889)
  = 2152 mg/kg (sludge included) and the scale grows at `κ S c` = 4.48e-5 kg/s = 0.161 kg/h.
- Hours to FOULED on A m² of heated surface: `FOULED ρ_s k_s A / ṁ` = 5e-4 × 2000 × 1 × A/0.161 = 6.2 A h (1 kg/m² of
  scale reads 5e-4 m²K/W).
- Capacity (WP3's law, `BoilerLaws.capacity`): `S_cap = rating/(h_g − h_f(105 °C))`; rated load `S_cap/1.2`. At 110 %
  design flow the steam is 5.5 t/h = 1.528 kg/s, so `S_cap` ≥ 1.833 kg/s, a rating ≥ 4.30 MW at 2347 kJ/kg: 5.6 MW on
  the plan's grid.
- Towers (plan 3.8): makeup `M = E + B`, blowdown `B = E f/(b − f)`; on the intake's 220 mg/kg of dissolved solids at the
  default 550 mg/kg, 2.5 cycles, `B = 2E/3`, `M = 5E/3`. The evaporation is the world's tower law (`TowerExchange.spray`,
  Merkel with a Lewis number of one), not the duty over `h_fg`: plan 3.8's 10 MW tower (two 8 m cells, 2 m fill, 239 kg/s
  from 308.15 to 298.15 K) evaporates 3.64 kg/s (about 89 % of the duty latent; the plan's 4.1 counted all of it), so
  B 2.43 and M 6.07 kg/s, as WP7's `TowerLawsTest` measures [measured on the sheet, `planThreeEightsTowerAgreesWithTheWorld`].

### What was built
- **`SteamDrum`** (`science/flowsheet/unit`, new): the boiler unit's cycle averaged out, on the sheet's model. Steam at
  `h_g(P_set)` throttled to the delivery pressure (Q1 B), blowdown at `h_f(P_set)` at the delivery pressure; salts are
  `dissolved_salts` + 1.648 Cl (plan 3.1; hardness precipitates); hardness to sludge and to scale with κ. Two forms: fired (the
  feed sets the steam, `(b − f)/b` of its water; the heat is the answer) and heated (a kettle: mass and energy set steam and
  blowdown from the feed and the heat; a short feed reads `steam_generator.tds_high`, all boiled `steam_generator.boils_dry`: the steam then takes the feed's
  enthalpy and all the heat and leaves superheated, so energy closes).
  Other compounds pass with the steam (Q6 A, notice). A water stating no tags is the sheet's water (the basis's hardness, the
  intake's 110 mg/kg salts); outlets carry tags only where the feed states them. Saturated properties are stated as
  `BoilerTable` states a row (no table build on the sheet: the table's per-model cache is the world's).
- **Tile `shell_boiler`** (`ShellBoilerUnit`): `feed` (required, a utility port), `steam`, `blowdown`. A feed of water alone
  from the sheet's edge is set to the door's `steam` (5 t/h by default), as the level law sets the world's feed. Door:
  `delivery` (10 bar), `pressure` (the drum's set, delivery + 0.2 bar to 101 bar), `tds` (500 to 5000 mg/kg, 3000).
- **The kettle in steam service:** the kettle tile's `service` (`reboiler` default, `steam`). In steam service the shell is
  the drum (`gas` the steam, `liquid` the blowdown), the tubes' outlet target gives the heat, and an edge feed is set by
  `SteamDrum.feedForHeat` to carry it at the law's blowdown. Only the tubes' outlet target (area is refused: the world's
  bath read belongs to sizing).
- **Towers:** a `tds` target (550 mg/kg) on both tiles; readings `makeup`, `blowdown`, `cycles` (drift left out).
- **Sizing** (`SteamGeneratorSizing`, new; `Limit`): `BOILER_CAPACITY` (Must, design steam within `S_cap`), `BOILER_RATED`
  (Should, within `S_cap/1.2`), `BOILER_BLOWDOWN` (Must, within `0.1 S_cap`), `BOILER_SCALE_LIFE` (Should, hours to FOULED at
  least the 500 h corrosion year, where the heated area is known), `TOWER_CYCLES` (Must, above 1). The shell boiler's size is
  its rating on WP4's drums (each diameter at its default length, 0.44 to 13.3 MW; `shape()` the least drum that holds it, its
  heated area the rating over 26 kW/m², so `BOILER_SCALE_LIFE` reads on it). A kettle in steam service rates its tubes against
  the bath at its set (saturated water, the world's read) with the drum's scale at FOULED, and adds the drum rows on the duty it
  takes at design flow: under the owner's choice C a stream-heated drum's `S_cap` is `Q/(h_g − h_f(105 °C))`, so it has no
  rated-load row (its spare is its surface's) and `BOILER_CAPACITY` reads red only for a feed hotter than 105 °C, as the
  world's drum then holds steam back. Feedwater paths (`PathWalk`) end at `P_high`, 1.1 times
  the set; the shell boiler starts its outlets' paths.
- **The sheet's water hardness:** `DesignBasis.waterHardness` (default 1.1e-4), the Sizing page's fourth basis entry
  (mg/kg), saved as `basis.water_hardness` only where it differs from the intake's; the water sides' design fouling and the
  drums read it.

### Decisions taken (open to the parent's veto)
- **Boiling dry (WP2's gap):** the sheet still has no boiling-dry rule; a once-through boiling coil designs on 0. The
  steam generator is always a drum: its scale is a mass (κ), never WP2's once-through cap. The kettle in steam service
  designs its drum side at FOULED (5e-4 m²K/W), not at the cap (0.002, ten times the boiling film's 2e-4): it holds its
  duty until its wall reads FOULED, and `BOILER_SCALE_LIFE` tells when that comes (6.2 h per m² on the reference water: the
  plan's 505 h needs about 81 m²). Open to veto: mirror `boilsDry` on the sheet (a moved reference for once-through coils).
- **The towers' dissolved solids count the hardness** (confirmed by the main thread, 2026-12-09; WP7 builds the world's law
  the same): in a basin nothing boils, so the makeup's 220 mg/kg (110 + 110) gives plan 3.8's 2.5 cycles at 550 mg/kg. The
  boiler's salts exclude it (WP3, precipitated).
- **The sheet's water has the intake's salts** (110 mg/kg) beside the basis's hardness: the only setting is the hardness.
- **Untagged feed, untagged outlets:** a drum fed water that states no contents writes untagged steam and blowdown (a null
  is never a computed set); downstream they read as the sheet's water.

### Tests [measured]
| Run | Code | Picks | Result |
|---|---|---|---|
| 1 | `16c738112` | `select --since ea70d168f`: test 436, holdGates 7, equipmentGates 14 classes (602 lines, `LanguageFilesTest` and `UnitTextTest` left out); no FULL | holdGates 53/53, equipmentGates 159/159; test 2914, 10 failed: my test wiring (2), `FlowsheetFileTest` (2: the basis wrote `water_hardness` always; now only off the intake's), `FlowsheetPaletteCoverageTest` (2: the tile before its kind; the towers' new entry), the missing `port.blowdown` key, and three Chinese gates |
| 2 | `905f5be77` | `select --since 16c738112`: 541 lines | test 2606, 4 failed (the kettle's readings live on `E/shell`, and the three Chinese gates); holdGates 51/51, equipmentGates 159/159 |
| 3 | `822de0ee3` | `select --since 905f5be77`: test 149, holdGates 7 classes | test 1197, 3 failed (the three Chinese gates); holdGates 53/53; `SteamGeneratorUnitTest` 10/10 |
| 4 | `ce501ff75` less one test line | `select --since 822de0ee3`: test 284, holdGates 39 lines (`LanguageFilesTest` left out); no FULL | test 1755, 4 failed (the three translation-gated gates, and my new tower test's sign: the sheet reads a tower's duty negative); holdGates 53/53 |
| 5 | `ce501ff75` | `SteamGeneratorUnitTest` (the edited test class alone) | 12/12 |
| 6 | `253785cf2` (batch tip `9e066b0b7` merged in) | `select --since 9e066b0b7`: test 294, holdGates 39 lines (`LanguageFilesTest` left out); no FULL | test 1829, 3 failed (the three translation-gated gates); holdGates 53/53 |
| GameTest | `253785cf2` | `runFluidGameTestServer -PfluidGameTestBatches=shell-boiler` (select called the fluid GameTest step due) | 1/1 passed; the run logs 29 `fluid_presentation device=1 status=FAILED` lines ("the view could not be presented at its bucket") from WP4's test, which passes. The `simulator` batch lives in the column namespace (`columnGameTestServer`, no batch filter) and was not run; no stamp written for a one-batch run |
| 7 | `443df502d` (batch tip `bd39dcc18` merged in) | `select --since 253785cf2`: test 844, holdGates 65, equipmentGates 76 lines (`LanguageFilesTest` left out; most from the merge's 76 files); no FULL | test 4057, 3 failed (the three translation-gated gates); holdGates 103/103, equipmentGates 426/426. Select also called the GameTest step (`CoolingTowerGameTests`, WP7's) and the campaign (`BoilerOperation`) due: neither run here (PICK lines only), for the final lane |

- Translation-gated (accepted by the main thread; WP11's translation commit closes them):
  `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, `everyPanelAndPageColumnFitsInChinese` and
  `SizingPageTest.theDoorFitsInEveryViewForEveryItemInChinese`. Their fit checks pass; only the last assertion fails, on the 33
  new `gui.icheme.flowsheet.` keys `zh_cn` lacks: `sizing.water_hardness`, `sizing.boiler_rating`, `sizing.size.shell_boiler`,
  `limit.boiler_capacity`, `limit.boiler_rated`, `limit.boiler_blowdown`, `limit.boiler_scale_life`, `limit.tower_cycles`,
  `tile.shell_boiler`, `port.blowdown`, `door.group.service`, `door.group.drum`, `door.group.drum_readings`,
  `door.group.treatment`, `door.delivery_pressure`, `door.drum_pressure`, `door.tds_target`, `door.steam_target`, `door.steam`,
  `door.feedwater`, `door.blowdown`, `door.makeup`, `door.cycles`, `door.drum_tds`, `door.feed_hardness`, `door.scale_growth`,
  `door.option.reboiler`, `door.option.steam`, `cooling_tower.tds_target`, `steam_generator.feed_salts`,
  `steam_generator.boils_dry`, `steam_generator.tds_high`, `steam_generator.other_compounds`.
- New: `SteamGeneratorUnitTest` (12; with a drum fed short that boils dry and closes energy, and plan 3.8's tower): the shell boiler's feed, blowdown share 0.038062, drum at 3000 mg/kg, mass and energy
  closed, 3.26 MW within 1 %, scale 0.161 kg/h; the sheet's hardness (0 and 220 mg/kg); a fixed feed sets the steam; a feed at
  the target refused; a tagged water's quality; the kettle in steam service (energy closed, the law's blowdown, its sizing
  rows); the tower (2.5 cycles, B = 2E/3, M = 5E/3, `TOWER_CYCLES`); the boiler's Auto 5.6 MW, red at 1.4 MW, yellow at 4.2 MW;
  the scale life; the file round trip and an old file.
- Gates edited: `SizingCoverageTest` (a sample; the rating has no kind until WP4), `SimulatorColumnsTest` (the shell boiler,
  the induced tower and a steam kettle's doors), `FlowsheetPaletteCoverageTest`.
- `select` called the GameTest step due (`FlowsheetCompiler`, `SizingFactsFile`); not run here (no GameTest places a sheet
  boiler): for the parent's build thread.
- XMLs kept in `tmp/wp9/run1-xml/` to `run4-xml/`.

### Moved references
None. A new corpus image, `compat/flowsheet/format-2-steam.json` (a shell boiler, a `SHELL_BOILER` size with a later
field, a basis `water_hardness` of 250 mg/kg), writes back whole (`FlowsheetFileTest`). At the default basis the design fouling reads 110 mg/kg as before (110/110 is 1.0 exactly); a reboiler's pool stays
at 0; the corpus sheet images write back unchanged (`FlowsheetFileTest`).

### After WP4 and WP5's merge (`253785cf2`)
- WP4's sizes, shape and heated area were wired into `SteamGeneratorSizing` by the WP4 merge (Auto on the reference boiler:
  the 2.8 by 7 m drum, 5.603 MW). Added here: the shell boiler's door `heater` (`solid` default, `liquid`, `electric`, the
  batch still's names and keys; an unknown name refused, `ShellBoilerUnit.heater`), which `SheetSizing.designs` sets on the
  sent shape (`withBoilerHeater`: grate, fuel burner, elements). The sheet's heat is the answer whatever heats the drum; no fuel
  or power reading (the heaters' efficiencies stay the world's).
- WP5's `Service` in `SheetSizing.designs`: checked, a steam-service kettle is sent as `STEAM_GENERATOR` (asserted in
  `aKettleInSteamServiceRaisesSteamFromItsTubesHeat`).
- Choice C: `SteamGeneratorSizing.kettleRating` (surface × 40 kW/m²) replaced by `kettleRows(load, duty, area)` on the design
  duty; the run's check (`ExchangerUnit.bath`) now reads the tubes against the drum's bath at T_sat through the clean boiling
  film (5000 W/m²K), not the subcooled feed's curve. `ExchangerRating.Side.bath` is shared with sizing's `Load.bath`.
- After WP7's merge (`443df502d`): `CoolingTowerUnit.treat` calls `TowerLaws.steadyBlowdown(E, b/f)` (`E/(N − 1)`, the same
  as the copy it replaces), `makeupSolids` calls `TowerLaws.tds(hardness, 110 mg/kg, 0, 0)`, the default target is
  `TowerLaws.TDS_DEFAULT`, and a door target outside `TDS_MIN` to `TDS_MAX` (250 to 5000 mg/kg) is refused, as the world's
  fact is. Plan 3.8's tower still reads E 3.64, B 2.43, M 6.07 kg/s.
- WP6's pumparound kettle on the sheet: not in this brief.
- No code guide update (WP11's); `simulator-units.md` and `simulator-sizing.md` need the tile, the service, the rows and the
  basis entry.

## WP8 Control system and the page (2026-12-09, sub-thread `steam-wp8`, branch `claude/steam-wp8-b09171`)

Start commit `ea70d168f` (the batch tip with WP1, WP2, WP3 and WP12; the `select --since` base). Commits, in order:

| Commit | What |
|---|---|
| `d082f8361` | the output kinds `BOILER_PRESSURE`, `BOILER_TDS`, `BOILER_LIMIT`, `TOWER_TDS` and their plans into `BoilerCut.Plans` |
| `31eacd454` | the inputs (group `BOILER`, the tower's `tds`) and the view (`FluidView.Boiler`, `FluidView.BoilerHeld`, `BoilerView`, `ViewBuilder.boilerView`) |
| `8c44a0074` | the page (`BoilerColumn`, `FluidDeviceScreen`), the edit path (`FluidNetwork.BoilerSets`), `BoilerCut`'s sets in force as static functions, the render sheets |
| `716853aca` | tests |
| `b714e55af` | two test fixes after run 1 (below) |
| `3de72bdc0` | the alarm channels' role back to `ALARM:<name>`; a pressure of 0 shown as none; `BoilerViewTest`, `BoilerSetsTest` |
| (this document) | this section and the README history line |

### What was built

- **Handles** (`ControlOutput.Kind`, appended): `BOILER_PRESSURE` (Pa), `BOILER_TDS` (kg/kg, `Dimension.FRACTION`; SI on
  the wire, the page shows mg/kg), `BOILER_LIMIT` (0 to 1), `TOWER_TDS` (kg/kg). All four are `setpoint()`: a plan over
  the saved fact, no band (`ControlPlans.commit` keeps them in `setPlans` as the desalter's). `ControlLaw.write`: a drum
  set and a target above 0, a limit clamped to 0 to 1; their bounds on the unit at their read (`BoilerCut`, from WP3: the
  drum set between the delivery plus 0.2 bar and the stored set, the target clamped to 500 to 5000 mg/kg).
  `ControlOutputs.Sets` gains `boiler`, `fired`, `tower`: a boiler's drum offers the drum set and the target, a fired or
  electric drum also the limit. `HoldLaws` lists them with the other set points (no native hold).
- **Plans wiring** (`FluidWorldAuthority`, WP5's file, the only lines added): six lines after the desalter's
  `controlPlans`, `boilers.controlPlans(new BoilerCut.Plans(){...})`, each kind read through the existing
  `plan(id, kind)`.
- **Inputs** (`BuiltInInputs.boiler`, group `BOILER`): `drum_level` (m, % of the drum's height second), `drum_pressure`,
  `delivery_pressure`, `tds` (kind COMPOSITION, kg/kg: the simple loop form never regulates on it), `steam_flow`,
  `blowdown_flow`, `feed_flow`, `firing` (W, fired and electric only), and `alarm_<name>` for the heater's alarms
  (`boilerAlarms`: the drum's five always; `NO_FUEL`, `FLAME_OUT` on fuel and solid; `NO_POWER` on electric), role
  `ALARM:<name>` as every unit's (`ControlAlarms` lists a console's alarms by that prefix), answered from the drum's
  page in `read`'s alarm branch. Each
  reads the drum's published page (`boilerReading`): the last publication's values; before the first cycle every
  channel but the delivery pressure (a fact) reads 0 and unavailable. `ControlHosts.inputs` offers the group on the
  equipment binding's host where its first node is a cut boiler, else on the drum's own data port. One set for every
  boiler kind: it keys on `BoilerCut.cut(registration)`, not on the shape.
- **View.** `FluidView` gains a nullable `boiler` (`FluidView.Boiler`: heater, delivery, stored set, `P_high`, stored
  target and limit, the drum's height and level set; the last cycle's pressure, temperature, level, steam, feed, blowdown,
  firing, dissolved solids, hardness, metal temperature; the saved scale, its load and resistance; the alarms; `held`).
  `ViewBuilder.boilerView` builds a cut boiler's view, as `unitView` the desalter's: no state (the drum is no node), its
  nozzles' samples and outlets, a `Tank` with the drum's pressure, the wall. `BoilerCut.held` gives what the plans hold.
- **Page.** `BoilerColumn` (no Minecraft classes): Controls (Delivery pressure, Drum pressure set, Dissolved solids
  target, Firing limit on a fired or electric drum), each with "Controller: <value>" while a plan holds it; then Drum,
  Drum water (with the conductivity from `TagUnits.CONDUCTIVITY_PER_TDS`), Flows (in the player's flow unit) and Scale.
  `FluidDeviceScreen` shows it on the Overview of any device whose view carries a boiler page, then the safety valve and
  the Corrosion; the entries are sent with Apply as `FluidNetwork.BoilerSets`.
- **Engine schedule.** The edit is the existing queued device edit (`queueDeviceSettings`, applied at its drain), merged
  field by field (`mergeBoiler`), so the page shows it pending and keeps taking input; the server checks each range
  (`FluidNetwork.boilerSets`) and a fitted safety valve; a change of the delivery or the set is a registration revision,
  which recompiles the ports (WP3's rule). A plan moves only the cycle's set (`BoilerCut.drumSet/tdsSet/limitSet`, now
  static functions of the plans); the saved facts never move (`ControlSystemTest`).
- **For WP10's tutorial (the main thread's addition).** `FluidView.Boiler.pressure()` (the drum's pressure, Pa),
  `setInForce()` (the drum set in force, Pa: a controller's plan where one holds it, else the stored set) and
  `steamRate()` (kg/s; null before the first cycle), all the last publication's, for WP10's trigger in
  `FluidNetwork.deliver`. The page's help tour `fluid_device.boiler` in `tours.json` (seven stops, the most a tour takes:
  the title, the figure, the glass, the Readings key, Controls, Drum water, the status), `DeviceTour.Layout.BOILER`
  (appended), chosen first after a boundary so a kettle's exchanger page takes it too; its seven lines
  `tutorial.icheme.tour.fluid_device.boiler.1` to `.7` beside the desalter's. `DeviceTourTest` samples a fired drum and a
  kettle.
- **`BoilerCut` methods changed (WP5 and the certification follow-up edit this class).** `drumSet(long, FluidDeviceSpec)`,
  `tdsSet(long, FluidDeviceSpec)` and `limitSet(long, FluidDeviceSpec)` now delegate to new static
  `drumSet(Plans, long, FluidDeviceSpec)`, `tdsSet(Plans, long, FluidDeviceSpec)` and `limitSet(Plans, long, FluidDeviceSpec)`
  (same arithmetic); new static `held(Plans, long, FluidDeviceSpec)` gives the page's `BoilerHeld`. Nothing else in the
  class changed (one hunk, at the old instance methods).
- **Page layout (the main thread's review).** The empty right part of the earlier sheets was the render tool's omission:
  every vessel Overview draws the shared composition glass there (`VesselOverview.layout`: readings, figure, glass), and
  the game draws it for the boiler too. The tool now draws it (`drawBoilerComposition`). The pane's units now stand on
  one line: `BoilerColumn.aligned` gives every group one 36 px unit slot (`UNIT_WIDTH`, for mg/kg, µS/cm, kg/m²,
  m²K/kW) where the vessel Overview's shared 24 px slot broke them at the slash; `BoilerColumnTest` asserts every unit
  fits its slot at every width. The fouling resistance reads in m²K/kW, as the exchanger, furnace and cooling
  Overviews show it (it read 0.0 in m²K/W). The firing limit lies under the fold at 464 by 254: the door scrolls, as
  the desalter's does (its Readings group starts under the fold); the labels stand above their boxes because "Dissolved
  solids target" does not wrap to two lines beside a box, as before this change. Pressures keep the form's number
  (`PressureUnit.number`, as the desalter and `DeviceMeters`): a one-decimal format would read 1.0 MPa for both 10.0
  and 10.2 bar.
- **The drum's contents on the page (the main thread's choice B, 2026-12-09).** The drum is no island node, so its view
  published a tank and no `State`: the figure drew an empty drum at 0 m and the inventory card read 0 kmol. Now
  `BoilerView.of` puts the unit's contents (`BoilerUnit.contents()`, mol per component) on the page as
  `FluidView.BoilerInventory`, the water split into liquid and steam by the cycle's closure (`BoilerOperation.Reading`
  `liquidMass`, `vapourMass`, appended), every other component in the liquid; `ViewBuilder.boilerView` adds the drum
  water's hardness, total dissolved solids and conductivity as the view's `Contents` (WP1's fields, the inventory card's
  Contents). The client builds the drum's state from the page (`FluidView.Boiler.drumState`: the water at the level's
  volume, the steam above) for the figure and the inventory card (`VesselOverviewData.inventory`, used by
  `VesselOverviewData.view` and `FluidDeviceScreen`'s inventory card). No island `State` is published: no `state()`
  reader sees the drum. `BoilerViewTest.thePageCarriesTheUnitsContentsSplitByTheClosure` checks the page's moles against
  the unit's (whole to 1e-12, the split to 1e-9) and the state built from them.
- **A defect found on the way.** `FluidView.withIntegrity` built the view through the 29-argument constructor, which
  leaves out the boiler: `boilerView` calls it after `withBoiler`, so every boiler with a wall reading lost its page.
  It passes the boiler now (the test above checks it).
- **The desalter, the other cut unit:** its view publishes its unit's `State` (`ViewBuilder.unitView`), so its figure
  and inventory card read its contents; it has no empty card.
- **The kettle in steam service (after WP5's merge, `795d9bec4`; the main thread's option a).** The shell's
  registration is a RESERVOIR with boiler facts (heater PROCESS), so `ViewBuilder.view` sends it to `boilerView`, and the
  shell's block opens it (`placeUnit` binds the pool record). The screen leads with the boiler page; `BoilerColumn` leaves
  out the firing limit, the firing and the metal temperature for PROCESS. A player who built a kettle sees a kettle:
  `boilerView` now attaches the pool's heat record (`ViewBuilder.poolHeat`: unit KETTLE, side SHELL, the tubes' heat at
  the last cycle, `Reading.firing`; the tubes' ports by `HeatPresentation.complete`, the shell's from its nozzles'
  samples by `ViewBuilder.poolPort` under the roles FEED, VAPOUR_OUTLET, LIQUID_OUTLET), so the screen picks
  `ProcessOverviewData.kettle()`. On the shell's page the tube nozzles stay off, as on any kettle's pool page (the tubes
  have their own page). The shell's nozzles are named for a boiler where the view holds one
  (`ProcessOverviewData.view`): Feedwater (caption Water), Steam (Steam), Blowdown (Drain), in place of Feed, Vapour
  outlet, Liquid outlet. The pool's fill reads the drum's contents (`ProcessOverviewData.inventoryTank` takes
  `VesselOverviewData.inventory`). Methods touched: `ViewBuilder.boilerView` (the heat record, the shell ports),
  `ViewBuilder.poolHeat` and `ViewBuilder.poolPort` (new), `ProcessOverviewData.view` (the names, the fill's state),
  `ProcessOverviewData.inventoryTank` (a state argument). `BoilerViewTest.aSteamKettlesShellPortsTakeThePoolsRoles`
  checks the roles and signs; the `boiler-kettle` sheets draw the kettle (light, dark, minimum).
- **The shell boiler (after WP4's merge, fast-forward to `9e066b0b7`).** A shell boiler is a cut boiler unit, so it has
  the page and the channels for its heater: the firing limit, the firing, the metal temperature and the alarm channels
  (`ALARM:<name>`: NO_FUEL and FLAME_OUT for SOLID and FUEL, NO_POWER for ELECTRIC; WP4 raises NO_FUEL and NO_POWER,
  nothing raises FLAME_OUT yet). WP4 left the page without what each heater fires with; added as display data,
  `FluidView.Boiler.supply` (`BoilerSupply`, appended, nullable), built in `ViewBuilder.supply`:
  - SOLID: the slot (`stillFuel`, which `StillFuelInventory` serves for a solid boiler) as the still's: item id, count,
    one item's heat, and the burning item's heat left (`BoilerUnit.heatLeft`). The page's Fuel group follows Controls:
    Load and Take out (the still's keys `still_fuel:load`/`unload`, whose server action serves the boiler's slot through
    `EquipmentShellBlockEntity.fuel`), the item, Items, Fuel left (the heat over the last firing over 0.75).
  - FUEL: the fuel flow at the last cycle's firing (`BoilerOperation.fuelFlow`, new: the heater's `Heat.fuel`), under
    Flows in the player's flow unit.
  - ELECTRIC: the store's energy (`ElectricStores.fieldJoules`), under Flows in MJ.
  New English keys `boiler.fuel_flow`, `boiler.stored_energy`, `boiler.fuel_left.hint` (beside `boiler.firing`); the
  still's Fuel keys reused. `BoilerColumnTest.eachHeaterShowsWhatItFiresWith`; the pane gate sweeps SOLID too. Renders
  `boiler-solid`, `boiler-fuel`, `boiler-electric` (each with `-minimum`), `boiler-solid-tall`, `boiler-electric-tall`;
  the render tool now draws a column's push buttons.
- **Tower (after WP7's merge, fast-forward to `bd39dcc18`).** `TOWER_TDS` on WP7's `TowerCut`:
  - The plan: `TowerCut.Plans` (new, `tds(id)`, NaN for none), wired in `FluidWorldAuthority` as the boiler's. The cycle's
    target is `TowerCut.tdsSet` (a plan clamped to 250 to 5000 mg/kg, else the saved `towerTarget()`, a saved 0 the
    default 550); `TowerCut.held` is the page's controller line. The saved target never moves.
  - The handle host: handles sit on the equipment's binding host, node 0, and a tower's basin (or a kettle's shell) can be
    a later node. `ControlHosts.unitRecord` (offer the unit's handles on the equipment host) and `ControlHosts.unitHost`
    (read a unit's plans from the equipment host) find it through the binding's nodes. Before this, the boiler handles
    only worked where the drum was node 0: a kettle offered none. Found here, fixed for both.
  - The channel: `ControlHosts.inputs` offers `towerTds(host, basin)` at the basin node of each tower; `BuiltInInputs`
    reads the published `view.tower().water().tds()`.
  - The view: `FluidView.Tower.water` (`TowerWater`, appended, nullable: target, held, tds, makeup, blowdown, alarm
    names), built in `ViewBuilder.towerWater` from `TowerCut`'s sample, rates and alarms.
  - The page: the tower Overview's Water treatment group above the live rows, after the fan tower's Control (`CoolingOverview.rows`, new overload with
    `WaterControls`): Blowdown target (an editor's entry, else its meter, mg/kg), the controller's line, Dissolved solids,
    Makeup, Blowdown, then the alarm lines in red. The entry is first, so alarms never move it. Both drafts show Apply.
  - The edit: `FluidNetwork.Controls.towerTds` (appended, nullable), merged field by field; `FluidNetwork.towerTds` checks
    250 to 5000 mg/kg and keeps a saved 0 when the default comes back. Queued with Apply like the other set points; no
    wait on an engine update. A natural-draft tower's form ends at the target (`FluidNetwork.towerTdsOnly`): its form
    carries the passive tower, which the fan control's edit refuses (found in review, before any run of it).
  - Threads: the cut's cycle (`TowerCut.decide`, from `IslandCoordinator.tick`, `owned()`) and the hosts' bindings are
    both on the server thread. `unitHost` reads the hosts' `aliases` first (node to host), then the bindings.
  - New English keys: `device_field.tower_tds` (+ hint) beside `device_field.boiler_tds`; `overview.cooling.water_treatment`,
    `dissolved_solids`, `makeup`, `blowdown` (+ hints) beside `overview.cooling.basin_fill`.

### Payload changes (display-only or edit form; no protocol number, the constant untouched)

- `FluidView` (live JSON): the appended nullable `boiler` record, with `BoilerHeld`.
- `FluidView.Boiler`: the appended nullable `supply` (`BoilerSupply`: `fuel`, `fuelCount`, `fuelEnergy`, `burning`, `fuelFlow`,
  `stored`). Display only.
- `FluidView.Boiler`: the appended nullable `inventory` (`BoilerInventory`: `liquid`, `vapour`, mol per component on
  the world list); a boiler's view now carries `contents` (`FluidView.Contents`: `waterHardness`, `waterTds`,
  `waterConductivity`). Display only.
- `FluidNetwork.Controls` (the edit form JSON, both ways): the appended nullable `boiler` (`BoilerSets`: delivery, set,
  tds, limit).
- `FluidView.Tower`: the appended nullable `water` (`TowerWater`). Display only.
- `FluidNetwork.Controls`: the appended nullable `towerTds` (kg/kg). Edit form.
No saved format changed: no facts or state field, no shape field (state 57 and shape fields 20 untouched). The tower's
target is WP7's `FluidDeviceSpec.towerTds`.

### Moved references

None: no solver, law or cycle code changed; `BoilerCut`'s sets in force moved into static functions with the same
arithmetic.

### Premises read

- `BoilerCut.Plans` existed from WP3 with NaN defaults; the cut reads it at each cycle (`drumSet`, `tdsSet`, `limitSet`).
- The desalter's control path (`ControlPlans.setPlans`, `ControlLaw` read-back, `FluidWorldAuthority.plan`) serves any
  `setpoint()` kind without a band.
- A boiler drum had no view: `ViewBuilder.view` sent an island-less RESERVOIR to the plain islandless view.
- The edit path: `FluidNetwork.edit` queues the form (`queueDeviceSettings`); WP3 left the drum set's edit to WP8.

### Tests

| Run | Code | Picks | Result |
|---|---|---|---|
| run 1 | `716853aca` | `select --since ea70d168f`: 771 lines, no FULL (test 525 classes and 175 left-out exclusions, holdGates 8 classes with their nested ones and 20 exclusions, equipmentGates 23 classes and 18 exclusions); `LanguageFilesTest` and `UnitTextTest` left out (the translation commit's) | `test` 3316 tests, 2 failed; holdGates 11 classes, 65 tests green; equipmentGates 23 classes, 209 tests green |
| run 2 | `b714e55af` | the two edited test classes by name: `ControlOutputsTest`, `ControlSystemTest` | 2 classes, 51 tests green |
| run 3 | `3de72bdc0` (before the last test edit) | `select --since b714e55af`: test 75 lines, no FULL | 478 tests, 1 failed: `BoilerViewTest.anEmptyDrumsCycleShowsNoPressure` compared a level of -0.0 exactly (the test, now to 1e-12) |
| run 4 | `3de72bdc0` | `BoilerViewTest` by name (the edited test) | 4 tests green |
| run 5 | the additions for WP10, before the tour fix | `select --since 3de72bdc0`: 725 lines, no FULL (test 491 classes and 165 exclusions, holdGates 8 and 20, equipmentGates 23 and 18) | `test` 3117 tests, 23 failed: every loader of `tours.json` refused the boiler tour, 8 stops where a tour takes 1 to 7 (the scale stop removed) |
| run 6 | the additions, tour at 7 stops | the same selection | `test` 3117 tests, 1 failed: `TutorialTextTest`, tour lines 5 and 6 over 25 words (shortened); holdGates 11 classes, 65 tests green; equipmentGates 23 classes, 209 tests green |
| run 7 | the additions, tour lines shortened | `TutorialTextTest` by name (only `en_us.json` changed) | 6 tests green |
| run 8 | the layout fix (unit slot, m²K/kW) | `select --since f8760e325`: test 9 classes, no FULL | 9 classes, 36 tests green (`BoilerColumnTest` 4 with the unit check) |
| run 9 | the drum's contents (choice B), the `withIntegrity` fix | `select --since 5b1b7ac8f`: 557 lines, no FULL (test 511 with 164 exclusions, holdGates 14, equipmentGates 31) | all green: test about 375 classes, 2500 tests; holdGates 7 classes, 53 tests; equipmentGates 13 classes, 113 tests (counted from the result files) |
| run 10 | `TOWER_TDS` on `bd39dcc18` | `select --since 02cf9f661` on the merged tree (WP7's changes with it): 987 lines, no FULL (test 648/799, holdGates 12/12, equipmentGates 42/44); `LanguageFilesTest` and `UnitTextTest` left out | `test` 647 classes, 4060 tests, 6 failed; holdGates 16 classes, 103 tests green; equipmentGates 41 classes, 426 tests green |
| run 11 | the three test fixes | the edited classes by name: `CoolingOverviewTest`, `BoilerSetsTest`, `ControlSystemTest` | 46 tests green |
| run 12 | the review fixes (natural tower edit, the group above the live rows, `unitHost` by aliases) | `select --since b92c067dd`: test 161 classes, no FULL; the two translation tests left out | 132 classes, 926 tests, 4 failed (Gradle's count): the same three `zh_cn` tests and `FluidControlEditsTest.aNaturalTowersFormEndsAtItsBlowdownTarget` (its form set-up: a null valve source) |
| run 13 | the set-up fixed | `FluidControlEditsTest` by name | 4 tests green |

Run 10: three failures were my new tests' set-ups (a tower spec needs its own open basin; the number format); fixed, run
11. The other three, `SimulatorColumnsTest` (2) and `SizingPageTest`, check `zh_cn` and name only keys other packages
added (`flowsheet.tile.shell_boiler`, `flowsheet.door.*`, `flowsheet.sizing.water_hardness`): the translation commit's Attributed by the key names; no stored result at `bd39dcc18` was compared.

Run 1's two failures were the tests', not the code's: `ControlOutputsTest.theSetPointKindsHaveTheirDimensions` lists
every set point kind and did not know the four new ones (the list extended); `ControlSystemTest.aBoilerPlanMovesTheCyclesSetAndNeverTheSavedOne`
used a drum set equal to the delivery plus 0.2 bar, which leaves a plan no room to lower it (the delivery now 9 bar).
The new and edited classes, all green: `BoilerColumnTest` (4), `BuiltInInputsTest` (the three boiler and tower cases),
`ControlPlansTest` (`aBoilersSetPointsHaveNoBand`), `ControlOutputsTest` (`aBoilerOffersItsSetPoints`,
`everyHandleKindHasItsNames` with the new names), `ControlSystemTest` (`aBoilerPlanMovesTheCyclesSetAndNeverTheSavedOne`,
`twoHoldersOfABoilerSetPointGiveOutputConflict`); WP3's `BoilerCutTest`, `BoilerOperationTest` picked and green.

### Renders

`tools/heat-gui-renders/VesselOverviewRender.java`, `-Donly=vessel-overview-built-boiler` (gson on the class path, from
PowerShell): `boiler-fired`, `boiler-fired-scale` (scrolled to Scale), `boiler-held` (the controller's lines),
`boiler-reader`, `boiler-kettle`, each at 464 by 254 and at the minimum 304 by 224, light and dark, with the scrolled
end; `boiler-fired-tall` (720 by 900, the whole pane). In `tmp/wp8-renders/` (git-ignored). Read: boxes and units in line, units on one line, no text cut, the kettle
without a firing limit, firing or metal temperature, light and dark, the minimum window (the compact Vessel and Readings
keys). The sheets now draw what the game shows: the composition glass with the inventory card and the steam, feed water
and blowdown streams, and the figure and inventory card from the page's drum contents (`drumState`), the inventory's
Contents the drum water's readings.

The tower sheets, `-Donly=cooling-overview-built` (`CoolingOverviewRender` with the tower's water): the fan tower with
the controller's line and HIGH DISSOLVED SOLIDS, the natural tower's reader, standard, minimum and tall, light and dark.
Read: the Water treatment group above the live rows, boxes and units in line, nothing cut.

### Open

- Open to the parent's veto: `BOILER_TDS` and `TOWER_TDS` take kg/kg (SI, `Dimension.FRACTION`) where the plan writes
  the range in mg/kg; a program writing 3000 meaning mg/kg clamps to 5000 mg/kg at the read. The page shows mg/kg.
- Files outside the brief's list (for WP4 and WP5's merges): `BoilerCut` (`held`, the sets in force made static),
  `BoilerView` (new), `ViewBuilder` (`boilerView` and its one dispatch line), `FluidView`, `FluidNetwork` (`BoilerSets`,
  the edit), `FluidDeviceScreen`, `ControlHosts` (the group's offer), `HoldLaws`, `ControlLaw`, `en_us.json`.
- No JUnit test runs `ViewBuilder.boilerView` itself (it needs a world); `BoilerViewTest` covers `BoilerView.of` and the
  tank it builds.

- No JUnit test runs `ControlHosts.unitRecord` or the tower channel's offer in a world; `unitHost` is checked on a
  two-node binding, `tdsSet`/`held` and the edit range by unit tests.
- No in-game check (the brief).

### Follow-up: the batch review's F12 and F9 (2026-12-09, from batch tip `0d6606a6c`)

- **F12** (`ControlHosts`): one lookup, `unitNode(nodes, registrations, unit)`, finds the first node of a binding that is
  a boiler or tower unit. `unitRecord` (the handles) and the new static `unitChannels(host, nodes, registrations)` (the
  BOILER group at the drum, the tower's TDS at the basin) both use it. The node-0 case and `boilerChannels`/`towerBasin`
  are gone. A steam-service kettle (tube sides first, shell after them) now offers the whole BOILER group on its host,
  read at the shell; its `alarm_boil_dry` is an `ALARM:` channel on the host, which a beacon lists (the beacon's
  choices are the inputs on its visible hosts). A column's pumparound kettle is a member binding, `remember`ed into the
  same map, so the same loop serves it on its own host, which the column's `visibleHosts` already reaches [read].
- **F9** (`FluidNetwork.reliefBelowSet`): the refusal names the desalter's pressure control set where the unit has one,
  else the drum pressure set. The message is a literal, not a lang key: no `en_us.json` change.
- Tests: `ControlSystemTest.aSteamServiceKettlesBindingOffersTheBoilerChannelsReadAtItsShell`,
  `BoilerSetsTest.theSafetyValvesRefusalNamesTheUnitsPressureSet`.
- Run 14: `select --since 0d6606a6c`, test 162 lines (129 classes), holdGates, columnGates and equipmentGates none, no
  FULL: 129 classes, 773 tests, all green [measured]. `select` marks the GameTest and campaign steps due (the final
  lane's).
- Still open: `inputs()` itself runs in no JUnit test (it needs a world); `unitChannels` and `unitNode` are tested on
  fake registrations.

## WP6 The pumparound kettle (2026-12-09, sub-thread `steam-wp6`, branch `claude/steam-wp6-d165e1`)

Start commit `ea70d168f` (the batch tip; the select base). Commits, in order:

| Commit | What |
|---|---|
| `ec9e8da7c` | step 1: `ColumnBlueprint.PA_KETTLE`, `ColumnComponents.CoolerKind` and `coolerKinds` (with `Choices`), the shape field `CoolerKinds` |
| `abe55c333` | step 2: `ColumnOperation.owed`, `taken`, `kettleTakes`, the `Kettles` wait |
| `b19078a84` | step 4: the simulator's pumparound kettle (the door's `cooler` and `steam_pressure`, the kettle's sizing, the assembly diagram) |
| `7b7838c0d` | D2 B: one kettle approach of 20 K, `HeatSides.KETTLE_APPROACH`, and the sizing rows |
| `67987184c` | step 5: tests |
| `fbc6b7768` | this section and the README history line |
| `2cc39302f` | D2 C: the physical take, the pumparound's stream down to T_sat + 5 K; the sizer's 20 K as a design margin; the tests on curves |
| `5ea1a69f9` | D4 A: the cooler kinds on `ColumnWire.writeChoices`, protocol `icheme-41` |
| `260dff498`, `2b31036a4` | this section and the README, updated for D2 C and D4 |
| `2c36273ba` | the batch tip `7a5451791` merged in (WP5, its follow-up, Q7 B, WP9); the review's and README's conflicts kept both sides |
| `b39d3051c` | step 3: the unit's column source (`PumparoundKettleHeat`), `BoilerOperation.source`, the waits both ways, the world's wiring |
| `1eeb0c9e6` | its tests: a served kettle takes the column's heat and waits on it; the cooler kind's shape field |
| (this document) | this section, updated for step 3 |

### The physics [measured on the model]

- A kettle on a pumparound boils its drum at T_sat. It can take heat only while the pumparound runs hotter than the drum.
  It takes the whole duty only while the return stands over T_sat by an approach.
- T_sat on the model's table (`BoilerTable`; `FluidThermodynamics.saturationTemperature` gives the same) is 453.11 K
  (179.96 °C) at 10 bar and 477.56 K (204.41 °C) at 17 bar. The steam tables give 179.88 and 204.31 °C.
- A pumparound cooled from 280 to 220 °C, sized as a kettle: its return stands 40.54 K over T_sat at 10 bar and 16.09 K
  at 17 bar (plan 3.5: 40 and 16 K). The pool is read 0.5 K under T_sat, so these are 0.5 K on the safe side.

### What was built

- **Blueprint and shape.** `PA_KETTLE` (the pumparound in through `TUBE_INLET` and out through `TUBE_OUTLET`; the shell's
  `FEED`, `VAPOUR_OUTLET` and `LIQUID_OUTLET` are its utility ports) mirrors the reboiler's `KETTLE`. The cooler step takes
  the form the design names. An exchanger fills a kettle's step as the wrong kind. An exchanger's step keeps its single
  form, so an exchanger design's blueprint is unchanged (`ColumnBlueprintTest`).
- `ColumnComponents.coolerKinds` holds one `CoolerKind` (`EXCHANGER`, `KETTLE`) per pumparound, fitted with `EXCHANGER`.
  `ColumnDesignTags` writes `CoolerKinds` by name only where a pumparound has a kettle. `ShapeRepair` reads an unknown
  name as an exchanger and names the repair. Shape fields 20, the batch's number (WP5 holds the corpus image).
- **The column side.** The kettle's shell (the boiler unit's drum, outside the column) stands in the pumparound's
  utility sides, as a cooler's water side does. Its partner is the tube side, which the column holds (D1 A). Then
  `owe`, `room` and `rate` are unchanged: each cycle owes the duty into the pair's transit, a saved fact.
  - `owed(boiler, tick)` returns `Due(owed, most, draw, stream, seconds)`:
    - `owed`: the transit as of the tick, less every owe and take dated after it (`heatRead`'s arithmetic);
    - `most`: `owedOverSlice(owed, asked, C)`, with asked the side's share of the last cycle's duty plus a backlog over
      the hold;
    - `draw`: the draw tray's temperature in the table in force;
    - `stream`: the pumparound's own stream (`drawStream`, as a cooler's: the draw liquid on the curve its solve sampled,
      entering at the draw tray, at the design circulation), null where no curve is known;
    - `seconds`: one cycle's process seconds.
  - `taken(boiler, tick, J)`: `coordinator.owe(shell, tube, -J)` and one `Owed(tick, -J, booked)`, so a read as of an
    earlier tick (`room`) gives it back.
  - `kettleTakes(due, T_sat)` (D2 C): the least of `most` and what the stream gives cooled on its curve down to
    T_sat + 5 K (`APPROACH_KELVIN`, `HeatSides.WATER_APPROACH`, the cooler's): circulation x (h(draw) - h(T_sat + 5 K))
    x seconds. Nothing while T_sat + 5 K reaches the draw. Without a curve (a reload before its solve), `most`.
  - The column's waits: a cycle at t waits for every take dated before t (the boiler's `nextCycle >= t`, through the
    `Kettles` hook). A take at t itself comes after the cycle at t.
  - When the unit takes less than it is owed, the transit fills the hold (12 cycles of the duty), and the cycle books
    what is left: PUMPAROUND_SHORT, a notice, by the cooler's existing rule. No new rule.
- **The unit side** (`PumparoundKettleHeat`, behind `BoilerOperation.Heat`):
  - which drums: `BoilerOperation.source(unit, heater)` hands it a drum heated by `COLUMN` and a kettle in steam service
    whose shell a running column holds as a pumparound's side (`ColumnOperation.serves`), set by
    `BoilerOperation.columns(heat, serves)`. A kettle in steam service registers as `PROCESS` (`KettleHeat.boiler`, WP5),
    and nothing sets `COLUMN`: the column's hold on the shell is topology (it follows the pipes), so it is read at each
    cycle and nothing saved changes. Step 2 asks the source of every drum that is not fired (`!heater.fired()`);
  - its wait (D3): `through` is `ColumnOperation.cycledThrough`, so the unit's cycle at tau follows the column's cycle
    through tau; the column's cycle at t waits for the takes dated before t (`ColumnOperation.Kettles`, wired in
    `FluidWorldAuthority` to the boiler units' `nextCycle`);
  - it takes `min(wanted, kettleTakes(owed(unit, tick), T_sat))` with T_sat from the unit's last reading, and books the
    take with `taken`;
  - a unit with no reading yet (its first cycle, or the first after a load) takes nothing that cycle, and the heat stays
    owed;
  - so does a unit whose last reading carries BOIL_DRY or DRUM_PRESSURE_HIGH (Q2).
- **The simulator.**
  - A column door's pumparound row reads `cooler` (by name) and `steam_pressure` (Pa absolute, 10 bar where absent), and
    the design's choices carry the kinds.
  - A kettle pumparound is sized with the pumparound on the tubes, against a pool boiling at T_sat, with as much water as
    the duty boils: `ExchangerSizing.Load.of(kettle = true, ...)`, `KETTLES` sizes and the flux row.
  - Two rows: `KETTLE_DRAW_APPROACH` (Must, the world's: the draw over T_sat above 5 K) and `KETTLE_RETURN_APPROACH`
    (Should, plan 3.5: the return over T_sat at least the 20 K design approach, `HeatSides.KETTLE_APPROACH`).
  - The assembly diagram asks for a kettle with the pumparound in its tubes.

### Decisions (the parent's answers)

- **D1 A: the kettle's debt lives in the pair's transit.** WP5 keeps `heat()` on the steam-service shell, with the tube
  side as partner (`claude/elated-maxwell-67d99e`, `9655b169f`). Without it the column books nothing for a pumparound
  with no side (`owe` returns, `room` is infinite), and a memory-only debt would lose untaken heat on a reload. A pair's
  transit is saved only by the side with the lower identity (`withHeatTransits`). Nothing new is saved.
- **D2 C: the physical take, with the cooler's 5 K approach.**
  - The deviation from the brief: the brief's rule took the column's 5 K twice (T_sat + 5 K against the draw less
    5 K, nothing while T_sat >= draw - 10 K) and gave the whole duty or nothing. Under it a 17 bar drum took all of a
    220 °C draw [measured: all 78000 J taken]. D2 B (`7b7838c0d`, one 20 K approach, all or nothing) is replaced.
  - Now the kettle takes what the pumparound's stream gives down to T_sat + 5 K, at most the duty's rate, so a drum
    between the two limits takes part of the duty, and the column reads PUMPAROUND_SHORT at that share.
  - On the tests' oil (2000 J/kgK, 1/600 kg/s, 3.33 W/K; set 200 W): at 10 bar on a 280 °C draw the stream gives about
    317 W, the whole duty is taken; at 17 bar on a 220 °C draw it gives 3.33 x 10.59 = 35.3 W, 17.6 %.
  - Sizing against the world: the simulator sizes on plan 3.5's 20 K design approach (the Should row, a design margin),
    the world takes down to 5 K. A design the sizer marks short on its return (17 bar on the 220 °C return, 16 K) still
    raises steam in the world, less than its duty. A design that meets 20 K takes its whole duty in the world.
- **D3: the boiler's wait.** One hook shared with WP5: `Heat.through(unit, heater, tick)`, true by default, called once in
  `BoilerOperation.portsThrough`. WP5 adds it; WP6 implements it for `COLUMN` with `ColumnOperation.cycledThrough` (the
  column's cycle at tau done before the unit's cycle at tau) after WP5 merges.
- **D4 A: the wire.** `ColumnWire.writeChoices` carries the kinds; protocol `icheme-41` (this package owns the batch's
  bump).

### Payloads and formats

- Shape fields 20: `CoolerKinds` in a column's `Components`, a list of names, written only where a pumparound has a
  kettle.
- Sheet data: a pumparound row's `cooler` and `steam_pressure`, read by name with defaults; no number.
- Protocol `icheme-41`: a column's component choices (`ColumnWire.writeChoices`) end with a VarInt count (at most the
  pumparound limit), then each pumparound's `CoolerKind` by its enum. `NetworkProtocol.VERSION`, its doc line and the
  `FORMATS.md` rows changed with it.
- No state format or facts change. `en_us.json`: `gui.icheme.assembly.wanted.pa_kettle`,
  `gui.icheme.flowsheet.limit.kettle_draw_approach`, `gui.icheme.flowsheet.limit.kettle_return_approach`.

### Moved references

None. An exchanger design's blueprint, shape image and sizing are unchanged: `CoolerKinds` is not written, and the step
keeps its form. No column test's numbers move: a pumparound with a cooler side takes the old path.

### Tests [measured]

Development runs of the new cases, by name (at `5ea1a69f9`, D2 C):
- `ColumnRunTest`, on an oil curve (2000 J/kgK, 380 to 560 K; the stream 1/600 kg/s, 3.33 W/K; set 200 W):
  - `aPumparoundOwedToABoilerUnitIsTakenInFullAt10Bar` (draw 280 °C, T_sat 453.11 K): 26000 J removed, all taken in 26
    takes, 0 left owed, the duty booked whole (-400.00 J/mol), no notice, no turndown solve;
  - `aBoilerUnitAt17BarOnA220DegreePumparoundTakesWhatItsStreamGivesAndTheColumnReadsPumparoundShort` (T_sat 477.56 K):
    the stream gives 35.30 W, the unit took 35.30 W and the column booked 35.30 W over the last 1000 ticks;
    "pumparound 1's cooler takes 18 % of its duty, the condenser the rest" (0.1765); 25239 J removed = 13416 J taken
    + 11824 J owed; the feed kept, no island held;
  - `aBoilerUnitWhoseSaturationAndApproachReachTheDrawTakesNothing` (draw 480 K, T_sat + 5 K = 482.56 K): nothing taken,
    the 12000 J hold owed, then nothing booked, the notice at 0 %.
  All three run on a stand-in unit (a side in no island, its cycle driven by the test as `PumparoundKettleHeat` would),
  on WP5's hold.
- `ColumnWireTest.aPumparoundsKettleCoolerCrossesWithTheChoices`.
- `KettleSteamTest.aKettleAColumnsPumparoundServesTakesItsHeatFromTheColumnsSource` (step 3, on WP5's kettle rig, a
  stand-in source of 200 kW): 20 gives in 20 cycles, each asked with no limit; the drum's firing 200000 W; the tubes'
  transit not taken (0 kettle takes); with `through` false the cycle waits three cycles' time, then resumes.
- `EquipmentShapeCompatTest.aPumparoundsCoolerKindReadsByNameAndAnUnknownOneIsAnExchanger`, and a pumparound-kettle
  column in `everyKind` (its round trip with no repair). Not in the corpus image `shapes-20.snbt`: a changed test
  resource sends `select` to FULL; the line is the final thread's to add (the test writes it under `build/` when asked).
- `SheetSizingTest.aPumparoundKettleIsSizedOnItsCurveAgainstItsDrumsSaturation`.
- `ColumnBlueprintTest` (with `aPumparoundKettleTakesThePumparoundThroughItsTubes`).
- `LimitTest`.

| Run | Code | Picks | Result |
|---|---|---|---|
| selection | `67987184c` | `select --since ea70d168f`: test 584/789, holdGates 9/12, equipmentGates 42/44, columnGates none, regression skipped; no FULL. `LanguageFilesTest` and `UnitTextTest` left out (the translation commit's) | 881 lines |
| run 1 | `67987184c` | `test holdGates equipmentGates`, `--max-workers=4`, the record init script | all green: test 583 classes, 3750 tests; holdGates 13 classes, 67 tests; equipmentGates 41 classes, 422 tests |
| selection | `5ea1a69f9` (the same tree, before the commits) | `select --since 67987184c`: test 562/789, holdGates 7/12, equipmentGates 42/44, columnGates none, regression skipped; no FULL. The two translation tests left out | 844 lines |
| run 2 | `5ea1a69f9` | the same tasks and options | all green: test 561 classes, 3655 tests; holdGates 11 classes, 65 tests; equipmentGates up to date (Gradle kept run 1's 41 classes, 422 tests) |
| selection | after the merge | `select --since 5ea1a69f9`: 1276 lines (test 780/791, columnGates 84/88, the regression): the merge's own changes; not run (owner: no tests on a branch merge) | |
| selection | `b39d3051c` (before the commit) | `select --since 2c36273ba` (the merge): test 255/791, holdGates 1/12, equipmentGates 1/44; no FULL | 357 lines |
| run 3 | the same | `test holdGates equipmentGates`, the same options | test 1710 tests, 5 failed; holdGates and equipmentGates green. Failed: the new KettleSteamTest case (19 gives in 20 cycles; candidate, read: `nextCycle` reads `Long.MAX_VALUE` until the unit's run exists, so the loop counted the run's creation as a cycle; the test now leaves its first cycle uncounted); `SimulatorColumnsTest` (2) and `SizingPageTest` (1) `...InChinese`: WP9's keys with no `zh_cn` line, the translation commit's; `FluidCheckpointCodecTest.aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSendsTheLoadToTheFacts`: it removes `solutes/hardness.json` and Q7's `reactions/hardness_in_water.json` then names an unknown tag (the batch's, not WP6's) |
| run 4 | `1eeb0c9e6` | the edited classes and the gate classes that load them (select's picks of `KettleSteamTest` and `equipmentGates`) | all green: KettleSteamTest 6 tests; equipmentGates 7 classes, 83 tests |

A Gradle rule broken: three builds ran on the machine during one compile (D2 C) (my count read 2 and the compile started anyway; every later run waited for fewer than two).

### Follow-ups after the merge (main thread, 2026-12-09)

Batch tip `5bdd75298` merged in (fast-forward). Commits `42e083161` (code), `05ba1b00d` (tests), `6c517e7cd` (corpus line).

- **A column that is not cycling holds no drum.** `ColumnOperation.cycledThrough` is true where the serving column has no
  run, or no table in force and none due to apply by the tick (a first solve refused, or not yet asked): such a column owes
  nothing, and the drum cycles on with no heat. It waits only while a running column has a cycle due at or before the
  tick, which includes a first solve due to apply by the tick with no answer yet. Waiting for that answer keeps a take a
  function of ticks, not of when a worker answered.
- **The service.** Send to block sends a column's pumparound kettle (`pa <id> cooler`, on a pumparound whose `cooler` is
  `kettle`) with `Service.STEAM_GENERATOR`, as WP5's code does for WP9's kettle. In the world a pumparound whose kettle's
  shell is no boiler unit (`BoilerCut.cut` false: built for a reboiler) has no room, so its cooler takes nothing:
  PUMPAROUND_SHORT at 0 %, "pumparound N's kettle is in reboiler service, not steam service: it takes 0 % of its duty, the
  condenser the rest" (`ColumnOperation.kettleService` renames the cycle's notice).
- **The corpus.** `shapes-20.snbt` holds a column whose pumparound a kettle cools (`CoolerKinds:["KETTLE"]`); the
  `everyKind` case faces north to match it.

| Run | Code | Picks | Result |
|---|---|---|---|
| selection | `42e083161` (before the commit) | `select --since 5bdd75298`: test 286/794, holdGates 8/12, no FULL | 430 lines |
| run 5 | the same | `test holdGates`, `--max-workers=4`, the record init script | test 1510 tests, 5 failed, 1 skipped; holdGates green. Failed: the three `...InChinese` tests (WP9's keys with no `zh_cn` line, as in run 3); two new `ColumnRunTest` cases, my rigs: the joined drum filled before its registration committed (the commit's empty drum stood at 1.2 bar, so no steam and a backlog of 7439 J), and the reboiler-service kettle registered as a heat side (a kettle's shell is always a reservoir). Both rigs fixed |
| run 6 | `05ba1b00d` | `ColumnRunTest` (the edited class) | green: 76 tests |
| run 7 | `6c517e7cd` | `EquipmentShapeCompatTest` by name (the corpus change sends select to FULL; owner's word: the rest for the final lane) | green: 30 tests |

Measured [run 6]:
- `aColumnsPumparoundRaisesSteamInARealKettle` (a real column, its pumparound of 200 W drawn at 280 °C, on a real kettle in
  steam service at 10 bar, wired as `FluidWorldAuthority` wires it): the column removed 77000 J; the drum took 76000 J
  and 1000 J (one cycle) is owed, to the joule; the duty booked whole, no notice; the drum at 1000001 Pa takes 200.0 W
  and raises 8.5e-5 kg/s of steam (200 W over h_g less the 105 °C feed's enthalpy, about 2.34 MJ/kg); no island held.
- `aKettleOnAColumnThatNeverStartsCyclesOnWithNoHeat` (every solve refused): the drum cycled from tick 403 to 3003 at
  tick 3000, 26 cycles, took nothing, held its set (999999.99 Pa) with no steam; no island held.
- `aPumparoundOnAReboilerServiceKettleReadsPumparoundShortNamingTheService`: the notice at 0 %, naming the service, 0 J owed.
- `SheetSizingTest.sendToBlockSendsAPumparoundKettleInSteamService` (run 5, green): the pumparound's kettle sent in steam
  service, the reboiler's as a reboiler.

Due later: the GameTests and the campaign (select's STEP lines; `ColumnOperation` changed) are the final lane's.

## WP4 The shell boiler: solid, fuel and electric (2026-12-09, sub-thread of `steam generator works`, branch `claude/steam-wp4-3ce294`)

Start commit `ea70d168f`; the batch tip `7a5451791` merged at `8954aa373` after WP5's release. Commits, in order:

| Commit | What |
|---|---|
| `79f0ab0eb` | code move: the still's solid refill, electric power check and unknown fuel heat into `Heaters`; the still's references exact |
| `e4cc7141b` | `ElectricStores.Kind.BOILER` (appended; cycled, no draw at rest); `FluidDeviceSpec.Heater.efficiency()` and `drawn()` |
| `4eb7088b2` | the heat sources (`SolidBoilerHeat`, `FuelBoilerHeat`, `ElectricBoilerHeat`) and the selecting `BoilerHeaters`; the fuel plan; NO_FUEL and NO_POWER; the flue read; `Releases.burnt`; `WorldTopologyLedger.destroyed`; the gates |
| `4e2a72d4a` | `BoilerUnit.fuelStack` (facts, optional appended text); `StillFuelInventory` serves a solid boiler's slot |
| `1ff47dc9d` | corpus image `schema-37-boiler-slot`; the `FORMATS.md` rows |
| `8954aa373` | merge of the batch tip; `BoilerOperation`'s two conflicts resolved, both sides kept |
| `6e39bf765` | `Kind.SHELL_BOILER`, the `BoilerHeater` shape field, `ShellBoilerDesign`, the registration, the authority's wiring, the slot's faces and drop |
| `1f8fafefe` | the constructor, the sheet's sizing on the kind's drums, the reference item, the Field Guide page, services, signs, plant kind, drawings, English keys |
| `dd300540d` | tests and `ShellBoilerGameTests` |
| `f571067bb` | fixes from selection 2; `shapes-20.snbt` and `layouts.txt` extended (added lines only); this section |
| `833029f78` | the steam nozzle two rows behind the feedwater (one free block between their pipes); the README line |
| `63c728416` | `layouts.txt`'s shell boiler rows at the final stations |
| `437cc11fe` | the GameTest waits for the fill (40 000 ticks) |
| `bd482b2de` | this section's runs and GameTests |
| `3f14e6107` | a landed shell boiler gives its heater back to the constructor draft (`BoilerHeater.still`); `aConstructorKeepsItsBoilerHeaterAcrossAReload`; the `FORMATS.md` row names `BoilerHeater` |

### Expected behaviour [calc on the game's `BoilerTable`]

Plan 3.6's reference drum, 5 t/h of 10 bar steam from 105 °C feed with 3.8 % blowdown: the water absorbs 3.2765 MW
(plan 3.26). Per heater, input = absorbed / efficiency:

| Heater | Efficiency | Input | Supply | Plan |
|---|---|---|---|---|
| solid | 0.75 | 4.369 MW | 6.797 coal items per process hour (2.314 GJ each, `SolidFuelCatalog.energy`) | 4.35 MW, 6.8 |
| fuel | 0.85 | 3.855 MW | 0.0771 kg/s of methane (50.03 MJ/kg on the model) | 3.84 MW, 0.077 |
| electric | 0.99 | 3.310 MW | the FE store (desalter field's pattern) | 3.30 MW |

The fuel account is burnt whole each cycle that asks heat: its moles, energy, inert solids and tags leave the world booked
as destroyed (`WorldTopologyLedger.destroyed`), so the ledger closes; the heating value is on no energy account, as every
burner's and the still's. Measured (`BoilerOperationTest`): methane in 1878.436 mol = destroyed 1878.436 mol, none held;
heat 5.003e7 J/kg; each heater holds the drum at 1019988 to 1020006 Pa on a 0.6818 kg/s take; NO_FUEL (fuel, solid) and
NO_POWER (electric) with the firing at 0; BOIL_DRY cuts the firing and the fuel plan to 0 (tick 7238).

### The kind

- Sizes: 1.2 to 3.8 m in 0.2 m steps (plan 3.6), 3 to 10 m long, saddles 1 m high. Rating 130 kW per m³ of shell
  [cand: packaged three-pass boilers of 0.5 to 20 t/h hold 120 to 150 kW/m³]; heated area at 26 kW/m² [cand: fire-tube
  25 to 35 kW/m²]. Auto's drums (each diameter at its default length `ceil(2.3 D)`): 1.2 × 3 m 0.44 MW to 3.8 × 9 m
  13.3 MW (plan 0.35 to 14 MW).
- Nozzles, in the boiler unit's order: FEEDWATER (BULK 0) on top in the first row, VAPOUR_OUTLET (VAPOUR 0) on top at the
  middle and two rows at least behind the feedwater, DRAIN (LIQUID 0, the bottom blowdown) under the last row, FUEL (BULK 1) under the first row, burner only.
- **Deviation from plan 3.6 (main thread's decision):** no SOLIDS_INLET / SOLIDS_OUTLET. The grate takes items from the
  boiler's slot (`BoilerUnit.fuelStack`, `StillFuelInventory`), which a hopper can feed; ash is not modelled. A solids
  pair with a plan of 0 and a dead-end outlet would show players two nozzles that do nothing.
- Body: plain (shell, flat end plates, firing front, rear smoke box, stack for a fired heater); the main thread replaces
  the look. Service case on a saddle (as the kettle's); FE at its gland for the electric heater; signs W017 fired,
  W012 electric; plant tag prefix H (the boilers').
- Facts at registration (`ShellBoilers.boiler`): area, rating, heater, delivery 10 bar, drum set 10.2 bar (the kettle's
  defaults), the default blowdown target, limit 1. A refresh keeps the player's set points and takes area, rating and
  heater from the drawing.

### Shape field and formats

- `EquipmentShape.boilerHeater` (`BoilerHeater` SOLID, FUEL, ELECTRIC) under shape fields 20, appended after WP5's
  `service`; saved by name as `BoilerHeater` only off SOLID; absent reads SOLID; an unknown name or a heater on another
  kind reads SOLID with a named repair. Part of the layout (the burner's FUEL nozzle, a fired heater's stack).
  `shapes-20.snbt` extended with the three boilers; `SHAPE_FIELDS` stays 20.
- Facts schema 37 (no new number): `BoilerUnit.fuelStack`, optional appended text (`BoilerFacts`), written only where an
  engine owns one; image `schema-37-boiler-slot`.
- **Payloads:** none changed. The constructor draft carries the heater as its still options' heater
  (`EquipmentShape.BoilerHeater.of`: solid, liquid → fuel, electric), the still's existing field in
  ConstructorPayload` and in the constructor's saved draft; the still's LIQUID heater already maps to the engine's FUEL.
  A landed boiler gives its heater back (`BoilerHeater.still`, the inverse); the draft's `Still` compound keeps it across a
  save and a load (`aConstructorKeepsItsBoilerHeaterAcrossAReload`). A still heater on any other form builds SOLID.

### Premises read

- **F23 read false.** `Releases`' source list does not take a unit's fuel port: a cut unit's FUEL account is off every
  island, so no island's releases see what it burns. Option A (main thread): `Releases.burnt(position, moles, tags)`,
  called when a cycle burns the FUEL account; CORROSIVE `(sulfur + tag SO2)/so2Reference` at the boiler's cell.
- The solid item's heat is `SolidFuelCatalog.energy`'s, through the slot: holds.

### Edits to shared files

- `BoilerOperation`: `Heat.fuel` and `Heat.lacked` defaults; step 2 adds the source's alarm; step 7 plans the FUEL account
  (`replanned(FUEL, …)`), the refused set replans it to 0. WP3's FREE source and gates exact.
- `FluidWorldAuthority`: the `BoilerHeaters` install (items, releases); `placeBoiler`; `portIslandOf` (GameTest read).
- `Placement`: `placeBoiler`, and the vessel placement's body moved into a private overload with the boiler facts (null
  for every other vessel).
- `StructureRegistration`: the shell boiler's `placeBoiler` branch; the reservoir refresh keeps `spec.boiler()` (a shell
  boiler's through `ShellBoilers`); the slot's drop on removal. No helper changed.
- `WorldTopologyLedger`: `destroyed(Held)`, and `removeDesalter` / `removeBoiler` now book through `destroyedPlus`
  (bodies changed, results exact).
- `FluidFacts`: one token (`u.fuelStack()`) in the `BoilerUnit` restatement. `Releases`: `burnt`.
- `StillFuelInventory`: a holder for a solid boiler beside a solid still. `BoilerHeaters.kettle` removed (WP5 routes PROCESS
  drums to `kettles`).
- `en_us.json`: new keys beside the kettle's and the still heater's.

### Moved references

- `SteamGeneratorUnitTest.aShellBoilerIsSizedOnItsCapacityAndRatedLoad`: Auto's pick 5.6 MW (WP9's provisional grid) →
  5.603 MW, the 2.8 m × 7 m drum (the least drum ≥ the 4.30 MW `S_cap` needs; the grid's next below, 2.6 × 6 m, is 4.14 MW).
- The sheet's shell boiler rows gain BOILER_SCALE_LIFE (the heated area is now known).
- WP3's and WP5's gates: exact.

### Tests

| Run | Code | Selection | Result |
|---|---|---|---|
| 1 | `4eb7088b2` | `select --since ea70d168f`: no FULL | test 363 classes 2287/2287, holdGates 9 classes 82/82, equipmentGates 1 class 27/27; `BoilerOperationTest` 12/12 |
| compat | `1ff47dc9d` | `FluidFactsCompatTest` (its image added) | 37/37 |
| 2 | `dd300540d` | `select --since 4eb7088b2` (the batch tip's merge included): 1274 lines, no FULL; `LanguageFilesTest` and `UnitTextTest` left out; `shapes-20.snbt` set aside so the test writes the image | test 766 classes 4806, 9 failed, 1 skipped; holdGates 16 classes 103/103; columnGates 84 classes 450/450; equipmentGates 42 classes 428, 3 failed. Mine: the two images (expected), `ProcessUnitTest`, `SizingCoverageTest`, `GuidePageTest`, `PlantKindsTest`, `TutorialTextTest` (fixed in `f571067bb`). Not mine: the three Chinese gates (WP9's translation-gated keys), `FluidCheckpointCodecTest.aStateNamesItsTags…` (below). A test worker ran out of heap in `UnitFilmsTest`; 15 classes it held did not run |
| 3 | `f571067bb` | replay: the seven fixed classes and the 16 unrun ones | test 19 classes 88/88, holdGates 39/39 (`CrudeUnitSampleTest`), equipmentGates 3 classes 65/65 |
| 4 | `833029f78` | `select --since f571067bb`: 25 classes, no FULL; plus `EquipmentLayoutGoldenTest`, `ProcessUnitTest`, `EquipmentShapeCompatTest`, `PlantKindsTest`, `SizingCoverageTest`, `GuidePageTest`: select's load map has no record of the new `ShellBoilerDesign`, so it missed the design's gates [cand: the tool's load-map code not read]. This hand list went beyond select's picks | test 28 classes 201, 1 failed (a Chinese gate); equipmentGates 65, 1 failed: the layout table (the steam nozzle moved) |
| 5, 6 | `63c728416` | `EquipmentLayoutGoldenTest`: the shell boiler's rows dropped and written again (the kind never left this branch, revision 1) | 6: passes |
| 7 | `3f14e6107` | `select --since 63c728416` on the final code: test 580, holdGates 7, equipmentGates 43, no FULL; `LanguageFilesTest` and `UnitTextTest` left out (862 lines); replays run 2's equipmentGates on the moved nozzle | test 579 classes 3761, 4 failed: the three Chinese gates and `FluidCheckpointCodecTest` (not mine, below); holdGates 11 classes 65/65; equipmentGates 42 classes 429/429, `aConstructorKeepsItsBoilerHeaterAcrossAReload` among them |
| GameTests | `437cc11fe` | `runFluidGameTestServer -PfluidGameTestBatches=shell-boiler,kettle-steam,still-unloaded-fuel` | `kettle-steam` and `still-unloaded-fuel` pass; `shell-boiler` first failed at build (feedwater and steam pipes one block apart: the steam nozzle now two rows back), then at the 9000-tick timeout (the empty drum fills at the feed bound, 0.376 kg/s, and the burner stays off under BOIL_DRY: correct); passes at 40 000 ticks: tick 17266, liquid 1.341 m³ past LOW_LOW 1.33, firing 441342 W (the 0.441 MW rating), no alarm, the four port nodes on their lines |

`BoilerOperationTest` 12/12, `KettleSteamTest` 5/5, `BoilerCutTest` 2/2, `SteamGeneratorUnitTest` 12/12 on the final code.

- **Not mine, for the main thread:** `FluidCheckpointCodecTest.aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSendsTheLoadToTheFacts`
  fails on the batch tip's merge: the test removes the `hardness` tag (WP1), and the `hardness_in_water` record (Q7 B) now
  uses it, so the catalog refuses (`uses[1].tag: unknown tag hardness`) [read from the message; not run on the tip alone].

### Open points

- The heat drawn from fuel and items, and the electric draw, are on no energy account (as the still's); the heating value
  books nowhere.
- `FuelBoilerHeat`'s last fuel heat is state, not saved; after a load it is rebuilt from the saved FUEL account (its composition
  at its heating value), or, where the account is empty since the last burn, from that burn in the account's saved log
  (`BoilerCut.lastTaken`); no new field. Fixed after the merge (main thread's request, 2026-12-09):
  `BoilerOperationTest.aLoadRebuildsTheLastFuelsHeatFromItsAccount` saves a propane-fired drum half a cycle before its next
  (account empty) through the codec; the loaded burner's heat is propane's 46.33 MJ/kg, exact; the first cycle's heat
  (8 031 307 J), firing (1 606 261 W), steam (0.6818 kg/s) and next fuel plan (0.0408 kg/s) equal the run without the load,
  exact. Runs: `select --since 9e066b0b7` test 28 classes 195 tests, 1 failed of mine (fixed in the test) and one Chinese gate
  (`SizingPageTest`, not mine); then `BoilerOperationTest` 13/13.
- **Traced (main thread's request): the next plan's difference was the test's save order, not a defect.** The test took
  `ledger.snapshot()` before `entries()`; `IslandCoordinator.snapshots()` materialises a certified island's replay, which books
  the steam island's take of ticks 5937 to 6000 (2.148 kg) on the steam account [measured]. Saved first, the facts held the
  steam account at 8.522 kg while the saved island stood committed through 6000 (6.375 kg after the booking) [measured]; the
  loaded world kept the 2.15 kg the island had already given, the release's room (`2·C·S_cap − account`) shrank, and the
  first cycle released 0.252 kg/s against 0.682 [measured]. `FluidWorldAuthority.capture` takes the islands first ("Materialised
  first") [read], so a game save is exact. With the test saving islands first, steam and the next plan match exactly
  [measured]. The steam outlet's rate after a load comes from the restored log (the account at its last credit over two
  cycles; `plan` restores the logs through `operation.unit`) [read]; the reloaded island resumes certified from its committed
  tick [measured: certified=true, committed=6000 in both]. Follow-up, not changed: `ColumnRunTest` (5 reloads) and
  `ColumnTagsTest` (1) take the facts before `entries()`, the same order [read; they pass].
- Runs after the batch tip `bd39dcc18` merge: `select --since 0b5ce8ef3` test 648, holdGates 12, equipmentGates 42, no FULL
  (985 lines, `LanguageFilesTest` and `UnitTextTest` left out): test 633 classes 3995 tests, 3 failed (the Chinese gates of
  `SimulatorColumnsTest` and `SizingPageTest`, not mine), 1 skipped; a worker ran out of heap and 15 classes did not run,
  replayed: 15 classes 63/63; holdGates 16 classes 103/103; equipmentGates 41 classes 426/426.
- The flue's flow leaves out a solid fuel's own mass (`Burners.flueFlow` on the air only).
- `BoilerHeaters.flue` (the stack's read) is built and tested but not yet wired to the stack's smoke display
  (`Displays`): the look's package.
- No boiler channels in `BuiltInInputs` (drum level, pressure, steam, electric power) and no boiler page in the device screen:
  WP6's or a later package's.
- No relief valve geometry on the shell boiler (`ReliefValveGeometry` names drums and desalters); the safety valve stays an
  optional accessory (plan 3.3).
- The item texture is the kettle's, a placeholder; the look is the main thread's.

### Review fixes F3, F4, F6 and F13 (2026-12-09, `STEAM_BATCH_REVIEW.md`)

The batch tip `0d6606a6c` merged first (fast-forward). Code in `66821cc77`. The main thread's decisions taken: F3 option 1,
F13 option 1.

**F3: a stream-heated drum's capacity on the latent heat at its set.**
- Physics [calc, steam tables at 10 bar]: a duty Q raises Q/(h_g − h_feed) of steam. The old cap Q/(h_g − h_f(105 °C)),
  2338 kJ/kg, held 8.2 % of the duty in the drum at a 150 °C feed. The new cap Q/(h_g − h_f(set)), 2015 kJ/kg, is 16 %
  above the old one and holds every feed below saturation.
- `BoilerOperation`: for PROCESS and COLUMN heaters the feed reference is `h_f(T_sat(set))`. Fired and electric drums keep
  `h_f(105 °C)`. The `KETTLE_FLUX` floor stands while no duty is taken, on the same latent heat.
- The calculator's twin: `SheetSizing.steamKettle` sizes the drum rows on `SteamDrum.latentEnthalpy`, so its
  BOILER_CAPACITY row reads the world's cap. The shell boiler's rows keep `ratedEnthalpy`.
- Fired drums are bit-identical: `BOILER_HEATER` SOLID and ELECTRIC, `BOILER_CONSERVATION` and `BOILER_COLD` print the same
  digits as the stored pass (`results4`) [measured].

**F4: every compound other than water passes to the steam account.**
- Step 1 credits the steam account with every non-zero amount, its tags, and the rest of the feed's enthalpy
  (`feed.energy() − toDrum`, so the two shares sum to it). `TRACE_KG` now gates only the OTHER COMPOUNDS notice.
- Where the feed holds no other compound, every tag stays in the drum.
- Test `aTraceOfAnotherCompoundInTheFeedPassesToTheSteam` [measured]: 1e-8 kg/kg benzene, 3.5e-8 kg a cycle, under the
  trace, so no notice. Over 60 cycles the benzene closes at −3.7e-16 of what came in, and the steam island took it on.
  The water closes at 1.3e-14, the energy at 6.7e-15 and the tags at 9.2e-14. A drop would read −1 on the benzene and
  9.3e-9 on the energy: the test resolves both.

**F6: the burner burns what its firing asks.**
- `FuelBoilerHeat.give` burns at most wanted / (0.85 × heating value). Moles, energy, solids and tags are scaled by one
  share, and the rest stays on the account. Fuel that gives no heat still leaves whole.
- The fuel plan (step 7) is the firing's fuel less `massAsOf(FUEL)/C`. The `Heat` interface is unchanged.
- Test `theBurnerBurnsOnlyWhatItsFiringAsks` [measured]: full fire (2.000 MW), then the header steps to 10 % of S_cap.
  - The first cycle after the step held 0.296 kg, burnt what 10 MJ asks and left 0.061 kg.
  - No burn over 30 cycles gave more than it asked: worst +2.9e-16.
  - Leftover after a burn was up to 0.212 kg, and the plan asked less than the firing's fuel.
  - Methane: 65.893 mol brought = 65.891 mol burnt + 0.00165 mol held, exact to 1e-9.
  - Heat given = 0.85 × LHV × mass burnt, exact to 1e-9.

**F13: NOT_COMBUSTIBLE on a fuel boiler; FLAME_OUT gone.**
- The burner keeps one lack per unit: NO_FUEL for an empty account, NOT_COMBUSTIBLE for fuel that gave no heat.
- `EquipmentAlarm.BOILER` holds NOT_COMBUSTIBLE in FLAME_OUT's place. `boilerAlarms` offers it on FUEL only; the grate
  never raises it, so SOLID keeps NO_FUEL alone.
- The boiler page and the consoles name alarms by `gui.icheme.control.alarm.<name>`. `not_combustible` exists, and
  `flame_out` stays for the flare: no `en_us.json` change.
- Test `aFuelThatGivesNoHeatRaisesNotCombustible` [measured]: a nitrogen fuel line gives NOT_COMBUSTIBLE, never NO_FUEL,
  and fires nothing. 142.685 mol brought = 142.685 mol destroyed + 0 held. `BuiltInInputsTest` names the new channel.

**Moved references** [measured, against the batch tip `0d6606a6c`'s stored pass (the `hold-report-b589df` worktree,
read only); "last" is the last cycle's reading; every bound holds]:

| Reference | `0d6606a6c` | `66821cc77` | Bound |
|---|---|---|---|
| `KETTLE_STEAM` mean steam, kg/s (duty balance) | 0.4818 (0.4817) | 0.4822 (0.4816) | 2 % of the balance |
| `KETTLE_STEAM` mean blowdown, kg/s; certified at tick | 0.01830; 6147 | 0.01863; 6147 | salts at target ±5 %: 0.003001 |
| `KETTLE_STEAM` last steam, feed, blowdown, kg/s | 0.4748, 0.5466, 0.00444 | 0.4826, 0.4955, 0.03663 | none (one cycle) |
| `KETTLE_BYPASS` last steam, blowdown, kg/s | 0.2146, 0.01002 | 0.2178, 0.01255 | the test's own |
| `KETTLE_SUPERHEAT` last steam, kg/s; superheat, K | 0.4764; 146.52 | 0.4815; 146.71 | the test's own |
| `KETTLE_DUTY` duties at 10 and 17 bar, W; ratio | 1144420, 928985; 0.8118 | the same | 0.8118 |
| `KETTLE_DUTY` last at 10 bar: steam, feed, blowdown, kg/s | 0.4863, 0.5186, 0.03301 | 0.4787, 0.5474, 0.00010 | none (one cycle) |
| `KETTLE_LOAD` shell's continuation, water and energy | 1.4e-6, 1.5e-6 | 3.0e-6, 3.0e-6 | 1e-5 |
| `KETTLE_LOAD` shell's blowdown gap between the worlds, kg/s | 0.000545 | 0.000601 | the test's own |
| `KETTLE_LOAD` shell's FEEDWATER island at the save (saving world) | certified | solving | none |
| `KETTLE_LOAD` tubes' continuation, water and energy | 5.4e-8, 5.4e-8 | 1.2e-8, 1.2e-8 | 1e-5 |
| `KETTLE_HEADER` peak, Pa; over `P_high` (WP5's choice C test) | 1179171; 1.051 | 1182537; 1.054 | under 1.1 |
| `KETTLE_SOURCE` (WP6 stand-in source, 200 kW) | steam 0.0852 | steam 0.0852 | the test's own |
| `SteamGeneratorUnitTest` kettle BOILER_CAPACITY high | Q × 1.1 / (h_g − h_f(105 °C)) | Q × 1.1 / (h_g − h_f(set)), about 1.16 times | 1e-9 |
| `BOILER_HEATER` FUEL low and high, Pa | 1019987.7, 1019996.7 | 1019978.8, 1020006.1 | delivery to `P_high` |
| `BOILER_HEATER` FUEL mean firing, W | 1607493.7 | 1607477.7 | > 0 |
| `BOILER_FUEL` methane brought, mol | 1878.4358 | 1878.4285 | brought = destroyed + held, 1e-9 |
| `BOILER_DRY_FUEL` FUEL account after BOIL_DRY, kg | 0 | 1.59e-4 (unburnt, held) | takes no more, 1e-9 |

- The kettle's last-cycle unevenness (a last blowdown of 0 or 0.0001 kg/s beside a 0.018 kg/s mean; the shell's load
  continuation at 1e-6) was already at the batch tip [measured]. The older pass `results4` (02:21, before the WP7
  follow-up's port replay) read 1.2e-10 and a steady last blowdown. F3 moves only the numbers in this table.
- Mechanism of F3's kettle moves [candidate, read, not traced]: S_cap rises 16 % for a stream-heated drum. That widens the
  release room (2 C S_cap less the steam account), the feed bound (2 S_cap), `B_max` (0.1 S_cap) and the held-line test
  (2 C B_max). At a 1.137 MW duty the old cap was 0.486 kg/s, 1 % above the 0.482 kg/s steady steam, so a transient's
  release or feed could meet a bound the new cap leaves open. The means move under 0.1 %. The kettle's steam island still
  certifies at the same tick (6147), and the WP5 header test still peaks under 1.1 `P_high`.
- The FUEL moves are F6's: the burner leaves unasked fuel on the account and the plan asks that much less. Solid and
  electric drums, gate 1 and the cold start print the same digits as the batch tip.

**Tests** [measured]: after `testClasses`, `select --since 0d6606a6c` picked test 275/801 and holdGates 8/12, with no
FULL line: 413 PICK lines, run with `--max-workers=4`.
- test: 1980 tests, 3 failed. The failures are the Chinese gates (`SimulatorColumnsTest` ×2, `SizingPageTest`), which the
  translation commit owns.
- holdGates: green.
- The `KettleSteamTest` javadoc's measured 1.051 became 1.054 after the run; that is a comment only, so no run.

## The shell boiler's look (main thread, 2026-12-09)

References: Babcock Wanson SteamPack, Hurst Euro, Alfa Laval Aalborg, Bosch UL-S proportions (cues L1 to L5 in the main
thread's notes). `ShellBoilerDesign.build`, layout revision 2:
- L1: the shell in cladding between flat tube plates; a channel skid along it, the saddles on the ground between its
  channels (saddles on the skid left the case search without a support).
- L2: the front door a little wider than the shell, its bolt ring and hinge post. Fuel: a monoblock burner on the door at
  the furnace mouth (blast tube, fan box with louvre bars, motor on its +x flank). Solid: firing door, ash door, stoker
  screw and hopper. A control cabinet stands before the front on every heater.
- L3: a manway on the top's axis one row behind the feedwater.
- L4: fired heaters: the rear smoke box, deep enough for the breeching (`smokeBox`), and a slender stack
  (`ProcessUnit.stack`, od 0.08 + 0.25 d [cand], top 2 + 1.2 d over the shell). Electric: the elements' terminal
  enclosure on the rear plate, no flue.
- Nozzles and their pipe blocks unchanged (layout rows 137 to 139: box height and shell cells grow with the stack).

Tests: `select --since 9e066b0b7` with the look alone, 32 classes (194 tests) plus `EquipmentLayoutGoldenTest` by the
models skill's rule (select did not pick it: its load record predates the design). One failure outside the look:
`SizingPageTest...InChinese` (translation commit). The golden test then failed on the three rows only; rows copied; the
class by name green (6).

Open for the review:
- The drum's volume stays the 2:1-head formula (`EquipmentShape.volume`, +13 % over flat ends). A fire-tube shell's
  water space is about 65 % of it (the tubes); the change alone picks 867 classes, so it waits for the owner.
- The electric boiler's power case stands on its own post behind the shell: its second (FE) gland's lead finds no free
  cell from a saddle. It predates the look (WP4's drawings came before its FE case commit `1f8fafefe`). The smallest fuel
  boiler's case also stands on a post.
- Not checked in game; the item texture is still WP4's placeholder.

## WP7 Cooling tower makeup and blowdown (2026-12-09, sub-thread of `steam generator works`, branch `claude/steam-wp7-8ccba3`)

### Decisions
- **M1 read false** [read]:
  - A tower nozzle has no device of its own. Its cell is the vessel's (`Device.cells()` includes the port cells, `PhysicalFluidTopology.java:336`), and the ledger allows one device per cell (`WorldTopologyLedger.java:321`).
  - The port lane takes only a void or a generator with one port (`Device` constructor, lines 190-192 at the merged tip; `TopologyCompiler.fixed`). A rack lane takes only a plain pipe.
  - A hidden in-line valve therefore needs new `Device` rules and changes to `across` and `joins` (WP5's hot file).
- **T1 B's premise read false** [read]. The booked drain needs solver files and gives no level control.
- **M2 taken by the main thread on 2026-12-08.** Each nozzle gets a port node and an account. MAKEUP's edge counts as SPRAY class. The cycle runs on the control cadence.
- **Plan corrections, both accepted by the main thread:**
  - (a) the makeup holds the basin's volume at its 1.0 m depth (`CoolingTower.BASIN_DEPTH = 2*1.5/3`), not 4/3 m;
  - (b) the most blowdown is 0.02 × `referenceWater()` [cand], 5.1 kg/s on a 10 MW tower.
- **Tower TDS (the main thread, 2026-12-08)** = `hardness` + `dissolved_salts` + 1.648 × (chlorine of `salt` + chlorine of `hydrolysable_chloride`), all on the basin's water.
  - A boiler leaves hardness out. A basin does not boil, so its hardness leaves only with the blowdown.
  - Intake water reads 220 mg/kg, 2.5 cycles at the default 550 mg/kg.

### What was built
- **`TowerLaws`** (science): the target and its range [cand] (550 mg/kg default; 250 to 5000 mg/kg settable; a saved 0 reads the default), `tds`, the most blowdown and the most makeup (0.02 and 0.04 × `referenceWater()` [cand]), the level (`basinVolume()`), and `blowdown`.
  - The blowdown is `BoilerLaws.blowdownAtMost`, the boiler's body split out of `BoilerLaws.blowdown`, which is unchanged.
  - HIGH_TDS is the boiler's rule: the blowdown at its most and the basin above 1.1 × target.
- **`FluidDeviceSpec.towerTds`**: the player's blowdown target, appended to the tower's record behind `optional`.
- **`TowerControls`**: the boiler's two inventory laws on a basin sample, paired with what moved since the last sample (WP3's lesson (d)):
  - the makeup by the level law, inward;
  - the blowdown by the salts law, outward;
  - LEVEL_LOW when the basin is below 0.9 of its level with the makeup at its most.
- **`TowerUnit`** (a fact; `TowerFacts`, right after `BoilerFacts`): the basin's identity, the four hidden ports and four accounts.
  - The ports: `makeupIn`, a void at the MAKEUP nozzle; `makeupGive`, a generator on a SPRAY inside contact; `blowdownTake`, a void on a LIQUID inside contact; `blowdownOut`, a generator at the BLOWDOWN nozzle.
  - The accounts: MAKEUP, GIVE, BLOWDOWN and OUT.
  - Its cycle state goes in state format 57, after the boilers'.
- **`TowerCut`** (`IslandCoordinator.Ports`), the boiler's rule: each account is written by one island and the cycle.
  - Every port island ends its slices at the unit's 100-tick cycle tick (`inputThrough`) and starts none past a cycle that has not run (`ready`). The accounts and the basin's sample are therefore exact at the tick, with no logs.
  - Once every port island is through the tick, the cycle moves MAKEUP whole into GIVE and BLOWDOWN whole into OUT, then decides.
  - A void takes its rate in force. A generator gives its account over the time left to the next cycle, at the account's composition and energy per mole.
  - BLOWDOWN_HELD: OUT holds more than 2 cycles of the most blowdown; the blowdown then stops.
  - Each port island is woken at every cycle (`movedAt`), whether its plan moved or not, so a tower's port islands never certify. The merged follow-up "cut-unit outlets certify" lets a boiler's do so: `BoilerCut.woken` wakes a reader only past the deadband (`portRead`, `portWake`). The tower has not taken that rule (open point, below).
- **Ledger and facts:**
  - `WorldTopologyLedger` gets new methods only: `towers()`, `tower(id)`, `towerOf(port)`, `tower(unit)`, and `removeTower` (booked destroyed).
  - Also in the ledger: the towers in `accountTags`, and the `Snapshot` component `towers`, with an overload that keeps the old constructor.
  - The `FluidFacts` rebuild restates the accounts on the axis and keeps a tower's port ids while it is a tower. It removes the unit of a vessel that is no longer a tower, or whose ports are gone.
  - `FluidCheckpointCodec`, four lines at the merged tip: `encodeTopology` passes `world.towers()` (line 265); the load path's empty check (285) and merge of `TopologyState.towers()` (297-298); and the `Snapshot` rebuild (311).

### Port pressures [cand]
- Outer void 0.8 bar, generators 5 bar, as the converter's. The basin's bottom stands at about 1.11 bar, so the blowdown void draws and a generator's valve alone sets its rate.
- **Registration (after the WP5 release):**
  - `FluidWorldAuthority.placeTower` registers the basin and its four hidden ports as one ledger event, then the unit.
    - The blowdown void meets the basin by a LIQUID contact at its node, facing up. The makeup generator meets it by a SPRAY contact one row up, facing up.
    - The outer void and generator stand in the port lanes of the WATER (makeup) and BLOWDOWN nozzle cells, facing out.
    - A refresh keeps every identity, the contents, the tower settings and the blowdown target.
  - `StructureRegistration`, own methods (`towerRole`, `towerServed`, `registerTower`, `towerDevices`) plus one branch each in `place`, `restoreBinding`, `refresh` and `unregister`. The two nozzles are also left out of `ports`.
  - `CoolingTowerDesign.basinOutlet` draws WATER and BLOWDOWN on free cells of the outlet's wall, 2 m to each side, on both tower kinds. No existing nozzle moved; the two are added (the `models-and-sfx` skill keeps existing layouts unless the owner approves a change: this one is the main thread's step "the layout" of 2026-12-09, for the owner's veto).
  - `TowerCut` joins the coordinator's ports, `portCompounds` and the growth.

### Plan 3.8's numbers, recomputed on the model [measured]
| | Plan 3.8 | Model (`TowerLawsTest`) | Run (`CoolingTowerRuntimeTest`, 1200 s mean) |
|---|---|---|---|
| Evaporation, kg/s | 4.1 | 3.6416 | 3.736 |
| Blowdown, kg/s | 2.7 | 2.4277 | 2.511 |
| Makeup, kg/s | 6.9 | 6.0693 | 6.259 |
| Basin TDS, mg/kg | 550 | 550 | 550.0 |

- **Plan 3.8's 4.1 kg/s is corrected.** It is 10 MW taken as latent heat alone. Merkel's rating with a Lewis number of one evaporates 3.64 kg/s (about 89 % of the latent share) for 239 kg/s returning at 308.15 K and leaving at 298.15 K, at the declared ambient (298.15 K, relative humidity 0.5). The rest of the heat leaves the water as sensible heat to the air.
- The blowdown is `E / (n − 1)` at n = 550 / 220 = 2.5 cycles, and the makeup is `E + B`.
- The run's rig takes 10.42 MW, not 10.0 (its basin water sits slightly cooler than the model's outlet). Its evaporation is 2.6 % above the model, and its blowdown and makeup follow, 3.4 % and 3.1 % above.

### Moved references
No process result moved: `BoilerLaws.blowdown` keeps its arithmetic (its body moved into `blowdownAtMost`). Structural references moved with the two nozzles, each exact:

| Reference | Old | New | Bound |
|---|---|---|---|
| Layout revision, natural / mechanical draught (`CoolingTowerDesign`) | 6 / 7 | 7 / 8 | exact; six rows of `compat/layouts/layouts.txt` |
| Tower nozzles (`CoolingTowerGeometryTest`, two tests) | 2 | 4 | exact |
| Chunk budget, mechanical banks / natural tower (`CoolingTowerGeometryTest`) | 450 / 520 | 800 / 1000 | 636 and 771 seen in the failing run |
| Tower facing table (`ProcessUnitTest`) | — | WATER "2+", BLOWDOWN "2+" | exact |
| Tower ports (`CoolingTowerGameTests`) | 2 | 4 | exact |
| Corpus image registrations (`schema-37-towers`) | 70 | 74 | exact; the four hidden ports |

### Payloads and formats
- Facts schema 37, appended with no new number:
  - `FluidDeviceSpec.towerTds`, after the tower's nine fields, behind `optional`;
  - `TowerFacts`, right after `BoilerFacts`;
  - corpus image `schema-37-towers`, written again with a non-empty unit.
- State format 57, appended: `TowerUnit.State` after the boilers' state.
- Wire protocol: no change.

### Outside WP7's files
- `IslandCoordinator.ports` re-weighs every island already registered (one line).
  - A load registers its saved islands before the units' ports are wired, so their first deadline ignored `inputThrough`, the bound desalter, boiler and tower port islands put on their slices.
  - On a reused GameTest world the scheduler check failed: island 5/7/8, deadline 1465 where 1385 was expected.
  - Desalters and boilers carried the same latent fault.
- `TowerCut.stage` and `install`: `placeTower` stages the unit before its event and installs it after. An island compiled by the event or later weighs the ports at once.

### Premises read
- `PassiveStepSolver.againstTower` (line 2573) refuses flow into a tower by any port but SPRAY. `TowerExchange.stream` sums every SPRAY edge [read]. `CoolingTowerPortsTest` proves it holds with no solver change [measured]:
  - the makeup generator's edge meets the basin by a SPRAY port;
  - the fill counts it;
  - the blowdown takes the basin's tags;
  - the run keeps up.
- `IslandCoordinator` dispatches an island's next slice only after its bookings. `Ports.decide` runs at the end of every tick's due deadlines [read]. The cycle needs no scheduler kind of its own.
- A tag boundary is a magnitude (`BoilerCut.credit`) [read; the first rig took it signed and diluted the basin].

### Tests [measured]
| Run | Commit | Classes | Result |
|---|---|---|---|
| `TowerLawsTest`, `TowerControlsTest`, `CoolingTowerPortsTest`, `CoolingTowerRuntimeTest`, `FluidFactsCompatTest` | `716bd26ba` | 5 | 4 + 3 + 1 + 10 + 37 passed; the corpus image `schema-37-towers` written again on its first run |
| `select --since 7a5451791` (after the WP5 merge) | `3f16c8f94` | test 611, holdGates 7, equipmentGates 42 | `equipmentGates`: the layout's six failures were mine and are fixed in `d54a1256d` (revision, nozzle counts, facing table, chunk budgets, layout table) |
| `select --since 3f16c8f94` | `d54a1256d` | test 562, holdGates 8, equipmentGates 42 | holdGates 94 passed; equipmentGates 423 passed; test 3596, 4 failed, none WP7's (below) |
| GameTests `cooling-tower`, `fluid-persistence-certified`, `fluid-world-unloaded`, `fluid-property-reload` | `d54a1256d` | 4 | All 4 required tests passed |
| `select --since d54a1256d` (the audit and the join) | `61ea55032` | test 24 | 163 run, 3 failed (`SimulatorColumnsTest` ×2, `FluidCheckpointCodecTest`, below); `CoolingTowerRuntimeTest` passed with the audit |
| GameTests, the same four batches | `61ea55032` less the join's fix | 4 | `fluid-persistence-certified`, `fluid-world-unloaded`, `fluid-property-reload` passed; `cooling-tower` failed on a dead-end pipe (below) |
| GameTest `cooling-tower` (the join, closed line) | `61ea55032` | 1 | passed |

- **The unit's audit** (`CoolingTowerRuntimeTest`, 10 MW, 30000 ticks) [measured]: per stream, what its void took less what its generator gave equals what its two accounts hold, to 1e-9, in mass and in hardness. Makeup: 17214.564 kg in, 17163.364 kg given, 51.200 kg held. Blowdown: 5837.448 kg taken, 5811.848 kg out, 25.600 kg held. Hardness held: 0.005632 kg (makeup, 110 mg/kg) and 0.007040 kg (blowdown, 275 mg/kg).
- **The join under real registration** (`CoolingTowerGameTests`) [measured]: one pipe line from the BLOWDOWN nozzle to the WATER nozzle, one row out from the wall, is one island holding the makeup's void and the blowdown's generator, off the basin's island; the makeup's generator and the blowdown's void stand in the basin's island. A dead-end pipe at a nozzle belongs to no island (`PhysicalRegistry` line 728), so the line is closed.

- **The four `test` failures are not WP7's** [read, not baselined: no run on a tree without WP7]. No WP7 class is in their stacks, and each cause is read below. WP5's report (side-session notes, `WP5-REPORT.md`) lists the same four as not its own at its run.
  - `SimulatorColumnsTest` (two methods) and `SizingPageTest`: the Chinese keys of WP3, WP4 and WP9 wait for the translation commit.
  - `FluidCheckpointCodecTest.aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSendsTheLoadToTheFacts`: its test catalog has no `hardness` tag, which the `hardness_in_water` record (Q7 B) uses.
- **Four `ProcessUnitTest` methods the lane leaves out** fail on other kinds when the whole class runs: `everyUnitsDecksAreWalkedAndLaddersClimbed`, `aColumnNozzleTakesTheLargestPipeItsPlaceClears`, `everyNozzleNeckAtItsLargestStandsClear` and `everyNozzleLeavesAFreeBlockForItsPipe`. The kinds are FLUID_CONVERTER, a column, STIRRED_REACTOR, GRATE_BOILER and MOTOR, never a tower.
- **CoolingTowerRuntimeTest's rig:** a return port and a supply port stand for the heat load and carry the basin's water back to the spray at 308.15 K one slice later. Its mass and tags are exact. The basin fills at 553 mg/kg, because the makeup dilutes it by 3 mg/kg during the fill.

### Left out
- No GUI for the tower's blowdown target or the unit's readings (rates, alarms). `TowerCut.rates`, `alarms` and `sample` are there for a page.
- No `en_us.json` keys: the alarms reuse the boiler's.
- The salts law follows the inventory, so a basin filling at 1000 kg/s blows down at its most (the boiler's form). A start-up law on the concentration would save that water [candidate for the owner].
- A save between a cycle tick's booking and its cycle loses that tick's sample; that cycle then keeps the rates in force (not exact for one cycle).
- Equipment drawings for the two new nozzles are not regenerated (`tools/equipment-drawings`) and not checked in game. The layout table and the facing table pass. The free-block check is unverified for towers: `everyNozzleLeavesAFreeBlockForItsPipe` fails on MOTOR before it reaches them (the owner lifted that rule on 2026-11-10).
- **A certified port island can replay across a cycle tick** [read; decided A on 2026-12-09, built in the follow-up below]. The unit's "no logs" premise needs every booking of a port island to end at the cycle tick. Awake islands do (`inputThrough`, `ready`). A certified island's replay does not: `Certificates.materialise` caps its target at the fence, the hold, the horizon, `shafts.inputThrough` and `coupling.replayThrough`, never `ports.inputThrough`. The per-cycle wake (`movedAt`) ends a certificate at each cycle tick, and `TowerCut.portsThrough` calls `coordinator.through`, which materialises to the tick; so a cycle decided on time is exact. A cycle decided late (another of the unit's port islands behind at the tick) can find a certified island already replayed past it by a save, a fence, its horizon or a coupling read. Then that cycle moves credits booked after the tick, misses its sample (the rates in force stay), and a replaying generator can overdraw its account (`TowerCut.overdrawn`, the clamped mass logged as an error, mass not conserved). Not seen: the 10 MW run, with certificates on (`CertificatePolicy.defaults()`), ended with no overdraw. Options:
  - A (recommended): cap the replay at `ports.inputThrough` in `Certificates.materialise` (one `Math.min`; the certification follow-up's file; boilers and desalters keep their logs either way);
  - B: give `TowerCut` the boiler's logs and split a crossing booking at the tick;
  - C: keep the tower's port islands from certifying (a new `Ports` hook).
- **Port islands certify little** (fixed in the follow-up below): `TowerCut.wake` wakes the basin's island and the two line islands at every cycle, whether a plan moved or not. The boiler's rule (`portRead`, wake only past the deadband) is the follow-up.

### Follow-up: decision D A, the wake rule, the drawings (2026-12-09)
Commits `9adc352e3` (the cap and the wake rule), `d1e392848` (merge of the batch tip `bd39dcc18`), `3e3797db7` and `551631419` (the natural tower's side roots; `ReplayThroughTest`).
- **D A, built as a ports hook of its own.** `IslandCoordinator.Ports.replayThrough` (default no bound; `Ports.both` takes the smaller) caps a certified island's replay in `Certificates.materialise`, beside the shafts' and the coupling's caps. `ports.inputThrough` alone would not do it [read]: a certified island standing at a pending cycle tick gets `cycleAfter(committed)`, the next cycle, so its replay would pass the tick that has not run; and `inputThrough` is the boilers' and desalters' too, whose replays it would cut at every cycle. `TowerCut.replayThrough` answers the pending cycle (`Run.nextCycle`) while it is at or after the committed tick.
  - The certified island's horizon deadline waits while the cap stands below it (`IslandCoordinator.reconsider` and its check), as behind the coupling's cap. Without that wait a deadline at a passed horizon fires, materialises nothing and is scheduled again in the same pass. `TowerCut` re-weighs every port island after each cycle.
  - `TowerCut.crossed` counts any booking that ends past a pending cycle (logged as `tower status=CROSSED`).
- **The wake rule, as `BoilerCut`'s.** Each plan records what it read (`portRead`): a void's rate in force; a generator's rate and its take over a cycle (on the port's identity and its negation). After a cycle, a reader is woken (`portWake`, `flushPortWakes`) only where the value moved past `VALVE_DEADBAND` (1e-3) plus a trace, or where a generator's account no longer covers a cycle's take. The reads live in the island state that the certification follow-up already saves (`PortReads`).
  - The generators now give the account as the last cycle left it, under the shared margin (`TAKE_MARGIN`, 1 − 1e-6) over a cycle: every slice of a cycle plans the same rate, so a certificate can repeat it. Before, `m / time left` grew by about 1e-6 a slice and a replay would overdraw. The bases are state: `TowerUnit.State` gains `giveBasis` and `outBasis` (state format 57, WP7's tower section, appended).
- **Tests** [measured]:
  - `ReplayThroughTest` (new, coordinator level): a certified through-flow island with a pending cycle 50 ticks on, then 500 ticks of time, a save's read and a checkpoint. It stands at the cycle and books nothing past it, with no spin; once the cycle runs, its certificate replays to the next cycle and stops there. It passes. As the main thread asked, it was not run without the cap.
  - `CoolingTowerRuntimeTest` 10 MW (certificates on): `crossed` = 0 and `overdrawn` = 0. E 3.7359, B 2.5108, M 6.2588 kg/s at 550.0 mg/kg, as before. The audit holds to 1e-9:
    - makeup 17246.820 kg in, 17163.364 given, 83.456 held;
    - blowdown 5837.448 kg taken, 5811.848 out, 25.600 held;
    - hardness 0.009180 and 0.007040 kg.
    - The makeup's held mass rose from 51.2 kg: the generator now gives last cycle's basis.
  - **Certification:** two of the unit's three port islands (ids 15 and 16) certified, for 34165 port-ticks over the run. Before the change, none could: every cycle woke them.
  - `select --since 3046b9dad` at `d1e392848`: test 863 classes (4090 tests), holdGates 65 (all passed), equipmentGates 78 (431 tests). Failures:
    - `SimulatorColumnsTest` ×2 and `SizingPageTest`: the Chinese keys;
    - `LanguageFilesTest` and `UnitTextTest`: the select picked them and they ran by mistake. Both fail until the translation commit;
    - `ReplayThroughTest`: a preemptive timeout ran it off the coordinator's thread. Fixed in `3e3797db7`.
  - GameTests `cooling-tower`, `fluid-persistence-certified`, `fluid-world-unloaded` and `fluid-property-reload`: all 4 passed.
  - `select --since 3e3797db7` at `551631419` (the side roots), with `LanguageFilesTest` and `UnitTextTest` left out of the picks: test 502 classes (3246 tests, 3 failed: `SimulatorColumnsTest` ×2, `SizingPageTest`, the Chinese keys), holdGates 5 classes passed, equipmentGates 42 classes (426 tests) passed. The run between, at `3e3797db7`, had failed `CoolingTowerGeometryTest.towerNozzleNecksStartInsideTheirWalls…`: that root went past the wall's solid into the basin.
- **The drawings** (`tools/equipment-drawings/update.py`, iso, +X, −Z and top views read):
  - The fan tower's two new nozzles stand on its flat basin wall, 2 m each side of the outlet, with a free block between each pair.
  - On the natural tower, the side stubs stopped short of the round rim. The wall falls away 2 m off the outlet's line, and the drawing's facets add an inset. Their roots now start on the wall's mid-line there, at `r + 0.1` m; the outlet's own root is unchanged. The layout revision is unchanged: only the neck's root depth moved, and no cell or face did.
  - At low detail (24 facets) the drawn wall can still sit up to about 0.1 m inside the side roots. The solid and the normal drawing meet.
  - Iso paths: `tmp/equipment-drawings/wp7-towers/sheets/views/INDUCED_DRAFT_COOLING_TOWER-iso.png` and `tmp/equipment-drawings/wp7-natural-fix/sheets/views/NATURAL_DRAFT_COOLING_TOWER-iso.png`. The iso view faces away from the outlet wall, so the nozzles show in the `-+Y` top views beside them.
- The two added nozzles are taken as the main thread's step, for the owner's veto in the batch review.

### Batch review fixes F1, F2, F5, F8, F14 (2026-12-09)
Merged the batch tip `0d6606a6c`; commit `7445705ed`.
- **F1 (blocker): the mechanism is the review's candidate** [measured].
  - The kettle GameTest, split into two placement orders, both held before the fix: "Package icheme:refinery holds no water", with 0 mol booked at the steam line's far void.
  - With the steam line placed only after the boiler's first cycle, the line did not hold: 29 407 mol booked. The first try of that check waited for the shell's registration only, and the boiler's batch was still queued; it held too, so it decided nothing.
  - The fix, in the list-formation stage: `PhysicalRegistry.Host.portCompounds(port, registration)` gets the registrations the compile holds (`current(changed, active, id)`).
    - For a unit port, `FluidWorldAuthority` lets the unit's kind decide: `BoilerCut.cut` goes to `BoilerCut.compoundsOf`, `DesalterCut.cut` to `DesalterCut.compoundsOf`, anything else to none. The slot fallback is gone.
    - `DesalterCut.compounds` answers only for a desalter's port, and `EventPathWorld`'s host follows.
  - In the phase stage, `PortAccounts.onIsland(model, …)` returns null where an account holds water and the island's model is dry. The three cut units' outlets then queue the port's new revision, the growth every other compound gets, and give nothing into the dry island: never a hold.
  - The boilers did not need the tower's stage-then-install order: the compile reads the boiler's kind from its own registrations.
  - After the fix, all 7 GameTest batches pass: `kettle-steam`, `kettle-steam-later`, `shell-boiler`, `cooling-tower`, `fluid-persistence-certified`, `fluid-world-unloaded` and `fluid-property-reload`. Steam booked at the far void:
    - the kettle with every line placed in one call: 29 277 mol;
    - the steam line placed later: 28 209 mol;
    - the shell boiler: 35 mol.
  - Both GameTests now assert steam booked at the line's far end and no hold on the steam line (they had asserted the wiring only).
- **F2:** `TowerCut.cycle` applies one rule to both give accounts, before the sample test: GIVE above `HELD_CYCLES` cycles of the most makeup sets the makeup in force to 0, as OUT above its bound stops the blowdown (`TowerCut.held`).
  - `aHeldBasinStopsItsMakeupBeforeGiveOutgrowsThreeCycles` holds the basin's island for one process hour (72 000 ticks) while its worker fails every attempt. GIVE peaked at 102.4 kg against the 153.6 kg bound (three cycles of 10.24 kg/s over 5 s), the makeup stopped, and the audit stayed exact in mass and hardness.
  - The 10 MW run is unchanged: E 3.7359, B 2.5108, M 6.2588 kg/s at 550.0 mg/kg.
- **F5:**
  - `PortAccounts.take(…, minted)` adds the moles its clamp made, by component.
  - `PortAccounts.back` gives a void's booking back into its island.
  - The three cut units book both through `WorldTopologyLedger.minted` (the port's MINT record, on the constructed totals). The counters and their logs stay for the gates.
  - Energy needed no record: each account's energy is debited and credited at the full boundary energy.
  - `UnitServiceEditTest.aClampIsBookedAsItsPortsMintRecord` covers it.
- **F8:** `TowerControls`' class comment now says which sample is saved: the last decision's, in `TowerUnit.State.sample`, restored at a load. The cycle tick's sample, `Run.sample`, is engine state.
- **F14:** `Placement.edit` calls `refuseUnitChange`, which refuses an edit that turns an island vessel into a cut unit (boiler or desalter) or back. A service change is then a rebuild. `UnitServiceEditTest.aVesselAndACutUnitNeverTurnIntoEachOtherInPlace` covers all four directions, and passes a vessel's and a unit's own edits.
- **Tests** [measured]:
  - `select --since 0d6606a6c` at `7445705ed`: test 401 classes (2702 tests), holdGates 5 classes passed, equipmentGates 1 class passed. No FULL line. `LanguageFilesTest` and `UnitTextTest` were left out of the picks.
  - Failures: `SimulatorColumnsTest` ×2 and `SizingPageTest`, the Chinese keys, as before.
  - `CoolingTowerRuntimeTest`, `UnitServiceEditTest` and the GameTests above pass.
  - The 10 MW run's certified port-ticks rose from 34 165 to 152 026 (counter only; no rate moved).
- **Moved references:**
  - `CoolingTowerRuntimeTest`'s audit "both streams ran": more than 1000 kg each became more than 100 kg each, because the held-basin test takes the blowdown for 300 s only. The other bounds are exact.
  - `ShellBoilerGameTests` timeout: 40 000 ticks became 80 000, to wait for steam.
  - No process result moved.
- **Seen, not fixed (outside the findings):** a generator's booking with a component below 0 (flow into the generator) is dropped by `PortAccounts.take` ("a negative entry takes nothing") in all three cut units, with no record. It is the reverse of F5's REVERSED. It is a candidate: no occurrence was seen.

### F5's mirror: a generator's return credited (2026-12-09)
Merged the batch tip `d3ece924e`; commits `a75a745dc` and the fix commit that follows it. Decided by the main thread: a generator booking's entries below 0 return into its account.
- **Expected:** a booking at a generator port is what the island moved there, by component. Above 0 left the account into the island; below 0 left the island into the port, so the account holds it.
- **What the code did** [read]:
  - Moles: `PortAccounts.take` dropped the entries below 0, so the island lost them and no account gained them.
  - Energy: the account was debited the booking's signed energy (`totalEnergyJoule`, above 0 into the island), which already held the return. No energy term was missing, so no share was added; one would have counted it twice.
  - Tags: the three units summed the tag pass's records at a port without their direction (`TagTransport.Boundary.direction`, +1 into the island, -1 into the port). A generator was debited its return's tags as if given, and a void was credited its +1 records as if arrived. The defaults path used the booking's absolute value the same way.
  - A direction is not always a flow: the tag pass books a negative amount on an account row as the same amount in the other direction (`TagTransport`, the debt rewrite), and books -1 records at a fixed node without moles. So a -1 record can come with no moles back, and a +1 record at a void can be a debt that arrived.
- **The fix, one path for the boiler, desalter and tower cuts:**
  - `PortAccounts.give` takes the entries above 0 (`take`: a clamp is OVERDRAWN and MINT, as F5), adds the entries below 0 to the account, sets the energy to the account's less the booking's, and the tags to the account's less the +1 records plus the -1 records.
  - Each unit counts a return above 1e-12 mol as `returned()` and logs `status=RETURNED`, beside `overdrawn()`. Every amount is credited. No MINT and no clamp: it is a transfer.
  - `PortAccounts.tagsMoved` builds both directions per port node, on the world axis; the defaults path takes the booking's entries above 0 and below 0 apart.
  - A void's account receives `PortAccounts.arrived`: its -1 records, less its +1 records on the account rows only (a debt that arrived). On any other row a +1 record is back flow and stays in the island with its moles (F5's MINT; the ledger mints moles only).
  - The boiler's and desalter's logs carry a return as an arrival row over the booking's span: its moles and tags, energy 0 (the gift row keeps the whole signed energy). The row is written whenever moles came back or a -1 tag record is not zero. `asOf` then rebuilds the account before the booking exactly. No saved field was added. No reader takes a log's last row; `DesalterCut.rate` counts the return row as an arrival, so it reaches the room.
  - The tower has no log; its level law pairs the makeup's net mass (given less returned).
- **Tests** [measured]:
  - `UnitServiceEditTest.aGeneratorsReturnIsCreditedToItsAccount`: the arithmetic. The account changes by the booking's negative, energy by the signed energy, tags by -out +in. No clamp, no mint.
  - `UnitServiceEditTest.aRunningBoilersGeneratorReturnClosesItsAccount`: a running boiler's blowdown account is given a booking by hand, water 0.25 of the account out and 0.5 mol nitrogen back, with tag records both ways.
    - The account closes with the booking in moles (1e-12), energy and tags.
    - RETURNED counts it, `overdrawn`, `clamped` and the constructed totals are unchanged.
    - `asOf` at the booking's start equals the account before it in moles, energy and tags.
    - A second booking gives water only, with a -1 tag record: the account gains the tags, RETURNED does not count it, and `asOf` at its start equals the account before it.
  - `UnitServiceEditTest.aVoidReceivesItsArrivalAndItsAccountRowsDebts`: a plain row receives the -1 records alone; an account row receives them less its +1 records.
  - The boiler's return is run; the desalter's and the tower's return branches are the same calls, checked by reading only (their ordinary path passed in the selection).
  - `select --since d3ece924e` at `a75a745dc`, then `select --since a75a745dc` for the fix (the same picks; `LanguageFilesTest`, `UnitTextTest` stripped; no FULL line):
    - test: 379 classes, 2571 tests. Failures: `SimulatorColumnsTest` ×2 and `SizingPageTest` (the Chinese keys, as before), and the new void test on a tolerance of 1e-17 (0.2 − 0.05 gives 0.15000000000000002). It now compares with `.2-.05` exactly, and `UnitServiceEditTest` passed alone (5 tests).
    - holdGates: 5 classes, 82 tests, passed.
    - equipmentGates: 1 class (`EquipmentShapeCompatTest`), UP-TO-DATE in Gradle both times; its stored result is from 05:26, before this change. Not a pass on this commit.
  - No test run logged RETURNED except the new test, and none logged REVERSED.
  - Select marks the GameTests and the campaign due; they were not run here (the final lane's).
  - `returned()` is read by the new tests only; no gate prints or asserts it yet.
- **Moved references:** none. A return never occurred in a run, so no result moved.
- **Seen, not fixed:**
  - `ColumnOperation` (`PortAccounts.debit`) and `Stills` drop a generator booking's negative entries the same way ("a negative entry gives nothing"). They are outside the three cut units.
  - A generator's solids are debited without the boundary's `solidDirection`, in all three units.

### Fable re-read fixes G1-G3, G6 (2026-12-09)
Merged the batch tip `9007cba4b`. The main thread's items from the Fable re-read of the review fixes; G4, G5, G7 and G9-G11 stay owner notes.
- **G1 (a net return into the makeup):**
  - Expected: what the makeup moved into the basin since the last decision is a net mass, and a return larger than the gift makes it negative.
  - What the code did: `TowerCut` booked the net mass (F5's mirror), but `TowerUnit.State` refused `given < 0`. A net return right after a decision would have thrown "Invalid tower cycle state" on the booking path, which nothing catches.
  - The fix, in the state stage: `State.given` is the makeup's signed net mass, and its check allows a negative value. `TowerControls.Booked.makeupVolume` is signed, and the level law takes it unclamped.
  - `InventoryControl.target` now accepts a signed net mean flow; it had refused one below 0. Its balance was already `max(0, meanFlow ± change / elapsed)`, and callers that pass a flow of 0 or more are unchanged.
  - State 57 is this batch's own number: no bump. Both `FORMATS.md` rows now say the field is the net mass, signed. The facts reader reads any finite value.
- **G2 (a generator's solids by direction):**
  - The three units merged each port node's solids without `solidDirection`. A generator then debited a return's solids from its stock, clamped at 0, and never credited them.
  - `PortAccounts.solids` keeps each node's solids by direction, as `tagsMoved` does for tags.
  - `PortAccounts.give` books both directions: +1 leaves the stock. -1 joins the account, its crystals melted into the moles at their energy offset (`PortAccounts.melt`, the void's own rule, now shared) and the rest into the stock. Its javadoc's closure claim covers solids.
  - A void's arrival takes the -1 solids. Its +1 solids are back flow and are logged with REVERSED.
  - The boiler's and desalter's return row carries the returned solids and the crystals' energy, so `asOf` stays exact. RETURNED counts a return of moles or solids.
- **G3:** the cycle's own bookings (`BoilerCut.moved`, `DesalterCut.moved`) now book their clamp at 0 as the port's MINT record, as a booking's clamp is.
- **G6 (cleanup; main, test and the GameTests searched first):**
  - Deleted `BoilerCut.compounds` and `holds`, `DesalterCut.compounds` and `desalter`, `TowerCut.less` and `none`. The kept `compoundsOf` carry their javadoc.
  - The two orphaned javadoc blocks in `PortAccounts` now sit above `onIsland(List, List, double[])` and `take`. `HELD_CYCLES` names GIVE and OUT.
  - `DesalterCut.mine` keeps its rule, a slot port that is not a boiler's. Its javadoc now says why that is a desalter's: only boilers and desalters name ports by slot (`UnitPorts`). That is the same answer `compounds` gave.
- **Tests** [measured]:
  - `select --since 5a83a43fa` (after the merge of `9007cba4b`; `LanguageFilesTest`, `UnitTextTest` stripped; no FULL line):
    - test: 547 classes, 3498 tests. One failure, the new solids test: a solid id without a namespace. It was fixed, and `UnitServiceEditTest` passed alone (6 tests).
    - holdGates: 13 classes, 94 tests, passed.
    - equipmentGates: 14 classes, 138 tests, passed.
  - `CoolingTowerRuntimeTest.aNetReturnIntoTheMakeupSavesLoadsAndDecides`: a 20 kg net return into the makeup's generator right after a decision. `given` reads -20.000 kg; the state survives `encodeTopology` and `decodeTopology` equal; a cut that loads it decides (next cycle 6037 to 6237, makeup 10.24 kg/s, blowdown 0).
  - `UnitServiceEditTest.aGeneratorsReturnedSolidsJoinItsAccount`: 0.3 kg of sand given, then 0.018 kg of ice and 0.1 kg of sand back. The stock is 0.8 kg, the ice melts into the water, and the energy closes with the offset.
  - The F2 test's GIVE peak is unchanged: 102.4016 kg.
  - The selection marked the GameTests and a campaign due (`InventoryControl` changed). The GameTest batches that place boilers and towers ran: `kettle-steam`, `kettle-steam-later`, `shell-boiler` and `cooling-tower`, all 4 passed. No GameTest batch places a desalter (`review-operation` is a hand-check world). No campaign.
    - Steam booked at the far void when each test passed: kettle 30 011 mol (29 277 at `7445705ed`), kettle later 29 052 (28 209), shell boiler 10.8 (35). A test passes at the first tick its condition holds, so these counts are not references. The batch's other fixes merged since `7445705ed` (WP4, WP8) are the candidate for the move: none of G1-G3 acts in a sound boiler run.
    - The log's `fluid_presentation ... Invalid heat side presentation` errors (`ViewBuilder.poolHeat`) were already in the run at `7445705ed` (113 there, 131 here). Not WP7's.
- **Moved references:** none expected. The tower's net makeup was never below 0 in a run (the state would have thrown), no tower port carries solids, and the cycle's clamps are 0 in a sound run. The 10 MW run's own line was not kept: the follow-up single-class run replaced the stored XML. The test's 5 % bounds passed.

## WP10 The tutorial's Steam chapter (2026-12-09, sub-thread `steam-wp10`, branch `claude/steam-wp10-ce9af0`)

Start commit `ea70d168f` (the batch tip; the select base). Commits, in order:

| Commit | What |
|---|---|
| `bf2dccbbf` | 1, the trigger: `BoilerCondition`, `TutorialTriggers.BOILER_STATE` (`boiler_state`), `boilerShown(player, pressure, set, steam)` |
| `74385d284` | 2, the chapter: `guide.json` (nine steps after Start-up), the cards `water` (`WaterCard`) and `blowdown` (`Blowdown`, on `BlowdownCase`), `advancement/tutorial/steam/*.json`, `control/loop` re-parented to `steam/condensate`, eight glossary terms, `en_us.json` lines |
| `4ae8b1b28` | 3, tests: `BoilerConditionTest`, `SteamCardsTest`, `GuideCoverageTest` |
| (this document) | 4, this section, the README line and `tools/tutorial-renders/SteamRender` |

### What was built

- **The trigger.** `boiler_state` is a SERVER criterion with two optional conditions: `band`, |drum − set| at most
  that share of the set, and `steaming`, the steam rate above 0. The running step asks `band` 0.02 and `steaming` true
  (plan 8a [cand]). A drum with no cycle yet (pressure null) or no set meets no band. The drum floor is the delivery
  pressure, 0.2 bar under a default set of delivery + 0.2 bar. At 10.2 bar that is 1.96 % under the set, so it
  passes. A shut header peaks at 1036 kPa on a 1020 kPa set (WP3 gate), 1.6 % over, which also passes. A shut header
  sends no steam, though, so `steaming` refuses it. `BoilerConditionTest` holds those cases.
- **The hook** (`3f89a4db4`, after WP8's merge at batch tip `f8be28ab8`): `FluidNetwork.deliver` calls
  `boilerShown(player, boiler.pressure(), boiler.setInForce(), boiler.steam() == null ? 0 : boiler.steam())` where the
  view carries a boiler, beside the still's line. It is a read of the published view: no process update, no wait. A
  view before the first cycle has no pressure and meets no band.
- **The chapter** (plan 3.12): `water` (card), `boiler` (page `equipment_shell_boiler`; `equipment_built` kind
  `SHELL_BOILER`), `steam` (`boiler_state`), `blowdown` (card), `scale` (read), `kettle` (page `equipment_kettle`),
  `superheat`, `towers`, `condensate` (read). It sits after Start-up and before Control. Terms, each defined at its
  first use: hardness, saturation, blowdown, cycles of concentration, scale, condensate, superheat, makeup. The
  supplies are named in the `boiler` step: feedwater to the inlet, and coal, fuel or power to the heater.
- **The cards.** `water`: a pot and a slider up to 90 % boiled off. Hardness and dissolved salts rise as 1/(1 − x)
  from the intake's 110 mg/kg each (`water.json`, `FoulingLaw.INTAKE_HARDNESS`). `blowdown`: a stepped slider, 500 to
  5000 mg/kg in steps of 500 (`BoilerLaws.TDS_MIN`, `TDS_MAX`). It shows cycles, blowdown, heat lost and process
  hours to FOULED from plan 1.3's balance on `BoilerLaws.KAPPA`, `SCALE_DENSITY`, `SCALE_CONDUCTIVITY`,
  `KETTLE_FLUX` and `FoulingLaw.FOULED`, with steam-table enthalpies at 10 bar.
- **The blowdown valve's limit on the card.** The unit blows down at most `B_max` = 0.1 `S_cap`. At the design load,
  `S_cap`/1.2, that is 12 % of the steam (`Blowdown.MOST_BLOWDOWN`). On intake water a 500 mg/kg target asks 28.2 %
  and 1000 mg/kg asks 12.4 %, so those two positions would give HIGH_TDS. The card draws their blowdown bar red and,
  where there is room, adds "More than the blowdown valve gives at full load". From 1500 mg/kg up (7.9 %) the card
  is within the limit.
- **Renders.** `SteamRender` draws the two cards on their own (`steam-card-*-bare.png`, at the 330 by 140 and 176 by
  120 card areas of `CardViewTest`, light and dark) before the guide's page. The first renders showed cut text in the
  narrow area ("Hardness: 110", "Cycles of conce"). Fixed: the readings wrap, and the labels stand over full-width
  bars where they do not fit in half the width. Seen again, nothing cut. The guide's own frames (`steam-step-*`,
  `steam-card-*`, the terms) wait for WP4's page.

### The blowdown card against plan 1.3 [calc on `BlowdownCase`'s formula; `SteamCardsTest` holds each within its tolerance]

| Target mg/kg | Cycles | Blowdown % of steam | Heat lost % | Hours to FOULED | Plan row |
|---|---|---|---|---|---|
| 1500 | 13.6 | 7.91 | 1.08 | 867.7 | 13.6, 7.9, 1.1, 867 |
| 2500 | 22.7 | 4.60 | 0.63 | 577.7 | 22.7, 4.6, 0.6, 577 |
| 3000 | 27.3 | 3.806 | 0.52 | 505.6 | 27.3, 3.8, 0.5, 505; WP3's unit measured 0.038061 |
| 3500 | 31.8 | 3.24 | 0.45 | 454.2 | 31.8, 3.2, 0.5, 454 |

### Names this chapter takes from packages not yet merged (checked when each merges)

| Name | Where used | Package | Checked |
|---|---|---|---|
| `EquipmentShape.Kind.SHELL_BOILER` | `steam/boiler.json` (`equipment_built` kind) | WP4 | checked at the merge `da5d05578` (batch tip `9e066b0b7`) |
| page `equipment_shell_boiler` (`pages.json`), its reference item, film and lines | `guide.json` step `boiler` | WP4 | checked at the merge `da5d05578`: the page is in `pages.json` |
| `FluidView.Boiler` with `pressure()` (Pa, nullable), `steam()` (kg/s, nullable; null passed as 0), `setInForce()` (Pa: the held set where a plan holds it, else the stored set) (WP8's names, 2026-12-09) | the `deliver` hook | WP8 | checked at the merge `a26c20c10`; the hook compiles on them |
| the boiler page's help tour (`tours.json` `fluid_device.boiler`, 7 stops, lines `tutorial.icheme.tour.fluid_device.boiler.1` to `.7`) | plan 3.12 | WP8 | checked at the merge `a26c20c10` |
| the kettle's steam service, its words "bypass" and "drum pressure" | step `kettle` (page `equipment_kettle`, which exists) | WP5 | checked at the merge `54c9dc8e9` (batch tip `7a5451791`): the shape field is `EquipmentShape.Service.STEAM_GENERATOR` (`steamService()`), the datasheet line reads "Steam service: ..." (`gui.icheme.vessel.kettle_steam_service`), "Bypass" is the heat side's label (`gui.icheme.fluid.bypass`). The constructor's row (batch tip `5bdd75298`): a "Service" group after Size, choices "Reboiler" and "Steam generator" (`gui.icheme.equipment_constructor.service.*`); the step now reads "Build a kettle with Service set to Steam generator: a hot process stream boils its water. Its bypass and drum pressure set the duty." "Drum pressure" is the boiler page's reading (checked at the WP8 merge) |
| the tower's makeup and blowdown | step `towers` | WP7 | checked at batch tip `bd39dcc18` (fast-forwarded): `TowerLaws` and `TowerControls` hold the basin's level by the makeup and its dissolved solids by the blowdown, through `TowerCut`'s hidden ports at the nozzles of roles WATER and BLOWDOWN. The game names those nozzles "Water" and "Blowdown" (`gui.icheme.vessel.role.*`). No float valve is visible to the player. The step now reads "Pipe makeup water to its Water nozzle and its Blowdown nozzle to a drain: both run themselves" (`dc51595d8`). The target's entry (`TOWER_TDS` on WP8's page) is still being built, so the step does not name it. HIGH_TDS and LEVEL_LOW reuse the boiler's alarm keys |
| the boiler page's words | step `steam` | WP8 | checked at the merge: the page's labels are "Drum pressure", "Drum pressure set" and "Delivery pressure"; the step now reads "the drum pressure holds at its set, at saturation, above the delivery pressure" (`3f89a4db4`) |
| the card's heated area | the hours to FOULED | WP5 choice C, WP4 | at `9e066b0b7`: the shell boiler's heated area is its rating over `ShellBoilerDesign.RATED_FLUX`, 26 kW/m², not plan 1.3's 40. The card now shows the shell boiler at its rating: `BlowdownCase.of(target)` takes `RATED_FLUX`, and the plan's table stays pinned at `PLAN_FLUX` 40 kW/m² in `SteamCardsTest`. **Moved on the card:** hours to FOULED at the default target, 505.6 to 777.9 h (times 40/26); at 500 mg/kg 2369 to 3645 h; at 5000 mg/kg 362 to 557 h. Cycles, blowdown and heat lost do not move. A stream-heated kettle raises steam at the rate its heat comes in (choice C); the card does not show a kettle |

### Tests [measured]

- Added classes run by name (`test`, `--max-workers=4`, the record init script): `BoilerConditionTest` 3/3 at
  `4ae8b1b28`; `SteamCardsTest` 3/3 again after the valve-limit check.
- **Selection** at `3f89a4db4`: `select --since f8be28ab8`, the batch tip merged at `a26c20c10`. Since then the branch
  holds only WP10's own files (29 files). It picked test 444/796, holdGates 7/12, equipmentGates 14/44, columnGates
  none, regression skipped, no FULL. `LanguageFilesTest` and `UnitTextTest` were struck (the translation commit's).
  625 lines in `tmp/wp10/picks2.txt`; `test holdGates equipmentGates`, `--max-workers=4`, `--continue`, the record
  init script.
  - **Run 1:** test executor 23 died of a JVM fault, a C2 compiler internal error (`type.cpp:1283
    ShouldNotReachHere`) while compiling `Stills::arrive`. That is a JDK defect, not a test result; `hs_err` and
    replay are in `tmp/wp10/`. 276 test classes had run by then: 1788 tests, 34 failed. holdGates 53 tests and
    equipmentGates 160 tests were green.
  - **Run 2:** the 170 picks with no result from run 1, taken from the pick file (`picks2-rest.txt`). 168 classes,
    1126 tests, 21 failed.
  - **Together:** 444 test classes, 2914 tests, 55 failed, all for reasons outside WP10's code:
    - **51, WP4 not merged yet:** every class that loads `GuideFile` stops at "Unknown page: equipment_shell_boiler".
      `GuideCoverageTest`'s kind check finds no `SHELL_BOILER`. `TutorialTextTest` fails in its initialiser on the
      same guide load.
    - **3, the translation commit's:** `SimulatorColumnsTest` (2) and `SizingPageTest` (1) find WP9's new keys too
      wide or missing in Chinese (`gui.icheme.flowsheet.door.blowdown`, `tile.shell_boiler`,
      `sizing.water_hardness`, ...).
    - **1, the Q7 record against a test fixture:** `FluidCheckpointCodecTest.aStateNamesItsTagsSoAnAddedTagLoadsExactlyAndARemovedOneSends`
      reports `hardness_in_water.json: uses[1].tag: unknown tag hardness, not a solutes record`. It was picked
      because `TutorialTriggers` changed; WP10 touches no material or reaction file.
- Not run: select's "gametest due" (`FluidNetwork` changed) and "campaign due" lines, which belong to the build
  thread and the final lane. No GameTest places a boiler page.
- **After WP4's merge** (`da5d05578`, batch tip `9e066b0b7`): `select --since 9e066b0b7` picked the same set (444 test
  classes, holdGates 7, equipmentGates 14; 625 lines), at `609e99ab1`.
  - **Run 3:** 276 classes, 1800 tests, then test executor 8 died of the same C2 fault on `Stills::arrive` (it
    reproduces; `hs_err` in `tmp/wp10/`). Failures: the three Chinese layout gates, and `GuidePageTest`, whose
    hard-coded chapter list lacked `steam`. The guide's door shows all ten chapters; the list is fixed in `4bf702bca`.
    holdGates 53 tests and equipmentGates 163 tests were green.
  - **Run 4:** the 168 classes run 3 never reached, plus the edited `GuidePageTest`: 169 classes, 1136 tests, all green.
    That includes `GuideCoverageTest`, `GuideFileTest`, `TutorialTextTest`, `PhotoCoverageTest`, `CardViewTest`,
    `EquipmentInfoCoverageTest` and `PageFilmsTest`. All 51 failures from before are gone, and
    `FluidCheckpointCodecTest` now passes (the Q7 thread's fix).
- **The renders after WP4** (`renderTutorialGuide -PtutorialGuideOnly=steam`, `tmp/wp10/renders/`) showed two
  defects in the 320 by 240 window:
  - The blowdown card's slider label ("Total dissolved solids target") left no room for the slider. The guide page
    gives the slider what the label and Back leave. The labels are now one or two words, as the other cards' are:
    "Target" and "Boiled off". The card's top line names the target in full ("Dissolved solids target: 500 mg/kg",
    the boiler page's wording) and wraps.
  - Fixed in `79ad8655d`, seen again: nothing cut, both sliders shown, at both sizes in both themes.
- **Run 5**, for the fixes: `select --since 609e99ab1` at `79ad8655d`, 368 test classes, holdGates 5, equipmentGates
  14. Result: 367 classes, 2333 tests, 3 failed (the Chinese layout gates); holdGates 51 tests and equipmentGates 163
  tests green.
- **After WP7** (batch tip `bd39dcc18`, a fast-forward, with WP10 merged), at `dc51595d8` (the towers step):
  `select --since 79ad8655d` (my last pass) picked test 648/799, holdGates 12/12, equipmentGates 42/44, no FULL;
  985 lines.
  - **Run 6:** test 633 classes, 3994 tests, 3 failed (the Chinese layout gates). Test executor 3 then ran out of heap
    (`-Xmx512m`, "failed reallocation of scalar replaced objects") in `UnitFilmsTest` building the crude unit's film,
    after many classes in that JVM. holdGates 103 tests and equipmentGates 426 tests were green.
  - **Run 7:** the 15 classes run 6 never reached, plus `UnitFilmsTest` and holdGates' `CrudeUnitSampleTest`: 16
    test classes (66 tests) and holdGates, all green.
- Not run: select's "gametest due" (`CoolingTowerGameTests`, `KettleSteamGameTests` and `FluidNetwork` changed) and
  "campaign due" lines, which belong to the build thread and the final lane.

### Open points

- **The photo is missing.** The chapter shows the `start` photo (a flare stack); `PhotoCoverageTest` needs one. The
  main thread's decision (2026-12-09): option B, no download; the owner approves a download of a boiler photo in person.
- **The renders.** `SteamRender` (`renderTutorialGuide -PtutorialGuideOnly=steam`) waits for WP4's page, like every
  guide render.
- **The code guide** (`tutorial.md`): the criteria list, the chapter count and the test counts (`GuideCoverageTest` 13,
  the new classes). Left to WP11's code guide update.
- **κ's anchor, decided by the main thread (2026-12-09).** κ stays at plan 1.3's anchor: about 500 process hours
  to FOULED at 40 kW/m². On WP4's shell boiler (26 kW/m² at its rating) the default fouls at about 778 h. That is
  physical: the deposit per area follows the flux. The card's moved hours stand.
- **The JVM C2 crash, for WP11.** Twice, a test executor died while C2 compiled
  `com.wormzjl.icheme.runtime.fluid.Stills::arrive` (`type.cpp:1283 ShouldNotReachHere`, JDK 21.0.11). The reports
  are `D:/Minecraft/Modding/1.21/CreateChemE/.claude/worktrees/steam-wp10-ce9af0/tmp/wp10/hs_err_pid240.log` and
  `hs_err_pid38596.log`, with `replay_pid240.log` and `replay_pid38596.log` beside them. It can hit the final lane.
- **Not in this chapter.** No card for the throttle's superheat, and no softener step (no softener exists; the next
  package).

## WP11 Merge preparation (2026-12-09, sub-thread `steam-wp11`, branch `claude/steam-wp11-2a812c`)

From the batch tip `2c4b598c6` (main 0.41.0 merged in). Followed the `merge-prep` and `translation-commit` skills.

- **Translation commit** `3aa2f10dc`: zh_cn, fr_fr, es_es and ja_jp take en_us's 218 new lines (en_us changed or
  removed none). `check.js`: OK 6609 keys in each; `status-words.js`: no status word dropped in a new line; the three
  new alarm names stay in English, as every existing alarm name does. Lines over the constructor's widths were
  shortened by `width.js` (fr and es `shell_boiler.held`). The older `english_changed` lines `stale-translations.js`
  lists (zh 43, ja 17, fr 6, es 2) predate the batch and were left. `LanguageFilesTest`, `UnitTextTest` and the three
  Chinese flowsheet gates (`SimulatorColumnsTest` x2, `SizingPageTest`) run in the final lane: `select --since
  2c4b598c6` picks 458 lines after the lang files (the tutorial text loaders read them), the lane's own selection.
- **CHANGELOG** and **FORMATS.md** `5989f308a`. FORMATS.md: the two `icheme-41` paragraphs joined, naming the rules
  sync's `contents`, the assembly page's water readings, the boiler view and set points and the tower water and target;
  WP6's `CoolerKinds` in the shape fields 20 row; `BoilerFacts`' place (`TowerFacts` is now last); checked against
  `FluidCheckpointCodec.VERSION` 57 (`TowerUnit.State` with `giveBasis` and `outBasis`), `FactsSection.SCHEMA` 37,
  `EquipmentShapeCompatTest.SHAPE_FIELDS` 20 and `NetworkProtocol.VERSION` `icheme-41`. Main 0.41.0 holds 56,
  37, 19 and `icheme-40`: the numbers are free. WP1's rules sync change rides in `icheme-41` with WP5's and WP6's.
- **Code guide** `1cb438c4f`: new chapter `steam-generation.md`; `README.md` 149 lines; snapshot lines at
  `2c4b598c6`. Where the code differs from the plan, the guide follows the code (capacity on the network's enthalpies,
  the tower's 1 m basin depth, no solids nozzles on the shell boiler).
- **Tutorial:** the Steam chapter is WP10's (nine steps, eight terms, the shell boiler's equipment page); nothing a player
  meets is left without its step. Open: its photo (WP10's open point).
- **Tooling cleanup:** the batch added no `tools/` folder (it extended `tutorial-renders` with `SteamRender`, and
  `heat-gui-renders` and `equipment-drawings`, all kept); no earlier folder became single-use. `main-reach.pl` lists
  six unreached classes, all older than the batch (compat bridges and `ConversionLines`); no probe, switch or Gradle
  change in `src/main` or `build.gradle`. Nothing removed.
- **Read in the code, for the main thread** (candidates, not tested): `FLAME_OUT` is in `EquipmentAlarm.BOILER` and
  offered as a fired boiler's channel, but no boiler code raises it; the `BOILER:` channels may be offered only where
  the binding's node 0 is the drum, and a kettle in steam service registers its tubes first.
- **F7** `aa98db466`: the state format row (line 12) names `TowerUnit.State` beside `BoilerUnit.State`.
- **The final lane, once, at `4c1bd1f22`** (main `7e4087325`; no other Gradle run, no dev client; console log in the
  worktree's `tmp/wp11-lane/`, the lane folder `tmp/merge-lane/head/`). Selection: test 636/802, holdGates 12/12,
  columnGates 84/88, equipmentGates 37/44, no FULL.
  - Tests: 5004 run, 2 failed, both missing or overlong English lines, not translation lines:
    `UnitTextTest.everyUnitsWordsFitTheirScreens` ("no gui.icheme.vessel.unit_support.shell_boiler": en_us has no
    support line for the shell boiler, WP4) and `TutorialTextTest.everyTextHasItsEnglishLineWithinTheLimits`
    (`tutorial.icheme.guide.steam.towers` over 25 words and over 2 sentences, the towers step as reworded in
    `1b8448237`). `LanguageFilesTest` and the three Chinese flowsheet gates passed. No JVM crash, no heap failure.
  - chain-100 exact (deviation 0 on every measure). The 33 junction lines and `MIXED_GAS_COST` printed; no stored
    junction file in the 0.41.0 lane folder to compare with.
  - GameTests: all 187 required passed.
  - Campaign: cold 16 of 18 clean (226 E6, 514 E8), coking 30 of 36 (6 E1; 246, 279, 431, 621, 908 E5), bundled 14 of
    14. The same seeds and classes as the 0.41.0 lane (`valve-law-seed156-5d1cc1`): no new hold, so no replay.
- **The lane's two English lines**, main thread `9dc93d7ff`: the shell boiler's support line (the desalter's wording)
  and the towers step back to WP10's text (25 words, 2 sentences).
- **The second lane** (`LANE_SINCE=4c1bd1f22`) at `f32ca0a0d`, after the two keys' translation top-up: test 90,
  holdGates 1, equipmentGates 2; chain-100, GameTests and campaign not due (nothing they load changed). 677 tests,
  1 failed: `UnitTextTest` found the solid heater line at 468 px (fr_fr) and 494 px (es_es) against 411 px.
  - `4117a2c0d`: that line shortened (fr 356, es 366 px). `select --since f32ca0a0d`: 1128 tests, 0 failures.
  - `848cda7df`: every new `vessel.*` line measured in five languages with `width.js`, since the test's fixture renders
    only the solid heater. Over 411 px and shortened in every language: `shell_boiler.heater.fuel` (en 434, fr 593,
    es 506), `kettle_steam_service` (en 422, fr 598, es 575; es had the heating backwards), fr
    `kind.shell_boiler.fuel` (415). All now at most 406 px. `select --since 4117a2c0d`: 2792 tests, 0 failures.
  - `git ls-files -i -c --exclude-standard` empty. Merged into the batch branch at `07595e1d5`.
