# Reactor shape fields: review (package W1)

Plan: [CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 6. The main thread's brief changed some rows: the pilot sizes stay off, one `Zones` record serves both looks, one call site for the pilot look, no field for inert packing, and the golden lines listed below.

## 1. Expected behaviour

A trickle-bed reactor is a vertical shell. From the top tangent line down it holds:
- a top zone (the inlet diffuser and the distributor tray), `0.8 + 0.1 D`;
- the catalyst zones;
- a distributor between each two zones.

A distributor that injects cold hydrogen quench takes a quench zone of `1 + 0.1 D`. One that only redistributes the liquid takes 0.4 m: a tray and its vapour space. The tangent length is the sum of these.

The quench header feeds one riser per injecting distributor, entering at the middle of its zone. Each riser has a control valve over a platform 1.2 m under the injection. A distributor that does not inject has no riser and no platform.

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

Part 1 ran nothing (no Gradle).

Part 2:
1. `./gradlew testClasses --max-workers=4`.
2. `node tools/merge-lane/affected.mjs select --since 680cce76e`, with its `PICK` lines into `tmp/shape-fields/picks.txt`.
3. Run those with `--init-script tools/merge-lane/record.init.gradle -PlaneTests=tmp/shape-fields/picks.txt --max-workers=4` and the tasks they name.
4. The expected first failures, by design:
   - `EquipmentShapeCompatTest.everyCorpusShapeReadsAsItWasSaved` (no `shapes-21.snbt`);
   - `EquipmentLayoutGoldenTest.everyLayoutIsTheRecordedOne` (the new line only; the three old lines must come back byte-equal).
5. Their written files are read, checked line by line against section 5, copied, and only those two classes run again.

## 9. Open items

- W2: `StructureRegistration` maps the trickle bed's EFFLUENT to `PhasePort.LIQUID` by role, and `ReactorCut` matches its slots by role, not by class count or index (the main thread's rows W1.6 and W2.2).
- `outlets()` reads the computed beds' platform levels. With stated zones whose platform count has the other parity, the allowed effluent sides can disagree with the drawn ladder from grade.
