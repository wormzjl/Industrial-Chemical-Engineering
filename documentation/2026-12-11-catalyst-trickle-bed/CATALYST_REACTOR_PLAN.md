# Designed catalysts and the trickle-bed reactor: design plan

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-11, revision 2 (the fetched papers: decisions T3 and T12, sections 3.2, 3.3, 4 and 11). A design for the owner to judge; no code is written. The research and the law check it rests on: [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md). The goal of the batch: a working hydrotreating and hydrocracking reactor.

## 1. Summary

1. **Two systems.** A catalyst is designed and made in a catalyst shop and is an item of 100 kg that carries its design and its wear. A trickle-bed reactor is designed in the process simulator, sent to the constructor, built, loaded with catalyst by zone, and runs as a unit cut off the fluid islands.
2. **How a design becomes behaviour.** Published kinetics of a reference catalyst give the rate per active site. The design gives the number of sites (surface area, loading up to the monolayer, promoter), the share of the pellet that works (effectiveness factor from particle size, shape, pore size and the reacting molecule's size), and the bed's hydraulics. Deposits change the pores and the sites over time. Review section 4 lists which link is a law and which is a fit.
3. **The reactor's model.** One solve on a worker integrates every zone along its height (kinetics, phase split from the engine's flash, temperature, pressure drop, wetting) and returns a table. Every cycle of 100 ticks the unit applies the table to what its inlet accounts took, by arithmetic, exact in mass, components, tags and energy. A new solve is asked only when the feed, the temperature, the quench or the catalyst's state leaves a band.
4. **Hydrogen is consumed for real.** Sulfur and nitrogen leave as hydrogen sulfide and ammonia; hydrocracking moves mass to lighter cuts and takes the hydrogen their formulas need; saturation is a tag. Mass closes by construction and hydrogen closes by the tags.
5. **Size.** Four stages (science and data, simulator, catalyst item and shop, the world), each a batch that leaves `main` working. Section 12.

## 2. Decisions

### 2.1 For the owner

| # | Question | Options | Recommended |
|---|---|---|---|
| O1 | The largest operating pressure is 10 MPa above ambient (`EquipmentShape.MAX_OPERATING_PRESSURE`, every kind) | (a) Raise it to 20 MPa, with a thermo check of the cuts with hydrogen at 350 to 430 °C and 5 to 20 MPa first. (b) Keep 10 MPa: hydrotreating and mild hydrocracking only; a full-conversion hydrocracker (15 to 19 MPa) cannot be built | **Decided: (a).** Owner, 2026-12-11: "Yes, 20 MPa". Package P0, section 12.1 |
| O2 | "Share in and out whenever possible" | (a) My reading: the zones of one reactor pass their stream to the next with no buffer; the quench mixes inside; the reactor has one account per nozzle. Two reactors in series each keep their accounts, with a line between. (b) Two reactors joined directly also share one account | **Decided: (a).** Owner, 2026-12-12: "Inside one reactor" |
| O3 | Papers | Review section 8 | **Done.** The owner fetched the eleven papers on 2026-12-11; the review and the law check use them |
| O4 | The build | Start stage A after this design is accepted; the stages in the order of section 12 | **Decided.** Owner, 2026-12-12: "start autonomous work" |

### 2.2 Taken (mine, reversible until the named package)

