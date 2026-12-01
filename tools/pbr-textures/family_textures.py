"""Relief sprites for the component families that shared the catch-all equipment sprites (batch
2026-12-01-equipment-visual-refinements; owner: "Various components on equipment needs to look at least slightly different
from each other", choice "dedicated textures"). TEXTURE_FAMILIES_REVIEW.md in the batch folder lists the sites.

Run with Python 3 (standard library only): family_textures.py <output folder>. Each sprite comes as the baked albedo
(<name>.png: relief lit from the upper left, crevices darkened, mean colour kept) and the LabPBR 1.3 set of the flat
albedo (<name>_flat.png, _flat_n.png, _flat_s.png), as equipment_textures.py writes them. The painted sprites are neutral
greys whose mean is the paint's sprite value (Paint.SPRITE_VALUE, 236; the guard mesh darker, its holes show), so the
player's paint tints them as it tints the sprites they replace. The <name>_bare sprites are the line devices' unpainted
copies (fluid_device.json): the same relief in the colour of the sprite they replace (equipment_machine).

Every sprite but duct is 64 x 64 for one metre, tiled (Material period 1), image x is u, image y is v downwards; on a box's side
faces and up a band, image up is world up. One height field in millimetres per sprite. No weld seams or plate courses
(models-and-sfx: "these should not be visually presented"); joints are bolted flanges, folded seams and cast parting lines.

- duct (128 x 128 for two metres, Material period 2): sheet-metal ducts, hoods, hoppers and chutes. A bolted angle-flange
  joint along the top (bolts at 125 mm), folded standing seams 1 m apart, each panel between cross-broken (a 5 mm
  pyramid, its four creases visible).
- conveyor: conveyor and feeder casings, bins, trolleys and drive stools. Sectional plates (0.5 m) joined by external
  flanges with bolt rows; a hinged inspection cover with two hinges and a pull handle in the lower right plate; tread
  plate (raised diamond lugs) on the upper left plate.
- fan_housing: fan and blower scrolls, inlet boxes and intake plenums. Flat-bar stiffeners in a 0.5 m grid, a bolted
  inspection door with two hinges and a wing handle in one bay, a flanged drain boss.
- fan_guard (structure paint): fan and shaft guard shrouds and grilles. Expanded metal, diamond strands with dark holes.
- burner: burner air registers, mufflers, windboxes, combustor cans and flare tip shields. A louvred register band
  (8 blades) between two bolted heat-shield rings.
- cabinet: electrical cabinets, control and instrument boxes. A door in its frame gap, two hinges, a handle with its
  lock, a louvre strip at the foot, a nameplate.
- transformer: the transformer tank and its radiators. Vertical cooling fins (125 mm), a bolted top band.
- gearbox_casing: gearbox and bearing housings, airlock and feeder drives. Sand-cast grain, a horizontal split flange
  with hex bolts (250 mm), tapered cast ribs under it, a bolted inspection cover above.
- turbine_casting: turbine casings, pedestals, bearing standards, governors and trip valves (Material.TURBINE_CASTING,
  until now the pump's casting sprite). A heavy horizontal split flange with close studs and nuts (125 mm), a jacking
  boss, smooth cast grain.
- compressor_frame: compressor crankcases, crosshead guides, distance pieces and cylinders. A bolted crankcase door
  (stud ring of 12 nuts), a cast parting line, a foot rib.
- valve_body: valve bodies cast in one piece. Sand-cast grain, a vertical parting line, a raised flow arrow and size
  boss every 0.5 m.
- intake_screen (bare only): a water intake's wedge-wire screen. Vertical bars with dark slots, two hoop bands."""
import math
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import NEUTRAL, jhash, lab_finish, lit, matched, mean, normal_map, png, relief, specular_map, to_bytes
from actuator_textures import Face

