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
