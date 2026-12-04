# Steam generation plan: review of the third revision

Status: review for the owner, 2026-12-04. It reviews `STEAM_GENERATION_PLAN.md` (third revision) against the code, the
project rules and the paper the owner supplied (Najibi, Müller-Steinhagen and Jamialahmadi 1997). Nothing was built or
run; the code was read, and the numbers were computed in `tmp/steam-research/calc/` (`kappa_review.py`,
`drum_cycle.py`, scratch). Labels are the plan's: [src], [tab], [calc], [cand], [code], [premise].

## Summary

1. **The cut is sound; three of its laws were not.** The desalter pattern carries a boiler: an outlet account is
   debited only by what its island booked, so untaken steam stays in the account [code]. But the plan's steam release
   law gave nothing from a steam rate of 0 and had no floor pressure. With the floor and the drum's set both at the
   delivery pressure plus 0.2 bar it never starts: firing 0, steam 0 [calc]. The plan now states the drum's closure,
   a release law with a floor, and the port's target (plan section 3.3).
2. **With the corrected laws the unit is stable at a 100-tick cycle** [calc on a toy model, not the mod's: a 5 t/h
   boiler, a 10 m³ drum, a 5 m³ header with an invented valve coefficient, steam-table values]:
   - a load step from 60 to 100 % is followed in the same cycle, the header's lowest pressure 9.87 of 10 bar;
   - a shut header stops the firing after one cycle; the drum peaks 0.5 bar above its set;
   - the horizon (1, 2 or 4 cycles) changes none of these;
   - a cold drum reaches its set after 75 cycles at full firing (25 process minutes).
3. **Less new code than the plan asked.** Four items of the plan are not needed, or exist:
   - probably no new heat law: a kettle's tube side already reads a pool as a bath, and a unit can answer a side's
     read [code]. That a bath answered by a unit is honoured is WP5's first read; the fallback is the plan's law;
   - no new valve source for the boiler: the desalter's nozzles carry the port valve [code];
   - no facts-schema bump: sections are appended inside schema 37 [code];
   - the overheating law is reached through `Integrity.unitBooked`, with one new argument [code].
4. **One package would not build as written:** the towers' two valves (T1 A). "Planned per slice, as the converter's"
   has no carrier on a nozzle of an island vessel [code]. Section 8a gives three mechanisms; the choice is an owner
   question (Q4). A MAKEUP basin nozzle also meets the tower's air-break rule: no flow into a tower but by its spray
   inlet [code].
5. **The premises.** Resolved by reading: P1, P2, P3, P4, P5, P6, P8. Partly: P7. The table after the summary has each.
   The main result is P2: water tags pass a dry junction with the steam and never pile up at a coil's inlet, so S3
   hides no mass error. S3 is a new rule, not a scaling of today's: a side that boils dry does not foul today [code].
6. **κ against the paper** [calc on src]:
   - κ 0.015 lays 5.5e-7 kg/m²s on the wall: 28 % of the feed's hardness, the rest sludge.
   - The paper measured 5e-6 to 2.6e-5 kg/m²s, 10 to 50 times more, with all 690 mg/L of hardness dissolved, a wall
     at 110 °C and about 210 kW/m². Its boiling zones kept 0.4 of the hardness their bubbles' water left behind.
   - Its kinetics at a drum's wall (188 °C) are 550 times faster than at 110 °C. Above 8 mg/L of dissolved hardness
     they exceed all the hardness the feed brings: the deposit is limited by supply, not by rate. This supports the
     form of S1 (a constant share, no kinetics).
   - The paper does not set the share. It allows from 3.5e-5 (dissolved calcium at saturation only) to 1. κ stays a
     calibration [cand].
   - The paper's deposit conducts better than the plan's (2705 kg/m³ × 1.942 W/mK against 2000 × 1). With it, even
     all the feed's hardness on the wall reaches FOULED only after 375 h, and 505 h needs κ 0.110. The code's own
     deposit (1200 × 1) needs κ 0.0078. One of the three goes to the owner (Q3).
7. **Owner questions raised** (plan section 7.4): Q1 steam credited at a fixed enthalpy, so the steam island
   certifies; Q2 a kettle whose header is shut; Q3 the deposit's properties and κ; Q4 the towers' valve mechanism;
   Q5 scale with no cleaning in this batch; Q6 the feed's other compounds. S1 to S4 and T1 are not settled here. S3's
   text now states today's value (0) and the resolved premise.
