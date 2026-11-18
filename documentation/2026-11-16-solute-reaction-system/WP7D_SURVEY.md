# WP7d survey: the column's bottom as a reaction site, and the column's parts

Read-only survey for WP7d (the bottom site) and WP7e (the parts, their facts, the Operation table), on 45ee89dac. No run. Paths are under `src/main/java/com/wormzjl/icheme/` unless stated. Numbers marked "estimate" come from the data by hand, not from a run.

## 1. Geometry and holdup

- `ColumnUnit` (runtime/fluid/ColumnUnit.java:37) holds no diameter, tray count, height or sump. Its facts (runtime/fluid/ColumnFacts.java:37-54) hold none either. `Setpoints` (science/plant/column/Setpoints.java:18) holds rates and ratios only.
- The body is read only from the loaded vessel when a solve is asked: `columnDesign` (runtime/fluid/FluidWorldAuthority.java:1444-1449) gives a `V3ColumnInput` with `stageCount` and `columnDiameterMetres` (science/column/v3/V3ColumnInput.java:33,41). The split table keeps neither: `Product` has recoveries, temperature and pressure (science/plant/column/SplitTable.java:59); `Flood` has the worst tray and its pressure drops (:141); `Reference` has the feed fractions and set points (:84).
- The sump is designed, not stored: `ColumnTrays.LOW_LEVEL = 0.3 m` and `LEVEL_SPAN = 1.5 m`, "about 7 min of bottoms at 0.2 m/min" (science/equipment/ColumnTrays.java:152-158), and `bottomSpace(D)` (:166).
- The bottoms' volume flow of a cycle: its moles come from `step.products()` at the bottoms' index (runtime/fluid/ColumnOperation.java:975). No molar volume is at hand in the cycle: `r.enthalpy` gives prices only. One flash per installed table at the bottoms' T and P (`FluidThermodynamics.liquidStreamVolume`, as the parts would run one digest per table) would give the volume per mole.
- Candidates, medium crude preset (D 8 m, 0.1833 m³/s standard feed, `presets/column_medium_crude.json`; bottoms = `pc09`-`pc12`, 32 % of the crude's mass, `assays/medium_crude.json`). Estimate: about 159 kg/s of crude gives 51 kg/s of bottoms, 0.065 m³/s at about 780 kg/m³ hot:
  (a) the normal level (low level plus half the span, 1.05 m) times π D²/4 = 52.8 m³ over 0.065 m³/s: **τ ≈ 810 s (13.5 min)**; at the high level (1.8 m): 23 min; (b) the sump's design flux, 1.05 m at 0.2 m/min: τ = 5.3 min at every diameter and rate; (c) a fixed τ, for example 5 min (refinery practice is 5 to 10 min).

## 2. Running a record on an account

- Vessels and heat sides: `Reactions` stores one coefficient per site and record, k(T) for a vessel and X = 1 − exp(−k τ) for a passage, and says "a record's `column_bottom` is not served here" (runtime/fluid/Reactions.java:17-28). The window test is `inside` (:660).
- `TagTransport` applies the plan inside the island's tag pass: `react` and `convert` split an amount between records, `make` places the products (`place`: `same`, or `water_else_lightest_cut`), and `settleAtOnce` runs the at-once records (science/fluid/network/TagTransport.java:1036-1110). All of this is private to `Pass` and reads the pass's arrays: nothing here is reusable on a cycle's `pooled` as it stands.
- Pure parts that are reusable: `Reaction.FirstOrder.k(T)` (science/reaction/Reaction.java:195), `Reaction.passage(k, τ)` (:212), `Reaction.excess(used, limit, factor)` (:207) and `Reaction.Window` (:79).
- Records with `column_bottom` today: `chloride_hydrolysis` (first order, window 393 K, oil required), `asphaltene_reaction`, `resin_reaction` and `core_coking` (at once, limit 1.3 × resins, 0.7 to fines, 0.5 MJ/kg) (`resources/.../reactions/*.json`, `"sites"`).
- What the site needs from the cycle: the tags bound for the bottoms, before `TagSplit`: `pooled` (:1003) times each carrier's bottoms share `productMoles[b][c] / pooledMoles[c]` (rule A; a dissolved tag goes all to the bottoms, so its whole row counts); the bottoms' temperature, `t.products().get(b).temperature()`; the window's phases: oil = the bottoms hold a cut (always), free water = none (the plan: no free water inside a crude column).
- Rates at the preset's bottoms, about 620 K (estimate): hydrolysis k = 0.042 s⁻¹, complete in τ; asphaltenes to cores 1.7e-5 s⁻¹, 1.6 % in 13.5 min; cracking of `pc12` (THERMAL_CRACKING_PLAN.md 5.2) 2.9e-5 s⁻¹, 2.6 % a pass.

## 3. Order in the cycle

Today: `step` (:975), the tags pooled (:1000-1015), `TopSplit` (:1017-1036), `TagSplit` (:1037), the products booked (:1052-1063), the totals (:1065), the wear (:1069-1073).

The order that does both:
1. The bottom site goes after the pooling (:1015) and before `TopSplit` (:1017). Its records act on the bottoms-bound part, and their made tags go back into `pooled` on their placement carriers. The acid chloride made there then reaches `TopSplit`, which takes the entries' rows from `pooled` and sends the acid to the top in the same cycle.
2. The cores and fines made there are dissolved tags, so `TagSplit` sends them to the bottoms (science/plant/column/TagSplit.java, the dissolved rule).

What closes each tag: per record, used × ratio = made, from the first used tag's carriers (as `make`, TagTransport.java:1066). The 0.3 of the excess that "returns to the oil" is booked nowhere: the cores leave the tag and their mass stays on the carrier (S10: a tag is a share of its carrier's mass). A site that books tags only changes no moles and no energy, apart from the heat of section 5.

