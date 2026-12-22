"""Search exported equipment geometry for the faults a player sees at arm's length.

python -I tools/equipment-drawings/faults.py <run>/geometry [SCENE ...] [--jobs N] [--least CM2]

Prints one line a finding and exits 1 when there is any:
  OPEN    the nearest surface along a line of sight is the back of a face: the game culls it, so one sees through the part
  SHARED  faces of two materials in one plane, both seen: the depth test picks either one, so they flicker
  LOOSE   a part within TOUCH of nothing else, off the ground

OPEN and SHARED give one line a spot: its area in the view below that shows most of it, and that view. A "slit" is nowhere
three pixels wide (a pixel is 4 mm on a small machine, 2 to 4 cm on a large one).
Undersides on the ground, and joints a mounted fitting covers in the game, are reported too: look before you change one.
Batch 2026-12-22-model-texture-review.
"""
import argparse
import bisect
import collections
import json
import multiprocessing
import pathlib
import sys

import numpy as np

VIEWS = ((1, .7, -1), (-1, .7, -1), (1, .7, 1), (-1, .7, 1), (1, .12, -.35), (-1, .12, .35))
LEAST_PIXEL = .004  # m
TOUCH = .016  # m
SAME_PLANE = 4e-4  # m
FRONT_WINS = 3e-3  # m: a back face lying on a front face is behind it
SPOT = .75  # m: findings of one kind closer than this are one spot


def load(path):
    polygons = json.loads(path.read_text(encoding='utf-8')).get('polygons', [])
    out = []
    for p in polygons:
        corners = np.array(p['v'], float).reshape(-1, 3)
        normal = np.cross(corners - corners[0], np.roll(corners, -1, 0) - corners[0]).sum(0)
        size = np.linalg.norm(normal)
        if len(corners) > 2 and size > 1e-9:
            out.append((p['m'], corners, normal / size, size / 2))
    return out


def view(polygons, direction, pixels):
    """Each polygon's pixels and depths seen from {direction}; the pixel's area; the point a pixel and depth stand for."""
    d = np.array(direction, float) / np.linalg.norm(direction)
    right = np.cross([0, 1, 0], d)
    right /= np.linalg.norm(right)
    turn = np.array([right, np.cross(d, right), d])
    corners = np.concatenate([p[1] for p in polygons]) @ turn.T
    origin = corners.min(0)
    pixel = max((corners.max(0) - origin)[:2].max() / pixels, LEAST_PIXEL)
    shape = np.ceil((corners.max(0) - origin)[:2] / pixel).astype(int) + 2
    drawn = []
    for i, (_, v, normal, _) in enumerate(polygons):
        facing = normal @ d
        if abs(facing) < 1e-4:
            continue
        q = v @ turn.T - origin
        q[:, :2] /= pixel
        low = np.maximum(np.floor(q[:, :2].min(0)).astype(int), 0)
        high = np.minimum(np.ceil(q[:, :2].max(0)).astype(int) + 1, shape)
        if (high <= low).any():
            continue
        x, y = np.meshgrid(np.arange(low[0], high[0]) + .5, np.arange(low[1], high[1]) + .5)
        inside = np.ones(x.shape, bool)
        for a, b in zip(q, np.roll(q, -1, 0)):
            inside &= np.sign(facing) * ((b[0] - a[0]) * (y - a[1]) - (b[1] - a[1]) * (x - a[0])) >= -1e-9
        if not inside.any():
            continue
        n = turn @ normal
        depth = q[0, 2] - ((x - q[0, 0]) * n[0] + (y - q[0, 1]) * n[1]) * pixel / n[2]
        drawn.append((i, facing, (slice(low[1], high[1]), slice(low[0], high[0])), inside, depth))
    return drawn, (shape[1], shape[0]), pixel * pixel * 1e4, lambda row, column, depth: (np.array([(column + .5) * pixel, (row + .5) * pixel, depth]) + origin) @ turn


