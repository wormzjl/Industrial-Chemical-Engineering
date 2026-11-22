# T2 survey: the code the cracking law's runtime part changes

Read-only survey for T2's brief (THERMAL_CRACKING_PLAN.md 5, 7, 9, 10). Batch tip 98158a6e5. Paths are under `src/main/java/com/wormzjl/icheme/` unless stated. No code, no run.

## 1. A site's terms (`runtime/fluid/Reactions.java`)

- A site stores one number per record: `Site.coefficient`, `deposit`, `pressure`, `atOnce` are arrays of `records.size()` (Reactions.java:52-62). `evaluate` (570) fills `next[r]` from `vessel` (670: `k(T)` of each first-order record) or `side` (688: `X = passage(k(in, mid, out), tau)`), and keeps a stored value unless `moves` (637: above `MOVE` = 1 %, line 45, or across 0). At most `EVALUATIONS` = 256 sites per cadence (43), at `Integrity.CADENCE`.
- `applies` (645) needs the record's first used tag held on the island (`View.holds`, 296-320) and the site in `sites`; `inside` (660) reads the window, temperature first. T1's skip for `Reaction.Cracking` is at 651.
- `rebuild` (534) turns each site's numbers into `TagPlan.Term(r, coefficient, deposit)` per node or pipe and calls `coordinator.plansMoved` when the plan changed by value (566).
- `TagPlan.Term` (science/reaction/TagPlan.java:22) is (record, coefficient, deposit). `terms` (178) refuses a node term whose law is not `first_order` (188). Node terms feed `largestNodeCoefficient` (77), which sets a resting span's parts (runtime/fluid/IslandCertificate.java:619-622).
- **What a cracking term needs:** one coefficient per (site, reacting cut), not per record: one record, 12 cuts. Its source is the cut's own mass less five tags, not a tag. Neither fits `Term` as it is.

## 2. Applying a term (`science/fluid/network/TagTransport.java`)

