# Trickle bed: the reactor's laws (`science/reactor`)

Up: [code guide](README.md) · the catalyst's design, pellet and wear: [materials.md](materials.md) (`science/catalyst`) ·
the catalytic reaction records: [solutes-reactions.md](solutes-reactions.md)

## Read this when

- A trickle bed's design is refused, or a zone holds fewer catalyst items than expected.
- A bed's dissolved hydrogen, pressure gradient, wetting, sulfur rate, saturation, hydrocracking products or light gas look wrong.
- You change a law of the bed, its property door, or the law check's fixture the laws are pinned to.

Not here: the catalyst's pellet, activity and wear (`science/catalyst`), the catalytic records' fields
([solutes-reactions.md](solutes-reactions.md)), the engine's flash ([equilibrium-engine.md](equilibrium-engine.md)).

## What it does

A hydrotreater or hydrocracker passes oil and hydrogen down through catalyst zones. The model is pure: no Minecraft class
and no `runtime` class. The reactor only simulates the setup the player made (the owner, 2026-12-12): nothing here looks
for a temperature, a flow or a size that meets a product. Inert packing is not in the model: a zone's bed is the height
its catalyst items fill. Every law is the law check's (`tools/catalyst-law/law.mjs`) and is pinned to its fixture at a
relative 1e-9 by `BedFixtureTest`. SI inside; the papers' units are converted at the constants.

The flow: `BedSolve` makes a `BedTable` from the design, each zone's one catalyst state (a zone is one bulk) and a
reference inlet, zone by zone (an inlet PH flash, the hydraulics, a march of the classes' extents from the zone's top to
its bottom in two halves around a half-way PH flash, an outlet PH flash: three flashes a zone; the zone's mean
temperature is the march's over the catalyst and a thermowell the march's at its depth, each half scaled to meet its
flashes; the march runs the whole zone, and a zone past its catalyst's limit is marked `EXCURSION`). `BedCycle` applies
that table to what the account took each cycle, with pure arithmetic (no property call): each zone's rates take the
shift of the stream reaching it from the table zone's inlet, compared at one composition (hydrogen beyond the table's at
pure hydrogen's enthalpy), bounded at 100 K for the rates (`SHIFT_BOUNDED` asks a new table; a zone's pure-hydrogen
enthalpy is a fourth, uncounted TP flash in the solve); the quench enters at its account's energy; `BedBands` says when the table still stands against the account's inlet. `BedLife` loops the solve and K2's
`Wear` over a catalyst's life. Pellet, activity, coke and wear are K2's ([catalyst.md](catalyst.md)).

## Class map

