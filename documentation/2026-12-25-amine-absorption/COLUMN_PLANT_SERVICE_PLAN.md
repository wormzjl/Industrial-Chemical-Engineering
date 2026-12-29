# C6: an amine column in a plant. Survey and build plan

2026-12-25, on `63374ce74`. No code, no Gradle run. Paths are under `src/main/java/com/wormzjl/icheme/`.
A statement about the code is **read** unless marked. *Candidate*: reasoned, not checked. *Pick*: my proposal. *Estimate*: by
hand for the reference regenerator (30 kg/s, 30 wt% MEA, loading 0.45, 16 trays, 7.5 MW, 100 °C feed): 147 mol/s of
amine, 1166 of water, 42 of CO2 released, 117 kW per K of feed.

## 0. What decides the package

1. **A passing column gives no heat, so an amine loop that starts cold can stay cold.** `ColumnCycle.pass` (501) sends the
   feed to the bottoms with the reboiler at 0. A regenerator's feed is heated by its own bottoms: cold feed, refusal, pass
   without heat, cold bottoms. Form in section 6; it is the one change of behaviour outside the chemistry.
2. **Bound compounds are never on V3's axis**, so the table reads them as not solved and asks a solve every cycle. The
   conversion between true and apparent moles belongs in `SplitTable` (sections 3 and 4).
3. **The boundary closes exactly as a crude column's does**: the network prices both sides and the condenser takes the
   difference. One case needs a rule: an idle condenser has no duty to take it (section 4).
4. **The service is a fact the player sets** (form A). Ports and slots must exist before any feed arrives (section 2).
5. State format 59 is claimed by this batch and by the pressure swing plan; neither has a row on `main` (section 7).

## 1. Today's path

| Step | Code | What it does |
|---|---|---|
| Start | `runtime/assembly/ColumnStarts.build` (54), `FluidWorldAuthority.startColumn` (1813) | Maps assembly slots to ports; stations exist only for the ports the assembly reports; set points from the operating point |
| Request | `ColumnOperation.cycle` (1667), `request` (1367) | No table: a START solve of the design's own feed (`designTaken`, 1523). Running: a solve of the feed taken (`taken`, 1534) when a band of `DriftBands.check` is crossed |
| Compounds | `ColumnOperation.compounds` (2174) | The feed's island carries the design's compounds, an outlet's what its account holds, and Water |
| Solve | `ProcessSolveJobs.ColumnUnitCommand` to `ColumnSolve.run` (316), `solve` (527) | Water on the axis or not; the feed's temperature from its enthalpy (`temperature`, 848); set points to specifications (`inputAt`); V3 |
| Table | `SplitTable.of` (399) | Per compound a recovery to each product; a compound the solve did not hold takes the nearest-boiling row |
| Prices | `ColumnSolve.solve` (670 to 700) | One network flash per product at its solved state; enthalpy per mass times each molar mass |
| Condenser | `ColumnSolve.closure` (488, called at 704) | Products less feed, steam, reboiler and pumparounds, all on the network's basis |
| Cycle | `ColumnCycle.step` every cycle | Splits the moles taken, prices them, closes on the condenser, trips or limits |
| Tags | `ColumnOperation.cycle` (1786 to 1840) | `BottomSite`, then `TopSplit`, then `TagSplit`; made moles booked by `WorldTopologyLedger.converted` (649) |
| Rest, reload | `UnitCut` levels; `ColumnOperation.restore` (511) | Port islands rest while levels stand; a reload resumes on the saved table without a solve; the warm seed is memory only |

- **Your list, confirmed**: products priced again by a network flash and the feed's temperature from the network's enthalpy;
  `SplitTable` maps streams to ports (`port`, 472); `TopSplit` acts in the running unit, `SheetTags` on the sheet;
  `ColumnBlueprint` always adds the overhead loop (98 to 128).
- `ColumnWater.onAxis` (34) decides: **confirmed**. Water goes on the axis when a compound with a hydrocarbon homomorph is
  above 1e-3 of the feed. The amines and the bound compounds have one, so an amine feed puts water on the axis today,
  but on the package's own model, without chemistry.
