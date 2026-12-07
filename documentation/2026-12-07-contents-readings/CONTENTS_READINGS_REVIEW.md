# Contents readings: salt, hydrogen chloride and pH (2026-12-07)

The owner's four points (2026-12-07):

1. Desalter brine should contain the washed salt (it should be a simple phase transfer).
2. Crude initial salt content is not normal. (Later the same day: the desalter's page read "Salt 213196.7 mg/kg".)
3. Overhead water should contain HCl.
4. pH should be a result of content concentration, not representing content itself.

Every finding below is read from the code or computed by hand unless it says measured. No stored result of the salt or
desalter tests existed, and the owner's dev client ran during the work, so no test ran.

## Expected (test world, medium crude)

| Stream | Value | Basis |
|---|---|---|
| Crude in | 150.0 mg of sodium chloride per kg of oil | 91 mg/kg of chloride, 16.67 % of it hydrolysable (the assay) |
| Desalted crude | 14.9 mg/kg | 90.1 % removal at 5 % wash water and 120 °C (the desalter's design point) |
| Brine | about 2 700 mg of sodium chloride per kg of water (0.27 wt%) | 0.901 × 150 / 0.05 |
| Overhead water | about 970 mg of hydrogen chloride per kg of water | the sample's pH 1.574: 0.0267 mol/kg |

## What the code does

### F1. A stream read from a junction was scaled by the buffer over the state (point 2; fixed; a candidate for the owner's number)

The owner's whole table (2026-12-07, second screenshot) fits it: sulfur 2 185.35 wt%, nickel 21 853.6, vanadium
58 276.1, asphaltenes 5 827.61, resins 8 741.41, the acid number 437.07 and the salt tag alone are each 1 456.90 times
the medium crude's own values, one factor on every carrier, as a buffer over a state gives. The salt is not removed, so
the stream is the crude before the desalter. The salt row's 1 421.2 is lower only because the hydrolysable chloride
reads 0.8531 of its share (F8). The "1 421 kg on 1 kg" below was a guess from the salt row alone; the factor is
1 456.90. The page after the fix is the last check (expected: sulfur 1.50 wt%, salt about 146 mg/kg).

Before that screenshot the text here read: not confirmed as the cause of the 213 196.7 the owner saw: it holds only if that row is a nozzle's entering stream and
the other oil rows of the same table are scaled alike (sulfur about 2 130 wt%). If the sulfur there reads normally, or
the salt climbs over time, the cause is elsewhere; the open path is `DesalterCut.credit`, where an outlet account gives
its moles whole and only the tags the island's pass booked. The vessel's own Contents table (`ViewBuilder.unitView`)
does not use this path.

`TankOutlets.leaving` gives a nozzle's stream its donor's tags per mole of the carrier in the tag's scope. It took the
scope's moles from the donor's property state. A junction's state is its buffer's property state, on another amount than
the buffer (`PassiveNetwork.mintedJunction`: the state's composition at the buffer's mass), and its tags stand on the
buffer. So every row of a stream entering a vessel from a junction read the true value times the buffer over the state.
213 196.7 / 150.01 = 1 421.2: a 1 421 kg buffer on a 1 kg state gives the owner's number (the state's mass is a
candidate; the mechanism is read). The other oil rows of that stream were scaled alike (sulfur would read about 2 130
wt%). The tag pass has the right rule (`TagTransport`: "a junction's state is a buffer's relaxation state, not its
amount"): the stock's moles split by the state's phase shares. The engine's numbers were not affected, only the page.

Fix: `TankOutlets.leaving` takes each scope's moles as the stock's moles times the state's share of the carrier in that
scope. A vessel's stream is unchanged (its stock is its state's amount). Test:
`StockContentsTest.aStreamFromAJunctionReadsItsBuffersContentsNotTheBufferOverItsState`, compiled, not run.

### F7. A junction's own pH read its acid on the buffer and its water on the state (point 4; fixed)

`TankOutlets.contents(axis, node)` serves a pipe's, a filter's and a heat side's junction too (`ViewBuilder`). It took
the tags and the acid from the buffer and the free water's kg from the state, so a wet junction's pH read
log10(buffer over state) too low: 3.15 units at 1 421. Fix: the phases' moles and the free water are the stock's moles
times the state's phase shares. Test: `StockContentsTest.aJunctionsWaterReadsItsPhOnItsBuffer`, compiled, not run.

### F8. The crude reaches the desalter with 14.7 % of its hydrolysable chloride gone (traced to H-102; left as it is, owner 2026-12-07)

From the same table: the hydrolysable chloride is 0.8531 of its share of the other rows. The record
`chloride_hydrolysis` (window from 393 K; 5 % in 60 s at 150 °C by its own fit) needs about 190 s at 150 °C for that.

Traced 2026-12-07 (mechanism read, numbers computed by hand from the owner's client log of 18:18; no run measured it):
the startup heater H-102. No transport defect: the chlorine is kept, as `acid_chloride`.

- Where the record can act: a first-order record gets a term only on a vessel or a heat side whose state lies in its
  window (`Reactions.vessel`, `Reactions.side`: the hotter end at 393 K or more, oil liquid moving). A junction and a
  plain pipe get none. Before V-101 the crude passes the crude sides of pumparound coolers 1 and 2, then H-102's two
  coils (`CrudeUnitPlant`: `DESALTER_AFTER = 1`).
- H-102 is a vertical heater 11.0 by 20 (log: `startup_heater cold_start_MW=37.0 ... running_inlet_C=131.5`). Its rated
  duty is 35 × (π²/2 × 10.4 × 19.5) / 0.7 = 50.0 MW (`UnitRatings.heaterDuty`), and its coils hold 1.269 m³ per MW
  (`SizedPassages.coilVolume`): 63.5 m³. In the steady run it does not fire, and the crude still runs through both coils.
- The crude: 167.39 kg/s at the charge pump's set flow (log), about 0.20 to 0.21 m³/s at 131.5 °C (780 to 820 kg/m³
  assumed). Residence 296 to 327 s. k(404.65 K) = 180 × exp(−5190 / 404.65) = 4.84e-4 1/s.
- X = 1 − exp(−k τ) = 13.4 to 14.6 % in H-102 alone; 14.69 % needs 328 s. Cooler 2's crude side (hot end 131.5 °C) adds
  a fraction of a percent. The same sheet's H-101 reads 335 s in one coil (stored `SampleReactionsTest` output).
- The acid made lands on the crude's lightest cut that holds liquid (`water_else_lightest_cut`: no water before the wash
  inlet). The oil group shows no row for it, so the Salt row falls from 150.0 to 146.3 with nothing shown in its place.
  What V-101 does with an acid account on an oil cut is not traced.

