# Steam generation: water hardness, boiler units, scale and tower control

Status: plan for the owner, 2026-12-04, third revision (the boiler as a cut unit, no scale kinetics). Nothing built.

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
   Nothing new enters the Newton solve: no reaction record, no solid in an island, no new solver term. The tag pass
   carries two more tags on water islands. A tag has no mass, volume or heat, so no flash, step, certificate or identity
   reads it [code: `solutes-reactions.md`]. Its cost on a water island is measured first (WP1, [premise]).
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
   - Two of the four paywalled papers are no longer needed. With one hardness tag as CaCO3, κ rests on the carbonate
     boiling paper; the sulfate paper is a second check (section 10).
6. **Simplify again, with a boundary cut like the desalter.** Done: the boiler is a unit like the desalter unit
   (section 3.3). The solver sees only kinds it has: fixed boundary nodes at set pressures and planned mass valves
   [code: `DesalterCut`]. The kettle's tube side gets one heat law against the boiler, the reverse of the exhaust
   coil's. Section 4 lists everything the solver sees; section 5 states what the cut gives up.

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
  coking];
- the heated surface at 40 kW/m² [cand]; scale at 2000 kg/m³ and 1 W/mK [cand, inside the source range].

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
  Kern–Seaton over `fouling.asymptoteProcessHours` (500); a resistance with no mass [code].
- **The desalter unit** is the cut this plan copies [code: `DesalterCut`, `DesalterOperation`]:
  - its vessel is no node of any island; each nozzle's line ends at a fixed boundary node with an account;
  - an inlet's node is a void whose planned valve takes into its account; an outlet's node is a generator that gives its
    account into the line, each cycle's credit flat over the next cycle; a full downstream shuts what feeds it (`room`);
  - a port node stands at its vessel's set pressure, compiled from the registration: a fact, not a live pressure;
  - an outlet's plan states its stream by enthalpy per mole (`PortPlan.enthalpy`), with its tags;
  - the cycle runs every 100 ticks of committed time, arithmetic on the server thread; mass, components, tags and
    energy are exact by construction.
- **The exhaust coil** (`ExhaustCoil`): one heat side whose heat comes from outside, booked as its `HEAT` boundary, its
  gas a slice input from the turbine [code]. It is the precedent for the kettle's tube side here.
- **The kettle.** Tubes form a heat side; the shell is a vessel with a `Pool` on its own island [code].
- **The batch still's heaters** `SOLID`, `LIQUID`, `ELECTRIC`, with alarms NO FUEL, NO POWER, OVERHEAT, BOIL DRY; a coal
  item is 1600 burn ticks × 1.45e6 J = 2.32 GJ (`joulesPerBurnTick`) [code].
- **Cooling towers** (`INDUCED_DRAFT_COOLING_TOWER`, `NATURAL_DRAFT_COOLING_TOWER`) are open reservoirs on the island; the
  fill's exchange is in the Newton residual and its evaporation an `ATMOSPHERE` boundary; return and makeup share one
  inlet; no float valve; basin depth 4/3 m [code: `cooling-towers.md`].
- **Column pumparounds.** The cooler is an exchanger only; the column owes the duty to the utility side outside
  (`utilitySides`: an outside side whose partner is inside) [code].
- **Planned mass valves** exist: the converter's per slice, the blanketing valve per step, the prime mover's fuel valve
  per slice (`ValveSource.CONVERTER`, `BLANKET`, `ENGINE`) [code].

## 3. Design

### 3.1 Water tags (data)

Two new `solutes` records, carrier `water`, class `dissolved`, distribution `profile`, default 0, no identity:

| Id | What | Basis | Unit shown |
|---|---|---|---|
| `hardness` | calcium and magnesium, dissolved or as sludge | as CaCO3, 0.10009 kg/mol | mg/kg |
| `dissolved_salts` | the soluble rest: sodium chloride, sulfate and bicarbonate | as NaCl, 0.05844 kg/mol | mg/kg |

- Readings per kg of the stock's liquid water: each tag; TDS = hardness + dissolved salts + the crude unit's `salt` on
  the water (so desalter brine reads true); conductivity = TDS/0.7 µS/cm, display only.
- A boiler's blowdown carries its sludge as `hardness`: the tag means hardness in any form. Its TDS reading then counts
  only `dissolved_salts` and `salt` (the unit states that its hardness is precipitated).
