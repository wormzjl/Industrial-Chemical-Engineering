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
| O2 | "Share in and out whenever possible" | (a) My reading: the zones of one reactor pass their stream to the next with no buffer; the quench mixes inside; the reactor has one account per nozzle. Two reactors in series each keep their accounts, with a line between. (b) Two reactors joined directly also share one account | (a) |
| O3 | Papers | Review section 8 | **Done.** The owner fetched the eleven papers on 2026-12-11; the review and the law check use them |
| O4 | The build | Start stage A after this design is accepted; the stages in the order of section 12 | Owner's word |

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
| T8 | A zone holds whole items: `floor(zone volume × bulk density / 100 kg)`; the rest of its height is inert balls. One catalyst design per zone | 1 item = 100 kg (owner). A 0.4 m pilot zone of 1 m holds one item | W1 |
| T9 | A zone's wear is kept in four slices from top to bottom. Unloaded items carry their slice's wear, rounded to twentieths so equal items stack | The top of a bed takes the metals first; a zone of 577 items cannot keep 577 states | W3 |
| T10 | The inlet ports stand at the outlet's pressure set plus the solved pressure drop, moved in steps of 0.2 bar with a hysteresis of half a step | Flow is set upstream and pressure downstream, as in a plant; a fouled bed pushes back on the feed pump and the compressor. A step is a registration revision, as a running column's stage pressures are; the hysteresis keeps a flow at a step's edge from moving the port back and forth | W2 |
| T12 | The sulfur law's constants are fitted on measured points with gas and liquid at equilibrium: Ma's batch constants for the classes, Alvarez and Ancheyta's residue points for the bound class. Korsten and Hoffmann's printed constants are not used; their measured points are the check | Their constants belong to a model with a slow gas-liquid transfer of hydrogen sulfide, which a bed slice of the mod does not have (review 5.1). With Ma's constants their ten pilot points are predicted within a factor 1.32 | K0 |
| T13 | The sulfur law is built in dissolved-concentration terms: order 0.25 in dissolved hydrogen, and the hydrogen sulfide term on the ratio of dissolved hydrogen sulfide to dissolved hydrogen, `C_H2^0.25 / (1 + K C_H2S (C_H2 of Ma / C_H2))²`, equal to the earlier form at Ma's conditions | With it pressure acts through dissolved hydrogen alone. It gives the pilot's pressure row to 30 MPa within 16 % where the earlier form gained nothing above 10 MPa, and the residue points within a factor 1.24 in place of 1.30; the ten pilot points at 10 MPa are a little worse (1.32 against 1.21). Its cost: the gas rate's effect on the sulfur left is 1.3 and 1.2 where the pilot measures 2.1 and 3.5 and the earlier form gave 2.0 and 1.8, because the hydrogen sulfide term anchored on Ma's 2.5 MPa is about four times weaker at 10 MPa. The two powers (0.25 on the dissolved hydrogen, 1 on its ratio in the hydrogen sulfide term) are K0's joint fit; a bridged form with 0.45 and 0.2 keeps 1.8 and 1.6 of the gas rate's effect and gives the pressure row within 16 % too. Other results move by under 6 % (review, check 1). The order is a fit on four measured points. The owner, 2026-12-11: "Yes, switch now": the law check and this revision's numbers are on it (`LAW_FORM=earlier` runs the earlier form) | Done in the law check; K1 builds it |
| T11 | Pilot sizes: the reactor's diameters start at 0.4 m (0.4, 0.6, 0.8, then 1 to 5 m by 0.5) | "Pilot to mass production" (owner). Check 6 of the review shows what a short bed costs | W1 |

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