Against a real unit: the crude stays above 120 °C for about a minute before a desalter, which is 3 % by this record at
131.5 °C; a startup heater is valved out once the train is hot. The 14.7 % comes from 5 minutes in an idle 50 MW
heater's coils. Options, for the owner:

- (a) Leave it: the record and the plant do what they state.
- (b) Take H-102 out of the crude's path in the steady run (a bypass with its valves in the test world). The loss falls
  to cooler 2's share, under 1 %. Owner choice O4 (b) of batch 2026-11-27 kept H-102 in line.
- (c) Change the record's low point (5 % in 60 s at 150 °C). It needs a source; none is at hand.

Owner, 2026-12-07, on the trace: "look pretty fine for me". Option (a): nothing changes.

### F9. The desalter's second draw prices the water on what the first draw left (draw basis fixed; table age by design)

Steps 5 and 6 of `DesalterOperation.cycle` state both outlets' draw fractions of the phases as they stand after the take
and before any draw: `brineDraw[AQ] = draw / vw`, `brineDraw[OIL] = oilMass / (vo × density)`, `oilDraw[OIL] = xo / vo`,
`oilDraw[AQ] = xw / vw`, and the rest `vw × (1 − brineDraw[AQ] − oilDraw[AQ])`. Two parts:

**1. The draw basis (fixed).** Step 7 drew the brine, took its moles off `n`, then priced the oil outlet as
`n[w] × Σ fractions[q] × share(q, w)` on that reduced `n`, and its share of the water's ions as `fractions[AQ]` of the ions
the brine left. So the oil outlet took each phase short by the fraction the brine took of it. Hand case (100 mol of water,
0.97 aqueous and 0.03 in the oil phase; brine 0.1 of the aqueous and 0.001 of the oil phase; oil outlet 0.02 and 0.05):
the oil outlet took 90.297 × 0.0209 = 1.887 mol of water and 0.018 of the ions, against 100 × 0.0209 = 2.090 mol and
0.020.

