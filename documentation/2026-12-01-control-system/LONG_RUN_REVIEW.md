# Long run of the test world with the control yard (brief 24)

One run of 72 000 ticks (one hour at 20 ticks a second) after the plant's start, on 00ca841b1 (the control-perf branch
with the batch branch's cable fix, a5db36177), 2026-12-03, 15:02 to 16:03. Harness `tools/column-soak/`
(`ColumnSoakReviewWorld`, `ticks=72000`). Outputs in the control-perf worktree's `tmp/control-long-run/long/` (not
tracked). Every number is measured from those files unless marked *read* (from the code) or *candidate*.

## Summary

- No hold in 72 000 ticks: `column_soak done ticks=72000 held=false`. 25 islands, 19 953 accepted steps, 0 rejected.
- The start ran to its end with the yard beside it: drive, fuel, fill and warm reached; the yard was built at the start's
  valve step, its pads cabled at about online tick 510 and `control_yard done` at 15:03:11.
- Pads: every pad's cable joined, no "No free cable path", no example stopped. The station bound 12 of 21 sockets on this
  tree; the wall thread's fix (3e8d421c0, `YardKit` asks `PlantBuilder.port` by the unit's origin) came after it.
- Against `ControlExamples`' table: examples 1, 2, 4 and 7 hold their points within the band for the whole hour; example
  8 cycles 18.8 to 80.1 % with a period of 1 433 ticks; examples 3, 5 and 6 do not reach their points (rows below, as they
  are; the main thread names their causes: 3 the sizing against the time factor, 5 and 6 the cascade's and the override's
  holds).
- The soak reads 17 panels: 8 controllers (all of the yard; the crude unit has none) and 9 stations. 16 hold one status
  for the hour; one, example 5's, changes status 500 times.
- The times to each point are not in this run: the soak's first row is at online tick 6 227, about 5 700 ticks after the
  yard was built, and examples 1, 2, 4 and 7 are already in their bands there.

## The examples against the table

Tags by fitting order and each pad's reading list (*read*). "In band" is the table's band; the steady value is the mean,
least and most of the last 20 % of the hour (ticks 57 600 to 72 000).

| # | Reading | Table | Steady (mean, least..most) | In band |
|---|---|---|---|---|
| 1 | level LT-0011 | 50 % ± 2 | 50.0 %, 50.0..50.0 | the whole hour |
| 1 | feed FT-0010 | 2 kg/s | 2.000 | the whole hour |
| 2 | pressure PT-0013 | 2.00 bar ± 2 % | 2.000 bar | the whole hour |
| 2 | feed FT-0012 | 0.05 kg/s | 0.050 | the whole hour |
| 3 | level LT-0016 | latched, then drained to empty | 100 %, 100..100 | no: full for the hour |
| 3 | feed FT-0014, drain FT-0015 | 0 until Reset, after the drain | 0, 0 | flows 0, tank full |
| 4 | A FT-0017, B FT-0018 | 4, 1 kg/s ± 2 % | 4.000, 1.000 | the whole hour |
| 5 | hot FT-0019 | 2 kg/s | 2.000 | yes |
| 5 | cold FT-0020 | 2 kg/s | 2.05, 0.30..3.80 | no: swings |
| 5 | mix TT-0021 | 52.5 °C ± 1.05 K | 53.2 °C, 47.5..59.3 | no: swings |
| 6 | refill FT-0022, cold FT-0024 | 2.5, 4 kg/s | 2.500, 4.000 | yes |
| 6 | hot FT-0023 | 2.5 kg/s | 2.43, 0.00..6.00 | no: swings |
| 6 | level LT-0025 | 20 % ± 2 | 19.5 %, 14.9..23.9 | no: swings |
| 6 | mix TT-0026 | 46.2 °C | 44.1 °C, 32.6..55.5 | no: swings |
| 7 | supply FT-0027 | 3 kg/s, duty pair open | 3.000; P1 1.247 bar, P2 1.114 bar | the whole hour |
| 8 | level LT-0032 | 20 to 80 %, period 282 s | 49.4 % mean, 18.8..80.1 | cycles |

Example 8's period: 50 upward crossings of 50 %, periods 1 400 to 1 500 ticks (sampled each 100), mean 1 433 ticks,
71.7 s of play at 20 ticks a second. The table's times were process seconds then: at the game's time factor of 4
that is 287 process seconds against the table's 282 (+1.7 %; the factor is *read* from the main thread's note on
example 3, not checked in this run's rows). Feed and drain alternate at 5 kg/s, each half the time (mean 2.5 kg/s
each).

## Since this run

- The run's examples are the rigs before the resize: every flow in the table above is the one before `21b04a2ce`
  (merged at `237b2d82f`), which divides each by 4, and the table's times were process seconds.
- Examples 3, 5 and 6 are fixed or open since, as the batch README's line of 2026-12-03, 15:35 says (3 fixed by the
  resize; 5 and 6 open items for the owner).
- The station's sockets: the wall thread's fix (`3e8d421c0`) and the cabin heaters' rig fix (`a7856e261`, the power
  block off the data socket's cable cells) came after this run; a short yard run on each tree then cabled 20 of the
  21 sockets, the desalter's the only one left out (below).
- The harness's alarms gap stays a proposal.

## Controllers and alarms over the hour

- Controllers (the 8 panels with settings, all on the yard's pads): LIC-1 (example 1) and PIC-2 (example 2) CONTROLLING
  in all 720 rows; five program boxes CONTROLLING in all rows; example 5's controller (5c73cae7) CONTROLLING 318 rows,
  LIMITED HIGH 254, LIMITED LOW 148, 500 changes.
- Stations (9: the eight pads' and the main one) carry no settings ("null" status), as expected.
- The crude unit carries no controller in this test world.
- Alarms: the harness records no alarm rows; the beacons and the alarm list are not in this run (a harness gap, below).

## The plant

- Islands: 25. Statuses over the hour: FULL in 13 271 of 18 000 rows; STEADY (no flow, or replaying) in most of the
  rest; 418 rows WAITING ("an exchanger's other side changed"), 687 SOLVING; no HELD. One island reads FULL with a
  notice the whole hour: "outside data range: Methane liquid viscosity extrapolated above 600 K at pipe at -13781754,
  -50, 4308042 (+7 more)" (an extrapolation notice, not a hold).
- Counters: 19 953 accepted steps, 0 rejected, no rejection reason in any row.

## Holds

None. The hold capture (`first-hold.txt`, `soak-hold-<tick>/`) stays unproven: no hold occurred in this version's runs.

## What the run shows for the plant and the harness (mine)

- The two cabin heaters' data sockets are blocked by the rig's creative power block (`CrudeUnitPlant.Rig.power` takes the
  terminal box's first free face, which is the data socket's cable cell): a rig fault, fixed after this run.
- The desalter's data socket faces its own vessel in every heading: an equipment layout defect, reported to the main
  thread, not fixed here.
- Harness gaps: no alarm rows; the times to each point need rows from the yard's build, not from the start's end. Both are
  proposals for the next soak, not built.
