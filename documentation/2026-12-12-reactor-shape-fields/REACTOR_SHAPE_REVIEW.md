# Reactor shape fields: review (package W1)

Plan: [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 6. The main thread's brief changed some rows: the pilot sizes stay off, one `Zones` record serves both looks, one call site for the pilot look, no field for inert packing, and the golden lines listed below.

## 1. Expected behaviour

A trickle-bed reactor is a vertical shell. From the top tangent line down it holds:
- a top zone (the inlet diffuser and the distributor tray), `0.8 + 0.1 D`;
- the catalyst zones;
- a distributor between each two zones.

A distributor that injects cold hydrogen quench takes a quench zone of `1 + 0.1 D`. One that only redistributes the liquid takes 0.4 m: a tray and its vapour space. The tangent length is the sum of these.

The quench header feeds one riser per injecting distributor, entering at the middle of its zone. Each riser has a control valve over a platform 1.2 m under the injection. A distributor that does not inject has no riser and no platform.

One deck serves close injections (the main thread's rule A, 2026-12-12). Stated zones can put injections 1.5 m apart, where a deck under each would leave 1 m of headroom. The wanted decks (1.2 m under each injection, floored) are taken rising: the lowest is kept, and each next one joins the last kept deck when it is less than 2 m over it, else it is kept (5, 6, 7 gives 5 and 7; 5, 6, 8 gives 5 and 8). `offTangent` then moves a deck off the skirt top as before. Each riser's valve stands 0.8 m over the deck its injection ended with; two valves may share a ring, each on its own riser, the riser running on from its valve to its injection. `Platforms` holds which deck each valve belongs to (`valves`) and the decks that carry valves (`decks`, full rings), so the pilot frame's floors read the same answer.

- Why the decks stay 2 m apart after `offTangent`: it moves a deck down only onto `skirt − 1` when the deck under it is below that, and the lowest wanted deck is at least `skirt − 1` (the lowest zone is 0.5 m and its quench zone 0.2 m half at least), so there is no deck at `skirt − 2`; it never moves one up (that needs a kept deck at `skirt − 1` under one at the skirt top, 1 m apart, which the merge forbids).
- Computed beds' injections are 3.3 m apart or more, and none of their wanted decks is on the skirt top, under grade or at the top deck (every size, bed count and skirt from the least to 16 m, checked by the same expressions): nothing merges or moves, so the earlier finding the main thread asked about does not exist.
- Worked cases on their least support (below), four 0.5 m zones, every distributor injecting: 1 m on 5 m (from 3), decks 4, 6, 8, one valve each; 5 m, wanted 6, 8, 10, the 6 on the skirt top moved to 5 with its valve; 4.5 m, wanted 5, 6, 8, the 6 joins the 5, which moves to 4, two valves on it; 3 m with zones 0.5, 0.5, 0.8, 0.5 on 5 m (from 4), wanted 4, 7, 8, the 8 joins the 7.

A stated reactor's least support (the main thread's rule, 2026-12-12) is the smallest skirt, not under the computed least, at which its lowest valve deck stands 3.3 m up or higher: the port row (1.5 m) and the quench header's two clearances, 0.9 m over the row and 0.9 m under the first deck (`HEADER_OVER_PORT`, `HEADER_UNDER_DECK`, read by both the header's height and the rule). A wanted level rises a metre with each metre of skirt. A reactor with no injecting distributor has no valve deck, and the rule does not apply.

- Measured on the 1 m reactor of four 0.5 m zones on its 3 m skirt (a scratch probe, not kept): the effluent's pipe block (x 2 to 3, y 1 to 2, z 0 to 1) held 8 facets, all steelwork, of one knee-braced bracket of the 2 m ring deck at the front, laid round the skirt by `HydroprocessingParts.access` (`ringAccess` of the rings under the tangent): a radial beam at y 1.913 to 2.007, x 2.29 to 2.50, z 0.43 to 1.94, under the deck plate (2.000 to 2.125), and its knee brace from the skirt at y 1.373 up to 1.957, z 0.975 to 1.95. No ladder, nozzle, riser or valve reached the block.
- The quench header (t −0.976 to 0.060 rad, y 2.35 to 2.45, radius 0.78 to 0.98) lay inside that deck's arc (t 3.808 to 8.759) on its walkway, 0.275 m over its surface.
- On its least support, 5 m: decks 4, 6, 8, valves 8, 6, 4, the header at 3.1 m, 1.025 m under the 4.125 m surface, the lowest bracket ending about 3.37 m up.
- Sweep (every size and bed count, zones of 0.5, 1, 1.5, 2, 2.5, 3, 4, 5 and 7 m, every quench mask): 500,175 reactors; the skirt rises 0 m for 443,583, 1 m for 28,296 and 2 m for 28,296 (the largest first at 1 m × 2, zones 0.5 and 0.5: 3 to 5 m); none past the largest skirt; 66,420 have no valve deck.
- Computed reactors: 464 sizes, bed counts and skirts; the lowest valve deck is 4 m (1 m × 2 on 3 m); none under 3.3 m, so their least support is unchanged.
- A shape whose skirt is under its least support is refused by the support check, naming the least. On load, saved zones on too low a skirt are dropped with a repair line, as another refused field; no zone is refused in the constructor, and no deck is moved or cut.

