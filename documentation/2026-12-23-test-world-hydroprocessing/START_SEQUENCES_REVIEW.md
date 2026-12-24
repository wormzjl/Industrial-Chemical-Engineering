# Review of the coded start sequences

Date 2026-12-24. Commit `48b2d711d`, read only. No Gradle, no server and no test was run.
The numbers marked computed come from `tmp/review-starts/calc.mjs` (hand sums, no engine code).

Labels: **[measured: where]** a stored run's result. **[read: file:line]** the code or a document says it.
**[computed]** a sum shown here or in `calc.mjs`. **[candidate]** not checked; do not treat it as a finding.
Time: 1 tick of play is 0.2 s of process time at the default factor 4. 5 minutes of play is 6,000 ticks, 1,200 s.

## 1. Short answer

- Most steps guard nothing once four things are right. They are waits, or settings a player enters once.
- Four engine or control faults made the rest necessary:
  1. A piston compressor's drive has no limit inside a slice. On a starved suction it overspeeds and its motor pays 3 to 8 times its rating.
  2. Three controls cannot be switched on at the build: the column's feed level loop, a latched trip, and U-500's interlock, which is Java code.
  3. A side draw that asks more than its tray holds refuses the column's solve. So a column cannot run on the first, poorly converted oil.
  4. A bed holds no heat. Every step of oil is a step of temperature in one cycle. The hand steps of oil hide this.
- The 5 minute limit is not met by removing the sequences alone. The drums in series and the make-up's law take longer: U-300 about 1,070 s, U-400 about 1,470 s to its fuel oil, U-500 about 1,670 s [computed, section 3].
- Those are sizes of the plant, not faults: level sets, drum volumes, the make-up program's settling time, the interlock's times.

## 2. Underlying issues, ranked

### Issue 1. A piston compressor's drive on a starved suction (engine fault, kind a)

**Expected.** A piston machine takes its swept volume at its speed. Its mass flow follows the suction's density.
When the supply lacks, the suction pressure falls until the intake equals the supply.
The work for each cubic metre rises with the ratio. A real motor cannot give it:
- A drive limits its current, so its torque. A piston load's torque does not fall with speed. The machine slows to a stall and trips in seconds.
- Before that, real protections act: a spillback valve holds the suction pressure, a low suction pressure trip, a high discharge temperature trip, the rod load. [general practice, no source in the repository]
- At ratio 3 from 45 °C the discharge is 435 K, 162 °C. The rod load is 14.7 times the usual one. [computed]
- A piston compressor is never run above its rated speed.
- In a real loop this cannot happen at a start: the loop is closed, and the gas the compressor sends comes back to its suction.

**What the code does.**
- The loop is cut by the reactor and the purifier. Each cut answers two cycles late, 40 s. The compressor's suction line holds a few seconds of its flow. [coordinator's measurement and note]
- The frame's flow set is a suction volume. At the set speed it takes that volume whatever the suction pressure. Nothing in the drive sees the line fall.
- A frame's ratio limit is 3 [read: `science/plant/machine/MachineRatings.java:36`]. Its relief rise is (3 − 1) × suction pressure [read: `FlowControl.java:175`].
- K-501's usual 171 kW at 0.2191 m³/s is 0.78 MJ/m³: a ratio of 1.048 from 130 bar, discharge 136 bar. 136 / 3 = 45.4 bar. [computed] The line fell to 45 bar [measured: coordinator, U-500 at t=2,400]. So the frame drew its suction down to its own ratio limit.
- At ratio 3 from 45 bar the work is 7.9 MJ/m³, 10.1 times the usual. At the set speed with all delivered that is 1,725 kW. [computed] Measured 367 to 1,257 kW, since on the relief knee only a part is delivered.
- On the knee the booked head is above the law's rise at every speed. `SpeedControl.requiredSpeed(frame, set, head, .1, 1.5)` then returns its top, 1.5 times the frame's rated speed [read: `ShaftTrains.java:223-226`, `SpeedControl.java:68-83`]. For K-501 that is 1,107 rpm, 2.7 times its motor's base speed of 410 rpm. [computed] [measured: fault 51, 1,108 rpm; P4r, K-301 at 1,200 rpm = 1.5 × 800]
- A pump's top is its design speed, `REGULATED_TOP = 1`, the owner's option A of 2026-11-18 [read: `SpeedControl.java:89-92`]. A frame's 1.5 is at odds with it.
- The solve gives the mover whatever work its law asks. Speed is a slice input. The driver learns the power after the slice.
- The driver then lowers its speed by `speed × (limit/demand)^(1/6)` a decision [read: `SpeedControl.java:47-50`, `ShaftTrain.java:263-267`]. At demand 3.1 times the limit that is a factor 0.83 a decision. [computed] The law is made for a cube-law load. A piston load goes with the first power of speed, and the motor's limit below its base speed falls with speed too [read: `Motor.java:97-100`]. At fixed pressures the ratio demand/limit does not change. The step never gets there.
- The status says CURRENT LIMITED [read: `ShaftTrain.java:162`], but the current is not limited. The store is booked the whole demand: `Motor.electricPower(actualDemand, …)` [read: `ShaftTrains.java:1311-1317`].
- A motor's store holds two presentation periods of its rated draw [read: `ElectricStore.java:18-19`]. A draw of 3 times the rating empties it. NO POWER, speed 0.
- NO POWER is not latched. The store refills one period, and the drive goes from rest to its set speed in one step: `if (speed <= 0 || demand <= 0) return set` [read: `ShaftTrain.java:264`]. It starves the line again and trips again. [measured: coordinator, "comes back and trips again"]
- `Trip.OVERLOAD` exists but no step sets it since review M-03 ("every motor runs on its variable-speed drive, which limits its current") [read: `ShaftTrain.java:40-49`].

