# 2026-12-12 pressure limit to 20 MPa

The largest operating pressure and the largest relief set rise from ambient + 10 MPa to ambient + 20 MPa. A boiler keeps its own top set, ambient + 10 MPa. This is package P0 of the catalyst work plan ([CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 5). It rests on the owner's decision O1 of 2026-12-11, "Yes, 20 MPa": a hydrocracker runs at 15 to 19 MPa.

Status: **Built and tested 2026-12-12; on the catalyst batch branch, not on `main`**. Built on branch `claude/pressure-limit-20-mpa-623cc5`, cut from `main` at `7280a05e4`, and merged into the catalyst batch branch `claude/happy-cori-ebbcfb` at `9a0f8ab4f`. It reaches `main` with the catalyst work's one merge, on the owner's word. Its open items are package P0b of the catalyst work plan (section 5.1).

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
- [PRESSURE_LIMIT_RECORDS_REVIEW.md](PRESSURE_LIMIT_RECORDS_REVIEW.md) is package P0b's review. It holds:
  - the boiler valve's reading and its top;
  - the thirteen records at the limit;
  - every pin that moved;
  - the cost of the revision change;
  - the tests and the open items.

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
- 2026-12-12: the owner stopped a merge of this package into `main` ("why merge to main when this is not done???"). The branch was merged into the catalyst batch branch instead, with no merge preparation and no test run. The open items below were settled the same day: the cuts' span by the owner ("Raise the checked records"), the rest by the main thread. They are package P0b (catalyst work plan, section 5.1), built after the catalyst records package.
- 2026-12-12, P0b part 1 written on branch `claude/pressure-limit-records-d6656b` from `3e8e7cc1b` (`5c2730d0e` to `87eb351e4`; nothing compiled or run, both Gradle lanes taken):
  - **P0b.3:** a boiler's safety valve is taken up to `BoilerLaws.MAX_SET`, 101 bar (`FluidDeviceSpec.reliefTop`), with one case in `BoilerSetsTest`.
  - **P0b.1:** the qualification carries naphtha and a row at the limit.
  - **P0b.2:** the twelve cuts' and hydrogen sulfide's records state 20.101325 MPa and name the test, with their revisions stepped. The two bundled crude examples carry the new data identity.
  - **P0b.4:** the `BoilerTable` comment and the code guide's lines name `BoilerLaws.MAX_SET`.
  - **Part 2** runs the picked classes ([PRESSURE_LIMIT_RECORDS_REVIEW.md](PRESSURE_LIMIT_RECORDS_REVIEW.md)).
- 2026-12-12, P0b part 2, tested:
  - **Hard stop.** The first picked run stopped at the four hold-gate captures, which the new revisions turned from `EXACT` to `FACTS`.
  - **Option A** (main thread, under the owner's veto): `tools/load-hold/HeldIdentityScratchTest` wrote the captures again at the new identity, only the tokens and digests changed (`16d50449a`).
  - **Tests.** Every picked class then passed, apart from `LanguageFilesTest` (batch rule): `G3F12HydroprocessingRegionTest` with all twelve cuts and the limit row inside P0's bounds, `HeldIslandCapturesTest`, and the 10 classes a heap loss had skipped.
  - **Corpus gate.** The left-out gate, run once by name, fails on an older expectation: the `delivery` field removed by `96349eedb`.

## Open items

- **Package P0b** (catalyst work plan, section 5.1): built and tested on `claude/pressure-limit-records-d6656b`, not merged. Its open items are in its review: the boiler valve's top (101 bar, or 111.1 bar), the corpus gate's `delivery` expectations, the test heap, the ChemSep importer, and the evidence's temperature window.
- **Records left at 2 MPa.** 32 property records name 2 MPa as their pressure top: `cubic_water`, 27 ChemSep compounds and four light paraffins (45 before P0b, which raised the twelve cuts' and hydrogen sulfide's). They are a later item: no notice names a component above its span (`FluidThermodynamics.dataRanges` reads no component's pressure), at 10 MPa before this package as at 20 MPa now. A notice per component was ruled out for now: it would show on every plant above 2 MPa.
- **Hydrogen solubility.** The engine's dissolved hydrogen is 1.2 to 2.7 times Korsten and Hoffmann's in diesel, 0.6 to 0.9 times in vacuum gas oil and 0.27 to 0.40 times in residue (every hydrogen pair is zero). Settled: it stays. No rate law reads it; the catalyst plan takes the correlation's own value (`CATALYST_REACTOR_PLAN.md`, T5).
- **Test heap.** In one fork of the picked run, a test JVM ran out of heap. The stack was a tutorial film's (`Actors.moved`). The fork's 15 unfinished classes then passed alone. Watch it in the final lane.
- **At the merge into `main`** (with the catalyst work): a CHANGELOG entry; no translation commit from this package (`en_us.json` is unchanged); the tutorial names no limit.
