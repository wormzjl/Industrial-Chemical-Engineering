"""The in-line filter's sprites: a cast basket strainer in blue epoxy (batch 2026-12-01-equipment-visual-refinements;
owner, with photos of blue cast strainers: "refine the in-line filter model so it looks more like this", then "make it
something like this"; review item F11: cast grain, a cast flow arrow and a size boss, no paper label).

Run with Python 3 (standard library only): strainer_textures.py <output folder>. Written as actuator_textures.py writes
its sprites (baked albedo, and the LabPBR set of the flat albedo, which a fluid device does not install).

- strainer_body (64 x 64, tiled by the metre): blue epoxy over sand-cast iron, a grain of one and two texels.
- strainer_pot (128 x 64, stretched once round the pot's body and once up it, image up the pot): the same coat, darker
  under the shoulder and towards the bottom; on each side across the line (u = 0.25 and 0.75) a raised cast arrow
  pointing downstream and under it a cast size boss. The pot's frame has its reference along the line (u = 0 downstream)
  and u grows with the angle, so seen from outside u grows to the right: the arrow at u = 0.25 points left (to smaller
  u) and the one at u = 0.75 right; both point downstream.
- strainer_cover (64 x 64, stretched once over the crown of the cover's dome): the vent plug on its boss (the cover's
  flange, dome and nuts are polygons)."""
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import jhash, lab_finish, lit, matched, mean, normal_map, png, relief, specular_map, to_bytes
from actuator_textures import Face, STEEL, SCREW

BLUE = (34, 86, 170)            # the photographed strainers' blue epoxy (brighter than RAL 5005)
BLUE_FINISH = lab_finish(.38, 13)
RAISED = (56, 112, 196)          # the coat worn thin on a casting's raised marks, catching the light


class Cast(Face):
    """A coated casting: the sand's grain of one and two texels (about +-12 levels) under a thin orange peel, and a
    darkening `shade(y)` (1 none) where the coat lies in a corner."""

    def __init__(self, w, h, seed, shade=None):
        super().__init__(w, h, BLUE, BLUE_FINISH, seed, grain=2.0)
        self.shade = shade or (lambda y: 1.0)

    def albedo(self):
        out = super().albedo()
        for y, row in enumerate(out):
            dark = self.shade(y)
            for x, c in enumerate(row):
                sand = (jhash(x, y, self.seed + 11) - .5) * 14 + (jhash(x // 2, y // 2, self.seed + 13) - .5) * 10
                row[x] = tuple((v + sand) * dark for v in c)
        return out


def arrow(f, cx, cy, length, shaft, head, head_length, direction, level):
    """A raised cast arrow centred at (cx, cy), `length` texels tip to tail, pointing to +x (`direction` 1) or -x."""
    tip = cx + direction * length / 2
    neck = tip - direction * head_length
    tail = cx - direction * length / 2

    def inside(x, y):
        along = (x - tail) * direction
        stem = min(along, (neck - x) * direction + .5, shaft / 2 - abs(y - cy))
        # The head: a triangle from the neck (half height `head` / 2) to the tip.
        to_tip = (tip - x) * direction
        flank = (head / 2) * to_tip / head_length - abs(y - cy)
        point = min((x - neck) * direction, to_tip, flank * head_length / (head_length ** 2 + (head / 2) ** 2) ** .5)
        return max(stem, point)
    f.shape(inside, level, RAISED, None, .8)


def size_boss(f, cx, cy):
    """A cast pad with the size's raised figures (read as marks, not text: the sprite serves every size)."""
    f.rect(cx - 7, cy - 4, cx + 7, cy + 4, 1.6, None, None, 2.5, 1.2)
    f.rect(cx - 4.5, cy - 2, cx - 3, cy + 2, 1.2, RAISED, None, 0, .5, True)        # a figure
    f.rect(cx - 1.5, cy - 2, cx + .5, cy - .5, 1.2, RAISED, None, 0, .5, True)      # a figure's bar
    f.rect(cx - 1.5, cy + .5, cx + .5, cy + 2, 1.2, RAISED, None, 0, .5, True)
    f.rect(cx + 2.5, cy - 2, cx + 4.5, cy + 2, 1.2, RAISED, None, .8, .5, True)     # the unit's mark


def strainer_body():
    return Cast(64, 64, 307), (15.6, 15.6)


def strainer_pot():
    # The image's top row is the pot's shoulder: the coat darker in the corner under it and towards the bottom's chamfer.
    f = Cast(128, 64, 311, lambda y: 1 - .10 * max(0, 1 - y / 5) - .07 * max(0, (y - 54) / 9))
    for cx, direction in ((32, -1), (96, 1)):
        arrow(f, cx, 22, 26, 4, 11, 8, direction, 3.0)
        size_boss(f, cx, 36)
    return f, (8.0, 12.0)


def strainer_cover():
    f = Cast(64, 64, 317)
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
