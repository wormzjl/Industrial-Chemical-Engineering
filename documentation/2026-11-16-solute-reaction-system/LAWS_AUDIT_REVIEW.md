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

### F8. Viscosity, density and wax against solute content (owner request, 2026-11-17)

Request, from a side fork of the main thread: liquid viscosity and density correlated to solute content, and wax correlated to the paraffin share. The fork's numbers were recalled. This is the check on measured data: the ECCC fresh crudes that `tools/crude-grades/fit-g.mjs` uses (32 crudes, 58 viscosity points at 0 and 15 °C), each crude's boiling curve on the shared cuts with the game's mixture law (G 1.0956); `tmp/laws-audit/solute-viscosity.mjs`.

| Finding | 0 °C | 15 °C |
|---|---|---|
| Scatter of ln(measured / model), rms | 1.28 (a factor 3.6) | 1.15 (a factor 3.2) |
| Against asphaltenes, wt%: slope of ln viscosity, correlation, rms left | 0.179, r 0.71, 0.79 | 0.135, r 0.59, 0.93 |
| Against asphaltenes + resins | 0.121, r 0.73, 0.76 | 0.090, r 0.59, 0.94 |
| Against the density gap (API on the cuts − API measured) | 0.235 per API, r 0.75, 0.78 | 0.199 per API, r 0.71, 0.78 |
| Against waxes | r 0.03 | r −0.01 |

- **Viscosity.** Asphaltenes explain part of what the shared cuts miss: from 4 to 13 wt% the data gives a factor 3.4 at 15 °C and 5 at 0 °C, not the fork's 5 to 20. The dilbits read 6 to 12 times too thin at 15 °C (Western Canadian Select 5.9, Cold Lake 11.9); the rest is the cuts' chemistry, which the density gap measures. Both together at 15 °C: ln(measured / model) = −0.27 + 0.081 × asphaltenes wt% + 0.147 × API gap, rms 0.69 (a factor 2.0). The slope falls by a quarter over 15 K; if it keeps falling so, the effect is near 0.06 per wt% at 60 °C and 0.01 at 150 °C (ECCC measures at 0, 5 and 15 °C only: the fall with temperature has no hot data here and needs a source before a law is built): it matters for cold crude (storage, pipelines, pumps), little in a desalter or a heater.
- **Density.** The gap between the cuts' API and the measured one grows with asphaltenes + resins: 0.262 API per wt% (r 0.54), zero near 7 wt%. That is 0.16 % of density per wt%, the ideal mixing of a fraction of about 1 045 kg/m³: plausible for resins and asphaltenes together. For the dilbit (26 wt%, 19 above the zero) it gives +3.1 % (881 to 908 kg/m³ against about 925 real): about 60 % of limit E11's density gap. It moves the desalter's settling most (the water-oil density difference of a heavy crude falls by about a third).
- **Wax.** ECCC waxes range 0.02 to 11.3 wt%; against saturates r 0.22, pour point against waxes r 0.49 (21 crudes). A wax content cannot be derived from a paraffin share on this data: it has to be a content of the crude (a tag), as the fork's second level. It waits on the type tags and is not a law of this batch.

**The structural point.** Tags are moved after the solve; the thermodynamic state and the pipe resistance do not know them. A density or a viscosity that reads tags couples the tag layer back into the solve (lagged, as the reactions' coefficients are, or inside the state). That is a design of its own, with every result on a heavy crude moving. Not decided: the form of the two laws, the coupling, and where the package goes (proposed: designed now, built before the desalter of stage C, because the density moves its law; wax in the reactor units' batch).

**Owner, 2026-11-17:** "Yes, that order": the two laws are designed now and built before the desalter; wax goes to the reactor units' batch. Then: "don't start the desalter yet, there is a phase separation model which is being working on in another thread": stage C (WP6) waits for the owner's word.

**What the design has to settle** (options to the owner before a brief):

- Viscosity is a transport property only (pipes, films, the settling and coking laws read it; the flash does not). A factor on the oil liquid's viscosity from the node's tags at the interval's start couples nothing back into the thermodynamic state.
- Density is in the state: the liquid's volume sets a vessel's level and, in a liquid-full vessel, its pressure. Tags move after the solve, so a content change of 1 wt% would step the liquid's volume by 0.16 % between two intervals, where nothing can flow to absorb it. A density on tags inside the solve therefore needs the tags' volume transported with the mass, which is what a real component does. The alternatives: the corrected density only where laws and pages read it (the settling law, the Contents page, the API), or the cuts' chemistry itself (a second, dense cut family: limit E11's fix), which the data favours: the density gap is the strongest regressor of the viscosity residual (r 0.70 to 0.75) and asphaltenes alone leave the dilbit 2 to 3.5 times too thin.

