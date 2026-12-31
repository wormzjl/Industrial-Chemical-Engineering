# Network 17036: a job that never ends, and ice in a hydrogen loop (2026-12-31)

Sections 1 to 4 are the diagnosis, section 5 compares the plant with its design, section 6 is what was built the same day ("Build all three"). [M] measured on the owner's saves, log or a replay; [R] read in the code; [C] candidate, not proven; [E] hand estimate.

## Summary

**Expected.** With its oil feed stopped, the hydrogen loop should stay near 130 bar and 40 to 50 °C. The separator's oil valve shuts when the oil is gone. No line of this plant comes near 0 °C, so there is no ice.

**What started it.** Not this network: the hold of 17039. Every feed of the plant stood at its design; the outlets into 17039 and the column behind it were shut (section 5). That hold is fixed (HOLD_17039_REVIEW.md, section 9).

**What happened then.** Three faults in a row:

1. **Gas left through the separator's oil valve.** The separator D-402 held no oil but 2.8 m³ of water. Its level loop counts that water, which the oil outlet cannot take, so it kept the oil valve open and 2.1 to 3.7 kg/s of hydrogen went out, against 0.45 kg/s of make-up. The loop fell from 130 to 64 bar, its gas cooled by expansion to 269 K, and traces of ice formed in two fittings.
2. **A solver rule contradicts itself.** A fitting with 5.5 mL of oil dew in 1.64 m³ of gas is treated as standing full of liquid. With a trickle of heated gas through it, the step's equations and its booking state two different temperatures. Every step size is refused, and the job uses up its work limit.
3. **Ice in a fitting's stock is missing from a solver key.** This is the "Newton workspace structure changed" hold at tick 39,700.

**Fixes, all built** (sections 2 to 4 and 6):

| | Fix | Effect |
|---|---|---|
| 1a | The level loop of a drum with a boot counts only the liquid its oil outlet can take | The oil valve shuts when the oil is gone [M, on a loop stated by hand] |
| 2a | A fitting stands as liquid only where its liquid fills a tenth of its volume | The stuck job solves in 3 steps, none refused [M] |
| 3a | The solver key says whether the network holds solids | Removes the second hold; no result moves |

**Also:** a network with a completely full let-down drum could use up its work limit too: a fourth fault, diagnosed and fixed in section 7.

1a removes the cause of the cold; 2a and 3a are faults that other plants can meet without it.

**Not run:** 1a in a whole plant (the reload has no control boxes); the game, GameTests, regression, campaign.

## 1. The chain, in numbers

| | Tick 16,100 | Tick 36,700 | Tick 39,733 |
|---|---|---|---|
| Separator D-402: oil, m³ | 1.11 | 0.024 | 0.0016 |
| Separator: water, m³ (its boot holds 1.39) | 0.64 | 2.24 | 2.82 |
| Water drain | 1.11 kg/s | 0 | 0 |
| Oil valve's set, m³/s | 0 | 0.084 | 0.197 |
| Oil valve's flow, kg/s | 0 | 3.65 | 2.15 |
| Drum 16771 (compressor suction): bar, K | 139.6, 326 | 129.7, 322 | 64.9, 269 |

All [M], from the saves of 10:09, 10:39 and 10:46.