| # | Decision | Reason | Reversible until |
|---|---|---|---|
| T1 | Four ports: FEED, HYDROGEN, QUENCH, EFFLUENT. One quench header; each distributor's control valve is inside the unit | `UnitPorts` has four slots and the drawn reactor has these four nozzles with one riser and valve per quench zone. A real unit has one quench header too | W2 |
| T2 | The reactor is a cut unit, as the desalter and the boiler. No "Check parts" assembly in this batch | It runs when built and loaded. The loop round it (heater, separator, recycle compressor) is the player's piping | W2 |
| T3 | Five new tags: `hindered_sulfur`, `refractory_sulfur` (parts of `sulfur`), `asphaltene_nickel`, `asphaltene_vanadium` (parts of `nickel`, `vanadium`), `hydrogen_taken`. A residue's bound sulfur follows the stream's resins and asphaltenes; whether it needs a sixth tag is settled in K0 (section 11) | A product must remember which part of its sulfur and metals is left: after a first bed only the hard part remains. Without the tags a second reactor would see fresh feed. Three classes of a distillate's sulfur, not two: a two-class lump leaves up to 1.6 times the sulfur of Ma's four groups, three stay within 4 % (review check 2). A residue's sulfur is its own class (review calibration 2). Section 4.2 | K1 |
| T4 | No hydrocarbon type tags (aromatics, naphthenes, olefins) in this batch | Saturation runs on `hydrogen_taken` against a capacity per cut. Type tags come with the reformer and the cracker, which cannot run without them | K1 |
| T5 | Every rate law takes liquid-phase concentrations (dissolved hydrogen, dissolved hydrogen sulfide), never a pressure. Pressure acts only through the solubility. The dissolved amounts come from Korsten and Hoffmann's solubility correlations on the flash's partial pressures | The owner, 2026-12-11: "your model should be based on liquid phase H2 concentration instead of pressure". Every hydrogen pair of the package is zero by rule, so the engine's own dissolved hydrogen is no measured amount; the flash still gives the phase split and the gas's partial pressures. Checked on two measurements (review 8.3): dissolved hydrogen is proportional to pressure to 25 MPa, and the correlation is within 20 % for a gas oil and an atmospheric residue up to 380 °C. Not measured: above 380 °C, and the heaviest residues at reactor temperature | K1; K0 states the unmeasured range as a notice |
| T6 | Catalyst wear runs in process time at `catalyst.yearProcessHours`, default 500 as the walls' | One pace for the plant. A residue catalyst of 11 months then lasts about 460 process hours (115 hours of play), a diesel catalyst of 3 years 1500 process hours. A config value | W3 |
| T7 | The shop delivers a catalyst as oxide or presulfided, the designer's choice. An oxide catalyst, and every regenerated one, is sulfided in the reactor by hydrogen sulfide in the gas | Both are real practice. Presulfided lets a first run start without a sulfiding agent | C1 |
| T8 | A loaded zone holds its catalyst as a bulk solid: a mass, one design and its wear, not items (owner, 2026-12-12). It is loaded from whole items of 100 kg, at most `floor(zone volume × bulk density / 100 kg)`. The model's bed in a zone is the height that mass fills; what it leaves of the set height is inert fill (owner: "Let the reactor size adapt (buffer with inerts)") and, as all inert packing (T14), is not in the model | 1 item = 100 kg (owner). At the reference pellet's bulk density (685 kg/m³) a 0.4 m pilot zone holds one item from 1.16 m of height; a zone that holds none has no bed | W1 |
| T9 | A zone's catalyst has one state (T16). A zone unloads as items that carry that state, exact, with no rounding (withdrawn 2026-12-12: an absolute step erased deposits under 0.0025 kg/kg and changed a thin mouth layer's fill by 40 %). Items loaded into a zone that holds catalyst mix into it by mass | A dumped bed is mixed; the top of a reactor takes the metals first, and a guard zone on top is how a player gets that | W3 |
| T10 | The inlet ports stand at the outlet's pressure set plus the solved pressure drop, moved in steps of 0.2 bar with a hysteresis of half a step | Flow is set upstream and pressure downstream, as in a plant; a fouled bed pushes back on the feed pump and the compressor. A step is a registration revision, as a running column's stage pressures are; the hysteresis keeps a flow at a step's edge from moving the port back and forth | W2 |
| T12 | The sulfur law's constants are fitted on measured points with gas and liquid at equilibrium: Ma's batch constants for the classes, Alvarez and Ancheyta's residue points for the bound class. Korsten and Hoffmann's printed constants are not used; their measured points are the check | Their constants belong to a model with a slow gas-liquid transfer of hydrogen sulfide, which a bed slice of the mod does not have (review 5.1). With Ma's constants their ten pilot points are predicted within a factor 1.25 on its ten points and 1.30 on all sixteen | Done (K0, 2026-12-12) |
| T13 | The sulfur law is built in dissolved-concentration terms: `C_H2^0.45 / (1 + K C_H2S (C_H2 of Ma / C_H2)^0.2)²`. The order on the dissolved hydrogen is Korsten and Hoffmann's; the hydrogen sulfide term acts on its concentration times the hydrogen ratio to the power 0.2 | Pressure acts through dissolved hydrogen alone (the owner, 2026-12-11: "Yes, switch now"). The two powers were K0, 2026-12-12's fit on the pilot's pressure row and gas-rate points (first form: 0.25 and 1): the pressure row 626, 428, 334, 319 against 650, 480, 300, 275 mg/kg at 5 to 30 MPa; the gas rate's effect 1.8 and 1.6 against a measured 2.1 and 3.5 (1.3 and 1.2 with the first form); sixteen points within a factor 1.30. Held out: the space-velocity points within 1.08, the temperature row 1.55 low in level with its energy at 61 against 62 kJ/mol. Ma's rows with hydrogen sulfide added: 0.63 against 0.65, 0.51, 0.52 (neither power acts at his hydrogen) | Fitted inside the band; K1 builds it |
| T11 | Pilot sizes: the reactor's diameters start at 0.4 m (0.4, 0.6, 0.8, then 1 to 5 m by 0.5) | "Pilot to mass production" (owner). Check 6 of the review shows what a short bed costs | W1 |
| T14 | Inert packing is part of the vessel: one layer above the first zone and one under the last. It is not a zone (no number, no catalyst, no rise, no activity), not in the model (no bed height, no pressure drop, no reaction, no volume in a space velocity or an average temperature) and not an item (never made, loaded, unloaded or dropped). The screens draw it | The owner, 2026-12-12: "inert packing do not count"; "Reactor top and bottom will include these zones" | Decided |
| T15 | Where the inert layers are in the vessel (mine, 2026-12-12): the top layer, 0.15 m, lies in the top zone under the distributor tray; the bottom layer fills the bottom head round the outlet collector. Neither adds tangent length, and `held()` gives the zones' volumes only | Read: a hold-down layer of about 0.15 m of ceramic balls over the first bed; graded support layers of at least 0.1 m each under the last, filling the head (vendor loading notes and patents, 2026-12-12 search). The reactor's present top zone and hemispherical bottom head already hold that room | W1 |
| T16 | A bed section is one bulk in the simulation (owner, 2026-12-12: "keep a bed section as bulk when doing simulation, don't make it too complex"): a zone's catalyst has one design, one mass and one state; no slices of wear inside a zone. Wherever this plan says "slice", read "zone". The rates are still integrated from the zone's top to its bottom (a first-order reaction at 98 % conversion in plug flow gives 80 % in one mixed stage) | Effect, the law check at one state for the bed against 20 slices (2026-12-12): the metals' constants refit (free vanadium 3.43e-2 to 7.56e-2, nickel's ratio 0.065 to 0.034) and still meet the plant's 4800 h and the pilot (nickel 9, vanadium 7 points off; limit 15); life against the standard catalyst: 13 nm pores 2.29 to 2.46 (practice about 2), macropores 1.36 to 1.46 (model 1.3), half the diameter 1.64 to 1.85 (measured 1.7); designs A to D end at 1660, 2740, 4240, 1080 h (1660, 2860, 4140, 1280) | K3, W3 Corrected 2026-12-12 after K3 measured the straight-line reading 11.7 K low at a quarter of an adiabatic diesel zone (the rise is front-loaded: 34 of 56 K in the first quarter): a thermowell reads the march's own temperature at its depth, scaled inside its half of the zone so the half's ends meet the flashes; the zone's mean temperature and the coke's dissolved hydrogen are accumulated along the march, not read from three points. No scalar is added. |
| T17 | A reactor holds little memory (owner, 2026-12-12: "try minimize the reactor ram footprint, there will be a lot of reactors in a single world"; designed for about 1,000 loaded reactors). Three places, and nothing moves between them: shared by the world, one instance by reference (records, kinetics constants, property data); one workspace an engine thread, reused (the march's arrays, the flash workspace, integrator scratch; no per-instance thread-local); per reactor only its facts, one catalyst state a zone, a few scalars a zone (three temperatures, pressure drop, the rates the life step and the screens read) and its one outlet stream. No composition vector, profile or grid kept inside the bed. Counted by K3 from the code (2026-12-12, 52 components, 38 tags): 49 kB a four-zone reactor today, most of it one small object per class and cut in the cached table; held as one array a zone over a shared layout it is about 7 kB with no result moved, which is the aim (my first aim of 4 kB needed single-precision columns or one hydrogen figure per record, each a moved result for 3 MB over 1,000 reactors: not taken). The outlet stream is 17 kB dense, about 4 kB with its tags held on the 12 cuts alone. A test pins the count. The drawing: every reactor of one shape shares one geometry; the pilot frame keeps its facets low (members as boxes, detail as relief). |

## 3. The catalyst

### 3.1 The design (a value, saved on the item)

The composition is written out in [CATALYST_COMPOSITION_PLAN.md](CATALYST_COMPOSITION_PLAN.md): what each ingredient is, where it enters the rate law, the shop's limits, the reference recipes and the records. Where the two differ, that document holds.

| Field | Range | Note |
|---|---|---|
| Form | sphere, cylinder, trilobe, quadrilobe, ring | Later forms (microsphere, tablet, gauze, monolith) are enum constants added with their units |
| Size, length ratio | 0.8 to 6 mm, 1 to 5 | |
| Support | gamma alumina, silica-alumina, zeolite Y in alumina, titania, silica, alpha alumina, none | A datapack record per support: skeleton density, acid site density, largest surface area, largest temperature, monolayer capacity |
| Pore volume | 0.2 to 1.2 cm³/g | |
| Mean pore diameter | 3 to 50 nm | Surface area follows: `4000 V / d` |
| Macropore share | 0 to 0.5 | A second path for large molecules; costs strength |
| Active phases | a list of phase and wt% as oxide | A datapack record per phase (molybdenum, tungsten, cobalt, nickel, platinum, palladium now): oxide molar mass and density, the functions it gives, its role (base or promoter) |
| Additives | phosphorus, boron, fluorine, wt% | Dispersion and acidity |
| Preparation | standard, chelated | Chelated gives the type II sulfide phase: 1.5 times the direct route and 3 times the hydrogenation route per site, and 1.6 layers of base metal dispersed in place of one (read; composition plan 3.6). A burn returns it to standard; the shop's regeneration can restore it (rejuvenation, over 90 % of fresh, read) |
| Zeolite block | share, silicon to aluminium ratio | Only with a zeolite support |
| State at delivery | oxide, presulfided | T7 |
| Name | text | |

The review's coverage check (section 7) shows this descriptor, with optional blocks added later, describes every solid catalyst of the refinery and bulk chemicals lists. A later unit adds phase and support records and its own reaction records; the schema does not change.

### 3.2 The pellet (derived, pure: `science/catalyst`)

- Texture: surface area, porosity, pellet and bulk density, bed void by form.
- Crush strength `σ0 exp(−b ε)` (fit): it sets the largest bed height above a zone and falls with pore volume and macropores.
- Sites per function. Dispersed base metal is the loading up to the monolayer (4.2 atoms per nm², read), falling above it (fit). The promoter ratio multiplies it with a maximum at 0.3 (fit). Each metal pair gives the four functions in its own proportions (fit): direct desulfurisation, hydrogenation (hindered sulfur, nitrogen, saturation), demetallation, and acid cracking from the support's acid sites.
- Effectiveness per reaction and reacting lump: `η = tanh φ / φ`, `φ = L sqrt(k / De)`, `De = D ε F(λ) / τ`, `F = (1 − λ)^3.5`, `τ` 1.4 (read: Chantong and Massoth 1983), with `D` from the oil's viscosity and the molecule's size, `λ` the molecule over the pore diameter, macropores a parallel path. Sizes: a cut's own molar mass for its free sulfur and nitrogen; 2.6 nm for sulfur bound in resins and asphaltenes (derived from Newson's effective diffusivity); 1.5 nm for free metals and 5 nm for asphaltene clusters (read). The free share of the metals is not settled: 0.26 fits the one measured life, one source reads 0.67 (section 11).