**Decided** (owner, 2026-11-17). Viscosity: "Yes, on asphaltenes": a factor on the oil liquid's viscosity, `ln μ` + b(T) × (asphaltenes wt% − reference), read from the node's tags at the interval's start, transport only; b 0.135 per wt% at 15 °C and 0.179 at 0 °C from the fit above; its fall with temperature needs a source with hot data before the package is briefed. This revises the owner's rule of 2026-11-16 that tags "retain their physical properties", for viscosity only. Density: "forget about density": no density on contents, in no form; limit E11's density gap stays.

**Open: the temperature law of the viscosity factor** (found by search on 2026-11-17, none read yet). Reconstituted heavy oils (asphaltenes added back to the deasphalted oil) at several temperatures: Luo and Gu 2007, Fuel 86, 1069 (Lloydminster, 0 to 16 wt%; paywalled); an Iranian heavy crude study in Oil & Gas Science and Technology (open access, https://ogst.ifpenergiesnouvelles.fr/10.2516/ogst/2012066: the effect is larger at 25 °C than at higher temperatures); a compositional viscosity study at NTNU on 174 oils (open, https://ntnuopen.ntnu.no/ntnu-xmlui/bitstream/11250/2478985/1/Compositional+Viscosity-20160919.pdf); Pal and Vargas 2014 and Pal 2015 (Can. J. Chem. Eng., doi 10.1002/cjce.21896 and 10.1002/cjce.22155: Krieger–Dougherty refits of 14 and 21 data sets over temperature; paywalled). The package is briefed after one of them gives the factor at two temperatures above 40 °C.

Tried on 2026-11-17 (owner: "Yes, read them"): the OGST site refuses automated reads (HTTP 403, also in the browser pane), and the NTNU file is gone from its redirect; no number was read. Search results give only the ranges: the OGST study covers 0 to 12.2 vol% asphaltenes at 25 to 85 °C; Luo and Gu 2007 (doi 10.1016/j.fuel.2006.10.017) eleven reconstituted Lloydminster samples at six temperatures. For the owner to fetch, in order of need: (1) the OGST paper, open access in a normal browser; (2) Luo and Gu 2007. Until one is read the law is not briefed; the only temperature information in hand is the ECCC trend from 0 to 15 °C (the slope falls by a quarter over 15 K).

**The law, from a paper read** (2026-11-17; the owner fetched both papers; `tmp/laws-audit/luo-mooney.mjs`). Luo and Gu, Fuel 86 (2007) 1069: a Lloydminster heavy oil (14.5 wt% n-pentane asphaltenes, 988 kg/m³), its asphaltenes added back to its own deasphalted oil in eleven steps from 0 to 13.5 vol%, viscosity at 20 to 60 °C. Their Table 3 fits Mooney's equation at each temperature, `ln(μ / μ_maltenes) = [μ] φ / (1 − φ / φ_max)`:

| °C | 20 | 23.9 | 30 | 40 | 50 | 60 |
|---|---|---|---|---|---|---|
| `[μ]` | 17.52 | 16.95 | 15.84 | 15.13 | 13.61 | 12.51 |
| `φ_max` | 0.598 | 0.609 | 0.613 | 0.723 | 0.734 | 0.729 |

- `φ` is the asphaltenes' dry volume fraction, `w ρ_oil / ρ_asphaltenes`, with 1 175 kg/m³ for the asphaltenes (their equation 1).
- Temperature: `[μ](T) = 2.5 + 15.01 exp(−(T − 293.15 K) / 100.4 K)`, fitted here to the six values (within 2 %). It falls towards 2.5, Einstein's value for bare spheres, so the factor never goes below a suspension's: 9.98 at 90 °C, 8.05 at 120 °C, 6.61 at 150 °C, 3.06 at 350 °C. Above 60 °C it is an extrapolation of this form; the paper cites Storm and Sheu's solvation constant of 2.4 to 2.9 at 93 °C for a vacuum residue (`[μ]` 6 to 7.3 for spheres), the same size.
- `φ_max` = 0.668, the mean of the six. Against the paper's stated points (5.08 and 13.50 vol% at 20 °C: 2.6 and 20.8; at 60 °C: 1.9 and 7.8) the law gives 2.62, 19.4, 2.00, 8.40.
- The second paper (Davarpanah and others, Oil Gas Sci. Technol. 70 (2015) 1035, a 19 °API Iranian oil) has one figure only (2c: 25, 45, 60 °C, 0 to 21.5 wt%): the same size of effect, no constants.

In the game the cuts' viscosities already hold a typical crude's asphaltenes, so the factor is relative: `μ = μ_cuts × exp(L(φ, T) − L(φ_ref, T))`, `L` the right side above, `φ` from the oil liquid's `asphaltenes + asphaltene_cores`.

Check on the ECCC crudes (52 points at 0 and 15 °C): the rms of ln(measured / model) is 1.21 without the factor; with it 0.85 on a reference of 2 wt% (mean 0.00) and 0.91 on 4 wt% (mean +0.32; without the factor the mean is +0.44). The dilbits at 15 °C, measured over model, before and after on 4 wt%: Cold Lake winter 11.9 to 2.4, Husky 9.5 to 1.8, Western Canadian Select 5.9 to 1.4, Cold Lake summer 5.7 to 0.9, Synthetic Bitumen Blend 2.6 to 0.8, Sockeye Sour (18 wt%) 2.8 to 0.18.

The bundled crudes, factor on a reference of 4 wt% (cut viscosity to corrected, mPa s):

| Crude (asphaltenes) | 15 °C | 60 °C | 120 °C | 150 °C | 350 °C |
|---|---|---|---|---|---|
| Light (0.1 wt%) | 0.59 (4.1 to 2.4) | 0.71 | 0.82 | 0.85 | 0.96 |
| Medium (4) | 1 | 1 | 1 | 1 | 1 |
| Heavy (12) | 4.1 (238 to 969) | 2.5 (25 to 63) | 1.74 (3.7 to 6.5) | 1.55 (2.1 to 3.3) | 1.15 |
| Dilbit (13) | 4.5 (19 to 87) | 2.7 (3.9 to 10) | 1.79 | 1.57 | 1.14 |

What it moves in the other laws: the heavy crude's desalting (F4) from 45, 67, 77, 80 % of the salt removed at 60, 90, 120, 150 °C to about 25, 52, 69, 75 %; surface coking by under 5 % (the rate goes with viscosity to the power 0.33; the medium crude, its calibration, does not move); a cold heavy crude's pressure drop about four times.

**Decided** (owner, 2026-11-17: "4 wt%"): the reference is 4 wt% of asphaltenes. The two candidates were: 4 wt% is the default profile's anchor: a crude with default contents, and the medium crude, move nothing. 2 wt% is where the ECCC set is unbiased: every result with default contents then moves (the medium crude 1.3 times more viscous at 15 °C, 1.1 times at 120 °C).

**The fixed reference fails on residue streams** (found before the brief, 2026-11-17; `tmp/laws-audit/luo-reference.mjs`, `luo-eccc-reference.mjs`, `luo-maltene.mjs`). The default profile puts the asphaltenes on the three heaviest cuts (0.079, 0.198, 0.397 kg/kg), so a liquid that is mostly those cuts holds far more than 4 wt% with default contents: the medium crude's own residue 19.8 wt%. Against a fixed 4 wt% it would read 32 times more viscous at 15 °C, 4 times at 120 °C and 1.5 times at 350 °C than today, with nothing changed in the crude. The statement "default contents move nothing" held for the whole crude only. Three forms were then run on the ECCC crudes (52 points; today rms 1.21, mean +0.44):

| Form | rms | mean | Bundled crudes | Moves |
|---|---|---|---|---|
| A. Relative to the liquid's own default contents | 0.95 | +0.48 | heavy 0.70 at 15 °C (its 12 wt% is under its cut mix's 13.8), dilbit 1.48, light 0.93 | only stocks whose contents differ from the default |
| C. The cuts as maltenes: the factor absolute on every oil liquid, the mixture coefficient G refitted with it (1.096 to 0.675) | 0.84 | +0.02 | at 15 °C light 0.76, medium 1.3, heavy 5.3, dilbit 6.5 (19 to 125 mPa s, measured 226 to 360); at 350 °C 0.75 to 0.97 | every crude viscosity |
| Fixed 4 wt% | 0.91 | +0.32 | as the table above; residues wrong | (not usable) |

