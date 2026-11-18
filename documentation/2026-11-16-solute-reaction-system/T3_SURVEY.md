# T3 survey: cracking in a heat side and at a column's bottom

Read-only survey on the T2 thread, on the batch tip 17cb6ceb8 (brief `tmp/solute-build/T3-SURVEY.md`). Paths are under `src/main/java/com/wormzjl/icheme/` unless stated. No run, no code.

## Summary

The main thread's design holds in its shape, with four corrections:
- **Double heat.** T2's vessel exchange takes the cracking heat when it converts `cracked` (`SoluteExchange.java:214`, `energy = H(after) − H(before) − heat`). A hot coil that also books the heat on its pipe takes it twice. Its `cracked` must be marked as already paid.
- **The fired coil ignores the reaction heat.** It heats to its set enthalpy from the inlet (`FiredCoil.java:34-38`); an endothermic coil leaves 48 K below its set point in the visbreaker case unless the demand counts the heat.
- **Vapour coils get no term.** The residence time reads the oil liquid's flow only (`Reactions.java:866-881`, used at 786-790).
- **The plug cannot be reused as it is.** The combustion plug marches an ideal-gas mechanism with no wall heat (`Plug.java:14-20`, `Energy.java:4-11`); only its integrator (`StiffMarch`, package-private, `StiffMarch.java:11, 83`) can serve.

## 1. A passage's terms today

