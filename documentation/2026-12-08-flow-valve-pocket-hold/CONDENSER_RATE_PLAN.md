# Plan O1: every utility side is owed its heat at the duty's rate (2026-12-08)

The owner chose this plan ("Plan O1") for the GameTest the final lane failed (`GAMETEST_WARM_REVIEW.md`), and then
asked for the whole task to be finished and merged as a minor version. Labels: **measured** (the probed run),
**read** (code, records), **toy** (`tmp/condenser-rate/toy.mjs`, scratch, no solver), **candidate**.

## 1. Expected, and what the code does

- **Expected.** A condenser gives its duty to its cooling water continuously, a reboiler's heating gives its duty
  continuously: 1.938 MW into 21.85 kg/s is a steady outlet 21.22 K above the inlet.
- **The code (read, `ColumnOperation.heatRead`).** The column books each 20 s cycle's heat into the transit as one
  lump. A side's slice reads the transit as of its start. A pumparound's cooler is handed at most the rate asked
  over its slice (`owedOverSlice`, F2 of 2026-11-28); the condenser's water and the reboiler are handed all of it,
  to the outlet's bound.
- **Measured:** the water takes a whole lump (3.876e7 J) in one 14 to 18 s slice and nothing in another; the outlet
  swings between 298.5 and 327.2 K.
- **Toy**, a lump every 100 ticks, slices as the probe logged them: the lump rule reproduces the run's booked heat
  within 0.05 % of a lump, and the test's window reads 22.45 K at one start and 20.96 K at the next (the lane's
  failure and a pass). Over every phase and slice lengths of 14.4, 16.2 and 18 s the window's mean is -4.8 % to
  +7.0 % off; the test allows 5 %.

## 2. The two readings

- **F2 (2026-11-28, `../2026-11-27-port-lines-and-desalter-unit/README.md`):** the cooler got the rate rule after a
  world run showed its lumps; "the condenser's water and the reboiler read all that is owed, as before". The record
  gives no reason against the wider rule; `aPumparoundCoolerIsOwedItsHeatAtTheDutysRate` pins the condenser's part.
- **Physics:** all three exchange heat continuously. The lump is the column's booking interval, not a property of
  the equipment.

## 3. The change

`ColumnOperation.heatRead`: the cut applies to every utility kind, on the heat's magnitude.

```java
// before
if(utility.kind()==Utility.Kind.PUMPAROUND)due=owedOverSlice(due,asked,seconds);
// after
due=utility.sign()*owedOverSlice(utility.sign()*due,asked,seconds);
```

- A reboiler's due is negative (its side gives). `owedOverSlice` passes a negative due whole, so the reboiler takes
  the call on `sign()*due`. `asked` and `excess` are already stated on `sign()*due`.
- A due of the other sign (more taken or given than owed) passes whole, as today.
- The relay is unchanged: it applies `transitDue` over the slice up to the bound (`ExchangerRelay` 451 to 480,
  read). `asked` (the rate a valve the column sets carries, U2) is unchanged.
- The Javadoc of `Utility`, `heatRead` and `owedOverSlice` states one rule.
- No saved format: the transit is saved as before; `Owed` and `Debt` are memory only.

## 4. Effects in numbers

| | Lump rule | Rate rule | Source |
|---|---|---|---|
| The water's rise in a slice | 0 to 28.97 K | 20.96 to 21.22 K | toy, every phase |
| The test's 243 s mean against Q/(m c_p) | -4.8 % to +7.0 % | within 0.1 % | toy |
| Heat in transit, steady | 0 to 3 lumps (measured 7.7e6 to 1.2e8 J) | at most 1 lump (3.9e7 J) | measured; toy |
| A backlog B above a lump and a slice | taken at once, to the bound (1.37 times the duty here) | taken at the duty plus B/240 s, to the same bound | read |

- **The one choice the physics does not force:** a backlog drains over the hold (240 s), the cooler's form, where
  today the condenser takes it as fast as the bound allows. With the hold full (12 cycles) the first slices are
  bound-limited either way; the tail is an exponential of 240 s where it was a ramp of about 650 s. Taken as one
  rule for all three; open to the owner's veto.
- With no table and no rate (a stopped or cut column) a side is handed due x dt / 240 s per slice where it took all.
  What is left in transit when a unit is removed is booked as destroyed energy, as today.
- The column's hold (`room`, 12 cycles) is unchanged; the steady store is about one lump of it.

## 5. Ruled out

- O2 (the test's window on whole cycles) and O3 (the test checks energy): test only; the swing stays in the game.
- Handing out only the newest lump at the rate and a backlog at the bound: a second rule beside the cooler's.
- Any change to `HEAT_TOLERANCE`, `SETTLE_TICKS` or `MEAN_TICKS`.

## 6. Tests and references that move (candidates until the build)

- `ColumnRunTest.aPumparoundCoolerIsOwedItsHeatAtTheDutysRate`: its last assertion ("the condenser's water is handed
  all its transit") states the old rule. On that rig a slice is one cycle, so it may still hold; it is restated to
  the cooler's assertions for the water (handed at most the rate over the slice).
- `aPumparoundCoolersCutHandsALumpOutAtTheRate`: gains the giving side (a negative lump in five equal parts).
- Column, exchanger and plant tests that read a utility's outlet per slice, and their printed lines: each moved
  reference is listed with its old and new value.
- `ColumnOperationGameTests.warms`: unchanged, expected within 1 % at any phase.

## 7. Build and verification

1. The change, its Javadoc, the two tests; `column-run.md` and `heat-units.md` in the code guide; a changelog line.
2. The classes `affected.mjs select --since acd8b2cbf` picks, by the lane's filter file. A `FULL` line is reported.
3. The GameTest batch `column-operation` alone, once.
4. The lane again, `bash tools/merge-lane/lane.sh head`, on the final code: it runs what changed since the first
   lane, and the GameTest step, which has no stamp. Its full set is the phase that failed (13 lumps).
5. Then the merge to `main` as a minor version (the owner's word).

Done: the change as section 3, no hold and no conservation failure in the picked tests, the GameTest green in the
batch and in the lane's set, every moved reference listed, the lane green.
