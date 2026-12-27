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
| Raw hydrogen (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %) | 1,148 | 23 bar, 310 K |
| Purges, 1 % of each recycle, after its absorber | 2.6 + 9.4 + 10.0 | the loops' pressure, let down to 23 bar |
| Product, 99.94 % H2 (CO 0.06 %) at 74.4 % recovery | 660 (1.34 kg/s) | 22 bar |
| Tail gas (44 % H2, 39 % CO2) | 509 | 1.5 bar, to a void |
| Make-up: U-300 26.0, U-400 300.4, U-500 333.4 | 660 | 160 bar, 40 °C |

The recycles are no longer pure: the light gas the reactors make leaves only by the purge, the oils and the solvent. Hydrogen in the treated gas, fresh / aged: U-300 99.5 / 99.5 %, U-400 80.2 / 81.9 % (methane 13.8, ethane 3.3), U-500 96.9 / 95.3 %.

## Equipment (Size all on the sheet)

| Tag | What | Size |
|---|---|---|
| X-801 | the set | 4 beds of 3.4 m; 1,190 items of activated carbon, loaded by the rig; product 22 bar, tail 1.5 bar, a step ends at 1.35 bed volumes, purge ratio 1.2, 2 equalizations |
| K-801, K-802, K-803 | reciprocating, 22 > 41.2 > 81.1 > 160 bar | 4 x 0.30, 2 x 0.30 and 2 x 0.25 m; their drives hold 0.970, 0.511 and 0.266 m³/s, a fifth over the need |
| A-801, A-802, A-803 | air coolers to 40 °C | 3 bays of 5 x 10 m, 5 of 4 x 8, 3 of 5 x 10 |

- **Three stages, where section 11 has two.** Two discharge at 174 °C; the simulator's limit for hydrogen is 135 °C. The three discharge at 132, 128 and 129 °C.
- **160 bar, where section 11 has about 150.** U-400's and U-500's make-ups join loops at 152 bar.
- **Power:** 1.64 + 1.75 + 1.78 = 5.2 MW on the shafts, 6.2 MW with the spare. One motor of 2,500 kW a stage, on a source of its own, as every motor in this world; the coolers' fans likewise.

## Controls, all on from the build

- **X-801 draws its own feed.** Its product nozzle is a source at the set pressure, and it takes the feed that replaces what the product line took. So no controller sets the raw gas: its valve is a limit at full flow plus 20 %.
- **Frames:** each drive holds its volume at suction, as K-301 to K-502 do. The pressures between the stages follow.
- **The spill-back** from the header to K-801's suction holds the header at 160 bar.
- **Each make-up valve** keeps its program and its set, at its absorber's own pressure; its usual flow is now the sheet's make-up whole (0.93 and 0.97 of it while the purge was a shut pressure valve).
- **Each loop's purge** is a flow valve on the treated gas, at the sheet's kg/s. The pressure valve on the separator gas stays as the loop's relief, shut at rest.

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

## Tests

- `HydrogenUnitTest`: balances, purity and recovery, discharge temperatures, motors, sizes made again, stored case. `HydrogenLinesTest`: the routes. The three units' tests on their new sheets.
- GameTest `hydrogen-unit`: U-800 alone against a sink at the loops' demand: every joint made, first and full product, purity, recovery, the header at 160 bar, the import shut, no hold.
- Then the units' reviews and the joined world. The 6,000-tick rule holds for all, U-800 too.