def surfaces(polygons, least):
    opened, shared = {}, {}
    extent = max(np.ptp(np.concatenate([p[1] for p in polygons]), axis=0))
    pixels = int(min(max(500, extent / .02), 2000))

    def book(table, key, area, at, wide):
        spots = table.setdefault(key, [])
        spot = next((s for s in spots if np.linalg.norm(np.subtract(s['at'], at)) < SPOT), None)
        if spot is None:
            spots.append(spot := {'at': at, 'best': 0, 'views': {}, 'wide': False})
        spot['views'][direction] = spot['views'].get(direction, 0) + area
        spot['wide'] |= bool(wide)
        if area > spot['best']:
            spot['at'], spot['best'] = at, area

    for direction in VIEWS:
        drawn, shape, area, point = view(polygons, direction, pixels)
        front, back = np.full(shape, -1e9), np.full(shape, -1e9)
        first, behind = np.full(shape, -1), np.full(shape, -1)
        for i, facing, at, inside, depth in drawn:
            z, who = (front, first) if facing > 0 else (back, behind)
            nearer = inside & (depth > z[at])
            z[at][nearer], who[at][nearer] = depth[nearer], i
        seen = (behind >= 0) & (back > front + FRONT_WINS)
        inner = seen.copy()
        inner[1:-1, 1:-1] &= seen[:-2, 1:-1] & seen[2:, 1:-1] & seen[1:-1, :-2] & seen[1:-1, 2:]
        for i, count in zip(*np.unique(behind[seen], return_counts=True)):
            rows, columns = np.nonzero(seen & (behind == i))
            k = np.argmin(np.hypot(rows - np.median(rows), columns - np.median(columns)))
            book(opened, polygons[i][0], count * area, point(rows[k], columns[k], back[rows[k], columns[k]]).round(2).tolist(), inner[rows, columns].any())
        for i, facing, at, inside, depth in drawn:
            if facing < .03:
                continue
            same = inside & (np.abs(depth - front[at]) < SAME_PLANE) & (first[at] != i) & ~seen[at]
            for k, count in zip(*np.unique(first[at][same], return_counts=True)):
                if polygons[k][0] != polygons[i][0] and polygons[k][2] @ polygons[i][2] > .9995:
                    low = np.maximum(polygons[k][1].min(0), polygons[i][1].min(0))
                    high = np.minimum(polygons[k][1].max(0), polygons[i][1].max(0))
                    book(shared, '/'.join(sorted((polygons[k][0], polygons[i][0]))), count * area, ((low + high) / 2).round(2).tolist(), True)
    for label, table in (('OPEN', opened), ('SHARED', shared)):
        for material, spots in table.items():
            for spot in sorted(spots, key=lambda e: -max(e['views'].values())):
                view_, size = max(spot['views'].items(), key=lambda e: e[1])
                if size >= least:
                    yield f'{label:7s}{material} {size:.0f} cm2{"" if spot["wide"] else " slit"} at {spot["at"]} seen from {",".join(map(str, view_))}'


def loose(polygons):
    parent = list(range(len(polygons)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    corner = {}
    for i, p in enumerate(polygons):
        for q in map(tuple, np.round(p[1] / 2e-3).astype(int)):
            parent[find(i)] = find(corner.setdefault(q, i))
    low = np.array([p[1].min(0) for p in polygons])
    high = np.array([p[1].max(0) for p in polygons])

    def samples(v):
        out = [v.mean(0)[None]]
        for a, b in zip(v, np.roll(v, -1, 0)):
            count = max(2, min(80, int(np.linalg.norm(b - a) / .03) + 2))
            out.append(a + (b - a) * np.linspace(0, 1, count)[:, None])
        return np.concatenate(out)

    points = {}

    def touches(i, j):
        if i not in points:
            points[i] = samples(polygons[i][1])
        v, normal = polygons[j][1], polygons[j][2]
        off = (points[i] - v[0]) @ normal
        q = points[i][np.abs(off) < TOUCH]
        w = polygons[i][1]
        a, b = (w - v[0]) @ normal, (np.roll(w, -1, 0) - v[0]) @ normal
        cut = a * b < 0
        q = np.concatenate([q, (w + (np.roll(w, -1, 0) - w) * (a / np.where(cut, a - b, 1))[:, None])[cut]])
        if not len(q):
            return False
        inside = np.ones(len(q), bool)
        for a, edge in zip(v, np.roll(v, -1, 0) - v):
            length = np.linalg.norm(edge)
            if length > 1e-9:
                inside &= np.cross(edge, q - a) @ normal / length >= -TOUCH
        return inside.any()

    order = np.argsort(low[:, 0])
    starts = low[order, 0]
    for k, i in enumerate(order):
        near = order[k + 1:bisect.bisect_right(starts, high[i, 0] + TOUCH)]
        for j in near[((low[near] <= high[i] + TOUCH) & (high[near] >= low[i] - TOUCH)).all(1)]:
            if find(i) != find(j) and (touches(i, j) or touches(j, i)):
                parent[find(i)] = find(j)
    parts = collections.defaultdict(list)
    for i in range(len(polygons)):
        parts[find(i)].append(i)
    for part in sorted(parts.values(), key=lambda g: -sum(polygons[i][3] for i in g))[1:]:
        if low[part][:, 1].min() >= .03:
            material = collections.Counter(polygons[i][0] for i in part).most_common(1)[0][0]
            yield f'LOOSE  {material} {low[part].min(0).round(2).tolist()} to {high[part].max(0).round(2).tolist()}'


def search(job):
    path, least = job
    polygons = load(path)
    return path.stem, [] if not polygons else [*surfaces(polygons, least), *loose(polygons)]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('geometry', type=pathlib.Path)
    parser.add_argument('scenes', nargs='*')
    parser.add_argument('--jobs', type=int, default=4)
    parser.add_argument('--least', type=float, default=30, help='least OPEN or SHARED area reported, cm2')
    options = parser.parse_args()
    paths = [p for p in sorted(options.geometry.glob('*.json')) if p.stem not in ('manifest', 'instrument-assets')
             and (p.stem in options.scenes if options.scenes else not p.stem.endswith('_LOW'))]
    paths.sort(key=lambda p: -p.stat().st_size)
    found = 0
    with multiprocessing.Pool(options.jobs) as pool:
        for scene, lines in pool.imap_unordered(search, [(p, options.least) for p in paths]):
            found += len(lines)
            for line in lines:
                print(scene, line, flush=True)
    print(f'{found} findings in {len(paths)} scenes')
    sys.exit(1 if found else 0)


if __name__ == '__main__':
    main()
