"""The safety sign plates' sprites (batch 2026-12-01-equipment-visual-refinements, package S-A).

Six pictograms, simplified ISO 7010 forms drawn here (own drawings, redistributable), from the inline SVG symbols at the
top of documentation/2026-12-01-equipment-visual-refinements/options/signs-and-sockets.html: W012 electricity, W017 hot
surface, W018 automatic start-up, M003 wear ear protection, W021 flammable material, P003 no open flame.

Each is a 64 x 64 plate face: the pictogram on a white enamel plate, a thin grey rim. Written per sign:
  sign_<id>.png               the baked sprite (a printed plate has no relief: flat colour)
  sign_<id>_flat.png          the same pixels, for a shader pack
  sign_<id>_flat_n.png        a flat LabPBR normal map
  sign_<id>_flat_s.png        a uniform paint finish

Usage (the authoring Python, isolated):
  python -I tools/safety-signs/sign_sprites.py <output folder> [--sheet <png>]
The output folder for the game is src/main/resources/assets/icheme/textures/block. --sheet writes a 4x preview of all six.
"""
import math
import os
import re
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "pbr-textures"))
from equipment_textures import PAINT, png, write_flat  # noqa: E402

SIZE = 64
SUB = 4  # supersamples a pixel side
VIEW = 12.0  # the symbols' viewBox is -12..12
PLATE = (244, 244, 240)
RIM = (150, 156, 160)
BLACK = (17, 17, 17)
YELLOW = (246, 180, 0)
BLUE = (31, 95, 174)
RED = (200, 16, 46)
WHITE = (255, 255, 255)


# ---- A small SVG path reader: M L H V C S A Z, absolute and relative, implicit repeats; curves flattened to lines.

def tokens(d):
    return re.findall(r"[MmLlHhVvCcSsAaZz]|-?(?:\d+\.?\d*|\.\d+)", d)


def arc_points(p0, rx, ry, phi, large, sweep, p1, steps=24):
    # SVG endpoint arc to centre form (circles only here: rx == ry, phi == 0).
    (x1, y1), (x2, y2) = p0, p1
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    r = rx
    lam = (dx * dx + dy * dy) / (r * r)
    if lam > 1: r *= math.sqrt(lam)
    q = max(0.0, (r * r * r * r - r * r * dy * dy - r * r * dx * dx) / (r * r * dy * dy + r * r * dx * dx))
    s = math.sqrt(q) * (-1 if large == sweep else 1)
    cx, cy = s * dy + (x1 + x2) / 2, -s * dx + (y1 + y2) / 2
    a0 = math.atan2(y1 - cy, x1 - cx)
    a1 = math.atan2(y2 - cy, x2 - cx)
    da = a1 - a0
    if sweep and da < 0: da += 2 * math.pi
    if not sweep and da > 0: da -= 2 * math.pi
    return [(cx + r * math.cos(a0 + da * i / steps), cy + r * math.sin(a0 + da * i / steps)) for i in range(1, steps + 1)]


def cubic(p0, c1, c2, p1, steps=16):
    out = []
    for i in range(1, steps + 1):
        t = i / steps
        u = 1 - t
        out.append((u * u * u * p0[0] + 3 * u * u * t * c1[0] + 3 * u * t * t * c2[0] + t * t * t * p1[0],
                    u * u * u * p0[1] + 3 * u * u * t * c1[1] + 3 * u * t * t * c2[1] + t * t * t * p1[1]))
    return out


