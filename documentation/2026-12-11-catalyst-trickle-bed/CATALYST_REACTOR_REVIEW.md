# Designed catalysts and the trickle-bed reactor: research review

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-11. Research and a law check; no mod code. The design that uses it: [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md).

## 1. Summary

1. **The owner's question.** Can a catalyst's design (particle size, support, pore size, metal and additive loading) give its reactivity, its resistance to fouling, its selectivity and its hydrodynamic behaviour, with actual or simulated kinetics?
2. **The answer: yes, as actual kinetics of a reference catalyst times structure factors.** No published kinetics takes pore size or metal loading as an input. The published kinetics are fitted to one commercial catalyst each. What the literature does give is the physics between a pellet's structure and its rate, and that physics is what makes the design matter:
   - **Laws (real physics, published):** surface area from pore volume and pore diameter; the monolayer limit of molybdenum on the support; diffusion in pores hindered by the ratio of molecule size to pore size; the effectiveness factor from particle size and shape; pore narrowing by deposits; pressure drop, liquid holdup and wetting from particle size, shape and bed void.
   - **Fits (game laws on published trends):** activity above the monolayer, the promoter ratio's optimum, the cobalt, nickel and tungsten families, acid strength and its selectivity, the equilibrium coke level, the share of the pore volume that metals fill before the pore mouth closes, recovery after a regeneration.
3. **The owner's example falls out of the laws, given one of them.** On the heavy crude's vacuum residue (section 6, check 2) a small-pore, highly loaded catalyst starts at 94 % sulfur and 80 % metals removal and its pore mouths close near 3800 hours. A wide-pore catalyst starts at 82 % and 60 % and still works at 8000 hours with half more metal held. The same catalyst as 2.5 mm particles instead of 1.3 mm dies sooner and holds less metal. The order holds for every assumption about the metals' carriers that was tried (one class or two, 1.5 to 5 nm, 15 to 50 % in clusters). It rests on the pore-mouth law: a deposit stays in the shell where it was laid, and a closed mouth shuts the core behind it. A first form of the script without that law (a shell that thinned as it filled) did not show the order. The law is the published mechanism (recalled; Newson 1975 is on the fetch list).
4. **Kinetics.** The hydrotreating set of Korsten and Hoffmann 1996 was read in full from an open reproduction. The four sulfur reactivity groups (36 : 8 : 3 : 1) and their shares were read. Open residue kinetics for graded beds were read (Chen 2022). The hydrocracking kernel's constants (Stangeland 1974, Mohanty 1991) and the residue lumps (Sánchez 2005) were not readable: they are on the owner's fetch list (section 8).
5. **Two results the plan must respect.**
   - The reference constants are a 1990s cobalt-molybdenum catalyst on vacuum gas oil. Scaled to diesel, a designed catalyst gives 1061 mg/kg of sulfur at 345 °C by its loading and surface area alone, and 404 mg/kg with the more active sulfide phase of a modern preparation (a factor 2, an excerpt), where a plant reaches 8 to 14 mg/kg at 335 to 355 °C. The model reaches 9 mg/kg at 370 °C. The hard sulfur class needs about three times the rate with that factor and five times without it. This is a fit to settle in the first work package, with Ma 1994's absolute constants.
   - **Selectivity is the weakest of the four answers.** Reactivity, fouling and hydrodynamics rest mostly on laws. Selectivity (naphtha against middle distillate, cracking against saturation) rests on fits and on a hydrocracking kernel whose constants are unread.
   - The metals a catalyst holds at its end come out two to four times above practice (94 and more than 150 g per 100 g, against 10 to 25 and 50 to 100). The pore mouth closes before the shell behind it is full. One fitted fill factor sets the level; the order of the designs does not depend on it.
6. **The reactor.** The quasi-steady correlations for a trickle bed were read with their constants (Larachi 1991 for pressure drop and holdup, Al-Dahhan and Dudukovic 1995 for wetting). A pilot bed of 1 m at a commercial space velocity wets about half of its catalyst and leaves 2.5 times the sulfur of a 12 m bed (check 5). Scale therefore matters in the model without a special rule.
7. **Hydrogen closes by the cuts' own formulas.** The products of hydrocracking hold more hydrogen than the feed by formula; that difference is the hydrogen consumed. On the medium crude's vacuum gas oil it is 2.0 wt% of the feed at 90 % conversion (208 Nm³/m³), 2.7 wt% with the feed's sulfur and nitrogen: inside the 250 to 450 Nm³/m³ of practice (recalled).
8. **Compounds.** The reactions need no new compound: hydrogen, hydrogen sulfide, ammonia and every light product exist. One compound is proposed for the catalyst's activation (dimethyl disulfide) and one salt record for the effluent cooler (ammonium hydrosulfide). Section 7.
9. **Limits found in the code.** A cut unit has four port slots. The largest operating pressure is 10 MPa above ambient. The cuts' data range ends at 2 MPa and every hydrogen pair is zero. Section 3.

