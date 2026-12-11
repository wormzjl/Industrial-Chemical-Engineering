# Test world utilities: WP2 review

WP2 of [TEST_WORLD_UTILITIES_PLAN.md](TEST_WORLD_UTILITIES_PLAN.md) section 3: the review plant makes its own steam and
cools its own condenser water. Branch `claude/trusting-khayyam-82d58c`, from 0.42.2 (`f6b305ab7`).

## Summary

- Built: `CrudeUnitPlant.Utilities`, set only by `review(SizedPlant)`.
  - Fuel-fired shell boilers fed from a 15 bar, 105 °C generator, burning methane, all on one steam header into the
    column's steam line.
  - An induced-draft tower, a circulation pump in `REGULATE_FLOW` and a closed loop through the condenser's tubes.
  - The start's step `UTILITIES` between `CHECK` and `DRIVE`.
- `Options.REVIEW` and every other plant keep their generators.
- The 15-minute run (`review-operation -PreviewHold=18000`) passed: 30 reports of 30 steady, the column on a solved
  table at every report, both boilers at their set, the basin at its level, the circulation 0.3 % over its design and
  the fill's outlet at 298.15 K, no island held. `review-control-yard` passed (15 of 15).
- Fixed on the way, both older than this batch: a fuel boiler's fuel nozzle faced its own head ring from 3.2 m (D12),
  and a pipe before a cooling tower's makeup or blowdown nozzle was never drawn joined.

## Probes (plan section 3, "Probes")

1. **The column's check with the condenser on a loop: passes, by reading.** `AssemblyReport.complete()` is "no misplaced
   and no missing slot". A member's utility side is only reported as `PortState.UTILITY` (`AssemblyMatcher`, about line
   656), for the client's assembly tool. Nothing in `complete()` reads what a utility port connects to. The review run
   confirms it: `step=check reached t=313`.
2. **Steam on the world's package: passes, by reading and a stored result.**
   - The `shell-boiler` GameTest passed on the boiler revision's merged tree (`b2dbd5e46`). It booked 31.9 to 34.8 mol of
     steam at the line's far void. It fails on a held island.
   - The steam batch's F1 (a dry steam line holding) is fixed.
   - Nothing raises `NO_TABLE` ("NO STEAM TABLE"): it is only a constant.
   - The plan names the package wrong. The test world's network package is `icheme:refinery` (network `icheme:default`).
     `icheme:tjl20_methane` is the column preset's package.
   - The code guide's trap in `steam-generation.md` ("a steam line on icheme:refinery holds") is stale since F1. It is a
     documentation follow-up, not changed here.

## The sheet (D6 to D9)

The sizing sheet, the bundled example "Crude unit (CDU)" and the simulator case at spawn carry the utilities. The world builds
from the sized sheet; the in-code sizing of WP2's first commit is gone.

- **Boilers:** B-101 and B-102 (`shell_boiler`, heater `liquid`, the tile's name for the fuel burner; the brief's `fuel`
  is refused by `ShellBoilerUnit.heater`), delivery 5 bar, drum set 10.2 bar, each making half the column's 5.958 kg/s.
  Each has its boiler feed (a water-only feed at 378.15 K and 15 bar that the tile sets) and its blowdown to the sheet's edge.
  M-101 joins their steam into the column's steam port as `STEAM`, in place of the 533.15 K feed.
- **Tower loop:** CT-101 (induced draft, 6 cells of 8 m, 2 m fill, 298.15 K) → `cold water` → P-103 (rise to the spray
  inlet + 20 m) → `cooling water` → the condenser's tubes (`condenser_a`) → `warm water` (`condenser_b`) → CT-101. The
  makeup is a water-only feed at 298.15 K and 4 bar that the tower sets (D7); its blowdown leaves the sheet.
- **The column's steam row (D8)** is M-101's outlet temperature, read from a run of the boilers alone
  (`CrudeUnitPlant.deliveredSteam`): 425.02 K, saturated at 5 bar since D9. It is not computed by hand: a T_sat one ulp
  above the supply would raise `column.steam_cool`. The row is a design figure only. The column takes the wired steam,
  and the row only feeds the `column.steam_cool` check. A probe with rows of 440.9 K and 533.15 K warns on each run and
  leaves the bottoms at 566.07 K.
- **The drawing:**
  - B-101 and B-102 stand one above the other east of the frame's lower right, with M-101 beside them.
  - CT-101 and P-103 stand east of the products.
  - The loop's lines run along the top at y 3 and 12, between the OFFGAS pill and the frame, into the condenser's ends.
    `STEAM` runs under the frame into the steam port on its left.
  - Fit zoom 0.99, and 25 of 34 lines show P and T.
  - The layout check finds no new crossing; the 9 left are the old sample's.
  - The `-Donly=bundled-furnaces` render is clean.

### D9: a fired drum's steam at its delivery's saturation

