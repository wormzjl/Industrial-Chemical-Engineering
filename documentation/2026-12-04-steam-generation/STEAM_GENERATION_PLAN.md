# Steam generation: water chemistry, scale, boilers and their controls

Status: plan for the owner, 2026-12-04. Nothing built.

Number labels: **[src]** read from a source in section 9; **[tab]** typed in from standard steam tables
(IAPWS-IF97 values), not computed by the mod's `IF97` module; **[calc]** computed here from the laws of this plan (`tmp/steam-research/calc/table.py`, scratch);
**[cand]** a candidate constant for the owner, calibrated to a stated anchor; **[code]** read from the code.

## 0. Summary

1. Minecraft water gets a moderate hardness. In the code today, the world water intake, the fluid converter and the
   liquid hopper all give pure H2O, with no dissolved content [code]. This plan makes them give "moderately hard" water: 85 mg/kg carbonate hardness (as CaCO3), 34 mg/kg permanent
   hardness (as CaSO4) and 110 mg/kg other dissolved salts. That is 230 mg/kg of dissolved solids and 110 mg/kg total
   hardness as CaCO3 (USGS "moderately hard" is 61 to 120 [src]).
2. Four water tags are added: three dissolved and one suspended `sludge`. Steam leaves without them, so they concentrate
   in what does not boil. This uses the existing rule that a dissolved tag rides only the liquid [code].
3. Scale is a mass on the wall, booked from the tags with exact conservation. It is booked the way the salt and coke
   loads are booked today. There are three laws:
   - hot water on a wall above 50 °C: the series law of Hasson, bounded by today's Kern–Seaton approach, so a water
     exchanger ends near today's values: below them on cool walls, above them on hot walls;
   - a boiling surface: the deposit is a share κ of the hardness that the evaporating liquid carries to the wall, with
     no bound short of the cap;
   - a coil that boils dry: everything that is not volatile stays on the coil.
   The wall law replaces the placeholder water rows of `FoulingLaw`.
4. A boiler is a vessel on its island with three built-in valves:
   - **feedwater**: holds the level fixed at the design height;
   - **blowdown**: holds the dissolved solids at a target (default 3000 mg/kg);
   - **steam**: on a kettle it holds the drum pressure. On a fired or electric boiler the firing holds the drum, and
     the valve keeps a floor under it.
   They are planned valves with dead-beat laws: no PID, nothing on the tick. The drum's own UV flash is the thermal model.
5. Three heat sources feed the same boiler core:
   - **kettle (steam generator service)**: process heat in the tubes;
   - **shell boiler**: one new kind with a solid, fuel or electric heater, using the batch still's heater machinery;
   - **grate and fluidised-bed boilers**: these exist as drawings only and stay that way for now.
6. A kettle becomes a valid pumparound cooler. The column holds the tube side, and the pool, outside the column, is owed
   the heat. This is the reboiler's arrangement with the roles swapped.
7. Each boiler offers to the control system:
   - readings: level, dissolved solids, pressure, steam, blowdown and firing;
   - set point handles: pressure and dissolved solids. The level has no handle.
   - new alarms, appended by name.
   A new Field Guide chapter "Steam" covers the system.
8. Steady state of the reference boiler: 10 bar, moderate water, the default target [calc].
   - 26 cycles of concentration;
   - blowdown 4.0 % of the steam;
   - 0.5 % of the duty lost in blowdown;
   - 2.2 g/kg of sludge in the drum;
   - 26 % of the hardness deposits;
   - FOULED (0.0005 m²K/W) after 504 process hours. The anchor is the same 500 h that surface coking uses.
9. Section 6 lists fifteen decisions. Five need the owner: D3 (the scale law and its bound), D5 (the steam valve's
   role), D9 (superheat), D11 (cooling tower basins) and D12 (once-through coils). The other ten are taken, open to veto.
   D3's constants are anchored only on game targets, because the kinetic papers are paywalled. Section 9 gives their
   DOIs.

## 1. The physics

### 1.1 Why boiler water scales

- Natural water carries calcium and magnesium (hardness), bicarbonate (alkalinity), sulfate, chloride, sodium and silica.
  Steam leaves almost pure, so each species not volatile in the drum concentrates. The cycles of concentration are
  CoC = c_boiler / c_feed [src: Spirax, Engineering ToolBox].
- **Carbonate (temporary) hardness.** Heating drives CO2 off bicarbonate: Ca(HCO3)2 → CaCO3 + CO2 + H2O. Calcium carbonate
  has an inverse solubility. Aragonite's √Ksp falls from 6.8 mg/kg at 25 °C to 2.6 at 100 °C and 0.43 at 180 °C [calc on
  Plummer and Busenberg's Ksp(T) in src 1]. In a boiler it all precipitates. Hard water heated beyond about 50 °C scales
  heat-exchanger walls [src: Hasson et al., cited in search results].
- **Permanent (sulfate) hardness.** Above about 40 °C, calcium sulfate's solubility falls with temperature [src 1]. The
  hemihydrate correlation of Najibi [src 1] gives 0.87 g/kg at 100 °C, 0.108 at 180 °C (10 bar), 0.057 at 204 °C (17 bar)
  and 0.017 at 250 °C [calc]. It precipitates only once concentrated: "when heated and concentrated".
- **Salt raises the sulfate solubility.** The correlation has an ionic-strength factor 10^(b z), b = −6.5832 + 0.0226 T.
  The extracted text lost its root signs; z = √I/(1 + 1.5√I) is the probable form. At 180 °C the factor is 2.5 at 1000,
  4.1 at 3000 and 5.5 at 5000 mg/kg of NaCl [calc]. The plan leaves the factor out, a simplification for the owner (D3).
  Taking it in would change the default boiler as follows [calc, `tmp/steam-research/calc/ionic.py`]. The deposit
  hardly moves, because the boiling law takes sulfate dissolved and as sludge alike. The dissolved sulfate reads
  0.34 g/kg higher in the TDS, so the blowdown rises from 3.95 to 4.51 % of the steam and FOULED comes at 554 h, not 504.
- **Where it deposits.** The hottest water is the layer at the heated wall, so precipitation starts there [src 1]. Boiling
  raises the salt concentration under the bubbles by orders of magnitude (the evaporating microlayer) [src 2]. A deposit
  forms when the wall's liquid evaporates and leaves its solids behind. Soluble sodium salts dissolve again when the wall
  rewets.
- **Rate laws in the literature.**
  - Hasson's series law: ṁ = (C − C_s)/(1/K_m + 1/K_R), mass transfer and surface reaction in series.
  - The classical law: ṁ = K_R (C − C_sat)^n.
  - Bohnet's second-order law for CaSO4. K_R is Arrhenius [src 2].
  - Hard scale has no removal term worth modelling: it grows without an asymptote [src 2].
- **What scale does.**
  - Scale conducts 0.9 to 2.6 W/mK (carbonate), 0.17 to 0.35 (porous silicate) and about 45 for steel [src 4,5].
  - On a process-heated wall it lowers the UA.
  - On a fired or electric surface, the heat flux is imposed, so the metal runs hotter by q''·R_scale. That overheating is
    what fails boiler tubes [src 3: "will overheat and may even fail"].
