"""The automated shutoff valve's sprites (batch 2026-12-01-equipment-visual-refinements; owner, on the redrawn valve:
"Improve the texture as well it looks too cheap right now").

Run with Python 3 (standard library only): actuator_textures.py <output folder>. Each sprite comes as the baked albedo
(<name>.png: relief lit from the upper left, crevices darkened, mean colour kept) and the LabPBR 1.3 set of the flat
albedo (<name>_flat.png, _flat_n.png, _flat_s.png), as equipment_textures.py writes them. Image x is u and image y is v
downwards; on a box's side face and up a band, image up is world up. One height field in millimetres per sprite.

The package follows the vendor catalogues of automated ball valves:

- actuator_body (128 x 64, stretched once round the rack-and-pinion's eight faces and once along it, 16 texels a face):
  signal-red polyester powder coat with its orange peel; a sensor groove along each of the four main faces (top, sides,
  bottom), the chamfer faces plain; an aluminium nameplate with four rivets on one side face.
- actuator_can (128 x 64, round a scotch yoke's spring can or air cylinder and once along it): the same coat, an
  aluminium nameplate.
- actuator_coat (64 x 64, tiled by the metre): the coat alone (the yoke housing).
- actuator_casting (64 x 64, tiled by the metre): graphite cast aluminium (end caps' edges, end plates).
- actuator_cap (64 x 64, stretched over an end cap's outer face): the cast cap with its lip, four socket-head cap screws
  and the central travel-stop screw with its lock nut.
- switch_box_lid (64 x 64, the switch box's top): the lid inside its seam, four captive screws, the indicator boss.
- switch_box_side (64 x 32, a side face): silver-grey die cast, the lid's seam near the top.
- switch_box_front (64 x 32, the two faces across the run): the side with an engraved nameplate and an M20 blanking plug.
- position_dome (64 x 32, round the indicator's beacon and its cone, once up each): the beacon seen through its clear
  dome, two yellow (open) and two red (closed) quarters, a gloss streak; it stands on a graphite base ring.
- position_dome_top (32 x 32, the dome's crown): the black pointer disc with its yellow arrow along the run.
- solenoid_body (64 x 64, tiled by the metre): anodised aluminium, fine horizontal brushing.
- solenoid_coil (64 x 64, tiled by the metre): black moulded epoxy with horizontal ribs."""
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import (
    PAINT, STEEL, clamp, jhash, lab_finish, lit, matched, mean, normal_map, png, relief, specular_map, to_bytes,
)

COAT = (164, 38, 33)          # signal red polyester powder coat
COAT_FINISH = lab_finish(.42, 13)
CAST = (66, 70, 74)           # graphite cast aluminium
CAST_FINISH = lab_finish(.55, 13)
SILVER = (172, 177, 180)      # silver-grey die cast
ALUMINIUM = (196, 199, 200)   # nameplates
ALUMINIUM_FINISH = lab_finish(.45, 232)
SCREW = (150, 154, 157)
YELLOW, RED, BLACK = (226, 180, 30), (190, 36, 30), (30, 32, 34)
ANODISED = (182, 187, 191)
EPOXY = (34, 36, 38)
EPOXY_FINISH = lab_finish(.65, 13)


class Face:
    """Colour, height (mm) and finish layers of one sprite; `grain` the coat's orange peel (albedo, +- shade)."""

    def __init__(self, w, h, base, finish, seed, grain=5.0, streak=0.0):
        self.w, self.h, self.seed, self.grain, self.streak = w, h, seed, grain, streak
        self.base = [[base] * w for _ in range(h)]
        self.height = [[0.0] * w for _ in range(h)]
        self.finish = [[finish] * w for _ in range(h)]

    def shape(self, inside, level, colour=None, finish=None, bevel=1.0, add=False):
        """Lay `inside(x, y)` (its inset in texels, < 0 outside) at `level` mm with a chamfer `bevel` texels wide."""
        for y in range(self.h):
            for x in range(self.w):
                inset = inside(x + .5, y + .5)
                if inset < 0: continue
                if colour is not None: self.base[y][x] = colour
                if finish is not None: self.finish[y][x] = finish
                under = self.height[y][x]
                target = under + level if add else level
                self.height[y][x] = under + min(1.0, inset / bevel) * (target - under) if bevel > 0 else target

    def rect(self, x0, y0, x1, y1, level, colour=None, finish=None, radius=0.0, bevel=1.0, add=False):
        cx, cy, fx, fy = (x0 + x1) / 2, (y0 + y1) / 2, (x1 - x0) / 2 - radius, (y1 - y0) / 2 - radius

        def inside(x, y):
            dx, dy = abs(x - cx) - fx, abs(y - cy) - fy
            return radius - math.hypot(max(0, dx), max(0, dy)) - min(0, max(dx, dy))
        self.shape(inside, level, colour, finish, bevel, add)

    def disc(self, cx, cy, r, level, colour=None, finish=None, bevel=1.0, add=False):
        self.shape(lambda x, y: r - math.hypot(x - cx, y - cy), level, colour, finish, bevel, add)

    def hexagon(self, cx, cy, r, level, colour=None, finish=None, bevel=.8):
        def inside(x, y):
            dx, dy = x - cx, y - cy
            return min(r * math.sqrt(3) / 2 - abs(dx * math.cos(a) + dy * math.sin(a)) for a in (0, math.pi / 3, 2 * math.pi / 3))
        self.shape(inside, level, colour, finish, bevel)

    def albedo(self):
        out = []
        for y in range(self.h):
            row = []
            for x in range(self.w):
                peel = (jhash(x, y, self.seed) - .5) * self.grain + .6 * self.grain * math.sin(2 * math.pi * (3 * x + 2 * y) / self.w + self.seed)
                streak = self.streak * (jhash(0, y, self.seed + 7) - .5)
                row.append(tuple(c + peel + streak for c in self.base[y][x]))
            out.append(row)
        return out


