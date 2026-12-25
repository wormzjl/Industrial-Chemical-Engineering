# Reaction test world: hydroprocessing units

Purpose: a new world type, the reaction test world, with three hydroprocessing units, each with its reactor and its separation: diesel
desulfurisation, residue demetallation and desulfurisation, and two-stage hydrocracking of vacuum gas oil. Tested as modules first,
the reactor alone, then whole units, then built into the world. The column test world stays as it is.

Status: merged 2026-12-25 (0.44.11, 0.44.12). The owner approved the plan: "Start, and keep all in the reactor test world (not 3 worlds)". One world type holds the
three units.

Lane: thermodynamics (`DryCore`), column solver (`V3ColumnCalculator`), flowsheet, plant and test world; the fluid step if the performance package
needs it. Class: DEFECT for the seven faults, new content for the rest.

## Documents

- [HYDROPROCESSING_PLAN.md](HYDROPROCESSING_PLAN.md): the units and their numbers, seven faults found while planning, the packages and
  their order, my choices open to veto.
- [HYDROPROCESSING_REVIEW.md](HYDROPROCESSING_REVIEW.md): what each merged package did, measured, moved and left open.
- [HYDROPROCESSING_SHEETS.md](HYDROPROCESSING_SHEETS.md): the process simulator's sheets of the three units, the catalyst designs, the sizes.

## For the owner, nothing waits on these

- Column solver: the gas on a tray is evaluated at the whole tray pressure, with stripping steam only as a dilution. At its own partial pressure more strippers
  over 5 bar would start. The change moves every column's result, so it is not made here.
- A splitter on set flows whose inlet is empty now fails its sheet and names itself; before, it was silent.

Choices made without the owner's word, open to veto:

- **Beat:** reactors, purifiers, boilers, desalters and cooling towers end their cycles together, about every 5 s.
- **Start:** drums are held at 2.5 to 25 % of their height; the oil waits for 60 s of steady hydrogen and then comes at its full flow. U-400's D-402 and D-404 reach their
  levels some 7,000 ticks after the settings; no product waits for them. The column test world aims for the same 6,000 ticks.
- **Trips and alarms:** an oil pump stops at 490 °C in a bed; H-502's mark is no bed zone over 500 °C; R-501's hydrogen permissive stands at 0.6 and 0.4 of the sheet's flow; a nearly full drum
  stops the pump that feeds it over 85 % and lets it go under 65 %. NO FLOW is an alarm after 120 s, not a trip, on the column world's charge, wash and vacuum charge pumps. A unit's own low alarms stand through a start.
- **Machines:** a compressor at its motor's limit goes on and says CURRENT LIMITED. A side draw is cut to what its tray holds.
- **Purifier:** it keeps the beds' volume of product, 3 cycles of its line's flow at the least.
- **Fitting:** a fitting holds no more than its volume of a gas too. A frozen fitting does not thaw through an exchanger's wall.
- **Quench:** its flow is fixed by hand, not by a temperature loop.
- **Cost:** the plan's limit is not met: the three units take 14 % of one processor core, about five times the target.

## History

- 2026-12-23: planned on main 0.44.8. The laws were run on the test world's own streams (`tmp/hydroprocessing-plan/`).
- 2026-12-23: four reviews of the plan; second form with closed gas loops, purge-held pressure, larger charge heaters, a condenser on U-400 and
  smaller packages.
- 2026-12-23: a second check of the plan (exchanger bypasses, controls of the low-pressure drums, a start-up line on U-500). The owner moved the units
  into a reaction test world of their own.
- 2026-12-23: approved. Packages P1 (engine and sheet faults), P2a (U-300 in code) and PC (column solver faults) started side by side.
- 2026-12-23: P2a merged (`870695920`): U-300's catalysts, sheet, sizes and stored simulator case in code, within 10 % of the plan.
- 2026-12-23: PC merged (`f69c5f7b2`): a column whose trays hold one fluid as both phases is refused; a column over 2.5 bar that fails its cold start is solved at 2 bar
  and raised. 26 of 32 diesel strippers at 4 to 8 bar start, from 4. Its GameTests are due and wait for the final lane.
