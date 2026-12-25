# pbr-textures

Writes the instrument wiring's tiled textures and their LabPBR 1.3 maps (batch 2026-11-10-custom-shader-system,
`CUSTOM_SHADER_SYSTEM_PLAN.md` section 4.4, W2), and the equipment shells' relief sprites (batch
2026-11-15-equipment-visual-design, `RELIEF_SPRITES_PLAN.md` 4.1). Python standard library only.

## Run

Python in Git Bash is a stub; use the Codex runtime's interpreter, isolated (`-I`), from the repository root:

```
"C:/Users/wormz/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe" -I tools/pbr-textures/wiring_textures.py tmp/fx-wiring
cp tmp/fx-wiring/branch*.png tmp/fx-wiring/tray_*.png src/main/resources/assets/icheme/textures/wiring/
```

The output is deterministic: the same script writes the same bytes. `WiringTexturesTest` (client/fx) checks the sizes and
channel ranges of the copies under `assets/icheme/textures/wiring/`.

## What it writes

All textures are 64 x 128 px. One image height is one 0.5 m period along the run (owner X1); u runs across the ribbon.

| File | Content |
|---|---|
| `branch.png` | u 0 to 0.5: the 20 mm branch, one 12 mm light-blue armoured IS cable on a galvanised strap, a 316L saddle per period. u 0.5 to 1: the sheath unrolled round the cable, for the drip-loop tube at each head (owner X9 A) |
| `tray_1.png` .. `tray_6.png` | the 25 mm baseline: a perforated galvanised channel with rolled lips, 1 to 6 cables on its floor, a black nylon tie per period (owner X10 A). Perforations are transparent |

Each has `_n` (R, G: normal X along +u and Y along +v, DirectX "Y-" as LabPBR asks; B: AO; A: height 1 to 255) and `_s`
(R: smoothness, sheath 0.35, galvanised 0.5, 316L 0.65, nylon 0.3; G: F0 10 for the dielectrics, 230 iron for every
steel part; B: porosity 0; A: emission 0). All maps come from one height field in millimetres; the albedo has no
painted relief.

## Equipment relief sprites (`equipment_textures.py`)

Detail too small for polygons (nuts, louvres, band straps) is relief from one height field per sprite, in millimetres
(owner, 2026-11-15: "Take advantage of the normal texture system to implement details without increasing polygon too
much"). Chunk-meshed shells cannot use the mod's shader, so each sprite comes in two variants (decision X5 A of
`2026-11-10-custom-shader-system`), and `EquipmentShellModel` picks one when it bakes a cell:

| File | Content | Used |
|---|---|---|
| `<name>.png` | albedo with the relief lit from the upper left and its crevices darkened | no shader pack, or `pbr_textures` off |
| `<name>_flat.png` | the same albedo without relief | a shader pack in use and `pbr_textures` on |
| `<name>_flat_n.png`, `<name>_flat_s.png` | LabPBR 1.3 normal (with AO and height) and specular of the flat albedo, encoded as the wiring's | the pack lights the flat albedo from them |

The baked sprite has no `_n`, so a pack never lights its relief twice. A baked sprite keeps the mean colour of the sprite
it replaced within 2 per channel, so paint tints and colours do not move; painted sprites stay neutral greys. The
unpainted relief nut is the exception: `BOLT_FACE_MEAN` = 78, near the prisms' black (owner 2026-11-15, R-W4).

| Sprite | Size | Relief |
|---|---|---|
| `equipment_bolt_face` | 32 x 32, stretched over one nut (`Mesh.disc`, corners on u) | hex nut 1.6 d across its flats, 30 degree chamfer, countersink, stud end 0.4 d proud; drawn for M20, every dimension in d; mean grey 78 |
| `motor_louvre` | 64 x 64, 1 m, tiled | 16 blades a metre, each face sloping out to its lip, the dark slot under it; neutral grey (body paint) |
| `radiator_core` | 64 x 64, 1 m, tiled | Horizontal tubes and alternating folded aluminium fins, with darker air gaps. Unpainted. |
| `equipment_cladding`, `painted_cladding` | 64 x 64, 2 m, tiled | today's jacketing laps, twice the texels; a band strap every metre (rows 0 and 32), drawn 2.5 mm proud |

