# Vacuum unit: review

2026-12-22. Labels: **measured** (a run of this batch), **read** (the code), **candidate** (not checked).

## 1. Expected, from the real plant

- Atmospheric residue boils above its cracking temperature at 1 atm. At 10 to 15 kPa two thirds of it boils below 420 °C.
- The residue goes through a charge pump and a fired heater, flashes into the column, and leaves as light and heavy vacuum
  gas oil (each drawn with its pumparound), a little slop oil from the receiver, and vacuum residue from the bottom.
- A liquid cannot leave a vacuum through a valve alone: every liquid product has a pump.
- Most real vacuum columns hold their vacuum with steam ejectors: 10 bar steam through a nozzle drags the overhead vapour in
  and presses it up; the steam condenses with it and leaves as sour water. A vacuum pump on the receiver is the other way.
- Steady, per second: 63.9 kg of residue in; 2.0 kg of slop oil, 11.3 kg of light and 15.1 kg of heavy gas oil and 35.5 kg
  of vacuum residue out; 0.64 kg of stripping steam in and out as sour water. The heater gives 40 MW, the pumparounds take
  10 and 13.4 MW, the condenser 3.4 MW (the sheet, **measured**).

## 2. What the code did before

`ColumnStarts` refused every column with a top below the atmosphere. The assembly gave its draws and bottoms a valve and no
pump, so its products would have been asked to flow from 10 kPa to the atmosphere.

## 3. What was built