N = 64
TEXEL = 1000.0 / N                # mm a texel: one metre a sprite
PAINT = lab_finish(.40, 13)       # ReflectionClass.PAINT
CAST = lab_finish(.62, 13)        # ReflectionClass.CAST
STEEL = lab_finish(.47, 230)      # ReflectionClass.STEEL
GREY = (NEUTRAL,) * 3
BARE = (124.1, 130.1, 136.1)      # equipment_machine's mean: the line devices' unpainted parts
SCREEN = (160.0, 165.0, 170.0)    # stainless wedge wire


def grey(v):
    return (v, v, v)


def hex_bolt(f, x, y, r, deck, colour=None):
    """A hex bolt head or nut seen end on, with its washer."""
    f.disc(x, y, r * 1.25, deck + .8, colour, None, .6)
    f.hexagon(x, y, r, deck + 3.0, colour, None, .7)


def round_bolt(f, x, y, r, deck, colour=None):
    """A round (carriage or rivet) head."""
    f.disc(x, y, r, deck + 2.0, colour, None, r * .8)


def hinge(f, x, y0, y1, deck):
    f.rect(x - 1.6, y0, x + 1.6, y1, deck + 4.0, None, None, 1.5, 1.4)
    f.rect(x - 1.7, (y0 + y1) / 2 - .35, x + 1.7, (y0 + y1) / 2 + .35, deck + 2.6, None, None, 0, .3)


def cast_grain(f, seed, depth=.35):
    """Sand-cast pitting: a little height noise everywhere, two scales."""
    for y in range(f.h):
        for x in range(f.w):
            coarse = math.sin(2 * math.pi * (x + 2 * y) / 21 + seed) * math.sin(2 * math.pi * (3 * x - y) / 29 + seed)
            f.height[y][x] += depth * (jhash(x, y, seed) - .5) * 2 + .6 * depth * coarse


# ---- The sprites: (Face, wrap)

def duct():
    """128 x 128 for two metres (Material period 2, as the cladding the large ducts were drawn with, so no face splits
    more): two 1 m panels between folded standing seams under one bolted flange joint."""
    f = Face(2 * N, 2 * N, GREY, PAINT, 311, grain=3.0)
    # The cross break: each panel bulges 5 mm to its middle, so its two diagonals crease.
    for y in range(2 * N):
        for x in range(2 * N):
            dx, dy = abs((x + .5) % N - 34) / 30, abs(y + .5 - 67) / 60
            f.height[y][x] = 5.0 * max(0.0, 1 - max(dx, dy))
    f.rect(0, 0, 2 * N, 5, 5.0, None, None, 0, 1.2)              # the angle flange, 50 mm
    f.rect(0, 5, 2 * N, 6.2, -0.6, grey(196), None, 0, .4)       # its joint line
    for x in range(4, 2 * N, 8):                                 # bolts at 125 mm
        hex_bolt(f, x, 2.5, 1.6, 5.0, grey(214))
    for x0 in (0, N):                                            # the folded standing seams, 1 m apart
        f.rect(x0, 6, x0 + 3.2, 2 * N, 6.0, None, None, 0, 1.0)
        f.rect(x0 + 3.2, 6, x0 + 4.2, 2 * N, -1.0, grey(186), None, 0, .4)
    return f, True


def conveyor():
    f = Face(N, N, GREY, PAINT, 317, grain=3.5)
    for k in (0, 32):                                            # external flanges between the 0.5 m plates
        f.rect(0, k, N, k + 3.5, 4.0, None, None, 0, 1.0)
        f.rect(k, 0, k + 3.5, N, 4.0, None, None, 0, 1.0)
    for k in (0, 32):
        for t in range(4, N, 8):
            round_bolt(f, t, k + 1.75, 1.1, 4.0, grey(222))
            round_bolt(f, k + 1.75, t, 1.1, 4.0, grey(222))
    # Tread plate on the upper left plate: raised lugs in a herringbone.
    for j in range(5):
        for i in range(5):
            cx, cy = 7 + 5.4 * i, 7 + 5.4 * j
            a = math.pi / 4 if (i + j) % 2 else -math.pi / 4
            for s in range(-2, 3):
                x, y = cx + .7 * s * math.cos(a), cy + .7 * s * math.sin(a)
                f.disc(x, y, .8, 1.4, None, None, .6, add=True)
    # The hinged inspection cover on the lower right plate.
    f.rect(37, 37, 61, 61, -0.7, grey(190), None, 1.5, .4)
    f.rect(38, 38, 60, 60, 2.5, None, None, 1.5, 1.0)
    hinge(f, 39.5, 41, 46, 2.5)
    hinge(f, 39.5, 52, 57, 2.5)
    f.rect(55, 44, 57.5, 54, 5.5, grey(205), None, 1.0, .8)      # the pull handle
    return f, True


