# A bottom nozzle on two liquids: the draw by layer (S34, form W)

Built and proved 2026-12-26 (section 11).

Plan, 2026-12-26, read on `claude/amine-column-plant` at `7b3a1ed31`. Nothing was run or changed for it. The first version
(`c9deb6d32`) had form A, the smaller liquid's share at most one half; form W replaced it the same day (section 10).
**read** = seen in the code,
**computed** = by hand or a short script from the numbers given, **measured** = from the stored hold (`tmp/u500-hold/`),
**candidate** = not confirmed. Network classes are in `science/fluid/network/`.

## 1. Summary

- Today a `LIQUID` nozzle draws both liquids in equal volumes until one reaches its stock over the step. A shorter step then
  draws more of the smaller one. On D-504 5 kg of water give 1 kg/s in a 5 s step and 19 kg/s under 0.26 s.
- The law: the lower liquid's share is its layer's height over the nozzle's bore, up to all of the flow. D-504 then gives at
  most 1.5 kg/s at any step, and settles where the water leaves as fast as it comes.
- This is the settled half of the owner's decision D3 B of 2026-11-17 (`2026-11-17-dynamic-settling/DYNAMIC_SETTLING_PLAN.md`):
  a bottom outlet draws the heavier liquid first. The tank page's own hint already says so (`gui.icheme.fluid.outlets.hint`).
- **For a player:** the bottom outlet of a tank with water under oil gives the water, a short mix, then the oil. Today it gives half
  and half until one is gone.
- One function serves the rate, the stream at a vanishing flow and the line's column. The finite-volume rule of seed 236 goes.
- Every vessel kind with a `LIQUID` port has the level function already. No format, no wire and no stored sheet case changes.
- No drum of the test worlds settles differently under W than under A. The crude unit's drums and the desalter do not change.
- The build waits for the absorber, for notice to the pressure swing batch and for a possible veto of the owner.

## 2. The law

For a `LIQUID` end of a vessel whose start state holds oil and water:

- Layers: the heavier liquid (`FluidThermodynamics.heavierLiquid`) lies below. `h_low = H(V_low) - H(0)`,
  `h_up = H(V_low + V_up) - H(V_low)`, with `H = VesselGeometry.heightAt` and `V` the liquid's volume with its solids (`phaseVolume`).
- `w = min(b, h_low + h_up)`, the window the nozzle sees, `b` its bore.
- The lower liquid has the volume share `s = min(1, h_low / w)`, the upper one `1 - s`.
- Mass rates of an outflow `q`: `q s rho_low / (s rho_low + (1 - s) rho_up)`, and the rest.

**Derivation.** A nozzle draws the upper layer once the interface is within a critical height of it. That height scales as
`(Q^2 rho / (g drho))^(1/5)`: 0.27 m for 0.045 m3/s, oil 867 and water 985 kg/m3 (computed). With the coefficient 0.6 to 0.7 for
an orifice (from memory, not checked) it is about 0.17 m. Lines are sized to 1 to 2 m/s, so the bore, 0.15 to 0.25 m,
is of that size. The bore stands for it. Inside the window each liquid leaves by its share of the window's height; an interface
over the window leaves the upper liquid out.

**The window in a nearly empty vessel** is the liquid's whole height where that is under a bore. Both liquids then run out together.
With `h_low / b` alone, two equal last films of a tenth of a bore would leave at 0.1 and 0.9, and the water would stay behind.

| Condition | How it holds |
|---|---|
| 1. A shorter step never raises a liquid's rate past the law's | The share has no step in it. The stock over the step stays the upper limit (`capacities`). One path breaks this today, section 3, last row |
| 2. Continuous | `s` is continuous in both heights: 0 with no lower layer, 1 from one window up |
| 3. Read on the start state, frozen | The share is worked out once per end and step beside `capacities`. The densities stay the end state's, as today. The draw is booked from the same rates, so moles, energy and components stay exact |
| 4. One law for the rate and the vanishing flow | `PhaseDraw.lowerShare` serves `Segment`, the end streams and the line's fill |
| 5. The level instruments' height | `FluidView.Tank.level`, the desalter's interface and `VesselGeometry.head` all read `heightAt`. An `Inventory` always has a geometry (its constructor refuses null) |

