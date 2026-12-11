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
- Fixed after the run, on the main thread's request ("fix bugs" before the merge):
  - D14: the column's steam inlet stood open behind its own boilers' rows in every other cycle, so the boilers' cycles
    swung and the steam valve read 2/3 of its flow (`ControlConstraints.standing`).
  - D16: the sheet called a gas-saturated cold liquid a boiling suction. `Service.of` now reads the pump's own limit. The
    review plant's cold water holds no gas and is unaffected.
  - D17: a save replayed the desalter's brine port past a cycle that had not run, and minted water
    (`replayThrough` on the desalter and the boiler cuts). A load did the same before the ports stood
    (`PhysicalRegistry.load` no longer materialises). The main thread made no veto on D14, D16 or D17.
- Not this batch's (item 4): the world's condenser at 33.3 MW against the sized sheet's 25.95 MW, and its hotter bottoms.
  Measured: the world's charge takes about 7 MW more heat to the same 638 K coil outlet. Read: the charge path is
  unchanged by WP2. Candidate, inferred and not read: the world's coil outlet stands near the column's pressure, and the
  sheet's at 12.95 bar.
- D15 (the main thread's choice C): the circulation pump's suction is flooded. The tower stands on a 4 m plinth, its basin
  outlet level with the pump's suction; σ rose from 3.71 (`CAVITATION`) to 5.51. No rule changed.
- D18: the world column is designed on the delivered steam, not the preset's 533.15 K. D19: the circulation pump is held
  stopped with its flow set before its motor runs.
- The 15-minute run on `74a905f8c` (D14 to D17) passed: 30 of 30 reports steady, the steam valve at 5.958 kg/s,
  both drums at 1 020.0 kPa with steam equal to feed, no `OVERDRAWN` at the stop (one run: 0 lines against 15 before;
  the overdraw depends on timing, and `KettleSteamTest` holds the mechanism). `review-control-yard` passed (15 of 15).
  No run here loaded a saved world through `FluidWorldAuthority`: the load change stands on the harness's save-and-load
  tests and on a read of the loader between `registry.load()` and the ports' installation.
- On `ff177c4e4` (D15) the 15-minute run failed once: report 1 caught the column's first composition solve stalled. Its
  one replay passed. Both causes were this batch's plant: the world column's start table on the preset's 533.15 K steam
  (D18) and the circulation pump running out before its start (D19).
- On the final code (`d5c7c89ec`) the 15-minute run passed in one run: 30 of 30 steady, no `SOLVE_REFUSED`, σ 5.56 to
  5.58, no `CAVITATION` at any report. `review-control-yard` passed (15 of 15).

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

`cold water` takes two runs of 0.6 m for 723.8 kg/s, yellow on the one-run row. A real loop of this size has two or more
circulating pumps with their own suctions. It is a cold suction: the sheet's makeup is pure water (an earlier line here
said "boiling, from dissolved air"; D16 corrects it).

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

## D14: the column's steam inlet stood open behind its own boilers' rows

**Expected:** two boilers deliver into one header, and the column's steam valve takes what its inlet plan asks, 5.958 kg/s
on average. Each boiler's steam port regulates at its own plan, 4.083 kg/s (its rating). The header carries the sum, and
the column's valve regulates below that sum. The steam drawn, the feed and the firing then hold steady from cycle to
cycle.

**What the code did:** cycle probes logged both boilers and the header island at every cycle over two reports. The feed
was 0 in the window. The tower's GIVE case was not involved. The header island alternated in 100-tick blocks, locked to
B-102's cycle ticks:
- One block: the column's valve was `VALVE_OPEN` at 7.94 kg/s against its 4.26 kg/s target. B-101 regulated at 4.083 and
  B-102 ran open at 3.86 kg/s, firing 9.44 MW.
- The next block: the column's valve regulated at 3.97 kg/s. B-101 ran open at 3.08 and B-102 at 0.89, firing about
  0.5 MW.

The column's inlet plan then swung its gain between 4/3 and 2/3. It held 52 928 and 50 986 mol against its 39 685 mol aim.
The report always sampled the low block, so the steam valve read 3.972 kg/s, 2/3 of the average (item 3).

The cause is `ControlConstraints.standing`, the "lower target wins" rule (owner, 2026-11-02). It sorts flow regulators by
rank, then by target. A cut unit's outlet port (its node is its valve) has rank 1, the same as the column's inlet. At
4.26 kg/s the column's row sorted after both 4.083 rows. Its flow is their sum, so its row became dependent and "stood"
open, and `DeviceModes` never let it regulate. At 3.97 kg/s it sorted first and regulated. Each block's plan moved the
target across 4.083, so the order flipped at every cycle.

**The fix (D14):** `standing` now sorts the regulators by `settled`. It places the rows in the old order. When a placed row
fixes a regulator's flow above that regulator's own target, the regulator moves in front of the same-rank row that made
it dependent, and the order is placed again. The lower target still wins on a line. A regulator whose flow other rows fix
now stands open only where that flow is within its own target. Islands, ranks and the junction basis are unchanged.

**After the fix** (the 15-minute run on the final code, below): the steam valve regulates and reads 5.150 kg/s at the
first report, 5.955 at the sixth and 5.958 from the ninth to the thirtieth. At every report from the ninth on:
- B-101 sends 4.083 kg/s (its rating) against 4.080 to 4.085 of feed, firing 9.44 MW at 1 019.6 to 1 020.0 kPa;
- B-102 sends 1.875 kg/s against 1.873 to 1.876 of feed, firing 4.33 MW at 1 020.0 kPa.
The sampled cycles balance, and 4.083 + 1.875 = 5.958 kg/s, the column's steam. No block alternates.

This changes the order of the owner's "lower target wins" rule (2026-11-02) where a regulator's flow is fixed by rows of
its own rank. The main thread made no veto.

**Test:** `FlowControlTest.anInletFedByParallelOutletsRegulatesBelowTheirSum`. Two generators each feed a COLUMN_SENSOR
valve at 0.02 into a header, which feeds an inlet valve at 0.015, 0.03 and 0.05. Below 0.04 the inlet regulates and
takes its target. Above 0.04 it stands open and takes 0.04. The outlets stay at 0.02 or below. 15 of 15 passed.

