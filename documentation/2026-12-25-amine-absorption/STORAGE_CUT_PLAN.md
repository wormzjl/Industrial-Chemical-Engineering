# The storage tank as a cut unit: facts and a proposal

2026-12-29. For the main thread, which writes the build plan from it. Accepted with rulings on all ten open points and written the same day, not compiled and not run: section 11 says what was written and what differs from the sections before it.

**In short**
- The floating-roof tank can end the network of every line on its nozzles, with its own contents as the only stock. Nothing is in transit beside them.
- The sphere stays a network vessel: full of liquid, one cycle's lag moves its pressure by some 250 kPa.
- Its cycle is not arithmetic alone. It needs a flash (temperature, gas, densities) and the water chemistry, both on a worker, as the desalter's table is.
- Three rules of the cut machinery do not fit a tank and need a change: the wait for a held network, the wake of a line whose outlet valve stands wide open, and the four nozzles a unit may have.
- The two water tanks need 3 inlets and 4 outlets at most. Today's tank has two bottom nozzles.

**Marks.** *Read*: in the code. *Computed*: by hand from stated values. *Inferred*: follows from what was read, not seen to happen.
**Where.** Tank, screens and rules: this branch (`c239d6e2f`). Cut machinery, marked †: the plant thread's tree at `83d442c76`. Paths are under `src/main/java/com/wormzjl/icheme/`; a class name alone is unique there.
Sections 6.2 and 9 of `HOLD_CONTAINMENT_PLAN.md` (plant branch) are taken as known. Two of its estimates are corrected here: the cycle is not "arithmetic on the server thread", and the build is larger than 600 to 700 lines.

## 1. Today

**Registration** *(read)*
| | Floating-roof tank | Sphere |
|---|---|---|
| Vessel | `StructureRegistration` 163: `placeVessel`, one network reservoir at the lowest inside cell | the same |
| Open | yes (387) | no |
| Volume, level height | π D²/4 × fill height, fill height = shell − 1 m (`EquipmentShape` 1262, 1300) | π D³/6, D (1301, 1356) |
| Nozzles | `BOTTOM` front, `BOTTOM` back, `OVERFLOW` front (`TankDesign.build`) | vapour at the top, liquid at the front foot (`SphereDesign` 22) |
| Ports | LIQUID, LIQUID, OVERFLOW (`StructureRegistration` 439) | VAPOR, LIQUID |
| Direction | either way: `PortMarkings` 50 marks no arrow | either way |
| Gas blanketing valve, safety valve | refused: open (`Placement`† 338, 363) | accepted |

**What a nozzle draws.** A LIQUID port stands at the surface's pressure plus the weight of all condensed phases over the footprint (`PortStreams.portHead` 57). It draws the heavier liquid, and both where the layers meet the bore (`PhaseDraw.oilShare` 87). The OVERFLOW port gives only what stands between the fill height and the shell's top, the lighter liquid first (`OpenVessel.overflowBand`).

**Surface pressure.** The atmosphere at the fill height, not 101,325 Pa: `PassiveNetwork.wallAmbient` 232; 102,615 Pa for a tank at y −60 (`BareValveStartClosureTest`).

**Gas that arrives** leaves over 1 s at most at 100 m/s through the roof (`OpenVessel.releases`). It is a `VENT` boundary record. `Releases` 302 puts it into the air above the roof with its hazards; `FluidWorldAuthority`† 686 makes the vent's noise.

**Too full.** From the fill height the overflow nozzle gives. Above the shell's top the liquid spills over 1 s: a `SPILL` record, its volatile share to the air, the rest and its tags to the ground (`Releases` 309). The tank never stops its inlet.

**Water chemistry.** At each interval's start `SoluteExchange.exchange` settles the vessel's ions, salts, solids and accounts (49, 69). It runs on network reservoirs only.

**Who reads it**
| Reader | By |
|---|---|
| Tank page, Overview | `ViewBuilder`† 305 → `FluidView.Tank` and state; `VesselOverview` 38, `VesselOverviewData` (nozzle captions 72, 85) |
| Level, pressure, temperature sensors | `BuiltInInputs` 736 (`view.tank().level(view.state(), …)`): the published view |
| Nozzle samples, composition | `TankOutlets.nozzles`, the island's own index |
| Roof, sight glass, ladder, riding the roof | `Displays.publishTank` 427 on `spec().open()` → `TankDisplay` 61 → `FloatingRoofs`, `TankRenderer` |
| DCS | `PlantKinds` 240: `bottom/1`, `bottom/2`, `overflow`, their direction left to the plant |
| Wear | none: an open vessel (`Integrity`† 474) |
| Simulator sizing | `TankSizing`: roof or sphere by the bubble pressure; reads no nozzle |

