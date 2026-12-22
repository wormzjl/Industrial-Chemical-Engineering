# Designed catalysts and the trickle-bed reactor: research review

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-11. Research and a law check; no mod code. The design that uses it: [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md).

Revision 2 (2026-12-11): the owner fetched the eleven papers of section 8. Their constants replace the recalled ones, and the law check was built again on them. Sections 1, 4, 5, 6, 8 and 9 changed.

Revision 4 (2026-12-11): on the owner's word the sulfur law is in dissolved-concentration terms (check 1) and the coke level falls with the dissolved hydrogen (check 3d); every law-check number is from a run on these. Two solubility papers: section 8.3.

Revision 5 (2026-12-12): six papers on coke read (section 8.4). The coke level is fitted on eleven measured levels (calibration 3): it no longer follows the surface in proportion, it saturates in the asphaltenes, and its hydrogen power is read. The life model's sulfur sites are lost under the metals' deposit in the whole pellet. Checks 3 and 7d and calibration 2 are from a run on these.

Revision 6 (2026-12-12): package K0, the reference run. The sulfur law's two powers are 0.45 (read) and 0.2 (fit; before 0.25 and 1); route shares 0.85, 0.55, 0.30 and the promoter by route (calibration 1); hydrogen per sulfur atom by route and the saturation law (new check 2b); type II layers add direct-route sites only; the life law runs at one product sulfur with free and asphaltene metals, nickel and vanadium apart, and asphaltene conversion, fitted on the pilot's points and the plant's life (check 3, calibration 2); one coke cover for every function kept (check 1); the bound sulfur is a capacity (calibration 2); nitrogen acts on the acid function (check 4); `law.mjs --fixture` writes the build's fixture. Every law-check number is from K0's whole run, except two blocks named as earlier runs (check 1's table of what the switch moved; calibration 3's `COKE_MATSUSHITA=used`).

