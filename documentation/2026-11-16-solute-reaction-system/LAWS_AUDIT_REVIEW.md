# Audit of the unbuilt laws on the bundled crudes

Batch `2026-11-16-solute-reaction-system`, 2026-11-17. Owner: "This kind of issue should be resolve in the planning phase, not in the implementation", then "Yes, audit first". Scope: every law of plan sections 8 and 9 that no work package has built yet, run on the four bundled crudes as the mod now holds them (their measured resins and asphaltenes, their own viscosity and density). Script: `tmp/laws-audit/audit.mjs` (scratch; it reads the bundled records through `tools/crude-grades/lib`).

## Summary

| Law | Checked on real inputs | Result |
|---|---|---|
| Bulk coking (8.5) | Yes, against the phase-separation model | Failed; replaced by the cores form (owner, 2026-11-17) |
| Surface coking (8.4) | Yes: the crudes' viscosity and density, the fired heater's coil bore | **Fails its own target** in the fired heater: 3 to 8 times slower than the plan states. Options F2 |
| Surface coking's crude factor `p` | Yes | Heavy crude and dilbit both sit on the cap; the medium crude is not the reference. Option F3 |
| Desalting (8.1) | Yes: the crudes' viscosity and density | The law holds. The plan's table used viscosities 2 to 3 times the game's: restated below (F4) |
| Hydrolysis (8.2) | Yes: the fired heater's real coil | The residence time must be the oil liquid's: 10 % or 99 % hydrolysed depending on the reading. Option F6 |
| Acid chloride corrosion, M12 (9) | The plan's own arithmetic repeated for an undesalted bundled crude | Consistent; numbers below (F5) |
| Speciation (7.4), ammonium chloride (7.5) | No: their inputs are compounds, not the crude data | Constants recalled (plan O5); open item O2 |
| Coke fines to a solid (5.5) and bulk coking's heat | Yes, with the cores form's amounts | Settling stands; the unbooked heat is no longer negligible in a long hot holdup. Options F7 |

Not a law of this batch, but it decides two results above: the dilbit's liquid viscosity is about 20 times too low on the shared cuts (its assay's evidence line `DILBIT_LIMIT`). It desalts and fouls like a medium crude.

## Findings

### F2. Surface coking is far slower in the fired heater than the plan states

The plan fits the law to "0.0009 m²K/W in 10 process hours at 350 °C and 1 m/s" on the literature's benchmark oil (Reynolds number 17 100 at 2 m/s). The law's formation term falls with the Reynolds number to the power 0.66, and the Reynolds number holds the tube's bore. The fired heater's coil has a bore of 146 mm (`HeatSides.HEATER_BORE`); the benchmark's tube is near 10 to 20 mm.