- Both are stranded `water`: in a vessel whose water holds no liquid, a dissolved tag with no target stays where it is
  [code: `TagTransport.strand`].
- No sludge tag, no carbonate and sulfate split (S1).

### 3.2 Moderate water from Minecraft

- The water rule's `to_icheme` gets a new append-only field `contents`: hardness 110, dissolved salts 110 mg/kg
  (USGS "moderately hard" is 61 to 120 as CaCO3 [src 6]). The intake's spec (`Placement.waterIntake`) states the same.
- `Converters` and the hopper get a contents path for their fill (WP1).
- Water made by combustion or reaction stays pure; an untagged stock holds the default 0.
- The reverse conversion books the tags at the boundary, as every tag that leaves is booked.

### 3.3 The boiler unit (the cut)

A boiler's drum is no node of any island. It is a unit with its own contents, cycled like the desalter unit. A kettle
in steam service and the shell boiler are both boiler units; they differ only in their heat source.

```
  feed island                 boiler unit (no island node)                 steam island
  pump ──► valve ──► [void]   ┌──────────────────────────────┐   [gen] ──► steam header
           BOILER_FEED  │     │  drum: water, energy, tags,  │     ▲      (delivery pressure,
                        └────►│  scale; level, blowdown and  │─────┘       h_g of the drum)
                     account  │  firing laws; cycle 100 ticks│  account
  fuel island                 │                              │                blowdown line
  fuel ──► valve ──► [void] ─►│  heat in: firing, or the     │─────► [gen] ──► outfall / flash
           BOILER_FUEL        │  kettle tube side's HEAT     │  account
                              └──────────────────────────────┘
                                     ▲ heat booked by the kettle's tube side (process island)
```

**Nozzles and port nodes** (each line ends at one fixed boundary node with an account):

| Nozzle | Node | Pressure (a fact) | What flows |
|---|---|---|---|
| FEEDWATER | void, planned mass valve `BOILER_FEED` | the drum's design pressure [cand] | the feed into its account, at the level law's target times its room |
| STEAM | generator | the delivery pressure (a player setting) | the steam account, stated by enthalpy: h_g at the drum's pressure, so it leaves at the delivery pressure throttled |
| BLOWDOWN | generator | the delivery pressure | the blowdown account: drum liquid with its tags, by enthalpy (it flashes in the line, as real blowdown does) |
| FUEL (fuel heater) | void, planned mass valve `BOILER_FUEL` | as the prime mover's fuel void | the fuel the firing asks |

The steam port's pressure is the built-in steam valve: the drum stands at its own pressure inside the unit, and the
network sees the steam throttled to the delivery pressure, superheated (section 1.4). The thermal model is the unit's
drum energy balance and the isenthalpic throttle.