Revision 6, addendum (2026-12-12): nitrogen removal. The law check held no constant for it. It is now two classes on the hydrogenation function, first order in the nitrogen and in the dissolved hydrogen, 105 kJ/mol (read, section 5.1): free nitrogen, 1.56e-3 cm³/(g s) at 360 °C on the reference catalyst, set on Yao's light cycle oil (a batch at 648 K and 8.96 MPa on three nickel-molybdenum catalysts: nitrogen left 2.9, 3.9 and 4.8 % where sulfur left is 7.6, 5.0 and 6.1 %, so ln of nitrogen left is 1.37, 1.09 and 1.08 times that of sulfur left; the time is not printed; the stand-in is the medium crude's 200 to 360 °C cuts with that sulfur and nitrogen); and nitrogen bound in resins and asphaltenes, 0.02 kg per kg of them (a stated fit, pinned: the points say only that nearly all of this feed's nitrogen is bound; the error is 2.43 at 0.004, 1.15 at 0.0125, 1.07 at 0.02), 6.92e-5, fitted on Alvarez and Ancheyta's twelve nitrogen points (read off their Fig. 5: 4600, 4600, 4100, 3400 mg/kg at 380 °C; 4000, 3900, 3700, 2200 at 400 °C; 3700, 3000, 2600, 1520 at 420 °C, of 5960) within a factor 1.07. One constant for both, fitted on the residue alone, meets the twelve points within 1.06 but removes only 7 to 13 % of a diesel's nitrogen, so it was not taken. With the two classes the medium crude's diesel (354 mg/kg) loses 77, 88 and 95 % at 335, 345 and 355 °C on the reference catalyst at 6 MPa and 1.67 per hour, all of it on the chelated nickel catalyst and 53, 65 and 77 % on cobalt. Open: the hydrogen order (each set has one pressure), the free class's energy, and the distillate anchor is one paper on a cracked stock, read through a stand-in whose sulfur classes are a straight-run cut's: the free constant is 0.34 of the hindered sulfur group's at 345 °C, and if the cycle oil's sulfur is all of that group the anchor asks 1.18 of it, about 3.5 times the value taken. The free constant's band is therefore one to 3.5 times its value, wider than the factor 2 of the other laws; K3's diesel anchor is checked inside it. Zhao 2020's residue (another feed and catalyst) gives 0.76 for nitrogen's ln against sulfur's where the pilot measures 0.38 and the model gives 0.41 there.

Revision 6, second addendum (2026-12-12): the promoter's molar mass. The law check divided both promoters' oxide by one lumped 74.8 g/mol; the records hold NiO 74.69 and CoO 74.93 (found by package K2). The law check now uses each pair's own, so a pellet from the records equals the law check's. The promoter ratio moves by 0.15 % (nickel) and 0.18 % (cobalt); the reference catalyst sits near the top of the promoter curve, so its sites move little. The constants are stated per site of the reference catalyst, so most did not move; three did: the free nitrogen's (by 1.1e-5, through its stand-in's catalyst), the coke level of calibration 3 (by 2.6e-5) and the bound carrier's diameter (by 2.7e-6); 450 of the fixture's case numbers moved, by at most 0.17 %. No check's verdict moved. Two shapes joined the table, derived as the trilobe is: a quadrilobe (four touching lobes, centres on a square: V/S 0.1475 of the circumscribed diameter; bed void taken as the trilobe's 0.43, no value read) and a ring with a bore of half its diameter (V/S one eighth; bed void 0.52, the cylinder's bed with the bores open). Ma's four-leaf catalyst stays taken as a trilobe in the calibration (unchanged).

Revision 3 (2026-12-11): the owner fetched twelve more papers (section 8.1), then four more (section 8.2; check 1 tests other forms of the hydrogen terms on them). Added: check 3 against measured ageing, check 4c, check 7, and the composition's links in [CATALYST_COMPOSITION_PLAN.md](CATALYST_COMPOSITION_PLAN.md), whose section 9 holds the status of each composition link and replaces the rows on loading, promoter, pair and preparation of section 4's table.

## 1. Summary

1. **The owner's question.** Can a catalyst's design (particle size, support, pore size, metal and additive loading) give its reactivity, its resistance to fouling, its selectivity and its hydrodynamic behaviour, with actual or simulated kinetics?
2. **The answer: yes, as actual kinetics of a reference catalyst times structure factors.** No published kinetics takes pore size or metal loading as an input. The published kinetics are fitted to one commercial catalyst each. What the literature does give is the physics between a pellet's structure and its rate, and that physics is what makes the design matter:
   - **Laws (real physics, published):** surface area from pore volume and pore diameter; the monolayer limit of molybdenum on the support; diffusion in pores hindered by the ratio of molecule size to pore size; the effectiveness factor from particle size and shape; pore narrowing by deposits of known density; pressure drop, liquid holdup and wetting from particle size, shape and bed void.
   - **Fits (game laws on published trends):** activity above the monolayer, the promoter ratio's optimum, the cobalt, nickel and tungsten families, the more active sulfide phase of a modern preparation, acid strength and its selectivity, the coke level, recovery after a regeneration.
3. **The owner's example falls out of the laws.** On the heavy crude's vacuum residue at 400 °C (section 6, check 3):

   | Catalyst | Sulfur removed at the start | Sulfur removal at half its start | Metals held at the end |
   |---|---|---|---|
   | A: small pore (12 nm), highly loaded, 1.3 mm | 82 % | 1500 h | 47 g per 100 g |
   | B: wide pore (22 nm), lightly loaded | 60 % | 2100 h | 74 g |
   | C: as B with 30 % macropores | 56 % | 1700 h | 114 g (its pores full) |
   | D: as A, 2.5 mm | 76 % | 1200 h | 31 g |

   The active small-pore catalyst starts higher and ends sooner; larger particles end sooner still. The metals' removal ends in the same order under each of four assumptions about the metals' carriers, and the sulfur's in the three that hold a small carrier (check 3c). The capacities (47 g of metal per 100 g for A, 74 for B, 114 for C with its pores full) come with no fill factor from the read deposit density and the read hindrance law; A's is above the 10 g read for a one-mode desulfurisation catalyst, C's near the 100 g read for one with macropores. Held at one product sulfur, the lives against a standard catalyst follow Newson's model and practice within 15 % (smaller particles, wider pores, macropores); the absolute life is fitted on one plant (check 3).
4. **What the papers changed.**
   - **Korsten and Hoffmann's constants cannot be copied.** The reproduction's `k0` and `Ea` (4.266e9, 131 993 J/mol) are not in the paper. The paper prints 0.67 at 370 °C and 72.5 kJ/mol. Its constants belong to its three-phase model; with gas and liquid at equilibrium, as in a bed slice of the mod, they give 46 mg/kg where the paper measures 2200 (check 1). The sulfur law is therefore fitted on measured points, not copied.
   - **Ma's batch constants carry the sulfur law.** The four groups' absolute constants (diesel, 2.9 MPa, a 1994 catalyst) predict Korsten and Hoffmann's ten pilot points on vacuum gas oil at 10 MPa within a factor 1.25 in the sulfur left, and all sixteen within 1.30; the class constants are not fitted on the pilot, the two hydrogen powers are (check 1).
   - **The diesel gap is closed.** The same constants predict 266 mg/kg at 345 °C on a 1994 catalyst, which is that era's product (recalled). With a chelated preparation (per site 1.5 times on the direct route and 3 times on hydrogenation, read) a well loaded catalyst gives 21, 5 and 1 mg/kg at 335, 345 and 355 °C. A read modern nickel recipe reaches 10 mg/kg at 359 °C if made standard and at 339 °C if chelated; its preparation was not read. The plant reports 8 to 14 mg/kg at 335 to 355 °C on a catalyst it does not state, between the two (checks 2 and 7). Nitrogen has no term in the sulfur law: no measured series was read, and the class constants hold at a diesel's own nitrogen (a stated fit).
   - **Three sulfur classes, not two.** A two-class lump leaves up to 1.6 times the sulfur of the four groups at medium depth. Three classes (easy, hindered, refractory) stay within 5 %.
   - **A residue's sulfur is a class of its own.** Alvarez and Ancheyta's residue reacts about ten times slower than a boiling-point law gives, and close to first order. The sulfur of cuts that carry resins and asphaltenes is taken as one slow class, up to a capacity of 0.2 kg per kg of them; one fitted constant then matches their twelve points within a factor 1.29 (calibration 2).
   - **The hydrocracking kernel is read.** Stangeland's equations run on the twelve cuts. With Mohanty's printed constants and recycle to extinction they give a plant's slate within 5 wt% per product at 40 to 60 % conversion per pass, with 5 to 19 % less hydrogen than the plant (check 4).
   - **One trickle-bed form was wrong in the thesis.** Larachi's `X_G` stands outside the quarter power. A 12 m bed's pressure drop moves from 0.77 to 1.44 bar.
5. **What still does not agree** (plan, section 11):
   - **How deep the metals go.** The life law is fitted on the one measured plant life (4800 h against 4500 to 5000 h) and on the pilot's nickel and vanadium (9 and 6 points of removal off). It misses the deposit's profile: mean over peak 0.54 and 0.71 where Tamm measured 0.20 and 0.38; a constant high enough for the profile ends the plant's run at 1800 h. On the standard catalyst the sulfur's activity is at 0.20 of its start when the metals' is at half, under the limit of 0.25 set on Dautzenberg's runs. Free nickel's constant, 0.06 of vanadium's, is under the cited 0.2 to 0.33 (check 3).
   - Pressure above 10 MPa: the equilibrium form gives no gain from 10 to 20 MPa, where the paper measures 480 to 300 mg/kg. After the owner's remark that pressure acts through the dissolved hydrogen, the law was put in dissolved-concentration terms with two fitted powers: that repairs the row within 16 % and keeps most of the gas rate's effect, 1.8 and 1.6 against a measured 2.1 and 3.5 (check 1; plan T13). The held-out temperature row is a factor 1.55 low in level.
   - Saturation's heat: a plant's 14 K rise is missed by 29 % at the top gas rate (check 2b).
   - A gas oil's sulfur depends on what its heavy cuts carry: with the resins and asphaltenes of residue cuts, check 1 misses by a factor 8.0. The mod's distillates carry none (the two tags stay in the liquid); a second reactor takes the sulfur in no part tag as bound up to the capacity (calibration 2).
6. **Selectivity is still the weakest of the four answers.** The kernel's two shape parameters depend on the catalyst and the feed, and Stangeland gives them only as curves against the feed's paraffin content. The link from a design's acid support to them is a fit.
7. **The reactor.** A pilot bed of 1 m at a commercial space velocity wets about half of its catalyst and leaves twelve times the sulfur of a 12 m bed (check 6). Scale therefore matters in the model without a special rule. Al-Dahhan and Dudukovic's wetting law gives 0.25 to 0.44 for Korsten and Hoffmann's pilot, where their own fit gives 0.11 to 0.58.
8. **Hydrogen closes by the cuts' own formulas.** The products of hydrocracking hold more hydrogen than the feed by formula; that difference is the hydrogen consumed. On the medium crude's vacuum gas oil it is 2.25 wt% of the feed at 90 % conversion (232 Nm³/m³), 2.9 wt% with the feed's sulfur and nitrogen.
9. **Compounds.** The reactions need no new compound: hydrogen, hydrogen sulfide, ammonia and every light product exist. One compound is proposed for the catalyst's activation (dimethyl disulfide) and one salt record for the effluent cooler (ammonium hydrosulfide). Section 7.
10. **Limits found in the code.** A cut unit has four port slots. The largest operating pressure is 10 MPa above ambient (the owner decided 20 MPa). The cuts' data range ends at 2 MPa and every hydrogen pair is zero. Section 3.

## 2. Method and marks

- Five subagents (Opus, medium effort): hydrotreating and hydrocracking constants; catalyst structure, deactivation and regeneration; trickle-bed hydrodynamics; a coverage catalogue of other catalysts; a read-only survey of the code. About 350 searches and page reads. Their notes are scratch (`tmp/catalyst-research/`, copied to the main checkout's `research/2026-12-11-catalyst-trickle-bed/`).
- Marks, as in the solute batch's review: **read** (the number was seen on a page; section 9 has the source), **excerpt** (seen only in a search summary), **recalled** (from memory, not seen), **derived** (arithmetic on read values), **fit** (a game law). A recalled constant is read before its work package starts, or it goes to the owner as an open item.
- Publishers refused most automated reads. Many constants were first read from open theses that reproduce the original tables.
- Revision 2: the owner fetched eleven papers. Four subagents (Opus, medium effort) transcribed ten of them; the main thread read Stangeland 1974 whole and the pages of Korsten and Hoffmann 1996 that hold its constants (1356 to 1359). A number marked **read on the paper** below comes from these. Points taken from a figure are read by eye, about ±10 %. The transcriptions are in the main checkout's `research/` folder; this review holds constants with their page or equation, no tables of the papers.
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
| `EquipmentShape.MAX_OPERATING_PRESSURE` = ambient + 10 MPa | Limit | Hydrotreating fits. Full-conversion hydrocracking (15 to 20 MPa) needs it raised: decided by the owner, 20 MPa (plan, O1) |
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
| Pore volume | Pellet porosity and density, `ε = V ρs / (1 + V ρs)` | Law | Skeleton density 3.2 g/cm³ recalled; 3.0 derived from Newson's Table I |
| Surface area and molybdenum loading | Dispersed molybdenum, capped at the monolayer | Law for the cap | 4.2 Mo atoms per nm² read (Diaz and Bussell): 0.100 g MoO3 per 100 m², 16.7 wt% on 200 m²/g |
| Loading above the monolayer | Activity flat | Read | Activity per molybdenum levels off at 10 to 14 wt% Mo (Hensen) |
| Promoter ratio Co/(Co+Mo) or Ni/(Ni+Mo) | Activity, a maximum | Fit on reads | The optimum is read as 0.23 for nickel (Hensen) and 0.33 for cobalt (Rinaldi 2010); 0.09 to 0.23 in one excerpt. Ma's two commercial catalysts: 0.36 (cobalt) and 0.29 (nickel), derived |
| Metal pair (cobalt, nickel, tungsten with molybdenum) | Direct desulfurisation against hydrogenation and denitrogenation | Fit | Order recalled. Read on Ma 1994: the two pairs differ little at 0.06 MPa of hydrogen sulfide; under 0.01 MPa nickel converts 72 and 38 % of the two hindered compounds where cobalt converts 48 and 25 % |
| The sulfide phase of a modern preparation | About twice the activity per site | Fit | An excerpt. It is what separates a 1994 catalyst (266 mg/kg in check 2) from today's diesel |
| Molecule size over pore size, λ | Hindered diffusivity, `De = D ε F(λ) / τ` | Law | Read on the paper (Chantong and Massoth 1983, eq. 12): `F = (1 − λ)^3.5` with tortuosity 1.4, measured for λ 0.045 to 0.39 in aluminas of 4.9 to 15.4 nm; their other form `1.03 exp(−4.5 λ)`. The metals' carriers reach λ 0.6: an extrapolation |
| Particle size and shape | Effectiveness factor, `η = tanh φ / φ`, `φ = L sqrt(k / De)`, `L` the volume over the outer surface | Law | Measured effectiveness of commercial pellets read: 0.40 to 0.64 on gas oils, 0.11 to 0.26 on coal tar; Newson uses 0.6 (sulfur) and 0.2 (metals) for a 1.6 mm sphere on residue. The script gives 0.83 on diesel and 0.65 on Newson's case |
| Shape | Bed void, activity | Law and a table | Trilobe 15 to 20 % more active than a cylinder, read. Void 0.43 for a trilobe (excerpt), 0.36 to 0.40 for spheres (recalled) |
| Pore size against the feed | Sulfur removal falls and metals removal rises with pore diameter | Law (follows from the two rows above) | Read off a review's figure: 6 to 17 nm moves sulfur removal 72 to 57 % and metals removal 50 to 57 % |
| Acid support (silica-alumina, zeolite), its site density | Cracking rate, the split between naphtha and middle distillate | Fit | Brønsted sites 0.49 to 0.90 mmol/g on modified zeolite Y read; silica-alumina more selective to middle distillate (excerpt). Stangeland's `B` and `C` move with the catalyst and the feed's paraffins (his Fig. 10) |
| Organic nitrogen and ammonia | Inhibition of the acid sites, reversible in hours to days | Law form, a fitted constant | `1 / (1 + 0.6 N)`, `N` in mg/kg, fitted on Kobayashi 2007 (check 4); ammonia's nitrogen counts a tenth (read there). Limits read (US 3,702,818): amorphous under about 10 mg/kg of organic nitrogen, zeolite under 500, better under 30 |
| Coke | A fast rise to a steady level, sites covered, pores narrowed | Fit on eleven read levels (calibration 3) | Read on the papers: 15 to 30 g of carbon per 100 g of catalyst on residues at 8 to 14 MPa and 360 to 430 °C, on catalysts of 115 to 317 m²/g; four fifths of it within 6 h; falling with hydrogen pressure to a power of 0.44 to 0.65; a vacuum gas oil three quarters of a residue's at 24 h (section 8.4). Activity falls to 60 to 80 % within 100 h (Chen 2022, read) |
| Nickel and vanadium | Sulfide deposits in the outer shell, pore mouth narrowing, end of life | Law | Read on the paper (Newson 1975): V2S3 and NiS at 3 g/cm³, laid in the outer shell; his model's lives and their change with pore size, particle size and space velocity (section 6, check 3). Linear uptake and 7.9 to 10.3 wt% on a wide-pore catalyst after 800 h (Chen 2022). A patent read (US 4,552,650): two catalysts of equal area and pore volume hold 50 % and 32 %, the macropores decide. Capacities 10 to 25 and 50 to 100 g per 100 g recalled |
| Temperature in service and in a burn | Sintering | Law form, fitted rate | Tamman temperature of MoS2 729 K read; a burn above 500 °C sinters (read) |
| A burn in dilute air | Coke and sulfur leave; metals, sintering and aluminate stay | Law (which part is reversible), fitted recovery | Sulfur burns at 225 to 325 °C and carbon at 375 to 575 °C; keep under 450 to 500 °C; the catalyst then needs sulfiding again; a 2-year-old catalyst recovers 72 %, a young one all (read) |
| Particle size, shape, void | Pressure drop, liquid holdup, wetting | Law | Section 5 |

## 5. Kinetics read, and the trickle bed's correlations

### 5.1 Hydrotreating

| Item | Value | Mark |
|---|---|---|
| Korsten and Hoffmann 1996, sulfur removal on vacuum gas oil (2.00 wt% sulfur, 245 to 617 °C) | Eq. 39: `r = k C_S C_H2^0.45 / (1 + K C_H2S)^2` per mass of catalyst, order 1 in sulfur. `K` 70 000 cm³/mol at 370 °C, heat of adsorption 2761 J/mol (eq. 42). Fully wetted `k` 0.67 (cm³/(g s))(cm³/mol)^0.45 at 370 °C; wetting by eq. 41, `1/k_app − 1/k = 0.21 / G_L^1.40` (kg/m² s). Eq. 43: 72.5 kJ/mol, `k0` 0.545e6. 9 H2S and 15 H2 per mole of sulfur compound of molar mass 420, which is 0.69 H2S per sulfur atom. Catalyst: a commercial nickel-molybdenum trilobe of 1.72 mm; its texture, the bed void and a heat of reaction are not printed | Read on the paper, pp. 1356 to 1359 |
| The constants of revision 1 (`k0` 4.266e9, `Ea` 131 993 J/mol, a cobalt catalyst, heat 251 kJ per mole of sulfur) | Not in the paper. They are the reproduction's. Its pair gives 0.081 at 370 °C, which is the paper's apparent constant at its pilot's flux (0.077 by eq. 41). The heat is Alvarez and Ancheyta's (7820 kJ per kg of sulfur, overall) | Withdrawn |
| Why the paper's constants are not copied | With gas and liquid at equilibrium and one first-order lump, the paper's `k` (with its eq. 41) and `K` give 46 mg/kg where it measures 2200 (space velocity 4.58) and 79 where it measures 500 (0.85): the law check prints both. A candidate reason, not checked by a run: in the paper's model the hydrogen sulfide leaves the liquid by a gas-liquid transfer, which at its pilot's rates holds the liquid's content well above equilibrium (by hand from its Table 2), so `k` and `K` are fitted inside that model | Derived |
| Hydrogen and hydrogen sulfide solubility in oil, the same paper | Eqs. 27 to 29: `λ_H2`, `λ_H2S` as functions of temperature and oil density; Henry coefficient `22.414 / (λ ρ)` | Read on the paper |
| Ma, Sakanishi, Mochida 1994: a 232 to 350 °C diesel of 0.706 wt% sulfur, batch, 360 °C, 2.9 MPa, 0.1 g of catalyst per g of oil | Four groups: 39 / 20 / 26 / 15 % of the sulfur; pseudo-first-order constants about 0.25, 0.058, 0.020, 0.007 per minute (p. 221). Dibenzothiophene, its 4-methyl and its 4,6-dimethyl homologue: 0.058, 0.018, 0.006 on cobalt-molybdenum, 0.057, 0.020, 0.008 on nickel-molybdenum (Table 3). Catalysts (Table 2): 14.9 % MoO3 with 4.4 % CoO or 3.1 % NiO, 268 and 273 m²/g, 0.53 and 0.52 ml/g. No energies and no other temperature's constants are printed | Read on the paper |
| The same, derived from its Table 4 (sulfur left after 20 minutes at 300 to 360 °C, with and without added hydrogen sulfide) | Energies 62 to 91 kJ/mol (the heating time is inside the 20 minutes, which lowers them). `K` 40 000 to 80 000 cm³/mol, against 48 100 from Korsten and Hoffmann's on one H2S per sulfur | Derived |
| Alvarez and Ancheyta 2008: an atmospheric residue of 5.74 wt% sulfur, 722 mg/kg of metals, 21.8 wt% asphaltenes; three catalysts in series, 9.81 MPa, 380 to 420 °C | One constant set for the whole bed (Table 3): sulfur order 1.17, 104 kJ/mol; nitrogen 2.0, 94; nickel 0.55, 85; vanadium 1.56, 99; asphaltenes 0.75, 117; conversion of the 538 °C+ 2.0, 142. A plant against the pilot at one condition: 88 against 76 % of the sulfur (Table 4, complete wetting). The catalysts' properties are not printed | Read on the paper |
| The same, derived from its Fig. 5 | First-order constants of the sulfur 0.36 to 0.42 per hour at 380 °C, 0.57 to 0.69 at 400 °C, 0.82 to 1.10 at 420 °C over a fourfold range of space velocity: close to one first-order class, 84 kJ/mol | Derived |
| Sánchez, Rodríguez, Ancheyta 2005: a heavy crude in five lumps (residue, vacuum gas oil, distillates, naphtha, gas) | Ten first-order constants at 380, 400, 420 °C with their energies (Table 1): residue to vacuum gas oil 0.042, 0.147, 0.362 per hour, 203 kJ/mol; gas comes from the residue only. 6.9 MPa, a crushed nickel-molybdenum catalyst of 175 m²/g and 12.7 nm | Read on the paper |
| Two parallel first-order classes (Kwak, bitumen) | Sulfur: easy share 0.70, 142 and 170 kJ/mol. Nickel: easy share 0.67, 94 and 81 kJ/mol | Read (a garbled table) |
| Denitrogenation | First order, 105 kJ/mol (DTU model); plant fit 47 kJ/mol | Read |
| Residue, graded beds (Chen 2022): metals catalyst then sulfur catalyst, 15 MPa, 0.8 h⁻¹, 395 to 430 °C | Orders 0.8 to 1.3; activation energies 114 to 145 kJ/mol on the sulfur catalyst, 69 to 113 on the metals catalyst; vanadium the lowest | Read (the metals catalyst's pairing is from a garbled table) |
| Heats per mole of hydrogen | Sulfur 60.4, nitrogen 64.9, aromatics 100 / 62 / 32 (one, two, more rings); hydrocracking 42 kJ (Mohanty 1991, eq. 20) | Read |
| Aromatics saturation | Reversible, with equilibrium constants falling with temperature | Read as forms; the assignment to ring classes is inferred |
| Anchors | Diesel: 0.55 to 0.99 wt% to 8 to 14 mg/kg at 335 to 355 °C and 1.67 h⁻¹, 14 K rise (plant, Petras 2025). Residue: activity to 60 to 80 % in 100 h, then slow (Chen 2022) | Read |

Not read: the share of hindered sulfur against boiling point (no table exists; a fit on Ma's groups), the hydrogen order of each class, hydrogen per atom of nitrogen (stoichiometry, recalled), hydrogen consumption per service (recalled). Hydrogen per atom of sulfur is now stoichiometry by route (section 6, the sulfur law).

### 5.2 Hydrocracking

| Item | Value | Mark |
|---|---|---|
| Stangeland 1974: cuts of 50 °F from 0 to 1100 °F, each cracking by first order to lighter cuts | Eq. 4: `k = T + A (T³ − T)`, `T` the boiling point over 1000 °F; no cracking at or below 250 °F, 33 and 78 % of the value at 300 and 350 °F. Eq. 5: butanes `C exp[−0.00693 (TBP − 250)]`. Eqs. 6 to 8: products from 50 °F to 100 °F below the reactant, cumulative share `[y² + B (y³ − y²)] (1 − butanes)`. No temperature law: severity is the model's time. No hydrogen | Read on the paper (the main thread), pp. 72 to 73 |
| Its parameters | No table. Fig. 10 against the feed's paraffins, 0 to 50 wt%, read by eye: `A` about 0.5 to 0.7 for two hydrocracking catalysts and 1.1 for a denitrification catalyst; `B` from +0.5 down to −0.3 and −1.5; `C` from 0.4 up to 1.2 to 1.8. Fit error on three conversions: at most 4.9 %, standard deviation 1.0 % | Read on the paper; the values by eye |
| Mohanty, Saraf, Kunzru 1991: a two-stage plant on a 563 to 838 K vacuum gas oil, to extinction above 643 K | The same kernel on 23 cuts of 25 K (eqs. 4 to 7; butanes with 229.5 in place of the 218 that Stangeland's form gives in °C, unexplained): `B` 0.7, `C` 0.37. A cubic relative rate in the boiling point (eq. 9), no cracking below 400 K. The 638 K cut: `k = 0.9906e7 exp(−10 620 / T)` kg of oil per kg of catalyst per hour in the first stage, 0.7844e7 in the second (88 kJ/mol). Heat 42 MJ per kmol of hydrogen; hydrogen from the cuts' carbon to hydrogen ratios | Read on the paper |
| Its plant (Tables 1 and 3) | 17.5 MPa, 672 to 714 K and 644 to 700 K, 800 Nm³/m³. Yields: diesel 50.5, jet fuel 29.4, naphtha 15.8, butanes and lighter 4.5 wt%. Hydrogen 4630 kg/h on 203 t/h of feed (2.29 wt%, derived), about 16 % of it for sulfur and nitrogen | Read on the paper |
| Continuous lumping (Naderi 2018, vacuum gas oil, 110 bar) | `α` 1.41, `k_max` 0.242 h⁻¹ at 410 °C; 1.18, 0.791 at 430 °C. Its yield table looks wrong (residue falls as space velocity rises): a cross-check only | Read |
| A commercial unit on an amorphous catalyst | About 397 °C, 15 MPa of hydrogen, four beds | Read |

### 5.3 Trickle bed

Recommended set for a quasi-steady model, one correlation per quantity:

| Quantity | Correlation | Mark |
|---|---|---|
| Two-phase pressure drop | Larachi and others 1991, eq. 3: `f = (31.3 + 17.3 / κ^0.5) / κ^1.5`, `κ = X_G (Re_L We_L)^0.25`, `X_G = (G / L) sqrt(ρL / ρG)`, `dP/dz = 2 f G² / (d_h ρG)`; `Re_L = L d_p / μL`, `We_L = L² d_p / (ρL σ)`; `d_h = d_p [16 ε³ / (9 π (1 − ε)²)]^(1/3)`. Revision 1 had `X_G` inside the quarter power, from a thesis: wrong | Read on the paper. Fitted at 0.2 to 8.1 MPa, liquid 1.8 to 24.5 and gas 0.003 to 3 kg/m² s, glass spheres of 1.4 and 2 mm, a 23 mm column; a band of ±50 %. No rule for the change to pulsing flow is printed |
| Fallback | Relative permeability (Nemec and Levec 2005 exponents), one bisection on the holdup | Read |
| Liquid saturation | The same paper, eq. 5: `1 − 10^(−Γ)`, `Γ = 1.22 We_L^0.15 / (X_G^0.15 Re_L^0.2)`: the total saturation of the void, ±15 % | Read on the paper |
| Wetting efficiency | Al-Dahhan and Dudukovic 1995, eq. 9: `1.104 Re_L^(1/3) [(1 + (ΔP/Z) / (ρL g)) / Ga_L]^(1/9)`, at most 1, with the bed void in both groups: `Re_L = L d_p / (μL (1 − ε))`, `Ga_L = d_p³ ρL² g ε³ / (μL² (1 − ε)³)` | Read on the paper. 0.31 to 5.0 MPa, liquid 0.42 to 2.7 kg/m² s; mean error 3.7 % |
| Wetting, a second read | Korsten and Hoffmann's eq. 41 (5.1): 0.11 at 0.057 kg/m² s, 0.58 at 0.31; "0.7 to 1.0" in a plant | Read on the paper |
| Mass transfer | Korsten and Hoffmann's gas-liquid and liquid-solid forms (eqs. 30 and 36, constants 7 and 1.8) | Read on the paper |
| Bed length and wall criteria | Bed over particle diameter above 20 to 25; Mears' criterion for back-mixing | Table read; Mears' form as Korsten and Hoffmann's eq. 1 |
| Fouling of the bed's top | 60 to 70 % of the pressure drop sits in the first zone; the pressure drop turns exponential once the void falls to 20 to 25 % of its first value | Read (a patent, a licensor's note) |
| Excursions | A rise of 8 K is an excursion; thermal cracking starts near 450 °C and then rises 55 to 170 K per minute; depressure to half in 15 minutes | Read (a trade article) |

Not read: the trickle-to-pulse boundary at high pressure (one abstract: no pulsing up to 1.7 cm/s of liquid at 2.5 to 7 MPa), Ergun constants fitted for lobed particles, most commercial dimensions (recalled).

## 6. The law check on the bundled cuts

`node tools/catalyst-law/law.mjs`. Every feed is a bundled assay's cuts with their own tags and viscosity. A paper's feed is laid on the cuts by its distillation. The reference catalyst is Ma's nickel-molybdenum (its read texture and loading) as Korsten and Hoffmann's 1.72 mm trilobe. The calibrations fit numbers; every check is a prediction unless it says otherwise.

**The sulfur law.** `r = k C_S C_H2^0.45 / (1 + K C_H2S (C_H2 of Ma / C_H2)^0.2)²` per class, on the dissolved concentrations at gas-liquid equilibrium (check 1 gives the reason for this form), one hydrogen sulfide per sulfur, `K` 48 100 cm³/mol at 370 °C at Ma's dissolved hydrogen, one energy of 95 kJ/mol for every class, the pellet's effectiveness factor by class. The energy is a fit between the read values (62 to 104), chosen with check 1's temperature row in view. Each class runs by two routes: the direct route's share is 0.85 (easy), 0.55 (hindered), 0.30 (refractory) and 0.5 (bound); the reads on nickel are 0.68 to 0.88 for dibenzothiophene and 0.25 to 0.40 for the dimethyl compound (Egorova), the hindered and bound shares are fits. Hydrogen per sulfur atom by the route it leaves on: 2 direct and 5 by hydrogenation (stoichiometry of a dibenzothiophene), weighted by the two routes' rates; 3 for the easy class (a fit: its compounds take 1 to 4).

**Calibration 1: the classes, from Ma.** The four groups' constants, converted to the law's form at Ma's conditions (hydrogen at 2.5 MPa, hydrogen sulfide at 0.05 MPa) and freed of his pellet's effectiveness (0.66 to 0.99): 6.18, 1.03, 0.336, 0.115 (cm³/(g s))(cm³/mol)^0.45 at 360 °C. Three classes for the mod: easy (groups 1 and 2, one constant of 1.94), hindered (group 3), refractory (group 4). The hindered and refractory share of a cut's sulfur rises from 0 at 270 °C to 0.6 at 350 °C of boiling point and stays there (a fit: 41 % in Ma's diesel).

The promoter acts by route: the unpromoted sulfide keeps 0.07 of the promoted direct route and 0.68 of its hydrogenation route (a fit on two reads, with the shares above). The promoter then lifts the easy class 6.2 times, the hindered 2.9 and the refractory 2.0 (read on Egorova's pairs: 6 to 10 on dibenzothiophene, about 2 on the dimethyl compound). Cobalt against nickel, by the pair's functions: 0.93, 0.78 and 0.65 on dibenzothiophene, the 4-methyl and the 4,6-dimethyl compound, against 1.02, 0.90 to 0.51 and 0.75 to 0.60 read and derived on Ma.

**Check 1: Korsten and Hoffmann's pilot.** The class constants as calibration 1 gives them; the two hydrogen powers fitted on the pressure row and the gas-rate points (below). Their gas oil on `crude_pc05` to `crude_pc10`, their tube's fluxes, wetting by Al-Dahhan and Dudukovic (0.25, 0.35, 0.44 at space velocities 0.85, 2.3, 4.6).

| Points (370 °C, 10 MPa) | Model, mg/kg | Paper, mg/kg |
|---|---|---|
| Space velocity 4.58; 215, 410, 1090, 2190 Nl of hydrogen per kg | 4768, 3753, 2890, 2592 | 4600, 4000, 3000, 2200 |
| Space velocity 0.85; 865, 1135, 2305 Nl/kg | 445, 376, 274 | 800, 500, 230 |
| 1100 Nl/kg; space velocity 0.9, 2.3, 4.6 | 422, 1503, 2895 | 400, 1600, 3200 |
| Pressure 5, 10, 20, 30 MPa (space velocity 0.9) | 626, 428, 334, 319 | 650, 480, 300, 275 |
| A second gas oil at 345, 365, 390 °C | 2150, 758, 110 | 2900, 1100, 200 |

The ten points of the first three rows: a factor 1.25 in the sulfur left; all sixteen points 1.30. Apparent energy 61 kJ/mol against 62 from the paper's points. The pressure row follows the measurements to 30 MPa within 16 %. **Missed in level:** the temperature row is a factor 1.55 low (held out of the fit; the second gas oil's sulfur is laid on the first one's cuts). The next paragraph gives the form behind these and the tests of other forms.

Two more lines of this check. The paper's own constants in one lump at equilibrium give 46 and 79 mg/kg where it measures 2200 and 500 (section 5.1). And the feed is taken as a distillate, with no resins or asphaltenes: 31 % of it lies on `crude_pc10`, a residue cut in the assays. Carrying that cut's resins and asphaltenes (and so calibration 2's bound sulfur) the ten points are missed by a factor 8.0. In the mod `resins` and `asphaltenes` are dissolved tags: they stay in the liquid when a cut distils, so a distilled gas oil holds none.

**Check 1, the form of the hydrogen and hydrogen sulfide terms.** The owner (2026-12-11): "The pressure basically changes the H2 solubility in hydrocarbon, your model should be based on liquid phase H2 concentration instead of pressure." Then, on moving the law check and the documents to the form that follows: "Yes, switch now".

- The law's variables are dissolved concentrations, from gas and liquid at equilibrium with Korsten and Hoffmann's solubilities, linear in pressure. On this oil at 370 °C: hydrogen 0.28, 0.55, 1.10, 1.65 kmol/m³ at 5, 10, 20, 30 MPa; hydrogen sulfide at the outlet 0.003, 0.005, 0.010, 0.016.
- The earlier law (Korsten and Hoffmann's form, `C_H2^0.45 / (1 + K C_H2S)²`) gained nothing above 10 MPa: its dissolved hydrogen sulfide doubles with the pressure as the hydrogen does, and its squared term cancelled the gain.
- **The law now:** `C_H2^0.45 / (1 + K C_H2S (C_H2 of Ma / C_H2)^0.2)²`. The order on the dissolved hydrogen is Korsten and Hoffmann's (read, eq. 39). The hydrogen sulfide term acts on the dissolved hydrogen sulfide times the hydrogen ratio to the power 0.2, between Korsten and Hoffmann's term (power 0) and the ratio of Van Parys and Froment's thiophene and benzothiophene equations (power 1); the power is a fit (below). `K` is the earlier constant taken at Ma's dissolved hydrogen, so Ma's rows hold as before. The first form of 2026-12-11 had the order 0.25 and the power 1.

| Form | Ten points, factor | 5, 10, 20, 30 MPa (paper 650, 480, 300, 275) | 345, 365, 390 °C (paper 2900, 1100, 200) | All sixteen points, factor | Gas rate's effect at space velocity 4.58 and 0.85 (paper 2.1, 3.5) |
|---|---|---|---|---|---|
| **The law** | 1.25 | 626, 428, 334, 319 | 2150, 758, 110 | 1.30 | 1.8, 1.6 |
| The form of 2026-12-11: the order 0.25, the ratio's power 1 | 1.32 | 699, 501, 346, 274 | 2219, 823, 139 | 1.30 | 1.3, 1.2 |
| The earlier form | 1.21 | 651, 503, 505, 594 | 2408, 892, 141 | 1.35 | 2.0, 1.8 |
| The order 0.45 with the ratio's power 1 | 1.60 | 552, 282, 126, 74 | 1574, 492, 59 | 1.96 | 1.4, 1.2 |
| The same anchored at the pilot's own 10 MPa | 1.21 | 881, 503, 257, 164 | 2408, 892, 141 | 1.27 | 2.0, 1.8 |
| The earlier form by route: hydrogen sulfide on the hydrogenation route at 0.5 of its constant | 1.25 | 649, 446, 368, 378 | 2193, 778, 117 | 1.31 | 1.8, 1.5 |
| The same at 0.35 | 1.28 | 648, 428, 324, 310 | 2118, 741, 110 | 1.32 | 1.7, 1.4 |
| The same at 0 (the 1996 paper's structure) | 1.37 | 646, 383, 222, 158 | 1920, 648, 92 | 1.48 | 1.4, 1.2 |
| Vanrysselberghe and Froment 1996's hydrogen and hydrogen sulfide terms with the law's energy | 2.19 | 725, 179, 26, 7 | not meaningful | 4.57 | 1.1, 1.0 |

The last column is the sulfur left with the least gas over the sulfur left with the most gas (215 against 2190 Nl/kg, and 865 against 2305): how much more gas, which dilutes the hydrogen sulfide, helps.

- **The two powers (K0.1).** Fitted together on the pressure row and the seven gas-rate points. Limits: the gas rate's effect at least 1.6 at both space velocities, the pressure row within 25 %. Held out: the three space-velocity points and the temperature row.

  | Order on the hydrogen, power of the ratio | Fitted points, factor | Gas rate's effect (paper 2.1, 3.5) | Pressure row, worst miss | Held out: space velocity, temperature row (factors) | Inside the limits |
  |---|---|---|---|---|---|
  | **0.45, 0.2** | 1.247 | 1.84, 1.62 | 16 % | 1.08, 1.55 | yes |
  | 0.50, 0.1 | 1.271 | 1.96, 1.74 | 23 % | 1.10, 1.64 | yes |
  | 0.50, 0.2 | 1.319 | 1.89, 1.66 | 22 % | 1.15, 1.80 | yes |
  | 0.40, 0.3 | 1.240 | 1.73, 1.52 | 16 % | 1.08, 1.46 | no |
  | 0.35, 0.5 | 1.251 | 1.57, 1.39 | 9 % | 1.09, 1.45 | no |
  | 0.35, 0.4 | 1.254 | 1.63, 1.44 | 24 % | 1.12, 1.36 | no |
  | 0.40, 0.4 | 1.260 | 1.66, 1.47 | 11 % | 1.07, 1.57 | no |

  The order 0.45 is the read one, and with it the power 0.2 is the best inside the limits. Ma's rows do not move (neither power acts at his own hydrogen).
- **The gas rate's effect.** The paper measures 2.1 and 3.5; the earlier form gave 2.0 and 1.8, the form of 2026-12-11 1.3 and 1.2, the law 1.8 and 1.6. Anchoring the hydrogen sulfide term at the pilot's pressure in place of Ma's is not allowed by Ma's own rows: the form of 2026-12-11 so anchored leaves 0.31 of the rate with hydrogen sulfide added where he measured 0.51 to 0.65 (calibration 1).
- **Coke's cover by function (K0.4).** Gualda's Table 5 leaves the hydrogenation function a small share of its rate once the first coke is on (calibration 3). With the hydrogenation function at a share of its fresh value the ten points are met within 1.25 at 1, 2.05 at 0.3 and 2.72 at 0.07. A lined-out unit does not keep so little: one cover for every function stays.

What the switch to the form of 2026-12-11 moved, from two whole runs made before check 3d's coke term was added and before K0 (`LAW_FORM=earlier` runs the earlier form):

| Result | Earlier form | The form of 2026-12-11 | Measured |
|---|---|---|---|
| Pilot, sixteen points, factor | 1.35 | 1.30 | n/a |
| Pilot, the ten points at 10 MPa, factor | 1.21 | 1.32 | n/a |
| Residue, twelve points at 9.8 MPa, factor | 1.30 | 1.24 | n/a |
| Diesel at 345 °C, 6 MPa, 18 wt% MoO3 | 208 mg/kg | 203 | n/a |
| Chelated nickel recipe, temperature for 10 mg/kg | 331 °C | 330 °C | plant 335 to 355 °C |
| Cobalt at 3, 6, 10 MPa | 578, 379, 306 mg/kg | 560, 402, 320 | n/a |
| Residue, 75 % of the sulfur at the start | 375 °C | 379 °C | n/a |
| Standard residue catalyst, metals' end | 3520 h | 3480 h | n/a |
| Designs A, B, C: metals' end; sulfur's end | 440, 1380, 2420 h; 800, 1500, 1600 h | 460, 1440, 2500 h; 900, 1500, 1100 h | n/a |

- That form was better on two measured sets and worse on one, and it lost gas-rate response (above); other results moved by under 6 %, except design C's sulfur end.
- **What it rests on: the solubilities.** The owner fetched two measurements (section 8.3). Dissolved hydrogen is proportional to pressure up to 24.8 MPa (Lal 1999, to 300 °C) and to 12 MPa (Cai 2001, to 380 °C; read on the page). Against the correlation the measurements are 0.98 to 1.17 for a light gas oil and an atmospheric residue at 330 to 380 °C, and 0.71 to 0.79 for a whole bitumen up to 300 °C. No measurement exists above 380 °C, nor at 12 to 25 MPa together with 330 °C or more.

The other forms:

- The 1996 paper's terms were measured at 513 to 573 K and 5 to 8 MPa. Carried to 643 K they make both routes first order in hydrogen, which is four to forty times too strong an effect of pressure. The last row is a test of those terms, not of the paper's model.
- The route form rests on Egorova and Prins 2004 (read on the page): on nickel-molybdenum between 10 and 100 kPa of hydrogen sulfide the hydrogenation route's constant is 0.3 of the direct route's for dibenzothiophene and 0.5 for the dimethyl compound (derived). It repairs the pressure row and loses on the temperature row what it gains there.
- Ma's own rows speak against the route form. With 0.145 MPa of hydrogen sulfide added, nickel keeps 0.65 of its rate on dibenzothiophene, 0.51 on the 4-methyl and 0.52 on the 4,6-dimethyl compound (derived from his Table 4). The law gives 0.63 for each; the route form gives 0.66, 0.72 and 0.77, the wrong direction; the form of 2026-12-11 anchored at the pilot's 10 MPa gives 0.31.
- The pairs' hydrogen sulfide constants stay one per pair, cobalt's 0.6 of nickel's.

**Check 2: diesel, a prediction.** Medium crude `crude_pc05` to `crude_pc07`, 0.931 wt% sulfur, 1.67 h⁻¹, isothermal, fully wetted. The plant's pressure and gas rate are not printed: 6 MPa and 400 Nm³/m³ are picked at the top and the bottom of the read ranges for such units (3.1 to 6.2 MPa, 400 to 1100). Sulfur left, mg/kg, with three classes:

| Catalyst | 335 °C | 345 °C | 355 °C |
|---|---|---|---|
| Reference (1994), 1.3 mm | 454 | 266 | 141 |
| Designed: 1.3 mm trilobe, 8.5 nm, 0.55 cm³/g, 22 wt% MoO3, nickel: 1.48 times the reference's sites | 255 | 130 | 56 |
| The same, chelated: per site 1.5 times on the direct route and 3 times on hydrogenation (read: Hensen; check 7e) | 21 | 5 | 1 |

The plant anchor is 8 to 14 mg/kg at 335 to 355 °C. Its catalyst is not stated. The designed chelated catalyst reaches 10 mg/kg between 335 and 345 °C (check 7g runs read recipes). The loading moves the sites 1.48 times (22 against 14.9 wt% MoO3, each under its monolayer) and the chelated preparation multiplies the hindered and refractory classes' rate by about 2.2 and 2.6 (derived from the route shares): on a distillate the design's large levers are the loading up to the monolayer, the sulfide phase and the metal pair (check 7). A correction against this revision's first form: the monolayer is counted on the finished catalyst's surface, not on the support's share of it; that had capped this catalyst at 1.16 times.

Classes against Ma's four groups, reference catalyst at 345 °C, mg/kg at space velocities 8, 4, 1.67, 0.8: two classes 2176, 1381, 419, 47; three classes 1676, 913, 266, 45; four groups 1751, 922, 267, 45.

**Check 2b: the hydrogen a diesel takes, and its heat.** The same diesel at 6 MPa (5 MPa of hydrogen), 1.67 h⁻¹. Hydrogen per sulfur atom as in the sulfur law; nitrogen at 6 hydrogen per atom if all of it leaves; saturation by its law:

- Capacity: half a mole of hydrogen per mole of aromatic carbon (stoichiometry), the aromatic share of a cut's carbon 0.4 × (2.2 − H/C) of its formula (a fit: 0.15 on `crude_pc05`, 0.21 on `crude_pc08`, 0.34 on `crude_pc12`). A diesel can take 121 Nm³/m³, a vacuum gas oil 170, the heavy crude's vacuum residue 268.
- Equilibrium: `y / (1 − y) = K f²`, `f` the hydrogen's fugacity from its dissolved concentration, 62 kJ per mole of hydrogen (read as cited), a half at 390 °C and 4 MPa (a fit on a recalled trend). The share that can be saturated at 345 °C: 0.56, 0.84, 0.92, 0.97, 0.99 at 2, 4, 6, 10, 15 MPa of hydrogen; at 6 MPa 0.97 at 320 °C and 0.38 at 430 °C.
- Rate: first order to the equilibrium on the hydrogenation function and in the dissolved hydrogen, 50.5 kJ/mol (read, Petras 2025); the constant a fit, 13 % of a diesel's aromatic carbon on the reference catalyst at 345 °C, 5 MPa of hydrogen and 1.67 h⁻¹ before the equilibrium's share.

| Catalyst, 345 °C | Sulfur, Nm³/m³ (per atom) | Saturation, Nm³/m³ (share of the aromatic carbon) | Total, Nm³/m³ | Rise at 400 and 1100 Nm³/m³ of gas |
|---|---|---|---|---|
| Reference texture, cobalt | 16 (3.03) | 7 (6 %) | 27 (0.27 wt%) | 24 K, 18 K |
| Reference, nickel | 18 (3.21) | 14 (12 %) | 35 (0.36 wt%) | 31 K, 24 K |
| Designed, chelated | 19 (3.40) | 49 (41 %) | 72 (0.74 wt%) | 65 K, 50 K |

Nitrogen adds 3 Nm³/m³ on each. At 375 and 405 °C the reference takes 39 Nm³/m³; the chelated catalyst 78 at 375 °C and 69 at 405 °C, where the equilibrium holds it back (0.72 and 0.49).

- The hydrogen sits inside the recalled 35 to 120 Nm³/m³ for a diesel, the cobalt catalyst just under it.
- The read anchor is a plant bed 14 K hotter near its exit than near its entrance (Petras 2025, read through a fetch that returned under half the page verbatim; catalyst, pressure and gas rate not printed). Sulfur and nitrogen alone give 13 to 17 K. **Missed:** with saturation the cobalt catalyst gives 18 K at 1100 Nm³/m³ of gas and 24 K at 400, 29 % over the anchor at the top gas rate (limit 20 %). The measured difference leaves out the heat given before the first ring, so the constant was not tuned further.

**Calibration 2: a residue's sulfur, from Alvarez and Ancheyta.** Their residue as the heavy crude's `crude_pc08` to `crude_pc12` with 5.74 wt% sulfur; one residue catalyst in place of their three (14 nm, 0.65 cm³/g, 10 wt% MoO3: a fit, theirs are not printed), with its first coke. The sulfur of a cut is bound, as one slow class that diffuses as a resin (2.6 nm): the resins and asphaltenes hold 0.2 kg of sulfur per kg of themselves, at most the cut's sulfur, 84 % of this feed's sulfur. The capacity is a fit: the twelve points' error is 1.80 at 0.05, 1.31 at 0.15, 1.29 at 0.2 and 1.25 at 0.7, so they do not tell the values from 0.15 up apart. One fitted constant: 0.0330 at 360 °C, 0.29 of the refractory group's.

| | Model, wt% at space velocities 1, 0.75, 0.5, 0.25 | Paper |
|---|---|---|
| 380 °C | 2.82, 2.57, 2.20, 1.55 | 3.78, 3.32, 2.62, 1.38 |
| 400 °C | 2.09, 1.81, 1.43, 0.82 | 2.87, 2.35, 1.62, 0.60 |
| 420 °C | 1.39, 1.12, 0.78, 0.33 | 1.92, 1.38, 0.82, 0.22 |

A factor 1.29 in the sulfur left. Without the bound class (a boiling-point decay alone) the fit is a factor 1.66 and the model removes 65 % where the paper measures 34 %.

**The bound sulfur between two reactors (K0.7).** The capacity form needs no tag of its own: a second reactor takes the sulfur that is in no part tag as bound, up to the capacity. The bed cut in two at its middle against the bed in one piece, at 400 °C on the test's own bed (its values are not the table's): 1.39, 1.13, 0.79, 0.34 wt% both ways (the worst of the twelve cases a factor 1.00). Taking every class by its fresh share after the cut instead gives 1.33, 1.08, 0.76, 0.33 (worst 1.05).

**Asphaltene conversion.** First order, carriers of 5 nm, fitted on the pilot's twelve asphaltene points: 2.98e-3 at 380 °C, 160 kJ/mol, 6.9 points of the share left off. At space velocity 1 to 0.25 the model leaves 18.2 to 14.2 wt% at 380 °C and 11.5 to 4.7 wt% at 420 °C; the paper's deepest point at 420 °C is 2.2 wt%: the model falls short at the longest contact. An asphaltene's metals leave with it (check 3).

**Calibration 3: the coke level on measured levels.** The owner (2026-12-11): "I'd assume coking is highly relevant to asphaltene". Six papers on coke were fetched and read (section 8.4). The law before them put the level in proportion to the catalyst's surface and to a ramp on the feed's asphaltenes and resins; both were fits with one read level behind them. The law now, in g of coke per 100 g of fresh catalyst (coke is 85 % carbon, read):

`level = 17.9 × (surface / 200 m²/g)^0.5 × (1 + 0.6 × the share of the reference catalyst's hydrogenation function that is missing) × feed term × (dissolved hydrogen)^-0.5 × exp(-27.1 kJ/mol / R × (1/T - 1/653 K))`, the hydrogen against its value at 12 MPa and 380 °C; three quarters of it at once, the rest with a time constant of 60 h.

The eleven measured levels (carbon on washed used catalysts, g per 100 g of fresh catalyst), with total pressure taken as the hydrogen's:

| Source | Catalyst | Feed and condition | Measured | Model | Measured per m² |
|---|---|---|---|---|---|
| Gualda and Kasztelan 1996 | Nickel-molybdenum, 115 m²/g | Safaniya atmospheric residue (7.2 wt% asphaltenes), 8 MPa, 380 °C, 240 h | 15.9 | 15.9 | 1.38 mg |
| Richardson and others 1996 | Nickel-molybdenum, 317 m²/g | Athabasca bitumen, 13.8 MPa, 430 °C, stirred reactor | 16.0 | 26.6 | 0.51 |
| Matsushita and others 2004 (Fuel 83, 1669) | Molybdenum, 150 to 200 m²/g | Kuwait atmospheric residue (3.6 wt% asphaltenes), 12 MPa, 120 h, at 360, 380, 400, 420 °C | 19.1, 21.9, 24.0, 28.1 | 18.2, 20.9, 23.9, 27.0 | 1.09 to 1.61 |
| The same | Nickel-molybdenum, 200 to 250 m²/g | The same, at 360, 380, 420 °C | 14.9, 18.0, 22.4 | 15.4, 17.7, 22.9 | 0.66 to 0.99 |
| Marafi and Stanislaus 2001 | Nickel-molybdenum, 300 m²/g | A hydrotreated atmospheric residue (1.3 wt% asphaltenes), 8 MPa, 24 h | 29.9 | 24.9 | 1.00 |
| The same | The same | Its vacuum gas oil (no asphaltenes), 8 MPa, 24 h | 21.2 | 17.0 | 0.71 |

The error of the eleven is a factor 1.19. Seven of them are one paper's, so the fit leans on it. What each term rests on:

- **The catalyst's surface.** Error of the eleven levels by form, each with its level fitted; columns are the strength of the hydrogenation term:

  | Power of the surface | 0 | 0.3 | 0.6 | 1.0 |
  |---|---|---|---|---|
  | 0 (per mass of catalyst) | 1.25 | 1.22 | 1.23 | 1.27 |
  | 0.5 | 1.28 | 1.22 | **1.19** | 1.20 |
  | 1 (per surface, the law before) | 1.40 | 1.32 | 1.28 | 1.26 |

  Per surface alone is the worst: catalysts of 115 to 317 m²/g carry 15 to 30 g of carbon per 100 g, and 0.51 to 1.61 mg per m². The levels do not tell a power of 0 from 0.5. The square root is taken; it is a fit.
- **The hydrogenation function.** Measured: the molybdenum catalyst carries 1.25 times the nickel-molybdenum one's coke at every temperature (Matsushita), and a support alone 1.8 to 2.5 times its catalyst's in a batch (Gualda; the model gives 1.41, not in the fit). The pair also differs in surface and pore size, so the term's strength and the surface's power are not separable on it. No gain is taken for a catalyst above the reference: none was measured.
- **The asphaltenes: their presence counts, their amount does not.** Measured:
  - coke is flat, 13 ± 1 wt% carbon, while the residue in the reactor's liquid goes from 8 to 32 %; it is 0.53 of that on a product with no residue, and a third with the bitumen's maltenes alone in a short batch (Richardson);
  - a vacuum gas oil with no asphaltenes carries 0.28 of the residue's coke at 1 h and 0.76 at 24 h (Marafi: 3.4 against 12 and 17.5 against 23 wt% carbon). The asphaltenes bring the coke in the first hour; the level differs by a quarter;
  - residues of 1.3, 3.6 and 7.2 wt% asphaltenes and a bitumen reach the same range of levels.

  So the feed term saturates: 0.65 with no asphaltenes (a fit between 0.53 and 0.76), 0.95 at 1.3 wt%, 0.98 at 3.6 wt%, 0.99 and 1.00 on the mod's two residues (9.2 and 25.5 wt%). Its half point, 0.2 wt%, is a fit: nothing is measured between none and 1.3 wt%. The ramp before it gave 0.30, 0.84 and 1.00, and on asphaltenes alone 0.33 and 0.38 at 1.3 and 3.6 wt%, where the measured levels are equal.
- **The asphaltenes' solubility, not in the law.** In Matsushita's runs the coke rises from 19 to 28 g per 100 g while the product's asphaltenes fall from 3 to 1 or 2 wt%. The authors tie the coke to how well the asphaltenes stay dissolved: the hydrogen-to-carbon ratio of the product's asphaltenes over that of its maltenes falls from 0.63 to 0.53 on the molybdenum catalyst (0.71 to 0.64 on the other), and coke follows it (r² 0.89 on seven points, derived). The same seven points are fitted as well by temperature and a catalyst factor, which is what the law's temperature and hydrogenation terms are; a solubility term on top would count the effect twice. It stays out of the law (plan, section 11).
- **Hydrogen.** The power 0.5 is now read: 0.44 on Gualda's batch series (2 to 15 MPa at 390 °C; 0.51 to 0.93 if the carbon of presulfiding is taken off) and 0.52 to 0.65 on Richardson's stirred reactor (6.9 to 15.2 MPa at 430 °C). Both are total pressures, and both series steepen with pressure. Not in the fit: 6.9 against 13.8 MPa measured 1.32, model 1.41; 15.2 against 13.8 MPa measured 0.80, model 0.95; 2 against 15 MPa measured 2.70, model 2.74. Nothing is measured above 15.2 MPa (check 3d).
- **Temperature.** Fitted on Matsushita's rise of 1.48 from 360 to 420 °C: 27.1 kJ/mol on the dissolved hydrogen form, an apparent 24.0 kJ/mol at one pressure; Toulhoat's model has 20.9. Gualda's batch series goes the other way (0.73 from 370 to 420 °C, model 1.38): a closed batch cleans its liquid as it heats, and it is not used. Only one continuous series stands behind the sign.
- **Time.** 0.83 of the 240 h level at 6 h, the rest in 25 to 60 h (Gualda); 0.78 at 6 h (Marafi); 0.65 at 1 h and 0.75 at 12 h (Matsushita, Fuel 83, 1031).
- **Read and not in the law** (plan, section 11): coke takes the functions unequally (after coking, toluene hydrogenation keeps 0.09 to 0.31 of its rate, thiophene desulfurisation 0.65 to 0.79, isomerisation nothing: Gualda, Table 5, read on the page; tested on the pilot in check 1 and not taken); fluorine at 5 wt% gives 3.7 times the coke at 1 h and at 2.6 wt% none (Marafi, Gualda); coke in the liquid by phase separation is a second mechanism (Wiehe's thermal model; Richardson saw particles in the liquid at 6.9 MPa while the catalyst's coke stayed on its curve).
- **Weak points of the table:** Matsushita's seven levels are taken as g per 100 g of fresh catalyst, the axis of his Fig. 5; his Table 5 prints the same values as wt% of carbon, which may mean the used catalyst. On that basis (`COKE_MATSUSHITA=used`) the level is 20.0 in place of 17.5 g per 100 g (a run before K0, whose level was 17.5), the temperature term 33 in place of 27 kJ/mol, and the error a factor 1.26; per surface is still the worst form. Marafi's basis is not stated (taken per used catalyst; per fresh catalyst its two levels are 23 and 17.5); Richardson prints no asphaltene content and runs for 6 to 15 h at 430 °C, above the fitted temperatures: the model is 1.7 times high there.
- **A vacuum gas oil (K0.4), not in the fit.** With no asphaltenes at 390 °C and 15 MPa on the reference catalyst the law gives 11.1 g of carbon per 100 g of fresh catalyst, 9.8 wt% of the used catalyst, against about 10 wt% read on a used nickel-tungsten distillate hydrocracking catalyst (US 6,106,695; limit a factor 1.5). That catalyst has acid sites and the reference has none: no term for acid sites is taken (the two reads on fluorine disagree). The surface's power and the level above 15 MPa stay fits.

**Check 3: catalyst life on residues.** Metals in four classes: free vanadium and free nickel (carriers of 1.5 nm), asphaltene vanadium and asphaltene nickel (clusters of 5 nm; sizes read). The asphaltenes hold `E a / (E a + r)` of a feed's metals (`a`, `r` the asphaltenes and resins; `E` 1.26, fitted on the pilot's vanadium points). A free metal reacts first order on its own constant: free vanadium 3.43e-2 at 380 °C (fitted on the plant's life), free nickel 0.06 of it (fitted on the pilot's nickel points), 125.5 kJ/mol (read). An asphaltene metal leaves only as its asphaltene converts (calibration 2), and is laid down where it converts. The deposit is sulfide at 0.615 cm³ per g of metal (read). Each slice of the bed keeps the share of the pellet its slowest class reached at the start as its pore-mouth layer; the deposit narrows that layer's pores. Deposit and coke never exceed the pore volume (asserted). Coke: the level of calibration 3, three quarters of it at once. The sulfur's sites are lost in proportion to the open pore volume the metals' deposit fills, in the whole pellet (before 2026-12-12 in the pore-mouth layer only, and a catalyst with macropores kept a third of its sulfur removal with its pores full). Three ends of a run are printed: at one temperature the metals' (removal at 38 % of its start, Newson's criterion) and the sulfur's (removal at half its start); and the end of a run held at one product sulfur, where the temperature is raised every 100 h to hold it and the run ends when the limit of 420 °C (a fit) cannot.

(a) Newson's cases, on the medium crude's atmospheric residue (2.76 wt% sulfur, 126 mg/kg of metals; his has 4 wt% and 100). The asphaltenes hold 46 % of this feed's metals. Fitted on his numbers at the start of a run: the temperature for 75 % of the sulfur (375 °C), the bound sulfur's carrier for his effective diffusivity (2.6 nm for 5e-7 cm²/s). Free vanadium's constant is fitted on the one measured life he quotes (a plant at space velocity 0.5, held at one product sulfur). With it the start removes 48 % of the metals, where his model's case has 60 %. Beside it, his own picture: one lump of carriers of 4.4 nm (3.5e-8 cm²/s in this law; his 7e-8). Newson's are his model's results.

| | At one product sulfur (75 % removed, from the start temperature to 420 °C) | At one temperature: the metals' end, the sulfur's end | One lump of 4.4 nm: the metals' end | Newson |
|---|---|---|---|---|
| Effectiveness of the metals | free 0.74 and 0.98, asphaltene 0.22 | | 0.09 | 0.2 |
| Effectiveness of the sulfur | 0.65 | | | 0.6 |
| The plant: space velocity 0.5 | 4800 h from 346 °C (fitted), 22 g of metal per 100 g | beyond 12 000 h, 9800 h (at 346 °C) | 700 h | measured 4500 to 5000 h; his model 3500 h |
| Standard catalyst (8 nm, 0.5 cm³/g, 1.6 mm sphere), space velocity 1.0 | 1400 h from 375 °C | 4580 h, 3400 h | 140 h; the sulfur's end never | 600 h |
| Mean pore 13 nm, 0.7 cm³/g | 3200 h from 375 °C: 2.29 times the standard | beyond 6000 h, beyond 6000 h | 1340 h | 1300 h, his model 2.2 times the standard; about twice in practice |
| Half the diameter | 2300 h from 366 °C: 1.64 times | 5560 h, 4000 h | 240 h | twice the standard (on another residue); Tamm measured 1.7 |
| 15 % macropores | 1900 h from 370 °C: 1.36 times | beyond 6000 h, 5100 h | 4300 h; the sulfur's 3500 h | 1.3 times the standard (on another residue) |

The four classes meet the plant's life by their fit, and held at one product sulfur they order the cases as Newson's model and practice do: 2.29, 1.64 and 1.36 times the standard against about 2, 1.7 and 1.3. At one temperature the lives are longer and the metals' end is not the one that comes first. The one lump ends the plant's case at 700 h, a seventh of its life, and its sulfur never falls to half (with macropores it ends at 3500 h): it is not used.

**The pilot's nickel and vanadium** (calibration 2's residue; only the enrichment and nickel's factor are fitted on it). The asphaltenes hold 58 % of this feed's metals. At 380 to 420 °C and space velocity 1 to 0.25 the model removes 15 to 75 % of the nickel and 46 to 88 % of the vanadium, where the paper measures 13 to 88 and 40 to 95 %: 9 points of removal off for nickel and 6 for vanadium (limit 15). The model is flatter against contact time: at 0.25 h⁻¹ it removes less than measured at every temperature. **Outside a read:** free nickel's constant is 0.06 of free vanadium's, where vanadium is cited as 3 to 5 times as reactive (0.2 to 0.33). **Missed against a second measurement:** on the standard catalyst of (a) the start removes 21 % of the nickel and 58 % of the vanadium, a ratio of 0.36; Tamm measured 42 % and 58 % in one test on another residue (0.72; its space velocity is not printed). Nickel leaves at half the measured rate on a residue with few asphaltenes; the factor rests on this one pilot, whose catalysts are not printed. Their plant case (380 °C, 0.25 h⁻¹, wetted whole), the model against their simulation: sulfur 93 against 88 % removed, nickel 65 against 65, vanadium 82 against 85, asphaltenes 68 against 59.

(b) Four designs on the heavy crude's vacuum residue (`crude_pc10` to `crude_pc12`: 4.94 wt% sulfur, 110 mg/kg nickel, 293 mg/kg vanadium, 25.5 wt% asphaltenes), 400 °C, 15 MPa, 0.8 h⁻¹, at one temperature. Sulfur / metals removed:

| Catalyst | Start | At 500 h | At 1000 h | The sulfur's end | The metals' end | Metals held, g per 100 g |
|---|---|---|---|---|---|---|
| A: 12 nm, 0.613 cm³/g, 204 m²/g, 15 wt% MoO3, 1.3 mm | 82 / 71 % | 72 / 55 | 63 / 43 | 1500 h | 1660 h | 47 |
| B: 22 nm, 0.70 cm³/g, 127 m²/g, 6 wt% MoO3, 1.3 mm | 60 / 56 % | 51 / 50 | 45 / 46 | 2100 h | 2860 h | 74 |
| C: as B with 30 % macropores, 0.90 cm³/g | 56 / 53 % | 45 / 46 | 38 / 42 | 1700 h | 4140 h | 114 (pores full) |
| D: as A, 2.5 mm | 76 / 60 % | 66 / 44 | 50 / 32 | 1200 h | 1280 h | 31 |

- The textures of A and B are the two read catalysts of Chen 2022.
- The slowest class reaches 59 % of A's pellet at the start (34 % for D), 90 % of B's and 93 % of C's.
- A catalyst of this feed alone lasts weeks: 403 mg/kg of metals at this space velocity lay 5 g per 100 g of catalyst every 100 h. A guard bed is what a plant uses, and what the zones of the reactor allow.

The same four held at one product sulfur (60 % removed, each from its own start temperature to 420 °C): A from 369 °C ends at 1600 h with 52 g of metals per 100 g; B from 400 °C at 700 h with 69 g; C from 406 °C at 400 h with 110 g; D from 376 °C at 1200 h with 34 g. Judged on product sulfur alone the active small-pore catalyst runs longest, because it starts 30 K lower; the wide-pore designs take up more metal in less time. A guard bed is judged on the metals it holds, not on its product sulfur. A run's end is asserted at the temperature limit.

(c) The order of A and B against the metals' carriers (the same constant). The sulfur's end / the metals' end, metals held:

| Carriers | A | B |
|---|---|---|
| The feed's classes (above) | 1500 / 1660 h, 47 g | 2100 / 2860 h, 74 g |
| 0.67 free at 1.5 nm, 0.33 in clusters of 5 nm (the read split) | 600 / 760 h, 33 g | 1100 / 1300 h, 64 g |
| One class of 2 nm | 700 / 860 h, 43 g | 1100 / 1400 h, 71 g |
| One lump of 4.4 nm | beyond 8000 / 300 h, 15 g | beyond 8000 / 1020 h, 50 g |

A's metals end 1.6 to 3.4 times sooner than B's in every row, and A's sulfur 1.4 to 1.8 times sooner in the three rows that hold a small carrier (the sulfur's end is judged every 100 h). With the one lump neither sulfur ends: at 2000 h A still removes 69 % and B 30 %.

**Check 3d: hydrogen against coke.** The owner (2026-12-11): "Higher H2 pressure leads to less coking, check if your model says that." It did not: the law check's coke level followed the catalyst's surface and the feed only. Now the level falls as the dissolved hydrogen to the power 0.5, read on two measured series (calibration 3), and the sites the coke covers are counted against the level at the reference condition, so less coke is also less loss of activity. Designs A and B of (b) at 400 °C:

| Hydrogen | A: coke level | A: sulfur removed at the start | A: metals' end, sulfur's end | B: coke level | B: sulfur removed at the start | B: metals' end, sulfur's end |
|---|---|---|---|---|---|---|
| 7 MPa | 26.9 wt% | 78 % | 1560 h, 1300 h | 28.8 wt% | 53 % | 2680 h, 1600 h |
| 10 MPa | 22.5 | 81 % | 1620, 1400 | 24.1 | 58 % | 2780, 1900 |
| 13.5 MPa | 19.4 | 82 % | 1660, 1500 | 20.8 | 60 % | 2860, 2100 |
| 20 MPa | 15.9 | 83 % | 1700, 1600 | 17.1 | 62 % | 2940, 2300 |

- More hydrogen gives less coke, more removal at the start (part of the gain is the sulfur law's own hydrogen term), a metals' end about 10 % later and a sulfur's end 23 to 44 % later from 7 to 20 MPa, at one temperature.
- Tamm measured, at 16 against 12 MPa, less early loss and an end of run 10 % earlier (section 8.1). The model has the first and not the second.
- The level against its value at 12 MPa, at 7, 10, 13.5 and 20 MPa: the power law 1.31, 1.10, 0.94, 0.77; Richardson's own fitted curve 1.22, 1.10, 0.91, 0.40. They agree where coke was measured, to 15.2 MPa. At 20 MPa they differ twofold and neither is measured.

**Check 3 against measured ageing** (the second set of papers; nothing is fitted on them). Newson's four cases at 375 °C:

| Case | Metals' deposit, mean over peak, at the start | Metals' activity at half its start | Sulfur's activity then | Sulfur's removal at half its start |
|---|---|---|---|---|
| Standard, 8 nm, 1.6 mm | 0.54 | 3800 h | 0.20 of its start | 3400 h |
| 13 nm | 0.86 | 6000 h | 0.42 | beyond 6000 h |
| 15 % macropores | 0.80 | 4600 h | 0.36 | 5100 h |
| Half the diameter, 0.8 mm | 0.71 | 4500 h | 0.17 | 4000 h |

- **How deep the metals go: missed.** Tamm measured vanadium's mean over peak as 0.20 on a 1.6 mm extrudate and 0.38 on a 0.8 mm one; the model gives 0.54 and 0.71 (limit 0.1): the deposit goes deeper than measured. Pores 1.4 times wider: 0.15 to 0.20 measured; 1.6 times wider gives 0.54 to 0.86 in the model, the same direction and stronger. A free vanadium constant high enough for the profile ends the plant's run at 1800 h.
- **Particle size against life: agrees at one product sulfur.** Tamm's smaller particle ran 1.7 times longer at one product sulfur, and no longer under a temperature limit of 410 °C. The model's run at one product sulfur: 1.64 times (2300 against 1400 h). At one temperature its sulfur's end is 1.18 times longer (4000 against 3400 h) and its metals' end 1.21 times (5560 against 4580 h).
- **The end of a run (Dautzenberg).** In 23 measured runs the sulfur activity starts its fast fall when the vanadium activity is at 0.5 of its start (0.38 to 0.6). In the model, when the metals' activity is at half, the sulfur's is at 0.20 of its start on the standard catalyst, 0.17 on half the diameter, 0.36 with macropores and 0.42 with pores of 13 nm. **Missed on the standard catalyst and the smaller particle:** 0.20 and 0.17 are under the limit of 0.25 (to 0.75); by the time the metals' activity is at half, the sulfur's has fallen further than the measured runs show.
- **Capacity.** 22 to 114 g of metal per 100 g in the model's cases (the plant's case at its last mark, design C with its pores full); design A, a one-mode catalyst, holds 47 g. Read: 10 for a one-mode desulfurisation catalyst and up to 100 for one with macropores (Toulhoat), 116 to 200 claimed in a patent.

**Check 4: hydrocracking.** Stangeland's kernel on the twelve cuts, the product shares integrated over each cut's boiling range, butanes and pentanes as the two lightest products. The carbon balance of each cracking step fixes the hydrogen taken.

(a) Once through, medium crude vacuum gas oil (`crude_pc08`, `crude_pc09`, 12.09 wt% hydrogen), three parameter sets read off Stangeland's Fig. 10 by eye. At 90 % conversion:

| Set | Butanes and pentanes | Naphtha (`pc01` to `pc03`) | Middle distillate (`pc04` to `pc07`) | Hydrogen taken | Rise without quench |
|---|---|---|---|---|---|
| `A` 0.6, `B` 0, `C` 0.8 | 8.6 wt% | 41.0 | 40.7 | 2.25 wt% of feed, 232 Nm³/m³ | 102 K |
| `A` 0.6, `B` −1.5, `C` 1.5 (a paraffinic feed, second stage) | 13.4 | 46.5 | 30.3 | 2.62 wt%, 270 Nm³/m³ | 119 K |
| `A` 1.0, `B` 0.5, `C` 0.5 (a denitrification catalyst) | 3.7 | 30.9 | 55.6 | 1.82 wt%, 188 Nm³/m³ | 82 K |

At 60 % conversion the first set takes 1.21 wt% (125 Nm³/m³, 55 K), at 30 % 0.55 wt% (25 K). The feed's sulfur adds 0.51 wt% and its nitrogen 0.14 wt%. A rise of 100 K needs four to five beds at 20 to 25 K each: the quench is not optional.

(b) Mohanty's plant with its printed set, to extinction above `crude_pc07` (a cut point of 657 K; the plant's is 643 K). Its feed lies on `crude_pc06` to `crude_pc10` at 922 kg/m³ (the plant's 892).

| | Diesel | Jet fuel | Naphtha | Butanes and lighter | Hydrogen, wt% of feed |
|---|---|---|---|---|---|
| Plant | 50.5 | 29.4 | 15.8 | 4.5 | 2.29, about 1.93 without sulfur and nitrogen |
| Model, 40 % converted per pass | 54.8 | 29.6 | 13.0 | 2.5 | 1.57 |
| Model, 60 % per pass | 45.6 | 31.1 | 19.1 | 4.1 | 1.84 |
| Model, 80 % per pass | 32.6 | 30.3 | 30.0 | 7.1 | 2.27 |

The model's hydrogen is 5 to 19 % under the plant's 1.93 at 40 to 60 % per pass. The plant's conversion per pass is not printed. With the paper's rate constant, 60 % per pass needs 1.9 kg of oil per kg of catalyst per hour at 680 K; the plant runs near 1.5 to 1.9 at 661 to 693 K (derived from its volumes).

Check 4c fits the kernel on read product splits of three acid supports, inside the kernel's range (`B` from −2 to 1; outside it a cut's share is negative, and the script now refuses that). Gas / naphtha / kerosene / gas oil of the converted oil: 50 % zeolite Y 4 / 35 / 34 / 28 against 4 / 34 / 36 / 27 read (`A` 1.0, `B` −0.5, `C` 1.0); amorphous silica-alumina 80.7 % middle distillate against 88.7 % read, at the range's end (`B` 1.0); 50 % zeolite beta 7 / 53 / 27 / 13 against 10 / 57 / 24 / 9, at the other end (`B` −2). The composition plan's section 3.8 holds the reads.

Nitrogen on the acid function (K0.5): the rate is slowed by `1 / (1 + K N)`, `N` the organic nitrogen in mg/kg, `K` 0.6 per mg/kg (a fit on Kobayashi 2007, Fig. 5, read): 0.77, 0.45, 0.17 and 0.09 of the rate at 0.5, 2, 8 and 16 mg/kg against 0.63, 0.46, 0.22 and 0.09 read. Ammonia's nitrogen counts a tenth (read there: adsorption constants 0.048 against 0.51 per kPa).

**Check 5: particle size** (the designed chelated catalyst on diesel at 345 °C). 0.8 / 1.3 / 2.5 / 5 mm: effectiveness 0.92 / 0.83 / 0.64 / 0.40, sulfur left 4 / 5 / 8 / 32 mg/kg, liquid-only Ergun 23.4 / 10.5 / 3.9 / 1.5 mbar/m.

**Check 6: scale** (the same, 1.67 h⁻¹, 400 Nm³/m³; the bed height sets the mass fluxes).

| Bed | Liquid, gas flux kg/m² s | Pressure drop | Liquid saturation | Wetting | Sulfur left |
|---|---|---|---|---|---|
| 1 m | 0.40, 0.025 | 24 mbar/m | 0.41 | 0.53 | 62 mg/kg |
| 2 m | 0.81, 0.050 | 37 mbar/m | 0.43 | 0.68 | 27 |
| 6 m | 2.42, 0.150 | 75 mbar/m | 0.46 | 1.00 | 5 |
| 12 m | 4.84, 0.300 | 120 mbar/m, 1.44 bar | 0.49 | 1.00 | 5 |
| 24 m | 9.67, 0.601 | 197 mbar/m, 4.72 bar | 0.51 | 1.00 | 5 |

What the script leaves out, and the build does not: the vaporised part of the oil (the engine's flash gives it), the temperature profile along the bed (check 2b gives the adiabatic rise only), the removal of nitrogen, the coupling of the checks.

**Check 7: composition.** Sweeps of one ingredient at a time on the diesel of check 2, and three read recipes: [CATALYST_COMPOSITION_PLAN.md](CATALYST_COMPOSITION_PLAN.md), section 7. In short, at 345 °C and 6 MPa: 6, 14 and 22 wt% MoO3 leave 1109, 336 and 111 mg/kg and more molybdenum than one layer adds nothing on a standard preparation; no promoter leaves 819 mg/kg and the best ratio 194; cobalt in place of nickel leaves 330; a chelated preparation 11; 4 wt% P2O5 59. A support of 6 nm removes 40 % of a residue's metals at the start of a run, 10 nm 74 % and 14 nm 87 %.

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

## 8. The fetched papers

The owner fetched these on 2026-12-11. Every DOI was checked against its Crossref record (authors, journal, volume, first page, year).

| # | Paper | What it gave |
|---|---|---|
| 1 | Stangeland 1974, Ind. Eng. Chem. Process Des. Dev. 13 (1), 71, [doi 10.1021/i260049a013](https://doi.org/10.1021/i260049a013) | The hydrocracking kernel's equations. No table of its parameters |
| 2 | Mohanty, Saraf and Kunzru 1991, Fuel Process. Technol. 29, 1, [doi 10.1016/0378-3820(91)90013-3](https://doi.org/10.1016/0378-3820(91)90013-3) | A printed parameter set, the absolute rate with its energy, the heat per hydrogen, a plant's yields and hydrogen |
| 3 | Ma, Sakanishi and Mochida 1994, Ind. Eng. Chem. Res. 33, 218, [doi 10.1021/ie00026a007](https://doi.org/10.1021/ie00026a007) | Absolute constants of the four sulfur groups and of 50 compounds, two commercial catalysts' textures. No energies |
| 4 | Korsten and Hoffmann 1996, AIChE J. 42, 1350, [doi 10.1002/aic.690420515](https://doi.org/10.1002/aic.690420515) | The rate form and its own constants, the pilot's measured points, its wetting fit. Not the reproduction's constants, no texture |
| 5 | Sánchez, Rodríguez and Ancheyta 2005, Ind. Eng. Chem. Res. 44, 9409, [doi 10.1021/ie050202+](https://doi.org/10.1021/ie050202+) | Ten constants of a five-lump residue conversion with their energies |
| 6 | Alvarez and Ancheyta 2008, Appl. Catal. A 351, 148, [doi 10.1016/j.apcata.2008.09.010](https://doi.org/10.1016/j.apcata.2008.09.010) | Residue constants for seven reactions, 72 measured points, a plant against the pilot. No catalyst properties, no deactivation |
| 7 | Chantong and Massoth 1983, AIChE J. 29, 725, [doi 10.1002/aic.690290505](https://doi.org/10.1002/aic.690290505) | The hindrance law and the tortuosity, measured on aluminas |
| 8 | Larachi, Laurent, Midoux and Wild 1991, Chem. Eng. Sci. 46, 1233, [doi 10.1016/0009-2509(91)85051-X](https://doi.org/10.1016/0009-2509(91)85051-X) | Pressure drop and saturation, with the corrected `κ` and the ranges |
| 9 | Al-Dahhan and Dudukovic 1995, Chem. Eng. Sci. 50, 2377, [doi 10.1016/0009-2509(95)00092-J](https://doi.org/10.1016/0009-2509(95)00092-J) | The wetting law with its groups' definitions |
| 10 | Matsushita, Hauser, Marafi, Koide and Stanislaus 2004, Fuel 83, 1031, [doi 10.1016/j.fuel.2003.10.015](https://doi.org/10.1016/j.fuel.2003.10.015) | The first coke against time at one condition |
| 11 | Newson 1975, Ind. Eng. Chem. Process Des. Dev. 14, 27, [doi 10.1021/i260053a005](https://doi.org/10.1021/i260053a005) | The pore-plugging model: deposit density, effectiveness, lives against texture |

What they did not hold, settled since as fits or stated limits (plan, section 11): the hydrogen order above 10 MPa in an equilibrium model; measured lives of catalysts with macropores; the kernel's parameters for a catalyst type as numbers; the energies of the sulfur classes on a clean measurement.

### 8.1 The second set

The owner fetched twelve more on 2026-12-11, from the list made after "what else need downloading?". Four subagents transcribed eleven; the main thread read the nitrogen paper, and checked on the pages the numbers that went into the law check (Vanrysselberghe's Table 3, Girgis and Gates' Fig. 7, Tamm's Figs. 5 to 9 and 14, Dautzenberg's Fig. 4).

| # | Paper | What it gave | What it did not hold |
|---|---|---|---|
| 12 | Tamm, Harnsberger and Bridge 1981, Ind. Eng. Chem. Process Des. Dev. 20, 262, [doi 10.1021/i200013a014](https://doi.org/10.1021/i200013a014) | Vanadium and nickel profiles in spent pellets: the deposit's mean over its peak is 0.15 to 0.48 by temperature, pressure, feed, pore size and particle size; nickel goes deeper (diffusivity ratio 0.59); a particle of half the size ran 1.7 times longer; two mechanisms (surface poisoning early, a plugging wave at the end) | Absolute hours, metal held at the end, the catalysts' textures |
| 13 | Dautzenberg and others 1978, ACS Symp. Ser. 65, 254, [doi 10.1021/bk-1978-0065.ch021](https://doi.org/10.1021/bk-1978-0065.ch021) | The pore-mouth model; in 23 runs the sulfur activity starts its fast fall when the vanadium activity is at 0.5 of its start (0.38 to 0.6) | Values of its constants; life against texture |
| 14 | Toulhoat and others 2005, Catal. Today 109, 135, [doi 10.1016/j.cattod.2005.08.023](https://doi.org/10.1016/j.cattod.2005.08.023) | A demetallation catalyst with macropores holds up to 100 g of metal per 100 g, a one-mode desulfurisation catalyst 10; hindrance `(1 − λ)^4`; a bed's cycle is longest with 40 % of demetallation catalyst | Nickel and vanadium apart; the carriers' sizes |
| 15 | Vanrysselberghe, Le Gall and Froment 1998, Ind. Eng. Chem. Res. 37, 1235, [doi 10.1021/ie970533p](https://doi.org/10.1021/ie970533p) | Two kinds of sites on cobalt-molybdenum. At 573 K the direct sites take dibenzothiophene, 4-methyl and 4,6-dimethyl as 1 : 0.18 : 0.020, the hydrogenation sites as 1 : 6.3 : 7.4 (rate times adsorption constants, derived from Table 3). Direct-route energies 133 and 106 kJ/mol | The hydrogen and hydrogen sulfide constants (they are in the 1996 paper), so no route share and no hydrogen dependence can be computed. No hydrogen sulfide was fed |
| 16 | Kabe, Ishihara and Tajima 1992, Ind. Eng. Chem. Res. 31, 1577, [doi 10.1021/ie00006a023](https://doi.org/10.1021/ie00006a023) | Product sulfur of a gas oil at 350 to 390 °C; the hindered compounds' conversions | Rate constants and energies. The fetch list said it had them: wrong |
| 17 | Girgis and Gates 1991, Ind. Eng. Chem. Res. 30, 2021, [doi 10.1021/ie00057a001](https://doi.org/10.1021/ie00057a001) | Dibenzothiophene on cobalt-molybdenum at 300 °C: direct 2.8e-5 against 4.2e-8 L/(g s) by hydrogenation; on nickel-molybdenum the direct route is only 2.5 times the other. Hindered compounds at 1/11 to 1/15 of dibenzothiophene. Adsorption on the sulfide: organic nitrogen two orders above aromatics, sulfur compounds and hydrogen sulfide; ammonia under organic nitrogen. Ring saturation is equilibrium limited; its hydrogen order is near the stoichiometric number, the direct route's near zero | A comparison of the three pairs in numbers |
| 18 | Topsøe 2007, Appl. Catal. A 322, 3, [doi 10.1016/j.apcata.2007.01.002](https://doi.org/10.1016/j.apcata.2007.01.002) | What makes the type II phase (hot sulfiding, chelating agents, weak supports); hydrogenation on the brim sites, which hydrogen sulfide does not poison and basic nitrogen does | Any factor of type II over type I. The fetch list said it had one: wrong |
| 19 | Ward 1993, Fuel Process. Technol. 35, 55, [doi 10.1016/0378-3820(93)90085-I](https://doi.org/10.1016/0378-3820(93)90085-I) | Amorphous against zeolite: 22 K more temperature, 75.9 against 70.3 vol% middle distillate; 40 to 80 % zeolite: 7 K; unit cell 24.55 against 24.33 Å: gas 9.1 against 7.1 wt%, 74 against 65 vol% diesel at one activity; ageing rates | Metal loadings; ammonia and hydrogen sulfide in numbers. Its Fig. 13 and its text disagree |
| 20 | Mendes and others 2020, Catal. Sci. Technol. 10, 5136, [doi 10.1039/D0CY00568A](https://doi.org/10.1039/D0CY00568A) | Platinum on zeolite Y against nickel-molybdenum sulfide beside it, on hexadecane: ammonia at 3.8 kPa blocks 99.4 to 99.8 % of the acid sites and raises the apparent energy by 100 kJ/mol; a balanced catalyst needs 0.02 platinum atoms per acid site, or about 1300 sulfide metal atoms per free acid site | Product cuts (in its supplement); a series in ammonia pressure |
| 21 | Kobayashi, Togawa and Ishida 2007, J. Jpn. Pet. Inst. 50, 44, [doi 10.1627/jpi.50.44](https://doi.org/10.1627/jpi.50.44) | Nitrogen at 0.5 to 16 mg/kg on three amorphous nickel-tungsten catalysts: the rate, the temperature and the product split; ammonia against carbazole on a catalyst with zeolite | |
| 22 | Stangeland and Kittrell 1972, Ind. Eng. Chem. Process Des. Dev. 11, 15, [doi 10.1021/i260041a004](https://doi.org/10.1021/i260041a004) | A three-lump jet fuel model; cracking first order in hydrogen pressure | Anything on the 1974 kernel's A, B or C. The fetch list said it had their values: wrong. Its table and its text disagree |
| 23 | Faraji, Sadighi and Mazaheri 2017, Int. J. Chem. React. Eng. 16, [doi 10.1515/ijcre-2017-0030](https://doi.org/10.1515/ijcre-2017-0030) | Three commercial catalysts on one vacuum gas oil at 395 °C: the zeolite one converts 80 % with 39 % naphtha, the two amorphous ones 28 and 36 % with 2 to 4 % naphtha | A like-for-like test: the zeolite catalyst ran behind a guard bed, the others took the feed's nitrogen |

What the second set changed in the law check and the design:

- **Catalyst life (checks 3a).** Nothing is fitted on them; the model is printed against the measurements. It agrees on the gain of a smaller particle at one product sulfur (1.64 against 1.7); the deposit goes deeper than measured, and on the standard catalyst the sulfur has fallen further than in Dautzenberg's runs when the metals' activity is at half (section 6).
- **The sulfur's routes.** The shares of each class by route stay a fit. The reads bracket it: on cobalt dibenzothiophene runs direct by more than 99 %, on nickel by 71 %; the hindered compounds lose the direct route 5 to 50 times and gain on the hydrogenation sites.
- **Hydrogen sulfide by route.** The kinetic model for cobalt puts it on the direct route alone. Two measured comparisons on commercial catalysts show it on both routes, more on nickel (Nakamura 2005: with 1 % in the feed nickel keeps 0.30 of its rate on dibenzothiophene and 0.34 on the dimethyl compound, cobalt 0.52 and 0.68; Ma 1994's rows with hydrogen sulfide). The law keeps one term per pair, cobalt's constant 0.6 of nickel's.
- **Hydrogen above 10 MPa.** Not settled by the 1996 paper (section 8.2); repaired by a form in dissolved-concentration terms (check 1).
- **Energies of the sulfur classes.** Still one fitted energy. The reads now span 62 to 133 kJ/mol for the hindered and refractory classes.
- **The type II factor.** No number from Topsøe. The factors stay those read from Hensen and Rinaldi (composition plan 3.6). Topsøe's group places the hydrogenation sites on the top slab only, so the layers a chelated preparation keeps above the first add sites of the direct route only (check 7: Rinaldi's 2.5 on dibenzothiophene, the model 2.4; 3 on a hydrogenation-route reaction).
- **Hydrocracking.** Activity against zeolite share confirmed by a second source; nitrogen on amorphous catalysts is now a read law; the kernel's parameters stay fits on product splits.

Papers that would settle what is left, each checked on Crossref. The owner fetched items 1 to 3 and Yao and others 2012 the same day (section 8.2):

1. Vanrysselberghe and Froment 1996, Ind. Eng. Chem. Res. 35, 3311, [doi 10.1021/ie960099b](https://doi.org/10.1021/ie960099b): the hydrogen and hydrogen sulfide adsorption constants and dibenzothiophene's energies. It completes paper 15.
2. Egorova and Prins 2004, J. Catal. 225, 417, [doi 10.1016/j.jcat.2004.05.002](https://doi.org/10.1016/j.jcat.2004.05.002). Read since (section 8.2).
3. Niquille-Röthlisberger and Prins 2006, J. Catal. 242, 207, [doi 10.1016/j.jcat.2006.06.009](https://doi.org/10.1016/j.jcat.2006.06.009). Read since (section 8.2).
4. From the composition reading, each refused by the page reader: Yao and others 2012, Catal. Sci. Technol. 2, 1925, [doi 10.1039/c2cy20042b](https://doi.org/10.1039/c2cy20042b) (fluorine and boron on nickel-molybdenum; read since, section 8.2); González-Cortés and others 2015, Appl. Petrochem. Res. 5, 181, [doi 10.1007/s13203-015-0097-y](https://doi.org/10.1007/s13203-015-0097-y) (citric acid on high-loading cobalt-molybdenum, sulfur and nitrogen removal); Li and others 2015, Appl. Petrochem. Res. 5, 405, [doi 10.1007/s13203-015-0124-z](https://doi.org/10.1007/s13203-015-0124-z) (cobalt-molybdenum-phosphorus on dibenzothiophene). The last two are open access.

### 8.2 The third set

Four more, fetched on 2026-12-11. The main thread read Vanrysselberghe and Froment 1996 in full and Egorova and Prins' Tables 1 and 2 on the pages; two subagents transcribed the rest.

| # | Paper | What it gave | What it did not hold |
|---|---|---|---|
| 24 | Vanrysselberghe and Froment 1996, Ind. Eng. Chem. Res. 35, 3311, [doi 10.1021/ie960099b](https://doi.org/10.1021/ie960099b) | The rate equations of both routes for dibenzothiophene on cobalt-molybdenum with every constant: hydrogen adsorbs on both kinds of site, hydrogen sulfide on the direct sites only. At 573 K and low concentrations its constants give a direct share of 0.997, as Houalla's network does | A repair of the gap above 10 MPa. The review said it would settle that: it does not. Its range is 513 to 573 K and 5 to 8 MPa, and its terms do not carry to 643 K (check 1) |
| 25 | Egorova and Prins 2004, J. Catal. 225, 417, [doi 10.1016/j.jcat.2004.05.002](https://doi.org/10.1016/j.jcat.2004.05.002) | Both routes' constants for dibenzothiophene and 4,6-dimethyldibenzothiophene on nickel-molybdenum, cobalt-molybdenum and molybdenum alone at four hydrogen sulfide pressures (340 °C, 4.8 MPa) | Hydrogen pressure, temperature, nitrogen |
| 26 | Niquille-Röthlisberger and Prins 2006, J. Catal. 242, 207, [doi 10.1016/j.jcat.2006.06.009](https://doi.org/10.1016/j.jcat.2006.06.009) | The same two compounds on 0.5 wt% platinum, palladium and their alloy on alumina (300 °C, 5 MPa), by route, with dispersions | A hydrogen sulfide series; a run at the sulfides' conditions (40 K colder, another solvent) |
| 27 | Yao and others 2012, Catal. Sci. Technol. 2, 1925, [doi 10.1039/c2cy20042b](https://doi.org/10.1039/c2cy20042b) | Three nickel-molybdenum catalysts with fluorine and boron raised together (3.5 to 7 wt% F, 0.56 to 1.12 wt% B) on a light cycle oil: texture, acidity, sulfur and nitrogen removal | A catalyst without the additives, or with one of them: no gain over an additive-free catalyst can be read |

What it changed:

- **Routes on each pair (Egorova).** The direct share of dibenzothiophene is 0.88 to 0.68 on nickel-molybdenum as hydrogen sulfide rises to 100 kPa, 0.92 to 0.70 on cobalt-molybdenum, 0.76 to 0.38 on molybdenum alone; of the dimethyl compound 0.40 to 0.25, 0.38 to 0.11 and 0.22 to 0.14. The model's 0.85 (easy) and 0.30 (refractory) on nickel sit inside these.
- **Nickel against cobalt (Egorova).** Total rate 1.6 to 2.5 times on dibenzothiophene up to 10 kPa and 1.1 to 1.25 above; on the dimethyl compound 1.25 falling to 0.89, cobalt ahead above about 30 kPa. With Ma and Nakamura that makes three measured sets; the model's 1.08 and 1.54 at low hydrogen sulfide lie inside them.
- **The promoter by route (Egorova).** Over molybdenum alone the promoters raise dibenzothiophene's rate 9.3 times (nickel) and 5.7 times (cobalt), the dimethyl compound's only 2.2 and 1.8 times. The model's promoter acts by route (the unpromoted sulfide keeps 0.07 of the direct route and 0.68 of the hydrogenation route): it lifts the easy class 6.2 times and the refractory class 2.0 (calibration 1).
- **Hydrogen sulfide by route.** Check 1 above.
- **Noble metals (Niquille).** Per gram of catalyst at 300 °C, 0.5 wt% platinum, palladium and the alloy give 1.4, 2.9 and 4.2 times the dimethyl compound's rate on nickel-molybdenum at 340 °C, 85 to 99 % of it by hydrogenation, and 0.2 to 0.5 times dibenzothiophene's. The alloy turns over 46 per site where platinum gives 18 and palladium 22. The ratio is across 40 K and two solvents, so it is a level, not a constant.
- **Fluorine and boron (Yao).** They stay fits. Read: from 3.5 to 7 wt% fluorine the surface falls from 171 to 99 m²/g, the acidity doubles at 5 wt% and collapses at 7, sulfur removal is best at 5 wt% (1.16 times the lowest content) and nitrogen removal falls throughout (0.92, 0.86).

Not read: González-Cortés and others 2015 and Li and others 2015 (both open access; the page reader was refused).

### 8.3 The fourth set

Two papers on hydrogen solubility, fetched on 2026-12-11 after the law was put in dissolved-concentration terms. A subagent transcribed them; the main thread read Cai's Fig. 5, Table 1 and its statement on linearity on the pages.

| # | Paper | What it gave | What it did not hold |
|---|---|---|---|
| 28 | Lal, Otto and Mather 1999, Fuel 78, 1437, [doi 10.1016/S0016-2361(99)00071-X](https://doi.org/10.1016/S0016-2361(99)00071-X) | Hydrogen in Athabasca bitumen at 50 to 300 °C up to 24.8 MPa: linear in pressure (the ratio to pressure moves by under 6 % from 2 to 25 MPa); a Henry's constant against temperature | Anything above 300 °C |
| 29 | Cai, Shaw and Chung 2001, Fuel 80, 1055, [doi 10.1016/S0016-2361(00)00171-X](https://doi.org/10.1016/S0016-2361(00)00171-X) | Hydrogen in a light and a heavy gas oil, an atmospheric residue and vacuum bottoms at 80 to 380 °C up to 12 MPa: linear in pressure within the measurement's error; coefficients in mol per kg per MPa | A table of the raw points; reliable values for the two heaviest oils above 330 °C (they react) |

Against Korsten and Hoffmann's correlation (derived by the subagent, by hand; the bitumen's density at 20 °C is taken from its specific gravity):

| Oil, density at 20 °C | Measured over correlation |
|---|---|
| Light gas oil, 0.892 | 0.81 at 80 °C rising to 1.13 at 330 °C and 1.17 at 380 °C |
| Atmospheric residue, 0.922 | 0.87 at 80 °C, 0.98 at 330 °C, 1.04 at 380 °C |
| Heavy gas oil, 0.973 | 0.57 at 80 °C, 0.93 at 250 °C |
| Vacuum bottoms, 1.05 | 1.01 to 1.19 at 130 to 250 °C |
| Whole bitumen, 1.005 (Lal) | 0.71 to 0.88 at 50 to 300 °C |

- The correlation's linearity holds as far as it was measured, to 25 MPa.
- Its size is within 20 % for a gas oil and an atmospheric residue at reactor temperatures. On the heaviest oils the two papers disagree by 30 % with each other, and nothing was measured above 380 °C. The law check keeps the correlation; the plan's T5 names what K0 checks.
- The correlation is extrapolated in density above about 0.97 g/cm³.

### 8.4 The fifth set

Six papers on coke, fetched on 2026-12-11 and 2026-12-12 after the owner's two remarks on coke (hydrogen, asphaltenes). Three subagents transcribed them. The main thread read on the pages: Richardson's Tables 2 and 3, Fig. 3 and page 3947; Gualda's Tables 3 and 5; Matsushita's Tables 1 to 5 and Figs. 4 and 5; Marafi's Table 1 and Figs. 2 and 4.

| # | Paper | What it gave | What it did not hold |
|---|---|---|---|
| 30 | Richardson, Nagaishi and Gray 1996, Ind. Eng. Chem. Res. 35, 3940, [doi 10.1021/ie950761o](https://doi.org/10.1021/ie950761o) | Carbon on a nickel-molybdenum catalyst from Athabasca bitumen at 430 °C against pressure (6.9 to 15.2 MPa), feed per catalyst and the liquid's residue content; the maltenes alone; a monolayer model fitted on the pressure series | The feed's asphaltenes; another temperature; any activity |
| 31 | Gualda and Kasztelan 1996, J. Catal. 161, 319, [doi 10.1006/jcat.1996.0190](https://doi.org/10.1006/jcat.1996.0190) | Carbon from Safaniya atmospheric residue against pressure (2 to 15 MPa), temperature and contact time in a batch, and against time on stream to 240 h; the used catalysts' texture; each function's activity against carbon | A steady level against pressure (that series is a 1 h batch) |
| 32 | Matsushita, Marafi, Hauser and Stanislaus 2004, Fuel 83, 1669, [doi 10.1016/j.fuel.2004.02.008](https://doi.org/10.1016/j.fuel.2004.02.008) | Carbon at 120 h on a molybdenum and a nickel-molybdenum catalyst at 360 to 420 °C and 12 MPa; the product's asphaltenes and maltenes; a relative solubility index | A series in the feed's asphaltenes (one feed); an equation |
| 33 | Marafi and Stanislaus 2001, Pet. Sci. Technol. 19, 697, [doi 10.1081/LFT-100105284](https://doi.org/10.1081/LFT-100105284) | Carbon against time to 24 h from a residue with asphaltenes and a gas oil without; sodium and fluorine on the coke at 1 h | The temperature of the two feed runs; activity per coke |
| 34 | Absi-Halabi, Stanislaus and Trimm 1991, Appl. Catal. 72, 193, [doi 10.1016/0166-9834(91)85053-X](https://doi.org/10.1016/0166-9834(91)85053-X) | A review: the order of coke from the oil's fractions, the solubility picture, cited thermal constants | Any measured series of coke on a catalyst against asphaltenes, pressure or acid sites |
| 35 | Wiehe 1993, Ind. Eng. Chem. Res. 32, 2447, [doi 10.1021/ie00023a001](https://doi.org/10.1021/ie00023a001) | A thermal model (400 °C, no catalyst, no hydrogen): coke forms when the asphaltene cores pass their solubility in the heptane-soluble oil; its constants; induction periods of 45 and 90 min | Hydrogen and catalysts |

- What they settled is in calibration 3 and check 3d.
- The fetch list said the third paper would give the direct link between coke and asphaltenes. It gives a link to the asphaltenes' solubility at one feed, which the same points cannot tell from temperature.
- Both papers that vary the hydrogen report total pressure. Carbon is on the used catalyst's mass, after a wash in dichloromethane (Richardson) or toluene (the others).
- Not fetched: de Jong 1994 (10.1021/ie00028a006, coke against the oil that vaporises).

## 9. Sources

Read on the paper (the owner's copies, 2026-12-11): the eleven papers of section 8.

Read in open copies:

- Mohammad, A one-dimensional model for trickle bed hydrodesulfurization, UTP thesis: https://utpedia.utp.edu.my/3055/ (its rate constants are not Korsten and Hoffmann's: section 5.1)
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
- Wales 2006 and Naidoo 2011, University of Pretoria theses (Nemec and Levec, Ellman, Specchia and Baldi as printed; their Larachi form is wrong: section 5.3)
- Penn State FSC 432 course pages (operating windows)

Licence note: every source is open literature, a patent or a public thesis; numbers and equations are cited, no text, table or figure is copied. The fetched papers stay in the main checkout's git-ignored `research/` folder. No NIST source is used.