def fan_housing():
    f = Face(N, N, GREY, PAINT, 331, grain=3.0)
    for k in (0, 32):                                            # flat-bar stiffeners, 50 mm out
        f.rect(k, 0, k + 2.4, N, 6.0, None, None, 0, .6)
        f.rect(0, k, N, k + 2.4, 6.0, None, None, 0, .6)
    # The bolted inspection door in the lower right bay.
    f.rect(38, 38, 59, 59, 3.0, None, None, 2.5, 1.2)
    for t in (40.5, 45.5, 50.5, 56.5):
        for x, y in ((t, 40.5), (t, 56.5), (40.5, t), (56.5, t)):
            hex_bolt(f, x, y, 1.0, 3.0, grey(216))
    f.rect(46, 47, 52, 49.5, 6.0, grey(208), None, 1.0, .6)      # the wing handle
    # A flanged drain boss in the upper left bay.
    f.disc(16, 18, 5.0, 3.0, None, None, 1.2)
    f.disc(16, 18, 2.6, 1.0, grey(150), None, .8)
    return f, True


def fan_guard():
    f = Face(N, N, grey(200), PAINT, 337, grain=2.0)
    # Expanded metal: diamonds 16 x 8 texels (250 x 125 mm, the drawing scale of a 62 x 31 mm mesh), the strands
    # 1.5 texels wide, raised; the holes dark.
    for y in range(N):
        for x in range(N):
            u, v = (x + .5) % 16 / 16, (y + .5 + (8 if (x + .5) % 32 >= 16 else 0)) % 16 / 16
            d = abs(u - .5) * 2 + abs(v - .5) * 2           # 0 in a diamond's middle, 1 on its edge
            strand = d > .78
            f.height[y][x] = 3.0 if strand else -4.0
            f.base[y][x] = grey(232) if strand else grey(70)
    for x in range(N):                                           # the rolled rim band at the top
        for y in range(0, 4):
            f.height[y][x], f.base[y][x] = 4.0, grey(234)
    return f, True


def burner():
    f = Face(N, N, GREY, PAINT, 341, grain=3.0)
    for y0, y1 in ((0, 9), (55, 64)):                            # the bolted heat-shield rings
        f.rect(0, y0, N, y1, 5.0, None, None, 0, 1.0)
        for x in range(4, N, 8):
            hex_bolt(f, x, (y0 + y1) / 2, 1.3, 5.0, grey(214))
    # The register band: 8 blades, each sloping out and down to its lip, the dark slot under it.
    for y in range(11, 53):
        t = (y - 11) % 5
        level, shade = ((-4.0, 92), (0.5, 226), (2.0, 232), (3.5, 238), (5.0, 242))[t]
        for x in range(N):
            f.height[y][x], f.base[y][x] = level, grey(shade)
    return f, True


