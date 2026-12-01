"""The in-line filter's sprites: a cast basket strainer in blue epoxy (batch 2026-12-01-equipment-visual-refinements;
owner, with photos of blue cast strainers: "refine the in-line filter model so it looks more like this", then "make it
something like this").

Run with Python 3 (standard library only): strainer_textures.py <output folder>. Written as actuator_textures.py writes
its sprites (baked albedo, and the LabPBR set of the flat albedo, which a fluid device does not install).

- strainer_body (64 x 64, tiled by the metre): blue epoxy over cast iron, its orange peel and a faint casting texture.
- strainer_pot (128 x 64, stretched once round the pot's body and once up it): the same coat with the maker's small
  white label a quarter of the way round (across the line, towards a viewer beside it), just under the shoulder.
- strainer_cover (64 x 64, stretched once over the crown of the cover's dome): the vent plug on its boss (the cover's
  flange, dome and nuts are polygons)."""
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


def strainer_pot():
    f = Face(128, 64, BLUE, BLUE_FINISH, 311, grain=6.0)
    # The pot's reference is along the line (u = 0, under a nozzle): the label a quarter of the way round, across the line.
    c = 32
    f.rect(c - 6, 8, c + 6, 17, .3, LABEL, lab_finish(.6, 13), 0.5, .4)
    f.rect(c - 4.5, 9.5, c + 4.5, 11, .4, (40, 44, 90), None, 0, .2)        # the maker's name in blue
    for k in range(3):
        y = 12.3 + 1.6 * k
        f.rect(c - 4.5, y, c + 4.5 - 3 * (k % 2), y + .7, .35, INK, None, 0, .2)
    return f, (8.0, 12.0)


def strainer_cover():
    f = Face(64, 64, BLUE, BLUE_FINISH, 317, grain=6.0)
    f.disc(32, 32, 30, 1.0, None, None, 3)                            # the crown of the cover's dome
    f.disc(32, 32, 19, 2.2, None, None, 2)                            # the vent plug's boss
    f.hexagon(32, 32, 14, 5.0, SCREW, STEEL)                          # the blow-off plug
    f.hexagon(32, 32, 5.5, 3.8, (96, 100, 104), STEEL, .6)            # its square drive, worn round
    return f, (1.6, 1.6)


SPRITES = {"strainer_body": (strainer_body, True), "strainer_pot": (strainer_pot, True), "strainer_cover": (strainer_cover, False)}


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