- **Blowdown.** The mass balance gives q_BD = q_S f/(b − f) [src 3].
  - Shell boilers run at 2000 to 3500 ppm of dissolved solids.
  - The ASME table for water-tube boilers gives 3500 ppm up to 300 psig (20.7 bar), 3000 to 450 psig, 2500 to 600 psig,
    then 1000, 750 and 625 [src 3].
  - The ABMA table agrees above 3.5 bar and gives 2500 below it [src 3].
  - Conductivity is about 2 µS/cm per ppm unneutralised and 1/0.7 neutralised [src 3].
  - High dissolved solids cause foaming and carryover. No source gives a quantitative law for that [src 3].
  - Continuous blowdown removes dissolved solids. Bottom blowdown removes settled sludge [src 3].

### 1.2 The reference boiler in numbers

Assumptions:
- feed: the moderate water at 105 °C (440 kJ/kg [tab]);
- a kettle's bundle at 40 kW/m² [cand], which sets A in m² per kg/s of steam;
- scale at 2000 kg/m³ and 1 W/mK [cand: inside the source range; the deposit conductivity `FoulingLaw` already uses is 1 W/mK, code];
- the boiling law of section 3.3 with κ = 0.014 [cand, calibrated so that the default reaches FOULED in about 500 h];
- the hemihydrate solubility at the drum's temperature.

The balance, per kg/s of steam (`tmp/steam-research/calc/table.py`, scratch):
- feed F = 1 + B, with B the blowdown;
- soluble salts never deposit: c_D = F f_D / B;
- carbonate is all sludge in the drum, and dissolved sulfate stands at its solubility s(T_drum);
- TDS = c_D + s(T_drum); B is found by bisection so that the TDS is the target;
- hardness in any form (sludge and dissolved, each on its own basis): F h_f = (B + κ) H, so H = F h_f / (B + κ). The
  deposit is κ H, the boiling law with Q/h_fg taken as the steam rate. The share deposited is κ / (B + κ);
- duty Q = (h_g − h_feed) + B (h_f − h_feed), and the bundle area A = Q / (40 kW/m²);
- hours to FOULED = 0.0005 ρ_s k_s A / (κ H) / 3600.

Every row is [calc].

| Drum | Target TDS mg/kg | CoC | Blowdown % of steam | Duty lost in blowdown % | Sludge in drum g/kg | Hardness deposited % | Process hours to FOULED |
|---|---|---|---|---|---|---|---|
| 10 bar, 180 °C | 1500 | 12.7 | 8.6 | 1.2 | 1.2 | 14 | 906 |
| 10 bar | 2500 | 21.7 | 4.8 | 0.7 | 1.9 | 23 | 582 |
| 10 bar | **3000** | **26.3** | **4.0** | **0.5** | **2.2** | **26** | **504** |
| 10 bar | 3500 | 30.8 | 3.4 | 0.5 | 2.5 | 30 | 450 |
| 17 bar, 204 °C | 3000 | 26.8 | 3.9 | 0.7 | 2.3 | 27 | 503 |
| 10 bar, 80 % condensate returned | 3000 | 131 | 0.8 | 0.1 | | | 1048 |

What the table shows (the trade-off the player tunes):
- A lower target costs blowdown water and heat, and buys slower scaling.
- Returning condensate cuts the blowdown five times and halves the scale rate.
- Hardness precipitates, so the dissolved-solids reading is mostly the soluble salts. The controller therefore runs at
  high cycles, and the sludge it cannot see grows with them. Real boilers behave the same way, which is why softening and
  bottom blowdown exist.
- The default grows about 1 mm of scale per 1000 process hours (about 9 mm per 8760 h). No open source gave a field rate
  for untreated water to compare with. One corrosion year is 500 process hours [code].

### 1.3 Pressure and temperature

- The drum holds water and steam at saturation: T = T_sat(P). For example 4.5 bar 148 °C, 10 bar 180 °C, 17 bar
  204 °C [tab].
- The vessel's UV flash already gives this [code]. Its stored energy is the boiler's thermal inertia: when steam draw
  jumps, the pressure falls and the water flashes.
- Saturated steam throttled through the steam valve leaves superheated, by an isenthalpic valve [code: throttling adds
  no work]. 17 bar saturated steam (2795 kJ/kg) reaches about 170 °C at 4.5 bar, against 148 °C saturation [tab, cand to
  ±5 K].
- A process heat source must stand above T_sat. In a kettle, raising the drum pressure raises the pool temperature and so
  lowers the duty: Q = Σ h A (T_wall − T_sat) [code: `Pool.heat`]. That is the tube side's handle (section 3.5).
- A kettle's drum with no pressure control limits itself: the pressure rises until T_sat nears the tube stream's
  temperature and the duty falls toward 0. For a 300 °C stream that is about 86 bar [tab], past any LP or MP design. A
  fired drum has no such limit: its flame stands far above any T_sat.
- `MachineDuty.Steam` classes are superheated [code]:

  | Class | Pressure | Temperature | Saturation [tab] | Superheat |
  |---|---|---|---|---|
  | LP | 4.5 bar | 200 °C | 148 °C | 52 K |
  | MP | 17 bar | 300 °C | 204 °C | 96 K |
  | HP | 42 bar | 400 °C | | |
  | VHP | 100 bar | 510 °C | | |

  A saturated drum delivers none of them at design. Isentropic to 4.5 bar, saturated 17 bar steam gives about 236 kJ/kg
  and ends about 9 % wet; from 300 °C it gives about 282 kJ/kg, so 16 % less work [tab, approximate]. This is decision D9.

## 2. What the mod does today

- **Water from Minecraft is pure.** `fluid_conversion/minecraft/water.json` gives `{"Water":1}` with no contents. The
  hopper uses the same rule. The world water intake (`Placement.waterIntake`) takes `FluidDeviceSpec.water`'s pure
  Water composition at 298.15 K and states no contents [code].
- **Water tags.** Only crude-unit tags ride the water carrier today: `salt`, `ammonium`, `caustic` and
  `hydrolysable_chloride` [code]. In the tag pass a dissolved tag moves with a stream's liquid only, and in a vessel it
  strands by its `stranded` rule; `STAY` keeps it in place [code: `TagTransport.strand`].
- **Water-side fouling is a placeholder.** `FoulingLaw` uses Kern–Seaton toward half the TEMA anchor:
  - 0.000175 m²K/W, or 0.00035 above 50 °C;
  - approached over `fouling.asymptoteProcessHours` (500);
  - booked as a resistance with no mass [code].

  The salt and coke deposits are already mass loads (kg/m², facts) with conservation [code: `Integrity` steps 6 and 7].
- **The kettle.** Tubes form a `HeatSide`. The shell is a vessel with a `Pool`, with nozzles FEED, VAPOUR_OUTLET and
  LIQUID_OUTLET. `Pool.film` has no deposit term [code].
- **The batch still's pot is a fired `Pool`** (`Pool.fired`). It has `Heater` SOLID (items from a slot), LIQUID (burners
  on a fuel line) and ELECTRIC (an FE store), with alarms NO FUEL, NO POWER, OVERHEAT and BOIL DRY [code: `Stills`,
  `BatchStill`].