## D15: the circulation pump's suction is flooded (item 2)

**Expected:** a cooling tower's circulating pump takes its suction flooded: its eye stands below the basin's lowest
operating water, on a short suction line. A factory-built induced-draft tower stands on a raised support for that reason.

**What the code did:** the sized pump (0.55 m discharge, 500 rpm) has its shaft and eye 4.5 m up. Both the tower and the
pump stood on the plant's floor, so the eye stood 3.5 m over the basin's 1.0 m of water. The pump read NPSH available
8.17 m against NPSH3 2.20 m at a speed share of 0.685: σ = 3.71. `MachineHealth` shows `CAVITATION` below `Wear.INCEPTION`
= 4 (Gülich's inception), with the wear at 0.027 of its peak. Neither suspect was wrong:
- `MoverSuction.release` already leaves dissolved N2 and O2 out of the vapour pressure (they are above their critical
  temperatures), and the basin holds only the salts and hardness tags;
- the pump's limit is water's 3.2 kPa.
The review's earlier text (air-saturated water, "the same reading as the sheet's SUCTION_BOILING") was wrong. The
sheet's `PUMP_NPSH` (HI, a 1 m margin) passes the pump.

**The fix (D15, the main thread's choice C, no rule change):** the tower stands on a smooth-stone plinth
(`PlantBuilder.plinth`: a block under each cell of its lowest layer, removed with the plant). The layout raises it so
its basin outlet is level with the pump's suction: 4 m for the sized pump, a straight and level suction line, the
shortest the layout allows. It is also the least whole-block raise that floods the eye: the basin's lowest operating
water (its level-low share, 0.9 of the 1.0 m level) then stands at 4.9 m, over the eye at 4.5 m. The layout throws if a
pump's eye is not under that water. The other options are left: B (the sheet asks 4 × NPSH3: every atmospheric-tank
pump near D21's 3.3 m NPSH3 fails it) and D (the word only above a wear intensity, a change to D37).

**Result** (the 15-minute run on `ff177c4e4`, below): NPSH available rose by the raise, from 8.17 to 12.17 m, against
NPSH3 2.20 m. σ = 5.51 to 5.53 at every report, over the 4.5 the main thread asked, and no `CAVITATION` after the start.
A level swing of 0.1 m moves σ by 0.05.

**Before the start, a new transient, fixed as D19:** until the start step set the pump's flow (t = 3 311), its drive ran
at its default full speed. On the floor the pump could not prime ("pump cannot drive forward"). Flooded, it primed and
ran out at 1 245 kg/s, NPSH3 6.07 m, σ = 1.86, reading `CAVITATION` for those 2 400 ticks.

**Follow-up (no rule change here):** the sheet passes HI's 1 m margin where the world shows `CAVITATION` below Gülich's
inception at 4. The two should agree.

## D16: the sheet's suction class reads the pump's own limit

**Expected:** the sheet calls a suction boiling when it stands within 0.3 bar of the pressure where it would flash in the
pump. A trace of permanent gas leaves solution as a little gas, not as the vapour a pump cavitates on. That is the rule
the world's pump already uses: `ReleasePressure.limit(p_v, E)`, the larger of the condensables' vapour pressure and the
zone edge E, where a share of vapour by volume first appears.

**What the code did:** `Service.of` compared the suction with the bubble pressure over all compounds. A water
saturated with nitrogen at 1 atm and 298.15 K (x = 1.17e-5, as a basin under air) has its bubble pressure at 1.026 bar, over
its own 1.013 bar, so the rule called it `SUCTION_BOILING`, although it boils at 3.2 kPa.

**The review plant's own sheet is not affected.** Its makeup is pure water (`MAKEUP WATER`'s feed), and the tower adds
only dissolved solids and hardness tags. So its cold water was a cold suction under the old rule too, and D16 moves no
reference on it. The review's earlier line ("the basin's water carries air", a boiling suction) was never measured and
was wrong.

**The fix (D16):** `Service.of` reads `ReleasePressure.limit(FlowThermo.vapourPressure, FlowThermo.zoneEdge)`. The
nitrogen-saturated water's edge is E = 0.71 bar, a spare of 0.30 bar, so it is `SUCTION_COLD` (at the 0.3 bar threshold).
The dissolved gas still counts through E: at x = 1e-4 (bubble pressure 8.7 bar) the water is `SUCTION_BOILING`. A crude at
400 K keeps its class: bubble 4.34 bar, p_v 2.21 bar, E 4.17 bar. The light ends are condensable, so the edge stays near
the bubble pressure.

**Tests:** `ServiceTest.aSuctionIsBoilingWithinItsThresholdOfItsEdge` (in place of the bubble-pressure test: BOILING at
the edge + 0.25 bar, COLD at + 0.35) and `waterSaturatedWithAPermanentGasIsAColdSuction` (N2 at x = 1.17e-5 is COLD at
101 325 Pa and 298.15 K; x = 1e-4 is BOILING). 24 of 24 passed.

## D17: a desalter's and a boiler's certified port island replays to its unit's next cycle (item 5)

**Expected:** an outlet port's account holds what the unit's last cycle credited. A port island takes from it only up to
the unit's next cycle, and the next cycle credits again. A save materialises every certified island first: its replay
books its takes through the save tick (`FluidWorldAuthority.capture`).

**What the code did:** a certified island's replay stops at `Ports.replayThrough` (decision D A, the steam generation
batch's WP7). Only the cooling tower answered it. At the stop after the 15-minute hold, the save replayed the desalter's
BRINE port island past a cycle that had not run. It gave 2.4 times what the BRINE account held, on every component (15
`OVERDRAWN` lines). The clamp booked the rest as the port's MINT record, so the ledger stayed exact, but water was made.
Any save does it, an autosave included, whenever the island is certified across a cycle tick. The boilers' outlet ports
had the same gap.

**The fix (D17):**
- `DesalterCut` and `BoilerCut` answer `replayThrough` as the tower does. They return the unit's next cycle, or the cycle
  after it from a committed tick past it.
- The bound moves only where its islands are re-weighed. The scheduler's check re-derives each certified island's
  deadline from it, and the first form (`4c9462035`) failed three save-and-load tests on that check ("deadline=422137
  expected MAX"). Now the unit's operation reads the bound without restoring its run (`cycleDue`): the run's next cycle,
  else the saved state's, which is what a restore gives. A certified port island always has one or the other, because a
  slice's `ready()` restores the run first. After each cycle the unit re-weighs its certified port islands (`reweigh`,
  as `TowerCut#moved` does).
- A load books no replay before the units' ports stand. `PhysicalRegistry.load` runs after the saved islands are
  registered and before any unit installs its ports. It read the islands through `snapshots()`, which materialises
  every certified island. So a port island saved at its pending cycle replayed past it at the load: the same overdraw,
  moved from the save to the load. `KettleSteamTest`'s load continuation found it. With the shell's id lower, the saving
  world's STEAM island stood at the pending cycle 4 037 while the loaded one stood at 4 081, and the cycles' duty
  differed by 9.2e-4. `load` now reads the islands as stored (`coordinator.observe()`): it needs only their structure
  and stored contents. The continuation matches to 2.2e-6. The tower's bound (WP7) had the same gap at a load.

**Tests:** `DesalterOperationTest.aPortIslandReplaysToTheUnitsNextCycle` and
`BoilerOperationTest.theSteamIslandReplaysToTheBoilersNextCycle`. `ReplayThroughTest` holds the coordinator to the bound.
The save-and-load tests hold the rest: `BoilerCutTest` and `DesalterCutTest`'s `theUnitSavesExactlyAndALoadedWorldRunsOnFromIt`,
`BoilerOperationTest.aLoadRebuildsTheLastFuelsHeatFromItsAccount`, and
`KettleSteamTest.theTransitAndTheBathSurviveALoadWhicheverSideHasTheLowerId`.

## D18: the world column's start table on the delivered steam

**Expected:** the column's start table is solved on the steam the column will get, as the sheet's row is since D8: the
boilers' saturated steam, 425.02 K in the row, 417.5 K at the column's inlet after its valve (the same enthalpy). Its
first composition solve then starts from the steam it reads.

**What the code did:** `review(SizedPlant)` gave `Options` no design, so the rig rebuilt the column input from the
bundled preset (`layout`: `V3ColumnPresets.input` of the default preset, scaled, at the sized diameter). That preset
carries the superheated 533.15 K steam. D8 had moved only the sheet's rows. So the world column's start table was built
on steam 116 K hotter than it gets. In the first run on `ff177c4e4`, report 1 still read that table (STEAM0 at 533.2 K),
and the first composition solve stepping from it to 417.5 K stalled at 30 stages.

**The fix (D18):** `review(SizedPlant)` passes a design: the bundled preset with its steam rows at the sized input's
temperature (`delivered`). The rig scales it and sets its diameter as before, which rebuilds the sized input itself.
The scaling keeps temperatures and the steam rows keep their flows.

**Result** (the 15-minute run on `d5c7c89ec`): every report after DONE reads a COMPOSITION solve with no refusal. The
first, at t = 11 197 (12 s old), reads STEAM0 at 417.5 K and 272.6 kPa and the bottoms at 569.7 K; so does the second,
at t = 11 796. No line logs the START table itself.

## D19: the circulation pump held stopped before its motor runs

**Expected:** a circulating pump is started with its flow set, not run into an open loop at full speed.

**What the code did:** a drive starts in `ShaftUnit.Settings.DEFAULT` (running, SPEED, full speed) once its motor has
power. The rig wired the motors early in the UTILITIES step and set the pump's flow only when the basin stood at its
start level (`circulate`). Flooded since D15, the pump ran out in between (D15 above).

**The fix (D19):** `holdCirculation` sets the pump's flow target on its control and switches its drive off in
`REGULATE_FLOW` before the motors are wired, as `hold` does for the charge pump. `circulate` then lays the data cable and
switches the drive on.

**Result:** the hold queued at t = 312. The pump stood at speed 0 until its start at t = 3 248, then regulated at its
design flow. No report reads `CAVITATION`, before or after the start.

## Item 4: the world's condenser and bottoms against the sheet's

**The sheet's figure:** 25.95 MW. The world is built from that run, the sized re-run, which sized the loop
(`sizing loop condenser_MW=25.954`). 29.97 MW is the first, unsized run (typed coil drops, charge at the column at 6.11
bar). Both appear above in their own rows. The review compares the world with 25.95 MW.

**The column's inputs, sheet against world** (the sheet's streams from the review's new sizing log line; the world's
from report 18 of the 15-minute run on `74a905f8c`, t = 21 561):

