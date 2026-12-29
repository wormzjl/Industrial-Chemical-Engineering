# A valve that feeds a gas space holds its pressure (S49)

2026-12-27, asked by the owner: "How does IRL hydroprocessing unit control its makeup H2 flowrate? need some automation system implemented". *Measured*: by direct call. *Read*: in the code. No Gradle run yet.

## 1. What a real unit does

The recycle loop's pressure is held, read at the cold high-pressure separator. Its controller works the make-up valve from the high-pressure header, often through the make-up's flow controller. The flow is the result: when the reactor takes more hydrogen the pressure sags, the valve opens, and the flow settles at what the unit consumes, dissolves and purges. Nobody types that flow in.

## 2. What the code did

A pressure loop had one law, for a valve that lets gas out: the valve holds the pressure before it. On a valve that lets gas in it answered PRESSURE: OUTLET ACTION. So the test world's make-up is a program of 22 blocks and eight numbers of the loop that a player would have to work out (`ControlExamples.Makeup`).

## 3. The law as built

`HoldLaws.fill`, for a control valve with action INLET on a pressure. It is the level loop's balance on gas:

  flow = flow now − gas gained since the last reading ÷ time + a quarter of the gas lacked ÷ 20 s

The first two terms are what the unit takes, whatever takes it. The last brings the pressure to its set.

