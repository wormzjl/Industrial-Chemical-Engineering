"""Generate the gas turbine heat-recovery jacket and access hatch textures."""

import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from enclosure_textures import Face, GASKET, SIZE, hinge, write_face
from equipment_textures import (
    SOURCE, STEEL, lit, matched, mean, normal_map, png, read_png, relief, specular_map, to_bytes,
)


def jacket(out):
    name = "heat_recovery_panel"
    # Match STAINLESS_LINE on the adjoining duct and stack. Only the panel relief differs.
    sheet = read_png(Path(SOURCE) / "still_stainless_line.png")
    width, height = len(sheet[0]), len(sheet)
    colour = [[sheet[y * height // SIZE][x * width // SIZE] for x in range(SIZE)] for y in range(SIZE)]
    profile = [((1 + math.cos(2 * math.pi * 4 * (x + .5) / SIZE)) / 2) ** 2
               for x in range(SIZE)]
    surface = [[2.5 * level for level in profile] for _ in range(SIZE)]
    finish = [[STEEL] * SIZE for _ in range(SIZE)]
    shading = relief(surface, 1000 / SIZE, 1000 / SIZE, True)
    png(out / (name + ".png"), to_bytes(matched(lit(colour, shading), mean(colour))), False)
    png(out / (name + "_flat.png"), colour, False)
    png(out / (name + "_flat_n.png"), normal_map(surface, shading), True)
    png(out / (name + "_flat_s.png"), specular_map(finish), True)


def hatch():
    face = Face(163, 146)
    face.finish = [[STEEL] * SIZE for _ in range(SIZE)]
    face.raised((4, 3, 60, 61), 2.5, 122, STEEL, 3)
    face.raised((7, 6, 57, 58), 3, 101, GASKET, 2)
    face.raised((9, 8, 55, 56), 6, 180, STEEL, 2, bevel=2)
    for y in (14, 43):
        hinge(face, 4, y, 6, width=10, length=7)
        face.raised((48, y + 1, 61, y + 6), 8, 116, STEEL, 1)
        face.raised((52, y - 1, 55, y + 8), 10, 152, STEEL, 1)
    face.raised((18, 25, 27, 39), 9, 149, STEEL, 2)
    face.raised((21, 27, 24, 37), 6.8, 104, STEEL, 1)
    return face


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: recovery_textures.py <output folder>")
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    jacket(out)
    write_face(out, "heat_recovery_hatch", hatch(), (13, 17), pbr=True)


if __name__ == "__main__":
    main()
