# WP1 review: no cap on a fill

Plan: [TEST_WORLD_UTILITIES_PLAN.md](TEST_WORLD_UTILITIES_PLAN.md), section 2. Built on the branch
`claude/optimistic-swartz-5ac677`, from main 0.42.2 (`f6b305ab7`) with the plan merged. Labels: [measured] printed by a
test of this branch; [code] read in the code.

## Expected physics

- A drum or a basin fills as fast as its supply pushes water through its line. A real fill is limited by the pump or the
  main and by the line, not by a share of the rating.
- The level laws close the gap themselves: the boiler's over two cycles (`InventoryControl.target`, horizon `2C`), the
  tower's over one.
- Each fill port is a void whose boundary valve the port plan regulates to its target (`PortPlan`). A target above what
  the line carries must leave the valve fully open, with the flow short, and no hold.
- An overfilled drum is not a hold. The level law asks 0, and the steam and the blowdown take it down.
- Water a unit has taken from its line but not yet delivered still arrives. A level law that does not count it asks for
  the same deficit again.

## Step 1: the port under a target far above its line

`BoilerCutTest.aFillPortAskedFarMoreThanItsLineCarriesOpensFully` [measured]:

- Setup: a bare void port at 11.22 bar (a drum's `P_high`) on a 0.05 m line from 20 bar water at 105 °C. One world asks
  1000 kg/s and a second world asks 2000 kg/s.
- Result, the same at both targets:
  - the valve stands `VALVE_OPEN`;
  - the line carries 129.01 kg/s;
  - the island certifies `STEADY` and does not hold;
  - every interval's bookings, the line's `MINT` with them, close on the line's inventory: water and energy errors 0.
- The target is a bound, not an exact solve, so the rest of the package went ahead.

## What changed

| Where | Before | After |
|---|---|---|
| `BoilerLaws.feed` | `min(FEED_BOUND × S_cap, decision × ρ)`, `FEED_BOUND` 2 | `max(0, decision × ρ)`, 0 if not finite; `FEED_BOUND` removed |
| `TowerLaws.makeup` | `min(MAKEUP_SHARE × referenceWater, decision × ρ)`, 0.04 | `BoilerLaws.feed`; `MAKEUP_SHARE` and `mostMakeup` removed |
| `TowerLaws.steadyMakeup` (new) | | `referenceDuty / LATENT + mostBlowdown`: the fill's evaporation at its reference duty, all latent (2441.7 kJ/kg at 25 °C), plus the most blowdown. Two 8 m cells: 9.50 kg/s; three 12 m cells: 32.1 kg/s |
| Boiler `LEVEL_LOW` (`BoilerOperation`) | below `levelLow`, halfway between the level's and the low-low's volumes, with the feed booked under 0.9 of its plan | a plain level alarm (the owner's D2 and D10): below `levelLow`, now the larger of `LEVEL_LOW_SHARE` (0.9) of the level's volume and the halfway point to the low-low, whatever flows in. On every shell boiler and steam kettle the halfway point is the larger, so the volume is the 0.42.1 one |
| Tower `LEVEL_LOW` (`TowerControls`) | below 0.9 of the level with the makeup at its most | a plain level alarm (D2): below `TowerLaws.levelLow`, 0.9 of the level, whatever flows in. A tower without a makeup line raises none, as before |
| GIVE's bound (`TowerCut`) | `HELD_CYCLES` cycles of the most makeup | `HELD_CYCLES` cycles of `max(plan in force, steadyMakeup)`, the owner's D3 as planned. OUT keeps the most blowdown |
| Tower level law (`TowerControls`) | the basin's liquid volume | the basin's liquid volume plus the water in transit in GIVE, added to both samples. The outflow estimate is unchanged; only the error term sees GIVE |

The blowdown bounds (`BLOWDOWN_BOUND`, `BLOWDOWN_SHARE`) stay: those are draws, not fills.

### Choices made in the build, for the main thread to veto

- **The boiler's `LEVEL_LOW` volume (D2, then D10).** D2 set 0.9 of the level's volume for both units. On a steam
  kettle (`HeatSides.kettleDrum`) from a 1.25 m bundle up, 0.9 of the level stands under the low-low, so `LEVEL_LOW`
  could never come before `BOIL_DRY` there. The owner chose option B (D10, 2026-12-10): a drum's level-low volume is
  the larger of 0.9 of the level's and the halfway point between the level's and the low-low's (the 0.42.1 threshold),
  still with no inflow condition. The tower keeps 0.9 of its level.

  On every shell boiler and steam kettle of `UnitDesign`, at its least and most length, the halfway point is the
  larger, so `LEVEL_LOW` stands half the band over the low-low, as in 0.42.1 [measured, the compiled `BoilerLaws`,
  `tmp/fill-uncapped/calc/levels-d10.jsh`]. 0.9 of the level governs only a drum without internals, where the halfway
  point is 0.75 of the level. At the least length:

  | Drum | Level | Low-low | 0.9 × level | Halfway, the level-low | Over the low-low |
  |---|---|---|---|---|---|
  | Shell boiler 1.2 × 3 m | 1.723 m³ | 1.456 m³ | 1.551 m³ | 1.590 m³ | 0.134 m³ |
  | Shell boiler 2.0 × 4 m | 5.873 m³ | 5.239 m³ | 5.285 m³ | 5.556 m³ | 0.317 m³ |
  | Shell boiler 3.2 × 6 m | 22.551 m³ | 20.119 m³ | 20.296 m³ | 21.335 m³ | 1.216 m³ |
  | Shell boiler 3.8 × 7 m | 37.100 m³ | 33.099 m³ | 33.390 m³ | 35.100 m³ | 2.000 m³ |
  | Kettle, 0.50 m bundle × 2 m | 0.730 m³ | 0.593 m³ | 0.657 m³ | 0.661 m³ | 0.068 m³ |
  | Kettle, 1.00 m bundle × 3 m | 3.763 m³ | 3.302 m³ | 3.387 m³ | 3.533 m³ | 0.231 m³ |
  | Kettle, 1.25 m bundle × 4 m | 8.421 m³ | 7.605 m³ | 7.579 m³ (under) | 8.013 m³ | 0.408 m³ |
  | Kettle, 2.00 m bundle × 6 m | 33.050 m³ | 29.848 m³ | 29.745 m³ (under) | 31.449 m³ | 1.601 m³ |

  On the test world's 3.2 × 8 m drum the level-low is 28.446 m³ and stands 1.621 m³ over the low-low; under D2 alone it
  stood 0.24 m³ over.
- **The tower's `LEVEL_LOW` stays with the makeup line.** As before WP1, a tower without a makeup line holds the
  player's level and raises none. D2 did not name this case.
- **The steady makeup.** The plan did not define it. `steadyMakeup` depends on the tower alone, so it still applies
  while the basin's island is held. It is an upper estimate: 9.50 kg/s against the model's 6.07 kg/s on 10 MW.
- **GIVE counts in the tower's level law.** This was not in the plan. Step 6 below shows why it is needed.

## Step 6: overshoot

All runs are at the game's time factor of 4 (a 20 s cycle). The rigs use one-block lines, which run at 69 to 89 m/s, so
these fill rates are upper bounds for a real world's longer lines.

### Tower: 0.2 m makeup line from 4 bar intake water at 298.15 K, no heat load

`CoolingTowerRuntimeTest.anEmptyBasinFillsThroughItsMakeupAtItsLinesRate` [measured]. The first runs used the plan's
432 m³ basin (three 12 m cells). WP2 then settled on six 8 m cells, a 384 m³ basin, and the test now runs that.

| | 432 m³, the uncapped makeup alone | 432 m³, GIVE counted | 384 m³, GIVE counted (the test now) |
|---|---|---|---|
| Highest liquid | 784.26 m³: +81.5 % of the level, +815 mm, with the spill at +1000 mm (`OpenVessel.FREEBOARD`) | 432.02 m³: +0.005 % | 384.02 m³: +0.004 %, under 0.1 mm |
| Spilled | 0 kg | 0 kg | 0 kg |
| `LEVEL_LOW` during the fill | raised while GIVE drained (the rule then: "not rising") | none ("not rising") | D2, the plain alarm: 28 of the 31 fill cycles, exactly where the basin stood under 0.9 of its level; none after |
| Basin at its level | | 3537 ticks: 707 s of process time | 3137 ticks: 627 s of process time, 157 s of play |
| Makeup void | 2797.97 kg/s, `VALVE_OPEN` | the same, for 5 cycles | the same, for 5 cycles, then one cycle at 2383 kg/s, regulated |
| Inner give run | 662.5 kg/s, `VALVE_OPEN` | 662.5 kg/s | 669.9 kg/s, `VALVE_OPEN` |

The makeup's water and energy close on the unit's accounts: 383.49 t taken, 383.49 t given, 0 kg held, energy residual
1.8e-4 J on 9.4e11 J.

On the way, GIVE's bound stops the makeup once the plan in force falls under half of what GIVE holds. The makeup
resumes when GIVE has drained under the bound's floor, as expected. No time is lost, because the basin fills at the
give run's rate meanwhile. The hold raises no alarm of its own; `LEVEL_LOW` stands until 0.9 of the level, as D2 asks.

**The mechanism.**

- The makeup's void takes the line's water into MAKEUP. At the next cycle MAKEUP moves into GIVE, and GIVE's generator
  gives it into the basin over the following cycle.
- The level law did not see that water, so it asked for the whole deficit again at every cycle.
- The void took 2797.97 kg/s with its valve `VALVE_OPEN`, but the inner give run carried only 662.5 kg/s, also
  `VALVE_OPEN`. The surplus, 2135 kg/s, piled up in GIVE.
- GIVE's bound then stopped the makeup, and GIVE drained into a full basin.
- GIVE may hold `HELD_CYCLES × C × plan`, about twice the first deficit, so a faster line would pass the spill. That meets
  the plan's condition for adding a rule.

**The fix.** The level law counts GIVE, at the tick, in its inventory. This is not a new rule and it adds no constant.

- The void now stops once the basin and GIVE together hold the level. The basin then fills from GIVE.
- At a steady load the basin stands one cycle of makeup under its level: about 0.12 m³ of 128 m³ at a factor of 4
  (0.1 %), and 1.7 % at a factor of 72.
- `TowerControlsTest.waterInTransitCountsSoAFillDoesNotOvershoot` models it without the solver: a 2000 kg/s line and a
  400 kg/s give run, peak −0.014 % of the level [measured].

### Boiler: 0.1 m feed line at 15 bar, delivery 5 bar, set 10.2 bar, steam valve shut until ten cycles at 5 bar

`BoilerOperationTest.anUncappedFillStaysUnderTheFloodAndPHigh` [measured]. The plan expected about 40 t in the test
world's drum. Since 0.42.1's internals it holds 27.5 t, so the largest drum, about 43 t, is the plan's 40 t case.

| Drum | Level / capacity | First cycle's feed | Level reached | 5 bar reached | Highest liquid | Highest pressure |
|---|---|---|---|---|---|---|
| 3.2 × 8 m (WP2's, 8.25 MW) | 30.07 / 37.32 m³ (27.5 t at 5 bar) | 518.5 kg/s against a plan of 688 | 1137 ticks: 227 s of process, 57 s of play | 4037 ticks: 807 s, 202 s of play | 31.42 m³: +4.49 % of the level, 84.2 % of the capacity | 1020 kPa, the set (`P_high` 1122) |
| 3.8 × 9 m (largest, 13.3 MW) | 47.70 / 59.21 m³ (43.6 t at 5 bar) | 518.5 kg/s against 1091, two cycles | 1237 ticks: 247 s, 62 s of play | 4137 ticks: 827 s, 207 s of play | 49.95 m³: +4.71 %, 84.4 % | 1020 kPa |

- The overshoot is the swell. The drum fills at about 105 °C, faster than it heats, and then heats to its set: water's
  volume grows about 8 % from 105 °C to 181 °C. The level law asks no feed while the level stands over its set, and the
  steam takes it down once the valve opens.
- Neither drum floods: 15.6 % of the capacity stays free. Neither reaches `P_high`, and neither raises
  `DRUM_PRESSURE_HIGH`. No rule is added.
- After the first cycle or two the plan falls under what the 0.1 m line carries (518.5 kg/s on this rig), and the valve
  regulates.
- `anEmptyDrumFillsAtItsLinesRateWithItsMassAndEnergyExact` runs the 3.2 × 8 m drum on the rig's 0.05 m line from 20 bar.
  Nine cycles in a row book 129.005 kg/s, the step-1 port's 129.01 kg/s, under plans from 657 down to 137 kg/s. The level
  is reached at 1737 ticks (347 s of process time) and 5 bar at 4537 ticks. The water closes to 2.9e-15 and the energy
  to 3.1e-16.
- Over every fill: the water and the energy close to 4e-15 and 9e-16.
- `LEVEL_LOW` (D2, D10) stands at each cycle exactly where the water is under the drum's level-low volume, and at no
  cycle after the level is reached: 4 cycles (3.2 × 8 m) and 5 cycles (3.8 × 9 m) on the 0.1 m line, 10 cycles on the
  0.05 m line (under D2's 0.9 alone: 3, 4 and 10). `BOIL_DRY` stands until the water passes the low-low. D2 and D10
  changed no flow: every number above is the same before and after them.

## A hidden limit on the tower's fill, for the main thread

The basin fills at the inner give run's rate (662.5 kg/s on this rig), whatever the makeup line carries. The outer void,
with the same 0.1 m bore, took 2798 kg/s. Both hidden ports are 0.1 m, at 5 bar (give) and 0.8 bar (void)
(`FluidWorldAuthority.towerPort`, `TowerCut.GENERATOR_PRESSURE`). This is a limit that "Filling rate should not be
limited" does not intend. WP1 leaves it as it is. Options:

- **A.** Leave it. About 670 kg/s fills the test world's 384 m³ basin in 627 s of process time, 157 s of play.
- **B.** Size the inner give port's bore to the makeup nozzle's. This is a layout change of the hidden ports (an
  `EquipmentRefresh` of existing towers).
- **C.** Let GIVE's generator stand at the makeup line's own supply pressure. This needs a per-tower pressure, and the
  blowdown generator shares the constant today.

## References that moved

- `CoolingTowerRuntimeTest.aHeldBasinStopsItsMakeupBeforeGiveOutgrowsThreeCycles`, at the test's time factor of 1 (a 5 s
  cycle): the bound on GIVE was three cycles of the most makeup, 153.6 kg, and GIVE peaked at 102.4 kg. It is now three
  cycles of `max(steadyMakeup, the plan in force at the hold)`, 172.4 kg (the plan, 11.5 kg/s, over the steady makeup's
  9.50), and GIVE peaked at 160.1 kg. The makeup stops, and the audit closes.
- The `CoolingTowerRuntimeTest` rig (`Plant`) now lays its makeup line at 0.025 m, sized to its duty, about twice the
  6.2 kg/s steady makeup. On the 0.1 m line, uncapped, the makeup co-filled the basin beside the supply's fill water.
  The basin then started at 478 mg/kg instead of 553, so `aTenMegawattTowerHoldsItsLevelAndItsDissolvedSolids` (blowdown
  0) and `anUnpipedBlowdownRaisesItsAlarms` (532 mg/kg, no `HIGH_TDS`) failed.
  - Laying the line only once the basin was full fixed the dissolved solids. But it caused two 1e-5 mol overdraws of a
    nearly empty OUT account, as the basin's composition shifted under a running blowdown, so that rig was dropped.
  - The 0.025 m line keeps the old cap's role, as a line rather than a bound.
  - Moved values against the stored final lane at `e53a19066`, all inside the test's 5 % bounds:

| Value | Old | New |
|---|---|---|
| Evaporation | 3.7359 kg/s | 3.7354 kg/s |
| Blowdown | 2.5108 kg/s | 2.4901 kg/s |
| Makeup | 6.2588 kg/s | 6.2255 kg/s |
| Dissolved solids | 550.0 mg/kg | 550.0 mg/kg |
| Volume | 127.964 m³ | 127.982 m³ |
| `anUnpipedBlowdownRaisesItsAlarms`: dissolved solids | 643.56 mg/kg | 643.16 mg/kg |
| `anUnpipedBlowdownRaisesItsAlarms`: makeup | 10.24 kg/s (the cap) | 3.80 kg/s |

- `TowerControlsTest.aLowBasinRefillsWithoutAlternating`: the first plan now asks the whole 28 m³ step over one cadence.
  It was the most makeup, 10.2 kg/s. The basin still ends at 128 m³ within 0.05 m³. `LEVEL_LOW` (D2) now stands at its
  first decision, at 100 m³, and clears at 115.2 m³.
- The basin's steady level: one cycle of makeup under its level, as above. 127.982 m³ against 127.964 m³ before, so it
  does not show at the 10 MW case's cycle.

## Tests

- The selection: `affected.mjs select --since f6b305ab7`, the commit this branch started from. The brief named
  `34fe76e29`, which also spans the two batches merged since (0.42.1, 0.42.2) and picks 1307 classes instead of 677.
  There was no FULL line, and method-level selection was unavailable, so classes were picked by the files they load.
- The run: 677 PICK lines, through `record.init.gradle`, with 4 workers.
  - `test`: 417 classes, 2742 tests. 2 failed, both in `CoolingTowerRuntimeTest` (the rig, above).
  - `holdGates`: 9 classes, 82 tests, green.
  - `equipmentGates`: 32 classes, 257 tests, green.
- After the rig's fix, `CoolingTowerRuntimeTest` reran as an edited class: 13 tests, green.
- After D2 (the plain `LEVEL_LOW`), `select --since 5f4732a37`, the last pass, picked the same 677 classes. There was no
  FULL line. All green:
  - `test`: 417 classes, 2742 tests;
  - `holdGates`: 9 classes, 82 tests;
  - `equipmentGates`: 32 classes, 257 tests.
  - The lane form leaves out two `CoolingTowerRuntimeTest` methods (`tools/merge-lane/left-out.txt`): the pumped loop
    and the volatile hydrocarbon. They passed by name on `5f4732a37`. D2 changed only the alarm, and neither reads
    `LEVEL_LOW`.
- After D10 (the boiler's level-low at the larger of 0.9 of the level and the halfway point), `select --since
  60b463b2b`, the last pass, picked the same 677 classes. There was no FULL line. All green:
  - `test`: 417 classes, 2743 tests (one new);
  - `holdGates`: 9 classes, 82 tests;
  - `equipmentGates`: 32 classes, 257 tests.
  - `select` marked the campaign due (`BoilerOperation` changed since main). It was not run: campaigns belong to the final
    lane. D10 moves only the alarm's volume.
- New and edited tests, all green:
  - `BoilerCutTest.aFillPortAskedFarMoreThanItsLineCarriesOpensFully`;
  - `BoilerOperationTest.anEmptyDrumFillsAtItsLinesRateWithItsMassAndEnergyExact` and `anUncappedFillStaysUnderTheFloodAndPHigh`;
  - `CoolingTowerRuntimeTest.anEmptyBasinFillsThroughItsMakeupAtItsLinesRate`;
  - `TowerControlsTest.levelLowIsAPlainLevelAlarm` (D2) and `waterInTransitCountsSoAFillDoesNotOvershoot`;
  - `BoilerLawsTest.theFeedIsTheDecisionWithNoBound`, `theLevelAndTheLowLowStandOverTheInternals` (the level-low's
    form) and `levelLowStandsOverTheLowLowAtEverySize` (D10: 42 drums, every shell boiler and kettle size of
    `UnitDesign` at its least and most length; 0.9 of the level alone is under the low-low on 8 of them), and
    `TowerLawsTest`.
  - Each fill test asserts D2: `LEVEL_LOW` at a cycle if and only if the water is under its level-low volume (a drum's
    by D10, a tower's 0.9 of its level), and none after the level is reached.
- GameTests, by name (`runFluidGameTestServer -PfluidGameTestBatches=shell-boiler,cooling-tower`): "All 2 required tests
  passed", on `5f4732a37`, on the D2 code and on the D10 code. The shell boiler books its steam (15.16 mol).

## Ruled out

- **A cap on the plan at a line estimate.** That would be a cap again.
- **A new overshoot rule for the boiler.** The swell stays under the flood and `P_high` (above).
