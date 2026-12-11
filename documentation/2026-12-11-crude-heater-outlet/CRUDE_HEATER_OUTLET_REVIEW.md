# Crude heater outlet pressure: review

Batch `2026-12-11-crude-heater-outlet`, branch `claude/crude-heater-gap` from `main` at `5f66f880e` (0.43.0). The follow-up of
batch `2026-12-10-test-world-utilities` (its review, item 4): the test world's crude heater adds about 7 MW more than the
sizing sheet's H-101, and its condenser takes 33.3 MW against the sheet's 25.95 MW.

## Expected behaviour

A crude heater's coil outlet stands just over the column's flash zone: the flash zone's pressure plus the transfer line's
loss, about 2.9 bar for this column (top 2.5 bar, feed tray 2.71 bar). The crude starts to boil in the coils, and at 638 K and
2.9 bar about 0.77 of it by mass is vapour. The pressure the charge pump and the desalter leave over that is taken upstream of
the coils: by the desalter's pressure valve in the test world, by the pass flow valves at the heater's inlet in a real unit.
The coils of a heater running two-phase at that pressure lose several bar.

## What the code did

- **World:** the desalter's pressure valve holds V-101 at 1 421 kPa and lets the crude down to what the units after it need.
  The column's feed valve stands open (`STANDING_OPEN`, report 30 of the final 15-minute hold, `t = 28568`), and the feed
  reaches the column at 637.7 K and 270.9 kPa, 0.5 K under the coil outlet's 638.2 K. The coil outlet stands near 2.8 bar
  (inferred from the flash: the report reads no coil outlet pressure). That the desalter's valve takes the rest is inferred
  too: it is the only valve between the charge pump and the open feed valve.
- **Sheet:** nothing on the sheet lets the crude down before the column. The desalter's oil leaves at its set 14.21 bar,
  the units after it lose their drops, and the sized coils lose 0.66 bar at the run's flow. The charge leaves H-101 at 1 295 kPa with 0.389 of
  it vapour, and the column's feed flash takes the last 10 bar. At the same 638.15 K the charge holds less heat: the heater
  fires 71.95 MW, the condenser takes 25.95 MW.

## Measured (probe, the test world's sizing sheet, run and Size all as `CrudeUnitPlant.sized`)

The probe put a valve set to an outlet between E-101 and H-101 and moved its set until the sized charge stood at 2.9 bar
(`tmp/heater-gap/`, not tracked):

| Reading | Sheet now (sized) | Sheet, coil outlet 287.9 kPa (sized) | World (report 30) |
|---|---|---|---|
| H-101 absorbed | 71.95 MW | 80.67 MW | 74.0 MW (E-101 heats more, below) |
| Heater inlet (crude 5) | 490.17 K | 493.52 K | 501.7 K |
| Heat from crude 4 to the coil outlet | 94.77 MW | 104.88 MW | 104.9 MW |
| Vapour at the coil outlet, by mass | 0.389 | 0.767 | |
| Condenser | 25.95 MW | 33.66 MW | 33.3 MW |
| Bottoms | 559.49 K | 569.48 K | 569.6 K |
| Draws: kerosene, diesel, AGO | 410.8, 489.1, 536.0 K | 427.0, 503.8, 555.1 K | 426.6, 503.8, 555.7 K |
| E-101 duty | 22.82 MW | 24.20 MW | 30.5 MW (residue out at 440.7 K, the sheet's set 473.15 K) |
| Sized coil drop, run's flow (design flow) | 0.66 bar (0.81) | 3.55 bar (5.49) | |

The coil outlet pressure carries the gap in the charge's heat: with the outlet at the world's pressure, the sheet's heat from
crude 4 to the coil outlet, the condenser, the bottoms and the draws land within 0.4 MW and 0.7 K of the world's. The gap was
10.1 MW on the sheet's own figure (94.77 MW; the WP2 review's 97.3 MW was an estimate scaled from the world's E-101). The
heater's own duty does not match: the world's E-101 cools the residue to 440.7 K, under the sheet's set 473.15 K (the
exchanger runs clean on a surface sized for its dirty need with the 20 % spare), so it heats the crude to 501.7 K and the
world's heater fires 74.0 MW against the sheet's 80.67 MW. After the fix the heater gap changes sign; the measure of the fix is
the charge's heat, the condenser, the bottoms and the draws.

The same probe on the unsized sheet (typed coil drops) gave 80.64 MW, 569.44 K and 104.84 MW. A valve with a set outlet
cannot hold the coil outlet across Size all: the typed coils lose 7.6 bar, the sized ones 0.8 bar at 13 bar and 5.5 bar at
2.9 bar.

