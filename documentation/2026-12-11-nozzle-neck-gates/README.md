# 2026-12-11 nozzle neck gates

Two `ProcessUnitTest` methods in `tools/merge-lane/left-out.txt` failed on `main` at `58c15db6c` (0.43.1). The lane leaves
them out, and their notes still said "no failure in 17 lanes":

- `everyNozzleNeckAtItsLargestStandsClear`
- `aColumnNozzleTakesTheLargestPipeItsPlaceClears`

Status: merged into main as 0.43.2 on 2026-12-12 with three other batches (final lane passed at `3d3c23022`), branch `claude/nozzle-neck-tests` from `main` at `58c15db6c` (0.43.1), through `claude/four-batch-merge`.

## Expected behaviour and what the code did

A nozzle's neck at its largest pipe (0.8 m bore) must stand clear of the rest of its unit beyond 0.1 m from where it leaves
the vessel or pipe it is rooted on. In plain terms, a player's largest pipe flange must not sit inside the equipment.

1. **Grate boiler, half sizes 6.5 to 11.5 m, FEEDWATER** [measured]
   - The feedwater nozzle leaves the economiser's inlet header. The header's centre is 0.17 m out of the casing and its
     radius is 0.12 m.
   - Its flange face was `ceil(fx1 + STAY + NECK)`, which is measured from the buckstays (+0.20 m), not from the header's
     surface (+0.29 m).
   - On the half sizes the neck was 0.28 m. A 0.8 m pipe's hub and flange need 0.2125 m, so the hub's base sat 0.05 m from
     the header's centre, inside the header.
   - Cause: `a7aa9d174` (2026-12-06, "fix: fit equipment pipe joints and collision", in 0.40.0) gave the header its
     collision solid. Before that, the header had no solid and the test could not see the overlap.
2. **Stirred reactor, 3.2 m (and 3.0 m once the collision is right), VAPOUR_OUTLET** [measured]
   - The four head nozzles leave a run that rises from the head and turns over a corner cell.
   - `a7aa9d174` gave the run a collision solid at `rise`.
   - `00bdc3a55` (the same day, "fix: fit reactor bends") then drew the run lifted by up to 0.11 m (`offsetNozzle`), but the
     solid stayed at `rise`. So on the 2.0 to 3.6 m reactors the collision was below the drawn pipe.
   - The drawn run's crown sits 0.315 m (3.0 m) and 0.35 m (3.2 m) over the bend's centre.
   - The head face `ceil(rise + 0.4)` left necks of 0.5275 m and 0.4675 m. A 0.8 m pipe's hub sat in the drawn bend on both
     sizes. Only 3.2 m failed, because the stale solid was 0.1 m low.
3. **3 m column, REFLUX** [measured: bisected]
   - The test pinned the reflux's largest pipe at 0.55 m: "a ladder beside it".
   - First bad commit: `3bb0fd25a` (2026-12-06, "Handrails collide at the drawn rail, 1.07 m", owner: "handrail-jump only").
     The old 1.4 m rail collision held the neck. The rail now collides where it is drawn, and the neck clears at a pipe's
     largest (0.8 m).
   - This has been true on `main` since 0.40.0. The bisect steps are in `tmp/column-bisect/` (not tracked).