def path(d):
    """The path's subpaths as point lists (closed ones end where they start)."""
    t = tokens(d)
    i, cmd = 0, None
    cur, start, last_c2 = (0.0, 0.0), (0.0, 0.0), None
    subs, pts = [], []

    def num():
        nonlocal i
        v = float(t[i])
        i += 1
        return v

    while i < len(t):
        if re.match(r"[A-Za-z]", t[i]):
            cmd = t[i]
            i += 1
            if cmd in "Zz":
                pts.append(start)
                subs.append(pts)
                pts, cur, last_c2 = [], start, None
                continue
        rel = cmd.islower()
        c = cmd.upper()
        ox, oy = cur if rel else (0.0, 0.0)
        if c == "M":
            if pts: subs.append(pts)
            cur = (ox + num(), oy + num())
            start, pts, last_c2 = cur, [cur], None
            cmd = "l" if rel else "L"
        elif c == "L":
            cur = (ox + num(), oy + num())
            pts.append(cur)
            last_c2 = None
        elif c == "H":
            cur = ((cur[0] if rel else 0) + num(), cur[1])
            pts.append(cur)
            last_c2 = None
        elif c == "V":
            cur = (cur[0], (cur[1] if rel else 0) + num())
            pts.append(cur)
            last_c2 = None
        elif c == "C":
            c1 = (ox + num(), oy + num())
            c2 = (ox + num(), oy + num())
            p1 = (ox + num(), oy + num())
            pts += cubic(cur, c1, c2, p1)
            cur, last_c2 = p1, c2
        elif c == "S":
            c1 = (2 * cur[0] - last_c2[0], 2 * cur[1] - last_c2[1]) if last_c2 else cur
            c2 = (ox + num(), oy + num())
            p1 = (ox + num(), oy + num())
            pts += cubic(cur, c1, c2, p1)
            cur, last_c2 = p1, c2
        elif c == "A":
            rx, ry, phi, large, sweep = num(), num(), num(), num(), num()
            p1 = (ox + num(), oy + num())
            pts += arc_points(cur, rx, ry, phi, int(large), int(sweep), p1)
            cur, last_c2 = p1, None
        else:
            raise ValueError(cmd)
    if pts: subs.append(pts)
    return subs


# ---- Coverage tests in symbol units.

def inside(poly, x, y):
    hit = False
    for (ax, ay), (bx, by) in zip(poly, poly[1:] + poly[:1]):
        if (ay > y) != (by > y) and x < ax + (y - ay) * (bx - ax) / (by - ay): hit = not hit
    return hit


def near(polyline, x, y, half):
    for (ax, ay), (bx, by) in zip(polyline, polyline[1:]):
        dx, dy = bx - ax, by - ay
        L = dx * dx + dy * dy
        s = 0 if L == 0 else max(0.0, min(1.0, ((x - ax) * dx + (y - ay) * dy) / L))
        if (x - ax - s * dx) ** 2 + (y - ay - s * dy) ** 2 <= half * half: return True
    return False


def fill(d, colour):
    subs = path(d)
    return lambda x, y: colour if any(inside(p, x, y) for p in subs) else None


def stroke(d, width, colour):
    subs = path(d)
    return lambda x, y: colour if any(near(p, x, y, width / 2) for p in subs) else None


def circle(cx, cy, r, colour):
    return lambda x, y: colour if (x - cx) ** 2 + (y - cy) ** 2 <= r * r else None


def ring(cx, cy, r, width, colour):
    return lambda x, y: colour if abs(math.hypot(x - cx, y - cy) - r) <= width / 2 else None


def rect(x0, y0, w, h, rx, colour):
    def at(x, y):
        qx = max(x0 + rx - x, 0, x - (x0 + w - rx))
        qy = max(y0 + rx - y, 0, y - (y0 + h - rx))
        return colour if x0 <= x <= x0 + w and y0 <= y <= y0 + h and qx * qx + qy * qy <= rx * rx else None
    return at


def clipped(layer, region):
    return lambda x, y: layer(x, y) if region(x, y) else None


TRI = [fill("M0-10.5L11.2 9H-11.2Z", YELLOW), stroke("M0-10.5L11.2 9H-11.2Z", 1.6, BLACK)]