**`science/reactor/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/reactor/)). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`BedSolve`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedSolve.java) | The table from the setup: quench mixed in, inlet PH flash, hydraulics, a dry zone's notice, the march on `StiffMarch` (its field `March`, which takes once what no state changes) of `ln(1 + u)` (`u` a sulfur, nitrogen or acid class's or a cut's cracking `-ln(share left)`) and saturation shares, the temperature from a slope set by a half-zone PH flash, metals by one `Wear.pass` at the zone's mean temperature, the outlet by `BedCycle.apply` and a PH flash; notices; counters | 1210 |
| [`BedKinetics`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedKinetics.java) | A class's first-order rate on `Activity` and `PoreDiffusion`: intrinsic constant, effectiveness, hydrogen term; `Row.of` a catalytic record; `intrinsic` and `constant`, the two parts of the rate that the march calls | 130 |
| [`BedTable`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedTable.java) | The solve's result: `Axis` (components, molar masses, cuts, tags; `cutIndices`, `kernelIndex`; shared), zones with their `Entries` in columns (a bit per record and component, one `double[]` in the cycle's order, one solve temperature, the shared `CrackRows` of the acid path and of thermal cracking), the temperatures (inlet, half-way, outlet, mean, wells), each zone's inlet per kg of feed (enthalpy, hydrogen, hydrogen's molar enthalpy, heat capacity), notices in enum order, the shared `BedCycle.Laws`, the reference inlet (primitives and a component mask) | 299 |
| [`BedShared`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedShared.java) | What every reactor shares: one `Axis` per component and tag set, one `CrackRows` per catalyst kernel and package cuts and one per thermal cracking law; bounded maps of 64, least recently used out | 125 |
| [`BedCycle`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedCycle.java) | The table on a cycle's take: `Laws` (the indices and refusals, built once a table's axis and records and shared), classes by carrier, cracking by the kernel's rows, quench bounded by valve and account, each zone's own shift, deposits (the only ones the wear reads), readings (the bed's mean weighted by catalyst); exact in mass, components, tags, energy; a reaction takes at most the tag, metal or cut that is left, so no rounding takes one below 0; `apply` is the zone arithmetic the solve shares | 829 |
| [`Oxidation`](../../../src/main/java/com/wormzjl/icheme/science/reactor/Oxidation.java) | Oxygen in the intake: what it burns, in which order, its heat, and the share converted over the catalyst; one law for the sheet and the world | 213 |
| [`BedBands`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedBands.java) | When a table stands against the accounts: the feed's and the hydrogen stream's composition 1 %, hydrogen per kg of oil 3 %, inlet 3 K, oil flow 20 %, quench 5 %, activity 2 %, what the nitrogen (organic, and the record's share of the ammonia's) leaves of cracking's and saturation's sites 5 %, the oil's sulfur where a zone treats 5 % and 10 ppm | 110 |
| [`BedLife`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedLife.java) | The life's loop: a solve at each step on the zones' states, a row at the marks, `Wear.lay` on each zone | 139 |
| [`BedStream`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedStream.java) | Moles, tags by carrier, enthalpy | 50 |
| [`ReactorDesign`](../../../src/main/java/com/wormzjl/icheme/science/reactor/ReactorDesign.java) | The setup: diameter, `Zone` (set height, catalyst design or none, items), `Distributor` (quench on or off, valve capacity), thermowell heights, `Sets` (outlet pressure, each quench valve's flow set), `Thermowell(zone, depth)`; `checked` names the refused field; `capacityKilograms` (a zone's volume times the bulk density; the loading takes whole items of 100 kg under it) and `filledHeight` take the pellet's bulk density; `standardValveCapacity` (0.5 kg/(s m²)) sizes a quench valve no design sized | 197 |
| [`BedThermo`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedThermo.java) | The only door to properties: `tp`, `ph`, `standardDensity` (the cuts mixed by volume); a flash answers `Phases` or `Refused` | 47 |
| [`Phases`](../../../src/main/java/com/wormzjl/icheme/science/reactor/Phases.java) | A state's liquid and gas moles, densities, viscosities, enthalpy, temperature, pressure; `partialPressure` (`y_i P`) | 42 |
| [`EngineBedThermo`](../../../src/main/java/com/wormzjl/icheme/science/reactor/EngineBedThermo.java) | `BedThermo` on `FluidThermodynamics` (`equilibriumTP`, `equilibriumPH`, the phase accessors); a null, an engine refusal or an aqueous phase is `Refused`; `axis(tags)` the bed's axis on the engine's order | 118 |
| [`Solubility`](../../../src/main/java/com/wormzjl/icheme/science/reactor/Solubility.java) | Korsten and Hoffmann 1996: dissolved hydrogen and hydrogen sulfide (mol/m³) from the gas's partial pressures; a notice above 380 °C or a gravity above 0.97, never a hold; saturation's reference hydrogen | 81 |
| [`BedHydraulics`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedHydraulics.java) | Larachi 1991's gradient and saturation, Al-Dahhan and Dudukovic 1995's wetting; Ergun for one phase; surface tension 0.009 N/m | 73 |
| [`CrackRow`](../../../src/main/java/com/wormzjl/icheme/science/reactor/CrackRow.java) | A cut's crack: the shares to the light compounds and to each cut, and the share kept, summing to 1 to the bit; the hydrogen a kg takes by the carbon balance | 88 |
| [`StangelandKernel`](../../../src/main/java/com/wormzjl/icheme/science/reactor/StangelandKernel.java) | Stangeland 1974's product rows; the cuts' open edges; eq. 4's rate curve (Mohanty's form is in the tests) | 98 |
| [`RateTerms`](../../../src/main/java/com/wormzjl/icheme/science/reactor/RateTerms.java) | The sulfur law's hydrogen terms (plan T13), the Arrhenius factor, a class's rate on a pellet's functions, saturation's equilibrium share, what the oil leaves of cracking's and saturation's sites (`nitrogenInhibition`, read by the march and by `BedBands`); the law check's gas constant 8.314462 | 81 |
| [`WellNumbers`](../../../src/main/java/com/wormzjl/icheme/science/reactor/WellNumbers.java) | The one numbering of thermowells, TI-1 at the bed's top, for the designer, the pages and the channels, and each one's place in the solve's readings | 56 |
| [`CatalystTrial`](../../../src/main/java/com/wormzjl/icheme/science/reactor/CatalystTrial.java) | A design on three standard feeds through a pilot bed, for the shop's Test page ([catalyst.md](catalyst.md)) | 275 |

The three counters `bedSolves`, `bedFlashes` and `bedMarchSteps` are in `science/fluid/diagnostics/SolverDiagnostics`,
recorded by `BedSolve`.

## In the fluid engine (`runtime/fluid`)

A reactor is a cut unit, as a desalter and a boiler are ([runtime-units.md](runtime-units.md)): its vessel is no island
node; each of its four nozzles (`ReactorCut.Nozzle`: FEED, HYDROGEN, QUENCH on the bulk class, EFFLUENT on the liquid
class) ends its line at a port node with an account behind it. The inlets are voids: the feed's and hydrogen's take what
the line gives (the valve fully open while the account has room; the flow is set upstream), the quench's the sum of the
injecting distributors' flow sets, each within its valve. The effluent is a generator at the outlet set.

| Class | Role |
|---|---|
| [`ReactorCut`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ReactorCut.java) | The line side on `LoggedUnitCut` ([runtime-units.md](runtime-units.md)): port pressures (the outlet at its set; the inlets at the set plus the bed's drop, all moved together once one is off by `STEP`, 0.2 bar, given with each slice's plan: `inletPressure`, `PortPlan.pressure`; the drop in force is the port node's pressure over the set, a compile starts from the facts'), the quench valve's plan, its compare once a cycle and its retire once a period, `inletKelvin`, `ahead()`. The logs hold masses, and the effluent's last credit whole, which its outlet's order needs (`older`; `ReactorUnit.Entry`, the objects the saved state holds) |
| [`ReactorOperation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ReactorOperation.java) | The cycle every 100 ticks: takes the inlets times the effluent's room, `BedCycle.step` on the table in force (a compound off its axis passes as it came), debits the inlets, credits the effluent, books what was made (`WorldTopologyLedger.converted`); the bands, a table applying 200 ticks after it was asked, the drop its inlets stand against (`drop`); the catalyst's wear, sulfiding and burn |
| [`ReactorUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ReactorUnit.java) | The facts: four accounts, the zones (catalyst kg, one interned `CatalystDesign`, one `CatalystState`); the state: next cycle, the jobs of the tables in force and in flight, the logs |
| [`ReactorFacts`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ReactorFacts.java) | The units' facts section, optional inside schema 37 |
| [`ShellReactors`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShellReactors.java) | A registration's `FluidDeviceSpec.Reactor` from the shape alone (its quench valves are then the standard ones of its diameter, `Reactor.valveCapacity`), from a sent design, or kept on a refresh |
| [`CatalystDesigns`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/CatalystDesigns.java) | Interns a design by value: one instance a world |

The tables are solved on the workers (`ProcessSolveJobs.ReactorCommand`, `ReactorOperation.solve`), bounded by their own
step count (`BedSolve.BUDGET` checkpoints), not a wall deadline; a refused table keeps the last and says so. The same worker
flashes the table's reference effluent at the outlet, and each converting cycle hands that state to the wall
(`Integrity.unitBooked`). A table applies only to the layout it was solved on: an edit to the layout asks a new one. With
no outlet set the reactor takes nothing (`NO SET PRESSURE`); with no catalyst or no table yet it passes its intake
unconverted and says why, each as a condition of its own (`BedCycle.Condition`). One table is in flight at a time, compared
with the one in force; after a refusal every reason waits `SPACING_TICKS`. A load, an unload, a burn or a changed layout drops
the table (`dropTables`): it was solved on another catalyst. The page is `FluidView.Reactor` (`ViewBuilder.reactorView`), cached data only. A loaded
four-zone reactor keeps 34.9 kB (`ReactorMemoryTest`); a converting cycle allocates about 275 kB on the server thread
(`SolverDiagnostics.reactorCycleBytes`). A cycle is computed whole and checked finite before it books: one that throws or
is not finite passes the intake unconverted (`CYCLE FAILED`), never the tick; a tag the bed's rounding leaves below 0 in the
effluent is raised to 0 and booked as that much less consumed (`ReactorOperation.raised`);
a zone's inlet more than 100 K off its table asks a new one (`INLET SHIFT BOUNDED`). Tests: `ReactorWorldClosureTest` (components, energy and tags close
on the port islands' bookings and the conversions, and the ledger moves by exactly what was made), `ReactorCutTest`
(exact save, facts-only rebuild, beside a desalter), GameTest batch `reactor`.

**Gas alone.** A cycle that takes hydrogen and no oil (cuts under `OIL_SHARE`, 1e-4 of the intake by mass, are the trace a recycled hydrogen carries) runs no table (`gassed`): each zone sulfides on the gas's hydrogen
sulfide or is stripped in its hydrogen, and sinters, at the temperature the gas reaches it at (the quench mixed in under its
distributor). A fresh bed so sulfides before its first oil. The thermowells read those temperatures.

**The catalyst on stream (W3.4 to W3.6).** Each converting cycle steps every zone that holds the table's catalyst by
`Wear.zoneStep` on the table's pass and conditions (kept with the table in force, `Wearing`), over the cycle's process hours
times `8760 / catalyst.yearProcessHours` (config, default 500 h a catalyst year), the oil scaled by the feed taken over the
table's reference feed. Sulfiding takes its hydrogen sulfide and hydrogen from the cycle's gas, zone by zone down the bed,
never more than the gas holds (a sulfiding front; an oxide makes no H2S of its own, so a plant spikes it); its gases and
its heat (from the records' formation enthalpies, `MaterialCatalog.formationEnthalpies`, and `Regeneration.SOLID_HEAT`)
fold into the cycle's one booking. A zone's mass is a fact on the oxide's basis and no wear or burn moves it: the sulfur and
oxygen it holds are the state's. A zone's activity (`Activity.sites`) moving 2 % asks a table. `CATALYST_PLUGGED`:
`Regeneration.plugged` on a zone's state. Tests: `ReactorWearTest`.

**Oxygen in the intake (`Oxidation`).** Oxygen burns what it meets on the catalyst; nothing stops for it. Hydrogen burns
first, then every other fuel in proportion to its oxygen need, whole, to carbon dioxide, water, sulfur dioxide and nitrogen
(a cut with the sulfur and nitrogen it carries). The share converted is first order in the gas's time in the catalyst:
75 % at 250 °C and 22,500 volumes of gas a volume of catalyst an hour (read: a sulfided cobalt-molybdenum catalyst,
Fraunhofer UMSICHT 2022), its activation energy 60 kJ/mol (assumed). A hydrotreater's bed is far longer, so it converts
all of it. The feed's and the hydrogen's oxygen burns at the top and heats the bed's inlet; the quench's burns on the
quench's own hydrogen, and what it brings beyond that burns the bed's stream at the foot (`foot`): the zones under that
distributor do not see that heat (a simplification). The reactor's page names it (`OXYGEN_BURNS`) from a 1 K rise. The
sheet's bed uses the same law. Tests: `OxidationTest`, `ReactorBurnTest`, `TrickleBedUnitTest`.

**The burn (W3.5).** Oxygen the intake's fuels leave over burns the zones' coke and sulfide down the bed
(`Regeneration.burnStep`): the carbon at the `carbon_oxidation` surface steps' rate on
the pellets' outer surface over the catalyst hours, never more than the oxygen the gas still holds, so a cold bed does not
light off and the burn moves down the bed as a front. A zone sinters at its inlet temperature (the node beyond each inlet
port, read at booking: `ReactorCut.inletKelvin`) plus its burn's heat over the gas's ideal-gas heat capacity. A burn cycle
books no wall wear. Where the
oxygen is short, the share of the zone it reaches burns and is mixed with the rest. The zones' temperatures in the burn are the cycle's
readings, and one over its catalyst's limit is an `EXCURSION`. A zone burnt to its end is `Regeneration.burn`'s catalyst (a
chelated preparation standard again). Tests: `ReactorBurnTest`.

**The coke's mass.** Coke is carbon taken from the oil: the cycle that lays it takes its mass from the cuts of the effluent
in proportion to their mass, with the tags they carry, and never more than there is (`ReactorOperation.coked`). A burn gives
that carbon back as carbon dioxide, so neither mints mass. Coke lost another way returns to the oil. Test: `ReactorWearTest`.

**A late table.** A cycle never waits for the worker: with its table late it passes the intake unconverted, and the next
cycle after the table is in converts. Only a table asked again after a load is waited for, so a saved run goes on as it
was. A slow server therefore converts less for the cycles after a large change. Oil that passes unconverted, with the first
table or a late one still out, heats nothing in the bed: the thermowells read the stream that passes (`gasInlets`, `Heated`). Test:
`ReactorOperationTest.aLateTableHoldsNoCycle`.

**Stopped and rebuilt.** A cycle that took no feed and no hydrogen has no readings and wears nothing: the bed holds no heat. A
trace under `ReactorCut.TRACE_KG` a cycle is booked and is no flow, so the reactor counts as stopped.
A changed layout is taken at the next cycle (`ReactorOperation.fit`): new zones empty, a lost zone's catalyst and what a
shortened one has no room for dropped as items, tables on another zone count dropped once.

**Control and the page.** The data socket is on the reactor's service case ([equipment-geometry.md](equipment-geometry.md)). A control loop's quench plan (`ReactorCut.controlPlans`, `REACTOR_QUENCH` handle k+1) replaces
its valve's stored set for the cycle and its tables (`ReactorCut.planned`); the facts keep the stored set. The alarms read
the conditions by name, `NOT_SULFIDED` below a share of 0.9 (`ReactorOperation.SULFIDED_LEVEL`). The page
(`FluidView.Reactor`) carries per zone its design, activity, mouth fill, sulfided and sintered shares, coke, capacity and
inlet temperature; per valve its opening; the bed's inlet and outlet temperatures (the channels `inlet_temperature` and
`outlet_temperature`), the allowed pressure drop (the weakest crush strength), the hydrogen used per kg of feed and
whether the reactor runs, so nothing loads. The player types the outlet set and each valve's flow set on the Controls page
and Apply sends them (`FluidNetwork.reactorSets` refuses a flow past the valve, by its number). A thermowell and a valve carry
one number everywhere, from the top down (`WellNumbers`): the designer, the page, the channels.

## The laws, with their numbers

- **Dissolved gases.** `C = p_i / H`, `H = 22.414e6 / (λ ρ_L)` Pa m³/mol, `λ` eq. 28 (hydrogen, on the temperature and
  the oil's specific gravity: its standard density over 999.016, as the law check reads the 20 °C density) or eq. 29
  (hydrogen sulfide). With no gas phase the liquid holds it all: moles over the liquid's volume.
- **Sulfur terms.** `C_H2^0.45 / (1 + K kS C_H2S (C_ref / C_H2)^0.2)²`, `K` 0.0481 m³/mol at 643.15 K with 2761 J/mol,
  `C_ref` 148.2 mol/m³ (Ma's), `kS` the pellet's metal pair; the records' fields.
- **Hydraulics.** Check 6's two beds: 23.7 and 120 mbar/m, wetting 0.53 and 1 (the fixture's `hydraulics`).
- **Saturation.** `y / (1 − y) = K f²`, a half at 663.15 K and 4 MPa, 62 kJ/mol; capacity the cut records'
  `saturable_hydrogen`. `BedKinetics.saturation`: the first `first_step_share` of the capacity (one ring of two) toward the equilibrium at the
  whole constant, the whole share toward it at `later_steps_rate` of it; one expression, continuous in the share held; each step through the
  pores as the cut's own molecule. On the sites that aromatics, organic nitrogen and the ammonia leave (`RateTerms.nitrogenInhibition`,
  cracking's term). No reverse rate.
- **Cracking.** Stangeland's eq. 4 with the support kernel's `A`, normalised at the record's 638 K cut, times the record's
  constant, the support's cracking activity (catalyst.md), Arrhenius, and `1 / (1 + K (N_org + 0.1 N_NH3))`.
- **The acid path's light end.** What the kernel lands under pentane leaves as the record's `kernel.light_end`: propane 13.7, isobutane 64.0 and n-butane 22.3 %
  by mass (US 10,183,282, Table 14), whatever the temperature. No methane or ethane: those are thermal.
- **What a crack does with the tags** (`BedCycle.crack`). On the acid sites the cut's sulfur, nitrogen, acids and free metals follow its product cuts by mass;
  its resins crack with it and are resins no more; its asphaltenes do not crack there (`Laws.uncracked`) and stay on it with their metals. So no cut holds more
  resins and asphaltenes than itself. By heat (below) the resins stay too: there they have a law of their own (`resin_reaction`, to cores), which a bed does not run.
- **Thermal cracking** (`thermal_cracking`, the drums' and coils' own record; `BedSolve.Thermal`): the rate at the bed's temperature over the time the bed
  holds the oil: the pellets' fresh pores and the void's liquid saturation over the oil's volume flow, on each cut's liquid share. None under the record's
  613 K, in a dry zone or without hydrogen. The gas shares leave saturated (`gas[].saturated`: ethylene's as ethane, propylene's as propane); each molecule
  made takes a mole of hydrogen from the gas and frees `heat_joule_per_mole_hydrogen` (42 kJ), and what the products' formulas hold beyond that is the
  cut's `hydrogen_given`, as in a drum. Resins and asphaltenes do not crack by heat here, nor in a drum; they and the metals stay on the heavy cut.
  In a cycle the acid path cracks a cut first, then heat what is left of it. The rows read the bed's own compounds (`BedTable.COMPOUNDS`), never the olefins:
  a sheet's short list has none.
- **Catalyst in a zone** is a bulk solid counted by mass (`Zone.catalystKilograms`; the owner, 2026-12-12): the bed is
  `kg / (bulk density × area)`, and `checked(design, catalog)` refuses more than the zone's volume holds. Loading whole
  items and the inert rest of a zone are the loading's matter.
- **Acids.** `deoxygenation`: RCOOH + 3 H2 → RCH3 + 2 H2O, first order in the cut's `acid` tag, all on the hydrogenation function, the cut's own
  molecule, dissolved hydrogen to the power 0.2. `Family.products` holds how many molecules a unit leaves as (an atom of sulfur or nitrogen 1, an acid
  group 2), so `BedSolve` and `BedCycle` run the three families on one path (`Family.freesCompound`). `BedTable.COMPOUNDS` holds water: a bed's model
  always knows it, and the water leaves as vapour with the gas.
- **The march.** Sulfur, nitrogen and acid extents as `ln(1 + u)` at 1e-4; each class, each cut's saturation and its cracking on
  the carrier's liquid share at the half-way flash (vapour does not react). For a field without closed-form slopes, as the bed's, `StiffMarch` evaluates it at an accepted
  state and beside it once: the full step, its first half and each try after a rejection share it (`Start`), so a field
  must answer the same for the same state. Cracking in series: a cut's mass present is its
  inlet's, less what cracked, plus what heavier cuts made; the cycle cracks the heaviest cut first. Under 400 steps a zone.

## Tests

`BedFixtureTest` (the fixture's `hydraulics`, `kernel`, `sulfurTerms`, `saturation` capacity, equilibrium, sites and rates, the stated
properties' Henry constants, the kernel's carbon), `BedThermoTest` (the engine's round trip and refusal; the tests'
`FixedBedThermo`), `ReactorDesignTest`. The fixture is read from `science/catalyst`'s resource folder. Part 2:
`FixedPlug` (the law check's fixed scheme, test sources) and `FixedPlugTest` at 1e-9; `BedSolvePlugTest`,
`BedLifeSolveTest` and `BedSolveAnchorsTest` against it and the engine at stated bands; `AcidRemovalTest` (a cool acid bed over its catalyst's life, the pellet's metals,
sulfiding and coke, a diesel's bed); `LightGasTest` (a residue's thermal cracking and its gas, none in a cool diesel bed, the acid path's light end, a sheet's
short list); `BedCycleConservationTest`,
`BedCycleShortageTest`, `BedBandsTest`. `BedMemoryTest` pins what a reactor keeps (primitives, primitive arrays sized by the
zone's entries, shared references; at most 8 kB for four zones); `BedBits` (test sources) prints `BITS` hashes so that a change
that only moves code shows it moved nothing.

**Snapshot:** `1bc97c6aa`, 2026-12-26 (batch 2026-12-25-hydroprocessing-light-gas).
