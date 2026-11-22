"""Generate the painted gas turbine casing and machined end-cover LabPBR sprites.

Run with Python, NumPy and Pillow. The fallback and LabPBR images use the same millimetre height fields.
"""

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

# Reference dimensions for the taper and the millimetre-per-texel slopes.
SCALE = 10 ** (1 / 3)
AXIAL_M = (.8 + .3 * .2) * (6 * SCALE + 3.5)
RADIUS_M = .38 * (2.4 * SCALE + 1.2)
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

# Each rib specifies its start U, end U, center V, half-width in V, and lift in mm.
# The ribs leave room for the horizontal casing splits at V = 0 and V = .5.
RIBS = (
    (.079, .217, .603, .0130, 32),
    (.099, .219, .636, .0095, 25),
    (.079, .217, .897, .0130, 32),
    (.099, .219, .864, .0095, 25),
    (.100, .211, .394, .0120, 19),
    (.100, .211, .106, .0120, 19),
)
INSPECTION_PADS = ((.790, .587), (.790, .913))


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


def cast_grain(u, v):
    """Soft orange-peel at three scales with seamless circumferential sampling."""
    generator = np.random.default_rng(497)

    def octave(columns, rows):
        grid = generator.uniform(-1, 1, (rows, columns))
        x, y = u * (columns - 1), v * rows
        left, top = x.astype(int), y.astype(int)
        wx = smoothstep(x - left, 0, 1)
        wy = smoothstep(y - top, 0, 1)
        bottom = (top + 1) % rows
        upper = (1 - wx) * grid[top, left] + wx * grid[top, left + 1]
        lower = (1 - wx) * grid[bottom, left] + wx * grid[bottom, left + 1]
        return (1 - wy) * upper + wy * lower

    return 2.20 * octave(60, 38) + 1.48 * octave(184, 106) + .85 * octave(410, 241)


def neutral_gray(values):
    # Correct for bright texels lost to clipping to preserve the neutral paint tint.
    values = values - values.mean() + NEUTRAL
    return values + NEUTRAL - np.clip(values, 0, 255).mean()