### 3.3 The state (wear, per slice of a zone and on an unloaded item)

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
| `desulfurisation_easy`, `desulfurisation_hindered`, `desulfurisation_refractory`, `desulfurisation_bound` | `sulfur` (and its three part tags) to hydrogen sulfide | First order in the class. The hydrogen and hydrogen sulfide terms in the form of T13 (decided 2026-12-11; before it Korsten and Hoffmann's form, `C_H2^0.45 / (1 + K C_H2S)^2`), `K` 48 100 cm³/mol at 370 °C on one hydrogen sulfide per sulfur. Constants at 360 °C on the reference catalyst: 0.333, 0.058, 0.020 (Ma 1994) and 0.0055 (fitted on Alvarez and Ancheyta), in (cm³/(g s))(cm³/mol)^0.25; 95 kJ/mol for all (a fit between the read values). The bound class diffuses as a resin | 3 per sulfur atom for the easy class and 5 for the others (recalled; K0); 60.4 kJ per mole of hydrogen |
| `denitrogenation` | `nitrogen` to ammonia | First order on the hydrogenation function, 105 kJ/mol | 6 per nitrogen atom; 64.9 kJ |
| `demetallation_*` (nickel, vanadium; free and asphaltene) | The metal tags to the catalyst's deposit | First order; vanadium faster; the asphaltene class by its size | Negligible |
| `asphaltene_conversion` | `asphaltenes` to `resins`, and the asphaltene metals to the free class | First order, hindered by size | Small |
| `saturation` | `hydrogen_given` down, then `hydrogen_taken` up to the cut's capacity times an equilibrium share that falls with temperature and rises with pressure | First order to the equilibrium | 62 kJ per mole |
| `hydrocracking` | A cut to lighter cuts and gas by Stangeland's kernel (read: his eqs. 4 to 8), the product shares integrated over each cut's boiling range | His rate function of the boiling point on the acid function, the absolute rate and its 88 kJ/mol from Mohanty 1991; organic nitrogen and ammonia inhibit. His parameters `A`, `B`, `C` come from the catalyst's design (a fit: section 11) | The hydrogen the products' formulas need; 42 kJ per mole (Mohanty) |

### 4.2 Tags

- `hindered_sulfur`, `refractory_sulfur`, `asphaltene_nickel`, `asphaltene_vanadium`: on the cuts, each a part of its parent tag, of its parent's class (`sulfur` is bound and goes with its cut in every phase; `nickel` and `vanadium` are dissolved and stay in the liquid), with a default profile. They move and mix as their parents do. A crude states them only through the parents' factors.
  - Hindered and refractory together: 0 of a cut's free sulfur at a boiling point of 270 °C, 0.6 from 350 °C (a fit on Ma's 41 % for a diesel), split 26 to 15 (Ma's groups 3 and 4).
  - A residue's bound sulfur: `4 × (resins + asphaltenes)` of the cut, at most 1, of the cut's sulfur (a fit on Alvarez and Ancheyta); the three free classes share the rest. `resins` and `asphaltenes` are dissolved tags, so a distilled gas oil holds none and has no bound sulfur, as the review's check 1 needs. How the class is remembered after a first reactor is open (section 11).
  - Asphaltene metals: 0.33 of the metals (read).
- `hydrogen_taken`: bound, kg of hydrogen a cut holds above its formula. Each cut's `content` block gains `saturable_hydrogen` (kg per kg, a fit to the cut's formula against its paraffin).

### 4.3 Closure

- **Mass and components.** Every conversion is booked as moles lost and moles made of equal mass (`WorldTopologyLedger.converted`, as the column's sump). Sulfur leaving as hydrogen sulfide takes its 32.065 g per mole from its cut; nitrogen the same; the hydrogen that stays on the oil adds its mass to the cut.
- **Hydrogen.** Gas hydrogen consumed = hydrogen in the hydrogen sulfide and ammonia made + `hydrogen_taken` gained + `hydrogen_given` repaid + the formula difference of cracked products. Exact by construction: the cycle computes the consumption from these terms.
- **Carbon.** With a cut's elements counted as its formula on its mass less its sulfur, nitrogen and `hydrogen_taken`, carbon closes too. The fluid ledger does not count elements; this is the rule the records' stoichiometry is derived by.
- **Hydrogen short.** The cycle scales every conversion by the share of the needed hydrogen that the accounts hold (condition `HYDROGEN_SHORT`).
- **Heat.** The engine's datum holds no heat of formation, so each record states its heat; the cycle books it as the boundary kind `REACTION`, as decoking does.

## 5. The reactor model (`science/reactor`, pure)

### 5.1 The design

Vessel diameter; zones from top to bottom, each with a height and a catalyst design; between two zones a distributor (quench on or off, its valve's capacity); thermowell points by height (up to 12); the operating point (outlet pressure set, inlet temperature, each quench's set).

### 5.2 One solve (`BedSolve`, on a worker)

For each zone in order:

1. The inlet: the zone above's outlet plus the distributor's quench, mixed at constant enthalpy by the engine's flash.
2. The engine's flash at the inlet, the middle and the outlet gives the liquid and gas amounts, densities, viscosity and the gas's partial pressures. A zone with no liquid runs as a gas-phase bed (naphtha service).
3. Hydraulics: pressure drop and liquid saturation (Larachi 1991; the relative-permeability form as its fallback), wetting (Al-Dahhan and Dudukovic 1995), with the bed void less the deposits in the slice.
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

- **Quench.** Each distributor's valve has a mode: a flow set, or the temperature set of the zone below it. In temperature mode the cycle computes the quench that mixes to the set (an energy balance on the table's prices), bounded by the valve's capacity and by what the QUENCH account holds. The port's plan asks the sum of the valves' takes. A control handle per valve (`REACTOR_QUENCH`, with an index) lets a controller write the sets over a data cable.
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

