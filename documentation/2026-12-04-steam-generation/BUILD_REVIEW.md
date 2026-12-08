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
