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
- RESULTS-PENDING: the two review GameTests, after WP1's merge.

## Probes (plan section 3, "Probes")

1. **The column's check with the condenser on a loop: passes, by reading.** `AssemblyReport.complete()` is "no misplaced
   and no missing slot". A member's utility side is only reported as `PortState.UTILITY` (`AssemblyMatcher`, about line
   656), for the client's assembly tool. Nothing in `complete()` reads what a utility port connects to. The review run
   confirms it: RESULTS-PENDING (`step=CHECK` reached).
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

**The fix (the owner's A, one rule for all sizes):** `plane = min(floor(side − NECK), floor(a − r − 0.03))`. The flange
keeps its neck from the fan box and stands no further in than the cell face west of the boiler's −x face. The formula
first put to the owner, `floor(min(side, a − r − 0.03) − NECK)`, also grew the 2.6 and 2.8 m boxes by one cell and shifted
their other pipe blocks. The built form gives the outcome the owner approved. Layout revision 3 → 4, so placed boilers
refresh.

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

## The tower's makeup and blowdown pipes drawn unjoined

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

**The fix:** where no device stands across a pipe's face, the face is also drawn joined to a hidden port in the next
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

## Start

RESULTS-PENDING: the `column_test_world step=… reached t=… ticks=…` lines against the last run (2026-12-09: check
t=22, drive t=100, fuel t=300, fill t=5212, warm t=5412), and the time to first steam.

## Boilers at UTILITIES

RESULTS-PENDING: pressure, level, steam, feed, blowdown, firing, fuel, alarms. What the column's steam valve passes before
the start.

## Tower loop

RESULTS-PENDING: the basin's level, makeup, blowdown, TDS and fan share. The condenser water's flow and return
temperature.

## Column

RESULTS-PENDING: the column's report lines against the last run. The saturated steam's effect on the bottoms (the plan:
1.4 MW less into the sump than the generator's superheated steam).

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
- RESULTS-PENDING: `review-operation` and `review-control-yard`, one run each after WP1's merge.

## Follow-ups

- `steam-generation.md`: remove the stale trap on steam lines on `icheme:refinery`.
- The plan's package id: `icheme:refinery`, not `icheme:tjl20_methane`.
- In-game look of the boilers, the tower and the loop: not seen in a client.
