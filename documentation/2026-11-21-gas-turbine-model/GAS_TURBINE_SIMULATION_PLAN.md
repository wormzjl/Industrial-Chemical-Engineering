# Gas turbine simulation and optional heat recovery

## Expected operation

Ambient air enters the compressor. Pressurized fuel mixes and burns in the combustor. Turbine expansion drives the compressor and supplies useful shaft work at the cold-end coupling. The separate generator consumes that work. Hot exhaust goes to the stack in simple cycle, or through an unfired heat-recovery steam generator (HRSG) first. The HRSG has its own feedwater and steam ports. Water pressure, feed temperature and actual flow determine whether its outlet is hot water, wet steam or superheated steam. Environmental pressure at the stack and gas-side pressure loss through the equipment are distinct from combustor pressure and water-side pressure. [U.S. Department of Energy, gas turbine power plants](https://www.energy.gov/hgeo/how-gas-turbine-power-plants-work) [NETL, HRSG design parameters](https://netl.doe.gov/sites/default/files/2026-02/Gasification%20Handbook.pdf)

Use a catalogue-based, quasi-steady turbine model for all nine sizes. The first cut represents the air and exhaust with mass flow, temperature and heat capacity rate. Separate flow networks still solve the real fuel and water streams. A routable exhaust composition, compressor maps, surge, detailed burner chemistry and multilevel steam drums are separate model upgrades.

## What the mod already does

| Area | Current behaviour |
|---|---|
| Fuel and governor | A pressure-limited gas valve feeds the prime mover. The shaft governor requests fuel for its load. The fuel island books average flow and evaluates the mixture's lower heating value (LHV) from the donor inventory. Wrong-phase fuel, inadequate pressure and insufficient fuel affect the run state. The gas turbine starts on available fuel, caps its speed at the setting and has a 3,000 rpm rated output across the catalogue. |
| Shaft and exhaust | A Willans line with 28% full-load fuel at idle maps fired heat to available power. Casing and lube losses take 2% of fuel heat. The residual is the exhaust heat. The catalogue holds exhaust temperature fixed at each rating, and the model infers exhaust flow from that heat and a mean heat capacity of 1.12 kJ/(kg K) above 25 °C ambient. |
| Integrated coil | The constructor's Steam coil flag registers a water-side heat passage, with the gas side implied by the turbine. The latest committed fuel observation supplies an exhaust temperature and heat capacity rate. The existing coil heat law takes the minimum allowed by a 10 K pinch and a 25 K hot-end approach. It books the heat into the water circuit. Stack temperature uses the recorded coil duty. There is no finite conductance, pressure-loss feedback, or explicit exhaust connection to place. |
| Process simulator | The flowsheet uses the same prime-mover catalogue and Willans law. Its water calculation evaluates the pinch at the inlet and near boiling, and applies a pressure warning to the fuel. The current power calculation caps at rated fuel heat but does not use the pressure-dependent flow cap from the live turbine. |

[PrimeMover law](../../src/main/java/com/wormzjl/icheme/science/machine/PrimeMover.java) · [Fuel, coil and stack runtime](../../src/main/java/com/wormzjl/icheme/runtime/fluid/PrimeMovers.java) · [ExhaustCoil heat law](../../src/main/java/com/wormzjl/icheme/science/fluid/network/ExhaustCoil.java) · [Process simulator unit](../../src/main/java/com/wormzjl/icheme/science/flowsheet/unit/PrimeMoverUnit.java)

### Rated check with current catalogue values

The numbers below use methane at 50 MJ/kg LHV and the current rated fuel, loss and exhaust laws. A water-side screening calculation uses 105 °C feedwater and 400 °C outlet at 40 bar absolute, 10 K evaporator pinch and 25 K hot-end approach. Cooler water, lower-pressure steam or incomplete vaporization at higher flow change the duty. The steam column is an ideal pinch-limited design point, not a guaranteed production rate or a requirement to use 40 bar. [NIST water and steam enthalpy tables](https://nvlpubs.nist.gov/nistpubs/Legacy/IR/nistir5078.pdf)

| Model | Rated shaft MW | Required fuel bar(a) | Methane kg/s | Exhaust °C | Exhaust kg/s | Exhaust MW above ambient | 40 bar, 400 °C steam kg/s |
|---|---:|---:|---:|---:|---:|---:|---:|
| IND-1 | 1.2 | 9.9 | 0.096 | 500 | 6.6 | 3.5 | 0.83 |
| IND-5 | 5.7 | 17.0 | 0.368 | 490 | 23.7 | 12.3 | 2.86 |
| IND-15 | 15 | 24.1 | 0.882 | 490 | 54.2 | 28.2 | 6.56 |
| IND-30 | 30 | 28.4 | 1.667 | 500 | 97.1 | 51.7 | 12.26 |
| AE-35 | 35 | 34.0 | 1.795 | 550 | 90.0 | 52.9 | 13.73 |
| HD-45 | 45 | 17.7 | 2.727 | 545 | 152.2 | 88.6 | 22.81 |
| AE-50 | 50 | 44.0 | 2.439 | 450 | 146.0 | 69.5 | 14.58 |
| HD-130 | 130 | 18.4 | 7.429 | 540 | 405.7 | 234.0 | 59.74 |
| HD-300 | 300 | 25.5 | 15.385 | 600 | 704.7 | 453.8 | 126.04 |

As checks on scale, Solar lists about 21.8 kg/s at 510 °C and 13.5 t/h of unfired steam for a 5.67 MW electrical Taurus 60 package. Its steam basis differs from the screening case. Siemens lists 724 kg/s at 599 °C on the 329 MW electrical SGT5-4000F. These references bound the catalogue's order of magnitude. [Solar Taurus 60 data sheet](https://s7d2.scene7.com/is/content/Caterpillar/C10550195) [Siemens Energy SGT5-4000F](https://www.siemens-energy.com/global/en/home/products-services/product/sgt5-4000f.html)

The shortfall case exposes the simulator mismatch. At a supply pressure of 1.10 times combustor pressure, the valve rule limits flow to 50% of rated fuel. On the existing Willans line that caps available shaft power at about 30.6% of rating, or 91.7 MW for HD-300 with sufficient combustible fuel. A fully supplied HD-300 loses 15.4 MW of its 769.2 MW fuel heat to casing and lube. At the ideal steam design point it transfers about 349 MW to water and discharges about 105 MW to the stack at about 157 °C. The source heat is the same in simple cycle, where the full 453.8 MW is discharged at 600 °C.

## Proposed model

### Turbine and exhaust connection

- Retain the existing catalogue, governor, start behavior, speed cap and fuel pressure law. Compare water-side controls with actual water-side circuit state. No new gas pressure unknowns or component flashes are needed to attach an HRSG.
- Give every new turbine one dedicated exhaust duct mating face and one active outlet route. In simple cycle the registered route runs to an open stack. With the optional module it runs through an independently supported HRSG and then to that route's open stack. A turbine and module are paired by persistent equipment identity and a matching outlet/inlet datum. The stack and thermal destination come from the connection, independent of chunk loads. A free exhaust feed, generic process pipe or fan-out is a separate feature.
- Resolve the route when topology changes. Reject competing connections. If the module is removed, disconnect its heat input immediately at the accepted change boundary. A turbine can continue simple-cycle operation only with a complete open-stack route. A stopped, starved, or disconnected module receives zero additional heat. Closing the feedwater valve leaves the installed gas route open and produces hot exhaust at the stack.
- Give the HRSG one water path and one normal flow direction from feedwater to product. Reuse the existing thermal curve and pinch law. An outlet reports the actual phase condition. Keep installed legacy steam-coil behavior, including old saved fittings and reverse-flow behavior, until an explicit player upgrade has a validated mapping. Reject reverse-flow heat delivery for the new directional module, with a status at the existing heat passage.

### Heat and work accounting

Use an interval record for accepted fuel, available shaft work, delivered shaft work and exhaust. For mixed fuel the accepted species transfer provides chemical input, using the same material LHV data as the governor. Use the gas mixture continuously for pressure and duty where the current valve permits admission. Derive auxiliary loss and exhaust from the same fuel interval. Available shaft work is a ceiling. If recorded delivery falls short of that ceiling, book any modeled excess explicitly as unclaimed mechanical dissipation, with no added rotor storage in the baseline. Do not book available shaft work a second time as delivered power.

The following closure is for the fuel LHV partition above ambient. Ordinary fluid-side enthalpy and component transfers retain their existing fluid-boundary accounting.

    Fuel chemical energy
      = delivered shaft work + casing and lube loss + unclaimed mechanical dissipation
        + heat accepted by feedwater + exhaust energy discharged to the stack
        + change in exhaust heat awaiting settlement

A water-side solve can request heat only from a dated, bounded allocation published by its turbine. Keep the existing causal handoff from a completed fuel interval to the next admitted water interval. Treat that handoff as in-transit bookkeeping over online time. A completed source span exposes its gas temperature, capacity rate and unique energy budget. Expose it for one bounded following window, fenced at the next source or topology change. A shorter water slice claims its time share, and a split or retry must keep the sum of claims within that window. Deduct only accepted HEAT boundary transfers and settle unused exhaust to atmosphere exactly once at expiry, supersession or disconnect. Treat the remainder and expired spans as distinct from the water pipe's thermal inventory. This is one-way and causal, so a steam turbine feeding power back to a fuel compressor does not require an implicit solve of the two plants together.

The coordinator attaches the immutable gas input, cap and source identity to the admitted water slice. Bound a certificate and any replay at a change in exhaust source, stop, or cap. Invalidate before using a changed route. Replay uses its recorded exhaust input and accounts on materialization once. If a speculative dispatch loses its input, discard its claim and recompute at the next admitted slice. Save an unsettled allocation as accounted energy or settle it before serialization. A reload never grants the same exhaust again. Reuse date-aware wake and in-transit patterns from the exchanger coupling. Keep adjustments out of the D46 numerical junction stock. [ExchangerCoupling](../../src/main/java/com/wormzjl/icheme/runtime/fluid/ExchangerCoupling.java) · [ConservativeTransport](../../src/main/java/com/wormzjl/icheme/science/fluid/network/ConservativeTransport.java)

Route, construction, fuel commands and stop or start remain queued events. Send immediate client feedback and publish acknowledged operation on the engine schedule. Waits for committed thermal input belong to the engine. GUI opens and loaded-chunk callbacks only use existing topology and cached presentation.

### Simulator and construction

- Fit the simulator and game to a shared fuel-cap and recovery law. Evaluate pressure-capped admissible fuel before heat and shaft power. Where specified fuel exceeds admission, report the admissible flow and book unused fuel explicitly as an unaccepted stream or boundary. A closed flowsheet must have a place for that unused material before treating the case as solved.
- Show rated shaft output, required fuel pressure, delivered shaft power and exhaust flow and temperature on the turbine. Report HRSG heat, feed and product state, water-side pressure drop and final stack temperature at the module. Show available and delivered shaft power separately. Retain the state of the last accepted interval.
- Keep existing shape and save fields with their current meanings. A new layout needs an append-only selection or separately registered module, a stable identity, and an audited nozzle mating table. Existing coils and their water/steam pipe faces stay compatible. Reserve schema changes before implementation where needed.
- Evaluate cost by additional island wakes, worker dispatches, heat-curve evaluations and replay invalidations on the same cases before and after. A steady unit on an unchanged route should still certify. Match only installed pairs at topology time and use bounded per-pair accounting at admitted intervals.

## Model choices for approval

| Choice | Proposed first implementation | Alternative and impact |
|---|---|---|
| Turbine performance | Keep the rated-temperature proxy and Willans fuel curve. Split fuel, delivered shaft work, exhaust and recovery consistently. | Use a calibrated exhaust mass-versus-load curve and compute temperature from the same energy balance. The fixed-temperature HD-300 currently predicts about 516 kg/s at 600 °C at half shaft load, and 328 kg/s at 600 °C at idle. Correcting part load needs separate OEM curves or a measured approximation for each family. |
| Recovery limits | Keep the current single-pressure ideal pinch law for the first modular version, with the physical exhaust heat allocation as the hard energy ceiling. | Add calibrated conductance or a rated surface limit. Example: a 20% reduction from the 349 MW screening point reduces available recovered duty by about 70 MW at that point. Smaller models can be calibrated against steam duty and actual stack temperature. |
| Gas-side pressure | Keep the first version at the catalogue shaft rating on a complete open-stack path. Use a hydraulic diameter sized by flue conditions for later loss calculations, independently of the visual preview dimensions. | Add rated exhaust-path pressure loss and an OEM-derived derate, initially as a scalar law without a pressure solve. GE's MS7001EA example loses 0.42% of shaft output for roughly 1 kPa additional exhaust loss. Treating that as a scale illustration on HD-300 gives 1.26 MW, rather than a verified HD-300 coefficient. The 6.6 m preview stack implies about 51 m/s at 600 °C and 25 m/s at 150 °C, while the old 25 m/s hot-gas criterion gives 9.45 m. Resolve the hydraulic area before enabling a penalty based on the mesh. [GE GER-3567H, Figure 12](https://www.engineersedge.com/graphics/ge-gas-turbine-performance-characteristics.pdf) |

## Qualification before implementation is called complete

1. Compare all nine rated points, idle and half-load examples against the current law, with module installed and absent. Strong fuel supply reproduces the rated shaft output. Check pressure-limited, wrong-phase and noncombustible feeds through both simulator and live path.
2. Check cold start, ramp, load rejection, loss of fuel, loss of feedwater, reverse water flow and exhaust route removal. Book using actual accepted flows. A cold turbine or disconnected module cannot supply steam heat. The steam state changes smoothly with feedwater flow and enthalpy.
3. Assert shaft/fuel/exhaust/stack closure for split, overlapping and retried intervals, delayed worker completion, and multiple HRSG feeds with distinct connections. Check fluid mass/component closure, double booking, certified replay/materialization, save/reload, and loaded-versus-unloaded parity against the online schedule. Verify accepted historical water receives the same heat as the corresponding recorded gas allocation.
4. Validate the single-island and multi-island layouts, including steam power feeding the fuel compressor, and compare dispatch and replay counters with the current integrated coil. Verify current installations and their pipe faces have a compatible saved path.
