# Steam generation: water hardness, boiler units, scale and tower control

Status: decided by the owner 2026-12-04: every recommendation of section 7 taken. Ready to build; nothing built.
Refreshed against main 0.40.4 (`c8db37fe0`) on 2026-12-08: the format numbers, the desalter's safety-valve rules, the
generic port sites and the readings.
Decided by the main thread, 2026-12-08, the owner having delegated the night's decisions: Q7 B (section 7.5) and the `hardness_in_water` record taken (section 3.1a). Q8 decided: A.
Third revision (the boiler as a cut unit, no scale kinetics).
Reviewed 2026-12-04 (`STEAM_GENERATION_REVIEW.md`): the laws of section 3.3 are stated in full, premises P1 to P8 are
read, section 7.4 holds the owner questions the review raised, and section 8a holds the detail per work package.

Number labels:
- **[src]** read from a source in section 10;
- **[tab]** typed in from standard steam tables (IAPWS-IF97 values), not computed by the mod;
- **[calc]** computed here from the laws of this plan (scripts in `tmp/steam-research/calc/`, scratch);
- **[cand]** a candidate constant for the owner, calibrated to a stated anchor;
- **[code]** read from the code. **[premise]** a statement about the code not yet read or tested; the work package
  named reads or tests it first.

## 0. The owner's questions (2026-12-04)

1. **How is the steam generator's duty controlled?** The steam side never sets the duty; the heat source does.
   - Fired and electric boilers: the firing follows the steam demand to hold the drum pressure, as a real "boiler
     master" does. The duty is what the header draws, up to the rating. A firing limit handle caps it.
   - Kettle: the process stream sets the heat. Its handles are the tube side's existing bypass control (the main one)
     and the drum pressure: a higher T_sat gives less duty. On a 300 °C stream, 17 bar against 10 bar gives 0.80 of the
     duty [calc]. On a column pumparound, the column sets the duty, and the drum pressure only bounds it.
   - The steam made is the duty over (h_g − h_feed), less what heats the blowdown.
2. **How does superheating work in real plants?** Saturated steam leaves the drum through separators and passes a
   superheater: tubes in the hot flue gas, at the drum's pressure less the coil's drop. Water-tube boilers and heat
   recovery steam generators have one; shell boilers rarely do. In refineries a coil in a fired heater's convection
   section is common. The outlet temperature is held by attemperation (feedwater sprayed between superheater stages) or
   by a flue bypass. A valve that throttles saturated steam gives a few kelvin of superheat (section 1.4). In the mod:
   - the gas turbine's exhaust coil already raises steam and superheats it, to 25 K under the gas [code: `ExhaustCoil`];
   - a fired heater coil or an exchanger acts on any stream's curve, so it should superheat steam too [premise, WP5
     tests one].
   No superheater is built in this batch; the tutorial shows the player how to route the steam through a coil.
3. **Scale touches all equipment. How does it stay cheap and free of holds?** Two models, by where scale matters:
   - in a boiler, where the water is concentrated 27 times, the deposit is a mass, booked by the boiler unit's own
     arithmetic, off every island (section 3.3);
   - on every other water wall, the existing fouling law stays: a resistance with no mass, approached by Kern–Seaton
     over 500 h in steps of 5e-5 m²K/W at the walls' cadence [code]. Its water rows are scaled by the stream's hardness
     against the intake water's. Intake water fouls as today, condensate does not foul, and tower water at 2.5 cycles
     fouls 2.5 times as much (section 3.7).
   Nothing new enters the Newton solve: no solid in an island and no new solver term; the one reaction record proposed
   since (section 3.1a) is an at-once transfer on tags, settled after the solve. The tag pass
   carries two more tags on water islands. A tag has no mass, volume or heat, so no flash, step, certificate or identity
   reads it [code: `solutes-reactions.md`]. A water island with no tagged stock skips the tag pass today; on intake
   water it runs one pass an interval [code: `TagTransport.run`]. WP1 reads the counters `tagPasses`,
   `tagFactorizations` and `tagSolves` (`SolverDiagnostics`) before and after.
4. **The two cooling towers need this control too.** Yes, both kinds (induced draft and natural draft). Today a tower's
   evaporation is booked in the gas scope of the tag pass, so the dissolved tags stay in the basin and concentrate
   without bound [code: `TagTransport`, `VENT, ATMOSPHERE` remove gas only]. Each tower gets a makeup float valve (fixed
   level) and a blowdown valve (TDS target), with the boiler's laws (section 3.8).
5. **Can the kinetics go and the deposition be instant?** Yes.
   - In a drum, precipitation takes seconds to minutes, and the water stays for hours. A drum holding one hour of
     steam at 3.8 % blowdown keeps its water 26 h [calc].
   - With the earlier constants, dropping the kinetics and the sulfate solubility moves the default boiler's blowdown
     from 3.95 to 3.81 % of the steam and its first FOULED from 504 to 491 h [calc]. κ is then 0.015, which puts the
     default back at 505 h.
   - The growth over hundreds of hours stays. It is throughput (the hardness the steam leaves behind), not kinetics.
     On other walls the existing Kern–Seaton time constant stays; without it a new exchanger would be fouled at once.
   - Two of the four paywalled papers are no longer needed. The carbonate boiling paper is read (section 1.3): it
     supports the form, a constant share with no kinetics, and does not set κ's value. The sulfate paper is a second
     check (section 10).
6. **Simplify again, with a boundary cut like the desalter.** Done: the boiler is a unit like the desalter unit
   (section 3.3). The solver sees only kinds it has: fixed boundary nodes at set pressures and the port valve
   [code: `DesalterCut`]. The kettle's tube side keeps its heat law: it reads the boiler as a bath, as it reads a
   pool today [code: `ExchangerRelay.Bath`]. Section 4 lists everything the solver sees; section 5 states what the
   cut gives up.

## 1. The physics

### 1.1 Why boiler water scales

- Natural water carries calcium and magnesium (hardness), bicarbonate, sulfate, chloride, sodium and silica. Steam
  leaves almost pure, so what is not volatile concentrates. The cycles of concentration are CoC = c_boiler / c_feed
  [src 3].
- **Carbonate hardness.** Heat drives CO2 off bicarbonate: Ca(HCO3)2 → CaCO3 + CO2 + H2O. Calcium carbonate has an
  inverse solubility: aragonite's √Ksp falls from 6.8 mg/kg at 25 °C to 2.6 at 100 °C and 0.43 at 180 °C [calc on
  Plummer and Busenberg's Ksp(T) in src 1]. In a boiler it all precipitates. Hard water heated beyond about 50 °C
  scales heat-exchanger walls [src 1].
- **Sulfate hardness.** Above about 40 °C calcium sulfate's solubility falls with temperature. The hemihydrate
  correlation [src 1] gives 0.87 g/kg at 100 °C and 0.108 at 180 °C [calc]. At 27 cycles moderate water holds about
  0.9 g/kg of it, so about 88 % precipitates in a 10 bar drum [calc].
- **Where it deposits.** The hottest water is the layer at the heated wall [src 1]. Boiling concentrates the salts
  under the bubbles by orders of magnitude [src 2]. A deposit forms where the wall's liquid evaporates and leaves its
  solids. Soluble sodium salts dissolve again when the wall rewets.
- **What scale does.** It conducts 0.9 to 2.6 W/mK (carbonate) against about 45 for steel [src 4, 5]. On a wall heated
  by a process stream it lowers the UA. On a fired or electric surface the heat flux is imposed, so the metal runs
  hotter by q''·R_scale; that overheating is what fails boiler tubes [src 3].
- **Blowdown.** The mass balance gives q_BD = q_S f/(b − f) [src 3]. Shell boilers run at 2000 to 3500 ppm of dissolved
  solids. The ASME table gives 3500 ppm up to 20.7 bar, 3000 to 31 bar, 2500 to 41 bar [src 3]. Conductivity is about
  1/0.7 µS/cm per ppm, neutralised [src 3]. High dissolved solids foam; no source gives a quantitative law [src 3].
- **Cooling towers** concentrate the same way: the evaporation leaves pure, and the blowdown sets the cycles.

### 1.2 Duty control in real plants

- **Fired boiler.** A pressure controller on the drum or header sets the firing ("boiler master"); the fuel and air
  follow. Steam leaves through an open stop valve to the header, so the steam rate is the consumers' demand. A plant
  with several boilers shares the load by limits on each firing.
- **Waste-heat boiler and kettle.** The heat is the process's. The steam side takes what it is given at its pressure.
  The duty is held on the process side: a bypass round the bundle on the hot stream, set on its outlet temperature.
- **Pumparound steam generator.** The column's pumparound duty is the column's set point. The steam generator makes
  what that duty gives; its pressure must leave an approach under the draw temperature.

### 1.3 The reference boiler in numbers (the simplified model)

Assumptions:
- feed: moderate water at 105 °C (440 kJ/kg [tab]): hardness 110 mg/kg as CaCO3, dissolved salts 110 mg/kg as NaCl;
- all hardness precipitates at once in the drum; a share κ of the hardness the steam leaves behind stays on the wall,
  the rest is sludge and leaves with the blowdown;
- κ = 0.015 [cand: calibrated so that the default reaches FOULED in about 500 process hours, the same anchor as surface
  coking]. At the default it puts 28 % of the feed's hardness on the wall [calc];
- the heated surface at 40 kW/m² [cand]; scale at 2000 kg/m³ and 1 W/mK [cand, inside the source range]. The code's
  deposit is 1200 kg/m³ and 1 W/mK [code: `FoulingLaw.DEPOSIT_DENSITY`, `DEPOSIT_CONDUCTIVITY`]; the carbonate
  paper's is 2705 kg/m³ and 1.942 W/mK [src 7]. One of the three is chosen in Q3 (section 7.4).

The balance per kg/s of steam (`table2.py`):
- feed F = 1 + B, with B the blowdown; the dissolved salts never deposit: c_D = F f_D / B; the TDS reading is c_D, and B
  is chosen so that it is the target;
- hardness in the drum: F h_f = (B + κ) H, so H = F h_f / (B + κ). The deposit is κ H; the share deposited κ / (B + κ);
- duty Q = (h_g − h_feed) + B (h_f − h_feed); area A = Q / (40 kW/m²);
- hours to FOULED = 0.0005 ρ_s k_s A / (κ H) / 3600.

Every row is [calc].

| Drum | Target TDS mg/kg | CoC | Blowdown % of steam | Duty lost in blowdown % | Sludge in drum g/kg | Hardness deposited % | Process hours to FOULED |
|---|---|---|---|---|---|---|---|
| 10 bar, 180 °C | 1500 | 13.6 | 7.9 | 1.1 | 1.3 | 16 | 867 |
| 10 bar | 2500 | 22.7 | 4.6 | 0.6 | 1.9 | 25 | 577 |
| 10 bar | **3000** | **27.3** | **3.8** | **0.5** | **2.2** | **28** | **505** |
| 10 bar | 3500 | 31.8 | 3.2 | 0.5 | 2.4 | 32 | 454 |
| 17 bar, 204 °C | 3000 | 27.3 | 3.8 | 0.7 | 2.2 | 28 | 510 |
| 10 bar, 80 % condensate returned | 3000 | 136 | 0.7 | 0.1 | 1.0 | 67 | 1094 |

- A lower target costs blowdown water and heat, and buys slower scaling.
- Returning condensate cuts the blowdown five times and doubles the time to FOULED.
- Hardness precipitates, so the TDS reading is the soluble salts. The controller runs at high cycles, and the sludge it
  cannot see grows with them, as in real boilers; that is why softening exists.

**κ against the carbonate boiling paper** [src 7; calc `kappa_review.py`; the review has the table]:
- κ 0.015 lays 5.5e-7 kg/m²s on the wall. The paper measured 5e-6 to 2.6e-5 kg/m²s, 10 to 50 times more, with all
  690 mg/L of its hardness dissolved, a surface at 105 to 120 °C and about 210 kW/m². Its boiling zones kept 0.4 of
  the hardness their bubbles' water left behind.
- Its rate constant, K_r = 9.8e11 exp(−122150 / RT) m⁴/(kg s) [src 7], is 550 times larger at a drum's wall (188 °C)
  than at 110 °C. Above 8 mg/L of dissolved hardness the rate exceeds all the hardness the feed brings. The deposit
  is limited by supply, not by rate: a constant share is the right form, and no kinetics are needed (S1).
