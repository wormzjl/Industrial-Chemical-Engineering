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

## The coalescence law

Owner, 2026-11-22: "Approve, 50 µm" (the mixed drop) and "Approve" (both drops, on this thread). Code `21fad9a23`; code guide `solutes-reactions.md` and `runtime-units.md` in the documents commit after it.

**Expected physics.** The mixing valve leaves fine water drops in the oil. In the field they merge by collisions. The time between two collisions goes as the oil's viscosity to the power 0.968 and does not depend on the drop's size (Ramirez-Argaez, Abreu-Lopez, Gracia-Fadrique and Dutta, Processes 9 (2021) 1226, eq. 28, CC BY; after Bresciani et al., Chem. Eng. Technol. 33 (2010) 237). Each doubling of a drop's volume takes a time in that proportion. Over the vessel's fixed residence time, `ln(d / d0)` therefore goes as the viscosity to the power -0.968: a thicker (colder or heavier) oil grows smaller drops, which settle more slowly and take less salt.

**What the code did.** `Separation.FIELD` was a constant 2.2 mm at every viscosity. So a cold desalter removed almost as much salt as a hot one (the main thread's hand sweep on the medium crude: 86.4 % at 60 °C, 89.7 % at 120 °C).

**The law.** `DesalterField.field(mu) = Drops(d, FIELD.oil, d)`, with `d = MIXED_DROP exp(GROWTH (DESIGN_VISCOSITY / mu)^COALESCENCE_EXPONENT)`, clamped to at least `NO_FIELD`'s 0.1 mm and at most `FIELD`'s 2.2 mm. The water drop and the brine drop are the one physical drop.

| Constant | Value | Where it comes from |
|---|---|---|
| `MIXED_DROP` | 5e-5 m (50 µm) | owner's choice |
| `COALESCENCE_EXPONENT` | 0.968 | Ramirez-Argaez et al. (2021), eq. 28 |
| `GROWTH` | ln(2.2e-3 / 5e-5) = 3.78419 | full drop at the design viscosity |
| `DESIGN_VISCOSITY` | 1.47e-3 Pa s | the engine's oil carrier viscosity at the design point (medium crude, 393.15 K, 5 % wash), 1.4413e-3 to 1.4631e-3 Pa s over `SaltEntryTest`'s intervals (measured with a one-off print, removed), rounded up to three significant figures so that every design-point interval is at the full drop. The brief expected about 1.39e-3; the main thread accepted 1.47e-3. |

Drops by the law (pinned in `DesalterFieldTest.theFieldsDropFollowsTheOilsViscosity`, to 1e-6 m): 4.07 mPa s gives 0.2052 mm, 2.63 gives 0.4313 mm, 1.86 gives 1.0178 mm, 1.60 gives 1.6330 mm, 1.47 and below give 2.2 mm, 7.9 gives 0.1051 mm, and from 8.49 mPa s it is the 0.1 mm floor. A viscosity that is not finite or not above 0 gives `FIELD`. The test also checks that the drop never grows as the oil thickens, both clamps, the guard, and one drop for the water and the brine.

**Where it applies.** Each site computes the viscosity once per pass, from the committed state its drops already came from. Nothing new is solved, nothing runs on the tick, and no saved field or packet changes.

- The salt law: `SaltEntry.plan(model, last, at, DoubleFunction<Drops>)` applies the function to the oil carrier viscosity it computes already. `Reactions.drops` returns `mu -> DesalterField.drops(desalter, powered, state, mu)`, and `DesalterField.drops` now takes that viscosity.
- The world's separation: `Separators` takes `field(mu)` at a powered desalter, at its committed oil's carrier viscosity, and `FIELD` where it holds no oil.
- The sheet unit and its sizing: `DesalterField.numbers` takes whether the field holds and applies `field` at the oil layer's viscosity, which it computed already (`DesalterUnit`, `DesalterSizing`).
- `Separation.FIELD`'s javadoc now says it is the drop at the design viscosity and below.

**Removal against temperature** (the sheet unit `DesalterUnit` on the medium crude, 5 % wash, powered, at 10 bar; one temporary test in `DesalterUnitTest`, run once and reverted; measured):

| Feed | Unit | N (water) | Salt in, mg NaCl/kg | Salt out, mg NaCl/kg | Removed |
|---|---|---|---|---|---|
| 60 °C | 333.17 K | 0.2070 | 150.01 | 128.00 | 14.67 % |
| 80 °C | 353.18 K | 1.2524 | 150.01 | 76.89 | 48.74 % |
| 100 °C | 373.20 K | 6.5691 | 150.01 | 29.64 | 80.24 % |
| 120 °C | 393.21 K | 17.5998 | 150.01 | 14.87 | 90.09 % (unchanged) |
| 140 °C | 413.23 K | 18.0388 | 150.01 | 14.64 | 90.24 % |

**Moved references: none** (measured). The 503 selected classes printed 4227 lines; diffed against the lane's `printed.txt`, every desalter and salt line is the same, apart from map print order and timestamps. These include `SaltEntryTest` P3B_DESALTER, `SaltEntryEngineTest` P3B_DESIGN, P3B_DRUM and P3B_RELOAD, `DesalterUnitTest` WP6 (N 17.600, 90.1 %, sizing N 16.000 GREEN) and `DesaltingTest` P3B_LAW. Every pinned desalter case runs at 120 °C on the medium crude, at or below 1.47 mPa s. The sizer's default readings and the tutorial recording do not move (they are at that point). No other constant was retuned.

**Texts (read, none changed).** `en_us.json` states no drop size. Its sizer limit `desalter_cold`, "Temperature, viscous oil", is now more true. The Field Guide states nothing about the drop or temperature. Two code-guide lines said the field's drop was the constant `FIELD`. They are corrected at the main thread's word: `solutes-reactions.md` (the salt law's brine drop) and `runtime-units.md` (`Separators`). Their snapshot lines are `21fad9a23`, 2026-11-23, and their line counts are corrected to that commit: `SaltEntry` 135, `DesalterField` 112, `Reactions` 1042, `Separators` 133, `Stills` 895, and `ColumnUnit` 224 (that one was already 224 at the old snapshot).

**Runs.**
- `testClasses compileFluidGameTestJava`: passed.
- `affected.mjs select --since 60cbc70f5`: `test` 490/650, `holdGates` 9/10. They ran once at 4 workers: 503 classes, 3172 tests, 0 failures, 0 errors, 0 skipped (measured).
- `SaltEntryTest` ran once before that to read the viscosity (2 tests, 0 failures). The temporary sweep test ran once.
- Not run: the regression step, due only because `Separation.java` changed, and that change is javadoc only; and the GameTests, the lane and the campaign (not for this task).