**Where the two densities cross**, the layers change places between two steps, and with thick layers the nozzle goes from one liquid
to the other. A boot's water port does the same today. Accepted.

**Long steps are stable** (computed). Take water in at `W`, stock `S`. While the step is longer than the layer's time `S / rate`,
the stock limit acts and the step after holds `S = W dt`: the rate is `W`. No swing.

## 3. Code sites

| Place | Today | Change |
|---|---|---|
| `PhaseDraw.mixedShares(state, volume)` | equal volumes of what fills the connection | replaced by `lowerShare(model, state, geometry, bore)`, the law above |
| `PhaseDraw.fillMixed` | half and half up to the stock, then the rest, then gas | the same fill by the law's shares; stock and gas parts stay |
| `PhaseDraw.Segment.mixed`, three overloads; `rates` | one half each; `boolean mixed` | one method with the shares; the record holds `oilShare` (NaN: not mixed). The capacity tests use the shares. At a share of 1 the lower liquid is drawn alone up to its stock, the other takes the rest |
| `StepEquations`: constructor, `decideSegments` (650) | passes densities | works out the frozen share per `LIQUID` end; passes it |
| `StepEquations.drawnCarrierViscosity` | the two viscosities over 2 | weighted by the shares |
| `StepEquations`: `liquidVolumeFlow`, `ownRates`, `drawn`, `capLimit` | through `rates` | follow; `ownRates` see the last row |
| `StepEquations` 418 and 1820, `StepObservations` 73 | the line's column with half and half | the frozen share, the stock on the trial state as today |
| `PortStreams`: `endDensity`, `columnDensity`, `mixedViscosity`, `solidShare`, `suctionMassFlow`, `endMoles`, `endMass`, `endSpecificEnthalpy`, `endStream`, `mixedLiquidStream` | take `port` and the connection's `volume` | take one value, `PortEnd(port, geometry, bore, volume)`, made from graph, pipe and node |
| Their callers, some 70 lines: `PassiveStepSolver`, `BalanceStart`, `StartSeeds`, `DeviceModes`, `PhaseActiveSet`, `LineCapacity`, `MoverSuction`, `NetworkReduction`, `OneWayClosures`, `CrackingCoil`, `StepObservations`, `TagTransport` | pass `pipe.volume()` | pass the end; mechanical. `KeptCurve` and the exchanger's partner keep the end in place of the volume |
| `InletPhase.draw` | no target: a sample of 0.5 and 0.5 | the law's shares |
| `SolidEventIntegrator.mobility` | `mixedShares` | the law's shares |
| `TankOutlets`, `MoverSuction.drawnLiquid` | read what was drawn, or only whether a liquid is held | no change |
| `Converters.drawnPhase` | judges a tank by its bottom liquid while the step draws both | no change; the step now draws what it judges |
| `Segment.mixed` where the pass's seed has lost a liquid the start holds | falls to `decide`, which draws that liquid's **whole stock** within the step, whatever took it (a thin layer that dissolves or boils off) | stays a mixed segment: the lost liquid leaves by its share at the start state, as the weir's and the carried phases do. Pinned only where its share exceeds the stock |

**The single-liquid rule stays.** `Segment.decide` draws whole a phase the start holds and the seed has lost (the last 6.8 g of water
of `e5391b412`). Vessels with one liquid keep it. `InletPhaseTest.aPumpOnABottomPortRunsThenMeetsGasAndMovesNextToNothing` holds it.

**The bore.** A pipe keeps its sections merged by shape, so which one stands at the vessel is not known, and the port's record has
no bore. The plan takes the run's narrowest section, `sqrt(4 minimumArea / pi)`: the area the velocity cap already uses. For D-504 it
is the 0.15 m line, not the 0.2 m nozzle.

- What it costs: a narrow piece far from the vessel narrows the window. The steady flow does not depend on it, since the water that
  comes also leaves. The layer's thickness, the time to reach it and the length of the mix between two liquids do (table in section 5).