def screw_head(f, x, y, r, deck):
    """A socket-head cap screw seen end on: its round head and the dark hexagon socket."""
    f.disc(x, y, r + .8, deck - .3, None, None, .6)
    f.disc(x, y, r, deck + 1.6, SCREW, STEEL, .9)
    f.hexagon(x, y, .55 * r, deck + .4, (52, 54, 56), STEEL, .4)


def slotted_screw(f, x, y, r, deck, vertical=False):
    f.disc(x, y, r, deck + 1.2, SCREW, STEEL, .8)
    if vertical: f.rect(x - .5, y - r + .8, x + .5, y + r - .8, deck + .3, (70, 72, 74), STEEL, 0, .3)
    else: f.rect(x - r + .8, y - .5, x + r - .8, y + .5, deck + .3, (70, 72, 74), STEEL, 0, .3)


def nameplate(f, x0, y0, x1, y1, deck, lines=3):
    f.rect(x0, y0, x1, y1, deck + .6, ALUMINIUM, ALUMINIUM_FINISH, 0.6, .5)
    for cx, cy in ((x0 + 1.5, y0 + 1.5), (x1 - 1.5, y0 + 1.5), (x0 + 1.5, y1 - 1.5), (x1 - 1.5, y1 - 1.5)):
        if x1 - x0 > 8 and y1 - y0 > 5: f.disc(cx, cy, .9, deck + 1.0, (150, 152, 152), STEEL, .5)
    usable = y1 - y0 - 4
    for k in range(lines):
        yy = y0 + 2.5 + (k + .5) * usable / lines
        f.rect(x0 + 3.5, yy - .45, x1 - 3.5 - (k % 2) * (x1 - x0) * .25, yy + .45, deck + .4, (92, 96, 98), ALUMINIUM_FINISH, 0, .2)


def actuator_body():
    f = Face(128, 64, COAT, COAT_FINISH, 211, grain=4.5)
    for k in range(8):
        x0 = 16 * k
        f.rect(x0, 0, x0 + .7, 64, .25, None, None, 0, .5)        # the arris catches the light
        if k % 2 == 1:                                            # a main face (top, sides, bottom): its sensor groove
            f.rect(x0 + 7, 0, x0 + 9, 64, -1.2, (104, 26, 23), COAT_FINISH, 0, .5)
    # The nameplate on face 5, the side away from the solenoid (face k's middle is 45 (k + 1) degrees from the stem
    # towards the solenoid's side), over its groove.
    nameplate(f, 16 * 5 + 2, 20, 16 * 5 + 14, 44, 0, lines=4)
    f.rect(16 * 5 + 7, 20, 16 * 5 + 9, 44, .6, ALUMINIUM, ALUMINIUM_FINISH, 0, .3)
    return f, (4.3, 8.0)


def actuator_can():
    f = Face(128, 64, COAT, COAT_FINISH, 223, grain=4.5)
    nameplate(f, 14, 25, 30, 39, 0, lines=2)                     # about 0.2 m wide on a 0.45 m line's spring can
    return f, (13.0, 9.0)


def actuator_coat():
    return Face(64, 64, COAT, COAT_FINISH, 227, grain=4.5), (15.6, 15.6)


def actuator_casting():
    return Face(64, 64, CAST, CAST_FINISH, 229, grain=6.0), (15.6, 15.6)


def actuator_cap():
    f = Face(64, 64, CAST, CAST_FINISH, 233, grain=6.0)
    f.rect(0, 0, 64, 64, 2.0, (78, 82, 86), CAST_FINISH, 6, 3)    # the cast face standing out of its lip
    f.rect(5, 5, 59, 59, 2.6, None, None, 5, 2)
    for x, y in ((11, 11), (53, 11), (11, 53), (53, 53)):
        screw_head(f, x, y, 4.2, 2.6)
    f.disc(32, 32, 10, 3.6, (84, 88, 92), CAST_FINISH, 2.5)      # the travel-stop boss
    f.hexagon(32, 32, 6.2, 5.6, SCREW, STEEL)                   # its lock nut
    slotted_screw(f, 32, 32, 3.2, 5.8)
    return f, (3.0, 3.0)