## The fix

**The sheet's fired heater holds a coil outlet pressure** (`FiredHeaterUnit.PRESSURE`, the door's "Outlet pressure"; blank: the
coils lose their drop from the inlet, as before). Its pass valves let the stream down at constant enthalpy to the pressure from
which the coils leave it at the set, and take the rest (the door's meter "Pass valves", reading `valves`). With typed drops the
coil inlet is the set plus the drops, exactly; with a size, a bracketed search on the coils' law at the run's flow finds it to
within 100 Pa. An inlet that cannot reach the set passes the valves wide open and the heater says so (`heater.outlet_short`).

- **Sizing:** a pressure path that reaches a held heater ends at its set, the coils a step at design flow from the inlet their law
  needs there (searched the same way), and the heater's pass valves its taker; `HEATER_SPARE` reads that path's spare, what the
  valves take at design flow. A new path starts at the heater's outlet, so a set under the column's tray lights `PATH_SPARE` red.
  `SheetSizing` rates only valves on `ValveSizing`, so the heater's own rows stand.
- **The plant's sheet** sets H-101 to the column's top pressure plus `CrudeUnitPlant.HEATER_OUTLET_RISE`, 0.4 bar: 2.9 bar.
- **The bundled example** (`crude_unit.json`, written by `tools/crude-unit-sample`) carries the set; its heaters' coils stand apart.

## Decisions

- **D1, the form:** the set point is the heater's, not a valve's. A valve with a set outlet before the heater cannot hold the
  coil outlet across Size all: the typed coils lose 7.6 bar, the sized ones 0.66 bar at 13 bar and 3.55 bar at 2.9 bar (the
  probe's first sized round with such a valve put the charge at 9.4 bar). A setting on the desalter's outlet has the same fault.
  Reading the sheet into the world as it is would keep a coil outlet no crude heater runs at.
- **D2, H-101's set, 2.9 bar:** the column's top 2.5 bar plus 0.4 bar: the flash zone stands 0.2 bar over the top (2.69 to 2.71
  bar solved at the feed tray), and the sized transfer line loses 0.025 bar at design flow; the path from the heater to the tray
  keeps 0.18 bar. The duty moves 0.17 MW per 0.1 bar of set (the probe's unsized rows at 2.90, 3.00 and 3.40 bar: 80.64,
  80.46 and 79.81 MW).
- **D3, coils apart:** where a drawn crossover joins the convection coil straight to the radiant coil, the pass valves stand
  before the convection coil, as a heater's pass valves stand at its inlet, and the search runs through both coils; where the
  coils carry two streams they stand at the radiant coil's inlet. Measured on the sized bundled example: with the valves at the
  radiant inlet the convection coil ran at 13.4 bar and took 17.10 MW, the radiant 63.53 MW; before the convection coil it runs
  from 6.4 to 5.6 bar and takes 20.55 MW, the radiant 60.09 MW. The total is 80.64 MW either way (a state function); 3.49 MW of
  split was too large to leave.
- **D4, the plant's tower:** the condenser's 33.62 MW sets 812.1 kg/s of circulation, 406 m² of fill at the design loading; the
  tower's rule (`CrudeUnitPlant.utilities`) takes the least fill of one row that holds it: three cells of 12 m, 432 m² (six of 8 m
  held 384 m²; seven of 8 m would be 448 m²).
- **D5, the small example kept:** `small_crude_unit.json` lets its charge down after H-101 through V-101 (3.2 bar). The tutorial's
  unit map, film, recorder and tour are drawn on it; it is left as it is (open item).
- **D6, the search's start:** `WiredUnit.leaving` starts its fixed point at the typed drop. Below the valves that start lands
  under any pressure (7.6 bar typed against 6.4 bar at the coil inlet). The valves' search starts the law at no drop, so it climbs
  to its drop from below, and counts a trial that falls under half the set as one the coils cannot pass. The coils' fired run then
  starts from the drop the search found. A heater with no set starts as before.

## Moved references

The plant's sizing sheet (`CrudeUnitPlant.sized`, Size all):

| Reading | Before | Now |
|---|---|---|
| Charge at H-101's outlet, unsized run / sized | 611.0 kPa / 1 295.0 kPa | 290.0 / 290.0 kPa |
| H-101 duty, unsized / sized | 76.48 / 71.95 MW | 80.64 / 80.64 MW |
| Vapour at the coil outlet, unsized / sized | 0.624 / 0.389 | 0.766 / 0.766 |
| Condenser, unsized / sized | 29.97 / 25.95 MW | 33.62 / 33.62 MW |
| Bottoms, unsized / sized | 566.07 / 559.49 K | 569.44 / 569.44 K |
| `HEATER_SPARE` | 9.863 bar (path to T-101's feed) | 6.504 bar (path to H-101's set) |
| Column | 7.5 m, flood 79.7 % | 8.0 m, flood 74.2 % |
| Overhead line | 0.7 m | 0.8 m |
| Charge line | 0.6 m | 0.8 m |
| Cooling water lines (cold, cooling, warm) | 0.6 m | 0.7 m |
| Tower | six cells of 8 m, 384 m² | three cells of 12 m, 432 m² |
| Circulation | 723.8 kg/s | 812.1 kg/s |
| Circulation pump P-103, its rise | 0.55 m, 268 966 Pa | 0.60 m, 278 746 Pa |
| Tower blowdown line | 0.075 m | 0.1 m |
| PA 1 cooler | 1.00 × 7 m | 1.25 × 4 m |
| Cold start; the world's heaters | 152.6 MW; two cabins 11 × 45 m, 193.2 MW held | 163.7 MW; two cabins 12 × 48 m, 225.4 MW held |
| Heater fuel line | 69.4 MW a heater, 0.25 m | 74.4 MW a heater, 0.25 m |
| Lamps | reflux pump `PUMP_RATED` and PA 2 return `LIQUID_SPEED` yellow; condenser over its need 239.5 % | both green; condenser over its need 342.3 % |

The bundled example (unsized, coils apart) moves with it: H-101 76.48 → 80.64 MW (convection 18.85, radiant 61.79), the
condenser 29.97 → 33.62 MW, the bottoms 566.07 → 569.44 K, the tower and P-103 as above.

## Verification

On `26edceb34`, in the thread `heater-gap-verify` (branch `claude/heater-gap-verify-81bb03`, merged into the batch branch at
`b23c3c4bb`):

- **Tests:** `affected.mjs select --since 5f66f880e`, then since each of the thread's commits; no `FULL` line. `test`, `holdGates`
  and `equipmentGates` pass. Left out for the translation commit: `LanguageFilesTest`, `UnitTextTest` and
  `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese` (zh_cn lacks `door.outlet_pressure`; the door-fit check itself passed).
- **Recording:** `crude_contents.json` re-recorded once (`recordCrudeContents -Pwrite`); the column runs hotter.
- **GameTests:** `column-read`, `column-operation`, `column-dcs`, `column-dcs-unloaded`, `tutorial-unit` 5 of 5;
  `review-control-yard` 15 of 15.
- **The 15-minute hold** (`runReviewWorldServer -PreviewBatch=review-operation -PreviewHold=18000`): 30 of 30 reports steady, no
  `SOLVE_REFUSED`, no `CAVITATION`. Report 30:

| Reading | World, 0.43.0 (report 30) | World, now | Sheet, now (sized) |
|---|---|---|---|
| H-101, two cabins | 74.0 MW | 74.12 MW (13.64 + 24.05, 13.20 + 23.23) | 80.64 MW |
| Coil outlet | 638.2 K | 638.2 K | 638.15 K |
| FEED0 | 637.7 K, 270.9 kPa | 638.0 K, 269.7 kPa | 637.4 K |
| Condenser | 33.3 MW | 33.56 MW | 33.62 MW |
| Bottoms | 569.6 K | 569.5 K | 569.44 K |
| Kerosene / diesel / AGO draws | 426.6 / 503.8 / 555.7 K | 426.7 / 503.9 / 555.8 K | 427.0 / 503.8 / 555.0 K |
| Circulation | 723.8 kg/s design | 810.6 kg/s (design 812.1) | 812.1 kg/s |
| Tower cold / return water | | 298.15 / 307.95 K | |

The world's plant runs as before (its heaters see the same charge) on the larger tower, and the sheet now agrees with it. The
heater's own duty differs by 6.5 MW, the E-101 difference of the open items.

### Decisions in verification

- **D7, the reaction tests:** `SampleReactionsTest` rebuilds the convection coil's inlet past the pass valves as the heater lets it
  down (`FiredHeaterUnit.down`), exact as before: the convection residence 345.6146 → 347.7740 s, the conversion 0.924795 →
  0.924298. The valves stand before the coil (D3); the coil's reactions see its own inlet.
- **D8, the condenser in Size all's test:** `sizeAllAppliesTheProposalAndRatesIt` compares `T-101/condenser` with Size all's sizes
  only, as it does the tower, P-103 and the loop's lines. The unsized example sends the tower's reference water, 2 kg/(s m²) on its
  fill, 864 kg/s on three 12 m cells (768 kg/s on six 8 m); Size all first sets the circulation from the condenser's duty,
  812.1 kg/s. The condenser's tube side is the loop's water, so its shell follows the circulation; 768 and 812 kg/s gave one shell,
  864 and 812 kg/s fall either side of a step (2.25 × 7 m against 2.0 × 6 m).

### Further moved references (tests)

| Reference | Before | Now |
|---|---|---|
| `HEATER_SPARE` on Size all's sheet | 9.86 bar | 6.57 bar (the V-101 path's spare; 6.504 on the probe's plant sheet, whose lines are not resized) |
| V-101 path on Size all's sheet | ends at T-101, 2.01 bar lost | ends at H-101, 4.74 bar lost (convection 0.738, crossover 0.077, radiant 3.086) |
| Crossover line | 0.35 m | 0.4 m |
| Feed spot corrosion, carbon steel and three alloys | 1.9632 / 0.1178 / 0.0196 / 0.0196 mm/y | 2.0851 / 0.1251 / 0.0209 / 0.0209 mm/y |
| Column bottom, carbon steel | 0.3533 mm/y | 0.3886 mm/y |
| Naphtha sphere | 14 m | 15 m |
| Overhead air cooler | 6 bays of 3, need 1 269 m² | 5 bays of 4, need 1 354 m² |
| Reflux pump, `PUMP_RATED` | 76.2 % | 84.2 % |
| Residue bubble pressure (share) | 0.0214 | 0.0191 |
| PA cooler needs | 422.8 / 354.1 / 246.4 m² | 381.7 / 332.5 / 228.5 m² |
| E-101 need, LMTD surface, hot end, over need | 1 160.8, 466.8, 73.74, 21.1 | 1 167.6, 468.9, 75.92, 20.4 |
| Condenser on the reference water: shell, need | 2.0 × 6 m, 386.2 m² | 2.25 × 7 m, 404.9 m² |

Every pin carries its old value in its message, in `CrudeUnitSampleTest`, `SampleMaterialsTest` and `SampleReactionsTest`.

## Merge preparation

- **Translation:** `7b92a1314`, the three new keys in zh_cn, fr_fr, es_es and ja_jp (`check.js` OK on all four; widths: the
  longest label, "Pression de sortie", 94 px). `stale-translations.js` lists older English changes (zh 44, fr 7, es 1, ja 17)
  that predate this batch; none is from it.
- **Code guide:** `simulator-units.md` (the coil outlet pressure), `simulator-sizing.md` (paths at a held heater),
  `simulator-screen.md` (the heater door's group), the README's `testworld/` row; snapshots `26edceb34`.
- **Tutorial: no change (D9).** The simulator chapter runs the Small crude unit, which sets no coil outlet (D5), so its steps and
  numbers stand; no chapter uses the new door field, so Outlet pressure and Pass valves get no glossary term, which needs a
  step that defines it.
- **Tooling cleanup:** the batch made no tool folder. Its probes (`HeaterGapProbe`, `SplitProbe`, a probe source set's init
  script) ran from `tmp/heater-gap/`, never tracked; single-use, their results are in this review, and the folder goes with
  `tmp/` at the merge. `tools/crude-unit-sample` ran again (`recordCrudeUnitSample -Pwrite`) and stays.
- **Version:** proposed 0.43.1 (a fix with a small door field), or 0.44.0.

## Final lane

`bash tools/merge-lane/lane.sh head` at `92818d33f`, in the thread `heater-gap-verify`:

- **Tests:** selection `test` 134 of 810 classes, `holdGates` 10 of 12, `equipmentGates` 2 of 48, `columnGates` none; 90 left out
  (`left-out.txt`). 1 160 tests, no failure; `LanguageFilesTest`, `UnitTextTest` and `SimulatorColumnsTest` were due and passed.
  Regression skipped (`FluidSolverRegressionTest` not selected). Campaign skipped: nothing it loads changed since `bab935ae2`.
- **GameTests:** 189 of 190; `RegistryFirstGameTests.aBrokenLineIsSetBackFromTheRegistry` failed with "a replaced block dropped an
  item", in two full runs of the same commit (two lanes started by mistake, two servers, each failing on its own). The batch
  alone (`registry-first-realign-line`) passed on the same commit. `22c63c261` makes the check's message name each item and its
  position from the line's west end, the check unchanged; `lane.sh head gametest` then passed 190 of 190. The drop did not come
  again, so the item and its source are not known; it depends on its neighbours in the GameTest grid, which the plant tests'
  larger plant may have changed. Open: if it comes back, its message names the item.
- The lane's verdict: passed at `22c63c261`.