class CasingAtlas:
    """Painted shell relief with axial U and circumferential V."""

    def __init__(self):
        self.u = (np.arange(WIDTH, dtype=np.float32)[None, :] + .5) / WIDTH
        self.v = (np.arange(HEIGHT, dtype=np.float32)[:, None] + .5) / HEIGHT
        self.du_mm = AXIAL_M * 1000 / WIDTH
        self.dv_mm = 2 * np.pi * mm_radius(self.u) / HEIGHT
        shape = (HEIGHT, WIDTH)
        self.height = np.zeros(shape, dtype=np.float32)
        self.albedo = np.full(shape, 128, dtype=np.float32)
        self.smoothness = np.full(shape, CASTING_SMOOTHNESS, dtype=np.float32)
        self.f0 = np.full(shape, CAST[1], dtype=np.uint8)
        self.cavity = np.zeros(shape, dtype=np.float32)

    def add_diffuser_ribs(self):
        for start, end, azimuth, width, lift in RIBS:
            progress = np.clip((self.u - start) / (end - start), 0, 1)
            # The broader end feathers into the thicker diffuser wall. The distal
            # end runs out into the casting without a rim or a line around the case.
            envelope = smoothstep(progress, 0, .25) * (1 - smoothstep(progress, .62, 1))
            center = azimuth + .003 * (progress - .5) * (1 if azimuth < .75 else -1)
            cross = abs(lap(self.v - center))
            foot = envelope * taper(cross, width * (1 - .29 * progress), .68 * width)
            crest = envelope * taper(cross, .48 * width, .41 * width)
            self.height += lift * (.47 * foot + .53 * crest)
            self.albedo += 1.45 * foot + 2.0 * crest
            self.smoothness += 5 * foot

    def add_inspection_pad(self, u, v):
        # Low oval boss and a narrower recessed cover. The small counterbores give
        # the part an identifying cue without using a ring of bright steel.
        x, y = (self.u - u) / .019, lap(self.v - v) / .017
        capsule = np.hypot(np.maximum(abs(x) - .32, 0) / .68, y)
        boss = taper(capsule, 1.13, .29)
        cover = taper(capsule, .78, .15)
        clearance = taper(abs(capsule - .79), .088, .059)
        self.height += 22 * boss + 9 * cover - 9 * clearance
        self.albedo += 3.4 * boss - 6.5 * clearance - 2.0 * cover
        self.smoothness += 23 * cover
        self.cavity += .095 * clearance
        for position in (-.53, .53):
            radius = np.hypot((x - position) / .81, y)
            seat = taper(radius, .254, .091)
            screw = taper(radius, .171, .078)
            socket = taper(np.hypot((x - position) / .69, y), .086, .060)
            self.height += -6 * seat + 10 * screw - 6 * socket
            self.albedo += -8 * seat + 11 * screw - 8 * socket
            self.smoothness += 37 * screw
            self.f0[screw > .63] = STEEL[1]
            self.cavity += .035 * seat

    def add_reinforced_pads(self):
        """Cast mounting lands with a machined face and four recessed fastening points."""
        u = .285
        x = abs(self.u - u) / .025
        for v in (.620, .880):
            y = abs(lap(self.v - v)) / .020
            distance = np.hypot(np.maximum(x - .59, 0) / .41,
                                np.maximum(y - .57, 0) / .43)
            shoulder = taper(distance, 1.23, .39)
            land = taper(distance, .87, .18)
            edge = taper(abs(distance - .86), .105, .068)
            self.height += 25 * shoulder + 15 * land - 5 * edge
            self.albedo += -2 * shoulder + 8 * land - 9 * edge
            self.cavity += .06 * edge
            self.smoothness += 15 * land
            for axial_offset in (-.014, .014):
                for angular_offset in (-.011, .011):
                    bore = np.hypot((self.u - u - axial_offset) / .0041,
                                    lap(self.v - v - angular_offset) / .0037)
                    counterbore = taper(bore, 1, .41)
                    head = taper(bore, .63, .26)
                    self.height += -11 * counterbore + 5 * head
                    self.albedo += -26 * counterbore + 16 * head
                    self.cavity += .09 * counterbore
                    self.f0[head > .64] = STEEL[1]

    def maps(self):
        grain_strength, relief_strength = 1.17, 1.22
        albedo_contrast, bake_strength = 1.28, .85
        grain = cast_grain(self.u, self.v)
        height = relief_strength * self.height + .30 * grain_strength * grain
        # Clamped axial edges, wrapped angular edges. Positive Y follows image rows.
        left = np.column_stack((height[:, :1], height[:, :-1]))
        right = np.column_stack((height[:, 1:], height[:, -1:]))
        up, down = np.roll(height, 1, axis=0), np.roll(height, -1, axis=0)
        nx = (left - right) / (2 * self.du_mm)
        ny = (up - down) / (2 * self.dv_mm)
        nz = 1 / np.sqrt(1 + nx * nx + ny * ny)
        nx *= nz
        ny *= nz
        obstruction = np.maximum.reduce((left, right, up, down)) - height
        ao = 1 - .24 * np.clip(obstruction / 21, 0, 1) - albedo_contrast * self.cavity
        light = np.maximum(0, nx * LIGHT[0] + ny * LIGHT[1] + nz * LIGHT[2]) / LIGHT[2]
        flat = 128 + (self.albedo - 128) * albedo_contrast + grain_strength * grain
        baked = flat * (1 + (light - 1) * bake_strength) * ao
        relief_height = 1 + 254 * np.clip((height + 3) / 52, 0, 1)
        normal = rgba(127.5 * (1 + nx), 127.5 * (1 + ny), 255 * ao, relief_height)
        zeros = np.zeros((HEIGHT, WIDTH))
        specular = rgba(self.smoothness + 2.0 * grain, self.f0, zeros, zeros)
        return rgb(neutral_gray(baked)), rgb(neutral_gray(flat)), normal, specular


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
    casing.add_diffuser_ribs()
    for u, v in INSPECTION_PADS:
        casing.add_inspection_pad(u, v)
    casing.add_reinforced_pads()
    write_maps(output, "turbine_casing_relief", casing.maps())
    write_maps(output, "turbine_end_cover_relief", cover_maps())


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: turbine_relief.py OUTPUT_DIRECTORY")
    main(Path(sys.argv[1]))
