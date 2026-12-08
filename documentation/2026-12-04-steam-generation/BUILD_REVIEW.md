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

### Left out

- The `hardness_in_water` record and Q7 (the brief). FUEL burning and NO_FUEL (WP4): the fuel plan is 0 and gate 6
  has no FUEL case. The kettle's shell in steam service compiling no node (WP5: no `service` field yet); the level
  volume is `0.65 h` for every boiler. The drum set's edit path in `FluidNetwork` (WP8); `BoilerCutTest` tests the
  refusal through a registry edit.
- A shared base for `DesalterCut` and `BoilerCut` (their account and log machinery is a copy): a follow-up.
- `FormatsTableTest`: no number moved (state format 57, facts schema 37), so no row value changed; the rows' text did.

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
- **Tower.** `TOWER_TDS` and `BuiltInInputs.towerTds`/`towerReading` are built; no host offers them and no reader reads
  the value until WP7 merges (`ControlOutputs.sets` passes `tower` false).

### Payload changes (display-only or edit form; no protocol number, the constant untouched)

- `FluidView` (live JSON): the appended nullable `boiler` record, with `BoilerHeld`.
- `FluidView.Boiler`: the appended nullable `inventory` (`BoilerInventory`: `liquid`, `vapour`, mol per component on
  the world list); a boiler's view now carries `contents` (`FluidView.Contents`: `waterHardness`, `waterTds`,
  `waterConductivity`). Display only.
- `FluidNetwork.Controls` (the edit form JSON, both ways): the appended nullable `boiler` (`BoilerSets`: delivery, set,
  tds, limit).
No saved format changed: no facts or state field, no shape field (state 57 and shape fields 20 untouched).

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

### Open

- Open to the parent's veto: `BOILER_TDS` and `TOWER_TDS` take kg/kg (SI, `Dimension.FRACTION`) where the plan writes
  the range in mg/kg; a program writing 3000 meaning mg/kg clamps to 5000 mg/kg at the read. The page shows mg/kg.
- Files outside the brief's list (for WP4 and WP5's merges): `BoilerCut` (`held`, the sets in force made static),
  `BoilerView` (new), `ViewBuilder` (`boilerView` and its one dispatch line), `FluidView`, `FluidNetwork` (`BoilerSets`,
  the edit), `FluidDeviceScreen`, `ControlHosts` (the group's offer), `HoldLaws`, `ControlLaw`, `en_us.json`.
- No JUnit test runs `ViewBuilder.boilerView` itself (it needs a world); `BoilerViewTest` covers `BoilerView.of` and the
  tank it builds.

- WP4 and WP5: check the page and the channels on their units after their merge (the parent's message).
- WP7: wire `TOWER_TDS` and the tower's `tds` channel.
- No in-game check (the brief).
