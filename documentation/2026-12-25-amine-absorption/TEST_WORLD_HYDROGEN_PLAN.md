# U-800: one shared hydrogen unit for the reaction test world

Package T of the pressure swing adsorption batch (its plan, section 11: the owner's decision of 2026-12-25). **Rebuilt 2026-12-28 on the owner's word:** "normal plant H2 supply is at low pressure"; "there is individual recycle compressor and make-up compressor". The first design (three stages in U-800, a header at 160 bar held by a spillback, an import at 156 bar that filled the loops at 8 kg/s) passed its joined run as joined-11 and is in e926ab3a0. Flows are the simulator's on fresh catalyst unless a line says measured.

## What it does

Raw hydrogen and the three loops' purges go through one adsorber set. Its product is the hydrogen header, at its own 22 bar. Each unit lifts its make-up from there with its own compressors.

```
 raw gas 23 bar --RAW HYDROGEN--+--> X-801 --+--+-- header 22 bar --> U-300, U-400, U-500, each:
 LOOP PURGES -------------------+      |     |  |
                                    tail     |  +--|<|-- HYDROGEN IMPORT, 21.5 bar (check valve V-801)
                                             |
   +-----------------------------------------+
   +--+--> frame > cooler > (2 or 3 stages) --+--|<|--> make-up valve --> the loop, at its recycle compressor's discharge
      ^                                       |
      +-------- MAKE-UP SPILLBACK ------------+   holds the discharge 5 % over the loop
```

## Balance

| Stream | mol/s | State |
|---|---|---|
| Raw hydrogen (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %) | 1,167 | 23 bar, 310 K |
| Purges, 1 % of each recycle, after its absorber | 2.6 + 9.2 + 10.0 | the loops' pressure, let down to 23 bar |
| Product, 99.93 % H2 (CO 0.07 %) at 74.4 % recovery | 671 (1.37 kg/s) | 22 bar |
| Tail gas (45 % H2, 39 % CO2) | 517 | 1.5 bar, to a void |
| Make-up: U-300 26.0, U-400 311.9, U-500 333.4 | 671 | 21.8 bar, 47 °C at the units |

The recycles are no longer pure: the light gas the reactors make leaves only by the purge, the oils and the solvent. Hydrogen in the treated gas, fresh / aged: U-300 99.5 / 99.5 %, U-400 89.0 / 90.4 % (methane 7.3, ethane 1.9), U-500 97.1 / 95.3 %.

## Equipment (Size all on the sheet)

| Tag | What | Size |
|---|---|---|
| X-801 | the set | 4 beds of 3.4 m; 1,190 items of activated carbon, loaded by the rig; product 22 bar, tail 1.5 bar, a step ends at 1.35 bed volumes, purge ratio 1.2, 2 equalizations |

The header's line is 0.25 m, 18 m/s; the branches 0.075, 0.2 and 0.2 m. U-800 has no frame, no cooler and no motor left: 5.3 MW less.

### The make-up trains (`MakeupTrain`, built by `HydroUnitRig.train`)

As few stages as leave no frame over 135 °C (API 618), each as hot as the others, computed from the two pressures. Each cooler brings the gas to 40 °C and may lose 0.5 bar (as built it loses next to nothing, so the sheet stands 0.5 bar over the set). The discharge stands 5 % over the sheet's pressure where the make-up enters.

| Unit | Frame | Behind its cooler, bar | Leaves at, °C | Size, throws x m | Holds at suction, m³/s | Shaft on the sheet / with the spare, kW | Motor, kW |
|---|---|---|---|---|---|---|---|
| U-300, to 54 bar | K-302 | 34.0 | 106 | 2 x 0.15 | 0.0386 | 45 / 54 | 90, base 300 rpm |
| | K-303 | 56.7 | 104 | 2 x 0.15 | 0.0240 | 49 / 59 | 160, base 300 rpm |
| U-400, to 152 bar | K-402 | 40.5 | 130 | 2 x 0.30 | 0.462 | 765 / 918 | 1,120 |
| | K-403 | 80.2 | 128 | 4 x 0.15 | 0.243 | 818 / 982 | 1,250 |
| | K-404 | 159.6 | 129 | 2 x 0.15 | 0.126 | 848 / 1,017 | 1,250 |
| U-500, to 152 bar | K-503 | 40.5 | 130 | 2 x 0.30 | 0.494 | 818 / 982 | 1,250 |
| | K-504 | 80.2 | 128 | 2 x 0.25 | 0.260 | 875 / 1,050 | 1,400 |
| | K-505 | 159.6 | 129 | 2 x 0.20 | 0.135 | 906 / 1,087 | 1,400 |

- **Coolers:** A-302 and A-303 (2 of 1.5 x 3 m in series; 2 x 4 m), A-403 to A-405 and A-503 (6 x 12 m), A-504 and A-505 (5 bays of 3 x 6 m).
- **Power:** 0.09, 2.43 and 2.60 MW on the sheets, 5.1 MW in all. One motor a frame, on a source of its own, as every motor in this world. U-300's frames are the smallest there is and turn at 238 and 148 rpm, under the least base speed of a motor (300), so their motors are rated for the torque.
- **A unit can draw 1.2 times its make-up from the header and no more**: 0.063, 0.755 and 0.807 kg/s, 1.6 kg/s together. No valve opens on the header any more.
- **Where they stand:** on ground added west of each unit's box, 58 blocks for U-300 and 82 for U-400 and U-500.

## Controls, all on from the build

- **X-801 draws its own feed.** Its product nozzle is a source at the set pressure, and it takes the feed that replaces what the product line took. So no controller sets the raw gas: its valve is a limit at full flow plus 20 %.
- **Frames:** each drive holds its volume at suction, as K-301 to K-502 do. The pressures between the stages follow.
- **The spillback** of each train holds its discharge, and gives what the make-up valve does not take back to the first suction. No check valve in it: where its set cannot be reached it shuts (`DeviceModes.shutReversed`).
- **A check valve** behind it: a loop never flows back into the header.
- **Each make-up valve** keeps its program and its set, at its absorber's own pressure. The most it may ask is what the train gives: 0.063, 0.755 and 0.807 kg/s, where it was 0.6, 4 and 4.5 for the fill. The program's settling times hold no term of the most, so they stand.
- **Tried and taken back: the engine's pressure law on the make-up** (S49), both *measured* alone. On the separator (commit 1d05e4a1e) no unit filled in time: the absorber is a boundary between it and the make-up, and holds it itself. On the compressor's suction (its second part) U-300 came up sooner, off gas at 2,357 ticks for 4,159, but its make-up stood at 0.461 kg/s where 0.053 is used, the rest vented by D-301's relief: T-302 gives at its own pressure however much there is, so the suction never stands over its set and a surplus is not seen.
- **Each loop's purge** is a flow valve on the treated gas, at the sheet's kg/s. The pressure valve on the separator gas stays as the loop's relief, shut at rest.
- **U-400's quench is a share of its loop's gas** (the thread's choice, open to the main thread). With the 1 % purge and the old sets in kg/s the gas is 6.0 kg/kmol at rest against 2.0 before, so they carried 40 % of the moles and bed 4 left at 432 °C, over the batch's 420 (computed). The three valves now pass 58 % of what K-401 and the make-up give: the hottest bed leaves the sheet at 407 °C, the gas is 3.9 kg/kmol. Valves on the beds' temperatures were run first and came too late: bed 4 reached 493 °C (measured).
- **E-401's bypass follows the effluent's temperature, and the loop on feed 2 trims it by up to 4 kg/s.** Alone, that loop moved from 10 to 13 kg/s where 26 were needed, waiting four cycles for the answer to each move, while feed 2 and the reactor heated each other to 500 °C (measured, two runs). With the effluent ahead, feed 2 stood on its set at 4,200 ticks.

## The hydrogen import

- **What.** A source at 21.5 bar behind a check valve on the header, half a bar under the adsorbers' product. No controller.
- **When it gives.** Until the adsorbers' first product, and whenever the units draw more than they make. At rest it is shut.
- The game test and the joined world report its flow over the run and the tick at which it stops ("the import shut").

## What fills the loops first

The import no longer reaches a loop's pressure, and a train sized with 20 % spare fills U-400's loop in 7,300 ticks (measured below). The owner's answer (2026-12-28): the loops are built holding their hydrogen (`StartingCharge`, one `MINT` record at the vessel).

**Every gas space is built cold at 97 % of its set** (`HydroUnitRig.charged`, `COMMISSIONED`), at the header's 320 K: the pressure at which it first gives gas, less a margin for its first warming. One constant for all. The set is the pressure at which the loop's absorber takes gas, and for D-503 its own valve's. The lines fill by their first flow, the reactors by the make-up. Drums that an open line joins are one gas space (D-401 and D-402); drums that a compressor or a shut valve parts are each their own (D-501, D-503). What the oil pushes out as it comes leaves by the relief.

| Drum | Its set, bar | Hydrogen, kg |
|---|---|---|
| D-301 | 46.5 | 71 |
| D-401 and D-402 | 138.1 | 868 (256 and 612) |
| D-501 | 130.5 | 581 |
| D-503 | 142 | 237 |

Two charges before this one (2026-12-28): the drums with the lines' and the reactors' hydrogen too (76, 766 and 953 kg; U-500 stood at 153 bar), and each drum with its own at rest (57, 687, 542 and 227 kg). On the second U-300 stood at 34.9 bar and its absorber, which passes gas only at its 46.5, gave no off gas in time.

**A valve has its set in the build** (bfbfb83b7). A control valve just placed has no sensor and stands open. The rigs set theirs some ticks later, and the charged drums blew through them: D-403 at 4.9 bar and 141 C, D-502 at 3.1 bar, over its limit. Now the meter and the set follow the valve in the same tick.

**The catalyst is part of the build** (`HydroUnitRig.filled`). On the larger charge U-500 stopped at its settings, some 80 ticks after the build: gas had blown between its drums through both reactors (388 and 436 mol, *measured*), and a running reactor takes no catalyst. The engine is right; a real reactor is loaded and closed before its loop has pressure. So each rig fills its reactors when their units stand.

It is no race (*read*). A unit stands in the engine's tick that applies its placing, T (`FluidWorldAuthority.tick`: the solved intervals come in first, then the queued edits). Its networks are made in that same step, so their first interval comes in at T+1 at the soonest. The reactor runs only from its first cycle, at the next full 100 ticks after T. The rig is asked in every tick, so between T and T+1. A bed that does not take its fill ends the build with its reason.

### The final runs (0c18c0827, 2026-12-28, each once): the joined world passes, and U-300, U-400 and U-500 alone

*Measured*, ticks from the settings, after a flow valve short of its set opens alone ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 17). A stream's mark has 6,000, the levels more. The build review, U-600, U-700 and U-800 ran after it on the same code.

| Run | Marks | Relief on the way up | Jobs cut off |
|---|---|---|---|
| Joined | U-300: oil 3,201, off gas last at 5,557; U-400: oil 1,208, distillate 4,900, levels 6,401; U-500: oil 1,808 and 2,801, off gas last at 5,485; U-600: acid gas 3,276; U-800: the import shut 2,740 | not read | two, both through on the next try |
| U-300 | hydrogen 801, oil 3,001, off gas last at 5,257 | 0 kg | none |
| U-400 | hydrogen 401, oil 1,101, distillate 4,901, levels 5,201 | 95 kg | one, on a feed's return, passed by itself |
| U-500 | hydrogen 101 and 701, oil 1,401 and 2,301, levels 3,901, off gas last at 4,313 | 416 kg | none |
| Build review | passes, no job cut off | | none |
| U-600 | solvent to all three 64, acid gas 1,901 | | none |
| U-700 | sour gas 1,701 | | none |
| U-800 | full product 2,761, the import shut 2,861 | | none |

The joined world's last three reports are clean (ticks 14,330 to 15,530). In three before them, 12,530 to 13,730, U-500's loop relief vents 0.23, 0.21 and 0.02 kg/s; then it stands shut again. D-403, D-404, D-502 and D-504 hold nothing at the settings in the first four runs.

### The runs before that rule (ea2e5ed78, 2026-12-28, each once): every unit passes alone, the joined world does not

*Measured*, ticks from the settings; a stream's mark has 6,000. U-600, U-700 and U-800 ran again because the rigs' code for the valves had changed.

| Unit | Result | Marks | Hydrogen its relief let out on the way up, of what its drums were built with |
|---|---|---|---|
| The build review | passes, the idle loops at rest | | |
| U-300 | passes | hydrogen 801, oil 3,001, off gas last at 5,357 | 0 of 71 kg |
| U-400 | passes | hydrogen 401, oil 1,101, distillate 4,901, levels 5,201 | 95 of 868 kg |
| U-500 | passes; two jobs cut off, 3,100 to 3,200 in | hydrogen 101 and 701, oil 1,401 and 2,301, levels 4,101, off gas last at 4,413 | 419 of 818 kg |
| U-600 | passes | solvent to all three 64, acid gas 1,901 | |
| U-700 | passes | sour gas 1,701 | |
| U-800 | passes | full product 2,745, the import shut 2,845 | |
| Joined | **fails**: two networks held from 3,700 on; stopped at 5,851 | U-500 lacks its levels and off gas, U-400 its distillate and levels, U-300 its products; U-800's import shut at 2,836 | not read |

The relief's figure is all the gas it let out, which is nearly all hydrogen (*inferred*). The joined world's fault: [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 17.

**The valves, read at the settings** in every one of these runs: D-403, D-404, D-502 and D-504 hold nothing. So no gas passed a let-down valve before its set.

### The runs on the second charge (4e09a0dbd, 2026-12-28, each once): two of five fail

*Measured*, ticks from the settings; a stream's mark has 6,000.

| Unit | Result | First, last mark | Remarks |
|---|---|---|---|
| U-300 | fails: off gas not within 6,000 | hydrogen 1,901, oil 4,201, water 6,001 | 57 kg |
| U-300, the larger charge | passed | hydrogen 701, oil 1,201, off gas 3,857 | 76 kg |
| U-400 | passes | hydrogen 1,501, oil 2,201, distillate 5,801, levels 6,101 (they have more time) | no job cut off, none held; also at the feed's return |
| U-500 | fails: held, 2,032 ticks in | only the column's table, 500 | [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 16 |
| U-600 | passes | solvent to all three 64, acid gas 1,901 | P-602 delivers |
| U-700 | passes | sour gas 1,701 | |

The joined world was not run: two of its units do not come up.

**Why U-300 is late.** The oil waits for K-301, and K-301 gets gas only from T-302, which holds its own set of 46.5 bar. An empty drum with the hydrogen it holds at rest stands at 34.9 bar, because at rest its oil and water take a part of it. The make-up, at its most of 0.063 kg/s, brings it to 46.5 bar only at some 1,300 ticks, then fills the lines and R-301. So the drum's rest hydrogen does not come to the set as the oil comes: no oil comes before the set. U-400 pays the same, 500 ticks at its set later than on the larger charge, and passes by 199.

**Form, not built:** each gas space is built cold just under its absorber's set, not with its rest kilograms: at 97 % (*computed*, 320 K) D-301 71 kg, D-401 and D-402 873, D-501 581, D-503 237. That is under every set and relief.

## Lines between the units

`HydrogenLines`, as `TreatingLines`: from each unit's south edge onto lanes north of U-800, on two racks over the solvent's (8 blocks for the header, 10 for the purges). The largest unit's line goes through and the others branch off or end on it. U-800 stands west of U-600 in the row behind; no other unit moves. Alone, each unit takes its make-up from a source at the header's state and gives its purge to a void.

- **Sheets.** `diesel`, `residue`, `cracker`: no purifier; a splitter behind the absorber sends the set recycle on and the rest to the purge; the make-up is a feed at the header's state, through its train. A loop's light gas builds up over many passes, so the recycles start from estimates near their answer.
- U-800's own sheet with the tile `swing_adsorber`; case `u800.case`.

## U-800 alone, measured (2026-12-28, game test `hydrogen-unit`)

| | Section 11 | At 160 bar, 2026-12-27 | At 22 bar |
|---|---|---|---|
| First product, ticks after the settings | 1,200 | 1,601 | 1,659 |
| Full product | 2,300 | 2,701 | 2,759 |
| The import shut | | 2,801 | 2,859 |
| Import in all, kg | | 611 | 621 |
| Hydrogen, % | 99.89 | 99.99 | 99.996 |
| Recovery, % | 75.5 | 77.5 | 77.3 |

- **Marks come later than section 11 for one cause:** the set draws the feed that replaces what leaves it. Until its first product that is the tail gas alone, so its first steps, which end at a gas volume, last longer.
- **The header** stands at 21.49 bar on the import, 1.365 kg/s to the user from the second tick on, and at 22.00 bar from the tick the import shuts. No hold.
- One run before it failed on a held network left in the game test's reused world by a run of 2026-12-27; U-800's own marks were 1,617, 2,718 and 2,817 there. That world is set aside.

## U-400 alone, its empty loop filled by its own train: a trial (2026-12-28)

One run of the code of d3466d8b2, asked for by the main thread while the loops' first hydrogen is open. Not the unit's review: its limit on late marks was set from 6,000 to 14,000 ticks and its outages were left out, both in a scratch edit with some more readings (`tmp/h2-low/trial.patch`), taken back since. Alone, the header is a source at 21.8 bar, so U-800 and its import had no part. Ticks after the settings; everything here is *measured* unless marked.

| Ticks | 1,001 | 2,001 | 3,001 | 4,001 | 5,001 | 6,001 | 7,001 | 7,301 |
|---|---|---|---|---|---|---|---|---|
| D-402, bar | 2.1 | 11.6 | 28.2 | 50.4 | 75.9 | 103.0 | 131.2 | 138.1 |

- **The fill takes 7,300 ticks, not the 5,500 computed.** The train gave its 0.7545 kg/s all along; the loop took 1,087 kg, not 830: 547 in D-402, 244 in D-401, 342 in the lines, 19 in R-401 (estimate and count differ by the lines).
- **R-401's end of the treat gas line stands at 150 bar from the first tick**, as a reactor's nozzles stand at its own pressure, while D-402 is at 1 bar. So K-401 has 150 bar ahead of it and moves nothing until T-401 lets gas through at 138.1 bar: a trickle from 7,401, its full volume at 7,801. It stands on its current limit until then.
- **The train holds.** 0.462, 0.243 and 0.126 m³/s in every reading, 920, 982 and 1,013 kW of 1,120, 1,250 and 1,250. The discharge stands at 159.60 bar in every reading, so the spillback's set was never out of reach: it passes 0.007 kg/s through the fill and 0.35 once the valve closes. The cut-off rule acted twice: before tick 100, and between 7,301 and 7,401, as T-401 opens. The check valve carried the make-up forward in every reading and never shut.
- **No hold, no job cut off.**
- **No oil without hydrogen.** P-401's permissive waits for 0.811 kg/s to R-401. The fill sends 0.313 (the rest goes by the quench), so P-401 stood until K-401 ran: hydrogen's mark at 7,601, the pump's start at 7,901, oil at its full rate at 8,301. The wash water, 1.8 kg/s, ran from the start and left as sour water. The heater had no oil.
- **Marks:** off gas 10,001, fuel oil 10,501, distillate 11,901, levels 12,001: 4,700 after the loop had its pressure. Then every report was clean to 14,400.
- **The relief vents 289 kg between 8,301 and 9,601**, 4.0 kg/s at first, D-402 at 145 bar. In none of the stored runs of U-400 alone did it open on the way up. There the oil came while the loop still filled; here it meets a loop that is full and cold. T-401 passes what K-401 takes and reads its product full. *Inferred:* the hot effluent warms the gas and fills the vessels with oil, and the gas has nowhere else to go. A loop built full at rest pressure and cold would meet the same.
- The hottest bed reached 444 °C (435 to 439 in the six stored runs that brought oil on at its full rate), over 420 °C for 4,000 ticks.
- **The frames' discharge temperatures were not measured:** a pipe between a frame and its cooler reads the temperature at the frame's inlet.

## The joined world, three empty loops on three trains: a trial (2026-12-28)

One run of the code of d3466d8b2 (a first start was stopped after 1,740 ticks, my reading of U-500 failed). Not the review: the limit on late marks was 16,000 ticks for this run, from U-500's count of 1,330 kg with the lines' gas (8,300 ticks at 0.807 kg/s, *computed*) and U-400's 4,700 after its fill. Limit and readings are taken back (`tmp/h2-low/trial-joined.patch`). Ticks after the settings, *measured* unless marked.

| | U-300 | U-400 | U-500 |
|---|---|---|---|
| Loop at its pressure | **never** (D-301 at 3.5 bar at 15,950) | 7,450 | D-503 2,150, D-501 5,350 |
| Made up until then, kg | 200 in all | 1,116 | 855 |
| Last mark | **none of its seven after the column's** | 12,001 | 9,601 |
| Hydrogen in the loop as it is full, kg | - | 879 | 852 |
| At the end: hydrogen, kg (drums, lines, reactor accounts) | - | 687, 27, 52 | 770, 47, 136 |
| At the end: all gas in drums and lines, kg | - | 1,664 | 1,176 |

- **The run ends at 16,000 on U-300.** Everything else reached its marks: U-600 at 3,101, U-800 with its import shut at 3,050. No hold, no job cut off (so no counts to give). The largest network has 136 nodes.
- **The header** stands at 21.49 bar on the import and at 22.00 from 3,050 on. The import gives the whole 1.624 kg/s until U-800's first product at 1,651, then 1.05, and shuts at 3,050 after 759 kg. Full product at 2,750. No purge came in, to the end: see below.
- **The trains:** discharge 56.70, 159.60 and 159.60 bar in every reading, suction 21.36 to 21.98. The spillbacks pass at most 0.002, 0.59 and 0.35 kg/s. The cut-off rule acted 23, 27 and 21 times at them, the last at 7,750, most of them in the same solves of the shared network, and 16 times at six other valves. The three check valves carried the make-up forward in every reading.

### U-300: a fitting of water swallows the hydrogen (an engine fault, cured after this run)

- **Expected:** 0.063 kg/s brings D-301 to 46.5 bar in some 5,500 ticks (66 kg, from the stored runs).
- **What happened:** the train gave 200 kg and the drum holds 5.5. In the save at the run's end, one fitting of "effluent 4", E-303's shell outlet ahead of the wash water's tee (node -10661 of island 11444), holds 168 kg of hydrogen at 3.55 bar, some 770 m3 of gas in a fitting that stands for 0.63 m3. The three fittings behind it hold 23 kg more.
- **Why** (*read*, with the case's numbers): a fitting's buffer keeps the mass it was sized with (D46), here 622 kg, as the wash water filled the line before the hydrogen came. `PhaseActiveSet.full` lets a lighter fluid displace it, but `sweeps` asks the speed that carries a liquid along (`SWEEP`). In this 0.2 m line that is 0.070 kg/s of hydrogen at 1 bar, 0.13 at 3.55 and 0.46 at 46.5. The train gives 0.063. The rule's reason is that a slower gas runs over the liquid and leaves it standing. The buffer does not do that: it mixes the gas in, kilogram for kilogram, and gives on what it holds. One such fitting takes 622 / 0.063 s, some 49,000 ticks, to turn over.
- It was there before: the old 0.6 kg/s was over the speed.
- **U-400 has it too, in part** (*inferred*, and **refuted** by the second trial below, where its fill did not move): at 7,050 its valve had passed 1,041 kg and 815 were in its drums, reactor and gas lines. The rest, some 230 kg, would be in fittings sized on its wash water, and some 1,500 of its 7,450 ticks. The trial of U-400 alone counted 342 kg in "the lines" for the same reason.
- **The cure:** a gas too slow to carry the liquid along runs over it, and the liquid stands: [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 10.

### The loops never purge in the joined world: the purge valves face backwards (a rig fault, cured in 6f8275fa2)

- **Measured** in the save at the end: U-400's and U-500's purge valves are shut, with their inlet on the purges' line at 25.0 bar and their outlet on the loop at 138.0 and 130.4. U-300's stands the same way. U-800 reads 0.000 kg/s of purge in every reading of this run and of joined-11. U-400 alone purges its 0.037 kg/s.
- **Why** (*read*): `HydroUnitRig.tee` lays a branch from its outer end to its host and turns it round only where a void block stands at that end. In the joined world the end is open (`openEdge`), so the branch keeps running inwards and its valve with it.
- **What it touches:** every joined run on these lines, joined-11 with them, passed without a purge; the light gas left by the oils, the solvent and the reliefs alone. U-800's take of the purges has been tested by no joined run.
- **The cure:** a branch says which way its stream goes (`HydroUnitRig.tee` onto the host, `branch` off it); no block at its end decides it. The purges, the reliefs, the quenches and the lean pumps' suctions are branches.
- **The check:** `review-reaction-build` fails where a flow, pressure or check valve faces against its line's stream, in every unit and on the lines between them. It passes on this code: beside the three purges nothing else was backwards. The reviews' end check now asks each loop's purge within 5 % of its sheet's and U-800's take of all three.

### What the reliefs vent

- **U-400**, 5 kg, 9,650 to 10,150. From 9,250 to 9,650 D-402 goes from 138.6 to 145.0 bar at 55 °C, unchanged. The two drums' gas space stands at 86.3 m3, their gas goes from 375,900 to 387,800 mol (+3.2 %) and is 1.1 % hotter on average, from D-401's 202 to 229 °C. So some three quarters is gas that came in and a quarter heat; no oil displaced anything then (D-401's level stood). R-401 gave up 10 kg of its hydrogen in the same time, as its bed went from 343 to 417 °C; the rest is make-up the loop did not use yet.
- **U-400 alone** (289 kg) opened as the oil arrived: D-402 went from 138.1 to 145.1 bar in one slice while its gas cooled, 69 to 66 °C. Gas pushed into it, not heat in the drum. So my inference above is half right: the arriving oil pushes the loop's gas, it does not warm it. Why the joined loop gave 139.1 bar at the same moment is not known.
- **U-500**, 238 kg from 9,050 to the end, 0.1 to 0.4 kg/s on and off. D-501's gas cools as it opens (50 to 48 °C) and its moles rise: gas alone. The make-up program does not go under 0.644 kg/s, and R-502 uses less than that while it runs cool (its wells 344 °C for joined-11's 370, E-503's valve at 8.9 for 11.9: its search law, an open item). joined-11 vented the same way, 0.06 to 0.4 kg/s, until 10,700, and stopped as R-502 warmed.

## The joined world again, with both faults cured: a second trial (2026-12-28)

One run of 86ed2d3fc, as the last one: the limit 16,000 for this run, no outages, limit and readings taken back (`tmp/h2-low/trial-joined-2.patch`). It ends at the limit: U-300 has all its marks but the off gas. Ticks after the settings, *measured* unless marked.

| | U-300 | U-400 | U-500 |
|---|---|---|---|
| Loop at its pressure (last trial) | 11,058 (never) | 7,458 (7,450) | D-503 2,158, D-501 5,258 (2,150, 5,350) |
| Made up until then, kg | 139 | 1,116 (1,116) | 839 (855) |
| Hydrogen in the loop then, kg | 79 | 879 | 842 |
| Oil on the reactor | 12,401 | 8,408 | 6,111 and 7,201 |
| Last mark (last trial) | 15,301, **off gas missing** (none) | 11,701 (12,001) | 9,801 (9,601) |
| Relief, kg (last trial) | 0 | 289, 8,558 to 9,458 (5) | 124, 9,558 to 13,758 (238) |
| Purge at rest, kg/s (last trial) | 0.0056 (0) | 0.0368 (0) | 0.0265 (0) |

- **U-300** reached distillate at 15,259 and water at 15,301. In joined-10 and joined-11 the off gas came 0 to 200 ticks after the distillate, so the run most likely stopped just short of it (*inferred*).
- **U-800** takes 0.069 kg/s of purges, the sum of the three. At the end: feed 11.92 kg/s, product 1.355, recovery 0.761, purity 0.99786, **under the 0.998 its report asks** (0.99780 at the end of the last trial, without a purge, so the purges are not the cause). Marks: first product 1,643, full 2,742, import shut 3,042 after 757 kg; U-600 done at 3,101. The run ended before the reviews' end checks, so these are read from the log.
- **One hold, not in the last trial:** a network (island 11441) refused its step at tick 2,300 of the world, some 1,700 after the settings. No loop, nor the header, stood still for it, and every network runs at the end. It is traced below. No job was cut off.
- **The cut-off rule** acted 30, 33 and 28 times at the three spillbacks, the last at 11,158. The largest network has 136 nodes.
- **State calls:** 33.6 million in 15,450 passes and 10,506 solves. The last trial counted none, so there is no figure to set beside them.

### Where the hydrogen is

The saves at the two ends, every fitting's own contents flashed against its volume:

| Hydrogen beyond what the fittings' volumes take, kg | last trial | now |
|---|---|---|
| U-300 | 189.9 | 0.6 |
| U-400's drum lines | 4.0 | 5.6 |
| The shared hydrogen network | 48.7 of 237 | 45.0 of 232 |

The rest at the shared network is hot hydrogen at 145 to 151 bar, at most 2.7 times its fitting's volume: gas that warmed where it was, D46.

**During the fill more is missing, and this rule does not reach it:**

- U-300 had given 139 kg for 79 in the loop as it was full. The gap grows from the first tick (20 kg at 2,458, 44 at 5,458) and levels off near 62. U-400's levels off near 245 by 5,000, to the kilogram as in the last trial, so my inference above, that the slow gas took U-400's 230 kg, was wrong.
- U-400's gap falls from 334 to 199 kg as the oil arrives, while the relief gives off 289.
- **Placed** in a replay's save at 6,000 ticks (below).

### Three traces of what this trial left (2026-12-28; one replay with saves, nothing built)

**1. The hold** came again at the same tick. It is U-300's loop, and it is the new rule's: a fitting that stands while nothing more arrives has rows that divide by no flow
([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 11). It stood one tick because the network was compiled anew.

**2. The hydrogen**, kg, at 6,000 after the settings:

| | Through the make-up valve | Drums | Fittings, within their volume | Fittings, beyond it | Reactor's accounts | Not found in the loop's network |
|---|---|---|---|---|---|---|
| U-300 | 74.9 | 21.6 | 2.2 | **48.0** | 1.6 | 1.5 |
| U-400 | 897.5 | 619.5 | 17.3 | **221.0** | 19.0 | 20.7 |

It is three fittings in each loop: the wash water's tee and the air cooler's two ends. They mix the hydrogen in with their water by mass (section 12 there). It is not what a
sweep leaves, as I had guessed. It costs some 3,800 ticks of U-300's fill and 1,460 of U-400's. At the second trial's end the same fittings of U-400 hold 17 kg: they gave back
some 221 as the oil came, and the relief vented 289 in the 900 ticks after that. So up to three quarters of what the relief vents is theirs (their giving back is not timed: no save between).

**3. U-800's purity** is the age of its beds, not the draw, and it was there on the old supply:

| | Tick | Feed, kg/s | Product | Tail | Cycle, s | Purity | Recovery |
|---|---|---|---|---|---|---|---|
| Alone, at its end | some 3,300 | 15.06 | 1.67 | 9.72 | 205 | 0.99996 | 0.773 |
| First joined trial | 4,350 | 14.99 | 1.65 | 9.91 | 208 | 0.99996 | 0.774 |
| The same | 8,450 | 14.99 | 1.64 | 11.98 | 208 | 0.99866 | 0.761 |
| Second trial, at its end | 16,558 | 11.92 | 1.36 | 10.36 | 258 | 0.99786 | 0.761 |
| joined-11, 160 bar header, at its end | 14,315 | 12.19 | 1.35 | 10.47 | 258 | 0.99819 | 0.762 |

- Charge (1,190 of activated carbon), pressures (22.5 to 1.5 bar) and feed per step (1.35 bed volumes) are the same in all.
- A new bed warms as it takes its first load: its middle stands at 341 K at the second trial's end, 330 on average. A warmer bed holds less, and its product is less pure. The heat
  leaves over some 40 bed cycles, and a run of 16,000 ticks has 14.
- *Computed* from that save's beds at its own feed: the lowest is about 0.9978, 0.998 comes again some 5,500 ticks later, 0.9989 after 21,000, and it ends at 0.99947 with 0.744 recovered and
  the beds at 312 K. The sheet's 99.93 % and 74.4 % are that end.
- So no fault of the set. **The reviews read the purity against the least a new bed passes through, 0.9975** (`HydrogenRig.PURITY`, 0.998 before): the computed curve is 0.9978 at its least,
  0.998 some 5,500 ticks later, 0.99947 at its end. The sheet's own check keeps that end (`HydrogenUnitTest`, 0.9994 within 1e-4). Not built, the owner's: beds that start as a set that has run.

## The joined world a third time, with gas asked by volume (2026-12-28)

One run of 9d81fda21, as the last one: the limit 18,000 for this run (the last mark of the second trial at 15,301, and an off gas that followed the distillate by up to 200 ticks), no outages,
both taken back (`tmp/h2-low/trial-joined-3.patch`). **It came up whole**: every mark of the five units, then three reports in a row with nothing amiss, at 19,744. It is a trial, not the
review: the last mark is at 11,931, not within 6,000. Ticks after the settings, *measured* unless marked; the second trial's in brackets.

| | U-300 | U-400 | U-500 |
|---|---|---|---|
| Loop at its pressure | 5,844 (11,058) | 6,244 (7,458) | D-503 2,044, D-501 5,244 (2,158, 5,258) |
| Made up until then, kg | 73 (139) | 935 (1,116) | 839 (839) |
| Oil on the reactor | 8,601 (12,401) | 7,108 (8,408) | 6,201 and 7,008 (6,111 and 7,201) |
| Last mark | 11,931 (15,301, off gas missing) | 10,601 (11,701) | 9,701 (9,801) |
| Relief, kg | 0 (0) | 1, once at 8,444 (289) | 221, 8,644 to 16,744 (124, 9,558 to 13,758) |
| Purge at rest, kg/s | 0.0056 | 0.0368 | 0.0265 |
| Hydrogen in fittings beyond their volume at 6,000, kg | **0.0** (48.0) | **107.4** (221.0) | |

- **U-400's 107 kg stand in one fitting**, the wash water's tee (1808): 116 kg of hydrogen in 567 kg, 13.5 m3 in 0.98. The air cooler's two ends, which held the rest before, are clean. The tee has
  85 kg by 1,000 ticks, while the loop is at 1 to 4 bar, 167 at 3,000, and is down to 14 beyond its volume at 7,000 and none at 9,000. From 1,000 to 6,000 its verdicts are 127 "mixes",
  86 "swept" and 34 "stands". A swept fitting that is over its volume as a step begins gives that up only in the share of its stock the step replaces, so it lets go slowly (*read*). **Not traced:** how it got
  over its volume in the first 1,000 ticks (13 verdicts "mixes" there, 100 "swept"). Not built further.
- **U-500's relief** vents more and longer than in the last trial. *Candidate*, not traced: its make-up program's least flow over what R-502 uses while it runs cool, as in the first trial. T-502 stands `LIMITED`
  (its product line full) in five reports at 0.6 to 1 ppm of hydrogen sulphide; the two are why the clean reports begin only at 18,544.
- **Holds** none (one); jobs cut off none (none).
- **The cut-off rule** acted 19, 21 and 18 times at the three spillbacks (30, 33, 28), the last at 8,044. **The standing rule**, over 105 fittings that were ever over their volume: 31,709 verdicts "mixes", 1,302 "swept",
  944 "stands", 12 fittings ever stood, and none was swept or stood after 13,000. The second trial did not count them.
- **State calls:** 26.2 million to 19,744, and 24.2 at 15,958, where the second trial ended with 33.6 (16,177 passes for 15,450). At 6,000 they were 8.9 million for the replay's 8.3.
- **U-800:** first product 1,657, full 2,763, import shut 3,056. Its purity is least at 0.99790 some 14,500 ticks after the settings, 0.99800 at the end and rising: over the 0.9975 its report asks, and as the curve
  above says. Recovery 0.760, purges 0.069 kg/s.

### Three traces of what the third trial left (2026-12-28; by reading, nothing built)

**1. U-400's wash tee.** [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 12.

**2. U-500's relief** (*measured*, means over 1,000 ticks; hydrogen; used = make-up less relief, purge and what the loop gained):

| Ticks | Make-up, kg/s | Used, kg/s | To the relief, kg/s | D-501, bar | R-502's coolest and hottest outlet wells, C | Oil to R-502, C | E-503's valve, kg/s |
|---|---|---|---|---|---|---|---|
| 8,000 to 9,000 | 0.668 | 0.531 | 0.078 | 130.5 to 131.0 | 330 to 341 | 296 | 8.4 |
| 10,000 to 11,000 | 0.643 | 0.478 | 0.142 | 131.0 | 326 to 336 | 300 | 8.6 |
| 12,000 to 13,000 | 0.645 | 0.540 | 0.094 | 131.0 | 336 to 340 | 301 | 8.9 |
| 14,000 to 15,000 | 0.644 | 0.588 | 0.046 | 131.0 | 341 to 347 | 309 | 9.6 |
| 16,000 to 17,000 | 0.651 | 0.627 | 0.011 | 130.7 to 131.0 | 349 to 359 | 325 | 11.0 |
| 18,000 to 19,000 | 0.672 | 0.659 | 0 | 130.5 | 357 to 370 | 339 | 11.8 |

- **The main thread's reading is confirmed**, with one correction: the floor is `LEAST`, not `MISMATCH`. The settling rule gives 49 s and is held at 60, so 0.51 bar over the set takes 0.028 kg/s off the make-up:
  0.644 of 0.672. The loop used up to 29 % less than its usual, and the relief took the rest: 144 kg of hydrogen in 221 of gas.
- **R-502 is cool for 10,000 ticks**, from its first oil at 7,008 to some 17,300. Its oil comes at 300 C for 340. E-503's valve leaves its floor (asked 8, 8.4 passes) by 0.5 kg/s in 3,000 ticks on that error of 40 K, then goes
  faster: the search law's learned gain, as on the old supply (joined-11: some 6,000 ticks), the open item for the package after T. That it is the gain here too is *inferred*, and why it takes longer was not traced.
- **Forms.** (a) The cause: the search law's correction. (b) A real relief stands some 10 % over the working pressure; this one 0.4 %. The program as it is takes 29 % off its flow at 3.6 bar over the set: a relief from
  134.5 bar would have stayed shut. (c) A slow trim of the usual flow gives the program a memory; it swung U-300's loop when it was quick.

**3. T-502 `LIMITED`** is its treated gas's outlet: full (four cycles, 80,700 mol) from some 7,700 ticks and for good. K-501 should take it, and takes its set volume, 0.2224 m3/s, no more. The purge takes its own.
While the relief is open that is right: the loop has gas to spare, and it is item 2 again. After 17,000 the column takes all that comes (809 mol/s in, 807 out; the account does not move) and still says LIMITED now and then:
[COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 3, knows it. The review counts it a miss by the word: `absorberMisses` leaves PRODUCT_FULL out of what it calls away, but asks for the phase RUNNING, and the word makes the phase
LIMITED. **Built** (f012ff1d5): the review reads its own list alone. A full outlet as a limit only while it holds back a part of what arrives is option A there, for the column's thread.

## The three units' own reviews on their trains, with their outages (2026-12-28)

4a07e7286, each once, with the come-up limit `UP` lifted from 6,000 to 20,000 for the run and taken back. U-300 ran twice: its first run ended at phase 0's settling limit (24,000, lifted for the second), before any outage, for section 13 of
[NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md). Alone, a train draws from a source at the header's pressure: these do not try the header. "Back" is the three reports in a row; its limit is 24,000 ticks.

| Unit, outage | Loop's pressure through it, bar | The train on return | Back, ticks | Relief | Findings |
|---|---|---|---|---|---|
| **U-300**: solvent, 600 | 46.49 | | 3,600 | none reported | |
| make-up, 600 | 46.48 | 0.0525 kg/s, its usual | 1,800 | none reported | hydrogen at R-301 0.650 to 0.596, hottest bed 317.5 C |
| feed, 600 | 46.48 | | 10,200 | none reported | the diesel's sulfur, 225 ppm at the most, clears last |
| **U-400**: solvent, 600 | 138.23 | | 3,600 | 0 | |
| make-up, 600 | 138.18 | 0.629 kg/s, its usual | **ended** at 101 | 0 | **D-401 340.7 C on its 340** |
| feed, 600 | not reached | | | | |
| **U-500**: solvent, 600 | 130.7, 142.0 | | 3,600 | 0 | |
| make-up, 600 | 130.5; D-503 142.0 to 135.3 | 0.8065, its most; at 142 again within 500 | 1,800 | 0 | no oil pump stops |
| P-502, 1,200 | 130.5, 142.0 | | 8,400 | 115 kg | hottest bed 415 C; the relief as in the trace above |
| make-up, 3,000 | 130.5; D-503 142.0 to 132.1 | 0.8065, its most; at 142 again within 700 | 10,200 | 120 kg | P-502 stops at 1,301, P-501 at 2,801, as asked; hottest bed 422.6 C |

U-300 and U-500 pass. No limit but U-400's is crossed.

- **U-400's make-up outage.** The loop keeps its pressure and K-401 its flow; R-401's cold gas falls at once from 1.584 to 1.327 kg/s (1.526 to 0.901 on the old supply), and its hottest bed goes from 413 to 454 C (408 to 438).
  D-401: 323 C as it began, 324, 329, 334, 337, 339, and 340.7 as the make-up was back for 100 ticks; on the old supply 318, 322, 326, 331, 333, 336 and 338 at its peak. It is the open item of D-401's
  temperature in a loss of make-up, and it now shows in 600 ticks, not 900: the outage began 5 K hotter, D-401 still falling by 1 K in 600 ticks, and the bed went higher.
- **Marks:** U-300 11,759; U-400 11,101; U-500 10,201; clean reports from 18,600, 12,000 and 21,600. In their fills U-400 vented 36 kg and U-500 397.
- **Holds, U-500, none in the joined trials.** Five jobs of its 74-node hydrogen network cut off (4,100 to 4,500 passes, 7.3 to 8.2 million state calls each) and two spells of standing held, 2,000 to 2,600 and 2,700 to 3,000 ticks after the
  settings, as D-503 reaches 142 bar and first gives gas to D-501's empty loop. It came through by itself. Two of its saves, replayed once each, hold again, but with singular matrices where the run had cycles and stalls, so the
  replay does not show the run's fault. **Not traced.** Saves: `tmp/h2-low/snaps/u500-*`.
  - **Read since, nothing run** (the cut-off lines, the saves of 2,501 to 3,262 and the two replays' stored prints). The log names no fitting and no row, for a cut-off job or a hold; what follows is from the saves, and from the replays where it says so.

| Job or spell, tick of the world (the settings stand at 500) | Reaches D-503's 142 bar after | Had come | Steps accepted, refused | Passes a step tried | Last steps, s |
|---|---|---|---|---|---|
| 1: 2,400 to 2,500 | 15 s | 18.5 of 20 s | 105, 18 | 34 | 0.032 |
| 2: 2,450 to 2,500 | 5 s | 7.5 of 10 | 104, 18 | 35 | 0.023 |
| 3: 2,475 to 2,500 | at once | 1.8 of 5 | 108, 18 | 35 | 0.016 |
| 4: 2,475 to 2,487 | at once | 1.1 of 2.4 | 106, 18 | 35 | 0.009 |
| 5: 2,475 to 2,481 | at once | 1.0 of 1.2 | 151, 107 | 18 | 0.005 to 0.019 |
| Spell 2: 3,116, twice, then 3,120 | 6 s | not logged; its first two tries commit nothing or 0.8 s | not logged | | mode cycles 39, then 18 with 16 stalls |

  - **Every cut-off job had accepted steps, and all five end just past one event:** D-503 comes to the 142 bar of the valve that gives its surplus to D-501's loop. Before it the slices run through; behind it a step takes 0.005 to 0.03 s. The second spell starts 2 bar before the same event.
  - **What the valve opens into** (*measured* in the saves): K-501's suction line, four fittings of 1 kg, nitrogen at 23 bar, with K-501 shut. K-501 goes to 135 bar at a ratio of 3 at the most, so it takes nothing under 45 bar, and from there its whole 0.94 kg/s.
    Besides it only 0.027 kg/s can leave the line, by the purge. D-503's surplus is 0.61 kg/s, between the two: with K-501 shut the line fills to 142 bar, with K-501 on it empties. **Neither set of modes stands,** and the line holds a
    moment's gas. In the replays the passes go back and forth between just these two (0.027 and 0.966 kg/s through the valve, the suction at 45.3 bar). That it is the run's fault too is *inferred*.
  - **A standing fitting:** none, in the saves or the replays. **Swept ones:** in the second spell's replay, three of the suction line's, hydrogen into nitrogen; none in the first's. **The spillback of the make-up's train:** at its edge in all four saves,
    0.007 to 0.011 kg/s of 0.81, and it opens and shuts in the replays' passes; a second mode that flips beside the first.
  - **A form:** a compressor at its highest ratio passes what comes, at that ratio, instead of all of its volume or nothing: a mode between shut and its law, its suction held at the discharge over the ratio. A real one at that point runs on its spillback. The
    cheaper one is the plant's: D-501's loop filled past 45 bar at the suction before K-501 is asked to run. The jobs' accepted steps are lost each time: the hand-over of a cut-off job (not built) would have carried all five through.
- **U-400** stood held once, for one look at 9,001: a further fluid phase at 419 K and 143.5 bar in one network. U-300: none.
- One solve of U-500 took 24 s of process time as P-502 came back (13 steps, 5 refused).
- **U-400's outage traced** (2026-12-28; *measured* from the stored logs and the reactor's jobs in the saves). **The quench's fall is not what takes D-401 over its limit, so the quench on the compressor alone was not built.**

| | Old supply, passed | Train, stopped |
|---|---|---|
| The outage begins, ticks after the first oil | 15,800 | 10,200 |
| D-401 then, and its fall | 318 C, 2 K in 1,500 ticks | 323 C, 2 K in 1,500 |
| The quench's program | no signal, stands on its last sets | the meter reads 0, controlling |
| Quench, kg/s, before and in the outage | 2.13, 2.15 | 2.23 (*computed*), 1.87 |
| Gas to the top, kg/s | 1.526 to 0.898 | 1.584 to 1.320 |
| Hottest thermowell | 408 to 438 C | 410 to 454 C |
| D-401, 701 ticks on | 338 C, +20 | 340.7 C, +18 |

  - **The first difference** is the time: the train gives the oil its hydrogen later after the settings, and the review reaches its outage 5,600 ticks earlier in the unit's cooling. At the same age the old run's D-401 stood at 324. Neither unit was at rest.
  - **The second** is the meter. On the old supply the shut source took the make-up's network away, its meter had no reading and the quench held: that run was the quench on the compressor alone, by accident. On the train it reads 0 and the quench falls by 16 %.
  - **So the quench's fall costs the bed some 14 of its 44 K;** the other 30 come with the 0.63 kg/s of cold gas that is gone, whatever the split. D-401 rises as much with the quench held: with it the train would come to some 343 C (*inferred*, 323 + 20).
    The bed would stay near 440 C. It is worth building for the bed; it does not save the review.
  - What does is in the open item: each bed's quench on its temperature, or D-401 on an interlock.
- **What sets D-401's 340 C** (2026-12-28, *read*): neither its material nor a design temperature. It is a constant of the review (`HydroResidueReviewWorld.HOT_LIMIT`, b4eba2f71), from the plan of batch
  2026-12-23-test-world-hydroprocessing: the thermal cracking record starts at 613 K, and the drum, which holds residue for minutes, was to stay under it. Its comment, "its design's 340 C", means that.
  - **What it protects:** the oil from cracking. The record gives the residue 0.035 % a minute at 340.7 C, 0.040 at 343 and 0.064 at 350 (*computed*); D-401 holds its 5 m3 of oil some two to three minutes, so 0.1 % of it at 343 C. No wall, no
    hold and no trip hangs on it.
  - **The walls:** every vessel of the three units is placed in stainless steel (`HydroUnitRig.place`), which has no hot hydrogen limit here and overheats at 815 C. The chromium steel of the mod has 450 C at this hydrogen pressure (some 128 bar), carbon steel 205.
    So there is no better steel to give D-401, and no material, shape or sheet was changed. No run.
  - What is left is a choice of the review's: a line for the oil's cracking that a short upset may pass, or the one it has.
- **Open, not this package's:** the joined review has no outages and never had any ("outages left out" in the trials above says no more than that). There the solvent and the hydrogen come over lines between the units, so
  what is shut for an outage has to be chosen and built. Until then no outage tries the shared header.

### U-400 again, D-401's 340 C a finding at rest (02f5f2eb2)

Ruled 2026-12-28 (open to the owner's veto): in an outage and its return 340 C ends no run; the peak and what cracks are logged. On the way up it ends the run as before (the ruling does not name that phase). The limits `UP` and phase 0's
24,000 were lifted for the run and taken back. **It passes, with every outage.** Marks by 11,101 ticks after the settings; "back" is the three clean reports in a row, of 24,000 allowed.

| Outage, 600 ticks | Loop, bar | Back, ticks | Relief, kg | Hottest bed, C | Oil pumps' stops | Jobs cut off |
|---|---|---|---|---|---|---|
| Solvent | 138.2 | 3,600 | 0 | 422 | none | 0 |
| Make-up | 138.2; 145.1 once on its return | 2,400 | 14, on its return | 454 | none: the bed's interlock did not act | 0 |
| Feed | 138.2; to 145.2 on its return | 7,800 (old supply 6,000) | 207, on its return | 420 | P-401 twice, P-402 three times | **10** |

- **D-401 in the make-up outage:** 336.7 C in it, 340.7 on its return, over 340 for 200 ticks. At most 0.41 kg of the 4,920 kg of oil it held and passed in them cracked, 0.008 %.
- **The feed's return, cured since** (ba6545abd; [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 14: no job cut off, back after 6,000 ticks). Ten jobs of the loop's 48-node network are cut off and it stands held in three spells, the longest some 500 ticks of the 600 that end a run. The first spell starts in the outage's last 100 ticks. The old supply's run had none here.
  The jobs are not U-500's kind: 106 to 246 passes, 3.2 to 3.8 million state calls, so some 15,000 to 31,000 a pass (U-500's: 1,800), and three have no accepted step. While it stands held the oil pumps stop and K-401 has no flow. It came through by itself.
  The saves are kept (`tmp/h2-low/snaps/u400-feed-*`).

## Open items for the package after T

- **A compressor at its highest ratio passes what comes:** its suction stands at the discharge over the ratio and its flow is free up to its set. Right in kind (ruled 2026-12-28), a device mode of the engine; it shows in U-500's fill from empty. No permissive in the plant. If the owner has the loops filled by
  the compressors, it becomes this package's.
- **A cut-off job hands on its accepted steps,** so that the next try goes on where it stood.

## The state of package T (2026-12-28, 02f5f2eb2)

**Built and proved**

- U-600 (solvent), U-700 (sour water) and U-800 (hydrogen) with their lines, and an absorber in each loop. U-600 and U-700 pass alone (2026-12-26); U-800 passes alone at 22 bar (2026-12-28).
- The hydrogen at low pressure: the header at 22 bar, a make-up train in each unit.
- Network faults 1 to 8 and 10 to 13 of [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md) as far as each section says; each cure in its own commit with its test. The last picks of each passed.

**Measured on the trains**

| | Alone, with its outages | Last mark, ticks | In the joined world (9d81fda21, no outages) |
|---|---|---|---|
| U-300 | passes (4a07e7286) | 11,759 | 11,931 |
| U-400 | passes (ba6545abd) | 11,301 | 10,601 |
| U-500 | passes (4a07e7286) | 10,201 | 9,701 |

- The joined world came up whole, with three clean reports at 19,744 ticks, no hold and no job cut off. It is a trial. It has not run since the false sulfur's cure.
- **None of these is the review as it stands:** its marks are asked within 6,000 ticks and no unit on an empty loop makes that. The limit was lifted for every run.

**Open, with a form:** the wash tee's allowance (section 13's end there); a compressor at its highest ratio; the hand-over of a cut-off job; U-500's relief, by the make-up on pressure control and the search law's correction; the quench on the compressor's flow alone, for the bed; a full outlet as a limit (the
column's thread); the liquid that stands apart from a slow gas (section 10 there).

**Cured since:** U-400's cut-off jobs as its feed returns (section 14 there, ba6545abd).

**Open, not traced:** outages in the joined review; five left-out `ColumnTagsTest` cases on a balance of 1e-22 mol.

**Waits for the owner:** what gives the loops their first hydrogen: built holding it, which needs an exception to D54 and a saved field, or filled by their compressors, which needs another limit than 6,000 ticks for the marks. After that the final runs: every unit alone once, the joined world once.

## The purges' main has a relief (2026-12-30)

*Expected*: the line before X-801 has one way out that takes what comes. *It did*: every end of it had a set flow. In the seventh joined run ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.20) the units drew little hydrogen, X-801 took little feed, and the purges drove the line to 79 and 143 bar.

| End of the line | Set, kg/s | Asked or offered at tick 3,900 | At tick 4,700 |
|---|---|---|---|
| Raw hydrogen, the most it may give | 10.79 | shut, its supply at 25 bar | shut |
| U-300's purge | 0.0055 | 0.0113 | 0.0022 |
| U-400's purge | 0.0519 | 0.2852 | 0.0227 |
| U-500's purge | 0.0571 | 0.0706 | 0.0984 |
| X-801's feed | none: 9.1 on its sheet | 0.3614 | 0.1126 |

A purge's offer is what its boundary's check valve can give of its stock, so it may pass the unit's own set for a while.

**X-801 can not be told to take more.** Its feed's ask is no setting: `PurifierCut.wanted` replaces what the product's and the tail gas's lines took, so an adsorber whose product stands takes nothing. A spare on it, or its valve on the line's pressure, would fill the beds' stock with gas that has no way out.

**Built**: a relief on the purges' line, `HydrogenRig.PURGE_RELIEF`, a pressure valve to the fuel gas as each loop has one. It opens at 28 bar, by the loops' own rule from the raw gas's 25, so it never lets that out. Its line is 0.1 m: every purge with the spare at 53 m/s and 3 bar. The raw gas's valve stays as it was; it gives what the line lacks.

*Computed*, the two saved networks with the relief on them, on the solver as it stands: all three purges pass their offers, X-801 gets its ask, the line holds 28 bar, and 6 and 11 g/s go to the fuel gas.

*Measured*: `review-reaction-build` lays the line and makes every joint. The game test `hydrogen-unit` passes on it: U-800 alone, full product at tick 2,901, the import shut at 3,001, the relief shut all along. The joined world has not run with it.

## Tests

- `HydrogenUnitTest`: balances, purity and recovery, sizes made again, stored case. Each unit's test: its train's temperatures, that a stage less would be too hot, its frames' volumes and motors (`HydroChecks.compresses`). `HydrogenLinesTest`: the routes.
- GameTest `hydrogen-unit`: U-800 alone against a sink at the loops' demand: every joint made, first and full product, purity, recovery, the header over the import, the import shut, no hold.
- Then the units' reviews and the joined world, all on the 6,000-tick rule.
- **Run on the rebuilt supply (2026-12-28):** `select`'s 32 picks since 1ac458cf7, 147 cases, 6 failures, all in the units' own tests of the new numbers (the program's test inputs asked more than 1.2 times the make-up; U-800's heat gap was measured against duties it no longer has; the built coolers lose less than their allowance); those six classes again: 62 cases, 0 failures. The sizing runs were made by direct call: nothing moved on the three sheets but the added items and the make-up's line, 0.05 to 0.075 m in U-300 and 0.1 to 0.2 m in the other two.
- **`review-reaction-build`** (every unit built, nothing set) passes: the five units, the trains and the lines between the units, every joint made. The largest hydrogen network in it has 110 nodes and 115 pipes.
