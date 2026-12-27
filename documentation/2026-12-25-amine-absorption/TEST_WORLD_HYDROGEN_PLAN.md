# U-800: one shared hydrogen unit for the reaction test world

Package T of the pressure swing adsorption batch (its plan, section 11: the owner's decision of 2026-12-25). Flows are computed from the units' sheets on fresh catalyst unless a line says measured.

## What it does

Raw hydrogen and the three loops' bleeds go through one adsorber set. Three compressor stages lift the product to a hydrogen header, and each unit's make-up valve takes from it. X-301, X-401, X-501 and the three make-up generators leave the world.

```
 raw gas 23 bar --FV-801--+--> X-801 --22 bar--> K-801 > A-801 > K-802 > A-802 > K-803 > A-803 --+-- header 160 bar --> U-300, U-400, U-500
 bleeds of the 3 loops ---+      |                 ^                                             |
                                 tail 1.5 bar      +-------------- PV-802 (spill-back) ----------+
```

## Balance, mol/s

| Stream | Flow | State |
|---|---|---|
| Raw hydrogen (H2 75.5, CO2 17.5, CH4 4, CO 2.5, N2 0.5 %) | about 1,220 | 23 bar, 310 K |
| Bleeds, 1 % of each recycle, after its absorber | 2.7 + 9.8 + 10.2 | the loops' pressure, let down to 22.5 bar |
| Product, 99.89 % H2 at 75.5 % recovery | 712 | 22 bar |
| Tail gas (43 % H2, 41 % CO2) | 530 | 1.5 bar, to a void |
| Make-up: U-300 26.8, U-400 335.1, U-500 340.1 | 702 (1.4 kg/s) | 160 bar, 40 °C |

## Equipment (sizes from the sheet's Size all; the frames below are my estimate)

| Tag | What | Size |
|---|---|---|
| X-801 | the set | 4 beds of 3.4 m, 6.8 m deep; 1,190 items of activated carbon (119 t), loaded by the rig; product 22 bar, tail 1.5 bar, a step ends at 1.35 bed volumes, purge ratio 1.2, 2 equalizations |
| K-801, K-802, K-803 | reciprocating frames, 22 > 42.6 > 82.5 > 160 bar | 1.01, 0.53 and 0.28 m3/s at suction, with the 20 % spare; about 2 throws of 0.45, 0.30 and 0.25 m |
| A-801, A-802, A-803 | air coolers to 40 °C behind each stage | about 2 MW each |

- **Three stages, where section 11 has two.** Two stages discharge at 174 °C; the simulator's limit for hydrogen is 135 °C (API 618). Three give 127 °C.
- **160 bar, where section 11 has about 150.** U-400's and U-500's make-ups join loops at 152 bar.

## Controls, all on from the build

- **X-801 draws its own feed.** Its product nozzle is a source at the set pressure, fed from the set's stock, and its feed valve takes in what the product line took. So the compressor cannot hold its suction pressure, and no controller sets the raw gas. FV-801 is a limit at full flow plus 20 %.
- **Frames:** each drive holds its flow at suction, as K-301 to K-502 do. The pressures between the stages settle by the displacements.
- **PV-802,** the spill-back from the header to K-801's suction, holds the header at 160 bar.
- **Each loop's make-up valve** keeps its program and its set, at its absorber's own pressure.
- **Each loop's bleed** is a flow valve at 1 % of the recycle, on the treated gas. The pressure valve on the separator gas stays as each loop's relief to the main, shut at rest.

## Lines between the units

As `TreatingLines` does it: from each unit's south edge onto lanes in the gap north of U-600, on two racks over the solvent's (8 blocks for the header, 10 for the bleeds). The largest line goes through and the others end on it. U-800 stands west of U-600 in the row behind; no other unit moves. Alone, each unit takes its make-up from a generator at the header's state and gives its bleed to a void, as the absorbers do with their solvent. Services: header, product and bleeds HYDROGEN; tail FUEL_GAS; raw gas HYDROGEN.

## Power

Shaft 5.3 MW at rest, 6.4 MW with the spare. Three motors of 2,500 kW on sources of their own, as every motor in this world. The three coolers' fans likewise.

## The first fill (open: the main thread's decision)

- Measured in the last accepted joined run: the loops take about 2,500 kg to fill, by about tick 2,400, from generators that give up to 8 kg/s.
- U-800 gives 1.7 kg/s at most, from about tick 2,300. Alone it needs some 7,350 ticks for that: the loops are full at about 9,600.
- **Proposed (A):** a hydrogen pipeline at 156 bar joined to the header through a check valve. It gives only while the header is under 156 bar, so it fills the loops and backs U-800 up, and passes nothing at rest. No controller, no script.

| First make-up at, ticks from the settings | with the pipeline | U-800 alone |
|---|---|---|
| all three units | at once | 1,200 (first product), full flow from 2,300 |

## Sheets

- `diesel`, `residue`, `cracker`: the purifier leaves; a bleed splitter of 1 % stands behind the absorber; the make-up feed is the product's composition at 160 bar and 40 °C. The recycles then hold what the bleed leaves of nitrogen and light gas: read it, and size again.
- U-800's own sheet, with the tile `swing_adsorber`; case `u800.case`.
- The placeholder purifier leaves the simulator by the adsorption batch's removal list, `science/purifier/GasPurifier` with it. The swing tile keeps its id.

## Tests

- `HydrogenUnitTest`: the sheet against section 11, sizes made again, stored case not stale, lines and services. The three units' tests on their new sheets.
- GameTest `hydrogen-unit`, U-800 alone against a sink at the loops' demand: first product by 60 s and full product by 115 s of play, purity 99.89 %, recovery 75.5 %, the header at 160 bar, no hold, every joint made.
- Then the units' reviews and the joined world. The 6,000-tick rule holds for all, U-800 too.
