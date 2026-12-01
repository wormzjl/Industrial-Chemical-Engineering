# Safety sign sprites

Batch: `2026-12-01-equipment-visual-refinements`, package S-A (safety signs). Available since 2026-12-01.

`sign_sprites.py` draws the six sign plates' sprites from the simplified ISO 7010 shapes of the option sheet
(`documentation/2026-12-01-equipment-visual-refinements/options/signs-and-sockets.html`, the inline SVG symbols). The
drawings are the project's own, so they can be redistributed. The signs are W012 electricity, W017 hot surface, W018
automatic start-up, M003 wear ear protection, W021 flammable material and P003 no open flame.

Each sprite is a 64 x 64 plate face: the pictogram on a white enamel plate with a thin grey rim, supersampled 4 x 4 per
pixel. The script writes `sign_<id>.png` (baked), `sign_<id>_flat.png` (the same pixels), `sign_<id>_flat_n.png` (a flat
normal map) and `sign_<id>_flat_s.png` (the paint finish of `tools/pbr-textures`). It uses `png`, `write_flat` and `PAINT`
from `tools/pbr-textures/equipment_textures.py` and needs no other library.

## Run

```text
python -I tools/safety-signs/sign_sprites.py src/main/resources/assets/icheme/textures/block --sheet tmp/safety-signs/sheet.png
```

`--sheet` also writes a preview of the six sprites at 4x. The game maps them through `Mesh.Material.SIGN_*` and the
`sign_*` keys of `models/block/equipment_shell.json`. The plates are placed by `science/equipment/EquipmentSigns`.

## History

- 2026-12-01: first version, six sprites (package S-A).
