# Network faults found by the shared hydrogen unit

Faults of the fluid network, found 2026-12-27 and 28 while the reaction test world's plants ran on U-800. No rule names a unit or a
device. Header rule: ed1859978 (rising half) and f735b0d36 (falling half). Oil film rule: b1b2e032b.

## 1. A header whose spillback stays shut

**Expected.** U-800's product comes on: the valve before the first compressor may pass 1.415 kg/s, the header's user takes a set
1.344 kg/s, and the import (156 bar, behind a check valve) has nothing left to give and shuts. 0.070 kg/s too much enters the header, so it
rises from 156 bar until the spillback opens at 160. The spillback returns gas to the first compressor's suction, which rises to the unit's 22
bar, where its valve stands wide open and passes only what the user takes. Steady state: 1.344 kg/s in and out, 1.610 through the
compressors, 0.266 round the spillback.

**What the code did** (*measured*: save `U-800-2901`, island 647). It held the network from tick 2,800: with every way into the header a set flow
and the spillback shut, the pass has no root. `DeviceModes.openForLevel` saw 0.070 kg/s too much but could open only an inlet valve, and the
header's one inlet is a compressor. It did not know a shut pressure valve.

**The rule** (`openForLevel`). A failed pass whose set flows do not balance moves one valve, the one the pressure reaches first. The balance is asked
of the group first: the junctions joined through movers and pressure valves (`groups`). What goes round a spillback changes no balance of its
group. Where every group balances, the same is asked of each pocket. A regulating valve counts with its set, for a failed iterate may stand where it started.

| The set's pressure | What moves, in the order the pressure reaches it |
|---|---|
| rises: more comes than is taken | the shut pressure valve with the lowest set out of it opens and regulates, where that set is under the inlet's pressure; else the inlet from the lowest pressure stands open |
| falls: less comes | the regulating spillback with the highest set, back into the same group, shuts; then a one-way line in opens that the solve shut on the pressures it started from, the one from the highest pressure; then the outlet into the highest pressure stands open |

**The mirror was needed** (*measured*). The rising half alone, as first committed (ed1859978), let the save's network commit two cycles and hold again from
tick 3,000. There the unit gives 0.362 kg/s for the user's 1.344. The header must fall from 160 bar: its spillback shuts, and at 156 the
import opens and gives 0.982. The code opened the user's valve instead, with the import shut and the spillback asking for 160 bar.
Two forms of the falling half that did not do:
- *Reading the iterate's flows.* A pass that fails at its first point leaves the valve's old 1.344 in the iterate, and the balance looked closed.
- *Leaving the import to the next step.* The step solved without it; the interval solver then saw the import stand over the header and made the step again with
  it open from the old valve modes, which has no root.

**The case as ordered** (a falling pocket fed by a shut pressure valve) does not exist (*read*): every pressure valve (`PressureValve`, a `ControlValve` on
`PRESSURE`) holds the pressure **upstream** of it and opens on that alone. A reducing valve is a flow valve whose set a control loop moves.
Not built: the rising half's one-way line, a line out that the solve shut because its receiver stood higher. An inlet then stands open for one step, and the
next step's start opens the line.

**Proof.** `UnbalancedValveSetTest`, no test-world class:
- a header with a shut back-pressure valve at 155 bar and 0.2 kg/s too much: it opens, holds 155 bar and takes the 0.2;
- a header behind a compressor with the spillback into its own suction: the import shuts, the spillback opens, the steady state above; then the unit gives 0.36, the
  spillback shuts and the import gives the rest at 156 bar;
- the four older cases stand.

The saved world runs 3,000 ticks on from the hold: no hold, 174 steps of 174 accepted.

## 2. A trace of oil that refuses a junction its gas

**Expected.** Where wash water meets D-401's gas in U-400, 351 K gas and 313 K water make 42 mol of gas and 13 of water at 306 K.

**What the code did** (*measured*: save `U-400-1901`, island 1425). It accepted the step with that junction as water alone, 72 % of its moles hydrogen
"dissolved" in it, at 166 K; the two junctions behind it at 206 and 259 K. The gas reached D-402 as a liquid, D-402 stayed at 1 bar
for 500 ticks, and a later step held. The phase check did see that the gas was missing, and its equilibrium was right: 306.0 K, gas,
water and 1e-6 mol of oil. The junction's own split starts with all three laid out. The oil empties on the way, the split fails, and a
split that fails refuses every phase proposed, the gas with the film.

**The rule** (`StepPhaseRules.phaseCheck`). A proposed phase of a junction's start that is under the vanishing share is folded before the split.
The film is refused as before; the gas stands. No amount is lost: the oil joins the phases that stay.

**Proof.** `OilFilmJunctionTest`: that junction's amounts and enthalpy give gas and water at 306 K, its amounts to 1e-12 mol. The replay of
island 1425 commits.

**Open, not built: a failed split still accepts a point without its gas** (*read*). Any other failure of the split (its iteration limit, a poor
start) refuses all proposed phases for the rest of the solve (`foldedPhases`), and nothing asks an accepted point whether a refused phase is
still wanted: the equation gate judges only the rows of the phases laid out. Two forms to weigh:
- refuse only the phase that emptied and ask the split again with the others;
- refuse the step, not the phase, where the accepted point lacks a phase its equilibrium holds a large share of.

## 3. Solver work before and after

Counters, no times. The held cycles are one island's; U-300's are its whole saved world, 15 islands, from an ordinary run.

| Run | Active-set passes | Step attempts (accepted) | Residual evaluations | Holds |
|---|---|---|---|---|
| U-800, the first held cycle | 174 to 7 | 20 (0) to 3 (3) | 2,764 to 81 | 1 to 0 |
| U-800, 3,000 ticks on | to 186 | to 174 (174) | to 902 | to 0 |
| U-400, the held cycle | 234 to 52 | 49 to 18 (16) | | 1 to 0 |
| U-300 from tick 11,001, 1,000 ticks | 1,221 to 885 | 259 (154) to 198 (152) | 104,921 to 64,347 | 3 to 0 |
| U-300 from tick 19,201, 600 ticks | 495 to 499 | 117 (105) to 118 (107) | 51,766 to 42,032 | 0 to 0 |

## 4. A valve that gets less than its set, and the end behind it that lent the rest