Fixed (commits `b9b51a9bd`, `327d5fa95`): step 7 draws each nozzle's fractions of the moles before the draws, capped at
what stands (`DesalterOperation.draw`), and gives the water's ions the share of the aqueous phase standing at the nozzle's
turn, `fractions[AQ] / (1 − drawn[AQ])`, at most 1, 0 where nothing is left. The cap stays, so nothing is drawn that does
not stand; moles, energy, solids and every tag close as before.

- Test `DesalterOperationTest.theSplitDrawsEachNozzlesFractionsOfThePhasesBeforeTheDraws`, the hand case through
  `draw`: the brine 9.703 mol and 0.1 of the ions, the oil outlet 2.090 mol and 0.020, 88.207 mol and 0.88 stay; 1/97 of the
  ions per mole of aqueous water in the brine's aqueous draw (9.7 mol), the oil outlet's (1.94 mol) and what stays
  (97 × 0.88 = 85.36 mol), 1e-15 relative.
- Test `DesalterOperationTest.theSaltOnTheWaterLeavesWithTheFreeWaterAlone`, the test world (20 kg/s of pentane with 5 %
  water by mole, 1e-4 kg of salt per kg of pentane; 30 cycles): each draw's phase fractions recovered from its credit's
  water and pentane on the moles before the draws. Measured: the brine draws 0.5973 % of the aqueous phase a cycle
  (0.597306 to 0.597310 %) and no oil phase (6.6e-24). Before the fix the oil outlet's water was short by 0.596 % a cycle
  (the water dissolved in the oil it draws) and its pentane by 2.6e-8, computed from the measured credits; on the moles
  before the draws that shortfall reads as an aqueous fraction of 1.2e-7, and the fix makes it 3.4e-21 (bound 1e-9). The
  salt on the water per mole of aqueous water is one value in the brine's credit and in the contents counted by
  bookkeeping (before × share × (1 − B − F)), 2.5e-16 (bound 1e-9); the oil outlet takes 3.4e-21 of the water's salt
  (bound 1e-9); each tag closes over the holdings and the bookings to 1.9e-16 of the salt that entered (bound 1e-12).
- No world in this rig has the oil outlet draw aqueous phase (0 of 30 cycles), so the oil outlet's ion share
  `fractions[AQ] / (1 − drawn[AQ])` is tested on the hand case alone. Carry-over needs the settling number below 1: the
  powered field's water drop is 2.2 mm in an oil below the design viscosity (1.47 mPa s), settling at about 0.1 m/s, so a
  plan area of about 10 m² passes it only above about 1 m³/s; with no field (0.1 mm drops, about 7 mm/s in pentane) above
  about 0.07 m³/s, near the 100 m/s cap of the rig's 5 cm pipes. Step 6's rest branch needs the water above the room the
  oil leaves, and the brine holds the interface at most at 0.9 of the height. Computed, not run.

**2. The table's age (by design, unchanged).** After the cycle the contents' phases are read as the table's shares on the
remaining total moles until the next table applies (`APPLY_TICKS` later): `shown` and the next cycle's `phaseVolume`
in step 5 use them. The draws take the aqueous phase preferentially, so the real split drifts from the table's for that
time. On the hand case the aqueous water that stays reads 88.207 × 0.97 = 85.56 mol against the bookkeeping's 85.36,
0.23 %. In the test world the brine takes 0.5973 % of the aqueous phase a cycle; the drift there was not measured.

Moved references: none. No assertion was loosened or re-pinned; the earlier per-draw form of
`theSaltOnTheWaterLeavesWithTheFreeWaterAlone`, which coded the old basis, is replaced by the checks above. Tests: `select
--since 1874b340f`, 36 `test` classes (283 tests) and 3 `holdGates` classes (33 tests), 0 failures.

