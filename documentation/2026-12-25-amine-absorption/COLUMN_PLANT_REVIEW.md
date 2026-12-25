# Review of C6a and L1 (`a1fa7349a..919be1124`, `src`)

By reading. No Gradle, test or build was run; four numbers were recomputed by hand from the printed constants.
**read** = seen in the code at the line given. **candidate** = inferred, not confirmed.
Paths: `col/` = `science/plant/column/`, `rt/` = `runtime/fluid/`, `int/` = `science/integrity/`, `v3/` = `science/column/v3/`, all under
`src/main/java/com/wormzjl/icheme/`.

## 1. Summary

Sound (read):
- **Moles and mass.** The nine molar masses add up exactly (amine + gas = bound). `apparent`, `bind` and `SplitTable.split` keep amine, carbon,
  sulfur and water; `bind` cuts both gases by one factor where they exceed the amine. A product that does not settle keeps the feed's bound
  share, through the same `bind`, so its moles close too.
- **Energy.** Every cycle closes on the step's own accounts: the condenser, or the bottoms where it idles, and the pass books the heat it adds.
  The rebinding is booked at 0 J, which is right, because the products' prices hold the bound compounds' enthalpy. The degradation books the
  amine's moles, its price and the tag's kilograms in one `converted` call.
- **Degradation constants**: MEA 1.8279e-8, MDEA 1.5026e-7, DEA 3.0556e-6 per second at 393.15 K, equal to the stated forms. The clock factor is applied once
  (`Reaction.Degradation.seconds`). The loading counts bound and molecular CO2, not H2S.
- **Corrosion constants** and the ramps to zero gas are as stated; the two salts factors are continuous in the salts.
- **Formats.** No saved shape changed: `FluidFacts` is not in the diff, `Mechanism` gains its constant at the end, `WallState` a static constant,
  `CorrosionDigest` and `Reaction.Degradation` are not saved. No revision bump is missing in what I read.
- **Where the service comes from**: `V3ColumnInput.chemistry()` of the unit's design (`col/ColumnSolve.java:338`). No saved field carries it, and the world's
  design is rebuilt from the operating point without it (`rt/SavedEquipment.java:106-110`). So no column in a game is in amine service yet;
  F1 to F6, F9 and F10 are reached by tests only until C6b.
- **Other services.** Every new branch of the cycle, the solve and the tags is behind `solvent != null` or the design's chemistry. Hydrocarbon columns get only
  the note `UNSERVED` and, with 1 wt% of amine in their water, the new corrosion mechanism (F7).
- No static mutable state, no working array kept per unit, `DeterministicMath` in the new laws, no scripted start.

What matters most:
- **F1 (defect).** A save writes an amine column's table without its `Solvent` part, and the reload accepts it as a hydrocarbon table. An unboiled
  column then never heats its solvent again; an idle one never asks a solve. This follows from leaving out a4, but it needs no format number to fix:
  do not save that state.
- **F2, F3 (defects).** While the unboiled column stands in, a solve refused for any other reason is asked again for ever: every 600 ticks once the solvent
  boils, with the refusal's text wiped before the player sees it; every 200 ticks after a set point edit.
- **F4 (risk).** V3 and the network each decide "does it boil" on their own enthalpy. Between the two answers a steady feed passes or is solved for ever.
- **F5 (risk).** The idle condenser's notice and the "outside the data" notice never reach a column's conditions: the first 4 of the audit's lines are taken,
  and the package's own 15 stand first. The accepted answer to Q6 (warnings first) is not built.

Not checked:
- The solver's convergence, the kettle's real contents against `kettlePool`, the size of the F4 window (hand estimate only).
- The laws against their sources; whether the 1 wt% rule and the film's jumps are what the owner wants (F7, F8).
- Recorded numbers in the README and the plan: not repeated.

Count: 3 defects, 7 risks, 5 cleanups.

## 2. Findings