- The water drain valve 5290 asks for 0.021 m³/s; behind it stands the check valve into 17039, which takes nothing while 17039 is held [M]. (The first version of this review said that the drain is column 16774's feed valve. That was wrong: that valve is 2351, on the line of the let-down drums.)
- The oil outlet draws water only over a weir 1.0 m high, under which 19.7 m³ fit [M]. The 2.8 m³ of water can never leave that way.
- Expansion explains the cold: 322 K x (64.9/129.7)^0.286 = 264 K; the drum stood at 269 K [M].
- The ice is 0.6 mg in fitting 3511 (271.9 K) and 4.5 mg in fitting 3524 (270.5 K) [M].
- A real drum would hardly cool: 41 m³ built for 150 bar weighs some 70 t, about ten times the heat capacity of its gas [E]. The mod's vessels have no steel in their energy balance. That is a simplification of its own and is not proposed here.

## 2. The level loop (`runtime/control/HoldLaws.level`, `LevelRead`)

The loop asks for the flow that takes the level to its set (2.5 % of the height, 1.78 m³ with the boot): the valve's own mean flow, plus the volume over the set shared out over the horizon ([R] `InventoryControl.target`). Two things go wrong:

- the volume counts water under the weir, so it stands 1.0 m³ over the set for good;
- the valve's own flow counts gas as if it were liquid that left, so each decision keeps the last opening and adds to it.

| Option | What it does | Cost |
|---|---|---|
| **1a (recommended)** | The loop on the body of a drum with a boot counts the oil and the water over the weir. With 0.002 m³ against 1.78 the valve shuts within a few decisions | The loop then differs from the total level the gauge shows. References of drums with boots may move |
| 1b | Only liquid counts as outflow | Not enough alone: the 1.0 m³ of water still holds the valve open |
| 1c | The plant gets an oil layer switch, as the solvent drums have (`HydroControls.skim`) | Cures this plant only; a player's plant meets the fault again |

## 3. The refused steps (`science/fluid/network/PhaseActiveSet`, `PassiveStepSolver`)

The last save's job (`loop-39733.json`, 73 nodes, 4.8 s of play at time factor 4) repeats the fault on every replay [M].

- Fittings 2325 and -14349 are the two ends of an exchanger's 614 tubes. Fitting 2325 holds 1.6416 m³ of gas and 5.5e-6 m³ of oil [M].
- `arrives` asks only whether a liquid phase is there, not how much ([R]), so it sets the whole stock, gas included, aside as standing liquid.
- Gas then creeps through at 0.1 to 3.4 g/s, under the 3.4 to 4 g/s a gauge resolves. For such a flow the equations blend in what passed last, and the booking takes what arrives alone ([R] `StepEquations.stays`).
- The solver allows one restatement on what arrives. It reads the donor's temperature and leaves out the exchanger's heat ([R] `arriving`): 380 K, where the tubes deliver about 475 K. The rows miss by 0.03 to 0.18, and the limit is 1e-8 [M].
- 4, 2, 1 and 0.5 s are refused alike [M]. A smaller step does not help, because the contradiction does not depend on the step.
- In the game: 6.4 to 6.6 million state calls and 307 to 331 passes a job, no step accepted [M, log].

| Option | This job [M] | Other cases [M] | Remarks |
|---|---|---|---|
| Today | no end within 2.6 million calls | | |
| **2a (recommended)**: under a tenth of the fitting's volume, a liquid does not stand; the gas sweeps the fitting | 3 steps, 0 refused, 926,000 calls | 23 of 23 stored and 5 of 5 hard cases: same steps, passes and iterations | Uses the tenth a fitting is already let stand over its volume. A fitting with real liquid behind a heater can still meet the contradiction |
| 2b: under the flow a gauge resolves, a fitting mixes | 3 steps, 0 refused, 1,077,000 calls | 10 of 10 tried: the same | Would make two special rules unnecessary (`overtaken`, `turned`). Fittings collect gas: fitting 2334 ends with 8.4 kg against 0.6 |

The two forms end 0.3 bar apart (63.46 and 63.14 bar at 2325), so the choice moves results. Both were scratch copies; neither is in the source.

Of 2a's 926,000 calls, 829,000 are the same start-of-job solve done four times. Two of the repeats come from the lines the ice closes; without the ice the job costs 557,000 [M].

## 4. The key (`PassiveStepSolver.WorkspaceKey`)

- With solids anywhere in the network, every node has three more rows. The row count looks at each node's state and its stock ([R] `hasSolids`); the key looks at the state alone ([R] `phaseCode`).
- A fitting whose stock stands aside shows what passes over it, so its ice is in the stock alone. The solver then takes a workspace of the wrong size.
- Shown on `tee-at-a-tank.json`: solved clean, then with ice in one fitting's stock, the second solve fails with the log's exact message, and so in the other order. With the ice in the state too, both solve [M].
- That fitting 3511 or 3524 was in this condition at tick 39,700 is [C]: no save holds that tick.

3a puts `hasSolids` into the key. It rests on no assumption and moves no result.

## 5. The flows against the design

The owner asked whether an upset elsewhere caused this. It did. The design is each unit's stored simulator sheet, run again (U-400 settles, and gives the plant's own constants). Flows in kg/s, from the save at tick 36,700 [M].

| Everything that comes in | Design | Tick 36,700 |
|---|---|---|
| Oil feeds: U-300, U-500, U-500 recycle | 22.71, 26.40, 39.98 | 22.63, 26.28, 39.83 |
| Lean solvent, U-400 | 14.11 | 14.11 |
| Wash waters: U-300, U-400, U-500 | 0.721, 1.80, 2.88 | 0.721, 1.80, 2.75 |
| Make-up hydrogen: U-300, U-400, U-500 | 0.063, 0.391, 0.557 | 0.063, 0.451, 0.513 |
| **Residue feed, U-400** | **31.97** | **0** (31.86 at tick 16,100) |