4. **Two stale accepted touches** [measured]
   - Once item 1's list was empty, the test's second check showed that `KETTLE TUBE_OUTLET` at 0.75 m and 1.0 m no longer
     touch.
   - The touch list must hold no stale entry. Which commit freed them was not bisected (candidates: `a7aa9d174`, the boiler
     revision's kettle commits).

## Decisions

Made by the starting session (`local_479b11dd`) under the owner's standing rule of 2026-12-11 ("design is the agent's call,
even a moved nozzle"). Positions are in the unit frame, built facing north.

- **D1, grate boiler FEEDWATER**
  - Rule: the face is `ceil(bx + HEADER + NECK)`, so a pipe's largest neck starts beyond the header's surface.
    `HEADER_OUT` (0.17 m) and `HEADER` (0.12 m) are now named constants, used by the header, its supports and the nozzle.
  - The face moves 1 m east (+x) on every half size, at every length and support. The neck grows from 0.28 m to 1.28 m.

    | Size | Old face x | New face x |
    |---|---|---|
    | 6.5 m | 11 | 12 |
    | 7.5 m | 12 | 13 |
    | 8.5 m | 13 | 14 |
    | 9.5 m | 14 | 15 |
    | 10.5 m | 15 | 16 |
    | 11.5 m | 16 | 17 |

  - Its pipe block moves with the face, one block east. y and z are unchanged.
  - Whole sizes (0.78 m necks) and the 2 to 6 m boilers keep their faces. Whether the unit's box grows on the half
    sizes was not checked (no half size is in the golden table); the moved neck cell is part of the layout.
  - Caused by `a7aa9d174`. `layoutRevision` 2 → 3.
- **D2, stirred reactor head nozzles**
  - `offsetNozzle` gives the run its collision where it is drawn (start, lifted turn, lifted bend). The callers' solids at
    the unlifted line are gone. The jacket nozzles' runs (no lift) now collide along their drawn path too, which differs
    from the old one only where a short offset trims its elbows (not measured separately; the golden rows' stamps for the
    sampled 1.0, 2.6 and 4.0 m reactors are unchanged).
  - The head face is the highest, over the four nozzles, of `ceil(rise + runCrown(most / 2) + NECK)`. `runCrown` is the
    run's full lift plus its radius. The bend constants are now named (`BEND_OVER` 0.015 m, `LIFT_UNDER` 0.15 m).
  - VAPOUR_OUTLET, FEED, NITROGEN and VENT (the corner cells) move 1 m up on the 3.0 m and 3.2 m reactors, at every length
    and support. At length 3 and support 1 the face goes from y 8 to y 9; every other length and support moves by the same 1 m.
  - The necks grow from 0.5275 m to 1.5275 m (3.0 m) and from 0.4675 m to 1.4675 m (3.2 m). No other size moves.
  - Caused by `a7aa9d174` and `00bdc3a55`. `layoutRevision` 1 → 2.
- **D3, 3 m column REFLUX**
  - No geometry change. The test's pinned map loses `3.0 REFLUX=0.55`, and its javadoc no longer names it.
  - For players, the 3 m column's reflux now takes pipes up to 0.8 m instead of 0.55 m. That has been the case on `main`
    since `3bb0fd25a`.
- **D4, touch list**
  - The `KETTLE TUBE_OUTLET` 0.75 m and 1.0 m entries leave `TOUCHES`.

## Verification

Logs in `tmp/nozzle-tests/` (not tracked).

- `select --since 58c15db6c` after `testClasses`: 781 picks, no FULL. Run at `8f944b1f3` with `record.init.gradle`:
  `test` 3259, `holdGates` 53, `equipmentGates` 444 tests, 0 failures.
- By name: `everyNozzleNeckAtItsLargestStandsClear` and `aColumnNozzleTakesTheLargestPipeItsPlaceClears` pass.
- Left-out methods of the touched classes that step through every size, by name once (`tmp/nozzle-tests/leftout.log`):
  - pass: `movingPartsAreTheStillOnesSetGoing`, `everyShaftEndMeetsAFreeBlockForItsShaft`,
    `aPlayerClimbsEveryLadderAndGetsOffAtItsLanding`, `everyHeadingSharesTheUnitBuiltFacingNorth`,
    `ShapeRasterizerTest` `everyPieceStaysInsideItsCellAndFacesOutwards`, `solidMatchesTheFacetedVolume`,
    `vesselStandsOnTheGroundAndFillsItsBox`, `ConduitGeometryTest.serviceSocketsClearTheCastingsAcrossEveryEquipmentFamily`,
    `EquipmentServicesTest.fittedProbeRoutesQualifyAtConstructorSizeExtremesAndBothDetails`,
    `RenderDetailTest.aCoarseClientKeepsEveryServersLayoutPortsAndCollision`.
  - fail, older and not this batch's: `everyUnitsDecksAreWalkedAndLaddersClimbed` (first at FLUID_CONVERTER) and
    `everyNozzleLeavesAFreeBlockForItsPipe` (first at the 1 400 kW MOTOR). Both walk `Kind` in order, and
    STIRRED_REACTOR and GRATE_BOILER come before MOTOR and FLUID_CONVERTER, so every size of both kinds passed them first.
  - fail, older: `PortMarkingsTest.everyArrowShowsOnItsNeckAndPointsWithTheStream`, 14 of 578 arrows missing, none on a
    grate boiler or stirred reactor (columns, desalters, shell boilers, a kettle).
- No grate boiler or stirred reactor is placed in `testworld/`, `src/fluidGameTest` or the flowsheet examples, so the
  GameTests `select` marks due are due by file change only.

- With D1 and D2, every grate boiler and stirred reactor port, at every size, length and support, keeps a free block for its
  pipe, with its face on a block face. This was checked by a scratch copy of `everyNozzleLeavesAFreeBlockForItsPipe`'s port
  check. The real test stops first at an older MOTOR failure.
- `EquipmentLayoutGoldenTest`: only the revision numbers of the six sampled rows change. Its sampled sizes (stirred 1.0,
  2.6 and 4.0 m; grate 2, 7 and 12 m) do not move.
- Code guide: `equipment-designs.md` (the grate boiler's feedwater face and the stirred reactor's head ports, their layout revisions).
- Tutorial: no change.

## Code areas

- `science/equipment/GrateBoilerDesign`: `Build.HEADER_OUT`, `Build.HEADER`, the feedwater face; layout revision 3.
- `science/equipment/StirredReactorDesign`: `offsetNozzle` collision, `runCrown`, the head face; layout revision 2.
- Test: `ProcessUnitTest` (touch list, column pins), `src/test/resources/compat/layouts/layouts.txt`.
- Tool: `tools/merge-lane/left-out.txt` (the two methods' notes).

## Open

- `select` marks the GameTests as due (`GrateBoilerDesign` changed; nothing placed uses a moved size). Not run here; run before a merge.
- The port moves were approved by the starting session under the owner's standing rule, not by the owner directly
  (`rules/saves.md` asks the owner's approval for a moved nozzle pipe block).
- `PortMarkingsTest.everyArrowShowsOnItsNeckAndPointsWithTheStream`: 14 missing arrows (older, own item).
- `everyNozzleLeavesAFreeBlockForItsPipe` still fails first on the 1 400 kW MOTOR (older, own item).
- No drawings or in-game check of the moved necks.

## History

- 2026-12-11: diagnosed (scratch diagnostic test, column bisect); D1 to D4 decided by the starting session and built;
  layouts table regenerated; left-out notes corrected.
- 2026-12-11: selected tests green at `8f944b1f3` (3259 + 53 + 444, 0 failures); both methods pass by name.
- 2026-12-11: final lane passed at `3d3c23022` in the four-batch merge (tests 2998 passed, GameTests 190 of 190, campaign
  cold 16 of 18, bundled 14 of 14, coking 30 of 36 clean, the same held seeds and counters as the last stored lane).
- 2026-12-12: merged into main as 0.43.2 (owner's choice) with the heater ring header, boiler one pressure, nozzle neck gates and minor tasks batches.