## 2. Method and marks

- Five subagents (Opus, medium effort): hydrotreating and hydrocracking constants; catalyst structure, deactivation and regeneration; trickle-bed hydrodynamics; a coverage catalogue of other catalysts; a read-only survey of the code. About 350 searches and page reads. Their notes are scratch (`tmp/catalyst-research/`, copied to the main checkout's `research/2026-12-11-catalyst-trickle-bed/`).
- Marks, as in the solute batch's review: **read** (the number was seen on a page; section 9 has the source), **excerpt** (seen only in a search summary), **recalled** (from memory, not seen), **derived** (arithmetic on read values), **fit** (a game law). A recalled constant is read before its work package starts, or it goes to the owner as an open item.
- Publishers refused most automated reads. Many constants were read from open theses that reproduce the original tables; two of those tables were garbled in extraction and are marked.
- The law check (`tools/catalyst-law/law.mjs`) runs the planned laws on the bundled cuts and assays.

## 3. What the mod has, and what limits the design

From the code at `5f66f880e` (0.43.0). Checked by the main thread in the source or the code guide: the tags and reaction records, the cut-unit pattern and the running column's table (code guide chapters), `UnitPorts.SLOTS` (4), `EquipmentShape.MAX_OPERATING_PRESSURE` (ambient + 1e7 Pa), `WallState.DEFAULT_YEAR_PROCESS_HOURS` and `FoulingLaw.DEFAULT_TIME_PROCESS_HOURS` (500), `SimulationTime.DEFAULT_FACTOR` (4), the cuts' `fluid_domain`, the drawn reactor's Javadoc. The other rows are the code survey's reading (`tmp/catalyst-research/codebase-survey.md`), not checked again.

| Item | State | Effect on the design |
|---|---|---|
| Tags on the cuts: `sulfur`, `nitrogen`, `nickel`, `vanadium`, `asphaltenes`, `resins`, `cracked`, `hydrogen_given` | Built (0.37.0) | The reactor's reactions are transformations of these tags, as every reaction is |
| Reaction records with laws (`FirstOrder`, `Transfer`, `Kinetic`, `Cracking`, ...) and sites (`VESSEL`, `HEAT_SIDE`, `COLUMN_BOTTOM`) | Built | A new law type and a new site, no second system |
| `CrackingPlan.apply`: moves mass between cuts with exact yields; sulfur of products that cannot carry it leaves as hydrogen sulfide, its mass taken from those products; the products' extra formula hydrogen is the tag `hydrogen_given` | Built | The same closure, with real hydrogen consumed instead of a tag |
| `StiffMarch`, the plug of `science/combustion`, `Decoke` | Built | The bed's axial integration; a coke burn for regeneration |
| The cut-unit pattern (`DesalterCut`, `BoilerCut`, `PortAccounts`): a vessel off every island, each nozzle a fixed boundary node with an account, a cycle every 100 ticks, a worker table applied 200 ticks after it is asked, exact bookings | Built | The reactor is the fourth cut unit |
| The running column's split table and drift bands (`SplitTable`, `DriftBands`, `ColumnCycle`) | Built | The pattern for a cached solve used every cycle and solved again only outside its bands |
| `TRICKLE_BED_REACTOR` kind: drawn, 1 to 5 m, 1 to 4 beds of computed depth, nozzles FEED, HYDROGEN, EFFLUENT and one QUENCH with a drawn ring header and one riser and control valve per quench zone, drawn thermowells | Drawing only | The drawing already matches four ports; zones of stated height need new shape fields |
| `UnitPorts.SLOTS` = 4 | Hard limit | One quench nozzle; the split to the distributors is inside the unit |
| `EquipmentShape.MAX_OPERATING_PRESSURE` = ambient + 10 MPa | Limit | Hydrotreating fits. Full-conversion hydrocracking (15 to 20 MPa) needs it raised: an owner decision |
| Cuts' `fluid_domain` to 2 MPa; hydrogen sulfide to 2 MPa; hydrogen to 30 MPa; every hydrogen pair zero by rule | Data range | Above 2 MPa the state continues with a notice. The rate laws carry their own hydrogen solubility, so the zero pairs do not enter the rates |
| Wear pace: `corrosion.yearProcessHours` and `fouling.asymptoteProcessHours`, both 500 process hours by default; process time runs 4 times online time | Config | The catalyst's pace uses the same idea (plan, decision T6) |
| Items with data: 1.21.1 data components in `ModItems`; `RESPIRATOR_FILTER` carries wear; unit inventories are facts (`ItemSlots`) | Built | The catalyst item and a zone's loaded catalyst |
| No block makes or configures an item | Missing | The catalyst shop is a new block |
| `SentDesign` has a kind payload for the column only | Limit | The reactor's design travels as a second payload |
| Built-in sensor channels with stable ids by name; handle kinds with an index (`COLUMN_DRAW`) | Built | One channel per thermowell point; one handle per quench valve |

## 4. The catalyst: which links are laws, trends or fits

| Link from the design | To | Status | Source and numbers |
|---|---|---|---|
| Pore volume and pore diameter | Surface area, `S = 4000 V / d` (m²/g, cm³/g, nm) | Law | Checked on two read catalysts: 127 predicted against 120 measured, 204 against 182 (derived on Chen 2022) |
| Pore volume | Pellet porosity and density, `ε = V ρs / (1 + V ρs)` | Law | Skeleton density 3.2 g/cm³ recalled |
| Surface area and molybdenum loading | Dispersed molybdenum, capped at the monolayer | Law for the cap | 4.2 Mo atoms per nm² read (Diaz and Bussell): 0.100 g MoO3 per 100 m², 16.7 wt% on 200 m²/g |
| Loading above the monolayer | Activity flat or falling | Fit | Trend recalled |
| Promoter ratio Co/(Co+Mo) or Ni/(Ni+Mo) | Activity, a maximum | Fit | The optimum is not confirmed: 0.09 to 0.23 in one excerpt, 0.36 derived from a read commercial catalyst, 0.3 to 0.4 recalled |
| Metal pair (cobalt, nickel, tungsten with molybdenum) | Direct desulfurisation against hydrogenation and denitrogenation | Fit | Order recalled: cobalt best for the direct route, nickel for nitrogen and hindered sulfur, tungsten for hydrogenation |
| Molecule size over pore size, λ | Hindered diffusivity, `De = D ε / τ F(λ)` | Law | Form `(1 − λ)^4` recalled (Spry and Sawyer; on the fetch list). Tortuosity 4, "typically 2 to 7", read. Restriction measured in residue catalysts, with the metals' diffusivity below the sulfur's, read |
| Particle size and shape | Effectiveness factor, `η = tanh φ / φ`, `φ = L sqrt(k / De)`, `L` the volume over the outer surface | Law | Measured effectiveness of commercial pellets read: 0.40 to 0.64 on gas oils, 0.11 to 0.26 on coal tar. The script gives 0.62 to 0.79 on diesel |
| Shape | Bed void, activity | Law and a table | Trilobe 15 to 20 % more active than a cylinder, read. Void 0.43 for a trilobe (excerpt), 0.36 to 0.40 for spheres (recalled) |
| Pore size against the feed | Sulfur removal falls and metals removal rises with pore diameter | Law (follows from the two rows above) | Read off a review's figure: 6 to 17 nm moves sulfur removal 72 to 57 % and metals removal 50 to 57 % |
| Acid support (silica-alumina, zeolite), its site density | Cracking rate, the split between naphtha and middle distillate | Fit | Brønsted sites 0.49 to 0.90 mmol/g on modified zeolite Y read; silica-alumina more selective to middle distillate (excerpt) |
| Organic nitrogen and ammonia | Inhibition of the acid sites, reversible in hours to days | Law form, fitted constants | Limits read (US 3,702,818): amorphous under about 10 mg/kg of organic nitrogen, zeolite under 500, better under 30 |
| Coke | A fast rise to a steady level, sites covered, pores narrowed | Fit on read anchors | Activity falls to 60 to 80 % within 100 h; coke grows strongly to about 200 h, then little; higher on the small-pore catalyst (Chen 2022, read). Level 15 to 25 wt% on residue, 5 to 12 wt% on distillates (recalled) |
| Nickel and vanadium | Sulfide deposits in the outer shell, pore mouth narrowing, end of life | Law for the volume, fit for the fill factor | Linear uptake read; 7.9 to 10.3 wt% on the wide-pore and 1.9 to 2.4 wt% on the following catalyst after 800 h (Chen 2022). A patent read (US 4,552,650) shows two catalysts of equal area and pore volume holding 50 % and 32 %: the macropores decide. Capacities 10 to 25 (small pore) and 50 to 100 (wide pore) g per 100 g recalled |
| Temperature in service and in a burn | Sintering | Law form, fitted rate | Tamman temperature of MoS2 729 K read; a burn above 500 °C sinters (read) |
| A burn in dilute air | Coke and sulfur leave; metals, sintering and aluminate stay | Law (which part is reversible), fitted recovery | Sulfur burns at 225 to 325 °C and carbon at 375 to 575 °C; keep under 450 to 500 °C; the catalyst then needs sulfiding again; a 2-year-old catalyst recovers 72 %, a young one all (read) |
| Particle size, shape, void | Pressure drop, liquid holdup, wetting | Law | Section 5 |

## 5. Kinetics read, and the trickle bed's correlations

### 5.1 Hydrotreating

| Item | Value | Mark |
|---|---|---|
| Korsten and Hoffmann 1996, sulfur removal on vacuum gas oil | `r = k C_S C_H2^0.45 / (1 + K C_H2S)^2`; `k0` 4.266e9, `Ea` 131 993 J/mol; `K` = 41 769.84 exp(2761 / RT) cm³/mol; heat 251 kJ per mole of sulfur | Read (reproduction in an open thesis). The order 1 in sulfur and the units of `k0` are recalled |
| Hydrogen and hydrogen sulfide solubility in oil, the same paper | `λ_H2`, `λ_H2S` as functions of temperature and oil density; Henry coefficient `22.414 / (λ ρ)` | Read |
| Four sulfur groups in a gas oil (Ma, Sakanishi, Mochida) | Relative rates 36 : 8 : 3 : 1; shares 39 / 20 / 26 / 15 wt%; at 500 mg/kg only groups 3 and 4 remain, at 30 mg/kg only group 4 | Read (a review chapter that quotes the paper) |
| Two parallel first-order classes (Kwak, bitumen) | Sulfur: easy share 0.70, 142 and 170 kJ/mol. Nickel: easy share 0.67, 94 and 81 kJ/mol | Read (a garbled table) |
| Denitrogenation | First order, 105 kJ/mol (DTU model); plant fit 47 kJ/mol | Read |
| Residue, graded beds (Chen 2022): metals catalyst then sulfur catalyst, 15 MPa, 0.8 h⁻¹, 395 to 430 °C | Orders 0.8 to 1.3; activation energies 114 to 145 kJ/mol on the sulfur catalyst, 69 to 113 on the metals catalyst; vanadium the lowest | Read (the metals catalyst's pairing is from a garbled table) |
| Heats per mole of hydrogen | Sulfur 60.4, nitrogen 64.9, aromatics 100 / 62 / 32 (one, two, more rings), hydrocracking 49 kJ | Read (DTU model's table; the last an excerpt) |
| Aromatics saturation | Reversible, with equilibrium constants falling with temperature | Read as forms; the assignment to ring classes is inferred |
| Anchors | Diesel: 0.55 to 0.99 wt% to 8 to 14 mg/kg at 335 to 355 °C and 1.67 h⁻¹, 14 K rise (plant, Petras 2025). Residue: activity to 60 to 80 % in 100 h, then slow (Chen 2022) | Read |

Not read: the share of hindered sulfur against boiling point (no open table exists; a fit on the four groups), activation energies per class, hydrogen per atom of sulfur and nitrogen (stoichiometry, recalled), hydrogen consumption per service (recalled).

### 5.2 Hydrocracking

| Item | State |
|---|---|
| Stangeland 1974, Mohanty 1991: rate `k0 [θ + A (θ³ − θ)]` on the normalised boiling point, a cumulative product distribution with `B`, a butane term with `C` | The rate's form seen in an excerpt; the distribution and every constant recalled only. On the fetch list |
| Continuous lumping (Naderi 2018, vacuum gas oil, 110 bar) | Read: `α` 1.41, `k_max` 0.242 h⁻¹ at 410 °C; 1.18, 0.791 at 430 °C. Its yield table looks wrong (residue falls as space velocity rises): a cross-check only |
| Sánchez 2005, residue in five lumps, fixed bed | Abstract only. On the fetch list |
| A commercial unit on an amorphous catalyst | Read: about 397 °C, 15 MPa of hydrogen, four beds |

### 5.3 Trickle bed

Recommended set for a quasi-steady model, one correlation per quantity:

| Quantity | Correlation | Mark |
|---|---|---|
| Two-phase pressure drop | Larachi 1991: `f = (31.3 + 17.3 / κ^0.5) / κ^1.5`, `κ = (X_G Re_L We_L)^0.25`, `X_G = (G / L) sqrt(ρL / ρG)`, `dP/dz = 2 f G² / (d_h ρG)` | Read (a thesis page image); fitted at 0.2 to 8.1 MPa. The hydraulic diameter's form is recalled |
| Fallback | Relative permeability (Nemec and Levec 2005 exponents), one bisection on the holdup | Read |
| Liquid saturation | Larachi 1991: `1 − 10^(−γ)`, `γ = 1.22 We_L^0.15 / (X_G^0.15 Re_L^0.2)` | Read |
| Wetting efficiency | Al-Dahhan and Dudukovic 1995: `1.104 Re_L^(1/3) [(1 + (dP/dz) / (ρL g)) / Ga_L]^(1/9)`, at most 1 | Read |
| Mass transfer | Korsten and Hoffmann's gas-liquid and liquid-solid forms (constants 7 and 1.8) | Read in the reproduction |
| Bed length and wall criteria | Bed over particle diameter above 20 to 25; Mears' criterion for back-mixing | Table read; Mears' exact form recalled |
| Fouling of the bed's top | 60 to 70 % of the pressure drop sits in the first zone; the pressure drop turns exponential once the void falls to 20 to 25 % of its first value | Read (a patent, a licensor's note) |
| Excursions | A rise of 8 K is an excursion; thermal cracking starts near 450 °C and then rises 55 to 170 K per minute; depressure to half in 15 minutes | Read (a trade article) |

Not read: the trickle-to-pulse boundary at high pressure (one abstract: no pulsing up to 1.7 cm/s of liquid at 2.5 to 7 MPa), Ergun constants fitted for lobed particles, most commercial dimensions (recalled).

## 6. The law check on the bundled cuts

`node tools/catalyst-law/law.mjs`. Every feed is a bundled assay's cuts with their own tags and viscosity. The reference pellet (the catalyst of the read kinetics) is a 1.3 mm cylinder, 0.5 cm³/g, 9 nm, 14 wt% MoO3 (its texture is recalled, not read).

**Calibration.** The sulfur classes per cut (an easy and a hindered class, their relative rates and shares smooth functions of the cut's boiling point, fitted to the four groups) are scaled so that the medium crude's vacuum gas oil reproduces Korsten and Hoffmann's lumped rate at 370 °C, 10 MPa and 90 % conversion.

**Check 1: diesel.** Medium crude `crude_pc05` to `crude_pc07`, 0.931 wt% sulfur, 6 MPa, 1.67 h⁻¹, 400 Nm³/m³, isothermal.

| Catalyst | 345 °C | 355 °C | 370 °C |
|---|---|---|---|
| Reference | 1159 mg/kg | 665 | 189 |
| Designed: 1.3 mm trilobe, 8.5 nm, 0.55 cm³/g, 22 wt% MoO3, nickel: 1.24 times the reference's sites | 1061 | 571 | 130 |
| The same with the type II sulfide phase (twice the activity per site: an excerpt, a fit): 2.48 times | 404 | 134 | 9 |

The plant anchor is 8 to 14 mg/kg at 335 to 355 °C. The model is about 25 K late with the type II factor and more without it. The remaining sulfur is the hindered class alone, so its constant decides: the gap is a factor near 3 on that class with the type II factor, near 5 without. Plan package K0 settles it. The loading and the surface area alone move the sites little (1.24 times), because the reference is already near its monolayer: the design's large levers on a distillate are the sulfide phase, the metal pair and the particle size.

**Check 2: residue.** Heavy crude `crude_pc10` to `crude_pc12`: 4.94 wt% sulfur, 110 mg/kg nickel, 293 mg/kg vanadium, 25.5 wt% asphaltenes, 0.86 mPa s at 400 °C. 400 °C, 15 MPa, 0.8 h⁻¹. Metals in two classes (free, 1.5 nm, 0.67; held in asphaltene clusters, 5.0 nm, 0.33: sizes and share read). The metals constant is fitted so that the fresh wide-pore catalyst removes 60 %.

| Catalyst | Fresh: sulfur / metals removed | At 2000 h | At 4000 h | At 8000 h | End of life | Metals held at the end, g per 100 g |
|---|---|---|---|---|---|---|
| A: 12 nm, 0.613 cm³/g, 204 m²/g, 15 wt% MoO3, 1.3 mm | 93.8 / 79.9 % | 85.1 / 41.3 | 71.2 / 15.0 | 5.9 / 0.0 | 3800 h | 94 |
| B: 22 nm, 0.70 cm³/g, 127 m²/g, 6 wt% MoO3, 1.3 mm | 81.7 / 60.0 % | 69.2 / 36.6 | 64.7 / 29.7 | 54.9 / 15.7 | beyond 8000 h | more than 140 |
| C: as B with 30 % macropores, 0.90 cm³/g | 79.1 / 55.4 % | 64.8 / 31.9 | 58.3 / 25.2 | 42.5 / 15.2 | beyond 8000 h | more than 146 |
| D: as A, 2.5 mm | 88.9 / 66.4 % | 80.4 / 32.4 | 38.4 / 5.0 | 4.9 / 0.0 | 3400 h | 69 |

- The textures of A and B are the two read catalysts of Chen 2022.
- A's metals held in clusters reach only the outer 29 % of the pellet (15 % for D), so the deposit narrows the pore mouth from 12 nm to 1.5 nm while the core stays open. B's reach 71 %.
- Equilibrium coke: 20.4 wt% on A, 12.7 wt% on B (higher on the small-pore catalyst, as read).
- The levels of the metals held are too high (summary, point 5). The fill factor is fitted in package K0 against 10 to 25 and 50 to 100 g per 100 g.
- Sensitivity of the order of A and B to the metals' carriers (the metals constant fitted again for each case; sulfur / metals removed):

| Carriers | A fresh | A at 2000 h | A's end | A's mouth layer, share of the pellet | B fresh | B at 8000 h | B's end |
|---|---|---|---|---|---|---|---|
| 0.33 in clusters of 5 nm (above) | 94 / 80 % | 85 / 41 | 3800 h | 0.29 | 82 / 60 % | 55 / 16 | beyond 8000 h |
| 0.15 in clusters of 5 nm | 94 / 85 | 85 / 50 | 3800 h | 0.30 | 82 / 60 | 55 / 18 | beyond 8000 h |
| 0.50 in clusters of 5 nm | 94 / 75 | 85 / 33 | 3800 h | 0.28 | 82 / 60 | 55 / 13 | 7400 h |
| 0.33 in clusters of 3 nm | 94 / 86 | 81 / 50 | 3600 h | 0.59 | 82 / 60 | 48 / 19 | beyond 8000 h |
| One class of 2 nm | 94 / 87 | 78 / 52 | 3400 h | 0.75 | 82 / 60 | 44 / 20 | beyond 8000 h |
| One class of 1.5 nm | 94 / 89 | 77 / 56 | 3800 h | 0.83 | 82 / 60 | 43 / 20 | beyond 8000 h |

  The order does not depend on the carriers. With one small class the metals reach most of A's pellet and A ends because its smaller pore volume fills sooner at its higher removal; with clusters it ends by a thin mouth layer. What the order does depend on is the pore-mouth law itself (summary, point 3).

**Check 3: hydrogen by formula.** Medium crude vacuum gas oil (`crude_pc08`, `crude_pc09`), 12.09 wt% hydrogen by formula. Product slates are fits; the carbon balance fixes the hydrogen.

| Slate | Products' hydrogen | Hydrogen taken | Adiabatic rise without quench |
|---|---|---|---|
| 90 % conversion | 13.83 wt% | 2.02 wt% of feed, 208 Nm³/m³ | 107 K |
| 60 % | 13.09 wt% | 1.14 wt%, 118 Nm³/m³ | 60 K |
| 30 % | 12.45 wt% | 0.41 wt%, 42 Nm³/m³ | 22 K |

The feed's sulfur (2.02 wt%) adds 0.51 wt% and its nitrogen 0.14 wt%. A rise of 107 K needs four to five beds at 20 to 25 K each: the quench is not optional.

**Check 4: particle size** (the designed catalyst on diesel at 345 °C). 0.8 / 1.3 / 2.5 / 5 mm: effectiveness 0.89 / 0.79 / 0.60 / 0.36, sulfur left 384 / 404 / 495 / 878 mg/kg, liquid-only Ergun 23.4 / 10.5 / 3.9 / 1.5 mbar/m.

**Check 5: scale** (the same, 1.67 h⁻¹, 400 Nm³/m³; the bed height sets the mass fluxes).

| Bed | Liquid, gas flux kg/m² s | Pressure drop | Liquid saturation | Wetting | Sulfur left |
|---|---|---|---|---|---|
| 1 m | 0.40, 0.025 | 12 mbar/m | 0.41 | 0.52 | 1034 mg/kg |
| 2 m | 0.81, 0.050 | 19 mbar/m | 0.43 | 0.67 | 772 |
| 6 m | 2.42, 0.150 | 39 mbar/m | 0.46 | 0.99 | 415 |
| 12 m | 4.84, 0.300 | 64 mbar/m, 0.77 bar | 0.49 | 1.00 | 404 |
| 24 m | 9.67, 0.601 | 106 mbar/m, 2.53 bar | 0.51 | 1.00 | 404 |

What the script leaves out, and the build does not: the vaporised part of the oil (the engine's flash gives it), the temperature profile, nitrogen and saturation, external mass transfer, the coupling of the checks.

## 7. Coverage and compounds

**The descriptor against other catalysts.** A catalogue of about 45 processes (refining, synthesis gas, petrochemicals, oxidation) was set against one descriptor. Core fields that serve every solid catalyst: form and size (with length, holes and a size spread), support (or none), surface area, pore volume, pore diameter, macropore share, a list of active phases with loadings and their basis, a list of promoters (wt% or mg/kg), the metal's distribution over the pellet, the activation state, the largest temperature. Optional blocks, present only where a catalyst needs them: zeolite (framework, silicon to aluminium ratio, share, cation), a species kept up by injection (chloride in reforming), a sorbent's capacity (zinc oxide guards), a coating on an inert carrier, a gauze, a supported liquid. The operating state (coke, deposits, sulfided or reduced share, age) is separate from the design.

Not a designed pellet: liquid acids (alkylation), homogeneous catalysts (terephthalic acid), catalysts consumed into the product (polyolefins), steam cracking (no catalyst).

**Compounds for this batch.**

| Need | Have | Proposal |
|---|---|---|
| Hydrogen, hydrogen sulfide, ammonia, water, methane to pentanes, isobutane, isopentane | All present | None |
| Sulfur, nitrogen, nickel, vanadium in the oil | Tags | Stay tags (owner's rule of 2026-11-16) |
| Activation of the catalyst (sulfiding) | Nothing | `DimethylDisulfide`, through `tools/compound-import` (to confirm it is in the ChemSep set); it cracks to methane and hydrogen sulfide on the catalyst |
| The salt of the effluent cooler | `ammonium_chloride` and its law | A second salt record, ammonium hydrosulfide, on the existing `Equilibrium` law; hydrogen sulfide then needs its ionisation record. A follow-up package, not needed for the reactor |
| Oxygen, nitrogen, carbon dioxide, carbon monoxide, sulfur dioxide for a burn | All present | None |

Compounds that later catalytic units need (from the solute batch's review, unchanged): four C6 isomers and methylcyclopentane (isomerisation), acetylene, styrene (steam cracking), elemental sulfur (Claus), methanol and the amines with their own batches.

## 8. Papers to fetch

The owner offered to fetch what could not be read (2026-12-11). In order of need:

| # | Paper | Needed for |
|---|---|---|
| 1 | Stangeland 1974, Ind. Eng. Chem. Process Des. Dev. 13 (1), 71, [doi 10.1021/i260049a013](https://doi.org/10.1021/i260049a013) | The hydrocracking kernel: rate, product distribution, butane term |
| 2 | Mohanty, Saraf and Kunzru 1991, Fuel Process. Technol. 29, 1, [doi 10.1016/0378-3820(91)90013-3](https://doi.org/10.1016/0378-3820(91)90013-3) | The kernel's constants for vacuum gas oil, activation energy |
| 3 | Ma, Sakanishi and Mochida 1994, Ind. Eng. Chem. Res. 33, 218, [doi 10.1021/ie00026a007](https://doi.org/10.1021/ie00026a007) | Absolute rates and activation energies of the four sulfur groups: closes the gap of check 1 |
| 4 | Korsten and Hoffmann 1996, AIChE J. 42, 1350, [doi 10.1002/aic.690420515](https://doi.org/10.1002/aic.690420515) | To confirm the sulfur order, the units of `k0`, the catalyst's texture |
| 5 | Sánchez, Rodríguez and Ancheyta 2005, Ind. Eng. Chem. Res. 44, 9409, [doi 10.1021/ie050202+](https://doi.org/10.1021/ie050202+) | Residue conversion in five lumps, fixed bed |
| 6 | Alvarez and Ancheyta 2008, Appl. Catal. A 351, 148, [doi 10.1016/j.apcata.2008.09.010](https://doi.org/10.1016/j.apcata.2008.09.010) | Residue kinetics in graded beds, to check Chen 2022 |
| 7 | Chantong and Massoth 1983, Restrictive diffusion in aluminas, AIChE J. 29, 725, [doi 10.1002/aic.690290505](https://doi.org/10.1002/aic.690290505) (Spry and Sawyer 1975 is a meeting preprint with no DOI) | The hindrance factor's form |
| 8 | Larachi, Laurent, Midoux and Wild 1991, Chem. Eng. Sci. 46, 1233, [doi 10.1016/0009-2509(91)85051-X](https://doi.org/10.1016/0009-2509(91)85051-X); Al-Dahhan and Dudukovic 1995, Chem. Eng. Sci. 50, 2377, [doi 10.1016/0009-2509(95)00092-J](https://doi.org/10.1016/0009-2509(95)00092-J) | To confirm the pressure drop, holdup and wetting forms read from theses |
| 9 | Fuel 83 (2004) 1031, [doi 10.1016/j.fuel.2003.10.015](https://doi.org/10.1016/j.fuel.2003.10.015) | The first coke: level and time |
| 10 | Newson 1975, Ind. Eng. Chem. Process Des. Dev. 14, 27, [doi 10.1021/i260053a005](https://doi.org/10.1021/i260053a005) | Pore-mouth plugging: the fill factor |

Rows 1 to 4 decide constants of the first packages. The rest refine fits. Every DOI in this table was checked against its Crossref record on 2026-12-11 (authors, journal, volume, first page, year).

## 9. Sources

Read:

- Mohammad, A one-dimensional model for trickle bed hydrodesulfurization, UTP thesis (reproduces Korsten and Hoffmann's table and correlations): https://utpedia.utp.edu.my/3055/
- Ramírez-Castelán and others, Int. J. Chem. React. Eng. 2019, doi 10.1515/ijcre-2018-0176 (DTU Orbit copy): heats, aromatics equilibria, denitrogenation
- Petras and others, Materials 2025: https://pmc.ncbi.nlm.nih.gov/articles/PMC12156934/ (plant diesel anchor)
- Chen and others, Processes 2022, 10, 1822: https://www.mdpi.com/2227-9717/10/9/1822 (graded residue beds, textures, deactivation)
- X. Ma, Desulfurization (review chapter quoting Ma, Sakanishi, Mochida): http://organica1.org/ops_85/desulfurization.pdf
- Isoda, Ma, Mochida, J. Jpn. Pet. Inst. 1994: https://www.jstage.jst.go.jp/article/jpi1958/37/4/37_4_368/_article
- Kwak, University of Utah dissertation: https://core.ac.uk/download/276267123.pdf
- Naderi, Shokri, Ahmadpanah, Braz. J. Chem. Eng. 2018: https://scielo.br/j/bjce/a/RHTFMYmywGbMyfrPxrwhWFd/?lang=en
- Rashidzadeh and others, J. Pet. Sci. Technol. 2011: https://jpst.ripi.ir/article_26_4e732ced3463d06de0ca9a15b6153677.pdf
- Fan and others, ACS Omega 2020: https://pmc.ncbi.nlm.nih.gov/articles/PMC7288556/ (effectiveness factors, a commercial catalyst's composition)
- Pham and others, Fuel Process. Technol. 267 (2025) 108170, CC BY: https://research.chalmers.se/publication/544115/file/544115_Fulltext.pdf (asphaltene sizes, pore size trends, regeneration)
- Argyle and Bartholomew, Catalysts 2015, 5, 145: https://www.mdpi.com/2073-4344/5/1/145 (sintering, coke, regeneration)
- Catalysts 2020, 10, 815: https://www.mdpi.com/2073-4344/10/8/815 (zeolite acidity)
- OSTI 6341324 (molybdenum monolayer), 6437457 (shape), 5815886 (restricted diffusion in residue catalysts)
- US 4,552,650 (metals retention against texture), US 3,702,818 (nitrogen limits), US 6,299,759 (pressure drop by zone)
- Wales 2006 and Naidoo 2011, University of Pretoria theses (Larachi, Al-Dahhan and Dudukovic, Nemec and Levec, Ellman, Specchia and Baldi as printed)
- Penn State FSC 432 course pages (operating windows)

Licence note: every source is open literature, a patent or a public thesis; numbers and equations are cited, no text or figure is copied. No NIST source is used.
