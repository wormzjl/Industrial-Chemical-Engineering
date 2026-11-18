# Thermal cracking: one law for the light and the heavy compounds

Status: approved by the owner on 2026-11-18 ("Yes, as recommended": X1 to X8 as section 12 recommends them, built in this batch after WP7 and before WP8 and WP9). Nothing is built yet. The sources and what was read are in section 14.

## 1. The request (owner, 2026-11-18)

- "The coking may need to evolve into a full thermal cracking model, only coke formation is not sufficient".
- "possible to put cracking of lighter compounds together with heavy compounds?"
- "how to make this performance friendly"
- "yes write a detailed design and justify your model selection"

## 2. What exists today, and where it departs from the physics

Bulk coking (plan 8.5) is Wiehe's phase-separation model on tags: `asphaltenes` → 0.825 `asphaltene_cores`, `resins` → 0.55 cores, cores above 1.3 × resins → 0.7 `coke_fines`, and the fines become the solid `icheme:coke` in a vessel. Wiehe's model also makes volatile products: every share that does not become cores (0.175 of the asphaltenes, 0.45 of the resins) is cracked oil and gas. The plan left that share in the oil as the same cut, and the rest of the heavy oil does not react at all.

At the coking campaign's 753 K (480 °C) this shows:

| | Today's law | A real hot residue |
|---|---|---|
| Coke | 15 to 26 wt% of the tank in minutes | The same order |
| Gas and lighter cuts | None | Most of what reacts (a delayed coker: about 10 wt% gas, 16 wt% naphtha, 53 wt% gas oils at 21 wt% coke) |
| Pressure of a closed tank | Falls to the bubble point: the contents shrink (WPS-1: 403 kPa to 173 kPa) | Rises: 10 wt% of 890 kg as gas is about 3 000 mol in 1 m³ |
| Heat | 0.5 MJ per kg of coke | Endothermic by the bonds broken, several hundred kJ per kg of feed |

Plan 8.6 books no heat for bulk coking because 1.9 % per hour at 370 °C is below 1e-4 of the duty. That holds for a crude unit and not for a drum at 480 °C.

## 3. The physics, in numbers

Thermal cracking is a chain of radical steps whose net effect is first order in the molecule that breaks: one carbon–carbon bond is cut, one molecule becomes two (a paraffin and an olefin), and the heat taken is that of the bond less the double bond formed.

1. **Rate rises with size.** For n-paraffins at 500 °C Voge and Good give `k = (n − 1)(1.57 n − 3.9) × 10⁻⁵ s⁻¹`, `n` the carbon number. Hexadecane: 3.2e-3 s⁻¹. Butane: 7e-5 s⁻¹. Extended to the carbon numbers of the residue cuts (50 to 110) it gives 0.037 to 0.18 s⁻¹.
2. **The same form reaches the residue.** Wiehe's measured rate for the heptane-soluble part of a vacuum residue at 400 °C is 0.013 per minute. The correlation on the bundled residue's own cuts, at 400 °C with 210 kJ/mol, gives a mass-mean 0.0306 per minute: 2.4 times Wiehe's (corrected 2026-11-18: an earlier 0.0229 held a stale kernel factor of the planning script, found by the T1 thread). Two independent measurements, on molecules 4 to 16 carbons long and on residue, agree within a factor of two and a half through one formula. A residue is more aromatic than a paraffin and its rings do not crack, which is the direction of the difference.
3. **Activation energy.** 210 kJ/mol is the batch's value for residue (plan 8.5). A first-order fit of a long residue's visbreaking gives 224.8 kJ/mol (Krishna and others 1988); a course text states 50 kcal/mol (209 kJ/mol). Light paraffins need more: ethane about 270 kJ/mol. So the light compounds get their own constants (section 5.4).
4. **Heat.** A scission makes one more molecule and takes about 85 kJ per mole of it. From the package's own formation enthalpies of real compounds: propane → ethylene + methane +82.7 kJ/mol, butane → ethylene + ethane +94.5, butane → propylene + methane +71.5; hexadecane → octane + 1-octene +84.9 (recalled values). Ethane → ethylene + hydrogen is a dehydrogenation, +136.3 kJ/mol, and is stated by Hess's law.
5. **Temperature sorts the regimes.** Half-lives at 480 °C by the law of section 5 on the bundled cuts: the heaviest cut 18 s, the vacuum gas oil cuts 3 to 6 min, kerosene 36 min, light naphtha 3.8 h. At a coker's temperature only the heavy end reacts in the time it has; the same law at 850 °C cracks naphtha and propane in a fraction of a second.

