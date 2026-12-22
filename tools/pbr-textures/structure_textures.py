"""The plain structure sprites at 64 texels a metre (batch 2026-12-22-model-texture-review, S1): the concrete under the
machines, the painted and bare steelwork, the painted supports, the bar grating and the handrails. They had 16 a metre;
the shells beside them have 32 and the machines' own parts 64.

Run with Python 3 (standard library only): structure_textures.py <output folder>. Each sprite keeps the period of its
Mesh.Material, so no face splits into more polygons, and the mean colour of the 16-texel sprite it replaces, so nothing
gets lighter or darker from afar. Tiled sprites carry surface finish only: no form joints, tie holes, stains or bolts, which
would come back on every tile. equipment_textures.py then writes the shader-pack copies (_flat, _n, _s) of the sprites
that have a reflection class, from these files.

- equipment_concrete (128 x 128 for two metres): formed concrete. The restrained warm-grey clusters of the sprite the
  owner chose on 2026-10-30 (NATURAL_TOWER_SUPPORT_REVIEW.md), their edges softened, over fine sand grain; a few bug
  holes, each with its lit lower lip.
- painted_support (128 x 128 for two metres), painted_steelwork, rack_steelwork, equipment_steelwork (64 x 64 for one):
  rolled steel under a brushed coat: orange peel, and faint strokes along the member (image v).
- equipment_grating: galvanised bar grating. Bearing bars 62 mm apart with their lit edges, twisted cross rods 125 mm
  apart, shadow between (twice the real pitches, the least that still reads at this scale).
- equipment_handrail: safety yellow enamel on tube.
"""
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import NEUTRAL, jhash, matched, png, to_bytes


def smooth(x, y, n, columns, rows, seed):
    """Signed value noise on a lattice of columns x rows that wraps at the edges of an n x n sprite."""
    u, v = (x + .5) / n * columns, (y + .5) / n * rows
    i, j = int(u), int(v)
    f, g = u - i, v - j
    f, g = f * f * (3 - 2 * f), g * g * (3 - 2 * g)
    at = lambda a, b: jhash(a % columns, b % rows, seed)
    return 2 * ((at(i, j) * (1 - f) + at(i + 1, j) * f) * (1 - g) + (at(i, j + 1) * (1 - f) + at(i + 1, j + 1) * f) * g) - 1


def grain(x, y, seed):
    return 2 * jhash(x, y, seed) - 1


def toned(field, target):
    """A field of tone offsets over a colour, its mean the colour's."""
    return matched([[tuple(c + d for c in target) for d in row] for row in field], target)


def concrete():
    n = 128
    out = [[0.0] * n for _ in range(n)]
    for y in range(n):
        for x in range(n):
            out[y][x] = (3.0 * smooth(x, y, n, 3, 3, 501) + 2.6 * smooth(x, y, n, 7, 6, 502)      # the pour's tone
                         + 1.5 * smooth(x, y, n, 29, 31, 503) + 1.6 * grain(x, y, 504))           # sand
    for k in range(26):                                                                         # the clusters, 60 to 190 mm
        cx, cy = jhash(k, 1, 505) * n, jhash(k, 2, 505) * n
        rx, ry = 2 + 4 * jhash(k, 3, 505), 2 + 4 * jhash(k, 4, 505)
        tone = (7.5 if jhash(k, 5, 505) > .3 else -7.0) * (.6 + .4 * jhash(k, 6, 505))
        for dy in range(-9, 10):
            for dx in range(-9, 10):
                x, y = int(cx + dx) % n, int(cy + dy) % n
                r = math.hypot(dx / rx, dy / ry) + .28 * grain(x, y, 506)
                if r < 1: out[y][x] += tone * min(1.0, 3 * (1 - r))
    for k in range(38):                                                                         # bug holes, 16 to 30 mm
        x, y = int(jhash(k, 1, 507) * n), int(jhash(k, 2, 507) * n)
        deep = 14 + 16 * jhash(k, 3, 507)
        out[y][x] -= deep
        if jhash(k, 4, 507) > .55: out[y][(x + 1) % n] -= .7 * deep
        out[(y + 1) % n][x] += 7
    return toned(out, (155.6, 153.6, 143.6))


def coat(n, seed, target, strength=1.0):
    """Paint on rolled steel: orange peel at two scales, faint strokes along v."""
    across = n // 2
    return toned([[strength * (1.3 * smooth(x, y, n, across, across, seed) + 1.0 * smooth(x, y, n, n // 5, 5 * n // 64, seed + 1)
                               + .8 * smooth(x, y, n, 5 * n // 64, 3 * n // 64, seed + 2) + .7 * grain(x, y, seed + 3))
                   for x in range(n)] for y in range(n)], target)


def grating():
    n = 64
    out = []
    for y in range(n):
        row = []
        for x in range(n):
            bar, rod = x % 4, y % 8
            if bar == 1: c = (190, 194, 190)                                   # a bearing bar's lit top edge
            elif bar == 2: c = (134, 138, 135)                                 # its side, going down
            elif rod == 3: c = (150, 154, 150) if (x // 4 + y // 8) % 2 else (136, 140, 137)   # a twisted cross rod
            else: c = (40, 43, 44)
            t = 3.5 * grain(x, y, 521) + 3 * smooth(x, y, n, 7, 7, 522)
            row.append(tuple(v + t for v in c))
        out.append(row)
    return matched(out, (103.7, 106.3, 104.0))


NEUTRAL_GREY = (NEUTRAL - .5,) * 3
SPRITES = {
    "equipment_concrete": concrete,
    "painted_support": lambda: coat(128, 531, NEUTRAL_GREY),
    "painted_steelwork": lambda: coat(64, 541, NEUTRAL_GREY),
    "equipment_steelwork": lambda: coat(64, 551, (104.1, 110.1, 117.1), 1.2),
    "rack_steelwork": lambda: coat(64, 561, (145.1, 151.1, 156.1), 1.2),
    "equipment_grating": grating,
    "equipment_handrail": lambda: coat(64, 571, (214.1, 172.1, 36.1), 1.2),
}


def main():
    if len(sys.argv) != 2: sys.exit("usage: structure_textures.py <output folder>")
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    for name, build in SPRITES.items(): png(out / (name + ".png"), to_bytes(build()), False)
    print("wrote %s to %s" % (", ".join(SPRITES), out))


if __name__ == "__main__":
    main()
