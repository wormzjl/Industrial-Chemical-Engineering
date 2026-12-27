# Network faults found by the shared hydrogen unit

Two faults of the fluid network, found 2026-12-27 while the reaction test world's plants ran on U-800. Both rules name no unit and no
device. Header rule: ed1859978. Oil film rule: b1b2e032b.

## 1. A header whose spillback stays shut

**Expected.** U-800's product comes on: the valve before the first compressor may pass 1.415 kg/s, the header's user takes a set
1.344 kg/s, and the import (156 bar, behind a check valve) has nothing left to give and shuts. 0.070 kg/s too much enters the header, so it
rises from 156 bar until the spillback opens at 160. The spillback returns gas to the first compressor's suction, which rises to the unit's 22
bar, where its valve stands wide open and passes only what the user takes. Steady state: 1.344 kg/s in and out, 1.610 through the
compressors, 0.266 round the spillback.

**What the code did** (*measured*: save `U-800-2901`, island 647). It held the network from tick 2,800: with every way into the header a set flow
and the spillback shut, the pass has no root. `DeviceModes.openForLevel` saw 0.070 kg/s too much but could open only an inlet valve, and the
header's one inlet is a compressor. It did not know a shut pressure valve.

**The rule** (`openForLevel`).
1. A pressure that rises opens the shut pressure valve with the lowest set that draws from the pocket, where that set is under the pressure
   of the inlet that would open. It regulates. (A start at its set for the pocket's nodes proved unnecessary: the pass finds it.)
2. The same balance is asked of each group of junctions joined through movers and pressure valves (`groups`). A spillback that returns to the
   group's own suction leaves its balance as it was, so the group's inlet valve opens too.

**The mirror.** A pocket whose pressure falls while a shut pressure valve feeds it does not exist (*read*): every pressure valve
(`PressureValve`, a `ControlValve` on `PRESSURE`) holds the pressure **upstream** of it and opens on that pressure alone. A reducing valve
from a higher header is a flow valve whose set a control loop moves; it is one of the pocket's set flows. Where a pocket falls, an outlet
valve opens, as before. Nothing built, nothing open.

**Proof.** `UnbalancedValveSetTest`, no test-world class:
- a header with a shut back-pressure valve at 155 bar and 0.2 kg/s too much: it opens, holds 155 bar and takes the 0.2;
- a header behind a compressor with the spillback into its own suction: the steady state above;
- the four older cases stand.

The replay of island 647 commits.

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
| U-800, the held cycle | 174 to 7 | 20 (0) to 3 (3) | 2,764 to 81 | 1 to 0 |
| U-400, the held cycle | 234 to 52 | 49 to 18 (16) | | 1 to 0 |
| U-300 from tick 11,001, 1,000 ticks | 1,221 to 885 | 259 (154) to 198 (152) | 104,921 to 64,347 | 3 to 0 |
| U-300 from tick 19,201, 600 ticks | 495 to 499 | 117 (105) to 118 (107) | 51,766 to 42,032 | 0 to 0 |

