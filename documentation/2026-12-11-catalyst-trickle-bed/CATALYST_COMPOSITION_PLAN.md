# Catalyst composition: what a catalyst is made of, and what each part does to the kinetics

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-11, revision 3 (the owner's second and third sets of papers read, the law check run again). It expands section 3.1 of [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) after the owner's "not enough details on the catalyst composition" and "how do they affect the reaction kinetics?". The research behind it: [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md); the numbers of section 7: check 7 of `tools/catalyst-law/law.mjs`. A design for the owner to judge; no code.

Marks: **read** (seen on the paper, patent or page named), **derived** (arithmetic on read values), **recalled** (from memory, not seen), **fit** (a game law, with the read values it stands between). The composition reads of sections 3 and 6 were made by subagents, on patents through a page reader and on the fetched papers; a single value can carry a transcription slip (one was found: section 3.4), and each one is read again on its page before it becomes a record (package K1's records; package K0 read again the ones its fits rest on). Read on the pages by the main thread: Kobayashi 2007, and the numbers of Vanrysselberghe 1998, Girgis and Gates 1991, Tamm 1981 and Dautzenberg 1978 used here.

## 1. Summary

1. **A recipe has six parts.** The support and its texture; the base metal (molybdenum or tungsten) and its loading; the promoter (cobalt or nickel) and its ratio; additives (phosphorus, boron, fluorine); the preparation (standard or chelated); and, for cracking, the acid part (silica-alumina, a zeolite's share and unit cell). Noble metals replace the sulfided pair in clean service. Form and size are in the plan's section 3.1.
2. **Each part enters the rate law at one place** (section 2). The rate of a reaction is the measured constant of a reference catalyst, times the recipe's number of sites, times the strength of the function that reaction uses, times the share of the pellet that works, divided by the inhibition terms.
3. **What the recipe changes, in numbers** (section 7, on diesel at 345 °C and 6 MPa unless stated):
   - Loading: 6, 14 and 22 wt% MoO3 leave 1109, 336 and 111 mg/kg of sulfur. Above one full layer on the surface (22 wt% on this support) more molybdenum gives nothing, unless the preparation is chelated.
   - Promoter: none, 0.1, 0.3 and 0.6 of the metal atoms as nickel leave 819, 302, 194 and 210 mg/kg. The promoter acts by route: it lifts the easy class about 6 times and the refractory class about 2, as read (3.4).
   - Pair: nickel-molybdenum 194, cobalt-molybdenum 330 mg/kg; their hydrogenation strength, which sets nitrogen removal, saturation and hydrogen use, is 1.2 and 0.6. Nickel-tungsten's is read on a zeolite catalyst only (2.4); no sulfur comparison was read for it.
   - Preparation: chelated in place of standard leaves 11 mg/kg in place of 194.
   - Phosphorus on a standard catalyst: 2 and 4 wt% P2O5 leave 101 and 59 mg/kg; 6 wt% is past the best and leaves 72.
   - Whole recipes as read: the nickel-molybdenum of 1994 reaches 10 mg/kg at 382 °C. A modern nickel-molybdenum-phosphorus reaches it at 359 °C if made standard and 339 °C if chelated, its cobalt twin at 371 and 350 °C; the patent's preparation was not read. A plant reports 8 to 14 mg/kg at 335 to 355 °C on a catalyst it does not state: between the two preparations.
   - Pore size of the support, at one pore volume: diesel does not care from 6 to 10 nm, then loses sites (14 nm: 222 mg/kg; 30 nm: 708). A residue wants 10 to 14 nm for its sulfur and 14 nm for its metals at the start of a run: 6 nm removes 40 % of the metals, 8 nm 50 %, 10 nm 74 % and 14 nm 87 %.
   - Acid support, read at 60 to 65 % conversion: an amorphous silica-alumina gives 89 % middle distillate, 50 % zeolite Y 63 %, 50 % zeolite beta 33 %; the zeolites run 10 to 35 K lower. The kernel gives 81, 62 and 40 %.
4. **What rests on what.** The loading law, the layer capacity, the best promoter ratio, nickel against cobalt, the chelated factors, phosphorus, activity against zeolite share, the product splits and nitrogen on the acid sites are read numbers with a fit through them. The share of each sulfur class by route and the promoter by route are fits inside the reads. Boron, fluorine, supports other than alumina and the noble metals' level are fits on trends. Nitrogen's inhibition of the sulfur reactions is read but has no term: a stated fit (section 9).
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
| `C`, `h` | The class's concentration in the liquid and the hydrogen term, the dissolved hydrogen to the power 0.45 for the sulfur classes (plan T5, T13) | The feed; pressure only through the hydrogen's solubility |
| `I` | Inhibition by dissolved hydrogen sulfide, weighed by the hydrogen ratio to the power 0.2, `(1 + K C_H2S (C_H2 of Ma / C_H2)^0.2)²` with the pair's `K` (plan T13); organic nitrogen on the acid function, `1 + 0.6 N` (`N` in mg/kg; 3.8). No nitrogen term on the sulfur reactions (a stated fit) | The pair (3.4), the acid part (3.8) |

Four functions, and the reactions on them:

| Reaction | Direct route | Hydrogenation route | Acid sites | Status |
|---|---|---|---|---|
| Easy sulfur (sulfides, thiophenes, unhindered dibenzothiophenes) | 0.85 | 0.15 | | Fit inside the reads (3.4) |
| Hindered sulfur (one alkyl group next to the sulfur) | 0.55 | 0.45 | | Fit between the two reads |
| Refractory sulfur (two) | 0.30 | 0.70 | | Fit inside the reads (3.4) |
| Sulfur bound in resins and asphaltenes | 0.5 | 0.5 | | Fit |
| Nitrogen removal, saturation of aromatics | | 1 | | Recalled |
| Nickel and vanadium removal | on any sulfide site | | | Fit; deposits keep 30 % of a covered site's activity |
| Hydrocracking | | keeps the pieces saturated | 1 | 3.8 |

A reaction's `F` is the mix of its row: for refractory sulfur on cobalt-molybdenum, `0.3 × 1 + 0.7 × 0.5 = 0.65` of nickel-molybdenum's. The shares are on the nickel-molybdenum reference.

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
- **Law 1, the finished texture (mass and volume).** With `w` the oxides' share of the finished catalyst: surface `S = S_support (1 − w)`; pore volume `V = V_support (1 − w) − Σ w_k / ρ_k` (MoO3 4.69, WO3 7.16, NiO and CoO 6.6, P2O5 2.39 g/cm³, recalled); pore diameter `4000 V / S`. Checked on a read pair (Rinaldi 2010): 30 wt% MoO3 on 180 m²/g and 1.26 cm³/g gives 126 m²/g and 0.82 cm³/g by the law; 116 and 0.72 measured (8 and 14 % off).
- **Law 2, the layer.** One layer is 4.2 atoms per nm² of the finished surface (read for molybdenum; taken for tungsten): 0.100 g MoO3 or 0.161 g WO3 per 100 m². Sites rise in proportion to the loading up to the cap and stay flat above it (read, Hensen: activity per molybdenum levels off at 10 to 14 wt% Mo). The cap is one layer for a standard preparation and 1.6 layers for a chelated one. The 1.6 is a fit: with the per-site factor of 1.5 it gives 2.4 times where citric acid brought 2.5 on a catalyst at 2.7 layers. The layers above the first add sites of the direct route only (3.6). Commercial diesel catalysts carry 5.2 to 6.8 Mo per nm² of carrier, 1.2 to 1.6 layers (derived; their preparation was not read).
- **What it costs.** Every wt% takes surface and pore volume (law 1): 30 wt% MoO3 with nickel leaves 190 m²/g and 0.40 cm³/g of a 300 m²/g, 0.75 cm³/g support. Molybdenum above the cap is paid for twice: it is idle and it fills pores.

### 3.3 Promoter

- **What is set:** cobalt or nickel, as wt% of oxide. The shop shows the atomic ratio `r = promoter / (promoter + base metal)`.
- **Law (fit on reads), by route:** with `v = (r / 0.3) exp(1 − r / 0.3)`, the direct route counts `0.07 + 0.93 v` of its best and the hydrogenation route `0.68 + 0.32 v`: 0.07 and 0.68 with no promoter, 1 at `r` = 0.3, 0.75 and 0.92 at 0.6. The two unpromoted values are a fit on Egorova's lifts with the route shares of section 2: the promoter lifts the easy class 6.2 times (read 6 to 10 on dibenzothiophene) and the refractory class 2.0 (read about 2 on the dimethyl compound).
- **Reads:** the best ratio is 0.23 for nickel (Hensen) and 0.33 for cobalt (Rinaldi 2010: the rate rises to 6 wt% Co at 20 wt% Mo); two commercial catalysts sit at 0.29 and 0.36 (derived, Ma 1994). A promoted pair is 3.3 to 7.1 times the unpromoted metal on one test and 7 to 18 on another.
- **Not modelled yet:** a hot calcination loses promoter into the alumina (nickel or cobalt aluminate). No number was read.

### 3.4 The pair: what it is good at

Per dispersed site, against nickel-molybdenum:

| Pair | Direct route | Hydrogenation route | Hydrogen sulfide constant | Reads behind it |
|---|---|---|---|---|
| Nickel-molybdenum | 1 | 1 | 1 (`K` 48 100 cm³/mol at 370 °C) | The reference (Ma 1994; Korsten and Hoffmann's catalyst) |
| Cobalt-molybdenum | 1 | 0.5 | 0.6 | Equal on dibenzothiophene; nickel is twice cobalt on 4,6-dimethyldibenzothiophene with no hydrogen sulfide (Nakamura 2005) and 1.1 to 1.9 times on hindered compounds (Ma 1994). With 1 % of hydrogen sulfide in the feed nickel keeps 0.30 to 0.36 of its rate, cobalt 0.52 to 0.71. With 300 mg/kg of ammonia cobalt keeps 0.22 on the refractory compound, nickel 0.47 (Nakamura) |
| Nickel-tungsten | 0.7 (recalled) | 2 | 1 | On zeolite Y: polyaromatic saturation 2.0 against nickel-molybdenum's 1.0, cracking activity 1.2 against 0.5, 11 K less for 77 % conversion (US 4,940,530) |
| Molybdenum or tungsten alone | 0.07 | 0.68 | | 3.3 |

What the second set of papers says on the routes:

- **Shares.** On cobalt-molybdenum at 300 °C dibenzothiophene's direct route is 2.8e-5 L/(g s) and its hydrogenation route 4.2e-8 (Girgis and Gates 1991, Fig. 7, read on the page; the subagent's note had 4.2e-6). On nickel-molybdenum the direct route is only 2.5 times the other, at 1.5 times the hydrogen. On cobalt at 573 K the direct sites take dibenzothiophene, the 4-methyl and the 4,6-dimethyl compound as 1 : 0.18 : 0.020 and the hydrogenation sites as 1 : 6.3 : 7.4 (derived from Vanrysselberghe 1998, Table 3). The model's shares lie inside this bracket, and its factor 2 between nickel and cobalt is the one the measured total rates give; the two route reads alone would give far more.
- **Hydrogen sulfide.** Vanrysselberghe's rate equations for cobalt put it on the direct sites only. The measured comparisons show it on both routes, more on nickel: with 1 % in the feed nickel keeps 0.30 of its rate on dibenzothiophene and 0.34 on the dimethyl compound, cobalt 0.52 and 0.68. The law keeps one term per pair.
- **Nitrogen: read; no term in the sulfur law (a stated fit).** On the sulfide, organic nitrogen adsorbs two orders above sulfur compounds, aromatics and hydrogen sulfide, and ammonia under organic nitrogen: 990 per atm for quinoline, 510 for carbazole, 65 for ammonia at 360 °C on nickel-molybdenum (Girgis and Gates, Table XXV). It slows the hydrogenation route most (Topsøe 2007). No measured series of sulfur removal against organic nitrogen was read; the class constants hold at a diesel's own nitrogen.

What the third set says (Egorova and Prins 2004, read on the page: 8 wt% Mo with 3 wt% nickel or cobalt or none; 340 °C, 4.8 MPa; hydrogen sulfide none added, 10, 35, 100 kPa):

- **Shares by route.** Direct share of dibenzothiophene: 0.88, 0.85, 0.82, 0.68 on nickel-molybdenum; 0.92, 0.81, 0.78, 0.70 on cobalt-molybdenum; 0.76 to 0.38 on molybdenum alone. Of the 4,6-dimethyl compound: 0.40, 0.31, 0.27, 0.25; 0.38 to 0.11; 0.22 to 0.14. The model's 0.85 (easy) and 0.30 (refractory) on nickel sit inside them; the hindered class's 0.55 lies between.
- **Nickel against cobalt, total rate.** Dibenzothiophene 1.6, 2.5, 1.1, 1.25; the dimethyl compound 1.25, 1.1, 0.92, 0.89: cobalt is ahead above about 30 kPa of hydrogen sulfide. The model's 1.08 and 1.54 at low hydrogen sulfide lie inside the three measured sets (this one, Ma's and Nakamura's).
- **The promoter.** Over molybdenum alone it raises dibenzothiophene's rate 9.3 times (nickel) and 5.7 times (cobalt), and the dimethyl compound's only 2.2 and 1.8 times: it mostly lifts the direct route (6 to 18 times) and little the hydrogenation route (1.2 to 4.7 times). The model's promoter acts by route (3.3): it lifts the easy class 6.2 times and the refractory class 2.0.
- **Hydrogen sulfide by route.** From none to 100 kPa the direct route falls 12 times on nickel and 9 on cobalt (dibenzothiophene), the hydrogenation route 3.5 and 1.8 times. Derived between 10 and 100 kPa: the hydrogenation route sees 0.3 to 0.5 of the direct route's constant on nickel. Ma's rows on a real gas oil run the other way (hindered compounds lose more). The review's check 1 tests both forms; the law keeps one term per pair on both routes, cobalt's constant 0.6 of nickel's.

What follows for a player:

- Nickel removes more sulfur than cobalt at every condition in this fit, most on the hindered and refractory classes.
- Cobalt's gain is hydrogen: its hydrogenation strength is half, so it saturates half as much and uses less hydrogen for the same easy sulfur. It also loses less to hydrogen sulfide.
- Tungsten gives the deepest saturation and the most hydrogen use. It suits nitrogen removal ahead of a hydrocracker and the hydrocracker itself.
- Ammonia's effect on each pair is read but not yet in the law.

### 3.5 Additives

| Additive | What it changes | Law and reads |
|---|---|---|
| Phosphorus, as P2O5 | Dispersion and acidity: the hydrogenation route most | By the atomic ratio P/Mo: hydrogenation × `1 + 0.68 x` up to `x = 1` at P/Mo 0.43, falling to 1.39 at 0.53 and held there (the last read point); direct × `1 + 0.35 min(x, 1.25)`. It does not multiply with a chelated preparation: both act on the bond of the sulfide to the support, and the larger factor counts (a fit). A fit on Zhao 2020 (nickel-molybdenum on a residue): nitrogen removal 47.1 to 65.6 % at 3.4 wt% P2O5, 58.8 % at 4.2; sulfur 56.9 to 70.1 %, still rising. Commercial diesel catalysts hold P2O5 at 0.15 to 0.30 of their MoO3 by weight. It takes pore volume as any oxide |
| Boron and fluorine | Acidity and texture | Not read as a gain: the one paper fetched (Yao 2012) has no catalyst without them. It raises both together on nickel-molybdenum: from 3.5 to 7 wt% F (0.56 to 1.12 wt% B) the surface falls from 171 to 99 m²/g, the acid sites double at 5 wt% and collapse at 7, sulfur removal is best at 5 wt% (1.16 times the lowest content), nitrogen removal falls throughout (0.92, 0.86), cracking falls from 1.4 to 0.4 wt%. Boron alone: surface 158 to 142 m²/g at 3.6 wt% B (read). Fits until read: hydrogenation and nitrogen removal × 1.2 at 0.6 wt% B; fluorine adds acid sites up to 5 wt% and costs surface beyond |

### 3.6 Preparation and activation

| Preparation | Per site | Layer cap | Reads |
|---|---|---|---|
| Standard (impregnated, calcined: the type I phase) | direct 1, hydrogenation 1 | 1 layer | The 1994 catalysts |
| Chelated (citric acid, NTA or a glycol; dried, not calcined: the type II phase) | direct 1.5, hydrogenation 3 | 1.6 layers | 1.5 times on thiophene and 3 times on toluene hydrogenation per molybdenum, on catalysts of 6.2 and 9.6 wt% Mo, under one layer (Hensen). 2.5 times on dibenzothiophene on a cobalt catalyst of 20 wt% Mo, at 2.7 layers (Rinaldi 2010): the model gives 2.4 there, from the cap and 1.5 per site (check 7e). The layers above the first add sites of the direct route only: the hydrogenation route's sites are on the top slab ("only the top layer of multi-stacks will expose the special brim sites", Topsøe 2007), so on a hydrogenation-route reaction the model gives 3.0 there, the largest read (limit 2.5 ± 0.5) |

- Topsøe 2007 names what makes the phase (sulfiding at 600 °C, chelating agents, weakly binding supports) and gives no factor.
- A burn returns a chelated catalyst to standard; the shop's rejuvenation restores it (over 90 % of fresh, read).
- **Activation takes real sulfur (derived, stoichiometry to MoS2, WS2, Co9S8, Ni3S2):** 0.446 kg per kg of MoO3, 0.277 per kg of WO3, 0.380 per kg of CoO, 0.286 per kg of NiO. A catalyst of 18 wt% MoO3 and 4 wt% NiO takes 9.2 % of its mass: 9.2 kg of sulfur, 13.5 kg of dimethyl disulfide, per item of 100 kg. Commercial charges are 6 to 8 % (read, patents).
- An oxide catalyst on a sour feed sulfides itself, starting poorer: product sulfur 0.65 to 0.69 wt% against 0.54 to 0.63 presulfided in one test (read, US 4,943,547).

### 3.7 Noble metals

- Platinum, palladium or both, 0.1 to 1 wt% (read examples 0.5 to 0.6), reduced, not sulfided, on an acid support. They replace the sulfided pair in a clean second stage (feed under about 10 mg/kg of sulfur and nitrogen).
- Sulfur: 50 mg/kg in the feed costs 0.5 wt% platinum on zeolite Y about 50 K, and the loss reverses (read, US 6,288,007). Platinum to palladium between 1:3 and 4:1 by weight is the tolerant range (read, US 10,227,539).
- Balance with the acid sites: cracking is "ideal" (one cut per molecule, the most middle distillate) at 0.17 platinum atoms per acid site or more, and poor below 0.03 (read in an abstract, Alvarez 1996); the plateau starts near 0.02 (Mendes 2020: 0.7 wt% platinum on zeolite Y with 0.82 mmol/g of acid sites).
- Against a sulfided pair (Mendes 2020, hexadecane): the sulfide needs about 1300 metal atoms per free acid site for the same balance, and reaches it only because ammonia leaves it 0.2 to 0.6 % of the acid sites. Its best isomer yield is 34 to 47 %, platinum's 50 %. In clean service only a noble metal balances a zeolite.
- On sulfur compounds (Niquille-Röthlisberger and Prins 2006: 0.5 wt% metal on alumina, 300 °C, 5 MPa, no hydrogen sulfide added). The 4,6-dimethyl compound goes 85 to 99 % by hydrogenation; per gram of catalyst platinum, palladium and their alloy give 1.4, 2.9 and 4.2 times the rate of nickel-molybdenum (8 wt% Mo, 340 °C). Dibenzothiophene goes 70 to 91 % by the direct route at 0.2 to 0.5 of nickel-molybdenum's rate. The alloy turns over 46 per site against 18 (platinum) and 22 (palladium). The comparison is across 40 K and two solvents: a level for the record, not a constant. No hydrogen sulfide series was run.

### 3.8 The acid part (hydrocracking)

- **Acid sites.** Alumina none. Silica-alumina 0.1 to 0.3 mmol/g (recalled). Zeolite Y by its unit cell `a`: framework aluminium per unit cell = `115 (a − 24.19 Å)` (read, US 6,635,168), which is 1.1 mmol/g at 24.30 Å and 3.7 at 24.56 Å at most (derived); measured Brønsted sites are 0.49 to 0.90 mmol/g at framework Si/Al 10.9 to 4.6, about a third of that count (read). The count serves the balance with the metals and the nitrogen it takes to block them; the rate follows the zeolite's share (below).
- **Activity.** Read series, each at one conversion on one feed:

  | Series | Temperature needed | Source |
  |---|---|---|
  | Zeolite Y share 20, 50, 70 % | 390, 379.5, 375 °C | US 7,192,900 |
  | Unit cell 24.56, 24.46, 24.30 Å at 20 % zeolite | 380, 381, 390 °C | The same |
  | Amorphous; 10 % zeolite in silica-alumina; 20 % zeolite on alumina | 412, 401, 399 °C | US 4,419,271 |
  | 50 % beta against 50 % zeolite Y, nickel-tungsten | 375 against 380.5 °C | US 5,853,566 |
  | Three amorphous nickel-tungsten catalysts with 0.13, 0.18, 0.43 kg of metal per kg of silica-alumina | 369, 378, 390 °C for 60 % conversion | Kobayashi 2007, read on the paper |
  | Zeolite share 40, 50, 70, 80 % | 0, −2.8, −5.0, −7.2 K | Ward 1993, Fig. 12 |
  | Amorphous against zeolite at one space velocity | +22 K | Ward 1993, Table 12 |
  | SiO2/Al2O3 of the zeolite 6.5, 9.1, 11.7; and 8.8, 11.3, 61.3 | 0, −5.6, −8.3 K; 399, 398, far above 416 °C | Ward 1993, Tables 22 and 26 |

  With the cracking energy of 88 kJ/mol (2.5 % per K) the two share series give a rate that rises as the zeolite's share to the power 0.25 to 0.3 (derived): twice the zeolite is 1.2 times the rate. The unit cell shows no single trend in activity between 24.56 and 24.30 Å (one series loses 10 K, another gains 8 K, and a very siliceous zeolite is dead), so the model takes activity from the share alone and lets the unit cell act on selectivity and ageing. Kobayashi's series says the metals cover the acid support: twice the metal on the same silica-alumina loses 12 K.
  **The law (2026-12-12, derived from the series above with the cracking energy; law check 4 d):** on the acid function, against the amorphous silica-alumina of Mohanty's constant (1): zeolite Y in alumina `1.35 × (share / 0.2)^0.29`; a support with no kernel does not crack. The power is the first series' (fitted 0.293), the level the third's (20 % zeolite on alumina 13 K under the amorphous: 1.35). It gives 11.2 and 15.4 K for the first series (read 10.5, 15), 26.0 K under the amorphous at 50 % (Ward: 22) and 2.7, 6.7, 8.3 K for Ward's shares (read 2.8, 5.0, 7.2). The acid-site count does not enter the rate. Not modelled: the metals covering the acid support (Kobayashi: 0.80 and 0.59 of the rate, where the oxides' dilution gives 0.96 and 0.79), the unit cell, a zeolite in silica-alumina.
- **Selectivity.** Stangeland's kernel has a rate parameter `A` (1: light cuts crack slowly; 0: they crack on), a shape parameter `B` (1: small pieces are clipped off and the rest stays middle distillate; −2: molecules break in the middle) and a butane parameter `C`. The kernel is a distribution only for `B` from −2 to 1; outside it a cut's share turns negative, and the law check now refuses that. Fitted inside the range on read product splits of the converted oil (check 4c; the patents' cut points are not the cuts', so ±5 wt%):

  | Acid support | Read split: gas / naphtha / kerosene / gas oil | Fitted `A`, `B`, `C` | The kernel's split |
  |---|---|---|---|
  | Amorphous silica-alumina, 60 % conversion | 88.7 % in kerosene and gas oil (US 4,419,271) | 1.0, 1.0 (the range's end), 0.37 | 2 / 18 / 37 / 44: 80.7 % |
  | 50 % zeolite Y, unit cell 24.32 Å, 65 % | 3.5 / 34 / 36 / 26.5 (US 5,853,566) | 1.0, −0.5, 1.0 | 4 / 35 / 34 / 28 |
  | 50 % zeolite beta, 65 % | 10 / 57 / 24 / 9 | 0, −2 (the range's end), 1.2 | 7 / 53 / 27 / 13 |

  Zeolite Y fits. The two others sit at the range's ends: the kernel gives 8 points less middle distillate than the amorphous catalyst and 4 less naphtha than beta. A record per acid support holds its `A`, `B` and `C`; a mixed support interpolates by share. Also read: 10 % zeolite in silica-alumina keeps 87.4 % middle distillate, 20 % on alumina 75.2 %; zeolite share 50 to 70 % moves it 62.6 to 60.9 wt%; zeolite against amorphous 70.3 against 75.9 vol% (Ward 1993); a unit cell of 24.33 in place of 24.55 Å makes 7.1 in place of 9.1 wt% gas and ages a third slower (Ward, Table 16). Three commercial catalysts on one vacuum gas oil at 395 °C: the zeolite one converts 80 % and 49 % of that is naphtha; the amorphous ones convert 28 and 36 %, 85 and 93 % of it distillate (Faraji 2017; not like for like, the zeolite ran behind a guard bed).
- **Nitrogen.** Organic nitrogen sits on the acid sites, the strongest first.
  - Read on Kobayashi 2007 (amorphous nickel-tungsten, 14.7 MPa, 370 °C): 0.5, 2, 8 and 16 mg/kg of carbazole nitrogen leave 0.63, 0.46, 0.22 and 0.09 of the rate (read off its Fig. 5) and cost 4, 7, 14 and 26 K. As `1 / (1 + K N)`, `K` is 0.4 to 1.2 per mg/kg (derived). The law takes `K` = 0.6 per mg/kg on the acid function (a fit): 0.77, 0.45, 0.17 and 0.09 of the rate at 0.5, 2, 8 and 16 mg/kg; ammonia's nitrogen counts a tenth (review check 4). The more active catalyst loses more.
  - The first 2 mg/kg also raise kerosene and gas oil by 2 to 4 wt% at one conversion: the strong sites that crack middle distillate further go first. The paper's advice: about 2 mg/kg for a two-stage unit.
  - It reverses slowly: 50 h on clean feed brought 61 % conversion back of 79 to 82 %.
  - Ammonia is about ten times weaker than carbazole (adsorption constants 0.048 against 0.51 per kPa, quoted there). With 300 mg/kg of nitrogen as ammonia a catalyst with a little zeolite still reaches 70 % conversion at 390 °C; carbazole on top costs 0.27 K per mg/kg up to 20 mg/kg.
  - On a zeolite catalyst, 19 to 538 mg/kg of feed nitrogen cost 39 K (read, US 4,940,530; the two feeds differ in more than nitrogen). Ammonia at 3.8 kPa blocks 99.4 to 99.8 % of a zeolite's acid sites and raises the apparent energy by about 100 kJ/mol (Mendes 2020).

## 4. Composition and fouling

| Wear | What in the recipe sets it | Reads |
|---|---|---|
| Coke | Its level is per mass of catalyst (17.9 g of coke, 15.2 g of carbon, per 100 g at 380 °C and 12 MPa on the reference catalyst) and follows the square root of the finished surface, a weak hydrogenation function (up to 1.6 times with none; no gain above the reference), and a feed term that saturates in the asphaltenes; it falls as the dissolved hydrogen to the power 0.5 and rises with temperature (fitted on eleven measured levels: review, calibration 3). One cover for every function. No term for acid sites: on a vacuum gas oil at 390 °C and 15 MPa the law gives 9.8 wt% of carbon on the used reference catalyst | About 10 wt% carbon on a spent distillate hydrocracking catalyst, 3.4 wt% after regeneration. In Newson's model 7 % coke in place of 10 % gives 950 h in place of 650 h |
| Nickel and vanadium deposits | Capacity follows pore volume and pore diameter; life follows how deep the metals reach, so particle size, pore size and activity (review check 3) | A demetallation catalyst of 0.9 to 1.5 cm³/g held 116 wt% of its mass by day 45 and can hold 150 to 200 %; one with 17 % macropores kept its activity where one with 3.7 % lost it faster (US 4,549,957). A catalyst with macropores holds up to 100 g per 100 g, a one-mode desulfurisation catalyst 10 (Toulhoat 2005). The deposit's mean over its peak is 0.20 on a 1.6 mm extrudate and 0.38 on a 0.8 mm one (Tamm 1981); the model gives 0.54 and 0.71, deeper than measured |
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
| Nickel-molybdenum-phosphorus, ultra-low sulfur (preparation not read) | 23.0 to 27.7 MoO3, 4.4 to 5.0 NiO, 4.0 to 4.3 P2O5 | Alumina carrier of 271 m²/g, 0.75 cm³/g, 8.7 nm | US 11,420,193 |
| Cobalt-molybdenum-phosphorus, ultra-low sulfur (preparation not read) | 26.1 to 26.4 MoO3, 4.8 CoO, 4.2 to 4.4 P2O5 | The same carrier | The same |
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
| 6, 1.3 | 278 m²/g, 0.68 cm³/g, 9.8 nm | 22 % | 0.40 | 1109 mg/kg |
| 10, 2.2 | 263, 0.63, 9.6 | 38 % | 0.67 | 594 |
| 14, 3.1 | 249, 0.59, 9.4 | 56 % | 0.94 | 336 |
| 18, 4.0 | 234, 0.54, 9.2 | 77 % | 1.21 | 194 |
| 22, 4.9 | 219, 0.49, 9.0 | 100 % | 1.48 | 111 |
| 26, 5.8 | 205, 0.45, 8.7 | 127 % | 1.38 | 114 |
| 30, 6.7 | 190, 0.40, 8.4 | 157 % | 1.28 | 117 |
| 34, 7.6 | 175, 0.35, 8.1 | 193 % | 1.18 | 121 |

**Promoter** (18 wt% MoO3). Ratio 0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6 (NiO 0, 1.0, 2.3, 4.0, 6.2, 9.4, 14.0 wt%): 819, 302, 216, 194, 194, 203, 210 mg/kg. The promoter acts by route (3.3): with none the direct route keeps 0.07 and the hydrogenation route 0.68.

**Pair** (equal atoms of base metal: 18 wt% MoO3 or 29 wt% WO3).

| Pair | 3 MPa | 6 MPa | 10 MPa | Hydrogenation strength |
|---|---|---|---|---|
| Nickel-molybdenum | 339 mg/kg | 194 | 145 | 1.21 |
| Cobalt-molybdenum | 538 | 330 | 243 | 0.60 |
| Nickel-tungsten (hydrogenation read on a zeolite catalyst; no sulfur comparison read) | 110 | 45 | 28 | 2.42 |

Nickel against cobalt as the gas rate falls and the hydrogen sulfide rises (4 MPa, 1.67 h⁻¹): 1000, 400, 200, 100 Nm³/m³ leave 181, 229, 315, 492 mg/kg on nickel and 352, 391, 457, 585 on cobalt. Nickel's lead shrinks from 1.9 to 1.19 times.

**Preparation and phosphorus.**

| Recipe | Sulfur left |
|---|---|
| 18 wt% MoO3, standard | 194 mg/kg |
| 18 wt% MoO3, chelated | 11 |
| 26 wt% MoO3, standard (the layer 127 % full) | 114 |
| 26 wt% MoO3, chelated | 3 |
| 18 wt% MoO3 with 1, 2, 4, 6 wt% P2O5 (P/Mo 0.11, 0.23, 0.45, 0.68) | 140, 101, 59, 72 |

**Read recipes** (section 6), sulfur left at 335, 345 and 355 °C, and the temperature for 10 mg/kg:

| Recipe | Finished | Layer full | Sites; direct; hydrogenation | Sulfur left | 10 mg/kg at |
|---|---|---|---|---|---|
| Nickel-molybdenum, 1994 | 273 m²/g, 0.52 cm³/g | 54 % | 1.00; 1.00; 1.00 | 454, 266, 141 mg/kg | 382 °C |
| Nickel-molybdenum-phosphorus (US 11,420,193), standard | 179, 0.42 | 139 % | 1.20; 1.27; 1.53 | 131, 54, 17 | 359 °C |
| The same, chelated | 179, 0.42 | 139 % | 1.67; 1.50; 2.17 | 19, 4, 1 | 339 °C |
| Cobalt-molybdenum-phosphorus (US 11,420,193), standard | 175, 0.40 | 150 % | 1.17; 1.27; 0.77 | 255, 136, 61 | 371 °C |
| The same, chelated | 175, 0.40 | 150 % | 1.75; 1.50; 1.01 | 62, 20, 5 | 350 °C |

The patent's preparation was not read, so its two recipes run both ways. The plant anchor is 8 to 14 mg/kg at 335 to 355 °C on a catalyst it does not state: it lies between the two preparations of either recipe. A plant catalyst's age, which the model lacks, would move every row up in temperature; nitrogen has no term in the sulfur law (3.4).

**Pore diameter of the support** (0.75 cm³/g, 18 wt% MoO3), on the diesel and on calibration 2's residue at 400 °C, 9.81 MPa, 0.5 h⁻¹, at the start of a run:

| Support | Finished | Layer full | Diesel | Residue: sulfur, metals removed |
|---|---|---|---|---|
| 6 nm, 500 m²/g | 390 m²/g, 5.5 nm | 46 % | 197 mg/kg | 87 %, 40 % |
| 8 nm, 375 | 292, 7.4 | 61 % | 195 | 96 %, 50 % |
| 10 nm, 300 | 234, 9.2 | 77 % | 194 | 98 %, 74 % |
| 14 nm, 214 | 167, 12.9 | 107 % | 222 | 98 %, 87 % |
| 20 nm, 150 | 117, 18.5 | 153 % | 407 | 95 %, 84 % |
| 30 nm, 100 | 78, 27.7 | 230 % | 708 | 89 %, 76 % |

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

## 9. Status of each link after package K0

| Link | Status |
|---|---|
| Finished texture from support and loading | Law; checked on one read catalyst within 8 and 14 % |
| Layer capacity; flat above it | Read |
| Chelated cap of 1.6 layers | Fit: with the per-site factor it gives 2.4 against Rinaldi's 2.5 on the direct route; the layers add no hydrogenation sites (read, Topsøe 2007), so that route keeps its 3 |
| Promoter curve | Fit through read best ratios and promotion factors |
| Nickel against cobalt: hydrogenation 0.5, hydrogen sulfide 0.6 | Fit through two read data sets (Ma 1994, Nakamura 2005) |
| Nickel-tungsten | Hydrogenation read on a zeolite catalyst; direct route recalled; no sulfur comparison read |
| Route shares of the sulfur classes | Fit inside the reads: direct 0.85, 0.55, 0.30 against 0.68 to 0.88 for dibenzothiophene and 0.25 to 0.40 for the dimethyl compound, read on nickel-molybdenum (Egorova) |
| Hydrogen sulfide: one term per pair on both routes | Fit. Egorova's model compounds say the hydrogenation route sees 0.3 to 0.5 of it; Ma's gas oil says the hindered compounds lose more. On the pilot's sixteen points the forms tie (review, check 1) |
| Promoter factor by route | Fit on two reads: lifts of 6.2 on the easy class and 2.0 on the refractory class against 6 to 10 and about 2 read |
| Nitrogen on the sulfur reactions | Read (adsorption constants, cobalt against nickel); no term, a stated fit: no measured series of sulfur removal against organic nitrogen was read |
| Chelated factors 1.5 and 3 | Read (Hensen) |
| Phosphorus | Fit through one read series on a residue; does not multiply with a chelated preparation (a fit) |
| Boron, fluorine | Fits; the paper read has no additive-free catalyst |
| Zeolite acid sites from the unit cell | Read law; the measured share of that count is a fit |
| Cracking rate as the zeolite's share to the power 0.25 to 0.3 | Derived from two read series |
| Unit cell against activity | No single trend in the reads; not in the law |
| `A`, `B` and `C` by acid support | Fit on three read splits; zeolite Y fits, the amorphous and the beta sit at the kernel's ends |
| Nitrogen on amorphous cracking catalysts | Read on the paper; the law's 0.6 per mg/kg a fit on it; on zeolites one read at one ammonia pressure and one confounded read |
| Noble metals | Balance with the acid sites read; level on sulfur compounds read at 300 °C against the sulfides at 340 °C |
| Coke against the surface and the hydrogenation strength | Fit on eleven measured levels (review, calibration 3) |
| Coke against acid sites | No term: the law gives 9.8 wt% of carbon on a vacuum gas oil against a read 10 wt% on a hydrocracking catalyst with acid sites; two reads on fluorine disagree (plan, section 11) |

The second set of papers did not hold three things the fetch list promised: Kabe 1992 prints no energies, Topsøe 2007 no type II factor, Stangeland and Kittrell 1972 nothing on the kernel's parameters. The review's section 8.1 lists what each paper gave.
