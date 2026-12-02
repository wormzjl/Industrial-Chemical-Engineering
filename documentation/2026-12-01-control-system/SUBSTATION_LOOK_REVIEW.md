# The substation's look: references, three options, the size table

Batch `2026-12-01-control-system`, plan section 10. Owner, 2026-12-02: "do the substation model here" (the main
thread builds the look). Earlier the same day: the substation "act as a power buffer and needs to be connected to
the power network to function", and it is "scalable equipment with fixed capacitance per size".

State, 2026-12-02: the model is drawn in three looks and waits for the owner's pick. It is on the branch
`claude/control-substation-model`, not on the batch branch: the kind is registered only as far as the drawings need.

## 1. References and cues

| Part | Reference | Cues taken |
|---|---|---|
| Power transformer | [Substation Power Transformer 1 (Wikimedia Commons)](https://commons.wikimedia.org/wiki/File:Substation_Power_Transformer_1.jpg) | a grey ribbed tank; ribbed porcelain bushings on turrets on its cover; a radiator bank of thin panels on a top and a bottom header; a cabinet with a door on its wall; a steel grating over the pit round it |
| Transformer accessories | [EEP, accessories of an oil-filled transformer](https://electrical-engineering-portal.com/the-most-common-accessories-you-can-find-on-oil-filled-transformer) | the conservator over the cover, the gas relay in its pipe, the silica-gel breather |
| Battery buffer | [Large-capacity container energy storage (Wikimedia Commons)](https://commons.wikimedia.org/wiki/File:%E5%A4%A7%E5%AE%B9%E9%87%8F%E5%82%A8%E8%83%BD%E7%94%B5%E6%B1%A0.jpg), [Delta PCS3450 MV skid](https://www.deltaww.com/en-US/products/Energy-Storage-Systems/PCS3450-MV-Skid) | a row of door-fronted cabinets under one roof with corner castings; a louvred thermal unit a cabinet; a skid; a transformer and switchgear beside the row |
| Capacitor bank | Wikimedia Commons, search "substation capacitor bank" (four photographs of open racks) | galvanised rack tiers on brown post insulators; a row of cans with two small bushings a tier; one stack a phase; air-core reactors on insulator legs |
| Switchgear kiosk | [ABB compact secondary substations](https://new.abb.com/medium-voltage/packaging-and-solutions/compact-secondary-substations) | a steel kiosk under an overhanging roof, one door a cubicle, louvres high on its ends, a base frame |

## 2. What every look shares

From the front (frame -z): the switchgear kiosk, one cubicle a power terminal with its FE gland under its door, and a
control cubicle; behind it the transformer in its bund; three conductors from the transformer's bushings to the
kiosk's roof bushings; a cable trench's grating from the kiosk to the transformer's cable box and to the buffer. The
transformer grows with the fourth root of the rated power (tank 1.5 q long, 0.6 q + 0.3 wide, 0.9 q + 0.4 high, q
the fourth root of the power in MW: 1.5 m long at 1 MW, 7.5 m at 630 MW). The kiosk grows with the terminals, the
buffer with the size.

## 3. The three looks of the buffer

| Look | The buffer | Footprint and height at 1, 40, 630 MW (m) | Polygons at 1, 40, 630 MW |
|---|---|---|---|
| A, battery cabinets | cabinets of 1.0 by 1.3 by 2.2 m in rows of up to eight, a door and a roof thermal unit each | 7 x 6 x 3.3; 15 x 7 x 4.6; 21 x 9 x 8.1 | 1,431; 2,379; 4,065 |
| B, capacitor racks | three open stacks (six from 100 MW) of one to four tiers of cans on post insulators, three reactors | 11 x 6 x 3.3; 14 x 7 x 4.6; 19 x 9 x 8.1 | 2,684; 4,186; 9,482 |
| C, electrical house | one walk-in house on steel legs holds the switchgear and the buffer; a door, a landing and a stair; a cable riser a terminal | 6 x 7 x 4.8; 12 x 9 x 4.8; 19 x 11 x 8.1 | 1,663; 2,605; 3,864 |

The main thread's recommendation: A. It reads as energy storage, it is the lightest to draw, and its cabinet count
shows the size. B matches the owner's word "capacitance" and has the strongest silhouette, at more than twice the
polygons at the largest size. C hides the transformer from the front.

Views: `tmp/substation-model/look-A-front.png`, `look-A-back.png` and the same for B and C (the game's sprites, the
default paint; rendered with `tools/equipment-drawings/textured.py` from the scenes `SUBSTATION_<look>_<size>`).

## 4. The size table (proposed; the owner decides)

| Rated power, MW | Power terminals | Buffer modules | Energy capacity, MJ |
|---|---|---|---|
| 1 | 2 | 1 | 60 |
| 2.5 | 3 | 2 | 150 |
| 6.3 | 4 | 3 | 378 |
| 16 | 4 | 4 | 960 |
| 40 | 6 | 6 | 2,400 |
| 100 | 6 | 8 | 6,000 |
| 250 | 8 | 12 | 15,000 |
| 630 | 8 | 16 | 37,800 |

- The rated powers are every fourth step of the R10 series. The largest generator is 400 MW.
- The capacity is 60 s of the rated power at every size (`SubstationDesign.BUFFER_SECONDS`). A motor's own store
  holds 10 s of its rated energy.
- A simplification, for approval: the drawn buffer is smaller than a real one. At 630 MW the 16 cabinets hold
  10.5 MWh in 46 m3, about twice a real battery container's 116 kWh/m3, and no battery gives its energy in 60 s; a
  real 60 s store of that power is a hall of supercapacitors or flywheels. At 1 MW the one cabinet holds 16.7 kWh,
  which a real supercapacitor cabinet does.

## 5. Not done, and known defects

- Sprites are stand-ins: the porcelain uses the copper sprite, the cans and the reactors the cabinet's. The picked
  look gets its own relief sprites (bushing sheds, a can row), which also cuts polygons.
- No data socket yet (the standard service case), no safety signs, no nameplate, no radiator fans.
- Look C: the landing and the stair stand past the slab's +x edge.
- The shape's support carries the look (0, 1, 2) for the drawings only. It goes when a look is picked.
- The kind is not in the constructor, the simulator's catalogue, the tutorial or the block registration, and no
  gate ran: `FlowsheetPaletteCoverageTest`, `EquipmentInfoCoverageTest` and `EquipmentLayoutGoldenTest` will name
  it. Only `compileJava` ran (exit 0).
- The terminals' sockets are drawn; `SocketGeometry.all` still returns the service case's one. Their wiring, the
  bus store and the "works only on a power circuit" rule are the substation's logic brief.
