# Code review: a player's column in amine service (C6a step a4 and C6b)

Read 2026-12-26 on `git diff 886da7d66...claude/amine-column-plant -- src` (45 files of `src/main`), line numbers at `ef3a07299`. Nothing was run. **read** = seen in the code at the line given; **measured** = from the plant thread's stored logs, renders and results; **candidate** = inferred, not confirmed. Paths are under `src/main/java/com/wormzjl/icheme/`. The claims are `COLUMN_PLANT_SERVICE_PLAN.md` section 10.

## 1. Summary

4 defects, 2 risks, 5 notes. No hydrocarbon result moves. No moles or energy are lost in the running column. The sheet loses the ejector's steam under vacuum (F2).

**Matters most**
- F1: on a sheet, a change of the amine (or its removal) after a steady run breaks every later run until the screen is reopened.
- F2: a sheet's vacuum column on a steam ejector drops the ejector's steam: mass in is not mass out.
- F3: the operation page's feed set point in kg/s reads 4.8 % low: 28.6 for 30.
- F4: Save as template keeps an amine column as a hydrocarbon column with reflux ratio 0, and says "saved".

**1. Saves**
- State 59 (read): the solvent part is a list of none or one, last in the table. A part that does not validate, or an unknown amine, gives no state: the unit solves again and no fact is touched. State 58 is refused whole. The strong anion is saved in the table and read again from the feed account at each cycle before a solve of a taken state.
- Shape fields 22 (read): `Service` by name, written only when not hydrocarbon; absent reads hydrocarbon with no repair. The corpus image holds an amine column with its operating point. An unknown name: F5.
- `SimulatorResults` 5 (read): both readers compare the number before they decode anything (lines 58 and 117), so format 4 bytes are dropped, never misread. The reason given holds: the display's request goes through `ColumnWire.writeInput`, which gained a flag.
- The three test world cases (measured): the stored-case tests of the diesel and cracking units failed in the first run (`t1`) and are not among the failures of the later ones. That the old bytes come back with the old writer is the thread's claim; no stored output shows it.

**2. Wire and schedule** (read)
- Write and read agree in order and count for the input, the choices and the operation view. A sour water chemistry is refused at the writer. The server makes the design again with `ColumnDesign.of` and answers a refusal.
- No packet handler, menu open or block-entity load forces a process update. The set points' conversion on opening the page is arithmetic on the saved design. The Service keys edit the client's own sheet, so they answer at once and nothing is pending.

**3. Hydrocarbon results** (read): unchanged in effect in all seven classes named. `Setpoints.of(point)` divides by the same rate, `withChemistry(null)` gives the same request, and the blueprint keeps its slots and links in order. What changes by design: two flags and enums on the wire, one zero count in a unit's state, one warning where a feed holds an amine.

