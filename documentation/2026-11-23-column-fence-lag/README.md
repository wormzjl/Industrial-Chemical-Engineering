# Column fence lag

Purpose: shorten the 22 s lag between a running column and the islands at its ports and utility sides, so heat exchanger networks around a column (and a later reactor) respond in seconds.

Lane: engine (`runtime/fluid/ColumnOperation`, `science/plant/port/PortAccounts`). Class: physics timing (dates of reads move; amounts stay exact).

Status: Merged into `main` as 0.37.1, 2026-11-24 (final lane on `86ce28b2d`). Built, 2026-11-23 (W0 to W4 on branch `claude/column-fence-lag-b10985`). Form A, L = 0 (owner D1, 2026-11-23); the booked owe dated at a cycle (main thread, option A, 2026-11-23; the owner may overrule); D2 taken as the plan recommends (the still keeps 440); D3 open.

## Documents

- [COLUMN_FENCE_PLAN.md](COLUMN_FENCE_PLAN.md): what reads at the fence, why a shorter fence keeps results independent of job timing, the forms (0, one cycle, following the cadence), the work packages and the owner decisions.

## Code areas

- `runtime/fluid/ColumnOperation.java`: `fence()` (0), `readyWaits`, `throughWaits`, `ready`, `portsThrough`, `due` and `wake` (the wakes after each cycle), `owe` (a booked owe dated at a cycle), `inletPlan` and `inletTarget` (the inlet floor), `outletPlan`, `heatRead`, `room`.
- `science/plant/port/PortAccounts.java`: `FENCE_TICKS` (the still's alone now), `CYCLE_TICKS`; unchanged.
- `runtime/fluid/Stills.java`: keeps 440, unchanged (D2).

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
| open, jobs at once | 0 | 1280 | 180 | 180 | 0 | 797 (480) |
| open, jobs 15 ticks late | 0 | 1220 | 140 | 140 | 0 | 810 (480) |
| preheat, jobs at once | 0 | 1280 | 180 | 180 | 0 | 598 (360) |

Preheat at L = 440: the feed stands at 313.35 K for five cycles after the step (the inlet's plan reads the level a fence
back), then 319.45, 309.86 and 301.85 K at cycles 6 to 8 (the larger feed before the larger duty), rises past the settled
313.33 K to 318.69 K at cycle 24 and settles by cycle 40. Largest departure −11.48 K at 800 ticks after the step; overshoot
past the settled value 6.12 K.

Preheat at L = 0: 313.33 K at cycle 1, then 319.44, 310.06 and 302.10 K at cycles 2 to 4, then a rise with no overshoot
(311.04 K at cycle 9, 313.03 at 19, within 0.03 K of the settled 313.33 K from cycle 30). Largest departure −11.23 K at
400 ticks after the step (was −11.48 K at 800). The ring is gone: at 440 the feed rose 5.36 K past where it settles; at 0
it does not pass it. The spike of cycle 2 (+6.11 K, the printed "overshoot") comes before the trough and is the same at
both fences (319.45 K at 440): the larger duty reaching the feed before the larger feed. At steady state the preheat is
400 J/mol at either feed rate, so "settled − before" is noise (0.03 K, 0.005 K) and the overshoot's sign means nothing.

The utilities follow 340 ticks sooner (520 → 180 ticks; 540 and 560 → 140 with late jobs). The distillate's t63 is
mostly its account's level rule (60 s of production at aim), not the fence: 1620 → 1280. `ready` never answered false in
this rig. `portsThrough`'s count after the step is the same at both fences with
jobs at once; with late jobs it fell (720 → 480; the cause not traced).
The steady values (0.25 and 0.5 mol/s, 100 and 200 W at the pumparound, 150 and 300 W at the water, 250 and 500 W
with the preheat, the preheat's 400 J/mol) are asserted.

## W2: what moved, and the checks

Every steady value stays: the W0 test asserts the same steady flows and duties at both fences (0.5000 mol/s, 200.0000 W,
300.0000 W; with the preheat 499.94 → 499.98 W, inside the 2 % the test allows for a run's last 20 cycles). References that
moved, each a transient or a time the test reads at:

| Test | Old (L = 440) | New (L = 0) | Why, and the bound |
|---|---|---|---|
| `ColumnRunTest.aBlockedProductCutsTheFeed` | under 0.01 mol arrived in the last 50 s (passed) | 0.094094 mol; the feed account 29.985734 of a full 30 mol | The inlet's gain reaches 0 only at the full account (twice its aim). At 440 it read a level 4.4 cycles old and (inferred from the code) overshot into the closed clamp; at 0 it approaches the full account by its time constant (the aim, 30 s), never past it. Asserted: the account full within 0.1 %, never past it, the arrivals under 1 % of an open valve's 25 mol. W4's inlet floor leaves the window unchanged (0.094094 mol: the account reaches the floor's level only at its end), so the bound stays; from 6100 to 7100 ticks 0 mol arrive (asserted, within 1e-9), the account standing at 29.988352 mol. |
| `ColumnRunTest.aSecondFlowValveAboveThePlanStandsOpen` | read at 5000 ticks, the line flowing | read at 4000 | The rig's closed tank fills to the port's pressure and stops the line near 4750 ticks at L = 0 (measured: 81.55 mol in the tank from 4750); at 440 it still flowed at 5000. Same assertions. |
| `ColumnRunTest.aColdFeedPassesToTheBottomsAtItsTemperatureAndAHotOneRuns` | ran again on the 340 K table after the feed turned hot | the fake's fixed table latched the column (UPSET, departs 78 %, the feed account frozen at 427.59 J/mol) | A departure trip closes the inlets at once at L = 0; at 440 the old plans kept the hot feed coming for 4.4 cycles, which (inferred) warmed the account past the trip. V3 solves the state it is given, so the fake now does too after the switch (`Fake.atTheFeed`): the column ends LIMITED (outlet, its tank full) on a table at 1193.45 J/mol, the assertions unchanged. |
| `ColumnTagsTest.aHotLongSumpCokesAndItsDepositFoulsTheTrays` | 6.374877047e5 J/kg | 6.387680300e5 J/kg (+0.20 %) | A transient: the pin sums an unsettled draw over ticks 3000 to 9000 (the test's own note). Unchanged by the booked-owe rule. |
| `ColumnRunTest.aRunningColumnTakes…` | message "a fence later, 121 s" | "on, 150 s" | Text only; the assertion (over 40 mol) stands. |

Checks of plan sections 6 and 10:

- A wake at the present tick: the column's deadline (`runDue`) runs `due`, then `ports.decide()` acts on the wakes in the
  same pass. A cycle run late from `decide` used to leave its wakes to the next decision point, after which the next
  cycle's `portsThrough` could have materialised a certified port island past them; `due` now acts on the wakes after
  each cycle, and `wake` repeats while a pass acts.
- A save written at 440 (read, not measured): `ColumnUnit.State` is unchanged and its logs reach further back than the
  reads need. The first slices read the cycles the fence hid: an outlet's plan offers its whole account once (at most 4.4
  cycles of production more), capped by `mass/seconds × TAKE_MARGIN` and `produced × clamp(mass/aim, 0, 2)`; `debit` never
  takes more than the account holds. A utility's first read takes the whole transit, its excess over the hold.
- The certificate: `IslandCertificate.Signature` holds the property revision, the policy and `REPLAY_REVISION` alone; a
  replay is `certificate.replay(committed, target)` on its interval's graph (`Certificates.java` 51 to 57), with no port
  plan read. No `REPLAY_REVISION` bump.
- The allowance for late bookings is not dead at L = 0 (plan section 7 corrected): kept, its comment rewritten.
- The booked owe (plan section 4 corrected): `ExchangerCoupling.owe` (lines 401 to 404) only adds to the transit and
  wakes nothing; a booked owe and its wake are now dated at the first cycle not yet run at or after the slice's end. In
  `room` at cycle T a booking by a slice that ends after T is dated after T and still left out.
- The new gate `ColumnRunTest.aCondensersWaterDoesNotDependOnWhenTheProductsJobsComplete` (steam and a feed step, the
  product's island 15 ticks late) books non-zero differences (1.775043e-7 J in each run) but passed on the code before the
  booked-owe rule as well as after: it does not prove the rule. No case was found where it discriminates.
- Conservation: the transit takes a booked owe at once as before; only its date moved. `closesWithDuties`, the W0 test and
  the column's conservation tests pass.

## History

- 2026-11-23: plan written from a reading of the code at `d9962368e` (0.37.0), after the owner asked for a lag that follows the solver's response. No code, no test run.
- 2026-11-23, W0: the baseline at L = 440 (`ColumnOperation.readyWaits`, `throughWaits`, test-visible, not saved; the rig's `preheat` line), the table above. Run: that one test method, passed.
- 2026-11-23, W1: the fence is one quantity, `ColumnOperation.fence()` (19 reads; the constant private, `ColumnRunTest`'s two uses read the method), still 440; `Stills` and `PortAccounts.FENCE_TICKS` unchanged. A code move: `affected.mjs select --since fd415d213` (the branch's base) named 143 `test` classes and 1 `equipmentGates` class, all passed (1074 and 26 tests); W0's printed lines identical.
- 2026-11-23, W2: form A, `fence()` returns 0; the cycle loop acts on its wakes after each cycle and `wake` repeats while a pass acts; a booked owe and its wake dated at the first cycle not yet run at or after the slice's end (option A, the main thread's decision on the premise this package found unmet); the late-booking allowance kept. New gate `aCondensersWaterDoesNotDependOnWhenTheProductsJobsComplete`; four references moved (section above). The same selection (143 `test`, 1 `equipmentGates`) passed: 1075 and 26 tests.

- 2026-11-23, W3: the code guide (`column-run.md`: the fence at 0, the wakes after each cycle, the booked owe's date, a save from 440, the slow island's pace; `column-operation.md`, `runtime-engine.md`, `batch-still.md`: the still keeps 440), the plan's sections 4 and 7 corrected with what W2 found, this README and the index row. No test run (documents).
- 2026-11-23, W4 (owner: "Add the floor"): an inlet floor. At L = 0 a blocked column's inlet gain, 2 − held/aim, only approached 0 (1e-3 at 6000 ticks in `aBlockedProductCutsTheFeed`), so its feed valve regulated a vanishing target instead of closing: the tiny-flow pattern behind the drum-island hold. `ColumnOperation.inletTarget` now plans 0 for a target under `LEAST_CYCLES` (1e-3) of the design feed at the account's molar mass: 5e-4 mol/s, 1.400670e-5 kg/s of the rig's nitrogen. No latch: the valve reopens when the account draws down. Measured: 0.094094 mol arrive from 5000 to 6000 ticks, as before (the account reaches the floor's level at the window's end); 0 mol from 6100 to 7100, the account at 29.988352 mol. New test `anInletAccountStandingFullPlansNothing`; the blocked test asserts the closed valve. A steam inlet's floor is the same fraction of the design feed, so a steam ratio under 1e-3 mol/mol plans none.

## Open items

- D3 (the reactor takes the same fence quantity from its first build). D2 taken as recommended for this batch; the owner may still ask for the still.
- The owner may overrule the main thread's option A for the booked owe.
- No gate proves the booked-owe rule: the new water-side gate passes with and without it (its booking differences, 1.8e-7 J, are too small to move a bit of the water's heat in that rig).
- Not measured in this rig: a port island at a 400-tick cadence (the plan's bursts of four cycles); the rig's islands keep a 20-tick cadence, so `ready` never answered false.
- The final lane (with the fluid GameTests of the column) has not run; it is the merge's.
- Not checked: `Stills` in detail (out of scope, D2); whether any built plant oscillates (the rig's preheat loop rang at 440 and does not at 0).
