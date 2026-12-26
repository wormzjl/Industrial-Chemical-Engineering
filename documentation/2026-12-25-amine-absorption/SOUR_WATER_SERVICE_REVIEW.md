# Review of the sour water service (W-a to W-h) and of T1

2026-12-26, on `40ebdb03d`; commits `d023b0dca` to `a1b9ea314` of the package, without what merge `570f24f10` brought.
By reading and hand calculation. Nothing was compiled or run. **read** = seen in the lines named; **reasoned** = worked out, not checked by a run.
`CO` = `runtime/fluid/ColumnOperation.java`; `CC`, `CS`, `SF`, `ST`, `SW` = `ColumnCycle`, `ColumnSolve`, `SolventFeed`, `SplitTable`, `SourWaterService` in `science/plant/column/`.

## Summary

**Verdict: 4 defects, 4 risks, 12 notes. None breaks conservation, a saved fact or the engine schedule.** One simplification needs the owner's decision (R1).

Defects, in order of weight:

1. **F1. After a refused solve, a change of chloride, caustic or gas content asks for no new solve.** The cycle sees the change, but the request
   is dropped while the composition stands inside the refused state's bands, and those hold neither charge nor the 10 % gas band.
   With 0.10 mol/kg of chloride unseen, the bottoms read 1,703 mg/kg of ammonia wrong. The amine's anion has the same hole.
2. **F2. A stripper on live steam alone is told "the reboiler does not boil the solvent".** It has no reboiler and no solvent. With its steam line empty,
   the passing column does not say that steam is missing.
3. **F3. The running column rates its feed nozzle on ions counted as molecules.** The simulator, and a pipe with the same water, count molecules only.
   At 5 bar: 0.27 against 0.06 mm/year of ammonium bisulfide attack for one water.
4. **F4. The size of the bottoms' buffer leaves out the live steam.** At 77 mol/s on 560 it is about 12 % short: 105 s of make in place of 120 s.

Risks:

- **R1 (check D). The trays hold chloride at the sump's strength.** My tray balance gives 157 mg/kg of ammonia too much at 0.10 mol/kg of chloride (1,920 against 1,763),
  78 at 0.05 and 16 at 0.01. It confirms the thread's "at most about 150 of 1905". More duty does not remove it. It is written as an open item, not put as
  a decision; `rules/physics.md` asks for the owner's approval. Options are in the table.
- **R2.** A water with under about 1 mg/kg of gas passes the service's own check and fails later with another reason.
- **R3 (T1).** A deadline in the new last start counts as a refusal, not as an unfinished solve, so the column does not try again by itself.
- **R4.** No test covers F1 to F4, caustic in a running column, or an empty steam line.

Checks A to L:

- **A conservation: right** (read). Each kind of cycle converts what it takes and no more. The 1e-12 is the engine's own `PortPlan.DUST`.
- **B live steam: right** (read) but for F2 and F4. The dilution fix is in the right stage and covers caustic too. An amine still refuses steam.
- **C two laws at the sump: right** (read). The network's law sets shares only. No band reads the bottoms, so the two laws cannot chase each other.
- **D:** R1.
- **E salt notice: right.** Recomputed 38.8 °C for the reference. Tested as a function only (N5).
- **F formats: right** (read). By name; optional state; a mismatch drops the state and no fact. No corpus image holds the new service (N6).
- **G interface: right in effect** (read). The amine's arithmetic keeps its order and its values. Some kind tests remain in the solve (N1).
- **H engine schedule: right** (read).
- **I T1: right** (read) but for R3. A request that solves today takes the same path. No half state.
- **J player texts:** F2. The rest is in full words, metric, without product names.
- **K memory: right** (read); two arrays per column could be two or three numbers (N7). No target, no auto sizing.
- **L tests: no tolerance widened, no assertion weakened** (read). `left-out.txt` gains `HeavyOilInAGasLineTest` alone. Gaps: R4, N8, N9.