### F2. The brine's salt is on its water, and no row shows it (point 1; fixed by A)

The desalter's cycle lands the removed salt on the contents' water carrier (`DesalterOperation` step 3,
`Desalting.land`), and the brine draws it with its water (step 7). The Contents table's Salt row
(`StockContents.of`) counts only the chlorine on the oil carriers, per kg of oil. A brine that carries a little oil
shows that oil's residual salt; a clean brine shows no salt row. The water's salt is only in the Water row's hover, as
"Salt, as Cl" per kg of water, another basis than the oil row's.

Fixed (package A, the commit that holds this text): the Contents table has a Free water group whose Salt row reads the water carrier's
salt and hydrolysable chloride as sodium chloride per kg of free water, the oil's basis. Tests
`StockContentsTest.theFreeWatersRowsReadMgPerKgOfWaterAndItsPhFollowsFromThem` (3 956.3 mg/kg against the hand value),
`ContentsTableTest`.

### F3. Salt on the water also leaves with the water dissolved in the oil (point 1; fixed by C)

`DesalterOperation` step 7 gives each outlet a tag by its carrier's whole mole share, with no tag-class scope. Salt on
the water carrier therefore leaves by the oil outlet with the water dissolved in the oil phase, not only with carried
brine. Estimate: about 3 % of the washed salt, on an assumed 0.16 wt% of water dissolved in the oil at 5 % wash;
downstream that water boils and the salt strands on the heaviest cut. The network's tag pass (scope `FREE`) and the
sheet (`PhaseSplit`) keep a dissolved tag on free water only.

Fixed (package C, commit `4c615ab90`): step 7 gives a dissolved or acid-gas tag on the water `held × min(1, fractions[AQ])`
where the contents hold free water. Test `DesalterOperationTest.theSaltOnTheWaterLeavesWithTheFreeWaterAlone`, in the
per-draw form: the brief's equality of salt per mole of aqueous water across the brine, the oil outlet and the contents
holds only where the table holds all the water aqueous, because step 7 prices the oil's draw on the moles the brine left
with the table's fixed shares (0.3 % apart on a hand case with 3 % of the water in the oil). The test instead recovers
each draw's aqueous fraction from its credit and the table in force and checks the share of the salt standing before it.

### F4. The overhead water's chloride is an account, and the display drops accounts (point 3; fixed by A and B)

`TopSplit` puts the ions on the sour water's water as the tag `acid_chloride`. It is an account, and
`StockContents.carriers` and `TankOutlets.leaving` leave every account out. The page shows a pH and no chloride.

Fixed: the Free water group's Hydrogen chloride row counts the acid's compound and its ion account (a debt taken off), in
mg per kg of free water, and the pH comes from the same amounts (package A); a vessel's outlet stream carries the account
(package B). Account tags stay out of the per-carrier hover and the copy. The column passes free water for its sour
water alone, so the off gas's water vapour and molecular acid show no Free water group.

### F5. A vessel's outlet reads its pH without the ions (point 4; fixed by B)

The pH is `Speciation.acidSidePh` on the acid's moles over the free water's kg, so it is a result of concentration.
`TankOutlets.leaving` drops the ion account before `StockContents.of` computes the pH, so a wet vessel's water outlet
should read near 7 while the vessel reads acid.

Fixed (package B, commit `b9965cfb6`): `TankOutlets.leaving` applies the donor rule to every tag, an account's debt
included, and gives a dissolved tag and an acid gas on wet water the aqueous row. Test
`StockContentsTest.aWetVesselsWaterOutletReadsTheVesselsPh` (2.56 on both).

### F6. The crude's salt as data (point 2; for the owner)

- The four assays (light, medium, heavy, dilbit) state the same 91 mg/kg of chloride and the same hydrolysable share,
  "the batch's own" value with no source.
- The salt stands on the cuts by the holdup weight: on the medium crude 7 mg/kg on the lightest cut to 407 mg/kg on the
  heaviest. Real crude carries its salt in brine drops, in no boiling range.
- A stock with no stated contents, a line's first fill among them, reads salt 0.

## Proposal (built 2026-12-07 on the owner's "Build A, B, C")