A thermowell bundle reads the bed temperature. Without stated points there are three per zone: top, middle and bottom. With stated points they stand at the stated heights.

A zone's catalyst is its height times the shell's cross-section. Inert layers above and under the beds count neither in a zone's height nor in the tangent length (plan T14, T15).

Worked case (the new golden line): 3 m, three zones of 3.5, 4.5 and 6 m, the top distributor redistributing only.

- Tangent length: 1.1 + 14 + 0.4 + 1.3 = 16.8 m, against 17.5 m for three computed 4.6 m beds.
- Zones, above the bottom tangent line: 15.7 to 12.2 m, 11.8 to 7.3 m, and 6 to 0 m.
- One riser, at 6.65 m, with one platform under it.
- Catalyst: 24.7, 31.8 and 42.4 m³.

## 2. Fields (shape fields 21)

| Field | Unit, range | Default (absent) | Check |
|---|---|---|---|
| `zoneHeights` | m, top zone first, 0.5 to 7 each | empty: each bed `bed(D)` | one per bed (`tangentLength` is the bed count) |
| `thermowells` | m above the bottom tangent line, at most 12 | empty: three a zone | each 0 to the tangent length the zones give |
| `quenchMask` | int, bit i set when the distributor under zone i + 1 injects | 7 (`ALL_QUENCH`) | 0 to 7; every bit past the last distributor set, so one reactor has one mask |

Only a trickle bed states these fields; any other kind gets `IllegalArgumentException`.

The shell tag writes `ZoneHeights`, `Thermowells` (both lists of doubles) and `QuenchMask` only when stated. It reads them in the order the checks need: zones, then the mask, then the thermowells. A damaged, out-of-range or misplaced field is dropped with a named repair line, and the rest is kept. The checks run before the shape is made, so a refused field never leaves the shell unbound.

## 3. Sizes below the grid (W1.4)

- **New methods.**
  - `UnitDesign.smallSizes()`: the sizes under `minSize()`, empty for every design.
  - `leastSize()`: the first small size, else `minSize()`.
- **Changed methods.**
  - `sizes()`, `snap()` (nearest, the larger at a tie) and `step()` (by places, held at the ends) go through the small sizes.
  - With no small size, each keeps its old arithmetic.
- **Readers moved to them.**
  - `ProcessUnit.validate` (its range and its message) and `Limit.size` read `leastSize()`.
  - `minSize(Service)` returns `leastSize()`, so `snap(size, service)`, `step(size, steps, service)` and the constructor's size row reach the small sizes. The plan did not list these.
  - `ShapeRepair` already snaps through `snap()`.
- **Readers left on `minSize()`.**
  - `ShapeRepair.defaults`, `SizingPage`'s default and `PlantBuilder` keep the 1 m grid's least as their start.
  - `soundGain`'s normalised size is read only for movers.
- `TrickleBedReactorDesign.PILOT_SIZES` is empty. Below 1 m, `build` calls `PilotReactorLook.build`, which throws until the main thread draws it.

## 4. A placed reactor on load

