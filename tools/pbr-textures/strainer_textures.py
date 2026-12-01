"""The in-line filter's sprites: a cast Y-strainer in blue epoxy (batch 2026-12-01-equipment-visual-refinements; owner,
with a photo of blue ductile-iron strainers: "refine the in-line filter model so it looks more like this").

Run with Python 3 (standard library only): strainer_textures.py <output folder>. Written as actuator_textures.py writes
its sprites (baked albedo, and the LabPBR set of the flat albedo, which a fluid device does not install).

- strainer_body (64 x 64, tiled by the metre): blue epoxy over cast iron, its orange peel and a faint casting texture.
- strainer_leg (128 x 64, stretched once round the screen leg and once along it): the same coat with the maker's white
  label across the leg, as on the photographed strainers.
- strainer_cover (64 x 64, stretched once over the cover's face): the cast cover, its raised rim, a recessed field and
  the blow-off plug's hexagon in the middle (the cover's bolts are polygons or relief nuts of their own)."""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import lab_finish, lit, matched, mean, normal_map, png, relief, specular_map, to_bytes
from actuator_textures import Face, STEEL, SCREW

BLUE = (34, 86, 170)            # blue epoxy (RAL 5005 signal blue) as on the photographed strainers
BLUE_FINISH = lab_finish(.38, 13)
LABEL = (232, 232, 226)
INK = (70, 74, 80)


def strainer_body():
    return Face(64, 64, BLUE, BLUE_FINISH, 307, grain=6.0), (15.6, 15.6)


def strainer_leg():
    f = Face(128, 64, BLUE, BLUE_FINISH, 311, grain=6.0)
    # The label an eighth of the way round from the leg's reference side (across the line), between that side and the
    # top: towards a viewer beside the line and above it. Two thirds of the way to the cover, clear of the outlet's elbow.
    f.rect(4, 10, 28, 30, .3, LABEL, lab_finish(.6, 13), 0.8, .4)
    f.rect(7, 13, 25, 15.5, .4, (40, 44, 90), None, 0, .2)              # the maker's name in blue
    for k in range(3):
        y = 18.5 + 3.2 * k
        f.rect(7, y, 25 - 5 * (k % 2), y + 1.0, .35, INK, None, 0, .2)
    return f, (6.0, 6.0)


def strainer_cover():
    f = Face(64, 64, BLUE, BLUE_FINISH, 317, grain=6.0)
    f.disc(32, 32, 31.5, 1.6, None, None, 2)                          # the cover's face standing on its rim
    f.disc(32, 32, 22, -.4, (30, 78, 156), None, 2)                    # the recessed field inside the bolt circle
    f.disc(32, 32, 9.5, 1.4, None, None, 1.5)                          # the plug's boss
    f.hexagon(32, 32, 6.5, 3.6, SCREW, STEEL)                         # the blow-off plug
    f.hexagon(32, 32, 2.6, 2.8, (96, 100, 104), STEEL, .4)            # its square drive, worn round
    return f, (3.0, 3.0)


SPRITES = {"strainer_body": (strainer_body, True), "strainer_leg": (strainer_leg, True), "strainer_cover": (strainer_cover, False)}


def main():
    if len(sys.argv) != 2: sys.exit("usage: strainer_textures.py <output folder>")
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    for name, (build, wrap) in SPRITES.items():
        face, texel = build()
        flat = face.albedo()
        shading = relief(face.height, *texel, wrap)
        png(out / (name + ".png"), to_bytes(matched(lit(flat, shading), mean(flat))), False)
        png(out / (name + "_flat.png"), to_bytes(flat), False)
        png(out / (name + "_flat_n.png"), normal_map(face.height, shading), True)
        png(out / (name + "_flat_s.png"), specular_map(face.finish), True)
    print("wrote %d sprites (+ _flat, _flat_n, _flat_s) to %s" % (len(SPRITES), out))


if __name__ == "__main__":
    main()
