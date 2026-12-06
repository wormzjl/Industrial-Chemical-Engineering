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
- 2026-12-06: island 1808 with its coil exchanger's partner side not moving (branch `claude/lucid-haibt-8f7aea`): one replay of the 1808 capture. A still, stopped or absent partner plans the side with no heat, as the physics wants; all four hold at 112.39, on the heater island's own failure: the last pass's iterate draws 3.3 t/s backwards out of the column-feed void at its cap, with junction 30's continuity off by 112 kg/s, at every step size. Not a capability limit and not the relay. The live case passes on a 541 K wall planned without flows (finding S1). Options F0 to F2 sent to the parent; nothing built. [STOPPED_PARTNER_REVIEW.md](STOPPED_PARTNER_REVIEW.md).

## Documents

- [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md): the desalter check, the change, its tests.
- [FEED_STOP_REVIEW.md](FEED_STOP_REVIEW.md): the feed stop and the round-deadline holds at a game's pace, the owner's options.
- [STOPPED_PARTNER_REVIEW.md](STOPPED_PARTNER_REVIEW.md): island 1808 with its exchanger's partner side not moving; the heater island's failure and fix options F0 to F2.

## Code areas

- `testworld/CrudeUnitPlant.java` (`Rig.holdCharge`, `hold`, `pumpMode`, `openCrude`, `chargeCheck`, `pump`), `testworld/ColumnTestWorld.java` (Javadoc).
- `fluidGameTest/.../ColumnTestWorldReviewWorld.java` (`assertPumpsAndWash`), `ColumnOperationReviewWorld.java` (the test world's start), `DesalterProbeGameTests.java` (probe).
- `assets/icheme/tutorial/guide.json`, `data/icheme/advancement/tutorial/control/{pump,drive,decide,status}.json`, `program.json`'s parent, `en_us.json`.

## Open

- The charge line's stop seen in the yard probe (t≈6 350 to 7 300) and the round-deadline holds of the second review run: candidates only.
- P2 (pump bores 65 and 80 mm), P3 (the pump page says when its targets are unused), P5 (island 1801's round-deadline hold), the feed valve shut in the client, the charge pump's 194 m in one stage at 900 rpm: not started.
- Merge: translation commit, code guide (test world chapter, tutorial chapter), CHANGELOG, version; the probes `DesalterProbeGameTests` and `YardDumpGameTests` leave `src`.