def cabinet():
    f = Face(N, N, GREY, PAINT, 347, grain=2.5)
    f.rect(3, 3, 61, 61, -1.2, grey(150), None, 1.0, .4)         # the door's gap in its frame
    f.rect(4, 4, 60, 60, 1.6, GREY, None, 1.5, 1.0)              # the door
    f.rect(8, 8, 56, 41, 2.4, None, None, 2.0, 2.0)              # its pressed panel
    hinge(f, 6.0, 10, 18, 1.6)
    hinge(f, 6.0, 46, 54, 1.6)
    f.rect(52, 24, 55, 38, 5.5, grey(196), None, 1.2, .8)        # the handle
    f.disc(53.5, 21, 1.6, 3.5, grey(170), None, .6)              # its lock
    for k in range(5):                                           # the louvre strip at the foot
        y = 45 + 2.6 * k
        f.rect(14, y, 46, y + 1.3, -2.5, grey(110), None, 0, .4)
        f.rect(14, y + 1.3, 46, y + 2.2, 1.8, None, None, 0, .4)
    f.rect(20, 12, 44, 19, 2.9, grey(244), None, .6, .4)         # the nameplate
    return f, True


def transformer():
    f = Face(N, N, GREY, PAINT, 353, grain=2.5)
    for y in range(N):
        for x in range(N):                                       # fins 125 mm apart, 12 mm deep
            t = (x + .5) % 8 / 8
            f.height[y][x] = 6.0 - 12.0 * abs(t - .5) * 2
            f.base[y][x] = grey(236 - 18 * (1 - abs(t - .5) * 2))
    f.rect(0, 0, N, 6, 8.0, GREY, None, 0, 1.0)                  # the top band
    for x in range(4, N, 8):
        hex_bolt(f, x, 3, 1.3, 8.0, grey(214))
    return f, True


def gearbox_casing():
    f = Face(N, N, GREY, CAST, 359, grain=4.0)
    cast_grain(f, 359)
    f.rect(0, 26, N, 33, 6.0, None, None, 0, 1.2, add=True)     # the split flange, 110 mm
    for x in range(8, N, 16):                                    # hex bolts at 250 mm
        hex_bolt(f, x, 29.5, 2.0, 6.0, grey(212))
    for x in range(0, N, 16):                                    # tapered cast ribs under the flange
        for y in range(33, N):
            half = 1.8 - 1.2 * (y - 33) / (N - 33)
            for xx in range(N):
                if abs(xx + .5 - x) < half or abs(xx + .5 - x - N) < half:
                    f.height[y][xx] = max(f.height[y][xx], 6.0 * (1 - (y - 33) / (N - 33)) + 1.0)
    f.rect(16, 4, 48, 20, 3.0, None, None, 2.0, 1.2, add=True)   # a bolted inspection cover above
    for x, y in ((19, 7), (45, 7), (19, 17), (45, 17)):
        hex_bolt(f, x, y, 1.2, 3.6, grey(214))
    return f, True


def turbine_casting():
    f = Face(N, N, GREY, CAST, 367, grain=2.5)
    cast_grain(f, 367, .2)
    f.rect(0, 22, N, 36, 9.0, None, None, 0, 1.5, add=True)     # the heavy split flange, 220 mm
    f.rect(0, 28.6, N, 29.4, -1.0, grey(190), None, 0, .3, add=True)  # its parting line
    for x in range(4, N, 8):                                     # studs and nuts at 125 mm, above and below
        hex_bolt(f, x, 25, 1.6, 9.0, grey(206))
        hex_bolt(f, x, 33, 1.6, 9.0, grey(206))
    f.disc(32, 50, 4.5, 4.0, None, None, 1.5, add=True)          # a jacking boss
    f.disc(32, 50, 1.6, 2.5, grey(180), None, .6, add=True)
    return f, True


def compressor_frame():
    f = Face(N, N, GREY, CAST, 373, grain=4.0)
    cast_grain(f, 373)
    f.rect(0, 0, 1.2, N, 2.0, None, None, 0, .5, add=True)      # the cast parting line
    f.rect(0, 56, N, 64, 5.0, None, None, 0, 1.2, add=True)     # the foot rib
    f.rect(12, 10, 52, 46, 4.0, None, None, 5.0, 1.5, add=True)  # the crankcase door
    f.rect(17, 15, 47, 41, 1.5, None, None, 3.0, 2.0, add=True)
    for k in range(12):                                          # its stud ring
        a = 2 * math.pi * k / 12
        hex_bolt(f, 32 + 17 * math.cos(a), 28 + 15 * math.sin(a), 1.3, 4.0, grey(212))
    return f, True