Every reader but the nozzle samples works on the published view. So a unit that publishes a `Tank` and a `State`, as the desalter does (`ViewBuilder.unitView`† 571), keeps them all *(inferred)*.

## 2. The cut form

**The contents are the account** *(read)*. `LoggedUnitCut.credit`† 455 settles a booking on `u.held(nozzle)` and puts back `u.with(nozzle, held)`. A unit that answers with one holding for every nozzle has its contents debited and credited at the booking itself. `holdings()` is then that one record, so the world's totals count it once.

| Member | A tank's |
|---|---|
| Inlet nozzle | A void at the surface's pressure plus the head, moved each slice by `PortPlan.at` (used by a reactor's inlets today). Its elevation is its nozzle cell's, as now the vessel's: the same height for a bottom nozzle |
| `intake`, the gate | None: the ceiling `ReactorCut.MOST_INTAKE`† (10,000 kg/s), so the valve stands wide open. An open tank cannot refuse its line. Too full, it overflows and then spills, as today |
| `room` upstream | Always 1. Nothing upstream is throttled but by the head |
| Bottom outlet | A generator at the same pressure. `most` = what the nozzle may still take over the slice; `massTarget` = `most`. The valve stays wide open and the line or its pump sets the flow. No unit uses `PortPlan` so today, but `PassiveStepSolver.ports`† 2569 takes it: a target the line cannot reach leaves the valve open |
| What it gives | The composition the LIQUID port draws today (`PhaseDraw.oilShare` on the layers), flashed at the nozzle's pressure |
| Overflow | A generator at the surface's pressure and its own cell's height; `most` = the liquid between fill height and shell top |
| Pump on an outlet | Gets the head: the port's pressure holds it. `portHead` itself counts only for vessels, so the head must be in the plan |
| Dry | `PortAccounts.idle`†: target 0, the valve shut. The pump behind it meets a shut suction, as behind an empty purifier outlet |
| `entry` | Moles, energy, solids, tags, mass over the slice, as the purifier's; only the cycle's view and the allotments read it |
| `empty`, `always` | An empty holding; water |
| `asOf` | Overridden: the nozzle's allotment at the last cycle less its own gifts since. `UnitCut.give`† 208 then needs no change |
| `outflow` | Overridden: the ceiling. `LoggedUnitCut.planned`† 351 is private and must call a method the tank can replace |

**Allotment.** At each cycle the drawable liquid is shared equally between the outlets that have a line. It bounds an outlet only in the last cycles before dry: 38 m³ of water shared by four outlets gives each 470 kg/s *(computed)*. An outlet whose network is held keeps its allotment set aside, else a late booking could take what another outlet has taken *(inferred)*.

**The cycle, every 100 ticks (5 s of play, 20 s of process time)**
1. Contents as they stand. Arrivals and gifts were booked on them as each line's slice was.
2. The table in force states them: temperature, each compound's share in gas, oil and water, densities, prices. It is asked on a worker and applies two cycles later, as `DesalterTable` and `DesalterOperation.APPLY_TICKS`† do. Between tables the split follows the contents by `DesalterTable.split`, so gas that arrives leaves at its own cycle.
3. The water chemistry's answer, asked with the table (`AqueousExchange.answer` is public and pure). The cycle moves compounds and tags by its change, no more than the contents cover.
4. Vent: all gas, at most 100 m/s through the roof. Spill: all liquid above the shell's top. Both laws are `OpenVessel`'s over 20 s.
5. Level, nozzle head, allotments. Then the lines whose plan moved are woken.
6. The next table is asked. A tank whose contents did not change asks none.

**The engine rule** "no process state on Minecraft's tick loop" holds: the flash is the worker's; the server thread does sums.

**Every mole and joule once**
| Move | Line's side | Tank's side |
|---|---|---|
| Line to tank, tank to line | the island's `EXCHANGE` record at the port node | `UnitCut.settle` from that record |
| Back flow, overdraft | the same | `settle`: minted, logged `REVERSED` or `OVERDRAWN`; 0 in a sound run |
| Vent, spill | none | contents less it, `WorldTopologyLedger.destroyed(Held)`† 729, as a boiler's steam to the open air (`BoilerOperation`† 413); and `Releases`, by a new entry beside `burnt` 416 |
| Ions to compounds and back | none | `WorldTopologyLedger.converted`† 654, as a column's receiver |
| Tank removed | none | `destroyedPlus(holdings)`, as every unit |