def switch_box_lid():
    f = Face(64, 64, SILVER, CAST_FINISH, 239, grain=4.0)
    f.rect(0, 0, 64, 64, -0.8, (96, 100, 102), CAST_FINISH, 0, .5)  # the seam round the lid
    f.rect(1.5, 1.5, 62.5, 62.5, 1.6, SILVER, CAST_FINISH, 4, 2)
    f.rect(5, 5, 59, 59, 2.4, (182, 186, 189), CAST_FINISH, 4, 3)
    for x, y in ((9, 9), (55, 9), (9, 55), (55, 55)):
        slotted_screw(f, x, y, 3.0, 2.4, vertical=(x + y) % 2 == 1)
    f.disc(32, 32, 19, 3.2, (176, 180, 183), CAST_FINISH, 2.5)   # the boss the indicator stands on
    return f, (1.5, 1.4)


def switch_box_side(front):
    f = Face(64, 32, SILVER, CAST_FINISH, 241 + front, grain=4.0)
    f.rect(0, 4.5, 64, 5.6, -0.8, (92, 96, 98), CAST_FINISH, 0, .4)  # the lid seam
    f.rect(0, 0, 64, 4.5, .5, (182, 186, 189), CAST_FINISH, 0, .5)   # the lid's skirt
    f.rect(0, 28.5, 64, 32, .3, None, None, 0, .5)                   # the base flange
    if front:
        nameplate(f, 6, 9, 38, 25, 0, lines=3)
        f.disc(51, 18, 6.0, 1.2, (156, 160, 163), CAST_FINISH, 1)    # an M20 entry's boss
        f.hexagon(51, 18, 4.6, 2.6, SCREW, STEEL)                    # its blanking plug
        f.disc(51, 18, 2.2, 2.0, (120, 124, 126), STEEL, .6)
    return f, (1.3, 1.2)


def position_dome():
    f = Face(64, 32, YELLOW, lab_finish(.15, 13), 251, grain=2.0)
    for x in range(64):
        for y in range(32): f.base[y][x] = RED if (x // 16) % 2 else YELLOW
    for x in range(64):                                           # the gloss of the clear dome
        for y in range(3, 7):
            r, g, b = f.base[y][x]
            f.base[y][x] = (r + 34, g + 34, b + 34)
    return f, (2.5, 2.0)


def position_dome_top():
    f = Face(32, 32, BLACK, lab_finish(.15, 13), 257, grain=2.0)
    f.disc(16, 16, 15.5, .6, (52, 54, 56), None, 1)
    # The pointer along u (the run): open when it lies along the line.
    f.rect(5, 13.5, 21, 18.5, 1.2, YELLOW, None, 0, .5)
    for y in range(32):
        for x in range(32):
            if 20 <= x <= 28 and abs(y + .5 - 16) <= (28.5 - x) * .9:
                f.base[y][x] = YELLOW
                f.height[y][x] = 1.2
    return f, (1.2, 1.2)


def solenoid_body():
    return Face(64, 64, ANODISED, ALUMINIUM_FINISH, 263, grain=2.0, streak=10.0), (15.6, 15.6)


def solenoid_coil():
    f = Face(64, 64, EPOXY, EPOXY_FINISH, 269, grain=3.0)
    for k in range(8):
        f.rect(0, 8 * k + 1, 64, 8 * k + 4, .7, (42, 44, 46), None, 0, 1)
    return f, (15.6, 15.6)


SPRITES = {
    "actuator_body": (actuator_body, True), "actuator_can": (actuator_can, True),
    "actuator_coat": (actuator_coat, True), "actuator_casting": (actuator_casting, True),
    "actuator_cap": (actuator_cap, False), "switch_box_lid": (switch_box_lid, False),
    "switch_box_side": (lambda: switch_box_side(0), False), "switch_box_front": (lambda: switch_box_side(1), False),
    "position_dome": (position_dome, True), "position_dome_top": (position_dome_top, False),
    "solenoid_body": (solenoid_body, True), "solenoid_coil": (solenoid_coil, True),
}


def main():
    if len(sys.argv) != 2: sys.exit("usage: actuator_textures.py <output folder>")
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    for name, (build, wrap) in SPRITES.items():
        face, texel = build()
        flat = face.albedo()
        shading = relief(face.height, *texel, wrap)
        baked = matched(lit(flat, shading), mean(flat))
        png(out / (name + ".png"), to_bytes(baked), False)
        png(out / (name + "_flat.png"), to_bytes(flat), False)
        png(out / (name + "_flat_n.png"), normal_map(face.height, shading), True)
        png(out / (name + "_flat_s.png"), specular_map(face.finish), True)
    print("wrote %d sprites (+ _flat, _flat_n, _flat_s) to %s" % (len(SPRITES), out))


if __name__ == "__main__":
    main()
