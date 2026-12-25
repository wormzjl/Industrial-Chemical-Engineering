# Pressure swing adsorption: plan

Status: PLANNED 2026-12-25 (design and law check; no mod code). Class: PHYSICS (the placeholder gas purifier's fixed split is replaced by a bed model; every result of the adsorber set moves). Lanes: runtime, equipment, flowsheet and control, client, thermo (one hot file, `MaterialCatalog`). Start commit `c4ed27224` (0.44.12). It lands after the amine batch (`2026-12-25-amine-absorption`): its hydrogen feed is the absorber's sweet gas, with no hydrogen sulfide.

Rules read for this plan: `rules/physics.md`, `rules/equipment.md`, `rules/engine-schedule.md`, `rules/saves.md`, `rules/documentation.md`, `COLLABORATION.md`. A build thread reads the same, and the skills its package names.

## 1. What is asked, and what exists

The owner asks for a mechanistic pressure swing adsorption unit that purifies hydrogen in hydroprocessing and separates air, presents itself as continuous equipment although each bed works in batches, and has an internal control system with parameters the player sets.

What exists (0.44.12): the equipment kind `ADSORBER` ("adsorber set", 1 to 4 beds of 1 to 4.6 m) runs a placeholder, `science/purifier/GasPurifier`: 99 % of the hydrogen and 0.1 % of everything else leave as product, 0.5 bar under the feed; the rest leaves at 5 bar. It knows no adsorbent, no cycle and no gas but hydrogen. Its runtime frame is sound and stays: a cut unit on `LoggedUnitCut` with three port accounts (FEED, PRODUCT, REGENERATION_OUTLET), a cycle every 100 ticks (20 s of process time at the default time factor), its table solved on a worker (`PurifierCut`, `PurifierOperation`, `PurifierUnit`, `PurifierFacts`).

## 2. The physics, in numbers

A bed of adsorbent holds the heavy gases at high pressure and lets the light gas through. Before the heavy front reaches the product end the bed is taken off the feed, let down (the gas it gives first, still clean, fills and purges other beds), purged at low pressure and filled again. Several beds work the same cycle shifted in time, so feed and product flow without a break.

Expected, from measured units and the model of section 5:

| Service | Adsorbent | Pressures | Light product | Recovery |
|---|---|---|---|---|
| Hydrogen from reformer gas (75 % H2, CO2, CH4, CO, N2), 4 beds | activated carbon | 22 → 1.5 bar | 99.9 to 99.98 % | 66 to 74 % (10 to 12 beds: 86 to 90 %) |
| Hydrogen from a hydrotreater purge (85 % H2, CH4, N2), 4 beds | the same | 25 → 1.5 bar | 99.99 % and better | 69 to 76 % |
| Oxygen from air, 2 beds | zeolite 13X | 6 → 1 bar | 92 % (argon stays with the oxygen: at most 95.7 %) | 42 % |
| Oxygen, vacuum swing, 2 beds | zeolite 13X | 1.5 → 0.3 bar | 95 % | 20 % |
| Nitrogen from air, 2 beds | carbon molecular sieve (by rate, not by equilibrium) | 8 → 1 bar | 5 to 3700 ppm oxygen | 47 to 58 % |

Three facts shape the design:

1. **Purity is bought with recovery.** A shorter step or more purge gives a purer product and less of it. This is the player's main trade, so the step and the purge are the player's parameters.
2. **The tail pressure matters most.** At 22 bar feed the same cycle gives 99.96 % with the tail at 1.2 bar, 99.25 % at 3 bar and 92.6 % at 5 bar.
3. **A unit on the whole recycle gas at loop pressure does not work.** Section 5.3: at 144 bar a 98.5 % feed gives 99.3 % at 86 % recovery, so 14 % of the loop's hydrogen is lost each pass. Real plants purify the make-up hydrogen and a let-down purge at about 20 to 25 bar. The test world's purifier position changes (section 11).

## 3. The model

One bed is simulated; the others are the same bed shifted in time (section 4). The reference form is `tools/psa-law/law.mjs` (classes and functions named below); package A1 ports it line for line.

**State of a bed** (`Bed`): 20 cells from the feed end to the product end; one pressure `P`; per cell the gas `g[i]` (mol by compound), the loading `q[i]` (mol per kg of adsorbent) and one temperature `T` for gas and solid. A cell's gas volume is `epsT · A · dz`, `epsT = bedVoid + (1 − bedVoid) · pelletVoid`; its adsorbent mass is `bulkDensity · A · dz`. Layers of different adsorbent are cells with different constants: the law keeps them for the comparison with the measured, layered unit of section 5.1; a unit in the world holds one adsorbent (section 8).

**Equilibrium** (loading ratio correlation, the form of the hydrogen papers): `q*_i = qm_i · B_i p_i^n_i / (1 + Σ B_j p_j^n_j)`, `qm = k1 + k2 T` (mol/kg), `B = k3 exp(k4 / T)` (per atm^n), `n = k5 + k6 / T`. Langmuir is `k5 = 1, k6 = 0`; a Sips record is written in the same six constants. `p_i` is the cell's partial pressure, ideal gas.

**Rate** (linear driving force): `dq_i/dt = ldf_i (q*_i − q_i)`. Over a step `dt`: `kappa = 1 − exp(−ldf dt)`, `dq = kappa (q* − q) / (1 + kappa · m · slope · R T / V)`, with `slope` the compound's own `∂q*/∂p`: each compound is implicit in its own partial pressure, so a fast gas on a nearly empty cell cannot overshoot. A carbon molecular sieve separates by `ldf` alone (oxygen 0.90, nitrogen 0.0040 1/s).

**Energy**: adiabatic. `T` rises by `Σ heat_i · m · dq_i / C_cell`, moves with the gas (`Σ n cp (T_up − T)`) and with the work of the pressure (`V dP`). `C_cell` is the solid's heat capacity plus the gas's and the adsorbed gas's. No wall and no loss in a plant bed (the script's wall is for the laboratory column of section 5.1 only).