### 3.3 The state (wear, of a zone and on an unloaded item)

| State | Law | Reverses in a burn |
|---|---|---|
| Coke, kg per kg | Rises to a level per mass of catalyst: 17.5 g per 100 g at 380 °C and 12 MPa on the reference catalyst, times the square root of the surface against 200 m²/g, times a term for a weak hydrogenation function (up to 1.6 with none), times a feed term that saturates in the asphaltenes (0.65 with none, 0.95 at 1.3 wt%), falling as the dissolved hydrogen to the power 0.5 and rising with temperature by 27 kJ/mol (the owner, 2026-12-11: "Higher H2 pressure leads to less coking"; "I'd assume coking is highly relevant to asphaltene"; fitted on eleven measured levels within a factor 1.19: review, calibration 3). Three quarters within the first hours, the rest with a time constant of 60 h (read); covers sites and narrows every pore. The coke's mass leaves the heaviest cuts | Yes |
| Nickel, vanadium, kg per kg | What the oil lost, as sulfides of 3 g/cm³ (0.615 cm³ per g of metal, read: Newson 1975); each class lays its deposit over the shell it reaches; the deposit narrows the pore mouth; a closed mouth ends the pellet. Deposit and coke never exceed the pore volume. No fill factor: the read density and hindrance give capacities that bracket practice (15 to 115 g per 100 g against 10 to 100; review check 3) | No |
| Sintered share | A rate above the phase's limit temperature (service or burn) | No |
| Sulfided share | Rises with hydrogen sulfide in the gas above about 230 °C, taking its sulfur; falls slowly in hot gas without hydrogen sulfide | Set to 0 by a burn |
| Process hours on stream | Counted | No |

Activity of a function = fresh sites × sulfided share × (1 − coke cover) × (1 − sintered) × the effect of the narrowed pores through `η`.

### 3.4 Regeneration

- **In the reactor:** the player passes nitrogen or steam with a little air through the stopped reactor. The burn uses `science/combustion` (the carbon surface steps, as decoking): coke leaves as carbon dioxide and monoxide, the sulfide's sulfur as sulfur dioxide, heat to the gas. A burn hotter than the limit sinters. Afterwards the catalyst is oxide and must be sulfided again.
- **In the shop:** an unloaded item is burnt at the shop's fixed, safe conditions.
- What a burn cannot return (metals, sintering) stays on the item, so each cycle starts lower. A catalyst with a closed pore mouth is spent.

### 3.5 The item and the shop

