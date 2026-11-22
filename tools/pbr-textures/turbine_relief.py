"""Generate the painted gas turbine casing and machined end-cover LabPBR sprites.

Run with Python, NumPy and Pillow. The fallback and LabPBR images use the same millimetre height fields.
"""

from dataclasses import dataclass
from pathlib import Path
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from equipment_textures import CAST, LIGHT, NEUTRAL, STEEL, jround


WIDTH, HEIGHT = 1024, 512
COVER_SIZE, COVER_STUDS = 256, 24
COVER_GREY = 176
FACE_DIAMETER_MM = 1200
CASTING_SPRITE = Path(__file__).resolve().parents[2] / "src/main/resources/assets/icheme/textures/block/pump_casting.png"

SCALE = 10 ** (1 / 3)
AXIAL_M = (.8 + .3 * .2) * (6 * SCALE + 3.5)
RADIUS_M = .38 * (2.4 * SCALE + 1.2)
HEIGHT_MIN_MM, HEIGHT_MAX_MM = -4, 97
CASTING_SMOOTHNESS = jround(255 * CAST[0])
STATION_RADIUS = (
    (0.000000000, 1.1500),
    (0.255813953, 1.1000),
    (0.441860465, 1.0800),
    (0.604651163, 1.0800),
    (0.604651163, 1.0400),
    (0.710897074, 0.6200),
    (0.930232558, 0.7500),
    (0.930232558, 0.8800),
    (1.000000000, 0.8800),
)


@dataclass(frozen=True)
class Joint:
    u: float
    width: float
    lift: float
    fasteners: int
    phase: float
    head_radius: float


JOINTS = (
    Joint(.268, 248, 38, 24, .13, 55),
    Joint(.432, 262, 42, 28, .20, 53),
    Joint(.674, 235, 38, 20, .00, 52),
    Joint(.880, 200, 31, 20, .43, 48),
    Joint(.955, 250, 39, 24, .17, 49),
)

# Each half uses its own sparse service locations. The combustion cans already
# occupy the middle section, so only the main machine's casing skins have relief.
COVERS = (
    (.179, .392, 163, 7),
    (.181, .905, 153, 20),
    (.364, .552, 207, 12),
    (.365, .936, 195, 28),
    (.761, .565, 208, 10),
    (.781, .934, 185, 18),
    (.817, .404, 132, 29),
    (.824, .163, 125, 16),
)

WEBS = (
    (.301, .613, 600, 340, 57, +1),
    (.301, .883, 600, 340, 57, +1),
    (.636, .394, 595, 315, 53, -1),
    (.636, .104, 595, 315, 53, -1),
)


def smoothstep(value, low, high):
    ramp = np.clip((value - low) / (high - low), 0, 1)
    return ramp * ramp * (3 - 2 * ramp)


def taper(distance, outer, feather):
    return 1 - smoothstep(distance, outer - feather, outer)


def lap(value):
    return (value + .5) % 1 - .5


def mm_radius(u):
    station, radii = zip(*STATION_RADIUS)
    return 1000 * RADIUS_M * np.interp(u, station, radii)


def hex_distance(x, y, angle):
    return np.maximum.reduce([
        abs(x * np.cos(angle + k * np.pi / 3) + y * np.sin(angle + k * np.pi / 3))
        for k in range(3)
    ])


