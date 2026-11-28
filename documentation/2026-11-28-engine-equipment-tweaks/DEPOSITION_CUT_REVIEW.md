# Fines and dilute solids leave the pipe deposition test

The owner, 2026-11-28: "Remove particles below a reasonable size & fraction from pipe deposition calculations, research first".

## Expected

- A line deposits when its liquid moves too slowly to keep a solid suspended, and the bed it lays blocks the line only after the line has received a bed's worth of solids.
- Fines move with the liquid: below about 40 µm a solid is part of the carrier, a homogeneous suspension at any turbulent flow (Sellgren and Wilson 2007, the four-component model; the SRC two-layer model of Gillies and Shook draws the line at 74 µm).
- Dilution does not change whether a particle settles: the deposition velocity has a limit above zero as the solid fraction goes to zero (Rice et al. 2015). It changes how long a bed takes to build up. The deposition correlations and their experiments start near 0.5 % solids by volume (Oroskar and Turian 1980; Rice et al. 2015, 0.5 to 3 %).
- Time to fill a line with bed, all arriving particles settling, bed packed at 0.6: `t = L 0.6 / (phi u)`. For a 10 m line:

| Solid share phi | at 0.001 m/s | at 0.01 m/s | at 0.1 m/s | at 1 m/s |
|---|---|---|---|---|
| 1e-8 | 1.7e8 h | 1.7e7 h | 1.7e6 h | 1.7e5 h |
| 1e-5 | 1.7e5 h | 1.7e4 h | 1.7e3 h | 167 h |
| 1e-4 | 1.7e4 h | 1.7e3 h | 167 h | 17 h |
| 1e-3 | 1.7e3 h | 167 h | 17 h | 1.7 h |
| 1e-2 | 167 h | 17 h | 1.7 h | 0.17 h |

## What the code did

- `SolidMobility.check` closed a line both ways for the interval (DEPOSITION, `SolidEventIntegrator`) when its liquid moved at or below the largest deposition velocity of the donor's solids, 10 times the Ferguson-Church settling speed (`SlurryTransport.depositionVelocity`).
- Every solid above the trace share, 1e-8 of the donor's whole volume vapour included (`solidTraceVolumeFraction`), counted, at any size.
- So a fine or a trace closed a line at once. The game's law, for the game's own solids:

| Solid | Deposition velocity |
|---|---|
| 40 µm, 2650 kg/m3, in water | 14 mm/s |
| NH4Cl 50 µm in water / in naphtha (700 kg/m3, 0.4 mPa.s) | 7 / 27 mm/s |
| coke fines 50 µm in crude (850 kg/m3, 5 mPa.s) / in residue (950, 20 mPa.s) | 0.95 / 0.17 mm/s |
| demo particle 100 µm in water | 73 mm/s |
| ice 250 µm in water | 25 mm/s |
| CO2(s) 250 µm / 1 mm in LNG (420 kg/m3, 0.12 mPa.s) | 1.0 / 2.8 m/s |

## The owner's choice

Two cuts were put to the owner with these numbers: a size of 74 µm (SRC) or 40 µm (Wilson and Sellgren), and a share of 1e-4 or 1e-3. The owner chose **40 µm** and **1e-4**.

## The change

- `SlurryTransport.FINES_DIAMETER` = 40 µm, `DILUTE_FRACTION` = 1e-4, and `deposits(diameter, solidVolume, carriedVolume)`: a solid can lay a bed where it is at least 40 µm and at least 1e-4 of the line's carried volume, its liquid and solids. Both bounds deposit.
- `SolidMobility.donor`: the suspension velocity is the largest of the solids that can lay a bed, 0 where none can; the carrier's density and viscosity are computed only then. A solid's size is its stock's size (one size per solid, D23), its share that solid's volume over the donor's condensed volume and all its solids.
- `SolidMobility.check`: DEPOSITION only where a solid asks for a suspension velocity above 0. A solid that settles at no speed (equal densities) no longer closes a still line either; a still line carries no solids anyway.
- Unchanged: the bore test (a solid as wide as the bore) and the slush test (solids half the condensed volume) read every solid above the trace share, as before; `solidTraceVolumeFraction` keeps its meaning. Mass, energy and every population stay conserved: a solid left out of the test still moves with its liquid.
- The flowsheet's line sizer reads the same donor (`LineSizing`), so its `LINE_SOLIDS` limit follows.