The layout revision stays 2. `rules/equipment.md` and the code guide raise it when "a change of the design's box, cells or nozzles at any size" happens, and `rules/saves.md` re-lays a placed structure only when another layout placed its cells. Neither applies:
- a placed reactor states no field, so its cells, box, nozzles, stamp and pipes order are the ones it had (W1.5's bit-for-bit test; the golden lines);
- a stated field makes a new shape, which no placed reactor holds;
- the pilot sizes are off.

A placed reactor loads as before, with nothing re-laid. The main thread's pilot look will raise the revision when it changes a layout.

## 5. What moved

- No figure of a reactor with nothing stated. `ProcessUnitTest.aTrickleBedWithNothingStatedKeepsItsFiguresToTheBit` compares, against layout revision 2's expressions, at every size, bed count and five skirts:
  - the tangent length, catalyst, quench heights, wanted platforms, platform levels and thermowell heights, by their bits;
  - the middle line and the datasheet.
- The three trickle-bed golden lines: byte-equal (revision 2 kept; W1.6 in form A changes nothing in the shape).
- `pipe-reflections.csv`, the trickle bed's rows, from the added golden shape alone: NORMAL 1425, 1745, 0, 111, 9371 to 1945, 2370, 0, 151, 15047; LOW 1425, 449, 0, 111, 7606 to 1945, 594, 0, 151, 12811.
- No other kind: every design states no small size, and `leastSize() == minSize()` (the same test class checks each).

## 6. Plan rows the code contradicts

1. **W1.4, "Sizes gains a list".** `Sizes`' rule forbids a design's own static in its record. The registry builds the design while the design class's statics may not be set yet: a superclass initialises before the subclass's static fields. So the list is an override, `smallSizes()`, which returns `PILOT_SIZES`. No `new Sizes(` call changes.
2. **W1.4, "a new `next(size, direction)`".** `UnitDesign.step(size, steps)` already exists and the constructor's [−] and [+] call it. It now walks the small sizes. No second method was added.
3. **W1.6, the port class.** The class is set on `Role`, not on the nozzle: `Role.EFFLUENT` is shared with the ebullated bed, whose effluent leaves at the top. `VesselScreen` prints the class, and `legacyStamp` hashes each port's class and nozzle index. Today's nozzle order is EFFLUENT, QUENCH, FEED, HYDROGEN. Options sent to the main thread:
   - **A:** W1.6 changes nothing in the shape. W2 maps the trickle bed's EFFLUENT to `PhasePort.LIQUID` by role in `StructureRegistration`, as the desalter's `LIQUID_OUTLET` maps to `BOOT_HC`.
   - **B:** change `Role.EFFLUENT` to LIQUID for both reactors.
   - **C:** add a per-nozzle class.
   - For each option: whether to reorder.
   - **Decided by the main thread (2026-12-12): A, no reorder.** The order stays EFFLUENT, QUENCH, FEED, HYDROGEN, all BULK (the effluent is oil and gas together). `ProcessUnitTest.aTrickleBedsNozzlesKeepTheirOrderAndClasses` pins it.
4. **W1.8, "change only in their revision".** Nothing moves at all: with W1.6 in form A and no layout change, the revision stays 2 (section 4).
5. **W1.8, recording.** The corpus image `shapes-21.snbt` and the golden table are written by the tests' first run (into `build/compat/`). They are copied and run again in part 2.

## 7. Choices no plan row states

- `ALL_QUENCH` is 7 (three distributors at most). A mask's unused bits must be set.
- With stated thermowells, a thermowell is drawn only where the platform clearance allows, as before. The shape keeps every stated height.
- A reactor whose distributors all only redistribute keeps one riser that trims the inlet in the top zone, as a single bed does.
- Each zone's quench zone is spread round the header: riser i at the i-th injecting distributor.
- The middle line with stated zones is a new key, `catalyst_zones` (the total, the beds and the catalyst of each zone).
- New datasheet lines:
  - `zones`, which replaces `beds` when zones are stated;
  - `distributors`, when a mask is stated;
  - `thermowells`, when thermowells are stated.
- `ConstructorColumn.Design` appends `zones` as `ConstructorColumn.Zone(height, volume)`. Nothing fills it yet: S1 and S2's import will.
- The new English keys sit beside their kind's keys, not at the file's end.

## 8. Runs

Part 1 ran nothing. Part 2, on the second lane with 4 workers, `select --since 680cce76e`: 982 pick lines (873 `test`, 27 `holdGates`, 82 `equipmentGates`; `LanguageFilesTest` and `UnitTextTest` left out as briefed), no `FULL` line. Logs and picks in `tmp/shape-fields/`.

1. `testClasses` first failed to compile: the `Zones` record's `topZone()` accessor hid the outer `topZone(d)`. Fixed in `feb4d55c5`.
2. Run 1, the picks:
   - `holdGates`: every picked class passed.
   - `equipmentGates`: 455 tests, 4 failed. Two were expected: `EquipmentShapeCompatTest` (no `shapes-21.snbt`) and `EquipmentLayoutGoldenTest`, whose only difference was the new line (`+`), with no old line changed. Two were `EquipmentPipeReflectionTest`'s trickle-bed rows, which sum every golden shape of a kind and so took in the new reactor (section 5).
   - `test`: one executor ran out of its 1 GB heap in `UnitFilmsTest` (`CrudeUnit`) after about 650 classes. 15 picked classes and `UnitFilmsTest` were left unrun; every class that ran passed.
3. The written files were read line by line and copied; the CSV rows were updated.
4. Run 2: the 15 unrun classes, `UnitFilmsTest` (passed alone) and the three equipment classes. Everything passed except `SentDesignTagsTest`, whose corpus strip lacked the three new default fields; strip added.
5. Run 3: `SentDesignTagsTest`, 6 tests, passed.

`ProcessUnitTest`'s left-out tests (`!` in the picks: among them `aTrickleBedsEffluentTurnsWhereNoLadderComesDown`, `everyUnitsDecksAreWalkedAndLaddersClimbed`, `everyNozzleLeavesAFreeBlockForItsPipe`) did not run; they read only computed reactors, whose figures the bit-for-bit test covers.

After the review items (head `df405b0ef`), `select --since 0b97322b7`: 955 pick lines, no `FULL`; the three left-out tests added by name.

6. Run 4: `holdGates` 56 passed. `equipmentGates` 461 tests, 3 failed, all in `ProcessUnitTest`:
   - `nozzlesFaceWhereTheirFluidGoes`: the stated reactor turned to the back has its effluent on `2+`, the table said `2-` for every trickle bed. The test now takes the effluent's face from the outlet side.
   - `everyUnitsDecksAreWalkedAndLaddersClimbed` (FLUID_CONVERTER 4 x 2) and `everyNozzleLeavesAFreeBlockForItsPipe` (MOTOR 1400): the known failures on `main` since 2026-11-23 (`left-out.txt`). Both stop before the stated reactors. The walk of every stated reactor at every free outlet side runs in `aTrickleBedsEffluentTurnsWhereNoLadderComesDown`, which passed; the free-block check is now a helper, `freeBlocks`, run alone on the trickle beds by the new `aStatedTrickleBedsNozzlesLeaveAFreeBlockForTheirPipes`.
   - `test`: the executor ran out of heap in `UnitFilmsTest` again; 15 classes unrun.
7. Run 5: the 15 classes passed (53 tests); `nozzlesFaceWhereTheirFluidGoes` passed.
8. Run 6, `aStatedTrickleBedsNozzlesLeaveAFreeBlockForTheirPipes` (every stated reactor, and every computed size at both lengths on its default skirt): one failure, the stated 1 m x 4 reactor of four 0.5 m zones: `EFFLUENT: no room for a pipe at Cell[x=2, y=1, z=0]`. The effluent leaves 1.5 m over grade; this reactor's lowest deck stands at 2 m (rule A's case, decks 2, 4, 6), and is most likely what fills the pipe's block (read, not measured). Every computed size passes. The main thread chose the least-support rule (section 1).
9. After the rule and the load repair (head `8df691c7b`), `select --since eccb21584`: 984 pick lines, no `FULL`; `LanguageFilesTest` and `UnitTextTest` left out; the three left-out tests named, their code having changed. Run 9: `holdGates` 56 passed; `equipmentGates` 464 tests, 2 failed, the known `main` failures (FLUID_CONVERTER 4 x 2 walk, MOTOR 1400 free block); the new least-support, load-repair and trickle-bed free-block tests passed; `test` 4,171 tests passed until the executor ran out of heap in `UnitFilmsTest`. Run 10, the 16 classes it left: 60 tests passed.

## 9. Open items

- W2: `StructureRegistration` maps the trickle bed's EFFLUENT to `PhasePort.LIQUID` by role, and `ReactorCut` matches its slots by role, not by class count or index (the main thread's rows W1.6 and W2.2).
- The constructor states no zones yet, so its Support row reads the computed least support; it reads `ProcessUnit.minSupport(kind, d, length, zones, mask)` once it does.
- Closed 2026-12-12 (main thread's items): a stated reactor's least support keeps its lowest valve deck 3.3 m up (the effluent's pipe block was under the 2 m deck's bracket); `outlets()` follows the stated zones' platforms (`UnitDesign.outlets(EquipmentShape)`); close injections share a deck (rule A); the stated reactors join `ProcessUnitTest.everySize()` and the effluent-turn test.