**4. New paths** (read)
- The sheet uses the running column's own `SolventFeed`, `SplitTable` and prices, with the same closure and the same idle rule. `theSheetsRegeneratorIsTheRunningOne` holds the lean loading to 1e-5 and the condenser to 1e-4 at 6, 7.5 and 9 MW.
- `salts` and `weak` are one rule for both; a salt goes whole to the bottoms' water.
- `networkMoles` and `designTaken` bind by the same law at the same design temperature, both without a strong acid, so Start is consistent. 1,379.3 apparent are 1,313.4 network mol/s (measured: the stored render's 4,728.1 kmol/h).
- Draws are refused at three places with one text: `ColumnDesign.java:67`, `ColumnDoor.java:145` (a sheet run and Save design) and `ColumnSolve.java:342`. Stripping steam is refused at the first two, reboiler duty 0 at the first.

**5. Screens** (read, renders seen): labels in full, one unit per value, no maker or grade names. Off keys say why on their hover.

**6. A2 sites:** section 3. The two named by the thread are 2 of 26. The largest are the amine read from the feed gas, and one feed in set points, state and sheet.

**7. Tests** (measured): the two last test runs (`t3`, `t4`) ended green; the second game test run passed (1 of 1). The first (`g1`) failed: Start was asked while a device was held, so the test now asks again. Gaps are in section 4.

**Checked and dropped:** a stale `answer` after a failed solve (the failure leaves the block first); the cost of `ColumnDoors.solvent` per frame (sums only); a null component design at `Setpoints.of` (the trays refuse a point without components).

**Not checked:** F1 and F2 in a run; the French, Chinese, Spanish and Japanese texts (due at the translation commit).

## 2. Findings

| # | Severity | Place | Fault | Scenario | Proposed fix | State |
|---|---|---|---|---|---|---|
| F1 | defect (read) | `science/flowsheet/Report.java:52-58`, `science/flowsheet/unit/ColumnBlockSolve.java:69`, `science/column/v3/thermo/V3AmineProperties.java:78` | `Warm.current` builds the amine model of the last run's request on the new sheet's compounds. Where the sheet no longer has that amine, `MaterialCatalog.restrict` throws. The throw is in the block's constructor, and `FlowsheetCompiler.java:188` catches only `FlowsheetFailure`, so the whole run ends as `run.broken`. Before the package, the same check answered false | Run a regenerator on monoethanolamine. Change its feed to methyldiethanolamine, or set the column to hydrocarbon with a crude feed. Run: "restrict: Monoethanolamine is outside package". `SimulatorRunner.steady` only changes on a steady run (405), so each later Run fails the same way until the screen is reopened | In `current`: false where the package lacks a compound of the seed's basis or one of the amine's two bound compounds, before the model is built. Test: two runs, the amine changed between them, the second starts `LEARNED` | fixed (e3ea05adf): a kept state whose compounds or amine the sheet no longer holds is not taken; the run learns its start |
| F2 | defect (read) | `science/flowsheet/unit/ColumnBlockSolve.java:192, 432-450`, `ColumnUnit.java:94-95` | With a top under ambient pressure and a steam ejector, the condensed motive steam is put on the sour water port. In amine service that port does not exist and is not written. The steam enters the sheet (`EjectorUnit.motive`), its heat is in the condenser's duty, and its mass leaves nowhere. The running column does keep it: `ColumnCycle.java:300` splits it by the table's water row, nearly all to the bottoms | A regenerator at 0.5 bar with the ejector, which is the default there. The gap is the motive steam, of the order of the vent (candidate: 1 to 2 kg/s for 30 kg/s of solvent). The stored render `05-amine-block-vacuum` shows the case as allowed | Put the steam where the running column does: one shared split by the table's water row, then the bottoms' state again. Or allow only the vacuum pumps in amine service; that is a choice for the owner. See also F6. Test: `closes(run)` at 0.5 bar with each vacuum | fixed (e3ea05adf) by S33: a steam ejector is refused in amine service at the design, on the door (its key off with the reason), at the sheet's solve and for a built column. Nothing was removed near `ColumnCycle.java:300`: that branch is general, a hydrocarbon column with a steam ejector uses it |
| F3 | defect (read, computed) | `runtime/fluid/ColumnOperation.java:641, 978` | The feed's target in kg/s is the set rate, in network moles, times the design's mass over its *apparent* moles | 30 kg/s of 30 wt% amine at a loading of 0.45: 1,313.4 × 30 / 1,379.3 = 28.6 kg/s. The actual flow beside it reads 30.0 at rest, so the column seems to run 5 % over its set point | Divide by the moles the set points are per: `u.setpoints().designFeedRate()`, or `networkMoles` of the design. For hydrocarbon both are today's number; keep today's expression there so it stays bit-equal. A2's solvent port needs the same function | fixed (e3ea05adf): in amine service per mole of the network's feed (`designFeedRate`); hydrocarbon keeps its expression. The design's feed is 32.9 kg/s, 30 of solvent and 2.9 of carbon dioxide, and the page now reads that |
| F4 | defect (read) | `client/gui/screens/inventory/V3EditorDraft.java:152`, `V3ClientPresets.java:157-160`, `ProcessSimulatorScreen.java:885`; load: `science/flowsheet/unit/ColumnDoor.java:317` | A column template has no service. Before, an amine column could not be saved as one: the reflux value threw. Now the value is 0, the file is written, and the screen says it was saved. Loading it takes the service off the door | Save T-201 (amine) as a template, load it on a new column: hydrocarbon service, reflux ratio 0. In the constructor the same template gives a crude column at reflux 0, or is listed as unusable (candidate) | Write `service` in the template by name, only when not hydrocarbon, and set it on load. Or refuse the save with a reason. The file is a player's fact, so the first is better. Absent stays hydrocarbon | fixed (e3ea05adf): `service` in the template by name, written only when not hydrocarbon; an unknown name is listed as a file that does not read. The door keeps its reflux ratio for the way back |
| F5 | risk (read) | `science/equipment/ShapeRepair.java:235-239` | An unknown service name reads as hydrocarbon with a repair, and the next write leaves the key out: the player's fact is gone. The letter of the rule ("Never discard a fact") does not allow it. Practice does: a kettle's `Service` (fields 20) and the cooler kinds repair the same way, and `FORMATS.md` states it. The sheet file's `material` keeps the unknown name instead | Only a world opened in an older build, or a constant renamed without an alias. The column then wants a tee, a distillate valve and a boot, and stands incomplete. Its saved point has reflux ratio 0 | Keep the repair, since the design must be readable. Add the alias rule as a comment at the enum, so a rename in A2 brings its alias. If the owner wants the letter: keep the raw name beside the service and write it back | repair kept, as decided (e3ea05adf): the alias rule stands at the enum |
| F6 | risk (read) | `science/plant/column/ColumnCycle.java:300-307` | In amine service the ejector's condensate is priced and delivered as bottoms at the sump's temperature. Energy closes, but the heat that brings it from the receiver to the sump is taken off the condenser, not asked of the reboiler. The solvent also gains that water at each pass | 1.5 kg/s from 50 to 100 °C is about 0.3 MW, on a condenser of about 1.1 MW (candidate numbers) | Goes with F2: with vacuum pumps only in amine service, both are gone. A regenerator runs at 1.5 to 2 bar, so few players would miss the ejector | gone with F2 (e3ea05adf) |
| F7 | note (read) | `runtime/fluid/SavedEquipment.java:106-116`; `runtime/assembly/AssemblyService.java:556, 580`; `runtime/assembly/ColumnStarts.java:132` | A saved feed its service cannot run on gives a null design here, and the reason is lost: the column says "the design has no operating point", and with a table in force it asks no solve and says nothing (`ColumnOperation.java:1395`). The same feed throws out of `Setpoints.of` at Start and on opening the page, with no catch | Not reachable today: `ColumnDesign.of` checks the feed first. A later change of `LEAST_AMINE`, or A2's columns whose feed has no amine, reaches it | One function that answers the request or the reason, used by all four | fixed (e3ea05adf): `ColumnPoint` answers the request and the set points, or the reason, at the four places; the running column shows the reason with a table too |
| F8 | note (read) | `science/flowsheet/unit/ColumnDoor.java:82`, `science/flowsheet/SheetCompounds.java:105` | The door reads the setting in any case, the compounds' list compares it exactly with `AMINE` | A hand-written sheet with `"service": "amine"`: an amine door whose sheet lacks the bound compounds; the run is refused | Both through `ColumnDoor`'s reader | fixed (e3ea05adf): both through `ColumnDoor.serviceOf` |
| F9 | note (read) | `network/NetworkProtocol.java:98`, `documentation/reference/FORMATS.md:88` | The rows of `icheme-51` do not name the service at the end of the operation view (`AssemblyNetwork.java:297`) | A2 appends to the same payloads and reads this list | One clause in each | fixed (e3ea05adf) |
| F10 | note (read) | `SavedEquipment.java:113`, `ColumnOperation.java:1395` | The catch also covers hydrocarbon columns, where a bad point threw before | A damaged point now stops silently | Goes with F7 | fixed with F7 (e3ea05adf) |
| F11 | note (measured) | render `05-amine-block-vacuum` | The block shows `...sheet.port.condenser_a` and `reboiler_b` as raw keys; `en_us.json` has only `_in` and `_out` | Whether the client shows them, and whether crude blocks do too, is a candidate: the port ids are older than this package | Look at a crude block's render; if the same, a follow-up of its own | no player sees it: the client names an end by its role, only the render tool printed the raw port. The tool now names the role too (e3ea05adf); no line of `en_us.json` was missing |

## 3. Where C6b needs a condenser, a reboiler or one feed (A2's sites, not defects)

All read. The step is that of `ABSORBER_EQUIPMENT_PLAN.md` section 10.

| # | Place | What it assumes | Step |
|---|---|---|---|
| 1 | `science/equipment/ColumnDesign.java:62-64` | every design has a reboiler duty specification | A2.1 |
| 2 | `ColumnDesign.java:69` (`NO_DUTY`) | an amine column has reboiler duty | A2.1 |
| 3 | `ColumnDesign.java:71-72` | no duty means stripping steam into the sump | A2.1 |
| 4 | `science/equipment/ColumnService.java:26-28, 42-56` | `AMINE` means total reflux; a request without `TotalReflux` is "beyond" | A2.1 |
| 5 | `ColumnService.java:37-39`, `science/plant/column/SolventService.java:74-99` | **the amine is read from the feed. An absorber's feed is the gas, which has none: "its feed holds no amine"** | A2.1, A2.3 |
| 6 | `science/equipment/ColumnOperatingPoint.java:112-127, 145-165` | one feed; condenser temperature and reboiler duty always | A2.1 |
| 7 | `science/equipment/ColumnComponents.java:106-113, 305-308` | a condenser of one of three kinds, always | A2.1 |
| 8 | `science/plant/column/Setpoints.java:43-48`, `SolventService.java:124-131` | values per mole of one feed that is a solvent | A2.4 |
| 9 | `science/plant/column/ColumnSolve.java:340` | the amine from the taken feed | A2.3 |
| 10 | `ColumnSolve.java:631-636` | total reflux, a condenser temperature and a duty in every request | A2.3 |
| 11 | `ColumnSolve.java:675-687` | a refusal at the sump is a solvent that does not boil | A2.3 |
| 12 | `science/plant/column/SolventFeed.java:68, 107-117, 137` | the feed holds the amine (the anion is per mole of it: division by 0 for a gas); a duty and a condenser in the helper request | A2.3 |
| 13 | `SolventFeed.java:178, 223` | every product but the off gas is a liquid at its bubble point; oil arrives in the solvent | A2.3 |
| 14 | `science/plant/column/SplitTable.java:262-265, 496-551` | a table "boils" or not; shares per mole of the one feed | A2.3 |
| 15 | `ColumnSolve.java:750-761`, `SolventColumn.java:88-96` | the closure's rest is a condenser's duty, or goes to the bottoms | A2.3 |
| 16 | `runtime/fluid/ColumnOperation.java:641, 968-978` | mass from the one design feed (F3) | A2.5 |
| 17 | `ColumnOperation.java:1546-1562, 1568-1583` | Start and a taken state have one feed and its steam | A2.5 |
| 18 | `ColumnOperation.java:1745-1747, 1820` | the anion and the bound gas are read from the `FEED` port alone | A2.5 |
| 19 | `science/assembly/ColumnBlueprint.java:93-125` | condenser, receiver, reflux pump and reflux valve in every column | A2.2 |
| 20 | `runtime/assembly/ColumnStarts.java:35-48, 104-130`, `science/plant/column/PortConditions.java:28-30` | one feed valve; the off gas leaves at the condenser's temperature | A2.2 |
| 21 | `network/ColumnWire.java:189-195, 367-382` | three specifications; an absorber's throws in the writer; one feed | A2.7 |
| 22 | `client/gui/screens/inventory/V3EditorDraft.java:138-154` | three specifications; an absorber's throws | A2.7 |
| 23 | `science/flowsheet/unit/ColumnDoor.java:143-149, 272-282, 381-383` | one feed; three specifications; an absorber's throws | A2.6 |
| 24 | `science/flowsheet/unit/ColumnUnit.java:94-107`, `ColumnBlockSolve.java:110, 130, 304-320`, `SolventColumn.java:53-79` | one `feed` port; the amine from it; a duty | A2.6 |
| 25 | `client/gui/flowsheet/ColumnDoors.java:311-317`, `client/gui/common/CalculatorColumn.java:332-340`, `AssemblyDiagram.java:69-146`, `client/gui/flowsheet/ColumnBlock.java:343-395`, `OperationColumn.java:92-107` | "needs reboiler duty"; condenser and reboiler groups; the overhead train drawn; the condenser entry shown | A2.7 |
| 26 | `runtime/control/ControlOutputs.java:41, 173` | a condenser set point on every running column | A2.7 |

- Texts to change with them: `NO_DUTY`, `gui.icheme.column.service.amine.hint` ("The reboiler drives the gas out of it"), `door.status.amine_duty`.
- `refluxesAll()` answers "no tee, no distillate, no water, no reflux ratio" at nine places outside its own class. For an absorber the answers are right and the name is not. The question to ask there is what overhead the column has: a condenser with reflux ratio, one with all returned, or none.
- `SheetCompounds.java:104-109` already fits an absorber: it adds the amine's compounds where any feed of the sheet holds an amine.

## 4. Tests

**Prove what they say** (read): the two blueprint tests, the matcher's, `ColumnServiceTest`, the wire round trips, the shape image, the table to the bit after a reload with no solve asked, the sheet against the running column, the salt, the idle condenser, and the game test (complete, three ports, service `AMINE`).

**Say more than they prove**
- `sizeAllSizesTheRegenerator`: a diameter between 1 and 4 m and a green lamp. The plan says 3.0 m; the test does not hold it.
- `aColumnsServiceReadsByNameAndAnUnknownOneIsHydrocarbon`: shows the repair, not what the next write does (F5).

**No test at the review; the state after the fixes** (`e3ea05adf`)

| Behaviour | Finding | State |
|---|---|---|
| a second run after the amine changed | F1 | `FlowsheetAmineColumnTest.anotherAmineStartsAgain` |
| the balance under vacuum | F2 | `underVacuumItTakesAVacuumPump` on the sheet (each vacuum) and in `ColumnServiceTest`; the door in `DoorUnitsTest` |
| the feed's target in kg/s | F3 | in `AmineColumnRunTest.aRegeneratorComesUpByItselfAndRestsAtASteadyFeed` |
| a template of an amine column | F4 | `ColumnTemplatesTest.anAmineColumnsTemplateKeepsItsService` |
| a saved point its service cannot run on | F7, F10 | `ColumnServiceTest.aSavedPointAsksOrSaysWhyNot`. The reason beside a table in force: `AbsorberRunTest.theReasonShowsBesideATableInForce` (package A2) |
| the service's name in any case | F8 | `FlowsheetAmineColumnTest.theServiceReadsInAnyCase` |
| a sheet run with draws or steam is refused | | `aDrawAndStrippingSteamAreRefused` |
| Start's set points as network moles | | the point `ColumnStarts` reads, in `aSavedPointAsksOrSaysWhyNot`; Start itself in the game test `assembly-amine`, not run since the fixes |
| the reflux ratio left out of a column's control outputs | | `ControlOutputsTest` |
| a solvent part that does not validate drops the table and nothing else | | `aSolventPartThatDoesNotReadDropsTheTableAlone` |
| results of format 4 dropped, and an amine column's display through format 5 | | `itsStoredResultsHoldItsRequest` |
| hydrogen sulfide and a second amine; oil; a pumparound | | in `anotherAmineStartsAgain`; `oilAndAPumparoundCloseToo` |
| the diameter `Size all` gives | | 3.0 m held in `sizeAllSizesTheRegenerator` |
| the warning `column.unserved` | | package A2: `ColumnNoticeTest`, and on the door before a run `DoorUnitsTest.anAmineInAHydrocarbonColumnIsSaidBeforeTheRun`; a run the solver refuses now names the service too |
| the warning `column.unsettled` | | package A2: `ColumnNoticeTest` |