**Flow**: the ends give the conditions; the pressure follows from the gas balance. `S = Σ V_j / (R T_j)`, `N = Σ gas`. Four end conditions (`bc.mode`): `ab` both end flows given, `P = (N + (a + b) dt) / S`; `aP` and `bP` one flow and the pressure given, the other flow results (with a one-way stop); `back` a back-pressure valve at the product end, shut while the bed is under `P`. The flow at each cell face is then `flow[j+1] = flow[j] + (tot_j − P V_j / (R T_j)) / dt`. Each face carries its upwind cell's gas, its shares drawn toward the next cell's by van Leer's limiter. A step is halved until no cell gives more than half its gas (`CFL = 0.5`).

**Readings** (`readings`): superficial gas speed in the adsorption step, Ergun's pressure drop, the lifting speed (Wen and Yu's minimum fluidization speed for the pellet), bed volumes of feed a step.

**Compounds.** The model's axis is the feed's compounds that the adsorbent's record holds. A compound with no record leaves whole with the tail gas, outside the model (simplification S5). Gases the adsorbent does not hold (helium, neon) get a record that says so.

## 4. The cycle

`cycle(bed, set, feed, carry, dtMax)` runs one bed through its steps in order. Time shares are Batta's, as Yang et al. 2008 print them (their Table 3), for an adsorption time `tA`:

| Step | What the bed does | End condition | Time |
|---|---|---|---|
| AD adsorption | takes feed; product leaves once the bed reaches the high pressure | `back` | `tA` |
| ED1 first equalization, given | gives clean gas from the product end to a bed being filled | `ab` to the carried end pressure | `tA/6` |
| PP provide purge | gives purge gas for another bed (three beds and more) | `ab`, the purge amount | `2 tA/3` |
| ED2 … further equalizations, given | as ED1 | `ab` | `tA/6` each |
| BD blowdown | lets down to the tail pressure from the feed end | pressure ramp | `tA/6` |
| PU purge | swept at the tail pressure from the product end with the kept purge gas | `bP` | `2 tA/3` |
| ER … equalizations, received | filled from the product end with the kept equalization gas, last given first | `ab` | `tA/6` each |
| FR final fill | filled with product | `ab` to the high pressure | `5 tA/6` |

- **One bed, every bed.** Gas a step gives is kept by compound and received later in the same cycle. Each equalization's end pressure is carried from the cycle before, relaxed by 0.5; equalization is complete (both beds end at one pressure: simplification S2).
- **Beds on feed at once** (`adsorbing`): 1 for 2 to 5 beds, 2 for 6 to 9, 3 for 10 and more. Bed cycle time `Tc = tA · beds / adsorbing`.
- **Most equalizations** (`mostEqualizations`): 1 for 2 and 3 beds, else `min(4, beds − adsorbing − 1)`.
- **Two beds** (Skarstrom's cycle): purge with product, fill with feed (the AD step's back-pressure valve does it), one equalization allowed.
- **Purge ratio**: the purge gas's volume at the tail pressure per volume of feed at the feed pressure, both per step: `purge mol = ratio · feed mol a step · P_low / P_high`, capped by the gas the bed can give.
- `steady(bed, set, feed, o)` repeats the cycle until product and tail repeat (the simulator's solve, and the law check's).

## 5. The law check (`tools/psa-law/`, run 2026-12-25)

`node tools/psa-law/law.mjs` runs 15 cases and 4 unit scenarios; every number below is from that run (the two sizing cases of section 11 and their unit scenarios were added and run the same day). Constants and their marks are in `adsorbents.json` (section 13 lists the sources).

### 5.1 Against a measured unit

Yang, Park, Jang, Choi, Kim and Choi 2008 (Korean Chem. Eng. Res. 46, 414): four beds of 80 cm by 2.7 cm, activated carbon 55 cm under zeolite 5A 25 cm, feed H2 72.2 / CO2 21.6 / CH4 4.06 / CO 2.03 %, their own cycle chart and seven runs.

| Run | Pressure, cycle, purge fall | Recovery measured | Model, complete equalization | Model, equalization 30 % short | Model purity |
|---|---|---|---|---|---|
| 1 | 8 atm, 160 s, 2 atm | 60 % | 62.6 | 51.6 | 99.984 % |
| 2 | 8 atm, 200 s, 2 atm | 64.5 | 72.1 | 63.2 | 99.933 |
| 3 | 8 atm, 240 s, 2 atm | 73 | 78.2 | 70.8 | 99.773 |
| 4 | 8 atm, 200 s, 1.2 atm | 67.5 | 75.2 | 65.7 | 99.810 |
| 5 | 8 atm, 200 s, 2.8 atm | 61.5 | 69.1 | 60.8 | 99.940 |
| 6 | 7 atm, 200 s, 2 atm | 68.5 | 71.0 | 62.5 | 99.913 |
| 7 | 9 atm, 200 s, 2 atm | 60 | 73.0 | 63.9 | 99.939 |