## What moved

- `SolidChainTransportTest`: the ten-vessel chain closed two pipes, now one. What crossed the first pipe before it closed is dilute in the second vessel, under 1e-4, and lays no bed. The interval takes 2 accepted and 1 rejected steps (measured); the test's comment gave 29 and 6 for two closures (read, not measured in this batch).
- `SolidTransportAcceptanceTest`: its stock grades ran from 1 µm up, all fines now; they run from 41 µm up. The deposition boundary, the parallel branches' closures and the restart test read the same as before on the larger grades.
- `SlurryTransportTest.finesAndDiluteSolidsLayNoBed`: the new law, its bounds, and the 0.95 mm/s of coke fines in crude.
- `SolidTransportAcceptanceTest.finesAndADiluteSolidRideTheLiquidAtAnyFlow`: 39 µm grains at 4 % and 100 µm grains at 4e-5 read MOBILE on a still line, with no suspension velocity; 100 µm at 4e-4 read DEPOSITION; 39 µm grains at 55 % are still a slush.
- The flowsheet sizer's `LINE_SOLIDS` row reads a limit of 0 m/s for a line of fines or dilute solids, which any flowing line meets.

## Tests

- From `affected.mjs select --since ee6ff8261` (603 `test`, 9 `holdGates` classes and the solver regression), the changed classes' tests and their direct users ran: 25 `test` classes and the hold gates `HoldClassWorldsTest` and `CrudeUnitSampleTest`, 395 tests. Four failed, the tests above whose solids are now fines or dilute; after their update `SolidTransportAcceptanceTest` (10 tests) and `SolidChainTransportTest` (1) pass.
- A review pass then ran the classes the code guide names for crystals and closures, which the first pick missed: `CrystalDepositionIslandTest`, `CrystalFlushBudgetTest`, `WaterIntoCryogenicMethaneTest`, `CrystalIslandRuntimeTest`, `LiquidCo2LetDownTest` and `PumpCavitationTest` (21 tests), `SolidTransportAcceptanceTest` with its new `finesAndADiluteSolidRideTheLiquidAtAnyFlow` (11), and the five deposition methods of `HoldClassWorldsTest` the lane leaves out (still pipe, suspension velocity, two closure carries, a crystal melting in a junction). All pass; nothing else moved.
- `fluidSolverRegression` replays `chain-100.json`, which holds no solids: the cut cannot move it.
- The rest of the selection and the GameTests are left to the final lane.

## Not covered

- The game's 50 µm coke fines and NH4Cl stay above the size cut; only the share cut leaves them out, where they are under 1e-4.
- A grade a player sets under 40 µm never deposits.
- The two cuts are constants of the law, not server settings.
- A slow line still deposits a coarse, concentrated solid at once, not after it has filled (the bed's time to fill is not modelled).
- Fouling by dilute solids in exchangers is the fouling law's (`FoulingLaw`), not this test's.

## Sources

- A. Sellgren, K. C. Wilson, "Validation of a four-component pipeline friction-loss model", Hydrotransport 17 (2007): fines under about 40 µm are the carrier's homogeneous part. Read through its abstract and the TU Delft course notes (Miedema, oe4625 chapter 4), not the paper itself.
- R. G. Gillies, C. A. Shook, the SRC two-layer model: fines under 74 µm join the carrier. From secondary sources only; not read.
- A. R. Oroskar, R. M. Turian, "The critical velocity in pipeline flow of slurries", AIChE J. 26 (1980) 550-558.
- H. P. Rice et al., "Constraints on the functional form of the critical deposition velocity in solid-liquid pipe flow at low solid volume fractions", Chem. Eng. Sci. 126 (2015) 759-770 (open copy: White Rose eprint 83455).
- PNNL-17639 (2009), deposition velocities of Newtonian and non-Newtonian slurries: the correlations were built for particles above about 100 to 200 µm.