- **Drawings only.** `GRATE_BOILER` (9 to 180 MW) and `FLUIDIZED_BED_BOILER` are drawn with FEEDWATER, STEAM and
  BLOWDOWN nozzles, and nothing runs them (`EquipmentInfo`'s drawing-only list) [code].
- **Column pumparounds.** A pumparound cooler is an EXCHANGER only (`ColumnBlueprint.PA_COOLER`). The column holds the
  process side and owes the duty to the utility side outside (`utilitySides`: an outside side whose partner is inside)
  [code]. `HeatUnit.takesColumn` is true for an exchanger side or a kettle's tubes [code].
- **The existing pieces this plan reuses:**
  - planned valves (`ValveSource.planned()`) take their target from the engine each slice or step;
  - a forward control valve can hold its upstream pressure inside the solve;
  - `InventoryControl.target` is the level law;
  - `BuiltInInputs` and `ControlOutput` carry channels and set point handles;
  - `EquipmentAlarm` has BOIL_DRY, LEVEL_LOW, LEVEL_HIGH, NO_FUEL, NO_POWER, FLAME_OUT and LIQUID_CARRYOVER [code].

## 3. Design

### 3.1 Water tags (data, D1)

New `solutes` records. Each has carrier `water`, class `dissolved`, stranded `stay` (for a water-only tag this equals
`water`), distribution `profile`, a default of 0, and no identity.

| Id | What | Basis and molar mass | Unit shown |
|---|---|---|---|
| `carbonate_hardness` | calcium and magnesium bicarbonate | as CaCO3, 0.10009 | mg/kg |
| `sulfate_hardness` | calcium sulfate | as CaSO4, 0.13614 | mg/kg |
| `dissolved_salts` | the soluble rest: sodium chloride, sulfate and bicarbonate | as NaCl, 0.05844 | mg/kg |
| `sludge` | precipitated hardness, suspended | as precipitated, `particulate` true | mg/kg |

- **Readings** (`StockContents`, `TagUnits`), per kg of the stock's liquid water:
  - each row;
  - **total hardness** as CaCO3 = carbonate + sulfate × 100.09/136.14;
  - **dissolved solids (TDS)** = carbonate + sulfate + dissolved salts + the crude unit's `salt` on the water as NaCl (so
    desalter brine reads true);
  - **conductivity** = TDS / 0.7 µS/cm (neutralised, [src 3]), display only.

  Sludge is not dissolved, so it is not in the TDS.
- **Sludge** rides the liquid water as the dissolved tags do: well mixed, no settling. Blowdown takes it in proportion.
  Settling and a bottom blowdown are a refinement (ruled out, section 8).

### 3.2 Moderate water from Minecraft (D2)

- The water rule's `to_icheme` and the water intake's spec (`Placement.waterIntake`) state `contents`:

  | Tag | mg/kg |
  |---|---|
  | `carbonate_hardness` | 85 |
  | `sulfate_hardness` | 34 |
  | `dissolved_salts` | 110 |

  The rule's `contents` field is a new, append-only data field.
- The default contents of an untagged water stock stay 0. Combustion and reaction water stays pure, and existing worlds'
  tanks read pure until refilled.
- The reverse conversion (network to Forge water) books the tags at the boundary, as every tag that leaves is booked.

### 3.3 Scale (D3)

One reaction record per law, sites as in `Reaction.Site`, booked by the tag pass as `DEPOSIT` boundaries at the heat
side's passage or the pool's key, as `surface_coking` does.

1. **In a vessel** (site `VESSEL`):
   - carbonate hardness turns into sludge first order, `k_v(T) = k_v0 exp(−E_v/R (1/T − 1/373.15 K))` from 323.15 K;
   - sulfate hardness above `s(T)` turns into sludge at once (a `Transfer` with a `Limit`), s from the hemihydrate
     correlation;
   - [cand] k_v0 = 1/600 s, E_v = 60 kJ/mol. At 180 °C the half-life is about 14 s; at 60 °C, about 70 min [calc].
2. **On a wall that heats water without boiling** (site `HEAT_SIDE`):
   - the deposit flux is `ṁ''_d = ρ_w (c_carb + max(0, c_sulf − s(T_w))) / (1/K_m + 1/K_R(T_w))`;
   - T_w is the side's mean wall cell temperature (the relay's planned wall, [code]), from 323.15 K;
   - **the bound** (D3): the load approaches `ṁ''_d τ` by today's Kern–Seaton step (`FoulingLaw.step`, τ =
     `fouling.asymptoteProcessHours`, 500 h) [code]. What the step sheds returns to the stream as sludge, so the mass
     balance stays exact. Hard scale has no removal term worth modelling [src 2]. The bound is a game simplification
     that keeps the water exchangers of existing plants near today's values (the table below);
   - the consequence of the bound: a sensible wall sheds its scale by itself, over τ, once its water is clean or its wall
     falls below 50 °C. There the acid wash is never needed;
   - a side keeps one `scaleLoad`. While it runs sensible, the step bounds the whole load, so scale laid while the side
     boiled also sheds toward the sensible end value once it stops boiling. Two loads per side would keep the two apart;
     WP2 keeps one unless its tests show the difference matters;
   - [cand] K_m = 1e-4 m/s, K_R(353 K) = 4.9e-6 m/s, E = 60 kJ/mol. The anchor: moderate water on an 80 °C wall tends
     to 0.00035 m²K/W, today's end value for water above 50 °C (ρ_w 972 kg/m³ [tab]).

   Today's end value keys on the stream's temperature, not the wall's: `FoulingLaw.asymptote` reads the digest of the
   side's node state [code]. It is 0.000175 m²K/W for water at or below 50 °C (cooling water) and 0.00035 above.

   Moderate water on a sensible wall, from a cool condenser wall to a hot-water heater [calc,
   `tmp/steam-research/calc/wall2.py`]:

   | Wall | Bounded: end value, m²K/W (hours to FOULED) | Unbounded: hours to FOULED, to the cap |
   |---|---|---|
   | 40 °C | 0 (below 50 °C) | never |
   | 50 °C | 0.000056 | 4496, 17986 |
   | 60 °C | 0.000107 | 2328, 9310 |
   | 70 °C | 0.000198 | 1261, 5042 |
   | 80 °C | 0.00035 | 714, 2857 |
   | 90 °C | 0.000589 (943 h) | 424, 1697 |
   | 100 °C | 0.000944 (377 h) | 265, 1060 |
   | 120 °C | 0.0020 (140 h) | 122, 489 |

   Against today: cooling water (today 0.000175) ends lower on a wall below 68 °C and higher above it, twice today on
   an 80 °C wall. Warm water (today 0.00035) ends at or below today on a wall up to 80 °C and higher above it.

   Unbounded, every water wall above 50 °C ends at the cap, and only the acid wash removes it (D14, on hold).
3. **On a boiling surface** (a pool, and a heat side whose stream boils):
   - `ṁ = κ (Q / h_fg) (c_sludge + c_carb + c_sulf)`, drawn from those tags in proportion; c is per kg of liquid water;
   - [cand] κ = 0.014, calibrated in section 1.2;
   - soluble salts do not deposit;
   - no removal: the load grows to the cap (hard scale has no asymptote [src 2]).