- **A.** The Contents table in two groups: the oil's rows per kg of oil, the water's rows per kg of free water (salt as
  sodium chloride, hydrogen chloride as ions plus molecular, ammonia, caustic), the water's pH last and computed from
  those rows. One salt basis on both sides.
- **B.** The ion accounts reach the display and the outlet streams; a debt reads 0.
- **C.** `DesalterOperation` step 7 keeps a dissolved tag on the water with the aqueous phase only.

## Merge preparation (2026-12-07; owner: "Prepare the merge")

- Sync: main is still 0.40.1 (`78119c6ed`), the batch's base; nothing to merge in.
- Tutorial (`43216dbd3`): the desalter tour's Contents line, `tutorial.icheme.tour.fluid_device.desalter.3`, names the
  Oil and Free water groups. No glossary change: Free water is a table heading with its own hover, and
  `tutorial.icheme.term.contents.def` already says "per kg of oil or water". The Contents card reads only oil keys that did
  not change; `tours.json`, `guide.json` and `crude_contents.json` name no changed key.
- Code guide (`2147cb7e1`): `solutes-reactions.md`, `runtime-presentation.md`, `client-screens.md`, `simulator-screen.md`,
  `column-operation.md`, `client-equipment-screens.md`. `runtime-units.md` unchanged (its DesalterOperation row does not
  describe step 7).
- Translation commit (`e4617263c`): zh_cn, fr_fr, es_es, ja_jp, each 12 keys added, 4 changed (`contents.hint`,
  `contents_ph`, `contents_ph.hint`, the desalter tour line), `contents_tag.salt` removed. `check.js`: OK 6391 keys on all
  four. `stale-translations.js`: missing 0, stale 0 on all four; english_changed 43, 6, 2, 17 (zh, fr, es, ja), all lines
  of earlier batches, left alone. `status-words.js`: only earlier ja items. `width.js`: the longest new label is
  "Chlorure d'hydrogène" at 111 px; long names wrap by word in the table.
- CHANGELOG (`3d2267720`): under `[Unreleased]`, one Changed line (package A) and four Fixed lines (F1, F7, C, B). No
  version heading and no `mod_version` change: the owner chooses.
- Tooling: `main-reach.pl` lists 6 classes unreachable from the mod's roots (the DH and Iris bridges, the JEI plugin and
  category, `ConversionLines`), none of them touched by this batch; no test-only code of this batch in `src/main`.
  `git ls-files -i -c --exclude-standard` is empty. The batch added samples to `tools/heat-gui-renders/VesselOverviewRender.java`
  and no folder; the renders tool runs again for every GUI batch, so it stays.
- Moved references: none.
- Final lane (`lane.sh head` at `1874b340f`, once; output in the worktree's `tmp/contents-build/lane/head/`): exit 0.
  - Picks: `test` 174 of 783 classes, `holdGates` 2 of 12, `columnGates` 0 of 88, `equipmentGates` 4 of 42; 1 292 tests,
    0 failures, 0 errors, 0 skipped. 88 tests left out by the lane's list.
  - Regression `chain-100`: deviation 0 on moles, temperature, phase fraction and flow.
  - GameTests: all 183 required passed.
  - Campaign (watch seeds, factor 4), refused=0 on all 68 seeds: cold 16 of 18 clean (226 E6, 514 E8); bundled 14 of 14;
    coking 30 of 36 clean (6 E1; 246, 279, 431, 621, 908 E5). Bundled defaults: no watch seed, not run.
  - Against the stored lanes of 2026-12-03 (`hold-report-b589df`, three runs): every hold but coking 908 held there too;
    cold 473 and coking 118, 157 held there and not here. Coking 908 is a watch seed (it held in the owner's 1 000-seed lane
    of 2026-11-24) and was clean in the three 2026-12-03 runs; the stored lane of 2026-12-06 is gone. Read, not measured:
    the batch's one engine change, `DesalterOperation` step 7, is not in the campaign harness (no desalter); its other
    changes (`TankOutlets.leaving`, `ColumnOperation.tagged`, `StockContents`) build the Contents view only. Main moved
    between 2026-12-03 and the base `78119c6ed`. Not replayed.
