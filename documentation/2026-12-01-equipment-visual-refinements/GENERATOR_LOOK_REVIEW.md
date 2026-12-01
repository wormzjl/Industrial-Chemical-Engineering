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

## The four forms (read)

| Size | Form (`ProcessUnit`) | Cues drawn |
|---|---|---|
| to 3 MW (`ALTERNATOR_MAX`) | `alternator` | smooth rolled frame; top terminal box with lid, bolted covers, two meters and a gland plate on the case's side (-x); drive-end adaptor wider than the frame, louvred, its flange bolted; non-drive end bell with a round louvred grille, hub and bearing cap; louvred inlet patches; cast feet; two lifting eyes |
| four-pole to 300 MW (`AIR_COOLED_MAX`) | `boxFrame` | welded box frame with a chamfered skirt and its ledge; top cooler as wide as the frame with lid, two water headers with flanged stubs (+x), a bolted cover (-x); lifting lugs; end covers; sleeve bearing at the drive end with its oil drain; the exciter's round housing and air hood on the non-drive end; terminal box low on -x; feet pads on the base frame |
| two-pole 20 to 300 MW | `airCooled` | long housing, wider at its base, rows of bolted covers and feet pads; two cooler hoods on top with covers and header stubs; lifting lugs; pedestal bearings at both ends with caps and oil drains; HV bushing box low on -x by the drive end; the exciter on its louvred pedestal |
| above 300 MW | `turboBody` | smooth barrel with end rings; end housings round above the axis, square below; end shields with 12 cast ribs, a bolt circle and the bearing cap; stiffened skirt panels; oil line; HV bushing box low on -x; the hydrogen gas panel with three gauges on +x by the non-drive end; the exciter; no domes |

- Large smooth surfaces take the `SHELL` sprite (painted_shell: 128 px over 4 m, deviation 2.4). The mottled 1 m
  `motor_plain` quilted on the barrels (seen in the first render).
- `generator_panel` (S2's ribbed sprite) now covers only the hydrogen-cooled machine's skirt panels.
- The model cues (`.claude/skills/models-and-sfx/references/model-cues.md`) state the forms.
- The gas turbine entry in the cues now matches the owner's exposed-turbine decision of 2026-11-21 (R6, found by S3).

## Polygons (measured, drawing scenes)

| Scene | Before | After |
|---|---|---|
| GENERATOR_SMALL (250 kW) | 305 | 622 |
| GENERATOR_LARGE (2.5 MW) | 620 | 644 |
| GENERATOR_LARGEST (200 MW, four-pole; new scene) | - | 598 |
| GENERATOR_TURBO_AIR (100 MW, two-pole; new scene) | - | 699 |
| GENERATOR_TURBO (400 MW) | 2,287 | 1,072 |

The small alternator doubles, for the details the owner asked for. No generator has a pinned count.

## Layout rows (measured; for the owner's approval)

`EquipmentLayoutGoldenTest`, one run. Three GENERATOR rows move. The revision stays 4: one rise from main's 3 in this
batch. The 0.75 kW and 20 MW rows keep their cells, and no shaft block moves (`MotorDesign` keeps its frame points).

| Row | Box | Shell, interior | Terminal |
|---|---|---|---|
| 10 MW four-pole (box frame) | 5 4 5 | 64, 3 -> 64, 2 | 1,1,4 |
| 200 MW four-pole (box frame) | 7 8 9 | 299, 64 -> 301, 78 | 2,1,8 -> 1,1,8 |
| 400 MW four-pole (hydrogen-cooled) | 8 8 11 -> 8 7 11 | 403, 104 -> 387, 78 | 0,1,10 |

The 400 MW box loses its top row: the old top-hat cooler is gone. The bottom corner and the frame do not move.

## Tests

- Run: the layout table above; nothing else yet.
- Due, by `affected.mjs`: the classes that load `ProcessUnit` and `MotorDesign`.

## Open

- The owner's look check of the five scenes (`tmp/equipment-visuals/gen-v5.png`).
- The selected tests.
- In a game client: not seen.
- S3's parked look work (R2, R4, R5; WIP 7bd9730a5 on `claude/rotating-textures-0d964c`) is to be redone the same
  way, from references in the main thread.
