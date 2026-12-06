"""Generate the opaque equipment and instrument enclosure sprites.

Run with Python 3: enclosure_textures.py <output folder>. The chunk-meshed
enclosures have a baked albedo and a matching LabPBR 1.3 set. The static
block models use baked albedo only. All faces are drawn upright once over
the sprite, except the plain service case which tiles on both axes.
"""

import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import (
    NEUTRAL, PAINT, STEEL, clamp, lab_finish, lit, matched, mean,
    normal_map, plate, png, relief, specular_map, to_bytes, write_flat,
)


SIZE = 64
GASKET = lab_finish(.80, 10)
SATIN_ALUMINIUM = lab_finish(.50, 232)


class Face:
    """Layers of colour, height (mm) and finish over one powder-coated face."""

    def __init__(self, base, seed):
        self.base = [[base] * SIZE for _ in range(SIZE)]
        self.height = [[0.0] * SIZE for _ in range(SIZE)]
        self.finish = [[PAINT] * SIZE for _ in range(SIZE)]
        self.seed = seed

    def raised(self, bounds, level, shade, finish=PAINT, radius=0, bevel=1.5):
        """Lay a rounded face, with a narrow chamfer up from the surrounding sheet."""
        left, top, right, bottom = bounds
        cx, cy = (left + right) / 2, (top + bottom) / 2
        flat_x, flat_y = (right - left) / 2 - radius, (bottom - top) / 2 - radius
        for y in range(top, bottom):
            for x in range(left, right):
                dx = abs(x + .5 - cx) - flat_x
                dy = abs(y + .5 - cy) - flat_y
                inset = radius - math.hypot(max(0, dx), max(0, dy)) - min(0, max(dx, dy))
                if inset < 0:
                    continue
                self.base[y][x] = shade
                self.finish[y][x] = finish
                underneath = self.height[y][x]
                self.height[y][x] = underneath + min(1, inset / bevel) * (level - underneath)

    def albedo(self):
        return [[self.colour(x, y) for x in range(SIZE)] for y in range(SIZE)]

    def colour(self, x, y):
        base = self.base[y][x]
        rgb = (base,) * 3 if isinstance(base, int) else base
        texture = .30 * plate(x, y, SIZE, self.seed)
        return tuple(clamp(channel + texture) for channel in rgb)


def screw(face, x, y, deck, radius=3):
    """Captive slotted head in a shallow seat."""
    seat = radius + 1
    face.raised((x - seat, y - seat, x + seat, y + seat), deck - .7, 157, PAINT, seat)
    face.raised((x - radius, y - radius, x + radius, y + radius), deck + 1.6, 178, STEEL, radius)
    face.raised((x - radius + 1, y, x + radius - 1, y + 1), deck + .2, 105, STEEL)


def hinge(face, x, y, deck, width=7, length=8):
    """Compact hinge leaf and vertical knuckle."""
    face.raised((x, y, x + width, y + length), deck + 1.4, 180, STEEL, 1)
    face.raised((x + 1, y - 1, x + 4, y + length + 1), deck + 3.5, 163, STEEL, 1)


def service_door():
    face = Face(217, 63)
    face.raised((4, 3, 60, 61), 1, 119, GASKET, 3)
    face.raised((5, 4, 59, 60), 4, 232, radius=3)
    hinge(face, 4, 12, 4)
    hinge(face, 4, 44, 4)
    face.raised((47, 25, 54, 38), 4.7, 146, STEEL, 2)
    face.raised((49, 26, 52, 35), 7, 171, STEEL, 1)
    face.raised((49, 36, 52, 38), 4.2, 113, STEEL, 1)
    return face


def junction_cover():
    face = Face(210, 59)
    face.raised((3, 3, 61, 61), 1, 124, GASKET, 7)
    face.raised((5, 5, 59, 59), 3.8, 219, radius=6, bevel=3)
    face.raised((14, 14, 50, 50), 4.3, 225, radius=5, bevel=2)
    for x, y in ((12, 12), (52, 12), (12, 52), (52, 52)):
        screw(face, x, y, 3.8)
    return face


def stack_sampler():
    face = Face(218, 91)
    face.raised((4, 2, 60, 62), 1.2, 126, GASKET, 4)
    face.raised((6, 3, 58, 61), 4.5, 229, radius=3, bevel=2)
    hinge(face, 4, 9, 4.5, length=7)
    hinge(face, 4, 46, 4.5, length=7)
    # A riveted instrument plate. The latch is part of the cabinet mesh.
    face.raised((22, 11, 42, 19), 5.8, 182, SATIN_ALUMINIUM, 1)
    face.raised((23, 14, 25, 16), 6.2, 142, STEEL, 1)
    face.raised((39, 14, 41, 16), 6.2, 142, STEEL, 1)
    return face


