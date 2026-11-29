# Cleaning by procedure, not by a key: plan

The owner, 2026-11-29: "remove these kind of manual cleaning button, and implement a decoking procedure with IRL practice as reference, design first". A design for the owner's choices; nothing is built.

## 1. What the game has today (read from the code)

| Deposit | Where | Grows from | Leaves by a procedure | Leaves by a key |
|---|---|---|---|---|
| Coke (kg/m² of clean wall) | a heat side's wall | surface coking of an oil side (`Reactions.depositRate`, the tag pass) | **steam and air through the side**: the burn of CK-2 (`science/combustion/Decoke`, `Reactions`): CO2 and CO made, oxygen used, heat into the gas | the heat page's Clean |
| Salt (kg/m²) | a heat side's wall | ammonium chloride below its dew point (WP4d-3) | **water through the side** washes it back into the stream (WP4d-3) | Clean |
| Scale (m²K/W, `fouling`) | a heat side's wall | Kern–Seaton: water and the particulate share (`FoulingLaw`) | only down to its clean-water asymptote (1.75e-4, 3.5e-4 above 50 °C); an oil side's never falls (S8) | Clean |
| Tray fouling `f` (0 to 1) | a column | inert solids moved to the bottoms, and 40 % of the coke the sump makes (`BottomSite.DEPOSIT_SHARE`); the deposit's kilograms leave the books as destroyed | **none**; `f` never falls by itself | the column's Clean (Operation page, assembly screen) |

The keys to remove:

- the heat page's Clean (`HeatControlColumn.deposit`, an exchanger's, a kettle's, an air cooler's or a still's side);
- the fired heater's Clean coils (`HeatControlColumn`, `in.burners()`);
- the column's Clean (`OperationColumn`, `AssemblyScreen`, `AssemblyNetwork.Action.CLEAN`).

Behind those keys: `FluidNetwork.CleanPayload`, `FluidWorldAuthority.queueUnitClean`, `queueClean` and `queueColumnClean`, `Integrity.queueClean` and `clean`, `ColumnOperation.queueClean`, the `CLEANED` outcome and their texts and tours. Repair (a new wall after corrosion) is not cleaning and stays unless the owner says otherwise (open question Q6).

Once the keys go, two deposits have no way out: a heat side's scale and a column's tray fouling. Those two are what this plan designs.

## 2. Real practice (sources in section 7)

- **Furnace coils**: steam-air decoking, with the air raised step by step and the CO2 in the effluent followed. Mechanical pigging is the other way. The game has the steam-air burn.
- **Exchangers**:
  - Scale: chemical cleaning by an inhibited acid circulated through the side, typically about 10 % HCl with a corrosion inhibitor. One patented exchanger case took 6 h with acid added stepwise until pH 4. A boiler-tube study dissolved about 250 g/m² of scale in 30 min at 5 % HCl and 60 °C. Circulating matters: it takes the scale layer by layer, and standing acid plugs the side.
  - Particulates and soft deposits: hydroblasting with the bundle pulled, at a turnaround.
  - Salt: an online water wash.
- **Columns**:
  - Turnaround practice: drain, steam out (isolated, purged, then steamed before air goes in), then mechanical removal: hydroblasting, chipping, or replacing the packing of a coked wash bed.
  - Online circulation cleaning with solvents or cleaning chemicals removes part of the fouling without a shutdown. Vendors claim a unit in about 24 h, including vacuum and visbreaker bottom sections. Independent sources say online cleaning rarely removes all of it: liquid-phase cleaning misses the undersides of trays and packing, and solvents lack the strength for hard coke.
  - Salt on top trays: a water wash, effective only where water is liquid.
  - Burning a column's coke with air is not practice: trays and packing are not built for the heat, and iron sulfide scale is pyrophoric once air gets in. I found no source for it (searched, none).

## 3. The design

### 3.1 Column tray deposit: kilograms, by kind

Today `f` is a share with no mass behind it. A wash has to remove kilograms, so the column keeps its deposit as two new facts, in kg per m² of tray deck:

- `cokeDeposit`: the sump coke's 40 %, which today leaves the books as destroyed, now kept;
- `solidsDeposit`: the inert solids. The share law's approach to `min(1, φ/0.02)` becomes a mass approach to `f∞ × M_FULL` on the same time scale.

`f = min(1, (coke + solids) / M_FULL)` with `M_FULL` = 6 kg/m², about 5 mm of coke at 1 200 kg/m³, which costs the trays the 40 % of capacity they lose today at `f` = 1. Example: a 3.0 m crude column with 30 trays has about 170 m² of deck, so 1.0 t of deposit at `f` = 1. `trayFouling` stays a fact with its meaning (0 to 1) and is written from the masses. An older save with `f` > 0 and no masses reads as solids only. The mod is unreleased (owner, 2026-11-24).

