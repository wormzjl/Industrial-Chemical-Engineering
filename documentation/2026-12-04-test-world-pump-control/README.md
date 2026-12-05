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
- 2026-12-05: fixed the four socket and lead cleanup gaps. Four focused GameTests pass, including wrench removal, wired cooler dismantling, saved lead copies and the original pipe break. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#follow-up-fixes-2026-12-05).
- 2026-12-05: removed the accessory clearance scan from installation and previews. The Digital Level Meter fits a vertical drum beside its top pipe, and the occupied mount still refuses a second meter. Focused `accessory-install` and `sensor-socket` GameTests pass. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#accessory-installation-beside-pipes-2026-12-05).
- 2026-12-05: audited the remaining accessory items, separated mount reach from the wrench's sight check and enabled direct pipe clicks for the pressure safety valve. Four focused install GameTests pass, including all nine in-line fitting items. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#follow-up-audit-of-accessory-items).
- 2026-12-05: made the PSV outlet and blanketing valve inlet pipe-laying endpoints and aligned adjoining pipes with their flanges. Three focused GameTests pass. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#pipe-connections-at-fitted-valves).
- 2026-12-05: decoupled the Unicode font setting from the client's GUI scale, including Auto and the Video Settings limit. [TEST_WORLD_VISUAL_DEFECTS_REVIEW.md](TEST_WORLD_VISUAL_DEFECTS_REVIEW.md#gui-scale-and-the-unicode-font).
- 2026-12-05: updated simulator feed composition and solids, equipment control navigation and readings, and the links between DCS terminals and display walls. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md).
- 2026-12-05: fixed missing DCS pipeline connections, physical nozzle selection and obstructed automatic routes. Eight focused classes passed. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#dcs-pipeline-connections).
- 2026-12-05: labeled DCS trend scales and added sample values under the pointer. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#dcs-chart-scales-and-pointer-values).
- 2026-12-05: made the Gradle build package the mod and its sources independently of tests. The explicit verification tasks still run their suites.
- 2026-12-05: made temperature the only editable target for induced-draft water towers, confirmed natural draft stays passive and checked the simulator's drawing-only tower tile. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#water-cooling-tower-controls).
- 2026-12-05: added both water cooling tower designs to the simulator using the shared spray calculation and atmospheric balance. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#water-cooling-towers-in-the-simulator).
- 2026-12-05: exposed the radiant and convection connections directly on new simulator furnaces and retired selectable fixed-duty equipment modes. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#simulator-furnace-connections-and-duty-modes).
- 2026-12-05: wired convection to radiant on all four furnaces in the two bundled crude-unit examples. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#bundled-furnace-examples).
- 2026-12-05: traced the linked display wall's repaint and server publication paths and checked the saved test-world evidence. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#test-world-display-wall-lag).
- 2026-12-05: enabled display wall batching and cached its routed Flowsheet layout. Nineteen focused tests passed, and software replay matched cached and fresh output. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#draw-batching-and-layout-reuse).
- 2026-12-05: audited test-world generation against the batch. The physical plant remains compatible, and generated display guidance and simulator case topology have follow-up items. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#test-world-generation-audit).
- 2026-12-05: added the yard's manual display-pairing sign and split both CDU furnaces in the spawn simulator and exporter. The physical design still comes from the original sizing case. Seven focused checks passed. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#test-world-pairing-guide-and-cdu-furnace-ports).
- 2026-12-05: expanded display wall rectangles to 2–16 columns and 1–10 rows. Larger walls use a bounded framebuffer. Twenty-six focused checks and the software renders passed. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#larger-display-wall-rectangles).
- 2026-12-05: followed up on incorrect pipeline connections on the DCS and linked wall. External connections between exposed column ports and furnace coils are kept, and the pipe router accounts for the column frame and boundary runs. Thirty-three focused checks passed. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#dcs-pipe-routing-and-external-crossovers).
- 2026-12-05: improved display-wall text at the existing framebuffer resolution. The reduced-density canvas keeps native glyph sizes, and layout reserves room for the text. Twenty-eight focused checks passed. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#display-wall-text-clarity).
- 2026-12-05: switched the display wall to anti-aliased Lato Semibold with Minecraft's glyph fallback. Twenty-five focused checks passed, and Tags software previews covered all five bundled languages. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#anti-aliased-wall-font-and-locales).
- 2026-12-05: drew Tags and Trends text and trend traces directly in the world over the wall framebuffer. Twenty-four focused checks passed, and software previews covered all five bundled languages and gaps in trend data. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#display-wall-foreground-layers).
- 2026-12-05: switched the display wall to Minecraft's default font and kept the foreground layers. Four focused checks passed, and Tags and Trends previews covered all five languages with Force Unicode Font off and on. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#minecraft-default-font-on-the-display-wall).
- 2026-12-05: checked the paired crude-unit wall live with both font settings and recorded frame times. Unicode text lost thin strokes at the test position. Moving closer or returning to the standard font made the text readable. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#live-wall-font-and-frame-times).
- 2026-12-05: filtered subpixel wall glyphs, cached text vertices and limited framebuffer repaints to one visible wall per frame. Five focused checks passed, and the software replay covered all bundled languages in both font modes. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#filtered-wall-glyphs-and-paced-repaints).
- 2026-12-05: traced the negative crude-feed reading and referenced DCS meter readings to the pump discharge on mover runs. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#crude-feed-flow-sign-on-the-dcs).
- 2026-12-05: made standalone pipe flow readings direction-neutral on the DCS and its linked walls. [GUI_BATCH_REVIEW.md](GUI_BATCH_REVIEW.md#crude-feed-flow-sign-on-the-dcs).
- 2026-12-05: combined laying, resizing and painting in the Piping Multitool. Paint also applies to assembled equipment. [PIPELINE_PAINT_REVIEW.md](PIPELINE_PAINT_REVIEW.md).

- 2026-12-05: labeled the bore-editing mode Pipe Resize in the Piping Multitool.
- 2026-12-05: doubled running equipment loop reach and added metal footsteps to constructed equipment ladders. [EQUIPMENT_AUDIO_REVIEW.md](EQUIPMENT_AUDIO_REVIEW.md).
- 2026-12-05: added a Field Guide hover shortcut to JEI items and updated descriptions for equipment and tools. [JEI_ITEM_HELP_REVIEW.md](JEI_ITEM_HELP_REVIEW.md).
- 2026-12-05: added the selected split-view Items browser to the Field Guide and routed the JEI hover shortcut to it. [FIELD_GUIDE_ITEMS_REVIEW.md](FIELD_GUIDE_ITEMS_REVIEW.md).

- 2026-12-05: audited help across 14 GUI screens, updated stale tours and linked the current markers to the relevant lessons and equipment references. [GUI_TUTORIAL_AUDIT_REVIEW.md](GUI_TUTORIAL_AUDIT_REVIEW.md).

- 2026-12-05: wired the generated reflux and pumparound drives to their pumps and set each to regulate modeled head. [COLUMN_PUMP_HEAD_REVIEW.md](COLUMN_PUMP_HEAD_REVIEW.md).

- 2026-12-05: verified on a fresh column test world that all four pump-to-motor pairs had shaft and DATA links, and the running motors corrected modeled head to their targets. [COLUMN_PUMP_HEAD_REVIEW.md](COLUMN_PUMP_HEAD_REVIEW.md#fresh-test-world-check-2026-12-05).

- 2026-12-05: fixed hidden display-wall notices, moved DCS selection to each wall, defaulted all nine test-world pairs, and gave each full-block wall one rear service panel. [DISPLAY_WALL_SOURCE_REVIEW.md](DISPLAY_WALL_SOURCE_REVIEW.md).
- 2026-12-05: closed visible gaps at data and power cable sockets and aligned the targeting outline with straight offset runs. [CABLE_SOCKET_RENDER_REVIEW.md](CABLE_SOCKET_RENDER_REVIEW.md).
- 2026-12-05: enabled painting of column-owned pipes, matched equipment nozzles to their connected pipe finishes and restored fixed connector-box finishes. [PIPELINE_PAINT_REVIEW.md](PIPELINE_PAINT_REVIEW.md#column-pipes-nozzles-and-connector-boxes).
- 2026-12-05: closed the OH2 pump's bearing and casing joints and corrected the built-in conduit bends at desalters and motors. [EQUIPMENT_JOINTS_REVIEW.md](EQUIPMENT_JOINTS_REVIEW.md).

## Documents

- [EQUIPMENT_JOINTS_REVIEW.md](EQUIPMENT_JOINTS_REVIEW.md) covers the pump bearing and seal assembly and the desalter and motor conduit feeds.
- [CABLE_SOCKET_RENDER_REVIEW.md](CABLE_SOCKET_RENDER_REVIEW.md) records the saved endpoint measurements and checks for both cable types.
- [DISPLAY_WALL_SOURCE_REVIEW.md](DISPLAY_WALL_SOURCE_REVIEW.md) covers the text depth fault and the wall’s DCS source selection.
- [COLUMN_PUMP_HEAD_REVIEW.md](COLUMN_PUMP_HEAD_REVIEW.md) records wiring, head targets and verification.
- [GUI_TUTORIAL_AUDIT_REVIEW.md](GUI_TUTORIAL_AUDIT_REVIEW.md) covers GUI marker coverage, updated walkthroughs and guide destinations.
- [PIPELINE_PAINT_REVIEW.md](PIPELINE_PAINT_REVIEW.md) covers the Paint mode and verification.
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