Energy: enthalpy in with what enters, enthalpy out with what leaves, the difference kept as internal energy, as the desalter's contents. The table solves (P, U) at the surface's pressure.

**A desalter's contents get no water chemistry today** *(read: only `SoluteExchange`, `SheetTags` and the columns call `AqueousExchange`)*. That is outside this task; section 9 lists it.

## 3. Is one cycle's lag safe

**Tank: yes** *(computed; 100 kg a cycle at 5 kg/s)*
| Diameter, m | Nozzle pressure a cycle, Pa | Level a cycle, mm of water |
|---|---|---|
| 4 | 78 | 8.0 |
| 8 | 20 | 2.0 |
| 12 | 8.7 | 0.9 |
| 20 | 3.1 | 0.3 |

- The loop level → flow → level: the cycle's gain is head change per kg/s × flow / (2 × the line's drop). It must stay under 2. A 4 m tank with 100 kg/s through a line of 10 kPa: 0.08.
- Worst case, two 4 m tanks joined by a short 0.3 m pipe: the gain passes 2 only under 200 Pa of difference, 2 cm of level. The line cannot run back, so it stops there.

**Sphere, 8 m, propane at 25 °C (9.52 bar), 268 m³** *(computed: 492 and 20.6 kg/m³, 335 kJ/kg, 24.2 kPa/K on the saturation line)*
| Filled with liquid | 5 kg/s of liquid in, kPa a cycle | 1 kg/s of vapour out, kPa a cycle |
|---|---|---|
| 85 % | 0.1 | 0.5 |
| 50 % | 0.2 | 0.9 |
| 5 % | 1.3 | 6.2 |
| gas only | - | 2.6 |
| 100 % | about 250 | - |

- With both phases the lag is small beside line drops of tens of kPa. Full of liquid it is not: only the liquid's compressibility takes the 100 kg.
- The sphere also carries a gas blanketing valve and a safety valve, which act within a step.
- **So the sphere stays a network vessel.** Only the tank becomes a cut.

## 4. Nozzles

**What stands round the foot** *(read)*. The box axes, front −z:
| Side | Stands there |
|---|---|
| Front | gauge 0.85 m left of the middle and 0.5 m off the shell (`FloatingRoofParts` 45); the walkway's 2.4 m gap (49); probes at −0.85, −0.3 and +0.3 m, 0.8 to 1.35 m up (`EquipmentInstruments` 387); service case 1.7 m beside the middle (`EquipmentServices` 384); overflow above; signs |
| Right (−x) | the ladder or straight climb, in the middle (55) |
| Back, left (+x) | nothing at grade |

- **Six or eight round the foot at 60° or 45° are not possible.** A nozzle faces along a box axis (`EquipmentShape.Nozzle`, axis and sign). Only four headings exist. More nozzles stand side by side on one face, as a drum's hillside connections do.
- Two pipe blocks must be 2 blocks apart (`Nozzle.crowds` 636). A neck of the largest pipe needs its offset + 0.4 m inside the shell's radius.
- What fits *(computed)*: from 6 m across three on a free face (−2, 0, +2); at 4 and 5 m two (−1, +1).
| Diameter | Left | Back | Front | Beside the ladder | Bottom nozzles |
|---|---|---|---|---|---|
| 4, 5 m | 2 | 2 | 1 | 0 | 5 |
| 6 m and more | 3 | 3 | 1 | 1 (at the back end) | 8 |

- 8 with fixed directions make 4 inlets and 4 outlets. That serves both water tanks: 3 in and 1 out, 2 in and 4 out. On 4 and 5 m tanks: 2 in and 3 out.

**In or out** *(read)*. A port node is a generator or a void when its network is compiled (`boundaryAllowed`† 3066: a generator never takes, a void never gives). So a nozzle that serves either way at will is lost. Three forms:
| Form | Cost |
|---|---|
| A. Fixed by the design, marked by the flow arrow | more nozzles; no setting, no screen, no fact |
| B. A switch per nozzle | a fact, a control, a wire field; the line is compiled again |
| C. By the line laid to it | nothing in the code says which way a line will run |