- `Planned` (713-747) sums node terms into `k[t][i]`, per used tag `t` and node `i`, the same on every carrier; pipe terms into `survive[t][p] *= 1 - X` (743-746).
- `solveAlone(t, c)` (1006) solves one tag on one carrier in its scope (`Pass.system`, 524-544: `BOUND` reads the carrier's whole moles, `DISSOLVED` its liquid). The node loss is `k dt held` in the implicit row (1020, D-r1); the pass's `reacted` goes to `react` (1036), which splits it over the node's records by `k` and calls `make` (1065). `convert` (1048) splits a link's conversion by `-ln(1 - X)`.
- `held` is moles per carrier (341-346); the carrier's mass is `moles x model.molarMassAt(c)`. The end amounts of every tag solved before are in `pass.end` (the order is `Reaction.order`, 727).
- **For cracking:** `cracked` on cut `c` at node `i` obeys `cracked_end (1 + k_c dt) = cracked_start + k_c dt (m_c - S_c)`, with `S_c` the five spent tags. That is a source `k_c dt (m_c - S_c)` on the right-hand side plus a self loss `k_c dt` that must not be booked as reacted (no `react`, no `make`). "Less its spent tags" is five reads of `pass.end` per (node, cut): free, if `cracked` is solved after `asphaltenes`, `resins`, `asphaltene_cores`, `coke_fines`.

## 3. A record with two made tags

`makes` is a list: `MaterialCatalog.readReaction` reads any number (1257-1277), the constructor only refuses a tag twice (Reaction.java:47), and `make` loops over `made_[r]` (TagTransport.java:1067). So `asphaltene_reaction` can make 0.825 cores and 0.175 `cracked` with `placement: same`, if `cracked` rides on the cuts (MaterialCatalog.java:1272 checks the carriers). `SolidPlan.of` reads only `makes().getFirst()` for the heat (science/solute/SolidPlan.java:42): keep the cores first. A revision bump for both records.

## 4. The coke exchange as the pattern (`science/fluid/network/SoluteExchange.java`)

- `exchange` (58-92) runs per vessel, in order: accounts, wet salt, speciation, dry salt, solid; each part reads what the one before left; one `SOLUTE` transfer per part. It runs at the interval start (science/fluid/network/PassiveIntervalSolver.java:147), before the rest test and the refresh (`InventoryEquilibrium.completed`, 160), which closes the vessel to its volume and energy, with WPS-2's gas space for a rigid vessel (science/fluid/network/InventoryEquilibrium.java:149-162).
- `solid` (327-367): the flag is `fines > flagMassFraction x liquid mass` (340; no liquid: above 0). Each carrier gives the tag's kg as moles (347-352), `energy = U(after) - U(before) - heat` with both flashed at the same T and P (360-362), `heat = mass x heatJoulePerKg` (354).
- `pending` (116-151) tests the same flag without a flash; `IslandCertificate.exchangeDue` (390-397) ends a horizon at the first start where it is due, by doubling then bisection (`due`, 371-383). That rests on the tag only growing at rest (doc 356-370), which holds for `cracked`.
- **Same for cracking:** the flag, the order, the transfer, the energy by two flashes less a stated heat, the refresh after. **New:** moles leave the cut and go to other compounds (`cracked_c / M_c` out, `cracked_c y_cj / M_j` in), and those must be on the island's list. A rigid liquid-full vessel then makes gas: the refresh's gas space (WPS-2) and the pressure rise handle it; `CertifiedReactionsTest:240` is the case to extend.

## 5. A compound the island lacks

`Reactions.ions` (497-515) asks once per (island, record) when a vessel holds an ion tag whose volatile the package lists and the model does not; `grow` (522-531) queues an edit of that vessel's registration at its next revision, which recompiles the island on the engine's schedule. The recompiled list holds every compound `IslandSets.held` finds (runtime/fluid/IslandSets.java:231-241); it already adds the compounds of held ions, salts and accounts (249-290). For cracking, `held` would add the product compounds where a vessel holds `cracked` above 0, and an `ions`-like check would queue the growth. Until then `cracked` waits as a tag. The wait is one cadence plus the recompile; on a crude island with only cuts, the five products and hydrogen sulfide arrive in one growth.

## 6. The new tags' kinds

- `BOUND` (scope ALL, TagTransport.java:528) moves with the carrier's liquid and vapour in proportion; `DISSOLVED` (scope LIQUID) only with the liquid, and `strand` (252-268) moves it when the carrier's liquid is gone unless `STAY`. A column's `TagSplit` (science/plant/column/TagSplit.java:46-55) sends a `DISSOLVED` tag to the bottoms and a `BOUND` one by rule A, by carrier.
- `cracked`: `BOUND` on the cuts (as `sulfur`, solutes/sulfur.json): a cracked naphtha vapour carries its progress. `hydrogen_given`: `DISSOLVED`, `STAY`, on the cuts (as `asphaltene_cores`): it stays with the heavy liquid and goes to a column's bottoms.
- The cap `maximum_per_kg_carrier` acts only on a preset's contents (MaterialCatalog.java:2294; science/solute/ContentProfile.java:21). The default profile is 0 for both (no `content` in the datasets).

## 7. Bound tags of a cracked mass

Nothing moves a tag between carriers today except `strand` (DISSOLVED, liquid gone), a made tag's `place` (TagTransport.java:1084), and `TagSplit`'s heaviest-cut rule. A tag becomes a compound only by the `account` law (`SoluteExchange.account`, 258-280, through `AccountPlan`); sulfur has no account record and `HydrogenSulfide` is a refinery component. So T2 needs its own move: at the exchange, each bound tag on cut `c` loses `kg x cracked_c / m_c`, given to the liquid products by their yields; the gas share's sulfur becomes `HydrogenSulfide` moles (34.08 / 32.065 kg per kg of sulfur, the hydrogen taken from the gas products' mass).

## 8. The heat

`core_coking` states 0.5 MJ per kg of fines (reactions/core_coking.json), read into `SolidPlan.Entry.heatJoulePerKg` (SolidPlan.java:42) and taken in `solid` (SoluteExchange.java:354, 362). The cracking part reuses that line with `heat = Σ_c cracked_c x Cracking.Table.heatPerKg(c)`. X4 sets `core_coking`'s heat to `none` (revision r3); `SolidExchangeTest:71` and `RigidGasSpaceTest:32` (`HEAT = 500_000`) pin it.

## 9. Certificates