**The cycle** (every 100 ticks of committed time, once the nozzles' islands have booked through its tick; arithmetic on
the server thread). The drum's water properties are the network model's: `FluidThermodynamics.saturationTemperature`
(the model's own curve) [code], and a table of the saturated liquid's and vapour's enthalpy, energy and volume per
pressure, built once per model on a worker from the model's own flash and cached, as the cooling tower's calibration is
cached per model view [code: `TowerTransfer.calibration`]. The cycle interpolates the table. Energy stays exact because
the unit debits the very enthalpies it states at its ports; the table's error shows only in the drum's pressure and
temperature, as the desalter table's lag does.
1. Take the feed account into the drum: water, tags, enthalpy.
2. Add the heat: the firing's (fired, electric) or the heat the kettle's tube side booked (section 3.4).
3. Close the drum at saturation from its water mass and energy: pressure, temperature, steam made.
4. Precipitate all hardness at once. Of the hardness the evaporated water leaves behind, the share κ joins the scale
   load (a `DEPOSIT` booking, exact); the rest stays as sludge in the drum water.
5. Credit the steam account with the steam the drum releases by the steam law; credit the blowdown account by the
   blowdown law.
6. Plan the next cycle: the feed valve's target, the fuel valve's target, the firing.

**Laws** (dead-beat on the unit's own contents; no PID):
- **Level:** the feed target is `InventoryControl.target` on the drum's water to its fixed level: the balance flow
  (steam + blowdown) plus the error over the horizon. The level is a design fact with no handle: a kettle's bundle top
  plus 0.1 of the shell's diameter; a shell boiler's 0.65 of its diameter.
- **Blowdown:** `B = (S c_f + M (c − c_t)/τ) / (c − c_f)`, clamped from 0 to `B_max`, with c the drum's TDS, c_f the
  feed's, M the drum's water and τ the horizon; 0 until c > 1.05 c_f. At steady state it is `S f/(b − f)`. Default
  target 3000 mg/kg (about 4300 µS/cm), inside the ASME and ABMA bands up to 30 bar and the shell boiler range [src 3];
  the player sets 500 to 5000.
- **Firing** (fired, electric): `Q = clamp(Σ out h − Σ in h + (U*(P_drum,set) − U)/τ, 0, rating × limit)`. It holds the
  drum pressure; the steam rate is the header's demand.
- **Steam release:** the unit's own credit rule tops the steam account up to a holdup of two cycles at the drum's
  present steam rate [cand]. When the header takes less, the account stays full and the rule releases nothing more; the
  drum's pressure rises and the firing falls. A kettle's drum then rises toward its stream's temperature and its duty falls (self-limiting).
- **Pressures:** the drum's set point `P_drum,set` is a handle; the delivery pressure is a player setting (a fact; a
  change recompiles the port, as the desalter's set does). The drum's set stays at least 0.2 bar above the delivery
  [cand], so the throttled steam is single-phase below 30 bar.

**Scale and its effects:**
- The scale load (kg/m² of the heated surface) is a fact of the unit; R = load/(ρ_s k_s), in steps of 5e-5.
- Fired and electric: the heat flux is imposed, so the metal stands at `T_m = T_sat + q''_peak (1/h_boil + R)`.
  q''_peak 200 kW/m² (furnace tube) or 100 (element) [cand], h_boil 5000 W/m²K [cand]. At R 0.0005: 320 °C; at the cap
  0.002: 620 °C, past carbon steel's 540 °C [calc; limit code]. The overheating failure is the integrity record's
  [premise: how a unit, which is no island node, reaches the M8 law; WP3 reads it].
- Kettle: R joins the drum side of the tube side's law (section 3.4).
- Removal: the cleaning batch's acid wash (on hold) takes a scale mass as CaCO3, which this load is.

**Alarms** (`EquipmentAlarm`, appended by name): HIGH_TDS (blowdown at `B_max` and TDS above the target plus 10 %),
BLOWDOWN_HELD (the blowdown line takes nothing), DRUM_PRESSURE_HIGH (above the design pressure). Reused: LEVEL_LOW
(the feed falls short), BOIL_DRY (below the low-low level: the firing is cut), NO_FUEL, NO_POWER, FLAME_OUT.

**Page:** pressure (drum and delivery), level, TDS and conductivity, hardness and sludge, steam, feed and blowdown
rates, firing, the scale (load, resistance, metal temperature); entries for the drum pressure, the delivery pressure
and the TDS target; "Controller: <value>" under an entry a control plan holds.

### 3.4 The kettle in steam service

- `KettleDesign` gets a shape field `service`: `REBOILER` (default, today) or `STEAM_GENERATOR`, saved by name,
  append-only. In steam service the shell is a boiler unit (section 3.3), not a vessel on an island. The reboiler service
  is unchanged.
- **The tube side** stays a heat side on its process island. Its partner is the boiler's water: a bath at the drum's
  T_sat with film h_boil and the scale R, both slice inputs from the unit's last cycle. The heat leaves as the side's
  `HEAT` boundary, the reverse of the exhaust coil's, and the unit takes exactly that heat at its cycle.
- **Tube-side control:** the existing outlet temperature control through the bypass [code] holds the process side; the
  drum pressure handle moves the duty: Q = C (T_in − T_sat)(1 − exp(−UA/C)) [calc form]. The built-in controller never
  moves the pressure by itself, so the two loops never fight; a control box may cascade one onto the other.
- The reboiler case (steam in the tubes, bottoms in the shell) is unchanged and is the consumer of this steam; its
  condensate goes back to the boiler feed. The tutorial teaches this loop.

### 3.5 A kettle on a column pumparound

- `ColumnBlueprint`: the pumparound step accepts `PA_COOLER` or a new form `PA_KETTLE` (a kettle in steam service, tube
  side held by the column). `ColumnComponents` saves a per-pumparound `coolerKind`: `EXCHANGER` (default) or `KETTLE`.
- The column holds the tube side and sets the duty. There is no utility side outside: the duty is owed to the boiler
  unit, which takes it at its cycle. This is a new path in the column runtime, beside `utilitySides`.
- **Ceiling:** the unit takes nothing while T_sat + the approach reaches the draw tray's temperature, which gives
  PUMPAROUND_SHORT, not a hold.
- **Sizing:** the simulator sizes it on the draw curve against T_sat(P_set) plus the approach. An HVGO pumparound
  returning at 220 °C can raise 10 bar steam (approach 40 K) but not 17 bar (16 K, below a 20 K approach) [tab].

### 3.6 The shell boiler: solid, fuel and electric

- One new kind `SHELL_BOILER`: a packaged fire-tube boiler on saddles, heater `SOLID`, `FUEL` or `ELECTRIC`. Sizes 0.5 to
  20 t/h (about 0.35 to 14 MW) [cand]; design pressure LP or MP; a lying drum 1.2 to 3.8 m across.
- Nozzles: FEEDWATER, STEAM, BLOWDOWN; FUEL (fuel heater); SOLIDS_INLET and SOLIDS_OUTLET for ash (solid); a power
  socket (electric); a stack on the rear smoke box (solid and fuel).
- Heaters reuse the still's pieces, moved to one shared owner: items from a slot (solid); the fuel void and its planned
  valve, as the prime mover's (fuel); the FE store, as the desalter's field (`ElectricStores`, electric). The flue books
  its release as the prime mover's direct stack does [premise, WP4 reads it].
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

- `FoulingLaw`'s water rows are multiplied by the stream's hardness over the intake water's 110 mg/kg, read from the
  digest of the node the law already reads. Everything else stays: keyed on the stream's temperature, Kern–Seaton over
  500 h, the 5e-5 steps, the cap 0.002, the particulate part, no mass (S2).

  | Water on the wall | Hardness | Cool stream (≤ 50 °C) end value | Warm stream end value |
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
  never [calc].
- **Where the hardness goes when water boils dry on an island.** In a vessel (a still pot boiling water dry) a dissolved
  tag with no liquid water to ride stays in the vessel [code: `TagTransport.strand`]. Along a passage whose outlet
  carries no liquid (a once-through coil) the tag pass's behaviour was not read [premise]; WP2 reads it first. If the
  tags stall at the coil's inlet node, S3 keeps the resistance and the tags pile up there, a mass error the owner should
  see; the fix then is the dry-out deposit of the last revision, booked at the side.
- `SheetMetallurgy` also calls `FoulingLaw.asymptote` [code]. A sheet's water stream with no hardness stated takes the
  intake's 110 mg/kg, so a sheet sizes water exchangers as today.
- Moved results: pure water no longer fouls (today 0.000175 or 0.00035); water from the intake fouls as today; tower
  water fouls by its cycles.

### 3.8 Cooling towers

- Both kinds get two basin nozzles (T1 A): MAKEUP with a built-in float valve `TOWER_MAKEUP`, and BLOWDOWN with a built-in
  valve `TOWER_BLOWDOWN`. Both are planned mass valves per slice, as the converter's [code], on the island: no unit, no
  solver term. A placed tower refreshes to the new layout and never overwrites another block [code: `rules/saves.md`].
- Makeup: `InventoryControl.target` on the basin to its operating depth (4/3 m, fixed, no handle).
- Blowdown: the boiler's law on the basin's TDS. Default target 550 mg/kg, 2.5 cycles (S4): cool walls end at 0.00044,
  under FOULED.
- A 10 MW tower at 2.5 cycles evaporates 4.1 kg/s; blowdown 2.7 kg/s, makeup 6.9 kg/s (drift omitted) [calc].
- The common inlet keeps taking return water; makeup piped there still works, without the float valve.
- Alarms HIGH_TDS and BLOWDOWN_HELD; channels `tds`, `makeup_flow`, `blowdown_flow`; handle `TOWER_TDS`.

### 3.9 The control system

- **Channels** (`BuiltInInputs`, group `BOILER`): `drum_level`, `drum_pressure`, `delivery_pressure`, `tds`,
  `steam_flow`, `blowdown_flow`, `feed_flow`, `firing` (fired and electric), and one `alarm_<name>` per alarm. The
  simple loop form never regulates on a composition; a program's search law may [code].
- **Handles** (`ControlOutput.Kind`, appended): `BOILER_PRESSURE` (the drum's set, Pa, within the design pressure and at
  least the delivery plus 0.2 bar); `BOILER_TDS` (500 to 5000 mg/kg); `BOILER_LIMIT` (the firing limit, 0 to 1, fired
  and electric; 0 is off); `TOWER_TDS`. Plans are never saved and never change the saved set points, as the desalter's.
- The delivery pressure has no handle: a change recompiles the port. The level has no handle.

### 3.10 Saves and formats

Every new fact goes through `rules/saves.md`; `FORMATS.md` rows change in the same commits.
- **Facts:** the boiler units' section, appended inside one facts-schema bump, as `DesalterFacts`: per unit its nozzle
  accounts, its drum contents (water, energy, tags), its scale load, its set points (drum and delivery pressure, TDS
  target, firing limit) and the solid heater's heat left in its item. Towers: the TDS target.
- **Shape fields,** append-only with defaults: kettle `service` (REBOILER); the `SHELL_BOILER` kind; `ColumnComponents`
  `coolerKind` (EXCHANGER); the towers' two nozzles (a layout change).
- **State:** the boiler cycles' engine state, saved apart; the new valve sources in the checkpoint. One state-format
  bump.
- **Wire:** `FluidView.Boiler`, the new channels and handles; one protocol bump, no compatibility work.
- **Data with no identity:** the two solute records and the water rule's `contents`.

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

## 4. What the solver sees

- New fixed boundary nodes at set pressures, and planned mass valves on the runs into or out of them: kinds that exist
  (the desalter's ports, the converter's and the prime mover's valves).
- One new heat law: the kettle's tube side against a bath whose temperature, film and scale are slice inputs (the
  exhaust coil's pattern, heat leaving).
- The column's pumparound duty owed to a unit: column runtime, not solver.
- The towers' two planned mass valves: dispatch plans, not solver terms.
- `FoulingLaw` reads one tag: the walls' cadence, not the solver.

Gone since the last revision: the reaction records and their tag-pass terms, the wall kinetics and its bound, the first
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
- **The port's pressure is a fact:** a drum pressed below its set shows as less steam, not as a lower port pressure.
- **The pumparound kettle needs a column runtime path** (section 3.5) instead of the existing `utilitySides`.

## 6. Pitfalls

- **A gas outlet that is not taken** [premise]: the desalter's outlets carry liquid and gas, credit-based, and `room`
  scales only inlets. That a steam account the header does not take stays full, and the unit's credit rule then holds
  the steam in the drum, is tested first (WP3).
- **The steam's state:** stated by enthalpy at the port, never by T and P (saturation is phase-ambiguous by T and P).
  The 0.2 bar margin keeps it superheated below 30 bar; wet steam above that is still a valid stream.
- **Certificates:** a change of a slice input ends a certificate [code: `heat-units.md`]. The tube side's T_sat and h_boil
  move with every cycle, so they take a deadband [cand: 0.1 K and 1 %], as a shaft train's speed has
  (`ShaftTrain.SPEED_DEADBAND`, 1e-3) [code]; R moves only in its 5e-5 steps. Planned valve targets keep the existing
  valve deadband (`PassiveStepSolver.VALVE_DEADBAND`, which `DesalterCut` uses) [code].
- **A set-flow feed pump:** `ControlConstraints.moverBounds`: a set-flow pump (a `Mover` that is not a `Machine`) bounds a
  flow valve in series, and a valve whose target lies above that bound cannot regulate [code]. Behind one, the feed or
  makeup valve holds only while the pump's set flow exceeds what the level asks. WP3 and WP7 test both pump types.
- **Start-up:** the blowdown law is clamped until c > 1.05 c_f. A drum below its low-low level cuts the firing.
- **Tag cost** [premise]: WP1 reads the tag pass's counter on a water island before and after the tags.

## 7. Decisions

### 7.1 For the owner: physics simplifications (AGENTS.md: each with its effect in numbers)

| # | Simplification | Effect in numbers | Recommendation |
|---|---|---|---|
| S1 | Instant precipitation, one hardness tag: all hardness precipitates in the drum; no kinetics, no sulfate solubility | With the earlier constants: blowdown 3.95 → 3.81 % of the steam, first FOULED 504 → 491 h. The TDS reads the dissolved sulfate (0.1 g/kg at 10 bar) low, 3.6 % of 3000. κ 0.015 restores 505 h | yes |
| S2 | Scale on other walls stays a resistance with no mass, keyed on the stream's temperature, scaled by hardness | The mass not booked is about 0.7 % of the hardness passing (100 m², 80 °C, 50 kg/s). Moved: pure water stops fouling; intake water as today; tower water by its cycles | yes |
| S3 | A once-through boiling side ends at the cap times min(1, hardness/110) | FOULED after 144 h on intake water; never on condensate. Rests on a premise: where the tag pass leaves the hardness when the outlet carries no liquid (section 3.7) | yes, after WP2's read |
| S4 | Towers: default TDS target 550 mg/kg (2.5 cycles); the hardness factor linear | Cool walls 0.00044 (under FOULED), warm walls 0.00088 (over). Existing tower plants, whose water was pure, foul 2.5 times today's at the default, once their blowdown is piped (T1) | yes |

### 7.2 For the owner: one layout choice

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
- Default boiler TDS 3000 mg/kg flat (the alternative: the ASME band of the design pressure).
- One `SHELL_BOILER` kind with three heaters; grate and fluidised-bed boilers stay drawings.
- The player's feed pump; no built-in pump.
- No foaming law; Souders–Brown carry-over does not apply inside a unit, so none.
- Removal by the cleaning batch's acid wash (on hold); the next package is water treatment (an ion-exchange softener).
- Later: CO2 from bicarbonate into the steam, silica, under-deposit attack, sludge settling and bottom blowdown.

## 8. Work packages

Test runs follow AGENTS.md: classes by `node tools/merge-lane/affected.mjs select`, one final lane per batch.

1. **WP1 Water tags and sources.** The two records; `TagUnits` rows; `StockContents` TDS and conductivity; the water
   rule's `contents` and its parser; the contents path in `Converters`; the intake's contents; the composition card.
   First: the tag pass's counter on a water island before and after. Tests: `StockContentsTest`, `MaterialCatalogTest`,
   the conversion rules' tests, a tag-pass test of an evaporating basin keeping its tags.
2. **WP2 Fouling by hardness.** First: read what the tag pass does with water tags along a passage whose outlet carries
   no liquid (S3's premise). Then the hardness factor, as a second argument `hardness` (mg/kg) to
   `FoulingLaw.asymptote` (`CorrosionDigest` has no tag field and stays as it is), read by `Integrity` from the node's
   tags and by `SheetMetallurgy` from the sheet stream (default 110); the once-through rule. Tests: `FoulingEffectTest`,
   `IntegrityTest`, the sheet metallurgy tests; the moved references stated in the review.
3. **WP3 The boiler unit.** The cut's ports (`BoilerCut`) and cycle (`BoilerOperation`), the unit's facts and state, the
   laws (level, blowdown, firing, steam release), the throttle by enthalpy, the scale and its metal temperature, the
   alarms. First: a steam outlet on a header that takes less (the premise of section 6). Tests: the unit cycle's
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
   `column-run.md`), `FORMATS.md`, CHANGELOG, translation commit.

Order: WP1, then WP2 and WP3 side by side; then WP4, WP5 and WP7 side by side (separate files); WP6 after WP5; WP8 to
WP10 beside them.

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

Paywalled, for the owner to fetch. With the kinetics gone only κ needs data; the first paper is the one to fetch, the
second a check:
1. "Calcium carbonate scale formation during subcooled flow boiling", J. Heat Transfer 119 (1997) 767–775,
   https://doi.org/10.1115/1.2824181: the carbonate boiling deposition (κ).
2. Najibi, S.H., Müller-Steinhagen, H., Jamialahmadi, M., "Calcium sulphate scale formation during subcooled flow
   boiling", Chem. Eng. Sci. 52 (1997) 1265–1284, https://doi.org/10.1016/S0009-2509(96)00505-2: the same for sulfate.

No longer needed: Hasson et al. 1968 (https://doi.org/10.1021/i160025a011) and Helalizadeh et al. 2000
(https://doi.org/10.1016/S0255-2701(99)00073-2), both for the kinetics this revision removes.
