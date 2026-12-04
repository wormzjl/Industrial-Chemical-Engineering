# Test world pump control (2026-12-04)

**Status:** in progress since 2026-12-04, branch `claude/test-world-startup-crash-c29f8a`. Not merged.

The owner saw the test world's desalter put out no products, its wash water struggle, and both pump pages show odd set points. A check found the causes (review below). The owner then asked for the test world's pumps to run controlled, as a player sets them (target on the pump, motor on Regulate over a data cable), and for the tutorial to say clearly how a pump is controlled. Every placed pump was considered and declined (owner: "test world only").

## History

- 2026-12-04: desalter check: probe GameTest `review-desalter-probe` (`DesalterProbeGameTests`, leaves `src` before a merge) and the owner's client log. Findings and proposals P1 to P5 in [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md).
- 2026-12-04: P1 for the test world only. The charge pump P-101 and the wash pump P-102 hold their discharge (19.5 and 16 bar) through the pump's own target, their motors on Regulate pressure over a data cable; the desalter's crude and wash valves hold the flows. The charge pump's check covers both pumps; the test world review GameTest asserts it and the desalter's wash. Tutorial: four control steps on pump control, and the building step says the column moves its own pumps. Selection since `901cc7f45`: 2 100 tests pass (translation gates left out until the translation commit). Review GameTest `review-column-test-world` passes: P-101 at 1 950.0 kPa and 159.42 kg/s, P-102 at 1 600.0 kPa and 7.97 kg/s (2 866 rpm), wash 4.96 %, salt 90 % removed.
- 2026-12-04: `review-operation` hung (16 minutes at the heaters' fuel): its own copy of the start never laid the motors' power, which the test world's start does since 2026-12-01. It now runs the test world's start; it passes in a minute. The pumps' check waits for a report where both pumps flow (a yard probe caught the wash pump dead-headed while the charge line stood still). The probe builds the control yard: no MULTIPLE DUTIES. Selection after the last changes passes; both review worlds pass.
- 2026-12-04: P2 built ([PUMP_BORES_REVIEW.md](PUMP_BORES_REVIEW.md)): pump discharges 65 and 80 mm join the series (ISO 2858 / EN 733); the wash pump P-102 sizes to 65 mm at 88 % of rated (50 mm at 149 % before). Four layout rows added, none moved. Selection passes (one intended sample change, the reflection sums); both review worlds pass with the 65 mm wash pump. A saved 0.1 m pump whose design point now gives 65 or 80 mm reads at that bore with its duty kept, and the read names it, so its cells refresh. Open: D1 (at 65 mm its discharge pipe block moves one block), D2 (125 mm).

## Documents

- [PUMP_CONTROL_REVIEW.md](PUMP_CONTROL_REVIEW.md): the desalter check, the change, its tests.
- [PUMP_BORES_REVIEW.md](PUMP_BORES_REVIEW.md): P2, the 65 and 80 mm pump bores.

## Code areas

- `testworld/CrudeUnitPlant.java` (`Rig.holdCharge`, `hold`, `pumpMode`, `openCrude`, `chargeCheck`, `pump`), `testworld/ColumnTestWorld.java` (Javadoc).
- `fluidGameTest/.../ColumnTestWorldReviewWorld.java` (`assertPumpsAndWash`), `ColumnOperationReviewWorld.java` (the test world's start), `DesalterProbeGameTests.java` (probe).
- `assets/icheme/tutorial/guide.json`, `data/icheme/advancement/tutorial/control/{pump,drive,decide,status}.json`, `program.json`'s parent, `en_us.json`.

## Open

- The charge line's stop seen in the yard probe (t≈6 350 to 7 300) and the round-deadline holds of the second review run: candidates only.
- P3 (the pump page says when its targets are unused), P5 (island 1801's round-deadline hold), the feed valve shut in the client, the charge pump's 194 m in one stage at 900 rpm: not started.
- Merge: translation commit, code guide (test world chapter, tutorial chapter), CHANGELOG, version; the probes `DesalterProbeGameTests` and `YardDumpGameTests` leave `src`.