- Identities: `flowsheet/Report.java:54` compares a seed's revision with `V3PengRobinsonThermo.columnIdentity`:
  **confirmed**; an amine seed never matches, so the sheet would solve cold each time. `ColumnSolve:558` compares nothing:
  **corrected**. It takes the PR78 package's component basis as the axis; the running unit compares seeds by basis (`warm`, 498).

## 2. The service: set by the player (A) or read from the feed (B)

| | A: a fact on the column | B: from the feed |
|---|---|---|
| Before any feed | Ports, slots and sheet lines are known when the player draws the column | Unknown; the assembly cannot be checked |
| Traces | A crude column with slop amine stays a crude column | Switches at a threshold; `ColumnWater`'s own comment accepts such a flip between solves |
| Cost | One saved field and one choice in the door; a wrong service is possible and must be shown | None |

**Pick: A.** `ColumnService { HYDROCARBON, AMINE_SOLVENT }`, by name; `SOUR_WATER` is appended with its package. Which
amine it is comes from the feed, so a change of solvent needs no rebuild. When the feed does not fit:

- **Amine service, no amine or no water**: the solve is refused with "The column is set to amine solvent; its feed holds no
  amine", through `ColumnSolve.Failed` to FIRST SOLVE or SOLVE REFUSED. A table in force stays and the feed passes.
- **Amine service, a second amine** above 1e-3 of the first: refused, naming both. **Limit: a column runs no blended
  solvent.** Below that share it follows the first amine's row.
- **Hydrocarbon service, amine above 1e-3 of the feed**: an advisory, "The feed holds amine solvent; a column in
  hydrocarbon service releases no bound gas". Results do not move.

**Where it is saved, pick:** `ColumnComponents` and its `Choices` (`science/equipment/`, 30 and 214). The blueprint reads the
components, not the operating point, and kettle coolers were added there the same way under shape fields 20.

## 3. The feed onto the apparent axis

New class `science/plant/column/SolventService` (*pick*; pure, used by the running unit and the sheet).

| In the feed | On V3's axis |
|---|---|
| Water, the amine, CO2, H2S | Themselves |
| A bound compound | One amine and one gas (`V3Chemistry.boundCarbonDioxide`, `boundHydrogenSulfide`). The records' molar masses add up exactly, so mass closes |
| Light gases and hydrocarbons in the gas and the aqueous liquid, above a trace | Themselves; below it, the nearest-boiling row, as today |
| Oil liquid | Not on the axis (below) |
| Chloride tag (`acid_chloride`) | `strongAnionPerAmine`: kilograms over 0.035453 kg/mol, per mole of amine. `ColumnSolve.Taken` carries no tags, so it gains one number |

- **The solve's model.** `V3AmineProperties.of` (89) restricts the runtime catalog to the axis and both bound compounds.
  The job's model must hold them even where the island does not: `model.whole().on(compounds with the five added)`.
- **Temperature.** The network keeps bound gas bound; V3's feed flash releases it, which takes heat. If V3 got the network's
  temperature, a flashing feed would bring too much. *Pick*: find T where the network's enthalpy of V3's equilibrium
  phases (`V3AmineProperties.flashTP`, converted to true moles, `FluidThermodynamics.state`, 660) equals the enthalpy
  taken. Where nothing flashes this is today's result, and V3's missing steam-table correction (89 kW, 0.8 K of feed,
  *estimate*) never enters. It needs one public method on `V3AmineProperties`: its `split` (169) is private.
- **Oil (D10).** `ColumnSolve` keeps no phases of the feed today, only an enthalpy; the network's flash has them
  (`State.labelAmountsView(FluidThermodynamics.OIL)`). *Pick*: with ω the share of a compound in the oil and r its solved
  recovery to the bottoms, its row becomes ω + (1 − ω) r there and (1 − ω) r elsewhere. V3 gets the feed without the oil
  and its enthalpy. Cycle and solver do not change; the table keeps the oil in mg per kg of solvent for F1.