| # | Severity | Where | What the code does | Failing input or state | Proposed fix |
|---|---|---|---|---|---|
| F1 | defect (reached once C6b lands) | `rt/ColumnOperation.java:535-546` (save), `514-521` (restore), `1355-1361`, `1367`; `rt/FluidFacts.java:777-794, 834-836`; `col/ColumnCycle.java:481-499` | **read:** `save` stores any table; `columnState` writes no `solvent`; the reader builds the table with `solvent == null`. `restore` accepts it. After that `split` uses the rows on true moles (no gas released), the pass gives no heat, and `solved(r)` is true, so a refusal's `unboiled` table is ignored. | (a) A cold loop saved while unboiled: the reload has one product, condenser duty 0, no trip (`solved == 0`). The condenser books the reboiler's heat away and the solvent leaves unheated. Each solve is refused as "cannot boil" and its stand-in is dropped, so the loop stays cold. (b) An idle condenser at a steady feed: departure reads 0, no band is left, no solve is asked, nothing is stripped. (c) An ordinary regenerator: probably one trip and one solve (**candidate**). | In `save`, treat a table with a solvent as no table (`withState(null)`), as the line for `r.table == null` does. State may be dropped (`AGENTS.md`), the reload starts by a solve, and no format moves. a4 then removes that condition. C6b must not land before one of the two. |
| F2 | defect | `rt/ColumnOperation.java:1967`, `1972-1976`, `1361`; `col/ColumnCycle.java:352` | **read:** with an unboiled table in force and `boils(...)` true, `r.refused` is set to null every cycle, whatever the refusal said. The passing step then triggers CLOSURE, so a solve is asked each `SOLVE_SPACING`. `publish` runs after the clearing, so SOLVE_REFUSED never shows; the player reads "the reboiler does not boil the solvent", which is false there. | A loop that reached its boiling point and whose feed then (a) holds a second amine at 0.2 % of the first, or (b) gives NONCONVERGENCE. Steady feed: a refused solve every 600 ticks for ever, no reason shown. It breaks the rule in `applied`'s own comment ("a refused solve is not asked again on its own"). | Clear the refusal only where it was the boiling one: keep on `Refused` whether the solve gave an `unboiled` table, and clear on that. Any other refusal stands by its bands as everywhere else. |
| F3 | defect | `rt/ColumnOperation.java:1357-1361`, `1972`, `1386-1390`, `1412` | **read:** a failed SETPOINT solve records `refusedSetpoints` only if a solved table or none is in force. With an unboiled table and a failure without `unboiled`, it writes `r.refused` with the old table's reference instead. Next cycle the set points still differ, SETPOINT fires again, and SETPOINT skips both the spacing and the refusal test. | Unboiled loop; the player edits the condenser's temperature or the duty, and the solve fails for another reason (two amines, no amine, NONCONVERGENCE). One full solve every `APPLY_TICKS` (200 ticks) until the player edits again. | Decide by what stands after the failure: if this failure put no new unboiled table in force, the requested set points are refused (`refusedSetpoints`, `setpointRefusal`), whatever table stands. The present condition then goes. |
| F4 | risk | `col/ColumnSolve.java:673-684`; `col/SolventFeed.java:134-141`; `col/SplitTable.java:257`; `col/ColumnCycle.java:489`; `v3/V3Admission.java:151-163`; `v3/V3HeatFeasibility.java` `sumpBoiling` | **read:** V3 admits a duty by its own enthalpy, without dissolved light gas and without the feed's oil. The table's `boiling` is the network's enthalpy, with light gas and with the oil heated to the boiling point. The cycle uses the second to judge a column the first admitted. | An idle column just past V3's limit, with 1 % of oil in the feed. By hand: the oil's sensible heat is about 0.3 kg/s x 2.2 kJ/(kg K) x 70 K = 48 kW, the steam-table difference about 12 kW: together about 0.5 K of feed. In that window an accepted table passes every cycle and asks the same solve every 600 ticks. With the opposite sign a refused state "boils" and F2's loop runs. A steady outside feed stays there; a warming loop crosses it. | One verdict: V3's. Where the solve is accepted, store `min(boiling, h + reboilerPerFeed)`; where it is refused, `max(boiling, h + reboilerPerFeed)` with a strict test. Both at the one place that builds the record. The oil keeps the feed's temperature in `boiling`, as in `price`. |
| F5 | risk | `col/ColumnSolve.java:290-297, 786-791`; `v3/V3AcceptanceAuditor.java:115-129`; `v3/V3IdleCondenser.java:59-64`; `packages/refinery.json` `advisory_evidence` (15 lines) | **read:** the package's 15 lines come first and `Solved` keeps the first 4. So "the condenser takes no duty ...", "holds a liquid outside the data of the amine's chemistry" and "holds too little water" are always cut. Only `SolventFeed.notice` and `UNSERVED` are put in front. `Solvent.idle` is read by nothing that shows it. The limits are still 16 and 4; the plan accepted 32 and warnings first. | A condenser set at 120 °C: the column runs without reflux and its page says nothing. A 60 wt% solvent: the law extrapolates without a notice in the plant, against the project's range rule. | Build Q6's second half where the 4 are taken: lines that begin with "Warning:" first, then the rest. Text only, no format. |
| F6 | risk | `v3/V3ColumnCalculator.java:683`; `v3/V3Chemistry.java` (record equality); `rt/ColumnOperation.java:1747, 1562-1567` | **read:** a warm start needs `chemistry` equal, and that includes `strongAnionPerAmine` to the last bit. The plant reads the anion again from its accounts each cycle. | Any solvent with chloride: two solves' anions differ at least by rounding, so no solve after the first is warm. All of a warming loop's 10 to 19 solves are cold. The result is right, the cost is not. | In `warmCompatible` compare the amine's id exactly and the anion within a drift, as every other number there. `retargetWarmSeed` already takes the new input. **Fixed**: `sameChemistry` holds the amine exactly and the strong ions, of a sour water too, within the drift; `aSaltedSolventStartsWarm`. |
| F7 | risk | `int/CorrosionStandard.java:35, 126-143, 229`; `int/CorrosionLaw.java:101, 106, 127` | **read:** at 1 wt% of amine the water's sour water, wet CO2 and acid chloride mechanisms stop at once, and the amine's own rate goes with strength to the 2.33. Nothing asks whether the amine still holds the acid: the loading has no upper end and the strong acid may exceed the amine. | Water at 60 °C under 1 bar of CO2: 1.39 mm/y at 0.99 wt% of MEA, 1.0e-4 mm/y at 1.00 wt% (loading 0.5): a factor of 10,000. Water with 1 wt% of MEA and twice as much HCl by moles: pH near 1 in fact, but no acid mechanism. Any column or line with slop amine can meet it, hydrocarbon service too. | Decide in `solvent(...)` by what the amine can hold: a solvent where the amine exceeds the strong acid and the gas loading stays under about 1; else the water's mechanisms. If a threshold stays, weigh the two sides across a band of strength. The rule is open in the plan: an owner option. |
| F8 | risk | `int/CorrosionLaw.java:148-154` | **read:** the film's rate and the bare rate meet nowhere. The rate jumps at H2S = 5 % of the CO2 and at the loading limit. | 30 wt% MEA at 110 °C with H2S: 0.04 mm/y at a loading of 0.350, 0.69 at 0.351. A rich line that sits at its limit moves the wall's rate by a factor of 17 from cycle to cycle. | The step is the source's rule of thumb, so ask the owner: keep it, or blend the two over a band of loading and of H2S share. State it in the review either way; the ramps are described as if the law were continuous. |
| F9 | risk | `col/ColumnSolve.java:333-352, 581-590`; `v3/thermo/V3AmineProperties.java:182, 292, 359`; `runtime/ProcessSolveServices.java:356-358` | **read:** `SolventFeed.specific` calls V3's flash before the calculator runs. It can throw `V3ThermoException` (law unsettled, no water, flash not closed), which is no `IllegalArgumentException`; `run` catches only that. `boiling` catches both. The job then ends as a worker failure: "transient", asked again, and only then a refusal. | A feed whose flash does not close at one of the secant's trial temperatures. | `run` catches `V3ThermoException` too and returns `Failed(message)`: the state's own refusal, at once. |
| F10 | risk | `rt/ColumnOperation.java:1437-1441`; `col/ColumnSolve.java:437-447, 631-635`; `v3/V3Admission.java:152` | **read:** a side draw's flow is set per mole of the network's feed but asked of V3 in apparent moles, and `drawShare` compares the product's bound moles with it. V3 also does not judge the sump's boiling where a column has draws, so no unboiled table exists for it. Nothing refuses draws in amine service. | A regenerator with a draw of rich solvent: the draw is some 5 % short in moles (**candidate**: hand estimate at loading 0.45), which reads as a lowered draw, so later solves take the lowered path. The same column started cold gets no pass: the loop stays cold. | Refuse side draws in amine service in `run`, beside the steam refusal, until C6b states them. Or convert the draw's rate where the input is built. |
| F11 | cleanup | `rt/ColumnOperation.java:1549` | **read:** `feed[axis.indexOf(...)]` has no test for -1; the hydrocarbon line three lines below has one. | A design compound the world's package lacks: an array exception in the cycle, not a refusal. | The same guard, or the refusal the solve gives for a lacking compound. |
| F12 | cleanup | `col/SplitTable.java:455, 595`; `rt/ColumnOperation.java:1557-1565, 1979-1983` | **read:** each `split`, `perFeed`, `anion`, `taken` and `solvent` builds a new `SolventService`: seven searches by name over the world list. `perFeed(k)` splits the whole feed for each product. | Several per cycle and per page view for each amine column. | Hold the service in the table's `Solvent` part (derived, not saved) and take it from there. |
| F13 | cleanup | `col/SolventService.java:87-88`; `col/SolventFeed.java:74-86` | **read:** water is refused only at 0. Between 0 and 1e-6 of the feed it falls off the axis and V3 refuses with "V3 chemistry needs Water among the column's components". | A feed of nearly pure amine. | Test water against the same least share as the amine. |
| F14 | cleanup | `col/BottomSite.java`, the degradation loop | **read:** `share` is the law's share; `lost` is capped by the free amine and `converted` follows the cap. The page shows `share`. The comment says a bound gas is given up first, but nothing frees it. | Long hold-up at a high loading: the page shows more loss than the ledger books. | Set `share[r] = lost / solvent.moles()` after the cap, and correct the comment. |
| F15 | cleanup | `reactions/*_degradation.json`; `science/reaction/Reaction.java` `Degradation` | **read:** the records' text gives ranges (MEA 15 to 40 wt%, loading 0.2 to 0.5, 100 to 150 °C; DEA's loading term is a judgement). The law has no range and gives no notice. | A lean bottom at a loading of 0.10 to 0.17 is under MEA's range in normal running. | State the choice in the review, or give the record a range that the bottom's page can name. |