- 2026-12-23: P3a (R-301 alone) and P4a (the high-pressure loop) started.
- 2026-12-23: P1 merged: the five engine and sheet faults (1, 4, 5, 6, 7) are fixed, all three sheets run steady on the code. P2b (U-400 and U-500 in code) started.
- 2026-12-23: P3a merged: R-301 alone at full size gives the sheet's numbers headless and in the game (0.077 ppm sulfur, first bed +8.39 K).
- 2026-12-23: P4r, first of three proofs merged (`9864ad592`): U-300 stands in a test plot, 10 units and 23 lines, every nozzle joined. Nothing has flowed.
- 2026-12-23: P2b merged: U-400 and U-500 as sheets, catalysts and sizes in code, both steady fresh and at 1,000 h; the bed solve two to five times faster with equal bits.
- 2026-12-23: fault 8 (a flow set upstream of a pressure valve) fixed and merged with the headless gas loop. Main 0.44.9 merged in.
- 2026-12-23: owner: a placeholder purifier in the recycle loops (package PG), and "merge when fully done and optimized": the merge into main needs no further word.
- 2026-12-24: PG step 1 built, for review: the adsorber set is a gas purifier in the simulator (99 % of the hydrogen, 0.1 % of the rest), and the three sheets, sizes and stored cases stand on it. U-400 runs 16 to 18 K cooler; the hydrogen lost falls to 3.4, 19.6 and 20.6 mol/s. Step 2, the unit in the world, waits for the owner.
- 2026-12-24: PG step 1 merged (`b7af8d499`): the adsorber set purifies gas in the simulator and on the three sheets; hydrogen lost falls by half to two thirds. One test is red, `HydroLoopWorldTest`: fault 12.
- 2026-12-24: PG step 2 built, for review: an adsorber set in the world is the gas purifier. Alone at U-400's full rate it gives the sheet's streams headless and in the game; with a compressor that takes less, the purge opens and the drum stands at 146 bar. Page, DCS tile, facts, GameTest `hydro-purifier`.
- 2026-12-24: P3b built: R-401 and R-501 alone make what their sheets say, headless and in the game. R-502 is red headless: the bed table does not see the oil's nitrogen (decision open).
- 2026-12-24: PG step 2, the review's findings fixed: Apply sends the product pressure, a compound that boils on its way gets its table, a refused feed shuts its valve; the plant sheet's tile is taken out.
- 2026-12-24: PG step 2 merged (`48c980e32`) after a review with two blockers fixed: the adsorber set purifies gas in the world. P3b's tests are in: R-401 and R-501 match their sheets fresh, aged and in the game; R-502 matches in the game.
  Red on this branch: `HydroLoopWorldTest` (fault 12) and R-502 headless (fault 13), both being worked on.
