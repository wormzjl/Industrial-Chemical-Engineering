"""Relief sprites for the component families that shared the catch-all equipment sprites (batch
2026-12-01-equipment-visual-refinements; owner: "Various components on equipment needs to look at least slightly different
from each other", choice "dedicated textures"). TEXTURE_FAMILIES_REVIEW.md in the batch folder lists the sites.

Run with Python 3 (standard library only): family_textures.py <output folder>. Each sprite comes as the baked albedo
(<name>.png: relief lit from the upper left, crevices darkened, mean colour kept) and the LabPBR 1.3 set of the flat
albedo (<name>_flat.png, _flat_n.png, _flat_s.png), as equipment_textures.py writes them. The painted sprites are neutral
greys whose mean is the paint's sprite value (Paint.SPRITE_VALUE, 236; the guard mesh darker, its holes show), so the
player's paint tints them as it tints the sprites they replace. The <name>_bare sprites are the line devices' unpainted
copies (fluid_device.json): the same relief in the colour of the sprite they replace (equipment_machine).

Tiled sprites default to 64 x 64 for one metre (Material period 1), image x is u, image y is v downwards; on a box's side
faces and up a band, image up is world up. One height field in millimetres per sprite. No weld seams or plate courses
(models-and-sfx: "these should not be visually presented"); joints are bolted flanges, folded seams and cast parting lines.

- duct (128 x 128 for two metres, Material period 2): sheet-metal ducts, hoods, hoppers and chutes. A bolted angle-flange
  joint along the top (bolts at 125 mm), folded standing seams 1 m apart, each panel between cross-broken (a 5 mm
  pyramid, its four creases visible).
- conveyor: conveyor and feeder casings, bins, trolleys and drive stools. Sectional plate, one external flange joint
  with its bolt column a metre.
- fan_housing: fan and blower scrolls, inlet boxes and intake plenums. Flat-bar stiffeners in a 0.5 m grid.
- fan_guard (structure paint): fan and shaft guard shrouds and grilles. Expanded metal, diamond strands with dark holes.
- burner: burner air registers, mufflers, windboxes, combustor cans and flare tip shields. Register blades all over, the
  gaps between them in shadow.
- cabinet: electrical cabinets, control and instrument boxes. Sheet grain only.
- transformer: the transformer tank and its radiators. Vertical cooling fins (125 mm).
- gearbox_casing: gearbox and bearing housings, airlock and feeder drives. Enamelled casting, soft tone only.
- turbine_casting: turbine casings, pedestals, bearing standards, governors and trip valves (Material.TURBINE_CASTING,
  until now the pump's casting sprite). Enamelled casting, soft tone only: the split flanges are drawn.
- compressor_frame: compressor crankcases, crosshead guides, distance pieces and cylinders. Enamelled casting, soft tone only.
- valve_body: valve bodies cast in one piece. Enamelled casting, soft tone only.
- generator_panel: the stiffened skirt panels of large generators. Flat-bar ribs 250 mm apart, no openings or labels.

Tiled sprites carry only the finish their part has all over: a feature drawn into a sprite tiled by the metre comes back
on every metre of every face (ROTATING_TEXTURES_REVIEW.md, R1). Features the real part has once are their own sprites,
stretched once over the face the design places them on (wrap off; their relief lit at a typical part's texel size):
- gearbox_fins (tiled): a gearbox's lower casing. Vertical cast fins 125 mm apart.
- gearbox_flange (64 x 16, tiled along, stretched over the flange's depth): the split flange's outer edges. The joint
  line, a cast bolt boss every 250 mm.
- gearbox_cover: the inspection cover on a gearbox's top. A raised plate, ten hex bolts, a lifting handle, a plate.
- compressor_door: a crankcase or crosshead door. A rounded door, a ring of 12 studs, a handle.
- cabinet_door: a cabinet's front. A door in its frame gap, two hinges, a handle with its lock, a louvre strip at the
  foot, a nameplate.
- valve_arrow (128 x 64, once round a body and once along it, Mesh.band): one raised flow arrow pointing down the
  image, a size boss opposite.
- generator_box: each face of a generator's top box (terminal box or cooler enclosure), stretched once: the panel's folded
  rim, two pressed stiffener channels, a bolt row along the rim.
- generator_grille: an alternator's round air-inlet grille on its non-drive end, stretched once: a rim, louvre blades,
  the hub's plain disc.
- motor_cooler_top (64 x 128): the large motor cooler's one-piece lid, stretched across the width and along the shaft
  with a folded perimeter and two pressed ribs.
- motor_cooler_case (64 x 32): the large motor cooler's side and end sheet backing the louvres and cowl, with folded
  edges and small corner fasteners. The sheet stretches once over each face.
- motor_terminal_cover (32 x 32): the small motor terminal box's gasketed cover and four captive screws, fitted once.
- relief_disc: the relief diaphragm on a steam turbine's LP exhaust hood, stretched once across its round face (batch
  2026-12-22-model-texture-review). A clamping ring with 16 bolts, the thin disc inside it scored crosswise.
- intake_screen (bare only): a water intake's wedge-wire screen. Vertical bars with dark slots, two hoop bands.
- burner_casing (tiled, unpainted): a monoblock burner's cast fan housing in its maker's red enamel (batch
  2026-12-12-boiler-finish; owner's pick 2026-12-12, "Burner red"). Enamelled casting, soft tone only: its edges are drawn rounded.

The electrical substation's (batch 2026-12-01-control-system, SUBSTATION_LOOK_REVIEW.md):
- porcelain (tiled, unpainted): a bushing's or a post insulator's brown glazed porcelain. Small sheds round it, 125 mm
  apart.
- battery_door: a battery cabinet's front, stretched once. Two leaves, three hinges each, two full-height lock bars with
  their handles, a label plate on each leaf, a vent strip at the foot.
- switchgear_panel: a switchgear cubicle's front, stretched once. The relay compartment's door with its window, three
  lamps and a selector; the breaker compartment's door with its viewing window, the mimic bar and the racking port."""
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
PORCELAIN = (112.0, 64.0, 42.0)   # brown glazed porcelain
BURNER_RED = (184.0, 50.0, 42.0)  # a monoblock burner's red enamel
GLAZE = lab_finish(.2, 13)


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