## 4. The deposit share

- `ColumnWear.share = solids / (feed + solids)` (science/integrity/ColumnWear.java:34). `asymptote = min(1, share / 0.02)` (:41). `foul` moves toward it with τ = 500 h (:50; `Integrity.Settings`, runtime/fluid/Integrity.java:59). The cycle calls it with the solids that arrived at the inlets (ColumnOperation.java:1069-1070).
- Medium crude preset: the cores formed in one pass are about 3.7e-3 kg/kg of bottoms, against the limit 1.3 × resins = 0.32 kg/kg (resins 0.249, asphaltenes 0.198 in the residue, plan 8.5). So **the excess is 0 and no deposit forms**; the 60/40 split acts only on a feed that arrives with cores near the limit (from a long hot holdup upstream).
- A deposit `d` kg a cycle would add `d / (bottoms kg)` to `share`: 1 kg in 900 s of 51 kg/s bottoms adds 2.2e-5, an asymptote of 1.1e-3.
- A heat side's coke deposit is a `DEPOSIT` tag boundary at its pipe; `Integrity.coke` moves it onto the wall's `coke` load in kg/m², a saved fact `cokeLoad` (Integrity.java:385-420, :240). It is not in the ledger's destroyed totals: the test closures count it as a crossing. The column has no load field.

## 5. Heat