SIGNS = {
    "w012": TRI + [fill("M1.5-5.5L-3 1.6h2.8L-1.8 6.8 3.4-0.8H.6L2.4-5.5Z", BLACK)],
    "w017": TRI + [stroke("M-4.5 5.6h9", 1.6, BLACK),
                   stroke("M-2.8 3.6c-1.2-1.4 1.2-2.4 0-3.8s1.2-2.4 0-3.8M0 3.6c-1.2-1.4 1.2-2.4 0-3.8s1.2-2.4 0-3.8"
                          "M2.8 3.6c-1.2-1.4 1.2-2.4 0-3.8s1.2-2.4 0-3.8", 1.1, BLACK)],
    "w018": TRI + [stroke("M3.3 2.6A3.9 3.9 0 1 1 3.2-2.4", 1.5, BLACK), fill("M4.9-4.6L3.6-1.2 1.2-3.3Z", BLACK),
                   circle(-0.3, 0.6, 1.3, BLACK)],
    "w021": TRI + [fill("M0-5.2c2.6 3 3.6 4.6 3.2 7.2C2.9 4.6 1.4 6 0 6S-3 4.6-3.2 2.2C-3.4.2-1.6-1.6-1.2-3.4"
                        "-.2-1.9.2-.6 0 .6 1.2-1.2.8-3.3 0-5.2Z", BLACK)],
    "m003": [circle(0, 0, 10.6, BLUE), circle(0, -0.4, 4.1, WHITE), stroke("M-5.6 0.4A5.6 5.6 0 0 1 5.6 0.4", 1.5, WHITE),
             rect(-7, -0.6, 2.6, 4.4, 1, WHITE), rect(4.4, -0.6, 2.6, 4.4, 1, WHITE), fill("M-2.4 3.3h4.8L1.8 6.4h-3.6Z", WHITE)],
    "p003": [circle(0, 0, 9.8, WHITE), ring(0, 0, 9.8, 2.2, RED),
             fill("M0-4.6c2 2.3 2.8 3.6 2.5 5.6C2.3 3 1.1 4 0 4S-2.3 3-2.5 1.2C-2.7-.4-1.3-1.8-.9-3.2-.1-2-.2-.6 0 .4"
                  ".9-1 .6-2.6 0-4.6Z", BLACK),
             clipped(stroke("M-6.9-6.9L6.9 6.9", 2.2, RED), circle(0, 0, 10.9, RED))],
}


def sprite(layers):
    rows = []
    scale = 2 * VIEW / SIZE
    for py in range(SIZE):
        row = []
        for px in range(SIZE):
            if px == 0 or py == 0 or px == SIZE - 1 or py == SIZE - 1:
                row.append(RIM)
                continue
            acc = [0.0, 0.0, 0.0]
            for sy in range(SUB):
                for sx in range(SUB):
                    x = -VIEW + (px + (sx + .5) / SUB) * scale
                    y = -VIEW + (py + (sy + .5) / SUB) * scale
                    colour = PLATE
                    for layer in layers:
                        c = layer(x, y)
                        if c is not None: colour = c
                    for k in range(3): acc[k] += colour[k]
            row.append(tuple(int(round(a / (SUB * SUB))) for a in acc))
        rows.append(row)
    return rows


def main():
    args = sys.argv[1:]
    if not args: sys.exit("usage: sign_sprites.py <output folder> [--sheet <png>]")
    out = args[0]
    os.makedirs(out, exist_ok=True)
    sprites = {}
    for name, layers in SIGNS.items():
        pixels = sprite(layers)
        sprites[name] = pixels
        png(os.path.join(out, "sign_%s.png" % name), pixels, False)
        write_flat(out, "sign_" + name, pixels, PAINT)
    print("wrote sign_%s (+ _flat, _flat_n, _flat_s) to %s" % (", sign_".join(SIGNS), out))
    if "--sheet" in args:
        sheet = args[args.index("--sheet") + 1]
        k, gap = 4, 8
        width = len(sprites) * (SIZE * k + gap) + gap
        rows = [[(255, 255, 255)] * width for _ in range(SIZE * k + 2 * gap)]
        for n, pixels in enumerate(sprites.values()):
            x0 = gap + n * (SIZE * k + gap)
            for y in range(SIZE * k):
                for x in range(SIZE * k):
                    rows[gap + y][x0 + x] = pixels[y // k][x // k]
        png(sheet, rows, False)
        print("wrote", sheet)


if __name__ == "__main__":
    main()
