# Final lane review

Batch `2026-11-16-solute-reaction-system`, 2026-11-22. Branch `claude/solute-cleanup-94baf0`, worktree `review-wave-a2-saves-96a998`.

## The lane

`bash tools/merge-lane/lane.sh head`, once, at `29fbb8d77` (tree `c6bee305a`, equal to the batch tip's). No other Gradle client and no dev client ran beside it. The lane prints no time. Output: the worktree's `tmp/merge-lane/head/` (the first GameTest log is kept as `tmp/tooling-cleanup/lane1-gametests.gradle.txt`).

| Step | Result |
|---|---|
| test | 649/650 `test`, 10/10 `holdGates`, 88/88 `columnGates`, 36/36 `equipmentGates`: 4874 tests, 0 failures, 0 errors, 0 skipped. 33 junction lines and 7099 printed lines written; no stored reference file to diff them against. |
| regression | chain-100 against its reference: every deviation 0.000e+00. |
| gametest | **Failed**: the GameTest server crashed in the batch `pollution_ignite:0`, after `still-unloaded-fuel:0`; the GameTests after it did not run. |
| campaign | cold 14 seeds, 8 clean; bundled 13 seeds, 7 clean; coking 2 seeds, 1 clean. |

The campaign seed by seed against `main`'s 0.36.0 release lane (`3381895ea`), measured:

- bundled: the same holds as `main` on 59, 145, 241, 431, 579 and 941, all `wall deadline`. Seeds 12 and 47 held on `main` and are clean here.
- cold: the same holds as `main` on 65, 101, 629, 752 and 803 (Newton line search stall). Seed 431 held on `main` and is clean here. Seed 6 is clean on `main` and held here with `wall deadline`. Candidate: the deadline under 8 harness threads. Not replayed (owner: "Fix only").
- coking (this batch's campaign, no `main` report): seed 15 is clean; before, it held at tick 13 637 (`COKING_CLOSURE_REVIEW.md`). Seed 77 held at tick 5228 with `Singular Newton Jacobian: Sparse LU rejected a singular matrix`; before, it held at tick 7 528 with a line search stall. The hold moved (measured); the cause is not diagnosed (candidate: the WPD-2 trace floor fix). Not replayed.
- The two `ProcessUnitTest` tests thought to fail on `main` are in `left-out.txt` and did not run. The class's other 20 tests passed.

## The batch still removal crash

**Expected.** A batch still whose pot is broken takes what its head and vent held out of the world: the ledger books those moles, that energy and those tags (by id) as destroyed, and the still's facts leave.

**What the code did.** `FluidWorldAuthority.RegistryHost.committed` runs after a removal is applied, when the pot is in neither the latest nor the active registry. For each removed pot that was a still, it installed the still's facts again with their tags made explicit (`topology.still(Stills.explicit(...))`) and then called `removeStill`. `WorldTopologyLedger.still(StillUnit)` refuses a pot that is not registered, so every removal of a batch still threw `IllegalArgumentException: A batch still's pot is a registered device`, also when `explicit` returned the unit unchanged. In the GameTests this crashed the server (read in the code; the stack trace measured). WP7b (`387805592`) added the install. On `main` the line only removed the still.

**The change.**

- `WorldTopologyLedger.removeStill(long id, StillUnit leaving)` replaces `removeStill(long id)`. `leaving` is the stored still with every account's tags stated; it is booked, and the stored unit is only removed. No registration is asked for, since the pot has left. A `leaving` that is null, of another id, or of other head or vent moles (bit for bit) or energy than the stored unit's is refused with `IllegalArgumentException`. An account of no tags stated on moles held is still refused with `IllegalStateException`. A still that is not stored returns null. `still(StillUnit)` keeps its check.
- `FluidWorldAuthority` line 2707: `var s=topology.still(device); if(s!=null){topology.removeStill(device,Stills.explicit(s,model.tagModel())); ...}`.
- The javadoc of `removeStill` and of `Stills.explicit` say what is true now.
- No saved field changes, so no format or schema number changes. Conservation stays exact: the booked moles and energy are the stored unit's, and only the tags are stated.

**Other removal paths in `committed()` (item 4, read; nothing changed).** Converters: `Converters.remove` calls only `topology.removeConverter`, and nothing is installed. Columns: `ColumnOperation.stopped` has the same install-then-remove shape (`topology.column(explicit(...))`, then `removeColumn`). But `column(ColumnUnit)` refuses an identity that *is* registered: a column unit has its own identity, never a device's. So the install passes when the column leaves, and this is not the same defect. The other calls (`removedHeat`, `displays.removed`, `Stills.removed`, `StillFuelInventory.removed`) install nothing.

**Test.** In `StillRuntimeTest`, the two calls take the new signature. The new test `aStillWhosePotLeftTheRegistryIsBookedDestroyed` takes a crude still that has run 1500 ticks and removes its pot the way the world does: an `Edit(POT, null)` queued and committed (out of the latest registry), then applied in a batch and committed (out of the active registry). It asserts that the pot is in neither registry, that `still(StillUnit)` still refuses it, that other material and null are refused, and that `removeStill` throws nothing and returns the booked unit. It also asserts that the destroyed total gains exactly the head's and the vent's moles and energy (to 0) and tag masses by id (exact map equality), and that a second call returns null. `RegistryHost` is an inner class of `FluidWorldAuthority` and needs the Minecraft server, so the test drives the ledger with the pot unregistered, not `committed()` itself. The rig is the test's own and registers nothing shared.

## Runs

- `./gradlew testClasses compileFluidGameTestJava`: passed.
- `node tools/merge-lane/affected.mjs select --since 29fbb8d77`: `test` 230/650, `holdGates` 4/10, `equipmentGates` 1/36; `columnGates` and the regression none.
- The selected classes, once, through `record.init.gradle -PlaneTests` with 4 workers: 239 classes, 1562 tests, 0 failures, 0 errors, 0 skipped (measured). They include `StillRuntimeTest` with the new test.
- The lane's GameTest step, alone (`bash tools/merge-lane/lane.sh head gametest`): "All 142 required tests passed", BUILD SUCCESSFUL (measured). The server no longer crashes, and the GameTests after `pollution_ignite` ran too. The lane did not stamp the step, because the working tree held the fix uncommitted: the step ran on the code of c3b376105, before it was committed.
- Not run: the campaign (due by path) and a second lane (owner: "Fix only").