Conservation: the coke and solids kept on the trays are the kilograms the bottoms did not receive. A wash returns them to a stream as tags (`coke_fines`, the solids' own), exactly.

### 3.2 Column procedures (owner's choice C1)

Each option reads the column's own tray liquid from its last cycle: its rate per m² of deck and its composition.

- **C1-A: two online washes (recommended).**
  - Water wash: free water on the trays carries the loose solids to the bottoms at `dm_s/dt = −k_w (L_w / L_ref) m_s`, with `k_w` = 1 /h at `L_ref` = 10 m³ per m² of deck per hour. At that load 95 % is out in 3 h. The 3 m column then takes 56 m³/h of water, about 170 m³.
  - Solvent wash: an aromatic liquid on the trays (benzene, toluene, xylenes and ethylbenzene by their mass share `x_ar`) dissolves the coke at `dm_c/dt = −k_s(T) x_ar m_c`, with `k_s` = 0.10 /h at 150 °C and doubling each 20 K. Pure aromatic at 150 °C takes 90 % in 23 h, the vendors' "about 24 h". The coke leaves as `coke_fines` in the bottoms.
  - Both run while the column runs, at whatever feed the player gives it: a water or solvent feed, or both.
- **C1-B: C1-A plus hard coke.** The same washes, but a share `H` of the coke (proposed 25 %) is hard and no solvent takes it. That share leaves only by a turnaround (C1-C). This matches the practice: online cleaning rarely gets it all.
- **C1-C: turnaround, procedure-gated.** The column stopped, then three conditions: steamed out (hydrocarbons in its vapour below 1 % by volume after steam through it; real 24 to 48 h, game at its time factor), drained, then a hydroblast. The hydroblast is a timed engine event that the Equipment Constructor starts only when the first two hold. It consumes water (200 L per m² of deck, about 34 m³ for the example) and takes 4 h of process time. It removes everything. It is still a key, but one gated by the real steps and their costs.
- **C1-D: air burn, as coils.** Steam and air through the column burn its coke with the CK-2 law. Not real practice (section 2): a game rule, offered only for completeness.

### 3.3 Heat-side scale (owner's choice C2)

- **C2-A: acid wash (recommended).** Water with hydrogen chloride through the side dissolves the scale, which is taken as calcium carbonate: CaCO3 + 2 HCl → CaCl2 + CO2 + H2O.
  - The flux is `j = k_a w_HCl exp(−E/R (1/T − 1/333 K))`, with `k_a` = 10 kg/m²/h per unit mass fraction (5 % acid at 60 °C gives 0.5 kg/m²/h, the boiler-tube figure) and E = 40 kJ/mol. It is capped by the acid that passes: 0.73 kg HCl per kg of scale.
  - A fouled side (`FOULED`, 0.6 kg/m²) is clean in about 1.2 h at 5 % and 60 °C. A side at the cap (2.4 kg/m²) takes about 5 h, the patent's 6 h.
  - Made and used through accounts, as the decoke posts its oxides: the CO2 to its account; the acid consumed; the calcium chloride as the dissolved salt tag on the water carrier.
  - Water alone still relaxes the scale to its asymptote, as today.
- **C2-B: water only.** No acid law: Kern–Seaton with clean water takes the scale to 1.75e-4 m²K/W and no lower. Nothing more is built, but a side never gets back to clean.
- **C2-C: hydroblast at a turnaround**, gated as C1-C: the side isolated, drained and cooled; a timed event that uses water.

### 3.4 What the player sees

- The Deposit and Fouling groups keep their readings: scale, coke, salt; a column's coke and solids with `f`. Their hovers name the procedure that removes each deposit: "steam with air above 400 °C", "water", "acid", and for a column "water wash" and "aromatic solvent".
- While a deposit falls, the status line says so once: `DECOKING`, `WASHING` or `ACID CLEANING`, with the rate in the hover.
- Tutorial: one tour stop on the heat page and one on the column's Operation page, in place of the Clean keys' stops.

## 4. Simplifications (each for the owner's approval)

| | Simplification | Effect |
|---|---|---|
| P1 | A column's deposit is two masses per m² of deck, spread evenly over its trays | Real coke sits in the wash zone and the bottom trays; the game's capacity loss is the column's average |
| P2 | The wash rates read the column's tray liquid as the whole column's average from its last cycle | One cycle of lag; a wash fed only at the top cleans the whole column at that average |
| P3 | Solvent power is the aromatic mass share alone | Real solvency also depends on the coke's age and asphaltene content |
| P4 | Scale is calcium carbonate | Sulfate or silica scale does not dissolve in HCl in reality; here every scale does |
| P5 | The acid's corrosion of the wall is left out (the inhibitor is assumed) | An uninhibited acid would thin carbon steel at mm/day |
| P6 | The constants `k_w`, `L_ref`, `k_s`, its temperature step, `k_a`, E and `M_FULL` are game anchors set on the figures of section 2, not fitted laws | Times within a factor of 2 to 3 of the cases cited |

## 5. Work packages (after the owner's choices)

1. Remove the keys: the three keys, their payloads, queues, outcome, texts and tours; tests updated. No behaviour change but the keys' absence.
2. Column deposit as masses: the two facts (a facts-schema change, its corpus image and the `FORMATS.md` row), the share law as a mass approach, the coke's 40 % kept instead of destroyed, `f` from the masses; every result stays within roundoff of today's `f` for a column without coke.
3. Column washes (C1-A or C1-B): the two laws, the tags returned to the bottoms, the status words and readings; an engine test of a fouled column washed by water and by toluene.
4. Acid wash (C2-A): the law at the side's dispatch, as the decoke's term, with the accounts; an engine test of a scaled exchanger cleaned by 5 % HCl.
5. Turnaround (only with C1-C or C2-C): the steam-out and drain gates and the timed hydroblast event.

## 6. Open questions for the owner

- Q1: the column's procedure (C1-A, B, C or D).
- Q2: the heat-side scale (C2-A, B or C).
- Q3: hard coke's share, if C1-B (25 % proposed).
- Q4: whether the washes may run while the column makes product (online, as vendors do) or only with the column on a wash feed alone.
- Q5: approval of P1 to P6.
- Q6: whether Repair stays a key (a new wall after corrosion: real practice is retubing or replacement at a turnaround).

## 7. Sources

- OGJ, "Case studies demonstrate guidelines for reducing fouling in distillation columns": https://www.ogj.com/refining-processing/gas-processing/lpg-markets/article/17231842/case-studies-demonstrate-guidelines-for-reducing-fouling-in-distillation-columns
- PTQ / Digital Refining, "Online cleaning of an integrated distillation unit" (vendor case): https://www.digitalrefining.com/article/1000842/online-cleaning-of-an-integrated-distillation-unit
- Sulzer, "Dealing with column fouling": https://www.sulzer.com/-/media/files/products/separation-technology/articles/dealing_with_column_fouling.pdf
- Digital Refining, "Online cleaning: a mindshift for improving operational excellence": https://www.digitalrefining.com/article/1000727/online-cleaning-a-mindshift-for-improving-operational-excellence
- Digital Refining, "Chemical cleaning and fouling removal technologies": https://www.digitalrefining.com/article/1002824/chemical-cleaning-and-fouling-removal-technologies
- US 5670026, "In-service cleaning of columns": https://patents.google.com/patent/US5670026
- The Chemical Engineer, "Distillation improvement opportunities part 6: safety implications": https://www.thechemicalengineer.com/features/distillation-improvement-opportunities-part-6-safety-implications-from-new-technologies/
- Roza, "Vacuum tower wash section design", Distillation Absorption 2010: https://skoge.folk.ntnu.no/prost/proceedings/distillation10/DA2010%20Conference%20Proceedings/8.%20Process%20Troubleshooting/OR52%20Roza%20Vacuum%20Tower%20Wash%20Section%20Design.pdf
- Descaling agents (inhibited HCl, about 10 %): https://wikipedia.com/wiki/Descale
- Inhibited HCl scale removal in tubes, Engineering and Technology Journal: https://doi.org/10.30684/etj.30.3.12 and https://doaj.org/article/c54fa1a2c8be44ab80beedc86210c74a
- US patent 12337361, exchanger cleaning with stepwise HCl to pH 4, 6 h: https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/12337361
- AFPM Q&A, where ammonium chloride forms and the water wash: https://afpm.org/data-reports/technical-papers/qa-search/question-32-where-are-ammonium-chloride-and-amine
- US 5656151, intermittent water washing to remove salts: https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/5656151
- The coil decoke's own sources: `documentation/2026-11-16-solute-reaction-system/DECOKING_PLAN.md` and `COMBUSTION_PLAN.md`.

The scale and wash constants are anchored on these figures, not fitted to them (P6). Most column sources are vendors or trade press; no independent field data on online cleaning was found.