This is also the answer to "K-301 cannot take its full flow at once, why": it can. The purifier's product line cannot give it for the first 40 s and more, and the drive has no limit when its suction falls.

**Fix at the source, two parts.**

Part A, the driver's limit becomes a line of the frame's law.
- Where: `FlowControl.Compressor` gets one slice input, the power its driver can give, W (0: none). It is set where the frame's displacement is set for a slice: `ShaftPlan.java:175`, from `ShaftTrains` (the capacity it already computes at the end of `step`: the driver's limit at its speed, `Motor.availablePower`, less the gear limit).
- `Compressor.riseLimit` becomes the lesser of two rises: the ratio's, (r_max − 1) P_s, and the driver's, P_s (r_p − 1). r_p is `CentrifugalCompressor.ratio(H, P_s, ρ_s, σ)` at the head H = η × power / (ρ_s × displacement). That is the inverse of `Compressor.power` at the whole displacement, with the solve's own functions.
- The law's form does not change. `FlowControl.corner` already builds the two-line law from `riseLimit` on the trial's suction state [read: `FlowControl.java:302-304`]. Only the relief rise moves, as it already moves with the suction pressure.
- Physics: a torque-limited piston machine delivers what its torque turns. In a slice with a given speed that is a delivery that falls when the rise reaches what the driver can lift. The booked work is then never above the driver's power. Mass and energy stay exact: the work is booked on the delivered flow, as now.
- Effect on K-501: its motor gives 9,316 N·m, 1.84 MJ/m³, 2.35 times the usual work. It cannot lift to 136 bar from a suction under 121 bar. The line stops at 121 bar, not 45. The shaft power stays under 400 kW. No NO POWER. [computed]
- The compressor then delivers what its suction gives, and the flow comes up as the cut units answer. A flow short of the set now shows at the meter, and the make-up program's term for it acts (`flow_lack`, `ControlExamples.java:1001-1034`). Today the volume stands at its set while the line empties, and that term reads nothing.
- The status CURRENT LIMITED is then true. No trip.

Part B, a frame's flow set is a speed.
- Where: `ShaftTrains.Duty.flowShare` and `pressureShare` (`ShaftTrains.java:223-226`, `264-267`). The speed for a set flow comes from the slip line alone: s = set / (Q_d (1 − 0.004 v)), v the rise in relief rises, at most 1. Top `SpeedControl.REGULATED_TOP`.
- The relief knee and the driver's line never ask for speed: more displacement there gives no more flow.
- Effect: K-501 stays at 412 rpm on a starved suction, not 1,107 rpm. The bisection for frames goes.

**Special cases this removes.** The steps "compressor after the fill", "hot gas swept out", "the purifier's product line at pressure" in all three units. The rig's note that a motor based at the frame's rated speed "would stall" (`HydroCrackerRig.java:76-81`) becomes a fact the engine shows instead of a trap.