**A tank with more than four nozzles breaks a limit** *(read)*: `UnitPorts.SLOTS`† = 4 is in the port's identity (`BASE + 8 × device + 2 × slot`), in `slot` 33 and in `OutletValve`† 717. Sixteen slots, 32 numbers a device, leave room for 2⁵⁰ devices. Port identities stand in saved state only, not in facts.

**Files of the look and its places:** `TankDesign` (nozzles, layout number 4 to 5), `FloatingRoofParts` if a part moves, `EquipmentShape.Role` (or `FEED` and `LIQUID_OUTLET`, which exist), `StructureRegistration` 437, `PortMarkings` 50, `PlantKinds` 240 and 253, `VesselOverviewData` 72 and 85, `EquipmentServices`, `EquipmentInstruments`, `EquipmentSigns`, `InstrumentWiring` only if a nozzle meets their places, `en_us.json`, `tools/equipment-drawings`. `TankPlacement`'s frames hold the body where it is: new side nozzles take cells, not the axis. `ConverterDesign` 262 draws one `BOTTOM` nozzle of its own and stays.

**Rule.** "A moved nozzle pipe block needs the owner's approval" (`rules/saves.md`): on 4 and 5 m tanks the back nozzle moves by one block.

## 5. Saved formats

| | Today *(read)* | Proposed |
|---|---|---|
| Contents | facts: a vessel row of its island (`FluidFacts.Vessel` 941: moles, energy, solids, tags, state) | facts: one row a tank in a new section, `StorageFacts`: identity, one `held` record |
| Which tank is a unit | - | facts: a mark in the device spec after `purifier`, absent = a network vessel, as every open vessel before it |
| Next cycle, table's job, jobs asked, standing heads, last vent and spill | - | state: `StorageUnit.State` |
| Facts schema | 37 | 37: the section and the mark are appended, as `PurifierFacts` was |
| State format | 61 | 62: a new unit and wider port identities; a state of 61 is dropped and rebuilt from the facts |
| Wire | `icheme-53` | unchanged if `FluidView.Tank` carries all; no control is added |

- **The mark is needed.** Tests, converters, tower basins and still pots are open vessels too and stay in the network. "Open" alone does not say "tank".
- **A save of today's tank.** Its registration has no mark, so it loads as the network vessel it was. `refuseUnitChange`† 324 refuses to turn it into a unit in place. Two ways: leave it, or let the layout refresh do it (layout 4 to 5), moving the vessel row into the unit. The load has this step for the desalter (`FluidFacts`† 1319 to 1330). No contents are lost either way.
- One corpus image under `src/test/resources/compat/`, one row each in `FORMATS.md`.

## 6. What moves

**Tests whose result or premise changes** *(read by name and lines; the list of a Gradle run may be longer)*
| Test | Why |
|---|---|
| `ShapeRasterizerTest` 1158, 1207 to 1224 | three nozzles, their roles and cells; every size's pipes apart |
| `PlantKindsTest` 123, 162, 200 | port names; the bottom nozzles' directions are fixed now |
| `PortMarkingsTest` 45 | a tank has arrows |
| `EquipmentLayoutGoldenTest` | layout 5 |
| `ProcessUnitTest` 1183, 1405 | padding, walked shapes with more nozzles |
| `EquipmentServicesTest`, `EquipmentSignsTest`, `InstrumentWiringTest`, `GaugeAccessoriesTest`, `LiquidLevelGaugeTest`, `CompositionSensorTest` | only where a nozzle takes their place |
| `EquipmentRefreshTest` 30, 69 | a tank refreshed from layout 4 |
| `FlowsheetPaletteCoverageTest`, `UnitTextTest`, `LanguageFilesTest` | port rule, captions |
| `UnitFilmsTest`, `GuideCoverageTest`; films `CrudeUnit`, `EquipmentFilms`; `ReferenceShapes` | the pipes drawn to a tank's nozzles |
| `FormatsTableTest`, `FluidFactsCompatTest` | the state number, the new section |
| `PurifierWorldTest`, `RanPlansTest`, `BoilerCutTest`, `DesalterCutTest`, `ReactorCutTest` | port identities, only where one is written as a number |

**Unchanged:** `OpenTankTest`, `OpenTankRuntimeTest`, `ReleasesTest`, `StillRuntimeTest`, the converter's and the towers' tests (`OpenVessel` stays, their vessels have no mark); `UnitSizingTest`, `SheetSizingTest`, `SizingCoverageTest`; `FloatingRoofsTest` (it reads the glide).

