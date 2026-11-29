# Solids too dilute for how fast they settle leave the pipe deposition test

The owner, 2026-11-28: "Remove particles below a reasonable size & fraction from pipe deposition calculations, research first". After the first form (two cuts), the owner asked "there are 2 rules, how do they interact?" and then said "a lower particle size can have higher loading".

## Expected

- A line deposits when its liquid moves too slowly to keep a solid suspended. The bed it lays blocks the line only after the line has received a bed's worth of solids.
- Dilution does not change whether a particle settles: the deposition velocity has a limit above zero as the solid fraction goes to zero (Rice et al. 2015). It changes how long a bed takes to build up. The deposition correlations and their experiments start near 0.5 % solids by volume (Oroskar and Turian 1980; Rice et al. 2015, 0.5 to 3 %).
- Time to fill a line with bed, all arriving particles settling, bed packed at 0.6: `t = L 0.6 / (phi u)`. For a 10 m line:

| Solid share phi | at 0.001 m/s | at 0.01 m/s | at 0.1 m/s | at 1 m/s |
|---|---|---|---|---|
| 1e-8 | 1.7e8 h | 1.7e7 h | 1.7e6 h | 1.7e5 h |
| 1e-5 | 1.7e5 h | 1.7e4 h | 1.7e3 h | 167 h |
| 1e-4 | 1.7e4 h | 1.7e3 h | 167 h | 17 h |
| 1e-3 | 1.7e3 h | 167 h | 17 h | 1.7 h |
| 1e-2 | 167 h | 17 h | 1.7 h | 0.17 h |

- A line deposits only at or below the deposition velocity V_D of its solid, so it fills fastest at u = V_D, in `0.6 L / (phi V_D)`. A solid that settles slower (small, light, or in a viscous liquid) has a lower V_D and fills a line more slowly at the same share. So it can ride at a higher share for the same fill time. In the game's law V_D grows with the square of the size for small grains, so the share a solid can ride at grows as 1/d².
- Fines in a turbulent slurry pipeline are part of the carrier at any concentration (under about 40 µm, Sellgren and Wilson 2007). The game's fines deposit only at very low speeds, where that turbulence is absent: 40 µm sand in water below 14 mm/s, which is laminar in a 0.1 m line (Re 1400).

## What the code did

- `SolidMobility.check` closed a line both ways for the interval (DEPOSITION, `SolidEventIntegrator`) when its liquid moved at or below the largest deposition velocity of the donor's solids. That velocity is 10 times the Ferguson-Church settling speed (`SlurryTransport.depositionVelocity`).
- Every solid above the trace share counted, at any size. The trace share is 1e-8 of the donor's whole volume, vapour included (`solidTraceVolumeFraction`).
- So a fine or a trace closed a line at once. The game's law gives these velocities for the game's own solids:

| Solid | Deposition velocity |
|---|---|
| 40 µm, 2650 kg/m3, in water | 14 mm/s |
| NH4Cl 50 µm in water / in naphtha (700 kg/m3, 0.4 mPa.s) | 7 / 27 mm/s |
| coke fines 50 µm in crude (850 kg/m3, 5 mPa.s) / in residue (950, 20 mPa.s) | 0.95 / 0.17 mm/s |
| demo particle 100 µm in water | 73 mm/s |
| ice 250 µm in water | 25 mm/s |
| CO2(s) 250 µm / 1 mm in LNG (420 kg/m3, 0.12 mPa.s) | 1.0 / 2.8 m/s |

## The owner's choices

1. Two cuts were put to the owner: a size of 74 µm (SRC) or 40 µm (Wilson and Sellgren), and a share of 1e-4 or 1e-3. The owner chose **40 µm** and **1e-4**. They were built as two independent cuts (`d0e1913aa`): a solid deposited only at 40 µm or more and at a share of 1e-4 or more.
2. "a lower particle size can have higher loading": three questions with the numbers below. The owner chose:
   - **the flux form**: share × V_D ≥ 1e-4 m/s, not a curve in size alone;
   - **no 40 µm cut**, so one law;
   - **no 1e-4 floor** at the coarse end.

