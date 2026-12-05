# Test world pump control (2026-12-04)

**Status:** in progress since 2026-12-04, branch `claude/test-world-startup-crash-c29f8a`. Not merged.

The owner saw the test world's desalter put out no products, its wash water struggle, and both pump pages show odd set points. A check found the causes (review below). The owner then asked for the test world's pumps to run controlled, as a player sets them (target on the pump, motor on Regulate over a data cable), and for the tutorial to say clearly how a pump is controlled. Every placed pump was considered and declined (owner: "test world only").

## History

- 2026-12-04: desalter check: probe GameTest `review-desalter-probe` (`DesalterProbeGameTests`, leaves `src` before a merge) and the owner's client log. Findings and proposals P1 to P5 in [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md).
- 2026-12-04: P1 for the test world only. The charge pump P-101 and the wash pump P-102 hold their discharge (19.5 and 16 bar) through the pump's own target, their motors on Regulate pressure over a data cable; the desalter's crude and wash valves hold the flows. The charge pump's check covers both pumps; the test world review GameTest asserts it and the desalter's wash. Tutorial: four control steps on pump control, and the building step says the column moves its own pumps. Selection since `901cc7f45`: 2 100 tests pass (translation gates left out until the translation commit). Review GameTest `review-column-test-world` passes: P-101 at 1 950.0 kPa and 159.42 kg/s, P-102 at 1 600.0 kPa and 7.97 kg/s (2 866 rpm), wash 4.96 %, salt 90 % removed.
- 2026-12-04: `review-operation` hung (16 minutes at the heaters' fuel): its own copy of the start never laid the motors' power, which the test world's start does since 2026-12-01. It now runs the test world's start; it passes in a minute. The pumps' check waits for a report where both pumps flow (a yard probe caught the wash pump dead-headed while the charge line stood still). The probe builds the control yard: no MULTIPLE DUTIES. Selection after the last changes passes; both review worlds pass.
- 2026-12-04: feed stop and round-deadline holds (branch `claude/feed-stop-holds-361e09`): probe `review-feed-stop-probe` at a game's pace, five runs. Measured: CLOSURE trips on stale tables shut the feed, the cycle waits up to 45 s for a slow solve, and a round-deadline hold whose cost does not fall with its slice never clears (reproduced at a forced 200 ms budget). Options sent to the owner; no fix yet. [FEED_STOP_REVIEW.md](FEED_STOP_REVIEW.md).
- 2026-12-04: feed stop A and budget miss A built (owner's choice; cycle wait E, no change), commit `60a3b2e8c`: every CLOSURE trip on a table with a bottoms passes the feed to the bottoms (supersedes L1 of 2026-11-17); a job past its round's budget runs on to the 45 s solve limit and commits alone, and the "round deadline" hold goes. Selection since `6f55fd984`: 2 121 tests and 85 hold-gate tests pass; both review worlds pass; the probe at a forced 200 ms budget shows no hold and no feed stop. The owner's island 1801, loaded from a copy of the save, fails in 31 s on an active-set cycle: it still holds, now on the solver's own reason (follow-up). [FEED_STOP_REVIEW.md](FEED_STOP_REVIEW.md) sections 6 to 8.
- 2026-12-04: island 1801's active-set cycle (owner: "Yes, fix it"), commit `d84b81da0`. A phase proposal after the feed valve's change to regulation started from the open pass's flows (677 kg/s) on states laid out for 161 kg/s; now, once a pass has carried its own point, each later converged pass replaces it. The save replay commits 1801's slice in 3.3 s (before: failed in 31 s). Selection 2 774 tests, hold gates 89, chain-100 exact; both review worlds and the probe at 200 ms pass. Watch-list campaign: 2 budget holds fixed, 3 new (cold 431, coking 908, coking 246 now an exception in `TagTransport`), then, on the owner's choice, the two forms on the 200-seed quick check: identical (coking 6 alone holds in both, as in the base lane), so no hold is put on either commit; 431 is a known flip seed, and 908 and 246 lie outside it, unattributed. Run 1's island 1808 fails another way (coil inlets reversed in its start), a follow-up. [FEED_STOP_REVIEW.md](FEED_STOP_REVIEW.md) section 9.
- 2026-12-04: P2 built ([PUMP_BORES_REVIEW.md](PUMP_BORES_REVIEW.md)): pump discharges 65 and 80 mm join the series (ISO 2858 / EN 733); the wash pump P-102 sizes to 65 mm at 88 % of rated (50 mm at 149 % before). Four layout rows added, none moved. Selection passes (one intended sample change, the reflection sums); both review worlds pass with the 65 mm wash pump. A saved 0.1 m pump whose design point now gives 65 or 80 mm reads at that bore with its duty kept, and the read names it, so its cells refresh. D1 and D2 answered the same day.
- 2026-12-04: owner D1 "Re-derive size" (a saved pump reads at its design point's bore; the 65 mm discharge pipe block move from (1,3,1) to (1,3,0) approved) and D2 "Add 125 mm": 125 mm added (132.5 m³/h, suction 0.2 m), on the cells of 100 and 150 mm; every duty from 15 to 159 m³/h now has a casing in band. Selection and `review-column-test-world` pass. The low shaft stays 50 mm only (my call, open to veto).
- 2026-12-04: the thread branches merged into the batch branch on the owner's word ("Yes, merge both"): `claude/feed-stop-holds-361e09` (up to `f48fd382e`), then `claude/pump-bores-328ba2` (up to `55469d8f8`). Only this README and `documentation/INDEX.md` conflicted; both sides were kept. No test run on the merge (owner rule 2026-11-18).
- 2026-12-05: in-line pump socket and lead cleanup, induced-draft rotor collision cells and client-level nameplate ownership. The focused pump GameTest, fan-drop, layout and refresh tests pass. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md).
- 2026-12-05: reviewed related socket and lead removal paths. Found the Accessory Wrench and constructed equipment teardown gaps, stale lead blocks on load and a brief socket render delay for other hosts. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#related-removal-paths).

## Documents

- [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md): the desalter check, the change, its tests.
- [FEED_STOP_REVIEW.md](FEED_STOP_REVIEW.md): the feed stop and the round-deadline holds at a game's pace, the owner's options.
- [PUMP_BORES_REVIEW.md](PUMP_BORES_REVIEW.md): P2 and D2, the 65, 80 and 125 mm pump bores.
- [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md): in-line pump break, induced-draft fan collision and nameplate lifetime.

## Code areas

- `testworld/CrudeUnitPlant.java` (`Rig.holdCharge`, `hold`, `pumpMode`, `openCrude`, `chargeCheck`, `pump`), `testworld/ColumnTestWorld.java` (Javadoc).
- `fluidGameTest/.../ColumnTestWorldReviewWorld.java` (`assertPumpsAndWash`), `ColumnOperationReviewWorld.java` (the test world's start), `DesalterProbeGameTests.java` (probe).
- `assets/icheme/tutorial/guide.json`, `data/icheme/advancement/tutorial/control/{pump,drive,decide,status}.json`, `program.json`'s parent, `en_us.json`.
- Feed stop and holds: `runtime/fluid/ColumnOperation.java`, `IslandCoordinator.java`, `FluidWorldAuthority.java`, `FluidRuntimeDiagnostics.java`, `science/plant/column/ColumnCycle.java`, `science/fluid/network/PassiveStepSolver.java` (`solvePasses`), `IChemE.java`; `tools/load-hold/OwnerHoldScratchTest.java`.
- Pump bores: `science/equipment/PumpDesign.java`, `UnitDesign.java`, `ShapeRepair.java`, `design/UnitRatings.java`, `science/flowsheet/sizing/UnitSize.java`, `client/gui/flowsheet/SizingPage.java`, `client/gui/common/AssemblyColumn.java`; `compat/layouts/layouts.txt`.

## Open

- P3 (the pump page says when its targets are unused) and the charge pump's 194 m in one stage at 900 rpm: not started.
- Island 1808 (coil inlets reversed in its start): a separate defect, not started.
- Watch-list holds coking 908 and coking 246: seen once under load, above the quick check's seeds, unattributed; cold 431 a known flip seed. The final lane runs them.
- `everyNozzleLeavesAFreeBlockForItsPipe` fails on a 1 400 kW motor, outside the pump-bores diff (pump-bores review).
- Nothing of this batch seen in a game client since the change.
- Merge: translation commit, code guide (test world and tutorial chapters; the feed-stop thread updated column-operation, fluid-step and runtime-engine), CHANGELOG, version; the probes `DesalterProbeGameTests` and `YardDumpGameTests` leave `src`; the tooling cleanup sorts `tools/load-hold/`.