## 4. Products back to the network

- **Conversion.** `SplitTable` gets an optional chemistry part: the amine, the feed's map, and per product the share of
  its CO2 and H2S that is bound, from `AmineLaw` at the product's solved state. `split` (369) then goes true feed, apparent,
  rows, true products. Bound amine is capped by the amine present; the rest of the gas stays molecular. Shares are
  fixed between solves, so `split` stays proportional to the feed, which `ColumnCycle` relies on when it cuts throughput.
  With no chemistry part the present lines run unchanged.
- **Held flags.** A bound compound counts as solved when its amine and its gas are. Without this `DriftBands.check` (70)
  crosses COMPONENT every cycle and the column never rests.
- **Books.** Moles made and used go through `converted(made, 0, {})`, as `TopSplit`'s do. The heat of absorption is in the
  bound compounds' enthalpy, so no energy is booked.
- **Prices.** A liquid product is priced as the liquid it is, by `model.state` with the aqueous slot (the form
  `AmineColumnEnthalpyTest` verifies to 2 J/mol). A flash at its bubble point can put a little into the vapour: 1 % is
  about 0.4 kJ/mol, 0.5 MW here (*estimate*).

**Closure.** A crude column closes the difference between V3 and the network in the booked condenser duty: both sides
are priced by the network and the condenser is what is left. **The same holds here, exactly**, once feed and products
are true compositions. The water correction then shows only as a condenser duty about 15 kW off V3's: 0.2 % of the
reboiler, about 1 % of a condenser near 1.2 to 1.5 MW (*estimate*).

**Idle condenser.** V3's duty is 0, the network's remainder is about ±15 kW. If positive, `ColumnCycle` (474) trips every
cycle on "the condenser would heat the overhead"; if negative, small changes read as large departures. *Pick*: an
`idle` flag on the table. The condenser is exactly 0 and the bottoms' energy closes the balance (bottoms = feed + reboiler −
overhead), 0.13 K on the bottoms. Conservation stays exact.

**How often it solves** (*estimate*). The 3 % CLOSURE band is about 40 kW: 0.35 K of feed or 0.005 in rich loading, inside the
other bands. While a loop warms up the column solves often; at a steady feed not at all.

## 5. The overhead of a regenerator

**A missing product today**: `SplitTable.of` lists only streams the solve gave. A station without a product gives nothing and
reads 0 (`publish`, 659). A product without a station refuses the solve (`missingStation`, 1357). So the table needs no change.

| Place | Today | Amine service |
|---|---|---|
| `ColumnBlueprint` | Receiver with a boot, water valve, reflux pump, tee, reflux and distillate valves | Any drum, reflux pump and valve straight to the reflux nozzle; no water link, tee or distillate valve |
| `ColumnUnit.ports` (sheet, 92) | Overhead, distillate, water, bottoms | Overhead and bottoms |
| `ColumnStarts.port` (39), `ColumnBlock` (380 to 417), `AssemblyDiagram` (89), `PortColours` (38 to 40), `SheetPainter` | Map or draw all slots | Skip the absent ones |
| `ColumnSolve.overhead` (780), used by `airArea` and `trim` | **Leaves out water that is on the axis** | Must include it, or an air condenser is sized for the acid gas without its steam |
| `ColumnOperation.organicLiquid` (910), pump suction density | Leaves water out | Whole liquid; else the reflux pump has no density |
| `ColumnWater.settling` (called at 641) | Flashes trays without chemistry | Not called |

The water omissions also touch today's ethanol columns with water on the axis (*candidate*: their air condenser is sized too
small). I would change amine service only and list the ethanol case as a follow-up, because it moves a result.

**Total reflux** follows from the service: `inputAt` (597) writes `TotalReflux` instead of the ratio. The saved reflux ratio stays
in the set points, unused and not shown. **Idle result**: V3's result carries its own request (reflux 0, condenser at the
top tray's temperature). The table's reference must keep the player's `Setpoints`, as it does today; only the notice and
the idle flag come from the result.

