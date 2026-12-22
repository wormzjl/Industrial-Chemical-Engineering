# Slow tests: review

Code commit `7df9f690b`. Every change keeps the arithmetic and its order, or asks fewer questions of a rule whose answer is already settled; no reference moved.

## Where the time went, and what changed

| Test | Mostly spent in | Change |
|---|---|---|
| Desalter salt entry (3 cases), column acid tags | The pump suction limit: each search of p_v and of the clean zone's edge E took 26 PH equilibria, two per pump and step, though the pump stood far from its limit | `ReleasePressure.Search` closes on the same bisection cell in about 9 trials. `MoverSuction.starved` compares first: one or two trials settle that a pump is clear. p_v and E are searched only when a row or a reading needs the number |
| The same, and every network test | Readings of steps nobody reads: flow meters, valve cavitation and wear, turbine moisture, NPSH ratio | `StepObservations.Readings`: finished when first read, which is the interval's last step |
| Cold crude feed at a share of the pumparounds, half duties | The V3 column's band elimination (half), the finite-difference Jacobian (a third) | A row per array with a column in one slot, so the update runs as vector arithmetic (3.5 times faster); the growth maximum reads a row only where its bound passes; a probe takes the properties, equilibrium terms and energies of the phases it leaves alone from the base point; a step after a refused certificate takes its Jacobian and direct solve (48 of 770 steps); a free unknown is looked for first in the rank check |
| Equipment sweeps (sockets, leads, shaft ends, nozzles, sign plates) | Every face against every face or every box | `BoxIndex`, one index for the case fit, the nearest face, the plates and the joints; a facet inside one cell is not clipped |

A pump clear of its limit relies on one physical fact the bisection already used: a liquid that holds no vapour at one pressure holds none at a higher one, at the same enthalpy.

## Why the results are the same

- `ReleasePressureSearchTest`: the search ends at the bisection's pressure to the bit on made curves and on pumped crudes, at less than half its trials.
- `NearestFaceTest`: the indexed ray finds the point a scan of every face finds, 40,000 rays on five machines. `EquipmentLayoutGoldenTest`: every recorded layout unchanged.
- `V3FiniteDifferenceJacobianTest.aProbeReadsTheSameResidualFromTheBasePointsProperties`: every residual bit equal with and without the base point, dry and steamed. `V3PivotGrowthTest`, `V3BandedPivotedSolverTest`: solution, pivots and growth equal to a full-width reference. The first form of the growth bound started from 0 and lost the entries past the extent; the growth test caught it, and it starts from the scaled band's maximum.
- The cold feed takes the same 770 Newton steps and 236 damped fallbacks as before.

## Times

One case at a time by JUnit's clock, in seconds. "Lane" is the 0.44.1 final lane (8 test JVMs); "now" is @NOWHEAD@.

| Test case | Lane, 0.44.1 | Now |
|---|---|---|
@TIMES@

## Not changed

- The cold feed stays the longest case. It is one column solve that fails at the set pumparounds and is solved again at half of them, as the check asks; another feed temperature is no shorter (470, 490, 525 K tried).
- `left-out.txt` is as it was.
