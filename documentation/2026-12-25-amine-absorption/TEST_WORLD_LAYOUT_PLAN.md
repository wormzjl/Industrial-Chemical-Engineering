# The reaction test world laid out as a refinery (plan)

2026-12-29, the main thread. The owner: "before merge try to arrange the equipment like an actual refinery, use pipe racks whenever
appropriate". Real practice and the as-built placement are in [TEST_WORLD_LAYOUT_BASIS.md](TEST_WORLD_LAYOUT_BASIS.md); "rule n" below is
its section 3. Nothing is built. This is the batch's last package before merge preparation: it starts when the equipment of every
unit is final (after the hydroprocessing corrections). All of it is the main thread's design, open to the owner's veto.

## 1. The plot plan

One block is one metre. North is -z, east is +x. The wind of the plan blows from the west.

| Part | Value | From |
|---|---|---|
| Main rack | One, north to south, the spine; units on both sides (a double comb) | rules 1, 2 |
| Corridor of the main rack | 36 wide between the unit boxes: 4 clear, road 6, the rack in the middle of 16, road 6, 4 clear | rules 3, 4 |
| West side, north to south | U-500, U-400, U-300: the three hydroprocessing units, each long from west to east | |
| East side, north to south | U-800, U-600, U-700: across the rack from the units they serve | rule 17 |
| Between two units of a side | 20, with a cross road of 6 in the middle, under the main rack | rules 3, 4 |
| Outer road | 6 wide round the whole block, 4 off the unit boxes | rule 3 |
| Central control room | A plot of 36 x 20 on the corridor's centre line, 30 south of the last unit, beside the spawn: three big screens of 11 x 6 panels, six stations, six process simulators (section 9). The owner, 2026-12-29: "need to reserve some space for central DCS control room ( and big screen for 3 different units)" | rule 19 |
| Main rack | 3 wide, bents every 6, tiers from 6 over the ground, 2 apart, as many as its lines need (section 13), the signal cables on top; 5 clear below | rule 13 |
| Unit rack | 3 wide, bents every 6, tiers from 5, 2 apart (section 13), in the unit's centre line, from its far end to the main rack | rules 6, 13 |
| Where a line turns from a unit rack to the main rack | It rises by one block | rule 15 |

Why this order. U-800 stands across from U-500 and U-400, which take 0.807 and 0.755 kg/s of make-up hydrogen against U-300's
0.063. U-600 and U-700 stand together at the south-east, and their acid gas and sour gas leave at the east edge: that is the side
of the sulfur plant the world does not have. The insurer's 61 m beside a hydrocracker is not taken; the contractor's 20 m of
equipment to equipment and the 36 m corridor are (rule 4). No unit box may pass 200 on a side (rule 5).

## 2. The inside of a unit

Each unit is written in its own orientation: a west unit's rack ends at its east edge, an east unit's at its west edge. No rig is
turned or mirrored by a transform (ruled out: headings and nozzles would need one too).

1. The unit rack runs along the centre line. Equipment stands in two rows, north and south of it (rule 6).
2. Pumps stand in a row along each edge of the rack, outside its columns, each beside the vessel it draws from; a suction line has no
   high point (rules 6, 16).
3. Air coolers stand on a deck over the rack at 9 (rule 7).
4. Exchangers and lying drums stand square to the rack in the outer rows, 3 off its columns, with their bundle's length and 1 free
   toward the road (rules 6, 8).
5. Columns and standing vessels stand in the outer rows toward open ground, shell to shell 3 (basis, table).
6. The fired heater stands at the unit's far north corner (upwind): 15 from everything but the reactor it feeds, 22 from
   compressors (rule 9).
7. Reactors stand in one row across the far end, beside the outer road, next to the heater (rule 10).
8. The high-pressure loop is one group in the order of the flow: heater, reactors, feed and effluent exchangers, separators,
   loop absorber, recycle compressor (rule 11). Its hot lines join nozzle to nozzle and do not go on the rack.
9. Compressors (recycle and the make-up train) stand together in the south row, 7 from other equipment, 22 from the heater
   (rule 12). No roof or building is added: the owner's rule on looks (2026-12-10) is finish, not added structures.
10. The low-pressure section (drums, the product column, product coolers) takes the end next to the main rack.
11. The battery limit is the rack's end at the main rack. Every supply and sink of the world's edge that belongs to a unit stands
    there in one row, and its line runs on the unit rack. No common utility header is added: this world has no utility plants, and the batch
    ends at the process units. With marked check valves a header would not join networks; a later batch may add them.

## 3. Which lines go where

- Nozzles up to 6 apart: joined directly (rule 16). The high-pressure hot lines: directly, whatever their length.
- Every other line: up to its tier at the nearest bent, along a lane of the rack, down at the bent nearest its end.
- Unit rack: process on the tier at 5, utilities and gas on the tier at 7. Main rack: liquids at 6 (lean and rich solvent, sour
  water, wash water), gases at 8 (make-up hydrogen, purges), cables at 10 (rule 14). A fifth of each tier's width stays empty.
- A lane is one block of a tier's width. Lanes are given in the order the lines are laid; a line keeps its lane for its whole run.

## 4. The code (classes under `testworld/` unless named; as built: basis, section 4)

