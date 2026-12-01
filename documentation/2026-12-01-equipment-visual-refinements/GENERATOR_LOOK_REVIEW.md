# Generators rebuilt from references: review

Owner, 2026-12-01, on the R3 generators (`ROTATING_TEXTURES_REVIEW.md`): "these generators looks horrible, are you
serious". Then six reference photos, "from smaller ones to larger ones" (four genset alternators, two power-station
turbo-generators); "You need all these details to make it interesting"; on the hydrogen cooler domes: "I don't think
there's something like that..."; "you have to find more image references for generators up to 300MW".

What went wrong: R3 went to a sub-thread on a one-line brief ("ribs or fins, finish only") and was passed without
comparing it with real machines. The ribbed `generator_panel` sprite over the whole machine read as a radiator. This
rebuild was done in the main thread from references.

Labels: *seen* (renders), *read* (code), *measured* (test or count).

## References

- Alternators: the owner's four photos (genset alternators, small to large).
- Four-pole box frame:
  - [ABB AMS 1400](https://www.abb.com/global/en/areas/motion/motors-generators/generators/generators-for-steam-and-gas-turbines/large-generators);
  - [ELIN generator on a MAN steam turbine](https://commons.wikimedia.org/wiki/File:Generator_der_Turbien_2.jpg);
  - [5 MW steam turbine set, ELIN generator](https://commons.wikimedia.org/wiki/File:Dampfturbine_5_MW_mit_ELIN_Generator.jpg).
- Two-pole air-cooled:
  - [GE Vernova GEN-A](https://www.gevernova.com/gas-power/products/generators/air-cooled);
  - [Siemens SGen-100A and 1000A](https://www.siemens-energy.com/global/en/home/products-services/product/sgen-100a.html);
  - [Brush DAX, 20 to 310 MVA](https://bakerhughes.com/brush-power-generation/2pole-aircooled-generators).
- Hydrogen-cooled:
  - the owner's two photos;
  - [Lakeview GS](https://commons.wikimedia.org/wiki/File:Lakeview_GS-2.jpg);
  - [Simmering 3](https://commons.wikimedia.org/wiki/File:Kraftwerk_Simmering_Block_3_Dampfturbosatz.JPG);
  - [GE Vernova GEN-H](https://www.gevernova.com/gas-power/products/generators/hydrogen-cooled).

## The forms (read)

Owner, on the first rebuild: "keep it round shaped", then "it should be a smooth transition from small to larger ones,
look for more photos". More photos: [Leroy-Somer LSA 60 for steam and gas turbines](https://acim.nidec.com/generators/leroy-somer/products/power-alternators/alternatorsforsteamandgasturbines)
(the top box grows into a cooler with water headers on its side). Every generator is round; its parts change with its size.

- **One round family to 300 MW, four-pole and low voltage** (`ProcessUnit.alternator`). Its size `t` runs from 0 at 500 kW
  to 1 at 30 MW, by the logarithm of the power:
  - frame: a smooth rolled frame; end rings from 1 MW; two lifting eyes; cast feet, two a side, three from t 0.5;
  - top box: the alternator's terminal box (lid, bolted covers, two meters and a gland plate toward the case's side),
    growing from 0.36 L to 0.68 L long and from 1.36 r to 1.6 r high; from `COOLER_FROM` 5 MW it is the air-to-water
    cooler (its fans are on the rotor, inside; water headers with flanged stubs on +x) and the terminal box is low on
    the -x flank; above `TOP_COOLER_FOUR_POLE` 80 MW the coolers are in the frame, their headers on its +x flank;
  - drive end: the adaptor is louvred to t 0.6, then plain; its bolted flange and bearing cap; above t 0.4 the face is a
    plate with cast ribs; from t 0.5 a sleeve bearing's oil drain runs down and along the flank;
  - non-drive end: the bell with its round louvred grille to t 0.4; then an end shield with six to ten cast ribs and the
    exciter's round housing, its air hood from t 0.5;
  - louvred inlet patches to t 0.6.
- **Two-pole, 20 to 300 MW** (`airCooled`): a long round stator with end rings and a middle ring; end shields with 12
  ribs and a bolt circle; skirt panels with bolted covers and feet pads; one cooler hood on top to `TOP_COOLER_TWO_POLE`
  200 MW, above it the coolers in the frame with their headers on its flank; pedestal bearings at both ends with caps and oil drains; the HV bushing box low on -x; the exciter on its
  louvred pedestal.
- **Above 300 MW** (`turboBody`): hydrogen-cooled. A smooth barrel; end housings round above the axis and square below;
  ribbed end shields; the gas panel with three gauges; no domes and no hood (its coolers are inside).

Large smooth surfaces take the `SHELL` sprite (painted_shell: 128 px over 4 m, deviation 2.4); the mottled 1 m
`motor_plain` quilted on them. `generator_panel`, S2's ribbed sprite, covers only skirt panels. The model cues state
the family. The gas turbine cue now matches the owner's exposed-turbine decision of 2026-11-21 (R6, found by S3).

Drawing scenes: `GENERATOR_SMALL` (250 kW), `GENERATOR_LARGE` (2.5 MW), `GENERATOR_LARGEST` (200 MW four-pole),
`GENERATOR_TURBO_AIR` (100 MW two-pole), `GENERATOR_TURBO` (400 MW), and the ladder `GENERATOR_LADDER_1000`, `_5000`,
`_10000`, `_31500`, `GENERATOR_LADDER2_31500`, `_250000`. Sheet: `tmp/equipment-visuals/ladder-v2.png`.

## Polygons (measured, drawing scenes)

| Scene | Before (batch start) | After |
|---|---|---|
| 250 kW | 305 | 622 |
| 1 MW, 2.5 MW, 5 MW, 10 MW, 31.5 MW (four-pole) | -, 620, -, -, - | 766, 862, 993, 1,065, 1,134 |
| 200 MW four-pole | - | 1,326 |
| 31.5, 100, 250 MW two-pole | - | 1,199, 1,407, 1,543 |
| 400 MW | 2,287 | 1,072 |

No generator has a pinned count.

## Layout rows (measured; for the owner's approval)

`EquipmentLayoutGoldenTest`, three runs over the rebuild. Against the batch start (ba0cf995e), all five GENERATOR
rows move; S1's case at the shaft end and S2's -x terminal box share in them. The revision is 4: one rise from main's
3. No shaft block moves beyond S1's approved list (`MotorDesign` keeps its frame points).

| Row | Box | Shell, interior | Terminal |
|---|---|---|---|
| 0.75 kW | 2 2 2 -> 3 2 2 (S1, approved) | 5, 0 -> 4, 0 | 1,1,1 -> 0,1,1 |
| 10 MW four-pole | 5 4 5 | 65, 3 -> 63, 2 | 4,1,2 -> 1,1,4 |
| 20 MW four-pole | 5 5 6 | 107, 3 -> 105, 3 | 4,1,2 -> 0,1,5 |
| 200 MW four-pole | 7 8 9 -> 7 7 9 | 297, 64 -> 239, 45 | 6,1,4 -> 0,1,8 |
| 400 MW four-pole (hydrogen-cooled) | 8 8 11 -> 8 7 11 | 402, 104 -> 387, 78 | 7,1,4 -> 0,1,10 |

The 200 and 400 MW boxes lose their top row: their coolers are in the frame. Their bottom corner does not move.

Where the box stops (owner: "determine starting at which scale this \"box\" is no longer needed"; "if it's a cooler,
where are the fans?", answered: on the rotor, inside, for an air-to-water cooler): open ventilation through the louvred
ends to about 5 MW; an air-to-water cooler on top from 5 MW (ABB AMS to 85 MVA, WEG Electric Machinery TEWAC: one top
enclosure, two coolers); in the frame (Siemens SGen-1000A, 180 to 370 MVA) or under the machine once the top box would
pass the ~4.5 m transport height. With the game's frames the height with the box is 1.3 frame diameters (four-pole) and
1.16 stator diameters (two-pole): 4.5 m at about 63 MW and 190 MW. Owner: "ok" to 5 MW, 80 MW four-pole, 200 MW two-pole,
one box.

## Support, box texture and the feed (owner: "support and the box needs better texture", "and a glitch")

- The top box (terminal box or cooler) and the two-pole hood: `GENERATOR_BOX`, a new sprite stretched once over each
  face (`tools/pbr-textures/family_textures.py`: the panel's folded rim, two pressed stiffener channels, a bolt row),
  on the top and the ends, and on the cooler's +x side behind its headers; the -x side keeps its bolted cover.
- The feet: the cast finish (`GEARBOX_CASING`, sand-cast grain) and two anchor nuts on each pad.
- The base frame's beams and the small set's stool: steel I-beams (flanges and web), the collision boxes unchanged.
- The glitch: the FE feed from the service case climbed the terminal box's face and crossed its bolted cover. A
  generator's terminal box low on its flank now takes the feed from below through its gland plate
  (`ProcessUnit.terminalFromBelow`, `EquipmentServices.run`: the route under the case only, its last leg up into the
  plate). The 20 and 200 MW rows lose two and three cells of the old feed.

## The non-drive end (owner: "need normal texture, also seems to be glitching", "there should be some transition on the edge")

- The round grille is `GENERATOR_GRILLE`, a sprite stretched once over the end face (a rim, louvre blades with their gaps
  in shadow and their own normal map, the hub's plain disc), not the tiled louvre laid flat.
- The glitch: the eight-sided bearing cap sat in the hub face's twelve-sided hole, so slivers of the hollow showed. The hub
  face is now a full disc, and the cap is twelve-sided under it.
- The bell's edge rounds into the end face in two steps. The layout table still passes.

## Model review for open ends (owner: "large ones are glitching as well, review your models")

Every open prism in the generator drawings was checked for a closed end, and grazing views of the large scenes were
rendered:
- The exciter drum of the turbo-generators was open at its back. Through the gap to the end shield the sky showed. It
  now has a back disc.
- The air-cooled two-pole pedestal bearings had see-through holes in their end faces. They are now closed cylinders.
- Checked closed: the alternator frame, adaptor, flange, hub and cap; its exciter drum against its end shield; the
  barrel between the end housings; the stator between its end discs. The top box, hood, pads and side boxes have their
  open faces buried in the frame.

## Tests

- Run: the layout table above; nothing else yet.
- Due, by `affected.mjs`: the classes that load `ProcessUnit` and `MotorDesign`.

## Open

- The owner's look check of the ladder (`tmp/equipment-visuals/ladder-v2.png`).
- The selected tests.
- In a game client: not seen.
- S3's parked look work (R2, R4, R5; WIP 7bd9730a5 on `claude/rotating-textures-0d964c`) is to be redone the same
  way, from references in the main thread.