`SteamDrum.fired` states the steam at h_g(T_sat(delivery)), the world's release floor. Before, it stated h_g of the drum's
set, throttled to the delivery. The blowdown stays at h_f(set), and the heat counts the stated enthalpy. A kettle
(`SteamDrum.heated`) is unchanged. `SheetSizing.drum` rates a fired drum's capacity on the same enthalpy, as
`BoilerOperation.capacity` does with `hStated` at its floor. The main thread accepted that as part of D9.

| Value | Before D9 (h_g(10.2 bar) throttled) | D9 (h_g(T_sat(5 bar))) |
|---|---|---|
| Steam enthalpy | 2777 kJ/kg | 2748 kJ/kg (30 kJ/kg less) |
| Steam into the column | 440.9 K, 14 K superheated | 425.0 K, saturated |
| Both boilers' heat for 5.958 kg/s | | 0.18 MW less |
| Steam per MW of rating, feed at 105 °C | | 1.3 % more, so the same steam takes a 1.3 % smaller rating |
| `SteamGeneratorUnitTest` (its own set and delivery) | h_g of the set | h_g at the delivery, about 1 kJ/kg less |
| `STEAM` line | 0.25 m, `STEAM_SUPERHEATED` at 60 m/s | 0.3 m, `STEAM_SATURATED` at 40 m/s, 0.074 bar/100 m |
| Bottoms, bundled example | 566.80 K | 566.07 K |
| H-101, bundled example | 76.28 MW | 76.48 MW |

### Sized (Size all on the sizing sheet)

