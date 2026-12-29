# Rotating machinery: the machine laws

Up: [code guide](README.md). The trains, drivers, electric stores, health, pages and the Create coupling in the world:
[shaft-trains.md](shaft-trains.md). The movers' rows in the step: [fluid-laws.md](fluid-laws.md) and
[fluid-step.md](fluid-step.md); the machine shapes and design points: [equipment-designs.md](equipment-designs.md); the
simulator's tiles: [simulator-units.md](simulator-units.md).

## Read this when

- A pump or compressor delivers the wrong flow or head for its speed, cavitates too early or too late
  (`PUMP_SUCTION_LIMIT`), runs on gas or wet gas wrongly, or its shaft power is off.
- A set-flow pump or compressor, a reciprocating frame, a vacuum pump or an ejector delivers the wrong capacity.
- A steam turbine's work, a motor's rating, efficiency or available power, a prime mover's fuel or exhaust is wrong.
- A machine wears too fast or too slowly for its fault (cavitation, running dry, low flow, wet gas, liquid at a dry
  screw, wet exhaust).
- A driver's next speed, trip or status word is wrong for the power its machines ask (`ShaftTrain.step`).
- You add a machine law, a driver kind or a fault.

## What it does

Physically, a centrifugal pump or compressor makes a head that falls with flow along its curve, scaled by speed through
the affinity laws; a positive-displacement machine delivers its displacement less slip up to its relief valve; a vacuum
pump's capacity follows its suction; a steam turbine gives `ṁ η_is Δh_is`; a motor on its variable-speed drive gives
constant torque below its base speed and constant power above it, and draws its power over its motor and drive
efficiencies; a fuelled prime mover burns fuel on a Willans line; a gearbox joins two shafts at a ratio. Each is a pure
record in `science/machine`, Minecraft-free and on `DeterministicMath`; the package imports only `science/math`
(`LayeringTest`'s `machine-free-of-*` rules: no network, sheet, geometry, plant or column type). The step reads the laws
as rows (`FlowControl.Machine` in mode `MOVER_LAW`), the shaft trains step their drivers on them once per slice, and the
health books the wear their faults cause ([shaft-trains.md](shaft-trains.md)).

## Class map

Paths are relative to `src/main/java/com/wormzjl/icheme/science/machine/`.

| Class | Role | Lines |
|---|---|---|
| [`MachineLaw`](../../../src/main/java/com/wormzjl/icheme/science/machine/MachineLaw.java) | Sealed (`CentrifugalPump`, `CentrifugalCompressor`, `VacuumPump`, `PlungerPump`): `rise(flow, speed, ρ, P, k)`, `riseSlope`, `residual` (the `MOVER_LAW` row; a head form by default, a flow form for a vacuum pump and a plunger pump), `fluidPower`, `shaftPower`, rated flow, head, efficiency | 39 |
| [`CentrifugalPump`](../../../src/main/java/com/wormzjl/icheme/science/machine/CentrifugalPump.java) | The pump's curve and shaft power; `rated(Q, H)` with `bestEfficiency(Q)` (Corripio); `ratedSpeed`; `npsh(speed)`; `withHeadShare` (gas) | 118 |
| [`CentrifugalCompressor`](../../../src/main/java/com/wormzjl/icheme/science/machine/CentrifugalCompressor.java) | The polytropic head curve, `SURGE` (recycle below it), `DEFAULT_EFFICIENCY`; `ratio`, `pressureRise`, `polytropicHead`, `sigma`; `wetEfficiency` | 144 |
| [`PositiveDisplacement`](../../../src/main/java/com/wormzjl/icheme/science/machine/PositiveDisplacement.java) | Form F2e: slip line and relief line joined by a smooth minimum (`SLIP`, `RELIEF_SLOPE`, `ROUNDING`, `KNEE` 0.9, where they cross); a law's own `slip`, at most `SLIP`; `flow`, `speed` (the slip line's, for a flow), `rise`, `riseSlope`, `residual`; `share`, `shareSlope` for the plunger pump | 118 |
| [`VacuumPump`](../../../src/main/java/com/wormzjl/icheme/science/machine/VacuumPump.java) | Liquid ring and dry screw: capacity by the suction, shaft power, heat to the gas; `maximumShaftPower` (for `Motor.ratingFor`); `liquidIntensity`, `liquidNoise`; the catalogue `Model`, `RINGS`, `SCREWS`, `model(models, number)`, `of(model, dryScrew, stages)` | 215 |
| [`PlungerPump`](../../../src/main/java/com/wormzjl/icheme/science/machine/PlungerPump.java) | A triplex plunger pump on `PositiveDisplacement`'s share (`share`, `shareSlope`): displacement times speed less the slip and the clearance loss `CLEARANCE (r − 1)`, `r = ((p + ΔP)/p)^(1/n)` on the suction's isentropic exponent in the law's `k` (`volumetricEfficiency`, `flow`; `rise` its safeguarded Newton inverse), to `RELIEF_RISE` (25 MPa); the fluid takes `Q isentropicWork`, the shaft the drawn volume times that work over `MECHANICAL_EFFICIENCY` (0.88), none at a standing train; `maximumShaftPower` (the liquid bound, for `Motor.ratingFor`); the catalogue `Model` (PP-3 to PP-100 m³/h at `SPEED`, 300 rpm), `model(number)`, `of(model)`; a liquid law with no NPSH design | 214 |
| [`EjectorLaw`](../../../src/main/java/com/wormzjl/icheme/science/machine/EjectorLaw.java), [`SteamEjector`](../../../src/main/java/com/wormzjl/icheme/science/machine/SteamEjector.java) | The vacuum set's steam law (`K`, `asAir`, `motiveFactor`; at and above water's Tc, where its vapour pressure is +∞, the set lifts the water to the discharge as it does the gas), read by the sheet's `EjectorUnit` and the world's `Ejectors`; the world's set: `speed(P)` (`SPEED`, `SPEED_EDGE`, `SPEED_EXPONENT`; the sheet's `Limit.VACUUM_SPEED` reads them), `RATED_MOTIVE`, `RATED_DISCHARGE`, `LEAST_MOTIVE` (844 kPa, the least that still discharges to the ambient), `capacity`, `maximumDischarge`, `ratedSteam` (what a set in service draws) | 77, 91 |
| [`Npsh`](../../../src/main/java/com/wormzjl/icheme/science/machine/Npsh.java) | NPSH3 by flow and speed; `SUCTION_SPECIFIC_SPEED`; `BREAKDOWN` (`breakdownPressure`); `DUTY_NPSH3`, `dutySpeed`, `forDuty` (an in-line mover's design) | 82 |
| [`GasEntrainment`](../../../src/main/java/com/wormzjl/icheme/science/machine/GasEntrainment.java) | Turpin's onset `α_T` from suction pressure; the head share; `churn` (`CHURN_PEAK`); the clean zone `CLEAN_ONSETS` and `cleanShare(p)` | 68 |
| [`SteamTurbine`](../../../src/main/java/com/wormzjl/icheme/science/machine/SteamTurbine.java) | `isentropicDrop` from the inlet's real `P/ρ`; `work`; `typicalEfficiency` (single stage to multistage, a log blend by power) | 56 |
| [`Motor`](../../../src/main/java/com/wormzjl/icheme/science/machine/Motor.java) | IEC ratings (`standardRating`, `ratingFor` with `SPARE`), `ratedSpeed(poles)`, IE3 `efficiency`, `electricPower` (`DRIVE_EFFICIENCY`), `availablePower(ratedPower, baseRpm, rpm)`, `MAXIMUM_RPM`, `LOWEST_SPEED`; generator ratings | 119 |
| [`InlineMachines`](../../../src/main/java/com/wormzjl/icheme/science/machine/InlineMachines.java) | An in-line pump's or compressor's FE demand (`electricPower`), line-size design values (`inletFlow`, `law`), `SET_FLOW_PUMP_EFFICIENCY` | 47 |
| [`PrimeMover`](../../../src/main/java/com/wormzjl/icheme/science/machine/PrimeMover.java) | Combustion engines and gas turbines: `MODELS`; `Family.ratedEfficiency(power)`, the rated efficiency rising with size (`Model.efficiency()`; `ofRating` an exact match); fuel on a Willans line, exhaust (`EXHAUST_CP` from `AIR`), an engine's radiator fans (`FAN_PER_COOLING`), `LOSS`; `supplyShare` under the required fuel pressure | 242 |
| [`SpeedControl`](../../../src/main/java/com/wormzjl/icheme/science/machine/SpeedControl.java) | Once per slice, never in a Newton: `regulate` (secant or affinity guess, `LARGEST_STEP`), `powerLimited`, `balance`; `requiredSpeed` (a speed line inverted at a duty; a frame's is closed, `PositiveDisplacement.speed` between `Motor.LOWEST_SPEED` and `REGULATED_TOP`) and `requiredHeadSpeed` (a centrifugal pump's speed for a head at a flow), one bisection (`speedFor`); `VALVE_TRIM_MARGIN`, `REGULATED_TOP` | 96 |
| [`ShaftNetwork`](../../../src/main/java/com/wormzjl/icheme/science/machine/ShaftNetwork.java) | `Kind` (SHAFT, MOTOR, GENERATOR, GEARBOX, STEAM_TURBINE, CASING, CREATIVE_MOTOR, CREATE_COUPLING, COMBUSTION_ENGINE, GAS_TURBINE; `driver()`, `primeMover()`); `Part`, `End`, `Cell`; `compile(parts)` → `Train` (key, driver, `Driven` ratio and efficiency, `Fault` NONE, NO_DRIVER, TWO_DRIVERS, GEAR_LOOP, speed shares, ratios, `Gear`s); `gearLimit(train, rating, power)`; `GEAR_EFFICIENCY`, `MAXIMUM_RATIO`, `CREATE_RATIO` | 368 |
| [`ShaftTrain`](../../../src/main/java/com/wormzjl/icheme/science/machine/ShaftTrain.java) | `Drive` VARIABLE_MOTOR, TURBINE, CREATIVE, CREATE, FUEL (never saved); `Mode` SPEED, REGULATE_FLOW, REGULATE_PRESSURE, REGULATE_HEAD, DUTY (saved by name); `Trip` NONE, OVERLOAD, OVERSPEED, NO_POWER (`latched`); `Driver`, `Measure` (with `gearLimit`), `step` → `Step` (speed, trip, status, governor feed-forward, electric draw); `CREATIVE_SPEED`, `CREATIVE_LIMIT`, `SPEED_DEADBAND` | 282 |
| [`ElectricStore`](../../../src/main/java/com/wormzjl/icheme/science/machine/ElectricStore.java) | A store's arithmetic: `Facts(joules, metered)` (`EMPTY`, `UNMETERED`); windows `SLICE_TICKS`, `PERIOD_TICKS` with `BUFFER_SLICES`, `RESTART_SLICES`, `MOTOR_BUFFER_PERIODS`, `MOTOR_RESTART_PERIODS`, `RATE`; `capacity`, `motorCapacity`, `perTick`, `restart`, `motorRestart` (each given its window's process seconds); `draw`, `accepted`, `generatorLoad`, `onSpeed` (`SPEED_WINDOW`), `motorDraw`, `fanEfficiency` (`FAN_POLES`) | 160 |
| [`Wear`](../../../src/main/java/com/wormzjl/icheme/science/machine/Wear.java) | The fault table and the rate rule: `Fault` CAVITATION, DRY, LOW_FLOW, WET_GAS, LIQUID, WET_EXHAUST, SOLIDS (a stream's solid share, `ErosionLaw.solidsIntensity`), each with its `FaultClass` (EROSION, SEIZURE) and `intensity(q)`; `INCEPTION`, `lowFlow`, `wetGas`, `wetExhaust`, `wetOnset`, `wetExcess`; `rate(erosion, seizure, Settings)`, `rate(σ, dry, Settings)`; `CAVITATION_PROCESS_HOURS`, `DRY_PROCESS_MINUTES`; `Settings` (config `machines.wear.*`) | 214 |
| [`CreateCoupling`](../../../src/main/java/com/wormzjl/icheme/science/machine/CreateCoupling.java) | Create stress to watts: `STRESS_PER_FE`, `wattsPerStress`, `impact`, deadbands (`moved`, `impactMoved`), `SPARE_SHARE`, `DESIGN_SPEED` | 60 |

## Main flow

The laws are called, never call:

1. The step states a mover's row from its law (`FlowControl.Machine` → `MachineLaw.residual`, `rise`, `riseSlope`; a
   set-flow mover `PositiveDisplacement`); once per solve it reads the suction's vapour share into
   `GasEntrainment.headShare` and the liquid share into `CentrifugalCompressor.wetEfficiency`; the suction floor is
   `Npsh.breakdownPressure` ([fluid-laws.md](fluid-laws.md)).