**Not checked:** any run or client look; the plan's measured numbers; the claim that 16 regenerators are bit-equal (I read the arithmetic, not the comparison); translations.

**Runs that would settle the rest,** after the fixes: `SourWaterColumnRunTest`, `ColumnSolveSourWaterTest`, `ColumnCycleTest`, `FlowsheetSourWaterTest`, with the cases named in R4.

## Findings

| # | Place | Expected | What the code does | Scenario | Proposed fix | Label |
|---|---|---|---|---|---|---|
| F1 | `CO:1457`, `CO:1559-1561`; the ask at `CO:2292-2295`; `Refused` at `CO:122` | A refused state holds off only a second solve of the same state. The strong charges and the gas content are part of the state: `STRONG_IONS` and `SOUR_GAS` exist because the composition band does not see them | `drifted` asks COMPOSITION for a charge or gas content off the table. `request` returns without a solve while `inside` finds the refused reference within `DriftBands.check`, which reads neither. The old table stays in force | (a) Table solved without chloride. Chloride rises to 0.20 mol/kg, that solve is refused; chloride settles at 0.10. No solve is asked. The table gives the bottoms none of the 0.10 mol/kg of ammonia the chloride holds: 1,703 mg/kg low. (b) A solve is refused because the feed was plain water for a while. The gas returns at 0.12 mol/kg in place of 0.50: the composition moved .0043, under its .005, so the old table stays. In amine service the anion of `CO:2296` meets the same return | Keep the two charges with the refused state, and let `inside` ask the same question as `drifted` against it (charges, and `SourWaterService.drift` where the service has ions). One place answers "same state?" for both services | Code read; numbers reasoned |
| F2 | `CC:371`, `CC:511`, `CC:515`; `CC:638-648` | A message names what the player's column has and what is missing | A passing or tripped column on water shows "the reboiler does not boil the solvent"; a departure is given as "% of the reboiler's". `pass` adds PASSING, FEED_SHORT and a full outlet, never STEAM_SHORT | A stripper on 77 mol/s of steam, no kettle; the player shuts the steam valve. The status names a reboiler that is not there, and no line names the steam | Two parts, both in the cycle. The service gives the words for what does not boil ("the heat does not boil the water"). `pass` adds STEAM_SHORT by the rule the stripping cycle uses, for any column whose set steam did not come | Read |
| F3 | `CO:1799` (ions leave the tags), `CO:2041-2045` and `CO:1202-1217` (the spot on `step.feed()`); `CorrosionStandard.java:252-267`; `CorrosionLaw.java`, `AMMONIUM_BISULFIDE` and `SOUR_WATER`; the sheet: `SheetMetallurgy.java:275-281` | "The feed as it entered": one water has one corrosion rate in the pipe, in the simulator and at the nozzle | The standard takes a partial pressure as moles over all moles times the pressure. The running column hands it the feed after its ions became molecules. The sheet hands it the wire's stream, whose ions are tags | 0.20 mol/kg of sulfide, 0.19 of it bisulfide, 0.30 of ammonia, 5 bar. Running: .018 bar, .27 mm/year. Sheet and pipe: .0009 bar, .06 mm/year. The wall's life is set by the worst spot, which for a stripper is probably the wet top, so mostly the shown nozzle rate is wrong | Give the spot the feed as the network carries it: the moles less the cycle's part of `freed`, with those ions back in the tags. Keep the temperature from the converted enthalpy. If the network's pipes should count bisulfide as sulfide, that is a change of `CorrosionStandard` for every line, and the owner's | Code read; rates and worst spot reasoned |
| F4 | `ST:804-822` (`perFeed`, the `solvent != null` line); users `CO:2137`, `CO:2183`, `CO:2433` | The method's own comment: a product's moles per mole of feed count the steam taken with it. On live steam the steam's water leaves with the bottoms | For a column on water it splits the feed's fractions alone. That was exact while an amine refused steam | 77 mol/s of steam on 560 of feed: make about 630 mol/s, buffer sized for about 555. It holds 105 s of make in place of 120, and the inlet is cut that much sooner when the outlet shuts. The outlet's rate uses the actual make, so a steady column is not cut | In that line, add the reference's steam ratios to the water before the split. An amine has none, so its value keeps its bits | Read; numbers reasoned |
| R1 | `SF:172-180` (one charge per kg for the whole column); `SOUR_WATER_SERVICE_PLAN.md` section 8; batch `README.md:404` | Salt does not evaporate. The stripping section's water is about 13 % more than the bottoms (3 MW), so the chloride per kg is 13 % less on the trays than in the sump | Every tray holds the sump's molality, so the trays pass down 13 % more ammonium than there is chloride for it in the bottoms. The surplus is set free in the sump, where one stage strips little of it | Tray balance, 9 stages, ammonia volatility 11.7, vapour .1335 of the bottoms. Bottoms' ammonia as built / with the tray's own molality: 1,920 / 1,763 mg/kg at 0.10 mol/kg of chloride, 990 / 912 at .05, 246 / 230 at .01. The run gave 1,905. The surplus follows the chloride, about 8 % of it, and not the duty. It reads high, so a player sees water less clean than it is. On steam alone it is about 0.002 mol/kg | The owner's, with these numbers. **A:** accept, as a named simplification. **B:** give each stripping tray the strong ions by its own water: the salt's flow is constant down the section. It is exact, inside V3's sour water properties, and moves every salted reference by up to 9 %. **C:** one factor for the trays from the overall water balance: simpler, right for the kettle case, not for each tray | Code read; numbers reasoned |
| R2 | `SW:58`, `SW:69` (1e-9) against `SW:84` and `SF:40` (1e-6, `DriftBands.NEW_COMPONENT`) | One threshold says whether a feed holds gas | A feed whose two gases are each between 1e-9 and 1e-6 of its moles passes `require`. Neither reaches the column's axis, which is then water alone | Water with 0.5 mg/kg of ammonia, as after a good stripping. The solve fails on a column without a volatile compound in place of the service's "no ammonia and no hydrogen sulfide" | Use the axis' threshold in `require`, per compound, and drop `LEAST_GAS` | Thresholds read; the later failure reasoned |
| R3 | `V3ColumnCalculator.calculateAbsorber`, its `catch (CancellationException)`; `CO:1393`, `CO:1404` | A solve the worker did not finish is tried once more after a wait | The new start swallows the cancellation and returns the earlier failure. The caller sees a finished failure: a refusal, held while the state stays inside its bands. `calculateChemistry` has the same pattern | A loaded server: the column would solve in the cooling steps, the deadline passes, and the gas goes untreated until its state changes | **A:** let the cancellation through, so one retry follows; a request that truly needs too long then costs two full deadlines. **B:** keep it, and say in the reason that the last start ran out of time. Same choice for both callers | Read; load case reasoned |
| R4 | `SourWaterColumnRunTest`, `ColumnCycleTest` | Each rule of the service has a case | No case for: a refused solve followed by a change of charge; an empty steam line (the comment over `liveSteamRunsTheColumnWithoutAReboiler` says "no steam line, no strip", and nothing tests it); the feed spot of a feed with ions; the buffer on live steam; caustic in a running column | Each of F1 to F4 passed the suite | Add the cases with the fixes: the first, second, third and fifth in `SourWaterColumnRunTest`, the buffer in a `perFeed` case beside the split table's tests | Read |
| N1 | `CS:390`, `CS:695`; `SF:149, 216, 276, 287`; `CO:1794, 1888, 1951, 2294` | Plan: no test of the service's kind in the solve or the cycle | `ColumnCycle` has none. The solve and `SolventFeed` ask `amineId() == null`, `CO` asks `ions != null` | A third service on water would have to visit each | Move the draws' refusal, foaming and the ions' part behind `AqueousService`. The `ions != null` tests in `CO` read data and may stay | Read |
| N2 | `CO:1960` with `CS` (price = the product's enthalpy per kg times molar mass); `SheetTags.sourWater` (lines 238-240) | An ion that leaves the fluid leaves the water's temperature as it was, as the inlet does | The running column takes the ammonia out at the bottoms' mean enthalpy per kg. The sheet takes the true difference of two states. Both books close | With 0.1 mol/kg of ammonium the bottoms' temperature differs by a few tenths of a kelvin at most between the two | Keep the bottoms' dissolved enthalpy in `Ions` beside the feed's, and take that | Code read; size reasoned |
| N3 | Plan section 3, "the totals of a unit hold the weak gases as compounds"; `CO:2026-2029` | Text and code agree | Taken counts the freed gases, produced is after the bottoms' ions are taken out. Their difference is the bottoms' ions, which the ledger books as converted | A reader who subtracts the totals finds ammonia missing | Correct the sentence | Read |
| N4 | `CO:1825-1837`, `CO:1870-1881` | Nothing converted on a frozen or tripped return | True for the books. The level reading alone uses the account with the freed gases in it | The feed level reads up to 1 % high for that cycle | None needed | Read |
| N5 | `SF` `salting`, `notice`; `SourWaterServiceTest.theOffGasSaltsWhereItsTwoGasesMeetTheSolidsConstant`; `gui.icheme.flowsheet.column.salt` | The notice is seen on a column | The function is tested; no solve or run at a cold condenser shows the notice. The sheet's text gives no temperature, the running one does | A condenser set to 30 °C | One solve at 30 °C that asserts the advisory; the temperature in the sheet's text | Read |
| N6 | `src/test/resources/compat/` | `rules/saves.md` asks for an image with a facts or shape **field** change. A new enum name is none | No image names `SOUR_WATER` (search of the resources). `aSaveHoldsTheIonsOfItsTable` round-trips the state in memory | A later rename of the enum constant would be caught by no image | Add a sour water column to the image of shape fields 22 before the merge | Read |
| N7 | `ST` `Solvent.Ions` | Many units in one world | `share` and `dissolved` are as long as the world's compound list, with two entries or so above 0 | Grows with every compound added | One number per ionisation record | Read |
| N8 | Plan section 6, line 140 | The named test exists | There is no `ColumnBlockSolveTest`. Sheet and running column are each held to the same numbers (155 ± 5) in two tests; with chloride the sheet's case has only a lower limit | N2 and F3 are differences between the two that no test sees | One test that gives both the same feed with ions and chloride, or correct the plan | Read |
| N9 | `SourWaterColumnRunTest.liveSteamAloneStripsFreeSourWater` | A bound near the value | 90 ± 12 where the plan measured 97.2 | A shift of 20 % passes | 97 ± 5, as the solve's test has | Read |
| N10 | `V3AbsorberRoute.java:133` | Starts that succeed are untouched | `rung` now adds its iterations to the attempts' count, on the routes by trays and by efficiency too. No result reads it | The reported count may differ from before; no split does | None | Read |
| N11 | `SF:115` with `SF:172-180` | One chemistry per solve | The feed's flash temperature is read with the undiluted charges, the trays with the thinned | Far under 0.1 K | None | Read; size reasoned |
| N12 | `FORMATS.md`, rows of state 59 and `icheme-51` | The text gives what is written | It does. The two rows of state 59 carry the same long text twice | One may be changed without the other | Keep the text in one row, and point to it | Read |

## What was found right, with the lines read

**A. Conservation.**
- Inlet: `SW:110-121` turns kg of tag into moles by the record's molar mass and leaves strong ions and accounts under 0 alone. `CO:1890-1898` books the cycle's part: moles and energy made, tags used up.
- Bottoms: `CO:1951-1963` takes x moles out and puts x times the same molar mass into the tag, on the bottoms' water; the ledger gets both.
- One mole of NH4Cl: tags .014007 + .035453 kg; as compounds .017031 + .036461 = .053492 kg. The chloride never becomes a compound; it goes whole to the bottoms' water (`AqueousService` `dissolved`).
- One mole of NH4HS: tags .046072 kg, compounds .017031 + .034081 = .051112 kg. The .00504 kg between them is hydrogen that the tag does not count, made and unmade in equal amounts per mole.
- A partial cycle converts the taken part f; the station keeps 1 − f of its ions. A cycle that takes nothing has part 0. A column without a table returns before any conversion; frozen and tripped returns stand before the booking.
- A passing cycle gives back what came as ions at the price it came at (`CO:1957-1960`).
- `PortPlan.java:38` defines `DUST = 1e-12` as the share of a stream that rounds away; `PortAccounts.take` (138-146) uses it. `CO:1894` uses the same share. No test's limit was widened for it.

**B. Live steam.** `CS:695-713`, `SF:172-180`, `SF:228-239`, `CC:504-516`, `CC:613-667`. The steam's water and heat are in the boiling heat, the trip's scale, the passing cycle and the closure.
A passing cycle condenses steam up to the boiling point, then the reboiler heats: a cold sump and steam beside a kettle both hold. The dilution fix `da4a65e24` acts on the solve's request, on both charges;
the table keeps the charge per kg of feed water, which is what the band reads. Two steam rows into the sump are refused by `V3ColumnInput.canonicalSteamFeeds` (one per stage).
An amine refuses steam in `ColumnService.refuses` and at `CS:696`. The text "Set the steam to the last tray" matches the window's own numbering.

**C. Two laws.** `SW:127-149`, `SF:276-307`, `CO:2292-2295`. A drum behind the column splits by the law that wrote the bottoms' ions. The solve reads the feed only, so the bottoms' split cannot ask a new solve.
A new table moves the feed's dissolved price by less than the 1 K band.

**E. Salt.** `SW:46-55`: log10(pNH3 · pH2S, atm²) = 14.82 − 4705/T. At 1.6 bar: water 6.8 kPa, ammonia .907 atm, hydrogen sulfide .605 atm, T = 4705/15.081 = 312.0 K = 38.8 °C. The notice appears where the off gas is colder.
Pascals are divided by 101,325; the text says "about". `DeterministicMath.log10` is used, and the package's plant code adds no plain `Math.log`, `exp`, `pow` or `sqrt`.

**F. Formats.** `FluidFacts.java` 793-855: the ions are the last part of an optional state; one that does not validate drops the state, and the column solves again. The service is saved by name.
Wire: flag 8 with two numbers, never beside flag 1 (`ColumnWire.java` 113-260). `SimulatorResults.FORMAT` stays 5; its content is carried by the same `writeInput`. The rows of `FORMATS.md` match.

**G. Amine arithmetic.** Diff of `SolventFeed`, `SplitTable`, `ColumnSolve`, `SolventService`. `basis` returns the apparent amine, so the anion per amine and its share in the bottoms are the same divisions as before; `follows` is the amine's row, `cleanFactor` the regenerator's.

**H. Schedule.** The conversion, the drift test and the request are in `ColumnOperation.cycle`; solves run in the solve service. No packet handler, menu or block load asks one.

**I. T1.** `V3AbsorberRoute.fromAWarmerSolvent`, `V3ColumnCalculator.calculateAbsorber`. It runs only after a failure of the four codes in `UNSOLVED`; at most 16 cooling steps, halved on a failure, none under 1 K.
It has its own attempts and returns either a fully published result or the earlier failure. A solvent already 5 K over its gas gets no such start.

**L. Lists.** `left-out.txt`: `HeavyOilInAGasLineTest` alone, with date and reason; the other changed line is W1's. `V3AbsorberTest`: "more than 20 iterations" became "more than the warmer column's own", which is stricter in meaning.
`CalculatorColumnTest`, `ColumnWireTest`, `ColumnCycleTest` and `ColumnSolveAmineTest` changed for new arguments and the new service; no expected amine value moved.