| Input | Sized sheet | World |
|---|---|---|
| Steam | 5.96 kg/s at 425.02 K (417.45 K at 270.7 kPa in the column) | 5.958 kg/s at 417.5 K, 272.7 kPa |
| Crude 4 (out of the last pumparound cooler) | 432.01 K | 431.0 K |
| Heater inlet (E-101 out, crude 5) | 490.17 K | 501.7 K |
| E-101 duty | 25.4 MW (scaled from the world's 0.4365 MW/K) | 30.86 MW |
| Heater duty, absorbed | 71.95 MW, outlet 638.15 K at 1 295 kPa, 0.389 vapour by mass | 74.03 MW, coil outlet 638.2 K |
| Heat from crude 4 to the coil outlet | 97.3 MW | 104.9 MW |
| Charge at the column | the heater's stream, flashed in the column's feed stage | 637.7 K at 270.9 kPa |
| Pumparounds | duty specs | 13.09, 21.01, 13.24 MW: the same specs |
| Condenser | 25.95 MW | 33.32 MW |
| Draws: kerosene, diesel, AGO | 410.8, 489.1, 536.0 K | 426.6, 503.8, 555.7 K |
| Bottoms | 559.49 K | 569.6 K |

**Mechanism:** the steam, the charge's mass, the coil outlet's temperature and the pumparound duties match. The heat into
the charge does not: from crude 4 to the coil outlet the world adds 104.9 MW, the sheet 97.3 MW. With crude 4 1 K colder
in the world (0.44 MW), the world's charge carries about 7.1 MW more into the column at the same 638 K. The condenser
carries 7.4 MW more. The world's feed reaches the column only 0.5 K below the coil outlet. A letdown of 10 bar after the
coil would cool a flashing feed by tens of kelvin, so the world's coil outlet stands near the column's pressure (inferred:
the report reads no coil outlet pressure). The sheet's sized coils lose less than its typed drops, and its charge leaves
the heater at 12.95 bar (see Sized above). At the lower pressure more crude vaporises at 638 K, so the same temperature
holds more heat. With the pumparound duties fixed, the surplus leaves at the condenser and warms the trays: the draws run
15 to 20 K hotter and the bottoms 10 K hotter. The hotter bottoms then lift E-101's outlet to 501.7 K, and the heaters
fire less: 91.0 MW absorbed at the first report, while E-101 still stood at 481.5 K, down to 74.0 MW.

**Physically**, the world's form is the real one. A crude heater's coil outlet stands just over the flash zone's
pressure, and the crude vaporises in the coil. The sheet takes its letdown in the column's feed flash instead.

**Not this batch's:** the charge path (charge pump, pumparound coolers, desalter, E-101, heaters and the feed line) is
unchanged by WP2. WP2's saturated steam lowers the bottoms (D9: 4.7 K colder on the sample), and the condenser's duty is
the column's own. The tower holds the fill's outlet at 298.15 K with its fans at 0.84, so the loop carries the 33.3 MW.
Recorded as a follow-up: the sheet's charge pressure at the heater outlet against the world's.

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

## The 15-minute run on the final code (D18, D19)

The same command on `d5c7c89ec`, one run, 2026-12-11. All 15 tests passed. `aCrudeColumnRuns` held 30 reports, all
`steady=true` with `held_islands=0`. The log has no `SOLVE_REFUSED`, `OVERDRAWN` or `CROSSED` line. The start reached
`utilities` at t = 4 901 and DONE at 10 598, as the replay on `ff177c4e4` did. `review-control-yard` passed after it
(15 of 15).

The first solves after DONE:

| Report | t | Solve read | Refused | STEAM0 | Bottoms |
|---|---|---|---|---|---|
| 1 | 11 197 | COMPOSITION, 12 s old | no | 417.5 K, 272.6 kPa | 569.7 K |
| 2 | 11 796 | COMPOSITION, 42 s old | no | 417.5 K, 272.6 kPa | 569.7 K |
| 3 | 12 395 | COMPOSITION, 72 s old | no | 417.5 K | 569.7 K |

The first run on `ff177c4e4`, before D18, read at report 1 a START table on STEAM0 at 533.2 K, refused.

Against the replay on `ff177c4e4`, at the last report: the circulation 726.7 → 723.0 kg/s (design 723.8: the pump now
starts from rest in flow regulation), σ 5.510 → 5.560, the tower's duty 33.430 → 33.428 MW, the makeup 12.10 → 12.06
kg/s, the condenser 33.311 → 33.312 MW. The bottoms (569.7 K), the boilers and the steam valve (5.958 kg/s) are
unchanged.

| # | t | steam valve kg/s | B-101 kPa, steam/feed kg/s | B-102 kPa, steam/feed kg/s | tower MW | NPSH available m, sigma | steady, held | replay on ff177c4e4: NPSH m, sigma, word |
|---|---|---|---|---|---|---|---|---|
| 1 | 11197 | 4.633 | 1015.7, 3.376/0.000 | 1018.6, 0.932/0.000 | 29.93 | 12.17, 5.577 | true, 0 | 12.17, 5.526, - |
| 2 | 11796 | 5.533 | 1019.3, 4.083/0.000 | 1019.1, 1.293/0.000 | 30.67 | 12.17, 5.573 | true, 0 | 12.17, 5.523, - |
| 3 | 12395 | 5.821 | 1018.5, 4.083/3.759 | 1019.4, 1.688/0.000 | 31.23 | 12.17, 5.571 | true, 0 | 12.17, 5.520, - |
| 4 | 12994 | 5.912 | 1018.9, 4.083/4.075 | 1019.8, 1.815/0.000 | 31.68 | 12.17, 5.569 | true, 0 | 12.17, 5.518, - |
| 5 | 13593 | 5.942 | 1019.0, 4.083/4.082 | 1019.9, 1.855/0.000 | 32.03 | 12.16, 5.567 | true, 0 | 12.16, 5.516, - |
| 6 | 14192 | 5.953 | 1019.1, 4.083/4.082 | 1020.0, 1.868/0.000 | 32.32 | 12.16, 5.566 | true, 0 | 12.16, 5.515, - |
| 7 | 14791 | 5.956 | 1019.2, 4.083/4.082 | 1020.0, 1.872/0.000 | 32.55 | 12.16, 5.564 | true, 0 | 12.16, 5.514, - |
| 8 | 15390 | 5.957 | 1019.3, 4.083/4.082 | 1019.4, 1.874/1.653 | 32.73 | 12.16, 5.564 | true, 0 | 12.16, 5.513, - |
| 9 | 15989 | 5.958 | 1019.4, 4.083/4.082 | 1020.0, 1.874/1.870 | 32.87 | 12.16, 5.563 | true, 0 | 12.16, 5.513, - |
| 10 | 16588 | 5.958 | 1019.5, 4.083/4.082 | 1020.0, 1.875/1.876 | 32.98 | 12.16, 5.562 | true, 0 | 12.16, 5.512, - |
| 11 | 17187 | 5.958 | 1019.6, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.07 | 12.16, 5.562 | true, 0 | 12.16, 5.512, - |
| 12 | 17786 | 5.958 | 1019.7, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.15 | 12.16, 5.562 | true, 0 | 12.16, 5.511, - |
| 13 | 18385 | 5.958 | 1019.8, 4.083/4.082 | 1020.0, 1.875/1.876 | 33.20 | 12.16, 5.561 | true, 0 | 12.16, 5.511, - |
| 14 | 18984 | 5.958 | 1019.9, 4.083/4.082 | 1020.0, 1.875/1.876 | 33.25 | 12.16, 5.561 | true, 0 | 12.16, 5.511, - |
| 15 | 19583 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.29 | 12.16, 5.561 | true, 0 | 12.16, 5.511, - |
| 16 | 20182 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.875 | 33.32 | 12.16, 5.561 | true, 0 | 12.16, 5.510, - |
| 17 | 20781 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.875 | 33.34 | 12.16, 5.561 | true, 0 | 12.16, 5.510, - |
| 18 | 21380 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.36 | 12.16, 5.561 | true, 0 | 12.16, 5.510, - |
| 19 | 21979 | 5.958 | 1020.0, 4.083/4.090 | 1020.0, 1.875/1.874 | 33.38 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 20 | 22578 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.39 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 21 | 23177 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.40 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 22 | 23776 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.40 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 23 | 24375 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.41 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 24 | 24974 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.41 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 25 | 25573 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.42 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 26 | 26172 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.42 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 27 | 26771 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.875 | 33.42 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 28 | 27370 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.875 | 33.43 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 29 | 27969 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.43 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |
| 30 | 28568 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.873 | 33.43 | 12.16, 5.560 | true, 0 | 12.16, 5.510, - |

## The 15-minute runs with D15 (`ff177c4e4`)

The same command on `ff177c4e4`, two runs, 2026-12-11.
- **First run: failed.** 14 of 15 tests passed. `aCrudeColumnRuns` held 30 reports, 29 steady. Report 1 (t = 11 016)
  read `SOLVE_REFUSED`: the column's first composition solve after its START table stalled ("Stage continuation stalled
  at 30 stages after 1 Newton iterations … a point that sank below its support floor left no Armijo step"). That table
  was built on the design's 533.2 K steam, and the solve steps to the delivered 417.5 K steam. The next solve, at report
  2, converged, and reports 2 to 30 were steady. This start ran early: utilities at t = 4 819, done at 10 417.
- **Replay, once, as a held run is: passed.** 15 of 15 tests, 30 of 30 reports steady, `held_islands=0`, no `OVERDRAWN`
  and no `CROSSED`. Its start ran as the runs before D15 did: utilities at t = 4 901, done at 10 598. Its first report
  read a COMPOSITION solve.

So the refusal is the column's start, met when report 1 falls on that solve, in one run of two (follow-up). The start's
timing varies between runs on the same code. `review-control-yard` passed after the replay (15 of 15).

Against the run on `74a905f8c` (the section below), at the last report: the pump's NPSH available is 12.16 m against
8.15 m, σ 5.510 against 3.700, with no `CAVITATION`. The boilers and the steam valve read the same: 5.958 kg/s, 4.083 and
1.875 kg/s, steam equal to feed. Moved at steady: bottoms 569.6 → 569.7 K, condenser 33.324 → 33.311 MW booked,
circulation 726.2 → 726.7 kg/s, tower duty 33.443 → 33.430 MW. The cause is not isolated: the loop's new suction, or the
column's different start.

| # | t | steam valve kg/s | B-101 kPa, steam/feed kg/s | B-102 kPa, steam/feed kg/s | tower MW | NPSH available m, sigma | steady, held | before D15: NPSH m, sigma, word |
|---|---|---|---|---|---|---|---|---|
| 1 | 11197 | 4.633 | 1015.7, 3.376/0.000 | 1018.6, 0.932/0.000 | 29.91 | 12.17, 5.526 | true, 0 | 8.17, 3.713, CAVITATION |
| 2 | 11796 | 5.533 | 1019.3, 4.083/0.000 | 1019.1, 1.293/0.000 | 30.71 | 12.17, 5.523 | true, 0 | 8.17, 3.710, CAVITATION |
| 3 | 12395 | 5.821 | 1018.5, 4.083/3.759 | 1019.4, 1.688/0.000 | 31.27 | 12.17, 5.520 | true, 0 | 8.17, 3.708, CAVITATION |
| 4 | 12994 | 5.912 | 1018.9, 4.083/4.075 | 1019.8, 1.815/0.000 | 31.71 | 12.17, 5.518 | true, 0 | 8.16, 3.706, CAVITATION |
| 5 | 13593 | 5.942 | 1019.0, 4.083/4.082 | 1019.9, 1.855/0.000 | 32.06 | 12.16, 5.516 | true, 0 | 8.16, 3.705, CAVITATION |
| 6 | 14192 | 5.953 | 1019.1, 4.083/4.082 | 1020.0, 1.868/0.000 | 32.34 | 12.16, 5.515 | true, 0 | 8.16, 3.704, CAVITATION |
| 7 | 14791 | 5.956 | 1019.2, 4.083/4.082 | 1020.0, 1.872/0.000 | 32.56 | 12.16, 5.514 | true, 0 | 8.16, 3.703, CAVITATION |
| 8 | 15390 | 5.957 | 1019.3, 4.083/4.082 | 1019.4, 1.874/1.653 | 32.74 | 12.16, 5.513 | true, 0 | 8.16, 3.702, CAVITATION |
| 9 | 15989 | 5.958 | 1019.4, 4.083/4.082 | 1020.0, 1.874/1.870 | 32.88 | 12.16, 5.513 | true, 0 | 8.16, 3.702, CAVITATION |
| 10 | 16588 | 5.958 | 1019.5, 4.083/4.082 | 1020.0, 1.875/1.876 | 33.00 | 12.16, 5.512 | true, 0 | 8.16, 3.702, CAVITATION |
| 11 | 17187 | 5.958 | 1019.6, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.08 | 12.16, 5.512 | true, 0 | 8.16, 3.701, CAVITATION |
| 12 | 17786 | 5.958 | 1019.7, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.15 | 12.16, 5.511 | true, 0 | 8.16, 3.701, CAVITATION |
| 13 | 18385 | 5.958 | 1019.8, 4.083/4.082 | 1020.0, 1.875/1.876 | 33.21 | 12.16, 5.511 | true, 0 | 8.16, 3.701, CAVITATION |
| 14 | 18984 | 5.958 | 1019.9, 4.083/4.082 | 1020.0, 1.875/1.876 | 33.26 | 12.16, 5.511 | true, 0 | 8.16, 3.701, CAVITATION |
| 15 | 19583 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.29 | 12.16, 5.511 | true, 0 | 8.16, 3.700, CAVITATION |
| 16 | 20182 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.875 | 33.32 | 12.16, 5.510 | true, 0 | 8.16, 3.700, CAVITATION |
| 17 | 20781 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.875 | 33.34 | 12.16, 5.510 | true, 0 | 8.16, 3.700, CAVITATION |
| 18 | 21380 | 5.958 | 1020.0, 4.083/4.082 | 1020.0, 1.875/1.874 | 33.36 | 12.16, 5.510 | true, 0 | 8.16, 3.700, CAVITATION |
| 19 | 21979 | 5.958 | 1020.0, 4.083/4.090 | 1020.0, 1.875/1.874 | 33.38 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 20 | 22578 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.39 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 21 | 23177 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.40 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 22 | 23776 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.41 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 23 | 24375 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.41 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 24 | 24974 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.876 | 33.42 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 25 | 25573 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.42 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 26 | 26172 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.42 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 27 | 26771 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.875 | 33.42 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 28 | 27370 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.875 | 33.43 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 29 | 27969 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.874 | 33.43 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |
| 30 | 28568 | 5.958 | 1020.0, 4.083/4.083 | 1020.0, 1.875/1.873 | 33.43 | 12.16, 5.510 | true, 0 | 8.15, 3.700, CAVITATION |

## The 15-minute run on D14 to D17 (`74a905f8c`)

The same command on `74a905f8c`, one run, 2026-12-11. All 15 tests passed, and `review-control-yard` passed after it
(15 of 15). `aCrudeColumnRuns` held 30 reports after DONE. Every report was `steady=true` with `held_islands=0`, and the
column was on a solved table at every report. The start reached `utilities` at t = 4 901 and `drive` at t = 4 902; the
first report came at t = 11 378 (11 777 in the last run). The log has no `OVERDRAWN` and no `CROSSED` line, at the stop
or anywhere else.

Against the last run (on `27164dec6`, the section below):
- The steam valve reads the flow it passes, 5.958 kg/s from report 9 on. The last run read 3.969 to 3.972 kg/s: D14's low
  block.
- B-102 holds its set: 1 019.7 to 1 020.0 kPa from report 5 on. The last run held it 1 % under, at 1 006.5 to 1 009.7 kPa.
- Each drum's sampled steam equals its feed: B-101's from report 4, B-102's from report 9 (its level loop opens its feed
  at report 8). The last run sampled B-102 at 3.861 kg/s of steam and no feed at every report.