| Item | Size | Lamp |
|---|---|---|
| B-101, B-102 | shell boiler 3.40 × 8.0 m each, 9.44 MW rating | green |
| M-101 | none | none |
| CT-101 | 6 cells of 8 m, 2 m fill, 384 m² (need 361.9 m² at 2 kg/s per m² for 723.8 kg/s) | green |
| P-103 | 0.55 m discharge, rated 2566 m³/h at 28.8 m, 2 poles, 500 rpm | green |
| Circulation (Size all) | 723.8 kg/s, 2613 m³/h at suction | |
| `BOILER FEED 1/2` | 0.075 m | green |
| `B-101/B-102 steam` | 0.2 m (the world's header) | green |
| `BLOWDOWN 1/2` | 0.025 m | green |
| `STEAM` | 0.3 m | green |
| `cold water` | 0.6 m, 2 runs | yellow (`LINE_RUNS`) |
| `cooling water`, `warm water` | 0.6 m | green |
| `MAKEUP WATER` | 0.15 m (the world lays 0.2 m, `MAKEUP_BORE`, for the first fill) | green |
| `TOWER BLOWDOWN` | 0.075 m | green |
| Boiler fuel (world only) | 0.1 m, 0.222 kg/s of methane at the drum's 9.44 MW over 0.85 | |

The tower on the sized run: evaporation 9.64 kg/s, blowdown 6.43 kg/s, makeup 16.07 kg/s, 2.5 cycles, fans at 70 % and
7.4 kW, cold water 298.22 K.

`cold water` reads as a boiling suction: the basin's water carries air at the basin's pressure. 723.8 kg/s then takes
two runs of 0.6 m, yellow on the one-run row. A real loop of this size has two or more circulating pumps with their own
suctions.

Size all takes the circulation from the run it starts with, as it takes every size: the tower's 30.25 MW there over
41.8 kJ/kg. On the sized re-run the condenser takes 25.95 MW, not 29.97 MW, and the water warms 8.6 K, not 10 K. The
cause was already in Size all, not in the loop. The sized heater coils lose less than the typed drops, so the charge
reaches the column at 12.97 bar, not 6.11 bar, and less of it has flashed.

### Moved references (sizing sheet, against the 2026-12-09 sizing log)

| Reference | 2026-12-09 | Now | Why |
|---|---|---|---|
| Column diameter, flood | 7.5 m, 79.7 % | 7.5 m, 79.7 % | unchanged |
| Condenser duty (first run) | 30.056 MW | 29.967 MW | saturated steam brings less heat |
| Condenser | 2.0 × 6.0 m crossflow, 1 shell | the same | |
| Condenser water | 683.5 kg/s on 0.6 m (the rating's, once through) | 723.8 kg/s around the loop (Size all's) | the loop's circulation from the tower's duty at 10 K |
| `STEAM` line | 0.3 m, superheated | 0.3 m, saturated | 425.0 K steam at 40 m/s |
| E-101 | 1.50 × 9.0 m, 1518.75 m² | 1.25 × 12.0 m, 1406.25 m² | colder bottoms: the dirty need falls from 1203.4 to 1160.8 m² |
| Cold start | 152.5 MW | 152.6 MW | |
| Cold start at the charge pump | 145.6 MW, spare 32.7 % | 145.7 MW, spare 32.6 % | |
| A pump's head (`pump_duty` 0.35 m) | 16.22 m | 16.23 m | |

The bundled example as a player opens it (unsized, typed drops):

| Reading | Before | D8 (440.9 K) | Now (D9) |
|---|---|---|---|
| Steam into the column | 5.958 kg/s at 533.15 K | 440.90 K | 425.02 K |
| Bottoms | 570.79 K | 566.80 K | 566.07 K |
| Condenser duty | 30.056 MW | 29.980 MW | 29.967 MW |
| H-101 duty (both coils) | 75.21 MW | 76.28 MW | 76.48 MW |

**Saturated steam and the bottoms:** the column takes 5.958 kg/s of steam at 425.0 K in place of 533.15 K at 5 bar. That
is about 5.958 × (2981 − 2748) kJ/kg = 1.39 MW less into the sump, the plan's estimate. The bottoms leave 4.7 K colder.
E-101 then heats the crude less and H-101 fires 1.27 MW more. E-101 sizes to a smaller, longer shell whose narrower
tubes lose more: 0.348 bar on the desalter's path, not 0.143, and 0.146 bar on the residue's, not 0.059.

**The tutorial's recording** (`crude_contents.json`, re-recorded on the final form): the bottom's carbon steel corrodes at
0.353 mm/y, 0.401 before. The colder bottoms slow it. The top's pH and rate move by about 1e-10.

## D11: the kettle's steam rule

**Expected:** a kettle reboiler's steam condenses at its T_sat and boils the kettle's liquid, which in a kettle stands at
its outlet's state: the hottest point it boils at. The steam can boil it only while its T_sat stands above that point by
an approach. Colder steam can give its superheat alone.

**What the code did:** `ColumnSides.steam` held the steam's T_sat above the column's bottoms only. On the sample with
the plant's own saturated steam, the bottoms leave at 583.0 K, colder than the bottom tray's liquid (584.6 K) and far
under what the kettle boils it up to (599.9 K at 5 MW). Water at 100 bar condenses at 583.9 K: it passed the rule, which
cut it to 2.45 kg/s, and the sized kettle's cold end read −0.7 K, red. The defect predates this batch; the colder bottoms
exposed it.

**The fix (the owner's "Fix the rule"):**
- The column solve gives a link `kettle boil`: the bottom tray's liquid boiled by the reboiler's duty at its pressure. It
  is the same stream the sizing rates the kettle on: `ColumnSizing.kettleFeed` and `kettleBoiled`, now shared with
  `BlockSizing`.
- The rule compares T_sat with it plus `HeatSides.WATER_APPROACH`, 5 K. That is the world's kettle approach
  (`ColumnOperation.kettleTakes`, `APPROACH_KELVIN`) and the sheet's MUST row for a kettle (`Limit.KETTLE_DRAW_APPROACH`).
  No constant is added.
- Colder steam keeps its typed flow with `column.steam_low`. The message now names the kettle's boiling liquid
  (en_us.json).
- Steam that passes the rule condenses at least 5 K over every point of the kettle's liquid, so the sized kettle's cold end
  can no longer read red from the rule's flow.

**Tests:** `aReboiledColumnTakesAKettle`'s steam goes from 100 to 160 bar at 800 K (T_sat 620.5 K, over 599.9 + 5 K).
The new `steamUnderTheKettlesBoilingKeepsItsTypedFlow` holds the 100 bar steam to its typed 27.02 kg/s, `column.steam_low`
and a positive cold end.

**Moved values:** no bundled example has a steam reboiler (the ethanol rectifier's reboiler is a free side, which the rule
does not read). The selected tests with a steam reboiler (`UtilityRegulationTest`, `FlowsheetColumnTest`,
`PlantOverlayTest`) passed unchanged. No pinned value moved.

## D12: the shell boiler's fuel nozzle

**Expected:** a fuel-fired shell boiler's FUEL nozzle opens onto a free cell, where the player's pipe block joins it.

**What the code did:** both review runs stopped while building the plant: `FUEL line blocked … (boiler1 fuel, pipe 0
along west): 24, 1, 0 from the base holds block.icheme.equipment_shell`. The world's boilers are 3.4 m.
`ShellBoilerDesign.fuelLine` set the flange a neck clear of the burner's fan box (`floor(side − NECK)`) and did not look
at the shell. From 3.2 m the shell's −x face (`a − r − 0.03`, in the head rings' radius) reaches into the cell in front of
the nozzle, so that cell was one of the boiler's own. A player could not fuel these boilers either. The defect predates
this batch: 0.42.1's boiler revision.

**The fix (the owner's A, one rule for all sizes; the corrected form accepted by the main thread, no veto):** `plane = min(floor(side − NECK), floor(a − r − 0.03))`. The flange
keeps its neck from the fan box and stands no further in than the cell face west of the boiler's −x face. The formula
first put to the owner, `floor(min(side, a − r − 0.03) − NECK)`, also grew the 2.6 and 2.8 m boxes by one cell and shifted
their other pipe blocks. The built form gives the outcome the owner approved. Layout revision 3 → 4, so placed boilers
refresh. The code guide's design table (`equipment-designs.md`) carries revision 4; `FORMATS.md` lists no per-design
layout revision.

**Moved pipe blocks** (liquid fuel boiler facing north, box frame, from the layout table lines before and after):

| Size | FUEL pipe block | Other change |
|---|---|---|
| 1.2 to 2.8 m | unchanged (−1,1,0) | none: the same cells, box and stamps |
| 3.0 m | 0,1,0 → −1,1,0 | the nozzle's own cell joins the shell (123 → 124 cells) |
| 3.2 m | 0,1,0 → −1,1,0 | none |
| 3.4 m | 0,1,0 → −1,1,0 | none |
| 3.6 m | 0,1,0 → −1,1,0 | none |
| 3.8 m | 0,1,0 → −1,1,0 | none |

A placed 3.0 m fuel boiler's fuel pipe no longer joins: its block stands where the nozzle's own cell now is, and the
refresh never overwrites a block. From 3.2 m no pipe could stand there. The mod is unreleased.

**Tests:**
- `EquipmentLayoutGoldenTest`'s table: revision 4 on the shell boilers' rows, and a new row for the 3.8 m fuel boiler.
- The new `everyNozzleFacesACellOutsideItsUnit`: every designed kind at every size, and a shell boiler with each heater
  (808 shapes). On the old rule it finds exactly the four fuel boilers from 3.2 m (a probe on the old class, measured).
- The plant's blocked-line error now names the cell from the plant's base and what stands in it or beside it
  (`PlantBuilder.why`). That is how this stop was read.

## D13: the tower's makeup and blowdown pipes drawn unjoined

**Expected:** a pipe before a cooling tower's MAKEUP (`WATER`) or BLOWDOWN nozzle joins it, and it is drawn joined, as
before any other nozzle. The network joins it: the tower's outer hidden ports stand in the port lane of those nozzles' own
cells, facing out, "so the player's line meets it" (`FluidWorldAuthority.towerPort`). `CoolingTowerGameTests` proves
that join by islands.

**What the code did:** with D12 built, the run's start stopped at its settle step: `unjoined nozzles: the
INDUCED_DRAFT_COOLING_TOWER …, nozzle WATER (2), pipe at …: its block state is not joined north`, and the same for
BLOWDOWN (3). `PhysicalFluidTopology.builtFaces`, the drawing's one rule, hides every port-lane device: a running column's
port shares its cell with the valve it holds, and that valve decides. Where no device stands across, it asks the
structure nozzle index, which leaves fluid devices out: their ports are their registration's. A tower's two unit nozzles
are in neither, so no pipe before them was ever drawn joined, a player's included. The physics was right; the drawing and
the start's join check were not. The defect predates this batch: the steam generation batch's WP7.

**The fix (D13, built without waiting under the owner's standing rule of 2026-12-11; no moved value):** where no device stands across a pipe's face, the face is also drawn joined to a hidden port in the next
cell's port lane that joins back through it (`hiddenPortMeets`). A running column's port still has its valve across, so
it is unchanged. A converter's inner ports stand inside their vessel, where no pipe stands. Islands and joins are
unchanged. Test: `PhysicalFluidTopologyTest.aPipeBeforeATowersOuterPortDrawsThatFace`.

## The hold (run option)

`./gradlew runReviewWorldServer -PreviewBatch=review-operation -PreviewHold=18000` holds the plant 18 000 paced ticks (15
min of play) after the start reaches DONE. It reports every `REPORT_TICKS` (600) for the whole hold: 30 reports, with no
early end at the third steady report. Each report adds one line, `review_operation t= hold steady=…`, from `Rig.held`,
which checks:
- the column on a solved table, with no `STEAM_SHORT` or `COOLING_SHORT`;
- each boiler within 5 % of its 10.2 bar set, with no alarm and its liquid within 10 % of its level volume;
- the basin within 10 % of its level, the circulation within 5 % of the condenser's design water, and the fill's outlet
  within 2 K of 298.15 K;
- no island held anywhere.

The test fails at the end if any report was off steady, naming the first. Unset (0), the gate runs as before. The bounds
(`HOLD_PRESSURE`, `HOLD_LEVEL`, `HOLD_FLOW`, `HOLD_TEMPERATURE`) are my choice. The option stays: it is the batch's
acceptance run and a tool for later batches.

## The 15-minute run

`./gradlew runReviewWorldServer -PreviewBatch=review-operation -PreviewHold=18000 --max-workers 4` on `27164dec6`, one
run, 2026-12-11. All 15 tests of the batch passed. `aCrudeColumnRuns` held 30 reports of 600 ticks after DONE (18 000
ticks: 15 min of play, 60 min of process time at the time factor 4). Every report was `steady=true`, with `misses=[]`
and `held_islands=0`. The column read `RUNNING`, `solved_table=true`, `alpha=1.000`, rule A off and not refused at every
report. Its four conditions are `ADVISORY`: the engine's notes on its data (reconstructed petroleum properties, the heavy
residue's estimate, the Cp fit, the PR78 coefficient), not on the process.

### Start

| Step | This run, t (ticks in the step) | Last run, 2026-12-09 (the dev world, `run/logs/latest.log`), t |
|---|---|---|
| valves | 292 | 1 |
| settle | 312 (20) | 21 |
| check | 313 (1) | 22 |
| utilities | 4 901 (1 453) | none |
| drive | 4 902 (1) | 100 |
| fuel | 4 903 (1) | 300 |
| fill | 10 377 (101) | 5 212 |
| warm | 10 577 (200) | 5 412 |
| done | 11 178 | 5 713 |

- The plant's build takes 292 ticks before the valves (the boilers' and the tower's registration and the longer lines).
- UTILITIES takes 4 588 online ticks: the basin's fill, the boilers' fill and their heat-up to the delivery.
- From the fuel step to DONE: 6 275 ticks, against 5 413 in the last run.

**Time to first steam:** the boilers' first cycle with steam is at t=4 901, at the delivery (500 kPa, 425.02 K), 4 588
ticks after the check (229 s of play, 918 s of process time).

### Boilers at UTILITIES

| t | B-101 kPa, liquid m³ | B-102 kPa, liquid m³ | firing kW (each) | what happens |
|---|---|---|---|---|
| 914 | 119.6, 15.57 | 120.2, 18.69 | 0 | the fill: 148.9 kg/s each, no cap (WP1); `LEVEL_LOW` and `BOIL_DRY` while under the low-low |
| 1 514 | 127.8, 32.51 | 134.0, 33.26 | 9 442 | at the level (33.94 m³), the burners at their rating |
| 4 514 | 447.3, 35.04 | 463.9, 35.09 | 9 442 | the heat-up |
| 4 901 | 500.0, 35.09 | 500.0, 35.09 | 9 442 | at the delivery: UTILITIES ready, no alarm |

The heat-up checks against the drums: about 32 t of water from 379.8 to 425.0 K takes 6.1 GJ, 650 s at 9.44 MW. The run
took 3 387 ticks, 677 s of process time.

### Tower loop

- The basin filled from t=314 at up to 684 kg/s on the 0.2 m makeup line (21.8 m/s), read from the basin's gains (82 m³
  a report). The log's `makeup_kg_s` is `TowerCut.Run.makeup`: the plan the last decision set (`TowerControls.decide`),
  0 while the GIVE account is held. It stood at 10 555 kg/s at t=914, since the plan has no cap (WP1) and the line sets
  the flow. It read 0.00 at t=1 514 to 2 714, while the basin filled from what GIVE held.
- The circulation pump started at 90 % of the basin's level (t=3 314). The basin stood at its level from t=3 914.
- Over the hold, the circulation ran 725.8 to 726.2 kg/s against 723.8. The spray returned at 308.06 to 308.98 K, and the
  fill's outlet stayed at 298.15 K with the fans at 0.79 to 0.84 of their power.
- The tower's duty, 30.6 to 33.4 MW, is the world's condenser duty: it booked 33.3 MW (solved 32.9 MW) at every report.
  The loop closes: 726 kg/s × 4.18 kJ/kg K × 10.83 K = 32.9 MW. The sheet sized the loop on 25.95 MW (see the findings).
- The makeup, 11.0 to 12.1 kg/s, is the evaporation. The blowdown stays at 0: the basin's dissolved solids rise from
  191.5 to 213.7 mg/kg, 0.75 mg/kg a report. At 12 kg/s of makeup carrying 220 mg/kg into 384 t, that is 0.0069 mg/kg
  per second of process time, as measured. The blowdown's set lies hours of process time away.

### Readings by report

The boilers' column reads pressure, then the pressure's offset from the 1 020 kPa set, then the level's offset.

| # | t | B-101 kPa / pressure / level | B-102 kPa / pressure / level | basin level | makeup kg/s | basin TDS mg/kg | fan share | circulation kg/s | return K | fill out K | tower duty MW |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 11777 | 1021.6/0%/1% | 1008.0/-1%/3% | -0% | 11.01 | 191.5 | 0.791 | 725.8 | 308.06 | 298.15 | 30.61 |
| 2 | 12376 | 1018.5/-0%/0% | 1007.4/-1%/2% | -0% | 11.24 | 192.2 | 0.801 | 725.9 | 308.27 | 298.15 | 31.19 |
| 3 | 12975 | 1020.5/0%/0% | 1006.7/-1%/1% | -0% | 11.42 | 193.0 | 0.809 | 725.9 | 308.41 | 298.15 | 31.65 |
| 4 | 13574 | 1020.6/0%/0% | 1006.5/-1%/0% | -0% | 11.57 | 193.7 | 0.816 | 726.0 | 308.53 | 298.15 | 32.02 |
| 5 | 14173 | 1019.3/-0%/-0% | 1009.0/-1%/0% | -0% | 11.68 | 194.4 | 0.821 | 726.0 | 308.62 | 298.15 | 32.31 |
| 6 | 14772 | 1019.3/-0%/-0% | 1009.6/-1%/0% | -0% | 11.77 | 195.2 | 0.825 | 726.1 | 308.70 | 298.15 | 32.54 |
| 7 | 15371 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 11.86 | 196.0 | 0.828 | 726.1 | 308.75 | 298.15 | 32.73 |
| 8 | 15970 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 11.91 | 196.7 | 0.831 | 726.1 | 308.80 | 298.15 | 32.88 |
| 9 | 16569 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 11.95 | 197.5 | 0.833 | 726.1 | 308.84 | 298.15 | 32.99 |
| 10 | 17168 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 11.99 | 198.3 | 0.835 | 726.2 | 308.87 | 298.15 | 33.09 |
| 11 | 17767 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.02 | 199.0 | 0.836 | 726.2 | 308.89 | 298.15 | 33.16 |
| 12 | 18366 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.03 | 199.8 | 0.837 | 726.2 | 308.91 | 298.15 | 33.22 |
| 13 | 18965 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.07 | 200.6 | 0.838 | 726.2 | 308.92 | 298.15 | 33.27 |
| 14 | 19564 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.07 | 201.3 | 0.838 | 726.2 | 308.94 | 298.15 | 33.30 |
| 15 | 20163 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.08 | 202.1 | 0.839 | 726.2 | 308.95 | 298.15 | 33.33 |
| 16 | 20762 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.08 | 202.9 | 0.839 | 726.2 | 308.95 | 298.15 | 33.36 |
| 17 | 21361 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.10 | 203.7 | 0.840 | 726.2 | 308.96 | 298.15 | 33.38 |
| 18 | 21960 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.11 | 204.4 | 0.840 | 726.2 | 308.96 | 298.15 | 33.39 |
| 19 | 22559 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.12 | 205.2 | 0.840 | 726.2 | 308.97 | 298.15 | 33.41 |
| 20 | 23158 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.12 | 206.0 | 0.840 | 726.2 | 308.97 | 298.15 | 33.41 |
| 21 | 23757 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.11 | 206.8 | 0.840 | 726.2 | 308.97 | 298.15 | 33.42 |
| 22 | 24356 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 207.5 | 0.841 | 726.2 | 308.98 | 298.15 | 33.43 |
| 23 | 24955 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.12 | 208.3 | 0.841 | 726.2 | 308.98 | 298.15 | 33.43 |
| 24 | 25554 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 209.1 | 0.841 | 726.2 | 308.98 | 298.15 | 33.44 |
| 25 | 26153 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 209.9 | 0.841 | 726.2 | 308.98 | 298.15 | 33.44 |
| 26 | 26752 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.12 | 210.6 | 0.841 | 726.2 | 308.98 | 298.15 | 33.44 |
| 27 | 27351 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 211.4 | 0.841 | 726.2 | 308.98 | 298.15 | 33.44 |
| 28 | 27950 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 212.2 | 0.841 | 726.2 | 308.98 | 298.15 | 33.45 |
| 29 | 28549 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.12 | 213.0 | 0.841 | 726.2 | 308.98 | 298.15 | 33.45 |
| 30 | 29148 | 1019.4/-0%/-0% | 1009.7/-1%/0% | -0% | 12.13 | 213.7 | 0.841 | 726.2 | 308.98 | 298.15 | 33.45 |

### The boilers' log lines

The log's `steam_kg_s`, `feed_kg_s` and `firing_kW` are one cycle's (20 s of process time). The report reads every
sixth cycle (600 ticks are six cycles of 100), always at the same phase. The cycles ran through the hold: the hardness
and the scale rose at every report. The averages close the balance. Hardness enters only with the feed (110 mg/kg), no
blowdown runs, and the scale is counted. Over t=15 371 to 24 955:
- B-101's hardness rose 1.54 mg/kg a report: 3.58 kg/s of feed.
- B-102's rose 1.03 mg/kg a report: 2.38 kg/s of feed.

Their sum, 5.96 kg/s, is the column's steam, 1 190.55 kmol/h = 5.958 kg/s. What the sampled cycles show is the first
finding below.

### Column

- **Steam inlet:** the column's steam stream `STEAM0` enters at 417.5 K and 272.7 kPa: the boilers' saturated steam at the
  delivery, 425.02 K, throttled by the column's valve. The sizing reads 417.45 K at 270.7 kPa. The last run took the
  generator's 533.15 K at 5 bar. No reading of its column inlet is stored.
- **First solves:** DONE at t=11 178 (last run 5 713). Every report from t=11 777 is on a solved table.
- The bottoms leave at 569.6 K (`BOTTOMS0`), against 559.49 K in the sizing's run of the world sheet (see the findings).
  No world reading of the last run is stored to compare. On the bundled sample, the saturated steam leaves the bottoms
  4.7 K colder (D9).
- Condenser 33.3 MW booked; pumparounds 13.09, 21.01 and 13.24 MW; heaters 41.2 and 39.9 MW (convection and radiant).

### Findings (no change made)

- **The boilers' sampled cycles do not balance.** At the sampled phase, for 25 reports: B-101 reads 3.712 kg/s of steam
  against 3.194 kg/s of feed, B-102 3.861 against 0, both at a level that holds to 0.01 m³. B-102's sampled firing, 1.8 MW,
  is far under the 5.5 MW its average 2.38 kg/s needs. So feed, steam and firing swing between the cycles in a period the
  report cannot see. Candidates, neither checked: the feed reaches the drum in uneven parts as its island books it, or the
  level and firing loops hunt (WP1 removed `FEED_BOUND`; step 7 of `BoilerOperation.cycle` records an earlier alternation
  between the clamps). The diagnosis needs the boilers' lines at every cycle over one report: proposed, not run. The
  hold's bounds on pressure and level held at every report.
- **The world's condenser books 33.3 MW, where the sheet sized the loop on 25.95 MW.** The tower holds the fill's outlet
  at 298.15 K with its fans at 0.84 and the circulation at its design. The world column's own solve sets that duty. Not
  explained here.
- **The world's bottoms leave at 569.6 K, where the sizing's run of the world sheet reads 559.49 K.** Not explained here.
- **The column's steam valve reads 3.972 kg/s**, exactly 2/3 of the 5.958 kg/s the column takes and the boilers feed on
  average (measured). Read from `plant.world.view(valve).massFlow()`. The mechanism is not checked. A player reading that
  valve would see 2/3 of its flow.
- **`desalter status=OVERDRAWN … nozzle=BRINE`**, 15 lines, one per component, at the server's stop after the hold, none
  during it. Each gave about 2.4 times what its account held; the clamp books the rest as the port's MINT record, so the
  ledger stays exact. `review-control-yard`'s shorter run shows none at its stop. No stored run with a running column
  exists to compare. The mechanism is not checked.
- **The circulation pump reads `CAVITATION`** for the whole hold ("limit 159 887 Pa on this fluid"). The basin's water is
  saturated with air, so its bubble pressure stands over the suction's. That is the same reading as the sheet's
  `SUCTION_BOILING` on the cold water. The pump runs at its flow.
- **B-102 sits 1 % under its set**, at 1 006.5 to 1 009.7 kPa, with its sampled firing at 0 to 3.7 MW. B-101 holds 1 018.5
  to 1 021.6 kPa. The two drums share the 5.96 kg/s as 3.58 and 2.38 kg/s. Within the hold's 5 % bound.



## Probes and run options

- **`-PreviewHold=<ticks>`** (`ReviewBatch.HOLD`, `icheme.review.hold`, `build.gradle`'s `reviewWorldServer`) and
  **`Rig.held`**: stay. They are the batch's acceptance run and a tool for later batches; unset, the gate runs as before.
- **`PlantBuilder.why`**: stays. It is the blocked-line error's text.
- **Scratch probes**, never committed, in `tmp/wp2-utilities/probe/`: `BoilerPortProbe` (a shell boiler's nozzle fronts by
  size), `FrontProbe` (every designed shape's nozzle fronts, now `everyNozzleFacesACellOutsideItsUnit`), `TableProbe` and
  `FuelLines` (the layout table's lines before and after D12), and the earlier `KettleProbe`, `SampleProbe` and
  `RowProbe` (D9 and D11). Nothing under `src/` holds a probe.

## Choices taken

- **Tower size: 6 cells of 8 m.** The plan's rule is "the least area holding 683.5 kg/s at 2 kg/s per m²". Over the
  induced-draft sizes and 1 to `TowerBank.MAX_COLUMNS` cells, the least area is 6 × 8 m = 384 m², not 3 × 12 m = 432 m².
  The rule is coded as written; ties go to fewer cells. The main thread kept 6 × 8 m as the rule's result: the plan's
  3 × 12 m estimate missed it. The 8 m cell's lower spray inlet also lowers the circulation pump's head.
- **Tower placement: north-west.** It stands west of the receiver and the condenser, its north wall level with the
  receiver's north end, so the loop stays short. The circulation pump stands below its south wall. The box grows to hold
  them. The boilers stand east of the column.
- **Circulation head: the spray inlet's height + 20 m.**
- **Boiler fuel bore: the gas line rule, at the burner's efficiency of 0.85.** The fuel's mass is the built rating ÷ 0.85
  ÷ 50 MJ/kg (methane's lower heating value).
- **Probes by reading**, with the stored `shell-boiler` result, not by a new run.
- **One steam feed only.** `layout()` throws if a plant with utilities has more than one steam feed, has no preheat or no
  motors. The review plant has one.
- **The steam row is read, not computed (D8, accepted).** `deliveredSteam` runs the boilers and M-101 alone and reads
  `STEAM`'s temperature, so the row equals the supply bit for bit and `column.steam_cool` never warns on an ulp.
- **Size all's circulation follows its first run.** It is set before the pass from the condenser's duty in the run Size all
  starts with, as every size is. A door at 9.0 m moves it 0.16 %, so `aNewDiameterMovesTheProcessOnlyThroughTheColumn`
  leaves the loop's streams out, and `sizeAllAppliesTheProposalAndRatesIt` checks the loop's items against Size all's own
  facts, not the plain pass's. A second pass to follow the sized re-run (8.6 K instead of 10 K) would cost a run more for
  16 % water over what the sized run needs.
- **The warm start's makeup band.** The tower's makeup closes its basin on the cold water tear, so it carries that tear's
  closure (`FlowsheetSolver` flow tolerance 1e-4 of the circulation). `aRunFromASteadyOneStartsTheColumnWhereItEnded`
  reads its move on the circulation's scale: 0.0244 kg/s on 724, 3.4e-5.
- **The air-cooled condenser variant drops the loop.** An air cooler has no water passage, so `warm water` had no source.
- **`DrawCallTest` budgets at measured + 10 %:** 471 draw calls (518) and 29 frame-batch runs (32), for 5 units and 11
  lines more.
- **The delivery is set after placement.** `delivered()` sets each boiler's delivery to `SUPPLY` once it is registered.
  Registration is synchronous on placement. `UTILITIES` still waits on it.

## Verification

- `compileJava`, `compileFluidGameTestJava`, `testClasses`: green.
- `affected.mjs select --since f6b305ab7`: `test` 23 of 809 classes, `equipmentGates` 1 of 48, no `FULL` line. 24
  classes, 131 tests, 0 failures, 0 errors. Run at 21:32 on 2026-12-10 on the tree committed as `737b9bdde` 40 s
  later. The worktree was reused from an older session: `build/test-results` holds only these 24 files, all from this run.
- After D9 and D11 (`76d5c020f`): `select --since 737b9bdde..76d5c020f`, 684 picks, no `FULL`. The two failures it found
  (`sizeAllAppliesTheProposalAndRatesIt`, `h101TakesACabin`) were re-pinned in `0e5c4c1d2`, and `CrudeUnitSampleTest`
  passed whole (42 of 42, its left-out methods included).
- After D12 and the drawn joins (`27164dec6`), on the final code: `select --since 7f50f2e2f`, 907 picks (LanguageFilesTest
  and UnitTextTest left for the translation commit), no `FULL`.
  - `test`: 581 classes, 3 741 tests, 1 failure: `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese`, which waits
    for the translation commit.
  - `holdGates`: 16 classes, 104 tests, 0 failures. `equipmentGates`: 44 classes, 400 tests, 0 failures.
  - `select` reports the hold-fuzz campaign due (`PhysicalFluidTopology` changed): left to the final lane.
- Left-out methods run by name, as D12 and the drawn joins touch them:
  - Passed: `RenderDetailTest.aCoarseClientKeepsEveryServersLayoutPortsAndCollision`,
    `ShapeRasterizerTest.everyPieceStaysInsideItsCellAndFacesOutwards`, `ShapeRasterizerTest.solidMatchesTheFacetedVolume`,
    `DrumReservoirTest.pipesJoinADrumOnlyAtItsNozzlesWithTheirDeclaredPorts`, and
    `ColumnSuspensionTest.aRunningColumnsPortSplitsTheLineAndAStopJoinsItAgainWithEveryVesselAsItWas` (a running column's
    port keeps its drawing).
  - `ProcessUnitTest.everyNozzleNeckAtItsLargestStandsClear` fails on STIRRED_REACTOR 3.2 m (VAPOUR_OUTLET) and
    GRATE_BOILER 6.5 to 10.5 m (FEEDWATER). It lists every failure, and no shell boiler is among them.
  - `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe` fails on a 1 400 kW MOTOR ("max axis 0: 2") and stops there,
    before the shell boilers. A probe ran its checks on every shell boiler size, heater and heading (168 shapes): none
    fails.
  - In `science/equipment`, only `ShellBoilerDesign.java` changed since main (`f6b305ab7`), and `ProcessUnitTest` did not.
    So both failures stand on code unchanged since main. The free-block test's pipe-block check is what `everyNozzleFacesACellOutsideItsUnit`
    keeps in the lane for every kind.
- The drawings of `SHELL_BOILER_LARGEST_FUEL` and `SHELL_BOILER_FUEL_VALVES` (`tools/equipment-drawings/update.ps1 -Only`,
  at `27164dec6`; the 3.8 m scene's iso, +X, −Z and +Y views read). The fuel train leaves the burner's −x flank before the
  door, at the line's height, and its flange stands past the shell's −x face. Nothing clips.
- `review-operation` with the hold and `review-control-yard`: one run each on `27164dec6`, both 15 of 15 passed. The runs
  before them stopped at the build (D12) and at the settle step (the drawn joins): each was read from its log.

## Follow-ups

- `steam-generation.md`: remove the stale trap on steam lines on `icheme:refinery`.
- The plan's package id: `icheme:refinery`, not `icheme:tjl20_methane`.
- In-game look of the boilers, the tower and the loop: not seen in a client.
- The column's steam valve reads 2/3 of the flow it passes (findings above): a diagnosis of `view(valve).massFlow()` on a
  running column's steam station.
- The desalter's BRINE overdraw at the server's stop after a long run: a diagnosis, from a held run's stop.
- `select` reports the hold-fuzz campaign due (`PhysicalFluidTopology` changed): the final lane's.
- `everyNozzleFacesACellOutsideItsUnit` rasters 808 shapes in `equipmentGates`. The same check in
  `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe` is left out of the lane for cost: merge prep weighs it against
  the lane's ceiling.
- The two left-out `ProcessUnitTest` methods that fail on code unchanged since main: STIRRED_REACTOR 3.2 m's and
  GRATE_BOILER 6.5 to 10.5 m's necks, and a 1 400 kW MOTOR's frame.
- The boilers' cycles at every cycle over one report (the first finding).
