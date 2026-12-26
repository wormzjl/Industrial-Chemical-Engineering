# Review of stage A2: the network on the one water chemistry (commit 48b693483, with 49d40debd)

2026-12-27. By reading: a reviewer followed the diff `d3a44c362..48b693483`; the main thread then read findings 1 to 5 in the code. Nothing was compiled and no test was run. Sizes marked *calc* come from `tools/amine-absorption/aqueous-law.mjs` at a fixed temperature: they show a size, not the engine's digits. Lines are those at 48b693483. The reviewer's full table: `tmp/amine-law-check/a2-review.md` in the main thread's worktree (scratch).

## Found sound
- **Booking in a live interval.** Homes add up to the whole, the rounding goes to one home, a tag's kg follow from the transfer, the closure's inventory takes exactly the energy booked. Several amines, hydrogen chloride and "bound first" close.
- **The law's place.** Solved at an interval's start only, never inside the step's Newton. `pending` runs no solve and no flash.
- **No hold.** A law, a flash or a closure without an answer keeps a world vessel's split.
- **Records.** `IslandSets`, `accountsOf` and `Reactions.ions` give the old answers; in the network package only `Air` names a gas by id.
- **Saves.** Tags are saved by id, a state without `bicarbonate` reads 0, no old tag is read as another.
- **Memory kept.** One plan per compound list; no cache grows without bound.

## Findings and rulings
Every finding is ruled *fix*, on the A2 branch, before A2's Gradle run, unless the row says otherwise.

| # | Place | What goes wrong | Ruling |
|---|---|---|---|
| 1 | `TagTransport` 573, 847 to 857 | An account's transfer is told from the ions' by order ("the node's first, where an account settles on the start stock"). `account` answers true whatever the transfer moves. On a certificate's replay the start stock is not the one the transfers were made on: an account that settles there takes the ions' transfer, and the ions of the whole window reach no tag. Conservation breaks. Read; the state is rare. | The transfer says what it is: a mark on the transfer the closure makes, the same in a live interval and in a replay. No rule by order. Test: a replay whose start stock settles an account that the certified interval did not. |
| 2 | `SheetTags` 138 to 147, `AqueousExchange.bind` | A sheet's drum takes one answer on the fugacity of the stream before the exchange. A world vessel repeats at each start; a sheet has no next start. 3,000 mol MDEA, 900 mol CO2, 600 mol H2S at 5 bar: 94 mol of gas left free where the balance leaves 3.7 (*calc*). A rich amine flashed at 1.2 bar gives a twentieth of its flash gas (*calc*). | A sheet's drum is at rest when it returns: it repeats the closure to no move, the fugacity taken again each time. State the most repeats and the count on these two cases; faster than plain repeats if they pass 20. Not at rest at the limit: the last answer leaves, with a notice. Test: the drum's split against the vessel's after its starts rest, at one temperature and pressure. |
| 3 | `AqueousExchange` 464 to 467 against 338 to 347 | `pending` measures against the bases, the closure's floor against the gas or the largest total. 1e-10 mol of caustic beside 100 mol of H2S is due for ever and books nothing: the island never certifies and solves every interval. | `pending` is false where the most that can move (the smaller of acids and bases) is under the closure's floor. One floor, one place. Test over random stocks: after a closure that books nothing, `pending` is false. |
| 4 | `AqueousExchange` 93 to 98, 462 | `ions()` adds cations and anions, `pending` tests the smaller of acids and bases against the same 100 mol/kg. Between 50 and 100 mol/kg of ammonium bisulfide or chloride the vessel is skipped at every start and stays due. | One count on both sides: one sign of charge. |
| 5 | `IslandCertificate` 461 | The law a replay carries changed and `REPLAY_REVISION` is still `replay-2`. A resting tank of two amines saved before A2 keeps its old split without end. Nothing in an island's identity names the aqueous records. | `replay-3`, with its row in `FORMATS.md`. The aqueous records' revision (`AqueousPlan.revision()`, which nothing in `src/main` reads) enters the identity that drops a certificate, by `rules/saves.md`. |
| 6 | `AqueousExchange` 233, 268 to 308 | At a fixed pressure the held fugacity moves with the gas phase: an open amine tank nears its rest by 0.78 of the last move per start, some 50 starts (*calc*). As before A2. | Not now. Open item in the batch README; finding 2's repeats may serve it later. |
| 7 | `SheetTags` 138 to 147 | A flash without an answer in the binding path fails the sheet's unit; the world keeps the split. Candidate. | As the world: the drum keeps its split, with a notice. With finding 2. |
| 8 | `AqueousExchange` 230, 462 | A list with an amine and a gas whose bound compound the package lacks is not solved at all. Before A2 only the amine took no part. The shipped package holds all six. | As before A2: that amine takes no part, the rest is solved. One test. |
| 9 | `TopSplit` 189 | No answer makes every ion gas and is not counted. | Counted in `aqueousSkips`. The split stays. |
| 10 | `AqueousExchange` 68 to 72, 173, 408, 414 | Two `Stock`s per vessel with water per interval before it is known whether to solve, one more per solve, one per `pending`. | The engine thread's workspace holds them; nothing is allocated before the trigger's test. |
| 11 | `AqueousExchange` 285 to 291 | Near boiling the heat capacity holds the water's latent heat: the first move overshoots (1.5 times at 100 °C by the removed text; more in a hot sump drum, not computed). As before A2. Candidate. | Not now. Open item. |
| 12 | Leftovers | `SoluteExchange.restate` has no caller; `ConservativeTransport` 80 links to a removed method; `solutes-reactions.md` 410 lists `Ionisation`. | Removed and corrected. |
| 13 | `AqueousExchange` 231 to 252, `TopSplit` 113 to 121 | A debt on `bisulfide` or `bicarbonate` larger than the molecule and the bound gas together loses the bound gas. Nothing reaches it today: only ammonium chloride makes an ion debt. A bisulfide salt's record would. | Fixed now: the model is the records', and ammonium bisulfide is a salt a later record will bring. Test with a made-up salt record in the test's own package. |

## For stage A3
`SheetCompounds` 102 to 111 names the amines (through `V3Chemistry.AMINES`, `SolventService.compounds`) and ammonia and hydrogen sulfide (through `SourWaterService`) for the columns' services. Line 109 repeats what `ionising` on line 110 adds.