def tile_noise(x, y, w, h, cells, seed):
    """Signed smooth noise on a lattice of `cells` squares across the sprite's width that wraps at both edges."""
    rows = max(1, round(cells * h / w))
    u, v = x * cells / w, y * rows / h
    left, top = math.floor(u), math.floor(v)
    u, v = u - left, v - top
    u, v = u * u * (3 - 2 * u), v * v * (3 - 2 * v)
    at = lambda i, k: jhash(i % cells, k % rows, seed) - .5
    return 2 * ((1 - v) * ((1 - u) * at(left, top) + u * at(left + 1, top)) + v * ((1 - u) * at(left, top + 1) + u * at(left + 1, top + 1)))


def cast_grain(f, seed, shade=4.0):
    """A machined and enamelled casting: the paint fills the sand grain, so what is left is broad and soft, a few shades
    over some 250 and 100 mm, and no speckle. Noise from texel to texel reads as concrete at arm's length (owner,
    2026-12-25: "compressor texture looks like concrete")."""
    for y in range(f.h):
        for x in range(f.w):
            tone = shade * (tile_noise(x + .5, y + .5, f.w, f.h, 4 * f.w // N, seed) + .45 * tile_noise(x + .5, y + .5, f.w, f.h, 10 * f.w // N, seed + 1))
            f.base[y][x] = tuple(c + tone for c in f.base[y][x])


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
    """Sectional casing plate: one external flange joint (with its bolt column) a metre along the run, plate grain."""
    f = Face(N, N, GREY, PAINT, 317, grain=3.5)
    f.rect(0, 0, 3.5, N, 4.0, None, None, 0, 1.0)                # the external flange between two 1 m sections
    for t in range(4, N, 8):
        round_bolt(f, 1.75, t, 1.1, 4.0, grey(222))
    return f, True


def fan_housing():
    """Plate with flat-bar stiffeners in a 0.5 m grid, as the scroll is stiffened all over."""
    f = Face(N, N, GREY, PAINT, 331, grain=3.0)
    for k in (0, 32):                                            # flat-bar stiffeners, 50 mm out
        f.rect(k, 0, k + 2.4, N, 6.0, None, None, 0, .6)
        f.rect(0, k, N, k + 2.4, 6.0, None, None, 0, .6)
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
    return f, True


def burner():
    """Register blades all round (a register is louvred over its whole band), the gaps between them in shadow, not black."""
    f = Face(N, N, GREY, PAINT, 341, grain=3.0)
    for y in range(N):
        t = y % 8
        level, shade = ((-2.5, 150), (0.0, 214), (1.0, 226), (2.0, 232), (3.0, 236), (4.0, 240), (4.8, 244), (-.5, 196))[t]
        for x in range(N):
            f.height[y][x], f.base[y][x] = level, grey(shade)
    return f, True


def cabinet():
    """Folded sheet of an electrical cabinet: grain only (its door is placed once, cabinet_door)."""
    f = Face(N, N, GREY, PAINT, 347, grain=2.5)
    return f, True


def cabinet_door():
    """Stretched once over a cabinet's front: a door in its frame gap, two hinges, a handle with its lock, a louvre strip
    at the foot, a nameplate."""
    f = Face(N, N, GREY, PAINT, 349, grain=2.5)
    f.rect(3, 3, 61, 61, -1.2, grey(150), None, 1.0, .4)         # the door's gap in its frame
    f.rect(4, 4, 60, 60, 1.6, GREY, None, 1.5, 1.0)              # the door
    f.rect(8, 8, 56, 41, 2.4, None, None, 2.0, 2.0)              # its pressed panel
    hinge(f, 6.0, 10, 18, 1.6)
    hinge(f, 6.0, 46, 54, 1.6)
    f.rect(52, 24, 55, 38, 5.5, grey(196), None, 1.2, .8)        # the handle
    f.disc(53.5, 21, 1.6, 3.5, grey(170), None, .6)              # its lock
    for k in range(5):                                           # the louvre strip at the foot
        y = 45 + 2.6 * k
        f.rect(14, y, 46, y + 1.3, -2.5, grey(150), None, 0, .4)
        f.rect(14, y + 1.3, 46, y + 2.2, 1.8, None, None, 0, .4)
    f.rect(20, 12, 44, 19, 2.9, grey(244), None, .6, .4)         # the nameplate
    return f, False


def transformer():
    """Vertical cooling fins all over (125 mm apart, 12 mm deep): the tank and radiators are finned over their height."""
    f = Face(N, N, GREY, PAINT, 353, grain=2.5)
    for y in range(N):
        for x in range(N):
            t = (x + .5) % 8 / 8
            f.height[y][x] = 6.0 - 12.0 * abs(t - .5) * 2
            f.base[y][x] = grey(236 - 18 * (1 - abs(t - .5) * 2))
    return f, True


def gearbox_casing():
    """Enamelled casting, soft tone only: the split flange, fins and cover are placed once on the gearbox (gearbox_flange, gearbox_fins,
    gearbox_cover); bearing housings and drives show the bare casting."""
    f = Face(N, N, GREY, CAST, 359, grain=.8)
    cast_grain(f, 359)
    return f, True


def gearbox_fins():
    """The lower casing's cast cooling fins, vertical, 125 mm apart, 8 mm proud with rounded crowns, the cast wall between."""
    f = Face(N, N, GREY, CAST, 361, grain=.8)
    cast_grain(f, 361)
    for y in range(N):
        for x in range(N):
            t = abs((x + .5) % 8 - 4) / 4                        # 0 on a fin's crown, 1 midway between fins
            fin = max(0.0, 1 - t / .45)
            f.height[y][x] += 8.0 * math.sqrt(fin)
            f.base[y][x] = grey(236 + 8 * fin - 6 * (1 - fin))
    return f, True


def gearbox_flange():
    """A split flange's outer edge (64 x 16 for 1 m along and one flange deep, its own texel sizes): the lower and upper
    flange edges with the joint line between them, a cast bolt boss at each bolt (250 mm)."""
    f = Face(N, 16, GREY, CAST, 363, grain=.8)
    cast_grain(f, 363)
    for x in range(N):                                           # the joint line across the middle
        for y in (7, 8):
            f.height[y][x] -= 2.5 if y == 7 else 1.5
            f.base[y][x] = grey(140 if y == 7 else 186)
    for k in range(4):                                           # bolt bosses, 60 mm wide (4 texels), proud 6 mm
        cx = 8 + 16 * k
        for y in range(16):
            for x in range(N):
                d = abs(x + .5 - cx) / 2.0
                if d < 1 and y not in (7, 8):
                    f.height[y][x] += 6.0 * math.sqrt(1 - d * d)
                    f.base[y][x] = grey(246)
    return f, True


def gearbox_cover():
    """Stretched once over the inspection cover on the gearbox's top: a bolted plate with a raised rim, ten hex bolts, a
    lifting handle and the maker's plate."""
    f = Face(N, N, GREY, CAST, 367, grain=.8)
    cast_grain(f, 367)
    f.rect(3, 3, 61, 61, 3.0, None, None, 4.0, 1.5, add=True)    # the cover plate
    f.rect(9, 9, 55, 55, -1.0, None, None, 3.0, 1.5, add=True)   # its recessed field
    for x, y in ((7, 7), (32, 6), (57, 7), (6, 24), (58, 24), (6, 40), (58, 40), (7, 57), (32, 58), (57, 57)):
        hex_bolt(f, x, y, 1.6, 3.0, grey(212))
    f.rect(22, 30, 42, 34, 6.0, grey(214), None, 1.8, 1.0)       # the lifting handle
    f.rect(23, 18, 41, 24, 2.6, grey(244), None, .6, .4)         # the maker's plate
    return f, False


def turbine_casting():
    """Enamelled casting, soft tone only: the turbines' split flanges are drawn (the ledges), and pedestals and fittings show the
    bare casting."""
    f = Face(N, N, GREY, CAST, 367, grain=.8)
    cast_grain(f, 367)
    return f, True


def compressor_frame():
    """Enamelled casting, soft tone only: the crankcase doors are placed once per throw (compressor_door)."""
    f = Face(N, N, GREY, PAINT, 373, grain=.8)
    cast_grain(f, 373)
    return f, True


def compressor_door():
    """Stretched once over a crankcase or crosshead door: a raised door with rounded corners, a ring of 12 studs and nuts,
    a lifting handle."""
    f = Face(N, N, GREY, PAINT, 375, grain=.8)
    cast_grain(f, 375)
    f.rect(4, 4, 60, 60, 4.0, None, None, 9.0, 1.5, add=True)    # the door
    f.rect(12, 12, 52, 52, 1.5, None, None, 6.0, 2.0, add=True)  # its dished centre
    for k in range(12):                                          # the stud ring
        a = 2 * math.pi * k / 12
        hex_bolt(f, 32 + 24 * math.cos(a), 32 + 24 * math.sin(a), 1.6, 4.0, grey(212))
    f.rect(24, 30, 40, 34, 7.5, grey(214), None, 1.8, 1.0)       # the handle
    return f, False


def relief_disc():
    """Stretched once across an LP hood's relief diaphragm: the clamping ring with 16 hex bolts, and inside it the thin
    disc, a little domed and scored crosswise so it tears open."""
    f = Face(N, N, GREY, PAINT, 397, grain=2.5)
    f.disc(32, 32, 31.0, 8.0, None, None, 1.5)                   # the clamping ring
    f.disc(32, 32, 20.5, 0.0, grey(206), None, 1.2)              # the shadowed step to the disc
    for y in range(N):
        for x in range(N):
            r = math.hypot(x + .5 - 32, y + .5 - 32)
            if r < 19.5:
                f.height[y][x] = 1.0 + 4.0 * (1 - (r / 19.5) ** 2)
                f.base[y][x] = grey(228)
                if min(abs(x + .5 - 32), abs(y + .5 - 32)) < .6 and r < 17:   # the score lines
                    f.height[y][x] -= 1.2
                    f.base[y][x] = grey(204)
    for k in range(16):
        a = 2 * math.pi * (k + .5) / 16
        hex_bolt(f, 32 + 25.6 * math.cos(a), 32 + 25.6 * math.sin(a), 1.7, 8.0, grey(214))
    return f, False


def valve_body():
    """Enamelled casting, soft tone only (one flow arrow is placed per valve body where its line's flow has a direction, valve_arrow)."""
    f = Face(N, N, GREY, CAST, 379, grain=.8)
    cast_grain(f, 379)
    return f, True


def valve_arrow():
    """A valve body's cast surface (128 x 64), stretched once round its body and once along it: one raised flow arrow
    along the body's axis (image down: the flow runs down the line), centred a quarter of the way round, and a size boss
    on the opposite side."""
    f = Face(2 * N, N, GREY, CAST, 381, grain=.8)
    cast_grain(f, 381)
    cx = 32
    f.rect(cx - 2.2, 10, cx + 2.2, 40, 2.4, None, None, 0, .6, add=True)    # the arrow's shaft
    for y in range(N):
        for x in range(2 * N):
            if 38 <= y + .5 <= 54 and abs(x + .5 - cx) <= (54 - y - .5) * .55:   # its head, pointing down
                f.height[y][x] += 2.4
    f.rect(96 - 8, 26, 96 + 8, 38, 1.4, None, None, 2.0, .8, add=True)       # the size boss
    return f, False


def generator_panel():
    """A generator's fabricated frame: plate grain with flat-bar stiffening ribs 250 mm apart (40 mm wide, 8 mm proud,
    image up); no openings and no labels (louvres sit at the cooler's air ends, motor_louvre; the safety sign plates are
    the sign plan's)."""
    f = Face(N, N, GREY, PAINT, 389, grain=2.5)
    for y in range(N):
        for x in range(N):
            t = abs((x + .5) % 16 - 8)                           # texels from a rib's middle
            rib = 1.0 if t <= 1.3 else max(0.0, 1 - (t - 1.3) / .8)
            f.height[y][x] = 8.0 * rib
            f.base[y][x] = grey(236 + 8 * rib)
    return f, True


def generator_box():
    """Stretched once over each face of a generator's top box (its terminal box, or its cooler's enclosure): the panel's
    folded rim, the panel pressed in from it, two pressed stiffener channels up it, a bolt row along the rim."""
    f = Face(N, N, GREY, PAINT, 393, grain=2.5)
    f.rect(1, 1, 63, 63, 2.2, None, None, 1.0, 1.0)              # the folded rim
    f.rect(5, 5, 59, 59, .6, None, None, 1.5, 1.2)               # the panel, pressed in from it
    for x0 in (20.0, 41.0):                                      # the stiffener channels
        f.rect(x0, 6, x0 + 3, 58, 3.4, None, None, .8, 1.0)
    for k in range(9):                                           # the bolt row along the rim
        t = 4 + 7 * k
        for x, y in ((t, 3.0), (t, 61.0), (3.0, t), (61.0, t)):
            round_bolt(f, x, y, .9, 2.2, grey(214))
    return f, False


def generator_grille():
    """Stretched once over an alternator's non-drive end: its round air-inlet grille. A raised rim, horizontal louvre
    blades inside it (each a ramp from its lower edge up to a lip, the gap under it in shadow), the hub's plain disc in the
    middle (the hub and bearing cap sit on it); outside the rim the bell's plain face."""
    f = Face(N, N, GREY, PAINT, 395, grain=2.0)
    c = 32.0
    for y in range(N):
        for x in range(N):
            d = math.hypot(x + .5 - c, y + .5 - c)
            if d >= 30.5 or d <= 12.5: continue                 # the bell's face and the hub's disc stay plain
            t = (y + .5) % 4.0                                   # a blade every 4 texels, image down
            if t < 1.0:
                f.height[y][x] = -4.0; f.base[y][x] = grey(96)   # the gap under a blade
            else:
                f.height[y][x] = -2.0 + 2.6 * (t - 1.0) / 3.0    # the blade, rising to its lip
                f.base[y][x] = grey(228 + int(10 * (t - 1.0) / 3.0))
    f.shape(lambda x, y: 1.6 - abs(math.hypot(x - c, y - c) - 30.8), 2.4, None, None, .8)   # the rim
    f.shape(lambda x, y: 1.2 - abs(math.hypot(x - c, y - c) - 12.6), 1.6, None, None, .6)   # the hub's ring
    return f, False


def motor_cooler_top():
    """A formed lid with a continuous rolled edge, pressed ribs and captive fasteners on its rim."""
    f = Face(N, 2 * N, GREY, PAINT, 397, grain=1.8)
    f.rect(1, 1, 63, 127, 2.0, grey(232), None, 2.5, 1.1)
    f.rect(4, 4, 60, 124, 1.0, grey(221), None, 2.0, .9)
    f.rect(6, 6, 58, 122, 3.2, grey(238), None, 3.0, 2.0)
    for x in (20, 44):
        f.rect(x - 2.3, 16, x + 2.3, 112, 5.4, None, None, 2.3, 1.9)
    for x in (3, 61):
        for y in (12, 46, 82, 116):
            round_bolt(f, x, y, 1.25, 2.0, grey(212))
    for x in (22, 42):
        for y in (3, 125):
            round_bolt(f, x, y, 1.25, 2.0, grey(212))
    return f, False


def motor_cooler_case():
    """The folded end and side sheets below the lid, with a thin hem and corner fasteners."""
    f = Face(N, N // 2, GREY, PAINT, 399, grain=2.0)
    f.rect(1, 1, 63, 31, 2.0, grey(231), None, 1.2, 1.0)
    f.rect(4, 4, 60, 28, 1.0, grey(220), None, 1.1, .9)
    f.rect(5.5, 5.5, 58.5, 26.5, 2.1, grey(236), None, 1.5, 1.2)
    for x in (3, 61):
        for y in (3.4, 28.6):
            round_bolt(f, x, y, 1.25, 2.0, grey(214))
    return f, False


def motor_terminal_cover():
    """A die-cast lid with a gasket seam and four recessed captive screws."""
    size = N // 2
    f = Face(size, size, GREY, PAINT, 401, grain=1.6)
    f.rect(1.5, 1.5, 30.5, 30.5, -.6, grey(205), lab_finish(.65, 13), 3.0, .7)
    f.rect(3, 3, 29, 29, 1.9, grey(237), None, 3.0, 1.4)
    for x in (7, 25):
        for y in (7, 25):
            f.disc(x, y, 2.15, .7, grey(218), None, .85)
            f.disc(x, y, 1.15, 1.5, grey(223), None, .6)
            f.rect(x - 1.1, y + .1, x + 1.1, y + .9, .85, grey(196), None, .2, .35)
    return f, False


def porcelain():
    """Brown glazed porcelain, tiled: a small shed every 125 mm up the part (a ramp out to its rim, its underside in shadow)."""
    f = Face(N, N, PORCELAIN, GLAZE, 401, grain=2.0)
    for y in range(N):
        for x in range(N):
            t = (y + .5) % 8 / 8
            f.height[y][x] = 10.0 * t if t < .75 else 10.0 * (1 - t) * 3
            f.base[y][x] = tuple(c * (1.08 - .3 * max(0, t - .7) / .3) for c in PORCELAIN)
    return f, True


def burner_casing():
    """A burner's cast fan housing in red enamel, tiled: smooth cast grain under the paint, nothing else."""
    f = Face(N, N, BURNER_RED, PAINT, 407, grain=2.0)
    cast_grain(f, 407)
    return f, True


def battery_door():
    """Stretched once over a battery cabinet's front (0.9 m by 2 m): two leaves in their frame gap, three hinges on each
    outer edge, two full-height lock bars with their handles at the meeting stiles, a label plate on each leaf, a vent strip
    at the foot."""
    f = Face(N, N, GREY, PAINT, 403, grain=2.5)
    f.rect(2, 2, 62, 62, -1.2, grey(150), None, 1.0, .4)         # the frame gap
    for x0, x1 in ((3, 31.4), (32.6, 61)):
        f.rect(x0, 3, x1, 61, 1.6, GREY, None, 1.0, .8)          # a leaf
        f.rect(x0 + 4, 7, x1 - 6, 44, 2.6, None, None, 1.5, 1.6)  # its pressed panel
        f.rect(x0 + 7, 10, x1 - 9, 15, 3.2, grey(246), None, .5, .4)   # its label plate
        for k in range(4):                                       # the vent strip at the foot
            y = 48 + 2.8 * k
            f.rect(x0 + 4, y, x1 - 6, y + 1.3, -2.5, grey(150), None, 0, .4)
            f.rect(x0 + 4, y + 1.3, x1 - 6, y + 2.3, 1.8, None, None, 0, .4)
    for x in (4.2, 59.8):
        for y in (8, 30, 52): hinge(f, x, y, y + 5, 1.6)
    for x in (28.6, 35.4):                                       # the lock bars and their handles
        f.rect(x - .9, 4, x + .9, 60, 4.5, grey(206), None, .8, .6)
        f.rect(x - 1.6, 29, x + 1.6, 36, 7.0, grey(190), None, 1.2, .8)
    return f, False


def switchgear_panel():
    """Stretched once over a switchgear cubicle's front: the relay compartment's door (a dark window, three lamps, a
    selector) over the breaker compartment's door (a viewing window, the mimic bar with its switch, the racking port, a
    handle)."""
    f = Face(N, N, GREY, PAINT, 405, grain=2.5)
    f.rect(2, 2, 62, 62, -1.2, grey(150), None, 1.0, .4)         # the frame gap
    f.rect(3, 3, 61, 21, 1.6, GREY, None, 1.0, .8)               # the relay compartment's door
    f.rect(8, 6, 30, 17, -.8, grey(70), STEEL, .8, .5)           # the relay's window
    for k in range(3): f.disc(38 + 6 * k, 9, 1.8, 3.4, grey(120 + 40 * k), None, .6)   # the lamps
    f.disc(44, 16, 2.4, 3.8, grey(96), None, .8)                 # the selector
    f.rect(43.4, 13.2, 44.6, 16, 5.0, grey(210), None, 0, .3)
    f.rect(3, 23, 61, 61, 1.6, GREY, None, 1.0, .8)              # the breaker compartment's door
    f.rect(8, 27, 26, 37, -.8, grey(70), STEEL, .8, .5)          # its viewing window
    f.rect(36, 26, 37.6, 52, 2.8, grey(120), None, 0, .4)        # the mimic bar
    f.rect(33, 36, 40.6, 42, 3.4, grey(120), None, .6, .4)       # its switch
    f.disc(17, 47, 3.0, -1.6, grey(90), None, .8)                # the racking port
    f.rect(52, 36, 55, 50, 5.5, grey(196), None, 1.2, .8)        # the handle
    hinge(f, 5.4, 6, 12, 1.6); hinge(f, 5.4, 28, 36, 1.6); hinge(f, 5.4, 48, 56, 1.6)
    f.rect(8, 54, 30, 58, 2.9, grey(244), None, .5, .4)          # the nameplate
    return f, False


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


# name: (build, painted target mean or None, bare copy[, (texel along u, texel along v) in mm for a sprite stretched over
# a part of its own size rather than tiled by the metre])
SPRITES = {
    "duct": (duct, NEUTRAL, True),
    "conveyor": (conveyor, NEUTRAL, False),
    "fan_housing": (fan_housing, NEUTRAL, False),
    "fan_guard": (fan_guard, 200.0, False),
    "burner": (burner, NEUTRAL, False),
    "cabinet": (cabinet, NEUTRAL, False),
    "cabinet_door": (cabinet_door, NEUTRAL, False, (12.5, 12.5)),
    "transformer": (transformer, NEUTRAL, False),
    "gearbox_casing": (gearbox_casing, NEUTRAL, False),
    "gearbox_fins": (gearbox_fins, NEUTRAL, False),
    "gearbox_flange": (gearbox_flange, NEUTRAL, False, (TEXEL, 3.75)),
    "gearbox_cover": (gearbox_cover, NEUTRAL, False, (9.4, 9.4)),
    "turbine_casting": (turbine_casting, NEUTRAL, False),
    "compressor_frame": (compressor_frame, NEUTRAL, False),
    "compressor_door": (compressor_door, NEUTRAL, False, (9.4, 9.4)),
    "relief_disc": (relief_disc, NEUTRAL, False, (11.3, 11.3)),
    "valve_body": (valve_body, NEUTRAL, True),
    "valve_arrow": (valve_arrow, NEUTRAL, False, (7.0, 4.7)),
    "generator_panel": (generator_panel, NEUTRAL, False),
    "generator_box": (generator_box, NEUTRAL, False, (31.0, 31.0)),
    "generator_grille": (generator_grille, NEUTRAL, False, (20.0, 20.0)),
    "motor_cooler_top": (motor_cooler_top, NEUTRAL, False, (28.0, 25.0)),
    "motor_cooler_case": (motor_cooler_case, NEUTRAL, False, (42.0, 23.0)),
    "motor_terminal_cover": (motor_terminal_cover, NEUTRAL, False, (9.0, 7.0)),
    "intake_screen": (intake_screen, None, False),
    "porcelain": (porcelain, None, False),
    "burner_casing": (burner_casing, None, False),
    "battery_door": (battery_door, NEUTRAL, False, (14.0, 32.0)),
    "switchgear_panel": (switchgear_panel, NEUTRAL, False, (14.0, 23.0)),
}


def shifted(pixels, target):
    return matched(pixels, target)


def main():
    if len(sys.argv) != 2: sys.exit("usage: family_textures.py <output folder>")
    out = Path(sys.argv[1]); out.mkdir(parents=True, exist_ok=True)
    for name, (build, target, bare, *texel) in SPRITES.items():
        face, wrap = build()
        flat = face.albedo()
        du, dv = texel[0] if texel else (TEXEL, TEXEL)
        shading = relief(face.height, du, dv, wrap)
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