- **Where a side's term comes from** (`Reactions.side`, `Reactions.java:771-796`): the window reads the hotter end (778, 785). `τ = pipe.volume() / oilVolumeFlow` (786-790), the oil-liquid moles moved in both directions over each end's oil density, averaged. `k(in, mid, out)` is Simpson's mean (`Reaction.java:254`) of the two end nodes' temperatures (792); `in` is `pipe.first` whatever the flow direction, which does no harm because the mean is symmetric. `X = 1 − exp(−k τ)` (`Reaction.java:266-269`). Only surface coking uses the wall (`cleanWall`, 646; `coking`, 810-845).
- **What `TagPlan` holds for a pipe:** a `Term(record, X, deposit)` in `pipes`, keyed by `sideIdentity` (608). T2 builds cracks for vessels only (589-593), and `applies` holds the record back from the other sites (715).
- **How the tag pass applies a pipe term:** `survive[t][pipe] *= 1 − X` on the record's first used tag (`TagTransport.java:777-784`). The rows convert `share × X` of what each link carries (160-164, 239). `convert` (1162-1176) posts the products to `pass.receiver[l]` through `make` (1179-1190); a fixed receiver books them as `EXCHANGE`.
- **What cracking needs instead.** The reactant is the carrier's own flow less its spent tags, not a tag. So a passage term is a source of `cracked` at the receiver, `X_c (m_c − S_c − x_c)` on what link `l` moved: `m_c` is the carrier's moved moles times `M_c` (`pass.moved`, 359; `movedTotal`, 422); `S_c` and `x_c` are the spent tags and the `cracked` the link carries (the donor's end amounts, solved before `cracked`). In the rows' terms this is a conversion `X_c` on `cracked`'s own link flow plus that source. T2's node solve (869-897) passes `null` for the conversion today (896).

## 2. The plug and the reaction heat

- **The combustion plug.** `Plug.run` marches a gas `Mechanism` from a `Feed` (ideal-gas volume, `Plug.java:18`); its energy is adiabatic or isothermal only (`Reactor.java:64-67`). `Decoke.term` runs it adiabatic and books the standard heat over the mass flow (`Decoke.java:258-262`). T3 can reuse the marching scheme (`StiffMarch.march`: backward Euler, step doubling, Richardson, positive states), not `Plug` or `Reactor`; `dX_c/ds` and `dT/ds` fit its `Field` (`StiffMarch.java:15-18`).
- **`Pipe.reactionHeat`:** J per kg of what passes, either sign, positive heats the stream (`PassiveNetwork.java:377-388`). Its power `q |flow|` goes into the receiver; the Newton's energy rows read it (`StepEquations.java:1329-1331`) and the transport books it as `REACTION` at the pipe (`ConservativeTransport.java:629`).
- **Who sets it:** a `ShaftPlan.Kind.REACTION` plan per slice, and a slice without one sets 0 (`ShaftPlan.java:82-89`). The decoking sets it in the job before the solve, from the committed interval (`Decoke.apply`, 210-233, via `RetainedSolver.java:85`), every slice; nothing reuses it. For cracking `q < 0` (endothermic).

## 3. The wall's heat along a coil

- **The fired coil** (`FiredCoil.java:34-38`) gives `β ṁ (h_set − h_in)`, `β` planned from the duty (44-49): an outlet duty, no profile. Even flux is a fair first form, since a real radiant coil's flux is nearly flat.
- **The exchanger side** marches its cells against `wall[k]` (`HeatSide.java:73-83`): it has a real profile.
- **The error of even heat, in numbers.** The visbreaker coil, 120 s, 23 % converted at 733 K isothermal (the script):

  | Temperature along the coil | Converted |
  |---|---|
  | 733 K isothermal (the script) | 23 % |
  | 673 to 733 K, linear (even heat) | 8.1 % |
  | Exchanger toward a 748 K wall (NTU 1.61, same ends) | 11.1 % |

  Even heat is 27 % low for an exchanger. The profile moves the yield threefold against the isothermal script.
- **The fired coil does not see `q`:** with 139 kJ/kg taken and `cp` 2.9 kJ/kg K, the outlet ends 48 K below its set point. A real heater fires harder to hold its outlet.

## 4. The drift band and the certificate

- **Certificate.** An island whose pipes carry a reaction heat before or after the interval is refused (`IslandCertificate.java:143, 342`); so is an interval with a T2 exchange (135-137).
- **Reuse today.** The decoke has no band: one march per slice, counted as `decokeEvaluations` (`Decoke.java:226`). The column's split table uses bands (`DriftBands.check`, `ColumnOperation.java:1100`).
- **A cracking band's keys would be:** the inlet temperature and pressure, the mass flow, the carriers' mass shares and spent tags, and the firing (`β · duty`) or the walls.

## 5. Hydraulics

A pipe's flow reads its donor's state (`StepEquations` rows; `sideHeat`, `StepEquations.java:1358-1366`). There is no passage outlet state, so `cracked` never reaches the hydraulics, and products become moles only in a vessel (T2). Making them count needs an outlet density per passage from its own `X` (not designed).

## 6. Moles that crack in transit (T2 merged)

| Where the stream ends | What happens to `cracked` today | Smallest rule |
|---|---|---|
| A vessel | The exchange converts it at the flag (`SoluteExchange.crack`, 206-214) | Only the heat rule below |
| A void, supply or drain (fixed node) | Leaves as a tag at `EXCHANGE` (`make`, `TagTransport.java:1186`) | None: exact; the products never form |
| A column's inlet account | A bound tag through `TagSplit` into the products, then their vessels (`ColumnOperation.java:1105-1118, 1163`) | None |
| A converter's drain | Leaves as at a void (`Converters.java` header) | None |
| A junction buffer | Passes: a buffer is no inventory (`ConservativeTransport.java:88-92, 137`, D46) | None |

T2's exchange acts only on a vessel's inventory (`SoluteExchange.pending`, `crackingDue`); mass stays exact everywhere because a tag is a share of its carrier's mass. The one rule T3 needs is the heat: a warm passage takes none (the vessel takes it, as in T2); a hot coil that books `REACTION` posts its `cracked` as already paid, which the exchange converts with no heat.

## 7. The column's bottom

- **Where it is held back:** `BottomSite.apply` acts only with first-order or transfer laws (`BottomSite.java:83`). `bottomRecords` already holds `thermal_cracking` (`ColumnOperation.java:310`; the record's sites hold `column_bottom`).
- **What the site gets:** the pooled tags, the pooled moles, the bottoms' moles, the temperature and `τ` (`BottomSite.java:56`; called at `ColumnOperation.java:1131`).
- **How its result is applied today:** the heat off the bottoms' energy (1135), and the ledger through `topology.converted(new double[...], −heat, consumed)` with no moles (1136).
- **The model for a mole change:** `TopSplit`'s block (1142-1160): `n[c]` per product, `e += d × r.enthalpy[k][c]`, then `converted(made, joule, consumed)`.
- **The gas made** goes to `OFF_GAS` where the table has it (`t.product(Port.OFF_GAS, 0)`, 1144), else into the bottoms, where it flashes in the next vessel.
- **The column's tag axis is the world list** (312), so it needs a `CrackingPlan` on that list. A product the list lacks leaves `cracked` as a tag for the bottoms' vessel.
- **Column tests above 613 K with oil:** `ColumnTagsTest` `bottom620` (620 K, 810 s) and `bottom700` (700 K, 3 600 s), and `BottomSiteTest`'s 700 K case.

## 8. Tests that will move

| Test | Case | What moves |
|---|---|---|
| `HeatSideCokingTest` | 623.15 K side | Gains a cracking term; its deposit, fines and mass pins hold if the term has its own kind |
| `ReactionsTest.aHeatSidesShareIsOneMinusExpOfKBarTauAndAGasSideHasNone` | 600 to 640 K | Its "one term" pin holds only with a separate kind |
| `ColumnTagsTest` bottoms | 620 K, 700 K | Gas, the bottoms' moles and the ledger |
| `BottomSiteTest` | 700 K | `share`, `converted`, `heat` |
| `DecokeEngineTest`, `SurfaceCokingTest` | Gases only; the law alone | Unchanged |

The flowsheet heater fixtures (`CrudeUnitSampleTest`, `FlowsheetColumnTest`) run no `Reactions` and do not move.

**Counters (9).** Today: `reactionRates`, `crackingExchanges`, `crackingGrowths`, `decokeEvaluations`. New: `crackingPlugs`, `crackingPlugSteps` (from `Outcome.steps`), `crackingPassageTerms`, and `crackingPlugReuses` only if a band is built.

## Design choices (my pick in bold)

1. **The warm passage's term.** (a) A `Term` on a tag. **(b) A `TagPlan.Crack` on a pipe, `X_c` per carrier, solved in `settleCracks` as a link conversion of `cracked` plus a source at the receiver**: the reactant is the carrier's flow, and T2's solve already holds the rows.
2. **The plug.** (a) The combustion plug with a mechanism adapter. **(b) Its own pure class in `science/reaction` on `StiffMarch`, moved to `science/math` and made public**: the unknowns are `X_c` and `T`, the heat is in the march.
3. **The wall heat.** **Even flux for a fired coil (S-T3-1); the side's own cells against `wall[k]` for an exchanger**, where even heat is 27 % low.
4. **The 1 % switch.** **Plug where the warm form's largest `X_c` reaches 1 %; back to warm below 0.5 %**: the coupling gain is 0.10 at 1 % and 2.25 at 23 %.
5. **The fired coil's heat.** (a) As it is (the outlet 48 K low). **(b) The demand counts `q`: `β ṁ (h_set − h_in − q)`, capped by the duty (S-T3-2)**: a heater holds its outlet.
6. **Reuse.** (a) A drift band on section 4's keys. **(b) A march every slice in the job, as `Decoke.apply` does, and a band only if the counters ask (S-T3-3)**: about 13 unknowns, cheap and never stale.
7. **The heat already paid.** (a) A hot coil's heat taken in the receiver (against X6 (a)). **(b) A second tag `cracked_paid` (bound, on the cuts), converted with no heat (S-T3-4)**: exact energy, one exchange.
8. **The residence time.** **The whole stream's volume flow (`Decoke.passage`, `Decoke.java:158`) for cracking; the oil-liquid form stays for the other records**: vapour cracks.
9. **The column's bottom.** **Cracking in `BottomSite` on the bottoms-bound mass less spent tags; gas to `OFF_GAS`, else the bottoms; liquids stay in the bottoms, no re-stripping (S-T3-5); energy at each product's price; `converted` with moles.**
10. **Transit.** **No new exchange**: every end in section 6 is exact once 7 (b) holds.

Simplifications for the owner: S-T3-1 to S-T3-5, beside the plan's coil hydraulics (7.4 item 4).