4. **Dry-out.** On a heat side whose outlet stream holds no liquid water (a once-through coil boiling to steam), every
   water tag that its inlet brings deposits at the side. What the tag pass does today with tags that no outlet link can
   carry was not read: WP2 reads `TagTransport` first (decision D12).

How the scale acts:
- **Load.** `Integrity` books a `scaleLoad` (kg/m² of the clean wall) per heat side, and one for a pool, as it books
  `salt` and `coke` [code]. It is a fact, append-only, default 0.
- **Resistance.** `R_scale = load / (ρ_s k_s)`, with ρ_s 2000 kg/m³ and k_s 1 W/mK [cand]. It joins the levels in steps of
  5e-5, the cap and FOULED, as salt and coke do.
- **Effect on a heat side.** Its films are fouled exactly as today: `h/(1 + h R)`.
- **Effect on a pool.** `Pool` carries R as a fact of its shape, so its film becomes `h/(1 + h R)` on the wetted tubes.
  The level step recompiles it, and its checkpoint round-trips it (state format bump).
- **Effect on a fired or electric pot.** Its heat is imposed, so the scale raises the metal temperature:
  `T_m = T_sat + q''_peak (1/h_boil + R)`.
  - M8 overheating reads `T_m` against the material's limit (540 °C for carbon steel [code]), using the existing
    mechanism.
  - Example [calc]: q''_peak 200 kW/m² [cand], h_boil 5000. At R 0.0005: 320 °C. At the cap of 0.002: 620 °C, so the
    furnace tube overheats.
- **Replacements.** The `FoulingLaw` water rows (`WATER`, `WARM_WATER`) give way to the wall law; their Kern–Seaton
  step stays as its bound. The particulate part stays. Pure water no longer fouls, a wall below 50 °C no longer scales,
  and a wall above 68 °C under cooling water, or above 80 °C under warm water, ends above today's value. These are moved
  results, stated in the review.
- **Old deposits.** A heat side's saved `fouling` resistance (today's water placeholder) relaxes toward its new end
  value by the same Kern–Seaton step: 0 on clean water, the particulate part where solids flow. The mod is unreleased,
  so there is no migration (owner, 2026-11-24).
- **Removal.** Removal is the cleaning batch's C2-A acid wash, on hold (`documentation/2026-11-29-process-cleaning/`).
  It is written for a scale mass taken as CaCO3, which this load is. No key is added (D14).

### 3.4 The boiler core (D4, D5, D6)