The flux keeps the 17 h of the first choice: 1e-4 m/s fills a 10 m line in 17 h, as a share of 1e-4 did at 1 m/s. It is derived from the fill-time bound above, not a published figure.

| Solid | V_D | Least share that lays a bed: first form | Flux form |
|---|---|---|---|
| sand 10 / 20 / 40 µm, water | 0.9 / 3.6 / 14 mm/s | never / never / 1e-4 | 0.11 / 0.028 / 0.0072 |
| NH4Cl 50 µm, water / naphtha | 7 / 27 mm/s | 1e-4 | 0.014 / 0.0038 |
| coke 50 µm, crude / residue | 0.95 / 0.17 mm/s | 1e-4 | 0.105 / never (the slush at 0.5 comes first) |
| demo 100 µm, water | 73 mm/s | 1e-4 | 0.0014 |
| ice 250 µm, water | 25 mm/s | 1e-4 | 0.004 |
| CO2(s) 250 µm / 1 mm, LNG | 1.0 / 2.8 m/s | 1e-4 | 1e-4 / 3.6e-5 |

## The change

- `SlurryTransport.BED_FLUX` = 1e-4 m/s, and `deposits(solidVolume, carriedVolume, depositionVelocity)`. A solid can lay a bed where its share of the line's carried volume (liquid and solids) times its deposition velocity reaches the bed flux. The bound deposits. A solid that settles at no speed (equal densities) lays none.
- `SlurryTransport.depositionVelocityLimit`: the deposition velocity at no viscosity, `10 sqrt(|rho_p/rho_c - 1| g d / 0.3)`, the Newton limit of Ferguson-Church. It bounds the velocity from above at every viscosity.
- `SolidMobility.donor`: the suspension velocity is the largest of the solids that can lay a bed, 0 where none can.
  - A solid that misses even with the limit asks for no viscosity. Such a donor costs its liquid's density and nothing more.
  - Otherwise the carrier viscosity is computed once per donor.
  - A solid's size is its stock's size (one size per solid, D23). Its share is that solid's volume over the donor's condensed volume and all its solids.
  - Each solid is judged on its own share; the shares of several solids are not summed.
- `SolidMobility.check` is unchanged from the first form: DEPOSITION only where a solid asks for a suspension velocity above 0.
- Unchanged:
  - The bore test (a solid as wide as the bore) and the slush test (solids half the condensed volume) read every solid above the trace share, as before.
  - `solidTraceVolumeFraction` keeps its meaning.
  - Mass, energy and every population stay conserved: a solid left out of the test still moves with its liquid.
- The 40 µm `FINES_DIAMETER` and the 1e-4 `DILUTE_FRACTION` of the first form are gone.
- The flowsheet's line sizer reads the same donor (`LineSizing`), so its `LINE_SOLIDS` limit follows.

## What moved

Against `main`, before either form:

- `SolidChainTransportTest`: the ten-vessel chain closed two pipes, now one. What crossed the first pipe before it closed is too dilute in the second vessel for its 0.17 m/s, and asks for no suspension velocity. The interval takes 2 accepted and 1 rejected steps (measured with the first form); the test's comment gave 29 and 6 for two closures (read, not measured in this batch).
- `SolidTransportAcceptanceTest`: its stock grades ran from 1 µm up; they run from 41 µm up. 100 kg in a cubic metre of water then lays a bed at 13 times the bed flux or more. Eight grades from 1 µm (a 4.5 µm stock) would ride at a sixth of it. The deposition boundary, the parallel branches' closures and the restart test read the same as before on the larger grades.

New tests:

- `SlurryTransportTest.aSolidLaysABedWhereItsShareTimesItsDepositionVelocityReachesTheBedFlux`: the law at its bounds, and the least shares of 40 µm and 10 µm sand and of 50 µm coke in crude.
- `SlurryTransportTest.theDepositionVelocitysLimitBoundsItFromAbove`: the limit is above the velocity from 5 µm to 5 mm and from 0.1 to 100 mPa.s, and reaches it at no viscosity.
- `SolidTransportAcceptanceTest.aSolidTooDiluteForItsSettlingRidesTheLiquidAtAnyFlow`: on a still line, in water at 350 K:
  - 5 µm grains at 4 % ride, with no suspension velocity;
  - 20 µm grains at 4 % lay a bed;
  - 100 µm grains at 4e-5 ride and at 4e-3 lay a bed;
  - 5 µm grains at 55 % are still a slush.