- Unchanged at steady: the column's steam (1 190.55 kmol/h), the bottoms (569.6 K), the pumparounds and the fill's
  outlet (298.15 K) to the last digit; the condenser (33.324 against 33.329 MW booked), the circulation (726.2 kg/s) and
  the tower's duty (33.44 against 33.45 MW) within 0.01 MW. The circulation pump reads σ = 3.70 to 3.71 (D15).

| # | t | steam valve kg/s | B-101 kPa, steam/feed kg/s, MW | B-102 kPa, steam/feed kg/s, MW | tower MW | steady, held | last run: valve | last run: B-102 kPa, steam/feed, MW | last run: tower MW |
|---|---|---|---|---|---|---|---|---|---|
| 1 | 11378 | 5.150 | 1015.7, 3.940/0.000, 8.24 | 1018.3, 1.124/0.000, 2.29 | 30.12 | true, 0 | 3.969 | 1008.0, 3.861/0.000, 3.72 | 30.61 |
| 2 | 11977 | 5.691 | 1019.9, 4.083/0.000, 8.19 | 1019.0, 1.554/0.000, 3.14 | 30.82 | true, 0 | 3.970 | 1007.4, 3.861/0.000, 0.00 | 31.19 |
| 3 | 12576 | 5.870 | 1018.9, 4.083/3.956, 9.44 | 1019.6, 1.769/0.000, 3.56 | 31.35 | true, 0 | 3.971 | 1006.7, 3.861/0.000, 0.00 | 31.65 |
| 4 | 13175 | 5.929 | 1019.1, 4.083/4.082, 9.44 | 1019.9, 1.840/0.000, 3.68 | 31.78 | true, 0 | 3.971 | 1006.5, 3.861/0.000, 0.48 | 32.02 |
| 5 | 13774 | 5.948 | 1019.2, 4.083/4.082, 9.44 | 1020.0, 1.863/0.000, 3.73 | 32.12 | true, 0 | 3.971 | 1009.0, 3.861/0.000, 1.57 | 32.31 |
| 6 | 14373 | 5.955 | 1019.3, 4.083/4.082, 9.44 | 1020.0, 1.871/0.000, 3.74 | 32.39 | true, 0 | 3.971 | 1009.6, 3.861/0.000, 1.74 | 32.54 |
| 7 | 14972 | 5.957 | 1019.4, 4.083/4.082, 9.44 | 1020.0, 1.873/0.000, 3.74 | 32.61 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.78 | 32.73 |
| 8 | 15571 | 5.957 | 1019.5, 4.083/4.082, 9.44 | 1019.7, 1.874/1.798, 4.34 | 32.78 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 32.88 |
| 9 | 16170 | 5.958 | 1019.6, 4.083/4.082, 9.44 | 1020.0, 1.875/1.873, 4.34 | 32.91 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 32.99 |
| 10 | 16769 | 5.958 | 1019.7, 4.083/4.082, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.02 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.09 |
| 11 | 17368 | 5.958 | 1019.8, 4.083/4.082, 9.44 | 1020.0, 1.875/1.875, 4.33 | 33.11 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.16 |
| 12 | 17967 | 5.958 | 1019.9, 4.083/4.082, 9.44 | 1020.0, 1.875/1.873, 4.33 | 33.18 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.22 |
| 13 | 18566 | 5.958 | 1020.0, 4.083/4.082, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.23 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.27 |
| 14 | 19165 | 5.958 | 1020.0, 4.083/4.082, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.27 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.30 |
| 15 | 19764 | 5.958 | 1020.0, 4.083/4.082, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.31 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.33 |
| 16 | 20363 | 5.958 | 1020.0, 4.083/4.082, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.34 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.36 |
| 17 | 20962 | 5.958 | 1020.0, 4.083/4.083, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.36 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.38 |
| 18 | 21561 | 5.958 | 1020.0, 4.083/4.083, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.38 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.39 |
| 19 | 22160 | 5.958 | 1020.0, 4.083/4.083, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.39 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.41 |
| 20 | 22759 | 5.958 | 1020.0, 4.083/4.083, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.40 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.41 |
| 21 | 23358 | 5.958 | 1020.0, 4.083/4.083, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.41 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.42 |
| 22 | 23957 | 5.958 | 1020.0, 4.083/4.081, 9.44 | 1020.0, 1.875/1.875, 4.33 | 33.42 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.43 |
| 23 | 24556 | 5.958 | 1020.0, 4.083/4.085, 9.44 | 1020.0, 1.875/1.873, 4.33 | 33.42 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.43 |
| 24 | 25155 | 5.958 | 1020.0, 4.083/4.085, 9.44 | 1020.0, 1.875/1.875, 4.33 | 33.43 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.44 |
| 25 | 25754 | 5.958 | 1020.0, 4.083/4.081, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.43 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.44 |
| 26 | 26353 | 5.958 | 1020.0, 4.083/4.080, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.44 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.44 |
| 27 | 26952 | 5.958 | 1020.0, 4.083/4.085, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.44 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.44 |
| 28 | 27551 | 5.958 | 1020.0, 4.083/4.085, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.44 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.45 |
| 29 | 28150 | 5.958 | 1020.0, 4.083/4.080, 9.44 | 1020.0, 1.875/1.876, 4.33 | 33.44 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.45 |
| 30 | 28749 | 5.958 | 1020.0, 4.083/4.082, 9.44 | 1020.0, 1.875/1.874, 4.33 | 33.44 | true, 0 | 3.972 | 1009.7, 3.861/0.000, 1.79 | 33.45 |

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
- Condenser 33.3 MW booked; pumparounds 13.09, 21.01 and 13.24 MW; heaters 37.6 and 36.4 MW absorbed (convection and
  radiant; 42.7 and 41.3 MW fired) at report 17.

