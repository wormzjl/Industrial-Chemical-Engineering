# Hydroprocessing units in a reaction test world: plan

2026-12-23, on main 0.44.8 (`f0954ba31`), branch `claude/agitated-jepsen-92d960`. Status: approved by the owner on 2026-12-23,
in progress. Third form: six reviews of the first two forms found faults in the control loops, heaters, exchangers, gas balances and package
order. They are worked in here.

Owner's request: "add packed bed hydroprocessing (light-HDS, medium-HDS/HDM, heavy-HCK) to different cuts with appropriate
catalyst, reactor and process design to the test world gen, including reaction and separation. Do modular test first before
wiring it to the main world, start with reactor alone, then expand to the full process; fix any bug and performance issue
encountered on the way; plan first."

The owner changed the place on 2026-12-23: "these should be put into a new reaction test world and separated from the column test world".
So the three units get a world type of their own, and the column test world stays as it is. On approval: "keep all in the reactor test world (not 3
worlds)". **There is one new world type, and it holds all three units.** The review batches named below (`review-hydro-*`) are automated test
runs of one part each on the test server; none is a world type a player can pick.

Marks: **PROBE** = calculated for this plan with the mod's own laws on the test world's own cuts (nothing run in a game);
**READ** = seen in code; **LIT** = open literature; **EXPECTED** = my inference, to be proved in the step that names it. The sheets
themselves, with every set point, are in [HYDROPROCESSING_SHEETS.md](HYDROPROCESSING_SHEETS.md).

## 1. What gets built

A third world type, "IChemE reaction test", with three units, each complete from its feed pump to separated products. Their feeds are the column
test world's own cuts, held in generators.

| | U-300, light: diesel HDS | U-400, medium: residue HDM + HDS | U-500, heavy: vacuum gas oil HCK |
|---|---|---|---|
| Feed (PROBE) | the crude unit's diesel, 22.7 kg/s, 3,683 ppm S | the atmospheric residue the vacuum unit does not take, 32.0 kg/s: 2.31 % S, 66.5 ppm V, 24.9 ppm Ni, 6.6 % asphaltenes | light + heavy vacuum gas oil, 26.4 kg/s, 1.38 % S, 753 ppm N |
| Why this cut | the usual ULSD feed | the only cut group that holds metals | the usual hydrocracker feed |
| Reactor | R-301: 2.5 m, beds 3.5 + 6.5 m | R-401: 4.0 m, beds 7 + 4 + 3 + 7 m | R-501 treating: 3.5 m, beds 1 + 2 + 4 + 7 m; R-502 cracking: 3.0 m, 4 beds of 2.5 m |
| Catalyst, top to bottom | chelated Co-Mo | open-pore Ni-Mo guard, active HDM, 2 x bundled `residue_desulfurisation` | R-501 chelated Ni-Mo; R-502 Ni-W on alumina with 20 % zeolite Y |
| Outlet pressure | 50 bar | 150 bar | 135 bar; 145 bar |
| Oil inlet, fresh / 1,000 h | 335 °C / same | 304 / 332 °C | 310 / 341 °C; 340 °C with hydrogen at 460 / 480 °C |
| Gas to the reactor, quench included | 287 mol/s, 240 Nm³/m³ | 1,267 mol/s, 830 | 1,220 mol/s, 930; 1,880 mol/s, 1,430 |
| Space velocity (LIT) | 2.0 /h (1.5 to 3.5) | 0.47 (0.2 to 0.3) | 0.79 (0.6 to 1.5); 1.5 (1.0 to 1.4) |
| Result fresh / after 1,000 catalyst hours, loops closed (PROBE) | S 0.03 / 1.4 ppm | S removed 99 / 98 %, V 86 / 82 %, Ni 71 / 62 % (LIT 83 to 88 % of S and metals) | organic N to R-502 0.2 / 0.9 ppm; converted per pass 59 / 34 % (PG, whole sheet) |
| Largest rise in one bed, fresh / 1,000 h (PG) | 9 / 7 K | 52 / 47 K | 49 / 52 K; 8 / 5 K |
| Hydrogen, mol/s: make-up = reacted + dissolved + off gas + purge | 26.75 = 17 + 6.4 + 2.6 + 0.75 | 317 = 272 + 25 + 9.6 + 10 | 333 = 278 + 34 + 10 + 10.5 |
| The same at 1,000 h | 22.7 = 13 + 6.4 + 2.6 + 0.6 | 289 = 245 + 25.5 + 9.6 + 8.7 | 281 = 232 + 31.5 + 10 + 7.6 |
| Hydrogen sulfide in the separator's gas; in the gas to the reactor | 0.58 %; 5 ppm | 2.1 %; 16 ppm | 0.83 %; 57 ppm, R-502 230 ppm |

The design point is the coked catalyst: coke takes 35 to 45 % of the activity in the first 1,000 catalyst hours, about 14 h of play.
So U-400 and R-501 start cooler and the inlet is raised as the catalyst cokes, as real units do. On fresh catalyst at the 1,000 h
temperature U-400's first bed would rise 72 K and its second leave at 454 °C.

### Process of each unit

```
U-300  feed, 3 bar -> P-301 -> E-301 (effluent) -> H-301 fired -> R-301
       R-301 -> E-301 -> E-302 (hydrogen) -> E-303 (stripper feed) -> + wash water -> A-301, 45 °C -> D-301 cold HP separator, 47 bar
       D-301 gas -> X-301 purifier, product 46 bar -> K-301 -> + make-up -> E-302 -> R-301 (13 % as quench);  what X-301 leaves -> purge valve, holds 47 bar
       D-301 oil -> D-302, 7 bar -> E-303 -> T-301 steam stripper, 2 bar -> diesel 21.3, naphtha 1.4 kg/s ;  sour water out

U-400  feed, 1.5 bar -> P-401 -> E-401 -> H-401 fired -> R-401
       R-401 -> E-401 -> E-402 (hydrogen) -> D-401 hot HP separator, 147 bar, 325 to 330 °C
       D-401 gas -> + wash water -> A-401 -> D-402 cold HP separator, 145 bar -> X-401 purifier, product 144 bar -> K-401 -> + make-up -> E-402 -> R-401 (two thirds as quench)
       D-401 oil -> D-403, 6 bar ; D-402 oil -> D-404, 6 bar ; each let down by its own valve, + steam -> D-405 steam flash, 1.6 bar -> low-sulfur fuel oil 27.6 kg/s
       D-403 gas + D-405 vapour -> A-402 -> D-406, 1.4 bar -> distillate 4.1 kg/s on P-402 ;  off gas, sour water

U-500  feed, 1.5 bar -> P-501 -> E-501 -> H-501 fired -> R-501 -> E-501 -> E-504 (hydrogen) -> E-505 -> + wash -> A-501 -> D-501, 131 bar
       D-501 oil -> let down -> E-505 -> D-502, 2 bar, 250 °C: ammonia and H2S leave here -> P-502 -> E-503 -> R-502 ;  start-up line D-502 -> off-spec void
       R-502 -> E-503 -> E-502 (hydrogen) -> E-506 (product) -> + wash -> A-502 -> D-503, 142 bar -> D-504, 8 bar -> E-506 -> H-503 -> T-501
       gas loop 2: D-503 -> K-502 -> + make-up -> E-502 -> H-502 fired -> R-502 ;  what K-502 leaves -> valve, holds D-503 at 142 bar -> K-501 suction
       gas loop 1: D-501 -> X-501 purifier, product 130 bar -> K-501 -> E-504 -> R-501 ;  what X-501 leaves -> purge valve, holds D-501 at 131 bar
       T-501, 30 trays, 1.6 bar: naphtha 4.9, jet 4.2, diesel 5.3, unconverted oil 11.7 kg/s
```

Why it is built this way:

- **Pressure is held at both ends** (changed 2026-12-24 after U-300's outage). A valve on the purge holds its separator from above with its own
  pressure mode, which holds the vessel upstream (READ, `ValveSource.PRESSURE`). The make-up holds it from below, 0.2 bar under the purge: a program
  gives the sheet's flow, more as the drum's pressure falls and more by what the recycle compressor lacks of its set flow, 0 to 4 times the sheet's. A
  hosted loop there is refused (`HoldLaws`, "PRESSURE: OUTLET ACTION"), and the cascade template never rests on a drum, which adds up the flow's error (simulated). The first plan's make-up on a set flow left a loop that had lost gas to refill with its spare alone, some 19,000 ticks. The compressor
  keeps a set flow. U-500's make-up enters loop 2 but holds D-501 of loop 1, which lives on loop 2's bleed. The purifiers keep the hydrogen sulfide
  down and take the light ends out.
- **E-401, E-501, E-503 and E-505 each have a piped bypass on the effluent side.** The smallest shell passes 3 to 5 times the duty wanted. Left
  alone, E-401 brings the oil far over its set and its heater goes out. With 76 % of the effluent round it the oil leaves at 274 °C and
  H-401 trims (PG, on the built surface). A bypass on the oil side holds the inlet too, but the oil that goes through leaves at 400 °C and cracks.
  The bypass valve runs on the control yard's cascade template (temperature sets flow), of which one example stands in the yard today. A
  factory-fitted bypass is not used: the builder cannot pipe it. The other exchangers float.
- **Each charge heater is sized for its hardest case, plus 20 %:** coked catalyst, or 50 % feed with no hot effluent. H-301 3.9 MW,
  H-401 6.5 MW, H-501 3.7 MW. Size all on the fresh running case gives 3.3, 4.7 and 2.1 MW.
- **Oil and hydrogen are heated apart.** The reactor has a nozzle for each. The mod's thermal cracking law starts at 340 °C. Oil coils
  go to 350 °C at most, where it cracks 0.06 % a minute and a coil holds oil about that long. D-401 holds residue for minutes, so the effluent
  heats the hydrogen before it and the drum stays under 340 °C.
- **U-500 has two gas loops.** The cracking law's rate falls as 1/(1 + 6e5 (organic N + 0.1 ammonia N)). One pass over both catalysts in
  series converted 3 to 6 %; a shared loop 3 to 12 % (PROBE).
- **U-400 has no column.** V3 solved none of 24 cases on its product. A flash with steam and a condenser recover 99 % of the feed
  as products, with 4 ppm hydrogen sulfide by mass in the fuel oil (PG).
- **T-301 and T-501 stand at 2 and 1.6 bar.** V3 solved 11 of 12 fractionator cases there. Real strippers stand at 6 to 10 bar; see fault 3.

Energy (PROBE): fired heaters 3.9 / 6.5 / 3.7 MW rated, 8.1 (H-502) and 12.4 (H-503) MW running; air coolers
3.8 / 10.6 + 6.4 / 13.7 + 16.7 MW; pumps 0.3 / 0.8 / 0.7 + 0.7 MW; compressors 0.13 / 0.35 / 0.40 + 0.41 MW, all piston frames of 0.15 to 0.25 m bore, 2 to 6 throws. Size all
rates every item green but these, yellow: E-302 (approach), R-401 and R-501 (a rise over 30 K, accepted here to 55 K), E-501 and the two column
condensers (spare area).

## 2. Faults found while planning

Each is fixed in its own stage, as the project rules ask. None is worked round in the plant.

| # | Fault | Evidence | Fix |
|---|---|---|---|
| 1 | **Gas and oil change names when gas, oil and water stand together above about 80 bar.** `DryCore.threePhaseResult` names the phase with the largest molar volume the vapour. A heavy oil's is larger than hydrogen's above 80 bar. The network refuses the state (80 to 160 bar), or above about 170 bar takes hydrogen as the liquid and sends oil to the gas nozzle. | PROBE: 23 of 128 separator states on gas oil and residue refused, 0 with the correction; no diesel state affected. | The vapour is the phase with the least mass density, the rule `CubicPhaseEvaluator.liquidOfTwo` already applies to two phases (`87669b815c`). The two liquids keep their order. |
| 2 | **The column solver accepts a column that separates nothing.** With hydrogen in the feed, a reboiled diesel stripper is accepted with distillate and bottoms both at the feed's composition. | PROBE, traced: `V3AcceptanceAuditor.interiorPhaseIdentity`, line 290 (from `dba4ba45ca`), lets a tray pass whose liquid and vapour are equal to 1e-16 because a flash of the same fluid gives two phases. That flash proves the opposite: the tray should hold two different phases. | The audit refuses such a tray, with its own text. The method's second caller, `V3ContinuationLadder` line 230, keeps today's rule through a separate method. |
| 3 | **A stripper at 4 to 8 bar does not start.** | PROBE: 31 of 32 sheet cases failed. Raising the pressure step by step from 2 to 7 bar solved every step, at a hundredth of the cost. The failing starts stand on fault 2's false root at trays 2 and 3 (traced on 3 cases). | A pressure rung in the cold start chain, used only after the present chain fails, so no column that solves today moves. |
| 4 | A splitter on fixed flows fails the whole sheet on the first pass of a recycle, when little gas has arrived. No gas loop with a set-flow compressor can be drawn. | PROBE, `splitter.over`. With the fix the three units close in 6 to 19 passes. | It passes what arrives, first row first, while the recycle settles. A settled sheet that is still short is refused with `splitter.over`, as today. |
| 5 | A reactor's outlet tag of -7.5e-37 kg/s fails the sheet. | PROBE, seen again in every U-500 run (to -3e-27). | Find the subtraction; rounding residue goes to zero with its counterpart, so the balance stays exact. |
| 6 | A sizing sheet loses the feed's sulfur: vacuum products carry no tags (`tags=false`) on the sheet, though the world's do. | PROBE + READ. | Not needed by these units any more, but wrong for a player who reads the sheet: `CrudeUnitPlant.Residue` gains the crude sheet's tags per carrier; the vacuum sheet's feed states them, without the crude's salt targets. |
| 7 | The equilibrium engine refuses residue effluent at 149 bar and 89 °C ("a further fluid phase is not excluded"). No stream stands there: E-402's rating asks for it on its way to the coldest temperature possible. | PROBE, a warning on 2 of 5 U-400 sheets. In the world the exchanger's heat law may ask the same and hold the unit (EXPECTED). | Trace first: a real third liquid, or a wrong answer beside fault 1. Then the engine answers it, or the rating stops at the last answered state. |
| 8 | A metered valve or a set-flow compressor, then a valve that holds its upstream pressure: the network is held on its first step. | Met in P4a, measured: 12 of 12 cases hold; the reverse order runs. `ControlConstraints.series` lets one of the two regulate, a rule made for a flow regulator downstream of the pressure valve. | The rule keeps to the order it was made for. With the meter upstream both regulate: two valves, two unknowns. Built in P4a. |
| 9 | A pipe junction keeps a fixed mass of fluid. Where hydrogen follows oil, it fills with as many kilograms of hydrogen as it held of oil, a hundred times the moles. | Met in P4a, measured: with the oil off for 600 ticks, four junctions took about 6,500 mol out of D-301, which fell from 47 to 34.5 bar. The next edit drops them unbooked. In the plant (P4r) three junctions round A-301 hold 627 kg of water each and hand it on in place of the gas: the start fails. That water came from an edit: a supply switched on, or a pipe added, mints every junction of the running network again from a guess (`TopologyChange`, line 113). | The mass follows what the junction holds, booked on its outflow. And a junction that stands before and after an edit keeps what it holds. Two decisions of the owner of 2026-10-13 stand against these: D46 ("no re-size rule") and D45 ("Everything except keep contents"). So: prototype both, numbers, then the owner decides. **Fixed** (form V, owner's yes of 2026-12-24, which changes D46): gas fast enough to sweep a fitting's liquid along pushes out what no longer fits its volume. Its own boiling, and gas after gas, keep the mass. D45 stands. |
| 10 | The equilibrium engine refuses oil and wash water without hydrogen in a narrow band: 380 K at 30 bar, 415 to 430 K at 40 bar, 440 to 450 K at 47 bar. The network is then held. | Met in P4a, measured: 8 of 330 grid points after P1's fixes (9 before); none with 1 mol/s of hydrogen or more. A unit meets it where its hydrogen is lost while oil and water stand in a line. | Traced: the refusals are false. The first bubble stands at 2.5 to 12 bar, the refusals at 30 to 51 bar; the trial for a vapour goes round between a dense root and a gas root for ever. Fix after fault 11. **Traced:** the held gas trial goes round six compositions for ever. Decided: it speaks only where it proves a gas or converges. |
| 11 | A cooler, exchanger or coil reads the stream it heats or cools on the composition it had when the step began. Where hydrogen replaces water within a step it reads the stream up to 24 K too hot, takes too much heat out, and the outlet falls under the air's temperature. | Met in P4r (-94 °C behind A-301), measured headless in P4a: outlet 6.9 °C with air at 25 °C. The same code serves every heat side (read, not measured there). | The curve is taken again on the composition the pass ends with, where it moved; a line whose composition stands keeps every bit. A booked outlet beyond the other side's temperature is a rejected step. |
| 12 | The filling gas loop passes close to a state the step cannot solve, and almost any change meets it: another stored case, another air cooler or a smaller make-up each hold it at tick 3103 ("Liquid root absent", 422 K, 46 bar). Small lines of 0.025 m hold it at tick 102 ("Singular Newton Jacobian"). | Met in PG, measured on a copy of the loop's rig, each change alone. | With fault 10, whose band it stands beside (candidate). Traced and fixed by P1's thread. `HydroLoopWorldTest` stays red until then: old numbers would pass, and prove one path only. **Traced:** the layout moves a compound out of a large phase by its fraction there, and a mist of 1e-9 of the moles grows 360-fold. Decided: by its amount against the smallest phase. |
| 13 | A running reactor does not see its feed's contents change. Nitrogen: R-502, whose table was made while the line still flushed, stays at under half its heating (3.0 K in the first bed for 7.7). Sulfur: a table made at half or twice the sulfur misses R-401's worst bed by 9 to 20 K. Metals: under 0.02 K. | Met in P3b, measured headless; `BedBands.check` compares amounts, flows and temperature, no contents. | Two more bands of 5 %: the cracking law's own nitrogen factor, ammonia included, where a zone cracks; the oil's sulfur elsewhere. |
| 14 | A level loop that works a column's feed never settles: D-302's feed to T-301 swings between 16.5 and 26.8 kg/s about every 430 ticks for a steady 22.1. | Met in P4r, measured. The column's feed valve passes twice the plan less what its account holds, so each change of the plan arrives doubled; and the loop balances volumes, cold oil in the drum against half-boiled oil at the valve. | The loop balances mass, and the plan is the one that makes the valve pass what the loop asks. |
| 15 | A line's first fill takes the supply's fluid but the cuts' default sulfur, nitrogen and metals, not the supply's own. | Met in P3b, measured: a supply that states 0.19 ppm nitrogen fills the line at the default 753, and R-502's feed account began at 575. `TagTransport`, `REMOVALS` and `rhs`. | **Fixed.** A `MINT` carries the contents of the stream that fills it; and a fitting filled at an edit takes what the balance's flows bring it (`15b8225b1`, merged `d54b78ce4`). |
| 16 | A side line switched on again fills its tee with the side line's fluid alone: 625 kg of water where 0.05 kg stood; D-301's boot goes to 106 % and its pressure to 43.15 bar. | Met in P4r, measured in the game. Read: a recompile mints the junctions while every unit port's valve is still shut (`FlowControl.ControlValve.port()`, `PhysicalRegistry` line 715), so the balance sees no reactor, boiler or column giving anything. So every edit of a loop mints its junctions wrong, and fault 9's rows "wash on" and "dead-end pipe" are candidates for the same cause. | Form P: the mint sees each port with the state and target its last interval ran on. Within today's rules. If it cures those two rows, fault 9 needs D46 alone (a buffer sized on what it holds), and D45 stands. **Second cause**, measured on the loop rig: the same fill runs every flow valve wide open (233 kg/s of oil for a set of 22.7). Form V: a valve that passes more than its set regulates in the next round. |
| 17 | A make-up valve set above what its thin line can pass at the 100 m/s cap holds the network at tick 102. | Traced as "run D" of fault 12: the valve opens, the pass runs away, and the matrix keeps one free flow on the cap's plateau. | **Fixed** (`9bbfc726e`), one rule with 22: a valve that opens starts the next pass from the balance of its line, and stands wide open where its line cannot pass the target. **Open again:** run D itself still stalls at tick 102. The pass takes the balance's flows but the pressures of the pass before (1 bar where the balance has 16). With the engine thread (`tmp/hydroprocessing-plan/runD`). |
| 18 | Beside a purifier the make-up valve stands open: 0.785 kg/s for its set of 0.6. | Met in P4r, measured in the game and headless. With a unit's port at every end of the gas line there is one flow row too many, and the ports go in first (`ControlConstraints.standing`), so the player's valve is the one that gives way. | A row fixed over its own set takes the place of one that then stands under its own: an inlet's, or one of its own rank, never an outlet's. |
| 19 | Steam with 1e-5 of oil or less is refused within 0.05 K of its dew point, at 2.5 bar. | Met by the smaller junctions of fault 9: the sump rig's off gas washes to nearly pure steam. The fault is in today's flash (measured alone); faults 10 and 12 do not touch it. | **Fixed** (`34aa42a9c`): the flash tries once more with the vapour's slot held, and entries count by the share of their phase. |
| 20 | U-400's gas line holds for good when its purifier takes its first gas: the rebuilt junctions stand at 0.2 to 110 bar in a line of 145 to 150. | Met in P5's first start, measured in the game and headless. The fill's balance has one Newton, one merit and one budget for all junctions of an island, though vessels split them into about 20 sets; one idle set that cannot settle stops the steps of all. | **Fixed** (`be9b0ccb0`): each coupled set is solved by itself and says itself whether it converged. |
| 21 | Steam into the empty D-405, A-402 and D-406 never finishes within the job's 45 s: 1.2 million solver checks for 20 s of process time. | Met in P5's whole unit, measured, not traced. | **Fixed** (`6715a704a`), seven causes, each multiplied by the passes. The fractionation island, 50 nodes: no hold in 900 ticks, where every job had reached its limit. One moved result, `FlowValveLineTest` 35.447 to 35.502 kg/s. |
| 22 | A drum that reaches its gas valve's set (D-403, 6.00 bar) opens the valve onto an empty fitting: 19 of 31 steps refused, "Singular Newton Jacobian, pass 2". | Met in P5's whole unit, measured on 5 nodes. Not the mechanism of fault 17. Candidate: a pressure valve's mode states no flow, so the empty fitting gets none in the pass that opens it. | **Fixed** (`9bbfc726e`), one rule with 17: the line's start closures are read again, and the valve passes what the vessel holds above its set. |
| 23 | With fault 19 cured and the junctions at a tenth, the sump rig still holds, on steam with under 1e-15 of oil. | Traced: the flush that removes traces flashes the node again at its temperature and pressure; pure water on its boiling line has no single answer there, and wet steam came back dry. | The flush takes the compound out of the phases that stand, no flash (built with 19). Its limit stays at 1e-24 of a node: on the engine as merged the rig runs its 90,000 ticks without a hold. |
| 24 | A dead branch of 15 fittings on D-501 (131 bar) is filled at 1.6 to 130 bar when X-501 takes its first gas, and U-500's island holds for good. | Met in P6's first start, measured headless. A set with one open way out starts its balance at the lines' caps, overshoots and does not come back; and the fill's first contents are taken through shut valves, wash water into a hydrogen line. | Such a set starts at rest under its one way; the sweep stops at a shut line. Second half, met at K-501's first step: lines that carry flow at 149 bar come back at 14 bar when the network is compiled anew, and it holds. A fitting that ran is seeded at the pressure it last ran at. Measured after that: 15 to 28 sets of the fill still do not converge after an edit, and U-500 holds at R-501's first oil. With the fittings that stood keeping what they held it runs on (to tick 19,487 at least). That is against the owner's D45 of 2026-10-13. Owner, 2026-12-24, on a line that comes back at 14 bar for 149: "It should work". So D45 stands, the balance has to converge, and the step has to recover from a poor fill. The balance ends now (`272a67929`, `e83fbe4bf`, `eefd288b4`: dead ends are stated, not solved; a step on the chords at a cap; a discharge line under a shut inlet stands at its receiver's pressure). What is left is fault 43. |
| 25 | A purifier gives 0.004 kg/s of hydrogen to a reactor whose hydrogen port asks for 0.94 and whose quench port takes the rest: the network has no root, and U-500's island holds. | Met in P6's start, a 9-node case. The hydrogen port regulated on gas that would have to come back out of the quench port, which only takes. | Where less comes than an inlet asks for, both inlets stand open and share it (`ControlConstraints`). Being built. |
| 27 | An edit on one side of a purifier, a reactor, a boiler or a desalter rebuilds and refills the networks on its other sides, and on through the next such unit: U-500's feed switched on refills its recycle gas. | Seen in the code; owner, 2026-12-24: "equipment like the placeholder purifier need to serve as a network divider". Such a unit divides the networks when they are solved, but `withCutGroups` joined them again at each edit. | An edit ends at such a unit, as at a generator or a void; only an edit of the unit itself changes all its networks (`PhysicalRegistry.divides`). |
| 28 | A temperature loop over an exchanger never settles: U-400's feed 2 swings 248 to 320 C round a set of 274. | Met in P5, measured; an open item since 2026-12-03 (the control yard's cascade). `SearchLaw` took each reading as the full answer to its last move; the answer comes two scans later. | **Built** (`b8e8d185a`): the law learns how late the process is and waits for each answer. A process that answers at once is held as before. To prove in the game on U-400 and on the yard's cascade. |
| 29 | D-402, bled down to 81 bar and 272.6 K, holds with "Crystal equilibrium did not converge". | Measured: hydrogen let down from 145 to 81 bar cools the drum to its water's melting line, where water and ice share one pressure and the volume steps; the volume search called a mix of the two no state. | **Fixed** (`8a55b9a0a`): the volume search answers by the lever rule, as the enthalpy and energy searches do. |
| 30 | D-402 holds for good at the first oil, in 1 of 3 starts: it holds 2e-18 mol of butane beside 365,011 mol, and the bound that keeps an amount above zero cuts every step to 1e-6. | Met in P5, measured. The step solver has a floor for this; the vessel, junction and crystal closures had none. | The closures use the step solver's floor. **Fixed** (`64569191d`). |
| 31 | Each time a reactor's bed drop moves by 0.2 bar, all networks around it are compiled anew and their fittings refilled: six times in U-300's run. | Measured on U-300. `ReactorOperation.submitSteps` revises the registration to move the pressure of two or three port nodes; an edit of the divider itself, so fault 27's cure does not reach it. | **Fixed** (`94e5cf28b`): the port's plan carries the pressure, no edit. U-300's run: 6 such edits before, none now. |
| 32 | Filling the lines after an edit can stop the server: a flash inside an exchanger's heat curve does not converge, and nothing catches it. In 2 of 4 runs of U-500's start. | Measured in P6 (tick 3,021); read: `BalanceStart.seeded` and `supplierSeeds` read the curve through `PassiveStepSolver.delivered` outside their guards. | A curve that cannot be sampled passes the stream unchanged, stated in `delivered`. Being built. The flash was of an empty fitting's nitrogen at 13 K and 131 bar, so the fill has probably read an empty fitting as a supplier; to be traced. |
| 33 | U-500's first oil let down from D-501 (131 bar) into the empty D-502 (2 bar) passes the solve limit five times in a row; meanwhile R-501 runs without hydrogen and a bed reaches 420 C. | Measured in P6 on the engine with fault 21's cure: 8.2 million checks for 0.2 s, 70 % in the start balance, nearly all junction flashes with a stability test. | **Fixed** (`eefd288b4`): 40 of 1,702 flashes had no answer, for the balance read an air cooler on the curve of the stream before; each stream is read on its own. 1.6 million checks. |
| 34 | U-400's cold overhead is refused and its network holds for good. | Measured: the stability trial for a watery liquid with ammonia and hydrogen sulfide goes round between two compositions for ever; 276 of 1,725 states round it were refused. | **Fixed** (`7659a910e`): a substitution that undoes its last step is shortened. |
| 35 | A tag of -2e-28 kg in the reactor's effluent stops the server. | Measured in the feed outage. | **Fixed** (`19ef646a4`): raised to 0 and booked. |
| 36 | A boot drained by an on/off valve moves its drum's oil outlet by 4 % for good; the engine's level laws refused a boot's level, so nobody could throttle it. | Measured on U-300 (P8). | **Fixed** (`dcd1958fa`): the level laws count the water from the boot's floor. |
| 37 | A unit's start in the world ended stopped: its last step read a mass balance only the review books. | Measured in the world's own path. | **Fixed** (`dcd1958fa`). |
| 38 | A recycle loop swings by 0.09 bar for good. | Measured on U-300 (P8): a port's valve followed its plan in steps of 0.1 %, and the make-up's law took the pressure as answered at once. | **Fixed**: `PORT_DEADBAND` 1e-5 while a line is solved; the make-up's part for the pressure over the scan and the hold-up. |
| 39 | A network between two units is cut into slices of 14 s and 6 s and is never compared for rest. | Measured on U-300. A form that compares them per their length left the shares at rest as they were. | Taken back. |
| 40 | A settled line pays for flashes that answer nothing: phases asked for each fitting in each step, a heat curve a step and side. | Measured on U-300: 79 % of its solver samples. | **Fixed**: 36 % fewer samples in all. |
| 41 | U-400's hydrogen loop holds for good as the heater comes on. | Measured on the trial merge `159de17c5`: the quench port asks for 1.53 kg/s where 1.47 come. | The cause is fault 42; gone with its fix. |
| 42 | A header whose ways in and out are all set flows that do not balance has no solution, and the network holds. | Measured in U-400's outage: 1.264 kg/s came, 1.53 were asked. | **Fixed** (`612238562`): the valve that must give way stands open; a displacement compressor counts as a set flow. |
| 43 | The first oil into a drum and lines full of hydrogen holds U-400's separator network for 100 ticks: a slice of 0.2 s fails at every step size, one of 1 s solves. | Measured: a pass converges on a "liquid" of 99 % hydrogen, a second root beside the oil's, and the next pass refuses it. | **Fixed**: a phase the seed laid out and Newton empties is folded, and a start with no root is flashed once (`PhaseActiveSet.rootless`). |
| 44 | E-402 gives the hydrogen 640 MJ in one slice for 77, and a bed reaches 422 C. | Measured: a network just rebuilt does not know its flows, and the side's wall was set to the other side's inlet. | **Fixed** (`fa8b66185`): the side keeps its last wall, held between the two inlets. |
| 45 | The bypass loop on U-400's feed runs away when the oil doubles: feed 2 goes to 334 C for 274 and a bed to 438 C. | Measured by the column thread: an exchanger that feeds its own heat back answers against the move, and the law keeps a gain that is too steep. | **Law kept**: twelve changed forms were tried on a model; each that calms this loop makes levels or drifting loads swing. The rig raises the oil in eighths, as an operator does. |
| 46 | A vessel whose last bubble goes in a step has no state, and its network holds. | Measured on cold 431: the volume search's lever rule took a phase only where it stood at both ends. | **Fixed** (`2f2238f34`): one end is enough; 431 runs to its end. |
| 47 | The pressure rise of fault 3 runs in every rung of a running column's duty ladder. | Read in the first review of the merged diff. | **Fixed**: once, after every rung failed, at the first duties the column's heat does not bound (`ColumnSolve.descend`). A column without pumparounds solves as before. |
| 48 | A loop switched on moves its valve to the middle of its range first. | Met on U-400's bypass: from 24.6 kg/s by hand to 13.5. | **Fixed**: it takes over the flow its valve passes. |
| 49 | A reactor that loses its hydrogen with the oil on turns nearly all of the oil to coke at once. | Met by the column thread on U-400. The coke level grows without bound as the hydrogen goes, and a cycle laid what the pores could hold. | **Fixed**: the bed cokes toward full pores with the 60 h of any coke, some 19 % of U-400's oil at first. |
| 51 | When a new compound first reaches a unit, its outlet gives nothing for a slice: U-500's compressor loses its suction, and a bed passes 420 C. | Measured on a small case: `UnitCut.give` stands idle while the network's list lacks the compound. | **Fixed**: until its network's list has grown the outlet goes on giving what it gave last that the network carries (`LoggedUnitCut.carried`); the new compound waits in the account. |
| 52 | A reactor's quench ends for good when its bed's pressure drop falls a little. | Measured on U-500: each inlet kept a pressure of its own in steps of 0.2 bar. | **Fixed**: the inlets move together, each to its own drop. |
| 53 | When a reactor's oil stops, its outlet keeps three quarters of a cycle's gas back: U-500's separator falls from 142 to 97 bar and its compressor runs dry. | Measured on the small rig and on U-500: the outlet gave the mix of its whole account. | **Fixed** for every unit: the products leave in the order they were made. |
| 54 | A fired heater's network is held: "Invalid fired coil". | Met on U-500's H-502 as its oil stopped: the coil's reaction heat was over 0. | With the U-500 thread. |
| 55 | The first oil of R-502 needs the whole 45 s of a solve, and about one start in three holds once before it goes on. | Measured on the held network, 88 nodes: both starts of a step fail at six sizes in a row, and the second ones are half of the time. | **Fixed**: a second start that failed waits for a step 16 times smaller; 45 s to 26 s, the same steps. |
| 56 | On the controller's Program page the keys Direct and Reverse of a hold each do what the other's help says. | Read in the code, on `main` too: the block names the process (DIRECT: the reading rises with the output), the page names the controller as the trade does (Direct: a high reading raises the output), and the keys were wired one to one. | **Fixed**: the keys are wired by what they say. A saved program runs as before and now shows the name that is true. |
| 57 | A gas purifier gives a compound it does not hold (1.9e-12 mol of a heavy cut) and logs an error. | Met in the three-unit run: the older share of the account, whose products leave first, was planned as a mix and given up to several times over. | **Fixed**: a plan states no more of a compound than the account holds. |
| 58 | R-502's first oil still holds with all three units in the world; the interlock takes the oil off and U-500 does not start. | Measured on the held network: Newton stalls on the phases' equilibrium in the hot hydrogen fittings behind the reactor, whose gas passes its dew point within the step, at every step above 0.5 s. | **Fixed**: such a fitting starts the next pass from the flash of what it holds. The step of 3.8 s asks 187,700 property samples for 1,598,172, 8 s for 28. |
| 59 | Traces of 1e-10 to 3e-9 of a fitting cut the solver's steps to a millionth in R-501's first oil. | Measured on the held network. | **Fixed**: an amount under 1e-9 of its node bounds no step. |
| 60 | R-501's first oil has no answer at 0.4 s: the start lays fittings out wrong, opens every flow valve and loses the phases' equilibrium in one trial. | Measured on four held networks. | **Fixed**: stock first, valves on their sets, modes kept, a split that leaps follows its phases. The step passes in one. |
| 61 | The flash refuses hydrogen over water as a fourth phase beside 2e-34 of a residue cut. | Measured: its one try to put a phase back went to the cut. | **Fixed**: one try for each phase. |
| 62 | A blanketed drum that was never filled holds at its start. | Measured: form V of fault 9 fired where water came to water and gas. | **Fixed**: only a lighter fluid displaces what a fitting holds. |
| 63 | D-503 falls from 142 to 93 bar when P-502 stops. | Measured: thirteen fittings of hot oil vapour took 52 kg of hydrogen in a cycle. | **Fixed**: a lighter fluid displaces what a fitting holds by volume, a gas too. |
| 65 | Steps that cannot succeed are tried again from rest, or go on for up to 18 failed passes. | Measured on the captured outage. | **Fixed**: refused and halved at once. |
| 66 | The balance mixes a gas loop's fittings 80 times over, 12 s in one pass. | Measured on U-500's first oil. | **Fixed**: once, along the flow. |
| 67 | On fault 64's law K-501's first start is held for good. | Measured in the game and replayed; the cause concluded. | **Fixed**: the row's scale is the ratio's rise. |
| 68 to 75 | Eight faults of the fixes 63 to 67 and of the purifier's intake (review, "Fifth review"). | Found by reading; the machines' and the purifier's reproduced in tests. | **Fixed**. |
| 76 | A trickle-bed reactor had no data socket: its thermowells, alarms and quench handles were channels no cable could reach. | Found by the U-300 thread when its "bed hot" permissive had nothing to read. | **Fixed:** the standard service case, on the skirt's left, else its front, back or right; on a pilot reactor's frame. Layout revision 5. |
| 77 | A network compiled anew gives its pipes' instruments no reading until it has solved: a bad signal for one scan, so a permissive on it stops its pump. | Measured on U-300: twice on the way up, twice after the outage. | **Fixed** for every pipe reading: the last sample is held. Open: why U-300's effluent network loses its result when only its compounds grow. |
| 90 | A network with a drum that has a water boot is solved at half its speed: the boot's own unknown kept the whole network out of the fast form of the Jacobian. | U-500's first oil in D-504 took over the 45 s a solve may take, twice in a row. | Fixed: that unknown is part of the fast form. |
| 93 | A level loop on a drum that has never held anything had no answer (NO LEVEL BALANCE), though the drum's level reads 0 %: T-501 took its full feed from the empty D-504. | Found in fault 90's network. | Fixed: such a drum counts 0. |
| 94 | A drum with water over its boot's weir and no oil did not converge in 11 of 24 steps tried. | Found while testing fault 90. | Fixed: the port's draw of water is differenced towards less water; 2 of 24 left, which a shorter step solves. |
| 95 | A saved network was refused on load where a fired coil's reaction gives heat, and was rebuilt from what the player had built. | Seen on a save of U-500 (`a fired coil's reaction heat 0.593, not below 0`). | Fixed: the reader takes a heat of either sign, as the coil does since fault 54. |
| 96 | A network whose lines stand full of water held for good when hydrogen at 145 bar reached it. | An early start of U-500 (network 2064), held for over 600 ticks. | Fixed: a flow valve that a failed trial asks to pump is opened, and a fitting's own swelling gas is not asked to leave at once. A second capture of the kind was fault 100. |
| 97 | A step was refused because a drum without methane read -6.6e-24 of it, beside a loop that holds some. | U-500 after a hydrogen outage: not solved in 100 s, five of eight refused steps. | Fixed: a zero is read to the last digit of the compound's largest share. |
| 98 | An exchanger's outlet stood at -107 °C between streams at 40 and 325 °C, froze, and shut its line for good. | U-500's E-505 in run 7, after its networks had caught up unevenly; R-502 cooled to 331 °C and did not come back. | Fixed: the heat in transit a side gives back is bounded by the other stream's temperature over the whole slice, not only as it begins. |
| 99 | A bed that passes its oil while its first table is solved gave no thermowell reading: the box said NO SIGNAL and stopped the oil pump. | U-500's run 8: P-501 and P-502 stopped at their first oil, and the unit was up 2,000 ticks later. | Fixed: its wells read what passes, as they do for gas alone. |
| 100 | One solve of the cracking loop's network passed the 45 s limit while P-502 stood, in four of five runs of U-500. | A save from just before the slice: 40 s alone, 7 steps and 4 refused. | Fixed: a trace of up to 1e-4 of a fitting no longer bounds the solver's step. 9 s, 3 steps, none refused. |
| 101 | The first step after a valve opens onto an empty line started every line at its wide-open flow: 813 kg/s through a make-up valve set for 3.17. | Found in U-400's held first hydrogen. | Fixed: the step starts at the flows the solver has just found. |
| 102 | A fitting full of water, on which the solver had stalled, was started again as steam. | A fresh U-400 held for good at its first hydrogen, which has to push the water out of its wash line; 25 of 50 variants of the captured job held. | Fixed: it starts again at the heat it holds. All 50 solve. |
| 103 | A reactor gave 7.6 % more of a trace than its account held. | Three lines in the log of the three units' run, 0.2 mmol each. | Fixed: a plan states how much of its own mix the account covers. |
| 64 | A piston compressor on a short supply draws its line down to its pressure ratio and takes up to three times its motor's rating. | Measured on K-501; the chain read. | **Fixed**: the driver's power is a line of the machine's law; its speed is at most the rated one. |

Known limits left as they are: no vapour-phase reaction law, so naphtha and light kerosene do not react (naphtha: none, kerosene:
partly); no amine absorber and no pressure swing adsorption: one placeholder purifier stands for both (package PG); the cracking law makes no C1 to C3.

## 3. Packages and order

```
P1 faults 1, 4-7 ----+-> P2b sheets U-400, U-500 --> P3b their reactors alone --+--------------> P5 U-400 --+
P2a sheet U-300 ----+-> P3a R-301 alone --> P4a high-pressure loop alone ------+-> P4b U-300 --> P6 U-500 -+-> P7 world -> P8 performance -> P9 close
PC  column faults 2, 3: beside everything; nothing waits for it
```

| Package | Thread, model, effort | Starts after |
|---|---|---|
| P1 engine and sheet faults | sub-thread, Opus high (a physics defect in the shared equilibrium engine) | approval |
| P2a, P2b sheets, catalysts, sizes | sub-thread, Opus high (design against laws) | P2a approval; P2b P1 |
| PG placeholder purifier | P1's thread, Opus high (three sheets it wrote, a new cut unit) | P2b |
| P3a, P3b reactors alone | P4's thread; P1's thread | P2a; P2b and PG step 1 |
| P4a loop, P4b U-300 whole | P3a's thread, context reused | P3a; P4a |
| P5 U-400 | sub-thread, Opus high | P3b and P4a |
| P6 U-500 | sub-thread, Opus high | P3b and P4b |
| PC column solver faults | sub-thread, Opus high | approval |
| P7 reaction world, P8 performance | one sub-thread, Opus high | P5 and P6 |
| P9 documents, merge preparation and the merge | main thread; Sonnet low for the translation pass | P8. Owner, 2026-12-23: "merge when fully done and optimized" |

Rules for every package:

- Each thread works in its own worktree off this branch and merges into it when green. Main is not touched before the end. At most two
  Gradle runs at a time. A review of the whole diff (Opus xhigh) stands between P8 and P9.
- **Shared files have one owner.** `HydroUnitRig`, `HydroUnitStart`, `PlantBuilder` and `CrudeUnitPlant` belong to the P4 thread until P7.
  P2a adds the planned test classes of P2 and P3 to `slowGateClasses` with empty classes; after that `build.gradle` and `left-out.txt` change only
  through the main thread. A fault met outside a thread's own files goes to the main thread, which gives it to one thread.
- **Lanes held:** thermo (`DryCore`), column (`V3ColumnCalculator`), flowsheet, plant, and the fluid step if P8 needs it. No other batch may hold
  them. The batch is well over the guide's 1,500 lines; it stays one batch because its parts are proved together.
- **A fault met on the way** is reported as expected, found, proposed. It is fixed in the package when physics forces the fix. A fix that rests
  on an assumption comes to the owner as options first.
- **Reactor memory:** `ReactorMemoryTest` stands at 32,488 of 32,768 bytes. No fix adds kept state to a reactor without removing as much.
- Each package ends with its part of `HYDROPROCESSING_REVIEW.md` (moved references: old, new, bound), a line in the README, and a commit.

### P1. Engine and sheet faults

1. `science/thermo/phase/DryCore.threePhaseResult`: choose the vapour by `evaluator.massDensity(state)`, least first; then the two
   others by molar volume, larger first, as now. Correct the class texts of `EquilibriumResult.VAPOR_LIQUID_LIQUID` and the method.
2. `BalanceSteps` line 1167 rejects a three-phase answer unless the vapour's molar volume is 1.5 times each liquid's. Check whether a
   heavy oil under hydrogen can reach it; if so, compare mass densities. `ThreeSlotFlash` line 728 orders by volume but hands to
   `twoPhaseResult`, which names by density: confirm with a test, change nothing if it holds.
3. `flowsheet/unit/SplitterUnit`: fault 4. The unit reports a `short` reading; `FlowsheetSolver.result` names that splitter
   with `splitter.over` in every finished run whose last report holds one, and a settled run then fails. So
   `FlowsheetUnitsTest.aSplitterTakesFlowsAndRefusesMoreThanArrives` stands. `TrickleBedUnit` or `BedSolve`: fault 5. Fault 6 as in
   section 2. Fault 7: trace, then its form.
4. Tests: extend `PhaseNamingTest` with gas oil and residue + H2 + H2S + water at 318, 353 and 423 K, 50 to 195 bar: vapour slot
   over 95 % hydrogen, liquid slot over 70 % oil, aqueous slot over 99 % water, totals exact. A recycle test for 4, a bed test for 5.
5. Pitfall: `DryCore` feeds every three-phase result in the game. Results move only where the two rules differ. List every moved
   reference; the campaign watch seeds are due at the final lane, not before.
6. Done: the tests pass; `select --since` picks pass; no other reference moved, or each is explained.

### P2. Sheets, catalysts and sizes

P2a is steps 1 to 7 for U-300 only, and it needs nothing of P1: its sheet settles on today's code. P2b is the same steps for
U-400 and U-500, after P1 and P2a. Its files: `HydroUnitSheets`, `HydroCatalysts`, `HydroResidueUnit`, `HydroCrackerUnit` and their tests; P5 and P6 take over the two unit files.

1. New `testworld/HydroCatalysts`: five `CatalystDesign`s in code (guard HDM ring 3 mm, 20 nm; active HDM trilobe 2 mm, 16 nm; chelated
   Co-Mo and Ni-Mo 1.3 mm trilobes; Ni-W on `zeolite_y_alumina`, 20 % zeolite; all values in the sheets document). Not catalog records: a
   record needs a source per value and changes every player's shop. Loaded presulfided, `CatalystState.fresh(1)`.
2. New `testworld/HydroUnitSheets`: one `Flowsheet` per unit, as `VacuumUnitPlant.sizing` does, from the sheets document. The feeds are data too:
   each cut's compounds, sulfur, nitrogen, metals and asphaltenes, as the column test world's sheets give them. Nothing reads the column world.
   Each recycle gets a first estimate that already holds its full gas: a loop that starts empty gains only its purge each pass (PROBE, U-500).
3. New `testworld/HydroUnit.Sized` per unit: shapes, bores, set points, simulator case, product streams. Charge heaters on the hardest of three
   cases (fresh, 1,000 h, 50 % feed cold) plus 20 %; every other item on the larger of the first two. Each bypassed
   exchanger is rated on its built surface, clean and fouled: the heater still fires at least 20 K, R-502's oil inlet is within 5 K, D-502 within 10 K.
4. `HydroUnit.options(Sized)`: the `CrudeUnitPlant.Options` and `Layout` of T-301 and T-501, as `VacuumUnitPlant.options` (exchanger condenser, booted
   receiver, reflux pump, no pumparound). Both columns are designed at 1.2 times the sheet's feed: a set feed above design is refused
   (`Setpoints`), and a level loop only lowers it.
5. The sizes and set points are constants in code, and each settled sheet a resource, for the simulators at spawn: the sheets take 4 s to several
   minutes, and world creation would wait. The tests size each unit again and compare. No `SizingCache`.
   P2b also profiles the bed solve, `BedSolve` and `StiffMarch`, results unchanged: 1.4 to 1.9 s each for R-401, R-501, R-502, 0.16 s for R-301 (PROBE).
6. Tests, one class a unit in `slowGateClasses` of `build.gradle`: sheet steady; mass, heat, hydrogen and hydrogen sulfide closed; nothing
   short; product specification; every rise at most 55 K, R-502 at most 20 K; every size green or named. The 1,000 h cases take 10 s to several
   minutes a sheet: they go to `left-out.txt` and run by name, once in P2. U-500's has never finished: it must
   settle, with at least 5 % of the make-up left as purge, before P6 starts.
7. Done: section 1's table reproduced within 10 %, or this plan corrected with the reason.

### PG. A placeholder gas purifier in the recycle loops

Owner, 2026-12-23: "PSA and amine absorber will be necessary to get the recycle working. Maybe just put a placeholder purifier for now".

- **Today** the loops lose their hydrogen sulfide by the purge and with the oil alone: it settles at 1.3 % in U-300's recycle, 10.5 % in U-400's and 2.8 % in
  U-500's first loop, and the purge takes 7, 59 and 50 mol/s of gas, nearly all hydrogen.
- **What stands for both units:** the adsorber set (`EquipmentShape.Kind.ADSORBER`), which players can build today and which does nothing. No new block, kind or model.
- **Law, fixed and stated on its page:** 99 % of the hydrogen leaves by PRODUCT, with 0.1 % of everything else. The rest leaves by REGENERATION_OUTLET, the off gas.
  1 % is what an amine wash of the whole recycle (a few tenths of a percent) and a pressure swing unit on its purge (12 % of about 5 %) lose together (RECALLED).
  The 0.1 % keeps about 100 ppm of hydrogen sulfide in U-400's gas, as a real amine wash does; the catalyst's sulfide needs some.
- **Balance:** the unit holds no fluid. Both outlets leave at the one temperature that closes the energy. No heat of regeneration, no bed
  saturation, no switching beds, no steam. Drop from FEED to PRODUCT 0.5 bar.
- **What the player sets:** the pressure at PRODUCT. Off gas leaves at 5 bar.
- **Where:** between the cold separator's gas and the recycle compressor of U-300, U-400 and U-500's loop 1. Loop 2 holds 0.07 % and gets none: its excess goes to loop 1.
  The purge valve moves to the separator's gas, ahead of the purifier, and still holds the separator's pressure: when the compressor takes less than the purifier
  gives, the purifier takes less, the separator rises and the valve opens.
- **Make-up** falls to what reacts, dissolves and leaves with the off gas, plus a small margin that the purge valve passes.
- Steps: 1 the law, the simulator's block and the three sheets again; 2 the unit in the world, alone; 3 its place in each plant (P4b, P5, P6).
- Passes at: hydrogen sulfide in the gas to each reactor at most 0.05 %; purge plus off gas hydrogen under half of today's; removals not lower than today's;
  closure to rounding; the sheet's numbers in the world within 1 %.

### P3. Each reactor alone

1. Headless, new `runtime/fluid/HydroReactorWorldTest` on `EventPathWorld` with its own rig: composition and tags of the real cut, temperature,
   pressure, flow, bores and the catalyst of each zone as parameters (`ReactorWorldClosureTest.rig` holds one cut, one catalyst and 0.05 m pipes).
   Full size and rate; fresh, then with the sheet's 1,000 h `CatalystState` at the 1,000 h inlet temperature. Assert: table accepted,
   converting, sulfur removed within 3 points of the sheet, component, energy and tag closure 1e-12, no held island.
2. GameTest batch `hydro-reactor` (`HydroReactorGameTests`): each reactor placed, loaded, fed and drained in the world, the same assertions on
   `world.reactors().operation().shown(id)`. `PlantBuilder` gains `place(shape, design, dx, dy, dz)`, which records the vessel as `place` does.
   The design carries the outlet pressure. The catalyst goes in with `reactorCatalyst(id, zone).insertItem`, 64 items a call, before any
   supply opens.
3. P3a is R-301. P3b is R-401, R-501 and R-502. Print the kept bytes of R-401 and R-501 on their real feeds.
4. Pitfalls: a stale revision throws, so read it again before each edit; the first oil passes unconverted for at least 200 ticks;
   `DRY_ZONE`, `TABLE_REFUSED` and `EFFLUENT_FULL` raise no alarm, so read `Shown`; the headless rig runs at time factor 1, the game at 4.

### P4a. The high-pressure loop alone

1. Headless first, the separation without a reactor: a source of R-301's effluent + wash water -> A-301 -> D-301 with its level, water and
   pressure control -> K-301 -> back to the drum's inlet, with make-up and purge. Never run in this engine before. Assert the right phase
   on each nozzle, pressure within 2 % over 3 reports, levels held, closure exact, no held island.
2. New `testworld/HydroUnitRig` on one `PlantBuilder`, and `HydroUnitStart`: a list of steps, each with a condition, an action, a log line and its
   patience, that the unit supplies. The column test world's start is not touched.
3. Controls, all with existing parts:

   | What | How |
   |---|---|
   | pressure of the HP separators | the purge valve's own pressure mode from above; from below the make-up, by its program: D-301 47 and 46.8 bar, D-402 145 and 144.8, D-501 131 and 130.8 (D-503's own is V-503) |
   | pressure of D-302, D-403, D-404, D-405 with D-406, D-502, D-504 | a valve on each gas outlet, its own pressure mode |
   | wash water | metered valve on a set flow |
   | oil level of D-301, D-401, D-402, D-501, D-503 | hosted level loop on that drum's oil valve, shut below its target, so no gas blows through |
   | oil level of D-403, D-404, D-405, D-406, D-502 | the same on each one's own oil valve, D-406 and D-502 on their pump's drive |
   | water in a boot | an automated shutoff valve, on/off from the `level_boot` sensor, a metered valve in series at 1.5 times the wash water: every modulating level law refuses that sensor (`HoldLaws` 140, 190, 223, 286). `YardKit.fit` gains the mount |
   | D-302 and D-504 | the column's feed valve: hosted level loop on the column, on once the column takes feed |
   | effluent bypass of E-401, E-501, E-503, E-505 | cascade template: temperature of the heated oil sets the bypass flow |
   | compressor | frame with `PlantBuilder.motor(vessel, kW, poles, speed)`: K-301 160 kW at 480 rpm (P4r: at 800 rpm it stalled, because the set flow needs 478 rpm, where that motor gives 95 kW). K-401, K-501 and K-502, planned at 800, 738 and 873 rpm, are based at their set flow's speed too, checked in P5 and P6; its drive on a set flow over a data cable, by a new helper beside `hold`, which takes no frame |
   | H-502 on loss of oil | an automated shutoff valve in its fuel line, on/off from a flowmeter on P-502: no controller can write a fired heater's set |
   | reflux pump of T-301, T-501 | `Rig.layout` cables its motors by a new option: today only a preheat or vacuum rig does |

4. Review world `review-hydro-loop`: P-301 to D-302 with R-301, no column. The feed is a generator holding the diesel at 3.0 bar, over the 2.6 bar it boils at.
5. Start: valves; joints; catalyst; level loops and boot drains on (P4r: a shutoff valve no program works stands open and lets the hydrogen out);
   pressurise with the make-up valve wide open to 95 % of the set, held until the drum is within 10 K of 45 °C (filling heats its gas to about 140 °C); compressor; beds on hydrogen at no more
   than 230 °C (above it the gas strips the catalyst's sulfur, about 7 % an hour of play); oil at 50 %; heaters to their set; 100 % once the reactor
   converts and the feed/effluent exchanger is within 10 K of its duty.

### P4b. U-300 whole

`HydroUnitRig` adds T-301 with `new CrudeUnitPlant.Rig(plant, options)` and `layout(true)`, whose feed line then ends at a pipe for the caller.
Review world `review-hydro-diesel`. Passes when, over 3 reports of 600 ticks: no held island; sulfur in the diesel at most 10 ppm; levels
within 10 % of their sets; recycle hydrogen at least 95 %; mass in and out within 1 %; D-302 under 9 bar at all times. Then an upset: feed off
for 1,200 ticks and back, no bed over 420 °C.

### P5. U-400 whole and P6. U-500 whole

- Own files only: `HydroResidueUnit` with `review-hydro-residue`, `HydroCrackerUnit` with `review-hydro-cracker`. Each also runs once from an aged
  start: the 1,000 h catalyst and inlet temperature.
- U-400 passes at: sulfur removed at least 75 %, vanadium at least 75 %, fuel oil and distillate at least 97 % of the feed, hydrogen sulfide in
  the fuel oil under 50 ppm by mass, separator gas over 95 % hydrogen, gas to the reactor at most 0.05 % hydrogen sulfide, D-403 and D-404 under 8 bar at all times. P5 reports C1 to C3 in the gas.
- U-500 passes at: conversion 45 to 70 % in one pass on fresh catalyst and at least 25 % aged, read from R-502
  itself (the share of the oil boiling over 370 °C that leaves it lighter: T-501's side draws are fixed flows, so its bottoms hardly move); organic nitrogen to R-502 at most 3 ppm; ammonia in loop 2 at most 10 ppm; gas to either reactor at most 0.05 % hydrogen sulfide; no bed over 420 °C; D-502 under 3 bar and D-504 under 10 bar at all times.
- U-500 starts in order: loop 2 on hydrogen, H-502 at 220 °C; loop 1; R-501 on oil, which leaves D-502 by the start-up line to an off-spec void
  until it holds under 5 ppm nitrogen; then that line shuts, R-502 takes oil at 50 %, and H-502 goes to 460 °C. On gas alone the bed takes the
  gas's temperature, so H-502 goes out when the oil stops. Upset test: P-502 off for 1,200 ticks and back, no zone of R-502 over 420 °C.
- D-502 stands at least 5 m above P-502, which lifts boiling oil by 153 bar; the world test asserts its suction head.

### PC. Column solver faults 2 and 3

- Fault 2 as in section 2. The dry upper sections `dba4ba45ca` was written for must still pass. A refused start counts as a failed start,
  so the chain and the new rung go on. Try the ladder's caller both ways on the stripper cases and keep the form that moves no reference.
- Fault 3: the rung goes in the cold chain (`V3ColumnCalculator` / `V3SolveStrategy`), after its last failure and only above 2.5 bar:
  solve at 2 bar, then 1.25 times a step to the target, each from the last. Budget and checkpoints as the chain's.
- Tests in `columnGates`: diesel strippers at 4, 6 and 8 bar with 0.5 to 5 % hydrogen; the false column refused; every present
  reference exact. The residue and gas oil strippers that fail at every pressure are tried after it and reported, not promised.
- If it lands before P4b ends, T-301 may move to 7 bar, a real stripper's pressure; the unit does not wait for it.

### P7. The reaction test world

1. New preset `data/icheme/worldgen/world_preset/reaction_test.json`, its id added to `tags/worldgen/world_preset/normal.json`, and
   `generator.icheme.reaction_test`: "IChemE reaction test".
2. **Its ground differs from the column test world's.** A world is recognised by its flat layers alone (`ColumnTestWorld.isPreset`), so two presets with
   the same layers would both match, and both plants would be built. The new one has three layers of dirt where the other has two. A test checks
   that no two of our presets encode to the same settings.
3. New `testworld/ReactionTestWorld`, registered in `IChemE` beside the other: on a fresh world of its preset it sets the world up, builds the units
   from a list, places a process simulator for each at spawn, and puts each unit's settings in, all at once, as soon as the engine has bound its
   blocks. No start is scripted (owner, 2026-12-24): the units come up side by side by their own controls (`CONTROL_SCHEME.md`). Each is built in its
   own try, so one fault leaves the others. `ColumnTestWorld` lends its helpers (preset match, world rules, spawn, simulator) with the preset as a parameter, its behaviour
   unchanged. A later reaction unit is one more entry in the list.
4. Own saved flag `icheme_reaction_test_world`, format 1: built, forced chunks. A new row in `FORMATS.md`. No existing
   saved format changes.
5. Placing, north up, each box's size known after its own package:

```
                    spawn and three simulators
             +- U-300 -+   +-- U-400 --+   +--- U-500 ---+
             | diesel  |   | residue   |   | gas oil     |
             +---------+   +-----------+   +-------------+
                  8 blocks between the boxes
