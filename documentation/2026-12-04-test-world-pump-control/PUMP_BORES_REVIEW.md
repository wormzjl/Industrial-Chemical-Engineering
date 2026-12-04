# Pump bores 65, 80 and 125 mm (P2, D2)

Owner proposal P2 of [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md). Branch `claude/pump-bores-328ba2`.

## Expected behaviour

A centrifugal pump runs at 70 to 120 % of its rated flow (`Limit.PUMP_RATED`, API 610). Its rated flow is its discharge at 3 m/s:
50 mm 21.2 m³/h, 65 mm 35.8, 80 mm 54.3, 100 mm 84.8. On the 0.05 m grid the in-band duties of 50 mm (14.8 to 25.4 m³/h) and
100 mm (59.4 to 101.8) leave a gap from 25.4 to 59.4 m³/h. The test world's wash pump P-102 (31.65 m³/h) fell into it: 50 mm at 149 %,
or 100 mm at 37 %. The ISO 2858 / EN 733 sizes 65 and 80 mm close the gap. P-102 then sizes to 65 mm at 88 %. The next gap, 101.8 to
133.6 m³/h between 100 mm and 150 mm (190.9 m³/h), is closed by 125 mm (132.5 m³/h; owner D2).

## Change

- `UnitRatings.PUMP_DISCHARGES`: 0.05, 0.065, 0.08, 0.1, 0.125, then 0.15 to 0.6 m by 0.05. `pumpDischarge(flow)` returns the smallest of them that
  carries the flow at 3 m/s.
- `PumpDesign` overrides `sizes`, `snap` and `step` with that list, the way the batch still does with its pots. Validation, shape
  repair and the constructor's [−]/[+] all go through `snap` and `step`. `snap` rounds a value halfway between two sizes up, as the
  grid did, so 0.325 m still snaps to 0.35. `startSize` stays at 0.35 m (the middle of the list would now give 0.3).
- `UnitSize.grid` returns `design.sizes()`, so the sizer sees 65, 80 and 125 mm. For every other kind this is the same grid: both forms
  round `min + k·step` to the millimetre.
- My call, open to the owner's veto: the low shaft on the thin foundation (`lowShaft`, owner ruling A) stays 50 mm only. A 65 or 80 mm casing at low head would also
  qualify, but its motor can be larger than the 11 kW the rule assumes.
