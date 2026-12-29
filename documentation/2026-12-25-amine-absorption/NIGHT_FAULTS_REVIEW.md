# Faults of the night of 2026-12-29: networks and columns

Batch `2026-12-25-amine-absorption`, the column thread's part of the batch review. It covers the faults that held or
spoiled the joined test world from its start to the sixth run, coking seed 441, and what each cure left open.
N is [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), C is [COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md); the sections there hold the figures.

## Summary

- Fourteen cures in fourteen commits: eight in the network's solver, six in the running columns. Each lies in the stage its fault is in and has its own test.
- P-502's fast start on a leg of water is cured: the pump stands bound while its leg vents, then lifts. The ramp alone did not carry it.
- No joined run has ended on all fourteen when this is written: the sixth ran on `bea70900f`, which holds the first ten. The run that counts for the merge runs on `f06d55844`, which holds them all.

**What the sixth run showed** *(measured by the plant thread)*
- No network held, and no error line, where the fifth had 1,384.
- T-302, T-401 and T-502 treat to 1.6, 0.6 and 0.7 ppm, each solvent at its set.
- R-502 has its oil from tick 7,600.
- Its marks were red: U-400's two columns not on their table, and U-500's T-501 not steady.

**Seed 441** *(run once by the main thread on `bea70900f`)*: `end=25485 holds=0`.

**Tests** *(the column thread's runs, only the picked classes)*

| Tip | Classes | Tests | Failed |
|---|---|---|---|
| `243075ea9` | | 1,902 | 0 |
| `e13a439ee` | | 2,497 | 0 |
| `4cbec66ac` | 117 | 953 | 3, all of row 9; cured by row 11 |
| `2ea8815c5` | 158 | 1,193 | 0 |
| `d786cda52` | 151 | 1,070 | 1: `V3SteamFeedContractTest` still held the check of row 14; corrected in `06cd6a3b9`, its class passes |

**Results that moved:** the rest of an absorber's rich line in one test (row 10): it rests in 169 of 200 cycles after a wait of 400, where it was 109 of 200 after a wait of 200; the bound is over 100. Accepted by the main thread.

**Saved format:** one appended field, `owed` of a column's station (row 12), written only where something is owed. No new number.

## The faults

| # | Where it showed | Cause | Cure | Commit | Section |
|---|---|---|---|---|---|
| 1 | U-500's make-up ring, held at the start | A full fitting passed on all it displaced; what no end took went back into a supply, which takes nothing | What no end takes stays in the fitting as its stock | `fbd50a7d4` | N 36 |
| 2 | U-400's wash water pump, held as its line filled | The suction limit was read once, while the line held gas | It is read again on what the step puts at the suction | `071d10a24` | N 37 |
| 3 | Coking seed 441, at rest | The sign of a flow of 1e-26 kg/s and less chose what a full fitting shows | At 1e-10 kg/s and below nothing arrives | `c67b0b9df` | N 38 |
| 4 | The valve before U-500's exchanger, held as oil came | Shut, the valve read the oil's column; open, the gas's: it opened and shut without end | A controlling valve's line stands in what comes to the valve, shut or open | `69f032e1f` | N 39 |
| 5 | The hydrogen header, held as its outlet asked for less | A full fitting of gas was left out of the header's balance, so set flows seemed to have no root | A set with a full fitting is solved: its volume states the pressure | `19dcf4d7a` | N 40 |
| 6 | U-500's wash water, held as the water came | A set volume flow was weighed as the gas that had stood there | It is weighed in the fluid that comes | `243075ea9` | N 41 |
| 7 | Seed 441, 60 ticks on | Booked amounts were shared out in the phases a fitting had, into a liquid that does not exist | Such amounts are stated as their flash gives them | `edd0bf993` | N 42 |
| 8 | Seed 441, 32 ticks on | In a ring at rest, what the flows leave over had no place in a standing fitting's row | It joins the stock that stands | `e13a439ee` | N 43 |
| 9 | P-502 on 17 % of gas; R-502 without oil | Nothing looked at the sum of a column's bottoms: water of the cold start stood in T-501's store at 306 C | The store is flashed each cycle; what boils leaves by the overhead | `b3c9a068c` | C 11 |
| 10 | T-302's and T-502's bottoms given twice, some 2.6 t; solvent over its set; T-302 at 182 ppm | For a trace the gas strips, a share of the whole sump was taken | The gas takes that compound alone, from the trays or the lean solvent, never the sump | `5b33547a3` | C 12 |
| 11 | Three tests, on row 9's cure | The vapour from the store took a trace of the water's salts | What the water carries stays | `4f839d42a` | C 11 |
| 12 | Found with row 10 | An outlet's account stopped at 0 while its line kept what it took: mass was made | The station owes it, and the next make pays it | `d2f480061` | C 13 |
| 13 | Two error lines of T-302, at 1e-45 mol | Any amount above 0 counted as an overdraw | One under the dust of its stream is owed, and no error | `1777321dd` | C 13 |
| 14 | T-501's solves refused from tick 6,673 | A check refused more steam than feed, and a wet feed's water counts as steam | The check is gone, in the solver and in the design editor | `d786cda52`, its test `06cd6a3b9` | C 15 |
| 15 | P-502 held when it starts fast on cold water | The first oil boils the water in the leg; the pump finds no state on its law or its limit | A pump with neither state is shut for the solve; the leg vents and it lifts | the commit after `63bc86e4f` | C 14 |

## Open

**Known, not built**
- **The self-venting suction** (row 15). Steam in a flooded suction does not rise back into the vessel, so any pump that starts fast on water under a hot column can be held. It needs a rise velocity, which is a choice of the model.
- **12 of 336 cases of the small header** (row 5) refuse one to four steps before they pass: `openForLevel`, the rule after a failed pass, still leaves the full fitting out of its balance. None is held.
- **A pump whose suction starts to boil** (row 15) can take turns between its law and its suction limit in any plant. Steps are refused down to 1.5e-5 s, and the interval ends on its deadline.

**Candidates, not traced**
- **Other units at an overdraw** *(read)*. Only a column's outlets and gas space owe a shortfall. A desalter, boiler, reactor, tower or purifier books it as a mint at its port, so the ledger closes but mass is made. A batch still only counts it. None was seen.
- **T-501's own refused ask** (row 14) is not stored, and the solver was tried on another column. T-501 may be refused for another reason: with U-500 alone it had audit failures and solves that did not converge (C 5).
- **Side draws of a wet feed.** They are set per mole of feed, its water counted, and must stay under the oil *(read)*. A very wet feed could be refused for that.
- **U-700's sour water line**, held once in the save `joined-3303` (island 16905): it passed offline with row 6's cure and without it, so its cause is not known.
- **Why U-500's shut inlet had a plan of 0 kg/s** at tick 2,200 (N 39).
- **Seed 441's two refusals** (rows 7 and 8) were tied to their rules by their words and by rebuilt cases, not by a trace of the seed. That it now ends clean agrees.

**Approved, not in the tree** (older than this night)
- A reactor bed's pressure drop in the step (N 35).
- A hotter start for a column whose feed's vapour is gas that no condenser condenses, T-402 and T-403 (C 9).