class CasingAtlas:
    def __init__(self):
        self.u = (np.arange(WIDTH, dtype=np.float32)[None, :] + .5) / WIDTH
        self.v = (np.arange(HEIGHT, dtype=np.float32)[:, None] + .5) / HEIGHT
        self.du_mm = AXIAL_M * 1000 / WIDTH
        self.dv_mm = 2 * np.pi * mm_radius(self.u) / HEIGHT
        self.split_clearance = smoothstep(abs(lap(self.v * 2)) / 2, .012, .026)
        shape = (HEIGHT, WIDTH)
        self.height = np.zeros(shape, dtype=np.float32)
        self.albedo = np.full(shape, 128, dtype=np.float32)
        self.smoothness = np.full(shape, CASTING_SMOOTHNESS, dtype=np.float32)
        self.f0 = np.full(shape, CAST[1], dtype=np.uint8)
        self.cavity = np.zeros(shape, dtype=np.float32)

    def xy(self, u, v):
        return (self.u - u) * AXIAL_M * 1000, lap(self.v - v) * 2 * np.pi * mm_radius(u)

    def coat(self, mask, tone, smoothness, f0):
        self.albedo += mask * (tone - self.albedo)
        self.smoothness += mask * (smoothness - self.smoothness)
        self.f0[mask > .50] = f0

    def cover(self, u, v, radius, clocking):
        x, y = self.xy(u, v)
        # The painted casting boss blends into the skin. The machined cover face
        # sits almost flush inside its rebate, with a narrow annular clearance.
        rho = np.hypot(x, y)
        boss = taper(rho, radius + 39, 36)
        gasket = taper(abs(rho - radius * .91), 11, 8)
        lid = taper(rho, radius * .865, 14)
        self.height += 21 * boss - 13 * gasket + 9 * lid
        self.coat(boss, 124, 126, CAST[1])
        self.coat(gasket, 98, 68, CAST[1])
        self.cavity += .15 * gasket
        self.coat(lid, 116, 139, CAST[1])
        for angle in np.deg2rad(clocking + 45 + 90 * np.arange(4)):
            sx = x - np.cos(angle) * radius * .62
            sy = y - np.sin(angle) * radius * .62
            screw_radius = radius * .15
            screw = taper(np.hypot(sx, sy), screw_radius, 12)
            drive = taper(hex_distance(sx, sy, angle), screw_radius * .48, 7)
            self.height += 10 * screw - 6 * drive
            self.coat(screw, 141, 148, STEEL[1])
            self.coat(drive, 109, 96, STEEL[1])

    def web(self, u, v, length, reach, lift, direction):
        x, y = self.xy(u, v)
        x = x * direction
        # Low cast pads, each with two tapered web roots and a rounded toe.
        pad = taper(np.hypot(np.maximum(abs(x) - .32 * length, 0),
                              np.maximum(abs(y) - .31 * reach, 0)),
                    .19 * length, 47)
        self.height += 19 * pad
        self.coat(pad, 122, 104, CAST[1])
        progress = np.clip((x + .48 * length) / (.94 * length), 0, 1)
        for side in (-1, 1):
            center = side * reach * (.54 - .29 * progress)
            edge = .18 * reach * (1 - .50 * progress)
            footprint = taper(abs(y - center), edge, 22) * taper(abs(x), .48 * length, 45)
            ridge = footprint * (1 - .72 * progress)
            self.height += lift * ridge
            self.coat(footprint, 128, 108, CAST[1])

    def joint(self, joint):
        u, width, lift = joint.u, joint.width, joint.lift
        x = (self.u - u) * AXIAL_M * 1000
        clearance = self.split_clearance
        profile = taper(abs(x), width / 2, 28) * clearance
        raised_track = taper(abs(x - .105 * width), .34 * width, 15) * clearance
        # A gasket line between the collar halves, with the exposed nuts offset
        # toward the machined land. The flange at shaft height is separate mesh.
        gasket = taper(abs(x + .19 * width), 12, 9) * clearance
        self.height += lift * (.65 * profile + .35 * raised_track) - 17 * gasket
        self.coat(profile, 133, 120, CAST[1])
        self.coat(raised_track, 138, 123, CAST[1])
        self.coat(gasket, 101, 83, CAST[1])
        self.cavity += .16 * gasket

        row = self.v * joint.fasteners - joint.phase
        dy = lap(row) * 2 * np.pi * mm_radius(u) / joint.fasteners
        center_v = (np.floor(row + .5) + joint.phase) / joint.fasteners % 1
        fastener_present = (abs(lap(center_v * 2)) / 2 > .033) * clearance
        dx = x - .15 * width
        rho = np.hypot(dx, dy)
        radius = joint.head_radius
        washer = taper(rho, 1.32 * radius, 12) * fastener_present
        head = taper(hex_distance(dx, dy, np.pi / 12), .82 * radius, 14) * fastener_present
        stud = taper(rho, .32 * radius, 11) * fastener_present
        self.height += 9 * washer + 34 * head + 7 * stud
        self.coat(washer, 110, 133, STEEL[1])
        self.coat(head, 122, 144, STEEL[1])
        self.coat(stud, 140, 146, STEEL[1])

    def maps(self):
        # Same tangent and LabPBR channel convention as equipment_textures.py.
        # Only azimuth wraps. The exhaust and compressor inlet are unrelated edges.
        left = np.column_stack((self.height[:, :1], self.height[:, :-1]))
        right = np.column_stack((self.height[:, 1:], self.height[:, -1:]))
        up = np.roll(self.height, 1, axis=0)
        down = np.roll(self.height, -1, axis=0)
        nx = (left - right) / (2 * self.du_mm)
        ny = (up - down) / (2 * self.dv_mm)
        nz = 1 / np.sqrt(nx * nx + ny * ny + 1)
        nx *= nz
        ny *= nz
        obstruction = np.maximum.reduce((left, right, up, down)) - self.height
        ao = 1 - .29 * np.clip(obstruction / 30, 0, 1) - self.cavity
        light = np.maximum(0, nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2]) / LIGHT[2]
        # The vanilla texture already receives the face light, so the bake blends
        # the local profile gently into the selected paint tint.
        baked = self.albedo * (.30 + .70 * light) * ao
        # Share the neutral grain and paint reference with the sleeve's plain casting.
        with Image.open(CASTING_SPRITE) as image:
            casting = np.asarray(image, dtype=np.float32)[:, :, 0]
        grain = np.tile(casting - casting.mean(), (HEIGHT // casting.shape[0], WIDTH // casting.shape[1]))
        baked += NEUTRAL - baked.mean() + grain
        flat = self.albedo + NEUTRAL - self.albedo.mean() + grain
        height = 1 + 254 * (self.height - HEIGHT_MIN_MM) / (HEIGHT_MAX_MM - HEIGHT_MIN_MM)
        normal = rgba((nx * .5 + .5) * 255, (ny * .5 + .5) * 255, ao * 255, height)
        specular = rgba(self.smoothness, self.f0, np.zeros_like(ao), np.zeros_like(ao))
        return rgb(baked), rgb(flat), normal, specular


def to_bytes(image):
    return np.clip(np.floor(image + .5), 0, 255).astype(np.uint8)


def rgb(gray):
    return Image.fromarray(to_bytes(np.repeat(gray[:, :, None], 3, axis=2)))


def rgba(*channels):
    return Image.fromarray(to_bytes(np.stack(channels, axis=2)))


PITCH_RING = .825
HEAD_R = .048


def stripes(radial, center, inner, limit):
    return taper(abs(radial - center), limit, limit - inner)


def cover_maps():
    axis = (np.arange(COVER_SIZE) + .5) * 2 / COVER_SIZE - 1
    x, y = np.meshgrid(axis, axis)
    radius = np.hypot(x, y)
    chamfer = taper(radius, 1.016, .06)
    # The perimeter is machined. Its shallow recessed washer seats share height and colour.
    height = 13 * chamfer - 1.8 * stripes(radius, .93, .006, .016)
    albedo = 123 + 7 * chamfer + 3 * stripes(radius, .887, .008, .017) + .75 * np.sin(radius * 345 + np.sin(radius * 31))
    cavities = .08 * stripes(radius, .93, .004, .014)
    smoothness = np.full(radius.shape, jround(255 * STEEL[0]), dtype=float)
    for index in range(COVER_STUDS):
        angle = 2 * np.pi * (index + .5) / COVER_STUDS
        sx, sy = x - PITCH_RING * np.cos(angle), y - PITCH_RING * np.sin(angle)
        distance = np.hypot(sx, sy)
        phi = np.arctan2(sy, sx) - angle
        # Flat sides and an inset recess under each washer.
        hex_dist = distance * np.cos((phi + np.pi / 6) % (np.pi / 3) - np.pi / 6)
        head = taper(hex_dist, HEAD_R, .014)
        washer = taper(distance, .061, .015)
        seat = stripes(distance, .059, .002, .010)
        dimple = taper(distance, .017, .009)
        height += 2.3 * washer + 7.5 * head - 3.4 * dimple - .9 * seat
        albedo += 9 * washer - 20 * head - 5 * dimple - 3 * seat
        cavities += .10 * seat + .07 * dimple
        smoothness += 18 * head
    step = FACE_DIAMETER_MM / COVER_SIZE
    down, across = np.gradient(height, step)
    length = np.sqrt(1 + across * across + down * down)
    nx, ny, nz = -across / length, -down / length, 1 / length
    ao = 1 - np.clip(cavities, 0, .35)
    lit = np.maximum(0, nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2]) / LIGHT[2]
    baked = albedo * (.34 + .66 * lit) * ao
    # The unpainted disc uses the preview's machined silver level directly.
    baked += COVER_GREY - baked.mean()
    albedo += COVER_GREY - albedo.mean()
    # LabPBR alpha stores the same physical relief as both visible outputs.
    normal = rgba((nx * .5 + .5) * 255, (ny * .5 + .5) * 255, 255 * ao, 1 + 254 * np.clip((height + 1) / 26, 0, 1))
    zeros = np.zeros_like(height)
    specular = rgba(smoothness, np.full_like(height, STEEL[1]), zeros, zeros)
    return rgb(baked), rgb(albedo), normal, specular


def write_maps(output, name, maps):
    for suffix, image in zip(("", "_flat", "_flat_n", "_flat_s"), maps, strict=True):
        image.save(output / f"{name}{suffix}.png", compress_level=8)


def main(output):
    output.mkdir(parents=True, exist_ok=True)
    casing = CasingAtlas()
    for joint in JOINTS:
        casing.joint(joint)
    for cover in COVERS:
        casing.cover(*cover)
    for web in WEBS:
        casing.web(*web)
    write_maps(output, "turbine_casing_relief", casing.maps())
    write_maps(output, "turbine_end_cover_relief", cover_maps())


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: turbine_relief.py OUTPUT_DIRECTORY")
    main(Path(sys.argv[1]))
