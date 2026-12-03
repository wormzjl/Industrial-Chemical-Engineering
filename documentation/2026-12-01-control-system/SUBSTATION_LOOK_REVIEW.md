# The substation's look: references, the owner's picks, the size table

Batch `2026-12-01-control-system`, plan section 10. Owner, 2026-12-02: "do the substation model here" (the main
thread builds the look). Earlier the same day: the substation "act as a power buffer and needs to be connected to
the power network to function", and it is "scalable equipment with fixed capacitance per size".

State, 2026-12-02: the look is built on the branch `claude/control-substation-model`, not on the batch branch. The
owner's two rulings on it:

- Shown three looks of the buffer (A battery cabinets, B open capacitor racks, C a walk-in electrical house):
  **"A, battery cabinets"**.
- Shown the model with one FE gland a switchgear cubicle (2 to 8 power terminals by size): **"One power socket is
  enough"**. The substation has one power socket: its standard service case's FE gland, beside the data gland.

## 1. References and cues

| Part | Reference | Cues taken |
|---|---|---|
| Power transformer | [Substation Power Transformer 1 (Wikimedia Commons)](https://commons.wikimedia.org/wiki/File:Substation_Power_Transformer_1.jpg) | a grey ribbed tank; ribbed porcelain bushings on turrets on its cover; a radiator bank of thin panels on a top and a bottom header; a cabinet with a door on its wall; a steel grating over the pit round it |
| Transformer accessories | [EEP, accessories of an oil-filled transformer](https://electrical-engineering-portal.com/the-most-common-accessories-you-can-find-on-oil-filled-transformer) | the conservator over the cover, the gas relay in its pipe, the silica-gel breather |
| Battery buffer | [Large-capacity container energy storage (Wikimedia Commons)](https://commons.wikimedia.org/wiki/File:%E5%A4%A7%E5%AE%B9%E9%87%8F%E5%82%A8%E8%83%BD%E7%94%B5%E6%B1%A0.jpg), [Delta PCS3450 MV skid](https://www.deltaww.com/en-US/products/Energy-Storage-Systems/PCS3450-MV-Skid) | a row of two-leaf doors with full-height lock bars under one roof with corner castings; a louvred thermal unit a cabinet; a skid; a transformer and switchgear beside the row |
| Switchgear kiosk | [ABB compact secondary substations](https://new.abb.com/medium-voltage/packaging-and-solutions/compact-secondary-substations) | a steel kiosk under an overhanging roof, one door a cubicle, louvres high on its ends, a base frame |

## 2. The model (`SubstationDesign`)

From the front (frame -z):

- The switchgear kiosk: breaker cubicles (2 to 8 by size, a drawing size only) and a control cubicle. A breaker
  cubicle's front is the sprite `switchgear_panel` over a bolted cable compartment cover. Louvres high on both ends,
  rear covers, three roof bushings.
- The service case on its post at the control cubicle's end: its lid away from the kiosk, the FE gland to the front,
  the data gland to the back, its feed into the kiosk's end wall. The warning sign for electricity on the kiosk.
- Behind the kiosk the transformer in its bund under a grating: a ribbed tank on a skid, three bushings (sprite
  `porcelain`) bridged by copper conductors to the kiosk's roof bushings, a cable box on its front wall with a duct
  to the trench, a radiator bank on two headers behind it, a conservator on two legs with its relay pipe, the gas
  relay's box and a silica-gel breather, a marshalling cabinet on its end.
- Beside the transformer the buffer: battery cabinets of 1.0 by 1.3 by 2.2 m in rows of up to eight under one roof
  with corner castings, a two-leaf door (sprite `battery_door`) and a roof thermal unit each, a vent on each back.
- A cable trench's grating from the kiosk to the transformer's cable box and to the buffer.

The transformer grows with the fourth root of the rated power (tank 1.5 q long, 0.6 q + 0.3 wide, 0.9 q + 0.4 high,
q the fourth root of the power in MW: 1.5 m long at 1 MW, 7.5 m at 630 MW).

| Size | Footprint and height (m) | Polygons |
|---|---|---|
| 1 MW | 7 x 6 x 3.3 | 1,533 |
| 6.3 MW | 10 x 6 x 3.3 | 1,788 |
| 40 MW | 15 x 7 x 4.6 | 2,313 |
| 630 MW | 21 x 9 x 8.1 | 3,915 |

Views: `tmp/substation-model/final-front.png`, `final-back.png`, `final-ortho.png` (the game's sprites and the
default paint; `tools/equipment-drawings/textured.py`), and every size at one scale, 42 px a metre:
`lineup-iso.png`, `lineup-iso-back.png`. The scenes are one a size: `SUBSTATION_SMALLEST`, `_2_5MW`, `_6MW`, `_16MW`,
`_40MW`, `_100MW`, `_250MW`, `SUBSTATION_LARGEST`.

Owner, 2026-12-02, on the sheet that showed only 1, 6.3, 40 and 630 MW: "jump from 40 to 630 is too sharp". The
sheet had left out 100 and 250 MW; the line-up of all eight was sent in answer. Polygons at 2.5, 16, 100 and
250 MW: 1,623; 2,021; 2,651; 3,452.

New sprites (`tools/pbr-textures/family_textures.py`): `porcelain` (brown glazed, small sheds 125 mm apart, tiled,
never painted), `battery_door` and `switchgear_panel` (body paint, each stretched once over its door).

## 3. The looks not taken

B, open capacitor racks on post insulators with three reactors (9,482 polygons at 630 MW), and C, a walk-in
electrical house on steel legs that hides the transformer from the front. Their code is in `929e31dfb` only.

## 4. The size table

Corrected by brief 18, step 7 (2026-12-02), to the owner's ruling: the eight sizes stand, and the capacity is the rated
power over 6000 ticks of play, `ElectricStore.bufferCapacity(rated, SimulationTime.seconds(6000))`, 300 s at the time
factor 1 (the table's figures). `SubstationDesign.BUFFER_SECONDS` (60 s) and `capacity(kw)` are gone; the joules
follow the server's time factor.

| Rated power, MW | Battery cabinets | Energy capacity at factor 1, MJ |
|---|---|---|
| 1 | 1 | 300 |
| 2.5 | 2 | 750 |
| 6.3 | 3 | 1,890 |
| 16 | 4 | 4,800 |
| 40 | 6 | 12,000 |
| 100 | 8 | 30,000 |
| 250 | 12 | 75,000 |
| 630 | 16 | 189,000 |

- The rated powers are every fourth step of the R10 series. The largest generator is 400 MW.
- The capacity is 5 minutes of play at the rated power at every size. A motor's own store holds 10 s of its rated
  energy. The figures of the next point were written for the 60 s capacity; at 300 s the drawn buffer holds five
  times as much.
- A simplification, for approval: the drawn buffer is smaller than a real one. At 630 MW the 16 cabinets hold
  10.5 MWh in 46 m3, about twice a real battery container's 116 kWh/m3, and no battery gives its energy in 60 s; a
  real 60 s store of that power is a hall of supercapacitors or flywheels. At 1 MW the one cabinet holds 16.7 kWh,
  which a real supercapacitor cabinet does.

## 5. What one power socket changes in plan section 10 (the main thread's reading, for the owner)

The plan's substation had several power terminals, each an incomer or a feeder with a meter and a breaker; it shed
load by opening feeders, and refused two terminals on one circuit (`LOOP`). With one socket the substation stands on
one power circuit as that circuit's buffer: producers on the circuit charge it, consumers draw from it. It cannot
tell an incomer from a feeder, meter a feeder, or shed one. What can stay: its rated power as its transfer limit
(D4), dispatch of the generators over data cables, and its tags and alarms for the circuit as a whole. The logic
brief is written from this, and shedding needs a new answer there.

## 6. Not done

- No gate ran. `compileJava`, `compileTestJava` and `compileFluidGameTestJava` pass. `affected.mjs select` picks 898
  classes for this change (it changes `Mesh` and `EquipmentShape`): that is a lane's work, not a main-thread run.
- The kind is in the simulator's catalogue (drawn only, on the drivers' tile) and the sizing coverage (no model). It
  is not in the constructor, the tutorial or the block registration, it has no item model, no English lines
  (`substation.power`, `substation.rating`), no row in the layout golden table and no corpus image:
  `EquipmentInfoCoverageTest`, `EquipmentLayoutGoldenTest` and the constructor's gates will name it. This
  registration goes with the substation's build brief.
- No nameplate, no radiator fans on the large sizes, no fence.
- The bus store, the rule "works only on a power circuit" and everything of section 5 are the logic brief.