| What goes out of the three units | Design | Tick 36,700 |
|---|---|---|
| **Separators' water: U-300, U-400, U-500** | **0.721, 1.82, 2.89** | **0, 0, 0** |
| **Let-down drum D-403's oil** | **29.3** | **0** |

| U-400's hydrogen loop | Design | Tick 36,700 |
|---|---|---|
| Separator's oil valve | 1.51, oil | 3.65, mostly gas |
| Flash gas of D-404 | 0.055 | 1.76 |
| Recycle gas | 5.36 | 2.71 |
| Hydrogen to R-401's top | 3.58 | 0.81 |

The order of events:

1. **Tick 30,400:** 17039 is held. Its check valves fill and then take nothing [M].
2. **About 32,250:** U-400's separator drain stops: 1.6 m³ of water at the wash's 1.8 kg/s, counted back from 36,700 [E]. The drains of the other two units end at the same network.
3. **32,500:** column 16774 (T-402) takes no more feed: its own sour water has nowhere to go [M]. D-403, before it, fills.
4. **About 34,400:** D-403 passes its high mark and the interlock stops the feed pump P-401 [E for the tick]. The save's permissive says so: `hydrogen` 1, `drum_full` 1 [M]. Hydrogen did not trip it.
5. **About 35,400:** the separator's water passes the level loop's set, 1.78 m³ [E]. From here the loop holds the oil valve open whatever the feed does, and gas leaves.
6. **36,700:** D-403, a drum for 6 bar, stands full of liquid at 129.8 bar [M].

So 1a is no cure for the upset. It keeps a stopped water drain, whatever stops it, from emptying a hydrogen loop.

## 6. What was built

- **1a** (`LevelRead`, `HoldLaws`, `FluidWorldAuthority.levelRead`): a loop whose actuator is on the line of a drum's oil outlet leaves out the water between the boot's capacity and the weir. While the boot holds its water, and for the water over the weir, it counts what it did, so a drum in normal operation is unchanged. A loop on the boot, on the water outlet, or on a drum's inlet is unchanged too: the solvent drums stand full of water solution. On the save's graph the oil valve 5554 is found and the drain 5290 is not [M].
- **2a** (`PhaseActiveSet.arrives`): under a tenth of the fitting's volume, by the liquid its whole stock holds, a liquid does not stand.
- **3a** (`PassiveStepSolver.WorkspaceKey`): one more part, whether the network holds solids.

| Check | Result [M] |
|---|---|
| The stuck job | 3 steps, 0 refused, 926,321 state calls; before, no end within 2.6 million |
| 23 stored cases and all 7 hard ones | Same steps, passes and iterations as before |
| Selected test classes | 621 picked, 2,570 tests, none failed; no reference moved |
| Last save (tick 39,733), reloaded | 17036 passes its held job and goes on to 40,000, no new hold, in the 7 minutes the run was given |
| Earlier save (tick 36,700), reloaded | **Still held on its work limit at 37,100, 37,200 and 37,300**, for another reason (below); it creeps on between |

**Left: a full let-down drum.** The job at 37,100 is cut (`tools/held-job-cases/hard/let-down-drum-full.json`) and fails the same way on replay. Section 7 has the cause.

New tests: `LevelReadTest` (two), `CheckLoopLawTest.theOilValveShutsWhenOnlyWaterIsLeft`, `FittingVolumeTest.aGasWithADewDoesNotStand` and `iceInAFittingsStockAloneIsAnotherSystem`. The stuck job is `tools/held-job-cases/hard/hydrogen-loop-gone-cold.json`: at 926,000 calls it is too dear for the lane.

## 7. The full let-down drum

**Expected.** D-403 is full of oil at 120 bar and its outlets lead to a stopped column. Its oil line and its gas line meet behind their valves. Both are full of the same oil, so nothing flows round that loop.

**What the engine does [M].** It finds 29.7 kg/s round the loop, out of the oil outlet and back in by the gas nozzle, with no pump:

- Every line of a vessel starts at the height of the vessel's floor. The oil outlet's pressure has the weight of the liquid over it added; the gas nozzle's has nothing added ([R] `PortStreams.portHead`). For D-403 that is 15.7 kPa, 2 m of oil.
- With gas in the gas line this is right to about 1 kPa. With oil in it, the loop has 15.7 kPa that no liquid gives.

The gas valve then has no position that lasts:

1. Shut, the 1.7 L fitting before it holds a quarter gas, stands lighter, and gives the valve 134 Pa forward: it opens.
2. Open, the 15.7 kPa drive 29.7 kg/s backwards: it shuts, and the search is back at 1.

The solver stops at the repeat, at 4 s and at 2 s alike.

**Second thing in the same job [M].** Without the alternation the first step solves, and the job then stalls on D-404, 99 % full, which fills to the brim while the separator's oil valve blows 2.8 kg/s into it. The reload has no control boxes, so that valve stays open; fix 1a shuts it. With it shut:

| Rules | The job with the oil valve shut |
|---|---|
| Today | fails, no end within 1 million calls |
| Option A | solved, 376,000 calls |
| Option B | solved, 611,000 calls |
| Option C | solved, 436,000 calls |

So 1a alone does not cure this hold. That D-404 can stall a job at an open valve is left as it is; why Newton stalls there is not traced.

| Option | What it does | 31 stored and hard cases [M] |
|---|---|---|
| **A (recommended at first)**: a full drum's gas nozzle has the liquid's head | Where a vessel holds no gas, its gas nozzle gets the oil outlet's head. The overflow nozzle has the same rule for the same reason. One line in `PortStreams.portHead` | 30 the same; `hydrogen-loop-gone-cold` takes 778 iterations for 766, same steps and passes |
| B: a valve that ran backwards once stays shut for the solve | Ends the search only; the 15.7 kPa stay, and a loop without a valve would run on them | 31 the same |
| C: every gas nozzle at its real height | The most exact: the gas in the line weighs too. Moves every plant's gas lines by up to 1 kPa | Of the 23 stored, 8 change their iterations; hard ones not run |

A leaves one gap: while a drum holds its last litre or two of gas, less than its gas line, the head is still missing.

That the game's own work limit hold at tick 38,500 is this fault is [C]: D-403 was full then, but no save holds that tick.

**What was built (2026-12-31).** The owner chose option A. It does not hold up, and nor do two corrected forms of it; the valve rule was built in its place. All [M]:

| Form of the head | The job | What it breaks |
|---|---|---|
| A as proposed: the gas nozzle gets the head | solved | `EmptyTankFillsTest`: the side nozzle has no head, so 7.8 kg/s run for good through a full tank at rest |
| Every nozzle gets it, over the last hundredth of the volume | solved | 8 tests. A full tank reads the pressure at its top, 9.8 kPa a metre under what five of them state; in one a feed no longer enters |
| The bottom outlet loses it, over the last hundredth | solved, 31 of 31 cases the same | `RigidVesselTest`: a full tank on a 9.5 m leg stands at 8.4 kPa and does not boil at its top, as it must |

A vessel has one pressure. For a full one it is the floor's in some tests and the top's in others, and no rule at the nozzles serves both. That needs a ruling of its own on what a full vessel's pressure means; nothing of it is in the source, and the 15.7 kPa stay.

Built: option B, made narrower (`PassiveStepSolver.ShutBack`). Where the pass search comes round to a pass it has solved, it gave up. If a valve had opened again there after it ran backwards, the solve now goes on with that valve shut for the step, once a valve. Every solve that did not come round is the same to the bit. As first proposed, B also shut a valve that finds a forward flow when it opens again.

| Check | Result [M] |
|---|---|
| The job with the oil valve shut, 20 s | 66 steps, 2 refused, 716,000 calls; before, no end within 1 million |
| 23 stored and 8 hard cases | All the same |
| Test classes that the rule reaches | 602 picked, 2,476 tests, none failed; no reference moved |
| Save of tick 36,700 reloaded, oil valve shut | 17036 runs from 36,700 to 38,600 with no hold; before, held at 37,100, 37,200 and 37,300 |
| Last save reloaded | Goes on to 40,000, as before |

New: `FittingVolumeTest.aFullTanksGasValveWithNoLastingPlaceStandsShut`, three nodes; the job as `tools/held-job-cases/hard/full-drum-gas-valve.json`. `let-down-drum-full.json`, with the oil valve open, still fails on D-404.

**Main.** 0.47.4 is merged into the branch. Its new cases give the same design flows as section 5, stream for stream.

## 8. Tools

Scratch only, in `tmp/hold-17036/`: the traced solver copies, both forms (`srcB` = 2a, `srcC` = 2b), and the probes (`CutAt` cuts a job from the middle of a reload, `Follow` follows one network, `Shut` solves a case with other valve sets, `Design` runs a unit's sheet, `Ends` lists every equipment line of a save).
