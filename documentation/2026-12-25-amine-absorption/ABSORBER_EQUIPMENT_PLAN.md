# A2: an absorber in a plant. Survey and build plan

2026-12-26, on `2944f8e62`. No plant code yet; the column model's entry of section 5 (`V3AbsorberRun`) and the pressure limit of Q1 (form A)
are built, each in a commit of its own (`7cbb5b747`, `86e704d9f`). Paths are under `src/main/java/com/wormzjl/icheme/`.
A statement about the code is **read** unless marked. *Measured*: a run of this survey. *Candidate*: reasoned, not checked.
*Pick*: my proposal. It builds on `COLUMN_PLANT_SERVICE_PLAN.md` (C6); a step here starts when C6b is merged.
The seven questions are decided (section 11).

## 0. What decides the package

1. **The frame holds: no new block, model or texture.** The column's shell already has the four nozzles (section 2). What is
   missing is a fact that says "no condenser". Form B (a new equipment kind) is not needed.
2. **An absorber has two process inlets that come as they please.** The split table pools all inlets and cuts them together.
   One rule for the part of each stream that finds its partner covers normal running, every pass and the start (section 4).
3. **A `Rooms.trays` derated by the system factor would count foam twice.** Once the request carries its foaming record, the solved
   flood fraction already holds the factor. This contradicts frame (e); section 6 gives the form.
4. **The lagged numbers need no storage of their own.** They follow from the last accepted profile, which the unit already holds
   as its warm seed, in memory (section 5).
5. **The solvent's set point is a fact, so it belongs to the facts schema**, not to one of the three reserved numbers. It fits the
   baseline as an optional field, without a new number (section 8, Q3).
6. **Two of the three units stand above the amine model's 75 bar limit.** The limit is one I set at the pressure of my
   proofs, not one of the physics. Without it all three solve at their own pressure (section 9, Q1).

## 1. Today's path, where it differs from C6's survey

| Step | Code | What an absorber meets |
|---|---|---|
| Design | `ColumnDesign.of` (80) | Refuses: "the design has no reboiler duty", then "without reboiler duty the column needs stripping steam" |
| Components | `ColumnComponents.Condenser` (104) | Three kinds, no "none"; the kettle is optional already (`kettleRequired`, 291) |
| Blueprint | `ColumnBlueprint.of` (83) | Always adds condenser, receiver, reflux pump, tee and their valves (91 to 98); without a kettle the bottoms leave the shell's own nozzle (149 to 158) |
| Operating point | `ColumnOperatingPoint` | One feed; condenser temperature above 0; `of` (107) refuses `beyondThePlantForm()`; flood tray from 2 (41) |
| Start | `ColumnStarts.port` (39), `startColumn` (1813) | Maps valve slots to ports; no slot for a solvent |
| Ports | `science/plant/column/Port` | FEED, STEAM and MOTIVE are inlets; no second process inlet |
| Request | `ColumnOperation.cycle` (1743) | Without a table the inlets demand nothing until a START solve of the design's own feed succeeds |
| Solve | `ColumnSolve.inputAt` (632), `solve` (555) | Builds a condenser and a reboiler; the closure gives the condenser the remainder |
| Table | `SplitTable.of` (496), `port` (573) | `overhead_vapor` to OFF_GAS and `bottoms_liquid` to BOTTOMS fit; ratios are per mole of the primary feed alone (547) |
| Cycle | `ColumnCycle.step` (341) | One `alpha` cuts every inlet; steam follows the feed taken; the condenser closes the balance and trips |
| Sheet | `ColumnUnit.ports` (90), `ColumnDoor.from` (225) | Fixed DISTILLATE and WATER ports; `from` refuses an absorber |
| Sizing | `ColumnSizing.at` (153) | Refuses, and its copy of the input drops chemistry and foaming |

The carry-over draw needs no port: V3 already joins it to the treated gas (`V3ColumnStreamProperties`, 141 to 159:
`overhead_vapor`, phase MIXED), and the result has two streams.

## 2. Frame (a): the column kind without its exchangers

| Stream | Nozzle that exists on every shell (`ColumnStructure.place`) | Size at 1.0 and 1.5 m |
|---|---|---|
| Lean solvent, on the top tray | REFLUX, over tray 1 (286) | 0.125, 0.19 m |
| Gas, under the last tray | FEED at the sump stage, `feed = trays + 1` (287) | 0.20, 0.30 m |
| Treated gas | VAPOUR_OUTLET on the top head | 0.4 of the diameter |
| Rich solvent | BOTTOMS through the skirt (303) | as today |

The residue unit's gas is 0.18 m³/s at 145 bar: 2.6 m/s in the 0.30 m nozzle. Its solvent, 17.8 kg/s, is 0.6 m/s in the 0.19 m
one. Both are ordinary. The shell, its mesh and its collision stay as they are.

*Pick*: a fourth constant **`Condenser.NONE`**, saved by name. A column with it is an absorber. It is refused with a kettle, draws,
stripping steam, pumparounds or a vacuum, which is what V3's absorber refuses (`V3ColumnInput`, 190).