Measured purity: 99.97 to 99.99 %. The trends in cycle time and purge are right. With complete equalization the model reads 3 to 8 points high in recovery (13 at 9 atm, where the paper's trend with pressure is not reproduced); the paper's pressure trace shows its equalizations stop short, and with them 30 % short the model falls on the measured values. A breakthrough estimate with the read constants (734 s for CO2) agrees with the paper's 690 s.

### 5.2 Plant size, hydrogen from reformer gas

Four beds of 2.6 m, carbon 3.6 m under 5A 1.6 m, 226 mol/s at 310 K (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %), 22 → 1.5 bar, 2 equalizations, purge ratio 1.2:

| Change | Hydrogen | Recovery |
|---|---|---|
| adsorption 90 s | 99.996 % | 56.0 % |
| 120 s | 99.982 | 68.8 |
| **150 s (base)** | **99.921** | **76.2** |
| 180 s | 99.755 | 81.0 |
| 210 s | 99.477 | 84.3 |
| purge ratio 0.6 / 0.9 / 1.6 | 99.62 / 99.84 / 99.96 | 78.4 / 77.3 / 74.9 |
| tail 1.2 / 3 / 5 bar | 99.956 / 99.25 / 92.55 | 76.4 / 75.4 / 76.1 |
| 1 equalization / none | 99.987 / 100 | 66.2 / 25.5 |
| 2 beds, 3 beds (1 equalization) | 99.964 / 99.966 | 62.8 / 66.2 |
| 10 / 40 cells | 99.869 / 99.928 | 76.0 / 76.4 |

The key impurity is carbon monoxide. Gas speed 0.05 m/s against a lifting speed of 0.39 m/s.

**One adsorbent in place of the two layers** (same beds, 5.2 m): activated carbon alone gives 99.916 % at 74.4 % (`h2_carbon`; 99.982 % at 66.3 % on a 120 s step, 99.72 % at 79.6 % on 180 s), against the layered bed's 99.921 % at 76.2 %: about 2 points of recovery. Zeolite 5A alone gives 99.71 % at 79.1 % with 1900 ppm methane, and fails on a short cycle (93.7 % on a 60 s step: it gives its carbon dioxide back too slowly). On the purge gas of 5.3 carbon alone gives 99.996 % at 75.8 %. From a new bed: no product in the first cycle, full product from the third.

### 5.3 Loop pressure, and a let-down purge

- Whole recycle gas after the absorber (H2 98.5, CH4 1, N2 0.5), U-400's beds (1.8 m), 982 mol/s at 144 bar, tail 3 bar, 120 s step: **99.34 % at 86.0 % recovery**; at 300 mol/s 99.9986 % at 55.5 %. At 46 bar: 99.10 % at 93.5 %.
- A purge let down to 25 bar (H2 85, CH4 13, N2 2), four beds of 1.6 m, 40 mol/s: **99.998 % at 77.4 %** (240 s step); 99.89 % at 85.6 % (360 s).

### 5.4 Air

Two beds of 0.93 m by 0.163 m, one equalization, 30 s step.

- Oxygen on 13X, 6 → 1.013 bar, 0.25 mol/s: 91.8 % oxygen (nitrogen 3.9 %, argon 4.3 %) at 42.2 % recovery. At 0.30 mol/s 72 %, at 0.35 mol/s 48 %: the window is narrow, as in real small units (93.4 % at 20.1 %, 94.5 % at 34.1 % in Arora and Hasan's review table).
- Vacuum swing, 1.5 → 0.3 bar, 0.10 mol/s: 95.3 % at 19.5 %. With the tail at 0.4 bar the cycle keeps 1.9 %.
- Nitrogen on carbon molecular sieve (Marcinek 2021's pilot: 0.581 m by 66 mm, 8 bar, 60 s half cycle, 0.01525 mol/s): 3700 ppm oxygen at a product of 0.465 of the feed (purge ratio 0.31); 5 ppm at 0.377 (purge ratio 1). Measured on the same sieve: 1000 ppm at 0.314, 10 ppm at 0.129. The model is optimistic by about a third in product at 1000 ppm and more at 10 ppm (its rate law is a plain linear driving force; the thesis's is quadratic with a loading factor).
- Where a cycle uses all its product to purge and fill (no equalization on these beds, purge ratio 2, or too little feed) the unit gives **no net product**. This is the player's set-up, shown as an alarm.

### 5.5 Cost

11 ms and 1040 steps a bed cycle in Node (20 cells, 5 compounds); state 221 doubles; 40 to 250 cycles to a steady state from a new bed. The world runs one bed cycle per bed cycle of process time (150 s of play for the base case), on a worker.

## 6. The unit as continuous equipment

The lines see three ports with steady flows; the swing is inside. The frame of `PurifierCut` stays; `PurifierOperation`'s table changes.

**Facts** (appended to `PurifierFacts`, never dropped): the charge (one adsorbent's id, kg), the settings of section 7, and the **holdup** `H` (mol by compound, and its energy): what the beds hold, gas and adsorbed. A new unit holds nothing; nothing is minted.

**State** (rebuilt if lost): the model bed's profile, the equalization pressures, the sequencer's clock, the table in force.

**Each bed cycle**, when the sequencer starts it, a worker simulates one cycle of the model bed on the mean feed of the bed cycle before (the first: the first engine cycle's take) and returns a table: `yield_i` (product mol of compound i per mol of feed), `held_i` (what all beds hold, the cycle's time mean), the product's temperature.

**Each engine cycle** (`unit` in the script), with `f` the feed taken and `F` its total:

```
product_i = min(yield_i · F, H_i + f_i)
target_i  = held_i, interpolated from the last table's to this one's across the bed cycle
tail_i    = max(0, H_i + f_i − product_i − target_i)
H_i      += f_i − product_i − tail_i
```

Every compound is conserved by construction. Checked on 20 s cycles over 7.7 Mmol fed: the balance closes to 1e-7 mol; a unit built empty gives no product in its first bed cycle (155 s of play), 28.8 kmol in the second and 80 kmol from the third (5 minutes of play); it comes up by itself.

**Energy**: the product leaves at the package's enthalpy at the model's product temperature and the product pressure; the holdup's energy target is its gas's enthalpy at the bed's mean temperature; the tail takes the rest, its temperature solved on the worker as today. At a steady state the unit is isenthalpic overall (product a few kelvin warm, tail cold).

**Ports**: FEED a void at the product pressure set plus 0.5 bar (valve skid and bed; Ergun's drop is 0.01 to 0.1 bar and is a reading); PRODUCT a generator at the product set; REGENERATION_OUTLET (shown as "Tail gas") a generator at the tail pressure set. A tail set under the atmosphere needs the player's vacuum pump or ejector on that line; without one the tail account backs up and the sequencer holds. The product stock law stays for both outlets.

## 7. The internal control: a sequencer the player sets

Real units are run by a sequencer that switches the valves on a timer and stretches the cycle when the feed is low. That is the unit's control system. It does not seek a purity (rule: equipment simulates what the player set up).

| Parameter (label) | Range, default | What it does |
|---|---|---|
| Product pressure | exists | the adsorption pressure (less the 0.5 bar) |
| Tail gas pressure | 0.05 bar to half the product pressure; 1.5 bar | the regeneration pressure; under 1.013 bar is a vacuum swing |
| Step ends on | Time / Feed volume; Time | Time: a fixed adsorption time. Feed volume: the step ends when the bed has taken the set bed volumes of feed, so the cycle stretches at low feed (capacity control) |
| Adsorption time | 10 to 3600 s; 150 s | Time mode |
| Feed per step | 0.2 to 20 bed volumes; 1.4 | Feed volume mode |
| Purge ratio | 0 to 3; 1.2 | section 4 |
| Equalizations | 0 to the most for the bed count; the most | section 4 |

- **Charged before use** (owner, 2026-12-25): a set with no adsorbent does not run. Its beds stay shut, it takes no feed, and it shows NO ADSORBENT.
- **Hold**: with no feed in an engine cycle the sequencer stops its clock and the beds stay shut (checked: holdup unchanged over 90 cycles). A one-bed set holds with the alarm ONE BED (capability limit; the constructor offers 2 to 4 beds).
- **Why the feed volume mode**: at half feed the timer keeps 23 to 29 kmol of 67.8 fed a cycle (the purge and the fill take the rest); the feed volume mode stretches the cycle from 584 to 1168 s and keeps 74.4 of 131.1 kmol at 99.988 %.
- **A purity loop is the player's**: a composition sensor on the product line (`Sensor.Kind.COMPOSITION`), a controller or program block, and the handle "Adsorption time" or "Feed per step". This needs a data socket on the set (`EquipmentServices.serviced` true for `ADSORBER`).
- **Handles** (`ControlOutput.Kind`, appended): `ADSORBER_PRODUCT_PRESSURE`, `ADSORBER_TAIL_PRESSURE` (PRESSURE), `ADSORBER_STEP_TIME`, `ADSORBER_STEP_FEED`, `ADSORBER_PURGE` (NUMBER), `ADSORBER_RUN` (STATE: off holds the sequencer). **Built-in readings** (`BuiltInInputs`): cycle time (NUMBER, s), product share of the feed (FRACTION), highest bed temperature (TEMPERATURE), gas speed over lifting speed (FRACTION).
- **Alarms** (`EquipmentAlarm`): NO ADSORBENT (the set is shut and takes no feed until it is charged), NO NET PRODUCT, BED LIFTING (gas speed over the lifting speed; the take is capped at it), TAIL BLOCKED, ONE BED, NOT HELD (a feed compound above 0.1 % with no record: it leaves with the tail).
- **Page**: the settings above; the step chart of one bed with its pressures (AD, ED, PP, BD, PU, ER, FR written in full: "Adsorption", "Equalization", "Provide purge", "Blowdown", "Purge", "Final fill"); readings: cycle time, product share of feed, feed per step, gas speed and lifting speed, bed temperatures, what the beds hold. No abbreviations in labels.

Player edits are queued engine events and take effect at the next bed cycle; the page shows them as pending.

## 8. Equipment, adsorbents, loading

- **Shape**: `AdsorberDesign` as it is (diameter 1 to 4.6 m, bed height `max(2.5, min(9, 2 D))`), beds 2 to 4 offered (1 stays readable). Six to twelve beds (recovery 86 to 90 %) are a later look package: the model already takes any count.
- **A different adsorbent for each process, made in the catalyst shop; a set is charged with one adsorbent before use** (owner, 2026-12-25). No adsorbent serves every process: each record holds only the gases it was measured with, and the shop offers adsorbents by the process they serve.
- **Adsorbent records**: a new material kind, `data/icheme/materials/adsorbents/<id>.json` (pattern: `CatalystCatalog`; the kind is added to `MaterialCatalog`'s allowed set): `revision`, bulk and pellet density, bed and pellet void, pellet diameter, heat capacity, and per compound id the six constants, the heat of adsorption (J/mol) and the rate constant (1/s). First records: `activated_carbon`, `zeolite_13x`, `carbon_molecular_sieve`, with the values of `tools/psa-law/adsorbents.json`. Zeolite 5A stays in the law check (the measured unit is layered with it) and gets no record yet.
- **Process records**: a second kind, `data/icheme/materials/adsorption_processes/<id>.json`: `revision`, the light product's compound id, its one adsorbent's id, and a pilot trial (feed shares, temperature, product and tail pressure, beds, equalizations, step time, purge ratio, bed size, flow). A datapack adds a process with its adsorbent. First records:

| Process | Adsorbent | What it holds back | Pilot trial (the law check's case) |
|---|---|---|---|
| `hydrogen_purification` | activated carbon | carbon dioxide, methane, carbon monoxide, nitrogen | `h2_carbon`: 99.92 % at 74.4 % |
| `oxygen_from_air` | zeolite 13X | nitrogen (argon passes with the oxygen) | `o2_13x`: 91.8 % at 42 % |
| `nitrogen_from_air` | carbon molecular sieve | oxygen, by rate | `n2_cms`: 5 ppm oxygen at a product of 0.38 of the feed |

  Later processes, each with its own adsorbent record: gas drying (activated alumina or silica gel), carbon dioxide from methane, oxygen by vacuum swing on a lithium zeolite, hydrogen from a nitrogen-rich purge (zeolite 5A).
- **The shop.** The catalyst shop (`CatalystShopBlock`) gets a product choice at its top, Catalyst or Adsorbent. For an adsorbent its pages are:
  - **Design**: the process (a list) and its adsorbent. The glass shows the adsorbent's isotherms at 25 °C for the process's gases (loading against pressure, one line a gas: the selectivity is what the player sees), its bulk density, pellet size, and the loading and heat of each gas at the trial's feed.
  - **Test**: `AdsorbentTrial` runs the process's pilot trial on the client, as `CatalystTrial` does, with `SwingSteady`: purity and recovery at three step times, the tail's shares, the gas speed against the lifting speed. It reads and writes no process state.
  - **Make**: up to a stack of the adsorbent into the output slot, at no cost, as a catalyst's Make.
  - No Regenerate page: an adsorbent does not wear (simplification S7); a wear law (water on a zeolite) would use it later.
  - An adsorbent has no free design variable; its pellet size is the record's (owner, 2026-12-25). A catalyst's pellet is derived from its support and phases; an adsorbent's isotherm is measured for one material and cannot be derived from a composition. So the shop keeps no saved adsorbent designs (`CatalystShopTags` unchanged).
- **Item**: `icheme:adsorbent` (`AdsorbentItem`), 100 kg an item, 64 to a stack, one component, the adsorbent's id (pattern: `CatalystItem`; no state component).
- **Charging** (pattern: `ReactorCatalyst`, `ReactorCatalystMenu`, one zone):
  - A set holds **one adsorbent**. It takes items into an empty set, or more of the adsorbent it holds; another adsorbent is refused until the set is emptied.
  - The charge is for the whole set, each bed a share. Full is `floor(beds · π/4 · d² · bed height · bulk density / 100 kg)` items (a set of four 3.4 m beds: 1190 items of activated carbon). A part charge runs: the model bed is the charged height.
  - Charging and discharging only while the set takes no feed (the reactor's one refusal). Discharge gives the items back; a removed set drops them.
  - **An uncharged set does not run**: shut, no feed taken, NO ADSORBENT shown. A new set is built uncharged.
  - The set's page names the adsorbent, the items held against full, and the process it serves.
- **A wrong adsorbent fails in the open.** A feed gas the adsorbent has no record for raises NOT HELD and leaves with the tail (S5): zeolite 13X in a hydrogen unit gives no product, since its record holds no hydrogen. The shop's Design page lists the gases each adsorbent holds, so the player sees this before making it.

## 9. Simulator

The tile `adsorber` (`science/flowsheet/unit/PurifierUnit`) takes the same adsorbent, charge and settings and runs `SwingSteady` (at most 60 cycles, warm from the tile's last solve). `AdsorberSizing` sizes for a gas speed at 60 % of the lifting speed and a stated adsorption time; it replaces the 0.1 m/s placeholder. Sizing is the simulator's; the world unit never sizes itself.

## 10. Applications

Served by the first three records: hydrogen from reformer, shift or gasifier gas; hydrogen from refinery off-gas and hydrotreater or hydrocracker purge; reformer net gas; ammonia and methanol loop purge; oxygen from air by pressure or vacuum swing; nitrogen from air for blanketing and purging (the mod's gas blanketing can use it); carbon dioxide from biogas or natural gas on carbon molecular sieve or 13X (methane as the light product).

With further records, same unit: air and gas drying (heatless dryer, alumina or silica gel); carbon dioxide capture from flue gas by vacuum swing (13X; the heavy product is the tail); nitrogen rejection and helium or argon purification; coke oven gas; olefin from paraffin (propylene/propane on 4A or silver adsorbents); normal from iso-paraffins (5A); ethanol dehydration (3A, vapour phase); solvent vapour recovery; carbon monoxide recovery (copper adsorbents).

## 11. The test world: one shared hydrogen unit (owner, 2026-12-25)

The three placeholder purifiers sit on the whole recycle gas at 46 to 144 bar; section 5.3 shows a real unit does not belong there. The amine absorber takes the hydrogen sulfide; the swing unit's job is the make-up and the light ends. The owner chose one unit for the three hydroprocessing units. (Not taken: a purge unit on the hydrocracker only; units left in the loops.)

**What is built** (package T, after the amine batch merges):

| Part | Design | Numbers |
|---|---|---|
| Raw hydrogen | a source of shifted reformer gas at 23 bar and 310 K (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %), through a flow control valve whose set comes from the hydrogen header's pressure controller | about 1240 mol/s at full make-up |
| Loop purges | each loop, after its absorber, bleeds through a flow control valve into the unit's feed header | 1 % of each recycle: about 2.7, 9.8 and 10.2 mol/s |
| The unit | four beds of 3.4 m (bed 6.8 m), charged by the rig with activated carbon: 119 t (1190 items) | product 22 bar, tail 1.5 bar, step on feed volume at 1.35 bed volumes (60 s at full feed), purge ratio 1.2, 2 equalizations |
| Make-up compressor | product to a hydrogen header at about 150 bar, two stages with an intercooler | 690 mol/s (1.39 kg/s); about 5.4 MW at 75 % efficiency |
| Make-up to the loops | each loop's make-up valve takes from the header in place of its generator | 26.75, 317 and 333 mol/s: 677 mol/s |
| Tail gas | to a void at 1.5 bar (later fuel gas) | about 550 mol/s, 46 % hydrogen, 39 % carbon dioxide |

What leaves the world: the purifiers X-301, X-401 and X-501 and the three make-up generators at loop pressure.

**Expected** (`h2_shared_short`, `unit_shared_short`): 99.62 % hydrogen at 73.4 % recovery, product 0.559 of the feed (693 mol/s of 1240), carbon monoxide the main impurity, gas speed 0.16 m/s against a lifting speed of 0.28, Ergun's drop 0.10 bar. Charged and built without gas: first product 60 s of play after the feed starts, full product from 115 s; the purity passes through 98.9 % near the tenth bed cycle before it settles.

**Why 3.4 m and not the largest beds.** Four beds of 4.6 m by 9 m (`h2_shared`) give 99.91 % at 74.7 % on a 150 s step, but full product only 5 minutes of play after the feed starts, and the three units wait for it. Hydrotreating does not need the last 0.3 point; the short cycle brings every unit up inside the 5 minutes the start rule asks.

**No scripted start.** The source, the valves' controllers, the unit's sequencer and the compressor are on from the build. The header's pressure controller raises the raw hydrogen as the loops take make-up.

**For package T to settle on the rig**: the compressor's kind, driver and capacity control from the machines the mod has (the header's pressure is held by its speed or by a spill-back valve, an ordinary loop); whether the diesel unit (46 bar) takes from the 150 bar header through its valve or from between the stages; the power supply's 5.4 MW; the unit's tag in the world's scheme. A nitrogen unit on air for the tank blanketing is not part of it (a later, optional package).

## 12. Formats, memory, cost, determinism

- **Facts**: appended to `FluidDeviceSpec.Purifier` and `PurifierFacts` inside the schema in force (37 today; defaults read as the placeholder never did: a set with no charge shows NO ADSORBENT and stays shut), new corpus image `schema-37-adsorber/`. **State**: `PurifierUnit.State` changes its table's job: a new state format number (59 today, reserved per `COLLABORATION.md` section 3 before the first code commit; the amine batch may take numbers first). **Protocol**: the next `icheme-` number for the new controls. **Material package**: two new kinds (`adsorbents`, `adsorption_processes`), `revision` per record. **Item**: `icheme:adsorbent` with one component, the adsorbent's id. **Shop**: nothing new saved; `CatalystShopNetwork` gains one payload, Make adsorbent (container, adsorbent id, count), with the same protocol number. `FORMATS.md` rows change in the same commits.
- **Memory per unit**: facts (charge, settings, holdup: under 1 kB), the table (2 C + 4 doubles), the model profile (20 · (2 C + 1) + 6 doubles: 4 kB at 12 compounds). Working arrays belong to the worker. A gate like `ReactorMemoryTest`, limit 16 kB.
- **Cost**: one worker solve per bed cycle, about 10 to 30 ms. Nothing on the tick.
- **Determinism**: `DeterministicMath` for `exp` and `pow`; fixed cell count and step rule; the fixture pins single steps to 1e-12 relative and steady cycles to 1e-9.

## 13. Sources and constants

READ by me on the page: Yang et al. 2008 (cycle chart, runs, beds, solids); Ko and Lee 2023, Trans. Korean Hydrogen New Energy Soc. 34(1), Table 1 (the carbon and 5A constants for H2, CO, CH4, CO2, reprinting Xiao et al. 2016). READ by an agent on the page image: Dhamanekar et al. 2025 (arXiv:2502.02268, 13X: N2, O2, Ar); Marcinek 2021 (thesis, carbon molecular sieve CT-350); Arora and Hasan 2021 (5A: N2, O2); Ramani 2023 (N2 on carbon). All open literature. No NIST data.

To confirm in package A0: hydrogen's `k1` on activated carbon (16.943, recalled; the reprint's digit is damaged), the equation's pressure unit in Xiao 2016, argon on 5A and on carbon molecular sieve (derived).

Paywalled, for the owner to fetch, in order of need:

1. Malek and Farooq 1997, AIChE J. 43(3), DOI 10.1002/aic.690430321: ethane and propane on carbon and silica gel with rate constants (the C2+ of a hydrotreater purge).
2. Xiao et al. 2016, Int. J. Hydrogen Energy, DOI 10.1016/j.ijhydene.2015.11.126: the original of the hydrogen constants.
3. Lopes et al. 2009, Sep. Sci. Technol., DOI 10.1080/01496390902729130: water (the sweet gas is saturated).
4. Park, Kim and Cho 2000, AIChE J., DOI 10.1002/aic.690460413: layered beds, a second measured unit.

## 14. Simplifications (each for the owner's approval)

| # | Simplification | Effect, in numbers |
|---|---|---|
| S1 | One bed simulated; the others are it, shifted | exact for identical beds at a cyclic steady state; a transient is that of one bed |
| S2 | Equalization is complete | recovery 3 to 8 points high against the laboratory unit of 5.1 |
| S3 | Ideal gas inside the bed; one pressure per bed; one temperature for gas and solid | Ergun's drop is 0.01 to 0.1 bar of 22; at 144 bar hydrogen's compressibility is 1.09, another reason not to run there |
| S4 | Linear driving force, constant per pair | carbon molecular sieve product a third high at 1000 ppm oxygen |
| S5 | A compound with no record leaves whole with the tail and takes no capacity | right direction for C2+, water, ammonia; their load on the bed is not counted until records exist (papers 1 and 3) |
| S6 | The world advances one bed cycle per table; at a time factor where the engine cycle is longer than the bed cycle, the model lags | none at the default factor for cycles of 40 s and more |
| S7 | Adsorbent does not wear or poison | real life: 10 years and more unless wetted |
| S8 | The product is steady across a bed cycle (the yield, not the step's own trace) | hides a purity ripple of about 0.01 point inside a cycle |
| S9 | Feed-side drop fixed at 0.5 bar | as the placeholder |
| S10 | One adsorbent a set (the owner's word); real hydrogen units layer carbon under a zeolite | about 2 points of recovery at one purity (74.4 against 76.2 %) |

## 15. Work packages

Every code package is a sub-thread in its own worktree on a branch off the batch branch (it runs Gradle); model and effort by the task. Tests: after `testClasses`, `node tools/merge-lane/affected.mjs select --since <last pass>` and only its PICK lines, with `--init-script tools/merge-lane/record.init.gradle -PlaneTests=<file>`. Reporting: a note at most every 50 minutes, at once on a decision, a final report.

| # | Package | Files and change | Proves; done when | Model |
|---|---|---|---|---|
| A0 | Law check closed | `tools/psa-law/law.mjs`: a `--fixture` mode writing `src/test/resources/com/wormzjl/icheme/science/adsorption/psa-law.json` (per case: settings, 3 single steps of each end condition with full state before and after, one cycle's sums, the steady result; the two unit scenarios' per-cycle bookings). Constants of section 13 confirmed or corrected. | the fixture exists; a constant that moved is stated with old and new result | Opus medium (subagent, no Gradle) |
| A1 | Laws | new `science/adsorption/`: `Adsorbent` (record), `AdsorbentCatalog`, `SwingBed` (state arrays, `step`), `CycleChart` (`adsorbing`, `mostEqualizations`, step list and times), `SwingCycle` (`run`), `SwingSteady`, `SwingSettings`, `SwingReadings`, `SwingBooking` (the four lines of section 6). Port of `law.mjs`; `DeterministicMath`; no allocation inside `step`. Tests `SwingBedTest`, `SwingCycleTest`, `SwingBookingTest` on the fixture. | steps equal to 1e-12, steady cases to 1e-9, booking balance exact; pitfalls: the closed end's rounding (`flow[n] = −b`), the ramp given per sub-step (`bc.at(dt)`), a cell with none of a gas has no slope | Opus high |
| A2 | Records | `MaterialCatalog` (kinds `adsorbents` and `adsorption_processes`; hot file, one writer), three adsorbent and three process records, `science/adsorption/AdsorptionProcess`, `AdsorbentCatalogTest` (records equal the tool's JSON; a process names an adsorbent that exists, and its trial's gases have records) | records load; revision 1 | Opus medium |
| S1 | Simulator | `science/flowsheet/unit/PurifierUnit` (params: adsorbent, charge, tail pressure, step mode, time, feed volumes, purge, equalizations, beds), `AdsorberSizing`, `client/gui/flowsheet/UnitDoors` and `Tiles`; `PurifierUnitTest` rewritten | the sheet reproduces 5.2's base case to 1e-6; `gui-creation` skill read | Opus medium |
| W1 | Item, charging, facts | `world/item/AdsorbentItem` with its id component (`ModItems.ADSORBENT`); `runtime/fluid/AdsorberCharge` (capacity, `load`, `unload`, `takeAll`, running: the form of `ReactorCatalyst`), its `FluidWorldAuthority` calls, a charging menu and screen on the pattern of `ReactorCatalystMenu` with one zone, the removal drop in `StructureRegistration`; `FluidDeviceSpec.Purifier` and `PurifierFacts` appended (the charge: one adsorbent id and kg; the settings; the holdup), `FluidFacts` section, corpus image `schema-37-adsorber/`, `FORMATS.md`. Tests `AdsorberChargeTest`, GameTest batch `adsorber` | one adsorbent a set, another refused; no move while it takes feed; unload and reload to the item; a saved set reads back equal; the old image `schema-37-purifiers/` still reads (no charge) | Opus medium |
| C | Shop | `science/adsorption/AdsorbentTrial` (a process record's trial through `SwingSteady`, at three step times: 0.8, 1 and 1.2 of the record's); `network/CatalystShopNetwork` (Make adsorbent: the server checks the id against the catalog, at most a stack, the output slot empty); `client/gui/common/CatalystShopColumn` (the product choice, the adsorbent's Design, Test and Make pages), `CatalystShopDraft`, a new `IsothermGlass`, `AdsorbentTestRunner` (the form of `CatalystTestRunner`), `client/gui/screens/inventory/CatalystShopScreen`; `en_us.json`. `CatalystShopSlots`, `CatalystShopTags` and the catalyst's pages unchanged. Tests: `AdsorbentTrialTest` (the three trials equal the fixture's cases), `CatalystShopColumnTest` extended, GameTest batch `catalyst` gains Make adsorbent | a player makes each of the three adsorbents and reads its trial; the catalyst pages' renders unmoved; `gui-creation` skill read | Opus medium |
| W2 | Runtime | `PurifierOperation` (the booking of section 6, the sequencer's clock, hold, modes), `PurifierCut` (tail set, take capped at the lifting speed), `ProcessSolveServices.submitPurifier` (one bed cycle on the worker), `PurifierUnit.State` (profile, pressures, clock, table; new state number), `GasPurifier` and `PurifierTable` removed with their tests, `PurifierWorldTest` rewritten, `AdsorberMemoryTest` | component and energy balance exact over 500 cycles with feed changes and a hold; an uncharged set takes no feed; a charged unit built without gas gives full product by its third bed cycle; a lost state rebuilds and the holdup stands; 16 kB | Opus high |
| W3 | Control and page | `EquipmentServices` (data socket), `ControlOutput.Kind`, `ControlOutputs`, `ControlHosts`, `BuiltInInputs`, `EquipmentAlarm`; `PurifierColumn`, `FluidView.Purifier`, `FluidNetwork.Controls`; `en_us.json`; software renders | every setting editable, pending shown, handles writable from a program block; `PurifierColumnTest`; `gui-creation` skill read | Opus medium |
| T | Test world | section 11's shared unit in `testworld/` (`HydroUnitRig`, `HydroUnit`, `ReactionTestWorld`): the raw hydrogen source, the three purges, the unit with its charge of activated carbon, the make-up compressor and header; the three purifiers and make-up generators removed; `HydroPurifierGameTests` rewritten; after the amine batch | product 690 mol/s within 10 % at 99.4 % or better once settled; first product 60 s and full product 120 s of play after the feed, each hydro unit up within 5 minutes; no scripted start; GameTest batch run by name | Opus high |
| U | Close | tutorial chapter, translation commit, code guide chapter, `CHANGELOG.md`, version proposal (`merge-prep` skill) | on the owner's word | Opus medium |

Order: A0 → A1 and A2 side by side → S1, W1 side by side → C and W2 side by side → W3 → T → U. Look and sound of the set (valve skid, sequencer cabinet, switching sound, six to twelve beds) are built later in the main thread from references.

Ruled out: a fixed split per adsorbent (not mechanistic: no response to pressure, step or purge); simulating every bed (N times the cost and memory for the same steady state); the swing on the island solver's time steps (a bed step is 0.1 s; the cut-unit table is the mod's form for this); a built-in purity controller (the unit would solve against a target).

## 16. Decisions for the owner

1. **Test world position**: decided by the owner on 2026-12-25: one shared unit (section 11).
2. **Simplifications S1 to S9** of section 14 (S10 is the owner's own).
3. **My own additions**, each removable: the holdup as a saved fact; the "Feed volume" step mode; the hold without feed; the tail gas pressure set with vacuum allowed; the data socket with its handles and readings; the purity loop left to the player's composition sensor; adsorbent items of 100 kg without wear; an uncharged set shut (my reading of "charged before use": the earlier draft passed the feed through); process records with a pilot trial, and the shop's Test page for an adsorbent; no free design variable for an adsorbent; a one-bed set holds; unknown compounds to the tail; handles as plain numbers (the signal dimensions have no time).
4. **Bed counts above four** (recovery 86 to 90 % needs 10 to 12 beds): a later look package, or part of this batch.
5. **Papers** of section 13, the first before package A2 closes.
6. **One adsorbent a set, charged before use**: decided by the owner on 2026-12-25 (section 8; simplification S10).
7. **Pellet size**: decided by the owner on 2026-12-25: fixed, the size each record's constants were measured at. The shop offers no pellet size.