- Suction: `pumpSuction` is unchanged. 65 mm gets 0.1 m, 80 mm 0.15 m (the formula's half step 2.5, rounded up) and 125 mm 0.2 m.
  Their suction velocities, 1.27, 0.85 and 1.17 m/s, are inside the 0.75 to 1.33 m/s of the 0.05 m grid's pumps.
- The size command (`EquipmentStructure`) takes any double from 0.05 m and validates through `snap`: no change needed.
- Text: `UnitDesign.size`, the sizing page's discharge (`SizingPage.discharge`) and the assembly column's bores printed two places,
  so 65 mm read "0.07". Each now prints three places off the hundredths ("0.065") and every other value as before. The constructor's
  `pump_discharge.hint` in `en_us.json` named the 0.05 m steps; it now lists 0.05, 0.065, 0.08, 0.1 and 0.125 m first.

## Saves

The pump's size follows its design point: `ShapeRepair.Fields.build` builds a machine at `design.size(savedDuty)` and ignores the saved
diameter. Old values keep their meaning, and 0.065, 0.08 and 0.125 are newly legal values. Two existing cases move:

- A saved 0.1 m pump with a rated flow of 21.2 to 54.3 m³/h now loads at 65 or 80 mm and keeps its flow, head and poles. The constructor
  could make one: its R10 flows 25, 31.5, 40 and 50 all gave 0.1 m before. No corpus image or layout row holds one.
- That read was silent before this change, so `EquipmentRefresh.placedRevision` (same revision 5, no repair) would have kept the 0.1 m
  cells under a 65 or 80 mm shape. `ShapeRepair.read` now names it: where a machine's design point gives other sizes than the saved
  ones, it adds "sizes 0.1 x 1.0 -> 0.065 x 1.0 (its design point's)". The cells then count as stale and the structure is rebuilt.
  The rule holds for every machine with a design point.
- 80 mm has the same cells and nozzle pipe blocks as 100 mm, so such a pump at 35.8 to 54.3 m³/h keeps every block.
- 65 mm has the cells of 50 mm: a pump at 21.2 to 35.8 m³/h is rebuilt one block shorter, and its discharge pipe block moves from
  (1,3,1) to (1,3,0).
- A saved 0.15 m pump with a rated flow of 84.8 to 132.5 m³/h now loads at 125 mm. 125 mm has the same cells and nozzle pipe blocks as
  150 mm, so it keeps every block. The corpus holds one such pump (`shapes-19.snbt`, 120 m³/h): `everyCorpusShapeReadsAsItWasSaved`
  now accepts exactly the "its design point's" sizes repair with only the sizes changed, and pins one such corpus line.
- Owner D1 (2026-12-04), "Re-derive size": approved knowing that nozzle pipe blocks may move in player worlds. That approves the
  65 mm discharge move from (1,3,1) to (1,3,0) for a saved 0.1 m pump of 21.2 to 35.8 m³/h.
- `EquipmentShapeCompatTest.aPumpSavedAtTheOldGridReadsAtItsDesignPointsBoreAndIsRefreshed` reads seven saved pump tags, written as
  literals in the shape-fields-19 form: 0.1 m at 31.5 m³/h (reads 65 mm), 0.1 m at 50 (80 mm), 0.1 m at 63 (stays), 0.15 m at 120
  (125 mm), 0.125 m at 132, 0.065 m at 35.8 and 0.08 m at 54 (stay, no repair). This stands in for a `repairs-*.snbt` image, because that harness needs an unknown name
  in every line. No format number or `FORMATS.md` row changes: the format is the same, and its legal values only grow.

## Layout rows

`EquipmentLayoutGoldenTest.shapes()` gains six pump rows. No existing row moved (the diff of `layouts.txt` only adds lines 151 to 156).

| Shape | Box | Shell | Pipes (suction, discharge) | Same cells as |
|---|---|---|---|---|
| 65 mm, 35.8 m³/h, 100 m | 3 3 2 | 10 | 1,1,-1 · 1,3,0 | 50 mm at 100 m |
| 80 mm, 54.3 m³/h, 100 m | 3 3 3 | 11 | 1,1,-1 · 1,3,1 | 100 mm |
| 100 mm, 84.8 m³/h, 100 m | 3 3 3 | 11 | 1,1,-1 · 1,3,1 | (new reference row) |
| 65 mm, 35.8 m³/h, 5 m | 2 3 2 | 6 | 1,1,-1 · 1,3,0 | (new) |
| 125 mm, 132.5 m³/h, 100 m | 3 3 3 | 11 | 1,1,-1 · 1,3,1 | 100 and 150 mm |
| 150 mm, 190.9 m³/h, 100 m | 3 3 3 | 11 | 1,1,-1 · 1,3,1 | (new reference row) |

`pipe-reflections.csv` sums the polygons of every pump in that table, so its PUMP rows grow with the new shapes (it already held a
0.15 m pump): NORMAL from 1464/460/0/588, body 7364 to 1580/748/0/972, body 9919; LOW from 560/132/0/0, body 4947 to 676/228/0/0,
body 7142. No existing
pump's geometry changed (the stamps of the old rows are unchanged).

## Renders

`tools/equipment-drawings` scenes `PUMP_OH2_65`, `PUMP_OH2_80`, `PUMP_OH2_125` and `PUMP_OH2_65_LOW_HEAD` were added. The iso
views of 50 mm (5 m), 65, 80, 100 and 125 mm (100 m) are in `tmp/pump-bores/renders/` (not tracked). Verdict: 80 mm is a slightly smaller copy of the 100 mm
OH2 (same blocks, the long suction run to its face); 65 mm is the 50 mm arrangement on the deep baseplate; 125 mm stands between 100 and 150 mm on their blocks. The sizes step evenly,
and nothing clips or floats.

## Sizer

`UnitSizingTest.theIntermediateBoresKeepEverySmallDutyInsideItsRatedBand` (Auto, the 20 % spare first, then the smallest in band):

| Duty, m³/h | 22 | 25 | 26 | 31.7 | 36 | 38 | 40 | 50 | 55 | 60 | 90 | 95 | 130 | 135 |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Bore, mm | 50 | 50 | 65 | 65 (88.5 %) | 65 | 65 | 80 | 80 | 80 | 100 | 100 | 125 | 125 | 150 |

Every duty from 15 to 159 m³/h now finds a green casing inside 70 to 120 %. `CrudeUnitSampleTest` P-102: 65 mm, green, 88.3 % (was 50 mm, yellow, 149.3 %).

## Tests

Selection: `affected.mjs select --since HEAD` after `testClasses` (PumpDesign is loaded by the unit registry, so 423 `test`, 5
`holdGates` and 41 `equipmentGates` classes), at most 4 workers.

- `test`: 2 865 tests, 0 failures.
- `holdGates`: 48 tests, 1 failure, `p102PumpsTheWashWater`: the intended 50 to 65 mm move. Updated; `UnitSizingSampleTest` rerun:
  11 tests, 0 failures.
- `equipmentGates`: 387 tests, 3 failures. `EquipmentLayoutGoldenTest` (the four new rows) and `EquipmentPipeReflectionTest` PUMP
  NORMAL and LOW (the sums above). Both updated and rerun: pass.
- Left-out tests (`left-out.txt`) that step through every size, run by name: `everyShaftEndMeetsAFreeBlockForItsShaft`,
  `everyNozzleNeckAtItsLargestStandsClear`, `movingPartsAreTheStillOnesSetGoing`, `everyPieceStaysInsideItsCellAndFacesOutwards`,
  `solidMatchesTheFacetedVolume`, `fittedProbeRoutesQualifyAtConstructorSizeExtremesAndBothDetails` pass.
  `everyNozzleLeavesAFreeBlockForItsPipe` fails on a 1 400 kW MOTOR ("max axis 0: 2"). PUMP comes before MOTOR in `Kind`, so every pump
  size passed it first. The motor failure is outside this diff; not checked against a baseline.
- After the reader and text changes (`--since` the docs commit; 477 `test`, 4 `holdGates`, 41 `equipmentGates` classes, without
  `LanguageFilesTest` and `UnitTextTest` until the translation commit, with the left-out `anySavedValueReadsToAValidShapeOrARetiredKind`
  by name): `test` 3 072, `holdGates` 47, `equipmentGates` 388 tests, 0 failures.
- After `pumpDischarge(NaN)` returned NaN again (as `upTo` did; the list form gave 0.6) (357 `test`, 3 `holdGates`, 41 `equipmentGates` classes): `test` 2 485, `holdGates` 44, `equipmentGates` 387 tests, 0 failures.
- Review worlds (`runReviewWorldServer`, each on a fresh `run/review-world`; the worlds were moved to `tmp/pump-bores/`):
  - `review-column-test-world`: passes. P-102 sized at 65 mm (35.8 m³/h, 118 m, 2 950 rpm), runs 7.97 kg/s at 2 916 rpm with its
    discharge at 1 597.4 kPa (set 1 600; 2 866 rpm at 50 mm before). P-101 1 950.0 kPa, 159.42 kg/s. Wash 4.96 %, salt 90.1 %
    removed. The check holds a pump's discharge within 2 % of its set (`CrudeUnitPlant.pump`): 1 600.0 kPa before, 1 597.4 now
    (−0.16 %).
  - `review-operation`: passes (1 m 53 s). P-102 at 7.97 kg/s, 1 598.6 kPa, 2 917 rpm.
  - Both ran before the reader and text changes. A fresh world saves each pump at its design point's size, so the new repair line
    never fires there; not rerun.

- With 125 mm (owner D2): selection `--since` 8a20f9ba8 (485 `test`, 4 `holdGates`, 41 `equipmentGates` classes, the translation
  gates out, the left-out every-size tests and `anySavedValueReadsToAValidShapeOrARetiredKind` by name): `test` 3 124, `holdGates`
  47 tests, 0 failures; `equipmentGates` 393 tests, 4 failures: the 125 mm layout row, the two reflection sums, and the motor of
  `everyNozzleLeavesAFreeBlockForItsPipe` (pumps pass first). Table and sums updated with a 0.15 m reference row;
  `EquipmentLayoutGoldenTest` and `EquipmentPipeReflectionTest` rerun: 61 tests, 0 failures.
- `review-column-test-world` rerun with 125 mm: passes, every pump the same size as before (0.2, 0.3, 0.35, 0.25, 0.065 and
  0.35 m); P-102 holds 1 600.0 kPa, wash 4.96 %, salt 90.0 % removed. `review-operation` not rerun: it builds the same sized plant.

## Open

- `everyNozzleLeavesAFreeBlockForItsPipe` fails on a 1 400 kW motor (left-out test, outside this diff).