### Findings

The run on `27164dec6` found these. Each was diagnosed after the run, and the fixes are D14 to D17 above.
- **The boilers' sampled cycles did not balance.** At the sampled phase B-101 read 3.712 kg/s of steam against 3.194 of
  feed, and B-102 3.861 against 0 at a 1.8 MW firing. The header alternated between cycles: D14.
- **The column's steam valve read 3.972 kg/s**, 2/3 of the 5.958 kg/s it passes on average. The report sampled D14's low
  block: D14.
- **The world's condenser books 33.3 MW against the sized sheet's 25.95 MW, and its bottoms leave at 569.6 K against
  559.49 K.** The world's charge carries more heat into the column, and the charge path is not this batch's: item 4.
- **`desalter status=OVERDRAWN … nozzle=BRINE`**, 15 lines at the server's stop: the save replayed the port island past a
  cycle that had not run: D17.
- **The circulation pump reads `CAVITATION`**, at σ = 3.71 under the inception threshold 4, not from dissolved air: D15.
- **B-102 sat 1 % under its set**, at 1 006.5 to 1 009.7 kPa, within the hold's 5 % bound. The two drums shared the 5.96
  kg/s as 3.58 and 2.38 kg/s. After D14, B-101 regulates at its rating and B-102 takes the rest.