**The engine** (`5bb9372c2`). On a vacuum pump, each side draw and the bottoms gain a pump ahead of their valve, as the
sour water had. The column holds these pumps; each liquid product's port stands at its pump's delivery (stage pressure plus
the pump's rated head on the liquid), and the pumps' power is booked each cycle. A column on a steam ejector runs too, on the
owner's word "try use the steam ejector" (section 8). The facts gain the list of product pumps at the end of schema 37; an older save reads none.

**The unit** (`testworld/VacuumUnitPlant`). The simulator sizes it on its own sheet from the crude unit's sized residue.

| Item | Built |
|---|---|
| Feed | two thirds of the residue, 151.9 mol/s, 200 °C |
| Charge pump P-201 | 0.20 m, holds 4 bar |
| Heater H-201 | vertical, 12 × 20 m, coil outlet 420 °C at 2 bar |
| Column T-201 | 8.0 m, 12 trays, the least skirt (4 m), top 10 kPa, feed on tray 10 |
| Draws | light gas oil tray 3 (28 % of the feed's moles), heavy gas oil tray 7 (30 %) |
| Pumparounds | 3 to 1, 7 to 5; 10 and 13.4 MW |
| Condenser, receiver | exchanger 0.75 × 3 m at 40 °C, drum 2 × 5 m, reflux ratio 0.5 |
| Vacuum | steam ejector, 0.05 m suction (424 m³/h at 10 kPa), on 0.056 kg/s of steam at 10 bar and 200 °C |
| Product pumps | gas oils 0.08 and 0.10 m, vacuum residue 0.15 m; slop oil on the reflux pump; sour water on the ejector's discharge |

The ejector has no load to be sized on: the sheet's column vents no gas, and the game has no air leaking in. It is the least one
built. The review worlds build the unit on a liquid ring (model 2, 233 m³/h at 10 kPa) and on a dry screw too, with a sour water
pump of 0.05 m.

**The test world.** The unit stands 8 blocks east of the crude unit, its north edge in line. It starts by the same steps once
the crude unit's start has ended. A second Process Simulator beside the first holds its sheet.

## 4. Runs

All **measured** in review server worlds on this branch, no client.

**The unit alone on its ejector** (`review-vacuum`, run 23, in a world loaded again with the earlier units standing in it): built,
every nozzle joined, checked complete, started, heater lit, fed; no island held. Reports every 600 ticks: RUNNING on a solved
table from the sixth on. The last report:

| Stream | kmol/h | °C |
|---|---|---|
| Feed | 546.8 | 382.1 |
| Stripping steam | 127.8 | 144 |
| Motive steam | 11.1 | 200 at its source |
| Slop oil | 23.8 | 40 |
| Light vacuum gas oil | 153.1 | 219 |
| Heavy vacuum gas oil | 164.0 | 278 |
| Vacuum residue | 205.9 | 323 |
| Sour water | 138.9 | 40 |

In 685.7 kmol/h, out 685.7. Pumparounds 10.0 and 13.4 MW, condenser 3.13 MW booked (3.07 solved), charge pump
63.5 kg/s at 399.6 kPa of its 400.

**Worked as a player works it** (`review-vacuum-use`, run 20). Each upset stood for 1,200 ticks; no island was held in any, and
the column came back to three reports in a row on a solved table after each:

| Upset | Reports to come back |
|---|---|
| Column stopped, started again | 8 |
| Feed rate to 60 %, back to 100 % | 3 |
| Heater out of fuel, fuel back | 12 |
| Charge pump stopped, started | 6 |
| Residue supply lost, back | 7 |
| Motive steam lost, back: the feed stopped, "LIMITED: motive steam, 0 %, the ejector needs 0.06 kg/s of steam at 844 kPa or more" | 3 |

**On a vacuum pump**: a liquid ring (run 15) and its six upsets (run 17, the pump stopped in place of the motive steam), and a dry
screw (run 18), passed with no island held. On the final code both ran again, the ring's pump stopped and started (run 21): passed.

**Both units as the test world builds and starts them** (`review-test-world`): the crude unit came up, then the vacuum unit on its
ejector. Run 21 failed on the test's own check: it read both units once, 2,400 ticks after the second start, with no island held and
the vacuum column between two solves, as it is while its feed warms. The check now asks for three steady reports in a row of both
units, and no island held at any: run 22 passed at reports 9 to 11.

**The runs before the fixes.** Runs 1, 2 and 4 failed on the build's own faults and on the line of section 5. Run 6, in a world
loaded again, held its feed lines for good (section 5) and showed the refused state (section 6). Run 10 passed its feed for good
(section 7).

**Unit tests**: on the final code every selected class passed (810 of `test`, 16 of `holdGates`, 21 of `equipmentGates`, 5,369
tests, one of them after a missing status word was added to `en_us.json`; `StillRuntimeTest` in a run of its own, since it can crash
the Java compiler, with or without this batch). No stored reference moved. The final lane: section 11.

## 5. The feed line that held where its valve opened (fixed in the solver)

- **Expected.** The charge pump lifts the residue over the heater's convection inlet; it runs down through the coils and up
  to the column's feed valve. A vertical heater's inlet stands well above the column's nozzle, here 19 m. The line fills, stands
  full when the valve shuts, and flows again when it opens. The pump lifts so much and no more: past some flow the line's
  high point falls to the oil's boiling pressure, and the flow stays there however far the valve opens.
- **What the code did (measured).** The line held for good, on the first fill (run 2) and where the valve opened again after a
  load (run 6): `Newton line search stalled`, 20 attempts, none accepted. The column asks for up to twice its design feed when
  it starts, 128 kg/s here, so a small pump or a tall heater meets the third cause below in normal play.
- **I first blamed the high point** (oil boiling over the vacuum) and moved the plant instead: a cabin heater and a 12 m skirt.
  That was wrong. The owner asked for a unit that runs however a player builds it, and the traced passes showed four
  causes, each enough by itself (**measured** on the saved lines, replayed without a game):

| Cause | What happened | Fix |
|---|---|---|
| The pump stayed closed | Behind a shut valve the pump presses the line up to its shutoff head and is marked closed. The valve opened, the pump did not: a flow asked for through a shut line | The valve's opening puts the closed pumps of its line back on their law, in the same change (`DeviceModes.lawBehindOpening`) |
| The supply line stayed closed | At rest the pump's suction fitting stood 3 Pa to 16 kPa above the supply. That read as a flow into the supply, so the solve closed the supply line before it opened the valve, for good | The supply lines of a flow valve that starts closed and asks for flow are left open (`DeviceModes.suppliesOfOpening`) |
| The first try starts wide open | A solve with no earlier state takes a flow valve as fully open. The line then passes 151 kg/s, not the 64 asked, and its high point boils empty | Where that start fails the solve has a second one, the order an operator opens a line in: the valve shut, the line at rest under its pump, then the opening (`PassiveStepSolver.solve`) |
| More asked than the line carries | No solution as a full line at any step size | The valve regulates what the line carries full (`LineCapacity`): 136.8 kg/s here, for 150 or 250 asked |

- **The simplification in the last.** Past the limit a real line runs part full behind its high point with the valve open. The
  solver keeps the line full and takes that pressure across the valve: the same flow, and the valve reads as throttling. The
  limit is taken 1 kPa above the boiling pressure (0.13 m of oil), 0.4 % of the flow here.
- **A first form was wrong too.** With every flow valve started closed on the first try, two older tests failed: a drum's first fill
  lost a step, and a charge line held where it switched to regulation. The second start leaves every solve that succeeded as it was.
- **Replayed with the fixes** on the solver's own classes: 648 openings, none held. Heater inlets 11, 15, 19, 24 and 29 m over the
  nozzle; columns at 1.5, 4, 8, 14.7, 30, 101 and 400 kPa; pump speeds 0.6 to 1.25; 0.5 to 400 kg/s asked; the first fill and the
  opening from rest; heater out, half lit and lit; the line as the world saved it. Before, on the same saved line, every opening
  from rest held at every flow from 1 to 400 kg/s.
- **Checked against a line without a valve** (`FlowValveLineTest`, water): a riser into a void at the high point's limit
  passes 35.447 kg/s; the valved line asked for 39, 60 or 200 kg/s passes 35.447.

## 6. A saved state refused on every load (fixed)

- **Expected.** A world loaded again goes on from its saved state; nothing is solved afresh.
- **What the code did (measured, runs 6 and 8).** `fluid_checkpoint status=FACTS ... appended record 6 after 1`: one island's state
  could not be read, so the whole world's was dropped and rebuilt from the facts. Nothing the player built or put in was lost.
- **Cause (read).** `FluidCheckpointCodec` writes a plan's entry count and then its entries. The count left out the cracking
  terms of a warm coil or passage (kind 6), which T3 stage 1 added (`5cffbcdb94`), so the reader stopped early and took the
  next term for an appended record. Any island that saves such a term is refused: this unit's heater, and any other hot coil
  of residue. It is on `main`.
- **Fix.** The count includes them. The format and its number stay: a state saved with the short count is refused as before
  and rebuilt once.

## 7. A pumparound duty that never came back (fixed)

- **Expected.** A cold feed brings less vapour than the pumparounds ask to condense, so their duty is cut. As the feed warms the
  duty goes back to its set point.
- **What the code did (measured, run 10: the unit alone, built in a world loaded again).** The first solve on the cold feed cut both
  pumparounds to 50 %. The feed warmed to 650 K, every later solve failed, and the column passed its feed to the bottoms for
  the rest of the run (25 reports, 740 s on the cold table). It left that only when the world was loaded again, which
  solves the design afresh.
- **Cause (read, then replayed).** A column that passes its feed books no pumparound duty, so `ColumnOperation.relaxed` keeps the
  cut one, and `ColumnSolve`'s retries only went lower. The same column solved without a world, at 650.4 K and 80 % of the rate:

  | Pumparounds | From nothing | From the cold table |
  |---|---|---|
  | 50 % | fails | fails |
  | 100 % | solves, condenser 1.89 MW | solves, condenser 1.89 MW |

- **Fix.** Where a solve at duties below the set points fails, `ColumnSolve` tries the set points' duties before the lower shares.
  It adds an attempt only where the solve had failed, so no solve that succeeded changes. Any column with pumparounds takes
  this path; it was not seen on the crude unit.
- **The gap between half and all of the duty (fixed).** From 608 to 643 K this column solved at 100, 50, 25 or 10 % of its duty at
  no rate, so it passed its feed for good at a heater set 15 to 50 °C lower, a setting a player may well choose. The duties a
  column holds are a window that moves with the feed: too much cooling for its heat above it, too little liquid for its draws
  below (**measured**, at 60 and 100 % of the rate alike):

  | Feed | Duties that solve |
  |---|---|
  | 600 K | 50 % |
  | 608 K | 55 to 65 % |
  | 618 K | 55 to 75 % |
  | 628 K | 60 to 85 % |
  | 638 K | 60 to 90 % |
  | 643 K | 65 to 95 % |
  | 645 K and over | 100 % |

- **Fix.** A share of 65 % joins the retries, after the half, and the shares are taken off the set duties, not off a duty already
  cut. A singular step counts as a failure to retry (it did not: at 650 K and 80 % of the rate the set duties were not tried).
  Warmed from 600 to 660 K in steps of 10 K, at 60 and 100 % of the rate, the column solves at each step and ends on its set
  duties (`VacuumUnitPlantTest`).

## 8. The column on a steam ejector

- **Expected.** The ejector stands between the column and its condenser. It lifts the overhead from 10 kPa to 120 kPa, so the
  condenser and the receiver stand a little above the atmosphere: off gas and sour water leave through a valve, and only what
  leaves the column itself (gas oils, residue) needs a pump. A nozzle passes its rated steam whatever the set lifts: 0.056 kg/s
  here, 11.1 kmol/h, which leaves with the 127.8 kmol/h of stripping steam as 138.9 kmol/h of sour water and gives the condenser
  148.6 kW more.
- **What the code did (read).** Start refused it. The checked assembly asked for no motive steam line, so a set with no steam
  counted as complete.
- **What was built.** The assembly asks for a motive steam valve and for the draws' and bottoms' pumps. The column takes the steam
  as an inlet of its own, beside the feed. Its water joins the sour water and its heat the condenser. Mass, components and energy
  close from both inlets (`ColumnRunTest`, `ColumnCycleTest`).
- **Short steam.** The feed runs at the share of its rated steam the set gets, and the status names what it needs. Under 844 kPa
  the steam cannot press the overhead up to the atmosphere: the feed stops, and resumes when the pressure is back.
- **Found on the way, and fixed.** The drawing of a built column (the assembly screen, the control room's plant sheet) showed an
  ejector where a vacuum pump stands, and no product pumps; the plant sheet would have lost the motive steam line at its new
  valve.
- **Simplifications.** The set passes its rated steam at any motive pressure over 844 kPa and does not follow its load. It moves
  no air, since no air leaks in. The process simulator's sheet still shows the receiver at the column's top pressure and sizes the
  motive steam on the vent alone, none here.

## 9. A pumparound duty that stopped short of its set point (fixed)

- **Expected.** A duty cut for a cold feed returns to its set point once the feed is hot. On a feed that stays too cold for it, it
  rests at the most the column solves.
- **What the code did (measured, run 19, and the real solve replayed at steady feeds).** The duty climbed by halves, 65, 82.5, 91.3,
  95.6 %, and stopped: the last is inside the 5 % band that asks for no new solve. The coolers took the full 23.4 MW and the
  condenser gave up the 1.0 MW between. The products depended on the start: 35 kmol/h of slop oil and 195 of residue, where the
  set duties give 25 and 205. On a feed that stayed under 641 K the climb ended on a duty that does not solve, fell to 65 %
  (50 % at 600 K) and began again, without end. Both are older than this batch, and any column with pumparounds had them.
- **Fix.** The engine asks for what the coolers take as soon as the half-way step is within 5 % of it
  (`ColumnOperation.reached`). Where that does not solve, `ColumnSolve` tries the half-way step, the set points, then the duties
  of the table in force, and only then the lower shares. A climb that comes back to the table's own duties asks nothing more
  until the feed changes. It raises no alarm; the status says at what share the pumparounds run.

  | Steady feed | Before | Now |
  |---|---|---|
  | 600 K | 50 to 58 %, without end | rests at 58 % |
  | 620 K | 65 to 78 %, without end | rests at 78 % |
  | 640 K | 65 to 94 %, without end | rests at 94 % |
  | 642 K | rests at 95 % | rests at 95 % |
  | 644 K and over | 100 %, or 96 % after a colder start | 100 % |

  The rests at 600 and 620 K are read off the replay's last solved step; 640, 642 and 650 K are tested on the real solve.
- **Cost.** One or two failed solves where a climb ends under the set point, none after them while the feed stays.
- **Tests.** `ColumnRunTest.aDutyCutAtAColdStartClimbsToTheLastTheColumnSolves`, `VacuumUnitPlantTest.aClimbingDutyEndsAtTheLastTheColumnSolves`,
  every selected class (290 of `test`, 12 of `holdGates`, `StillRuntimeTest` alone). In the world (run 23): the unit built, started cold and
  held at the set duties, its products those of the set duties (section 4). The six upsets and both units together passed on the same run, with no
  island held.

## 10. Open items

- Until its feed is hot the column passes all of it to the bottoms, whose line is sized for a third of it: the feed is held back for
  one or two reports ("LIMITED: outlet"), then the column goes on by itself.
- The two pumparound coolers' water sides read "LINES NOT COMPLETE: 2 parts not in place": their water runs from a generator
  through no valve. The water flows and the coolers hold their duty.
- Neither the ejector's nor the vacuum pump's curve moves the column's top pressure: the column solves at its design pressure.
- Not seen in a client.

## 11. The merge

**The final lane** ran once, at `966e52b20` (this batch on main 0.44.1): 3,575 tests in 486 classes, none failed; chain-100 exact (every
deviation 0); 199 GameTests passed; the campaign's watch seeds 16 of 18, 14 of 14 and 30 of 36 clean, the seeds that hold (226, 514;
6, 246, 279, 431, 621, 908) the same as on main.

**Main moved during the lane** to 0.44.3: the slow tests batch (`PassiveStepSolver`, `DeviceModes`, the pump suction search, the column
solver, all "same results") and the model and texture batch. Conflicts stood in documents and the version only. In the two solver
files both changes stand side by side: main reads a pump's suction floor when it is first needed, and nothing of this batch reads
it. No second lane was run. On the joined tree (`f2a06efc4`) every test class the two sides reach passed
(3,326 tests in 459 classes, `StillRuntimeTest` alone), and both units ran in the world, steady with no island held (run 24). The campaign and the GameTests did not run on the joined tree.

- Code guide: seven chapters updated, their snapshots at `43cffbebb`. Tutorial: the ejector's page says its steam has a pipe and
  valve of its own; no guide step names a vacuum column, and "motive steam" was on screens before this batch, so no new step or term.
- Tools: none written, none left in `src/main` (`main-reach.pl`: the same six classes as before). No `tools/` folder of this batch.
- Saved formats: the facts schema stays 37 and the reader takes older images; both batches' notes stand in `FORMATS.md`.