- Slots: COLUMN, FEED_VALVE (the gas), a new **`solvent_valve`** on the REFLUX nozzle, OFFGAS_VALVE on the shell's own vapour
  outlet, BOTTOMS_VALVE. Links: outside to solvent valve to column; column top to off-gas valve to outside.
- **Ruled out**: reading "absorber" from missing members. A crude column half built would then be an absorber; the assembly
  check must be able to say which member is missing.
- **Form B**, a new kind: shape kind, mesh and texture, constructor page, blueprint, save fields, renders, drawings, a
  tutorial entry. It buys only a different look.

## 3. Frame (b): the service

`NONE` gives the role; `ColumnService` (C6b, b1) gives the property model: `AMINE_SOLVENT` or `HYDROCARBON`.

**An absorber in hydrocarbon service** (a lean oil absorber) is nearly free in the cycle, the table, the assembly and the sheet: they
do not ask which model it was. Its own cost: the solve's pressure limit is the cubic package's 20 bar; its trays are
equilibrium trays, since the rate law knows only acid gas in amine; a feed with water needs `ColumnWater`'s rules, which no
test has run on an absorber (*candidate*: refused by V3 as free water on a tray). *Pick*: allow it for feeds that put no water
on the axis, refuse the others with a reason, one test. No further work.

## 4. Frame (d): one cycle rule for two inlets

**Physics.** The gas leaves at the top whatever happens, the solvent at the bottom. Mass passes between them only where both are
there. Short of solvent, part of the gas finds none; short of gas, the solvent runs down as it came.

The table holds, per compound, the recovery `r` to the treated gas over both inlets, and the reference ratio of solvent to gas.
A cycle takes `g` (gas) and `s` (solvent), moles per compound, and reads `x`, its ratio over the reference one:

    phi = min(1, x / 0.95)          the share of the gas that meets solvent
    psi = min(1, 1 / (0.95 x))      the share of the solvent that meets gas
    treated gas = r (phi g + psi s) + (1 - phi) g
    rich solvent = g + s - treated gas

| Case | phi, psi | What the cycle does | Notice |
|---|---|---|---|
| Both, within 5 % of the solved ratio | 1, 1 | The table, as today | none |
| Half the solvent | 0.53, 1 | 47 % of the gas goes by untreated until the next solve, which the ratio's band asks at once | none; the next table says it |
| Gas, no solvent | 0, - | All gas to the treated gas at its own moles and energy | PASSING, "no solvent: the gas passes untreated" |
| Solvent, no gas | -, 0 | All solvent to the bottoms | PASSING, "no gas: the solvent passes" |
| No table yet, or none in force | 0, 0 | Both pass | PASSING, "waiting for the first solve" |
| A solve refused | the table in force | As it stands; without one, both pass | SOLVE REFUSED with V3's text |
| Leaking wall, freezing compound | none | The inlets close, as every column's do today | LEAKING, FROZEN |

- **It is continuous**: at `x` = 0.95 nothing jumps. The 5 % margin is needed: without it 1 % less solvent would let 1 % of a gas
  with 2 % of hydrogen sulfide by, 200 ppm, where the real column moves by a few ppm.
- **Conservation is exact by construction**: the bottoms are the remainder, per compound and in energy. The treated gas is priced by the
  table's enthalpies (the untreated part at the gas's own energy); the bottoms take the rest. No condenser and no closure, so
  no trip. V3's closed balance makes that rest the solved bottoms' energy at the reference.
- **Coming up by itself.** The pass table exists from the start (`SplitTable.untreated`, a table of zero recoveries like C6a's
  `unboiled`), so both inlets draw at once and the loop's solvent circulates. The first cycle that has both streams asks the START
  solve, of what it took, not of the design's feed. Nothing depends on the order in which the streams arrive.
- **Shares.** Each inlet has its own: the gas is cut by the off gas's room and by flood, the solvent by the bottoms' room. A blocked
  bottoms line then stops the solvent and the gas goes by; today's single `alpha` would stop the gas, and with it the reactor's loop.
- **Bands** (`DriftBands`), beside those of today: acid gas per amine over both inlets 0.02 (5 % of a rich loading of 0.40; the
  present 0.005 of a mole fraction would let 0.58 % of hydrogen sulfide grow by 70 % unseen); the solvent's own acid gas per amine
  by 10 % or 0.002; each inlet's enthalpy by 1 K of that inlet; the ratio by 5 %; throughput as today.