2. At a commit the shaft trains book each machine's `shaftPower`; at a decision point `ShaftTrain.step` turns the booked
   demand into the next speed, trip and status (`SpeedControl.regulate`, `powerLimited`, `balance`; `ShaftNetwork.gearLimit`);
   `ElectricStore.draw` and `generatorLoad` settle the electricity ([shaft-trains.md](shaft-trains.md)).
3. At a commit the health books `Wear.rate` over the machine's faults' intensities.

## Contracts

**Pumps and compressors.**

- Centrifugal pump: `H = H_r (1.21 s² − 0.05 q s − 0.15 q|q| − 0.01 q)`, shaft power `P_r (0.35 s³ + 0.65 q s²)`, with
  `s` the speed share and `q` the flow share; the curve's slope stays below −0.01 H_r/Q_r. A rated speed defaults to the
  2-pole speed; a sized pump's is its `PumpSizing.builtSpeed` (owner D21).
- Centrifugal compressor: `H_p/H_r = s² (0.645 + 1.244 x − 0.889 x²)`, `x = q/s`; below `SURGE` a recycle holds the
  machine's flow and the net law is a straight line; head to pressure ratio after PTC 10.
- Positive displacement (set-flow pumps and compressors, the reciprocating frame): slip line `u = 1 − SLIP v`, relief
  line `u = RELIEF_SLOPE (1 − v) + δ`, joined by a smooth minimum of width `ROUNDING`. A set-flow pump's set flow is its
  displacement and its "maximum added pressure" the relief rise on its supply's density; a flow valve above its set flow
  cannot regulate (`ControlConstraints.moverBounds`).
