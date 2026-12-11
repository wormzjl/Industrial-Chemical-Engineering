# Boiler one pressure: plan

Branch `claude/boiler-one-pressure` from `main` at `58c15db6c` (0.43.1). Owner's ask (2026-12-11): a boiler has one
pressure; its steam valve controls it. "do it" on the proposal: drop the delivery setting, the steam and blowdown leave at the
drum's pressure, a lower header is a valve in the line.

## Physics

A real drum has one pressure. Its steam leaves through the outlet nozzle and the main stop valve at the drum's pressure less
a small loss (0.1 to 0.3 bar). The firing holds the drum at its set; the valves downstream meter the flow. A lower header
pressure comes from a reducing valve in the line.

The code had two set points: the drum set (the firing's target) and a delivery pressure, at which the STEAM and BLOWDOWN
port generators stand (`BoilerCut.pressure`) and which is a fired drum's release floor (`BoilerOperation`). The test world's
drums stood at 10.2 bar and fed a 5 bar header with no valve taking the 5.2 bar.

## The form (S1): one set, the outlet derived

- `BoilerLaws.OUTLET_LOSS` = 0.2 bar (the old `SET_GAP`, now the outlet's loss), `BoilerLaws.outlet(set)` = set − 0.2 bar.
- The STEAM and BLOWDOWN generators stand at `outlet(stored set)`, compiled as now (a set edit is a registration revision).
- A fired drum's release floor is `outlet(set in force)`; a kettle's stays its set in force. The blowdown draws while the drum
  stands at or above `outlet(set in force)`.
- `FluidDeviceSpec.Boiler` loses `delivery`; `outlet()` gives the derived pressure. The set lies from `MIN_RELIEF + 0.2 bar`
  to `EquipmentShape.MAX_OPERATING_PRESSURE`. A controller's set in force (`BOILER_PRESSURE`) lies from that least set to the
  stored set; the ports stay at the stored set's outlet while a controller holds it lower, as the desalter's ports stay at its
  stored set (`DesalterCut.boundaries`).
- Facts schema 37 keeps its layout: the boiler's old delivery slot is written as `outlet()` and read and not used. No schema
  number moves (a move is the owner's word).
- The sheet: `SteamDrum` loses `delivery`; a fired drum's steam is saturated at `outlet(set)`, a kettle's at `h_g(set)`
  throttled to it, the blowdown at `h_f(set)` there; paths start at the outlet. The doors lose Delivery pressure.
- The test world: the boilers' drum set becomes `SUPPLY + OUTLET_LOSS` = 5.2 bar, so the header stays at 5 bar and the
  steam to the column is unchanged (saturated at 5 bar); the feed's `P_high` falls from 11.22 to 5.72 bar.

## Numbers

- **Firing with the kettle's floor (floor = set) cannot follow a load step.** `BoilerLaws.firing`: `q = out − in + (U* − U)/τ`,
  `τ = 2C` = 10 s. A release down to the set leaves `U ≥ U*`, so `q ≤ out − in`: the firing only replaces what left. A band
  under the set is needed: the drum's sag under its set is the firing's only demand signal.
- **The 0.2 bar band is enough.** A test-world boiler: 2.98 kg/s, about 9 MW rated; shell about 70 m³ at 130 kW/m³, about
  27 t of water. At 5 bar `dT_sat/dP` ≈ 7 K/bar, so 0.2 bar holds 27 t × 4.3 kJ/(kg K) × 1.4 K ≈ 160 MJ: the correction term
  reaches 16 MW in one cycle, over the rating, so a step takes the firing to its cap at the next cycle (estimate, to be read on
  the world's run).
- **The buffer shrinks.** The old 10.2 to 5 bar band held about 3.3 GJ (about 1.5 t of steam); the new one about 75 kg. A load
  step is carried by the firing's ramp, not by the drum's flash.

## Ruled out

- **Floor at the set for a fired drum:** no load following (above).
- **A facts schema move:** the slot is kept; the owner's word would be needed.
- **The moving port (S2), for now:** the STEAM and BLOWDOWN generators restated each slice at the drum's pressure (a pressure
  on `PortPlan`, the solver's restate at `PassiveStepSolver` ~2210, a deadbanded wake like the mass wake in `BoilerCut.woken`, the
  read saved with the island, an idle port's pressure). It would let the drum sag on overload with the source following it, and
  keep a controller-lowered drum consistent with its port. Decided after S1's numbers.
- **A let-down valve in the test world:** the drum set at the header's pressure is the real small-plant form and moves nothing
  downstream.

## Packages

- **W (world):** `BoilerLaws` (done in the main thread), `BoilerCut`, `BoilerOperation`, `FluidDeviceSpec`, `FluidFacts`,
  `KettleHeat`, `ShellBoilers`, `BoilerView`, `FluidView`, `FluidNetwork.BoilerSets`, `FluidDeviceScreen`, `BoilerColumn`,
  `BuiltInInputs`, `ControlLaw` (comment), en_us lines, their tests.
- **S (sheet and test world):** `SteamDrum`, `ShellBoilerUnit`, `ExchangerUnit` (doc), `SheetSizing`, `SteamGeneratorSizing`,
  `PressurePath` (doc), `UnitDoors`, `SheetEditor`, `CrudeUnitPlant`, `ColumnTestWorld`, `crude_unit.json` (rewritten by
  `recordCrudeUnitSample -Pwrite`), en_us lines, their tests.

## Verification (S1)

On `96349eedb`, in this batch's verification session (branch `claude/agitated-gagarin-d90357`, pin commit `8d31a46e7`):

- **Tests:** `affected.mjs select --since 58c15db6c`: `test` 672 of 810, `holdGates` 10 of 12, `equipmentGates` 34 of 48, no
  `FULL`; `LanguageFilesTest` and `UnitTextTest` left out for the translation commit. One failure, a moved pin:
  `CrudeUnitSampleTest$LineSizingSampleTest.theSheetsLinesEqualTheProbes`, both boilers' blowdown lines yellow on
  `TWO_PHASE_SPEED` (green before) at 0.074 bar/100 m (0.718 before): the drums at 5.2 bar blow down to 5.0 bar and hardly
  flash (from 10.2 bar to 5 bar before), so the 0.025 m line runs under 3 m/s. The class passes after the update.
- **GameTests:** `shell-boiler`, `shell-boiler-ports`, `kettle-steam`, `cooling-tower`, `column-read`, `column-operation`,
  `column-dcs`, `column-dcs-unloaded`, `tutorial-unit`: 9 of 9; `review-control-yard`: 15 of 15.
- **The 15-minute hold:** the first run held 27 of 30 reports: reports 1 to 3, at the hold's start, saw the column refuse a
  composition re-solve (`INFEASIBLE_SPECIFICATION`: the pumparound cooling of 40.38 MW over the 30.17 MW the feed, reboiler and
  steam made available) and recover by report 4. At its first report both boilers had released and fired nothing over their
  last cycle and the column's steam stood at 425.0 K (417.5 K after). The replay, alone, held 30 of 30 with no refusal; at its
  first report the boilers were taking the load (3.08 and 0.92 kg/s) and the steam stood at 417.5 K.
- **The boilers over the replay's 30 reports:** drum 1 from 516.4 to 519.9 kPa, drum 2 from 519.1 to 520.0 kPa (the band 500
  to 520 kPa); no boiler alarm (`BOIL_DRY` and `LEVEL_LOW` only in the empty drums' fill, before the start, as before);
  `P_high` 572 kPa. Report 30: boiler 1 at its rating, 9 442 kW, 4.083 kg/s; boiler 2 at 4 334 kW, 1.875 kg/s; together 5.96 kg/s,
  the column's steam (1 190.55 kmol/h at 417.5 K and 271.3 kPa), as before.
- **The column, report 30, unchanged:** H-101 74.12 MW (13.64 + 24.05, 13.19 + 23.23); FEED0 638.0 K at 269.7 kPa; condenser
  33.53 MW booked; bottoms 569.6 K; draws 426.9, 504.0 and 556.1 K; circulation 810.6 kg/s.

**S2 not needed now.** The drums stay inside the 0.2 bar band at full load (boiler 1 at its rating sits 0.1 to 0.4 bar under
its set) and the firing follows the load within one report. The moving port would change what a drum shows on overload and a
controller-lowered drum's port; neither arises in the plant. Open: the hold's start once caught the boilers idle (above).
