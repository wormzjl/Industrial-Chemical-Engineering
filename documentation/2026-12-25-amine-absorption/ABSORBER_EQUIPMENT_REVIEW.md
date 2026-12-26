# Review of A2: the absorber as equipment

2026-12-26, on `81d8ad1cb`, the diff `ff020fca9..83032723e -- src`. By reading and by hand calculation. Nothing was compiled or run.
Labels: **read** (seen in the code), **computed** (by hand from what was read), **candidate** (not proved). `CO` = `runtime/fluid/ColumnOperation.java`.

## Summary

**5 defects, 3 risks, 12 notes.** The mass and energy books, the wire and the engine schedule are right. No crude column moves.
The defects are a hidden cap on the gas, oil in the gas leaving at the wrong end, two readings that mislead, and a missing image.

1. **Conservation: right** (read). The split rows add up to one. The bottoms take the energy that is left. Bound gas is booked over both inlets.
2. **Saves: right, one image missing** (read, F4). `solventFlow` stands after the optional mark, is written above 0 only, and reads 0 without it.
   `NONE` is saved by name. A solvent part that does not validate drops the state and no fact.
3. **Wire: right** (read). A plain column still ends in one 0 byte and an amine column in a 1. Unknown flags are refused.
4. **Engine schedule: right** (read). A solve is asked in the cycle and run by the service. No packet, menu or load asks one.
5. **Other columns** (read). Crude columns: same request, same bands (standing 0), same order of checks; only zeros are added.
   Regenerators do move, by design: outlets at the last credit's makeup, the clean factor 0.95 and foam in the request, a FOAMING band, sizing on 0.85 (N1).
6. **The band S35: the standing is right, the extra rule is not the best remedy** (F6, F7).
   - LOADING is worked out at the solved ratio, so it does not count the ratio twice: right. But it asks at once, with no standing (F7).
   - THROUGHPUT acts only where the ratio is inside its 5 %: right.
   - "More than 50 % over asks after 6 cycles" treats the symptom. The first solve is asked in the first cycle that has both streams, while the
     solvent's line still fills. A first slice of 67 to 95 % of the set is not caught and reads dirty for 60 cycles. One rule covers all: a solve,
     the first one too, is asked of a load that has itself stood for 6 cycles. Then `FAR_LIGHTER` goes. Price: about 30 s of play of untreated gas at a start.
7. **No hidden target, no auto sizing, no start order** (read), but one hidden limit: twice the design's gas (F1).
8. **Memory, per unit between cycles** (read; no array per tray but the warm profile). For the reference case:
   - run: the table and the one before it (2 rows on the world list each, 2 compositions, bound shares, flood, sump), 2 price rows, the warm state
     (profile about 440 numbers, 3 n + 1 for efficiencies and foam, its request), the last step, two counters, 3 + 5 foaming numbers, `oilWeights` (N10), logs;
   - unit: the four accounts with tags and solids, the totals.
9. **Foaming** (F2, F3). Salts, degraded amine, solids and the solvent's own oil ask a solve and are named. Oil that comes with the gas or condenses
   from it derates the trays in the solve, and no notice says so.
10. **Texts: 48 new lines** (read). All have a user in the code, labels are in full, units are metric, no maker's name. The gas line's notice names both pressures
    in bar. The sheet warns on a hydrocarbon column with an amine feed before the run. Wrong or unclear: F5, F6, N2 to N5.
11. **Tests**: each proves its name. Without a test:
    - more than 1.5 times the design's gas, and flooding in a plant (section 12's proof 3 has a cycle test only);
    - a first solvent slice of 67 to 95 %; a changed solvent set; a swing of the gas's H2S content;
    - a blocked bottoms in a plant; a frozen or leaking absorber; the FOAMING band asking a solve while running; oil in the gas; a facts image.
    `anAmineTakesItsGasUpToItsLimit` allows 60 ppm where the value is 3 to 7: it proves the shape, not the number.