- A frame on a motor lifts at most what the motor can turn (`FlowControl.Compressor.power`, set at dispatch by
  `ShaftTrains.motorPower`: the motor's limit at its speed less the train's other loads, an even share at least): the rise at
  which the whole displacement takes that power at `KNEE` stands in the relief rise's place where it is the lesser. There it
  passes what comes and its drive says CURRENT LIMITED; when the motor can give more, its island is woken (`freed`). A current
  limit is a torque. A limit in power (Create, creative motor, turbine, engine, gearbox) states none: the train slows until the
  load fits. Its speed for a set flow is the slip line's (`PositiveDisplacement.speed`); for a discharge pressure the secant
  `SpeedControl.regulate`; both at most its rated speed.
- NPSH3 `= NPSH3_r (0.4 s² + 0.6 q²)`; the suction floor is `p_v + BREAKDOWN ρ g NPSH3`; an in-line pump's NPSH3 is
  its duty design's (`Npsh.forDuty`).
- No mover refuses gas or liquid: a centrifugal pump's head is `M = 1/(1 + (α/1.6 α_T)^4)` of its curve, with `α` the
  suction's vapour share and `α_T` Turpin's onset; below `CLEAN_ONSETS` of the onset the vapour does no harm (no wear,
  status word, sound or cavitation count). A centrifugal compressor's efficiency reads `wetEfficiency` of its liquid
  share; a set-flow pump delivers `(1 − α)` of its displacement as liquid, a frame the displacement less the liquid's
  volume. Only a dry suction and, at a compressor, solids above the trace refuse.