- The excess of the measured asphaltenes over the default content is the best single regressor of today's error (r 0.75; measured alone 0.66); the default profile itself predicts the measured asphaltenes with r 0.81.
- In form C the data confirm the paper's size on their own: fitting a multiplier on Mooney's exponent beside G gives 0.85 (1 is Luo and Gu). The dilbits at 15 °C, measured over model: 5.7, 11.9, 9.5, 5.9, 2.6 today; 0.63, 1.6, 1.2, 0.98, 0.57 in form C (Sockeye Sour 2.8 to 0.14).
- Form C on residues (the three heaviest cuts): the medium crude's at 100 °C 1 380 to 7 500 mPa s, at 150 °C 77 to 225, at 350 °C 1.9 to 2.4. Its volume fraction (0.17 and above) is past the paper's range (0 to 0.135); the exponent is capped at a volume fraction of 0.30 in these runs. No residue viscosity was checked against a measurement: needed before a brief.
- Form C also moves surface coking's calibration (the medium crude at 350 °C is 0.78 times as viscous): its two constants are fitted again in the same package.

**Decided** (owner, 2026-11-17: "C, maltene cuts"): form C. Before its brief: a check of residue viscosities against measurements.

**Residue check, as far as the data in hand goes** (`tmp/laws-audit/luo-residual-fuels.mjs`). The ECCC residual fuels are the nearest measured residue-like liquids; two of them have a boiling curve that represents them (API on the cuts within 11 of the measured one), both at 15 °C: Bunker C IFO-300 (12 wt% asphaltenes, 16 900 mPa s measured): today 4 860 (3.5 times too thin), form C 29 200 (1.7 times too thick); Fuel Oil no. 5 (8 wt%, 1 410 mPa s): today 427 (3.3 times too thin), form C 1 170 (1.2 times too thin). Form C is the better of the two on both. No hot residue viscosity is in hand: above 60 °C and past a volume fraction of 0.135 the law is an extrapolation, bounded by Einstein's value and the cap at 0.30. The paper that would check it: Storm, Barresi and Sheu, Energy & Fuels 9 (1995) 168 (a vacuum residue from 298 to 673 K; cited by Luo and Gu).