The tool also ports the old generators of these sprites exactly (`VesselTextures.cladding`, `paintedCladding`,
`PumpSprites.boltFace`, removed from those tools on 2026-11-15), so a baked sprite equals today's pixels outside its new
relief. Run, from the repository root:

```
"C:/Users/wormz/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe" -I tools/pbr-textures/equipment_textures.py tmp/relief-sprites/sprites
cp tmp/relief-sprites/sprites/*.png src/main/resources/assets/icheme/textures/block/
```

`EquipmentTexturesTest` (client/fx) checks sizes, channel ranges, the absent `_n` beside a baked sprite, the mean
colours, the neutral painted sprites and the shell model's `<material>_flat` keys.

### Plain sprites (batch 2026-11-18-equipment-reflections)

The same run reads the plain sprites in `PLAIN` from `src/main/resources/assets/icheme/textures/block/`. Each
gets a copy as `<name>_flat.png`, a flat `<name>_flat_n.png` (128, 128, AO 255, height 255) and a uniform
`<name>_flat_s.png`. The roughness of each equipment finish is the table below; `LabFinish` (in `src/test`) holds the same values and `ReflectionClassTest` checks the maps against it.

| Finish | Roughness | Encoded smoothness | LabPBR green channel |
| --- | --- | --- | --- |
| Satin paint | 0.40 | 94 | 13, dielectric |
| Bare shafts and steel still bodies and tubes | 0.47 | 80 | 230, iron |
| Copper still tubes | 0.47 | 80 | 234, copper |
| Cast pump housings, volutes and fins | 0.62 | 54 | 13, dielectric |
| Galvanised grating | 0.70 | 42 | 230, iron |

