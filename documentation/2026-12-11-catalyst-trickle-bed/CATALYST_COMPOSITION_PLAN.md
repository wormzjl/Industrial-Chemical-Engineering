# Catalyst composition: what a catalyst is made of, and what each part does to the kinetics

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-11, revision 1. It expands section 3.1 of [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) after the owner's "not enough details on the catalyst composition" and "how do they affect the reaction kinetics?". The research behind it: [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md); the numbers of section 7: check 7 of `tools/catalyst-law/law.mjs`. A design for the owner to judge; no code.

Marks: **read** (seen on the paper, patent or page named), **derived** (arithmetic on read values), **recalled** (from memory, not seen), **fit** (a game law, with the read values it stands between). The composition reads of sections 3 and 6 were made by two subagents through a page reader, mostly on patents; a single value can carry a transcription slip, and package K0 reads each one again before it becomes a record.

## 1. Summary

1. **A recipe has six parts.** The support and its texture; the base metal (molybdenum or tungsten) and its loading; the promoter (cobalt or nickel) and its ratio; additives (phosphorus, boron, fluorine); the preparation (standard or chelated); and, for cracking, the acid part (silica-alumina, a zeolite's share and unit cell). Noble metals replace the sulfided pair in clean service. Form and size are in the plan's section 3.1.
2. **Each part enters the rate law at one place** (section 2). The rate of a reaction is the measured constant of a reference catalyst, times the recipe's number of sites, times the strength of the function that reaction uses, times the share of the pellet that works, divided by the inhibition terms.
3. **What the recipe changes, in numbers** (section 7, on diesel at 345 °C and 6 MPa unless stated):
   - Loading: 6, 14 and 22 wt% MoO3 leave 1140, 356 and 121 mg/kg of sulfur. Above one full layer on the surface (22 wt% on this support) more molybdenum gives nothing, unless the preparation is chelated.
   - Promoter: none, 0.1, 0.3 and 0.6 of the metal atoms as nickel leave 2441, 419, 208 and 280 mg/kg.
   - Pair: nickel-molybdenum 208, cobalt-molybdenum 379, nickel-tungsten 39 mg/kg; their hydrogenation strength, which sets nitrogen removal, saturation and hydrogen use, is 1.2, 0.6 and 2.4.
   - Preparation: chelated in place of standard leaves 9 mg/kg in place of 208.
   - Phosphorus: 2 and 4 wt% P2O5 leave 107 and 63 mg/kg; 6 wt% is past the best and leaves 146.
   - Pore size of the support, at one pore volume: diesel does not care from 6 to 10 nm, then loses sites (14 nm: 237 mg/kg; 30 nm: 736). A residue wants 10 to 14 nm for its sulfur and at least 8 nm for its metals: 6 nm removes 26 % of the metals where 10 nm removes 99 %.
   - Acid support: at 60 to 65 % conversion an amorphous silica-alumina gives 82 to 89 % middle distillate, 50 % zeolite Y 60 to 63 %, 50 % zeolite beta 33 to 41 %; the zeolites run 10 to 35 K lower.
4. **What rests on what.** The loading law, the layer capacity, the best promoter ratio, nickel against cobalt, the chelated factor, phosphorus, the zeolite's acid sites, activity against zeolite share, the product splits and nitrogen's inhibition are read numbers with a fit through them. The share of each sulfur class that runs by each route, boron, fluorine, the supports other than alumina and the noble metals' level are fits on trends (section 9).
5. **What the shop shows.** The player sets the six parts; the shop shows what follows before any catalyst is made: finished surface area, pore volume and pore diameter, how full the layer is, sites and the strength of each function against the reference, acid sites, bulk density, the sulfur needed to activate an item, and warnings (section 5).

## 2. The rate law, and where the recipe enters

For a reaction `j` on a reacting class `c` (a sulfur class, nitrogen, a metal class, a cut that cracks), per kg of catalyst:

`rate = k(j, c, T) × N × F(j, c) × η × w × a × C × h / I`

| Term | Meaning | Set by |
|---|---|---|
| `k(j, c, T)` | The measured constant on the reference catalyst, with its activation energy | The reaction record (review 5 and 6). The reference of the sulfur classes is Ma's nickel-molybdenum: 14.9 wt% MoO3, 3.1 wt% NiO, 273 m²/g, standard preparation |
| `N` | Dispersed base-metal sites times the promoter factor, against the reference | Support area, base-metal loading, preparation (3.2); promoter ratio (3.3) |
| `F(j, c)` | The strength of the functions the reaction uses, per site | The pair (3.4), additives (3.5), preparation (3.6); for cracking the acid part (3.8) |
| `η` | The share of the pellet that works: `tanh φ / φ`, `φ = L sqrt(rate constant / De)`, `De = D ε (1 − λ)^3.5 / 1.4` | Finished pore diameter and porosity (3.2), form and size, the reacting molecule's size |
| `w` | Wetted share of the pellets | Bed hydraulics (plan 5) |
| `a` | State: sulfided share × (1 − coke cover) × (1 − sintered) | Wear (plan 3.3), section 4 |
| `C`, `h` | The class's concentration and the hydrogen term | The feed and the pressure |
| `I` | Inhibition: `(1 + K C_H2S)²` with the pair's `K`; nitrogen on the hydrogenation and acid functions | The pair (3.4), the acid part (3.8) |

Four functions, and the reactions on them:

| Reaction | Direct route | Hydrogenation route | Acid sites | Status |
|---|---|---|---|---|
| Easy sulfur (sulfides, thiophenes, unhindered dibenzothiophenes) | 0.9 | 0.1 | | Fit on a recalled trend; consistent with the two reads of 3.4 |
| Hindered sulfur (one alkyl group next to the sulfur) | 0.5 | 0.5 | | The same |
| Refractory sulfur (two) | 0.2 | 0.8 | | The same |
| Sulfur bound in resins and asphaltenes | 0.5 | 0.5 | | Fit |
| Nitrogen removal, saturation of aromatics | | 1 | | Recalled |
| Nickel and vanadium removal | on any sulfide site | | | Fit; deposits keep 30 % of a covered site's activity |
| Hydrocracking | | keeps the pieces saturated | 1 | 3.8 |

A reaction's `F` is the mix of its row: for refractory sulfur on cobalt-molybdenum, `0.2 × 1 + 0.8 × 0.5 = 0.6` of nickel-molybdenum's. The fetched papers on the two routes (Vanrysselberghe 1998, Girgis and Gates 1991) are being read and will replace the first four rows' shares.

## 3. The parts of a recipe

### 3.1 Support

The player picks a material and, inside what it allows, the texture: pore volume, mean pore diameter, macropore share. Surface area follows, `4000 V / d`.

| Support | Texture it is made with | Acid sites | How it holds the metals | Status |
|---|---|---|---|---|
| Gamma alumina | 150 to 400 m²/g, 4 to 30 nm, 0.4 to 1.1 cm³/g, macropores if wanted (recalled; read examples 180 to 271 m²/g, 0.75 to 1.26 cm³/g) | Weak; no cracking | One layer at 4.2 atoms per nm² (read); strong promotion: a promoted pair is 7 to 18 times unpromoted molybdenum (read, Roukoss) | The default. Every read rate constant is on it |
| Amorphous silica-alumina, silica share 25 to 50 % | 250 to 450 m²/g (recalled) | Medium; the cracking function of distillate-selective catalysts | "Much higher hydrogenation and more tolerance of hydrogen sulfide" than on alumina (read, Hensen) | Built in this batch. Silica 30 to 50 %: the same activity within 1 K; 40 against 25 %: 5.6 K better (read, patents) |
| Zeolite Y (and beta) in an alumina or silica-alumina binder | The binder's; the zeolite's own pores are 0.74 nm and take no residue molecule | Strong, counted from the unit cell (3.8) | On the binder | Built in this batch |
| Titania | Lower area | Weak | Unpromoted MoS2 is 2.8 to 3.9 times alumina's per molybdenum, 1.4 times per gram; but the promoted pair is 0.53 of alumina's (read, Roukoss) | A later record: worse with a promoter, so of little use here |
| Carbon | High area | None | The most active per molybdenum: type II by nature, twice alumina's type II (read, Hensen) | A later record; it cannot be burnt clean |
| Silica, alpha alumina, others | | | Poor dispersion on silica (recalled); alpha alumina is an inert carrier of 2 to 30 m²/g | Later records for other catalysts |

### 3.2 Base metal and loading

- **What is set:** molybdenum or tungsten, as wt% of oxide in the finished catalyst (MoO3 3 to 30, WO3 10 to 30).
- **Law 1, the finished texture (mass and volume).** With `w` the oxides' share of the finished catalyst: surface `S = S_support (1 − w)`; pore volume `V = V_support (1 − w) − Σ w_k / ρ_k` (MoO3 4.69, WO3 7.16, NiO and CoO 6.6, P2O5 2.39 g/cm³, recalled); pore diameter `4000 V / S`. Checked on a read pair (Rinaldi 2010): 30 wt% MoO3 on 180 m²/g and 1.26 cm³/g gives 126 m²/g and 0.82 cm³/g by the law, 116 and 0.72 measured.
- **Law 2, the layer.** One layer is 4.2 atoms per nm² of the finished surface (read for molybdenum; taken for tungsten): 0.100 g MoO3 or 0.161 g WO3 per 100 m². Sites rise in proportion to the loading up to the cap and stay flat above it (read, Hensen: activity per molybdenum levels off at 10 to 14 wt% Mo). The cap is one layer for a standard preparation and 1.6 layers for a chelated one (derived: commercial diesel catalysts carry 5.2 to 6.8 Mo per nm² of carrier).
- **What it costs.** Every wt% takes surface and pore volume (law 1): 30 wt% MoO3 with nickel leaves 190 m²/g and 0.40 cm³/g of a 300 m²/g, 0.75 cm³/g support. Molybdenum above the cap is paid for twice: it is idle and it fills pores.

### 3.3 Promoter

- **What is set:** cobalt or nickel, as wt% of oxide. The shop shows the atomic ratio `r = promoter / (promoter + base metal)`.
- **Law (fit on reads):** the sites count `0.1 + 0.9 (r / 0.3) exp(1 − r / 0.3)` of their best: 0.10 with no promoter, 1 at `r` = 0.3, 0.76 at 0.6.
- **Reads:** the best ratio is 0.23 for nickel (Hensen) and 0.33 for cobalt (Rinaldi 2010: the rate rises to 6 wt% Co at 20 wt% Mo); two commercial catalysts sit at 0.29 and 0.36 (derived, Ma 1994). A promoted pair is 3.3 to 7.1 times the unpromoted metal on one test and 7 to 18 on another.
- **Not modelled yet:** a hot calcination loses promoter into the alumina (nickel or cobalt aluminate). No number was read.

### 3.4 The pair: what it is good at

Per dispersed site, against nickel-molybdenum:

| Pair | Direct route | Hydrogenation route | Hydrogen sulfide constant | Reads behind it |
|---|---|---|---|---|
| Nickel-molybdenum | 1 | 1 | 1 (`K` 48 100 cm³/mol at 370 °C) | The reference (Ma 1994; Korsten and Hoffmann's catalyst) |
| Cobalt-molybdenum | 1 | 0.5 | 0.6 | Equal on dibenzothiophene; nickel is twice cobalt on 4,6-dimethyldibenzothiophene with no hydrogen sulfide (Nakamura 2005) and 1.1 to 1.9 times on hindered compounds (Ma 1994). With 1 % of hydrogen sulfide in the feed nickel keeps 0.30 to 0.36 of its rate, cobalt 0.52 to 0.71. With 300 mg/kg of ammonia cobalt keeps 0.22 on the refractory compound, nickel 0.47 (Nakamura) |
| Nickel-tungsten | 0.7 (recalled) | 2 | 1 | On zeolite Y: polyaromatic saturation 2.0 against nickel-molybdenum's 1.0, cracking activity 1.2 against 0.5, 11 K less for 77 % conversion (US 4,940,530) |
| Molybdenum or tungsten alone | the promoter factor 0.10 | | | 3.3 |

What follows for a player:

- Nickel removes more sulfur than cobalt at every condition in this fit, most on the hindered and refractory classes.
- Cobalt's gain is hydrogen: its hydrogenation strength is half, so it saturates half as much and uses less hydrogen for the same easy sulfur. It also loses less to hydrogen sulfide.
- Tungsten gives the deepest saturation and the most hydrogen use. It suits nitrogen removal ahead of a hydrocracker and the hydrocracker itself.
- Ammonia's effect on each pair is read but not yet in the law.

### 3.5 Additives

| Additive | What it changes | Law and reads |
|---|---|---|
| Phosphorus, as P2O5 | Dispersion and acidity: the hydrogenation route most | By the atomic ratio P/Mo: hydrogenation × `1 + 0.68 x` up to `x = 1` at P/Mo 0.43, falling beyond to 1 at 0.66; direct × `1 + 0.35 min(x, 1.25)`. A fit on Zhao 2020 (nickel-molybdenum on a residue): nitrogen removal 47.1 to 65.6 % at 3.4 wt% P2O5, 58.8 % at 4.2; sulfur 56.9 to 70.1 %, still rising. Commercial diesel catalysts hold P2O5 at 0.15 to 0.30 of their MoO3 by weight. It takes pore volume as any oxide |
| Boron | Acidity and texture | Surface 158 to 142 m²/g at 3.6 wt% B (read); a best near 0.6 wt% B seen only in a search summary. A fit until read: hydrogenation and nitrogen removal × 1.2 at 0.6 wt%, a few acid sites |
| Fluorine | Acidity | Not found. Recalled only: more cracking and nitrogen removal. A fit until read |

### 3.6 Preparation and activation

| Preparation | Per site | Layer cap | Reads |
|---|---|---|---|
| Standard (impregnated, calcined: the type I phase) | direct 1, hydrogenation 1 | 1 layer | The 1994 catalysts |
| Chelated (citric acid, NTA or a glycol; dried, not calcined: the type II phase) | direct 2, hydrogenation 3 | 1.6 layers | 1.5 times on thiophene and 3 times on toluene hydrogenation per molybdenum (Hensen); 2.5 times on dibenzothiophene with citric acid after impregnation, 1.5 times with it in the solution (Rinaldi 2010) |

- A burn returns a chelated catalyst to standard; the shop's rejuvenation restores it (over 90 % of fresh, read).
- **Activation takes real sulfur (derived, stoichiometry to MoS2, WS2, Co9S8, Ni3S2):** 0.446 kg per kg of MoO3, 0.277 per kg of WO3, 0.380 per kg of CoO, 0.286 per kg of NiO. A catalyst of 18 wt% MoO3 and 4 wt% NiO takes 9.2 % of its mass: 9.2 kg of sulfur, 13.5 kg of dimethyl disulfide, per item of 100 kg. Commercial charges are 6 to 8 % (read, patents).
- An oxide catalyst on a sour feed sulfides itself, starting poorer: product sulfur 0.65 to 0.69 wt% against 0.54 to 0.63 presulfided in one test (read, US 4,943,547).

### 3.7 Noble metals

- Platinum, palladium or both, 0.1 to 1 wt% (read examples 0.5 to 0.6), reduced, not sulfided, on an acid support. They replace the sulfided pair in a clean second stage (feed under about 10 mg/kg of sulfur and nitrogen).
- Sulfur: 50 mg/kg in the feed costs 0.5 wt% platinum on zeolite Y about 50 K, and the loss reverses (read, US 6,288,007). Platinum to palladium between 1:3 and 4:1 by weight is the tolerant range (read, US 10,227,539).
- Balance with the acid sites: cracking is "ideal" (one cut per molecule, the most middle distillate) at 0.17 platinum atoms per acid site or more, and poor below 0.03 (read in an abstract, Alvarez 1996).
- The level of their hydrogenation strength against a sulfided pair on one support was not read (Mendes 2020 is being read). Their records are built with the pairs' but their constants wait for that read.

### 3.8 The acid part (hydrocracking)

- **Acid sites.** Alumina none. Silica-alumina 0.1 to 0.3 mmol/g (recalled). Zeolite Y by its unit cell `a`: framework aluminium per unit cell = `115 (a − 24.19 Å)` (read, US 6,635,168), which is 1.1 mmol/g at 24.30 Å and 3.7 at 24.56 Å at most (derived); measured Brønsted sites are 0.49 to 0.90 mmol/g at framework Si/Al 10.9 to 4.6, about a third of that count (read). A catalyst's sites are the zeolite's times its share plus the binder's.
- **Activity.** Read series, each at one conversion on one feed:

  | Series | Temperature needed | Source |
  |---|---|---|
  | Zeolite Y share 20, 50, 70 % | 390, 379.5, 375 °C | US 7,192,900 |
  | Unit cell 24.56, 24.46, 24.30 Å at 20 % zeolite | 380, 381, 390 °C | The same |
  | Amorphous; 10 % zeolite in silica-alumina; 20 % zeolite on alumina | 412, 401, 399 °C | US 4,419,271 |
  | 50 % beta against 50 % zeolite Y, nickel-tungsten | 375 against 380.5 °C | US 5,853,566 |
  | Three amorphous nickel-tungsten catalysts with 0.13, 0.18, 0.43 kg of metal per kg of silica-alumina | 369, 378, 390 °C for 60 % conversion | Kobayashi 2007, read on the paper |

  With the cracking energy of 88 kJ/mol (2.4 % per K) the first two series give a rate that rises as the acid sites to the power 0.3 (derived): 2.5 times the zeolite is 1.29 times the rate. The last series says the metals cover the acid support: twice the metal on the same silica-alumina loses 12 K.
- **Selectivity.** Stangeland's kernel has a shape parameter `B` (positive: small pieces are clipped off and the rest stays middle distillate; negative: molecules break near the middle) and a butane parameter `C`. Fitted on read product splits of the converted oil (check 4c; the patents' cut points are not the cuts', so ±5 wt%):

  | Acid support | Read split: gas / naphtha / kerosene / gas oil | Fitted `B`, `C` | The kernel's split |
  |---|---|---|---|
  | Amorphous silica-alumina, 60 % conversion | 88.7 % in kerosene and gas oil (US 4,419,271) | 1.5 (the scan's edge), 0.37 | 2 / 15 / 37 / 45 |
  | 50 % zeolite Y, unit cell 24.32 Å, 65 % | 3.5 / 34 / 36 / 26.5 (US 5,853,566) | 0.0, 0.6 | 3 / 35 / 33 / 29 |
  | 50 % zeolite beta, 65 % | 10 / 57 / 24 / 9 | −2.5 (the scan's edge), 1.6 | 7 / 52 / 30 / 11 |

  A record per acid support holds its `B` and `C`; a mixed support interpolates by the share of the acid sites each part brings. Also read: 10 % zeolite in silica-alumina keeps 87.4 % middle distillate, 20 % on alumina 75.2 %; zeolite share 50 to 70 % moves it 62.6 to 60.9 wt%.
- **Nitrogen.** Organic nitrogen sits on the acid sites, the strongest first.
  - Read on Kobayashi 2007 (amorphous nickel-tungsten, 14.7 MPa, 370 °C): 0.5, 2, 8 and 16 mg/kg of carbazole nitrogen leave 0.63, 0.46, 0.22 and 0.09 of the rate (read off its Fig. 5) and cost 4, 7, 14 and 26 K. As `1 / (1 + K N)`, `K` is 0.4 to 1.2 per mg/kg (derived). The more active catalyst loses more.
  - The first 2 mg/kg also raise kerosene and gas oil by 2 to 4 wt% at one conversion: the strong sites that crack middle distillate further go first. The paper's advice: about 2 mg/kg for a two-stage unit.
  - It reverses slowly: 50 h on clean feed brought 61 % conversion back of 79 to 82 %.
  - Ammonia is about ten times weaker than carbazole (adsorption constants 0.048 against 0.51 per kPa, quoted there). With 300 mg/kg of nitrogen as ammonia a catalyst with a little zeolite still reaches 70 % conversion at 390 °C; carbazole on top costs 0.27 K per mg/kg up to 20 mg/kg.
  - On a zeolite catalyst, 19 to 538 mg/kg of feed nitrogen cost 39 K (read, US 4,940,530; the two feeds differ in more than nitrogen).

## 4. Composition and fouling

| Wear | What in the recipe sets it | Reads |
|---|---|---|
| Coke | Its level follows the finished surface (0.7 mg per m² on a residue, a fit between two read levels) and rises with acid sites; a stronger hydrogenation function lowers it (fit) | About 10 wt% carbon on a spent distillate hydrocracking catalyst, 3.4 wt% after regeneration. In Newson's model 7 % coke in place of 10 % gives 950 h in place of 650 h |
| Nickel and vanadium deposits | Capacity follows pore volume and pore diameter; life follows how deep the metals reach, so particle size, pore size and activity (review check 3) | A demetallation catalyst of 0.9 to 1.5 cm³/g held 116 wt% of its mass by day 45 and can hold 150 to 200 %; one with 17 % macropores kept its activity where one with 3.7 % lost it faster (US 4,549,957) |
| Nitrogen on acid sites | 3.8 | Reverses in tens of hours |
| Loss of the chelated phase | A burn | 3.6 |
| Sintering | The phase's limit temperature | Review section 4 |
| Poisons the mod's feeds do not carry yet | Silicon from a coker's antifoam: 3 to 6 K of activity per wt% on the catalyst, taken up in proportion to the alumina's surface (read, AFPM 2014). Arsenic, sodium, iron: not read as numbers | No tag exists for them; a later batch |

## 5. Limits and warnings in the shop

Refused:

- Oxides above 40 wt% of the finished catalyst, or a finished pore volume under 0.15 cm³/g ("the pores are full").
- A sulfided pair together with a noble metal in one catalyst.
- Support parts that do not sum to 100 %; a zeolite with no binder.

Shown as warnings, with the number:

- Base metal above the layer cap ("N % of the molybdenum is not dispersed").
- Promoter ratio outside 0.2 to 0.4; phosphorus to molybdenum above 0.5.
- A finished pore diameter under three times the largest carrier of the chosen test feed (4.4 to 5 nm carriers in a residue).
- Crush strength under what the chosen bed height needs (plan 3.2).
- A noble metal with a test feed above 10 mg/kg of sulfur.

## 6. Reference recipes

Presets of the shop, each a read composition. Oxides in wt% of the finished catalyst.

| Preset | Metals | Support and texture | Source |
|---|---|---|---|
| Cobalt-molybdenum, 1994 | 14.9 MoO3, 4.4 CoO | Alumina; 268 m²/g, 0.53 cm³/g; four-leaf 1.3 mm | Ma 1994, Table 2 |
| Nickel-molybdenum, 1994 (the kinetics' reference) | 14.9 MoO3, 3.1 NiO | Alumina; 273 m²/g, 0.52 cm³/g | The same |
| Nickel-molybdenum-phosphorus, diesel | 11.9 MoO3, 2.8 NiO, 1.1 P2O5 | Alumina; 230 to 250 m²/g, 0.78 to 0.92 cm³/g; 1.3 mm trilobe | A commercial catalyst in an open paper (review section 7) |
| Nickel-molybdenum-phosphorus, ultra-low sulfur, chelated | 23.0 to 27.7 MoO3, 4.4 to 5.0 NiO, 4.0 to 4.3 P2O5 | Alumina carrier of 271 m²/g, 0.75 cm³/g, 8.7 nm | US 11,420,193 |
| Cobalt-molybdenum-phosphorus, ultra-low sulfur, chelated | 26.1 to 26.4 MoO3, 4.8 CoO, 4.2 to 4.4 P2O5 | The same carrier | The same |
| Cobalt-molybdenum, selective naphtha | 5.2 MoO3, 1.5 CoO (a commercial one: 20.5, 4.9) | Alumina, 8.7 nm (7.7 nm) | US 6,013,598 |
| Nickel-molybdenum, residue | 15.0 MoO3, 3.0 NiO, no phosphorus | Alumina; 240 m²/g, 0.84 cm³/g, median 9.9 nm, 27 to 30 % of the pore volume above 25 nm | US 5,928,499 |
| Demetallation | 4 MoO3 (3.5 to 8 oxides in all) | Alumina; 150 to 190 m²/g, 0.9 to 1.5 cm³/g of which 0.1 to 0.5 in macropores | US 4,549,957 |
| Residue desulfurisation | 15 MoO3, 3.5 NiO (taken) | Alumina; 204 m²/g, 0.613 cm³/g, 12 nm | Texture read (Chen 2022); metals a fit |
| Tail-gas cobalt-molybdenum | 13.9 MoO3, 3.1 CoO | Alumina spheres | A patent example (review section 7) |
| Nickel-tungsten on silica-alumina, hydrocracking for distillate | 10 to 22 W, 1 to 2 Ni (as metal) | Amorphous silica-alumina, 0.13 to 0.43 kg of metal per kg of it | Kobayashi 2007, Table 3 |
| Nickel-tungsten on zeolite Y | 19 W, 4 Ni | 50 % zeolite Y of 24.32 Å in alumina | US 5,853,566 |
| Midbarrel | 22 WO3, 5 NiO | 10 % zeolite in silica-alumina | A commercial family in patents |
| Second stage, noble | 0.5 Pt, or platinum with palladium | Zeolite Y with a binder | US 6,288,007 |

Not found as numbers: a vacuum gas oil pretreat catalyst, a straight-run naphtha catalyst, guard and grading material.

## 7. What a recipe does: the law check's sweeps

Check 7 of `tools/catalyst-law/law.mjs`. A gamma alumina of 0.75 cm³/g and 10 nm (300 m²/g), a 1.3 mm trilobe, standard preparation, nickel at the ratio 0.3 unless stated. Sulfur left on the medium crude's diesel (0.93 wt%) at 345 °C, 6 MPa, 1.67 h⁻¹, 400 Nm³/m³.

**Loading.**

| MoO3, NiO wt% | Finished surface, pore volume, pore diameter | Layer full | Sites against the reference | Sulfur left |
|---|---|---|---|---|
| 6, 1.3 | 278 m²/g, 0.68 cm³/g, 9.8 nm | 22 % | 0.40 | 1140 mg/kg |
| 10, 2.2 | 263, 0.63, 9.6 | 38 % | 0.67 | 619 |
| 14, 3.1 | 249, 0.59, 9.4 | 56 % | 0.94 | 356 |
| 18, 4.0 | 234, 0.54, 9.2 | 77 % | 1.21 | 208 |
| 22, 4.9 | 219, 0.49, 9.0 | 100 % | 1.48 | 121 |
| 26, 5.8 | 205, 0.45, 8.7 | 127 % | 1.38 | 124 |
| 30, 6.7 | 190, 0.40, 8.4 | 157 % | 1.28 | 127 |
| 34, 7.6 | 175, 0.35, 8.1 | 193 % | 1.18 | 132 |

**Promoter** (18 wt% MoO3). Ratio 0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6 (NiO 0, 1.0, 2.3, 4.0, 6.2, 9.4, 14.0 wt%): 2441, 419, 243, 208, 216, 243, 280 mg/kg.

**Pair** (equal atoms of base metal: 18 wt% MoO3 or 29 wt% WO3).

| Pair | 3 MPa | 6 MPa | 10 MPa | Hydrogenation strength |
|---|---|---|---|---|
| Nickel-molybdenum | 334 mg/kg | 208 | 178 | 1.21 |
| Cobalt-molybdenum | 578 | 379 | 306 | 0.60 |
| Nickel-tungsten | 88 | 39 | 31 | 2.42 |

Nickel against cobalt as the gas rate falls and the hydrogen sulfide rises (4 MPa, 1.67 h⁻¹): 1000, 400, 200, 100 Nm³/m³ leave 183, 234, 325, 514 mg/kg on nickel and 392, 435, 507, 645 on cobalt. Nickel's lead shrinks from 2.1 to 1.25 times.

**Preparation and phosphorus.**

| Recipe | Sulfur left |
|---|---|
| 18 wt% MoO3, standard | 208 mg/kg |
| 18 wt% MoO3, chelated | 9 |
| 26 wt% MoO3, standard (the layer 127 % full) | 124 |
| 26 wt% MoO3, chelated | 1 |
| 18 wt% MoO3 with 1, 2, 4, 6 wt% P2O5 (P/Mo 0.11, 0.23, 0.45, 0.68) | 150, 107, 63, 146 |

**Pore diameter of the support** (0.75 cm³/g, 18 wt% MoO3), on the diesel and on calibration 2's residue at 400 °C, 9.81 MPa, 0.5 h⁻¹, at the start of a run:

| Support | Finished | Layer full | Diesel | Residue: sulfur, metals removed |
|---|---|---|---|---|
| 6 nm, 500 m²/g | 390 m²/g, 5.5 nm | 46 % | 211 mg/kg | 87 %, 26 % |
| 8 nm, 375 | 292, 7.4 | 61 % | 209 | 95 %, 83 % |
| 10 nm, 300 | 234, 9.2 | 77 % | 208 | 97 %, 99 % |
| 14 nm, 214 | 167, 12.9 | 107 % | 237 | 97 %, 100 % |
| 20 nm, 150 | 117, 18.5 | 153 % | 428 | 94 %, 100 % |
| 30 nm, 100 | 78, 27.7 | 230 % | 736 | 87 %, 100 % |

The same loading that sits well on a fine-pored support overfills a wide-pored one: a wide-pore residue catalyst carries little metal for that reason, as the read demetallation catalysts do (4 wt% MoO3). The metals' removal here is at the start of a run; the life behind it is review check 3.

## 8. Records and fields

Datapack records, so that a later catalyst adds data and no code:

| Record | Holds |
|---|---|
| `catalyst/supports/<id>` | Skeleton density; the ranges of area, pore volume and pore diameter it is made with; atoms per nm² of one layer; its promotion strength; acid sites per gram or, for a zeolite, the unit cell law; the kernel's `B` and `C`; largest temperature; whether a burn regenerates it |
| `catalyst/phases/<id>` | Oxide formula, molar mass and density; role (base, promoter, noble); the sulfide it forms and the sulfur that takes |
| `catalyst/pairs/<id>` | Direct and hydrogenation strength per site; the hydrogen sulfide constant's factor; later the nitrogen sensitivity |
| `catalyst/additives/<id>` | The curve of each function against its ratio to the base metal; acid sites it adds |
| `catalyst/preparations/<id>` | Factors per function; the layer cap; what a burn does to it |

The item's design (saved facts, replacing the composition rows of the plan's section 3.1): support id; silica share; zeolite id, share and unit cell; the support's pore volume, pore diameter and macropore share; base metal and its oxide wt%; promoter and its oxide wt%; additives with wt%; noble metals with wt%; preparation; state at delivery; form, size, length ratio; name.

Derived and shown, never saved: finished texture, layer coverage, sites, each function's strength, acid sites, pellet and bulk density, items per m³ of bed, sulfur to activate.

## 9. Status of each link, and what package K0 still settles

| Link | Status |
|---|---|
| Finished texture from support and loading | Law; checked on one read pair within 8 and 14 % |
| Layer capacity; flat above it | Read |
| Chelated cap of 1.6 layers | Derived from read commercial loadings |
| Promoter curve | Fit through read best ratios and promotion factors |
| Nickel against cobalt: hydrogenation 0.5, hydrogen sulfide 0.6 | Fit through two read data sets |
| Nickel-tungsten | Hydrogenation read on a zeolite catalyst; direct route recalled |
| Route shares of the sulfur classes | Fit; the fetched route kinetics will replace them |
| Chelated factors 2 and 3 | Read (three measurements, 1.5 to 3) |
| Phosphorus | Fit through one read series on a residue |
| Boron, fluorine | Fits; not read |
| Zeolite acid sites from the unit cell | Read law; the measured share of that count is a fit |
| Cracking rate as acid sites to the power 0.3 | Derived from two read series |
| `B` and `C` by acid support | Fit on three read splits; two sit at the scan's edge |
| Nitrogen on amorphous catalysts | Read on the paper; on zeolites one confounded read |
| Noble metals' level | Not read |
| Coke against acid sites and hydrogenation strength | Fit |

Being read now (the owner's second set of papers, 2026-12-11): the route kinetics and their hydrogen dependence, the review of reactivities and pairs, the type II paper, four hydrocracking catalyst papers, three on residue catalyst ageing. Their numbers replace fits of this table where they can; this document and the law check are then revised.
