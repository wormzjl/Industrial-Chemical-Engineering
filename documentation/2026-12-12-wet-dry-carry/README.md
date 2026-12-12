# 2026-12-12 wet/dry carry: a lone generator's edit crashed the server

The owner's crash log of a 0.43.0 world (FCL on Android, a new world: a steam turbine, generators, a motor and a combustion
engine built, then screen edits): `IllegalArgumentException: Water in a phase of a list without water (package
icheme:refinery)` from `HydrocarbonModel.kernelAmounts`, through `IslandSets.graph` and `TopologyChange.topology` line 117,
in `PhysicalRegistry.applyPending` on the server tick. The owner did not know the last action. Then: "also check the
situation where 2 islands with different list are joined together", and "merge when done".

Status: merged into main as 0.43.4 on 2026-12-12 (final lane: not run, a fix-only patch whose selected classes passed).

## History

- 2026-12-12: crash read, trigger found by a random probe, fixed and verified (`ab852730a`); the probe became a regression
  test, documents and merge preparation (this commit). Review: [WET_DRY_CARRY_REVIEW.md](WET_DRY_CARRY_REVIEW.md).

## Documents

- [WET_DRY_CARRY_REVIEW.md](WET_DRY_CARRY_REVIEW.md): the physics, the mechanism, the fix, the owner's join check, the runs.

## Code areas

- `runtime/fluid/PhysicalRegistry` (`apply`, `compounds`, `keep`): the list rule.
- `runtime/fluid/TopologyChange`: the carry's comment now names the rule it relies on.
- `src/test/.../runtime/fluid/WetDryIslandsTest`: new.

## Open items

- No in-game check of the fixed jar. Not checked: whether the crashed world saved the edit in its queue on the way down
  (a server stopping after a tick exception saves its levels). If it did, 0.43.0 crashes again on its first tick there;
  0.43.4 applies the edit.
- A list kept by this rule keeps a compound its island no longer holds (a lone generator edited from water to methane keeps
  water) until its lines change; a wet list costs more per step than a dry one (`documentation/2026-11-11-aqueous-solvents/
  KERNEL_COST_PLAN.md`: the dry list costs 70 to 80 % of the wet one). Not measured here.
