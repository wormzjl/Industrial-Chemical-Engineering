# Column fence lag

Purpose: shorten the 22 s lag between a running column and the islands at its ports and utility sides, so heat exchanger networks around a column (and a later reactor) respond in seconds.

Lane: engine (`runtime/fluid/ColumnOperation`, `science/plant/port/PortAccounts`). Class: physics timing (dates of reads move; amounts stay exact).

Status: Planned, 2026-11-23. Nothing is built. The owner chose form A (no fence, L = 0) on 2026-11-23; D2 and D3 are open.

## Documents

- [COLUMN_FENCE_PLAN.md](COLUMN_FENCE_PLAN.md): what reads at the fence, why a shorter fence keeps results independent of job timing, the forms (0, one cycle, following the cadence), the work packages and the owner decisions.

## Code areas

- `runtime/fluid/ColumnOperation.java`: `FENCE_TICKS`, `ready`, `portsThrough`, `inletPlan`, `outletPlan`, `heatRead`, `room`, the wakes.
- `science/plant/port/PortAccounts.java`: `FENCE_TICKS`, `CYCLE_TICKS`.
- `runtime/fluid/Stills.java`: the same constant, out of scope.

## Response to a feed step

`ColumnRunTest.aFeedStepReachesTheProductsAndTheUtilities`: a running column (the rig's nitrogen, everything to the
distillate, a water-cooled condenser and a pumparound cooler of 400 J/mol) steps its feed from 0.25 to 0.5 mol/s at tick
8000 (a feed loop's plan lifted). Each rate is taken over the last cycle (100 ticks), sampled every 20 ticks; "t63" is the
first sample after the step at which it passed 63 % of its change, in ticks after the step. Waits: how often `ready` and
`portsThrough` answered false over the whole run (after the step in brackets); each decision point that looks again counts.
"preheat": the pumparound cooler's cold side is the feed line, the feed entering at 300 K; its temperature is the arrivals'
enthalpy per mole over each cycle at 1.5 bar.

| Case | L, ticks | Distillate t63 | Condenser water t63 | Pumparound t63 | `ready` false | `portsThrough` false |
|---|---|---|---|---|---|---|
| open, jobs at once | 440 | 1620 | 520 | 520 | 0 | 771 (480) |
| open, jobs 15 ticks late | 440 | 1680 | 540 | 560 | 0 | 1176 (720) |
| preheat, jobs at once | 440 | 1640 | 540 | 540 | 0 | 582 (360) |

Preheat at L = 440: the feed stands at 313.35 K for five cycles after the step (the inlet's plan reads the level a fence
back), then 319.45, 309.86 and 301.85 K at cycles 6 to 8 (the larger feed before the larger duty), rises past the settled
313.33 K to 318.69 K at cycle 24 and settles by cycle 40. Largest departure −11.48 K at 800 ticks after the step; overshoot
past the settled value 6.12 K. The distillate's t63 is mostly its account's level rule (60 s of production at aim), not the
fence. The steady values (0.25 and 0.5 mol/s, 100 and 200 W at the pumparound, 150 and 300 W at the water, 250 and 500 W
with the preheat, the preheat's 400 J/mol) are asserted.

## History

- 2026-11-23: plan written from a reading of the code at `d9962368e` (0.37.0), after the owner asked for a lag that follows the solver's response. No code, no test run.
- 2026-11-23, W0: the baseline at L = 440 (`ColumnOperation.readyWaits`, `throughWaits`, test-visible, not saved; the rig's `preheat` line), the table above. Run: that one test method, passed.
- 2026-11-23, W1: the fence is one quantity, `ColumnOperation.fence()` (19 reads; the constant private, `ColumnRunTest`'s two uses read the method), still 440; `Stills` and `PortAccounts.FENCE_TICKS` unchanged. A code move: `affected.mjs select --since fd415d213` (the branch's base) named 143 `test` classes and 1 `equipmentGates` class, all passed (1074 and 26 tests); W0's printed lines identical.

## Open items

- D2 (the batch still), D3 (the reactor).