- Item `icheme:catalyst`, 1 item = 100 kg, stack 64. Two data components: the design and the state (1.21.1's form of NBT). The tooltip shows the name, the form and size, the texture, the metals and the state.
- Block `catalyst_shop` with a screen (section 9.1). It designs, tests on standard feeds, makes items at no cost (no survival element at this stage, owner), and regenerates. Designs are saved in the block and can be copied from an item.

## 4. The reactions

### 4.1 Records

A new law type `catalytic` on `reactions` records and a new site `CATALYST_BED`. A record names: the function it runs on, what it uses and makes, hydrogen per unit converted, heat per mole of hydrogen, the reference rate with its activation energy, hydrogen order and inhibition terms, the reacting molecule's size rule, and the reference catalyst the constants were measured on.

| Record | Uses, makes | Rate | Hydrogen, heat |
|---|---|---|---|
| `desulfurisation_easy`, `desulfurisation_hindered`, `desulfurisation_refractory`, `desulfurisation_bound` | `sulfur` (and its three part tags) to hydrogen sulfide | First order in the class, with the hydrogen terms of T13, `K` 48 100 cm³/mol at 370 °C on one hydrogen sulfide per sulfur. Constants at 360 °C on the reference catalyst: 1.94, 0.336, 0.115 (Ma 1994) and 0.0330 (fitted on Alvarez and Ancheyta), in (cm³/(g s))(cm³/mol)^0.45; 95 kJ/mol for all (a stated fit between the read values). Each class runs by two routes: the direct route's share is 0.85, 0.55, 0.30 and 0.5 (read on nickel for the first and third; fits for the others). The bound class is the sulfur the resins and asphaltenes hold: 0.2 kg per kg of them, at most the cut's sulfur (a stated fit); it diffuses as a resin | By the route an atom leaves on: 2 on the direct route, 5 on the hydrogenation route (stoichiometry of a dibenzothiophene); 3 for the easy class (a stated fit). One of them is the hydrogen sulfide's; the rest goes into `hydrogen_taken`. 3.0 to 3.4 per atom on a diesel. 60.4 kJ per mole of hydrogen |
| `denitrogenation`, `denitrogenation_bound` | `nitrogen` to ammonia | First order on the hydrogenation function and in the dissolved hydrogen (against Ma's reference concentration, as the sulfur law's), 105 kJ/mol (read), no inhibition term (stated fits). Two classes, as the sulfur has. Free nitrogen, the cut's own molecule: 1.56e-3 cm³/(g s) at 360 °C on the reference catalyst, set on a light cycle oil's nitrogen against its sulfur (Yao 2012). Nitrogen bound in resins and asphaltenes, up to 0.02 kg per kg of them and at most the cut's nitrogen (a stated fit), carriers of 2.6 nm: 6.92e-5, fitted on Alvarez and Ancheyta's twelve nitrogen points within a factor 1.07 | 6 per nitrogen atom; 64.9 kJ |
| `demetallation_*` (nickel, vanadium; free and asphaltene) | The free parts of the metal tags to the catalyst's deposit | First order on the free metals (carriers of 1.5 nm): vanadium 3.43e-2 at 380 °C (fitted on the one measured life), nickel at 0.06 of it (fitted on the pilot's nickel points); 125.5 kJ/mol (read). The asphaltenes hold `E a / (E a + r)` of a feed's metals, `E` 1.26 (fitted on the pilot's vanadium points; `a`, `r` the asphaltenes and resins) | Negligible |
| `asphaltene_conversion` | `asphaltenes` to `resins`, and the asphaltene parts of the metal tags to the catalyst's deposit where the asphaltene converts | First order, carriers of 5 nm: 2.98e-3 at 380 °C, 160 kJ/mol (fitted on the pilot's twelve asphaltene points, 6.9 points off) | Small |
| `saturation` | `hydrogen_given` down, then `hydrogen_taken` up to the cut's capacity times an equilibrium share | Capacity: half a mole of hydrogen per mole of aromatic carbon; the aromatic share of a cut's carbon is 0.4 × (2.2 − H/C) of its formula (a fit). Equilibrium share `y / (1 − y) = K f²`, `f` the hydrogen's fugacity from its dissolved concentration; a half at 390 °C and 4 MPa (a fit). First order to the equilibrium on the hydrogenation function and in the dissolved hydrogen, 50.5 kJ/mol; the reference catalyst goes 13 % of the way to the equilibrium share at 345 °C, 5 MPa and 1.67 h⁻¹ (a fit): 12 % of a diesel's aromatic carbon | 62 kJ per mole |
| `hydrocracking` | A cut to lighter cuts and gas by Stangeland's kernel (read: his eqs. 4 to 8), the product shares integrated over each cut's boiling range | His rate function of the boiling point on the acid function, the absolute rate and its 88 kJ/mol from Mohanty 1991; organic nitrogen and ammonia inhibit. His parameters `A`, `B`, `C` come from the catalyst's design (a fit: section 11) | The hydrogen the products' formulas need; 42 kJ per mole (Mohanty) |

### 4.2 Tags

- `hindered_sulfur`, `refractory_sulfur`, `asphaltene_nickel`, `asphaltene_vanadium`: on the cuts, each a part of its parent tag, of its parent's class (`sulfur` is bound and goes with its cut in every phase; `nickel` and `vanadium` are dissolved and stay in the liquid), with a default profile. They move and mix as their parents do. A crude states them only through the parents' factors.
  - Hindered and refractory together: 0 of a cut's free sulfur at a boiling point of 270 °C, 0.6 from 350 °C (a fit on Ma's 41 % for a diesel), split 26 to 15 (Ma's groups 3 and 4).
  - A residue's bound sulfur: the sulfur in no part tag, up to 0.2 kg per kg of the cut's `resins` plus `asphaltenes` (a stated fit; the constant is fitted on Alvarez and Ancheyta); what is above that is the easy class. `resins` and `asphaltenes` are dissolved tags, so a distilled gas oil holds none and has no bound sulfur, as the review's check 1 needs. A second reactor needs nothing more: a bed cut in two gives the bed in one piece (section 11).
  - Asphaltene metals: `1.26 a / (1.26 a + r)` of a cut's metals (`a`, `r`: its asphaltenes and resins; fitted on the pilot's vanadium points; a third is read on one feed).
  - Bound nitrogen: as the bound sulfur, a capacity and no tag: the nitrogen up to 0.02 kg per kg of the cut's `resins` plus `asphaltenes` (a stated fit; the constant is fitted on Alvarez and Ancheyta) is the bound class, the rest is free. A distilled cut has none.
- `hydrogen_taken`: bound, kg of hydrogen a cut holds above its formula. Each cut's `content` block gains `saturable_hydrogen` (kg per kg, a fit to the cut's formula against its paraffin).

### 4.3 Closure