- 2026-12-24: fault 13 fixed (a bed's table is asked again when the nitrogen moves its cracking rate by 5 %) and P3b complete: R-401, R-501 and R-502 alone make what their sheets say. Open: a band for sulfur, and a line's first fill at default contents.
- 2026-12-24: P3b complete (`506733b1f`): R-401, R-501 and R-502 alone match their sheets fresh, at 1,000 h and in the game. Fault 13: the nitrogen band is in, the sulfur band follows. Red on this branch: `HydroLoopWorldTest` (fault 12) alone.
- 2026-12-24: fault 16 found and its cause read: a recompile fills the junctions with every unit port shut. Being built (form P); fault 9's question to the owner waits for its numbers.
- 2026-12-24: faults 12 and 10 traced, nothing built: two separate faults, each with a small change proposed in the review; the 0.025 m start (run D) is a third.
- 2026-12-24: U-300 whole merged (`c34b7d019`): the diesel unit with its purifier builds, joins and starts by itself, and passes three upsets on the scratch forms of faults 9 and 18. Fault 14 (a level loop on a column's feed) is fixed. On the committed engine its reviews wait for faults 9, 16 and 18. Faults 12, 10, 16, 18 and 11 are being built. Red on this branch: `HydroLoopWorldTest` (fault 12).
- 2026-12-24: fault 11 (a cooler colder than its air) fixed and merged (`cbdd848e9`). Fault 9: keeping the contents (K) and re-sizing alone (R) are withdrawn; both leaned on buffers that a start on gas had left too small. Measured next: a tenth of the size, sized on what it holds.
- 2026-12-24: a band for the oil's sulfur (5 %, where a zone treats). R-502 asked 9 tables for 4 while its line filled; a floor of 10 ppm ends that.
- 2026-12-24: faults 12 and 10 built (a layout leaves out what the smallest phase would not miss; the held gas trial decides where it proves or converges); the loop test measures its own balance and is green. Open: coking seed 621 holds earlier.
- 2026-12-24: faults 12 and 10 merged (`ca41ccb26`): `HydroLoopWorldTest` is green, no test is known red on this branch. Of the 68 watch seeds 5 hold, 8 on main 0.44.10.
- 2026-12-24: U-400's rig stands, joins and is cabled (`b4eba2f71`), not started. Fault 15 (a first fill with default contents) fixed (`72ebc1e3a`). Fault 9: a tenth of the size, sized on what it holds, is the best form so far; it meets fault 19, steam with a trace of oil refused at its dew point.
- 2026-12-24: faults 16 (a rebuilt island fills on the laws it last ran) and 18 (no flow valve stands open above its set) merged (`69e08735f`). U-300 passes with them and a scratch form of fault 9; on the committed engine alone its start is not run yet.
- 2026-12-24: fault 16's second cause (a fill holds its flow valves to their sets) merged (`9cd1cbb0f`). U-300 runs its whole review on the committed engine; its mass closes within 1e-6. After the feed's outage K-301 needs some 19,000 ticks to come back, which fault 9's fix ends. Watch seeds: 63 of 68 clean, main 60.
- 2026-12-24: fault 20 (each coupled set of junctions solved by itself) fixed and merged (`be9b0ccb0`): U-400's first start no longer holds, and the balance takes a half to a hundredth of the flow evaluations. U-500's rig stands, joins and is cabled (`e0db0d239`), not started. The units' make-up holds the separator's pressure from below.
- 2026-12-24: merged: the make-up by the separator's pressure and the compressor's shortfall (`3d7c7f7d7`; U-300 passes with both upsets, K-301 back after 614 ticks for some 26,000), faults 17 and 22 as one rule (`8c876533a`), fault 19 but for the flush's limit (`34aa42a9c`). On the merged branch `CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot` is red since `9bbad06ee`: the fill of fault 16 asks the whole island whether its balance converged. Being fixed.
- 2026-12-24: P7, the reaction test world, built: its own preset, all three units in a row, one Control station each, starts in turn. `review-reaction-build` passes; the starts together wait for the units. A cable planner fault (a fifth joint on a cable cell) is fixed with it. Fault 21's memory growth fixed and merged (`d02f7ddfc`).
- 2026-12-24: fault 21 (steam into empty drums) fixed and merged (`4e571071f`). Red on the merged branch: `CoupledSetsTest.anIdleSetLeavesTheOthersTheirRoot` (since `9bbad06ee`) and `CondensingSteamTest.steamMeetsColdWaterAboveAnEmptyDrum` (one stalled pass at 19 s; green on its own branch). Put to the owner: whether the fittings that stood before an edit keep what they hold (D45), which U-500 needs.
- 2026-12-24: the owner's answer on kept contents: a poor fill "should work", and units such as the purifier have to divide the networks. D45 stands. An edit now ends at a purifier, reactor, boiler or desalter (fault 27); why the fill does not converge and why the step does not recover from it are with one thread each.
- 2026-12-24: merged: fault 27 (`43f50fde0`) and fault 15's second half with two faults of the cut units' outlets (`d54b78ce4`): U-300's sulfur after the feed outage peaks at 32 to 41 ppm for 742 and 941. New: 28 (a loop on a slow process never settles), 30 to 33. U-500 reached its first oil on the merged engine in one of three runs, and that run ended there at its time limit.
- 2026-12-24: merged: fault 28 (`b8e8d185a`: a control loop waits for the answer of a slow process; to prove in the game on the yard's cascade and on U-400) and fault 31 (`44d1624d5`: a reactor's inlet pressure moves with the plan, no edit).
- 2026-12-24: P8 begun: the reaction world's soak (`tools/column-soak`), the engine's level laws take a boot's level, U-300's boot on a level valve; U-300 starts to its end in the world's own path (its last step read a balance no world books). Open: the recycle loop's swing of 0.09 bar, which keeps its networks awake.
- 2026-12-24: P8, a settled unit made cheaper: the recycle loop no longer swings (fault 38), no phases are asked for a mixture that stands, one heat curve an interval and a stream (fault 40): U-300 at rest costs 1,539 samples for 2,387. Three of its lines still move, because the unit itself is still settling.
- 2026-12-24: U-400 whole (column thread): faults 34, 35, 44 and 47 fixed; its boots on level valves, its make-up on D-402's pressure, its oil interlocked with the hydrogen. With form V it passes from cold through the feed outage, and starts and stands on 1,000 h old catalyst.
- 2026-12-24: the first review of the merged diff (12 findings, none loses mass or a fact; ten fixed, one with the column thread as fault 47, one refuted); fault 46 merged (`2f2238f34`); fault 48: a loop switched on takes over where its valve stands.
- 2026-12-24: **owner decision: a pipe fitting passes on the liquid that no longer fits once gas replaces it** (fault 9, form V; changes D46 of 2026-10-13, whose fixed mass stays for a fitting's own boiling and for gas after gas). U-400 comes through its feed outage undisturbed, twice. Merged; U-300 and U-500 to run with it.
- 2026-12-24: the second review's nine findings on the test world (column thread), all fixed: every unit is fitted from the first ticks and only the processes queue, a player is told by name which unit did not start, the oil interlock is a saved control in U-300 and U-400 (90 % of the hydrogen: at 95 % it tripped in U-300's own start), both reviews check every level loop and the feed's rate. Hydrogen under half of the sheet's stops the oil after one cycle; a bed without its recycle gas still reads 476 °C at once, since beds hold no heat in the model. Open: idle units' port networks never rest (fault 39).
- 2026-12-24: the second review of the merged diff (22 findings, all confirmed, none loses mass or a fact): the engine's and the controls' are fixed, the test world's are with the unit threads. All units cycle on one 5 s rhythm: U-300 and U-400 together cost a third less.
- 2026-12-24: the phase check of a split asks its question once: a solve of the two hydrogen loops is 14 and 19 % shorter, the results the same to the bit.
- 2026-12-24: fault 55 fixed (found by the U-500 thread): a failed second start is not repeated at every step size; R-502's first oil takes 26 s of solving in place of 45.
- 2026-12-24: faults 57 and 58 fixed, both met by the first run of all three units in one world: a purifier no longer gives a trace it does not hold, and a fitting whose gas passes its dew point starts from its own flash; R-502's first oil takes 8 s of solving in place of 27.
- 2026-12-24: fault 53 fixed (found by the U-500 thread): a unit's products leave in the order they were made, so a reactor passes its gas on when its oil stops.
- 2026-12-24: fault 52 fixed (found by the U-500 thread): a reactor's inlets move their pressures together, so its quench no longer ends for good when the bed's drop falls. Affected tests since `e66211236`: 5,824, none failed.
- 2026-12-24: faults 59 to 62 fixed: the first oil of R-501 and R-502 passes at the step it is asked for, a drum's outlet full of water and gas no longer holds its start; the purifier keeps a stock of product, so its compressor starts in one step.
- 2026-12-24: **owner decision: no scripted start of any plant, in this world or the column test world; each unit, its fractionator included, runs within 5 minutes of normal play (6,000 ticks), settled or not.** The step lists go; a reviewer looks for what made them necessary.
- 2026-12-24: columns start by themselves: a level loop waits for its drum without feed data, side draws are cut to what their trays bring, the column test world has no start (settings at once, both units side by side; crude column fed at t=5,920), control examples 6 and 7 are on from the build, a hold passed over by a select waits for no answer.
- 2026-12-24: the column test world's controls: a Control station for the vacuum unit, a NO FLOW alarm on the three charge and wash pumps, low alarms that sound only after a good reading; a column's receiver no longer shrinks with its make; a missing reading no longer stays in a program's loop.
- 2026-12-25: U-500 comes up by its own controls, up whole 5,585 and 5,685 ticks after its build, and comes back from three outages with no network held (faults 91, 92, 99 and 100 fixed).
- 2026-12-25: faults 90 and 93 to 98 fixed (a drum's boot in the fast Jacobian, water-filled lines, an exchanger's outlet past its other stream) and faults 100 to 102 (traces that bounded a network's step, the start after a valve opens, a stalled fitting started as steam). U-300 is up whole 4,557 ticks after its build, U-400 5,801; both units' and U-500's branches merged.
- 2026-12-25: the unit runs fail on a late mark and on a trip that does not come; the reviews' readings left `HydroUnitRig` (`RigWatch`).
- 2026-12-25: fault 104 fixed (a small valve that opens was started wide open: U-400's slice of 41 s takes 6); the unit runs fail on a late mark and on a trip that does not come; the code guide checked against the batch.
- 2026-12-25: the last runs on the merged code: the build batch, the three units together, each unit with its outages and the column test world's reviews pass; `review-reaction-build` measures rest in place of a count of solves.
- 2026-12-25: fault 105 (dust reported as an overdraft). The final lane passed on `37963c9e2` but for chain-100, which moved with fault 12 and is recorded again.
- 2026-12-25: merged into main as 0.44.11, the owner's choice of version. Nobody has looked at the new world in a client yet.
- 2026-12-25: after the merge, owner: "try optimize but don't go too far": a slice's first step sizes are given up after 3 failed passes (`50b4246e0`). U-400's solves over 5 s after its two outages: two for four, 9.0 s at the most for 12.1. Merged into main as 0.44.12, the owner's choice of version.
