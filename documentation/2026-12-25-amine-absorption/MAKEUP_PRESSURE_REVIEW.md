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

## 5. For the plant thread: what a rig's `refill` becomes

1. Sensor: the pressure at the top of the drum the refill names today (`Refill.drum`). Valve: `Refill.valve`, its mass flow handle.
2. Program: that tag and the set into one `Hold` with limits 0 and `most`, out to the valve. Or the simple loop on the valve: pressure, Inlet valve, the set.
3. `pressure` and `most` stay. `usual`, `kilogramsPerPascal`, `suctionFlow`, `suctionDensity`, `holdUpSeconds` and `seconds` fall away, with U-800's `refillAlso` numbers and the flowmeters and speed tags read for them alone.
4. A compressor that stands no longer matters: the loop is filled to its set before it runs, as a real one is.
5. A check valve inside a loop ends the pocket there: read the pressure on the side the make-up joins.