**What a player sees**
- Bottom nozzles with an arrow each. A pump on an inlet nozzle draws nothing; a line on an outlet nozzle never fills the tank. Two tanks joined at the foot level out one way only.
- Level, pressure and roof move once in 5 s, as every unit's values. The roof glides between them as today.
- A new or empty tank gives its first liquid 10 s of play after it arrives: it waits for its first table.
- The temperature shown is two cycles old.
- Vent, spill, overflow, pollution and noise as today.
- Lines on different nozzles are separate networks: a change on one builds only that one again.

## 7. What speaks against it

1. **A held line stops the tank, and the tank every other line** *(read)*. A cycle waits until each port's network has booked through its tick. `IslandCoordinator.through`† 849 calls a held network late while it is still retried, until the top of its retry ladder (64 cadences for the last wait alone). `ready`† then keeps the other lines waiting for that cycle. So "a held network on one nozzle leaves the other running" fails under the rule as it stands. Before `HOLD_CONTAINMENT_PLAN` section 3, `through` was true for a held network. A tank needs that answer back, for itself.
2. **Slow networks still pace each other.** All lines of a tank share its cycle. A job that takes longer than its 5 s delays the others by the excess. Three units on two tanks then run at the pace of the slowest, though each network keeps its own size, holds and rebuilds. Today's joined network has the same pace and more cost. A plan that reads a cycle some ticks back (a still's fence, 440 ticks) would loosen it; near the dry end it needs a further rule, or two outlets overdraw.
3. **The line must be able to rest.** `portPlanned`† 627 wakes a line when its plan's rate moves by a thousandth or its node's pressure moves at all. A tank's level moves both every cycle. Two rules: the head stands until it is 200 Pa off (2 cm of water), and an outlet whose valve is wide open stands as an inlet's does today, while its line takes less than the new bound and its makeup stands.
4. **Two tanks mean two more tables a cycle on the worker pool** and a unit kind more in some 25 places that name each kind.
5. **Loss of two-way nozzles** (section 4).