- **The gas counted** (`GasPocket`): the closed vessels joined to the sensor by lines open both ways, through machines, exchangers and beds. It ends at the valve itself, at a valve that regulates or is shut, a check valve, a settled bed, a boundary, an open vessel, and at a liquid outlet that has liquid. The open-both-ways test is the one of the still lines (S48), now `Pipe.bothWays` for both. A fitting's buffer is not counted: its mass does not follow its pressure. A trickle-bed reactor's own gas is not either: its ports are boundaries, and the balance sees what it takes.
- **What it lacks**: `GasBlanket`'s own law of the gas a vessel lacks at a pressure (`gap`, one function for both), each vessel at its own pressure moved by the set less the reading. In kilograms of the make-up gas.
- **Two valves on one pocket** share the correction: see 4.
- **A sensor on a pipe** works: the walk starts at the line's end, or past the valve on the valve's own line. On the valve's inlet side it says CHECK FLOW DIRECTION.
- **NO GAS BALANCE** where the sensor's vessel is full of liquid. A vessel that holds nothing yet is not refused: it has all its room to fill, else no plant would start.
- **A program**: a pressure tag wired straight to a `Hold` and on to the valve is the same law on any of the valve's three flow and pressure handles, within the hold's limits (a flow's limits; on the pressure handle none apply). Where the lines do not tell the valve's side, as in a loop, the pocket does. A cascade of two holds stays on the search law.
- No saved format changes. The sample is state, two numbers more than a level's.

**Three things differ from the order**, each from a measured trace:

| Order | Built | Why |
|---|---|---|
| The whole lack over the horizon | A quarter of it | With the whole, one cadence of dead time made the drum swing between 117 and 160 bar for good. With half, it went 37 % over on a fill. A quarter is the most that does not overshoot there |
| The balance on the gas's mass | On the gas its pressures stand for | A drum filled fast is warm; as it cools its pressure falls at constant mass, and the loop stood 0.5 to 2 % under its set for minutes |
| Kilograms of the vessels' own gas | Of the make-up gas, or their own where lighter | A recycle gas weighs twice the hydrogen that comes in, so the correction would be doubled |

## 4. The tests

Hydrogen from 160 bar into 10 m³, a decision each 20 s of process time (5 s of play), solved by the engine. A cadence at 0.5 kg/s is 12 % of the drum: the dips are the drum's size, not the law's.

| Case | Most over | Within 0.5 % after | At the end |
|---|---|---|---|
| a. 100 to 138 bar, 0.5 kg/s taken | 0.23 % | 12 cadences | 0.03 % off, 0.502 kg/s |
| b. The outlet doubled to 1 kg/s | 0.01 %, dip 14.3 % | 12 | 0.001 % off, 1.000 kg/s |
| c. A loop: compressor to a second 10 m³ vessel and back, 100 to 138 bar | 0.18 % | 11 | 0.04 % off; the gas read is the two vessels' sum |
| c. Its outlet doubled | 0.01 %, dip 7.5 % | 10 | 0.003 % off |
| d. An empty source, fed 20 cadences later | none | 12 | Never asks more than at first |
| e. A cadence of dead time, 100 to 138 bar | 1.9 % | 24 | 0.05 % off; from empty to 100 bar it goes 5 % over |
| f. Set lowered to 120 bar | asks nothing | 8 after the outlet opens | 0.04 % off, dip 10 % |
| f. Two valves, the outlet doubled | 0.01 %, dip 14.3 % | 12 | 0.593 and 0.407 kg/s |

**Two valves**: unshared they cannot stand. Each takes the other's flow for the pocket's own, and the poles' product is −1 (*computed*). So each corrects half, and the two do together what one does alone. They keep the split they met; if one runs dry the other takes all.

**Counts**, U-300's saved layout: 13 nodes walked a decision at most, of its loop's 28. The reader finds 1.40 kg a bar in that loop, the number its make-up program was given by hand (1.4e-5 kg/Pa).

`PressureFillLawTest` (on `PressureFillRig`), `GasPocketTest`, `ProgramRunTest.aPressureOnTheValveThatFeedsItIsANativePair`, `ControlOutputsTest`. The existing control, screen and rig classes pass as they were; three tests that start the game's language class need Gradle, and `LanguageFilesTest` waits for the translation commit (one new English line).

## 5. Second part: a machine's suction

### What the mod's loop does, against a real one

A real loop is one gas space, and its separator or its suction drum tells the hydrogen it lacks. In the mod an absorber or a purifier in the loop takes only the gas over its own pressure, so it holds the separator there. What the loop lacks shows behind it, at the compressor's suction, and that is lines without a vessel: the law of section 3 found nothing to balance (*measured* by the plant thread on the three loops, commit 1d05e4a1e).

### The term

A machine draws a volume, so at a higher suction pressure it draws more mass. `GasPocket` now gives `drawn`: for each gas machine that open lines join to the place the pressure is read, with no other machine between, its suction volume flow times the moles of gas a cubic metre lacks at the set, in the make-up gas's mass. The volume flow is the one it passed in the last solved interval; a machine that runs and passes nothing yet (an empty loop) counts at its set or rated flow; one that stands draws nothing. `HoldLaws.fill`:

  flow = what the balance finds + a quarter of the gas lacked ÷ 20 s + a quarter of what the machines will lack in draw at the next reading

- With vessels alone nothing changes; with both, both terms. Two loops on one pocket share this term too.
- A line without a vessel is refused no more where a machine stands on it. While the machine stands nothing is asked, for nothing takes the gas.
- The law still reads its own sensor and crosses no unit's port.

**One thing differs from the order: the draw is taken a reading ahead** (its lack now, less what it changed by since the last reading). The order's form, p(next) = p + share × (set − p), holds where the other inlet does not follow the compressor. In a loop it does: what the compressor draws more comes round again, so the make-up adds up, as it does in a vessel nobody counted. *Measured* on the rig, the compressor's draw less 0.1 kg/s given back a cadence later, mixed over one cadence of the loop's vessels:

| Law | Within 1 % after | One cadence of dead time |
|---|---|---|
| A quarter of the lack now | 77 decisions | swings by 30 % for good |
| Half of it | 37 | the same |
| All of it | 16 | the same |
| **A quarter of the lack a reading ahead** | **29** | **80, and it stands** |

*Computed* over 30 loops (gas back after 1 to 15 cadences, mixed over 1 to 15) and the open case, each with and without the dead time: the quarter a reading ahead is stable in all, and near the best of 42 pairs of share and lead. A loop whose gas came round with no mixing at all would swing under any law of this kind; the mod's loops have drums, heaters and beds.

### The marks

0.05 m³/s drawn at 120 bar, 0.45 kg/s; hydrogen from 160 bar; a decision each 20 s of process time.

| Case | Most over | Within 0.5 % after (h: 1 %) | At the end |
|---|---|---|---|
| a. Lines alone, from empty, 0.3 kg/s from the second inlet | none | 19 (1 %: 16) | 0.004 % off, 0.1535 kg/s |
| b. The second inlet halved | none, dip 34 % | 18 | 0.003 % off, 0.3035 kg/s |
| c. The same two, a cadence of dead time | none | 32, 32 | 0.1 % off |
| d. With a 2 m³ drum on the suction | none, dip 17 % | 16, 13 | 0.001 % off |
| d. The same, a cadence of dead time | none, dip 26 % | 19, 19 | 0.003 % off |
| e. The machine stopped: nothing asked. Started again, no second inlet | none | 29 | 0.02 % off, 0.453 kg/s |
| f. Read on the discharge | no draw counted | | |
| h. A loop, its gas mixed over 1, 3, 15 cadences, from empty | 33, 23, 10 % | 29, 33, 51 | 0.002 % off |
| h. Its use doubled | 8, 2, 0 %; dip 24, 13, 4 % | 22, 23, 29 | 0.001 % off |
| h. The two, a cadence of dead time | 33 to 17 %; 25, 9, 0.3 % | 80, 73, 61; 70, 58, 38 | under 0.5 % off |

- **From empty a loop goes over its set**: while its vessels fill, the suction needs more make-up than the loop uses, and that gas comes round. 33 % is the source's own pressure. The slower the loop, the less.
- **Section 4's cases**: the drum's and the two valves' are the same to the digit. The loop's moved, for its compressor draws from the drum: 0.18 to 0.19 % over and 11 to 10 cadences at 138 bar, 10 to 9 with the outlet doubled.
- **Counts**: U-300's saved layout, 13 nodes walked at most as before; 8 from its compressor's suction.

## 6. For the plant thread: what a rig's `refill` becomes

1. Sensor: a pressure transmitter on the compressor's suction line, where the make-up enters, behind the absorber or the purifier. Valve: `Refill.valve`, its mass flow handle.
2. Set: the sheet's pressure at that suction.
3. Program: that tag and the set into one `Hold` with limits 0 and `most`, out to the valve. Or the simple loop on the valve: pressure, Inlet valve, the set.
4. Of `Makeup` only `pressure` and `most` stay. `most` also bounds what a start sends over the set.
5. The compressor has to run for the loop to fill: with it standing nothing is asked.
6. A check valve between the transmitter and the make-up's tee, or between it and the compressor, ends the space there: put the transmitter on the compressor's side with the tee.

## 7. A make-up that goes round first (2026-12-29)

- **Expected.** Hydrogen let in behind a recycle compressor goes through the reactor before it reaches the separator, some cadences later. A controller has to be slow enough for that.
- **What the law did [M].** U-300's separator swung between 46.15 and 46.65 bar for good, nine cadences round, its make-up between 0.017 and 0.063 kg/s. The law's balance takes a change of the valve as arrived
  within the cadence, so it answered its own moves: with a detour of two cadences its poles lie outside the unit circle [C].
- **The cure.** `GasPocket.round` says that the valve lets its gas in behind a machine, where no vessel of the pocket stands before a unit's port takes it. There the law keeps an estimate of what the pocket takes and
  renews a tenth of it a cadence (`ROUND_PART`), and a cadence brings a twentieth of the lack, not a quarter (`ROUND_SHARE`). Elsewhere nothing changed.
- **Chosen by calculation [C]:** gas 1 to 7 cadences late, mixed over 1 to 8, draws of 2 to 30 % of the pocket a cadence: all 110 cases stand. With 8 cadences and one of dead time 12 of the wider 200 do not.
- **[M] on the rig** (`aMakeupThatGoesRoundFirstComesToRest`, U-300's draw and drum, gas 1, 3 and 6 cadences late): at rest within 0.1 % on its set; from empty, with a valve of twenty times the use, 2.8, 4.8 and 7.2 % over;
  the use half as much again dips it 3.2 to 3.7 %.
- **Found on the way:** the walk did not mark the node just behind a machine. A valve that enters there counted as outside the pocket, and a vessel there could be counted twice. Cured.
- An absorber's gas space in the loop counts as the loop's gas, and the make-up covers what its solvent takes (`aLoopWithAnAbsorberIsHeldAtItsSet`).

### 7.1 Three answers (2026-12-29, facts only)

**What makes a valve "such a valve".** One test of the lines, `GasPocket.read` (`science/fluid/network/GasPocket.java` 92), all three true:
1. the valve's outlet belongs to the pocket (`feeds`);
2. the walk from the sensor reaches it only through a machine (`side`: what was reached before the first machine was crossed);
3. open lines from the outlet, no machine between, meet no vessel that takes gas (`meets`, 96): only a unit's port stands there.

No tag, no kind of unit. A make-up behind a compressor with a vessel there is no such valve (`aMakeupThatGoesRoundFirstComesToRest`, its last lines). `HoldLaws` reads it at 215 and 441.

**Where the two numbers come from.** They are chosen, not derived. A linear model of the loop (`tmp/fill-law/w.py`; gas late by 1 to 8 cadences, mixed over 1 to 8, draws of 2 to 30 % of the pocket a cadence, with and without a cadence of dead time)
was run over 66 pairs of numbers in three forms [C]. Of its 110 cases with a detour up to 7 cadences in all:

| Part renewed a cadence | Share of the lack | Unstable of 110 | Median cadences to a tenth of the dip |
|---|---|---|---|
| 0.1 | 0.05 (built) | 0 | 61 |
| 0.1 | 0.02 / 0.03 | 0 / 0 | 133 / 93 |
| 0.15 | 0.05 | 0 | 52 |

0.1 with 0.05 leaves 12 of the wider 200 unstable, 0.15 with 0.05 leaves 21. A detour longer than some seven cadences (140 s of process time) is not covered.

**With the make-up at the recycle compressor's suction the case would not arise.**
- That line is joined to the separator by open lines and the absorber's gas space, and the walk goes through both (`GasPocketTest.aPocketRunsThroughAContactVessel`). Hydrogen let in there takes the place of gas the machine would draw from the separator,
  so the pressure answers within the cadence and the ordinary law holds *(read; the suction cases of `PressureFillLawTest` show it for a suction drum)*. V-503 lets its gas in so today.
- It would have to join behind the purge's branch, or 1 % of it leaves with the purge.
- The price *(computed)*: the recycle machine carries the make-up too, 10 % more gas in U-300 and 33 % in U-400, some 110 kW on K-401. The train's last stage goes to 1.05 times 138 bar for 152, some 15 % less, about 160 kW at its 1,080. The two nearly
  cancel, and K-401's and K-301's sizes would have to be looked at.
- `ROUND_SHARE`, `ROUND_PART` and `GasPocket.round` would then have no user in the test world. A player may still build it the other way.

## 8. U-300 alone on the new sizes (N4, 2026-12-29)

*Measured*: batch `review-hydro-diesel`, 38,200 ticks, commit `4756f6aca`; no missed mark, no safety valve open.

| | |
|---|---|
| Come-up | hydrogen to R-301 at tick 501, wash water 504, oil 1,301, levels at their sets 2,701, stripper gas 3,757 |
| At rest | D-301 46.5 bar, make-up 0.052 kg/s, no purge on pressure; T-302's gas 1.35 ppm of hydrogen sulfide (1.45 on the sheet, limit 5); hottest thermowell 319 C |
| Make-up out for 600 ticks | D-301 falls to 43.9 bar |
| Oil out for 600 ticks | 41.4 bar, then 49.7 when the oil is back; the safety valve opens at 52.5 |
| Wash water out for 600 ticks | P-302 stops: 0 rpm, 0 kW, suction at 1.0 bar. It starts by itself when the water is back; D-301 does not move |

**Valves under a loop that are built open** *(read)*. Quench valves were, and took all of U-400's gas; they are now built shut (`f6b54d949`). Still built at their flow at rest: the make-up valves and purges, whose loop reads a vessel's own gauge from the
first tick; the exchangers' throttles (E-501, E-503, E-505, U-400's bypass), which wait for a line's probe but only move heat; the two reboilers' condensate valves, at their most on purpose. Level valves and the water make-up are built shut.

**Not covered:** U-600 and U-700 were not run on the new sizes; U-400 and U-500 wait for their new form.
