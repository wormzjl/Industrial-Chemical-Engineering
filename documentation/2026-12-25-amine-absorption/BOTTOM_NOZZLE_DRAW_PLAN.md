# A bottom nozzle on two liquids: the draw law (S34, form A)

Plan, 2026-12-26, read on `claude/amine-column-plant` at `7b3a1ed31`. Nothing was run or changed. **read** = seen in the code,
**computed** = by hand or a short script from the numbers given, **measured** = from the stored hold (`tmp/u500-hold/`),
**candidate** = not confirmed. Network classes are in `science/fluid/network/`.

## 1. Summary

- Today a `LIQUID` nozzle draws both liquids in equal volumes until one reaches its stock over the step. A shorter step then
  draws more of the smaller one. On D-504 5 kg of water give 1 kg/s in a 5 s step and 19 kg/s under 0.26 s.
- The law: the smaller liquid's share is its layer's height over the nozzle's bore, at most one half. The same D-504 gives
  1.5 kg/s at any step up to 3.4 s, and settles where the water leaves as fast as it comes.
- It is one function, used by the rate, the stream at a vanishing flow and the line's column. The finite-volume rule of seed 236 goes.
- Every vessel kind with a `LIQUID` port has the level function already. No format, no wire and no stored sheet case changes.
- The crude unit's drums and the desalter do not change: their outlets are boot outlets, which have laws of their own.
- **One decision first (section 8, Q1).** On 2026-11-17 the owner took D3 B of the dynamic settling plan: a standing drum's
  bottom outlet draws by layer, the heavier liquid first. It is not built. Form A keeps equal volumes for thick layers, so
  it does not deliver that. One other form of the same length delivers both.

## 2. The law

For a `LIQUID` end of a vessel whose start state holds oil and water:

- Layers: the heavier liquid (`FluidThermodynamics.heavierLiquid`) lies below. `h_low = H(V_low) - H(0)`,
  `h_up = H(V_low + V_up) - H(V_low)`, with `H = VesselGeometry.heightAt` and `V` the liquid's volume with its solids (`phaseVolume`).
- `w = min(b, h_low + h_up)`, the window the nozzle sees, `b` its bore.
- The liquid with the lower layer height has the volume share `s = min(1/2, h_small / w)`. The other has `1 - s`.
- Mass rates of an outflow `q`: `q s rho_small / (s rho_small + (1 - s) rho_large)`, and the rest.

**Derivation.** A nozzle draws both layers once the interface is within a critical height of it. That height scales as
`(Q^2 rho / (g drho))^(1/5)`: 0.27 m for 0.045 m3/s, oil 867 and water 985 kg/m3 (computed). With the coefficient 0.6 to 0.7 for
an orifice (from memory, not checked) it is the ruling's 0.17 m. Lines are sized to 1 to 2 m/s, so the bore, 0.15 to 0.25 m,
is of that size. The bore stands for it. Inside the window each liquid leaves by its share of the window's height.

**What I added to the ruling.** The window is the liquid's whole height where that is under a bore. With `h_small / b` alone the
share jumps in a nearly empty vessel: two layers of 0.1 bore each would give 0.1 or 0.9 depending on which is a hair thinner.
With the window it is one half on both sides, and the two run out together.

**Where the physics is weak.** The derivation holds for a thin layer at the bottom. A thin oil film on deep water is far from
the nozzle, and a real one draws none of it. Form A gives it film over bore. See Q1.

| Condition | How it holds |
|---|---|
| 1. A shorter step never raises a liquid's rate | The share has no step in it. The stock over the step stays the upper limit (`capacities`). One path breaks this today, section 3, last row |
| 2. Continuous in the stock | `s` goes to 0 with the layer, is one half from half a bore on, and is symmetric where the layers are equal. Where both layers are over half a bore the rates are today's, bit for bit (a factor of 0.5 cancels exactly) |
| 3. Read on the start state, frozen | The share is worked out once per end and step beside `capacities`. The densities stay the end state's, as today. The draw is booked from the same rates, so moles, energy and components stay exact |
| 4. One law for the rate and the vanishing flow | `PhaseDraw.oilShare` serves `Segment`, the end streams and the line's fill |
| 5. The level instruments' height | `FluidView.Tank.level`, the desalter's interface and `VesselGeometry.head` all read `heightAt`. An `Inventory` always has a geometry (its constructor refuses null) |

**Long steps are stable** (computed). Take water in at `W`, stock `S`. While the step is longer than the layer's time `S / rate`,
the stock limit acts and the step after holds `S = W dt`: the rate is `W`. No swing.

## 3. Code sites