## 4. Model selection

The batch's survey (`REACTION_MODELS_REVIEW.md`, section 7) weighed the families for each unit. This design needs one law that acts wherever hot hydrocarbon is held, on every crude the game can make. The criteria are the survey's, with the owner's rules:

| Criterion | Why |
|---|---|
| Reads cut amounts and tags only, never a grade | Randomized crudes (plan 5.6, D13) |
| Covers C2 to residue in one form | The owner's question |
| Mass exact on the package's compounds | `rules/physics.md` |
| Constants open and few | Redistributable sources; laws run before a build |
| Cheap: no stiff solve, nothing in the flow Newton | The owner's question on performance |
| Chemical-engineer depth, not a mechanism | The owner's rule for machine models |

| Family | Examples | For | Against | Verdict |
|---|---|---|---|---|
| Coke only | Wiehe (today) | Induction time, built | No gas, no lighter cuts, wrong pressure sign | Kept as the coke path inside the new law |
| Yield correlations | Gary and Handwerk, Maples, Volk | Robust, one input (carbon residue) | No time and no temperature: cannot say what a tank at 480 °C holds after 2 min, nor a furnace at 410 °C; coker only | The calibration target (section 6); stays the survey's choice for the delayed coker unit's table |
| Discrete lumps | Del Bianco, Singh, Kataria, Köseoglu (4 to 7 lumps) | Time and temperature | Lumps are the fitted feed's boiling ranges, not the 12 cuts; constants per feed; no light end; no size rule to extend | Not chosen; Kataria is a cross-check if read |
| **Rate by size with a product distribution, on the package's own species** | Stangeland 1974 and continuous lumping (the survey's choice for hydrocracking); Voge and Good's size law | Runs on the 12 cuts and the real light compounds as they are; two rate constants and two kernel constants; triangular, so closed form; any crude and any blend | The kernel is a model, calibrated to yields, not a mechanism; no feed-type effect until the type tags exist | **Chosen** |
| Small molecular schemes | Sundaram and Froment (ethane, propane, butane) | Atoms exact, heats by Hess | 5 to 10 reactions per feed; cannot reach a cut | **Chosen for the light real compounds only**, as explicit records in the same law type |
| Radical mechanisms, structure-oriented lumping, single-event | SPYRO, COILSIM1D, SOL | The truth for a cracker | Closed constants; thousands of species; inputs the mod lacks | Not chosen |