**Seen** (*measured*, joined world with V-503 on K-501's suction). The hydrogen network, one island of 112 nodes over U-800 and the three
loops, is held from tick 3,504 to the end: "no result within the solve limit" of 45 s. X-801 stands with it and the loops run dry.

**Expected.** V-503 brings K-501 some 2.2 kg/s. R-501's quench takes its 0.94, the rest goes through the port to R-501's top. While K-501 gives
less than 0.94, the quench valve stands wide open and passes what there is; nothing comes back out of the reactor.

**What it did** (*read* from the replay's passes; save `tmp/u800-hold/joined-1`, island 9668):

1. The first point has K-501 at its largest pressure ratio and 0.004 kg/s. The quench held its set all the same, so 0.94 kg/s ran backwards
   out of the reactor's port.
2. A port is a one-way end: it was shut for the rest of the solve.
3. K-501 then came to 2.16 kg/s. The quench went back to its set, and with the port shut nothing took the rest: the matrix is singular.
4. The header rule of section 1 did not see it: it counts a mover with the failed iterate's flow, which Newton had set to 0.94, and found the
   discharge in balance.

**The two points of K-501 are no fault of its law** (*measured*). The machine's curve has one flow for each pressure ratio. 0.004 and 2.155 kg/s answer two
statements of the step: between them the solve gives fittings new phases or new contents and starts again.

**The rule** (`DeviceModes.starvedBehind`; `shutHere` in the step solver). Two halves:
- A flow valve that asks its pocket for more than the others bring stands wide open *before* the one-way end that lent the rest is shut, and the end is shut with it.
- A one-way end that a converged point shut is given back when the same solve states its step anew.

## 5. A back-pressure valve that drew gas back through its compressor

**Expected.** A back-pressure valve holds the pressure ahead of it by what it lets out. Where that pressure falls under its set, it shuts. It never draws
gas back to raise it.

**What the code did** (*measured*: the same replay with section 4's rule, held at tick 3,600). V-503 regulates into K-501's suction. D-503 fell under V-503's set, so the
valve's row asked for gas out of K-501. At that point both flows are negative, and the pass shut the machine first: it is asked before the valve. V-503 then held D-503's
pressure with no flow to do it by: no root.

**The rule** (`DeviceModes.askedBack`). A mover that runs backwards keeps its law while the pressure valve that feeds it regulates on a reversed flow. The valve shuts, and the
mover is judged again on the point without it.

**Proof of both.** `UnbalancedValveSetTest`, networks of a few nodes: `aStarvedValveOpensBeforeAOneWayEndShuts` and `aValveWhoseSetAsksForGasShutsBeforeItsCompressor`.

**The replay** commits from 3,504 to 4,000 and is held there again. It is no longer the plant: it runs without columns and control boxes, so nothing makes up what the loops
use, D-503 stands at 97 bar, and X-801's movers, its spillback and its import go through their modes without end. The joined world is the proof.

| Run, 1,700 ticks | Active-set passes | Step attempts (accepted) | Holds |
|---|---|---|---|
| section 4 alone, held from 3,600 | 1,727 | 949 (905) | 4 |
| both, held at 4,000 | 3,262 | 996 (939) | 4 |

## 6. Every line filled anew at a reactor's first new compound

**Expected.** R-501 starts to make a compound its network does not list. The network is compiled again with a longer list. Nothing in a pipe moves for that.

**What the code did** (*measured*, U-500, ticks 3,100 to 3,164). The water in the effluent's network of 37 nodes went from 847 to 8,594 kg. 11 kg of wash water were booked
in that time and 521 left. The slug drove D-502 to 4.24 bar and stopped P-501.

**Cause** (*read*). A compile states each device as its page has it: a valve a control box works has no source there. The network it is compared with ran that valve on the
box's flow. Seven such valves made it "another line", so every fitting was filled from the balance's guess. Two faults stand in this:
1. a line nobody edited lost what it held;
2. the fill was booked **not at all**: since D46 a compile's sizing booked nothing. Only what first reaches an empty fitting had a record.

**The cure** (`LineCarry`, called by `PhysicalRegistry`):
- A device is compared on the law it last ran (`RanPlans.lawsAsRan`), a valve on its box's source among them. A device the player edits is taken as edited.
- Fitting by fitting: one that joins the same runs as before keeps its inventory itself, on the new list, to the bit: moles, energy, tags, solids, and the mark of a line
  nothing has reached. Before, a carried fitting was sized anew on its old state.
- Any other fitting is filled as before, and the fill is one `MINT` record at the fitting: what it holds after less what it held before. A fitting the edit takes away has a
  record of minus what it held. The records go out with the first interval of the new island.

It names no unit. No saved format moves: a save made between a compile and its first interval, at most one interval, keeps the fluid and loses those records.

**Proof.** `LineCarryTest`, a network alone: two valves on control boxes, one of them shut on a still branch, oil with its own sulfur.
- a new compound: every fitting as it was to the bit, the last interval carried, nothing booked, on a running line and on one resting on its certificate;
- a pipe laid in a wider bore: its fittings are filled with their `MINT`, the others are as they were, and what the network holds changes by what its records say, to 1e-9.

## 7. A network compiled anew under other names

**Expected.** A compile that changes no line of a network leaves its running point: the next step goes on from it.

**What the code did** (*measured*, joined world, tick 13,546). The hydrogen network, 112 nodes and 115 pipes, was compiled anew on the same lines. It had no last interval after it, and was
held in its first one-tick step.

**Cause** (*read*, and *measured* on the saves before and after). A compile numbers the nodes it adds itself, an in-line device's far side or an open safety valve's outlet, from minus one up through
all it compiles. This time it compiled other networks beside it than the time before: 25 nodes went from -4475..-4499 to -3487..-3511. `PassiveNetwork.sameLines` asks for the same node ids, so the network
counted as another line. Its fittings kept what they held (section 6), its last interval was dropped.

**The cure** (`LineCarry.named`, ebf3c531f). A network that is an original's over again, the same runs between the same nodes with only the compile's own nodes named otherwise, takes the
original's names. No saved format moves.

**Proof.** `LineCarryTest.aLineCompiledAloneAfterOneWithOthersIsTheSameLine`: two lines with filters laid in one compile, then one compiled alone: every fitting and the last interval as they were.

**Open.** The hold itself is not reproduced: replayed on the valves' and machines' own sets, the cold one-tick step solves in one attempt and 154 Newton iterations, with every reactor inlet open. The reviews' pacing
(1a5b8df80) is a *candidate*: while one solve ran on, results already finished were not drained and counted as past their limit.

## 8. An opened valve that gave back a check valve elsewhere

**Expected.** T-502's gas valve opens into K-501's suction. The hydrogen header, two valves away, stands at 160 bar, and its import from 156 bar stays shut behind its check valve.

**What the code did** (*measured*: save `joined-6`, tick 4,100). The solve gave the import back in the pass the gas valve opened in. Gas ran out of the header at 20 to 300 kg/s in the iterates, the pass failed
at each step size, and the network was held for over 45 s of work, try after try.

**Cause** (*read*). A valve that opens takes back the closures its line got from the pressures the solve started from (`OneWayClosures.reopenLine`). The line was walked over everything open, a regulating
valve too: through the loop's back-pressure valve and its make-up valve into the header.

**The cure** (7f776e113). The walk ends at a valve that regulates: past it the flow it sets, or the pressure it holds, stands whatever the line does. It still goes through a machine and a valve that stands open.

**Proof.** `UnbalancedValveSetTest.anOpenedValveTakesBackItsOwnLineAlone`; the replay:

| Tick 4,100 of the hydrogen network | Before | After |
|---|---|---|
| Step attempts (accepted) | 16 (4), held | 4 (4) |
| Active-set passes | 191 | 29 |
| Residual evaluations | 16,421 | 3,225 |

**After both**, the joined world passed its review once (joined-7): two holds, at 707 and 1,000 while the networks fill, and none after. The next run, on the make-up's new time (516abcb4d), was held
again: section 9.

## 9. Open: the hydrogen network held as the first oils come

Five of six joined runs were held between ticks 3,300 and 3,610; only joined-7 was not. The saves are in this worktree's `tmp/u800-hold/`.

| Run, tick | Save | What the replay shows (*measured*) |
|---|---|---|
| joined-8, 3,408 and 3,409 | `j8-3607`, `j8-4208` | over 45 s. At 3,409: 153 passes, 10 valve changes, 56 Newton solves that end without a root, 18,673 residual evaluations with the trace on; of 143 phases proposed 141 are refused |
| joined-5, 3,607 | `joined-5` | over 45 s. 468 passes, 240 valve changes: another kind, valves that open and regulate in turn |
| joined-6, 3,400 | `joined-6-3501` | solved, dear: 14,016 residual evaluations, 48 solves without a root, no valve change |
| joined-4, 3,307 | none | |

**The trace of `j8-4208`** (*measured*; 18.2 s asked of 112 nodes; with the trace on it ends in 29 attempts, 19 accepted, just inside the 45 s). Work is counted in calls of the thermodynamic state, 3.95 million.

| Passes | Number | State calls | Share |
|---|---|---|---|
| converged, or left for a change before that | 97 | 588,000 | 15 % |
| no root: a phase emptied | 27 | 1,571,000 | 40 % |
| no root: other | 29 | 1,791,000 | 45 % |

- **No split fails.** The suspect was the open item of section 2, a failed split that refuses every phase after it. Of 244 splits none fails. The 240 refusals are each a film of oil on eleven fittings of hot hydrogen, median share
  1.6e-7, judged under the vanishing share of 1e-6 on its own. They are right, and cheap.
- **A phase that leaves is not struck.** A fitting starts the pass with a trace of water or gas (D-503's inlet, node 106, 0.7 % water; node 24, 0.03 %) that the step takes away. The Newton drives its share to 1e-15, 1e-40, 1e-283 and
  stalls: the phase balance stays off by one same amount in every compound (0.170), the sign of a phase that cannot stand there. Then the phase is folded and the next pass converges. Nearly every step begins with one, at 55,000 to 90,000 calls.
- **T-501's feed valve opens on a line that stands still.** The line runs from D-504 (1.83 bar) over its heaters' crown, 14 m up, to T-501 (1.72 bar). As D-504 fills, the valve (pipe 41) opens on next to no head. In seven attempts, at steps of
  0.37 s and more, no pass after that has a root: the first fittings behind D-504, on both sides of an exchanger (35 and 104), go to 270, 384, 98 and 2,090 K in the iterates where all they could take is oil at 326 K, and the pressures to 90 bar. 1.93
  million calls, 49 %. At 0.19 s it opens, once. The temperature of a heated fitting at a flow of 1e-9 kg/s is the *candidate*.
- Of the 153 passes' last stalls the fitting held in 23 cases the phases its own equilibrium has, in 20 one too many, in 8 one too few, in 4 both, in one its equilibrium was not found.
- **U-500 alone** does not meet it in the saves there are (`u5-3250` to `u5-3350`): 3 attempts of 3, 22 to 34 residual evaluations. None of them holds the feed valve's opening.
- Tried in the replay and refuted: a fitting stated full in one step begins the next so. It saves nothing.

A replay of `j8-3607` needs the control boxes' sets from the later save (`hold.laws`): on the compiled graph's own, every valve at 0, the step solves in 5 s. Later in that run, from 3,875, the Jacobian is singular;
whether that is a cause or follows from the network standing still while its neighbours ran on is not shown.

**A, a phase that leaves** (28 December). As first built (fb05b845c) a pass ends at the first accepted point that holds a phase of a fitting under the vanishing share, the next pass goes without it, and a phase the converged point gives back
refuses the step. Five standing tests failed on it, one of them with a hold. The point that empties a phase is a trial and can be far from any state (steam at 1 kPa, gas at 72 K), so a phase that stands is struck too. *Measured*:

| Form | Standing tests that fail | `j8-4208`, million state calls (3.95 before) |
|---|---|---|
| first point, given back = refused step (as built) | 5 | 2.85 |
| 3, 5 falling points in a row | 2, 1 | 4.24, not run |
| 8 falling points in a row | 0 | 3.73 |
| first point, next pass from the pass's own start, given back = refused step | 4 | not run |
| first point, next pass from the trial point, given back = it stands | 2 | not run |
| first point, next pass from the pass's own start, given back = it stands for the rest of the solve | 0 | 0.75 |

The numbers of failing tests are of those five, for the forms between. **Built** (b35bfa51a): the last form, and a pass that fails without the struck phases gives them all back too (a fitting nearly all water, held as gas by one trial, has no
root without its water). Each phase is struck and given back once at most, so there is no cycle, and no point is accepted without a phase its equilibrium holds. 3,441 selected cases pass. Six replays per save, each at another
interval length (0.90 to 1.07 of the save's), without a wall clock; million state calls:

| Form | `j8-4208` | `joined-6-3501` | `j8-3607` |
|---|---|---|---|
| before | 3.87 to 3.96 | 2.24, 5.33 (two runs) | not run |
| as built | 0.83 to 0.86 | 0.56 to 1.63 | 6.09 (one run) |

**`StarvedRegulatingValveTest`** compared the outlet's mean with the feed within 2 %. Before the rule it was 198.249 kg/s for 198.1, with fb05b845c 193.832, the drum gaining the other 4.27. The old run was not at rest either: both swing by some
90 kg a slice, the outlet between 180 and 220 kg/s, and only the swing's phase at the window's start differs (278.8 kg in the drum, or 6.2). The 2 % held for the test's one case: the old code misses it in 5 of 28 feeds and targets, by
2.3 to 5.3 %, and the mass closes in each. The test closes the drum's balance now, to 1e-6.

**B, the feed valve** (*measured*). The flow is not the cause: the exchanger side behind D-504 (pipe 107) gives the same heat per kilogram at 1e-9 and at 1 kg/s, and its wall stands at 325.7 K. The heat curve was. It is sampled on the
liquid the fitting held as the step began, and the law read the arriving liquid's enthalpy on it. At 1e-9 kg/s an inlet at 330.2 K took 165 kJ/kg, one at 311.6 K 189, and fitting 104 went to 386 K behind a wall of 325.7 K.

**Built** (4113345fc, `HeatCurve.inlet`): a fitting's stream, all liquid (one or two) or all gas, of another make than the curve's is read at the curve's enthalpy of its own temperature. Under 1e-4 of mass share moved it is read as before, to the
bit; from 2e-4 wholly by its temperature. Gas beside liquid is read as it was: its temperature does not say how much is gas. `OtherStreamHeatTest`: a gas oil on a naphtha's curve, 82 kJ/kg apart, takes 0 at the wall's temperature
(82.4 kJ/kg before). 5 K over and under, the duty is within 6 % of the one on its own curve at 1e-9 and 1 kg/s. At 20 kg/s it is 1.62 times that, for the film is the held, thinner liquid's; the curve is sampled again on the converged
point. The heat booked is the heat the stream takes, to 1e-9. 2,107 selected cases pass, no reference moved.

It is right, and it does not end the hold. Six replays per save again:

| Form | `j8-4208` | `joined-6-3501` | `j8-3607` |
|---|---|---|---|
| A alone | 0.83 to 0.86; 1 step refused | 0.56 to 1.63; 0 or 1 | 6.09; 19 |
| A and B | 2.74 to 2.78; 3 | 0.96 to 1.33; 1 | 4.08 to 4.10; 16 |

**What still costs: a step is lost at fittings 35 and 104, and solved on** (28 December, *measured*, one traced replay per save on A and B).

- The first failed pass of an attempt has its worst row at 35 or 104 in 9 of 11 attempts, on both sides of the exchanger as the feed valve opens. Fitting 62 is never the first. It fails only in passes that start from a failed one.
- A pass after a failed one starts from the failed iterate, with a phase folded. There 35 starts at 952, 1,798 and 36 K, where all it can hold is oil and water at 326 K, and 62 at 230 to 280 K.
- Of 11 attempts with a failed pass 10 end refused. One recovered, after a single failure. The work after an attempt's first failure is 59, 54 and 55 % of each save's state calls.
- The loop already refuses a step after 6 failed passes in a row, 3 at an interval's first sizes (`FAILURES`, `SHORT_FAILURES`). Those counts were read from captures in which each emptied phase was a failed pass. A strikes it now without one.

Forms tried on A and B, million state calls over the six replays; accepted and refused steps are the same in every form:

| Form | `j8-4208` | `joined-6-3501` | `j8-3607` |
|---|---|---|---|
| none | 16.6 | 6.6 | 24.5 |
| a failed pass gives back the last strike alone | 19.7 | 9.6 | 31.4 |
| the opened valve's line starts at its law's flow | 11.1 | 6.6 | 24.5 |
| the same, for every open line that stood still | 14.8 | 5.9 | 28.6 |
| after a failure the next pass starts from the pass's own start | 13.4 | 5.9 | 32.2 |
| **two failed passes in a row allowed** | 10.0 | 4.4 | 23.5 |
| **one failed pass in a row allowed** | **7.7** | **4.0** | **17.4** |

The two forms that start the line at a flow do not test the cause found below: on `j8-3607` neither gave fitting 35 a water phase.

**Not built: one failed pass in a row in place of 6 and 3.** It was ruled on the condition that no solve elsewhere needs more. 118 solves of the selected tests converge after two or more failed passes in a row (95 after two, 21 after three,
2 after four), in 12 classes: `LevelLoopBlanketStartTest` (54), `StarvedRegulatingValveTest` (24), `DropLegColdStartTest` (14), `FlowValveCapacityTest` (11), `HydroLoopWorldTest`, `CondensingSteamTest`, `BlanketDrainWorldTest`,
`StillLineWorldTest`, `ShaftCouplingTest`, `FlowValveLineTest`, `StillLinesTest`, `UnbalancedValveSetTest`. The limits stand. Counted with a scratch print on 6870116ca; whether a test would fail at the lower limit was not run.

### The line from D-504 to T-501

**What lifts the oil: D-504's own pressure.** Neither the sheet nor the rig has a pump there. The sheet's drum stands at 8 bar, and in U-500 alone it does from 4,300 ticks after the settings on. T-501's nozzle stands 5 m over the drum and 9 m under
the crown, so a line full of oil is a siphon: the crown adds nothing while it holds. The line passes oil from 1.717 (T-501) + 0.519 (6 m of oil at 882 kg/m3) = 2.236 bar at fitting 35 on, which is 2.12 bar in D-504's gas. At the start the
drum rises from 1.3 to 8 bar in 1,600 ticks, and its feed valve stands open at 1.82 bar already. The line answers at 2.12.

| `j8-3607`, the failing start | Height, m | Pressure, bar | T, K | Gas, % of volume | Density, kg/m3 | The fitting holds, kg | The line behind it would hold, kg |
|---|---|---|---|---|---|---|---|
| D-504, oil nozzle | -56 | 2.120 | 325.2 | 87 (drum) | 882 (oil) | 2,063 (drum) | 803 |
| 35, before E-506 | -57 | 2.239 | 325.7 | 0 | 882 | 1.00 | |
| 104, behind E-506 | -55 | 2.065 | 325.7 | 0 | 882 | 1.02 | 1,153 |
| 41, the crown | -42 | 0.941 | 325.8 | 0.7 | 875 | 1.00 | 5,091 (coil) |
| 107, 42, the crossover | -44, -46 | 1.113, 1.286 | 325.7 | 0 | 882 | 1.00 | 109 |
| 108, behind H-503 | -57 | 2.237 | 325.7 | 0 | 882 | 1.00 | 5,091 (coil), 2,511 |
| 27, the feed valve | -51 | 1.717 | 325.7 | 0 | 882 | 1.00 | |

The drive over the line is 0.002 bar. It gives 0.17 kg/s. 0.01 bar more gives 0.9, 0.18 bar 9.8.

**What has no root** (*measured*). The oil in the line holds 0.04 % of water, by moles. What D-504 sends is oil and water, 62 %. Fitting 35 begins the step with oil alone, so the pass is laid out without a water phase. The worst row is 35's
energy row, then its composition. The first iterates of the pass at 0.74 s:

| Iterate | Flow, kg/s | 35: T, K | Moles | Water, % | Energy row | Composition row |
|---|---|---|---|---|---|---|
| 1 | 0.294 | 325.7 | 3.346 | 0.04 | 0.418 | 0.0485 |
| 2 | 0.292 | 325.7 | 3.346 | 0.00 | 0.416 | 0.0483 |
| 3 | 0.290 | 325.7 | 3.348 | 0.00 | 0.412 | 0.0479 |
| 4 | -0.045 | 324.4 | 3.616 | 0.00 | -0.011 | 0.0001 |
| 5 | 0.105 | 324.7 | 3.481 | 0.02 | 0.145 | 0.0173 |
| last | 0.007 | 326.9 | 3.606 | 0.00 | 0.021 | 0.0012 |

The first moves take the little water out where the row asks for more, then turn the flow round, for a line at rest is the other way to close the row. Nothing gives the fitting the phase: a failed pass proposes none.

**What the step of 0.19 s has that the larger ones have not.** Its first pass fails too (324 to 323 K, 15.5 % of water in one liquid, energy row -0.013). A later pass converges on a point of no use, 19 kg/s with D-504 at 2.59 bar, for its valves
do not regulate yet. The phase check of that point gives 35 and 104 their water, and 41 passes later the valves stand and the step ends at 0.165 kg/s, 35 with 9.7 % of water, 0.6 % of its volume. No step after it has a failed pass, up to 2.25 s.
Over the three saves every attempt that was refused with the line open began with 35 as oil alone (10 of 10). The fourteen that began with water in it had no failed pass. Four began with oil alone and were accepted.

**Not shown:** that a pass laid out with the water from the start has a root at the larger steps. *Candidate* for the cure: `StartSeeds.arrivingPhases` reads the start's flows, and a line that stood still has none. A still line whose drive is
forward would seed its fittings for what its donor sends.

**Where it flows** (`j9-end`, D-504 at 3.22 bar, 10.1 kg/s; no save of U-500 alone at rest is left, so its profile at 8 bar is not read): 35 at 3.32 bar, 326 K, oil with 0.8 % of water by volume, 885 kg/m3; 104 at 3.12 bar, 515 K, 84 % gas,
128 kg/m3; the crown at 2.85 bar, 95 % gas, 43 kg/m3; 108 at 1.84 bar, 530 K, 75 % gas; the valve at 1.72 bar. Once E-506 is hot the riser is light and the line no longer needs the siphon.

### The joined world on A and B (joined-9, 680fe2eb6)

It failed. The hydrogen network and U-500's loops in it stand still from tick 4,300 (3,700 after the settings) to the end at 12,924.

| Unit | Last mark reached, ticks after the settings | joined-7 |
|---|---|---|
| U-300 | all, 4,559 | 4,531 |
| U-400 | the last, distillate, at 7,801: over 6,000 | 5,201 |
| U-500 | unconverted oil, 3,503; not reached: off gas, naphtha, column water, jet fuel, diesel, levels | 4,826 |
| U-600 | all, 3,228 | 3,068 |
| U-800 | all, 2,901 | 2,735 |

| Held network, tick | In the replay: before A; A; A and B (million state calls, six interval lengths) |
|---|---|
| hydrogen, 900 | refused at every length in all three (7.4 each) |
| 9625 (a unit's wash water and let-down drums), 1,000 to 1,012 | refused at every length in all three |
| 9642, 1,532 | solved in all three, 0.17 |
| hydrogen, 3,600 to 3,684 | solved: 13.6; 18.0; 8.3 |
| hydrogen, 4,300 on | solved: 14.9; 13.6; 13.7 |

- The two rules did not make the early holds: the code before them refuses the same saved steps. joined-7 had 9625's too, once.
- The feed valve's opening was passed. In the last hold 14 of 29 failed passes stall at two fittings of gas alone, 74 (K-801's suction header at 22 bar) and 100 (behind H-502, no flow), whose phases are right. 73 % of the calls come after an attempt's first failure.
- The world's solves end at the 45 s; the replay of the same save solves in 19 s with the trace on. What differs is not shown. *Candidate*: the control boxes' sets, which the replay takes from the saved graph.
- U-500's relief, by the review's samples every 600 ticks: 0 at 2,343, 2.77 kg/s at 2,943, 0 after the stop. The kilograms vented from 2,401 to 3,000, the relief per 3,000 ticks and R-502 at 6,000, 12,000 and 18,000 cannot be read from this run.

Saves: `tmp/u800-hold/j9-1001`, `j9-1101`, `j9-1607`, `j9-3701`, `j9-4401`, `j9-end`; log `tmp/hydrogen-unit/runs/joined-9.txt`.

### The still line laid out with what its donors send: tried, not built

A fitting that nothing reaches at the start's flows takes, on each open connection of a line that can flow, a quarter of its mass of what the neighbour sends that the pressure drives from (both where the drive is under 1e-3 of the pressure).
Read from the start's neighbours (C1), or one fitting after the other (C2). C1F and C2F also start the line at its law's flow. Million state calls over the six replays; steps accepted and refused at the save's length:

| Form | `j8-4208` | `joined-6-3501` | `j8-3607` |
|---|---|---|---|
| none | 16.6; 9 and 3 | 6.6; 7 and 1 | 24.5; 17 and 16 |
| C1 | 12.8; 9 and 3 | 24.4; 16 and 8 | 5.6 a replay (4.1); 17 and 16 |
| C2 | 20.9; 13 and 4 | 19.0; 12 and 4 | **5.7; 7 and 2** |
| C1F | 14.8; 9 and 3 | 24.7; 16 and 8 | 5.3 a replay; 17 and 16 |
| C2F | 13.9; 9 and 3 | 19.4; 12 and 4 | 13.9; 9 and 6 |
| C3 | 20.9; 13 and 4 | 19.0; 12 and 4 | 5.7; 7 and 2 |
| C4 | 12.4; 9 and 3 | 18.2; 7 and 1 | 5.7; 7 and 2 |

- `j8-3607`: the cause was right. Fittings 35 and 104 begin with water, and of 25 failed passes one is left.
- The other two: the valve opens inside a solve, with the line's flows still at 0. The leaving-phase rule strikes the water of 35, 104 and the crown in the first iterates, and 35 fails again without it. Failed passes: 14 to 21, and 7 to 27.
- So the condition for building it is not met: attempts with the line open are still refused with failed passes, and `joined-6-3501` costs three times as much.
- C3 (ruled): when a valve of a fitting's line changes its mode within a solve, the strikes made on that line are forgotten and the line is laid out again. It is C2 to the last state call on all three saves: nothing on the feed line is struck before its valve
  opens. The strikes come in the passes after it, on the layout C2 already gives there. Only valve 69's line (fittings 24 and 25) had strikes to forget.
- C4 (own variant): C3, and the opened line keeps the phases it is laid out with until a pass converges. `j8-4208` costs a quarter less than the head and `j8-3607` is cured; `joined-6-3501` solves as the head does at two of six lengths (1.3 million) and refuses 7 steps at the
  other four (3.3 to 4.4 million, where the head has 1.0 to 1.2). Not built.

### The hold at 4,300 (joined-9)

**The event.** The hold before it, 3,600 to 3,684, stopped R-502: its bed was booked 100 ticks ahead of the network, its effluent account filled, and its hydrogen inlets shut. P-502 stopped on lost hydrogen, and K-502 ran against shut valves
at no flow. In the slice from 4,300 R-502's inlet opens again, wide, with its effluent asking for 61 kg/s where 30 is normal.

**What has no root** (`j9-end`, 4 s). The step solves with the inlet shut. The inlet opens, and 5.5 kg/s go into R-502 through the make-up line, for K-502 stands still. The hydrogen header falls from 160 to 156 bar. The pass still holds the spillback
at 160 bar into K-801's suction, and a valve that holds a pressure its header cannot reach draws gas back.

| Iterate | Product valve to 74, kg/s | Spillback, kg/s | 74: bar, K | 74: composition, energy row | 100: K | 100: energy row |
|---|---|---|---|---|---|---|
| 1 | 28 | -26.4 | 21.98, 349 | 19.8, 25.9 | 678 | 0.05 |
| 2 | 1,910 | -26.6 | 9.79, 348 | 18.8, 24.5 | 678 | 0.05 |
| 3, 4 | 1,830 | -25.8 | 0.97, 345 | 17.3, 22.8 | 678 | 0.04 |

The worst row is the product valve's flow, then 74's composition and energy. The pass stalls at the third iterate. 74 is K-801's suction header at 22 bar: gas at 160 bar's rate runs back out of it, and its pressure falls to the floor. Then the loop opens the eight valves
that regulate, and 100 (behind H-502's coil) begins the next pass at 2,047 K. Its energy row stands at 36.0, 35.8, 35.4, 35.2, 35.1 over five iterates.
The replay gets through at 0.25 s with 94 passes, 11 of them failed.

**World and replay.** The replay from 12,924: 12 attempts, 8 accepted, refused at 4, 2, 1 and 0.5 s; accepted at 0.25 s (on its second start), 0.5, 1, 2, 3.7, 5.1, 6.0 and 1.4 s; 175 passes, 29 failed, 2.29 million state calls. **The world's counters are not kept**: a job past its limit returns
nothing, and the log has only the hold. After each hold the engine halves the slice, 100 ticks down to 1, and then waits longer between tries (read
in `IslandCoordinator.hold`); the log has 12 holds at 4,300, each at the limit. The replay of those shorter slices, state calls and steps accepted and refused:

| Slice, ticks | 100 | 50 | 25 | 12 | 6 | 3 | 1 |
|---|---|---|---|---|---|---|---|
| `j9-4401`, million | 2.47; 8, 4 | 2.31; 6, 4 | 2.31; 5, 4 | 2.23; 5, 4 | 1.98; 5, 4 | 2.02; 5, 4 | 1.36; 5, 4 |
| `j9-end`, million | 2.29; 8, 4 | 2.24; 6, 4 | 2.21; 5, 4 | 2.30; 5, 4 | 1.99; 5, 4 | 1.66; 5, 4 | 1.35; 5, 4 |

- The cost is the opening itself, not the slice: halving saves at most 45 %, and four steps are refused at every length.
- *Inferred*: a slower machine does not explain the world. Its one-tick tries would need 55 to 60 % of the first one's work, and all 12 failed. The world solved a harder job than the replay.
- The control boxes' sets, and the plans of the ports the replay has no unit for: settled by the next run's log (below).

**The 45 s** is the engine's own limit, `solver.deadlineMilliseconds` (45,000; at most 60,000), wall clock from the job's admission. A player's world has it. When it passes, the network stays at its last state and is tried again after a cadence, 125 ticks
here, on half the slice; everything else goes on. The device's screen shows the engine's words in the warning colour, `HELD: no result within the solve limit`, untranslated and without a remedy. Units on such a network run on what they last read, and then stop, as R-502 did.

### The joined world with the log of a cut-off job (joined-10, faf5de976)

**The log.** A job past its limit now writes `status=CUT_OFF` with its passes, failed passes, state calls, step sizes tried, where it stood, and the sets and port flows it was dispatched with (`SolveTally`, `IslandCoordinator.sets`).

**The run.** The chain starts again, elsewhere: no hold until 3,366. There the hydrogen network is cut off, and it advances 518 ticks, to 3,884, by the run's end. R-502's effluent account fills (4,162) and K-502 stands. U-500 misses the same six marks as in joined-9;
U-300, U-400, U-600 and U-800 reach theirs (last: 4,229; 4,001; 3,892; 4,820). 21 jobs were cut off, each after 4.5 to 5.4 million state calls and 393 to 643 passes, 20 to 37 % of them failed, at sizes under 1e-6 s. At 3,883 six tries in a row ended
at the same place, 0.124 of 0.2 s, with 24 steps accepted and thrown away each time.

**What the world had that the replay had not.** On the logged sets and ports the replay fails as the world does: the job at 3,409 is not solved in 12 million state calls (world: cut off at 5.0), the one at 3,472 neither (5.0), and the save of 5,123 gives the world's own message, a singular Jacobian.
On what the save alone holds, the job of 3,408 cost 60 thousand state calls; on the logged sets 0.6 million, with the ports 0.8 (world: over 5; that one is not reproduced). Two things were missing:
- the control boxes' sets: six valves, a compressor's speed, the four quench flows;
- five ports whose units the replay does not build: the feed of the hydrogen purifier (21 kg/s), T-501's furnace feed (62) and the gas outlets of the three amine columns (1.5, 5.1, 8.1).

So the replays of A, B and the still-line forms on older saves were of milder jobs than the world's.

**What fails in the true jobs** is not the feed line. At 3,409, 74 (K-801's suction, 22 bar) has 65 of 163 failed passes, 75 and 78 beside it 33; at 3,881 it has 80 of 134. In 55 of 68 and 75 of 80 of the failures at 74 the spillback regulates with its flow running back, 25 to 245 kg/s.

**The spillback valve whose set cannot be reached: measured in the replay, then built (1ac458cf7, below).** 86a071c2a did not act because it reads a converged point, as does the valve's own rule (`nextMode`: a regulating valve with reverse flow shuts). This pass has no root, so neither is asked. The failure branch opens the flow valves that regulate,
which are not the cause, and leaves the pressure valve as it is. Form S: where a pass fails and its last iterate has a regulating pressure valve passing backwards, that valve shuts, once a solve; the converged point may give it back, as now. State calls in million; steps refused:

| Job | Head | Form S |
|---|---|---|
| 3,408 (two saves, four lengths) | 0.6 to 1.4; 0 | the same to the last call |
| 3,409, 0.2 to 18 s | not in 12 at three lengths, refused at one | **0.87, 0.90, 1.97, 2.47; at most 1** |
| 3,472, 0.06, 0.3, 1.1 and 5.6 s | not in 12, all four | not, not, **2.1, 4.9** |
| 3,881, 0.04, 0.2, 0.8 and 3.8 s | 0.07, 0.08, refused, refused | the same two, still refused twice |
| 4,300 of joined-9, 1 and 20 s | 2.20 and 2.29; 4 | **0.16 and 0.24; 0** |
| `j8-4208`, `joined-6-3501`, `j8-3607` (older, milder) | 2.77, 1.33, 4.09 | 2.35, 1.15, 5.00 |

**What a cut-off job would hand on** so that the next try goes on where it stood (not built):
- With steps accepted: the state at the last accepted step, what crossed since the slice's start (transfers, boundaries, work, tags), the time reached, the next size and the sizes refused. At 3,883 the first try had 62 % of the slice; six began it again.
- With none (3,472: 0 accepted, 13 refused): the size it stood at, and of the last converged pass the states, flows, valve and mover modes, shut ends, struck and standing phases and emptied vessels. The size alone would save a third of the 2.29 million at 4,300 (computed: 0.74).
- It holds only for the same slice, sets, ports and reads. Whole, it gives what the uncut job gives, whatever the machine; in part, results would depend on where the clock cut. Handing on everything is the same as not stopping the job: a limit that lets a job run on while its steps are still accepted is the simpler form.

### The pressure valve's cut-off, built (1ac458cf7)

- **The rule** (`DeviceModes.shutReversed`): where a pass fails with a regulating pressure valve running backwards, that valve shuts for the next pass, once a solve. A converged point then decides by the standing rule whether it regulates again.
- **One kind of valve.** Every pressure valve of the network holds its first node, the side it takes gas from; no row holds the second. The physics of a valve that holds its outlet would be the same, but there is none to build it for.
- **Test** (`UnbalancedValveSetTest.aSpillbackWhoseHeaderFallsUnderItsSetShuts`): a compressor's header rests on its spillback at 160 bar, a user opens for three times what comes, and the header falls to its import's 156. The rule acts once, in that step; the spillback ends shut and no gas goes back.
- Selected tests with the hold gates: 3,447 cases, 0 failures; no reference moved. In the replay the built rule is form S to the last state call on eight of the nine saves (`j8-3607` was not replayed to its end).
- **Open:** a header at its first start whose only way out is its spillback (the user fully shut) ends in an active-set cycle at every step size. The rule does not act there; at a user's flow of 1 g/s the same header starts.

### The joined world on the cut-off, still on the 160 bar header (joined-11)

It passes: no hold, no job cut off, from the start to 14,915. So both counts asked for (jobs cut while they moved, jobs that stood at one place) are 0. It was started at 11:13, after the ruling of 11:09 that takes this header away, which had not been read. One run; the holds before it came at other ticks in every run.

| Unit | Last mark, ticks after its settings | At 14,915 |
|---|---|---|
| U-300 | 4,659 (off gas) | treated gas 2.4 ppm H2S |
| U-400 | 5,101 (levels) | 4.9 ppm; relief 0 |
| U-500 | 4,819 (off gas) | 0.6 ppm; R-502 at 357 to 370 C |
| U-600 | 3,359 (acid gas) | lean loading 0.0034 |
| U-800 | 2,808 (import shut) | purity 0.998, recovery 0.762; import 0, spillback 0.31 kg/s |

U-500's relief, read every 600 ticks: 3.3 kg/s at 3,515, 1.5 at 4,115, 0 to 0.4 until 10,715, and 0 in every reading from 11,315. R-502 stands at 332 to 342 C at 5,915 and at 359 to 372 C at 11,915. No relief at the readings of 2,315 and 2,915.

**Open, for the review:** the drum in `StarvedRegulatingValveTest` swings by some 90 kg a slice under a starved valve and does not come to rest.

## 10. A fitting of water that swallowed the hydrogen

**Expected.** A fitting has one volume. A gas that reaches a fitting full of liquid carries it along if it is fast enough (`SWEEP`). A slower
gas runs over it: the liquid stands and the gas goes on. Either way 0.63 m3 at 3.55 bar takes 0.18 kg of hydrogen.

**What the code did.** One fitting of U-300's effluent line, sized on 622 kg of wash water, took 168 kg of the 200 kg of hydrogen its train
gave, and the loop never filled. The slow case was left to the buffer that keeps its mass (D46), which is meant for a fitting's own fluid: it
mixed the gas in kilogram for kilogram and gave on what it held.

**The rule** (`PhaseActiveSet.full`, `arrives`, `Emptying.stands`; [fluid-step.md](../reference/code-guide/fluid-step.md), Full fittings). A
fitting over its volume is stated full at any speed. Swept, it gives on its contents, as before. Under the speed what arrives goes on unmixed and
the buffer stays as it was to the bit.

Measured on the network alone: three fittings of 9.74 kg of water in a DN50 line, hydrogen on a flow valve into a closed 4 m3 drum
(`FittingVolumeTest.aGasReachesTheDrumBehindFittingsOfWater`).

| Hydrogen | | In the drum | In the first fitting | Passes, state calls |
|---|---|---|---|---|
| 1 g/s, 800 s | before | 0.00002 of 0.800 kg | 0.768 kg, 8.7 m3 in 0.0098 m3 | 125, 8,236 |
| | now | 0.800 of 0.800 kg | none, its water unmoved | 134, 8,210 |
| 50 g/s, 160 s | before and now, the same | 7.60 of 8.00 kg, the water with it | 0.063 kg | 183, 22,058 |

**Two simplifications, for the owner:**

1. The standing liquid costs the gas no head (at most rho g D, 2 kPa in a 0.2 m line) and takes no heat from it.
2. Liquid that arrives slowly with a gas passes with it and does not mix with what stands. Each such fitting keeps a stale pocket of at most its
   buffer's mass. No mass, pressure or flow is wrong, and the pocket leaves when a faster stream sweeps it or a denser one mixes with it. Seen in
   a column's distillate line: 30 g/s, 96 % liquid by mass and 84 % gas by volume, over 8.35 kg of the line's first charge.

**Open, for the owner:**

- The true form of the second: the arriving liquid mixes with what stands and the gas goes on. It needs an outlet that draws one phase of a
  fitting. Not built.
- After a sweep, the gas a fitting still holds keeps its mass as the line's pressure falls, as a fitting's own fluid does (D46; fault 96's test
  asks it). In the 50 g/s case that is 0.40 kg in three fittings, the worst 285 times its volume at 2 bar and 13 times at 30. It does not grow.
  The rule before gave the same. It is not what U-300 and U-400 take beyond their loops while they fill: that is section 12.

**Moved reference.** `ColumnTagsTest.aCompoundTheLineDoesNotListWaitsAndTheOthersGoOn` read what the distillate line gave over 100 ticks and now
reads it over 600; the rate it asks, 0.8 of what is made, is unchanged. The line's rate did not move (1.3517 mol a slice before and after). Its
fitting no longer mixes from slice to slice, so the line comes to rest, and one slice is cut to 33 ticks there. The least reading went from 1.340
over 100 ticks (before the rule) to 0.446 over 100 and 1.200 over 600 (with it), for 1.335 made.

**Runs.** `select`'s 570 picks since d3466d8b2 (the left-out ones not run): 2,214 cases, 1 failure, the one above; its class again after the edit:
it passes. That run also took the class's nine left-out cases, and five fail, on a mole balance of about 1e-22 mol of ammonia or hydrogen sulphide
that is itself rounding (`withTwiceTheAmmonia...`, `aHotLongSump...`, `aColumnGivesItsAcid...`, `theBottomHydrolyses...`, `withoutASourWater...`).
The same five fail on 6f8275fa2, without this rule. Not looked into further.

## 11. A fitting that stands and gets nothing more

Made by section 10's rule, on 86ed2d3fc. Traced from the hold's save.

**Expected.** The gas over a standing liquid stops. Nothing passes; the fitting keeps its liquid, and the step is the easiest there is.

**What happens.** U-300's loop network (28 nodes) held at world tick 2,300 of the joined world, in the trial and again in the replay. For one
tick R-301's effluent account gives nothing (its port's plan asks 0 kg/s). The fitting at E-303's shell outlet (node -10661) enters the solve
standing, with hydrogen as its state over 623 kg of water. Its rows are the arrivals alone, `Q w = sum q w_e`, divided by `Q`. As `Q` goes to 0
they state no composition and no enthalpy, and what they ask jumps with the sign of a rounding.

- 44 passes in 20 step sizes, 0.2 s down to 4e-7 s, and all 44 fail in that fitting, 40 on its energy row and 4 on a compound's. It is
  the only fitting stated full in any of them. No spillback is in the network and no valve's cut-off acted in it.
- It stood one tick: at the next one the network was compiled anew (the log does not say by what) and the account gave again. By itself it would not have gone on: the
  retry 100 ticks later, replayed, fails to the same digit.
- The check that would release the fitting (`full`, one that would not be stated so now) reads a converged point, and there is none.

**The rule** (`StepEquations.stays`, `Emptying.passed` and `least`). The rows of a standing fitting are `(Q + s) w = sum q w_e + s w_0`. `w_0` is the fluid that last passed over
the liquid. `s = r - Q` where less than `r` arrives, and 0 from `r` on; `r` is the least flow a gauge resolves in the fitting's connections
(`NetworkReduction.resolutionFlow`), so there is no new number. By the physics it is the little gas that stands over the liquid.

- The weight falls to 0 at `r`, and is not `r` throughout as first written: a flow that is one is then stated as it is booked, and the equation gate asks nothing of the difference. Under
  `r` the gate reads the rows with what was booked as `w_0`.
- `w_0` of a fitting that enters a solve standing is its state, which is what last passed it. One that the solve states so has never had such a flow: its `w_0` is the flash of what
  arrives there, from which its next pass starts.
- With no flow the booking leaves the buffer to the bit and shows the gas that stands there. Where no more than `r` arrives, nothing speaks against the standing, so the check that
  releases a fitting leaves it. A converged point with more, denser than what stands or with room for it, releases it.
- **The hold's save** solves in 1 pass and 3 Newton iterations (44 failed passes before).
- **Tests:** `FittingVolumeTest.aGasOverStandingWaterStopsAndComesAgain`: 1 g/s, shut for 1 slice and for 40 (800 s), then open. The water is the same to the bit, the drum's pressure
  within 1e-9, and all that is given after it reaches the drum. `waterThatFollowsTheGasEndsTheStanding`: 0.5 kg/s of water after the gas releases the three fittings.
- Section 10's two cases have the same counters as before: 134 passes and 8,210 state calls, 183 and 22,058. `select`'s 570 picks since 86ed2d3fc (the left-out ones not run): 2,181 cases, 0 failures.

## 12. Gas that arrives with water is kept by mass

Traced on the joined world's save 6,000 ticks after the settings (86ed2d3fc).

**Expected.** 0.063 kg/s of hydrogen and 0.72 kg/s of wash water go through U-300's air cooler. At 14 bar the stream is 99 % gas by volume, so a fitting of
0.63 m3 holds some 0.6 kg of hydrogen and little water.

**What the code does.** The fittings behind the wash water's tee were sized full of water, 623 kg. What arrives is water by mass (92 %) as what they hold
is (95 %), so `arrives` reads it as the fitting's own fluid (`REPLACED`, 5 % by mass) and D46 keeps the mass. The fitting mixes kilogram for kilogram until
it holds the stream's hydrogen share of its whole buffer.

| Fitting, at 6,000 | Buffer, kg | Hydrogen, kg | Its share, of the stream's | Own volume, m3 | Verdicts over its volume: mixes / swept / stands |
|---|---|---|---|---|---|
| U-300, air cooler's outlet (-10662) | 623 | 29.5 | 4.7 % of 8.0 | 28.5 in 0.63 | 316 / 0 / 0 |
| U-300, its inlet (155) | 237 | 18.3 | 7.7 of 8.0 | 17.5 in 0.63 | 253 / 33 / 0 |
| U-300, the tee (397) | 27 | 2.1 | 7.9 of 8.0 | 2.0 in 0.63 | 282 / 18 / 0 |
| U-400, air cooler's inlet (1449) | 795 | 175.9 | 22.1 of 22.6 | 24.4 in 0.98 | 312 / 84 / 0 |
| U-400, its outlet (-10669) | 222 | 48.7 | 22.0 of 22.6 | 6.6 in 0.35 | 402 / 41 / 0 |
| U-400, the tee (1808) | 58 | 13.0 | 22.4 of 22.6 | 1.8 in 0.98 | 373 / 60 / 0 |

Beyond their volume: 48.0 kg in U-300 and 221.0 in U-400. They are the only fittings of the two loops with any to speak of.

**The rule** (`PhaseActiveSet.arrives`), in one sentence: *a fitting that would end the step over its volume lets the gas through, swept or standing by the gas's speed, where all it holds,
were it what arrives, would take more room than its own fluid does by over a tenth of the fitting's volume.* Both are flashed at the temperature the first comes with and the fitting's end
pressure. The tenth is `OVERFULL`, what a fitting is let stand over its volume: no new number, and `REPLACED` (5 % by mass) is gone. The step's length has no part in it.

The two kept cases, told apart by the same sentence:

- *A liquid that comes without gas* takes less room than what a fitting of liquid and gas holds: nothing is displaced.
- *A fitting's own fluid that boils or expands* (the heater's line of D46, fault 96): what follows it is the same fluid and takes the same room there. The fitting is over its volume by its
  own swelling, not by what arrives.

Two simpler forms were tried and left. "Any other fluid that is lighter" (by 1e-4 of mass) swept a fitting of gas whose tanks blew down, for a gas a few percent lighter
(`VirtualJunctionHoldupTest`, the one failure of its picks: a fitting lost 2.5 % of its mass). "A tenth lighter by the kilogram" left 0.83 kg of hydrogen in a swept fitting, 39 times its volume.

**Tests.** `FittingVolumeTest.hydrogenInWaterIsNotKeptAsWater`, 92 % water by mass, through three fittings of water into a closed 4 m3 drum:

| | Hydrogen in the fittings, kg | Beyond their volume | In the drum, kg |
|---|---|---|---|
| 2 g/s, 800 s | 0 (water stands to 1e-9) | none, before too | 0.128 |
| 100 g/s, 160 s: before | 0.696 | 239 times one fitting's volume | 0.584 |
| 100 g/s, 160 s: now | 0.004 | none | 1.276 |

The standing tests pass unchanged. Section 10's fast case (pure hydrogen) keeps 0.14 kg in its fittings, 0.40 before: the open item by D46 is smaller, not gone.

**Picks** since section 11: 456, 1,611 cases, 0 failures. **What moved** in their printed values, all inside their bounds:

| | Before | Now |
|---|---|---|
| `HydroReactorWorldTest`, side water: held by the line's fittings before the supply stops | 22.9 kg | 165.9 (their water stands). The most after it: 20.7, the same. The test's bound is 1.25 times the first, so it is looser now |
| `AmineColumnRunTest`, loaded solvent at tick 4,000: feed; condenser; loading | 93.3 °C; -0.717 MW; 0.2732 | 94.2; -0.810; 0.2730 |
| The same at 5,600 | 105.4 °C; -1.284 MW; 0.2338 | 106.2; -1.293; 0.2295 (the warm solvent arrives sooner) |
| `MixedGasJunctionTransientTest` 0.02:4, unequal, 0.1 s: junction share | 0.356 | 0.218 |
| `PurifierWorldTest`, after the changes: hold-up | 90,856 mol | 90,855 |

**State calls.** The hold gates print them in one case each: first openings unchanged (the same passes and Newton iterations), a leaving phase 103 → 105 (`LeavingPhaseTest`). They print none for a
two-phase line at rest, so five networks of the second joined trial's saves were solved for one job by both forms:

| Network | Passes | State calls |
|---|---|---|
| 11494, at the end | 4 → 4 | 9,312 → 9,324 |
| 11499, at the end | 3 → 3 | 3,674 → 3,610 |
| 11498, at the end | 60 → 62 | 557,784 → 636,393 |
| 11446, at 6,000 (fills) | 3 → 7 | 1,227 → 2,967 |
| 11444, at 6,000 (fills) | 4 → 6 | 1,138 → 1,740 |

These jobs start from fittings that hold what the old form left them, so the two that fill also count the letting go.

**On the joined world** (9d81fda21, [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)), beyond their volume at 6,000: U-300's fittings 0.0 kg (48.0), U-400's 107.4 (221.0), all of it in the
wash water's tee, which takes it in during the first 1,000 ticks, at 1 to 4 bar, and then gives it up slowly. How it takes it in: below. State calls of the whole run to the same tick: 24.2 million for 33.6.

**The wash tee** (1808), by reading the saves at the settings and 1,000 ticks later and the log:

- It stands full of water at the settings: 973 kg, sized on it, 0.98 m3 at 0.6 bar, no hydrogen. What comes is D-401's gas, 0.65 to 0.71 kg/s, and 1.80 of wash water.
- *Measured* by the balance of the loop: from 150 to 650 ticks some 13 kg of hydrogen go missing in every 100, 60 kg in all, 86 % of the make-up, while D-402 stands at 1.0 bar and its gas space opens from 0 to 64 m3. That is where it takes it.
  69 kg are in the tee at 744. It is the rate of a stream mixed into some 900 kg that stay: 28 % of hydrogen by mass, a turnover of 380 s.
- Its verdicts over the first 1,000 ticks are 100 "swept", 13 "mixes", 0 "stands", so it was mostly stated swept and still kept its water. The two fittings behind it, stated so 86 and 44 times, went from 973 and 350 kg to 6 and 1. **Why the tee did not is not
  shown by the saves:** there is none between. It wants one replay of that network from the save at 600 with the verdict, the stock and the step at each solve.
- **Then it grows with the pressure** (*read*, and it fits the saves): what a swept fitting may keep over its volume is counted in m3 at the step's start. As the pressure rises, the same m3 are more kilograms, and where the pressure rises faster than
  the hydrogen's share the verdict is "mixes". From 1,000 to 2,000 ticks it is that 98 times of 98: 249 to 102 m3, 85 to 142 kg.
- **Why it lets go slowly** (*read*): the excess leaves only in the share of the stock a step replaces, for passed on at once it would ask a short step for more flow the shorter it is (`full`).
- **A form** for the second and third: count the excess at the pressure and temperature the step ends with, by what its own contents take there, and never more than that. A rising pressure then drives it out and does not feed it. The first wants its trace before a form.

## 13. Fixed: a line's first fill could be given thousands of kilograms of sulfur

Found on U-300's review alone (4a07e7286); fixed in ac138a768.

**Expected.** The line behind D-302 fills with D-302's oil, some 900 ppm of sulfur: 0.3 kg in 285 kg.

**What the code did.** The lines' sulfur went from 8.4 to 8,401 kg between the reports at 9,600 and 10,200 ticks, as that line filled. T-301 then gave diesel of 20.6 million ppm, more sulfur than oil, and it took until 24,600 ticks to clear to 10 ppm: the
review ended there, before its first outage. The false sulfur left in the diesel. No oil was made or lost by it: tags have no physical effect.

- **The same run again** has the same flows and the same fill to five digits (6,704.557 kg minted in both) and 9.3 kg of sulfur in the lines: diesel 1,766 ppm at the first, clean at 18,600. So it is the tag pass, and it comes and goes with what differs between two runs.
- **Seen before, not noticed:** the second joined trial, 608,607 ppm in U-300's diesel at 15,558. Not in the third (1,978 ppm), nor in the runs on the old supply that were read (1,157 to 1,761).
- **Traced** (*measured*, one run of U-300's review to 10,800 ticks with the factor printed): fitting 7, the last before T-301's feed port, which is shut. The step's start flows
  reach it, so it fills, with 1,650 mol of oil; full, it passes nothing on, and the slice books it 1e-36 mol. The factor `1 + mint / arrived` was 1.65e39 for every carrier.
  It multiplied all the fitting had, also the trace it held before, 1e-35 kg of sulfur: 43,778 kg of it in the lines in this run. What arrived had the right share all along.
- **What differs between two runs** is that rounding. At 1e-33 to 1e-38 mol the held trace is multiplied. In the clean run the arrival was exactly 0 (*inferred*: the fill then gets the default crude's contents, *computed* +0.88 kg of
  sulfur in the lines for *measured* +0.90; the right fill gives +0.21). So the clean run was wrong too, by a factor of 3 in that fitting.
- **The cure** (`TagTransport`): only what a link brings together with the carrier counts with the fill; what the fitting held, what is made or booked in it and a dry residue passed on count once. Where the books bring a fill
  nothing of a carrier, it takes the contents of the neighbours that hold it, equal shares, hop by hop, as a line built at rest does. The pass refuses a fill richer than the richest that arrived.
- **After** (*measured*, the same fill, before the part for no arrival was built): factor 3.3e35, 1.33e-4 kg/mol for 1.33e-4 arriving; the lines go from 8.43 to 8.65 kg of sulfur.
- Tests: `TagTransportTest.aFillThatNextToNothingReachesHoldsWhatItIsJoinedTo` (none and 1e-33 kg arriving; nothing, a trace and a hundredth of the fill held before). `aFirstFillInACycleTakesTheContentThatReachesIt` hands the solve the supply's part of the
  fill, which the right-hand side now has: its results are the same. Picks: 1,918 cases, 0 failures; no reference moved.

**The diesel's slow clearing itself is no fault, and no liquid standing in fittings.** Without the false sulfur it goes from 1,766 to 8 ppm in 7,800 ticks, by a factor e in some 1,300 (260 s of 21 kg/s, 5.5 t). That is T-301's stock, 7.9 t in its accounts at rest, behind
D-302's 3.3. The lines' 4,068 kg and their 8.1 kg of sulfur do not move meanwhile. On the old supply, before section 10, it was 1,270 ticks.

### The wash tee of section 12, replayed (2026-12-28; nothing built)

The world from the save at 600 ticks, its valves as at 1,600, with the verdict, the stock and the step at each solve (`tmp/h2-low/tee/`). The columns do not run in it, so it is not the trial to the digit (1.1 bar at 1,000 ticks for 4.5).
Every one of the tee's 134 verdicts is "swept", and at 1,000 ticks it holds 922 kg of its 973 (894 in the trial).

- **Why a swept fitting keeps its water: its allowance grows step by step.** What it may stand over its volume is its own contents' swell at the pressure of the pass that found it full (`swollen`). That pass has not yet pushed anything
  out, and its pressure is 10 to 15 % under the one the step ends with (0.984 for 1.092 bar, 1.072 for 1.279). At the higher pressure the allowed m3 hold more kilograms than there are, so nothing is passed on (`Emptying.passes`, never
  less than 0), and the room is filled by the gas that came. The next step starts from that volume:

| Step, s | Volume at its start, m3 | Pass's pressure, bar | Pressure at the step's start, bar | Stock, kg |
|---|---|---|---|---|
| 0.058 | 2.84 | 0.851 | 1.015 | 948.5 |
| 0.099 | 9.60 | 0.928 | 1.033 | 928.2 |
| 0.172 | 19.1 | 0.984 | 1.094 | 922.5 |
| 0.342 | 48.6 | 1.072 | 1.258 | 922.4 |

  A tenth more in every step, whatever its length: 0.98 to 58 m3 in some 30 ticks. Over that the gas comes at the velocity cap, 4.91 m3/s.
- **The excess that does leave is counted by mass:** 10 to 26 kg/s against 922 kg, some 50 s; at the make-up's 2.5 kg/s 370 s. By volume the same stream turns the fitting over in seconds.
- **One form for the three causes.** The allowance is stated where the step ends, inside the row: `ends = V + (v_own(T, P at the end) - V) x share`, with the fitting's own contents' volume there, and never more. A pass's pressure then
  gives no room, and a rising pressure takes room away. The share left is by volume, `v_own / (v_own + arriving m3)`, not by mass. The step is never asked for more m3 out than come in, however short, which was the reason
  for the mass share. The rows then need the slope of `v_own` with pressure and temperature: that is the cost, and the risk is in the passes. It wants the held cases of faults 9, 63 and 96 as its tests.
- **Open item of the batch** (ruled 2026-12-28): the form is right in kind and not built in this package, for 107 kg in a fill at 1 bar that clears by itself. Its three tests are the held cases of faults 9 (hydrogen after a loop's oil stops), 63 (hydrogen
  behind a reactor's hot vapour) and 96 (a fitting of water and gas that falls from 8.3 to 0.7 bar) of batch 2026-12-23-test-world-hydroprocessing.

## 14. Fixed: oil that comes into an exchanger on the curve of the gas it held (U-400's feed return)

Ten jobs of U-400's loop were cut off as its feed came back (02f5f2eb2, `u400-train-r2`). Traced 2026-12-28 from the cut-off log and one replay each of four saves; nothing built. **The replays do not repeat the cut-off:** each passes its 20 s
slice, with 0.04 to 0.93 million state calls where the world's jobs were cut at 3.2 to 3.8. They refuse the first steps at the places below. The jobs differ in K-401's draw (5.8, 10.7 and 3.9 kg/s; the world's 5.0, unlimited and 3.3) and in the
point carried from the last job; which of them makes the difference is not known. The log names no fitting, so the places are the replays'.

| Slices | Jobs | Steps accepted, stood at | Outlet of R-401, kg/s | Failed passes in the replay, and where |
|---|---|---|---|---|
| 21,500 to 21,600 | 4 | 17 (6.3 of 20 s), 7 (2.7 of 10), 7 (2.7 of 5), 7 (3.7 of 4.8) | 4.14 | 16: 14 in E-401's ring, 2 in D-405's phase rows |
| 22,700 to 22,800 | 5 | 5 (0.7 of 20 s), 0, 0, 4 (0.6 of 2.4), 4 (0.6 of 1.2) | 4.09 | 6 and 9: 9 in the ring, 6 in D-405's feed line, each after one in the ring |
| 23,800 to 23,900 | 1 | 0 | 33.9 | 1: E-402's outlet (1849) |

The ring is the bypass's two tees (125, 130), its valve's inlet (168) and E-401's two ends (7, 1848). The row is each fitting's energy row in all of them but D-405's.

**None of the newer rules acts:** no fitting stands or is swept in any pass, and neither a spillback nor the train's check valve is in this network. Of the older ones: phases struck and given back (section 9, A) come after a failure; the inlet at its
own temperature (section 9, B) leaves this case out, as below.

**What the return does there.**

- The first spell begins before the feed is back (21,600). R-401 sends 4.1 kg/s, of 28 or more at its design, and the bypass stands wide open, for its least set is 10 kg/s: 3.2 to 3.5 go by it and 0.6 through E-401.
- R-401's outlet then turns from gas (80 to 87 °C, 3.3 g/mol) to gas with 2 to 4 % of oil by volume, at 116 and 162 °C. A fitting holds 0.13 kg, renewed in a quarter of a second.
- E-401's other side is the feed at 201 °C, 32 kg/s: it now heats the effluent, on its way down 5 m. The ring's friction is 65 Pa (*computed* from the saved pressures). Rightly heated, by some 40 K, the oily gas is about 2 kg/m3 lighter,
  50 Pa over those metres, where friction at its own density is about 14. So the flow through E-401 stalls and turns back: the accepted steps have it at -1.5 kg/s, dying to -0.06 within the slice. That is what such a ring does.

**The fault.** A side's heat curve is sampled on what its fitting held as the step began, and again only on what a *converged* pass drew. The oily stream is read by its enthalpy on the thin gas's curve, 1 MJ/kg away. *Computed* with the save's streams, wall at 474 K:

| Stream at 435 K | On the held gas's curve, as now | Read there by its temperature (B's rule) | On its own curve |
|---|---|---|---|
| 0.56 kg/s | leaves at 760 K | 530 K | 474 K |
| 4 kg/s | 567 K | 471 K | 474 K |

The start states E-401's outlet at 643 K and failed passes go on from 1,223 and 44 K, with the ring's flow at 1e-3 to 1e-9 kg/s. So the pass that would have the curve sampled anew does not converge.

**Form (built since, below).** The curve is of the stream that comes in: as a pass begins, each heat side whose fitting's start is of another make than its curve is sampled on that start, by the test that serves after a converged pass (`misreads`), and the
start's own march (`StartSeeds`, two calls) does as the start balance's already does. B's rule may then have no case left; if its tests pass without it, it goes. Cost: one curve per changed side and step, none where the composition stands. No new number.
What it does not promise: the ring's flow still passes through zero as it turns, and section 9's B was right too and did not end its hold. The D-405 rows of the first spell and E-402's outlet of the last are *candidates* for the same cure (E-402 is such a side), not shown.

**Its test, the network alone** (beside `OtherStreamHeatTest`): two tees 5 m apart, between them a side with its wall at 474 K and an open valve; all holds the 3.3 g/mol gas at 353 K and 138 bar; 4.1 kg/s of the 19 g/mol stream at 435 K come in.
One 4 s step is accepted with none refused, no fitting leaves the span of its inlet, stock and wall, the ring may turn, and mass and energy close. It fails today if the replays' first steps are its measure (4 s refused in three of four).

### Built (ba6545abd)

- **The curve of what comes in** (`PassiveStepSolver.startingDonors`): as a pass begins, each side's end at a fitting whose start is of another make than its curve is sampled on that start. Not after a failed pass: its iterate is no stream. The start's march
  (`StartSeeds`, two calls) reads its streams as the start balance does.
- **One thing more, in the start's march, which the form did not name.** With the curves right the test's 4 s step was still refused. The march kept a fitting's first mixture for good once that had the right phases: the tee below the exchanger was mixed
  while the bypass above it still stood as gas, and began the pass at 361 K where 435 come. A seed the march has put there itself now follows its mixture until it stands. The first residual went from 37 to 2e-4 and the step is taken.
- **Section 9's B is gone** (`HeatCurve.inlet` and its special case): its flush test, the absorber runs and all picks pass without it. Its two tests of the function itself went with it.
- **Tried and not kept:** B's rule for gas beside oil as well. The 4 s step was still refused.

**Test** (`OtherStreamHeatTest.oilThatComesIntoAnExchangerOfHydrogenStaysUnderItsWall`). The ring first runs on the gas, 0.59 kg/s through the exchanger and 3.51 by the bypass, as U-400's does: from rest the oil takes the exchanger alone and the test
is not of a ring. Then the oily gas: one 4 s step, none refused, 353 to 474 K kept, mass and energy closed (1e-9 of the heat). The flow through the exchanger turns to -1.8 kg/s.

**Cost where a composition stands:** none. Water, a naphtha, hydrogen with oil, wet steam, an air cooler and a fired coil, six intervals each, take the same curves (one an interval), the same state calls and the same outlets to the last digit printed.

**Picks** since 3c89491cb with the hold gates: 2,181 cases, 0 failures. No reference moved.

**U-400's review** on it (its two limits lifted): it passes with **no job cut off and nothing held**, in the run as a whole.

| | Before (02f5f2eb2) | Now (ba6545abd) |
|---|---|---|
| Feed's return: jobs cut off, spells held | 10, 3 | **0, 0** |
| Back after the feed's outage, ticks | 7,800 | 6,000 (old supply 6,000) |
| Relief on that return, kg; oil pumps' stops | 207; 5 | 103; P-402 once |
| Solvent, make-up: back, ticks | 3,600; 2,400 | 3,600; 2,400 |
| Make-up outage: hottest bed; D-401's peak; over 340 C; cracked, at most | 454 C; 340.7 C; 200 ticks; 0.008 % | 458.5 C; 343.3 C; 400 ticks; 0.013 % |
| Last mark, ticks after the settings; relief on the way up, kg | 11,101; 36 | 11,301; 58 |

The make-up outage's bed and D-401 are some 3 to 4 K warmer than in the run before. Not traced; the bed's interlock did not act, and its limit is 500 C.

## 15. Fixed: a charged loop that stood idle was never at rest

**Seen** (*measured*, `review-reaction-build`, 4e09a0dbd, save `tmp/h2-low/build`). The world built and nothing set: every network rests but U-400's, which takes 12 solves in the last 1,200 ticks. The review asks for none and fails. Before the drums were charged it passed.

**Expected.** D-401 and D-402 stand level at 102.0 bar, no machine turns, every valve is shut. The gas stands still, and the network rests.

**What the code does** (*measured* on the save, 4,000 ticks further). The largest flow stays between 2e-7 and 1.3e-6 kg/s. The certificate refuses each time on some 1e-7 to 9e-7 of a fitting's energy in an interval. It does not die out: the fitting between the drums cools by 0.4 mK in 1,000 ticks and stands 0.8 K over them.
The rest test refuses too. It reads each connection's column with the gas of the end it would come from. The fittings kept gas 1 to 7 K off the drums' from the first fill, so on the way from D-401 to D-402 it adds up 0.92 Pa, over its 0.1. The solve finds no flow for it. So a flow that no gauge reads never evens the fittings out, and the drive on paper never goes.

**Effect.** One solve every 100 ticks for a unit that stands cold under pressure. It is not a hold, and nothing moves. A unit with its settings in is not in this state.

**The rule that stood before.** `NetworkReduction.atRest` asks what could drive a flow, not what flowed. Its flow test alone would have let 1e-6 kg/s pass (that line's resolution is 0.027 kg/s and more), but the 0.92 Pa on paper refused first, at each interval's start and end. The certificate is stricter than a gauge: it refuses on 1e-7 of a fitting's energy.

**Built** (`NetworkReduction.movedNothing`, asked in `PassiveIntervalSolver` once an interval is solved). Where `atRest`'s drive is an estimate (each way with the column of the end the stream would come from) and the solve spent under the gauge's 0.1 Pa in friction on every path and loop, the solve's answer stands. It is right only where no flow means no drive, that is where friction limits the flow. So:
- the interval was solved whole, with no step refused;
- no vessel's pressure moved by more than 0.1 Pa (`REST_RESOLUTION`);
- no connection passed more, in its mean or its last flow, than `resolutionFlow`, and the losses of those flows, each by its own law, add up to under 0.1 Pa along every path and loop;
- no regulating valve passed anything, and nothing but a drive could move the network (the conditions `atRest` had);
- no open connection has two fluids at its ends: liquid and gas, oil and water, or an end that draws several.

The network then stands as it was at the interval's start and certifies as at rest. No new number. `atRest` stands: it answers before a solve, this rule after one, so neither makes the other unnecessary.

**The first form was wrong** (*measured*, picks of 2026-12-28): it read the last flows alone, and seven classes failed. In five a tank stopped 0.2 to 2 Pa short of its supply, or an exchange was cut short: `FilterBlockLineIslandTest`, `FullTankSolidsEventTest`, `LevelHeadTest`, `ExtremeTopologyIslandTest` and `VirtualJunctionHoldupTest`. One was a new test of this rule with a wrong assertion. `PhysicalFluidTopologyTest` had 65 kg of water stand still over gas after an interval that found no flow. Hence the pressure, the mean flow and the two fluids. The second form's picks: 325 classes, 2,167 cases, none failed, no reference moved.

**What a rest costs.** A flow that spends under 0.1 Pa on its whole path stops. That bound was in force before (owner decision D42). At most (*computed*, by the lines' own law): 0.027 kg/s or 2,400 kg a day in U-400's 42.5 m of 0.25 m line, 1,500 kg a day of water in 1 m of 0.05 m line. What U-400's idle loop gives up is at most 0.1 kg a day (*measured*, 1.3e-6 kg/s).

**Tests.** `RestResolutionWorldTest`: two charged drums over a line with five shut branches rest within 1,200 ticks (awake for 9,000 before); they wake when a valve opens and when a supply is set beside them. `RestResolutionTest`: each bound, and a drive just over the resolution runs on.

## 16. U-500's loops were held at their settings: the balance had no step for a line only its own pressures hold

**Seen** (*measured*, U-500 alone, 4e09a0dbd; saves `tmp/h2-low/snaps/u500-cure`). The network of both loops (74 nodes, 75 pipes) is refused in its first job after the settings, later ones commit up to tick 1,000, then none: "line search stalled at residual 582.03", 20 step sizes long. The review ends 2,032 ticks after the settings.

**Expected.** The make-up line stands at 135 bar. K-503 lifts the header's 21.8 bar to 65 at most, and the loop behind the make-up valve stands at 147, so at first nothing enters the line and nothing leaves it. K-504 and K-505 draw the lines between the frames down until K-503 delivers: some 22, 42, 82 and 147 bar at 0.81 kg/s.

**What the code did** (*measured* on a replay that holds at residual 581.73). The row is the energy of the fitting at R-502's hydrogen inlet; the largest wrong flows are in the make-up line (-2,677 kg/s in its valve). The solve starts from `BalanceStart`'s quasi-steady pressures, and for this line the balance found none. Its elimination gives fittings that only hold each other's pressures a small ground, but it measured the pivot against what the elimination had left of the row. Where the last row had cancelled to exactly zero it took the row for empty and gave no step; where it cancelled to rounding it gave the ground. Sweeps of one fitting at a time then moved the line some 0.03 bar each, until the 12 allowed were spent. The solve started at the old pressures, with 62 kg/s backwards through the make-up valve.

**What only the live world had:** T-502's gas valve shut, for it had no gas yet, and the drives' power limits. With either absent the replay solves. That is why the saves alone did not hold.

**Built.** `BalanceStart.solveBanded` takes each row's size before the elimination. No new number; a start only, so no balance of mass or energy moves by it. The replays of one save (*measured*, by counters):

| Replay: the quenches that ask for gas (R-501 0.94 kg/s, R-502 0.45); T-502's gas valve; compressors at the start | Coupled sets, unconverged, sweeps before | After |
|---|---|---|
| both; shut; on their set flow | 4,634, 467, 5,886: held | 655, 29, 123: solves |
| none; shut; on their set flow | 4,634, 467, 5,763: held | 808, 30, 126: solves |
| R-502's only; shut; on their set flow | 4,634, 467, 5,763: held | 653, 27, 112: solves |
| both; shut; as saved | 3,060, 289, 3,491: held | 197, 12, 55: solves |
| both; open; on their set flow | 1,353, 243, 2,533: solves | 740, 24, 164: solves |
| none; open; on their set flow | 1,810, 331, 3,320: solves | 832, 12, 121: solves |

Test: `CoupledSetsTest.aLineOnlyItsOwnPressuresHoldFindsItsRoot`, the three frames alone: 22, 42, 82 and 145 bar.

## 17. One valve short of its set opened every flow valve of the island

**Expected.** The oil line from D-504 to T-501, U-500's column, is asked for 30.3 kg/s when the column starts on its feed. D-504 stands at 6.4 bar and the line boils on its way through an exchanger and two heater coils, so it brings a little less. The feed valve then stands wide open and passes what comes. Every other valve goes on regulating.

**Seen** (*measured*, `review-reaction-world` once on ea2e5ed78; log `tmp/hydrogen-unit/runs/joined-final.txt`, saves `tmp/h2-low/snaps/joined`). The network that the hydrogen header makes of U-300, U-400, U-500 and U-800 (136 nodes) is cut off first in the slice from tick 4,200, 3.0 s into it, and stands from tick 4,706. 19 jobs were cut off before I stopped the run at 6,451.

**What the code did** (*measured*, that first job replayed offline on its live valve sets, in steps of 1 s; it stalls at the same 3.0 s). The fitting before the feed valve is down to 1.85 bar against the column's 1.72. The pass that holds the valve at 30.3 kg/s has no root: the iterate drives the fitting to some thousand pascal. The failed pass's last rung, `openFailedRegulators`, then opened every flow valve that regulated: 16 of three units, D-503's let-down from 142 bar to 6 among them. That point has no root the Newton finds at any step size. The new balance form of section 16 has no part in it: the job stalls the same on the form before it.

**The rule** (ruled 2026-12-28): a failed pass that comes to the last rung is first asked which valve is short: `openPumping`, which opens the valves whose iterate has the inlet under the outlet. It existed, but was asked only where the iterate had also lost a phase. `openFailedRegulators` is left for a failed pass in which no valve is short.

| The first job, steps of 1 s | Before | With the rule |
|---|---|---|
| Steps accepted | 3, then cut off | 20 of 20 |
| Passes | 156 | 155 |
| State calls | 3,185,000 | 1,790,000 |
| Newton backtracks | 3,515 | 2,577 |
| Passes that opened the short valve, all valves | | 6, 0 |

On its own first steps of 4 s the replay solves with and without the rule, on the same counters.

**Test:** `ShortValveTest`: two lines of their own from one supply. The valve asked for 1,000 kg/s stands open and passes 140; the other regulates at its 3 kg/s; no pass opens all. `SolveTally` counts both rungs, and a `CUT_OFF` line names them (`opened_short`, `opened_all`).

**Not cured by it** (*measured*, replays): the seven later saves tried (4808, 5164, 5756, 6347 of the header's network; 5700, 5951, 6326 of U-400's) stay cut off. They are of a plant that has stood held and tripped. U-500's own cut-off jobs (one in the logged run, two in the final one, all passed by) do not come again in replay.

**The joined world with the rule** (*measured*, once on 0c18c0827; log `tmp/hydrogen-unit/runs/joined-short.txt`): it **passes**, all marks and three clean reports in a row at tick 15,530.
- **The short valve** was opened alone in 41 failed passes.
- **The last rung still fires:** 26 passes opened all, 11 of them by tick 2,400 and none after 6,300. So it stays; it is no candidate to go yet.
- **Two jobs are still cut off** in the header's network, at the slices from ticks 4,200 (16 of its 20 s done) and 5,100 (no step accepted). Each went through on the next try, 100 ticks later.
- `reactor status=AHEAD` comes five times, all of R-502 and all within 200 ticks of those two.

**Open:** what these two jobs lack, and one of U-400 alone on a feed's return (tick 15,900, 19.5 of 20 s done, the last rung six times). The saves of the first two are in `tmp/h2-low/snaps/joined2`. A cut-off job that hands its accepted steps on would have carried two of the three forward.

## 18. U-400's loop is held in its feed outage on the combined code (the causes: section 19)

From the stored log alone (2026-12-29; the column proof's run, `tmp/u400-hold/` of its worktree); nothing replayed, nothing built. *Measured* is read
off that log or off my run on 0c18c0827 (`tmp/hydrogen-unit/runs/u400-short.txt`), *computed* follows from them, a *candidate* is not shown.

**The place in the review.** The feed stops at tick 15,100 for 600 ticks (120 s of process time) and is back at 15,700. Eight of the nine lost jobs lie
in the outage, not in the return: slices from 15,500, 15,550 and 15,571; the ninth is 16,100 to 16,200. The network is U-400's own of 48 nodes and 50 pipes: R-401's effluent, E-401,
the drums, the let-down train and the column's feed.

**Expected, in numbers** (*measured* at 15,501 unless said). No oil comes, so the reactor's effluent is hydrogen alone.

| What | Value | What it must do |
|---|---|---|
| R-401's feed, hydrogen, effluent | 0; 1.73; 35.2 falling to 4.16 kg/s | a gas of an eighth of the design flow |
| The reactor's foot | 405, 274, 111, 63 degC over the outage | the effluent cools; oil in the lines stands |
| E-401's bypass set | 24.6 kg/s, from the third job 10.0, its least | more than arrives: the valve stands wide open |
| E-401 | 0.73 kg/s through it, 3.43 past it | its other side, the feed, stands still |
| D-401 | 138.2 bar; 319, 315, 302, 295 degC; level 22.8 of the 25 it holds | V-401 shut; it gives 7.7 kg/s of gas on 4.16 in, so some 3.5 kg/s boils off its oil |
| Its cooling | 9 MW over 20 s is 180 MJ on 4.9 t at 2.9 kJ/(kg K): 13 K (*computed*) | as measured: the drum is right |
| D-403, D-405 | 5.82 bar under a set of 6; 1.33 under 1.40 | their gas valves shut: off gas 0.41 to 0.016 kg/s |
| P-402 | 0.0054 falling to 0.0042 m3/s | the train runs dry |

Nothing here is impossible or fast: every flow falls towards zero or a shut valve. The plant's right answer is a loop that idles on its gas.

**What the passes show** (*measured*). Slices of 100, 50, 25, 12 and 6 ticks from 15,550 and 24, 12 and 6 from 15,571 accept no step; the first, 15,500 to
15,600, takes 14.00 of its 20 s in 4 steps and refuses 7 (181 passes, 85 failed); the last, from 16,100, takes 7.75 s in 5. Each spends 2.4 to 4.2 million
state calls. In every one the last rung opened all the regulating flow valves, 3 to 8 times; the rule that opens the short one alone (section 17) fired in none. The slices
of 3 ticks after each group, and 16,100 to 16,150, went through: the state is solvable, and no saved state is bad.

**On the code before the water chemistry's merge** the same review runs alike to 0.05 % up to 15,501 and takes the same slice with 9 steps accepted and 3
refused, the next with 13 and 8, and loses one job at 15,900 as the feed returns. So the instant is marginal on both; what the combined code changes there is not shown.

**Its consequence** was the unit that ran on: R-401 against the held network, its effluent account from 190 to 1,132 kg, P-401 and K-401 stopped by 16,201. Units now wait
([HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md), section 3), which takes that away and not the lost jobs.

**Candidates**, none shown:
1. *E-401's bypass ring at next to no flow, its other side standing* (section 14's place): the flow through the shell turns between passes, and each turn draws another heat curve.
2. *The let-down train's valves at zero flow*, their drums' pressures just under their sets: a valve that shuts and opens between passes.
3. *A phase that comes or goes* in the cooling effluent and its wash water.
4. *The last rung itself*: it opens the let-down valves from 138 to 6 bar at once, a point with no root near, as in section 17; no valve shows its inlet under its outlet, so
   the rule before it has nothing to name. This one makes a failed pass worse and does not start it.

**The one replay that would tell** (save 15,501, alone, once, when Gradle is given): of every failed pass the row with the largest residual and its fitting, the modes that change
between passes, the valves each rung opens, E-401's flows by sign. Expected if 1: the row is a fitting of the ring; if 2: a row of D-403 or D-405; if 3: a phase set that alternates at one node.

## 19. Fixed: the two causes of U-400's hold, and a third unit's cut-offs

Replayed offline from the saves of this branch's own U-400 run (`tmp/u400-feed-outage/`), 2026-12-29. None of section 18's four candidates was the start;
the fourth, the last rung, makes it dearer.

**A siphon that breaks** (*measured* on save 15,701). Without feed D-405 stands at 1.15 bar and D-406 at 1.39: the 7 m of condensate in A-402's outlet
(0.25 bar) hold the difference. When that leg lets go, the overhead line's flow turns round and gas refills D-405 in under a second. The rows that fail are
the energy balances of that line's two fittings and the edge through A-402. A step passes it 0.008 to 0.09 s at a time: 9 steps accepted and 9 refused on the
way down to them, 0.39 of 20 s, then the 45 s limit. Nothing of it was kept, and the halved slices began the same 0.39 s anew three times. Started at the step
that passed, the same 20 s took 22 steps and 12 of the 45 s offline.

*Built:* the retry of a job the limit cut off runs the whole ticks that job had passed, not half its slice, and starts at the smallest step it had accepted
(`IslandCoordinator.passedTicks`, `RetainedSolver.afterCutOff`); the slices after it go on from the largest step the last one took until they are whole again.
A job's accepted steps are still not committed: the ports' plans, the coupled heat sides' reads and the reactions are stated for its whole slice. Only islands
whose job was cut off see it.

**A refusal at one temperature** (*measured* on the mixture the log now names). At 374.21 K and 138.2 bar the engine found "a further fluid phase" in the loop's
hydrogen (0.1 % water, a trace of amine and residue); 0.01 K to either side it answers a gas with 7e-6 of liquid. The trial for a watery liquid stood on a saddle
of the tangent-plane distance (0.887, far from any phase): its curvature is slightly negative in one direction, so Newton was refused at every point and the
substitution moved it by 1e-13 a step, 1,000 steps long.

*Built:* past the ordinary 100 steps a trial shifts its Hessian until it is positive definite and takes that step (`TangentPlaneStability.newtonStep`). It is off the
saddle in 24 steps and ends at the gas itself. A trial that ends inside 100 steps is unchanged to the bit. `SaddleTrialTest` holds the point between its neighbours.

**U-500's long hydrogen outage** (*measured* on save 29,701). With the oil to R-502 stopped the column still draws its smallest feed, 0.47 kg/s, and drains D-504 in
2,000 ticks. Its gas then blows through the feed line and its two heaters into fittings of 117 kg of residue vapour at 711 K. A job accepted 0.7 to 1.7 s of its
20 s, and 19 jobs were lost in a row.

## 20. Fixed: three causes that held the joined world from its first minute

First joined run of U-300 to U-700 (HEAD 049daf872, 2026-12-29, stopped at tick 5,577). One island of 238, then 286 nodes held from tick 540, again from 600 and from
4,402. Replayed offline from the saves at 542, 701 and 4,702 (`tmp/joined-singular/`). The first cut-off line: `island=14799 slice=600-601 passes=419 failed_passes=121
state_calls=3466743 steps_accepted=0 steps_refused=16 step=3.052e-06 opened_short=2 opened_all=33`.

**A valve onto a line the solve had shut** (*measured*, save 542). P-702 stands without water, so nothing enters the wash header and its fittings keep the pressure they were
laid out at, 50 bar. Expected: P-702's spillback opens at 5 bar and gives nothing; the fittings behind it stand at D-702's pressure. The code shut D-702's nozzle for the
solve, because the drum holds nothing yet and the start's pressures point out of it. A regulating valve states its inlet's pressure or a flow, so the fittings between
the two had no row for their pressure: singular at every step size (rank 1,113 of 1,114).
*Built:* after the closures a solve takes on its start's pressures, and again after those of a valve's opening, the only way on from a regulating valve is taken back
(`OneWayClosures.openSealedOutlets`). A pressure valve a failed pass opens takes its line with it, as one a converged pass opens did already.

**A header whose flows balance** (*measured*, save 4,702). U-400's make-up machine K-402 (three stages) gave 0.75450356649 kg/s and the valve behind it takes 0.75450356640.
Expected: whatever the machine gives over the valve's take lifts the header to its spillback's set, 159.6 bar, and goes back. The rule that opens the spillback after a
failed pass asks whether the set flows balance, and they did, to 1.2e-10; the header stood at the machine's own relief rise, 499 bar, where Newton stalls.
*Built:* where that rule finds nothing, a shut pressure valve out of such a header opens, once a solve, if the failed pass has the header over its set
(`DeviceModes.liftForLevel`).

**A retry that began where nothing had passed** (*measured*). After a job with no accepted step the retry started at half the smallest step refused: 6e-6, 7e-10, 2e-14 s. Such
steps hold faults of their own (below), and no retry could pass. *Built:* the retry starts small only where a small step had been accepted (`RetainedSolver.afterCutOff`).

| Replay of the held job | before | after |
|---|---|---|
| save 542 | singular; 10 steps tried, 6 accepted | 2 steps, none refused, 11 passes |
| save 701 | 188 passes, 2.14 M state calls | 50 passes, 0.44 M |
| save 4,702, first step 0.2 s | no step accepted in 45 s | 13 steps, none refused, 89 passes, 0.89 M |
| save 4,702, whole first step | 143 passes, 1.77 M | 128 passes, 1.47 M |

**Open:** started at 1.6 ms, save 4,702 still finds no step (Newton stalls at residuals of 30 to 1,200); no job starts there now. U-800's raw gas main asks four passes
more a solve: with its outlet shut each of its four valves is tried open in turn, singular between.
Tests: `OpeningValveTest.theOnlyWayOnFromARegulatingValveStaysOpen`, `.aSpillbackOpensWhereTheIterateStandsOverItsSet`.

## 21. The joined world's second run: a pump that starts into an empty line (2026-12-29)

**Expected.** U-500's boot pump starts at a tenth of its speed and pushes sour water into its header, which never held anything. The water fills the line's fittings and runs on.

**What the code did** (measured, save of tick 4,476, network 14,851 at tick 3,500). The header's fittings are placeholders: they stand for an unfilled line and hold a guess, nitrogen (section 24).
A placeholder takes what a *converged* pass brings it. Laid out as nitrogen, the fittings had no unknown for the water, their energy rows ran from 12 to 5,000 K, and no pass converged at any step size
from 4 s to 0.1 s. Thirteen jobs in a row were cut off at the 45 s limit with no step accepted, and the network stood from tick 3,500 to the end of the run.

**Two rules, no special case.**

1. Where a pass fails, the placeholders that a pump starting in this step reaches take what it lifts, once in a solve (`StartSeeds.startedPumps`). Lines that converge as before do not reach the rule. A pump whose own suction is still a placeholder
   fills nothing: it has nothing to lift (`StillLineWorldTest`; the first form primed such a pump, found by the picks).
2. A step refused after such a take never filled the line, so the next, shorter try starts from the point the refused one started from (`PassiveStepSolver.beforeTake`). It started from the island's
   balance before, which has no answer on this network; the balance's last flows shut the line behind the pump, and every shorter step failed as the first had.

**Replays of the held jobs, on the working tree** (measured, the job's own sets and the 45 s limit):

| Job | Before | After |
|---|---|---|
| 14,851 at 3,500, 20 s | 0 steps accepted, 4.1 M state calls | 40 steps accepted, cut off near its end |
| 14,846 at 2,233, 6.4 s | 0 steps accepted, 5.2 M state calls | 6 steps accepted, 0.67 M state calls, complete |

The first job's steps are short because D-504 (20.9 m3) presses up from 1 bar on its first let-down gas, 4 % in a step; a cut-off job goes on in a shorter slice. Its replay needs the columns, the heat in
transit and each pump's live speed; without them the job converges, which cost two wrong readings.

**Test:** `PlaceholderTakeClosureTest.aRefusedStepsTakeLeavesTheNextStepWhereItStarted`.

**Then open, cured in section 22:** U-800's raw gas main costs 6 to 10 extra passes in each step while its outlet valve is shut (its import valve opens first, and the three purge valves are shut one by one after a singular pass each).

**Picks** since 986553ff0 (603 classes, 2,297 tests): three failures. Two in `StillLineWorldTest`, cured above and run again; `SimulatorColumnsTest` in Chinese waits for the translation commit.

## 22. The joined world's third run: steps that cost too much, and a trickle over standing water (2026-12-29)

**Expected.** U-800's product comes on at tick 3,300 while U-500's first oil flashes in D-504. That drum has 20.9 m3 and stands at 1.2 bar; its let-down gas raises it by 0.25 bar a second. A step that changes it by 5 % at most is
0.15 to 0.25 s, so a slice of 20 s takes some forty steps as it fills. At 3 passes a step that fits the job's 45 s.

**What the code did** (measured, run on 82e5e39ee). The hydrogen network (island 14,850: U-300, U-400, U-500 and U-800, 300 connections) was cut off in 14 jobs. The first: slice 3,300 to 3,400, 56 passes, 20 of them failed, 4.09 M state calls, no step accepted.
Its steps took 17 to 20 passes. U-700's sour gas line (island 14,857, three nodes) held at 5,325 for good. U-500 never reached its off gas.

**What was tried again and again, and the rule for each.** No rule names a unit.

| # | Physics | The code | Rule |
|---|---|---|---|
| 1 | A gas main whose user takes nothing fills to its strongest supply and stands. | Three purge valves and the import regulated at their sets into it. The balance has no root, so 3 passes failed and 6 more put the valves back, in every step. | Such a set of valves is seen before the pass (`DeviceModes.levelHasNoRoot`), and of several inlets with no way out only the strongest stays open. An inlet the others leave less than nothing starts shut (`ControlConstraints.shutLines`), and so does a valve set to 0. |
| 2 | A drum that changes by 41 % in 2 s and 82 % in 4 s changes by 5 % in 0.24 s. | The step was halved once for each refusal: six solves for the one that passed. | Two refusals at half size say how the change falls; the sizes they rule out are not tried (`PassiveIntervalSolver.halvings`). |
| 3 | P-403 at a tenth of its speed lifts 0.3 m; its empty line climbs 15 m. It stands. | The empty line's first fitting showed the air it was built on, so the pump started in every step, was filled in after three failed passes, and shut. | A pump before an empty line is asked for the pressure and the height where that line ends (`DeviceModes.emptyLine`). |
| 4 | The little wash water that comes with D-504's oil goes into 20 m3 of gas. | The step's first pass gave the drum a water phase of its own, which has no root: 3 to 5 failed passes, and valves shut on the way. | A phase the vessel takes up does not enter (`StartSeeds.takesUp`: one flash of what it holds and what comes). |
| 5 | Wet gas at 40 °C enters a fitting of steam at 95 °C. Water condenses. | The fitting was laid out as gas, and its Newton went to 66 K. | A stalled fitting of gas starts again from its own flash, as one of two phases did (`PhaseActiveSet.stalled`). |
| 6 | One valve asks for more than its line brings. | A failed pass at the first, guessed step size opened all thirty flow valves of the network; the passes after it ran heater coils at 100 times their flow and cost half the job. | At a guessed size the last rung opens a valve only where one alone regulates. After five refusals it is climbed as before. |
| 7 | 0.035 kg/s of sour gas, 33 K colder than before, passes over 20 g of water standing in a wide fitting. | Section 11's rule mixes what last passed into a flow less than a gauge resolves; the books pass what comes alone. While both are one gas that is the same. Another gas had no booked state in equilibrium at the rows' temperature: refused at all 20 sizes. | Such a fitting is stated once more on what now arrives (`PhaseActiveSet.overtaken`). |

A refused step that had filled a pump's empty line fills it before the next try's first pass (`PassiveStepSolver.fillsFirst`), which spares that try the three failures.

**Replays of the held jobs** (measured, each job's own sets, the 45 s limit; the last two start cold from their save, which the game did not):

| Job | In the run | With the rules |
|---|---|---|
| 14,850 at 3,300, 20 s | 0 steps accepted, 4.09 M state calls | complete: 40 steps, 119 passes, 3.08 M |
| 14,850 at 5,300, 20 s | 10 steps, 2.29 M | complete: 33 steps, 98 passes, 2.16 M |
| 14,857 at 5,325, 20 s | held for good | complete: 3 steps, 6 passes |
| 14,850 at 3,400, 20 s | 0 steps, 3.68 M | 3 steps accepted, cut off at 4.25 M |
| 14,850 at 4,100, 20 s | 0 steps, 3.27 M | 1 step accepted, cut off at 5.03 M |

**What is left of the cost** in the last two (measured): several column outlets that open in one step open one pass after the other, and the first oil in a line full of gas has no root at 4 s, where 2 s passes.

**Tests:** `JoinedMainTest` (rules 1, 2 and 3), `FittingVolumeTest.anotherGasOverStandingWater` (rule 7). Rules 4 to 6 are read off the replays alone. **Picks** since 82e5e39ee: 2,140 tests, one failure, the Chinese line of
`SimulatorColumnsTest` that waits for the translation commit.

## 23. The joined world's fourth run: a pump that waited for its line, and its drive for the pump (2026-12-29)

Run on `058d1531d`, stopped by hand at tick 8,950: U-700 never fed its stripper, so nothing more could be proved.

- **Expected.** P-701 lifts 7.2 l/s of sour water 15 m into T-701. Its drive finds the speed: some 85 % of its rated one.
- **What happened [M].** P-701 turned at 40 %, falling to 36 %, and passed nothing from tick 2,950 on. D-701 took 3.5 to 6.0 kg/s and filled: 44 % at 4,150, 73 % at 6,550, full at 7,900. Every slice after that was cut off.
- **Cause, a fault of section 22's own rule.** A pump under an empty line now opens only when it can lift to the node the line comes to. Its drive still read the head booked at the shut pump, which was that to the line's
  first fitting: 40 kPa, against 150. The drive held the speed for 40, and the pump waited for 150.
- **Cure.** A mover that stands before an empty line books the head that line asks (`DeviceModes.askEmptyLines`), the one its mode is judged by. `JoinedMainTest.aPumpThatCannotLiftIntoItsEmptyLineStands` reads it; on the run's
  own save of tick 3,900 the booked head goes from 40 to 150 kPa **[M]**.
- **Cut-offs before that [M]:** slice 3,100 of island 14850 (75 passes, 3.54 M state calls; no save) and 3,800 of 14853 (172 passes, 3.57 M). Tests ran beside the review at both ticks. Alone, slice 3,800 completes: 160 passes,
  9 of 14 steps, 3.69 M state calls.
- **Open:** a drum full of liquid whose gas line then takes the liquid holds its island (saves `joined-8001`, `-8401`, `-8801`; the gas line's two fittings run to 5,010 K and 10 K in the Newton). It is an upset the run
  no longer reaches; it is a fault all the same.

## 24. Lines that never held anything: facts (2026-12-29, nothing built)

*Read* in the code unless marked.

**What a placeholder holds.** A line's fittings are built on the state of the network's first boundary, the one with the lowest identity (`PhysicalFluidTopology` 871-890).
- Where that is a cut unit's port, or an empty vessel, they are placeholders on nitrogen at **that boundary's pressure** (`UnitPorts.Kind.boundaries`: `NetworkReduction.ambient(model, pressure)`, 298 K).
- **The wash header's 50 bar** is such a pressure: a port of R-301, whose outlet set is 50 bar. *Measured*: 5,000 kPa in the save. *Inferred*: that it is this port, the only one at 50.00 bar. U-300's reactor so set the pressure shown by an empty water line of U-700.
- A placeholder under its rest takes the pressure at which it drains into its lowest receiver (`BalanceStart.Start.rest`); one without a rest keeps the port's (`balanceStarts`, `if(Double.isNaN(rest))`).
- **The 57 kg was my misreading** (section 21 is corrected): 56.84 kg is the *state's* extent, 1 m3 of nitrogen at 50 bar, and is the same at every bore. The fitting's own buffer is scaled to its size (`PassiveNetwork.mintedJunction`):
  20 m times its bore's area at the game's time factor of 4, so 9 kg at 50 bar in a 0.1 m line *(computed)*, 0.2 at 1 bar. That is still nitrogen no one put there.

**When it takes its contents** (`StartSeeds.taken`): when a pass's flows bring it 1e-6 kg/s or more from a node that is no placeholder, in one of two places: at the solve's start from the start flows (`arrivingPhases`), or after a pass that **converged**
(`PassiveStepSolver` 1140). It is then filled whole, sized on what came, and booked as one `MINT` at the fitting (`StartSeeds.minted`).

**Why that did not fire**

| Line | Why |
|---|---|
| P-503's and the boot pump's header | The pump starts in this step, so the start flows bring nothing. The first pass holds the fittings as nitrogen and has no unknown for water. It cannot converge, so the second place is never reached. |
| The wash header's spillback | Nothing flows yet, rightly. But the header's *shown* 50 bar stands over the spillback's set of 5, so the valve regulates (`DeviceModes.nextMode` reads the state) onto a nozzle that is shut. No fill was missing; an empty line had a pressure. |

**My cures were three patches of one gap**: `startedPumps`, `emptyLine` with `askEmptyLines`, and `fillsFirst`. Each tells one reader that a placeholder's state is no fact.

**What stands against the one rule** (a line that never held anything has no unknowns, and is filled whole at the first flow into it)
1. *A pass's nodes are fixed when its equations are built* (`StepEquations`). There is a way: `PhaseActiveSet.emptyingGraph` already gives a pass a graph whose nodes are other than the step's. The unfilled part would be left out there.
2. *What opens the line.* With no unknown there, a mover or a valve needs the pressure at the line's far end. `emptyLine` gives it for a mover. A valve, a passive end and a vessel's nozzle need the same question.
3. *Everything that reads a pressure must know "none"*: mode decisions, `levelHasNoRoot`, `ControlConstraints.shutLines`, `GasPocket` (which has a case already), a sensor (it would read "no reading") and the screens.
4. *A branch*: the fill stops at a shut valve, so a line fills in parts, each at its own first flow. Where two supplies meet in one step, `taken` mixes them.
5. *The amount does not change*: today's take mints the same volume. Neither does the save: the mark is stored (`FluidCheckpointCodec` 687).
6. *Rest*: a network certified at rest would hold nodes no pass solved; `StillLines` and the certificates read every node.

It would remove `startedPumps`, `askEmptyLines`, `fillsFirst`, the second pass after a take, and the ambient's booking in `minted`.

## 25. Open design item: the ladder after a failed pass (2026-12-29, not rebuilt now)

**The one statement its device rungs are instances of:** *after a failed pass, a device whose own law contradicts its mode at the pass's state changes mode.*

| Order | Rung (`PassiveStepSolver`) | Since | What it says | Under the statement |
|---|---|---|---|---|
| 1 | a struck phase comes back (840) | before | the phase was needed | no: phases |
| 2 | `startedPumps` (845) | this batch | a starting pump's empty line takes what it lifts | no: goes with section 24's rule |
| 3 | `shutReversed` (854) | this batch | a pressure valve runs backwards: shut | yes |
| 4 | `openForLevel` (856) | 24 Dec | set flows round a pocket do not balance | no: a statement on a pocket, not on a device |
| 5 | `liftForLevel` (858) | this batch | a shut pressure valve stands over its set: open | yes |
| 6 | `cavitates` (861) | before | a pump's suction is under its vapour pressure | yes |
| 7 | `flashes`, `runsDry` (864, 871) | before | a node changes phase, a vessel empties | no: phases |
| 8 | `openStarved` (877) | 11 Nov | a flow valve on a dry supply: open | yes |
| 9 | a refuted phase, `foldedIterate` (891, 893) | before | | no: phases |
| 10 | `openPumping` (895, 927) | 24 Dec | a flow valve is asked to pump: open | yes |
| 11 | `throttle`, `bubbleFlashes`, `stalled` (903, 912, 923) | before; `stalled` for gas this batch | a new start for the pass | no: starts |
| 12 | `openFailedRegulators` (928) | 16 Nov | every regulating flow valve: open | no: it asks nothing |

Before the pass, by the same sums as rung 4: `levelHasNoRoot` (this batch).

**What each new rung makes unnecessary**
- `openPumping`, asked first, takes the case `openFailedRegulators` was built for (one valve asked for more than its line passes). `openStarved` is its special case, a line that brings nothing.
- `shutReversed` and `liftForLevel` replace nothing older: no rung moved a pressure valve before, but `openForLevel` where the sums say so.
- **`openFailedRegulators` was still reached after my cures** [M]: once each in two of the seven cut-off jobs of the fourth run. In the third run's longest and cut-off jobs, 16 of 146 reached it. So it cannot go yet; which valve was wrong there is not known.

## 26. Answers owed (2026-12-29)

**The stability trial** (`9101cf7ac`, `TangentPlaneStability.newtonStep`, 480-530). A trial that ran past the ordinary 100 steps stood at a saddle, where substitution gains 1e-13 a step. There, and only past step 100, the least of a row of shifts (1e-6, times 4)
that makes the Hessian positive definite is added to its diagonal. The step still descends. *Owed until I may run*: how many trials pass 100 steps over the picks, before and after. No reference moved in the picks run then.

**Why a trial without an answer was read as a further phase: the code still says so.** `FluidThermodynamics.adopt` (1204-1210) throws `UnsupportedPhases`, a hold, for `UNSTABLE_PRODUCT` *and* for `UNRESOLVED_PRODUCT` ("not excluded"). The first is a finding, the
second a numerical guard, and a guard may not hold. **Proposed:** `UNRESOLVED_PRODUCT` falls through to the exception below it (did not converge), which refuses the step; a shorter one asks at another state. One condition goes. `V3FeedFlash` 102 has
the same reading for a column's feed.

**U-500's marks, old and new** (`u500-short`, 28 Dec 21:24; `tmp/u500-hydrogen-outage/log.txt`, 29 Dec 02:32) [M]

| Mark | Old | New | | Mark | Old | New |
|---|---|---|---|---|---|---|
| Hydrogen to R-502 | 601 | 601 | | Naphtha, jet, diesel | 4,059 | 5,087 |
| Hydrogen to R-501 | 1,201 | 1,108 | | Column water | 4,101 | 5,001 |
| Oil on R-501 | 1,901 | 1,901 | | Levels at their sets | 4,401 | 4,401 |
| Oil on R-502 | 2,801 | 2,901 | | Off gas | 4,813 | 5,513 |
| Unconverted oil | 3,503 | 3,503 | | Wash by P-503, P-504 | - | 3,801, 5,901 |

- **The first late mark, column water, waits for converted oil.** T-501 passes its feed on ("the feed leaves as bottoms") until 4,500, against 3,600. R-502 stands 10 to 16 K colder from 3,300 to 4,000, so it converts less. Its oil comes 26 K colder (289 against
  315 C at 4,001), from a D-502 that is 29 K colder (252 against 281).
- **D-502 is colder because E-501 takes more of the effluent**: 1.8 kg/s against 0.3 from the first oil on, 3.9 against 0.7 at 4,001. So the feed comes in 23 K hotter and D-502's feed 29 K colder. By 11,900 both runs stand alike (4.5 and 4.3 kg/s, 250 and
  244 C): the old run was the one far from its rest, and came up on heat it later gave away.
- **What sent E-501's loop another way is not known.** Between the runs, programs began to count time by their readings (`ProgramRun.clock`), and the wash water came by pumps. *Candidate*: the first.
- **A second finding:** the wash pumps' drives climb by 4 to 6 % a cadence. P-504 needs 2,500 ticks from 0.40 to 1.04 kg/s, P-503 1,900 from 0.45 to 1.80, where the valves gave their set at once. For that time the water does not follow the oil.

**The wash water does not explain U-500's late products; the first water and the boots, in ticks** [M]

| | Old: a flow valve on a 140 bar supply | New: a pump on the 5 bar header |
|---|---|---|
| Permissive (suction over 2.5 bar) | - | met by 200 (4.8 bar) |
| First water, R-501's and R-502's effluent | 1,401 and 2,801 at the latest, with the oil, at the full rate | 200, both at 0.275 kg/s, the pump's lowest speed |
| Full rate | the same | 3,301 and 5,401 |
| D-501's boot at its 50 %, sour water leaves | 3,301 | 4,001 to 4,401 |
| D-503's boot at its 50 % | 4,001 | 4,001 |

- The water joins the effluents behind E-501 and E-505, so it cannot change what those take. And from 1,301 to 2,001 both runs show **the same feed temperature** (67, 219, 248, 255, 257, 258 C) while E-501's loop asks 0.30 kg/s in one and 1.80 in the other.
  The same reading gave another answer, so it is the loop. That points at the one change made to every program between the runs, the clock of N1. *Not proved*: one replay of the come-up with the loop's own state would.
- The drums' boots are filled later, and no late product waits for them.

**Found: a plunger pump's drive creeps up to its speed (an engine fault, not cured)**
- **Expected.** A variable-speed motor gives its full torque at any speed under its base speed. A plunger pump asks the same torque at any speed, set by its pressure. P-503's motor has 38 % more than that, P-504's 27 % *(computed from the steps)*. It is at its speed in seconds.
- **What the code does.** Below its set speed a drive takes `SpeedControl.powerLimited`: speed times (power it can give / power asked) to the power 1/6, a step damped for loads that go with the cube of the speed. For a plunger both powers go with the speed, so
  the ratio never changes: 1.38 and 1.27 give 5.5 and 4.0 % a slice for ever [M: 1.054 to 1.056 and 1.036 to 1.041]. It says CURRENT LIMITED with torque to spare. From lowest speed to P-504's set it takes 2,500 ticks.
- **Proposed.** `ShaftTrain.limited`: where the motor gives more than the load asks and the load's machine is a positive displacement one, the set speed at once, as when the load fits. All plunger pumps move, the lean solvent's three too.

**The hydrogen outage that dries D-504.** Yes, it is a real course: with R-502's oil stopped D-504 gets nothing, the column goes on drawing its least feed, and gas follows the last oil through the heaters. A plant stops it with a low-low level switch that shuts
the column's feed valve, against gas breaking through from 8 bar into a column at 1.7. U-500 has the level loop alone, whose least is 0.47 kg/s. *Proposed for the realism package*: that switch on D-504, with the feed heater's fuel.

**A player's own line gets the same first pressure as the wash header where its network meets a cut unit** (a reactor, purifier, boiler, desalter or tower): that unit's port has the lowest identity and gives the state. With no such unit the empty line stands at 1 atm, whatever its two
ends hold: a line between a 1.2 bar drum and a 49 bar pump does too. *Proposed*, if the one rule of section 24 is not built: `PhysicalFluidTopology` 885 builds an unfilled line on 1 atm always.

## 27. Written after the rulings of 07:43 (2026-12-29, nothing compiled, no test run)

**A lost signal: the logic trips, but the box is not scanned (engine fault, cure not built).**
- **Expected.** A pump's low suction switch that loses its signal stops the pump.
- **What the code does** *(read)*. A program with no timer and only installed sensors is scanned when a network of one of its devices commits (`ControlDue.committed`), or at a cadence while its status is no plain one (`heartbeat`). U-300's supply was shut whole: its line had no
  source, fell out of the compiled networks with P-302, and no network owned either device. The last status was CONTROLLING, so the box had no reason to scan. Its last word, run, stood. *Measured*: the box wrote no status after the outage. The permissive itself
  stops on no reading, and a test holds that (`HydroControlsTest.aWashPumpStandsWithoutItsHeader`).
- **Whom it meets.** Any player's box without a timer whose sensors stand on a line that loses its last source. In the test world that is the three wash pumps; the low level switches read drums, which keep their networks.
- **Proposed**: a box one of whose installed sensors stands on no network is on the heartbeat. It then reads no signal, its handles take their own fail action, and NO SIGNAL keeps it scanned. One condition in `ControlDue`, with its test: `tmp/unbuilt/lost-signal-scan.patch`.

**The program clock is cleared by reading** (point 6). What each part does when a reading that stood for five cadences comes back:

| Part | Over the clock's jump |
|---|---|
| Timer, totalizer | count the time that passed, as ruled |
| Search law (every temperature loop, E-501's) | **has no integral.** One scan makes at most one move, at most a quarter of the span. The time only ages the wait for the last move's answer |
| The engine's own laws (level, flow, pressure) | do not read the program's clock: they go by the ticks of their own two readings, as before the change |
| My make-up's slower balance | averages what the loop takes over the time between its readings: 10 % a cadence, 47 % after six. An average of a flow that was measured over that time, no sum |
| Ramp | **moves by its rate times the whole jump**, six cadences' worth. No program of the mod's own has one; a player may |

- So nothing makes up missed moves. The test is written: `ProgramRunTest.aLoopWhoseReadingStoodMovesOnceWhenItComesBack`.
- **What the change did do**: before it a loop took looks and moves on a reading that stood; now it waits. E-501's loop therefore makes fewer moves while the unit comes up *(inferred, for U-500's difference; not proved)*.
- **One side effect stays**: a stand lengthens the quiet time the law learns, up to the stand's length, and that fades by 2 % a move. The same held before.
- **For the ramp** I propose no change: a held network catches up on the time it stood, so the ramp counts time the process passed too.

**`V3FeedFlash` 102: nothing to build.** A column whose feed's flash has no answer gets a failed solve (`V3ColumnCalculator` 686: not converged). The column keeps the table it has and says SOLVE REFUSED with the table's age; it is asked again when its feed
leaves the bands. On its first solve it waits for another state. No network is held. *Read.*

**`UNRESOLVED_PRODUCT` refuses the step: one consequence.** The start seeds keep their guess where a flash gives a *hold*, in five places (`StartSeeds` four, `StepEquations` 705), and let any other refusal through. So a seed whose flash is unresolved now refuses the step, where it kept its guess before; the step is tried shorter.
The seed is only a guess, so its flash's failure of either kind says nothing of the step. *Proposed*: those five catch every refused flash. Not written.

**The plunger drive as written.** Each machine law states whether it asks the same torque at every speed (`MachineLaw.constantTorque`; a plunger pump does, and so does every frame). Where all of a train's load does, and the motor has the torque, the drive goes to
min(set, speed at which the rating is spent) in one step; a gearbox's limit goes by the same law. Two things to know:
- **The reciprocating compressors move too**, not the plunger pumps alone: the make-up machines are frames.
- **An undersized motor on a line whose drop grows with the flow** can go up at once and come down damped, again and again. The damped step came to rest there. A motor picked for its machine never meets it.

**Counters.** The stability trials past 100 steps are counted by `tmp/unbuilt/trial-count.patch` over the picks, never committed: trials past 100, those where a shifted step was taken, those without an answer. The second number is exactly the trials that go another way than before.

**Ruled 07:54 and written, still unbuilt.**
- **The scan cure is in**, with a test on a real interlock program: its meter's line belongs to no network, the box is due, and its scan writes the stop. That the drive then stops in the world is not run yet.
- **A start guess is kept for any refused flash**, in five places: what arrives in an empty vessel (`StartSeeds` 312), a junction's mixture of its stock and what arrives (335), a junction's take (451), a junction's own split at a tried pressure (658), a seed whose phase was drawn off
  (`StepEquations` 705). A refused flash of a result still refuses the step. **The sixth is no such guess** (a vessel's own first one, `StartSeeds` 67; read 2026-12-29, nothing built):
  - *No flash stands there that could fail.* The vessel's phases and amounts are its committed ones; only 1e-12 of its amount of each compound that can reach it is put beside them (`repartition`). It flashes only a state that holds no fluid, which the line above has left out,
    and the two evaluations of what arrives (`arrivingInVessel`, `takesUp`) already keep the seed when refused. What can still fail is the state itself, at the vessel's own temperature and pressure, and then nothing can be solved from it.
  - *The traces are read*: by `PhaseLayout.support` (which phases a compound has unknowns in), by `PhaseLayout.encode` (the unknown's start: above zero with the trace, on the boundary at zero without it), and by a frozen draw's stream, which has a rule of its own to book none of it (`ConservativeTransport` 362).
- **A motor too small for its line** tries its set once. After it had to step down it closes in by the damped step until it stands on its set, or its machine is booked on another network, as after every topology change. A changed set alone does not free it: on the same line a higher set
  cannot be held either, and a lower one it can hold is reached at once or by the damped step. Engine state, one flag a train, not saved: a load tries once more.
- **No safety valve lets out more than 0.1 kg over a review's whole run**, its outages included.

## 28. Those cures under Gradle, and U-400's start (2026-12-29)

*Measured*, on package R merged (`83d442c76`): 4,693 tests of the picks since `0be3cd87d`. Six failed. Three are package R's plant limits, one is the translation commit's, and two were mine and are cured:
- the make-up's slow balance (`HoldLaws`) called `Math.pow` where the engine's mathematics must be the deterministic one;
- the unfilled line's test stood a valve on a unit's port with no pipe between, so nothing was joined.

The stability trials (section 19) counted over the same run and the sheets beside it: 69 went past 100 steps, 65 of them were led off their saddle, none was left open.

**U-400 did not start, and passed on luck before.** *Measured* in the save of tick 6,701: all the gas K-401 gave, 1.93 kg/s, went through the reactor's quench, and none to its top.
- *Read:* a quench valve was built open to its share at rest, 2.5 kg/s for the three. Its loop leaves it there while no thermowell reads, and none reads until gas has come to the top.
- *Why now and not before (inferred):* the line to the top is built at 1 atm since section 27, where it stood at the reactor's own 150 bar and let a first breath through.
- *Cure:* a reactor of the plant is built with its quench valves shut; each loop opens its own. U-400 then has hydrogen on the bed 101 ticks after its settings (before: 301) and oil 901 after.
- *Seen beside it, not cured:* the line to the top never took hydrogen, for it had no flow. It stood at the header's pressure and weighed as the nitrogen it is built on: 49 kPa up to the nozzle at 150 bar, where hydrogen weighs 3. With more to give than that a
  compressor still gets through. That is one more reader for the open rule of section 24. A form was tried and taken back: a line that stands open to gas over 1 atm fills with it, hop by hop (`tmp/unbuilt/pressed.patch`). It filled the line.

U-400 alone then runs until its third bed reaches 501 °C at tick 2,901, the known fault its new reactors cure. It has no job cut off to there; its feed outage, where the cut-offs were, is not reached in this form.

## 29. A row of compressors before a flow valve, held with the right modes (2026-12-29)

**Expected.** Nitrogen from a header at 21.8 bar goes through three compressors of 0.4094, 0.2263 and 0.1231 m³/s, each to three times its suction at most and on motors of 900, 1000 and 1000 kW, and through a flow valve set to 9 kg/s into 112.2 bar.
Cold, the row can give the 9: the first machine takes 9.4, and at 9 its motor holds it to 43.6 bar; the next two make 87.9 and 168.2, and the valve takes the rest. No cooler stands between the machines, so the fittings warm to 414 and 531 K.
The third machine then takes 0.1231 m³/s of gas at 54.1 kg/m³, 6.65 kg/s, and the valve stands wide open.

**What the code did** (*measured*, `CompressorsInSeriesTest`). It held the network in its first second, "Phase/device active-set cycle", at 20 step sizes. The modes were not at fault: the first pass had the right set, with its fittings at the answer's own pressures, and Newton stalled on it.
The valve was then opened, that pass converged at 9.39 kg/s, over the set, the valve regulated, and Newton stalled again: the third repeat of a key.
- *Why Newton stalled:* a pass took its flows and pressures from the balance and left each machine's rise at none, where 21.8, 44.3 and 80.3 bar belong. A set-flow mover gives up 0.4 % of its displacement over its whole relief rise until the relief opens. With the flow fixed by the valve at 96 %, the first
  step asked for more than ten relief rises, and a fitting stood at 1,700 bar.
- *The motors are not the cause:* without their limit a valve turned from 12 to 5 kg/s while the row ran was held too. Of six such changes of the set five were held.

**The rule** (`FlowControl.Mover.startRise`, asked by `StartSeeds.startPoint`). A mover on its law with no carried rise starts at the rise its law gives at its start flow, from none to its rise at no flow. It is a start alone: no equation, mode, limit or book reads it.
The rise that the start's pressures ask was tried in its place: it clears the holds too, but leaves five cycles in one of the set changes (*inferred:* after an open valve regulates, the pressures are still the open line's).

| *Measured* | Passes / failed / Newton steps before | after |
|---|---|---|
| The case above | 105 / 54 / 575, held | 45 / 1 / 243 over 2,000 ticks |
| Six changes of the set | 5 held | none held, no failed pass |
| `HydroLoopWorldTest` | 1,435 / 3 / 9,306 | 1,435 / 3 / 9,326 |
| `JunctionSeedingGateTest`, the buffer washed by nitrogen | 106 / 0 / 951 | the same |

The one failed pass left is the step in which the row has warmed past 9 kg/s: the set has no answer there, and the valve opens. The test's 9 kg/s was the cold row's; it asserts 6.652 now, and sets of 4 and 6 kg/s, a set turned down, shut and opened again while the row runs.

*Run*: 2,330 tests of the picks since `2d9caac01`, two failed, neither by this rule. One is the Chinese text the translation commit brings. The other, `ReactorCutTest.theInletPortsFollowTheBedsDropWithoutAnEdit`, fails with the same two figures on the solver without the rule
(107,265.8 and 100,047.8 Pa at the feed's and the hydrogen's port on the way down). *Candidate*: `e7b1e4ad2`, since when a bed's drop follows what its last cycle took. No reference moved.

## 30. Two compressors with a bypass round the second never start (2026-12-29, traced; built since, section 35)

**Expected.** Nitrogen at 21.8 bar, compressors of 0.04 and 0.0226 m³/s, each to three times its suction, into 112.2 bar. A line with a check valve goes round the second. It helps while the second stands; once that runs, its discharge shuts the valve, and the row gives what it gives without the line: 0.916 kg/s.

**What the code did** (*measured* on the rule of section 29). No flow, and no hold. Two causes, each enough by itself:
- **The second machine is switched off by the plant's layout, before any solve.** `TopologyCompiler.invalidPumps` looks from a mover's one side to its other through every pipe, valve and mover, and stops at vessels alone. Where it gets there, `PhysicalFluidTopology.control` gives the machine no displacement, and its page
  says "pump needs two ports without a zero-storage bypass". The rule dates from 2026-09-16. It asks neither which way a check valve lets through nor whether a valve is shut. It also stops a machine beside a second one in parallel, one with a shut valve round it, and one with a spillback to its suction.
- **The first machine is asked for the header's pressure through the bypass**, where the machines are switched on after the lines were built. `DeviceModes.emptyLine` stops at the next mover, but goes round it by the line: 90.4 bar against a limit of 43.6.

*Measured* in scratch copies, kg/s to the header: running from the start / switched on later; one figure alone is the start.

| Round the second machine | Now | Without the loop search | And with the walk ended at the next running mover |
|---|---|---|---|
| Check valve | no flow / no flow | 0.916 / no flow | 0.916 / 0.916 kg/s |
| A third compressor | no flow | 0.917 / 0.917 | 0.917 / 0.917 |
| A shut flow valve | no flow | 0.916 / 0.916 | 0.916 / 0.916 |
| A plain pipe | no flow | the second turns its gas round the pipe, nothing goes on | the same |
| Spillback at 100 bar, header at 80, 0.4 kg/s taken | no flow | 0.400, and 0.474 back | the same |
| Spillback at 100 bar, header at 112.2 | no flow | **held in its first step** (a fitting at 1,053 bar) | the same |

**Proposed.** The layout keeps only its check of two ports and leaves what a line round a machine does to the solver; the walk of an empty line ends without an answer at a running mover that draws from it, whichever way it gets there. First the held spillback is traced: today that plant stands still with a message, and without the search it would be held.

## 31. Gas that stays in a leg under a line of liquid (2026-12-29, traced and tried in a scratch copy; built since, section 32)

**Expected.** A leg of 0.2 m bore hangs 2 m under a tee that liquid runs through. It holds gas and leads to a pump. The gas rises into the line as long bubbles, U = 0.35 sqrt(g D (ρl − ρg)/ρl) = 0.49 m/s, liquid falls past it, and the pump has a liquid to lift.

**What the code does** (*measured*: a source at 2.6 bar, first nitrogen, then water; a pump of 400 m on the leg, a header at 30 bar). 39.0 kg/s of water passes the tee, the leg keeps nitrogen of 2.7 kg/m³ to the end, and the pump stands `CLOSED`. A leg level with the line does the same, and so does crude for water.
With water from the start the same plant runs 32.7 kg/s through the pump.
- *Which rule shuts the pump*: its margin at no flow (`DeviceModes.nextMode`). On 2.7 kg/m³ it rises 0.13 bar at the most, where 27.4 are asked.
- *Why the gas stays (read)*: a line has one flow, and a fitting changes only by what the flows bring it. A standing liquid (`Emptying.standing`) is a gas that passes over a liquid, in the line's one direction. No rule moves two phases opposite ways, and with the pump shut the leg's flow is zero.

**The form tried.** After each accepted step, where a plain line open both ways joins two nodes and its own velocity is under U: the lower node's gas and the upper one's liquid change places, **equal masses**, ρg A U dt of each, at most what either holds. Each phase takes its own enthalpy, and both nodes are flashed at their pressures.
Between two level nodes it stops at equal gas shares.
- *Equal masses, not equal volumes.* A fitting's buffer is a mixing lag of fixed mass and no stock (D46). One that was sized on gas holds liquid in the mass it found: the tee here holds 0.72 kg of water. Equal volumes would ask of it 92 kg it does not have, and a filling rule for all fittings.
  With equal masses the gas leaves at the law's own rate, no node's mass changes, and no pressure or flow is touched. What is left out is that the leg's liquid, once 60 kg for this one, is not taken from the line.

| *Measured* | As it is | With the exchange |
|---|---|---|
| Water, leg under the line / level with it | 0 / 0 kg/s through the pump | 32.7 / 32.5 |
| Crude, leg under the line | 0 | 26.0 |
| Leg over the line | keeps its gas | keeps its gas, no exchange |
| Water with 2 / 5 % of gas by volume, leg under the line | not run | 32.4 / 30.0 |
| Water with 37 % of gas by volume | 0, with that mixture from the start too | **0: the leg holds water, the pump stays shut** |
| `HydroLoopWorldTest`: solves / passes / failed / Newton steps | 1,235 / 1,435 / 3 / 9,326 | the same, no exchange |
| The held junction test | 68 / 106 / 0 / 951 | the same, no exchange |

The leg took 13 exchanges, two flashes each. The enthalpy of the two nodes together moved by 1e-16 of itself.

**U-500's pump will not run by this alone.** Its line is no plain oil. From the outlet to the bleed its density falls from 410.7 to 378.2 kg/m³ over 0.23 bar, which only a mixture with vapour does. P-502 (2,010.7 m, 1.21 times that at no flow) needs 562 kg/m³ or more to reach 135 bar.
So either the liquid is lighter than that and cannot be lifted, or at least 27 % of the volume at the outlet is vapour, 31 % at the tee. A pump that draws 31 % of vapour at 2.4 bar keeps 0.4 % of its head (`GasEntrainment.headShare`). It is asked of what supplies the pump, so a leg of clean liquid does not help, and
at the pump's own flow the line runs faster than U: the vapour would come down with the oil in a real plant too. *Not known*: why T-501's outlet gives vapour.

**Seen beside it, not traced.** The same plant with a header at 2 bar, where the pump runs on the gas itself, is held in the step in which the water arrives.

## 32. Gas rises out of a line at rest: built (2026-12-29)

Section 31's form, as ruled at 21:12: `RisingGas`, called by `PassiveIntervalSolver.run` after each accepted step, beside the trace flush.

**The rule.** A plain line open both ways (no mover, check valve, shut or regulating valve, heat side or filter), its lower node with gas, its upper one with liquid: where the line runs slower than U = 0.35 sqrt(g D (ρl − ρg)/ρl), ρg A U dt of gas goes up and the same mass of liquid comes down, each with its own enthalpy.
Level nodes stop at equal shares of gas by volume. A line that climbs over both its ends passes nothing, a leg over its line keeps its gas. What is under 1 % of a node's volume counts as none (*choice*: a pump's clean zone at 1 bar is 1.05 %).
The two streams are the line's forward and reverse transfer, so sulfur, salts and ions go with their liquid and no meter reads them. An island where such an exchange is due is not at rest (`NetworkReduction.atRest`), nor is an interval that had one.

**Simplifications.**
- *Equal masses, not equal volumes.* A fitting's buffer has a fixed mass and its first fill is a mint, so the leg's real fill, some 60 kg for the leg of section 31, is not taken from the line.
- *A vessel gives liquid and takes gas, never the other way round.* The ruling asked for both ends by one rule. *Measured* with equal masses: a line of 0.13 m³ full of water over the gas nozzle of a 20 m³ drum. Its fitting holds 157 kg, so it asks for 157 kg of nitrogen where the line has room for 0.4: the drum falls from 2.6 bar to 0.90 in 1,000 s and to 0.03 in 8,000.
  So liquid that stands in a line over a gas nozzle stays there, as before. The liquid nozzle has S48's bounds (`StillLines.ROOM`), and gives nothing where the fitting's gas does not fit the space over its liquid.
- A generator, a void, a tower, a vessel drawn as a bulk and a fitting with solids take no part.

S48 (`StillLines`) stays. It trades a whole fitting at an interval's start, water under oil as well, but only under a vessel, and only where all the fitting's lines stand still.

| *Measured* | Before | Now |
|---|---|---|
| Water, leg under the line / level with it | 0 / 0 kg/s through the pump | 32.7 / 32.5 |
| Crude, leg under the line | 0 | 26.0 |
| Water with 2 / 5 % of gas by volume | 0 / 0 | 32.4 / 30.0 |
| Water with 37 % | 0 | 0: the leg holds water, the pump stays shut |
| Leg over the line | keeps its gas | keeps its gas |

**Counted.** `HydroLoopWorldTest`: 2 exchanges, each one flash of the fitting and one closure of the drum, beside 33,538 flashes; a drum's saturated outlet frees 1.1 % of gas as the drum's pressure falls. The held junction test: none.

**Tests.** `RisingGasTest` (the rate against the law, the leg under, level and over, the books to the last bits, a fast line, one-way lines, a drum), `TagTransportTest.theOilThatComesDownForRisingGasBringsItsContents`, `RisingGasWorldTest` in placed blocks.
Picks since 8c7ecb545: 3,755 tests in 557 classes, 3 failed, none by this rule: the Chinese screen text, `ReactorCutTest` with the numbers it had before, `HydroResidueUnitTest` on the oil yield of 97 % (96.8 %, known).
One assertion moved: in `StillLinesTest.aPumpOnGasUnderItsDrumsLiquidLifts` the leg's density after the first interval, whose flows S48 does not know, was asserted under 5 kg/m³ and is asserted under 10, for its gas has begun to rise.

## 33. The held spillback of section 30 (2026-12-29, traced and tried in a scratch copy; built since, section 35)

Two compressors in a row from 21.8 bar, a spillback (pressure valve set at 100 bar) round the second, the header at 112.2 bar, both machines left on (section 30's change).

**Expected.** The spillback holds the discharge at 100 bar, so nothing reaches the header. The second machine turns its gas round the loop: 0.0226 m³/s at the first machine's 65.4 bar, 3 times 21.8, is 1.51 kg/s. The first machine passes nothing.

**What the code does** (*measured*, the first step's passes).
1. The balance shuts the source's line and the header's line, for nothing flows in either: right for the header, too much for the source.
2. The loop then has no way on from the regulating valve, and `OneWayClosures.openSealedOutlets` (section 20) opens **both** lines again. The header is a void and can only take, but nothing in the equations of a pass says so.
3. The pass finds the root in which the header gives: 182 kg/s come back out of 112.2 bar to the 100 the valve holds, go round through the valve and backward through the first machine, and a fitting stands at 1,053 bar.
4. Of the two wrongs in that answer the pass loop cures the device first (A272): the first machine is shut. The next pass starts from the 1,053 bar and has no root. The same at every step size.

**Proposed.** `openSealedOutlets` leaves a line shut that ends in a void standing over the fitting's own pressure: such a line is no way on. (Its other use, section 20's wash header before an empty drum, has no void.)
*Measured* in the scratch copy, with section 30's change: the case solves in one pass on the numbers above. The eight cases run (spillbacks at 60, 100 and 120 bar, headers at 80 and 112.2, a plain pipe, a shut valve) start and run; those that ran before keep their flows. `OpeningValveTest` and `CoolingTowerTest` pass.

**It is not enough by itself.** The loop has no cooler, so its machine's 90 kW or so stay in it. *Measured*: 409 K after 600 ticks and 795 K after 3,900 where the fittings were minted at 100 bar; switched on later, on small fittings, 5,600 K after 600 ticks, and **held at tick 927**, at 6,000 K.
A real machine trips on its discharge temperature. The mod has no such trip: today the layout's switch-off hides the case. A loop through a plain open bypass does not heat, for it has no rise.

## 34. The pump that runs on gas and is held when the water arrives (2026-12-29, built)

The plant of section 31 with the header at 2 bar, below the source's 2.6: the gas blows through the pump, 4.8 kg/s, 1.8 m³/s through a pump of 0.02 m³/s.

**Expected.** Water comes, the gas is pushed out ahead of it, and the pump moves 52.8 kg/s, as with water from the start.

**What the code does** (*measured*). In the second step the pump's fitting holds water and gas, 18 kg/m³ on the average, and 31.9 kg/s pass: 1.76 m³/s of the two together. The source now gives water, so the pump has an NPSH limit, and `MoverSuction.starved` asks for it at that whole volume flow:
NPSH3 = 2.66 m (0.4 + 0.6 · 88²) = 12,400 m of water, 1,020 bar. The suction has 2.58. The pump goes on its suction limit (`PUMP_SUCTION_LIMIT`), whose row then looks for the flow at which that limit is 2.58 bar, on a fluid whose density changes with it. No pass has a root there, at any step size.
NPSH3 is a law of the liquid that enters the wheel. At the liquid's own 0.032 m³/s it asks for 5.2 m, 0.53 bar with the vapour pressure: the pump is not starved.

**The fix** (`MoverSuction.liquidShare`, the row `PUMP_SUCTION_LIMIT` of `StepEquations`). The suction limit, in the mode test and in its row alike, is read at the liquid's volume flow: the flow times the liquid's share of the volume at the suction. Where the suction holds no gas nothing changes. A pump on a vessel's liquid nozzle draws the liquid alone, so its share is 1 whatever the vessel holds. What gas does to the head has its own law (`GasEntrainment`).
**Proof.** `WaterAtAGasPumpTest`: water, crude, and water with 2, 5 and 37 % of gas, at 2 bar, and water at 2.5: none is held; the pump ends on 52.8 kg/s of water, as with water from the start. The seven test classes that name the suction limit pass on it (46 tests, `PumpCavitationTest` among them).
The picks are in section 35, one run for both changes.

## 35. A line round a machine: built (2026-12-29)

Sections 30 and 33, on the main thread's ruling. Three changes:
- **The layout switches a machine off for one thing: a loop that heats** (`TopologyCompiler.switchedOff`). Its gas can come back to its own suction through lines and valves alone. The way back is followed as the gas would take it: not against a check valve, and
  it ends at a vessel, a boundary, a heat side and another machine. A shut valve can be opened, so it counts as open. The device's message says what happens and names the cure: a cooler in that loop, behind the machine or in the return line.
- **`DeviceModes.emptyLine` ends at a running mover that draws from the line**: what the line's pressure is asked to be is that machine's affair, not the header's behind it.
- **`OneWayClosures.openSealedOutlets` leaves shut a line into a void that stands over its fitting.** Only there: a valve that opens raises its line's pressure, and takes such a line back as before (`UnbalancedValveSetTest`).

**What starts now, and what stays off** (`LineRoundAMachineTest`; kg/s to the header at 112.2 bar, the machines running from the start or switched on later alike):

| Round the second machine | Before | Now |
|---|---|---|
| Check valve | off | 0.916 |
| A third compressor | off | 0.917 |
| Spillback set at 100 bar, a cooler in the return line, or behind the machine ahead of the tee | off | runs; nothing goes forward, and the gas comes to rest at a steady temperature |
| Spillback with no cooler, a shut valve, a plain pipe | off | off, with the message |

The cooled spillback was off too before this change: a heat side was no end of the old search. It runs because of it, not as it did.

**Left.** Two machines in a row inside one uncooled loop are not switched off: the search ends at another machine. And a loop through a drum with no cooler heats without end when nothing goes forward.

**Tests** (one run for this section and section 34, then one of what the correction of `openSealedOutlets` reaches).
- The first, since `d4b88b7ff`: `test` 345 classes and 2,283 tests, `holdGates` 13 and 110, `columnGates` 69 and 455, `equipmentGates` 1 and 41. Two failed: `SimulatorColumnsTest.everyDoorFitsAtEveryWidthInChinese` (the translation commit) and `UnbalancedValveSetTest.anOpenedValveTakesBackItsOwnLineAlone`: the rule for a void stood in the walk that opened valves share.
- The second, with the rule in `openSealedOutlets` alone: `test` 301 classes and 1,990 tests, `holdGates` 11 and 108. The translation test alone fails. No reference moved.

**Open row** (approved 2026-12-29, not built): a reactor's inlet stands at the outlet set plus the bed's drop of the last cycle. R-402's first oil, at 59 °C, would drop 6.4 bar where 1.5 bar stand before the bed, so its line stops, the drop goes, and the oil comes again. The drop belongs in the row of the inlet's own valve, as a small law the port's plan carries;
the flows of the bed's other inlets are held for the slice and move by 1/n of the way each cycle, n the inlets that share the drop.

## 36. The make-up ring of U-500, held as its old gas leaves: built (2026-12-29)

The joined test world was held in U-500 (island 16860) at its start; the step was replayed from the save.

**Expected.** Hydrogen at 43 bar feeds a suction header, compressors in a row, and a discharge at 137 bar that gives the unit 0.67 kg/s and spills the rest back to the header. The discharge fitting holds 3.5 kg of gas, a tenth of it nitrogen from the first fill. Lighter hydrogen comes, so more mass leaves than arrives
until the nitrogen is gone. The supply rests meanwhile, for the header has more than the compressors take.

**What the code did** (*measured*). The fitting passed on all it displaced, 0.95 kg/s. The unit takes 0.67, so 0.28 kg/s went round by the spillback to the header and backward into the supply. A supply takes nothing, so its line was shut. The header then took in more than anything drew: no root, whatever the make-up valve did, and the
solve ended as a cycle at every step size.

**The rule** (`PhaseActiveSet.untaken`, `Emptying.taken`). What a full fitting displaces and no end takes stays in it as its stock. The row and the booking read the same number, so the stock is exact and nothing is minted. Several fittings that feed the end keep their shares of it.
It is asked for at a supply alone, because a supply's pressure is fixed. Before a shut valve, a check valve or a full line the pressure rises, and with it what the fitting's volume holds: its own row already keeps what they do not take.

**Now** (*measured*, the held step of 0.4 s): supply 0, compressors and spillback 1.17 kg/s, the unit 0.668. It solves from three saves of the run, in 4 passes. **Test:** `FittingVolumeTest.whatNoEndTakesStaysInTheFitting` and `theSupplyComesBackOnceTheOldGasIsGone`, on a ring with one compressor and the save's pressures.

## 37. The wash water pump of U-400, held as its line fills: built (2026-12-29)

Held in the same run (island 16867), replayed from the save.

**Expected.** A valve set to 0.489 kg/s lets water at 311 K into an empty line, at whose end a plunger pump of 2.8 kg/s runs. The pump takes the 0.489 and no more: its suction falls until its NPSH limits it, over the water's vapour pressure of 0.066 bar.

**What the code did** (*measured*). The suction limit was read once, on the step's start, when the line held gas: a pump that draws gas has none. The solve then filled the fitting with water, and the pump asked for its full 2.8 kg/s of a line that gives 0.489. The suction fell to 1 Pa, the solver's least pressure, and no pass had a root.

**The rule** (`MoverSuction.filled`, called where the solve adopts a fill, `PassiveStepSolver.adopt`). A mover whose own fitting or whose supplier was filled reads its suction again, on what the fitting now holds. There is no second limit. The vapour lock stands as the solve began: it decides the start modes.

**Now** (*measured*): 0.489 kg/s with the suction at 0.69 bar, the pump on its suction limit, from three saves of the run. **Test:** `PlungerPumpMoverTest.aPumpOnALineThatFillsInTheStepStandsOnItsSuctionLimit`, the save's pressures and set.

## 38. Coking seed 441, held at rest: built (2026-12-30)

**Expected.** A tank of oil under gas, fittings of hot oil and of cold methane, three supplies that can give nothing at this pressure. Nothing flows, so each fitting shows what it holds.

**What the code did** (*measured* on the island rebuilt from the campaign's report). The solve ends on flows of 1e-26 to 1e-42 kg/s, whose signs mean nothing. A fitting that ends over its volume is stated full, and by what arrives: the sign chose the methane beside it. The fitting then showed methane at 343 K over 749 K oil, or a mixture
whose liquid has no root at its temperature, which was refused at every step size. The rule for a fitting that already stood asked for a flow a gauge resolves; the rule for one newly stated asked for any flow but 0.

**The rule** (`PhaseActiveSet.full`, `NO_FLOW`). At 1e-10 kg/s nothing arrives: it is what a pass already lets go the wrong way through a one-way end. One condition; the booking is as it was.

*Tried and dropped:* the gauge's own flow as the floor for both. It is no nothing: a gas trickle under it, 1 to 10 g/s here, empties fittings of their water in minutes, and 7 of the 26 cases of `FittingVolumeTest` fail. `overtaken` and `turned` stay for the same reason: they are for such trickles.

| 240 rebuilt cases (40 tank pressures, 3 step lengths, 2 starts) | Before | Now |
|---|---|---|
| Refused | 24 | 0 |
| Fitting shows 343 to 350 K | 51 | 0 |

**Test:** `RestingFittingTest`, the island with its tank at five pressures. The seed itself, run on it, was held again 60 ticks later: sections 42 and 43.

## 39. The valve before U-500's exchanger, held as the first oil comes: built (2026-12-30)

The joined world on `f7e89d4bd` was held at tick 2200 (island 16864, save `joined-2301`): "Phase/device active-set cycle" at every step size. The cures of sections 36 and 37 have no part in it: the interval takes the same passes, to the count, on the code before each.
The make-up machines at rest, 4.75 bar at their suction with 50.2 ahead of the shut inlet, have none either: that inlet's plan gives 0 kg/s in this interval, so they drew their header down and shut. Why the plan gives 0 was *not traced*.

**Expected.** R-501's oil, 32 kg/s, falls 5 m past the exchanger that heats the other reactor's feed. Beside that line a valve set to 8.80 kg/s leads through the exchanger. The oil at the valve weighs 132 kg/m³, the gas in the exchanger 18 and 10, and the gas stands 0.010 to 0.019 bar over the oil's pressure.
2 m of the oil weigh 0.026 bar: it falls through the valve, fills the exchanger, and the valve goes on its set.

**What the code did** (*measured*). The valve's line could stand full of either fluid, and `columnFromFirst` then takes the start's sign for the history of the pipe. The shut valve read the oil's column, +1,500 Pa, and opened. The open one read the gas's, -740 Pa, and 2 kg/s came back through it; a valve shuts on that. So it went CLOSED, VALVE_OPEN, CLOSED.

**The rule** (`PassiveStepSolver.donates`). A valve that controls anything shuts on a flow from its far end, so nothing from there ever fills its line: it stands in what comes to the valve. That is the rule voids, supplies and check valves already have there, and the row, the start's estimate and the valve's own test all read it. A bare valve and a pipe pass both ways and keep the old reading.
No rule was added that ends such a cycle by force: a valve shut for the step would have left the exchanger full of gas for good.

**Now** (*measured*): the held 20 s pass in 3 steps of 3, with the drives at their live power and at none; the valve regulates 8.80 kg/s. The holds of sections 36 and 37 pass as before. **Test:** `FlowValveLineTest.aValveOverGasReadsTheLiquidThatComesToIt`, in water and nitrogen, on both sides of the balance.

## 40. The hydrogen header, held as its outlet asks for less: built (2026-12-30)

The joined world was held at tick 3600 (island 16885, save `joined-3701-2`), for good: "Phase/device active-set cycle", or 986 steps for 3.8 s. The save alone does not hold: the outlet's plan is not in it, and the replay shuts the outlet. With a plan of 0.3 or 0.6 kg/s put in by hand it is held with the same reasons (*measured*); at 0.9 and over, and at 0, it passed.

**Expected.** Three purges give 0.20 kg/s of light hydrogen into a header at 25 bar full of a gas three times as heavy; the raw hydrogen makes up what the outlet takes. The light gas pushes the old gas out: 0.73 kg/s for 4 s at 25 bar. An outlet that takes 0.60 leaves 0.13 kg/s too much.
The raw hydrogen shuts, for its supply takes nothing back, and the header's pressure rises by some 3 % until its volume holds the rest.

**What the code did** (*measured*). With the raw hydrogen shut, valves hold every flow of the header: 0.20 kg/s in, 0.60 out. `levelHasNoRoot` read that as a pressure that falls without end and opened the outlet. The open outlet passed 1.30 kg/s, over its set, and regulated again; the rule opened it again.

**The rule** (`DeviceModes.levelHasNoRoot`). It holds only where the flows are all known. What a full fitting passes on is not: it is what its volume does not hold at the pressure it stands at, and that states the pressure. Such a set is solved. A set without a full fitting is read as before.

**Now** (*measured*): the held interval passes at 11 plans from 0.1 to 1.0 kg/s, each over 20, 1 and 0.2 s, 33 of 33, without a refused step. **Test:** `FittingVolumeTest.aHeaderOfSetFlowsStandsAtThePressureItsGasIsHeldAt`.
Left as it is: where the pressure rises to the purge's own, the pass can fail first, and the rule after a failed pass (`openForLevel`) still leaves the fitting out of its balance. In 12 of 336 cases of the small header that costs one to four refused steps; none is held.

## 41. U-500's wash water, held as the water comes: built (2026-12-30)

The joined world on `20228f379` was held at tick 2932 (island 16898, saves `joined-3006`, `-3106`, `-3207`, `-3307`): "Phase/device active-set cycle" in most steps. The unit boundary's law has no part in the cycle: its plan is one number for the whole interval, 2.36 kg/s at the sour water's outlet.

**Expected.** The separator's water leaves through a valve that holds 0.0102 m³/s and, at once behind it, the unit boundary, which takes 2.36 kg/s. While gas stood before the valve it brought 0.23 kg/s. As the water comes the same volume is 7.6 to 9.8 kg/s: too much for the boundary.
The pressure between the two rises until the valve stands wide open, and the line passes 2.36 kg/s at 128 bar.

**What the code did** (*measured*). Both valves regulated, so that pass has no root and fails. `openForLevel` then weighed the volume in the fluid of the step's start, gas: 0.23 in, 2.36 out, a pressure that falls. It opened the outlet, which passed 9.8 kg/s, over its set, and regulated again.

**The rule** (`DeviceModes.openForLevel`). A volume flow is weighed in the fluid the pass started with, which is the last converged point's, as the pass's own equation reads it. The density at the start of the step is no longer read there.

**Now** (*measured*, offline at the drives' live power): `joined-3006` takes 3 steps for 64 attempts before, and no cycle for 34; the three later saves pass without a refused step. `joined-3508` (tick 2944) was held offline as well, after 37 attempts, and passes in 2 steps.
U-700's sour water line (`joined-3303`, island 16905) passes offline with and without the change, so this says nothing of its hold. **Test:** `FlowValveLineTest.aVolumeOfTheWaterThatComesFillsTheLineBehindIt`.

## 42. Coking seed 441, a liquid that is none: built (2026-12-30)

On the rule of section 38 the seed was held 60 ticks later (committed tick 1632, island 31): "Liquid root absent" at 741.08 K and 38.98 bar, 21 refusals.

**Expected.** Methane comes to a fitting of oil at 741 K. The two are near their critical point: the oil holds a quarter of methane, and a mixture of mostly methane is one gas.

**What the code did** (*measured* on the fittings of the report). `ConservativeTransport.repartition` states what a step booked in the phases the fitting had, each component shared out as it was. The gas that passes over the oil, shared as the oil's methane was, gives a liquid of mostly methane, and there is none at 741 K.
Each fitting's phases with each other fitting's amounts: 21 of 125 pairs refused, all with little of the fitting's own contents in what is booked. That it was such a pair that held the seed is *read* from its words and temperature; the island rebuilt from the report at rest does not come to one.

**The rule** (approved 2026-12-30). A node's phases are what a flash of its contents gives. Where a phase the node had has no root for its share, the booked amounts are flashed at the node's temperature and pressure. No amount changes.

**Now** (*measured*): 125 of 125 pairs are stated. The seed, run once, has none of these refusals and goes on to the next hold (section 43). **Test:** `RestingFittingTest.aFittingIsStatedInThePhasesItsContentsHave`.

## 43. Coking seed 441, a ring of fittings at rest: built (2026-12-30)

With section 42 in, the seed was held at committed tick 1664 (island 31): "Junction mass continuity does not close", 20 refusals.

**Expected.** Four fittings joined in a ring, nothing flowing. Each keeps what it holds and shows what it showed.

**What the code did.** The solve ends on flows of 1e-20 to 1e-34 kg/s, whose balance at a fitting is off by any share of them. `pinnedFlows` corrects that fitting by fitting in flow order, and a ring has no first one: there the difference goes into the fitting's stock. A fitting whose liquid stands has no stock in its row.
Its fractions then sum to what came over what went on, and must sum to 1 within 1e-8. No step size changes that. *Measured* on the booking of the report's own ring: 24 of 72 cases refused with the seed's words, at every flow from 1e-32 to 1e-3 kg/s. That the seed's steps did this is *read*, not traced.

**The rule** (`ConservativeTransport`). Two statements that held elsewhere hold here too:
- A line of a standing fitting that carries at most `NO_FLOW`, 1e-10 kg/s, books nothing, at both its ends.
- What comes in over what goes on joins the stock that stands; what goes on over what comes in is that stock's. Before, what came to a standing fitting that passes nothing on was booked out of its donor and into nothing.

Flows whose balance closes within 1e-8, all that were accepted before, are booked as they were, but for those under 1e-10 kg/s.

**Now** (*measured*): 72 of 72 cases are booked, each component of the ring unchanged to 2e-15 mol. **Test:** `RestingFittingTest.aRingOfFittingsIsBookedWhateverItsFlowsLeaveOver`. The seed was run on this rule once, by the main thread at `bea70900f`: `end=25485 holds=0`.

## 44. A valve that stands open and passes more than its set: built (2026-12-30)

**Expected.** A flow valve passes at most its set. On a main where every valve has a set, the supplies over the main's pressure give their sets. The main stands at its user, whose valve is
open, where they bring less than it asks for; else at the weakest supply still needed, whose valve is open and passes the rest.

**What the code did** (*measured by the plant thread* on the seventh joined run). The purges of U-300, U-400 and U-500 and the raw hydrogen meet before X-801. At ticks 3,900 and 4,700 the main stood at
79 and 143 bar with three supplies shut, and the one purge left gave all X-801 asked: 1.265 and 1.142 times what its check valve held, 19 OVERDRAWN lines.

**Cause** (*read, then measured on a main alone*). One valve of such a main must stand open, and `ControlConstraints.standing` names it from the graph, as if every other valve passed its set. `DeviceModes.nextMode`
then never asked that valve about its own set. Four supplies at 150, 80, 40 and 25 bar into a user at 22 bar, 400 cases of random sets: 110 had a valve over its set, one with 4.17 kg/s on a set of 1.99.

**The rule** (`DeviceModes.overItsSet`). A valve that stands and passes more than its set regulates, unless the others' flows fix it at its set or under it: a shut line carries nothing, a regulating valve its
set, and an open valve says nothing. Two valves of one set in series are the case that is fixed: one stands on, whatever the last digit of its flow.
- *Who stands then* is not chosen again from the graph. All sets are now stated and do not balance, and the rule for that opens a valve by pressure: the user where too little comes, the weakest supply where too much does (`levelHasNoRoot`, section 40).
- *Where the pass's choice lives*: in the pass's modes. `SolveConstants.standing` stays the graph's, a first guess.
- *From step to step* (`setsHold`): a named valve that regulated goes on, where each valve left open still gets no more than its set. Else it is laid open, as before.
- *A first fill's balance* (`heldToTheirSets`) opens no valve by itself, so there the valve over its set changes places with one left short. Without that, 15 fills of 60 cases took turns to the limit of their rounds.
- `suppliesOfOpening`, `opensValves`, `initialModes` and `shut` ask before a solve has any shut valve of its own, and keep the graph's choice.
- The device's status no longer says "standing open" of a valve that regulates.

**Now** (*measured*, the same 400 cases): none over its set, none held, the same modes in every later step.

| Passes | Before | Now |
|---|---|---|
| First step, mean | 4.16 | 3.92 |
| First step, most | 19 | 11 |
| Later steps | 1 | 1 |

**Tests:** `StandingValveTest`, four.

**Left.** A fitting that fills passes on what it displaces, so for that step a valve behind it in a series may be over its set: the balance still counts the fitting as passing on what it gets (*read*, not seen).

## 45. A first fill of nothing, held for 1.2 % too much of a tag: built (2026-12-30)

**Expected.** A fitting that fills for the first time takes the stream that arrives, with its tags. A fill of 1.5e-19 mol takes 6.6e-26 kg of the acid, which is nothing to anyone.

**What the code did** (*measured by the plant thread* on the eighth joined run). At U-600's rich solvent line, fitting 12310, island 16968 was held from tick 4,500 to after 4,701:
"the first fill of 12310 takes 6.636E-26 kg of acid with 1.470E-19 mol of carrier 9, of which the richest that arrived held 4.460E-7 kg/mol". That is 1.0124 times the bound.

**Cause.** `TagTransport` kept a fill as 1 + fill/arrived and took the 1 off again for what the fill added. Beside a 1, a share of 1e-14 has two digits left. *Computed*: the message's 1.0124 is what that rounding gives where
1.8E-5 to 1.1E-4 mol arrived, a share of 1E-15 to 8E-15. What did arrive was not read from the save.

**The rule.**
- The share is kept by itself (`Rows.filled`, 0 where nothing fills), so what a fill adds is the arrived tag times that share. It is at the richest stream's ratio or under it at any size.
- The guard stays, and reads an excess only over `NOTHING`, 1e-12 of the tag that arrived: the zero the transport already has for an amount its solve leaves below 0 (`overRichest`). 1.2 % over on a mole still throws.

**Tests:** `TagTransportTest.aFillOfNextToNothingTakesNoMoreThanItsStreamHolds` (shares from 0.5 to 1e-16) and `aFillRicherThanItsStreamsIsADefectWhereItIsAnything`. The saved network was not solved here.