| Place | Today | Change |
|---|---|---|
| `PhaseDraw.mixedShares(state, volume)` | equal volumes of what fills the connection | replaced by `oilShare(model, state, geometry, bore)`, the law above |
| `PhaseDraw.fillMixed` | half and half up to the stock, then the rest, then gas | the same fill by the law's shares; stock and gas parts stay |
| `PhaseDraw.Segment.mixed`, three overloads; `rates` | one half each; `boolean mixed` | one method with the share; the record holds `oilShare` (NaN: not mixed). The capacity tests use the shares |
| `StepEquations`: constructor, `decideSegments` (650) | passes densities | works out the frozen share per `LIQUID` end; passes it |
| `StepEquations.drawnCarrierViscosity` | the two viscosities over 2 | weighted by the shares |
| `StepEquations`: `liquidVolumeFlow`, `ownRates`, `drawn`, `capLimit` | through `rates` | follow; `ownRates` see the last row |
| `StepEquations` 418 and 1820, `StepObservations` 73 | the line's column with half and half | the frozen share, the stock on the trial state as today |
| `PortStreams`: `endDensity`, `columnDensity`, `mixedViscosity`, `solidShare`, `suctionMassFlow`, `endMoles`, `endMass`, `endSpecificEnthalpy`, `endStream`, `mixedLiquidStream` | take `port` and the connection's `volume` | take one value, `PortEnd(port, geometry, bore, volume)`, made from graph, pipe and node |
| Their callers, some 70 lines: `PassiveStepSolver`, `BalanceStart`, `StartSeeds`, `DeviceModes`, `PhaseActiveSet`, `LineCapacity`, `MoverSuction`, `NetworkReduction`, `OneWayClosures`, `CrackingCoil`, `StepObservations`, `TagTransport` | pass `pipe.volume()` | pass the end; mechanical. `KeptCurve` and the exchanger's partner keep the end in place of the volume |
| `InletPhase.draw` | no target: a sample of 0.5 and 0.5 | the law's shares |
| `SolidEventIntegrator.mobility` | `mixedShares` | the law's shares |
| `TankOutlets`, `Converters.drawnPhase`, `MoverSuction.drawnLiquid` | read what was drawn, or only whether a liquid is held | no change |
| `Segment.mixed` where the pass's seed has lost a liquid the start holds | falls to `decide`, which draws that liquid's **whole stock** within the step, whatever took it (a thin layer that dissolves or boils off) | stays a mixed segment: the lost liquid leaves by its share at the start state, as the weir's and the carried phases do. Pinned only where its share exceeds the stock |

**The bore.** A pipe keeps its sections merged by shape, so which one stands at the vessel is not known, and the port's record has
no bore. I take the run's narrowest section, `sqrt(4 minimumArea / pi)`: the area the velocity cap already uses. For D-504 it is
the 0.15 m line, not the 0.2 m nozzle. The narrow part sets the flow, and the flow sets the critical height.

**Removed:** the finite-volume rule of `mixedShares` and its reason (a film of 1e-23 m3 now has a share of about 1e-23 by itself);
two of the three `Segment.mixed` overloads; the 0.5 and 0.5 sample; the `/ 2`; the connection's volume in every end function but
the column's. The guide's `fluid-laws.md` and `process-control.md` line on ordinary bottom outlets is written again.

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

## 5. Drums in numbers

**D-504** (measured state: 2.0 by 6 m lying, 657 kPa, 326 K, 4.641 m3 of oil, 5.12 L of water, 33.7 kg/s out). Computed: oil
867 kg/m3, 0.0389 m3/s, water layer 5.9 mm.

| Step | Water today, kg/s | Form A, bore 0.15 m |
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
| 1.0 | 0.026 | 3.9 mm | 2.8 kg | 2.8 s |
| 2.0 | 0.052 | 7.8 mm | 7.8 kg | 3.9 s |

From the held state 1 s steps reach 0.42 kg/s in 12 steps; 4 s steps hold 0.40 from the second on. The feed line then
carries 1.2 % water by mass, not 53 %. (The 2 mm I gave earlier is for a bore of 0.2 m.)

**Other hydroprocessing drums without a boot** (D-302, D-401, D-403, D-404, D-405, D-502): the same form, layer
`b W / (rho_w Q)`. D-404, standing and 1.0 m wide, is the thinnest case: a 2 mm layer in its round head is about 13 g, so its water
leaves within any step, as today.

**The crude unit:** no drum changes. Its receiver has a boot and its boilers hold water only. If the law were put on a boot by
mistake it would do harm: the 0.67 m boot holds its interface well over a drain's bore, so a water drain would draw half oil.
**The desalter:** no change. Its crude leaves by `BOOT_HC` at the top, its brine by `BOOT_WATER`.

**Left as it is:** a `BOOT_WATER` drain also draws its water up to the stock over the step, then oil. With a thin layer its share
depends on the step too. Its level control keeps the interface far above the bore, so it does not show there.