## 6. Conditions and notices

**Too little reboiler heat.** V3 refuses before the solve (`V3Admission.sumpBoilingAdmission`): "The reboiler's 1.00 MW cannot boil
the solvent: the feed at 50.0 °C takes ... MW to reach its boiling point of ... °C in the sump". The text reaches SOLVE REFUSED.

**What the plant does then.** Expected: the sump does not boil, no gas is stripped, and the reboiler still heats the
liquid; the hot bottoms warm the rich feed through the exchanger until the column boils. Today: the pass gives the feed
to the bottoms unheated, and nothing warms. *Pick*, amine service only: **a passing cycle takes the reboiler's duty into
the bottoms**, up to the solvent's boiling point in the sump and bounded by the utility's room, as any cycle's duty. The
table stores that boiling enthalpy per mole of feed (from `V3HeatFeasibility.sumpBoiling`, 71).

In numbers (*estimate* from a test's note that 1 MW is a sixth of the heat needed at 50 °C): a 6 MW reboiler is refused below
50 °C of feed, a 7.5 MW one below about 37 °C. At 6 MW and 40 °C the heated bottoms leave at 91 °C, the exchanger brings the
feed to about 80 °C, 2.5 MW then suffice to boil, and the next solve is accepted. It is the liquid's heat balance: no hold,
no order of steps. A refused state is asked again once the feed leaves its bands (`ColumnOperation`, 1392), so each kelvin of
warming asks a solve. The books close as the pass does today, with the duty added in `Step.reboiler`.

**When it trips**: at 50 % off the solved condenser duty, about 0.65 MW or 5.6 K of colder feed (*estimate*). For the one or two
cycles until the new table, rich solvent goes to the lean line. That is the owner's pass rule; I would keep it (Q5).

**Flooding** needs no work: `ColumnCycle` (402, 487) divides the flood fraction by `Rooms.trays`, set by `withTrays`
(`ColumnOperation`, 1736); F1 multiplies its system factor into that argument. **Idle condenser** and **law outside its range**
have their texts (`V3IdleCondenser`, 55; `V3AmineProperties.liquidNotice`, 151) but do not reach a column's conditions.
**The 16 lines**: `refinery.json` has 15 `advisory_evidence` lines. The limit of 16 stands in `V3AcceptanceAudit` (18),
`V3AcceptanceAuditor` (six places), `V3HydraulicPublish` (238), `V3IdleCondenser` (54) and the wire, `V3InspectionCodec` (72). A
**second limit hides warnings in a plant**: `ColumnSolve.Solved.MAX_ADVISORIES` keeps the first 4 lines, which are always
the package's, so no solve warning reaches a column's conditions today. *Pick*: one constant `MAXIMUM_ADVISORIES = 32`
used everywhere, covered by wire `icheme-50`; and "Warning:" lines first into the 4. Nothing saved holds the limit. The
second half also shows crude columns their existing warnings: text only, no result.

**Tags.** Without a sour water `TopSplit` (94, 136) sends the whole acid to the off gas, so a rich solvent's chloride would
leave as hydrogen chloride. In amine service strong acids do not enter it; `TagSplit` keeps them in the bottoms.
Ammonia goes to the off gas as today. `SheetTags` (211) needs the same rule.

## 7. Formats

| Format | Now | Change |
|---|---|---|
| Shape fields | 21 | **22**, not in your reservation: `Service` by name with the components, written only when not `HYDROCARBON`. `ColumnDesignTags`, `ShapeRepair.SavedComponents`; unknown name: hydrocarbon, named as a repair; corpus image |
| State format | 58 | **59**: `FluidFacts.columnState` (777, 796) appends the chemistry part (amine, bound shares, oil, idle flag, boiling enthalpy). A mismatch drops the table and the column solves again |
| Wire | `icheme-49` | **`icheme-50`**: `ColumnWire` writes chemistry (refused at 109) and `TotalReflux` (363), and the service in the choices; the codec's limit of 32 lines |
| Facts schema, sheet file, V3 input schema | 37, 2, 1 | None. Set points keep their fields; the door's JSON gains `service` (absent: hydrocarbon); the input's chemistry is optional and the wire number covers it (*candidate*) |

- `ColumnOperatingPoint` (108, 113, 150): the chemistry is not saved. `of` accepts it and `input(trays, ...)` rebuilds it
  from the service and the feed. `V3EditorDraft` (18, 148) and `ColumnDoor` (238) take the service the same way.
  `ColumnSizing.at` (154) refuses, and its copy of the input would drop the chemistry: it must pass it on.
- **Conflict.** The pressure swing plan (section 12) also names state format 59. `COLLABORATION.md` wants a reservation row
  on `main` before the first code commit; I find none there for 59, `icheme-50` or shape fields 22. Yours to settle.

## 8. Hot files (`git diff --name-only main...<branch>`)

| Branch | Shared with C6 |
|---|---|
| `claude/acid-removal` (holds the readings branch) | `network/AssemblyNetwork.java`, `client/gui/flowsheet/ResultsPage.java`, `client/gui/common/*`, `en_us.json`: C6b only |
| `claude/frosty-villani-2d3466`, `psa-a1-laws`, `psa-a2-records` | None today (new `science/adsorption/` files). Later packages: state format, `NetworkProtocol`, `en_us.json` |
| C5 and A1 (`column-service-property`) | `column/v3/**`. C6a needs one public method there and the constant of section 6 |
| None | The hot files C6a takes (`ColumnOperation`, `FluidFacts`): **C6a meets no batch outside this one**. C6b takes the shape readers and `NetworkProtocol` |

## 9. The build

In every step no chemistry, or `HYDROCARBON`, takes the present lines: `ColumnSolveTest`, `ColumnRunTest`, `ColumnTagsTest`,
`ColumnWaterTest` and the picked column gates pass with no reference moved. In C6a the service is the design input's
`V3Chemistry` (null: hydrocarbon); b1 gives it the saved fact.

**C6a, the engine**

| Step | Files and change | Proof |
|---|---|---|
| a1 | `SolventService` (axis, conversion, oil); `SplitTable` chemistry part, held flags; `V3AmineProperties` public split | New `SolventServiceTest`, `SplitTableChemistryTest`: amine, CO2, H2S and mass close to 1e-12; `split` is proportional |
| a2 | `ColumnSolve`: service on `Job`, anion on `Taken`, feed temperature, `TotalReflux`, prices, idle flag, overhead with water, no settling note | New `ColumnSolveAmineTest`, pattern `ColumnSolveTest` (32): lean loading equal to `V3AmineRegeneratorTest`'s (0.232, 0.162, 0.102 at 6, 7.5, 9 MW); a cycle at the reference closes to 1e-9; 100, 110 and 115 °C feeds; idle condenser; 1 % oil |
| a3 | `ColumnCycle`: heated pass, idle balance on the bottoms. `ColumnOperation`: ledger booking, strong acid rule, pump density, warnings first | `ColumnCycleTest` cases; `ColumnTagsTest` (431) as pattern: the chloride leaves with the bottoms |
| a4 | `FluidFacts` state 59, `FORMATS.md` | Round trip; pattern `ColumnRunTest` (1309): a reload resumes on the saved table |
| a5 | New `AmineColumnRunTest` on a rig with two products, off gas and bottoms | Below |

`AmineColumnRunTest` (pattern: `ColumnRunTest` 304 and 378; rig from `ColumnTagsTest.rig`, which has several products; real
solves, not the fake). Rich solvent source, feed valve, column with a utility on condenser and reboiler, sinks for lean
solvent and acid gas. The rig's islands do not grow their compound lists, so its lines list the compounds at the start.

1. Built at once with everything on, it comes up by itself. Lean loading within 0.002 of the test-scope column at the same duty.
2. Per amine, gas and water, and energy: taken = given + held + converted, relative 1e-9.
3. Its neighbours rest in at least 160 of 200 cycles, and no solve is asked at a steady feed.
4. **Cold loop**: 6 MW, feed at 40 °C through an exchanger against the bottoms; it boils by itself (the heated pass).
5. The condenser set at 120 °C runs idle, without a trip.

**C6b, the player's side**

| Step | Files and change | Proof |
|---|---|---|
| b1 | `ColumnService`, `ColumnComponents`, `ColumnDesignTags`, `ShapeRepair`, `ColumnOperatingPoint`; shape fields 22, corpus image | `EquipmentShapeCompatTest`: an old image reads hydrocarbon |
| b2 | `ColumnBlueprint`, `ColumnStarts`, `PortConditions` | `ColumnBlueprintTest`: the hydrocarbon blueprint unchanged; an amine one starts from an assembly with two product ports |
| b3 | `ColumnDoor`, `ColumnUnit`, `ColumnBlockSolve` (uses `SolventService`), `SheetTags`, `Report.Warm` (asks the model for its revision), `ColumnSizing` | A sheet's regenerator equals the running one; a second run is warm; sizing solves |
| b4 | `ColumnWire`, `V3InspectionCodec`, `NetworkProtocol`, `V3EditorDraft` | `ColumnWireTest`, `V3EditorDraftTest` |
| b5 | Drawings of section 5, the service choice, `en_us.json` | Software renders; the `gui-creation` skill first |

**What could move an existing result.** a1, a2: only a changed shared line, which the bit-equal tests catch. a3: the heated
pass is behind the service. Warnings: text only. b1: an absent field is hydrocarbon. C6b starts after C6a is reviewed.

## 10. C6a as built (2026-12-25)

- `SolventService` (mapping, refusals), `SolventFeed` (the feed's temperature, its oil, the table's bound shares, the
  prices), `SplitTable.Solvent` (the table's chemistry part). `BoundGas` holds the split rule; where it does not settle, a product's gas keeps the share the feed had bound and an advisory names the product.
- **The boiling enthalpy** is the solved feed's own on the network's basis plus the heat V3's admission asks to boil it
  (`V3SumpBoiling`; review F4), so the solve and the cycle never differ on a feed at rest. A refusal carries it as an *unboiled* table: one product, the bottoms, at rows of 1.
- **An idle column** has no condenser duty to trip on. It passes where feed and reboiler fall short of the boiling enthalpy.
- **A refused state is asked again** once a cycle reaches the boiling point, though the feed stands inside the refusal's bands;
  only where too little heat was the refusal (review F2).
- **A save holds the table of this service** (step a4, state format 59): a reload resumes on it with no solve. A part that does not match drops the table, and the column solves again.
- **Side draws are refused** in amine service, at the design, on the sheet and at the solve, with a reason the player reads.
- **The chloride** has a band of its own, 0.005 mol per mol of amine (0.0025 in lean loading).
- **Set points are per mole of the network's feed**, its gas bound (1,313 mol/s for 1,379 apparent). Start converts the
  design's (`Setpoints.of(point, service)`, `SolventService.networkMoles`).
- **The cold loop** (30 kg/s, 6 MW, 40 °C, a 600 m² exchanger; ticks of play, 20 a second):

| Tick | Feed | What happens |
|---|---|---|
| 105 | 40.0 °C (design) | Refused: 6.33 MW needed. From tick 340 the solvent passes, heated to 90 °C |
| 1,368 | 45.0 °C | First accepted solve: bottoms 98.8 °C, no condenser duty |
| 1,968 on | 58 °C and up | One solve every 600 ticks; no pass |
| 7,040 on | 109.5 to 110.5 °C | Settled: lean loading 0.207, bottoms 123.6 °C, condenser 1.37 MW, no further solve |

- **The trip reads the reboiler's duty** (Q5, decided: B). In amine service a cycle passes where the condenser's departure is
  more than half of the reboiler's duty (the condenser's own, if larger); every other column trips as before. Near idle the
  solved condenser duty is a small remainder (9 kW at 58 °C), and half of that tripped on every step of the warming feed.
- **How fast a loop comes up** (30 kg/s of rich solvent held at the start temperature, a 600 m² exchanger, one run each;
  seconds of play after the start; no absorber or lean cooler, whose holdup would add to these). In brackets: on the
  condenser's own duty, before the decision:

| Start | Duty | First accepted solve | Lean loading within 0.02 of its end | Feed within 1 K of its end | End loading | Solves |
|---|---|---|---|---|---|---|
| 30 °C | 6 MW | 106 s | 325 s (445) | 390 s (510) | 0.208 | 15 (19) |
| 40 °C | 6 MW | 66 s | 285 s (405) | 350 s (465) | 0.207 | 14 (18) |
| 40 °C | 7.5 MW | 3 s | 225 s (315) | 275 s (375) | 0.140 | 11 (15) |
| 40 °C | 9 MW | 3 s | 165 s (165) | 245 s (315) | 0.101 | 10 (12) |

- **What sets that time.** The duty and the column's own accounts: they hold 1,098 kg of feed and 1,775 kg of bottoms, 37 s
  and about 60 s of flow, so heat takes some 100 s to go round once through the exchanger. The exchanger's area hardly
  matters: at 40 °C and 6 MW, before the decision, 420 s with 300 m² and 405 s with 600 or 1,200 m².
- **At rest** the feed's and the gas's lines rest over 178 and 195 of 200 cycles, the lean line over 104, short of the 160
  asked. Its free carbon dioxide is 2e-5 of the stream, above the engine's trace floor of 1e-6
  (`PassiveStepSolver.TRACE_SHARE`), and drifts by its thousandth in about 25 cycles; 13 cycles then pass until it rests.
- **Ethanol (not changed).** An air condenser over `ColumnWaterTest`'s rectifier is sized without the overhead's water:
  56.5 m² of tube against 70.3, a duty of 1.39 MW against 1.73. The reflux pump's density is 743 kg/m³ against 759.

- **Loss and corrosion (L1).** Where the source note and D9 differ, the note is built: the salts of carbon dioxide service count as
  `1 + 0.95 S`, those of the sulfide film as `1 + 1.4 (S - 1.4)` above 1.4 wt%. Additions of this package, open to change:
  - the amine holds acid mole for mole; the amine's law acts by the held share of the acid and the water's own mechanisms (sour
    water, wet carbon dioxide, acid chloride) by the rest, so nothing steps between water and solvent (review F7; before, a threshold
    at 1 wt% of amine);
  - the sulfide film comes on from 2.5 % to 5 % of hydrogen sulfide in the carbon dioxide and goes over 0.05 of loading past its limit
    (review F8; before, two steps, the larger from 0.04 to 0.69 mm/y at 110 °C);
  - the flat rates (MDEA 0.14, the film 0.04) rise linearly from no gas, to a loading of 0.05 and of 0.01;
  - a kettle's hot hold-up is its pool to the top of the bundle, less the tubes.
  - The bottom's hold-up is the law's choice: an amine's loss acts in the sump and the reboiler's kettles, every other record in
    the sump alone.
  - Not covered: a line has no wall in the mod, so a rich line does not thin; no velocity factor; a regenerator at total reflux has no
    sour water product, so its wet overhead's wall is not read; a sheet does not run the loss.

### C6b as built (2026-12-26)

- **The service** is `ColumnService` (`HYDROCARBON`, `AMINE`), the last component of `ColumnComponents` and its `Choices`, saved by name
  as `Service` only when not hydrocarbon (shape fields 22). An unknown name reads as hydrocarbon with a named repair. It states the
  property model; `refluxesAll()` states that the condensate all goes back, and `chemistry()` reads which amine from the feed.
- **The blueprint** of a service that refluxes all has the receiver (any drum), the reflux pump and the reflux valve on one line to the
  reflux nozzle. There is no boot drain, tee, distillate valve, water valve or water pump. The hydrocarbon blueprint is unchanged.
- **Start** skips the absent slots by itself: a feed, an off gas and a bottoms.
- **The sheet's column** (`SolventColumn`) uses the running column's own `SolventFeed`, `SplitTable` and prices, so the two agree at one feed.
  It has two products. A feed with an amine in hydrocarbon service gets a warning.
- **What stays dissolved** (a strong acid's salt, degraded amine) leaves in the bottoms' water by one rule for both,
  `SolventService.salts`.
- **Stored runs** (`SimulatorResults` format 5): a stored run holds each column's request, which now carries the chemistry. Results of
  format 4 are dropped, and the sheet is run again. The three bundled cases (`test_world/u300`, `u400`, `u500`) were written again
  from their own runs. Read back with the old writer, they are the old bytes. The four held captures only change their format number.
- **Sizing** passes the chemistry on. A 3.0 m tower comes out for 30 kg/s at 7.5 MW: the sump's hold-up sets it, not the flooding.
- **The wire** (`icheme-51`): the request's chemistry and `TotalReflux` by name (`TOTAL_REFLUX`, value 0), the choices' service, and the
  service on the operation view.
- **The screens.** The column door has a Service group. In amine service it has no reflux ratio, and Draw and Steam are off with the
  reason on their hover; rows left from before give a warning on the status line. The tile, the assembly drawing and its parts list,
  the operation entries and the control outputs leave out what the column does not have.
- **Choices this package forced.** `ColumnDesign.of` asks an amine column for reboiler duty (without it nothing boils the gas out).
  The solve refuses a column with neither condenser nor reboiler before that. Package A2 lifts both for the absorber.
- **Under vacuum** a column in this service takes a vacuum pump. A steam ejector is refused, with its reason: its condensed steam has no
  outlet there (S33). A column template names the service when it is not hydrocarbon.
- **Left as it is.** A sheet's own feed takes the compounds as typed: carbon dioxide typed beside an amine is not bound until
  the column solves it. The default column on a sheet is the crude template, so its draws and steam are removed by hand.
  No bundled column template or example sheet is an amine column.

## 11. Open options, not built

- **The trip on the larger of the condenser's and the reboiler's duty for every service.** A hydrocarbon column whose condenser
  takes much less than its reboiler trips on small feed moves today. It would move results of crude columns.

## 12. Questions for you

| # | Question | Options | My pick |
|---|---|---|---|
| Q1 | How a column gets its chemistry | A: a service the player sets. B: from the feed | A |
| Q2 | Heat while passing | A: the reboiler heats the passing solvent up to boiling. B: as today; a loop colder than the refusal's limit never starts. C: A for every service, which moves crude results | A. It changes the owner's pass rule for one service, so the owner may want to see it |
| Q3 | Idle condenser's remainder (about 15 kW) | A: on the bottoms' energy. B: on the condenser, with a tolerance on the trip | A |
| Q4 | Where the service is saved | A: `ColumnComponents`, shape fields 22. B: the operating point, also a shape field, but the blueprint does not read it | A; please reserve 22 |
| Q5 | Rich solvent in the lean line for one or two cycles after a trip | A: keep the owner's pass rule. B: measure the departure against the reboiler duty in this service, so it trips at about 32 K instead of 5.6 K | A; look again after the cold loop test |
| Q6 | Warnings | A: limit 32, warnings first into a column's conditions. B: limit only | A |
| Q7 | Chloride as strong anion | A: in C6a, one number on the job. B: with L1 | A: the tag must be kept out of the off gas in C6a anyway |
| Q8 | Oil round the trays | A: in C6a, in the table's rows. B: with F1 | A: D10 gives it to C6, and F1 needs the number |
| Q9 | Who changes the V3 files | A: the C5 thread adds the public split and the constant. B: C6a, after C5 is merged | A |
| Q10 | State format 59 | A: this batch keeps 59, pressure swing takes 60. B: the reverse | A; a row on `main` either way |