**Not checked**: any run, timing or client look; the numbers in S35 and section 13 (taken from the plan); the translations; an absorber whose
compounds a data pack removed (`untreated`, `CO:2210`, divides by both streams' totals: candidate for a non-number).

**Left out as told**: the failed solve's note that stays until a later success; S31 to S35 where the code does what the row says.

## Findings

| # | Severity | Place | Fault | Scenario | Proposed fix | State |
|---|---|---|---|---|---|---|
| F1 | defect | `CO:2090-2095` (`buffers`), `CO:2409-2411` (`giveRate`), `PortAccounts.java:269-272` | read: an outlet's buffer is 24 cycles of make at the **design's** gas. Its valve aims at 12 cycles of the **actual** make, and gives held/12 a cycle. computed: at rest the account holds 12 P, and it fits only while 12 P is at most 24 D. So P is at most 2 D. Section 12 says that only the flood, the off gas's room and the lines limit the gas, "and nothing the player has to know" | U-300 at 2.5 times its gas, 660 mol/s: the trays stand at 43 % of flood, the off gas line is wide open, yet the account fills. The unit says "Limited: outlet (Off gas)" and takes 530 mol/s. The trays would carry 5.9 times. The rich solvent has the same cap where a table was solved below the design's gas. Other columns never pass their design rate, so they never meet it | In `buffers`: scale by the larger of the design's gas and the gas the column takes (the table's `alpha`, or the last cycle's). One line, no case for an absorber: `alpha` is at most 1 elsewhere, so nothing else moves. Add section 12's proof 3 to `AbsorberRunTest`, at 2.5 and 7 times the gas | fixed: `buffers` takes the larger of the design, the table and the last cycle, for an absorber alone (a crude column's share can round past 1). `onlyTheTraysLimitTheGas`. Not run |
| F2 | defect | `SolventFeed.java` (constructor and `oil`), `AbsorberColumn.java:93, 107` | read: only the solvent's stream is split at the nozzle. The gas goes to the trays whole, and the column's vapour holds its oil (`V3FoamingProfile`: "the oil stays in the solve's vapour"). D10's first row says each feed is split at its nozzle and the oil joins the bottoms. S14 accepts only oil that condenses **inside** | The owner's own case, D10: liquid hydrocarbon in the inlet. 36 kg/h of C10 and heavier carried by the gas from a separator. Real: it falls into the sump and leaves with the rich solvent; a three-phase drum skims it. Here it rises through 15 trays and leaves with the treated gas; the drum downstream never sees it (computed from the rows, not run) | In `SolventFeed`: run the same `oil(...)` on the gas at its own temperature and pressure, take it off the gas's flows, and add it to `oilShare` in `table(...)`, whose `taken(i)` already counts both streams. It never passes a tray, so it does not foam | fixed: `SolventFeed` drops the gas's oil at its nozzle, and it counts in the foam. Between two solves the gas's oil follows only where the solved gas carried some; gas that goes by untreated keeps its oil. `oilInTheGasLeavesWithTheRichSolvent`, solve and plant. Not run |
| F3 | defect | `AbsorberColumn.java:123`, `CO:2250-2262`, `SolventFoaming.java` (`foams`, `text`) | read: the solve derates each tray by the solvent's oil **plus** what that tray's gas condenses (`V3Foaming.systemFactor`, `oilOn`). The table keeps only the solvent's own foaming, and the notice reads that. D10: "a FOAMING notice names the cause" | Solvent colder than the gas's dew point, 500 mg/kg condensing on the lower trays. computed: T 0.59, F 0.37, factor 0.90 to 0.75, so flood reads 20 % higher. At 3000 mg/kg the factor is 0.59 and flood stands 1.5 times higher. The player sees "High load" and no foam, and has no hint that a warmer solvent is the cure | Keep the worst tray's condensing oil with the table's `SolventFoaming` (the solve's answer has it in `Lagged.foaming`), and let `foams`, `cause` and `text` count it. The band goes on comparing the solvent's own part. State 59 is not released, so the number can join it | fixed: `SolventFoaming.condensing`, `kept` and the text; state 59 holds it. `oilThatCondensesFromTheGasIsNamed`. Not run |
| F4 | defect | `src/test/resources/compat/fluid/`, `FluidFacts.java` (set points), `FORMATS.md:16` | read: `rules/saves.md:14` asks for a corpus image with every facts change. The shape image got its two absorbers. No facts image holds a `solventFlow` or a station of the port `SOLVENT`, and the row in `FORMATS.md` names none | A later change of the reader moves the optional mark or renames the port. Every gate stays green, and a player's solvent set reads 0 | Add `schema-37-absorber`, written from the reference unit, as `schema-37-product-pumps` was, and name it in the row | open |
| F5 | defect | `ColumnCycle.java` `contact` (`offered`, `a`, `Step.absorber(held > 0 ? taken / held ...)`), `OperationColumn.java:305-306` | read: the share shown is gas taken over gas **held in the account**. computed: once the trays cut the gas, `inletTarget` holds the account at 6 cycles of flow, so the share is near 1/6 or less. For a blocked bottoms the gas is untouched, so the same line reads 100 % | Gas at 1.05 times what the trays carry: "Limited: flooding, 17 % of the feed", where 95 % passes. Bottoms valve shut: "Limited: outlet (Bottoms), 100 % of the feed". The number is the one a player would act on | In `contact`: share = taken over what **arrived** in the cycle (the account now less what the last cycle left). Put the bound stream's own share in the condition, and let the status line show the condition's value, as the conditions table does | fixed: the gas's share is of what arrived, a blocked bottoms line's of the set solvent; the status names the stream. A limit that lasts throttles its inlet, so little more arrives than is taken and the share rises to 100 %. `aLimitNamesItsOwnStreamsShare`. Not run |
| F6 | risk | `DriftBands.java` `FAR_LIGHTER`, `load`; `CO:2030-2034`; `Setpoints.java:142`; `en_us.json:1278` | read: the first solve is asked in the first cycle with both streams, whatever the solvent's line gives by then. A surplus of 5 to 50 % then stands 60 cycles. The same wait meets a player's own change of the solvent, which is no intensive set. The setpoint group's hint says "Values per mole of feed ... A changed value solves the column again": wrong on both counts for an absorber | (a) First slice at 77 % of the set: the table is that of 1.3 times the gas, and the unit reads about 340 ppm for 5 minutes of play instead of 3.6. Whether a slice lands there depends on the line (candidate; the plan measured 1476 ppm for a smaller one). (b) The player raises the solvent from 1.35 to 1.80 kg/s: the solvent flows at once, the treated gas shows no change for 5 minutes | One rule: a solve, START too, is asked of a load that stayed within 5 % for `HEAVIER_STANDING` cycles. Delete `FAR_LIGHTER`. A `solventFlow` that differs from the table's own set needs no lighter standing. A hint of its own for the absorber's group | open |
| F7 | risk | `DriftBands.java` `solvent(...)`: LOADING, COMPOSITION, ENTHALPY | read: these crossings stand 0 cycles. S35 says a load 5 % heavier asks once it has stood 6 cycles. The gas's acid content is as much a load as its flow | H2S in U-300's gas swings between 0.58 and 0.63 %. computed: the loading moves by 0.025, past the band of 0.02. It asks a solve every spacing, up to 40 in 240 cycles: the cost S35 was made to stop. A reactor's sulfur swings just so | Put the loading into `load(...)` beside the ratio and the throughput, with the same two standings. One distinction less | open |
| F8 | risk | `AbsorberColumn.java:99, 155`, `AbsorberBlockSolve.java:137` | read: an amine has a homomorph record (`chemsep_methyldiethanolamine.json`), so in hydrocarbon service `WET_OIL` is thrown first. The `UNSERVED` notice behind it is never reached. Section 13 says a run that fails on such a feed names the service; only `ColumnBlockSolve` does | A sheet's absorber left in hydrocarbon service with an amine solvent. Before the run the door says so rightly. After the run: "its trays hold one liquid", with no word of the service. In a plant, which has no door status, that is the only reason shown | In `solve`, ask `holdsAmine` before `onAxis` and refuse with `UNSERVED`'s reason, in the solve both callers share. Drop the notice at line 155 | open |
| N1 | note | `CO:2392`, `ColumnSizing.java:274`, plan section 10 | read: "leaves regenerators bit-identical" is no longer true. Section 13 lists the changes, without old and new values | A reviewer who trusts section 10 looks for a fault that is a decision | Correct section 10. State a regenerator's old and new flood and size in the batch's review (`AGENTS.md`, results that move) | open |
| N2 | note | `ColumnCycle.java` `contact`, the IDLE and UNTREATED texts | read: they are chosen by what was **taken**, not by what is there | Off gas shut: "No gas: the solvent passes" beside "Outlet full", with six cycles of gas waiting | Choose by the accounts (`held`, `lean`); a full outlet has its own notice | fixed. Not run |
| N3 | note | `CO:2263-2265` | read: `line < own` with no tolerance, printed with two decimals | "stands at 47.10 bar, under the column's 47.10 bar" for a difference of 100 Pa, with gas flowing | Say it only where no gas was taken in the cycle | fixed. Not run |
| N4 | note | `OperationColumn.java:423-426` | read: SOLVENT_SHORT and FOAMING carry a share, but their rows show a dash. The text shows in the status line only | The conditions table hides "62 % of the set solvent" | Add both to the `share` list | fixed. Not run |
| N5 | note | `en_us.json`, `column.service.hydrocarbon.absorber.hint` | read: "It must hold no water". Free water is bypassed; what is refused is a compound that mixes with water | A player dries an oil that would have run | "It must hold no compound that mixes with water" | fixed. Not run |
| N6 | note | `CO:2251-2252`, `CO:2230`, `CO:1448` | read: `dirt` is kept as the kilograms of the last cycle's take and put on whatever amount the solve is asked for. The anion beside it is kept per mole of amine | A passing regenerator took 60 % of its feed; its solve is asked for the whole feed, so the dirt reads 0.6 of its true concentration | Keep it per kg of solvent, as the anion | fixed: per kg of solvent. Not run |
| N7 | note | `CO:1964` | read: tags kept back from pooled streams return to the FEED station, whichever inlet brought them | Dissolved tags of the solvent on the gas's account. Rare; nothing is lost | Return them to `bringer` | open |
| N8 | note | `FORMATS.md:20`, `ShapeRepair.java:445-449`, `ColumnComponents.java:348` | read: the row says an unknown condenser name is repaired to an air cooler. The code drops the whole component design ("-> none") | The document sends a reader the wrong way. The behaviour is older than A2 | Correct the row | open |
| N9 | note | `ColumnDoor` (class note), `ColumnDoors` (`condenser`) | read: the note says draws, steam and pumparounds stay for the day a condenser returns. The door removes them, and the hint says so | A stale comment | Correct the note | open |
| N10 | note | `CO:2254` | read: `oilWeights` is worked out and held per run, and is the same for every unit on one package | One array on the world list per absorber and regenerator | Hold it once beside the package's data | fixed: one array per package on `ColumnOperation`. Not run |
| N11 | note | `CO:2188`, `ColumnCycle.contact` | computed: after the off gas is freed, several cycles of gas go through at once at a low ratio, and part of it passes untreated | A short puff of dirty gas after a long block. Conserved | None needed; say it in the guide | open |
| N12 | note | `V3EditorDraft.java:138-154` | read: still throws for an absorber. Every way in is closed before it (`ProcessSimulatorScreen.java:884`, `V3ClientPresets.java:167`) | None today | None | open |

## The 26 sites of `COLUMN_PLAYER_SIDE_REVIEW.md` section 3

| Sites | What | Handled | Where |
|---|---|---|---|
| 1 to 4 | every design has a duty, steam or total reflux | yes | `ColumnDesign.java:62-76, 103`, `ColumnService.java:67` |
| 5 | the amine read from the feed | yes | `ColumnService.java:52` (stream "solvent"), `CO:1791-1792` |
| 6 | one feed, a condenser temperature and a duty in the operating point | yes | `ColumnOperatingPoint.java:34, 128, 146` |
| 7 | a condenser of one of three kinds | yes | `ColumnComponents.java:113, 212, 225`, `Overhead.java:17` |
| 8 | set points of one feed | yes | `Setpoints.java:71` |
| 9 to 11 | the amine from the taken feed; the request's condenser and duty; the refusal at the sump | yes: an absorber's solve is its own and meets none of them | `ColumnSolve.java:138-142`, `AbsorberColumn.solve` |
| 12 | the feed holds the amine; a duty in the helper request | yes; the helper request still names both, for its properties only | `SolventFeed.java` (constructor, `request`) |
| 13 | oil arrives in the solvent | **half**: the solvent's oil yes, the gas's no (F2) | `SolventFeed.java` (`oil`, `table`) |
| 14 | a table boils or not; shares per mole of one feed | yes | `SplitTable.java:291, 376, 775` (`meet`, `untreated`) |
| 15 | the closure's rest is a condenser's | yes: the bottoms take it | `ColumnCycle.contact` |
| 16 | mass from the design's one feed | yes | `CO:640-655`, `CO:2190` |
| 17 | a start and a taken state have one feed | yes | `CO:2201-2235` (`untreated`, `absorb`) |
| 18 | anion and bound gas from `FEED` alone | yes | `CO:1793`, `CO:2055-2064` |
| 19 | the overhead train in every column | yes | `ColumnBlueprint.java:94-101` |
| 20 | one feed valve; the off gas's temperature | yes | `ColumnStarts.port`, `PortConditions.java:31, 41, 60` |
| 21 | three specifications and one feed on the wire | yes | `ColumnWire.java` (the byte of flags) |
| 22 | the old editor's draft | by refusal (N12) | `ProcessSimulatorScreen.java:884`, `V3ClientPresets.java:167` |
| 23 | the door | yes | `ColumnDoor.java:173-238, 348` |
| 24 | the sheet's ports, amine and duty | yes; the reason of a failed run no (F8) | `ColumnUnit.java:103-129`, `AbsorberBlockSolve.java` |
| 25 | the client's groups, drawings and entries | yes | `ColumnDoors.java:372-380`, `CalculatorColumn.java:337-342, 463`, `AssemblyDiagram.java:68`, `ColumnBlock.java:174, 247`, `OperationColumn.java:92` |
| 26 | a condenser set point on every column | yes | `ControlOutputs.java:48-52` |