- A cycle's energy: `step` prices the products (`priced`, :972) and closes on the condenser's duty. The reboiler's duty is owed to its utility (:1077). The preset has no reboiler (`reboilerDutyWatts` 0, steam stripping).
- So a reaction's heat can come only from the bottoms product's energy, as WP7c moved the energy of the compounds (:1017-1036), booked with `WorldTopologyLedger.converted` (energy signed on the constructed side). The bottoms' energy is read by the outlet's plan (`energy / total`, the account's enthalpy per mole: its temperature falls) and by the totals.
- `core_coking`'s 0.5 MJ/kg is 0 at the preset (no excess). Cracking 0.22 kg/s of `pc12` (estimate) at about 0.3 to 0.5 MJ per kg cracked takes 0.07 to 0.1 MW. That is small against the stripped bottoms' enthalpy, but it is not 0.

## 6. The wall today

- `corrosion(r,u)` (ColumnOperation.java:610-623) runs once per installed table (`r.corroded == t`). It reads the bottoms only: `t.split(feedFractions)[bottoms]` at the bottoms' temperature and the probe's bottom pressure, with water as the aqueous part. It calls the static `digest(moles, T, p, oil, aqueous)` (science/integrity/CorrosionStandard.java:105): **no tags**, so the plan's S and A from tags (section 9) are not read.
- The rate adds erosion (`ColumnWear.solids`) and drives `ColumnWear.lose` (:1071-1072). `LEAKING` is `WallState.stage(wallLoss, allowance) == THROUGH` (:597-600). It closes the inlets (:927-931).
- Saved (ColumnFacts.java:37-54, in this order): id, master, running, set points, stations (port, index, device, valve, account, solids, tags), totals, condenser, leaving, further condensers, air surface, utilities, members, `trayFouling`, `wallLoss`, `material` by name.
- The condenser, the reboiler and a pumparound cooler have no process-side material. `Utilities` and `Members` (ColumnUnit.java:88,114) are device ids of their utility sides; those sides are network heat sides with their own wall and spec metallurgy in `Integrity` (Integrity.java:803). They read the utility fluid, not the column's.

## 7. Parts (plan 9, D10)

| Part | What the installed table gives | What is missing |
|---|---|---|
| Shell zone per product | `t.split(feedFractions)[k]`, `Product.temperature`, `pressure` | the tags: the table holds no feed tags; the feed account's tags as of the cycle can be split with `TagSplit`'s rule (WP7a) |
| Top zone, wet | the off gas or distillate product; `waterBelow`; the overhead's water | the 15 K wet band and the one tenth of the water (plan 9) are new; the pH from `Run.sourPh` (WP7c, memory only) or `Speciation.acidSidePh` |
| Condenser process side | the overhead products at the condenser temperature (`Setpoints.condenserTemperature`) | a material |
| Reboiler process side | the bottoms | a material; a column without a reboiler has no part |
| Pumparound cooler | `pumparoundDraw` / `drawTemperature(j)` (SplitTable.java:219,234) | a material; the draw's composition is not a product (it returns) |

- The digest with tags and a pH exists: `digest(..., sulfur, acid, kw, acidAccount, baseAccount, caustic)` (CorrosionStandard.java:131), as the vessels use it (Integrity.java:884-890).
- M12 needs the free water's acid and base. `Run.sourPh` (WP7c) is the receiver's; a zone's wet test needs the table's `waterBelow`.

## 8. Facts

- Append after `.name(u.material())` (ColumnFacts.java:54), inside schema 31: `.list(parts, (q,p) -> q.name(kind).count(index).f64(loss).name(material))`. An absent list reads as today: one wall, `wallLoss` on the bottoms.
- `trayFouling` stays the unit's (one value for the trays).
- The rates, the mechanisms and the pH are state: rebuilt per installed table, as `r.corrosion` is today (:612).

## 9. The Operation page

- The server publishes `OperationView.Wear(fouling, wallLeft, rate, material)` (science/plant/column/OperationView.java:88), built by `wear(u, r.wallRate)` (ColumnOperation.java:494-497) and sent by `AssemblyNetwork` (network/AssemblyNetwork.java:215). The client draws it in `OperationColumn.wear` (client/gui/common/OperationColumn.java:396), one group of lines.
- One row per part needs a list in `Wear`: kind, index, wall left, rate, mechanism, material; and the wire's count. The page itself goes through the `gui-creation` skill.

## 10. The simulator's column (WP8)

`SheetMetallurgy.rate(Flowsheet, run, thermo, sized)` (science/flowsheet/metallurgy/SheetMetallurgy.java:184) rates a unit from its streams (`rate(material, streams, erodes)`, :137); "column" is in its unit list (:47). A list of parts as (kind, index, streams read, material) would serve both.

## Design choices

1. Sump residence time: (a) level × area / volume flow from the table's diameter and one flash per table; (b) 1.05 m at 0.2 m/min, 5.3 min; (c) fixed 5 min. **(a)**: it follows the rate and the diameter. It needs the diameter in the table or the unit (a fact, or the solve's input copied into `SplitTable`). **Simplification for the owner**: the normal level as the holdup (13.5 min at the preset; 23 min at the high level).
2. Where the site sits: (a) on `pooled`, bottoms-bound by rule A shares, before `TopSplit`; (b) on the bottoms' `TagSplit` share after it, with `TopSplit` run again. **(a)**: one pass, and the acid leaves in the same cycle.
3. Conversion form: (a) passage, X = 1 − exp(−k τ) of what the cycle sends down; (b) the vessel's closed form on the bottoms account. **(a)**: the account is a buffer, not the sump (plan 7.2, "over the bottoms' volume flow").
4. The deposit's booking: (a) a destroyed tag in the ledger, plus `share`; (b) a new kg fact like `cokeLoad`. **(a)**: no new fact. A tray deposit is never returned (there is no decoking of trays). Physics: the 60/40 split of the excess is a game rule (plan 8.5), and its 1.0 at the column against 0.7 in a vessel is for the owner.
5. The reaction heat's source: (a) the bottoms product's energy, booked as WP7c's joule; (b) the reboiler's duty. **(a)**: the preset has no reboiler.
6. The parts' fact shape: one list appended after `material` (section 8). **(a)**, with the material per part; the shell zones take the column's.
7. Which parts first: (a) the shell zones and the wet top zone (the column's material, table data only); (b) all five. **(a)**: condenser, reboiler and cooler need a material choice that has no source yet.
8. Room for cracking (T3): the site's result must allow a change of moles. The `cracked` tag's exchange turns mass into gas and lighter cuts, so the site returns mole deltas per product with their energy, as `TopSplit` does. The gas it makes should go to `OFF_GAS` (it rises from the sump). So the bottom site goes before `TopSplit` and books through `converted`, with the heat of section 5. The cracking terms want the same τ and T as the bottom's other records: one site object with τ, T and the records' X.