The green channel uses the preset metals in the [LabPBR material standard](https://shaderlabs.org/wiki/LabPBR_Material_Standard).

The cladding relief uses the same broad roughness for painted and bare jacketing (0.55, encoded as 66). The shell
model uses `painted_cladding_flat` with dielectric F0 10. Bare jacketing keeps aluminium ID 232 and the band straps
keep their own map. The original shared `equipment_pipe`, flange, bolt and pump joint sprites keep their previous
LabPBR values. Copy the output with the relief sprites.

```
cp tmp/relief-sprites/sprites/*.png src/main/resources/assets/icheme/textures/block/
```

`ReflectionClassTest` (client/model) checks every plain `_flat_s` against the finish table, every `_flat` against its
sprite and the specular channels of both cladding variants.
The shell model JSON names each as `<material>_flat`, so a shader pack (with `pbr_textures` on) lights them from the maps.
`painted_shell` and `painted_head` use seamless 128 × 128 satin grain at 32 texels/m with no plate or weld lines.
`VesselTextures.java` writes their albedos. Regenerate the three flat companions after copying each revised base sprite
into the texture directory. The unpainted fallback sprites `vessel_shell` and `vessel_head` have no flat variant.

### The unpainted pump flange

`STEEL_TONED` writes `pump_flange_rim`, `pump_flange_disc` and `pump_flange_cover`: `pump_joint`, `pump_disc` and
`pump_cover` scaled to the mean of `equipment_flange` (135, 136, 136). The painted sprites have a mean of 214 to 223 for
their tint, so an unpainted flange that drew them was near white. The rim also gets the flange's flat maps.
`ReflectionClassTest.anUnpaintedMaterialDrawsNoSpriteMadeForPainting` keeps the two sets apart.

### Placed pipe finishes

The generator also writes two seamless 32 × 32 albedos. `pipe_mill_steel` keeps the revised mill-finish grain over
mean RGB (122, 128, 131). `pipe_satin_paint` uses the same grain at 38% contrast with neutral mean 236 for the line's
paint tint. The chunk model adds the broad world-space variation to these sprites when baking the placed pipe.
The `_flat` albedos have the same pixels, a neutral normal map and the bare iron or satin paint finish from
`ReflectionClass`. The two original pipe sprites still serve the item, instrument steel and cable marker bindings.
`EquipmentTexturesTest` checks the dedicated bindings, albedo means, grain contrast and LabPBR maps.

### Heavy gas turbine relief

`turbine_relief.py` uses NumPy and Pillow to write four maps each for the 1024 × 512 casing atlas and the 256 × 256
machined end cover. The reinforced casing has two oval inspection pads and two cast mounting lands with
recessed fasteners. Its neutral paint uses seamless circumferential cast grain. The atlas unwraps from exhaust to
inlet along the horizontal axis and wraps around the shaft along the vertical axis.
The machined cover has a bare-steel finish and stretches once across the disc in both render detail levels.

```
"C:/Users/wormz/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe" -I tools/pbr-textures/turbine_relief.py tmp/turbine-relief
cp tmp/turbine-relief/*.png src/main/resources/assets/icheme/textures/block/
```


### Equipment enclosure finishes

`enclosure_textures.py` generates 64 × 64 sprites for the plain equipment case, service door, instrument junction lid,
stack sampler door and valve positioner cover, with LabPBR companions for the equipment shell. The desalter's positioner
covers carry pipe-marker bands, amber for oil and cyan for water, with a flow arrow into a vessel wall (inlet) or out of it (outlet) and no words, in both rendering paths. It also generates baked
textures for the local controller case and service door and the pollution monitor case. Door artwork is mapped across
the outward face once. The stack sampler latch is modeled separately.

```powershell
python -I -B tools/pbr-textures/enclosure_textures.py src/main/resources/assets/icheme/textures/block
```


### Automated shutoff valve

`actuator_textures.py` (batch `2026-12-01-equipment-visual-refinements`) writes the valve's twelve sprites: the
rack-and-pinion body (128 x 64, once round its eight faces: grooves and a nameplate), a scotch yoke's can, the red coat
and the graphite casting (tiled by the metre), an end cap's face (screws, travel stop), the switch box's lid, side and
front, the position indicator's beacon and crown, the solenoid body and coil. Each as the baked sprite and its LabPBR
set; only the baked sprite is installed (a fluid device never takes the flat variant).

```powershell
python -I tools/pbr-textures/actuator_textures.py tmp/equipment-visuals/tex/sprites
```

Copy the twelve `<name>.png` (no `_flat`) into `src/main/resources/assets/icheme/textures/block/`.

### In-line filter (basket strainer)

`strainer_textures.py` (batch `2026-12-01-equipment-visual-refinements`) writes the strainer's three sprites: the blue
epoxy over sand-cast iron (tiled by the metre), the pot with a raised cast arrow pointing downstream and a size boss on
each side across the line (128 x 64, once round the pot's body and up it) and the crown of the cover's dome with its vent
plug. It imports `Face` from `actuator_textures.py`. Only the baked
sprites are installed.

```powershell
python -I tools/pbr-textures/strainer_textures.py tmp/equipment-visuals/strainer-sprites
```

### Concrete, steelwork, grating and handrails (`structure_textures.py`)

`structure_textures.py` (batch `2026-12-22-model-texture-review`, S1) writes the plain structure sprites at 64 texels a
metre; they had 16. Each keeps its material's period and the mean colour of the sprite it replaced. Write them into the
block texture folder, then run `equipment_textures.py` for the `_flat`, `_n` and `_s` copies of those with a reflection class.

```powershell
python -I tools/pbr-textures/structure_textures.py src/main/resources/assets/icheme/textures/block
```

### Component families (`family_textures.py`)

`family_textures.py` (batch `2026-12-01-equipment-visual-refinements`, `TEXTURE_FAMILIES_REVIEW.md`) writes the sprites of
the component families that shared the catch-all machine, cladding and steelwork sprites. Each is 64 x 64 for one metre,
tiled (`Mesh.Material` period 1; `duct` 128 x 128 for two metres, period 2, as the cladding most ducts were drawn with,
so no face splits into more pieces), with its LabPBR set; the equipment shell names both variants (`<material>`,
`<material>_flat`). The painted sprites are neutral greys at mean 236 (`Paint.SPRITE_VALUE`; the guard mesh 200, its holes
show), so the player's paint tints them as before. No weld seams: joints are bolted flanges, folded seams and cast parting
lines. It imports `Face` from `actuator_textures.py`.


The electrical substation's sprites (batch `2026-12-01-control-system`, `SUBSTATION_LOOK_REVIEW.md`, `7770cdf88`) are in the same file:
`porcelain`, `battery_door` (a battery cabinet's front) and `switchgear_panel` (a switchgear cubicle's front), the last two
stretched once over their face.
| Sprite | Material | Paint | Relief |
|---|---|---|---|
| `duct` | `DUCT` | body | bolted angle flange along the top (bolts 125 mm), folded standing seam, cross-broken panel |
| `conveyor` | `CONVEYOR` | body | sectional plate, one external bolted flange joint a metre |
| `fan_housing` | `FAN_HOUSING` | body | flat-bar stiffeners in a 0.5 m grid |
| `fan_guard` | `FAN_GUARD` | structure | expanded metal (dark holes) |
| `burner` | `BURNER` | body | register blades all over, the gaps in shadow (not black) |
| `cabinet` | `CABINET` | body | sheet grain only |
| `transformer` | `TRANSFORMER` | body | vertical cooling fins 125 mm apart |
| `gearbox_casing` | `GEARBOX_CASING` | body | enamelled casting: soft broad tone, no speckle |
| `turbine_casting` | `TURBINE_CASTING` | body | enamelled casting: soft broad tone, no speckle (was the pump casting sprite) |
| `compressor_frame` | `COMPRESSOR_FRAME` | body | enamelled casting: soft broad tone, no speckle |
| `valve_body` | `VALVE_BODY` | body | enamelled casting: soft broad tone, no speckle |
| `generator_panel` | `GENERATOR_PANEL` | body | a generator frame's flat-bar ribs 250 mm apart, no openings or labels |
| `intake_screen` | `INTAKE_SCREEN` | none (line device) | stainless wedge-wire bars and slots, two hoop bands |
| `burner_casing` | `BURNER_CASING` | none (red enamel, #B8322A) | smooth cast grain only; a shell boiler's monoblock burner housing (batch `2026-12-12-boiler-finish`) |

A tiled sprite carries only the finish its part has all over (batch `2026-12-01-equipment-visual-refinements`,
`ROTATING_TEXTURES_REVIEW.md`: features drawn into a sprite tiled by the metre came back on every metre of every face).
A feature the real part has once is its own sprite, stretched once over the face the design places it on; its relief is
lit at the texel size of a typical part (`SPRITES`' fourth field):

| Sprite | Material | Size | Placed on | Relief |
|---|---|---|---|---|
| `gearbox_fins` | `GEARBOX_FINS` | 64 x 64, tiled | a gearbox's lower casing sides | vertical cast fins 125 mm apart, 8 mm proud |
| `gearbox_flange` | `GEARBOX_FLANGE` | 64 x 16, tiled along, one flange deep | the split flange's outer edges | joint line, a cast bolt boss every 250 mm |
| `gearbox_cover` | `GEARBOX_COVER` | 64 x 64, once | the inspection cover's top | raised plate, ten hex bolts, lifting handle, maker's plate |
| `compressor_door` | `COMPRESSOR_DOOR` | 64 x 64, once | each throw's crankcase door and crosshead door | rounded door, ring of 12 studs, handle |
| `relief_disc` | `RELIEF_DISC` | 64 x 64, once | the relief diaphragm on a steam turbine's LP exhaust hood | clamping ring with 16 bolts, the thin disc inside it scored crosswise |
| `cabinet_door` | `CABINET_DOOR` | 64 x 64, once | a cabinet's front (still control box, converter cabinet, boiler access door) | door in its frame gap, hinges, handle and lock, louvre strip, nameplate |
| `valve_arrow` | `VALVE_ARROW` | 128 x 64, once round and once along (`Mesh.band`) | a valve body whose line's flow has one direction (the stirred reactor's bottom valve) | one raised flow arrow, a size boss opposite |

`duct_bare` and `valve_body_bare` are the line devices' unpainted copies (`fluid_device.json`: the hopper, the gas intake
and the valves), the same shading on `equipment_machine`'s colour. Only these and `intake_screen` are bound there.

```powershell
python -I tools/pbr-textures/family_textures.py tmp/texture-families/sprites
```

Copy every written PNG into `src/main/resources/assets/icheme/textures/block/`. `EquipmentTexturesTest` checks the maps,
the neutral greys and the flat keys; `ReflectionClassTest` the finishes (paint, cast for the castings and the gearbox,
compressor and valve features, steel for the screen).

### Gas turbine heat-recovery jacketing

`recovery_textures.py` generates an opaque, tileable rolled metal jacket and an airtight service hatch.
The jacket takes its base albedo from the adjoining stainless sheet. Each 64 × 64 albedo has matching LabPBR maps.
The hatch face uses one sprite per opening and leaves the
visible frame depth to the model.

```powershell
python -I -B tools/pbr-textures/recovery_textures.py src/main/resources/assets/icheme/textures/block
```