- `ReactorCut` (the `Ports` hook), `ReactorOperation` (cycles every 100 ticks; the table applies 200 ticks after it is asked), `ReactorUnit` and `ReactorFacts` (facts: four accounts, the pressure and quench sets, per zone the loaded items' count, design and four slices of state; appended inside facts schema 37 as the desalter's), a state record (next cycle, jobs, the bands' reference), scheduler kind `REACTOR_CYCLE`, a worker job in `ProcessSolve*`.
- Registration: `EquipmentShape.fluidDevice` gains the kind; `StructureRegistration` registers the vessel with its four ports; `PhysicalFluidTopology.unitVessel` recognises it.
- Wear at the walls' cadence (100 ticks, process seconds): the cycle's deposit rates integrate into the slices; `Integrity.unitBooked` gets the wall.
- The ledger: conversions as `converted`; the catalyst's deposits, coke and sulfur as the unit's holdings in the world's totals; a removed reactor books its holdings destroyed and drops its catalyst items.
- Nothing runs on the tick. A page is cached data.
- **Cost.** A solve: 3 flashes and one march per zone, on a worker. Target under 10 ms for four zones (to be measured by counters, not time: `bedSolves`, `bedFlashes`, `bedMarchSteps`). A cycle: arithmetic over the compounds and tags, as the desalter's. A steady reactor: no solve.

## 7. Design in the simulator, build, load

1. **Sheet unit** `trickle_bed` becomes modelled (`science/flowsheet/unit/TrickleBedUnit`): ports feed, hydrogen, quench, effluent. It runs `BedSolve` on the simulator's thread with fresh or aged catalyst.
2. **The door** (section 9.2) edits the zones, catalysts, distributors and thermowells and shows the profiles and the run length. The sheet keeps a catalyst library (designs by value); a design is copied in from a catalyst item or from a catalyst shop in reach.
3. **Sizing rows** (`ReactorSizing`): Must: pressure drop under the crush limit, zone outlet under the catalyst's limit temperature, trickle regime. Should: wetting above 0.8, rise per zone under 30 K (20 K with an acid catalyst), bed over particle diameter above 20, bed length by Mears' criterion, quench valve capacity, outlet hydrogen partial pressure. Auto sizes the diameter and the zone heights with the 20 % spare.
4. **Send to block.** `SentDesign` gains a reactor payload (`ReactorDesign`: zones, the catalyst each expects, distributors, thermowells, operating point).
5. **Constructor.** `TrickleBedReactorDesign` takes stated zone heights (shape fields 21, layout revision 3), the pilot diameters (T11) and draws the stated thermowells.
6. **Loading.** The built reactor's Catalyst page takes catalyst items into a zone while the reactor is stopped, cold and at low pressure, and unloads them with their state. A zone that holds a catalyst other than the design's still runs, on what it holds; the page says so.

## 8. Formats and numbers

| Format | Change | Number |
|---|---|---|
| Equipment shape fields | Zone heights, thermowell heights, distributor flags | 21 (to reserve) |
| Fluid facts | `ReactorFacts` section | Inside 37, appended |
| State | Reactor state, jobs | 58 (to reserve) |
| Network protocol | Reactor views, shop and designer packets | `icheme-43` (to reserve) |
| Sheet file | `catalysts`, the reactor's door | New keys, as `crude` was added |
| Item data components | Catalyst design, catalyst state | New components, no number |
| Datapack | `catalyst_supports`, `catalyst_phases`, the `catalytic` law, four solute records, `saturable_hydrogen` | Records with revisions; in no identity |

Numbers are reserved by a documentation-only commit on `main` before the first code commit (`COLLABORATION.md` section 3), on the owner's word. Each facts or shape change adds its corpus image.

## 9. Screens

All through the kit, at 464 by 254, both themes; labels written out in full; option sheets rendered with `GuiPrototypes` for the owner's pick before a screen is built (`gui-creation` skill).

### 9.1 Catalyst shop

- **Door, left:** groups Form (form keys, size, length), Support, Texture (pore volume, pore diameter, macropores), Metals (phase rows with loadings), Additives.
- **Glass, right:** a drawn pellet cross-section and one pore to scale, with the feed's molecules beside it (a sulfur compound, a free metal, an asphaltene cluster), so the player sees what fits. Under it a table: surface area, densities, porosity, crush strength, monolayer cover, sites per function as bars.
- **Pages:** Design; Test (three standard feeds at fixed conditions: fresh conversions, effectiveness, predicted life, what ends it); Make (name, count, oxide or presulfided); Regenerate.

### 9.2 Reactor designer (the simulator's door)

- **Glass, left:** the vessel's elevation to scale: zones coloured by catalyst, distributors, thermowell points; a click selects a zone or a point.
- **Door, right, pages:** Reactor (diameter, zone heights, distributors, thermowells), Catalyst (the library, a zone's choice), Profiles (temperature, sulfur, nitrogen, conversion, hydrogen partial pressure and pressure against height, on the glass beside the elevation), Run length (the temperature needed to hold the target against process hours; the day the temperature limit or the pressure drop ends the run), Equipment (the sizing rows).

### 9.3 The built reactor

Overview: the elevation with the live thermowell readings, each zone's rise and average temperature, pressure drop, each quench valve with its set and flow, each zone's catalyst state as bars. Pages: Overview, Quench (the sets), Catalyst (load, unload, state per slice).

## 10. Compounds

Review section 7. This batch adds dimethyl disulfide (sulfiding) through `tools/compound-import`, a sulfur dioxide account record for the burn, and nothing else: the reactions' species exist. Whether the ChemSep set holds dimethyl disulfide is not checked: its file is not in the repository. If it does not, the presulfided delivery (T7) and a sour feed's own hydrogen sulfide still activate a catalyst, and the compound waits for a source. Ammonium hydrosulfide in the effluent cooler is a follow-up on the existing salt law.

## 11. Laws still to settle before their package (laws verified in planning)

Settled by the fetched papers (review, revision 2): the sulfur classes' absolute constants, the hindrance form and tortuosity, the deposit's density (no fill factor), the first coke's course, the hydrocracking kernel's equations, the trickle-bed forms.

| Law | State after the papers | Settled by |
|---|---|---|
| Hydrogen sulfide and hydrogen above 10 MPa | The earlier form gained nothing from 10 to 20 MPa where the pilot measures 480 to 300 mg/kg. The form of T13 gives 700, 501, 347, 274 against 650, 480, 300, 275 at 5 to 30 MPa. Also tested (review check 1): the 1996 paper's terms do not carry to 370 °C; hydrogen sulfide weaker on the hydrogenation route repairs the row but Ma's rows speak against it | The switch is done (2026-12-11). K0: the pairs' constants fitted together on Ma, Nakamura, Egorova and the pilot |
| Type II factor | Read per site: 1.5 on the direct route, 3 on hydrogenation (Hensen). The cap of 1.6 layers is a fit on Rinaldi's 2.5 (composition plan 3.2, 3.6; check 7g runs read recipes against the plant) | K0: the hydrogenation side above one layer, and the next row |
| Nitrogen on the sulfur reactions | Read (adsorption constants; cobalt loses more than nickel); not in the law. It works against the row above | K0: a term on the hydrogenation function |
| Route shares; the promoter by route | Shares read on nickel: 0.68 to 0.88 and 0.25 to 0.40 (model 0.9, 0.2). The promoter lifts the easy class about 6 to 10 times and the refractory class only about 2 (Egorova); the model's factor is 10 on every class | K0: the shares moved inside the reads; the promoter factor per route |
| The end of a run against measurements | The metals go nearly as deep as measured (0.17 and 0.27 against 0.20 and 0.38). The sulfur activity outlives the metals' twenty-seven times where 23 measured runs end them together; a smaller particle gains 1.4 times where 1.7 was measured (review, check 3) | K0: the life law at one product sulfur with Dautzenberg's end, nickel and vanadium apart; the free share refitted |
| The kernel by acid support | Fitted on three read splits inside the kernel's range: zeolite Y fits, amorphous and beta sit at its ends, 8 and 4 wt% off | K0: accept, or a second shape for the ends |
| The sulfur classes' energy | One value, 95 kJ/mol; the reads span 62 to 104 | K0 |
| Hindered and refractory share above 350 °C | 0.6, a fit; with it Korsten and Hoffmann's pilot is predicted within 1.32 | K0 |
| Bound sulfur | The share rule and one constant, fitted on twelve points within 1.25 | K0: their plant row (88 % against the pilot's 76 %) and Chen 2022's two beds as checks |
| The metals' carriers and the end of a run | One lump of 4.4 nm gives 160 h against Newson's model's 600 h, and a sixth of the one measured life (800 h against a plant's 4500 to 5000 h) and never ends the sulfur. A free and a cluster class with 26 % free meet the plant's life by fit and end the sulfur, but miss his model 4.5-fold (review check 3) | K0: the free and asphaltene classes of the plan with `asphaltene_conversion`, one end criterion on the sulfur, fitted on the plant's life, Alvarez and Ancheyta's nickel, vanadium and asphaltene points and Chen 2022's metal uptake; check 3 run again |
| Macropores | 1.5 to 28 times the metals' life for 15 % macropores, where Newson's model gives 1.3 times (the sulfur's end is 1.3 times later): for the metals the macropore path never plugs | K0: a law for the filling of the mesopores along a macropore; the patent's two measured capacities (50 and 32 %) as the anchor |
| Pore size against life | For 13 nm against 8 nm: 8.9 times with one lump, 0.5 with two classes; Newson's model 2.2, practice about 2 | K0, with the two rows above |
| The bound sulfur's memory | A share rule on the stream's `resins` and `asphaltenes` gives a first reactor's product a fresh share. A sixth tag would be a dissolved part of the bound tag `sulfur`, which the tag model does not have | K0: a capacity form (sulfur bound per kg of resins and asphaltenes, released as they convert) against a tag; K1 builds the choice |
| The kernel's parameters from the design | Stangeland gives `A`, `B`, `C` as curves against the feed's paraffins for three catalysts; Mohanty's one set reproduces a plant within 5 wt% (check 4) | K0: a map from the acid support and the feed to `B` and `C`, stated as a fit; nitrogen inhibition on the rate |
| Saturation capacity and equilibrium | Fit not yet run | K0: diesel hydrogen consumption and the plant's 14 K rise as anchors |
| Coke level against the catalyst | Fitted on eleven measured levels (review, calibration 3). Per surface in proportion fits worst (a factor 1.40); the levels do not tell a power of 0 from 0.5; the hydrogenation term rests on one pair of catalysts that also differ in surface. A support alone: 1.8 to 2.5 times measured in a batch, 1.41 in the model | K0: the power of the surface and the hydrogenation term fitted with one more pair of catalysts at one condition |
| Coke level against hydrogen | The power 0.5 is read: 0.44 (Gualda 1996, 2 to 15 MPa) and 0.52 to 0.65 (Richardson 1996, 6.9 to 15.2 MPa), both on total pressure and both steepening with pressure. Nothing is measured above 15.2 MPa: at 20 MPa the power law gives 0.77 of the level at 12 MPa and Richardson's fitted curve 0.40 (review, check 3d). Tamm's end of run 10 % earlier at higher pressure is not in the model | K0: a level measured at 18 to 20 MPa, if one is published |
| Coke against the asphaltenes | Saturating (review, calibration 3): presence counts (no asphaltenes: 0.28 of a residue's coke at 1 h, 0.53 to 0.76 at 12 to 24 h), amount does not from 1.3 wt% up. The floor 0.65 and the half point 0.2 wt% are fits; nothing is measured between none and 1.3 wt% | K0: the half point from a deasphalted oil or a blend, if one is published |
| Coke against the asphaltenes' solubility | Read (Matsushita 2004, Fuel 83, 1669): coke follows the ratio of the hydrogen-to-carbon ratios of the product's asphaltenes and maltenes, at one feed; the same seven points are fitted as well by temperature. Not in the law: the temperature term carries it | K0: a term by position in a train only if a measurement separates it from temperature |
| Coke's cover by function | One cover for every function (1 − 0.4 × coke over its reference level). Read (Gualda 1996, Table 5): after coking, hydrogenation keeps 0.09 to 0.31 of its rate, desulfurisation 0.65 to 0.79, isomerisation nothing | K0: a cover by function (direct route, hydrogenation, acid) |
| Coke against acid sites | Not in the law check. Read: 5 wt% fluorine gives 3.7 times the coke at 1 h on a gas oil (Marafi 2001); 2.6 wt% gives none on a residue (Gualda 1996) | K0, with the acid supports of hydrocracking |
| Coke and sediment in the liquid | Not in this batch (the owner, 2026-12-12: "Later batch"). Read: a thermal model in which coke forms when the asphaltene cores pass their solubility in the oil (Wiehe 1993); particles in the liquid at 6.9 MPa and 430 °C while the catalyst's coke stayed on its curve (Richardson 1996) | A later batch: bed plugging by sediment at high conversion |
| Thermo above 2 MPa with hydrogen | Not asserted by any test | P0: one qualification run at 350 to 430 °C, 5 to 20 MPa |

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