| Step | What changes |
|---|---|
| L1 | `PlantBuilder`: `rack(from, to, width, tiers)` places the mod's Pipe Rack blocks with a bent every 6 and returns the rack's lanes; `lane(rack, tier)` gives the next free lane; `viaRack(from, to, lane)` lays a line up, along and down. `RouteSearch` gets a set of allowed cells for a search, so a line cannot leave its lane; it gets no "preference". Read how the Pipe Rack block carries a pipe first (`models-and-sfx` skill). |
| L2 | `ReactionTestWorld`: the `Unit` record's `behind` becomes a side (WEST, EAST); `bases` places by side and order along the spine; `ground` lays the roads; `simulator` and `UnitStation.at` move to the south end; `ForcedChunks` follows. U-700 joins `UNITS` (N5 does that already). |
| L3 | One unit at a time, U-800 first as the smallest: its rig's coordinates by section 2, its lines by section 3. Before each unit: a note to the main thread with the unit's plan as a table (item, x, z, row, what it stands next to and why), at most 40 lines. |
| L4 | `UnitLines.cells` and `collected`, `TreatingLines.runs`, `HydrogenLines.runs`, the sour water and wash water lines of N5: along the main rack's lanes. |
| L5 | A test of the layout, `ReactionLayoutTest` (new): for every unit, the distances of section 2 hold (heater 15 and 22, compressors 7, 3 off the rack's columns, roads free of equipment), no box passes 200, every line longer than 6 that is not a high-pressure hot line runs on a rack for at least half its length. The rules are then checked by a gate, not by eye. |
| L6 | The tests that pin the row (`ReactionTestWorldTest`, `TreatingLinesTest`, `HydrogenLinesTest`) state the new places. |

## 5. What moves, and the proof

- Every line's length changes, so Size all gives other bores and pump heads: the cases u300 to u800 are made again and each
  sheet's numbers are reported, old and new. A unit's product and its recoveries must not move by more than the line losses explain.
- Lines get shorter inside units (two rows instead of one line of 217 to 255) and longer between them.
- Runs, once each on the final layout: `select`'s picks; the build review; each unit alone; the joined world. The come-up limit of
  6,000 ticks holds as before. The first CUT_OFF line of a run goes to the main thread with its counters.
- Renders of the world from above (the existing software renders) for the owner, one per unit and one of the whole.

## 6. Ruled out

- Turning or mirroring a rig by a transform; a second main rack; a roof over the compressors. The control room's plot is kept; whether a
  building stands on it is the owner's later word.
- Common headers for steam, nitrogen or fuel gas: this world has no utility plants and the batch ends at the process units; a later
  batch may add them. A relief header belongs to the pressure-relief package the owner deferred (2026-11-24).
- A layout changed to help the solver. If a line's length makes a hold, the engine is fixed.

## 7. Open, decided at the unit notes

- Whether the cables reach a row of stations at the south end (a cable's length limit, if the cable system has one). If not, each
  station stands at its unit's battery limit on the corridor road.
- The boxes' sizes: estimated 150 x 110 (U-500), 140 x 90 (U-400), 120 x 80 (U-300), 100 x 76 (U-600), 70 x 76 (U-700),
  60 x 76 (U-800). The unit notes give the real ones.

**Answers from the code** (2026-12-29, read, nothing run; short class names, "RG" = `science/equipment/RackGeometry`).

*The Pipe Rack block*
- It is one block, `PipeRackBlock` (51), always placed as a "grid" bay (105). A pipe lies in the bay's own cell, not on it and not as a pipe block: a lane kept by `PipeRackBlockEntity` (77) and registered at that cell with a lane number.
- One bay takes four positions side by side (RG 50, 367): lines to 0.15 m bore take one, 0.2 to 0.3 two, 0.35 and 0.45 three, 0.6 four. Lines on both axes may share a bay where their pipes do not overlap (RG 761).
- A lane has exactly two ends (RG 629; `PipeRoute.hostJoints` 793): no tee on a rack. Valves and other pipeline fittings go only on pipe blocks (`PipelineFittingItem` 43). Tees, control valves and their meters stand beside the rack.
- The block makes its own steel: a bent at every second block, from the rack's origin (RG 523). The spacing cannot be set. It has no support rule, so a bay may hang free, but a bay with no bay under it draws concrete feet under its posts (RG 1791, 2015). A bent to the ground is a stack of bays.
- `PlantBuilder` places no rack and lays no lane: `lay` (581) registers lane 0 and sets pipe blocks. The registry call it uses takes lanes (`FluidWorldAuthority` 835, 842). The laying tool's way is `LineLaying.search` (92), then `FluidLineBackend.register`; it already prefers racks (`PipeRoute` 329), at most 128 cells a line (157).

*Cables*
- No length limit found in the cable facts, the bus (`DataBus`) or `YardKit.cable` (219); only the tool's 128 cells a run. No signal loss or delay by length. The cost is one block and one saved fact a cell, and the whole bus is worked out again after a change of cables or sockets (`ControlHosts` 577).
- A station's cable is searched only inside its site box, today the unit's box and the strip to the station (`UnitStation` 85), and all chunks of that box are held until the settings are in. A station at the south end needs a box that reaches it; the search visits every free cell nearer than the socket (`CableTree.shortestRun`).

*`RouteSearch`*
- It cannot be held to a set of cells today; its `allowed` (30) means something else: the cells that may stand beside other lines. Smallest change: one more set, tested where `top` is (172), passed through `PlantBuilder.path` (563).
- That alone does not give lanes: it refuses a cell beside another line (161), so lanes one block apart are refused, and a rack's cell, which is not air (172). `UnitLines.cells` lays fixed cells without a search and has neither limit.

*Where sections 1 to 4 differ from the code*
- 1 and 2: "bents every 6" is not the block's steel, see above. Tiers at 6 and 8 are one frame only with bays at 7 between them. 3: "a lane is one block of a tier's width" uses one of a bay's four positions for a small line.
- 3 and L4: `UnitLines.collected` (43) ends each unit's line on the first with a tee, which a rack lane cannot take. 2.3: a cooler's bundle may stand at 9 (the limit is 16), but its own legs go to the ground (`AirCoolerDesign` 201).
- 7: U-700's box is 149 x 76 since N5, not 70 x 76; U-500's is 245 x 160 as built, over the 200 of rule 5.

## 8. The unit notes of step L1 (2026-12-29, written for the main thread to read; nothing built)

**How to read them.** `d` is a place's distance from the unit's battery limit, outward from the main rack; N and S are the rows north and south of the
unit rack's centre line. A west unit's `d` grows to the west, an east unit's to the east. Each place is the item's middle. Sizes are the blocks
the present sizes take *(computed with the game's own shapes)*; U-400's and U-500's grow or shrink with their next sizing, and the order stays.
The places were checked by a script for every pair in a unit *(computed)*: heater 15 from all but its reactor, 22 from compressors; compressors 7; vessels,
exchangers and columns 2 or more; 3 off the rack. The column blocks (28 x 28) are the room a column's rig takes with its condenser, drum, reflux pump and kettle.

**The plot.** West from the north: U-500 165 x 81, U-400 139 x 80, U-300 118 x 74; 275 long with the roads. East: U-800 26 x 32 (30 with its rack), U-600 70 x 61, U-700 66 x 61;
194 long. No side passes 200. The corridor is 36 as in section 1.

**Four points that differ from sections 1 to 3, for a ruling**

1. **Air coolers stand beside the rack, not over it.** A cooler carries its own legs to the ground, a pair at least every 6 blocks *(read, `AirCoolerDesign`,
   `POST_SPAN`)*, so an 8 wide rack does not pass between them, and there is no deck to put one on. A row beside the rack is practice too (basis, S5).
2. **Lean solvent and wash water need a marked check valve at each unit as well.** The ruling of 12:30 names make-up, import, purge, sour water, and the amine
   lines "where they join a common header". Every unit also hangs on U-600 by its lean line and on U-700 by the wash water. If those two stay joined, the
   world stays one network *(inferred from the lines, not run)*. Proposed: marked, at each unit's battery limit. A check valve against the high-pressure loop's
   backflow on both services is usual *(remembered, not read)*. The wash pumps' own check valves inside the units stay unmarked, as ruled.
3. **U-500's two charge heaters stand at the two far corners**, each beside its own reactor, so neither hot line crosses the unit. Both corners are upwind.
   Its column heater H-503 stands alone in the outer north row, 15 from all but T-501.
4. **The joints of a header stand on the ground at the battery limits**, since a lane takes no tee and no valve *(read, section 7)*: a header is a chain of lanes from
   limit to limit. At a limit each line comes down, passes its marked check valve, its meter and its tee, and goes up to its tier.

**Battery limit.** The same in each unit, `d` 0 to 4: first the lines to other units with their marked check valves, then the world's own supplies and sinks.

| Line | Main rack tier | Marked check valve at |
|---|---|---|
| Make-up hydrogen, U-800 to U-500, U-400, U-300 | 8 | the limit of each taking unit |
| Hydrogen import | none, at U-800 | U-800's limit |
| Purges to U-800 | 8 | the limit of each giving unit, behind its flow valve |
| Lean solvent, one line a unit from its own pump | 6 | the limit of each taking unit (point 2) |
| Rich solvent | 6 | the limit of each giving unit, ahead of the header |
| Sour water: D-301, D-501, D-402 and U-400's overhead water | 6 | the limit of each giving unit, behind its level valve |
| Wash water, U-700 to the three | 6 | the limit of each taking unit (point 2) |
| Power and signal cables | 10 | |

**The utilities have no plot.** This world has no boiler, tower or nitrogen plant: steam, fuel gas, nitrogen, soft water, cooling water and power are supplies
at each unit's own edge *(read, the rigs)*. They stand in the battery limit's row and ride the unit rack's tier at 7. No common header (section 6).

### U-300, diesel hydrotreater: west side, south end; box 118 x 74; rack from d 0 to 100

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| H-301 heater, 7 x 7 | 110 | N, far corner, 32 off the centre | upwind; feeds R-301 |
| R-301, 7 x 7 | 110 | N, across the rack's end | the heater; the outer road for its catalyst |
| P-301 charge pump | 97 | N edge | E-301, which takes its oil |
| E-301, E-302, E-303 | 90, 83, 76 | N | the effluent's order; bundles pulled north |
| P-302 wash pump | 73 | N edge | the wash enters ahead of A-301 |
| A-301 effluent air cooler, 7 x 17 | 66 | N | between E-303 and its separator |
| D-301 high-pressure separator | 55 | N | its cooler; water boot |
| T-302 loop absorber | 48 | N | D-301's gas; relief off that line |
| D-302 low-pressure separator | 41 | N | takes D-301's oil |
| T-301 stripper with its own items | 20 | N | the low-pressure end, by the main rack |
| K-301 recycle compressor | 52 | S | across from T-302, whose gas it takes |
| K-303, K-302 make-up | 68, 83 | S | in one compressor row; the last stage beside K-301 |
| A-303, A-302 their coolers | 68, 83 | S, outer | each behind its frame, 7 off it |

**On the unit rack at 5:** feed, charge to E-301, flashed oil to E-303, rich and lean solvent, sour and wash water, diesel, naphtha, stripper water.
**At 7:** make-up, purge, treat gas to E-302, quench, flash gas, off gas, relief, fuel gas, steam.
**Not on it:** H-301 to R-301 to E-301, E-302, E-303, A-301 and D-301: nozzle to nozzle.

### U-400, residue desulfurisation: west side, middle; box 139 x 80; rack from d 0 to 118

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| H-401, 9 x 9 | 130 | N, far corner, 32 off the centre | upwind; feeds R-401 |
| R-401, R-402, 9 x 9 | 130 | across the rack's end, 9 N and 8 S | one row on the outer road; the line between them is the shortest there is |
| P-401 charge pump | 113 | N edge | E-401 |
| E-402, E-401 | 107, 100 | N | the effluent meets the hydrogen first, then the oil |
| D-401 hot separator | 92 | N | behind E-401 |
| P-404 wash pump | 87 | N edge | the wash enters ahead of A-401 |
| A-401, 9 x 21 | 80 | N | between the hot and the cold separator |
| D-402 cold separator, T-401 absorber | 68, 61 | N | A-401; its gas goes to T-401 |
| D-403, D-404 flash drums | 53, 46 | N | the end of the high-pressure section |
| The product columns' plot, 30 x 32 | 26 | N | kept free; D-405, A-402, D-406, P-402 and P-403 stand in it until the columns come |
| K-401 recycle compressor | 65 | S | across from T-401 |
| K-404, K-403, K-402 make-up | 82, 97, 113 | S | towards K-401 stage by stage; 22 from H-401 |
| A-405, A-404, A-403 | 82, 97, 112 | S, outer | each behind its frame |

**On the unit rack at 5:** feed, charge, rich and lean solvent, both sour waters, wash water, fuel oil, distillate. **At 7:** make-up, purge, treat gas to E-402,
the two quench lines and the gas between the reactors, flash gas, off gas, relief, fuel gas, steam.
**Not on it:** the heater, both reactors, E-402, E-401, D-401 and D-401's oil to D-403.
The quench lines are 60 to 70 long: they carry cold gas and are the loops' own lines, so their volume is part of the control's answer *(for the run, not known)*.

### U-500, hydrocracker on one loop: west side, north end; box 165 x 81; rack from d 0 to 146

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| H-501, R-501 | 156 | N, 32 and 9 off the centre | far corner; the treating stage |
| R-502, H-502 | 156 | S, 8 and 32 off the centre | far corner; the cracking stage |
| P-501 charge pump | 139 | N edge | E-501 |
| E-501, E-504 | 135, 128 | N | R-501's effluent: oil, then hydrogen |
| E-502, E-506 | 120, 114 | N | R-502's effluent: hydrogen, then T-501's feed |
| P-503 wash pump | 110 | N edge | the wash enters the joined effluent ahead of A-501 |
| A-501, about 18 x 16 | 98 | N | takes both effluents; it grows with the next sizing |
| D-501, T-502 | 83, 76 | N | the one cold separator and the one absorber |
| D-504 low-pressure drum | 68 | N | takes D-501's oil |
| H-503 column heater, 11 x 11 | 46 | N, 28 off the centre | 15 from all but T-501, which it feeds |
| T-501 with its own items, on a skirt of 10 | 16 | N | by the main rack: five products leave there |
| P-502 recycle oil pump | 34 | S edge | T-501's bottoms fall to it; no high point in its suction |
| K-501 recycle compressor | 74 | S | across from T-502 |
| K-505, K-504, K-503 make-up | 92, 109, 126 | S | towards K-501 stage by stage; 22 from H-502 |
| A-505, A-504, A-503 | 92, 109, 126 | S, outer | each behind its frame |

**On the unit rack at 5:** feed, charge, recycle oil to H-502, D-504's oil to E-506, rich and lean solvent, sour and wash water, naphtha, jet, diesel, bleed, column water.
**At 7:** make-up, purge, treat gas to E-502 and E-504, both quench lines, flash gas, off gas, relief, the three fuel lines, steam.
**Not on it:** the heaters, both reactors, the four exchangers, A-501, D-501, and H-503 to T-501.
R-502's effluent crosses the rack's end to E-502 on the ground side of the pipes, some 40 long: the longest hot line of the unit. The other choice, E-502 and E-506 in the south row,
puts them between the reactors and the compressors and moves the make-up train 25 inward.

### U-600, amine regeneration: east side, middle; box 70 x 61; rack from d 0 to 72

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| D-601 rich flash drum | 20 | N | the rich header comes in here |
| E-601 lean and rich exchanger | 28 | N | between the drum and T-601 |
| T-601 with kettle, condenser, receiver, reflux pump | 52 | N | the far end: its acid gas leaves at the east edge, the sulfur plant's side |
| A-601 lean cooler, 5 x 11 | 46 | S | takes the lean solvent behind E-601, back towards the pumps |
| D-602 surge drum | 36 | S | under A-601's outlet; the make-up solution and water join ahead of it |
| P-602, P-603, P-604 lean pumps | 29, 22, 14 | S edge | beside D-602, towards the main rack; the largest nearest the drum when it is laid |

**On the unit rack at 5:** rich and lean solvent, skimmed oil, condensate, both make-ups. **At 7:** acid gas, flash gas, steam, nitrogen, vent.

### U-700, sour water stripper: east side, south end; box 66 x 61; rack from d 0 to 68

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| P-701 feed pump | 12 | N edge | D-701 |
| D-701 sour water drum | 18 | N | the four waters come in here |
| E-701 exchanger | 26 | N | between the drum and T-701 |
| T-701 with kettle, condenser, receiver, reflux pump | 48 | N | the far end: its sour gas leaves at the east edge, beside U-600's acid gas |
| A-701 wash water cooler, 3 x 11 | 40 | S | takes E-701's stripped water back towards the pump |
| D-702 wash water drum | 30 | S | under A-701's outlet |
| P-702 wash pump | 24 | S edge | D-702; its header goes out to the main rack |

**On the unit rack at 5:** sour water, wash water, stripped water, stored water, soft water, condensate. **At 7:** sour gas, drum gas, steam, nitrogen, vent.

### U-800, hydrogen: east side, north end; box 26 x 32; rack from d 0 to 30

| Item | d | Row | Stands next to, and why |
|---|---|---|---|
| X-801 adsorbers with their valve rack, 7 x 24 | 18 | N, square to the rack | the only item; its adsorbent's side to the outer road |

**Battery limit:** the header out, the import with its marked check valve, the purges in; raw gas and tail gas at the far end, on the east edge.
**On the unit rack at 7:** all five. It stands across from U-500, the largest taker; U-400 is next on the same rack.

### The order as code (2026-12-29, unbuilt)

`UnitPlan` takes each unit's order and works the places out of the sizes and the distances above; `UnitPlans` holds the six orders, `RefineryPlot` the plot. No
coordinate is typed, so a unit sized again moves by itself. The `d` in the tables above are the notes' first places. The same rules in a script, on
today's sizes with 6 blocks allowed for a compressor's shaft and motor *(computed; the Java has not run)*: U-500 183 x 97, U-400 145 x 79, U-300 115 x 73, U-600 68 x 63,
U-700 67 x 63, U-800 25 x 43; the west side 289 long, the east 209 (with the columns' real ground, section 10). The distances hold with every piece up to 3 blocks larger.

- The notes had left out the motors: they make each compressor's place longer, and U-500's rack 157 instead of 146.
- H-502 stands 46 off the centre, not 32: 15 from A-503 behind K-503.
- The reactors stand one line farther out where a compressor beside the rack's end needs its 7.
- The cross road between U-500 and U-400 ends at the west corridor road: U-600's rack comes in at the same place across the main rack. The other three go under it.

### What these notes do not settle

- The rigs' vertical places: the coolers must stay over their separators and the kettles over their columns' bottoms, as they are now.
- Line lengths, and with them pump heads and bores: Size all once the coordinates are written.
- Whether a station's cable reaches the south end in time: every free cell nearer than the socket is searched (section 7).
- Order of building, as L3 has it: U-800, then U-700 and U-600, then U-300, U-400, U-500.

## 9. The control room and the screens (2026-12-29, the owner's two words; unbuilt)

**The big screen is in the mod** *(read)*: the display wall, a rectangle of `display_panel` blocks, at least 2 x 1 and at most 16 x 10 panels (`WallShapes`). It shows the page its linked
Control station shows, at 128 px a panel, while the station's data bus reaches it.

**The plot**, 36 x 20, rows from its north edge (`RefineryPlot`):

| Row | What |
|---|---|
| 0 to 2 | clear; the signal cables come down here |
| 3 | three big screens to the south, 11 x 6 panels each, 1 apart: U-300, U-400, U-500. Their lowest row is 5 up, so an operator 8.5 m away sees all of it over the monitor *(computed by `ControlYard`'s rule)* |
| 11 | the six stations with their alarm boxes: U-300, U-400 and U-500 before their screens, U-600, U-700 and U-800 beside them |
| 16 | the six process simulators, their screens to the operators |
| 17 to 19 | clear; the spawn is one block south |

**The cables hold that far.** A cable has no length limit and no loss *(read)*. What would not hold is one search from the room to a unit's far end. So each unit has a trunk, a cable
laid along known cells: from its own ground on its rack's upper tier, over the main rack, down into the room. The unit's cable and the station's join its two ends, each searched in
its own box. The six trunks lie side by side on top of the main rack's upper tier; a tier of its own at 10 would be some 2,200 more bays and carry nothing else.

**L7, one arrangement a unit for both screens** (built 2026-12-29; the numbers of this part are the plan's, what was built stands under section 14). `UnitSheet` gives each tag a cell of 84 x 70 design px, at most 10 columns by 5 rows.

- What the glass holds *(read from the frames)*: a station's is the window less 40 by 99, the simulator's the window less 22 by 166 to 206 (its palette takes the rest).

| Window, GUI px | Station, design px at size 1 | Whole unit (840 x 350) there | Simulator | Whole unit there |
|---|---|---|---|---|
| 480 x 270 (1080p at scale 4) | 440 x 171 | at half size, the least that shows more than dots for readings | 458 x 104 | at 0.3: symbols only |
| 640 x 360 (1080p at scale 3) | 600 x 261 | at 0.7 | 618 x 176 | at 0.5 |
| 960 x 540 (1080p at scale 2) | 920 x 441 | at full size | 938 x 334 | at 0.95 |

- Today each block's place on the simulator's sheet is typed beside its settings (`HydroUnitSheets`, `Sheet.unit(tag, type, x, y, settings)`) and saved in the stored case. The station's tiles
  are the plot at 12 px a block (`YardKit.arrange`). L7 makes both read `UnitSheet`; the cases are then made again, and a test holds every number.
- A column with its condenser, receiver, reflux pump and reboiler is one tile on a station *(read: `PlantSources.sheet`)*. A motor has no tile on either screen *(read: `PlantKinds.structure`; corrected 2026-12-29, this said
  it had one)*, so the sheets have no cells for motors.

**The three small units' sheets** (unbuilt): U-600 and U-700 read alike, the solvent or water to the column in the top row, what comes back from it in the third, each exchanger over its cooler,
the pumps' motors below them; 9 and 6 columns, 4 rows. U-800 is one row of 3.

## 10. L3 for U-800, U-700 and U-600 (2026-12-29, unbuilt)

Each of the three rigs can now be built beside its rack (`HydrogenRig.racked`, `SourWaterRig.racked`, `TreatingRig.racked`) from its plan in `UnitPlans`. **The world still builds the row**, from
the same rigs, until all six stand by their racks and L4's lines are written: the row's lines between the units cannot reach ends on the battery limits. The row's coordinates go then.

- **A column with its own items takes more ground than the notes gave it** *(read from the rigs' logs)*: U-600's 34 x 22, U-700's 30 x 21, with 4 blocks round them for the runs out, against the
  28 x 28 noted. The plans hold the real ground, and a test asks the rigs' own layouts. U-500 is then 183 long.
- **What looks to the rack:** a pump's suction, a cooler's inlet, a drum's liquid outlet, the adsorbers' headers. An exchanger's channel looks away from it. A pump stands 2 off the rack, not 1:
  its nozzles' straight run would end in a leg.
- **Which lines ride:** a line whose ends lie more than 12 apart along the rack, two spans between legs. Shorter ones run beside it or under it. Section 3 says "longer than 6"; for a line of 7 to 12
  the way up to the rack and down again is longer than the line. Pump suctions never ride: no high point.
- **Tees need ground**, as a lane takes none: 6 blocks are kept beside D-602 and D-702. By the rack P-602's and P-604's spillbacks join P-603's, which goes back to D-602 alone.
- **U-800's tail gas** (0.6 m, the widest line) leaves straight out behind the set, 3 pipes to the unit's north edge, and does not ride the rack to the far end as section 8 has it.
- **Acid gas and sour gas** now leave by the rack to the far end; until now each went into a void over its receiver.

| Unit | At the battery limit | Past the rack's far end |
|---|---|---|
| U-800 | header, import with its check valve, purges | raw gas |
| U-700 | sour water, stored water, D-701's gas and nitrogen; wash water, stripped water left over, soft water, D-702's vent and nitrogen | steam, condensate, sour gas |
| U-600 | rich solvent, skimmed oil, flash gas and its nitrogen; the three lean lines | steam, condensate, acid gas, D-602's vent and nitrogen, both make-ups |

**To see it build:** `runReviewWorldServer`'s batches `review-rack-u800`, `review-rack-u700`, `review-rack-u600` (`RackReviewWorld`): each unit alone, joined and cabled, nothing set.

## 11. L4, the lines between the units, and U-300 beside its rack (2026-12-29, unbuilt)

**`RackLines`** lays the six services on the main rack: liquids on its lower tier (rich and lean solvent, sour water, wash water), gases on its upper one (make-up hydrogen, purges). It is not called yet:
the world switches from the row when all six units stand beside their racks (`HydroUnitRig.on` gives a unit its place on the plot).

- **The station** of each line stands on the ground at its unit's battery limit, six pipes from the unit's end to the road: the check valve first, then the flowmeter. U-400's second sour water ends on the
  first's station.
- **Each header is one line** from the unit farthest from its home, at the header's bore; the others end on it. Lean solvent has a line of its own to each unit.
- **The tees of different units stand on the ground under the main rack, not at the battery limits.** The end of a unit's rack takes four lines a tier (two columns each, so that the pipes past the end keep a
  block between them). A header from limit to limit passes that end twice at each unit on its way: U-400 would need seven liquid lines there. With the tee under the main rack it needs four, and so does every other unit.
- **No line comes down over a road**, and none is laid lower than 5 over one.

Checked with the Python mirror of the rack's lanes (`lanes.py`, on the mirror's plot) *(computed; the Java has not run)*: every line finds its lanes, also with every piece up to 3 blocks larger; 87 % of the main
rack's lower tier and 92 % of its upper one stay empty. It found one fault in `PipeRack`, corrected: a line could come onto a rack within a block of the end it leaves by.

**Step 8 is this list:** the twenty check valves to mark as unit boundaries. `RackLines.boundary` is the one place in the code where the mark goes; it now only lists them.

| Service | Where, each at the unit's battery limit | Valves |
|---|---|---|
| Make-up hydrogen | U-300, U-400, U-500 | 3 |
| Purge | U-300, U-400, U-500 | 3 |
| Lean solvent | U-300, U-400, U-500 | 3 |
| Rich solvent | U-300, U-400, U-500 | 3 |
| Sour water | U-300, U-400 (two: D-402's and the overhead water), U-500 | 4 |
| Wash water | U-300, U-400, U-500 | 3 |
| Hydrogen import | U-800's own check valve V-801 | 1 |

The wash pumps' and the make-up trains' own check valves stay unmarked. Acid gas and sour gas join no header: each ends at its unit's far edge.

**U-300 beside its rack** (`HydroDieselRig.racked`, review batch `review-rack-u300`): all its ends stand at the battery limit, the solvent, the stripper's gas and the fuel north of the rack, the rest south of it. By
the rack go the feed, the wash and sour water, the solvent, the flashed oil and the stripper's feed on the lower tier; the make-up, the treat gas to E-302, the purge, the relief, the flash gas and the fuel on the upper.
The hot train runs nozzle to nozzle. The stripper's gas and the diesel now go to the limit; its naphtha, its water and its steam still have their ends beside the column.

## 12. The racks' widths follow from their lines (2026-12-29, unbuilt; replaces every width given above)

A rack is as narrow as takes all its lines with a fifth of each tier empty at its fullest place, the main rack not under 6 and a unit's not under 4. `UnitPlan.narrowest` and `RefineryPlot.narrowest` lay the lines
on a rack of each width in turn; the lines are written down by unit in `UnitPlans`. A line that rides a unit's rack and is not written there stops the build.

**What asked for wide racks was their ends, not their load.** Two pipes past a rack's end keep a block between them, so an end takes a line in every second bay: four lines a tier asked for seven bays. That
held at the corridor (four liquids at U-300, U-400, U-500 and U-600) and at the far end (four gases at U-600; four gases to the reactors and heaters at U-400 and U-500). Now a line that finds the end taken
comes off the rack beside it, at the nearest station, and never on the far side of a road.

Computed with the Python copy (`widths.py`, `lanes.py`); the Java has not run. A bay has four positions a tier.

| Rack | Fullest place, lower / upper tier, positions | Width with the ends as they were | Width now | Fill, lower / upper | Unit's ground, before | now |
|---|---|---|---|---|---|---|
| Main | 5 / 3 | | 6 (floor) | 21 % / 13 % | | |
| U-300 | 8 / 5 | 7 | 4 (floor) | 50 % / 31 % | 115 x 73 | 115 x 69 |
| U-400 | 13 / 10 | 7 | 5 | 65 % / 50 % | 145 x 79 | 145 x 76 |
| U-500 | 13 / 11 | 7 | 5 | 65 % / 55 % | 183 x 97 | 183 x 94 |
| U-600 | 6 / 5 | 7 | 4 (floor) | 38 % / 31 % | 68 x 63 | 68 x 59 |
| U-700 | 4 / 2 | 4 | 4 (floor) | 25 % / 13 % | 67 x 63 | 67 x 59 |
| U-800 | 0 / 3 | 4 | 4 (floor) | 0 % / 19 % | 25 x 43 | 25 x 39 |

- U-400's and U-500's lines are those of their rigs in the row, at the old sizes, with U-400's product columns as one place; their widths come again with their sizes.
- The widths stay the same with every piece up to 3 blocks larger.
- The corridor keeps its 36 and its roads their places. A unit's rack reaches two blocks farther, to a block short of the narrower main rack.
- The tees under the main rack stand in its columns 1 and 4: hydrogen, purge north of a unit's centre line, sour and wash water south of it, the rich solvent 10 south. No crossing road comes within 13 of a unit's
  centre line there.

## 13. Narrow racks with their lines piled tier on tier (owner, 2026-12-29; the main rack 3 bays wide by the main thread's pick; built 2026-12-29)

The owner: "rack needs to pile up". A unit's rack is 3 bays wide; over 6 tiers it would get one bay more, and none does. The main rack is worked at 2, 3 and 4 bays, for the main thread to pick. All figures are the
Python copy's (`tiers.py`, `mainrack.py`, `section.py`); a bay has four positions a tier.

**The tiers stand 2 apart: one empty level between two.** A line comes on or off through that level, from the side to its own bay. At a pitch of 1 it could only leave sideways through its own tier, and a line in
an outer bay would shut in those behind it.

| Unit rack, 3 bays | Tiers, bottom to top: height, fullest place, what it carries | Top tier / cable | Unit's ground, section 12 -> now |
|---|---|---|---|
| U-300 | **5** liquids 8 of 12 (67 %): feed, flashed oil, stripper feed, lean, rich, sour and wash water. **7** gases 6 of 12 (50 %): make-up and its stages, treat gas, quench, fuel, flash gas, relief, purge | 7 / 8 | 115x69 -> 115x68 |
| U-400 | **5** liquids 5 of 12 (42 %): hot oil to D-403, feed, rich, fuel oil, cold flash oil, distillate. **7** liquids 5 of 12 (42 %): hot flash oil, lean, wash water, cold oil, sour water, overhead water. **9** gases 5 of 12 (42 %): steam, treat gas, make-up, off gas, quenches, interstage hydrogen. **11** gases 5 of 12 (42 %): make-up stages and spillback, fuel, relief, flash gas, purge | 11 / 12 | 145x76 -> 145x74 |
| U-500 | **5** liquids 5 of 12 (42 %): feed, unconverted oil, product oil, recycle oil, diesel. **7** liquids 5 of 12 (42 %): jet, rich, lean, wash water, sour water. **9** gases 6 of 12 (50 %): treat gas, make-up and spillback, quench R-501, fuel H-503, relief, off gas, flash gas. **11** gases 5 of 12 (42 %): hydrogen to E-504, a make-up stage, fuel H-501 and H-502, quench R-502, purge | 11 / 12 | 183x94 -> 183x92 |
| U-600 | **5** liquids 6 of 12 (50 %): condensate, lean, rich to T-601, solution, lean x 3, rich, water. **7** gases 5 of 12 (42 %): steam, acid gas, vent, nitrogen | 7 / 8 | 68x59 -> 68x58 |
| U-700 | **5** liquids 4 of 12 (33 %): condensate, stripped water, sour water, wash water, soft water. **7** gases 2 of 12 (17 %): steam, sour gas | 7 / 8 | 67x59 -> 67x58 |
| U-800 | **5** gases 3 of 12 (25 %): raw hydrogen, header, purges | 5 / 6 | 25x39 -> 25x38 |

| Main rack | Tier at 6, liquids: lean x 3, rich, sour water, wash water | Tier at 8, gases: make-up hydrogen, purges | Cables on top | Ways of the 18 lines between the units |
|---|---|---|---|---|
| 2 bays | 6 of 8 (75 %) | 3 of 8 (38 %) | three layers of 2, at 9, 10 and 11 | all found, in the first order |
| **3 bays (proposed)** | 6 of 12 (50 %) | 3 of 12 (25 %) | two layers of 3, at 9 and 10 | all found, in the first order |
| 4 bays | 6 of 16 (38 %) | 3 of 16 (19 %) | 4 at 9, 2 at 10 | one of 18 (wash water to U-400) not found in 40 orders |

```
MAIN RACK at its fullest place, beside U-600; one [....] is one bay with its four positions, c a signal cable

        2 bays                 3 bays                      4 bays

11      c    c
10      c    c                 c    c    c                 c    c
 9      c    c                 c    c    c                 c    c    c    c
 8    [HHP.|....]            [HHP.|....|....]            [HHP.|....|....|....]     gases
 7
 6    [LLLR|SW..]            [LLLR|SW..|....]            [LLLR|SW..|....|....]     liquids
 5     |       |              |            |              |                 |
 4     |       |              |            |              |                 |
 3     | clear |              |   clear    |              |      clear      |
 2     |       |              |            |              |                 |
 1     |       |              |            |              |                 |
 0   ==+=======+==          ==+============+==          ==+=================+==

H make-up hydrogen (two positions)   P purges   L lean solvent   R rich solvent   S sour water   W wash water


U-500'S RACK at its fullest place, 10 blocks out from the battery limit; 3 bays

12         c                 signal cable
11   [FP..|....|F...]        gases     F fuel gas   P purge
10
 9   [MMFR|OG..|....]        gases     M make-up (two positions)   F fuel gas   R relief   O off gas   G flash gas
 8
 7   [JRLW|S...|....]        liquids   J jet   R rich   L lean   W wash water   S sour water
 6
 5   [EEUU|D...|....]        liquids   E feed   U unconverted oil (two each)   D diesel
 4    |            |
 3    |            |
 2    |   clear    |
 1    |            |
 0  ==+============+==
```

- **The main rack's first tier stands at 6, not 5:** a line comes onto the lowest tier from the level under it, which at 5 would lie in the clear room.
- **As the Java has it** (`RackTiers`, `PipeRack`): U-400 comes to 3 tiers and U-500 to 4 at the present sizes. A rack west of a main rack 3 bays wide reaches a block farther than one east of it, which the table above did
  not count, and a line that falls up to 4 short of riding has a lane kept.
- **U-400 and U-500 are on the edge between 3 and 4 tiers.** They have 4 beside a main rack of 3 or 4 bays and 3 beside one of 2, where their own racks reach a block farther; with larger pieces U-400 comes to 3 or 4, U-500 to 4.
  Their new sizes decide it.
- **A rack's end** takes two lines a tier, and two more come off beside it. That asks for no further tier or bay anywhere.
- **The tees stand on the ground beside the main rack**, on their units' side, 2 and 4 blocks off it: gases 6 north of a unit's centre line, sour and wash water 6 south, the rich solvent 12 south. Crossing roads
  keep 15 off a unit's centre line there. With the tees under a rack of 4 bays the lines found their ways only in another order.
- **Cables lie on each other without joining:** a cable has only the joints it is laid with (read in `CableConnections` and `YardKit`).
- **The ground under the racks is kept free:** 0 to 3 under a unit's rack, 0 to 4 under the main rack. A line that crosses a unit's rack does so at 4 or higher. With that and no way rising over its two ends, the lines
  between the units find their ways in some orders only *(computed)*. `RackLines` finds all the ways first, laying nothing; a line that finds none goes first in the next of up to 12 turns.
- **The six signal cables:** the west units' on top of the main rack, the east units' on top of those, which come down into the control room two blocks farther on.

- **As built (2026-12-29):** U-800, U-700, U-600 and U-300 stand and join beside their racks, each in its review batch *(measured)*. What that took:
  - a line keeps the lane, stations and rack end its tiers were worked out with, so the order of laying no longer matters; it takes a nearer free place where there is one;
  - the lines that come over the corridor are seated first, since their units' limits lie at the rack's end;
  - a line comes onto the lowest tier straight across under the rack, and tries the next station, up to 16, where the way to one is blocked;
  - a unit keeps free where the lines between the units will come on its rack and up to its open ends.

## 14. The world on its plot, and the stations' sheets (built 2026-12-29 with four units)

- **L2 is written beside the row** (`RefineryWorld`): the roads, each unit beside its rack, the main rack with the lines, the control room with six stations, three big screens and six simulators. The spawn is at the
  south edge and the player looks north. Today it builds the four units that have a rig by the rack; U-400's and U-500's places stay empty.
- **The switch, once those two stand:** `ReactionTestWorld.started` calls `RefineryWorld.build`, turns the spawn to the north and lets the lines' chunks go with the last unit's. Then the row goes: `bases`, `ground`,
  `simulator`, `behind`, `TreatingLines`, `HydrogenLines`, `SourWaterLines`, `UnitLines` and their tests (L6).
- **A big screen** joins its station's cable and is paired with it: U-300, U-400 and U-500.
- **L7, one arrangement for both screens** (built 2026-12-29): the simulator's flowsheets take their places from `UnitSheet` as the stations' tiles do (`HydroUnitSheets.Sheet`); no place is typed beside a block's
  settings any more. The six stored cases are made again with their pieces moved and their results kept byte for byte. `UnitSheetTest` holds each stored place to its cell.
- **The cells were arranged again, up to 15 columns by 10 rows.** The first ones gave a column one cell. Its drawing holds its condenser and its drums: 202 x 336 px (3 cells by 5), 202 x 372 over a kettle (3 by 6), an
  absorber 160 x 314 (2 by 5). So 12 pairs of pieces overlapped in the first cells, and 21 in the typed places; now none does, and no name lies on a piece *(measured; the test holds both)*.

| Unit | Pieces | Whole sheet in the simulator, px: typed places | first cells | as built |
|---|---|---|---|---|
| U-300 | 22 | 1080 x 607 | 1176 x 597 | 1458 x 426 |
| U-400 | 37 | 1264 x 997 | 1110 x 667 | 1336 x 737 |
| U-500 | 31 | 1664 x 969 | 1170 x 569 | 1446 x 521 |
| U-600 | 10 | 676 x 420 | 968 x 420 | 1119 x 420 |
| U-700 | 8 | 661 x 420 | 687 x 420 | 855 x 420 |
| U-800 | 3 | 528 x 105 | 540 x 98 | 540 x 98 |

- A big screen of 11 by 6 panels is 1408 x 768 px, so it shows each unit whole at 0.96 of full size or more.
- **Not cured by a cell:** a station places a tee by itself, at the middle of its neighbours. On U-800's the tees' names cover X-801; on U-700's STRIPPED WATER lies on P-702, on U-500's UNCONVERTED OIL on T-502
  *(seen on renders of the stored sheets drawn as plants)*. Names of ports 14 px apart touch, as on U-800 and at a reboiler. Whether a built station shows them so is to be seen in the world.
- **To see them:** `tools/heat-gui-renders/`, `-Donly=test-world` of `SimulatorRender` and of `ControlPrototypes`.
- **To see it build:** `runReviewWorldServer`'s batch `review-refinery`: the four units on their plot, joined and cabled, nothing set.
- **As built (2026-12-29):** the batch passes with U-300, U-600, U-700 and U-800: all six lines between them lie, seven marked check valves stand at the limits, and every socket of the four stations is bound *(measured)*.
  Nothing runs in it: no unit was started there, and U-400's and U-500's lines are not in it.
- **Every piece that has a tile has a cell** on the sheets of U-300, U-600, U-700 and U-800 *(read)*. The log named the columns' condensers, receivers, reflux pumps, reboilers and motors as without one; it leaves them out now.
- **A plan from above** of a built world: `tools/world-from-above/`.

## 15. U-400 and U-500 beside their racks, and their sheets (2026-12-29, unbuilt)

- **U-400** (`HydroResidueRig.racked`, review batch `review-rack-u400`): every place from `UnitPlans.residue`. Its product section (D-405, A-402, D-406, P-402, P-403) stands on the ground kept for the two product
  columns, by the same rules as a row: the pumps nearest to the limit, D-406 with A-402 over and behind it, D-405 with 6 free for the two oils' tees. That ground is 30 x 32 or more, as its pieces ask. When the
  columns come it takes them instead.
- **U-500** (`HydroCrackerLoopRig.racked`): takes its sizes and its stored case as arguments, so it waits for both; the world has no unit of it before the swap. T-501's off gas, jet and diesel leave at the battery
  limit by the rack; its naphtha and its water stay at its receiver, as U-300's do.
- **What follows from the sizes:** places, ground, tiers, bores, the feet of the pumps and compressors with their motors. **What is still typed for the old sizes:** in `HydroResidueRig` K-401's motor and base speed, the
  drives' volumes, the bypass's bore and marks, the hydrogen's marks, the drums' levels. They are redone with the new stored case.
- **U-400 cannot be built before it is sized again**, in the row or by the rack: its sizes have no bore for the lines between its reactors *(read)*. `review-refinery` fails on it until then.
- **The ends at the battery limit:** north the solvent, the products and the fuel of the column's heater; south the rest, liquids nearer to the rack. U-400's two sour waters stand side by side, as the second ends on the
  first one's line between the units.
- **The sheets** (`UnitSheet.residue`, `UnitSheet.cracker`): U-400's 38 pieces and U-500's 30, each in a grid of 10 by 5. U-400: train in the third row, make-up and gas loop over it, the bypass and the let-downs under
  it, the product section along the bottom. U-500: the treating stage over the cracking stage, one gas loop over both, T-501 at the right edge. A new size moves neither; U-400's product columns will change its bottom row.
- **The world on its plot, built whole** *(measured, `review-refinery`, 2026-12-29 23:08)*: six units, 19 lines on the racks (all found in the ninth order), twenty check valves marked unit boundaries, six stations cabled with no socket unbound.
  A west unit's rack counted its legs from its far end while its lines' places were given counting from the limit, so a kept place could come on at a leg: the legs now stand where that count has them. A line keeps off its own cells laid before.
  Nothing ran in it: the settings were not put in.
- **The player's world is this plot** (`ReactionTestWorld.started`). The row is gone with its code and its tests. U-300, U-600, U-700 and U-800 still can stand alone without a rack, for their game tests.
- **To be seen at the first run:** whether three quench lines and the make-up find clear pipe for their tees on U-400's treat gas line, and three on U-500's; no tee stands on a rack.