- **Mass and components.** Every conversion is booked as moles lost and moles made of equal mass (`WorldTopologyLedger.converted`, as the column's sump). Sulfur leaving as hydrogen sulfide takes its 32.065 g per mole from its cut; nitrogen the same; the hydrogen that stays on the oil adds its mass to the cut.
- **Hydrogen.** Gas hydrogen consumed = hydrogen in the hydrogen sulfide and ammonia made + `hydrogen_taken` gained + `hydrogen_given` repaid + the formula difference of cracked products. Exact by construction: the cycle computes the consumption from these terms.
- **Carbon.** With a cut's elements counted as its formula on its mass less its sulfur, nitrogen and `hydrogen_taken`, carbon closes too. The fluid ledger does not count elements; this is the rule the records' stoichiometry is derived by.
- **Hydrogen short.** The cycle scales every conversion by the share of the needed hydrogen that the accounts hold (condition `HYDROGEN_SHORT`).
- **Heat.** The engine's datum holds no heat of formation, so each record states its heat; the cycle books it as the boundary kind `REACTION`, as decoking does.

## 5. The reactor model (`science/reactor`, pure)

### 5.1 The design

Vessel diameter; zones from top to bottom, each with a height and a catalyst design; between two zones a distributor (quench on or off, its valve's capacity); thermowell points by height (up to 12); the sets (the outlet pressure, each quench valve's flow). The inlet temperature and every flow are the streams', not the reactor's.

**The reactor only simulates** (the owner, 2026-12-12: "reactor only do simulation, not solving against a target!"; "it's user's job to setup the reactor and the system only resolves it"). The player sets the vessel, the zones, the catalysts, the valves' flows and the outlet pressure; the model gives what that setup does. No solve looks for a temperature, a flow or a size that meets a product, a temperature or a life.

### 5.2 One solve (`BedSolve`, on a worker)

For each zone in order:

1. The inlet: the zone above's outlet plus the distributor's quench, mixed at constant enthalpy by the engine's flash.
2. The engine's flash at the inlet, the middle and the outlet gives the liquid and gas amounts, densities, viscosity and the gas's partial pressures. A zone with no liquid runs as a gas-phase bed (naphtha service).
3. Hydraulics: pressure drop and liquid saturation (Larachi 1991; the relative-permeability form as its fallback), wetting (Al-Dahhan and Dudukovic 1995), with the pellet's bed void (2026-12-12: every deposit of the wear laws is inside the pellets, so none narrows the bed; a crust or deposits between pellets raising the pressure drop over a run is not modelled, an open item).
4. The march (`StiffMarch`) along the zone on the cuts' amounts, the tags, the gas species and the temperature, with each slice's catalyst state.
5. The zone's row of the table: per reaction and lump the extent `k τ` at the solved state with its activation energy; the cracking matrix; hydrogen and heat per unit converted; the temperature profile; the pressure drop; the deposit rates per slice per unit of feed.

The result (`BedTable`) also carries the limits (below) and the inputs it was solved at.

### 5.3 One cycle (`BedCycle`, arithmetic on the server thread)

1. Take what the three inlet accounts hold, times the effluent's room.
2. Rescale each extent to the cycle's own space velocity and inlet temperature (`k τ` scales with 1 / flow and with its Arrhenius factor); conversions `1 − exp(−k τ)`.
3. Apply the conversions and the cracking matrix; consume the hydrogen (section 4.3); book the heat; credit the effluent account with the moles, tags and energy.
4. Book each slice's deposits; give the wear law its rates.
5. Publish the readings: thermowell temperatures (the table's profile on the cycle's inlet and rise), each zone's rise and weighted average temperature, pressure drop, quench flows, conversions, hydrogen consumed, conditions.

Any conversion between 0 and 1 closes mass, so the table's lag shows only in how far the conversions and the temperatures are from a fresh solve.

### 5.4 Bands (`BedBands`)

A new solve is asked when: a component enters; the composition moves (sum of shares 0.01); the hydrogen partial pressure moves 3 %; the inlet temperature 3 K; the flow 20 %; a quench 5 %; any slice's activity 2 %; a set point changes; a catalyst is loaded. Non-urgent solves are 600 ticks apart; one pends. A steady reactor asks none.

### 5.5 Quench, thermowells, pressure

- **Quench.** Each distributor's valve holds a flow set, and nothing else (the owner, 2026-12-12: the reactor only simulates; it solves for no target). The cycle takes the set flow, bounded by the valve's capacity and by what the QUENCH account holds, and mixes it in. The port's plan asks the sum of the valves' takes. A control handle per valve (`REACTOR_QUENCH`, with an index) lets a controller write the flow set over a data cable: a bed temperature is held by the player's controller on a thermowell, as in a plant, never by the reactor.
- **Flow and pressure at a distributor** (the owner's "regulate the flowrate and pressure"). The valve regulates the flow. The pressure is not a second set: the header stands at one pressure, each distributor injects at its own bed pressure, and each valve takes the difference, more at the lower distributors. The page shows each valve's flow, its pressure drop and its opening; a valve that would need more than the header's pressure passes what the difference allows and reads `QUENCH_SHORT`. A set pressure at each distributor is not offered, because the bed fixes that pressure.
- **Thermowells.** Each point is a built-in sensor channel named by its number, read from the cycle's profile. The reactor also gives its inlet and outlet temperature, each zone's rise, the weighted average bed temperature and the pressure drop as channels. A reading needs a data cable to the reactor's socket, as every control link.
- **Pressure.** The EFFLUENT generator stands at the stored set. FEED and HYDROGEN stand at the set plus the whole bed's pressure drop, QUENCH at the set plus the drop below the first distributor, in steps of 0.2 bar (T10).

### 5.6 Conditions and limits

| Condition | Meaning |
|---|---|
| `HYDROGEN_SHORT` | Conversions scaled to the hydrogen held |
| `EFFLUENT_FULL` | The outlet's room cuts the intake |
| `PRESSURE_DROP_HIGH` | Above the design limit of the weakest zone's crush strength |
| `LOW_WETTING` | Notice: a zone wets under 0.8 of its catalyst |
| `EXCURSION` | A zone's outlet above its catalyst's limit temperature; the catalyst sinters; an alarm |
| `NOT_SULFIDED`, `CATALYST_SPENT`, `NO_CATALYST` | A zone's state; an empty zone passes its stream |
| `TABLE REFUSED` | The last table kept, as the desalter's |

The temperature feedback is in the march, so a hydrocracking zone without enough quench runs away in the solve as it does in a plant.

## 6. The engine side (`runtime/fluid`)

- `ReactorCut` (the `Ports` hook), `ReactorOperation` (cycles every 100 ticks; the table applies 200 ticks after it is asked), `ReactorUnit` and `ReactorFacts` (facts: four accounts, the pressure and quench sets, per zone the catalyst's mass, design and four slices of state; appended inside facts schema 37 as the desalter's), a state record (next cycle, jobs, the bands' reference), scheduler kind `REACTOR_CYCLE`, a worker job in `ProcessSolve*`.
- Registration: `EquipmentShape.fluidDevice` gains the kind; `StructureRegistration` registers the vessel with its four ports; `PhysicalFluidTopology.unitVessel` recognises it.
- Wear at the walls' cadence (100 ticks, process seconds): the cycle's deposit rates integrate into the slices; `Integrity.unitBooked` gets the wall.
- The ledger: conversions as `converted`; the catalyst's deposits, coke and sulfur as the unit's holdings in the world's totals; a removed reactor books its holdings destroyed and drops its catalyst items.
- Nothing runs on the tick. A page is cached data.
- **Cost.** A solve: 3 flashes and one march per zone, on a worker. Target under 10 ms for four zones (to be measured by counters, not time: `bedSolves`, `bedFlashes`, `bedMarchSteps`). A cycle: arithmetic over the compounds and tags, as the desalter's. A steady reactor: no solve.

## 7. Design in the simulator, build, load

1. **Sheet unit** `trickle_bed` becomes modelled (`science/flowsheet/unit/TrickleBedUnit`): ports feed, hydrogen, quench, effluent. It runs `BedSolve` on the simulator's thread with fresh or aged catalyst.
2. **The door** (section 9.2) edits the zones, catalysts, distributors and thermowells and shows the profiles and the catalyst's life at the setup as it stands. The sheet keeps a catalyst library (designs by value); a design is copied in from a catalyst item or from a catalyst shop in reach.
3. **Sizing rows** (`ReactorSizing`): Must: pressure drop under the crush limit, zone outlet under the catalyst's limit temperature, trickle regime. Should: wetting above 0.8, rise per zone under 30 K (20 K with an acid catalyst), bed over particle diameter above 20, bed length by Mears' criterion, quench valve capacity, outlet hydrogen partial pressure. The rows rate the reactor the player set up; nothing sizes it (the owner, 2026-12-12: "it's user's job to setup the reactor and the system only resolves it"). The sheet's Size all leaves a reactor as it is.
4. **Send to block.** `SentDesign` gains a reactor payload (`ReactorDesign`: zones, the catalyst each expects, distributors, thermowells, operating point).
5. **Constructor.** `TrickleBedReactorDesign` takes stated zone heights (shape fields 21, layout revision 3), the pilot diameters (T11) and draws the stated thermowells.
6. **Loading.** The built reactor's Catalyst page takes catalyst items into a zone while the reactor is stopped, cold and at low pressure; in the zone they are a bulk solid (T8). Unloading, under the same conditions, gives items again, one mixed kind a zone (T9). A zone that holds a catalyst other than the design's still runs, on what it holds; the page says so.

## 8. Formats and numbers

| Format | Change | Number |
|---|---|---|
| Equipment shape fields | Zone heights, thermowell heights, distributor flags | 21 (taken on the batch branch) |
| Fluid facts | `ReactorFacts` section | Inside 37, appended |
| State | Reactor state, jobs | 58 (taken on the batch branch) |
| Network protocol | Reactor views, shop and designer packets | `icheme-43` and on (taken on the batch branch) |
| Sheet file | `catalysts`, the reactor's door | New keys, as `crude` was added |
| Item data components | Catalyst design, catalyst state | New components, no number |
| Datapack | `catalyst_supports`, `catalyst_phases`, the `catalytic` law, four solute records, `saturable_hydrogen` | Records with revisions; in no identity |

The numbers are taken on the batch branch, with no reservation commit on `main` (the owner, 2026-12-12; work plan 1.4): each is the next free one when its package starts, read after `main` is merged into the batch branch. Each facts or shape change adds its corpus image.

## 9. Screens

All through the kit, at 464 by 254, both themes; labels written out in full; option sheets rendered with `GuiPrototypes` for the owner's pick before a screen is built (`gui-creation` skill).

### 9.1 Catalyst shop

- **Door, left:** groups Form (form keys, size, length), Support, Texture (pore volume, pore diameter, macropores), Metals (phase rows with loadings), Additives.
- **Glass, right:** a drawn pellet cross-section and one pore to scale, with the feed's molecules beside it (a sulfur compound, a free metal, an asphaltene cluster), so the player sees what fits. Under it a table: surface area, densities, porosity, crush strength, monolayer cover, sites per function as bars.
- **Pages:** Design; Test (three standard feeds at fixed conditions: fresh conversions, effectiveness, predicted life, what ends it); Make (name, count, oxide or presulfided); Regenerate.

### 9.2 Reactor designer (the simulator's door)

- **Glass, left:** the vessel's elevation to scale: zones coloured by catalyst, distributors, thermowell points; a click selects a zone or a point.
- **Door, right, pages:** Reactor (diameter, zone heights, distributors, thermowells), Catalyst (the library, a zone's choice), Profiles (temperature, sulfur, nitrogen, conversion, hydrogen partial pressure and pressure against height, on the glass beside the elevation), Catalyst life (the product and the pressure drop against process hours with the setup held as it stands; the hour a zone is spent), Equipment (the sizing rows).

### 9.3 The built reactor

Overview: the elevation with the live thermowell readings, each zone's rise and average temperature, pressure drop, each quench valve with its set and flow, each zone's catalyst state as bars. Pages: Overview, Quench (the sets), Catalyst (load, unload, state per slice).

## 10. Compounds

Review section 7. This batch adds dimethyl disulfide (sulfiding) through `tools/compound-import`, a sulfur dioxide account record for the burn, and nothing else: the reactions' species exist. Whether the ChemSep set holds dimethyl disulfide is not checked: its file is not in the repository. If it does not, the presulfided delivery (T7) and a sour feed's own hydrogen sulfide still activate a catalyst, and the compound waits for a source. Ammonium hydrosulfide in the effluent cooler is a follow-up on the existing salt law.

## 11. Laws still to settle before their package (laws verified in planning)

Settled by the fetched papers (review, revision 2): the sulfur classes' absolute constants, the hindrance form and tortuosity, the deposit's density (no fill factor), the first coke's course, the hydrocracking kernel's equations, the trickle-bed forms.

| Law | State after the papers | Settled by |
|---|---|---|
| Hydrogen sulfide and hydrogen above 10 MPa | The form of T13 with the two powers fitted: 0.45 on the dissolved hydrogen, 0.2 on the hydrogen ratio in the hydrogen sulfide term. Pressure row within 16 %, the gas rate's effect 1.8 and 1.6 (measured 2.1 and 3.5), sixteen points within 1.30, Ma's rows within 0.12, residue within 1.29, the read recipes at 10 mg/kg between 339 and 371 °C. The pairs' hydrogen sulfide constants are as before (cobalt 0.6 of nickel's): they were fitted on Nakamura's kept rates under the first form and were not run again under these powers | K0, 2026-12-12: fitted inside the band |
| Type II factor | Per site 1.5 on the direct route and 3 on hydrogenation (read, Hensen). The layers a chelated preparation keeps above the first (to 1.6, a fit on Rinaldi's 2.5: the model gives 2.4) add sites of the direct route only: the hydrogenation route's sites are on the top slab (read, Topsøe 2007), so its factor stays 3 where the model gave 4.8 | K0, 2026-12-12: inside the limit of 2.5 ± 0.5 |
| Nitrogen on the sulfur reactions | Not in the law. No measured series of sulfur removal against organic nitrogen was read; the class constants hold at a diesel's own nitrogen | K0, 2026-12-12: a stated fit of no term |
| Nitrogen removal | The law check had no constant for it (found by the records package, 2026-12-12). One constant fitted on the residue pilot's twelve points (a factor 1.06) leaves a diesel's nitrogen in: 7 to 13 % removed on the reference catalyst where its sulfur goes to 10 mg/kg. So two classes: free (set on Yao's light cycle oil: ln of nitrogen left 1.18 times that of sulfur left) and bound in resins and asphaltenes (0.02 kg per kg, fitted on the pilot: a factor 1.07). A diesel at 6 MPa and 1.67 per hour then loses 77, 88 and 95 % of its nitrogen at 335, 345 and 355 °C on the reference catalyst, all of it on the chelated nickel catalyst, 53 to 77 % on cobalt. Not tested: the hydrogen order (one pressure in each set), the free class's energy. The free constant's band is one to 3.5 times its value (the cycle oil's sulfur classes are not known: review, revision 6 addendum). Another residue on another catalyst (Zhao 2020) removes nitrogen at 0.76 of its sulfur's ln where the model gives 0.41 on the pilot's feed (measured there: 0.38) | K0 addendum, 2026-12-12: fitted; the distillate anchor is one paper |
| Route shares; the promoter by route | Direct shares 0.85 (easy), 0.55 (hindered), 0.30 (refractory), inside the reads of 0.68 to 0.88 and 0.25 to 0.40. The unpromoted sulfide keeps 0.07 of the direct route and 0.68 of the hydrogenation route: the promoter lifts the easy class 6.2 times and the refractory class 2.0 (read: 6 to 10 and about 2) | K0, 2026-12-12: fitted inside the reads |
| The end of a run against measurements | In the law check only, as the measure the plants' lives are stated in (the game's reactor holds nothing: it simulates the setup it is given), a run is held at one product sulfur: the temperature is raised to hold it and the run ends at the limit (420 °C, a fit). Life against the standard catalyst: half the diameter 1.64 (measured 1.7), pores of 13 nm 2.29 (about 2), 15 % macropores 1.36 (1.3). The sulfur's activity is at 0.20 of its start when the metals' is at half (measured 0.38 to 0.6; limit 0.25). **Missed:** the deposit's mean over peak is 0.54 and 0.71 where 0.20 and 0.38 were measured: the deposit goes deeper than measured. A constant high enough for the profile ends the plant's run at 1800 h | K0, 2026-12-12: fitted on the plant's life; the profile and Dautzenberg's point named as misses |
| The kernel by acid support | One record per acid support holds `A`, `B`, `C`; a mixed support interpolates by share. Zeolite Y fits; amorphous and beta sit at the range's ends, 8 and 4 wt% off. Mohanty's plant within 5 wt% per product | K0, 2026-12-12: accepted, no second shape |
| The sulfur classes' energy | One value, 95 kJ/mol; the reads span 62 to 104. The pilot's apparent energy, held out: 61 against 62 kJ/mol | K0, 2026-12-12: a stated fit |
| Hindered and refractory share above 350 °C | 0.6, a fit; with it Korsten and Hoffmann's pilot is met within 1.25 on its ten points and 1.30 on all sixteen | K0, 2026-12-12: a stated fit |
| Bound sulfur | The capacity form: the resins and asphaltenes hold 0.2 kg of sulfur per kg (a stated fit: the points do not tell values from 0.15 up apart), constant 0.0330 at 360 °C; twelve points within 1.29. Their plant case, wetted whole: 93 % of the sulfur against their simulation's 88 % (pilot 73 against a measured 76 %). Chen 2022's two beds were not run | K0, 2026-12-12: fitted inside the band |
| The metals' carriers and the end of a run | Four classes: free vanadium and nickel (1.5 nm), asphaltene vanadium and nickel (5 nm). An asphaltene metal leaves only as its asphaltene converts and is laid down there. Fits: the enrichment 1.26 and nickel's factor 0.06 on the pilot's points (vanadium 6, nickel 9 points of removal off; limit 15), free vanadium's constant on the plant's life (4800 h against 4500 to 5000 h). Nickel's factor is under the cited 0.2 to 0.33, and on the standard catalyst the start removes 21 % of the nickel and 58 % of the vanadium where Tamm measured 42 % and 58 % in one test on another residue: **nickel leaves too slowly on a feed with few asphaltenes** (a named miss; the factor rests on one pilot whose catalysts are not printed). Newson's model case of 60 % of the metals at the start: 48 %. Chen 2022's uptake was not run | K0, 2026-12-12: fitted inside the band |
| Macropores | No law for the mesopores along a macropore: with the run at one product sulfur 15 % macropores give 1.36 times the life (Newson's model 1.3) | K0, 2026-12-12: inside the limit without one |
| Pore size against life | 13 nm against 8 nm: 2.29 times the life (practice about 2, Newson's model 2.2) | K0, 2026-12-12: inside the limit |
| The bound sulfur's memory | The capacity form needs no sixth tag: a second reactor takes the sulfur that is in no part tag as bound up to the capacity. A bed cut in two gives the bed in one piece (a factor 1.00 on twelve cases; the share rule 1.05) | K0, 2026-12-12: the capacity form |
| The kernel's parameters from the design | The map is by acid support (the row above). The feed's paraffins are not in it: no type tags in this batch (T4). The rate: Mohanty's constant with 88 kJ/mol; organic nitrogen slows the acid function by `1 / (1 + 0.6 N)`, `N` in mg/kg (0.77, 0.45, 0.17, 0.09 against the read 0.63, 0.46, 0.22, 0.09 at 0.5 to 16 mg/kg, Kobayashi 2007); ammonia's nitrogen counts a tenth (read there) | K0, 2026-12-12: read and a fit inside the band |
| Saturation capacity and equilibrium | As the reaction's row in section 4. A diesel takes 27 (cobalt), 35 (reference) and 72 Nm³/m³ (a chelated nickel catalyst; 0.74 wt%, a rise of 65 K at 400 Nm³/m³ of gas); recalled range 35 to 120, which cobalt's 27 is under. The read anchor, a plant bed 14 K hotter near its exit than near its entrance (catalyst, pressure and gas rate not printed): sulfur and nitrogen alone give 13 to 17 K; with saturation a cobalt catalyst gives 18 to 24 K. **Missed:** the 20 % limit, by 29 % at the top gas rate. The equilibrium rests on a recalled trend: Stanislaus and Cooper 1994 on the page would replace it | K0, 2026-12-12: a stated fit |
| Coke level against the catalyst | Fitted on eleven measured levels (review, calibration 3). Per surface in proportion fits worst (a factor 1.40); the levels do not tell a power of 0 from 0.5; the hydrogenation term rests on one pair of catalysts that also differ in surface. A support alone: 1.8 to 2.5 times measured in a batch, 1.41 in the model | K0: the power of the surface and the hydrogenation term fitted with one more pair of catalysts at one condition |
| Coke level against hydrogen | The power 0.5 is read: 0.44 (Gualda 1996, 2 to 15 MPa) and 0.52 to 0.65 (Richardson 1996, 6.9 to 15.2 MPa), both on total pressure and both steepening with pressure. Nothing is measured above 15.2 MPa: at 20 MPa the power law gives 0.77 of the level at 12 MPa and Richardson's fitted curve 0.40 (review, check 3d). Tamm's end of run 10 % earlier at higher pressure is not in the model | K0: a level measured at 18 to 20 MPa, if one is published |
| Coke against the asphaltenes | Saturating (review, calibration 3): presence counts (no asphaltenes: 0.28 of a residue's coke at 1 h, 0.53 to 0.76 at 12 to 24 h), amount does not from 1.3 wt% up. The floor 0.65 and the half point 0.2 wt% are fits; nothing is measured between none and 1.3 wt% | K0: the half point from a deasphalted oil or a blend, if one is published |
| Coke against the asphaltenes' solubility | Read (Matsushita 2004, Fuel 83, 1669): coke follows the ratio of the hydrogen-to-carbon ratios of the product's asphaltenes and maltenes, at one feed; the same seven points are fitted as well by temperature. Not in the law: the temperature term carries it | K0: a term by position in a train only if a measurement separates it from temperature |
| Coke's cover by function | One cover for every function stays. Gualda's Table 5 (hydrogenation at 0.31 to 0.07 of its rate once the first coke is on, desulfurisation at 0.65 to 0.79) does not carry to a lined-out unit: the pilot is met within 1.25 with the hydrogenation function whole, 2.05 at 0.3 of it, 2.72 at 0.07 | K0, 2026-12-12: not taken |
| Coke against acid sites | No term. The level on a vacuum gas oil at 390 °C and 15 MPa is 9.8 wt% of carbon against the read 10 wt% on a used distillate hydrocracking catalyst (US 6,106,695). The two reads on fluorine disagree | K0, 2026-12-12: no term |
| Coke and sediment in the liquid | Not in this batch (the owner, 2026-12-12: "Later batch"). Read: a thermal model in which coke forms when the asphaltene cores pass their solubility in the oil (Wiehe 1993); particles in the liquid at 6.9 MPa and 430 °C while the catalyst's coke stayed on its curve (Richardson 1996) | A later batch: bed plugging by sediment at high conversion |
| Thermo above 2 MPa with hydrogen | 1080 flashes of diesel, vacuum gas oil and residue with hydrogen converge up to 20 MPa; the steps across 2 MPa stay within 0.88 % (`G3F12HydroprocessingRegionTest`) | P0, 2026-12-12: held. The naphtha cuts and the records' span follow in P0b (work plan 5.1) |

## 12. Work packages

**The packages are written out in [CATALYST_WORK_PLAN.md](CATALYST_WORK_PLAN.md)** (2026-12-12): files, classes and methods, the logic with its numbers, what is ruled out, pitfalls, tests and what done is, with the batches' order and what each needs. Where this table and that document differ, that document holds (it splits stage A and stage D in two batches each, takes one protocol number per batch, and books the catalyst's deposits out of the fluid totals at each cycle).

Each stage is its own batch branch and merges on the owner's word. The main thread writes one full brief per package (files, methods, numbers, pitfalls, test commands, done) when its stage starts; implementation goes to Opus threads (high effort for K3 and W2, medium for the rest). Lanes that can run side by side: science (K1 to K3), item and shop (C1, C2), equipment shape (W1).

| Stage | Package | Content | Proof |
|---|---|---|---|
| A: science and data | K0 | The reference run: `tools/catalyst-law` extended to every law of section 11, its fits settled, a fixture written | The review's six checks with the anchors met |
| | K1 | The `catalytic` law type and site, the reaction records, the new tags, `saturable_hydrogen`, support and phase records, dimethyl disulfide | `ReactionTest`, `MaterialCatalogTest`, tag tests |
| | K2 | `science/catalyst`: design, pellet, activity, deposits, regeneration | Against the fixture, 1e-9 |
| | K3 | `science/reactor`: hydraulics, solve, table, cycle, bands | Conservation over a thousand drifting cycles (as `ColumnCycleTest`); the checks through the engine's thermo |
| B: simulator | S1 | Sheet unit, sizing rows, sheet file keys, `SentDesign` payload | Sheet tests, `SizingCoverageTest`, `FlowsheetPaletteCoverageTest` |
| | S2 | The reactor designer: option sheets, then the screen | Column builder gates, renders |
| C: item and shop | C1 | The item, its components, the shop block, menu and server actions | Codec round trips, a GameTest |
| | C2 | The shop screen: option sheets, then the screen | Gates, renders |
| D: the world | P0 | The thermo check, then the pressure limit to 20 MPa with the boiler's own top (O1 decided; section 12.1; may run first, it waits for nothing) | A qualification test; the boiler tests unchanged |
| | W1 | Shape fields 21, zones and pilot sizes in `TrickleBedReactorDesign`, layouts, drawings | `EquipmentLayoutGoldenTest`, a corpus image |
| | W2 | `ReactorCut`, `ReactorOperation`, `ReactorUnit`, `ReactorFacts`, registration, the ledger | `ReactorOperationTest`, `ReactorCutTest`, world closure, a recycle loop of a thousand cycles that neither grows nor drains, a GameTest |
| | W3 | Loading and unloading, wear at the cadence, the burn and the sulfiding | Facts tests, a burn's mass closure |
| | W4 | Quench handles, thermowell channels, alarms, the device pages | `ControlSystemTest`, gates, renders |
| E | | Tutorial, translation, code guide, merge preparation | On the owner's word |

### 12.1 Package P0: the pressure limit (owner's decision O1, 2026-12-11)

P0 does not wait for the papers or for the other stages. Read in the code at `5f66f880e`:

| What | Where | Change |
|---|---|---|
| The two limits, both ambient + 1e7 Pa | `EquipmentShape.MAX_OPERATING_PRESSURE` (line 167), `FluidDeviceSpec.MAX_RELIEF` (line 174) | Both to ambient + 2e7 Pa |
| A boiler drum's set, whose top is the shared limit | `FluidNetwork` (line 968), `FluidDeviceSpec` (line 75), `SteamDrum` (line 275) | The drum keeps its own top of ambient + 1e7 Pa as a constant of `BoilerLaws`: the steam table ends at `BoilerTable.TOP_PRESSURE` = 133 bar, which was chosen above the old limit, so a drum set of 200 bar would leave its table. No boiler behaviour changes |
| A desalter's operating pressure and a controller's pressure plan | `EquipmentShape` (line 838), `DesalterSizing`, `EquipmentConstructorBlockEntity`, `EquipmentShellBlockEntity`, `DesalterCut.plannedPressure`, the constructor screen's entry | Follow the limit: a wider accepted range, nothing saved changes meaning |
| A column's steam pressure check | `ColumnDoor` (line 198) | Follows the limit |
| A safety valve's set range | `FluidDeviceSpec.reliefTakes`, `FluidNetwork` (line 1066) | Follows the limit: a reactor loop needs valves set near 200 bar |

No test names either constant; a test that pins the number 1e7 or "101 bar" shows at the selection run.

Order inside P0:

1. **The thermo check first.** One qualification test: the medium and heavy crudes' diesel, vacuum gas oil and residue cuts with hydrogen (300 to 1500 Nm³/m³) and 1 mol% hydrogen sulfide, TP and PH flashes at 300, 350, 400 and 430 °C and 2, 5, 10, 15 and 20 MPa. It asserts that every flash returns, that the phase amounts and the liquid's density and enthalpy are continuous across 2 MPa (the cuts' data range ends there; a notice, never a hold), and it records the hydrogen in the liquid against Korsten and Hoffmann's solubility as a printed comparison (the pairs are zero by rule; the rate laws do not read it, T5).
2. **Then the limits**, with the boiler's own top.
3. If a flash fails or a property jumps, P0 stops there and the finding goes to the owner with the numbers before any limit moves.

## 13. Risks

- **A recycle loop through buffered accounts.** The reactor's effluent returns as its own hydrogen after the separator and the compressor, with two cycles of lag. The loop must neither grow nor drain: a test of W2.
- **Port pressure steps.** Each 0.2 bar step recompiles the port islands. A flow ramp crosses several steps; if that costs too much the step widens.
- **A table's lag in a fast transient.** Between solves the cycle rescales by flow and temperature only. A step in feed quality is seen one solve late (10 s and more). Accepted by the owner's "some lag is ok"; the bands keep it bounded.
- **Constants fitted to one catalyst and one feed.** Every open kinetic set is. The structure factors spread the designs round that point; far from it (a noble metal, a zeolite) the numbers are fits.
- **Size.** The four stages together are several times a batch's 1500 lines; they merge stage by stage.
