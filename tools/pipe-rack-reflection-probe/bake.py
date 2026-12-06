"""Bake six 90 degree Minecraft views into a three-tile local reflection atlas."""

from argparse import ArgumentParser
from pathlib import Path

import numpy as np
from PIL import Image


TILE_SIZE = 128
BLUR_DEGREES = (6, 17, 30)
SAMPLE_COUNT = 128

# Order is +X, -X, +Y, -Y, +Z, -Z. Each frame holds the same camera position.
# Use yaw/pitch -90/0, 90/0, 0/-90, 0/90, 0/0, and 180/0 respectively.
FACE_NAMES = ("+x", "-x", "+y", "-y", "+z", "-z")
CAMERA_RIGHT = np.array(
    ((0, 0, 1), (0, 0, -1), (-1, 0, 0), (-1, 0, 0), (-1, 0, 0), (1, 0, 0)),
    dtype=np.float32,
)
CAMERA_UP = np.array(
    ((0, 1, 0), (0, 1, 0), (0, 0, -1), (0, 0, 1), (0, 1, 0), (0, 1, 0)),
    dtype=np.float32,
)


def signs(x):
    return np.where(x < 0, np.float32(-1), np.float32(1))


def normalize(vectors):
    return vectors / np.linalg.norm(vectors, axis=-1, keepdims=True)


def atlas_directions(size):
    # Tile endpoint texels lie on the octahedron edges. Sample between texel
    # centers in GLSL so bilinear filtering cannot read the neighboring tile.
    points = np.linspace(-1, 1, size, dtype=np.float32)
    x, z = np.meshgrid(points, points)
    y = 1 - np.abs(x) - np.abs(z)
    direction_x = np.where(y < 0, (1 - np.abs(z)) * signs(x), x)
    direction_z = np.where(y < 0, (1 - np.abs(x)) * signs(z), z)
    return normalize(np.stack((direction_x, y, direction_z), axis=-1).reshape(-1, 3))


def capture_faces(directory):
    images = []
    for name in FACE_NAMES:
        path = directory / f"{name}.png"
        if not path.exists():
            prefix = "p" if name[0] == "+" else "n"
            path = directory / f"{prefix}{name[1]}.png"
        with Image.open(path) as source:
            width, height = source.size
            if (width, height) != (1920, 1080):
                raise ValueError(f"{path}: expected a 1920×1080 capture, got {source.size}")
            left = (width - height) // 2
            square = source.convert("RGB").crop((left, 0, left + height, height))
            images.append(np.asarray(square, dtype=np.float32) / 255)
    srgb = np.stack(images)
    return np.where(srgb <= 0.04045, srgb / 12.92, ((srgb + 0.055) / 1.055) ** 2.4)


def cubemap(faces, directions):
    # Each filter direction chooses its own face, including across a face edge.
    major = np.argmax(np.abs(directions), axis=1)
    signed_depth = directions[np.arange(len(directions)), major]
    face = 2 * major + (signed_depth < 0)
    depth = np.abs(signed_depth)
    horizontal = np.sum(directions * CAMERA_RIGHT[face], axis=1) / depth
    vertical = np.sum(directions * CAMERA_UP[face], axis=1) / depth
    size = faces.shape[1]
    x = np.clip((horizontal + 1) * (size / 2) - 0.5, 0, size - 1)
    y = np.clip((1 - vertical) * (size / 2) - 0.5, 0, size - 1)
    x0, y0 = x.astype(np.intp), y.astype(np.intp)
    x1, y1 = np.minimum(x0 + 1, size - 1), np.minimum(y0 + 1, size - 1)
    wx, wy = (x - x0).astype(np.float32)[:, None], (y - y0).astype(np.float32)[:, None]
    top = faces[face, y0, x0] * (1 - wx) + faces[face, y0, x1] * wx
    bottom = faces[face, y1, x0] * (1 - wx) + faces[face, y1, x1] * wx
    return top * (1 - wy) + bottom * wy