Hours to 0.0009 m²K/W at a film temperature of 350 °C, with `p` = 1 (heat capacity and conductivity estimated by Cragoe's correlations, Blasius friction):

| Crude | 20 mm tube, 1 m/s | 20 mm, 2 m/s | Fired heater coil (146 mm), 1 m/s | Coil, 2 m/s |
|---|---|---|---|---|
| Benchmark oil | 8.3 | 14 | | |
| Medium | 22 | 38 | 85 | 166 |
| Heavy | 22 | 38 | 83 | 171 |

At 250 °C the coil takes about 400 hours at 1 m/s and does not foul at all at 2 m/s. With each crude's `p` the coil at 350 °C and 1 m/s takes 63 hours (medium) and 28 hours (heavy).

Options:

- **A. Keep the law as it is.** A fired heater fouls in tens to hundreds of process hours; small tubes foul in about 20.
- **B. Evaluate the Reynolds number on a reference bore of 20 mm** (the size the law was fitted on), so the law depends on speed and fluid, not on the tube's size. The heater then reads as the 20 mm column above. Recommended: the size dependence is an artefact of using a dimensionless fit outside the tube sizes it was fitted on.
- **C. Raise both constants** until the coil meets 10 hours. Not recommended: small tubes then foul in 2 to 3 hours.

**Decided** (owner, 2026-11-17: "Yes, both"): option B, the Reynolds number on a 20 mm reference bore.

### F2b. The plan's fouling time contradicts the owner's decisions of the fouling batch

Owner, 2026-11-17, on the plan's "0.0009 m²K/W in 10 process hours at 350 °C and 1 m/s": "That's too fast". It is also against two decisions the owner made in batch 2026-11-16-fouling-corrosion, which the plan's number predates: D12 (a deposit builds over 100 process hours, ten times the first 10) and D14 (the end deposits halved: hot crude 0.00045 m²K/W, the status `FOULED` from 0.0005). The plan's rate, 2.5e-8 m²K/J, is also about 13 times a plant's by its own count.

Proposed calibration, with option B of F2 and the factor of F3: the medium crude (`p` 1) at a film temperature of 350 °C and 1 m/s reaches `FOULED` (0.0005 m²K/W) in 100 process hours. Both constants are divided by 8.1 (0.0575 to 0.0071, 1.59e-10 to 1.96e-11 per Pa), so the threshold speeds stay. The rate at that point is 1.4e-9 m²K/J, the upper end of what plants measure at that temperature (2e-10 to 2e-9).

Process hours to `FOULED`:

| Crude (`p`) | 250 °C, 1 m/s | 250 °C, 2 m/s | 350 °C, 1 m/s | 350 °C, 2 m/s |
|---|---|---|---|---|
| Light (0.2) | 2 200 | 5 900 | 500 | 840 |
| Medium (1.0) | 420 | 1 300 | 100 | 170 |
| Heavy (3.0) | 130 | 470 | 32 | 57 |
| Dilbit (3.25) | 150 | 430 | 37 | 63 |

**Decided** (owner, 2026-11-17: "default 500h for fouling & corrosion. Configurable in the config"). The two existing settings take the default 500 process hours: `corrosion.yearProcessHours` (was 200) and `fouling.asymptoteProcessHours` (was 100); work package WP-TIME. The main thread's reading for surface coking (WP4c): the law runs on the fouling setting. The medium crude at a film temperature of 350 °C and 1 m/s reaches `FOULED` in `fouling.asymptoteProcessHours`, so at the default both constants are the plan's divided by 40.5 (0.00142 and 3.93e-12 per Pa) and the table above reads five times longer (medium 500 h, heavy 160 h; at 250 °C and 2 m/s the medium crude 6 500 h). A server that sets another time scales the rate by 500 over its value. At the default the rate is 2.8e-10 m²K/J, inside what plants measure.

### F3. The crude factor of surface coking

`p = clamp(asphaltenes / 0.03, 0.2, 3)`. The measured crudes give 0.03 (light, on the floor 0.2), 1.33 (medium), 4.0 and 4.3 (heavy and dilbit, both on the cap 3). Proposed: `p = clamp((asphaltenes + asphaltene_cores) / 0.04, 0.2, 4)`: medium 1.0, heavy 3.0, dilbit 3.25, and oil that has already reacted in a hot holdup keeps its factor. **Decided** (owner, 2026-11-17: "Yes, both").

### F4. Desalting: the law holds, the plan's table is restated

One stage, 54 m², 0.184 m³/s, 5 % wash water, field on (drop 1.3 mm). Viscosity and density are the game's own.

| Crude | 60 °C | 90 °C | 120 °C | 150 °C | 120 °C, no field |
|---|---|---|---|---|---|
| Light: viscosity mPa s, salt removed | 1.7, 85 % | 1.1, 86 % | 0.77, 87 % | 0.58, 88 % | 28 % |
| Medium | 4.3, 79 % | 2.3, 83 % | 1.4, 85 % | 1.0, 86 % | 14 % |
| Heavy | 25, 45 % | 8.1, 67 % | 3.7, 77 % | 2.1, 80 % | 4 % |
| Dilbit | 3.9, 80 % | 1.8, 84 % | 1.0, 86 % | 0.65, 87 % | 18 % |

The plan's table had the medium crude at 8 mPa s (60 °C) and the heavy at 12 mPa s (120 °C), with 73 % and 52 % removed. The trends the owner asked for are there: temperature helps through the viscosity, the heavy crude is the hard one, and without the field little settles. A light crude settles 28 % without a field, more than a plant sees; the 0.1 mm drop of a vessel without a field is the number behind it.

### F5. Acid at the column top, for an undesalted bundled crude

Every bundled crude now states 91 mg of chloride per kg, one sixth of it hydrolysable (15 mg/kg). With 90 % hydrolysed in the furnace: 14 mg of hydrogen chloride per kg of crude. In 3 % of water that is pH 1.9 and 6.7 mm/y on carbon steel at 93 °C; in the first condensate (a tenth of the water) pH 0.9 and 15 mm/y. After one desalter stage at 85 % removal (2.1 mg/kg): pH 2.7 and 3.4 mm/y in the 3 % of water at 93 °C (1.7 mm/y at 38 °C, the plan's own example), pH 1.7 and 7.7 mm/y in the first condensate. The law behaves as designed: an undesalted crude needs the desalter, caustic or a neutraliser.

A stock without stated contents holds no salt (the default profile has none), so worlds that exist today are not touched; only a generator set from a bundled preset carries it.

### F6. Hydrolysis in the fired heater depends on which volume flow sets the residence time

Plan 7.2 gives a passage `τ = V / Q̇`, "the volume flow of its last slice". The game's fired heater: 6 inch tubes (bore 146 mm), one pass per 8 MW, a 10 MW heater's radiant coil 380 m and its convection coil about as long (`HeatSides.heaterPassage`); about 25 kg/s of crude per pass. A crude heater's outlet is half vapour, and the vapour at 2.5 bar is about 7 kg/m³ against the liquid's 600.

| Volume flow used | Residence in the radiant coil | Hydrolysed there (mean `k` 0.032 1/s, 290 to 360 °C) |
|---|---|---|
| The whole stream at the outlet (as the plan reads) | 3.5 s | 10 % |
| The oil liquid, mean of the two ends | about 150 s | 99 % |
| A real coil (liquid holdup with slip) | 60 to 120 s | 85 to 98 % |

The salt is on the oil liquid and reacts there. Proposed: a passage's `τ` is its volume over the oil liquid's volume flow, the mean of its two ends. With it the heater hydrolyses nearly all the hydrolysable chloride, as refineries find and as the plan's own example assumes (90 % at 340 °C); the convection coil alone (250 to 290 °C) gives about 90 %. The preheat exchangers before it (120 to 250 °C, tens of seconds each) give 2 to 20 % each. **Decided** (owner, 2026-11-17: "Oil liquid's flow").

### F7. The cores form makes far more coke in a hot holdup than the plan's "no heat" argument assumed

Plan 8.6 books no heat for bulk coking because the first form coked 1.9 % of 5 % asphaltenes per hour (1e-3 of the mass per hour). The cores form, past its induction period at 400 °C, turns about 5 to 10 wt% of a residue into coke per hour (14 to 28 wt% after 4 h). At about 0.5 MJ per kg of coke that is 25 to 50 kJ per kg of residue and hour, 9 to 18 K per hour of cooling that the model does not show. The mass is exact: section 5.5 takes the coke out of the cuts and into a solid.

It acts only where oil stands above 340 °C far longer than a column's bottom or a heater pass holds it: a blocked-in hot vessel, a batch still's pot run to the end (first coke after 3.6 to 8.5 h at 370 °C, 38 to 89 min at 400 °C). Options: **A**, keep it without heat in this batch and state the miss (recommended: the record's `enthalpy` field is there for the coker unit's batch); **B**, book a stated enthalpy now, which adds an energy term to the tag pass's exchange with the solver. **Decided** (owner, 2026-11-17: "Book the heat now"): option B. The heat is booked where the coke fines become the solid (the exchange of section 5.5, the plan's WP4c): the record `core_coking` states 0.5 MJ per kg of coke (endothermic; the plan's 8.6 value, inside the 0.3 to 0.8 MJ/kg that coking heats give, recalled), the exchange takes that energy out of the stock's internal energy and books it on the ledger as the reaction's heat, so the balance closes. Fines below the flag of 1 mg per kg stay a tag and book none (below 0.5 J per kg of oil).

Coke fines to a solid (5.5) otherwise stands: the flag of 1 mg per kg is passed within the first interval after the induction, and a 50 µm particle settles at 2.0 m/h in 1 mPa s oil, the hot residue's own viscosity (0.3 to 0.7 mPa s at 250 to 350 °C on the game's cuts, so faster still).

## Open items

- **O1.** Closed by F6.
- **O2.** Speciation and ammonium chloride: their constants are recalled, kept by the owner (plan O5). Their inputs are compounds, so the measured crude data does not move them. The ammonia a crude unit sees is the player's neutraliser; no bundled crude makes any.
- **O3.** Closed by F7.
- **O4.** The literature constants of bulk coking are recalled (Wiehe 1993, doi 10.1021/ie00023a001), as the batch README states.