# Upright bitmap lettering stays crisp when the covers' sprites are sampled with nearest filtering.
POSITIONER_LETTERS = {
    "A": ("0110", "1001", "1001", "1111", "1001", "1001"),
    "B": ("1110", "1001", "1110", "1001", "1001", "1110"),
    "E": ("1111", "1000", "1110", "1000", "1000", "1111"),
    "I": ("1111", "0110", "0110", "0110", "0110", "1111"),
    "L": ("1000", "1000", "1000", "1000", "1000", "1111"),
    "N": ("1001", "1101", "1101", "1011", "1011", "1001"),
    "O": ("0110", "1001", "1001", "1001", "1001", "0110"),
    "R": ("1110", "1001", "1001", "1110", "1010", "1001"),
    "T": ("1111", "0110", "0110", "0110", "0110", "0110"),
    "U": ("1001", "1001", "1001", "1001", "1001", "0110"),
    "W": ("10001", "10001", "10101", "10101", "11011", "10001"),
}
# Match DesalterPlantPorts.OIL and .WATER.
OIL_MARKING = (230, 172, 104)
WATER_MARKING = (118, 203, 210)


def positioner_legend(face, word, top):
    glyphs = [POSITIONER_LETTERS[letter] for letter in word]
    width = 2 * (sum(len(rows[0]) for rows in glyphs) + len(glyphs) - 1)
    left = (SIZE - width) // 2
    for rows in glyphs:
        for dy, row in enumerate(rows):
            for dx, bit in enumerate(row):
                if bit == "1":
                    x, y = left + 2 * dx, top + 2 * dy
                    for py in (y, y + 1):
                        for px in (x, x + 1):
                            face.base[py][px] = (21, 29, 32)
        left += 2 * (len(rows[0]) + 1)


def positioner_cover(marker=None):
    face = Face(189, 74)
    face.raised((3, 3, 61, 61), 1.5, 132, GASKET, 10)
    face.raised((5, 5, 59, 59), 5, 208, radius=9, bevel=3)
    if marker is not None:
        stream, direction, colour = marker
        # Split the label above and below the cable gland that the model mounts at the centre.
        for top, word in ((8, stream), (41, direction)):
            face.raised((5, top, 59, top + 15), 5.6, (43, 48, 49), PAINT, 2)
            face.raised((6, top + 1, 58, top + 14), 6.1, colour, PAINT, 1)
            positioner_legend(face, word, top + 2)
        for x in (12, 52):
            screw(face, x, 32, 5)
        return face
    for x, y in ((13, 13), (51, 13), (13, 51), (51, 51)):
        screw(face, x, y, 5)
    face.raised((19, 18, 42, 24), 5.8, 173, SATIN_ALUMINIUM, 1)
    # A sealed round calibration plug with two pin-spanner recesses.
    face.raised((21, 31, 39, 49), 5.8, 169, PAINT, 9)
    face.raised((23, 33, 37, 47), 7, 175, STEEL, 7, bevel=2.5)
    face.raised((25, 39, 28, 42), 6.1, 121, STEEL, 1)
    face.raised((32, 39, 35, 42), 6.1, 121, STEEL, 1)
    return face


def controller_case():
    face = Face(226, 83)
    face.raised((2, 2, 62, 62), 1.1, 219, radius=2)
    face.raised((4, 4, 60, 60), 2.7, 231, radius=2, bevel=2.5)
    return face


def controller_service():
    face = Face(226, 82)
    face.raised((5, 6, 59, 58), .6, 166, GASKET, 3)
    face.raised((7, 8, 57, 56), 2.5, 228, radius=2)
    for x, y in ((12, 13), (52, 13), (12, 51), (52, 51)):
        screw(face, x, y, 2.5, radius=2)
    return face


def monitor_case():
    face = Face(225, 85)
    face.raised((2, 3, 62, 61), 1.2, 208, radius=4)
    face.raised((5, 5, 59, 59), 2.8, 228, radius=3, bevel=3)
    return face


def write_face(out, name, face, mm_per_texel, pbr):
    flat = face.albedo()
    shading = relief(face.height, *mm_per_texel, False)
    baked = matched(lit(flat, shading), mean(flat))
    png(out / (name + ".png"), to_bytes(baked), False)
    if pbr:
        png(out / (name + "_flat.png"), flat, False)
        png(out / (name + "_flat_n.png"), normal_map(face.height, shading), True)
        png(out / (name + "_flat_s.png"), specular_map(face.finish), True)


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: enclosure_textures.py <output folder>")
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)

    case = Face(NEUTRAL, 61).albedo()
    png(out / "equipment_service_case.png", case, False)
    write_flat(out, "equipment_service_case", case, PAINT)
    for name, face, texel in (
        ("equipment_service_door", service_door(), (8, 13)),
        ("instrument_junction_cover", junction_cover(), (4, 4)),
        ("stack_sampling_cover", stack_sampler(), (6, 10)),
        ("valve_positioner_cover", positioner_cover(), (3.5, 4)),
    ):
        write_face(out, name, face, texel, pbr=True)
    for name, stream, direction, colour in (
        ("desalter_oil_in", "OIL", "IN", OIL_MARKING),
        ("desalter_water_in", "WATER", "IN", WATER_MARKING),
        ("desalter_oil_out", "OIL", "OUT", OIL_MARKING),
        ("desalter_brine_out", "BRINE", "OUT", WATER_MARKING),
    ):
        write_face(out, name, positioner_cover((stream, direction, colour)), (3.5, 4), pbr=True)
    for name, face, texel in (
        ("local_controller_case", controller_case(), (8, 10)),
        ("local_controller_service", controller_service(), (8, 10)),
        ("pollution_monitor_case", monitor_case(), (8, 9)),
    ):
        write_face(out, name, face, texel, pbr=False)


if __name__ == "__main__":
    main()
