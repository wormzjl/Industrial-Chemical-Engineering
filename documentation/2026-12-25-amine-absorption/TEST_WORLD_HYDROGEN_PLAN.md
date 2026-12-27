# U-800: one shared hydrogen unit for the reaction test world

Package T of the pressure swing adsorption batch (its plan, section 11: the owner's decision of 2026-12-25). Accepted 2026-12-27 with three changes to section 11: the spill-back holds the header, 160 bar, three stages. Flows are the simulator's on fresh catalyst unless a line says measured.

## What it does

Raw hydrogen and the three loops' purges go through one adsorber set. Three compressor stages lift the product to a hydrogen header, and each unit's make-up valve takes from it. X-301, X-401, X-501 and the three make-up generators leave the world.

```
 raw gas 23 bar --RAW HYDROGEN--+--> X-801 --22 bar--> K-801 > A-801 > K-802 > A-802 > K-803 > A-803 --+--+-- header 160 bar --> U-300, U-400, U-500
 LOOP PURGES -------------------+      |                 ^                                             |  |
                                       tail 1.5 bar      +-------------- HEADER SPILLBACK -------------+  +--|<|-- HYDROGEN IMPORT, 156 bar (check valve V-801)
```

## Balance

| Stream | mol/s | State |
|---|---|---|
| Raw hydrogen (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %) | 1,167 | 23 bar, 310 K |
| Purges, 1 % of each recycle, after its absorber | 2.6 + 9.2 + 10.0 | the loops' pressure, let down to 23 bar |
| Product, 99.93 % H2 (CO 0.07 %) at 74.4 % recovery | 671 (1.37 kg/s) | 22 bar |
| Tail gas (45 % H2, 39 % CO2) | 517 | 1.5 bar, to a void |
| Make-up: U-300 26.0, U-400 311.7, U-500 333.7 | 671 | 160 bar, 40 °C |

The recycles are no longer pure: the light gas the reactors make leaves only by the purge, the oils and the solvent. Hydrogen in the treated gas, fresh / aged: U-300 99.5 / 99.5 %, U-400 89.0 / 90.4 % (methane 7.3, ethane 1.9), U-500 97.1 / 95.3 %.

## Equipment (Size all on the sheet)

| Tag | What | Size |
|---|---|---|
| X-801 | the set | 4 beds of 3.4 m; 1,190 items of activated carbon, loaded by the rig; product 22 bar, tail 1.5 bar, a step ends at 1.35 bed volumes, purge ratio 1.2, 2 equalizations |
| K-801, K-802, K-803 | reciprocating, 22 > 41.2 > 81.1 > 160 bar | 4 x 0.30, 10 x 0.15 and 2 x 0.25 m; their drives hold 0.986, 0.519 and 0.270 m³/s, a fifth over the need |
| A-801, A-802, A-803 | air coolers to 40 °C | each 5 bays of 3 x 6 m, two in series |

- **Three stages, where section 11 has two.** Two discharge at 174 °C; the simulator's limit for hydrogen is 135 °C. The three discharge at 132, 128 and 129 °C.
- **160 bar, where section 11 has about 150.** U-400's and U-500's make-ups join loops at 152 bar.
- **Power:** 1.67 + 1.78 + 1.82 = 5.3 MW on the shafts, 6.3 MW with the spare. One motor of 2,500 kW a stage, on a source of its own, as every motor in this world; the coolers' fans likewise.

## Controls, all on from the build

- **X-801 draws its own feed.** Its product nozzle is a source at the set pressure, and it takes the feed that replaces what the product line took. So no controller sets the raw gas: its valve is a limit at full flow plus 20 %.
- **Frames:** each drive holds its volume at suction, as K-301 to K-502 do. The pressures between the stages follow.
- **The spill-back** from the header to K-801's suction holds the header at 160 bar.
- **Each make-up valve** keeps its program and its set, at its absorber's own pressure.
- **Tried and taken back: the engine's pressure law on the make-up** (S49; commit 1d05e4a1e, *measured* alone). U-300's hydrogen reached its reactor at 2,801 ticks for 402; U-400's D-402 stood at 6.5 bar after 5,501; in U-500 K-501 passed nothing to the end. Two causes. The absorber stands between the separator and the make-up and is a boundary of the network, so the law does not find its valve on the separator's gas. And each absorber lets through what comes over its pressure and so holds the separator itself: held at that pressure by the make-up, D-501 gave nothing on.
- **Each loop's purge** is a flow valve on the treated gas, at the sheet's kg/s. The pressure valve on the separator gas stays as the loop's relief, shut at rest.

- **U-400's quench is a share of its loop's gas** (the thread's choice, open to the main thread). With the 1 % purge and the old sets in kg/s the gas is 6.0 kg/kmol at rest against 2.0 before, so they carried 40 % of the moles and bed 4 left at 432 °C, over the batch's 420 (computed). The three valves now pass 58 % of what K-401 and the make-up give: the hottest bed leaves the sheet at 407 °C, the gas is 3.9 kg/kmol. Valves on the beds' temperatures were run first and came too late: bed 4 reached 493 °C (measured).
- **E-401's bypass follows the effluent's temperature, and the loop on feed 2 trims it by up to 4 kg/s.** Alone, that loop moved from 10 to 13 kg/s where 26 were needed, waiting four cycles for the answer to each move, while feed 2 and the reactor heated each other to 500 °C (measured, two runs). With the effluent ahead, feed 2 stood on its set at 4,200 ticks.

## The hydrogen pipeline (the main thread's decision, 2026-12-27; the owner may take it out)

- **Why.** Measured in the last joined run: the loops take about 2,500 kg to fill, by about tick 2,400, from generators that gave up to 8 kg/s in all: U-400 4, U-500 3.3, U-300 0.6. U-800 gives 1.3 to 1.6 kg/s, from about tick 2,300. Alone it would fill them by about 9,600.
- **What.** A source at 156 bar behind a check valve on the header. No controller. Against the header's 160 bar it gives nothing at rest.
- **Size.** 8 kg/s plus 20 % = 9.6 kg/s: 0.25 m, 18 m/s at 156 bar. The header is 0.25 m as well; the branches are 0.05 m to U-300 and 0.15 m to U-400, and U-500 has the header's own.
- **It must hide nothing.** The game test and the joined world report its flow over the run and the tick at which it stops ("the import shut").

## Lines between the units

`HydrogenLines`, as `TreatingLines`: from each unit's south edge onto lanes north of U-800, on two racks over the solvent's (8 blocks for the header, 10 for the purges). The largest unit's line goes through and the others branch off or end on it. U-800 stands west of U-600 in the row behind; no other unit moves. Alone, each unit takes its make-up from a source at the header's state and gives its purge to a void. Services: header, product, raw gas and purges HYDROGEN; tail FUEL_GAS.

## Sheets

- `diesel`, `residue`, `cracker`: no purifier; a splitter behind the absorber sends the set recycle on and the rest to the purge; the make-up is a feed at the header's state. A loop's light gas builds up over many passes, so the recycles start from estimates near their answer.
- U-800's own sheet with the tile `swing_adsorber`; case `u800.case`.
- The placeholder purifier (tile `adsorber`, `PurifierUnit`, `GasPurifier`) has left the simulator.

## U-800 alone, measured (2026-12-27, game test `hydrogen-unit`)

| | Section 11 | Measured |
|---|---|---|
| First product, s of play | 60 | 80 (1,601 ticks) |
| Full product, s of play | 115 | 135 (2,701 ticks) |
| Hydrogen, % | 99.89 | 99.99 |
| Recovery, % | 75.5 | 77.5 |

- **Both come 20 s later for one cause:** the set draws the feed that replaces what leaves it. Until its first product that is the tail gas alone, 9.7 of the 15.1 kg/s, so its first
  steps, which end at a gas volume, last 1.6 times as long.
- **The import** gives 611 kg in all, 1.37 kg/s at first and 0.76 once a part of the product comes, and shuts 2,801 ticks after the settings. Nothing is held.
- **At rest:** header 160.0 bar, 1.365 kg/s to the user, 0.268 round the spillback, 6.28 MW on the three frames.

## Tests

- `HydrogenUnitTest`: balances, purity and recovery, discharge temperatures, motors, sizes made again, stored case. `HydrogenLinesTest`: the routes. The three units' tests on their new sheets.
- GameTest `hydrogen-unit`: U-800 alone against a sink at the loops' demand: every joint made, first and full product, purity, recovery, the header at 160 bar, the import shut, no hold.
- Then the units' reviews and the joined world. The 6,000-tick rule holds for all, U-800 too.