- The other form is the nozzle's own bore on the graph's port end. It needs a field on `PhysicalFluidTopology.Port` and
  `PassiveNetwork.Pipe`, filled from the equipment's shape, and a check of the pipe's identity. The owner can choose it later.

**Removed:** the finite-volume rule of `mixedShares` and its reason (seed 236's oil film on deep water now has no share at all);
two of the three `Segment.mixed` overloads; the 0.5 and 0.5 sample; the `/ 2`; the connection's volume in every end function but
the column's. The guide's `fluid-laws.md` and `process-control.md` lines on ordinary bottom outlets are written again.

## 4. Vessel kinds with a `LIQUID` port

All read `heightAt`; none lacks it, so no fallback is needed.

| Kind | Geometry | Two liquids there? |
|---|---|---|
| One-block tank, face down | prism | yes |
| Lying drum without a boot; standing drum; stirred reactor | drum with 2:1 heads | yes |
| Sphere; floating-roof tank (bottom outlet) | sphere; cylinder | yes |
| Batch still's pot | prism, 1.1 diameters high | yes |
| Kettle: product as a reboiler, blowdown in steam service | its shell's or drum's | rarely |
| Trickle-bed reactor's effluent | standing drum | rarely, its water is vapour |
| Fluid converter's low port | cylinder | yes |
| Boiler drum and shell boiler: blowdown | drum; lying cylinder with internals | no, water only |
| Cooling tower's basin | prism | oil only by a fault |

Drums with a boot and the desalter have `BOOT_HC` and `BOOT_WATER` in place of `LIQUID` (`StructureRegistration`, port mapping).

## 5. Vessels in numbers

**D-504** (measured state: 2.0 by 6 m lying, 657 kPa, 326 K, 4.641 m3 of oil, 5.12 L of water, 33.7 kg/s out). Computed: oil
867 kg/m3, 0.0389 m3/s, water layer 5.9 mm.

| Step | Water today, kg/s | Form W, bore 0.15 m |
|---|---|---|
| 5 s | 1.0 | 1.0 (the stock) |
| 2 s | 2.5 | 1.5 |
| 1 s | 5.0 | 1.5 |
| 0.5 s | 10.1 | 1.5 |
| 0.26 s and less | 19.2 (53 % by mass) | 1.5 (4 %) |

Steady state for water coming in at `W` (0.4 kg/s is my estimate of what D-503's oil gives off, not measured):

| W, kg/s | Share | Layer | Stock | Stock over rate |
|---|---|---|---|---|
| 0.2 | 0.005 | 0.8 mm | 0.25 kg | 1.2 s |
| 0.4 | 0.010 | 1.6 mm | 0.7 kg | 1.7 s |
| 0.4, bore 0.2 m | 0.010 | 2.1 mm | 1.1 kg | 2.7 s |
| 1.0 | 0.026 | 3.9 mm | 2.8 kg | 2.8 s |
| 2.0 | 0.052 | 7.8 mm | 7.8 kg | 3.9 s |

From the held state 1 s steps reach 0.42 kg/s in 12 steps; 4 s steps hold 0.40 from the second on. The feed line then
carries 1.2 % water by mass, not 53 %.

**Other cases** (computed):

| Case | Today | Form W |
|---|---|---|
| 0.25 m3 of water under 2.4 m3 of oil, standing drum 1.5 m wide, bore 0.05 m; water 0.27 m deep | 0.25 of water with 0.25 of oil, then oil | 0.239 m3 of water alone, about 23 L of mix with the last 11 L of water, then oil |
| The same, bore 0.10 m | as above | 0.207 m3 of water alone, then the mix with 43 L |
| Water 0.5 m deep under oil, lying drum 2.0 by 6 m (4.0 m3), bore 0.15 m | half and half | water alone until its layer is 0.15 m |
| A film of oil on deep water | half and half until the film is gone | no oil until the interface is a bore over the nozzle |
| Two such tanks joined at their bottoms | half and half crosses | only water crosses while the interface is over the window |

At rest, or at a vanishing flow, a line under such a tank stands full of the lower liquid, not of a half and half mix. The static drive of
a line that climbs or falls changes by that.

**Test worlds: does a drum settle differently under W than under A? None.** Steady, the layer is `b` times the water's volume share of
what leaves. The two forms part only where that share is over one half.

| Drum without a boot | State (measured in the runs of 2026-12-26; D-302 from its sheet) | Free water |
|---|---|---|
| D-401, D-403, D-405, D-502 | 329 C at 144 bar; 330 C at 6 bar; 299 C at 1.6 bar; 247 to 293 C at 2 bar | none. At 6 bar and less water boils under 160 C. In D-401 it would need some 127 bar of steam, and the gas there is hydrogen |
| D-302 | 7 bar, about 47 C, some 0.028 m3/s of oil | under 2.5 %, even if all of D-301's 0.71 kg/s of sour water came along |
| D-404 | 6 bar, 52 C, 1.66 L/s of oil | about 1 % if its oil carries the share I estimate for D-504's. 1.7 kg/s of water would have to pass D-402's boot to reach one half |
| D-504 | 8 bar, 52 C, 0.039 m3/s of oil | 1 %; under 2.8 %, even with all of D-503's 1.07 kg/s of sour water |

- D-404, standing and 1.0 m wide, is the thinnest case: a 2 mm layer in its round head is about 13 g, so its water leaves within any
  step, as today.
- The crude unit: its receiver has a boot, its boilers hold water only. The desalter's crude leaves by `BOOT_HC`, its brine by
  `BOOT_WATER`. No change. The control examples hold water or nitrogen only.
- `BOOT_WATER` already draws its water first and up to the stock, then oil. It is form W without a window, so a very thin layer in a
  boot still depends on the step. Its level control keeps the interface far above the bore. Left as it is.

## 6. The turbid half of D3 B: not in the step

- D3 B reads in full: the heavier liquid first where the vessel is settled, "and the band's dispersion while it is turbid".
- Read: `Separation.Band` and `Separation.advance` are arithmetic that "no vessel reads yet". `PassiveNetwork.Inventory` holds no band.
  Packages 1b and 2 of that plan (the state, the slice) are not built.
- What does run is the steady carry-over (`Separation.Carried`), worked out once per slice. Its liquid part acts only on a vessel with both
  `BOOT_HC` and `BOOT_WATER`, never on one with a `LIQUID` port.
- So form W is D3 B for a settled vessel. The turbid case stays an open item of the dynamic settling batch, after its package 1b.

## 7. What a pump on such a nozzle sees

By reading. Case: the tank of 0.25 m3 of water under 2.4 m3 of oil.

| Reading | Today | Form W | Test that holds it |
|---|---|---|---|
| Gas share of the slice's supply (`InletPhase.supply`): head share, churn, GAS word | target volume less both stocks | the same number: how the two liquids split does not enter | `InletPhaseTest.aPumpOnABottomPortRunsThenMeetsGasAndMovesNextToNothing` (water alone) |
| Refusal (`InletPhase.decide`, `INLET_WRONG_PHASE`) | only a dry suction or a compressor's solids; neither liquid is a wrong phase | the same | `DrySuctionTest`, both tests |
| Suction floor and zone edge (`MoverSuction.suctionFloors`, on `InletPhase.drawn`) | a sample of 0.5 and 0.5 | water alone, then the frozen shares, then oil. The water holds little gas, so the margin is wide at first and narrows with the oil | `SuctionZoneEdgeTest` (one liquid) |
| Liquid density (`InletPhase.liquidDensity`): NPSH floor, relief rise | the slice's mix | 985, then the mix, then the oil's. A pump of fixed volume moves less mass as the oil comes; a centrifugal pump keeps its head in metres and loses pressure with the density | none for two liquids |
| Viscosity | the plain mean of the two | weighted by the shares | `ProcessOutletTest`, the film test |

**No test today has a pump on two liquids.** The build adds one: water, mix, oil in that order, never refused, no gas word before both
are gone, the density falling without a jump, the ledgers closed.

**Fuel from a tank with water in it.** `FiredHeaters.phase` counts water as liquid, so an engine or an oil burner on the tank's bottom is not
stopped for a wrong phase and receives water alone until the layer is down. Today it receives half. This is what happens in a real tank;
a player drains it first. What the engine then shows I did not read (candidate).

## 8. Tests whose references move

Found by reading. The build's `select` gives the full list. **None of the stored sheet cases moves:** the sheet does not read `PhaseDraw`.

| Test | Expected |
|---|---|
| `ProcessOutletTest.ordinaryBottomDrawsEqualLiquidVolumes` | moves: 0.4 m of water on a 0.01 m bore gives water alone. Written again and renamed: water alone, and a layer under the bore at height over bore |
| `ProcessOutletTest.aTraceFilmDoesNotTurnTheBottomStreamHalfOil` | written again: an oil film on 1 m3 of water gives exactly none, so density and viscosity are the water's. The sweep turns round: water under oil, from 0 to 1 |
| `PhasePortPriorityTest.bottomLiquidsAreDrawnTogetherAndTopKeepsItsPriorityOrder` | moves: 0.05 m3 of water leaves before the pentane, on a 25 mm bore. Its claims should hold (both in one slice within the window; gas only once both are gone). Renamed, with the order asserted as for the top port |
| `PhasePortPriorityTest.twoBottomPortsShareEachPhasesCapacityEqually`, drain and fed drain; `SegmentBandTest` | exact: one liquid, or `decide` called directly |
| `InletPhaseTest`, `SuctionZoneEdgeTest`, `DrySuctionTest`, `PumpCavitationTest` | exact: one liquid at every bottom port |
| `PhasePortTest`, `BackwardEulerStepTest`, `LevelHeadTest`, `VentGatePolishTest`, `DrumFillColdStartTest` | exact: one liquid at a time in each vessel |
| `OpenTankTest`, `SlotRatioStepTest` | exact: water alone or crude alone |
| `ConvertersTest.aBottomDrawTakesTheOilOfATankWithoutWaterAndAWaterLayerFirst` | exact: it asks for the bottom liquid only, and now agrees with the step |
| `FluidPhasePortGameTests` | exact: its bottom pipe carries water only |
| `CoolingTowerTest`, `SeparationDrawTest`, `KettleSteamTest`, `DenseFluidGameTests` | candidates; I read each before the run |
| `HydroLoopWorldTest`, `HydroReactorWorldTest`, column and desalter worlds | exact: boot outlets; no free water in the reactor |
| Hold campaign | seeds with crude and water in one tank under a bottom line move (section 9, step 4) |

**New tests:** the share against hand numbers for a prism, a lying and a standing drum; continuity at one window, at a full
window and where the liquid is lower than a bore; the same rate at 5, 1, 0.5 and 0.1 s steps on D-504's stock, and never above it; a steady
state with water fed in; a thin layer that evaporates within the step leaves by its share; the tank of 0.25 under 2.4 m3; the pump of
section 7; moles, energy and components exact in each.

## 9. Build order and proof runs

1. `PortEnd` with today's law behind it: code moves only. `select`'s picks stay exact.
2. The law, `Segment`, the removals, the tests of section 8. The guide.
3. Picks once: `node tools/merge-lane/affected.mjs select --since <start>`, tasks `test holdGates columnGates equipmentGates`, 4 workers.
4. The campaign of D3 B's package, once, on the final code: `LANE_OUT=tmp/draw-law bash tools/merge-lane/lane.sh head campaign`.
   - It runs the watch seeds, 68 of the 200 allowed: 18 cold, 14 bundled, 36 coking. Eight workers, no other large run beside it.
   - Read against the stored lane of `amine-law-d11efc` (`tmp/merge-lane/head`, 2026-12-26) with `compare.mjs`. It held cold 514 and coking
     6, 279, 621 and 678. The lanes of `contents-readings-build-248a97` (12-25) and `valve-law-final-lane-985331` (12-26) held the same five.
   - Known to flip, so not new: cold 226 and coking 246, 431 and 908 held in the lanes of 12-23 and 12-24.
   - `refused=0` is checked first. A new hold of the wall-budget class is replayed once, alone. Other new holds are listed by class; at most
     the two smallest are traced. A new held seed joins the watch list.
   - The stored lane's reports are copied to `tmp/draw-law/base/` at the start of the build: another worktree may be removed.
5. The held job once (`HoldRun`, `-Dhold.data=tmp/u500-hold/U-500-5298/data -Dmotorhold.island=2108`, no `-Dtau`): it solves within its
   budget, with 1 to 1.5 kg/s of water out of D-504. Unpatched it hits the 45 s limit.
6. The world once (`runReviewWorldServer -PreviewBatch=review-hydro-cracker`): the fresh U-500 with the retune comes up by itself, no
   island held, no oil pump tripped, every outage passed. This is the proof that counts: that the draw started the hold is still a candidate.

If step 6 holds again, I stop and report. The next suspect is what refused the first step.

**Done** is: steps 1 to 6 passed, the moved references stated with old and new values, the guide's two lines, D3 B's settled half marked built
in the dynamic settling plan and its turbid half left open, the owner told what a tank's bottom outlet now gives.

**Pitfalls.** `heightAt` halves an interval 56 times in a round vessel: work the share out once per end and step, not per residual.
A rate solve has no step and no stock limit, so there the share alone acts. A share of exactly 0 or 1 must not leave a phase of zero flow in
the segment's kink test. The pressure swing batch gets notice before `PhaseDraw` and `StepEquations` change.

## 10. Rulings

By the main thread, 2026-12-26. The owner may still veto before the build.

| Question | Ruling |
|---|---|
| Form for thick layers | W, the draw by layer. Form A kept today's equal volumes only because D3 B was not known to the ruling |
| The window where the liquid is lower than a bore | accepted |
| A layer the seed has lost leaves by its share, whole only where the share exceeds the stock | accepted, with its test; the single-liquid rule is not touched |
| The bore as the run's narrowest section | accepted, its cost stated in section 3 |
| The order flips where the densities cross | accepted |

## 11. As built

Commits `59a1f6ea5` (`PortEnd`, code moves), `ae675424a` (form W), `21c4edd86` (the evaporating layer in a full solve, energy in every step of
`BottomNozzleDrawTest`, the priority test renamed with its line in `tools/merge-lane/left-out.txt`).

| Proof | Result |
|---|---|
| Step 1 alone, its picks and W1's together | 6,999 tests, 0 failed; no reference moved |
| The tip's picks since step 1 | 832 lines, 0 failed. Of what the tests print, only timings, allocations and set orders differ from step 1 |
| The held job, once | solves within its budget, 22,106 residual evaluations; before, 53,516 and out of time |
| `review-hydro-cracker` | no island held, no oil pump stopped by one. The first run failed on a conversion, by the rig's level (`SOUR_WATER_IONISATION_REVIEW.md`, last section); the second passed |
| Campaign, 68 watch seeds, against `amine-law-d11efc`'s lane | the same five seeds hold: cold 514, coking 6, 279, 621, 678. None new, none refused. Cold's and coking's counters are equal to the last digit; bundled's Newton iterations 143,224 → 146,516 |
| Game test `fluid-phase-port-outlets` | passed |

**Moved references.** Only claims of tests written for the old law; no recorded number of any other test.

| Test | Old → new | Bound |
|---|---|---|
| `ProcessOutletTest`, 0.4 m of water under oil on a 10 mm bore | half the volume water → all of it; under the bore, the layer's height over it | 1e-12 |
| `ProcessOutletTest`, a trace film of oil on water | what first fills the line → none | exact |
| `PhasePortPriorityTest`, the bottom port | both liquids from the start → water alone while it covers the 25 mm bore, then both. The tank starts on 60 mm of water, not 19 | exact |

**Not in the plan.**

- An exchanger's partner carries the bore and the geometry too (`ExchangerCoupling`, `KettleHeat`, memory only).
- At a share of exactly 0 or 1 the end draws one liquid by priority, so a thick layer still stops at its stock.
- D-504's rate of water in the built world was not read. That the old draw started the hold is still not proved; without it the unit does not hold.