## Probes and run options

- **`-PreviewHold=<ticks>`** (`ReviewBatch.HOLD`, `icheme.review.hold`, `build.gradle`'s `reviewWorldServer`) and
  **`Rig.held`**: stay. They are the batch's acceptance run and a tool for later batches; unset, the gate runs as before.
- **`PlantBuilder.why`**: stays. It is the blocked-line error's text.
- **Scratch probes**, never committed, in `tmp/wp2-utilities/probe/`: `BoilerPortProbe` (a shell boiler's nozzle fronts by
  size), `FrontProbe` (every designed shape's nozzle fronts, now `everyNozzleFacesACellOutsideItsUnit`), `TableProbe` and
  `FuelLines` (the layout table's lines before and after D12), and the earlier `KettleProbe`, `SampleProbe` and
  `RowProbe` (D9 and D11). Nothing under `src/` holds a probe.
- **The cycle probes of D14** (`PROBE_CYCLE`, `PROBE_BOOK`, `PROBE_PLAN`, `PROBE_VALVE`, `PROBE_INLET` and others in
  `BoilerOperation`, `BoilerCut` and `ColumnOperation`) and the `PROBE_K` prints of D17 in `KettleSteamTest`: temporary,
  never committed. The D14 set is kept as `tmp/wp2-utilities/probe/cycle-probes.patch`.
- **Kept in the review's log:** the circulation pump's `npsh_available_m`, `npsh3_m` and `sigma` (D15), and the sizing
  sheet's column streams and condenser duty (`review_operation sizing column`, item 4).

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

## The final lane

`bash tools/merge-lane/lane.sh head`, once, at `bab935ae2` (the merge-prep tip: 0.43.0 and the translation commit), on
2026-12-11. Main stood at `f6b305ab7`. No other Gradle run and no dev client was running. It passed.

- Before it, `select --since fe263932e` (581 picks, no `FULL`): `test` 419 classes, `holdGates` 11, `equipmentGates`
  18. 2 721 tests, 0 failures. `LanguageFilesTest`, `SimulatorColumnsTest`, `GuideFileTest`, `GuideCoverageTest` and
  `UnitTextTest` were picked and passed, `everyDoorFitsAtEveryWidthInChinese` with them.
- `test`: `test` 423 of 810 classes, `holdGates` 12 of 12, `equipmentGates` 36 of 48, `columnGates` none. 3 355 tests,
  0 failures, 0 errors; 254 tests left out (`left-out.txt`). The 33 junction lines are those of the last lane on main's
  line apart from ms and allocated bytes.
- `regression`: chain-100 exact, every deviation 0.
- `gametest`: all 190 required tests passed.
- `campaign`: cold 18 seeds, 16 clean (226 and 514 hold); bundled 14 of 14 clean; coking 36 seeds, 30 clean (6, 246,
  279, 431, 621 and 908 hold). Every seed line equals that of the last lane on main's line apart from ms: the same
  seeds hold at the same ticks (`.claude/worktrees/funny-hypatia-51a9b2/tmp/merge-lane/head`, the reports of
  `f6b305ab7`'s line). None is new.

**`everyNozzleFacesACellOutsideItsUnit` against the ceiling** (JUnit times of the lane's results; the lane is not timed):

- It took 46.6 s in the lane (18.3 s in the 4-worker run before it). Its task, `equipmentGates`, ran beside `test` and
  ended 217 s into the step's span; `test` ended at 576 s. It ran in the first 70 s.
- The lane's test step spans 576 s of JUnit time (2 512 s of test time). The last lane on main's line spanned 485 s
  (2 368 s). The GameTests and the campaign come on top. The lane was past 8 minutes before this batch, and this test
  does not decide it. A second lane would be needed to show what removing it saves.
- It stays in the lane. It is the lane's only run of the nozzle pipe-cell check for every kind: the same check in
  `ProcessUnitTest.everyNozzleLeavesAFreeBlockForItsPipe` is on `left-out.txt` and fails since 2026-11-23. The rule moves
  "the costliest that never failed in the archived lanes first", not a batch's new guard.
- The batch's new methods that cost most in the lane: this one, and `CrudeUnitSampleTest$ColumnSizingSampleTest.
  steamUnderTheKettlesBoilingKeepsItsTypedFlow` (32.1 s). The other methods that ran only in this lane exist on main and
  ran here because the selection differs. Grown most against main's lane: `ProcessUnitTest.
  everyShaftMachinesFirstShaftEndIsAShellCell` 136.4 → 157.4 s and `aNewDiameterMovesTheProcessOnlyThroughTheColumn`
  63.1 → 83.4 s.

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
- After D14, D16 and the first D17 form (`4c9462035`): `select --since 5800dc124`, 816 picks, no `FULL`. `test`: 577
  classes, 3 809 tests, 5 failures: the Chinese width test, and the four save-and-load tests of D17's first form.
  `holdGates`: 14 classes, 96 tests, 0 failures. `equipmentGates`: 1 class, 31 tests, 0 failures.
- On the final code (`74a905f8c`): the six classes D17 touches, run whole (`BoilerCutTest`, `BoilerOperationTest`,
  `DesalterCutTest`, `KettleSteamTest`, `DesalterOperationTest`, `ReplayThroughTest`): 51 tests, 0 failures. Then
  `select --since 4c9462035`, 491 picks, no `FULL`, less LanguageFilesTest (left for the translation commit) and those six: `test` 322 classes, 2 122 tests, 1 failure (the Chinese
  width test); `holdGates` 8 classes, 73 tests, 0 failures; `equipmentGates` 1 class, 31 tests, 0 failures.
- After D18 and D19 (`d5c7c89ec`): `select --since 1c288c1c7`, 10 picks, no `FULL`: 10 classes, 28 tests, 0 failures.
  The 15-minute run once (passed) and `review-control-yard` once (15 of 15): the section on the final code.
- After D15 (`ff177c4e4`): `select --since 0b9436432`, 11 picks, no `FULL`: 11 classes, 29 tests, 0 failures. The
  15-minute run twice (the first failed on report 1, the replay passed) and `review-control-yard` once (15 of 15): the
  section on D15.
- `select` reports the GameTest and campaign steps due (`BoilerCut` changed), and the solver regression due after D14
  (`ControlConstraints` changed): the final lane's, not run here.
- No reference moved: D14 to D17 needed no re-pin in the picked tests. The 15-minute run's steady readings outside the
  boilers and the steam valve are within 0.01 MW of the last run.
- `review-operation` with the hold and `review-control-yard` on `74a905f8c`: one run each, both 15 of 15 passed (the
  section on the final code).

## Follow-ups

- `steam-generation.md`: remove the stale trap on steam lines on `icheme:refinery`.
- The plan's package id: `icheme:refinery`, not `icheme:tjl20_methane`.
- In-game look of the boilers, the tower and the loop: not seen in a client.
- The sheet's charge pressure at the heater outlet against the world's (item 4). The sized sheet's coil outlet stands at
  12.95 bar and flashes in the column's feed stage. The world's stands near the column's pressure and vaporises in the
  coil, so the column gets about 7 MW more, the condenser 33.3 MW and not 25.95 MW. Either the sheet takes the letdown
  before the column, as a real heater does, or the world's sizing reads the sheet as it is. That is a sizing-sheet
  question for its own batch.
- The sheet's NPSH margin (HI, 1 m) and the world's `CAVITATION` word (Gülich's inception at σ = 4) disagree (D15).
- `IslandCoordinator.presentation`'s preview target does not read `Ports.replayThrough`: a view of a certified port
  island may show it past its unit's pending cycle. A preview books nothing, so no account moves (read, not run).
- `select` reports the hold-fuzz campaign due (`PhysicalFluidTopology` changed): the final lane's.
- The final lane's size: its test step alone spans 576 s of JUnit time, and the last lane on main's line spanned 485 s.
  The lane is past its 8-minute ceiling on main's line too. Meeting it is a sizing task of its own over the costliest
  tests that never failed. `everyNozzleFacesACellOutsideItsUnit` stays in the lane ("The final lane").
- The two left-out `ProcessUnitTest` methods that fail on code unchanged since main: STIRRED_REACTOR 3.2 m's and
  GRATE_BOILER 6.5 to 10.5 m's necks, and a 1 400 kW MOTOR's frame.
- `select` reports the regression, GameTest and campaign steps due (`ControlConstraints`, `BoilerCut` changed): the final
  lane's.