def valve_body():
    f = Face(N, N, GREY, CAST, 379, grain=4.0)
    cast_grain(f, 379, .5)
    f.rect(31.4, 0, 32.6, N, 1.6, None, None, 0, .5, add=True)  # the vertical parting line
    for cx in (16, 48):
        for cy in (16, 48):
            f.rect(cx - 7, cy - 1.2, cx + 3, cy + 1.2, 1.4, None, None, 0, .5, add=True)   # a raised flow arrow
            for y in range(N):
                for x in range(N):
                    if cx + 2 <= x + .5 <= cx + 8 and abs(y + .5 - cy) <= (cx + 8 - x - .5) * .7:
                        f.height[y][x] += 1.4
            f.rect(cx - 6, cy + 5, cx + 6, cy + 9, 1.0, None, None, 1.0, .6, add=True)    # the size boss
    return f, True


def intake_screen():
    f = Face(N, N, SCREEN, STEEL, 383, grain=3.0)
    for y in range(N):
        for x in range(N):                                       # wedge-wire bars 47 mm, slots 16 mm
            t = (x + .5) % 4
            slot = t < 1.0
            f.height[y][x] = -3.0 if slot else 1.0 + .8 * (1 - abs(t - 2.5) / 1.5)
            f.base[y][x] = (62, 66, 70) if slot else SCREEN
    for y0 in (0, 32):                                           # the hoop bands, 80 mm
        f.rect(0, y0, N, y0 + 5, 4.0, (172, 177, 182), None, 0, 1.0)
    return f, True


# name: (build, painted target mean or None, bare copy)
SPRITES = {
    "duct": (duct, NEUTRAL, True),
    "conveyor": (conveyor, NEUTRAL, False),
    "fan_housing": (fan_housing, NEUTRAL, False),
    "fan_guard": (fan_guard, 200.0, False),
    "burner": (burner, NEUTRAL, False),
    "cabinet": (cabinet, NEUTRAL, False),
    "transformer": (transformer, NEUTRAL, False),
    "gearbox_casing": (gearbox_casing, NEUTRAL, False),
    "turbine_casting": (turbine_casting, NEUTRAL, False),
    "compressor_frame": (compressor_frame, NEUTRAL, False),
    "valve_body": (valve_body, NEUTRAL, True),
    "intake_screen": (intake_screen, None, False),
}


def shifted(pixels, target):
    return matched(pixels, target)


def main():
    if len(sys.argv) != 2: sys.exit("usage: family_textures.py <output folder>")
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    for name, (build, target, bare) in SPRITES.items():
        face, wrap = build()
        flat = face.albedo()
        shading = relief(face.height, TEXEL, TEXEL, wrap)
        goal = grey(target) if target is not None else mean(flat)
        flat = matched(flat, goal)
        baked = matched(lit(flat, shading), goal)
        png(out / (name + ".png"), to_bytes(baked), False)
        png(out / (name + "_flat.png"), to_bytes(flat), False)
        png(out / (name + "_flat_n.png"), normal_map(face.height, shading), True)
        png(out / (name + "_flat_s.png"), specular_map(face.finish), True)
        if bare:
            # The unpainted copy: the neutral sprite's shading carried onto the replaced sprite's colour.
            tinted = [[tuple(c * b / NEUTRAL for c, b in zip(p, BARE)) for p in row] for row in lit(flat, shading)]
            png(out / (name + "_bare.png"), to_bytes(matched(tinted, BARE)), False)
    print("wrote %d sprites (+ _flat, _flat_n, _flat_s, and the bare copies) to %s" % (len(SPRITES), out))


if __name__ == "__main__":
    main()