**Ruled out by AGENTS.md or the owner's rules**
- A level gate that shuts the inlet: a control inside the tank. The player builds the level control.
- A second kind of equipment, or a cut only in the test world.
- Accounts beside the contents, as a tower's four: stock in transit, and one cycle more of lag, for nothing.
- The tank as a network of its own node with ports on both sides (the tower's basin): the same two accounts a nozzle.
- A flash on the server thread.

## 8. Proposal

**Form.** Every built floating-roof tank is a storage unit, marked in its spec. Its nozzles are fixed: 4 inlets, 4 outlets and the overflow from 6 m across; 2, 3 and the overflow at 4 and 5 m. One shared holding, a worker table with the water chemistry, no gate, no setting. The sphere, converters, tower basins and still pots stay network vessels.

**Steps, in writing order (unbuilt; some 35 files, 1,200 to 1,400 lines with the look, and 600 of tests: *inferred* from the purifier's 37 files and 1,180 lines)**
1. *Shared table.* Out of `DesalterTable`: the (P, U) state, shares, prices, volumes, densities and `split` become `HoldupTable`; the desalter's field, drops and salt stay on top of it. Out of `DesalterOperation`† 78 to 83 and 187 to 255: the asking, retrying, applying and waiting for tables become one base class. No value moves: the desalter's tests stay exact.
2. *Ports.* `UnitPorts`: 16 slots; a kind's pressure read from the registration, not the spec alone (the surface's pressure needs the height). `OutletValve`, `UnitPorts.slot`.
3. *Rules.* `LoggedUnitCut`: the outlet's law behind one replaceable method; a cut may run past a held network. `IslandCoordinator.portPlanned`: the open outlet stands.
4. *Unit.* `StorageUnit` (holding, state), `StorageCut` (nozzles, the members of section 2), `StorageTable` (`HoldupTable`, the chemistry's answer), `StorageOperation` (the cycle), `StorageFacts`.
5. *Wiring*, each place the purifier has †: `FluidDeviceSpec` and `FluidFacts` (mark 300 to 411, section, load 1276 to 1444), `FactsSection.ALL`, `WorldTopologyLedger`, `Placement.cutUnit` 329, `PhysicalRegistry` 145 and 731, `FluidWorldAuthority` 286, 295, 483, 3427, 3494, `IslandScheduler.Kind`, `ProcessSolveJobs` and `ProcessSolveServices`, `FluidCheckpointCodec`, `RanPlans`, `LineCarry`, `ControlHosts`, `PlantSources`, `ProcessOverviewData`, `DesalterCut.holds`.
6. *Losses.* `Releases`: a unit's vent and spill. `FluidWorldAuthority` 686: the unit's vent noise.
7. *View.* `ViewBuilder`: a tank's view on the desalter's pattern; `Displays.publishTank` as it is.
8. *Look and places* (section 4), by you.
9. *Texts, `FORMATS.md`, corpus image, code guide, drawings.*

**Tests to add**
| Class | Test | Proves |
|---|---|---|
| `StorageTableTest` | `aMixStandsAtItsEnergy` | the table's internal energy is the contents'; shares sum to 1 |
| | `sourWaterSettlesAsAVesselDoes` | the chemistry's answer equals a network vessel's |
| `StorageCutTest` | `theHoldingIsTheAccountOfEveryNozzle` | a booking on any nozzle moves the one holding, nothing beside it |
| | `twoOutletsNeverTakeMoreThanStands` | allotments near dry |
| | `aLineRestsWhileTheLevelMovesALittle` | the 200 Pa step and the open outlet |
| `StorageWorldTest` | `aFillingAndAnEmptyingTankClose` | each compound, tag and joule: stock, lines, destroyed less constructed |
| | `aFullTankOverflowsThenSpills` | the overflow, then the spill; the inlet runs on; no hold |
| | `aDryTankGivesNothing` | the pump behind it stands, no hold, and it runs again when liquid comes |
| | `gasLeavesByTheRoof` | vent booked once and in the air |
| | `twoNozzlesAreTwoNetworks` | an edit on one line leaves the other's network as it is |
| | `aHeldLineLeavesTheOthersRunning` | section 7, point 1 |
| | `aSaveKeepsEveryMole` | by state and by facts alone, in a cycle and between two |
| | `aRemovedTankIsBooked` | contents destroyed |
| `UnitPortsTest` | `sixteenSlotsNameTheirUnit` | identities, both ways |
| `FluidFactsCompatTest` | one image more | the new section and the mark |

The brief's "a full tank stops its inlet by `room`" is replaced by `aFullTankOverflowsThenSpills`: an open tank does not stop it.

**Only a Gradle run can prove** that the pattern's tests stay exact after step 1; that a wide-open port valve with a finite bound converges and certifies; how a pump starts on an outlet that opens; that lines rest at a slowly moving level; the joined world's jobs with two tanks; the walked shapes and golden layout.

**Order against the plant thread.** Steps 2, 3 and 5 change files the plant branch has changed (`LoggedUnitCut`, `IslandCoordinator`, `FluidFacts`, `FluidWorldAuthority`, `PhysicalFluidTopology`). Write on the plant's tip after it is merged, not on this branch.

## 9. Open points for you

| | Question | My pick |
|---|---|---|
| 1 | Which way a nozzle runs: fixed, switched, by its line | Fixed (A), marked by arrows. Real tanks have a fill and a suction nozzle each |
| 2 | How many | 4 in, 4 out from 6 m; 2 in, 3 out below. The back nozzle of a 4 or 5 m tank moves one block: the owner's word |
| 3 | A full tank | Overflows, then spills, as today. No gate |
| 4 | Held networks | A tank runs past them at once; other units keep today's rule |
| 5 | Slow networks | Wait for them in the first build. Measure the joined world, then decide on a fence |
| 6 | Water chemistry in the table | Yes, from the start. Without it three sour waters mix and keep their old ions, and what the tank vents is wrong |
| 7 | A tank placed today | Turned into a unit by the layout refresh, contents moved. No world of ours has one, so "leave it" costs little too |
| 8 | A tank's first stock | A stripped water tank placed empty gives no wash water until T-701 runs. `StartingCharge`† 43 and 44 refuse a unit and an open vessel. Let a storage unit take one, booked as a `MINT` like a drum's |
| 9 | Gas for the sour water tank | A degassing drum in each unit, as you ruled. What stays dissolved at the drum's pressure still flashes at the roof: the drums should run close to the atmosphere. How close is the plant thread's number |
| 10 | Tank sizes for the plan | Sour water, 6.4 kg/s: 8 m across on a 5 m shell holds 201 m³, 8.7 h of process time, 2.2 h of play. A 4 m tank (38 m³) holds 1.6 h, 24 min of play |

**Seen on the way, not part of this:** a desalter's contents get no water chemistry (section 2).

## 10. The absorber's table: the two looser bounds

**What the table is** *(read)*. It interpolates in nothing and has no grid. It holds one accepted solve: for each compound the share that leaves at the top (`SplitTable.Product`), fixed until the next solve. `SplitTable.meet` 337 adds one law: once the solvent it is given would pass its limit loading (0.368 here), the rest of the gas goes by untreated.

### 10.1 "119 ppm too clean near the limit"

| Gas, share of the design's | 0.8 | 1.0 | 1.1 | 1.2 | 1.3 | 1.5 |
|---|---|---|---|---|---|---|
| Table of 1.0, ppm H2S | 8.4 | 8.4 | 8.4 | 8.4 | 397 | 1,116 |
| Fresh solve, ppm | 3.7 | 8.4 | 25 | 128 | 400 | 1,036 |

- The table steps from its solved share to the bypass. The trays pinch gradually before the limit. The worst gap is 128 − 8.4 at 1.2. The old bound was 50 (measured before package R); why it grew was not traced.
- It shows only while the column runs off its solved state. 20 % more gas leaves the loading band (`DriftBands.LOADING` 0.02), and a new solve is asked after 6 to 12 cycles (`HEAVIER_STANDING`) and applies two later: 160 to 280 s of process time.
- **Cure: a table of two solves.** The second, warm from the first, is on the same streams with more gas, to 0.95 of the limit loading or 1.2 times the gas, whichever is less. Between the two, the logarithm of each acid gas's share at the top runs straight in the rich loading. Past the second, `meet`'s bypass starts from the second's shares. Below the first, the first's shares stand (dirty by 4.7 ppm at 0.8).
- *Computed on the numbers above:* 33 ppm at 1.1 (fresh 25), 128 at 1.2. The bound falls from 119 too clean to about 10 too dirty, and the fresh-solve test can go back under 50.
- Cost: one more warm solve a table, and one more row in the saved table (state). To be checked first in the simulator: whether more gas, richer gas and less solvent reach the same slip at the same rich loading.

### 10.2 "a warm start's first solve is 23 % off"

- **Which tolerance.** The column's equations converge fully. What lags is an input: the trays' efficiencies are those the profile before implies (`V3AbsorberEfficiencies.solveOn` 122). One solve is taken (`most` = 1, line 130) and accepted whatever they are. If one is 0.005 or more from what the new profile implies (`SETTLED_EFFICIENCY` 50), the answer is only marked unsettled.
- An unsettled answer is asked again (`Trigger.PROFILE`), but only after the streams have come alike for 6 cycles, at most 5 times in a row (`ColumnOperation.PROFILE_SOLVES` 2364). After an outage the start is far away, so its first answer reads 2.29 ppm for 1.86.
- **Cure: settle in the job.** Pass `MAXIMUM_PASSES` (5) for 1 at line 130. The loop at 151 already goes on while `apart` is over the tolerance, and each pass starts from the one before. A small drift still takes one pass. `PROFILE` stays for what five passes leave.
- The number of solves stays about the same; they come in one job, not 30 s of play apart. The test's bound falls from 23 % for the first answer to the 2.7 % that `SETTLED_EFFICIENCY` was measured to leave (756 steps).
- To check when built: the longest job. Five warm solves in one is new for the absorber's worker budget.

**My pick:** 10.2 now (one line and its tests), 10.1 with the next change of the table, since it adds a solve a table and a state field.

## 11. What was written

Written 2026-12-29 on the plant's branch merged into the column's, in the steps of section 8, one commit each. Built and proved the same day (section 12). State format 62; facts schema 37 and wire `icheme-53` stand.

**Rulings that changed the proposal**
- No existing nozzle moves. A 4 or 5 m tank has 2 inlets and 2 outlets (not 3), at 1 m either side of the left face's middle and at today's front and back.
- From 6 m: inlets on the left at -2, 0, +2 and on the right at its back end; outlets at the back at -2, 0, +2 and today's front one. Layout 5.
- The overflow has no arrow: it gives only, but its place at the fill height says so.

**What differs from section 2, and why**
| The proposal | Written | Why |
|---|---|---|
| The table's own chemistry call | `StorageTable` runs `SoluteExchange` on a network of one vessel | the answer is a vessel's by construction |
| A table asked each cycle | one in flight at a time | asked on contents whose change is still to come, a table finds that change twice |
| The change made as found | scaled to the share of the contents left, and never into what is set aside for a held line | the contents move for two cycles before it is made |
| An outlet offers its allotment | 0.998 of it (`StorageCut.OFFERED`) | its valve stands wide open, and a generator may stand off its makeup by the valves' deadband |
| The last head saved per nozzle | the step of 200 Pa is taken from the node's own pressure | nothing to save |
| The refresh turns a tank into a unit | the load does (`FluidFacts.rebuild`), the refresh adds the nozzles | every older save passes there, for no reader reads a state under 62 |
| The charge a `MINT` record | booked by the ledger as constructed, once (`minted`) | a `MINT` record is an island's, and a tank is on none |

**Rules that act on other units too**
- An outlet of any unit now stands while its valve is wide open and its line takes less than its new rate (`IslandCoordinator.portPlanned`): before, only an inlet did.
- `UnitPorts` has 16 slots a unit. Two gates wrote one as a number (`HeldIslandCapturesTest`), and their captures hold it: both follow the new numbering.

**Also**
- Crystals melt into the contents, as in every unit's account.
- A blasted tank releases its unit's contents; a breached one keeps its mark.
- All nine valves are declared whatever the size; a small tank has no line on four of them.
- Clashes of the new nozzles with the ladder, the gauge, the probes and the service case: none by arithmetic, at any size. The nozzles stay inside the frames a placed tank keeps (`TankPlacement`), at all 37 diameters and 21 shells.

**Still to do**
- The four other languages: two keys new, four gone, one text changed.

## 12. The proof (2026-12-29)

**What the check valve rests on, shown here**
| | Test | Shown |
|---|---|---|
| A line rests at a wide-open outlet | `StorageCutTest.aLineRestsWhileTheLevelMovesALittle` | steady in 92 of 100 cycles, 7 solves. It solves only where the head has moved by 200 Pa |
| A held line comes back past cycles that ran on without it | `StorageWorldTest.aHeldLineLeavesTheOthersRunning` | the others run on; it books what it owes when it returns; 1.6e-9 of 234,495 mol unaccounted |

**The books**: filling and emptying, overflowing, spilling, venting and a held line close to 4e-9 mol of up to 249,510 and 8e-5 J of up to 1.5e10. No outlet is ever over-allotted.

**One fault in the engine, cured in the tank's own prices.** The outlets' draws carried the enthalpy of a table one to two cycles old. A tank near dry renews itself each cycle, so what stayed behind kept the error of every cycle: 10 kg under a feed of 298 K swung between 273 and 373 K, and the pump behind it ended held on a singular solve. Each draw now also carries its share of the heat the contents hold over the table's prices (`StorageOperation.Layers.beyond`). The tank then runs on at its feed, 10.02 kg, every cycle full.

**References**
- `compat/layouts/layouts.txt`: only the three tank rows. Box, shell and the old nozzles stand; the new nozzles are added; revision 4 to 5.
- The corpus image `schema-37-storage-tank` is written.
- The four held captures were stepped to state format 62 (`tools/load-hold/HeldFormatScratchTest.java`); three name a desalter's outlet, whose number the sixteen slots moved.

**Runs** (`select --since 90432fb9d`, no `FULL` line)
| Task | Tests | Failed |
|---|---|---|
| `test` | 4,119 | 2: `LanguageFilesTest` and `SimulatorColumnsTest` in Chinese, which wait for the translation commit |
| `holdGates` | 158 | 3 held captures, for the port's number; they pass on the renumbered captures |
| `columnGates`, `equipmentGates` | 24, 334 | 0 |
| Left-out save, compat and unit tests by name | 55 in `test`, 3 classes in `equipmentGates` | 1, old: `PortMarkingsTest`'s arrow count, the same 14 nozzles as on 2026-12-11, none a tank's |
| Game test batches `storage-tank` (new), `drawn-joints-nozzle`, `equipment-registry` | 3 | 0 |

**The game test** (`StorageTankGameTests`): no batch stood on a storage tank before; the control examples' "tank" is a drum. A 4 m tank placed with 10 t of water takes a line on each inlet and bottom outlet. All four pipes meet their nozzles, the lines are four networks, 35 kg/s runs in and 8.6 out by each, and the unit leaves with the blocks. It found a second fault: `EquipmentStructure.place` refused a starting charge on anything but a drum. Cured.

**The drawings** (`-Only TANK`): at 4 m and at 22 m the new nozzles stand clear of the ladder, the gauge, the probes and the service case.