- **Set points** (replaced by section 12: no gas set, the solvent's flow in kg/s). `feedRate` is the gas; `solventPerFeed` is new, the solvent per mole of the set gas. The solvent inlet asks
  for `solventPerFeed × feedRate` whether the gas comes or not, so the loop fills. The condenser temperature is 0 (none), the reboiler 0.

## 5. Frame (c): the lagged numbers

Per tray the two efficiencies and the condensing oil, and one carried flow: 3 n + 1 numbers, 61 on 20 trays. All of them follow from
the last accepted profile (`V3AbsorberEfficiencies.of`, `V3FoamingProfile.of`).

- **Where they live**: with the profile. `ColumnOperation.Run` holds the warm seed already; step 2's entry returns both as one
  object (`V3AbsorberRun.Lagged`) that replaces the bare seed there. A column holds the profile it already keeps, those 3 n + 1 numbers and,
  in the profile's request, the 3 n + 1 it was solved with: 442 + 46 + 46 numbers on 15 trays with 12 components.
- **Saved: no.** A reload resumes on the saved table (C6a, a4) and asks no solve. The next one has no profile and runs
  the first solve's passes, 2 or 3 solves in place of 1, once per column and reload. *Pick*; the other form is 500 bytes per
  column under state 59 that save one or two solves.
- **An unsettled profile asks again.** One pass after a step in the feed stands on the efficiencies of the state before. No band is
  crossed afterwards, so nothing would ask for the pass that corrects it. The entry returns `settled`; while it is false
  the unit asks the next solve (`Trigger.PROFILE`), at most five in a row, the first solve's own number.

## 6. Frame (e), F1b: foaming in a plant

| Item | Form |
|---|---|
| The solvent's record | `SolventFeed` makes `V3Foaming` from the solvent stream: oil that is liquid at the nozzle, by `FoamingLaw.oilWeight`; heat stable salts and degraded amine from their tags; solids from the account's inventory, mg/kg; clean factor 0.90 (absorber), 0.95 (regenerator); a mist pad |
| Where it derates | **In the solve, not in `Rooms.trays`.** The solved flood fraction already holds the factor (measured by `V3FoamingTest`: 0.659 to 0.732 at 0.90). `Rooms.trays` stays the fouling's capacity alone |
| Between solves | A band `Trigger.FOAMING`: a solve when the solvent's own factor moves by 0.02 from the one the table was solved with |
| HIGH LOAD, FLOODING | As today on the table's flood: a notice from 85 %, the gas cut above 100 %. The solvent is never cut by flood |
| FOAMING | New `Condition`, rank NOTICE, from a factor 0.04 under the clean one: "the solvent foams: trays keep 59 % of their capacity; most of it from oil". The cause is the largest of the four terms: `FoamingLaw.cause(...)`, a small addition |
| Carried solvent | In the treated gas product already. Its bound acid gas counts as molecular there: at 0.2 g/s and a loading of 0.005 that is 10⁻⁵ mol/s |
| A rebuilt request | `SolventFeed.request` (112) and `ColumnSizing.at` (153) pass chemistry, foaming and further feeds on by `V3ColumnInput.copy()`, not by the long constructor |
| Sizing | Designs on `FoamingLaw.ABSORBER_DESIGN` 0.80, `REGENERATOR_DESIGN` 0.85, `SOUR_WATER_STRIPPER_DESIGN` 0.60 as the clean factor, then the 80 % limit |
| The tray a player reads | An absorber's tray 1 is its top tray. `maximumFloodTray()` is V3's node: `node` for `NONE`, `node + 1` else. One reader, `V3ColumnInput.trayNumber`, at the present `+ 1` sites: `ColumnCycle` 508, `ColumnOperation` 709, `ColumnGlass` 336, `ColumnOperatingPoint` 51 (whose check then allows 1) |

## 7. Frame (f): the sheet

`ColumnUnit.ports` for `NONE`: FEED (gas), `solvent`, OVERHEAD, BOTTOMS. The door shows the solvent as an inlet and hides the
condenser, reflux, reboiler, draws, steam and pumparounds. `ColumnBlockSolve` calls the same entry as the plant; inside a recycle it
passes the last pass's `Lagged`, held by `Report.Warm`. **The sheet's absorber equals the running one within the pass loop's own
tolerance (5 % of the treated gas's acid gas), not bit for bit**: both stop at the first settled pass. Amounts and energy close alike.

## 8. Frame (g): formats

| Format | Field | Reads without it |
|---|---|---|
| Shape fields 22 | `Condenser` name `NONE` (`ColumnComponents.named`); operating point: `SolventFlows` on its component list, `SolventTemperature`, written only for `NONE`; corpus image | no older design has it |
| State format 59 | Table: `untreated` flag, the reference ratio, the solvent's reference composition, enthalpy and temperature, the system factor it was solved with. Station port `SOLVENT` by name | the table drops, the column passes and solves again |
| Wire icheme-51 | The door's and constructor's `NONE`; the solvent inlet and set point in the views; `ColumnWire`'s further feed, absorber specification and foaming | none, by the rule |
| **Facts schema 37** | `solventPerFeed` at the end of a unit's set points, after the record's `optional` mark, written only when above 0. Precedents in the baseline: `FluidFacts` 181, 312, 390 | 0, a column without a solvent |

The amine-kernel thread writes step a4's chemistry part under state format 59. These fields are appended after its fields and change none
of them; the order is fixed on its a4 commit, once C6b is merged.

`Port.SOLVENT` is appended; `inlet()` true, `gas()` false. A station's account and its port are facts, saved by name.

## 9. The test world's three absorbers (for T1)

The loop gas is each sheet's purifier feed at its fresh design point (*measured*: `HydroUnitSheets` run at the built sizes).

| Unit | Pressure, temperature | Flow | H2S | Ammonia | C1 to C5+ |
|---|---|---|---|---|---|
| U-300 diesel | 47.0 bar, 45 °C | 265.0 mol/s, 0.60 kg/s | 1.528 mol/s, 0.58 % | 0.0097 mol/s, 37 ppm | 0.05 % |
| U-400 residue | 145.0 bar, 45 °C | 990.7 mol/s, 2.96 kg/s | 20.17 mol/s, 2.04 % | 0.828 mol/s, 836 ppm | 0.89 % |
| U-500 cracker, treating loop | 131.0 bar, 45 °C | 1022.2 mol/s, 2.43 kg/s | 8.47 mol/s, 0.83 % | 0.214 mol/s, 210 ppm | 0.21 % |

Solved with A1's first solve on that whole gas, ammonia included, MDEA at 45 wt%, lean loading 0.005, solvent 5 K above the gas, clean
factor 0.90. U-400 and U-500 are solved on a scratch copy of the model without the 75 bar limit (*measured*).

| Unit | Trays, diameter | Solvent | Rich loading | Treated gas H2S | Flood, clean 0.90 | Flood, design 0.80 and 1.2 × flow |
|---|---|---|---|---|---|---|
| U-300 | 15, 1.0 m | 1.35 kg/s | 0.305 | 3.7 ppm | 17 % | 23 % |
| U-400 | 15, 1.5 m | 17.8 kg/s | 0.305 | 0.9 ppm | 38 % | 51 % |
| U-500 | 15, 1.0 m | 7.48 kg/s | 0.305 | 1.1 ppm | 52 % | 70 % |

- **At the unit's pressure today**: U-300 solves; U-400 and U-500 are refused, "exceeds this dry package's maximum of 7500000 Pa".
- The purifier leaves 6, 21 and 8 ppm today, so all three are at least as clean. On a lean loading of 0.010 they leave 11, 3 and 4 ppm.
- **U-300 is limited at its bottom**: at a rich loading of 0.40 it leaves 470 ppm on 15 trays, since 0.27 bar of hydrogen sulfide does not load MDEA
  further. 0.30 is its design; 0.40 is fine for the other two. DEA at 30 wt% also serves (11, 3 and 4 ppm at a pick-up of 0.35).
- **What changes for T1**: the purifier stays, downstream of the absorber (owner, 2026-12-25: "use amine absorber + purifier in sequence"),
  and the light gas and the water still leave there. Its hydrogen sulfide load falls from 1.528, 20.17 and 8.47 mol/s to the treated gas's
  1 to 4 ppm, and that hydrogen sulfide goes with the rich solvent to the regeneration unit instead.

**The highest pressure.** A1's absorbers solve to 75 bar, by the model's limit and not by the solver (*measured*): the three gases on
MDEA, DEA and MEA, 6, 10 and 20 trays, a pick-up of 0.25, 0.40 and 0.55, two diameters each, clean and dirty solvent, solve 324 of 324 at
each of 47, 75, 100, 131, 145, 160 and 199 bar, every one settled (a top at 200 bar has its sump over the limit). The flash alone, on 9,720 mixtures per pressure of 0.1 to 85 % water: no
failure at 70 and 100 bar, 1 at 131, 3 at 145 and at 200, 9 at 300, each a gas with 0.1 to 1 % water ("did not converge");
where it splits, both phases stand at one fugacity to 1e-12. Corrected since (README, 2026-12-26): no failure from 1.2 to 200 bar, 1 at 300.

## 10. The build

Each step leaves crude columns bit-identical: every branch below is behind `Condenser.NONE` or a non-null record. Regenerators move with A2 (section 13,
"What moved for a regenerator"): their solvent's foam is in the solve and in the sizing.

| Step | Files and change | Proof |
|---|---|---|
| A2.1 | `ColumnComponents.Condenser.NONE`, its refusals; `ColumnDesign.of`; `ColumnOperatingPoint` solvent and absorber `input`; `ShapeRepair`, `ColumnDesignTags`; the switches on the condenser kind: `ColumnBlueprint.waterCooled`, `ColumnSolve` 763, `ColumnBlockSolve.water`, `BlockSizing` 129 to 148 | `EquipmentShapeCompatTest` with an image; a `ColumnDesignTest` case: round trip, and NONE with a kettle refused |
| A2.2 | `ColumnBlueprint` (slots of section 2), `ColumnStarts.port`, `PortConditions` (the solvent port at the top pressure, the gas port at the bottom's), `Port.SOLVENT` | `ColumnBlueprintTest`: the old blueprints equal; an absorber's five slots and four links |
| A2.3 | `SolventService`, `SolventFeed` on the solvent inlet; `ColumnSolve`: an absorber branch beside the amine one, on step 2's entry; `SplitTable.untreated` and the reference ratio | New `ColumnSolveAbsorberTest`: the U-300 case to 3.7 ppm; per amine, gas and energy closed to 1e-9 at the reference |
| A2.4 | `ColumnCycle.contact`, section 4's rule, a method of its own beside `step`; `Setpoints.solventPerFeed`; `DriftBands` | `ColumnCycleTest`: the seven rows of section 4, continuity at 0.95, closure to 1e-12 at random ratios |
| A2.5 | `ColumnOperation`: the pass table at start, two inlets in `cycle`, `levels` and `compounds`, `Lagged` in `Run`, bound gas booked over both inlets (`rebound`); `FluidFacts` | New `AbsorberRunTest`, pattern `AmineColumnRunTest`: below |
| F1b | Section 6; `FoamingLaw.cause` | `ColumnSolveAbsorberTest`: a dirty solvent floods and names oil; `ColumnCycleTest`: a table of factor 0.59 cuts once, not twice |
| A2.6 | `ColumnDoor`, `ColumnUnit`, `ColumnBlockSolve`, `ColumnSizing`, `Proposal`, `Report.Warm` | A sheet's absorber against the running one within 5 %; sizing picks 1.5 m for U-400's flow, 1.0 m for the others |
| A2.7 | `ColumnWire`, `V3InspectionCodec`, `NetworkProtocol`, `V3EditorDraft`; `AssemblyDiagram`, `ColumnBlock`, `ColumnGlass`, `OperationColumn`, `ConstructorColumn`; `en_us.json` | `ColumnWireTest`; software renders, with the `gui-creation` skill |

`AbsorberRunTest`, everything on from the first tick:

1. Gas and solvent together: it comes up, treated gas within 5 % of the first solve.
2. Gas alone, then solvent: untreated with the notice, then treated. Solvent alone, then gas: the same end state.
3. Solvent stopped while running: the treated gas's hydrogen sulfide rises to the feed's; nothing holds; it recovers.
4. Moles of every element and energy: taken = given + held + converted, 1e-9.
5. At a steady feed no solve is asked and the neighbours rest.
6. A reload in between: the same table, no solve.
7. Lean oil in place of the solvent, without water on the axis (Q6): rows 1 and 4.

**What could move an existing result.** `Setpoints` gains a field: `equals` and `intensivelyDiffers` must treat 0 as before. The
`trayNumber` reader must give `node + 1` for every column with a condenser. `ColumnSizing.at` by `copy()` must build the same request
for crude columns: the input's digest is compared in a test.

**Pitfalls.**
- `designFeedMolarMass` meters an empty inlet: the solvent port needs its own, from the design's solvent.
- The gas's own water (0.25 %) is on the axis; the treated gas leaves saturated at 50 °C, so the loop loses or gains water with the
  lean temperature. T1 needs a make-up water line.
- At 45 °C the model's dew point stands at 0.26 % water at 47 bar and at 0.12 % at 131 and 145 bar (*measured*): the gas of U-400 and U-500 at
  0.25 % carries about half of its water as drops into the absorber. The solve takes it as a two-phase feed.
- `SplitTable.of`'s fallback row (nearest boiling point) must not send an unsolved gas to the bottoms: a compound of the gas inlet that
  the solve did not hold goes to the treated gas.
- V3 refuses an absorber without gas or solvent by type (`V3Admission.absorberFeeds`): the unit must not ask then.

## 11. Decisions

Answered by the batch's main thread on 2026-12-26; Q1 is recorded there as simplification S31, open to the owner's veto.

| # | Question | Decided |
|---|---|---|
| Q1 | The amine model's pressure limit, 75 bar | Raised to 200 bar (`86e704d9f`); above it the solve stays refused with a reason. No pressure term on the dissolved gas. At 45 °C and 35 cm³/mol the gas's pressure over the solvent reads low by 6 % at 50 bar, 17 % at 145 bar and 23 % at 200 bar |
| Q2 | Where "no condenser" is a fact | `Condenser.NONE`: a half-built crude column must not read as an absorber |
| Q3 | `solventPerFeed` in the facts | An optional field in facts schema 37, after the record's optional mark, written only when above 0. The facts row of `FORMATS.md` names it in the same commit. The fact stays the ratio; the screens show and take the solvent's flow in kg/s |
| Q4 | The lagged numbers over a reload | Not saved |
| Q5 | Foam between two solves | A band that asks a solve. `Rooms.trays` stays the fouling's capacity alone; section 6 replaces frame (e) here |
| Q6 | Lean oil absorber | Allowed without water on the axis, with one run case (`AbsorberRunTest` 7). If it needs code of its own beyond the refusals, it is refused with a reason instead |
| Q7 | The margin of section 4 | 5 % |
| Q8 | The gas set | None (section 12, form (b)): the gas inlet takes what its line gives. The player sets the solvent's flow, `solventFlow` in kg/s, an optional field of facts schema 37, written only when above 0. It replaces `solventPerFeed` and Q3's "the fact stays the ratio" |

## 12. The absorber's gas set (before A2.4)

Proposed on 2026-12-26 by the column thread; the main thread took form (b) the same day (Q8). *Read* on `e1754b11e`; nothing was run.

**Form (b).** The gas inlet has no set and takes what its line gives, as the trickle-bed reactor's feed does. The solvent's flow is a set of its
own, in kg/s. The trays' flood, the off gas's room and the lines limit the gas, and nothing the player has to know.

### The physics

An absorber does not set its gas flow. The compressor does, and the difference in pressure over the trays and the lines follows. The operator sets the
solvent. Too much gas floods the trays; too little is no fault. A cap on the gas is a valve that no real absorber carries.

### What the plan as written asks of a player

| # | Step | Read in |
|---|---|---|
| 1 | Set the gas above what the loop will ever carry. At the loop's own flow, the gas valve is a flow controller in series with the compressor's | `ColumnOperation.levels`, `inletTarget` |
| 2 | Design the column for that larger flow: a set over the design's rate is refused or cut to it. T1's 1.2 is then a second design beside the sheet's, as the strippers' `DESIGN_MARGIN` is today | `Setpoints`, `AssemblyService.decodeSetpoints` |
| 3 | Divide the solvent's ratio by the same 1.2, or the solvent rises with the set | `solventPerFeed × feedRate`, section 4 |
| 4 | Read "limited: feed, 83 %" as normal, for as long as the unit runs well | `ColumnCycle.step`, `FEED_SHORT` |

Without steps 1 and 2 the loop is held at the set. The separator ahead keeps what the absorber does not take; its pressure rises to where the purge opens,
0.2 bar over the make-up's hold in U-300 and U-500 and 0.5 bar in U-400. How much the three units would purge is not measured.

### The forms

| | (a) A gas set that caps | (b) No gas set, the solvent a flow | (c) A cap at the trays' flood |
|---|---|---|---|
| Gas a cycle offers to section 4 | At most set × time | All the account holds | At most the flood flow × time |
| What cuts it | The set, the off gas's room, flood | The off gas's room, flood | The same, flood twice |
| The gas valve | The set, corrected by the account | Open while the cycle empties the account; else what the last cycle took, corrected by the account | As (a), on the flood flow |
| "Feed short" | Always, at 83 % | Never for the gas | Always: the trays carry 5.9, 2.6 and 1.9 times the design's gas in U-300, U-400 and U-500 |
| Before the first table | The set | All passes untreated | No flood known, so a second rule |
| Solvent asked, gas or not | `solventPerFeed × feedRate` | The set flow | Either |
| What a player must know | The four steps above | Nothing | Nothing, but reads a limit that is none |

Two more forms, both ruled out:
- **The solvent follows the gas taken**, as a column's steam does: without gas no solvent runs, so the loop never fills, and the regenerator waits for the
  absorber.
- **(b) with an optional "at most" on the gas**: the same trap for whoever fills it in. A player who wants less gas, on a header for example, puts a
  valve with a flow set in the line; that one is seen where it stands.

### Form (b) in the cycle

- **Section 4's rule keeps its equations.** `x`, `phi` and `psi` read what was taken, never a set. Only where `g` comes from changes:
  `g = min(account, off gas room, flood flow × time)`, `s = min(account, set × time, bottoms room)`.
- **The solvent inlet** asks for its set flow whenever the column runs, with a table or without. Without gas `psi` = 0 and it all goes to the bottoms:
  the loop fills and circulates before the first gas.
- **The gas inlet's valve.** The cycle left the account empty: open (the reactor's `MOST_INTAKE`). It left some, for a full off gas or flooding: what the cycle
  took, by `inletTarget`'s correction, 0 where it took nothing. A blocked off gas so closes the inlet within a few cycles, and the account stays near
  six cycles of flow.
- **Stopped, leaking or frozen**: both inlets close, as today.
- **Throughput.** `designFeedRate` stays the design's gas: the scale of the buffers, the least stream and the throughput band. The flow may stand above it.
  Past 20 % off the last solve the band asks a new one.
- **Notices.** Flooding and high load as section 6 has them, on the gas offered. New for every form: `SOLVENT_SHORT`, a notice with the share, where the
  solvent account holds less than the set.
- **Nothing follows the gas down.** At half the gas the solvent stays, the gas leaves cleaner and the regenerator works as before. That is what the player set.

### Facts, screens, control

| Place | Change against the plan as written |
|---|---|
| Facts schema 37, optional field | `solventFlow`, kg/s, in place of `solventPerFeed`: what the player typed, and no molar mass needed to keep it. This replaces Q3's "the fact stays the ratio" before anything is saved in that form |
| `Setpoints` | `feedRate` of an absorber is the design's rate and nothing reads it as a demand. `solventFlow` is no intensive set: the ratio's band asks the solve |
| Operation tab | No gas entry; the gas row shows its flow and no target. "Solvent", kg/s, is the one entry. The products' rows show no target |
| Control boxes | A column's feed output is not offered on an absorber. A solvent output is not part of A2: a player's loop works a valve in the solvent's line |
| Sheet and constructor | Unchanged: a sheet's column takes its whole gas stream today, so (b) is also the form in which sheet and plant agree. The design is the sheet's at the loop's own flow |
| T1 | The 1.2 of its section 2 goes, and with it the second design. The gas and off gas valves open by themselves |

### Cost in sites (*counted by reading*)

- **Shared by all forms**: the field, its codec, wire, entry and handle.
- **(b) over (a), ten sites**: `ColumnCycle.contact` (the gas offered); in `ColumnOperation` `levels` (the gas rate), `view` (targets of the gas and the products),
  `feedRate` and `feedPlan` (no plan), `attempted` (a frozen column's state) and `running` (the solvent's set passed on); `ControlOutputs` and
  `ControlLaw` (no feed output); `OperationColumn.shown` (no gas entry).
- **(b) saves**: the solvent's design molar mass as a saved scale (it stays the stand-in for an account that has held nothing); T1's design factor; the rule
  that ties the solvent to the gas set.
- **(c)** costs (b)'s sites, the flood flow's own rule before the first table, and a demand that jumps with every new table.
- Every site is behind `Condenser.NONE`: other columns keep their feed set to the bit.

### Proof, added to `AbsorberRunTest` and `ColumnCycleTest`

1. The gas at 0.5, 1.0 and 1.5 times the design's: all of it is taken, no "feed short", the account does not grow.
2. The off gas blocked and freed: the gas inlet closes, the solvent goes on, and both come back without a start.
3. More gas than the trays carry: flooding is named, the gas is cut to the flood flow, the account stays bounded.
4. Solvent alone from the start: its set flow reaches the bottoms within the account's lag.

### What stays open

- **The column's pressure is the design's.** Both gas ports stand at fixed pressures, so a column built for more than its separator gives takes nothing, in every
  form. That is true of every column of the mod. T1 has 0.3 bar to place it in; a notice "the gas line stands under the column's pressure" would help
  a player and is not in A2.
- **Hunting** (*candidate*): an open valve between a separator and a fixed pressure follows the separator's swings. The reactor's feed runs this way in the same three
  loops. Watch the throughput band in the first run: a loop that swings by more than 20 % would ask solve after solve.

## 13. As built (2026-12-26)

Sections 2 to 7 and section 12's form (b) are built. No number beyond state 59, shape fields 22, facts 37 and `icheme-51` was needed.

| Where | What differs from the plan, or was added |
|---|---|
| A2.1 | `refluxesAll()` is gone. `ColumnTrays.overhead()` answers `REFLUX_RATIO`, `RETURNS_ALL` or `NONE` |
| A2.3 | The solve is `AbsorberColumn`, a class of its own. After a fifth call in a row that does not settle, the unit keeps its table and a notice says so |
| A2.3 | The amine is read from the solvent's inlet. `ColumnPoint` says why where the point has no solvent, or a solvent without amine |
| A2.5 | An outlet of a column with a solvent takes the last credit's flow while its level stands within the deadband. Without it the rich line never rested |
| A2.4, A2.5 | The bands and the rule for a short solvent changed after the first runs; the next table |
| A2.5 | A notice names the gas line's pressure and the column's, bar, where the line stands under the column |
| F1b | A foamed solvent whose boiling enthalpy is not known writes 0 for it in the table and reads it back as not known |
| A2.6 | `AbsorberBlockSolve` beside `ColumnBlockSolve`. The rich solvent's loading is a reading of the run. A column is sized on the solvent's design factor, 0.80 for an absorber and 0.85 for a regenerator |
| A2.6 | `column.unserved` shows on the door from the feed's compounds before a run, and a run that fails on such a feed names the service |
| A2.7 | The Equipment page's None makes an absorber; its trays count from the top one on every page, in the notices and on the constructor |
| A2.7 | A template holds a column with a condenser. An absorber is refused with a reason that points to Save design |
| A2.7 | In amine service the Results page names the liquid Solvent and the gas Vapor |

**The solvent's band.** Section 4's rule sent gas by untreated from 5 % short of solvent, and either side of 5 % asked a solve. With the gas at 1 ± 0.2 of the
design a run asked 40 solves in 240 cycles, the most the spacing allows, and the plant read up to 785 ppm where a fresh solve at the peak gives 54. An
amine takes nearly all the acid gas until it is loaded: fresh solves on more and more gas level off at a rich loading of 0.376. So for an amine:

- Gas goes by only past the solvent's limit: 5 % under the loading at which the acid gas over the solvent in the sump reaches its pressure in the feed gas
  (0.386 here, so 0.367). The 5 % is the cycle's own margin (`SplitTable.CONTACT_MARGIN`), put on the limit loading. With the limit itself 1.3 times the
  gas read 122 ppm for a fresh 340, too clean; with the margin it reads 410, on the dirty side. The limit is saved with the table (state 59).
- 5 % short of solvent, or a gas 20 % over the solved rate, asks a solve once it has stood for 6 cycles. The table reads the gas cleaner than it is there.
- 5 % over, or a gas 20 % under, asks once it has stood for 60 cycles, 5 minutes of play. The table reads the gas dirtier than it is there.
- The acid gas in either stream is a load as the flows are, and its band has the same two standings (review, F7).
- The first solve is asked once both streams have been taken for 6 cycles in a row (review, F6). Asked in the first cycle that had both, it was of a
  solvent whose line still filled, and the table read 1476 ppm for 3.6.
- A changed solvent flow is a set point: it runs at once and asks its solve at once.
- The standing is a property of the band (`DriftBands.Crossing`), 0 for every other band, so no other column moves.

| Swing of ± 20 %, 240 cycles | Solves before | Solves now | Treated gas now | At most under a fresh solve |
|---|---|---|---|---|
| 60 s | 40 | 0 | 3.6 ppm | 40 ppm |
| 300 s | 40 | 8 | 3.5 to 42 ppm | 44 ppm |
| 1200 s | not measured | 8 | 2.9 to 47 ppm | 44 ppm |

A lasting rise to 1.15 has its table after 9 cycles, the turn-down back after 63 (the spacing of solves and the solve's own cycle included).

What it costs: in a swing too short to ask, the peak reads 3.6 ppm where a fresh solve gives up to 54. An oil absorber keeps section 4's 5 % margin for the gas
that goes by, and has the same standing.

| Gas on the table solved at 1.0 | 0.8 | 1.0 | 1.1 | 1.2 | 1.3 | 1.5 |
|---|---|---|---|---|---|---|
| Treated gas, ppm | 3.6 | 3.6 | 3.6 | 3.6 | 410 | 1127 |
| A fresh solve, ppm | 2.9 | 3.6 | 6.7 | 54 | 340 | 1019 |

Found on the way in the simulator's column door, for every column: the products' keys showed their internal ids, and the pressure drop's heading passed one
value to a text of two. Both are fixed.

**What moved for a regenerator** (F1b, review N1). Its solvent's foam is in the solve: a clean one keeps 95 % of a non-foaming solvent's capacity. A moved
factor asks a solve (`FOAMING`), and the sizing designs on 0.85.

| Value | Before | Now | Bound |
|---|---|---|---|
| Any regenerator's flood, clean solvent | f | f / 0.95 | 5.3 % up; more only by what the solvent holds that foams |
| The check regenerator's flood (30 kg/s, 16 trays, 1.8 m) | 0.610 | 0.642 (*measured*, `aCleanSolventsFloodStandsOnItsSystemFactor`) | the same |
| T-601's flood at 1.8 m | 0.70 | 0.74 (*computed*) | the same |
| The flood a sizing reads | f × the design margin | f × the margin / 0.85 | 17.6 % up, so at most 8.5 % on a diameter the trays set |
| T-601's diameter by Size all | 3.0 m | 3.0 m (`sizeAllSizesTheRegenerator`) | the sump's hold-up sets it |

**After the review** (`ABSORBER_EQUIPMENT_REVIEW.md`):

- An outlet's buffer is sized on the gas the column takes where that is more than the design's, so only the trays limit the gas.
  At 7 times the design's gas they stand at 96 % of flood; at 9 times the flood cuts it to 1,944 mol/s, 7.3 times the design (*measured*; section 12 reckoned 5.9).
- Liquid hydrocarbon that comes with the gas falls into the sump at the gas's nozzle, leaves with the rich solvent and foams it. Oil that a tray's gas drops
  derates that tray, and the notice names it. Between two solves the gas's oil follows only where the solved gas carried some.
- A limit names the share of its own stream: of the gas that arrived in the cycle, or of the set solvent. A limit that lasts throttles its inlet, so little
  more arrives than is taken and the share rises to 100 %.
- An absorber in hydrocarbon service whose solvent holds an amine names the service, in a plant and on a sheet.
- The gas's inlet has no vessel either (S45 of `AMINE_ABSORPTION_PLAN.md`): it aims at 1 cycle of what the column takes, not 6 (`ColumnOperation.GAS_INLET_CYCLES`).
- The treated gas has no receiver (S37). Its buffer is 4 cycles of its make (`ColumnOperation.GAS_CYCLES`), not the 24 of a drum or a sump, and its
  outlet aims at 2. One function, `bufferSeconds(unit, port)`, gives every product's; the cycle's room, the outlet's rate and plan and the shown fill read it.
  An aim of one cycle does not work: the outlet's line solves up to a cycle after the column, so the account runs dry before the next credit.

| Buffer, cycles (*measured*, treater, the line at five phases) | 95 % of the make given in cycle | Cycles at rest of 200 | A 40 s swing of 20 % cut, of 240 cycles | Outlet shut: the gas inlet at zero in cycle |
|---|---|---|---|---|
| 24, as before (one phase) | 24 % in cycle 3 | > 100 | 0 | 15 |
| 2 | 1 to 2 | 0 | 61 at one phase, else 0 | 3 to 4 |
| 3 | 2 to 3 | 0 at three phases, 175 and 200 at two | 0 | 4 to 5 |
| 4 | 3 to 5 | 188 to 200 | 0 | 4 to 5 |
| 6 | 5 to 10 | 180 to 200 | 0 | 5 to 6 |

  The swings of the table above ask the same solves and show the same hydrogen sulfide as with 24 cycles. After the cycle that takes the first gas, the
  line gives half of the make within 100 ticks at each of twenty phases, and 95 % within 100 to 400 (*measured*).
- An outlet of any column gives what its line's list carries of its account, at that share of its rate, while the list lacks a compound of it
  (`ColumnOperation.outletPlan`, `waiting`). The rest waits in the account at its own enthalpy. Before, the outlet stood for up to a cycle, first where the first
  solved table put the solvent's vapour in the treated gas. A hydrocarbon column stays to the bit. A regenerator's and a stripper's off gas moves by the
  three ticks after its first gas, in which it gives the water it already lists: its account at tick 12,000 is 5e-6 and 1e-7 larger, the bottoms the same (*measured*).

**One absorber through the three paths** (15 trays, 1 m, 47 bar, 265 mol/s with 0.58 % hydrogen sulfide on 1.35 kg/s of 45 wt% MDEA; *measured*): the
running unit's treated gas holds 3.61 ppm, the sheet's 3.63 ppm. Rich loading 0.305; flood 16.8 % clean and 20.7 % with salts. Sizing picks 1.0 m, and
1.5 m at five times the flow.