The boiler is a vessel on its island: a kettle's shell, or a shell boiler's drum. It is not a desalter-style cycle unit.
The drum's pressure must be the steam line's pressure, in the same solve. Three built-in control valves sit on the runs
at its nozzles, each a new `ValveSource` with its own placement check. The precedents [code]:
- the gas blanketing valve, on the run into a vessel's blanket gas port, planned each step (`ValveSource.BLANKET`);
- a converter's valve, carried by its port device in its vessel's port lane (`ValveSource.CONVERTER`);
- the checks in `PhysicalFluidTopology` that let only the right device carry a built-in source ("Only a converter's
  port has a converter's valve").

`ValveSource.sink()` does not apply: none of the three is on the run into a sink. Each is a planned source the player
cannot select (`ValveSignal.exempt`).

`BOILER_STEAM` has no precedent: every `planned()` source today is a `mass()` source, and `pressureControl()` is true
only for `PRESSURE` [code]. It is the first planned pressure valve. WP4 adds it to both predicates and tests that
`ControlConstraints` sees it as the one pressure valve of its series.

| Valve | Nozzle | Law | Planned |
|---|---|---|---|
| Feedwater (`BOILER_LEVEL`) | FEEDWATER (a kettle's FEED) | `InventoryControl.target` on the drum's liquid volume to the fixed level: the balance flow (steam + blowdown, the mean over the interval) plus the error over the horizon | every step, from the step's start state, as the blanketing valve is |
| Blowdown (`BOILER_BLOWDOWN`) | BLOWDOWN (a kettle's LIQUID_OUTLET) | `B = (S c_f + M (c − c_t)/τ) / (c − c_f)`, clamped from 0 to `B_max`. S is the steam mass flow, c_f the feed's and c the drum's TDS from the last committed tags, M the drum's water, τ the inventory horizon. At steady state it is the mass balance `S f/(b − f)` | per slice at dispatch (tags change once an interval) |
| Steam (`BOILER_STEAM`) | STEAM (a kettle's VAPOUR_OUTLET) | holds the upstream (drum) pressure: at P_set on a kettle, at the floor P_set − 0.5 bar on a fired or electric boiler (D5 A) | inside the solve, as a pressure valve (`pressureControl` true); its target is planned from the set point |

- **Fixed level.**
  - For a kettle it is the bundle's top plus 0.1 of the shell's diameter. At this level `Pool.wetted` is 1.
  - For a shell boiler it is 0.65 of the shell's diameter. This keeps the furnace tube and the fire tubes covered (D8).
  - The level is a design fact, not a set point: it has no handle.
  - The "auto level gauge" is the level reading and this valve.
- **Default TDS target.** 3000 mg/kg, about 4300 µS/cm. It is inside the ASME and ABMA bands up to 30 bar and the shell
  boiler range [src 3]. The player sets it from 500 to 5000.
- **Fired and electric boilers** (D6).
  - The firing holds the drum pressure. It is planned per slice at dispatch, as the still plans its firing:
    `Q = clamp(Σ out h − Σ in h + (U*(P_set) − U)/τ, 0, rating × limit)`.
  - The steam valve is then a pressure-sustaining valve at P_set − 0.5 bar [cand]. It throttles only when firing is at
    its limit and the header draws more, which keeps the drum from collapsing into carryover.
  - The firing and the valve never hold the same pressure: two laws on one pressure leave the steam rate undetermined.
  - The steam reaches the header at the header's pressure. Saturated drum steam throttled through the valve arrives
    slightly superheated (section 1.3). The drum and the header stand at different temperatures; the drum's UV flash and
    the isenthalpic valve carry the difference.
  - A kettle has no firing, so its steam valve holds P_set itself.
  - A delivery-pressure valve (a reducing station) is D5 B. `FlowControl.PressureValve` sustains its upstream pressure
    ("Sustains upstream absolute pressure"), and a search of `science/fluid` and `runtime/fluid` found no downstream
    pressure law [code].
- **Low water.**
  - Below the low-low level (the bundle's top, or the furnace tube's top), the firing is cut and BOIL_DRY is raised; a
    kettle's tube side keeps flowing.
  - Above the fixed level plus 0.15 D, LEVEL_HIGH is raised.
- **Carryover.** The steam outlet already entrains liquid above the Souders–Brown limit (`Separation.gasLimit`), and the
  entrained liquid carries its tags [code]. LIQUID_CARRYOVER is raised when the entrained share exceeds 1e-3 (D13 keeps
  foaming out).
- **Page** (`FluidDeviceScreen`, as the desalter's group). It shows:
  - the readings: pressure, level, TDS and conductivity, hardness, sludge, steam, blowdown and feed rates, firing;
  - the scale (load, resistance, metal temperature on a fired boiler);
  - the entries: pressure and TDS target;
  - "Controller: <value in force>" under an entry a control plan holds (`ControllerHeld`).

### 3.5 Kettle steam generator and the tube side (D7)

- `KettleDesign` gets a shape field `service`: `REBOILER` (default, today) or `STEAM_GENERATOR`. It is saved by name and
  append-only.
- In steam service the three shell nozzles take the boiler's roles and valves (section 3.4). The model adds:
  - a gauge glass and level cage;
  - the blowdown valve;
  - the steam pressure valve;
  - a nozzle for the existing safety valve fitting (`FluidDeviceSpec.relief`, a `PressureValve`), fitted by the player
    as on a desalter; nothing built in, by the owner's rule that design pressure is its own package (2026-11-24).
- **Tube side, stand-alone.**
  - The tubes keep today's built-in OUTLET_TEMPERATURE control through the bypass [code].
  - The drum's pressure handle is the second way to move the tube outlet. A higher P_set gives a higher T_sat, less
    duty and a hotter tube outlet.
  - A control box may cascade a tube-outlet loop onto BOILER_PRESSURE. The built-in controller never moves the pressure
    by itself, so the two built-in loops never fight.
  - Example [calc]: at a fixed UA and tube flow, Q = C (T_in − T_sat)(1 − exp(−UA/C)), so the duty scales with
    T_in − T_sat. On a 300 °C stream, 17 bar (204 °C) against 10 bar (180 °C) gives 96/120 = 0.80: 20 % less duty.
- **Tube side on a column.** On a pumparound the column sets the duty, so the tube side is reserved (as today's column
  members are: `controlReserved`) and offers no handle.
- **The reboiler case.** In today's arrangement the column bottoms are in the shell and steam is in the tubes, and the
  column sets the steam valve to the condensing duty. This is unchanged, and it is the consumer of this batch's steam: the
  condensate from the tube outlet goes back to the boiler feed. The tutorial teaches this loop.

### 3.6 A kettle on a column pumparound

- `ColumnBlueprint`: the pumparound step accepts `PA_COOLER` or a new form `PA_KETTLE`. A `PA_KETTLE` is
  `UnitForm(Kind.KETTLE, …, TUBE_INLET, TUBE_OUTLET, shell roles outside)`, with any service. Its count comes from
  `c.units().cooler(i−1)`.
- `ColumnComponents`: per pumparound, a saved `coolerKind`: `EXCHANGER` (default, today) or `KETTLE`. It is append-only.
- Start:
  - `ColumnStarts` takes the kettle's heat sides with the pumparound cooler slot as today.
  - The column holds the tube side, and `utilitySides` keeps the shell. The shell is outside and its partner (the tubes)
    is inside. WP5 verifies in a test that the shell's `HeatUnit` names the tubes as partner.
  - The column owes −duty to the pair, and `ExchangerRelay.planPool` returns the transit to the pool as heat in. The pool
    takes all of it [code].
- **What is new in the relay.** A pool partner needs a `Read.column` with two bounds:
  - **ceiling:** the pool takes nothing while T_pool ≥ the draw tray's temperature less the approach, which gives
    PUMPAROUND_SHORT;
  - **wall bound:** `wallHeat` against a `Bath`. The heat the pumparound stream (draw curve, design circulation) gives
    through the tubes' cells to the bath at T_sat, from the existing `conductance(Stream, Bath)` path.
- **Sizing (the simulator).** A kettle pumparound cooler is sized on the draw curve against T_sat(P_set) plus the
  approach. The sheet asks the steam pressure (default MP) and refuses a pressure whose T_sat + approach ≥ the return
  temperature.
- **The design rule in numbers** [tab]. An HVGO pumparound returning at 220 °C can raise 10 bar steam (180 °C,
  approach 40 K) but not 17 bar (204 °C, 16 K; below a 20 K approach).

### 3.7 Shell boiler: solid, fuel and electric (D8, D9, D10)

- **The kind.** One new kind, `SHELL_BOILER`: a packaged fire-tube boiler on saddles.
  - Its heater option is `SOLID`, `FUEL` or `ELECTRIC`, as `BatchStill.Heater`. The owner may rename it.
  - Sizes: 0.5 to 20 t/h of steam, about 0.35 to 14 MW [cand: the fire-tube range]. The design pressure is LP or MP (up
    to 17 bar).
  - The drum is a lying shell, 1.2 to 3.8 m across; the furnace tube and the fire tubes lie under the fixed level.
- **Nozzles:** FEEDWATER, STEAM, BLOWDOWN, DRAIN; FUEL (fuel heater); SOLIDS_INLET and SOLIDS_OUTLET for ash (solid
  heater); a power socket (electric); a stack on the rear smoke box (solid and fuel).
- **Registration.** The drum is a reservoir with a fired `Pool` (`Pool.fired`). The heat is its firing, planned by the
  pressure law of section 3.4.
- **Heaters.** They reuse the still's pieces, moved to one shared owner instead of copied:
  - **solid:** items from a slot or hopper, with the item heat the still uses (owner B1 B);
  - **fuel:** burners on the fuel line, with the fired heater's burner valve and combustion;
  - **electric:** draws from the FE store.

  Efficiency [cand, typical packaged boilers]:

  | Heater | Efficiency |
  |---|---|
  | solid | 0.75 |
  | fuel | 0.85 |
  | electric | 0.99 |

  The still's 0.45 / 0.55 / 0.90 stay the still's: an open pot firebox is not a boiler.
- **Fuel and power at a reference rating.** 5 t/h of 10 bar steam from 105 °C feed, with 4.0 % blowdown, absorbs
  3.26 MW [calc on tab, `tmp/steam-research/calc/wall.py`]:

  | Heater | Input | Supply |
  |---|---|---|
  | solid | 4.35 MW | about 6.8 coal items per process hour; a coal item is 1600 burn ticks × 1.45e6 J = 2.32 GJ (`joulesPerBurnTick`) [code] |
  | fuel | 3.84 MW | 0.077 kg/s of a 50 MJ/kg fuel |
  | electric | 3.30 MW | the FE store |
- **Metal temperature.** q''_peak [cand]: 200 kW/m² for the furnace tube (solid, fuel) and 100 kW/m² for the element
  sheath (electric). It sets T_m (section 3.3). A furnace tube that reaches THROUGH breaches the drum, by the vessel's
  existing failure. For an electric boiler the element is the wall that fails.
- **Alarms:** NO_FUEL, NO_POWER, FLAME_OUT, BOIL_DRY, LEVEL_LOW, LEVEL_HIGH, LIQUID_CARRYOVER, and new HIGH_TDS (blowdown
  at `B_max` and TDS above the target plus 10 %).
- **Feedwater** comes from the player's pump (D10). The boiler raises LEVEL_LOW when the pump cannot lift into the drum.
  A set-flow pump in series bounds the feed valve (section 5).
- **Pollution.** The flue goes to the stack and books releases as the fired heater's flue does. Solid fuel's ash leaves
  at SOLIDS_OUTLET.
- **Not in this batch:**
  - a superheater (D9);
  - an economiser;
  - making the grate and fluidised-bed boilers live (their layouts stay as they are, by the owner's "big structures"
    rule);
  - water-tube HP and VHP boilers.

### 3.8 The control system

- **Channels** (`BuiltInInputs`, group `BOILER`):

  | Channel | Kind |
  |---|---|
  | `drum_level` | LEVEL, m and % |
  | `drum_pressure` | PRESSURE |
  | `tds` | COMPOSITION, as a mass fraction, shown in mg/kg |
  | `steam_flow` | FLOW |
  | `blowdown_flow` | FLOW |
  | `feed_flow` | FLOW |
  | `firing` | POWER, fired and electric only |
  | `alarm_<name>` | one per alarm of the group |

  The simple loop form never regulates on a composition; a program's search law may [code].
- **Handles** (`ControlOutput.Kind`, appended):
  - `BOILER_PRESSURE` (Pa): inside the design pressure, at least 1.2 bar;
  - `BOILER_TDS` (fraction): 500 to 5000 mg/kg;
  - `BOILER_RUN` (1 or 0): fired and electric only;
  - with D5 B only, `BOILER_DELIVERY` (Pa).

  Plans are never saved and never change the saved set points; they follow the desalter's semantics [code]. There is no
  level handle. A DCS reaches a boiler only over its data link.
- **Alarms:** `EquipmentAlarm` appends `HIGH_TDS` by name and gets the group `BOILER`.

### 3.9 Saves and formats

Every new fact goes through `rules/saves.md`. `FORMATS.md` rows change in the same commits.

- **Shape fields, append-only with defaults:**
  - kettle `service` (default REBOILER);
  - the `SHELL_BOILER` kind's fields (size, heater, pressure class);
  - `ColumnComponents` pumparound `coolerKind` (default EXCHANGER).
- **Fluid facts:**
  - the boiler's pressure set point and TDS target, on the device spec, append-only;
  - the solid heater's heat left in its item, as the still's;
  - `IntegrityFacts.scaleLoad` (default 0).

  This is one facts-schema bump.
- **State:** the controllers' last decisions, the pool's scale level, and the new valve sources in the checkpoint. This
  is one state-format bump.
- **Wire:** `FluidView.Boiler`, the new channels and handles. This is one protocol bump, with no compatibility work.
- **Data with no identity:** the solute and reaction records, and the water rule's `contents`.

### 3.10 Simulator, constructor and drawings

- The constructor builds `SHELL_BOILER` with Auto and Manual sizes. A kettle's service is a constructor choice.
- `FlowsheetCatalog` (in the test sources, `src/test/java/.../client/gui/flowsheet/`) gets `SHELL_BOILER` as MODELLED once WP7 lands, DRAWING_ONLY before it [rules/equipment.md].
- The sheet gets:
  - a steam generator unit: kettle in steam service, or shell boiler;
  - Must and Should rows: steam rate, pressure, area or rating, TDS target, blowdown;
  - the column's pumparound kettle (section 3.6).
- Drawings are updated by `tools/equipment-drawings`.
- The shell boiler's look and the kettle's boiler trim are built by the main thread from real references (packaged
  fire-tube boilers, electric element boilers, kettle steam generators with boiler trim), with all their details, by the
  `models-and-sfx` skill. They are never delegated on a short brief.

### 3.11 The tutorial: a "Steam" chapter

- After "Start-up" in `guide.json`, keys under `tutorial.icheme.guide.steam`:

  | Step | Media | Teaches |
  |---|---|---|
  | `water` | card `water` | the intake's water: hardness, dissolved solids, sludge; what boils off and what stays |
  | `boiler` | page `equipment_shell_boiler`; criterion `equipment_built` kind SHELL_BOILER | the shell boiler and its three heaters |
  | `steam` | criterion `boiler_state` (new: running, at the set pressure) | the level, the steam valve and saturation |
  | `blowdown` | card `blowdown` | slider: TDS target → cycles, blowdown %, heat lost, hours to FOULED (the section 1.2 laws, live) |
  | `scale` | read | scale on the wall, the metal temperature, why condensate return and softening matter |
  | `kettle` | page `equipment_kettle` | a kettle on a hot stream or a pumparound; the tube side and the pressure |
  | `condensate` | read | the reboiler's condensate back to the feed |

- `boiler_state` is a SERVER criterion fired from the scheduled publication to an open boiler page, as `still_state`
  [code].
- New kinds get their reference item, page film and lines (`EquipmentInfo`, `PageFilms`).
- The boiler page gets a help tour (`DeviceTour`).

### 3.12 Other water users (effects of salty intake water)

| User | What happens with the tags | Action |
|---|---|---|
| Cooling tower basin | the evaporation leaves as an ATMOSPHERE boundary, drift left out [code]. That the tags then stay in the basin, so its dissolved solids rise without bound, is a premise WP8 tests first. Warm exchanger walls scale | D11: the basin gets the boiler's blowdown law (target default 1500 mg/kg [cand], about 6 cycles) |
| Gas turbine exhaust coil (once-through) | the feed boils dry in the coil | the dry-out rule deposits it all; fed from an intake the coil scales fast; fed from condensate it stays clean (D12) |
| Kettle reboiler shells, still pots | oil service: none; a pot boiling water dry keeps its tags (`STAY`) | none |
| Column steam inlets | entrained boiler water carries tags into the column; its tag split takes them | none |
| Desalter wash water | hardness and salts join the brine; `salt` is unaffected | none |
| Corrosion digest | unchanged; scale under-deposit attack (M13) left out | D15 lists it as later |

## 4. What stays as it is

- No rated pressure, built-in relief or rupture law: that is its own package (owner, 2026-11-24). The player may fit the
  existing safety valve on the steam nozzle's run.
- No CO2 is released from bicarbonate into the steam (D15). No silica, no iron oxide, no pH coupling of the alkalinity.
- No PID, no actuator lag, nothing on the tick. Every controller is a planned slice or step input.

## 5. Pitfalls

- A pool's scale must round-trip the checkpoint, as the air cooler's films do. Otherwise a restored island runs clean
  [code trap, `integrity.md`].
- The blowdown law divides by c − c_f. At start-up the drum's TDS equals the feed's, so the law is clamped (B = 0 until
  c > 1.05 c_f).
- The level law must count the blowdown and the steam that leave in the same step, or it lags by one slice.
- The steam valve is a pressure valve on the drum's own node. `ControlConstraints.dependent` must not see the built-in
  feed valve as a second pressure valve: the feed valve is a mass valve.
- The tags change once an interval, while the feed valve plans every step. The blowdown is a slice input; the level is
  not.
- Today's `Pool.fired` refuses an active share and a negative give-back. A boiler's pot keeps those rules.
- A kettle in pumparound service whose drum pressure moves its T_sat over the ceiling gives PUMPAROUND_SHORT, not a hold.
- **Certificates.** A change of a slice input while an island runs ends its certificate [code: `heat-units.md`]. At
  steady state the planned blowdown, firing and feed targets still move a little every slice. Each needs a deadband, as
  a shaft train's speed has (`ShaftTrain.SPEED_DEADBAND`, 1e-3 of the design speed) [code], or the boiler's island never
  certifies. The scale moves the films only by its level steps of 5e-5 m²K/W. WP3 sets the deadbands; WP4 tests that a
  steady boiler certifies.
- **A set-flow feed pump.** `ControlConstraints.moverBounds`: a set-flow pump (a `Mover` that is not a `Machine`)
  bounds a flow valve in series, and a valve whose target lies above that bound cannot regulate [code]. A machine pump
  on its curve bounds nothing. Behind a set-flow pump the level valve holds only while the pump's set flow exceeds what
  the level asks. WP4 tests both pumps, and the page says which feeds work.
- **The wall bound's sludge.** What the Kern–Seaton step sheds returns to the stream as `sludge` at the side, booked as
  the reverse of a deposit, so the load and the tags stay in balance. WP2 settles the booking form.

## 6. Decisions

### 6.1 For the owner

| # | Question | Options (effect) | Recommendation |
|---|---|---|---|
| D3 | Scale law, constants and the wall bound | Constants: κ 0.014; K_R(353 K) 4.9e-6 m/s; K_m 1e-4 m/s; E 60 kJ/mol; vessel k_v0 1/600 s; scale 2000 kg/m³ and 1 W/mK; sulfate solubility without the salt factor (section 1.1). Anchors: the reference boiler reaches FOULED in 500 h; an 80 °C wall tends to 0.00035. A: a sensible wall is bounded by today's Kern–Seaton step. Against today's values (which key on the stream's temperature): cooling water ends lower on walls below 68 °C and up to twice today on an 80 °C wall; warm water ends at or below today up to 80 °C; a 100 °C wall reaches FOULED in 377 h (section 3.3). A sensible wall sheds its scale by itself, over 500 h, once its water is clean or the wall falls below 50 °C, so the acid wash is never needed there. A boiling surface grows to the cap. B: no bound anywhere: every water wall above 50 °C grows to the cap (an 80 °C wall in 2857 h), and only the acid wash, on hold, removes it (D14) | A; the constants are revisited when the papers of section 9 arrive |
| D5 | The steam valve's role | A: on a kettle the valve holds the drum (back-pressure). On a fired or electric boiler the firing holds the drum (D6), the valve keeps a floor at P_set − 0.5 bar, and the steam arrives at the header's pressure. Uses the solver's one pressure law. B: on a fired or electric boiler the valve reduces to a delivery set point: two set points, drum and delivery, and the delivered steam slightly superheated. Needs a downstream-pressure law in the network solver; none was found in `science/fluid` or `runtime/fluid` [code]. C: a reducing valve on every boiler: a kettle's drum then floats up until T_sat nears the tube stream's temperature (about 86 bar for a 300 °C stream), past its design | A; B as its own solver package if delivery control is wanted |
| D9 | Superheat | A: saturated steam only in this batch. An MP turbine on saturated 17 bar steam gives 16 % less work to 4.5 bar and ends about 9 % wet (section 1.3). B: a superheater coil on solid and fuel shell boilers (a convection law in the flue) | A; superheat comes with the water-tube follow-up |
| D11 | Cooling tower basins | A premise WP8 tests first: the tags stay in the basin as its water evaporates. A: the boiler's blowdown law on the basin in this batch (1500 mg/kg [cand], about 6 cycles). B: towers show the TDS only, and the player drains | A |
| D12 | Once-through coils | A: dry-out deposits every water tag at the side (an HRSG coil then needs condensate or treated water). B: no dry-out rule; the tags do what the tag pass does today with no outlet liquid, which was not read (WP2 reads it first) | A |

### 6.2 Taken, open to veto

| # | Question | Taken | Other options (effect) |
|---|---|---|---|
| D1 | Water tag set | Carbonate, sulfate, dissolved salts, sludge | One hardness tag and one TDS tag: loses "scales only once concentrated" (no sulfate solubility). Full ions (Ca, Mg, HCO3, SO4, Cl, Na, SiO2) with speciation: about 3× the work |
| D2 | Moderate water | 85 / 34 / 110 mg/kg (TDS 230, hardness 110 as CaCO3) from the intake, the converter and the hopper; untagged water stays pure | USGS soft (below 61 as CaCO3) or hard (121 to 180) |
| D4 | Default TDS target | 3000 mg/kg flat | The ASME/ABMA band of the design pressure (2500 below 3.5 bar, 3500 to 20.7, 3000 to 31, 2500 to 41) |
| D6 | Fired and electric drum pressure | The firing holds P_set, planned per slice | The firing set by hand (a handle) and the valve holds the drum. When the header takes less than the firing makes, the drum rises to a fitted safety valve, or without bound with none |
| D7 | Kettle steam service | A `service` field on KETTLE | A new kind: a second model and a second sizer |
| D8 | Fired boilers | One `SHELL_BOILER` kind with three heaters; grate and fluidised bed stay drawings | Three kinds. Or the grate boiler live now (9 MW minimum) |
| D10 | Feed pump | The player's pump; the built-in valve throttles. Behind a set-flow pump it holds only while the pump's set flow exceeds the level's need (section 5) | A built-in feed pump on the boiler's FE |
| D13 | Foaming carryover | None; Souders–Brown entrainment only | The gas limit × min(1, TDS_band/TDS): a game law with no quantitative source |
| D14 | Scale removal | The cleaning batch's C2-A acid wash (on hold) applies to this mass unchanged; no key now. The next package: water treatment (an ion-exchange softener) | With D3 B, every warm water wall needs the acid wash |
| D15 | Left for later | CO2 from bicarbonate into the steam (condensate corrosion through the existing CO2 law), silica, under-deposit attack, sludge settling and bottom blowdown | |

## 7. Work packages

Each package lists what it builds and the tests it adds. Test runs follow AGENTS.md: classes by
`node tools/merge-lane/affected.mjs select`, one final lane per batch.

1. **WP1 Water tags and sources** (data, `science/solute`).
   - Builds: the four records; `TagUnits` rows; `StockContents` hardness, TDS and conductivity; the water rule's
     `contents` and its parser; a contents path in `Converters` for the converter's and the hopper's fill (it has none
     today; its "tags" are Forge fluid tags [code]); the water intake's contents (`Placement.waterIntake`); the composition card rows.
   - Tests: `StockContentsTest`, `MaterialCatalogTest`, the conversion rules' tests, `PresetContentsTest`, and a tag-pass
     test where water boils off and the tags stay.
2. **WP2 Scale laws** (`science/reaction`, `runtime/fluid/Reactions`, `Integrity`, `FoulingLaw`, `Pool`, `HeatCurve`).
   - Builds: first, a read of what `TagTransport` does with water tags at a side with no outlet liquid (D12); then the
     three laws, the wall bound with its returned sludge, and the dry-out rule; DEPOSIT booking to `scaleLoad`; R into
     the levels; the pool's fouled film and its checkpoint; the fired pot's metal temperature for M8; the water rows
     replaced, and the old `fouling` relaxing.
   - Tests: a pure law test against section 1.2's table; `IntegrityTest`, `FoulingEffectTest`, `ReactionsTest`,
     `HeatSideTopologyTest`, `FoulingStepCarryTest`, a pool round-trip test. The moved references are stated in the review.
3. **WP3 Boiler control laws** (pure, `science/fluid/network` or `science/control`).
   - Builds: level (on `InventoryControl`), blowdown, firing, the steam valve settings, and their deadbands (section 5).
   - Tests: a drum integrator with dead time (the `InventoryControlLoopTest` pattern); the blowdown law converging to
     `S f/(b − f)`; the start-up clamp.
4. **WP4 Kettle steam generator.**
   - Builds: `service`; the built-in valves and their sources; the runtime unit (`Boilers`, planning at dispatch); the
     view; `BOILER_STEAM` as the first planned pressure valve (section 3.4); alarms; channels and handles; the page group; the constructor choice; the model trim (main thread).
   - Tests: an engine test of a kettle on a hot stream raising steam at P_set with level and TDS held; `ValveSignalTest`
     (exempt); `BuiltInInputsTest`; `ControlPlansTest`; a GameTest by name in the build thread.
5. **WP5 Pumparound kettle.**
   - Builds: blueprint form; `coolerKind`; start; the relay's pool `Read.column` (ceiling, wall bound); the simulator
     option and sizing.
   - Tests: `ColumnRunTest` (a pumparound owed to a pool; PUMPAROUND_SHORT above the ceiling), `ExchangerRelayTest`,
     `AssemblyMatcher` tests, sizing tests.
6. **WP6 Shell boiler.**
   - Builds: the design and model (main thread, references first); registration with a fired pool; the shared heater
     owner moved out of `Stills`; firing law; metal temperature and failure; alarms; pollution; the constructor; the
     reference item; `FlowsheetCatalog`.
   - Tests: an engine test of each heater holding P_set against a header; NO FUEL and NO POWER; BOIL DRY cuts the
     firing; the still's tests unchanged.
7. **WP7 Simulator units and sizing** for both steam generators.
8. **WP8 Cooling tower basin blowdown** (if D11 A). First a test that the tags stay in an evaporating basin (D11's
   premise).
9. **WP9 Tutorial**: chapter, `water` and `blowdown` cards, `boiler_state` criterion, pages, films, tour.
10. **WP10 Merge preparation**: code guide (new chapter `steam-generation.md`; `integrity.md`, `solutes-reactions.md`,
    `heat-exchangers.md`, `column-run.md`), `FORMATS.md`, CHANGELOG, translation commit.

Order: WP1 → WP2 → WP3, then WP4 and WP6 in parallel (separate files). WP5 follows WP4. WP7, WP8 and WP9 can run beside
WP5 and WP6.

## 8. Ruled out, and why

- **A desalter-style cycle unit for the boiler.** The drum's pressure is the steam line's; a cycle unit off the island
  cannot hold a header in the same solve.
- **A PID or a tick controller.** Ruled out by AGENTS.md; dead-beat planned inputs serve.
- **Keeping the water Kern–Seaton rows beside the new laws.** Two scale laws on one wall. The rows are a placeholder the
  tags now replace; their Kern–Seaton step stays only as the wall law's bound (D3).
- **Settling sludge and a bottom blowdown.** Well-mixed sludge leaves with the continuous blowdown, in proportion. A
  settling law adds a second outlet and a schedule for a small difference.
- **An electrode boiler** (power from the water's conductivity). It couples power to TDS in a way the player cannot see.
  The resistance element is the common small industrial form.

## 9. Sources

Open, read for this plan:

1. Jamialahmadi, M. and Müller-Steinhagen, H., "Crystallization Fouling", Encyclopedia of Desalination and Water
   Resources (DESWARE), sample chapter: https://www.desware.net/sample-chapters/d03/D03-013.pdf. Read: aragonite Ksp(T)
   after Plummer and Busenberg (1982); the CaSO4 hemihydrate saturation correlation after Najibi (1997); inverse
   solubility; precipitation at the hot wall.
2. Berce, J., Zupančič, M., Može, M., Golobič, I., "A Review of Crystallization Fouling in Heat Exchangers", Processes
   2021, 9, 1356 (open access):
   https://psecommunity.org/wp-content/plugins/wpor/includes/file/2302/LAPSE-2023.5350-1v1.pdf. Read: the Damköhler
   number; Hasson's series law; the classical law; Bohnet's second-order law; the boiling microlayer.
3. Spirax Sarco, "Controlling TDS in the boiler water" and "Bottom blowdown"; Engineering ToolBox, "Boiler blowdown",
   "Blow down rate", "Feed water chemistry limits", "Total dissolved solids":
   - https://www.spiraxsarco.com/learn-about-steam/the-boiler-house/controlling-tds-in-the-boiler-water
   - https://www.engineeringtoolbox.com/boiler-blowdown-d_908.html
   - https://www.engineeringtoolbox.com/blow-down-rate-d_1063.html
   - https://www.engineeringtoolbox.com/total-dissolved-solids-d_1062.html

   Read: the ASME and ABMA tables; shell boilers at 2000 to 3500 ppm; the blowdown formula; the conductivity factor;
   continuous against bottom blowdown.
4. Lenntech, "Scaling in boilers": https://www.lenntech.com/applications/process/boiler/scaling.htm. Read: scale types,
   inverse solubility, relative conductivities.
5. Engineering ToolBox thermal conductivities: boiler scale 1.2 to 3.5 W/mK. A boiler-operator guide: carbonate 0.9 to
   2.6, porous silicate 0.17 to 0.35 W/mK. Both are secondary sources.
6. USGS hardness classes: soft 0 to 60, moderately hard 61 to 120, hard 121 to 180 mg/L as CaCO3.

Paywalled. The owner fetches them, in order of need, so that D3's constants rest on data. DOIs resolved on Crossref:

1. Hasson, D., Avriel, M., Resnick, W., Rozenman, T., Windreich, S., "Mechanism of calcium carbonate scale deposition on
   heat-transfer surfaces", Ind. Eng. Chem. Fundam. 7 (1968) 59–65, https://doi.org/10.1021/i160025a011: the CaCO3
   rate constants (K_m, K_R).
2. Helalizadeh, A., Müller-Steinhagen, H., Jamialahmadi, M., "Mixed salt crystallisation fouling", Chem. Eng. Process.
   39 (2000) 29–43, https://doi.org/10.1016/S0255-2701(99)00073-2: the CaCO3 and CaSO4 activation energies, convective
   and subcooled boiling.
3. Najibi, S.H., Müller-Steinhagen, H., Jamialahmadi, M., "Calcium sulphate scale formation during subcooled flow
   boiling", Chem. Eng. Sci. 52 (1997) 1265–1284, https://doi.org/10.1016/S0009-2509(96)00505-2: the boiling
   deposition (κ), and the solubility correlation with its ionic-strength term in full.
4. "Calcium carbonate scale formation during subcooled flow boiling", J. Heat Transfer 119 (1997) 767–775,
   https://doi.org/10.1115/1.2824181: the carbonate boiling deposition (κ).
5. The ASME "Consensus on operating practices for the control of feedwater and boiler water chemistry in industrial and
   institutional boilers": the band table at its source.
