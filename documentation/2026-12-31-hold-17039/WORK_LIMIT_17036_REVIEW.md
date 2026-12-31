# Network 17036: a job that never ends, and ice in a hydrogen loop (2026-12-31)

Diagnosis only; nothing is built. [M] measured on the owner's saves, log or a replay; [R] read in the code; [C] candidate, not proven; [E] hand estimate.

## Summary

**Expected.** With its oil feed stopped, the hydrogen loop should stay near 130 bar and 40 to 50 °C. The separator's oil valve shuts when the oil is gone. No line of this plant comes near 0 °C, so there is no ice.

**What happened.** Three faults in a row:

1. **Gas left through the separator's oil valve.** The separator D-402 held no oil but 2.8 m³ of water. Its level loop counts that water, which the oil outlet cannot take, so it kept the oil valve open and 2.1 to 3.7 kg/s of hydrogen went out, against 0.45 kg/s of make-up. The loop fell from 130 to 64 bar, its gas cooled by expansion to 269 K, and traces of ice formed in two fittings.
2. **A solver rule contradicts itself.** A fitting with 5.5 mL of oil dew in 1.64 m³ of gas is treated as standing full of liquid. With a trickle of heated gas through it, the step's equations and its booking state two different temperatures. Every step size is refused, and the job uses up its work limit.
3. **Ice in a fitting's stock is missing from a solver key.** This is the "Newton workspace structure changed" hold at tick 39,700.

**Proposal** (each for the owner's ruling; sections 2 to 4):

| | Fix | Effect |
|---|---|---|
| 1a | The level loop of a drum with a boot counts only the liquid its oil outlet can take | The oil valve shuts when the oil is gone. By calculation, not run |
| 2a | A fitting stands as liquid only where its liquid fills a tenth of its volume | The stuck job solves in 3 steps, none refused [M] |
| 3a | The solver key says whether the network holds solids | Removes the second hold; no result moves |

Recommended: all three. 1a removes the cause of the cold; 2a and 3a are faults that other plants can meet without it.

**Not run:** 1a in any form; the reloaded plant with 2a past this one job; the game, GameTests, regression, campaign; two of the seven hard cases.

## 1. The chain, in numbers

| | Tick 16,100 | Tick 36,700 | Tick 39,733 |
|---|---|---|---|
| Separator D-402: oil, m³ | 1.11 | 0.024 | 0.0016 |
| Separator: water, m³ (its boot holds 1.39) | 0.64 | 2.24 | 2.82 |
| Water drain valve | open, 1.11 kg/s | shut, set 0 | shut, set 0 |
| Oil valve's set, m³/s | 0 | 0.084 | 0.197 |
| Oil valve's flow, kg/s | 0 | 3.65 | 2.15 |
| Drum 16771 (compressor suction): bar, K | 139.6, 326 | 129.7, 322 | 64.9, 269 |

All [M], from the saves of 10:09, 10:39 and 10:46.

- The water drain is column 16774's feed valve, and its plan was 0 [M]. That column stood still because of the hold of 17039 [C: from HOLD_17039_REVIEW.md, not traced to this valve's plan].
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

## 5. Tools

Scratch only, in `tmp/hold-17036/`: the case, the traced solver copies, both forms (`srcB` = 2a, `srcC` = 2b), and the probes. If 2a is built, the case goes to `src/test/resources/fluid/jobs/` or, for its cost, to `tools/held-job-cases/hard/`.