- The paper does not set the share. It allows from 3.5e-5 (only calcium dissolved at saturation deposits) to 1 (all
  the feed's hardness deposits: FOULED after 143 h). κ stays a calibration [cand].
- Validity: the paper's surfaces are 70 K colder than a drum's wall, its boiling is subcooled in a flow of 0.6 to
  1.8 m/s, its hardness is all dissolved and its runs last 10 h. Only the linear growth and the supply limit carry
  over to a drum.

### 1.4 Pressure and temperature

- The drum holds water and steam at saturation: 4.5 bar 148 °C, 10 bar 180 °C, 17 bar 204 °C [tab]. Its stored energy
  is its thermal inertia: when the draw jumps, the pressure falls and the water flashes.
- Saturated steam throttled to a lower pressure keeps its enthalpy. Below about 30 bar h_g rises with pressure, so the
  throttled steam is superheated: 17 bar saturated steam (2795 kJ/kg) reaches about 170 °C at 4.5 bar, against 148 °C
  saturation [tab, ±5 K]. Above about 30 bar the throttle can leave it wet.
- A process heat source must stand above T_sat; a kettle's duty falls as its drum pressure rises. With no pressure
  control a kettle's drum limits itself: it rises until T_sat nears the tube stream's temperature, about 86 bar for a
  300 °C stream [tab]. A fired drum has no such limit.
- `MachineDuty.Steam` classes are superheated [code]: LP 4.5 bar 200 °C (52 K over saturation), MP 17 bar 300 °C (96 K).
  An MP turbine on saturated 17 bar steam gives about 236 kJ/kg to 4.5 bar and ends about 9 % wet; from 300 °C it gives
  about 282 kJ/kg: 16 % less work [tab, approximate]. Superheat comes from existing coils (section 0, question 2).

## 2. What the mod does today

- **Water from Minecraft is pure.** The water rule (`data/icheme/icheme/fluid_conversion/minecraft/water.json`) gives
  `{"Water": 1}` with no contents; the converter and the liquid hopper use it. The world water intake
  (`Placement.waterIntake`) takes `FluidDeviceSpec.water`'s pure Water at 298.15 K and states no contents [code].
  `Converters` has no contents path [code].
- **Water tags.** Only the crude unit's tags ride water today (`salt`, `ammonium`, `caustic`, `hydrolysable_chloride`)
  [code]. Dissolved tags move with a stream's liquid only. A `VENT` or `ATMOSPHERE` boundary removes tags in the gas
  scope only [code: `TagTransport`].
- **Water-side fouling is a placeholder.** `FoulingLaw.asymptote` gives half the TEMA anchor: 0.000175 m²K/W for water
  at or below 50 °C and 0.00035 above, keyed on the side's node state (the stream), not the wall; approached by
  Kern–Seaton over `fouling.asymptoteProcessHours` (500); a resistance with no mass [code]. A side whose hotter end
  holds no liquid water has an end value of 0: a coil that boils dry does not foul today [code: `FoulingLaw.asymptote`].
- **The desalter unit** is the cut this plan copies [code: `DesalterCut`, `DesalterOperation`]:
  - its vessel is no node of any island; each nozzle's line ends at a fixed boundary node with an account;
  - an inlet's node is a void whose planned valve takes into its account; an outlet's node is a generator that gives its
    account into the line, each cycle's credit flat over the next cycle; a full downstream shuts what feeds it (`room`);
  - a port node stands at its vessel's set pressure, compiled from the registration: a fact, not a live pressure;
  - an outlet's plan states its stream by enthalpy per mole (`PortPlan.enthalpy`), with its tags;
  - the cycle runs every 100 ticks of committed time, arithmetic on the server thread; mass, components, tags and
    energy are exact by construction.
- **The exhaust coil** (`ExhaustCoil`): one heat side whose heat comes from outside, booked as its `HEAT` boundary, its
  gas a slice input from the turbine [code]. The review found a closer precedent for the kettle's tube side: the pool's
  bath read (next line).
- **The kettle.** Tubes form a heat side; the shell is a vessel with a `Pool` on its own island [code]. The tube side
  reads the pool as a bath, its temperature and its film (`ExchangerRelay.Partner.pool`, `Bath`), and a unit can
  answer a side's read (`IslandCoordinator.Ports.heatRead`, as a running column does) [code].
- **The batch still's heaters** `SOLID`, `LIQUID`, `ELECTRIC`, with alarms NO FUEL, NO POWER, OVERHEAT, BOIL DRY; a coal
  item is 1600 burn ticks × 1.45e6 J = 2.32 GJ (`joulesPerBurnTick`) [code].
- **Cooling towers** (`INDUCED_DRAFT_COOLING_TOWER`, `NATURAL_DRAFT_COOLING_TOWER`) are open reservoirs on the island; the
  fill's exchange is in the Newton residual and its evaporation an `ATMOSPHERE` boundary; return and makeup share one
  inlet; no float valve; basin depth 4/3 m [code: `cooling-towers.md`].
- **Column pumparounds.** The cooler is an exchanger only; the column owes the duty to the utility side outside
  (`utilitySides`: an outside side whose partner is inside) [code].
- **Planned mass valves** exist: the converter's per slice, the blanketing valve per step, the prime mover's fuel valve
  per slice (`ValveSource.CONVERTER`, `BLANKET`, `ENGINE`) [code]. Each is carried by a device of its own (a fixed
  port node or a void), or planned inside the interval solver (the blanket). The desalter's nozzles carry the port
  valve (`ControlValve.port()`), planned through `PortPlan` [code].

## 3. Design

### 3.1 Water tags (data)

Two new `solutes` records, carrier `water`, class `dissolved`, distribution `profile`, default 0, no identity:

| Id | What | Basis | Unit shown |
|---|---|---|---|
| `hardness` | calcium and magnesium with their bicarbonate (carbonate hardness), dissolved or as sludge | as CaCO3, 0.10009 kg/mol | mg/kg |
| `dissolved_salts` | the neutral rest: sodium chloride and sulfate | as NaCl, 0.05844 kg/mol | mg/kg |

- Record fields, as `salt.json` [code]: `schema_version` 1, `id`, `revision`, `source`, `carriers` (`water`), `class`,
  `stranded` (`water`), `molar_mass_kg_per_mol`, `distribution`, and `maximum_per_kg_carrier`, which the catalog
  requires in (0, 1]: 0.05 [cand], the most a stated content may be.
- Readings per kg of the stock's liquid water: each tag; TDS = hardness + dissolved salts + 1.648 times the chlorine
  of the crude unit's `salt` and `hydrolysable_chloride` on the water, the free water's salt row today [code:
  `StockContents`]. Both tags count kg of chlorine (0.035453 kg/mol) [code]; 1.648 is NaCl over Cl [calc], so desalter
  brine reads true. (The second tag made explicit on 2026-12-08, section 3.13.) Conductivity = TDS/0.7 µS/cm,
  display only.
- A boiler's blowdown carries its sludge as `hardness`: the tag means hardness in any form. Its TDS reading then counts
  only `dissolved_salts` and `salt` (the unit states that its hardness is precipitated). The pH counts all of it
  (section 3.1a).
- Both are stranded `water`: in a vessel whose water holds no liquid, a dissolved tag with no target stays where it is
  [code: `TagTransport.strand`].
- No sludge tag, no carbonate and sulfate split (S1).

### 3.1a The water's pH and acid neutralisation (owner, 2026-12-08)

The owner asked for hardness in the pH ("Yes, write it") and to think about acid neutralisation as a reaction
package. The pH law below has the owner's yes. The reaction record was taken by the main thread, 2026-12-08, the owner having delegated the night's decisions; no CO2 made rides
on it.

**The pH law: hardness as bicarbonate, closed.**
- Hardness is carbonate hardness: 2 eq of alkalinity (HCO3-) per mol of the tag, as CaCO3 [cand].
- The water keeps its own carbonate (a closed system): its dissolved inorganic carbon equals its alkalinity. Today's
  netting comes first (`Speciation.acidSidePh`: the caustic, then the ammonia up to the acid); `s` is the net strong
  base it leaves (negative for acid), `A_lk` the alkalinity, both per kg of water. The pH solves
  `h + A_lk + s - Kw/h - A_lk (K1 h + 2 K1 K2)/(h^2 + K1 h + K1 K2) = 0`. The left side rises with `h`, so there is one
  root: bisection on pH from -2 to 15, 80 halvings, as `Speciation.solve` does. At zero alkalinity the law keeps
  today's closed form, so a water without hardness reads exactly as before.
- K1 and K2 from PHREEQC's database (`phreeqc.dat`, USGS, public domain; Plummer and Busenberg 1982), read
  2026-12-08 from `usgs-coupled/phreeqc3`: `log K = A1 + A2 T + A3/T + A4 log10 T + A5/T^2`, with
  - CO3-2 + H+ = HCO3-: 107.8871, 0.03252849, -5151.79, -38.92561, 563713.9 (log_k 10.329); pK2 is its log K;
  - CO3-2 + 2 H+ = CO2 + H2O: 464.1965, 0.09344813, -26986.16, -165.75951, 2248628.9 (log_k 16.681); pK1 is its
    log K less pK2.

  One slope would not do: pK1 is least near 50 °C, and one slope from 25 °C gives 5.81 at 180 °C against 7.04
  [calc]. So the constants stay in code beside the law, not in an ionisation record: that record has one slope, and a
  CO2 record would enrol CO2 as a volatile acid in `SoluteExchange` and `TopSplit` wherever it meets water.
- Kw is the mod's (`water_ionisation`, one slope), as the law receives it today. Molality, no activity, as today.

| Water, per kg | Today, 25 °C | The law, 25 °C | 80 °C | 180 °C |
|---|---|---|---|---|
| pure | 7.00 | 7.00 | 6.24 | 5.33 |
| hardness 1 mg | 7.00 | 7.80 | 7.02 | 5.95 |
| hardness 110 mg | 7.00 | 8.32 | 7.99 | 7.45 |
| hardness 3000 mg (a drum; a tower at any cycles) | 7.00 | 8.34 | 8.22 | 8.21 |

- With 110 mg/kg hardness at 25 °C [calc, `ph2.py`]: hydrogen chloride 10, 50, 80, 100 and 200 mg/kg read 7.19,
  6.13, 4.54, 3.26 and 2.48 (today 3.56, 2.86, 2.66, 2.56, 2.26); sodium hydroxide 10 and 88 mg/kg read 9.39 and
  10.77 (today 10.40 and 11.34: the carbonate buffers the caustic too).
- **Which hardness counts:** the tag in any form, a drum's sludge too, unlike the TDS (section 3.1). Without it a hot
  drum would read the mod's neutral pH, 5.33 at 180 °C, under the acid chloride onset (Q7). A drum and its blowdown
  read about 8.2 to 8.3; real drum water reads higher, its CO2 having left with the steam (later). Open to veto, and
  revisited with Q7: if the attack comes to need acid (Q7 B), the pH can count only the dissolved hardness, as the TDS
  does.
- **Where it is read:** one law for the reading and the wall (owner, 2026-11-18: "Keep wall's pH"):
  - the reading: `StockContents.of`, the Free water group's pH;
  - the wall: `CorrosionStandard.digest`, through `StockDigest` (its `Indices` gain the hardness; built in
    `Integrity.digest`, about line 996) and through `ColumnParts`' products [premise: whether a column's products
    carry hardness; 0 where none does]. A sheet's Materials tab reads `StockDigest` too;
  - a boiler's drum, a cut unit: its wall through `Integrity.unitBooked` (section 3.3, cycle step 8); WP3 passes the
    drum's hardness there.
  - `Speciation.solve` (`SoluteExchange`, `TopSplit`) is untouched: a column's own sour-water pH ignores hardness,
    which is not volatile.
- **What moves:** only the acid chloride attack, the one law that reads the pH (at pH 5.5 or below) [code:
  `CorrosionLaw`]. With 110 mg/kg hardness, at the law's reference temperature [calc]: 10 mg/kg HCl from 0.87 to
  0 mm/y, 100 mg/kg from 1.94 to 1.11, 200 mg/kg from 2.48 to 2.07. No unit test's reference moves: none carries
  hardness. A test world that takes intake water may: `chloride_hydrolysis` puts `acid_chloride` on the water at
  393 K and above (vessel, heat side and column bottom sites) [code], and a desalter's wash water will carry hardness
  [premise: WP1 reads the desalter test worlds first; the batch review states the references that move].
- **Limits:** carbonate hardness only; closed, so a tower basin reads 8.34 at every cycle (real untreated towers run
  8.5 at 1 cycle to 9.2 at 5; the air's-CO2 form gives that, but it makes pure water read 5.60 and a basin differ from
  its own outlet pipe, so it is not taken); no CO2 into the steam (later).

**Acid neutralisation as a reaction record (the owner's reaction package).** The mod already neutralises acid this
way: `caustic_in_water` is an at-once `transfer` in which hydrogen chloride and caustic in free water make salt
[code]. Hardness gets the same:
- new `materials/reactions/hardness_in_water.json`, revision `hardness_in_water-r1`:
  - uses `acid_chloride` 1 and `hardness` 1.41159 (kg as CaCO3 per kg of chlorine: 2 HCl per CaCO3, 0.10009/2
    over 0.035453);
  - makes `salt` 1, placement `same` (the chloride stays as dissolved calcium chloride; the `salt` tag counts
    chlorine);
  - law `transfer`, `at_once` true; window `free_water` required; sites `vessel`, `heat_side`, `column_bottom`;
    enthalpy `none`.
  - `acid_chloride` is the first used tag on purpose: a record applies only where its first used tag is held [code:
    `Reactions.applies`], so a water island with no acid takes no at-once term, and the tag pass's counters stay as
    WP1 expects.
- **Order:** at-once records settle at a vessel after each solve, in the catalog's order, which is by id [code:
  `MaterialCatalog.reactions`, `Reactions`]. `caustic_in_water` sorts first, so the stronger base takes the acid
  first, as in water.
- **Effects:**
  - the acid leaves the books at the first vessel, so walls downstream see none;
  - the hardness it took no longer scales: acid dosed into a tower basin lowers its fouling (the real reason towers
    are dosed), while an excess brings the acid chloride attack back (the real trade-off);
  - the TDS rises 0.237 kg per kg of chlorine (1.648 of salt in, 1.41159 of hardness out), and the blowdown law
    counts the salt (section 3.3).
- **No CO2 made** [cand]: the 1.24 kg per kg of chlorine neutralised stays off the books, as `caustic_in_water`'s
  water does. At a vessel it would leave with the gas. Making it (`carbon_dioxide_account`, which settles into
  CarbonDioxide at the next interval) rests on a premise not read: that a water stock with 100 mg/kg of CO2 stays one
  liquid phase.
- Between the mixing point and the first vessel the pH law buffers the walls (6.13 for 50 mg/kg HCl on 110 mg/kg
  hardness). At the vessel the acid is gone and the water reads 8.3 from the hardness left: the degassed limit.
- No code: the record and its tests.

**A pre-existing finding (owner question Q7).** The acid chloride law keys on the pH alone, and the mod's Kw has one
slope. So neutral water reads under the 5.5 onset above 157 °C: 5.33 at 180 °C, 4.90 at 250 °C, where PHREEQC's
analytic Kw gives 5.71 and 5.63 [calc]. A wet stock above 157 °C with no acid at all then draws acid chloride attack:
0.42 mm/y on carbon steel at 180 °C, 0.59 at 250 °C [calc from the law]. [read: `CorrosionStandard.digest` sets
`wet` where the aqueous phase is above a trace and then computes its pH; `CorrosionLaw`'s ACID_CHLORIDE case; not
run: whether a condensing steam side's liquid counts as aqueous.] The boiler's drum and every steam condensate side stand in that range.

### 3.2 Moderate water from Minecraft

- The water rule's `to_icheme` gets a new append-only field `contents`: hardness 110, dissolved salts 110 mg/kg
  (USGS "moderately hard" is 61 to 120 as CaCO3 [src 6]). The intake's registration (`Placement.waterIntake`) states
  the same through the spec's existing `contents` field; `FluidDeviceSpec.water()` stays pure, since other callers
  share it [code]. An intake placed before the batch keeps pure water until it is placed again: its spec is a fact.
- `Converters` and the hopper get a contents path for their fill (WP1).
- Water made by combustion or reaction stays pure; an untagged stock holds the default 0.
- The reverse conversion books the tags at the boundary, as every tag that leaves is booked.

### 3.3 The boiler unit (the cut)

A boiler's drum is no node of any island. It is a unit with its own contents, cycled like the desalter unit. A kettle
in steam service and the shell boiler are both boiler units; they differ only in their heat source.

Corrected at the build (WP3, `BUILD_REVIEW.md` WP3 items (a) to (d)): the capacity on the model's own liquid enthalpy
at 105 °C, the firing counted above the drum's marginal energy at its set, the steam port's rate held from its last
credit, and the level law pairing the level's change with the cycle's own feed. Where the laws below differ, the code
and that review stand.

```
  feed island                 boiler unit (no island node)                 steam island
  pump ──► valve ──► [void]   ┌──────────────────────────────┐   [gen] ──► steam header
           port valve   │     │  drum: water, energy, tags,  │     ▲      (delivery pressure,
                        └────►│  scale; level, blowdown and  │─────┘       h_g of the drum)
                     account  │  firing laws; cycle 100 ticks│  account
  fuel island                 │                              │                blowdown line
  fuel ──► valve ──► [void] ─►│  heat in: firing, or the     │─────► [gen] ──► outfall / flash
           port valve         │  kettle tube side's heat     │  account
                              └──────────────────────────────┘
                                     ▲ heat in transit from the kettle's tube side (process island)
```

**Nozzles and port nodes.** Each line ends at one fixed boundary node with an account. Every nozzle carries the port
valve (`ControlValve.port()`), which the unit plans through `PortPlan`, as the desalter's nozzles do [code]. No new
valve source.

| Nozzle | Node | Pressure (a fact) | What flows |
|---|---|---|---|
| FEEDWATER | void | `P_high`, 1.1 times the stored drum set (Pressures, below) | the feed into its account, at the level law's target |
| STEAM | generator | the delivery pressure (a player setting) | the steam account, stated by enthalpy |
| BLOWDOWN | generator | the delivery pressure | the blowdown account: drum liquid with its tags and solids, by enthalpy (it flashes in the line, as real blowdown does) |
| FUEL (fuel heater) | void | 1.5 bar absolute [cand] | the fuel the firing asks, into its account; the cycle burns it |

- The steam port's pressure is the built-in steam valve: the drum stands at its own pressure inside the unit, and the
  network sees the steam throttled to the delivery pressure.
- A port's pressure is compiled from the registration. It moves only with a registration revision, never with a
  control plan [code: `DesalterCut.boundaries`, `PassiveStepSolver.ports`].
- **Sets a safety valve refuses** (main since 0.40.0, owner decision D7 of the Codex GUI and runtime review): the
  desalter's port nodes stand at `DesalterCut.storedSet(spec)`, the stored set unless a fitted safety valve refuses it
  (`FluidDeviceSpec.setRefused`: a set at or above the valve's set). A refused stored set leaves the ports at the
  ambient, so the unit takes nothing and its cycle names why (`DesalterCut.pressureRefusal`); a controller's refused
  plan leaves the stored set in force [code]. A boiler's drum set takes the same rule where a valve is fitted (the
  next bullets).
- **A fitted safety valve.** A player can fit one on any closed vessel (`Placement.reliefValve`: a `RESERVOIR`, not a
  burner, not open, with ports; its outlet a `RELIEF` port) [code], so a boiler's shell takes one with no layout change.
  On a cut desalter it is its own boundary node (`DesalterCut.reliefPort`, an identity range apart from the four
  accounts) at the stored set, behind a `PressureValve` at the valve's set: a closed branch that passes nothing [code:
  `DesalterCut.boundaries`; `PhysicalFluidTopology.cutConnection`, `guards` and `unitVessel`]. The boiler's compiles
  the same way (WP3 step 3). The drum's own pressure is no node, so the valve cannot see it: overpressure stays
  DRUM_PRESSURE_HIGH with the heat cut (Q2 for a kettle; the firing at 0 for a fired drum).