**Tests.** A frame on a supply that gives a third of its set flow: the booked shaft power stays at or under the driver's power in every slice, the suction stops at the computed pressure, the store never empties, the speed stays at the set flow's. A frame with a strong driver: every reference unchanged (the ratio's rise is the lesser one).

**Effort** medium: one record field, one function, the dispatch, two lines of `Duty`. **Risk**: the relief rise now also depends on the suction density and k inside the solve; a hold on that row is possible. References of any stored run where a frame ran over its driver will move; state them.

**Owner's choices.** (1) On the driver's line the frame keeps running, CURRENT LIMITED (recommended: it recovers by itself), or it latches OVERLOAD as a real machine would. (2) A frame's top speed is its rated speed, as a pump's.

**Not proposed.** The same limit inside the solve for centrifugal machines. Their overload is bounded by the run-out power and the cube law halves the error each decision. [candidate]

### Issue 2. Controls that cannot be on from the build (kinds a and d)

Each of these forces a late step today.

**2a. The column's feed level loop needs feed data first.**
- `HoldLaws.column` asks the feed's molar mass first and refuses with NO FEED DATA; the empty drum's answer of 0 comes after it [read: `HoldLaws.java:231-234`, `254-255`]. The molar mass comes from the feed account's level log, which exists only after a cycle held feed [read: `ColumnOperation.java:1221`].
- With no plan the column takes its set rate: `feedRate` returns the plan only where 0 ≤ plan < set [read: `ColumnOperation.java:1202`].
- So a column started on an empty drum opens its feed to the whole set rate. Measured without the loop: T-501 at its design feed emptied D-504 from 35 % to 1 % in 900 ticks [measured: review P6].
- Fix: in `HoldLaws.column`, read the level first. A drum under its set, or empty, plans 0 with no molar mass. The molar mass is needed only for a flow above 0. This is the valve loop's law ("shut below the set") in its place.
- Removes: `COLUMN_START` 35 %, `COLUMN_START_FEED` 0.35, "oil in D-302 / D-504 before the Start", `feedLevels(true)` as a late step.
- Test: a column started at the build with its loop on and an empty feed drum takes no feed until the drum reaches its set. Effort small. Risk low.

**2b. Hydrogen before oil is a real order (kind d).** It is already a saved program on U-300 and U-400 that resets itself: stop after 60 s under 90 % or 20 s under 50 % of the sheet's hydrogen, run after 120 s standing [read: `HydroUnitRig.java:666-676`]. Arm it at the build. It holds the pump until the hydrogen stands.
- U-500's is Java code round every step (`HydroCrackerRig.interlock()`, [read: `HydroCrackerRig.java:538`]). It must become the same saved program, one on P-501 and one on P-502.

**2c. H-502's trip is latched, so it is armed late.** Armed at the build with no oil it shuts the fuel and stays shut. Fix: the same self-resetting form as 2b, on the fuel's shutoff valve (a `VALVE_SWITCH` output exists). No engine change.

**2d. A flow meter's sign.** `arm` and `interlocked` read the sign from a live reading, since it follows the pipe's laying direction [read: summary of `HydroUnitRig`; not read again]. At the build nothing flows. Fix [candidate]: the program compares the magnitude, or a meter reads above zero along its fitting's arrow.

**2e. Two examples of the control yard are armed late** (section 4.6).

**Not needed for the starts:** a controller that writes a fired heater's set. `BuiltInHosts.heat` excludes a fired heater's coil by the owner's decision of 2026-12-02 [read: `BuiltInHosts.java:24-32`]. Every heater set in the sequences is a number set once; set it at the build.

### Issue 3. The drums in series set the start time (plant design, kind e)

- A level loop shuts its outlet below the set (`InventoryControl.target`, the error taken back over one horizon [read: `InventoryControl.java`]). That is right. So each drum fills to its set before the next gets oil.
- Fill times at the feed [computed]: U-300 D-301 and D-302 280 s each. U-400 D-401 344 s, D-403 301 s, D-405 301 s. U-500 D-501 326 s (at 25 %), D-502 129 s, D-503 329 s, D-504 282 s.
- These are real hold-ups. A real separator holds 2 to 5 minutes of liquid at its level, a column's feed drum 5 to 10. [general practice, no source in the repository] A real unit does not start in 5 minutes.
- U-400's D-406 gets 0.00469 m³/s of distillate [read: `HydroResidueRig.java:286`]. To 35 % of a 2.0 × 5 m drum it needs 1,045 s, to 50 % 1,675 s. [computed] A real overhead drum for that flow holds about 2.8 m³ in all (10 minutes).
- Fix, the owner's choice of form: lower level sets; or smaller drums; or a level law that passes flow in proportion to the level (averaging level control, a real practice for surge drums, but a change of the control law).
- Effect: with about one minute of oil in each drum U-500's oil path takes 291 s instead of 1,066 s (D-501 at 10 %, D-502 and D-503 at 15 %, D-504 at 20 %) [computed].

### Issue 4. The hydrogen fill (control law and settings, kinds c and e)

- The make-up program on from the build fills the loop by itself. Its law is proportional to the pressure lack over its settling time, 127 s, 185 s and 120 s [read: `ControlExamples.java:960-1034`; constants `HydroDieselRig.java:260`, `HydroResidueRig.java:320`, `HydroCrackerRig.java:465`].
- To 90 % of the pressure: U-300 302 s, U-400 360 s, U-500 187 s for the treating loop's drum after about 150 s for the cracking loop before it. [computed]
- A larger valve range helps little: U-400 with 8 kg/s in place of 2.56 takes 297 s. The settling time sets it. It was lengthened for the loop's delay: at 60 s U-300's loop swung by 0.09 bar for good [read: `ControlExamples.java:978-981`].
- The hand rates `FILLING` (0.6, 4, 3 kg/s) go. They were 1.1 to 2.8 times the program's cap.
- Then the interlock waits 120 s. Oil enters at about 420 s (U-300), 480 s (U-400), 460 s (U-500). That is 35 to 40 % of the 1,200 s.
- Choices, all settings of the plant's own controls: the interlock's standing time (60 s in place of 120 s saves 60 s); a threshold under 90 %. With issue 1 fixed the compressor no longer trips in the start, which was the reason for 90 % in place of 95 % [measured: review, 95 % tripped twice in U-300's own start].
- The program says "a compressor that stands asks for nothing". With the compressor on from the build this clause no longer blocks the fill.

### Issue 5. The column on the first oil (missing law, kind a)

- The engine marches no tray inventory. A column is: Start accepted, one START solve on the design's feed, a table applied 2 cycles later (`APPLY_TICKS`, 40 s), then each cycle splits what the feed account holds [read: code guide `column-operation.md`; `ColumnOperation.java:81-88`].
- A START refused because the feed island lacks compounds is asked again each cycle [read: `ColumnOperation.java:1682-1684`, `1384-1389`]. So a column can be started at the build. It comes up when the feed arrives. Boiling up and filling trays cost no time in this model.
- Side draws are ratios of the feed [read: `ColumnSolve.java:527`]. The fallback ladder covers the pumparound duties only [read: `ColumnSolve.java:368`, `385`, `550`]. A draw above its tray's liquid refuses the solve: draws at 50 % asked 1.05 of the diesel tray's liquid [measured: review P6].
- The first oil through R-502 is poorly converted (section 3, U-500). It makes little kerosene and diesel. The column then has no table until the conversion is up, and D-504 fills: it went to 98 % [measured: review P6].
- Fix: a draw is cut to what its tray holds. In `ColumnSolve`, the ladder of `descend` also lowers the side draws, with a notice, as it lowers the pumparounds. Physics: a draw tray cannot give more liquid than arrives on it.
- Removes: `COLUMN_START_DRAWS` 0.4 and the two `columnSets` steps.
- Owner's choice: this adds a rule to the solve. The other way is to accept that T-501 waits for the conversion, which breaks the 5 minutes for U-500.
- Effort medium. Risk: the ladder's cost, more solves on a refused start.

### Issue 6. A bed holds no heat (the owner's simplification)

- A zone's temperature follows the stream in one cycle [read: code guide `trickle-bed.md:139`, `catalyst.md:141`]. On a loss of recycle 476 °C read at once; a real R-401 of about 170 t would move about 0.04 K/s [read: review, second review].
- This is why oil came in halves, eighths and tenths, why U-400 has a hand table for its bypass, and why H-502 has a trip.
- Measured with the oil in one jump: U-400's beds 438, 420, 430, 421 °C [measured: review, fault 45]; U-500's charge fell from 316 to 226 °C and D-502 went to 27 ppm of nitrogen [measured: review P6].
- What an overshoot costs in this model: every support's limit is 773.15 K, 500 °C [read: `catalyst_supports/*.json`, `largest_kelvin`]. Under it nothing sinters [read: `Wear.java:129-135`]. The measured peaks are under it. The rest is coke at a higher rate for some minutes.
- U-400's loop: E-401 is 3 to 5 times oversized, so the exchanger and the exothermic bed form a loop of gain above 1, and with no heat held it turns once a cycle [read: review, fault 45, "law kept"].
- Options:
  - A. Keep the model. Oil comes at its full set when the interlock lets it. The bypass's loop and the quench loops are on from the build (fault 48 lets a loop take over where its valve stands). Accept the transient. Recommended first, with a run to see the peaks.
  - B. A light bed: one solid temperature a zone, 8 bytes each (`ReactorMemoryTest` has 280 bytes left of 32,768 [read: summary]). With real mass R-301 needs 11.3 GJ, 3,549 s at H-301's 3.18 MW; R-401 60.4 GJ, 11,741 s at 5.14 MW [computed]. That breaks the 5 minutes by 3 to 10 times. Only a mass scaled down (a time constant near 100 s) fits. A simplification the physics does not force: the owner's choice.
  - C. A right-sized E-401. The sizer has no smaller shell [read: review]. Plant design.
- Not allowed: a ramp block that steps the oil as the list did.

### Issue 7. Hand limits that guard nothing a start can lose (kind f)

- **230 °C on gas** (`GAS_LIMIT` 503.15 K). It is `Wear.SULFIDING_KELVIN`. Above it, in gas with no hydrogen sulfide, the sulfided share falls with 1,000 h [read: `Wear.java:27-29`, `148-153`]. A start of 1,200 s is 5.8 catalyst hours at 17.5 times: 0.58 % of the sulfide, and it comes back with 10 h once oil flows. [computed] The limit goes; H-502 fires to its running set from the build.
- **5 ppm of nitrogen, the START-UP OIL line, the tenths of oil.** Nitrogen is a term of the cracking rate, 1/(1 + K N), on the oil in the bed [read: `Reaction.java:260`]. Nothing is kept on the catalyst. Poor oil lowers the conversion while it lasts. The waits go. The line may stay as a route a player can use.
- **Hot gas swept out.** A drum filled from empty reads 140 °C (D-301) and 244 °C (D-501) [measured: review]. It only lowers the compressor's mass flow for a time. Goes with issue 1.
- **Wash water, steam, fuel, heater sets, coolers' sets, the purifier's set, catalyst, level loops, cascades.** Settings. At the build. A heater whose stream stands asks nothing ("fire follows flow" [read: code guide `runtime-units.md:93`]). Steam into empty D-405 costs 1.08 kg/s of steam until the oil comes [computed: 60 mol/s].

### Issue 8. The column test world: utilities before crude (kinds b and d)

- Today the crude waits for the utilities: utilities at t = 4,819 to 4,901, done at 10,417 to 10,598 ticks [measured: `2026-12-10-test-world-utilities/TEST_WORLD_UTILITIES_REVIEW.md:552-554`].
- The column limits itself without water or steam: "the column takes no feed without both, COOLING_SHORT and rule A" [read: `ColumnTestWorld.java:321-345`]. So the wait guards nothing in the column.
- The circulation pump on an empty basin is a real hazard. A dry pump seizes after 40 process minutes [read: `Wear.java:31`]. A basin fill of 627 s uses 26 % of that [computed; fill measured: `FILL_UNCAPPED_REVIEW.md:93`]. A real pump has a low level stop.
- Fix: a permissive on the pump's drive from the basin's level, a small saved program that resets itself (Compare on the level, or the tower's LEVEL LOW alarm, to `DRIVE_RUN`). It replaces `BASIN_READY` and `circulate`.
- `holdCirculation` exists because a drive ran at its default full speed before its flow was set: 1,245 kg/s, σ 1.86, CAVITATION for 2,400 ticks [measured: same review, D19]. That is an order inside the build (settings before power), not a process step.

### Order to fix

1. Issue 1, both parts. With the purifier's stock (the coordinator's own work) it frees all three gas loops.
2. Issue 2a to 2d. Then every control can be on at the build.
3. Remove the sequences. Build with every running set and control on. Keep a watch that only reads. Run the three units once and read the peaks and times.
4. Issue 5, if the run shows T-501 without a table (expected for U-500).
5. Issues 3 and 4: the sizes and settings for the 5 minutes.
6. Issue 6 option B or C only if the run of step 3 shows a peak above 500 °C or a loop that does not settle.
7. Issue 8 and the column test world's two halves side by side.

## 3. The budget of 1,200 process seconds

All [computed] unless marked. Line and exchanger fills are not in the sums (not computed). The wall-clock cost of first solves is not in them either.

### U-300 (with its stripper T-301). Today 21,662 ticks, 4,332 s [measured: review]

| Part | What sets it | s |
|---|---|---|
| Hydrogen loop to 90 % | 66 kg of gas; the make-up program's settling time, 127 s | 302 |
| Interlock | 120 s of standing hydrogen | 120 |
| R-301's first oil | table solve, applied 2 cycles later | 40 |
| D-301 to 50 % | 9.42 m³ at 0.0336 m³/s | 280 |
| D-302 to 50 % | 9.42 m³ | 280 |
| T-301 | START solve, applied 2 cycles later; no tray inventory | 40 to 60 |
| Sum | | 1,060 to 1,080 |

- Warming: H-301 gives 3.18 MW [read: `HydroUnit.SIZED`; the plan says 3.9], 52 K on 61 kW/K of oil. The feed and effluent exchanger closes the rest in 3 to 5 passes of about 60 s. It runs beside the drum fills. Nothing holds heat, so no warm-up time is owed.
- Verdict: at the limit, no margin. With both drums at 25 % (3.69 m³, 110 s each): about 720 s.

### U-400. Today 30,382 ticks, 6,076 s [measured: review]

| Part | What sets it | s |
|---|---|---|
| Hydrogen loop to 90 % | 867 kg; settling time 185 s | 360 |
| Interlock | | 120 |
| R-401's first oil | | 40 |
| D-401 to 50 % | 12.57 m³ at 0.0366 m³/s | 344 |
| D-403 to 50 % | 11.0 m³ | 301 |
| D-405 to 50 % | 11.0 m³; fuel oil leaves after it | 301 |
| Sum to the fuel oil | | 1,466 |
| D-406 to 35 % | 4.90 m³ at 0.00469 m³/s, after D-405 gets oil | +1,045 |

- Oil on the reactor and the loop running: about 520 s. That part meets the limit.
- Every product flowing: no. The three oil drums in series take 946 s. D-406 cannot fill in time at any start.
- With the three at 25 % (4.9, 4.3 and 5.5 m³): 403 s, sum about 920 s. D-406 needs a drum of about 2.8 m³ or a set near 10 % (0.82 m³, 175 s).
- Warming: H-401 gives 5.14 MW [read: `HydroResidueUnit`; the plan says 6.5], 64 K on 80 kW/K.

### U-500 with T-501. Today 45,008 ticks, 9,002 s [measured: review]

| Part | What sets it | s |
|---|---|---|
| Cracking loop, then treating loop to 90 % | about 400 kg at the cap 2.68 kg/s, then 432 kg on the law (120 s) | 150 + 187 |
| Interlock on P-501 | | 120 |
| R-501's first oil | | 40 |
| D-501 to 25 % | 11.06 m³ of a 56.5 m³ drum | 326 |
| D-502 to 25 % | 4.30 m³; P-502 on its level | 129 |
| R-502's first oil | | 40 |
| D-503 to 50 % | 11.0 m³ | 329 |
| D-504 to 50 % | 9.42 m³; the column's feed | 282 |
| T-501 | START solve of 30 stages and 2 draws, applied 2 cycles later | 40 to 60 |
| Sum | | 1,640 to 1,660 |

- Verdict: 39 % over. The four drums in series take 1,066 s alone.
- With about a minute in each (2.94, 2.07, 2.07, 2.68 m³): 291 s, sum about 890 s.
- The first oil is poor. The cold recycle gas mixes with the oil: 198 °C, and H-501's 3.78 MW add 39 K on 97 kW/K. The exchanger then closes the gap by its effectiveness each pass, 3 to 5 passes. So the first 200 to 300 s of oil, 5 to 8 t, are poorly treated. They are most of D-501's first 8.9 t.
- The nitrogen in D-502 then falls with 1,000 to 1,280 s an e-fold [measured: review, 5,000 to 6,400 ticks]. From 27 to 5 ppm takes 1.7 e-folds, 1,700 to 2,200 s. R-502's conversion is low for that time. So within 1,200 s T-501 runs on poor oil or not at all: issue 5.
- H-502 8.76 MW and H-503 12.43 MW fire when their streams flow. Neither sets the time.

### The column test world

- No limit was stated. Today about 10,500 ticks, 8.75 minutes.
- Its largest inventories: the tower's basin, 384 m³, 627 s [measured]; the desalter's fill, about 4,300 ticks, 860 s [read: `ColumnTestWorld.java:343-344`]; the boilers' drums to 5.2 bar (not computed).
- Side by side these give about 1,000 to 1,200 s. So 6,000 ticks is reachable, with no margin, only if the crude opens while the utilities come up (issue 8). One after the other it cannot be under about 9,000 ticks.
- The vacuum unit takes the crude's residue, so it follows the crude column's first bottoms. Its time was not computed.

### Real time

- A first oil solve took 45 s, then 26 s, then 8 s of wall time after faults 55 and 58 [measured: review]. In a game the ticks do not wait for a solve [read: `ColumnTestWorld.java:344`], so an island that solves for 8 s falls 160 ticks behind.
- With every island filling at once there are more first solves in the same minute. Their sum was not measured.

## 4. The sequences, step by step

Kinds: a engine or equipment fault or missing law; b a protection the real machine has; c a control law that fails on a cold or empty plant; d an order the process needs; e plant design; f nothing, the step goes. "Build" means a wait for the engine to register what was placed; it is not a process step and stays inside the builder.

### 4.1 U-300, `HydroDieselRig.steps()`

| Step | What it guards | Kind | Fix |
|---|---|---|---|
| Valves, meters, cables, power stand (`ready`) | The engine's commit of placed devices | build | Stays in the builder |
| Joined; boundaries, cooler 45 °C, purifier 46 bar, catalyst, level loops | Nothing; settings | f | At the build |
| Loop filled, `FILLING` 0.6 kg/s, to 95 % of 47 bar | The compressor and purifier on an empty loop | a | Issue 1; make-up program on from the build (issue 4). Goes |
| Hot gas swept out, drum under 55 °C | The compressor's mass flow on hot gas | f | Goes with issue 1 |
| Wash water on | Nothing; the boot's loop drains it | f | At the build |
| K-301 on its flow, 0.1547 m³/s | Starved suction: 1,200 rpm, 709 kW, trip [measured: P4r] | a | Issue 1. Drive on at the build |
| Beds on gas under 230 °C; make-up program on | 0.58 % of the sulfide a start [computed] | f | Goes. Program on at the build |
| `hydrogenBeforeOil` | Oil on a bed without hydrogen: coke | d | The saved interlock, armed at the build |
| Half the oil, `START_SHARE` 0.5 | The temperature step of a bed with no heat; the heater's 52 K | c | Goes. Full set; the interlock holds the pump (issue 6 A) |
| H-301 at 335 °C, fuel on, wait 10 K | Nothing: fire follows flow | f | Set and fuel at the build |
| All of the oil | As "half the oil" | c | Goes |
| Oil in D-302 at 35 %; `complete`, column drives | A column that empties its feed drum | a | Issue 2a. The checks are build |
| `tools.start()`, wait past and fed | Nothing in the engine: a START is asked again | f | Start at the build |
| `feedLevels(true)` | The loop refuses before feed data | a | Issue 2a. On at the build |
| Levels at sets; sulfur under 10 ppm twice | Observations | f | A watch that reads, no step |

### 4.2 U-400, `HydroResidueRig.steps()` and `loopSteps()`

| Step | What it guards | Kind | Fix |
|---|---|---|---|
| Fit, join, coolers, purifier 137 bar, catalyst, loops | Settings | build, f | At the build |
| Loop filled, `FILLING` 4 kg/s | As U-300 | a | Issue 1, issue 4. Goes |
| Hot gas swept out; purifier's product line at pressure | Compressor and purifier | a, f | Issue 1; the stock (coordinator). Goes |
| Wash water on | Nothing | f | At the build |
| K-401 on its flow, 0.1980 m³/s | Starved suction | a | Issue 1 |
| Beds on gas under 230 °C; hydrogen nozzle at flow | Sulfide, 0.58 % | f | Goes |
| Half the oil, interlock | Bed temperature step | c, d | Interlock at the build; full set |
| H-401 at its inlet set, fuel; bypass by hand at 10 kg/s | Fault 45: exchanger and bed, gain above 1, no heat held | c, e | Loop on from the build (issue 6 A). Risk of overshoot, not settled |
| Oil in eighths with `HAND_BYPASS` 10 to 24.6 kg/s, 600 ticks each | The same | c | Goes. Issue 6 |
| `cascades(true)`, settling 24,000 ticks | Fault 48, built: a loop takes over where its valve stands | f | On at the build |
| Oil in D-405 at 35 % | Steam into an empty drum (fault 21, built) | f | Steam on at the build; 1.08 kg/s wasted until oil comes |
| Steam to D-405; D-406 at 35 % | P-402 on an empty drum | b, d | P-402's level loop on from the build; it orders no duty under the set. Dry wear at the lowest speed not checked [candidate] |
| H-401 plus `FIRST_COKE` 6 K; P-402 on; `driveLevels(true)` | An operating set for a fresh catalyst | f | A set at the build; raising it later is the player's job (the plan's choice) |

Hand values: `WARM_HYDROGEN` 4 and 8 K are heater sets, at the build. `COLD_LEVEL` 10 % is design and stays.

### 4.3 U-500, `HydroCrackerRig.steps()` and `treatingSteps()`

| Step | What it guards | Kind | Fix |
|---|---|---|---|
| Fit, join, catalyst, loops, heat valves wide, `arm(false)` | Settings; the trip held off | build, f | At the build; the trip see below |
| Cracking loop filled, `FILLING` 3 kg/s; treating loop from its surplus | Compressors on empty loops. The order of the loops is in the pressure valves | a | Issue 1, issue 4. Goes |
| Wash waters on | Nothing. E-505's shut leg held 2.4 t of water [measured: P6] | f | At the build; with every valve on its loop no leg stands shut [candidate] |
| K-502, then K-501, on their flows | 45 bar, 1,257 kW, NO POWER, twice a held network [measured: coordinator] | a | Issue 1 |
| Hot gas swept out of D-501 | Compressor's mass flow | f | Goes |
| Beds on gas under 230 °C, H-502 at 220 °C | Sulfide, 0.58 % | f | Goes. H-502 at 460 °C from the build |
| `hydrogenBeforeOil` on R-501; the Java `interlock()` round every step | Oil without hydrogen | d | Saved interlock on P-501 (issue 2b) |
| Half the gas oil | Charge fell to 226 °C in one jump [measured] | c | Goes. First oil is poor for 200 to 300 s; accepted, or issue 6 |
| H-501 at its set; `cascades(true)` | Nothing | f | At the build |
| Oil in D-502 at 20 % for P-502 | P-502 dry | b, d | P-502's level loop on from the build |
| START-UP OIL line wide; wait nitrogen under 5 ppm and warm | R-502's conversion; nothing kept on the catalyst | f | Goes. The line stays as a hand route |
| `hydrogenBeforeOil` on R-502; half the oil | Oil without hydrogen; temperature step | d, c | Saved interlock on P-502; full set |
| H-502 at 460 °C | Nothing | f | At the build |
| Oil in D-504 at 35 %; `complete`, drives | Column empties its drum | a | Issue 2a |
| T-501: feed 0.35, draws 0.4, Start, H-503 at 350 °C | D-504 emptied; draws above the tray's liquid | a | Issues 2a and 5. Start and full sets at the build |
| `feedLevels(true)`; `columnSets(1, .4)` | As above | a | Goes |
| Oil in tenths, each waiting level, charge temperature, nitrogen | Bed temperature; conversion | c, f | Goes |
| H-502's trip armed last, `TRIP_SHARE` 0.4 | Latched: armed early it never lets the unit start | d | Self-resetting permissive on the fuel valve, at the build (issue 2c) |
| `columnSets(1, 1)`; levels at sets | Draws; observation | a, f | Issue 5; a watch |

`TREATED_LEVEL` 25 % is design (it shortens the nitrogen's flush) and stays; see issue 3 for lower.

### 4.4 Column test world, crude unit: `ColumnTestWorld.Start`, `CrudeUnitPlant.Rig`

| Step | What it guards | Kind | Fix |
|---|---|---|---|
| VALVES, SETTLE (20 ticks), CHECK (`complete`) | The engine's commit; every nozzle joined | build | Stays in the builder |
| UTILITIES: drums set to 5.2 bar | A setting | f | At the build |
| `holdCirculation`: drive stopped, flow set first | Run-out at 1,245 kg/s before the set [measured: D19] | f | Settings before power, inside the builder |
| `circulate` at basin 0.9 | A pump on an empty basin: 26 % of its dry life a fill | b, d | A low level permissive on the pump's drive (issue 8) |
| Wait loop at half flow, drums at pressure, no trip | Nothing in the column: it takes no feed without water and steam | f | Goes |
| DRIVE: cables, drives' links, `prepareColumnDrives` | Build | build | Stays |
| `holdCharge` | The supply pushes crude through a standing pump | f | Pump and supply both on at the build |
| `light`: heaters at design sets | A built heater fires at 300 °C | f | Sets at the build |
| `start`, `openCrude` | The order | f | At the build |
| FUEL | "An empty coil's island has nothing to solve" | f | A wait. Goes |
| FILL: desalter full, no gas | The desalter's own pressure valve keeps its outlet shut [read: `ColumnTestWorld.java:336-338`] | f | A wait. Goes |
| WARM, 200 ticks | Nothing | f | Goes |
| FED: past, fed, filled, not cold | Cold crude carries 98.9 % of the wash water over | f | A watch. The water in the column's first feed is real; its effect not checked [candidate] |

### 4.5 Vacuum unit, `VacuumUnitPlant`

It runs the same steps through the same `Start`, after the crude [read: `ColumnTestWorld.java:321-345`]. Its own methods were not read. Expect the same result: settings at the build, waits go. It is fed by the crude column's bottoms, so it comes up after them by itself.

### 4.6 `ControlYard` and `ControlExamples`

- The phases COMMIT, FIT, PORTS, FACTS of `ControlExamples.Rig.step` are build [read: `ControlExamples.java:576-613`].
- `makeup`, `trip`, `cycle` (example 8's latch), the ratio and the cascade are control programs shown on purpose. They are not sequences.
- Two examples hold a start sequence in small: the program is written off and switched on later by `watch()` [read: `ControlExamples.java:462-472`, `827-844`].
  - Example 7, filter change-over: off until the supply runs at 98 % of its set flow. Reason in the code: "while the empty lines fill, P1 − P2 is the whole supply pressure, and the latch would change over at once" [read: `ControlExamples.java:785-787`]. Kind d. Fix: the permissive belongs in the program: the pressure difference counts only while the flow stands (a Compare on the flow and an And, or a Timer on the difference). Then the program is on from the build.
  - Example 6, override: off until the hot tank holds 35 %. No reason is written. [candidate: the Hold's search law learns on a valve that passes nothing.] Kind c if so. The guard of an override is there to hold the valve on an empty tank; it should be on from the build.

## 5. Everything on at once: what could go wrong, and what the code handles

| Hazard | Handled today | Left |
|---|---|---|
| Compressor on a starved suction | No | Issue 1 |
| Heater firing without flow | Yes: fire follows flow [read: `runtime-units.md:93`] | Nothing |
| Liquid into empty fittings | Yes: a fitting's fill is a mint booked at it; only a lighter fluid displaces what it holds (`e14e9d346`); no momentum in the model, 100 m/s cap | Nothing |
| First oil into hydrogen drums | Yes: faults 43, 55, 58 to 61 | Wall time of first solves |
| Steam into an empty drum | Yes: fault 21 | Nothing |
| Oil on a bed without hydrogen | Yes on U-300, U-400 (saved interlock); coke without hydrogen bounded (fault 49) | U-500: issue 2b |
| Bed runaway | Quench loops; nothing sinters under 500 °C; measured peaks 438 to 476 °C | U-400's bypass loop from cold: issue 6, needs a run |
| Column dry or flooded | The column's limits (feed short, cooling short, low steam), the closure trip to passing, START asked again | Issues 2a and 5 |
| Pump on a dry suction | A level loop orders no duty under its set | Dry wear at the lowest speed [candidate]; the tower's pump: issue 8 |
| Purifier on first gas | Stock of product (`48b2d711d`) | The coordinator's own work |
| Many cold networks at once | Each island fills by itself | Holds and wall time: not settled by reading |
| A latched trip armed at the build | No | Issue 2c |
| All motors drawing at once | Each store pays its own draw | With issue 1 no draw is above a rating |

## 6. Questions for the owner

1. Issue 1: on its driver's limit a frame keeps running and says CURRENT LIMITED (recommended), or it trips latched as a real one would?
2. Issue 1: a frame's top speed is its rated speed, as a pump's (option A of 2026-11-18)?
3. Issue 3: how are the hold-ups cut for the 5 minutes: lower level sets, smaller drums, or a level law that passes flow below its set? U-500 needs about one minute of oil a drum.
4. U-400: what counts as started? Oil on R-401 and the loop running take about 520 s. The fuel oil needs three drums in series. D-406 at 0.00469 m³/s cannot fill a 15.7 m³ drum in time.
5. Issue 5: may a side draw be cut to what its tray holds, as a pumparound's duty is cut today?
6. Issue 6: keep the bed without heat and accept the first transient (recommended first), or a light bed? A bed of real mass and the 5 minutes cannot both hold.
7. Is the first product off its specification acceptable (U-500's first oil, 27 ppm of nitrogen in D-502, low conversion for 1,700 to 2,200 s)? "Does not need to be stable" reads as yes.
8. Issue 4: the interlock's 120 s and 90 %, and the make-up's settling time, are the plant's settings. Shorter ones save 60 to 100 s and cost margin.
9. The column test world: 6,000 ticks only with crude and utilities side by side. Is that its limit too?

## 7. Not settled by reading

- Whether U-400's bypass loop holds from a cold start at the full oil. Needs one run.
- The wall time of the first solves with every island filling at once, and the cause of the two held networks in the K-501 run.
- Whether a column's Start at the build is accepted with every line empty (`complete`'s conditions), and a column with no cooling water at all.
- Whether a pump ordered to no duty wears dry at its lowest speed.
- The flow meter's sign rule (issue 2d) and the reason for example 6's late switch.
- Which stored references move with the driver's line on a frame.
- Why D-501 reads 244 °C after its fill, above 1.4 times the supply's 313 K. A real drum's steel would take most of that heat; whether a vessel's wall holds heat here was not read.
- The vacuum unit's own start methods.
- `test-worlds.md` still describes compressor steps of 1/32 (`compressorBehindPurifier`). The code uses `compressorOnFlow` at the whole flow. The code is right; the guide is stale.