**How the content reaches the viscosity** (the design question left). The viscosity is read at one place (`NetworkStreams.slotViscosity`), from a state that does not know its node. Two ways: one vector per island and interval (kg of asphaltenes and cores per kg of each carrier cut, the island's mass-weighted mean at the interval's start, carried in the command as the reactions' plan is; an island without the tags reads the cuts' default shares), or one vector per node, passed through every viscosity call of the step solver. The island vector is exact for one crude and for crudes whose carriers hold the same shares; for two different stocks in one island it reads both on their mean: a medium crude and the dilbit in equal masses 7 % high and 16 % low at 15 °C (3 % and 7 % at 120 °C); a coked stock that lost half its asphaltenes beside its fresh feed up to 1.3 times apart at 350 °C.

**Decided** (owner, 2026-11-17: "you should consider mixing two different crude with different composition", then "the tag should average on mixing with different content"; "I'll fetch it first" on the hot residue paper). Each vessel is read on its own content, and a blend on the mass-weighted mean of what went into it, which is what the tag pass already gives (tags add; the share per kg is their mean). So the content is one vector per vessel: kg of asphaltenes and cores per kg of each carrier cut, taken from the vessel's own tags at the interval's start by the interval solver, and passed with the donor vessel at every viscosity call; the overloads without it go, so the compiler finds every call. A stock without tags reads the cuts' default shares. Worked on the bundled crudes (`tmp/laws-audit/luo-blend.mjs`, form C, mPa s): medium 22.9 and dilbit 125 at 15 °C give a half-and-half blend of 51.4 at 8.5 wt% (60 °C: 4.64, 12.2, 7.39; 120 °C: 1.33, 1.80, 1.54); light 3.09 and heavy 1 260 give 28.9 at 6.05 wt%. Read on an island mean instead, the unmixed tanks would be up to 9 % off at 15 °C and 4 % at 120 °C. The package is briefed after the hot residue paper is read.

**The hot residue check** (2026-11-17; the owner fetched the paper; `tmp/laws-audit/luo-storm.mjs`). Storm, Barresi and Sheu, Energy & Fuels 9 (1995) 168: Ratawi vacuum residue (21 wt% n-heptane asphaltenes) and twelve dilutions of it in its own non-asphaltenic fraction, 25 to 375 °C. The law above was fitted on another oil at 20 to 60 °C and to a volume fraction of 0.135; nothing in it was changed for this comparison.