- **The safety valve stays an optional accessory** (owner, 2026-12-08). The boiler adds no relief nozzle and needs
  none, and nothing in the boiler's laws reads a valve: `P_high` (Pressures, below) is the boiler's own. A fitted
  valve keeps the accessory's existing rules, which read the vessel's set through `FluidDeviceSpec.controlPressure()`,
  the desalter's alone [code]:
  - `Placement.fittedRelief`: a valve starts at the larger of the ambient plus 3 bar and 1.1 times the set;
  - `reliefTakes` and `FluidNetwork`'s valve edit: a valve at or below the set is refused;
  - `FluidNetwork`'s set edit (D7): a set at or above the valve's set is refused.

  On a boiler these read no set, so a default valve would stand at about 4 bar and refuse a 10 bar drum's set. WP3
  gives them the boiler's drum set through a new `FluidDeviceSpec.pressureSet()`: the desalter's control set, else
  the boiler's stored drum set. A default valve then stands at 1.1 times the drum set, which is `P_high`.
  `controlPressure()` stays the desalter's: it also switches on the desalter's own controls (`desalterControls()` and
  the desalter's edit path in `FluidNetwork`).
  - A valve set between the drum set and `P_high` never lifts, since the drum is no node (the desalter's valve never
    lifts either [code: `DesalterCut.boundaries`]). The drum still stops at `P_high` (DRUM_PRESSURE_HIGH, Q2).
  - Above a 92 bar drum set no valve fits at its default (1.1 times the set passes `FluidDeviceSpec.MAX_RELIEF`,
    101 bar); the boiler runs without one.
- The throttle superheats only from a drum well above its delivery pressure: 17 bar to 4.5 bar gives 22 K (section
  1.4); 0.2 bar at 10 bar gives 0.26 K [tab].
- The feed pump must reach `P_high`, whatever the drum's pressure is.

**The drum's state.** The contents are water (kg, liquid and vapour together), internal energy on the network's datum,
tags and inert solids. The volume and the heated area are design facts.
- The properties are the network model's: a table per model of the saturation pressure and each saturated phase's
  volume, energy and enthalpy per kg, on a temperature grid from 273.16 K to saturation at 133 bar,
  1.2 times the highest `P_high` (1.1 times `EquipmentShape.MAX_OPERATING_PRESSURE`, 101 bar). It is built once on a worker from the model's own flash and cached per whole model, as the cooling tower's
  calibration is [code: `TowerTransfer.calibration`]. [premise: the model's call for one saturated phase's properties;
  WP3 reads `NetworkWater` first.]
- **Closure.** With v the volume over the water and u the energy over the water, the pressure is where
  u_f + x (u_g − u_f) = u, with x = (v − v_f)/(v_g − v_f): a bisection on the table. The temperature is T_sat; the
  liquid's volume is the water times (1 − x) v_f.
- Energy stays exact because the unit debits the very enthalpies it states at its ports; the table's error shows only
  in the drum's pressure and temperature, as the desalter table's lag does.
- A cold drum stands under the atmosphere (3.2 kPa at 25 °C [tab]): the unit holds no air. An empty drum has no state.

**The cycle** (every 100 ticks of committed time, 20 process seconds at the default time factor; once the nozzles'
islands have booked through its tick; arithmetic on the server thread):
1. Take the feed account, whole, into the drum: water, tags, solids, enthalpy. A compound that is not water: Q6.
2. Add the heat. Fired and electric: the firing planned at the last cycle, at most what the fuel account, the store
   or the burning item gives. Kettle: the exchanger's heat in transit due at the tick (section 3.4).
3. Close the drum.
4. Release steam by the steam law, into the steam account, at the stated enthalpy (Q1).
5. Scale: of the hardness the released steam leaves behind, κ H per kg of steam, at most the hardness the drum holds,
   moves from the drum's tags to the scale. The rest stays as sludge in the drum water.
6. Blow down by the blowdown law, into the blowdown account: drum liquid at h_f with its share of every tag and solid.
   That share is `DesalterOperation` step 7's per-draw rule (`held × min(1, fractions[AQ])`, main since 0.40.2) where
   all the drum's liquid is aqueous: the blowdown's water over the drum's liquid water. The steam draws no aqueous
   phase and takes no dissolved tag, as the desalter's oil outlet takes none. The desalter's two outlets draw from the
   phases as they stood before either drew (0.40.3); the boiler keeps its order (release, scale, blowdown) on purpose:
   the release changes the drum, and the blowdown carries the water the release left.
7. Plan the next cycle: the feed target, the firing, the fuel target.
8. Hand the wall the drum's state and the mid-wall metal temperature `T_mid` (`Integrity.unitBooked`), with the
   drum's hardness for the pH (section 3.1a).

**Laws** (dead-beat on the unit's own contents; no PID). C is one cycle in process seconds.
- **Capacity** `S_cap`: the rating times the firing limit, over (h_g − 440 kJ/kg). A kettle's rating is its heated area
  times 40 kW/m² [cand].
- **Steam release.** The floor is the delivery pressure for a fired or electric drum, and the drum's set for a kettle
  (a back-pressure). Each cycle the release is the lesser of two amounts:
  - what tops the steam account up to 2 C `S_cap`;
  - the steam whose release takes the drum down to its floor. It is found by bisection on the closure: a release δ at
    h_g leaves the water less δ and the energy less δ h_g. The drum flashes, so the release is not bounded by the
    vapour the drum holds: one cycle of rated steam is 29 kg at 5 t/h, and the drum holds about 17 kg of vapour [calc].

  Below its floor a drum releases nothing. The port's plan asks the account over 2 C, never more than the account over
  the slice (`PortAccounts.TAKE_MARGIN`). So the steam port is a pressure source up to the capacity: its valve stands
  open while the header takes less, and the header stands at the delivery pressure less the line's loss.
- **A header that takes less** leaves the account full [code: an account is debited only by what its island booked].
  The release stops. A fired drum rises above its set, and the firing falls to 0 within a cycle. A kettle: Q2.
- **Firing** (fired, electric): `Q = clamp(Σ out h − Σ in h + (U*(P_set) − U)/τ, 0, rating × limit)`. The sums are the
  last cycle's credits and takes over C. U* is the drum's energy at its present water and its set pressure. τ is 2 C.
  The firing holds the drum at its set. The energy between the set and the floor is the reserve a load step draws on:
  0.2 bar of a 5 t/h drum is 20 MJ, or 10 kg of steam [calc].
- **Level:** the feed target is `InventoryControl.target` on the drum's liquid volume to its fixed level: the balance
  flow plus the error over the horizon, at most 2 `S_cap` [cand]. Without that bound an empty 5 t/h drum asks 150 kg/s
  [calc]. The level is a design fact with no handle: a kettle's bundle top plus 0.1 of the shell's diameter; a shell
  boiler's 0.65 of its diameter (0.69 of its volume [calc]).
- **Blowdown:** the same law on the dissolved salts the drum holds, T in kg (`dissolved_salts` plus 1.648 times the
  chlorine of `salt` and `hydrolysable_chloride`). With c = T over the liquid water and c_t the target: the tag flow is
  `InventoryControl.target(T, c_t × liquid water, mean tag flow, previous T, elapsed, horizon, outlet)`, and B is that
  flow over c, from 0 to `B_max` (0.1 `S_cap` [cand]). It needs neither the feed's TDS nor the steam rate, so the towers
  use it unchanged (section 3.8). At steady state it is `S f/(b − f)`. It is 0 below the target, so a start needs no
  clamp. Default target 3000 mg/kg (about 4300 µS/cm), inside the ASME and ABMA bands up to 30 bar and the shell boiler
  range [src 3]; the player sets 500 to 5000.
- **Blowdown stops** below the delivery pressure (a cold drum cannot blow down), and while its account holds more
  than 2 C `B_max` (BLOWDOWN_HELD).
- **Pressures.** The mod has no design pressure (owner, 2026-12-08); the design pressure and temperature package
  will add one.
  - The delivery pressure: a player setting (a fact; a change recompiles the port, as the desalter's set does).
  - The drum's set `P_drum,set`: a player setting from the delivery pressure plus 0.2 bar to
    `EquipmentShape.MAX_OPERATING_PRESSURE` (101 bar, the desalter's operating range) [code]. It is also a handle,
    which a controller may lower but never raise above the stored set [cand].
  - `P_high`, 1.1 times the stored drum set [cand; the factor of the safety valve's default, `Placement.fittedRelief`]:
    the feedwater port's pressure, DRUM_PRESSURE_HIGH, and the pressure above which a kettle takes no heat (Q2). A
    fact: it moves only with the stored set.

The laws on a 5 t/h boiler with a 10 m³ drum, delivery 10 bar, header at 60 %, then 100 %, then shut [calc,
`drum_cycle.py`]:

| Floor | Set | Drum at 60 % | Step to 100 % | Header shut |
|---|---|---|---|---|
| delivery + 0.2 bar | delivery + 0.2 bar | never starts: firing 0, steam 0 | – | – |
| delivery | delivery + 0.2 bar | 10.20 bar | followed in the same cycle; header 9.87 bar, drum 10.00 bar at the lowest | drum peaks at 10.70 bar; firing 0 |
| delivery | delivery + 1.0 bar | 11.00 bar | the same; drum 10.77 bar at the lowest | drum peaks at 11.53 bar; firing 0 |

- The first row is why the floor is the delivery pressure and not the set.
- The peak is one cycle of firing with no outlet: 0.5 bar on this drum. At the 4.5, 10 and 17 bar classes a shut
  header peaks 4 to 6 % above the set, inside `P_high` [calc: `drum_shut.py`].
- A horizon of 1, 2 or 4 cycles gives the same rows.

**Start-up, shutdown and unpiped nozzles:**
- An empty drum takes feed at 2 `S_cap`: the 5 t/h drum fills in about 40 process minutes [calc]. The firing starts
  above the low-low level (half the level's volume [cand]).
- Cold water reaches the set after 75 cycles at full firing (25 process minutes) [calc]. The water swells 11 %, so the
  feed stands at 0 until the level returns.
- With the firing limit at 0 the steam goes on down to the floor and stops. There is no heat loss law: the drum keeps
  its state (section 7.3).
- FEEDWATER unpiped: LEVEL_LOW, then BOIL_DRY cuts the firing. STEAM unpiped: the account fills and the release stops.
  BLOWDOWN unpiped: HIGH_TDS and BLOWDOWN_HELD. FUEL unpiped: NO_FUEL.

**Scale and its effects:**
- The scale is a holding of the unit: kg of the `hardness` tag on the wall. It is counted with the unit's holdings in
  the world's tag totals, so nothing leaves the ledger until a cleaning removes it. [premise: the ledger's door for a
  unit's tag removal; WP3 reads `WorldTopologyLedger.removeDesalter` first.]
- The load is the scale over the heated area; R = load/(ρ_s k_s) (Q3), in steps of 5e-5.
- **Three temperatures.** Along the heat path, the bulk water (the drum's T_sat, the one temperature the unit holds),
  the surface where the water meets the scale, and the metal differ by the heat flux times each layer's resistance.
  The example is a furnace tube at 10 bar with R 0.0005 [calc]:

  ```
    flue gas         steel wall        scale     boiling film     drum water
                   ┃▓▓▓▓▓▓▓▓▓▓▓▓┃░░░░░░░░┃  ~ ~ ~ ~ ~ ┃
                   ┃            ┃        ┃            ┃      bulk
   T_fire 387 °C ──┘ T_mid 353 ─┘ T_m 320 ┘  T_s 220 ──┘      T_sat 180 °C
   ◄──────────── heat flux q'' = 200 kW/m² ─────────────────────────
  ```

  - surface: `T_s = T_sat + q''/h_boil` (the boiling film);
  - metal under the scale: `T_m = T_s + q'' R`;
  - mid-wall: `T_mid = T_m + q'' t/(2 k_w)`; fire side: `T_fire = T_m + q'' t/k_w`, with t the wall's thickness and k_w
    its conductivity, design facts.
- **Overheating is judged on the mid-wall metal** (S6): `T_mid = T_sat + q''_peak (1/h_boil + R + t/(2 k_w))`.
  q''_peak 200 kW/m² (furnace tube) or 100 (element) [cand]; h_boil 5000 W/m²K [cand]; a furnace tube 15 mm of carbon
  steel at 45 W/mK [cand; k from src 4, 5]; an element sheath 1 mm at 15 W/mK [cand].
  - Furnace tube at 10 bar: 253 °C clean, 353 °C at R 0.0005, carbon steel's 540 °C [code: `Metallurgy`] at R 0.00143,
    653 °C at the cap 0.002 [calc]. Without the steel's own drop (the last revision), 540 °C came at R 0.0016.
  - Element at 100 kW/m²: 203 °C clean, 403 °C at the cap [calc]. Scale alone never takes it to 540 °C under these
    candidates; its limit is its sheath alloy's.
- The overheating law (M8) reads a node's temperature, which for a unit is T_sat [code: `CorrosionLaw.inside`]. So
  `Integrity.unitBooked` takes `T_mid` as one more argument, and the wall's inside rate is the larger of the digest's
  rate and `CorrosionLaw.overheating(metal, T_mid)`.
- Kettle: R joins the film of the bath the tube side reads (section 3.4).
- Removal: none in this batch (Q5). The cleaning batch's acid wash (on hold) takes a scale mass as CaCO3, which this is.

**Alarms** (`EquipmentAlarm`, appended by name): HIGH_TDS (blowdown at `B_max` and TDS above the target plus 10 %),
BLOWDOWN_HELD (the blowdown line takes nothing), DRUM_PRESSURE_HIGH (above `P_high`). Reused: LEVEL_LOW
(the feed falls short), BOIL_DRY (below the low-low level: the firing is cut), NO_FUEL, NO_POWER, FLAME_OUT.

**Page:** pressure (drum and delivery), level, TDS and conductivity, hardness and sludge, steam, feed and blowdown
rates, firing, the scale (load, resistance, the metal's mid-wall temperature); entries for the drum pressure, the delivery pressure
and the TDS target; "Controller: <value>" under an entry a control plan holds.

### 3.4 The kettle in steam service

- `KettleDesign` gets a shape field `service`: `REBOILER` (default, today) or `STEAM_GENERATOR`, saved by name,
  append-only. In steam service the shell is a boiler unit (section 3.3), not a vessel on an island. The reboiler service
  is unchanged.
- **The tube side** stays a `HeatSide` on its process island, with its bypass and its outlet temperature control.
  Its partner read is a bath, as a pool's is today [code: `ExchangerRelay.Partner.pool`]: the temperature is the
  T_sat of the unit's last cycle, the film is 1/(1/h_boil + R) with h_boil 5000 W/m²K [cand] and R the scale. The
  unit answers the read (`IslandCoordinator.Ports.heatRead`), as a running column answers its utility sides' [code].
  An empty drum, or a unit stopped by Q2, gives no partner: the side moves no heat.
- **The heat** the side moves is the exchanger's heat in transit (`HeatUnit.transitJoule`, a fact). The unit takes
  what is due at its cycle, exactly. Then there is no new heat law and no `HEAT` boundary.
- [premise: that a bath partner answered by a unit is honoured, and how a partner that is no island side debits
  the transit. The column's own answer carries a bound and no partner [code: `ExchangerRelay.Read.column`]. WP5
  reads `ExchangerCoupling` and `PassiveStepSolver.couple` first.] **Fallback** if the read fails: the earlier
  plan's law, one new `HeatLaw` against a bath whose heat leaves as the side's `HEAT` boundary and which the unit
  takes at its cycle. It adds one heat tag to state 57.
- **Tube-side control:** the existing outlet temperature control through the bypass [code] holds the process side.
  The drum's set moves the duty: Q = C (T_in − T_sat)(1 − exp(−UA/C)) [calc form]; a kettle's drum stands at its
  set while its header takes the steam (section 3.3, the steam law). The built-in controller never moves the
  pressure by itself, so the two loops never fight; a control box may cascade one onto the other.
- The reboiler case (steam in the tubes, bottoms in the shell) is unchanged and is the consumer of this steam; its
  condensate goes back to the boiler feed. The tutorial teaches this loop.

### 3.5 A kettle on a column pumparound

- `ColumnBlueprint`: the pumparound step accepts `PA_COOLER` or a new form `PA_KETTLE` (a kettle in steam service, tube
  side held by the column). `ColumnComponents` saves a per-pumparound `coolerKind`: `EXCHANGER` (default) or `KETTLE`.
- The column holds the tube side and sets the duty. There is no utility side outside: `utilitySides` finds only
  registered heat sides outside the column, and a tube side with none moves no heat [code]. So the unit asks the
  column: at its cycle it reads the pumparound's heat due and its bound, takes what its ceiling allows, and books
  the take as one owe on the column's debt, as a side's booking does (section 8a, WP6).
- **Ceiling:** the unit takes nothing while T_sat + the approach reaches the draw tray's temperature, which gives
  PUMPAROUND_SHORT, not a hold.
- **Sizing:** the simulator sizes it on the draw curve against T_sat(P_set) plus the approach. An HVGO pumparound
  returning at 220 °C can raise 10 bar steam (approach 40 K) but not 17 bar (16 K, below a 20 K approach) [tab].

### 3.6 The shell boiler: solid, fuel and electric

- One new kind `SHELL_BOILER`: a packaged fire-tube boiler on saddles, heater `SOLID`, `FUEL` or `ELECTRIC`. Sizes 0.5 to
  20 t/h (about 0.35 to 14 MW) [cand]; a lying drum 1.2 to 3.8 m across. The steam classes are 4.5 and 17 bar
  [code: `MachineDuty.Steam`]; a drum set 0.2 bar above either class peaks 4 to 6 % above it when its header shuts,
  inside `P_high` (section 3.3).
- Nozzles: FEEDWATER, STEAM, BLOWDOWN; FUEL (fuel heater); SOLIDS_INLET and SOLIDS_OUTLET for ash (solid); a power
  socket (electric); a stack on the rear smoke box (solid and fuel).
- Heaters reuse the still's pieces, moved to one shared owner: items from a slot (solid); the fuel port and its
  account (fuel; section 3.3); the FE store, as the desalter's field (`ElectricStores`, electric). The
  flue books no stream, as the prime mover's direct stack books none: the fuel leaves at its void, `Releases` books
  the SO2 of the fuel's sulfur, and the stack is a display read [code: `PrimeMovers.Flue`, `pollution.md`]. [premise:
  `Releases`' source list takes a unit's fuel port; WP4 reads it.]
- Efficiency [cand, typical packaged boilers]: solid 0.75, fuel 0.85, electric 0.99. The still's 0.45 / 0.55 / 0.90 stay
  the still's.
- At 5 t/h of 10 bar steam from 105 °C feed with 3.8 % blowdown, the water absorbs 3.26 MW [calc on tab]:

  | Heater | Input | Supply |
  |---|---|---|
  | solid | 4.35 MW | about 6.8 coal items per process hour (2.32 GJ each [code]) |
  | fuel | 3.84 MW | 0.077 kg/s of a 50 MJ/kg fuel |
  | electric | 3.30 MW | the FE store |

- Not in this batch: a superheater (existing coils serve), an economiser, the grate and fluidised-bed boilers (drawings
  only), water-tube HP and VHP boilers.

### 3.7 Scale on every other water wall

- `FoulingLaw`'s water rows are multiplied by the stream's hardness over the intake water's 110 mg/kg. The hardness is
  read from the tags of the side's colder end node (the water arriving), per kg of its free water; `Integrity`
  already digests both ends [code]. Everything else stays: Kern–Seaton over 500 h, the 5e-5 steps, the cap 0.002, the
  particulate part, no mass (S2).
- **Which temperature picks the row** (S5). Today the stream's bulk temperature picks the cool or the warm row [code].
  Scale forms at the surface: hard water scales a hot wall under a cool stream (section 1.1), and the carbonate paper's
  rate is written in the surface temperature [src: Najibi et al. 1997]. The relay already solves each heat side's wall,
  one temperature per cell, a slice input of the side's law (`HeatSide.wallTemperature`, `coldestWall`) [code]. S5
  picks the row by the side's hottest wall cell where the side has a solved wall, and by the stream where it has none.
  The wall cell is the metal between the two fouled films, a little hotter than the deposit's surface, so the key errs
  toward the warm row.
  - A condenser on 30 °C water with a 70 °C wall moves from the cool row to the warm row: on intake water 0.000175 to
    0.00035; on tower water at 2.5 cycles 0.00044 to 0.00088, past FOULED [calc].
  - With S5, a tower's exchangers whose wall passes 50 °C reach FOULED unless the cycles stay under 1.4
    (0.0005/0.00035) [calc]: the case for the softener package.

  | Water on the wall | Hardness | Cool row (≤ 50 °C) end value | Warm row end value |
  |---|---|---|---|
  | condensate | 0 | 0 | 0 |
  | intake water (once through) | 110 | 0.000175 (today) | 0.00035 (today) |
  | tower water at 2.5 cycles | 275 | 0.00044 | 0.00088 |
  | tower water at 5 cycles | 550 | 0.00088 | 0.0018 |

  [calc; FOULED is 0.0005]
- The mass this law does not book is small: 100 m² of wall at 80 °C under 50 kg/s of intake water would lay down about
  0.7 % of the hardness passing [calc, on the series law of the last revision].
- **A once-through boiling side** (its outlet holds no liquid water: the exhaust coil, a fired coil boiling dry): its end
  value is the cap times min(1, hardness/110 mg/kg) (S3). On intake water it reaches FOULED after 144 h; on condensate
  never [calc]. Today its end value is 0, because the law reads the hotter end, which holds no liquid water [code]:
  S3 is a new rule. The side is known by its two digests: the colder end wet, the hotter end not.
- **Where the hardness goes when water boils dry on an island** [code: `TagTransport.solve`, read in the review].
  - In a vessel (a still pot boiling water dry) a dissolved tag with no liquid water to ride stays in the vessel.
  - Along a passage whose outlet carries no liquid (a once-through coil) nothing piles up. A link carries tags in its
    donor's phase split, so the inlet's liquid carries the hardness into the outlet junction; a junction that holds
    only steam passes it on with its total flow. The hardness rides the steam to the next vessel, where it dissolves
    in liquid water or stays as dry residue.
  - So S3 hides no tag mass error. Like S2 it takes no mass from the stream: the steam of a once-through coil
    carries all its hardness on, and its condensate reads the feed's hardness. A boiler unit's steam carries none.
- `SheetMetallurgy` also calls `FoulingLaw.asymptote` [code]. A sheet's water stream with no hardness stated takes the
  intake's 110 mg/kg, so a sheet sizes water exchangers as today.
- Moved results: pure water no longer fouls (today 0.000175 or 0.00035); water from the intake fouls as today; tower
  water fouls by its cycles; a side that boils dry moves from 0 to the cap times its hardness share (S3); with S5, a hot
  wall under a cool stream moves to the warm row.

### 3.8 Cooling towers

- Both kinds get two basin nozzles (T1 A): MAKEUP with a built-in float valve, and BLOWDOWN with a built-in valve, both
  set once per slice, on the island: no unit. A placed tower refreshes to the new layout and never overwrites another
  block [code: `rules/saves.md`].
- **The valves' mechanism is open (Q4).** The plan said "as the converter's". A converter's valve is carried by its own
  fixed port node, and a `PortPlan` names its valve by that node; a basin is no fixed node, and two valves on one
  basin cannot be named so [code: `PassiveStepSolver.ports`]. Section 8a (WP7) gives three mechanisms.
- **Makeup into the basin is refused today.** A tower's ends are air breaks: flow into a tower by any port but its
  spray inlet is a forbidden direction [code: `PassiveStepSolver.againstTower`]. So under T1 A either that rule
  changes (a solver file), or MAKEUP is a second spray-class inlet and its water passes the fill. T1 B, with the
  makeup by the common inlet, needs neither.
- Makeup: `InventoryControl.target` on the basin to its operating depth (4/3 m, fixed, no handle).
- Blowdown: the boiler's law (section 3.3) on the dissolved salts the basin holds. It needs no makeup TDS, so makeup
  by the common inlet is served too. Default target 550 mg/kg, 2.5 cycles (S4): cool walls end at 0.00044, under
  FOULED.
- A 10 MW tower at 2.5 cycles evaporates 4.1 kg/s; blowdown 2.7 kg/s, makeup 6.9 kg/s (drift omitted) [calc].
- The common inlet keeps taking return water; makeup piped there still works, without the float valve.
- Alarms HIGH_TDS and BLOWDOWN_HELD; channels `tds`, `makeup_flow`, `blowdown_flow`; handle `TOWER_TDS`.

### 3.9 The control system

- **Channels** (`BuiltInInputs`, group `BOILER`): `drum_level`, `drum_pressure`, `delivery_pressure`, `tds`,
  `steam_flow`, `blowdown_flow`, `feed_flow`, `firing` (fired and electric), and one `alarm_<name>` per alarm. The
  simple loop form never regulates on a composition; a program's search law may [code].
- **Handles** (`ControlOutput.Kind`, appended): `BOILER_PRESSURE` (the drum's set, Pa, from the delivery plus 0.2 bar to
  the stored set: a plan lowers it, never raises it [cand]); `BOILER_TDS` (500 to 5000 mg/kg); `BOILER_LIMIT` (the firing limit, 0 to 1, fired
  and electric; 0 is off); `TOWER_TDS`. Plans are never saved and never change the saved set points, as the desalter's.
- The delivery pressure has no handle: a change recompiles the port. The level has no handle.

### 3.10 Saves and formats

Every new fact goes through `rules/saves.md`; `FORMATS.md` rows change in the same commits. The numbers are reserved on
`main` before the first code commit (`COLLABORATION.md`, "Numbers").
- **Facts, inside schema 37 with no new number** (the one-baseline rule; `DesalterFacts` and `BufferFacts` were appended
  so [code: `FORMATS.md`]):
  - a section `BoilerFacts`, last in `FactsSection.ALL`: per unit its nozzle accounts, its drum contents (water,
    energy, tags, solids), its scale and the solid heater's heat left in its item;
  - the device spec's boiler fields, appended after the desalter's seven and written when one is not 0: the
    heated area, the rating, the heater by name, and the four set points (delivery pressure, drum
    set, TDS target, firing limit);
  - the towers' TDS target, with their controls;
  - the intake's contents use the spec's existing `contents` field.
- **Shape fields 20,** append-only with defaults: kettle `Service` (REBOILER); the `SHELL_BOILER` kind and its heater;
  `ColumnComponents` `coolerKind` (EXCHANGER); the towers' two nozzles (a layout change).
- **State format 57:** the island state's tag rows saved by tag id, not by position (owner, 2026-12-08: "should by
  name", "no back compat"; WP1). A tag the save lacks reads zero rows; a saved id the model lacks refuses the state. No
  reader for 56: every world's island state is rebuilt from facts once. Then each boiler unit's cycle state after the
  desalters', saved apart (WP3). No new valve source. No new
  heat law if WP5's first read holds (section 3.4); the fallback adds one heat tag.
- **Wire `icheme-41`:** `FluidView.Boiler`, the new channels and handles, the constructor's fields; no compatibility
  work. Main holds `icheme-40` (0.40.4, 2026-12-08); take the next free number at the reservation.
- **Data with no identity:** the two solute records and the water rule's `contents` (the rule's revision moves).
- **The ground (section 3.13):** a `tag:<id>` name in the pollution store's existing lists, no schema number [premise:
  WP12]; `FORMATS.md`'s pollution row names the prefix.
- **Corpus images:** one for the boiler section (`compat/fluid/schema-37-boilers`), one for the shape fields
  (`shapes-20.snbt`) [rules/saves.md].

### 3.11 Simulator, constructor and drawings

- The constructor builds `SHELL_BOILER` (Auto and Manual sizes); a kettle's service is a constructor choice.
- `FlowsheetCatalog` (in the test sources) gets `SHELL_BOILER`, MODELLED once WP4 lands [rules/equipment.md].
- The sheet gets a steam generator unit (kettle in steam service, or shell boiler) with Must and Should rows (steam
  rate, pressure, area or rating, TDS target, blowdown), the column's pumparound kettle, and the towers' blowdown rows.
- Drawings by `tools/equipment-drawings`. The shell boiler's look and the kettle's boiler trim are built by the main
  thread from real references, with all their details, by the `models-and-sfx` skill; never delegated on a short brief.

### 3.12 The tutorial: a "Steam" chapter

After "Start-up" in `guide.json`, keys under `tutorial.icheme.guide.steam`:

| Step | Media | Teaches |
|---|---|---|
| `water` | card `water` | the intake's water: hardness and dissolved salts; what boils off and what stays |
| `boiler` | page `equipment_shell_boiler`; criterion `equipment_built` kind SHELL_BOILER | the shell boiler and its three heaters |
| `steam` | criterion `boiler_state` (new: running at its set pressure) | level, drum and delivery pressure, saturation, the throttle's superheat |
| `blowdown` | card `blowdown` | a slider: TDS target to cycles, blowdown, heat lost, hours to FOULED (section 1.3, live) |
| `scale` | read | scale, the metal temperature, why condensate return and softening matter |
| `kettle` | page `equipment_kettle` | a kettle on a hot stream or a pumparound; the bypass and the drum pressure |
| `superheat` | read | routing saturated steam through a fired coil, the exhaust coil or an exchanger |
| `towers` | read | the tower's makeup and blowdown, and its cycles against the exchangers' fouling |
| `condensate` | read | the reboiler's condensate back to the feed |

`boiler_state` is a SERVER criterion fired from the scheduled publication to an open boiler page, as `still_state`
[code]. New kinds get their reference item, page film and lines; the boiler page gets a help tour.

### 3.13 The soil's pH and the water's tags on the ground (owner, 2026-12-08)

The owner: the pH correlates with the soil's pollution; the water's tags reach the ground, the other salts too; the
intake is not affected.

Today [code]:
- The spill law (an open vessel's SPILL, a waste outfall, a flare's fallen liquid, a burst vessel) sends each
  compound's volatile share at 25 °C to the air and leaves the rest as a ground deposit: its toxic and corrosive
  amounts, its solids as particulate, and each compound that has a hazard term (`Releases.spill`, `Releases.ground`).
  Water has none, so the tags it carries reach nothing: `Releases.book` reads a tag only for the SO2 its burning makes
  and for particulate at a gas exit.
- The ground keeps, per chunk column, one amount and an inventory of compound moles; a compound moves and decays with
  its column's amount (half-life 4 h, a quarter of that in rain) (`GroundField`). The index is the amount over
  `GROUND_REFERENCE`. Every effect, the meter and the map read the published snapshot, and `GroundSnapshot.of` is the
  only reader of `GroundField.index`.
- The levels: LOW 0.1 (water creatures are exposed; spoiled soil does not recover), MEDIUM 0.3 (growth stops, the
  surface spoils), HIGH 1, EXTREME 3. The published byte saturates at 5.1 (`Exposure`, `GroundEffects`, `GroundSpoil`,
  `MapColumns`).

The soil's water: a column holds `REFERENCE_WATER`, 5.68e7 mol (1024 t) [code]. Its natural water is the intake's
moderate water, hardness 110 mg/kg as CaCO3 and dissolved salts 110 mg/kg as NaCl (section 3.1). At 25 °C section
3.1a's law gives it pH 8.32 and an alkalinity of 2250 mol per column, which 80 kg of `acid_chloride` (as Cl) or 90 kg
of NaOH neutralises [calc: `soil.py`].

What reaches the ground:
- A listed tag that leaves at a spill-law source joins that source's deposit: an inventory entry named `tag:<id>`, in
  moles (the tag's kg over its molar mass), and an amount of `GROUND_REFERENCE` over the tag's reference moles (the
  amount's unit, air-mole equivalents), on the channel named:
  - `acid_chloride` and `caustic`: CORROSIVE; `ammonium`: TOXIC;
  - the salts `hardness`, `dissolved_salts`, `salt` and `hydrolysable_chloride`: TOXIC, counted as TDS;
  - `coke_fines`, a particulate tag: with the spill's solids, by mass, as at a gas exit [code: `Releases.book`].
- The sources: an open vessel's SPILL and a waste outfall, whole. At a flare a tag follows its water as the flare
  treats it: it falls by the share of its water that `Flame.liquidOf` counts as liquid (the oil phase's water), times
  the unburnt share while the flame burns, or whole while it is out. Free water counts as vapour at a tip [code:
  `Flares.liquid`, read by WP12 2026-12-08], so in practice a flare drops no water tags: at a burning tip the water
  flashes and its salts leave with the plume. An out flare's free water, and its tags, falling to the foot is a gap of
  the flare's own model, left to a flare package. No tag leaves with a vent's or a chimney's gas (unchanged).
- A burst vessel deposits no tags: `FluidWorldAuthority.contents` reads the reservoir's compound moles only [code].
- The other tags stay out: those bound to a cut (sulfur, nitrogen, the naphthenic acid, nickel, vanadium, asphaltenes,
  resins, the cracking tags) and the accounts. Nickel and vanadium would have no reference and no reader.
- A stream's acid in water is its `acid_chloride` tag plus any dissolved HCl compound, and its base the `ammonium` tag
  plus any NH3 [code: `StockContents`]. The spill law sends both compounds whole to the air, as gases at 25 °C [code:
  `HazardStandard.volatileMoles`], so only the tags reach the soil, and every acid row below counts the tag. The
  compounds' route is unchanged.

References, each tag's moles per column at index 1 [calc: `soil.py`]:

| Tag | Index 1 per column | Anchor | pH at 0.1, 0.3, 1 and 3 on a natural column |
|---|---|---|---|
| `acid_chloride` | 7216 mol (256 kg as Cl) | 0.3 where the natural column reaches pH 5.0, the top of the USDA class "very strongly acid" [cand] | 6.68, 5.00, 2.31, 1.72 |
| `caustic` | 353 mol (14.1 kg NaOH) | 0.3 at pH 9.0, where the class "very strongly alkaline" begins [cand] | 8.62, 9.00, 9.55, 10.16 |
| `ammonium` | 256 mol (3.6 kg N; 3.5 mg N/kg) | 0.1 at the EPA 2013 chronic criterion at the natural column's pH 8.3 and 25 °C, 0.35 mg N/kg; the acute 1.4 falls at 0.4 [src] | none: as a base it only takes acid |
| the salts, as TDS | 10 238 kg (10 000 mg/kg) | the USGS classes: slightly saline from 1000 mg/kg (0.1), moderately from 3000 (0.3), highly from 10 000 (1) [cand] | none: neutral |

- The two pH anchors are stored, not the moles: the moles follow from section 3.1a's law (Kw, K1, K2 and the
  110 mg/kg background), and a test pins them, so a change of any of these moves them visibly.
- Caustic weighs 20 times acid per mole: the natural water stands at pH 8.32, near the alkaline edge. 106 mol of NaOH
  takes a column to pH 9.0; 2165 mol of acid takes it to 5.0.
- Ammonium's anchor is the fish's. Plants take far more, so its growth stop at 1.05 mg N/kg overstates their harm.
- TDS is section 3.1's reading: hardness + dissolved salts + 1.648 times the chlorine of `salt` and
  `hydrolysable_chloride`, the free water's salt row today [code: `StockContents`].
- The ground counts `hardness` in any form, as the tag means (section 3.1). A boiler's blowdown carries its sludge as
  the tag, so the ground counts that as salinity where the unit's own TDS reading leaves it out: about 0.0006 more at
  the blowdown row (sludge near 3000 mg/kg) [calc]. On the ground it also buffers the pH, as lime does.
- The references live in code beside `GroundSettings` (a new `SoilWater` in `science/pollution`), not in the solute
  records, where a new field would bump seven revisions [cand].

The soil's pH, a reading (both forms): section 3.1a's law at 25 °C on the column's water, with acid
`tag:acid_chloride`, base `tag:ammonium` (it takes the acid the caustic leaves, as `acidSidePh` does), caustic
`tag:caustic`, and hardness 110 mg/kg plus `tag:hardness`.
- It is solved when the engine builds the ground snapshot, on its schedule, and only for a column that holds one of
  those four entries; the snapshot carries it (NaN elsewhere). A reading replays the snapshot
  (`rules/engine-schedule.md`).
- The meter's ground line adds it ("soil water pH 5.0"; a new key in `en_us.json`). The meter prints that line only
  for a published column, index 0.01 and above [code: `GroundSnapshot.of`, `PollutionMeters`], so the sour-water
  column at pH 7.87 (index 0.008) shows none. The map is unchanged: its colour reads the index, and its wire stays as
  it is.
- The intake: nothing changes. Its status line lists every inventory entry with its mole fraction
  (`GroundField.waterShares`) [code]; `waterShares` skips the `tag:` entries, so the line reads as today (a tag as a
  mole fraction would also break the rule of one unit per tag). It gets no pH.

Numbers: one column, no spread; a steady outfall holds its rate times 20 775 s [calc: `soil.py`]. A is the owner's
choice (Q8); B, not taken, for comparison.

| Case | Soil pH | A | B |
|---|---|---|---|
| 1 kmol of `acid_chloride` (35 kg as Cl) | 6.45 | 0.14 | 0.006 |
| 2.25 kmol of `acid_chloride` | 4.51 | 0.31 | 0.88 |
| 3 kmol of `acid_chloride` | 3.13 | 0.42 | 22 (5.1 published) |
| 0.5 kmol of NaOH (20 kg) | 9.72 | 1.42 | 1.53 |
| acid and NaOH, 3 kmol each | 8.32 | 8.91 | 0.03 |
| 500 kg of HCl as the tag spilled (13.7 kmol): at once, 12 h and 24 h later, dry | 1.95, 5.85, 7.32 | 1.90, 0.24, 0.03 | 336, 0.01, 0.001 |
| boiler blowdown, 0.1 kg/s at 3000 mg/kg dissolved salts | 8.32 | 0.0006 | 0.0006 |
| tower blowdown, 10 kg/s at 550 mg/kg TDS | 8.32 | 0.011 | 0.011 |
| desalter brine, 10 kg/s at 3000 mg/kg (609 mg/kg held) | 8.32 | 0.061 | 0.061 |
| sour water, 1 kg/s at 100 mg/kg HCl | 7.87 | 0.008 | 0.000 |
| sour water, 1 kg/s at 2000 mg N/kg ammonium | 8.32 | 11.6 | 11.6 |
| spent caustic, 1 kg/s at 1 % NaOH | 11.48 | 14.7 | 91 |

The two forms (Q8, section 7.5; the owner took A, 2026-12-08):
- **A (taken):** every tag adds its moles over its reference to the amount, and the index stays the amount's,
  as today. Its costs: a neutralised pair still counts both (8.91 at pH 8.32, the price of caustic's pH 9.0 anchor);
  past the buffer a strong acid reads low (0.42 at pH 3.13); a weak one reads where the pH is still harmless (0.14 at
  6.45).
- **B (not taken):** acid and caustic carry only their salinity (as NaCl) in the amount, and `GroundSnapshot.of` adds
  10^(4.48 − pH) + 10^(pH − 9.52) beyond the natural column's (0.3 at pH 5.0 and 9.0). Its costs come from
  everything keyed on the stored amount: 10 kmol of acid stores 0.057 while it publishes 5.1, so `cap` drops such a
  column among the first, the ledger books its salinity alone, and it seeds no fresh neighbour while dry (a column
  seeds one from a stored index of 0.20, or 0.05 in rain [calc: `GroundSettings`, a 20 s pass]). Between 2.25 and
  3 kmol of acid the index leaps from 0.88 to 22.

Saves: a `tag:` entry is a new name in the pollution store's existing lists (`ground_compounds`, `ground_pending`,
`ground_ledger_compounds`), and the store keeps a name as saved even when no package holds it [code: `PollutionStore`].
No schema number [premise: WP12 reads `rules/saves.md` first, and that no compound id holds a colon]. `FORMATS.md`'s
pollution row names the prefix.

No new effect: the index's existing effects act (growth, spoil, the water's exposure). The intake's draw
(`GroundField.draw`, built for G5) stays unused.

## 4. What the solver sees

- New fixed boundary nodes at set pressures, with the port valve on the runs into or out of them: kinds that exist (the
  desalter's ports).
- No new heat law, if WP5's first read holds: the kettle's tube side reads a bath whose temperature and film are slice
  inputs, as it reads a pool today. The fallback is one new heat law (section 3.4).
- The column's pumparound duty owed to a unit: column runtime, not solver.
- The towers' two valves: by the mechanism of Q4. M3 changes a few lines of `PassiveStepSolver.ports`. Under every
  mechanism a MAKEUP basin nozzle meets `PassiveStepSolver.againstTower` (section 3.8).
- `FoulingLaw` reads one tag: the walls' cadence, not the solver.

Gone since the last revision: the scale kinetics' reaction records and their tag-pass terms, the wall kinetics and its bound, the first
planned pressure valve, the drum as an island vessel with its level planned in the interval solver, the pool's scale
and its checkpoint, the relay's pool read, the sludge tag and the sulfate split.

## 5. What the cut gives up

The last revision ruled the cut out: "a cycle unit off the island cannot hold a header in the same solve". That stays
true. What the cut gives up, and why it is acceptable:
- **One cycle of lag** (100 ticks): the drum's stored energy covers it, as a real drum covers its controls' lag.
- **The drum's state from a table:** its interpolation error shows in the drum's pressure and temperature, never in
  the energy, which the unit books exactly.
- **The header is not held in the same solve:** the steam port gives credits; the header's pressure is the network's
  balance of what the boilers give and the consumers take. That is how a real header behaves.
- **The port's pressure is a fact:** a drum pressed down to its floor shows as less steam, not as a lower port pressure.
- **The steam's enthalpy moves with the drum** unless Q1 is taken: each cycle then restates the steam port.
- **The pumparound kettle needs a column runtime path** (section 3.5) instead of the existing `utilitySides`.

## 6. Pitfalls

- **A gas outlet that is not taken** (read in the review): an account is debited only by what its island booked, so
  untaken steam stays in it [code: `DesalterCut.credit`]. The unit's release law then holds the steam in the drum
  (section 3.3). WP3's second gate tests it on a header.
- **The steam's state:** stated by enthalpy at the port, never by T and P (saturation is phase-ambiguous by T and P).
  Wet steam is still a valid stream.
- **Certificates:**
  - A generator stated by enthalpy stands only within `ENTHALPY_DEADBAND`, about 0.05 J/mol [code]. h_g moves 3.3
    kJ/kg per bar at 10 bar [tab], so a drum whose pressure moves restates its steam port at every cycle: one PH
    flash, and the steam island's certificate ends. Q1 removes this.
  - The tube side's bath (T_sat, film) is a slice input: the unit restates it only outside 0.1 K and 1 % [cand], as a
    shaft train's speed has a deadband (`ShaftTrain.SPEED_DEADBAND`, 1e-3) [code]; R moves only in its 5e-5 steps.
  - Planned valve targets keep the existing valve deadband (`PassiveStepSolver.VALVE_DEADBAND`, which `DesalterCut`
    uses) [code].
- **A set-flow feed pump:** `ControlConstraints.moverBounds`: a set-flow pump (a `Mover` that is not a `Machine`) bounds a
  flow valve in series, and a valve whose target lies above that bound cannot regulate [code]. Behind one, the feed or
  makeup valve holds only while the pump's set flow exceeds what the level asks. WP3 and WP7 test both pump types.
- **A steam port's valve stands open by design** while the header takes less than the account offers. It then reports
  limited control; that is its normal state, not a fault.
- **Start-up:** an empty drum's feed is bounded at 2 `S_cap`; a drum below its low-low level cuts the firing; a drum
  below its floor gives no steam and no blowdown (section 3.3).
- **Tag cost:** WP1 reads the tag pass's counters on a water island before and after the tags (section 8a).
- **The feed void stands at `P_high`,** 1.1 times the stored drum set, not at the drum's: a feed pump sized for the
  drum's set alone delivers nothing.

## 7. Decisions

**The owner's decisions, 2026-12-04: every recommendation below is taken.**
- S1 to S6: yes.
- T1: A, two new basin nozzles with built-in valves.
- Q1: B, the steam stated at h_g of the floor pressure. Q2: B, a kettle above its design pressure takes no heat (a
  trip, no vent; 2026-12-08: the mod has no design pressure, so the trip stands at `P_high`, section 3.3). Q3: scale
  at 2000 kg/m³ and 1 W/mK, κ 0.015. Q4: M1, hidden valve devices set by a built-in loop; if WP7's first read finds
  M1's premise false, T1 B instead (a booked drain). Under M1 the MAKEUP nozzle is a spray-class inlet (the tower's
  air-break rule). Q5: A, no descale in this batch. Q6: A, other compounds pass to the steam account with a notice.
- Section 7.3 stands as written.
- Q8 (2026-12-08): A, the tags' index on the ground is linear in their moles (section 3.13).

### 7.1 Physics simplifications (decided: all yes) (AGENTS.md: each with its effect in numbers)

| # | Simplification | Effect in numbers | Recommendation |
|---|---|---|---|
| S1 | Instant precipitation, one hardness tag: all hardness precipitates in the drum; no kinetics, no sulfate solubility | With the earlier constants: blowdown 3.95 → 3.81 % of the steam, first FOULED 504 → 491 h. The TDS reads the dissolved sulfate (0.1 g/kg at 10 bar) low, 3.6 % of 3000. κ 0.015 restores 505 h | yes |
| S2 | Scale on other walls stays a resistance with no mass, keyed on the stream's temperature, scaled by hardness | The mass not booked is about 0.7 % of the hardness passing (100 m², 80 °C, 50 kg/s). Moved: pure water stops fouling; intake water as today; tower water by its cycles | yes |
| S3 | A once-through boiling side ends at the cap times min(1, hardness/110) | FOULED after 144 h on intake water; never on condensate. Today such a side's end value is 0 [code], so this is a new rule. The premise is read: the hardness passes on with the steam and nothing piles up (section 3.7); the scale's mass is not taken from the stream, as in S2 | yes |
| S4 | Towers: default TDS target 550 mg/kg (2.5 cycles); the hardness factor linear | Cool walls 0.00044 (under FOULED), warm walls 0.00088 (over). Existing tower plants, whose water was pure, foul 2.5 times today's at the default, once their blowdown is piped (T1). With S5, an exchanger whose wall passes 50 °C ends at 0.00088 at the default, over FOULED | yes |
| S5 | The water rows' cool or warm row is picked by the side's hottest wall cell, not by the stream | A hot wall under a cool stream moves to the warm row: a condenser on 30 °C water with a 70 °C wall goes 0.000175 → 0.00035 on intake water and 0.00044 → 0.00088 on tower water at 2.5 cycles (past FOULED). A side with no solved wall keeps the stream's temperature | yes: scale follows the surface |
| S6 | A fired or electric boiler's overheating is judged on the mid-wall metal, the steel's own drop included | A furnace tube passes 540 °C at R 0.00143 (about 1450 h on the default boiler) instead of 0.0016 (about 1600 h). The fire side stands 33 K above mid-wall and is not judged. An element never passes 540 °C on scale alone (403 °C at the cap) | yes |

### 7.2 One layout choice (decided: A)

| # | Question | Options | Recommendation |
|---|---|---|---|
| T1 | Tower control | A: two new basin nozzles, MAKEUP with a float valve and BLOWDOWN with the TDS valve; placed towers refresh to the layout. Until the player pipes the BLOWDOWN nozzle, a tower on intake water concentrates without bound (HIGH_TDS, BLOWDOWN_HELD) and its exchangers foul toward the cap: every existing tower, at first. B: no new nozzle: the blowdown as a booked drain from the basin to the pollution store (a constant term in its rows, as the blanket's vent), so every tower is controlled at once; the makeup is left to the player | A: no solver term, and the player sees the stream; B if existing towers must keep working unchanged |

### 7.3 Taken, open to veto

- The boiler is a cut unit, as the owner suggested; kettle steam service and the shell boiler share it.
- The kettle's `service` field makes its shell a unit (a larger change than a field on an island vessel); the reboiler
  service is unchanged.
- The steam port's pressure is the delivery pressure, a player setting; the drum's set is the handle; 0.2 bar between.
- Duty: the firing holds the drum (fired, electric); the process side holds a kettle's duty; the column holds a
  pumparound's.
- Superheat from existing coils; no superheater unit.
- Two tags; moderate water 110 / 110 mg/kg from the intake, the converter and the hopper.
- Default boiler TDS 3000 mg/kg flat (the alternative: the ASME band of the drum's set).
- One `SHELL_BOILER` kind with three heaters; grate and fluidised-bed boilers stay drawings.
- The player's feed pump; no built-in pump.
- No foaming law; Souders–Brown carry-over does not apply inside a unit, so none.
- Removal by the cleaning batch's acid wash (on hold); the next package is water treatment (an ion-exchange softener).
- Later: CO2 from bicarbonate into the steam, silica, under-deposit attack, sludge settling and bottom blowdown.
- From the review: a fired drum's release floor is the delivery pressure and a kettle's is its set; the feed is
  bounded at twice the rated steam;
  the blowdown at 0.1 of it; no heat loss from a drum; the blowdown law on the tag inventory, for boilers and towers.
- From the refresh against main 0.40.4 (2026-12-08):
  - a kettle in steam service blows down through its existing LIQUID_OUTLET (past the weir), so the service adds no
    nozzle;
  - hardness enters the pH as closed bicarbonate (the owner's yes, 2026-12-08); dissolved salts stay out, being
    neutral. Counted in any form, a drum's sludge too: open to veto, revisited with Q7 (section 3.1a);
  - taken (the main thread, 2026-12-08, the owner having delegated the night's decisions): acid neutralisation by hardness as the at-once record `hardness_in_water`, with
    no CO2 made (section 3.1a);
  - the safety valve stays an optional accessory: its existing rules read the boiler's drum set (`pressureSet()`),
    so a default valve stands at 1.1 times the drum set; nothing in the boiler's laws reads a valve.
- From the owner's correction of 2026-12-08 (the mod has no design pressure):
  - `P_high`, 1.1 times the stored drum set, takes the design pressure's roles: the feedwater port,
    DRUM_PRESSURE_HIGH and Q2's trip;
  - the drum's set from the delivery plus 0.2 bar to `EquipmentShape.MAX_OPERATING_PRESSURE`; a controller lowers it,
    never raises it;
  - the shell boiler's sizes differ by rating only (the 6 and 20 bar design pressures dropped);
  - the steam table to 133 bar.
- From the soil's pH (owner, 2026-12-08; section 3.13):
  - the references: acid 0.3 at the natural column's pH 5.0, caustic 0.3 at pH 9.0, ammonium 0.1 at the EPA chronic
    criterion at pH 8.3 and 25 °C, the salts 1 at 10 000 mg/kg TDS; the anchors stored, the moles derived and pinned;
  - the channels: acid and caustic CORROSIVE, ammonium and the salts TOXIC, coke fines with the solids;
  - in: the water's ions and salts and the coke fines; out: the tags bound to a cut, nickel, vanadium and the
    accounts;
  - a burst vessel's tags stay out (joining them needs its stored island's tags);
  - section 3.1's TDS counts the chlorine of `salt` and `hydrolysable_chloride`, as the free water's salt row does: a
    clarification. Read as `salt` alone, a desalter brine would read 3000 mg/kg where it reads 3600, if the brine keeps
    the assays' split (each assay holds 1/6 of its chlorine hydrolysable [code]; the brine's split is assumed);
  - the ground counts a blowdown's sludge `hardness` as salinity (0.0006 at the blowdown row);
  - the soil's pH on the meter, for published columns only; the map unchanged; the intake's line unchanged
    (`waterShares` skips `tag:` entries); the references in code (`SoilWater`).

### 7.4 Questions the review raised (decided: the recommendations)

| # | Question | Options and their effect in numbers | Recommendation |
|---|---|---|---|
| Q1 | The steam's stated enthalpy | A: h_g at the drum's pressure of each cycle. It moves 3.3 kJ/kg per bar (0.12 %), so the steam port is restated every cycle the drum moves: one PH flash, and the steam island cannot certify. B: h_g at the floor pressure, a constant; the difference stays in the drum, energy exact. A fired boiler's steam then leaves saturated at the delivery pressure; a kettle's keeps the throttle's superheat from its set | B |
| Q2 | A kettle whose header takes less | A: the drum rises until T_sat nears the tube stream: 86 bar on a 300 °C stream, with DRUM_PRESSURE_HIGH only; the table must span to it. B: above its design pressure (`P_high` since 2026-12-08: the mod has no design pressure) the unit takes no heat: the tube side's read answers stopped, the process stream passes uncooled, the alarm stands. It is a trip, not a relief: no steam is vented, and the table ends at 1.2 times the design pressure (133 bar since 2026-12-08) | B |
| Q3 | The deposit's density and conductivity, and κ | One 505 h anchor, three deposits: the code's coke deposit 1200 kg/m³ × 1 W/mK gives κ 0.0078 (17 % of the feed's hardness on the wall); the plan's 2000 × 1 gives 0.015 (28 %); the carbonate paper's 2705 × 1.942 gives 0.110 (74 %), and with it even all the hardness takes 375 h | the plan's 2000 × 1 and κ 0.015: 1 W/mK is the code's value for every deposit, and 28 % is inside what the paper allows |
| Q4 | The towers' valves (T1 A) | M1 hidden valve devices set by a built-in loop; M2 a port node and an account per nozzle; M3 a few lines in the step solver's port plans; or T1 B (section 8a, WP7). Under T1 A the MAKEUP nozzle also meets the tower's air-break rule: a spray-class inlet, or a change in the step solver (section 3.8) | M1 if its premise reads true, else T1 B |
| Q5 | Scale with no cleaning in this batch | The cleaning batch is on hold and the heat page's Clean is gone. A default boiler is FOULED after 505 h and its furnace tube passes 540 °C mid-wall after about 1450 h (R 0.00143) [calc]. A: accept until the cleaning batch. B: a descale action in this batch | A |
| Q6 | A feed that carries other compounds (blanket gas, oil) | The drum's model is water's. A: every other compound passes to the steam account in the same cycle, at the enthalpy it came with, with a notice. B: the unit takes no feed that holds more than a trace of them (LEVEL_LOW follows) | A |

### 7.5 Open on 2026-12-08, decided the same night

| # | Question | Options and their effect in numbers | Recommendation |
|---|---|---|---|
| Q7 | Hot neutral water under the acid chloride onset (section 3.1a; pre-existing, found on the way) | A: leave it: a wet stock above 157 °C with no acid corrodes at 0.42 mm/y (180 °C) to 0.59 (250 °C) on carbon steel. B: the attack needs acid: 0 where the water holds no net strong acid after its bases (the netting `acidSidePh` already does). C: Kw by PHREEQC's analytic form: neutral stays at 5.71 at 180 °C and 5.63 at 250 °C, but every hot pH reading and every hot sour-water wall moves | B: the law then reads what its name says; C moves results across the mod for a display it does not need. **Decided 2026-12-08: B** (the main thread, 2026-12-08, the owner having delegated the night's decisions) |
| Q8 | The tags' index on the ground (section 3.13) | A: each tag adds its moles over a reference to the amount, so the index stays the amount's. A neutralised pair counts both: 3 kmol of acid and of NaOH read 8.91 at pH 8.32; 3 kmol of acid alone reads 0.42 at pH 3.13. B: the published index adds a pH term, 0.3 at pH 5.0 and 9.0: the pair reads 0.03 and the acid 22. But an acid column's stored amount is then its salinity alone (10 kmol: 0.057), so `cap` drops it first, the ledger books only that, and it seeds no fresh neighbour while dry | **Decided 2026-12-08: A.** One index, the amount's, for every reader and every rule of the field; B is the exact correlation, with an index that no longer follows the stored amount |

## 8. Work packages

Test runs follow AGENTS.md: classes by `node tools/merge-lane/affected.mjs select`, one final lane per batch. Section 8a
holds each package's files, laws, pitfalls and tests.

1. **WP1 Water tags and sources.** The two records; `TagUnits` rows; `StockContents` TDS and conductivity; the water
   rule's `contents` and its parser; the contents path in `Converters`; the intake's contents; the composition card;
   the pH law and the `hardness_in_water` record (section 3.1a). First: the tag pass's counter on a water island
   before and after. Tests: `StockContentsTest`, `MaterialCatalogTest`, the conversion rules' tests, a tag-pass test
   of an evaporating basin keeping its tags, `SpeciationTest`, `CorrosionStandardTest`, the record's test.
2. **WP2 Fouling by hardness.** First: read what the tag pass does with water tags along a passage whose outlet carries
   no liquid (S3's premise). Then the hardness factor, as a second argument `hardness` (mg/kg) to
   `FoulingLaw.asymptote` (`CorrosionDigest` has no tag field and stays as it is), read by `Integrity` from the node's
   tags and by `SheetMetallurgy` from the sheet stream (default 110); the once-through rule. Tests: `FoulingEffectTest`,
   `IntegrityTest`, the sheet metallurgy tests; the moved references stated in the review.
3. **WP3 The boiler unit.** The cut's ports (`BoilerCut`) and cycle (`BoilerOperation`), the unit's facts and state, the
   laws (level, blowdown, firing, steam release), the throttle by enthalpy, the scale and its metal temperature, the
   alarms. First gate: a steam outlet on a header that takes less (read true in the review). Tests: the unit cycle's
   arithmetic (the `DesalterOperationTest` pattern), the blowdown converging to `S f/(b − f)`, the start-up clamp,
   conservation per cycle.
4. **WP4 The shell boiler.** The design and model (main thread, references first); the heaters' shared owner moved out
   of `Stills`; the fuel void and valve; the FE store; the flue; the constructor; the reference item; `FlowsheetCatalog`.
   Tests: each heater holding the drum against a header; NO FUEL, NO POWER; BOIL DRY cuts the firing; the still's tests
   unchanged; a GameTest by name in the build thread.
5. **WP5 The kettle in steam service.** `service`; the tube side's bath law; the unit's heat account. Tests: a kettle on
   a hot stream raising steam with level and TDS held; the bypass and the drum pressure moving the duty; a fired coil or
   an exchanger superheating steam.
6. **WP6 The pumparound kettle.** Blueprint form, `coolerKind`, the column runtime path, the ceiling, the simulator.
   Tests: `ColumnRunTest` (a pumparound owed to a unit; PUMPAROUND_SHORT above the ceiling), sizing tests.
7. **WP7 Cooling towers.** The two nozzles and valves, the laws, the layout refresh. Tests: `CoolingTowerRuntimeTest`
   holding level and TDS; `CoolingTowerGameTests` by name.
8. **WP8 Control system.** Channels, handles, alarms, page groups. Tests: `BuiltInInputsTest`, `ControlPlansTest`.
9. **WP9 Simulator units and sizing** (with the sheet's water hardness, default 110 mg/kg). 10. **WP10 Tutorial.** 11. **WP11 Merge preparation:** code guide (a new chapter
   `steam-generation.md`; `cooling-towers.md`, `integrity.md`, `solutes-reactions.md`, `runtime-units.md`,
   `column-run.md`, `pollution.md`), `FORMATS.md`, CHANGELOG, translation commit.
12. **WP12 The soil's pH and the tags on the ground** (section 3.13). `SoilWater`; the tags' deposits in `Releases`;
   the pH in the ground snapshot and on the meter; form A (Q8). Tests: `SoilWaterTest`, the releases' deposit
   test, `GroundSnapshotTest`, `PollutionStoreTest`.

Order: the reservation commit; WP1; then WP2 and WP3 side by side; then WP4 beside WP5; WP6 after WP5; WP7 after WP5
(WP3, WP5 and WP7 all change `PhysicalFluidTopology` or `PhysicalRegistry`, hot files with one writer at a time); WP8 to
WP10 beside them. WP12 after WP1, beside the others: it changes `Releases` and the pollution classes, no hot file.

Order as built (2026-12-08, the main thread): no reservation commit on main (the owner's "Wait"; the numbers are
rechecked against main at the merge). WP4 and WP5 both write `EquipmentShape` (shape fields 20 hold both) and add heat
in `BoilerOperation` step 2, so WP5 went first, alone, and WP4, WP6 and WP7 touch the hot files only after WP5 merged.
WP8, WP9, WP10, Q7 with the `hardness_in_water` record, and the follow-up "cut-unit outlets never certify" ran beside
them. A Fable review of the whole batch precedes the merge (the owner, 2026-12-08).

## 8a. Implementation detail (added by the review, 2026-12-04)

A class or method named here was read unless it is marked new or [premise]. A [premise] is read first by its package;
if it reads false, the package stops and reports. Paths are under `src/main/java/com/wormzjl/icheme/`.

### Common to every package

- **Rules to read:** `AGENTS.md` ("Saves and data formats", "Engine schedule and player-facing updates", "Physics and
  defects", "Gradle, measurement and verification", "Translations", "Parallel batches"); `rules/physics.md`,
  `rules/saves.md`, `rules/engine-schedule.md`; for WP4 and WP7 `rules/equipment.md` and the `models-and-sfx` skill;
  for WP8 the `gui-creation` skill.
- **Numbers, reserved on `main` before the first code commit** (`COLLABORATION.md`, "Numbers"; one documentation
  commit that adds the rows to `FORMATS.md`): state format 57, protocol `icheme-41`, shape fields 20 (main at 0.40.4
  holds state 56, `icheme-40` and shape fields 19; recheck at the reservation). No facts schema number (section 3.10).
- **Hot files with one writer at a time:** `PhysicalFluidTopology`, `PhysicalRegistry`, `FluidWorldAuthority`,
  `IslandCoordinator`, `FluidFacts`, `FluidCheckpointCodec`, `FlowControl`, `EquipmentShape`, `ProcessUnit`,
  `ColumnOperation`. WP3, WP5 and WP7 touch the first two: they run one after the other.
- **Tests:** after `testClasses`, take the classes from `node tools/merge-lane/affected.mjs select`, strip its `PICK `
  prefix, and name each with `--tests` on its own task (`test`, `holdGates`, `columnGates`, `equipmentGates`). A new
  equipment or column test class is added to its gate group's list in `build.gradle`. `LanguageFilesTest` and
  `UnitTextTest` do not run before the translation commit. A GameTest runs by its batch name in the build thread.
  One final lane, when the batch's code is final.
- **Texts:** new keys in `en_us.json` only; labels in full ("Total dissolved solids", never "TDS" alone on a label;
  the tag `TDS` and units stay); metric units only.
- **Moved references** are listed in the batch review with old value, new value and bound.

### WP1 Water tags and sources

- **Files:**
  - new `src/main/resources/data/icheme/materials/solutes/hardness.json` and `dissolved_salts.json` (fields in
    section 3.1; revisions `hardness-r1`, `dissolved_salts-r1`);
  - `data/icheme/icheme/fluid_conversion/minecraft/water.json`: `to_icheme.contents`, an object of tag id to kg per kg
    of water (`hardness` 1.1e-4, `dissolved_salts` 1.1e-4); the rule's `revision` goes to `2`;
  - `science/fluid/conversion/ConversionRule` (the parser: absent reads none; an unknown tag id is refused by name),
    `ConversionLaws`;
  - `runtime/fluid/Converters`: a fill's `PortPlan` states `tags`, the rule's contents on the plan's water [code:
    `PortPlan.tags`]; the liquid hopper takes the same path;
  - `runtime/fluid/Placement.waterIntake`: the spec's `contents` from the `minecraft:water` rule;
  - `TagUnits`, `StockContents` (TDS and conductivity readings), the composition card [premise: not opened].
    Main since 0.40.2 has a Free water group in the Contents table (`StockContents.of`; package A of the
    2026-12-07-contents-readings batch): the water's rows per kg of free water, salt as sodium chloride (the basis of
    the TDS law's 1.648), the pH last and computed from those rows. Hardness, dissolved salts, TDS and conductivity
    join that group, with units beside the free water's (`TagUnits.WATER_SALT` and three more, mg per kg of free
    water); the pH counts the hardness (section 3.1a). The scope reads (`TankOutlets.leaving`,
    `TankOutlets.contents`) take a stock's moles times its phase share and a junction's water on its buffer (findings
    F1 and F7 of that batch).
  - `science/solute/Speciation`: `acidSidePh` takes the alkalinity (eq) and the temperature; above zero alkalinity the
    closed bicarbonate balance by bisection, at zero today's closed form; the carbonate constants beside it (section
    3.1a);
  - the alkalinity takes the caustic's route: `StockContents` (`Ions`), `science/integrity/CorrosionStandard.digest`,
    `StockDigest` and its `Indices` (built in `runtime/fluid/Integrity.digest`, about line 996), `ColumnParts`'
    products [premise: whether they carry hardness];
  - new `materials/reactions/hardness_in_water.json` (section 3.1a; built after WP1, with Q7, in wave 3).
- **Laws:** TDS = `hardness` + `dissolved_salts` + 1.648 times the chlorine of `salt` and `hydrolysable_chloride`
  (the free water's salt row), per kg of the stock's liquid water; conductivity
  TDS/0.7 µS/cm. The pH and the neutralisation: section 3.1a.
- **First step (measurement, no code):** on the world of `CoolingTowerRuntimeTest`, read `SolverDiagnostics.tagPasses`,
  `tagFactorizations` and `tagSolves` per interval, with the intake pure and with it at 110 / 110. An expectation to
  check, not a gate: 0, 0, 0 and 1, 1, 2. State the measured counts in the batch review. With the record, the same
  counters where acid meets hard water (a desalter's wash), with and without it.
- **Pitfalls:**
  - `FluidDeviceSpec.water()` stays pure;
  - the rule file is synced to clients (`FluidNetwork.ConversionRulesSync`): the protocol number of the batch covers it;
  - a tower with no blowdown concentrates without bound: a reading may pass `maximum_per_kg_carrier`, which bounds
    stated contents only [code: `MaterialCatalog`].
- **Tests:**
  - `ConversionRuleTest`: the contents parse; an unknown tag is refused;
  - `ConvertersTest`: a fill's stream carries 110 and 110 mg/kg; the mB balance is unchanged;
  - `WaterIntakeOutfallTest`: the intake states its contents; an outfall books them as left;
  - `StockContentsTest`: TDS with the 1.648 factor on both chlorine tags; conductivity; the four rows in the Free
    water group; a 110 mg/kg water's pH 8.32 at 25 °C; a water without hardness unchanged; `ContentsTableTest`;
  - `SpeciationTest`: section 3.1a's values (8.32, 8.34 and 7.80 at 25 °C on 110, 3000 and 1 mg/kg; 7.99 and 7.45 on
    110 mg/kg at 80 and 180 °C; 6.13 and 3.26 with 50 and 100 mg/kg HCl; 9.39 with 10 mg/kg NaOH); at zero
    alkalinity bit for bit today's;
  - `CorrosionStandardTest`: at 311 K (the law's reference), 100 mg/kg HCl on 110 mg/kg hardness reads pH 3.26 and an
    acid chloride rate of 1.11 mm/y (2.56 and 1.94 without hardness); a water without hardness exact;
  - the record: hydrogen chloride and hardness at a vessel make salt at 1.41159; where caustic stands too it takes
    the acid first; `MaterialCatalogTest` loads it [premise: the at-once transfers' test class];
  - `MaterialCatalogTest`: the two records load; a record without `maximum_per_kg_carrier` is refused;
  - `TagTransportTest`, two new cases: an open basin with an `ATMOSPHERE` loss keeps its dissolved tags; a junction
    that holds only steam passes the water's tags with its flow (P2);
  - `ConversionRulesSyncTest`.
- **Done:** intake, converter and hopper water read 110 / 110 mg/kg on the composition card and pH 8.3; hydrogen
  chloride meeting it at a vessel leaves as salt; the counters are stated.

### WP2 Fouling by hardness

- **Files:** `science/integrity/FoulingLaw`, `runtime/fluid/Integrity` (`evaluate`, about lines 915 to 975),
  `science/flowsheet/metallurgy/SheetMetallurgy.designFouling`.
- **Change:**
  - `FoulingLaw.asymptote(CorrosionDigest d, double solidShare, double hardness, boolean boilsDry)`; the two-argument
    form is removed, so every caller states a hardness. `INTAKE_HARDNESS` = 1.1e-4 kg/kg.
  - Water rows: `min(CAP, PLACEHOLDER_SHARE × (base × hardness / INTAKE_HARDNESS + solids))`.
  - `boilsDry` (S3): `CAP × min(1, hardness / INTAKE_HARDNESS)`.
  - `Integrity.evaluate`: the hardness is read at the side's colder end node (`cold`, else `node`): the `hardness` tag
    on the water carrier over the node's free water, 0 for a stock with no tags. `boilsDry` is a heat side whose
    colder end's digest is wet and whose hotter end's is not.
  - `SheetMetallurgy.designFouling`: the stream's own hardness, 110 mg/kg where the sheet states none.
  - The row's key (S5): `asymptote` takes a `keyTemperature` in place of the digest's temperature. `Integrity.evaluate`
    passes the side's hottest wall cell, a new `HeatSide.hottestWall()` beside `coldestWall()`, where the side's law
    is a `HeatSide` with a partner (a solved wall); else the digest's temperature. A sheet passes its stream's
    temperature. [premise: `Integrity.evaluate` reaches the side's law in the committed graph; WP2 reads it first.]
- **Pitfalls:** a junction's state is a relaxation state: scale the tag by the state's total over the inventory's, as
  the digest's pH read does [code: `Integrity.digest`]. `CorrosionDigest` stays as it is.
- **Moved references:** a water side on pure water 0.000175 or 0.00035 to 0; tower water by its cycles; a side that
  boils dry 0 to the cap times its hardness share.
- **Tests:** `FoulingEffectTest` (the four rows of section 3.7's table; a 30 °C stream on a 70 °C wall picks the warm
  row); `IntegrityTest` (the colder end is read; a
  side that boils dry; a stock with no tags); `FoulingAndWallTest` and `FoulingStepCarryTest` where select names them;
  the sheet's class that select returns for `SheetMetallurgy`.

### WP3 The boiler unit

Steps, each its own commit:

1. **A code move (references exact).** New `runtime/fluid/UnitPorts`: `identity(device, slot, far)`, `slot(node)`,
   `reliefPort(device)` and `reliefOwner(node)`, the arithmetic of `DesalterCut` (`BASE + 8 device + 2 slot + (far ?
   0 : 1)`, four slots a device; a safety outlet at `RELIEF_BASE + device` with `RELIEF_BASE = BASE/2`, a range
   apart). One identity range serves both units, since device identities differ.
   - The generic sites test `UnitPorts`. Line numbers are main's at 0.40.4 (`c8db37fe0`); they moved since the
     plan's first read:
     - `PhysicalRegistry`: `desalterPortOwner` (line 383, a process port's or a safety outlet's owner) and its users,
       the port owners' loop (211, 395) and the replacement ports' (697); `portCompounds`' loop (746);
     - `PhysicalFluidTopology`: the cut's `CutConnection`s (591, and 594 for the relief), the ambient seed (855),
       the guarded end (886 to 899);
     - `FluidWorldAuthority`: the port compounds (3007);
     - `runtime/control/PlantSources` (the DCS plant sheet, new in 0.40.0): `islandNodes` (about 224) and
       `desalterNode` (about 466) map a unit's port nodes to its tile. A boiler's ports need the same [premise: what
       the sheet draws for a port node it cannot map; WP3 reads `PlantSources` first].
   - Each cut serves only its own units. `DesalterCut`'s loops (`ready` line 340, `inputThrough` 361, `plans` 366,
     `booked` 472) run for every node `port` names [code]; they must skip a port whose device is no desalter unit,
     and `BoilerCut`'s the reverse, or a boiler's node gets a desalter run and a second plan.
   - `PhysicalRegistry.outlets` (line 142) keeps the desalter's four valves under `DesalterCut.cut(r)` and adds
     the boiler's under `BoilerCut.cut(r)`; lines 220, 586 and 636 test either.
   - Proof: `DesalterCutTest`, `DesalterOperationTest`, `DesalterControlsTest`, exact.
2. **Facts.**
   - `FluidDeviceSpec`, appended after the desalter's seven fields and written when one is not 0: `boilerArea` (m²,
     heated), `boilerRating` (W; 0 for a kettle), `boilerHeater` (by name: `SOLID`, `FUEL`, `ELECTRIC`, `PROCESS`,
     `COLUMN`; absent: no boiler), `boilerDelivery` (Pa), `boilerSet` (Pa), `boilerTds` (kg/kg), `boilerLimit` (0 to
     1). No design pressure: the mod has none (owner, 2026-12-08).
   - New `FluidDeviceSpec.pressureSet()`: the desalter's `controlPressure()`, else `boilerSet`. The safety valve's
     rules read it (section 3.3).
   - `BoilerCut.cut(r)`: a `RESERVOIR` with a `boilerHeater`.
   - New `runtime/fluid/BoilerUnit` on `DesalterUnit`'s pattern: one `Held` account per `BoilerCut.Nozzle`
     (`FEEDWATER`, `STEAM`, `BLOWDOWN`, `FUEL`), the contents, `scaleKg`, `heatLeft` (J, the burning item's), and
     `State` (next cycle, the level and salt samples, the plans in force, the accounts' logs).
   - New `BoilerFacts implements FactsSection`, last in `FactsSection.ALL`, `optional()`.
   - `WorldTopologyLedger`: `boilers()`, `boiler(id)`, `removeBoiler(id)`, as the desalters'.
   - `FluidCheckpointCodec`: each unit's `State` after the desalters'; `VERSION` 57.
   - Corpus image `src/test/resources/compat/fluid/schema-37-boilers/`.
3. **Compile.** `PhysicalRegistry.outlets` adds a boiler's `OutletValve`s (feed and fuel inward) on its shell's port
   classes [premise: the classes its nozzles register with]. `PhysicalFluidTopology.unitVessel` takes any vessel whose
   every listed valve is a unit's, not only the desalter's four. `BoilerCut.boundaries`: the pressures of section
   3.3's table. A kettle's shell in steam service compiles no node and no pool (`PhysicalFluidTopology`, about
   lines 217 to 226 at 0.40.4).
   - The feedwater port stands at `P_high`, 1.1 times the stored drum set.
   - A fitted safety valve, an optional accessory (section 3.3): `cutConnection`'s relief branch takes
     `UnitPorts.reliefPort`, and `BoilerCut.boundaries` stocks the relief node at the stored drum set, as
     `DesalterCut.boundaries` stocks it at the stored set. `Placement.fittedRelief`, `FluidDeviceSpec.reliefTakes`
     and `FluidNetwork`'s set and valve edits read `pressureSet()` in place of `controlPressure()`; the desalter's
     other uses of `controlPressure()` stay.
   - Tests: `DesalterCutTest` and the desalter's valve tests exact. A new `BoilerCutTest`: a boiler with no valve
     runs; a valve fitted at the default stands at 1.1 times the drum set and the boiler runs on; a drum set edit at
     or above a fitted valve's set is refused.
4. **New `science/fluid/network/BoilerTable`** (pure): the table of section 3.3, `closure(water, energy, volume)`,
   `releaseTo(water, energy, volume, floor)`, `energyAt(water, volume, pressure)`.
5. **New `science/fluid/network/BoilerLaws`** (pure): `release`, `firing`, `feed`, `blowdown` (on
   `InventoryControl.target`), `scale`, `midWall` (S6: `T_sat + q'' (1/h_boil + R + t/(2 k_w))`), with the constants
   of section 3.3.
6. **New `runtime/fluid/BoilerCut implements IslandCoordinator.Ports`** and **`BoilerOperation`**, joined with
   `Ports.both` in `FluidWorldAuthority` beside the desalters (about line 243 at 0.40.4).
   - `ready`, `inputThrough`, `booked`, `decide`, the logs and the wakes: `DesalterCut`'s, on `UnitPorts`.
   - The feed's plan: the level law's target (no `room`: the cycle takes the account whole).
   - The steam's plan: `min(cap, m/(2C))`; the blowdown's: `DesalterCut.outletRate`'s form.
   - `BoilerCut.Plans`: `pressure(id)`, `tds(id)`, `limit(id)`, NaN for none, as `DesalterCut.Plans`.
   - The cycle: section 3.3's eight steps.
7. **`Integrity.unitBooked(id, node, model, end, metalTemperature)`**, given `T_mid`; the desalter passes 0. The node needs a
   `FluidThermodynamics.State`, and so does a bath `Partner` (its donor is never null) [code]; a unit runs no flash
   on the server thread. So `BoilerTable` keeps the saturated liquid's State per grid row, built on the worker with
   the table, and the unit hands the row at or under the drum's temperature (a 1 K grid [cand]). [premise: what
   `Integrity.digest` and a bath partner read of that State. If they need the drum's own state, the unit asks a
   worker job per cycle, as the desalter's table is asked.]
8. **`EquipmentAlarm`**, appended: `HIGH_TDS`, `BLOWDOWN_HELD`, `DRUM_PRESSURE_HIGH`.

- **Pitfalls:**
  - a cycle runs only after every piped nozzle's island has booked through its tick (`portsThrough`);
  - an outlet island's slices end at the unit's cycle ticks (`inputThrough`);
  - a credit is debited from the drum at the enthalpy it states, or the energy drifts;
  - the steam island's list must hold Water before the first credit (`compounds`, `growOutlets`);
  - the gates assert `clamped() == 0` and `overdrawn() == 0`;
  - no flash on the server thread: the table comes from a worker, and a cycle waits for it as the desalter's does.
- **Tests (new):**
  - `BoilerTableTest`: the table against the model's flash at 4.5, 10 and 17 bar; the closure returns the pressure
    it was built from; monotone;
  - `BoilerLawsTest`: the release reaches the floor; a floor at the set releases nothing (the first row of section
    3.3's table); the blowdown's steady state is `S f/(b − f)` to 1 %; the scale never exceeds the hardness held;
  - `BoilerOperationTest` (on `EventPathWorld`, `DesalterOperationTest`'s pattern), one gate each:
    1. conservation per cycle: water, energy, each tag with the scale, to rounding;
    2. a header that takes less: the account stays at or under 2 C `S_cap`, the firing reaches 0, the drum peaks
       within 0.6 bar of its set;
    3. a step from 60 to 100 %: followed within two cycles;
    4. the blowdown holds 3000 mg/kg at 3.8 % of the steam;
    5. a cold start reaches the set; no hold;
    6. each nozzle unpiped in turn: the alarm of section 3.3 and no hold;
    7. the steam island certifies at a steady load (with Q1 taken);
  - `BoilerCutTest`: the unit saves exactly and a loaded world runs on, by both routes (`DesalterCutTest`'s gate 6).
- **Tests (extended):** `FluidFactsCompatTest` (the image), `FormatsTableTest`, `IntegrityTest` (a unit's metal
  temperature reaches M8).
- **Done:** the seven gates pass on a test boiler with a free heat source; no solver file is changed.

### WP4 The shell boiler

- **First reads:** where `Stills` burns an item and draws its store (the pieces to share); the ledger's door for a
  destroyed account, and `Releases`' list of burner sources [premise, review finding F23].
- **Files:**
  - `EquipmentShape.Kind.SHELL_BOILER` (appended); new `science/equipment/ShellBoilerDesign extends UnitDesign`
    (nozzles FEEDWATER, STEAM, BLOWDOWN, FUEL, the solids pair, the terminal, each placed through
    `u.radialNozzle(ProcessUnit.radial(...), r, n)`, the one radial nozzle rule `KettleDesign` uses since 0.40.0; the
    look by the main thread);
  - the heaters' shared owner: a code move out of `Stills` in its own commit; `StillRuntimeTest` and the still's
    tests stay exact;
  - `ElectricStores.Kind.BOILER` (appended), with the desalter field's draw and booking pattern;
  - `BoilerOperation`: the three heaters' heat (efficiencies 0.75, 0.85, 0.99); the fuel account is burnt whole each
    cycle at its heating value [premise: the heating value call the burners use], its mass and fluid energy booked
    as destroyed; the solid heater's item energy is `SolidFuelCatalog.energy`'s;
  - the flue: a read for the smoke, as `PrimeMovers.flue`; the SO2 of the fuel's sulfur through `Releases`;
  - the constructor, the reference item, `FlowsheetCatalog` (MODELLED), the drawings.
- **Numbers:** the table of section 3.6.
- **Pitfalls:** the fuel's heating value is on no energy account [code: `runtime-units.md`]; NO_FUEL only where a
  cycle asked fuel and got none, so a lighting boiler shows no alarm (the still's rule).
- **Tests:** `BoilerOperationTest`, new gates: each heater holds the drum against a header; NO_FUEL, NO_POWER;
  BOIL_DRY cuts the firing. `EquipmentShapeCompatTest` (`SHAPE_FIELDS` 20, `shapes-20.snbt`),
  `EquipmentLayoutGoldenTest`, `FlowsheetPaletteCoverageTest`, `ReleasesTest`; a GameTest by name.

### WP5 The kettle in steam service

- **First read:** `ExchangerCoupling` and `PassiveStepSolver.couple`: how a side whose partner is a pool books and
  debits the heat in transit, and which fields of `ExchangerRelay.Read` a bath partner needs [premise]. If a bath
  answered by a unit is not honoured, build the fallback of section 3.4 and state it in the batch review.
- **The shell's nozzles:** steam service adds none. The kettle's three shell nozzles serve the unit: FEED as
  FEEDWATER, VAPOUR_OUTLET as STEAM, LIQUID_OUTLET (past the weir) as BLOWDOWN [cand] [code: `KettleDesign`'s roles
  at 0.40.4]. A nozzle added later goes through `u.radialNozzle`.
- **Files:** `EquipmentShape` and `KettleDesign` (the shape field `Service`, by name, default `REBOILER`); the
  registration of a kettle (in steam service the shell registers with the boiler's spec fields, heater `PROCESS`,
  area `UnitRatings.tubeSurface`, and no pool); `BoilerCut.heatRead` (the bath: T_sat and the film of the unit's last
  cycle; no partner while the drum is empty or stopped); `BoilerOperation` step 2 (the transit due).
- **Pitfalls:** the bath's temperature and film are slice inputs: the unit restates them only outside 0.1 K and 1 %
  [cand], so a steady kettle certifies; R moves only in its 5e-5 steps.
- **Tests:** `ExchangerRelayTest` (a bath whose film holds a scale); new `KettleSteamTest` on `EventPathWorld`: a
  300 °C stream raises steam with level and TDS held; the duty at a 17 bar set is 0.80 of the duty at 10 bar
  (section 0); the bypass holds the outlet; a fired coil superheats the steam (P7).

### WP6 The pumparound kettle

- **Files:** `science/assembly/ColumnBlueprint` (`PA_KETTLE`, beside `PA_COOLER` at line 45; the step at line 130
  takes either); `ColumnComponents.coolerKind` (a shape field by name, default `EXCHANGER`); `ColumnOperation`;
  `BoilerOperation` (heater `COLUMN`).
- **The path:** `utilitySides` finds only registered sides outside the column [code], so the unit asks instead.
  - `ColumnOperation.owed(boiler, tick)`: the pumparound's heat due as of the tick, by the arithmetic of `heatRead`
    (the debt less the owes dated after), and its bound, the draw tray's temperature less the approach.
  - `ColumnOperation.taken(boiler, tick, joule)`: one `Owed` entry, as a side's booking makes [code: line 2143 at 0.40.4].
  - The cycle takes the lesser of what is owed and one cycle at the duty's rate, and nothing while T_sat plus the
    approach reaches the bound. The column then raises PUMPAROUND_SHORT by its existing rule.
- **Tests:** `ColumnRunTest`, two cases: a pumparound owed to a unit is taken in full at 10 bar; at 17 bar on a 220 °C
  return the unit takes nothing and the column reads PUMPAROUND_SHORT, with no hold. Sizing tests by select.

### WP7 Cooling towers

- **First read, under T1 A:** `PassiveStepSolver.againstTower` and `PortStreams.spray`. Flow into a tower by any port
  but a spray inlet is refused [code]. MAKEUP is then a spray-class inlet (its water passes the fill), or that rule
  changes (a solver file): the owner's word, with Q4.
- **Second read, which chooses the mechanism (Q4):**

  | | Mechanism | Needs | Against |
  |---|---|---|---|
  | M1 | Each valve is a hidden control valve device on its nozzle, its target set at the control cadence by a built-in loop through the controllers' graph transform (`IslandCoordinator.controls`) | [premise] a hidden device on a nozzle cell; a plan with no panel in `ControlPlans` | two more registered devices a tower |
  | M2 | Each nozzle ends at a port node with an account, and a second port on the basin's port lane gives or takes it, as a converter's ports do | `PortPlan` as it is | new accounts (facts) for a tower |
  | M3 | The basin's `OutletValve`s, planned by a plan that names its link | a few lines in `PassiveStepSolver.ports`, a hot solver file | the owner's "minimal change to the solver" |

  T1 B needs none of them.
- **Laws:** makeup `InventoryControl.target` on the basin's volume to 4/3 m, inward; blowdown the boiler's law on the
  dissolved salts the basin holds (`BoilerLaws.blowdown`), default 550 mg/kg.
- **Facts:** the TDS target with the tower's controls in `FluidFacts` (appended; absent reads 550 mg/kg).
- **Pitfalls:** new nozzles stand on free cells only; a layout change updates `EquipmentLayoutGoldenTest`; a moved
  nozzle pipe block needs the owner's approval [rules/saves.md].
- **Tests:** `CoolingTowerRuntimeTest`: a 10 MW tower holds its level and 550 mg/kg, with evaporation 4.1, blowdown
  2.7 and makeup 6.9 kg/s to 5 %; an unpiped blowdown raises HIGH_TDS and BLOWDOWN_HELD; makeup by the common inlet
  still holds the TDS. `CoolingTowerGameTests` by name.

### WP8 Control system and the page

- **Files:** `runtime/control/ControlOutput.Kind` (appended: `BOILER_PRESSURE`, `BOILER_TDS`, `BOILER_LIMIT`,
  `TOWER_TDS`), `ControlOutputs`, `ControlPlans` (to `BoilerCut.Plans`, as the desalter's in `FluidWorldAuthority`
  about line 266 at 0.40.4), `BuiltInInputs` (group `BOILER`), `FluidView.Boiler` and its held values, the page.
- **Engine schedule:** an entry's edit is a queued engine event; the page shows it pending and keeps taking input;
  the readings are the last publication's.
- **Tests:** `BuiltInInputsTest`, `ControlPlansTest`, `ControlSystemTest` (a plan moves the cycle's set and never the
  saved one; two holders give OUTPUT CONFLICT).

### WP9 to WP11

- **WP9:** the sheet's steam generator unit and the towers' rows; the sheet's water hardness (default 110 mg/kg).
- **WP10:** the chapter of section 3.12. `boiler_state` fires from `FluidNetwork.deliver`, as `still_state` does
  [code]; its condition: the drum within 2 % of its set and a steam rate above 0 [cand].
- **WP11:** the `merge-prep` skill; `FORMATS.md`; the code guide's new chapter `steam-generation.md`; the translation
  commit.

### WP12 The soil's pH and the tags on the ground

- **Rules:** `rules/saves.md` (a new name in an existing list), `rules/engine-schedule.md` (the pH solved with the
  snapshot), `rules/physics.md`.
- **First reads [premise]:** that no compound id holds a colon; that a vessel's node id is its device id, so the tag
  outs can key by the device as the compounds do; the name of the releases' test and its recorder.
- **Files:**
  - new `science/pollution/SoilWater`: the tag table (id, channel, reference or TDS factor), the two pH anchors and
    the references derived from them at class load by section 3.1a's law; a column's pH from its entries; pure, no
    Minecraft type;
  - `runtime/fluid/Releases`: `book`'s tag loop also gathers each listed tag's moles out per source, keyed by the
    device id as the compounds are (today an `Out` is made only for SO2 or particulate, keyed by the node id [code]);
    the SPILL and outfall cases pass them whole and the flare's case by its water's liquid share times the unburnt
    share, to `ground`, which adds each as `tag:<id>` with its channel amount and counts the coke fines with the
    solids; a deposit of tags alone now lands (`any`);
  - `science/pollution/GroundField.waterShares`: skips `tag:` entries, so the intake's line stays as it is;
  - `science/pollution/GroundSnapshot`: the pH per column (NaN where none) from `SoilWater`; the index stays the
    amount's (Q8 A);
  - `runtime/pollution/PollutionMeters`: the ground line with the pH; `en_us.json`
    (`pollution.icheme.meter.ground_ph`).
- **Pitfalls:**
  - The deposits are bookings only: the tags have already left the island at its boundary, so no stream gains or
    loses mass. The ground closes them per name, as it does compounds (`GroundLedger`).
  - A tag's kg goes to moles by its record's molar mass (`TagKind.molarMass`).
  - The pH solve runs once per snapshot, for the columns with a pH entry only (at most 16 384 columns [code]).
  - Accounts can be negative; only the listed tags go to the ground.
- **Tests:**
  - `SoilWaterTest` (new): the natural column reads 8.32; 2.25 kmol of acid 4.51; 1 kmol of NaOH 10.12; acid and
    NaOH at 3 kmol each 8.32; the references 7216 and 353 mol within 0.5 %, ammonium 256 mol, the salts 10 238 kg;
  - the releases' deposit test [premise: its name]: a SPILL of water carrying `acid_chloride` and `salt` deposits
    `tag:acid_chloride` (CORROSIVE) and `tag:salt` (TOXIC) with their weights; a vent books no ion tag; a flare's rain
    carries the unburnt share; clean water deposits nothing, as today;
  - `GroundSnapshotTest`: a column holding `tag:acid_chloride` publishes its pH, one without publishes none; the
    index is today's (Q8 A);
  - `PollutionStoreTest`: a `tag:` entry round-trips;
  - `GroundFieldTest` [premise: its name]: `waterShares` of a column holding `tag:` entries lists only its compounds,
    so the intake's line is unchanged.

## 9. Ruled out, and why

- **The drum as an island vessel with three built-in valves** (the last revision): it needed the first planned pressure
  valve, the level planned in the interval solver, a pool scale in the checkpoint and a relay read for pools. The cut
  needs none.
- **Scale kinetics** (vessel precipitation, Hasson's series law, an Arrhenius wall law): instant precipitation serves
  (S1), and the hours come from throughput and the existing Kern–Seaton step.
- **A sludge tag, a carbonate and sulfate split:** the drum precipitates all hardness; S1 states the cost.
- **A superheater unit:** existing coils superheat.
- **A PID or a tick controller:** AGENTS.md; dead-beat laws on the unit's own contents serve.
- **An electrode boiler:** it couples power to TDS in a way the player cannot see.
- **A soil effect of its own** (a growth or spoil rule keyed on the pH): the index's existing effects act on the tags'
  amount (section 3.13).
- **A pH term in the published index** (Q8 B): an acid column's stored amount would be its salinity alone, so
  `cap`, the ledger and the spread would follow another number than the effects read. The owner took A (2026-12-08).
- **The intake drawing the ground's tags** (`GroundField.draw`, built for G5): the owner kept the intake out
  (2026-12-08).

## 10. Sources

Open, read for this plan:
1. Jamialahmadi, M. and Müller-Steinhagen, H., "Crystallization Fouling", Encyclopedia of Desalination and Water
   Resources (DESWARE), sample chapter: https://www.desware.net/sample-chapters/d03/D03-013.pdf. Read: aragonite Ksp(T)
   after Plummer and Busenberg; the CaSO4 hemihydrate correlation; inverse solubility; precipitation at the hot wall.
2. Berce, J., Zupančič, M., Može, M., Golobič, I., "A Review of Crystallization Fouling in Heat Exchangers", Processes
   2021, 9, 1356 (open access):
   https://psecommunity.org/wp-content/plugins/wpor/includes/file/2302/LAPSE-2023.5350-1v1.pdf. Read: the rate laws, the
   boiling microlayer, no asymptote for hard scale.
3. Spirax Sarco, "Controlling TDS in the boiler water"; Engineering ToolBox, "Boiler blowdown", "Blow down rate", "Total
   dissolved solids":
   - https://www.spiraxsarco.com/learn-about-steam/the-boiler-house/controlling-tds-in-the-boiler-water
   - https://www.engineeringtoolbox.com/boiler-blowdown-d_908.html
   - https://www.engineeringtoolbox.com/blow-down-rate-d_1063.html
   - https://www.engineeringtoolbox.com/total-dissolved-solids-d_1062.html
4. Lenntech, "Scaling in boilers": https://www.lenntech.com/applications/process/boiler/scaling.htm.
5. Engineering ToolBox thermal conductivities (boiler scale 1.2 to 3.5 W/mK); a boiler-operator guide (carbonate 0.9 to
   2.6). Secondary sources.
6. USGS hardness classes: soft 0 to 60, moderately hard 61 to 120, hard 121 to 180 mg/L as CaCO3.
7. Najibi, S.H., Müller-Steinhagen, H., Jamialahmadi, M., "Calcium carbonate scale formation during subcooled flow
   boiling", J. Heat Transfer 119 (1997) 767–775, https://doi.org/10.1115/1.2824181 (the owner's copy). Read: the
   deposition model (equations 11, 16 and 42), table 3 (K_r0 9.8e11 m⁴/(kg s), E 122150 J/mol, deposit 1.942 W/mK and
   2705 kg/m³), table 2 and the measured fouling rates (figures 6 and 13).

8. U.S. EPA, "Aquatic Life Ambient Water Quality Criteria for Ammonia – Freshwater 2013", EPA 822-R-18-002 (the
   republication of EPA-822-R-13-001):
   https://www.epa.gov/sites/default/files/2015-08/documents/aquatic-life-ambient-water-quality-criteria-for-ammonia-freshwater-2013.pdf.
   Read: Table 5a, the acute criterion with Oncorhynchus present, 1.4 mg TAN/L at pH 8.3 and 25 °C; Table 6, the
   chronic criterion, 0.35 mg TAN/L. The Federal Register notice (78 FR 52192,
   https://www.govinfo.gov/content/pkg/FR-2013-08-22/html/2013-20307.htm): 17 and 1.9 mg TAN/L at pH 7 and 20 °C.

To read, for the soil's anchors (section 3.13; taken from search summaries):
1. USGS Water Science School, "Saline Water and Salinity":
   https://www.usgs.gov/special-topics/water-science-school/science/saline-water-and-salinity. Its classes: fresh below
   1000 ppm, slightly saline 1000 to 3000, moderately 3000 to 10 000, highly 10 000 to 35 000. The page refused an
   automated read (HTTP 405).
2. USDA NRCS, Soil Survey Manual (Agriculture Handbook 18), the soil reaction classes: very strongly acid 4.5 to 5.0,
   very strongly alkaline above 9.0. Not opened.

Paywalled, a second check only:
1. Najibi, S.H., Müller-Steinhagen, H., Jamialahmadi, M., "Calcium sulphate scale formation during subcooled flow
   boiling", Chem. Eng. Sci. 52 (1997) 1265–1284, https://doi.org/10.1016/S0009-2509(96)00505-2: the same for sulfate.

No longer needed: Hasson et al. 1968 (https://doi.org/10.1021/i160025a011) and Helalizadeh et al. 2000
(https://doi.org/10.1016/S0255-2701(99)00073-2), both for the kinetics this revision removes.