8. **Changed in the plan:** sections 0, 1.3, 2, 3.1 to 3.10, 4, 5, 6, 7.1 (S3's text), 7.3, 7.4 (new), 8, 8a (new:
   the detail per work package) and 10.

Not read: the client GUI code, the tutorial runtime beyond the `still_state` trigger, `StructureRegistration`'s
successor (the file is not at the guide's path), the simulator's unit classes. Their detail in section 8a is by the
code guide and is marked [premise] where a class or method was not opened.

## Premises

| # | Premise | Result | Evidence |
|---|---|---|---|
| P1 | An untaken steam account stays, and the credit rule can keep the steam in the drum | Resolved: yes. A generator's account is debited by exactly what its island booked; nothing else empties it. The desalter's own outlet law rests on the last credit, so the boiler states its own (account over two cycles) | `DesalterCut.java:466-473` (debit), `:350-365` (`give`), `:373-383` (`outletRate`), `:222-228` (`room`); `PassiveStepSolver.java:2155-2205` |
| P2 | Where water tags go when a passage's outlet holds no liquid | Resolved: they pass. A link carries tags in its donor's scope and phase split, so the inlet's liquid carries them into the outlet junction; a junction whose scope holds and moves nothing passes them with its total flow; a vessel keeps them (dry residue) | `TagTransport.java:155-166`, `:382-406`, `:586-606`; `PipeTransfer.java:44-48` |
| P3 | How a unit reaches the overheating law | Resolved: `Integrity.unitBooked` hands the unit's contents as a vessel node. M8 reads that node's temperature (T_sat), never a metal temperature, so one argument is added | `Integrity.java:139-141`, `:780-788`, `:927-929`; `CorrosionLaw.java:124-125`, `:158-166` |
| P4 | The counter of the tag pass's cost | Resolved: `SolverDiagnostics.tagPasses`, `tagFactorizations`, `tagSolves`. A water island with no tagged stock skips the pass today, so intake water takes every such island from 0 to one pass an interval | `SolverDiagnostics.java:130-132`; `TagTransport.java:339-345`, `:536` |
| P5 | How the prime mover's stack books its flue | Resolved: it books none. The fuel leaves at its void; `Releases` books the SO2 of the fuel's sulfur from that island's bookings; the stack is a display read (`PrimeMovers.Flue`) | `PrimeMovers.java:333-351`; `code-guide/pollution.md:87`, `:92` |
| P6 | Whether a port's pressure moves without a registration revision | Resolved: no. The port's state is compiled from the spec; a plan restates a generator at the node's own pressure; a control plan moves the cycle's set only | `DesalterCut.java:88-98`, `:150`; `PhysicalRegistry.java:189`, `:627`; `PassiveStepSolver.java:2166` |
| P7 | A fired coil or an exchanger side superheats steam | Partly: a heat law acts on the stream's own curve with no phase gate in its interface, and the exhaust coil superheats on it. The fired coil's own rules ("fire follows flow", its limit) were not read on a gas stream: WP5's test stands | `HeatLaw.java:11-16`; `PassiveStepSolver.java:2123-2124`; `ExhaustCoil.java:44-58` |
| P8 | What replaces `utilitySides` for a pumparound kettle | Resolved: nothing is found today. `utilitySides` returns registered heat sides outside the column whose partner is inside; a tube side with no such side "moves no heat". The unit must answer the column's debt (section 8a, WP6) | `FluidWorldAuthority.java:1608-1612`; `ColumnOperation.java:2088-2110`, `:115`, `:2082` |

## κ and the paper in numbers

Source: Najibi, S.H., Müller-Steinhagen, H., Jamialahmadi, M., J. Heat Transfer 119 (1997) 767–775. Every line is
[src] for the paper's values and [calc] (`kappa_review.py`) for the rest.

| Quantity | Value |
|---|---|
| The paper's range | velocity 0.6 to 1.8 m/s; bulk 80 °C; surface 105 to 120 °C; calcium 0.0035 to 0.0075 mol/L; pH 7.2 to 7.7; runs to 10 h |
| The paper's model | deposit = NBF · K_r (1.5 C − C*)² + (1 − NBF) · n_fc; K_r = 9.8e11 exp(−122150 / RT) m⁴/(kg s); C in kg/m³ as CaCO3; n_fc diffusion and reaction in series; deposit 2705 kg/m³, 1.942 W/mK |
| The model on its run 172 (111.8 °C, 0.0069 mol/L) | 1.17e-5 kg/m²s, 2.2e-6 m²K/kJ; the paper's figure 13 shows 1e-6 to 5e-6 |
| Measured rates | 1e-9 to 5e-9 m²K/W per s: 5e-6 to 2.6e-5 kg/m²s |
| The boiling zones' share on that run | 0.41 of the hardness the bubbles' water left (heat flux about 210 kW/m², boiling fraction 8.9 %) |
| The plan's default boiler | blowdown 3.81 %; drum hardness 2152 mg/kg; 58.8 m² per kg/s of steam; deposit 5.5e-7 kg/m²s; FOULED after 506 h; 28 % of the feed's hardness on the wall |
| All the feed's hardness on the wall | 1.94e-6 kg/m²s: FOULED after 143 h (the plan's deposit), 375 h (the paper's) |
| K_r at the drum's wall, 188 °C | 0.0143 m⁴/(kg s), 548 times its value at 111.8 °C; 70 K above the paper's surfaces |
| Dissolved hardness at which the kinetics give the plan's deposit | 4.4 mg/L, 10 times saturation, 0.23 % of the drum's hardness |
| Dissolved hardness above which the kinetics exceed the whole supply | 8.0 mg/L |
| Dissolved calcium at saturation only (S1 read strictly) | 1.3e-9 kg/m²s: κ 3.5e-5, FOULED after 219 000 h |
| κ for 505 h by the deposit's properties | 0.0078 (the code's 1200 × 1), 0.015 (the plan's 2000 × 1), 0.110 (the paper's 2705 × 1.942) |