- Their Table 1, relative viscosity at 93 °C for volume fractions 0.016 to 0.178 (1.1 to 9.9): the law gives 1.17 to 10.7, every point within 11 % (rms of ln 0.057).
- Their Table 2 gives the solvation constant from 25 to 375 °C (3.7 at 25 °C, 2.5 at 93 °C, 1.7 at 150 °C, 1.4 at 200 °C, 1.2 at 250 °C, 1.0 from 300 °C: bare spheres). Relative viscosity anchored on the measured 93 °C value, the paper against the law:

| Volume fraction | 150 °C | 200 °C | 250 °C | 300 °C | 350 °C |
|---|---|---|---|---|---|
| 0.05 | 1.42 / 1.43 | 1.33 / 1.31 | 1.28 / 1.24 | 1.22 / 1.20 | 1.22 / 1.18 |
| 0.10 | 2.06 / 2.18 | 1.79 / 1.80 | 1.64 / 1.60 | 1.50 / 1.50 | 1.50 / 1.43 |
| 0.178 (the residue itself) | 3.85 / 4.98 | 2.89 / 3.36 | 2.42 / 2.65 | 2.05 / 2.29 | 2.05 / 2.10 |

- So the extrapolation holds: within 6 % up to a volume fraction of 0.10, and for the whole residue 1.3 times high at 150 °C, 1.16 at 200 °C and within 12 % from 250 °C. The law stays as fitted.
- The paper also reports what the law does not hold: below 65 °C a residue above a volume fraction of 0.115 gains a yield stress (it sets), and above 350 °C the changes are not reversible (cracking). The game has neither; the cap at a volume fraction of 0.30 bounds the cold end.

**Form C fails on the crudes the cuts represent** (2026-11-17, found by the WP5v thread at its first step and reproduced here; `tmp/laws-audit/luo-subsets.mjs`). Today's G (1.0956) was fitted on the representable ECCC crudes only (rule R5: the API on the cuts within 3 of the measured one; 23 points, 13 crudes). The comparisons above used all the points with that G, so they mixed two sets. Split:

| Form | G | Representable: rms, mean | Others (35 points): rms, mean | All: rms |
|---|---|---|---|---|
| Today | 1.096 | 0.638, +0.02 | 1.47, +0.48 | 1.21 |
| C, G fitted on the representable set (the rule as it stands) | 0.459 | 0.775, +0.03 | 0.99, +0.09 | 0.91 |
| C, G fitted on all points with measured asphaltenes | 0.609 | 0.784, −0.08 | 0.99, −0.03 | 0.91 |
| A, the excess over the liquid's default content, G as today | 1.096 | 0.577, +0.24 | 1.16, +0.44 | 0.97 |
| A, G fitted on the representable set | 1.379 | 0.534, +0.02 | 1.11, +0.24 | 0.93 |

- On the representable crudes form C is worse than today. A free fit of the factor's size there gives 0.25 of the papers' (0.99 on the others, where the cuts' chemistry is wrong and the asphaltenes stand in for it): the cuts' viscosities already hold most of a typical crude's asphaltenes.
- The excess over the default content is the best regressor of today's error in both sets (r 0.61 and 0.80; the absolute exponent 0.22 and 0.70). Form A improves both sets; with G as today a stock with default contents does not move at all.
- The main thread's recommendation of form C rested on the mixed comparison and was wrong on this point. The WP5v thread holds, nothing committed. **Decided** (owner, 2026-11-17: "A, G as today"): form A, `μ = μ_cuts × exp(L(φ, T) − L(φ_default, T))`, `φ_default` from the same liquid with its cuts' default contents; G stays 1.0956; a stock with default contents does not move, and surface coking keeps its constants. This replaces "C, maltene cuts".

## Open items

- **O1.** Closed by F6.
- **O2.** Speciation and ammonium chloride: their constants are recalled, kept by the owner (plan O5). Their inputs are compounds, so the measured crude data does not move them. The ammonia a crude unit sees is the player's neutraliser; no bundled crude makes any.
- **O3.** Closed by F7.
- **O4.** The literature constants of bulk coking are recalled (Wiehe 1993, doi 10.1021/ie00023a001), as the batch README states.