A node term replays under a certificate in parts (`parts`, IslandCertificate.java:619; `MOST_PARTS` 64, 612) set by `largestNodeCoefficient`, so the cracking term's `k` must count there. `exchangeDue` gains the cracking flag in `SoluteExchange.pending`. A warm tank then exchanges once per flag; a hot one every interval (`CertifiedReactionsTest:396` pins the coke case).

## 10. Closures

`TagLedgerTest:134` closes each tag over accepted rounds through the ledger's tag totals; the coking tests close mass and energy with the `SOLUTE` transfer's moles, energy and solids (`SolidExchangeTest:71`, `ReactionsTest:339`). A mole conversion between components adds a closure by mass and by element: Σ cut mass lost = Σ products' mass gained (mass exact by the table's rows), and hydrogen closes only with `hydrogen_given` (T1's table: `Σ y w - w_c`).

## 11. Tests that will move

| Test | Above 613 K with oil; what it pins |
|---|---|
| `runtime/fluid/CertifiedReactionsTest` (181, 240, 305, 396, 461-553) | residue tanks: coke time, gas space, parts, the horizon at the coke exchange |
| `runtime/fluid/ReactionsTest` (200, 313, 339) | k tau / (1 + k tau), first coke in 30 to 50 min at 400 °C, the cooling at the stated heat |
| `science/fluid/network/SolidExchangeTest` (71) | the coke less 0.5 MJ/kg |
| `science/fluid/network/RigidGasSpaceTest` (81) | 753 K tank: coke share and its heat |
| `runtime/fluid/HeatSideCokingTest`, `SurfaceCokingTest` | heat sides: T3's, not T2's |
| `runtime/fluid/DecokeEngineTest` (158-278) | burns of steam and air; no oil above 613 K in its feeds as far as read: check in T2 |
| `runtime/fluid/TagLedgerTest`, `science/fluid/network/TagTransportTest` | tag closures; gain `cracked` |
| `science/material/MaterialReactionTest`, `MaterialSoluteTest` | record and tag lists, revisions |

## 12. Counters

`SolverDiagnostics` (science/fluid/diagnostics/SolverDiagnostics.java): `reactionRates`, `reactionPlans` (131), `tagPasses`, `tagSolves` (129), `solidExchanges` (145), `phaseSeeds` (160). T2 adds `crackingExchanges` and a growth count; none counts an island growth today.

## Design choices

1. **Term shape.** (a) A new `TagPlan` kind, per node: `Crack(cut, k)` with its own map and a per-carrier `k`; (b) twelve synthetic first-order records. **(a)**: one record, per-carrier rates, and no false `react`/`make` booking.
2. **Spent tags.** (a) Subtracted in the pass from the end amounts of the tags solved before; (b) from the start amounts. **(a)**: same cost, exact within the implicit step. (b) is a simplification (owner): a lag of one interval on the spent tags, about `k_resin dt` of the resins.
3. **Classes.** `cracked` **BOUND**; `hydrogen_given` **DISSOLVED STAY**. Reason: progress travels with the molecules; the hydrogen deficit stays with the heavy liquid.
4. **`hydrogen_given` into the coke.** (a) At the solid part, it leaves with the fines in proportion to the carrier mass they take; (b) it stays on the cut. **(a)**, the plan's X5 (b) wording.
5. **Bound tags and sulfur.** (a) By mass to the liquid products, the gas share's sulfur to `HydrogenSulfide`; (b) all stay on the reactant. **(a)** (plan 5.6, X8). Nitrogen and acid stay on the reactant (plan 5.6): a simplification for the owner.
6. **Order of the exchange.** (a) accounts, salts, speciation, solid, then cracking; (b) cracking before solid. **(a)**: the plan's order; the products' sulfur reaches the speciation part one interval later (simplification: a lag of one interval).
7. **Island without a product compound.** (a) `cracked` waits as a tag until the growth (the ions' pattern); (b) the products go on the cuts present. **(a)**: (b) breaks mass by compound.
8. **Heat timing.** At the exchange, not at the term: the vessel runs up to 1e-3 of its liquid behind on heat, at most 0.3 K (270 kJ/kg x 1e-3 / 2.5 kJ/kgK). A simplification for the owner.