- One dense fluid (`State.dense()`) has no second phase. Whichever slot holds it (`InletPhase.measure`), a pump's `α`
  is `1 − w_pump` on its own weight (`FluidThermodynamics.pumpLiquidLikeWeight`, a smoothstep between reduced densities
  `GAS_LIKE_UNTIL` 0.5 and `PUMP_LIQUID_LIKE_FROM` 1.0: a pump keeps its full head from the critical density,
  DENSE_PUMP_RESEARCH_REVIEW.md of batch 2026-11-15-supercritical-fluids), and a compressor's liquid share is `w` on the
  film's (`liquidLikeWeight`, 0.5 to `LIQUID_LIKE_FROM` 1.5); each is the slot's own value to the bit outside its window. Its NPSH density is its own in either slot. What needs a second
  phase does not occur in it: no vapour pressure, no droplet wear (`Supply.dropletMassShare` 0 feeds `Wear.wetGas`
  and the `WET GAS` word), and a pump's suction edge only where its isenthalp really flashes. The compressor's
  head-to-ratio law reads the ideal-gas `k` on the suction's real `P/ρ`, which loses accuracy on a dense suction
  (`S4_MACHINES_REVIEW.md` of batch 2026-11-15-supercritical-fluids).

**Vacuum pumps and ejectors.** `S = s·S_n·φ(P_s)`. Liquid ring: `φ = (1 − P_v/P_s)^n` (`n` 2 for one stage, 1 for two;
`P_v` = `SEAL_VAPOUR_PRESSURE`, the ring's at `SEAL_TEMPERATURE`); shaft `friction·s³ + P_s·Q·ln(P_atm/P_s)/η_iso`
(`ISOTHERMAL_EFFICIENCY`), no heat to the gas. Dry screw: `φ = 1 − SCREW_ULTIMATE/P_s`, shaft `SCREW_POWER` per m³/h ·
`(0.6 s² + 0.4 s (P/P_atm)^0.3)`, `SCREW_HEATING` of the adiabatic rise booked as heat; liquid at a dry screw wears it.
The relief rise is `MAXIMUM_DISCHARGE` less the suction (`reliefRise`). The ejector's steam law and the world's set
(`SteamEjector.speed`, `capacity`, `maximumDischarge`) are shared by the sheet and the world.

**Turbines, motors, prime movers.**

- Steam turbine: `work = ṁ η_is Δh_is`, the isentropic drop from the inlet's real `P/ρ`; `typicalEfficiency` blends by
  power on a log scale. The inlet class (`MachineDuty.Steam`: LP, MP, HP, VHP) and the sections it expands through
  (`SteamTurbineDesign.sections`: HP through MP and LP, MP through LP) name and draw the machine; the work law is one
  expansion from the inlet to the exhaust, whatever sections it passes.
- A pump of more than one stage (`UnitRatings.stages` of its rated head over 1) is one `CentrifugalPump` law at its whole rated head; its stages shape its drawing and impeller only. A sized one is built at 2 poles, 2,950 rpm, with no base speed (`PumpSizing.builtSpeed(Size, flow, head)`; the owner's exception to D21), so its NPSH3 is the 2-pole law's (10.09 m at the rated flow of the 0.25 m bore against 3.04 m for one stage at 1,200 rpm).
- Motor: IEC ratings with `SPARE` on the duty (`ratingFor`), IE3 efficiency by poles (12 poles read the 8-pole row,
  motors and generators alike), the drive's `DRIVE_EFFICIENCY` in `electricPower`. Every motor runs on its variable-speed
  drive: constant torque below its base speed and constant power above it (`availablePower`), at most `MAXIMUM_RPM`;
  over its power limit it slows (`powerLimited`) and never trips on a load. Where the whole load asks a
  constant torque (`MachineLaw.constantTorque`: a plunger pump, a frame) and it fits, the drive goes to its set speed in one step; once it had to step down it closes in by the damped step (`ShaftTrain.closesIn`) until it stands on its set or its line changes.
- Prime mover: the rated efficiency (gross shaft, LHV) is its family's law at its power, `η = (A − B (P / 1 MW)^−n) / 100`, a fit to current production ratings: gas turbines A 44.5, B 21.5, n 0.34 (24.3 % at 1.2 MW to 41.4 % at 300 MW), engines A 55.6, B 12.9, n 0.25 (40.3 % at 0.5 MW to 49.5 % at 20 MW). Fuel heat `Q_f = Q_r (c₀ + (1 − c₀) x)` on the load share `x`; heat out as shaft work, exhaust from `AIR`
  to the model's exhaust temperature at `EXHAUST_CP`, an engine's radiator (fans `FAN_PER_COOLING` off its own shaft) and
  `LOSS`. Under the required supply pressure the most fuel falls as `√((P_s − P_c)/(P_req − P_c))` (`supplyShare`). An
  engine burns liquid fuel. A gas turbine develops power from the gas in the admitted stream. Its inlet admits liquid and
  solids, and `MachineHealth` records damage from those phases against the fuel receiver identity.
- In-line movers: `InlineMachines.inletFlow` (a liquid's and a gas's design velocity) and `law` (a design head, an air
  ratio) size an in-line `FlowControl.Machine` (`InlineMovers.design`, [fluid-laws.md](fluid-laws.md)).

**Drivers** (`ShaftTrain.step`).

- A motor, the creative motor and a steam turbine hold their set speed (a share of design, or rpm for the creative
  motor), or regulate the flow (`REGULATE_FLOW`) or discharge pressure (`REGULATE_PRESSURE`) of the one driven machine
  their data cables reach (`ShaftNetwork.Kind.regulatesOverDataLink`; below). The engine asks the speed at which that
  machine's curve gives the target on its booked duty (`Duty.flowSpeed`, `pressureSpeed`) and steps the driver at it;
  where that curve gives no speed (a dry suction, a held column casing under a controller's order) the secant
  `SpeedControl.regulate` (exponent 1 for a flow, 2 for a pressure) steps on the measure. Over the power limit a motor
  slows by `powerLimited` (`CURRENT LIMITED`, `POWER LIMITED`); a turbine short of steam says `STEAM LIMITED`.
  A motor or the creative motor (never a steam turbine) may instead hold its centrifugal pump's rated head (`REGULATE_HEAD`): the speed at
  which the pump's curve gives that head at the last suction volume flow (`SpeedControl.requiredHeadSpeed`), from
  `Motor.LOWEST_SPEED` to `REGULATED_TOP` ([shaft-trains.md](shaft-trains.md), "Head regulation").
- **The trim** (owner D4, "Drive trims the valve"). A `REGULATE_FLOW` drive whose pump has a flow valve (mass or volume
  flow, any sensor) regulating in its series (`ControlConstraints.inSeries`), with the measured flow at or below the set
  flow, asks for the speed whose curve gives, at the measured flow, the pump's booked rise less the valve's drop
  (`PipeObservation.valveDrop`, Pa) with `SpeedControl.VALVE_TRIM_MARGIN` (5 %) of the rise left on the valve
  (`ShaftTrains.Duty.trimSpeed`, `seriesValveDrop`). The request goes in as `requestedRpm` with the flow secant skipped
  for that decision (`Measure.measured` NaN; `previousMeasured` stays the flow); at most `LARGEST_STEP` down, never up,
  a move inside `SPEED_DEADBAND` held (`ShaftTrains.trimmed`). The set flow is then an upper limit: with no regulating
  series valve the speed from the curve holds it as before. A flow valve in the series shut on its own target of no flow (a player's 0,
  an automated shutoff valve shut; not one closed by a reverse drive, which a faster pump opens) passes nothing at any
  speed: `seriesValveDrop` gives `SHUT` and the trim asks `Motor.LOWEST_SPEED`, by the same steps; the measure stays the
  flow, so the valve's opening hands the speed back to the trim or the secant. Zero flow alone still raises the speed (a
  pump below its static head). A motor, a creative motor and a steam turbine regulate only a driven machine their data
  cables reach (`host.linked`; `NO DATA LINK`, `MULTIPLE DUTIES`, `NO DUTY TARGET`, then the last speed held: the driver
  is stepped at it, so a turbine's governor still asks the steam that speed needs; at rest it stays at rest), on one
  path with the trim; a creative motor's top there is its set speed, a turbine's its design speed. `flowSpeed` and `pressureSpeed` ask at most
  `SpeedControl.REGULATED_TOP` (1.0) of the machine's design speed: at that bound the drive stands and says `RUNNING`.
  While it idles on a shut valve its status ends `ShaftTrains.VALVE_SHUT` (" / VALVE SHUT"). `REGULATE_PRESSURE` inverts
  the curve at the booked flow, so against a shut valve it stands at `s = √(Δp / (1.21 ρ g H_r))`, at most 1.0: a defined
  state, no wind-up.
- A creative motor with no set speed turns at its train's first machine's design speed over the ratio
  (`ShaftTrains.creativeSpeed`; reading A19's 2950 rpm with no machine); a second machine of another design speed turns
  at its own share of that.
- A steam turbine's internal admission governor follows the requested speed and the shaft demand, limiting admitted work
  so its speed never passes its set speed; it has no overspeed trip. Delivered steam bounds its work (`STEAM LIMITED`);
  with none the train stands. Its feed-forward is the demand at the set speed by the cube law from the demand here; while
  a step brings the speed up it asks at least the steam it has (`ShaftTrain.turbine`), since that law from a pump's
  shut-off power below its static head asks too little, and a governor shutting in as it sped up fell back
  steam-limited at its next step, one step on and one off.
- A fuelled prime mover (`Drive.FUEL`) is always governed on the net shaft power its fuel gave, its set speed at most its
  rated speed, no overspeed and no trip; a lost load cuts the fuel in the same step.
- **Duty** (`Mode.DUTY`, a prime mover's alone): a load set point, as a grid-tied set's. The set holds its rated speed
  (`Driver.setSpeed`; the speed share stays for Speed mode) and gives at most its duty (`Driver.limit`: `powerLimit`, W,
  at most the rating; 0 reads as the rating). `fuel` steps the governed turbine on the demand capped at the duty, caps the
  governor's feed-forward (so the fuel target) at the duty, and where the whole demand exceeds the duty takes the damped
  `powerLimited` step to it (`DUTY LIMITED`, never above the rated speed). Its generators are cut at the load before the
  step ([shaft-trains.md](shaft-trains.md), "Duty share"), so a generator train holds its rated speed; a pump or a
  compressor on the shaft is not cut and slows the train instead. Worked case, the IND-5 gas turbine (5.7 MW net,
  η_r 32.6 %, Q_r 17.5 MW, idle share 0.28) on 60 %: at most 3.42 MW at 3,000 rpm on about
  Q_r (0.28 + 0.72 × 0.6) = 12.4 MW of fuel heat, times `Burners.MARGIN` on the fuel target.
- A Create coupling (`Drive.CREATE`): set speed = Create's |rpm|, limit = `wattsPerStress` × spare stress ×
  `SPARE_SHARE`; Create at rest gives `NO ROTATION`; its design speed is `DESIGN_SPEED`, which an auto gearbox behind it
  matches up to `CREATE_RATIO`.
- **Trips**: a step sets only `NO_POWER` (a motor on an empty store, not latched, cleared when the store holds a slice
  again). `OVERLOAD` and `OVERSPEED` are latched names no step sets: a unit saved with one shows `TRIPPED: …`, stands,
  and runs again after the player's reset.
- **Gearbox limit** (protective, no wear): a gearbox passes at most its rating at its input. `gearLimit` is the least
  over the gearboxes rated above 0 of `R_g D / T_g` (`D = Σ P_m/η_m`, `T_g = Σ_behind P_m η_g/η_m`), +∞ for none; where the
  drive's next speed would ask more (by the cube law), `step` takes the damped `powerLimited` step to the limit and says
  `GEAR LIMITED`, and a governor feeds forward only what the gearbox passes. A gearbox rated 0 limits nothing.
- **Faults**: two drivers, no driver, or a loop of gears stand the train (`NO DRIVER`, `TWO DRIVERS`, `GEAR LOOP`).
- Status words: `RUNNING`, `STOPPED`, `CURRENT LIMITED`, `POWER LIMITED`, `STEAM LIMITED`, `GEAR LIMITED`,
  `NO ROTATION`, `TRIPPED: …`.

**Wear** (`Wear.rate`): the largest intensity in each class, the two classes added; lives in process time
(`CAVITATION_PROCESS_HOURS` for erosion, `DRY_PROCESS_MINUTES` for seizure, config `machines.wear.*`). Nothing wears from
clean running.

| Fault | Class | Intensity |
|---|---|---|
| CAVITATION | erosion | Gülich's `intensity(σ)`, `σ = NPSHA/NPSH3`: a peak at σ 2.06, none from `INCEPTION` |
| DRY | seizure | 1 while dry |
| LOW_FLOW | erosion | `lowFlow(share) = ((0.3 − share)/0.3)²` below 30 % of the rated flow at the speed (a centrifugal pump only) |
| WET_GAS | erosion | `wetGas(w) = (w − 0.005)/0.05` of a compressor suction's condensed mass share |
| LIQUID | seizure | `VacuumPump.liquidIntensity`: none up to 1 % liquid by volume, then `liquid / 10 %`, at most 1 (a dry screw) |
| WET_EXHAUST | erosion | `wetExhaust(w, P) = (w − wetOnset(P))/0.05` of a steam turbine's own exhaust moisture; the onset 1 % from 150 kPa up, `WET_ONSET_20_KPA` 4.8 % and `WET_ONSET_10_KPA` 5.6 % (the classes' design moisture), linear in ln P, flat below 10 kPa (batch 2026-11-15-equipment-visual-design, W5) |

## Laws and constants

Each law is in its class above, once; the constants are named there. The notable fixed numbers in formulas (not
constants): the pump's and compressor's curve coefficients, the shaft power split 0.35/0.65, NPSH3's 0.4/0.6, the
entrainment's 1.6 and power 4, the dry screw's 0.6/0.4 split, the low-flow 30 %.

## Formats

The laws carry no saved form. The saved names they own are enums saved by name: `ShaftTrain.Mode`, `ShaftTrain.Trip`
(the units' facts, [shaft-trains.md](shaft-trains.md); numbers in [FORMATS.md](../FORMATS.md#saves)). `Drive` is never
saved.

## Tests and gates

| Rule | Owner | Test |
|---|---|---|
| Head, power, NPSH3, gas share, turbine work, motor rating, speed regulation | `science/machine/*` | `CentrifugalPumpTest`, `CentrifugalCompressorTest`, `PositiveDisplacementTest`, `NpshTest`, `GasEntrainmentTest`, `SteamTurbineTest`, `MotorTest`, `SpeedControlTest` |
| Parts join, a fault, a ratio | `ShaftNetwork.compile` | `ShaftNetworkTest` |
| A driver's speed, trip, status, gear limit | `ShaftTrain.step` | `ShaftTrainTest` |
| A prime mover's governor, its Duty (rated speed, `DUTY LIMITED`, the feed-forward at most the duty) | `ShaftTrain.fuel` | `ShaftTrainFuelTest` |
| The wear rate over the fault table, bit for bit | `Wear` | `WearTest` |
| A vacuum pump's capacity, power and wear | `VacuumPump` | `VacuumPumpTest` |
| A plunger pump's delivery, slip, clearance, relief and power; its inverse and slope | `PlungerPump` | `PlungerPumpTest` |
| A plunger pump's exponent, the reference rows and its row in the network | `NetworkStreams.isentropicExponent`, `PassiveStepSolver.suctionKappa` | `PlungerPumpMoverTest` |
| A store's arithmetic | `ElectricStore` | `ElectricStoreTest` |
| Create stress to watts | `CreateCoupling` | `CreateCouplingTest` |

All under `test`: `--tests 'com.wormzjl.icheme.science.machine.*'`.

## Traps

- **The pump booking is the ideal work.** `FlowControl.Pump.power` and a `Machine` pump give `Q Δp` to the fluid; a
  compressor gives polytropic work over its efficiency. What the driver pays is the law's shaft power
  (`InlineMovers.shaftPower`, [shaft-trains.md](shaft-trains.md)).
- **`ShaftTrain.Step.electricPower` is booked**: `ShaftTrains` charges it to the motor's store (`ElectricStores.draw`).
- `OVERLOAD` and `OVERSPEED` look like live protection; no step sets them.
- `science/machine` may not import the equipment or the network: a law that needs a shape's number takes it as an
  argument (`science/plant/machine/MachineRatings` maps a shape to the law's inputs).

**Snapshot:** `20634e7b2`, 2026-12-25 (batch 2026-12-23-test-world-hydroprocessing).
