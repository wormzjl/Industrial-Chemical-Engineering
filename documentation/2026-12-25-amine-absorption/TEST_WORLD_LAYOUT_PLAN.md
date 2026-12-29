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
| Corridor of the main rack | 36 wide between the unit boxes: 4 clear, road 6, 3 clear, rack 10, 3 clear, road 6, 4 clear | rules 3, 4 |
| West side, north to south | U-500, U-400, U-300: the three hydroprocessing units, each long from west to east | |
| East side, north to south | U-800, U-600, U-700: across the rack from the units they serve | rule 17 |
| Between two units of a side | 20, with a cross road of 6 in the middle, under the main rack | rules 3, 4 |
| Outer road | 6 wide round the whole block, 4 off the unit boxes | rule 3 |
| Spawn and the control stations | A row at the south end of the corridor, 30 south of the last unit | rule 19 |
| Main rack | 10 wide, bents every 6, tiers at 6 and 8 over the ground, a third at 10 for cables; 5 clear below | rule 13 |
| Unit rack | 8 wide, bents every 6, tiers at 5 and 7, in the unit's centre line, from its far end to the main rack | rules 6, 13 |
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
    there in one row, and its line runs on the unit rack. No common utility header is added: one would join networks.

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

- Turning or mirroring a rig by a transform; a second main rack; a roof over the compressors or a control building.
- Common headers for steam, nitrogen, fuel gas or relief: each joins networks; a relief header belongs to the pressure-relief
  package the owner deferred (2026-11-24).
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

### What these notes do not settle

- The rigs' vertical places: the coolers must stay over their separators and the kettles over their columns' bottoms, as they are now.
- Line lengths, and with them pump heads and bores: Size all once the coordinates are written.
- Whether a station's cable reaches the south end in time: every free cell nearer than the socket is searched (section 7).
- Order of building, as L3 has it: U-800, then U-700 and U-600, then U-300, U-400, U-500.