Notes, not counted (read):
- Live steam on a steam port is refused in amine service (`STEAM_WITH_WATER_ON_AXIS`), so `perFeed` leaving out steam is harmless today.
- `Mechanism` goes over the wire by ordinal (`network/AssemblyNetwork.java:333`), under the same `icheme-49`. The display-packet rule allows it.
- A passing column loses no amine, though its bottoms can stand at the boiling point.
- The START solve reads no chloride; the anion's own band asks the second solve.

## 3. Claims without a test

| Claim | State of the tests |
|---|---|
| A reload of an amine column | None. F1 stands behind it. |
| A refusal other than "cannot boil" while the unboiled column stands in; a set point edit then | None (F2, F3). `aSolventThatReachesItsBoilingPointIsSolvedAgain` covers only the boiling refusal. |
| V3's and the network's boiling points agree | Bracketed at 0.99 and 1.05 of the duty, without oil; the window of F4 lies between. |
| An idle condenser and a law outside its range tell the player | None. The idle tests read the table's flag, not the column's conditions. |
| DEA and MDEA in a running column or in `ColumnSolve` | None: every solve and every rig is MEA. |
| H2S through a real solve, the table's bound sulfur, the books | None: every feed has CO2 only. `SolventServiceTest` covers the conversion alone. |
| A product split that does not settle | None (stated by the author). It is also the only path to `SolventFeed.notice`. |
| A kettle's hold-up in the loss | `kettlePools` is compared with `HeatSides.kettlePool`, the function it calls; no column runs with a kettle (stated). |
| Warm starts in amine service, with chloride too | None; the route is not asserted (F6). |
| Weak ions: ammonia goes to the off gas, the rest stays | Chloride and `degraded_amine` are tested; ammonia, neutral salts and caustic in amine service are not. |
| Two amines refused; `UNSERVED` shown | Tested on `SolventService`, not through a column. |
| 1 wt% rule | Tested on each side for the solvent's presence, not for the size of the jump (F7). |
| Side draws, pumparounds, an ejector in amine service | None. |

Tests that restate the code: `theHourlyLossAtTheReboiler` and `theBottomOfARegeneratorIsItsSolvent` compute the same formula; they do check the records' units, which is
useful. `theWeeklyLosses`, `loadedAmineAnchors`, `theHotBottomLosesAmineAtTheLawsRate`, `aColdLoopBoilsByItself` and the closure in `closes` prove their claims.
