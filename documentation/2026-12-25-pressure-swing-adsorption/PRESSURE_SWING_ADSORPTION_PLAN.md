# Pressure swing adsorption: plan

Status: PLANNED 2026-12-25 (design and law check; no mod code); simplifications approved and the build released by the owner the same day, package A0 first. Class: PHYSICS (the placeholder gas purifier's fixed split is replaced by a bed model; every result of the adsorber set moves). Lanes: runtime, equipment, flowsheet and control, client, thermo (one hot file, `MaterialCatalog`). Start commit `c4ed27224` (0.44.12). It lands after the amine batch (`2026-12-25-amine-absorption`): its hydrogen feed is the absorber's sweet gas, with no hydrogen sulfide.

Rules read for this plan: `rules/physics.md`, `rules/equipment.md`, `rules/engine-schedule.md`, `rules/saves.md`, `rules/documentation.md`, `COLLABORATION.md`. A build thread reads the same, and the skills its package names.

## 1. What is asked, and what exists

The owner asks for a mechanistic pressure swing adsorption unit that purifies hydrogen in hydroprocessing and separates air, presents itself as continuous equipment although each bed works in batches, and has an internal control system with parameters the player sets.

What exists (0.44.12): the equipment kind `ADSORBER` ("adsorber set", 1 to 4 beds of 1 to 4.6 m) runs a placeholder, `science/purifier/GasPurifier`: 99 % of the hydrogen and 0.1 % of everything else leave as product, 0.5 bar under the feed; the rest leaves at 5 bar. It knows no adsorbent, no cycle and no gas but hydrogen. Its runtime frame is sound and stays: a cut unit on `LoggedUnitCut` with three port accounts (FEED, PRODUCT, REGENERATION_OUTLET), a cycle every 100 ticks (20 s of process time at the default time factor), its table solved on a worker (`PurifierCut`, `PurifierOperation`, `PurifierUnit`, `PurifierFacts`).

## 2. The physics, in numbers

A bed of adsorbent holds the heavy gases at high pressure and lets the light gas through. Before the heavy front reaches the product end the bed is taken off the feed, let down (the gas it gives first, still clean, fills and purges other beds), purged at low pressure and filled again. Several beds work the same cycle shifted in time, so feed and product flow without a break.

Expected, from measured units and the model of section 5:

| Service | Adsorbent | Pressures | Light product | Recovery |
|---|---|---|---|---|
| Hydrogen from reformer gas (75 % H2, CO2, CH4, CO, N2), 4 beds | activated carbon | 22 → 1.5 bar | 99.99 to 99.999 % | 76 to 81 % (10 beds: 84 % at 99.93 %) |
| Hydrogen from a recycle gas purge (85 % H2, C1 to C4, N2), 4 beds | the same | 25 → 1.5 bar | 99.6 to 99.999 % | 79 to 86 % (10 beds: 85 % at 99.87 %) |
| Oxygen from air, 2 beds | zeolite 13X | 6 → 1 bar | 93.5 % (argon stays with the oxygen: at most 95.7 %) | 35 % |
| Oxygen, vacuum swing, 2 beds | zeolite 13X | 1.5 → 0.3 bar | 88 to 95 % | 39 to 14 % |
| Nitrogen from air, 2 beds | carbon molecular sieve (by rate, not by equilibrium) | 8 → 1 bar | 4 to 3600 ppm oxygen | 47 to 58 % |

Three facts shape the design:

1. **Purity is bought with recovery.** A shorter step or more purge gives a purer product and less of it. This is the player's main trade, so the step and the purge are the player's parameters.
2. **The tail pressure matters most.** At 22 bar feed the same cycle gives 99.999 % with the tail at 1.2 bar, 99.66 % at 3 bar and 92.9 % at 5 bar.
3. **A real recycle gas is 80 to 84 % hydrogen, and a swing unit works on it only after a let-down.** Read in US 6,740,226 (an agent, on the page): the high-pressure separator's flash gas is 78 to 82 % hydrogen, 80 to 84 % after the amine wash, the rest C1 to C5; up to 2 % of it is purged, at about 80 % hydrogen; make-up comes at 96 to 99.99 %; the loop is at about 170 bar. A swing unit on that gas takes it let down from 2450 to 350 psig (25 bar), and the recycle purity then reaches 99 %. Units at 300 to 400 psig recover 85 to 90 % at 99.9 % (US 11,091,704). Section 5.3 has the model's numbers. The first draft of this plan took the test world's own loop gas (98.5 % hydrogen) as the feed; that gas is so pure only because the mod's hydroprocessing laws make no C1 to C3 (section 11).

## 3. The model

One bed is simulated; the others are the same bed shifted in time (section 4). The reference form is `tools/psa-law/law.mjs` (classes and functions named below); package A1 ports it line for line.

**State of a bed** (`Bed`): 20 cells from the feed end to the product end; one pressure `P`; per cell the gas `g[i]` (mol by compound), the loading `q[i]` (mol per kg of adsorbent) and one temperature `T` for gas and solid. A cell's gas volume is `epsT · A · dz`, `epsT = bedVoid + (1 − bedVoid) · pelletVoid`; its adsorbent mass is `bulkDensity · A · dz`. Layers of different adsorbent are cells with different constants: the law keeps them for the comparison with the measured, layered unit of section 5.1; a unit in the world holds one adsorbent (section 8).

**Equilibrium** (loading ratio correlation, the form of the hydrogen papers): `q*_i = qm_i · B_i p_i^n_i / (1 + Σ B_j p_j^n_j)`, `qm = k1 + k2 T` (mol/kg), `B = k3 exp(k4 / T)` (per atm^n), `n = k5 + k6 / T`. Langmuir is `k5 = 1, k6 = 0`; a Sips record is written in the same six constants. A gas may have a second site with its own six constants; the loading is the sum of the two, each site with its own competition (a dual-site Langmuir, the form of the measured carbon's data, section 13a). `p_i` is the cell's partial pressure, ideal gas.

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
| ED1 first equalization, given | gives clean gas from the product end to a bed being filled | `aP`: a pressure ramp to the carried end pressure, outflow only | `tA/6` |
| PP provide purge | gives purge gas for another bed (three beds and more) | `ab`, the purge amount | `2 tA/3` |
| ED2 … further equalizations, given | as ED1 | `aP` | `tA/6` each |
| BD blowdown | lets down to the tail pressure from the feed end | `bP`: a pressure ramp to the tail pressure | `tA/6` |
| PU purge | swept at the tail pressure from the product end with the kept purge gas | `bP` | `2 tA/3` |
| ER … equalizations, received | filled from the product end with the kept equalization gas, last given first | `ab` | `tA/6` each |
| FR final fill | filled with product | `aP`: a pressure ramp to the high pressure, inflow only, stopped when the product of the cycle is used | `5 tA/6` |

- **One bed, every bed.** Gas a step gives is kept by compound and received later in the same cycle. Each equalization's end pressure is carried from the cycle before, relaxed by 0.5; equalization is complete (both beds end at one pressure: simplification S2).
- **Beds on feed at once** (`adsorbing`): 1 for 2 to 5 beds, 2 for 6 to 9, 3 for 10 and more. Bed cycle time `Tc = tA · beds / adsorbing`.
- **Most equalizations** (`mostEqualizations`): 1 for 2 and 3 beds, else `min(4, beds − adsorbing − 1)`.
- **Two beds** (Skarstrom's cycle): purge with product, fill with feed (the AD step's back-pressure valve does it), one equalization allowed.
- **Purge ratio**: the purge gas's volume at the tail pressure per volume of feed at the feed pressure, both per step: `purge mol = ratio · feed mol a step · P_low / P_high`, capped by the gas the bed can give.
- `steady(bed, set, feed, o)` repeats the cycle until it repeats (the simulator's solve, the shop's trial and the law check's). It repeats when product and tail are within 1e-5 of the feed against the cycle before, or the one before that, the bed's temperature profile within 2e-4 K, and the mean of the last two cycles leaves under 1e-5 of the feed in the bed; the result is the mean of the last two cycles. A small bed drifts in temperature over thousands of cycles (its adsorbent holds far more heat than a cycle's gas carries): every 10 cycles the solve compares the drift of the last two blocks and, where it shrinks by a steady ratio, jumps the bed's temperatures and loadings to where the ratio says they end. The world never runs this: its unit lives through the drift in its own time.

## 5. The law check (`tools/psa-law/`, run 2026-12-25)

`node tools/psa-law/law.mjs` runs 15 cases and 4 unit scenarios; every number below is from that run, as repeated on 2026-12-25 with the revised steady solve (the first steady test stopped small beds early: the air cases of 5.4 moved by several points, the hydrogen cases by under 0.1 point of recovery except where noted) (the two sizing cases of section 11 and their unit scenarios were added and run the same day). Constants and their marks are in `adsorbents.json` (section 13 lists the sources).

### 5.1 Against a measured unit

Yang, Park, Jang, Choi, Kim and Choi 2008 (Korean Chem. Eng. Res. 46, 414): four beds of 80 cm by 2.7 cm, activated carbon 55 cm under zeolite 5A 25 cm, feed H2 72.2 / CO2 21.6 / CH4 4.06 / CO 2.03 %, their own cycle chart and seven runs.

| Run | Pressure, cycle, purge fall | Recovery measured | Model, complete equalization | Model, equalization 30 % short | Purity, 30 % short |
|---|---|---|---|---|---|
| 1 | 8 atm, 160 s, 2 atm | 60 % | 67.3 | 57.5 | 99.999 % |
| 2 | 8 atm, 200 s, 2 atm | 64.5 | 75.5 | 67.4 | 99.992 |
| 3 | 8 atm, 240 s, 2 atm | 73 | 82.2 | 74.2 | 99.914 |
| 4 | 8 atm, 200 s, 1.2 atm | 67.5 | 80.1 | 70.0 | 99.920 |
| 5 | 8 atm, 200 s, 2.8 atm | 61.5 | 72.8 | 65.3 | 99.997 |
| 6 | 7 atm, 200 s, 2 atm | 68.5 | 74.7 | 66.9 | 99.991 |
| 7 | 9 atm, 200 s, 2 atm | 60 | 76.3 | 68.0 | 99.992 |

Measured purity: 99.97 to 99.99 %. These runs use the unit's own measured isotherms (its Table 5; section 13a). The paper's pressure trace shows its equalizations stop short; with them 30 % short the model is within 4 points of the measured recovery (8 at 9 atm, where the paper's fall with pressure is not reproduced) and at the measured purity. With complete equalization it reads 6 to 13 points high (16 at 9 atm). The trends in cycle time and purge are right.

### 5.2 Plant size, hydrogen from reformer gas

Four beds of 2.6 m, carbon 3.6 m under 5A 1.6 m, 226 mol/s at 310 K (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %), 22 → 1.5 bar, 2 equalizations, purge ratio 1.2 (`h2_reformer`):

| Change | Hydrogen | Recovery |
|---|---|---|
| adsorption 90 s | 100.0000 % | 58.0 % |
| 120 s | 99.9997 | 69.6 |
| **150 s (base)** | **99.998** | **76.4** |
| 180 s | 99.977 | 80.8 |
| 210 s | 99.900 | 83.8 |
| purge ratio 0.6 / 0.9 / 1.6 | 99.88 / 99.987 / 99.9996 | 78.5 / 77.4 / 75.1 |
| tail 1.2 / 3 / 5 bar | 99.9992 / 99.66 / 92.93 | 76.6 / 75.3 / 77.0 |
| 1 equalization / none | 99.9999 / 100 | 67.3 / 28.1 |
| 2 beds, 3 beds (1 equalization) | 99.9993 / 99.9988 | 63.1 / 67.3 |

Four-bed plants in the literature: Wagner's cycle 99.99 % at 74.4 to 76.5 %, Batta's 99.999 % at 79.7 % (as Yang et al. 2008 quote them). Gas speed 0.05 m/s against a lifting speed of 0.39 m/s. From a new bed: no product in the first cycle, full product from the third.

**One adsorbent in place of the two layers** (same beds, 5.2 m): activated carbon alone gives 99.9989 % at 76.1 % (`h2_carbon`; 99.9999 % at 69.3 % on a 120 s step, 99.99 % at 80.6 % on 180 s), against the layered bed's 99.998 % at 76.4 %: no loss worth naming on this gas.

### 5.3 A real recycle gas: the let-down purge, and loop pressure

The gas: hydrogen 85 %, C1 to C4 counted as methane 13 % (no records yet for ethane and heavier), nitrogen 2 %; activated carbon alone.

| Purge let down to 25 bar, tail 1.5 bar (`h2_purge`), 1.6 m beds, 40 mol/s a bed on feed | Hydrogen | Recovery |
|---|---|---|
| 4 beds, 2 equalizations, 240 s step | 99.999 % | 78.8 % |
| 4 beds, 360 s / 480 s | 99.58 / 98.28 | 86.3 / 89.9 |
| 6 beds, 3 equalizations, 240 s | 99.95 | 82.8 |
| 10 beds, 4 equalizations, 240 s | 99.87 | 85.4 |

Nitrogen is the impurity that breaks through first here: this carbon holds little of it (0.2 mol/kg at 1 atm).

Plants at this pressure report 85 to 90 % at 99.9 %.

The whole recycle gas at 144 bar on U-400's beds, 982 mol/s, tail 3 bar (`h2_recycle`): 99.99 % at 49 % (30 s step), 96.8 % at 79 % (60 s), 90.8 % at 90 % (120 s); with the tail at 20 bar 90.1 % at 75 %. No setting gives both: at loop pressure the gas in the bed's voids is as much as a step's feed. This agrees with the patent's prior art, which lets the gas down to 25 bar first.

### 5.3a Recovery against the bed count

Reformer gas on activated carbon, the same feed per bed on feed, 150 s step (`h2_carbon`):

| Beds, equalizations | Hydrogen | Recovery |
|---|---|---|
| 4, 2 | 99.9989 % (99.99 % on 180 s) | 76.1 % (80.6 %) |
| 6, 3 | 99.968 | 80.8 |
| 10, 4 | 99.933 | 83.6 |
| 10, 4, purge gas taken after the last equalization | 98.97 | 90.5 |

Each added equalization buys 3 to 5 points. Ten beds reach 83.5 % at 99.93 %, where plants with 10 to 12 beds report 85 to 90 % at 99.9 %: 2 to 6 points under them, on one carbon and step times not tuned for ten beds.

**The first run of this table was wrong, and the owner's doubt found it.** It used the reprinted Langmuir constants and stayed near 75 % at 99.9 % for any bed count. The grid was not the cause (20, 40 and 80 cells agreed within 0.04 point of purity); the adsorbent's data were (section 13a).

### 5.4 Air

Two beds of 0.93 m by 0.163 m, one equalization, 30 s step.

- Oxygen on 13X, 6 → 1.013 bar, 0.22 mol/s: 93.5 % oxygen (nitrogen 1.9 %, argon 4.6 %) at 34.7 % recovery, the bed settled 25 K above the feed (product at 343 K, tail at 294 K). At 0.25 mol/s 86.1 % at 47.7 %, at 0.30 mol/s 66.5 %; a 24 s step gives 93.4 % at 7.9 %, a 36 s step 81.0 % at 51.9 %. The window is narrow, as in real small units: about 93 % at 31 to 34 % on these beds (Dhamanekar et al. 2025, another cycle), 93.4 % at 20.1 % and 94.5 % at 34.1 % elsewhere (Arora and Hasan's review table).
- Vacuum swing, 1.5 → 0.3 bar, 0.10 mol/s: 88.3 % at 38.8 %; at 0.08 mol/s 95.0 % at 14.2 %. With the tail at 0.4 bar 87.0 % at 26.3 %.
- Nitrogen on carbon molecular sieve (Marcinek 2021's pilot: 0.581 m by 66 mm, 8 bar, 60 s half cycle, 0.01525 mol/s, the pilot's own step times): 3,580 ppm oxygen at a product of 0.465 of the feed (purge ratio 0.31); 4 ppm at 0.376 (purge ratio 1). Measured on the same sieve: 1000 ppm at 0.314, 10 ppm at 0.129. The model is optimistic by about a third in product at 1000 ppm and more at 10 ppm (its rate law is a plain linear driving force; the thesis's is quadratic with a loading factor).
- **With the sequencer's own step times** (package A0, 2026-12-25): the same nitrogen bed at a 59 s step gives 12,250 ppm oxygen at a product of 0.52 of the feed with a purge ratio of 0.31, 5 ppm at 0.43 with a purge ratio of 1, and 23 ppm at 0.38 with a 30 s step and 0.31. The nitrogen process's trial is the purge ratio 1 point.
- Where a cycle uses all its product to purge and fill (no equalization on these beds, too short a step, or too little feed) the unit gives **no net product**. This is the player's set-up, shown as an alarm.
- **These air numbers replace the first run's** (oxygen 91.8 % at 42.2 %, vacuum swing 95.3 % at 19.5 %). The first steady test stopped after about 250 cycles while the small beds still warmed; left to run, the same set-ups end at 86.1 % and 88.3 %. The oxygen case's feed was then moved from 0.25 to 0.22 mol/s, a working point at the measured purity.

### 5.5 Cost

11 ms and 1040 steps a bed cycle in Node (20 cells, 5 compounds); state 221 doubles. A steady state from a new bed takes the solve 60 to 180 cycles for a hydrogen unit and 250 to 400 for a small air bed (with its jumps; 1,500 to 4,000 plain cycles without them). The world runs one bed cycle per bed cycle of process time (150 s of play for the base case), on a worker.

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

Every compound is conserved by construction. Checked on 20 s cycles over 7.7 Mmol fed: the balance closes to 1e-7 mol; a unit built empty gives no product in its first bed cycle (155 s of play), 37.6 kmol in the second and 80 kmol from the third (5 minutes of play); it comes up by itself.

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
- **Why the feed volume mode**: at half feed the timer keeps 25 to 30 kmol of 67.8 fed a cycle (the purge and the fill take the rest); the feed volume mode stretches the cycle from 584 to 1168 s and keeps 74.7 of 131.1 kmol.
- **A purity loop is the player's**: a composition sensor on the product line (`Sensor.Kind.COMPOSITION`), a controller or program block, and the handle "Adsorption time" or "Feed per step". This needs a data socket on the set (`EquipmentServices.serviced` true for `ADSORBER`).
- **Handles** (`ControlOutput.Kind`, appended): `ADSORBER_PRODUCT_PRESSURE`, `ADSORBER_TAIL_PRESSURE` (PRESSURE), `ADSORBER_STEP_TIME`, `ADSORBER_STEP_FEED`, `ADSORBER_PURGE` (NUMBER), `ADSORBER_RUN` (STATE: off holds the sequencer). **Built-in readings** (`BuiltInInputs`): cycle time (NUMBER, s), product share of the feed (FRACTION), highest bed temperature (TEMPERATURE), gas speed over lifting speed (FRACTION).
- **Alarms** (`EquipmentAlarm`): NO ADSORBENT (the set is shut and takes no feed until it is charged), NO NET PRODUCT, BED LIFTING (gas speed over the lifting speed; the take is capped at it), TAIL BLOCKED, ONE BED, NOT HELD (a feed compound above 0.1 % with no record: it leaves with the tail).
- **Page**: the settings above; the step chart of one bed with its pressures (AD, ED, PP, BD, PU, ER, FR written in full: "Adsorption", "Equalization", "Provide purge", "Blowdown", "Purge", "Final fill"); readings: cycle time, product share of feed, feed per step, gas speed and lifting speed, bed temperatures, what the beds hold. No abbreviations in labels.

Player edits are queued engine events and take effect at the next bed cycle; the page shows them as pending.

## 8. Equipment, adsorbents, loading

- **Shape**: `AdsorberDesign` as it is (diameter 1 to 4.6 m, bed height `max(2.5, min(9, 2 D))`), beds 2 to 4 offered (1 stays readable). Six to twelve beds (recovery 86 to 90 %) are a later look package: the model already takes any count.
- **A different adsorbent for each process, made in the catalyst shop; a set is charged with one adsorbent before use** (owner, 2026-12-25). No adsorbent serves every process: each record holds only the gases it was measured with, and the shop offers adsorbents by the process they serve.
- **Adsorbent records**: a new material kind, `data/icheme/materials/adsorbents/<id>.json` (pattern: `CatalystCatalog`; the kind is added to `MaterialCatalog`'s allowed set): `revision`, bulk and pellet density, bed and pellet void, pellet diameter, heat capacity, and per compound id the six constants, the heat of adsorption (J/mol) and the rate constant (1/s). First records: `activated_carbon` (Yang et al. 2008), `zeolite_13x` (Dhamanekar et al. 2025), `carbon_molecular_sieve` (Marcinek 2021), with the values of `tools/psa-law/adsorbents.json`. Each record is one material from one source (section 13a). **No product name goes into the mod** (owner, 2026-12-25): not in a record's id, its shown name or its text, nor in any label. The commercial grade a source measured is named only in this plan's section 13 and in the law check's data, which the mod does not ship. Zeolite 5A stays in the law check (the measured unit is layered with it) and gets no record yet.
- **Process records**: a second kind, `data/icheme/materials/adsorption_processes/<id>.json`: `revision`, the light product's compound id, its one adsorbent's id, and a pilot trial (feed shares, temperature, product and tail pressure, beds, equalizations, step time, purge ratio, bed size, flow). A datapack adds a process with its adsorbent. First records:

| Process | Adsorbent | What it holds back | Pilot trial (the law check's case) |
|---|---|---|---|
| `hydrogen_purification` | activated carbon | carbon dioxide, methane, carbon monoxide, nitrogen | `h2_carbon`: 99.999 % at 76.1 % |
| `oxygen_from_air` | zeolite 13X | nitrogen (argon passes with the oxygen) | `o2_13x`: 93.5 % at 35 % |
| `nitrogen_from_air` | carbon molecular sieve | oxygen, by rate (argon taken as not held: it leaves with the nitrogen) | `n2_cms` with a purge ratio of 1: 5 ppm oxygen at a product of 0.43 of the feed |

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

The tile `swing_adsorber` (`science/flowsheet/unit/AdsorberUnit`, shown as "Pressure swing adsorber") takes the same adsorbent, charge and settings and runs `SwingSteady` (warm from the tile's last solve; from a new bed 60 to 180 cycles for a hydrogen unit, 250 to 400 for a small air bed, at most 1,500, on a worker). The set's size is its door's (beds, diameter, charge), as a trickle bed's: the sheet never sizes it, since the result depends on the bed. `AdsorberSizing` rates the door's set on the run (gas speed at most 60 % of the lifting speed; this replaces the 0.1 m/s placeholder), and a reading gives the least diameter that meets it. The world unit never sizes itself.

## 10. Applications

Served by the first three records: hydrogen from reformer, shift or gasifier gas; hydrogen from refinery off-gas and hydrotreater or hydrocracker purge; reformer net gas; ammonia and methanol loop purge; oxygen from air by pressure or vacuum swing; nitrogen from air for blanketing and purging (the mod's gas blanketing can use it); carbon dioxide from biogas or natural gas on carbon molecular sieve or 13X (methane as the light product).

With further records, same unit: air and gas drying (heatless dryer, alumina or silica gel); carbon dioxide capture from flue gas by vacuum swing (13X; the heavy product is the tail); nitrogen rejection and helium or argon purification; coke oven gas; olefin from paraffin (propylene/propane on 4A or silver adsorbents); normal from iso-paraffins (5A); ethanol dehydration (3A, vapour phase); solvent vapour recovery; carbon monoxide recovery (copper adsorbents).

## 11. The test world: one shared hydrogen unit (owner, 2026-12-25)

The three placeholder purifiers sit on the whole recycle gas at 46 to 144 bar; section 5.3 shows a real unit does not belong there. The amine absorber takes the hydrogen sulfide; the swing unit's job is the make-up and the light ends. The owner chose one unit for the three hydroprocessing units. (Not taken: a purge unit on the hydrocracker only; units left in the loops.)

**What is built** (package T, after the amine batch merges):

| Part | Design | Numbers |
|---|---|---|
| Raw hydrogen | a source of shifted reformer gas at 23 bar and 310 K (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %), through a flow control valve whose set comes from the hydrogen header's pressure controller | about 1180 to 1240 mol/s at full make-up |
| Loop purges | each loop, after its absorber, bleeds through a flow control valve into the unit's feed header | 1 % of each recycle: about 2.7, 9.8 and 10.2 mol/s |
| The unit | four beds of 3.4 m (bed 6.8 m), charged by the rig with activated carbon: 119 t (1190 items) | product 22 bar, tail 1.5 bar, step on feed volume at 1.35 bed volumes (60 s at full feed), purge ratio 1.2, 2 equalizations |
| Make-up compressor | product to a hydrogen header at about 150 bar, two stages with an intercooler | 680 to 710 mol/s (1.4 kg/s); about 5.4 MW at 75 % efficiency |
| Make-up to the loops | each loop's make-up valve takes from the header in place of its generator | 26.75, 317 and 333 mol/s: 677 mol/s |
| Tail gas | to a void at 1.5 bar (later fuel gas) | about 530 mol/s, 43 % hydrogen, 41 % carbon dioxide |

What leaves the world: the purifiers X-301, X-401 and X-501 and the three make-up generators at loop pressure.

**Expected** (`h2_shared_short`, `unit_shared_short`): 99.89 % hydrogen at 75.5 % recovery, product 0.574 of the feed (712 mol/s of 1240; the header's pressure controller trims the raw gas to what the loops take), carbon monoxide the main impurity, gas speed 0.16 m/s against a lifting speed of 0.28, Ergun's drop 0.10 bar. Charged and built without gas: first product 60 s of play after the feed starts, full product from 115 s.

**Why 3.4 m and not the largest beds.** Four beds of 4.6 m by 9 m (`h2_shared`) give 99.998 % at 76.4 % on a 150 s step, but full product only 5 minutes of play after the feed starts, and the three units wait for it. Hydrotreating does not need the last 0.1 point; the short cycle brings every unit up inside the 5 minutes the start rule asks.

**The loops' own purity.** The test world's recycle gas is 97.7 to 99.1 % hydrogen because the mod's hydroprocessing laws make no methane, ethane or propane; a real loop sits at 80 to 84 % and needs its purge (section 2). With the laws as they are the three purges carry almost only hydrogen and the unit's work is the raw make-up gas. A light-gas make in the reaction records (the catalyst lane's, its own package) would give the purges their real job; it is decision 8.

**No scripted start.** The source, the valves' controllers, the unit's sequencer and the compressor are on from the build. The header's pressure controller raises the raw hydrogen as the loops take make-up.

**For package T to settle on the rig**: the compressor's kind, driver and capacity control from the machines the mod has (the header's pressure is held by its speed or by a spill-back valve, an ordinary loop); whether the diesel unit (46 bar) takes from the 150 bar header through its valve or from between the stages; the power supply's 5.4 MW; the unit's tag in the world's scheme. A nitrogen unit on air for the tank blanketing is not part of it (a later, optional package).

## 12. Formats, memory, cost, determinism

- **Facts**: appended to `FluidDeviceSpec.Purifier` and `PurifierFacts` inside the schema in force (37 today; defaults read as the placeholder never did: a set with no charge shows NO ADSORBENT and stays shut), new corpus image `schema-37-adsorber/`. **State**: `PurifierUnit.State` changes its table's job: a new state format number, reserved per `COLLABORATION.md` section 3 before the first code commit. On `main` (read 2026-12-26 at `bf76304cd`, release 0.45.0): the protocol in force is `icheme-50` (the catalyst life batch's), and the amine batch has reserved state format 59, shape fields 22 and `icheme-51`; each row says the next batch takes the next number. So this batch takes **state format 60** and, for the new controls and the charging menu, **`icheme-52`**: both **reserved on `main`** on the owner's word (2026-12-26, commit `949b2805e`, two rows in `FORMATS.md`). This batch adds no shape field. **Protocol**: that `icheme-` number. **Material package**: two new kinds (`adsorbents`, `adsorption_processes`), `revision` per record. **Item**: `icheme:adsorbent` with one component, the adsorbent's id. **Shop**: nothing new saved; `CatalystShopNetwork` gains one payload, Make adsorbent (container, adsorbent id, count), with the same protocol number. `FORMATS.md` rows change in the same commits.
- **Memory per unit**: facts (charge, settings, holdup: under 1 kB), the table (2 C + 4 doubles), the model profile (20 · (2 C + 1) + 6 doubles: 4 kB at 12 compounds). Working arrays belong to the worker. A gate like `ReactorMemoryTest`, limit 16 kB.
- **Cost**: one worker solve per bed cycle, about 10 to 30 ms. Nothing on the tick.
- **Determinism**: `DeterministicMath` for `exp` and `pow`; 20 cells; one step rule (a cycle's largest step is the smaller of 1 s and a 120th of the adsorption time, halved where a cell would give more than half its gas). With it recovery is within 0.05 point of a four times finer step; the impurities of a 99.999 % product are not (13 ppm against 1 ppm): the last nines are the grid's, not the adsorbent's; the fixture pins single steps to 1e-12 relative and steady cycles to 1e-9.

## 13. Sources and constants

READ by me on the page: Yang et al. 2008 (cycle chart, runs, beds, solids, and its Table 5: the dual-site Langmuir constants of its own isotherms on Calgon PCB carbon and W R Grace zeolite 5A); Ko and Lee 2023, Trans. Korean Hydrogen New Energy Soc. 34(1), Table 1 (heats of adsorption and rate constants of the same group's carbon and 5A; its four-constant Langmuir set is no longer used). READ by an agent on the page: Dhamanekar et al. 2025 (arXiv:2502.02268, 13X: N2, O2, Ar); Marcinek 2021 (thesis, carbon molecular sieve CT-350); Arora and Hasan 2021 (5A: N2, O2); Ramani 2023 (N2 on another carbon); US 6,740,226 and US 11,091,704 (recycle gas, purge, plant recoveries). All open literature. No NIST data.

To confirm in package A0: the temperature constants of Yang's Table 5 (its isotherms were measured at 293.15 K only, so they come from elsewhere), the six-constant table on the page (read so far by an agent), argon on carbon molecular sieve (derived).

### 13a. The raw data check (2026-12-25, on the owner's word that carbons differ)

1. **The table as entered equals the print** (Ko and Lee, Table 1, read again): four constants a gas, hydrogen's first one misprinted.
2. **That table is not this carbon's measured isotherm.** It is a four-constant Langmuir set (the paper's section 2.3 names the form). Yang et al. 2008 measured the same grade to 20 atm at 293.15 K and fitted two sites (Table 5; its Fig. 4 and 5 show the points). At 293.15 K and 10 atm, mol/kg, reprinted set against measured fit: hydrogen 0.43 / 0.22, carbon monoxide 3.45 / 2.13, methane 4.76 / 3.79, carbon dioxide 6.38 / 7.10 (at 1 atm 2.08 / 3.02). The reprinted set doubles the hydrogen held and overstates the key impurity's capacity by half.
3. **The measured fit is now the data**, checked against the figures' points (carbon dioxide 7.1, methane 3.7, carbon monoxide 2.1, hydrogen 0.2 mol/kg at 10 atm). On zeolite 5A hydrogen's second site (0.004 mol/kg, with a constant that would shut every other gas out of the site) is left out.
4. **What moved**: four beds from 99.92 % at 74.4 % to 99.9986 % at 76.1 %; ten beds from 99.52 % at 83.1 % to 99.93 % at 83.5 %; the comparison of 5.1.
5. **The reprinted set is the same group's six-constant set with the exponent dropped, not a new fit** (an agent read the six constants in Franco 2014, MSc thesis, Univ. Porto, Tables 5.4 to 5.6, credited to Jee, Kim and Lee 2001: the first four equal the reprint's; the exponents at 303 K are 1.12 for hydrogen, 0.80 methane, 0.89 carbon monoxide, 0.88 carbon dioxide). Nitrogen on this carbon and on the 5A now comes from that table (same grade): 0.20 mol/kg at 1 atm on the carbon, where the borrowed value gave 0.40.
6. **Carbons differ**, computed at 303 K from each source's own constants (the agent's arithmetic; PCB by the six-constant set):

| mol/kg | Calgon PCB | Norit R2030 | AC5-KS (Porto) | Porto carbon (Ribeiro 2008) | Park 1998's carbon | Energies 2026 carbon |
|---|---|---|---|---|---|---|
| CO2, 1 bar | 1.73 | 2.30 | 2.49 | 2.07 | 2.64 | 1.73 |
| CO2, 4 bar | 3.79 | 4.60 | 5.40 | 3.51 | 5.08 | 4.10 |
| CH4, 1 bar | 0.93 | 0.92 | 1.12 | 0.92 | 1.09 | 0.93 |
| CO, 1 bar | 0.44 | 0.70 | 0.50 | 0.43 | 0.50 | 0.43 |
| N2, 1 bar | 0.19 | 0.30 | 0.34 | 0.29 | none | none |
| H2, 10 bar | 0.48 | 0.24 | 0.33 | 0.28 | 0.14 | 0.34 |

   Hydrogen held differs by a factor 3 between carbons and nitrogen by a factor 2; the carbon dioxide rate constant runs from 0.036 (PCB) through 0.064 to 0.19 1/s. PCB is at the weak end for nitrogen and carbon dioxide. Sources: Energies 2021, 14, 2450 (R2030, AC5-KS, after Lopes 2009); Franco 2014 (after Ribeiro 2008); Sci. Rep. 2025 (after Park 1998); Energies 2026, 19, 1074. A second hydrogen carbon is a second record once one of these sets is read on the page.
7. **Plant figures by bed count** (reformer-type gas; the agent's reading of a vendor paper and patents): 4 beds 65 to 75 % in the first units and 77.5 % at 99.9999 % on a pilot (11.7 → 1.33 bar); 4, 5 and 6 beds 81.0, 85.5 and 88.0 % at 99.999 % (simulated, 26 bar); 10 beds 84 % (stated) to 91 % (simulated); the vendor's range 80 to 90 %. The model's 76 % on 4 beds and 83.6 % on 10 are inside these.
8. **Still mixed**: heats and rate constants are the reprint's (the same group's values for the same grade); oxygen on 5A comes from another 5A; C2+ and water have no data.
9. **Consequence for the records**: an adsorbent record is one material from one source, with its `source` (the papers) in the record; its id and shown name say what it is (`activated_carbon`), never its maker or grade (owner, 2026-12-25: no product names in the mod); a gas borrowed from another material is marked in the record. A second carbon is a second record under a generic name of its own (by what distinguishes it, such as its raw material), and the shop lists both under the process.
10. Pellet size: Table 1's "average pellet size" (1.15 and 1.57 mm) is read as the radius (6 to 16 mesh is 1.2 to 3.4 mm across).



Paywalled, for the owner to fetch, in order of need:

1. Malek and Farooq 1997, AIChE J. 43(3), DOI 10.1002/aic.690430321: ethane and propane on carbon and silica gel with rate constants (the C2+ of a hydrotreater purge).
2. Xiao et al. 2016, Int. J. Hydrogen Energy, DOI 10.1016/j.ijhydene.2015.11.126: the original of the hydrogen constants.
3. Lopes et al. 2009, Sep. Sci. Technol., DOI 10.1080/01496390902729130: water (the sweet gas is saturated).
4. Park, Kim and Cho 2000, AIChE J., DOI 10.1002/aic.690460413: layered beds, a second measured unit.

## 14. Simplifications (S1 to S9 approved by the owner, 2026-12-25)

| # | Simplification | Effect, in numbers |
|---|---|---|
| S1 | One bed simulated; the others are it, shifted | exact for identical beds at a cyclic steady state; a transient is that of one bed |
| S2 | Equalization is complete | recovery 7 to 12 points high against the laboratory unit of 5.1 (16 at 9 atm), whose own equalizations stop about 30 % short; in line with four-bed plant figures (5.2) |
| S3 | Ideal gas inside the bed; one pressure per bed; one temperature for gas and solid | Ergun's drop is 0.01 to 0.1 bar of 22; at 144 bar hydrogen's compressibility is 1.09, another reason not to run there |
| S4 | Linear driving force, constant per pair | carbon molecular sieve product a third high at 1000 ppm oxygen |
| S5 | A compound with no record leaves whole with the tail and takes no capacity | right direction for C2+, water, ammonia; their load on the bed is not counted until records exist (papers 1 and 3) |
| S6 | The world advances one bed cycle per table; at a time factor where the engine cycle is longer than the bed cycle, the model lags | none at the default factor for cycles of 40 s and more |
| S7 | Adsorbent does not wear or poison | real life: 10 years and more unless wetted |
| S8 | The product is steady across a bed cycle (the yield, not the step's own trace) | hides a purity ripple of about 0.01 point inside a cycle |
| S9 | Feed-side drop fixed at 0.5 bar | as the placeholder |
| S10 | One adsorbent a set (the owner's word); real hydrogen units layer carbon under a zeolite | under half a point on reformer gas (76.1 against 76.4 % at 99.998 %) |

## 15. Work packages

**One build thread at a time** (owner, 2026-12-26: "use only 1 active build thread"): the packages that are left run one after another. While a thread builds, the main thread writes the next brief, reviews and merges.

Every code package is a sub-thread in its own worktree on a branch off the batch branch (it runs Gradle); model and effort by the task. Tests: after `testClasses`, `node tools/merge-lane/affected.mjs select --since <last pass>` and only its PICK lines, with `--init-script tools/merge-lane/record.init.gradle -PlaneTests=<file>`. Reporting: a note at most every 50 minutes, at once on a decision, a final report.

| # | Package | Files and change | Proves; done when | Model |
|---|---|---|---|---|
| A0 | Law check closed | `tools/psa-law/law.mjs`: a `--fixture` mode writing `src/test/resources/com/wormzjl/icheme/science/adsorption/psa-law.json` (per case: settings, 3 single steps of each end condition with full state before and after, one cycle's sums, the steady result; the two unit scenarios' per-cycle bookings). Constants of section 13 confirmed or corrected. | **Done 2026-12-25 in the main thread** (the mode is about 100 lines of the planning tool, and its format is what A1's brief rests on): 18 cases and 3 unit scenarios, 512 kB; printed results unchanged. The file is written and committed by A1 with the tests that name it. The three constants checks of section 13 are not done here: they stay with A2's records. | main thread |
| A1 | Laws | new `science/adsorption/`: `Adsorbent` (record: a named grade, each gas one or two sites of six constants), `AdsorbentCatalog`, `SwingBed` (state arrays, `step`), `CycleChart` (`adsorbing`, `mostEqualizations`, step list and times), `SwingCycle` (`run`), `SwingSteady`, `SwingSettings`, `SwingReadings`, `SwingBooking` (the four lines of section 6). Port of `law.mjs`; `DeterministicMath`; no allocation inside `step`. Tests `SwingBedTest`, `SwingCycleTest`, `SwingBookingTest` on the fixture. | **Merged 2026-12-25** (`f7ec0de0d`; the records went to A2, the booking is `SwingSequencer`): steps equal to 1e-12, steady cases to 1e-9, booking balance exact; pitfalls: the closed end's rounding (`flow[n] = −b`), the ramp given per sub-step (`bc.at(dt)`), a cell with none of a gas has no slope | Opus high |
| A2 | Records | `MaterialCatalog` (kinds `adsorbents` and `adsorption_processes`; hot file, one writer), three adsorbent records (`activated_carbon`, `zeolite_13x`, `carbon_molecular_sieve`: one material and one source each; renamed from product-named ids on the owner's word, 2026-12-25) and three process records, `science/adsorption/AdsorptionProcess`, `AdsorbentCatalogTest` (records equal the tool's JSON; a process names an adsorbent that exists, and its trial's gases have records) | **Merged 2026-12-25** (`4eaea80f6`): records load; revision 1; the oxygen trial at 0.22 mol/s; argon on the sieve entered as not held | Opus medium |
| S1 | Simulator | new `science/flowsheet/unit/AdsorberUnit` under the tile id `swing_adsorber` (the placeholder `PurifierUnit` keeps the id `adsorber`, off the palette, for the three hydroprocessing sheets and their stored cases until package T) (params: adsorbent, charge, tail pressure, step mode, time, feed volumes, purge, equalizations, beds), `AdsorberSizing`, `client/gui/flowsheet/UnitDoors` and `Tiles`; `PurifierUnitTest` rewritten | **Merged 2026-12-26** (`539013371`; built in the A1 thread): the tile equals a direct `SwingSteady` solve on its inputs and is near the fixture's `h2_carbon` (one adsorbent a set, so not 5.2's layered case); the bed stays warm between the loop solver's passes and between runs; the set's size is its door's; `gui-creation` skill read | Opus high (the A1 thread: it holds the laws, and the warm start inside the sheet's loop is a solver coupling) |
| W1 | Item, charging, facts | `world/item/AdsorbentItem` with its id component (`ModItems.ADSORBENT`); `runtime/fluid/AdsorberCharge` (capacity, `load`, `unload`, `takeAll`, running: the form of `ReactorCatalyst`), its `FluidWorldAuthority` calls, a charging menu and screen on the pattern of `ReactorCatalystMenu` with one zone, the removal drop in `StructureRegistration`; `FluidDeviceSpec.Purifier` and `PurifierFacts` appended (the charge: one adsorbent id and kg; the settings; the holdup), `FluidFacts` section, corpus image `schema-37-adsorber/`, `FORMATS.md`. Tests `AdsorberChargeTest`, GameTest batch `adsorber` | **Merged 2026-12-26** (`ae97bb7f0`, merge `c227105e3`; it changes no behaviour of the running set; protocol `icheme-52` in force on the branch; the set's size comes from the structure the runtime already records, no size field; the tail pressure's cross-limit is the page's and the law's, not the record's; the reactor's catalyst menu and screen now share `BedSlotsMenu` and `BedSlotsScreen` with the set's): one adsorbent a set, another refused; no move while it takes feed; unload and reload to the item; a saved set reads back equal; the old image `schema-37-purifiers/` still reads (no charge) | Opus medium |
| C | Shop | `science/adsorption/AdsorbentTrial` (a process record's trial through `SwingSteady`, at three step times: 0.8, 1 and 1.2 of the record's); `network/CatalystShopNetwork` (Make adsorbent: the server checks the id against the catalog, at most a stack, the output slot empty); `client/gui/common/CatalystShopColumn` (the product choice, the adsorbent's Design, Test and Make pages), `CatalystShopDraft`, a new `IsothermGlass`, `AdsorbentTestRunner` (the form of `CatalystTestRunner`), `client/gui/screens/inventory/CatalystShopScreen`; `en_us.json`. `CatalystShopSlots`, `CatalystShopTags` and the catalyst's pages unchanged. Tests: `AdsorbentTrialTest` (the three trials equal the fixture's cases), `CatalystShopColumnTest` extended, GameTest batch `catalyst` gains Make adsorbent | **Merged 2026-12-26** (`2c5959c65`, merge `047fcbf9f`; the product keys sit in the title strip and the catalyst's pages are pixel-equal below it; the Design glass also shows each gas's uptake rate; a gas with an entry of zeros is "Not adsorbed"; `catalyst_shop_make_adsorbent` within `icheme-52`): a player makes each of the three adsorbents and reads its trial; the catalyst pages' renders unmoved; `gui-creation` skill read | Opus medium |
| W2 | Runtime | `PurifierOperation` (the booking of section 6, the sequencer's clock, hold, modes), `SwingSequencer` gains what A1 left out: a changed program taken at the next bed cycle, and its state saved and restored (holdup, table, carried pressures, phase, the feed taken), `PurifierCut` (tail set, take capped at the lifting speed), `ProcessSolveServices.submitPurifier` (one bed cycle on the worker), `PurifierUnit.State` (profile, pressures, clock, table; new state number), `GasPurifier` and `PurifierTable` removed with their tests, `PurifierWorldTest` rewritten, `AdsorberMemoryTest` | **Built and reviewed 2026-12-26; its findings fixed** (head `456a1cebb` on `claude/psa-w2-runtime`, with the frozen-bed rule for a refused bed cycle as `dd0a53bb9` on `claude/psa-w3-page`; not merged into the batch branch; GameTest `adsorber` green, `hydro-purifier` red until T by design). First report: head `609fd480d`, seven commits; the selected classes green: 603 in `test`, 22 in `holdGates`, 1 in `equipmentGates`; the findings: an uneven tail flow at the bed cycle's end, a tail gas booked too cold over a first fill at a small bed driven hard, no limit on the step in the feed volume mode; see the batch README). Started on the owner's word (branch `claude/psa-w2-runtime`, Opus high; the brief's design, where it moves from section 6: the holdup and the tail share one molar enthalpy each engine cycle, in place of an enthalpy target for the holdup; a set runs from a quarter of its full charge; the worker's job is a new `SwingJob`, and `GasPurifier` stays for the sheet's placeholder tile until T; the branch is not merged alone, W3 and T follow on it, because the test world's three sets stop): component and energy balance exact over 500 cycles with feed changes and a hold; an uncharged set takes no feed; a charged unit built without gas gives full product by its third bed cycle; a lost state rebuilds and the holdup stands; 16 kB | Opus high |
| W3 | Control and page | `EquipmentServices` (data socket), `ControlOutput.Kind`, `ControlOutputs`, `ControlHosts`, `BuiltInInputs`, `EquipmentAlarm`; `PurifierColumn`, `FluidView.Purifier`, `FluidNetwork.Controls`; `en_us.json`; software renders | every setting editable, pending shown, handles writable from a program block; `PurifierColumnTest`; `gui-creation` skill read. **Built and reviewed 2026-12-26** (head `ee4201483` on `claude/psa-w3-page`, ten commits on W2's head, not merged into the batch branch: it merges with T; 727 classes and 4,841 tests in `test`, 22 and 162 in `holdGates`, 49 and 481 in `equipmentGates`, green). Run in the W2 thread (Opus high where this row says Opus medium: it holds the runtime's context and is the one build thread; a new thread can start only in an owner turn), branch `claude/psa-w3-page` from W2's head (brief `tmp/psa-briefs/W3.md`). Where the brief moves from section 7: no control handle for the product pressure or the tail gas pressure (they set port pressures, which compile from the stored settings; a handle is an overlay read at the unit's cycle); the handles are the step time, the feed per step, the purge ratio and run or stop | Opus medium |
| T | Test world | section 11's shared unit in `testworld/` (`HydroUnitRig`, `HydroUnit`, `ReactionTestWorld`): the raw hydrogen source, the three purges, the unit with its charge of activated carbon, the make-up compressor and header; the three purifiers and make-up generators removed; the three sheets of `HydroUnitSheets` moved off the placeholder tile, and the placeholder (`flowsheet/unit/PurifierUnit`, its sizing, `Limit.ADSORBER_SPEED`, its door) removed; `HydroPurifierGameTests` rewritten; after the amine batch | product 680 to 710 mol/s at 99.8 % or better once settled; first product 60 s and full product 120 s of play after the feed, each hydro unit up within 5 minutes; no scripted start; GameTest batch run by name | Opus high |
| U | Close | tutorial chapter, translation commit, code guide chapter, `CHANGELOG.md`, version proposal (`merge-prep` skill) | on the owner's word | Opus medium |

**Checked again 2026-12-26, after `main` 0.45.0 was merged in:** acid removal, the reactor readings, catalyst life and the hydroprocessing light gas batches are on `main`, so their holds below are over; the amine batch's second part is still open. State format 60 and `icheme-52` are reserved (section 12), so no remaining package waits for a number. As first written: Held by another batch (checked 2026-12-25): `MaterialCatalog` is changed by the amine batch's branches, so A2 builds its records and classes and leaves the two lines in that file until the amine batch gives it up; `CatalystShopColumn` and `CatalystShopScreen` are changed by the readings and acid removal branches (package C waits for them); `HydroUnit` by acid removal (package T waits).

Order: A0 → A1 and A2 side by side → S1, W1 side by side → C and W2 side by side → W3 → T → U. Look and sound of the set (valve skid, sequencer cabinet, switching sound, six to twelve beds) are built later in the main thread from references.

Ruled out: a fixed split per adsorbent (not mechanistic: no response to pressure, step or purge); simulating every bed (N times the cost and memory for the same steady state); the swing on the island solver's time steps (a bed step is 0.1 s; the cut-unit table is the mod's form for this); a built-in purity controller (the unit would solve against a target).

## 16. Decisions for the owner

1. **Test world position**: decided by the owner on 2026-12-25: one shared unit (section 11).
2. **Simplifications S1 to S9** of section 14: approved by the owner on 2026-12-25 ("Approve all"). S10 is the owner's own.
3. **My own additions**, each removable: the holdup as a saved fact; the "Feed volume" step mode; the hold without feed; the tail gas pressure set with vacuum allowed; the data socket with its handles and readings; the purity loop left to the player's composition sensor; adsorbent items of 100 kg without wear; an uncharged set shut (my reading of "charged before use": the earlier draft passed the feed through); process records with a pilot trial, and the shop's Test page for an adsorbent; no free design variable for an adsorbent; a one-bed set holds; unknown compounds to the tail; handles as plain numbers (the signal dimensions have no time).
4. **Bed counts above four** (recovery 86 to 90 % needs 10 to 12 beds): a later look package, or part of this batch.
5. **Papers** of section 13, the first before package A2 closes.
6. **One adsorbent a set, charged before use**: decided by the owner on 2026-12-25 (section 8; simplification S10).
8. **A light-gas make in the hydroprocessing laws** (not in this batch): the reaction laws make no C1 to C3, so the test world's recycle gas is 98 % hydrogen where a real one is 80 to 84 %. Owner, 2026-12-25: "That's not good". Reviewed with options, then handed to the "GUI cleanup" thread on the owner's word (it works on the kinetics); this branch no longer holds the review, whose last commit here is `0f2eecddd` (`documentation/2026-12-25-hydroprocessing-light-gas/`).
7. **Pellet size**: decided by the owner on 2026-12-25: fixed, the size each record's constants were measured at. The shop offers no pellet size.