So the law is one record type with two ways to state its products: a kernel for the cuts (generated from the package's list, so every package and every crude has it) and explicit stoichiometry for the light real compounds. It is the thermal counterpart of the form the survey already chose for hydrocracking, which keeps one mechanism in the code for both.

## 5. The law

### 5.1 Species and progress

The reactants are the conserved compounds of the network package: the petroleum cuts and the hydrocarbons from ethane up. Methane, hydrogen and the non-hydrocarbons do not crack. A reactant's reacting mass in a stock is its own mass less the tags that have their own law or are already spent: `asphaltenes`, `resins`, `asphaltene_cores`, `coke_fines` and the new tag `cracked`.

`cracked` (kg on its carrier; carried by every cut and every cracking compound; class `bound`) is the mass of the carrier that has cracked and has not yet been turned into products. It is the law's progress variable: the kinetics move mass into it, cheaply and under a certificate, and an exchange turns it into moles when it passes a flag (section 7).

### 5.2 Rate

`k_c(T) = φ · k500(n_c) · exp(−E/R · (1/T − 1/773.15 K))` for a cut `c`, with

- `k500(n) = (n − 1)(1.57 n − 3.9) × 10⁻⁵ s⁻¹`, `n_c` the cut's carbon number from its formula in `thermochemistry.elements` (5.7 for `crude_pc01` to 110 for `crude_pc12`);
- `E` = 210 kJ/mol (25 258 K), the batch's value;
- `φ` = 0.503 (the fit gives 0.5026 with the kernel of 5.3; an earlier 0.567 was fitted with a stale kernel), set so that the mass-mean rate of the non-resin, non-asphaltene oil of the medium crude's residue (cuts `pc10` to `pc12`) is Wiehe's 0.013 per minute at 400 °C.

Rates at 500 °C before `φ`, s⁻¹: `pc01` 2.4e-4, `pc04` 1.5e-3, `pc08` 9.4e-3, `pc10` 3.7e-2, `pc12` 1.85e-1. The catalog computes one rate per cut at load; a datapack cut gets its own from its formula.

The asphaltenes and the resins keep Wiehe's rates (4.333e-4 and 2.167e-4 s⁻¹ at 400 °C). Their shares that do not become cores go to `cracked`: `asphaltene_reaction` makes 0.825 cores and 0.175 `cracked`; `resin_reaction` 0.55 and 0.45. `core_coking` is unchanged (0.7 of the excess to fines, 0.3 back to the oil).

### 5.3 Products of a cut: the kernel

One kilogram of cracked mass of a cut of carbon number `n` becomes:

- `γ` kg of gas, by a fixed slate over C1 to C4 (methane 0.30, C2 0.27, C3 0.25, C4 0.18 by mass; C2 to C4 half paraffin, half olefin);
- `1 − γ` kg spread over the carbon numbers 5 to `n − 1` with weight `j^p`, each carbon number placed on the two species that bracket it by the lever rule on carbon number (pentane, then the cuts).

`p = 1` is a random cut of the chain (each bond equally likely). The measured yields ask for more light product than that: fitted to the coker target of section 6 (2026-11-18, with the four gas compounds of X7: methane 0.30, ethylene 0.27, propylene 0.25, n-butane 0.18 of the gas share by mass), `γ` = 0.07 and `p` = 0. What a kernel puts back on the reactant itself is no reaction; it is taken out and the rate is scaled by what is left (0.83 to 0.91 for the heavy cuts at `p` = 0), so the matrix is strictly triangular: products are always lighter.

Constants to settle in the first package, by the two targets: `γ` (gas of a coker), `p` (naphtha of a coker). They are game values in the sense of the batch: fitted to open yields, not read from a kinetic paper.

### 5.4 Products of a light real compound

Explicit records of the same law type, atoms exact, heats by Hess's law from the `thermochemistry` records, each with its own rate and activation energy:

| Reactant | Products (primary) | Heat, kJ/mol |
|---|---|---|
| Ethane | ethylene + hydrogen | +136.3 |
| Propane | propylene + hydrogen; ethylene + methane | +124.9; +82.7 |
| n-Butane, isobutane | propylene + methane; ethylene + ethane; butene + hydrogen | +71.5; +94.5; about +125 |
| Pentanes, n-hexane | Olefin + paraffin pairs, by the kernel's rule on real compounds | about +85 |
| Olefins, aromatics | Not cracked in this design (their secondary reactions make acetylene, benzene and coke: a cracker unit's detail) | |

The constants are Sundaram and Froment's. The paper was read on 2026-11-18 (the owner fetched it); the values below are its Tables 3, 6 and 7 and its equilibrium constants. `k = A exp(-E / RT)`, E in kcal/mol, A in 1/s for a first-order step and in L/(mol s) for a second-order one. Check: ethane's step 1 gives 2.44 1/s at 800 °C against the paper's fitted 2.416, propane's step 1 gives 2.32 against 2.341.

| Feed | Step | A | E, kcal/mol |
|---|---|---|---|
| Ethane | ethane ⇌ ethylene + hydrogen | 4.652e13 | 65.20 |
| Ethane | 2 ethane → propane + methane | 3.850e11 | 65.25 |
| Ethane | propylene ⇌ acetylene + methane | 9.814e8 | 36.92 |
| Ethane | acetylene + ethylene → butadiene | 1.026e12 (second order) | 41.26 |
| Ethane | ethylene + ethane → propylene + methane | 7.083e13 (second order) | 60.43 |
| Propane | propane → ethylene + methane | 4.692e10 | 50.60 |
| Propane | propane ⇌ propylene + hydrogen | 5.888e10 | 51.29 |
| Propane | propane + ethylene → ethane + propylene | 2.536e13 (second order) | 59.06 |
| Propane | 2 propylene → 3 ethylene | 1.514e11 | 55.80 |
| Propane | 2 propylene → 0.5 C6 + 3 methane | 1.423e9 | 45.50 |
| Propane | propylene ⇌ acetylene + methane | 3.794e11 | 59.39 |
| Propane | propylene + ethane → butene + methane | 5.553e14 (second order; 1.0e14 in the mixture scheme) | 60.01 |

Equilibrium constants in concentration units, mol/L, at 775, 800 and 825 °C: ethane to ethylene and hydrogen 8.895e-3, 1.276e-2, 1.800e-2; propylene to acetylene and methane 9.847e-3, 1.375e-2, 1.890e-2; propane to propylene and hydrogen 0.074, 0.102, 0.138. The paper's data: 775 to 850 °C, 1.2 to 2.3 atm, 0.3 to 1.0 kg of steam per kg. This paper (part I) has no butane. Part II (Chem. Eng. Sci. 32 (1977) 609, read on 2026-11-18, the owner fetched it) gives the butanes; the values below are its Tables 3 and 5 (model II of each feed) and its equilibrium constants, `K_c = a exp(-b / RT)` in mol/L with b in kcal/mol. Check: isobutane's two primary steps give 1.38 and 1.90 1/s at 775 °C against the paper's fitted 1.399 and 1.920; the ethane constant's form gives 1.27e-2 mol/L at 800 °C against part I's 1.276e-2.

| Feed | Step | A | E, kcal/mol |
|---|---|---|---|
| n-Butane | n-butane → propylene + methane | 5.822e12 | 59.64 |
| n-Butane | n-butane → ethylene + ethane | 4.099e12 | 61.31 |
| n-Butane | n-butane → 2 ethylene + hydrogen | 4.459e14 | 70.68 |
| n-Butane | n-butane ⇌ 1-butene + hydrogen | 1.637e12 | 62.36 |
| Isobutane | isobutane ⇌ isobutene + hydrogen | 3.046e11 | 54.40 |
| Isobutane | isobutane → propylene + methane | 4.245e11 | 54.43 |
| Isobutane | isobutane + ethylene → 2-butene + ethane | 7.320e8 (second order) | 30.24 |

Equilibrium constants: n-butane to 1-butene and hydrogen 9.19e4 exp(-30.06/RT); isobutane to isobutene and hydrogen 1.11e5 exp(-27.51/RT); ethane to ethylene and hydrogen 5.48e4 exp(-32.58/RT); propylene to acetylene and methane 1.91e4 exp(-30.16/RT). The data: 650 to 850 °C (n-butane), 575 to 850 °C (isobutane), 1.2 to 2.3 atm, 0.4 to 3.0 kg of steam per kg. In the paper's mixture scheme the frequency factors of n-butane's first and third steps are 7.0e12 and 7.0e14, and isobutane's second is 5.0e11. Until T4 is built the light compounds have no record and do not crack, which is right below about 650 °C.

### 5.5 Heat

- Cuts: `+85 kJ` per mole of molecules made: `85 kJ/mol × (Σ_j y_j / M_j − 1 / M_c)` per kg cracked, computed at load from the kernel and the package's molar masses. It needs no formation enthalpy of a cut. The catalog's estimated ones give the wrong sign (−43 to −232 kJ per kg cracked for `pc12`, `pc10`, `pc08`), which confirms the survey's finding (4.1) that they are too rough for a difference.
- Real compounds: Hess's law.
- The heat is taken from the stock where the exchange turns `cracked` into moles, as the coke's heat is today.
- `core_coking`'s 0.5 MJ per kg of coke stood in for all coking heat. With the cracking heat booked, it would count the heat twice: option X4.

### 5.6 What the tags of a cracked mass do

| Tag class | Rule at the exchange |
|---|---|
| `bound` on the cut (sulfur, nitrogen, acid) | Goes with the mass onto the product cuts that carry the tag, in proportion to the mass each gets. The share of the gas products has no carrier: sulfur becomes hydrogen sulfide, taking its mass from the gas share (plan 14: a tag that becomes a compound); nitrogen and acid stay on the reactant |
| `dissolved` (asphaltenes, resins, cores, fines, metals, salt) | Stay on the reactant: they are not part of the reacting mass. If the reactant's moles run out, the vessel's stranding rule moves them to the heaviest cut (plan 5.4) |
| Accounts | Untouched |

## 6. The law run on the bundled medium crude

Script: `tmp/cracking-law/law.mjs` on `src/main/resources/data/icheme/materials` (it moves to a tool folder with the first package). Feed: the residue `pc10` to `pc12` (20.2 wt% of the crude) unless stated. `φ` 0.503, `γ` 0.07, `p` 0, the gas share as methane, ethylene, propylene and n-butane; 85 kJ per mole made. Mass closes to 1e-14 in every case.

| Case | Gas | Naphtha (C5 to `pc03`) | Distillate (`pc04` to `pc07`) | Gas oil (`pc08`, `pc09`) | Residue left | Coke | First coke | Heat, kJ per kg of feed |
|---|---|---|---|---|---|---|---|---|
| Coke drum, 450 °C, 4 h, vapours below `pc09` leave | 9.7 | 16.0 | 34.6 | 18.7 | 0 | 21.0 | 3.5 min | 524 |
| Visbreaker coil, 460 °C, 120 s | 2.6 | 3.5 | 7.3 | 9.7 | 76.9 | 0 | none | 139 |
| Soaker, 430 °C, 20 min | 4.7 | 7.0 | 14.0 | 16.5 | 46.5 | 11.3 | 9.4 min | 249 |
| Closed tank, 480 °C, 150 s (the campaign) | 5.8 | 8.9 | 17.4 | 18.9 | 34.1 | 15.1 | 0.9 min | 304 |
| Column bottom, 360 °C, 5 min | 0.04 | 0.05 | 0.10 | 0.14 | 99.68 | 0 | none | 2 |
| Vacuum heater, 410 °C, 30 s | 0.07 | 0.08 | 0.18 | 0.26 | 99.41 | 0 | none | 4 |
| Crude heater, 370 °C, 60 s, whole crude | 0.00 | | | | | 0 | none | 0 |
| Hot storage, 350 °C, 24 h | 3.7 | 5.3 | 10.9 | 13.6 | 60.1 | 6.4 | 15.8 h | 197 |

All in wt% of the feed.

Against open yields:

- **Delayed coker.** Gary and Handwerk at the same coke (21.0 wt%, a carbon residue of 13.1): gas 9.7, naphtha 15.8, gas oils 53.5. The law gives 9.7, 16.0 and 53.3 with the two kernel constants fitted to this target (`γ` 0.05 gave gas 7.0; `p` 0.2 gave naphtha 13.6).
- **Visbreaker.** Coils run at 450 to 485 °C; gas plus gasoline of a few percent and a residue conversion of about a fifth are the textbook order (recalled). The law gives 6.1 wt% and 23.1 %; the course text read on 2026-11-18 states 10 to 25 % conversion of the heavy ends.
- **Heat.** 524 kJ per kg of feed for the coker is inside the 0.3 to 0.8 MJ/kg of coking heats that the batch recalled for `core_coking`.
- **A crude unit is not moved.** A column bottom at 360 °C for 5 min converts 0.32 % and makes 0.04 wt% of gas; a vacuum heater 0.07 wt%. On the 573 900 kg/h preset that is about 45 kg/h of cracked gas from the atmospheric bottoms: real (crude and vacuum units make cracked gas), and below 1e-4 of the stream, so the references move by less than their tolerances. Section 9 says how they are kept exact.
- **The soaker cokes at 9.4 min.** That is the existing coke law (plan 8.5's table: 9.5 min at 430 °C for the medium residue), not the cracking. A real soaker runs 15 to 25 min at this temperature at the edge of its stability; the game's residue is a little less stable. Not changed here.

Two things the run shows that the build must handle:

1. **Hydrogen.** By the species' formulas the products hold 7.6 % more hydrogen than the feed in the coker case (2 to 6 % in the others): the cuts have one fixed hydrogen content each, and a cracked product is poorer in hydrogen than a straight-run cut of the same boiling range. Mass is exact; hydrogen by formula is not. Option X5.
   - Followed with its cut through the coker case: before the coke is counted the products hold 2.25 kg of hydrogen per 100 kg of feed more than cracking gave them (21 % of the feed’s 10.9 kg). The coke at 4 wt% hydrogen gives 1.42 kg back; 0.83 kg (7.6 %) is left. In the visbreaker case, with no coke, 0.61 kg is left.
   - Where it sits, coker: gas 31 % of it, pentane 7 %, naphtha cuts 21 %, distillate cuts 31 %, `pc08` 10 %. Per kg of product it falls with size: methane 142 g/kg, ethylene and propylene 34, n-butane 64, pentane 57, `pc01` 43 (28 % of its formula hydrogen), `pc04` 26, `pc08` 13, the residue cuts under 1.
   - So the hydrogen of the light products is real hydrogen that the heavy end gave up: side chains leave, aromatic cores stay. A tag on the products would have to say that a naphtha lacks 28 % of its hydrogen, which no cracked naphtha does (5 to 8 % against straight-run, recalled). The deficit belongs on the heavy cut that cracked.
2. **The kernel's light end decides the pressure.** Gas of 5 wt% of a tank is the difference between a tank that sags to its bubble point and one that pressurises its line. The gas share is the constant to fit first.

## 7. How it runs in the engine

### 7.1 Sites and passes

The sites are today's: a vessel of constructed equipment, a heat side's passage, a column's bottom (plan 7.2, D4). Nothing new is evaluated on the tick loop.

1. **Kinetics, on tags, in the tag pass.** `Reactions.evaluate` gives a site one first-order term per reacting carrier: `carrier mass less its spent tags → cracked`, with the coefficient `k_c(T)` (the 1 % rule recomputes it). The tag pass applies it as it applies every first-order term, in a vessel over the interval and in a passage by its residence time. A term exists only where `k_c · τ` is at or above a screen (1e-9 of the carrier per interval, the decoking screen's kind), so a site below about 330 °C has no term and an island without one runs bit for bit as today.
2. **Exchange, at an interval's start.** `SoluteExchange` gains a cracking part after the solid part: a vessel whose `cracked` over all carriers passes the flag (X3: 1e-3 of its liquid's mass; with no liquid, above 0) turns it into products: each carrier loses `cracked_c / M_c` moles, each product gains `cracked_c · y_cj / M_j`, the tags move by 5.6, the heat of 5.5 is taken from the vessel's energy, and one `SOLUTE` transfer books it. The vessel is then closed by the existing refresh, with the gas space rule of WPS-2 and a liquid-full vessel's pressure rise.
3. **A passage** posts its `cracked` to the stock it flows into, as hydrolysis posts its acid chloride (plan 8.2). Its heat is taken along the passage (X6, revised): 7.4.
4. **Compounds the island lacks** (a gas product on an island of oil only): the island grows its list on the engine's schedule, as it does for hydrogen chloride (WP4b); the `cracked` tag waits until then.
5. **A column** takes `cracked` through its accounts as a bound tag (WP7a) and exchanges at its bottom's site with WP7d.

### 7.2 The triangular solve

Inside one exchange, products that are themselves heavy cuts do not react again: they do in the next intervals through their own terms. So an exchange is one multiplication by the yield matrix, `O(species²)` with about 20 species, and the kinetics are the tag pass's linear solve. There is no stiff integration and no new unknown in the flow Newton.

### 7.3 Certificates

- A tag term replays under a certificate (WP4c). The certificate's horizon ends at the interval where an exchange becomes due (WPX-1's `exchangeDue`, which gains the cracking part).
- A warm tank that cracks slowly stays certified for many intervals and exchanges once per flag: at 350 °C the residue reaches the flag about every 2.6 min of process time (1e-3 at 6.4e-4 per minute).
- A hot vessel exchanges every interval and is solved every slice, as a coking tank is today (0 of 3 429 island-slices certified in the campaign).

### 7.4 A cracking furnace is a furnace

Owner, 2026-11-18: "steam cracker is basically a furnace ?". Yes. A steam cracker, a visbreaker coil and a coker heater are fired heaters whose tubes are the reactor, and the game's fired heater is that block already: its process side is a heat side passage. So a cracker is not a new unit. The earlier revision of this section made it one; that is withdrawn.

What a hot coil needs beyond a warm one:

1. **The law integrated along the coil.** Conversion and temperature couple. Naphtha cracked to products of mean 30 g/mol makes 23.3 mol per kg, 1.98 MJ/kg at 85 kJ per mole made; with 0.5 kg of steam per kg the stream holds about 4.65 kJ/K per kg of naphtha, so a coil that left the heat out would read 430 K too hot and its rate would run away. The passage is integrated as a plug (`Plug.run`, as the decoking's burn is), with the wall's heat and the cracking heat in the same march, where a pass converts more than 1 %; below that the lumped term of 7.1 stands.
2. **The heat along the passage**, as the connection's reaction heat (WPK-3: `Pipe.reactionHeat`, boundary kind `REACTION`), not in the receiver.
3. **The plug's result reused** while the feed, the firing and the pressure stay inside a drift band, as a column's split table is. An island with a cracking coil is refused a certificate (as a burning one is), so it is solved every slice.
4. **Products.** The coil holds no inventory: it posts `cracked` to the stock it flows into, which turns it into moles (7.1). The coil's hydraulics therefore see the feed's moles: at a naphtha cracker's outlet with 0.5 kg of steam per kg the real stream holds 1.6 times the moles (61 against 38 mol per kg of naphtha), so the model's outlet velocity and pressure drop are low by that factor. A simplification for the owner when the cracker is built.

A soaker drum and a coke drum are vessels and take the vessel law of 7.1. What is left for a later design: the coke drum's cycle (fill, steam out, cut the coke), the quench after a cracker, the light compounds' constants and the secondary reactions of olefins and aromatics (T4 and after), and steam's effect beyond dilution of the heat capacity. The reactor units of plan 14 stay for the catalytic units.

## 8. Performance

| Measure | What it saves |
|---|---|
| The screen on `k · τ` | A world below about 330 °C has no term: no cost, bit for bit |
| Rates and yield matrix built once per package at load | No per-site model work |
| Kinetics on a tag, moles at a flag | No closure and no flash until 0.1 % has reacted; certificates hold between exchanges |
| Triangular, closed form | No stiff solver, no Newton unknown |
| Few gas compounds, added only to islands that crack past the flag | Flash cost grows with the compound count: X7 |
| A hot coil’s plug reused inside a drift band | One integration per operating point, not per slice |

What stays expensive: an island with a vessel that cracks fast is solved every slice until its reactants run out. Judged by counters on the coking campaign against today's (WPC-3: Newton iterations 8.59 and Newton solves 1.96 per accepted step, 978 phase seeds, 3 871 solid exchanges): the same worlds with the cracking law, the cold worlds bit for bit, and the count of exchanges and island growths. No times.

## 9. Results that move, and how they are kept

- An island with no site at or above the screen: nothing moves.
- A crude unit's heaters and column bottom at 360 to 410 °C sit above the screen and would make 0.04 to 0.07 wt% of gas. To keep every reference exact, the first build keeps the bulk coking window (613 K) for the cracking term in a vessel and a column bottom, and gives a heat side the same window; each reference fixture is then checked for a site above 613 K. Those that have one (the vacuum heater's fixtures, the coking tests) are stated old and new in their package's report.
- The coking tests (`CertifiedReactionsTest`, `DecokeEngineTest`'s feeds, `RigidGasSpaceTest`'s engine case) move: a tank that cokes now also makes gas. Their pins are measured again in the package that turns the law on.

## 10. Formats

- One solute record `cracked` and the cracking reaction records: catalog files with their revisions. Tags are saved by id, so facts schema 31 holds them with no new field.
- `Reaction`'s law types gain `cracking` (saved by name). A reaction's `enthalpy` gains the form "joule per mole made".
- No wire change. No state field: a term is a `TagPlan.Term` as today.
- New compounds in a save's island lists come by island growth, as hydrogen chloride does.

## 11. Work packages

| WP | Content | Done when |
|---|---|---|
| T0 | Sources read (section 14): Voge and Good's temperature and units, Wiehe's constants, Sundaram and Froment's first-order steps, one visbreaking set. The owner fetches the paywalled ones | The plan's "recalled" marks are replaced or the numbers corrected |
| T1 | `science/reaction`: the law type, the rate by carbon number, the kernel, the heat by molecules made; pure tests on this plan's table; `γ` and `p` fitted to the coker target; the script as a tool | The table of section 6 from the code, to 1e-12 against the script |
| T2 | The tag `cracked`, the records, the term in `Reactions`, the exchange's cracking part, island growth for products, the ledger across cuts, tags and compounds | A closed hot tank makes gas and coke; mass and energy exact; its pressure rises; certificates end at the flag |
| T3 | Heat sides and the column's bottom (with WP7d); the references of section 9 | A furnace pass at 460 °C makes the coil's yields in its receiver; every moved pin stated |
| T4 | The light real compounds' records (after T0) | Ethane and propane at 800 to 850 °C reach the paper's conversions. **Built 2026-11-18**: ethane, propane, n-butane and isobutane, nine primary steps in the hot coil's plug, eight accounts |
| T5 | The coking campaign again, form C and form H, with the law on | Counters against WPC-3; new holds reported |
| Later | The coke drum’s cycle, a cracker’s quench, the secondary reactions of olefins and aromatics | Their own plan |

T1 can start beside WP7c. T2 changes `Reactions` and `SoluteExchange`, the files of WPT-1 and WP7d, so it follows them.

## 12. Owner's options

Owner, 2026-11-18, asked whether the law is built in this batch with the options as recommended: "Yes, as recommended". Every row's recommended option is taken.

| | Question | Options | Recommended |
|---|---|---|---|
| X1 | The model | The law of section 5; or coke only with the reactor units later | Section 5 |
| X2 | When | In this batch after WP7 and before WP8 and WP9; or the next batch | This batch: WP8 and WP9 show the law |
| X3 | The flag that turns progress into moles | 1e-3 of the vessel's liquid (the pressure lags by at most that share reacted); 1e-4; none (every interval) | 1e-3 |
| X4 | The coke's own heat (0.5 MJ/kg) once cracking books its heat | Set to 0; keep both | 0 |
| X5 | Hydrogen by formula (+2 to +7 % in the products after the coke’s credit; 20 % before it) | (a) Accept and state it. (b) Carry what the products took as a tag on the heavy cut that cracked (`hydrogen_given`, kg, dissolved, it stays with the cut and follows the cores into the coke): hydrogen then closes exactly, and the tag is the residue’s loss of quality, which later laws can read. (c) An `olefins` tag on the products: withdrawn, section 6 shows it would carry up to 28 % of a naphtha’s hydrogen | (b); revised 2026-11-18 after the owner’s question |
| X6 | Heat of a passage's cracking | (a) Along the passage, as the connection's reaction heat, the law integrated along the coil where a pass converts more than 1 % (7.4). (b) In the receiving vessel: a visbreaker coil's outlet reads up to 40 K hot, a naphtha cracker's 430 K | (a); revised 2026-11-18 after the owner's point that a steam cracker is a furnace |
| X7 | Gas products | Seven compounds (methane, ethane, ethylene, propane, propylene, n-butane, 1-butene); four (methane, ethylene, propylene, n-butane) | Four in the network, seven in a cracker unit |
| X8 | Sulfur of the gas share | To hydrogen sulfide; stays on the reactant | Hydrogen sulfide |

## 13. Risks

- The size law is used far beyond its measured range (C4 to C16, to carbon number 110). The check against Wiehe is one point at 400 °C; a second, on a visbreaking set, is T0's.
- The kernel is fitted to two coker yields. A crude with other chemistry cracks the same way until the type tags exist (plan 14).
- A liquid-full rigid vessel that makes gas pressurises fast. That is the physics, and it will meet relief devices and the holds of WPT-1's kind more often: T5 measures it.
- The soaker's early coke (section 6) limits how far a visbreaker can run in the game; it is Wiehe's limit with the bundled resins and may need the owner's eye when the unit is designed.
- Island growth with gas compounds raises the flash cost of every island that cracks.

## 14. Sources

| Source | Used for | Status |
|---|---|---|
| H. H. Voge and G. M. Good, "Thermal Cracking of Higher Paraffins", J. Am. Chem. Soc. 71 (1949) 593 | The size law | Form confirmed by a secondary source (a 2007 Ind. Eng. Chem. Res. paper quotes it and notes the authors did not hold it true for all paraffins); 500 °C and s⁻¹ recalled, not read |
| I. A. Wiehe, Ind. Eng. Chem. Res. 32 (1993) 2447, doi 10.1021/ie00023a001 | Residue rate, coke path | Recalled (plan O5) |
| Krishna and others, Fuel 67 (1988), visbreaking of Aghajari long residue | First order, 224.8 kJ/mol | Seen in a search result, not read; the copy found asks for a login (2026-11-18), so it is on the owner's list |
| Penn State FSC 432, visbreaking ([course text](https://courses.ems.psu.edu/fsc432/node/638), CC BY-NC-SA) | 50 kcal/mol as the convention for thermal cracking; visbreaking converts 10 to 25 % of the heavy ends | Read 2026-11-18 |
| Gary and Handwerk's coker correlations (in the survey: read, checked on a worked example) | Calibration target | Read by the survey |
| Sundaram and Froment, Chem. Eng. Sci. 32 (1977) 601, doi 10.1016/0009-2509(77)80225-X | Light compounds | Read 2026-11-18 (section 5.4: part I for ethane and propane, part II, Chem. Eng. Sci. 32, 609, for the butanes) |
| Kataria and others, Ind. Eng. Chem. Res. 43 (2004) 1373, doi 10.1021/ie0305723 | Visbreaking cross-check | Not read |
| Volk, Wisecarver and Sheppard, Fundamentals of Delayed Coking ([OSTI](https://www.osti.gov/servlets/purl/807578)) | Coker yields against pressure | Open, not mined |
| The package's `thermochemistry` records | Hess's law at the light end | In the repository |

Papers for the owner to fetch, in order of need: Voge and Good 1949; Sundaram and Froment 1977; Wiehe 1993; Kataria 2004.