```

6. Feed, hydrogen, wash water, stripping steam and fuel come from generators at each unit's edge; products, gases and sour water go to voids.
   One Control station stands at each unit's edge. Messages `message.icheme.reaction_test.started`, `.stopped` and `.closed`.
7. `review-reaction-world` runs the world type's own path with all three units: every mark of each unit reached, no held island.
   `review-test-world` runs once, to show that the column test world still builds and starts as before.

### P8. Performance

1. A soak class for the reaction world beside the one in `tools/column-soak`, with a `units` setting through `profile.gradle`; copied into the GameTest
   sources for the runs, as its README says. Each run alone, 12,000 ticks, with U-300, then U-400, then U-500 added:
   `./gradlew runReviewWorldServer -I tools/column-soak/profile.gradle -PbenchDir=tmp/bench/<name> -PbenchTicks=12000 -PbenchClock=false -PreviewBatch=review-reaction-soak --max-workers=4`
   for the cost, with `histogram.sh` for the heap, and one run with `-PbenchClock=true` on all three for the rhythm.
2. Expected first costs. Bed solves on the workers: 1.4 to 1.9 s each for three of the four reactors, asked again up to every 30 s while a feed moves.
   And reactor lines that never rest, from two separate causes (READ). A reactor outlet gives its whole account every cycle, so the
   tolerance column outlets have cannot apply to it (`PassiveStepSolver.stands`, `LoggedUnitCut.woken`). And an island that touches two units
   with different cycle ticks (R-501 and R-502 through D-502, or R-301 and T-301 through D-302) never compares two equal slices.
   Update, 2026-12-23: the batch on `claude/desalter-rest` changes the first cause. An outlet of a cut unit gives its last cycle's credit while its
   account holds 1.25 to 2 cycles of it, so its line can rest. The same batch stops a second fault met in P3a: the account logs of a unit whose lines
   rest grew by 4.3 kB per 1,000 ticks (measured on R-301; about 0.9 MB after 2.8 h of play, computed). Both arrive here with main, before P7.
3. Measure first. If their cost breaks a limit, the owner chooses: leave them awake; or an effluent account of two cycles, which moves
   results and delays the recycle; or one common cycle tick for the units of one island.
4. Limits: the engine keeps its 5 s rhythm with one worker; and the three units together cost no more than the column test world's two (stored for main
   0.44.8 over the same 12,000 ticks: 1,809 flow samples and 9.0 GB on the workers, 185 samples and 13.3 GB on the server thread, 465 MB of heap), bed
   solves counted apart. What passes a limit is profiled and fixed, results unchanged or put to the owner. After the last code change
   `review-reaction-world` runs once more.

### P9. Close

Code guide (`trickle-bed.md`, `equilibrium-engine.md`, `column-v3-solver.md`), CHANGELOG, tutorial entry, translation commit, tooling cleanup, one
final lane; before it, the new tests' stored times are added up and `left-out.txt` settled for the 8 minutes. Nothing will have been seen in a
client: a check is offered then. Version proposed then. Merge and push only on the owner's word.

### Test commands, every package

```
./gradlew testClasses --max-workers=4
node tools/merge-lane/affected.mjs select --since <last pass, else start commit> > tmp/<package>/select.txt
sed -n 's/^PICK //p' tmp/<package>/select.txt > tmp/<package>/picks.txt
./gradlew --init-script tools/merge-lane/record.init.gradle -PlaneTests=tmp/<package>/picks.txt <tasks the picks name> --max-workers=4
./gradlew holdGates --tests "com.wormzjl.icheme.testworld.<class>.<1,000 h method>" --max-workers=4
./gradlew runFluidGameTestServer -PfluidGameTestBatches=hydro-reactor -PfluidGameTestRunId=<new id> --max-workers=4
./gradlew runReviewWorldServer -PreviewBatch=<review batch> --max-workers=4
```

No `PICK` line: no run. A `FULL` line stops the package and comes to the main thread. The GameTest batch proves each reactor in a world; `review-hydro-loop`
the recycle and its controls; `review-hydro-diesel`, `-residue`, `-cracker` a whole unit from cold; `review-reaction-world` all three together.

## 4. My own choices, open to veto

1. The cut of each unit (section 1). "Medium" is the residue, because the gas oils hold no metals in this model.
2. Kerosene is not treated: with the diesel in one reactor the product holds 104 ppm S after 1,000 h; alone it is mostly vapour.
3. Five new catalysts in code for the test world, not in the shop's records.
4. Each unit's feed is a generator holding the column world's cut, straight into its charge pump: no surge drum, nothing piped between units.
5. Hydrogen from a generator at pressure: no hydrogen plant, no make-up compressor.
6. Unconverted oil leaves U-500; it is not recycled to R-502.
7. Heaters start at the fresh-catalyst temperature. Raising it as the catalyst cokes is the player's job; nothing does it by itself. Left alone,
   U-400 falls from 84 to 61 % sulfur and from 85 to 56 % vanadium removed in 14 h of play, and R-501 lets 8 ppm nitrogen through to R-502.
   U-500 asks for two sets: R-501's oil from 310 to 341 °C and R-502's hydrogen from 460 to 480 °C. At the first plan's 336 and 460 °C it converts 23 % (P2b).
8. Stainless steel on the reactors and on everything hot or wet with hydrogen sulfide.
9. No flare or safety valves on these units; no control yard. The amine absorber and the pressure swing adsorption are one placeholder (PG, owner 2026-12-23).
10. Three dirt layers under the grass instead of two, so that the game can tell the two worlds apart.
11. Choices inside the fixes: a short splitter serves its rows in order while a recycle settles (alternative: in proportion); the column's pressure
   rung applies above 2.5 bar, starts at 2 bar and rises by a factor 1.25.
12. Boot water on an on/off valve. The alternative is a new boot level law for modulating valves, an engine change. **Changed 2026-12-24:** the engine change is made, U-300's boot is on a level valve (review, P8).

## 5. Evidence

[HYDROPROCESSING_SHEETS.md](HYDROPROCESSING_SHEETS.md) holds the final sheets and catalyst designs. Logs and probe programs: `tmp/hydroprocessing-plan/`
(git-ignored; row in `tmp/INDEX.md`), final runs in `final/` and `f3/`. The gas loops of all three units close inside their sheets with the fixes of faults 1,
4 and 5 in a scratch copy of the code. Three things are not runs of the whole: the cold start of the heaters (heat balances), U-500
at 1,000 h (each reactor alone, R-502 on oil not yet hydrotreated) and the coil's cracking (rate times an assumed minute). Literature: a 1 Mt/a
hydrocracker (Virginia Tech dissertation), a 3.2 Mt/a diesel unit, IFP/Axens residue patents; list in `survey-literature.md`. Reviews: `review-1.md` to `review-4.md`, `recheck.md`.