Validity. The paper's surfaces are 105 to 120 °C under subcooled flow boiling at 0.6 to 1.8 m/s, its hardness is all
dissolved, and its runs last hours. A drum boils saturated at 180 to 204 °C in a pool, most of its hardness is
sludge, and it runs hundreds of hours. Two things carry over: the deposit grows linearly, with no removal; and at a
boiler's wall temperature the rate law is not the limit. The value of the share does not carry over. Saturation above
90 °C extrapolates Plummer and Busenberg's fit.

Proposal. Keep S1's form: deposit = κ H per kg of steam, no kinetics. State κ's anchor as the share of the feed's
hardness that scales the wall (28 % at the default). Take the deposit's properties from one place (Q3).

## Findings

Severity: **blocker** (the package would not build, or a law is undetermined), **important** (a wrong code fact, a
conservation or format gap, a missing case), **minor**.

| # | Severity | Plan section | What is wrong or missing | Evidence | Proposed fix (in the plan unless stated) |
|---|---|---|---|---|---|
| F1 | blocker | 3.3 steam release | The release "tops the account up to two cycles at the drum's present steam rate": from a rate of 0 it gives 0 (a start, or after a shut header). No floor is stated, so a drum below the delivery pressure would give steam at the port's higher pressure. With floor and set both at delivery + 0.2 bar: firing 0, steam 0 for 240 cycles | `drum_cycle.py` row 1 [calc]; the desalter credits whatever its law draws (`DesalterOperation.java:424-445`) | Release law in 3.3: top the account up to two cycles of the unit's capacity; never take the drum below its floor; a fired drum's floor is the delivery pressure, a kettle's is its set; the port asks the account over two cycles |
| F2 | blocker | 3.3 cycle step 3 | "Close the drum at saturation ... steam made" states no closure, and steam made is no state. One cycle of rated steam (29 kg at 5 t/h) is more than the vapour the drum holds (about 17 kg in 3.2 m³ at 10 bar), so a release bounded by the vapour present caps the boiler near 60 % | `drum_cycle.py`, first form [calc] | Closure in 3.3: pressure from water mass, energy and volume by bisection on the table; the release by the energy balance (the drum flashes) |
| F3 | blocker | 3.8, T1 A, WP7 | "Planned mass valves per slice, as the converter's": a converter's valve is carried by its own fixed port node and planned by a `PortPlan` keyed by that node; a plan finds its valve on the run out of its node, or into a void. A basin is no fixed node; two valves on one basin cannot be named. The blanketing valve is planned inside the interval solver, which section 9 rules out | `PhysicalFluidTopology.java:167-170`; `PassiveStepSolver.java:2155-2205`; `FlowControl.java:329-343`; `code-guide/process-control.md` (blanketing valve) | Section 8a WP7: three mechanisms, the first read that chooses; owner question Q4 |
| F31 | blocker | 3.8, T1 A, WP7 | A MAKEUP nozzle on the basin: flow into a tower by any port but its spray inlet is a forbidden direction, under every mechanism of F3 | `PassiveStepSolver.java:2512-2521`; `code-guide/cooling-towers.md:31` | 3.8 and WP7's first read: MAKEUP as a spray-class inlet whose water passes the fill, or a change of that rule (a solver file); T1 B needs neither. With Q4 |
| F4 | important | 0.6, 3.4, 4 | "One new heat law, the reverse of the exhaust coil's, booked as the side's HEAT boundary". `HeatLaw` is sealed with five laws, so a sixth needs a checkpoint tag and solver wiring. It is not needed: a kettle's tube side reads a pool partner as `Bath(temperature, film)`, and `Ports.heatRead` lets a unit answer a side's read, as a running column does | `HeatLaw.java:11`; `ExchangerRelay.java:62-70`, `:100-102`, `:174-196`; `IslandCoordinator.java:305`; `ColumnOperation.java:2094`. Not read: that a bath answered by a unit is honoured; the column's answer carries a bound and no partner (`ExchangerRelay.java:180-186`) | 3.4: the tube side stays a `HeatSide`; the unit answers its read with a bath (T_sat, film with the scale); the heat reaches the unit as the exchanger's heat in transit. [premise] WP5 reads `ExchangerCoupling` and `PassiveStepSolver.couple` first; the fallback is the plan's law with a heat tag in state 57 |
| F5 | important | 3.3 nozzle table, 3.10 | `BOILER_FEED` and `BOILER_FUEL` as new planned valve sources. The desalter's nozzles carry `ControlValve.port()`, planned through `PortPlan`; a new `ValveSource` touches the device checks and the checkpoint for nothing | `PhysicalRegistry.java:136-143`; `PhysicalFluidTopology.java:722`; `DesalterCut.java:341`; `PhysicalFluidTopology.java:138-183` | Port valves on all four nozzles; "the new valve sources in the checkpoint" removed for the boiler |
| F6 | important | 3.10 | "One facts-schema bump". Before the release, sections and fields are appended inside schema 37 with no new number (`DesalterFacts`, `BufferFacts`, the desalter's seven spec fields). The numbers the batch takes: state 57, protocol `icheme-34`, shape fields 20. `FORMATS.md` line 72 still says the next protocol is `icheme-33`, which the code holds | `FORMATS.md:15`, `:13`, `:19`, `:72`; `FactsSection.java:25`; `FluidCheckpointCodec.java:148`; `NetworkProtocol.java:59`; `EquipmentShapeCompatTest.java:737`; `COLLABORATION.md:44-49`; `rules/saves.md` | 3.10 rewritten; the reservation commit on `main` before the first code commit; a corpus image per facts and shape change |
| F7 | important | 3.3 overheating | The premise is resolved (P3), and the resolution changes the design: M8 reads the node's temperature, which for a unit is T_sat (180 °C), far under carbon steel's 540 °C. The metal temperature never reaches the law | `Integrity.java:139-141`, `:927-929`; `CorrosionLaw.java:158-166`; `Metallurgy.java:32` | `unitBooked` takes the unit's metal temperature (0 for none); the wall's inside rate is the larger of the digest's and `CorrosionLaw.overheating(metal, T_m)`. [premise] the `State` a unit hands with no flash on the server thread (8a, WP3 step 7) |
| F8 | important | 3.3, 5 | A kettle whose header takes less: the drum rises until T_sat nears the tube stream, 86 bar on a 300 °C stream, with an alarm only. No design pressure bounds it, the batch has no relief, and the table must reach that pressure | plan 1.4 [tab]; the owner's limit (no relief in this batch) | Owner question Q2, with two options |
| F9 | important | 3.3 pressures, 3.9 | A shut header leaves one cycle of firing in the drum: 0.5 bar above the set for the 5 t/h drum. `BOILER_PRESSURE` "within the design pressure" lets the set stand at the design pressure, so every load rejection raises DRUM_PRESSURE_HIGH | `drum_cycle.py` [calc]: peaks 10.70, 11.01, 11.53 bar at sets 10.2, 10.5, 11.0 | The set's range ends at 0.9 of the design pressure [cand] |
| F10 | important | 3.6 | "Design pressure LP or MP" (450 and 1700 kPa). With the set at least 0.2 bar above the delivery and under the design pressure, an MP boiler cannot deliver MP steam at 17 bar | `MachineDuty.java:56` | Design pressures 6 and 20 bar [cand]: LP and MP delivery with the set at 0.9 of the design pressure |
| F11 | important | 3.1 | TDS = hardness + dissolved salts + `salt`: the `salt` tag counts kg of chlorine (0.035453 kg/mol), not NaCl. The two records also need the catalog's required fields (`maximum_per_kg_carrier` in (0, 1], `revision`, `source`, `molar_mass_kg_per_mol`) | `materials/solutes/salt.json`; `TagKind.java:108`; `MaterialCatalog.java:1632` | `salt` times 1.648 (58.44 / 35.453) in the TDS; the fields listed in 3.1 |
| F12 | important | 3.7 S3 | (a) Today a side whose hotter end holds no liquid water has an end value of 0, so S3 moves the exhaust coil's water side from 0 to the cap: a new rule. (b) The hardness cannot be read at the hotter end (no liquid): read the colder end, which `Integrity` already digests. (c) The premise is resolved (P2): no pile-up, no tag mass error; the hardness rides the steam to the next vessel | `FoulingLaw.java:70-71`; `CorrosionDigest.java:8` (`wet`: a free aqueous liquid); `Integrity.java:927`, `:946-948`, `:971`; P2's lines | 3.7 rewritten; S3's row in 7.1 states today's value and the resolved premise. The recommendation stays the owner's |
| F13 | important | 3.3 step 4 | "A `DEPOSIT` booking, exact": tag bookings are an interval result's (`tagBoundaries`); a unit has none. The world's totals count a unit's `holdings()` | `DesalterCut.java:441-447`; `DesalterUnit.java:74-75` | The scale is a holding of the unit: kg of the `hardness` tag on the wall, counted in the world's tag totals, so nothing leaves the ledger until a cleaning. [premise] the ledger's door for a unit's tag removal: WP3 reads `WorldTopologyLedger.removeDesalter` |
| F14 | important | 1.3, 3.3 scale | Three deposits: the plan's 2000 kg/m³ × 1 W/mK, the code's `DEPOSIT_DENSITY` 1200 × `DEPOSIT_CONDUCTIVITY` 1, the paper's 2705 × 1.942. One 5e-5 step is 0.10, 0.06 or 0.26 kg/m² | `FoulingLaw.java:58-60`, `:108-116`; paper table 3 [src] | Owner question Q3 with κ for each |
| F15 | important | 3.3 blowdown, 3.8 | The blowdown law needs the feed's TDS and the steam rate. A tower whose makeup comes by the common inlet knows neither. An untaken blowdown account is not bounded: the desalter's brine keeps crediting under BRINE HELD | `DesalterOperation.java:384-394` | One law for both: `InventoryControl.target` on the dissolved-tag inventory (kg), divided by the TDS; the same steady state `S f / (b − f)`; no start-up clamp needed; the blowdown credit stops at two cycles of `B_max` in its account |
| F16 | important | 3.3 level | The feed target on an empty drum is the level's volume over the horizon: 6.8 m³ in 40 s, 150 kg/s for a 5 t/h boiler. Its valve cannot regulate there | `InventoryControl.java:46-52`; [calc] | The feed target is at most twice the rated steam [cand]: the 5 t/h drum fills in about 40 process minutes |
| F17 | important | 3.3, 3.10 | Where the set points live. The desalter's are spec fields appended after the record's optional mark, and its control plans are an interface on the cut | `FluidDeviceSpec.java:41`, `:62`; `FORMATS.md:15`; `DesalterCut.java:145-160` | The boiler's facts on the spec (delivery, set, TDS target, firing limit, its design values); `BoilerCut.Plans` for the three handles |
| F18 | important | 3.3 identification | How a boiler is a unit at compile is not stated. The desalter is `cut(r)`: a vessel with grids. Its port identities fill `[BASE, BASE/2)` with four slots a device; `port(node)` and `cut(r)` are tested at 13 sites of `PhysicalRegistry` and `PhysicalFluidTopology` | `DesalterCut.java:55-76`; `PhysicalRegistry.java:138`, `:189`, `:204`, `:213`, `:560`, `:610`, `:627`, `:670`, `:716`; `PhysicalFluidTopology.java:531-547`, `:708-727`, `:791-793`, `:823` | Section 8a WP3 step 1: a code move first (one port identity for both units, each cut's loops serving only its own units, references exact), then `BoilerCut.cut` |
| F19 | important | 6 certificates | The steam port is stated by enthalpy; a generator stands only within `ENTHALPY_DEADBAND` (about 0.05 J/mol). h_g moves 3.3 kJ/kg per bar at 10 bar, so every cycle with a moving drum restates the generator (a PH flash) and ends the steam island's certificate | `PassiveStepSolver.java:2166-2181`, `:2213-2218`; [tab] | Owner question Q1: credit the steam at the floor pressure's h_g, a constant; the difference (0.12 % of h_g per bar) stays in the drum |
| F20 | important | 3.2, WP1 | The intake's contents must not go into `FluidDeviceSpec.water()`, which other callers share; a spec already has a `contents` field, so no format changes. Every island on intake water then runs the tag pass (P4) | `FluidDeviceSpec.java:24`, `:169-171`; `Placement.java:125-135`; P4's lines | WP1 in 8a: contents on the intake's registration only; the counters read before and after |
| F21 | important | 3.5, WP6 | The pumparound kettle's path is named but not stated (P8) | P8's lines | Section 8a WP6: the unit reads the column's debt at its cycle, takes at most what its ceiling allows, and books the take as an owe |
| F22 | important | 3.3 removal | The cleaning batch is on hold and the heat page's Clean was removed (`icheme-29`), so scale never leaves. The metal passes 540 °C at R 0.0016 m²K/W, about 1600 process hours at the default | `FORMATS.md:72`; [calc] | Owner question Q5 |
| F23 | important | 3.3, 3.6 fuel | A unit's burnt fuel and its flue. The still's rule: the fuel's heating value is on no energy account; the void books the fuel's mass and fluid energy. `Releases` knows burners' voids, not a unit's port | `code-guide/runtime-units.md:74`; `code-guide/pollution.md:87` | Section 8a WP4: the fuel port is a void with an account the cycle destroys; [premise] the ledger's door for a destroyed account and `Releases`' source list: WP4 reads both first |
| F24 | minor | 3.3 | A feed that carries other compounds than water (blanket gas, oil): the drum's model is water's | — | Owner question Q6; proposal: they pass to the steam account in the same cycle, with a notice |
| F25 | minor | 1.4, 3.3 | "The throttled steam is superheated": 0.2 bar gives 0.26 K at 10 bar. Only a drum well above its delivery pressure superheats by a throttle | [tab]: h_g 2777.1 at 10 bar, 2783.8 at 12 bar | Text in 3.3 |
| F26 | minor | 3.3 | Start-up and shutdown are not stated: a cold drum stands under the atmosphere (3.2 kPa at 25 °C, no air in the model); the level swells 11 % from cold; no heat loss, so a drum with its firing off keeps its pressure | `drum_cycle.py` run D [calc] | Stated in 3.3; the table spans from 273.16 K; no loss law (7.3, open to veto) |
| F27 | minor | 3.3 | Unpiped nozzles are not stated | `DesalterOperation.java:216-219` (a nozzle with no island is through) | Stated in 3.3, one line a nozzle |
| F28 | minor | 3.8 | A layout change updates `EquipmentLayoutGoldenTest`; a moved nozzle pipe block needs the owner's approval | `rules/saves.md` | WP7 in 8a: new nozzles on free cells only |
| F29 | minor | 8 | The order lets WP3 and WP7 run side by side on `PhysicalFluidTopology` and `PhysicalRegistry` (hot for both) | `COLLABORATION.md:20-40` | Order in section 8 |
| F30 | minor | 10 | The paper is listed as paywalled with no authors | the owner's copy | Source 7; the sulfate paper stays a check |