def filter_tile(faces, directions, blur_degrees):
    # A spherical Gaussian, using the small-angle relation sigma = 1/sqrt(k).
    # For directions near a pole choose a different reference for the tangent.
    reference = np.tile(np.array((0, 1, 0), dtype=np.float32), (len(directions), 1))
    reference[np.abs(directions[:, 1]) > 0.95] = (1, 0, 0)
    tangent = normalize(np.cross(reference, directions))
    bitangent = np.cross(directions, tangent)
    k = 1 / np.radians(blur_degrees) ** 2
    samples = np.arange(SAMPLE_COUNT) + 0.5
    cdf_range = -np.expm1(-2 * k)
    cos_theta = 1 + np.log1p(-(samples / SAMPLE_COUNT) * cdf_range) / k
    sin_theta = np.sqrt(1 - cos_theta**2)
    azimuth = samples * (np.pi * (3 - np.sqrt(5)))
    tangent_weight = sin_theta * np.cos(azimuth)
    bitangent_weight = sin_theta * np.sin(azimuth)
    accumulated = np.zeros_like(directions)
    for center, across, up in zip(cos_theta, tangent_weight, bitangent_weight):
        rays = center * directions + across * tangent + up * bitangent
        accumulated += cubemap(faces, rays)
    return (accumulated / SAMPLE_COUNT).reshape(TILE_SIZE, TILE_SIZE, 3)


def bake(directory, output):
    faces = capture_faces(directory)
    directions = atlas_directions(TILE_SIZE)
    atlas = np.concatenate(
        [filter_tile(faces, directions, blur) for blur in BLUR_DEGREES], axis=1
    )
    srgb = np.where(atlas <= 0.0031308, atlas * 12.92, 1.055 * atlas ** (1 / 2.4) - 0.055)
    Image.fromarray(np.rint(np.clip(srgb, 0, 1) * 255).astype(np.uint8)).save(output)


def self_test():
    axes = np.repeat(np.eye(3, dtype=np.float32), 2, axis=0)
    axes[1::2] *= -1
    # Red identifies the face. Green increases to the PNG right, and blue down.
    faces = np.zeros((6, 4, 4, 3), dtype=np.float32)
    faces[..., 0] = (np.arange(6, dtype=np.float32) / 5)[:, None, None]
    faces[..., 1] = np.linspace(0, 1, 4)[None, None, :]
    faces[..., 2] = np.linspace(0, 1, 4)[None, :, None]
    centers = cubemap(faces, axes)
    np.testing.assert_allclose(centers[:, 0], faces[:, 0, 0, 0])
    np.testing.assert_allclose(centers[:, 1:], 0.5)
    np.testing.assert_allclose(cubemap(faces, axes + 0.75 * CAMERA_RIGHT)[:, 1], 1)
    np.testing.assert_allclose(cubemap(faces, axes + 0.75 * CAMERA_UP)[:, 2], 0)
    octah = atlas_directions(3).reshape(3, 3, 3)
    np.testing.assert_allclose(octah[1, 1], (0, 1, 0))
    np.testing.assert_allclose(octah[1, 2], (1, 0, 0))
    np.testing.assert_allclose(octah[0, 1], (0, 0, -1))
    np.testing.assert_allclose(octah[0, 0], (0, -1, 0))
    flat = np.full((6, 4, 4, 3), 0.375, dtype=np.float32)
    np.testing.assert_allclose(filter_tile(flat, atlas_directions(TILE_SIZE), 30), 0.375)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("captures", type=Path, nargs="?")
    parser.add_argument("output", type=Path, nargs="?")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
        print("Cubemap orientation, octahedral coordinates and constant radiance passed")
    if args.captures is not None and args.output is not None:
        bake(args.captures, args.output)
        print(args.output)
    elif not args.self_test or args.captures is not None or args.output is not None:
        parser.error("provide the captures folder and output PNG")


if __name__ == "__main__":
    main()
