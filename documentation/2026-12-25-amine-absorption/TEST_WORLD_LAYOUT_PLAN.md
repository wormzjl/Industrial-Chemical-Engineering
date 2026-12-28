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