## 6. Tests whose references move

Found by reading. The build's `select` gives the full list. **None of the stored sheet cases moves:** the sheet does not read `PhaseDraw`.

| Test | Expected |
|---|---|
| `ProcessOutletTest.aTraceFilmDoesNotTurnTheBottomStreamHalfOil` | written again: the share is film height over bore, not film volume over line volume. Its claims stay (density and viscosity to 1e-12, growing, at most one half) |
| `ProcessOutletTest.ordinaryBottomDrawsEqualLiquidVolumes` | exact: 0.4 m layers on a 0.05 m bore |
| `PhasePortPriorityTest.bottomLiquidsAreDrawnTogetherAndTopKeepsItsPriorityOrder` | holds; the last slices of the drain change (layers under 12.5 mm), so its printed numbers move |
| `PhasePortPriorityTest.twoBottomPortsShareEachPhasesCapacityEqually`, the drain and fed drain cases; `SegmentBandTest` | exact: one liquid, or `decide` called directly |
| `CoolingTowerTest`, `SeparationDrawTest`, `BackwardEulerStepTest`, `OpenTankTest`, `ConvertersTest`, `BoundGasIslandTest`, `KettleSteamTest` | candidates: a `LIQUID` end and both liquids named in the file. Exact where the basin or vessel holds one liquid; I read each before the run |
| `HydroLoopWorldTest`, `HydroReactorWorldTest`, column and desalter worlds | exact: boot outlets |
| Hold campaigns | worlds with a bottom port on two liquids move. No campaign is proposed here; the lane's own runs at the batch's end |

**New tests:** the share against hand numbers for a prism, a lying and a standing drum; continuity at half a bore, at a full
window and at equal layers; the same rate at 5, 1, 0.5 and 0.1 s steps on D-504's stock, and never above it; a steady state with
water fed in; a thin layer that evaporates within the step leaves by its share; moles, energy and components exact in each.

## 7. Build order and proof runs

1. `PortEnd` with today's law behind it: code moves only. `select`'s picks stay exact.
2. The law, `Segment`, the removals, the tests of section 6. The guide.
3. Picks once: `node tools/merge-lane/affected.mjs select --since <start>`, tasks `test holdGates columnGates equipmentGates`, 4 workers.
4. The held job once (`HoldRun`, `-Dhold.data=tmp/u500-hold/U-500-5298/data -Dmotorhold.island=2108`, no `-Dtau`): it solves within its
   budget, with 1 to 1.5 kg/s of water out of D-504. Unpatched it hits the 45 s limit.
5. The world once (`runReviewWorldServer -PreviewBatch=review-hydro-cracker`): the fresh U-500 with the retune comes up by itself, no island held, no oil pump
   tripped, every outage passed. This is the proof that counts: that the draw started the hold is still a candidate.

If step 5 holds again, I stop and report. The next suspect is what refused the first step.

**Pitfalls.** `heightAt` halves an interval 56 times in a round vessel: work the share out once per end and step, not per residual.
`heavierLiquid` flips where the densities cross: form A changes little there, since only the order of the layers changes. A rate
solve has no step and no stock limit, so there the share alone acts. The pressure swing batch gets notice before `PhaseDraw` and
`StepEquations` change.

## 8. Questions for you

**Q1. Which form for thick layers?** The owner's D3 B (`2026-11-17-dynamic-settling/DYNAMIC_SETTLING_PLAN.md`, sections 5 and 7)
says a settled vessel's bottom outlet gives the heavier liquid first. Form A keeps equal volumes there.

| Case | A, as ruled | W: the lower liquid's share is `min(1, h_low / w)` |
|---|---|---|
| Thin water under oil (D-504) | layer over bore | the same |
| Water over half a bore deep, under oil | half and half | up to all water |
| Oil film on deep water | film over bore | none |
| Tank with 0.25 m3 of water under 2.4 m3 of oil | 0.25 of water with 0.25 of oil, then oil | water, then oil |

- W is one line in place of "the smaller, at most one half", needs no rule for which is smaller, follows the derivation in every
  case and keeps what the owner decided. It breaks the ruling's condition 2 in one part: it does not meet equal volumes at half a bore.
- W moves more: `ordinaryBottomDrawsEqualLiquidVolumes`, `bottomLiquidsAreDrawnTogetherAndTopKeepsItsPriorityOrder` and more
  campaign worlds. It changes for every player's tank what a bottom pump delivers. W is also discontinuous where the densities cross.
- I recommend W, with the owner's word, since it is their decision of 2026-11-17 that form A leaves undone. Steps 1 to 5 are the same for both.

**Q2. The bore as the run's narrowest section** (section 3)? I recommend it: the nozzle's own bore is in no record today.
