# Test world vacuum unit

Purpose: the column test world gets a vacuum distillation unit, and it runs. Vacuum columns were refused at Start before
this batch, so the engine part comes first: a column runs on a steam ejector or on a vacuum pump, with a pump on every liquid
that leaves the vacuum. The test world's unit stands on the ejector.

Status: merged into local `main` as 0.44.4 on 2026-12-23, from `claude/trusting-euler-189bec` (built 2026-12-22 on main 0.44.0,
`0e44254e8`), on the owner's request ("Add vacuum distillation column to the test world gen, and test its operation") and word
("merge when done"). Not pushed. Not seen in a client.

## Documents

- [VACUUM_UNIT_REVIEW.md](VACUUM_UNIT_REVIEW.md): the physics expected, what was built, the unit's numbers, the runs, the
  feed line that held, the saved state refused on load, the duty that never came back, the steam ejector, the open items.

## Code areas

- Engine (`5bb9372c2`): `science/assembly/ColumnBlueprint`, `runtime/assembly/ColumnStarts`, `runtime/fluid/`
  (`ProductDelivery`, `ColumnUnit.ProductPump`, `ColumnOperation`, `ColumnPower`, `ColumnFacts`); facts schema 37 gains the
  product pumps (appended).
- The steam ejector (review, section 8): `science/plant/column/` (`Port.MOTIVE`, `ColumnCycle.Motive`,
  `Condition.MOTIVE_SHORT`), `science/machine/SteamEjector.ratedSteam`, `ColumnBlueprint.MOTIVE_VALVE`, `ColumnOperation`,
  `ProductDelivery`; the drawings `AssemblyDiagram` and `ColumnBlock`; the control room's `PlantKinds`.
- Fluid step solver, a line that opens behind its flow valve (review, section 5): `science/fluid/network/`
  (`PassiveStepSolver.solve`'s second start, `DeviceModes`, the new `LineCapacity`, `StartSeeds`, `BalanceStart`, `StepEquations`).
- Two more defects older than this batch: `FluidCheckpointCodec`'s plan count (section 6) and `ColumnSolve`'s pumparound duties
  on a warming feed (sections 7 and 9, with `ColumnOperation.reached` and `Run.settled`).
- Plant: `testworld/VacuumUnitPlant` (sheet, sizes, layout), `CrudeUnitPlant.Options.vacuum` and its rig,
  `ColumnTestWorld.buildVacuum` and `start`, `SizingCache.vacuum`.
- Tests: `ColumnRunTest`, `ColumnCycleTest`, `SteamEjectorTest`, `HeatMoverHostTest`, `ColumnBlueprintTest`, `AssemblyMatcherTest`,
  `ColumnBlockTest`, `AssemblyBlockTest`, `FluidFactsCompatTest`, `FlowValveLineTest`, `VacuumUnitPlantTest`,
  `CertifiedReactionsTest`; review worlds `review-vacuum` and `review-vacuum-use` (on the ejector), `review-vacuum-ring`, `review-vacuum-screw` and `review-test-world` (`ColumnOperationReviewWorld`).

## My choices, open to the owner's veto

- The unit takes two thirds of the crude unit's residue, not all of it: all of it would pass the 100 m/s limit in the
  widest feed nozzle.
- Its residue, steam and cooling water come from generators, so either unit runs whatever the other does. It is not piped
  to the crude unit.
- The unit stands on the least steam ejector, 0.05 m: nothing sizes a larger one while no air leaks in. Its 10 bar steam comes from
  a generator of its own, since the crude unit's boilers make 5 bar.
- Behind an ejector the receiver stands at 120 kPa, so its sour water has no pump.
- An ejector in service draws its rated steam whatever the column feeds; short of steam, the feed is cut to the same share; under
  844 kPa the feed stops. The alternative, a top pressure that rises, needs the column solved again at each pressure.
- A flow valve asked for more than its line carries full of liquid regulates what the line carries, and reads as throttling. A
  real line would run part full with the valve open, at the same flow (review, section 5).
- A column whose heat cannot hold its set pumparound duties runs on 65 % of them where 50 % leaves its draws dry (section 7).
- It starts after the crude unit's start has ended, and has two start messages of its own.

## Tools and scratch

- `tmp/vdu-design/` (sheet probes, `check.sh`, `sized.sh`), `tmp/vdu-world/` (review world logs, the held line's replay),
  `tmp/vdu-engine-tests/`: worktree only, not tracked.

## History

- 2026-12-22: the engine package built, its affected tests passed, committed `5bb9372c2`.
- 2026-12-22: the plant package built; the unit alone, then both units, run in review worlds (review, section 4).
- 2026-12-22: a reloaded world held its feed lines: the skirt raised to 12 m, and the saved plan's entry count fixed (sections
  5 and 6). A run then passed its feed for good: the cut pumparound duty goes back to its set point (section 7).
- 2026-12-22, on the owner's word that the unit must run however a player builds it: the feed line's faults found and fixed in
  the solver, the plant back on the sheet's own heater and the least skirt, the pumparound duties' gap closed, and the unit run
  on a dry screw pump and through a player's upsets (sections 4, 5 and 7).
- 2026-12-22, on the owner's word "try use the steam ejector": a column on a steam ejector runs, and the test world's unit stands on
  one (section 8). Committed as `8d0fb6ad4` (the line behind a flow valve), `d22a4bec3` (the saved plan's count), `166f312ab` (the
  pumparound duties), `475f2b087` (the ejector) and the commit that adds this folder (the plant and its review worlds). Every selected
  test and every review world passed on the final code (section 4). One finding went to the owner: a column started cold kept its
  pumparounds about 4 % under their set point.
- 2026-12-22, on the owner's "Fix it": a cut pumparound duty climbs to its set point, or rests at the most the column solves
  (section 9), committed as `43cffbebb`.
- 2026-12-23, on the owner's "merge when done": main 0.44.1 merged in (`65536d08c`), the translation commit, the final lane;
  main then moved to 0.44.3 and was merged in again (`f2a06efc4`), the tests it reaches run on the joined tree (review, section 11);
  version 0.44.4, merged into local `main`. The version is my choice:
  the patch, as the owner chose for most batches; 0.45.0 is the other reading.
