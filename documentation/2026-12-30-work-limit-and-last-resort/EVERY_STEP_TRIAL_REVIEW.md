# Trial T: the pressure and flow model on every step (2026-12-30)

A trial in `tools/engine-probe` only; nothing under `src/` changed. Marks: **[M]** measured, **[R]** read in the code, **[C]** candidate, not checked.

## Summary

- **The model can carry every step it closes on, with today's result.** In its best form it solves 29 of 29 cases and 19 of 19 saved jobs. No vessel ends over 1 % off and no end flow over 6 % off. It takes x0.51 of today's state calls on the cases and x0.90 on the jobs [M].
- **It does not close on every step.** On the cases 103 of its steps stood and 73 were refused; the exact solver took those [M]. The gain is all in the first kind:

| Cases (best form) | Number | State calls against today |
|---|---|---|
| Every step stood | 13 | x0.06 |
| Some stood | 10 | x0.45 |
| None stood | 6 | x1.09 |

- **The vessels' rows and the secant are not enough.** With them (forms b and c) the many-step cases come back to today's step counts, but 11 and 12 cases still have a vessel over 1 % and 15 and 11 an end flow over 6 %. The secant's cheaper bookings (`secantRounds` 0) save nothing: x0.27 for x0.26, same errors [M].
- **What closed the gap is the fluid at the step's end** (T6): after each booking the model is stated again on what the step was booked to end with. At the exact step's end the model's rows then close to about 1e-8 Pa [M], so its laws are the engine's; what was off was the fluid they were read on.
- **As a last resort only** (where the exact step fails first), the same form solves everything within the bounds at x0.75 on the cases and x0.92 on the jobs. One case is dearer than today, by 6 %. bottoms-pump-starts, x2.26 in run 2, is x0.30 [M].

**Reading for package C.** Build the last resort first, with T6 in it. It has nearly no way to make a job worse, and it is the same code a first stage would use. Do not build the first stage yet: half of the jobs cost more with it (9 of 19), because a step that does not close pays for its rounds and then for the exact step. It is worth taking up when the three items below are solved.

**What C must take over from the trial:**

1. **T6 with the vessels' rows**, at most 8 rounds, a step refused where they do not stand. Run 2's options alone are not enough (bottoms-pump-starts).
2. **The acceptance test on the full fittings' stock.** What the booking passes on from a full fitting must be what the flows were solved with. Without it a vessel took 119 kg more than its lines reported, and ended 55 % off in pressure [M].
3. **A refused try must leave no trace.** The step solver uses up `keepOpen` and `fillsFirst` at its start [R]. Until the wrapper gave them back, header-in-balance ended 56 % off on exact steps alone [M].
4. **A flow under the solve's tolerance is no flow.** 1e-12 kg/s counted as "flow reached it" and filled empty fittings with fluid from nothing: 54,004 mol, about 970 kg of water, in residue-loop-fills [M].

**What a first stage still lacks:**

1. **Rounds that close in fewer turns,** or a sign beforehand that they will not: loops of light drives, a condenser's sealing leg, a ring with full fittings (table T5).
2. **A better test that the rounds stand.** With 20 rounds one job of 19 (U-500-2752_4514) wandered for 14 rounds, moved under 1 % once, and was taken: flows 6.3 % off, a bypass at 0.94 kg/s for 3.51. With 8 rounds that step is refused [M]. Two small rounds in a row are the plain remedy [C].
3. **The first fill of an empty line.** The model's longer first step fills it with up to four times today's amount (below). This holds for the last resort too, in smaller measure; the plan's C3 refuses a pass with a placeholder fitting, which covers it, but then gives up the gain on bottoms-pump-starts.

**Not done:** the second item above; the cause of each fitting's pressure difference; no result of this trial was seen in game.

## T4. The matrix

Bounds: a vessel's pressure or amount over 1 %; an end flow over 6 % of the case's largest; a fitting over 2 K. "Dearer": over 1.05 times today's state calls.

