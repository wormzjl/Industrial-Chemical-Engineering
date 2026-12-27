# Network faults found by the shared hydrogen unit

Faults of the fluid network, found 2026-12-27 while the reaction test world's plants ran on U-800. Both rules name no unit and no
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
