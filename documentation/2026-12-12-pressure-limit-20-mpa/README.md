# 2026-12-12 pressure limit to 20 MPa

The largest operating pressure and the largest relief set rise from ambient + 10 MPa to ambient + 20 MPa. A boiler keeps its own top set, ambient + 10 MPa. This is package P0 of the catalyst work plan ([CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 5). It rests on the owner's decision O1 of 2026-12-11, "Yes, 20 MPa": a hydrocracker runs at 15 to 19 MPa.

Status: **In progress since 2026-12-12**. Built and tested on branch `claude/pressure-limit-20-mpa-623cc5`, cut from `main` at `7280a05e4`. Not merged. The merge, the CHANGELOG entry and the version are the owner's.

Class (`COLLABORATION.md` section 4): PHYSICS. Lanes touched:
- thermo tests (a new qualification class);
- equipment (`EquipmentShape`, a hot file);
- runtime (`FluidDeviceSpec`);
- `network/FluidNetwork`;
- flowsheet units (`SteamDrum`, `ColumnDoor`);
- fluid laws (`BoilerLaws`).

## Documents

- [PRESSURE_LIMIT_REVIEW.md](PRESSURE_LIMIT_REVIEW.md) holds:
  - the expected behaviour;
  - the old and new limits and their readers;
  - the readers found beyond the plan;
  - the qualification's declared bounds;
  - the hydrogen comparison;
  - that no reference moved.

## History

- 2026-12-12, P0 built (`599792f03` to `0f125bf5c`, one commit per step):
  - **P0.1:** `G3F12HydroprocessingRegionTest`. 1080 flashes, all converged. The PH flash comes back within 0.0 mK. Across 2 MPa the steps stay within 0.65 pp of phase share, 0.21 % of oil density and 0.88 % of oil enthalpy, all worst at 1.8 to 1.9 MPa.
  - **P0.3:** `BoilerLaws.MAX_SET`.
  - **P0.4:** the four drum readers read it.
  - **P0.5:** `EquipmentShape.MAX_OPERATING_PRESSURE` and `FluidDeviceSpec.MAX_RELIEF` set to ambient + 2e7 Pa.
  - **P0.6:** one case each in `EquipmentShapeCompatTest`, `BoilerSetsTest` and `DesalterControlsTest`.
  - **Tests:**
    - After the last commit, `select --since 599792f03` picked 676 `test` classes, 10 `holdGates` classes and 47 `equipmentGates` classes. Every one passed: 4240 tests in `test` (1 skipped), 96 in `holdGates` and 449 in `equipmentGates`.
    - In the first run, one test fork ran out of heap in a tutorial film (`Actors.moved`), so 15 `test` classes never ran. They then ran alone and passed.
    - `LanguageFilesTest` and `UnitTextTest` were left out (batch rule).
    - `CrudeUnitSampleTest`, `UtilityRegulationTest` and `SteamGeneratorUnitTest` passed unchanged.
    - `select` named the GameTests and the campaign as due: those are the final lane's.

## Open items

- **Hydrogen solubility.** The engine's dissolved hydrogen is 1.2 to 2.7 times Korsten and Hoffmann's in diesel, 0.6 to 0.9 times in vacuum gas oil and 0.27 to 0.40 times in residue (every hydrogen pair is zero). No rate law reads it. The catalyst plan takes the correlation's own value (`CATALYST_REACTOR_PLAN.md`, T5).
- **No notice above 2 MPa.**
  - Measured: the engine grades every state `ESTIMATED_DECLARED_ERROR` up to 20 MPa.
  - Read in the code: the island's notices (`FluidThermodynamics.dataRanges`) check the pressure only against the `icheme:refinery` envelope. That envelope is the hull of its members' ranges and reaches 30 MPa. They check each component's temperature, not its pressure.
  - So nothing names the cuts' own 2 MPa end. rules/physics.md asks for a notice when a property leaves its data range. A per-component notice is a change to the notice path: the owner's call.
- **Boiler safety valve.** A boiler's safety valve may now be set above its drum's 101 bar top. The drum itself is still refused above 101 bar.
- **`BoilerTable` comment.** The comment still names `EquipmentShape.MAX_OPERATING_PRESSURE` for its 101 bar. The value is right. It is left for the boiler batches.
- **Test heap.** In one fork of the picked run, a test JVM ran out of heap. The stack was a tutorial film's (`Actors.moved`). The fork's 15 unfinished classes then passed alone. Watch it in the final lane.
- **Merge preparation, on the owner's word:**
  - the code guide: three lines still give a drum's top as `EquipmentShape.MAX_OPERATING_PRESSURE`. They are `steam-generation.md` ("Sets.") and `simulator-units.md` (`SteamDrum.set` and `ColumnDoor`'s steam pressure). Each should read `BoilerLaws.MAX_SET`, 101 bar. They were left alone because they are outside this package and the live boiler branches edit those chapters;
  - a CHANGELOG entry;
  - the version (a patch is proposed);
  - no translation commit (`en_us.json` is unchanged);
  - the tutorial: nothing names the limit.