Unchanged by the law:

- The flowsheet sizer's `LINE_SOLIDS` row reads a limit of 0 m/s for a line whose solids lay no bed, and any flowing line meets it.
- The tests' other deposition cases were read for their loadings before the change:
  - 100 kg of 100 µm grains in a cubic metre: 66 times the flux;
  - the oil drum's 10 kg of 50 µm coke or NH4Cl in the light cut at 450 K: about 3.4 and 4 times, the light cut's properties estimated;
  - CO2 crystals in LNG at V_D 0.8 to 1.3 m/s: a least share of 0.8e-4 to 1.25e-4, against 1e-4 before.

## Tests

- From `affected.mjs select --since ee6ff8261` (603 `test`, 9 `holdGates` classes and the solver regression), the first form ran the changed classes' tests and their direct users: 25 `test` classes and the hold gates `HoldClassWorldsTest` and `CrudeUnitSampleTest`, 395 tests. Four failed: the tests above whose solids no longer deposited. After their update they passed.
- A review pass of the first form then ran the classes the code guide names for crystals and closures, which the first pick missed:
  - `CrystalDepositionIslandTest`, `CrystalFlushBudgetTest`, `WaterIntoCryogenicMethaneTest`, `CrystalIslandRuntimeTest`, `LiquidCo2LetDownTest` and `PumpCavitationTest` (21 tests);
  - `SolidTransportAcceptanceTest` (11);
  - `HoldClassWorldsTest`'s five deposition methods.

  All passed.
- The flux form ran the same classes together, 27 `test` classes and the hold gates `HoldClassWorldsTest` and `CrudeUnitSampleTest`, each whole. That includes the methods the lane leaves out, among them `ColumnRunTest.solidsInTheFeedLeaveByTheBottoms` (a 10 µm feed), the two `SlurryTankPumpTest` deposition methods and `SolidRuntimeTest.physicalPumpFilterAndNitrogenReceiverStartTogether`. 447 tests, all pass. The chain still takes 2 accepted and 1 rejected steps, one closure.
- `fluidSolverRegression` replays `chain-100.json`, which holds no solids: the law cannot move it.
- The rest of the selection and the GameTests are left to the final lane.

## Not covered

- A slow line still deposits a coarse, concentrated solid at once, not after it has filled: the bed's time to fill is not modelled. The flux only decides whether a solid can lay a bed at all.
- The flux is a constant of the law, not a server setting.
- Each solid is judged on its own share. Two coarse solids at 0.6 of the flux each lay no bed, though together they reach it.
- Fouling by dilute solids in exchangers is the fouling law's (`FoulingLaw`), not this test's.

## Sources

- A. Sellgren, K. C. Wilson, "Validation of a four-component pipeline friction-loss model", Hydrotransport 17 (2007): fines under about 40 µm are the carrier's homogeneous part in turbulent flow. Read through its abstract and the TU Delft course notes (Miedema, oe4625 chapter 4), not the paper itself. The first form's size cut; the flux form has none.
- R. G. Gillies, C. A. Shook, the SRC two-layer model: fines under 74 µm join the carrier. From secondary sources only; not read.
- A. R. Oroskar, R. M. Turian, "The critical velocity in pipeline flow of slurries", AIChE J. 26 (1980) 550-558.
- H. P. Rice et al., "Constraints on the functional form of the critical deposition velocity in solid-liquid pipe flow at low solid volume fractions", Chem. Eng. Sci. 126 (2015) 759-770 (open copy: White Rose eprint 83455).
- PNNL-17639 (2009), deposition velocities of Newtonian and non-Newtonian slurries: the correlations were built for particles above about 100 to 200 µm.
