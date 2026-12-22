# 2026-12-12 reactor shape fields

A trickle-bed reactor's vertical layout can be stated: each zone's height, the thermowells' heights and which quench distributors inject. These are shape fields 21. The batch also adds the mechanism for sizes below a kind's 1 m grid (the pilot sizes, still off). This is package W1 of the catalyst work plan ([CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 6), steps W1.1, W1.2, W1.4, W1.5, W1.7 and W1.8 without the pilot lines.

Status: **Built and tested 2026-12-12; on branch `claude/catalyst-shape-fields-7e6cb9`**, cut from the catalyst batch branch `claude/happy-cori-ebbcfb` at `680cce76e`. It reaches `main` with the catalyst work's one merge, on the owner's word.

The main thread keeps these parts of W1: the pilot look (`PilotReactorLook`, `PILOT_SIZES`), the pilot golden lines and the drawings (W1.9). W1.6 (the effluent's port class) was decided by the main thread as form A, no reorder: the shape keeps its nozzles and classes, and the engine's mapping is W2's.

Class (`COLLABORATION.md` section 4): FORMAT (shape fields 21). Lanes touched:
- equipment (`EquipmentShape`, a hot file; `UnitDesign`, `ProcessUnit`, `ShapeRepair`, `TrickleBedReactorDesign`);
- `EquipmentShellBlockEntity`;
- the constructor's column builder;
- `Limit`.

## Documents

- [REACTOR_SHAPE_REVIEW.md](REACTOR_SHAPE_REVIEW.md) holds:
  - the expected behaviour;
  - the fields and their checks;
  - the size mechanism and its readers;
  - what a placed reactor does on load;
  - what moved;
  - the plan rows the code contradicted;
  - the choices no plan row states;
  - the runs.

## Code areas

- `science/equipment/EquipmentShape`: `zoneHeights`, `thermowells`, `quenchMask`, `ALL_QUENCH`, `withZones`, `withThermowells`, `withQuench`, `injects`.
- `science/equipment/TrickleBedReactorDesign`: `Zones`, `checkStated`, `platforms`, `PILOT_SIZES`; layout revision 2 kept.
- `science/equipment/PilotReactorLook`: a stub, unreachable while `PILOT_SIZES` is empty.
- `science/equipment/UnitDesign`: `smallSizes`, `leastSize`, `sizes`, `snap`, `step`, `minSize(Service)`.
- `world/level/block/entity/EquipmentShellBlockEntity`: `ZoneHeights`, `Thermowells`, `QuenchMask`.
- `client/gui/common/ConstructorColumn`: `Zone`, `Design.zones`, the zones' reading row.

## History

- 2026-12-12, part 1, written without Gradle (both lanes taken):
  - `145ccbfe9`: the fields, the codec, the size mechanism and `Zones`.
  - `5fd650b8e`: the tests.
  - `5fa8c945b`: the `FORMATS.md` row.
  - `6aac090f8`: the constructor's row and the texts.
  - The documents.
  - W1.6 decided (A, no reorder): layout revision 2 kept, the nozzles' order and classes pinned by a test (`77dbb24d9`).
- 2026-12-12, part 2: the compile fix `feb4d55c5`; the recorded corpus image, layout line, pipe-reflection rows and `SentDesignTagsTest`'s strip (`0b97322b7`). Every picked class passes (review, section 8).
- 2026-12-12, the main thread's three items: the effluent's sides from the stated zones' platforms (`9728dfb17`), the stated reactors walked, one deck for close injections (rule A).
- 2026-12-12, after the runs: the free-block check on the trickle beds alone found the 1 m four-zone reactor's effluent block under the 2 m deck's bracket (measured); a stated reactor's least support now keeps its lowest valve deck 3.3 m up (review, section 1).
- 2026-12-12, the pilot round: the batch branch's pilot look merged; one least-support rule for every trickle bed, pilot or large (0.4 m of 2 to 4 beds on 5 m); the three pilot sizes' golden lines and pipe-reflection rows recorded after the main thread's hole fix (review, section 8).

## Open items

- W2: the trickle bed's EFFLUENT mapped to `PhasePort.LIQUID` by role in `StructureRegistration`, `ReactorCut`'s slots by role.
- Left-out `ProcessUnitTest` trickle-bed tests were not run (review, section 8).