- **a** run 3's options: `-Dsur=true -Dsur.fallback=always -Dsur.exact=true -Dsur.settle=80`
- **b** a and the vessels' rows: `-Dsur.vessels=true`
- **c** b and the secant: `-Dsur.secant=4`; **c0** also `-Dsur.secantRounds=0`
- **d** b and the end's fluid: `-Dsur.fluid=20 -Dsur.tables=true`, every answer taken
- **e** d with `-Dsur.strict=true`: a step that does not stand is refused
- **g** e with `-Dsur.fluid=8` (**the best form**)
- **f** e with `-Dsur.fallback=fail`: only where the exact step fails first

**The 29 cases** (today: 174 steps, 28 refused, 10,587,949 state calls)

| Form | Solved | Steps/refused | Calls | Median case | Dearer | Vessels | End flows | Fittings |
|---|---|---|---|---|---|---|---|---|
| Run 2 (first failure, run 3's options) | 29 | 170/22 | x0.92 | x1.00 | 2 | 0 | 0 | 3 |
| a | 29 | 731/149 | x0.21 | x0.21 | 8 | 18 | 19 | 25 |
| b | 29 | 175/28 | x0.22 | x0.21 | 1 | 11 | 15 | 24 |
| c | 29 | 183/34 | x0.26 | x0.35 | 2 | 12 | 11 | 24 |
| c0 | 29 | 187/38 | x0.27 | x0.30 | 1 | 12 | 12 | 24 |
| d (*) | 27 | 153/11 | x0.23 | x0.49 | 5 | 2 | 2 | 18 |
| e | 29 | 160/14 | x0.57 | x0.75 | 9 | 0 | 0 | 7 |
| **g** | 29 | 161/15 | **x0.51** | x0.68 | 9 | 0 | 0 | 7 |
| f | 29 | 160/14 | x0.75 | x1.00 | 1 | 0 | 0 | 2 |

**The 19 saved jobs** (today: 116 steps, 11 refused, 1,138,795 state calls). `state-diff.mjs` weighs all flows of a job, so its flow count is not the cases' one.

| Form | Solved | Steps/refused | Calls | Median job | Dearer | Vessels | Flows (weighted) | Fittings |
|---|---|---|---|---|---|---|---|---|
| Run 2 | 19 | 118/13 | x1.08 | x1.00 | 1 | 0 | 0 | 2 |
| a | 19 | 1320/111 | x2.04 | x1.36 | 13 | 14 | 17 | 18 |
| b | 19 | 102/6 | x0.18 | x0.17 | 0 | 7 | 6 | 16 |
| c | 19 | 104/7 | x0.37 | x0.43 | 2 | 8 | 7 | 16 |
| d (*) | 19 | 112/6 | x0.77 | x0.71 | 7 | 0 | 0 | 11 |
| e | 19 | 111/6 | x0.97 | x1.20 | 10 | 0 | 1 | 7 |
| **g** | 19 | 112/7 | **x0.90** | x1.01 | 9 | 0 | 0 | 5 |
| f | 19 | 111/6 | x0.92 | x1.00 | 0 | 0 | 0 | 2 |

(*) Form d ran on the build before "a flow under the tolerance is no flow". It was not repeated: it fails two cases at the cap of 3 million calls (header-in-balance, hydrogen-network-3701), so every answer cannot be taken. Its totals cover the 27 it solves.

In form g the worst vessel of the 19 jobs is 0.064 % off in pressure and 0.098 % in amount.

## T5. The causes

**bottoms-pump-starts in run 2** (x2.26, a fitting 74 % off): the model read the lines' fluid of the step's start [M]. The discharge fittings are empty then and hold oil at 877 kg/m3 at the end, and the suction's limit lacked the NPSH at the flow. With T6 and that limit: x0.30, 3/0 steps; the fittings' 42.9 K is the first fill, below.

**Dearer than today in form g.** "Moves" is by how much a round still changes the named flow, against the case's largest flow, when the step is refused.

| Case | Calls | Steps that stood | Cause |
|---|---|---|---|
| siphon-breaks | x3.65 | 0 of 3 | The condenser's sealing leg: the flow into it still moves 8 to 22 % a round [M]. Its fitting's density hangs steeply on the flow [M] |
| makeup-ring-old-gas | x2.55 | 1 of 4 | The ring line before the regulated valve still moves 2 to 38 % a round [M]. With 20 rounds it does not close either: it stalls once the full fittings are stated [M] |
| residue-loop-fills | x1.96 | 4 of 14 | The separator's water draw into a line it is just filling moves 1 to 19 % [M] |
| residue-loop-oil-film | x1.34 | 1 of 21 | The same water draw, at 0.3 to 1.1 %, just at the bound of 1 %. It closes in 8 to 14 rounds, so 8 are too few: x0.75 with 20 [M] |
| residue-loop-oils-come | x1.24 | all | 16 rounds for 3 steps, each a full booking; today's step is cheap [M] |
| wash-pump-line-fills | x1.27 | all | The same: 24 rounds for 3 steps [M] |
| hydrogen-network-3701 | x1.08 | 0 of 14 | Loops of light drives: 9 to 15 % a round, and the water line to a drum 26 to 45 % [M] |
| long-hydrogen-outage | x1.06 | 0 of 3 | A line of 0.05 kg/s with liquid in it moves by 2 to 43 % of the case's largest flow [M] |
| cracker-loop-start | x1.61 | 0 of 3 | A bypass at 0.3 kg/s beside a line of 21 kg/s: no answer once, too many rounds twice, at 0.5 to 2 % a round [M] |

The step control and the booking caused none of these; no vessel kind is missing from the row on these cases [M].

**Never closed, at little cost:** header-in-balance and wash-header-without-water: the model finds no answer with sealed pockets in the island, and says so at once or after one booking [M].

**Fittings over 2 K in form g**

| Case | Off by | Cause |
|---|---|---|
| bottoms-pump-starts | 42.6 K | The first fill. An empty fitting takes what first reaches it, once, at the first step's fluid. Today fills five fittings with 2,374 mol on a 0.25 s step, the suction still at 373 K; the model with 9,246 mol on a longer one. Today's solver at steps of 0.25 s keeps its 366 K, so the step alone does not explain it [M] |
| first-fill-of-nothing | 8.6 K | The first fill: 12,292 mol for 6,177 [M] |
| cracker-loop-oils-come, residue-loop-oils-come | 11.2 K, 16.8 K | A fitting before a shut valve that stays empty today is filled (692 and 715 mol); nothing passes it afterwards [M]. Which step lets it in was not traced |
| wash-water-arrives | 9.6 K | The rounds' bound is a share of the case's largest flow: 1 % of 35.6 kg/s is a quarter of the 1.39 kg/s this compressor train carries. With more rounds (form e) 1.3 K [M] |
| makeup-ring-old-gas | 3.0 K | Not traced |
| bottoms-pump-outruns | 2.6 K | Today's step size: at 0.25 s today's solver gives 592.9 and 583.0 K where its own steps give 597.9 and 598.9 K and the model 595.9 and 596.3 K. The model is nearer [M] |

**Fills that today does not make** in form g: first-oils-spillback 1,221 mol, the two oils-come cases 692 and 715 mol, sour-water-line 1 mol. All are booked as `MINT`, and the balance over every case closes to 5e-10 mol [M].

## Checks of the trial itself

- **Run 3 repeats byte for byte** with the final build, so the new options change nothing where they are off [M].
- **A refused try leaves no trace** (`-Dsur.refuse=true`: the model's step is worked out and refused every time): on 18 cases the ends are today's. Nine are the same to the last printed digit; nine differ in last digits, in flows of 1e-35 kg/s, or in the pressure of a standing fitting by at most 0.04 % [M].
- **The flows a step reports are what it books** (`-Dsur.told=true`): in form g a vessel's mass changes by what its lines report within 0.10 kg on every model step, in form e within 1.45 kg, inside the bound the rounds stand on [M].
- **Two updates sent during the trial are replaced by this file:** the one of 15:11 was taken with the faults of items 2 to 4 above, the one of 16:02 with that of item 4.
